package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationFullScreen
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerThumbnail
import dev.antigravity.fluidengine.ui.fluid.viewer.fluidFileViewerRoute
import dev.antigravity.fluidengine.ui.fluid.viewer.fluidViewerThumbnail
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.57, la richiesta E-33 di Pampa Archive: dentro una `FluidAdaptiveNavigation` larga il visore dei file prende tutto lo
 * schermo, come Quick Look su iPad. La barra laterale (o il rail, o la capsula in alto) sfuma mentre il visore cresce dalla
 * miniatura, la colonna si chiude a visore fermo, e tutto torna al primo fotogramma dell'uscita. TalkBack non la trova
 * mentre è nascosta.
 */
// F8.70: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h768dp-mdpi")
class F8p57FullScreenViewerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var width by mutableStateOf(1280.dp)
  private var route by mutableStateOf("recenti")
  private var query by mutableStateOf("")
  /** Il bordo sinistro della miniatura in px, dal layout: la pagina di sotto si legge anche quando TalkBack non la vede. */
  private var thumbX = Float.NaN
  private lateinit var nav: NavHostController
  private val items = listOf(
    FluidTabItem("recenti", "Recenti", FluidIcons.History),
    FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  private fun show(
    start: Dp = 1280.dp,
    options: FluidAdaptiveNavigationOptions = FluidAdaptiveNavigationOptions(),
    sidebar: Boolean = true,
  ) {
    width = start
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          FluidAdaptiveNavigation(
            items, route, { route = it.route }, options = options,
            searchBarContent = { field -> FluidSearchField(query, { query = it }, field, placeholder = "Cerca", autoFocus = false) },
            searchActivation = FluidTabSearchActivation.SearchTabSelection,
          ) {
            nav = rememberFluidNavController()
            val thumb = FluidViewerThumbnail("foto", rememberFluidGlassNamespace())
            FluidNavHost(nav, "file") {
              composable("file") {
                Column(Modifier.fillMaxSize().padding(top = 120.dp, start = 24.dp)) {
                  Text("Archivio")
                  Box(Modifier.size(120.dp, 90.dp).fluidViewerThumbnail(thumb).testTag("miniatura")
                    .onGloballyPositioned { thumbX = it.positionInRoot().x }
                    .background(Color.Magenta).clickable { nav.navigate("visore") })
                }
              }
              fluidFileViewerRoute("visore", thumbnail = { _, _ -> thumb }) {
                FluidFileViewer(1, content = {
                  FluidViewerContent.Custom {
                    Box(Modifier.fillMaxSize().background(Color(0xFF00C000)).testTag("file")) {
                      Text("Relazione", Modifier.align(Alignment.Center))
                    }
                  }
                })
              }
              composable("lettore") {
                FluidAdaptiveNavigationFullScreen {
                  Box(Modifier.fillMaxSize().testTag("lettore")) { Text("Lettore") }
                }
              }
            }
          }
        }
      }
    }
    settle()
    if (sidebar) {
      compose.onNodeWithContentDescription("Pannello laterale").performClick()
      settle()
    }
  }

  private fun settle(ms: Int = 1_200) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun found(text: String) =
    compose.onAllNodesWithText(text).fetchSemanticsNodes().size +
      compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

  private fun open() {
    compose.onNodeWithTag("miniatura").performClick()
    settle()
  }

  private fun back() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
  }

  @Test fun e33LaBarraLateraleLasciaLoSchermoAlVisoreETornaAllaChiusura() {
    show()
    assertTrue("La barra laterale deve esserci prima del visore", found("Sfoglia") > 0)
    val thumb = thumbX
    open()
    val root = compose.onRoot().getBoundsInRoot()
    val file = compose.onNodeWithTag("file").getBoundsInRoot()
    assertEquals("TalkBack trova ancora la barra laterale sopra il visore", 0, found("Sfoglia") + found("Recenti"))
    assertEquals("Il visore deve cominciare dal bordo dello schermo", 0f, file.left.value, .5f)
    assertEquals("Il visore deve essere largo quanto lo schermo", (root.right - root.left).value, (file.right - file.left).value, .5f)
    back()
    assertTrue("Chiuso il visore la barra laterale deve tornare", found("Sfoglia") > 0)
    assertEquals("La miniatura deve tornare al suo posto", thumb, thumbX, .5f)
  }

  @Test fun e33IlRailEIlCampoDellaRicercaLascianoLoSchermo() {
    show(start = 800.dp, sidebar = false)
    route = "cerca"
    settle()
    assertTrue(found("Sfoglia") > 0)
    open()
    assertEquals(0, found("Sfoglia"))
    assertEquals(0f, compose.onNodeWithTag("file").getBoundsInRoot().left.value, .5f)
    // Indietro chiude prima il visore, poi la ricerca.
    back()
    assertEquals("cerca", route)
    assertTrue(found("Sfoglia") > 0)
    assertTrue(compose.onAllNodesWithText("Archivio").fetchSemanticsNodes().isNotEmpty())
    back()
    assertEquals("recenti", route)
  }

  @Test fun e33LaCapsulaInAltoLasciaLoSchermo() {
    show(sidebar = false)
    assertTrue(found("Sfoglia") > 0)
    open()
    assertEquals(0, found("Sfoglia"))
    back()
    assertTrue(found("Sfoglia") > 0)
  }

  @Test fun e33SpentoLaNavigazioneRestaAccantoAlVisore() {
    show(options = FluidAdaptiveNavigationOptions(fullScreenFileViewers = false))
    open()
    assertTrue(found("Sfoglia") > 0)
    assertTrue(compose.onNodeWithTag("file").getBoundsInRoot().left > 100.dp)
  }

  @Test fun e33UnaPaginaDellAppPuoChiederloAncheConIVisoriSpenti() {
    show(options = FluidAdaptiveNavigationOptions(fullScreenFileViewers = false))
    compose.runOnUiThread { nav.navigate("lettore") }
    settle()
    assertEquals(0, found("Sfoglia"))
    assertEquals(0f, compose.onNodeWithTag("lettore").getBoundsInRoot().left.value, .5f)
    back()
    assertTrue(found("Sfoglia") > 0)
  }

  @Test fun e33IlDitoDellIndietroRiportaLaBarraELAnnulloLaToglieDiNuovo() {
    show()
    val thumb = thumbX
    open()
    val dispatcher = compose.activity.onBackPressedDispatcher
    compose.runOnUiThread {
      dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT))
      dispatcher.dispatchOnBackProgressed(BackEventCompat(160f, 300f, .5f, BackEventCompat.EDGE_LEFT))
    }
    settle(200)
    // Col dito giù la barra c'è di nuovo, sotto il visore che si scopre, e la miniatura non si è mai mossa.
    assertTrue("Durante il gesto la barra laterale deve tornare", found("Sfoglia") > 0)
    assertEquals(thumb, thumbX, .5f)
    compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
    settle()
    assertEquals("Annullato il gesto la barra deve andare via di nuovo", 0, found("Sfoglia"))
    assertEquals(0f, compose.onNodeWithTag("file").getBoundsInRoot().left.value, .5f)
  }

  @Test fun e33LaRotazioneTieneIlVisoreATuttoSchermoEIlTelefonoNonCambia() {
    show()
    val thumb = thumbX
    open()
    width = 800.dp
    settle()
    assertEquals(0, found("Sfoglia"))
    assertEquals(0f, compose.onNodeWithTag("file").getBoundsInRoot().left.value, .5f)
    width = 400.dp
    settle()
    // Il telefono: la capsula del visore prende il posto della pillola, come prima.
    assertEquals(0f, compose.onNodeWithTag("file").getBoundsInRoot().left.value, .5f)
    width = 1280.dp
    settle(32)
    assertEquals("Tornando largo il visore copre di nuovo dal bordo dello schermo", 0f,
      compose.onNodeWithTag("file").getBoundsInRoot().left.value, .5f)
    back()
    assertTrue(found("Sfoglia") > 0)
    assertEquals(thumb, thumbX, .5f)
  }

  /**
   * Il visore **copre** la barra laterale, come Quick Look su iPad: fotogramma per fotogramma la miniatura e la barra non si
   * muovono mai, e sopra la colonna c'è il file anche nel fotogramma prima della chiusura e nel primo della chiusura (con la
   * colonna che si riapriva, lì c'era il fondo per un fotogramma).
   */
  @Test fun e33IlVisoreCopreLaBarraSenzaSaltiFotogrammaPerFotogramma() {
    show()
    val thumb = thumbX
    val bar = compose.onAllNodesWithText("Sfoglia").fetchSemanticsNodes().single().boundsInRoot
    compose.mainClock.autoAdvance = false
    fun frame() {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      assertEquals("La miniatura si è mossa", thumb, thumbX, .5f)
      compose.onAllNodesWithText("Sfoglia").fetchSemanticsNodes().singleOrNull()?.let {
        assertEquals("La barra laterale si è mossa o ha cambiato misura", bar, it.boundsInRoot)
      }
    }
    compose.onNodeWithTag("miniatura").performClick()
    repeat(90) { frame() }
    assertEquals(0, found("Sfoglia"))
    val before = window()
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    frame()
    val first = window()
    repeat(90) { frame() }
    assertTrue(found("Sfoglia") > 0)
    // Sopra la colonna (x = 150 dp, la barra laterale va da 12 a 292): il verde del file, non il vetro né il fondo.
    val green = android.graphics.Color.rgb(0, 0xC0, 0)
    for ((name, shot) in listOf("prima della chiusura" to before, "primo fotogramma della chiusura" to first)) {
      val pixel = shot.getPixel(150, shot.height / 2)
      assertTrue("$name: sopra la colonna c'è ${Integer.toHexString(pixel)}, non il file",
        kotlin.math.abs(android.graphics.Color.green(pixel) - android.graphics.Color.green(green)) <= 24 &&
          android.graphics.Color.red(pixel) <= 24 && android.graphics.Color.blue(pixel) <= 24)
    }
  }

  /** Il tasto Indietro del visore sta sopra la colonna: il dito lo trova lì (nessun antenato ritaglia la pagina che copre). */
  @Test fun e33IlTastoDelVisoreSopraLaColonnaRispondeAlDito() {
    show()
    open()
    val button = compose.onNodeWithContentDescription("Indietro")
    assertTrue("Il tasto del visore dovrebbe stare sopra la colonna", button.getBoundsInRoot().right < 292.dp)
    button.performTouchInput { click(center) }
    settle()
    assertTrue("Il dito sul tasto deve chiudere il visore", found("Sfoglia") > 0)
    assertTrue(compose.onAllNodesWithTag("file").fetchSemanticsNodes().isEmpty())
  }

  /** La tavola dell'entrata e dell'uscita, per Alessio (`F8P57_TAVOLE` = cartella). Non gira nel lotto. */
  @Test fun tavolaDellEntrataEDellUscita() {
    val out = System.getenv("F8P57_TAVOLE")
    assumeTrue(out != null)
    show()
    compose.mainClock.autoAdvance = false
    val frames = mutableListOf<Pair<String, Bitmap>>()
    fun step(ms: Int) {
      Snapshot.sendApplyNotifications()
      repeat(ms / 16) {
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      }
    }
    fun shot(label: String) { frames += label to window() }
    shot("riposo")
    compose.onNodeWithTag("miniatura").performClick()
    var t = 0
    for (next in listOf(16, 96, 192, 320, 480, 640, 800, 960, 1120, 1400)) {
      step(next - t); t = next
      shot("entrata ${next} ms")
    }
    step(1600 - t)
    shot("prima della chiusura")
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    t = 0
    for (next in listOf(16, 32, 96, 192, 320, 480, 640, 800, 1000)) {
      step(next - t); t = next
      shot("uscita ${next} ms")
    }
    board(File(out!!), frames)
  }

  private fun window(): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var code = PixelCopy.ERROR_UNKNOWN
    compose.runOnUiThread { PixelCopy.request(window, bitmap, { code = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, code)
    return bitmap
  }

  private fun board(dir: File, frames: List<Pair<String, Bitmap>>) {
    dir.mkdirs()
    val cell = 400
    val first = frames.first().second
    val cellHeight = cell * first.height / first.width
    val columns = 4
    val rows = (frames.size + columns - 1) / columns
    val label = 28
    val sheet = Bitmap.createBitmap(columns * cell, rows * (cellHeight + label), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    canvas.drawColor(android.graphics.Color.WHITE)
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; color = android.graphics.Color.BLACK }
    frames.forEachIndexed { i, (name, frame) ->
      val x = (i % columns) * cell
      val y = (i / columns) * (cellHeight + label)
      canvas.drawText(name, x + 8f, y + 21f, ink)
      canvas.drawBitmap(Bitmap.createScaledBitmap(frame, cell, cellHeight, true), x.toFloat(), (y + label).toFloat(), null)
      File(dir, "%02d-%s.png".format(i, name.replace(' ', '-'))).outputStream().use {
        frame.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
    }
    File(dir, "tavola-entrata-uscita.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }
}
