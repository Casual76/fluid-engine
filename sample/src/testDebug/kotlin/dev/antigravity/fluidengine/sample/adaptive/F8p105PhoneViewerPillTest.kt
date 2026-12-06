package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidTextSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerThumbnail
import dev.antigravity.fluidengine.ui.fluid.viewer.fluidFileViewerRoute
import dev.antigravity.fluidengine.ui.fluid.viewer.fluidViewerThumbnail
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il colore della foto finta: rosso pieno, lontano dal vetro, dalle icone e dal fondo nero del visore. */
private val Photo = Color(0xFFE00000)

/** Testo di prova per il visore che ha i tasti in basso («Trova»). */
private class Lines(val total: Int) : FluidTextSource {
  override val language: String = "Kotlin"
  override val lineCount: Int = total
  override suspend fun readLines(start: Int, count: Int): List<String> =
    (start until minOf(total, start + count)).map { "val riga${it + 1} = ${it + 1}" }
}

/**
 * F8.105, la richiesta E-78 di Pampa Archive: sul telefono (sotto i 600 dp) un `FluidFileViewer` dentro una
 * `FluidAdaptiveNavigation` copre **sempre** la pillola delle schede. Le foto e i file sconosciuti non hanno tasti in basso:
 * fino alla F8.105 la pillola restava sopra la parte bassa della foto, visibile, toccabile e letta da TalkBack (la cattura
 * di Archive `telefono-2026-12-04/03-visore-immagine.png`). Ora si ritira, e torna com'era alla chiusura. Il visore coi
 * tasti in basso tiene la capsula di F6B.2 al posto della pillola, come prima.
 *
 * La navigazione è quella della prova sentinella di Archive (`ViewerTabBarTest`): tre schede, «Sfoglia» scelta, 411 dp.
 */
// F8.70: la prova legge le parole italiane di serie dell'engine.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-mdpi")
class F8p105PhoneViewerPillTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var route by mutableStateOf("sfoglia")
  private lateinit var nav: NavHostController
  private var thumbX = Float.NaN
  private val items = listOf(
    FluidTabItem("recenti", "Recenti", FluidIcons.History),
    FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  private val photo: (Int) -> FluidViewerContent = {
    // Più stretta dello schermo: la foto arriva in cima e in fondo, anche sotto la pillola.
    FluidViewerContent.Image(0.3f) { Box(Modifier.fillMaxSize().background(Photo).testTag("foto")) }
  }
  private val unknown: (Int) -> FluidViewerContent = {
    FluidViewerContent.Unknown(FluidFileInfo("dati.xyz", sizeBytes = 205), openWith = {})
  }
  private val text: (Int) -> FluidViewerContent = { FluidViewerContent.Text(Lines(40)) }

  private fun show(file: (Int) -> FluidViewerContent, width: Dp = 411.dp) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          FluidAdaptiveNavigation(items, route, { route = it.route }) {
            nav = rememberFluidNavController()
            val thumb = FluidViewerThumbnail("file", rememberFluidGlassNamespace())
            FluidNavHost(nav, "cartella") {
              composable("cartella") {
                Column(Modifier.fillMaxSize().padding(top = 120.dp, start = 24.dp)) {
                  Text("Archivio")
                  Box(Modifier.size(120.dp, 90.dp).fluidViewerThumbnail(thumb).testTag("miniatura")
                    .onGloballyPositioned { thumbX = it.positionInRoot().x }
                    .background(Color.Magenta).clickable { nav.navigate("visore") })
                }
              }
              fluidFileViewerRoute("visore", thumbnail = { _, _ -> thumb }) {
                FluidFileViewer(1, content = file)
              }
            }
          }
        }
      }
    }
    settle()
  }

  private fun settle(ms: Int = 1_200) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) { frame() }
    compose.waitForIdle()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  /**
   * Quante volte TalkBack trova [text]: l'albero unito, come la prova sentinella di Archive. Quello intero tiene i nodi
   * sotto un `clearAndSetSemantics` (la pillola sotto la capsula di F6B.2 c'è anche lì), quindi non dice cosa legge TalkBack.
   */
  private fun found(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

  private fun tab(text: String): Rect = compose.onAllNodesWithText(text).fetchSemanticsNodes().single().boundsInRoot

  private fun pillShown() = found("Recenti") + found("Sfoglia") > 0

  private fun open() {
    compose.onNodeWithTag("miniatura").performClick()
    settle()
  }

  private fun back() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
  }

  private fun described(text: String) = compose.onAllNodesWithContentDescription(text).fetchSemanticsNodes().size

  private fun tap(at: Offset) {
    compose.onRoot().performTouchInput { click(at) }
    settle()
  }

  /**
   * Il cuore di E-78: aperta una foto, la pillola non c'è. TalkBack non trova le schede, il dito dove stava «Recenti»
   * arriva alla foto (la scheda non cambia) e lì si vede la foto, non il vetro.
   */
  @Test fun e78LaFotoCopreLaPillola() {
    show(photo)
    assertTrue("Prima del visore la pillola deve esserci", pillShown())
    val recenti = tab("Recenti")
    val sfoglia = tab("Sfoglia")
    open()
    assertTrue("Il visore della foto deve essere aperto", compose.onAllNodesWithTag("foto").fetchSemanticsNodes().isNotEmpty())
    assertEquals("Sopra la foto TalkBack trova ancora le schede della pillola", 0, found("Recenti") + found("Sfoglia"))
    val shot = window()
    for ((name, at) in listOf("Recenti" to recenti.center, "Sfoglia" to sfoglia.center)) {
      val pixel = shot.getPixel(at.x.toInt(), at.y.toInt())
      // La foto (rossa) o il fondo nero del visore ai suoi lati: né il vetro della pillola né le sue icone.
      val red = android.graphics.Color.red(pixel)
      val green = android.graphics.Color.green(pixel)
      val blue = android.graphics.Color.blue(pixel)
      assertTrue("Dove stava «$name» c'è ${Integer.toHexString(pixel)}, non la foto né il fondo del visore",
        green <= 40 && blue <= 40 && (red >= 200 || red <= 40))
    }
    tap(recenti.center)
    assertEquals("Il dito dove stava «Recenti» ha cambiato scheda: la pillola si tocca ancora", "sfoglia", route)
    assertTrue("Il tocco sulla foto non deve chiudere il visore", compose.onAllNodesWithTag("foto").fetchSemanticsNodes().isNotEmpty())
  }

  /** Lo stesso per un file che il visore non sa mostrare: la scheda con «Apri con…» arriva al bordo, senza pillola sopra. */
  @Test fun e78IlFileSconosciutoCopreLaPillola() {
    show(unknown)
    assertTrue(pillShown())
    val recenti = tab("Recenti")
    open()
    assertTrue("Il visore del file sconosciuto deve essere aperto", found("Apri con…") > 0)
    assertEquals("Sopra il file sconosciuto TalkBack trova ancora le schede", 0, found("Recenti") + found("Sfoglia"))
    tap(recenti.center)
    assertEquals("Il dito dove stava «Recenti» ha cambiato scheda", "sfoglia", route)
  }

  /**
   * La guardia di F6B.2: il visore coi tasti in basso (il testo, con «Trova») tiene la capsula al posto della pillola,
   * come prima. Le schede non si leggono, «Trova» sì, e alla chiusura torna la pillola.
   */
  @Test fun f6b2IlVisoreConITastiTieneLaCapsula() {
    show(text)
    open()
    assertTrue("La capsula del visore deve avere «Trova»", described("Trova") > 0)
    assertEquals("Con la capsula le schede non si leggono", 0, found("Recenti") + found("Sfoglia"))
    back()
    assertTrue("Chiuso il visore la pillola deve tornare", pillShown())
    assertEquals("sfoglia", route)
  }

  /**
   * Il ritorno alla lista: la pillola torna com'era (stesso posto, stessa scheda), e fotogramma per fotogramma, una volta
   * tornata, non sparisce più. All'apertura, una volta andata, non ricompare.
   */
  @Test fun e78LaPillolaTornaComEraSenzaSalti() {
    show(photo)
    val before = tab("Sfoglia")
    val thumb = thumbX
    compose.mainClock.autoAdvance = false
    compose.onNodeWithTag("miniatura").performClick()
    var gone = false
    repeat(90) {
      frame()
      val shown = pillShown()
      if (gone) assertFalse("La pillola è ricomparsa durante l'apertura (fotogramma $it)", shown)
      if (!shown) gone = true
    }
    assertTrue("Aperta la foto la pillola deve andare via", gone)
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    var back = false
    repeat(90) {
      frame()
      val shown = pillShown()
      if (back) assertTrue("La pillola è sparita di nuovo durante la chiusura (fotogramma $it)", shown)
      if (shown) back = true
    }
    compose.mainClock.autoAdvance = true
    settle()
    assertTrue("Chiusa la foto la pillola deve tornare", pillShown())
    assertEquals("La pillola deve tornare al suo posto", before, tab("Sfoglia"))
    assertEquals("La miniatura deve tornare al suo posto", thumb, thumbX, .5f)
    assertEquals("sfoglia", route)
  }

  /** Il tocco che nasconde e rimostra i comandi del visore non riporta la pillola: i comandi sono del visore. */
  @Test fun e78IlToccoSulleBarreNonRiportaLaPillola() {
    show(photo)
    open()
    val middle = compose.onNodeWithTag("foto").fetchSemanticsNode().boundsInRoot.center
    assertTrue("Il visore deve avere il suo tasto Indietro", described("Indietro") > 0)
    tap(middle)
    assertEquals("Il tocco deve nascondere i comandi del visore", 0, described("Indietro"))
    assertEquals("Nascosti i comandi la pillola non deve tornare", 0, found("Recenti") + found("Sfoglia"))
    tap(middle)
    assertTrue("Il secondo tocco deve rimostrare i comandi del visore", described("Indietro") > 0)
    assertEquals("Rimostrati i comandi la pillola non deve tornare", 0, found("Recenti") + found("Sfoglia"))
    back()
    assertTrue(pillShown())
  }

  /** Chiusa col dito (la foto trascinata in giù), la pillola torna come col tasto. */
  @Test fun e78LaChiusuraColDitoRiportaLaPillola() {
    show(photo)
    open()
    val middle = compose.onNodeWithTag("foto").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { swipe(middle, middle + Offset(0f, 320f), durationMillis = 300) }
    settle()
    assertTrue("Trascinata via la foto, il visore deve chiudersi", compose.onAllNodesWithTag("foto").fetchSemanticsNodes().isEmpty())
    assertTrue("Chiuso il visore col dito la pillola deve tornare", pillShown())
    assertEquals("sfoglia", route)
  }

  /** La regola D1: col dito dell'indietro giù (non confermato) la pillola resta via; annullato il gesto, resta via. */
  @Test fun e78IlGestoIndietroNonConfermatoNonRiportaLaPillola() {
    show(photo)
    open()
    val dispatcher = compose.activity.onBackPressedDispatcher
    compose.runOnUiThread {
      dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT))
      dispatcher.dispatchOnBackProgressed(BackEventCompat(120f, 400f, .4f, BackEventCompat.EDGE_LEFT))
    }
    settle(200)
    assertEquals("Durante il gesto la pillola non deve tornare (D1)", 0, found("Recenti") + found("Sfoglia"))
    compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
    settle()
    assertEquals("Annullato il gesto la pillola resta via", 0, found("Recenti") + found("Sfoglia"))
    assertTrue(compose.onAllNodesWithTag("foto").fetchSemanticsNodes().isNotEmpty())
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
}

/**
 * La guardia delle forme larghe: da 600 dp la foto copre la navigazione come con F8.57 (la barra laterale a 1280 dp, il
 * rail a 800), e la navigazione torna alla chiusura. La regola nuova della pillola non le tocca.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class F8p105WideViewerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var route by mutableStateOf("sfoglia")
  private lateinit var nav: NavHostController
  private val items = listOf(
    FluidTabItem("recenti", "Recenti", FluidIcons.History),
    FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  private fun show(width: Dp) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          FluidAdaptiveNavigation(items, route, { route = it.route }) {
            nav = rememberFluidNavController()
            val thumb = FluidViewerThumbnail("file", rememberFluidGlassNamespace())
            FluidNavHost(nav, "cartella") {
              composable("cartella") {
                Column(Modifier.fillMaxSize().padding(top = 120.dp, start = 24.dp)) {
                  Text("Archivio")
                  Box(Modifier.size(120.dp, 90.dp).fluidViewerThumbnail(thumb).testTag("miniatura")
                    .background(Color.Magenta).clickable { nav.navigate("visore") })
                }
              }
              fluidFileViewerRoute("visore", thumbnail = { _, _ -> thumb }) {
                FluidFileViewer(1, content = {
                  FluidViewerContent.Image(0.3f) { Box(Modifier.fillMaxSize().background(Photo).testTag("foto")) }
                })
              }
            }
          }
        }
      }
    }
    settle()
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

  private fun check(width: Dp) {
    show(width)
    assertTrue("$width: prima del visore la navigazione deve esserci", found("Sfoglia") > 0)
    compose.onNodeWithTag("miniatura").performClick()
    settle()
    assertEquals("$width: sopra la foto TalkBack trova la navigazione", 0, found("Sfoglia") + found("Recenti"))
    // A tutto schermo la foto sta al centro della finestra; accanto al rail o alla barra starebbe al centro della pagina.
    assertEquals("$width: la foto deve coprire la navigazione (F8.57)", width.value / 2f,
      compose.onNodeWithTag("foto").fetchSemanticsNode().boundsInRoot.center.x, 1f)
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
    assertTrue("$width: chiuso il visore la navigazione deve tornare", found("Sfoglia") > 0)
  }

  @Test fun f8p57LaCapsulaInAltoSiCopreComePrima() = check(1280.dp)

  @Test fun f8p57IlRailSiCopreComePrima() = check(800.dp)
}
