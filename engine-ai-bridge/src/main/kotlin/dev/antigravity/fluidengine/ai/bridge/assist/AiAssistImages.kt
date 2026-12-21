package dev.antigravity.fluidengine.ai.bridge.assist

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

// R38 · P-35 · `assist_images` e `assist_web` (proposta § P-35, H2, H3, H4): le immagini e la ricerca web nelle
// risposte di Aria per Fluid Keyboard. Qui i tipi comuni, i limiti, i blocchi di `assist_scope`, le interfacce per
// PampAI e le guardie dell'engine (URL/SSRF, vista ripulita per il modello, politica zero-spesa di `cerca_web`, tetto
// mensile di Brave e conferme H4). Il filo sta in `AiAssistImagesWire.kt`, i pezzi dell'ospite in
// `AiAssistImagesHost.kt`, il cliente in `AiAssistImagesClient.kt`.

/**
 * R38 · P-35 · Le costanti della ricerca immagini per la tastiera (`assist_images`).
 */
object AiAssistImages {
  /** La versione del blocco `images` (negoziazione e `assist_scope`). */
  const val Version = 1

  /** Il metodo del ponte per scaricare o consegnare l'immagine intera in modo `once`. */
  const val MethodFetch = "images_fetch"

  // Le sorgenti degli elementi di un evento `images`.
  const val SourceWeb = "web"
  const val SourceGallery = "gallery"

  /** Risultato di una modifica (V3-15): vivo per la sua ora, puo' tornare in `images.context` per un'altra modifica. */
  const val SourceEdit = "edit"

  /** `itemId` fisso degli elementi `SourceEdit` esposti in `AiAssistImageEditResult.editItem` (V3-15). */
  const val EditItemId = "e1"

  /** Le sorgenti che l'app puo' chiedere in `images.sources`. */
  val Sources: Set<String> = setOf(SourceWeb, SourceGallery)

  /** Tutte le sorgenti possibili negli elementi `images` e in `images.context`. */
  val AllSources: Set<String> = setOf(SourceWeb, SourceGallery, SourceEdit)

  /** Quante immagini di una risposta precedente possono entrare in `images.context`. */
  const val MaxContext = 2

  // Motivi di `assist_scope.images.sources.gallery` (nessuna apertura della galleria).
  const val ReasonNotInstalled = "not_installed"
  const val ReasonConsentRequired = "consent_required"
  const val ReasonLocked = "locked"
  const val ReasonUnavailable = "unavailable"

  // Motivi di `image_fetch_failed` (P-35 § 9).
  const val FetchNetwork = "network"
  const val FetchUnsupported = "unsupported"
  const val FetchTooLarge = "too_large"
  const val FetchLocked = "locked"
  const val FetchUnreachable = "unreachable"
  const val FetchRefused = "refused"

  /** I motivi di `image_fetch_failed` che passano sul filo (mai la frase di un servizio). */
  val FetchReasons: Set<String> = setOf(FetchNetwork, FetchUnsupported, FetchTooLarge, FetchLocked, FetchUnreachable, FetchRefused)

  /**
   * Elenco chiuso dei codici di licenza Openverse che possono arrivare al modello (P-35 § 1, V3-7):
   * nessun testo libero della pagina o dell'autore arriva mai al modello.
   */
  val OpenverseLicenseCodes: Set<String> = setOf(
    "by", "by-sa", "by-nc", "by-nc-sa", "by-nd", "by-nc-nd", "cc0", "pdm", "sampling+", "nc-sampling+",
  )
}

/**
 * R38 · P-35 (H3) · Le costanti della ricerca web di testo per la tastiera (`assist_web`).
 */
object AiAssistWeb {
  /** La versione del blocco `web` (negoziazione e `assist_scope`). */
  const val Version = 1

  const val ReasonConsentRequired = "consent_required"
  const val ReasonDisabled = "disabled"
}

/**
 * R38 · P-35 § 8 · I limiti delle immagini per la tastiera, tenuti a parte da [AiAssistLimits] per preservare le firme
 * JVM della R37.
 */
data class AiAssistImagesLimits(
  val maxImagesPerResponse: Int = 6,
  val maxSearchesPerQuestion: Int = 3,
  val maxEditsPerQuestion: Int = 1,
  val searchesPerMinute: Int = 20,
  val searchesPerDay: Int = 200,
  val braveMonthlyDefault: Int = 1_000,
  val fetchPerMinute: Int = 10,
  val fetchConcurrentPerApp: Int = 1,
  val fetchWebTimeoutMillis: Long = 20_000L,
  val fetchGalleryTimeoutMillis: Long = 60_000L,
  val ttlMillis: Long = 3_600_000L,
  val thumbLongSide: Int = 320,
  val maxBytes: Long = 20L * 1024 * 1024,
  val maxPixels: Long = 50_000_000L,
  val maxFullLongSide: Int = 4_096,
)

/**
 * R38 · P-35 § 8 (H3) · I limiti degli strumenti web di testo per la tastiera.
 */
data class AiAssistWebLimits(
  val maxSearchesPerQuestion: Int = 3,
  val maxPagesPerQuestion: Int = 3,
  val searchesPerDay: Int = 100,
  val pagesPerDay: Int = 200,
  val referencePerDay: Int = 200,
  val maxRedirects: Int = 5,
)

// ── la domanda dell'app (assist_ask v5) ──────────────────────────────────────────────────────────────────────

/**
 * R38 · P-35 § 1 · Un'immagine di una risposta precedente ancora viva su cui l'utente sta continuando («rendila in
 * bianco e nero»). Solo `resultId` e `itemId`, validi solo per il pacchetto che li ha ricevuti.
 */
data class AiAssistImageContext(val resultId: String, val itemId: String)

/**
 * R38 · P-35 § 1 · Cosa chiede la tastiera per le immagini in `assist_ask` del 5.
 *
 * @param accept vero se l'app accetta immagini in questa domanda (spento in incognito, a schermo bloccato e nei campi speciali).
 * @param max quante immagini al piu' nella risposta (tagliato a `1..6` dall'ospite).
 * @param sources le sorgenti chieste (`web`, `gallery`).
 * @param context fino a [AiAssistImages.MaxContext] immagini di turni precedenti su cui continuare.
 */
data class AiAssistImageOptions(
  val accept: Boolean = true,
  val max: Int = 6,
  val sources: List<String> = listOf(AiAssistImages.SourceWeb, AiAssistImages.SourceGallery),
  val context: List<AiAssistImageContext> = emptyList(),
)

/**
 * R38 · P-35 § 1 (H3) · Cosa chiede la tastiera per la ricerca web di testo in `assist_ask` del 5.
 */
data class AiAssistWebOptions(val accept: Boolean = true)

/**
 * R38 · P-35 § 1 · Un elemento di `images.context` gia' verificato dall'ospite (appartenente al chiamante e ancora vivo):
 * al modello arrivano **solo** [itemId] e [source], mai titolo o sito (V2-1, V3-7).
 */
data class AiAssistImageContextRef(val resultId: String, val itemId: String, val source: String)

/**
 * R38 · P-35 § 1 · Le opzioni del gruppo immagini come arrivano all'esecutore di PampAI (`AiAssistCall.images`), gia'
 * controllate su ambito, consenso e proprieta' del contesto.
 */
data class AiAssistImageCallOptions(
  val max: Int,
  val sources: Set<String>,
  val galleryAllowed: Boolean,
  val context: List<AiAssistImageContextRef> = emptyList(),
)

// ── assist_scope ─────────────────────────────────────────────────────────────────────────────────────────────

/** Stato di una sorgente (`web` o `gallery`) nel blocco `assist_scope.images`. */
data class AiAssistImageSourceScope(
  val ready: Boolean,
  val service: String? = null,
  val reason: String? = null,
)

/** Stato sintetico della modifica nel blocco `assist_scope.images.edit` (`ready` e `reason` da P-32). */
data class AiAssistImageEditSummary(
  val ready: Boolean,
  val reason: String? = null,
)

/** R38 · P-35 § 1 · Il blocco `images` di `assist_scope` letto dall'app ([AiAssistStatus.images]). */
data class AiAssistImagesScope(
  val version: Int,
  val ready: Boolean,
  val reason: String? = null,
  val max: Int = 6,
  val web: AiAssistImageSourceScope = AiAssistImageSourceScope(false),
  val gallery: AiAssistImageSourceScope = AiAssistImageSourceScope(false),
  val edit: AiAssistImageEditSummary = AiAssistImageEditSummary(false),
)

/** R38 · P-35 § 1 (H3) · Il blocco `web` di `assist_scope` letto dall'app ([AiAssistStatus.web]). */
data class AiAssistWebScope(
  val version: Int,
  val ready: Boolean,
  val reason: String? = null,
)

/**
 * R38 · P-35 · Il blocco `images` di [AiAssistStatus.blocks], letto: null se PampAI non ha concordato `assist_images`
 * o se l'app non ha l'ambito `images`.
 */
val AiAssistStatus.images: AiAssistImagesScope?
  get() = blocks[AiAssistFeatures.Images.block]?.let { AiAssistImagesWire.imagesScopeOf(it.content) }

/**
 * R38 · P-35 (H3) · Il blocco `web` di [AiAssistStatus.blocks], letto: null se PampAI non ha concordato `assist_web`
 * o se l'app non ha l'ambito `web`.
 */
val AiAssistStatus.web: AiAssistWebScope?
  get() = blocks[AiAssistFeatures.Web.block]?.let { AiAssistImagesWire.webScopeOf(it.content) }

// ── eventi `images`, `edit_started` e `images_fetch` ─────────────────────────────────────────────────────────

/** Miniatura di un'immagine nell'evento `images`: nessun byte sul filo, riferimento P-31a in modo `ttl` (320 px JPEG). */
data class AiAssistImageThumb(val ref: AiAssistResultRef, val width: Int, val height: Int)

/** Metadati dichiarati dell'immagine intera prima di `images_fetch` (nessun byte, nessun URI). */
data class AiAssistImageFullInfo(val mime: String, val width: Int, val height: Int)

/** Immagine intera consegnata da `images_fetch`: riferimento P-31a in modo `once`, ricodificata senza EXIF/GPS. */
data class AiAssistImageFull(val ref: AiAssistResultRef, val width: Int, val height: Int)

/** Sito di origine mostrato sotto l'immagine dalla tastiera (D3). Mai dato al modello (V3-7). */
data class AiAssistImageSite(val name: String, val page: String? = null) {
  override fun toString(): String = "AiAssistImageSite(name=$name, hasPage=${page != null})"
}

/** Crediti e licenza (solo Openverse; assente per Brave e galleria). Solo alla tastiera, mai al modello (V2-1). */
data class AiAssistImageCredit(val creator: String? = null, val license: String? = null, val licenseUrl: String? = null) {
  override fun toString(): String = "AiAssistImageCredit(hasCreator=${creator != null}, hasLicense=${license != null})"
}

/** Un elemento dell'evento `images` (senza byte). [toString] non espone titolo, pagina o crediti. */
data class AiAssistImageItem(
  val id: String,
  val source: String,
  val thumb: AiAssistImageThumb,
  val full: AiAssistImageFullInfo,
  val title: String? = null,
  val site: AiAssistImageSite,
  val credit: AiAssistImageCredit? = null,
  val takenAtMillis: Long? = null,
  val expiresInMillis: Long = 3_600_000L,
) {
  override fun toString(): String = "AiAssistImageItem(id=$id, source=$source, full=${full.width}x${full.height})"
}

/** Un evento `images` sul canale di ritorno della domanda (prima di `done`, senza byte). */
data class AiAssistImageBatch(
  val resultId: String,
  val items: List<AiAssistImageItem>,
) {
  override fun toString(): String = "AiAssistImageBatch(resultId=$resultId, items=${items.size})"
}

/**
 * R38 · P-35 § 6 · L'evento `edit_started`: la modifica e' partita come lavoro asincrono (`opId`), fuori dai 120 s
 * della domanda; la tastiera la segue con `image_edit_status(opId)`. [toString] omette [instruction] e [opId].
 */
data class AiAssistImageEditStarted(
  val resultId: String,
  val itemId: String,
  val opId: String,
  val instruction: String,
) {
  override fun toString(): String = "AiAssistImageEditStarted(resultId=$resultId, itemId=$itemId)"
}

/** L'esito di `AiAssistClient.fetchImage(resultId, itemId)`. */
sealed interface AiAssistImageFetchResult {
  data class Ready(val full: AiAssistImageFull) : AiAssistImageFetchResult
  data class Failed(val error: AiAssistError) : AiAssistImageFetchResult
}

/**
 * R38 · P-35 § 6 (V2-3) · La sorgente di una modifica avviata dall'ospite per conto dell'app
 * (`AiAssistHost.startImageEditFor`): un'immagine gia' tenuta in PampAI (web, galleria o risultato di modifica).
 */
sealed interface AiAssistImageEditSource {
  data class Held(val resultId: String, val itemId: String) : AiAssistImageEditSource
}

// ── contratti lato PampAI (ospite) ───────────────────────────────────────────────────────────────────────────

/** Riferimento interno alla sorgente reale di un'immagine tenuta da PampAI, usato solo da `images_fetch` e `startImageEditFor`. */
sealed interface AiAssistImageSourceRef {
  data class Web(val url: String, val declaredMime: String = AiAssistFileTypes.Jpeg) : AiAssistImageSourceRef {
    override fun toString(): String = "AiAssistImageSourceRef.Web(mime=$declaredMime)"
  }

  data class Gallery(val photoId: String, val declaredMime: String = AiAssistFileTypes.Jpeg) : AiAssistImageSourceRef {
    override fun toString(): String = "AiAssistImageSourceRef.Gallery(mime=$declaredMime)"
  }

  data class Edit(val filePath: String, val mime: String) : AiAssistImageSourceRef {
    override fun toString(): String = "AiAssistImageSourceRef.Edit(mime=$mime)"
  }
}

/**
 * Un risultato candidato (da Brave Search, Openverse o MyCloud Gallery) che PampAI passa ad
 * `AiAssistImagesHost.publishBatch`: l'engine ricodifica la miniatura a 320 px JPEG senza EXIF, la pubblica in P-31a,
 * lega il `resultId`/`itemId` al pacchetto che ha chiesto e produce sia l'evento `images` per la tastiera sia il testo
 * ripulito per il modello (senza titoli, autori, domini, album, nomi file, descrizioni o persone).
 */
class AiAssistImageCandidate(
  val source: String,
  val thumbBytes: ByteArray,
  val fullMime: String,
  val fullWidth: Int,
  val fullHeight: Int,
  val site: AiAssistImageSite,
  val sourceRef: AiAssistImageSourceRef,
  val title: String? = null,
  val credit: AiAssistImageCredit? = null,
  /** Solo per Openverse: codice licenza chiuso (`by`, `by-sa`, `cc0`…). Valori fuori elenco si scartano per il modello. */
  val licenseCode: String? = null,
  val takenAtMillis: Long? = null,
  val id: String? = null,
) {
  override fun toString(): String = "AiAssistImageCandidate(source=$source, ${fullWidth}x$fullHeight, thumbBytes=${thumbBytes.size})"
}

/** Risultato della pubblicazione di un gruppo di immagini: evento per la tastiera + vista sicura per il modello. */
data class AiAssistPublishedImages(
  val batch: AiAssistImageBatch,
  val modelView: String,
) {
  override fun toString(): String = "AiAssistPublishedImages(resultId=${batch.resultId}, items=${batch.items.size})"
}

/** Byte grezzi letti da [AiAssistImageFetcher.fetch] (prima del cancello di decodifica e ricodifica senza EXIF). */
class AiAssistImageFetchData(val bytes: ByteArray, val declaredMime: String? = null) {
  override fun toString(): String = "AiAssistImageFetchData(bytes=${bytes.size}, mime=$declaredMime)"
}

/** Errore tipato del recuperatore (`reason` in [AiAssistImages.FetchReasons], mai un messaggio libero). */
class AiAssistImageFetchException(val reason: String) : Exception(reason)

/** Chi scarica dal sito d'origine (web) o chiede `deliver(withoutLocation = true)` alla galleria, in PampAI. */
fun interface AiAssistImageFetcher {
  suspend fun fetch(caller: AiAssistCaller, source: AiAssistImageSourceRef): AiAssistImageFetchData
}

/** Stato attuale delle sorgenti immagini annunciato in `assist_scope.images`, senza aprire la galleria (prova 22). */
data class AiAssistImagesCapabilities(
  val webReady: Boolean = true,
  val webService: String? = null,
  val webReason: String? = null,
  val galleryReady: Boolean = false,
  val galleryReason: String? = AiAssistImages.ReasonNotInstalled,
)

/** Fornisce lo stato attuale delle sorgenti immagini per `assist_scope` (senza nomi di chiavi ne' cifre). */
fun interface AiAssistImagesProvider {
  fun capabilities(caller: AiAssistCaller): AiAssistImagesCapabilities
}

/**
 * Stato attuale della ricerca web per `assist_scope.web`: [providerSearchEnabled] rispecchia il flag remoto `web_search`
 * (spegne solo la ricerca del servizio, lasciando viva quella pubblica, P-35 § 1 e prova 26).
 */
data class AiAssistWebCapabilities(
  val enabled: Boolean = true,
  val providerSearchEnabled: Boolean = true,
)

/** Fornisce lo stato della ricerca web per `assist_scope.web`. */
fun interface AiAssistWebProvider {
  fun capabilities(caller: AiAssistCaller): AiAssistWebCapabilities
}

/**
 * R38 · P-35 (H4) · Registro delle prime approvazioni per modelli di modifica dal prezzo sconosciuto (`cost = unknown`),
 * per coppia `(packageName, modelKey)`. Dopo la prima conferma dell'utente in Fluid Keyboard quel modello parte senza
 * chiedere (salvo raffiche, domande toccate o secondo piano); revocabile da «App che usano PampAI».
 */
interface AiAssistImageEditApprovals {
  fun isApproved(packageName: String, modelKey: String): Boolean
  fun approve(packageName: String, modelKey: String)

  /**
   * R40 · P-128 · Registra la prima approvazione per [packageName] e [modelKey] portando anche l'[opId] della
   * modifica confermata dall'utente. Di serie delega ad [approve] senza `opId` per piena compatibilita' binaria.
   */
  fun approve(packageName: String, modelKey: String, opId: String) = approve(packageName, modelKey)

  fun revoke(packageName: String, modelKey: String? = null)
}

/** Implementazione in memoria di [AiAssistImageEditApprovals] (per prove e PampAI di prova). */
class InMemoryAiAssistImageEditApprovals : AiAssistImageEditApprovals {
  private val approved = ConcurrentHashMap<String, MutableSet<String>>()

  override fun isApproved(packageName: String, modelKey: String): Boolean =
    approved[packageName]?.contains(modelKey) == true

  override fun approve(packageName: String, modelKey: String) {
    approved.computeIfAbsent(packageName) { ConcurrentHashMap.newKeySet() }.add(modelKey)
  }

  override fun revoke(packageName: String, modelKey: String?) {
    if (modelKey == null) approved.remove(packageName) else approved[packageName]?.remove(modelKey)
  }
}

// ── guardie e agganci dell'engine per H3, V2-1, V3-7, V3-9, V3-14, Brave ─────────────────────────────────────

/** Esito della verifica di un URL pubblico HTTPS ([AiAssistWebGuard]). */
sealed interface AiAssistWebUrlCheck {
  data class Allowed(val normalized: String) : AiAssistWebUrlCheck {
    override fun toString(): String = "AiAssistWebUrlCheck.Allowed(len=${normalized.length})"
  }

  data class Refused(val reason: String) : AiAssistWebUrlCheck
}

/**
 * R38 · P-35 (H3, SafeFetch, V3-9) · Guardia sugli indirizzi web per `images_fetch` e `leggi_pagina`:
 * - solo `https`, nessuna credenziale nell'URL, nessun host locale o IP privato/loopback/link-local/CGNAT/ULA;
 * - rinvii fino a [AiAssistWebLimits.maxRedirects] (5), controllando **ogni** salto (un rinvio verso `http` o un IP
 *   privato si rifiuta: prova 11);
 * - in una domanda toccata (V3-9, prova 38), `leggi_pagina` apre **solo** indirizzi esatti scritti dall'utente nella
 *   domanda o restituiti da `cerca_web` nello stesso giro (nessun percorso o query aggiunta da una pagina ostile).
 */
object AiAssistWebGuard {
  const val ReasonInvalidUrl = "invalid_url"
  const val ReasonNotHttps = "not_https"
  const val ReasonCredentials = "credentials"
  const val ReasonPrivateAddress = "private_address"
  const val ReasonTooManyRedirects = "too_many_redirects"
  const val ReasonNotAllowedWhenTouched = "not_allowed_when_touched"

  private val UrlInText = Regex("(?i)\\bhttps://[^\\s<>\"'«»()\\[\\]]+")
  private const val TrailingPunct = ".,;:!?"

  /** Verifica [url] (solo `https`, niente credenziali, niente host locali o IP privati). */
  fun validateUrl(
    url: String,
    resolveHost: ((String) -> List<InetAddress>)? = null,
  ): AiAssistWebUrlCheck {
    val trimmed = url.trim()
    if (trimmed.isEmpty() || trimmed.length > 4_096 || trimmed.any { it.isISOControl() }) {
      return AiAssistWebUrlCheck.Refused(ReasonInvalidUrl)
    }
    val uri = try {
      URI(trimmed)
    } catch (_: Exception) {
      return AiAssistWebUrlCheck.Refused(ReasonInvalidUrl)
    }
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return AiAssistWebUrlCheck.Refused(ReasonInvalidUrl)
    if (scheme != "https") return AiAssistWebUrlCheck.Refused(ReasonNotHttps)
    if (uri.rawUserInfo != null) return AiAssistWebUrlCheck.Refused(ReasonCredentials)
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.')?.takeIf { it.isNotEmpty() }
      ?: return AiAssistWebUrlCheck.Refused(ReasonInvalidUrl)
    if (isForbiddenHostName(host)) return AiAssistWebUrlCheck.Refused(ReasonPrivateAddress)
    parseLiteralIp(host)?.let { addr ->
      if (isNonPublicAddress(addr)) return AiAssistWebUrlCheck.Refused(ReasonPrivateAddress)
    } ?: run {
      if (resolveHost != null) {
        val resolved = runCatching { resolveHost(host) }.getOrNull()
        if (resolved.isNullOrEmpty() || resolved.any { isNonPublicAddress(it) }) {
          return AiAssistWebUrlCheck.Refused(ReasonPrivateAddress)
        }
      }
    }
    return AiAssistWebUrlCheck.Allowed(normalize(uri))
  }

  /** Verifica l'intera catena di rinvii (iniziale + rinvii), al piu' [maxRedirects] salti. */
  fun validateRedirectChain(
    urls: List<String>,
    maxRedirects: Int = 5,
    resolveHost: ((String) -> List<InetAddress>)? = null,
  ): AiAssistWebUrlCheck {
    if (urls.isEmpty()) return AiAssistWebUrlCheck.Refused(ReasonInvalidUrl)
    if (urls.size - 1 > maxRedirects) return AiAssistWebUrlCheck.Refused(ReasonTooManyRedirects)
    var last: AiAssistWebUrlCheck.Allowed? = null
    for (hop in urls) {
      when (val check = validateUrl(hop, resolveHost)) {
        is AiAssistWebUrlCheck.Refused -> return check
        is AiAssistWebUrlCheck.Allowed -> last = check
      }
    }
    return last ?: AiAssistWebUrlCheck.Refused(ReasonInvalidUrl)
  }

  /** Estrae gli indirizzi `https://` scritti esplicitamente dall'utente nel testo della domanda. */
  fun extractUserUrls(userText: String): Set<String> =
    UrlInText.findAll(userText)
      .map { it.value.trimEnd { c -> c in TrailingPunct } }
      .mapNotNull { (validateUrl(it) as? AiAssistWebUrlCheck.Allowed)?.normalized }
      .toSet()

  /**
   * V3-9 (prova 38): in una domanda toccata `leggi_pagina` accetta [url] solo se e' un URL pubblico HTTPS **identico**
   * (stesso host, percorso e query, senza aggiunte) a uno scritto dall'utente in [userText] oppure a uno uscito da
   * `cerca_web` nello stesso giro ([searchUrlsInTurn]).
   */
  fun validatePageFetch(
    url: String,
    touched: Boolean,
    userText: String,
    searchUrlsInTurn: Collection<String>,
    resolveHost: ((String) -> List<InetAddress>)? = null,
  ): AiAssistWebUrlCheck {
    val base = validateUrl(url, resolveHost)
    if (base !is AiAssistWebUrlCheck.Allowed) return base
    if (!touched) return base
    val allowed = HashSet<String>()
    allowed += extractUserUrls(userText)
    for (s in searchUrlsInTurn) {
      (validateUrl(s) as? AiAssistWebUrlCheck.Allowed)?.let { allowed += it.normalized }
    }
    return if (base.normalized in allowed) base else AiAssistWebUrlCheck.Refused(ReasonNotAllowedWhenTouched)
  }

  internal fun isNonPublicAddress(addr: InetAddress): Boolean {
    if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
      addr.isSiteLocalAddress || addr.isMulticastAddress
    ) return true
    val b = addr.address
    if (addr is Inet4Address && b.size == 4) {
      val b0 = b[0].toInt() and 0xFF
      val b1 = b[1].toInt() and 0xFF
      return when {
        b0 == 0 -> true                                // 0.0.0.0/8
        b0 == 10 -> true                               // 10.0.0.0/8
        b0 == 100 && b1 in 64..127 -> true             // 100.64.0.0/10 CGNAT
        b0 == 127 -> true                              // 127.0.0.0/8 loopback
        b0 == 169 && b1 == 254 -> true                 // 169.254.0.0/16 link-local / cloud metadata
        b0 == 172 && b1 in 16..31 -> true              // 172.16.0.0/12
        b0 == 192 && b1 == 0 && (b[2].toInt() and 0xFF) == 0 -> true
        b0 == 192 && b1 == 168 -> true                 // 192.168.0.0/16
        b0 == 198 && (b1 == 18 || b1 == 19) -> true    // 198.18.0.0/15 benchmark
        b0 >= 224 -> true                              // multicast / reserved
        else -> false
      }
    }
    if (addr is Inet6Address && b.size == 16) {
      val b0 = b[0].toInt() and 0xFF
      val b1 = b[1].toInt() and 0xFF
      val b2 = b[2].toInt() and 0xFF
      val b3 = b[3].toInt() and 0xFF
      // fc00::/7 Unique Local Address (ULA)
      if ((b0 and 0xFE) == 0xFC) return true
      // fe80::/10 link-local e fec0::/10 site-local (deprecato)
      if (b0 == 0xFE && ((b1 and 0xC0) == 0x80 || (b1 and 0xC0) == 0xC0)) return true
      // 100::/64 discard-only (RFC 6666)
      if (b0 == 0x01 && b1 == 0x00 && (2..7).all { b[it].toInt() == 0 }) return true
      // 2002::/16 6to4 (incapsula IPv4 arbitrari, RFC 7526)
      if (b0 == 0x20 && b1 == 0x02) return true
      // 2001:0000::/32 Teredo (RFC 4380), 2001:db8::/32 documentazione (RFC 3849),
      // 2001:2::/48 benchmarking (RFC 5180), 2001:10::/28 e 2001:20::/28 ORCHID
      if (b0 == 0x20 && b1 == 0x01) {
        if (b2 == 0x00 && b3 == 0x00) return true
        if (b2 == 0x0D && b3 == 0xB8) return true
        if (b2 == 0x00 && b3 == 0x02 && b[4].toInt() == 0 && b[5].toInt() == 0) return true
        if (b2 == 0x00 && ((b3 and 0xF0) == 0x10 || (b3 and 0xF0) == 0x20)) return true
      }
      // 64:ff9b::/96 NAT64 well-known (RFC 6052) e 64:ff9b:1::/48 NAT64 locale (RFC 8215)
      if (b0 == 0x00 && b1 == 0x64 && b2 == 0xFF && b3 == 0x9B) {
        val wk = (4..11).all { b[it].toInt() == 0 }
        val local = b[4].toInt() == 0 && (b[5].toInt() and 0xFF) == 0x01
        if (wk || local) return true
      }
      // ::/96 IPv4-compatible (deprecato, incapsula IPv4)
      if ((0..11).all { b[it].toInt() == 0 }) return true
      // ::ffff:0:0:0/96 IPv4-translated (RFC 2765)
      if ((0..7).all { b[it].toInt() == 0 } && (b[8].toInt() and 0xFF) == 0xFF && (b[9].toInt() and 0xFF) == 0xFF && b[10].toInt() == 0 && b[11].toInt() == 0) {
        return true
      }
      // ::ffff:0:0/96 IPv4-mapped IPv6
      val mapped = (0..9).all { b[it].toInt() == 0 } && (b[10].toInt() and 0xFF) == 0xFF && (b[11].toInt() and 0xFF) == 0xFF
      if (mapped) {
        val v4 = InetAddress.getByAddress(b.copyOfRange(12, 16))
        return isNonPublicAddress(v4)
      }
    }
    return false
  }

  private fun isForbiddenHostName(host: String): Boolean {
    if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) return true
    if (host.contains('%')) return true
    if (host.startsWith("[") && host.endsWith("]")) return parseLiteralIp(host.substring(1, host.length - 1))?.let { isNonPublicAddress(it) } ?: true
    return false
  }

  private val NumericIpLabel = Regex("""^(?:\d+|0x[0-9a-f]+)$""")
  private val LoopbackSentinel: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

  private fun parseLiteralIp(host: String): InetAddress? {
    val clean = host.removePrefix("[").removeSuffix("]")
    if (clean.contains(':')) {
      // Un letterale IPv6 malformato viene trattato come non pubblico (fail-closed).
      return runCatching { InetAddress.getByName(clean) }.getOrNull() ?: LoopbackSentinel
    }
    val parts = clean.split('.')
    if (parts.isNotEmpty() && parts.all { NumericIpLabel.matches(it) }) {
      // Qualunque forma abbreviata (127.1), intero (2130706433), esadecimale (0x7f.0.0.1) o ottale con zero iniziale
      // (0177.0.0.1, 012.0.0.1) viene rifiutata come non pubblica per evitare divergenze Java/POSIX (prova 11).
      if (parts.size != 4) return LoopbackSentinel
      val octets = ByteArray(4)
      for (i in 0 until 4) {
        val p = parts[i]
        if (p.startsWith("0x") || (p.length > 1 && p.startsWith('0'))) return LoopbackSentinel
        val v = p.toIntOrNull() ?: return LoopbackSentinel
        if (v !in 0..255) return LoopbackSentinel
        octets[i] = v.toByte()
      }
      return InetAddress.getByAddress(octets)
    }
    return null
  }

  private fun normalize(uri: URI): String {
    val scheme = uri.scheme.lowercase(Locale.ROOT)
    val host = uri.host.lowercase(Locale.ROOT).trimEnd('.')
    val port = if (uri.port == -1 || (scheme == "https" && uri.port == 443)) "" else ":${uri.port}"
    val path = uri.rawPath.orEmpty().ifEmpty { "/" }
    val query = uri.rawQuery?.let { "?$it" }.orEmpty()
    return "$scheme://$host$port$path$query"
  }
}

/**
 * R38 · P-35 (V2-1, V3-7, prove 7, 21, 28, 37) · Il testo che gli strumenti delle immagini danno al modello nel cloud:
 * - per `cerca_immagini`: **solo** `itemId`, `source`, le misure e (per Openverse) il codice chiuso della licenza
 *   ([AiAssistImages.OpenverseLicenseCodes]). Titoli, autori, pagine e **anche il dominio del sito** restano fuori e
 *   vanno solo alla tastiera;
 * - per `cerca_foto`: **solo** il conteggio, `itemId` opaco, `source = gallery` e la data `YYYY-MM-DD`. Mai pixel,
 *   volti, album, nomi di file, descrizioni o nomi di persone;
 * - per `images.context`: **solo** `itemId` e `source`.
 */
object AiAssistKeyboardModelView {

  /** Testo sicuro per il modello dai risultati di `cerca_immagini` (nessun titolo, autore, pagina o dominio). */
  fun formatWebImages(items: List<AiAssistImageItem>, licenseCodes: Map<String, String?> = emptyMap()): String {
    if (items.isEmpty()) return "Nessuna immagine trovata."
    return buildString {
      append("Trovate ").append(items.size).append(" immagini (mostrate all'utente):\n")
      for (item in items) {
        val code = licenseCodes[item.id]?.lowercase(Locale.ROOT)?.trim()?.takeIf { it in AiAssistImages.OpenverseLicenseCodes }
        append("- id=").append(item.id)
        append(" source=").append(item.source)
        append(" size=").append(item.full.width).append('x').append(item.full.height)
        if (code != null) append(" license=").append(code)
        append('\n')
      }
    }.trimEnd()
  }

  /** Testo sicuro per il modello dai risultati di `cerca_foto` (solo id opaco, source e data UTC `YYYY-MM-DD`). */
  fun formatGalleryPhotos(items: List<AiAssistImageItem>): String {
    if (items.isEmpty()) return "Nessuna foto trovata nella galleria."
    return buildString {
      append("Trovate ").append(items.size).append(" foto (mostrate solo all'utente):\n")
      for (item in items) {
        append("- id=").append(item.id)
        append(" source=").append(AiAssistImages.SourceGallery)
        item.takenAtMillis?.let { ms ->
          val date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toString()
          append(" date=").append(date)
        }
        append('\n')
      }
    }.trimEnd()
  }

  /** Testo sicuro per il modello da `images.context` (solo `itemId` e `source`, mai titolo o sito). */
  fun formatContext(context: List<AiAssistImageContextRef>): String {
    if (context.isEmpty()) return ""
    return buildString {
      append("Immagini del turno precedente:\n")
      for (ref in context) {
        append("- id=").append(ref.itemId).append(" source=").append(ref.source).append('\n')
      }
    }.trimEnd()
  }

  /** Messaggio standard quando MyCloud Gallery e' bloccata (P-35 § 4, prova 8): la domanda finisce bene. */
  fun galleryLockedMessage(language: String = "it"): String =
    if (AiAssistTexts.en(language)) "MyCloud Gallery is locked: open it to unlock it."
    else "MyCloud Gallery è bloccata: aprila per sbloccarla."

  /** Messaggio standard quando manca il permesso della galleria (P-35 § 4, E6). */
  fun galleryConsentMissingMessage(language: String = "it"): String =
    if (AiAssistTexts.en(language)) "Searching in MyCloud Gallery isn't enabled for this app."
    else "La ricerca nelle foto di MyCloud Gallery non è attiva per quest'app."
}

/**
 * R38 · P-35 § 1 (V2-11, V3-14, prove 24, 26, 29, 39) · Politica zero-spesa di `cerca_web` nella tastiera:
 * - domanda toccata -> **sempre** motore pubblico gratuito (DuckDuckGo);
 * - flag remoto `web_search` spento -> motore pubblico gratuito;
 * - OpenRouter -> **mai** il plugin a pagamento, sempre motore pubblico gratuito;
 * - Gemini -> ricerca Google solo con chiave `free` e modelli prima di Gemini 3 (Gemini 3+ -> motore pubblico);
 * - Groq -> `browser_search` (P-41) solo con chiave `free`;
 * - tutti gli altri -> motore pubblico gratuito.
 */
object AiAssistKeyboardWebPolicy {
  enum class WebSearchMode { PublicFree, ProviderSearch }

  private val GeminiMajor = Regex("""(?i)(?:^|[/:_-])gemini-(\d+)""")

  fun webSearchMode(
    provider: String,
    touched: Boolean,
    keyFree: Boolean,
    model: String? = null,
    remoteWebSearchEnabled: Boolean = true,
  ): WebSearchMode {
    if (touched || !remoteWebSearchEnabled || !keyFree) return WebSearchMode.PublicFree
    return when (provider.lowercase(Locale.ROOT).trim()) {
      "openrouter" -> WebSearchMode.PublicFree
      "groq" -> WebSearchMode.ProviderSearch
      "gemini", "google" -> {
        val major = model?.let { GeminiMajor.find(it)?.groupValues?.get(1)?.toIntOrNull() }
        if (major != null && major < 3) WebSearchMode.ProviderSearch else WebSearchMode.PublicFree
      }
      else -> WebSearchMode.PublicFree
    }
  }
}

/**
 * R38 · P-35 § 3 (G1, V2-12, H3, prove 13, 14, 24) · Contatore del tetto mensile di Brave Search e scelta del motore
 * (`Brave` finche' c'e' chiave e quota, poi `Openverse` a costo zero).
 *
 * - Il contatore riparte nel giorno [resetDay] del mese (di serie 1, configurabile sul ciclo di Brave, V2-12).
 * - Se Brave restituisce il consumo mensile nelle intestazioni ([recordHeaderUsage]), si usa il massimo tra il contatore
 *   locale e quel numero.
 * - In una domanda toccata ([touched] vero), il tetto effettivo non supera mai [freeCap] (1.000 ricerche gratuite),
 *   anche se l'utente ha alzato [monthlyLimit] (H3, prova 24).
 */
class AiAssistBraveQuota(
  val monthlyLimit: Int = 1_000,
  val resetDay: Int = 1,
  val freeCap: Int = 1_000,
  private val wallClock: () -> Long = { System.currentTimeMillis() },
) {
  enum class ImageSearchProvider { Brave, Openverse }

  private val lock = Any()
  private var cycleKey: String? = null
  private var localCount: Int = 0
  private var headerCount: Int = 0

  /** Quante ricerche Brave sono state contate nel ciclo corrente. */
  fun used(): Int = synchronized(lock) {
    rollIfNeededLocked()
    maxOf(localCount, headerCount)
  }

  /** Sceglie Brave o Openverse prima della chiamata (senza consumare il posto). */
  fun choose(hasBraveKey: Boolean, touched: Boolean = false, braveFailed: Boolean = false): ImageSearchProvider {
    if (!hasBraveKey || braveFailed) return ImageSearchProvider.Openverse
    return synchronized(lock) {
      rollIfNeededLocked()
      val cap = if (touched) minOf(monthlyLimit, freeCap) else monthlyLimit
      if (maxOf(localCount, headerCount) >= cap) ImageSearchProvider.Openverse else ImageSearchProvider.Brave
    }
  }

  /** Consuma un posto Brave se disponibile, altrimenti torna [ImageSearchProvider.Openverse] (zero chiamate a Brave). */
  fun acquire(hasBraveKey: Boolean, touched: Boolean = false): ImageSearchProvider {
    if (!hasBraveKey) return ImageSearchProvider.Openverse
    return synchronized(lock) {
      rollIfNeededLocked()
      val cap = if (touched) minOf(monthlyLimit, freeCap) else monthlyLimit
      if (maxOf(localCount, headerCount) >= cap) return ImageSearchProvider.Openverse
      localCount++
      ImageSearchProvider.Brave
    }
  }

  /** Aggiorna il consumo riportato dalle intestazioni di Brave (se maggiore del locale). */
  fun recordHeaderUsage(usedInCycle: Int) {
    if (usedInCycle < 0) return
    synchronized(lock) {
      rollIfNeededLocked()
      if (usedInCycle > headerCount) headerCount = usedInCycle
    }
  }

  private fun rollIfNeededLocked() {
    val key = currentCycleKey(wallClock(), resetDay.coerceIn(1, 28))
    if (cycleKey != key) {
      cycleKey = key
      localCount = 0
      headerCount = 0
    }
  }

  private fun currentCycleKey(nowMillis: Long, day: Int): String {
    val date = Instant.ofEpochMilli(nowMillis).atZone(ZoneOffset.UTC).toLocalDate()
    val start = if (date.dayOfMonth >= day) date.withDayOfMonth(day) else date.minusMonths(1).withDayOfMonth(day)
    return "${start.year}-${start.monthValue}-${start.dayOfMonth}"
  }
}
