@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b4b

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.CV05GroupShaders
import dev.antigravity.fluidengine.sample.CV05S25
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R39GlassLegibilityBench
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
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
 * R40-B4b · FW-27, ST-05 e N. 5 · I vetri spenti, coi pixel del vetro vero:
 *  - dentro un `FluidGlassContainer` sono spenti come fuori, da fermi e in ogni fotogramma di un viaggio;
 *  - fuori dalla sagoma di un controllo spento c'è solo il fondo, niente alone dritto (bianco, arancio, scuro);
 *  - chi si spegne o si accende lo fa in ~150 ms, e risponde subito.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w340dp-h420dp-xhdpi", application = CV05S25::class, shadows = [GlassBenchHeap::class])
class R40B4bDimmedGlassTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val bounds = HashMap<String, Rect>()
  private var on by mutableStateOf(false)
  private var born by mutableStateOf(false)

  private fun step() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun shot(): Bitmap {
    step()
    return R39GlassLegibilityBench.capture(compose.activity.window)
  }

  private fun settle() {
    repeat(4) { step() }
    shot().recycle()
    repeat(12) { step() }
    shot().recycle()
    repeat(6) { step() }
  }

  private fun bench(
    mode: ThemeMode, bg: Color, reduced: Boolean = false, body: @Composable (FluidGlassNamespace) -> Unit, run: () -> Unit,
  ) {
    val diag = FluidGlassDiagnostics
    val warm = diag.warmUpEnabled
    var shaders: CV05GroupShaders? = null
    try {
      diag.resetForTesting()
      diag.forceShaderVerdictsForTesting(true)
      diag.warmUpEnabled = false
      diag.enabled = true
      FluidGlassContainerDiagnostics.resetForTesting()
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
      shaders = CV05GroupShaders()
      compose.mainClock.autoAdvance = false
      compose.setContent {
        FluidTheme(remember { EngineSettings(themeMode = mode, dynamicColorEnabled = false) }) {
          val page = rememberGlassBackdrop()
          val ns = rememberFluidGlassNamespace()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(bg))
            CompositionLocalProvider(
              LocalGlassBackdrop provides page,
              LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
            ) { Box(Modifier.offset(24.dp, 24.dp)) { body(ns) } }
          }
        }
      }
      settle()
      run()
    } finally {
      shaders?.close()
      diag.resetForTesting()
      diag.warmUpEnabled = warm
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassContainerDiagnostics.resetForTesting()
    }
  }

  private fun Modifier.at(key: String) = onGloballyPositioned { bounds[key] = it.boundsInWindow() }

  /** Il colore medio del corpo del vetro di [key], sopra il glifo. */
  private fun body(b: Bitmap, key: String): FloatArray {
    val r = bounds.getValue(key)
    val out = FloatArray(3)
    var n = 0
    for (y in (r.center.y - r.height * 0.36f).roundToInt()..(r.center.y - r.height * 0.26f).roundToInt()) {
      for (x in (r.center.x - 8).roundToInt()..(r.center.x + 8).roundToInt()) {
        val p = b.getPixel(x, y)
        out[0] += (p shr 16 and 255).toFloat()
        out[1] += (p shr 8 and 255).toFloat()
        out[2] += (p and 255).toFloat()
        n++
      }
    }
    return FloatArray(3) { out[it] / n }
  }

  private fun FloatArray.from(bg: Color): Float =
    hypot(hypot(this[0] - bg.red * 255f, this[1] - bg.green * 255f), this[2] - bg.blue * 255f)

  /** Quanto si vede il vetro di [key] rispetto a quello, acceso, di [reference]: 1 acceso, 0,38 spento. */
  private fun share(b: Bitmap, key: String, reference: Float, bg: Color) = body(b, key).from(bg) / reference

  private val paper = Color(0xFFF2F2F7)

  // ---- FW-27: da fermo ----

  private val kinds = listOf("tondo" to 0.38f, "testo" to 0.38f, "chip" to 0.4f, "gruppo" to 0.38f, "stepper" to 0.38f)

  @Composable
  private fun Kind(kind: String, enabled: Boolean, modifier: Modifier = Modifier) {
    when (kind) {
      "tondo" -> FluidGlassIconButton({}, modifier, enabled = enabled) { FluidIcon(FluidIcons.Check, kind) }
      "testo" -> FluidGlassButton("Salva", {}, modifier, enabled = enabled)
      "chip" -> FluidChip("Chip", false, {}, modifier, enabled = enabled)
      "gruppo" -> FluidGlassButtonGroup(modifier, enabled = enabled) {
        FluidIcon(FluidIcons.Check, null, Modifier.padding(12.dp))
        FluidIcon(FluidIcons.Check, null, Modifier.padding(12.dp))
      }
      else -> FluidStepper(3, {}, modifier, enabled = enabled)
    }
  }

  @Test fun `FW-27 ogni controllo spento dentro il contenitore e' spento come fuori`() {
    val bg = Color(0xFF3A5F8A)
    bench(ThemeMode.LIGHT, bg, body = {
      Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        for ((kind, _) in kinds) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
          Box(Modifier.at("fuori-$kind")) { Kind(kind, false) }
          FluidGlassContainer { Box(Modifier.at("dentro-$kind")) { Kind(kind, false) } }
          FluidGlassContainer { Box(Modifier.at("acceso-$kind")) { Kind(kind, true) } }
        }
      }
    }) {
      val b = shot()
      val read = kinds.map { (kind, alpha) ->
        val full = body(b, "acceso-$kind").from(bg)
        Triple(kind, alpha, share(b, "fuori-$kind", full, bg) to share(b, "dentro-$kind", full, bg))
      }
      println("FW27 da fermo | " + read.joinToString(" ") { "${it.first}: fuori %.2f dentro %.2f".format(it.third.first, it.third.second) })
      for ((kind, alpha, seen) in read) {
        assertEquals("$kind dentro", alpha, seen.second, 0.08f)
        assertEquals("$kind dentro come fuori", seen.first, seen.second, 0.08f)
      }
    }
  }

  // ---- FW-27: in viaggio ----

  private class Seen(val frame: Int, val off: Float, val lit: Float, val onStage: Boolean)

  /** Uno spento e uno acceso vicini, in evidenza; a ogni fotogramma quanto si vede ognuno. */
  private fun journey(
    name: String, mode: ThemeMode, bg: Color, both: Boolean = false, union: Boolean = false, frames: Int = 60, change: (Int) -> Unit,
  ): List<Seen> {
    val out = ArrayList<Seen>()
    bench(mode, bg, body = { ns ->
      val pair = if (union) Modifier.fluidGlassUnion("u", ns) else Modifier
      Column(verticalArrangement = Arrangement.spacedBy(70.dp)) {
        FluidGlassContainer(spacing = 16.dp) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.at("off")) {
              FluidGlassButton("Salva", {}, Modifier.fluidGlassId("off", ns).then(pair), enabled = on, style = FluidGlassButtonStyle.Prominent)
            }
            Box(Modifier.at("lit")) {
              FluidGlassButton("Copia", {}, Modifier.fluidGlassId("lit", ns).then(pair), enabled = !both || on, style = FluidGlassButtonStyle.Prominent)
            }
            if (born) FluidGlassIconButton({}, Modifier.fluidGlassId("nuovo", ns), style = FluidGlassButtonStyle.Prominent) {
              FluidIcon(FluidIcons.Check, "nuovo")
            }
          }
        }
        FluidGlassContainer { Box(Modifier.at("pieno")) { FluidGlassButton("Pieno", {}, style = FluidGlassButtonStyle.Prominent) } }
      }
    }) {
      FluidGlassContainerDiagnostics.resetForTesting()
      for (i in -1 until frames) {
        if (i >= 0) change(i)
        val b = shot()
        val full = body(b, "pieno").from(bg)
        val travelling = FluidGlassContainerDiagnostics.totalJourneys > FluidGlassContainerDiagnostics.totalArrivals
        out += Seen(i, share(b, "off", full, bg), share(b, "lit", full, bg), travelling)
        b.recycle()
      }
      println("FW27 $name | " + out.joinToString(" ") { "%d%s:%.2f/%.2f".format(it.frame, if (it.onStage) "*" else "", it.off, it.lit) })
    }
    return out
  }

  private fun assertOffAllAlong(name: String, seen: List<Seen>, lit: Float? = 1f) {
    assertTrue("$name: non e' partito nessun viaggio", seen.any { it.onStage })
    for (s in seen) {
      // Il primo fotogramma del palco ha il corpo di ripiego, piu' scuro, anche sulla base: qui conta che non si riaccenda.
      if (s.frame == 1) {
        assertTrue("$name: si riaccende al primo fotogramma: ${s.off}", s.off <= 0.6f)
        continue
      }
      assertEquals("$name: lo spento al fotogramma ${s.frame}", 0.38f, s.off, 0.09f)
      if (lit != null) assertEquals("$name: l'altro al fotogramma ${s.frame}", lit, s.lit, 0.16f)
    }
  }

  @Test fun `FW-27 uno spento resta spento mentre accanto ne nasce uno, in chiaro`() =
    assertOffAllAlong("nasce, chiaro", journey("nasce, chiaro", ThemeMode.LIGHT, paper) { born = true })

  @Test fun `FW-27 uno spento resta spento mentre accanto ne nasce uno, in scuro`() =
    assertOffAllAlong("nasce, scuro", journey("nasce, scuro", ThemeMode.DARK, Color(0xFF0D0D0F)) { born = true })

  @Test fun `FW-27 un gruppo tutto spento resta spento in viaggio`() =
    assertOffAllAlong("tutti spenti", journey("tutti spenti", ThemeMode.LIGHT, paper, both = true) { born = true }, lit = 0.38f)

  @Test fun `FW-27 chi si spegne o si accende in viaggio non scatta`() {
    on = true
    val seen = journey("si spegne in viaggio", ThemeMode.LIGHT, paper, frames = 80) {
      if (it == 0) born = true
      if (it == 6) on = false
      if (it == 40) on = true
    }
    val worst = seen.zipWithNext().maxOf { (a, b) -> abs(a.off - b.off) }
    assertTrue("passo piu' lungo $worst", worst <= 0.16f)
    assertEquals("spento a meta'", 0.38f, seen.first { it.frame == 30 }.off, 0.09f)
    assertEquals("riacceso", 1f, seen.last().off, 0.09f)
    assertTrue("l'altro non cambia", seen.all { abs(it.lit - 1f) <= 0.12f })
  }

  @Test fun `FW-27 un'unione e' un vetro solo`() {
    val mixed = journey("unione mista", ThemeMode.LIGHT, paper, union = true, frames = 1) { }
    assertEquals("con un pezzo acceso il vetro resta acceso", 1f, mixed.last().off, 0.09f)
    assertEquals(1f, mixed.last().lit, 0.09f)
  }

  @Test fun `FW-27 un'unione tutta spenta e' spenta anche nel collo`() {
    val bg = paper
    bench(ThemeMode.LIGHT, bg, body = { ns ->
      Column(verticalArrangement = Arrangement.spacedBy(70.dp)) {
        FluidGlassContainer {
          Row(Modifier.at("riga"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (id in listOf("uno", "due")) Box(Modifier.at(id)) {
              FluidGlassButton("Salva", {}, Modifier.fluidGlassId(id, ns).fluidGlassUnion("u", ns), enabled = false,
                style = FluidGlassButtonStyle.Prominent)
            }
          }
        }
        FluidGlassContainer { Box(Modifier.at("pieno")) { FluidGlassButton("Pieno", {}, style = FluidGlassButtonStyle.Prominent) } }
      }
    }) {
      val b = shot()
      val full = body(b, "pieno").from(bg)
      val left = bounds.getValue("uno")
      val right = bounds.getValue("due")
      val x = ((left.right + right.left) / 2f).roundToInt()
      val p = b.getPixel(x, left.center.y.roundToInt())
      val neck = floatArrayOf((p shr 16 and 255).toFloat(), (p shr 8 and 255).toFloat(), (p and 255).toFloat()).from(bg) / full
      println("FW27 unione spenta | uno=%.2f due=%.2f collo=%.2f".format(share(b, "uno", full, bg), share(b, "due", full, bg), neck))
      assertEquals(0.38f, share(b, "uno", full, bg), 0.09f)
      assertEquals(0.38f, share(b, "due", full, bg), 0.09f)
      assertTrue("il collo resta acceso: $neck", neck <= 0.5f)
    }
  }

  @Test fun `FW-27 uno spento non costa superfici ne' catture in piu'`() {
    on = true
    bench(ThemeMode.LIGHT, paper, body = { ns ->
      FluidGlassContainer(spacing = 16.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          for (i in 0 until 3) FluidGlassIconButton({}, Modifier.fluidGlassId("t$i", ns), enabled = i >= 2 || on) {
            FluidIcon(FluidIcons.Check, "t$i")
          }
        }
      }
    }) {
      fun live() = FluidGlassDiagnostics.liveNodes.values.sum() to FluidGlassDiagnostics.liveLayers.values.sum()
      repeat(20) { step() }
      val lit = live()
      on = false
      repeat(20) { step() }
      println("FW27 costo di due spenti su tre | nodi e livelli: accesi=$lit spenti=${live()}")
      assertEquals(lit, live())
    }
  }

  // ---- ST-05: fuori dalla sagoma c'è solo il fondo ----

  private fun halo(name: String, mode: ThemeMode, bg: Color) = bench(mode, bg, body = {
    Column(verticalArrangement = Arrangement.spacedBy(30.dp)) {
      for (row in listOf(listOf("tondo", "testo", "chip"), listOf("gruppo", "stepper"))) {
        Row(horizontalArrangement = Arrangement.spacedBy(34.dp)) { for (kind in row) Box(Modifier.at("fuori-$kind")) { Kind(kind, false) } }
      }
      for (row in listOf(listOf("tondo", "testo", "chip"), listOf("gruppo", "stepper"))) FluidGlassContainer {
        Row(horizontalArrangement = Arrangement.spacedBy(34.dp)) { for (kind in row) Box(Modifier.at("dentro-$kind")) { Kind(kind, false) } }
      }
    }
  }) {
    val b = shot()
    val ground = R39GlassLegibilityBench.luma(b.getPixel(b.width - 3, b.height - 3)) * 255f
    val rows = bounds.toSortedMap().map { (key, r) ->
      // La capsula nel riquadro (il tondo ha 1 dp di bersaglio attorno): distanza dalla sagoma, fino a 24 px fuori.
      val inset = if (key.endsWith("tondo")) 2f else 0f
      val body = r.inflate(-inset)
      val radius = min(body.width, body.height) / 2f
      var worst = 0f
      var where = ""
      for (y in (r.top - 24).roundToInt()..(r.bottom + 24).roundToInt()) for (x in (r.left - 24).roundToInt()..(r.right + 24).roundToInt()) {
        if (x !in 0 until b.width || y !in 0 until b.height) continue
        val px = x + 0.5f
        val py = y + 0.5f
        val dx = max(0f, max(body.left + radius - px, px - (body.right - radius)))
        val dy = max(0f, max(body.top + radius - py, py - (body.bottom - radius)))
        if (hypot(dx, dy) < radius + 2f) continue
        val off = abs(R39GlassLegibilityBench.luma(b.getPixel(x, y)) * 255f - ground)
        if (off > worst) {
          worst = off
          where = "${x - r.left.roundToInt()},${y - r.top.roundToInt()}"
        }
      }
      Triple(key, worst, where)
    }
    b.recycle()
    println("ST05 $name | " + rows.joinToString(" ") { "${it.first}=%.1f(%s)".format(it.second, it.third) })
    for ((key, worst, where) in rows) assertTrue("$name $key: fuori dalla sagoma $worst livelli a $where", worst <= 0.6f)
  }

  @Test fun `ST-05 niente alone sul bianco`() = halo("bianco", ThemeMode.LIGHT, Color.White)

  @Test fun `ST-05 niente alone sull'arancio`() = halo("arancio", ThemeMode.LIGHT, Color(0xFFFFB060))

  @Test fun `ST-05 niente alone sullo scuro`() = halo("scuro", ThemeMode.DARK, Color(0xFF202024))

  // ---- N. 5: la dissolvenza ----

  private fun fade(name: String, reduced: Boolean = false, inside: Boolean): List<Float> {
    val out = ArrayList<Float>()
    val bg = paper
    on = true
    bench(ThemeMode.LIGHT, bg, reduced, body = {
      Column(verticalArrangement = Arrangement.spacedBy(60.dp)) {
        val button: @Composable () -> Unit = {
          Box(Modifier.at("off")) { FluidGlassButton("Salva", {}, enabled = on, style = FluidGlassButtonStyle.Prominent) }
        }
        if (inside) FluidGlassContainer { button() } else button()
        Box(Modifier.at("pieno")) { FluidGlassButton("Pieno", {}, style = FluidGlassButtonStyle.Prominent) }
      }
    }) {
      val reference = body(shot(), "pieno").from(bg)
      out += share(shot(), "off", reference, bg)
      on = false
      for (i in 0 until 24) {
        val b = shot()
        if (i == 0) compose.onNodeWithText("Salva").assertIsNotEnabled()
        out += share(b, "off", reference, bg)
        b.recycle()
      }
      on = true
      for (i in 0 until 24) {
        val b = shot()
        if (i == 0) compose.onNodeWithText("Salva").assertIsEnabled()
        out += share(b, "off", reference, bg)
        b.recycle()
      }
      // Da fermo nessuno scrive niente e nessuno chiede fotogrammi.
      var writes = 0
      val observer = Snapshot.registerApplyObserver { changed, _ -> writes += changed.size }
      val captures = FluidGlassDiagnostics.totalCaptures
      repeat(30) { step() }
      observer.dispose()
      assertEquals("$name: scritture da fermo", 0, writes)
      assertEquals("$name: catture da fermo", captures, FluidGlassDiagnostics.totalCaptures)
    }
    println("N5 $name | " + out.joinToString(" ") { "%.2f".format(it) })
    return out
  }

  private fun assertFades(name: String, seen: List<Float>) {
    assertEquals("$name: acceso prima", 1f, seen.first(), 0.09f)
    val off = seen.subList(0, 25)
    val back = seen.subList(24, 49)
    val worst = seen.zipWithNext().maxOf { (a, b) -> abs(a - b) }
    assertTrue("$name: scatta di $worst", worst <= 0.16f)
    assertTrue("$name: risale mentre si spegne", off.zipWithNext().all { (a, b) -> b <= a + 0.02f })
    assertTrue("$name: scende mentre si accende", back.zipWithNext().all { (a, b) -> b >= a - 0.02f })
    // ~150 ms a 16 ms per fotogramma: in cammino fra 6 e 12 fotogrammi.
    for (way in listOf(off, back)) {
      val moving = way.count { it > 0.40f && it < 0.98f }
      assertTrue("$name: in cammino per $moving fotogrammi", moving in 5..12)
    }
    assertEquals("$name: spento", 0.38f, off.last(), 0.09f)
    assertEquals("$name: riacceso", 1f, back.last(), 0.09f)
  }

  @Test fun `N5 un tasto si spegne e si accende in una dissolvenza breve`() = assertFades("fuori", fade("fuori", inside = false))

  @Test fun `N5 anche dentro il contenitore, vetro e contenuto insieme`() = assertFades("dentro", fade("dentro", inside = true))

  @Test fun `N5 col movimento ridotto cambia di colpo`() {
    val seen = fade("ridotto", reduced = true, inside = true)
    assertTrue("in mezzo: $seen", seen.none { it > 0.5f && it < 0.9f })
    assertEquals(0.38f, seen[24], 0.09f)
  }

  /** Una barra dichiarata con «Salva», spento o acceso con [on], e «Elenco» che compare dall'altro lato con [born]. */
  private fun toolbar(name: String, change: () -> Unit): List<Float> {
    val out = ArrayList<Float>()
    bench(ThemeMode.LIGHT, Color.White, body = {
      FluidScreen(title = "Documento", toolbar = {
        button("salva", FluidIcons.Check, "Salva", {}, enabled = on)
        if (born) button("elenco", FluidIcons.Search, "Elenco", {}, placement = FluidToolbarPlacement.Leading)
      }) {}
    }) {
      fun ink(b: Bitmap): Float {
        val r = compose.onNodeWithContentDescription("Salva").fetchSemanticsNode().boundsInWindow
        val lumas = ArrayList<Float>()
        for (y in (r.center.y - 18).roundToInt()..(r.center.y + 18).roundToInt()) for (x in (r.center.x - 18).roundToInt()..(r.center.x + 18).roundToInt()) {
          lumas += R39GlassLegibilityBench.luma(b.getPixel(x, y)) * 255f
        }
        // Il glifo e' la parte piu' scura; il vetro attorno la piu' chiara.
        return lumas.max() - lumas.min()
      }
      out += ink(shot())
      change()
      for (i in 0 until 60) {
        val b = shot()
        out += ink(b)
        b.recycle()
      }
    }
    println("N5 barra $name | " + out.joinToString(" ") { "%.0f".format(it) })
    return out
  }

  @Test fun `N5 nella barra l'icona si accende e si spegne in una dissolvenza`() {
    on = true
    val seen = toolbar("si spegne") { on = false }
    val full = seen.first()
    val worst = seen.zipWithNext().maxOf { (a, b) -> abs(a - b) } / full
    assertTrue("scatta di $worst", worst <= 0.18f)
    assertTrue("spento e' piu' chiaro: ${seen.last() / full}", seen.last() / full in 0.25f..0.5f)
  }

  @Test fun `N5 nella barra anche se nello stesso istante compare un altro tasto`() {
    on = false
    val seen = toolbar("si accende col vicino") { on = true; born = true }
    val full = seen.last()
    // In viaggio la faccia cambia anche per conto suo: conta che non si accenda in un fotogramma.
    val first = seen.indexOfFirst { it >= full * 0.9f }
    assertTrue("acceso gia' al fotogramma $first", first >= 5)
  }

  /**
   * «Salva» che va in viaggio perche' nel suo stesso vetro nasce «Condividi»: quanto la spunta stacca dal vetro nei primi
   * fotogrammi, quando si e' mossa appena. Se sparisce anche solo per un fotogramma (F8.85) il valore va quasi a zero.
   */
  private fun travelling(name: String, change: () -> Unit): List<Float> {
    val out = ArrayList<Float>()
    bench(ThemeMode.LIGHT, Color.White, body = {
      FluidScreen(title = "Doc", toolbar = {
        button("salva", FluidIcons.Check, "Salva", {}, enabled = on)
        if (born) button("condividi", FluidIcons.Search, "Condividi", {})
      }) {}
    }) {
      val rest = compose.onNodeWithContentDescription("Salva").fetchSemanticsNode().boundsInWindow
      fun ink(b: Bitmap): Float {
        var dark = 255f
        var light = 0f
        // Solo il glifo e il suo primo spostamento: piu' a sinistra c'e' il filo del bordo, che e' scuro quanto una spunta spenta.
        for (y in (rest.center.y - 14).roundToInt()..(rest.center.y + 14).roundToInt()) {
          for (x in (rest.center.x - 30).roundToInt()..(rest.center.x + 14).roundToInt()) {
            val l = R39GlassLegibilityBench.luma(b.getPixel(x, y)) * 255f
            dark = minOf(dark, l)
            light = maxOf(light, l)
          }
        }
        return light - dark
      }
      out += ink(shot())
      change()
      for (i in 0 until 8) {
        val b = shot()
        out += ink(b)
        b.recycle()
      }
    }
    println("N5 viaggio $name | " + out.joinToString(" ") { "%.0f".format(it) })
    return out
  }

  @Test fun `N5 il tasto che si accende mentre va in viaggio non sparisce mai`() {
    on = false
    val seen = travelling("si accende") { on = true; born = true }
    assertTrue("sparisce: ${seen.min()} contro ${seen.first()}", seen.min() >= seen.first() * 0.8f)
  }

  /**
   * Un controllo, non una controprova: passava anche prima della correzione (`08b75cc4d`), perche' al primo disegno in
   * viaggio il tasto e' ancora acceso e il livello non ha opacita'. Le altre due li' cadevano (87 -> 10). Resta perche' la
   * correzione non rompa questo verso.
   */
  @Test fun `N5 il tasto che si spegne mentre va in viaggio non sparisce mai`() {
    on = true
    val seen = travelling("si spegne") { on = false; born = true }
    assertTrue("sparisce: ${seen.min()} contro ${seen.first()}", seen.min() >= seen.first() * 0.25f)
  }

  @Test fun `N5 il tasto spento che va in viaggio non sparisce mai`() {
    on = false
    val seen = travelling("resta spento") { born = true }
    assertTrue("sparisce: ${seen.min()} contro ${seen.first()}", seen.min() >= seen.first() * 0.6f)
  }
}
