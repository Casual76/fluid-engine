// F8.99b: la sonda del collegamento di una funzione sperimentale è interna a engine-ui.
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackground
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackgroundCanvas
import dev.antigravity.fluidengine.ui.fluid.FluidManifestoText
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabSettingsLinkProbe
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabTags
import dev.antigravity.fluidengine.ui.fluid.lab.LocalFluidLabSettingsLinkProbe
import dev.antigravity.fluidengine.ui.fluid.lab.fluidExperimentsSection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.99 · Il testo «manifesto» col testo di sistema al 200% (FY-12: non esce dallo schermo e non spezza le parole, dove un
 * `Text` con lo stesso stile esce o spezza), l'aurora coi colori dati che cambia colore senza salti (FY-11, dai pixel), la
 * riga di una funzione sperimentale col collegamento alla sua pagina, accesa e spenta (FY-30), e le catture della scena
 * «storie» della galleria in chiaro e in scuro (`sample/build/f8-99-catture/`). In italiano.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-mdpi")
class F8p99TextAuroraLabUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun settle() {
    shadowOf(Looper.getMainLooper()).idle()
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun advance(millis: Long) {
    shadowOf(Looper.getMainLooper()).idle()
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(millis)
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
  }

  /** Vero se ogni a capo di [layout] cade fra due parole (la regola del manifesto, riscritta qui). */
  private fun wholeWords(layout: TextLayoutResult, text: String): Boolean {
    for (line in 0 until layout.lineCount - 1) {
      val end = layout.getLineEnd(line, visibleEnd = false)
      if (end <= 0 || end >= text.length) continue
      if (!(text[end - 1].isWhitespace() || text[end].isWhitespace() || text[end - 1] == '-')) return false
    }
    return true
  }

  // --- FY-12 ---------------------------------------------------------------------------------------------------------

  private class Layouts {
    var manifestoNumber: TextLayoutResult? = null
    var plainNumber: TextLayoutResult? = null
    var manifestoTitle: TextLayoutResult? = null
    var plainTitle: TextLayoutResult? = null
    var shortNumber: TextLayoutResult? = null
  }

  private fun texts(fontScale: Float): Layouts {
    val out = Layouts()
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT), systemBars = false) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
          // Lo spazio delle parole di una storia su un telefono stretto: 300 dp, e l'altezza libera (qui si prova la
          // larghezza; in una storia anche l'altezza è un limite).
          Column(Modifier.width(300.dp).verticalScroll(rememberScrollState())) {
            FluidManifestoText("1.234.567", style = FluidTextStyles.manifestoNumeric, maxLines = 1, onTextLayout = { out.manifestoNumber = it })
            Text("1.234.567", style = FluidTextStyles.manifestoNumeric, maxLines = 1, softWrap = false, onTextLayout = { out.plainNumber = it })
            FluidManifestoText(Title, style = FluidTextStyles.manifestoLarge, onTextLayout = { out.manifestoTitle = it })
            Text(Title, style = FluidTextStyles.manifestoLarge, onTextLayout = { out.plainTitle = it })
            FluidManifestoText("48.213", style = FluidTextStyles.manifestoNumeric, maxLines = 1, onTextLayout = { out.shortNumber = it })
          }
        }
      }
    }
    settle()
    return out
  }

  @Test
  fun ilManifestoAl200NonEsceDalloSchermo() {
    val layouts = texts(fontScale = 2f)
    val widthPx = 300f * compose.activity.resources.displayMetrics.density
    val plain = checkNotNull(layouts.plainNumber)
    assertTrue("al 200% un Text con lo stesso stile esce dallo schermo", plain.didOverflowWidth)
    val number = checkNotNull(layouts.manifestoNumber)
    assertFalse("il manifesto no", number.hasVisualOverflow)
    assertEquals("e resta su una riga", 1, number.lineCount)
    assertTrue("dentro i 300 dp: ${number.size.width}", number.size.width <= widthPx + 0.5f)
    assertTrue("si è rimpicciolito: ${number.layoutInput.style.fontSize}", number.layoutInput.style.fontSize.value < 72f)
    assertTrue("non oltre la metà", number.layoutInput.style.fontSize.value >= 36f)

    val plainTitle = checkNotNull(layouts.plainTitle)
    assertFalse("un Text con lo stesso stile spezza «straordinarie» a metà", wholeWords(plainTitle, Title))
    val title = checkNotNull(layouts.manifestoTitle)
    assertTrue("il manifesto va a capo solo fra le parole", wholeWords(title, Title))
    assertFalse(title.hasVisualOverflow)
  }

  @Test
  fun alCentoPerCentoLaMisuraDelloStile() {
    val layouts = texts(fontScale = 1f)
    val short = checkNotNull(layouts.shortNumber)
    assertEquals("un numero che entra resta a 72 sp", 72.sp, short.layoutInput.style.fontSize)
    assertFalse(short.hasVisualOverflow)
  }

  // --- FY-11 ---------------------------------------------------------------------------------------------------------

  private fun copy(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  /** Il fondo in basso al centro, dove l'aurora rimette la pagina pulita: è il colore del fondo dato. */
  private fun floor(image: Bitmap): Int = image.getPixel(image.width / 2, image.height * 19 / 20)

  private fun distance(a: Int, b: Int): Int =
    abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) +
      abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) +
      abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b))

  @Test
  fun lAuroraCambiaColoreSenzaSalti() {
    var ground by mutableStateOf(Color(0xFF0B1E3F))
    var accent by mutableStateOf(Color(0xFFA1A2F7))
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT), systemBars = false) {
        // Il tempo dell'aurora fermo (movimento ridotto): cambia solo il colore.
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          FluidLiveBackgroundCanvas(FluidLiveBackground.Aurora, ground = ground, accent = accent, modifier = Modifier.fillMaxSize())
        }
      }
    }
    advance(200)
    copy()
    val dark = floor(copy())
    assertTrue("il fondo è quello dato", distance(dark, 0xFF0B1E3F.toInt()) < 12)
    ground = Color(0xFFFFD6E3)
    accent = Color(0xFFD81B60)
    advance(16)
    val start = floor(copy())
    advance(100)
    val middle = floor(copy())
    advance(600)
    val end = floor(copy())
    assertTrue("alla fine il fondo nuovo", distance(end, 0xFFFFD6E3.toInt()) < 12)
    assertTrue("subito dopo il cambio non è ancora il nuovo: $start", distance(start, 0xFFFFD6E3.toInt()) > 60)
    assertTrue(
      "a metà né il vecchio né il nuovo: ${Integer.toHexString(middle)}",
      distance(middle, dark) > 60 && distance(middle, end) > 60,
    )
  }

  // --- FY-30 ---------------------------------------------------------------------------------------------------------

  private val opened = mutableListOf<String>()

  private fun lab(vararg experiments: FluidExperiment): FluidLab =
    FluidLab(experiments.toList(), FluidLabStore.inMemory(), LocalDate.of(2026, 12, 4))

  private fun soloist(settings: Boolean = true) = FluidExperiment(
    key = "soloist",
    title = "Soloist",
    summary = "Spotify's player inside Fluidify.",
    summaryItalian = "Il player di Spotify dentro Fluidify.",
    hasSettings = settings,
  )

  private fun section(lab: FluidLab, withLink: Boolean = true, probe: FluidLabSettingsLinkProbe? = null) {
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalFluidLabSettingsLinkProbe provides probe) {
          Box(Modifier.fillMaxSize()) {
            FluidScreen(title = "Fluidify", onBack = {}) {
              val target: ((FluidExperiment) -> Unit)? = if (withLink) ({ experiment -> opened += experiment.key }) else null
              fluidExperimentsSection(lab, onOpenSettings = target)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    settle()
  }

  private fun row() = compose.onNodeWithTag(FluidLabTags.experiment("soloist"))

  private fun rowActions(): List<String> =
    row().fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }

  @Test
  fun laRigaDiSoloistAccesaESpenta() {
    val lab = lab(soloist())
    section(lab)
    val offHeight = row().fetchSemanticsNode().size.height
    assertTrue("spenta: nessun collegamento", rowActions().isEmpty())
    row().performClick()
    settle()
    assertTrue(lab.state.value.isChosen("soloist"))
    assertEquals("accesa: l'azione di TalkBack sulla riga", listOf("Impostazioni di Soloist"), rowActions())
    val onHeight = row().fetchSemanticsNode().size.height
    assertTrue("accesa: il collegamento sta dentro la riga ($offHeight → $onHeight)", onHeight > offHeight)
    // L'azione di TalkBack apre la pagina.
    val action = row().fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
    compose.runOnUiThread { action.action() }
    settle()
    assertEquals(listOf("soloist"), opened)
    // Il tocco sul collegamento (in fondo alla riga, dove comincia il testo) apre la pagina e non spegne la funzione.
    row().performTouchInput { click(Offset(40.dp.toPx(), height - 26.dp.toPx())) }
    settle()
    assertEquals(listOf("soloist", "soloist"), opened)
    assertTrue("il collegamento non tocca l'interruttore", lab.state.value.isChosen("soloist"))
    capture("lab-soloist-acceso-chiaro.png")
    // Spenta di nuovo: il collegamento se ne va.
    row().performClick()
    settle()
    assertFalse(lab.state.value.isChosen("soloist"))
    assertTrue(rowActions().isEmpty())
    assertEquals(offHeight, row().fetchSemanticsNode().size.height)
  }

  /**
   * F8.99b · Il collegamento ha un bersaglio da almeno 48 dp (la misura minima dei tocchi di Android e dell'engine), dentro la
   * sua riga, lontano dall'interruttore e senza arrivare alla riga sotto; un tocco a metà fra il testo e il bordo del
   * bersaglio, sopra e sotto, apre la pagina e non tocca l'interruttore. Sulla patch di F8.99 il bersaglio era alto 33 dp.
   */
  @Test
  fun ilCollegamentoHaUnBersaglioDa48dp() {
    val probe = FluidLabSettingsLinkProbe()
    val lyrics = FluidExperiment("testi", "Synced lyrics", "The lyrics follow the song.", titleItalian = "Testi sincronizzati")
    val lab = lab(soloist(), lyrics)
    section(lab, probe = probe)
    row().performClick()
    settle()
    assertTrue(lab.state.value.isChosen("soloist"))
    val density = compose.activity.resources.displayMetrics.density
    val target = probe.target
    val text = probe.text
    assertTrue("bersaglio alto almeno 48 dp: ${target.height / density} dp", target.height >= 48f * density - 0.5f)
    assertTrue("e largo almeno 48 dp: ${target.width / density} dp", target.width >= 48f * density - 0.5f)
    assertTrue("il testo sta dentro il bersaglio", target.contains(text.topLeft) && target.contains(text.bottomRight))
    val rowBounds = row().fetchSemanticsNode().boundsInRoot
    assertTrue("dentro la riga, non sulla riga sotto: $target in $rowBounds", target.top >= rowBounds.top && target.bottom <= rowBounds.bottom)
    // L'interruttore sta nella colonna in fondo alla riga (51 dp più il margine): il bersaglio ne resta fuori.
    assertTrue("lontano dall'interruttore: ${target.right} < ${rowBounds.right - 64f * density}", target.right < rowBounds.right - 64f * density)
    // A metà fra il testo e il bordo del bersaglio, sotto e sopra: si apre la pagina, l'interruttore resta acceso.
    val x = text.left + text.width / 2f
    for (y in listOf((text.bottom + target.bottom) / 2f, (text.top + target.top) / 2f)) {
      compose.onRoot().performTouchInput { click(Offset(x, y)) }
      settle()
    }
    assertEquals("i due tocchi aprono la pagina", listOf("soloist", "soloist"), opened)
    assertTrue("e non spengono la funzione", lab.state.value.isChosen("soloist"))
    // Appena sotto la riga c'è la riga dopo: il suo tocco è suo.
    compose.onRoot().performTouchInput { click(Offset(x, rowBounds.bottom + 4f * density)) }
    settle()
    assertEquals("sotto la riga non si apre la pagina", 2, opened.size)
    assertTrue("il tocco va alla riga sotto", lab.state.value.isChosen("testi"))
    assertTrue(lab.state.value.isChosen("soloist"))
  }

  @Test
  fun senzaDoveAndareLaRigaDiPrima() {
    val withoutTarget = lab(soloist())
    section(withoutTarget, withLink = false)
    row().performClick()
    settle()
    assertTrue(withoutTarget.state.value.isChosen("soloist"))
    assertTrue("senza onOpenSettings niente collegamento", rowActions().isEmpty())
  }

  @Test
  fun senzaImpostazioniLaRigaDiPrima() {
    val plain = lab(soloist(settings = false))
    section(plain)
    row().performClick()
    settle()
    assertTrue(plain.state.value.isChosen("soloist"))
    assertTrue("una funzione senza impostazioni resta com'era", rowActions().isEmpty())
  }

  // --- Le catture della galleria -------------------------------------------------------------------------------------

  private fun capture(name: String) {
    copy()
    val image = copy()
    val dir = File("build/f8-99-catture").apply { mkdirs() }
    File(dir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("F8.99 cattura: ${File(dir, name).absolutePath} ${image.width}x${image.height}")
  }

  private var dark by mutableStateOf(false)

  private fun gallery() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            NewElementsPageAt(onBack = {}, initial = "storie")
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(1_500)
  }

  private fun step(forward: Boolean) {
    compose.onNodeWithTag(dev.antigravity.fluidengine.ui.fluid.FluidStoriesTags.Story)
      .performTouchInput { click(Offset(width * (if (forward) 0.8f else 0.1f), height / 2f)) }
    advance(1_000)
  }

  @Test
  fun leCattureDellaScenaInChiaroEInScuro() {
    gallery()
    // In chiaro dalla prima alla quarta (il titolo, il numero enorme, il testo lungo col tasto, il numero che non entra).
    capture("storie-chiaro-1.png")
    for (n in 2..4) {
      step(forward = true)
      capture("storie-chiaro-$n.png")
    }
    // In scuro (il tema cambia, le storie restano aperte dov'erano) dalla quarta alla prima.
    dark = true
    advance(1_000)
    capture("storie-scuro-4.png")
    for (n in 3 downTo 1) {
      step(forward = false)
      capture("storie-scuro-$n.png")
    }
  }

  private companion object {
    const val Title = "Le tue canzoni straordinarie"
  }
}
