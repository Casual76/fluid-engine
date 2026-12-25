@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R391Optics
import dev.antigravity.fluidengine.sample.isDockedTitle
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * E-155, seguito: il titolo c'è davvero. [R394TitleSeenTest] confronta il codice con se stesso, quindi un titolo che manca sempre gli
 * sfugge; qui si contano i pixel scuri nel riquadro di ogni copia. Una lista da 360 dp sul tablet, col campo di ricerca sempre in alto:
 * il titolo è troncato, e scorrendo la copia grande lascia il posto a quella agganciata.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi", application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class, R391Optics::class])
class R394TitleInkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val screen by lazy { R394Screen(compose) }
  private val top = LazyListState()
  private val lower = LazyListState()
  private var list by mutableStateOf(top)
  private var column by mutableStateOf(360.dp)

  @After fun stop() = screen.close()

  private fun steps(count: Int) = repeat(count) { screen.step() }

  private fun show(hosted: Boolean, still: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      screen.view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides if (still) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current) {
          Box(Modifier.width(column).fillMaxHeight()) {
            if (hosted) FluidPageHost(stack = listOf("pagina"), onBack = {}, modifier = Modifier.fillMaxSize()) { Page() } else Page()
          }
        }
      }
    }
    steps(75)
  }

  @Composable private fun Page() = FluidScreen(title = Title, onBack = {}, listState = list, toolbar = {
    search(FluidSearchSpec.search("", {}, prompt = "Cerca nella posta", placement = FluidSearchPlacement.TopBar, behavior = FluidSearchBehavior.AlwaysVisible))
    item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {}
  }) { items(40) { Box(Modifier.fillMaxWidth().height(64.dp).background(Color(0xFFDDE4F4))) } }

  /**
   * Un fotogramma, e [check] sull'immagine che lo schermo riceve. Sotto carico il banco può non disegnarla (tutta trasparente): non dice
   * niente della pagina, quindi si chiede un altro disegno. Un'immagine disegnata senza titolo invece è un difetto, e resta salvata.
   */
  private fun onScreen(check: (Bitmap) -> Unit) {
    repeat(5) {
      var done = false
      screen.step(look = { screen.photo()?.let { check(it); done = true } })
      if (done) return
      println("INCHIOSTRO foto non disegnata dal banco, registrazione ${screen.records}")
      compose.runOnUiThread { screen.view.invalidate() }
    }
    error("cinque foto di fila non disegnate dal banco")
  }

  private fun save(name: String, image: Bitmap) =
    File(File("build/r394-inchiostro").apply { mkdirs() }, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }

  /** I pixel del tasto indietro: se ci sono, la finestra è stata disegnata e manca solo il titolo. */
  private fun arrow(image: Bitmap) =
    ink(image, compose.onAllNodes(hasContentDescription("Indietro"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInWindow)

  private fun ink(image: Bitmap, box: Rect): Int {
    var ink = 0
    for (y in box.top.toInt().coerceAtLeast(0) until box.bottom.toInt().coerceAtMost(image.height)) {
      for (x in box.left.toInt().coerceAtLeast(0) until box.right.toInt().coerceAtMost(image.width)) {
        val pixel = image.getPixel(x, y)
        if (AndroidColor.red(pixel) + AndroidColor.green(pixel) + AndroidColor.blue(pixel) < Dark) ink++
      }
    }
    return ink
  }

  /** Una copia del titolo: il suo riquadro nella finestra (con le trasformazioni) e i pixel scuri che ci sono dentro. */
  private data class Copy(val box: Rect, val ink: Int)

  private fun copy(docked: Boolean, image: Bitmap): Copy? {
    val matcher = if (docked) isDockedTitle else hasText(Title) and hasAnyAncestor(hasScrollAction())
    val nodes = compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
    if (nodes.isEmpty()) return null
    assertEquals("una copia sola per ruolo", 1, nodes.size)
    val box = nodes.single().boundsInWindow
    return Copy(box, ink(image, box))
  }

  private fun assertDocked(where: String, frames: Int = 6) = repeat(frames) { onScreen { image ->
    val docked = copy(docked = true, image)
    val large = copy(docked = false, image)
    val density = compose.activity.resources.displayMetrics.density
    println("INCHIOSTRO $where n. $it: agganciata $docked grande $large")
    assertTrue("$where n. $it: la copia agganciata c'è", docked != null)
    assertTrue("$where n. $it: il suo riquadro è quello di un titolo: ${docked!!.box}",
      docked.box.width >= 48 * density && docked.box.height in 14 * density..46 * density && docked.box.top >= 0f && docked.box.bottom <= 60 * density)
    if (docked.ink < Enough) save("manca-agganciato-${screen.records}", image)
    assertTrue("$where n. $it: il titolo agganciato si vede: ${docked.ink} pixel scuri, freccia ${arrow(image)}", docked.ink >= Enough)
  } }

  private fun assertLargeOnly(where: String, frames: Int = 6) = repeat(frames) { onScreen { image ->
    val docked = copy(docked = true, image)
    val large = copy(docked = false, image)
    println("INCHIOSTRO $where n. $it: agganciata $docked grande $large")
    val seen = large != null && large.ink >= Enough
    if (!seen) save("manca-grande-${screen.records}", image)
    assertTrue("$where n. $it: il titolo grande si vede: $large, freccia ${arrow(image)}, opacità chiesta ${ownAlpha(docked = false)}", seen)
    assertTrue("$where n. $it: quello agganciato non si vede: $docked", docked == null || docked.ink <= Specks)
  } }

  private fun scroll(delta: Float, frames: Int) = repeat(frames) {
    compose.runOnUiThread { list.dispatchRawDelta(delta) }
    screen.step()
  }

  private fun away() = assertTrue("la lista è scorsa oltre il titolo: ${list.firstVisibleItemIndex}/${list.firstVisibleItemScrollOffset}", list.firstVisibleItemIndex >= 1)

  private fun thereAndBack(hosted: Boolean) {
    show(hosted)
    assertLargeOnly("in cima")
    repeat(2) { turn ->
      scroll(6f, 50); steps(12); away()
      assertDocked("giro $turn, scorsa e ferma")
      scroll(6f, 20); steps(12)
      assertDocked("giro $turn, più giù e ferma")
      scroll(-12f, 60); steps(20)
      assertEquals("di nuovo in cima", 0 to 0, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
      assertLargeOnly("giro $turn, tornata in cima")
    }
  }

  /** L'opacità che una copia chiede per sé nel suo livello: col moto ridotto è 0 o 1, e cambia all'aggancio. Null se la copia non c'è. */
  private fun ownAlpha(docked: Boolean): Float? =
    compose.onAllNodes(if (docked) isDockedTitle else hasText(Title) and hasAnyAncestor(hasScrollAction()), useUnmergedTree = true)
      .fetchSemanticsNodes().singleOrNull()?.let { copy -> R394Screen.layersAbove(copy.layoutNode).firstOrNull { it.first === copy.layoutNode }?.second?.alpha }

  /** Col moto ridotto lo scambio è secco: la prima immagine in cui la copia grande è spenta ha già quella agganciata, e prima no. */
  private fun reduced(hosted: Boolean) {
    show(hosted, still = true)
    assertLargeOnly("ridotto, in cima", frames = 2)
    var before = 0
    var after = 0
    repeat(90) { frame ->
      compose.runOnUiThread { list.dispatchRawDelta(2f) }
      onScreen { image ->
        val large = ownAlpha(docked = false)
        val docked = copy(docked = true, image)
        if (large == null || large == 0f) {
          if (after++ == 0) println("INCHIOSTRO ridotto, scambio al fotogramma $frame: agganciata $docked")
          assertTrue("ridotto, fotogramma $frame, ${after}ª immagine dopo l'aggancio: la copia agganciata si vede: $docked", docked != null && docked.ink >= Enough)
        } else {
          before++
          // Qui il titolo grande sta passando sotto la barra, nello stesso riquadro: i pixel non dicono di chi sono, l'opacità sì.
          val early = ownAlpha(docked = true)
          assertTrue("ridotto, fotogramma $frame: prima dell'aggancio si vede solo la grande, l'altra chiede $early", early == null || early == 0f)
        }
      }
    }
    assertTrue("ridotto: la strada passa per l'aggancio ($before prima, $after dopo)", before > 5 && after > 5)
    scroll(-200f, 2); steps(6)
    assertLargeOnly("ridotto, tornata in cima", frames = 2)
  }

  /** Nello stesso albero cambia lo stato della lista, da una in cima a una già scorsa e viceversa: il titolo segue la lista nuova. */
  private fun swap(hosted: Boolean) {
    show(hosted)
    list = lower; steps(30)
    scroll(6f, 60); steps(12); away()
    assertDocked("seconda lista, scorsa", frames = 2)
    list = top; steps(30)
    assertLargeOnly("prima lista, in cima", frames = 2)
    list = lower; steps(30); away()
    assertDocked("di nuovo la seconda", frames = 3)
  }

  /** La colonna si allarga e si restringe a lista scorsa: il titolo agganciato resta. */
  private fun resize(hosted: Boolean) {
    show(hosted)
    scroll(6f, 60); steps(12); away()
    assertDocked("stretta", frames = 2)
    column = 900.dp; steps(45)
    assertDocked("larga", frames = 2)
    column = 360.dp; steps(45)
    assertDocked("di nuovo stretta", frames = 3)
  }

  @Test fun andataERitorno() = thereAndBack(hosted = false)
  @Test fun andataERitornoConHost() = thereAndBack(hosted = true)
  @Test fun motoRidotto() = reduced(hosted = false)
  @Test fun motoRidottoConHost() = reduced(hosted = true)
  @Test fun cambiaLista() = swap(hosted = false)
  @Test fun cambiaListaConHost() = swap(hosted = true)
  @Test fun cambiaLarghezza() = resize(hosted = false)
  @Test fun cambiaLarghezzaConHost() = resize(hosted = true)

  private companion object {
    const val Title = "Posta in arrivo"
    /** Somma dei tre canali: il testo del titolo è quasi nero, pagina, righe e vetro sono chiari. */
    const val Dark = 330
    /** I pixel scuri di «Posta i…» a 240 dpi sono più di mille; una riga di puntini o un'ombra restano molto sotto. */
    const val Enough = 400
    const val Specks = 20
  }
}
