package dev.antigravity.fluidengine.sample.dynamic

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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
 * F8.73 · M-87 di Pampa Mail: in selezione, sul telefono, **il titolo grande resta** (come in iOS: l'elemento al centro
 * della barra, il conteggio, prende il posto del solo titolo agganciato; il titolo grande sta sotto la barra e scorre con
 * la lista). Fino alla F8.73 usciva insieme al titolo agganciato e lasciava la sua fascia vuota sopra la lista
 * (`telefono-chiaro-selezione-senza-ricerca.png` di Mail; già visto nelle riprese di F6B.11).
 *
 * La scena è quella della galleria («Elementi dinamici» › «Posta in arrivo»). Si contano i pixel scuri (l'inchiostro del
 * titolo) dentro il riquadro del titolo grande, prima, in selezione e dopo «Fine»; la prima riga della lista non si
 * sposta (niente salti). Nella galleria il titolo usciva anche sul tablet (1280 dp, la lista nel pannello accanto al
 * dettaglio): sulla base `base-r18i` tutte e tre le prove sono rosse, 0 pixel di titolo in selezione. Le catture in
 * `sample/build/catture-f8p73/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-xhdpi")
class F8p73SelectionTitleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun open(liquid: Boolean) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = liquid)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        DynamicElementsPage(onBack = {}, initial = DynamicScene.SelectionMail)
      }
    }
    advance(800)
  }

  private val density get() = compose.activity.resources.displayMetrics.density

  private fun capture(rect: Rect): Bitmap {
    val region = android.graphics.Rect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(), rect.bottom.roundToInt())
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, region, bitmap, { result ->
        assertEquals(PixelCopy.SUCCESS, result)
      }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    return bitmap
  }

  private fun save(name: String, bitmap: Bitmap) {
    val dir = File("build/catture-f8p73").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** Il riquadro del titolo grande (la copia nella lista, che tiene il posto e il nome per TalkBack). */
  private fun titleBounds(): Rect =
    compose.onAllNodes(hasText("Posta in arrivo") and isHeading()).fetchSemanticsNodes()
      .maxBy { it.boundsInWindow.height }.boundsInWindow

  /** Quanti pixel scuri (luminanza sotto 0,35: l'inchiostro del titolo sul fondo chiaro) ci sono nel riquadro. */
  private fun ink(rect: Rect): Int {
    val bitmap = capture(rect)
    var dark = 0
    for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
      val p = bitmap.getPixel(x, y)
      val l = (0.2126f * (p shr 16 and 0xff) + 0.7152f * (p shr 8 and 0xff) + 0.0722f * (p and 0xff)) / 255f
      if (l < 0.35f) dark++
    }
    return dark
  }

  private fun top(): Rect {
    val root = compose.onNodeWithTag(SelectionSceneTags.MailList).fetchSemanticsNode().boundsInWindow
    return Rect(root.left, root.top, root.right, root.top + 260 * density)
  }

  private fun titleStays(tag: String, liquid: Boolean) {
    open(liquid)
    val title = titleBounds()
    val firstRow = compose.onNodeWithTag(SelectionSceneTags.message(0)).fetchSemanticsNode().boundsInWindow
    val before = ink(title)
    save("$tag-prima-della-selezione", capture(top()))
    assertTrue("$tag: il titolo grande si vede ($before pixel scuri)", before > 200)

    compose.onNodeWithContentDescription("Seleziona").performClick()
    advance(800)
    compose.onNodeWithTag(SelectionSceneTags.message(1)).performClick()
    advance(400)
    save("$tag-in-selezione", capture(top()))
    val selecting = ink(titleBounds())
    assertTrue("$tag: in selezione il titolo grande resta ($selecting pixel scuri contro $before)",
      selecting >= before * 0.8f)
    val row = compose.onNodeWithTag(SelectionSceneTags.message(0)).fetchSemanticsNode().boundsInWindow
    assertEquals("$tag: la lista non salta entrando in selezione", firstRow.top, row.top, 1f)
    // Col vetro nuovo il ritorno della capsula delle azioni alla tab bar chiede il corpo del vetro a otto pezzi, che il
    // compilatore di Robolectric rifiuta («program is too large», come su swiftshader: vedi `FluidZoomTitleUiTest` e
    // `BalanceHarness`). Il ritorno lo prova la variante col vetro di prima.
    if (liquid) return

    compose.onNodeWithContentDescription("Fine").performClick()
    advance(800)
    save("$tag-dopo-fine", capture(top()))
    val after = ink(titleBounds())
    assertTrue("$tag: dopo «Fine» il titolo grande c'è ($after pixel scuri contro $before)", after >= before * 0.8f)
    assertEquals("$tag: la lista non salta uscendo", firstRow.top,
      compose.onNodeWithTag(SelectionSceneTags.message(0)).fetchSemanticsNode().boundsInWindow.top, 1f)
  }

  @Test
  fun inSelezioneSulTelefonoIlTitoloGrandeResta() = titleStays("telefono", liquid = false)

  @Test
  fun inSelezioneSulTelefonoIlTitoloGrandeRestaColVetroNuovo() = titleStays("telefono-liquid", liquid = true)

  /** Sul tablet di Mail restava (la sua lista ha la ricerca nella barra); in questa scena usciva anche lì. */
  @Test
  @Config(qualifiers = "it-w1280dp-h800dp-mdpi")
  fun inSelezioneSulTabletIlTitoloGrandeResta() = titleStays("tablet", liquid = false)
}
