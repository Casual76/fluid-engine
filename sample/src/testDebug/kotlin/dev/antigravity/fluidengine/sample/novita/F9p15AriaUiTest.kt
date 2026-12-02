package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAriaStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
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
 * F9.15 · Le tre scene della Perla nella galleria, in un albero Compose vero, larghe come un telefono.
 *
 * La finestra è alta (2400 dp) perché ogni scena ci stia per intero: con l'orologio a mano `performScrollToNode` non
 * torna mai (aspetta che la lista si fermi, e la lista non si ferma se il tempo non scorre da solo).
 *
 * - i tasti cambiano lo stato, e la Perla lo dice a TalkBack con la frase di quello stato;
 * - in ogni scena **una sola Perla** parla a TalkBack e, nelle due scene vive, è l'unica montata;
 * - il costo: si contano i cambi di stato applicati (`Snapshot.registerApplyObserver`), di chiunque. Ogni passo della
 *   Perla ne scrive uno (il contatore dei fotogrammi che il suo disegno legge): mentre lavora ce n'è uno a fotogramma,
 *   in «finito» a passaggio concluso zero, nella tavola delle Perle ferme zero, con «Movimento ridotto» zero.
 *
 * Le forme, i passaggi e le pause della simulazione li prova `AriaPearlSimTest` in `engine-ai-ui`; la Perla montata
 * `FluidAriaMarkTest`; il costo del vetro `F8BalanceTest` col frammento `f9p15.bilancio`.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h2400dp-xhdpi")
class F9p15AriaUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var changes = 0
  private var observer: ObserverHandle? = null
  private val strings = FluidAriaStrings()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
    observer = Snapshot.registerApplyObserver { changed, _ -> if (changed.isNotEmpty()) changes++ }
  }

  @After fun stop() {
    observer?.dispose()
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
    }
  }

  private fun changesDuring(ms: Int): Int {
    val before = changes
    advance(ms)
    return changes - before
  }

  private fun open(scene: String) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) { NewElementsPageAt(onBack = {}, initial = scene) }
    }
    advance(800)
  }

  private fun tap(tag: String) {
    compose.onNodeWithTag(tag).performClick()
    Snapshot.sendApplyNotifications()
    advance(160)
  }

  private fun segment(label: String) {
    compose.onAllNodes(hasText(label) and hasClickAction()).onFirst().performClick()
    Snapshot.sendApplyNotifications()
    advance(160)
  }

  /** Le frasi che TalkBack trova nella scena e che cominciano per «Aria»: una per Perla che parla. */
  private fun spoken(): List<String> = compose
    .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
    .fetchSemanticsNodes()
    .mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() }
    .filter { it.startsWith("Aria") }

  private fun marks(): Int = compose.onAllNodes(hasTestTag(F9p15Tags.Mark), useUnmergedTree = true).fetchSemanticsNodes().size

  @Test fun `le tre scene sono nella pagina degli elementi nuovi, con le voci da provare`() {
    val section = NewElementSections.single { it.pack == "F9.15" }
    assertEquals(listOf("aria-perla", "aria-perla-misure", "aria-perla-posto"), section.scenes.map { it.id })
    assertEquals(4, F9p15TryItems.size)
    for (item in F9p15TryItems) {
      assertEquals("${item.id}: una frase sola, col punto alla fine", 1, item.text.count { it == '.' })
      assertTrue(item.text.endsWith("."))
    }
  }

  @Test fun `i tasti cambiano lo stato e la Perla lo dice a TalkBack`() {
    open("aria-perla")
    assertEquals("una Perla sola nella scena", 1, marks())
    assertEquals(listOf("Aria"), spoken())
    for (state in listOf(FluidAriaState.Listening, FluidAriaState.Thinking, FluidAriaState.UsingTools, FluidAriaState.Answering, FluidAriaState.Done, FluidAriaState.Error, FluidAriaState.Idle)) {
      tap(F9p15Tags.state(state))
      assertEquals("dopo «${state.f9p15Label()}»", listOf(strings.describe(state)), spoken())
      val status = compose.onNodeWithTag(F9p15Tags.Status).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
      assertTrue("la riga di stato dice «$status»", status.startsWith(state.f9p15Label()) && strings.describe(state) in status)
      assertEquals(1, marks())
    }
  }

  @Test fun `mentre lavora si muove a ogni fotogramma, a riposo respira piano, e col movimento ridotto non si muove`() {
    open("aria-perla")
    tap(F9p15Tags.state(FluidAriaState.Thinking))
    advance(1_000)
    val working = changesDuring(1_000)
    assertTrue("mentre pensa deve muoversi a ogni fotogramma ($working cambi in 62 fotogrammi)", working >= 50)
    // A riposo, da grande, resta il respiro: un passo ogni due fotogrammi (trenta al secondo), non uno a fotogramma.
    tap(F9p15Tags.state(FluidAriaState.Idle))
    advance(2_600)
    val breathing = changesDuring(1_000)
    assertTrue("a riposo da grande il respiro va a trenta fotogrammi al secondo ($breathing cambi in 62 fotogrammi)", breathing in 15..45)
    tap(F9p15Tags.state(FluidAriaState.Answering))
    advance(500)
    assertTrue(changesDuring(500) >= 20)
    tap(F9p15Tags.Reduced)
    advance(300)
    assertEquals("con «Movimento ridotto» la Perla è ferma anche mentre lavora", 0, changesDuring(2_000))
    // E i cambi di stato restano: la posa arriva subito, senza animazione.
    tap(F9p15Tags.state(FluidAriaState.Listening))
    assertEquals(listOf(strings.describe(FluidAriaState.Listening)), spoken())
    // Il tasto toccato finisce la sua animazione (il colore e la pressione, mezzo secondo); poi niente cambia. Una Perla
    // che ascoltasse davvero farebbe un cambio a fotogramma: sessanta in questo secondo.
    advance(800)
    assertEquals("col movimento ridotto la Perla resta ferma anche nel nuovo stato", 0, changesDuring(1_000))
  }

  @Test fun `da piccola a riposo e in finito dorme fra un gesto e l'altro`() {
    open("aria-perla")
    segment(F9p15Size.Small.label)
    // La misura arriva con una molla; poi la Perla piccola si posa e dorme fino al gesto.
    advance(2_500)
    val resting = quietShare(400)
    assertTrue("a riposo da piccola deve dormire: $resting% dei fotogrammi fermi", resting > 55)
    // In «finito» le gocce tornano a casa, la piccola resta accesa e batte ogni due secondi e mezzo: fra i battiti dorme.
    tap(F9p15Tags.state(FluidAriaState.Done))
    advance(3_000)
    val share = quietShare(500)
    assertTrue("in «finito» da piccola deve dormire fra un battito e l'altro: $share% dei fotogrammi fermi", share in 40..95)
  }

  @Test fun `sul gradino alto del vetro la piccola a riposo respira, e con Gradino basso torna a dormire`() {
    open("aria-perla")
    segment(F9p15Size.Small.label)
    // La misura arriva con una molla; poi, sul gradino della prova (che non è il più alto), la piccola si posa e dorme.
    advance(900)
    // F9.15c · Il gradino più alto, come sul Tab S9: a riposo respira piano anche da piccola.
    FluidGlassDiagnostics.forceAmbientForTesting(true)
    advance(300)
    val breathing = changesDuring(800)
    assertTrue("sul gradino alto la piccola a riposo respira a trenta fotogrammi al secondo ($breathing cambi in 50 fotogrammi)", breathing in 12..38)
    // L'interruttore della scena toglie la vita d'ambiente: finita la sua animazione, la Perla dorme di nuovo.
    tap(F9p15Tags.LowTier)
    assertEquals(false, FluidGlassDiagnostics.simulatedAmbient)
    advance(1_000)
    assertEquals("con «Gradino basso (prova)» la piccola a riposo non respira", 0, changesDuring(300))
    // Spento, torna il gradino vero (qui non il più alto: dorme ancora).
    tap(F9p15Tags.LowTier)
    assertEquals(null, FluidGlassDiagnostics.simulatedAmbient)
  }

  /** Quanti fotogrammi su cento, nei prossimi [frames], passano senza che niente cambi. */
  private fun quietShare(frames: Int): Int {
    var quiet = 0
    repeat(frames) {
      val before = changes
      advance(16)
      if (changes == before) quiet++
    }
    return quiet * 100 / frames
  }

  @Test fun `la tavola ha ogni stato in tre misure e non si muove`() {
    open("aria-perla-misure")
    for (state in FluidAriaState.entries) for (side in listOf(96, 36, 24)) {
      compose.onNodeWithTag(F9p15Tags.cell(state, side)).assertExists()
    }
    advance(600)
    assertEquals("una tavola di Perle ferme non deve cambiare niente", 0, changesDuring(3_000))
    // Per TalkBack parla una Perla per riga (quella grande): sette frasi, una per stato.
    assertEquals(FluidAriaState.entries.map { strings.describe(it) }.sorted(), spoken().sorted())
  }

  @Test fun `in chat la frase sta accanto e la Perla tace, da rimpicciolita c'e solo il logo che parla`() {
    open("aria-perla-posto")
    assertEquals(1, marks())
    compose.onNodeWithTag(F9p15Tags.Pill).assertExists()
    compose.onNodeWithTag(F9p15Tags.Spot).assertDoesNotExist()
    val phrase = compose.onNodeWithTag(F9p15Tags.Phrase, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
    assertEquals("Guardo nel registro…", phrase)
    assertEquals("in chat lo stato lo dice la frase: la Perla non deve ripeterlo", emptyList<String>(), spoken())
    segment(F9p15Place.Shrunk.label)
    advance(300)
    assertEquals("una Perla sola: quella della pillola è uscita", 1, marks())
    compose.onNodeWithTag(F9p15Tags.Pill).assertDoesNotExist()
    compose.onNodeWithTag(F9p15Tags.Spot).assertExists()
    compose.onNodeWithTag(F9p15Tags.Phrase, useUnmergedTree = true).assertDoesNotExist()
    assertEquals("da rimpicciolita lo stato lo dice il logo", listOf(strings.describe(FluidAriaState.UsingTools)), spoken())
    tap(F9p15Tags.state(FluidAriaState.Answering))
    assertEquals(listOf(strings.describe(FluidAriaState.Answering)), spoken())
    // A riposo, in chat, la pillola porta il solo logo.
    segment(F9p15Place.Chat.label)
    tap(F9p15Tags.state(FluidAriaState.Idle))
    compose.onNodeWithTag(F9p15Tags.Pill).assertExists()
    compose.onNodeWithTag(F9p15Tags.Phrase, useUnmergedTree = true).assertDoesNotExist()
  }
}
