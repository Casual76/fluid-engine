package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.ForeignPaneStage
import dev.antigravity.fluidengine.sample.GlassOnGlassStage
import dev.antigravity.fluidengine.sample.TouchLabState
import dev.antigravity.fluidengine.sample.buttons.ButtonStylesPage
import dev.antigravity.fluidengine.sample.touchLabItems
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R10-A · Le catture prima/dopo dei ritocchi, nel formato telefono (411 × 891 dp), in chiaro e in scuro. Girano solo con
 * `R10A_CATTURE=<cartella>` (le PixelCopy di Robolectric sono lente): la stessa classe, sulla base e dopo, scrive le
 * stesse catture in due cartelle.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R10aCattureTest : F8p28SegmentBase() {
  private val dir: File? = System.getenv("R10A_CATTURE")?.let { File(it).apply { mkdirs() } }

  private fun shot(name: String) {
    advance(400)
    val image: Bitmap = capture()
    File(dir!!, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test fun stiliDeiTasti() {
    assumeTrue(dir != null)
    for (dark in listOf(false, true)) {
      mountPage(dark) { ButtonStylesPage(bottomInset = 0.dp, onBack = {}) }
      shot("stili-dei-tasti-${theme(dark)}")
    }
  }

  @Test fun stiliETaglie() {
    assumeTrue(dir != null)
    // Il vetro Liquid della pagina intera in Robolectric non si compila («program is too large»): qui conta la taglia dei
    // tasti, e il vetro è quello di ripiego.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    for (dark in listOf(false, true)) {
      mountPage(dark) {
        val state = remember { TouchLabState() }
        // «Stili e taglie» è la tredicesima voce: dopo le sei del tasto premuto e le sei dei controlli a gesto.
        LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState(initialFirstVisibleItemIndex = 12)) { touchLabItems(state) }
      }
      for (size in listOf("Compact", "Large")) {
        choose(size)
        shot("stili-e-taglie-${size.lowercase()}-${theme(dark)}")
      }
    }
  }

  @Test fun pannelloDiVetro() {
    assumeTrue(dir != null)
    for (dark in listOf(false, true)) {
      mountPage(dark) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
          GlassOnGlassStage()
          ForeignPaneStage()
        }
      }
      shot("pannello-di-vetro-${theme(dark)}")
    }
  }

  @Test fun accessoAlleFoto() {
    assumeTrue(dir != null)
    for (dark in listOf(false, true)) {
      mountScene("accesso-foto", dark)
      shot("accesso-alle-foto-${theme(dark)}")
    }
  }

  /** Il palco di «Tutto in vetro» sotto le chip: l'arancio sotto «Recenti», letto dalla sonda. */
  @Test fun chipSulPalco() {
    assumeTrue(dir != null)
    val warmUp = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.warmUpEnabled = false
    try {
      for (dark in listOf(true, false)) {
        val under = if (dark) Color(0xFFF2B35A) else Color(0xFF16161A)
        FluidGlassProbeDiagnostics.readerForTesting = { under }
        mountPage(dark) {
          val backdrop = rememberGlassBackdrop()
          Box(Modifier.fillMaxWidth().height(130.dp)) {
            Box(Modifier.matchParentSize().glassBackdropSource(backdrop).background(under))
            CompositionLocalProvider(LocalFluidCanvasBackdrop provides backdrop) {
              Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FluidChip(label = "Tutti", selected = true, onClick = {})
                FluidChip(label = "Preferiti", selected = false, onClick = {})
                FluidChip(label = "Recenti", selected = false, onClick = {})
              }
            }
          }
        }
        advance(2_000)
        shot("chip-sul-palco-${theme(dark)}")
      }
    } finally {
      FluidGlassProbeDiagnostics.readerForTesting = null
      FluidGlassDiagnostics.warmUpEnabled = warmUp
    }
  }
}
