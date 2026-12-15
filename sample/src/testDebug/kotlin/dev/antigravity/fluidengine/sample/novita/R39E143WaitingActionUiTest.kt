package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.foundation.FluidConditionReason
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferAppAction
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferFailureAction
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferTags
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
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
 * R39 · E-143 (Pampa Archive, E-C11) · «Trasferimenti»: un'azione dell'app anche sulle righe «In attesa».
 *
 * Le conversioni ferme in attesa dei motori devono dire «Scarica…» e aprire una domanda dell'app, non «Fallo comunque» che
 * forza. `waitingAction` ha la forma di `failureAction`: se l'app dà un'azione, nella riga «In attesa» prende il posto di
 * «Fallo comunque» (etichetta, nome per TalkBack, `onClick` dell'app, mai `controls.force`); con `null` la riga è quella
 * di oggi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
class R39E143WaitingActionUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before fun start() {
    Locale.setDefault(Locale.ITALY)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private class Controls : FluidTransferControls {
    val calls = ArrayList<String>()
    override fun pause(id: String) { calls += "pause:$id" }
    override fun resume(id: String) { calls += "resume:$id" }
    override fun retry(id: String) { calls += "retry:$id" }
    override fun force(id: String) { calls += "force:$id" }
    override fun cancel(id: String) { calls += "cancel:$id" }
    override fun clearFinished() { calls += "clear" }
  }

  /** Una conversione ferma in attesa dei motori, che «Fallo comunque» farebbe partire (dati mobili). */
  private val waiting = FluidTransferItem(
    "converti", "Vacanze.heic", FluidTransferDirection.Copy, FluidTransferState.Waiting,
    waitingFor = listOf(FluidConditionReason.Metered), canForce = true, waitingPhrase = "Mancano i motori",
  )

  /** Un'attesa che non si può forzare (manca la rete): il suo tasto è «Annulla», non «Fallo comunque». */
  private val offline = waiting.copy(
    id = "senza-rete", title = "Album.heic", waitingFor = listOf(FluidConditionReason.Offline), canForce = false, canPause = false,
  )

  private val running = FluidTransferItem(
    "corre", "Gita.mp4", FluidTransferDirection.Download, FluidTransferState.Running, 1_000_000L, 4_000_000L, canPause = true,
  )
  private val failed = FluidTransferItem(
    "fallito", "Contratto.pdf", FluidTransferDirection.Upload, FluidTransferState.Failed,
  )

  // --- La riga di oggi ----------------------------------------------------------------------------------------------

  @Test fun `senza azione la riga in attesa dice Fallo comunque e forza`() {
    val controls = Controls()
    host { FluidTransfersPage(listOf(waiting), controls, failureAction = { null }) }
    assertTrue(text(FluidTransferTags.action(waiting.id)).contains("Fallo comunque"))
    assertEquals(listOf("Fallo comunque", "Annulla"), talkBack(waiting.id))
    tap(FluidTransferTags.action(waiting.id))
    assertEquals(listOf("force:${waiting.id}"), controls.calls)
  }

  @Test fun `con null per quella riga resta tutto come senza waitingAction`() {
    val controls = Controls()
    var useResolver by mutableStateOf(false)
    host {
      if (useResolver) FluidTransfersPage(listOf(waiting, running), controls, failureAction = { null }, waitingAction = { null })
      else FluidTransfersPage(listOf(waiting, running), controls, failureAction = { null })
    }
    val row = FluidTransferTags.row(waiting.id)
    val button = FluidTransferTags.action(waiting.id)
    val oldRow = node(row).boundsInRoot
    val oldButton = node(button).boundsInRoot
    val oldSpeech = text(row)
    val oldActions = talkBack(waiting.id)

    useResolver = true
    advance(600)
    assertEquals(oldRow, node(row).boundsInRoot)
    assertEquals(oldButton, node(button).boundsInRoot)
    assertEquals(oldSpeech, text(row))
    assertEquals(oldActions, talkBack(waiting.id))
    tap(button)
    assertEquals(listOf("force:${waiting.id}"), controls.calls)
  }

  // --- L'azione dell'app --------------------------------------------------------------------------------------------

  @Test fun `con un'azione dell'app il tasto ha la sua etichetta e il suo onClick, mai controls force`() {
    val controls = Controls()
    val asked = ArrayList<String>()
    val app = ArrayList<String>()
    host {
      FluidTransfersPage(
        listOf(waiting), controls,
        waitingAction = { item -> asked += item.id; FluidTransferAppAction("Scarica i motori…") { app += item.id } },
      )
    }
    val button = FluidTransferTags.action(waiting.id)
    assertTrue("l'etichetta dell'app: ${text(button)}", text(button).contains("Scarica i motori…"))
    assertEquals("«Fallo comunque» non c'è più", 0, compose.onAllNodes(hasText("Fallo comunque"), useUnmergedTree = true).fetchSemanticsNodes().size)
    assertTrue("nemmeno per TalkBack: ${talkBack(waiting.id)}", talkBack(waiting.id).none { it == "Fallo comunque" })
    tap(button)
    assertEquals(listOf(waiting.id), app)
    assertEquals("controls.force non si chiama", emptyList<String>(), controls.calls)
    assertEquals(setOf(waiting.id), asked.toSet())
  }

  @Test fun `TalkBack offre l'etichetta dell'app al posto di Fallo comunque e la attiva una volta sola`() {
    val app = ArrayList<String>()
    val controls = Controls()
    host {
      FluidTransfersPage(listOf(waiting), controls, waitingAction = { FluidTransferAppAction("Scarica i motori…") { app += it.id } })
    }
    assertEquals(listOf("Scarica i motori…", "Annulla"), talkBack(waiting.id))
    val actions = node(FluidTransferTags.row(waiting.id)).children
      .flatMap { it.config.getOrNull(SemanticsActions.CustomActions).orEmpty() }
    val action = actions.single { it.label == "Scarica i motori…" }
    compose.runOnUiThread { assertTrue(action.action()) }
    assertEquals(listOf(waiting.id), app)
    assertEquals(emptyList<String>(), controls.calls)
  }

  @Test fun `l'azione dell'app e' anche un FluidTransferFailureAction, la stessa classe`() {
    val action: FluidTransferFailureAction = FluidTransferAppAction("Scarica…") {}
    assertEquals("Scarica…", action.label)
    val back: FluidTransferAppAction = FluidTransferFailureAction("Dai l’accesso") {}
    assertEquals("Dai l’accesso", back.label)
  }

  @Test fun `il resolver riguarda solo le righe in attesa`() {
    val asked = ArrayList<String>()
    val waitingAsked = ArrayList<String>()
    host {
      FluidTransfersPage(
        listOf(waiting, running, failed), Controls(),
        failureAction = { asked += it.id; null },
        waitingAction = { waitingAsked += it.id; null },
      )
    }
    assertEquals(setOf(failed.id), asked.toSet())
    assertEquals(setOf(waiting.id), waitingAsked.toSet())
  }

  @Test fun `una riga in attesa che non si puo' forzare tiene il suo tasto e aggiunge quello dell'app`() {
    val controls = Controls()
    val app = ArrayList<String>()
    host {
      FluidTransfersPage(listOf(offline), controls, waitingAction = { FluidTransferAppAction("Controlla la rete") { app += it.id } })
    }
    // Il tasto di prima («Annulla») resta, e c'e' quello dell'app accanto: due azioni, nessuna perduta.
    val labels = compose.onAllNodes(hasText("Annulla").or(hasText("Controlla la rete")), useUnmergedTree = true)
      .fetchSemanticsNodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
    assertTrue("i due tasti: $labels", "Annulla" in labels && "Controlla la rete" in labels)
    assertEquals(listOf("Annulla", "Controlla la rete"), talkBack(offline.id))
    tap(FluidTransferTags.action(offline.id))
    assertEquals(listOf("cancel:${offline.id}"), controls.calls)
    assertEquals(emptyList<String>(), app)
  }

  // --- L'etichetta lunga --------------------------------------------------------------------------------------------

  @Test fun `un'etichetta lunga va a capo e resta intera, dentro la riga`() {
    val label = "Scarica i motori di conversione per le foto"
    host {
      // Il testo al 200%: la parola lunga non sta su una riga.
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2.0f)) {
        FluidTransfersPage(listOf(waiting), Controls(), waitingAction = { FluidTransferAppAction(label) {} })
      }
    }
    val nodes = compose.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals("etichetta visibile una volta", 1, nodes.size)
    val node = nodes.single()
    val layouts = ArrayList<TextLayoutResult>()
    compose.runOnUiThread { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts) }
    val layout = layouts.single()
    val last = layout.lineCount - 1
    assertTrue("a capo: ${layout.lineCount} righe", layout.lineCount > 1)
    assertEquals("le righe contengono tutto il testo", label.length, layout.getLineEnd(last))
    val bounds = node.boundsInRoot
    for (line in 0..last) {
      assertTrue("riga ${line + 1} non tagliata", !layout.isLineEllipsized(line))
      assertTrue("riga ${line + 1} nel riquadro", layout.getLineRight(line) <= bounds.width + 1f && layout.getLineBottom(line) <= bounds.height + 1f)
    }
    val row = node(FluidTransferTags.row(waiting.id)).boundsInRoot
    assertTrue("il tasto sta dentro la riga: $bounds in $row", bounds.left >= row.left && bounds.right <= row.right && bounds.bottom <= row.bottom)
  }

  // --- Gli aiuti ---------------------------------------------------------------------------------------------------

  private fun host(content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val modal = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modal) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(state = modal, backdrop = null)
          }
        }
      }
    }
    advance(300)
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun node(tag: String): SemanticsNode = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()

  /** Le parole sotto [tag], testi e descrizioni. */
  private fun text(tag: String): String {
    val texts = ArrayList<String>()
    fun walk(n: SemanticsNode) {
      n.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }
      n.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { texts += it }
      n.children.forEach(::walk)
    }
    walk(node(tag))
    return texts.joinToString(" ")
  }

  /** Le azioni di TalkBack della riga [id]. */
  private fun talkBack(id: String): List<String> {
    val actions = ArrayList<String>()
    fun walk(n: SemanticsNode) {
      n.config.getOrNull(SemanticsActions.CustomActions)?.forEach { actions += it.label }
      n.children.forEach(::walk)
    }
    walk(node(FluidTransferTags.row(id)))
    return actions
  }

  private fun tap(tag: String) = tapAt(node(tag).boundsInRoot)

  private fun tapAt(bounds: Rect) {
    val finger = MaterialFinger(view)
    val at = bounds.center
    finger.down(at)
    advance(80)
    finger.up(at)
    advance(500)
  }
}
