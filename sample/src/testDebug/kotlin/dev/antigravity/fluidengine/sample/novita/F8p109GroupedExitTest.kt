@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidMenuLayerProbe
import dev.antigravity.fluidengine.ui.fluid.FluidMenuProbeFrame
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
 * F8.109 · M-115 di Pampa Mail: «Archivia» dal menu contestuale di una riga di [fluidGroupedItems]. Nelle catture di Mail
 * (`v02-fotogrammi-2`, seconda fila) il menu è già chiuso e la card della riga (la sua immagine sollevata, bianca con
 * l'ombra) è tornata al suo posto ma non ha ancora finito l'uscita, quando Mail toglie la riga; la card si dissolveva lì,
 * per 180 ms, **sopra** la riga sotto che sale al suo posto: i testi delle due righe uno sopra l'altro.
 *
 * La riga che esce ha un segno rosso pieno (la sua icona), le altre grigio. Fotogramma per fotogramma, dal momento della
 * rimozione, si contano i pixel rossicci (anche a metà dissolvenza) **dentro il riquadro della riga che sale** («Mail 4»):
 * la riga che sale ha un fondo pieno, e la riga tolta esce sotto di lei (la lista disegna sotto le righe che escono),
 * quindi un pixel rosso lì è la card disegnata sopra. Devono essere zero:
 * - la riga tolta **quando la card è tornata al suo posto** (il caso di Mail): la sonda del layer dei menu dice quando il
 *   viaggio di ritorno è finito, e la voce è ancora nell'host;
 * - la riga tolta **nel momento della scelta**, mentre il menu si chiude;
 * - una riga tolta dall'app **senza menu** (la guardia: la lista la fa uscire sotto le altre già sulla base).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-mdpi")
class F8p109GroupedExitTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val mails = mutableStateListOf<Int>()
  private var removeOnClick = true
  private lateinit var host: FluidGlassModalHostState
  private val frames = ArrayList<FluidMenuProbeFrame>()

  @Before fun start() {
    FluidMenuLayerProbe.onFrame = { frames += it }
  }

  @After fun stop() {
    FluidMenuLayerProbe.onFrame = null
  }

  private fun step(ms: Int) {
    repeat(ms / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Composable
  private fun Mail(id: Int) {
    FluidListRow(
      title = "Mail $id",
      subtitle = "Un messaggio della casella",
      leading = { Box(Modifier.size(19.dp).background(if (id == 3) Color.Red else Color.Gray)) },
      onClick = {},
      contextActions = { listOf(FluidContextAction("Archivia", onClick = { if (removeOnClick) mails.remove(id) })) },
    )
  }

  private fun show() {
    mails.clear()
    mails.addAll(0 until 12)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val chrome = rememberFluidChromeController()
      val scrollToTop = remember { FluidScrollToTopBus() }
      val modals = rememberFluidGlassModalHostState()
      host = modals
      val fallback = rememberGlassBackdrop()
      val backdrop = chrome.activeBackdrop.value ?: fallback
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(controller = chrome, bottomInset = 0.dp, scrollToTop = scrollToTop) {
              Box(Modifier.fillMaxSize().fluidChromePages().fluidGlassModalObscured()) {
                LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState(), contentPadding = PaddingValues(16.dp)) {
                  fluidGroupedItems(items = mails, key = { "mail-$it" }) { id -> Mail(id) }
                }
              }
            }
            // L'host disegnato davvero (in F8p39 non disegna niente): la card sollevata deve vedersi.
            FluidGlassModalHost(state = modals, backdrop = backdrop)
          }
        }
      }
    }
    step(256)
  }

  private fun row(text: String): Rect? = compose.onAllNodesWithText(text).fetchSemanticsNodes().firstOrNull()?.let {
    Rect(it.positionInRoot.x, it.positionInRoot.y, it.positionInRoot.x + it.size.width, it.positionInRoot.y + it.size.height)
  }

  private fun capture(rect: Rect): IntArray {
    val region = android.graphics.Rect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(),
      rect.bottom.roundToInt())
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, region, bitmap, { assertEquals(PixelCopy.SUCCESS, it) },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    bitmap.recycle()
    return pixels
  }

  /** I pixel rossicci: il segno rosso anche a metà dissolvenza sopra un fondo chiaro o grigio. */
  private fun red(rect: Rect): Int = capture(rect).count { px ->
    val r = px shr 16 and 0xff; val g = px shr 8 and 0xff; val b = px and 0xff
    r - g > 40 && r - b > 40
  }

  /** I pixel rossi nel riquadro della riga che sale, fotogramma per fotogramma, per [count] fotogrammi. */
  private fun watch(count: Int): List<Int> = List(count) {
    step(16)
    row("Mail 4")?.let { red(it.deflate(1f)) } ?: 0
  }

  private fun assertNoOverlap(label: String, seen: List<Int>) {
    println("F8p109GroupedExit $label: pixel rossi sopra la riga che sale ${seen.joinToString()}")
    assertTrue("la riga tolta non è uscita", 3 !in mails)
    assertTrue("$label: la riga che esce si vede sopra la riga che sale (${seen.joinToString()})", seen.all { it == 0 })
  }

  /** Apre il menu della terza mail col tocco lungo e lo lascia aperto. */
  private fun openMenu() {
    val at = row("Mail 3")!!.center
    compose.onRoot().performTouchInput { down(at) }
    var waited = 0
    while (compose.onAllNodesWithText("Archivia").fetchSemanticsNodes().isEmpty()) {
      step(16)
      waited += 16
      assertTrue("il menu non si apre", waited < 2_000)
    }
    compose.onRoot().performTouchInput { up() }
    step(1_200)
  }

  private fun tapArchive() {
    val target = compose.onNodeWithText("Archivia").fetchSemanticsNode().boundsInRoot.center
    frames.clear()
    compose.onRoot().performTouchInput {
      down(target)
      up()
    }
  }

  @Test fun `l'app toglie la riga senza menu e la riga che esce sta sotto quella che sale`() {
    show()
    assertTrue("il segno rosso della riga 3 si vede", red(row("Mail 3")!!) > 100)
    assertEquals("a riposo niente rosso sulla riga 4", 0, red(row("Mail 4")!!.deflate(1f)))
    compose.runOnIdle { mails.remove(3) }
    assertNoOverlap("rimozione senza menu", watch(50))
  }

  @Test fun `Archivia nel momento della scelta e la card non resta sopra la riga che sale`() {
    show()
    openMenu()
    removeOnClick = true
    tapArchive()
    assertNoOverlap("Archivia nel momento della scelta", watch(50))
  }

  @Test fun `Archivia con la card tornata al suo posto e la card non resta sopra la riga che sale`() {
    show()
    val slot = row("Mail 3")!!
    openMenu()
    removeOnClick = false
    tapArchive()
    // Il viaggio di ritorno della card finito (la sonda dice chiuso e a zero), con la voce ancora nell'host: Mail toglie
    // la riga a questo punto.
    var waited = 0
    while (frames.lastOrNull()?.let { !it.visible && it.progress <= 0.001f } != true) {
      step(16)
      waited += 16
      assertTrue("la card non torna al suo posto", waited < 2_000)
    }
    val waiting = compose.runOnIdle { host.entries.isNotEmpty() }
    val home = red(slot)
    println("F8p109GroupedExit card a casa dopo $waited ms: voce ancora nell'host $waiting, pixel rossi al suo posto $home")
    assertTrue("la card a casa non si vede ($home pixel rossi al posto della riga)", home > 100)
    compose.runOnIdle { mails.remove(3) }
    val seen = watch(50)
    assertTrue("la voce del menu era già uscita: il caso di Mail non si è dato", waiting)
    assertNoOverlap("Archivia con la card a casa", seen)
  }
}
