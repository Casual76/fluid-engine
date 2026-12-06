package dev.antigravity.fluidengine.viewer

import android.net.Uri
import android.os.Looper
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * F8.111 · La richiesta E-83 di Pampa Archive (tablet, 5/12): un `.mp4` rovinato dava il codice 3003 di Media3
 * (`ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED`) e il visore diceva «Questo formato non si riproduce qui», come per un formato
 * davvero sconosciuto. Su un file che dice di essere di un tipo che Media3 legge (il MIME del `MediaItem` o l'estensione)
 * la frase ammette le due cause: rovinato, o una variante che qui non si legge. Su un tipo sconosciuto o senza tipo resta
 * quella di prima. Il nome del file non arriva nel registro (R7-C2).
 *
 * Usa solo le API di prima: sulla base cadono le prove del tipo conosciuto.
 */
// La prova legge le frasi italiane: la lingua del processo è l'italiano, poi l'inglese, poi quella di prima.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT")
class F8p111MediaContainerTest {

  private lateinit var before: Locale

  @Before fun italian() {
    before = Locale.getDefault()
    Locale.setDefault(Locale.ITALY)
    ShadowLog.clear()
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

  private val damagedOrVariant = "Il file potrebbe essere rovinato, o usa una variante del formato che qui non si legge"
  private val unsupported = "Questo formato non si riproduce qui"

  /** La frase del visore per un 3003 sul file [item]. */
  private fun containerError(item: MediaItem): String? {
    val player = FailingPlayer(item)
    val session = FluidMedia3Session(player).apply { attach() }
    try {
      player.failure = PlaybackException("Source error", null, PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)
      shadowOf(Looper.getMainLooper()).idle()
      session.refresh()
      return session.error
    } finally {
      session.close()
    }
  }

  private fun withType(uri: String, mimeType: String?): MediaItem =
    MediaItem.Builder().setUri(Uri.parse(uri)).setMimeType(mimeType).build()

  @Test
  fun `un mp4 che non si legge puo' essere rovinato`() {
    // Il MIME del MediaItem, come lo dà un archivio che conosce il file.
    assertEquals(damagedOrVariant, containerError(withType("content://archivio/file/42", "video/mp4")))
    // Senza MIME, l'estensione dell'indirizzo (anche quella di un documento di SAF).
    assertEquals(damagedOrVariant, containerError(MediaItem.fromUri("file:///storage/emulated/0/Movies/Gita.mp4")))
    assertEquals(damagedOrVariant,
      containerError(MediaItem.fromUri("content://com.android.externalstorage.documents/document/primary%3ADCIM%2FGita.MKV")))
    assertEquals(damagedOrVariant, containerError(withType("content://archivio/file/43", "audio/mpeg")))
  }

  @Test
  fun `un tipo sconosciuto o senza tipo dice ancora che il formato non si riproduce`() {
    assertEquals(unsupported, containerError(MediaItem.fromUri("content://media/external/video/media/42")))
    assertEquals(unsupported, containerError(withType("content://archivio/file/44", "video/x-ms-wmv")))
    assertEquals(unsupported, containerError(MediaItem.fromUri("file:///storage/emulated/0/Movies/Gita.wmv")))
    assertEquals(unsupported, containerError(withType("content://archivio/file/45", "application/octet-stream")))
  }

  @Test
  fun `in inglese`() {
    Locale.setDefault(Locale.US)
    assertEquals("The file may be damaged, or it uses a variant of the format that can’t be read here",
      containerError(withType("content://archivio/file/42", "video/mp4")))
    assertEquals("This format can’t be played here", containerError(withType("content://archivio/file/44", "video/x-ms-wmv")))
  }

  @Test
  fun `il nome del file non arriva nel registro`() {
    val secret = "Mario Rossi - contratto"
    containerError(MediaItem.fromUri("file:///storage/emulated/0/Download/$secret.mp4"))
    val text = ShadowLog.getLogsForTag("FluidMedia3").joinToString("\n") { item ->
      item.msg + (item.throwable?.let { "\n" + Log.getStackTraceString(it) } ?: "")
    }
    for (word in listOf("Mario", "Rossi", "contratto", "/storage", ".mp4")) {
      assertFalse("«$word» è nel registro:\n$text", text.contains(word))
    }
  }
}
