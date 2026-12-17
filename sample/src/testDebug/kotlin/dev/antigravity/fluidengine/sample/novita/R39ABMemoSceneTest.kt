package dev.antigravity.fluidengine.sample.novita

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.audio.FluidAudioRecorder
import dev.antigravity.fluidengine.audio.FluidPcmSource
import dev.antigravity.fluidengine.audio.FluidRecorderConfig
import dev.antigravity.fluidengine.audio.FluidRecorderStatus
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidMediaSession
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R39-AB · C1 e C6: la scena «Memo vocali» della galleria, dal tasto «Fine» all'uscita dalla pagina. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R39ABMemoSceneTest {
  @get:Rule val compose = createComposeRule()

  /** Con [gate] l'ultima lettura non torna: `stop()` la aspetta, e la chiusura dura quanto vuole la prova. */
  private class Mic : FluidPcmSource {
    @Volatile var gate: CountDownLatch? = null
    override var onInterrupted: (() -> Unit)? = null
    override fun start(sampleRate: Int) = true
    override fun read(frame: ShortArray): Int {
      gate?.await(20, TimeUnit.SECONDS)
      Thread.sleep(2)
      frame.fill(3000)
      return frame.size
    }
    override fun stop() = Unit
  }

  /** Al posto della riproduzione di sistema, che Robolectric non collega. */
  private object Silent : FluidMediaSession {
    override val playing = false
    override val positionMillis = 0L
    override val durationMillis: Long? = null
    override val canSeek = true
    override fun play() = Unit
    override fun pause() = Unit
    override fun seekTo(positionMillis: Long) = Unit
  }

  private lateinit var folder: File
  private val mics = mutableListOf<Mic>()
  private val recorders = mutableListOf<FluidAudioRecorder>()
  private var shown by mutableStateOf(true)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.RECORD_AUDIO)
    compose.mainClock.autoAdvance = false
    folder = Files.createTempDirectory("r39ab-memo").toFile()
    F8p13Audio.recorderFactory = { FluidAudioRecorder(Mic().also { mics += it }, FluidRecorderConfig()).also { recorders += it } }
    F8p13Audio.memoFolder = { folder }
  }

  @After fun stop() {
    mics.forEach { it.gate?.countDown() }
    recorders.forEach { it.discard() }
    F8p13Audio.recorderFactory = { FluidAudioRecorder(it) }
    F8p13Audio.memoFolder = { File(it.filesDir, "novita-memo") }
    FluidGlassDiagnostics.resetForTesting()
    folder.deleteRecursively()
  }

  private fun advance(millis: Long) {
    var left = millis
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idle()
      left -= 16
    }
  }

  private fun until(what: String, condition: () -> Boolean) {
    val end = System.currentTimeMillis() + 10_000L
    while (!condition()) {
      check(System.currentTimeMillis() < end) { "non e' successo in tempo: $what" }
      Thread.sleep(5)
      advance(32)
    }
  }

  private fun record(): FluidAudioRecorder {
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalF8p13Player provides Silent) {
          Box { if (shown) NewElementsPage(onBack = {}, initial = "memo-vocali") }
        }
      }
    }
    advance(1_200)
    compose.onNode(hasContentDescription("Registra")).performClick()
    until("la registrazione") { recorders.lastOrNull()?.status?.value is FluidRecorderStatus.Recording }
    until("un secondo di audio") { recorders.last().envelope.size >= 50 }
    advance(900)
    return recorders.last()
  }

  private fun hold() = CountDownLatch(1).also { mics.last().gate = it }

  private fun done() = compose.onNode(hasContentDescription("Fine"), useUnmergedTree = true)

  private fun memos() = folder.listFiles { f -> f.extension == "m4a" || f.extension == "wav" }.orEmpty().toList()

  @Test fun fineESubitoIndietroTieneIlMemo() {
    val recorder = record()
    val gate = hold()
    done().performClick()
    until("la chiusura") { recorder.closing.value }
    shown = false
    advance(48)
    gate.countDown()
    until("il salvataggio") { recorder.status.value !is FluidRecorderStatus.Recording && !recorder.closing.value }
    assertEquals("${recorder.status.value}", 1, memos().size)
    assertTrue(memos().single().length() > 0)
    // La pagina riaperta (o ruotata) lo mostra.
    shown = true
    advance(600)
    until("il memo nell'elenco") {
      compose.onAllNodes(hasText("Memo 1", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
  }

  @Test fun uscireSenzaFineButtaComePrima() {
    record()
    shown = false
    advance(48)
    assertEquals(emptyList<File>(), memos())
  }

  @Test fun dueTocchiSuFineSonoUnMemoSolo() {
    val recorder = record()
    val gate = hold()
    val button = done()
    button.performClick()
    until("la chiusura") { recorder.closing.value }
    advance(400)
    button.performClick()
    advance(400)
    gate.countDown()
    until("il salvataggio") { !recorder.closing.value && recorder.status.value is FluidRecorderStatus.Idle }
    advance(600)
    assertEquals(1, memos().size)
    val rows = compose.onAllNodes(hasText("Memo 1", substring = true), useUnmergedTree = true).fetchSemanticsNodes().size
    val twice = compose.onAllNodes(hasText("2", substring = false), useUnmergedTree = true).fetchSemanticsNodes().size
    assertEquals("righe=$rows", 0, twice)
  }
}
