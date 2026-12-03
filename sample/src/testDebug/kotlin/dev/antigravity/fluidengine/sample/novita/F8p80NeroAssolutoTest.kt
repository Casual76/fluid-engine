package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings
import dev.antigravity.fluidengine.ui.fluid.FluidChoiceRow
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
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
 * F8.80 · La riga «Nero assoluto» (trovata da F8.78, c'era già prima) **non ha un fotogramma vuoto** al passaggio da scuro
 * a chiaro nella sezione Aspetto, dentro una `FluidScreen`.
 *
 * La causa: una riga che si disattiva (`enabled` da vero a falso) cambiava modo di disegno — `Modifier.alpha(0.5f)` è un
 * livello in modo `Auto`, che sotto 1 va fuori schermo — e dentro una `FluidScreen`, il cui corpo è registrato per il vetro
 * delle barre, un livello che cambia modo non si disegna nel primo fotogramma. Ora la riga sfuma in modo
 * `ModulateAlpha`, che non cambia mai (`fluidDimmedRow`).
 *
 * La prova passa il cambio di tema un fotogramma alla volta (16 ms, con `Snapshot.sendApplyNotifications()` prima di ogni
 * fotogramma) e conta, a ogni fotogramma, i pixel d'inchiostro nei limiti della riga, presi dalla finestra con `PixelCopy`:
 * **in nessun fotogramma** ne devono mancare rispetto alla riga a riposo. Ogni corsa scrive i suoi numeri in
 * `build/f8-80-nero.txt`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h1250dp-xhdpi")
class F8p80NeroAssolutoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var mode by mutableStateOf(ThemeMode.DARK)
  private var enabled by mutableStateOf(true)
  private val log = File("build/f8-80-nero.txt")
  private val strings = FluidAppearanceStrings.of(FluidLanguage.Italian)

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

  /** I pixel d'inchiostro nei limiti della riga [label]: quelli che differiscono dal fondo, preso in un angolo della riga. */
  private fun ink(image: Bitmap, label: String): Int {
    val row = compose.onNodeWithText(label).fetchSemanticsNode().boundsInWindow
    val density = compose.activity.resources.displayMetrics.density
    // Il fondo è un punto dentro la riga, a 8 dp dal bordo e a metà altezza (prima del testo): l'angolo della riga può stare
    // fuori dal bordo tondo del gruppo, dove c'è la pagina.
    val ground = image.getPixel((row.left + 8 * density).toInt(), (row.top + row.height / 2).toInt())
    var n = 0
    for (x in row.left.toInt() + 4 until row.right.toInt() - 4) for (y in (row.top + 6 * density).toInt() until (row.bottom - 6 * density).toInt()) {
      val c = image.getPixel(x, y)
      val d = abs(android.graphics.Color.red(c) - android.graphics.Color.red(ground)) +
        abs(android.graphics.Color.green(c) - android.graphics.Color.green(ground)) +
        abs(android.graphics.Color.blue(c) - android.graphics.Color.blue(ground))
      if (d > 40) n++
    }
    return n
  }

  /** Salva la riga [label] com'è disegnata adesso (ritagliata, con un po' di fondo) in `build/f8-80-nero/`. */
  private fun save(image: Bitmap, label: String, file: String) {
    val row = compose.onNodeWithText(label).fetchSemanticsNode().boundsInWindow
    val density = compose.activity.resources.displayMetrics.density
    val top = (row.top - 16 * density).toInt().coerceAtLeast(0)
    val bottom = (row.bottom + 16 * density).toInt().coerceAtMost(image.height)
    val crop = Bitmap.createBitmap(image, 0, top, image.width, bottom - top)
    val dir = File("build/f8-80-nero").apply { mkdirs() }
    File(dir, "$file.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /**
   * Compone [content], lascia riposare la pagina, cambia con [change] e conta l'inchiostro di [label] in 40 fotogrammi;
   * poi la lascia riposare e conta l'ultima volta. **Una riga vuota ha meno del 15 % dell'inchiostro di quella a riposo**
   * (sulla base: 1-12 %); la soglia è la metà, perché fino alla F8.84 nel gruppo senza vetro il pomello di vetro
   * dell'interruttore arrivava senza il suo bordo nel primo fotogramma (lo disegnava il fotogramma dopo) e toglieva un quinto
   * dell'inchiostro (79 %) senza vuotare la riga: si vede nella cattura `sezione-piatta-primo-fotogramma.png` di F8.80.
   * Dalla F8.84 il primo fotogramma è uguale al riposo (`F8p84KnobShadowTest`, che lo chiede al pixel).
   * Le catture del primo fotogramma e della riga a riposo vanno in `build/f8-80-nero/`.
   */
  private fun steady(name: String, label: String, change: () -> Unit, content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    advance(1500)
    val before = ink(capture(), label)
    change()
    val frames = mutableListOf<Int>()
    for (i in 0 until 40) {
      frame()
      val image = capture()
      if (i == 0) save(image, label, "$name-primo-fotogramma")
      frames += ink(image, label)
    }
    advance(2000)
    val resting = capture()
    save(resting, label, "$name-a-riposo")
    val settled = ink(resting, label)
    log.parentFile?.mkdirs()
    log.appendText("$name before=$before settled=$settled frames=$frames\n")
    println("F8.80 $name before=$before settled=$settled frames=$frames")
    assertTrue("$name: a riposo la riga ha il suo inchiostro ($settled)", settled > 200)
    val worst = frames.indexOf(frames.min())
    assertTrue(
      "$name: il fotogramma $worst ha ${frames[worst]} pixel d'inchiostro contro $settled a riposo: la riga si è vuotata",
      frames.all { it >= settled * 0.5 },
    )
  }

  private fun theme(mode: ThemeMode) = EngineSettings(themeMode = mode, dynamicColorEnabled = false)

  @Composable
  private fun Section(glass: Boolean) {
    var settings by remember { mutableStateOf(theme(ThemeMode.DARK)) }
    val shown = settings.copy(themeMode = mode)
    FluidTheme(settings = shown, systemBars = false) {
      FluidScreen(title = "Aspetto", ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) }) {
        fluidAppearanceSection(
          settings = shown, onSettingsChange = { settings = it }, glass = glass, dynamicAccent = false, title = null,
          strings = strings,
        )
      }
    }
  }

  @Test fun `la sezione Aspetto in vetro, da scuro a chiaro, non vuota la riga Nero assoluto`() =
    steady("sezione-vetro", strings.pureBlack, { mode = ThemeMode.LIGHT }) { Section(glass = true) }

  @Test fun `la sezione Aspetto senza vetro, da scuro a chiaro, non vuota la riga Nero assoluto`() =
    steady("sezione-piatta", strings.pureBlack, { mode = ThemeMode.LIGHT }) { Section(glass = false) }

  @Test fun `una riga con interruttore che si disattiva dentro una FluidScreen non si vuota`() =
    steady("interruttore", "Riga prova", { enabled = false }) {
      FluidTheme(settings = theme(ThemeMode.LIGHT), systemBars = false) {
        FluidScreen(title = "Prova", ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) }) {
          item(key = "g") {
            FluidListGroup(glass = true) { FluidToggleRow("Riga prova", checked = false, onCheckedChange = {}, enabled = enabled) }
          }
        }
      }
    }

  @Test fun `una riga di scelta che si disattiva dentro una FluidScreen non si vuota`() =
    steady("scelta", "Riga prova", { enabled = false }) {
      FluidTheme(settings = theme(ThemeMode.LIGHT), systemBars = false) {
        FluidScreen(title = "Prova", ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) }) {
          item(key = "g") {
            FluidListGroup(glass = true) { FluidChoiceRow("Riga prova", selected = true, onSelect = {}, enabled = enabled) }
          }
        }
      }
    }

  @Test fun `da chiaro a scuro la riga si riaccende senza vuoti, come prima`() {
    mode = ThemeMode.LIGHT
    steady("chiaro-a-scuro", strings.pureBlack, { mode = ThemeMode.DARK }) { Section(glass = true) }
  }
}
