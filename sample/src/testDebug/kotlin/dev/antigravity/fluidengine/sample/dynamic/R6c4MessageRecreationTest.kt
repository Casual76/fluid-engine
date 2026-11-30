package dev.antigravity.fluidengine.sample.dynamic

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.AnnotatedString
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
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
 * R6 · C4 (w4 sol 3): «Elementi dinamici › Messaggio» dopo una ricreazione. R10-A aveva reso salvabili la pila della
 * galleria e la scena, e la bozza della scena lo era già; il vassoio degli allegati e il file aperto nel visore stavano in
 * un `remember`: Android rifaceva l'attività e la foto andava aggiunta e riaperta. Ora tornano la bozza, l'allegato nel
 * vassoio e il visore sulla foto.
 *
 * La ricreazione è un registro salvabile a mano, con fotogrammi in mezzo ([Recreation]): con l'orologio fermo
 * `StateRestorationTester` non fa uscire niente dalla composizione, e la prova passerebbe anche col difetto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h900dp-xhdpi")
class R6c4MessageRecreationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  /** Aspetta [condition] col tempo delle prove e un po' di tempo vero: i file degli allegati si preparano in sottofondo. */
  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(240) {
      if (runCatching(condition).getOrDefault(false)) return
      advance(32)
      Thread.sleep(20)
    }
    throw AssertionError("non è successo: $what")
  }

  private fun click(node: SemanticsNode) {
    val action = node.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  private fun attachment(): SemanticsNode? = compose.onAllNodes(
    SemanticsMatcher("l'allegato «Foto 1»") {
      it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d.startsWith("Foto 1") } == true
    },
  ).fetchSemanticsNodes().firstOrNull()

  /** Il foglio del visore: si chiama col nome del file, «File» finché il file non è aperto. */
  private val viewer = SemanticsMatcher("il foglio del visore") {
    it.config.getOrNull(SemanticsProperties.PaneTitle) in setOf("File", "Lancio", "Eileen Collins", "Quaderno di campo")
  }

  private fun viewerOpen() = compose.onAllNodes(viewer, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun draft(): String? = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
    .firstNotNullOfOrNull { node -> node.config.getOrNull(SemanticsProperties.EditableText)?.text?.takeIf { it.isNotEmpty() } }

  @Test fun laScenaMessaggioRitrovaBozzaAllegatoEVisoreDopoLaRicreazione() {
    val recreation = Recreation()
    compose.setContent {
      recreation.Host {
        FluidTheme(settings = remember { EngineSettings() }) {
          val modals = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
            Box(Modifier.fillMaxSize()) {
              DynamicElementsPage(onBack = {}, initial = DynamicScene.MessageComposer)
              FluidGlassModalHost(modals, backdrop = null)
            }
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    advance(600)

    // La bozza, poi una foto col «+», poi il tocco sulla foto: il visore.
    val field = compose.onAllNodes(hasText("Messaggio") or hasContentDescription("Messaggio")).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config && SemanticsActions.SetText !in it.config }
    click(field)
    val editable = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().first()
    compose.runOnUiThread { editable.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(Draft)) }
    advance(300)
    assertEquals("la bozza", Draft, draft())
    val add = compose.onAllNodes(hasContentDescription("Aggiungi un allegato")).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config }
    click(add)
    assertTrue("l'allegato è nel vassoio", attachment() != null)
    waitFor("l'allegato pronto da aprire") { attachment()?.config?.contains(SemanticsActions.OnClick) == true }
    click(requireNotNull(attachment()))
    waitFor("il visore sulla foto") { viewerOpen() }
    advance(600)

    // Android rifà l'attività: lo stato salvabile passa in un registro nuovo, tutto il resto rinasce.
    recreation.recreate { advance(it) }

    waitFor("la bozza dopo la ricreazione") { draft() == Draft }
    waitFor("l'allegato nel vassoio dopo la ricreazione") { attachment() != null }
    waitFor("il visore sulla foto dopo la ricreazione") { viewerOpen() }
  }

  /** La ricreazione dell'attività: lo stato salvabile torna in un registro nuovo, tutto il resto rinasce. */
  private class Recreation {
    var registry by mutableStateOf(newRegistry(null))
    var shown by mutableStateOf(true)

    private fun newRegistry(saved: Map<String, List<Any?>>?) =
      SaveableStateRegistry(saved) { it is java.io.Serializable || it is android.os.Parcelable }

    @Composable
    fun Host(content: @Composable () -> Unit) {
      CompositionLocalProvider(LocalSaveableStateRegistry provides registry) { if (shown) content() }
    }

    fun recreate(frames: (Int) -> Unit) {
      val saved = registry.performSave()
      shown = false
      frames(64)
      registry = newRegistry(saved)
      shown = true
      frames(64)
    }
  }

  private companion object {
    const val Draft = "Ti mando la foto del cantiere"
  }
}
