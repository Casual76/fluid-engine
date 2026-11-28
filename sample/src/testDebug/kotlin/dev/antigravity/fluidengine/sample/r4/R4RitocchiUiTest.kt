package dev.antigravity.fluidengine.sample.r4

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsDataPage
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsLabels
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsTags
import dev.antigravity.fluidengine.diagnostics.testing.FluidDiagnosticsTesting
import dev.antigravity.fluidengine.files.FluidFileBrowserStrings
import dev.antigravity.fluidengine.files.FluidFileBrowserTags
import dev.antigravity.fluidengine.files.FluidFileRecents
import dev.antigravity.fluidengine.health.FluidHealthAvailability
import dev.antigravity.fluidengine.health.FluidHealthLabels
import dev.antigravity.fluidengine.health.FluidHealthMetric
import dev.antigravity.fluidengine.health.FluidHealthPermission
import dev.antigravity.fluidengine.health.FluidHealthPermissionRows
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationSettingsPage
import dev.antigravity.fluidengine.ui.fluid.FluidNotifyPageLabels
import dev.antigravity.fluidengine.ui.fluid.FluidNotifyPageTags
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · ritocchi: i difetti della review R4 che si vedono nelle pagine (formato telefono, 411 × 891 dp). Un difetto per
 * prova o due, ognuna caduta sul codice di prima: `w3/opus.md` n. 2 e 4, `w3/sol.md` n. 8, `w5/opus.md` D4 e D7.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-420dpi")
class R4RitocchiUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    FluidDiagnosticsTesting.reset()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidDiagnosticsTesting.reset()
  }

  private fun nodes(text: String, substring: Boolean = false): List<SemanticsNode> =
    compose.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true).fetchSemanticsNodes()

  private fun merged(matcher: SemanticsMatcher): List<SemanticsNode> = compose.onAllNodes(matcher).fetchSemanticsNodes()

  // --- w3/opus 2 · l'avviso in linea senza titolo ---------------------------------------------------------------------

  @Test fun `un avviso senza titolo mostra solo il testo`() {
    compose.scene {
      Column {
        FluidInlineMessage(message = "Solo il testo.")
        FluidInlineMessage(message = "Con il suo titolo.", title = "Attenzione")
      }
    }
    compose.advance(300)
    assertTrue(nodes("Solo il testo.").isNotEmpty())
    assertTrue(nodes("Attenzione").isNotEmpty())
    assertEquals("niente parola di ripiego", 0, nodes("Messaggio").size)
  }

  @Test fun `Notifiche - Non disturbare e impostazioni non aperte senza il titolo Messaggio`() {
    compose.scene { FluidNotificationSettingsPage(center = R4Center(), onBack = {}) }
    compose.advance(500)
    compose.onNodeWithTag(FluidNotifyPageTags.channel("circolari")).performClick()
    compose.advance(800)
    val labels = FluidNotifyPageLabels()
    assertTrue("Non disturbare è in pagina", nodes(labels.focusOn).isNotEmpty())
    assertTrue("il messaggio delle impostazioni è in pagina", nodes("Non riesco ad aprire", substring = true).isNotEmpty())
    assertEquals("niente parola di ripiego", 0, nodes("Messaggio").size)
  }

  @Test fun `il testo delle impostazioni non aperte non comincia una frase con Aprile`() {
    val text = FluidNotifyPageLabels().openFailed
    assertTrue(text, "Aprile" !in text)
    assertTrue(text, "Puoi aprirle tu: Impostazioni" in text)
  }

  @Test fun `Salute - Health Connect da aggiornare senza il titolo Messaggio`() {
    compose.scene {
      FluidHealthPermissionRows(
        asked = listOf(FluidHealthPermission.read(FluidHealthMetric.Steps)), granted = emptySet(), onRequest = {},
        availability = FluidHealthAvailability.NeedsUpdate,
      )
    }
    compose.advance(400)
    assertTrue(nodes(FluidHealthLabels().needsUpdate).isNotEmpty())
    assertEquals("niente parola di ripiego", 0, nodes("Messaggio").size)
  }

  // --- w3/opus 4 · la pagina «Dati di diagnostica» --------------------------------------------------------------------

  private fun recordNodes(): List<SemanticsNode> = merged(SemanticsMatcher("una riga di rapporto") {
    it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(FluidDiagnosticsTags.record("")) == true
  })

  private fun SemanticsNode.tag() = config[SemanticsProperties.TestTag]

  @Test fun `diagnostica - sotto «Sul telefono» lo stesso spazio delle altre sezioni`() {
    val diagnostics = diagnosticsWith(3)
    compose.scene { FluidDiagnosticsDataPage(diagnostics, onBack = {}) }
    compose.waitFor("i rapporti") { recordNodes().size == 3 }
    compose.advance(400)
    val labels = FluidDiagnosticsLabels()
    val sends = nodes(labels.consentSends.uppercase()).single().boundsInRoot
    val firstSends = merged(hasText(labels.sendsCrashes)).single().boundsInRoot
    val phone = nodes(labels.onPhoneHeader.uppercase()).single().boundsInRoot
    val firstRecord = recordNodes().minBy { it.boundsInRoot.top }.boundsInRoot
    val density = compose.activity.resources.displayMetrics.density
    val above = (firstSends.top - sends.bottom) / density
    val below = (firstRecord.top - phone.bottom) / density
    println("R4-DIAG spazio «Cosa parte» ${above} dp, «Sul telefono» ${below} dp")
    assertEquals("«Cosa parte» → gruppo ${above} dp, «Sul telefono» → rapporti ${below} dp", above, below, 0.6f)
  }

  @Test fun `diagnostica - un rapporto nuovo non fa saltare la lista che si sta leggendo`() {
    val diagnostics = diagnosticsWith(60)
    compose.scene { FluidDiagnosticsDataPage(diagnostics, onBack = {}) }
    compose.waitFor("i rapporti") { recordNodes().isNotEmpty() }
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(24)
    compose.advance(800)
    val screen = compose.activity.window.decorView.height
    val anchor = recordNodes().filter { it.boundsInRoot.top > screen * 0.25f && it.boundsInRoot.bottom < screen * 0.75f }
      .minBy { it.boundsInRoot.top }
    val tag = anchor.tag()
    val before = anchor.boundsInRoot.top
    FluidDiagnosticsTesting.recordCrash(diagnostics, IllegalArgumentException("uno nuovo in cima"))
    // La rilettura sta sul filo dell'IO: si aspetta che finisca.
    repeat(40) {
      compose.advance(48)
      Thread.sleep(10)
    }
    val after = recordNodes().firstOrNull { it.tag() == tag }?.boundsInRoot?.top
    println("R4-DIAG àncora $tag prima $before dopo $after")
    assertEquals("la riga che si stava leggendo resta dov'era", before, after ?: Float.NaN, 1f)
  }

  @Test fun `diagnostica - una riga doppia nel file si vede una volta e non fa cadere la lista`() {
    val diagnostics = diagnosticsWith(3)
    diagnostics.queue.append(diagnostics.queue.records().first())
    compose.scene { FluidDiagnosticsDataPage(diagnostics, onBack = {}) }
    compose.waitFor("i rapporti") { recordNodes().isNotEmpty() }
    compose.advance(600)
    val tags = recordNodes().map { it.tag() }
    assertEquals("una riga per rapporto: $tags", tags.distinct().size, tags.size)
    assertEquals(3, tags.size)
  }

  // --- w3/sol 8 · «Cerca in In Fluid Glass» ---------------------------------------------------------------------------

  @Test fun `Sfoglia i file - il campo di ricerca non ripete «in»`() {
    prepareBrowserLibrary(compose.activity)
    FluidFileRecents.get(compose.activity).clear()
    compose.scene { R4BrowserScene() }
    compose.waitFor("la pagina Sfoglia") {
      compose.onAllNodes(hasTestTag(FluidFileBrowserTags.location("fluid-glass"))).fetchSemanticsNodes().isNotEmpty()
    }
    compose.onNodeWithTag(FluidFileBrowserTags.location("fluid-glass")).performSemanticsAction(SemanticsActions.OnClick)
    // La frase del campo e' dell'engine e puo' cambiare («Cerca in …», «Cerca»): si aspetta la cartella aperta, e il
    // campo deve dire quello che dicono le sue parole di serie.
    compose.waitFor("la cartella col suo campo") {
      compose.onAllNodes(hasTestTag(FluidFileBrowserTags.item("Documenti")), useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty() && nodes("Cerca", substring = true).isNotEmpty()
    }
    compose.advance(600)
    assertEquals("né il titolo né il campo dicono «In Fluid Glass»", 0, nodes("In Fluid Glass", substring = true).size)
    assertTrue("la cartella si chiama «Fluid Glass»", nodes("Fluid Glass").isNotEmpty())
    val prompt = FluidFileBrowserStrings().searchIn("Fluid Glass")
    assertTrue("il campo dice «$prompt»", nodes(prompt).isNotEmpty())
    assertEquals(0, compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
  }

  // --- w5/opus D4 · il sottotitolo del PDF ----------------------------------------------------------------------------

  private fun subtitleNodes() = nodes("pagin", substring = true)

  @Test fun `PDF da solo - «6 pagine», niente «1 di 1»`() {
    compose.scene { R4Pdf(files = 1) }
    compose.waitFor("il visore") { nodes("Quaderno di campo").isNotEmpty() }
    compose.advance(800)
    assertEquals("niente «1 di 1»: ${subtitleNodes().map { it.config }}", 0, nodes("1 di 1", substring = true).size)
    assertTrue(nodes("6 pagine").isNotEmpty())
  }

  @Test fun `PDF di una pagina - «1 pagina»`() {
    compose.scene { R4Pdf(files = 1, pages = 1) }
    compose.waitFor("il visore") { nodes("Quaderno di campo").isNotEmpty() }
    compose.advance(800)
    assertTrue(nodes("1 pagina").isNotEmpty())
    assertEquals(0, nodes("1 pagine").size)
  }

  @Test fun `PDF in una raccolta - sotto il nome solo «6 pagine», la posizione la dice TalkBack`() {
    compose.scene { R4Pdf(files = 10, initial = 5) }
    compose.waitFor("il visore") { nodes("Quaderno di campo").isNotEmpty() }
    compose.advance(800)
    assertTrue("sotto il nome le pagine: ${written("pagine")}", written("6 pagine").isNotEmpty())
    assertEquals("niente posizione scritta sotto il nome", emptyList<String>(), written("6 di 10"))
    assertEquals("TalkBack la dice ancora, una volta", 1, nodes("6 di 10").size)
  }

  @Test fun `PDF da solo coi caratteri grandi - il titolo senza «1 di 1»`() {
    compose.scene(fontScale = 1.6f) { R4Pdf(files = 1) }
    compose.waitFor("il visore") { nodes("Quaderno di campo", substring = true).isNotEmpty() }
    compose.advance(800)
    assertEquals(0, nodes("1 di 1", substring = true).size)
    assertTrue(nodes("Quaderno di campo").isNotEmpty())
  }

  // --- un file solo non dice «1 di 1» (la scelta di Alessio per tutti i tipi) -----------------------------------------

  /** I testi disegnati davvero (hanno un'impaginazione) che contengono [text]: non le sole descrizioni per TalkBack. */
  private fun written(text: String): List<String> = nodes(text, substring = true)
    .filter { it.config.contains(SemanticsActions.GetTextLayoutResult) }
    .map { node -> node.config[SemanticsProperties.Text].joinToString { it.text } }

  private fun alone(kind: R4Kind) {
    compose.scene { R4File(kind, files = 1) }
    compose.waitFor("il visore") { nodes(kind.fileName.substringBeforeLast('.')).isNotEmpty() }
    compose.advance(800)
    assertEquals("né scritto né detto", 0, nodes("1 di 1", substring = true).size)
  }

  @Test fun `foto da sola - niente «1 di 1»`() = alone(R4Kind.Photo)

  @Test fun `archivio da solo - niente «1 di 1»`() = alone(R4Kind.Archive)

  @Test fun `testo da solo - niente «1 di 1»`() = alone(R4Kind.Text)

  @Test fun `file sconosciuto da solo - niente «1 di 1»`() = alone(R4Kind.Unknown)

  @Test fun `foto da sola senza nome - il titolo non è «1 di 1»`() {
    compose.scene { R4File(R4Kind.Photo, files = 1, named = false) }
    compose.waitFor("il visore") { compose.onAllNodes(hasContentDescription("Indietro")).fetchSemanticsNodes().isNotEmpty() }
    compose.advance(800)
    assertEquals(0, nodes("1 di 1", substring = true).size)
  }

  @Test fun `foto da sola coi caratteri grandi - il titolo è il nome`() {
    compose.scene(fontScale = 1.6f) { R4File(R4Kind.Photo, files = 1) }
    compose.waitFor("il visore") { nodes("Faro al tramonto", substring = true).isNotEmpty() }
    compose.advance(800)
    assertEquals(0, nodes("1 di 1", substring = true).size)
    assertTrue(nodes("Faro al tramonto").isNotEmpty())
  }

  @Test fun `archivio in una raccolta - la posizione resta sotto il nome`() {
    compose.scene { R4File(R4Kind.Archive, files = 3, initial = 1) }
    compose.waitFor("il visore") { nodes("Progetto").isNotEmpty() }
    compose.advance(800)
    assertTrue("sotto il nome: ${written(" di ")}", written("2 di 3").isNotEmpty())
  }

  @Test fun `coi caratteri grandi in una raccolta il titolo tiene la posizione`() {
    compose.scene(fontScale = 1.6f) { R4Pdf(files = 10, initial = 5) }
    compose.waitFor("il visore") { nodes("Quaderno di campo", substring = true).isNotEmpty() }
    compose.advance(800)
    assertTrue(written("6 di 10 · Quaderno di campo").isNotEmpty())
  }

  // --- w5/opus D7 · «Condivisi con te» e «Da Alessio» -----------------------------------------------------------------

  private fun gaps(texts: List<String>): List<Float> {
    val rows = texts.map { merged(hasText(it)).single().boundsInRoot }
    return rows.zipWithNext { a, b -> b.top - a.bottom }
  }

  @Test fun `Condivisi con te - un filo fra le righe`() {
    compose.scene { R4SharedPage() }
    compose.advance(500)
    val gaps = gaps(R4Shared.map { it.title })
    println("R4-PERSONE fra le righe di «Condivisi con te»: $gaps px")
    assertTrue("fra una riga e l'altra c'è il filo: $gaps px", gaps.all { it > 0.5f })
  }

  @Test fun `Da Alessio - un filo fra le righe e «Non mostrare più» in rosso`() {
    var error = Color.Unspecified
    compose.scene {
      val scheme = MaterialTheme.colorScheme
      SideEffect { error = scheme.error }
      R4SharedPage()
    }
    compose.advance(500)
    compose.onNode(hasText("Da Alessio") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
      .performSemanticsAction(SemanticsActions.OnClick)
    compose.advance(1500)
    val texts = listOf("Rispondi", "Apri la conversazione", "Togli dai condivisi", "Non mostrare più da Alessio in questa app")
    val gaps = gaps(texts)
    println("R4-PERSONE fra le righe di «Da Alessio»: $gaps px")
    assertTrue("fra una riga e l'altra c'è il filo: $gaps px", gaps.all { it > 0.5f })
    fun layoutOf(text: String): TextLayoutResult {
      val results = mutableListOf<TextLayoutResult>()
      nodes(text).first { it.config.contains(SemanticsActions.GetTextLayoutResult) }
        .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
      return results.single()
    }
    val mute = layoutOf(texts.last()).layoutInput
    val reds = mute.text.spanStyles.map { it.item.color }
    assertTrue("la stessa tinta del menu (error $error): span $reds, stile ${mute.style.color}", error in reds)
    assertTrue(layoutOf("Rispondi").layoutInput.text.spanStyles.none { it.item.color == error })
  }
}
