package dev.antigravity.fluidengine.sample.r39

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.sample.R39GlassLegibilityBench
import dev.antigravity.fluidengine.sample.R39MG24MorphMenuBench
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHost
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import java.util.Locale
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.robolectric.Shadows.shadowOf

/** La stessa finestra per le righe, la pillola e il menu della barra. */
abstract class R39TransferScene {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  protected val activities = FluidActivityHostState()
  protected val calls = mutableListOf<String>()
  protected val controls = object : FluidTransferControls {
    override fun pause(id: String) { calls += "pause:$id" }
    override fun resume(id: String) { calls += "resume:$id" }
    override fun retry(id: String) { calls += "retry:$id" }
    override fun force(id: String) { calls += "force:$id" }
    override fun cancel(id: String) { calls += "cancel:$id" }
    override fun clearFinished() { calls += "clear" }
  }
  private lateinit var savedLocale: Locale
  private var bodies = emptyList<String>()

  @Before fun start() {
    savedLocale = Locale.getDefault()
    Locale.setDefault(Locale.ITALY)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    R39MG24MorphMenuBench.removeSmallBodies(bodies)
    FluidGlassDiagnostics.resetForTesting()
    Locale.setDefault(savedLocale)
  }

  protected fun show(scale: Float = 1f, glass: Boolean = false, content: @Composable () -> Unit) {
    // Come in MG-24, in Robolectric il programma a otto pezzi supera il limite. La scheda e il menu posati ne usano uno.
    if (glass) bodies = R39MG24MorphMenuBench.installSmallBodies()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val modals = rememberFluidGlassModalHostState()
        val backdrop = if (glass) rememberGlassBackdrop() else null
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides modals,
          LocalDensity provides Density(LocalDensity.current.density, scale),
        ) {
          FluidActivityHost(activities) {
            Box(Modifier.fillMaxSize()) {
              Box(if (backdrop == null) Modifier else Modifier.fillMaxSize().glassBackdropSource(backdrop)) { content() }
              FluidGlassModalHost(modals, backdrop)
            }
          }
        }
      }
    }
    advance(600)
  }

  protected fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  protected fun shot(name: String? = null) =
    R39GlassLegibilityBench.capture(compose.activity.window, File("build/reports/r39-y"), name)
}
