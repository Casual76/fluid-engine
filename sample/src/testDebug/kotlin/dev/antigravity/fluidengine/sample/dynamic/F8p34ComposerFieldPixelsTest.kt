@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.dynamic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle
import dev.antigravity.fluidengine.ui.fluid.FluidComposerSlots
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchFieldDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSearchTrailing
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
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
 * F8.34 · Il campo dei messaggi, sui pixel. Alessio, 29/11/2026 alle 16:35, sulla chat «Anna» della galleria (Tab S9 in
 * formato telefono): (1) «Messaggio» stava più in alto del «+» e del microfono; (2) il campo era un rettangolo con gli angoli
 * arrotondati e non una capsula; (3) la foto allegata stava più a sinistra del «+», coi margini diversi da quelli del resto.
 *
 * Un campo di prova come quello della scena (`FluidSearchSpec.message` col «+», il microfono e il vassoio) su una pagina
 * vuota, così il bordo del vetro si legge contro la pagina. Il vetro è quello di ripiego di Robolectric (niente shader): si
 * misurano la sagoma e le posizioni, non il materiale.
 * - **la linea di centro** (chiaro e scuro): il centro della riga del testo (quello delle maiuscole), del «+» e del
 *   microfono stanno sulla stessa linea, a riposo, scrivendo (con «Invia» e il cursore) e sull'ultima riga di due;
 * - **la forma**: su una riga una capsula vera (raggio 26 dp, metà dei 52 del campo); con una foto il campo cresce e gli
 *   angoli restano quelli, sopra e sotto;
 * - **i margini**: il «+» e il microfono hanno il centro a 26 dp dal bordo (dischi da 44 a 4 dp dal bordo, concentrici alla
 *   capsula); una foto o un file stanno a 16 dp dal bordo sinistro come da quello alto, e la foto ha il raggio
 *   concentrico, 26 − 16 = 10 dp.
 *
 * Le misure di ogni prova si scrivono in `build/reports/f8-34/misure/`, coi ritagli del campo.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-xxhdpi")
class F8p34ComposerFieldPixelsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private var primary: Int = 0
  private val out = File("build/reports/f8-34/misure")
  private val notes = StringBuilder()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private enum class Tray { None, Photo, File }

  /** Il testo e l'apertura del campo, tenuti dalla prova come li tiene la scena. */
  private class Harness {
    var text by mutableStateOf("")
    var active by mutableStateOf(false)
  }

  private fun show(dark: Boolean, tray: Tray, harness: Harness = Harness()) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        primary = MaterialTheme.colorScheme.primary.toArgb()
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            FluidScreen(
              title = "Anna",
              search = FluidSearchSpec.message(
                harness.text, { harness.text = it }, onSend = {},
                active = harness.active, onActiveChange = { harness.active = it },
                composer = FluidComposerSlots(
                  leading = {
                    FluidCapsuleAction(FluidIcons.Add, "Aggiungi un allegato", onClick = {}, size = FluidSearchFieldDefaults.ActionSize)
                  },
                  attachments = when (tray) {
                    Tray.None -> null
                    else -> {
                      {
                        // Come la scena «Messaggio»: il vassoio scorre di lato.
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                          FluidComposerAttachment(
                            if (tray == Tray.Photo) "Foto" else "Documento", onRemove = {}, onOpen = {},
                            style = if (tray == Tray.Photo) FluidComposerAttachmentStyle.Photo else FluidComposerAttachmentStyle.File,
                          ) { Box(Modifier.fillMaxSize().background(Swatch)) }
                        }
                      }
                    }
                  },
                  trailing = FluidSearchTrailing.voice(onVoice = {}),
                ),
              ),
            ) { }
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    advance(900)
  }

  private val density: Float get() = view.resources.displayMetrics.density

  /** Il campo a riposo: il nodo che lo apre («Messaggio», un tasto senza testo da scrivere). I suoi confini sono la riga in basso. */
  private fun restField(): Rect {
    val node: SemanticsNode = compose.onAllNodes(hasText("Messaggio") or hasContentDescription("Messaggio")).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config && SemanticsActions.SetText !in it.config }
    return node.boundsInWindow
  }

  private fun activate(harness: Harness, text: String) {
    compose.runOnUiThread { harness.active = true }
    advance(900)
    compose.onNode(hasSetTextAction()).performTextReplacement(text)
    advance(1_100)
  }

  /** La finestra intera, con `PixelCopy`. */
  private fun capture(): Bitmap {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle {
      PixelCopy.request(window, AndroidRect(0, 0, decor.width, decor.height), bitmap, { result = it },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  // --- I pixel ---------------------------------------------------------------------------------------------------------

  private fun red(c: Int) = (c shr 16) and 0xFF
  private fun green(c: Int) = (c shr 8) and 0xFF
  private fun blue(c: Int) = c and 0xFF
  private fun diff(a: Int, b: Int) = maxOf(abs(red(a) - red(b)), abs(green(a) - green(b)), abs(blue(a) - blue(b)))
  private fun Bitmap.at(x: Int, y: Int): Int = getPixel(x.coerceIn(0, width - 1), y.coerceIn(0, height - 1))
  private fun px(dp: Float): Int = (dp * density).roundToInt()
  private fun dp(px: Float): Float = px / density

  /** La pagina nella stessa riga, al bordo sinistro dello schermo (lontano dal vetro e dalla sua ombra). */
  private fun Bitmap.page(y: Int): Int = at(px(3f), y)

  /**
   * Vetro: un tono diverso da quello della pagina nella stessa riga. Il vetro di ripiego di Robolectric ha la tinta del
   * tema (verde acqua: 233, 242, 240 in chiaro), la pagina e la sua ombra sono grigie (238, 239, 243 e più scure). La
   * luminosità non basta: in chiaro il vetro è appena più scuro della pagina, e l'ombra attorno lo è di più. Il tono
   * (rosso − verde, verde − blu) l'ombra non lo cambia.
   */
  private fun Bitmap.glass(x: Int, y: Int): Boolean {
    val c = at(x, y)
    val p = page(y)
    return abs((red(c) - green(c)) - (red(p) - green(p))) + abs((green(c) - blue(c)) - (green(p) - blue(p))) >= GlassTone
  }

  /** Il bordo sinistro del vetro nella riga [y]: il primo pixel di vetro da [from] verso destra. */
  private fun Bitmap.leftEdge(y: Int, from: Int, to: Int): Int? = (from until to).firstOrNull { glass(it, y) }

  /** Il bordo alto del vetro nella colonna [x], salendo da [fromY]: tre righe di pagina di fila chiudono il vetro. */
  private fun Bitmap.glassTop(x: Int, fromY: Int): Int {
    var y = fromY
    var miss = 0
    var last = fromY
    while (y > 0) {
      if (glass(x, y)) {
        miss = 0
        last = y
      } else if (++miss >= 3) return last
      y--
    }
    return last
  }

  /** I confini dei pixel che [hit] accetta nel rettangolo, o null. */
  private fun Bitmap.bounds(left: Int, top: Int, right: Int, bottom: Int, hit: (Int) -> Boolean): Rect? {
    var l = Int.MAX_VALUE
    var t = Int.MAX_VALUE
    var r = Int.MIN_VALUE
    var b = Int.MIN_VALUE
    for (y in top until bottom) for (x in left until right) if (hit(at(x, y))) {
      l = minOf(l, x); t = minOf(t, y); r = maxOf(r, x + 1); b = maxOf(b, y + 1)
    }
    return if (l == Int.MAX_VALUE) null else Rect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat())
  }

  /** La prima lettera dopo [from] nella fascia [top]–[bottom]: le colonne d'inchiostro di fila. */
  private fun Bitmap.firstLetter(from: Int, to: Int, top: Int, bottom: Int, ink: (Int) -> Boolean): Rect? {
    fun hasInk(x: Int) = (top until bottom).any { ink(at(x, it)) }
    val start = (from until to).firstOrNull { hasInk(it) } ?: return null
    var end = start
    while (end < to && hasInk(end)) end++
    return bounds(start, top, end, bottom, ink)
  }

  /** Il campo misurato in una fotografia: la riga in basso (dal nodo), il vetro, il «+», il testo, il tasto a destra. */
  private class Measure(val field: Rect, val plus: Rect, val letter: Rect?, val key: Rect, val cursor: Rect?)

  private fun Bitmap.measure(field: Rect, textBand: Pair<Float, Float>? = null): Measure {
    val top = field.top.toInt()
    val bottom = field.bottom.toInt()
    val left = field.left.toInt()
    val right = field.right.toInt()
    // Il vetro vuoto al centro della riga: il riferimento dell'inchiostro.
    val ref = at(field.center.x.toInt(), field.center.y.toInt())
    val ink = { c: Int -> diff(c, ref) > InkContrast }
    val inner = px(3f)
    val plus = need("il «+» si vede", bounds(left + inner, top + inner, left + px(40f), bottom - inner, ink))
    val band = textBand?.let { (from, to) -> bottom - px(from) to bottom - px(to) } ?: (top + inner to bottom - inner)
    val letter = firstLetter(left + px(41f), left + px(220f), band.first, band.second) { c -> ink(c) && diff(c, primary) > 60 }
    val key = need("il tasto a destra si vede", bounds(right - px(50f), top + inner, right - inner, bottom - inner, ink))
    val cursor = bounds(left + px(41f), top + inner, left + px(260f), bottom - inner) { c -> diff(c, primary) < 40 && diff(c, ref) > 60 }
    return Measure(field, plus, letter, key, cursor)
  }

  private fun <T : Any> need(message: String, value: T?): T {
    assertTrue(message, value != null)
    return value!!
  }

  private fun note(line: String) {
    notes.appendLine(line)
    println("F8.34 · $line")
  }

  private fun save(name: String, bitmap: Bitmap, field: Rect, aboveDp: Float = 120f) {
    out.mkdirs()
    val top = (field.top - px(aboveDp)).toInt().coerceAtLeast(0)
    val crop = Bitmap.createBitmap(bitmap, 0, top, bitmap.width, (field.bottom.toInt() + px(12f) - top).coerceAtMost(bitmap.height - top))
    File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
    File(out, "$name.txt").writeText(notes.toString())
  }

  // --- 1. La linea di centro -------------------------------------------------------------------------------------------

  private fun checkCenters(name: String, m: Measure, typing: Boolean) {
    val plusY = dp(m.plus.center.y)
    val keyY = dp(m.key.center.y)
    val letter = need("$name: la prima lettera si vede", m.letter)
    val textY = dp(letter.center.y)
    note("$name: centro del «+» ${"%.2f".format(plusY)}, del testo (maiuscola) ${"%.2f".format(textY)}, del tasto a destra " +
      "${"%.2f".format(keyY)} dp; «+» a ${"%.2f".format(dp(m.plus.center.x - m.field.left))} dp dal bordo sinistro, tasto a " +
      "${"%.2f".format(dp(m.field.right - m.key.center.x))} dp dal destro; riga ${dp(m.field.top)}–${dp(m.field.bottom)}" +
      (m.cursor?.let { "; cursore ${"%.2f".format(dp(it.top))}–${"%.2f".format(dp(it.bottom))}" } ?: "; cursore non visto"))
    assertEquals("$name: il testo ha il centro sulla linea del «+» (testo $textY, «+» $plusY dp)", plusY, textY, CenterTolerance)
    assertEquals("$name: il tasto a destra ha il centro sulla linea del «+» (tasto $keyY, «+» $plusY dp)", plusY, keyY,
      if (typing) CenterTolerance else GlyphTolerance)
    assertEquals("$name: il «+» sta al centro della riga da 52 dp", dp(m.field.center.y), plusY, CenterTolerance)
    if (typing) m.cursor?.let {
      assertEquals("$name: il cursore ha il centro sulla linea del «+»", plusY, dp(it.center.y), CenterTolerance)
    }
  }

  private fun centersAtRest(dark: Boolean) {
    val theme = if (dark) "scuro" else "chiaro"
    show(dark, Tray.None)
    val field = restField()
    val shot = capture()
    val m = shot.measure(field)
    checkCenters("a riposo, $theme", m, typing = false)
    save("centro-riposo-$theme", shot, field)
  }

  private fun centersTyping(dark: Boolean) {
    val theme = if (dark) "scuro" else "chiaro"
    val harness = Harness()
    show(dark, Tray.None, harness)
    val field = restField()
    activate(harness, "Ciao")
    val shot = capture()
    val m = shot.measure(field)
    checkCenters("scrivendo «Ciao», $theme", m, typing = true)
    save("centro-scrivendo-$theme", shot, field)
  }

  @Test fun `a riposo il testo, il più e il microfono hanno il centro sulla stessa linea, in chiaro`() = centersAtRest(false)

  @Test fun `a riposo il testo, il più e il microfono hanno il centro sulla stessa linea, in scuro`() = centersAtRest(true)

  @Test fun `scrivendo il testo, il cursore, il più e Invia hanno il centro sulla stessa linea, in chiaro`() = centersTyping(false)

  @Test fun `scrivendo il testo, il cursore, il più e Invia hanno il centro sulla stessa linea, in scuro`() = centersTyping(true)

  @Test fun `su due righe l'ultima ha il centro sulla linea del più e di Invia`() {
    val harness = Harness()
    show(false, Tray.None, harness)
    val field = restField()
    activate(harness, "Ciao Anna\nCi vediamo domani")
    val shot = capture()
    // Solo l'ultima riga: la fascia da 34 a 4 dp sopra il fondo del campo (la prima riga sta sopra).
    val m = shot.measure(field, textBand = 34f to 4f)
    checkCenters("due righe, l'ultima", m, typing = true)
    save("centro-due-righe-chiaro", shot, field, aboveDp = 160f)
  }

  // --- 2. La forma ------------------------------------------------------------------------------------------------------

  /** Il bordo sinistro atteso: la sagoma di serie del campo, disegnata da sola su una tela grande quanto il vetro. */
  private fun expectedLeft(widthPx: Int, heightPx: Int): IntArray {
    val outline = ContinuousCornerShape(FieldRadius).createOutline(Size(widthPx.toFloat(), heightPx.toFloat()), LayoutDirection.Ltr,
      Density(density))
    val path = Path().apply { addOutline(outline) }.asAndroidPath()
    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK })
    return IntArray(heightPx) { y -> (0 until widthPx).firstOrNull { (bitmap.getPixel(it, y) ushr 24) >= 128 } ?: widthPx }
  }

  /**
   * Confronta il bordo sinistro del vetro (da [glassTop] a [glassBottom], righe di pixel) con la capsula da 26 dp: lo
   * scarto di ogni riga rispetto alla riga di mezzo, misurato e atteso. Salta [skipDp] in cima e in fondo, dove il bordo è
   * quasi orizzontale e un pixel in verticale vale molti dp.
   */
  private fun Bitmap.checkLeftProfile(name: String, field: Rect, glassTop: Int, glassBottom: Int, skipDp: Float = 5f) {
    val height = glassBottom - glassTop
    val expected = expectedLeft(field.width.roundToInt(), height)
    val mid = glassTop + height / 2
    val from = field.left.toInt() - px(8f)
    val to = field.left.toInt() + px(40f)
    val midX = need("$name: il bordo del vetro a metà altezza", leftEdge(mid, from, to))
    var worst = 0f
    var worstAt = 0
    val rows = StringBuilder()
    for (y in glassTop + px(skipDp) until glassBottom - px(skipDp)) {
      val x = leftEdge(y, from, to) ?: continue
      val measured = dp((x - midX).toFloat())
      val wanted = dp((expected[y - glassTop] - expected[height / 2]).toFloat())
      val error = abs(measured - wanted)
      if ((y - glassTop) % px(2f) == 0) rows.append("  ${"%.1f".format(dp((y - glassTop).toFloat()))} dp: misurato ${"%.2f".format(measured)}, capsula ${"%.2f".format(wanted)}\n")
      if (error > worst) {
        worst = error
        worstAt = y
      }
    }
    note("$name: vetro alto ${"%.1f".format(dp(height.toFloat()))} dp, scarto massimo dalla capsula ${"%.2f".format(worst)} dp a " +
      "${"%.1f".format(dp((worstAt - glassTop).toFloat()))} dp dall'alto\n$rows")
    assertTrue("$name: il bordo è quello della capsula da 26 dp (scarto massimo ${"%.2f".format(worst)} dp a " +
      "${"%.1f".format(dp((worstAt - glassTop).toFloat()))} dp dall'alto)", worst <= ShapeTolerance)
  }

  @Test fun `su una riga il campo e' una capsula vera`() {
    show(false, Tray.None)
    val field = restField()
    val shot = capture()
    shot.checkLeftProfile("una riga", field, field.top.roundToInt(), field.bottom.roundToInt())
    save("forma-una-riga", shot, field)
  }

  @Test fun `con una foto il campo cresce e gli angoli restano quelli della capsula`() {
    show(false, Tray.Photo)
    val field = restField()
    val shot = capture()
    // La colonna del bordo alto: a destra, lontano dal vassoio e sopra il microfono.
    val top = shot.glassTop(field.right.toInt() - px(70f), field.center.y.toInt())
    note("con una foto: vetro da ${dp(top.toFloat())} a ${dp(field.bottom)} dp")
    assertTrue("il campo è cresciuto sopra la riga", dp(field.top - top) > 40f)
    shot.checkLeftProfile("con una foto", field, top, field.bottom.roundToInt())
    save("forma-con-foto", shot, field, aboveDp = 170f)
  }

  // --- 3. I margini -----------------------------------------------------------------------------------------------------

  @Test fun `il più e il microfono hanno il centro a 26 dp dal bordo, concentrici alla capsula`() {
    show(false, Tray.None)
    val field = restField()
    val shot = capture()
    val m = shot.measure(field)
    val plusX = dp(m.plus.center.x - field.left)
    val keyX = dp(field.right - m.key.center.x)
    val plusBottom = dp(field.bottom - m.plus.center.y)
    note("margini: «+» a $plusX dp dal bordo sinistro e $plusBottom dal fondo, microfono a $keyX dp dal destro")
    save("margini-tasti", shot, field)
    assertEquals("il «+» ha il centro a 26 dp dal bordo sinistro ($plusX)", 26f, plusX, CenterTolerance)
    assertEquals("il microfono ha il centro a 26 dp dal bordo destro ($keyX)", 26f, keyX, GlyphTolerance)
    assertEquals("il «+» ha il centro a 26 dp dal fondo ($plusBottom)", 26f, plusBottom, CenterTolerance)
  }

  /** Quanti dp² dell'angolo in alto a sinistra di [tile] (un quadrato di [side] dp) non sono della foto. */
  private fun Bitmap.cornerGap(tile: Rect, side: Float): Float {
    var count = 0
    for (y in tile.top.toInt() until tile.top.toInt() + px(side)) for (x in tile.left.toInt() until tile.left.toInt() + px(side)) {
      if (diff(at(x, y), Swatch.toArgb()) > 60) count++
    }
    // `density` qui sarebbe quella della bitmap (un Int): la scala della finestra è della prova.
    val scale = this@F8p34ComposerFieldPixelsTest.density
    return count / (scale * scale)
  }

  /** Lo stesso conto sulla sagoma attesa: [radius] dp con gli angoli continui dell'engine, grande quanto [tile]. */
  private fun expectedCornerGap(tile: Rect, side: Float, radius: Float): Float {
    val w = tile.width.roundToInt()
    val h = tile.height.roundToInt()
    val outline = ContinuousCornerShape(radius.dp).createOutline(Size(w.toFloat(), h.toFloat()), LayoutDirection.Ltr, Density(density))
    val path = Path().apply { addOutline(outline) }.asAndroidPath()
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK })
    var count = 0
    for (y in 0 until px(side)) for (x in 0 until px(side)) if ((bitmap.getPixel(x, y) ushr 24) < 128) count++
    return count / (density * density)
  }

  @Test fun `una foto sta a 16 dp dal bordo sinistro come da quello alto, col raggio concentrico`() {
    show(false, Tray.Photo)
    val field = restField()
    val shot = capture()
    val top = shot.glassTop(field.right.toInt() - px(70f), field.center.y.toInt())
    val tile = need("la foto si vede", shot.bounds(field.left.toInt(), top, field.right.toInt(), field.top.toInt()) { diff(it, Swatch.toArgb()) < 30 })
    val left = dp(tile.left - field.left)
    val above = dp(tile.top - top)
    val inset = max(left, above)
    val measured = shot.cornerGap(tile, 14f)
    val wanted = expectedCornerGap(tile, 14f, FieldRadius.value - inset)
    note("foto: ${dp(tile.width)} × ${dp(tile.height)} dp, a $left dp dal bordo sinistro e $above da quello alto; angolo: " +
      "$measured dp² fuori dalla foto, attesi $wanted (raggio ${FieldRadius.value - inset} dp)")
    save("margini-foto", shot, field, aboveDp = 170f)
    assertEquals("la foto sta a 16 dp dal bordo sinistro del campo ($left)", 16f, left, MarginTolerance)
    assertEquals("la foto sta a 16 dp dal bordo alto del campo ($above)", 16f, above, MarginTolerance)
    assertEquals("l'angolo della foto è concentrico a quello del campo: raggio 26 − $inset ($measured dp² contro $wanted)",
      wanted, measured, wanted * 0.25f)
  }

  @Test fun `un file sta a 16 dp dal bordo sinistro come da quello alto`() {
    show(false, Tray.File)
    val field = restField()
    val shot = capture()
    val top = shot.glassTop(field.right.toInt() - px(40f), field.center.y.toInt())
    // L'anteprima del file (44 × 56 dp) sta a 6 dp dal bordo sinistro del riquadro e al centro dei suoi 64 dp.
    val sheet = need("l'anteprima del file si vede", shot.bounds(field.left.toInt(), top, field.right.toInt(), field.top.toInt()) { diff(it, Swatch.toArgb()) < 30 })
    val tile = compose.onAllNodes(hasContentDescription("Documento")).fetchSemanticsNodes()
      .single { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Documento") }.boundsInWindow
    val left = dp(tile.left - field.left)
    val above = dp(tile.top - top)
    note("file: riquadro a $left dp dal bordo sinistro e $above da quello alto; anteprima a ${dp(sheet.left - field.left)} e " +
      "${dp(sheet.top - top)} dp")
    save("margini-file", shot, field, aboveDp = 170f)
    assertEquals("l'anteprima sta 6 dp dentro il riquadro", 6f, dp(sheet.left - tile.left), MarginTolerance)
    assertEquals("il file sta a 16 dp dal bordo sinistro del campo ($left)", 16f, left, MarginTolerance)
    assertEquals("il file sta a 16 dp dal bordo alto del campo ($above)", 16f, above, MarginTolerance)
  }

  private companion object {
    /** Il raggio della capsula a una riga: metà del campo da 52 dp. */
    val FieldRadius = 26.dp

    /** Il colore della foto e dell'anteprima di prova: lontano dal vetro e dall'inchiostro in chiaro e in scuro. */
    val Swatch = Color(0xFFD9442B)

    /** Quanto il tono del vetro si stacca da quello della pagina (le due differenze dei canali, sommate). */
    const val GlassTone = 6

    /** Quanto l'inchiostro si stacca dal vetro (il canale che cambia di più). */
    const val InkContrast = 80

    /** Un dp: due righe d'inchiostro allineate al pixel, con l'antialias. */
    const val CenterTolerance = 1f

    /** Il microfono non è simmetrico in alto e in basso (il gambo): un dp e mezzo. */
    const val GlyphTolerance = 1.5f

    /** Il bordo del vetro contro la capsula: il filo del bordo e l'antialias. */
    const val ShapeTolerance = 1.5f

    /** I margini di un allegato: l'antialias dei bordi. */
    const val MarginTolerance = 1f
  }
}
