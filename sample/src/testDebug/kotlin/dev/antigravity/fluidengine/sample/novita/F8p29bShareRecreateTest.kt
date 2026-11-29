package dev.antigravity.fluidengine.sample.novita

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidFirstUseMemory
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidFirstUseMemory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidPrepareCopyTags
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * F8.29b · Il foglio di condivisione resta aperto dopo la ricreazione vera dell'attività.
 *
 * Sul tablet (28/11, «Non conservare attività»): foglio di condivisione della scena «Una foto senza posizione» aperto su
 * «Opzioni», Home, ritorno all'app. Niente crash, ma il foglio non c'era più: la scena teneva l'oggetto da condividere
 * in un `remember`, che alla ricreazione torna `null`, e `null` chiude il foglio. F8.29 tiene lo stato *dentro* il
 * foglio; qui spariva il foglio stesso.
 *
 * Le ricreazioni sono quelle vere (`ActivityScenario.recreate()`): l'attività si rifà da capo col suo stato salvato, come
 * col tasto Home e «Non conservare attività». Le ultime tre prove guardano il caso del file sparito nel frattempo: il
 * foglio torna solo intero, o non torna.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class F8p29bShareRecreateTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = compose.activity.applicationContext

  /** La memoria del benvenuto, fuori dalla composizione: come il DataStore vero, resta dopo la ricreazione. */
  private val firstUse = FluidFirstUseMemory.inMemory()

  @Before fun start() {
    Robolectric.setupContentProvider(F8p10OtherApp::class.java, F8p10OtherApp.Authority)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    // Sul JVM di Windows il FileProvider vero non trova le sue radici: un Uri finto per ogni copia del foglio.
    FluidShareFiles.overrideUrisForTesting { file ->
      Uri.parse("content://${F8p10OtherApp.Authority}/copia/${file.parentFile!!.name}/${Uri.encode(file.name)}")
    }
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidShareFiles.overrideUrisForTesting(null)
    File(context.filesDir, "f8-29b").deleteRecursively()
    File(FluidShareFiles.root(context), "f8-29b").deleteRecursively()
  }

  @Composable
  private fun Hosted(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalFluidMotionPolicy provides FluidMotionPolicy.Default,
        LocalFluidFirstUseMemory provides firstUse,
      ) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  /** La scena della galleria, come la apre la pagina «Elementi nuovi». */
  private fun scene(id: String): @Composable () -> Unit = { Hosted { NewElementsPageAt(onBack = {}, initial = id) } }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

  private fun shows(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

  private fun waitFor(what: String, millis: Long = 8_000, condition: () -> Boolean) {
    val ok = runCatching { compose.waitUntil(millis) { condition() } }.isSuccess
    assertTrue(what, ok)
  }

  private fun tap(tag: String) {
    waitFor("manca $tag") { exists(tag) }
    compose.onNodeWithTag(tag).performTouchInput { click() }
    settle()
  }

  /** «Condividi» nella barra della scena. */
  private fun tapShare() {
    val share = hasContentDescription("Condividi") and hasClickAction()
    waitFor("manca «Condividi» nella barra") { compose.onAllNodes(share).fetchSemanticsNodes().isNotEmpty() }
    compose.onAllNodes(share)[0].performSemanticsAction(SemanticsActions.OnClick)
    settle()
  }

  private fun toggle(tag: String): ToggleableState? =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrElseNullable(SemanticsProperties.ToggleableState) { null }

  /** Il segmento di [label] scelto, nel segmentato del formato. */
  private fun segmentSelected(label: String): Boolean = compose.onAllNodes(
    SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
      SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and
      (hasText(label) or hasAnyDescendant(hasText(label))),
    useUnmergedTree = true,
  ).fetchSemanticsNodes().isNotEmpty()

  /** Il telefono gira in un'app senza `configChanges`, o la persona torna dopo Home con «Non conservare attività». */
  private fun recreate(content: @Composable () -> Unit) {
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    settle()
  }

  /** Una cattura della finestra (PixelCopy) in `build/reports/r5-c1`: «prima» dalla prova rossa, «dopo» dalla verde. */
  private fun capture(name: String) {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
    try {
      var status = android.view.PixelCopy.ERROR_UNKNOWN
      compose.runOnIdle {
        android.view.PixelCopy.request(window, android.graphics.Rect(0, 0, view.width, view.height), bitmap, { status = it },
          android.os.Handler(android.os.Looper.getMainLooper()))
      }
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      if (status == android.view.PixelCopy.SUCCESS) {
        val file = File("build/reports/r5-c1", "$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
      }
    } finally {
      bitmap.recycle()
    }
  }

  // --- Le scene della galleria -----------------------------------------------------------------------------------

  @Test fun `una foto senza posizione - il foglio resta aperto su Opzioni con la scelta non confermata`() {
    val content = scene("prepara-foto")
    compose.setContent(content)
    settle()
    // La scena prepara la foto in sottofondo: prima, «Condividi» non apre niente.
    waitFor("la foto di prova non è pronta") { shows("Fiori con posizione.jpg") }
    tapShare()
    waitFor("il foglio di condivisione non si apre") { exists(FluidShareSheetTags.Options) }
    tap(FluidShareSheetTags.Options)
    waitFor("la pagina «Opzioni» non si apre") { exists(FluidPrepareCopyTags.Page) }
    // Come sul tablet: «Più leggera», e in più «Posizione» spenta. Né l'una né l'altra confermata.
    compose.onAllNodes(hasText("Più leggera"), useUnmergedTree = true)[0].performTouchInput { click() }
    settle()
    tap(FluidPrepareCopyTags.option("posizione"))
    waitFor("«Più leggera» non è scelta") { segmentSelected("Più leggera") }
    assertEquals(ToggleableState.Off, toggle(FluidPrepareCopyTags.option("posizione")))

    recreate(content)

    waitFor("dopo la ricreazione il foglio di condivisione non c'è più") { exists(FluidPrepareCopyTags.Page) }
    assertEquals("«Posizione» resta spenta", ToggleableState.Off, toggle(FluidPrepareCopyTags.option("posizione")))
    waitFor("«Più leggera» resta scelta") { segmentSelected("Più leggera") }
    // Indietro dalla pagina: sotto c'è il foglio, con la foto di prima.
    assertTrue("la scena è ancora quella", shows("Una foto senza posizione"))
  }

  @Test fun `un link anche come QR - il foglio resta aperto`() {
    val content = scene("condividi-link")
    compose.setContent(content)
    settle()
    tapShare()
    waitFor("il foglio di condivisione non si apre") { exists(FluidShareSheetTags.MoreApps) }
    assertTrue(shows("Fluid Glass su Pampa Store"))

    recreate(content)

    waitFor("dopo la ricreazione il foglio di condivisione non c'è più") { exists(FluidShareSheetTags.MoreApps) }
    assertTrue("è lo stesso oggetto", shows("Fluid Glass su Pampa Store"))
  }

  @Test fun `un link anche come QR - il QR mostrato resta dopo la ricreazione`() {
    // R5 · C1 (`review/R5/w2/sol.md` W2-S4): la pagina del QR e la sua matrice vivevano in un `remember`; dopo la
    // ricreazione il foglio tornava alle azioni e bisognava toccare di nuovo «Mostra come QR».
    val content = scene("condividi-link")
    compose.setContent(content)
    settle()
    tapShare()
    tap(FluidShareSheetTags.Qr)
    waitFor("il QR non compare") { exists(FluidShareSheetTags.QrCode) }

    recreate(content)

    runCatching { compose.waitUntil(4_000) { exists(FluidShareSheetTags.QrCode) } }
    capture("qr-dopo-la-ricreazione")
    waitFor("dopo la ricreazione il QR non c'è più") { exists(FluidShareSheetTags.QrCode) }
    assertFalse("non le azioni", exists(FluidShareSheetTags.MoreApps))
    assertTrue("è lo stesso oggetto", shows("Fluid Glass su Pampa Store"))
  }

  @Test fun `benvenuto in Note - il foglio resta aperto`() {
    // F8.29 e Muse C: il benvenuto si ricorda di essere in scena (`rememberFluidWelcomeState`). Qui con la scena vera.
    val content = scene("benvenuto")
    compose.setContent(content)
    settle()
    waitFor("il benvenuto non compare") { shows("Il benvenuto è aperto") && shows("Continua") }

    recreate(content)

    waitFor("dopo la ricreazione il benvenuto non c'è più") { shows("Il benvenuto è aperto") && shows("Continua") }
  }

  // --- Il file sparito durante la ricreazione ----------------------------------------------------------------------

  /** L'app che tiene l'oggetto fuori dalla composizione (un ViewModel, i dati dell'app): torna uguale dopo la ricreazione. */
  private class App {
    val item = mutableStateOf<FluidShareItem?>(null)
    val dismissed = AtomicInteger()
  }

  private fun sheetOf(app: App): @Composable () -> Unit = {
    Hosted { FluidShareSheet(app.item.value, onDismissRequest = { app.dismissed.incrementAndGet(); app.item.value = null }) }
  }

  /** Un file nella cartella delle uscite dell'engine, con l'Uri del suo FileProvider (scritto a mano: vedi `start`). */
  private fun engineOutput(name: String): Pair<File, Uri> {
    val dir = File(FluidShareFiles.root(context), "f8-29b").apply { mkdirs() }
    val file = File(dir, name).apply { writeBytes(ByteArray(40_000) { (it % 251).toByte() }) }
    return file to Uri.parse("content://${FluidShareFiles.authority(context)}/fluid_share/f8-29b/${Uri.encode(name)}")
  }

  @Test fun `un uscita dell engine sparita - il foglio non si riapre a meta`() {
    val (file, uri) = engineOutput("Voto.png")
    val app = App().apply { item.value = FluidShareItem.file(uri, "Voto.png", "image/png", file.length(), title = "Voto di matematica") }
    val content = sheetOf(app)
    compose.setContent(content)
    settle()
    waitFor("il foglio non si apre") { exists(FluidShareSheetTags.MoreApps) }
    // Android svuota la cache mentre l'app è dietro: l'immagine da mandare non c'è più.
    assertTrue(file.delete())

    recreate(content)

    assertFalse("il foglio torna con un file che non c'è", exists(FluidShareSheetTags.Sheet))
    assertFalse("il foglio torna a dire che non c'è", exists(FluidShareSheetTags.Problem))
    assertEquals("l'app sa che il foglio è chiuso", 1, app.dismissed.get())
    assertNull(app.item.value)
  }

  @Test fun `un file dell app sparito con la sua copia - il foglio non si riapre a meta`() {
    val photo = File(context.filesDir, "f8-29b/Fiori.jpg").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(60_000) { (it % 241).toByte() }) }
    val app = App().apply { item.value = FluidShareItem.file(context, photo, "image/jpeg", title = "1 foto") }
    val before = FluidShareFiles.root(context).listFiles()?.map { it.name }?.toSet().orEmpty()
    val content = sheetOf(app)
    compose.setContent(content)
    settle()
    waitFor("il foglio non copia la foto") { exists(FluidShareSheetTags.MoreApps) }
    val staged = FluidShareFiles.root(context).listFiles()!!.filter { it.name !in before }
    assertEquals("una copia per il foglio", 1, staged.size)
    // La foto era in una cartella che si svuota, e la cache dell'engine con lei.
    assertTrue(photo.delete())
    staged.forEach { assertTrue(it.deleteRecursively()) }

    recreate(content)

    assertFalse("il foglio torna senza niente da mandare", exists(FluidShareSheetTags.Sheet))
    assertFalse("il foglio torna a dire che non c'è", exists(FluidShareSheetTags.Problem))
    assertEquals(1, app.dismissed.get())
  }

  @Test fun `un uscita dell engine al suo posto - il foglio torna intero`() {
    val (file, uri) = engineOutput("Impegno.png")
    val app = App().apply { item.value = FluidShareItem.file(uri, "Impegno.png", "image/png", file.length(), title = "Impegno") }
    val content = sheetOf(app)
    compose.setContent(content)
    settle()
    waitFor("il foglio non si apre") { exists(FluidShareSheetTags.MoreApps) }

    recreate(content)

    waitFor("il foglio non torna") { exists(FluidShareSheetTags.MoreApps) }
    assertEquals(0, app.dismissed.get())
  }

  @Test fun `un file dell app al suo posto senza la sua copia - il foglio torna e ricopia`() {
    val photo = File(context.filesDir, "f8-29b/Razzo.jpg").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(30_000) { 7 }) }
    val app = App().apply { item.value = FluidShareItem.file(context, photo, "image/jpeg", title = "1 foto") }
    val content = sheetOf(app)
    compose.setContent(content)
    settle()
    waitFor("il foglio non copia la foto") { exists(FluidShareSheetTags.MoreApps) }
    // La cache dell'engine svuotata, la foto dell'app no: il foglio la ricopia, come quando si apre.
    FluidShareFiles.root(context).listFiles()?.filter { it.isDirectory && it.name != "f8-29b" }?.forEach { it.deleteRecursively() }

    recreate(content)

    waitFor("il foglio non torna") { exists(FluidShareSheetTags.MoreApps) }
    assertEquals(0, app.dismissed.get())
  }
}
