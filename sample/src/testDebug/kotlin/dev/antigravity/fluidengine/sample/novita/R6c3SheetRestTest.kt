package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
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
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R6-C3 (review R6 W3, Sol 3) · Il detent di riposo di un foglio dopo una ricreazione **con cambio d'orientamento**. M1b
 * lo salvava come posizione nell'elenco dei detent ordinati per altezza: ruotando, `Medium` (52% della finestra) e
 * `Height(200.dp)` si sorpassano, e la stessa posizione è un altro detent. Il foglio deve tornare al detent di prima, e se
 * il detent di prima non c'è più alla scelta di serie.
 *
 * La rotazione è una ricreazione vera con le qualificazioni nuove (`RuntimeEnvironment.setQualifiers`), come la rotazione
 * di un'app che non tiene da sé i cambi di configurazione. Il detent dell'app sta in un `remember`, che la ricreazione
 * azzera: decide il foglio.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-xhdpi")
class R6c3SheetRestTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val request = mutableStateOf<FluidSheetDetent?>(null)
  private val declared = mutableStateOf<Set<FluidSheetDetent>>(emptySet())
  private var appDetent: FluidSheetDetent? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun frame(ms: Long = 16) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Snapshot.sendApplyNotifications()
  }

  private fun frames(ms: Long) = repeat(((ms + 15) / 16).toInt()) { frame() }

  private val content: @Composable () -> Unit = {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
          var detent by remember { mutableStateOf<FluidSheetDetent?>(null) }
          SideEffect { appDetent = detent }
          val wanted = request.value
          LaunchedEffect(wanted) { if (wanted != null) detent = wanted }
          FluidGlassSheet(
            visible = true,
            onDismissRequest = {},
            detents = declared.value,
            selectedDetent = detent,
            onSelectedDetentChange = { detent = it },
            paneTitle = "Ruota",
          ) {
            Text("Il foglio piccolo di Presentazioni", Modifier.fillMaxWidth().height(120.dp))
          }
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  /** Il riquadro del foglio, con la traslazione dello strato; null fuori scena. */
  private fun pane(): Rect? = compose.onAllNodes(
    SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Ruota"), useUnmergedTree = true,
  ).fetchSemanticsNodes().firstOrNull()?.let { node ->
    val c = node.layoutInfo.coordinates
    val p = c.localToRoot(Offset.Zero)
    Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
  }

  private fun windowHeight(): Float = compose.activity.window.decorView.height.toFloat()

  private fun density(): Float = compose.activity.resources.displayMetrics.density

  /**
   * Apre il foglio con [before], lo porta a [chosen] come un'app che sceglie (un tocco), ruota a [rotated] e
   * dichiara [after]: l'altezza del foglio nei primi fotogrammi dopo la rotazione, in pixel.
   */
  private fun rotate(
    before: Set<FluidSheetDetent>,
    chosen: FluidSheetDetent,
    rotated: String,
    after: Set<FluidSheetDetent> = before,
  ): Pair<Float, List<Float>> {
    declared.value = before
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    frames(800)
    compose.runOnUiThread { request.value = chosen }
    frames(1_500)
    val rest = pane() ?: error("il foglio non c'è")
    // L'app non lo chiede più, e il suo `remember` dopo la ricreazione riparte vuoto.
    request.value = null
    RuntimeEnvironment.setQualifiers(rotated)
    compose.activityRule.scenario.recreate()
    // Dopo la ricreazione, non prima: un elenco nuovo nell'attività vecchia cambierebbe il detent prima del salvataggio.
    declared.value = after
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    val heights = (1..6).map { frame(); pane()?.height ?: Float.NaN }
    frames(1_000)
    return rest.height to heights + listOf(pane()?.height ?: Float.NaN)
  }

  @Test fun `ruotando in orizzontale il foglio a meta resta a meta anche se passa sotto i 200 dp`() {
    val (before, after) = rotate(
      before = setOf(FluidSheetDetent.Height(200.dp), FluidSheetDetent.Medium, FluidSheetDetent.Large),
      chosen = FluidSheetDetent.Medium,
      rotated = "w800dp-h360dp-xhdpi",
    )
    val window = windowHeight()
    val medium = 0.52f * window
    val fixed = 200f * density()
    println("R6-C3 · verticale → orizzontale: a metà prima $before px; dopo ${after.joinToString()} (metà $medium, 200 dp $fixed, finestra $window)")
    assertTrue("la finestra è ruotata: $window", window < 400f * density())
    assertEquals("prima il foglio è a metà", 0.52f * 800f * density(), before, 3f)
    // Prima (M1b): l'indice 1 dell'elenco nuovo, 187 < 200, cioè `Height(200.dp)`: 400 px invece di 374.
    assertTrue("dopo la rotazione il foglio è ancora a metà ($medium px): ${after.joinToString()}",
      after.all { abs(it - medium) <= 2f })
    assertEquals("e l'app lo sa", FluidSheetDetent.Medium, appDetent)
  }

  @Test @Config(sdk = [35], qualifiers = "w800dp-h360dp-xhdpi")
  fun `ruotando in verticale il foglio da 200 dp resta a 200 dp anche se meta lo sorpassa`() {
    val (before, after) = rotate(
      before = setOf(FluidSheetDetent.Height(200.dp), FluidSheetDetent.Medium, FluidSheetDetent.Large),
      chosen = FluidSheetDetent.Height(200.dp),
      rotated = "w400dp-h800dp-xhdpi",
    )
    val fixed = 200f * density()
    println("R6-C3 · orizzontale → verticale: a 200 dp prima $before px; dopo ${after.joinToString()} (200 dp $fixed)")
    assertEquals("prima il foglio è a 200 dp", fixed, before, 2f)
    // Prima (M1b): l'indice 1 dell'elenco nuovo, cioè `Medium` (416 dp).
    assertTrue("dopo la rotazione il foglio è ancora a 200 dp ($fixed px): ${after.joinToString()}",
      after.all { abs(it - fixed) <= 2f })
  }

  @Test fun `un detent che dopo la ricreazione non c'e' piu' lascia il foglio alla scelta di serie`() {
    val (before, after) = rotate(
      before = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large),
      chosen = FluidSheetDetent.Large,
      rotated = "w800dp-h360dp-xhdpi",
      // In orizzontale l'app non offre più la cima: il più basso, `Medium` (187 dp contro 200), è la scelta di serie.
      after = setOf(FluidSheetDetent.Height(200.dp), FluidSheetDetent.Medium),
    )
    val window = windowHeight()
    val lowest = 0.52f * window
    println("R6-C3 · detent sparito: in cima prima $before px; dopo ${after.joinToString()} (il più basso $lowest)")
    // Prima (M1b): l'indice 1 dell'elenco nuovo, `Height(200.dp)` (400 px), un detent che nessuno aveva scelto.
    assertTrue("dopo la ricreazione il foglio è al più basso ($lowest px): ${after.joinToString()}",
      after.all { abs(it - lowest) <= 2f })
  }
}
