package dev.antigravity.fluidengine.media

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R39 · P-93 (PampAI, Tab S9): `FluidAttachmentPanelState.keyboardPx` restava a `0` perché la riga che lo scriveva
 * (`now == previous`) non si avvera mai: `snapshotFlow` non emette due valori uguali di fila. Così, chiusa la tastiera,
 * riaprire «+» ripiegava su 300 dp (più la barra di sistema) invece dell'ultima altezza vista (765 px nella ripresa).
 *
 * Gli inset della tastiera sono quelli veri di Compose, mandati alla vista come li manda il sistema (`ime`). Il movimento è
 * ridotto: il pannello arriva al suo posto in un fotogramma, e la sua altezza si legge subito.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R39P93KeyboardHeightTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var root: View
  private lateinit var state: FluidAttachmentPanelState

  /** 300 dp a densità 2: l'altezza di serie del pannello, senza barra di sistema in Robolectric. */
  private val defaultPx = 600

  @Before
  fun start() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      root = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          state = rememberFluidAttachmentPanelState()
          FluidAttachmentPanelHost(
            state = state,
            panel = { Box(Modifier.fillMaxSize().testTag("pannello")) },
          ) { Box(Modifier.fillMaxSize().testTag("schermata")) }
        }
      }
    }
    advance(100)
  }

  private fun advance(millis: Long) {
    var left = millis
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  /** La tastiera di [px] pixel, come l'inserto `ime` che manda il sistema (0: nascosta). */
  private fun keyboard(px: Int) {
    compose.runOnUiThread {
      val insets = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
        .setVisible(WindowInsetsCompat.Type.ime(), px > 0)
        .build()
      ViewCompat.dispatchApplyWindowInsets(root, insets)
    }
    advance(48)
  }

  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  /** Apre «+» e legge quanto è alto il pannello. */
  private fun openedHeight(): Float {
    compose.runOnUiThread { state.open() }
    advance(64)
    return bounds("pannello").height
  }

  private fun closePanel() {
    compose.runOnUiThread { state.close() }
    advance(64)
  }

  @Test
  fun `senza mai vedere la tastiera il pannello prende l'altezza di serie`() {
    assertEquals(0, state.keyboardPx)
    assertEquals(defaultPx.toFloat(), openedHeight(), 1f)
  }

  @Test
  fun `la tastiera su, il plus, la tastiera giu, poi il plus e l'altezza e' quella della tastiera`() {
    // 0 → 765 → 765 → 0, come nella ripresa del Tab S9: lo stesso valore di fila non si emette due volte.
    keyboard(765)
    keyboard(765)
    // «+» con la tastiera aperta: il pannello prende subito il posto sotto di lei.
    compose.runOnUiThread { state.open() }
    advance(64)
    keyboard(0)
    assertEquals("l'ultima altezza vista della tastiera", 765, state.keyboardPx)
    closePanel()
    // Con la tastiera chiusa, «+» riapre il pannello alto quanto l'ultima tastiera, non 300 dp.
    assertEquals(765f, openedHeight(), 1f)
    assertEquals(765f, bounds("pannello").height, 1f)
  }

  @Test
  fun `la tastiera ferma si ricorda anche se non scende mai`() {
    keyboard(765)
    // Ferma da più di un attimo: l'animazione degli inset è finita.
    advance(400)
    assertEquals(765, state.keyboardPx)
  }

  @Test
  fun `una tastiera che cambia altezza lascia l'ultima ferma`() {
    keyboard(765)
    advance(400)
    keyboard(700)
    advance(400)
    keyboard(0)
    assertEquals(700, state.keyboardPx)
    assertEquals(700f, openedHeight(), 1f)
  }

  @Test
  fun `una tastiera che sale piano e scende piano ricorda il massimo, non i valori di mezzo`() {
    // L'animazione degli inset: fotogramma per fotogramma, su e giù.
    for (px in listOf(0, 80, 220, 400, 620, 765)) keyboard(px)
    for (px in listOf(700, 520, 300, 120, 0)) keyboard(px)
    assertEquals(765, state.keyboardPx)
    assertEquals(765f, openedHeight(), 1f)
  }
}
