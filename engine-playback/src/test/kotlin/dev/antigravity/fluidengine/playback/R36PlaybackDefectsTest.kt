package dev.antigravity.fluidengine.playback

import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import com.google.common.util.concurrent.SettableFuture
import java.io.File
import java.io.RandomAccessFile
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import kotlin.coroutines.CoroutineContext

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R36PlaybackDefectsTest {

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

  private fun wav(millis: Int): Uri {
    val samples = 8 * millis
    val file = File.createTempFile("r36-pn01-", ".wav").also { files += it }
    RandomAccessFile(file, "rw").use { out ->
      fun int(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
      fun short(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
      out.writeBytes("RIFF"); int(36 + samples * 2); out.writeBytes("WAVE")
      out.writeBytes("fmt "); int(16); short(1); short(1); int(8_000); int(16_000); short(2); short(16)
      out.writeBytes("data"); int(samples * 2); out.write(ByteArray(samples * 2))
    }
    return Uri.fromFile(file)
  }

  private fun item(id: String, millis: Int = 200) = FluidPlaybackItem(
    id = id,
    uri = wav(millis),
    title = "Traccia $id",
    durationMillis = millis.toLong(),
    mimeType = "audio/wav",
  )

  private fun waitFor(limitMillis: Long = 10_000L, done: () -> Boolean): Boolean {
    var left = limitMillis
    while (left > 0) {
      if (done()) return true
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
      Thread.sleep(1)
      left -= 10
    }
    return done()
  }

  @Test
  fun pn01a_sleepAtEndOfNonFinalItemFiresSleepAndNextPlayAdvancesToNextItem() {
    val service = startService()
    val player = service.player!!
    val controller = FluidPlaybackController(player)
    controller.attach()
    try {
      controller.setItems(listOf(item("primo", 200), item("secondo", 200)), startIndex = 0, play = true)
      service.setSleepTimer(0, endOfItem = true)
      assertTrue(player.pauseAtEndOfMediaItems)
      assertTrue(service.session!!.sessionExtras.getBoolean(FluidPlayback.ExtraSleepAtEndOfItem))

      // ExoPlayer ferma l'elemento non finale a fine brano senza passare al secondo.
      assertTrue(
        "il primo brano non si è fermato a fine elemento",
        waitFor { !player.playWhenReady && player.playbackState == Player.STATE_READY },
      )
      assertFalse(
        "PN-01a: fireSleep() deve spegnere pauseAtEndOfMediaItems",
        player.pauseAtEndOfMediaItems,
      )
      assertFalse(
        "PN-01a: fireSleep() deve spegnere ExtraSleepAtEndOfItem negli extra",
        service.session!!.sessionExtras.getBoolean(FluidPlayback.ExtraSleepAtEndOfItem),
      )

      // Il successivo play() deve avanzare al secondo brano invece di ripetere il primo da capo.
      controller.play()
      assertTrue(
        "PN-01a: play() deve avanzare al secondo brano (indice=${player.currentMediaItemIndex}, id=${controller.currentId})",
        waitFor(3_000L) { player.currentMediaItemIndex == 1 && controller.currentId == "secondo" },
      )
    } finally {
      controller.close()
    }
  }

  @Test
  fun pn01b_stateEndedSavesQueueIndexZeroAndPositionZero() {
    val context = RuntimeEnvironment.getApplication()
    val service = startService()
    val player = service.player!!
    val controller = FluidPlaybackController(player)
    controller.attach()
    try {
      controller.setItems(listOf(item("primo", 200), item("secondo", 200)), startIndex = 1, play = true)
      assertTrue(
        "la coda non è arrivata a STATE_ENDED",
        waitFor { player.playbackState == Player.STATE_ENDED },
      )
      assertEquals(1, player.currentMediaItemIndex)
      shadowOf(Looper.getMainLooper()).idle()

      val saved = FluidPlaybackStore(context).load()
      assertNotNull(saved)
      assertEquals("PN-01b: su STATE_ENDED l'indice salvato deve essere 0", 0, saved!!.startIndex)
      assertEquals("PN-01b: su STATE_ENDED la posizione salvata deve essere 0L", 0L, saved.startPositionMs)
    } finally {
      controller.close()
    }
  }

  @Test
  fun pn01c_concurrentCancellationDuringResumeReleasesController() = runBlocking {
    val queue = ArrayDeque<Runnable>()
    val pausedDispatcher = object : CoroutineDispatcher() {
      override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
      }
    }

    val future = SettableFuture.create<String>()
    val releasedControllers = AtomicInteger(0)
    val releasedFutures = AtomicInteger(0)
    var caught: Throwable? = null

    val job = launch(pausedDispatcher, start = CoroutineStart.UNDISPATCHED) {
      try {
        FluidPlaybackController.awaitMediaController(
          future = future,
          releaseFuture = {
            releasedFutures.incrementAndGet()
            it.cancel(false)
          },
          releaseController = { releasedControllers.incrementAndGet() },
          runOnMain = { it.run() },
        )
      } catch (e: CancellationException) {
        caught = e
        throw e
      }
    }

    // Il future completa e chiama continuation.resume(...), mettendo la ripresa in coda sul dispatcher.
    future.set("fake-controller")
    // Cancellazione concorrente prima che la ripresa venga eseguita dal dispatcher!
    job.cancel()
    while (queue.isNotEmpty()) queue.removeFirst().run()
    job.join()

    assertNotNull("la coroutine deve terminare cancellata", caught)
    assertEquals(
      "PN-01c: il MediaController deve essere rilasciato su cancellazione concorrente durante resume",
      1,
      releasedControllers.get(),
    )
  }

  @Test
  fun pn01c_cancellationBeforeCompletionReleasesFuture() = runBlocking {
    val future = SettableFuture.create<String>()
    val releasedControllers = AtomicInteger(0)
    val releasedFutures = AtomicInteger(0)

    val job = launch(start = CoroutineStart.UNDISPATCHED) {
      FluidPlaybackController.awaitMediaController(
        future = future,
        releaseFuture = {
          releasedFutures.incrementAndGet()
          it.cancel(false)
        },
        releaseController = { releasedControllers.incrementAndGet() },
        runOnMain = { it.run() },
      )
    }

    job.cancel()
    job.join()

    assertTrue(future.isCancelled)
    assertEquals(1, releasedFutures.get())
    assertEquals(0, releasedControllers.get())
  }

  /**
   * R36 · PN-01a · Un `ExoPlayer` vero, fermo in fondo all'elemento (la posizione è la durata) e, con [nextCommand] falso,
   * senza `COMMAND_SEEK_TO_NEXT_MEDIA_ITEM`: a [FluidPlaybackController.play] resta solo il salto con l'indice. Non si
   * prepara e non suona: conta solo dove salta ([seeks]).
   */
  private class AtEndPlayer(
    exo: ExoPlayer,
    private val endMillis: Long,
    private val nextCommand: Boolean,
    private val unsetNext: Boolean = false,
  ) : ForwardingPlayer(exo) {
    val seeks = ArrayList<Pair<Int, Long>>()

    override fun isCommandAvailable(command: Int): Boolean =
      if (!nextCommand && command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) false else super.isCommandAvailable(command)

    override fun getAvailableCommands(): Player.Commands {
      val all = super.getAvailableCommands()
      return if (nextCommand) all else all.buildUpon().remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).build()
    }

    override fun getCurrentPosition(): Long = endMillis

    // Un lettore remoto che cambia la coda fra le due letture: dice che c'è un successivo, poi non sa quale.
    override fun hasNextMediaItem(): Boolean = unsetNext || super.hasNextMediaItem()

    override fun getNextMediaItemIndex(): Int = if (unsetNext) C.INDEX_UNSET else super.getNextMediaItemIndex()

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
      seeks += mediaItemIndex to positionMs
      super.seekTo(mediaItemIndex, positionMs)
    }

    override fun prepare() = Unit

    override fun play() = Unit
  }

  /** Tre elementi da un secondo, senza file: il lettore non si prepara mai. */
  private fun queue() = listOf("a", "b", "c").map { id ->
    FluidPlaybackItem(id = id, uri = Uri.parse("file:///r36/$id.wav"), title = "Traccia $id", durationMillis = 1_000L, mimeType = "audio/wav")
      .toMediaItem()
  }

  /**
   * [FluidPlaybackController.play] a fine elemento sulla coda di [queue] partita da [start], con [setup] (ordine casuale,
   * ripetizione) già applicato: l'indice dove arriva e i salti chiesti al lettore.
   */
  private fun playAtEnd(
    start: Int,
    nextCommand: Boolean,
    unsetNext: Boolean = false,
    setup: (ExoPlayer) -> Unit,
  ): Pair<Int, List<Pair<Int, Long>>> {
    val exo = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
    try {
      exo.setMediaItems(queue(), start, 0L)
      setup(exo)
      val player = AtEndPlayer(exo, endMillis = 1_000L, nextCommand = nextCommand, unsetNext = unsetNext)
      val controller = FluidPlaybackController.forTesting(player)
      try {
        assertEquals("la durata viene dall'elemento", 1_000L, controller.durationMillis)
        controller.play()
        return exo.currentMediaItemIndex to player.seeks.toList()
      } finally {
        controller.close()
      }
    } finally {
      exo.release()
    }
  }

  /** L'ordine casuale fisso: 0, poi 2, poi 1. */
  @OptIn(UnstableApi::class)
  private fun shuffled(exo: ExoPlayer) {
    exo.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(intArrayOf(0, 2, 1), 0L))
    exo.shuffleModeEnabled = true
  }

  @Test
  fun pn01a_playAtEndWithoutNextCommandFollowsShuffleOrder() {
    val (index, seeks) = playAtEnd(start = 0, nextCommand = false, setup = ::shuffled)
    assertEquals("R36 · PN-01a: in ordine casuale dopo 0 viene 2, non 0 + 1 (salti: $seeks)", 2, index)
    assertEquals(listOf(2 to 0L), seeks)
    // Lo stesso posto di `seekToNextMediaItem`, quando il lettore lo offre.
    assertEquals(index, playAtEnd(start = 0, nextCommand = true, setup = ::shuffled).first)
  }

  @Test
  fun pn01a_playAtEndWithoutNextCommandWrapsWithRepeatAll() {
    val repeatAll: (ExoPlayer) -> Unit = { it.repeatMode = Player.REPEAT_MODE_ALL }
    val (index, seeks) = playAtEnd(start = 2, nextCommand = false, setup = repeatAll)
    assertEquals("R36 · PN-01a: con «ripeti tutto» dopo l'ultimo torna il primo, non l'indice 3 (salti: $seeks)", 0, index)
    assertEquals(listOf(0 to 0L), seeks)
    assertEquals(index, playAtEnd(start = 2, nextCommand = true, setup = repeatAll).first)
  }

  @Test
  fun pn01a_playAtEndWithoutNextCommandMatchesNextMediaItemWithRepeatOne() {
    val repeatOne: (ExoPlayer) -> Unit = { it.repeatMode = Player.REPEAT_MODE_ONE }
    // Media3 tratta «ripeti uno» come spento per la navigazione: il successivo è il successivo della coda.
    val (middle, middleSeeks) = playAtEnd(start = 0, nextCommand = false, setup = repeatOne)
    assertEquals("R36 · PN-01a: con «ripeti uno» il ripiego va dove va seekToNextMediaItem (salti: $middleSeeks)", 1, middle)
    assertEquals(middle, playAtEnd(start = 0, nextCommand = true, setup = repeatOne).first)
    // Con «ripeti uno» e l'ordine casuale insieme, il successivo è quello dell'ordine casuale.
    val repeatOneShuffled: (ExoPlayer) -> Unit = {
      shuffled(it)
      it.repeatMode = Player.REPEAT_MODE_ONE
    }
    val (mixed, mixedSeeks) = playAtEnd(start = 0, nextCommand = false, setup = repeatOneShuffled)
    assertEquals("R36 · PN-01a: «ripeti uno» in ordine casuale segue l'ordine casuale (salti: $mixedSeeks)", 2, mixed)
    assertEquals(mixed, playAtEnd(start = 0, nextCommand = true, setup = repeatOneShuffled).first)
    // All'ultimo elemento non c'è un successivo: riparte da capo lo stesso elemento.
    val (last, lastSeeks) = playAtEnd(start = 2, nextCommand = false, setup = repeatOne)
    assertEquals(2, last)
    assertEquals(listOf(2 to 0L), lastSeeks)
  }

  @Test
  fun pn01a_playAtEndWithUnsetNextIndexRestartsCurrentItem() {
    // `hasNextMediaItem()` vero ma `nextMediaItemIndex` sconosciuto (un lettore remoto fra due letture): niente salto a un
    // indice inventato, riparte da capo l'elemento corrente.
    val (index, seeks) = playAtEnd(start = 1, nextCommand = false, unsetNext = true) { }
    assertEquals("R36 · PN-01a: con l'indice successivo sconosciuto resta sull'elemento (salti: $seeks)", 1, index)
    assertEquals(listOf(1 to 0L), seeks)
  }
}
