package dev.antigravity.fluidengine.playback

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.util.concurrent.CopyOnWriteArrayList
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * R4 (W3 opus 5) · La coda ricordata si scrive quando cambia, e fuori dal filo principale.
 *
 * Prima ogni salvataggio (ogni 5 s mentre suona, a ogni salto, a ogni cambio di elemento) rifaceva il JSON di tutta la
 * coda sul filo principale: con 3 000–5 000 elementi 4–9 ms al PC, qualche fotogramma sul telefono, ogni 5 secondi
 * (`QueueSaveBench` del revisore). Qui si conta **quante volte** la coda passa nel JSON e **da quale filo**: la sonda è il
 * titolo di un elemento in mezzo alla coda, che il JSON legge con `toString()`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FluidPlaybackQueueR4Test {

  private val services = ArrayList<ServiceController<FluidPlaybackService>>()
  private val context: Context get() = RuntimeEnvironment.getApplication()

  private fun startService(): FluidPlaybackService =
    Robolectric.buildService(FluidPlaybackService::class.java).also { services += it }.create().get()

  @After
  fun tearDown() {
    services.forEach { runCatching { it.destroy() } }
    FluidPlayback.configure(FluidPlaybackConfig())
    FluidPlaybackStore(context).clear()
  }

  /**
   * Il titolo che fa da sonda: ogni lettura dal salvataggio della coda (una pila che passa da [FluidPlaybackStore]) si
   * segna, col filo. Le letture d'altri (la sessione, la notifica) non contano.
   */
  private class ProbeTitle(private val text: String) : CharSequence {
    /** Vero se la lettura era sul filo principale. */
    val reads = CopyOnWriteArrayList<Boolean>()

    override val length: Int get() = text.length
    override fun get(index: Int): Char = text[index]
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = text.subSequence(startIndex, endIndex)
    override fun toString(): String {
      if (Throwable().stackTrace.any { it.className.startsWith(FluidPlaybackStore::class.java.name) }) {
        reads += Looper.myLooper() == Looper.getMainLooper()
      }
      return text
    }
  }

  private fun item(i: Int, title: CharSequence = "Lezione $i"): MediaItem = MediaItem.Builder()
    .setMediaId("lezione-$i")
    .setUri(Uri.parse("file:///data/memo/lezione-$i.m4a"))
    .setMimeType("audio/mp4")
    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist("Scienze").build())
    .build()

  /** Lascia lavorare il filo principale e chi scrive in sottofondo, finché [done] o [millis] veri. */
  private fun settle(millis: Long = 300L, done: () -> Boolean = { false }) {
    val end = System.nanoTime() + millis * 1_000_000L
    while (System.nanoTime() < end) {
      shadowOf(Looper.getMainLooper()).idle()
      if (done()) return
      Thread.sleep(5)
    }
  }

  @Test
  fun theQueueIsWrittenWhenItChangesAndOffTheMainThread() {
    val probe = ProbeTitle("La sonda")
    val items = (0 until 400).map { i -> if (i == 200) item(i, probe) else item(i) }
    val service = startService()
    val player = service.player!!
    player.setMediaItems(items)
    settle(5_000L) { probe.reads.isNotEmpty() }
    assertTrue("la coda nuova si scrive", probe.reads.isNotEmpty())

    // Salti e cambi di elemento: la coda è la stessa, si ricordano solo l'elemento e il punto.
    player.seekTo(5_000L)
    player.seekTo(3, 2_000L)
    player.seekToNextMediaItem()
    player.seekTo(7, 4_000L)
    shadowOf(Looper.getMainLooper()).idle()
    settle()
    val saved = FluidPlaybackStore(context).load()!!

    val onMain = probe.reads.count { it }
    assertEquals("la coda passa nel JSON una volta sola (letture del titolo: ${probe.reads.size}, $onMain sul filo principale)", 1, probe.reads.size)
    assertEquals("la coda si prepara sul filo principale ($onMain volte su ${probe.reads.size})", 0, onMain)
    assertEquals(400, saved.mediaItems.size)
    assertEquals("l'elemento dell'ultimo salto", 7, saved.startIndex)
    assertEquals("il punto dell'ultimo salto", 4_000L, saved.startPositionMs)
  }

  @Test
  fun aChangedQueueReplacesTheOldOneInOrder() {
    val service = startService()
    val player = service.player!!
    player.setMediaItems((0 until 50).map { item(it) })
    player.setMediaItems((100 until 103).map { item(it) }, 1, 9_000L)
    shadowOf(Looper.getMainLooper()).idle()
    val saved = FluidPlaybackStore(context).load()!!
    assertEquals(listOf("lezione-100", "lezione-101", "lezione-102"), saved.mediaItems.map { it.mediaId })
    assertEquals(1, saved.startIndex)
    assertEquals(9_000L, saved.startPositionMs)
    player.clearMediaItems()
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("svuotata, la coda si dimentica", null, FluidPlaybackStore(context).load())
  }

  @Test
  fun aQueueSavedByTheEngineBeforeR4IsStillResumed() {
    // Prima di R4 la coda stava nel file delle preferenze insieme all'elemento e al punto.
    val queue = JSONArray()
      .put(JSONObject().put("id", "a").put("uri", "file:///data/memo/a.m4a").put("title", "Memo a"))
      .put(JSONObject().put("id", "b").put("uri", "file:///data/memo/b.m4a").put("title", "Memo b"))
    context.getSharedPreferences("fluid-playback", Context.MODE_PRIVATE).edit()
      .putString("queue", queue.toString())
      .putInt("index", 1)
      .putLong("position", 42_000L)
      .commit()
    val service = startService()
    val player = service.player!!
    assertEquals(listOf("a", "b"), (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
    assertEquals(1, player.currentMediaItemIndex)
    assertEquals(42_000L, player.currentPosition)
    val saved = FluidPlaybackStore(context).load()!!
    assertEquals(listOf("a", "b"), saved.mediaItems.map { it.mediaId })
    assertEquals(42_000L, saved.startPositionMs)
  }
}
