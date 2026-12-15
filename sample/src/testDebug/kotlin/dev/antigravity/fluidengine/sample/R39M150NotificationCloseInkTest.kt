@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
 * R39 · M-150 · **La «×» dell'avviso ha sempre un segno.** Nel tema chiaro sopra un contenuto chiaro era un cerchio di
 * vetro bianco senza segno: il glifo aveva la tinta fissa `onSurfaceVariant`, mentre il vetro del tasto (dentro il vetro
 * della card) ha il suo lato. Ora l'inchiostro del glifo è quello del vetro del tasto, come in ogni altro tasto di vetro.
 *
 * Quattro casi, col vetro vero (`Liquid`, catture PixelCopy): tema chiaro e scuro, sopra una pagina bianca e una nera. In
 * ognuno il glifo della «×» deve stare ad almeno **3:1** dal vetro su cui sta (WCAG 1.4.11, elementi grafici di un
 * controllo). Le catture vanno in `build/reports/r39-m150/`.
 *
 * La seconda parte della richiesta (il testo della lista che si legge sotto l'avviso) è misurata con FY-82: qui
 * [testoSottoLAvviso] scrive solo il numero, nel file `testo-sotto.txt`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h720dp-xhdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39M150NotificationCloseInkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/r39-m150")
  private var warmUpWas = true
  private lateinit var host: FluidNotificationHostState
  private lateinit var scope: CoroutineScope

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
    compose.mainClock.autoAdvance = false
    out.mkdirs()
  }

  @After fun stop() {
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

  private enum class Page { White, Black, Text }

  private var shown by mutableStateOf(true)

  private fun install(theme: ThemeMode, page: Page) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = theme, dynamicColorEnabled = false) }) {
        host = rememberFluidNotificationHostState()
        scope = rememberCoroutineScope()
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop)) {
            when (page) {
              Page.White -> Box(Modifier.fillMaxSize().background(Color.White))
              Page.Black -> Box(Modifier.fillMaxSize().background(Color.Black))
              Page.Text -> Column(Modifier.fillMaxSize().background(Color.White)) {
                repeat(24) { i ->
                  BasicText(
                    text = "Riga ${i + 1} · Il testo sotto l'avviso si legge ancora? Posta, mittente, oggetto",
                    style = TextStyle(color = Color.Black, fontSize = 17.sp),
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                    modifier = Modifier.fillMaxWidth().height(34.dp).padding(start = 12.dp, top = 6.dp),
                  )
                }
              }
            }
          }
          if (shown) FluidNotificationHost(host, backdrop = backdrop)
        }
      }
    }
    frames(10)
  }

  private fun publish(title: String = "Sincronizzazione", message: String = "La libreria è aggiornata.") {
    compose.runOnUiThread {
      scope.launch {
        host.show(FluidNotification(id = "sync", title = title, message = message, durationMillis = 600_000L))
      }
    }
  }

  private fun frames(n: Int) {
    repeat(n) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  /** Un disegno vero della finestra ogni 64 ms: la sorgente si registra, la sonda legge, il vetro decide il lato. */
  private fun settle(ms: Long) {
    var left = ms
    while (left > 0) {
      frames(4)
      R39GlassLegibilityBench.capture(compose.activity.window).recycle()
      left -= 64
    }
  }

  private fun closeGlyph(): Rect =
    compose.onNodeWithContentDescription("Chiudi notifica", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

  private fun glyphContrast(theme: ThemeMode, page: Page): Float {
    install(theme, page)
    publish()
    settle(2_000)
    val image = R39GlassLegibilityBench.capture(compose.activity.window, out, "${theme.name.lowercase()}-${page.name.lowercase()}")
    val glyph = closeGlyph()
    val c = R39GlassLegibilityBench.markContrast(image, glyph)
    image.recycle()
    return c
  }

  private fun check(theme: ThemeMode, page: Page) {
    val c = glyphContrast(theme, page)
    val line = "M-150 ${theme.name} su pagina ${page.name}: glifo della «×» a ${"%.2f".format(c)}:1 dal suo vetro"
    File(out, "${theme.name.lowercase()}-${page.name.lowercase()}.txt").writeText(line + "\n")
    println(line)
    assertTrue("$line (minimo 3:1)", c >= 3f)
  }

  @Test fun chiaroSuBianco() = check(ThemeMode.LIGHT, Page.White)
  @Test fun chiaroSuNero() = check(ThemeMode.LIGHT, Page.Black)
  @Test fun scuroSuBianco() = check(ThemeMode.DARK, Page.White)
  @Test fun scuroSuNero() = check(ThemeMode.DARK, Page.Black)

  /** Il testo della lista sotto l'avviso: quanto dettaglio delle lettere passa dalla card (1 = come senza avviso). */
  @Test fun testoSottoLAvviso() {
    shown = true
    install(ThemeMode.LIGHT, Page.Text)
    // Una riga sola e corta: fra la fine del testo dell'avviso e la «×» la card è vuota, e lì si misura la pagina.
    publish(title = "", message = "Ok.")
    settle(2_000)
    val withCard = R39GlassLegibilityBench.capture(compose.activity.window, out, "testo-con-avviso")
    val card = compose.onNodeWithContentDescription("Chiudi notifica", useUnmergedTree = true).fetchSemanticsNode()
      .boundsInWindow
    val d = compose.activity.resources.displayMetrics.density
    // La parte vuota della card a sinistra della «×»: dopo il testo corto dell'avviso, lontano dalla lente del bordo.
    val region = Rect(card.left - 110f * d, card.top - 6f * d, card.left - 12f * d, card.bottom + 6f * d)
    val through = R39GlassLegibilityBench.detail(withCard, region, (3f * d).toInt())
    withCard.recycle()
    compose.runOnUiThread { shown = false }
    settle(500)
    val bare = R39GlassLegibilityBench.capture(compose.activity.window, out, "testo-senza-avviso")
    val reference = R39GlassLegibilityBench.detail(bare, region, (3f * d).toInt())
    bare.recycle()
    val line = "M-150 · testo della lista sotto l'avviso: passa il ${"%.1f".format(through / reference * 100)}% del " +
      "dettaglio delle lettere (regione $region)"
    File(out, "testo-sotto.txt").writeText(line + "\n")
    println(line)
  }
}
