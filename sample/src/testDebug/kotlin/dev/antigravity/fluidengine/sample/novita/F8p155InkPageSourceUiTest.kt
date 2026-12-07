package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryBudget
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryLimits
import dev.antigravity.fluidengine.ink.FluidInkEditor
import dev.antigravity.fluidengine.ink.FluidInkSheetLoad
import dev.antigravity.fluidengine.ink.FluidInkState
import dev.antigravity.fluidengine.ink.FluidInkTags
import dev.antigravity.fluidengine.ink.rememberFluidInkPdfSheet
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageRead
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.Closeable
import java.io.IOException
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.currentCoroutineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class F8p155InkPageSourceUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun failedSheetShowsAnItalianMessageWithoutTechnicalDetails() {
    assertSafeError("Impossibile aprire il foglio.")
  }

  @Test
  @Config(qualifiers = "en-w400dp-h800dp-xhdpi")
  fun failedSheetShowsAnEnglishMessageWithoutTechnicalDetails() {
    assertSafeError("Couldn't open the sheet.")
  }

  @Test
  fun waitingForFinalPagesAndDisposingTheEditorLeavesTheSourceOpen() {
    val showing = mutableStateOf(true)
    val state = FluidInkState()
    ViewerInkPageSource().use { source ->
      compose.setContent {
        FluidTheme(EngineSettings()) {
          if (showing.value) {
            FluidInkEditor(state, rememberFluidInkPdfSheet(source), onCancel = {}, onDone = {})
          }
        }
      }
      compose.runOnIdle {
        assertEquals(0, source.sizeCalls.get())
        source.finalCount.value = true
      }
      compose.mainClock.autoAdvance = false
      compose.waitUntil(conditionDescription = "pagina del visore consegnata al canvas", timeoutMillis = 10_000) {
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        source.reader.get()?.managed == true
      }
      compose.mainClock.autoAdvance = true
      compose.onNodeWithTag(FluidInkTags.Canvas).assertExists()
      compose.runOnIdle { showing.value = false }
      compose.waitForIdle()

      assertEquals(1, source.sizeCalls.get())
      assertEquals(0L, source.budget.usage(FluidMemoryCategory.VIEWER).usedBytes)
      assertFalse(source.closed)
      assertFalse(source.bitmap.isRecycled)
    }
  }

  private fun assertSafeError(expected: String) {
    val path = "/data/user/0/secret.pdf"
    compose.setContent {
      FluidTheme(EngineSettings()) {
        FluidInkEditor(
          state = FluidInkState(),
          sheet = FluidInkSheetLoad.Failed(IOException("java.io.IOException: $path")),
          onCancel = {},
          onDone = {},
        )
      }
    }
    compose.onNodeWithText(path, substring = true).assertDoesNotExist()
    compose.onNodeWithText("java.io.IOException", substring = true).assertDoesNotExist()
    compose.onNodeWithText(expected).assertExists()
  }

  private class ViewerInkPageSource : FluidPageSource, Closeable {
    val bitmap = Bitmap.createBitmap(320, 480, Bitmap.Config.ARGB_8888)
    val finalCount = mutableStateOf(false)
    val sizeCalls = AtomicInteger()
    val reader = AtomicReference<FluidPageRead?>()
    val budget = FluidMemoryBudget(FluidMemoryLimits(2_000_000, 0, 0, 0, 2_000_000))
    var closed = false
      private set
    override val count = 1
    override val countFinal: Boolean get() = finalCount.value

    override suspend fun size(index: Int): IntSize {
      sizeCalls.incrementAndGet()
      return IntSize(320, 480)
    }

    override suspend fun render(index: Int, target: IntSize): ImageBitmap {
      val read = currentCoroutineContext()[FluidPageRead]
      assertNotNull("Il canvas deve trattenere il credito del visore", read)
      val bytes = bitmap.byteCount.toLong()
      val credit = checkNotNull(budget.tryReserve(FluidMemoryCategory.VIEWER, bytes)).use { it.confirm(bytes) }
      checkNotNull(read).take(checkNotNull(credit))
      reader.set(read)
      return bitmap.asImageBitmap()
    }

    override fun close() {
      closed = true
      bitmap.recycle()
    }
  }
}
