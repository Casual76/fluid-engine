package dev.antigravity.fluidengine.sample.toolbar

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.sqrt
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
 * R39-AF · I tasti che la barra sposta si sfocano mentre corrono (Alessio, 17 dicembre 2026, su ClasseViva da Home ad
 * Agenda: «il tasto aggiorna si sposta da destra verso sinistra, ma senza sfocarsi nel movimento»).
 *
 * La barra è la sua: sincronizzazione (una faccia libera) e aggiorna diventano tre col «+» tinto che nasce a destra. Ogni
 * icona è una sbarretta con una tinta sua su una pagina grigia, così dai pixel di ogni fotogramma si leggono dove sta (la
 * media della tinta) e quanto è larga e alta (la deviazione): una sfocatura allarga la sbarretta e niente altro lo fa.
 * Scrive i numeri in `build/r39-af/<prova>.txt`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h300dp-xhdpi")
class R39AfBarMotionBlurTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private var scene by mutableStateOf("home")
  private val density = 2f
  private var rtl = false

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    // Il vetro nuovo, perché solo con lui il piano viaggia; non i programmi a otto lastre, che il compilatore di
    // Robolectric rifiuta («program is too large»).
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true,
      refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"))
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  /** Una sbarretta verticale di 4 x 16 dp al centro del riquadro da 24. */
  private val bar = ImageVector.Builder("sbarretta", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = SolidColor(Color.Black)) { moveTo(10f, 4f); lineTo(14f, 4f); lineTo(14f, 20f); lineTo(10f, 20f); close() }
  }.build()

  /**
   * Come si riconosce un tasto nei pixel: aggiorna e la sincronizzazione da quanto il loro canale supera gli altri due,
   * l'indietro (che resta fermo) dall'inchiostro scuro nel suo angolo. È un'uscita, quindi non conta nei tre gruppi: un
   * quarto gruppo manderebbe la sincronizzazione in «Altro» e aggiorna farebbe due posti, cioè uscirebbe e rinascerebbe.
   */
  private enum class Ink(val color: Color) { Refresh(Color(0xFFFF0000)), Sync(Color(0xFF00FF00)), Back(Color.Unspecified) }

  private fun page(policy: FluidMotionPolicy = FluidMotionPolicy.Default, rtl: Boolean = false, pages: Boolean = false) {
    this.rtl = rtl
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides policy,
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          // Due schede nello stesso host, come nel video, o la stessa pagina che cambia stato: la barra è una in tutti e due.
          if (pages) FluidPageHost(
            stack = listOf(scene), onBack = {},
            peer = { from, to -> if (from == to) 0 else if (to == "agenda") 1 else -1 },
          ) { key -> Screen(key) } else Screen(scene)
        }
      }
    }
    compose.waitForIdle()
    repeat(75) { frame() }
  }

  @Composable private fun Screen(shown: String) = FluidScreen(title = "", toolbar = {
    back(onClick = {})
    item("sync") { Box(Modifier.size(4.dp, 16.dp).background(Ink.Sync.color)) }
    spacer()
    button("aggiorna", bar, "Aggiorna", tint = Ink.Refresh.color, onClick = {})
    if (shown == "agenda") primary("nuovo", bar, "Nuovo", tint = Color(0xFF808080), onClick = {})
  }) {
    items(10) { Box(Modifier.fillMaxWidth().height(72.dp).background(Color(0xFFE0E0E0))) }
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun window(): Bitmap {
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, view.width, view.height), bitmap,
      { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  /** Dove sta l'icona (dp) e quanto è larga e alta (deviazione standard della sua tinta, in px). */
  private class Seen(val x: Float, val sx: Float, val sy: Float, val mass: Float)

  private fun seen(bitmap: Bitmap, ink: Ink): Seen {
    val height = (90 * density).toInt().coerceAtMost(bitmap.height)
    val pixels = IntArray(bitmap.width * height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, height)
    var mass = 0.0; var mx = 0.0; var my = 0.0; var xx = 0.0; var yy = 0.0
    for (index in pixels.indices) {
      val p = pixels[index]
      val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
      val w = (when (ink) {
        Ink.Refresh -> r - maxOf(g, b)
        Ink.Sync -> g - maxOf(r, b)
        Ink.Back -> 128 - maxOf(r, g, b)
      } - 12).coerceAtLeast(0).toDouble()
      if (w == 0.0) continue
      val x = (index % bitmap.width).toDouble(); val y = (index / bitmap.width).toDouble()
      if (ink == Ink.Back && abs(x - bitmap.width / 2) < bitmap.width / 2 - 62 * density) continue
      if (ink == Ink.Back && (x < bitmap.width / 2) == rtl) continue
      mass += w; mx += w * x; my += w * y; xx += w * x * x; yy += w * y * y
    }
    if (mass <= 0.0) return Seen(Float.NaN, 0f, 0f, 0f)
    mx /= mass; my /= mass
    return Seen((mx / density).toFloat(), sqrt((xx / mass - mx * mx).coerceAtLeast(0.0)).toFloat(),
      sqrt((yy / mass - my * my).coerceAtLeast(0.0)).toFloat(), mass.toFloat())
  }

  private class Shot(val inks: Map<Ink, Seen>) {
    /** La sfocatura aggiunta rispetto a [rest], in px di σ: le varianze si sommano. */
    fun blurX(ink: Ink, rest: Shot) = extra(inks.getValue(ink).sx, rest.inks.getValue(ink).sx)
    fun blurY(ink: Ink, rest: Shot) = extra(inks.getValue(ink).sy, rest.inks.getValue(ink).sy)
    private fun extra(now: Float, rest: Float) = sqrt((now * now - rest * rest).coerceAtLeast(0f))
  }

  private fun shot(name: String, index: Int): Shot {
    val bitmap = window()
    if (System.getenv("R39AF_FRAMES") != null) {
      val dir = File("build/r39-af/$name").apply { mkdirs() }
      File(dir, "f%02d.png".format(index)).outputStream().use {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, 180).compress(Bitmap.CompressFormat.PNG, 100, it)
      }
    }
    return Shot(Ink.entries.associateWith { seen(bitmap, it) })
  }

  private fun shots(name: String, count: Int = 48, change: (Int) -> Unit): Pair<Shot, List<Shot>> {
    val rest = shot(name, 99)
    val out = (0 until count).map { index ->
      change(index)
      frame()
      shot(name, index)
    }
    File("build/r39-af").mkdirs()
    File("build/r39-af/$name.txt").writeText(buildString {
      out.forEachIndexed { index, shot ->
        append("%4d ms".format((index + 1) * 16))
        for (ink in Ink.entries) append("  %s x=%.1f sx=%.2f sy=%.2f".format(ink, shot.inks.getValue(ink).x,
          shot.blurX(ink, rest), shot.blurY(ink, rest)))
        append('\n')
      }
    })
    return rest to out
  }

  /** [ink] si sposta, si sfoca nel verso del moto quando corre e arriva nitido, senza scatti. */
  private fun assertBlursMoving(rest: Shot, shots: List<Shot>, ink: Ink) {
    val from = rest.inks.getValue(ink).x
    val to = shots.last().inks.getValue(ink).x
    assertTrue("$ink si deve spostare: $from → $to", abs(to - from) > 30f)
    val blurs = shots.map { it.blurX(ink, rest) }
    val peak = blurs.max()
    assertTrue("$ink corre nitido: σ al massimo $peak px", peak >= 2.4f)
    assertTrue("$ink si sfoca più di traverso che nel verso del moto",
      shots.maxOf { it.blurY(ink, rest) } < peak * 0.6f)
    assertTrue("$ink arriva sfocato: ${blurs.last()}", blurs.last() < 0.35f)
    // Mentre corre davvero (più di 1,5 dp in un fotogramma, tolta la partenza) non è mai nitido.
    for (index in 3 until shots.size) {
      val step = abs(shots[index].inks.getValue(ink).x - shots[index - 1].inks.getValue(ink).x)
      if (step > 1.5f) assertTrue("$ink nitido in corsa al fotogramma $index (passo $step dp, σ ${blurs[index]})", blurs[index] > 0.6f)
    }
    assertNoJumps(blurs, ink)
  }

  private fun assertNoJumps(blurs: List<Float>, ink: Ink) {
    for (index in 1 until blurs.size) assertTrue(
      "$ink: la sfocatura salta da ${blurs[index - 1]} a ${blurs[index]} px al fotogramma $index",
      abs(blurs[index] - blurs[index - 1]) < 1.9f)
  }

  private fun assertStill(rest: Shot, shots: List<Shot>) {
    val ink = Ink.Back
    shots.forEachIndexed { index, shot ->
      assertEquals("la ferma non si muove ($index)", rest.inks.getValue(ink).x, shot.inks.getValue(ink).x, 0.05f)
      assertEquals("la ferma non si sfoca ($index)", rest.inks.getValue(ink).sx, shot.inks.getValue(ink).sx, 0.02f)
      assertEquals("la ferma non si sfoca ($index)", rest.inks.getValue(ink).sy, shot.inks.getValue(ink).sy, 0.02f)
    }
  }

  @Test fun `da due tasti a tre chi si sposta si sfoca, e chi resta no`() {
    page()
    val (rest, shots) = shots("andata") { if (it == 0) scene = "agenda" }
    assertBlursMoving(rest, shots, Ink.Refresh)
    assertBlursMoving(rest, shots, Ink.Sync)
    assertStill(rest, shots)
  }

  @Test fun `da tre tasti a due lo stesso al ritorno`() {
    scene = "agenda"
    page()
    val (rest, shots) = shots("ritorno") { if (it == 0) scene = "home" }
    assertBlursMoving(rest, shots, Ink.Refresh)
    assertBlursMoving(rest, shots, Ink.Sync)
    assertStill(rest, shots)
  }

  @Test fun `fra due schede dello stesso host, come nel video`() {
    page(pages = true)
    val (rest, shots) = shots("schede") { if (it == 0) scene = "agenda" }
    assertBlursMoving(rest, shots, Ink.Refresh)
    assertBlursMoving(rest, shots, Ink.Sync)
    assertStill(rest, shots)
  }

  // Parte da «agenda», non dopo un'andata: dal secondo cambio di scheda un fotogramma mostra la barra già arrivata, prima
  // che il viaggio parta. C'era già prima della sfocatura (R39-AF, segnalato nel rapporto) e non la riguarda.
  @Test fun `fra due schede dello stesso host, al ritorno`() {
    scene = "agenda"
    page(pages = true)
    val (rest, shots) = shots("schede-ritorno") { if (it == 0) scene = "home" }
    assertBlursMoving(rest, shots, Ink.Refresh)
    assertBlursMoving(rest, shots, Ink.Sync)
    assertStill(rest, shots)
  }

  @Test fun `da destra a sinistra lo stesso`() {
    page(rtl = true)
    val (rest, shots) = shots("rtl") { if (it == 0) scene = "agenda" }
    assertBlursMoving(rest, shots, Ink.Refresh)
    assertBlursMoving(rest, shots, Ink.Sync)
    assertStill(rest, shots)
  }

  @Test fun `un viaggio invertito a meta non fa saltare la sfocatura`() {
    page()
    val (rest, shots) = shots("inversione", 60) { if (it == 0) scene = "agenda" else if (it == 10) scene = "home" }
    for (ink in listOf(Ink.Refresh, Ink.Sync)) {
      val blurs = shots.map { it.blurX(ink, rest) }
      assertTrue("$ink era già sfocato all'inversione: ${blurs[9]}", blurs[9] > 1f)
      assertNoJumps(blurs, ink)
      assertTrue("$ink torna nitido", blurs.last() < 0.35f)
    }
    assertStill(rest, shots)
  }

  @Test fun `col movimento ridotto nessuna sfocatura`() {
    page(FluidMotionPolicy(durationScale = 0f))
    val before = window()
    scene = "agenda"
    val during = List(24) { frame(); window() }
    // I tasti non viaggiano: si dissolvono ai loro posti. Le sbarrette si sovrappongono mentre si scambiano, quindi la
    // deviazione non misura niente; una sfocatura invece porterebbe la tinta fuori dalle sbarrette.
    val places = Ink.entries.filter { it != Ink.Back }.flatMap { listOf(seen(before, it).x, seen(during.last(), it).x) }
    assertTrue("i tasti non hanno cambiato posto: $places", abs(places[0] - places[1]) > 30f)
    during.forEachIndexed { index, bitmap ->
      for (y in (14 * density).toInt() until (32 * density).toInt()) for (x in 0 until bitmap.width) {
        val p = bitmap.getPixel(x, y)
        val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
        val tinted = maxOf(r - maxOf(g, b), g - maxOf(r, b)) > 12
        if (tinted) assertTrue("tinta fuori dalle sbarrette a ${x / density} dp, fotogramma $index",
          places.any { abs(x / density - it) <= 3.5f })
      }
    }
  }
}
