@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.account.AccountProfile
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.PampaStoreLinks
import dev.antigravity.fluidengine.account.ui.PampaAccountLabels
import dev.antigravity.fluidengine.account.ui.pampaAccountMenuAction
import dev.antigravity.fluidengine.account.ui.rememberPampaAccountMenuAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMenuActions
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.FluidIdentityColors
import dev.antigravity.fluidengine.ui.fluid.fluidReadableOn
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * F8.71 (M-81…M-83, Pampa Mail): la voce «Account Pampa» nel menu vero dell'host dei modali (M-80, il testo che va
 * a capo, sta in [F8p71MenuWrapUiTest]).
 * - M-81: l'avatar piccolo nella colonna del segno, col colore dell'account.
 * - M-82/M-83: la voce collegata, senza Store, al tocco apre la pagina da cui si scarica lo Store (l'indirizzo di serie).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class F8p71AccountMenuTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  /** Le parole inglesi di Mail prima della correzione di F3.4b: «…with Pampa St…» al 100% su un telefono. */
  private val mailEnglish = PampaAccountLabels.english().copy(noStore = "Theme, glass and icon with Pampa Store")
  private val mailbox = "Work, Alessio Pampaloni"

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun openMenu(actions: @Composable () -> () -> List<FluidContextAction>) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val host = rememberFluidGlassModalHostState()
        val menu = actions()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(
              Modifier
                .align(Alignment.TopCenter)
                .padding(vertical = 24.dp)
                .size(64.dp)
                .fluidContextMenu(actions = menu)
                .testTag("avatar"),
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithTag("avatar").performTouchInput { down(center) }
    compose.mainClock.advanceTimeBy(900)
    compose.waitForIdle()
    compose.onNodeWithTag("avatar").performTouchInput { up() }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
  }

  private fun mailMenu(state: AccountState, labels: PampaAccountLabels = mailEnglish): () -> List<FluidContextAction> = {
    listOf(
      pampaAccountMenuAction(state, onAction = {}, labels = labels),
      FluidContextAction(mailbox, leading = FluidContextLeading.Dot(Color(0xFF007AFF)), startsSection = true) {},
      FluidContextAction("Settings", icon = FluidIcons.Settings, startsSection = true) {},
    )
  }

  private fun node(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().single()

  private fun bounds(text: String): Rect = node(text).boundsInWindow

  private fun layout(text: String): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    node(text).config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.single()
  }

  private fun assertWhole(text: String, minLines: Int) {
    val l = layout(text)
    assertTrue("«$text» sta su ${l.lineCount} righe", l.lineCount >= minLines)
    // Non `hasVisualOverflow`: per un testo a una riga coi puntini e' vero anche quando ci sta (il paragrafo e' largo quanto
    // il posto, il testo meno). Contano le righe oltre il massimo e il testo tagliato in altezza.
    assertFalse("non ci sta nelle sue righe: «$text»", l.multiParagraph.didExceedMaxLines)
    assertFalse("esce dalla riga in altezza: «$text»", l.didOverflowHeight)
    assertFalse("«$text» finisce coi puntini", l.isLineEllipsized(l.lineCount - 1))
  }

  @Test
  fun `M-81 e M-82 - entrati, l'avatar dell'account sta nella colonna del segno col colore dell'id`() {
    val inside = AccountState.SignedIn(AccountProfile("acc_1", "Alessio Pampaloni", "AP", recovery = true))
    openMenu { mailMenu(inside) }
    val density = compose.density.density
    val name = bounds("Alessio Pampaloni")
    val manage = bounds("Pampa Account")
    assertEquals(name.left, bounds(mailbox).left, 1f)
    // Il disco da 22 dp al centro della colonna, che finisce 12 dp prima dell'etichetta, centrato sulla riga.
    val shot = window()
    val cx = name.left - (12f + 11f) * density
    val cy = (name.top + manage.bottom) / 2f
    fun at(x: Float, y: Float) = Color(shot.getPixel(x.toInt(), y.toInt()))
    // Il tema della prova e' chiaro: il lato chiaro del colore dell'id (quello che `fluidIdentityColor` da' in composizione).
    val expected = fluidReadableOn(FluidIdentityColors.colorFor("acc_1").light).fill
    // Sopra le iniziali, dentro il disco: il colore dell'account.
    val disc = at(cx, cy - 8f * density)
    assertTrue("nel disco dell'avatar c'e' $disc, atteso $expected", near(expected, disc))
    // Fuori dal disco, fra lui e l'etichetta: il vetro.
    val gap = at(name.left - 4f * density, cy)
    assertFalse("il disco arriva all'etichetta: $gap", near(expected, gap))
  }

  @Test
  fun `M-82 e M-83 - la voce collegata senza Store apre la pagina da cui si scarica lo Store`() {
    openMenu {
      val account = rememberPampaAccountMenuAction(labels = mailEnglish)
      remember(account) {
        {
          FluidMenuActions { listOf(account(), FluidContextAction("Settings", startsSection = true) {}) }
        }
      }
    }
    assertWhole("Theme, glass and icon with Pampa Store", minLines = 1)
    val voice = compose.onAllNodes(hasText("Pampa Account") and hasClickAction())
    assertEquals("una voce sola, che si tocca", 1, voice.fetchSemanticsNodes().size)
    voice[0].performSemanticsAction(SemanticsActions.OnClick)
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
    val started = shadowOf(compose.activity).nextStartedActivity
    assertEquals(Intent.ACTION_VIEW, started?.action)
    assertEquals(PampaStoreLinks.DOWNLOAD_PAGE, started?.dataString)
  }

  private fun window(): Bitmap {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    compose.waitForIdle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun near(expected: Color, seen: Color): Boolean =
    abs(expected.red - seen.red) < 0.08f && abs(expected.green - seen.green) < 0.08f && abs(expected.blue - seen.blue) < 0.08f
}
