package dev.antigravity.fluidengine.sample.r4

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidFirstUseKeys
import dev.antigravity.fluidengine.foundation.FluidFirstUseMemory
import dev.antigravity.fluidengine.revisions.FluidVersion
import dev.antigravity.fluidengine.revisions.FluidVersionChoice
import dev.antigravity.fluidengine.revisions.FluidVersionChoiceSheet
import dev.antigravity.fluidengine.revisions.FluidVersionChoiceTags
import dev.antigravity.fluidengine.revisions.FluidVersionDecision
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomePage
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeSheet
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidFirstUseMemory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidWelcomeState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · pacchetto C di Muse, prima meta' (`review/R4/smistamento-muse-b.md`, n. 24 e 25): lo stato che si perdeva quando
 * l'attivita' si ricrea (una rotazione, il tema scuro, la finestra divisa). La galleria dichiara `configChanges` e non lo
 * vedeva; qui la ricreazione la fa `StateRestorationTester`, come in un'app normale.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-xhdpi")
class R4MuseStatoGestiUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  @Composable
  private fun Hosted(memory: FluidFirstUseMemory = remember { FluidFirstUseMemory.inMemory() }, content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalFluidFirstUseMemory provides memory) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

  // --- 24 · il benvenuto ------------------------------------------------------------------------------------------

  private val pages = listOf(
    FluidWelcomePage("Benvenuto in Note"),
    FluidWelcomePage("Le note su tutti i dispositivi"),
    FluidWelcomePage("Tutto resta sul telefono"),
  )

  @Test fun ilBenvenutoApertoResisteAllaRicreazioneEChiusoNonTorna() {
    val memory = FluidFirstUseMemory.inMemory()
    lateinit var state: FluidWelcomeState
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted(memory) {
        state = rememberFluidWelcomeState("1.0.0", hasNews = false, freshInstall = true)
        FluidWelcomeSheet(state.isShowing, state::dismiss, pages)
      }
    }
    settle()
    assertTrue(state.isShowing)
    assertEquals("la versione e' gia' segnata vista", "1.0.0", runBlocking { memory.read(FluidFirstUseKeys.welcomeSeen()) })
    // Al passo 2 di 3.
    compose.onNodeWithText("Continua").performClick()
    settle()
    assertTrue(shows("Le note su tutti i dispositivi"))

    restore.emulateSavedInstanceStateRestore()
    settle()
    // Prima: la lettura trovava «gia' visto» e il foglio spariva per sempre, senza che l'utente l'avesse chiuso.
    assertTrue("dopo la ricreazione il benvenuto e' ancora in scena", state.isShowing)
    // F8.29: l'host dei modali tiene lo stato salvato dentro il foglio, e il benvenuto resta al passo a cui era.
    assertTrue("il foglio resta al passo 2 di 3", shows("Le note su tutti i dispositivi"))

    // Chiuso, non torna: ne' con un'altra ricreazione, ne' alla prossima apertura.
    compose.runOnIdle { state.dismiss() }
    settle()
    restore.emulateSavedInstanceStateRestore()
    settle()
    assertFalse("chiuso, il benvenuto non torna dopo una ricreazione", state.isShowing)
    assertTrue(state.isDecided)
  }

  // --- 25 · la scelta delle versioni ------------------------------------------------------------------------------

  private val now = java.time.ZonedDateTime.now(ZoneId.of("Europe/Rome")).withHour(12).withMinute(30).toInstant().toEpochMilli()
  private val mine = FluidVersion("rev-a", "Questo telefono", now - 60_000, "Ritrovo alle 7:45 in stazione.", current = true)
  private val theirs = FluidVersion("rev-b", "Tablet di Alessio", now - 120_000, "Ritrovo alle 8:30 al parcheggio.")

  private fun toggled(id: String) =
    compose.onNodeWithTag(FluidVersionChoiceTags.card(id)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState)

  private fun keepEnabled() =
    compose.onNodeWithTag(FluidVersionChoiceTags.Keep).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Disabled) == null

  @Test fun laSceltaDelleVersioniEIlBloccoDelDoppioToccoResistonoAllaRicreazione() {
    // L'app tiene il confronto in un ViewModel: dopo la ricreazione il foglio si riapre sullo stesso.
    var choice by mutableStateOf<FluidVersionChoice?>(null)
    val decisions = ArrayList<FluidVersionDecision>()
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        FluidVersionChoiceSheet(
          choice = choice,
          onDecision = { decisions += it },
          onDismissRequest = {},
          zone = ZoneId.of("Europe/Rome"),
          locale = Locale.ITALY,
        )
      }
    }
    settle()
    compose.runOnIdle { choice = FluidVersionChoice("Gita a Firenze", listOf(mine, theirs), key = "gita/testo") }
    settle()
    compose.onNodeWithTag(FluidVersionChoiceTags.card("rev-b")).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    assertEquals(ToggleableState.On, toggled("rev-b"))

    restore.emulateSavedInstanceStateRestore()
    settle()
    assertEquals("la versione scelta resta scelta", ToggleableState.On, toggled("rev-b"))
    assertEquals(ToggleableState.Off, toggled("rev-a"))
    assertTrue(keepEnabled())

    // «Tieni», poi l'app sta ancora salvando e il telefono gira: il tasto resta spento, una seconda decisione non parte.
    compose.onNodeWithTag(FluidVersionChoiceTags.Keep).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    assertEquals(1, decisions.size)
    assertEquals(listOf("rev-b"), decisions.single().keep)
    restore.emulateSavedInstanceStateRestore()
    settle()
    assertEquals(ToggleableState.On, toggled("rev-b"))
    assertFalse("dopo la ricreazione «Tieni» resta spento finche' l'app salva", keepEnabled())
    assertEquals(1, decisions.size)

    // L'app chiude il foglio e piu' tardi lo riapre sullo stesso confronto: si riparte da zero, come prima.
    compose.runOnIdle { choice = null }
    settle()
    compose.runOnIdle { choice = FluidVersionChoice("Gita a Firenze", listOf(mine, theirs), key = "gita/testo") }
    settle()
    assertEquals("una nuova apertura non porta la scelta di prima", ToggleableState.Off, toggled("rev-b"))
    compose.onNodeWithTag(FluidVersionChoiceTags.card("rev-a")).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    assertTrue(keepEnabled())
    compose.onNodeWithTag(FluidVersionChoiceTags.Keep).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    assertEquals(2, decisions.size)
    assertEquals(listOf("rev-a"), decisions.last().keep)
  }
}
