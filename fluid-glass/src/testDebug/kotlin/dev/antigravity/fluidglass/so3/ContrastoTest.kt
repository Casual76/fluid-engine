@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.so3

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.font.FontWeight
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.guide.ChromePlaces
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.op1.VetroSulPc
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.abs
import kotlin.math.pow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il contrasto nel punto peggiore (design 5.3, metodo di `sorgenti/prove/peggio.mjs`), a pagina ferma e scorsa. Di ogni scritta in vista
 * si cercano i pixel del suo inchiostro; attorno, a tre pixel, si guarda il fondo a riquadri 3×3 e si tiene il rapporto piu' basso.
 * Scritte piccole almeno 4,5:1, grandi (24 dp, o 18,7 grassetto) almeno 3:1. Sabbia e vetro veri, shader sul PC.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class], qualifiers = "it-w360dp-h780dp-port-xhdpi")
class ContrastoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val fine by lazy { Fine(compose) }
  private var glass: VetroSulPc? = null
  private val worst = LinkedHashMap<String, Pair<Float, Float>>()

  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  private fun show(hour: Float) {
    if (Build.VERSION.SDK_INT >= 33) glass = VetroSulPc()
    fine.world = {
      val context = LocalContext.current; val density = LocalDensity.current
      remember { SandWorld(density.density, Stage.largeText(density.fontScale), context.assets) { null } }
    }
    fine.show(hour = hour)
  }

  private val linear = FloatArray(256) { v -> val c = v / 255f; if (c <= .04045f) c / 12.92f else ((c + .055f) / 1.055f).pow(2.4f) }
  private fun light(p: Int) = .2126f * linear[Color.red(p)] + .7152f * linear[Color.green(p)] + .0722f * linear[Color.blue(p)]
  private fun ratio(a: Float, b: Float) = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
  private fun near(a: Int, b: Int) = abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) < 60

  private fun measure(where: String) {
    fine.frames(6)
    val shot: Bitmap = Banco.look(compose.activity.window, compose.mainClock)
    val w = shot.width; val h = shot.height
    val pixels = IntArray(w * h); shot.getPixels(pixels, 0, w, 0, 0, w, h)
    val stage = fine.stage
    // Sotto la barra di stato e i tasti le scritte scorse sfumano apposta: non si contano li'.
    val top = if (fine.journey.input.scroll > 0f) stage.px(ChromePlaces(stage).backY + ChromePlaces.Radius + 22f).toInt() else 0
    // Come il fondo di un pannello che scorre, finche' sotto c'e' altro (`fadingBottom`): quelle righe si misurano a pannello scorso.
    val soft = panels().filter { (_, range) -> range.value() < range.maxValue() }.map { (node, _) -> node.boundsInRoot.let { Rect(it.left, it.bottom - 32f * stage.density.density, it.right, it.bottom) } }
    fun inside(box: Rect) = box.width >= 4f && box.top >= top && box.bottom <= h && box.left >= 0f && box.right <= w && soft.none { it.overlaps(box) }
    val words = ArrayList<Word>()
    for ((node, layout) in fine.texts()) {
      val text = layout.layoutInput.text
      val style = layout.layoutInput.style
      val box = node.boundsInRoot
      if (text.text.isBlank() || !inside(box) || box.height < layout.size.height * .95f) continue
      val inks = (text.spanStyles.map { it.item.color } + style.color).filter { it.isSpecified && it.alpha > .99f }.map { it.toArgb() }.distinct()
      if (inks.isNotEmpty()) words += Word(text.text, box, inks, with(stage.density) { style.fontSize.toPx() } / stage.unit, (style.fontWeight ?: FontWeight.Normal).weight)
    }
    // Anche l'ora del comando e' disegnata, in bianco: comincia 6 dp a destra del cursore, larga una cinquantina, alta 14, corpo 18 grassetto.
    for (node in fine.nodes()) {
      if (node.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull() != "Ora del luogo") continue
      val b = node.boundsInRoot; val d = stage.density.density; val box = Rect(b.right + 6 * d, b.center.y - 8 * d, b.right + 52 * d, b.center.y + 8 * d)
      if (inside(box)) words += Word(node.config.getOrNull(SemanticsProperties.StateDescription).orEmpty(), box, listOf(Color.WHITE), 18f, 700)
    }
    // Le parole dei segmenti sono disegnate: l'inchiostro e' il punto del segmento piu' lontano dal fondo.
    for (node in fine.nodes()) {
      if (node.config.getOrNull(SemanticsProperties.Role) != Role.Tab) continue
      val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: continue
      // Solo il mezzo del segmento: agli angoli dei due segmenti estremi c'e' la sabbia fuori dalla capsula, chiara come le parole.
      val all = node.boundsInRoot
      val box = Rect(all.left + all.height * .4f, all.top + all.height * .2f, all.right - all.height * .4f, all.bottom - all.height * .2f)
      if (!inside(all)) continue
      val here = ArrayList<Int>()
      for (y in box.top.toInt() until box.bottom.toInt()) for (x in box.left.toInt() until box.right.toInt()) here += pixels[y * w + x]
      val middle = here.map { light(it) }.sorted()[here.size / 2]
      words += Word(name, box, listOf(here.maxBy { ratio(light(it), middle) }), 12f, 500)
    }
    for ((text, box, inks, dp, weight) in words) {
      val x0 = (box.left.toInt() - 4).coerceAtLeast(0); val y0 = (box.top.toInt() - 4).coerceAtLeast(0)
      val x1 = (box.right.toInt() + 4).coerceAtMost(w - 1); val y1 = (box.bottom.toInt() + 4).coerceAtMost(h - 1)
      val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
      val ink = IntArray(bw * bh) // 0 fondo, 1 lettera, 2 vicino a una lettera
      val tone = IntArray(bw * bh)
      for (y in 0 until bh) for (x in 0 until bw) {
        val p = pixels[(y0 + y) * w + x0 + x]
        inks.firstOrNull { near(it, p) }?.let { ink[y * bw + x] = 1; tone[y * bw + x] = it }
      }
      if (ink.count { it == 1 } < 6) continue
      val grown = ink.copyOf()
      for (y in 0 until bh) for (x in 0 until bw) if (ink[y * bw + x] == 1)
        for (j in -2..2) for (i in -2..2) { val xx = x + i; val yy = y + j; if (xx in 0 until bw && yy in 0 until bh && grown[yy * bw + xx] == 0) grown[yy * bw + xx] = 2 }
      var low = 99f
      for (y in 0 until bh) for (x in 0 until bw) {
        if (ink[y * bw + x] != 1) continue
        val mine = light(tone[y * bw + x])
        for ((dx, dy) in Around) {
          val cx = x + dx; val cy = y + dy
          if (cx !in 1 until bw - 1 || cy !in 1 until bh - 1 || grown[cy * bw + cx] != 0) continue
          var sum = 0f; var n = 0
          for (j in -1..1) for (i in -1..1) if (grown[(cy + j) * bw + cx + i] == 0) { sum += light(pixels[(y0 + cy + j) * w + x0 + cx + i]); n++ }
          if (n >= 4) low = minOf(low, ratio(mine, sum / n))
        }
      }
      if (low == 99f) continue
      val big = dp >= 24f || dp >= 18.66f && weight >= 700
      val need = if (big) 3f else 4.5f
      val key = "$where · " + text.replace('\n', ' ').take(36)
      worst[key] = low to need
    }
    shot.recycle()
  }

  /** I pannelli che scorrono per conto loro: la pagina e' larga quanto la finestra, loro no. */
  private fun panels(): List<Pair<SemanticsNode, ScrollAxisRange>> = fine.nodes().mapNotNull { n ->
    n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.takeIf { it.maxValue() > 0f && n.boundsInRoot.width < fine.stage.size.width * .9f }?.let { n to it }
  }

  private data class Word(val text: String, val box: Rect, val inks: List<Int>, val dp: Float, val weight: Int)

  private fun report(name: String) {
    val sorted = worst.entries.sortedBy { it.value.first / it.value.second }
    val lines = sorted.joinToString("\n") { "%.2f / %.1f  %s".format(java.util.Locale.ROOT, it.value.first, it.value.second, it.key) }
    Banco.out.mkdirs(); java.io.File(Banco.out, "contrasto-$name.txt").writeText(lines + "\n")
    println("CONTRASTO $name: ${worst.size} scritte; le dieci peggiori:\n" + sorted.take(10).joinToString("\n") { "  %.2f / %.1f  %s".format(java.util.Locale.ROOT, it.value.first, it.value.second, it.key) })
    assertTrue("poche scritte misurate: ${worst.size}", worst.size > 25)
    val under = sorted.filter { it.value.first < it.value.second }
    assertTrue("sotto soglia:\n" + under.joinToString("\n") { "%.2f/%.1f %s".format(java.util.Locale.ROOT, it.value.first, it.value.second, it.key) }, under.isEmpty())
  }

  private fun walk(prefix: String) {
    measure("$prefix in cima")
    fine.scrollTo(fine.scrollMax * .35f); measure("$prefix a un terzo")
    fine.scrollTo(fine.scrollMax * .6f); measure("$prefix a meta'")
    fine.scrollTo(fine.scrollMax); measure("$prefix in fondo")
    for (tab in listOf("Installa", "Elenco", "Misura")) {
      fine.scrollTo(0f); fine.click(tab, exact = true); fine.frames(10)
      fine.scrollTo(fine.scrollMax * .55f); measure("$prefix $tab")
    }
    fine.click("Codice", exact = true); fine.scrollTo(0f)
  }

  @Test fun `la scheda col nome, nei tre luoghi a quattro ore`() {
    show(7f)
    for (place in listOf("cratere", "duna", "costa")) for (hour in listOf(2f, 7f, 12f, 17.4f)) {
      fine.ui { fine.journey.story.place = place; fine.journey.story.hour = hour }; fine.frames(6)
      measure("$place $hour")
    }
    worst.keys.retainAll { k -> listOf("Cratere", "Duna", "Costa", "0", "1", "2").any { k.substringAfter("· ").startsWith(it) } }
    assertTrue(worst.size.toString(), worst.size >= 12)
    val under = worst.entries.filter { it.value.first < it.value.second }
    println("CONTRASTO scheda:\n" + worst.entries.joinToString("\n") { "  %.2f / %.1f  %s".format(java.util.Locale.ROOT, it.value.first, it.value.second, it.key) })
    assertTrue("sotto soglia: $under", under.isEmpty())
  }

  /** Senza la lente il comando sulla foto ha un altro vetro: il nome e l'ora si misurano anche li'. */
  private fun card(where: String) {
    show(17.4f); measure(where)
    worst.keys.retainAll { it.endsWith("· Cratere") || it.endsWith("· 17:24") }
    println("CONTRASTO $where: " + worst.entries.joinToString { "%.2f/%.1f %s".format(java.util.Locale.ROOT, it.value.first, it.value.second, it.key) })
    assertEquals(worst.keys.toString(), 2, worst.size)
    val under = worst.entries.filter { it.value.first < it.value.second }
    assertTrue("sotto soglia: $under", under.isEmpty())
  }

  @Test @Config(sdk = [32]) fun `su Android 12 il nome e l'ora si leggono`() = card("android 12")

  @Test @Config(sdk = [28]) fun `su Android 9 il nome e l'ora si leggono`() = card("android 9")

  @Test fun `chiaro, la pagina scorsa`() { show(17.4f); walk("chiaro"); report("chiaro") }

  @Test @Config(qualifiers = "it-w360dp-h780dp-port-night-xhdpi") fun `scuro, la pagina scorsa`() {
    fine.settings = EngineSettings(themeMode = ThemeMode.DARK)
    show(17.4f); walk("scuro"); report("scuro")
  }

  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-xhdpi") fun `tablet sdraiato`() {
    show(12f)
    measure("tablet")
    for (tab in listOf("Installa", "Elenco", "Misura")) {
      fine.click(tab, exact = true); fine.frames(10); measure("tablet $tab")
      val (panel, _) = panels().singleOrNull() ?: continue
      fine.ui { panel.config[SemanticsActions.ScrollBy].action!!(0f, 5000f) }; fine.frames(60)
      val end = panels().single().second; assertEquals("$tab: in fondo", end.maxValue(), end.value(), 1f); measure("tablet $tab, in fondo")
    }
    // Quello che sta sotto la sfumatura si misura scorrendo: la licenza e' l'ultima cosa di «Installa».
    assertTrue(worst.keys.toString(), worst.keys.any { it.startsWith("tablet Installa, in fondo · GPL-3.0") })
    report("tablet")
  }

  private companion object {
    val Around = listOf(-3 to 0, 3 to 0, 0 to -3, 0 to 3, -3 to -3, 3 to 3, -3 to 3, 3 to -3)
  }
}
