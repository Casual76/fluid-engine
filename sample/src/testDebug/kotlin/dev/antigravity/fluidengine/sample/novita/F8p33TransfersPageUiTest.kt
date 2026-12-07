package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityKind
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Unarchive
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferActivity
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferTags
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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
 * F8.33 · E-12 di Pampa Archive nella pagina vera: le righe di Copia, Sposta, Comprimi ed Estrai dicono cosa fanno («Estrazione
 * · 3 di 12 file…»), offrono il tasto che ha senso (uno spostamento che non si ferma offre «Annulla», una copia in pausa
 * «Riprendi», una compressione non riuscita «Riprova» con la frase leggibile), TalkBack ha solo le azioni che ci sono, e
 * la riga di uno scaricamento resta quella di prima. La pillola prende l'icona dell'operazione e non offre la pausa che
 * non c'è. Formato telefono (400 dp).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p33TransfersPageUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger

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

  private val items = listOf(
    FluidTransferItem("estrai", "Vacanze.zip", FluidTransferDirection.Extract, FluidTransferState.Running, 50_400_000L,
      120_000_000L, 2_100_000L, 17_000L, filesDone = 3, filesTotal = 12),
    FluidTransferItem("copia", "Documenti", FluidTransferDirection.Copy, FluidTransferState.Paused, 12_700_000L, 48_000_000L,
      filesDone = 2, filesTotal = 5),
    FluidTransferItem("sposta", "Foto 2025", FluidTransferDirection.Move, FluidTransferState.Running, 1_000_000L, 3_000_000L,
      canPause = false),
    FluidTransferItem("comprimi", "Progetto.zip", FluidTransferDirection.Compress, FluidTransferState.Failed,
      failure = FluidTransferFailure.conflict()),
    FluidTransferItem("apk", "Pampa Notes 2.4", FluidTransferDirection.Download, FluidTransferState.Running, 12_400_000L,
      48_000_000L, 2_100_000L, 17_000L),
  )

  @Test fun `copia, sposta, comprimi ed estrai - le parole, il tasto che ha senso e TalkBack`() {
    val controls = Controls()
    host { FluidTransfersPage(items, controls) }
    advance(600)
    // Una riga è un nodo solo per TalkBack: il nome, l'operazione con lo stato, i file e i byte, il passo.
    val extract = spoken("estrai")
    assertTrue(extract, "Vacanze.zip, Estrazione · 42%, 3 di 12 file · 50,4\u00A0MB di 120\u00A0MB" in extract)
    val copy = spoken("copia")
    assertTrue(copy, "Documenti, Copia, In pausa, 2 di 5 file · 12,7\u00A0MB di 48\u00A0MB" in copy)
    val compress = spoken("comprimi")
    assertTrue(compress, "Compressione non riuscita" in compress)
    assertTrue(compress, "C'è già un elemento con lo stesso nome" in compress)
    // La riga di prima non cambia: niente nome davanti ai numeri.
    val download = text(FluidTransferTags.row("apk"))
    assertTrue(download, "12,4\u00A0MB di 48\u00A0MB" in download)
    assertTrue(download, "Scaricamento" !in download)

    tap(FluidTransferTags.action("sposta"))
    tap(FluidTransferTags.action("copia"))
    tap(FluidTransferTags.action("comprimi"))
    tap(FluidTransferTags.action("estrai"))
    assertEquals(listOf("cancel:sposta", "resume:copia", "retry:comprimi", "pause:estrai"), controls.calls)

    assertEquals(listOf("Annulla"), talkBack("sposta"))
    assertEquals(listOf("Pausa", "Annulla"), talkBack("estrai"))
    assertEquals(listOf("Pausa", "Annulla"), talkBack("apk"))
  }

  @Test fun `la pillola prende l'icona dell'operazione e non offre la pausa che non c'e'`() {
    val activities = FluidActivityHostState()
    val controls = Controls()
    val move = items.first().copy(id = "estrai-tutto", canPause = false)
    host { FluidTransferActivity(activities, FluidTransferOverview(listOf(move)), controls) }
    advance(300)
    val shown = activities.current
    assertEquals(FluidActivityKind.Transfer, shown?.kind)
    assertSame(FluidIcons.Unarchive, shown?.icon)
    assertEquals(1, shown!!.actions.size)
    shown.actions.single().onClick()
    assertEquals(listOf("cancel:estrai-tutto"), controls.calls)
  }

  private fun host(content: @androidx.compose.runtime.Composable () -> Unit) {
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
    finger = MaterialFinger(view)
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

  private fun node(tag: String, merged: Boolean = false): SemanticsNode =
    compose.onNodeWithTag(tag, useUnmergedTree = !merged).fetchSemanticsNode()

  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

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

  /** Ciò che TalkBack dice della riga [id]: la descrizione del nodo della riga. */
  private fun spoken(id: String): String = text(FluidTransferTags.row(id))

  /** Le azioni di TalkBack della riga [id], senza «Apri». */
  private fun talkBack(id: String): List<String> {
    val actions = ArrayList<String>()
    fun walk(n: SemanticsNode) {
      n.config.getOrNull(SemanticsActions.CustomActions)?.forEach { actions += it.label }
      n.children.forEach(::walk)
    }
    walk(node(FluidTransferTags.row(id)))
    return actions
  }

  private fun tap(tag: String) {
    val at = bounds(tag).center
    finger.down(at)
    advance(80)
    finger.up(at)
    advance(500)
  }

  @Suppress("unused")
  private fun exists(tag: String): Boolean = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
}
