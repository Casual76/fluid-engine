package dev.antigravity.fluidengine.viewer.data

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · E-140 di Pampa Archive (bassa) · **Mail senza copie.** Con `FluidViewerOptions(innerFiles = false)` la mail mostra
 * il corpo e l'elenco degli allegati, ma un allegato non si apre (la sua riga non si tocca) e nessuna copia finisce in
 * `cache/fluid-viewer-data`. Di serie la riga si tocca, come prima. La mail è quella sintetica delle prove (`data/messaggio.eml`).
 *
 * Rossa sulla base `cf4862a0` per compilazione (`innerFiles` non c'era).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h891dp-mdpi")
class R38E140MailTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun mail(): File {
    val context = RuntimeEnvironment.getApplication()
    val dir = File(context.cacheDir, "r38-e140").apply { mkdirs() }
    return File(dir, "messaggio.eml").apply {
      requireNotNull(this@R38E140MailTest.javaClass.classLoader!!.getResourceAsStream("data/messaggio.eml")).use { input -> outputStream().use { input.copyTo(it) } }
    }
  }

  private fun show(options: FluidViewerOptions) {
    val file = mail()
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val files = rememberFluidViewerFiles(remember { listOf(FluidViewerFile(Uri.fromFile(file), file.name, "message/rfc822", file.length())) },
          options = options)
        FluidFileViewer(files.count, content = files::content, onBack = {})
      }
    }
    compose.waitUntil(15_000) {
      compose.onAllNodes(hasText("preventivo.pdf", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun attachmentTappable(): Boolean =
    compose.onAllNodes(hasText("preventivo.pdf", substring = true) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()

  private fun copies(): List<String> = File(RuntimeEnvironment.getApplication().cacheDir, "fluid-viewer-data").listFiles()
    ?.filter { it.name.startsWith("allegato-") }?.map { it.name }.orEmpty()

  @Test fun `di serie la riga dell'allegato si tocca`() {
    show(FluidViewerOptions())
    assertTrue(attachmentTappable())
  }

  @Test fun `senza i file dentro i file l'allegato resta nell'elenco ma non si apre, e niente copie`() {
    show(FluidViewerOptions(innerFiles = false))
    assertTrue("l'allegato è nell'elenco", compose.onAllNodes(hasText("preventivo.pdf", substring = true), useUnmergedTree = true)
      .fetchSemanticsNodes().isNotEmpty())
    assertTrue("ma la riga non si tocca", !attachmentTappable())
    assertTrue("nessuna copia in cache: ${copies()}", copies().isEmpty())
  }
}
