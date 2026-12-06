package dev.antigravity.fluidengine.sample.dynamic

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * F8.27b · Il riquadro di un allegato del composer non toglie mai l'allegato: toglierlo è della X. Sul Tab S9 (finestra R8,
 * 28/11) nella scena «Messaggio» della galleria un tocco sulla miniatura la toglieva invece di aprirla: la scena non passava
 * `onOpen`, e senza `onOpen` il riquadro di `FluidComposerAttachment` toglieva l'allegato (com'era la pillola di prima).
 *
 * - Col dito vero (eventi di tocco sulla vista): il tocco sul riquadro, lontano dalla X, non toglie niente; la X toglie.
 *   Per TalkBack il riquadro senza `onOpen` non ha un'azione, la X sì.
 * - Con `onOpen` il tocco sul riquadro apre e non toglie.
 * - La scena «Messaggio»: il tocco sull'allegato apre il foglio del visore, e l'allegato resta nel vassoio.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class F8p27bAttachmentTapUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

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

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    advance(600)
  }

  private val dp: Float get() = view.resources.displayMetrics.density

  /** Un tocco breve col dito vero, nelle coordinate della radice. */
  private fun tapAt(at: Offset) {
    val finger = MaterialFinger(view)
    finger.down(at)
    advance(48)
    finger.up(at)
    Snapshot.sendApplyNotifications()
    advance(400)
  }

  private fun tile(tag: String): SemanticsNode = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()

  @Test fun `senza onOpen il tocco sul riquadro non toglie l'allegato, la X sì`() {
    val removed = mutableListOf<String>()
    show {
      Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FluidComposerAttachment("Foto 1", onRemove = { removed += "foto" }, modifier = Modifier.testTag("foto"),
          style = FluidComposerAttachmentStyle.Photo) { Box(Modifier.fillMaxSize().background(Color(0xFF4A6FA5))) }
        FluidComposerAttachment("Documento 2", onRemove = { removed += "documento" }, modifier = Modifier.testTag("documento"),
          style = FluidComposerAttachmentStyle.File) { Box(Modifier.fillMaxSize().background(Color.White)) }
      }
    }
    // La foto: l'angolo in basso a sinistra, lontano dalla X (il suo bersaglio da 48 dp sta in alto a destra).
    val photo = tile("foto").boundsInRoot
    tapAt(Offset(photo.left + 8f * dp, photo.bottom - 8f * dp))
    // Il documento: la sua miniatura, a sinistra (la X sta in fondo alla riga).
    val document = tile("documento").boundsInRoot
    tapAt(Offset(document.left + 28f * dp, document.center.y))
    assertEquals("il tocco sul riquadro non toglie niente", emptyList<String>(), removed)
    // Per TalkBack il riquadro dice il nome e non offre «togli»; la X è un tasto suo.
    // Il riquadro col nome (da F8.27c il tag dell'app sta sul gruppo della foto con la sua X).
    val photoTile = compose.onAllNodes(hasContentDescription("Foto 1"), useUnmergedTree = true).fetchSemanticsNodes().single()
    assertFalse("il riquadro senza onOpen non ha un'azione", SemanticsActions.OnClick in photoTile.config)
    val x = compose.onAllNodes(hasContentDescription("Togli Foto 1"), useUnmergedTree = true).fetchSemanticsNodes().single()
    assertTrue("la X è un tasto", SemanticsActions.OnClick in x.config)
    assertTrue("la X ha il bersaglio da 48 dp", x.boundsInRoot.width >= 47.5f * dp && x.boundsInRoot.height >= 47.5f * dp)
    // La X, col dito, toglie.
    tapAt(x.boundsInRoot.center)
    assertEquals("la X toglie", listOf("foto"), removed)
  }

  @Test fun `con onOpen il tocco sul riquadro apre e non toglie`() {
    val removed = mutableListOf<String>()
    val opened = mutableListOf<String>()
    show {
      Row(Modifier.padding(24.dp)) {
        FluidComposerAttachment("Foto 1", onRemove = { removed += "foto" }, onOpen = { opened += "foto" },
          modifier = Modifier.testTag("foto"), style = FluidComposerAttachmentStyle.Photo) {
          Box(Modifier.fillMaxSize().background(Color(0xFF4A6FA5)))
        }
      }
    }
    val photo = tile("foto").boundsInRoot
    tapAt(Offset(photo.left + 8f * dp, photo.bottom - 8f * dp))
    assertEquals(listOf("foto"), opened)
    assertEquals(emptyList<String>(), removed)
  }

  @Test fun `nella scena Messaggio il tocco sull'allegato lo apre nel foglio del visore`() {
    show { DynamicElementsPage(onBack = {}, initial = DynamicScene.MessageComposer) }
    fun click(node: SemanticsNode) {
      val action = node.config[SemanticsActions.OnClick].action
      compose.runOnUiThread { action?.invoke() }
      Snapshot.sendApplyNotifications()
      advance(900)
    }
    val field = compose.onAllNodes(hasText("Messaggio") or hasContentDescription("Messaggio")).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config && SemanticsActions.SetText !in it.config }
    click(field)
    val add = compose.onAllNodes(hasContentDescription("Aggiungi un allegato")).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config }
    click(add)
    fun attachment(): SemanticsNode? = compose.onAllNodes(
      SemanticsMatcher("l'allegato «Foto 1»") {
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d.startsWith("Foto 1") } == true
      },
    ).fetchSemanticsNodes().firstOrNull()
    assertTrue("l'allegato è nel vassoio", attachment() != null)
    // I file della scena si preparano in sottofondo: l'allegato si apre quando il suo file è pronto.
    var tries = 0
    while (attachment()?.config?.contains(SemanticsActions.OnClick) != true && tries++ < 200) {
      advance(32)
      Thread.sleep(25)
    }
    click(requireNotNull(attachment()))
    // R5 (Opus 9 di `review/R5/w2`): il foglio si chiama col nome del file, «File» finché il file non è aperto.
    val sheet = SemanticsMatcher("il foglio del visore") {
      it.config.getOrNull(SemanticsProperties.PaneTitle) in setOf("File", "Lancio", "Eileen Collins", "Quaderno di campo")
    }
    assertTrue("l'allegato resta nel vassoio", attachment() != null)
    assertTrue("si è aperto il foglio del visore",
      compose.onAllNodes(sheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    assertTrue("il campo resta", compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty())
  }
}
