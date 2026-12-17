package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composer
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.bilanci.BackgroundWork
import dev.antigravity.fluidengine.security.FluidLockedContent
import dev.antigravity.fluidengine.security.FluidLockedContentTags
import dev.antigravity.fluidengine.security.FluidVaultContent
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultAuthResult
import dev.antigravity.fluidengine.vault.VaultAuthenticator
import dev.antigravity.fluidengine.vault.VaultPrompt
import java.io.File
import java.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * R38 · MG-15 (MyCloud Gallery) · `FluidLockedContent(..., enabled = true, loading = false, content)` con ponte
 * `@Deprecated(HIDDEN)` e `FluidVaultContent` che accende `loading` durante `section.unlock` (tasto che non si
 * attiva e stato di caricamento esposto a TalkBack).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class R38MG15LockedLoadingTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FakeAndroidKeyStore.install()
  }

  @After fun stop() {
    scope.cancel()
    FakeAndroidKeyStore.uninstall()
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advanceFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun awaitMain(timeoutMs: Long = 10_000, condition: () -> Boolean) {
    val end = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < end) {
      BackgroundWork.await()
      advanceFrame()
      if (condition()) return
      Thread.sleep(5)
    }
    throw AssertionError("tempo scaduto nell'attesa della condizione")
  }

  @Test fun `FluidLockedContent aggiunge enabled e loading prima della lambda e conserva la firma R37`() {
    val owner = Class.forName("dev.antigravity.fluidengine.security.FluidLockedContentKt")
    val methods = owner.declaredMethods
      .filter { it.name == "FluidLockedContent" && !it.name.endsWith("\$default") }
      .map { method ->
        val all = method.parameterTypes.toList()
        val composer = all.indexOf(Composer::class.java)
        if (composer < 0) all else all.subList(0, composer)
      }
    val newest = methods.maxByOrNull { it.size }!!
    assertEquals("firma nuova con enabled e loading (9 parametri)", 9, newest.size)
    assertEquals("enabled boolean prima di loading", java.lang.Boolean.TYPE, newest[6])
    assertEquals("loading boolean prima di content", java.lang.Boolean.TYPE, newest[7])
    assertEquals("content resta in coda", Function2::class.java, newest[8])
    assertTrue("la firma precedente a 7 parametri resta come ponte nascosto", methods.any { it.size == 7 })
  }

  @Test fun `FluidVaultContent accende loading e il tasto non si attiva durante section unlock`() {
    val keystore = MemoryVaultKeystore()
    val vault = FluidVault.create(
      dir = File(compose.activity.noBackupFilesDir, "fluid-vault/mg15-${System.nanoTime()}"),
      keystore = keystore,
      scope = scope,
    )
    val section = vault.section("album", VaultAccess.Biometric(relockAfter = 1.minutes))
    // Inizializza e richiude la sezione, così lo sblocco successivo passa davvero dall'autenticatore biometrico.
    runBlocking {
      section.unlock(VaultAuthenticator { VaultAuthResult.Success }, VaultPrompt("Init"))
      section.lock()
    }
    val gate = CompletableDeferred<Unit>()
    var calls = 0
    val auth = VaultAuthenticator { request ->
      calls++
      gate.await()
      request.cipher?.let { keystore.approve(it) } ?: keystore.authenticate()
      VaultAuthResult.Success
    }
    // Orologio manuale: mentre `loading = true` gira `FluidSpinner` (animazione infinita), quindi non usiamo `waitForIdle`.
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidVaultContent(section = section, title = "Album nascosto", authenticator = auth) {
          Text("Foto riservata")
        }
      }
    }
    repeat(10) { advanceFrame() }

    // Prima del clic: tasto attivo, niente caricamento.
    val before = compose.onNodeWithTag(FluidLockedContentTags.View, useUnmergedTree = false).fetchSemanticsNode()
    assertNull("prima del clic il tasto è abilitato", before.config.getOrNull(SemanticsProperties.Disabled))
    assertNull("prima del clic non carica", before.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo))

    // Clic: lo sblocco resta sospeso, il tasto passa in caricamento e risulta disabilitato per TalkBack.
    compose.onNodeWithTag(FluidLockedContentTags.View, useUnmergedTree = false).performClick()
    awaitMain { calls == 1 }
    repeat(6) { advanceFrame() }
    val during = compose.onNodeWithTag(FluidLockedContentTags.View, useUnmergedTree = false).fetchSemanticsNode()
    // FY-79 (R39): in corso non è «disattivato», ma non si attiva.
    assertEquals("durante unlock TalkBack dice «In corso»", "In corso", during.config.getOrNull(SemanticsProperties.StateDescription))
    assertNull("durante unlock il tasto non si attiva", during.config.getOrNull(SemanticsActions.OnClick))
    assertEquals(
      "durante unlock espone il caricamento indeterminato",
      ProgressBarRangeInfo.Indeterminate,
      during.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo),
    )

    // Un secondo clic durante lo sblocco non rilancia section.unlock.
    compose.onNodeWithTag(FluidLockedContentTags.View, useUnmergedTree = false).performClick()
    repeat(4) { advanceFrame() }
    assertEquals("nessuna doppia chiamata a unlock", 1, calls)

    // Al termine dello sblocco il contenuto si apre.
    gate.complete(Unit)
    awaitMain { section.isOpen }
    repeat(6) { advanceFrame() }
    assertTrue(compose.onAllNodes(hasText("Foto riservata"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
  }

  @Test fun `FluidLockedContent espone enabled e loading direttamente sul pulsante`() {
    var clicks = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidLockedContent(
          unlocked = false,
          title = "Archivio",
          onView = { clicks++ },
          enabled = false,
          loading = true,
        ) {
          Text("Nascosto")
        }
      }
    }
    repeat(6) { advanceFrame() }
    val button = compose.onNodeWithTag(FluidLockedContentTags.View, useUnmergedTree = false).fetchSemanticsNode()
    assertNotNull("enabled=false/loading=true spegne il pulsante", button.config.getOrNull(SemanticsProperties.Disabled))
    assertEquals(
      "loading=true espone ProgressBarRangeInfo.Indeterminate",
      ProgressBarRangeInfo.Indeterminate,
      button.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo),
    )
    compose.onNodeWithTag(FluidLockedContentTags.View, useUnmergedTree = false).performClick()
    repeat(4) { advanceFrame() }
    assertEquals("il pulsante disabilitato/in caricamento non chiama onView", 0, clicks)
  }
}
