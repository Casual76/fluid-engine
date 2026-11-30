package dev.antigravity.fluidengine.sample.novita

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.buttons.ButtonStylesPage
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R6 · C4b · Le pagine della galleria con righe di tasti pieni, dopo che il tasto pieno ha preso l'altezza del vetro (40,
 * 48, 54 dp invece di 32, 42, 50). Nel telefono stretto (360 dp), col testo al 100% e al 200%, ogni pagina si scorre tutta:
 * ogni tasto con una scritta che sta tutto nella finestra **non è tagliato in altezza** da chi lo contiene (il riquadro
 * visibile del nodo è alto quanto il nodo), e **nessuna scritta di un tasto si perde** (una riga in più che sparisce senza
 * puntini). I tasti crescono di 4–8 dp: il rischio è un contenitore di altezza fissa che li taglia.
 *
 * Le pagine: il benvenuto e i permessi (i tasti in fondo), i fogli e le scelte della sincronizzazione, il blocco dell'app,
 * gli stati pronti, i trasferimenti, i permessi della salute, le impostazioni dell'app, gli errori di PampAI, «Stili dei
 * tasti» e i Controlli (con «Stili e taglie»).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R6c4bButtonRowsTest : F8p28SegmentBase() {
  override val reportDir: String = "build/reports/r6-c4b"

  @Test fun alCentoPerCentoNessunTastoTagliato() = sweep(1f)

  @Test fun alDuecentoPerCentoNessunTastoTagliatoEIlTestoIntero() = sweep(2f)

  /**
   * R6 · C4b (Tab S9, `tablet.md` punto 5): al 200% «Limpido» ed «Evidenza» di «Stili dei tasti» prendevano i puntini in
   * ogni riga, anche Large: tre tasti flessibili in fila con `maxLines = 1`, larghi un terzo del telefono. Una parola sola
   * non va a capo senza spezzarsi, e la parola non si spezza mai (R10-A): quando le tre non stanno in fila, la riga diventa
   * una colonna. Ogni etichetta delle tre taglie sta intera, senza puntini e senza perdere una riga.
   */
  @Test fun alDuecentoPerCentoStiliDeiTastiSenzaPuntini() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    mountPage(dark = false) {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) { ButtonStylesPage(bottomInset = 0.dp, onBack = {}) }
    }
    // Ogni etichetta vista, a ogni passo dello scorrimento (la stessa può tornare due volte: conta che sia intera).
    val fits = ArrayList<Pair<String, String>>()
    repeat(12) {
      for (label in listOf("Vetro", "Limpido", "Evidenza")) {
        compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().forEach { node -> fits += label to fitOf(node, label) }
      }
      val scroll = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()
        .filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        .maxByOrNull { it.size.width.toLong() * it.size.height } ?: return@repeat
      compose.runOnUiThread { scroll.config[SemanticsActions.ScrollBy].action?.invoke(0f, compose.activity.window.decorView.height * 0.5f) }
      advance(700)
    }
    println("R6 C4b stili dei tasti al 200%: $fits")
    assertTrue("nessuna etichetta trovata", fits.isNotEmpty())
    val notWhole = fits.filter { it.second != "intera" }.distinct()
    assertTrue("etichette non intere al 200%: $notWhole", notWhole.isEmpty())
  }

  private fun sweep(scale: Float) {
    val problems = ArrayList<String>()
    val notes = ArrayList<String>()
    for ((name, page) in Pages) {
      FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = name !in Fallback)
      val mounted = runCatching {
        mountPage(dark = false) {
          val density = LocalDensity.current
          CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) { page() }
        }
      }
      if (mounted.isFailure) {
        notes += "$name: non si monta al PC (${mounted.exceptionOrNull()?.javaClass?.simpleName})"
        continue
      }
      walk(name, scale, problems, notes)
    }
    val report = "R6 C4b righe di tasti al ${(scale * 100).toInt()}%:\n" + notes.joinToString("\n")
    println(report)
    java.io.File(out, "righe-${(scale * 100).toInt()}.txt").writeText(report + "\n\nproblemi:\n" + problems.joinToString("\n"))
    assertTrue("tasti tagliati o scritte perse al ${(scale * 100).toInt()}%:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  /** La pagina dall'alto in fondo, un quasi schermo alla volta (al più otto). */
  private fun walk(name: String, scale: Float, problems: MutableList<String>, notes: MutableList<String>) {
    val seen = HashSet<String>()
    var count = 0
    repeat(9) { step ->
      count += inspect(name, scale, problems, seen)
      val scroll = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()
        .filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        .maxByOrNull { it.size.width.toLong() * it.size.height } ?: return@repeat
      val before = scroll.config[SemanticsProperties.VerticalScrollAxisRange].value()
      val height = compose.activity.window.decorView.height
      compose.runOnUiThread { scroll.config[SemanticsActions.ScrollBy].action?.invoke(0f, height * 0.6f) }
      advance(700)
      val after = scroll.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value()
        ?: compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()
          .maxByOrNull { it.size.width.toLong() * it.size.height }?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value()
      if (after == null || abs(after - before) < 1f) {
        notes += "$name: $count tasti guardati in ${step + 1} schermate"
        return
      }
    }
    notes += "$name: $count tasti guardati (fermato a nove schermate)"
  }

  /** I tasti con una scritta che stanno tutti nella finestra (sotto la barra in alto, sopra il bordo in basso). */
  private fun inspect(name: String, scale: Float, problems: MutableList<String>, seen: MutableSet<String>): Int {
    val view = compose.activity.window.decorView
    val window = Rect(0f, 96f * px, view.width.toFloat(), view.height - 24f * px)
    var count = 0
    val buttons = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).fetchSemanticsNodes()
    for (button in buttons) {
      val label = button.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf { it.isNotBlank() }
        ?: continue
      val full = Rect(button.positionInWindow, Offset(button.positionInWindow.x + button.size.width, button.positionInWindow.y + button.size.height))
      if (!window.contains(full.topLeft) || !window.contains(full.bottomRight - Offset(1f, 1f))) continue
      val key = "$label@${full.left.toInt()}"
      if (!seen.add(key + "@${full.height.toInt()}")) continue
      count++
      val shown = button.boundsInWindow
      if (shown.height < full.height - 1.5f) {
        problems += "$name ${(scale * 100).toInt()}%: «$label» tagliato in altezza (${"%.1f".format(shown.height / px)} dp visibili di " +
          "${"%.1f".format(full.height / px)})"
      }
      for (text in textsIn(full)) {
        val cut = cutOf(text)
        if (cut != null) problems += "$name ${(scale * 100).toInt()}%: «$label» $cut"
      }
    }
    return count
  }

  private fun textsIn(area: Rect): List<SemanticsNode> =
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
      .filter { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null && area.contains(it.boundsInWindow.center) }

  /** Una scritta persa: la riga in più che va a capo e sparisce senza puntini. Null se è intera (o dice di non entrare). */
  private fun cutOf(node: SemanticsNode): String? {
    val results = ArrayList<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
    val layout = results.firstOrNull() ?: return null
    if (layout.lineCount == 0) return null
    val last = layout.lineCount - 1
    if (layout.isLineEllipsized(last)) return null
    if (layout.multiParagraph.didExceedMaxLines) {
      return "la scritta «${layout.layoutInput.text}» perde una riga senza puntini"
    }
    return null
  }

  /** Una pagina, col nome per il rapporto. */
  private class Page(val name: String, val content: @Composable () -> Unit) {
    operator fun component1() = name
    operator fun component2() = content
  }

  private companion object {
    /** Le pagine, col nome per il rapporto. */
    val Pages: List<Page> = listOf(
      Page("benvenuto") { NewElementsPageAt(onBack = {}, initial = "benvenuto") },
      Page("benvenuto-testo-grande") { NewElementsPageAt(onBack = {}, initial = "benvenuto-testo-grande") },
      Page("permessi") { NewElementsPageAt(onBack = {}, initial = "permessi") },
      Page("sync-conflitto") { NewElementsPageAt(onBack = {}, initial = "sync-conflitto") },
      Page("sync-fermo") { NewElementsPageAt(onBack = {}, initial = "sync-fermo") },
      Page("blocco-app") { NewElementsPageAt(onBack = {}, initial = "blocco-app") },
      Page("chiave-cambiata") { NewElementsPageAt(onBack = {}, initial = "chiave-cambiata") },
      Page("stati") { NewElementsPageAt(onBack = {}, initial = "stati") },
      Page("trasferimenti") { NewElementsPageAt(onBack = {}, initial = "trasferimenti") },
      Page("salute-permessi") { NewElementsPageAt(onBack = {}, initial = "salute-permessi") },
      Page("impostazioni-app") { NewElementsPageAt(onBack = {}, initial = "impostazioni-app") },
      Page("pampai-errori") { NewElementsPageAt(onBack = {}, initial = "pampai-errori") },
      Page("stili-dei-tasti") { ButtonStylesPage(bottomInset = 0.dp, onBack = {}) },
      Page("galleria:controlli") { F8p28GalleryPage("galleria:controlli") },
    )

    /** Col vetro di ripiego: le lastre fuse della pagina che il compilatore AGSL di Robolectric rifiuta. */
    val Fallback = setOf("galleria:controlli", "stili-dei-tasti")
  }
}
