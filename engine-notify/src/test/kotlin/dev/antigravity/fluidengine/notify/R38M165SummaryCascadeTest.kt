package dev.antigravity.fluidengine.notify

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.os.Looper
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R38 · M-165 (Pampa Mail F6.6 C2 · CRITICO): in `refreshSummary(group, alert)` il passaggio `2 -> 1` chiamava
 * `poster.cancel(tag, SummaryNotificationId)`, causando su Android il cascade-delete del figlio superstite.
 * Ora il riassunto si cancella **solo** quando `children.isEmpty()`; con `1` figlio e riassunto già attivo (`2 -> 1`)
 * il riassunto viene aggiornato in silenzio (`alert = false`, `onlyAlertOnce = true`) senza mai chiamare `cancel`,
 * mentre con `1` figlio senza riassunto attivo non viene pubblicato alcun riassunto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it")
class R38M165SummaryCascadeTest {
  private lateinit var app: Application
  private lateinit var notify: FluidNotify
  private lateinit var spy: RecordingCascadePoster

  private val posta = FluidNotifyChannel(
    "posta", "Posta", "Nuovi messaggi",
    importance = FluidNotifyImportance.Urgent,
    summary = { n -> if (n == 1) "1 nuovo messaggio" else "$n nuovi messaggi" },
  )

  private class RecordingCascadePoster(private val real: FluidNotifyPoster) : FluidNotifyPoster {
    data class Call(val tag: String?, val id: Int, val notification: Notification? = null)

    val notifications = ArrayList<Call>()
    val cancellations = ArrayList<Call>()

    override fun notify(tag: String?, id: Int, notification: Notification) {
      notifications += Call(tag, id, notification)
      real.notify(tag, id, notification)
    }

    override fun cancel(tag: String?, id: Int) {
      cancellations += Call(tag, id)
      // Simula il comportamento reale di Android (NotificationManagerService): cancellare il riassunto di un gruppo
      // attivo rimuove in cascata i figli rimasti in quel gruppo!
      val groupToCascade = if (id == FluidNotify.SummaryNotificationId && tag?.startsWith(FluidNotify.SummaryTagPrefix) == true) {
        tag.removePrefix(FluidNotify.SummaryTagPrefix)
      } else {
        null
      }
      val toCascade = if (groupToCascade != null) {
        real.active().filter {
          it.notification.group == groupToCascade && (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
        }
      } else {
        emptyList()
      }
      real.cancel(tag, id)
      toCascade.forEach { real.cancel(it.tag, it.id) }
    }

    override fun active(): List<StatusBarNotification> = real.active()
  }

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
    notify = FluidNotify.install(app, FluidNotifyConfig(channels = listOf(posta)))
    spy = RecordingCascadePoster(notify.poster)
    notify.poster = spy
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun shadowNm() = shadowOf(app.getSystemService(NotificationManager::class.java))
  private fun idle(ms: Long = 2_000) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
  private fun message(id: String): Notification? =
    shadowNm().getNotification(FluidNotify.MessageTagPrefix + id, FluidNotify.MessageNotificationId)
  private fun summary(thread: String): Notification? =
    shadowNm().getNotification(summaryTag(thread), FluidNotify.SummaryNotificationId)
  private fun summaryTag(thread: String) = FluidNotify.SummaryTagPrefix + FluidNotify.ThreadGroupPrefix + thread

  @Test
  fun passaggioUnoDueUnoZero_nessunCancelDelRiassuntoSuDueAUno_figlioSuperstiteIntatto() {
    val thread = "inbox"
    val sumTag = summaryTag(thread)

    // 1 notifica: nessun riassunto pubblicato e nessuna cancellazione del riassunto.
    notify.post(FluidNotifyMessage("m1", "posta", "Oggetto 1", "Testo 1", thread = thread, timeMillis = 1_000))
    idle()
    assertNotNull("la prima notifica è a schermo", message("m1"))
    assertNull("con 1 sola notifica non nasce alcun riassunto", summary(thread))
    assertTrue(
      "con 1 sola notifica non deve chiamare poster.cancel sul riassunto: ${spy.cancellations}",
      spy.cancellations.none { it.tag == sumTag && it.id == FluidNotify.SummaryNotificationId },
    )

    // 2 notifiche: il riassunto viene pubblicato.
    notify.post(FluidNotifyMessage("m2", "posta", "Oggetto 2", "Testo 2", thread = thread, timeMillis = 2_000))
    idle()
    assertNotNull(message("m1"))
    assertNotNull(message("m2"))
    val sum2 = summary(thread)
    assertNotNull("con 2 notifiche il riassunto è pubblicato", sum2)
    assertEquals("2 nuovi messaggi", sum2!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())

    // Cancella 1 (2 -> 1): ZERO poster.cancel(tag, SummaryNotificationId), riassunto aggiornato in silenzio, m1 intatta!
    spy.cancellations.clear()
    spy.notifications.clear()
    notify.cancel("m2")
    idle()

    assertNull("m2 è stata cancellata", message("m2"))
    assertTrue(
      "M-165: sul passaggio 2 -> 1 NON deve mai chiamare poster.cancel($sumTag, SummaryNotificationId), cancellazioni=${spy.cancellations}",
      spy.cancellations.none { it.tag == sumTag && it.id == FluidNotify.SummaryNotificationId },
    )
    assertNotNull("M-165: la notifica superstite m1 deve restare intatta", message("m1"))
    val sum1 = summary(thread)
    assertNotNull("M-165: sul passaggio 2 -> 1 il riassunto resta attivo e aggiornato", sum1)
    assertEquals("1 nuovo messaggio", sum1!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    assertEquals("il riassunto aggiornato non suona", NotificationCompat.GROUP_ALERT_CHILDREN, sum1.groupAlertBehavior)
    assertTrue(
      "il riassunto aggiornato ha FLAG_ONLY_ALERT_ONCE",
      (sum1.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0,
    )
    assertEquals(1, sum1.number)

    // Cancella la 2ª (1 -> 0): ora children.isEmpty() -> il riassunto viene cancellato!
    spy.cancellations.clear()
    notify.cancel("m1")
    idle()

    assertNull("m1 è stata cancellata", message("m1"))
    assertNull("con 0 figli il riassunto viene cancellato", summary(thread))
    assertEquals(
      "su 1 -> 0 deve chiamare poster.cancel sul riassunto esattamente una volta",
      1,
      spy.cancellations.count { it.tag == sumTag && it.id == FluidNotify.SummaryNotificationId },
    )
  }

  @Test
  fun passaggioTreDueUnoZero_aggiornaRiassuntoFinoAZero() {
    val thread = "mail"
    val sumTag = summaryTag(thread)
    notify.post(FluidNotifyMessage("a", "posta", "Prima", thread = thread, timeMillis = 1_000))
    notify.post(FluidNotifyMessage("b", "posta", "Seconda", thread = thread, timeMillis = 2_000))
    notify.post(FluidNotifyMessage("c", "posta", "Terza", thread = thread, timeMillis = 3_000))
    idle(3_000)
    assertEquals("3 nuovi messaggi", summary(thread)!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())

    spy.cancellations.clear()
    notify.cancel("c")
    idle()
    assertEquals("2 nuovi messaggi", summary(thread)!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    assertTrue(spy.cancellations.none { it.tag == sumTag && it.id == FluidNotify.SummaryNotificationId })

    notify.cancel("b")
    idle()
    assertNotNull("il figlio superstite a resta intatto", message("a"))
    assertEquals("1 nuovo messaggio", summary(thread)!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    assertTrue(spy.cancellations.none { it.tag == sumTag && it.id == FluidNotify.SummaryNotificationId })

    notify.cancel("a")
    idle()
    assertNull(message("a"))
    assertNull(summary(thread))
    assertEquals(1, spy.cancellations.count { it.tag == sumTag && it.id == FluidNotify.SummaryNotificationId })
  }
}
