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
 * R5 · C5 · Il riepilogo dopo la consegna (review R5, W4 Sol 1 e 2): una conversazione letta esce anche dalla tendina
 * del riepilogo già consegnato, e spegnere il riepilogo col suo canale Android spento consegna ciò che aspettava.
 */
@RunWith(RobolectricTestRunner::class)
// F8.53 · Le parole di serie seguono la lingua del telefono: le prove controllano quelle italiane.
@Config(sdk = [34], qualifiers = "it")
class FluidNotifyR5C5Test {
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

  private fun summary(): Notification? =
    shadowOf(manager()).getNotification(FluidNotify.DigestTag, FluidNotify.SummaryNotificationId)

  /** Il riassunto «di filo» col gruppo del riepilogo: non deve esistere (un secondo riassunto nello stesso gruppo). */
  private fun strayDigestThreadSummary(): Notification? =
    shadowOf(manager()).getNotification(FluidNotify.SummaryTagPrefix + FluidNotify.DigestGroup, FluidNotify.SummaryNotificationId)

  private fun lines(notification: Notification?): List<String>? =
    notification?.extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }

  private fun title(notification: Notification?): String? =
    notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()

  private fun advance(ms: Long = 1_100) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

  private fun digestOn(vararg channels: String) {
    notify.center.setDigest(true, listOf(8 * 60))
    channels.forEach { notify.center.setChannelInDigest(it, true) }
  }

  private fun turnOff(channel: String) {
    manager().deleteNotificationChannel(channel)
    manager().createNotificationChannel(NotificationChannel(channel, channel, NotificationManager.IMPORTANCE_NONE))
  }

  /** Il riepilogo consegnato: le notifiche a schermo, la coda vuota. */
  private fun deliver(vararg messages: FluidNotifyMessage) {
    messages.forEach { assertEquals(FluidNotifyResult.InDigest, notify.post(it)) }
    notify.deliverDigest()
    advance(3_000)
    messages.forEach { assertNotNull("${it.id} consegnato", message(it.id)) }
    assertTrue(notify.store.read().digestQueue.isEmpty())
  }

  // --- W4 Sol 1 · la conversazione letta dopo la consegna ------------------------------------------------------------

  @Test
  fun r5c5_unaChatLettaDopoIlRiepilogo_esceDallaTendinaEDalRiassunto() {
    digestOn("news")
    deliver(
      FluidNotifyMessage("read-1", "news", "Già letto", thread = "read", timeMillis = 1_000),
      FluidNotifyMessage("other", "news", "Da leggere", thread = "unread", timeMillis = 2_000),
    )
    assertEquals(listOf("Da leggere", "Già letto"), lines(summary()))

    notify.cancelThread("read")
    advance()
    assertNull("la chat letta non resta nella tendina", message("read-1"))
    assertNotNull("l'altra chat resta", message("other"))
    assertEquals("il riassunto dice solo ciò che resta", listOf("Da leggere"), lines(summary()))
    assertEquals("Riepilogo · 1 notifica", title(summary()))

    notify.cancelThread("unread")
    advance()
    assertNull(message("other"))
    assertNull("senza più notifiche il riassunto del riepilogo se ne va", summary())
  }

  @Test
  fun r5c5_unaChatLettaDopoIlRiepilogo_ancheInUnProcessoNuovo() {
    digestOn("news")
    deliver(
      FluidNotifyMessage("read-1", "news", "Già letto", thread = "read", timeMillis = 1_000),
      FluidNotifyMessage("other", "news", "Da leggere", thread = "unread", timeMillis = 2_000),
    )
    // Il filo sta nella notifica, non nella memoria del processo: un processo nuovo lo ritrova.
    FluidNotifyTesting.reset()
    notify = FluidNotify.install(app, config)
    notify.cancelThread("read")
    advance()
    assertNull(message("read-1"))
    assertNotNull(message("other"))
    assertEquals(listOf("Da leggere"), lines(summary()))
  }

  @Test
  fun r5c5_unaNotificaTolta_dalRiepilogoConsegnato_rifàIlSuoRiassuntoSenzaUnSecondo() {
    digestOn("news")
    deliver(
      FluidNotifyMessage("a", "news", "Prima", timeMillis = 1_000),
      FluidNotifyMessage("b", "news", "Seconda", timeMillis = 2_000),
      FluidNotifyMessage("c", "news", "Terza", timeMillis = 3_000),
    )
    // Il tasto di una notifica, una risposta o `cancel` dell'app: la notifica se ne va.
    notify.cancel("a")
    advance()
    assertNull(message("a"))
    assertNull("un solo riassunto nel gruppo del riepilogo", strayDigestThreadSummary())
    assertEquals(listOf("Terza", "Seconda"), lines(summary()))
    assertEquals("Riepilogo · 2 notifiche", title(summary()))
  }

  // --- W4 Sol 2 · spegnere il riepilogo col suo canale spento --------------------------------------------------------

  @Test
  fun r5c5_spegnereIlRiepilogo_colSuoCanaleSpento_consegnaCiòCheAspettava() {
    digestOn("news")
    assertEquals(FluidNotifyResult.InDigest, notify.post(FluidNotifyMessage("waiting", "news", "In attesa")))
    turnOff(FluidNotifyChannel.DigestId)
    notify.center.setDigest(false, listOf(8 * 60))
    notify.center.refresh()
    advance(5_000)
    assertNotNull("arriva sul suo canale, acceso", message("waiting"))
    assertEquals("news", message("waiting")!!.channelId)
    assertTrue("niente resta in coda", notify.store.read().digestQueue.isEmpty())
    assertEquals(0, notify.center.settings.value.digest.waiting)
  }

  @Test
  fun r5c5_spegnereIlRiepilogo_restaInAttesaSoloCiòCheIlSuoCanaleFerma() {
    digestOn("news", "chat")
    notify.post(FluidNotifyMessage("chat-1", "chat", "Chat"))
    notify.post(FluidNotifyMessage("news-1", "news", "Notizia"))
    turnOff(FluidNotifyChannel.DigestId)
    turnOff("news")
    notify.center.setDigest(false, listOf(8 * 60))
    advance(5_000)
    assertNotNull(message("chat-1"))
    assertNull(message("news-1"))
    assertEquals("aspetta solo quella col canale spento", listOf("news-1"), notify.store.read().digestQueue.map { it.id })
  }

  @Test
  fun r5c5_colRiepilogoAcceso_ilSuoCanaleSpento_tieneAncoraLeAttese() {
    // La scelta di Muse A resta: col riepilogo acceso, il canale «Riepilogo» spento fa aspettare il giro dopo.
    digestOn("news")
    notify.post(FluidNotifyMessage("item", "news", "Notizia"))
    turnOff(FluidNotifyChannel.DigestId)
    notify.deliverDigest()
    advance(3_000)
    assertNull(message("item"))
    assertEquals(listOf("item"), notify.store.read().digestQueue.map { it.id })
  }
}
