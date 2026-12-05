package dev.antigravity.fluidengine.playback

import android.os.Looper
import android.util.Log
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidMediaErrorStrings
import java.io.FileNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * R7-C2 (difetto 3 del revisore W1 Sol) · Il registro di Android non deve avere il nome di un file: E-73, il seguito di
 * E-65. `FluidPlaybackController` scriveva il messaggio di Media3 e passava al logger l'eccezione con tutte le sue cause;
 * con un audio spostato la causa è una `FileNotFoundException` il cui testo è il percorso («/storage/…/Mario Rossi - voce.m4a»).
 * Si scrive il codice tecnico, mai il messaggio (la regola di `FluidLog`). Il registro si legge come `adb logcat`: la frase e
 * la traccia. Usa solo le API di prima (`forTesting` è di F8.60): sulla base cade.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R7c2PlaybackLogPrivacyTest {

  private val name = "Mario Rossi - nota vocale del medico"
  private val path = "/storage/emulated/0/Recordings/$name.m4a"
  private val secrets = listOf("Mario", "Rossi", "medico", "nota vocale", "/storage", "Recordings")

  @Before fun clean() = ShadowLog.clear()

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

  private fun logcat(): String = ShadowLog.getLogsForTag("FluidPlayback").joinToString("\n") { item ->
    item.msg + (item.throwable?.let { "\n" + Log.getStackTraceString(it) } ?: "")
  }

  private fun assertNoSecret(text: String) {
    for (secret in secrets) assertFalse("«$secret» è nel registro:\n$text", text.contains(secret))
  }

  private fun fail(player: FailingPlayer, error: PlaybackException) {
    player.failure = error
    shadowOf(Looper.getMainLooper()).idle()
  }

  @Test
  fun `la causa con il percorso del file non arriva nel registro`() {
    val player = FailingPlayer()
    val controller = FluidPlaybackController.forTesting(player)
    try {
      val cause = FileNotFoundException("$path: open failed: ENOENT (No such file or directory)")
      fail(player, PlaybackException("Source error", cause, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
      assertEquals(FluidMediaErrorStrings.current.notFound, controller.error)
      val text = logcat()
      assertTrue("manca il nome del codice:\n$text", text.contains("ERROR_CODE_IO_FILE_NOT_FOUND"))
      assertTrue("manca il numero del codice:\n$text", text.contains("2005"))
      assertNoSecret(text)
    } finally {
      controller.close()
    }
  }

  @Test
  fun `il messaggio con il nome del file non arriva nel registro`() {
    val player = FailingPlayer()
    val controller = FluidPlaybackController.forTesting(player)
    try {
      fail(player, PlaybackException("Impossibile aprire $path", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED))
      assertEquals(FluidMediaErrorStrings.current.unreadable, controller.error)
      val text = logcat()
      assertTrue("manca il nome del codice:\n$text", text.contains("ERROR_CODE_IO_UNSPECIFIED"))
      assertNoSecret(text)
    } finally {
      controller.close()
    }
  }

  @Test
  fun `un codice dell'app tiene la sua frase sullo schermo ma non nel registro`() {
    val player = FailingPlayer()
    val controller = FluidPlaybackController.forTesting(player)
    try {
      val message = "La nota «$name» non è ancora scaricata"
      fail(player, PlaybackException(message, null, PlaybackException.CUSTOM_ERROR_CODE_BASE + 3))
      assertEquals(message, controller.error)
      val text = logcat()
      assertTrue("il registro dice qualcosa:\n$text", text.contains("1000003"))
      assertNoSecret(text)
    } finally {
      controller.close()
    }
  }
}
