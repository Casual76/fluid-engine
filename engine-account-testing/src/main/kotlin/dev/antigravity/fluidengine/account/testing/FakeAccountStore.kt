package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.BackupInfo
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.StoreHost
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import java.security.MessageDigest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * F10.9 · E-149 · **Lo Store finto per le app senza Chat**: un [AccountTransport] che parla il contratto di base del
 * provider (`negotiate`, `state`, `appearance`, `token`, `appKey`, `backup.available`) senza rete e senza Android. Si
 * attacca al cliente dell'account come lo Store vero:
 *
 * ```kotlin
 * val store = FakeAccountStore()
 * val client = PampaAccountClient({ store.host }, store, elapsed = { store.elapsed })
 * store.onNotice = { what -> runBlocking { client.onChanged(what) } }
 * store.signIn("acc-A")
 * ```
 *
 * Cosa sa fare:
 * - **stato**: [signIn], [signOut] (uscita volontaria), [remoteExit] (uscita da remoto, con `remoteExitAt` e l'avviso
 *   `wiped`), [installed] per lo Store tolto, [accountOpen] per l'account chiuso (R39.4);
 * - **token**: `token` per [appPackage] con gli ambiti ammessi ([allowed]), che scadono dopo [expiresInSeconds] sul suo
 *   orologio ([elapsed]); chi li controlla ([FakePampaServer]) chiede [claims]. **Come lo Store vero li tiene in cache**
 *   (`TokenCache`, fino a un minuto dalla scadenza) e ridà lo stesso; ne conia uno nuovo solo quando la richiesta porta
 *   l'impronta del token in cache (`rejectedToken`, R-08). I guasti: [offline], [disconnected], [unavailable], e
 *   [omitAccountId] (le prossime risposte senza `accountId`, come lo Store quando l'account cambia mentre risponde);
 * - **chiavi**: `appKey` per `app` e `backup`, una per epoca, **uguali su tutti i finti con lo stesso [seed]** (due
 *   telefoni dello stesso account si capiscono); [rotate] apre un'epoca nuova; [e2e] falso e' «cifratura non partita»,
 *   [locked] le chiavi chiuse;
 * - **backup**: `backup.available` risponde con [backups];
 * - **avvisi**: [notify] (e [notifySyncData], l'avviso FW-11) chiama [onNotice], come il broadcast `CHANGED`.
 *
 * Cosa **non** fa: firma e UID del chiamante, aspetto e luoghi veri, la Chat (per quella c'e' [FakeChatStore]).
 */
class FakeAccountStore(
  val appPackage: String = "dev.pampa.archive",
  private val seed: Long = 109L,
  /** Il nome del telefono: entra nei token, cosi' due finti non danno mai lo stesso token. */
  val device: String = "telefono",
) : AccountTransport {
  /** Lo Store visto dal cliente: `null` quando e' disinstallato. */
  val host: StoreHost? get() = if (installed) StoreHost(PACKAGE, PACKAGE + AccountProtocol.AUTHORITY_SUFFIX, "9.0.0-finto") else null

  /** Chi ascolta gli avvisi `CHANGED` (di solito `PampaAccountClient.onChanged`). */
  @Volatile var onNotice: ((List<String>) -> Unit)? = null

  @Volatile var installed = true
  /** L'orologio di `SystemClock.elapsedRealtime` per il cliente e per le scadenze dei token. */
  @Volatile var elapsed: Long = 1_000_000L
  @Volatile var expiresInSeconds: Long = 900
  @Volatile var e2e = true
  @Volatile var locked = false
  @Volatile var offline = false
  @Volatile var disconnected = false
  @Volatile var unavailable = false
  /**
   * R39.4 · Quello che lo Store dice dell'Account Pampa a chi non è entrato (`accountOpen`): `false` è chiuso, e le app
   * nascondono gli inviti; `null` (di serie) non lo dice, come la 1.9.1. Dopo un cambio: [notify] con `state`.
   */
  @Volatile var accountOpen: Boolean? = null
  /** R-06 · Quante delle prossime risposte di `token` e `appKey` arrivano senza `accountId`. */
  @Volatile var omitAccountId: Int = 0
  /** Gli ambiti che la tabella dello Store da' a [appPackage] col pubblico `sync`. */
  @Volatile var allowed: Set<String> = setOf("sync.data", "sync.backup")
  /** L'elenco dei backup che `backup.available` dice. */
  @Volatile var backups: List<BackupInfo> = emptyList()

  private var account: String? = null
  private var name = ""
  private var remoteExitAt = 0L
  private val epochs = HashMap<String, Int>()
  private val issued = HashMap<String, FakeAccountToken>()
  /** La cache dello Store vero (`TokenCache`): un token per pubblico e ambiti. */
  private val cache = HashMap<String, String>()
  private var counter = 0
  private val _calls = ArrayList<String>()

  /** I metodi chiamati, in ordine. */
  val calls: List<String> get() = synchronized(this) { _calls.toList() }

  /** Quante volte un'app ha chiesto un token. */
  val tokenRequests: Int get() = synchronized(this) { _calls.count { it == AccountProtocol.METHOD_TOKEN } }

  /** L'ultimo token dato, o `null`. */
  val lastToken: String? get() = synchronized(this) { if (counter == 0) null else "tok-$device-$counter" }

  /** L'account dentro adesso, o `null`. */
  val accountId: String? get() = synchronized(this) { account }

  fun signIn(accountId: String = "acc-A", displayName: String = "Alessio") {
    synchronized(this) {
      account = accountId
      name = displayName
      remoteExitAt = 0
    }
    notify(AccountProtocol.What.STATE)
  }

  /** «Esci da questo dispositivo»: le copie restano; la sessione e' revocata, quindi i token gia' dati non valgono piu'. */
  fun signOut() {
    synchronized(this) {
      account = null
      issued.clear()
      cache.clear()
    }
    notify(AccountProtocol.What.STATE)
  }

  /** L'uscita da remoto (telefono perso): nessuno dentro, `remoteExitAt` e l'avviso `wiped`. */
  fun remoteExit(at: Long = 1_795_000_000_000L) {
    synchronized(this) {
      account = null
      remoteExitAt = at
      issued.clear()
      cache.clear()
    }
    notify(AccountProtocol.What.WIPED)
  }

  /** Un'epoca nuova per [accountId] (di serie quello dentro). Le chiavi di prima restano. */
  fun rotate(accountId: String = this.accountId ?: "acc-A"): Int = synchronized(this) {
    val next = (epochs[accountId] ?: 1) + 1
    epochs[accountId] = next
    next
  }.also { notify(AccountProtocol.What.KEYS) }

  /** L'epoca con cui si scrive per [accountId]. */
  fun epoch(accountId: String): Int = synchronized(this) { epochs[accountId] ?: 1 }

  /** La chiave di [accountId] per [purpose] (`app` o `backup`) all'epoca [epoch]: la stessa su ogni finto con lo stesso seme. */
  fun key(accountId: String, purpose: String, epoch: Int): ByteArray =
    MessageDigest.getInstance("SHA-256").digest("fake-store|$seed|$accountId|$appPackage|$purpose|$epoch".toByteArray())

  /** Di chi e' un token dato da questo finto, e se e' ancora buono ([elapsed]); `null` se non lo e'. */
  fun claims(token: String): FakeAccountToken? = synchronized(this) {
    issued[token]?.takeIf { it.expiresAtElapsed > elapsed && token !in revoked }
  }

  /**
   * Il server smette di accettare [token] prima della scadenza (revocato, chiavi di firma ruotate): [claims] non lo
   * riconosce piu', ma **la cache dello Store lo tiene**, come lo Store vero, finche' l'app non lo rifiuta (R-08).
   */
  fun revoke(token: String) = synchronized(this) { revoked += token }

  private val revoked = HashSet<String>()

  /** Un avviso `CHANGED` con [what]. */
  fun notify(vararg what: String) {
    onNotice?.invoke(what.toList())
  }

  /** R36 · FW-11 · L'avviso che il relay ha scritto nei dati `sync.data` di quest'app. */
  fun notifySyncData() = notify(AccountProtocol.What.SYNC_DATA)

  override fun call(authority: String, method: String, request: JsonObject): CallResult {
    if (!installed) return CallResult.Missing
    synchronized(this) { _calls += method }
    if (unavailable) return CallResult.Ok(fail("unavailable"))
    val reply = synchronized(this) {
      when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> decorate(buildJsonObject { put("store", "9.0.0-finto") })
        AccountProtocol.METHOD_STATE -> decorate(state())
        AccountProtocol.METHOD_APPEARANCE -> decorate(buildJsonObject {
          put("version", 0)
          putJsonObject("global") {}
          put("followGlobal", true)
        })
        AccountProtocol.METHOD_TOKEN -> token(request)
        AccountProtocol.METHOD_APP_KEY -> appKey(request)
        AccountProtocol.METHOD_BACKUP_AVAILABLE -> decorate(buildJsonObject {
          put("ok", true)
          putJsonArray("items") {
            for (b in backups) addJsonObject { put("n", b.n); put("createdAt", b.createdAt); put("size", b.size); put("epoch", b.epoch) }
          }
        })
        else -> fail("unknown_method")
      }
    }
    return CallResult.Ok(reply)
  }

  private fun state(): JsonObject = account?.let { id ->
    buildJsonObject {
      put("signedIn", true)
      put("accountId", id)
      put("displayName", name)
      put("initials", PampaAccountClient.initialsOf(name))
      put("sessionKind", "normal")
      put("recovery", true)
    }
  } ?: buildJsonObject {
    put("signedIn", false)
    if (remoteExitAt > 0) put("remoteExitAt", remoteExitAt)
    accountOpen?.let { put(AccountProtocol.KEY_ACCOUNT_OPEN, it) }
  }

  private fun token(request: JsonObject): JsonObject {
    val id = account ?: return fail("signed_out")
    val audience = (request["audience"] as? JsonPrimitive)?.content
    val scopes = (request["scopes"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet().orEmpty()
    if (audience != "sync" || scopes.isEmpty() || !allowed.containsAll(scopes)) return fail("not_allowed")
    if (disconnected) return fail("disconnected")
    val slot = "$id|$audience|${scopes.sorted().joinToString(" ")}"
    // R-08 · Come AccountSession.appToken: un token rifiutato dal server, se e' quello in cache, si dimentica.
    val rejected = (request[AccountProtocol.KEY_REJECTED_TOKEN] as? JsonPrimitive)?.content
    cache[slot]?.let { if (rejected != null && AccountProtocol.tokenFingerprint(it) == rejected) cache.remove(slot) }
    val cached = cache[slot]?.let { t -> issued[t]?.takeIf { it.expiresAtElapsed - 60_000 > elapsed }?.let { t to it } }
    val (token, claims) = cached ?: run {
      if (offline) return fail("offline")
      val t = "tok-$device-${++counter}"
      val c = FakeAccountToken(id, appPackage, audience, scopes, elapsed + expiresInSeconds * 1000, device)
      issued[t] = c
      cache[slot] = t
      t to c
    }
    return decorate(buildJsonObject {
      put("ok", true)
      put("token", token)
      put("expiresIn", ((claims.expiresAtElapsed - elapsed) / 1000).coerceAtLeast(0))
      if (omitAccountId > 0) omitAccountId-- else put("accountId", id)
    })
  }

  private fun appKey(request: JsonObject): JsonObject {
    val id = account ?: return fail("signed_out")
    val purpose = (request["purpose"] as? JsonPrimitive)?.content
    val scope = when (purpose) {
      "app" -> "sync.data"
      "backup" -> "sync.backup"
      else -> return fail("not_allowed")
    }
    if (scope !in allowed) return fail("not_allowed")
    if (!e2e) return fail("no_e2e")
    if (locked) return fail("locked")
    val current = epochs[id] ?: 1
    return decorate(buildJsonObject {
      put("ok", true)
      put("current", current)
      putJsonArray("keys") {
        for (e in 1..current) addJsonObject { put("epoch", e); put("key", PampaBase64.encode(key(id, purpose, e))) }
      }
      if (omitAccountId > 0) omitAccountId-- else put("accountId", id)
    })
  }

  private fun decorate(o: JsonObject): JsonObject = JsonObject(
    o + mapOf(
      "protocol" to JsonPrimitive(AccountProtocol.PROTOCOL),
      "capabilities" to JsonArray(AccountProtocol.CAPABILITIES.map(::JsonPrimitive)),
    ),
  )

  private fun fail(reason: String): JsonObject = decorate(buildJsonObject {
    put("ok", false)
    put("reason", reason)
  })

  companion object {
    /** Il pacchetto dello Store finto: quello vero, come lo vede il cliente. */
    const val PACKAGE = "com.pampa.store"
  }
}

/** F10.9 · E-149 · Un token dato da [FakeAccountStore]: di quale account e app, per quale pubblico e ambiti, fino a quando. */
data class FakeAccountToken(
  val accountId: String,
  val packageName: String,
  val audience: String,
  val scopes: Set<String>,
  val expiresAtElapsed: Long,
  /** Il telefono che l'ha avuto ([FakeAccountStore.device]): il server finto conta i limiti al minuto per telefono. */
  val device: String = "",
)
