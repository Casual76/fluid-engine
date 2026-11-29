package dev.antigravity.fluidengine.viewer.pdf

import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * F8.31 · Il visore vero col PDF vero sul dispositivo: PDFium nel processo isolato dietro il preset delle pagine. La prima
 * pagina arriva, i collegamenti sono bersagli, la presa lunga su «gatto» seleziona la parola e «Copia» la copia, il
 * collegamento interno porta a pagina 3; un PDF con la password chiede la password, dice l'errore e si apre con quella
 * giusta. Con `-e mostra 1` si ferma qualche secondo a ogni passo (per guardarlo e fotografarlo); senza, è una prova.
 */
@RunWith(AndroidJUnit4::class)
class FluidPdfViewerDeviceUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
  private val show = InstrumentationRegistry.getArguments().getString("mostra") == "1"

  private fun asset(name: String): File {
    val out = File(context.filesDir, "f831-ui/$name")
    out.parentFile!!.mkdirs()
    InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { input -> out.outputStream().use { input.copyTo(it) } }
    return out
  }

  private fun pause(step: String) {
    Log.i("F8.31", "MOSTRA $step")
    if (show) Thread.sleep(12_000)
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    compose.waitUntil(20_000) { condition() }
    Log.i("F8.31", "arrivato: $what")
  }

  private fun described(text: String) = compose.onAllNodesWithContentDescription(text).fetchSemanticsNodes()
  private fun texts(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes()

  private fun showPdf(file: File, password: String? = null): FluidPdfDocument {
    // Sull'emulatore del portatile (grafica via software) con le pagine nella memoria grafica l'emulatore è caduto due volte
    // su due il 29/11/2026, in memoria normale ha retto: qui si disegnano in memoria normale (`-e grafica 1` per l'altra
    // strada). Sul telefono vero decide la fascia del dispositivo (F8.18b), come per il PDF di serie.
    if (InstrumentationRegistry.getArguments().getString("grafica") != "1") {
      dev.antigravity.fluidengine.viewer.FluidPdfPageSource.hardwareDisplay = false
    }
    val document = runBlocking { FluidPdfDocument.open(context, file, password) }
    compose.setContent {
      FluidTheme(EngineSettings()) {
        FluidViewerInfoProvider({ FluidViewerInfo(FluidFileInfo(file.name, "application/pdf", file.length())) }) {
          FluidFileViewer(count = 1, onBack = {}, content = { FluidViewerContent.Pages(document) }, modifier = Modifier.fillMaxSize())
        }
      }
    }
    return document
  }

  @Test
  fun theRealViewerShowsTextLinksAndSelection() {
    showPdf(asset("completo.pdf")).use {
      waitFor("la prima pagina") { described("Pagina 1 di 5").isNotEmpty() }
      waitFor("i collegamenti") { described("Vai a pagina 3").isNotEmpty() && described("Collegamento: esempio.it").isNotEmpty() }
      pause("pagina 1 coi collegamenti")
      val textNode = SemanticsMatcher("testo della pagina") { n ->
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.contains("Il gatto dorme") }
      }
      waitFor("il testo della pagina") { compose.onAllNodes(textNode).fetchSemanticsNodes().isNotEmpty() }
      val layout = runBlocking { it.pageText(0) }
      val g = layout.text.indexOf("gatto")
      val box = checkNotNull(layout.box(g + 2))
      compose.onAllNodes(textNode)[0].performTouchInput { longClick(Offset(width * box.center.x, height * box.center.y)) }
      waitFor("il menu della selezione") { texts("Copia").any { SemanticsActions.OnClick in it.config } }
      pause("selezione di «gatto» col menu")
      compose.onAllNodesWithText("Copia").fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }.let { node ->
        compose.onNode(SemanticsMatcher("Copia") { it.id == node.id }).performClick()
      }
      // «Copia» chiude la selezione. Gli appunti, da Android 10, li legge solo l'app col fuoco (e da Android 13 il sistema
      // mostra la sua anteprima della copia): dal filo della prova spesso non si leggono. Si confrontano quando si leggono;
      // la copia vera è provata sulla JVM (PdfPagesPresetUiTest).
      waitFor("la selezione chiusa dopo «Copia»") { texts("Copia").none { SemanticsActions.OnClick in it.config } }
      var clip: String? = null
      compose.runOnUiThread {
        clip = compose.activity.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
      }
      Log.i("F8.31", "copiato: $clip")
      if (clip != null) assertEquals("gatto", clip)
      compose.onAllNodesWithContentDescription("Vai a pagina 3")[0].performClick()
      waitFor("la pagina 3") {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)).fetchSemanticsNodes()
          .any { n -> n.config.getOrNull(SemanticsProperties.StateDescription) == "Pagina 3 di 5" }
      }
      pause("pagina 3 dal collegamento, col modulo e l'annotazione sopra")
    }
  }

  @Test
  fun theRealViewerAsksForThePassword() {
    showPdf(asset("password.pdf")).use { document ->
      waitFor("la richiesta della password") { texts("Documento protetto").isNotEmpty() }
      pause("richiesta della password")
      compose.onNode(hasSetTextAction()).performTextInput("sbagliata")
      compose.onAllNodesWithText("Apri").fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }.let { node ->
        compose.onNode(SemanticsMatcher("Apri") { it.id == node.id }).performClick()
      }
      waitFor("l'errore") { texts("Password non corretta. Riprova.").isNotEmpty() }
      pause("password sbagliata")
      compose.onNode(hasSetTextAction()).performTextInput("segreta")
      compose.onAllNodesWithText("Apri").fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }.let { node ->
        compose.onNode(SemanticsMatcher("Apri") { it.id == node.id }).performClick()
      }
      waitFor("le pagine") { described("Pagina 1 di 2").isNotEmpty() }
      assertEquals(false, document.locked)
      pause("aperto con la password giusta")
    }
  }
}
