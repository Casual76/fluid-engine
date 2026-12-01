package dev.antigravity.fluidengine.ui.glass.backdrop

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.emptyBackdrop
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], manifest = Config.NONE)
class DrawBackdropApi26Test {
  @Test fun attachesToAnActivityWindowOnAndroid8() {
    val wasEnabled = FluidGlassDiagnostics.enabled
    try {
      FluidGlassDiagnostics.enabled = true
      val before = FluidGlassDiagnostics.liveNodes.getValue(FluidGlassNodeKind.Backdrop)
      Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
        val activity = controller.get()
        activity.setContentView(ComposeView(activity).apply {
          setContent {
            Box(
              Modifier.size(24.dp).drawBackdrop(
                backdrop = emptyBackdrop(),
                shape = { RectangleShape },
                effects = {},
                highlight = null,
                shadow = null,
              ),
            )
          }
        })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertEquals(before + 1, FluidGlassDiagnostics.liveNodes.getValue(FluidGlassNodeKind.Backdrop))
      }
    } finally {
      FluidGlassDiagnostics.enabled = wasEnabled
    }
  }
}
