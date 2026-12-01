package dev.antigravity.fluidengine.sample.toolbar

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageBarDiagnostics
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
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
 * M5c · I tasti in alto a destra che passano da 2 a 3, nella prova dei componenti «Barre fra pagine» (`FluidPageHost`
 * con le barre dichiarate: l'uso normale dell'API). Da «Allegato» (Modifica e Preferito, due vetri) a «Gruppo» (Modifica,
 * Condividi e Preferito in una capsula).
 *
 * Alessio sul Tab S9 (R13): «il terzo compare dal niente invece di nascere dagli altri due col morph del vetro; deve
 * comparire dal niente solo se prima non c'erano tasti». Qui il registro del piano (chi nasce da chi, chi confluisce,
 * chi compare per lente), il ruolo del contenuto di ogni vetro e, fotogramma per fotogramma, dove sono i tasti.
 *
 * Con `M5C_DIR` scrive la fascia in alto di ogni fotogramma e il resoconto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class M5cToolbarGrowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("M5C_DIR")?.takeIf { it.isNotBlank() }?.let { File(it, "barra") }
  private lateinit var view: View
  private var diagnosticsWere = false

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidPageBarDiagnostics.gestureFollowsFinger = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      frame()
      left -= 16
    }
  }

  private fun window(): Bitmap {
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, view.width, view.height), bitmap,
      { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  /**
   * [liquid]: il vetro nuovo (il registro del piano, senza catture: il compilatore AGSL di Robolectric rifiuta le lastre
   * Liquid, «program is too large»); altrimenti il vetro di ripiego, che si fotografa.
   */
  private fun pages(start: ToolbarHostPage, liquid: Boolean = true) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = liquid)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        ToolbarPagesContent(ToolbarPagesLaunch.Request(start, 0L, false), bottomInset = 0.dp, onBack = {},
          hostState = rememberFluidPageHostState())
      }
    }
    compose.waitForIdle()
    advance(1_200)
  }

  private fun bounds(label: String): String =
    compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
      ?.let { "%.0f..%.0f".format(it.left, it.right) } ?: "-"

  /** Un push con «Apri …» e [frames] fotogrammi da lì: il registro del piano e dove sono i tasti. */
  private fun push(case: String, labels: List<String>, frames: Int = 40, pixels: Boolean = false): String {
    val density = view.resources.displayMetrics.density
    compose.onNodeWithTag("toolbar-pages-open").performClick()
    Snapshot.sendApplyNotifications()
    val rows = ArrayList<String>()
    for (i in 0 until frames) {
      frame()
      rows += "f%02d %3d ms  ".format(i, (i + 1) * 16) + labels.joinToString("  ") { "$it ${bounds(it)}" }
      if (pixels) out?.let { dir ->
        val bitmap = window()
        val file = File(dir, "$case/f%02d.png".format(i))
        file.parentFile?.mkdirs()
        val left = (view.width * 0.35f).toInt()
        val height = (130 * density).toInt()
        file.outputStream().use {
          Bitmap.createBitmap(bitmap, left, 0, bitmap.width - left, height).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
      }
    }
    advance(1_200)
    val report = buildString {
      appendLine("== $case")
      appendLine("viaggio: " + FluidGlassContainerDiagnostics.lastJourney.joinToString("\n         "))
      appendLine("contenuti: " + FluidGlassContainerDiagnostics.lastContents.joinToString("\n           "))
      appendLine("riposo: " + FluidGlassContainerDiagnostics.lastRest.joinToString("\n        ") { "${it.id} ${it.bounds}" })
      rows.forEach { appendLine(it) }
    }
    println(report)
    out?.let { dir -> File(dir, "$case/resoconto.txt").apply { parentFile?.mkdirs() }.writeText(report) }
    return report
  }

  @Test fun `da due tasti a tre, i fotogrammi col vetro di ripiego`() {
    pages(ToolbarHostPage.Attachment, liquid = false)
    push("allegato-gruppo-ripiego", listOf("Modifica", "Condividi", "Preferito"), pixels = true)
  }

  @Test fun `da un tasto a due, i fotogrammi col vetro di ripiego (controllo)`() {
    pages(ToolbarHostPage.Notes, liquid = false)
    push("note-nota-ripiego", listOf("Indietro", "Condividi", "Opzioni"), pixels = true)
  }

  @Test fun `da due tasti a tre, il terzo nasce dal vetro degli altri due`() {
    pages(ToolbarHostPage.Attachment)
    val before = FluidGlassContainerDiagnostics.totalJourneys
    push("allegato-gruppo", listOf("Modifica", "Condividi", "Preferito"))
    assertTrue("il viaggio della barra è partito", FluidGlassContainerDiagnostics.totalJourneys > before)
    val flights = FluidGlassContainerDiagnostics.lastJourney
    // Nessun vetro della barra compare per lente, cioè dal niente: c'erano già due tasti.
    val fromNothing = flights.filter { it.change == "Materialize" }
    assertTrue("vetri che compaiono dal niente: $fromNothing\n${flights.joinToString("\n")}", fromNothing.isEmpty())
  }

  @Test fun `da un tasto a due, il secondo nasce dal fianco del primo (controllo)`() {
    pages(ToolbarHostPage.Notes)
    push("note-nota", listOf("Indietro", "Condividi", "Opzioni"))
    val flights = FluidGlassContainerDiagnostics.lastJourney
    assertTrue(flights.joinToString("\n"), flights.any { it.change == "BornFromNeighbour" })
  }
}
