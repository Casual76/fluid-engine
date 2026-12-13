package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarDeclaration
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.buildFluidToolbar
import dev.antigravity.fluidengine.ui.page.FluidPageBarRegistry
import dev.antigravity.fluidengine.ui.page.FluidPageBarSlot
import dev.antigravity.fluidengine.ui.page.fluidBarTitleCeded
import dev.antigravity.fluidengine.ui.page.fluidBarTitleLargeCopyAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36-G · Il titolo della pagina e la barra in alto:
 *
 * - **E-105** (Pampa Archive): una `FluidScreen(title = "Sfoglia")` senza `toolbar { }` in un host delle pagine, con
 *   un'attività in corso. La barra dell'host mette la pillola al posto del titolo agganciato e ne toglie la copia; la pagina
 *   lo deduceva dalla sola barra dichiarata (che non ha), e il titolo grande andava a zero con lei: spariva del tutto.
 * - **MG-05** (MyCloud Gallery) e **FT-02b** (Fluid Transit): al 200% il titolo agganciato si tagliava nella riga da 46 dp,
 *   col sottotitolo (che gli toglieva 16 dp) e senza (la sua riga ne faceva 51 col ridimensionamento lineare).
 * - **`largeTitleMaxLines`** (Pampa Mail): il titolo grande di una pagina di lettura può avere più di due righe.
 * - **M-144** (Pampa Mail): la ✕ del campo si distingue dalle altre chiusure.
 *
 * Sul JVM la scala del testo è lineare (`Density(2f, 2f)`); sul telefono, da Android 14, la curva la comprime e i numeri
 * sono più piccoli: le regole valgono a maggior ragione.
 */
class R36GChromeTitleTest {

  // ---- E-105 -------------------------------------------------------------------------------------------------------

  private fun principal(): FluidToolbarDeclaration = buildFluidToolbar(null) {
    button("count", Icons.Filled.Close, "3 selezionati", {}, placement = FluidToolbarPlacement.Principal)
  }

  private fun plain(): FluidToolbarDeclaration = buildFluidToolbar(null) {
    button("share", Icons.Filled.Close, "Condividi", {})
  }

  private fun slot(page: Any = "sfoglia"): FluidPageBarSlot {
    val registry: FluidPageBarRegistry = mutableStateMapOf()
    return FluidPageBarSlot(page, registry)
  }

  @Test fun `E-105 la pagina senza toolbar con la pillola dell'host tiene il suo titolo grande`() {
    val page = slot()
    // Quello che la barra dell'host scrive per una pagina di sempre con l'attività in corso (BarTitle, F6B.10).
    page.titleCeded = fluidBarTitleCeded(toolbar = null, activityTakesTitle = true)
    assertTrue("la barra dell'host cede il titolo alla pillola", page.titleCeded)
    assertTrue(
      "senza toolbar il titolo grande deve restare (standsAlone): le due copie andavano a zero insieme",
      fluidScreenTitleCeded(toolbar = null, pageBar = page),
    )
  }

  @Test fun `E-105 il titolo grande e la copia della barra non spariscono mai insieme`() {
    val toolbars = listOf<FluidToolbarDeclaration?>(null, plain(), principal())
    assertTrue("precondizione: un elemento Principal occupa il centro", principal().hasPrincipal)
    assertFalse(plain().hasPrincipal)
    for (toolbar in toolbars) for (activity in listOf(false, true)) {
      val page = slot()
      val barHidesDockedCopy = fluidBarTitleCeded(toolbar, activity)
      page.titleCeded = barHidesDockedCopy
      val largeStandsAlone = fluidScreenTitleCeded(toolbar, page)
      assertEquals(
        "toolbar=${toolbar?.hasPrincipal}, attività=$activity: il titolo grande sta da solo se e solo se la barra cede il suo",
        barHidesDockedCopy,
        largeStandsAlone,
      )
    }
  }

  @Test fun `E-105 la pagina in una scheda di FluidTabPages legge il posto dell'host`() {
    val host = slot("zone")
    val tabs: FluidPageBarRegistry = mutableStateMapOf()
    val tab = host.tabSlot("posta", tabs)
    assertSame(host, tab.host)
    host.titleCeded = true
    assertTrue(fluidScreenTitleCeded(toolbar = null, pageBar = tab))
    host.titleCeded = false
    assertFalse("senza attività il titolo torna alla trasformazione di sempre", fluidScreenTitleCeded(null, tab))
  }

  /**
   * Review R36-G, punto 1: con le animazioni accese, la pillola che entra su una pagina col titolo ancora grande. Il titolo
   * grande nella lista compare (standsAlone) nel fotogramma in cui la barra cede; la copia della barra, se uscisse col suo
   * scambio sfocato di 0,2 s, resterebbe visibile sopra di lui: due titoli sovrapposti. All'uscita della pillola il contrario.
   */
  @Test fun `E-105 con le animazioni la copia della barra e il titolo grande si scambiano nello stesso fotogramma`() {
    val frames = 12
    for (progress in listOf(0f, 0.3f, 0.7f, 0.99f)) {
      for (entering in listOf(true, false)) {
        for (frame in 0..frames) {
          val ceded = entering
          // Lo scambio sfocato della barra (F6B.1) dura più fotogrammi: a metà la copia è ancora mezza visibile.
          val handoff = if (entering) frame / frames.toFloat() else 1f - frame / frames.toFloat()
          val handoffAlpha = 1f - handoff
          val bar = fluidBarTitleLargeCopyAlpha(ceded, morphs = true, collapseProgress = progress) ?: handoffAlpha
          val list = expandedTitleAlpha(progress = progress, morphing = !ceded, reducedMotion = false)
          val visible = (if (bar > 0.02f) 1 else 0) + (if (list > 0.02f) 1 else 0)
          assertTrue(
            "progress=$progress, ${if (entering) "entra" else "esce"} la pillola, fotogramma $frame: barra $bar, lista $list",
            visible <= 1,
          )
        }
      }
    }
    // Agganciata la copia della barra è chrome: lo scambio sfocato di sempre.
    assertEquals(null, fluidBarTitleLargeCopyAlpha(ceded = true, morphs = true, collapseProgress = 1f))
    assertEquals(null, fluidBarTitleLargeCopyAlpha(ceded = true, morphs = false, collapseProgress = 0f))
    assertEquals(0f, fluidBarTitleLargeCopyAlpha(ceded = true, morphs = true, collapseProgress = 0f))
    assertEquals(1f, fluidBarTitleLargeCopyAlpha(ceded = false, morphs = true, collapseProgress = 0f))
  }

  @Test fun `E-105 fuori da un host e senza centro occupato non cambia niente`() {
    assertFalse(fluidScreenTitleCeded(toolbar = null, pageBar = null))
    assertFalse(fluidScreenTitleCeded(toolbar = plain(), pageBar = null))
    assertTrue("F8.73: il conteggio della selezione come prima", fluidScreenTitleCeded(toolbar = principal(), pageBar = null))
  }

  // ---- MG-05 e FT-02b ----------------------------------------------------------------------------------------------

  /** Il titolo grande della 4.0 ([FluidType] displayLarge): 34 su 41, Bold. */
  private val displayLarge = TextStyle(fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)

  /** Il sottotitolo della barra (bodySmall): 13 su 18. */
  private val bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)

  private val row = FluidScreenDefaults.ControlRowHeight.value

  @Test fun `MG-05 a fontScale 1 il sottotitolo sta sotto il titolo agganciato come prima`() {
    val density = Density(2f, 1f)
    val title = fluidStyleLineDp(fluidCompactTitleStyle(displayLarge, density), density)
    val subtitle = fluidStyleLineDp(bodySmall, density)
    assertEquals(25.42f, title, 0.01f)
    assertTrue(fluidDockedSubtitleShown(1f, title, subtitle))
  }

  @Test fun `MG-05 al 200 per cento la barra compatta mostra il solo titolo`() {
    val density = Density(2f, 2f)
    val title = fluidStyleLineDp(fluidCompactTitleStyle(displayLarge, density), density)
    val subtitle = fluidStyleLineDp(bodySmall, density)
    assertFalse("titolo $title dp + sottotitolo $subtitle dp in una riga da $row dp", fluidDockedSubtitleShown(2f, title, subtitle))
    // Oltre 1,25 si toglie anche se le due righe, per assurdo, ci starebbero.
    assertFalse(fluidDockedSubtitleShown(1.3f, 10f, 10f))
    // E sotto 1,25 si toglie se le due righe sforano la riga.
    assertFalse(fluidDockedSubtitleShown(1.2f, 30f, 20f))
    assertTrue(fluidDockedSubtitleShown(1.2f, 26f, 20f))
  }

  @Test fun `FT-02b a fontScale 1 lo stile agganciato e' quello di prima`() {
    val density = Density(2.625f, 1f)
    val before = displayLarge.copy(fontSize = 34.sp * 0.62f, lineHeight = 41.sp * 0.62f, letterSpacing = (-0.4).sp * 0.62f)
    assertEquals(before, fluidCompactTitleStyle(displayLarge, density))
    assertEquals(1f, fluidDockedTitleScale(25.42f), 0f)
  }

  @Test fun `FT-02b al 200 per cento il titolo agganciato sta nella riga della barra con l'aria sopra e sotto`() {
    for (scale in listOf(1.5f, 1.75f, 2f)) {
      val density = Density(2.625f, scale)
      val style = fluidCompactTitleStyle(displayLarge, density)
      val line = fluidStyleLineDp(style, density)
      assertTrue("a ${scale}x la riga del titolo agganciato fa $line dp (max ${FluidDockedTitleMaxLine.value})",
        line <= FluidDockedTitleMaxLine.value + 0.05f)
      // Né il titolo esce dalla riga dei tasti, né sfiora la prima riga della lista sotto la barra.
      val bottom = (row + line) / 2f
      assertTrue("il fondo del titolo ($bottom dp) resta ${FluidDockedTitleBreath.value} dp sopra la fine della riga",
        bottom <= row - FluidDockedTitleBreath.value + 0.05f)
      // La taglia scende con l'interlinea: le lettere restano nella loro riga.
      val ratio = style.lineHeight.value / style.fontSize.value
      assertEquals(41f / 34f, ratio, 0.01f)
    }
  }

  /** Una densità a scala del testo lineare: quella di prima di Android 14, o oltre l'ultima tabella della curva. */
  private class LinearDensity(override val density: Float, override val fontScale: Float) : Density {
    override fun TextUnit.toDp(): Dp = Dp(value * fontScale)
    override fun Dp.toSp(): TextUnit = (value / fontScale).sp
  }

  @Test fun `FT-02b con la scala lineare il titolo agganciato non esce dalla riga (51 dp senza tetto)`() {
    val density = LinearDensity(2.625f, 2f)
    val untouched = 41f * 0.62f * 2f
    assertTrue("senza tetto la riga sarebbe $untouched dp", untouched > FluidScreenDefaults.ControlRowHeight.value)
    val style = fluidCompactTitleStyle(displayLarge, density)
    val line = fluidStyleLineDp(style, density)
    assertEquals(FluidDockedTitleMaxLine.value, line, 0.05f)
    assertEquals(41f / 34f, style.lineHeight.value / style.fontSize.value, 0.01f)
    assertEquals(38f / untouched, fluidDockedTitleScale(untouched), 1e-4f)
    // E il sottotitolo, a maggior ragione, resta nella lista.
    assertFalse(fluidDockedSubtitleShown(2f, line, fluidStyleLineDp(bodySmall, density)))
  }

  @Test fun `FT-02b la striscia della barra arriva sotto la riga dei tasti anche al 200 per cento`() {
    // La fascia (bordo dello scorrimento o vetro di ripiego) copre la riga intera e arriva oltre: un titolo che sta nella
    // riga sta sempre sopra il velo, mai sulla lista nitida.
    for (edge in listOf(true, false)) {
      val chrome = fluidTopBarChromeHeight(24.dp, edge)
      assertTrue(chrome > 24.dp + FluidScreenDefaults.ControlRowHeight)
    }
    assertEquals(38f, FluidDockedTitleMaxLine.value, 0f)
  }

  // ---- largeTitleMaxLines ------------------------------------------------------------------------------------------

  /**
   * Review R36-G, punto 2: le chiamate della R35 compilano tutte (questa funzione è la prova: non compila se una firma
   * manca o se due sono ambigue), compresa quella per posizione con `content` fra le parentesi.
   */
  @Suppress("unused")
  @Composable
  private fun ScreensAsWrittenBefore() {
    FluidScreen(
      "Sfoglia", Modifier, null, null, {}, emptyList(), rememberLazyListState(), false, null,
      FluidScreenDefaults.HorizontalPadding, FluidScreenDefaults.ContentMaxWidth, FluidScreenDefaults.ItemSpacing, 0.dp,
      null, {}, null, null, null, FluidBarMinimizeBehavior.Automatic, true, { item { } },
    )
    FluidScreen(title = "Sfoglia", content = { item { } })
    FluidScreen(title = "Sfoglia") { item { } }
    FluidScreen("Sfoglia", subtitle = "12 file") { item { } }
    FluidScreen(title = "Un oggetto lungo che va a capo più volte", largeTitleMaxLines = 4) { item { } }
    FluidScreen(title = "Oggetto", largeTitleMaxLines = 3, content = { item { } })
  }

  @Test fun `le firme di FluidScreen ci sono, quella di prima con la sua firma JVM`() {
    // I parametri Dp storpiano il nome JVM (`FluidScreen-xxxxxxx`): quello di prima resta quello della R35.
    // R38 · P-77: una terza firma, con `topVeilWithIme` (un parametro in più di quella della R36); le due di prima restano.
    val screens = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidScreenKt").methods
      .filter { it.name == "FluidScreen" || it.name.startsWith("FluidScreen-") }
    val arities = screens.map { it.parameterCount }.toSet()
    assertEquals("la firma di prima, quella con largeTitleMaxLines e quella con topVeilWithIme: $arities", 3, arities.size)
    assertEquals(2, arities.max() - arities.min())
    // I nomi JVM delle due firme di prima (verificati con javap alla base `cf4862a0`): un tipo cambiato in una di loro
    // cambierebbe il nome e romperebbe le app compilate prima, anche con lo stesso numero di parametri.
    val names = screens.map { it.name }.toSet()
    assertTrue("la firma della R35: $names", "FluidScreen-Mw9frCY" in names)
    assertTrue("la firma della R36 con largeTitleMaxLines: $names", "FluidScreen-eozE2JU" in names)
  }

  @Test fun `il titolo grande tiene due righe di serie e quante ne chiede una pagina di lettura`() {
    assertEquals(2, FluidScreenDefaults.LargeTitleMaxLines)
    assertEquals(2, fluidLargeTitleMaxLines(FluidScreenDefaults.LargeTitleMaxLines))
    assertEquals(4, fluidLargeTitleMaxLines(4))
    assertEquals(Int.MAX_VALUE, fluidLargeTitleMaxLines(Int.MAX_VALUE))
    assertEquals("almeno una riga", 1, fluidLargeTitleMaxLines(0))
  }

  // ---- M-144 -------------------------------------------------------------------------------------------------------

  private class Calls {
    val log = ArrayList<String>()
  }

  private fun spec(calls: Calls) = FluidSearchSpec.search(
    query = "fattura",
    onQueryChange = { calls.log += "query:$it" },
    active = true,
    onActiveChange = { calls.log += "active:$it" },
    onSearch = { calls.log += "search" },
    onCloseClick = { calls.log += "closeClick" },
  )

  @Test fun `M-144 la X dice all'app che e' la X prima di chiudere`() {
    val calls = Calls()
    val spec = spec(calls)
    fluidSearchCloseKey(spec) { spec.onActiveChange?.invoke(false) }
    assertEquals(listOf("closeClick", "active:false"), calls.log)
  }

  @Test fun `M-144 tastiera Indietro e invio chiudono senza onCloseClick`() {
    val calls = Calls()
    val spec = spec(calls)
    val close = { spec.onActiveChange?.invoke(false); Unit }
    // La tastiera che scende e Indietro: la chiusura di sempre (`currentClose`, `FluidBackHandler`).
    close()
    close()
    // L'invio della ricerca: chiama onSearch e chiude (FluidSearchSubmit.Close).
    fluidSearchSubmit(spec, close)
    assertEquals(listOf("active:false", "active:false", "search", "active:false"), calls.log)
    assertFalse(calls.log.contains("closeClick"))
  }

  @Test fun `M-144 senza onCloseClick la X chiude e basta, e la firma di prima resta`() {
    val calls = Calls()
    val spec = FluidSearchSpec(query = "", onQueryChange = {}, active = true, onActiveChange = { calls.log += "active:$it" })
    assertEquals(null, spec.onCloseClick)
    fluidSearchCloseKey(spec) { spec.onActiveChange?.invoke(false) }
    assertEquals(listOf("active:false"), calls.log)
    // I preset di ricerca la portano; gli altri campi la prendono con `copy`.
    val noop: () -> Unit = {}
    assertSame(noop, FluidSearchSpec.search("", {}, onCloseClick = noop).onCloseClick)
    assertSame(noop, FluidSearchSpec.note("", {}).copy(onCloseClick = noop).onCloseClick)
  }

  /** Review R36-G, punto 4: la lambda in coda di `note` resta `onActiveChange`, come nella R35. */
  @Test fun `M-144 la lambda in coda di note resta onActiveChange`() {
    val log = ArrayList<String>()
    // Senza parametro: com'è scritta, compila sia legata a onActiveChange sia a una lambda senza argomenti in coda.
    val spec = FluidSearchSpec.note("", {}) { log += "attiva" }
    requireNotNull(spec.onActiveChange) { "la lambda in coda è finita in onCloseClick" }.invoke(true)
    assertEquals(null, spec.onCloseClick)
    assertEquals(listOf("attiva"), log)
  }

  /**
   * Review R36-G, punto 3: i binari compilati sulla R35 chiamano `copy`, `copy$default`, il costruttore e `component22`
   * con le firme di allora. Un campo in coda a una data class le cambia (NoSuchMethodError); qui ci sono tutte, accanto a
   * quelle nuove con [FluidSearchSpec.onCloseClick].
   *
   * R38 · P-56: con [FluidSearchSpec.onClose] il costruttore pieno ha ventiquattro campi; le firme a 22 (R35) e a 23 (R36)
   * restano tutte, come `copy`, `copy$default` e `componentN`. Le firme della R38 le controlla `R38InterfacciaSignatureTest`.
   */
  @Test fun `M-144 FluidSearchSpec tiene le firme JVM della R35`() {
    val type = FluidSearchSpec::class.java
    // Fuori i costruttori sintetici dei valori di serie (…, int, DefaultConstructorMarker).
    val primary = type.constructors
      .filter { c -> c.parameterTypes.none { it.name.endsWith("DefaultConstructorMarker") } }
      .maxBy { it.parameterCount }
    assertEquals("i ventiquattro campi", 24, primary.parameterCount)
    val before = primary.parameterTypes.take(22)
    val r36 = primary.parameterTypes.take(23)
    assertTrue("il costruttore di prima", type.constructors.any { it.parameterTypes.toList() == before })
    assertTrue("il costruttore della R36", type.constructors.any { it.parameterTypes.toList() == r36 })
    val copies = type.methods.filter { it.name == "copy" }
    assertTrue("copy della R35 (22 campi): ${copies.map { it.parameterCount }}", copies.any { it.parameterTypes.toList() == before })
    assertTrue("copy della R36 (23 campi)", copies.any { it.parameterTypes.toList() == r36 })
    assertTrue("copy nuovo (24 campi)", copies.any { it.parameterTypes.toList() == primary.parameterTypes.toList() })
    val defaults = type.declaredMethods.filter { it.name == "copy\$default" }.map { it.parameterTypes.toList() }
    val marker = listOf(Int::class.javaPrimitiveType, Any::class.java)
    assertTrue("copy\$default della R35: ${defaults.map { it.size }}", defaults.any { it == listOf(type) + before + marker })
    assertTrue("copy\$default della R36", defaults.any { it == listOf(type) + r36 + marker })
    assertTrue("copy\$default nuovo", defaults.any { it == listOf(type) + primary.parameterTypes.toList() + marker })
    for (n in 1..24) assertTrue("component$n", type.methods.any { it.name == "component$n" && it.parameterCount == 0 })
    // Uguaglianza, hash e testo come una data class.
    val a = FluidSearchSpec("lago", {}, active = true)
    val b = a.copy()
    assertEquals(a, b)
    assertEquals(a.hashCode(), b.hashCode())
    assertTrue(a.toString().startsWith("FluidSearchSpec(query=lago"))
    assertFalse(a == a.copy(active = false))
  }
}
