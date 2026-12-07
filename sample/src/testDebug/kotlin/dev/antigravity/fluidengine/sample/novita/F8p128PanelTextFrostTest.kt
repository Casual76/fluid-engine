@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidDrawer
import dev.antigravity.fluidengine.ui.fluid.FluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.glassBodyProbe
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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

/**
 * F8.128 · M-125 di Pampa Mail: sul Samsung S25, col testo di sistema al 200% e in chiaro, dietro il pannello Cartelle si
 * leggevano le sagome del titolo grande della Posta e dei nomi delle righe (`B5-cartelle.png`, `B6-chiaro-cartelle.png`).
 *
 * **Perché al PC no**: la smerigliatura è una misura in dp, tarata sul testo di serie. Le prove e le catture del banco sono
 * al 100%: al 200% le lettere sono larghe il doppio e la stessa sfocatura le lascia leggibili. Robolectric non disegna il
 * vetro sano del pannello (resta quello di riserva, quasi opaco): la prova legge la smerigliatura che il corpo del vetro
 * riceve davvero (`glassBodyProbe`), nella densità della cattura, con il testo a 100%, 130% e 200%.
 *
 * La scelta: la smerigliatura del pannello cresce col testo, fino al doppio ([GlassPanelTextFrostMax]); il velo resta.
 * Al 100% (e sotto) il pannello è quello di prima, al bit. I numeri della ricetta: [F8p128PanelOpticsTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-xhdpi")
class F8p128PanelTextFrostTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val previousProbe = glassBodyProbe
  private val out = File("build/f8-128/pannello").apply { mkdirs() }

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    glassBodyProbe = previousProbe
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  /** Robolectric disegna la finestra solo alla PixelCopy: ogni copia è un disegno del vetro. */
  private fun capture() {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnIdle { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
  }

  private var fontScale by mutableFloatStateOf(1f)
  private lateinit var drawer: FluidDrawerState

  /** La pagina nitida con le righe di Mail e il pannello sopra, senza scrim: come Cartelle sul telefono. */
  private fun scene() {
    compose.setContent {
      val screen = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(screen.density, fontScale)) {
        FluidTheme(settings = remember { EngineSettings() }) {
          val page = rememberGlassBackdrop()
          drawer = rememberFluidDrawerState()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.White)) {
              Column(Modifier.padding(top = 60.dp)) {
                BasicText("Posta in arrivo", style = TextStyle(fontSize = 34.sp, color = Color.Black))
                repeat(20) {
                  BasicText("Lucia Bianchi · Offerta sintetica $it", style = TextStyle(fontSize = 17.sp, color = Color.Black))
                }
              }
            }
            FluidDrawer(state = drawer, backdrop = page, paneTitle = "Cartelle") {
              items(6) { BasicText("Cartella $it", style = TextStyle(fontSize = 17.sp)) }
            }
          }
        }
      }
    }
    advance(400)
    compose.runOnIdle { drawer.open() }
    advance(1_200)
  }

  /** La smerigliatura più larga che il corpo di un vetro riceve in un disegno, in dp (quella del pannello). */
  private fun frostDp(): Float {
    var widest = 0f
    glassBodyProbe = { scope, inputs ->
      val dp = inputs.blurPx / scope.density
      if (dp.isFinite() && dp > widest) widest = dp
    }
    try {
      capture()
      advance(48)
      capture()
    } finally {
      glassBodyProbe = previousProbe
    }
    return widest
  }

  @Test fun `col testo al 200 per cento la smerigliatura del pannello raddoppia, al 100 resta quella di prima`() {
    scene()
    val log = StringBuilder()
    val frost = LinkedHashMap<Float, Float>()
    for (scale in floatArrayOf(1f, 0.85f, 1.3f, 2f, 2.4f)) {
      fontScale = scale
      advance(400)
      frost[scale] = frostDp()
      log.appendLine("testo %.0f%%: smerigliatura del pannello %.3f dp".format(scale * 100f, frost.getValue(scale)))
    }
    File(out, "smerigliatura.txt").writeText(log.toString())
    println("F8p128PanelTextFrost\n$log")
    val base = frost.getValue(1f)
    assertTrue("il pannello aperto ha un corpo di vetro con la sua smerigliatura ($base dp)\n$log", base > 1f)
    assertEquals("testo all'85%: il pannello di prima\n$log", base, frost.getValue(0.85f), 1e-4f)
    assertEquals("testo al 130%: smerigliatura 1,3 volte\n$log", base * 1.3f, frost.getValue(1.3f), base * 0.02f)
    assertEquals("testo al 200%: smerigliatura doppia\n$log", base * 2f, frost.getValue(2f), base * 0.02f)
    assertEquals("testo al 240%: fermo al doppio\n$log", base * 2f, frost.getValue(2.4f), base * 0.02f)
  }
}
