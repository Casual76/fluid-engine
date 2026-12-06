package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.live.FluidLiveOutcome
import dev.antigravity.fluidengine.foundation.live.FluidLiveUpdate
import dev.antigravity.fluidengine.foundation.live.FluidLiveUpdateSink
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHost
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.activity.mirrorOutside
import dev.antigravity.fluidengine.ui.fluid.activity.toLiveUpdate
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferActivity
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
 * F8.111 · Due richieste di Pampa Archive dalla sessione sul tablet del 5/12, nella pillola dei trasferimenti vera
 * (`FluidTransferActivity` dentro `FluidActivityHost`, con la barra di una `FluidScreen`):
 *
 * - **E-81**: un ripristino fermo su «C'è già un elemento con lo stesso nome» diceva «In pausa · 0 %» nella card, col segno
 *   della pausa e «In pausa» per TalkBack, perché la pausa era «nessun lavoro attivo». Ora la pausa è quella del lavoro
 *   mostrato: il conflitto dice «Serve una scelta» (testo, TalkBack, notifica), un lavoro in pausa dice ancora «In pausa».
 * - **E-82**: la pillola si chiudeva con la spunta anche quando il trasferimento che mostrava spariva senza esito (un'app che
 *   toglie le operazioni brevi finite, un «Da controllare» chiuso con «Va bene»), o prendeva l'esito di un altro lavoro della
 *   lista. Ora la spunta c'è solo col `Completed` del trasferimento mostrato; se no la pillola si chiude senza esito.
 *
 * L'esito si legge da uno specchio fuori dall'app (`mirrorOutside`), come la notifica viva. Usa solo le API di prima: sulla
 * base cadono tutte tranne quelle che guardano il comportamento che resta.
 */
// La prova legge le parole italiane di serie dell'engine: la lingua è l'italiano.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
class F8p111TransferPillTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var locale: Locale

  @Before fun start() {
    locale = Locale.getDefault()
    Locale.setDefault(Locale.ITALY)
  }

  @After fun stop() = Locale.setDefault(locale)

  private object Controls : FluidTransferControls {
    override fun pause(id: String) {}
    override fun resume(id: String) {}
    override fun retry(id: String) {}
    override fun force(id: String) {}
    override fun cancel(id: String) {}
    override fun clearFinished() {}
  }

  /** Lo specchio fuori dall'app: cosa riceve, nell'ordine. */
  private class Outside : FluidLiveUpdateSink {
    val calls = ArrayList<String>()
    override fun publish(update: FluidLiveUpdate) {
      if (calls.lastOrNull() != "publish") calls += "publish"
    }

    override fun finish(id: String, outcome: FluidLiveOutcome) {
      calls += when {
        outcome.succeeded -> "spunta"
        outcome.failed -> "errore: ${outcome.message}"
        else -> "silenzio"
      }
    }

    override fun remove(id: String) {
      calls += "tolta"
    }

    override val outside: StateFlow<Boolean> = MutableStateFlow(false)
  }

  private var overview by mutableStateOf(FluidTransferOverview())
  private val activities = FluidActivityHostState()

  private fun host() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          FluidActivityHost(activities) {
            FluidTransferActivity(activities, overview, Controls)
            Box(Modifier.fillMaxSize()) {
              FluidScreen(title = "Archivio", onBack = {}, toolbar = { title(FluidToolbarTitleMode.Inline) }) {}
              FluidGlassModalHost(modals, backdrop = null)
            }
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

  /** Lo stato che TalkBack dice dei nodi che si chiamano [name] (la pillola e, a card aperta, la riga del titolo). */
  private fun spoken(name: String): List<String> = compose.onAllNodesWithContentDescription(name).fetchSemanticsNodes()
    .mapNotNull { it.config.getOrNull(SemanticsProperties.StateDescription) }

  private fun shown(text: String): Int = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

  private fun restore(state: FluidTransferState) = FluidTransferItem("ripristino", "Contratti", FluidTransferDirection.Restore,
    state, 0L, 9_000_000L, filesDone = 0, filesTotal = 9,
    failure = if (state == FluidTransferState.Conflict) FluidTransferFailure.conflict("C'è già un elemento con lo stesso nome") else null)

  /** Con la pillola in vista, la apre e la lascia aperta. */
  private fun openCard(name: String) {
    nodesNamed(name).onFirst().performSemanticsAction(SemanticsActions.OnClick)
    advance(700)
    assertTrue("la card è aperta", activities.expanded)
  }

  private fun nodesNamed(name: String) = compose.onAllNodesWithContentDescription(name)

  // ---------------------------------------------------------------------------------------------------------------
  // E-81
  // ---------------------------------------------------------------------------------------------------------------

  @Test fun `E81 un conflitto non ha il segno della pausa ne' la pausa nella notifica`() {
    overview = FluidTransferOverview(listOf(restore(FluidTransferState.Conflict)))
    host()
    val activity = activities.current!!
    assertEquals("Serve una scelta", activity.detail)
    assertFalse("il segno della pausa e l'anello attenuato vengono da paused", activity.paused)
    assertFalse("la notifica viva non dice «In pausa»", activity.toLiveUpdate().paused)
  }

  @Test fun `E81 TalkBack dice che un conflitto aspetta una scelta, nella pillola e nella card`() {
    overview = FluidTransferOverview(listOf(restore(FluidTransferState.Conflict)))
    host()
    val pill = spoken("Contratti")
    assertTrue("TalkBack sulla pillola: $pill", pill.isNotEmpty() && pill.none { "In pausa" in it })
    assertTrue("TalkBack dice cosa aspetta: $pill", pill.all { it.startsWith("Serve una scelta") })
    openCard("Contratti")
    val card = spoken("Contratti")
    assertTrue("TalkBack nella card: $card", card.isNotEmpty() && card.none { "In pausa" in it })
    assertTrue("TalkBack nella card dice cosa aspetta: $card", card.all { it.startsWith("Serve una scelta") })
  }

  @Test fun `E81 la card di un conflitto dice serve una scelta e non in pausa`() {
    overview = FluidTransferOverview(listOf(restore(FluidTransferState.Conflict)))
    host()
    openCard("Contratti")
    assertTrue("la card dice cosa aspetta", shown("Serve una scelta") >= 1)
    assertEquals("la card non dice «In pausa»", 0, shown("In pausa"))
    assertEquals("niente «Riprendi» su un conflitto", 0, compose.onAllNodesWithText("Riprendi").fetchSemanticsNodes().size)
  }

  @Test fun `E81 un esito da controllare dice da controllare`() {
    overview = FluidTransferOverview(listOf(restore(FluidTransferState.Review)))
    host()
    assertFalse(activities.current!!.paused)
    val pill = spoken("Contratti")
    assertTrue("TalkBack: $pill", pill.isNotEmpty() && pill.all { it.startsWith("Da controllare") })
    openCard("Contratti")
    assertEquals(0, shown("In pausa"))
  }

  @Test fun `E81 un lavoro in pausa dice ancora in pausa`() {
    overview = FluidTransferOverview(listOf(restore(FluidTransferState.Paused)))
    host()
    assertTrue(activities.current!!.paused)
    val pill = spoken("Contratti")
    assertTrue("TalkBack: $pill", pill.isNotEmpty() && pill.all { it.startsWith("In pausa") })
    openCard("Contratti")
    assertTrue(shown("In pausa") >= 1)
    assertTrue(compose.onAllNodesWithText("Riprendi").fetchSemanticsNodes().isNotEmpty())
  }

  // ---------------------------------------------------------------------------------------------------------------
  // E-82
  // ---------------------------------------------------------------------------------------------------------------

  private fun copy(id: String, state: FluidTransferState, finishedAt: Long? = null) =
    FluidTransferItem(id, "Copia $id", FluidTransferDirection.Copy, state, 1_000_000L, 4_000_000L, finishedAtMillis = finishedAt)

  /** La pillola con [first], poi la lista [then]: cosa riceve lo specchio. */
  private fun closing(first: List<FluidTransferItem>, then: List<FluidTransferItem>): List<String> {
    val outside = Outside()
    val scope = MainScope()
    try {
      activities.mirrorOutside(outside, scope)
      overview = FluidTransferOverview(first)
      host()
      assertEquals("la pillola si vede", listOf("publish"), outside.calls)
      overview = FluidTransferOverview(then)
      advance(300)
      return outside.calls.drop(1)
    } finally {
      scope.cancel()
    }
  }

  @Test fun `E82 un trasferimento che sparisce senza esito non mette la spunta`() {
    // Un'app che toglie le operazioni brevi appena finite.
    assertEquals(listOf("tolta"), closing(listOf(copy("a", FluidTransferState.Running)), emptyList()))
  }

  @Test fun `E82 l'esito di un altro trasferimento non conta`() {
    // Il mostrato sparisce; nella lista resta un altro lavoro finito bene prima.
    val older = copy("vecchio", FluidTransferState.Completed, finishedAt = 5L)
    assertEquals(listOf("tolta"), closing(listOf(copy("a", FluidTransferState.Running), older), listOf(older)))
  }

  @Test fun `E82 un da controllare chiuso con va bene non mette la spunta`() {
    val review = copy("c", FluidTransferState.Review, finishedAt = 7L)
    assertEquals(listOf("tolta"), closing(listOf(review), emptyList()))
  }

  @Test fun `E82 la spunta c'e' col completed del trasferimento mostrato, e l'errore col suo motivo`() {
    assertEquals(listOf("spunta"),
      closing(listOf(copy("a", FluidTransferState.Running)), listOf(copy("a", FluidTransferState.Completed, finishedAt = 9L))))
  }

  @Test fun `E82 un non riuscito chiude col motivo, un annullato senza esito`() {
    val failed = copy("a", FluidTransferState.Failed, finishedAt = 9L).copy(failure = FluidTransferFailure.damaged())
    val calls = closing(listOf(copy("a", FluidTransferState.Running)), listOf(failed))
    assertEquals(1, calls.size)
    assertTrue("$calls", calls.single().startsWith("errore: "))
  }

  @Test fun `E82 un annullato chiude senza esito`() {
    assertEquals(listOf("tolta"),
      closing(listOf(copy("a", FluidTransferState.Running)), listOf(copy("a", FluidTransferState.Cancelled, finishedAt = 9L))))
  }
}
