<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/account-sync.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-account-sync

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-account-sync/account/sync/PampaAppSync.kt`

- `class PampaAppTokens(private val request: suspend (rejected: String?) -> TokenResult, private val expectedAccount: suspend () -> String? = { null }, private val elapsed: () -> Long = { SystemClock.elapsedRealtime() }, private val marginMillis: Long = 60_000)` — F10.9 · E-145 · Il token `sync.data` di un'app, chiesto allo Store e tenuto **solo in memoria** finche' manca piu' di [marginMillis] alla scadenza; poi se ne chiede un altro, da solo. Un `401 unauthorized` del server lo butta ([invalidate]) e il relay riprova una volta: la richiesta dopo porta allo Store l'impronta del token rifiutato ([request] col token rifiutato, R-08), cosi' lo Store non ridà quello che ha in cac…
  - `suspend fun token(): String` — Il token da usare adesso, rinnovato se serve.
  - `val accountId: String? get()` — L'account dell'ultimo token, se lo Store l'ha detto (R36, FW-12).
  - `fun invalidate()` — Il server ha rifiutato il token: al prossimo giro se ne chiede un altro, e lo Store sa quale non ridare (R-08).
  - `companion object`
    - `const val ACCOUNT_CHANGED` — FW-12 · Il codice di `SyncFailure.Rejected` quando token o chiavi sono di un altro account.
    - `const val ACCOUNT_UNKNOWN` — FW-12 · R-06 · Il codice quando lo Store non dice di quale account sono token o chiavi, col registro legato.
- `class PampaSyncSealer(private val packageName: String, private val keys: suspend () -> AppKeyResult, private val expectedAccount: suspend () -> String? = { null }, private val collectionOf: (SyncSpaceId) -> String = { it.value }) : SyncSealer` — F10.9 · E-145 · Il sigillo dei dati di un'app fra i suoi dispositivi: [PampaRecordCipher] (la busta `{v,e,alg,n,c}` di `e2e.json` con i dati associati `accountId|pacchetto|raccolta|idRiga|versione`) con le chiavi `appKey(APP)` dello Store, una per epoca. Il server non puo' spostare una riga su un'altra, ne' rimettere una versione vecchia (K4, M12).
  - `suspend fun currentEpoch(): Int` — L'epoca con cui si scrive oggi: serve al relay per le cancellazioni senza contenuto.
- `class PampaAppSync(val packageName: String, private val tokenSource: suspend (rejected: String?) -> TokenResult, private val keySource: suspend (KeyPurpose) -> AppKeyResult, private val server: PampaServerCalls = PampaServerClient(), private val elapsed: () -> Long = { SystemClock.elapsedRealtime() })` — F10.9 · E-145 · L'Account Pampa per i dati di un'app: il relay e il sigillo di `sync.data` per `engine-sync`, quelli che il KDoc di `FluidSync` promette (`account.syncRelay()`, `account.syncSealer()`).
  - `suspend fun boundAccount(): String?` — L'account a cui e' legato il registro ([bind]), o `null` se non e' legato a nessuno. Dalla memoria del registro (`FluidSync.accountLinkNow`): niente transazione a ogni riga (R-14).
  - `fun bind(sync: FluidSync)` — FW-12 · Lega il relay e il sigillo al registro [sync]: lavorano solo per l'account a cui e' collegato.
  - `val tokens: PampaAppTokens` — Il token `sync.data`, che si rinnova da solo.
  - `fun syncSealer(): PampaSyncSealer` — Il sigillo per `FluidSync.open` (uno per processo).
  - `fun syncRelay(): PampaSyncRelay` — Il relay per `FluidSync.open`, sulle raccolte dell'app (`/v1/sync/{raccolta}`).
  - `fun collectionOf(space: SyncSpaceId): String` — La raccolta di uno spazio: lo stesso nome, se il server lo accetta ([COLLECTION], e mai [STORE_COLLECTION]). Altrimenti `bad_collection`, prima della rete.
  - `companion object`
    - `const val AUDIENCE` — Il pubblico e l'ambito del token (`apps.json`).
    - `const val SCOPE_DATA`
    - `const val SCOPE_BACKUP`
    - `val COLLECTION` — I nomi che il server accetta per una raccolta `sync.data`: minuscole, cifre, `_ . -`, al piu' 64.
    - `const val STORE_COLLECTION` — La raccolta che il server riserva allo Store.
    - `const val BAD_COLLECTION` — Il codice di `SyncFailure.Rejected` per uno spazio che non puo' essere una raccolta.
    - `fun of(context: Context): PampaAppSync` — Quello del processo, col cliente di [PampaAccount] e il server di serie.
- `sealed interface SyncAlignment` — F10.9 · Q-36, Q-39 · Cosa ha fatto [PampaSyncAccount.align].
  - `data object Unchanged : SyncAlignment` — Il registro e' gia' dove deve stare.
  - `data class Attached(val account: String, val merged: Boolean) : SyncAlignment` — Collegato ad [account]; [merged] dice se i dati di questo telefono si uniscono ai suoi.
  - `data object Detached : SyncAlignment` — Staccato: nessuno e' dentro (uscita volontaria). I dati restano sul telefono.
- `data class SyncMergeQuestion(val previous: String, val next: String, val localOnly: Map<SyncSpaceId, Int>)` — F10.9 · Q-39 · R-02 · La domanda «Unisci» o «Non unire» quando si entra con un account diverso dall'ultimo: da [previous] a [next], con [localOnly], quanti elementi di ogni spazio esistono **solo su questo telefono** (`FluidSync.localOnlyCounts`) e andranno persi con «Non unire». Decisione di Alessio (13/12/2026): «Si tolgono, con l'avviso»: la domanda li dice col numero.
  - `val localOnlyTotal: Int get()` — Quanti elementi in tutto andranno persi con «Non unire».
- `object PampaSyncAccount` — F10.9 · Q-36, Q-38, Q-39 · Il registro di `engine-sync` che segue l'account dello Store.
  - `suspend fun align(sync: FluidSync, state: AccountState, askMerge: suspend (SyncMergeQuestion) -> Boolean): SyncAlignment` — Porta il registro [sync] dove dice [state]: - **entrato** (Q-36): si collega subito, senza chiedere niente se e' il primo account o lo stesso di prima (unione normale, Q-38); con un account diverso dall'ultimo chiede [askMerge] (Q-39, «Unisci» o «Non unire») con il conto dei dati che esistono solo qui ([SyncMergeQuestion.localOnly]): «Non unire» li toglie;

## `engine-account-sync/account/sync/PampaBackups.kt`

- `sealed interface PampaBackupOutcome` — F10.9 · E-146 · Com'e' andato [PampaBackupJob.backUp]: gli esiti di `StoreBackupJob.Outcome`, piu' l'attesa e lo Store.
  - `data class Uploaded(val n: Long, val bytes: Int) : PampaBackupOutcome` — Caricato come backup numero [n], di [bytes] byte cifrati.
  - `data object Unchanged : PampaBackupOutcome` — Uguale all'ultimo caricato per questo account e questa epoca: non parte.
  - `data object NoE2e : PampaBackupOutcome` — La cifratura dell'account non e' partita: niente backup (R1).
  - `data object Locked : PampaBackupOutcome` — Le chiavi sono chiuse (telefono non sbloccato dall'accensione, o serve una porta): si riprova dopo.
  - `data object SignedOut : PampaBackupOutcome`
  - `data object NoStore : PampaBackupOutcome`
  - `data object Offline : PampaBackupOutcome`
  - `data class RetryLater(val afterMillis: Long) : PampaBackupOutcome` — Il server ha detto di aspettare (`429`): [afterMillis].
  - `data class Failed(val code: String) : PampaBackupOutcome` — Il server o lo Store hanno detto no: [code] (`backup_order`, `quota_exceeded`, `too_large`, `not_allowed`…).
- `sealed interface PampaRestoreOutcome` — F10.9 · E-146 · Com'e' andato [PampaBackupJob.restore].
  - `data class Restored(val n: Long, val schema: Int, val createdAt: Long) : PampaRestoreOutcome` — Rimesso il backup [n] (lo [schema] dell'app, scritto a [createdAt]): l'app l'ha avuto con `PampaBackupSource.restore`.
  - `data object NotFound : PampaRestoreOutcome`
  - `data object NoE2e : PampaRestoreOutcome`
  - `data object Locked : PampaRestoreOutcome`
  - `data object SignedOut : PampaRestoreOutcome`
  - `data object NoStore : PampaRestoreOutcome`
  - `data object Offline : PampaRestoreOutcome`
  - `data class RetryLater(val afterMillis: Long) : PampaRestoreOutcome`
  - `data class Failed(val code: String) : PampaRestoreOutcome` — Non si apre (un altro account, un'altra app, un numero scambiato) o il server ha detto no: [code].
- `class PampaBackupJob(private val packageName: String, private val appVersion: String, private val tokenSource: suspend () -> TokenResult, private val keySource: suspend () -> AppKeyResult, private val server: PampaServerCalls, private val stateDir: File, private val now: () -> Long = System::currentTimeMillis)` — F10.9 · E-146 · Il backup di un'app (`b\chiavi.md` § 7): la lista dell'app ([PampaBackupSource]) chiusa con [dev.antigravity.fluidengine.account.backup.PampaBackupFormat] sotto `K_bak(app, epoca)` dello Store, caricata sul server col token `sync.backup`.
  - `suspend fun backUp(source: PampaBackupSource): PampaBackupOutcome` — Fa il backup di [source] se e' cambiato.
  - `suspend fun restore(n: Long, source: PampaBackupSource): PampaRestoreOutcome` — Rimette il backup [n] con [source].
- `object PampaBackups` — F10.9 · E-146 · Il backup dell'app con l'account dello Store: [backUp] e [restore] col cliente di [PampaAccount], e il lavoro di ogni giorno ([schedule]) per l'`Application` che implementa [PampaBackupHost].
  - `const val WORK_NAME` — Il nome del lavoro di ogni giorno.
  - `fun job(context: Context, server: PampaServerCalls = PampaServerClient()): PampaBackupJob` — Il lavoro dell'app, col cliente di [PampaAccount] e il server di serie. Lo stato sta in `noBackupFilesDir`.
  - `suspend fun backUp(context: Context, source: PampaBackupSource): PampaBackupOutcome`
  - `suspend fun restore(context: Context, n: Long, source: PampaBackupSource): PampaRestoreOutcome`
  - `fun schedule(context: Context)` — Il backup una volta al giorno, con la rete, un lavoro solo. Si chiama dopo l'ingresso (Q-36: acceso di serie).
  - `fun cancel(context: Context)` — All'uscita dall'account, o se la persona spegne il backup.
  - `const val RETRY_NAME` — Il nome del lavoro unico che riprova dopo l'attesa chiesta dal server (R-11).
  - `fun retryAfter(context: Context, afterMillis: Long)` — R-11 · Un giro solo, dopo [afterMillis] (il `retryAfter` di un `429`), con la rete.
- `interface PampaBackupHost` — F10.9 · E-146 · L'`Application` che vuole il backup di ogni giorno da la sua lista qui.
  - `fun pampaBackupSource(): PampaBackupSource?` — La lista dell'app, o `null` se il backup e' spento.
- `class PampaBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params)` — F10.9 · E-146 · Il lavoro di WorkManager: [PampaBackups.backUp] una volta al giorno (R-11): - `Offline` riprova col backoff di WorkManager (la rete e' gia' un vincolo); - `RetryLater` (il `429` col suo `retryAfter`) non ribussa prima: un lavoro unico parte dopo l'attesa chiesta dal server;

## `engine-account-sync/account/sync/PampaServer.kt`

- `interface PampaServerError` — F10.9 · Un errore del server dell'account, col codice del contratto (`errors.json`): [status] HTTP, [code] (`quota_exceeded`, `backup_order`, `rate_limited`…), il dettaglio [reason] quando c'e', e l'attesa chiesta da un `429`. Lo e' [PampaServerException]; l'adattatore dello Store traduce il suo `AccountServerException` in questa.
  - `val status: Int`
  - `val code: String`
  - `val reason: String?`
  - `val retryAfterSeconds: Long?`
- `class PampaServerException(override val status: Int, override val code: String, message: String, override val reason: String? = null, override val retryAfterSeconds: Long? = null) : Exception(message), PampaServerError` — F10.9 · L'errore del server visto da un'app ([PampaServerError]). Il messaggio e' la frase del contratto.
- `interface PampaServerCalls` — F10.9 · Le chiamate al server dell'account che servono al relay e al backup di un'app. Un errore di rete e' [IOException]; una risposta d'errore e' un'eccezione che e' anche [PampaServerError]. Le implementazioni: il cliente di serie ([PampaServerClient]), l'adattatore del cliente dello Store (`engine-account-host`) e il server finto delle prove (`FakePampaServer` di `engine-account-testing`).
  - `suspend fun call(method: String, path: String, json: JsonObject?, token: String?, headers: Map<String, String>): JsonObject` — Una richiesta JSON. [token] e' il token dell'app; [headers] quelle del contratto (idempotenza, epoca).
  - `suspend fun upload(method: String, path: String, bytes: ByteArray, token: String, headers: Map<String, String>): JsonObject` — Un corpo binario (un backup, una riga grande).
  - `suspend fun download(path: String, token: String): ByteArray` — Un corpo binario dal server.
  - `fun serverNow(): Long` — L'ora del server stimata, in millisecondi (0 se non si sa).
- `class PampaHttpRequest(val method: String, val path: String, val headers: Map<String, String> = emptyMap(), val body: ByteArray? = null, val contentType: String? = null)` — F10.9 · Una richiesta HTTP gia' pronta: niente segreti nell'indirizzo (critica S14).
- `class PampaHttpResponse(val status: Int, val body: ByteArray, val serverTimeMillis: Long? = null)` — F10.9 · La risposta: lo stato, il corpo grezzo e l'ora del server se l'ha detta (`Date`).
- `fun interface PampaHttp` — F10.9 · Il trasporto HTTP, sostituibile nelle prove. Un errore di rete e' [IOException].
  - `suspend fun execute(baseUrl: String, request: PampaHttpRequest): PampaHttpResponse`
  - `companion object`
    - `val Default: PampaHttp` — Di serie `HttpURLConnection`: niente cache, niente redirect seguiti, tempi brevi.
- `class PampaServerClient(private val baseUrl: String = DEFAULT_BASE_URL, private val http: PampaHttp = PampaHttp.Default, private val wall: () -> Long = System::currentTimeMillis) : PampaServerCalls` — F10.9 · Il cliente del server dell'account per un'app (`account.pampa-apps.com`): compone le richieste col token dell'app, aggiunge le intestazioni e traduce le risposte d'errore in [PampaServerException]. Non tiene token: li da' chi chiama (lo Store, attraverso `engine-account`).
  - `companion object`
    - `const val DEFAULT_BASE_URL` — Il server dell'Account Pampa.
- `object PampaHeaders` — F10.9 · Le intestazioni del contratto che servono alle app (`routes.json`, `headers`).
  - `const val IDEMPOTENCY_KEY`
  - `const val BACKUP_EPOCH`

## `engine-account-sync/account/sync/PampaSyncRelay.kt`

- `class PampaSyncRelay(private val server: PampaServerCalls, private val token: suspend () -> String, private val collectionOf: (SyncSpaceId) -> String = { it.value }, private val allowBlobs: Boolean = false, private val currentEpoch: suspend () -> Int, private val renewToken: (() -> Unit)? = null) : SyncSnapshotRelay` — F10.9 · E-145 · Il relay di `engine-sync` sopra le righe cifrate del server (`b\api.md` § 4.10; F10.3, `src\routes\sync.ts`): `GET` e `POST /v1/sync/{raccolta}` col token di un'app. Il server vede solo byte sigillati, versioni e numeri d'ordine. E' quello che lo Store usa per i luoghi dalla F10.8 (`AccountSyncRelay`, che ora lo usa da qui) e che un'app usa per i suoi dati ([PampaAppSync.syncRelay]).
  - `companion object`
    - `fun failureOf(e: PampaServerError): SyncFailure` — La traduzione di un errore del server in un [SyncFailure] di `engine-sync`.
