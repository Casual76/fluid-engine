package dev.antigravity.fluidengine.playback

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaSessionService
import java.io.File
import java.io.RandomAccessFile
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/** Un servizio di un'app che estende quello dell'engine: l'intento di Media3 porta il nome della sua classe. */
class R39E159AppPlaybackService : FluidPlaybackService()

/**
 * R39 · E-159 (Pampa Archive, confermata sul Tab S9): un avvio tardivo di Media3 non lascia il servizio avviato dopo Stop.
 *
 * Media3 1.11.1 richiama `startForegroundService` con il proprio intento (senza azione, con l'uid dell'istanza) anche dopo
 * che `followClosed()` ha chiamato `stopSelf()`. Il servizio resta avviato, fuori dal primo piano e senza clienti, e deve
 * entrare in primo piano entro pochi secondi o Android 12+ lo chiude con `ForegroundServiceDidNotStartInTimeException`.
 *
 * Le prove usano il servizio vero con l'ExoPlayer vero (la 1.11.1 dei test) e l'intento **vero** del gestore delle
 * notifiche di Media3, letto dal gestore stesso: quello che Media3 manda a sé quando entra in primo piano.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R39E159LateStartStopTest {

  private val controllers = ArrayList<ServiceController<out FluidPlaybackService>>()
  private val files = ArrayList<File>()

  @After
  fun tearDown() {
    controllers.forEach { runCatching { it.destroy() } }
    files.forEach { it.delete() }
    FluidPlayback.configure(FluidPlaybackConfig())
    FluidPlaybackStore(RuntimeEnvironment.getApplication()).clear()
  }

  private val context: Context get() = RuntimeEnvironment.getApplication()

  private fun <T : FluidPlaybackService> build(type: Class<T>): ServiceController<T> =
    Robolectric.buildService(type).also { controllers += it }.create()

  /** Un WAV vero, PCM a 16 bit, mono, 8 kHz, di [millis] millisecondi di silenzio. */
  private fun wav(millis: Int): Uri {
    val samples = 8 * millis
    val file = File.createTempFile("r39e159", ".wav").also { files += it }
    RandomAccessFile(file, "rw").use { out ->
      fun int(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
      fun short(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
      out.writeBytes("RIFF"); int(36 + samples * 2); out.writeBytes("WAVE")
      out.writeBytes("fmt "); int(16); short(1); short(1); int(8_000); int(16_000); short(2); short(16)
      out.writeBytes("data"); int(samples * 2); out.write(ByteArray(samples * 2))
    }
    return Uri.fromFile(file)
  }

  /** Fa girare il filo principale e il lettore (che ha il suo) finché [done], al più [limitMillis] di orologio finto. */
  private fun waitFor(limitMillis: Long = 5_000L, done: () -> Boolean): Boolean {
    var left = limitMillis
    while (left > 0) {
      if (done()) return true
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
      Thread.sleep(1)
      left -= 10
    }
    return done()
  }

  private fun notifications(): NotificationManager =
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  /** Il servizio con la sua sessione aggiunta (come quando il controllo dell'app si collega) e un brano che suona. */
  private fun <T : FluidPlaybackService> playing(type: Class<T>): ServiceController<T> {
    val controller = build(type)
    val service = controller.get()
    service.addSession(service.session!!)
    val player = service.player!!
    player.setMediaItem(MediaItem.Builder().setMediaId("tono").setUri(wav(60_000)).build())
    player.prepare()
    player.play()
    assertTrue("il servizio non è andato in primo piano mentre suona",
      waitFor { shadowOf(service).lastForegroundNotification != null && !shadowOf(service).isForegroundStopped })
    return controller
  }

  /** Stop: il servizio esce dal primo piano, toglie la notifica e si ferma (E-41), come prima della richiesta. */
  private fun <T : FluidPlaybackService> afterStop(type: Class<T>): ServiceController<T> {
    val controller = playing(type)
    val service = controller.get()
    service.player!!.stop()
    assertTrue("dopo Stop il servizio non esce dal primo piano", waitFor(2_000L) { shadowOf(service).isForegroundStopped })
    assertTrue("dopo Stop il servizio non si ferma", shadowOf(service).isStoppedBySelf)
    assertEquals("il numero dell'ultima notifica in primo piano è quello di Media3", MediaNotificationId,
      shadowOf(service).lastForegroundNotificationId)
    return controller
  }

  /** L'intento che il gestore delle notifiche di Media3 manda al servizio per entrare in primo piano (`startSelfIntent`). */
  private fun media3SelfIntent(service: MediaSessionService): Intent {
    val manager = MediaSessionService::class.java.getDeclaredMethod("getMediaNotificationManager")
      .apply { isAccessible = true }.invoke(service)!!
    val field = manager.javaClass.getDeclaredField("startSelfIntent").apply { isAccessible = true }
    return Intent(field.get(manager) as Intent)
  }

  private fun assertShutdownSequence(service: FluidPlaybackService, startId: Int, what: String) {
    val shadow = shadowOf(service)
    assertEquals("$what: il servizio non è entrato in primo piano con la notifica di chiusura (Android 12+ lo chiuderebbe)",
      ShutdownNotificationId, shadow.lastForegroundNotificationId)
    assertEquals("$what: il tipo del primo piano non è mediaPlayback",
      ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK, service.foregroundServiceType)
    assertTrue("$what: il servizio non è uscito dal primo piano", shadow.isForegroundStopped)
    assertTrue("$what: la notifica di chiusura non si toglie", shadow.notificationShouldRemoved)
    assertNull("$what: la notifica di chiusura è ancora lì", shadowOf(notifications()).getNotification(ShutdownNotificationId))
    assertEquals("$what: il servizio non si ferma con stopSelf(startId)", startId, shadow.stopSelfId)
    assertTrue(shadow.isStoppedBySelf)
  }

  @Test
  fun `l'avvio tardivo di Media3 dopo Stop ferma il servizio in modo sicuro`() {
    val controller = afterStop(FluidPlaybackService::class.java)
    val service = controller.get()
    assertEquals("prima dell'avvio tardivo nessuno ha chiamato stopSelf(startId)", 0, shadowOf(service).stopSelfId)

    // Il gestore di Media3 richiama startForegroundService con il suo intento, a servizio già fermato da followClosed().
    controller.withIntent(media3SelfIntent(service)).startCommand(0, 7)

    assertShutdownSequence(service, startId = 7, what = "avvio tardivo dopo Stop")
    // La coda e il punto restano ricordati: Play riparte da lì.
    assertEquals(1, service.player!!.mediaItemCount)
  }

  @Test
  fun `l'avvio tardivo vale anche per il servizio di un'app che estende quello dell'engine`() {
    val controller = afterStop(R39E159AppPlaybackService::class.java)
    val service = controller.get()
    val intent = media3SelfIntent(service)
    assertEquals(R39E159AppPlaybackService::class.java.name, intent.component?.className)

    controller.withIntent(intent).startCommand(0, 3)

    assertShutdownSequence(service, startId = 3, what = "servizio dell'app")
  }

  @Test
  fun `l'avvio tardivo a coda finita ferma il servizio allo stesso modo`() {
    val controller = playing(FluidPlaybackService::class.java)
    val service = controller.get()
    // Si sposta in fondo al brano da 60 secondi: finisce subito, la coda è arrivata in fondo (STATE_ENDED).
    service.player!!.seekTo(59_990L)
    assertTrue("il brano non arriva in fondo", waitFor(10_000L) { service.player!!.playbackState == androidx.media3.common.Player.STATE_ENDED })
    assertTrue(waitFor(2_000L) { shadowOf(service).isForegroundStopped && shadowOf(service).isStoppedBySelf })

    controller.withIntent(media3SelfIntent(service)).startCommand(0, 5)

    assertShutdownSequence(service, startId = 5, what = "a coda finita")
  }

  @Test
  fun `un tasto delle cuffie dopo Stop non cambia niente`() {
    val controller = afterStop(FluidPlaybackService::class.java)
    val service = controller.get()
    val button = Intent(Intent.ACTION_MEDIA_BUTTON)
      .setComponent(ComponentName(context, FluidPlaybackService::class.java))
      .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP))

    controller.withIntent(button).startCommand(0, 9)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

    assertNotShutdown(service, "ACTION_MEDIA_BUTTON")
  }

  @Test
  fun `un'azione qualunque con il nome del servizio non è un avvio interno di Media3`() {
    val controller = afterStop(FluidPlaybackService::class.java)
    val service = controller.get()
    val other = media3SelfIntent(service).setAction("com.esempio.AZIONE_DI_UN_ALTRA_APP")

    controller.withIntent(other).startCommand(0, 9)

    assertNotShutdown(service, "intento con un'azione")
  }

  @Test
  fun `l'intento interno con l'ascolto in corso non ferma niente`() {
    val controller = playing(FluidPlaybackService::class.java)
    val service = controller.get()
    assertFalse(service.closed)

    controller.withIntent(media3SelfIntent(service)).startCommand(0, 2)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))

    assertNotShutdown(service, "mentre suona")
    assertFalse("il servizio suona e non deve uscire dal primo piano", shadowOf(service).isForegroundStopped)
    assertFalse("il servizio suona e non deve fermarsi", shadowOf(service).isStoppedBySelf)
    assertFalse("l'ascolto è ancora aperto", service.closed)
  }

  private fun assertNotShutdown(service: FluidPlaybackService, what: String) {
    val shadow = shadowOf(service)
    assertEquals("$what: nessuno deve chiamare stopSelf(startId)", 0, shadow.stopSelfId)
    assertEquals("$what: nessuna notifica di chiusura", MediaNotificationId, shadow.lastForegroundNotificationId)
    assertNull("$what: la notifica di chiusura è comparsa", shadowOf(notifications()).getNotification(ShutdownNotificationId))
    assertNotNull(service.player)
  }

  private companion object {
    /** Il numero della notifica di Media3 di serie (`DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID`). */
    const val MediaNotificationId = 1001

    /** Il numero della notifica di chiusura di Media3 (`MediaNotificationManager.SHUTDOWN_NOTIFICATION_ID`, 1.11.1). */
    const val ShutdownNotificationId = 20938
  }
}
