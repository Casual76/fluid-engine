package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationText
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** D-122. Il clock di prova di Compose legge la stessa impostazione globale della finestra Android. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R39K16ProcessingGoldenTest {
  private val scale = object : MotionDurationScale {
    override val scaleFactor: Float
      get() = Settings.Global.getFloat(
        RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
      )
  }
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(scale)

  @Test fun elaborazioneChiara() = verify(ThemeMode.LIGHT)
  @Test fun elaborazioneScura() = verify(ThemeMode.DARK)

  private fun capture(): Bitmap {
    val area = compose.onNodeWithTag("testo").fetchSemanticsNode().boundsInWindow
    val rect = Rect(area.left.toInt(), area.top.toInt(), area.right.toInt(), area.bottom.toInt())
    val image = Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      PixelCopy.request(compose.activity.window, rect, image, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return image
  }

  private fun verify(mode: ThemeMode) {
    val resolver = compose.activity.contentResolver
    val setting = Settings.Global.ANIMATOR_DURATION_SCALE
    val old = Settings.Global.getString(resolver, setting)
    try {
      Settings.Global.putFloat(resolver, setting, 0f)
      var processing by mutableStateOf(false)
      compose.setContent {
        FluidTheme(EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
          assertTrue(LocalFluidMotionPolicy.current.reducedMotion)
          val sheet = MaterialTheme.colorScheme.surface
          FluidLiveDictationText(
            "Domani mattina alle nove", sheet, {}, Modifier.size(340.dp, 120.dp).background(sheet).testTag("testo"),
            latestWord = null, processing = processing,
          )
        }
      }
      val idle = capture()
      compose.runOnIdle { processing = true }
      val first = capture()
      assertFalse("La tinta deve essere visibile", first.sameAs(idle))
      compose.mainClock.advanceTimeBy(960)
      assertTrue("La tinta deve restare ferma", first.sameAs(capture()))
      val name = "processing-${mode.name.lowercase()}.png"
      val output = File("build/reports/r39-k16", name)
      output.parentFile.mkdirs()
      output.outputStream().use { first.compress(Bitmap.CompressFormat.PNG, 100, it) }
      val expected = checkNotNull(javaClass.getResourceAsStream("/r39-k16/$name")) { "Manca $name" }
        .use { BitmapFactory.decodeStream(it) }
      assertTrue("Immagine diversa da $name", first.sameAs(expected))
    } finally {
      Settings.Global.putString(resolver, setting, old)
    }
  }
}
