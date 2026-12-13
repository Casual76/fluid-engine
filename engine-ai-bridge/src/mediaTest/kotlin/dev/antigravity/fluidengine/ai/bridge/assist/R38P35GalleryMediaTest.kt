@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.media.FluidFakeMediaSource
import dev.antigravity.fluidengine.media.FluidMediaAccess
import dev.antigravity.fluidengine.media.FluidMediaDelivery
import dev.antigravity.fluidengine.media.FluidMediaItem
import dev.antigravity.fluidengine.media.FluidMediaKind
import dev.antigravity.fluidengine.media.FluidMediaQuery
import dev.antigravity.fluidengine.media.FluidMediaRequest
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · P-35 · Prove della ricerca nella galleria con il vero [FluidFakeMediaSource] di `engine-media`
 * (prove 4, 7, 8, 20, 21 e 22 di [IA] P-35 § 12):
 * - prova 4 e 20: `deliver` riceve `withoutLocation = true` e PampAI ricodifica togliendo comunque ogni EXIF/posizione
 *   anche se la galleria lo ha consegnato per sbaglio (doppia cintura G6);
 * - prova 7 e 21: il testo per il modello non contiene mai album, nomi di file, descrizioni ne' persone: solo date e id;
 * - prova 8: galleria `Locked` -> lo strumento dice «bloccata» e la domanda finisce bene;
 * - prova 22: `assist_scope.images` dice `gallery.reason = locked` senza aprire ne' interrogare la galleria.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class R38P35GalleryMediaTest {

  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p35gallery").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  private fun fakeGallery(): FluidFakeMediaSource = FluidFakeMediaSource(
    id = "mycloud-gallery",
    label = "MyCloud Gallery",
    entries = listOf(
      FluidFakeMediaSource.Entry(
        item = FluidMediaItem(
          id = "photo-cane-mare",
          source = "mycloud-gallery",
          kind = FluidMediaKind.Photo,
          width = 4000,
          height = 3000,
          takenAtMillis = 1_752_566_400_000L, // 2025-07-15 UTC (estate)
          mimeType = AiAssistFileTypes.Jpeg,
          name = "IMG_20250715_Marco_Anna_SpiaggiaSegreta.jpg",
          sizeBytes = 2_400_000L,
        ),
        tags = setOf("cane", "mare", "marco", "anna"),
        albums = setOf("vacanze-segrete"),
      ),
      FluidFakeMediaSource.Entry(
        item = FluidMediaItem(
          id = "photo-nas",
          source = "mycloud-gallery",
          kind = FluidMediaKind.Photo,
          width = 3000,
          height = 2000,
          takenAtMillis = 1_736_899_200_000L, // 2025-01-15 UTC (inverno)
          mimeType = AiAssistFileTypes.Jpeg,
          backupOnly = true,
          name = "IMG_20250115_Montagna.jpg",
          sizeBytes = 1_800_000L,
        ),
        tags = setOf("montagna", "neve"),
        albums = setOf("inverno"),
      ),
    ),
    albumList = listOf(
      FluidFakeMediaSource.Album("vacanze-segrete", "Vacanze Segrete con Marco"),
      FluidFakeMediaSource.Album("inverno", "Inverno"),
    ),
  )

  private fun galleryStatusOf(source: FluidFakeMediaSource): Pair<Boolean, String?> = when (source.access) {
    FluidMediaAccess.Full, FluidMediaAccess.Limited -> true to null
    is FluidMediaAccess.Locked -> false to AiAssistImages.ReasonLocked
    else -> false to AiAssistImages.ReasonUnavailable
  }

  @Test fun `prova04_07_20_21_FluidFakeMediaSource riceve withoutLocation, EXIF tolto e modello vede solo date e id`() = runTest {
    val gallery = fakeGallery()
    // Foto finta che la galleria consegna "per sbaglio" ancora con EXIF/orientamento (seconda cintura G6!)
    val leakedExifPhoto = P32.withOrientation(P32.jpeg(240, 180), 6)

    val uids = mapOf(P32.Keyboard to 10_200)
    val now: () -> Long = { 1_765_000_000_000L + testScheduler.currentTime }
    val registry = AiAssistResultRegistry(
      "${P32.PampAI}.ai.result", File(dir, "res"), uidOf = { uids[it] },
      clock = now, monotonic = { testScheduler.currentTime },
    )
    val consents = InMemoryAiAssistConsentStore().apply {
      setAppConsent(P32.Keyboard, AiAssistConsentState.Allowed)
      setNeedConsent(P32.Keyboard, AiAssistError.NeedsImages, AiAssistConsentState.Allowed)
      setNeedConsent(P32.Keyboard, AiAssistError.NeedsGallery, AiAssistConsentState.Allowed)
    }
    val imagesHost = AiAssistImagesHost(
      provider = {
        val (gReady, gReason) = galleryStatusOf(gallery)
        AiAssistImagesCapabilities(webReady = true, webService = "Openverse", galleryReady = gReady, galleryReason = gReason)
      },
      fetcher = { _, ref ->
        val galRef = ref as AiAssistImageSourceRef.Gallery
        val item = gallery.entries.first { it.item.id == galRef.photoId }.item
        // Prova 20: PampAI chiede sempre `withoutLocation = true`!
        val delivery = gallery.deliver(
          items = listOf(item),
          request = FluidMediaRequest(kinds = setOf(FluidMediaKind.Photo), limit = 1, withoutLocation = true),
        )
        when (delivery) {
          is FluidMediaDelivery.Ready -> AiAssistImageFetchData(leakedExifPhoto, AiAssistFileTypes.Jpeg)
          is FluidMediaDelivery.NeedsUnlock -> throw AiAssistImageFetchException(AiAssistImages.FetchLocked)
          is FluidMediaDelivery.Refused -> throw AiAssistImageFetchException(AiAssistImages.FetchUnreachable)
        }
      },
      codec = TestImageCodec,
      scope = this,
      clock = { testScheduler.currentTime },
      wallClock = { 1_765_000_000_000L + testScheduler.currentTime },
      io = StandardTestDispatcher(testScheduler),
    )

    var modelOutput = ""
    val host = AiAssistHost(
      executor = ScriptedExecutor { call, sink ->
        // Ricerca per testo e persona/stagione nella galleria finta (P-35 § 4: date e persone nel testo query.text!)
        val page = gallery.page(FluidMediaQuery(text = "cane al mare estate marco"), cursor = null, limit = 12)
        val candidates = page.items.mapIndexed { idx, item ->
          AiAssistImageCandidate(
            source = AiAssistImages.SourceGallery,
            thumbBytes = P32.jpeg(320, 240),
            fullMime = item.mimeType ?: AiAssistFileTypes.Jpeg,
            fullWidth = item.width ?: 0,
            fullHeight = item.height ?: 0,
            site = AiAssistImageSite("MyCloud Gallery", null),
            sourceRef = AiAssistImageSourceRef.Gallery(item.id, item.mimeType ?: AiAssistFileTypes.Jpeg),
            takenAtMillis = item.takenAtMillis,
            id = "g${idx + 1}",
          )
        }
        val published = imagesHost.publishBatch(call.caller, candidates)
        modelOutput = published.modelView
        sink.images(published.batch)
        sink.text("Ho trovato una foto nella tua galleria.")
      }.contracted(),
      consents = consents,
      policy = AiAssistPolicy(),
      scope = this,
      io = StandardTestDispatcher(testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      results = registry,
      parts = listOf(imagesHost),
    )

    val connector = AiAssistConnector {
      object : AiAssistConnection {
        override fun call(method: String, json: kotlinx.serialization.json.JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
          val caller = P32.caller(P32.Keyboard)
          val listener = onBatch?.let { cb -> AiAssistListener { b -> cb(b); true } }
          val resp = when (method) {
            AiAssistProtocol.METHOD_NEGOTIATE -> host.negotiate(json, false, P32.Keyboard)
            AiAssistProtocol.METHOD_SCOPE -> host.scope(caller, json)
            AiAssistProtocol.METHOD_ASK -> host.ask(caller, json, listener).response
            AiAssistProtocol.METHOD_POLL -> host.poll(caller, json)
            else -> AiAssistHostProvider.dispatchExtension(method, host, caller, json, listener).response
          }
          return AiAssistReply.Ok(resp)
        }
        override fun close() {}
      }
    }
    val client = AiAssistClient(
      AiAssistClientConfig(requireHistory = true),
      { AiAssistClient.Located.Found(P32.pampai) },
      connector,
      StandardTestDispatcher(testScheduler),
    )

    val progress = client.run(
      AiAssistRequest(
        AiAssistTask.answer("la foto del cane al mare dell'estate scorsa con Marco"),
        history = AiAssistRequest.HistoryNone,
        images = AiAssistImageOptions(accept = true),
      ),
    )
    assertTrue(progress.done)
    assertEquals(1, progress.images.size)
    val item = progress.images.single().items.single()
    assertEquals(AiAssistImages.SourceGallery, item.source)
    assertEquals("MyCloud Gallery", item.site.name)

    // Prove 7 & 21: modelView ha SOLO id, source=gallery e data; mai album, nome file, persone o descrizioni!
    assertTrue(modelOutput.contains("id=g1"))
    assertTrue(modelOutput.contains("source=gallery"))
    assertTrue(modelOutput.contains("date=2025-07-15"))
    for (forbidden in listOf("Marco", "Anna", "SpiaggiaSegreta", "Vacanze", "IMG_20250715", "photo-cane-mare")) {
      assertFalse("«$forbidden» non deve mai arrivare al modello: $modelOutput", modelOutput.contains(forbidden, ignoreCase = true))
    }

    // Prove 4 & 20: images_fetch consegna con `withoutLocation = true` sulla galleria finta E toglie comunque EXIF!
    val fetched = client.fetchImage(progress.images.single().resultId, item.id) as AiAssistImageFetchResult.Ready
    assertTrue("FluidFakeMediaSource ha ricevuto withoutLocation = true", gallery.requests.single().withoutLocation)
    val bytes = registry.open(fetched.full.ref.id, uids.getValue(P32.Keyboard)).readBytes()
    assertFalse("EXIF/posizione tolta anche se consegnata per sbaglio", bytes.toString(Charsets.ISO_8859_1).contains("Exif"))
    assertEquals(1, AiAssistImageHeader.read(bytes)!!.orientation)
  }

  @Test fun `prova08_22_galleria Locked - assist_scope dice locked senza aprirla e la domanda finisce bene`() = runTest {
    val gallery = fakeGallery()
    gallery.lock()

    val registry = AiAssistResultRegistry("${P32.PampAI}.ai.result", File(dir, "locked"), uidOf = { 10_200 })
    val consents = InMemoryAiAssistConsentStore().apply {
      setAppConsent(P32.Keyboard, AiAssistConsentState.Allowed)
      setNeedConsent(P32.Keyboard, AiAssistError.NeedsImages, AiAssistConsentState.Allowed)
      setNeedConsent(P32.Keyboard, AiAssistError.NeedsGallery, AiAssistConsentState.Allowed)
    }
    val imagesHost = AiAssistImagesHost(
      provider = {
        val (gReady, gReason) = galleryStatusOf(gallery)
        AiAssistImagesCapabilities(webReady = true, webService = "Brave Search", galleryReady = gReady, galleryReason = gReason)
      },
      codec = TestImageCodec,
      scope = this,
      io = StandardTestDispatcher(testScheduler),
    )
    val host = AiAssistHost(
      executor = ScriptedExecutor { call, sink ->
        if (gallery.access is FluidMediaAccess.Locked) {
          sink.text(AiAssistKeyboardModelView.galleryLockedMessage(call.language))
        }
      }.contracted(),
      consents = consents,
      policy = AiAssistPolicy(),
      scope = this,
      io = StandardTestDispatcher(testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      results = registry,
      parts = listOf(imagesHost),
    )

    // Prova 22: assist_scope.images dice `gallery.reason = locked` SENZA aprire ne' interrogare la galleria!
    val agreement = AiAssistProtocol.agreement(host.negotiate(AiAssistProtocol.negotiationRequest(), false, P32.Keyboard))!!
    val scope = AiAssistProtocol.statusOf(host.scope(P32.caller(P32.Keyboard), AiAssistProtocol.scopeRequest(5)), P32.PampAI, agreement)
    assertFalse(scope.images!!.gallery.ready)
    assertEquals(AiAssistImages.ReasonLocked, scope.images!!.gallery.reason)
    assertEquals("galleria mai aperta in assist_scope", 0, gallery.refreshCount)
    assertTrue("nessuna query alla galleria in assist_scope", gallery.queries.isEmpty())
    assertTrue("nessuna consegna dalla galleria in assist_scope", gallery.deliveries.isEmpty())

    // Prova 8: la domanda con galleria bloccata finisce bene dicendo all'utente di sbloccarla
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(
      P32.caller(P32.Keyboard),
      v5Json(
        AiAssistRequest(
          AiAssistTask.answer("le mie foto"),
          language = "it",
          history = AiAssistRequest.HistoryNone,
          images = AiAssistImageOptions(accept = true),
        ),
      ),
      listener,
    )
    testScheduler.advanceUntilIdle()
    val p = listener.progress()
    assertTrue("domanda finita bene", p.done)
    assertTrue("testo dice bloccata: ${p.text}", p.text.contains("bloccata"))
  }
}
