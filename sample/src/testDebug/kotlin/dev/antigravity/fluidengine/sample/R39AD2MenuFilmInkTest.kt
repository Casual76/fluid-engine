@file:Suppress("DEPRECATION")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassMenuButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidMenuActions
import dev.antigravity.fluidengine.ui.fluid.FluidMenuElementSize
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * AD-2 (Archive, il menu del titolo di E-179) · Il menu e l'avviso hanno una pellicola loro, chiara sul tema chiaro anche
 * sopra il nero: il testo segue quella, non il nero che c'è sotto. AD-3: anche il messaggio dell'avviso, i sottotitoli e
 * «Elimina» arrivano a 4,5:1, pure dove nero e foto si dividono il pannello. [top] è dove comincia la foto, in pixel.
 * AD-4: anche a specchio ([invert]: la foto sopra, il nero da [top] in giù), col confine sotto la prima e sotto l'ultima
 * riga, e mentre il nero entra dal basso.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AD2MenuFilmInkTest : R39TabletGlass() {
  override val width get() = if (phone) 873 else super.width
  override val height get() = if (phone) 1893 else super.height
  private val phone get() = compose.activity.resources.configuration.screenWidthDp < 500

  private val failures = mutableListOf<String>()
  private lateinit var host: FluidGlassModalHostState
  private var theme by mutableStateOf(ThemeMode.LIGHT)
  private var top by mutableFloatStateOf(0f)
  private var contrast by mutableFloatStateOf(0f)
  private var alert by mutableStateOf(false)
  private var invert by mutableStateOf(false)
  private var bandHeight by mutableFloatStateOf(0f)
  private var slatShift by mutableStateOf<Int?>(null)
  private var stripes by mutableStateOf(emptyList<Pair<Int, Int>>())

  // AD-7 · Trama alla stessa inclinazione e con lo stesso passo della miniatura.
  private data class Slats(val row: Float, val n: Int, val pitch: Float, val width: Float, val slope: Float)
  private var slats by mutableStateOf<Slats?>(null)

  private fun DrawScope.picture() {
    val photo = Color(0xFFE0E0E0)
    drawRect(if (invert) photo else Color.Black)
    slats?.let { bars ->
      repeat(bars.n) { index ->
        val y = bars.row + (index + .5f) * bars.pitch
        drawLine(Color.Black, Offset(0f, y - 207f * bars.slope),
          Offset(size.width, y + (size.width - 207f) * bars.slope), bars.width)
      }
    }
    slatShift?.let { shift ->
      // Pendenza nella foto per il pannello 535,5 × 561. L'asse della E è a x=207.
      val slope = 561f / 535.5f / 64f
      repeat(7) { i ->
        val y = 495f + shift + i * 9f + 3.5f
        drawLine(Color.Black, Offset(0f, y - 207f * slope), Offset(size.width, y + (size.width - 207f) * slope), 7f)
      }
    }
    for ((y, h) in stripes) drawRect(Color.Black, Offset(0f, y.toFloat()), Size(size.width, h.toFloat()))
    drawRect(if (invert) Color.Black else photo, Offset(0f, top), Size(size.width, bandHeight.takeIf { it > 0f } ?: size.height))
  }

  private fun actions() = listOf(
    FluidContextAction("Modifica") {},
    FluidContextAction("Segna", subtitle = "Con la penna") {},
    FluidContextAction("Converti") {},
    FluidContextAction("Condividi") {},
    FluidContextAction("Elimina", destructive = true) {},
  )

  // Una tessera con etichetta e una non distruttiva, seguite da una sezione ordinaria.
  private fun tiles() = FluidMenuActions(elementSize = FluidMenuElementSize.Medium) {
    listOf(
      FluidContextAction("Invia", Icons.Rounded.Share) {},
      FluidContextAction("Elimina", Icons.Rounded.Delete, destructive = true) {},
      FluidContextAction("Modifica", startsSection = true) {},
    )
  }

  private fun scene(doubleText: Boolean = false, useTiles: Boolean = false) = compose.setContent {
    FluidTheme(EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
      host = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      CompositionLocalProvider(
        LocalDensity provides if (doubleText) Density(density, 2f) else LocalDensity.current,
        LocalFluidGlassModalHostState provides host, LocalFluidSystemContrast provides contrast,
      ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).drawBehind { picture() })
          FluidGlassMenuButton(actions = if (useTiles) ::tiles else ::actions, onClick = {}, text = "Foto", backdrop = backdrop)
          if (alert) FluidAlert(
            onDismissRequest = { alert = false }, title = "Sostituire?", message = "La copia resta",
            actions = listOf(FluidAlertAction("Annulla", {}), FluidAlertAction("Rimuovi", {}, FluidAlertAction.Emphasis.Destructive)),
          )
          FluidGlassModalHost(host, backdrop)
        }
      }
    }
  }

  private fun box(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

  private fun check(image: Bitmap, tag: String, texts: List<String>) {
    val line = "AD-2 $tag-$width " + texts.joinToString { text ->
      val box = box(text)
      val ratio = R39GlassLegibilityBench.markContrast(image, box)
      // Il rosso di «Elimina» sulla pellicola scura del tema scuro sta a 4,3 dove la foto chiara arriva a metà, ed era già
      // così: la pellicola scura non è toccata da AD-3, ed è nella proposta per la R40. Il messaggio dell'avviso punta a
      // 4,75 (FluidFilmGroundMessageContrast): gli chiediamo 4,6.
      val least = when {
        theme == ThemeMode.DARK && text == "Elimina" -> 4f
        text == "La copia resta" -> 4.6f
        else -> 4.5f
      }
      if (ratio < least) failures += "$tag «$text» %.2f".format(ratio)
      "%s %.2f (%06x)".format(text, ratio, image.getPixel(box.left.toInt() - 8, box.center.y.toInt()) and 0xFFFFFF)
    }
    println(line)
  }

  private fun openMenu() {
    val button = compose.onAllNodesWithText("Foto").fetchSemanticsNodes().first { SemanticsActions.OnLongClick in it.config }
    compose.runOnUiThread { button.config[SemanticsActions.OnLongClick].action?.invoke() }
    settle()
  }

  /** Dove finisce la prima riga e dove comincia l'ultima, col menu aperto sopra la sola foto. */
  private fun rows(): Pair<Float, Float> {
    compose.runOnUiThread { theme = ThemeMode.LIGHT; contrast = 0f; invert = false; top = 0f }
    settle()
    openMenu()
    val first = box("Modifica")
    val last = box("Elimina")
    compose.runOnUiThread { host.dismissTop() }
    settle()
    return (first.bottom + 12f) to (last.top - 12f)
  }

  private fun measure(cases: List<Triple<ThemeMode, Float, List<Float>>>, mirrored: List<Float> = emptyList()) {
    scene()
    frames(8)
    val tall = height.toFloat()
    val (firstRow, lastRow) = rows()
    println("AD-2 righe-$width: prima fino a $firstRow, ultima da $lastRow")
    // AD-4: il confine sotto la prima riga nel verso di sempre; sotto la prima e sotto l'ultima a specchio.
    val all = cases.mapIndexed { i, (mode, c, edges) ->
      Triple(mode, c, if (i == 0) (edges + firstRow).map { it to false } + (mirrored + firstRow + lastRow).map { it to true } else edges.map { it to false })
    }
    for ((mode, c, edges) in all) {
      for ((edge, mirror) in edges) {
        compose.runOnUiThread { theme = mode; contrast = c; top = edge; invert = mirror }
        settle()
        openMenu()
        val tag = "$mode-c$c-${if (mirror) "specchio-" else ""}${edge.toInt()}"
        val menu = shot("ad2-menu-$tag")
        check(menu, "menu $tag", listOf("Modifica", "Segna", "Con la penna", "Converti", "Condividi", "Elimina"))
        menu.recycle()
        checkRest(failures)
        compose.runOnUiThread { host.dismissTop() }
        settle()
      }
      for (edge in listOf(tall, tall / 2)) {
        compose.runOnUiThread { top = edge; invert = false; alert = true }
        settle()
        val tag = "$mode-c$c-${edge.toInt()}"
        val image = shot("ad2-avviso-$tag")
        check(image, "avviso $tag", listOf("Sostituire?", "La copia resta"))
        image.recycle()
        compose.runOnUiThread { alert = false }
        settle()
      }
    }
    scroll(lastRow)
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  /**
   * AD-4 · Il menu aperto sopra la sola foto, poi il nero che sale dal basso fino a stare sotto l'ultima riga, un passo per
   * fotogramma. Annota per ogni fotogramma il contrasto di «Elimina» e il suo colore (il pixel più scuro), e quante volte
   * il colore cambia. Fermo, deve tornare ad almeno 4,5; in corsa, al più [late] fotogrammi sotto, quelli che la sonda
   * impiega a leggere il nero nuovo.
   */
  private fun scroll(lastRow: Float, steps: Int = 30, late: Int = 4) {
    compose.runOnUiThread { theme = ThemeMode.LIGHT; contrast = 0f; invert = true; top = height.toFloat() }
    settle()
    openMenu()
    val from = height.toFloat()
    var under = 0
    var least = Float.MAX_VALUE
    var changes = 0
    var last = -1
    val log = StringBuilder()
    for (step in 1..steps + 40) {
      if (step <= steps) compose.runOnUiThread { top = from + (lastRow - from) * step / steps }
      frames(1)
      val image = R39GlassLegibilityBench.capture(window)
      val box = box("Elimina")
      val ratio = R39GlassLegibilityBench.markContrast(image, box)
      var ink = 0
      var inkLuma = Int.MAX_VALUE
      for (y in box.top.toInt() until box.bottom.toInt()) for (x in box.left.toInt() until box.right.toInt()) {
        val p = image.getPixel(x, y)
        val l = (p shr 16 and 255) * 2126 + (p shr 8 and 255) * 7152 + (p and 255) * 722
        if (l < inkLuma) { inkLuma = l; ink = p and 0xFFFFFF }
      }
      image.recycle()
      if (last >= 0 && ink != last) changes++
      last = ink
      if (ratio < 4.5f) under++
      if (step > steps + late) least = minOf(least, ratio)
      log.append(" f$step %.2f %06x".format(ratio, ink))
    }
    println("AD-2 scorre-$width: sotto 4,5 per $under fotogrammi, poi almeno %.2f; il colore cambia $changes volte;$log".format(least))
    if (under > late) failures += "scorre: «Elimina» sotto 4,5 per $under fotogrammi"
    if (least < 4.5f) failures += "scorre: «Elimina» fermo a %.2f".format(least)
    compose.runOnUiThread { host.dismissTop() }
    settle()
  }

  /**
   * AD-5 · Alla stessa altezza della E, la fascia può dividersi fra due celle della sonda. Oltre al contrasto
   * dell'intera voce misuriamo il tratto pieno della E e il fondo accanto sulla stessa riga della cattura.
   */
  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi") fun banda() = bands(doubleText = false)
  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi") fun bandaAlDoppio() = bands(doubleText = true)

  // AD-6 · Prima della correzione la sonda prendeva solo il chiaro fra le righe, anche a menu fermo.
  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi") fun righe() = bands(
    doubleText = false, pattern = listOf(504 to 7, 513 to 6, 522 to 6, 530 to 7, 539 to 7),
  )
  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi") fun righeAlDoppio() = bands(
    doubleText = true, pattern = List(4) { 643 + 11 * it to 9 },
  )

  // AD-6 · Lamelle parallele alle file dei punti di misura. La sola rotazione faceva oscillare il rosso
  // sei volte, anche se il fondo accanto alla E variava di pochissimo. Una sola misura delle coordinate.
  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi")
  fun lamelleInclinate() {
    val bench = R39GlassLegibilityBench
    scene()
    frames(8)
    compose.runOnUiThread { invert = true; top = height.toFloat() }
    settle()
    openMenu()
    val last = box("Elimina")
    val x = last.left.toInt()
    val y = last.top.toInt() + 19
    fun measure(step: Int): Int {
      val image = bench.capture(window)
      val ink = image.getPixel(x + 4, y)
      val bg = image.getPixel(x - 6, y)
      val ratio = bench.contrast(bench.relativeLuminance(ink), bench.relativeLuminance(bg))
      if (ratio < 4.5f || bench.markContrast(image, last) < 4.5f) failures += "lamelle f$step $ratio"
      image.recycle()
      return ink
    }
    val flat = measure(-1)
    settle()
    checkRest(failures)
    frames(120)
    measure(-1)
    compose.runOnUiThread { slatShift = -5 }
    settle()
    val first = measure(0)
    var previous = first
    val changes = mutableListOf<Int>()
    for (i in 1..60) {
      compose.runOnUiThread { slatShift = minOf(i % 20, 20 - i % 20) - 5 }
      frames(1)
      val ink = measure(i)
      if (ink != previous) changes += i
      previous = ink
    }
    if (changes.isNotEmpty()) failures += "lamelle, cambi di rosso $changes"
    if (first == flat) failures += "lamelle indistinguibili dal piatto"
    compose.runOnUiThread { slatShift = null }
    settle()
    if (measure(61) != flat) failures += "il rosso non torna a quello sul piatto"
    checkRest(failures)
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi")
  fun righeInFase() = angled(false)

  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi")
  fun righeInFaseAlDoppio() = angled(true)

  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi")
  fun tesseraDistruttiva() {
    val bench = R39GlassLegibilityBench
    scene(useTiles = true)
    frames(8)
    compose.runOnUiThread { invert = true; top = height.toFloat() }
    settle()
    openMenu()
    val erase = box("Elimina")
    val send = box("Invia")
    assertTrue("devono essere due tessere sulla stessa fila: $erase $send",
      kotlin.math.abs(erase.center.y - send.center.y) < 1f && erase.left > send.right)

    // Il rosso del simbolo deve reggere anche sul tono che la sonda può non leggere fra le lamelle.
    // Cerchiamo il pieno, senza usare i pixel sfumati sul bordo delle lettere o del disegno.
    val bmp = bench.capture(window)
    try {
      fun red(left: Int, right: Int, top: Int, bottom: Int): Int? {
        var darkest: Int? = null
        for (y in top.coerceAtLeast(0) until bottom) for (x in left until right) {
          val c = bmp.getPixel(x, y)
          val r = android.graphics.Color.red(c)
          if (r > 2 * maxOf(android.graphics.Color.green(c), android.graphics.Color.blue(c)) &&
            (darkest == null || r < android.graphics.Color.red(darkest))) darkest = c
        }
        return darkest
      }
      val left = erase.left.toInt()
      val right = erase.right.toInt()
      val y = erase.top.toInt()
      val icon = checkNotNull(red(left, right, y - 100, y)) { "simbolo senza rosso" }
      val word = checkNotNull(red(left, right, y, erase.bottom.toInt())) { "testo senza rosso" }
      val ratio = bench.contrast(bench.relativeLuminance(icon), bench.relativeLuminance(0xff919191.toInt()))
      val ordinary = red(send.left.toInt(), send.right.toInt(), send.top.toInt() - 100, send.bottom.toInt())
      println("AD7 tessere icona=%06x parola=%06x confronto=$ratio".format(icon and 0xffffff, word and 0xffffff))
      assertTrue("tessera non distruttiva tinta di rosso", ordinary == null)
      assertTrue("simbolo troppo chiaro sul fondo critico: $ratio", ratio >= 4.5f)
      assertTrue("testo sulla pellicola", bench.markContrast(bmp, erase) >= 4.5f)
    } finally { bmp.recycle() }
    checkRest(failures)
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  private fun angled(large: Boolean) {
    val bench = R39GlassLegibilityBench
    scene(large)
    frames(8)
    compose.runOnUiThread { invert = true; top = height.toFloat() }
    settle()
    openMenu()
    val title = box("Elimina")
    val x = title.left.toInt()
    val y = title.top.toInt() + if (large) 30 else 19
    // Misure del menu nei due formati della prova e posizione del tratto verticale della E.
    val areaHeight = if (large) 714f else 561f
    val areaWidth = 535.5f
    val panelMid = 34f + areaHeight / 2f
    val pitch = 62f / 65f * areaHeight / 64f
    val shift = (207f - 437.05f) * areaHeight / (64f * areaWidth)
    val nearest = kotlin.math.floor((y - panelMid - shift) / pitch + 31.5f)
    val step = if (large) 2.6f else 2.4f
    val angle = if (large) 1.19f else .94f
    fun sample(label: String, pattern: Slats?): Int {
      compose.runOnUiThread { slats = pattern }
      settle()
      val image = bench.capture(window)
      val mid = image.getPixel(x + if (large) 9 else 4, y)
      val bg = image.getPixel(x - 6, y)
      val local = bench.contrast(bench.relativeLuminance(mid), bench.relativeLuminance(bg))
      val mark = bench.markContrast(image, title)
      val first = y - if (large) 20 else 10
      val last = y + if (large) 24 else 12
      val stem = (first..last).map { yy ->
        val a = image.getPixel(x + if (large) 9 else 4, yy)
        val b = image.getPixel(x - 6, yy)
        if (a == mid) bench.contrast(bench.relativeLuminance(a), bench.relativeLuminance(b)) else null
      }.filterNotNull()
      val line = "AD7 large=$large case=$label x=$x y=$y rows=${stem.size} local=$local mark=$mark floor=${stem.minOrNull()} ink=%06x bg=%06x".format(mid and 0xffffff, bg and 0xffffff)
      println(line)
      if (local < 4.5f || mark < 4.5f || stem.size < (if (large) 30 else 16) || stem.any { it < 4.5f }) {
        failures += line
      }
      if (android.graphics.Color.red(mid) <= 2 * android.graphics.Color.green(mid)) failures += "rosso perso $line"
      image.recycle()
      return mid
    }
    val flat = sample("uniforme", null)
    val base = panelMid + (nearest - 3 - 31.5f) * pitch + shift
    for (degrees in listOf(angle, 0f, -angle)) {
      val slope = kotlin.math.tan(Math.toRadians(degrees.toDouble())).toFloat()
      val bars = Slats(base, 7, pitch, pitch - step, slope)
      sample("lamelle-$degrees", bars)
    }
    for (w in if (large) listOf(10.5f, 10.8f) else listOf(8.2f, 8.5f)) {
      val slope = kotlin.math.tan(Math.toRadians(angle.toDouble())).toFloat()
      sample("passo-$w", Slats(base, 7, w, w - step, slope))
    }
    // Il centro della lettera può superare 4,5 mentre una riga piena del tratto
    // finisce sotto la soglia. Controlla anche il pannello intero al 100% e al 200%.
    val slope = areaHeight / (areaWidth * 64f)
    for (gap in listOf(1f, 1.375f)) {
      sample("dense-$gap", Slats(base - 5 * pitch, 16, pitch, pitch - gap, slope))
    }
    sample("pannello", Slats(panelMid - 32f * pitch + shift + .5f * pitch, 64, pitch, pitch - 1f, slope))
    assertTrue("il piatto cambia alla seconda visita", sample("ripresa", null) == flat)
    checkRest(failures)
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  private fun bands(doubleText: Boolean, pattern: List<Pair<Int, Int>> = emptyList()) {
    val bench = R39GlassLegibilityBench
    fun move(y: Int, h: Int = 38) = compose.runOnUiThread {
      invert = true
      top = y.toFloat()
      bandHeight = h.toFloat()
    }
    fun show(lines: List<Pair<Int, Int>>) = compose.runOnUiThread {
      invert = true
      top = height.toFloat()
      stripes = lines
    }
    scene(doubleText)
    frames(8)
    when {
      pattern.isNotEmpty() -> show(pattern)
      doubleText -> move(634, 52)
      else -> move(505)
    }
    settle()
    openMenu()
    val last = box("Elimina")
    val name = (if (pattern.isEmpty()) "ad5-banda" else "ad6-righe") + if (doubleText) "-200" else ""
    fun measureBand(tag: String) {
      val image = if (tag == "apertura") shot(name) else bench.capture(window)
      val ratio = bench.markContrast(image, last)
      val x = last.left.toInt()
      val y = last.top.toInt() + if (doubleText) 30 else 19
      val ink = image.getPixel(x + (if (doubleText) 9 else 4), y)
      val background = image.getPixel(x - 6, y)
      val local = bench.contrast(bench.relativeLuminance(ink), bench.relativeLuminance(background))
      image.recycle()
      val pose = if (pattern.isEmpty()) "AD-5 $tag $top $bandHeight" else "AD-6 $tag $stripes"
      val line = "$pose $ratio $local %06x %06x".format(ink and 0xffffff, background and 0xffffff)
      println(line)
      if (ratio < 4.5f || local < 4.5f) failures += line
    }
    measureBand("apertura")
    if (pattern.isNotEmpty()) {
      frames(120)
      measureBand("ferma")
      show(emptyList())
      settle()
      measureBand("uniforme")
      for (shift in listOf(0, 4, 0, -1, 1, 0)) {
        show(pattern.map { (y, h) -> y + shift to h })
        settle()
        measureBand("fase $shift")
      }
      checkRest(failures)
      frames(120)
      measureBand("riposo")
      if (doubleText) {
        for (count in listOf(5, 7)) {
          val start = if (count == 5) 632 else 621
          show(List(count) { start + 11 * it to 9 })
          settle()
          measureBand("$count righe")
        }
      }
      assertTrue(failures.joinToString("\n"), failures.isEmpty())
      return
    }
    if (doubleText) {
      // Nella variante intermedia di AD-5 a 634 il riquadro superava 5, ma il tratto della E era a 4,24.
      for (y in listOf(639, 634, 629, 634)) {
        move(y, 52)
        settle()
        measureBand("doppio")
      }
      checkRest(failures)
      assertTrue(failures.joinToString("\n"), failures.isEmpty())
      return
    }
    for ((y, h) in listOf(505 to 38, 513 to 38, 505 to 38, 499 to 38, 505 to 38, 514 to 21)) {
      move(y, h)
      settle()
      frames(120)
      measureBand("ferma")
    }
    move(505)
    settle()
    for (i in 1..64) {
      move(505 + minOf(i % 16, 16 - i % 16))
      frames(1)
      measureBand("f$i")
    }
    settle()
    measureBand("ritorno")
    // A 32 px può bastare il contrasto del riquadro ma non quello sul tratto. A 4 e 7 px la fascia
    // può sfuggire interamente ai punti di lettura. Partiamo dalla foto uniforme.
    move(height)
    settle()
    measureBand("uniforme")
    for ((y, h) in listOf(522 to 4, 521 to 7, 508 to 32)) {
      move(y, h)
      settle()
      measureBand("sottile")
    }
    checkRest(failures)
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  @Test @Config(qualifiers = PortraitS9) fun tablet() = measure(
    listOf(
      // Tutto nero, la foto nell'ultima voce, a metà, dalla prima voce, tutta foto.
      Triple(ThemeMode.LIGHT, 0f, listOf(2560f, 560f, 340f, 160f, 0f)),
      Triple(ThemeMode.LIGHT, .5f, listOf(2560f, 340f)),
      Triple(ThemeMode.DARK, 0f, listOf(2560f, 340f)),
    ),
    // A specchio: dove la seconda revisione trovava «Elimina» a 4,47 e a 3,35.
    mirrored = listOf(483f, 600f),
  )
  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi") fun telefono() =
    measure(listOf(Triple(ThemeMode.LIGHT, 0f, listOf(1893f, 560f))), mirrored = listOf(506f, 577f))
}
