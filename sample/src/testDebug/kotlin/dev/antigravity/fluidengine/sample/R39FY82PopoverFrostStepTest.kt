@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidCompactAdaptation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsState
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsLiquidSurface
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassDrawInputs
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import java.util.Locale
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * R39 · FY-82 · **Aprendo un pop-up la sfocatura non scatta.**
 *
 * Un pop-up vero (`FluidGlassModalPortal` · `Popover`, dal rettangolo di un tasto o da una `FluidTransitionSource`),
 * aperto col dito come in un'app, a 60 Hz: in ogni fotogramma si legge il raggio che la finestra manda al filtro
 * ([FrostProbe]) e fra un fotogramma e il dopo non cambia di più di [MaxStepDp]. Prima le molle dell'apertura passavano
 * l'1 a circa 100 ms dalla partenza, il pannello si diceva arrivato e il raggio faceva 8,8 → 16,3 dp in un fotogramma.
 *
 * Le scene: origine e sorgente, chiaro e scuro, sopra un testo e sopra copertine colorate. I gesti: apertura e chiusura,
 * chiusura a metà apertura, riapertura a metà chiusura, Indietro predittivo annullato e poi chiusura. Ogni prova controlla
 * anche che il pannello fermo tenga la smerigliatura piena, quella che non lascia leggere la pagina sotto.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi", application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class, FrostProbe::class],
)
class R39FY82PopoverFrostStepTest(private val scene: String) {
  companion object {
    /** Il passo più grande ammesso in un fotogramma, in dp. Il cammino normale ne fa al più 1,6. */
    private const val MaxStepDp = 3f

    /** La smerigliatura del pannello fermo (16,5 dp): sotto questa le parole della pagina tornano a leggersi. */
    private const val RestBlurDp = 16f

    @JvmStatic
    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    fun scenes(): List<String> =
      listOf("origine", "sorgente").flatMap { from ->
        listOf("chiaro", "scuro").flatMap { theme -> listOf("testo", "copertine").map { "$from $theme $it" } }
      }
  }

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val fromSource = "sorgente" in scene
  private val dark = "scuro" in scene
  private val covers = "copertine" in scene
  private var open by mutableStateOf(false)
  private var warmUpWas = true
  private var smallBodies = emptyList<String>()

  private var frame = 0
  private var shown: FrostProbe.Reading? = null
  private var previous: FrostProbe.Reading? = null
  private var worst = 0f
  private var worstText = ""
  private var drawn = 0

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    smallBodies = R39MG24MorphMenuBench.installSmallBodies()
    compose.mainClock.autoAdvance = false
    FrostProbe.nanos = 0L
    FrostProbe.readings.clear()
    FrostProbe.on = true
    compose.setContent { Scene() }
    step(40)
  }

  @After fun stop() {
    FrostProbe.on = false
    FrostProbe.readings.clear()
    R39MG24MorphMenuBench.removeSmallBodies(smallBodies)
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

  @Test fun apreEChiude() {
    tapAnchor(); step(45); assertFullFrost()
    tapOutside(); step(45); assertGone()
    assertSmooth("apre e chiude")
  }

  @Test fun chiusoAMetaApertura() {
    for (frames in listOf(4, 6, 10, 16)) {
      tapAnchor(); step(frames)
      tapOutside(); step(60); assertGone()
    }
    assertSmooth("chiuso a metà apertura")
  }

  @Test fun riapertoAMetaChiusura() {
    tapAnchor(); step(45); assertFullFrost()
    for (frames in listOf(3, 7, 10)) {
      tapOutside(); step(frames)
      tapAnchor(); step(45); assertFullFrost()
    }
    tapOutside(); step(60); assertGone()
    assertSmooth("riaperto a metà chiusura")
  }

  @Test fun indietroAnnullatoEPoiChiude() {
    tapAnchor(); step(45); assertFullFrost()
    val back = compose.activity.onBackPressedDispatcher
    fun event(at: Float) = BackEventCompat(at * 200f, 300f, at, BackEventCompat.EDGE_LEFT)
    compose.runOnUiThread { back.dispatchOnBackStarted(event(0f)) }
    for (i in 1..10) { compose.runOnUiThread { back.dispatchOnBackProgressed(event(i * 0.06f)) }; step(1) }
    compose.runOnUiThread { back.dispatchOnBackCancelled() }
    step(45); assertFullFrost()
    compose.runOnUiThread { back.onBackPressed() }; step(60); assertGone()
    // E col pannello ancora in arrivo: il gesto parte prima che le molle si posino.
    tapAnchor(); step(6)
    compose.runOnUiThread { back.dispatchOnBackStarted(event(0f)) }
    for (i in 1..6) { compose.runOnUiThread { back.dispatchOnBackProgressed(event(i * 0.1f)) }; step(1) }
    compose.runOnUiThread { back.dispatchOnBackCancelled() }
    step(45); assertFullFrost()
    compose.runOnUiThread { back.onBackPressed() }; step(60); assertGone()
    assertSmooth("Indietro annullato")
  }

  // --- La misura ---------------------------------------------------------------------------------------------------

  private fun step(frames: Int) = repeat(frames) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    FrostProbe.nanos = compose.mainClock.currentTime * 1_000_000L
    FrostProbe.readings.clear()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    draw()
    frame++
    val now = FrostProbe.readings.lastOrNull() ?: run { previous = null; return@repeat }
    drawn++
    // Anche se la superficie è stata rifatta: a schermo il pannello è lo stesso.
    val before = previous
    if (before != null && abs(now.blurDp - before.blurDp) > abs(worst)) {
      worst = now.blurDp - before.blurDp
      worstText = "fotogramma %d: %.2f → %.2f dp, peso %.3f → %.3f, progresso %.4f → %.4f".format(
        Locale.ROOT, frame, before.blurDp, now.blurDp, before.weight, now.weight, before.progress, now.progress,
      )
    }
    shown = now
    previous = now
  }

  /** Robolectric disegna la finestra solo per una cattura: qui si registra il disegno, senza calcolarne i pixel. */
  private fun draw() = compose.runOnUiThread {
    val view = compose.activity.window.decorView
    val node = RenderNode("prova").apply { setPosition(0, 0, view.width, view.height) }
    try { view.draw(node.beginRecording()) } finally { node.endRecording() }
  }

  private fun assertFullFrost() {
    val now = shown
    assertTrue("$scene: il pop-up non ha disegnato il suo vetro", now != null)
    assertEquals("$scene: a pannello fermo il viaggio è finito", 1f, now!!.progress, 0f)
    assertTrue("$scene: a pannello fermo la smerigliatura è piena (${now.blurDp} dp)", now.blurDp >= RestBlurDp)
  }

  private fun assertGone() {
    compose.onNodeWithTag("pannello").assertDoesNotExist()
  }

  private fun assertSmooth(gesture: String) {
    val line = "%s · %s · passo più grande %.2f dp · %s · %d fotogrammi col vetro".format(Locale.ROOT, scene, gesture, worst, worstText, drawn)
    File("build/reports/r39-fy82").apply { mkdirs() }.resolve("popover.txt").appendText(line + "\n")
    assertTrue("$scene, $gesture: la misura non ha visto il viaggio ($drawn fotogrammi)", drawn >= 20)
    assertTrue("$scene, $gesture: la sfocatura scatta di $worst dp in un fotogramma ($worstText)", abs(worst) <= MaxStepDp)
  }

  // --- La scena ----------------------------------------------------------------------------------------------------

  private fun tap(at: Offset) {
    compose.onAllNodes(isRoot())[0].performTouchInput { down(at) }
    step(2)
    compose.onAllNodes(isRoot())[0].performTouchInput { up() }
  }

  private fun tapAnchor() = tap(compose.onNodeWithTag("ancora").fetchSemanticsNode().boundsInRoot.center)

  private fun tapOutside() = tap(Offset(650f, 1230f))

  @Composable private fun Scene() {
    FluidTheme(
      settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) },
    ) {
      val modals = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      var origin by remember { mutableStateOf<Rect?>(null) }
      val namespace = rememberFluidGlassNamespace()
      val source = remember(namespace) { FluidTransitionSource("capsula", namespace) }
      CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
        Box(Modifier.fillMaxSize()) {
          // Il fondale prima dello sfondo: se no lo sfondo resta fuori dalla cattura.
          Column(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(if (dark) Color(0xFF101014) else Color.White)) {
            if (covers) {
              repeat(16) { row -> Row { repeat(9) { Box(Modifier.size(40.dp).background(Covers[(row * 3 + it * 2) % Covers.size])) } } }
            } else {
              repeat(26) { Text("Riga $it · il testo della pagina sotto il pop-up", color = if (dark) Color.White else Color.Black, fontSize = 15.sp, maxLines = 1) }
            }
          }
          Box(Modifier.padding(start = 20.dp, top = 30.dp)) {
            if (fromSource) {
              Box(
                Modifier.size(140.dp, 44.dp)
                  .fluidTransitionSource("capsula", namespace, FluidCapsuleShape)
                  .background(Color(0xFF6080C0), FluidCapsuleShape)
                  .clickable { open = true }
                  .testTag("ancora"),
              )
            } else {
              FluidButton(text = "Promemoria", onClick = { open = true }, modifier = Modifier.fluidExpandOrigin { origin = it }.testTag("ancora"))
            }
          }
          if (fromSource) {
            FluidGlassModalPortal(
              visible = open, onDismissRequest = { open = false }, source = source,
              presentation = FluidGlassModalPresentation.Popover, compactAdaptation = FluidCompactAdaptation.Popover, paneTitle = "Promemoria",
            ) { Pane() }
          } else {
            FluidGlassModalPortal(
              visible = open, onDismissRequest = { open = false }, origin = { origin },
              presentation = FluidGlassModalPresentation.Popover, paneTitle = "Promemoria",
            ) { Pane() }
          }
          FluidGlassModalHost(modals, backdrop)
        }
      }
    }
  }

  @Composable private fun Pane() = Column(Modifier.fillMaxWidth().padding(18.dp).testTag("pannello")) {
    repeat(5) { Text("Voce $it del pannello", modifier = Modifier.padding(vertical = 10.dp)) }
  }
}

private val Covers = listOf(
  Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFFFDD835), Color(0xFF43A047), Color(0xFF101010), Color(0xFFF5F5F5), Color(0xFF8E24AA),
)

/**
 * Legge che cosa la finestra del pop-up manda al filtro, a ogni disegno, e mette il cammino del vetro sull'orologio della
 * prova: in Robolectric `System.nanoTime` è quello vero del PC, e il passo dipenderebbe da quanto è carica la macchina.
 */
@Implements(value = PhysicsLiquidSurface::class, isInAndroidSdk = false)
internal class FrostProbe {
  class Reading(val surface: Int, val blurDp: Float, val weight: Float, val progress: Float)

  companion object {
    var on = false
    var nanos = 0L
    val readings = mutableListOf<Reading>()
  }

  @RealObject private lateinit var real: PhysicsLiquidSurface

  @Implementation
  protected fun fill(scale: Float, nested: Boolean): Boolean {
    if (on) ReflectionHelpers.setField(real, "clock", { nanos })
    val drawn: Boolean = Shadow.directlyOn(
      real, PhysicsLiquidSurface::class.java, "fill",
      ClassParameter.from(Float::class.javaPrimitiveType, scale), ClassParameter.from(Boolean::class.javaPrimitiveType, nested),
    )
    if (on && drawn && ReflectionHelpers.getField<GlassRole>(real, "role") == GlassRole.Modal) {
      val inputs = ReflectionHelpers.getField<GlassDrawInputs>(real, "inputs")
      val density = ReflectionHelpers.getField<Float>(real, "screenDensity")
      val state = ReflectionHelpers.getField<FluidPhysicsState>(real, "state")
      readings += Reading(System.identityHashCode(real), inputs.blurPx / (scale * density), real.largeVeilShown, state.externalDriveNow()?.progress ?: Float.NaN)
    }
    return drawn
  }
}
