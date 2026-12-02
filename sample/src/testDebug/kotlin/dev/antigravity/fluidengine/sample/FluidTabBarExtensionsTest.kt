package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.ui.fluid.fluidBackgroundExtension
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.runtime.saveable.rememberSaveable
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidTabBadge
import dev.antigravity.fluidengine.ui.fluid.FluidTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRail
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.platform.testTag

/**
 * Le estensioni della barra della fase 1 (pm-f1/ge): il segno sulle zone (E01), la barra col movimento
 * ridotto (E02), il cerchio che e' un pulsante e l'azione in testa al rail (E03).
 *
 * Tre zone come in un'app di posta (Posta, Cerca, Chat) e un cerchio «Scrivi» accanto. Il segno si cerca
 * dal suo stato sul nodo della zona (`stateDescription`), perche' e' li' che TalkBack lo legge: il segno
 * disegnato e' muto.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w360dp-h640dp-xhdpi")
class FluidTabBarExtensionsTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var bar: FluidFloatingTabBarScrollConnection
  private var selected by mutableStateOf("mail")
  private var chatBadge by mutableStateOf<FluidTabBadge?>(FluidTabBadge.Dot)
  private var writes = 0

  private fun items() = listOf(
    FluidTabItem(route = "mail", label = "Posta", icon = Icons.Rounded.Inbox),
    FluidTabItem(route = "search", label = "Cerca", icon = Icons.Rounded.Search),
    FluidTabItem(route = "chat", label = "Chat", icon = Icons.Rounded.Forum, badge = chatBadge),
  )

  private fun stateIs(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)
  private val anyState = SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)

  private fun showList(policy: FluidMotionPolicy = FluidMotionPolicy.Default, labels: FluidLabels = FluidLabels()) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides policy, LocalFluidLabels provides labels) {
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          bar = scroll
          Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
            FluidFloatingTabBar(
              items = items(),
              selectedRoute = selected,
              onSelect = { selected = it.route },
              scrollConnection = scroll,
              modifier = Modifier.align(Alignment.BottomCenter),
            )
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun showDsl() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val scroll = rememberFluidFloatingTabBarScrollConnection()
        bar = scroll
        Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
          FluidFloatingTabBar(
            selectedTabKey = selected,
            scrollConnection = scroll,
            modifier = Modifier.align(Alignment.BottomCenter),
          ) {
            tab(key = "mail", title = { Text("Posta") }, icon = { Icon(Icons.Rounded.Inbox, null) }, onClick = { selected = "mail" })
            tab(
              key = "chat",
              title = { Text("Chat") },
              icon = { Icon(Icons.Rounded.Forum, null) },
              onClick = { selected = "chat" },
              badge = FluidTabBadge(count = 3),
            )
            standaloneTab(key = "write", icon = { Icon(Icons.Rounded.Edit, "Scrivi") }, onClick = { writes++ })
          }
        }
      }
    }
    compose.waitForIdle()
  }

  @Test
  @Config(qualifiers = "it-w360dp-h640dp-mdpi")
  fun backgroundExtendsOnlyTheLeadingEdgeAndKeepsTheOriginal() {
    var direction by mutableStateOf(LayoutDirection.Ltr)
    compose.setContent {
      CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Box(Modifier.size(256.dp, 112.dp).background(Color.Black).testTag("fondale")) {
          Canvas(Modifier.align(Alignment.Center).size(144.dp, 96.dp).fluidBackgroundExtension(start = 56.dp)) {
            drawRect(Color.Red)
            drawRect(Color.Blue, Offset(size.width / 2, 0f), Size(size.width / 2, size.height))
          }
        }
      }
    }
    for (rtl in listOf(false, true)) {
      compose.runOnIdle { direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr }
      val bounds = compose.onNodeWithTag("fondale").fetchSemanticsNode().boundsInWindow
      val region = android.graphics.Rect(bounds.left.roundToInt(), bounds.top.roundToInt(),
        bounds.right.roundToInt(), bounds.bottom.roundToInt())
      val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
      compose.runOnIdle {
        PixelCopy.request(compose.activity.window, region, bitmap, { result ->
          assertEquals(PixelCopy.SUCCESS, result)
        }, Handler(Looper.getMainLooper()))
      }
      val pixels = bitmap.asImageBitmap().toPixelMap()
      val y = pixels.height / 2
      val left = pixels[28, y]
      val right = pixels[228, y]
      assertTrue("originale rosso", pixels[75, y].red > .9f)
      assertTrue("originale blu", pixels[180, y].blue > .9f)
      assertTrue("bordo sinistro ($left, rtl=$rtl)", if (rtl) left.red < .1f else left.red > .8f)
      assertTrue("bordo destro ($right, rtl=$rtl)", if (rtl) right.blue > .8f else right.blue < .1f)
    }
  }

  @Test
  @Config(qualifiers = "it-w360dp-h640dp-mdpi")
  fun reflectiveBackgroundKeepsAColorStripeContinuousAsThePageMoves() {
    var inset by mutableStateOf(0.dp)
    compose.setContent {
      Box(Modifier.size(256.dp, 112.dp).background(Color.Black).testTag("fondale-in-moto")) {
        Canvas(Modifier.align(Alignment.Center).size(144.dp, 96.dp).fluidBackgroundExtension(start = inset, end = inset)) {
          drawRect(Color.Blue)
          drawRect(Color.Red, Offset(0f, size.height / 2 - 2f), Size(size.width, 4f))
        }
      }
    }
    for (width in listOf(4, 40, 12, 1)) {
      compose.runOnIdle { inset = width.dp }
      val bounds = compose.onNodeWithTag("fondale-in-moto").fetchSemanticsNode().boundsInWindow
      val region = android.graphics.Rect(bounds.left.roundToInt(), bounds.top.roundToInt(),
        bounds.right.roundToInt(), bounds.bottom.roundToInt())
      val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
      compose.runOnIdle {
        PixelCopy.request(compose.activity.window, region, bitmap, { result ->
          assertEquals(PixelCopy.SUCCESS, result)
        }, Handler(Looper.getMainLooper()))
      }
      val pixels = bitmap.asImageBitmap().toPixelMap()
      val y = pixels.height / 2
      val left = (pixels.width - 144) / 2
      val right = left + 144
      assertTrue("originale, inset $width", pixels[left, y].red > .95f && pixels[right - 1, y].red > .95f)
      assertTrue("raccordo a sinistra, inset $width", pixels[left - 1, y].red > .90f)
      assertTrue("raccordo a destra, inset $width", pixels[right, y].red > .90f)
      if (width == 40) {
        assertTrue("copia ancora sfocata lontano dal raccordo", pixels[left - 24, y].red < .75f)
      }
    }
  }

  @Test
  @Config(qualifiers = "it-w360dp-h640dp-340dpi")
  fun translucentArcOutsideThePageDoesNotPaintOverItsReflection() {
    var inset by mutableStateOf(20.dp)
    compose.setContent {
      Box(Modifier.size(160.dp, 80.dp).background(Color.Black).testTag("marea")) {
        Canvas(Modifier.align(Alignment.Center).size(100.dp, 72.dp)
          .fluidBackgroundExtension(start = inset, end = inset)) {
          drawRect(Color.Blue)
          // Maree disegna un arco traslucido largo più della pagina. Esce dal Canvas da entrambi i lati.
          drawCircle(Color.Red.copy(alpha = .65f), radius = size.width * .75f)
        }
      }
    }
    for (width in listOf(20, 2, 25)) {
      compose.runOnIdle { inset = width.dp }
      val bounds = compose.onNodeWithTag("marea").fetchSemanticsNode().boundsInWindow
      val region = android.graphics.Rect(bounds.left.roundToInt(), bounds.top.roundToInt(),
        bounds.right.roundToInt(), bounds.bottom.roundToInt())
      val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
      compose.runOnIdle {
        PixelCopy.request(compose.activity.window, region, bitmap, { result ->
          assertEquals(PixelCopy.SUCCESS, result)
        }, Handler(Looper.getMainLooper()))
      }
      val pixels = bitmap.asImageBitmap().toPixelMap()
      val page = (100 * compose.density.density).roundToInt()
      val left = ((pixels.width - page) / 2f).roundToInt()
      val right = left + page
      val y = pixels.height / 2
      assertEquals("arco dipinto nella pagina", .65f, pixels[left, y].red, .02f)
      assertEquals("sinistra a $width dp", pixels[left, y].red, pixels[left - 1, y].red, .02f)
      assertEquals("destra a $width dp", pixels[right - 1, y].red, pixels[right, y].red, .02f)
    }
  }

  @Test
  @Config(qualifiers = "it-w1280dp-h800dp-mdpi")
  fun adaptiveColumnAndSelectedRouteSurviveNarrowingAndRestoration() {
    val restoration = StateRestorationTester(compose)
    var width by mutableStateOf(1180.dp)
    restoration.setContent {
      var route by rememberSaveable { mutableStateOf("mail") }
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).height(520.dp)) {
          FluidAdaptiveNavigation(items(), route, { route = it.route }) { Text("Pagina $route") }
        }
      }
    }
    fun bounds(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
    val initialPage = bounds("Pagina mail").left
    assertEquals(bounds("Posta").center.y, bounds("Chat").center.y, 1f)
    compose.onNodeWithContentDescription("Pannello laterale").performClick()
    assertEquals(bounds("Posta").left, bounds("Chat").left, 1f)
    assertTrue(bounds("Chat").top > bounds("Posta").bottom)
    assertEquals(304f, bounds("Pagina mail").left - initialPage, 1f)
    compose.onNodeWithText("Chat").performClick()
    compose.runOnIdle { width = 780.dp }
    compose.onNodeWithContentDescription("Chiudi il pannello").assertDoesNotExist()
    restoration.emulateSavedInstanceStateRestore()
    compose.runOnIdle { width = 1180.dp }
    compose.onNodeWithContentDescription("Chiudi il pannello").assertExists().performClick()
    compose.onNodeWithContentDescription("Pannello laterale").assertExists()
    assertEquals(initialPage, bounds("Pagina chat").left, 1f)
  }

  // --- E01: il segno sulle zone -------------------------------------------------------------------

  @Test
  fun `il pallino si legge sulla zona a barra aperta, una volta sola`() {
    showList()
    compose.onNodeWithText("Chat").assert(stateIs("Novità"))
    // Le copie (la riga nascosta, l'icona sopra la pillola) sono mute: lo stato e' su un nodo solo.
    compose.onAllNodes(anyState).assertCountEquals(1)
    compose.onNodeWithText("Posta").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
  }

  @Test
  fun `a barra ripiegata il segno non c'e', ne' disegnato ne' detto`() {
    showList()
    compose.runOnIdle { bar.inline() }
    compose.waitForIdle()
    compose.onAllNodesWithText("Chat").assertCountEquals(0)
    compose.onAllNodes(anyState).assertCountEquals(0)

    // Riaperta, torna.
    compose.runOnIdle { bar.expand() }
    compose.waitForIdle()
    compose.onNodeWithText("Chat").assert(stateIs("Novità"))
  }

  @Test
  fun `il numero dice la quantita' vera, anche oltre il 99+, nella lingua dell'app`() {
    chatBadge = FluidTabBadge(count = 150)
    showList()
    compose.onNodeWithText("Chat").assert(stateIs("150 novità"))
    // Il disegno dice «99+», ma muto: nell'albero che legge TalkBack (quello unito) non c'e'.
    compose.onAllNodesWithText("99+").assertCountEquals(0)
  }

  @Test
  fun `in inglese le parole del segno sono inglesi`() {
    chatBadge = FluidTabBadge(count = 3)
    showList(labels = FluidLabels.english())
    compose.onNodeWithText("Chat").assert(stateIs("3 new"))
  }

  @Test
  fun `una frase dell'app vince, e un numero a zero non dice niente`() {
    chatBadge = FluidTabBadge(count = 2, contentDescription = "2 messaggi")
    showList()
    compose.onNodeWithText("Chat").assert(stateIs("2 messaggi"))

    compose.runOnIdle { chatBadge = FluidTabBadge(count = 0) }
    compose.waitForIdle()
    compose.onAllNodes(anyState).assertCountEquals(0)
  }

  @Test
  fun `il segno non e' un bersaglio e non cambia le zone`() {
    showList()
    val withBadge = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
    compose.runOnIdle { chatBadge = null }
    compose.waitForIdle()
    val without = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
    assertEquals("le zone toccabili sono le stesse, il segno non ne aggiunge", without, withBadge)
    compose.onAllNodes(anyState).assertCountEquals(0)
    // Toccare la zona col segno la sceglie: il segno non si mette in mezzo.
    compose.runOnIdle { chatBadge = FluidTabBadge.Dot }
    compose.waitForIdle()
    compose.onNodeWithText("Chat").performClick()
    compose.waitForIdle()
    assertEquals("chat", selected)
  }

  @Test
  fun `nella forma a DSL il segno sta sulla zona`() {
    showDsl()
    compose.onNodeWithText("Chat").assert(stateIs("3 novità"))
    compose.onAllNodes(anyState).assertCountEquals(1)
  }

  // --- E03: il cerchio e' un pulsante -------------------------------------------------------------

  @Test
  fun `il cerchio accanto alla pillola e' un pulsante, non una zona, e non cambia la zona scelta`() {
    showDsl()
    compose.onNodeWithContentDescription("Scrivi")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
    // Le zone sono schede (F8.39, richiesta M-07 di Pampa Mail): il cerchio no.
    compose.onNodeWithText("Posta").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    compose.onNodeWithContentDescription("Scrivi").performClick()
    compose.waitForIdle()
    assertEquals(1, writes)
    assertEquals("mail", selected)
  }

  @Test
  fun `il cerchio resta un pulsante a barra ripiegata`() {
    showDsl()
    compose.runOnIdle { bar.inline() }
    compose.waitForIdle()
    compose.onNodeWithContentDescription("Scrivi")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
  }

  // --- E02: il movimento ridotto ------------------------------------------------------------------

  @Test
  fun `col movimento ridotto la piega e' gia' chiusa dopo quattro fotogrammi`() {
    showList(policy = FluidMotionPolicy(durationScale = 0f))
    compose.mainClock.autoAdvance = false
    compose.runOnUiThread { bar.inline(); Snapshot.sendApplyNotifications() }
    repeat(4) { compose.mainClock.advanceTimeByFrame() }
    compose.onAllNodesWithText("Cerca").assertCountEquals(0)
    compose.mainClock.autoAdvance = true
  }

  /** Il controllo: a scala normale, quattro fotogrammi dopo, la barra aperta sta ancora uscendo. */
  @Test
  fun `a scala normale la piega e' ancora in viaggio dopo quattro fotogrammi`() {
    showList()
    compose.mainClock.autoAdvance = false
    compose.runOnUiThread { bar.inline(); Snapshot.sendApplyNotifications() }
    repeat(4) { compose.mainClock.advanceTimeByFrame() }
    assertTrue(
      "la barra aperta sta ancora uscendo",
      compose.onAllNodesWithText("Cerca").fetchSemanticsNodes().isNotEmpty(),
    )
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    compose.onAllNodesWithText("Cerca").assertCountEquals(0)
  }

  @Test
  fun `col movimento ridotto un tocco sceglie la zona subito, senza aspettare il viaggio`() {
    showList(policy = FluidMotionPolicy(durationScale = 0f))
    compose.mainClock.autoAdvance = false
    compose.onNodeWithText("Cerca").performClick()
    compose.mainClock.advanceTimeBy(32)
    assertEquals("search", selected)
    compose.mainClock.autoAdvance = true
  }

  /**
   * Il controllo: a scala normale la pagina aspetta la pillola (160 ms), come nella 3.x. F8.58: tornato alla prova della
   * 3.x; dalla M5 alla R16 (scelta di Alessio del 28/11, «insieme, come iOS», ritirata il 1/12) la pagina cambiava nel
   * fotogramma del tocco.
   */
  @Test
  fun `a scala normale il tocco aspetta il viaggio della pillola`() {
    showList()
    compose.mainClock.autoAdvance = false
    compose.onNodeWithText("Cerca").performClick()
    compose.mainClock.advanceTimeBy(32)
    assertEquals("mail", selected)
    compose.mainClock.advanceTimeBy(400)
    assertEquals("search", selected)
    compose.mainClock.autoAdvance = true
  }

  // --- Il rail: segno e azione in testa ----------------------------------------------------------

  @Composable
  private fun Rail(header: Boolean) {
    val backdrop = rememberGlassBackdrop()
    FluidTabRail(
      items = items(),
      selectedRoute = selected,
      onSelect = { selected = it.route },
      backdrop = backdrop,
      modifier = Modifier.testTag("rail").height(FluidTabBarDefaults.Height * 5),
      header = if (header) {
        {
          Box(Modifier.testTag("rail-header")) {
            Text("Scrivi", modifier = Modifier)
          }
        }
      } else {
        null
      },
    )
  }

  @Test
  fun `il rail porta l'azione in testa e il segno sulla zona`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) { Rail(header = true) }
    }
    compose.waitForIdle()
    compose.onNodeWithTag("rail-header").assertExists()
    compose.onNodeWithTag("top_level_chat")
      .assert(stateIs("Novità"))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
    compose.onAllNodes(anyState).assertCountEquals(1)
    compose.onNodeWithTag("top_level_search").performClick()
    compose.waitForIdle()
    assertEquals("search", selected)
  }

  @Test
  fun `senza intestazione il rail e' quello di prima`() {
    chatBadge = null
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) { Rail(header = false) }
    }
    compose.waitForIdle()
    compose.onAllNodesWithText("Scrivi").assertCountEquals(0)
    compose.onAllNodes(anyState).assertCountEquals(0)
    compose.onNodeWithTag("top_level_mail").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
  }
}
