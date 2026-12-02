package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.antigravity.fluidengine.playback.FluidPlaybackController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.60 · La richiesta E-50 di Pampa Archive: una prova **fuori da engine-playback** (qui la galleria, come sarebbe
 * l'archivio) costruisce il controllo vero sopra un `Player` suo con `FluidPlaybackController.forTesting`, e legge il
 * brano corrente come stato di Compose: quando la coda passa a un altro elemento, la composizione si ridisegna.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p60PlaybackForTestingTest {

  @get:Rule
  val compose = createComposeRule()

  /** Un lettore finto con un elemento alla volta: [switchTo] cambia quello corrente, come la coda che va avanti. */
  private class Queue(private var current: String) : SimpleBasePlayer(Looper.getMainLooper()) {
    fun switchTo(id: String) {
      current = id
      invalidateState()
    }

    override fun getState(): SimpleBasePlayer.State = SimpleBasePlayer.State.Builder()
      .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
      .setPlaybackState(Player.STATE_READY)
      .setPlaylist(
        ImmutableList.of(
          SimpleBasePlayer.MediaItemData.Builder(current)
            .setMediaItem(MediaItem.Builder().setMediaId(current).setUri("file:///corpus/audio/$current.mp3").build())
            .setDurationUs(3_000_000L)
            .build(),
        ),
      )
      .build()

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> = Futures.immediateVoidFuture()
  }

  @Test
  fun aTestOutsideTheEngineReadsTheCurrentItemAsComposeState() {
    val player = Queue("tono")
    val controller = FluidPlaybackController.forTesting(player)
    try {
      assertTrue("forTesting torna il controllo già attaccato", controller.isCurrent("tono"))
      compose.setContent {
        Text(if (controller.isCurrent("tono")) "corrente: tono" else "corrente: ${controller.currentId}")
      }
      compose.onNodeWithText("corrente: tono").assertExists()
      compose.runOnIdle { player.switchTo("tono-2") }
      compose.onNodeWithText("corrente: tono-2").assertExists()
      assertEquals("tono-2", controller.currentId)
      assertEquals("tono-2", controller.item?.id)
    } finally {
      controller.close()
    }
  }
}
