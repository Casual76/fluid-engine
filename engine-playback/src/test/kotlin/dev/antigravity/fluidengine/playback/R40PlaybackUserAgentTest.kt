package dev.antigravity.fluidengine.playback

import android.os.Build
import android.os.Looper
import androidx.media3.common.MediaItem
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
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

/**
 * R40 · Seguito R39.1 (`engine-playback`) · `FluidPlaybackService` imposta uno `User-Agent` fisso
 * (`FluidEngine-Media/1`) sul `DefaultHttpDataSource.Factory` passato a `DefaultMediaSourceFactory`, così sugli
 * stream HTTP/HTTPS non parte lo User-Agent di default di Android col modello del telefono o nome app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R40PlaybackUserAgentTest {

  private val services = ArrayList<ServiceController<FluidPlaybackService>>()

  @After fun tearDown() {
    services.forEach { runCatching { it.destroy() } }
    services.clear()
    FluidPlayback.configure(FluidPlaybackConfig())
    FluidPlaybackStore(RuntimeEnvironment.getApplication()).clear()
  }

  @Test fun `stream http usa User-Agent FluidEngine-Media senza modello o nome app`() {
    val capturedUserAgent = AtomicReference<String?>()
    val received = CountDownLatch(1)
    val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    val port = server.localPort
    val serverThread = Thread {
      try {
        server.soTimeout = 10_000
        server.accept().use { socket ->
          socket.soTimeout = 5_000
          val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
          var line = reader.readLine()
          while (!line.isNullOrEmpty()) {
            if (line.startsWith("User-Agent:", ignoreCase = true)) {
              capturedUserAgent.set(line.substringAfter(':').trim())
            }
            line = reader.readLine()
          }
          socket.getOutputStream().write(
            "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
          )
          socket.getOutputStream().flush()
        }
      } catch (_: Exception) {
      } finally {
        received.countDown()
      }
    }.apply { isDaemon = true; start() }

    try {
      val controller = Robolectric.buildService(FluidPlaybackService::class.java).also { services += it }.create()
      val service = controller.get()
      val player = checkNotNull(service.player)
      player.setMediaItem(MediaItem.fromUri("http://127.0.0.1:$port/stream.mp3"))
      player.prepare()

      val deadline = System.currentTimeMillis() + 10_000
      while (received.count > 0 && System.currentTimeMillis() < deadline) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        Thread.sleep(20)
      }
      assertTrue("il server HTTP locale deve ricevere la richiesta da ExoPlayer", received.await(1, TimeUnit.SECONDS))
      val ua = capturedUserAgent.get()
      assertNotNull("l'intestazione User-Agent deve essere presente", ua)
      assertEquals("FluidEngine-Media/1", ua)
      assertFalse("lo User-Agent non deve contenere il modello del telefono", ua!!.contains(Build.MODEL, ignoreCase = true))
      assertFalse("lo User-Agent non deve contenere AndroidXMedia3", ua.contains("AndroidXMedia3", ignoreCase = true))
      assertFalse("lo User-Agent non deve contenere ExoPlayer", ua.contains("ExoPlayer", ignoreCase = true))
    } finally {
      runCatching { server.close() }
      runCatching { serverThread.join(1_000) }
    }
  }
}
