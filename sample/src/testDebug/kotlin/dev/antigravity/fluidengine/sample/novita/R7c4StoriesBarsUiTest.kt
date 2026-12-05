package dev.antigravity.fluidengine.sample.novita

import android.content.res.Configuration
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.WindowCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidStories
import dev.antigravity.fluidengine.ui.fluid.FluidStory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidStoriesState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R7-C4 (review R7, W4 6; FY-51 di Fluidify) · Le barre di sistema sopra le storie, con un tema che governa la finestra.
 *
 * - L'ora e le icone seguono l'**inchiostro** della storia: scure sul grigio `#888888` (l'inchiostro di serie ora è il
 *   nero) e sul verde con l'inchiostro scuro dato dall'app (prima chiare: la soglia 0,5 sul fondo).
 * - La maniglia dei gesti segue anche lei, scritta dal tema: prima la copertura delle storie non arrivava alla finestra.
 * - Alla chiusura tornano quelle del tema, anche dopo una rotazione a storie aperte (prima la maniglia restava quella delle
 *   storie).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class R7c4StoriesBarsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var open by mutableStateOf(false)

  private fun show(ground: Color, ink: Color? = null) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      // Il tema chiaro governa la finestra (systemBars di serie): icone e maniglia scure.
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT)) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().fluidGlassModalObscured()) { Text("Pagina") }
            FluidStories(
              visible = open,
              stories = listOf(FluidStory(key = "s", description = "Storia", durationMillis = 60_000L, ground = ground, ink = ink) { Text("Storia") }),
              onDismissRequest = { open = false },
              state = rememberFluidStoriesState(),
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
  }

  private fun advance(millis: Long) {
    var left = millis
    while (left > 0) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      left -= 16
    }
    shadowOf(Looper.getMainLooper()).idle()
  }

  /** (icone scure, maniglia scura) della finestra, adesso. */
  private fun bars(): Pair<Boolean, Boolean> {
    val window = compose.activity.window
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    return controller.isAppearanceLightStatusBars to controller.isAppearanceLightNavigationBars
  }

  private fun rotate() {
    val activity = compose.activity
    val config = Configuration(activity.resources.configuration).apply {
      orientation = Configuration.ORIENTATION_LANDSCAPE
      val width = screenWidthDp
      screenWidthDp = screenHeightDp
      screenHeightDp = width
    }
    compose.runOnUiThread {
      activity.onConfigurationChanged(config)
      activity.window.decorView.dispatchConfigurationChanged(config)
    }
    advance(600)
  }

  @Test
  fun sulGrigioIntermedio_icone_e_maniglia_scure() {
    show(Color(0xFF888888))
    assertEquals("il tema chiaro", true to true, bars())
    open = true
    advance(1_000)
    assertEquals("sul grigio l'inchiostro è il nero: icone e maniglia scure", true to true, bars())
  }

  @Test
  fun sulVerdeConLInchiostroScuroDellApp_icone_scure() {
    show(Color(0xFF1ED760), ink = Color.Black)
    open = true
    advance(1_000)
    assertEquals("l'inchiostro dell'app comanda anche le barre", true to true, bars())
  }

  @Test
  fun sulBluScuro_maniglia_chiara_e_alla_chiusura_torna_il_tema() {
    show(Color(0xFF0B1E3F))
    open = true
    advance(1_000)
    assertEquals("sopra il blu: icone e maniglia chiare", false to false, bars())
    // Una rotazione a storie aperte: il tema rimette le barre, come le vogliono le storie.
    rotate()
    assertEquals("dopo la rotazione restano chiare", false to false, bars())
    open = false
    advance(1_500)
    assertEquals("chiuse le storie tornano quelle del tema", true to true, bars())
  }
}
