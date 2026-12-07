@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Color.TRANSPARENT
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class F8p150TranslucentSheetUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private enum class Source { Absent, Empty, Unattached, Transparent, Live }

  private var visible by mutableStateOf(false)
  private var titleInk = Color.Unspecified
  private var actionInk = Color.Unspecified

  private var warmUpWas = true

  @Before fun enableLiquidMaterial() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun resetDiagnostics() {
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
  }

  @Test fun shareInSetupInLightTheme() = checkOpaque(ThemeMode.LIGHT, Source.Unattached, translucent = true)

  @Test fun attachedTransparentSourceInDarkTheme() =
    checkOpaque(ThemeMode.DARK, Source.Transparent, translucent = true)

  @Test fun contentSizedSheetInATranslucentWindow() {
    show(ThemeMode.DARK, Source.Unattached, translucent = true, compact = true)
    assertOpaqueAndLegible()
  }

  @Test fun attachedTransparentSourceInAnOpaqueWindow() = checkOpaque(ThemeMode.LIGHT, Source.Transparent)

  @Test fun absentBackdropInLightTheme() = checkOpaque(ThemeMode.LIGHT, Source.Absent)

  @Test fun absentBackdropInDarkTheme() = checkOpaque(ThemeMode.DARK, Source.Absent)

  @Test fun explicitlyEmptyBackdropInAnOpaqueWindow() = checkOpaque(ThemeMode.DARK, Source.Empty)

  @Test fun unattachedBackdropInAnOpaqueWindow() = checkOpaque(ThemeMode.LIGHT, Source.Unattached)

  @Test fun translucentSheetCoversTheCallerAsItMoves() {
    show(ThemeMode.DARK, Source.Unattached, translucent = true, open = false)
    compose.mainClock.autoAdvance = false
    compose.runOnIdle { visible = true }
    val entering = firstVisibleBodyTop()
    assertOpaqueAndLegible()
    advanceFrames(600)
    val settled = bodyTop()
    assertTrue("The sheet enters from below its resting position", entering > settled)

    compose.onNodeWithTag("sheetBody").performTouchInput {
      down(center)
      repeat(5) { moveBy(Offset(0f, 16f)) }
    }
    advanceFrames(80)
    assertTrue("The sheet follows the downward drag", bodyTop() > settled)
    assertOpaqueAndLegible()
    compose.onNodeWithTag("sheetBody").performTouchInput { up() }
    advanceFrames(600)
    compose.runOnIdle { visible = false }
    advanceFrames(64)
    assertTrue("The sheet moves down while closing", bodyTop() > settled)
    assertOpaqueAndLegible()
    advanceFrames(600)
    compose.onNodeWithTag("sheetBody").assertDoesNotExist()
  }

  @Test fun liveBackdropStillShowsTheCapturedPage() {
    show(ThemeMode.LIGHT, Source.Live)
    val pixels = sampleBody()
    assertTrue("Captured black and white must remain distinguishable: $pixels",
      abs(pixels.first.luminance() - pixels.second.luminance()) > 0.06f)
  }

  private fun show(
    mode: ThemeMode,
    source: Source,
    translucent: Boolean = false,
    open: Boolean = true,
    compact: Boolean = false,
  ) {
    if (translucent) compose.runOnUiThread {
      val activity = compose.activity
      activity.setTheme(dev.antigravity.fluidengine.sharein.R.style.Theme_FluidShareIn)
      activity.window.setBackgroundDrawable(ColorDrawable(TRANSPARENT))
      val attributes = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowIsTranslucent))
      try {
        assertTrue("The activity theme must be translucent", attributes.getBoolean(0, false))
      } finally {
        attributes.recycle()
      }
    }
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
        val backdrop = when (source) {
          Source.Absent -> null
          Source.Empty -> rememberEmptyGlassBackdrop()
          else -> rememberGlassBackdrop()
        }
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            // For a translucent activity these strips stand in for the calling window. Only
            // the live test puts them inside the recording the sheet can sample.
            val page = Modifier.fillMaxSize()
            Row(if (source == Source.Live) page.glassBackdropSource(checkNotNull(backdrop)) else page) {
              Box(Modifier.weight(1f).fillMaxHeight().background(Color.Black))
              Box(Modifier.weight(1f).fillMaxHeight().background(Color.White))
            }
            if (source == Source.Transparent) {
              Box(page.glassBackdropSource(checkNotNull(backdrop)))
            }
            if (source == Source.Live) Box(page.background(Color.DarkGray))
            if (compact) {
              FluidGlassModalPortal(
                visible = visible,
                onDismissRequest = { visible = false },
                presentation = FluidGlassModalPresentation.Sheet,
                paneTitle = "Salvato",
              ) { SheetContent() }
            } else {
              FluidGlassSheet(
                visible = visible,
                onDismissRequest = { visible = false },
                detents = setOf(FluidSheetDetent.Medium),
                paneTitle = "Salvato",
              ) { SheetContent() }
            }
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    if (open) compose.runOnIdle { visible = true }
    compose.waitForIdle()
  }

  @Composable
  private fun SheetContent() {
    val text = LocalContentColor.current
    val action = MaterialTheme.colorScheme.primary
    SideEffect {
      titleInk = text
      actionInk = action
    }
    Box(Modifier.fillMaxWidth().height(40.dp).testTag("sheetBody"))
    Text("Salvato", Modifier.padding(horizontal = 24.dp))
    FluidButton("Mostra tutti", onClick = {}, style = FluidButtonStyle.Plain)
  }

  private fun checkOpaque(mode: ThemeMode, source: Source, translucent: Boolean = false) {
    show(mode, source, translucent)
    assertOpaqueAndLegible()
  }

  private fun advanceFrames(millis: Int) {
    repeat((millis + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun firstVisibleBodyTop(): Float {
    repeat(24) {
      advanceFrames(16)
      val body = compose.onAllNodesWithTag("sheetBody").fetchSemanticsNodes()
        .singleOrNull()?.boundsInWindow
      if (body != null && body.height >= 12f) return body.top
    }
    error("The sheet did not enter the window")
  }

  private fun bodyTop() = compose.onNodeWithTag("sheetBody").fetchSemanticsNode().boundsInWindow.top

  private fun assertOpaqueAndLegible() {
    val (left, right) = sampleBody()
    println("F8.150 body=$left / $right, title=${contrast(titleInk, left)} / ${contrast(titleInk, right)}, action=${contrast(actionInk, left)} / ${contrast(actionInk, right)}")
    assertTrue("The underlying black and white must not show through the sheet: $left, $right",
      listOf(left.red - right.red, left.green - right.green, left.blue - right.blue).all { abs(it) <= 2f / 255f })
    for (background in listOf(left, right)) {
      for (ink in listOf(titleInk, actionInk)) {
        val contrast = contrast(ink, background)
        assertTrue("Expected contrast of at least 4.5:1 for $ink on $background, found $contrast", contrast >= 4.5f)
      }
    }
  }

  private fun sampleBody(): Pair<Color, Color> {
    val body = compose.onNodeWithTag("sheetBody").fetchSemanticsNode().boundsInWindow
    assertTrue("The sheet body is visible: $body", body.height > 0f)
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    try {
      var result = -1
      PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
      val middle = body.center.y.toInt()
      return Color(bitmap.getPixel((body.left + body.width * 0.25f).toInt(), middle)) to
        Color(bitmap.getPixel((body.left + body.width * 0.75f).toInt(), middle))
    } finally {
      bitmap.recycle()
    }
  }

  private fun contrast(ink: Color, background: Color): Float {
    val a = ink.compositeOver(background).luminance()
    val b = background.luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
  }
}
