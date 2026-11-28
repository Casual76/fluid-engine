package dev.antigravity.fluidengine.sample.r4

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsDataPage
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsTags
import dev.antigravity.fluidengine.diagnostics.testing.FluidDiagnosticsTesting
import dev.antigravity.fluidengine.files.FluidFileBrowserTags
import dev.antigravity.fluidengine.files.FluidFileRecents
import dev.antigravity.fluidengine.health.FluidHealthAvailability
import dev.antigravity.fluidengine.health.FluidHealthMetric
import dev.antigravity.fluidengine.health.FluidHealthPermission
import dev.antigravity.fluidengine.health.FluidHealthPermissionRows
import dev.antigravity.fluidengine.notify.FluidNotify
import dev.antigravity.fluidengine.notify.FluidNotifyConfig
import dev.antigravity.fluidengine.notify.FluidReminderContent
import dev.antigravity.fluidengine.notify.FluidReminderTime
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHealthPage
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationSettingsPage
import dev.antigravity.fluidengine.ui.fluid.FluidNotifyPageTags
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · ritocchi: le catture «prima» e «dopo» per il rapporto, nel formato del telefono (411 × 891 dp, 1080 × 2340 px
 * come `wm size 1080x2340`, 420 dpi). Scrivono in `sample/build/r4-ritocchi/`. Non asseriscono niente sul disegno.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-420dpi")
class R4RitocchiCatture {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidDiagnosticsTesting.reset()
    FluidNotifyTesting.reset()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidDiagnosticsTesting.reset()
    FluidNotifyTesting.reset()
  }

  private fun capture(name: String) {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnIdle { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    val dir = File("build/r4-ritocchi").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    image.recycle()
  }

  private fun theme(dark: Boolean) = if (dark) "scuro" else "chiaro"

  private fun shoot(name: String, dark: Boolean, settle: Long = 900, content: @Composable () -> Unit) {
    compose.scene(dark, content = content)
    compose.advance(settle)
    capture("$name-${theme(dark)}")
  }

  // --- le notifiche ---------------------------------------------------------------------------------------------------

  private fun notifiche(dark: Boolean) {
    compose.scene(dark) { FluidNotificationSettingsPage(center = R4Center(), onBack = {}) }
    compose.advance(600)
    compose.onNodeWithTag(FluidNotifyPageTags.channel("circolari")).performClick()
    compose.advance(1200)
    capture("notifiche-${theme(dark)}")
  }

  @Test fun notificheChiaro() = notifiche(false)
  @Test fun notificheScuro() = notifiche(true)

  /** La pagina «Le notifiche non arrivano?» dopo un file rovinato e una scrittura dell'app. */
  private fun memoria(dark: Boolean) {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val file = File(app.noBackupFilesDir, "fluid_notify.json")
    file.parentFile!!.mkdirs()
    file.writeText("""{"v":1,"reminders":[{"id":"rotto"}]}""")
    val notify = FluidNotify.install(app, FluidNotifyConfig())
    Thread.sleep(300)
    notify.reminders.schedule("verifica", FluidReminderTime.at(System.currentTimeMillis() + 86_400_000), FluidReminderContent("Verifica"))
    Thread.sleep(300)
    shadowOf(Looper.getMainLooper()).idle()
    shoot("memoria-dopo-una-scrittura", dark) { FluidNotificationHealthPage(center = notify.center, onBack = {}) }
  }

  @Test fun memoriaChiaro() = memoria(false)

  // --- la salute ------------------------------------------------------------------------------------------------------

  private fun salute(dark: Boolean) = shoot("salute", dark) {
    FluidScreen(title = "Salute", onBack = {}) {
      item {
        FluidHealthPermissionRows(
          asked = listOf(FluidHealthPermission.read(FluidHealthMetric.Steps), FluidHealthPermission.read(FluidHealthMetric.Sleep)),
          granted = emptySet(), onRequest = {}, availability = FluidHealthAvailability.NeedsUpdate,
          onOpenHealthConnect = {},
        )
      }
    }
  }

  @Test fun saluteChiaro() = salute(false)
  @Test fun saluteScuro() = salute(true)

  // --- la diagnostica -------------------------------------------------------------------------------------------------

  private fun diagnostica(dark: Boolean) {
    val diagnostics = diagnosticsWith(3)
    compose.scene(dark) { FluidDiagnosticsDataPage(diagnostics, onBack = {}) }
    compose.waitFor("i rapporti") {
      compose.onAllNodes(SemanticsMatcher("un rapporto") {
        it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "" }.startsWith(FluidDiagnosticsTags.record(""))
      }).fetchSemanticsNodes().size == 3
    }
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
    compose.advance(1200)
    capture("diagnostica-${theme(dark)}")
  }

  @Test fun diagnosticaChiaro() = diagnostica(false)
  @Test fun diagnosticaScuro() = diagnostica(true)

  // --- lo sfoglia-file ------------------------------------------------------------------------------------------------

  private fun cerca(dark: Boolean) {
    prepareBrowserLibrary(compose.activity)
    FluidFileRecents.get(compose.activity).clear()
    compose.scene(dark) { R4BrowserScene() }
    compose.waitFor("la pagina Sfoglia") {
      compose.onAllNodes(hasTestTag(FluidFileBrowserTags.location("fluid-glass"))).fetchSemanticsNodes().isNotEmpty()
    }
    compose.onNodeWithTag(FluidFileBrowserTags.location("fluid-glass")).performSemanticsAction(SemanticsActions.OnClick)
    compose.waitFor("il campo della cartella") {
      compose.onAllNodes(hasText("Cerca", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
        compose.onAllNodes(hasTestTag(FluidFileBrowserTags.item("Documenti")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    compose.advance(2000)
    capture("cerca-${theme(dark)}")
  }

  @Test fun cercaChiaro() = cerca(false)

  // --- il PDF ---------------------------------------------------------------------------------------------------------

  private fun pdf(name: String, files: Int, initial: Int, dark: Boolean) = shoot(name, dark, settle = 2000) {
    R4Pdf(files = files, initial = initial)
  }

  @Test fun pdfDaSoloChiaro() = pdf("pdf-solo", 1, 0, false)
  @Test fun pdfDaSoloScuro() = pdf("pdf-solo", 1, 0, true)
  @Test fun pdfRaccoltaChiaro() = pdf("pdf-raccolta", 10, 5, false)
  @Test fun pdfRaccoltaScuro() = pdf("pdf-raccolta", 10, 5, true)

  // --- i file senza pagine --------------------------------------------------------------------------------------------

  private fun file(name: String, kind: R4Kind, dark: Boolean, named: Boolean = true, fontScale: Float? = null) {
    compose.scene(dark, fontScale = fontScale) { R4File(kind, files = 1, named = named) }
    compose.advance(2000)
    capture("$name-${theme(dark)}")
  }

  @Test fun fotoSolaChiaro() = file("foto-sola", R4Kind.Photo, false)
  @Test fun fotoSolaScuro() = file("foto-sola", R4Kind.Photo, true)
  @Test fun archivioSoloChiaro() = file("archivio-solo", R4Kind.Archive, false)
  @Test fun fotoSenzaNomeChiaro() = file("foto-senza-nome", R4Kind.Photo, false, named = false)
  @Test fun fotoCaratteriGrandiChiaro() = file("foto-sola-caratteri-grandi", R4Kind.Photo, false, fontScale = 1.6f)

  // --- le persone -----------------------------------------------------------------------------------------------------

  private fun persone(dark: Boolean) = shoot("condivisi", dark) { R4SharedPage() }

  private fun daAlessio(dark: Boolean) {
    compose.scene(dark) { R4SharedPage() }
    compose.advance(600)
    compose.onNode(hasText("Da Alessio") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
      .performSemanticsAction(SemanticsActions.OnClick)
    compose.advance(1800)
    capture("da-alessio-${theme(dark)}")
  }

  @Test fun condivisiChiaro() = persone(false)
  @Test fun condivisiScuro() = persone(true)
  @Test fun daAlessioChiaro() = daAlessio(false)
  @Test fun daAlessioScuro() = daAlessio(true)
}
