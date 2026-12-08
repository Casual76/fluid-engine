package dev.antigravity.fluidengine.account

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import java.util.TreeMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Il risultato di una chiamata al provider dello Store. */
sealed interface CallResult {
  data class Ok(val json: JsonObject) : CallResult
  /** Lo Store ha rifiutato chi chiama (firma diversa): `SecurityException`. */
  data object Denied : CallResult
  /** Il provider non c'è più (lo Store è stato tolto nel frattempo). */
  data object Missing : CallResult
  data class Failed(val message: String) : CallResult
}

/** La porta verso il provider dello Store: `ContentResolver.call`, sostituibile nelle prove. */
fun interface AccountTransport {
  fun call(authority: String, method: String, request: JsonObject): CallResult

  companion object {
    /** Il trasporto vero, come il cliente del ponte dei tool (`AiToolClient`). */
    fun system(context: Context): AccountTransport = AccountTransport { authority, method, request ->
      val client = runCatching { context.contentResolver.acquireUnstableContentProviderClient(authority) }.getOrNull()
        ?: return@AccountTransport CallResult.Missing
      try {
        val extras = Bundle().apply { putString(AccountProtocol.KEY_JSON, request.toString()) }
        val bundle = client.call(method, null, extras) ?: return@AccountTransport CallResult.Failed("nessuna risposta")
        AccountProtocol.parse(bundle.getString(AccountProtocol.KEY_JSON))?.let { CallResult.Ok(it) } ?: CallResult.Failed("risposta illeggibile")
      } catch (_: SecurityException) {
        CallResult.Denied
      } catch (e: Exception) {
        CallResult.Failed(e.message ?: e.javaClass.simpleName)
      } finally {
        client.close()
      }
    }
  }
}

/** La copia locale dello stato e dell'aspetto, per partire offline e senza aspettare lo Store (`b\architettura.md` § 9.4). */
interface AccountCache {
  suspend fun read(key: String): String?
  suspend fun write(key: String, value: String?)
}

/** Esito della verifica dell'uscita da remoto con lo Store. */
sealed interface RemoteWipeSyncResult {
  /** Stato letto dal vivo e, in caso di uscita remota, pulizia completata e registrata. */
  data class Confirmed(val state: AccountState) : RemoteWipeSyncResult
  /** Lo stato dello Store non è stato confermato. */
  data object Inconclusive : RemoteWipeSyncResult
  /** Lo Store ha indicato un'uscita remota che richiede ancora verifica o pulizia. */
  data object PendingWipe : RemoteWipeSyncResult
}

/** La risposta a `google` (le concessioni Google, scelta N6: si accendono al primo uso vero, non in F10.4). */
sealed interface GoogleTokenResult {
  data class Ok(val accessToken: String, val expiresAtElapsed: Long) : GoogleTokenResult {
    override fun toString(): String = "Ok(…, $expiresAtElapsed)"
  }
  data object NotGranted : GoogleTokenResult
  data object NeedsConsent : GoogleTokenResult
  data object NoPlayServices : GoogleTokenResult
  data object Offline : GoogleTokenResult
  data object SignedOut : GoogleTokenResult
  data object NoStore : GoogleTokenResult
}

/**
 * Il cliente dell'account dentro un'app: trova lo Store ([StoreLocator]), negozia, e chiede. **Non usa mai la rete**
 * (R9): tutto passa dal provider dello Store sul telefono. Non si fida del contenuto dei broadcast: a ogni avviso
 * rilegge dal provider (`b\api.md` § 5.4).
 *
 * Di solito si usa da [PampaAccount]; questa classe c'è per le prove e per chi vuole due configurazioni.
 */
class PampaAccountClient(
  private val locate: () -> StoreHost?,
  private val transport: AccountTransport,
  private val cache: AccountCache? = null,
  private val clientVersion: String = "engine-account/4.0.0",
  private val elapsed: () -> Long = { SystemClock.elapsedRealtime() },
) {
  private val _state = MutableStateFlow<AccountState>(AccountState.NoStore)
  private val _appearance = MutableStateFlow(SharedAppearance.EMPTY)
  private val _grants = MutableStateFlow<Set<String>>(emptySet())
  /** F10.8 · Vero dopo la copia locale o la prima lettura: prima, l'aspetto comune non si sa ancora. */
  private val _ready = MutableStateFlow(false)
  /** F10.8 · Cresce a ogni avviso che può cambiare i luoghi (`places`, `state`, `wiped`): [placesFlow] rilegge. */
  private val placesVersion = MutableStateFlow(0L)
  // La prima lettura e la prima registrazione si passano l'uscita sotto la stessa serratura.
  private val wipeHandlers = mutableListOf<suspend () -> Unit>()
  private var wipePending = false
  /** F10.6 · Chi ascolta gli avvisi `CHANGED` oltre allo stato (le persone: `share`, `people`). */
  private val changeListeners = CopyOnWriteArrayList<suspend (List<String>) -> Unit>()

  /** F10.6 · Un lavoro da fare a ogni avviso `CHANGED`, con i suoi `what` (lo usa [PampaPeople] per `share`). */
  fun addChangeListener(listener: suspend (List<String>) -> Unit) {
    changeListeners += listener
  }

  private val sessionLock = Mutex()
  private var stateLoaded = false
  private var appearanceLoaded = false
  private var signInGeneration = 0L
  private var wipeGeneration = 0L
  private var wipedHandled: Long = 0
  @Volatile private var host: StoreHost? = null
  @Volatile private var capabilities: Set<String> = emptySet()

  val state: StateFlow<AccountState> = _state.asStateFlow()
  val appearance: StateFlow<SharedAppearance> = _appearance.asStateFlow()
  val grants: StateFlow<Set<String>> = _grants.asStateFlow()

  /**
   * F10.8 · Le scelte comuni per quest'app, eccezione compresa ([PampaAppearance.layerOf]); `null` senza Store (R1).
   * Il primo valore arriva dopo la copia locale ([restoreCache]) o la prima lettura, così il tema non lampeggia su
   * quello dell'app prima di passare al comune.
   */
  val sharedLayer: Flow<EngineAppearanceLayer?> = combine(_ready, _state, _appearance) { ready, s, a -> Triple(ready, s, a) }
    .filter { it.first }
    .map { (_, s, a) -> if (s is AccountState.NoStore) null else PampaAppearance.layerOf(a) }
    .distinctUntilChanged()

  /** F10.8 · I luoghi, riletti a ogni avviso dello Store che li può cambiare (un permesso dato o tolto, un luogo nuovo). */
  val placesFlow: Flow<PlacesResult> = placesVersion.map { places() }.distinctUntilChanged()

  /** Lo Store trovato all'ultima lettura, per aprirlo ([storeIntent]). */
  val store: StoreHost? get() = host

  /** Rimette la copia locale (all'avvio, prima che lo Store risponda). */
  suspend fun restoreCache() {
    val c = cache ?: return
    if (inWipeHandler()) return
    sessionLock.withLock {
      if (!stateLoaded) {
        c.read(CACHE_STATE)?.let(AccountProtocol::parse)?.let { _state.value = stateFrom(it) }
        stateLoaded = true
      }
      if (!appearanceLoaded) {
        c.read(CACHE_APPEARANCE)?.let(AccountProtocol::parse)?.let { _appearance.value = appearanceFrom(it) }
        appearanceLoaded = true
      }
      _ready.value = true
    }
  }

  /**
   * Rilegge tutto dallo Store: lo trova, controlla la firma, negozia, legge stato e aspetto. Lo chiama [PampaAccount]
   * all'avvio, ai cambi del pacchetto dello Store, al ritorno in primo piano e a ogni avviso `CHANGED`.
   */
  suspend fun refresh(): AccountState {
    syncRemoteWipe()
    return _state.value
  }

  /** Rilegge lo stato dallo Store e attende il completamento durabile di un'eventuale uscita da remoto. */
  suspend fun syncRemoteWipe(): RemoteWipeSyncResult = withContext(Dispatchers.IO) {
    if (inWipeHandler()) return@withContext RemoteWipeSyncResult.PendingWipe
    val (state, exit) = sessionLock.withLock { refreshStore() }
      ?: return@withContext RemoteWipeSyncResult.Inconclusive
    if (exit == null || wipeIfConfirmed(exit)) RemoteWipeSyncResult.Confirmed(state)
    else RemoteWipeSyncResult.PendingWipe
  }

  private suspend fun refreshStore(): LiveState? {
    val found = locate()
    host = found
    if (found == null) {
      capabilities = emptySet()
      publish(AccountState.NoStore)
      return null
    }
    val negotiated = call(AccountProtocol.METHOD_NEGOTIATE, buildJsonObject {
      put("protocol", AccountProtocol.PROTOCOL)
      put("client", clientVersion)
    }) ?: run {
      publish(AccountState.NoStore, definitive = host == null)
      return null
    }
    // M-47 · Un `unavailable` del provider (tempo scaduto, guasto) è un esito incerto, non uno Store vecchio: non porta
    // `capabilities`, e leggerlo come un elenco vuoto faceva dire «Aggiorna Pampa Store» e perdere le capacità. Si
    // tiene quello che si sapeva, e si rilegge al prossimo avviso o in primo piano.
    if ((negotiated["ok"] as? JsonPrimitive)?.booleanOrNull == false && (negotiated["reason"] as? JsonPrimitive)?.content == "unavailable") {
      _ready.value = true
      return null
    }
    capabilities = (negotiated["capabilities"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet().orEmpty()
    if ("state" !in capabilities) {
      publish(AccountState.StoreTooOld("state"))
      return null
    }
    if ("appearance" in capabilities) call(AccountProtocol.METHOD_APPEARANCE)?.let { reply ->
      val appearance = appearanceFromReply(reply) ?: return@let
      publishAppearance(appearance)
      cache?.write(CACHE_APPEARANCE, reply.toString())
    }
    val s = call(AccountProtocol.METHOD_STATE)
    if (s == null || (s["signedIn"] as? JsonPrimitive)?.booleanOrNull == null) {
      if (host == null) publish(AccountState.NoStore) else _ready.value = true
      return null
    }
    cache?.write(CACHE_STATE, s.toString())
    val state = stateFrom(s)
    publish(state)
    val exit = remoteExitAt(s)?.let { RemoteExit(found, it, signInGeneration) }
    if (exit == null && s["remoteExitAt"]?.let { it !is JsonNull } == true) return null
    return LiveState(state, exit)
  }

  private fun publish(state: AccountState, definitive: Boolean = true) {
    if (definitive) stateLoaded = true
    if (state is AccountState.SignedIn) signInGeneration++
    _state.value = state
    _ready.value = true
  }

  /**
   * Un avviso `CHANGED` dello Store: non ci si fida del contenuto, si rilegge. `wiped` si conferma con lo Store: è la
   * rilettura ([refresh]) a guardare se lo Store dice «uscita da remoto, nessuno dentro» (R2).
   */
  suspend fun onChanged(what: List<String>) {
    refresh()
    if (AccountProtocol.What.GRANTS in what) refreshGrants()
    if (what.isEmpty() || what.any { it == AccountProtocol.What.PLACES || it == AccountProtocol.What.STATE || it == AccountProtocol.What.WIPED }) {
      placesVersion.value = placesVersion.value + 1
    }
    for (l in changeListeners) runCatching { l(what) }
  }

  /** Le capacità che lo Store ha annunciato all'ultima lettura. */
  val storeCapabilities: Set<String> get() = capabilities

  /**
   * F10.6 · Una chiamata al provider dello Store per i metodi delle persone (`PampaPeople`): `null` senza Store o se lo
   * Store non risponde. Come ogni chiamata, passa dal controllo della firma nei due sensi.
   */
  internal suspend fun callPeople(method: String, request: JsonObject): JsonObject? = withContext(Dispatchers.IO) {
    if (host == null && refresh() is AccountState.NoStore) return@withContext null
    call(method, request)
  }

  /**
   * M-47 · La porta della Chat, per la facciata `PampaChats`: come [callPeople], ma rende il [CallResult] **intero**
   * (contratto della Chat § 1.5, correzione C2). La facciata deve distinguere un esito incerto ([CallResult.Failed],
   * anche una risposta troppo grande) da uno Store assente ([CallResult.Missing], [CallResult.Denied], o nessuno Store
   * trovato, reso come [CallResult.Missing]): [callPeople] rende `null` per tutti e due, e resta com'è per
   * [PampaPeople]. Uno Store che ci rifiuta o che sparisce si dimentica come in ogni altra chiamata.
   */
  internal suspend fun callChat(method: String, request: JsonObject): CallResult = withContext(Dispatchers.IO) {
    if (host == null) refresh()
    val h = host ?: return@withContext CallResult.Missing
    val r = transport.call(h.authority, method, request)
    if (r is CallResult.Denied || r is CallResult.Missing) {
      host = null
      _state.value = AccountState.NoStore
    }
    r
  }

  /**
   * `wiped` arriva dopo un'uscita **da remoto** (`b\chiavi.md` § 4.4): l'app cancella le copie sincronizzate e le sue
   * chiavi. Un broadcast falso potrebbe chiederlo, quindi si cancella solo se lo Store conferma (lo stato letto dal
   * provider, non l'avviso): non c'è più nessuno dentro e c'è un'uscita da remoto più nuova dell'ultima già gestita.
   *
   * R2 · L'uscita si segna «gestita» solo **dopo** che tutti i lavori di [onWiped] sono finiti senza errori: sono
   * cancellazioni, rifarle non fa danni. Se l'app muore a metà, o un lavoro lancia, il segno non c'è, e la prossima
   * lettura dallo Store ([refresh], a ogni avvio e a ogni avviso) li rifà tutti. Dopo la lettura del segno su disco
   * si riconferma la stessa uscita. Pubblicazione e accesso alle credenziali aspettano che i lavori siano finiti.
   */
  private suspend fun wipeIfConfirmed(exit: RemoteExit): Boolean {
    val saved = try {
      cache?.read(CACHE_WIPED)?.toLongOrNull()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
    return sessionLock.withLock {
      if (host != exit.host || exit.signInGeneration != signInGeneration || _state.value != AccountState.SignedOut) {
        return@withLock false
      }
      if (saved != null && exit.at <= saved) return@withLock true
      if (exit.at <= wipedHandled) return@withLock cache != null
      val waitingForHandler = synchronized(wipeHandlers) {
        wipeHandlers.isEmpty().also { wipePending = it }
      }
      if (waitingForHandler) return@withLock false

      val latest = call(AccountProtocol.METHOD_STATE) ?: return@withLock false
      if (remoteExitAt(latest) != exit.at) return@withLock false
      wipeGeneration++
      withContext(WipeHandler(this)) { wipeLocked(exit.at) }
    }
  }

  private fun remoteExitAt(s: JsonObject): Long? {
    if ((s["signedIn"] as? JsonPrimitive)?.booleanOrNull != false) return null
    return (s["remoteExitAt"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }
  }

  private suspend fun wipeLocked(at: Long): Boolean {
    var failed = false
    var completed = 0
    while (true) {
      // Accoglie anche chi si registra durante la pulizia. Dopo l'ultimo gruppo valgono le uscite future.
      val batch = synchronized(wipeHandlers) { wipeHandlers.drop(completed) }
      if (batch.isEmpty()) break
      for (handler in batch) {
        try {
          handler()
        } catch (e: kotlinx.coroutines.CancellationException) {
          throw e
        } catch (_: Exception) {
          failed = true
        }
      }
      completed += batch.size
    }
    if (failed) return false
    try {
      cache?.write(CACHE_WIPED, at.toString())
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      return false
    }
    wipedHandled = at
    return cache != null
  }

  private data class LiveState(val state: AccountState, val exit: RemoteExit?)

  private data class RemoteExit(val host: StoreHost, val at: Long, val signInGeneration: Long)

  // Un lavoro può rileggere lo stato nello stesso contesto: vede l'uscita confermata senza aspettare sé stesso.
  private class WipeHandler(val client: PampaAccountClient) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<WipeHandler>
  }

  private suspend fun inWipeHandler(): Boolean = currentCoroutineContext()[WipeHandler]?.client === this

  private suspend fun sessionCall(method: String, request: JsonObject): JsonObject? {
    val before = sessionLock.withLock { wipeGeneration }
    // Un token può richiedere la rete. La rilettura dello stato resta indipendente da quella chiamata.
    val reply = call(method, request)
    return sessionLock.withLock { if (before == wipeGeneration) reply else null }
  }

  /**
   * Un lavoro da fare quando lo Store conferma l'uscita da remoto, come cancellare le copie di `engine-sync`.
   * Durante il lavoro, usa questo client dallo stesso contesto di coroutine. L'attesa di una chiamata a questo
   * client partita da uno scope indipendente bloccherebbe la pulizia. Se la prima lettura ha già trovato un'uscita,
   * la prima registrazione fa partire una rilettura in sottofondo per confermarla e gestirla.
   */
  fun onWiped(handler: suspend () -> Unit) {
    val reread = synchronized(wipeHandlers) {
      wipeHandlers += handler
      wipePending.also { wipePending = false }
    }
    if (reread) CoroutineScope(Dispatchers.IO).launch { refresh() }
  }

  /** Un token per il servizio di quest'app (`audience`) con gli ambiti dati. Sta solo in memoria. */
  suspend fun token(audience: String, scopes: Set<String>): TokenResult = withContext(Dispatchers.IO) {
    if (host == null && refresh() is AccountState.NoStore) return@withContext TokenResult.Unavailable("no_store")
    if (inWipeHandler()) return@withContext TokenResult.SignedOut
    val r = sessionCall(AccountProtocol.METHOD_TOKEN, buildJsonObject {
      put("audience", audience)
      putJsonArray("scopes") { scopes.sorted().forEach { add(JsonPrimitive(it)) } }
    }) ?: return@withContext TokenResult.Unavailable("no_store")
    if ((r["ok"] as? JsonPrimitive)?.booleanOrNull == true) {
      val expires = (r["expiresIn"] as? JsonPrimitive)?.longOrNull ?: 0
      // R2 · Uno Store che risponde in una forma che non capisco: «non disponibile», non un crash.
      val token = (r["token"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@withContext TokenResult.Unavailable("risposta illeggibile")
      return@withContext TokenResult.Ok(token, elapsed() + expires * 1000, accountIdOf(r))
    }
    when ((r["reason"] as? JsonPrimitive)?.content) {
      "signed_out" -> TokenResult.SignedOut
      "not_allowed" -> TokenResult.NotAllowed
      "disconnected" -> TokenResult.Disconnected
      "offline" -> TokenResult.Offline
      else -> TokenResult.Unavailable((r["reason"] as? JsonPrimitive)?.content ?: "unavailable")
    }
  }

  /** Le chiavi di quest'app per [purpose], una per epoca (per `engine-sync` e per il backup). Mai di un'altra app. */
  suspend fun appKey(purpose: KeyPurpose): AppKeyResult = withContext(Dispatchers.IO) {
    if (host == null && refresh() is AccountState.NoStore) return@withContext AppKeyResult.NoStore
    if ("appKey" !in capabilities) return@withContext AppKeyResult.NoStore
    if (inWipeHandler()) return@withContext AppKeyResult.SignedOut
    val r = sessionCall(AccountProtocol.METHOD_APP_KEY, buildJsonObject { put("purpose", purpose.wire) }) ?: return@withContext AppKeyResult.NoStore
    if ((r["ok"] as? JsonPrimitive)?.booleanOrNull == true) {
      // R2 · Una forma che non capisco (uno Store più nuovo o più vecchio): come senza Store, mai un crash.
      return@withContext keysFrom(r) ?: AppKeyResult.NoStore
    }
    when ((r["reason"] as? JsonPrimitive)?.content) {
      "no_e2e" -> AppKeyResult.NoE2e
      "locked", "unavailable" -> AppKeyResult.Locked
      "needs_door" -> AppKeyResult.NeedsDoor
      "signed_out" -> AppKeyResult.SignedOut
      else -> AppKeyResult.NotAllowed
    }
  }

  /** I luoghi comuni, se l'utente ha dato il permesso a quest'app. Funziona anche senza account. */
  suspend fun places(): PlacesResult = withContext(Dispatchers.IO) {
    if (host == null && refresh() is AccountState.NoStore) return@withContext PlacesResult.NoStore
    val r = call(AccountProtocol.METHOD_PLACES_LIST) ?: return@withContext PlacesResult.NoStore
    if ((r["ok"] as? JsonPrimitive)?.booleanOrNull != true) return@withContext r.placesFailure()
    val list = runCatching { (r["places"] as JsonArray).map { AccountJson.place(it as JsonObject) } }.getOrNull() ?: return@withContext PlacesResult.NoStore
    PlacesResult.Ok(list, (r["canWrite"] as? JsonPrimitive)?.booleanOrNull == true)
  }

  /**
   * F10.8 · Il permesso dei luoghi di quest'app (scelta B8): [PlacesAccess.NOT_ASKED] vuol dire che l'app può aprire la
   * richiesta dello Store ([placesRequestIntent]); dopo un «no» è [PlacesAccess.DENIED] e l'app non richiede da sola.
   * Uno Store di F10.4, che non dice il motivo, risponde [PlacesAccess.NOT_ASKED] finché non dà i luoghi.
   */
  suspend fun placesAccess(): PlacesAccess = withContext(Dispatchers.IO) {
    if (host == null && refresh() is AccountState.NoStore) return@withContext PlacesAccess.NO_STORE
    val r = call(AccountProtocol.METHOD_PLACES_LIST) ?: return@withContext PlacesAccess.NO_STORE
    if ((r["ok"] as? JsonPrimitive)?.booleanOrNull == true) {
      return@withContext if ((r["canWrite"] as? JsonPrimitive)?.booleanOrNull == true) PlacesAccess.READ_WRITE else PlacesAccess.READ
    }
    if (r.isUnavailable()) return@withContext PlacesAccess.NO_STORE
    PlacesAccess.of((r["access"] as? JsonPrimitive)?.content) ?: PlacesAccess.NOT_ASKED
  }

  /**
   * F10.8 · L'intent della richiesta dei luoghi, da lanciare **con `startActivityForResult`** (lo Store legge dal sistema
   * chi chiede). [write]: l'app vuole anche aggiungere luoghi. `null` senza Store. Alla risposta l'app rilegge
   * [placesAccess]: lo Store non mette niente nel risultato, così nessuno deve fidarsi di un risultato.
   */
  fun placesRequestIntent(write: Boolean = false): Intent? = storeIntent(AccountSections.PLACES_REQUEST)?.apply {
    putExtra(AccountProtocol.EXTRA_PLACES_WRITE, write)
    // Il risultato torna a chi chiama: con NEW_TASK si perderebbe, e con lui il pacchetto di chi chiede.
    flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
  }

  /** Richiesta del permesso della Chat, da lanciare con startActivityForResult. */
  fun chatRequestIntent(): Intent? = storeIntent(AccountSections.CHAT_REQUEST)?.apply {
    flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
  }

  suspend fun putPlace(place: Place): PlacesResult = withContext(Dispatchers.IO) {
    val r = call(AccountProtocol.METHOD_PLACES_PUT, buildJsonObject { put("place", AccountJson.placeJson(place)) }) ?: return@withContext PlacesResult.NoStore
    if ((r["ok"] as? JsonPrimitive)?.booleanOrNull != true) r.placesFailure() else places()
  }

  suspend fun deletePlace(id: String): PlacesResult = withContext(Dispatchers.IO) {
    val r = call(AccountProtocol.METHOD_PLACES_DELETE, buildJsonObject { put("id", id) }) ?: return@withContext PlacesResult.NoStore
    if ((r["ok"] as? JsonPrimitive)?.booleanOrNull != true) r.placesFailure() else places()
  }

  private fun JsonObject.placesFailure(): PlacesResult =
    if (isUnavailable()) PlacesResult.NoStore else PlacesResult.NotAllowed

  private fun JsonObject.isUnavailable(): Boolean = (this["reason"] as? JsonPrimitive)?.content == "unavailable"

  /** L'eccezione di quest'app all'aspetto comune, dalla sua sezione Aspetto. Scrive solo lo Store. */
  suspend fun setAppearanceException(followGlobal: Boolean, override: Map<String, String>?) = withContext(Dispatchers.IO) {
    call(AccountProtocol.METHOD_SET_APPEARANCE, buildJsonObject {
      put("followGlobal", followGlobal)
      if (override != null) putJsonObject("override") { for ((k, v) in override) put(k, v) } else put("override", JsonNull)
    })?.let(::appearanceFromReply)?.let {
      if (inWipeHandler()) publishAppearance(it) else sessionLock.withLock { publishAppearance(it) }
    }
  }

  private fun publishAppearance(appearance: SharedAppearance) {
    appearanceLoaded = true
    _appearance.value = appearance
  }

  private fun appearanceFromReply(reply: JsonObject): SharedAppearance? =
    if ((reply["ok"] as? JsonPrimitive)?.booleanOrNull == false) null else appearanceFrom(reply)

  /** I backup di quest'app, per proporre il ripristino al primo avvio. Lista vuota se non ce ne sono o se non si sa. */
  suspend fun availableBackups(): List<BackupInfo> = withContext(Dispatchers.IO) {
    if (host == null && refresh() is AccountState.NoStore) return@withContext emptyList()
    val r = call(AccountProtocol.METHOD_BACKUP_AVAILABLE) ?: return@withContext emptyList()
    (r["items"] as? JsonArray)?.mapNotNull {
      val o = it as? JsonObject ?: return@mapNotNull null
      BackupInfo(o.long("n"), o.long("createdAt"), o.long("size"), (o["epoch"] as? JsonPrimitive)?.intOrNull ?: 0)
    }.orEmpty()
  }

  /** Un token Google per [service], col consenso dato nello Store (N6: in F10.4 lo Store risponde sempre «non concesso»). */
  suspend fun google(service: String): GoogleTokenResult = withContext(Dispatchers.IO) {
    if (host == null && refresh() is AccountState.NoStore) return@withContext GoogleTokenResult.NoStore
    if (inWipeHandler()) return@withContext GoogleTokenResult.SignedOut
    val r = sessionCall(AccountProtocol.METHOD_GOOGLE, buildJsonObject { put("service", service) }) ?: return@withContext GoogleTokenResult.NoStore
    if ((r["ok"] as? JsonPrimitive)?.booleanOrNull == true) {
      val token = (r["accessToken"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@withContext GoogleTokenResult.NoStore
      return@withContext GoogleTokenResult.Ok(token, elapsed() + ((r["expiresIn"] as? JsonPrimitive)?.longOrNull ?: 0) * 1000)
    }
    when ((r["reason"] as? JsonPrimitive)?.content) {
      "needs_consent" -> GoogleTokenResult.NeedsConsent
      "no_play_services" -> GoogleTokenResult.NoPlayServices
      "offline" -> GoogleTokenResult.Offline
      "signed_out" -> GoogleTokenResult.SignedOut
      else -> GoogleTokenResult.NotGranted
    }
  }

  /** Le concessioni Google di quest'app. */
  suspend fun refreshGrants(): Set<String> = withContext(Dispatchers.IO) {
    val r = call(AccountProtocol.METHOD_GRANTS) ?: return@withContext emptySet()
    val set = (r["grants"] as? JsonArray)?.mapNotNull { g -> (g as? JsonObject)?.takeIf { (it["state"] as? JsonPrimitive)?.content == "granted" }?.let { (it["service"] as? JsonPrimitive)?.content } }?.toSet().orEmpty()
    _grants.value = set
    set
  }

  /** L'intent che apre lo Store su [section]; `null` senza Store. L'app lo lancia con `startActivity`. */
  fun storeIntent(section: String): Intent? {
    val h = host ?: return null
    return Intent(AccountProtocol.ACTION_OPEN).setPackage(h.packageName).putExtra(AccountProtocol.EXTRA_SECTION, section)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  private fun call(method: String, request: JsonObject = JsonObject(emptyMap())): JsonObject? {
    val h = host ?: return null
    return when (val r = transport.call(h.authority, method, request)) {
      is CallResult.Ok -> r.json
      // Uno Store che ci rifiuta ha un'altra firma: per noi non c'è (M1).
      CallResult.Denied, CallResult.Missing -> {
        host = null
        _state.value = AccountState.NoStore
        null
      }
      is CallResult.Failed -> null
    }
  }

  companion object {
    private const val CACHE_STATE = "state"
    private const val CACHE_APPEARANCE = "appearance"
    private const val CACHE_WIPED = "wipedHandledAt"

    internal fun stateFrom(s: JsonObject): AccountState {
      if ((s["signedIn"] as? JsonPrimitive)?.booleanOrNull != true) return AccountState.SignedOut
      fun str(k: String) = (s[k] as? JsonPrimitive)?.content
      val name = str("displayName") ?: ""
      return AccountState.SignedIn(
        AccountProfile(
          id = str("accountId") ?: "",
          displayName = name,
          initials = str("initials") ?: initialsOf(name),
          recovery = (s["recovery"] as? JsonPrimitive)?.booleanOrNull == true,
          recoverySession = str("sessionKind") == "recovery",
        ),
      )
    }

    internal fun appearanceFrom(a: JsonObject): SharedAppearance = SharedAppearance(
      version = (a["version"] as? JsonPrimitive)?.longOrNull ?: 0,
      global = (a["global"] as? JsonObject)?.flat().orEmpty(),
      override = (a["override"] as? JsonObject)?.flat(),
      followGlobal = (a["followGlobal"] as? JsonPrimitive)?.booleanOrNull ?: true,
    )

    private fun JsonObject.flat(): Map<String, String> = mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.let { k to it } }.toMap()

    /** Le iniziali di un nome: «Alessio Pampaloni» → «AP», «alessio» → «A». */
    fun initialsOf(name: String): String = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
      .joinToString("") { it.substring(0, it.offsetByCodePoints(0, 1)).uppercase() }

    private fun JsonObject.long(k: String) = (this[k] as? JsonPrimitive)?.longOrNull ?: 0L

    /** R2 · Le chiavi della risposta di `appKey`, o `null` se la forma non è quella del protocollo. */
    internal fun keysFrom(r: JsonObject): AppKeyResult.Ok? {
      val current = (r["current"] as? JsonPrimitive)?.intOrNull ?: return null
      val keys = TreeMap<Int, ByteArray>()
      for (k in r["keys"] as? JsonArray ?: return null) {
        val o = k as? JsonObject ?: return null
        val epoch = (o["epoch"] as? JsonPrimitive)?.intOrNull ?: return null
        val key = (o["key"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { runCatching { PampaBase64.decode(it) }.getOrNull() } ?: return null
        keys[epoch] = key
      }
      if (current !in keys) return null
      return AppKeyResult.Ok(current, keys, accountIdOf(r))
    }

    /**
     * R36 · FW-12 · L'account di una risposta di `token` o `appKey`: una stringa non vuota, o `null` (uno Store di prima
     * che non lo dice, o un valore storto, che non fa fallire la risposta).
     */
    internal fun accountIdOf(r: JsonObject): String? =
      (r["accountId"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }
  }
}
