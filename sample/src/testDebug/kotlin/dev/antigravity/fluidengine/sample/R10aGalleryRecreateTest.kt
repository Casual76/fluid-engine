package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import dev.antigravity.fluidengine.sample.novita.F8p27Tags
import dev.antigravity.fluidengine.sample.novita.NewElementsTags
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import java.time.Duration
import org.junit.After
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
 * R10-A · La galleria dopo una ricreazione: la pila delle pagine e lo stato della scena tornano.
 *
 * Il caso del turno A sul Tab S9 (29/11): la galleria aperta coi tocchi, «Da provare» › «Gli allegati in un foglio» ›
 * Lancio.jpg nel visore; Android rifà l'attività. Con la R9 e la R10 la galleria ripartiva da «Da provare»: la pila stava
 * in un `remember`. Qui la ricreazione è `ActivityScenario.recreate()` (lo stato salvato in un `Bundle` e un'attività
 * nuova), nella stessa JVM: l'altra metà del difetto, la chiave delle pagine che cambia in un processo nuovo, la prova
 * [R10aGalleryKeyTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R10aGalleryRecreateTest {
  @get:Rule val compose = createEmptyComposeRule()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher).fetchSemanticsNodes()

  /** Aspetta [condition], col tempo delle prove e un po' di tempo vero (i file degli allegati si preparano in sottofondo). */
  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(300) {
      if (runCatching(condition).getOrDefault(false)) return
      advance(48)
      Thread.sleep(5)
    }
    throw AssertionError("non è successo: $what")
  }

  /** Un tocco dato come TalkBack (l'azione del nodo): niente coordinate da tenere aggiornate. */
  private fun click(node: SemanticsNode) {
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    advance(800)
  }

  /** Il nodo toccabile [matcher], scorrendo la lista più grande della pagina finché non c'è. */
  private fun find(what: String, matcher: SemanticsMatcher): SemanticsNode {
    repeat(80) {
      nodes(matcher).firstOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null }?.let { return it }
      val scroll = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        .filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        .maxByOrNull { it.size.width.toLong() * it.size.height }
        ?: throw AssertionError("niente da scorrere cercando $what")
      compose.runOnUiThread { scroll.config[SemanticsActions.ScrollBy].action?.invoke(0f, scroll.size.height * 0.6f) }
      advance(700)
    }
    throw AssertionError("non trovo $what")
  }

  /** Il foglio del visore: si chiama col nome del file (R5), «File» per un file senza informazioni. */
  private val viewer = SemanticsMatcher("il foglio del visore") {
    it.config.getOrNull(SemanticsProperties.PaneTitle) in setOf("Lancio", "File")
  }

  private fun viewerOpen() = compose.onAllNodes(viewer, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun sceneShown() = nodes(hasTestTag(F8p27Tags.Scene)).isNotEmpty()

  @Test fun laGalleriaRiportaLaPilaELaScenaDopoLaRicreazione() {
    compose.mainClock.autoAdvance = false
    ActivityScenario.launch(GalleryActivity::class.java).use { scenario ->
      advance(1_200)
      assertTrue("si parte da «Da provare»", nodes(hasTestTag("to-try-page")).isNotEmpty())
      // Coi tocchi, senza extra: «Da provare» › la voce del visore in un foglio › la scena › Lancio.jpg.
      click(find("la voce «Gli allegati in un foglio»", hasText("Apri: Elementi nuovi › Gli allegati in un foglio", substring = true)))
      click(find("la riga della scena degli allegati", hasTestTag(NewElementsTags.row("visore-foglio"))))
      waitFor("la scena degli allegati") { sceneShown() }
      waitFor("la riga di Lancio.jpg") { nodes(hasTestTag(F8p27Tags.attachment("lancio"))).isNotEmpty() }
      click(nodes(hasTestTag(F8p27Tags.attachment("lancio"))).first())
      waitFor("il visore") { viewerOpen() }
      advance(900)

      // Android rifà l'attività: lo stato salvato passa in un Bundle e l'attività nuova compone da capo.
      scenario.recreate()
      advance(1_200)
      assertTrue("dopo la ricreazione la galleria non riparte da «Da provare»", nodes(hasTestTag("to-try-page")).isEmpty())
      waitFor("la scena degli allegati dopo la ricreazione") { sceneShown() }
      waitFor("il visore su Lancio.jpg dopo la ricreazione") { viewerOpen() }
    }
  }
}
