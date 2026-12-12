package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * P-71 · Il raggio facoltativo del popover sui pixel veri (Robolectric + PixelCopy):
 * - **di serie** (senza `popoverRadius`) e con il raggio di serie scritto (22 dp) i fotogrammi di apertura, posa e
 *   chiusura sono identici al pixel, con gli stessi nodi e layer del vetro e lo stesso albero semantico. Con
 *   `P71_FINGERPRINT_OUT` la prova scrive l'impronta del percorso di serie, da confrontare con quella della base;
 * - **32 dp** e un raggio **più grande di metà lato** arrotondano la forma posata (vetro, ritaglio e ombra), in
 *   modo simmetrico, e un raggio enorme si ferma alla capsula;
 * - **RTL** e **movimento ridotto** danno la stessa forma;
 * - con `P71_CAPTURE_DIR` esporta i fotogrammi di apertura, posa e chiusura, a 22 e a 32 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h720dp-xhdpi")
class P71PopoverRadiusUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var rootView: View
  private var diagnosticsWere = false

  @Before
  fun setUp() {
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After
  fun tearDown() {
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceFrames(count: Int) = repeat(count) { stepFrame() }

  private fun capture(): Bitmap {
    val bmp = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
    var code = -1
    compose.runOnUiThread {
      PixelCopy.request(
        compose.activity.window,
        android.graphics.Rect(0, 0, rootView.width, rootView.height),
        bmp,
        { code = it },
        Handler(Looper.getMainLooper()),
      )
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, code)
    return bmp
  }

  private fun save(dir: String?, name: String, bmp: Bitmap) {
    if (dir.isNullOrBlank()) return
    val file = File(dir, "$name.png")
    file.parentFile?.mkdirs()
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private val Page = Color(0xFF5F7FAF)

  @Composable
  private fun Scene(
    open: Boolean,
    radius: Dp?,
    rtl: Boolean = false,
    reducedMotion: Boolean = false,
  ) {
    FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
      rootView = LocalView.current
      val host = rememberFluidGlassModalHostState()
      val page = rememberGlassBackdrop()
      var origin by remember { mutableStateOf<Rect?>(null) }
      val policy = if (reducedMotion) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalFluidMotionPolicy provides policy,
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
      ) {
        Box(Modifier.fillMaxSize()) {
          // Una pagina di un colore solo: fuori dal pannello ogni pixel e' lo stesso, e l'angolo si legge contando.
          Box(
            Modifier.fillMaxSize().glassBackdropSource(page).background(Page).padding(top = 48.dp),
            contentAlignment = Alignment.TopCenter,
          ) {
            FluidButton(
              text = "Aggiungi",
              onClick = {},
              style = FluidButtonStyle.Tinted,
              size = FluidButtonSize.Medium,
              modifier = Modifier.fluidExpandOrigin { origin = it },
            )
          }
          FluidGlassModalPortal(
            visible = open,
            onDismissRequest = {},
            origin = { origin },
            presentation = FluidGlassModalPresentation.Popover,
            paneTitle = "Menu più",
            popoverRadius = radius,
          ) {
            Column(
              Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 40.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text("Foto e video", color = MaterialTheme.colorScheme.onSurface)
              Text("Documento", color = MaterialTheme.colorScheme.onSurface)
              Text("Fotocamera", color = MaterialTheme.colorScheme.onSurface)
            }
          }
          FluidGlassModalHost(state = host, backdrop = page)
        }
      }
    }
  }

  private fun paneBounds(): Rect {
    val node = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Menu più"), useUnmergedTree = true)
      .fetchSemanticsNodes().single()
    return node.boundsInRoot
  }

  private fun semanticsCount(): Int =
    compose.onAllNodes(SemanticsMatcher("tutti") { true }, useUnmergedTree = true).fetchSemanticsNodes().size

  private fun glassCounts(): String = "nodi=${FluidGlassDiagnostics.liveNodes} layer=${FluidGlassDiagnostics.liveLayers}"

  private fun hash(bmp: Bitmap): String {
    val px = IntArray(bmp.width * bmp.height)
    bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    return Integer.toHexString(px.contentHashCode())
  }

  /** Un giro completo: apertura (24 fotogrammi), posa, chiusura (24). Per ogni fotogramma pixel, semantica, vetro. */
  private fun cycle(setOpen: (Boolean) -> Unit, dir: String? = null, tag: String = ""): List<String> {
    val out = mutableListOf<String>()
    compose.runOnUiThread { setOpen(true) }
    for (f in 0 until 24) {
      stepFrame()
      val bmp = capture()
      if (f in setOf(2, 4, 6, 10, 23)) save(dir, "${tag}apertura_$f", bmp)
      out += "apertura $f ${hash(bmp)} semantica=${semanticsCount()} ${glassCounts()}"
    }
    compose.runOnUiThread { setOpen(false) }
    for (f in 0 until 24) {
      stepFrame()
      val bmp = capture()
      if (f in setOf(2, 4, 6, 8)) save(dir, "${tag}chiusura_$f", bmp)
      out += "chiusura $f ${hash(bmp)} semantica=${semanticsCount()} ${glassCounts()}"
    }
    advanceFrames(12)
    out += "chiuso semantica=${semanticsCount()} ${glassCounts()}"
    return out
  }

  @Test
  fun raggioDiSerieIdenticoAlRaggioDiSerieScritto() {
    var open by mutableStateOf(false)
    var radius by mutableStateOf<Dp?>(null)
    compose.setContent { Scene(open = open, radius = radius) }
    advanceFrames(10)
    cycle({ open = it }) // riscalda: programmi, cache dell'ombra, prima cattura
    val default = cycle({ open = it }, System.getenv("P71_CAPTURE_DIR"), "serie_")
    System.getenv("P71_FINGERPRINT_OUT")?.takeIf { it.isNotBlank() }?.let { File(it).apply { parentFile?.mkdirs() }.writeText(default.joinToString("\n")) }
    compose.runOnUiThread { radius = 22.dp }
    advanceFrames(4)
    val written = cycle({ open = it })
    assertEquals(default.size, written.size)
    default.zip(written).forEach { (a, b) -> assertEquals("di serie e 22 dp scritti", a, b) }
  }

  /**
   * L'angolo posato, contato: nel quadrato [side] x [side] in alto a sinistra (o a destra) del pannello, quanti pixel
   * restano del colore che c'e' fuori dal pannello (la pagina sotto il velo).
   */
  private fun cornerOutside(bmp: Bitmap, pane: Rect, side: Int, right: Boolean): Int {
    val outside = bmp.getPixel(4, bmp.height - 4)
    var n = 0
    val left = pane.left.toInt()
    val top = pane.top.toInt()
    for (dy in 0 until side) for (dx in 0 until side) {
      val x = if (right) pane.right.toInt() - 1 - dx else left + dx
      val y = top + dy
      if (close(bmp.getPixel(x, y), outside)) n++
    }
    return n
  }

  private fun close(a: Int, b: Int): Boolean {
    val d = abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) +
      abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) +
      abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b))
    return d <= 24
  }

  private data class Corner(val left: Int, val right: Int, val pane: Rect)

  private fun restCorner(radius: Dp?, rtl: Boolean = false, reducedMotion: Boolean = false, name: String? = null): Corner {
    var open by mutableStateOf(false)
    compose.setContent { Scene(open = open, radius = radius, rtl = rtl, reducedMotion = reducedMotion) }
    advanceFrames(10)
    compose.runOnUiThread { open = true }
    advanceFrames(40)
    val pane = paneBounds()
    val bmp = capture()
    name?.let { save(System.getenv("P71_CAPTURE_DIR"), it, bmp) }
    val side = 40
    val corner = Corner(cornerOutside(bmp, pane, side, right = false), cornerOutside(bmp, pane, side, right = true), pane)
    // La forma resta quella anche chiudendo e riaprendo: nessun residuo di un'altra forma alla seconda posa.
    compose.runOnUiThread { open = false }
    advanceFrames(30)
    compose.runOnUiThread { open = true }
    advanceFrames(40)
    val again = capture()
    assertEquals("seconda posa, sinistra", corner.left, cornerOutside(again, paneBounds(), side, right = false))
    assertEquals("seconda posa, destra", corner.right, cornerOutside(again, paneBounds(), side, right = true))
    return corner
  }

  /** I fotogrammi a 32 dp, di apertura e chiusura: per le immagini con `P71_CAPTURE_DIR`; senza, il giro non deve rompersi. */
  @Test
  fun fotogrammiDa32() {
    var open by mutableStateOf(false)
    compose.setContent { Scene(open = open, radius = 32.dp) }
    advanceFrames(10)
    cycle({ open = it })
    val frames = cycle({ open = it }, System.getenv("P71_CAPTURE_DIR"), "r32_")
    assertTrue(frames.last().startsWith("chiuso"))
  }

  @Test fun angoloDiSerie() = report("22", restCorner(null, name = "posa_22"))

  @Test fun angoloDa32() = report("32", restCorner(32.dp, name = "posa_32"))

  @Test fun angoloEnormeSiFermaAllaCapsula() = report("enorme", restCorner(2000.dp, name = "posa_enorme"))

  @Test fun angoloDa32InRtl() = report("32-rtl", restCorner(32.dp, rtl = true, name = "posa_32_rtl"))

  // Dopo il riesame (D1): `Dp.Infinity` faceva cadere l'app (`Corner size … NaN` nel ritaglio del pannello). Ora e' la capsula.
  @Test fun angoloInfinitoEUnaCapsula() = report("infinito", restCorner(Dp.Infinity, name = "posa_infinito"))

  // `Dp.Unspecified` e un NaN valgono il raggio di serie; zero e un negativo danno l'angolo vivo.
  @Test fun angoloNonSpecificatoEDiSerie() = report("22", restCorner(Dp.Unspecified))

  @Test fun angoloNaNEDiSerie() = report("22", restCorner(Dp(Float.NaN)))

  @Test fun angoloZeroEVivo() {
    val c = restCorner(0.dp)
    assertTrue("zero: angolo vivo, visti ${c.left} e ${c.right}", c.left <= 20 && c.right <= 20)
  }

  @Test fun angoloNegativoValeZero() {
    val c = restCorner((-8).dp)
    assertTrue("negativo = zero, visti ${c.left} e ${c.right}", c.left <= 20 && c.right <= 20)
  }

  @Test fun angoloDa32ConMovimentoRidotto() = report("32-ridotto", restCorner(32.dp, reducedMotion = true, name = "posa_32_ridotto"))

  /**
   * Le soglie vengono dalla geometria: un angolo continuo di raggio r (px) lascia fuori dal quadrato 40x40 circa
   * k·r² pixel, con k fra 0,12 e 0,22 (0,21 per un angolo circolare, meno per il raccordo continuo). A xhdpi
   * 22 dp = 44 px, 32 dp = 64 px; la capsula ha r = metà altezza del pannello, ma il quadrato ne prende solo 40x40.
   */
  private fun report(label: String, c: Corner) {
    println("P71 angolo $label: sinistra=${c.left} destra=${c.right} pannello=${c.pane}")
    // La luce del bordo non e' simmetrica (viene dall'alto a sinistra): fra i due angoli resta al piu' un 12% di pixel.
    assertTrue("$label: angoli simmetrici (${c.left} contro ${c.right})", abs(c.left - c.right) <= maxOf(8, maxOf(c.left, c.right) * 12 / 100))
    val expected = when (label) {
      "22" -> 150..420
      "32", "32-rtl", "32-ridotto" -> 420..900
      else -> 900..1600
    }
    assertTrue("$label: ${c.left} pixel fuori dall'angolo, attesi $expected", c.left in expected)
  }
}
