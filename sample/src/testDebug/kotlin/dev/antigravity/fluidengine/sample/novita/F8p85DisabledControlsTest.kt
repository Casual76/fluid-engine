package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHomeMark
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaUnavailable
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.aiui.chat.FluidPillAction
import dev.antigravity.fluidengine.aiui.chat.FluidSmallAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRangeSlider
import dev.antigravity.fluidengine.ui.fluid.FluidRulerDial
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrubber
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSlider
import dev.antigravity.fluidengine.ui.fluid.FluidStepper
import dev.antigravity.fluidengine.ui.fluid.FluidSwitch
import dev.antigravity.fluidengine.ui.fluid.FluidWheelPicker
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferTags
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.85 · Un controllo spento, o che si spegne, dentro una `FluidScreen` **non ha un fotogramma vuoto** (il seguito di
 * F8.80, `F8p80NeroAssolutoTest`, per gli altri controlli che si sbiadivano con `Modifier.alpha(if (enabled) …)`).
 *
 * Per ogni controllo, quattro cambi, un fotogramma alla volta (16 ms). A ogni fotogramma si contano i pixel d'inchiostro
 * nel posto del controllo, presi dalla finestra con `PixelCopy`: quelli diversi dallo stesso fotogramma **senza il
 * controllo** (lo stesso cambio rifatto col posto svuotato; dove non si può svuotare, il fondo ai lati). Un fotogramma è
 * vuoto se ha meno della metà dell'inchiostro del più povero fra il prima e il dopo. Sulla base `068bfe1` cadono tutte
 * salvo il tasto di un avviso, che non ne soffriva.
 *
 * Le pagine sono piatte (senza fondale), perché il difetto c'è lo stesso e sotto Robolectric il vetro costa cento volte
 * tanto; il chip e lo stepper di vetro, che hanno un disegno a parte, e il segmentato stanno su una pagina di vetro. Ogni corsa scrive i numeri in `build/f8-85/misura.txt` e le immagini del primo fotogramma e
 * del riposo in `build/f8-85/fotogrammi/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xhdpi")
class F8p85DisabledControlsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var mode by mutableStateOf(ThemeMode.LIGHT)
  private var enabled by mutableStateOf(true)

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) { frame(); left -= 16 }
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy $result" }
    return image
  }

  /**
   * A riposo. Sotto Robolectric la finestra si disegna solo quando la si cattura: il primo disegno dopo un cambio (quello
   * che può uscire vuoto) si consuma con una cattura a perdere, altrimenti finirebbe nella misura «a riposo».
   */
  private fun rest(ms: Long) {
    advance(ms)
    capture()
    frame()
  }

  private val density get() = compose.activity.resources.displayMetrics.density

  /** I limiti, in pixel della finestra, del posto marcato [tag]. */
  private fun tagBounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

  private class Shot(val pixels: IntArray, val width: Int, val height: Int)

  private fun shot(image: Bitmap, bounds: Rect): Shot {
    val left = bounds.left.toInt().coerceIn(0, image.width - 1)
    val top = bounds.top.toInt().coerceIn(0, image.height - 1)
    val width = (bounds.right.toInt().coerceAtMost(image.width) - left).coerceAtLeast(8)
    val height = (bounds.bottom.toInt().coerceAtMost(image.height) - top).coerceAtLeast(1)
    val pixels = IntArray(width * height)
    image.getPixels(pixels, 0, width, left, top, width, height)
    return Shot(pixels, width, height)
  }

  private fun distance(a: Int, b: Int): Int =
    abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b))

  /** I pixel d'inchiostro di [seen]: quelli diversi da [empty], lo stesso riquadro e lo stesso momento senza il controllo. */
  private fun ink(seen: Shot, empty: Shot): Int {
    check(seen.pixels.size == empty.pixels.size) { "il riquadro ha cambiato misura" }
    return seen.pixels.indices.count { distance(seen.pixels[it], empty.pixels[it]) > 12 }
  }

  /**
   * Per i due posti dove il controllo non si può nascondere (il tasto di un avviso, la barra di un trasferimento): i pixel
   * diversi dal fondo della loro riga, preso nella prima e nell'ultima colonna ([leftOnly]: solo nella prima).
   */
  private fun inkOnGround(seen: Shot, leftOnly: Boolean): Int {
    var n = 0
    for (y in 0 until seen.height) {
      val a = seen.pixels[y * seen.width]
      val b = if (leftOnly) a else seen.pixels[y * seen.width + seen.width - 1]
      for (x in 1 until seen.width - 1) {
        val t = x.toFloat() / seen.width
        val ground = Color.rgb(
          (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
          (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
          (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
        )
        if (distance(seen.pixels[y * seen.width + x], ground) > 18) n++
      }
    }
    return n
  }

  /** Il controllo non si disegna: il posto vuoto, per il riferimento della misura. */
  private var hidden by mutableStateOf(false)

  private fun save(image: Bitmap, bounds: Rect, folder: String, name: String) {
    val margin = (8 * density).toInt()
    val left = (bounds.left.toInt() - margin).coerceIn(0, image.width - 1)
    val top = (bounds.top.toInt() - margin).coerceIn(0, image.height - 1)
    val right = (bounds.right.toInt() + margin).coerceIn(left + 1, image.width)
    val bottom = (bounds.bottom.toInt() + margin).coerceIn(top + 1, image.height)
    val dir = File("build/f8-85/$folder").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use {
      Bitmap.createBitmap(image, left, top, right - left, bottom - top).compress(Bitmap.CompressFormat.PNG, 100, it)
    }
  }

  private class Change(val name: String, val from: Pair<ThemeMode, Boolean>, val to: Pair<ThemeMode, Boolean>)

  private val changes = listOf(
    Change("si-spegne", ThemeMode.LIGHT to true, ThemeMode.LIGHT to false),
    Change("spento-verso-scuro", ThemeMode.LIGHT to false, ThemeMode.DARK to false),
    Change("spento-verso-chiaro", ThemeMode.DARK to false, ThemeMode.LIGHT to false),
    Change("si-spegne-col-tema", ThemeMode.DARK to true, ThemeMode.LIGHT to false),
  )

  /** Le immagini di un cambio: a riposo prima, i fotogrammi, a riposo dopo. */
  private class Run(val before: Shot, val frames: List<Shot>, val settled: Shot)

  private fun run(change: Change, bounds: () -> Rect, saveAs: String?): Run {
    mode = change.from.first
    enabled = change.from.second
    rest(RestMillis)
    val before = shot(capture(), bounds())
    mode = change.to.first
    enabled = change.to.second
    val frames = mutableListOf<Shot>()
    for (i in 0 until FrameCount) {
      frame()
      val image = capture()
      if (i == 0 && saveAs != null) save(image, bounds(), "fotogrammi", "$saveAs-primo")
      frames += shot(image, bounds())
    }
    rest(RestMillis)
    val image = capture()
    if (saveAs != null) save(image, bounds(), "fotogrammi", "$saveAs-riposo")
    return Run(before, frames, shot(image, bounds()))
  }

  /**
   * Compone [content] e, per ogni cambio, lascia riposare, cambia e conta l'inchiostro in [bounds] per [FrameCount]
   * fotogrammi. Se il posto si può svuotare ([canHide]) lo stesso cambio si fa prima senza il controllo, e ogni fotogramma
   * si confronta col suo gemello vuoto; altrimenti il fondo è quello ai lati ([leftGroundOnly]).
   */
  private fun steady(
    name: String,
    bounds: () -> Rect = { tagBounds(Place) },
    canHide: Boolean = true,
    leftGroundOnly: Boolean = false,
    content: @Composable () -> Unit,
  ) {
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    advance(RestMillis)
    val log = File("build/f8-85/misura.txt").apply { parentFile?.mkdirs() }
    val failures = mutableListOf<String>()
    for (change in changes) {
      val empty = if (canHide) {
        hidden = true
        run(change, bounds, saveAs = null).also { hidden = false }
      } else {
        null
      }
      val seen = run(change, bounds, saveAs = "$name-${change.name}")
      val before = if (empty != null) ink(seen.before, empty.before) else inkOnGround(seen.before, leftGroundOnly)
      val settled = if (empty != null) ink(seen.settled, empty.settled) else inkOnGround(seen.settled, leftGroundOnly)
      val frames = seen.frames.mapIndexed { i, shot ->
        if (empty != null) ink(shot, empty.frames[i]) else inkOnGround(shot, leftGroundOnly)
      }
      val floor = minOf(before, settled)
      val worst = frames.indexOf(frames.min())
      val blank = frames.min() < floor * 0.5
      log.appendText("$name | ${change.name} | prima=$before riposo=$settled minimo=${frames.min()} al=$worst " +
        "${if (blank) "VUOTO" else "ok"} | $frames\n")
      if (floor < 60) failures += "${change.name}: troppo poco inchiostro per misurare (prima $before, riposo $settled)"
      else if (blank) failures += "${change.name}: il fotogramma $worst ha ${frames[worst]} pixel contro $floor"
    }
    assertTrue("$name: $failures", failures.isEmpty())
  }

  /** Il posto di un controllo: svuotabile, per il riferimento della misura. */
  private fun Modifier.hideable(): Modifier = drawWithContent { if (!hidden) drawContent() }

  private fun settings() = EngineSettings(themeMode = mode, dynamicColorEnabled = false)

  @Composable
  private fun Themed(content: @Composable () -> Unit) = FluidTheme(settings = settings(), systemBars = false, content = content)

  /** Una `FluidScreen` col [content] in un gruppo, piatto (senza fondale) o di vetro (col fondale). */
  @Composable
  private fun Page(glass: Boolean, content: @Composable () -> Unit) = Themed {
    FluidScreen(title = "Prova", ambient = if (glass) remember { FluidAmbient(tone = FluidHeroTone.Primary) } else null) {
      item(key = "g") { FluidListGroup(glass = glass) { content() } }
    }
  }

  /** Il controllo nel suo posto: un riquadro con 16 dp d'aria, che è il fondo della misura. */
  private fun control(name: String, glass: Boolean = false, content: @Composable (Boolean) -> Unit) = steady(name) {
    Page(glass) { Box(Modifier.fillMaxWidth().testTag(Place).padding(16.dp).hideable()) { content(enabled) } }
  }

  @Test fun `pulsante pieno`() = control("pulsante") { FluidButton("Salva le modifiche", {}, enabled = it, fillWidth = true) }

  @Test fun `pulsante semplice`() = control("pulsante-semplice") {
    FluidButton("Salva le modifiche", {}, enabled = it, style = FluidButtonStyle.Plain, fillWidth = true)
  }

  @Test fun `segmentato`() = control("segmentato", glass = true) {
    FluidSegmentedControl(listOf("Giorno", "Mese", "Anno"), "Mese", {}, enabled = it) { o -> o }
  }

  @Test fun `chip di vetro`() = control("chip-vetro", glass = true) { FluidChip("Recenti e preferiti", true, {}, enabled = it) }

  @Test fun `chip piatto`() = control("chip-piatto") { FluidChip("Recenti e preferiti", true, {}, enabled = it) }

  @Test fun `azione della capsula`() = control("capsula-azione") {
    FluidCapsuleAction(FluidIcons.Close, "Chiudi", {}, enabled = it)
  }

  @Test fun `tasto tondo di vetro`() = control("tasto-tondo") {
    FluidGlassIconButton({}, enabled = it) { FluidIcon(FluidIcons.Close, null) }
  }

  @Test fun `tasto di vetro con le parole`() = control("tasto-vetro") { FluidGlassButton("Salva le modifiche", {}, enabled = it) }

  @Test fun `cursore`() = control("cursore") { FluidSlider(0.4f, {}, enabled = it) }

  @Test fun `cursore a due maniglie`() = control("cursore-doppio") { FluidRangeSlider(0.2f..0.7f, {}, enabled = it) }

  @Test fun `righello`() = control("righello") { FluidRulerDial(value = 10f, onValueChange = {}, enabled = it) }

  @Test fun `barra del lettore`() = control("scrubber") { FluidScrubber(position = 0.4f, onSeek = {}, enabled = it) }

  @Test fun `stepper di vetro`() = control("stepper-vetro", glass = true) { FluidStepper(3, {}, enabled = it) }

  @Test fun `stepper piatto`() = control("stepper-piatto") { FluidStepper(3, {}, enabled = it) }

  @Test fun `interruttore`() = control("interruttore") { FluidSwitch(checked = true, onCheckedChange = {}, enabled = it) }

  @Test fun `ruota`() = control("ruota") {
    FluidWheelPicker(count = 12, selected = 4, onSelectedChange = {}, label = { i -> "Voce ${i + 1}" }, enabled = it)
  }

  @Test fun `card spenta`() = steady("card") {
    Themed {
      FluidScreen(title = "Prova") {
        item(key = "c") {
          FluidCard(enabled = enabled) {
            Box(Modifier.fillMaxWidth().testTag(Place).padding(16.dp).hideable()) { Text("Il contenuto della card che si spegne") }
          }
        }
      }
    }
  }

  @Test fun `azione piccola di Aria`() = control("aria-azione") {
    FluidSmallAction(FluidIcons.Close, "Togli", {}, enabled = it)
  }

  @Test fun `azione a pillola di Aria`() = control("aria-pillola") { FluidPillAction(FluidIcons.Close, "Riprova", {}, enabled = it) }

  @Test fun `la Perla di Aria al suo posto`() = control("aria-perla") {
    val state = rememberFluidAskAriaState()
    FluidAskAriaHomeMark(state, size = 40.dp, unavailable = if (it) null else FluidAskAriaUnavailable("Qui non si può"))
  }

  @Test fun `tasto di un avviso`() {
    steady("avviso", canHide = false, bounds = {
      val text = compose.onNodeWithText("Continua", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
      Rect(text.left - 16 * density, text.top, text.right + 16 * density, text.bottom)
    }) {
      Themed {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop)) {
              FluidScreen(title = "Prova") {
                item(key = "g") { Text("La pagina sotto l'avviso") }
              }
              FluidAlert(
                onDismissRequest = {}, title = "Un avviso",
                actions = listOf(
                  FluidAlertAction("Annulla", {}),
                  FluidAlertAction("Continua", {}, enabled = enabled),
                ),
              )
            }
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
  }

  /** La riga dei trasferimenti non «si spegne»: la sua barra si attenua quando il lavoro non è in corso. */
  @Test fun `la barra di un trasferimento che si ferma`() =
    steady("trasferimento", bounds = ::barBounds, canHide = false, leftGroundOnly = true) {
    Themed {
      val controls = remember {
        object : FluidTransferControls {
          override fun pause(id: String) = Unit
          override fun resume(id: String) = Unit
          override fun retry(id: String) = Unit
          override fun force(id: String) = Unit
          override fun cancel(id: String) = Unit
          override fun clearFinished() = Unit
        }
      }
      val state = if (enabled) FluidTransferState.Running else FluidTransferState.Paused
      FluidTransfersPage(
        items = listOf(FluidTransferItem("a", "Film.mp4", FluidTransferDirection.Download, state, 40_000_000L, 100_000_000L)),
        controls = controls,
      )
    }
  }

  private var band: Pair<Float, Float>? = null

  /**
   * La fascia della barra nella riga del trasferimento, dalla colonna delle scritte in poi: le righe di pixel con un
   * tratto d'inchiostro lungo e continuo (le scritte non ne hanno). Si cerca una volta, a barra piena.
   */
  private fun barBounds(): Rect {
    val row = tagBounds(FluidTransferTags.row("a"))
    // L'icona finisce a 38 dp dal bordo della riga, la colonna comincia a 50: il fondo si prende nel mezzo.
    val left = row.left + 50 * density
    val right = left + 150 * density
    val found = band ?: run {
      val image = capture()
      val ys = (row.top.toInt() until row.bottom.toInt()).filter { y ->
        val ground = image.getPixel((row.left + 44 * density).toInt(), y)
        var length = 0
        var longest = 0
        for (x in left.toInt() until right.toInt()) {
          val c = image.getPixel(x, y)
          val d = abs(Color.red(c) - Color.red(ground)) + abs(Color.green(c) - Color.green(ground)) +
            abs(Color.blue(c) - Color.blue(ground))
          length = if (d > 12) length + 1 else 0
          longest = maxOf(longest, length)
        }
        longest > (right - left) * 0.9f
      }
      check(ys.isNotEmpty()) { "la barra del trasferimento non si trova" }
      ((ys.first() - 1f) to (ys.last() + 2f)).also { band = it }
    }
    return Rect(row.left + 44 * density, found.first, right, found.second)
  }

  private companion object {
    const val Place = "posto"
    const val FrameCount = 3
    const val RestMillis = 320L
  }
}
