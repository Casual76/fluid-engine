package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidMediaPreset
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidMediaSession
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import java.time.Duration
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import kotlin.math.hypot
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
 * F8.60 · La richiesta E-42 di Pampa Archive: nella scheda audio di `FluidMediaPreset` il tasto Play al centro si vedeva
 * come un cerchio di vetro vuoto. Qui la scheda com'era sul Tab S9: tema chiaro, nessuna copertina, una sessione ferma
 * che non sa la durata e non salta (`playing = false`, `durationMillis = null`, `canSeek = false`). Il vetro è quello vero
 * (verdetti degli shader accettati, salvo quelli a otto lastre). Si guarda il tasto due volte: il nome che legge
 * TalkBack, e i pixel del glifo contro il disco.
 *
 * In Robolectric la sonda adattiva del vetro non legge niente da sola, e il tasto della base si vede: il difetto del
 * tablet non si riproduce così. La seconda prova fa leggere alla sonda un fondo nero (il lettore di prova di
 * [FluidGlassProbeDiagnostics]), cioè una lettura che non è il pannello chiaro su cui il tasto sta: sulla base il tasto
 * la segue (il glifo diventa chiaro sul disco chiaro), con F8.60 resta del pannello.
 */
// F8.70: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w752dp-h1204dp-xhdpi")
class F8p60AudioPlayButtonTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun start() {
    FluidGlassDiagnostics.resetForTesting()
    // Il vetro nuovo; le lastre a otto (Fluid-physics, i gruppi) restano al vetro di prima: il compilatore AGSL di
    // Robolectric le rifiuta («program is too large»), come in M1c2ViewerShareGlassTest.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true,
      refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"))
  }

  @After
  fun stop() {
    FluidGlassDiagnostics.enabled = false
    FluidGlassDiagnostics.warmUpEnabled = true
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

  private fun frame() {
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  /** La sessione dell'archivio prima del primo Play: ferma, senza durata, senza salti. */
  private class StillSession : FluidMediaSession {
    override var playing: Boolean by mutableStateOf(false)
    override var positionMillis: Long by mutableLongStateOf(0L)
    override var durationMillis: Long? by mutableStateOf(null)
    override val canSeek: Boolean = false
    override fun play() { playing = true }
    override fun pause() { playing = false }
    override fun seekTo(positionMillis: Long) = Unit
  }

  @Composable
  private fun Viewer(file: FluidViewerContent) {
    FluidTheme(settings = EngineSettings()) {
      FluidFileViewer(1, content = { file }, onBack = {}, renderContent = { content, visible ->
        if (content is FluidViewerContent.Media) FluidMediaPreset(content, visible)
      })
    }
  }

  /** Il tasto di trasporto: il nodo che si tocca, con il nome che legge TalkBack. */
  private fun button(name: String): SemanticsNodeInteraction =
    compose.onNode(hasContentDescription(name) and hasClickAction())

  @Test
  fun thePlayButtonShowsItsGlyphAndSaysItsName() {
    val session = StillSession()
    compose.setContent { Viewer(FluidViewerContent.Media(session)) }
    compose.waitForIdle()

    val play = button("Riproduci")
    play.assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    assertGlyph(play.fetchSemanticsNode().boundsInWindow, "Riproduci")

    play.performClick()
    compose.waitForIdle()
    val pause = button("Pausa")
    pause.assertIsDisplayed()
    assertGlyph(pause.fetchSemanticsNode().boundsInWindow, "Pausa")
    assertEquals(true, session.playing)
  }

  @Test
  fun theGlyphFollowsThePanelNotWhatTheProbeReads() {
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.warmUpEnabled = false
    // La sonda legge nero dappertutto: sotto la lente c'è invece il pannello chiaro del lettore.
    FluidGlassProbeDiagnostics.readerForTesting = { Color.Black }
    compose.mainClock.autoAdvance = false
    val session = StillSession()
    compose.setContent { Viewer(FluidViewerContent.Media(session)) }
    repeat(200) { frame() }
    val play = button("Riproduci")
    play.assertIsDisplayed()
    val glyph = assertGlyph(play.fetchSemanticsNode().boundsInWindow, "Riproduci (sonda sul nero)")
    assertTrue("il disco del tasto ha seguito la sonda: luma ${glyph.disc}, il pannello è chiaro", glyph.disc > 0.6f)
    assertTrue("il glifo ha seguito la sonda: ${glyph.darker} pixel più scuri del disco su ${glyph.pixels}",
      glyph.darker >= 150)
  }

  /** Il disco e il glifo misurati: [pixels] staccati dal disco, [darker] quelli più scuri di lui. */
  private class Glyph(val disc: Float, val pixels: Int, val darker: Int)

  /**
   * Il glifo del tasto in [bounds]: i pixel del quadrato dell'icona (30 dp) che si staccano dal disco di vetro intorno
   * (la mediana di un anello fra l'icona e il bordo). Un triangolo di Play da 30 dp ne ha alcune centinaia a xhdpi; un
   * glifo bianco su un disco chiaro quasi nessuno.
   */
  private fun assertGlyph(bounds: Rect, name: String): Glyph {
    val activity = compose.activity
    val window = activity.window
    val view = window.decorView
    val node = android.graphics.RenderNode("F8.60")
    node.setPosition(0, 0, view.width, view.height)
    val canvas = node.beginRecording()
    try { view.draw(canvas) } finally { node.endRecording() }
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)

    val density = activity.resources.displayMetrics.density
    val cx = bounds.center.x
    val cy = bounds.center.y
    fun luma(x: Int, y: Int): Float {
      val c = image.getPixel(x.coerceIn(0, image.width - 1), y.coerceIn(0, image.height - 1))
      return (0.2126f * android.graphics.Color.red(c) + 0.7152f * android.graphics.Color.green(c) +
        0.0722f * android.graphics.Color.blue(c)) / 255f
    }
    // Il disco: l'anello fra 22 e 30 dp dal centro (il vetro è di 68 dp, l'icona di 30).
    val ring = ArrayList<Float>()
    val outer = (30 * density).toInt()
    for (dy in -outer..outer) for (dx in -outer..outer) {
      val r = hypot(dx.toFloat(), dy.toFloat()) / density
      if (r in 22f..30f) ring += luma((cx + dx).toInt(), (cy + dy).toInt())
    }
    ring.sort()
    val disc = ring[ring.size / 2]
    val half = (15 * density).toInt()
    var glyph = 0
    var darker = 0
    for (dy in -half..half) for (dx in -half..half) {
      val l = luma((cx + dx).toInt(), (cy + dy).toInt())
      if (abs(l - disc) > 0.3f) {
        glyph++
        if (l < disc) darker++
      }
    }
    println("F8.60 · tasto «$name»: disco luma $disc, pixel del glifo $glyph ($darker più scuri), densità $density")
    assertTrue("il tasto «$name» non ha il glifo: $glyph pixel staccati dal disco (luma $disc)", glyph >= 150)
    return Glyph(disc, glyph, darker)
  }
}
