package dev.antigravity.fluidengine.viewer

import android.net.Uri
import android.os.Looper
import android.util.Log
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidMediaErrorStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import java.io.FileNotFoundException
import org.junit.After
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
 * R7-C2 (difetto 3 del revisore W1 Sol) · Il registro di Android non deve avere il nome di un file.
 *
 * F8.96 (E-65) scriveva il messaggio intero di Media3 e passava al logger l'eccezione con tutte le sue cause: con un video
 * spostato la causa è una `FileNotFoundException` il cui testo è il percorso («/storage/…/Mario Rossi - contratto.mp4»), e
 * `adb logcat` o un bug report lo portano a chi li legge. La regola dell'engine è quella di `FluidLog`: si scrive cosa è
 * successo, mai il messaggio di un'eccezione; il codice tecnico sì.
 *
 * Le prove leggono il registro come lo leggerebbe `adb logcat`: la frase **e** la traccia dell'eccezione. Usano solo le
 * API di prima: sulla base cadono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R7c2MediaLogPrivacyTest {

  private val name = "Mario Rossi - contratto di locazione"
  private val path = "/storage/emulated/0/Download/$name.mp4"
  private val secrets = listOf("Mario", "Rossi", "contratto", "locazione", "/storage", "Download")

  @Before fun clean() = ShadowLog.clear()

  @After fun tidy() {
    FluidViewerExtensions.uninstall("r7c2-rotta")
    FluidViewerExtensions.restore("r7c2-rotta")
  }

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

  /** Il registro com'esce da `adb logcat`: la frase e, sotto, la traccia dell'eccezione con i messaggi di tutte le cause. */
  private fun logcat(tag: String): String = ShadowLog.getLogsForTag(tag).joinToString("\n") { item ->
    item.msg + (item.throwable?.let { "\n" + Log.getStackTraceString(it) } ?: "")
  }

  private fun assertNoSecret(text: String) {
    for (secret in secrets) assertFalse("«$secret» è nel registro:\n$text", text.contains(secret))
  }

  private fun fail(player: FailingPlayer, session: FluidMedia3Session, error: PlaybackException) {
    player.failure = error
    shadowOf(Looper.getMainLooper()).idle()
    session.refresh()
  }

  @Test
  fun `la causa con il percorso del file non arriva nel registro`() {
    val player = FailingPlayer()
    val session = FluidMedia3Session(player).apply { attach() }
    try {
      val cause = FileNotFoundException("$path: open failed: ENOENT (No such file or directory)")
      fail(player, session, PlaybackException("Source error", cause, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
      // Sullo schermo la frase per una persona, com'era.
      assertEquals(FluidMediaErrorStrings.current.notFound, session.error)
      val text = logcat("FluidMedia3")
      // Il registro dice ancora cosa è successo: il codice tecnico, e non una riga vuota.
      assertTrue("manca il nome del codice:\n$text", text.contains("ERROR_CODE_IO_FILE_NOT_FOUND"))
      assertTrue("manca il numero del codice:\n$text", text.contains("2005"))
      assertNoSecret(text)
    } finally {
      session.close()
    }
  }

  @Test
  fun `il messaggio con il nome del file non arriva nel registro`() {
    val player = FailingPlayer()
    val session = FluidMedia3Session(player).apply { attach() }
    try {
      fail(player, session, PlaybackException("Impossibile aprire $path", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED))
      assertEquals(FluidMediaErrorStrings.current.unreadable, session.error)
      val text = logcat("FluidMedia3")
      assertTrue("manca il nome del codice:\n$text", text.contains("ERROR_CODE_IO_UNSPECIFIED"))
      assertNoSecret(text)
    } finally {
      session.close()
    }
  }

  @Test
  fun `un codice dell'app tiene la sua frase sullo schermo ma non nel registro`() {
    val player = FailingPlayer()
    val session = FluidMedia3Session(player).apply { attach() }
    try {
      val message = "Il brano «$name» non è ancora scaricato"
      fail(player, session, PlaybackException(message, null, PlaybackException.CUSTOM_ERROR_CODE_BASE + 7))
      // Sullo schermo la frase dell'app, come dice la scheda: l'ha scritta lei.
      assertEquals(message, session.error)
      val text = logcat("FluidMedia3")
      assertTrue("il registro dice qualcosa:\n$text", text.contains("1000007"))
      assertNoSecret(text)
    } finally {
      session.close()
    }
  }

  @Test
  fun `lo stesso errore si scrive una volta sola`() {
    val player = FailingPlayer()
    val session = FluidMedia3Session(player).apply { attach() }
    try {
      fail(player, session, PlaybackException("Source error", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
      session.refresh()
      session.refresh()
      assertEquals(1, ShadowLog.getLogsForTag("FluidMedia3").size)
    } finally {
      session.close()
    }
  }

  /** Un'estensione dei visori che cade riceve il file aperto: la sua eccezione può portarne il nome. */
  @Test
  fun `un'estensione che cade con il nome del file non lo lascia nel registro`() {
    FluidViewerExtensions.install(object : FluidViewerExtension {
      override val id = "r7c2-rotta"
      override fun decorate(context: android.content.Context, file: FluidViewerFile, content: FluidViewerContent): FluidViewerContent =
        throw IllegalStateException("Non riesco a leggere ${file.name} in $path")
    })
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val file = FluidViewerFile(Uri.parse("content://r7c2.prova/doc/1"), "$name.mp4", "video/mp4", 1_000L)
    val content = FluidViewerContent.Image(1f) { }
    val result = FluidViewerExtensions.decorate(context, file, content)
    // Il file resta com'era: un'estensione che cade non toglie il file.
    assertTrue(result === content)
    val text = ShadowLog.getLogsForTag("FluidViewerExtensions").joinToString("\n") { item ->
      item.msg + (item.throwable?.let { "\n" + Log.getStackTraceString(it) } ?: "")
    }
    assertTrue("il registro dice quale estensione è saltata:\n$text", text.contains("r7c2-rotta"))
    assertNoSecret(text)
  }
}
