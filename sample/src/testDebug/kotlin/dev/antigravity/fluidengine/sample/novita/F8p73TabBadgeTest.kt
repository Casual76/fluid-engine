package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.catalog.DrawerAndTabsDemo
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidStandaloneAnchor
import dev.antigravity.fluidengine.ui.fluid.FluidTabBadge
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.73 · Il pallino della scheda (`FluidTabBadge.Dot`) per Pampa Mail.
 *
 * **M-85 · Intero.** Sull'emulatore Mail vedeva un quarto di cerchio, i lati in alto e a destra dritti: il pallino sta
 * sopra l'angolo dell'icona e sporge di 2 dp, e lo strato con cui la scheda non scelta entra (la dissolvenza con la
 * sfocatura, anche a riposo) lo ritagliava ai bordi dell'icona. La prova è di pixel: la stessa barra con e senza il
 * segno, la differenza è il pallino, e il suo riquadro deve essere largo e alto quanto il pallino (8 dp), non 6.
 *
 * **M-86 · Anche a pillola ripiegata**, quando l'app lo chiede: nella galleria («Pannello laterale e schede», la pillola
 * a tre zone) il pallino della Chat si vede sull'icona della scheda ripiegata.
 *
 * Le catture (prima e dopo) finiscono in `sample/build/catture-f8p73/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-xhdpi")
class F8p73TabBadgeTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var bar: FluidFloatingTabBarScrollConnection
  private var badge by mutableStateOf<FluidTabBadge?>(FluidTabBadge.Dot)
  private var selected by mutableStateOf("mail")

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(theme: ThemeMode = ThemeMode.LIGHT, classic: Boolean = false) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.setContent {
      CompositionLocalProvider(LocalFluidGlassModel provides if (classic) FluidGlassModel.Classic else FluidGlassModel.Liquid) {
        FluidTheme(settings = remember { EngineSettings(themeMode = theme) }) {
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          bar = scroll
          val backdrop = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.background))
            FluidFloatingTabBar(
              selectedTabKey = selected,
              scrollConnection = scroll,
              backdrop = backdrop,
              modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 16.dp).testTag("barra"),
            ) {
              tab(key = "mail", title = { Text("Posta") }, icon = { Icon(Icons.Rounded.Inbox, null) }, onClick = { selected = "mail" })
              tab(key = "search", title = { Text("Cerca") }, icon = { Icon(Icons.Rounded.Search, null) }, onClick = { selected = "search" })
              tab(key = "chat", title = { Text("Chat") }, icon = { Icon(Icons.Rounded.Forum, null) }, badge = badge,
                onClick = { selected = "chat" })
              standaloneTab(key = "write", icon = { Icon(Icons.Rounded.Edit, "Scrivi") }, anchor = FluidStandaloneAnchor.PinnedEnd,
                onClick = {})
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  // --- Pixel --------------------------------------------------------------------------------------------------------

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

  /** Il riquadro dei pixel che cambiano fra [a] e [b] (più di 40 su 255 in un canale), o null. */
  private fun changed(a: Bitmap, b: Bitmap): android.graphics.Rect? {
    var left = Int.MAX_VALUE
    var top = Int.MAX_VALUE
    var right = -1
    var bottom = -1
    for (y in 0 until a.height) for (x in 0 until a.width) {
      val p = a.getPixel(x, y)
      val q = b.getPixel(x, y)
      val d = maxOf(
        abs((p shr 16 and 0xff) - (q shr 16 and 0xff)),
        abs((p shr 8 and 0xff) - (q shr 8 and 0xff)),
        abs((p and 0xff) - (q and 0xff)),
      )
      if (d > 40) {
        left = minOf(left, x); top = minOf(top, y); right = maxOf(right, x); bottom = maxOf(bottom, y)
      }
    }
    return if (right < 0) null else android.graphics.Rect(left, top, right + 1, bottom + 1)
  }

  private fun save(name: String, bitmap: Bitmap, crop: android.graphics.Rect? = null, zoom: Int = 1) {
    val dir = File("build/catture-f8p73").apply { mkdirs() }
    var out = if (crop == null) bitmap else Bitmap.createBitmap(bitmap, crop.left, crop.top, crop.width(), crop.height())
    if (zoom > 1) out = Bitmap.createScaledBitmap(out, out.width * zoom, out.height * zoom, false)
    File(dir, "$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** Il pallino disegnato: la barra col segno contro la stessa barra senza. */
  private fun dotOnTheBar(tag: String): android.graphics.Rect {
    val region = compose.onNodeWithTag("barra").fetchSemanticsNode().boundsInWindow
    val with = capture(region)
    val keep = badge
    compose.runOnIdle { badge = null }
    compose.waitForIdle()
    val without = capture(region)
    compose.runOnIdle { badge = keep }
    compose.waitForIdle()
    val dot = changed(with, without)
    assertNotNull("$tag: il pallino non si vede", dot)
    val around = android.graphics.Rect(dot!!).apply { inset(-(12 * density).roundToInt(), -(12 * density).roundToInt()) }
    around.intersect(0, 0, with.width, with.height)
    save("pallino-$tag", with, around, zoom = 6)
    return dot
  }

  private fun assertWhole(tag: String, dot: android.graphics.Rect) {
    val side = 8 * density
    // Tagliato ai bordi dell'icona (il centro sta 2 dp dentro l'angolo) resta un riquadro di 6 dp per 6.
    assertTrue("$tag: il pallino è largo ${dot.width() / density} dp, deve essere intero (8 dp): $dot",
      dot.width() >= side - 1.5f * density)
    assertTrue("$tag: il pallino è alto ${dot.height() / density} dp, deve essere intero (8 dp): $dot",
      dot.height() >= side - 1.5f * density)
  }

  // --- M-85 ---------------------------------------------------------------------------------------------------------

  @Test
  fun ilPallinoEInteroSullaSchedaNonScelta() {
    show()
    assertWhole("chiaro, non scelta", dotOnTheBar("chiaro-non-scelta"))
  }

  @Test
  fun ilPallinoEInteroSullaSchedaScelta() {
    selected = "chat"
    show()
    assertWhole("chiaro, scelta", dotOnTheBar("chiaro-scelta"))
  }

  @Test
  fun ilPallinoEInteroAlBuio() {
    show(theme = ThemeMode.DARK)
    assertWhole("scuro, non scelta", dotOnTheBar("scuro-non-scelta"))
  }

  @Test
  fun ilPallinoEInteroColVetroDiPrima() {
    show(classic = true)
    assertWhole("Classic, non scelta", dotOnTheBar("classic-non-scelta"))
  }

  // --- M-86: il segno che chiede di vedersi anche ripiegato ---------------------------------------------------------

  private fun fold() {
    compose.runOnIdle { bar.inline() }
    compose.waitForIdle()
  }

  private fun state(text: String): String? = compose.onNodeWithText(text).fetchSemanticsNode().config
    .getOrNull(SemanticsProperties.StateDescription)

  @Test
  fun ripiegataIlPallinoDiUnAltraSchedaStaSullaSchedaRipiegata() {
    badge = FluidTabBadge(showsWhenFolded = true)
    show()
    fold()
    val dot = dotOnTheBar("ripiegata-altra-scheda")
    assertWhole("ripiegata", dot)
    // Sull'icona della scheda ripiegata, nel suo angolo alto di fine.
    val tab = compose.onNodeWithText("Posta").fetchSemanticsNode().boundsInWindow
    val barTop = compose.onNodeWithTag("barra").fetchSemanticsNode().boundsInWindow
    val center = (dot.exactCenterX() + barTop.left) to (dot.exactCenterY() + barTop.top)
    assertTrue("il pallino sta sulla scheda ripiegata: $center in $tab", center.first in tab.left..tab.right &&
      center.second in tab.top..tab.bottom)
    assertTrue("nella metà di fine", center.first > tab.center.x && center.second < tab.center.y)
    assertEquals("TalkBack lo dice sulla scheda ripiegata", "Novità in un'altra scheda", state("Posta"))
  }

  @Test
  fun ripiegataIlSegnoDellaSchedaStessaSiDiceConLaSuaFrase() {
    selected = "chat"
    badge = FluidTabBadge(count = 3, showsWhenFolded = true)
    show()
    fold()
    assertWhole("ripiegata, segno suo", dotOnTheBar("ripiegata-segno-suo"))
    assertEquals("3 novità", state("Chat"))
  }

  @Test
  fun ripiegataLaFraseDellAppVince() {
    badge = FluidTabBadge(showsWhenFolded = true, contentDescription = "Messaggio di Anna nella Chat")
    show()
    fold()
    assertEquals("Messaggio di Anna nella Chat", state("Posta"))
  }

  @Test
  fun diSerieRipiegataIlSegnoNonCe() {
    show()
    fold()
    val region = compose.onNodeWithTag("barra").fetchSemanticsNode().boundsInWindow
    val with = capture(region)
    compose.runOnIdle { badge = null }
    compose.waitForIdle()
    assertEquals("FluidTabBadge.Dot di serie: ripiegata niente pallino", null, changed(with, capture(region)))
    assertEquals(null, state("Posta"))
  }

  // --- La galleria: «Pannello laterale e schede», la pillola a tre zone -------------------------------------------

  private fun showGallery() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
          Box(Modifier.padding(16.dp)) { DrawerAndTabsDemo() }
        }
      }
    }
    compose.waitForIdle()
  }

  /** La fascia in basso del palco della pillola, dove sta la barra. */
  private fun pillStageBottom(): Rect {
    val stage = compose.onNodeWithTag("pill-stage").fetchSemanticsNode().boundsInWindow
    return Rect(stage.left, stage.bottom - 110 * density, stage.right, stage.bottom)
  }

  private fun toggleBadge() {
    compose.onAllNodesWithText("Spegni il segno").fetchSemanticsNodes().let { if (it.isNotEmpty()) {
      compose.onAllNodesWithText("Spegni il segno")[0].performClick()
    } else {
      compose.onAllNodesWithText("Accendi il segno")[0].performClick()
    } }
    compose.waitForIdle()
  }

  // Il tasto del segno cambia scritta e larghezza, e la fila dei tasti sopra il palco può andare a capo: il palco si
  // sposta. Le due catture si fanno sul palco rimisurato, nello stesso punto del palco.

  @Test
  fun nellaGalleriaIlPallinoDellaChatEIntero() {
    showGallery()
    val with = capture(pillStageBottom())
    save("galleria-pillola-aperta", with)
    toggleBadge()
    val without = capture(pillStageBottom())
    val dot = changed(with, without)
    assertNotNull("il pallino della Chat non si vede", dot)
    val around = android.graphics.Rect(dot!!).apply { inset(-(14 * density).roundToInt(), -(14 * density).roundToInt()) }
    around.intersect(0, 0, with.width, with.height)
    save("galleria-pallino-aperta", with, around, zoom = 6)
    assertWhole("galleria, aperta", dot)
  }

  // --- M-86 ---------------------------------------------------------------------------------------------------------

  @Test
  fun nellaGalleriaIlPallinoSiVedeAPillolaRipiegata() {
    showGallery()
    compose.onAllNodesWithText("Ripiega")[0].performClick()
    compose.waitForIdle()
    val with = capture(pillStageBottom())
    save("galleria-pillola-ripiegata", with)
    toggleBadge()
    val without = capture(pillStageBottom())
    val dot = changed(with, without)
    assertNotNull("a pillola ripiegata il pallino della Chat non si vede (M-86)", dot)
    val around = android.graphics.Rect(dot!!).apply { inset(-(18 * density).roundToInt(), -(18 * density).roundToInt()) }
    around.intersect(0, 0, with.width, with.height)
    save("galleria-pallino-ripiegata", with, around, zoom = 6)
    assertWhole("galleria, ripiegata", dot)
  }
}
