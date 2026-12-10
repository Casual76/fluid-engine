package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferTags
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * R37 · E-113 (Pampa Archive) · La pagina «Trasferimenti» nell'albero vero.
 *
 * 1. **Frazione non nota → barra indeterminata.** Un trasferimento in corso di cui non si sa il peso (una conversione
 *    di durata ignota) disegnava `FluidProgressBar(progress = { 0f })`, cioe' una barra **vuota**: ferma, come se non
 *    partisse mai. Ora, mentre corre, e' [dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar]. Quando la
 *    frazione e' nota la barra e' quella di prima, con la sua frazione. Un lavoro fermo (in coda, in pausa, in attesa)
 *    senza frazione non anima niente: la sua pista resta quella di prima.
 * 2. **`phase`.** Il passo («Passo 2 di 3») e' un testo suo, **accanto** al sottotitolo e non dentro: il sottotitolo
 *    resta quello dell'app, parola per parola, e TalkBack legge il passo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
class R37E113TransferBarAndPhaseUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    Locale.setDefault(Locale.ITALY)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private class Controls : FluidTransferControls {
    override fun pause(id: String) {}
    override fun resume(id: String) {}
    override fun retry(id: String) {}
    override fun force(id: String) {}
    override fun cancel(id: String) {}
    override fun clearFinished() {}
  }

  private fun show(vararg items: FluidTransferItem) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val modal = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modal) {
          Box(Modifier.fillMaxSize()) {
            FluidTransfersPage(items.toList(), Controls())
            FluidGlassModalHost(state = modal, backdrop = null)
          }
        }
      }
    }
    advance(1200)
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

  private fun node(matcher: SemanticsMatcher): SemanticsNode =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().single()

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  private fun bar(id: String): ProgressBarRangeInfo? =
    node(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, FluidTransferTags.bar(id)))
      .config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)

  private fun texts(node: SemanticsNode): List<String> =
    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

  private fun withText(text: String) = SemanticsMatcher("il testo «$text»") { texts(it) == listOf(text) }

  private fun item(
    id: String,
    state: FluidTransferState,
    done: Long = 0L,
    total: Long = -1L,
    subtitle: String? = null,
    phase: String? = null,
    title: String = "Documento.docx",
  ) = FluidTransferItem(id, title, FluidTransferDirection.Copy, state, done, total, subtitle = subtitle, phase = phase)

  // --- La barra ---------------------------------------------------------------------------------------------------

  @Test fun `un trasferimento che corre senza frazione ha la barra indeterminata, non una vuota`() {
    show(item("ignoto", FluidTransferState.Running, subtitle = "Conversione in PDF"))
    assertEquals(ProgressBarRangeInfo.Indeterminate, bar("ignoto"))
    // Mentre il tempo passa resta quella: non si ricompone in una barra vuota.
    advance(900)
    assertEquals(ProgressBarRangeInfo.Indeterminate, bar("ignoto"))
  }

  @Test fun `con la frazione nota la barra e' quella di prima, con la sua frazione`() {
    show(
      item("quarto", FluidTransferState.Running, done = 12_000_000L, total = 48_000_000L),
      item("meta", FluidTransferState.Running, done = 24_000_000L, total = 48_000_000L),
    )
    assertEquals(ProgressBarRangeInfo(0.25f, 0f..1f), bar("quarto"))
    assertEquals(ProgressBarRangeInfo(0.5f, 0f..1f), bar("meta"))
  }

  @Test fun `un lavoro fermo senza frazione non anima niente, la pista e' quella di prima`() {
    show(
      item("coda", FluidTransferState.Queued),
      item("pausa", FluidTransferState.Paused),
      item("attesa", FluidTransferState.Waiting),
    )
    for (id in listOf("coda", "pausa", "attesa")) assertEquals(id, ProgressBarRangeInfo(0f, 0f..1f), bar(id))
  }

  // --- Il passo ---------------------------------------------------------------------------------------------------

  @Test fun `il passo e' un testo suo, accanto al sottotitolo e non dentro`() {
    show(item("passo", FluidTransferState.Running, subtitle = "Conversione in PDF", phase = "Passo 2 di 3"))
    val subtitle = node(withText("Conversione in PDF"))
    val phase = node(withText("Passo 2 di 3"))
    assertFalse("il sottotitolo e' quello dell'app, senza il passo", texts(subtitle).single().contains("Passo"))
    val a: Rect = subtitle.boundsInRoot
    val b: Rect = phase.boundsInRoot
    assertTrue("sulla stessa riga: sottotitolo $a, passo $b", b.top < a.bottom && a.top < b.bottom)
    assertTrue("dopo il sottotitolo: sottotitolo $a, passo $b", b.left >= a.right - 1f)
  }

  @Test fun `senza il passo non c'e' niente in piu'`() {
    show(item("niente", FluidTransferState.Running, subtitle = "Conversione in PDF"))
    assertTrue(nodes(SemanticsMatcher("un passo") { n -> texts(n).any { it.startsWith("Passo") } }).isEmpty())
    assertEquals(1, nodes(withText("Conversione in PDF")).size)
  }

  @Test fun `senza sottotitolo il passo si vede lo stesso`() {
    show(item("solo", FluidTransferState.Running, phase = "Passo 1 di 3"))
    assertEquals(1, nodes(withText("Passo 1 di 3")).size)
  }

  @Test fun `TalkBack legge il passo con il nome e lo stato della riga`() {
    show(item("voce", FluidTransferState.Running, subtitle = "Conversione in PDF", phase = "Passo 2 di 3", title = "Relazione.docx"))
    val column = node(SemanticsMatcher("la colonna della riga") { n ->
      n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.startsWith("Relazione.docx,") }
    })
    val spoken = column.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().first()
    assertTrue("«$spoken» deve dire il passo", spoken.contains("Passo 2 di 3"))
    assertNotNull(column)
  }
}
