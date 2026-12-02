package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.account.AccountProfile
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.ui.PampaAccountAvatar
import dev.antigravity.fluidengine.account.ui.PampaAccountLabels
import dev.antigravity.fluidengine.account.ui.PampaAccountRow
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.79 (M-95, Pampa Mail) · La riga «Account Pampa» senza Store: l'avatar era un tondo ocra pieno (il colore d'identità della
 * chiave «pampa») anche dove nessuno è entrato, mentre il menu dell'avatar, nello stesso stato, mostra la riga grigia e
 * discreta. Per `NoStore`, `StoreTooOld` e `SignedOut` l'avatar è ora neutro (il glifo di una persona in `onSurfaceVariant`);
 * il colore d'identità è solo di chi è entrato. (Il modello, `neutralAvatar`, e la voce di menu di F8.71, che era già neutra,
 * li prova `F8p79NeutralAvatarModelTest` di `engine-account-ui`.)
 *
 * Pixel veri della finestra (`PixelCopy`), tema chiaro e scuro: il «colore» è quanto un pixel si allontana dal grigio
 * (`max(r,g,b) - min(r,g,b)`): un grigio del tema sta sotto il 12%, il tondo d'identità sopra il 20%.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h300dp-xhdpi")
class F8p79AccountAvatarTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val italiano = PampaAccountLabels()
  private val alessio = AccountState.SignedIn(AccountProfile("acc_1", "Alessio Pampaloni", "AP", recovery = true))
  private val without = listOf(AccountState.NoStore, AccountState.StoreTooOld("state"), AccountState.SignedOut)

  private var mode by mutableStateOf(ThemeMode.LIGHT)
  private var shown by mutableStateOf<@Composable () -> Unit>({})

  /** Un solo `setContent` per prova: il tema e la riga cambiano da stato, così una prova guarda piu' stati. */
  private fun show(theme: ThemeMode, content: @Composable () -> Unit) {
    mode = theme
    shown = content
    if (!started) {
      started = true
      compose.setContent {
        FluidTheme(settings = remember(mode) { EngineSettings(themeMode = mode, dynamicColorEnabled = false) }) {
          Box(Modifier.fillMaxWidth().padding(16.dp).testTag("zone"), contentAlignment = Alignment.TopStart) { shown() }
        }
      }
    }
    compose.waitForIdle()
  }

  private var started = false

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

  /** Il colore piu' deciso nei 72 dp a inizio riga, dove sta l'avatar: 0 un grigio, 1 un colore pieno. */
  private fun strongestColorAtRowStart(): Float {
    val shot = window()
    val zone = compose.onNodeWithTag("zone").fetchSemanticsNode().boundsInWindow
    val density = compose.density.density
    var best = 0f
    for (x in (zone.left + 8 * density).toInt() until (zone.left + 72 * density).toInt()) {
      for (y in zone.top.toInt() until zone.bottom.toInt().coerceAtMost(shot.height)) {
        val c = Color(shot.getPixel(x, y))
        best = maxOf(best, maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue))
      }
    }
    return best
  }

  private fun rowOf(state: AccountState): @Composable () -> Unit = {
    FluidListGroup { PampaAccountRow(state, onAction = {}, labels = italiano) }
  }

  @Test
  fun `senza Store l'avatar della riga non ha il colore d'identita`() {
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      for (state in without) {
        show(mode, rowOf(state))
        val strongest = strongestColorAtRowStart()
        assertTrue("$state, $mode: nell'avatar c'e' un colore ($strongest)", strongest < 0.12f)
      }
    }
  }

  @Test
  fun `entrati l'avatar ha il colore d'identita dell'account`() {
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      show(mode, rowOf(alessio))
      val strongest = strongestColorAtRowStart()
      assertTrue("$mode: l'avatar di chi e' entrato ha il suo colore ($strongest)", strongest > 0.2f)
    }
  }

  @Test
  fun `l'avatar da solo segue la stessa regola`() {
    for (state in without) {
      show(ThemeMode.LIGHT) { PampaAccountAvatar(state) }
      assertTrue("$state: ${strongestColorAtRowStart()}", strongestColorAtRowStart() < 0.12f)
    }
    show(ThemeMode.LIGHT) { PampaAccountAvatar(alessio) }
    assertTrue(strongestColorAtRowStart() > 0.2f)
  }
}
