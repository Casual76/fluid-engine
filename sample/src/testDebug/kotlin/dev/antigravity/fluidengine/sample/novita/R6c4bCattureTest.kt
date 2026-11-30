package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.TouchLabState
import dev.antigravity.fluidengine.sample.buttons.ButtonStylesPage
import dev.antigravity.fluidengine.sample.touchLabItems
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R6 · C4b · Le catture prima/dopo dei tasti pieni all'altezza del vetro, nel formato telefono (411 × 891 dp): «Controlli ›
 * Stili e taglie» nelle tre taglie, «Stili dei tasti», e due pagine con righe di tasti (il benvenuto, anche col testo al
 * 200%, e il foglio del conflitto della sincronizzazione). Girano solo con `R6C4B_CATTURE=<cartella>`: la stessa classe,
 * sulla base e dopo, scrive le stesse catture in due cartelle.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R6c4bCattureTest : F8p28SegmentBase() {
  private val dir: File? = System.getenv("R6C4B_CATTURE")?.let { File(it).apply { mkdirs() } }

  private fun shot(name: String) {
    advance(400)
    val image: Bitmap = capture()
    File(dir!!, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test fun stiliETaglie() {
    assumeTrue(dir != null)
    // Il vetro Liquid della pagina intera in Robolectric non si compila: qui conta la taglia dei tasti.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    mountPage(dark = false) {
      val state = remember { TouchLabState() }
      // «Stili e taglie» è la tredicesima voce, come in `R10aCattureTest`.
      LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState(initialFirstVisibleItemIndex = 12)) { touchLabItems(state) }
    }
    for (size in listOf("Compact", "Regular", "Large")) {
      choose(size)
      shot("stili-e-taglie-${size.lowercase()}-chiaro")
    }
  }

  @Test fun stiliDeiTasti() {
    assumeTrue(dir != null)
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    for (dark in listOf(false, true)) {
      mountPage(dark) { ButtonStylesPage(bottomInset = 0.dp, onBack = {}) }
      shot("stili-dei-tasti-${theme(dark)}")
    }
  }

  @Test fun righeDiTasti() {
    assumeTrue(dir != null)
    for (scale in listOf(1f, 2f)) {
      mountPage(dark = false) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
          NewElementsPageAt(onBack = {}, initial = "benvenuto")
        }
      }
      shot("benvenuto-${(scale * 100).toInt()}-chiaro")
    }
    mountScene("sync-conflitto", dark = false)
    shot("sync-conflitto-chiaro")
    mountScene("permessi", dark = false)
    shot("permessi-chiaro")
  }
}
