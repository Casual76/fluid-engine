@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.toolbar

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.ZoomDemo
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.sample.zoomCardTag
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButtonCore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.gelPose
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.tanh
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M2 · I tasti trascinati (diagnosi `sessioni\movimento\tasti-trascinati`, F7.36), col dito vero e il vetro vero.
 *
 * Le scelte di Alessio del 28/11:
 *  - **i tasti delle barre tengono il dito**: se la pressione parte da un tasto, il foglio o la pagina sotto non se lo
 *    prendono (F8.27: nel foglio del visore il dito in giù da un tasto in alto portava giù il foglio);
 *  - **tasto di un gruppo tenuto premuto**: si muove tutta la capsula (cresce, si illumina dal dito, lo segue);
 *  - **tasto da solo** (l'indietro, i tondi): l'aspetto di oggi con **la fisica del movimento dell'engine 3**, cioè la
 *    deriva `m·tanh(0,05·strada/m)` asse per asse e l'allungamento `0,1·|strada|/M` di LibrePods;
 *  - **il tasto che si schiaccia contro il bordo** (F7.35b) solo dentro fogli, popover e avvisi: in una pagina il tasto si
 *    muove come nell'engine 3, il bordo dello schermo non lo tiene.
 *
 * In più, il caso del video di Alessio (`zoom-tasti-fogli-1501.mp4`, f0168–f0179): «Sposta» tenuto e tirato in giù 1,1 s
 * dopo il ritorno da «Duna» col tasto indietro. La diagnosi aveva aspettato 2 s; qui il ritorno è seguito a più distanze.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F7p36ToolbarDragTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  // --------------------------------------------------------------------------------------------------------------
  // L'orologio e il dito
  // --------------------------------------------------------------------------------------------------------------

  /** Un fotogramma di 16 ms, col filo principale al passo e le scritture dei test arrivate. */
  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun frames(count: Int) = repeat(count) { frame() }

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  /** Il bersaglio più grande con quel nome (il tasto, non l'icona muta). */
  private fun target(label: String): Rect =
    nodes(hasContentDescription(label)).filter { it.boundsInRoot.width > 0f }.maxBy { it.boundsInRoot.width }.boundsInRoot

  private fun targetIn(label: String, ancestor: SemanticsMatcher): Rect =
    nodes(hasContentDescription(label) and hasAnyAncestor(ancestor)).filter { it.boundsInRoot.width > 0f }
      .maxBy { it.boundsInRoot.width }.boundsInRoot

  private fun dp(value: Float) = value * view.resources.displayMetrics.density

  /** La pressione che il vetro di [label] disegna: dal suo bersaglio si risale fino al `fluidPressPlacement`. */
  private fun pressOf(label: String): FluidPressState {
    val node = nodes(hasContentDescription(label)).filter { it.boundsInRoot.width > 0f }.maxBy { it.boundsInRoot.width }
    var info: LayoutInfo? = node.layoutInfo
    while (info != null) {
      for (modifier in info.getModifierInfo()) {
        val element = modifier.modifier
        if (element.javaClass.simpleName == "FluidPressPlacementElement") {
          return element.javaClass.getDeclaredMethod("getPress").apply { isAccessible = true }.invoke(element) as FluidPressState
        }
      }
      info = info.parentInfo
    }
    error("nessun vetro premuto sopra «$label»")
  }

  // --------------------------------------------------------------------------------------------------------------
  // La scena dello zoom, quella del video
  // --------------------------------------------------------------------------------------------------------------

  private fun showZoom() {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) { ZoomDemo() }
    }
    compose.mainClock.autoAdvance = false
    frames(40)
  }

  /**
   * Il video, f0090–f0179: la card «Duna» toccata, la pagina aperta, l'indietro toccato, poi [waitFrames] fotogrammi e
   * «Sposta» tenuto e tirato in giù di 40 dp in 128 ms (un evento ogni 4 ms, come il tocco del Tab S9). Restituisce la riga
   * della tavola e se il gruppo ha risposto (tenuto, cresciuto, sceso col dito).
   */
  private fun zoomReturnThenDrag(waitFrames: Int): Pair<String, Boolean> {
    compose.onNodeWithTag(zoomCardTag(5)).performTouchInput { down(center); up() }
    frames(90)
    val back = target("Indietro")
    compose.onRoot().performTouchInput { down(back.center); up() }
    frames(waitFrames)
    val press = pressOf("Sposta")
    val start = target("Sposta").center
    compose.onRoot().performTouchInput { down(start) }
    frames(2)
    val heldAtStart = press.motion.held
    repeat(8) {
      compose.onRoot().performTouchInput { repeat(4) { moveBy(Offset(0f, dp(40f) / 32f), delayMillis = 4L) } }
      frame()
    }
    val progress = press.progress
    val pose = press.gelPose(dp(132f), dp(44f), view.resources.displayMetrics.density)
    val held = press.motion.held
    compose.onRoot().performTouchInput { up() }
    frames(60)
    val line = "ritorno+$waitFrames fotogrammi: tenuto al contatto=$heldAtStart tenuto dopo 40 dp=$held " +
      "pressione=${"%.2f".format(progress)} discesa=${"%.1f".format(pose.drift.y / dp(1f))} dp"
    return line to (heldAtStart && held && progress > 0.8f && pose.drift.y > dp(4f))
  }

  /**
   * Il caso del video: dopo il ritorno da «Duna» il gruppo «Archivia · Sposta · Elimina» tenuto e tirato in giù cresce e
   * scende col dito, a qualunque distanza dal ritorno (nel video 1,1 s, cioè ~70 fotogrammi; la diagnosi ne aveva 120).
   */
  @Test fun `il gruppo della barra risponde al dito anche subito dopo il ritorno dallo zoom`() {
    showZoom()
    val rows = listOf(10, 25, 45, 70, 120).map { zoomReturnThenDrag(it) }
    rows.forEach { println("M2 zoom ${it.first}") }
    assertTrue("il gruppo non risponde:\n${rows.filterNot { it.second }.joinToString("\n") { it.first }}", rows.all { it.second })
  }

  // --------------------------------------------------------------------------------------------------------------
  // Il foglio del visore (F8.27): il dito in giù da un tasto della barra
  // --------------------------------------------------------------------------------------------------------------

  private val sheetPane = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "File")

  private fun showViewerSheet() {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        var open by remember { mutableStateOf(true) }
        val photo = remember { FluidViewerContent.Image(1.5f) { Box(Modifier.fillMaxSize().background(Color(0xFF3A6EA5))) } }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            if (open) FluidFileViewer(count = 1, content = { photo }, onDismissRequest = { open = false })
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    frames(60)
    var waited = 0
    while (nodes(sheetPane).isEmpty()) {
      frame()
      assertTrue("il foglio non si apre", ++waited < 300)
    }
    frames(60)
  }

  /**
   * F8.27, domanda 4 («i tasti delle barre non tengono il dito»): nel foglio del visore il dito che parte da un tasto della
   * barra in alto (la X, «Chiudi»: nella scena con la sola foto non c'è «Condividi») e scende di 120 dp portava giù il foglio. Ora il tasto tiene il dito: il foglio resta dov'è, il tasto resta
   * premuto, e al rilascio lontano dal tasto non succede niente.
   */
  @Test fun `nel foglio del visore il tasto della barra tiene il dito e il foglio non scende`() {
    showViewerSheet()
    val finger = MaterialFinger(view)
    val sheetBefore = nodes(sheetPane).first().boundsInRoot
    val share = targetIn("Chiudi", sheetPane)
    val press = pressOf("Chiudi")
    finger.down(share.center)
    frame()
    var lowest = sheetBefore.top
    for (i in 1..15) {
      finger.move(share.center + Offset(0f, dp(120f) * i / 15f))
      frame()
      lowest = maxOf(lowest, nodes(sheetPane).firstOrNull()?.boundsInRoot?.top ?: Float.MAX_VALUE)
    }
    val heldWhileDragged = press.motion.held
    finger.up(share.center + Offset(0f, dp(120f)))
    frames(60)
    val line = "foglio in cima ${sheetBefore.top} px, al più ${"%.1f".format(lowest)} px col dito; tasto premuto=$heldWhileDragged; " +
      "foglio aperto dopo=${nodes(sheetPane).isNotEmpty()}"
    println("M2 visore $line")
    assertTrue("il foglio scende col dito partito dal tasto: $line", lowest - sheetBefore.top < dp(2f))
    assertTrue("il tasto resta premuto mentre il dito trascina: $line", heldWhileDragged)
    assertTrue("il foglio resta aperto: $line", nodes(sheetPane).isNotEmpty())
  }

  // --------------------------------------------------------------------------------------------------------------
  // Una barra di prova: click dopo un trascinamento, click lungo, l'indietro
  // --------------------------------------------------------------------------------------------------------------

  private var archived by mutableIntStateOf(0)
  private var moved by mutableIntStateOf(0)
  private var menuPicks by mutableIntStateOf(0)

  private fun showBar() {
    compose.setContent {
      view = LocalView.current
      val chrome = rememberFluidChromeController()
      val scrollToTop = remember { FluidScrollToTopBus() }
      val host = rememberFluidGlassModalHostState()
      val fallback = rememberGlassBackdrop()
      val backdrop = chrome.activeBackdrop.value ?: fallback
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(controller = chrome, bottomInset = 0.dp, scrollToTop = scrollToTop) {
              Box(Modifier.fillMaxSize().fluidChromePages().fluidGlassModalObscured()) {
                FluidScreen(
                  title = "Barra di prova",
                  onBack = {},
                  toolbar = {
                    group("azioni") {
                      button("archivia", FluidIcons.Archive, "Archivia", onClick = { archived++ })
                      button("sposta", FluidIcons.Folder, "Sposta", onClick = { moved++ })
                      action("menu", FluidIcons.MoreHoriz, "Menu di prova", menu = {
                        listOf(FluidContextAction("Voce di prova") { menuPicks++ })
                      })
                    }
                  },
                ) {
                  item(key = "testo") { Text("Una pagina con la barra in alto.") }
                }
              }
            }
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    frames(40)
  }

  /** Giù al centro di [label], poi [by] in passi da 2 px ogni 4 ms (un fotogramma ogni quattro), fermo, su. */
  private fun dragAndRelease(label: String, by: Offset, holdFrames: Int = 4) {
    val start = target(label).center
    compose.onRoot().performTouchInput { down(start) }
    frames(2)
    val steps = maxOf(1, (by.getDistance() / 2f).toInt())
    var done = 0
    while (done < steps) {
      val chunk = minOf(4, steps - done)
      compose.onRoot().performTouchInput { repeat(chunk) { moveBy(by / steps.toFloat(), delayMillis = 4L) } }
      done += chunk
      frame()
    }
    frames(holdFrames)
    compose.onRoot().performTouchInput { up() }
    frames(40)
  }

  /**
   * Come nell'engine 3 (`FluidPressGrip.HoldsFinger`): il dito che ha trascinato e si alza sul tasto più 16 dp clicca, più
   * lontano no; il tocco fermo clicca una volta sola.
   */
  @Test fun `un tasto della barra trascinato e rilasciato entro 16 dp clicca, oltre no`() {
    showBar()
    val box = target("Archivia")
    // In giù fino a 10 dp sotto il bersaglio: dentro il margine.
    dragAndRelease("Archivia", Offset(0f, box.height / 2f + dp(10f)))
    val afterNear = archived
    // In giù fino a 30 dp sotto il bersaglio: fuori.
    dragAndRelease("Archivia", Offset(0f, box.height / 2f + dp(30f)))
    val afterFar = archived
    compose.onRoot().performTouchInput { down(box.center); up() }
    frames(40)
    val afterTap = archived
    val line = "entro il margine=$afterNear, oltre=${afterFar - afterNear}, tocco fermo=${afterTap - afterFar}"
    println("M2 click $line")
    assertEquals("il dito trascinato che si alza entro 16 dp clicca: $line", 1, afterNear)
    assertEquals("oltre il margine nessun click: $line", 1, afterFar)
    assertEquals("il tocco fermo clicca una volta: $line", 2, afterTap)
  }

  /** Il click lungo del tasto con menu: tenuto fermo apre il menu; trascinato oltre lo slop e poi tenuto, no. */
  @Test fun `il click lungo del tasto con menu non scatta se il dito ha trascinato`() {
    showBar()
    val start = target("Menu di prova").center
    // Tenuto fermo: il menu si apre.
    compose.onRoot().performTouchInput { down(start) }
    frames(50)
    val openedStill = compose.onAllNodesWithText("Voce di prova").fetchSemanticsNodes().isNotEmpty()
    compose.onRoot().performTouchInput { up() }
    frames(40)
    // Chiuso toccando fuori.
    compose.onRoot().performTouchInput { down(Offset(dp(200f), dp(600f))); up() }
    frames(60)
    // Trascinato di 20 dp di lato (oltre lo slop di 8 dp) e poi tenuto oltre il tempo del click lungo.
    compose.onRoot().performTouchInput { down(start) }
    frames(2)
    repeat(10) {
      compose.onRoot().performTouchInput { moveBy(Offset(-dp(2f), 0f), delayMillis = 4L) }
      if (it % 4 == 3) frame()
    }
    frames(50)
    val openedAfterDrag = compose.onAllNodesWithText("Voce di prova").fetchSemanticsNodes().isNotEmpty()
    compose.onRoot().performTouchInput { up() }
    frames(40)
    println("M2 click lungo fermo=$openedStill dopo il trascinamento=$openedAfterDrag")
    assertTrue("tenuto fermo il menu si apre", openedStill)
    assertTrue("trascinato oltre lo slop il click lungo non scatta", !openedAfterDrag)
  }

  /**
   * La capsula del gruppo segue il dito col suo elastico (F7.23, il disegno di oggi, come il «+» di WWDC25 219): a 40 dp di
   * strada scende di ~13,5 dp. Il tasto indietro, che è un tasto da solo, segue il dito come l'engine 3: ~2 dp.
   */
  @Test fun `la capsula del gruppo segue il dito col suo elastico e l'indietro come l'engine 3`() {
    showBar()
    val density = view.resources.displayMetrics.density
    fun driftAfter40(label: String, width: Float): Float {
      val press = pressOf(label)
      val start = target(label).center
      compose.onRoot().performTouchInput { down(start) }
      frames(2)
      repeat(8) {
        compose.onRoot().performTouchInput { repeat(4) { moveBy(Offset(0f, dp(40f) / 32f), delayMillis = 4L) } }
        frame()
      }
      frames(12)
      val drift = press.gelPose(width, dp(44f), density).drift.y / density
      compose.onRoot().performTouchInput { up() }
      frames(60)
      return drift
    }
    val group = driftAfter40("Sposta", dp(132f))
    val back = driftAfter40("Indietro", dp(44f))
    // L'engine 3 su un tondo da 44 dp: 44 · tanh(0,05 · 40 / 44) = 2,0 dp.
    val engine3 = 44f * tanh(0.05f * 40f / 44f)
    println("M2 deriva a 40 dp: capsula del gruppo ${"%.1f".format(group)} dp, indietro ${"%.1f".format(back)} dp " +
      "(engine 3 ${"%.1f".format(engine3)} dp)")
    assertTrue("la capsula del gruppo segue il dito col suo elastico: $group dp", group > 10f && group < 17f)
    assertEquals("l'indietro segue il dito come l'engine 3", engine3, back, 0.4f)
  }

  // --------------------------------------------------------------------------------------------------------------
  // Il tasto tondo da solo, in una pagina: la fisica dell'engine 3 e il bordo dello schermo
  // --------------------------------------------------------------------------------------------------------------

  private lateinit var roundPress: FluidPressState
  private var roundContent: LayoutCoordinates? = null
  private val lensDp = 44f

  private fun showRound(left: Float, top: Float) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFF15171A)))
          val state = rememberFluidPressState(FluidPressFeedback.ExpandRound)
          SideEffect { roundPress = state }
          Box(Modifier.offset((left - 2f).dp, (top - 2f).dp)) {
            FluidGlassIconButtonCore(
              onClick = {}, modifier = Modifier.testTag("tondo"), backdrop = page, enabled = true, selected = false,
              shape = FluidCapsuleShape, onLongClick = null, size = FluidGlassSize.Regular, haptic = null,
              longClickHaptic = null, press = state, lens = lensDp.dp,
            ) { Box(Modifier.fillMaxSize().onPlaced { roundContent = it }) }
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    frames(30)
  }

  private fun roundCenter(): Offset {
    val here = roundContent!!
    return here.findRootCoordinates().localBoundingBoxOf(here, clipBounds = false).center
  }

  /**
   * Il tondo da solo, lontano dai bordi, trascinato di 100 dp in giù: la deriva è quella dell'engine 3
   * (`44 · tanh(0,05 · 100 / 44)` = 5,0 dp, oggi 20,6) e l'allungamento lungo il dito quello di LibrePods (+0,1 · 100 / 44
   * sulla scala), non l'ellisse dell'elastico di F7.23.
   */
  @Test fun `il tasto tondo da solo segue il dito come l'engine 3`() {
    showRound(178f, 400f)
    val density = view.resources.displayMetrics.density
    val rest = roundCenter()
    compose.onNodeWithTag("tondo").performTouchInput { down(center) }
    frames(2)
    repeat(50) {
      compose.onNodeWithTag("tondo").performTouchInput { moveBy(Offset(0f, dp(2f)), delayMillis = 4L) }
      if (it % 4 == 3) frame()
    }
    frames(30)
    val pose = roundPress.gelPose(dp(lensDp), dp(lensDp), density)
    val moved = (roundCenter() - rest) / density
    val stretch = pose.scaleY / pose.scaleX
    val engine3Drift = lensDp * tanh(0.05f * 100f / lensDp)
    val engine3Stretch = (1.35f + 0.1f * 100f / lensDp) / 1.35f
    val line = "deriva ${"%.1f".format(pose.drift.y / density)} dp (layer ${"%.1f".format(moved.y)}), allungamento " +
      "${"%.3f".format(stretch)}; engine 3 ${"%.1f".format(engine3Drift)} dp e ${"%.3f".format(engine3Stretch)}"
    println("M2 tondo $line")
    compose.onNodeWithTag("tondo").performTouchInput { up() }
    frames(90)
    assertEquals("la deriva dell'engine 3: $line", engine3Drift, pose.drift.y / density, 0.3f)
    assertEquals("il layer la applica: $line", engine3Drift, moved.y, 0.6f)
    assertEquals("l'allungamento dell'engine 3: $line", engine3Stretch, stretch, 0.02f)
    assertTrue("e torna al suo posto", (roundCenter() - rest).getDistance() < 0.5f)
  }

  /**
   * F7.35b solo nei fogli: in una pagina il tondo a 16 dp dal bordo sinistro, tirato fino al bordo, non viene tenuto né
   * schiacciato dal bordo dello schermo: la sua posa è quella libera, come nell'engine 3.
   */
  @Test fun `in una pagina il tasto non si schiaccia contro il bordo dello schermo`() {
    showRound(16f, 400f)
    val density = view.resources.displayMetrics.density
    val start = roundCenter()
    compose.onNodeWithTag("tondo").performTouchInput { down(center) }
    frames(2)
    val steps = ((start.x - 1f) / dp(2f)).toInt()
    repeat(steps) {
      compose.onNodeWithTag("tondo").performTouchInput { moveBy(Offset(-dp(2f), 0f), delayMillis = 4L) }
      if (it % 4 == 3) frame()
    }
    frames(20)
    val kept = roundPress.gelPose(dp(lensDp), dp(lensDp), density)
    val room = roundPress.room
    val line = "spazio=$room scala ${"%.3f".format(kept.scaleX)} x ${"%.3f".format(kept.scaleY)} contenuto " +
      "${"%.3f".format(kept.contentX)}"
    println("M2 bordo $line")
    compose.onNodeWithTag("tondo").performTouchInput { up() }
    frames(90)
    assertTrue("in una pagina lo schermo non tiene il tasto: $line", room == null)
    assertEquals("e non lo schiaccia: $line", 1f, kept.contentX, 1e-4f)
    assertTrue("si allunga verso il dito, non si appiattisce: $line", kept.scaleX >= kept.scaleY)
  }

}
