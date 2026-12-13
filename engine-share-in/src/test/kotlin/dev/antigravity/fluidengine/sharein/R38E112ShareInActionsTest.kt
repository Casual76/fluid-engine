package dev.antigravity.fluidengine.sharein

import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composer
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.lang.reflect.Method

/**
 * R38 · E-112 (`engine-share-in/FluidShareInSheet.kt`):
 * - `FluidShareInSheet(..., actions: List<FluidShareInAction> = emptyList())` con ponte `@Deprecated(HIDDEN)` per la
 *   firma JVM della R37;
 * - le azioni compaiono sotto le destinazioni, ricevono [FluidShareInContent] (copie sicure + `nameOf`), bloccano la
 *   chiusura con [FluidShareInPhase.Saving] finché girano, chiudono al termine e mostrano l'errore se lanciano.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w600dp-h900dp-xhdpi")
class R38E112ShareInActionsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun readyState(): Pair<FluidShareInState, File> {
    val file = File(compose.activity.cacheDir, "r38-e112-doc.pdf").apply { writeBytes(ByteArray(256) { 1 }) }
    val source = FluidIncomingFile(Uri.parse("content://share.example/doc.pdf"), "application/pdf", "doc.pdf", 256L)
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Files(listOf(source))
      copies = listOf(FluidCopiedFile(source, file, null))
      phase = FluidShareInPhase.Ready
    }
    return state to file
  }

  private fun settle(until: () -> Boolean) {
    compose.waitUntil(15_000) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      until()
    }
  }

  private fun status(): String =
    compose.onAllNodes(hasAnyAncestor(hasTestTag(FluidShareInTags.Status)), useUnmergedTree = true).fetchSemanticsNodes()
      .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { t -> t.text } }.joinToString("\n")

  @Test fun `FluidShareInSheet tiene la firma JVM della R37 e aggiunge actions in coda`() {
    val methods = Class.forName("dev.antigravity.fluidengine.sharein.FluidShareInSheetKt").declaredMethods
      .filter { it.name == "FluidShareInSheet" && !it.name.endsWith("\$default") }
      .map(::realParams)
    val newest = methods.maxByOrNull { it.size }!!
    val r37 = newest.dropLast(1)
    assertEquals("la nuova firma ha 11 parametri", 11, newest.size)
    assertEquals("l'ultimo parametro e' List<FluidShareInAction>", List::class.java, newest.last())
    assertEquals("la firma della R37 a 10 parametri resta nel bytecode", 1, methods.count { it == r37 })
  }

  @Test fun `le azioni stanno sotto le destinazioni, ricevono FluidShareInContent e bloccano la chiusura durante Saving`() {
    val (state, file) = readyState()
    val destinations = listOf(FluidShareInDestination("archivio", "Archivio"))
    val gate = CompletableDeferred<Unit>()
    var received: FluidShareInContent? = null
    var closed = 0

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        FluidShareInSheet(
          state = state,
          destinations = destinations,
          onSave = { _, _ -> },
          onClose = { closed++ },
          title = "Pampa Archive",
          editableName = true,
          actions = listOf(
            FluidShareInAction(id = "converti", title = "Converti…", icon = FluidIcons.Refresh) { content ->
              received = content
              gate.await()
            },
          ),
        )
      }
    }

    compose.onNodeWithTag(FluidShareInTags.destination("archivio")).assertIsDisplayed()
    compose.onNodeWithTag(FluidShareInTags.action("converti")).assertIsDisplayed()
    val destBounds = compose.onNodeWithTag(FluidShareInTags.destination("archivio")).fetchSemanticsNode().boundsInRoot
    val actionBounds = compose.onNodeWithTag(FluidShareInTags.action("converti")).fetchSemanticsNode().boundsInRoot
    assertTrue("l'azione deve stare sotto le destinazioni: $actionBounds / $destBounds", actionBounds.top >= destBounds.bottom)

    // Rinominando il file singolo, anche l'azione deve ricevere il nome finale in content.nameOf(file).
    compose.runOnIdle { state.nameStem = "Contratto" }
    compose.waitForIdle()

    compose.onNodeWithTag(FluidShareInTags.action("converti")).performClick()
    settle { received != null && state.phase == FluidShareInPhase.Saving }

    assertNotNull(received)
    assertEquals(listOf(file), received!!.files)
    assertEquals("Contratto.pdf", received!!.nameOf(file))
    assertEquals(FluidShareInPhase.Saving, state.phase)

    // Blocco Saving: Annulla e Salva spenti; velo e Back non chiudono il foglio.
    compose.onNodeWithTag(FluidShareInTags.Cancel).assertIsNotEnabled()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    compose.onNodeWithTag(FluidShareInTags.Scrim).performTouchInput { click() }
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
    assertEquals("mentre l'azione gira il foglio non si chiude", 0, closed)

    // Completamento: passa a Saved e chiude il foglio.
    gate.complete(Unit)
    settle { state.phase == FluidShareInPhase.Saved && closed == 1 }
    assertEquals(1, closed)
  }

  @Test fun `un errore nell'azione lascia il foglio aperto in Ready con lo stato di errore`() {
    val (state, _) = readyState()
    var closed = 0

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        FluidShareInSheet(
          state = state,
          destinations = emptyList(),
          onSave = { _, _ -> },
          onClose = { closed++ },
          title = "Pampa Archive",
          actions = listOf(
            FluidShareInAction(id = "converti", title = "Converti…") {
              throw IllegalStateException("convertitore occupato")
            },
          ),
        )
      }
    }

    // Anche senza destinazioni l'azione parte.
    compose.onNodeWithTag(FluidShareInTags.action("converti")).performClick()
    settle { state.failed && state.phase == FluidShareInPhase.Ready }
    assertEquals(0, closed)
    assertTrue("mostra l'errore di salvataggio: ${status()}", "Non si è salvato" in status())
    compose.onNodeWithTag(FluidShareInTags.Cancel).assertIsEnabled()
  }

  @Test fun `R3 CancellationException o TimeoutCancellationException in azione non incastrano il foglio in Saving`() {
    val (state, _) = readyState()
    var closed = 0
    var mode = "cancel"

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        FluidShareInSheet(
          state = state,
          destinations = listOf(FluidShareInDestination("archivio", "Archivio")),
          onSave = { _, _ -> },
          onClose = { closed++ },
          title = "Pampa Archive",
          actions = listOf(
            FluidShareInAction(id = "converti", title = "Converti…") {
              if (mode == "cancel") {
                throw CancellationException("utente ha annullato")
              } else {
                withTimeout(15) { delay(5_000) }
              }
            },
          ),
        )
      }
    }

    compose.onNodeWithTag(FluidShareInTags.action("converti")).performClick()
    settle { state.phase == FluidShareInPhase.Ready }
    assertEquals(FluidShareInPhase.Ready, state.phase)
    assertEquals(0, closed)
    compose.onNodeWithTag(FluidShareInTags.Cancel).assertIsEnabled()

    mode = "timeout"
    compose.onNodeWithTag(FluidShareInTags.action("converti")).performClick()
    settle { state.phase == FluidShareInPhase.Ready }
    assertEquals(FluidShareInPhase.Ready, state.phase)
    assertEquals(0, closed)
    compose.onNodeWithTag(FluidShareInTags.Cancel).assertIsEnabled()
  }

  @Test fun `senza azioni non compare nessuna riga extra`() {
    val (state, _) = readyState()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        FluidShareInSheet(
          state = state,
          destinations = listOf(FluidShareInDestination("archivio", "Archivio")),
          onSave = { _, _ -> },
          onClose = {},
          title = "Pampa Archive",
        )
      }
    }
    compose.onNodeWithTag(FluidShareInTags.destination("archivio")).assertIsDisplayed()
    assertTrue(compose.onAllNodesWithText("Converti…").fetchSemanticsNodes().isEmpty())
    assertFalse(runCatching { compose.onNodeWithTag(FluidShareInTags.action("converti")).assertExists() }.isSuccess)
  }
}
