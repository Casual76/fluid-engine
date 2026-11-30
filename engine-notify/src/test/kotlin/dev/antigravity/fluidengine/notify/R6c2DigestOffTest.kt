package dev.antigravity.fluidengine.notify

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R6 · C2 (review R6, W2 Sol 4) · Spegnere il riepilogo consegna ciò che aspettava **in silenzio e senza riassunto**, col
 * canale Android «Riepilogo» acceso come spento. Prima, col canale acceso, arrivava anche un «Riepilogo · 1 notifica» che
 * poteva suonare: il ramo del riassunto guardava solo il canale. Lo stato del riepilogo si legge al momento della
 * pubblicazione, non quando la consegna parte.
 */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(sdk = [34])
class R6c2DigestOffTest {
  private lateinit var app: Application
  private lateinit var notify: FluidNotify
  private val config = FluidNotifyConfig(
    channels = listOf(FluidNotifyChannel("chat", "Chat", "Messaggi"), FluidNotifyChannel("news", "Notizie", "Aggiornamenti")),
    launchActivity = Activity::class.java,
  )

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
    notify = FluidNotify.install(app, config)
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun manager() = app.getSystemService(NotificationManager::class.java)

  private fun message(id: String): Notification? =
    shadowOf(manager()).getNotification(FluidNotify.MessageTagPrefix + id, FluidNotify.MessageNotificationId)

  private fun digestSummary(): Notification? =
    shadowOf(manager()).getNotification(FluidNotify.DigestTag, FluidNotify.SummaryNotificationId)

  private fun advance(ms: Long = 1_100) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

  private fun digestOn(vararg channels: String) {
    notify.center.setDigest(true, listOf(8 * 60))
    channels.forEach { notify.center.setChannelInDigest(it, true) }
  }

  private fun turnOff(channel: String) {
    manager().deleteNotificationChannel(channel)
    manager().createNotificationChannel(NotificationChannel(channel, channel, NotificationManager.IMPORTANCE_NONE))
  }

  /** In silenzio: un figlio di un gruppo che lascia suonare solo il riassunto (e un riassunto, qui, non c'e'). */
  private fun silent(n: Notification): Boolean = n.group != null && n.groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY

  /** Nessuna notifica del gruppo del riepilogo, ne' il suo riassunto. */
  private fun noDigest() {
    assertNull("nessun «Riepilogo · N notifiche»", digestSummary())
    val digest = shadowOf(manager()).allNotifications.filter { it.group == FluidNotify.DigestGroup }
    assertTrue("niente nel gruppo del riepilogo: ${digest.map { it.extras.getCharSequence(Notification.EXTRA_TITLE) }}", digest.isEmpty())
  }

  @Test
  fun r6c2_spegnereIlRiepilogo_colSuoCanaleAcceso_consegnaInSilenzioSenzaRiassunto() {
    digestOn("news")
    assertEquals(FluidNotifyResult.InDigest, notify.post(FluidNotifyMessage("waiting", "news", "In attesa")))
    assertEquals(FluidNotifyResult.InDigest, notify.post(FluidNotifyMessage("thread-1", "news", "Del filo", thread = "voti")))
    // Il canale Android «Riepilogo» resta acceso (di serie).
    notify.center.setDigest(false, listOf(8 * 60))
    advance(5_000)
    val waiting = message("waiting")
    val inThread = message("thread-1")
    assertNotNull("arriva", waiting)
    assertNotNull("arriva", inThread)
    assertEquals("news", waiting!!.channelId)
    noDigest()
    assertTrue("in silenzio", silent(waiting))
    assertTrue("in silenzio", silent(inThread!!))
    assertTrue("niente resta in coda", notify.store.read().digestQueue.isEmpty())
  }

  @Test
  fun r6c2_spegnereIlRiepilogo_colSuoCanaleSpento_consegnaInSilenzioSenzaRiassunto() {
    digestOn("news")
    notify.post(FluidNotifyMessage("waiting", "news", "In attesa"))
    turnOff(FluidNotifyChannel.DigestId)
    notify.center.setDigest(false, listOf(8 * 60))
    advance(5_000)
    val waiting = message("waiting")
    assertNotNull(waiting)
    noDigest()
    assertTrue("in silenzio", silent(waiting!!))
  }

  @Test
  fun r6c2_ilRiepilogoSpentoMentreLaConsegnaAspetta_nonPubblicaIlRiassunto() {
    // Il giro del riepilogo parte acceso. La porta del ritmo pubblica al piu' 4 notifiche al secondo: con cinque in attesa
    // le prime quattro escono subito (col riepilogo acceso), la quinta e il riassunto aspettano il secondo dopo. Prima che
    // tocchi al riassunto la persona spegne il riepilogo.
    digestOn("news")
    val ids = listOf("a", "b", "c", "d", "e")
    ids.forEach { notify.post(FluidNotifyMessage(it, "news", "Notizia $it")) }
    notify.deliverDigest()
    assertNull("il riassunto aspetta il suo turno", digestSummary())
    notify.center.setDigest(false, listOf(8 * 60))
    advance(5_000)
    ids.forEach { assertNotNull("$it consegnata", message(it)) }
    assertNull("lo stato si guarda quando si pubblica: niente riassunto", digestSummary())
    assertTrue("l'ultima esce in silenzio", silent(message("e")!!))
  }

  @Test
  fun r6c2_colRiepilogoAcceso_ilRiassuntoArrivaComePrima() {
    digestOn("news")
    notify.post(FluidNotifyMessage("a", "news", "Prima"))
    notify.deliverDigest()
    advance(3_000)
    assertNotNull(message("a"))
    assertNotNull("il riassunto del riepilogo c'e'", digestSummary())
    assertNotEquals(null, message("a")!!.group)
  }
}
