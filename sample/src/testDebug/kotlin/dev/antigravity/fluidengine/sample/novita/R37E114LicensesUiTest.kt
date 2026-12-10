package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidLicense
import dev.antigravity.fluidengine.ui.fluid.FluidLicenseDetails
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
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

/**
 * R37 · E-114 (Pampa Archive) · Le licenze nell'albero vero: una pagina con **due sezioni nella stessa `LazyColumn`**
 * (due programmi, GPL-3.0 e GPL-2.0-only) e il link «Sorgenti» accanto a quello della licenza.
 *
 * Le chiavi delle voci erano fisse (`fluid-licences-header`, `-body`, `-footnote`): la seconda sezione faceva cadere la
 * lista con «Key … was already used». Ora `fluidLicensesSection(key = …)` le distingue.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
class R37E114LicensesUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    Locale.setDefault(Locale.ITALY)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private val opened = mutableListOf<String>()
  private val recorder = object : UriHandler {
    override fun openUri(uri: String) {
      opened += uri
    }
  }

  private val sevenZip = FluidLicense(
    name = "Programma Tre", author = "Autori Tre", licence = "GPL-3.0", url = "https://example.org/tre/licenza",
    role = "Fa la prima cosa.", sourceUrl = "https://example.org/tre/sorgenti",
  )
  private val twoOnly = FluidLicense(
    name = "Programma Due", author = "Autori Due", licence = "GPL-2.0-only", url = "https://example.org/due/licenza",
    role = "Fa la seconda cosa.", sourceUrl = "https://example.org/due/sorgenti",
  )
  private val noSource = FluidLicense(
    name = "Libreria Libera", author = "Autori Liberi", licence = "MIT License", url = "https://example.org/libera",
    role = "Fa la terza cosa.",
  )

  /** `FluidSectionHeader` scrive il titolo in maiuscolo. */
  private fun header(title: String) = title.uppercase(Locale.ITALY)

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun show(labels: FluidLabels? = null, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Provide(labels) { LazyColumn(content = content) }
      }
    }
    advance(600)
  }

  @Composable private fun Provide(labels: FluidLabels?, content: @Composable () -> Unit) {
    if (labels == null) {
      CompositionLocalProvider(LocalUriHandler provides recorder) { content() }
    } else {
      CompositionLocalProvider(LocalUriHandler provides recorder, LocalFluidLabels provides labels) { content() }
    }
  }

  // --- Le sezioni -------------------------------------------------------------------------------------------------

  @Test fun `due sezioni con chiavi diverse nella stessa lista non cadono, e si vedono tutte e due`() {
    show {
      fluidLicensesSection(key = "archive-gpl3", title = "Programmi GPL-3.0", footnote = null, licences = listOf(sevenZip))
      fluidLicensesSection(key = "archive-gpl2", title = "Programmi GPL-2.0", footnote = "Nota della seconda sezione.",
        licences = listOf(twoOnly))
    }
    compose.onNodeWithText(header("Programmi GPL-3.0")).assertExists()
    compose.onNodeWithText(header("Programmi GPL-2.0")).assertExists()
    compose.onNodeWithText("Programma Tre").assertExists()
    compose.onNodeWithText("Programma Due").assertExists()
    compose.onNodeWithText("Nota della seconda sezione.").assertExists()
  }

  @Test fun `una sezione con le chiavi di serie e una con la sua stanno insieme`() {
    show {
      fluidLicensesSection(title = "Crediti dell'engine", footnote = null, licences = listOf(noSource))
      fluidLicensesSection(key = "archive-programmi", title = "Programmi di Archive", footnote = null, licences = listOf(twoOnly))
    }
    compose.onNodeWithText(header("Crediti dell'engine")).assertExists()
    compose.onNodeWithText(header("Programmi di Archive")).assertExists()
  }

  // --- Il link ai sorgenti ----------------------------------------------------------------------------------------

  @Test fun `con sourceUrl compare il link Sorgenti e apre i sorgenti, senza toccare quello della licenza`() {
    show { fluidLicensesSection(title = "Licenze", footnote = null, licences = listOf(sevenZip, noSource)) }
    // Una voce con i sorgenti: un link. L'altra, senza: nessuno.
    assertEquals(1, compose.onAllNodesWithText("Sorgenti").fetchSemanticsNodes().size)
    compose.onNodeWithText("Sorgenti").performClick()
    assertEquals(listOf("https://example.org/tre/sorgenti"), opened)
    // Il tocco sulla riga apre il link della licenza, come prima.
    compose.onNodeWithText("Programma Tre").performClick()
    assertEquals(listOf("https://example.org/tre/sorgenti", "https://example.org/tre/licenza"), opened)
  }

  @Test fun `senza sourceUrl la riga non ha il link, e il suo tocco apre il link di prima`() {
    show { fluidLicensesSection(title = "Licenze", footnote = null, licences = listOf(noSource)) }
    assertTrue(compose.onAllNodesWithText("Sorgenti").fetchSemanticsNodes().isEmpty())
    compose.onNodeWithText("Libreria Libera").performClick()
    assertEquals(listOf("https://example.org/libera"), opened)
  }

  @Test fun `due programmi, due link, ognuno apre i suoi sorgenti`() {
    show {
      fluidLicensesSection(key = "programmi", title = "Programmi", footnote = null, licences = listOf(sevenZip, twoOnly))
    }
    val links = compose.onAllNodesWithText("Sorgenti")
    assertEquals(2, links.fetchSemanticsNodes().size)
    links[1].performClick()
    links[0].performClick()
    assertEquals(listOf("https://example.org/due/sorgenti", "https://example.org/tre/sorgenti"), opened)
  }

  @Test fun `la parola del link segue le parole dell'engine, in inglese Source code`() {
    show(labels = FluidLabels.english()) {
      fluidLicensesSection(title = "Licenses", footnote = null, licences = listOf(sevenZip))
    }
    assertEquals(1, compose.onAllNodesWithText("Source code").fetchSemanticsNodes().size)
    assertTrue(compose.onAllNodesWithText("Sorgenti").fetchSemanticsNodes().isEmpty())
  }

  @Test fun `la forma lunga scrive i sorgenti sotto l'autore e li apre`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Provide(null) { FluidLicenseDetails(listOf(sevenZip, noSource)) }
      }
    }
    advance(600)
    assertEquals(1, compose.onAllNodesWithText("Sorgenti").fetchSemanticsNodes().size)
    compose.onNodeWithText("Sorgenti").performClick()
    assertEquals(listOf("https://example.org/tre/sorgenti"), opened)
  }

  @Test fun `le licenze dell'engine di serie non hanno il link`() {
    show { fluidLicensesSection() }
    assertTrue(compose.onAllNodesWithText("Sorgenti").fetchSemanticsNodes().isEmpty())
  }
}
