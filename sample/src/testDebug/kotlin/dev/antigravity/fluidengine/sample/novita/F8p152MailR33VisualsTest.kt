@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryLimits
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMenuActions
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOpensOn
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdge
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeSide
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalGlassFrontLayer
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.fluidSwipeActions
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.icons.Person
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.rememberCanvasBackdrop
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35], qualifiers = "it-w411dp-h914dp-420dpi",
  application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class],
)
class F8p152MailR33VisualsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @After fun reset() {
    ShadowLog.setLoggable("FluidGlassFrame", Log.INFO)
    FluidGlassDiagnostics.resetForTesting()
  }

  @Test fun m140_keptAliveInboxReplaysNoLowResolutionStripUnderCapturePressure() {
    val frameTag = "FluidGlassFrame"
    ShadowLog.setLoggable(frameTag, Log.VERBOSE)
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    var selected by mutableStateOf("Posta")
    var returnInset by mutableStateOf(0.dp)
    val tabs = listOf(
      FluidTabItem("Posta", "Posta", FluidIcons.Inbox),
      FluidTabItem("Raccolte", "Raccolte", FluidIcons.Layers),
      FluidTabItem("Chat", "Chat", FluidIcons.Forum),
    )
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        val nav = rememberFluidNavController()
        FluidNavHost(nav, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
          composable("zone") {
            FluidAdaptiveNavigation(
              items = tabs, selectedRoute = selected, onSelect = { selected = it.route },
              options = FluidAdaptiveNavigationOptions(
                primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
              ),
              modifier = Modifier.fillMaxSize(),
            ) { insets ->
              FluidTabPages(selected = selected, modifier = Modifier.fillMaxSize()) { zone ->
                // Una sorgente sempre pronta isola la scala di cattura dalla consegna del fondale
                // della lista. Il pannello e l'export sono quelli di FluidScreenBottomScrollEdge.
                val ink: DrawScope.() -> Unit = remember(zone) {
                  {
                    // La superficie logica è la stessa quando il canvas della cattura viene ridotto.
                    drawRect(Color.White, size = Size(1600f, 2600f))
                    if (zone == "Posta") for (x in 0 until 160 step 4) {
                      drawRect(Color.Black, topLeft = Offset(x.toFloat(), 0f), size = Size(2f, 2600f))
                    }
                  }
                }
                val canvas = rememberCanvasBackdrop(ink)
                val source = remember(canvas) { GlassBackdropState(canvas, null, 0.dp) }
                val exported = rememberGlassBackdrop()
                val extra = if (zone == "Posta") returnInset else 0.dp
                Box(Modifier.fillMaxSize().drawBehind(ink)) {
                  // La misura fa decidere subito al registro, anche se il banco tarda a
                  // consegnare la lettura delle risorse della finestra.
                  CompositionLocalProvider(LocalGlassFrontLayer provides true) {
                    key(extra) {
                      FluidScrollEdge(
                        backdrop = source, edge = FluidScrollEdgeSide.Bottom, height = insets.calculateBottomPadding() + extra,
                        modifier = Modifier.align(Alignment.BottomCenter), exports = exported,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
    settle(1600)
    val before = stripeContrast(edgeFrame())
    fun tapZone(zone: String) {
      compose.onNode(hasText(zone) and hasClickAction()).performTouchInput { down(center); up() }
      settle(1600)
      assertEquals(zone, selected)
    }
    tapZone("Raccolte")
    tapZone("Chat")
    val budget = FluidGlassResources.get(compose.activity).budget
    val limits = FluidMemoryLimits(
      processBytes = budget.usage().limitBytes,
      glassBytes = budget.usage(FluidMemoryCategory.GLASS).limitBytes,
      otherCacheBytes = budget.usage(FluidMemoryCategory.OTHER_CACHE).limitBytes,
      thumbnailBytes = budget.usage(FluidMemoryCategory.THUMBNAILS).limitBytes,
      viewerBytes = budget.usage(FluidMemoryCategory.VIEWER).limitBytes,
    )
    val refusalCount = budget.usage(FluidMemoryCategory.GLASS).refusals
    compose.runOnIdle {
      // Al rientro la striscia deve chiedere una nuova cattura, anche se la pagina è ancora viva.
      budget.updateLimits(limits.copy(glassBytes = 0))
      returnInset = 12.dp
    }
    try {
      tapZone("Posta")
      val first = stripeContrast(edgeFrame())
      settle(1600)
      val second = stripeContrast(edgeFrame())
      val captures = ShadowLog.getLogsForTag(frameTag).map { it.msg }
        .filter { "kind=scrollEdge " in it && "top=false" in it }
      val budgetEvents = ShadowLog.getLogsForTag(frameTag).map { it.msg }
        .filter { "kind=glassBudget" in it || "kind=glassAwaitReading" in it }
      println("M-140 contrasto linee prima=$before ritorno=$first fermo=$second")
      println("M-140 striscia: ${captures.takeLast(8).joinToString("\n")}")
      println("M-140 credito: ${budgetEvents.takeLast(10).joinToString("\n")}")
      println("M-140 budget: limite=${budget.usage(FluidMemoryCategory.GLASS).limitBytes} dinieghi=${budget.usage(FluidMemoryCategory.GLASS).refusals - refusalCount}")
      assertTrue("Il ritorno deve aver chiesto credito per una nuova cattura", budget.usage(FluidMemoryCategory.GLASS).refusals > refusalCount)
      assertTrue("Il pattern fine deve essere visibile prima del cambio: $before", before > 30f)
      assertTrue("M-140: contrasto nella fascia fuori dalla pillola: $before -> $first / $second",
        minOf(first, second) >= before * .90f)
    } finally {
      compose.runOnIdle { budget.updateLimits(limits) }
    }
  }

  @Test
  @Config(qualifiers = "it-w411dp-h830dp-420dpi")
  fun m141_verticalSwipeAtTwoHundredPercentScrollsWithoutPickingAnAccount() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    var picked: String? = null
    val settings = "Impostazioni"
    val actions = listOf(
      FluidContextAction("Account Pampa", subtitle = "Con Pampa Store condividi tema, vetro e icona. Tocca per installarlo",
        leading = FluidContextLeading.Icon(FluidIcons.Person)) { picked = "Account Pampa" },
      FluidContextAction("Tutti gli account", selected = true, startsSection = true, leading = FluidContextLeading.Icon(FluidIcons.Inbox)) {
        picked = "Tutti gli account"
      },
      FluidContextAction("Casella di prova account-0", subtitle = "Collegato", leading = FluidContextLeading.Dot(Color.Blue)) {
        picked = "Casella di prova account-0"
      },
      FluidContextAction("Casella di prova account-1", subtitle = "Collegato", leading = FluidContextLeading.Dot(Color.Red)) {
        picked = "Casella di prova account-1"
      },
      FluidContextAction("Aggiungi account", Icons.Rounded.Add, startsSection = true) { picked = "Aggiungi account" },
      FluidContextAction("Gestisci account", Icons.Rounded.ManageAccounts) { picked = "Gestisci account" },
      FluidContextAction("Informazioni", Icons.Rounded.Info) { picked = "Informazioni" },
      FluidContextAction("Statistiche", Icons.Rounded.BarChart, enabled = false, startsSection = true, subtitle = "Arriva presto") {},
      FluidContextAction(settings, Icons.Rounded.Settings) { picked = settings },
    )
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false, textScale = 2f)) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidScreen(title = "Posta in arrivo", toolbar = {
              item(
                id = "avatar", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing,
                menu = { FluidMenuActions { actions } }, opensOn = FluidMenuOpensOn.Tap,
              ) { Box(Modifier.size(32.dp).background(Color.Gray, CircleShape)) }
            }) {}
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.onNodeWithContentDescription("Account").performTouchInput { down(center); up() }
    settle(1500)
    val panel = compose.onNode(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))
    val bounds = panel.fetchSemanticsNode().boundsInWindow
    assertTrue(bounds.top >= 0f && bounds.bottom <= compose.activity.window.decorView.height)
    assertEquals("Ultima voce oltre il ritaglio", 0f, menuRow(settings).height, .5f)
    val target = menuRow("Casella di prova account-0").center.y - bounds.top
    panel.performTouchInput { swipe(Offset(centerX, height * .83f), Offset(centerX, target), 400) }
    settle(400)
    assertNull("M-141: il rilascio del trascinamento ha attivato una voce", picked)
    assertTrue("L'ultima voce deve entrare nella zona visibile", menuRow(settings).height > 0f)
    val settingsCenter = menuRow(settings).center
    compose.onRoot().performTouchInput { down(settingsCenter); up() }
    settle(400)
    assertEquals(settings, picked)
  }

  @Test
  @Config(qualifiers = "it-w1280dp-h800dp-land-mdpi")
  fun m138_sustainedPressOfMiddleInboxRowKeepsBothCardEdgesClean() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize().background(Color(0xff171822)), contentPadding = PaddingValues(horizontal = 216.dp)) {
              fluidGroupedItems(count = 8, key = { it }) { index ->
                FluidListRow(
                  title = "Messaggio $index", subtitle = "Anteprima", onClick = {},
                  modifier = Modifier.fluidSwipeActions(
                    state = rememberFluidSwipeState(),
                    startAction = FluidSwipeAction("Archivia", FluidIcons.Inbox, Color.Blue) {},
                    shape = segmentShape, fill = rowFill, accessibilityActions = false,
                  ),
                  contextActions = { listOf(FluidContextAction("Archivia") {}) },
                )
              }
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    settle(240)
    val row = compose.onNodeWithText("Messaggio 1").fetchSemanticsNode().boundsInRoot
    val rest = bitmap()
    compose.onRoot().performTouchInput { down(row.center) }
    settle(320)
    val pressed = bitmap()
    compose.onRoot().performTouchInput { up() }
    val y = row.center.y.toInt()
    val left = row.left.toInt()
    val right = row.right.toInt()
    val inRow = changed(rest, pressed, left + 4, left + 12, y)
    val leftSpill = changed(rest, pressed, left - 8, left, y)
    val rightSpill = changed(rest, pressed, right, right + 8, y)
    println("M-138 pixel variati interno=$inRow sinistra=$leftSpill destra=$rightSpill")
    assertTrue("La tinta pre-menu deve essere accesa nella riga", inRow > 0)
    assertEquals("M-138: pixel modificati oltre i bordi della riga", 0, leftSpill + rightSpill)
  }

  private fun menuRow(label: String): Rect =
    compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun settle(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun bitmap(): Bitmap {
    val window = compose.activity.window
    val content = window.findViewById<View>(android.R.id.content)
    val offset = IntArray(2)
    content.getLocationInWindow(offset)
    val bounds = android.graphics.Rect(offset[0], offset[1], offset[0] + content.width, offset[1] + content.height)
    val bitmap = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      PixelCopy.request(window, bounds, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun edgeFrame(): Bitmap = compose.runOnUiThread {
    val view = compose.activity.window.decorView
    val frame = RenderNode("F8p152")
    frame.setPosition(0, 0, view.width, view.height)
    val canvas = frame.beginRecording()
    try {
      view.draw(canvas)
    } finally {
      frame.endRecording()
    }
    val render = HardwareRenderer::class.java.getDeclaredMethod(
      "createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
    )
    try {
      val image = render.invoke(null, frame, frame.width, frame.height) as Bitmap
      checkNotNull(image.copy(Bitmap.Config.ARGB_8888, false))
    } finally {
      frame.discardDisplayList()
    }
  }

  private fun stripeContrast(image: Bitmap): Float {
    val y = image.height - (106 * compose.density.density).toInt()
    val x = (20 * compose.density.density).toInt()
    return (y - 5..y + 5).flatMap { row -> (x until x + 80).map { col ->
      abs(AndroidColor.red(image.getPixel(col, row)) - AndroidColor.red(image.getPixel(col + 2, row)))
    } }.average().toFloat()
  }

  private fun changed(rest: Bitmap, pressed: Bitmap, fromX: Int, toX: Int, y: Int): Int =
    (y - 4..y + 4).sumOf { row ->
      (fromX until toX).count { x -> rest.getPixel(x, row) != pressed.getPixel(x, row) }
    }
}
