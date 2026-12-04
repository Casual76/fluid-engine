package dev.antigravity.fluidengine.sample.novita

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import dev.antigravity.fluidengine.files.FluidFileItem
import dev.antigravity.fluidengine.files.fluidFileItemInfo
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidAudioSpeed
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfoSheet
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidMediaPreset
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidMediaSession
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import java.time.Duration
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
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

/**
 * F8.96 · Due richieste di Pampa Archive dalla sessione sul Tab S9 del 3 dicembre, sui visori.
 *
 * - **E-66 (D13).** Il foglio Informazioni di un file di Sfoglia (`fluidFileItemInfo` + `FluidFileInfoSheet`) aveva due
 *   sezioni «FILE», col tipo e la dimensione ripetuti; per una cartella la prima si chiamava «File». Ora una sezione sola,
 *   e «Cartella» per una cartella.
 * - **E-67 (D14).** La scheda audio sul tablet in orizzontale era tagliata in basso, e prima di Play la durata era «—»
 *   (la sessione di Archive non la sa finché il brano non parte). Ora la copertina si stringe e il lettore sta nella
 *   finestra, e la durata si legge dal file prima di Play.
 *
 * Il tablet in orizzontale: 1280×800 dp meno le barre di sistema (Robolectric non ne ha), quindi 730 dp d'altezza.
 */
// La prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h730dp-land-mdpi")
class F8p96ArchiveViewersTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun start() {
    FluidGlassDiagnostics.resetForTesting()
    // Le lastre a otto restano al vetro di prima: il compilatore AGSL di Robolectric le rifiuta (come in F8p60).
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true,
      refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"))
    compose.mainClock.autoAdvance = false
  }

  @After
  fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    ShadowMediaMetadataRetriever.reset()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(300) {
      if (condition()) return
      advance(32)
      Thread.sleep(2)
    }
    throw AssertionError("non è successo: $what")
  }

  private fun words(text: String): Int =
    compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().size

  // ---- E-66 ----------------------------------------------------------------------------------------------------------

  private fun sheet(info: () -> FluidViewerInfo) {
    var shown by mutableStateOf<FluidViewerInfo?>(null)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidFileInfoSheet(shown, onDismissRequest = { shown = null })
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(400)
    shown = info()
    advance(900)
  }

  @Test
  fun `E-66 il foglio Informazioni di un file ha una sezione File sola`() {
    val file = FluidFileItem("p", "Preventivo.pdf", mimeType = "application/pdf", sizeBytes = 2048,
      modifiedAtMillis = 1_764_000_000_000L)
    sheet { fluidFileItemInfo(file, where = "Archivio › Lavoro") }
    waitFor("il foglio") { words("Preventivo.pdf") > 0 }
    assertEquals("le sezioni «FILE»", 1, words("FILE"))
    assertEquals("le righe «Tipo»", 1, words("Tipo"))
    assertEquals("le righe «Dimensione»", 1, words("Dimensione"))
    assertEquals("le righe «Nome»", 1, words("Nome"))
    // Il tipo per una persona resta; il MIME, che lo ripeteva, non c'è più.
    assertTrue(words("PDF") >= 1)
    assertEquals(0, words("application/pdf"))
    assertEquals(1, words("Modificato"))
    assertEquals(1, words("Posizione"))
  }

  @Test
  fun `E-66 per una cartella la sezione si chiama Cartella`() {
    val folder = FluidFileItem("c", "Foto", isFolder = true, childCount = 12)
    sheet { fluidFileItemInfo(folder, where = "Archivio") }
    waitFor("il foglio") { words("12 elementi") > 0 }
    assertEquals("la sezione «CARTELLA»", 1, words("CARTELLA"))
    assertEquals("nessuna sezione «FILE»", 0, words("FILE"))
    assertEquals("le righe «Nome»", 1, words("Nome"))
  }

  // ---- E-67 ----------------------------------------------------------------------------------------------------------

  /** La sessione di Archive prima del primo Play: ferma, senza durata, senza salti; con la velocità come la sua. */
  private class StillSession : FluidMediaSession, FluidAudioSpeed {
    override var playing: Boolean by mutableStateOf(false)
    override var positionMillis: Long by mutableLongStateOf(0L)
    override var durationMillis: Long? by mutableStateOf(null)
    override val canSeek: Boolean = false
    override val playbackSpeed: Float = 1f
    override val canChangePlaybackSpeed: Boolean = true
    override fun play() { playing = true }
    override fun pause() { playing = false }
    override fun seekTo(positionMillis: Long) = Unit
    override fun changePlaybackSpeed(speed: Float) = Unit
  }

  private val audioInfo = FluidViewerInfo(FluidFileInfo("tono.mp3", "audio/mpeg", 48_000),
    subtitle = "Archivio › Audio", facts = listOf("MP3", "48 kB"))

  @Composable
  private fun AudioViewer(content: (Int) -> FluidViewerContent) {
    FluidTheme(settings = remember { EngineSettings() }) {
      FluidViewerInfoProvider({ audioInfo }) {
        FluidFileViewer(1, content = content, onBack = {}, renderContent = { file, visible ->
          if (file is FluidViewerContent.Media) FluidMediaPreset(file, visible)
        })
      }
    }
  }

  /** Il rettangolo vero di un nodo nella radice, anche la parte che la colonna taglia. */
  private fun SemanticsNode.whole(): Rect =
    Rect(positionInRoot.x, positionInRoot.y, positionInRoot.x + size.width, positionInRoot.y + size.height)

  @Test
  fun `E-67 in orizzontale il lettore audio sta tutto nella finestra senza scorrere`() {
    val session = StillSession()
    val content = FluidViewerContent.Media(session)
    compose.setContent { AudioViewer { content } }
    advance(1200)
    // Il tasto come lo legge TalkBack: il nodo unito che si tocca, col nome del glifo (come in F8p60).
    val playNode = compose.onNode(hasContentDescription("Riproduci") and hasClickAction()).fetchSemanticsNode()
    // La colonna che scorre della scheda: l'antenato del tasto con lo scorrimento verticale.
    val column = generateSequence(playNode.parent) { it.parent }
      .first { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
    val range = column.config[SemanticsProperties.VerticalScrollAxisRange]
    val viewport = column.boundsInRoot
    val play = playNode.whole()
    val speed = compose.onNode(hasContentDescription("Velocità, 1×") and hasClickAction()).fetchSemanticsNode().whole()
    val root = compose.onRoot().fetchSemanticsNode().size
    println("F8.96 E-67: finestra ${root.width}×${root.height}, colonna $viewport, da scorrere ${range.maxValue()}, " +
      "Play $play, velocità $speed")
    assertEquals("la colonna non deve scorrere: la copertina si stringe", 0f, range.maxValue(), 0.5f)
    assertTrue("il tasto Play esce dalla colonna: $play fuori da $viewport", play.bottom <= viewport.bottom + 0.5f)
    assertTrue("la riga della velocità esce dalla colonna: $speed fuori da $viewport", speed.bottom <= viewport.bottom + 0.5f)
  }

  @Test
  fun `E-67 prima di Play la durata si legge dal file`() {
    val uri = Uri.parse("content://dev.antigravity.fluidengine.sample.prova/audio/tono.mp3")
    val context = compose.activity.applicationContext
    ShadowMediaMetadataRetriever.addMetadata(DataSource.toDataSource(context, uri),
      MediaMetadataRetriever.METADATA_KEY_DURATION, "3000")
    val session = StillSession()
    val content = FluidViewerContent.Media(session)
    val file = FluidViewerFile(uri, "tono.mp3", "audio/mpeg", 48_000)
    compose.setContent {
      val opened = rememberFluidViewerFiles(listOf(file), media = { _, _ -> content })
      AudioViewer(opened::content)
    }
    waitFor("la durata letta dal file") { words("−0:03") > 0 }
    assertEquals(0, words("—"))
    assertEquals(null, session.durationMillis)
    assertEquals(false, session.playing)
  }
}
