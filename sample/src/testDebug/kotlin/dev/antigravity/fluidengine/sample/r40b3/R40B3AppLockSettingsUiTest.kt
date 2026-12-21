package dev.antigravity.fluidengine.sample.r40b3

import android.app.KeyguardManager
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.hardware.biometrics.BiometricManager
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.novita.FakeAndroidKeyStore
import dev.antigravity.fluidengine.security.FluidAppLock
import dev.antigravity.fluidengine.security.FluidAppLockSettingsGroup
import dev.antigravity.fluidengine.security.FluidAppLockSettingsIcons
import dev.antigravity.fluidengine.security.FluidAppLockSettingsTags
import dev.antigravity.fluidengine.security.FluidAppLockState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager

/**
 * R40-B3 · ST-02 · `FluidAppLockSettingsGroup`:
 * - accetta icone personalizzate dell'app ([FluidAppLockSettingsIcons]) con controllo della piastrella ([leadingTile]);
 * - tiene il layout in colonna stretta (320 dp) al 200% (`fontScale = 2f`) senza sovrapposizioni né tagli.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class R40B3AppLockSettingsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val keystore = MemoryVaultKeystore()
  private lateinit var vault: FluidVault
  private val locks = mutableListOf<FluidAppLock>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FakeAndroidKeyStore.install()
    shadowOf(compose.activity.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
    Shadow.extract<ShadowBiometricManager>(compose.activity.getSystemService(BiometricManager::class.java)).setCanAuthenticate(false)
    vault = FluidVault.create(
      dir = File(compose.activity.noBackupFilesDir, "fluid-vault/r40b3-${System.nanoTime()}"),
      keystore = keystore,
      scope = scope,
    )
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    locks.forEach { it.close() }
    scope.cancel()
    FakeAndroidKeyStore.uninstall()
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun enabledLock(): FluidAppLock {
    val lock = FluidAppLock(compose.activity, vault = vault, name = "r40b3")
    locks += lock
    val end = System.currentTimeMillis() + 10_000
    while (lock.state.value == FluidAppLockState.Loading && System.currentTimeMillis() < end) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    runBlocking { lock.setEnabled(true) }
    return lock
  }

  private fun countColorPixels(view: View, tag: String, predicate: (Int) -> Boolean): Int {
    val b = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
    val rect = Rect(b.left.roundToInt(), b.top.roundToInt(), b.right.roundToInt(), b.bottom.roundToInt())
    val bmp = compose.captureWindow(view, rect)
    var count = 0
    try {
      for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
        if (predicate(bmp.getPixel(x, y))) count++
      }
    } finally {
      bmp.recycle()
    }
    return count
  }

  @Test fun customAppIconsRenderOnAllThreeRowsWithoutGrayTileOverride() {
    val lock = enabledLock()
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        FluidAppLockSettingsGroup(
          lock = lock,
          appName = "Pampa Store",
          icons = FluidAppLockSettingsIcons(
            lock = { Box(Modifier.size(36.dp).background(Color(0xFFE53935))) },
            timeout = { Box(Modifier.size(36.dp).background(Color(0xFF43A047))) },
            pin = { Box(Modifier.size(36.dp).background(Color(0xFF1E88E5))) },
            leadingTile = false,
          ),
        )
      }
    }
    compose.stepFrames(25)
    val red = countColorPixels(view, FluidAppLockSettingsTags.Toggle) { p ->
      AndroidColor.red(p) > 200 && AndroidColor.green(p) < 80 && AndroidColor.blue(p) < 80
    }
    val green = countColorPixels(view, FluidAppLockSettingsTags.Timeout) { p ->
      AndroidColor.green(p) > 140 && AndroidColor.red(p) < 90 && AndroidColor.blue(p) < 90
    }
    val blue = countColorPixels(view, FluidAppLockSettingsTags.Pin) { p ->
      AndroidColor.blue(p) > 200 && AndroidColor.red(p) < 60 && AndroidColor.green(p) < 160
    }
    // 36 dp a xhdpi (2x) = 72×72 = 5184 pixel: dimostra che l'icona personalizzata riempie l'intera piastrella da 36 dp
    // senza essere rimpicciolita dentro la piastrella grigia da 32 dp.
    assertTrue("icona blocco personalizzata visibile ($red px)", red > 4_000)
    assertTrue("icona tempo personalizzata visibile ($green px)", green > 4_000)
    assertTrue("icona PIN personalizzata visibile ($blue px)", blue > 4_000)
  }

  @Test fun narrowColumnAt200PercentFontScaleHasNoOverlapOrClipping() {
    val lock = enabledLock()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
          Column(Modifier.width(320.dp).padding(8.dp).testTag("colonna")) {
            FluidAppLockSettingsGroup(lock = lock, appName = "Pampa Store")
          }
        }
      }
    }
    compose.stepFrames(25)
    val col = compose.onNodeWithTag("colonna").fetchSemanticsNode().boundsInRoot
    val toggle = compose.onNodeWithTag(FluidAppLockSettingsTags.Toggle).fetchSemanticsNode().boundsInRoot
    val timeout = compose.onNodeWithTag(FluidAppLockSettingsTags.Timeout).fetchSemanticsNode().boundsInRoot
    val pin = compose.onNodeWithTag(FluidAppLockSettingsTags.Pin).fetchSemanticsNode().boundsInRoot

    assertTrue("toggle visibile e non tagliato: $toggle in $col", toggle.height > 0f && toggle.left >= col.left - 1f && toggle.right <= col.right + 1f)
    assertTrue("timeout visibile e non tagliato: $timeout in $col", timeout.height > 0f && timeout.left >= col.left - 1f && timeout.right <= col.right + 1f)
    assertTrue("pin visibile e non tagliato: $pin in $col", pin.height > 0f && pin.left >= col.left - 1f && pin.right <= col.right + 1f)
    assertTrue("nessuna sovrapposizione toggle->timeout ($toggle vs $timeout)", toggle.bottom <= timeout.top + 1f)
    assertTrue("nessuna sovrapposizione timeout->pin ($timeout vs $pin)", timeout.bottom <= pin.top + 1f)

    // Apri la scelta del PIN al 200%: entra in colonna senza sovrapporsi alla riga PIN.
    compose.onNodeWithTag(FluidAppLockSettingsTags.Pin).performClick()
    compose.stepFrames(20)
    val pinSetup = compose.onNodeWithTag(FluidAppLockSettingsTags.PinSetup).fetchSemanticsNode().boundsInRoot
    assertTrue("pinSetup visibile sotto pin ($pinSetup vs $pin)", pinSetup.height > 0f && pinSetup.top >= pin.bottom - 1f)
    assertTrue("pinSetup dentro la colonna ($pinSetup vs $col)", pinSetup.left >= col.left - 1f && pinSetup.right <= col.right + 1f)
  }
}
