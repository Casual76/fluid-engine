package dev.antigravity.fluidengine.feedback

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h1400dp-xhdpi")
class R36FeedbackWipeAndLaunchTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = ApplicationProvider.getApplicationContext()
  private val github = FluidFeedbackGitHub("Casual76", "fluid-engine")
  private val config = FluidFeedbackConfig("Pampa Notes", github)

  @Before
  fun setUp() {
    FluidReportSections.clear()
    FakeDownloadsProvider.reset()
    FluidShareFiles.overrideUrisForTesting { Uri.parse("content://dev.antigravity.fluidengine.test/share/${it.name}") }
  }

  @After
  fun tearDown() {
    FluidShareFiles.overrideUrisForTesting(null)
    FluidReportSections.clear()
    FluidFeedbackFile.workDir(context).deleteRecursively()
    FakeDownloadsProvider.reset()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun awaitReal(timeoutMillis: Long, condition: () -> Boolean) {
    val end = System.nanoTime() + timeoutMillis * 1_000_000
    while (!condition()) {
      assertTrue("non è successo in $timeoutMillis ms veri", System.nanoTime() < end)
      advance(16)
      Thread.sleep(5)
    }
  }

  private fun sampleInfo() = FluidFeedbackInfo(
    appName = "Pampa Notes",
    appId = context.packageName,
    appVersion = "1.0.0",
    versionCode = 1,
    buildType = "debug",
    engineVersion = "4.0.0",
    device = "Pixel",
    android = "15 (API 35)",
    language = "it-IT",
    screen = "1080 × 2340 px · 420 dpi",
    appearance = "chiaro · testo 100%",
    experiments = emptyList(),
    crashes = emptyList(),
    log = emptyList(),
    createdAtMillis = 1_795_702_980_000L,
  )

  private fun shareFolder(context: Context): File =
    FluidShareFiles.newFile(context, "probe.txt").parentFile!!.also {
      File(it, "probe.txt").delete()
    }

  @Test
  fun fw03_resetAndAwaitExportsClearsStateDeletesWorkScreenshotAndAwaitsExportCleanup() = runBlocking {
    val workShot = File(FluidFeedbackFile.workDir(context), "shot-wipe.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
    val state = FluidFeedbackState(config, lab = null, diagnostics = null, cacheDir = context.cacheDir)
    state.open()
    val roundBefore = state.round
    state.update { it.copy(description = "Problema sensibile", screenshot = workShot, credit = "@utente") }
    state.info = sampleInfo()
    state.shareItem = FluidShareItem.text("zip")
    state.message = "errore precedente"
    state.busy = true
    state.opening = true

    val exportStarted = CompletableDeferred<Unit>()
    val cleanupFinished = AtomicBoolean(false)
    val exportScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val exportJob = state.launchExport(exportScope) {
      exportStarted.complete(Unit)
      try {
        delay(30_000)
      } finally {
        cleanupFinished.set(true)
      }
    }
    exportStarted.await()

    state.resetAndAwaitExports()

    assertEquals("FW-03: phase deve essere Closed", FeedbackPhase.Closed, state.phase)
    assertTrue("FW-03: round deve avanzare", state.round > roundBefore)
    assertEquals("FW-03: draft azzerata", FluidFeedbackDraft(), state.draft)
    assertFalse("FW-03: lo screenshot di lavoro deve essere eliminato", workShot.exists())
    assertNull("FW-03: info azzerata", state.info)
    assertNull("FW-03: shareItem azzerato", state.shareItem)
    assertNull("FW-03: message azzerato", state.message)
    assertFalse("FW-03: busy azzerato", state.busy)
    assertFalse("FW-03: opening azzerato", state.opening)
    assertTrue("FW-03: exportJob cancellato", exportJob.isCancelled)
    assertTrue("FW-03: exportJob terminato prima del ritorno", exportJob.isCompleted)
    assertTrue("FW-03: il cleanup dell'export deve essere completato", cleanupFinished.get())
  }

  @Test
  fun fw03_resetOnWipeClearsStateAndCancelsExports() = runBlocking {
    val workShot = File(FluidFeedbackFile.workDir(context), "shot-sync-wipe.png").apply { writeBytes(byteArrayOf(9, 8, 7)) }
    val state = FluidFeedbackState(config, lab = null, diagnostics = null, cacheDir = context.cacheDir)
    state.open()
    val roundBefore = state.round
    state.update { it.copy(description = "Dati riservati", screenshot = workShot) }
    state.info = sampleInfo()
    state.message = "avviso"
    state.busy = true
    state.opening = true

    val exportStarted = CompletableDeferred<Unit>()
    val exportJob = state.launchExport(CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
      exportStarted.complete(Unit)
      delay(30_000)
    }
    exportStarted.await()

    state.resetOnWipe()
    exportJob.join()

    assertEquals(FeedbackPhase.Closed, state.phase)
    assertTrue(state.round > roundBefore)
    assertEquals(FluidFeedbackDraft(), state.draft)
    assertFalse(workShot.exists())
    assertNull(state.info)
    assertNull(state.message)
    assertFalse(state.busy)
    assertFalse(state.opening)
    assertTrue(exportJob.isCancelled)
  }

  @Test
  fun fw03_writeToFileCancellationDeletesPartialZipAndRethrowsCancellationException() = runBlocking {
    val shareDir = shareFolder(context)
    shareDir.listFiles()?.forEach { it.delete() }

    val sectionEntered = CompletableDeferred<Unit>()
    lateinit var writerJob: Job
    FluidDiagnostics.addSection("lenta", title = "Lenta") {
      sectionEntered.complete(Unit)
      writerJob.cancel()
      "contenuto sensibile"
    }
    val info = FluidFeedbackInfo.collect(context, config, diagnostics = null, locale = Locale.ITALY)
    val draft = FluidFeedbackDraft(description = "Segnalazione da cancellare")

    var caught: Throwable? = null
    writerJob = launch {
      try {
        FluidFeedbackFile.writeToFile(context, draft, info, locale = Locale.ITALY)
      } catch (e: Throwable) {
        caught = e
        throw e
      }
    }
    sectionEntered.await()
    writerJob.join()

    assertTrue("FW-03: writeToFile deve rilanciare CancellationException (ricevuto: $caught)", caught is CancellationException)
    val leftoverZips = shareDir.listFiles()?.filter { it.name.endsWith(".zip") }.orEmpty()
    assertTrue("FW-03: nessuno ZIP residuo dopo cancellazione: $leftoverZips", leftoverZips.isEmpty())

    // Anche con info già pronta (nessuna sezione pendente), un contesto già cancellato non scrive nessuno ZIP.
    val cancelledJob = launch {
      cancelSelfAndRun { FluidFeedbackFile.writeToFile(context, draft, sampleInfo(), locale = Locale.ITALY) }
    }
    cancelledJob.join()
    val leftoverAfterImmediateCancel = shareDir.listFiles()?.filter { it.name.endsWith(".zip") }.orEmpty()
    assertTrue("FW-03: nessuno ZIP residuo su contesto già cancellato", leftoverAfterImmediateCancel.isEmpty())

    // Verifica che writeZip controlli checkActive fra le voci e propaghi CancellationException.
    var checks = 0
    var zipCaught: Throwable? = null
    try {
      FluidFeedbackFile.writeZip(
        ByteArrayOutputStream(),
        listOf("a.txt" to byteArrayOf(1), "b.txt" to byteArrayOf(2)),
        0L,
      ) {
        checks++
        if (checks == 2) throw CancellationException("annullato a metà ZIP")
      }
    } catch (e: Throwable) {
      zipCaught = e
    }
    assertTrue("FW-03: writeZip deve interrompersi su CancellationException (caught=$zipCaught)", zipCaught is CancellationException)
  }

  @Test
  fun fw03_saveToDownloadsCancellationDeletesPendingUriAndRethrowsCancellationException() = runBlocking {
    FakeDownloadsProvider.reset()
    FakeDownloadsProvider.backingDir = File(context.cacheDir, "fake-downloads").apply {
      deleteRecursively()
      mkdirs()
    }
    Robolectric.setupContentProvider(FakeDownloadsProvider::class.java, MediaStore.AUTHORITY)

    val shot = File(FluidFeedbackFile.workDir(context), "big-shot.png").apply {
      writeBytes(ByteArray(32 * 1024) { (it % 251).toByte() })
    }

    lateinit var saveJob: Job
    FakeDownloadsProvider.onOpenFile = { saveJob.cancel() }

    var caught: Throwable? = null
    saveJob = launch {
      try {
        FluidFeedbackFile.saveToDownloads(context, shot, "Segnalazione-test.png")
      } catch (e: Throwable) {
        caught = e
        throw e
      }
    }
    saveJob.join()

    assertTrue(
      "FW-03: saveToDownloads deve rilanciare CancellationException invece di inghiottirla (caught=$caught)",
      caught is CancellationException,
    )
    assertEquals("FW-03: la voce IS_PENDING va eliminata su cancellazione", 1, FakeDownloadsProvider.deletedUris.size)
    assertEquals("FW-03: IS_PENDING = 0 non deve mai essere pubblicato su cancellazione", 0, FakeDownloadsProvider.updateCount.get())
  }

  @Test
  fun fw03_saveToDownloadsCancelledBeforeInsertDoesNotInsertAndRethrows() = runBlocking {
    FakeDownloadsProvider.reset()
    FakeDownloadsProvider.backingDir = File(context.cacheDir, "fake-downloads-2").apply {
      deleteRecursively()
      mkdirs()
    }
    Robolectric.setupContentProvider(FakeDownloadsProvider::class.java, MediaStore.AUTHORITY)

    val shot = File(FluidFeedbackFile.workDir(context), "shot.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    val cancelledJob = launch {
      cancelSelfAndRun { FluidFeedbackFile.saveToDownloads(context, shot, "never.png") }
    }
    cancelledJob.join()
    assertEquals("FW-03: nessuna insert se già cancellato", 0, FakeDownloadsProvider.insertCount.get())
  }

  private suspend fun cancelSelfAndRun(block: suspend () -> Unit) {
    val job = kotlin.coroutines.coroutineContext[Job]!!
    job.cancel()
    var caught: Throwable? = null
    try {
      block()
    } catch (e: Throwable) {
      caught = e
      throw e
    } finally {
      assertTrue("FW-03: deve rilanciare CancellationException (caught=$caught)", caught is CancellationException)
    }
  }

  @Test
  fun fw03_sendFileCancellationViaWipeDoesNotSetFailedMessage() {
    compose.mainClock.autoAdvance = false
    val sectionEntered = CompletableDeferred<Unit>()
    val releaseSection = CompletableDeferred<Unit>()
    FluidDiagnostics.addSection("lenta", title = "Lenta") {
      sectionEntered.complete(Unit)
      releaseSection.await()
      "ok"
    }

    val state = FluidFeedbackState(config, lab = null, diagnostics = null, cacheDir = context.cacheDir)
    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
          LocalFluidGlassModalHostState provides host,
        ) {
          Box(Modifier.fillMaxSize()) {
            FluidFeedbackHost(state) { Text("Pagina") }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(200)

    state.open()
    state.update { it.copy(description = "Bug durante invio") }
    awaitReal(8_000) { state.info != null }
    advance(400)

    compose.onNodeWithTag(FluidFeedbackTags.SendFile).performSemanticsAction(SemanticsActions.OnClick)
    awaitReal(5_000) { sectionEntered.isCompleted }

    // Esegue resetAndAwaitExports() su background dispatcher mentre il main thread pompa i frame/looper.
    val wipeJob = CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
      state.resetAndAwaitExports()
    }
    awaitReal(5_000) { wipeJob.isCompleted }
    advance(200)

    assertNull("FW-03: la cancellazione da wipe non deve impostare state.message = failed", state.message)
    assertNull("FW-03: shareItem deve restare null", state.shareItem)
    assertFalse("FW-03: busy deve essere false", state.busy)
    assertEquals(FeedbackPhase.Closed, state.phase)
  }

  @Test
  fun cv03a_onBeforeExternalLaunchInvokedOnlyBeforeRealExternalLaunches() {
    compose.mainClock.autoAdvance = false
    // Registra WhatsApp per verificare anche il lancio esterno del foglio condividi.
    val wa = PackageInfo().apply {
      packageName = "com.whatsapp"
      applicationInfo = ApplicationInfo().apply { packageName = "com.whatsapp" }
    }
    shadowOf(context.packageManager).installPackage(wa)
    assertEquals("com.whatsapp", compose.activity.packageManager.getPackageInfo("com.whatsapp", 0).packageName)

    val launches = CopyOnWriteArrayList<String>()
    val state = FluidFeedbackState(config, lab = null, diagnostics = null, cacheDir = context.cacheDir)
    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
          LocalFluidGlassModalHostState provides host,
        ) {
          Box(Modifier.fillMaxSize()) {
            FluidFeedbackHost(
              state = state,
              onBeforeExternalLaunch = { launches += "before" },
            ) {
              Text("Pagina")
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(200)

    // 1. Aprire il foglio NON è un lancio esterno.
    state.open()
    state.update { it.copy(description = "Problema di prova") }
    awaitReal(8_000) { state.info != null }
    advance(400)
    assertEquals("aprire il foglio non deve invocare onBeforeExternalLaunch", 0, launches.size)

    // 2. Toccare "Dalle foto" (picker esterno) invoca onBeforeExternalLaunch.
    compose.onNodeWithTag(FluidFeedbackTags.Pick).performSemanticsAction(SemanticsActions.OnClick)
    advance(200)
    assertEquals("CV-03a: il picker foto deve invocare onBeforeExternalLaunch", 1, launches.size)
    shadowOf(compose.activity).nextStartedActivityForResult
    shadowOf(compose.activity).nextStartedActivity

    // 3. Toccare "Apri su GitHub" (browser esterno) invoca onBeforeExternalLaunch prima di startActivity.
    compose.onNodeWithTag(FluidFeedbackTags.OpenIssue).performSemanticsAction(SemanticsActions.OnClick)
    awaitReal(5_000) { shadowOf(compose.activity).peekNextStartedActivity() != null }
    advance(200)
    assertEquals("CV-03a: openIssue deve invocare onBeforeExternalLaunch", 2, launches.size)
    val browserIntent = shadowOf(compose.activity).nextStartedActivity
    assertEquals(Intent.ACTION_VIEW, browserIntent?.action)

    // 4. Azione WhatsApp dal foglio Condividi invoca onBeforeExternalLaunch prima di startActivity.
    advance(400)
    val zipFile = FluidShareFiles.newFile(context, "test-wa.zip").apply { writeBytes(byteArrayOf(1, 2)) }
    state.shareItem = FluidShareItem.file(context, zipFile, FluidFeedbackFile.MimeType)
    awaitReal(5_000) {
      compose.onAllNodesWithTag(FluidShareSheetTags.action("whatsapp")).fetchSemanticsNodes().isNotEmpty()
    }
    advance(200)
    compose.onNodeWithTag(FluidShareSheetTags.action("whatsapp")).performSemanticsAction(SemanticsActions.OnClick)
    advance(200)
    assertEquals("CV-03a: WhatsApp deve invocare onBeforeExternalLaunch", 3, launches.size)
    val waIntent = shadowOf(compose.activity).nextStartedActivity
    assertEquals("com.whatsapp", waIntent?.`package`)

    // 5. Compatibilità binaria JVM: esiste ancora l'overload a 5 parametri di FluidFeedbackHost.
    val methods = Class.forName("dev.antigravity.fluidengine.feedback.FluidFeedbackUiKt").declaredMethods
      .filter { it.name == "FluidFeedbackHost" }
    assertTrue(
      "CV-03a: devono esistere sia il vecchio overload binario sia il nuovo con onBeforeExternalLaunch (trovati ${methods.size})",
      methods.size >= 2,
    )
  }

  /** L'ospite di «Segnala un problema» sopra una pagina, con l'host dei modali, come nelle prove qui sopra. */
  private fun setHost(state: FluidFeedbackState, onBeforeExternalLaunch: () -> Unit = {}) {
    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
          LocalFluidGlassModalHostState provides host,
        ) {
          Box(Modifier.fillMaxSize()) {
            FluidFeedbackHost(state = state, onBeforeExternalLaunch = onBeforeExternalLaunch) { Text("Pagina") }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
  }

  /** L'ultima attività avviata, dall'attività o dall'applicazione (il foglio la avvia dal `Context` che ha). */
  private fun peekStarted(): Intent? =
    shadowOf(compose.activity).peekNextStartedActivity()
      ?: shadowOf(ApplicationProvider.getApplicationContext<Application>()).peekNextStartedActivity()

  @Test
  fun cv03b_hostForwardsOnBeforeExternalLaunchToShareSheet() {
    compose.mainClock.autoAdvance = false
    // Senza WhatsApp: nel foglio Condividi restano solo le azioni del foglio dell'engine, che l'hook lo ricevono dall'ospite.
    val launches = CopyOnWriteArrayList<String>()
    val state = FluidFeedbackState(config, lab = null, diagnostics = null, cacheDir = context.cacheDir)
    setHost(state) { launches += if (peekStarted() == null) "prima" else "dopo" }
    advance(200)

    val zipFile = FluidShareFiles.newFile(context, "test-cv03b.zip").apply { writeBytes(byteArrayOf(1, 2)) }
    state.shareItem = FluidShareItem.file(context, zipFile, FluidFeedbackFile.MimeType)
    awaitReal(5_000) {
      compose.onAllNodesWithTag(FluidShareSheetTags.MoreApps).fetchSemanticsNodes().isNotEmpty()
    }
    advance(200)
    assertEquals("aprire il foglio Condividi non è un lancio esterno", emptyList<String>(), launches.toList())

    // «Altre app…»: il selettore di Android, un lancio esterno del foglio stesso (non un'azione dell'app).
    compose.onNodeWithTag(FluidShareSheetTags.MoreApps).performSemanticsAction(SemanticsActions.OnClick)
    advance(200)
    assertEquals(
      "CV-03b: l'onBeforeExternalLaunch di FluidFeedbackHost deve arrivare al FluidShareSheet, prima di startActivity",
      listOf("prima"),
      launches.toList(),
    )
    assertEquals(Intent.ACTION_CHOOSER, peekStarted()?.action)
  }

  @Test
  fun fw03_resetAndAwaitExportsFromBackgroundResetsAndCancelsOnMainThread() {
    val state = FluidFeedbackState(config, lab = null, diagnostics = null, cacheDir = context.cacheDir)
    state.open()
    state.update { it.copy(description = "Problema da cancellare") }
    val exportStarted = CompletableDeferred<Unit>()
    val exportJob = state.launchExport(CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
      exportStarted.complete(Unit)
      delay(30_000)
    }
    runBlocking { exportStarted.await() }

    val wipe = CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { state.resetAndAwaitExports() }
    // Il thread principale è fermo (il looper di Robolectric gira solo quando la prova lo fa girare): lo stato di Compose
    // e la cancellazione degli export aspettano lui, non si toccano dal thread del chiamante.
    Thread.sleep(300)
    assertEquals("FW-03: lo stato si azzera sul thread principale", FeedbackPhase.Composing, state.phase)
    assertEquals("Problema da cancellare", state.draft.description)
    assertFalse("FW-03: gli export si annullano sul thread principale, insieme al reset", exportJob.isCancelled)
    assertFalse(wipe.isCompleted)

    val end = System.nanoTime() + 5_000_000_000L
    while (!wipe.isCompleted) {
      assertTrue("il wipe non è finito in 5 s veri", System.nanoTime() < end)
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    assertEquals(FeedbackPhase.Closed, state.phase)
    assertEquals(FluidFeedbackDraft(), state.draft)
    assertTrue("FW-03: exportJob cancellato", exportJob.isCancelled)
    assertTrue("FW-03: exportJob terminato prima del ritorno", exportJob.isCompleted)
  }

  /** Un'immagine che il PNG non comprime: la scrittura dura abbastanza da arrivarci in mezzo. */
  private fun noisyImage(side: Int = 1600): ImageBitmap {
    val random = java.util.Random(36)
    val pixels = IntArray(side * side) { random.nextInt() or (0xFF shl 24) }
    return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
      .apply { setPixels(pixels, 0, side, 0, 0, side, side) }
      .asImageBitmap()
  }

  /** Gli screenshot salvati dalla segnatura nella cartella di lavoro. */
  private fun screenshots(): List<File> =
    FluidFeedbackFile.workDir(context).listFiles { f -> f.name.startsWith("screenshot-") && f.name.endsWith(".png") }
      ?.toList().orEmpty()

  private fun markingWithoutInk(image: ImageBitmap): FluidFeedbackState {
    compose.mainClock.autoAdvance = false
    val state = FluidFeedbackState(config, lab = null, diagnostics = null, cacheDir = context.cacheDir)
    setHost(state)
    advance(200)
    state.open()
    advance(200)
    assertTrue("nessuno screenshot prima della segnatura", screenshots().isEmpty())
    state.mark(image)
    return state
  }

  @Test
  fun fw03_noInkMarkupSavesScreenshotIntoDraftAndReopensSheet() {
    assumeFalse("solo senza engine-ink (-PfluidFeedbackInk=false)", FeedbackHasInk)
    val state = markingWithoutInk(noisyImage(side = 256))
    awaitReal(10_000) { state.phase == FeedbackPhase.Composing && state.draft.screenshot != null }
    val shot = state.draft.screenshot!!
    assertTrue("lo screenshot è un PNG scritto", shot.exists() && shot.length() > 0)
    assertTrue(state.draft.includeScreenshot)
    assertEquals(listOf(shot), screenshots())
  }

  @Test
  fun fw03_noInkMarkupWipedWhileSavingDeletesScreenshotAndStaysClosed() {
    assumeFalse("solo senza engine-ink (-PfluidFeedbackInk=false)", FeedbackHasInk)
    val state = markingWithoutInk(noisyImage())
    // Il PNG compare nella cartella di lavoro appena la scrittura comincia: il wipe arriva a scrittura in corso.
    awaitReal(10_000) { screenshots().isNotEmpty() }
    assertTrue("il salvataggio non deve essere già tornato al foglio", state.phase is FeedbackPhase.Marking)
    state.resetOnWipe()

    // Fine della scrittura: il PNG cancellato (lo schema nuovo) o il foglio riaperto (lo schema vecchio).
    awaitReal(10_000) { screenshots().isEmpty() || state.phase != FeedbackPhase.Closed }
    advance(400)
    assertEquals("FW-03: dopo un wipe la segnatura non riapre il foglio", FeedbackPhase.Closed, state.phase)
    assertNull("FW-03: lo screenshot di un'apertura finita non entra nella bozza", state.draft.screenshot)
    assertEquals("FW-03: il PNG scritto durante il wipe va cancellato", emptyList<File>(), screenshots())
  }

  @Test
  fun fw03_noInkMarkupResetAndAwaitExportsWaitsForScreenshotCleanup() {
    assumeFalse("solo senza engine-ink (-PfluidFeedbackInk=false)", FeedbackHasInk)
    val state = markingWithoutInk(noisyImage())
    awaitReal(10_000) { screenshots().isNotEmpty() }
    assertTrue("il salvataggio non deve essere già tornato al foglio", state.phase is FeedbackPhase.Marking)

    val leftAtReturn = AtomicReference<List<File>?>(null)
    val wipe = CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
      state.resetAndAwaitExports()
      leftAtReturn.set(screenshots())
    }
    awaitReal(10_000) { wipe.isCompleted }
    assertEquals(
      "FW-03: resetAndAwaitExports aspetta il salvataggio della segnatura e la cancellazione del suo PNG",
      emptyList<File>(),
      leftAtReturn.get(),
    )
    advance(400)
    assertEquals(FeedbackPhase.Closed, state.phase)
    assertNull(state.draft.screenshot)
    assertEquals(emptyList<File>(), screenshots())
  }

  class FakeDownloadsProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun insert(uri: Uri, values: ContentValues?): Uri {
      insertCount.incrementAndGet()
      val id = nextId.incrementAndGet()
      return Uri.parse("content://${MediaStore.AUTHORITY}/external/downloads/$id")
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
      onOpenFile?.invoke()
      val file = File(backingDir!!, "dl-${uri.lastPathSegment}.png")
      return ParcelFileDescriptor.open(
        file,
        ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE,
      )
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
      updateCount.incrementAndGet()
      return 1
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
      deletedUris += uri
      return 1
    }

    override fun query(
      uri: Uri,
      projection: Array<out String>?,
      selection: String?,
      selectionArgs: Array<out String>?,
      sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String = "image/png"

    companion object {
      val insertCount = AtomicInteger(0)
      val updateCount = AtomicInteger(0)
      val nextId = AtomicInteger(0)
      val deletedUris = CopyOnWriteArrayList<Uri>()
      @Volatile var onOpenFile: (() -> Unit)? = null
      @Volatile var backingDir: File? = null

      fun reset() {
        insertCount.set(0)
        updateCount.set(0)
        nextId.set(0)
        deletedUris.clear()
        onOpenFile = null
        backingDir = null
      }
    }
  }
}
