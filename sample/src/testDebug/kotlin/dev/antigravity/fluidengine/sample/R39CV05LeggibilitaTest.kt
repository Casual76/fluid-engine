@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.glassBodyProbe
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** PixelCopy sul percorso vero di A52. Soglia e misura delle lettere identiche a FY-82. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w480dp-h800dp-xhdpi", application = CV05Phone::class, shadows = [GlassBenchHeap::class])
class R39CV05LeggibilitaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun ilTestoSopraSiLeggeQuelloSottoScompare() {
    val bench = R39GlassLegibilityBench
    val previous = glassBodyProbe
    val warm = FluidGlassDiagnostics.warmUpEnabled
    var theme by mutableStateOf(ThemeMode.LIGHT)
    var covered by mutableStateOf(false)
    val words = mutableMapOf<Boolean, Rect>()
    val areas = mutableMapOf<Boolean, Rect>()
    val scales = mutableListOf<Float>()
    try {
      FluidGlassDiagnostics.resetForTesting()
      FluidGlassDiagnostics.forceShaderVerdictsForTesting(true)
      FluidGlassDiagnostics.warmUpEnabled = false
      FluidGlassProbeDiagnostics.resetForTesting()
      FluidGlassProbeDiagnostics.thumbnailReaderForTesting = bench::renderThumbnail
      glassBodyProbe = { scope, _ ->
        if ((scope as GlassRenderQuality).glassmorphism) scales += scope.density / 2f
      }
      compose.mainClock.autoAdvance = false
      compose.setContent {
        key(theme, covered) {
          FluidTheme(remember { EngineSettings(themeMode = theme, dynamicColorEnabled = false) }) {
            val page = rememberGlassBackdrop()
            val colors = MaterialTheme.colorScheme
            Box(Modifier.fillMaxSize()) {
              Column(Modifier.fillMaxSize().glassBackdropSource(page).background(colors.background)) {
                repeat(25) {
                  BasicText("Circolare $it · Compiti, libri di testo e orari di uscita", maxLines = 1,
                    style = TextStyle(color = colors.onSurface, fontSize = 17.sp),
                    modifier = Modifier.fillMaxWidth().height(34.dp).padding(start = 12.dp, top = 6.dp))
                }
              }
              for (menu in listOf(true, false)) {
                val panel = GlassDefaults.panelTint()
                val tint = if (menu) panel.copy(overlay = panel.overlay.compositeOver(Color.Black.copy(alpha = 0.12f))) else panel
                val glass = if (!covered) Modifier else Modifier.glassSurface(
                  state = page, tint = tint, shape = RoundedCornerShape(26.dp),
                  role = GlassRole.Modal, optics = GlassDefaults.panelOptics(compact = menu))
                Box(Modifier.offset(if (menu) 110.dp else 0.dp, if (menu) 40.dp else 420.dp)
                  .size(if (menu) 260.dp else 480.dp, if (menu) 220.dp else 380.dp)
                  .onGloballyPositioned { areas[menu] = it.boundsInWindow().deflate(96f) }.then(glass)) {
                  if (covered) BasicText("Comunicazioni", style = TextStyle(color = colors.onSurface, fontSize = 17.sp),
                    modifier = Modifier.offset(44.dp, 14.dp).onGloballyPositioned { words[menu] = it.boundsInWindow() })
                }
              }
            }
          }
        }
      }
      fun shot() = with(compose.activity.window) {
        repeat(8) {
          androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
          compose.mainClock.advanceTimeBy(64)
          shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(64))
          bench.capture(this).recycle()
        }
        bench.capture(this)
      }
      for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.AMOLED)) {
        compose.runOnUiThread { theme = mode; covered = false }
        val bare = shot()
        compose.runOnUiThread { covered = true }
        val panel = shot()
        assertEquals(2, areas.size)
        for ((menu, area) in areas) {
          val detail = bench.detail(panel, area, 6, 8) / bench.detail(bare, area, 6, 8)
          val contrast = bench.markContrast(panel, words.getValue(menu))
          val result = "$mode menu=$menu contrasto=$contrast lettere=$detail"
          println("CV05 $result")
          assertTrue(result, contrast >= 4.5f)
          assertTrue(result, detail <= 0.0035f)
        }
        bare.recycle()
        panel.recycle()
      }
      assertTrue("mai provato il vetro semplice a un quarto", scales.isNotEmpty() && scales.all { it <= 0.25f })
    } finally {
      glassBodyProbe = previous
      FluidGlassDiagnostics.resetForTesting()
      FluidGlassDiagnostics.warmUpEnabled = warm
      FluidGlassProbeDiagnostics.resetForTesting()
    }
  }
}
