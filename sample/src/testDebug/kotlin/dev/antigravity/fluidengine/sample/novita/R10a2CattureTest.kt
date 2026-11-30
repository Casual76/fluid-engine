package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassSize
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R10-A2 · Le catture prima/dopo della scala sola: per ogni taglia d'ambiente (Compact, Regular, Large) un tasto di vetro
 * e i tre tasti pieni senza `size`, in chiaro e in scuro. Prima (R10-A) i pieni restavano medi in ogni riga; dopo seguono
 * la riga. Girano solo con `R10A_CATTURE=<cartella>`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R10a2CattureTest : F8p28SegmentBase() {
  private val dir: File? = System.getenv("R10A_CATTURE")?.let { File(it).apply { mkdirs() } }

  @Test fun unaScalaSola() {
    assumeTrue(dir != null)
    // La pagina di tasti di vetro intera in Robolectric non si compila nel vetro Liquid: qui conta la misura.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    for (dark in listOf(false, true)) {
      mountPage(dark) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
          for (size in FluidGlassSize.entries) {
            Text(size.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CompositionLocalProvider(LocalFluidGlassSize provides size) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FluidGlassButton(text = "Vetro", onClick = {})
                FluidButton(text = "Principale", onClick = {})
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FluidButton(text = "Tinta", onClick = {}, style = FluidButtonStyle.Tinted)
                FluidButton(text = "Elimina", onClick = {}, style = FluidButtonStyle.Destructive)
              }
            }
          }
        }
      }
      advance(400)
      val image: Bitmap = capture()
      File(dir!!, "scala-sola-${theme(dark)}.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
  }
}
