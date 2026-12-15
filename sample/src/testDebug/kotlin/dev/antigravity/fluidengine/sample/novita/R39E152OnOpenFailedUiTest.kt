package dev.antigravity.fluidengine.sample.novita

import android.content.ActivityNotFoundException
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidLicense
import dev.antigravity.fluidengine.ui.fluid.FluidLicenseDetails
import dev.antigravity.fluidengine.ui.fluid.FluidLicenseGroup
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSafeUriOpener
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
import org.robolectric.shadows.ShadowToast

/**
 * R39 · E-152 · `onOpenFailed`: l'app dice a modo suo che il collegamento non si apre, e l'engine tace.
 *
 * Il gestore dei collegamenti rifiuta tutto (come un telefono senza browser). Con `onOpenFailed`, in coda a
 * `fluidLicensesSection`, `FluidLicenseGroup` e `FluidLicenseDetails`, la funzione dell'app riceve l'indirizzo che non si è
 * aperto, l'eccezione non esce e l'engine non mostra né il `Toast` né la card. Un collegamento che si apre non chiama niente.
 * In più `rememberFluidSafeUriOpener` con le parole proprie, e senza l'host degli avvisi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
class R39E152OnOpenFailedUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    Locale.setDefault(Locale.ITALY)
    ShadowToast.reset()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private val attempts = mutableListOf<String>()
  private val failures = mutableListOf<String>()

  private val refusing = object : UriHandler {
    override fun openUri(uri: String) {
      attempts += uri
      throw IllegalArgumentException("Can't open $uri.", ActivityNotFoundException("No Activity found to handle Intent"))
    }
  }

  private val accepting = object : UriHandler {
    override fun openUri(uri: String) {
      attempts += uri
    }
  }

  private val sourced = FluidLicense(
    name = "Programma Tre", author = "Autori Tre", licence = "GPL-3.0", url = "git@example.org:tre/licenza.git",
    role = "Fa la prima cosa.", sourceUrl = "git@example.org:tre/sorgenti.git",
  )
  private val plain = FluidLicense(
    name = "Libreria Libera", author = "Autori Liberi", licence = "MIT License", url = "git@example.org:libera.git",
    role = "Fa la seconda cosa.",
  )

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun show(handler: UriHandler = refusing, content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalUriHandler provides handler) { content() }
      }
    }
    advance(600)
  }

  private fun assertSilent() {
    assertEquals("l'engine tace: nessun Toast", 0, ShadowToast.shownToastCount())
  }

  @Test fun `la riga della licenza chiama onOpenFailed con l'indirizzo e l'engine tace`() {
    show { FluidLicenseGroup(licences = listOf(sourced, plain), onOpenFailed = { failures += it }) }
    compose.onNodeWithText("Libreria Libera").performClick()
    assertEquals(listOf(plain.url), attempts)
    assertEquals(listOf(plain.url), failures)
    assertSilent()
  }

  @Test fun `Sorgenti nel gruppo chiama onOpenFailed con l'indirizzo dei sorgenti`() {
    show { FluidLicenseGroup(licences = listOf(sourced), onOpenFailed = { failures += it }) }
    compose.onNodeWithText("Sorgenti").performClick()
    assertEquals(listOf(sourced.sourceUrl), failures)
    assertSilent()
  }

  @Test fun `la sezione in una LazyColumn passa onOpenFailed alla riga e a Sorgenti`() {
    show {
      LazyColumn {
        fluidLicensesSection(title = "Licenze", footnote = null, licences = listOf(sourced), onOpenFailed = { failures += it })
      }
    }
    compose.onNodeWithText("Programma Tre").performClick()
    compose.onNodeWithText("Sorgenti").performClick()
    assertEquals(listOf(sourced.url, sourced.sourceUrl), failures)
    assertSilent()
  }

  @Test fun `la lista lunga passa onOpenFailed a Sorgenti`() {
    show { FluidLicenseDetails(licences = listOf(sourced), onOpenFailed = { failures += it }) }
    compose.onNodeWithText("Sorgenti").performClick()
    assertEquals(listOf(sourced.sourceUrl), failures)
    assertSilent()
  }

  @Test fun `un collegamento che si apre non chiama onOpenFailed e non dice niente`() {
    show(accepting) { FluidLicenseGroup(licences = listOf(sourced, plain), onOpenFailed = { failures += it }) }
    compose.onNodeWithText("Libreria Libera").performClick()
    compose.onNodeWithText("Sorgenti").performClick()
    assertEquals(listOf(plain.url, sourced.sourceUrl), attempts)
    assertTrue(failures.isEmpty())
    assertSilent()
  }

  @Test fun `onOpenFailed cambiata fra due ricomposizioni, vale l'ultima, non quella del primo disegno`() {
    var which by mutableStateOf("prima")
    show {
      val current = which
      FluidLicenseGroup(licences = listOf(plain), onOpenFailed = { failures += "$current:$it" })
    }
    compose.onNodeWithText("Libreria Libera").performClick()
    which = "dopo"
    advance(100)
    compose.onNodeWithText("Libreria Libera").performClick()
    assertEquals(listOf("prima:${plain.url}", "dopo:${plain.url}"), failures)
  }

  // --- rememberFluidSafeUriOpener -------------------------------------------------------------------------------------

  @Test fun `con le parole proprie il Toast dice quelle`() {
    show { SafeButton(noAppText = "Niente da aprire qui") }
    compose.onNodeWithText("Apri").performClick()
    assertEquals(listOf("git@example.org:x.git"), attempts)
    assertEquals("Niente da aprire qui", ShadowToast.getTextOfLatestToast())
  }

  @Composable private fun SafeButton(noAppText: String? = null, useNotificationHost: Boolean = true) {
    val open = rememberFluidSafeUriOpener(noAppText = noAppText, useNotificationHost = useNotificationHost)
    FluidButton(text = "Apri", onClick = { open("git@example.org:x.git") })
  }

  @Test fun `senza l'host degli avvisi del tutto, anche con useNotificationHost vero, e' un Toast`() {
    show { SafeButton() }
    compose.onNodeWithText("Apri").performClick()
    assertEquals("Nessuna app apre questo collegamento", ShadowToast.getTextOfLatestToast())
    assertEquals(1, ShadowToast.shownToastCount())
  }

  @Test fun `useNotificationHost falso, un Toast anche se la pagina ha l'host, e nessuna card`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val notices = rememberFluidNotificationHostState()
        CompositionLocalProvider(LocalUriHandler provides refusing, LocalFluidNotificationHostState provides notices) {
          Box(Modifier.fillMaxSize()) {
            SafeButton(useNotificationHost = false)
            FluidNotificationHost(notices)
          }
        }
      }
    }
    advance(600)
    compose.onNodeWithText("Apri").performClick()
    advance(900)
    assertEquals("Nessuna app apre questo collegamento", ShadowToast.getTextOfLatestToast())
    compose.onNodeWithText("Nessuna app apre questo collegamento").assertDoesNotExist()
  }

  @Test fun `con l'host la card compare e un secondo tocco mentre e' in scena non ne accoda un'altra`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val notices = rememberFluidNotificationHostState()
        CompositionLocalProvider(LocalUriHandler provides refusing, LocalFluidNotificationHostState provides notices) {
          Box(Modifier.fillMaxSize()) {
            // il tasto in basso: la card dell'avviso sta in alto e non deve coprirlo al secondo tocco
            Box(Modifier.align(Alignment.BottomCenter)) { SafeButton() }
            FluidNotificationHost(notices)
          }
        }
      }
    }
    advance(600)
    compose.onNodeWithText("Apri").performClick()
    advance(900)
    compose.onNodeWithText("Nessuna app apre questo collegamento").assertExists()
    compose.onNodeWithText("Apri").performClick()
    advance(900)
    assertEquals(2, attempts.size)
    assertEquals(0, ShadowToast.shownToastCount())
    compose.onNodeWithText("Nessuna app apre questo collegamento").assertExists()
  }
}
