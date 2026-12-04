package dev.antigravity.fluidengine.playback

import android.os.Looper
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F8.96 · La richiesta E-73 di Pampa Archive, il seguito di E-65: l'audio di Archive suona con la riproduzione di sistema,
 * e `FluidPlaybackController.error` mostrava il messaggio di Media3 («Source error»). Ora la stessa frase per una persona
 * del visore, nella lingua del telefono. Usa solo le API di prima (`forTesting` è di F8.60): sulla base cade.
 */
// La prova legge le frasi italiane: la lingua del processo è l'italiano, poi l'inglese, poi quella di prima.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it-rIT")
class F8p96PlaybackErrorTest {

  private lateinit var before: Locale

  @Before fun italian() {
    before = Locale.getDefault()
    Locale.setDefault(Locale.ITALY)
  }

  @After fun restore() = Locale.setDefault(before)

  /** Un lettore fermo che ha l'errore che gli si dà. */
  private class FailingPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
    var failure: PlaybackException? = null
      set(value) {
        field = value
        invalidateState()
      }

    override fun getState(): State = State.Builder()
      .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
      .setPlaybackState(Player.STATE_IDLE)
      .setPlayerError(failure)
      .build()
  }

  private fun fail(player: FailingPlayer, code: Int, message: String? = "Source error") {
    player.failure = PlaybackException(message, null, code)
    shadowOf(Looper.getMainLooper()).idle()
  }

  @Test
  fun `l'errore della riproduzione di sistema è una frase per una persona`() {
    val player = FailingPlayer()
    val controller = FluidPlaybackController.forTesting(player)
    try {
      assertNull(controller.error)
      fail(player, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
      assertEquals("Il file non si trova: forse è stato spostato o eliminato", controller.error)
      fail(player, PlaybackException.ERROR_CODE_IO_NO_PERMISSION)
      assertEquals("Non c'è il permesso di leggere questo file", controller.error)
      fail(player, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
      assertEquals("Il file non arriva: controlla la connessione e riprova", controller.error)
      fail(player, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)
      assertEquals("Questo formato non si riproduce qui", controller.error)
      fail(player, PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)
      assertEquals("L'audio del dispositivo non risponde: riprova tra poco", controller.error)
      // Senza messaggio: prima usciva il nome del codice.
      fail(player, PlaybackException.ERROR_CODE_UNSPECIFIED, message = null)
      assertEquals("Il file non si riproduce", controller.error)
      // Un codice dell'app tiene il suo messaggio.
      fail(player, PlaybackException.CUSTOM_ERROR_CODE_BASE + 3, message = "Brano non ancora scaricato")
      assertEquals("Brano non ancora scaricato", controller.error)
      Locale.setDefault(Locale.US)
      fail(player, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
      assertEquals("The file can’t be found: it may have been moved or deleted", controller.error)
      player.failure = null
      shadowOf(Looper.getMainLooper()).idle()
      assertNull(controller.error)
    } finally {
      controller.close()
    }
  }
}
