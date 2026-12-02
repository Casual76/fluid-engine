package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidFirstUseKeys
import dev.antigravity.fluidengine.foundation.FluidFirstUseMemory
import dev.antigravity.fluidengine.foundation.FluidWelcomeKind
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeContent
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeFeature
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomePage
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeSeen
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeSheet
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidFirstUseMemory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Lock
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidWelcomeState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.72 (K-09.1 della Fluid Keyboard) · Il benvenuto che non salta i passi: un passo da fare tiene il tasto spento e dice
 * perché, il dito non va oltre, il foglio non si chiude, e con `FluidWelcomeSeen.OnFinish` il benvenuto si segna come
 * visto solo alla fine. Le pagine sono quelle della tastiera, in breve.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-xhdpi")
class F8p72WelcomeStepsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var enabled by mutableStateOf(false)

  private val reason = "Attiva Fluid Keyboard per continuare."

  /** Come la tastiera: le pagine in un `remember`, il passo letto da uno stato dentro `canContinue`. */
  private fun keyboardPages(blockedReason: String? = reason) = listOf(
    FluidWelcomePage(
      "Benvenuto in Fluid Keyboard",
      listOf(FluidWelcomeFeature(FluidIcons.Lock, "Le password restano tue", "Non si imparano e non si mandano.")),
    ),
    FluidWelcomePage(
      "Attiva la tastiera",
      listOf(FluidWelcomeFeature(FluidIcons.Search, "Nelle impostazioni", "Accendi Fluid Keyboard.")),
      canContinue = { enabled },
      blockedReason = blockedReason,
    ),
    FluidWelcomePage("Tutto pronto", actionLabel = "Inizia"),
  )

  @Composable
  private fun Hosted(memory: FluidFirstUseMemory, content: @Composable () -> Unit) {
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

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun stepLabel(text: String) =
    compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text)), useUnmergedTree = true)

  @Test fun ilTastoAspettaIlPassoEDiceIlPerche() {
    var finished = 0
    compose.setContent {
      Hosted(FluidFirstUseMemory.inMemory()) {
        val pages = remember { keyboardPages() }
        FluidWelcomeContent(pages = pages, onFinish = { finished++ }, modifier = Modifier.fillMaxSize())
      }
    }
    settle()
    // Il primo passo non chiede niente: niente frase, il tasto va.
    compose.onNodeWithText(reason).assertDoesNotExist()
    compose.onNodeWithText("Continua").performClick()
    settle()
    compose.onNodeWithText("Attiva la tastiera").assertIsDisplayed()

    // Il passo da fare: tasto spento, la frase sopra, i pallini contano tutti e tre i passi.
    compose.onNodeWithText(reason).assertIsDisplayed()
    compose.onNodeWithText("Continua").assertIsNotEnabled()
    stepLabel("Passo 2 di 3").assertExists()
    // Tre tocchi non bastano più (il difetto di T0.5).
    repeat(3) { compose.onNodeWithText("Continua").performClick() }
    settle()
    compose.onNodeWithText("Attiva la tastiera").assertIsDisplayed()
    compose.onNodeWithText("Tutto pronto").assertDoesNotExist()
    assertEquals(0, finished)
    // Nemmeno col dito.
    compose.onRoot().performTouchInput { swipeLeft() }
    settle()
    compose.onNodeWithText("Attiva la tastiera").assertIsDisplayed()
    compose.onNodeWithText("Tutto pronto").assertDoesNotExist()

    // Fatto il passo (la tastiera torna dalle impostazioni accesa): il tasto si riaccende da solo, la frase va via.
    enabled = true
    settle()
    compose.onNodeWithText(reason).assertDoesNotExist()
    compose.onNodeWithText("Continua").assertIsEnabled().performClick()
    settle()
    compose.onNodeWithText("Tutto pronto").assertIsDisplayed()

    // Il passo torna da fare (spenta di nuovo nelle impostazioni): il foglio torna a quel passo.
    enabled = false
    settle()
    compose.onNodeWithText("Attiva la tastiera").assertIsDisplayed()
    compose.onNodeWithText(reason).assertIsDisplayed()
    // Indietro si sfoglia sempre.
    compose.onRoot().performTouchInput { swipeRight() }
    settle()
    compose.onNodeWithText("Benvenuto in Fluid Keyboard").assertIsDisplayed()
    assertEquals(0, finished)

    enabled = true
    settle()
    compose.onNodeWithText("Continua").performClick()
    settle()
    compose.onNodeWithText("Continua").performClick()
    settle()
    compose.onNodeWithText("Inizia").performClick()
    settle()
    assertEquals(1, finished)
  }

  @Test fun senzaFraseDellAppQuellaDellEngine() {
    compose.setContent {
      Hosted(FluidFirstUseMemory.inMemory()) {
        val pages = remember { keyboardPages(blockedReason = null) }
        FluidWelcomeContent(pages = pages, onFinish = {}, modifier = Modifier.fillMaxSize())
      }
    }
    settle()
    compose.onNodeWithText("Continua").performClick()
    settle()
    compose.onNodeWithText("Completa questo passo per continuare.").assertIsDisplayed()
  }

  @Test fun ilFoglioConUnPassoDaFareNonSiChiudeESiSegnaAllaFine() {
    val memory = FluidFirstUseMemory.inMemory()
    lateinit var state: FluidWelcomeState
    compose.setContent {
      Hosted(memory) {
        state = rememberFluidWelcomeState("1.0.0", freshInstall = true, markSeen = FluidWelcomeSeen.OnFinish)
        val pages = remember { keyboardPages() }
        FluidWelcomeSheet(state.isShowing, state::dismiss, pages)
      }
    }
    settle()
    assertTrue(state.isShowing)
    // Con OnFinish l'apertura non segna niente.
    assertNull(runBlocking { memory.read(FluidFirstUseKeys.welcomeSeen()) })

    // Il foglio è tenuto: il dito non lo tira giù, il back non lo chiude.
    compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.95f) }
    settle()
    assertTrue(state.isShowing)
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
    assertTrue(state.isShowing)
    compose.onNodeWithText("Benvenuto in Fluid Keyboard").assertIsDisplayed()
    assertNull(runBlocking { memory.read(FluidFirstUseKeys.welcomeSeen()) })

    // Fatto il passo, si arriva in fondo: chiuso e segnato adesso.
    compose.onNodeWithText("Continua").performClick()
    settle()
    enabled = true
    settle()
    compose.onNodeWithText("Continua").performClick()
    settle()
    compose.onNodeWithText("Inizia").performClick()
    settle()
    assertFalse(state.isShowing)
    assertEquals("1.0.0", runBlocking { memory.read(FluidFirstUseKeys.welcomeSeen()) })
  }

  @Test fun senzaPassiDaFareIlFoglioSiTiraGiuComePrima() {
    val memory = FluidFirstUseMemory.inMemory()
    enabled = true
    lateinit var state: FluidWelcomeState
    compose.setContent {
      Hosted(memory) {
        state = rememberFluidWelcomeState("1.0.0", freshInstall = true, markSeen = FluidWelcomeSeen.OnFinish)
        val pages = remember { keyboardPages() }
        FluidWelcomeSheet(state.isShowing, state::dismiss, pages)
      }
    }
    settle()
    assertTrue(state.isShowing)
    // Il passo è già fatto: il foglio è quello di sempre, e il dito lo chiude (la prova sopra non è una prova vuota).
    compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.95f) }
    settle()
    assertFalse(state.isShowing)
    // Chiuso col dito è la fine: segnato.
    assertEquals("1.0.0", runBlocking { memory.read(FluidFirstUseKeys.welcomeSeen()) })
  }

  @Test fun chiEsceAMetaLoRitrovaAllAvvioDopo() {
    val memory = FluidFirstUseMemory.inMemory()
    var launch by mutableIntStateOf(0)
    lateinit var state: FluidWelcomeState
    compose.setContent {
      Hosted(memory) {
        key(launch) {
          state = rememberFluidWelcomeState("1.0.0", freshInstall = true, markSeen = FluidWelcomeSeen.OnFinish)
          val pages = remember { keyboardPages() }
          FluidWelcomeSheet(state.isShowing, state::dismiss, pages)
        }
      }
    }
    settle()
    assertTrue(state.isShowing)
    compose.onNodeWithText("Continua").performClick()
    settle()
    // L'app si chiude a metà (la tastiera ancora spenta) e si riapre: il benvenuto c'è ancora.
    launch = 1
    settle()
    assertEquals(FluidWelcomeKind.Welcome, state.kind)
    assertTrue(state.isShowing)
    compose.onNodeWithText("Benvenuto in Fluid Keyboard").assertIsDisplayed()
  }

  @Test fun leAppCheNonPassanoNienteSegnanoAllApertura() {
    val memory = FluidFirstUseMemory.inMemory()
    lateinit var state: FluidWelcomeState
    compose.setContent {
      Hosted(memory) {
        state = rememberFluidWelcomeState("1.0.0", freshInstall = true)
        val pages = remember {
          listOf(FluidWelcomePage("Benvenuto in Note"), FluidWelcomePage("Tutto pronto", actionLabel = "Inizia"))
        }
        FluidWelcomeSheet(state.isShowing, state::dismiss, pages)
      }
    }
    settle()
    assertTrue(state.isShowing)
    assertEquals(FluidWelcomeSeen.OnShow, state.markSeen)
    assertEquals("1.0.0", runBlocking { memory.read(FluidFirstUseKeys.welcomeSeen()) })
    // Il tasto va senza frase, e il dito sfoglia come prima.
    compose.onNodeWithText("Completa questo passo per continuare.").assertDoesNotExist()
    compose.onRoot().performTouchInput { swipeLeft() }
    settle()
    compose.onNodeWithText("Tutto pronto").assertIsDisplayed()
  }
}
