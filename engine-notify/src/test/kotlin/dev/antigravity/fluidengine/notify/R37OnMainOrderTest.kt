package dev.antigravity.fluidengine.notify

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.live.FluidLiveKind
import dev.antigravity.fluidengine.foundation.live.FluidLiveOutcome
import dev.antigravity.fluidengine.foundation.live.FluidLiveUpdate
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R37 · FW-14 (FluidWeather). `FluidNotify.onMain` mantiene l'ordine di arrivo: una `publish` di un Live Update fatta da un
 * filo di sottofondo (in coda sul principale) non viene più scavalcata da una `remove` o `finish` fatta subito dopo dal
 * principale, e così per `post` e `cancel`. Dal principale, senza niente in coda, si esegue subito come prima, e una
 * chiamata dentro un blocco resta subito.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it")
class R37OnMainOrderTest {
  private lateinit var app: Application
  private lateinit var notify: FluidNotify

  private val voti = FluidNotifyChannel(
    "voti", "Voti nuovi", "Quando arriva un voto",
    importance = FluidNotifyImportance.Urgent, summary = { n -> "$n nuovi voti" },
  )
  private val transfer = FluidLiveUpdate("video", FluidLiveKind.Transfer, "Converto il video", text = "3 di 10 file", progress = 0.4f)

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
    notify = FluidNotify.install(app, FluidNotifyConfig(channels = listOf(voti)))
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun idle(ms: Long = 2_000) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

  /** Esegue [block] su un filo di sottofondo e aspetta che torni: dopo, la sua chiamata è «arrivata». */
  private fun fromBackground(block: () -> Unit) {
    var failure: Throwable? = null
    val worker = Thread { try { block() } catch (e: Throwable) { failure = e } }
    worker.start()
    worker.join()
    failure?.let { throw it }
  }

  /** I tag delle attività vive a schermo adesso. */
  private fun liveOnScreen(): List<String> =
    notify.active().mapNotNull { it.tag }.filter { it.startsWith(FluidLiveUpdates.LiveTagPrefix) }

  @Test
  fun fw14_aPublishFromBackgroundThenARemoveFromMainLeavesNoNotification() {
    fromBackground { notify.liveUpdates.publish(transfer) }
    notify.liveUpdates.remove("video")
    idle()
    assertEquals("FW-14: la remove viene dopo la publish, non prima: niente resta a schermo", emptyList<String>(), liveOnScreen())
  }

  @Test
  fun fw14_aPublishFromBackgroundThenASilentFinishFromMainLeavesNoNotification() {
    fromBackground { notify.liveUpdates.publish(transfer) }
    notify.liveUpdates.finish("video", FluidLiveOutcome.Silent)
    idle()
    assertEquals("FW-14: la finish senza esito viene dopo la publish", emptyList<String>(), liveOnScreen())
  }

  @Test
  fun fw14_aPostFromBackgroundThenACancelFromMainLeavesNoMessage() {
    fromBackground { notify.post(FluidNotifyMessage("m1", "voti", "Nuovo voto")) }
    notify.cancel("m1")
    idle()
    assertFalse("FW-14: la cancel viene dopo la post: il messaggio non resta a schermo", notify.isShowing("m1"))
  }

  @Test
  fun fw14_twoCallsFromMainWithNothingQueuedRunImmediately() {
    val order = mutableListOf<Int>()
    notify.onMain { order += 1 }
    notify.onMain { order += 2 }
    assertEquals("FW-14: dal principale, senza niente in coda, subito e senza aspettare il ciclo", listOf(1, 2), order)
  }

  @Test
  fun fw14_aCallFromMainWaitsBehindWhatIsQueuedAndThenGoesImmediateAgain() {
    val order = mutableListOf<Int>()
    fromBackground { notify.onMain { order += 1 } }
    notify.onMain { order += 2 }
    assertEquals("FW-14: il 2 aspetta l'1, che è arrivato prima", emptyList<Int>(), order)
    idle()
    assertEquals(listOf(1, 2), order)
    notify.onMain { order += 3 }
    assertEquals("FW-14: la coda è vuota: di nuovo subito", listOf(1, 2, 3), order)
  }

  @Test
  fun fw14_aCallInsideABlockStaysImmediateEvenWithOtherWorkQueued() {
    val order = mutableListOf<String>()
    fromBackground { notify.onMain { order += "a"; notify.onMain { order += "b" }; order += "c" } }
    fromBackground { notify.onMain { order += "z" } }
    idle()
    assertEquals("FW-14: dentro un blocco una chiamata resta subito, come oggi", listOf("a", "b", "c", "z"), order)
  }

  @Test
  fun fw14_aBlockThatThrowsDoesNotJamTheOrder() {
    val order = mutableListOf<Int>()
    runCatching { notify.onMain { error("scoppia") } }
    fromBackground { notify.onMain { order += 1 } }
    notify.onMain { order += 2 }
    idle()
    assertEquals("FW-14: dopo un blocco che lancia l'ordine regge ancora", listOf(1, 2), order)

    fromBackground { notify.onMain { error("scoppia in coda") } }
    runCatching { idle() }
    notify.onMain { order += 3 }
    assertTrue("FW-14: un blocco in coda che lancia non lascia la coda «piena»: il 3 va subito", order == listOf(1, 2, 3))
  }
}
