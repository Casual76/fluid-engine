package dev.antigravity.fluidengine.sample.novita

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationColors
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationText
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.R as UiR
import java.time.Duration
import java.util.Locale
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · K-16 (Fluid Keyboard) · La lucentezza **interna** di [FluidLiveDictationText] mentre l'app ripulisce o invia
 * le parole (`processing = true`), coi pixel veri.
 *
 * La tastiera non può farla da fuori con uno `SrcAtop`: alone e inchiostro sono composti insieme nel livello delle
 * parole, e la luce prenderebbe anche l'alone. Qui la luce è disegnata dentro il componente, **sulle sole lettere**,
 * dopo la composizione di alone e inchiostro. Le prove:
 *
 * - **spenta (di serie)** nessun fotogramma in più e il disegno è identico a prima, anche dopo averla accesa e spenta;
 * - **accesa** una fascia del colore della parola nuova scorre sulle lettere nel verso della lettura (da sinistra, e
 *   da destra in una lingua che si scrive da destra), senza rimisurare né registrare di nuovo alone e inchiostro;
 * - **movimento ridotto** nessun movimento: una tinta ferma, nessun fotogramma dopo il primo;
 * - **contrasto alto** del sistema: nessuna luce né tinta, come la parola nuova (le parole restano al contrasto pieno);
 * - **TalkBack** dice «in elaborazione» come stato del pulsante, senza regione viva.
 *
 * Per riconoscere la luce sui pixel il colore della parola nuova è un rosso pieno, e `latestWord` è null: nessuna
 * parola è colorata per conto suo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R39K16LiveDictationShineTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var text by mutableStateOf("che tempo farà domani a Firenze sabato mattina")
  private var processing by mutableStateOf(false)

  /** Vero: la chiamata scritta per la R38, senza `processing`. Cambiarlo rifà il componente da capo. */
  private var legacy by mutableStateOf(false)

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  /** Un fotogramma disegnato davvero, come in `LiveDictationTextTest`: la vista registrata in un RenderNode. */
  private fun advanceDrawing(ms: Long) {
    var left = ms
    while (left > 0) {
      advance(16)
      compose.runOnUiThread {
        val view = compose.activity.window.decorView
        val node = android.graphics.RenderNode("frame").also { it.setPosition(0, 0, view.width, view.height) }
        val canvas = node.beginRecording()
        try {
          view.draw(canvas)
        } finally {
          node.endRecording()
          node.discardDisplayList()
        }
      }
      left -= 16
    }
  }

  private fun show(
    motion: FluidMotionPolicy = FluidMotionPolicy.Default,
    direction: LayoutDirection = LayoutDirection.Ltr,
    systemContrast: Float = FluidSystemContrast.Standard,
  ) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalLayoutDirection provides direction,
          LocalFluidMotionPolicy provides motion,
          LocalFluidSystemContrast provides systemContrast,
        ) {
          Box(Modifier.size(360.dp, 320.dp).background(Sheet).testTag(Zone)) {
            if (legacy) {
              // Una chiamata scritta per la R38: senza processing, quindi la lucentezza di serie, spenta.
              FluidLiveDictationText(
                text = text, haloColor = Sheet, onCommit = {}, colors = Red, latestWord = null, modifier = Modifier.fillMaxSize(),
              )
            } else {
              FluidLiveDictationText(
                text = text, haloColor = Sheet, onCommit = {}, colors = Red, latestWord = null, modifier = Modifier.fillMaxSize(),
                processing = processing,
              )
            }
          }
        }
      }
    }
    advance(64)
  }

  private fun zone(): Rect = compose.onNodeWithTag(Zone).fetchSemanticsNode().boundsInWindow.let {
    Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  private fun pixels(image: Bitmap, area: Rect, test: (Int) -> Boolean): List<Pair<Int, Int>> {
    val out = ArrayList<Pair<Int, Int>>()
    for (y in max(0, area.top) until minOf(image.height, area.bottom)) for (x in max(0, area.left) until minOf(image.width, area.right)) {
      if (test(image.getPixel(x, y))) out += x to y
    }
    return out
  }

  /** Quanti pixel di [area] sono diversi fra [a] e [b]: zero vuol dire lo stesso disegno. */
  private fun same(a: Bitmap, b: Bitmap, area: Rect): Int {
    var diff = 0
    for (y in max(0, area.top) until minOf(a.height, area.bottom)) for (x in max(0, area.left) until minOf(a.width, area.right)) {
      if (a.getPixel(x, y) != b.getPixel(x, y)) diff++
    }
    return diff
  }

  /** La luce: rosso pieno sulle lettere. */
  private fun isRed(c: Int) = android.graphics.Color.red(c) > 170 && android.graphics.Color.green(c) < 90 && android.graphics.Color.blue(c) < 90

  /** La tinta ferma: lettere scure col rosso dentro (il rosso supera di molto verde e blu). */
  private fun isTinted(c: Int) =
    android.graphics.Color.red(c) - max(android.graphics.Color.green(c), android.graphics.Color.blue(c)) > 40 &&
      android.graphics.Color.green(c) < 120

  private fun isInk(c: Int) = android.graphics.Color.red(c) < 70 && android.graphics.Color.green(c) < 70 && android.graphics.Color.blue(c) < 90

  private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

  // ---------------------------------------------------------------------------------------------------------------

  @Test fun `spenta di serie nessun fotogramma e il disegno e' quello di prima, anche dopo averla accesa e spenta`() {
    legacy = true
    show()
    advanceDrawing(400)
    val before = capture()
    assertTrue("le lettere ci sono", pixels(before, zone(), ::isInk).size > 200)
    assertEquals("spenta: nessuna luce", 0, pixels(before, zone(), ::isRed).size)

    legacy = false
    advanceDrawing(400)
    FluidLiveDictationDiagnostics.reset()
    advanceDrawing(60 * 16)
    assertEquals("spenta: nessun disegno a parole ferme", 0L, FluidLiveDictationDiagnostics.draws)
    val off = capture()
    assertEquals("processing = false disegna come la chiamata della R38", 0, same(before, off, zone()))

    processing = true
    advanceDrawing(800)
    assertTrue("accesa si vede", pixels(capture(), zone(), ::isRed).isNotEmpty())
    processing = false
    advanceDrawing(400)
    val again = capture()
    assertEquals("spenta di nuovo: identica a prima", 0, same(before, again, zone()))
    FluidLiveDictationDiagnostics.reset()
    advanceDrawing(60 * 16)
    assertEquals("spenta di nuovo: nessun disegno", 0L, FluidLiveDictationDiagnostics.draws)
  }

  @Test fun `accesa la luce scorre sulle lettere da sinistra, senza rimisurare ne' registrare alone e inchiostro`() {
    show()
    advanceDrawing(400)
    val base = capture()
    processing = true
    advanceDrawing(32)
    FluidLiveDictationDiagnostics.reset()
    advanceDrawing(300)
    val early = capture()
    val drawsEarly = FluidLiveDictationDiagnostics.draws
    advanceDrawing(400)
    val late = capture()
    val redEarly = pixels(early, zone(), ::isRed)
    val redLate = pixels(late, zone(), ::isRed)
    assertTrue("la luce si vede (${redEarly.size} e ${redLate.size} pixel)", redEarly.size > 20 && redLate.size > 20)
    val xEarly = redEarly.map { it.first }.average()
    val xLate = redLate.map { it.first }.average()
    assertTrue("la luce va da sinistra a destra: da $xEarly a $xLate", xLate > xEarly + 20)
    // Solo sulle lettere: dove prima c'era il foglio, il foglio resta (l'alone non si accende).
    for ((x, y) in redEarly + redLate) {
      assertTrue("luce fuori dalle lettere a $x,$y", isInk(base.getPixel(x, y)) || !isSheet(base.getPixel(x, y)))
    }
    val cost = "accesa, 44 fotogrammi: misure ${FluidLiveDictationDiagnostics.layouts}, alone ${FluidLiveDictationDiagnostics.haloRecordings}, " +
      "registrazioni ${FluidLiveDictationDiagnostics.recordings}, disegni ${FluidLiveDictationDiagnostics.draws}"
    assertTrue("si muove: un disegno a fotogramma ($drawsEarly in 19 fotogrammi)", drawsEarly >= 15)
    assertEquals(cost, 0L, FluidLiveDictationDiagnostics.layouts)
    assertEquals(cost, 0L, FluidLiveDictationDiagnostics.haloRecordings)
    assertEquals(cost, 0L, FluidLiveDictationDiagnostics.recordings)
    println("R39 K-16 · costo\n$cost")
  }

  @Test fun `fra un passaggio e l'altro della luce nessun fotogramma`() {
    show()
    advanceDrawing(400)
    processing = true
    advanceDrawing(32)
    // Il passaggio dura ShineMillis, poi una pausa di ShinePauseMillis: in mezzo alla pausa nessun disegno.
    advanceDrawing(FluidLiveDictationDefaults.ShineMillis + 120L)
    FluidLiveDictationDiagnostics.reset()
    advanceDrawing(FluidLiveDictationDefaults.ShinePauseMillis - 240L)
    assertEquals("nella pausa nessun disegno", 0L, FluidLiveDictationDiagnostics.draws)
    assertEquals("e nella pausa la luce non si vede", 0, pixels(capture(), zone(), ::isRed).size)
    advanceDrawing(400)
    assertTrue("poi riparte", FluidLiveDictationDiagnostics.draws >= 10)
  }

  @Test fun `da destra a sinistra la luce scorre da destra`() {
    text = "שלום עולם יפה מאוד היום"
    show(direction = LayoutDirection.Rtl)
    advanceDrawing(400)
    processing = true
    advanceDrawing(32)
    advanceDrawing(300)
    val early = pixels(capture(), zone(), ::isRed)
    advanceDrawing(400)
    val late = pixels(capture(), zone(), ::isRed)
    assertTrue("la luce si vede (${early.size} e ${late.size} pixel)", early.size > 20 && late.size > 20)
    assertTrue("la luce va da destra a sinistra", late.map { it.first }.average() < early.map { it.first }.average() - 20)
  }

  @Test fun `col movimento ridotto la luce e' una tinta ferma, senza fotogrammi`() {
    show(motion = FluidMotionPolicy(durationScale = 0f))
    advanceDrawing(400)
    val off = capture()
    processing = true
    advanceDrawing(64)
    val first = capture()
    FluidLiveDictationDiagnostics.reset()
    advanceDrawing(900)
    val later = capture()
    assertEquals("col movimento ridotto nessun disegno dopo il primo", 0L, FluidLiveDictationDiagnostics.draws)
    assertEquals("col movimento ridotto la luce è ferma", 0, same(first, later, zone()))
    assertEquals("nessuna fascia che scorre", 0, pixels(first, zone(), ::isRed).size)
    val tinted = pixels(first, zone(), ::isTinted)
    assertTrue("una tinta ferma su tutte le lettere (${tinted.size} pixel)", tinted.size > 100)
    val z = zone()
    assertTrue("la tinta è su tutte le righe, a sinistra e a destra", tinted.any { it.first < z.centerX() } && tinted.any { it.first > z.centerX() })
    assertEquals("spenta non c'è", 0, pixels(off, zone(), ::isTinted).size)
    processing = false
    advanceDrawing(200)
    assertEquals("spenta torna com'era", 0, same(off, capture(), zone()))
  }

  @Test fun `col contrasto alto del sistema niente luce ne' tinta, e niente fotogrammi`() {
    show(systemContrast = FluidSystemContrast.High)
    advanceDrawing(400)
    val off = capture()
    processing = true
    advanceDrawing(64)
    FluidLiveDictationDiagnostics.reset()
    advanceDrawing(900)
    assertEquals(0L, FluidLiveDictationDiagnostics.draws)
    assertEquals("col contrasto alto le parole restano all'inchiostro pieno", 0, same(off, capture(), zone()))
  }

  @Test fun `TalkBack sente in elaborazione come stato, solo quando la luce e' accesa`() {
    show()
    val node = { compose.onNode(button).fetchSemanticsNode().config }
    assertNull("spenta nessuno stato", node().getOrNull(SemanticsProperties.StateDescription))
    processing = true
    advance(32)
    assertEquals("in elaborazione", node()[SemanticsProperties.StateDescription])
    assertEquals(listOf("che tempo farà domani a Firenze sabato mattina"), node()[SemanticsProperties.ContentDescription])
    assertNull("niente regione viva", node().getOrNull(SemanticsProperties.LiveRegion))
    processing = false
    advance(32)
    assertNull(node().getOrNull(SemanticsProperties.StateDescription))
    // La parola di serie viene dalle stringhe del componente: in inglese (e nelle lingue senza traduzione) «processing».
    fun word(locale: Locale): String {
      val base = compose.activity
      val config = Configuration(base.resources.configuration).apply { setLocales(LocaleList(locale)) }
      return base.createConfigurationContext(config).getString(UiR.string.fluid_live_dictation_processing)
    }
    assertEquals("in elaborazione", word(Locale.ITALY))
    assertEquals("processing", word(Locale.US))
    assertEquals("processing", word(Locale.GERMANY))
  }

  private fun isSheet(c: Int) =
    android.graphics.Color.red(c) > 200 && android.graphics.Color.green(c) > 200 && android.graphics.Color.blue(c) > 210

  private companion object {
    const val Zone = "zona"
    val Sheet = Color(0xFFE4DFF4)
    val Red = FluidLiveDictationColors(ink = Color(0xFF141925), accent = Color.Red, press = FluidLiveDictationDefaults.pressColor(Color(0xFF141925)))
  }
}
