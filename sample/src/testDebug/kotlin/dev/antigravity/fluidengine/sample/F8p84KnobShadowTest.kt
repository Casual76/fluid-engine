@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSwitch
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.glass.field.GlassShadowSpec
import dev.antigravity.fluidengine.ui.glass.field.glassShadowDrawProbe
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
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
 * F8.84 · Il pomello di vetro dell'interruttore **ha la sua ombra già nel primo fotogramma** dopo un cambio di tema.
 *
 * Trovato da F8.80 (`sessioni/archivio/f8-80`, «Altre cose»): nella sezione Aspetto senza vetro, subito dopo il passaggio
 * da scuro a chiaro, il pomello arrivava senza il suo bordo per un fotogramma (79 % dell'inchiostro della riga) e lo prendeva
 * il fotogramma dopo. Il «bordo» è l'ombra del pomello: l'alone grigio attorno alla pillola bianca, che sulla pista chiara
 * è quasi tutto ciò che la distingue.
 *
 * La causa è **la maschera dell'ombra condivisa**. Due pomelli uguali (la sezione Aspetto ne ha due) disegnano la stessa
 * maschera (`GlassShadowPool`). Al cambio di tema l'ombra cambia per tutti e due: il primo ne faceva una nuova e il secondo
 * la raggiungeva, e un layer nato a metà fotogramma in quel fotogramma non si vedeva. Con un pomello solo la maschera si
 * aggiorna sul posto, e il primo fotogramma era già giusto (le righe da sole qui sotto: sono il controllo). Succede anche
 * nella sezione in vetro, dove l'ombra del pomello è più leggera.
 *
 * La prova passa il cambio un fotogramma alla volta (16 ms, con `Snapshot.sendApplyNotifications()` prima di ogni
 * fotogramma), prende la finestra con `PixelCopy` e confronta, pixel per pixel, la zona dell'interruttore con la stessa zona
 * a riposo: **in nessun fotogramma** può essere diversa dal riposo (il cambio di tema dell'engine è immediato, non sfuma).
 * Prima del cambio la finestra si disegna una volta: in Robolectric non si disegna da sola, e senza quel disegno i vetri
 * nascerebbero nel fotogramma del cambio (sul telefono la pagina a riposo è già disegnata).
 * Ogni corsa scrive i numeri in `build/f8-84/pomello.txt`, con le ombre che il nodo dell'ombra disegna a ogni fotogramma
 * ([glassShadowDrawProbe]); le immagini dei primi fotogrammi e del riposo in `build/f8-84/pomello/`; con `F8P84_DIAGNOSI`
 * anche il registro dei vetri (`FluidGlassFrame`) dei primi fotogrammi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h1250dp-xhdpi")
class F8p84KnobShadowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var mode by mutableStateOf(ThemeMode.DARK)
  private var enabled by mutableStateOf(true)
  private val log = File("build/f8-84/pomello.txt")
  private val strings = FluidAppearanceStrings.of(FluidLanguage.Italian)

  /** Le ombre disegnate dal nodo dell'ombra nel fotogramma in corso: nodo e numeri. */
  private val shadows = mutableListOf<String>()

  /** La diagnosi dei fotogrammi del vetro (`FluidGlassFrame`), solo con `F8P84_DIAGNOSI`. */
  private val diagnosis = System.getenv("F8P84_DIAGNOSI")?.isNotBlank() == true
  private var logged = 0

  private fun glassLog(): String {
    if (!diagnosis) return ""
    val all = org.robolectric.shadows.ShadowLog.getLogsForTag("FluidGlassFrame")
    val fresh = all.drop(logged)
    logged = all.size
    return fresh.joinToString("\n") { "    ${it.msg}" }
  }

  @Before fun start() {
    if (diagnosis) org.robolectric.shadows.ShadowLog.setLoggable("FluidGlassFrame", android.util.Log.VERBOSE)
    glassShadowDrawProbe = { node, spec: GlassShadowSpec? ->
      shadows += "${Integer.toHexString(System.identityHashCode(node))}=" +
        (spec?.let { "%.3f+%.3f@%.2f".format(it.contactAlpha, it.ambientAlpha, it.color.alpha) } ?: "nessuna")
    }
  }

  @After fun stop() {
    glassShadowDrawProbe = null
  }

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

  /** La zona da confrontare: i limiti di [bounds] allargati di [padDp] su ogni lato (l'ombra esce dalla pista). */
  private fun zone(bounds: Rect, padDp: Float): android.graphics.Rect {
    val pad = padDp * compose.activity.resources.displayMetrics.density
    return android.graphics.Rect(
      (bounds.left - pad).toInt().coerceAtLeast(0), (bounds.top - pad).toInt().coerceAtLeast(0),
      (bounds.right + pad).toInt(), (bounds.bottom + pad).toInt(),
    )
  }

  /** Quanti pixel di [zone] differiscono da [rest] di più di 4 livelli (somma dei tre canali). */
  private fun differing(image: Bitmap, rest: Bitmap, zone: android.graphics.Rect): Int {
    var n = 0
    for (y in zone.top until minOf(zone.bottom, image.height)) for (x in zone.left until minOf(zone.right, image.width)) {
      val a = image.getPixel(x, y)
      val b = rest.getPixel(x, y)
      val d = abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) +
        abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) +
        abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b))
      if (d > 4) n++
    }
    return n
  }

  private fun save(image: Bitmap, zone: android.graphics.Rect, file: String) {
    val dir = File("build/f8-84/pomello").apply { mkdirs() }
    val crop = Bitmap.createBitmap(image, zone.left, zone.top, minOf(zone.width(), image.width - zone.left),
      minOf(zone.height(), image.height - zone.top))
    File(dir, "$file.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /**
   * Compone [content], lascia riposare, cambia con [change] e guarda 12 fotogrammi; poi lascia riposare e prende il
   * riposo. Confronta ogni fotogramma col riposo nella zona di [where] (i limiti del nodo dell'interruttore o della riga).
   */
  private fun steady(name: String, where: () -> Rect, change: () -> Unit, content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    advance(1500)
    val area = zone(where(), padDp = 10f)
    shadows.clear()
    capture().recycle()
    val beforeShadows = shadows.joinToString(" ")
    glassLog()
    change()
    val frames = mutableListOf<Bitmap>()
    val drawn = mutableListOf<String>()
    val diagnosisText = StringBuilder()
    for (i in 0 until 12) {
      shadows.clear()
      frame()
      frames += capture()
      drawn += shadows.joinToString(" ")
      if (diagnosis && i < 4) diagnosisText.append("  fotogramma ${i + 1}\n").append(glassLog()).append('\n')
    }
    advance(2000)
    shadows.clear()
    val rest = capture()
    val restShadows = shadows.joinToString(" ")
    save(frames[0], area, "$name-primo-fotogramma")
    for (i in 1 until 4) save(frames[i], area, "$name-fotogramma-${i + 1}")
    save(rest, area, "$name-a-riposo")
    if (diagnosis) File("build/f8-84/pomello-diagnosi-$name.txt").writeText(diagnosisText.toString())
    val counts = frames.map { differing(it, rest, area) }
    log.parentFile?.mkdirs()
    log.appendText(
      "$name zona=${area.width()}x${area.height()} pixel diversi dal riposo per fotogramma=$counts\n" +
        "  prima del cambio ombre: $beforeShadows\n" +
        drawn.mapIndexed { i, s -> "  f${i + 1} ombre: $s" }.joinToString("\n") + "\n  riposo ombre: $restShadows\n",
    )
    println("F8.84 pomello $name diversi=$counts")
    frames.forEach { it.recycle() }
    rest.recycle()
    val worst = counts.indexOf(counts.max())
    assertTrue(
      "$name: nel fotogramma ${worst + 1} dal cambio ${counts[worst]} pixel della zona dell'interruttore sono diversi dal " +
        "riposo (fotogrammi: $counts): l'ombra del pomello arriva in ritardo",
      counts.all { it <= 12 },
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

  /** Una riga con interruttore in un gruppo senza vetro, dentro una `FluidScreen`: il tema segue [mode]. */
  @Composable
  private fun FlatRow() {
    FluidTheme(settings = theme(mode), systemBars = false) {
      FluidScreen(title = "Prova", ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) }) {
        item(key = "g") {
          FluidListGroup(glass = false) {
            FluidToggleRow("Riga prova", checked = false, onCheckedChange = {}, enabled = enabled)
          }
        }
      }
    }
  }

  /** La stessa riga in un gruppo **in vetro** (il pomello è un vetro dentro un vetro). */
  @Composable
  private fun GlassRow() {
    FluidTheme(settings = theme(mode), systemBars = false) {
      FluidScreen(title = "Prova", ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) }) {
        item(key = "g") {
          FluidListGroup(glass = true) {
            FluidToggleRow("Riga prova", checked = false, onCheckedChange = {}, enabled = enabled)
          }
        }
      }
    }
  }

  private fun row(label: String): () -> Rect = { compose.onNodeWithText(label).fetchSemanticsNode().boundsInWindow }

  @Test fun `la sezione Aspetto senza vetro, da scuro a chiaro, ha l'ombra del pomello dal primo fotogramma`() =
    steady("sezione-piatta", row(strings.pureBlack), { mode = ThemeMode.LIGHT }) { Section(glass = false) }

  @Test fun `la sezione Aspetto in vetro, da scuro a chiaro, resta uguale al riposo`() =
    steady("sezione-vetro", row(strings.pureBlack), { mode = ThemeMode.LIGHT }) { Section(glass = true) }

  @Test fun `una riga con interruttore in un gruppo senza vetro, da scuro a chiaro, ha l'ombra dal primo fotogramma`() =
    steady("riga-scuro-chiaro", row("Riga prova"), { mode = ThemeMode.LIGHT }) { FlatRow() }

  @Test fun `una riga con interruttore in un gruppo in vetro, da scuro a chiaro, resta uguale al riposo`() =
    steady("riga-vetro-scuro-chiaro", row("Riga prova"), { mode = ThemeMode.LIGHT }) { GlassRow() }

  @Test fun `una riga con interruttore in un gruppo senza vetro, da chiaro a scuro, ha l'ombra dal primo fotogramma`() {
    mode = ThemeMode.LIGHT
    steady("riga-chiaro-scuro", row("Riga prova"), { mode = ThemeMode.DARK }) { FlatRow() }
  }

  /** Come la riga «Nero assoluto»: la riga si spegne nel tema chiaro, nello stesso fotogramma del cambio. */
  @Composable
  private fun FlatRowOffInLight() {
    FluidTheme(settings = theme(mode), systemBars = false) {
      FluidScreen(title = "Prova", ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) }) {
        item(key = "g") {
          FluidListGroup(glass = false) {
            FluidToggleRow("Riga prova", checked = false, onCheckedChange = {}, enabled = mode == ThemeMode.DARK)
          }
        }
      }
    }
  }

  @Test fun `una riga senza vetro che si spegne col tema chiaro, nello stesso fotogramma, ha l'ombra dal primo fotogramma`() =
    steady("riga-si-spegne-col-tema", row("Riga prova"), { mode = ThemeMode.LIGHT }) { FlatRowOffInLight() }

  /** Due righe con interruttore nello stesso gruppo senza vetro: i due pomelli condividono la maschera dell'ombra. */
  @Composable
  private fun TwoFlatRows() {
    FluidTheme(settings = theme(mode), systemBars = false) {
      FluidScreen(title = "Prova", ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) }) {
        item(key = "g") {
          FluidListGroup(glass = false) {
            FluidToggleRow("Riga uno", checked = false, onCheckedChange = {})
            FluidToggleRow("Riga prova", checked = false, onCheckedChange = {})
          }
        }
      }
    }
  }

  @Test fun `due righe con interruttore in un gruppo senza vetro, da scuro a chiaro, hanno l'ombra dal primo fotogramma`() =
    steady("due-righe-scuro-chiaro", row("Riga prova"), { mode = ThemeMode.LIGHT }) { TwoFlatRows() }

  @Test fun `un interruttore da solo fuori da una FluidScreen, da scuro a chiaro, ha l'ombra dal primo fotogramma`() =
    steady("interruttore-solo", { compose.onNodeWithTag("interruttore").fetchSemanticsNode().boundsInWindow },
      { mode = ThemeMode.LIGHT }) {
      FluidTheme(settings = theme(mode), systemBars = false) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
          FluidSwitch(checked = false, onCheckedChange = {}, modifier = Modifier.align(Alignment.Center).testTag("interruttore"))
        }
      }
    }
}
