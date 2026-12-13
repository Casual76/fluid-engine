package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * R38 · P-35 · **L'ospite delle immagini per la tastiera** (`assist_images`), il pezzo che PampAI passa ad
 * `AiAssistHost(results = …, parts = listOf(AiAssistImagesHost(…), AiAssistWebHost(…), …))`.
 *
 * - Annuncia la capacita' `assist_images` con blocco `images: {"version": 1}` solo col 5 e `assist_history`;
 * - espone `assist_scope.images` (solo con `ScopeImages`), senza nomi di chiavi, cifre ne' aperture della galleria;
 * - pubblica le miniature ricodificate a 320 px JPEG senza EXIF in `AiAssistResultRegistry` (`KindThumb`, `ttl`, 1 ora)
 *   e tiene in memoria i riferimenti sorgente legati al pacchetto che ha chiesto (`publishBatch`);
 * - risponde a `images_fetch` scaricando (web, 20 s) o chiedendo la consegna (galleria, 60 s), controllando URL pubblico
 *   HTTPS (`AiAssistWebGuard`), magic bytes, MIME, 20 MiB e 50 MP, ricodificando senza EXIF/GPS (≤ 4096 px) e
 *   consegnando in modo `once` (`KindImage`);
 * - tiene per 1 ora anche le copie sorgente delle modifiche finite (`SourceEdit`, V3-15) indipendentemente da
 *   `result_release`, e le toglie alla scadenza o alla revoca;
 * - controlla i limiti per domanda, minuto e giorno di `cerca_immagini`/`cerca_foto` e di `images_fetch`.
 */
class AiAssistImagesHost(
  val provider: AiAssistImagesProvider = AiAssistImagesProvider { AiAssistImagesCapabilities() },
  val fetcher: AiAssistImageFetcher = AiAssistImageFetcher { _, _ -> throw AiAssistImageFetchException(AiAssistImages.FetchUnavailableReason) },
  val codec: AiAssistImageCodec = AiAssistBitmapImageCodec,
  val limits: AiAssistImagesLimits = AiAssistImagesLimits(),
  val temps: AiAssistImageTemps? = null,
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
  private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
  private val wallClock: () -> Long = { System.currentTimeMillis() },
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val log: ((String) -> Unit)? = null,
) : AiAssistHostPart() {
  internal override val feature = AiAssistFeatures.Images
  private lateinit var host: AiAssistHost
  private val registry get() = checkNotNull(host.results)
  private val lock = Any()

  private class HeldItem(
    val packageName: String,
    val resultId: String,
    val itemId: String,
    val source: String,
    val sourceRef: AiAssistImageSourceRef,
    val need: String,
    val thumbId: String?,
    val expiresAtMillis: Long,
    val ownedFile: File? = null,
  )

  private class FetchJob(
    val requestId: String,
    val packageName: String,
    val need: String,
    val listener: AiAssistListener?,
    @Volatile var job: Job? = null,
    val notified: AtomicBoolean = AtomicBoolean(false),
  )

  private val held = LinkedHashMap<String, HeldItem>()
  private val editItems = LinkedHashMap<String, AiAssistImageContext>()
  private val activeFetches = LinkedHashMap<String, FetchJob>()
  private val fetchMinuteStarts = HashMap<String, ArrayDeque<Long>>()
  private val searchQuestionCounts = LinkedHashMap<String, Int>()
  private val searchMinuteStarts = HashMap<String, ArrayDeque<Long>>()
  private val searchDayStarts = HashMap<String, ArrayDeque<Long>>()

  internal override val methods: Map<String, AiAssistPartMethod> = mapOf(
    AiAssistImages.MethodFetch to AiAssistPartMethod { caller, request, listener -> fetchMethod(caller, request, listener) },
  )

  override fun attach(host: AiAssistHost) {
    this.host = host
    require(host.results != null) { "assist_images richiede il registro dei risultati (P-31a)" }
    // All'avvio di PampAI (P-35 § 8): rimuove eventuali copie `SourceEdit` orfane rimaste da un arresto precedente.
    runCatching { temps?.cleanTemps() }
  }

  override fun scopeBlock(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): JsonObject? {
    if (AiAssistPolicy.ScopeImages !in entry.scopes) return null
    val pkg = caller.packageName
    val imagesConsent = host.needConsent(pkg, AiAssistError.NeedsImages) == AiAssistConsentState.Allowed
    val galleryConsent = host.needConsent(pkg, AiAssistError.NeedsGallery) == AiAssistConsentState.Allowed
    val caps = runCatching { provider.capabilities(caller) }.getOrNull()
      ?: AiAssistImagesCapabilities(webReady = false, webReason = AiAssistImages.ReasonUnavailable, galleryReady = false, galleryReason = AiAssistImages.ReasonUnavailable)

    val webService = caps.webService?.let { AiAssistRedaction.scrub(it).take(80) }?.takeIf { it.isNotBlank() && AiAssistRedaction.firstMarker(it) < 0 }
    val webScope = if (!imagesConsent) {
      AiAssistImageSourceScope(ready = false, service = webService, reason = AiAssistImages.ReasonConsentRequired)
    } else {
      AiAssistImageSourceScope(ready = caps.webReady, service = webService, reason = if (caps.webReady) null else caps.webReason)
    }

    val galleryScope = when {
      !imagesConsent || !galleryConsent -> AiAssistImageSourceScope(ready = false, reason = AiAssistImages.ReasonConsentRequired)
      caps.galleryReady -> AiAssistImageSourceScope(ready = true, reason = null)
      else -> AiAssistImageSourceScope(ready = false, reason = caps.galleryReason ?: AiAssistImages.ReasonUnavailable)
    }

    val editScope = editSummary(caller, entry)
    val overallReady = imagesConsent && (webScope.ready || galleryScope.ready)
    val overallReason = when {
      overallReady -> null
      !imagesConsent -> AiAssistImages.ReasonConsentRequired
      else -> webScope.reason ?: galleryScope.reason ?: AiAssistImages.ReasonUnavailable
    }
    return AiAssistImagesWire.imagesScopeJson(
      AiAssistImagesScope(
        version = AiAssistImages.Version,
        ready = overallReady,
        reason = overallReason,
        max = limits.maxImagesPerResponse,
        web = webScope,
        gallery = galleryScope,
        edit = editScope,
      ),
    )
  }

  private fun editSummary(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): AiAssistImageEditSummary {
    if (AiAssistPolicy.ScopeImageEdit !in entry.scopes) {
      return AiAssistImageEditSummary(ready = false, reason = AiAssistError.NotAuthorized)
    }
    val editHost = host.parts.filterIsInstance<AiAssistImageEditHost>().firstOrNull()
      ?: return AiAssistImageEditSummary(ready = false, reason = AiAssistImages.ReasonUnavailable)
    val editCaps = runCatching { editHost.editor.capabilities(caller) }.getOrNull()
      ?: return AiAssistImageEditSummary(ready = false, reason = AiAssistError.NotReady)
    if (!editCaps.ready) {
      return AiAssistImageEditSummary(ready = false, reason = editCaps.refusal ?: AiAssistError.NotReady)
    }
    if (host.needConsent(caller.packageName, AiAssistError.NeedsImageEdit) != AiAssistConsentState.Allowed) {
      return AiAssistImageEditSummary(ready = false, reason = AiAssistImages.ReasonConsentRequired)
    }
    return AiAssistImageEditSummary(ready = true, reason = null)
  }

  // ── pubblicazione miniature e contesto ────────────────────────────────────────────────────────────────────

  /**
   * Pubblica fino a [AiAssistImagesLimits.maxImagesPerResponse] (6) immagini trovate per [caller]:
   * - ricodifica ogni miniatura a ≤ 320 px JPEG senza EXIF e la pubblica nel provider dei risultati (`KindThumb`, `ttl`, 1 ora);
   * - tiene il riferimento sorgente legato solo a [caller] fino alla scadenza (1 ora), alla morte dell'app o alla revoca;
   * - torna sia [AiAssistImageBatch] (per l'evento `images` verso la tastiera, senza byte) sia [AiAssistPublishedImages.modelView]
   *   (testo ripulito per il modello, privo di titoli, autori, pagine, domini, album, nomi di file, descrizioni e persone).
   */
  fun publishBatch(caller: AiAssistCaller, candidates: List<AiAssistImageCandidate>): AiAssistPublishedImages {
    val pkg = caller.packageName
    host.consentRefusal(pkg, setOf(AiAssistError.NeedsImages))?.let { throw AiAssistException(it) }
    pruneExpired()
    val now = wallClock()
    val resultId = AiAssistChatIds.next()
    val items = ArrayList<AiAssistImageItem>()
    val licenseCodes = HashMap<String, String?>()
    val toHold = ArrayList<HeldItem>()

    val kept = candidates.take(limits.maxImagesPerResponse)
    for ((index, candidate) in kept.withIndex()) {
      if (candidate.source == AiAssistImages.SourceGallery &&
        host.needConsent(pkg, AiAssistError.NeedsGallery) != AiAssistConsentState.Allowed
      ) {
        continue
      }
      val itemId = candidate.id?.take(AiAssistProtocol.MaxIdChars)?.takeIf { it.isNotEmpty() } ?: "i${index + 1}"
      val need = if (candidate.source == AiAssistImages.SourceGallery) AiAssistError.NeedsGallery else AiAssistError.NeedsImages
      val encodedThumb = encodeThumb(candidate.thumbBytes) ?: continue
      val file = registry.newFile(AiAssistResult.KindThumb)
      val published = try {
        file.writeBytes(encodedThumb.bytes)
        host.publishResult(
          packageName = pkg,
          need = need,
          kind = AiAssistResult.KindThumb,
          mime = AiAssistFileTypes.Jpeg,
          file = file,
          mode = AiAssistResult.ModeTtl,
          ttlMillis = limits.ttlMillis,
        )
      } catch (e: Exception) {
        runCatching { file.delete() }
        if (e is AiAssistException) throw e
        continue
      }
      val ref = AiAssistResultRef.of(published.json(now)) ?: continue
      val cleanTitle = candidate.title?.let { AiAssistRedaction.scrub(it).take(300) }?.takeIf { it.isNotBlank() }
      val cleanSite = AiAssistImageSite(
        name = AiAssistRedaction.scrub(candidate.site.name).take(120),
        page = candidate.site.page?.let { AiAssistRedaction.scrub(it).take(2_048) },
      )
      val cleanCredit = candidate.credit?.let { c ->
        AiAssistImageCredit(
          creator = c.creator?.let { AiAssistRedaction.scrub(it).take(160) },
          license = c.license?.let { AiAssistRedaction.scrub(it).take(120) },
          licenseUrl = c.licenseUrl?.let { AiAssistRedaction.scrub(it).take(512) },
        )
      }
      val expiresIn = (published.expiresAtMillis - now).coerceAtLeast(0L)
      items += AiAssistImageItem(
        id = itemId,
        source = candidate.source,
        thumb = AiAssistImageThumb(ref, encodedThumb.width, encodedThumb.height),
        full = AiAssistImageFullInfo(candidate.fullMime, candidate.fullWidth, candidate.fullHeight),
        title = cleanTitle,
        site = cleanSite,
        credit = cleanCredit,
        takenAtMillis = candidate.takenAtMillis,
        expiresInMillis = expiresIn,
      )
      licenseCodes[itemId] = candidate.licenseCode
      toHold += HeldItem(
        packageName = pkg,
        resultId = resultId,
        itemId = itemId,
        source = candidate.source,
        sourceRef = candidate.sourceRef,
        need = need,
        thumbId = published.id,
        expiresAtMillis = published.expiresAtMillis,
      )
    }

    synchronized(lock) {
      for (h in toHold) held[heldKey(h.packageName, h.resultId, h.itemId)] = h
    }

    val batch = AiAssistImageBatch(resultId, items)
    val modelView = buildModelView(items, licenseCodes)
    return AiAssistPublishedImages(batch, modelView)
  }

  private fun buildModelView(items: List<AiAssistImageItem>, licenseCodes: Map<String, String?>): String {
    if (items.isEmpty()) return "Nessuna immagine trovata."
    val webItems = items.filter { it.source != AiAssistImages.SourceGallery }
    val galleryItems = items.filter { it.source == AiAssistImages.SourceGallery }
    return when {
      galleryItems.isEmpty() -> AiAssistKeyboardModelView.formatWebImages(webItems, licenseCodes)
      webItems.isEmpty() -> AiAssistKeyboardModelView.formatGalleryPhotos(galleryItems)
      else -> AiAssistKeyboardModelView.formatWebImages(webItems, licenseCodes) + "\n" +
        AiAssistKeyboardModelView.formatGalleryPhotos(galleryItems)
    }
  }

  /**
   * V3-15 (prova 40): registra il risultato di una modifica finita come elemento `source: "edit"` vivo per la sua ora,
   * indipendente da `result_release` del file consegnato. Puo' essere indicato in `images.context` e modificato di nuovo;
   * sparisce alla scadenza o alla revoca.
   */
  fun registerEditResult(
    packageName: String,
    opId: String,
    bytes: ByteArray,
    mime: String,
    width: Int,
    height: Int,
    expiresAtMillis: Long = wallClock() + limits.ttlMillis,
    resultId: String = AiAssistChatIds.next(),
  ): AiAssistImageContext {
    pruneExpired()
    val file = temps?.newTemp() ?: File.createTempFile("assist-edit-held-", ".img")
    file.writeBytes(bytes)
    val id = resultId.take(AiAssistProtocol.MaxIdChars).takeIf { it.isNotEmpty() } ?: AiAssistChatIds.next()
    val itemId = AiAssistImages.EditItemId
    val item = HeldItem(
      packageName = packageName,
      resultId = id,
      itemId = itemId,
      source = AiAssistImages.SourceEdit,
      sourceRef = AiAssistImageSourceRef.Edit(file.absolutePath, mime),
      need = AiAssistError.NeedsImageEdit,
      thumbId = null,
      expiresAtMillis = expiresAtMillis,
      ownedFile = file,
    )
    val ctx = AiAssistImageContext(id, itemId)
    synchronized(lock) {
      held[heldKey(packageName, id, itemId)] = item
      editItems["$packageName|$opId"] = ctx
    }
    note("images: registrato SourceEdit ${width}x$height (${bytes.size} byte)")
    return ctx
  }

  /** Rimuove la voce `SourceEdit` di [opId] (es. modifica revocata/annullata durante la consegna). */
  internal fun removeEditResult(packageName: String, opId: String) {
    val file = synchronized(lock) {
      val ctx = editItems.remove("$packageName|$opId") ?: return@synchronized null
      held.remove(heldKey(packageName, ctx.resultId, ctx.itemId))?.ownedFile
    }
    file?.let { runCatching { it.delete() } }
  }

  /** Riferimento `{resultId, itemId}` del risultato di una modifica finita (`source: "edit"`), se ancora vivo. */
  fun editItemFor(packageName: String, opId: String): AiAssistImageContext? {
    pruneExpired()
    return synchronized(lock) {
      val ctx = editItems["$packageName|$opId"] ?: return@synchronized null
      if (held[heldKey(packageName, ctx.resultId, ctx.itemId)] != null) ctx else {
        editItems.remove("$packageName|$opId")
        null
      }
    }
  }

  /** Verifica e filtra `images.context` per [packageName]: solo elementi vivi di questo pacchetto, solo `resultId`/`itemId`/`source`. */
  internal fun resolveContext(packageName: String, context: List<AiAssistImageContext>): List<AiAssistImageContextRef> {
    pruneExpired()
    return synchronized(lock) {
      context.take(AiAssistImages.MaxContext).mapNotNull { c ->
        val item = held[heldKey(packageName, c.resultId, c.itemId)] ?: return@mapNotNull null
        AiAssistImageContextRef(item.resultId, item.itemId, item.source)
      }
    }
  }

  /** Controlla e consuma un posto per una ricerca di immagini (`cerca_immagini` o `cerca_foto`, P-35 § 8). */
  fun tryConsumeSearch(packageName: String, questionId: String): String? {
    val now = wallClock()
    synchronized(lock) {
      val qCount = searchQuestionCounts[questionId] ?: 0
      if (qCount >= limits.maxSearchesPerQuestion) {
        return "Limite di ricerche immagini per questa domanda raggiunto (${limits.maxSearchesPerQuestion})."
      }
      val minWindow = searchMinuteStarts.getOrPut(packageName) { ArrayDeque() }
      while (minWindow.isNotEmpty()) {
        val first = minWindow.peekFirst() ?: break
        if (now - first >= 60_000L) minWindow.pollFirst() else break
      }
      if (minWindow.size >= limits.searchesPerMinute) {
        return "Troppe ricerche di immagini in questo minuto: riprova tra poco."
      }
      val dayWindow = searchDayStarts.getOrPut(packageName) { ArrayDeque() }
      while (dayWindow.isNotEmpty()) {
        val first = dayWindow.peekFirst() ?: break
        if (now - first >= 86_400_000L) dayWindow.pollFirst() else break
      }
      if (dayWindow.size >= limits.searchesPerDay) {
        return "Limite giornaliero di ricerche di immagini raggiunto."
      }
      searchQuestionCounts[questionId] = qCount + 1
      while (searchQuestionCounts.size > MaxTrackedQuestions) {
        val oldest = searchQuestionCounts.keys.firstOrNull() ?: break
        searchQuestionCounts.remove(oldest)
      }
      minWindow.addLast(now)
      dayWindow.addLast(now)
      return null
    }
  }

  // ── recupero per modifica (V2-3, P-35 § 6) ────────────────────────────────────────────────────────────────

  internal class FetchedForEdit(val bytes: ByteArray, val info: AiAssistImageInfo, val mime: String)

  /** Controlla che `(resultId, itemId)` esista, sia vivo e appartenga a [packageName]. */
  internal fun hasHeldItem(packageName: String, resultId: String, itemId: String): Boolean {
    pruneExpired()
    return synchronized(lock) { held[heldKey(packageName, resultId, itemId)] != null }
  }

  /**
   * Scarica o legge l'immagine tenuta per `startImageEditFor` (V2-3, senza `fileOpenMillis`):
   * - proprieta' verificata su [caller.packageName] (un'altra app riceve `result_gone`);
   * - stessi controlli di `images_fetch` (URL HTTPS pubblico, timeout 20 s web / 60 s galleria, 20 MiB, magic bytes, 50 MP).
   */
  internal suspend fun fetchForEdit(caller: AiAssistCaller, resultId: String, itemId: String): FetchedForEdit {
    val pkg = caller.packageName
    pruneExpired()
    val item = synchronized(lock) { held[heldKey(pkg, resultId, itemId)] }
      ?: throw AiAssistException(AiAssistError(AiAssistError.ResultGone))
    if (item.source == AiAssistImages.SourceGallery &&
      host.needConsent(pkg, AiAssistError.NeedsGallery) != AiAssistConsentState.Allowed
    ) {
      throw AiAssistException(AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsGallery)))
    }
    val data = readSourceBytes(caller, item)
    val info = validateIncomingImage(data)
    val mime = if (info.type == AiAssistFileTypes.Sniffed.Png) AiAssistFileTypes.Png else AiAssistFileTypes.Jpeg
    return FetchedForEdit(data.bytes, info, mime)
  }

  // ── images_fetch (P-35 § 5, §§ 8–9) ───────────────────────────────────────────────────────────────────────

  private fun refuse(e: AiAssistError) = AiAssistHost.AskOutcome(AiAssistProtocol.errorResponse(e), null)

  private fun fetchMethod(caller: AiAssistCaller, json: JsonObject?, listener: AiAssistListener?): AiAssistHost.AskOutcome {
    val pkg = caller.packageName
    val entry = host.policy.entryFor(pkg)
    if (entry == null || host.needConsent(pkg, AiAssistError.NeedsApp) == AiAssistConsentState.Denied || AiAssistPolicy.ScopeImages !in entry.scopes) {
      return refuse(AiAssistError(AiAssistError.NotAuthorized))
    }
    if (!host.supportsHistory) {
      return refuse(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsImages)))
    }
    val proto = with(AiAssistProtocol) { json?.get("protocol").long()?.toInt() }
    if (proto != AiAssistProtocol.PROTOCOL_HISTORY) {
      return refuse(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsImages)))
    }
    host.consentRefusal(pkg, setOf(AiAssistError.NeedsImages))?.let { return refuse(it) }

    val resultId = with(AiAssistProtocol) { json?.get("resultId").str()?.take(MaxIdChars) }
    val itemId = with(AiAssistProtocol) { json?.get("itemId").str()?.take(MaxIdChars) }
    if (resultId.isNullOrEmpty() || itemId.isNullOrEmpty()) return refuse(AiAssistError(AiAssistError.Failed))

    pruneExpired()
    val item = synchronized(lock) { held[heldKey(pkg, resultId, itemId)] }
      ?: return refuse(AiAssistError(AiAssistError.ResultGone))
    if (item.source == AiAssistImages.SourceGallery &&
      host.needConsent(pkg, AiAssistError.NeedsGallery) != AiAssistConsentState.Allowed
    ) {
      return refuse(AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsGallery)))
    }

    val requestId = UUID.randomUUID().toString()
    val fetchJob = synchronized(lock) {
      val running = activeFetches.values.count { it.packageName == pkg }
      if (running >= limits.fetchConcurrentPerApp) {
        return refuse(AiAssistError(AiAssistError.Busy, retryAfterMillis = 2_000L))
      }
      val now = clock()
      val window = fetchMinuteStarts.getOrPut(pkg) { ArrayDeque() }
      while (window.isNotEmpty()) {
        val first = window.peekFirst() ?: break
        if (now - first >= 60_000L) window.pollFirst() else break
      }
      if (window.size >= limits.fetchPerMinute) {
        val oldest = window.peekFirst() ?: now
        val retry = (60_000L - (now - oldest)).coerceAtLeast(1L)
        return refuse(AiAssistError(AiAssistError.LimitReached, retryAfterMillis = retry))
      }
      window.addLast(now)
      FetchJob(requestId, pkg, item.need, listener).also { activeFetches[requestId] = it }
    }

    val admission = registry.admit(pkg, AiAssistResult.KindImage, limits.maxBytes, item.need)
    val reservation = when (admission) {
      is AiAssistResultAdmission.Refused -> {
        synchronized(lock) { activeFetches.remove(requestId) }
        return refuse(admission.error)
      }
      is AiAssistResultAdmission.Admitted -> admission.reservation
    }

    fetchJob.job = scope.launch {
      try {
        executeFetch(caller, fetchJob, item, reservation)
      } finally {
        reservation.cancel()
        synchronized(lock) { activeFetches.remove(requestId) }
        runCatching { listener?.closed() }
      }
    }
    val session = AiAssistHost.Session(requestId, caller, false, listener)
    return AiAssistHost.AskOutcome(buildJsonObject { put("requestId", requestId) }, session)
  }

  private suspend fun executeFetch(
    caller: AiAssistCaller,
    fetchJob: FetchJob,
    item: HeldItem,
    reservation: AiAssistResultReservation,
  ) {
    val pkg = caller.packageName
    val requestId = fetchJob.requestId
    val listener = fetchJob.listener
    fun sendFail(error: AiAssistError) {
      if (fetchJob.notified.compareAndSet(false, true)) {
        listener?.let { runCatching { it.deliver(AiAssistImagesWire.fetchFailedBatch(requestId, error)) } }
      }
    }
    try {
      val now = wallClock()
      if (item.expiresAtMillis <= now) {
        sendFail(AiAssistError(AiAssistError.ResultGone))
        return
      }
      val data = readSourceBytes(caller, item)
      val info = validateIncomingImage(data)
      val encoded = withContext(io) { reencodeFull(data.bytes, info) }
      val remainingTtl = (item.expiresAtMillis - wallClock()).coerceAtLeast(1_000L)
      val file = registry.newFile(AiAssistResult.KindImage)
      val published = try {
        withContext(io) {
          file.writeBytes(encoded.bytes)
          host.publishResult(
            packageName = pkg,
            need = item.need,
            kind = AiAssistResult.KindImage,
            mime = encoded.mime,
            file = file,
            mode = AiAssistResult.ModeOnce,
            ttlMillis = remainingTtl,
            reservation = reservation,
          )
        }
      } catch (e: Exception) {
        runCatching { file.delete() }
        if (e is AiAssistException) { sendFail(e.error); return }
        sendFail(AiAssistError(AiAssistError.NoSpace))
        return
      }
      val done = AiAssistImagesWire.fetchDoneBatch(requestId, published, wallClock(), encoded.width, encoded.height)
      if (fetchJob.notified.compareAndSet(false, true)) {
        listener?.let { runCatching { it.deliver(done) } }
      }
      note("images_fetch: consegnata (${encoded.bytes.size} byte)")
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiAssistException) {
      sendFail(e.error)
    } catch (e: OutOfMemoryError) {
      sendFail(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchTooLarge))
    } catch (_: Throwable) {
      sendFail(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchNetwork))
    }
  }

  private suspend fun readSourceBytes(caller: AiAssistCaller, item: HeldItem): AiAssistImageFetchData {
    val ref = item.sourceRef
    if (ref is AiAssistImageSourceRef.Edit) {
      val f = File(ref.filePath)
      if (!f.isFile) throw AiAssistException(AiAssistError(AiAssistError.ResultGone))
      return withContext(io) { AiAssistImageFetchData(f.readBytes(), ref.mime) }
    }
    if (ref is AiAssistImageSourceRef.Web) {
      if (AiAssistWebGuard.validateUrl(ref.url) !is AiAssistWebUrlCheck.Allowed) {
        throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchRefused))
      }
    }
    val timeout = if (item.source == AiAssistImages.SourceGallery) limits.fetchGalleryTimeoutMillis else limits.fetchWebTimeoutMillis
    return try {
      withTimeout(timeout) { withContext(io) { fetcher.fetch(caller, ref) } }
    } catch (e: TimeoutCancellationException) {
      val reason = if (item.source == AiAssistImages.SourceGallery) AiAssistImages.FetchUnreachable else AiAssistImages.FetchNetwork
      throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = reason))
    } catch (e: AiAssistImageFetchException) {
      val reason = e.reason.takeIf { it in AiAssistImages.FetchReasons } ?: AiAssistImages.FetchNetwork
      throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = reason))
    } catch (e: AiAssistException) {
      throw e
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      val reason = if (item.source == AiAssistImages.SourceGallery) AiAssistImages.FetchUnreachable else AiAssistImages.FetchNetwork
      throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = reason))
    }
  }

  private fun validateIncomingImage(data: AiAssistImageFetchData): AiAssistImageInfo {
    if (data.bytes.isEmpty()) {
      throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchUnsupported))
    }
    if (data.bytes.size.toLong() > limits.maxBytes) {
      throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchTooLarge))
    }
    val info = AiAssistImageHeader.read(data.bytes)
      ?: throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchUnsupported))
    if (data.declaredMime != null && !AiAssistFileTypes.matches(data.declaredMime, info.type)) {
      throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchUnsupported))
    }
    if (info.pixels > limits.maxPixels) {
      throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchTooLarge))
    }
    return info
  }

  private class EncodedImage(val bytes: ByteArray, val mime: String, val width: Int, val height: Int)

  private fun encodeThumb(raw: ByteArray): EncodedImage? = runCatching {
    if (raw.isEmpty() || raw.size.toLong() > limits.maxBytes) return null
    val info = AiAssistImageHeader.read(raw) ?: return null
    if (info.pixels > limits.maxPixels) return null
    val decoded = codec.decode(raw, 4L * limits.thumbLongSide * limits.thumbLongSide)
    val oriented = AiAssistImageOps.orient(decoded, info.orientation)
    val (w, h) = AiAssistImageOps.fit(oriented.width, oriented.height, limits.thumbLongSide)
    val resized = AiAssistImageOps.resize(oriented, w, h)
    EncodedImage(codec.encode(resized, AiAssistFileTypes.Jpeg, 85), AiAssistFileTypes.Jpeg, w, h)
  }.getOrNull()

  private fun reencodeFull(raw: ByteArray, info: AiAssistImageInfo): EncodedImage {
    val decoded = try {
      codec.decode(raw, limits.maxPixels)
    } catch (e: OutOfMemoryError) {
      throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchTooLarge))
    } catch (_: Exception) {
      throw AiAssistException(AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchUnsupported))
    }
    val oriented = AiAssistImageOps.orient(decoded, info.orientation)
    val (w, h) = AiAssistImageOps.fit(oriented.width, oriented.height, limits.maxFullLongSide)
    val fitted = AiAssistImageOps.resize(oriented, w, h)
    val keepPng = info.type == AiAssistFileTypes.Sniffed.Png && hasTransparency(fitted)
    val outMime = if (keepPng) AiAssistFileTypes.Png else AiAssistFileTypes.Jpeg
    val bytes = codec.encode(fitted, outMime, 92)
    return EncodedImage(bytes, outMime, w, h)
  }

  private fun hasTransparency(raster: AiAssistRaster): Boolean =
    raster.pixels.any { (it ushr 24) and 0xFF < 255 }

  // ── vita, scadenze, morte dell'app, revoca ────────────────────────────────────────────────────────────────

  /** Rimuove gli elementi scaduti (oltre 1 ora, D3) e i loro file temporanei. */
  fun pruneExpired() {
    val now = wallClock()
    val filesToDelete = ArrayList<File>()
    synchronized(lock) {
      val it = held.values.iterator()
      while (it.hasNext()) {
        val item = it.next()
        if (item.expiresAtMillis <= now) {
          item.ownedFile?.let { filesToDelete += it }
          it.remove()
        }
      }
      editItems.entries.removeAll { (_, ctx) ->
        held.values.none { it.resultId == ctx.resultId && it.itemId == ctx.itemId }
      }
    }
    filesToDelete.forEach { runCatching { it.delete() } }
  }

  override fun consentChanged(packageName: String, need: String, consent: AiAssistConsentState) {
    if (consent == AiAssistConsentState.Allowed) return
    val filesToDelete = ArrayList<File>()
    val toCancel = ArrayList<FetchJob>()
    synchronized(lock) {
      val it = held.values.iterator()
      while (it.hasNext()) {
        val item = it.next()
        if (item.packageName != packageName) continue
        val remove = when (need) {
          AiAssistError.NeedsApp -> true
          AiAssistError.NeedsImages -> item.source == AiAssistImages.SourceWeb || item.source == AiAssistImages.SourceGallery
          AiAssistError.NeedsGallery -> item.source == AiAssistImages.SourceGallery
          AiAssistError.NeedsImageEdit -> item.source == AiAssistImages.SourceEdit
          else -> false
        }
        if (remove) {
          item.ownedFile?.let { filesToDelete += it }
          it.remove()
        }
      }
      if (need == AiAssistError.NeedsApp || need == AiAssistError.NeedsImageEdit) {
        editItems.keys.removeAll { it.startsWith("$packageName|") }
      }
      if (need == AiAssistError.NeedsApp || need == AiAssistError.NeedsImages || need == AiAssistError.NeedsGallery) {
        activeFetches.values.filter { fj ->
          fj.packageName == packageName &&
            (need == AiAssistError.NeedsApp || need == AiAssistError.NeedsImages || fj.need == AiAssistError.NeedsGallery)
        }.forEach { toCancel += it }
      }
    }
    val error = when {
      need == AiAssistError.NeedsApp && consent == AiAssistConsentState.Denied -> AiAssistError(AiAssistError.NotAuthorized)
      need == AiAssistError.NeedsApp -> AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsApp))
      else -> AiAssistError(AiAssistError.ConsentRequired, needs = setOf(need))
    }
    toCancel.forEach { fj ->
      if (fj.notified.compareAndSet(false, true)) {
        fj.listener?.let { l ->
          runCatching { l.deliver(AiAssistImagesWire.fetchFailedBatch(fj.requestId, error)) }
          runCatching { l.closed() }
        }
      }
      fj.job?.cancel()
    }
    filesToDelete.forEach { runCatching { it.delete() } }
  }

  /**
   * Morte dell'app (prova 6): le immagini trovate (`web`, `gallery`) e le loro miniature spariscono;
   * le modifiche (`SourceEdit`, pagate) restano fino alla fine dell'ora o alla revoca.
   */
  override fun callerGone(packageName: String, sessionId: String) {
    val toCancel = ArrayList<FetchJob>()
    synchronized(lock) {
      held.values.removeAll { it.packageName == packageName && it.source != AiAssistImages.SourceEdit }
      activeFetches.values.filter { it.packageName == packageName }.forEach { toCancel += it }
    }
    toCancel.forEach { fj ->
      fj.notified.set(true)
      fj.job?.cancel()
    }
  }

  override fun inFlight(packageName: String): Int =
    synchronized(lock) { activeFetches.values.count { it.packageName == packageName } }

  override fun cancelAll() {
    val toCancel: List<FetchJob>
    val filesToDelete = ArrayList<File>()
    synchronized(lock) {
      toCancel = activeFetches.values.toList()
      activeFetches.clear()
      held.values.forEach { it.ownedFile?.let { f -> filesToDelete += f } }
      held.clear()
      editItems.clear()
    }
    val interrupted = AiAssistError(AiAssistError.Interrupted)
    toCancel.forEach { fj ->
      if (fj.notified.compareAndSet(false, true)) {
        fj.listener?.let { l ->
          runCatching { l.deliver(AiAssistImagesWire.fetchFailedBatch(fj.requestId, interrupted)) }
          runCatching { l.closed() }
        }
      }
      fj.job?.cancel()
    }
    filesToDelete.forEach { runCatching { it.delete() } }
  }

  private fun heldKey(pkg: String, resultId: String, itemId: String): String = "$pkg|$resultId|$itemId"

  private fun note(message: String) { log?.let { runCatching { it(message) } } }

  private companion object {
    const val MaxTrackedQuestions = 512
  }
}

private val AiAssistImages.FetchUnavailableReason: String get() = AiAssistImages.FetchNetwork

/**
 * R38 · P-35 (H3) · **L'ospite della ricerca web di testo per la tastiera** (`assist_web`), il pezzo che PampAI passa ad
 * `AiAssistHost(parts = listOf(…, AiAssistWebHost(…)))`.
 *
 * - Annuncia la capacita' `assist_web` con blocco `web: {"version": 1}` solo col 5 e `assist_history`;
 * - espone `assist_scope.web` solo per app con `ScopeWeb` (prova 26); il flag remoto `web_search` spento lascia viva la
 *   ricerca pubblica gratuita;
 * - controlla i limiti per domanda e giornalieri per app degli strumenti web (`cerca_web`, `leggi_pagina`, `wikipedia`,
 *   `definizione`, `valuta`, P-35 § 8, prova 33).
 */
class AiAssistWebHost(
  val provider: AiAssistWebProvider = AiAssistWebProvider { AiAssistWebCapabilities() },
  val limits: AiAssistWebLimits = AiAssistWebLimits(),
  private val wallClock: () -> Long = { System.currentTimeMillis() },
) : AiAssistHostPart() {
  internal override val feature = AiAssistFeatures.Web
  private lateinit var host: AiAssistHost
  private val lock = Any()

  private val questionSearches = LinkedHashMap<String, Int>()
  private val questionPages = LinkedHashMap<String, Int>()
  private val dayCounts = HashMap<String, Int>()
  private var lastDay: String? = null

  override fun attach(host: AiAssistHost) {
    this.host = host
  }

  override fun scopeBlock(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): JsonObject? {
    if (AiAssistPolicy.ScopeWeb !in entry.scopes) return null
    val webConsent = host.needConsent(caller.packageName, AiAssistError.NeedsWeb) == AiAssistConsentState.Allowed
    if (!webConsent) {
      return AiAssistImagesWire.webScopeJson(
        AiAssistWebScope(version = AiAssistWeb.Version, ready = false, reason = AiAssistWeb.ReasonConsentRequired),
      )
    }
    val caps = runCatching { provider.capabilities(caller) }.getOrNull() ?: AiAssistWebCapabilities(enabled = false)
    return AiAssistImagesWire.webScopeJson(
      AiAssistWebScope(
        version = AiAssistWeb.Version,
        ready = caps.enabled,
        reason = if (caps.enabled) null else AiAssistWeb.ReasonDisabled,
      ),
    )
  }

  /**
   * Controlla e consuma un uso di [toolName] per [packageName] nella domanda [questionId] (P-35 § 8, prova 33).
   * Ritorna `null` se ammesso, oppure un messaggio pulito da restituire allo strumento (la domanda finisce bene).
   */
  fun tryConsumeTool(packageName: String, questionId: String, toolName: String, language: String = "it"): String? {
    if (toolName !in AiAssistToolRules.KeyboardWebTools) return AiAssistToolRules.RefusedText
    val day = Instant.ofEpochMilli(wallClock()).atZone(ZoneOffset.UTC).toLocalDate().toString()
    val en = AiAssistTexts.en(language)
    synchronized(lock) {
      if (lastDay != day) {
        dayCounts.keys.removeAll { !it.contains("|$day|") }
        lastDay = day
      }
      if (toolName == "leggi_pagina") {
        val qPages = questionPages[questionId] ?: 0
        if (qPages >= limits.maxPagesPerQuestion) {
          return if (en) "Page reading limit reached for this question (${limits.maxPagesPerQuestion})."
          else "Limite di pagine lette per questa domanda raggiunto (${limits.maxPagesPerQuestion})."
        }
        val dayKey = "$packageName|$day|page"
        val used = dayCounts[dayKey] ?: 0
        if (used >= limits.pagesPerDay) {
          return if (en) "Daily page reading limit reached (${limits.pagesPerDay})."
          else "Limite giornaliero di pagine lette raggiunto (${limits.pagesPerDay})."
        }
        questionPages[questionId] = qPages + 1
        pruneQuestionMap(questionPages)
        dayCounts[dayKey] = used + 1
        return null
      }
      // cerca_web, wikipedia, definizione, valuta condividono il tetto di 3 ricerche per domanda (P-35 § 8).
      val qSearches = questionSearches[questionId] ?: 0
      if (qSearches >= limits.maxSearchesPerQuestion) {
        return if (en) "Web search limit reached for this question (${limits.maxSearchesPerQuestion})."
        else "Limite di ricerche web per questa domanda raggiunto (${limits.maxSearchesPerQuestion})."
      }
      val bucket = if (toolName == "cerca_web") "search" else "ref"
      val limit = if (toolName == "cerca_web") limits.searchesPerDay else limits.referencePerDay
      val dayKey = "$packageName|$day|$bucket"
      val used = dayCounts[dayKey] ?: 0
      if (used >= limit) {
        return if (en) "Daily web search limit reached ($limit)."
        else "Limite giornaliero di ricerche web raggiunto ($limit)."
      }
      questionSearches[questionId] = qSearches + 1
      pruneQuestionMap(questionSearches)
      dayCounts[dayKey] = used + 1
      return null
    }
  }

  private fun pruneQuestionMap(map: LinkedHashMap<String, Int>) {
    while (map.size > MaxTrackedQuestions) {
      val oldest = map.keys.firstOrNull() ?: break
      map.remove(oldest)
    }
  }

  private companion object {
    const val MaxTrackedQuestions = 512
  }
}
