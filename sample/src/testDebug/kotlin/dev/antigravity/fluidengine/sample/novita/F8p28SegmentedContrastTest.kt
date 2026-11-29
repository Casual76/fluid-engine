package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.ControlsTab
import dev.antigravity.fluidengine.sample.PagesDemo
import dev.antigravity.fluidengine.sample.catalog.AllGlassDemo
import dev.antigravity.fluidengine.sample.catalog.LongListsDemo
import dev.antigravity.fluidengine.sample.catalog.RichTextDemo
import dev.antigravity.fluidengine.sample.catalog.rememberRichTextDemoStates
import dev.antigravity.fluidengine.sample.listsforms.ListsFormsPage
import dev.antigravity.fluidengine.sample.playground.PlaygroundTab
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidAmbientSurface
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackground
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import java.io.File
import java.util.zip.CRC32
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Una voce del controllo segmentato misurata nei pixel (F8.28).
 *
 * [ratio] è il contrasto col metodo delle prove di F7.33 (la mediana del riquadro della scritta è il fondo, il percentile 1
 * o 99 più lontano l'inchiostro); [extreme] quello di R4 (il pixel più lontano). [at85] e [at100] sono i contrasti che
 * avrebbe l'inchiostro pieno del tema (`onSurface`) all'85% e al 100% sullo stesso fondo: servono a scegliere il ritocco.
 * [hash] è l'impronta dei pixel di tutto il controllo, per dire se una pagina è cambiata fra due giri.
 */
data class F8p28Reading(
  val page: String,
  val theme: String,
  val control: Int,
  val labels: String,
  val label: String,
  val selected: Boolean,
  val ratio: Float,
  val extreme: Float,
  val ink: Float,
  val ground: Float,
  val at85: Float,
  val at100: Float,
  val groundRgb: Int,
  val hash: String,
  /** Il riquadro del controllo nella cattura, in pixel: «sinistra,alto,destra,basso». */
  val area: String,
  /**
   * R5 (C6, w4 opus 1): come sta la parola nel suo segmento, dall'impaginazione del testo: «intera», «puntini» (non entra
   * e lo dice) o «tagliata» (va a capo e la riga in più sparisce, senza puntini: una parola persa in silenzio).
   */
  val fit: String = "",
) {
  fun tsv() = listOf(page, theme, control, labels, label, if (selected) "scelta" else "non scelta", f(ratio), f(extreme), f(ink),
    f(ground), f(at85), f(at100), "%06x".format(groundRgb and 0xFFFFFF), hash, area, fit).joinToString("\t")

  override fun toString() =
    "$page $theme «$label» ${if (selected) "scelta" else "non scelta"} ${f(ratio)}:1 (estremo ${f(extreme)}, all'85% ${f(at85)}, " +
      "pieno ${f(at100)})${if (fit.isNotEmpty()) " $fit" else ""}"

  companion object {
    const val Header = "pagina\ttema\tcontrollo\tvoci\tvoce\tstato\tcontrasto\testremo\tinchiostro\tfondo\tall85\tpieno\tfondo_rgb\timpronta\triquadro\ttaglio"
    private fun f(v: Float) = "%.2f".format(java.util.Locale.ROOT, v)
  }
}

/**
 * La base delle prove di F8.28: la pagina montata col tema scelto, i segmenti trovati nella semantica (nodi «scheda» alti
 * 32 dp, con lo stato di scelta e una parola) e la loro misura nei pixel. Le catture e le tabelle vanno in
 * `sample/build/reports/f8-28/`.
 */
abstract class F8p28SegmentBase : R4EgPhoneBase() {
  /** La cartella delle catture e delle tabelle (R5: le prove di C6 scrivono nella loro). */
  protected open val reportDir: String = "build/reports/f8-28"
  protected val out: File by lazy { File(reportDir).apply { mkdirs() } }

  /** L'inchiostro pieno del tema montato: per le stime [F8p28Reading.at85] e [F8p28Reading.at100]. */
  protected var onSurface: Color = Color.Unspecified

  protected fun mountScene(scene: String, dark: Boolean) = mountPage(dark) { NewElementsPageAt(onBack = {}, initial = scene) }

  protected fun mountPage(dark: Boolean, page: @Composable () -> Unit) = mount(null, dark) {
    onSurface = MaterialTheme.colorScheme.onSurface
    page()
  }

  protected fun save(shot: Bitmap, name: String) {
    File(out, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  protected fun write(rows: List<F8p28Reading>, name: String) {
    val file = File(out, name)
    file.parentFile?.mkdirs()
    file.writeText((listOf(F8p28Reading.Header) + rows.map { it.tsv() }).joinToString("\n", postfix = "\n"))
  }

  protected fun segmentNodes(): List<SemanticsNode> =
    compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().filter {
      it.config.getOrNull(SemanticsProperties.Selected) != null && abs(it.size.height - 32f * px) <= 1.5f
    }

  protected fun labelOf(node: SemanticsNode): String? =
    node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf { it.isNotEmpty() }

  /** Sceglie la voce [label] come un tocco (l'azione del segmento) e aspetta che la goccia si posi. */
  protected fun choose(label: String) {
    val node = segmentNodes().first { labelOf(it) == label }
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    advance(1_400)
  }

  /**
   * Le voci dei controlli segmentati che stanno per intero dentro [window] (pixel della finestra), un controllo dopo
   * l'altro dall'alto. [seen] tiene i nodi dei controlli già misurati in questa pagina: lo scorrimento in avanti li
   * ripresenta con lo stesso nodo, e due controlli con le stesse voci restano due.
   */
  protected fun readControls(
    shot: Bitmap,
    page: String,
    theme: String,
    window: Rect = Rect(0f, 0f, shot.width.toFloat(), shot.height.toFloat()),
    seen: MutableSet<Int> = HashSet(),
  ): List<F8p28Reading> {
    val rows = ArrayList<F8p28Reading>()
    val groups = segmentNodes()
      .filter { window.contains(it.boundsInWindow.topLeft) && window.contains(it.boundsInWindow.bottomRight - Offset(1f, 1f)) }
      .groupBy { it.parent?.id ?: -1 }
      .entries
      .sortedWith(compareBy({ e -> e.value.minOf { it.boundsInWindow.top } }, { e -> e.value.minOf { it.boundsInWindow.left } }))
    for ((group, segments) in groups) {
      val ordered = segments.sortedBy { it.boundsInWindow.left }
      val labels = ordered.map { labelOf(it) ?: "?" }
      val key = labels.joinToString("|")
      if (!seen.add(group)) continue
      val area = ordered.map { it.boundsInWindow }.reduce { a, b ->
        Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
      }
      val hash = crc(shot, area)
      val box = "${area.left.toInt()},${area.top.toInt()},${area.right.toInt()},${area.bottom.toInt()}"
      for (segment in ordered) {
        val label = labelOf(segment) ?: continue
        val node = compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes()
          .firstOrNull { segment.boundsInWindow.contains(it.boundsInWindow.center) } ?: continue
        rows += measure(shot, node.boundsInWindow, page, theme, seen.size - 1, key, label, segment.config[SemanticsProperties.Selected],
          hash, box, fitOf(node, label))
      }
    }
    return rows
  }

  /**
   * R5 (C6): come sta la parola nel segmento, dall'impaginazione che il testo dà a TalkBack. Con `maxLines = 1` e il testo
   * che va a capo la riga in più non si vede: è `multiParagraph.didExceedMaxLines`, non `didOverflowWidth` (la
   * semantica impagina alla colonna).
   */
  protected fun fitOf(node: SemanticsNode, label: String): String {
    val results = ArrayList<TextLayoutResult>()
    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    val layout = results.firstOrNull() ?: return "?"
    if (layout.lineCount == 0) return "?"
    val shown = layout.getLineEnd(0, visibleEnd = true)
    return when {
      layout.isLineEllipsized(0) -> "puntini"
      layout.multiParagraph.didExceedMaxLines || shown < label.length -> "tagliata"
      else -> "intera"
    }
  }

  protected fun measure(
    shot: Bitmap,
    bounds: Rect,
    page: String,
    theme: String,
    control: Int,
    labels: String,
    label: String,
    selected: Boolean,
    hash: String = "",
    box: String = "",
    fit: String = "",
  ): F8p28Reading {
    val left = bounds.left.toInt().coerceIn(0, shot.width - 1)
    val right = bounds.right.toInt().coerceIn(left + 1, shot.width)
    val top = bounds.top.toInt().coerceIn(0, shot.height - 1)
    val bottom = bounds.bottom.toInt().coerceIn(top + 1, shot.height)
    val pixels = IntArray((right - left) * (bottom - top))
    shot.getPixels(pixels, 0, right - left, left, top, right - left, bottom - top)
    val lum = FloatArray(pixels.size) { Color(pixels[it]).luminance() }
    val order = lum.indices.sortedBy { lum[it] }
    val ground = lum[order[order.size / 2]]
    val groundColor = pixels[order[order.size / 2]]
    val low = lum[order[order.size / 100]]
    val high = lum[order[order.lastIndex - order.size / 100]]
    val light = (high + .05f) / (ground + .05f)
    val dark = (ground + .05f) / (low + .05f)
    val ink = if (light > dark) high else low
    val extremeLow = lum[order.first()]
    val extremeHigh = lum[order.last()]
    val extreme = maxOf((extremeHigh + .05f) / (ground + .05f), (ground + .05f) / (extremeLow + .05f))
    fun at(alpha: Float): Float {
      val l = Color(blend(onSurface.copy(alpha = alpha), groundColor)).luminance()
      return (maxOf(l, ground) + .05f) / (minOf(l, ground) + .05f)
    }
    return F8p28Reading(page, theme, control, labels, label, selected, maxOf(light, dark), extreme, ink, ground, at(0.85f), at(1f), groundColor, hash,
      box, fit)
  }

  private fun crc(shot: Bitmap, r: Rect): String {
    val left = r.left.toInt().coerceIn(0, shot.width - 1)
    val right = r.right.toInt().coerceIn(left + 1, shot.width)
    val top = r.top.toInt().coerceIn(0, shot.height - 1)
    val bottom = r.bottom.toInt().coerceIn(top + 1, shot.height)
    val pixels = IntArray((right - left) * (bottom - top))
    shot.getPixels(pixels, 0, right - left, left, top, right - left, bottom - top)
    val crc = CRC32()
    val bytes = java.nio.ByteBuffer.allocate(pixels.size * 4)
    bytes.asIntBuffer().put(pixels)
    crc.update(bytes.array())
    return "%08x".format(crc.value)
  }

  /** Il contenitore che scorre in verticale più grande della pagina, se c'è. */
  private fun mainScroll(): SemanticsNode? =
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()
      .filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
      .maxByOrNull { it.size.width.toLong() * it.size.height }

  /**
   * Tutta la pagina: misura quello che si vede (anche il segmentato della barra in alto), poi scorre di quasi uno schermo
   * finché la pagina scorre (al più [steps] volte). Dopo uno scorrimento solo lontano dalla barra in alto (120 dp) e dal
   * bordo in basso (40 dp): il contenuto passato sotto la barra ha il vetro della barra come fondo.
   */
  protected fun readWholePage(page: String, theme: String, steps: Int = 12): List<F8p28Reading> {
    val rows = ArrayList<F8p28Reading>()
    val seen = HashSet<Int>()
    var shot = capture()
    save(shot, "giro-${page.replace(':', '-')}-$theme")
    val window = Rect(0f, 120f * px, shot.width.toFloat(), shot.height - 40f * px)
    rows += readControls(shot, page, theme, seen = seen)
    repeat(steps) { step ->
      val scroll = mainScroll() ?: return rows
      val before = scroll.config[SemanticsProperties.VerticalScrollAxisRange].value()
      val by = window.height - 80f * px
      compose.runOnUiThread { scroll.config[SemanticsActions.ScrollBy].action?.invoke(0f, by) }
      advance(700)
      val after = mainScroll()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value() ?: return rows
      if (abs(after - before) < 1f) return rows
      shot = capture()
      save(shot, "giro-${page.replace(':', '-')}-$theme-${step + 1}")
      rows += readControls(shot, page, theme, window, seen)
    }
    return rows
  }

  companion object {
    /** Le scritte: 4,5:1, come le prove di F7.33 e le regole di F8. */
    const val TextMin = 4.5f

    /**
     * Le scritte sullo sfondo vivo **in scuro**: il 3:1 delle prove del vetro di R4 per le scritte sull'aurora
     * (`R4ElementiGraficaTest.VividSubtitleMin`). Lì sotto la pista c'è un verde acqua di luminanza media (circa 0,2):
     * nemmeno il bianco pieno arriva a 4,5:1 (al più 4,2), e il titolo bianco della pagina stessa misura 3,5:1.
     */
    const val VividDarkMin = 3.0f

    /**
     * R5 (C6, w4 opus 8): sotto questo una voce non si vede. Il giro scriveva 1,00:1 per le voci del Touch Lab e passava
     * lo stesso; ora una voce sotto la soglia, o una parola tagliata senza puntini, fa cadere la pagina.
     */
    const val VisibleMin = 1.5f

    fun needed(theme: String): Float = if (theme == "scuro") VividDarkMin else TextMin
  }
}

/**
 * F8.28 · Il controllo segmentato sugli sfondi vivi (R4, W4 opus 7: «Onde» e «Stelle» a 2,9 e 1,8:1). Le due scene della
 * galleria con uno sfondo vivo sotto un segmentato, nel formato telefono (411 × 891 dp come un S25), in chiaro e in scuro,
 * ogni stile dello sfondo, col vetro vero (verdetti degli shader accettati):
 *  - «sfondi-vivi», la `FluidScreen` con `FluidAmbient(live = …)`: Aurora, Onde, Stelle;
 *  - «traguardo», lo sfondo vivo sotto il canvas della pagina: Stelle (di partenza), Aurora, Onde, col ritmo a 30 Hz;
 *  - una `FluidScreen` dentro `FluidAmbientSurface` con l'aurora (il fondale di tutta la finestra).
 *
 * Dove l'engine sa che sotto c'è lo sfondo vivo (le due `FluidScreen`), ogni voce, scelta e non scelta, deve fare almeno
 * 4,5:1 col suo fondo in chiaro e 3:1 in scuro ([VividDarkMin]). Nel traguardo lo sfondo lo dipinge la scena dietro il
 * canvas, e lì basta il 3:1. Le catture `vivi-*.png` e la tabella `vivi.tsv` vanno in `sample/build/reports/f8-28/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class F8p28SegmentedLiveTest : F8p28SegmentBase() {
  @Test fun sfondiViviLeVociSiLeggono() {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      for ((scene, styles) in listOf("sfondi-vivi" to listOf("Aurora", "Onde", "Stelle"), "traguardo" to listOf("Stelle", "Aurora", "Onde"))) {
        mountScene(scene, dark)
        styles.forEachIndexed { i, style ->
          if (i > 0) choose(style)
          // L'aurora della pagina vera si sposta (l'alone più svelto fa un giro in circa 45 s): quattro istanti.
          val moments = if (scene == "sfondi-vivi" && style == "Aurora") AuroraMoments else listOf(0)
          for (moment in moments) {
            if (moment > 0) advance(AuroraStepMillis)
            val name = if (moment > 0) "$style +${moment}s" else style
            val shot = capture()
            save(shot, "vivi-$scene-${style.lowercase()}${if (moment > 0) "-${moment}s" else ""}-${theme(dark)}")
            rows += readControls(shot, "$scene · $name", theme(dark))
          }
        }
      }
      mountPage(dark) { LiveSurfacePage() }
      val shot = capture()
      save(shot, "vivi-superficie-viva-${theme(dark)}")
      rows += readControls(shot, "superficie-viva · Aurora", theme(dark))
    }
    write(rows, "vivi.tsv")
    println("F8.28 sfondi vivi:\n" + rows.joinToString("\n"))
    assertTrue("nessuna voce misurata", rows.size >= 2 * (3 * (2 + AuroraMoments.size) + 3 * 7 + 3))
    val (handMade, known) = rows.partition { it.page.startsWith("traguardo") }
    val weak = known.filter { it.ratio < needed(it.theme) }
    assertTrue("voci sotto ${TextMin}:1 in chiaro o ${VividDarkMin}:1 in scuro:\n" + weak.joinToString("\n"), weak.isEmpty())
    // Il traguardo dipinge lo sfondo vivo da sé, dietro il canvas: l'engine non lo sa e lì resta il grigio del tema, che
    // in chiaro fa 4,2:1 come su ogni pagina (la pista è chiara). Non deve scendere sotto il minimo dello scuro.
    val weakHandMade = handMade.filter { it.ratio < VividDarkMin }
    assertTrue("traguardo sotto ${VividDarkMin}:1:\n" + weakHandMade.joinToString("\n"), weakHandMade.isEmpty())
  }

  /**
   * Lo sfondo vivo dipinto per tutta la finestra (`FluidAmbientSurface`, la strada delle pagine a più colonne): la
   * `FluidScreen` dentro non ha un fondale suo e il segmentato sta sullo stesso canvas vivo.
   */
  @Composable
  private fun LiveSurfacePage() {
    FluidAmbientSurface(FluidAmbient(FluidHeroTone.PrimaryToSecondary, FluidHeroMotif.Glow, live = FluidLiveBackground.Aurora)) {
      FluidScreen(title = "Superficie viva", subtitle = "F8.28 · FluidAmbientSurface", onBack = {}) {
        item(key = "scelta") {
          var chosen by remember { mutableIntStateOf(0) }
          FluidSegmentedControl(
            options = SurfaceLabels.indices.toList(),
            selected = chosen,
            onSelect = { chosen = it },
            modifier = Modifier.fillMaxWidth(),
            label = { SurfaceLabels[it] },
          )
        }
      }
    }
  }

  private companion object {
    val AuroraMoments = listOf(0, 15, 30, 45)
    const val AuroraStepMillis = 15_000L
    val SurfaceLabels = listOf("Giorno", "Settimana", "Mese")
  }
}

/**
 * F8.28 · Lo stesso nel formato del tablet: il Tab S9 è 800 × 1280 dp in verticale e 1280 × 800 in orizzontale. L'aurora
 * si allunga con la pagina, e in verticale i suoi aloni passano proprio dietro la pista: è lì che il giro nella finestra
 * alta (411 × 1600 dp) ha trovato il caso peggiore dello scuro (con l'inchiostro all'85%, 2,8:1). L'aurora in quattro
 * istanti, in chiaro e in scuro, con le soglie di [F8p28SegmentedLiveTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class F8p28SegmentedLiveTabletTest : F8p28SegmentBase() {
  @Test @Config(qualifiers = "it-rIT-w800dp-h1280dp-xhdpi")
  fun inVerticaleLeVociSiLeggono() = aurora("verticale")

  @Test @Config(qualifiers = "it-rIT-w1280dp-h800dp-xhdpi")
  fun inOrizzontaleLeVociSiLeggono() = aurora("orizzontale")

  private fun aurora(orientation: String) {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      mountScene("sfondi-vivi", dark)
      for (moment in listOf(0, 15, 30, 45)) {
        if (moment > 0) advance(15_000L)
        val shot = capture()
        save(shot, "tablet-$orientation-aurora${if (moment > 0) "-${moment}s" else ""}-${theme(dark)}")
        rows += readControls(shot, "tablet $orientation · Aurora${if (moment > 0) " +${moment}s" else ""}", theme(dark))
      }
    }
    write(rows, "tablet-$orientation.tsv")
    println("F8.28 tablet $orientation:\n" + rows.joinToString("\n"))
    assertTrue("nessuna voce misurata", rows.size >= 2 * 4 * 3)
    val weak = rows.filter { it.ratio < needed(it.theme) }
    assertTrue("voci sotto ${TextMin}:1 in chiaro o ${VividDarkMin}:1 in scuro:\n" + weak.joinToString("\n"), weak.isEmpty())
  }
}

/**
 * F8.28 · Il giro di tutte le pagine col controllo segmentato: le scene di «Elementi nuovi» che ne hanno uno e le pagine
 * della galleria che lo usano, in chiaro e in scuro, scorrendo fino in fondo. Misura ogni voce e prende l'impronta dei
 * pixel di ogni controllo (`giro/<pagina>.tsv`, catture `giro-*.png`): il confronto fra due giri dice quali pagine
 * sono cambiate. Gira solo con `F8P28_GIRO` nell'ambiente: sono 45 pagine, novanta montaggi (al PC, il 28/11, circa un
 * minuto). Le tre scene audio di F8.13 al PC non si montano ([F8p28Pages.NotOnPc]); Controlli e Playground si misurano col
 * vetro di ripiego ([F8p28Pages.Fallback]).
 *
 * La finestra è alta (411 × 1600 dp) perché le pagine stiano quasi tutte in uno o due schermi.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h1600dp-xhdpi")
class F8p28SegmentedSweepTest(private val page: String) : F8p28SegmentBase() {
  @Test fun ogniVoceMisurata() {
    assumeTrue("solo col giro di F8.28 (F8P28_GIRO)", System.getenv("F8P28_GIRO") != null)
    // Le lastre fuse di queste pagine al PC non si disegnano col vetro Liquid («program is too large»): il vetro di
    // ripiego, che basta a dire se fra due giri cambia qualcosa.
    if (page in F8p28Pages.Fallback) FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      if (page.startsWith("galleria:")) mountPage(dark) { F8p28GalleryPage(page) } else mountScene(page, dark)
      F8p28Pages.OpenFirst[page]?.let { row ->
        val node = compose.onAllNodes(hasText(row) and hasClickAction()).fetchSemanticsNodes().first()
        compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
        advance(1_600)
      }
      rows += readWholePage(page, theme(dark))
    }
    write(rows, "giro/${page.replace(':', '-')}.tsv")
    println("F8.28 giro $page: ${rows.size} voci\n" + rows.joinToString("\n"))
    // R5 (C6, w4 opus 8): la tabella non basta. Una voce che non si vede o una parola persa in silenzio fa cadere la pagina.
    val unseen = rows.filter { it.ratio < VisibleMin }
    assertTrue("voci che non si vedono (sotto ${VisibleMin}:1):\n" + unseen.joinToString("\n"), unseen.isEmpty())
    val cut = rows.filter { it.fit == "tagliata" }
    assertTrue("parole tagliate senza puntini:\n" + cut.joinToString("\n"), cut.isEmpty())
  }

  companion object {
    @JvmStatic
    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    fun pages(): List<Array<Any>> = (F8p28Pages.Scenes - F8p28Pages.NotOnPc + F8p28Pages.Gallery).map { arrayOf<Any>(it) }
  }
}

/** Dove si usa il controllo segmentato nella galleria (F8.28): l'elenco viene dai sorgenti di `sample`. */
object F8p28Pages {
  /** Le scene di «Elementi nuovi» che compongono un `FluidSegmentedControl`. */
  val Scenes = listOf(
    "ruota-timer", "ruota-ora", "ruota-data", "ghiera-raddrizza", "ghiera-valori", "intervallo",
    "sezioni",
    "festa-voto", "festa-installa", "simboli-tavola", "simboli-app",
    "andamento-voti", "spazio-mese", "ascolto-settimane", "quadrante-assenze", "quadrante-forme",
    "colore-widget", "pagina-brano",
    "calendario-giorni", "calendario-intervallo", "capsula-data", "ripeti",
    "dati-nel-testo", "dati-mail-markdown",
    "condividi-voto",
    "sfondi-vivi", "traguardo",
    "onda-audio", "riproduzione-sistema", "ascolto-paragrafo",
    "accesso-foto", "allegati-piu", "allegati-tastiera",
    "attivita-fuori",
    "rete-capsula", "trasferimenti",
    "sync-due-dispositivi", "sync-conflitto", "sync-fermo",
    "widget-vetrina", "wear-tile",
  )

  /** Le pagine della galleria fuori da «Elementi nuovi» (i Controlli comprendono il Touch Lab e l'Haptic Lab). */
  val Gallery = listOf(
    "galleria:controlli", "galleria:tutto-in-vetro", "galleria:liste-lunghe", "galleria:liste-campi", "galleria:playground",
    "galleria:pagine", "galleria:testo-ricco",
  )

  /**
   * Le scene che al PC non si montano: il servizio dei media non parte in Robolectric (`ComponentName` nullo), come aveva
   * già visto la review R4 per F8.13. Restano nell'elenco ([Scenes]) e si guardano sul tablet.
   */
  val NotOnPc = setOf("onda-audio", "riproduzione-sistema", "ascolto-paragrafo")

  /** Le pagine misurate col vetro di ripiego: hanno lastre fuse che il compilatore AGSL di Robolectric rifiuta. */
  val Fallback = setOf("galleria:controlli", "galleria:playground")

  /** La riga da toccare prima della misura: in «Pagine» il segmentato sta nella pagina C. */
  val OpenFirst = mapOf("galleria:pagine" to "Apri C")
}

@Composable
internal fun F8p28GalleryPage(id: String) {
  when (id) {
    "galleria:controlli" -> ControlsTab(bottomInset = 0.dp)
    "galleria:tutto-in-vetro" -> F8p28AsInGallery("Tutto in vetro", FluidAmbient(FluidHeroTone.Primary, FluidHeroMotif.Dots)) {
      AllGlassDemo()
    }
    "galleria:liste-lunghe" -> LongListsDemo()
    "galleria:liste-campi" -> ListsFormsPage(bottomInset = 0.dp, onBack = {})
    "galleria:playground" -> PlaygroundTab(bottomInset = 0.dp)
    "galleria:pagine" -> PagesDemo()
    "galleria:testo-ricco" -> F8p28AsInGallery("Testo ricco", FluidAmbient(FluidHeroTone.Primary, FluidHeroMotif.Cards)) {
      RichTextDemo(rememberRichTextDemoStates())
    }
    else -> error("pagina sconosciuta: $id")
  }
}

/**
 * R5 (C6, `muse.md` 5): la demo dentro la sua pagina, come la monta la galleria (`AllGlassPage` in `GalleryActivity`,
 * `SectionsPage` in `NewComponentPages`): la `FluidScreen` con il fondale ambientale. Montata da sola la demo stava sul fondo
 * della finestra, bianco anche in scuro, e il giro di F8.28 misurava «Testo ricco» a 2,2:1 su un fondo che nessuno vede.
 */
@Composable
internal fun F8p28AsInGallery(title: String, ambient: FluidAmbient, demo: @Composable () -> Unit) {
  FluidScreen(title = title, onBack = {}, ambient = remember { ambient }) {
    item(key = "demo") { demo() }
  }
}
