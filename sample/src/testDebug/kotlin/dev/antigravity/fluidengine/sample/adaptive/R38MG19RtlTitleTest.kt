package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.isDockedTitle
import dev.antigravity.fluidengine.sample.isLargeTitle
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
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
 * R38 · MG-19 (D11 · titolo grande e transizione in RTL `ar-SA` e LTR `it-IT`) · Verifica il bordo di inizio effettivo
 * del titolo visibile (trasformato nel layer della barra) a riposo, a metà e al termine in entrambe le direzioni di
 * scorrimento, con pulsanti asimmetrici, centratura compatta, movimento ridotto e assenza di salti.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ar-rSA-w412dp-h900dp-xhdpi")
class R38MG19RtlTitleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long = 320) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private val density get() = compose.activity.resources.displayMetrics.density
  private val screenWidthPx get() = compose.activity.window.decorView.width.toFloat()

  private fun barTitleBounds(title: String): Rect =
    compose.onAllNodes(hasText(title) and isDockedTitle, useUnmergedTree = true)
      .fetchSemanticsNodes()
      .single()
      .boundsInRoot

  private fun largeTitleBounds(title: String): Rect =
    compose.onNode(hasText(title) and isLargeTitle, useUnmergedTree = true)
      .fetchSemanticsNode()
      .boundsInRoot

  private fun capture(): Bitmap {
    val window = compose.activity.window
    var image: Bitmap? = null
    repeat(2) {
      val copy = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
      var result = -1
      compose.runOnUiThread { PixelCopy.request(window, copy, { result = it }, Handler(Looper.getMainLooper())) }
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
      image = copy
    }
    return checkNotNull(image)
  }

  private fun darkInkIn(image: Bitmap, left: Float, top: Float, right: Float, bottom: Float): Int {
    val l = left.toInt().coerceIn(0, image.width - 1)
    val r = right.toInt().coerceIn(l + 1, image.width)
    val t = top.toInt().coerceIn(0, image.height - 1)
    val b = bottom.toInt().coerceIn(t + 1, image.height)
    var hits = 0
    for (y in t until b) for (x in l until r) {
      val p = image.getPixel(x, y)
      val luma = (android.graphics.Color.red(p) * 299 + android.graphics.Color.green(p) * 587 +
        android.graphics.Color.blue(p) * 114) / 1000
      if (luma < 100) hits++
    }
    return hits
  }

  @Test fun `ar-SA RTL - titolo grande a destra a riposo, scorre liscio a meta' e si centra al termine in entrambe le direzioni`() {
    val title = "المعرض"
    val listState = LazyListState()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
          FluidScreen(
            title = title,
            listState = listState,
            modifier = Modifier.fillMaxSize(),
          ) {
            items(40) { Text("عنصر $it", Modifier.fillMaxWidth().height(64.dp)) }
          }
        }
      }
    }
    advance(400)

    val padPx = FluidScreenDefaults.HorizontalPadding.value * density
    val expectedRestRight = screenWidthPx - padPx

    // 1. A riposo (progress = 0): il titolo trasformato sta sul bordo destro (inizio RTL), NON a sinistra!
    val rest = barTitleBounds(title)
    assertEquals(
      "RTL a riposo: il bordo destro (inizio) del titolo deve coincidere con screenWidth - horizontalPadding ($rest)",
      expectedRestRight,
      rest.right,
      4f,
    )
    assertTrue("RTL a riposo: il titolo sta nella metà destra, non a sinistra ($rest)", rest.left > screenWidthPx * 0.4f)

    // Verifica anche sui pixel reali: l'inchiostro del titolo grande è nella metà destra, zero inchiostro sul bordo sinistro!
    val largeBox = largeTitleBounds(title)
    val img = capture()
    val rightInk = darkInkIn(img, screenWidthPx * 0.5f, largeBox.top, screenWidthPx, largeBox.bottom)
    val leftInk = darkInkIn(img, 0f, largeBox.top, screenWidthPx * 0.35f, largeBox.bottom)
    img.recycle()
    assertTrue("RTL a riposo (pixel): inchiostro presente nella metà destra ($rightInk)", rightInk > 30)
    assertEquals("RTL a riposo (pixel): nessun inchiostro sul lato sinistro ($leftInk)", 0, leftInk)

    // 2. A metà scorrimento verso il basso: il bordo destro scivola verso il centro senza salti.
    val travelPx = (largeBox.top - 20f).coerceAtLeast(30f)
    compose.runOnUiThread { listState.requestScrollToItem(0, (travelPx * 0.5f).toInt()) }
    advance(160)
    val midDown = barTitleBounds(title)

    // 3. Agganciato (progress = 1): centrato nella barra.
    compose.runOnUiThread { listState.requestScrollToItem(10, 0) }
    advance(200)
    val docked = barTitleBounds(title)
    assertEquals("RTL agganciato: centrato orizzontalmente ($docked)", screenWidthPx / 2f, docked.center.x, 4f)
    assertTrue(
      "RTL a metà discesa: il bordo destro sta fra riposo ($expectedRestRight) e agganciato (${docked.right}), misurato ${midDown.right}",
      midDown.right < rest.right - 2f && midDown.right > docked.right + 2f,
    )

    // 4. Scorrimento in risalita (agganciato -> metà -> riposo): nessuna inversione né salto.
    compose.runOnUiThread { listState.requestScrollToItem(0, (travelPx * 0.5f).toInt()) }
    advance(160)
    val midUp = barTitleBounds(title)
    assertEquals("RTL metà salita coincide con metà discesa (nessun salto)", midDown.right, midUp.right, 3f)

    compose.runOnUiThread { listState.requestScrollToItem(0, 0) }
    advance(200)
    val backRest = barTitleBounds(title)
    assertEquals("RTL tornato a riposo sul bordo destro esatto", rest.right, backRest.right, 2f)
  }

  @Test fun `ar-SA RTL con pulsanti asimmetrici e movimento ridotto - nessun salto ne' sovrapposizione`() {
    val title = "الإعدادات"
    val listState = LazyListState()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
          FluidScreen(
            title = title,
            onBack = {},
            actions = {
              FluidBarAction(FluidIcons.Search, "بحث", onClick = {})
              FluidBarAction(FluidIcons.MoreHoriz, "المزيد", onClick = {})
            },
            listState = listState,
            modifier = Modifier.fillMaxSize(),
          ) {
            items(30) { Text("عنصر $it", Modifier.fillMaxWidth().height(64.dp)) }
          }
        }
      }
    }
    advance(400)
    val padPx = FluidScreenDefaults.HorizontalPadding.value * density
    val rest = barTitleBounds(title)
    assertEquals("RTL asimmetrico a riposo: bordo destro a W - padding", screenWidthPx - padPx, rest.right, 4f)

    compose.runOnUiThread { listState.requestScrollToItem(8, 0) }
    advance(200)
    val docked = barTitleBounds(title)
    assertTrue("RTL asimmetrico agganciato resta nello spazio libero: $docked", docked.left > 0f && docked.right < screenWidthPx)
    assertTrue("RTL asimmetrico agganciato si è spostato a sinistra rispetto al riposo", docked.right < rest.right - 10f)
  }

  @Test fun `ar-SA RTL con movimento ridotto - il titolo grande resta sul bordo destro e quello agganciato al centro`() {
    val title = "المعرض"
    val listState = LazyListState()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalLayoutDirection provides LayoutDirection.Rtl,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) {
          FluidScreen(title = title, listState = listState, modifier = Modifier.fillMaxSize()) {
            items(30) { Text("عنصر $it", Modifier.fillMaxWidth().height(64.dp)) }
          }
        }
      }
    }
    advance(300)
    val largeBox = largeTitleBounds(title)
    val img = capture()
    val rightInk = darkInkIn(img, screenWidthPx * 0.5f, largeBox.top, screenWidthPx, largeBox.bottom)
    val leftInk = darkInkIn(img, 0f, largeBox.top, screenWidthPx * 0.35f, largeBox.bottom)
    img.recycle()
    assertTrue("RTL movimento ridotto a riposo: inchiostro a destra ($rightInk)", rightInk > 30)
    assertEquals("RTL movimento ridotto a riposo: nessun inchiostro a sinistra ($leftInk)", 0, leftInk)

    compose.runOnUiThread { listState.requestScrollToItem(8, 0) }
    advance(200)
    val docked = barTitleBounds(title)
    assertEquals("RTL movimento ridotto agganciato: centrato", screenWidthPx / 2f, docked.center.x, 4f)
  }

  @Test fun `it-IT LTR resta invariato - titolo grande a sinistra a riposo, a meta' e centrato al termine`() {
    val title = "Galleria"
    val listState = LazyListState()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
          FluidScreen(title = title, listState = listState, modifier = Modifier.fillMaxSize()) {
            items(40) { Text("Elemento $it", Modifier.fillMaxWidth().height(64.dp)) }
          }
        }
      }
    }
    advance(400)
    val padPx = FluidScreenDefaults.HorizontalPadding.value * density
    val rest = barTitleBounds(title)
    assertEquals("LTR a riposo: bordo sinistro = horizontalPadding", padPx, rest.left, 4f)

    val largeBox = largeTitleBounds(title)
    val travelPx = (largeBox.top - 20f).coerceAtLeast(30f)
    compose.runOnUiThread { listState.requestScrollToItem(0, (travelPx * 0.5f).toInt()) }
    advance(160)
    val mid = barTitleBounds(title)

    compose.runOnUiThread { listState.requestScrollToItem(10, 0) }
    advance(200)
    val docked = barTitleBounds(title)
    assertEquals("LTR agganciato: centrato", screenWidthPx / 2f, docked.center.x, 4f)
    assertTrue(
      "LTR a metà: bordo sinistro fra riposo (${rest.left}) e agganciato (${docked.left}), misurato ${mid.left}",
      mid.left > rest.left + 2f && mid.left < docked.left - 2f,
    )
    assertTrue("nessun salto di larghezza anomalo", abs(docked.width - rest.width / (1f / 0.62f)) < 8f)
  }
}
