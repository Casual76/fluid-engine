package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferTags
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
import kotlin.math.abs
import org.junit.After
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
 * R6 · W1 (Opus), difetto 5: sul telefono (411 dp) le righe di Estrazione e Compressione in corso, col tasto «Annulla»,
 * scrivevano i numeri oltre la loro colonna: sotto il tasto, e fino al bordo della card, che tagliava «312 MB di 1,5»
 * senza l'unità. Il testo che corre resta nella colonna del nome e della barra: lo spazio fra la colonna e il tasto, e
 * quello a destra del tasto, restano vuoti in ogni riga.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
class R6c1TransferRowsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before fun start() {
    Locale.setDefault(Locale.ITALY)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private class Controls : FluidTransferControls {
    override fun pause(id: String) {}
    override fun resume(id: String) {}
    override fun retry(id: String) {}
    override fun force(id: String) {}
    override fun cancel(id: String) {}
    override fun clearFinished() {}
  }

  private val items = listOf(
    FluidTransferItem("estrai", "Vacanze.zip", FluidTransferDirection.Extract, FluidTransferState.Running, 50_400_000L,
      120_000_000L, 2_100_000L, 17_000L, filesDone = 3, filesTotal = 12, canPause = false),
    FluidTransferItem("copia", "Documenti", FluidTransferDirection.Copy, FluidTransferState.Running, 12_700_000L, 48_000_000L,
      1_300_000L, 27_000L, filesDone = 2, filesTotal = 5),
    FluidTransferItem("comprimi", "Progetto", FluidTransferDirection.Compress, FluidTransferState.Running, 312_000_000L,
      1_480_000_000L, 9_800_000L, 120_000L, filesDone = 1_204, filesTotal = 12_480, canPause = false),
    FluidTransferItem("apk", "Pampa Notes 2.4", FluidTransferDirection.Download, FluidTransferState.Running, 12_400_000L,
      48_000_000L, 2_100_000L, 17_000L),
  )

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun bounds(matcher: SemanticsMatcher): Rect =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot

  /** La finestra disegnata su una tela (come le catture di Opus della review). */
  private fun capture(): Bitmap {
    val root = view.rootView
    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
    compose.runOnUiThread { root.draw(Canvas(bitmap)) }
    return bitmap
  }

  /** I pixel di [area] che non sono il fondo [background] (l'inchiostro di un testo). */
  private fun ink(bitmap: Bitmap, area: Rect, background: Int): Int {
    var count = 0
    val l = area.left.toInt().coerceAtLeast(0)
    val r = area.right.toInt().coerceAtMost(bitmap.width)
    val t = area.top.toInt().coerceAtLeast(0)
    val b = area.bottom.toInt().coerceAtMost(bitmap.height)
    for (y in t until b) for (x in l until r) {
      val c = bitmap.getPixel(x, y)
      val d = maxOf(abs(Color.red(c) - Color.red(background)), abs(Color.green(c) - Color.green(background)),
        abs(Color.blue(c) - Color.blue(background)))
      if (d > 48) count++
    }
    return count
  }

  @Test fun `a 411 dp il testo che corre resta nella colonna della riga`() {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val modal = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modal) {
          Box(Modifier.fillMaxSize()) {
            FluidTransfersPage(items, Controls())
            FluidGlassModalHost(state = modal, backdrop = null)
          }
        }
      }
    }
    advance(1500)
    val image = capture()
    val failures = ArrayList<String>()
    for (item in items) {
      val row = bounds(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, FluidTransferTags.row(item.id)))
      val column = bounds(SemanticsMatcher("la colonna di ${item.id}") { n ->
        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.startsWith(item.title + ",") }
      })
      val button = bounds(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, FluidTransferTags.action(item.id)))
      // Il fondo della riga: sopra la colonna, nel margine della riga.
      val background = image.getPixel((column.right + 2f).toInt(), (row.top + 3f).toInt())
      val gap = Rect(column.right + 1f, column.top, button.left - 1f, column.bottom)
      val beyond = Rect(button.right + 1f, column.top, row.right - 1f, column.bottom)
      val inGap = ink(image, gap, background)
      val inBeyond = ink(image, beyond, background)
      println("R6C1 riga ${item.id}: colonna ${column.left.toInt()}..${column.right.toInt()} px, tasto " +
        "${button.left.toInt()}..${button.right.toInt()}, inchiostro fra colonna e tasto $inGap px, oltre il tasto $inBeyond px")
      if (inGap > 0 || inBeyond > 0) failures += "${item.id} ($inGap px fra colonna e tasto, $inBeyond oltre il tasto)"
    }
    assertTrue("il testo che corre esce dalla colonna: $failures", failures.isEmpty())
  }
}
