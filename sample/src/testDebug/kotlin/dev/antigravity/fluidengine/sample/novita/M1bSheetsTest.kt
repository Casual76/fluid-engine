@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import java.util.Locale
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * M1b · I fogli, i ritocchi (29/11). Il seguito di M1 (i fogli sempre dal basso) con quello che il tablet ha visto su M1 e
 * i rilievi 1, 2, 7 e 8 di `review/R5/w2/opus.md`. Fotogramma per fotogramma a 16 ms (l'orologio delle prove, a mano).
 *
 * 1. **Lo scattino d'assestamento** (tablet, M1, punto 3): ~300 ms dopo l'arrivo il contenuto del foglio scendeva di 2 px
 *    per ~80 ms e tornava su di colpo. Il bordo alto del foglio, dopo l'arrivo, non deve mai scendere sotto il suo posto.
 * 2. **Il velo** (tablet, M1, «altre cose viste» 1): arrivava al 60–80% in un fotogramma. Qui il velo non deve mai andare
 *    più avanti della corsa del foglio (Apple: il velo arriva col foglio).
 * 3. **Dopo la ricreazione** (R5 W2 Opus 2): un foglio, un avviso e il detent scelto col dito sono già al loro posto nel
 *    primo fotogramma, senza rifare l'entrata.
 * 4. **La tastiera** (R5 W2 Opus 1): un allegato aperto mentre si scrive chiude la tastiera, e il foglio del visore sale a
 *    tutta altezza invece di fermarsi sopra di lei.
 * 5. **La striscia del visore** (R5 W2 Opus 8): nei primi fotogrammi della salita la cima del foglio del visore ha la luce
 *    che ha a riposo (prima: più scura, il foglio sfumava a pezzi).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class M1bSheetsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun frame(ms: Long = 16) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Snapshot.sendApplyNotifications()
  }

  @Composable
  private fun Hosted(page: Color? = null, content: @Composable () -> Unit) {
    view = LocalView.current
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize().background(page ?: MaterialTheme.colorScheme.background)) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  /** Il riquadro del foglio col nome [pane], con la traslazione dello strato; null fuori scena. */
  private fun pane(pane: String): Rect? = compose.onAllNodes(
    SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, pane), useUnmergedTree = true,
  ).fetchSemanticsNodes().firstOrNull()?.let { node ->
    val c = node.layoutInfo.coordinates
    val p = c.localToRoot(Offset.Zero)
    Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
  }

  private fun window(): Bitmap {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap,
        { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun luminance(pixel: Int): Float = 0.2126f * android.graphics.Color.red(pixel) +
    0.7152f * android.graphics.Color.green(pixel) + 0.0722f * android.graphics.Color.blue(pixel)

  /** La luce media di [box] (pixel della finestra) in [image]. */
  private fun mean(image: Bitmap, box: android.graphics.Rect): Float {
    var sum = 0f
    var n = 0
    for (y in box.top.coerceAtLeast(0) until box.bottom.coerceAtMost(image.height)) {
      for (x in box.left.coerceAtLeast(0) until box.right.coerceAtMost(image.width)) {
        sum += luminance(image.getPixel(x, y)); n++
      }
    }
    return if (n == 0) Float.NaN else sum / n
  }

  private fun saveFrames(name: String, frames: List<Pair<Int, Bitmap>>) {
    val dir = File("build/m1b-tavole/$name").apply { deleteRecursively(); mkdirs() }
    for ((ms, image) in frames) {
      val small = Bitmap.createScaledBitmap(image, image.width / 2, image.height / 2, true)
      File(dir, "${ms.toString().padStart(4, '0')}.png").outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
  }

  // --- 1 · Lo scattino dopo l'arrivo ---------------------------------------------------------------------------------

  private fun settleDip(detent: FluidSheetDetent, name: String) {
    val open = mutableStateOf(false)
    compose.setContent {
      Hosted {
        FluidGlassSheet(visible = open.value, onDismissRequest = { open.value = false }, detents = setOf(detent),
          paneTitle = "M1b") {
          Text("Il contenuto del foglio", Modifier.fillMaxWidth().height(80.dp))
        }
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    repeat(10) { frame() }
    compose.runOnUiThread { open.value = true }
    val tops = (1..70).map { i -> frame(); i * 16 to (pane("M1b")?.top ?: Float.NaN) }
    val rest = tops.last().second
    val arrived = tops.indexOfFirst { it.second.isFinite() && it.second <= rest + 0.25f }
    val after = tops.drop(arrived)
    val deepest = after.maxOf { it.second - rest }
    val table = tops.joinToString("\n") { (ms, top) -> "%4d ms  cima %8.2f px  %+6.2f".format(Locale.ROOT, ms, top, top - rest) }
    println("M1b · lo scattino ($name): arrivo a ${tops[arrived].first} ms, sotto il posto al più di $deepest px\n$table")
    assertTrue("$name: il foglio arriva al suo posto\n$table", arrived in 1 until tops.size - 10)
    // Prima: ~300 ms dopo l'arrivo la cima scendeva di 1–2 px (la molla tornava sotto 1 di 0,1%) e risaliva di colpo.
    assertTrue("$name: dopo l'arrivo la cima scende di $deepest px sotto il suo posto\n$table", deepest <= 0.4f)
  }

  @Test fun `lo scattino - il foglio a tutta altezza resta in cima dopo l'arrivo`() =
    settleDip(FluidSheetDetent.Large, "tutta altezza")

  @Test fun `lo scattino - il foglio a meta resta al suo posto dopo l'arrivo`() =
    settleDip(FluidSheetDetent.Medium, "a metà")

  // --- 2 · Il velo che arriva col foglio -----------------------------------------------------------------------------

  private fun veil(theme: String) {
    val open = mutableStateOf(false)
    compose.setContent {
      // Una pagina grigia chiara anche in scuro: il velo si misura sulla sua luce.
      Hosted(page = Color(0xFFD0D0D0)) {
        FluidGlassSheet(visible = open.value, onDismissRequest = { open.value = false },
          detents = setOf(FluidSheetDetent.Medium), paneTitle = "Velo") {
          Text("Un foglio a metà", Modifier.fillMaxWidth().height(120.dp))
        }
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    repeat(10) { frame() }
    // Una zona della pagina che il foglio a metà non copre mai.
    val probe = android.graphics.Rect(view.width / 4, view.height / 10, view.width * 3 / 4, view.height / 10 + 20)
    val before = window()
    val page = mean(before, probe)
    compose.runOnUiThread { open.value = true }
    val shots = ArrayList<Pair<Int, Bitmap>>()
    shots += 0 to before
    val rows = ArrayList<Triple<Int, Float, Rect?>>() // ms, luce della pagina, riquadro del foglio
    for (i in 1..30) {
      frame()
      val image = window()
      if (i <= 12) shots += i * 16 to image
      rows += Triple(i * 16, mean(image, probe), pane("Velo"))
    }
    val restRect = rows.last().third ?: error("il foglio non è arrivato")
    val dimmed = rows.last().second
    saveFrames("velo-$theme", shots)
    // La corsa: quanto del foglio è in scena (la sua traslazione sulla sua altezza).
    val table = rows.map { (ms, light, rect) ->
      val v = if (page - dimmed > 0.5f) (page - light) / (page - dimmed) else Float.NaN
      val course = rect?.let { 1f - (it.top - restRect.top) / restRect.height } ?: 0f
      Triple(ms, v, course.coerceIn(0f, 1f))
    }
    val text = table.joinToString("\n") { (ms, v, c) -> "%4d ms  velo %5.2f  corsa %5.2f".format(Locale.ROOT, ms, v, c) }
    println("M1b · il velo ($theme): pagina $page, velata $dimmed\n$text")
    assertTrue("$theme: il velo scurisce la pagina ($page → $dimmed)", page - dimmed > 2f)
    // Prima: al secondo fotogramma il velo era già al 45% col foglio all'11% (dissolvenza di 110 ms, sola).
    val ahead = table.filter { it.third < 0.98f }.maxOf { it.second - it.third }
    assertTrue("$theme: il velo va avanti al foglio di $ahead\n$text", ahead <= 0.08f)
    val step = table.zipWithNext { a, b -> b.second - a.second }.maxOrNull() ?: 0f
    assertTrue("$theme: il velo sale al più di $step in un fotogramma\n$text", step <= 0.2f)
  }

  @Test @Config(sdk = [35], qualifiers = "w400dp-h900dp-notnight-xhdpi")
  fun `il velo arriva col foglio - chiaro`() = veil("chiaro")

  @Test @Config(sdk = [35], qualifiers = "w400dp-h900dp-night-xhdpi")
  fun `il velo arriva col foglio - scuro`() = veil("scuro")

  // --- 3 · Dopo la ricreazione, al suo posto -------------------------------------------------------------------------

  // `StateRestorationTester` qui non basta: sulla base il foglio risultava già fermo anche dopo il ripristino (le molle
  // finivano dentro il suo `waitForIdle`). La ricreazione vera, come la rotazione di PampAI e di Pampa Mail, sì.

  /** La luce della striscia di pagina sopra il foglio a tutta altezza (in Robolectric la barra di stato è a zero). */
  private fun bandAbove(): Float = mean(window(), android.graphics.Rect(4, 2, view.width - 4, 6))

  @Test fun `dopo una rotazione vera il foglio e gia in cima col suo velo`() {
    val content: @Composable () -> Unit = {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        FluidGlassSheet(visible = open, onDismissRequest = { open = false }, paneTitle = "Ruota") {
          Text("Il foglio aperto prima della rotazione", Modifier.fillMaxWidth().height(80.dp))
        }
      }
    }
    compose.setContent(content)
    compose.waitForIdle()
    val rest = pane("Ruota") ?: error("il foglio non c'è")
    val veiled = bandAbove()
    compose.activityRule.scenario.recreate()
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    val tops = ArrayList<Float>()
    val bands = ArrayList<Float>()
    repeat(6) { frame(); tops += pane("Ruota")?.top ?: Float.NaN; if (bands.size < 2) bands += bandAbove() }
    println("M1b · rotazione vera: a riposo ${rest.top}, dopo ${tops.joinToString()}; la pagina sopra $veiled, dopo ${bands.joinToString()}")
    // Prima: il foglio ripartiva sotto lo schermo e risaliva (1800, 1800, 1748, 1616, …) col velo da zero.
    assertTrue("al suo posto dal primo fotogramma: ${tops.joinToString()} contro ${rest.top}",
      tops.all { abs(it - rest.top) <= 1f })
    assertTrue("il velo c'è già: ${bands.joinToString()} contro $veiled", bands.all { abs(it - veiled) <= 3f })
  }

  @Test fun `dopo una rotazione vera il foglio resta al detent scelto col dito`() {
    val content: @Composable () -> Unit = {
      Hosted {
        FluidGlassSheet(visible = true, onDismissRequest = {},
          detents = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large), paneTitle = "Detent") {
          Text("Tirami su", Modifier.fillMaxWidth().height(200.dp).testTag("dentro"))
        }
      }
    }
    compose.setContent(content)
    compose.waitForIdle()
    val medium = pane("Detent") ?: error("il foglio non c'è")
    compose.onNodeWithTag("dentro").performTouchInput { swipeUp(startY = centerY, endY = centerY - 900f, durationMillis = 300) }
    compose.waitForIdle()
    val large = pane("Detent") ?: error("il foglio non c'è")
    assertTrue("il dito l'ha portato più in alto: ${medium.top} → ${large.top}", large.top < medium.top - 100f)
    compose.activityRule.scenario.recreate()
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    val tops = (1..6).map { frame(); pane("Detent")?.top ?: Float.NaN }
    println("M1b · detent: a metà ${medium.top}, in cima ${large.top}, dopo la rotazione ${tops.joinToString()}")
    // Prima: risaliva dal fondo fino a metà.
    assertTrue("resta a tutta altezza: ${tops.joinToString()} contro ${large.top}", tops.all { abs(it - large.top) <= 1f })
  }

  @Test fun `dopo una rotazione vera l'avviso e gia al suo posto`() {
    val content: @Composable () -> Unit = {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        FluidAlert(
          item = if (open) "nota" else null,
          onDismissRequest = { open = false },
          title = { "Rinominare la nota?" },
          actions = { listOf(FluidAlertAction("Annulla", onClick = { open = false })) },
        ) {}
      }
    }
    fun title(): Rect? = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Text,
      listOf(androidx.compose.ui.text.AnnotatedString("Rinominare la nota?"))), useUnmergedTree = true)
      .fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    compose.setContent(content)
    compose.waitForIdle()
    val rest = title() ?: error("l'avviso non c'è")
    compose.activityRule.scenario.recreate()
    compose.mainClock.autoAdvance = false
    compose.setContent(content)
    val seen = (1..4).map { frame(); title() }
    println("M1b · rotazione vera, avviso: a riposo $rest, dopo ${seen.joinToString()}")
    // Prima: ripartiva gonfiato (la geometria da zero) e si posava di nuovo.
    assertTrue("l'avviso è al suo posto dal primo fotogramma: $seen contro $rest", seen.all {
      it != null && abs(it.left - rest.left) <= 1f && abs(it.top - rest.top) <= 1f && abs(it.width - rest.width) <= 1f
    })
  }

  // --- 4 · Un allegato aperto con la tastiera su ---------------------------------------------------------------------

  private fun keyboardUp(px: Int): WindowInsetsCompat = WindowInsetsCompat.Builder()
    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
    .setVisible(WindowInsetsCompat.Type.ime(), true)
    .build()

  private class CountingKeyboard : SoftwareKeyboardController {
    var hides = 0
    override fun show() = Unit
    override fun hide() { hides++ }
  }

  @Test fun `un allegato aperto mentre si scrive chiude la tastiera e il foglio sale a tutta altezza`() {
    val keyboard = CountingKeyboard()
    val photo = FluidViewerContent.Image(aspectRatio = 1.5f) { Box(Modifier.fillMaxSize().background(Color(0xFF2B3A55))) }
    var open by mutableStateOf(false)
    var focused = false
    val field = FocusRequester()
    compose.setContent {
      CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
        Hosted {
          Column(Modifier.fillMaxSize()) {
            var text by remember { mutableStateOf(TextFieldValue("Guarda la foto")) }
            BasicTextField(text, { text = it }, Modifier.fillMaxWidth().height(48.dp).focusRequester(field)
              .onFocusChanged { focused = it.isFocused }.testTag("campo"))
            Text("La foto allegata", Modifier.fillMaxWidth().height(80.dp).clickable { open = true })
          }
          if (open) FluidFileViewer(count = 1, content = { photo }, onDismissRequest = { open = false })
        }
      }
    }
    compose.waitForIdle()
    compose.runOnUiThread { field.requestFocus() }
    compose.waitForIdle()
    assertTrue("il campo ha il fuoco", focused)
    // La tastiera è su: 900 px in fondo, come sul telefono.
    val imePx = 900
    compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, keyboardUp(imePx)) }
    compose.waitForIdle()
    val hidesBefore = keyboard.hides
    compose.onNodeWithText("La foto allegata").performTouchInput { click() }
    compose.waitForIdle()
    // Robolectric rimette gli inset a zero quando la finestra si rifà (come la barra di stato in F8p27bSheetBirthTest): la
    // tastiera, che sul telefono scende in ~250 ms, qui si rimette su a foglio aperto.
    compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, keyboardUp(imePx)) }
    compose.waitForIdle()
    val sheet = pane("File") ?: error("il foglio del visore non c'è")
    println("M1b · tastiera: foglio $sheet, finestra ${view.height}, tastiera chiesta giù ${keyboard.hides - hidesBefore} volte, campo a fuoco $focused")
    assertFalse("il campo non ha più il fuoco", focused)
    // Prima: nessuno chiudeva la tastiera, e il foglio stava sopra di lei (il fondo a 1800 − 900 px).
    assertTrue("la tastiera si chiude", keyboard.hides > hidesBefore)
    assertTrue("il foglio arriva al fondo della finestra: ${sheet.bottom} contro ${view.height}",
      abs(sheet.bottom - view.height) <= 2f)
  }

  // --- 5 · La striscia in cima al foglio del visore ------------------------------------------------------------------

  @Test fun `la cima del foglio del visore sale con la luce che ha a riposo`() {
    val photo = FluidViewerContent.Image(aspectRatio = 1.5f) { Box(Modifier.fillMaxSize().background(Color(0xFF2B3A55))) }
    val open = mutableStateOf(false)
    compose.setContent {
      Hosted {
        Text("La pagina sotto il foglio")
        if (open.value) FluidFileViewer(count = 1, content = { photo }, onDismissRequest = { open.value = false })
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    repeat(10) { frame() }
    compose.runOnUiThread { open.value = true }
    val shots = ArrayList<Pair<Int, Bitmap>>()
    val bands = ArrayList<Triple<Int, Float, Float>>() // ms, cima, luce della striscia
    for (i in 1..40) {
      frame()
      val top = pane("File")?.top ?: Float.NaN
      if (i <= 14 || i == 40) {
        val image = window()
        if (i <= 12) shots += i * 16 to image
        val y = top.toInt()
        // Lontano dagli angoli arrotondati (38 dp): lì si vede la pagina col suo velo, che sale col foglio.
        val light = if (top.isFinite() && y + 40 < view.height) {
          mean(image, android.graphics.Rect(view.width / 5, y + 8, view.width * 4 / 5, y + 40))
        }
        else Float.NaN
        bands += Triple(i * 16, top, light)
      }
    }
    saveFrames("visore-salita", shots)
    val rest = bands.last().third
    val text = bands.joinToString("\n") { (ms, top, light) -> "%4d ms  cima %7.1f  striscia %6.1f".format(Locale.ROOT, ms, top, light) }
    println("M1b · la striscia del visore: a riposo $rest\n$text")
    val rising = bands.dropLast(1).filter { it.third.isFinite() }
    assertTrue("la cima del foglio si vede salire\n$text", rising.isNotEmpty())
    // Prima: nel primo quarto della salita il foglio sfumava a pezzi e la striscia era più chiara o più scura di così.
    val worst = rising.maxOf { abs(it.third - rest) }
    assertTrue("la striscia in salita si scosta di $worst livelli da quella a riposo\n$text", worst <= 3f)
  }

  // --- 6 · Il primo fotogramma del foglio del visore, misurato (R5 W2 Opus 7) -----------------------------------------

  /**
   * Non giudica: misura. Al PC conta la composizione e la misura (il disegno Robolectric non lo fa da solo), sulla JVM già
   * calda (due aperture prima di misurare). Tre forme dello stesso file: il guscio del foglio pagina con dentro un riquadro
   * vuoto, il visore nel foglio, il visore nella sovrapposizione (senza foglio). Ogni forma tre volte; si stampa il
   * mediano dei primi quattro fotogrammi dal tocco.
   */
  @Test fun `il primo fotogramma del foglio del visore - misura`() {
    val photo = FluidViewerContent.Image(aspectRatio = 1.5f) { Box(Modifier.fillMaxSize().background(Color(0xFF2B3A55))) }
    val form = mutableStateOf(0)
    val open = mutableStateOf(false)
    compose.setContent {
      Hosted {
        Text("La pagina sotto il foglio")
        if (open.value) when (form.value) {
          0 -> dev.antigravity.fluidengine.ui.fluid.FluidGlassPageSheet(visible = true, onDismissRequest = { open.value = false },
            paneTitle = "Guscio") { Box(Modifier.fillMaxSize().background(Color.Black)) }
          1 -> FluidFileViewer(count = 1, content = { photo }, onDismissRequest = { open.value = false })
          else -> FluidFileViewer(count = 1, content = { photo }, onDismissRequest = { open.value = false },
            presentation = dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation.Overlay)
        }
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    fun once(which: Int): List<Double> {
      compose.runOnUiThread { form.value = which; open.value = false }
      repeat(40) { frame() }
      compose.runOnUiThread { open.value = true }
      val times = (1..4).map {
        val t0 = System.nanoTime()
        frame()
        (System.nanoTime() - t0) / 1e6
      }
      repeat(40) { frame() }
      return times
    }
    repeat(2) { for (w in 0..2) once(w) }
    val names = listOf("guscio del foglio", "visore nel foglio", "visore senza foglio")
    val rows = (0..2).map { w ->
      val runs = (1..3).map { once(w) }
      w to (0 until 4).map { f -> runs.map { it[f] }.sorted()[1] }
    }
    println("M1b · il primo fotogramma, mediani di tre aperture (ms al PC, composizione e misura):\n" +
      rows.joinToString("\n") { (w, t) -> "%-22s %s".format(Locale.ROOT, names[w], t.joinToString("  ") { "%6.1f".format(Locale.ROOT, it) }) })
  }
}
