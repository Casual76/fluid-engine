package dev.antigravity.fluidengine.playback

import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F8.111 · E-83 di Pampa Archive anche per la riproduzione di sistema: il codice 3003 di Media3 su un brano che dice di
 * essere di un tipo che Media3 legge (il MIME, o l'estensione dell'indirizzo, anche quello della richiesta che una sessione
 * lascia al posto dell'indirizzo locale) ammette che il file sia rovinato; su un tipo sconosciuto resta «Questo formato non
 * si riproduce qui». Usa solo le API di prima (`forTesting` è di F8.60): sulla base cade.
 */
// La prova legge le frasi italiane: la lingua del processo è l'italiano.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it-rIT")
class F8p111PlaybackContainerTest {

  private lateinit var before: Locale

  @Before fun italian() {
    before = Locale.getDefault()
    Locale.setDefault(Locale.ITALY)
  }

  @After fun restore() = Locale.setDefault(before)

  /** Un lettore fermo su [item], con l'errore che gli si dà. */
  private class FailingPlayer(private val item: MediaItem) : SimpleBasePlayer(Looper.getMainLooper()) {
    var failure: PlaybackException? = null
      set(value) {
        field = value
        invalidateState()
      }

    override fun getState(): State = State.Builder()
      .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
      .setPlaylist(listOf(MediaItemData.Builder("uno").setMediaItem(item).build()))
      .setPlaybackState(Player.STATE_IDLE)
      .setPlayerError(failure)
      .build()
  }

  private fun containerError(item: MediaItem): String? {
    val player = FailingPlayer(item)
    val controller = FluidPlaybackController.forTesting(player)
    try {
      player.failure = PlaybackException("Source error", null, PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)
      shadowOf(Looper.getMainLooper()).idle()
      return controller.error
    } finally {
      controller.close()
    }
  }

  @Test
  fun `un brano di un tipo conosciuto che non si legge puo' essere rovinato`() {
    val damagedOrVariant = "Il file potrebbe essere rovinato, o usa una variante del formato che qui non si legge"
    val typed = MediaItem.Builder().setMediaId("a").setUri(Uri.parse("content://archivio/file/7")).setMimeType("audio/mp4").build()
    assertEquals(damagedOrVariant, containerError(typed))
    // Attraverso una sessione resta solo l'indirizzo della richiesta.
    val requested = MediaItem.Builder().setMediaId("b")
      .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse("file:///sdcard/Music/Intervista.m4a")).build())
      .build()
    assertEquals(damagedOrVariant, containerError(requested))
  }

  @Test
  fun `un tipo sconosciuto dice ancora che il formato non si riproduce`() {
    val unknown = MediaItem.Builder().setMediaId("c").setUri(Uri.parse("file:///sdcard/Music/Intervista.wma")).build()
    assertEquals("Questo formato non si riproduce qui", containerError(unknown))
    assertEquals("Questo formato non si riproduce qui", containerError(MediaItem.Builder().setMediaId("d").build()))
  }
}
