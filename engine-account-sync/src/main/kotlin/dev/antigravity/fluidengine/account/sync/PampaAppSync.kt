package dev.antigravity.fluidengine.account.sync

import android.content.Context
import android.os.SystemClock
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.AppKeyResult
import dev.antigravity.fluidengine.account.KeyPurpose
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.TokenResult
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.account.crypto.PampaRecordCipher
import dev.antigravity.fluidengine.sync.FluidSync
import dev.antigravity.fluidengine.sync.SyncFailure
import dev.antigravity.fluidengine.sync.SyncRelayException
import dev.antigravity.fluidengine.sync.SyncSealContext
import dev.antigravity.fluidengine.sync.SyncSealException
import dev.antigravity.fluidengine.sync.SyncSealedPayload
import dev.antigravity.fluidengine.sync.SyncSealer
import dev.antigravity.fluidengine.sync.SyncSpaceId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * F10.9 · E-145 · Il token `sync.data` di un'app, chiesto allo Store e tenuto **solo in memoria** finche' manca piu' di
 * [marginMillis] alla scadenza; poi se ne chiede un altro, da solo. Un `401 unauthorized` del server lo butta
 * ([invalidate]) e il relay riprova una volta: la richiesta dopo porta allo Store l'impronta del token rifiutato
 * ([request] col token rifiutato, R-08), cosi' lo Store non ridà quello che ha in cache.
 *
 * Gli esiti dello Store diventano errori di `engine-sync` ([SyncRelayException]): `Offline` e' [SyncFailure.Offline];
 * `Unavailable` (lo Store non ha risposto) e' [SyncFailure.RetryLater]; gli altri sono [SyncFailure.Rejected] con
 * `signed_out`, `not_allowed`, `app_disconnected`, `no_store`.
 *
 * FW-12: con il registro legato a un account ([expectedAccount]) un token di un altro account e' `account_changed`, e un
 * token **senza** account (lo Store lo toglie quando l'account cambia mentre risponde, R-06) si richiede una volta; se
 * l'account manca ancora e' `account_unknown`. Non parte niente.
 */
class PampaAppTokens(
  private val request: suspend (rejected: String?) -> TokenResult,
  private val expectedAccount: suspend () -> String? = { null },
  private val elapsed: () -> Long = { SystemClock.elapsedRealtime() },
  private val marginMillis: Long = 60_000,
) {
  private val lock = Mutex()
  @Volatile private var held: TokenResult.Ok? = null
  @Volatile private var rejected: String? = null

  /** Il token da usare adesso, rinnovato se serve. */
  suspend fun token(): String = lock.withLock {
    val expected = expectedAccount()
    held?.let { t ->
      // Un token ancora buono, dello stesso account del registro. Uno dell'account di prima (il registro e' passato a un
      // altro) si butta e se ne chiede uno nuovo.
      val sameAccount = expected == null || t.accountId == expected
      if (sameAccount && t.expiresAtElapsed - marginMillis > elapsed()) return@withLock t.token
    }
    held = null
    var t = ask()
    if (expected != null && t.accountId == null) t = ask()
    if (expected != null && t.accountId == null) {
      throw SyncRelayException(SyncFailure.Rejected(ACCOUNT_UNKNOWN, "lo Store non dice di quale account è il token"))
    }
    if (expected != null && t.accountId != expected) {
      throw SyncRelayException(SyncFailure.Rejected(ACCOUNT_CHANGED, "il token è di un altro account"))
    }
    held = t
    t.token
  }

  private suspend fun ask(): TokenResult.Ok {
    val r = request(rejected)
    rejected = null
    return when (r) {
      is TokenResult.Ok -> r
      TokenResult.Offline -> throw SyncRelayException(SyncFailure.Offline)
      TokenResult.SignedOut -> throw SyncRelayException(SyncFailure.Rejected("signed_out", "nessuno è entrato nell'account"))
      TokenResult.NotAllowed -> throw SyncRelayException(SyncFailure.Rejected("not_allowed", "quest'app non può avere sync.data"))
      TokenResult.Disconnected -> throw SyncRelayException(SyncFailure.Rejected("app_disconnected", "app scollegata dall'account"))
      is TokenResult.Unavailable ->
        if (r.reason == "no_store") throw SyncRelayException(SyncFailure.Rejected("no_store", "Pampa Store non c'è"))
        else throw SyncRelayException(SyncFailure.RetryLater(60_000))
    }
  }

  /** L'account dell'ultimo token, se lo Store l'ha detto (R36, FW-12). */
  val accountId: String? get() = held?.accountId

  /** Il server ha rifiutato il token: al prossimo giro se ne chiede un altro, e lo Store sa quale non ridare (R-08). */
  fun invalidate() {
    held?.let { rejected = it.token }
    held = null
  }

  companion object {
    /** FW-12 · Il codice di `SyncFailure.Rejected` quando token o chiavi sono di un altro account. */
    const val ACCOUNT_CHANGED = "account_changed"

    /** FW-12 · R-06 · Il codice quando lo Store non dice di quale account sono token o chiavi, col registro legato. */
    const val ACCOUNT_UNKNOWN = "account_unknown"
  }
}

/**
 * F10.9 · E-145 · Il sigillo dei dati di un'app fra i suoi dispositivi: [PampaRecordCipher] (la busta `{v,e,alg,n,c}` di
 * `e2e.json` con i dati associati `accountId|pacchetto|raccolta|idRiga|versione`) con le chiavi `appKey(APP)` dello
 * Store, una per epoca. Il server non puo' spostare una riga su un'altra, ne' rimettere una versione vecchia (K4, M12).
 *
 * - L'account e' quello delle chiavi (R36, FW-12). Con il registro legato ([expectedAccount]) le chiavi di un altro
 *   account, o **senza** account (R-06), si richiedono una volta e poi si rifiutano: niente sigillo con le chiavi di uno
 *   e i dati associati dell'altro. Senza registro legato, e senza account nelle chiavi, non si sigilla.
 * - Le chiavi stanno in memoria; un'epoca che manca (una rotazione) le fa richiedere una volta.
 * - Senza chiavi il sigillo non si fa: [SyncSealException], e lo stato di `engine-sync` dice «le modifiche aspettano la
 *   chiave dell'account» (`SyncPhrases.waitingForKey`). `Locked` (R-07) vuol dire due cose che lo Store non distingue:
 *   il telefono non ancora sbloccato dall'accensione, oppure le chiavi di lavoro di quest'app **mai ricavate** dallo
 *   Store (un'app installata dopo l'ingresso, finche' lo Store non chiama `refreshWorkKeys`). In tutti e due i casi si
 *   riprova al prossimo giro, e subito all'avviso `keys` dello Store.
 */
class PampaSyncSealer(
  private val packageName: String,
  private val keys: suspend () -> AppKeyResult,
  private val expectedAccount: suspend () -> String? = { null },
  private val collectionOf: (SyncSpaceId) -> String = { it.value },
) : SyncSealer {
  private val lock = Mutex()
  private var cached: AppKeyResult.Ok? = null
  private var cipher: PampaRecordCipher? = null
  private var cipherAccount: String? = null

  private suspend fun load(refresh: Boolean): AppKeyResult.Ok = lock.withLock {
    cached?.takeIf { !refresh }?.let { return@withLock it }
    when (val r = keys()) {
      is AppKeyResult.Ok -> r.also { cached = it }
      AppKeyResult.NoE2e -> throw SyncSealException("la cifratura dell'account non è partita")
      AppKeyResult.Locked -> throw SyncSealException(
        "le chiavi dell'app non sono pronte: telefono non ancora sbloccato, o chiavi non ancora ricavate dallo Store",
      )
      AppKeyResult.NeedsDoor -> throw SyncSealException("lo Store deve aprire una porta per le chiavi")
      AppKeyResult.NotAllowed -> throw SyncSealException("quest'app non può avere le chiavi dei dati")
      AppKeyResult.SignedOut -> throw SyncSealException("nessuno è entrato nell'account")
      AppKeyResult.NoStore -> throw SyncSealException("Pampa Store non c'è")
    }
  }

  /** Le chiavi da usare: quelle in memoria se sono dell'account del registro, altrimenti richieste allo Store. */
  private suspend fun keysFor(expected: String?, refresh: Boolean = false): AppKeyResult.Ok {
    var k = load(refresh)
    if (expected != null && k.accountId != expected && !refresh) k = load(refresh = true)
    // FW-12 · Le chiavi di un altro account, o di un account che non si sa, non sigillano ne' aprono le righe di questo
    // registro.
    if (expected != null && k.accountId != expected) {
      lock.withLock { cached = null }
      throw SyncSealException(if (k.accountId == null) "lo Store non dice di quale account sono le chiavi" else "le chiavi sono di un altro account")
    }
    return k
  }

  private suspend fun cipherFor(k: AppKeyResult.Ok, expected: String?): PampaRecordCipher {
    val account = k.accountId ?: expected ?: throw SyncSealException("non so di quale account sono le chiavi")
    return lock.withLock {
      cipher?.takeIf { cipherAccount == account } ?: PampaRecordCipher(account, packageName).also {
        cipher = it
        cipherAccount = account
      }
    }
  }

  /** L'epoca con cui si scrive oggi: serve al relay per le cancellazioni senza contenuto. */
  suspend fun currentEpoch(): Int = keysFor(expectedAccount()).current

  override suspend fun seal(context: SyncSealContext, plaintext: ByteArray): SyncSealedPayload {
    val expected = expectedAccount()
    val k = keysFor(expected)
    val field = try {
      cipherFor(k, expected).seal(k.currentKey, k.current, collectionOf(context.space), context.recordId, context.version, plaintext)
    } catch (e: PampaCryptoException) {
      throw SyncSealException("la riga ${context.recordId} non si sigilla", e)
    }
    return SyncSealedPayload(PampaBase64.decode(field), k.current)
  }

  override suspend fun open(context: SyncSealContext, payload: SyncSealedPayload): ByteArray {
    val expected = expectedAccount()
    var k = keysFor(expected)
    // Una riga di un'epoca che non ho (un altro dispositivo ha ruotato): le chiavi si richiedono una volta.
    if (payload.keyVersion > 0 && payload.keyVersion !in k.keys) k = keysFor(expected, refresh = true)
    return try {
      cipherFor(k, expected).open({ k.keys[it] }, collectionOf(context.space), context.recordId, context.version, PampaBase64.encode(payload.bytes))
    } catch (e: PampaCryptoException) {
      throw SyncSealException("la riga ${context.recordId} non si apre o non è al suo posto (K4)", e)
    }
  }
}

/**
 * F10.9 · E-145 · L'Account Pampa per i dati di un'app: il relay e il sigillo di `sync.data` per `engine-sync`, quelli
 * che il KDoc di `FluidSync` promette (`account.syncRelay()`, `account.syncSealer()`).
 *
 * ```kotlin
 * val account = PampaAppSync.of(context)
 * val sync = FluidSync.open(context, relay = account.syncRelay(), sealer = account.syncSealer(), config = SyncConfig(pushBatchSize = 40))
 * account.bind(sync)
 * ```
 *
 * - Il token e' quello dello Store per `sync` con l'ambito `sync.data` ([PampaAppTokens]): si chiede al primo accesso e
 *   si rinnova da solo. **Nessun passo di consenso dell'app** (Q-36): basta essere entrati nello Store, avere l'app nella
 *   tabella dello Store con `sync.data` e la sua firma, e la cifratura partita (vedi la scheda `moduli/account-sync.md`).
 * - Ogni spazio di `engine-sync` e' una raccolta del server: l'identificativo dello spazio e' il nome della raccolta
 *   (minuscole, cifre, `_ . -`, al piu' 64 caratteri; `places` e' dello Store). Uno spazio con un altro nome si rifiuta
 *   (`bad_collection`) prima della rete.
 * - Legato al registro con [bind]: un token o delle chiavi di un altro account non scrivono nel registro di questo
 *   (FW-12, `account_changed`). Il cambio d'account si fa con [PampaSyncAccount.align].
 */
class PampaAppSync(
  val packageName: String,
  private val tokenSource: suspend (rejected: String?) -> TokenResult,
  private val keySource: suspend (KeyPurpose) -> AppKeyResult,
  private val server: PampaServerCalls = PampaServerClient(),
  private val elapsed: () -> Long = { SystemClock.elapsedRealtime() },
) {
  /** Con il cliente dell'account di `engine-account` ([PampaAccount.client]). */
  constructor(client: PampaAccountClient, packageName: String, server: PampaServerCalls = PampaServerClient(), elapsed: () -> Long = { SystemClock.elapsedRealtime() }) :
    this(packageName, { rejected -> client.token(AUDIENCE, setOf(SCOPE_DATA), rejected) }, { client.appKey(it) }, server, elapsed)

  @Volatile private var bound: FluidSync? = null

  /**
   * L'account a cui e' legato il registro ([bind]), o `null` se non e' legato a nessuno. Dalla memoria del registro
   * (`FluidSync.accountLinkNow`): niente transazione a ogni riga (R-14).
   */
  suspend fun boundAccount(): String? = bound?.let { (it.accountLinkNow ?: it.accountLink()).attached }

  /** FW-12 · Lega il relay e il sigillo al registro [sync]: lavorano solo per l'account a cui e' collegato. */
  fun bind(sync: FluidSync) {
    bound = sync
  }

  /** Il token `sync.data`, che si rinnova da solo. */
  val tokens: PampaAppTokens = PampaAppTokens(tokenSource, { boundAccount() }, elapsed)

  private val sealer: PampaSyncSealer by lazy { PampaSyncSealer(packageName, { keySource(KeyPurpose.APP) }, { boundAccount() }, ::collectionOf) }

  /** Il sigillo per `FluidSync.open` (uno per processo). */
  fun syncSealer(): PampaSyncSealer = sealer

  /** Il relay per `FluidSync.open`, sulle raccolte dell'app (`/v1/sync/{raccolta}`). */
  fun syncRelay(): PampaSyncRelay =
    PampaSyncRelay(server, tokens::token, ::collectionOf, allowBlobs = false, currentEpoch = { sealer.currentEpoch() }, renewToken = tokens::invalidate)

  /**
   * La raccolta di uno spazio: lo stesso nome, se il server lo accetta ([COLLECTION], e mai [STORE_COLLECTION]).
   * Altrimenti `bad_collection`, prima della rete.
   */
  fun collectionOf(space: SyncSpaceId): String {
    val name = space.value
    if (!COLLECTION.matches(name) || name == STORE_COLLECTION) {
      throw SyncRelayException(SyncFailure.Rejected(BAD_COLLECTION, "«$name» non è una raccolta sync.data: minuscole, cifre, _ . -, al più 64"))
    }
    return name
  }

  companion object {
    /** Il pubblico e l'ambito del token (`apps.json`). */
    const val AUDIENCE = "sync"
    const val SCOPE_DATA = "sync.data"
    const val SCOPE_BACKUP = "sync.backup"

    /** I nomi che il server accetta per una raccolta `sync.data`: minuscole, cifre, `_ . -`, al piu' 64. */
    val COLLECTION = Regex("[a-z0-9_.-]{1,64}")

    /** La raccolta che il server riserva allo Store. */
    const val STORE_COLLECTION = "places"

    /** Il codice di `SyncFailure.Rejected` per uno spazio che non puo' essere una raccolta. */
    const val BAD_COLLECTION = "bad_collection"

    @Volatile private var instance: PampaAppSync? = null

    /** Quello del processo, col cliente di [PampaAccount] e il server di serie. */
    fun of(context: Context): PampaAppSync = instance ?: synchronized(this) {
      instance ?: PampaAppSync(PampaAccount.client(context), context.applicationContext.packageName).also { instance = it }
    }
  }
}

/** F10.9 · Q-36, Q-39 · Cosa ha fatto [PampaSyncAccount.align]. */
sealed interface SyncAlignment {
  /** Il registro e' gia' dove deve stare. */
  data object Unchanged : SyncAlignment
  /** Collegato ad [account]; [merged] dice se i dati di questo telefono si uniscono ai suoi. */
  data class Attached(val account: String, val merged: Boolean) : SyncAlignment
  /** Staccato: nessuno e' dentro (uscita volontaria). I dati restano sul telefono. */
  data object Detached : SyncAlignment
}

/**
 * F10.9 · Q-39 · R-02 · La domanda «Unisci» o «Non unire» quando si entra con un account diverso dall'ultimo: da
 * [previous] a [next], con [localOnly], quanti elementi di ogni spazio esistono **solo su questo telefono**
 * (`FluidSync.localOnlyCounts`) e andranno persi con «Non unire». Decisione di Alessio (13/12/2026): «Si tolgono, con
 * l'avviso»: la domanda li dice col numero.
 *
 * ```kotlin
 * PampaSyncAccount.align(sync, state) { q ->
 *   val lost = q.localOnly[SyncSpaceId("preferiti")] ?: 0
 *   val warning = if (lost > 0) "$lost preferiti non sono salvati in nessun account e andranno persi." else null
 *   askMergeDialog(q.next, warning)                     // true = «Unisci», false = «Non unire»
 * }
 * ```
 */
data class SyncMergeQuestion(val previous: String, val next: String, val localOnly: Map<SyncSpaceId, Int>) {
  /** Quanti elementi in tutto andranno persi con «Non unire». */
  val localOnlyTotal: Int get() = localOnly.values.sum()
}

/**
 * F10.9 · Q-36, Q-38, Q-39 · Il registro di `engine-sync` che segue l'account dello Store.
 */
object PampaSyncAccount {
  /**
   * Porta il registro [sync] dove dice [state]:
   * - **entrato** (Q-36): si collega subito, senza chiedere niente se e' il primo account o lo stesso di prima (unione
   *   normale, Q-38); con un account diverso dall'ultimo chiede [askMerge] (Q-39, «Unisci» o «Non unire») con il conto dei
   *   dati che esistono solo qui ([SyncMergeQuestion.localOnly]): «Non unire» li toglie;
   * - **uscito** da se': si stacca, i dati restano (l'uscita da remoto la fa `onWiped`, vedi la scheda);
   * - senza Store o con uno Store vecchio non tocca niente.
   *
   * Si chiama all'avvio e a ogni cambio di `PampaAccount.state`. Ripetibile.
   */
  suspend fun align(sync: FluidSync, state: AccountState, askMerge: suspend (SyncMergeQuestion) -> Boolean): SyncAlignment {
    val link = sync.accountLink()
    return when (state) {
      is AccountState.SignedIn -> {
        val account = state.profile.id.takeIf { it.isNotBlank() } ?: return SyncAlignment.Unchanged
        if (link.attached == account) return SyncAlignment.Unchanged
        val previous = link.attached ?: link.last
        val merge = if (previous == null || previous == account) true else askMerge(SyncMergeQuestion(previous, account, sync.localOnlyCounts()))
        sync.attach(account, merge)
        SyncAlignment.Attached(account, merge)
      }
      AccountState.SignedOut -> {
        if (link.attached == null && (link.detached || link.last == null)) return SyncAlignment.Unchanged
        sync.detach()
        SyncAlignment.Detached
      }
      is AccountState.NoStore, is AccountState.StoreTooOld -> SyncAlignment.Unchanged
    }
  }
}
