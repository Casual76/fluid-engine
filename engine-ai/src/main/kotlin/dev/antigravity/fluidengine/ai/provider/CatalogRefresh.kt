package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.ModelCatalogStore
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.net.AiHttp
import java.util.UUID
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.math.ceil
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement

/** Il turno si prende prima dei GET. La pubblicazione locale usa lo stesso mutex, i GET ne restano fuori. */
internal class CatalogRefresh {
  // Una nuova directory, un altro servizio o la riapertura del processo iniziano serie distinte.
  val series = UUID.randomUUID().toString()
  val publication = Mutex()
  @Volatile var generation = 0L
  // Una sola pubblicazione volatile per tutte le scadenze. La lettura sul dispatcher HTTP
  // ordina la consegna locale rispetto alle pubblicazioni senza bloccare la rete.
  class Window(val main: Long?, val catalogue: ModelCatalogue?, private val failure: AiError?) {
    constructor(main: Long?, catalogue: ModelCatalogue?) : this(main, catalogue, null)

    fun failureAt(at: Long): AiError? = failure?.takeIf { main != null && at < main }
  }
  @Volatile var window = Window(null, null)
    private set
  var retryMain: Long?
    get() = window.main
    set(value) { window = Window(value, window.catalogue) }

  fun install(deadline: Long?, catalogue: ModelCatalogue?) {
    window = Window(deadline, catalogue)
  }
  var priceRevision: String? = null // Letta e scritta sotto il mutex dei file.

  /**
   * P-73, dopo il riesame · Il catalogo in cache e' stato letto senza le modalita' della trascrizione (prima di
   * `OpenRouterProvider.MODELS_PATH`): gli mancano i prezzi e i modelli di trascrizione che solo il catalogo generale elenca,
   * come il primo gratuito. Il prossimo `refreshIfStale` lo rinfresca anche prima del giorno; una lettura riuscita lo spegne.
   * Letto e scritto sotto il mutex dei file.
   */
  @Volatile var modalitiesStale = false

  val chatRevision = SelectionRevision()
  var excludedAfter = 0L // Sotto publication. Solo un GET successivo può confermare il ritorno.

  // Sotto publication. Un numero assegnato non prova né un prezzo né un'attesa.
  private var published = 0L

  suspend fun <T> ifCurrent(ticket: Long, publish: suspend () -> T): T? = publication.withLock {
    if (ticket > published) publish() else null
  }

  /** Nello stesso passaggio senza sospensioni che rende visibile il catalogo, anche in caso di annullamento al ritorno. */
  fun record(ticket: Long, deadline: Long?) = record(ticket, deadline, window.catalogue)

  fun record(ticket: Long, deadline: Long?, catalogue: ModelCatalogue?) = record(ticket, Window(deadline, catalogue))

  fun record(ticket: Long, accepted: Window) {
    published = ticket
    window = accepted
  }
}

internal enum class CatalogPart { MAIN, SPEECH, IMAGES }

/** Nessun HTTP effettuato per questa risorsa. Non costituisce una nuova risposta 429/503. */
internal class CatalogWaiting(val until: Long, val catalogue: ModelCatalogue?, val privateFailure: AiError?) : Exception() {
  constructor(until: Long, catalogue: ModelCatalogue?) : this(until, catalogue, null)
}

/** Il registro delle directory è debole. Il client e la lettura in corso tengono vivo il deposito. */
internal class CatalogAccess private constructor(val now: () -> Long, private val lookup: () -> CatalogRefresh?) {
  constructor(now: () -> Long, store: ModelCatalogStore?, provider: ProviderId) : this(now, { store?.refresh(provider) })
  constructor(now: () -> Long, state: CatalogRefresh?) : this(now, { state })
  val state: CatalogRefresh? get() = lookup()
}

internal suspend fun CatalogAccess?.readCatalog(read: suspend () -> ModelCatalogue): ModelCatalogue {
  if (this == null || currentCoroutineContext()[CatalogRequest] != null) return read()
  return try {
    withContext(CatalogRequest(this)) { read() }
  } catch (wait: CatalogWaiting) {
    // Lettura amministrativa o sul client d'invio. Nessuna conferma di chiave o pubblicazione condivisa.
    wait.catalogue ?: throw wait
  }
}

/** Appartiene a una singola chiamata a listModels, anche con più pagine e client decorati. */
internal class CatalogRequest(private val access: CatalogAccess) : AbstractCoroutineContextElement(Key) {
  constructor(now: () -> Long, state: CatalogRefresh?) : this(CatalogAccess(now, state))
  constructor(now: () -> Long) : this(now, null)
  companion object Key : CoroutineContext.Key<CatalogRequest>

  private val state get() = access.state
  fun now(): Long = access.now()

  var retryMain: Long? = null
    private set

  private var clientAtStart: CatalogRefresh.Window? = null
  private var skippedSpeech = false
  private var skippedImages = false

  /** Ultimo passo non sospendibile prima di openConnection. L'orologio precede la lettura atomica. */
  fun handOff(part: CatalogPart, previous: ModelCatalogue? = null, local: CatalogRefresh? = null) {
    val at = now()
    // Per lo stesso client il GET principale consegnato apre il turno locale. Una risposta
    // privata di un turno precedente non può annullarlo. Il deposito condiviso è invece
    // consultato alla consegna di ogni risorsa, incluse pagine successive e dettagli immagini.
    if (part == CatalogPart.MAIN) clientAtStart = local?.window
    val own = clientAtStart
    val current = state?.window
    fun until(window: CatalogRefresh.Window?): Long? = when (part) {
      CatalogPart.MAIN -> window?.main
      CatalogPart.SPEECH -> window?.catalogue?.sttRetryAtMillis
      CatalogPart.IMAGES -> window?.catalogue?.imageRetryAtMillis
    }
    val shared = current?.takeIf { it.catalogue != null || it.main != null }
    val source = shared ?: CatalogRefresh.Window(null, previous)
    val sharedDeadline = until(source)
    val ownDeadline = until(own)
    val later = ownDeadline != null && (sharedDeadline == null || ownDeadline > sharedDeadline)
    val deadline = (if (later) ownDeadline else sharedDeadline) ?: return
    if (at >= deadline) return
    if (part == CatalogPart.SPEECH) skippedSpeech = true
    if (part == CatalogPart.IMAGES) skippedImages = true
    // Anche se il client è rimasto in coda, l'errore vale solo nella finestra che lo ha pubblicato.
    val failure = if (part == CatalogPart.MAIN) own?.failureAt(at) else null
    throw CatalogWaiting(deadline, if (later) own?.catalogue else source.catalogue, failure)
  }

  /** Solo le parti saltate non hanno una nuova risposta. Confrontarle alla pubblicazione, anche dopo /key. */
  fun preserveSkipped(result: ModelCatalogue): ModelCatalogue = preserveSkipped(result, null)

  fun preserveSkipped(result: ModelCatalogue, local: CatalogRefresh.Window): ModelCatalogue {
    if (!skippedSpeech && !skippedImages) return result
    // Il primo GET può fallire prima che il client abbia un elenco privato. Il termine esiste
    // comunque. Manteniamo le righe disponibili senza prezzi, solo per le risorse non rilette.
    val projected = local.main?.let { (local.catalogue ?: result).waitForMain(it) } ?: local.catalogue
    return preserveSkipped(result, projected)
  }

  fun preserveSkipped(result: ModelCatalogue, local: ModelCatalogue?): ModelCatalogue {
    if (!skippedSpeech && !skippedImages) return result
    val sources = listOfNotNull(result, local, state?.window?.catalogue)
    val speech = if (skippedSpeech) sources.maxBy { it.sttRetryAtMillis ?: Long.MIN_VALUE } else result
    val images = if (skippedImages) sources.maxBy { it.imageRetryAtMillis ?: Long.MIN_VALUE } else result
    if (speech === result && images === result) return result
    return result.copy(
      stt = if (speech === result) result.stt else speech.stt.map { it.withoutPrices() },
      sttRetryAtMillis = speech.sttRetryAtMillis,
      image = if (images === result) result.image else images.image.map { it.withoutPrices() },
      imageRetryAtMillis = images.imageRetryAtMillis,
    )
  }

  suspend fun get(http: AiHttp, url: String, headers: Map<String, String>): JsonElement? =
    get(http, url, headers, null)

  suspend fun get(http: AiHttp, url: String, headers: Map<String, String>, local: CatalogRefresh?): JsonElement? {
    var retryAfter: Double? = null
    return try {
      http.getJson(url, headers, { handOff(CatalogPart.MAIN, local = local) }) { code, fields ->
        if (code == 429 || code == 503) retryAfter = AiErrorMapper.parseRetryAfter(fields, null, "", now())
      }.body
    } catch (e: AiError) {
      if (e.httpCode == 429 || e.httpCode == 503) retryMain = retryDeadline(e, retryAfter, now())
      throw e
    }
  }
}

internal suspend fun AiHttp.getCatalog(url: String, headers: Map<String, String>): JsonElement? {
  val request = currentCoroutineContext()[CatalogRequest] ?: return getJson(url, headers).body
  return request.get(this, url, headers)
}

internal fun retryDeadline(error: AiError, retryAfter: Double?, at: Long): Long {
  val delay = (retryAfter ?: (error as? AiError.RateLimited)?.retryAfterSec)
    ?.takeIf { it.isFinite() && it >= 0.0 } ?: 60.0
  val millis = ceil(delay * 1000).toLong()
  return if (at > Long.MAX_VALUE - millis) Long.MAX_VALUE else at + millis
}

internal fun ModelInfo.withoutPrices() =
  copy(free = false, pricing = emptyMap(), pricePromptPerM = null, priceCompletionPerM = null)

internal fun ModelCatalogue.waitForMain(deadline: Long) = copy(
  stt = stt.map { it.withoutPrices() },
  image = image.map { it.withoutPrices() },
  sttRetryAtMillis = maxOf(sttRetryAtMillis ?: 0L, deadline),
  imageRetryAtMillis = maxOf(imageRetryAtMillis ?: 0L, deadline),
)
