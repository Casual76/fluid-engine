@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.dynamic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTextReplacement
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.R
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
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
 * F8.34 · Il campo dei messaggi nelle scene vere della galleria, in formato telefono (412 dp a 3×).
 * - **La foto ha le sue proporzioni** («Messaggio»): la foto del razzo (640 × 427) si vede intera, larga una volta e mezza
 *   l'altezza, non ritagliata in un quadrato; e quello che si vede è la foto in scala, senza schiacciarla.
 * - **Le catture** prima e dopo per Alessio, in chiaro e in scuro: il campo su una riga, scrivendo, su due righe, con una
 *   foto, con un file, con una foto e un file, e il campo di «Aria» a riposo e con gli allegati. Vanno in
 *   `build/reports/f8-34/catture/`: la stessa classe gira sulla base e sul codice nuovo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-xxhdpi",
  shadows = [ShadowFirstPagePdfRenderer::class, ShadowFirstPagePdfPage::class])
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
class F8p34ComposerScenesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/f8-34/catture")

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun open(scene: DynamicScene, dark: Boolean) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            DynamicElementsPage(onBack = {}, initial = scene)
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    advance(900)
  }

  private val density: Float get() = compose.activity.resources.displayMetrics.density

  private fun clickable(name: String): SemanticsNode = compose.onAllNodes(hasText(name) or hasContentDescription(name))
    .fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config && SemanticsActions.SetText !in it.config }

  private fun tap(node: SemanticsNode) {
    val action = node.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  private fun tap(name: String) = tap(clickable(name))

  private fun type(text: String) {
    compose.onNode(hasSetTextAction()).performTextReplacement(text)
    Snapshot.sendApplyNotifications()
    advance(1_100)
  }

  /** L'unico nodo che si chiama esattamente [description]. */
  private fun node(description: String): SemanticsNode =
    compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes()
      .single { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(description) }

  /** I file delle scene si preparano in sottofondo: l'allegato si apre (ha `onOpen`) quando il suo file è pronto. */
  private fun waitUntilOpens(label: String) {
    fun opens() = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
      .any { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(label) }
    var tries = 0
    while (!opens() && tries++ < 200) {
      advance(32)
      Thread.sleep(25)
    }
    assertTrue("«$label» si apre (il suo file è pronto)", opens())
    // La miniatura si legge in sottofondo anche lei: qualche fotogramma a tempo vero.
    repeat(20) {
      advance(32)
      Thread.sleep(25)
    }
    advance(600)
  }

  /** La finestra intera, con `PixelCopy`. */
  private fun capture(): Bitmap {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle {
      PixelCopy.request(window, AndroidRect(0, 0, decor.width, decor.height), bitmap, { result = it },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  /** Il fondo dello schermo (gli ultimi 340 dp), dove sta il campo: la cattura per Alessio. */
  private fun shot(name: String, dark: Boolean): Bitmap {
    advance(600)
    val bitmap = capture()
    val height = (340 * density).roundToInt().coerceAtMost(bitmap.height)
    val crop = Bitmap.createBitmap(bitmap, 0, bitmap.height - height, bitmap.width, height)
    out.mkdirs()
    File(out, "$name-${if (dark) "scuro" else "chiaro"}.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return bitmap
  }

  // --- La foto con le sue proporzioni ----------------------------------------------------------------------------------

  private fun channel(c: Int, shift: Int) = (c shr shift) and 0xFF

  @Test fun `Messaggio - la foto allegata si vede intera, nelle sue proporzioni`() {
    open(DynamicScene.MessageComposer, dark = false)
    tap("Aggiungi un allegato")
    waitUntilOpens("Foto 1")
    val tile = node("Foto 1").boundsInWindow
    val aspect = tile.width / tile.height
    val source = BitmapFactory.decodeResource(compose.activity.resources, R.drawable.viewer_rocket)
    val wanted = source.width.toFloat() / source.height
    println("F8.34 · Foto 1: ${tile.width / density} × ${tile.height / density} dp, proporzioni $aspect (la foto: $wanted)")
    assertEquals("la foto è alta 64 dp", 64f, tile.height / density, 0.5f)
    assertEquals("la foto ha le sue proporzioni (${tile.width / density} × ${tile.height / density} dp)", wanted, aspect, 0.04f)
    // Quello che si vede è la foto intera in scala: la miniatura ridotta a 30 × 20 contro la foto ridotta a 30 × 20, senza
    // gli angoli tondi e senza il cerchio della X (in alto a destra).
    val screen = capture()
    val seen = Bitmap.createScaledBitmap(
      Bitmap.createBitmap(screen, tile.left.roundToInt(), tile.top.roundToInt(), tile.width.roundToInt(), tile.height.roundToInt()),
      30, 20, true)
    val photo = Bitmap.createScaledBitmap(source, 30, 20, true)
    var total = 0L
    var cells = 0
    for (y in 0 until 20) for (x in 0 until 30) {
      val corner = (x < 3 || x >= 27) && (y < 3 || y >= 17)
      val removeDisc = x >= 19 && y < 9
      if (corner || removeDisc) continue
      val a = seen.getPixel(x, y)
      val b = photo.getPixel(x, y)
      total += abs(channel(a, 16) - channel(b, 16)) + abs(channel(a, 8) - channel(b, 8)) + abs(channel(a, 0) - channel(b, 0))
      cells++
    }
    val mean = total / (cells * 3f)
    println("F8.34 · differenza media fra la miniatura e la foto in scala: $mean")
    assertTrue("si vede la foto intera, in scala (differenza media $mean)", mean < 22f)
  }

  // --- Le catture per Alessio ------------------------------------------------------------------------------------------

  private fun messageCaptures(dark: Boolean) {
    open(DynamicScene.MessageComposer, dark)
    shot("messaggio-una-riga", dark)
    tap("Messaggio")
    type("Ci vediamo domani alle dieci")
    shot("messaggio-scrivendo", dark)
    type("Ci vediamo domani alle dieci\nPorto io le piante del secondo piano")
    shot("messaggio-due-righe", dark)
    type("")
    tap(compose.onAllNodes(hasContentDescription("Aggiungi un allegato")).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config })
    waitUntilOpens("Foto 1")
    shot("messaggio-foto", dark)
    tap(compose.onAllNodes(hasContentDescription("Aggiungi un allegato")).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config })
    waitUntilOpens("Documento 2")
    shot("messaggio-foto-e-file", dark)
    tap(node("Togli Foto 1"))
    advance(900)
    shot("messaggio-file", dark)
  }

  private fun assistantCaptures(dark: Boolean) {
    open(DynamicScene.AssistantComposer, dark)
    shot("aria-riposo", dark)
    tap(compose.onAllNodes(hasContentDescription("Aggiungi") and hasClickAction()).fetchSemanticsNodes().first())
    waitUntilOpens("Pianta del secondo piano")
    shot("aria-allegati", dark)
  }

  @Test fun `catture di Messaggio in chiaro`() = messageCaptures(dark = false)

  @Test fun `catture di Messaggio in scuro`() = messageCaptures(dark = true)

  @Test fun `catture di Aria in chiaro`() = assistantCaptures(dark = false)

  @Test fun `catture di Aria in scuro`() = assistantCaptures(dark = true)
}
