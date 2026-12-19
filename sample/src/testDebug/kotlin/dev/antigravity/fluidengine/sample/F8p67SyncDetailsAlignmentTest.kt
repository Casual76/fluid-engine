package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidSyncAction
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
 * F8.67 · La richiesta M-77 di Pampa Mail: **le righe del dettaglio della sincronizzazione sono allineate fra loro**. Come
 * nei fogli di iOS il titolo e quando si è aggiornato sono un'intestazione centrata (il sottotitolo sotto il titolo), e le
 * frasi sotto la scheda partono dal **bordo del contenuto della scheda**: la piastrella del tono se c'è, il testo se non
 * c'è, come le note sotto i gruppi di iOS.
 *
 * La regola dice «contenuto» e non più «testo» per M-153 (R39): `FluidInlineMessage` ha di serie la piastrella del tono, e
 * con un avviso o un errore il testo della scheda comincia dopo di lei (80 dp invece di 36). Le frasi restano dove
 * comincia la scheda, sotto la piastrella. Senza rete il tono è neutro, la piastrella non c'è, e vale M-77 com'era.
 *
 * Si misura dove sta davvero il testo (la riga disegnata, non il riquadro del nodo) e dove sta davvero la piastrella (il
 * suo layout, trovato dall'icona), in dp. Prima di F8.67 la riga «Aggiornato …» stava a 20 dp sotto un titolo centrato e
 * «Non aggiornate: …» a 20 dp, 16 dp prima del testo della scheda (a 36).
 */
// F8.70: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class F8p67SyncDetailsAlignmentTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  /** Il tono dell'avviso: la scheda ha la piastrella (M-153). */
  private val partial = SyncStatus(
    state = SyncState.PARTIAL,
    lastSuccessfulSyncEpochMillis = System.currentTimeMillis() - 5 * 60_000L,
    message = "Il server della posta non ha risposto per due cartelle",
    failedSections = listOf("Archivio", "Spam"),
  )

  /** Il tono neutro: la scheda ha solo il testo. */
  private val offline = partial.copy(state = SyncState.OFFLINE, message = "Le modifiche partono appena torna la rete")

  /** Il dettaglio di [status] aperto dal tocco sull'indicatore ([spoken]), come in un'app con l'host dei modali. */
  private fun openDetails(status: SyncStatus = partial, spoken: String = "Sincronizzazione parziale") {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            FluidSyncAction(status = status, onRetry = {}, modifier = Modifier.align(Alignment.TopEnd))
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    advance(600)
    val indicator = compose.onAllNodesWithContentDescription(spoken).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config }
    val action = indicator.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    Snapshot.sendApplyNotifications()
    advance(1_200)
  }

  /** Dove il testo del nodo è disegnato davvero (la prima riga), in dp della radice: da sinistra a destra. */
  private data class Line(val left: Float, val right: Float) {
    val center: Float get() = (left + right) / 2f
  }

  private fun textNode(text: String, substring: Boolean = false): SemanticsNode =
    compose.onAllNodesWithText(text, substring = substring, useUnmergedTree = true)
      .fetchSemanticsNodes().firstOrNull { SemanticsActions.GetTextLayoutResult in it.config }
      ?: error("«$text» non c'è nel foglio")

  private fun line(text: String, substring: Boolean = false): Line {
    val node = textNode(text, substring)
    val layouts = ArrayList<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    val layout = layouts.first()
    val d = compose.density.density
    val x = node.positionInRoot.x
    return Line((x + layout.getLineLeft(0)) / d, (x + layout.getLineRight(0)) / d)
  }

  /** Le icone di serie dei toni che ci sono nel foglio, coi nomi che legge TalkBack (M-153). */
  private fun toneIcons(): List<SemanticsNode> = listOf("Informazione", "Avviso", "Errore", "Successo").flatMap {
    compose.onAllNodesWithContentDescription(it, useUnmergedTree = true).fetchSemanticsNodes()
  }

  /**
   * Dove sta la piastrella del tono accanto a [text], in dp della radice. La piastrella non ha un nodo suo nella semantica:
   * è il layout più esterno che contiene l'icona e non il testo, cioè il primo pezzo della riga della scheda.
   */
  private fun tile(text: SemanticsNode): Line {
    val textLayouts = generateSequence(text.layoutInfo) { it.parentInfo }.toSet()
    val tile = generateSequence(toneIcons().single().layoutInfo) { it.parentInfo }.takeWhile { it !in textLayouts }.last()
    val left = tile.coordinates.positionInRoot().x
    return Line(left / compose.density.density, (left + tile.coordinates.size.width) / compose.density.density)
  }

  @Test fun `il titolo e la riga Aggiornato sono un'intestazione centrata`() {
    openDetails()
    val title = line("Sincronizzazione")
    val updated = line("Aggiornato 5 min fa")
    val screen = compose.onRoot().fetchSemanticsNode().size.width / compose.density.density
    assertEquals("il titolo è al centro del foglio ($title su $screen dp)", screen / 2f, title.center, 2f)
    assertEquals("la riga «Aggiornato …» è centrata come il titolo ($updated, titolo $title)", title.center, updated.center, 1f)
  }

  @Test fun `con la piastrella del tono le frasi sotto la scheda partono dal bordo della piastrella`() {
    openDetails()
    val message = "Il server della posta non ha risposto"
    val card = line(message, substring = true)
    val tile = tile(textNode(message, substring = true))
    val sections = line("Non aggiornate: Archivio, Spam")
    println("F8.67 M-77 con piastrella: piastrella $tile, testo della scheda ${card.left}, frase ${sections.left}")
    assertTrue("la scheda ha il suo margine: la piastrella sta a ${tile.left} dp", tile.left > 30f)
    assertTrue("il testo della scheda (${card.left} dp) sta dopo la piastrella ($tile)", card.left > tile.right)
    assertEquals("«Non aggiornate» comincia dove comincia la piastrella della scheda", tile.left, sections.left, 1f)
  }

  @Test fun `senza piastrella le frasi sotto la scheda partono dal bordo del testo della scheda`() {
    openDetails(offline, spoken = "Nessuna connessione")
    val card = line("Le modifiche partono appena torna la rete")
    val sections = line("Non aggiornate: Archivio, Spam")
    println("F8.67 M-77 senza piastrella: testo della scheda ${card.left}, frase ${sections.left}")
    assertEquals("senza rete il tono è neutro e la scheda non ha la piastrella", 0, toneIcons().size)
    assertTrue("la scheda ha il suo margine: il testo sta a ${card.left} dp", card.left > 30f)
    assertEquals("«Non aggiornate» comincia dove comincia il testo della scheda", card.left, sections.left, 1f)
  }
}
