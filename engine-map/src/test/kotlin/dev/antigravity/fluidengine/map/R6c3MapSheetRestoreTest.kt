package dev.antigravity.fluidengine.map

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R6-C3 (review R6 W3, Sol 1) · Il foglio sopra la mappa dopo la ricreazione dell'attività. Il foglio torna al detent in
 * cui l'aveva lasciato (M1b); la mappa deve saperlo **dal primo fotogramma**: l'attribuzione, i comandi e l'area che i
 * comandi centrano stanno sopra il foglio a metà, non sopra il foglio basso (96 dp) per cui la mappa si era ricreata.
 *
 * Il detent dell'app sta in un `remember`, come nel sample fino alla R6-C3: la ricreazione lo azzera, e la mappa deve
 * sapere lo stesso dove sta davvero il foglio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R6c3MapSheetRestoreTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val engine = FluidSketchMapEngine()
  private val signoria = FluidGeoPoint(43.76956, 11.25581)

  /** Il detent che l'app chiede (un luogo scelto): la prova lo scrive, l'app lo copia nel suo `remember`. */
  private val request = mutableStateOf<FluidSheetDetent?>(null)
  private var mapState: FluidMapState? = null
  private var appDetent: FluidSheetDetent? = null

  private val content: @Composable () -> Unit = {
    FluidTheme(EngineSettings()) {
      CompositionLocalProvider(
        LocalFluidMotionPolicy provides FluidMotionPolicy.Default,
        LocalFluidMapEngine provides engine,
      ) {
        val state = rememberFluidMapState(FluidMapCamera(signoria, 14.0))
        SideEffect { mapState = state }
        var detent by remember { mutableStateOf<FluidSheetDetent?>(null) }
        SideEffect { appDetent = detent }
        val wanted = request.value
        LaunchedEffect(wanted) { if (wanted != null) detent = wanted }
        val backdrop = rememberGlassBackdrop()
        FluidMapGlassHost(backdrop) {
          FluidMap(state = state, modifier = Modifier.fillMaxSize(), backdrop = backdrop)
          FluidMapSheet(
            mapState = state,
            selectedDetent = detent,
            onSelectedDetentChange = { detent = it },
            paneTitle = "Luoghi",
          ) {
            Text("I luoghi", Modifier.fillMaxWidth().height(300.dp))
          }
        }
      }
    }
  }

  private fun frame(ms: Long = 16) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Snapshot.sendApplyNotifications()
  }

  private fun frames(ms: Long) = repeat(((ms + 15) / 16).toInt()) { frame() }

  /** Il riquadro del foglio (il suo nome per TalkBack), con la traslazione dello strato; null fuori scena. */
  private fun pane(): Rect? = compose.onAllNodes(
    SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Luoghi"), useUnmergedTree = true,
  ).fetchSemanticsNodes().firstOrNull()?.let { node ->
    val c = node.layoutInfo.coordinates
    val p = c.localToRoot(Offset.Zero)
    Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
  }

  private fun bounds(tag: String): Rect? = compose.onAllNodes(
    SemanticsMatcher.expectValue(SemanticsProperties.TestTag, tag), useUnmergedTree = true,
  ).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

  @Test fun `dopo la ricreazione col foglio a meta crediti comandi e centro restano sopra il foglio`() {
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    frames(1_200)
    compose.runOnUiThread { request.value = FluidSheetDetent.Medium }
    frames(1_500)
    val density = compose.activity.resources.displayMetrics.density
    val window = compose.activity.window.decorView.height.toFloat()
    val medium = pane() ?: error("il foglio non c'è")
    assertEquals("prima: il foglio è a metà (52% della finestra)", 0.52f * window, medium.height, 3f)
    assertEquals("prima: la mappa sa quanto la copre il foglio", medium.height / density, mapState!!.bottomObscured.value, 1.5f)
    // L'app non lo chiede più: dopo la ricreazione il suo `remember` riparte vuoto (il sample fino alla R6-C3).
    request.value = null
    compose.activityRule.scenario.recreate()
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    class Row(val sheet: Rect?, val obscured: Float, val credits: Rect?, val controls: Rect?, val app: FluidSheetDetent?)
    val rows = (1..8).map {
      frame()
      Row(pane(), mapState?.bottomObscured?.value ?: Float.NaN, bounds(FluidMapTags.Attribution), bounds(FluidMapTags.Controls), appDetent)
    }
    val table = rows.mapIndexed { i, r ->
      "f%d  foglio cima %s alto %s  mappa coperta %.1f dp  crediti fondo %s  comandi fondo %s  app %s".format(
        Locale.ROOT, i + 1, r.sheet?.top, r.sheet?.height, r.obscured, r.credits?.bottom, r.controls?.bottom, r.app,
      )
    }.joinToString("\n")
    println("R6-C3 · la mappa dopo la ricreazione (foglio a metà ${medium.top}, alto ${medium.height}):\n$table\napp: $appDetent")
    val slack = 2f * density
    for ((i, r) in rows.withIndex()) {
      val sheet = r.sheet ?: error("f${i + 1}: il foglio non c'è\n$table")
      assertTrue("f${i + 1}: il foglio è tornato a metà (M1b)\n$table", abs(sheet.height - medium.height) <= 2f)
      // Prima: 96 dp, il foglio basso, finché il foglio non cambiava di nuovo altezza (il centro dei comandi sotto il foglio).
      assertEquals("f${i + 1}: la mappa sa che il foglio è a metà\n$table", sheet.height / density, r.obscured, 1.5f)
      val credits = r.credits ?: error("f${i + 1}: niente attribuzione\n$table")
      assertTrue("f${i + 1}: l'attribuzione è sopra il foglio\n$table", credits.bottom <= sheet.top + slack)
      val controls = r.controls ?: error("f${i + 1}: niente comandi\n$table")
      assertTrue("f${i + 1}: i comandi sono sopra il foglio\n$table", controls.bottom <= sheet.top + slack)
    }
    // L'avviso all'app (`onSelectedDetentChange` dopo il ripristino) qui non arriva, mentre col foglio semplice sì
    // (`R6c3SheetRestTest`): da capire (rapporto R6-C3). La mappa non ne ha bisogno: il suo detent è salvato.
    frames(500)
    println("R6-C3 · l'app dopo mezzo secondo: $appDetent")
  }
}
