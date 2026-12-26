package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException

import dev.antigravity.fluidengine.account.host.custody.CustodyKeyLostException
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyring
import dev.antigravity.fluidengine.account.host.custody.CustodyLockedException
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.AccountServerException
import dev.antigravity.fluidengine.account.host.server.DeviceKey
import dev.antigravity.fluidengine.account.host.server.DeviceProof
import dev.antigravity.fluidengine.account.host.server.SessionKind
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.StoredSession
import dev.antigravity.fluidengine.account.host.server.TokenCache
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Lo stato della sessione dello Store su questo telefono. */
sealed interface HostSession {
  /** Nessuno è entrato: **è certo**. Mai entrati, usciti da qui o fatti uscire: il file della sessione non c'è. */
  data object SignedOut : HostSession
  data class SignedIn(val accountId: String, val deviceId: String, val displayName: String, val kind: SessionKind) : HostSession

  /**
   * R39.5 · IA-1 · La sessione salvata adesso non si legge, e **non vuol dire che qualcuno è uscito**. Prima ogni errore
   * diventava [SignedOut], e chi su «uscito» cancella (persona, rubrica, gruppi, sigilli) cancellava per un errore di un
   * istante. Con questo stato non si cancella e non si carica niente: con [Why.LOCKED] e [Why.RETRY] si richiama
   * [AccountSession.restore] più tardi, con [Why.LOST] si propone di rientrare (`adopt` funziona da qui).
   */
  data class Unreadable(val why: Why) : HostSession

  /** Perché la sessione non si legge ([Unreadable]). */
  enum class Why {
    /** Il telefono non è ancora stato sbloccato dall'accensione, o la classe della chiave è chiusa. */
    LOCKED,

    /** Il disco o il Keystore adesso non rispondono: si riprova. */
    RETRY,

    /**
     * La chiave è persa, o il file è rovinato o rimasto vuoto: riprovare non serve, c'è da rientrare. I dati restano. Non è
     * [SignedOut] apposta: su «uscito» lo Store cancella.
     */
    LOST,
  }
}

/** Come esce un dispositivo (`b\chiavi.md` § 4.4): chi esce da sé tiene le copie, chi è fatto uscire da remoto no. */
enum class ExitKind {
  /** «Esci da questo dispositivo»: chiavi via, copie sincronizzate e dati locali restano (R1). */
  VOLUNTARY,
  /** Fatto uscire da un altro dispositivo (`remote`, `lost`, `all`): via chiavi **e** copie sincronizzate. */
  REMOTE,
}

/** Il risultato di una richiesta di token per un'app: le stesse ragioni del protocollo (`b\api.md` § 5.3). */
sealed interface TokenOutcome {
  data class Ok(val token: String, val expiresInSeconds: Long) : TokenOutcome {
    override fun toString(): String = "Ok(…, $expiresInSeconds)"
  }
  data object SignedOut : TokenOutcome
  data object NotAllowed : TokenOutcome
  data object Disconnected : TokenOutcome
  data object Offline : TokenOutcome
  data class Unavailable(val reason: String) : TokenOutcome
}

/**
 * La sessione dello Store (`b\architettura.md` § 3; `b\api.md` § 3): il token d'accesso dello Store e quelli delle app
 * in memoria, il rinnovo col token di rinnovo **più la prova del dispositivo**, e l'uscita.
 *
 * Quando il server risponde `session_revoked`, la sessione pulisce: con un'uscita da remoto ([ExitKind.REMOTE])
 * cancella chiavi e copie e avvisa le app con `wiped`; con un'uscita volontaria cancella solo le chiavi.
 */
class AccountSession(
  private val client: AccountServerClient,
  private val baseUrl: String,
  private val sessions: SessionStore,
  private val deviceKey: DeviceKey,
  private val tokens: TokenCache,
  private val keyring: CustodyKeyring,
  private val policy: AppPolicy,
  /** Avvisa le app (broadcast `CHANGED`): `state` dopo ogni entrata e uscita, `wiped` dopo un'uscita da remoto. */
  private val notify: (what: List<String>) -> Unit = {},
) {
  private val mutex = Mutex()

  /**
   * R2 · Ogni entrata e ogni uscita cambiano la generazione, sotto [lock]: un rinnovo o un token d'app partiti prima
   * non mettono in cache (né puliscono) quello che vale per la sessione di dopo. [adopt] non è sospesa e non può
   * prendere [mutex]; il lucchetto corto protegge solo «confronta e metti in cache».
   *
   * R3 · Sotto [lock] si pubblica anche [state], nello stesso giro in cui si scrive la sessione: chi scrive per ultimo
   * nel deposito è anche l'ultimo a pubblicare, e [promote] non rimette in vista il conto di prima dopo un'entrata.
   */
  private val lock = Any()
  private var generation = 0L

  private fun generationNow(): Long = synchronized(lock) { generation }

  private val _state = MutableStateFlow<HostSession>(HostSession.SignedOut)
  val state: StateFlow<HostSession> = _state.asStateFlow()

  /** L'ultima uscita da remoto vista, per rispondere alle app che chiedono conferma di `wiped` (`b\api.md` § 5.4). */
  val lastRemoteExit: Long get() = sessions.remoteExitAt()

  /**
   * Rilegge la sessione dal disco all'avvio dello Store. R39.5 · IA-1 · [HostSession.SignedOut] solo se la sessione di
   * sicuro non c'è; ogni errore è [HostSession.Unreadable] col suo perché. Si può richiamare: dopo lo sblocco, o al ritorno
   * in primo piano.
   *
   * **Non avvisa nessuno, e niente nell'engine rilegge da sé**: finché lo Store non chiama questa funzione le app sentono
   * `unavailable`. Se da [HostSession.Unreadable] si torna dentro, lo Store prima ricollega tutto (le persone, la Chat) come
   * all'avvio, e per ultimo avvisa le app con `state`.
   */
  fun restore() {
    synchronized(lock) { _state.value = read() }
  }

  private fun read(): HostSession = try {
    sessions.load()?.let { HostSession.SignedIn(it.accountId, it.deviceId, it.displayName, it.kind) } ?: HostSession.SignedOut
  } catch (_: CustodyLockedException) {
    HostSession.Unreadable(HostSession.Why.LOCKED)
  } catch (e: Exception) {
    HostSession.Unreadable(if (isLost(e)) HostSession.Why.LOST else HostSession.Why.RETRY)
  }

  /** La chiave persa, il cifrato rovinato, o un contenuto che non è una sessione. Il resto è un guasto che passa. */
  private fun isLost(e: Exception): Boolean = e is CustodyKeyLostException || e is PampaCryptoException ||
    e is IllegalArgumentException || e is ClassCastException || e is NullPointerException

  /**
   * Una risposta d'ingresso del server (`register/verify`, `login/verify`, `recovery/redeem`, `google/login`): salva
   * la sessione e mette in memoria il token d'accesso dello Store.
   */
  fun adopt(response: JsonObject, displayName: String, storePackage: String) {
    fun s(k: String) = (response[k] as? JsonPrimitive)?.content ?: throw IllegalArgumentException("manca $k")
    val session = StoredSession(s("accountId"), s("deviceId"), s("refreshToken"), SessionKind.of((response["kind"] as? JsonPrimitive)?.content), displayName, storePackage)
    val access = s("accessToken")
    synchronized(lock) {
      sessions.save(session)
      sessions.clearRemoteExit()
      tokens.clear()
      tokens.put(STORE_KEY, "account", emptySet(), access, (response["expiresIn"] as? JsonPrimitive)?.longOrNull ?: 900)
      generation++
      _state.value = HostSession.SignedIn(session.accountId, session.deviceId, displayName, session.kind)
    }
    notify(listOf("state"))
  }

  /**
   * F10.7 · La sessione nata dal codice di recupero è diventata normale sul server: una passkey aggiunta o Google
   * collegato (`b\api.md` § 2). Lo diventa anche qui, e le app lo vedono (`sessionKind`). Dopo, la custodia può scrivere
   * la porta di questo dispositivo (`CustodyService.ensureDeviceDoor`). Una sessione già normale non cambia.
   */
  fun promote() {
    // R2 · Leggere e riscrivere sotto lo stesso lucchetto di [adopt]: un'entrata con un altro account nel mezzo non
    // si fa sovrascrivere dalla sessione di prima. La generazione non cambia: è la stessa sessione, coi suoi token.
    // R3 · E si pubblica nello stesso giro: fuori dal lucchetto un'entrata passata in mezzo veniva ricoperta da A.
    synchronized(lock) {
      val s = runCatching { sessions.load() }.getOrNull() ?: return
      if (s.kind != SessionKind.RECOVERY) return
      val full = StoredSession(s.accountId, s.deviceId, s.refreshToken, SessionKind.FULL, s.displayName, s.storePackage)
      sessions.save(full)
      _state.value = HostSession.SignedIn(full.accountId, full.deviceId, full.displayName, full.kind)
    }
    notify(listOf("state"))
  }

  /** Salva il nuovo nome del profilo nella sessione corrente e lo pubblica alle app. Se adesso non si legge non fa niente. */
  fun updateDisplayName(displayName: String) {
    synchronized(lock) {
      val s = runCatching { sessions.load() }.getOrNull() ?: return
      if (s.displayName == displayName) return
      sessions.save(StoredSession(s.accountId, s.deviceId, s.refreshToken, s.kind, displayName, s.storePackage))
      _state.value = HostSession.SignedIn(s.accountId, s.deviceId, displayName, s.kind)
    }
    notify(listOf("state"))
  }

  /** Il campo `device` delle richieste d'ingresso: nome, pacchetto dello Store, e la pubblica della chiave del dispositivo. */
  fun deviceField(name: String, storePackage: String, osApi: Int?, storeVersion: String): JsonObject = buildJsonObject {
    put("name", name)
    put("package", storePackage)
    if (osApi != null) put("osApi", osApi)
    put("storeVersion", storeVersion)
    put("deviceKey", deviceKey.publicJwk)
  }

  /**
   * Il token d'accesso dello Store (`aud: account`), rinnovato se serve. [IOException] senza rete;
   * [AccountServerException] per il resto. Un `session_revoked` pulisce prima di essere rilanciato.
   */
  suspend fun storeToken(): String = checkNotNull(storeTokenForGeneration(null))

  private suspend fun storeTokenForGeneration(expectedGeneration: Long?): String? = mutex.withLock {
    while (true) {
      val (gen, session) = synchronized(lock) {
        if (expectedGeneration != null && generation != expectedGeneration) return null
        tokens.get(STORE_KEY, "account", emptySet())?.let { return it.token }
        val saved = sessions.load() ?: throw AccountServerException(401, "unauthorized", "Non sei entrato nell'Account Pampa.")
        generation to saved
      }
      val url = baseUrl.trimEnd('/') + REFRESH_PATH
      val proof = DeviceProof.create(deviceKey, "POST", url, session.refreshToken, client.serverNow())
      val r = try {
        client.call("POST", REFRESH_PATH, buildJsonObject { put("refreshToken", session.refreshToken) }, headers = mapOf("pampa-device-proof" to proof))
      } catch (e: AccountServerException) {
        // R2 · Un «revocata» della sessione di prima non pulisce quella entrata nel frattempo.
        if (e.isSessionRevoked) {
          if (!revokedLocked(e.reason, gen)) continue
        } else if (generationNow() != gen) continue
        throw e
      }
      val token = (r["accessToken"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?: throw AccountServerException(502, "unavailable", "Il servizio non è raggiungibile. Riprova più tardi.")
      synchronized(lock) {
        if (generation == gen) return tokens.put(STORE_KEY, "account", emptySet(), token, (r["expiresIn"] as? JsonPrimitive)?.longOrNull ?: 900).token
      }
      // R2 · Mentre rinnovava qualcuno è entrato con un altro account (o è uscito): il token è del conto di prima, e
      // si ricomincia dalla cache, che adesso ha quello della sessione nuova.
    }
    @Suppress("UNREACHABLE_CODE")
    error("non raggiungibile")
  }

  /**
   * Un token per l'app [packageName] (`b\architettura.md` § 2.3). Prima la tabella sul telefono (un'app non ammessa
   * non fa partire niente), poi la cache, poi il server. Il pacchetto lo ha già ricavato dal sistema chi chiama.
   */
  suspend fun appToken(packageName: String, audience: String, scopes: Set<String>): TokenOutcome = appToken(packageName, audience, scopes, null)

  /**
   * F10.9 · R-08 · Come [appToken], dopo che il server ha rifiutato all'app il token d'impronta [rejected]
   * (`AccountProtocol.tokenFingerprint`): se e' quello in cache lo dimentica e ne chiede uno nuovo. Un'impronta diversa
   * (un token gia' sostituito) non cambia niente.
   */
  suspend fun appToken(packageName: String, audience: String, scopes: Set<String>, rejected: String?): TokenOutcome {
    when (val s = _state.value) {
      HostSession.SignedOut -> return TokenOutcome.SignedOut
      // R39.5 · IA-1 · Non si sa chi c'è: l'app riprova più tardi, e non crede che nessuno sia entrato.
      is HostSession.Unreadable ->
        return if (s.why == HostSession.Why.LOST) TokenOutcome.Unavailable("session_unreadable") else TokenOutcome.Offline
      is HostSession.SignedIn -> Unit
    }
    if (!policy.allows(packageName, audience, scopes)) return TokenOutcome.NotAllowed
    if (rejected != null) tokens.forgetIf(packageName, audience, scopes) { AccountProtocol.tokenFingerprint(it) == rejected }
    // R2 · Un secondo giro, uno solo: se la sessione è cambiata a metà (il token sarebbe del conto di prima), o se il
    // server ha rifiutato il token dello Store in cache («unauthorized»), che allora si toglie e si rinnova.
    var retried = false
    while (true) {
      if (_state.value is HostSession.SignedOut) return TokenOutcome.SignedOut
      val gen = generationNow()
      tokens.get(packageName, audience, scopes)?.let { return TokenOutcome.Ok(it.token, tokens.secondsLeft(it)) }
      val outcome: TokenOutcome? = try {
        val r = client.call("POST", "/v1/apps/$packageName/token", buildJsonObject {
          put("audience", audience)
          putJsonArray("scopes") { scopes.sorted().forEach { add(JsonPrimitive(it)) } }
        }, token = storeToken())
        val expires = (r["expiresIn"] as? JsonPrimitive)?.longOrNull ?: 900
        val token = (r["token"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        when {
          token == null -> TokenOutcome.Unavailable("risposta illeggibile")
          else -> synchronized(lock) {
            if (generation == gen) {
              tokens.put(packageName, audience, scopes, token, expires)
              TokenOutcome.Ok(token, expires)
            } else {
              null
            }
          }
        }
      } catch (e: IOException) {
        TokenOutcome.Offline
      } catch (_: CustodyLockedException) {
        // R39.5 · IA-1 · La sessione smette di leggersi a metà (la chiusa, poi la chiave persa): gli stessi esiti di
        // [HostSession.Unreadable]. Lo stato non cambia: lo cambia solo [restore].
        TokenOutcome.Offline
      } catch (_: GeneralSecurityException) {
        TokenOutcome.Unavailable("session_unreadable")
      } catch (_: PampaCryptoException) {
        TokenOutcome.Unavailable("session_unreadable")
      } catch (e: AccountServerException) {
        when {
          generationNow() != gen -> null
          e.code == "unauthorized" && !retried -> {
            synchronized(lock) { if (generation == gen) tokens.forget(STORE_KEY) }
            null
          }
          e.isSessionRevoked || e.code == "unauthorized" -> TokenOutcome.SignedOut
          e.code == "app_disconnected" -> TokenOutcome.Disconnected.also { tokens.forget(packageName) }
          e.code == "forbidden" -> TokenOutcome.NotAllowed
          e.code == "unavailable" || e.status >= 500 -> TokenOutcome.Offline
          else -> TokenOutcome.Unavailable(e.message)
        }
      }
      if (outcome != null) return outcome
      if (retried) return if (_state.value is HostSession.SignedOut) TokenOutcome.SignedOut else TokenOutcome.Offline
      retried = true
    }
  }

  /** «Esci da questo dispositivo»: revoca la sessione che ha iniziato l'uscita e ne pulisce le chiavi. Le copie restano. */
  suspend fun signOut() {
    val gen = generationNow()
    runCatching {
      val token = storeTokenForGeneration(gen) ?: return
      client.call("POST", "/v1/session/logout", JsonObject(emptyMap()), token = token)
    }
    mutex.withLock { clearLocked(ExitKind.VOLUNTARY, gen) }
  }

  /** Il server ha detto `session_revoked` (anche dal campanello): pulisce secondo il motivo. */
  suspend fun onRevoked(reason: String?) {
    mutex.withLock { revokedLocked(reason) }
  }

  private fun revokedLocked(reason: String?, expectedGeneration: Long? = null): Boolean =
    clearLocked(if (reason in REMOTE_REASONS) ExitKind.REMOTE else ExitKind.VOLUNTARY, expectedGeneration)

  private fun clearLocked(kind: ExitKind, expectedGeneration: Long?): Boolean {
    synchronized(lock) {
      if (expectedGeneration != null && generation != expectedGeneration) return false
      tokens.clear()
      sessions.clear()
      generation++
      // La pulizia e l'ingresso si escludono anche mentre si tolgono le chiavi condivise.
      keyring.wipe()
      deviceKey.destroy()
      if (kind == ExitKind.REMOTE) sessions.markRemoteExit(System.currentTimeMillis())
      _state.value = HostSession.SignedOut
    }
    notify(if (kind == ExitKind.REMOTE) listOf("state", "wiped") else listOf("state"))
    return true
  }

  companion object {
    const val REFRESH_PATH = "/v1/session/refresh"
    private const val STORE_KEY = "\u0000store"

    /** I motivi di `session_revoked` che vogliono la cancellazione delle copie (`b\chiavi.md` § 4.4; F10.3). */
    val REMOTE_REASONS = setOf("remote", "lost", "all")
  }
}
