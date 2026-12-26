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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.selects.select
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

/**
 * Esito della verifica dell'uscita da remoto con lo Store ([PampaAccountClient.syncRemoteWipe]).
 *
 * R37 · FW-13 · Un'app che apre il cancello d'avvio solo con uno stato confermato lo apre con [Confirmed], qualunque
 * sia lo stato (anche [AccountState.NoStore] e [AccountState.StoreTooOld]), aspetta con [PendingWipe] e riprova con
 * [Inconclusive]. Prima, «nessuno Store» e «Store troppo vecchio» uscivano come [Inconclusive], e chi disinstallava
 * Pampa Store restava per sempre su una schermata vuota a riprovare.
 */
sealed interface RemoteWipeSyncResult {
  /**
   * Lo stato è **definitivo**, e nessuna uscita da remoto è rimasta a metà: un'uscita vista e non finita (anche se lo Store
   * poi è sparito, o ne è arrivato uno nuovo che non dice nessuna uscita) si finisce prima, e fino ad allora l'esito è
   * [PendingWipe] (revisione R37). Tre casi. Lo Store ha risposto: lo stato letto dal vivo e, se c'era un'uscita
   * remota, la pulizia completata e registrata. R37 · FW-13 · Lo Store non c'è ([AccountState.NoStore]: non installato,
   * tolto, o con un'altra firma): non c'è nessuna uscita nuova da confermare, e nessuna vecchia rimasta a metà. R37 ·
   * FW-13 · Lo Store c'è ma è troppo vecchio ([AccountState.StoreTooOld], senza la capacità `state`): non può dire di
   * nessuna uscita da remoto, e vale la stessa condizione.
   */
  data class Confirmed(val state: AccountState) : RemoteWipeSyncResult
  /**
   * Un guasto **temporaneo**: lo Store c'è ma non ha dato una risposta che si capisce (`unavailable` del provider, una
   * chiamata fallita, uno `state` illeggibile). Non vuol dire che lo Store manca né che è vecchio: si riprova, al
   * prossimo avviso o al ritorno in primo piano. Da R37 (FW-13) non copre più «nessuno Store» né «Store troppo vecchio»,
   * che sono [Confirmed]. Dalla R39.5 non copre un'uscita vista e non finita: quella si finisce anche se lo Store non
   * risponde, e fino ad allora è [PendingWipe].
   */
  data object Inconclusive : RemoteWipeSyncResult
  /**
   * Un'uscita da remoto richiede ancora verifica o pulizia. Vale anche quando **lo Store di adesso non la dice più**
   * (sparito, troppo vecchio, che non risponde, o uno nuovo senza uscita): un'uscita vista e non finita resta in sospeso in una chiave
   * durevole (revisione R37), e finché c'è la risposta è questa, mentre la pulizia si rifà con i gestori di [PampaAccountClient.onWiped].
   * Senza nessun gestore registrato resta qui, come con un'uscita viva. Finisce a pulizia riuscita e registrata.
   */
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
  private val elapsed: () -> Long = { defaultElapsedMillis() },
) {
  private val _state = MutableStateFlow<AccountState>(AccountState.NoStore)
  private val _accountVisible = MutableStateFlow(false)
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
  /** F10.9 · R-01 · Scope indipendente per la prima lettura su avvio a freddo (`ensureHost`) e per `onWiped` in ritardo. */
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + AccountFailures)
  private val closed = CompletableDeferred<Unit>()
  private val hostRefreshLock = Any()
  @Volatile private var hostRefresh: Deferred<AccountState>? = null
  private var stateLoaded = false
  private var appearanceLoaded = false
  private var signInGeneration = 0L
  private var wipeGeneration = 0L
  private var wipedHandled: Long = 0
  /**
   * R37 · revisione · L'uscita da remoto che lo Store ha detto all'ultima lettura dal vivo (0 se non ne diceva): serve a
   * [unfinishedExit] quando non c'è la copia locale. Sotto [sessionLock].
   */
  private var exitSeen: Long = 0
  /** R38 · FW-13 · Ritmo d'attesa in memoria dopo un [onWiped] fallito (sotto [sessionLock]). */
  private var wipeBackoff: WipeBackoff? = null
  @Volatile private var host: StoreHost? = null
  @Volatile private var capabilities: Set<String> = emptySet()

  val state: StateFlow<AccountState> = _state.asStateFlow()

  /**
   * R39.4 · Ha senso mostrare l'Account Pampa in quest'app? Vero se qualcuno è dentro, se lo Store non c'è, e se una
   * risposta **viva** dello Store non dice che l'account è chiuso (`true`, o niente, come la 1.9.1: tutto come prima). Falso
   * se dice che è chiuso ([AccountProtocol.KEY_ACCOUNT_OPEN] `false`) e nessuno è entrato, e finché non ha risposto: la copia
   * locale rimette chi è dentro, ma non invita chi è fuori, neanche se la sua ultima risposta era «aperto». Una chiamata
   * fallita non lo cambia. Per il cliente di questo processo c'è [PampaAccount.accountVisible].
   */
  val accountVisible: StateFlow<Boolean> = _accountVisible.asStateFlow()

  /** R39.4 · Chi tiene la copia di processo ([PampaAccount]): si avvisa qui, senza un collettore che arrivi tardi. */
  @Volatile internal var onAccountVisible: ((Boolean) -> Unit)? = null

  /** R39.4 · Chi ricorda l'ultimo stato saputo per il prossimo avvio ([PampaAccount]). Un guasto che passa non arriva qui. */
  @Volatile internal var onAccountKnown: ((AccountState) -> Unit)? = null

  /** R39.4 · Prima di ogni lettura, dall'ultimo avvio: chi era dentro resta dentro, col suo nome. */
  internal fun startInside(inside: AccountState.SignedIn) = setState(inside, visible = true)

  /** R39.4 · Prima di ogni lettura: lo Store non c'è, e la copia locale di quando c'era non conta. */
  internal fun startWithoutStore() {
    stateLoaded = true
    setState(AccountState.NoStore, visible = true)
  }

  /**
   * R39.4 · Lo stato e [accountVisible] insieme; [visible] `null` lascia quello che si sapeva. «Nascosto» si scrive prima
   * dello stato e «visibile» dopo: chi li legge tutti e due non vede mai, neanche per un attimo, un
   * [AccountState.SignedOut] che invita a entrare con l'account chiuso.
   */
  private fun setState(state: AccountState, visible: Boolean?) {
    if (visible == false) setVisible(false)
    _state.value = state
    if (visible == true) setVisible(true)
    if (visible != null) onAccountKnown?.invoke(state)
  }

  private fun setVisible(visible: Boolean) {
    _accountVisible.value = visible
    onAccountVisible?.invoke(visible)
  }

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

  /** Ferma le riletture in sottofondo di questo cliente (per le prove e per `PampaAccount.configure`). */
  fun close() {
    closed.complete(Unit)
    scope.cancel()
  }

  /**
   * F10.9 · R-01 · Prima lettura dello Store su avvio a freddo (`host == null`), staccata dalla coroutine di chi
   * chiama (`token`, `appKey`, …): se scopre un'uscita da remoto e `onWiped` chiama `FluidSync.detach()`,
   * l'annullamento della sincronizzazione interrompe solo l'attesa del chiamante, mentre la pulizia finisce sullo
   * scope del cliente. Se invece viene chiuso il client ([close]) mentre il chiamante e' ancora vivo, non propaga
   * una `CancellationException` estranea (FIX-1B).
   */
  private suspend fun ensureHost(): AccountState {
    if (inWipeHandler()) return _state.value
    if (closed.isCompleted) return AccountState.NoStore
    val pending = synchronized(hostRefreshLock) {
      hostRefresh?.takeIf { it.isActive } ?: run {
        if (closed.isCompleted) return AccountState.NoStore
        if (host != null) return _state.value
        scope.async { refreshForHost() }.also { d ->
          hostRefresh = d
          d.invokeOnCompletion { synchronized(hostRefreshLock) { if (hostRefresh === d) hostRefresh = null } }
        }
      }
    }
    return try {
      select {
        pending.onAwait { it }
        closed.onAwait { AccountState.NoStore }
      }
    } catch (e: CancellationException) {
      currentCoroutineContext().ensureActive()
      AccountState.NoStore
    }
  }

  /**
   * Rimette la copia locale (all'avvio, prima che lo Store risponda). R39.5 · E-321 · Una copia che non si legge non
   * lancia e non cambia lo stato: chi era dentro resta dentro, e si aspetta lo Store. Prima l'eccezione usciva dal lavoro
   * d'avvio, e l'app si chiudeva a ogni apertura.
   */
  suspend fun restoreCache() {
    if (cache == null) return
    if (inWipeHandler()) return
    sessionLock.withLock {
      if (!stateLoaded) {
        readCache(CACHE_STATE)?.let(AccountProtocol::parse)?.let { copy ->
          val kept = stateFrom(copy)
          // R39.4 · La copia dice com'era, non com'è: può averla scritta un'app che non conosceva `accountOpen`, o uno Store
          // che nel frattempo ha chiuso. Chi era dentro resta dentro; chi era fuori non si invita finché lo Store non risponde.
          setState(kept, visible = kept is AccountState.SignedIn)
        }
        stateLoaded = true
      }
      if (!appearanceLoaded) {
        readCache(CACHE_APPEARANCE)?.let(AccountProtocol::parse)?.let { _appearance.value = appearanceFrom(it) }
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
    syncRemoteWipe(WipeBackoffMode.InMemory)
    return _state.value
  }

  /** R38 · FW-13 · Rilettura implicita da `ensureHost()` (`token`, `places`, `appKey`, `callPeople`): rispetta anche il backoff durevole. */
  private suspend fun refreshForHost(): AccountState {
    syncRemoteWipe(WipeBackoffMode.Durable)
    return _state.value
  }

  /**
   * Rilegge lo stato dallo Store e attende il completamento durabile di un'eventuale uscita da remoto. R37 · FW-13 ·
   * Lo Store che non c'è o è troppo vecchio è [RemoteWipeSyncResult.Confirmed] ([AccountState.NoStore],
   * [AccountState.StoreTooOld]); solo un guasto che passa è [RemoteWipeSyncResult.Inconclusive].
   *
   * **L'uscita vista e non finita non si dimentica** (revisione R37). Quando lo Store dice «uscita da remoto» l'uscita si
   * salva a parte (`exitPendingAt`), e si toglie solo a pulizia finita e registrata (`wipedHandledAt`): un'altra lettura
   * (uno Store reinstallato o di un altro account che non dice nessuna uscita, uno Store sparito o troppo vecchio) non la
   * cancella. Finché c'è, la risposta è [RemoteWipeSyncResult.PendingWipe], e **la pulizia in sospeso si fa comunque**
   * con i gestori di [onWiped], qualunque sia lo Store di adesso: i dati di prima vanno tolti, e senza Store non si
   * resta in attesa per sempre (l'uscita l'aveva confermata lo Store vero quando c'era). Dopo la pulizia la risposta è
   * [RemoteWipeSyncResult.Confirmed] con lo stato di adesso. Senza nessun gestore registrato resta `PendingWipe`, come
   * con un'uscita viva, finché non se ne registra uno. Senza copia locale non c'è niente di durevole: vale solo l'uscita
   * dell'ultima lettura con lo Store vivo, e solo per lo Store che non c'è o è troppo vecchio.
   *
   * **Ritmo dopo un `onWiped` fallito** (R38 · FW-13). Se un gestore lancia in pulizia, il cliente salva un ritmo
   * esponenziale con tetto (`1 s`, `2 s`, `4 s`, …, fino a `60 s`) in memoria e nella chiave durevole accanto a
   * `exitPendingAt`, così chiamate ravvicinate a [token], [places], [appKey], [callPeople] o [refresh] non rilanciano la
   * pulizia dentro la finestra. A pulizia riuscita il ritmo si azzera. Senza gestori registrati resta `PendingWipe` senza
   * attivare alcun ritmo.
   *
   * **La memoria di quello che si è già fatto** (R39.5 · E-321). Quale uscita è finita e quale è in sospeso lo dice la copia
   * locale. Se adesso non si legge la risposta è [RemoteWipeSyncResult.Inconclusive] e non si pulisce niente: prima valeva
   * «mai fatta», lo Store ripeteva la vecchia uscita, e la pulizia si rifaceva sui dati nuovi.
   */
  suspend fun syncRemoteWipe(): RemoteWipeSyncResult = syncRemoteWipe(WipeBackoffMode.None)

  private suspend fun syncRemoteWipe(backoffMode: WipeBackoffMode): RemoteWipeSyncResult = withContext(Dispatchers.IO) {
    if (inWipeHandler()) return@withContext RemoteWipeSyncResult.PendingWipe
    when (val read = sessionLock.withLock { refreshStore() }) {
      StoreRead.Unsure -> finishWithoutAnswer(backoffMode)
      is StoreRead.Settled -> settle(read.state, live = false, backoffMode = backoffMode)
      is StoreRead.Live -> when (if (read.exit == null) Wipe.Done else wipeIfConfirmed(read.exit, backoffMode)) {
        Wipe.Done -> settle(read.state, live = true, backoffMode = backoffMode)
        Wipe.Pending -> RemoteWipeSyncResult.PendingWipe
        Wipe.Unknown -> RemoteWipeSyncResult.Inconclusive
      }
    }
  }

  /**
   * R37 · revisione · Dopo la lettura (e la pulizia dell'uscita che lo Store dice adesso, se c'era): se c'è un'uscita
   * vista e non finita ([unfinishedExit]) la si finisce ([finishPendingExit]) prima di rispondere [RemoteWipeSyncResult.Confirmed].
   */
  private suspend fun settle(state: AccountState, live: Boolean, backoffMode: WipeBackoffMode): RemoteWipeSyncResult {
    val at = unfinishedExit(live) ?: return RemoteWipeSyncResult.Inconclusive
    if (at == 0L) return RemoteWipeSyncResult.Confirmed(state)
    // Senza copia locale (solo le prove) non c'e' niente di durevole: con lo Store che non c'e' si resta in attesa.
    if (cache == null) return RemoteWipeSyncResult.PendingWipe
    return when (finishPendingExit(at, backoffMode)) {
      Wipe.Done -> RemoteWipeSyncResult.Confirmed(state)
      Wipe.Pending -> RemoteWipeSyncResult.PendingWipe
      Wipe.Unknown -> RemoteWipeSyncResult.Inconclusive
    }
  }

  /**
   * R39.5 · E-321 · Lo Store c'è ma non ha risposto. Un'uscita vista e non finita non lo aspetta: l'aveva già confermata lui, e
   * i dati di prima vanno tolti. Prima la risposta era [RemoteWipeSyncResult.Inconclusive] senza guardarla, e un'app che dopo
   * un po' si apre lo stesso li mostrava. A pulizia finita resta `Inconclusive`: chi c'è adesso non si sa.
   */
  private suspend fun finishWithoutAnswer(backoffMode: WipeBackoffMode): RemoteWipeSyncResult {
    val at = unfinishedExit(live = false) ?: 0L
    if (at == 0L) return RemoteWipeSyncResult.Inconclusive
    if (cache == null || finishPendingExit(at, backoffMode) == Wipe.Pending) return RemoteWipeSyncResult.PendingWipe
    return RemoteWipeSyncResult.Inconclusive
  }

  private suspend fun refreshStore(): StoreRead {
    val found = locate()
    if (found == null) {
      host = null
      capabilities = emptySet()
      publish(AccountState.NoStore)
      return StoreRead.Settled(AccountState.NoStore)
    }
    val negotiated = when (val r = transport.call(found.authority, AccountProtocol.METHOD_NEGOTIATE, buildJsonObject {
      put("protocol", AccountProtocol.PROTOCOL)
      put("client", clientVersion)
    })) {
      is CallResult.Ok -> r.json
      // R37 · FW-13 · Lo Store che manca o ci rifiuta (firma diversa, M1) è definitivo.
      CallResult.Denied, CallResult.Missing -> {
        host = null
        capabilities = emptySet()
        publish(AccountState.NoStore)
        return StoreRead.Settled(AccountState.NoStore)
      }
      // Una chiamata fallita con lo Store ancora presente è un guasto che passa.
      is CallResult.Failed -> {
        host = found
        publish(AccountState.NoStore, definitive = false)
        return StoreRead.Unsure
      }
    }
    // M-47 · Un `unavailable` del provider (tempo scaduto, guasto) è un esito incerto, non uno Store vecchio: non porta
    // `capabilities`, e leggerlo come un elenco vuoto faceva dire «Aggiorna Pampa Store» e perdere le capacità. Si
    // tiene quello che si sapeva, e si rilegge al prossimo avviso o in primo piano.
    if ((negotiated["ok"] as? JsonPrimitive)?.booleanOrNull == false && (negotiated["reason"] as? JsonPrimitive)?.content == "unavailable") {
      host = found
      _ready.value = true
      return StoreRead.Unsure
    }
    // F10.9 · FIX-1B · Prima `capabilities`, poi `host` (entrambi `@Volatile`: happens-before): chi vede `host != null`
    // legge sempre le capacità già negoziate.
    capabilities = (negotiated["capabilities"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet().orEmpty()
    host = found
    if ("state" !in capabilities) {
      publish(AccountState.StoreTooOld("state"))
      return StoreRead.Settled(AccountState.StoreTooOld("state"))
    }
    if ("appearance" in capabilities) call(AccountProtocol.METHOD_APPEARANCE)?.let { reply ->
      val appearance = appearanceFromReply(reply) ?: return@let
      publishAppearance(appearance)
      writeCache(CACHE_APPEARANCE, reply.toString())
    }
    val s = call(AccountProtocol.METHOD_STATE)
    if (s == null || (s["signedIn"] as? JsonPrimitive)?.booleanOrNull == null) {
      // R37 · FW-13 · Come sopra: lo Store tolto da `call` è definitivo, la risposta che manca o non si legge no.
      if (host == null) {
        publish(AccountState.NoStore)
        return StoreRead.Settled(AccountState.NoStore)
      }
      _ready.value = true
      return StoreRead.Unsure
    }
    val exitAt = remoteExitAt(s)
    // R37 · revisione · L'uscita vista si salva a parte **prima** di sovrascrivere la copia dello stato: uno stato nuovo
    // (uno Store reinstallato, un altro account) senza uscita non la fa dimenticare.
    exitAt?.let { recordExitSeen(it) }
    writeCache(CACHE_STATE, s.toString())
    val state = stateFrom(s)
    publish(state, visible = visibleFrom(s))
    val exit = exitAt?.let { RemoteExit(found, it, signInGeneration) }
    exitSeen = exitAt ?: 0L
    if (exit == null && s["remoteExitAt"]?.let { it !is JsonNull } == true) return StoreRead.Unsure
    return StoreRead.Live(state, exit)
  }

  private fun publish(state: AccountState, definitive: Boolean = true, visible: Boolean = true) {
    if (definitive) stateLoaded = true
    if (state is AccountState.SignedIn) signInGeneration++
    // Un guasto che passa non dice niente dell'account: resta quello che si sapeva.
    setState(state, visible.takeIf { definitive })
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
    if ((host == null || hostRefresh != null) && ensureHost() is AccountState.NoStore) return@withContext null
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
    if (host == null || hostRefresh != null) ensureHost()
    if (closed.isCompleted) return@withContext CallResult.Missing
    val h = host ?: return@withContext CallResult.Missing
    val r = transport.call(h.authority, method, request)
    if (r is CallResult.Denied || r is CallResult.Missing) {
      host = null
      capabilities = emptySet()
      setState(AccountState.NoStore, visible = true)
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
  private suspend fun wipeIfConfirmed(exit: RemoteExit, backoffMode: WipeBackoffMode): Wipe {
    // R39.5 · E-321 · Un segno che non si legge non vuol dire «mai fatta»: senza saperlo non si cancella niente.
    val saved = (cacheRead(CACHE_WIPED) ?: return Wipe.Unknown).value?.toLongOrNull()
    val durableBackoff = readWipeBackoff()
    return sessionLock.withLock {
      if (host != exit.host || exit.signInGeneration != signInGeneration || _state.value != AccountState.SignedOut) {
        return@withLock Wipe.Pending
      }
      if (saved != null && exit.at <= saved) return@withLock Wipe.Done
      if (exit.at <= wipedHandled) return@withLock Wipe.of(cache != null)
      val waitingForHandler = synchronized(wipeHandlers) {
        wipeHandlers.isEmpty().also { wipePending = it }
      }
      if (waitingForHandler) return@withLock Wipe.Pending
      if (isWipeBackedOff(exit.at, backoffMode, durableBackoff)) return@withLock Wipe.Pending

      val latest = call(AccountProtocol.METHOD_STATE) ?: return@withLock Wipe.Pending
      if (remoteExitAt(latest) != exit.at) return@withLock Wipe.Pending
      wipeGeneration++
      Wipe.of(withContext(WipeHandler(this)) { wipeLocked(exit.at, durableBackoff) })
    }
  }

  /** R39.5 · E-321 · Com'è andata una pulizia: finita e registrata, ancora da fare, o non si sa se era già fatta. */
  private enum class Wipe {
    Done, Pending, Unknown;

    companion object {
      fun of(done: Boolean): Wipe = if (done) Done else Pending
    }
  }

  private fun remoteExitAt(s: JsonObject): Long? {
    if ((s["signedIn"] as? JsonPrimitive)?.booleanOrNull != false) return null
    return (s["remoteExitAt"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }
  }

  /**
   * R37 · revisione · L'uscita da remoto in sospeso, durevole: il tempo dell'uscita più nuova che lo Store ha detto e che
   * non risulta finita, o 0 se non ce n'è. «Più nuova che si sa» è il più grande fra la chiave a parte ([CACHE_EXIT]),
   * l'ultima lettura con lo Store vivo (in memoria) e la copia dello stato ([CACHE_STATE], per chi ha una copia scritta prima della chiave);
   * «finita» è [CACHE_WIPED] o [wipedHandled]. Senza copia locale nessuna uscita si registra come finita (come in
   * [wipeIfConfirmed]) e non c'è niente di durevole: conta solo l'ultima lettura con lo Store vivo, e solo quando lo Store non c'è ([live]
   * falso). R39.5 · E-321 · `null` se la copia adesso non si legge: non si sa, e non si fa niente.
   */
  private suspend fun unfinishedExit(live: Boolean): Long? {
    if (cache == null) return sessionLock.withLock { if (live) 0L else exitSeen }
    val kept = (cacheRead(CACHE_EXIT) ?: return null).value?.toLongOrNull() ?: 0L
    val copy = (cacheRead(CACHE_STATE) ?: return null).value?.let(AccountProtocol::parse)?.let(::remoteExitAt) ?: 0L
    val known = sessionLock.withLock { maxOf(exitSeen, kept, copy) }
    // Nessuna uscita vista: niente da finire, e il segno di «finita» non serve leggerlo (il caso di tutti i giorni).
    if (known == 0L) return 0L
    val saved = (cacheRead(CACHE_WIPED) ?: return null).value?.toLongOrNull() ?: 0L
    return sessionLock.withLock { if (known > maxOf(saved, wipedHandled)) known else 0L }
  }

  /**
   * R37 · revisione · Finisce l'uscita in sospeso [at] con i gestori di [onWiped], senza una nuova conferma dello Store:
   * l'uscita l'ha già confermata lo Store vero quando l'ha detta (la chiave si scrive solo da una sua lettura), e i dati
   * di prima vanno tolti anche se adesso lo Store non c'è o ne dice un'altra. Vero se la pulizia è finita e registrata.
   * Senza gestori registrati non fa niente (falso) e ricorda di rileggere alla prima registrazione ([onWiped]).
   */
  private suspend fun finishPendingExit(at: Long, backoffMode: WipeBackoffMode): Wipe {
    val saved = (cacheRead(CACHE_WIPED) ?: return Wipe.Unknown).value?.toLongOrNull() ?: 0L
    val durableBackoff = readWipeBackoff()
    return sessionLock.withLock {
      if (at <= maxOf(saved, wipedHandled)) return@withLock Wipe.Done
      val waitingForHandler = synchronized(wipeHandlers) {
        wipeHandlers.isEmpty().also { wipePending = it }
      }
      if (waitingForHandler) return@withLock Wipe.Pending
      if (isWipeBackedOff(at, backoffMode, durableBackoff)) return@withLock Wipe.Pending
      wipeGeneration++
      Wipe.of(withContext(WipeHandler(this)) { wipeLocked(at, durableBackoff) })
    }
  }

  /**
   * R37 · revisione · Salva a parte l'uscita da remoto vista ([at]), se è più nuova di quella già salvata. Gira dentro la
   * lettura dallo Store (sotto [sessionLock]): non legge il segno di «finita» dal disco, che sta fuori dalla serratura
   * ([wipeIfConfirmed]); una chiave già finita resta e non conta, perché [unfinishedExit] la confronta col segno.
   */
  private suspend fun recordExitSeen(at: Long) {
    val c = cache ?: return
    try {
      if (at <= wipedHandled) return
      if (at > (readCache(CACHE_EXIT)?.toLongOrNull() ?: 0L)) c.write(CACHE_EXIT, at.toString())
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // La lettura non cade per questo: l'uscita resta in memoria ([exitSeen]) e nella copia dello stato.
    }
  }

  /** R37 · revisione · Toglie la chiave a parte quando la pulizia è finita e registrata fino a [upTo]; una più nuova resta. */
  private suspend fun clearExitSeen(upTo: Long) {
    val c = cache ?: return
    try {
      val kept = readCache(CACHE_EXIT)?.toLongOrNull() ?: return
      if (kept <= upTo) c.write(CACHE_EXIT, null)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Resta una chiave già finita: non conta, perché la pulizia registrata la supera.
    }
  }

  /** Il valore della copia locale, o `null` se non c'è **o non si legge**: per ciò che, se manca, non fa danni. */
  private suspend fun readCache(key: String): String? = cacheRead(key)?.value

  /** R39.5 · E-321 · Una lettura riuscita della copia locale ([value] `null`: la chiave non c'è). */
  private class CacheRead(val value: String?)

  /** R39.5 · E-321 · La lettura di [key], o `null` se adesso non si legge. Senza copia locale: nessun valore. */
  private suspend fun cacheRead(key: String): CacheRead? {
    val c = cache ?: return CacheRead(null)
    return try {
      CacheRead(c.read(key))
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
  }

  /**
   * R39.5 · E-321 · Scrive la copia dello stato o dell'aspetto, che lo Store sa ridire: se il disco non la prende, la
   * lettura va avanti lo stesso. Le scritture che contano (l'uscita finita) controllano l'esito da sé.
   */
  private suspend fun writeCache(key: String, value: String) {
    try {
      cache?.write(key, value)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // La prossima lettura riuscita la riscrive.
    }
  }

  private suspend fun wipeLocked(at: Long, durableBackoff: WipeBackoff?): Boolean {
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
    if (failed) {
      recordWipeFailure(at, durableBackoff)
      return false
    }
    try {
      cache?.write(CACHE_WIPED, at.toString())
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      recordWipeFailure(at, durableBackoff)
      return false
    }
    wipedHandled = at
    clearExitSeen(at)
    clearWipeBackoff(at)
    return cache != null
  }

  private fun effectiveBackoff(at: Long, mode: WipeBackoffMode, durable: WipeBackoff?): WipeBackoff? {
    val mem = wipeBackoff?.takeIf { it.exitAt == at }
    val disk = durable?.takeIf { it.exitAt == at }
    return when (mode) {
      WipeBackoffMode.None -> null
      WipeBackoffMode.InMemory -> mem
      WipeBackoffMode.Durable -> when {
        mem == null -> disk
        disk == null -> mem
        else -> if (disk.failures >= mem.failures && disk.nextRetryAt >= mem.nextRetryAt) disk else mem
      }
    }
  }

  private fun isWipeBackedOff(at: Long, mode: WipeBackoffMode, durable: WipeBackoff?): Boolean {
    val active = effectiveBackoff(at, mode, durable) ?: return false
    val now = elapsed()
    // Se l'orologio monotono è tornato indietro (riavvio del telefono), non resta mai bloccato.
    if (now < active.failedAt) return false
    return now < active.nextRetryAt
  }

  private suspend fun recordWipeFailure(at: Long, durable: WipeBackoff?) {
    val now = elapsed()
    val mem = wipeBackoff?.takeIf { it.exitAt == at && now >= it.failedAt }
    val disk = durable?.takeIf { it.exitAt == at && now >= it.failedAt }
    val prevFailures = maxOf(mem?.failures ?: 0, disk?.failures ?: 0)
    val failures = (prevFailures + 1).coerceAtMost(MAX_WIPE_BACKOFF_FAILURES)
    val delay = wipeBackoffDelayMs(failures)
    val next = WipeBackoff(exitAt = at, failures = failures, failedAt = now, nextRetryAt = now + delay)
    wipeBackoff = next
    writeWipeBackoff(next)
  }

  private suspend fun readWipeBackoff(): WipeBackoff? {
    val raw = readCache(CACHE_EXIT_BACKOFF) ?: return null
    val parts = raw.split(':')
    if (parts.size != 4) return null
    val exitAt = parts[0].toLongOrNull() ?: return null
    val failures = parts[1].toIntOrNull() ?: return null
    val failedAt = parts[2].toLongOrNull() ?: return null
    val nextRetryAt = parts[3].toLongOrNull() ?: return null
    if (exitAt <= 0L || failures < 1 || nextRetryAt < failedAt || nextRetryAt - failedAt > WIPE_BACKOFF_MAX_MS) return null
    return WipeBackoff(exitAt, failures, failedAt, nextRetryAt)
  }

  private suspend fun writeWipeBackoff(backoff: WipeBackoff) {
    val c = cache ?: return
    try {
      c.write(CACHE_EXIT_BACKOFF, "${backoff.exitAt}:${backoff.failures}:${backoff.failedAt}:${backoff.nextRetryAt}")
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Resta comunque in memoria ([wipeBackoff]) per questo processo.
    }
  }

  private suspend fun clearWipeBackoff(upTo: Long) {
    if (wipeBackoff?.let { it.exitAt <= upTo } == true) wipeBackoff = null
    val c = cache ?: return
    try {
      val stored = readWipeBackoff() ?: return
      if (stored.exitAt <= upTo) c.write(CACHE_EXIT_BACKOFF, null)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Non blocca il completamento della pulizia.
    }
  }

  private data class WipeBackoff(val exitAt: Long, val failures: Int, val failedAt: Long, val nextRetryAt: Long)

  private enum class WipeBackoffMode { None, InMemory, Durable }

  /**
   * R37 · FW-13 · Com'è andata la rilettura dallo Store ([refreshStore]): non tutti i «niente» sono uguali, e
   * [syncRemoteWipe] li dice in modo diverso.
   */
  private sealed interface StoreRead {
    /** Lo Store ha risposto: lo stato letto dal vivo, con l'uscita da remoto da verificare se c'è. */
    data class Live(val state: AccountState, val exit: RemoteExit?) : StoreRead
    /** Definitivo: lo Store non c'è o è troppo vecchio. Lo stato è quello pubblicato, e nessuna uscita è in sospeso. */
    data class Settled(val state: AccountState) : StoreRead
    /** Un guasto che passa: lo Store c'è e non ha dato una risposta che si capisce. */
    data object Unsure : StoreRead
  }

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
   *
   * R37 · revisione · Il lavoro parte anche per un'uscita **già confermata e rimasta a metà**, quando lo Store di adesso
   * non c'è, è troppo vecchio o non dice nessuna uscita (reinstallato, un altro account): i dati di prima vanno tolti
   * comunque. Il lavoro deve potersi rifare (sono cancellazioni) e non deve credere che lo Store sia ancora «uscito».
   */
  fun onWiped(handler: suspend () -> Unit) {
    val reread = synchronized(wipeHandlers) {
      wipeHandlers += handler
      wipePending.also { wipePending = false }
    }
    if (reread && !closed.isCompleted) scope.launch { refresh() }
  }

  /** Un token per il servizio di quest'app (`audience`) con gli ambiti dati. Sta solo in memoria. */
  suspend fun token(audience: String, scopes: Set<String>): TokenResult = token(audience, scopes, null)

  /**
   * F10.9 · R-08 · Come [token], dopo che il server ha rifiutato [rejected] (`401`): lo Store, se e' quello che ha in
   * cache, lo dimentica e ne chiede uno nuovo. Al filo va solo l'impronta ([AccountProtocol.tokenFingerprint]).
   */
  suspend fun token(audience: String, scopes: Set<String>, rejected: String?): TokenResult = withContext(Dispatchers.IO) {
    if ((host == null || hostRefresh != null) && ensureHost() is AccountState.NoStore) return@withContext TokenResult.Unavailable("no_store")
    if (inWipeHandler()) return@withContext TokenResult.SignedOut
    val r = sessionCall(AccountProtocol.METHOD_TOKEN, buildJsonObject {
      put("audience", audience)
      putJsonArray("scopes") { scopes.sorted().forEach { add(JsonPrimitive(it)) } }
      if (rejected != null) put(AccountProtocol.KEY_REJECTED_TOKEN, AccountProtocol.tokenFingerprint(rejected))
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
    if ((host == null || hostRefresh != null) && ensureHost() is AccountState.NoStore) return@withContext AppKeyResult.NoStore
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
    if ((host == null || hostRefresh != null) && ensureHost() is AccountState.NoStore) return@withContext PlacesResult.NoStore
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
    if ((host == null || hostRefresh != null) && ensureHost() is AccountState.NoStore) return@withContext PlacesAccess.NO_STORE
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
    if ((host == null || hostRefresh != null) && ensureHost() is AccountState.NoStore) return@withContext emptyList()
    val r = call(AccountProtocol.METHOD_BACKUP_AVAILABLE) ?: return@withContext emptyList()
    (r["items"] as? JsonArray)?.mapNotNull {
      val o = it as? JsonObject ?: return@mapNotNull null
      BackupInfo(o.long("n"), o.long("createdAt"), o.long("size"), (o["epoch"] as? JsonPrimitive)?.intOrNull ?: 0)
    }.orEmpty()
  }

  /** Un token Google per [service], col consenso dato nello Store (N6: in F10.4 lo Store risponde sempre «non concesso»). */
  suspend fun google(service: String): GoogleTokenResult = withContext(Dispatchers.IO) {
    if ((host == null || hostRefresh != null) && ensureHost() is AccountState.NoStore) return@withContext GoogleTokenResult.NoStore
    if (inWipeHandler()) return@withContext GoogleTokenResult.SignedOut
    val r = sessionCall(AccountProtocol.METHOD_GOOGLE, buildJsonObject { put("service", service) }) ?: return@withContext GoogleTokenResult.NoStore
    if ((r["ok"] as? JsonPrimitive)?.booleanOrNull == true) {
      val token = (r["accessToken"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@withContext GoogleTokenResult.NoStore
      return@withContext GoogleTokenResult.Ok(token, elapsed() + ((r["expiresIn"] as? JsonPrimitive)?.longOrNull ?: 0) * 1000)
    }
    when ((r["reason"] as? JsonPrimitive)?.content) {
      "needs_consent" -> GoogleTokenResult.NeedsConsent
      "no_play_services" -> GoogleTokenResult.NoPlayServices
      // R39.5 · `unavailable`: lo Store adesso non sa rispondere. Si riprova, e non è un permesso negato.
      "offline", "unavailable" -> GoogleTokenResult.Offline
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
        capabilities = emptySet()
        setState(AccountState.NoStore, visible = true)
        null
      }
      is CallResult.Failed -> null
    }
  }

  companion object {
    private const val CACHE_STATE = "state"
    private const val CACHE_APPEARANCE = "appearance"
    internal const val CACHE_WIPED = "wipedHandledAt"
    /** R37 · revisione · L'uscita da remoto vista e non ancora finita: si toglie solo a pulizia registrata in [CACHE_WIPED]. */
    internal const val CACHE_EXIT = "exitPendingAt"
    /** R38 · FW-13 · Ritmo d'attesa durevole dopo un `onWiped` fallito, accanto a [CACHE_EXIT]. */
    private const val CACHE_EXIT_BACKOFF = "exitPendingBackoff"
    private const val WIPE_BACKOFF_INITIAL_MS = 1_000L
    private const val WIPE_BACKOFF_MAX_MS = 60_000L
    private const val MAX_WIPE_BACKOFF_FAILURES = 30
    private val jvmFallbackStartNanos: Long = System.nanoTime()

    private fun defaultElapsedMillis(): Long = try {
      SystemClock.elapsedRealtime()
    } catch (_: RuntimeException) {
      // Prove pure JVM senza Robolectric (es. engine-account-testing): android.jar lancia "not mocked".
      (System.nanoTime() - jvmFallbackStartNanos) / 1_000_000L
    }

    private fun wipeBackoffDelayMs(failures: Int): Long {
      val shift = (failures - 1).coerceIn(0, 20)
      return (WIPE_BACKOFF_INITIAL_MS shl shift).coerceAtMost(WIPE_BACKOFF_MAX_MS)
    }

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

    /**
     * R39.4 · [accountVisible] da una risposta **viva** di `state`, mai dalla copia locale. Falso solo con nessuno dentro e un `false` JSON vero: un campo
     * che manca, un `null` o una stringa lasciano tutto com'era.
     */
    internal fun visibleFrom(s: JsonObject): Boolean =
      (s["signedIn"] as? JsonPrimitive)?.booleanOrNull == true ||
        (s[AccountProtocol.KEY_ACCOUNT_OPEN] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull != false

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
