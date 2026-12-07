package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.ControlsTab
import dev.antigravity.fluidengine.sample.catalog.RichTextDemo
import dev.antigravity.fluidengine.sample.catalog.rememberRichTextDemoStates
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidAmbientSurface
import dev.antigravity.fluidengine.ui.fluid.FluidCalendarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTitle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackground
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTitleCollapse
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidSegmentedPager
import dev.antigravity.fluidengine.ui.theme.FluidCard
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R5 · C6 · I controlli e il contrasto. La base comune: le prove di F8.28 ([F8p28SegmentBase]: la pagina nel formato
 * telefono, i segmenti trovati nella semantica, il contrasto col metodo di F7.33), con le catture e le tabelle in
 * `sample/build/reports/r5-c6/`.
 */
abstract class R5C6Base : F8p28SegmentBase() {
  override val reportDir: String = "build/reports/r5-c6"

  protected fun page(id: String, dark: Boolean) {
    if (id !in F8p28Pages.Fallback) {
      // M1c2 / F8.142c: il compilatore AGSL di Robolectric rifiuta i programmi a 8 lastre («program is too large»).
      FluidGlassDiagnostics.forceShaderVerdictsForTesting(
        accept = true,
        refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"),
      )
    } else {
      FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    }
    if (id.startsWith("galleria:")) mountPage(dark) { F8p28GalleryPage(id) } else mountScene(id, dark)
  }

  protected fun report(name: String, rows: List<F8p28Reading>) {
    write(rows, name)
    println("R5 C6 $name:\n" + rows.joinToString("\n"))
  }
}

/** Un segmentato che parte dalla prima voce, con le parole scritte. */
@Composable
internal fun R5C6Segmented(labels: List<String>) {
  var chosen by remember { mutableIntStateOf(0) }
  FluidSegmentedControl(
    options = labels.indices.toList(),
    selected = chosen,
    onSelect = { chosen = it },
    modifier = Modifier.fillMaxWidth(),
    label = { labels[it] },
  )
}

/**
 * Il segmentato: le voci lunghe (w4 opus 1), le voci della galleria, l'inchiostro pieno delle voci non scelte (F8.28b) e
 * «Testo ricco» nella sua pagina (`muse.md` 5).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R5C6SegmentedTest : R5C6Base() {

  /**
   * w4 opus 1: una voce che non entra nel suo segmento andava a capo, e con `maxLines = 1` la riga in più spariva senza
   * puntini: «Wi-Fi senza internet» diventava «Wi-Fi senza», «Caricamento» «Caricament». Le voci di prima delle tre scene
   * della galleria, a 411 dp: una voce può entrare intera (anche rimpicciolita) o finire coi puntini, mai tagliata.
   */
  @Test fun leVociLungheNonSiPerdonoInSilenzio() {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      mountPage(dark) { LongLabelsPage() }
      val shot = capture()
      save(shot, "voci-lunghe-${theme(dark)}")
      rows += readControls(shot, "voci-lunghe", theme(dark))
    }
    report("voci-lunghe.tsv", rows)
    assertTrue("voci misurate: ${rows.size}", rows.size >= 2 * LongLabels.sumOf { it.size })
    val lost = rows.filter { it.fit == "tagliata" || it.fit == "?" }
    assertTrue("parole perse senza puntini:\n" + lost.joinToString("\n"), lost.isEmpty())
  }

  /** Lo stesso a 360 dp, il telefono stretto: lì i segmenti hanno 13 dp in meno. */
  @Test @Config(qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
  fun a360dpNessunaParolaPersa() {
    val rows = ArrayList<F8p28Reading>()
    mountPage(false) { LongLabelsPage() }
    val shot = capture()
    save(shot, "voci-lunghe-360dp-chiaro")
    rows += readControls(shot, "voci-lunghe 360dp", "chiaro")
    for (id in GalleryWithLongLabels) {
      page(id, dark = false)
      rows += readWholePage("$id 360dp", "chiaro", steps = 6)
    }
    report("voci-360dp.tsv", rows)
    val lost = rows.filter { it.fit == "tagliata" || it.fit == "?" }
    assertTrue("parole perse senza puntini a 360 dp:\n" + lost.joinToString("\n"), lost.isEmpty())
  }

  /**
   * Lo stesso errore un file più in là: i titoli delle schede di `FluidSegmentedPager` (la capsula sopra le pagine, larga
   * 112 dp a segmento) avevano `maxLines = 1` col testo che va a capo: «Note disciplinari» perdeva la seconda parola.
   */
  @Test fun iTitoliDelPagerSegmentatoNonSiPerdonoInSilenzio() {
    mountPage(false) {
      FluidSegmentedPager(segments = PagerLabels, modifier = Modifier.fillMaxSize()) { _, _ -> Box(Modifier.fillMaxSize()) }
    }
    save(capture(), "pager-segmentato-chiaro")
    val fits = PagerLabels.map { label ->
      val node = compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
      "«$label» ${node?.let { fitOf(it, label) } ?: "assente"}"
    }
    println("R5 C6 pager segmentato: " + fits.joinToString("; "))
    val lost = fits.filter { it.endsWith("tagliata") || it.endsWith("?") || it.endsWith("assente") }
    assertTrue("titoli persi senza puntini: $lost", lost.isEmpty())
  }

  /**
   * w4 opus 1, la galleria: le quattro pagine che mostravano le voci tagliate (Accesso alle foto, la capsula della rete,
   * Liste lunghe, Playground). Con le voci accorciate ogni parola sta intera nel formato telefono, senza rimpicciolirsi.
   */
  @Test fun leVociDellaGalleriaStannoIntere() {
    val rows = ArrayList<F8p28Reading>()
    for (id in GalleryWithLongLabels) {
      page(id, dark = false)
      rows += readWholePage(id, "chiaro", steps = 6)
    }
    report("voci-galleria.tsv", rows)
    assertTrue("voci misurate: ${rows.size}", rows.size >= 4 * 4)
    val notWhole = rows.filter { it.fit != "intera" }
    assertTrue("voci non intere:\n" + notWhole.joinToString("\n"), notWhole.isEmpty())
  }

  /**
   * F8.28b (scelta di Alessio per F8.28: «Pieno, come iOS»): le voci non scelte hanno l'inchiostro pieno anche fuori dagli
   * sfondi vivi. Prima, sulle pagine normali, il grigio del tema faceva 4,2:1 in chiaro (ruota-timer), 3,5:1 in scuro sulla
   * lavata verde (Liste e campi), 4,1:1 sulla pagina tinta dalla copertina (pagina-brano). Sul palco colorato di «Tutto in
   * vetro» (il primo segmentato della pagina) 2,3–2,7:1 in chiaro e 1,3–1,7:1 in scuro.
   */
  @Test fun leVociNonSceltePieneOvunque() {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      for (id in FullInkPages) {
        page(id, dark)
        rows += readWholePage(id, theme(dark), steps = 8)
      }
    }
    report("pieno.tsv", rows)
    val resting = rows.filter { !it.selected }
    assertTrue("voci non scelte misurate: ${resting.size}", resting.size >= 2 * FullInkPages.size * 2)
    val (stage, pages) = resting.partition { it.page == "galleria:tutto-in-vetro" && it.control == 0 }
    val weak = pages.filter { it.ratio < TextMin }
    assertTrue("voci non scelte sotto ${TextMin}:1 sulle pagine:\n" + weak.joinToString("\n"), weak.isEmpty())
    val weakStage = stage.filter { it.ratio < if (it.theme == "scuro") StageDarkMin else TextMin }
    assertTrue("voci non scelte sotto ${TextMin}:1 in chiaro o ${StageDarkMin}:1 in scuro sul palco:\n" + weakStage.joinToString("\n"),
      weakStage.isEmpty())
  }

  /**
   * `muse.md` 5 contro w4 opus («Testo ricco» in scuro a 2,2:1): il giro di F8.28 montava la demo da sola, sul fondo della
   * finestra, bianco anche in scuro. La pagina vera la mette in una `FluidScreen` col fondale. Le due, in scuro.
   */
  @Test fun testoRiccoLaPaginaVeraELaDemoDaSola() {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      // Da sola, come la montava il giro di F8.28 (sul fondo della finestra), in una colonna che scorre.
      mountPage(dark) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { RichTextDemo(rememberRichTextDemoStates()) } }
      rows += readWholePage("testo-ricco da sola", theme(dark), steps = 8)
      page("galleria:testo-ricco", dark)
      rows += readWholePage("testo-ricco nella pagina", theme(dark), steps = 8)
    }
    report("testo-ricco.tsv", rows)
    val real = rows.filter { it.page.endsWith("nella pagina") && it.theme == "scuro" && !it.selected }
    assertTrue("nessuna voce della pagina vera", real.isNotEmpty())
    val weak = real.filter { it.ratio < TextMin }
    assertTrue("nella pagina vera, in scuro, voci sotto ${TextMin}:1:\n" + weak.joinToString("\n"), weak.isEmpty())
  }

  @Composable
  private fun LongLabelsPage() {
    FluidScreen(title = "Voci lunghe", onBack = {}) {
      LongLabels.forEachIndexed { i, labels -> item(key = "voci-$i") { R5C6Segmented(labels) } }
    }
  }

  private companion object {
    /** Le voci di prima: la capsula della rete (F8.20), l'accesso alle foto (F8.14), Liste lunghe. */
    val LongLabels = listOf(
      listOf("In linea", "Senza rete", "Wi-Fi senza internet", "VPN, sotto niente"),
      listOf("Tutte", "Alcune", "Negate", "Bloccata", "Senza NAS"),
      listOf("Elenco", "Vuoto", "Caricamento", "Errore"),
    )

    val PagerLabels = listOf("Voti", "Note disciplinari", "Assenze")

    val GalleryWithLongLabels = listOf("accesso-foto", "rete-capsula", "galleria:liste-lunghe", "galleria:playground")

    /** Pagine normali, la lavata, la copertina, il palco e le due demo nella loro pagina. */
    val FullInkPages = listOf("ruota-timer", "capsula-data", "pagina-brano", "galleria:liste-campi", "galleria:testo-ricco",
      "galleria:tutto-in-vetro")

    /**
     * Il palco di «Tutto in vetro» in scuro: un gradiente acceso (arancio, corallo, lilla) sotto la lastra, e l'inchiostro
     * del tema scuro è bianco. Il bianco pieno sull'arancio della lastra arriva a 2,7–3,4:1 (la stima della rossa): per
     * salire serve una pista più scura sopra un fondo acceso, la domanda 1 C di F8.28 (domanda 2 del rapporto di C6). In
     * chiaro vale il 4,5:1.
     */
    const val StageDarkMin = 2.5f
  }
}

/**
 * w4 opus 2: il sottotitolo del titolo grande sopra lo sfondo vivo dipinto da `FluidAmbientSurface` (la strada delle
 * pagine a più colonne). F8.28 aveva dato il segnale vivo al segmentato e non al titolo: 1,80:1 in scuro, 1,95:1 in chiaro.
 * Anche il titolo che si ritira di una lista dell'app (`FluidCollapsingTitle`), sullo stesso fondale.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R5C6VividSubtitleTest : R5C6Base() {
  @Test fun sopraLaSuperficieVivaIlSottotitoloSiLegge() {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      mountPage(dark) { LiveSurfaceScreen() }
      var shot = capture()
      // L'aurora si sposta (l'alone più svelto fa un giro in circa 45 s): quattro istanti, come F8.28.
      for (moment in listOf(0, 15, 30, 45)) {
        if (moment > 0) {
          advance(15_000L)
          shot = capture()
        }
        save(shot, "superficie-viva-${theme(dark)}${if (moment > 0) "-${moment}s" else ""}")
        rows += measure(shot, textBounds(Subtitle), "superficie-viva +${moment}s", theme(dark), 0, "sottotitolo", Subtitle, false)
        rows += readControls(shot, "superficie-viva +${moment}s", theme(dark))
      }
      mountPage(dark) { LiveSurfaceCollapsingTitle() }
      shot = capture()
      save(shot, "superficie-viva-lista-${theme(dark)}")
      rows += measure(shot, textBounds(ListSubtitle), "superficie-viva · lista", theme(dark), 0, "sottotitolo", ListSubtitle, false)
    }
    report("sottotitolo.tsv", rows)
    val subtitles = rows.filter { it.labels == "sottotitolo" }
    assertTrue("sottotitoli misurati: ${subtitles.size}", subtitles.size == 2 * (4 + 1))
    val weak = subtitles.filter { it.ratio < needed(it.theme) }
    assertTrue("sottotitolo sotto ${TextMin}:1 in chiaro o ${VividDarkMin}:1 in scuro:\n" + weak.joinToString("\n"), weak.isEmpty())
  }

  @Composable
  private fun LiveSurfaceScreen() {
    FluidAmbientSurface(Aurora) {
      FluidScreen(title = "Superficie viva", subtitle = Subtitle, onBack = {}) {
        item(key = "scelta") { R5C6Segmented(listOf("Giorno", "Settimana", "Mese")) }
      }
    }
  }

  /** Una lista dell'app col titolo grande dell'engine, sopra lo stesso fondale (la colonna di un `FluidListDetail`). */
  @Composable
  private fun LiveSurfaceCollapsingTitle() {
    FluidAmbientSurface(Aurora) {
      val list = rememberLazyListState()
      val collapse = rememberFluidTitleCollapse("Colonna viva", list)
      LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 96.dp)) {
        item(key = "titolo") { FluidCollapsingTitle(title = "Colonna viva", collapse = collapse, subtitle = ListSubtitle) }
      }
    }
  }

  private companion object {
    val Aurora = FluidAmbient(FluidHeroTone.PrimaryToSecondary, FluidHeroMotif.Glow, live = FluidLiveBackground.Aurora)
    const val Subtitle = "R5 · C6 · FluidAmbientSurface"
    const val ListSubtitle = "R5 · C6 · il titolo di una lista"
  }
}

/**
 * w4 sol 4: le intestazioni dei giorni del calendario (LUN…DOM) erano l'inchiostro al 30%, il `tertiaryLabel` di iOS:
 * 1,99:1 in chiaro e 2,49:1 in scuro nelle scene «I giorni da giustificare» e «I voti di un periodo». Sono le intestazioni
 * delle colonne e servono a scegliere il giorno giusto: 4,5:1, come ogni scritta.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R5C6CalendarWeekdaysTest : R5C6Base() {
  @Test fun leIntestazioniDeiGiorniSiLeggono() {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      for (scene in listOf("calendario-giorni", "calendario-intervallo")) {
        mountScene(scene, dark)
        val shot = capture()
        save(shot, "$scene-${theme(dark)}")
        val calendar = compose.onNodeWithTag(F8p8Tags.Calendar).fetchSemanticsNode().boundsInWindow
        // La riga delle lettere sta sotto la testata del mese, alta quanto [FluidCalendarDefaults.WeekdayRowHeight].
        val top = calendar.top + FluidCalendarDefaults.HeaderHeight.value * px
        val row = Rect(calendar.left, top, calendar.right, top + FluidCalendarDefaults.WeekdayRowHeight.value * px)
        rows += measure(shot, row, scene, theme(dark), 0, "intestazioni", "LUN…DOM", false)
        // Per confronto, i numeri della prima settimana intera (dal 2 all'8 novembre).
        val two = dayCell("2 novembre")
        rows += measure(shot, Rect(calendar.left, two.top, calendar.right, two.bottom), scene, theme(dark), 1, "giorni", "2…8", false)
      }
    }
    report("calendario.tsv", rows)
    val headers = rows.filter { it.labels == "intestazioni" }
    assertTrue("intestazioni misurate: ${headers.size}", headers.size == 4)
    val weak = headers.filter { it.ratio < TextMin }
    assertTrue("intestazioni dei giorni sotto ${TextMin}:1:\n" + weak.joinToString("\n"), weak.isEmpty())
  }

  /**
   * R6 · C4 (w4 sol 2): sopra «Foto chiara» e «Foto scura» il calendario sta su un pannello di vetro, e il grigio del tema,
   * fatto per la pagina piatta, si confondeva con la foto: nelle catture di F8.35 «LUN» a 1,57:1 in chiaro sulla foto
   * chiara, «VEN» a 2,34:1 in scuro sulla foto scura. Ogni lettera misurata nel suo riquadro di testo, in chiaro e in
   * scuro, sulle due foto, nelle due scene del calendario: 4,5:1, come sulla pagina.
   */
  @Test fun sopraLeFotoLeIntestazioniSiLeggono() {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      for (scene in listOf("calendario-giorni", "calendario-intervallo")) {
        for (ground in listOf("Foto chiara", "Foto scura")) {
          mountScene(scene, dark)
          choose(ground)
          val shot = capture()
          val name = "$scene-${theme(dark)}-${ground.lowercase().replace(' ', '-')}"
          save(shot, name)
          for (letter in Weekdays) {
            // Le lettere stanno sotto un `clearAndSetSemantics`: nell'albero non unito ci sono, coi loro riquadri.
            val node = compose.onAllNodesWithText(letter, useUnmergedTree = true).fetchSemanticsNodes()
              .single { it.boundsInWindow.width > 0f }
            rows += measure(shot, node.boundsInWindow, name, theme(dark), 0, "intestazioni", letter, false)
          }
        }
      }
    }
    report("calendario-foto.tsv", rows)
    assertTrue("lettere misurate: ${rows.size}", rows.size == 2 * 2 * 2 * Weekdays.size)
    val weak = rows.filter { it.ratio < TextMin }
    assertTrue("intestazioni sopra le foto sotto ${TextMin}:1:\n" + weak.joinToString("\n"), weak.isEmpty())
  }

  /**
   * La guardia dell'altra parte: sulla pagina piatta (lo sfondo «Pagina» delle scene) le lettere restano nel grigio del
   * tema (`onSurfaceVariant` dell'engine, `#68686E` in chiaro e `#AAAAB2` in scuro), e intorno non c'è nessun velo.
   */
  @Test fun sullaPaginaLeIntestazioniRestanoComErano() {
    val problems = ArrayList<String>()
    for (dark in listOf(false, true)) {
      mountScene("calendario-intervallo", dark)
      val shot = capture()
      val expected = if (dark) 0xFFAAAAB2.toInt() else 0xFF68686E.toInt()
      for (letter in Weekdays) {
        val node = compose.onAllNodesWithText(letter, useUnmergedTree = true).fetchSemanticsNodes()
          .single { it.boundsInWindow.width > 0f }
        val reading = measure(shot, node.boundsInWindow, "pagina", theme(dark), 0, "intestazioni", letter, false)
        val ink = Color(expected).luminance()
        if (abs(reading.ink - ink) > 0.03f) problems += "$letter ${theme(dark)}: inchiostro ${reading.ink}, il grigio del tema $ink"
      }
    }
    assertTrue("sulla pagina le intestazioni sono cambiate:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  private companion object {
    /** Le intestazioni di `Locale.ITALY`, da lunedì. */
    val Weekdays = listOf("LUN", "MAR", "MER", "GIO", "VEN", "SAB", "DOM")
  }

  private fun dayCell(day: String): Rect = compose.onAllNodes(
    SemanticsMatcher("il giorno $day") { node ->
      node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == day || it.startsWith("$day,") } == true
    },
  ).fetchSemanticsNodes().map { it.boundsInWindow }.first { it.left >= 0f && it.right <= compose.activity.window.decorView.width }
}

/**
 * w4 opus S1: col vetro senza shader (i verdetti rifiutati, la strada di Android 12 o di un driver che rifiuta) il segmentato
 * dentro una `FluidCard` opaca mostrava solo la goccia con la voce scelta: niente pista e niente voci non scelte (1,00:1 nel
 * giro di F8.28). Lo stesso controllo sulla pagina e in una card di vetro, e due riquadri per capire da cosa dipende (una
 * card senza l'animazione della misura, un fondo dipinto senza card, un solo ritaglio). Col vetro vero, col ripiego a
 * Android 15, e su Android 12 (API 32), dove la strada è quella da sé.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h1600dp-xhdpi")
class R5C6SegmentedFallbackTest : R5C6Base() {
  @Test fun colVetroDiRipiegoLeVociSiVedonoAncheNellaCard() = cards("ripiego") {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @Test fun colVetroVeroLeVociSiVedonoNellaCard() = cards("vetro-vero") {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @Test @Config(sdk = [32])
  fun suAndroid12LeVociSiVedonoNellaCard() = cards("android-12") { FluidGlassDiagnostics.resetForTesting() }

  private fun cards(name: String, glass: () -> Unit) {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      glass()
      mountPage(dark) { CardsPage() }
      // Due catture, con altri fotogrammi in mezzo: se la seconda mostra le voci, la prima era un fotogramma vecchio.
      val first = capture()
      save(first, "card-$name-${theme(dark)}-prima-cattura")
      rows += readControls(first, "card $name · prima cattura", theme(dark)).map { it.copy(control = it.control + 100) }
      advance(800)
      val shot = capture()
      save(shot, "card-$name-${theme(dark)}")
      rows += readControls(shot, "card $name", theme(dark))
    }
    report("card-$name.tsv", rows)
    val settled = rows.filter { it.control < 100 }
    assertTrue("controlli misurati: ${settled.map { it.control }.distinct().size}", settled.map { it.control }.distinct().size == Places.size)
    val unseen = settled.filter { it.ratio < VisibleMin }
    val where = unseen.joinToString("\n") { "${Places[it.control]}: $it" }
    assertTrue("voci che non si vedono ($name):\n$where", unseen.isEmpty())
  }

  @Composable
  private fun CardsPage() {
    FluidScreen(title = "Card e segmentato", onBack = {}, ambient = remember { FluidAmbient(FluidHeroTone.Primary, FluidHeroMotif.Dots) }) {
      item(key = "pagina") { R5C6Segmented(listOf("Uno", "Due", "Tre")) }
      item(key = "card") { FluidCard { R5C6Segmented(listOf("Alfa", "Beta", "Gamma")) } }
      item(key = "card-vetro") { FluidCard(glass = true) { R5C6Segmented(listOf("Rosso", "Verde", "Blu")) } }
      item(key = "card-ferma") { FluidCard(animateContent = false) { R5C6Segmented(listOf("Nord", "Sud", "Est")) } }
      item(key = "riquadro") {
        Box(
          Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, ContinuousCornerShape(FluidRadius.Card))
            .padding(16.dp),
        ) { R5C6Segmented(listOf("Lun", "Mar", "Mer")) }
      }
      item(key = "ritaglio") {
        Box(Modifier.fillMaxWidth().clip(ContinuousCornerShape(FluidRadius.Card)).padding(16.dp)) {
          R5C6Segmented(listOf("Do", "Re", "Mi"))
        }
      }
      // Come le due card del Touch Lab: sotto il segmentato, nella stessa card, un tasto di vetro o una riga.
      item(key = "card-tasto") {
        FluidCard {
          R5C6Segmented(listOf("Sole", "Luna", "Stelle"))
          FluidGlassButton(text = "Vetro", onClick = {})
        }
      }
      item(key = "card-riga") {
        FluidCard {
          R5C6Segmented(listOf("Mare", "Monte", "Lago"))
          FluidToggleRow("Una riga", false, {})
        }
      }
    }
  }

  /**
   * Il Touch Lab vero (`ControlsTab`), dove il giro di F8.28 ha visto le voci sparire: «Stili e taglie» (Compact / Regular
   * / Large) e «Accessibilità del vetro» (Sistema / Base / Medio / Alto), col ripiego forzato e su Android 12.
   */
  @Test fun ilTouchLabColVetroDiRipiego() = touchLab("ripiego") { FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }

  @Test @Config(sdk = [32])
  fun ilTouchLabSuAndroid12() = touchLab("android-12") { FluidGlassDiagnostics.resetForTesting() }

  private fun touchLab(name: String, glass: () -> Unit) {
    val rows = ArrayList<F8p28Reading>()
    for (dark in listOf(false, true)) {
      glass()
      mountPage(dark) { ControlsTab(bottomInset = 0.dp) }
      rows += readWholePage("controlli $name", theme(dark), steps = 12)
    }
    report("touch-lab-$name.tsv", rows)
    val lab = rows.filter { it.labels == "Compact|Regular|Large" || it.labels == "Sistema|Base|Medio|Alto" }
    assertTrue("voci del Touch Lab misurate: ${lab.size}", lab.size >= 2 * 7)
    val unseen = lab.filter { it.ratio < VisibleMin }
    assertTrue("voci del Touch Lab che non si vedono ($name):\n" + unseen.joinToString("\n"), unseen.isEmpty())
  }

  private companion object {
    val Places = listOf("sulla pagina", "card opaca", "card di vetro", "card senza animazione", "fondo dipinto", "solo ritaglio",
      "card opaca con un tasto di vetro", "card opaca con una riga")
  }
}
