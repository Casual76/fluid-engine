package dev.antigravity.fluidengine.viewer.data

import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * R5 · C1 (`review/R5/w2`): l'allegato di una mail aperto nel foglio del visore.
 *
 * - W2-S2 e Opus 3 · in alto a destra c'è condividi, e apre il foglio di condivisione dell'engine col file dell'allegato
 *   (il suo nome, non quello della copia in cache) e «Apri nell'app predefinita». Prima il foglio aveva solo la X e il nome.
 * - W2-S3 e Opus 5 · l'allegato aperto resta aperto quando Android rifà l'attività (una rotazione in un'app senza
 *   `configChanges`, il tema, «Non conservare attività»). Prima il foglio spariva e restava la mail.
 * - Opus 9 · TalkBack chiama il foglio col nome del file (senza estensione, come il titolo), non «File».
 *
 * La mail la apre l'app coi file del visore (`rememberFluidViewerFiles`), come deve: dopo la ricreazione la riapre lei.
 * La ricreazione è quella vera (`ActivityScenario.recreate()`), come in `F8p27bShareRecreateTest`: con
 * `ActivityController.recreate()` di Robolectric lo stato salvato della pagina non tornava.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h891dp-mdpi")
class R5c1MailAttachmentTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var mail: File

  @Before fun start() {
    val context = RuntimeEnvironment.getApplication()
    val dir = File(context.cacheDir, "r5-c1").apply { mkdirs() }
    mail = File(dir, "messaggio.eml")
    requireNotNull(javaClass.classLoader!!.getResourceAsStream("data/messaggio.eml")).use { input ->
      mail.outputStream().use { input.copyTo(it) }
    }
    // Sul JVM di Windows il FileProvider vero non trova le sue radici: un Uri finto per ogni copia del foglio.
    FluidShareFiles.overrideUrisForTesting { file ->
      Uri.parse("content://dev.antigravity.fluidengine.prova/copia/${file.parentFile!!.name}/${Uri.encode(file.name)}")
    }
  }

  @After fun stop() {
    FluidShareFiles.overrideUrisForTesting(null)
  }

  private fun show() {
    compose.setContent(content)
  }

  /** Il telefono gira in un'app senza `configChanges`: l'attività si rifà col suo stato salvato. */
  private fun recreate() {
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
  }

  private var dark by mutableStateOf(false)

  private val content: @Composable () -> Unit = {
    FluidTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)) {
      val files = rememberFluidViewerFiles(remember {
        listOf(FluidViewerFile(Uri.fromFile(mail), mail.name, "message/rfc822", mail.length()))
      })
      FluidViewerInfoProvider({ i -> files.document(i)?.let { fluidDataViewerInfo(it) } }) {
        FluidFileViewer(files.count, content = files::content, onBack = {})
      }
    }
  }

  /** Una cattura della finestra (PixelCopy) in `build/reports/r5-c1`: «prima» dalla prova rossa, «dopo» dalla verde. */
  private fun capture(name: String) {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    try {
      var status = PixelCopy.ERROR_UNKNOWN
      compose.runOnIdle {
        PixelCopy.request(window, android.graphics.Rect(0, 0, view.width, view.height), bitmap, { status = it },
          Handler(Looper.getMainLooper()))
      }
      shadowOf(Looper.getMainLooper()).idle()
      if (status == PixelCopy.SUCCESS) {
        val file = File("build/reports/r5-c1", "$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
    } finally {
      bitmap.recycle()
    }
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  private fun texts(): String = nodes(SemanticsMatcher("ogni nodo") { true }).mapNotNull {
    it.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { t -> t.text }
      ?: it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
      ?: it.config.getOrNull(SemanticsProperties.PaneTitle)?.let { p -> "[riquadro $p]" }
  }.joinToString(" | ")

  private fun waitFor(what: String, millis: Long = 10_000, condition: () -> Boolean) {
    val ok = runCatching { compose.waitUntil(millis) { condition() } }.isSuccess
    assertTrue("non arriva: $what (${texts()})", ok)
  }

  private fun tap(node: SemanticsNode) {
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    settle()
  }

  private fun clickable(matcher: SemanticsMatcher): SemanticsNode? =
    compose.onAllNodes(matcher and hasClickAction()).fetchSemanticsNodes().firstOrNull()

  /** Il foglio del visore con l'allegato: prima di R5 si chiamava «File», ora col nome del file. */
  private val attachmentSheet = SemanticsMatcher("il foglio dell'allegato") {
    it.config.getOrNull(SemanticsProperties.PaneTitle) in setOf("File", "riepilogo spese €")
  }
  private val shareSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Condividi")

  private fun attachmentOpen() =
    nodes(hasText("riepilogo spese €", substring = true) and hasAnyAncestor(attachmentSheet)).isNotEmpty()

  /** Dalla mail, «•••» → «Allegati» → il CSV: si apre nel foglio del visore. */
  private fun openCsv() {
    waitFor("«•••» della mail") { clickable(hasContentDescription("Altro")) != null }
    tap(clickable(hasContentDescription("Altro"))!!)
    waitFor("la voce «Allegati»") { clickable(hasText("Allegati")) != null }
    tap(clickable(hasText("Allegati"))!!)
    val inAttachments = hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Allegati"))
    waitFor("il foglio degli allegati") { clickable(hasText("riepilogo spese €.csv", substring = true) and inAttachments) != null }
    tap(clickable(hasText("riepilogo spese €.csv", substring = true) and inAttachments)!!)
    waitFor("l'allegato aperto nel foglio") { attachmentOpen() }
  }

  @Test fun `W2-S2 · l'allegato della mail ha condividi in alto a destra, col suo nome e Apri nell'app predefinita`() {
    show()
    settle()
    openCsv()
    val share = hasContentDescription("Condividi") and hasAnyAncestor(attachmentSheet)
    waitFor("condividi nel foglio dell'allegato") { clickable(share) != null }
    tap(clickable(share)!!)
    waitFor("il foglio di condivisione") { nodes(shareSheet).isNotEmpty() }
    waitFor("col nome dell'allegato, non della copia in cache") {
      nodes(hasText("riepilogo spese €.csv") and hasAnyAncestor(shareSheet)).isNotEmpty()
    }
    waitFor("con «Apri nell'app predefinita»") {
      nodes(hasText("Apri nell'app predefinita") and hasAnyAncestor(shareSheet)).isNotEmpty()
    }
  }

  @Test fun `W2-S3 · l'allegato aperto resta aperto quando Android rifà l'attività`() {
    show()
    settle()
    openCsv()

    recreate()
    settle()

    runCatching { compose.waitUntil(4_000) { attachmentOpen() } }
    capture("mail-dopo-la-ricreazione")
    waitFor("dopo la ricreazione l'allegato è ancora aperto nel foglio") { attachmentOpen() }
  }

  @Test fun `catture del foglio dell'allegato in chiaro e in scuro`() {
    show()
    settle()
    openCsv()
    capture("mail-allegato-chiaro")
    compose.runOnUiThread { dark = true }
    settle()
    runCatching { compose.waitUntil(2_000) { false } }
    capture("mail-allegato-scuro")
  }

  @Test fun `il CSV di un foglio dice 1 foglio al singolare`() {
    // Visto nelle catture di C1: sotto il nome «1 fogli» (e «1 righe» sotto un testo di una riga), come «1 pagine» prima di R4.
    show()
    openCsv()
    waitFor("«1 foglio» sotto il nome") { nodes(hasText("1 foglio") and hasAnyAncestor(attachmentSheet)).isNotEmpty() }
    // E TalkBack non dice «foglio 1 di 1» della griglia (sulla base: «riepilogo spese €.csv, foglio 1 di 1»).
    assertTrue("la griglia senza «foglio 1 di 1»: ${texts()}",
      nodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "riepilogo spese €.csv")).isNotEmpty())
  }

  @Test fun `Opus 9 · TalkBack chiama il foglio dell'allegato col nome del file`() {
    show()
    settle()
    openCsv()
    waitFor("il riquadro col nome del file") {
      nodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "riepilogo spese €")).isNotEmpty()
    }
    assertTrue("nessun riquadro «File»: ${texts()}",
      nodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "File")).isEmpty())
  }
}
