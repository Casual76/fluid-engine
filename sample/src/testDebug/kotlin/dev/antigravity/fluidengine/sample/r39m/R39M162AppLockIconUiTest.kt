package dev.antigravity.fluidengine.sample.r39m

import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.novita.FakeAndroidKeyStore
import dev.antigravity.fluidengine.security.FluidAppLock
import dev.antigravity.fluidengine.security.FluidAppLockSettingsGroup
import dev.antigravity.fluidengine.security.FluidAppLockSettingsTags
import dev.antigravity.fluidengine.security.FluidAppLockState
import dev.antigravity.fluidengine.security.FluidSecurityLabels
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
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager

/**
 * R39 · M-162 (Pampa Mail, ENG-F6-01), l'icona. La riga «Blocca» delle impostazioni del blocco ha l'icona (l'orologio) come
 * le righe vicine: il suo titolo parte dalla stessa riga di testo del «PIN dell'app» e di «Richiedi l'impronta» (prima partiva
 * più a sinistra, come una riga senza icona). Usa solo la firma di prima: serve a vedere la prova rossa sul codice della R38.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class R39M162AppLockIconUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val keystore = MemoryVaultKeystore()
  private lateinit var vault: FluidVault
  private val locks = mutableListOf<FluidAppLock>()
  private val labels = FluidSecurityLabels()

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

  private fun idle(ms: Long = 0) {
    if (ms > 0) compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    compose.waitForIdle()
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

  /**
   * Dove parte il titolo: il nodo di testo, non il contenitore della riga (che unisce titolo e sottotitolo e parte dal bordo):
   * tra i nodi che hanno quel testo, quello più piccolo.
   */
  private fun left(text: String): Float =
    compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
      .minByOrNull { it.boundsInRoot.width * it.boundsInRoot.height }!!.boundsInRoot.left

  @Test fun `la riga «Blocca» ha l'icona, il titolo parte dove partono quelli delle righe vicine`() {
    val lock = enabledLock()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) { FluidAppLockSettingsGroup(lock = lock, appName = "Posta") }
    }
    idle(400)
    val toggle = left(labels.settingTitle)
    val timeout = left(labels.settingTimeout)
    val pin = left(labels.settingPin)
    assertEquals("«Richiedi l'impronta» e «PIN dell'app» hanno la loro icona e partono insieme", toggle, pin, 1f)
    assertEquals("«Blocca» ha la sua icona: il titolo parte dalla stessa riga di testo ($timeout contro $toggle)", toggle, timeout, 1f)
  }

  @Test fun `la riga «Blocca» e' sempre il selettore del tempo, e dice la scelta di adesso`() {
    val lock = enabledLock()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) { FluidAppLockSettingsGroup(lock = lock, appName = "Posta") }
    }
    idle(400)
    // La riga e' sempre il selettore: la scelta di adesso («Subito») a destra, un solo nodo per TalkBack.
    compose.onNodeWithTag(FluidAppLockSettingsTags.Timeout).assertExists()
    assertTrue(compose.onAllNodesWithText(labels.timeout(kotlin.time.Duration.ZERO), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
  }
}
