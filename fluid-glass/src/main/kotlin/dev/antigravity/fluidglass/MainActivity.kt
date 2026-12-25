package dev.antigravity.fluidglass

import android.content.res.AssetManager
import android.os.Build
import android.os.Bundle
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.ui.fluid.fluidFirstFrame
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.aspetto.AspettoSheet
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.regia.regia
import dev.antigravity.fluidglass.steps.s04.SplitScene
import dev.antigravity.fluidglass.steps.sceneOf
import dev.antigravity.fluidglass.world.SandOptions
import dev.antigravity.fluidglass.world.SandPace
import dev.antigravity.fluidglass.world.SandWorld
import kotlinx.coroutines.launch

/** L'unica Activity. Tiene insieme finestra, tema, preferenze e sabbia; il percorso sta in [JourneyApp]. */
class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    clearNavigationBar()
    fluidFirstFrame()
    val prefs = JourneyPrefs(this); val store = EngineSettingsStore(applicationContext)
    // Una ripresa vale per questo avvio: ricreando l'Activity si riprende da dove si era, non dall'extra.
    val take = regia.start(intent)
    val sand = holdFirstFrame()
    setContent {
      val settings by store.settings.collectAsStateWithLifecycle(remember { store.lastKnown() ?: EngineSettings() })
      val run = rememberCoroutineScope()
      FluidTheme(settings, systemBars = false) {
        val density = LocalDensity.current
        val world = remember(density) { sandWorld(density.density, Stage.largeText(density.fontScale), assets, prefs, take?.levers?.sand) }
        val tearAt = take?.levers?.tearAt ?: 0f
        val scenes: (Step) -> StepScene = { step -> sceneOf(step).also { if (it is SplitScene) it.tearAt = tearAt } }
        JourneyApp(prefs, world, take, if (tearAt > 0f) scenes else ::sceneOf, onFirstSand = sand) { open, close ->
          AspettoSheet(open, close, settings) { next -> run.launch { store.updateFromApp(settings, next) } }
        }
        if (take != null) regia.Overlay(take)
      }
    }
  }

  /** La resa la sceglie la sabbia; su un dispositivo lento scende una volta sola, e la scelta si ricorda. */
  private fun sandWorld(density: Float, largeText: Boolean, assets: AssetManager, prefs: JourneyPrefs, tune: ((SandOptions) -> SandOptions)?) = SandWorld(
    density, largeText, assets, tune = tune,
    // Chi misura con una resa scelta non la cambia da solo, e non lascia la scelta all'avvio dopo.
    pace = if (tune != null) null else SandPace({ refreshRate() }, known = prefs.sandScale, onDecision = { prefs.sandScale = it }),
  )

  @Suppress("DEPRECATION")
  private fun refreshRate(): Float = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay)?.refreshRate ?: 60f

  /**
   * Il primo disegno aspetta la sabbia del primo passo, che si calcola su un altro filo mentre Compose si prepara: senza, il titolo si
   * calcolerebbe qui. Intanto si vede la schermata d'avvio di Android. Chi riceve la funzione la chiama quando la sabbia e' pronta.
   */
  private fun holdFirstFrame(): () -> Unit {
    var ready = false
    val content = window.decorView
    content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
      override fun onPreDraw(): Boolean {
        if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
        return ready
      }
    })
    return { ready = true }
  }

  /** Android stende un velo sotto i tre tasti, e `enableEdgeToEdge` lo riaccende a ogni cambio di configurazione. La sabbia arriva fino al bordo. */
  private fun clearNavigationBar() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
    window.isNavigationBarContrastEnforced = false
    addOnConfigurationChangedListener { window.decorView.post { window.isNavigationBarContrastEnforced = false } }
  }
}
