package dev.antigravity.fluidengine.sample.r39m

import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.novita.FakeAndroidKeyStore
import dev.antigravity.fluidengine.security.FluidAppLock
import dev.antigravity.fluidengine.security.FluidAppLockSettingsGroup
import dev.antigravity.fluidengine.security.FluidAppLockState
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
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
 * R39 · M-162 (Pampa Mail, ENG-F6-01), il vetro. `FluidAppLockSettingsGroup(glass = …)` (di serie `false`, l'opaco di sempre)
 * fa il gruppo di vetro dentro una pagina con il fondale: con `true` il fondo del gruppo non è più la pellicola opaca.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class R39M162AppLockGlassUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val keystore = MemoryVaultKeystore()
  private lateinit var vault: FluidVault
  private val locks = mutableListOf<FluidAppLock>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FakeAndroidKeyStore.install()
    shadowOf(compose.activity.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
    Shadow.extract<ShadowBiometricManager>(compose.activity.getSystemService(BiometricManager::class.java)).setCanAuthenticate(false)
    vault = FluidVault.create(
      dir = File(compose.activity.noBackupFilesDir, "fluid-vault/r39m162-${System.nanoTime()}"),
      keystore = keystore,
      scope = scope,
    )
  }

  @After fun stop() {
    locks.forEach { it.close() }
    scope.cancel()
    FakeAndroidKeyStore.uninstall()
    FluidGlassDiagnostics.resetForTesting()
  }

  /** L'orologio e' fermo (si avanza a mano), cosi' la finestra si copia com'e' (`R39MCapture`). */
  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  /** Un blocco acceso, con le impostazioni lette: la riga «Blocca» compare solo a blocco acceso. */
  private fun enabledLock(): FluidAppLock {
    val lock = FluidAppLock(compose.activity, vault = vault, name = "r39m162")
    locks += lock
    val end = System.currentTimeMillis() + 10_000
    while (lock.state.value == FluidAppLockState.Loading && System.currentTimeMillis() < end) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    runBlocking { lock.setEnabled(true) }
    return lock
  }

  @Test fun `con glass il gruppo non ha il fondo opaco di sempre, senza glass si`() {
    val lock = enabledLock()
    var glass by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false) }, systemBars = false) {
        FluidScreen(
          title = "Blocco",
          ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) },
        ) {
          item(key = "gruppo") {
            Box(Modifier.testTag("gruppo")) { FluidAppLockSettingsGroup(lock = lock, appName = "Posta", glass = glass) }
          }
        }
      }
    }
    advance(800)
    val off = R39MCapture.read(compose, compose.activity, "gruppo")
    glass = true
    advance(800)
    R39MCapture.assertGlassTurnedOn("M-162 blocco", off, R39MCapture.read(compose, compose.activity, "gruppo"))
  }
}
