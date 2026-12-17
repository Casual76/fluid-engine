package dev.antigravity.fluidengine.playback

import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.collect.ImmutableList
import java.io.File
import java.io.RandomAccessFile
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

/**
 * F8.60 · Le richieste E-41 ed E-42 di Pampa Archive sul servizio e sul controllo, con l'ExoPlayer vero e la notifica
 * vera di Media3 (alla versione dei test, la 1.11.1). Usano solo le API che c'erano prima di F8.60: sulla base cadono.
 *
 *  - E-41: a coda finita e dopo Stop il servizio esce subito dal primo piano, toglie la notifica e si ferma; in pausa
 *    resta in primo piano come vuole Media3.
 *  - E-42: «questo è l'elemento corrente» si legge come stato di Compose.
 *
 * In fondo le prove delle API nuove ([FluidPlaybackController.stop], [FluidPlaybackController.currentId]) e del tempo che
 * scorre mentre suona: queste non ci sono sulla base.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class F8p60PlaybackTest {

  private val services = ArrayList<ServiceController<FluidPlaybackService>>()
  private val files = ArrayList<File>()

  @After
  fun tearDown() {
    services.forEach { runCatching { it.destroy() } }
    files.forEach { it.delete() }
    FluidPlayback.configure(FluidPlaybackConfig())
    FluidPlaybackStore(RuntimeEnvironment.getApplication()).clear()
  }

  private fun startService(): FluidPlaybackService =
    Robolectric.buildService(FluidPlaybackService::class.java).also { services += it }.create().get()

  /** Un WAV vero, PCM a 16 bit, mono, 8 kHz, di [millis] millisecondi di silenzio. */
  private fun wav(millis: Int): Uri {
    val samples = 8 * millis
    val file = File.createTempFile("f8p60", ".wav").also { files += it }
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
    RuntimeEnvironment.getApplication().getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  /** Il servizio con la sua sessione aggiunta (come quando il controllo dell'app si collega) e un brano che suona. */
  private fun playing(millis: Int = 60_000): FluidPlaybackService {
    val service = startService()
    service.addSession(service.session!!)
    val player = service.player!!
    player.setMediaItem(MediaItem.Builder().setMediaId("tono").setUri(wav(millis)).build())
    player.prepare()
    player.play()
    assertTrue("il servizio non è andato in primo piano mentre suona",
      waitFor { shadowOf(service).lastForegroundNotification != null && !shadowOf(service).isForegroundStopped })
    return service
  }

  private fun assertLeftForeground(service: FluidPlaybackService, what: String) {
    assertTrue("$what: il servizio è ancora in primo piano (il tempo di serie di Media3)",
      waitFor(2_000L) { shadowOf(service).isForegroundStopped })
    assertTrue("$what: la notifica non si toglie", shadowOf(service).notificationShouldRemoved)
    assertNull("$what: la notifica è ancora lì", shadowOf(notifications()).getNotification(MediaNotificationId))
    assertTrue("$what: il servizio non si ferma", shadowOf(service).isStoppedBySelf)
  }

  @Test
  fun afterStopTheServiceLeavesTheForegroundAtOnce() {
    val service = playing()
    service.player!!.stop()
    assertLeftForeground(service, "dopo Stop")
    // La coda e il punto restano: Play riparte.
    assertEquals(1, service.player!!.mediaItemCount)
  }

  @Test
  fun whenTheQueueEndsTheServiceLeavesTheForegroundAtOnce() {
    val service = playing(millis = 200)
    assertTrue("il brano di 200 ms non arriva in fondo", waitFor(10_000L) { service.player!!.playbackState == Player.STATE_ENDED })
    assertLeftForeground(service, "a coda finita")
  }

  @Test
  fun pausedTheServiceStaysInTheForegroundAsMedia3Wants() {
    // Dieci minuti: l'audio finto di Robolectric non ha un tempo suo, e un lettore in pausa appena partito ne «suona» anche
    // un minuto in un colpo. Con un brano corto arrivava in fondo da fermo, e a coda finita il servizio esce davvero.
    val service = playing(millis = 600_000)
    service.player!!.pause()
    waitFor(2_000L) { false }
    assertFalse("il brano è finito mentre era in pausa", service.player!!.playbackState == Player.STATE_ENDED)
    // Media3 1.11.1: fino a 10 minuti in primo piano dopo la pausa, per riprendere dalla notifica o dalle cuffie.
    assertFalse("in pausa il servizio è uscito dal primo piano", shadowOf(service).isForegroundStopped)
    assertFalse("in pausa il servizio si è fermato", shadowOf(service).isStoppedBySelf)
  }

  @Test
  fun isCurrentIsReadAsComposeState() {
    val service = startService()
    val controller = FluidPlaybackController(service.player!!)
    controller.attach()
    controller.setItems(listOf(item("a"), item("b")), play = false)
    shadowOf(Looper.getMainLooper()).idle()
    val reads = HashSet<Any>()
    val current = Snapshot.observe(readObserver = { reads += it }) { controller.isCurrent("a") }
    assertTrue(current)
    assertTrue("isCurrent non legge uno stato di Compose: chi lo legge in composizione non si ridisegna", reads.isNotEmpty())
    var invalidated = false
    val handle = Snapshot.registerApplyObserver { changed, _ -> if (changed.any { it in reads }) invalidated = true }
    try {
      service.player!!.seekToNextMediaItem()
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      assertTrue("la coda è passata a «b» e chi leggeva isCurrent(\"a\") non lo sa", invalidated)
      assertFalse(controller.isCurrent("a"))
      assertTrue(controller.isCurrent("b"))
    } finally {
      handle.dispose()
      controller.close()
    }
  }

  // ---- Le API nuove di F8.60 ----------------------------------------------------------------------------------------

  @Test
  fun theControllerStopClosesTheListeningAndKeepsTheQueue() {
    val service = playing()
    val controller = FluidPlaybackController(service.player!!)
    controller.attach()
    controller.stop()
    assertEquals(Player.STATE_IDLE, service.player!!.playbackState)
    assertFalse(controller.playing)
    assertLeftForeground(service, "con FluidPlaybackController.stop()")
    assertEquals("tono", controller.currentId)
    assertTrue("la coda resta: Play riparte da lì", controller.isCurrent("tono"))
    controller.close()
  }

  @Test
  fun currentIdFollowsTheQueueAlsoForItemsWithoutAddress() {
    // Un elemento messo da fuori con la sola mediaId (un lettore qualunque, senza indirizzo): `item` non lo descrive,
    // `currentId` sì.
    val player = Clocked(MediaItem.Builder().setMediaId("solo-id").build())
    val controller = FluidPlaybackController(player)
    controller.attach()
    assertNull(controller.item)
    assertEquals("solo-id", controller.currentId)
    assertTrue(controller.isCurrent("solo-id"))
    controller.close()
    val empty = FluidPlaybackController(Clocked(item = null))
    empty.attach()
    assertEquals(null, empty.currentId)
    assertFalse(empty.isCurrent("solo-id"))
    empty.close()
  }

  /** Un lettore che suona fermo al punto che dice la prova: l'orologio lo muove il test. */
  private class Clocked(
    private val item: MediaItem? = MediaItem.Builder().setMediaId("tono").setUri("file:///corpus/audio/tono.mp3").build(),
  ) : SimpleBasePlayer(Looper.getMainLooper()) {
    var position = 0L

    override fun getState(): SimpleBasePlayer.State {
      val state = SimpleBasePlayer.State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
      // Una coda vuota è ferma (SimpleBasePlayer vuole `STATE_IDLE` o `STATE_ENDED`).
      if (item == null) return state.setPlaybackState(Player.STATE_IDLE).build()
      return state
        .setPlayWhenReady(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .setPlaybackState(Player.STATE_READY)
        .setPlaylist(
          ImmutableList.of(
            SimpleBasePlayer.MediaItemData.Builder(item.mediaId)
              .setMediaItem(item)
              .setDurationUs(3_000_000L)
              .build(),
          ),
        )
        .setContentPositionMs(SimpleBasePlayer.PositionSupplier { position })
        .build()
    }
  }

  @Test
  fun theTimeFlowsWhilePlayingAlsoThroughIsCurrent() = runBlocking<Unit> {
    // La scheda dell'archivio mostra la posizione solo se il brano è quello corrente: com'è dopo F8.60, isCurrent è uno
    // stato, e il tempo che la scheda legge scorre fotogramma per fotogramma.
    val player = Clocked()
    val controller = FluidPlaybackController(player)
    controller.attach()
    assertTrue(controller.playing)
    val shown = derivedStateOf { if (controller.isCurrent("tono")) controller.positionMillis else -1L }
    val frames = object : MonotonicFrameClock {
      override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        yield()
        return onFrame(System.nanoTime())
      }
    }
    val follow = launch(frames) { controller.followPosition() }
    try {
      for (at in listOf(700L, 1_400L, 2_100L)) {
        player.position = at
        repeat(4) { yield() }
        assertEquals("il tempo non scorre", at, controller.positionMillis)
        assertEquals("la scheda non lo vede", at, shown.value)
      }
    } finally {
      follow.cancel()
      controller.close()
    }
  }

  private companion object {
    /** Il numero della notifica di Media3 di serie (`DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID`). */
    const val MediaNotificationId = 1001
  }

  private fun item(id: String) = FluidPlaybackItem(
    id = id,
    uri = Uri.parse("file:///data/memo/$id.m4a"),
    title = "Memo $id",
    durationMillis = 60_000L,
    mimeType = "audio/mp4",
  )
}
