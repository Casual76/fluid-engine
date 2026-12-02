@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.dynamic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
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
 * F8.34b · La fila degli allegati scorre fino al bordo del vetro, come in Messaggi di iOS (scelta di Alessio del
 * 29/11/2026). Nella scena vera «Messaggio», in formato telefono (412 dp a 3×), con la foto del razzo, il PDF e la foto di
 * Eileen Collins, che insieme non ci stanno:
 * - **la finestra della fila è larga quanto il vetro**: mentre scorre, gli allegati arrivano fino al bordo del campo e ci
 *   spariscono dietro, tagliati dalla sua curva (prima la fila si fermava a 16 dp dal bordo, e lì si tagliava di netto);
 * - **da ferma la fila resta a 16 dp**: all'inizio il primo allegato, alla fine l'ultimo (quello che se ne vede: F8.34c);
 * - **il margine c'è dal primo fotogramma**: la prima foto compare già a 16 dp dal bordo, senza il fotogramma a 6 dp di
 *   F8.34 (col movimento ridotto, perché la comparsa sfocata non sposti i confini);
 * - le catture della fila scorsa a metà, in chiaro e in scuro, anche in «Aria», vanno in `build/reports/f8-34b/catture/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-xxhdpi",
  shadows = [ShadowFirstPagePdfRenderer::class, ShadowFirstPagePdfPage::class])
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
class F8p34bTrayEdgeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/f8-34b")

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advance(ms: Int) = repeat((ms + 15) / 16) { frame() }

  private fun open(scene: DynamicScene, dark: Boolean = false, reduced: Boolean = false) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals,
          LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(0f) else LocalFluidMotionPolicy.current) {
          Box(Modifier.fillMaxSize()) {
            DynamicElementsPage(onBack = {}, initial = scene)
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    advance(900)
  }

  private val density: Float get() = compose.activity.resources.displayMetrics.density
  private fun dp(px: Float) = px / density
  private fun px(dp: Float) = (dp * density).roundToInt()

  /** L'unico nodo che si chiama esattamente [description]. */
  private fun node(description: String): SemanticsNode =
    compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes()
      .single { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(description) }

  private fun exists(description: String) =
    compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes()
      .any { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(description) }

  /** Il campo: il nodo che lo apre («Messaggio»); i suoi confini sono la riga in basso, e i lati quelli del vetro. */
  private fun field(prompt: String = "Messaggio"): Rect =
    compose.onAllNodes(hasText(prompt) or hasContentDescription(prompt)).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config && SemanticsActions.SetText !in it.config }.boundsInWindow

  /** La fila che scorre: lo scorrevole che contiene [label]. */
  private fun tray(label: String): SemanticsNode = compose.onAllNodes(
    SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and hasAnyDescendant(hasContentDescription(label)),
    useUnmergedTree = true,
  ).fetchSemanticsNodes().single()

  private fun scrollTray(label: String, fraction: Float) {
    val node = tray(label)
    val range = node.config[SemanticsProperties.HorizontalScrollAxisRange]
    val by = range.maxValue() * fraction - range.value()
    compose.runOnUiThread { node.config[SemanticsActions.ScrollBy].action?.invoke(by, 0f) }
    advance(600)
  }

  private fun clickAdd(description: String = "Aggiungi un allegato") {
    val add = compose.onAllNodes(hasContentDescription(description) and hasClickAction()).fetchSemanticsNodes().first()
    compose.runOnUiThread { add.config[SemanticsActions.OnClick].action?.invoke() }
    Snapshot.sendApplyNotifications()
  }

  /** I file delle scene si preparano in sottofondo: l'allegato si apre quando il suo file è pronto. */
  private fun waitUntilOpens(label: String) {
    fun opens() = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
      .any { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(label) }
    var tries = 0
    while (!opens() && tries++ < 200) {
      advance(32)
      Thread.sleep(25)
    }
    assertTrue("«$label» si apre (il suo file è pronto)", opens())
    repeat(10) { advance(32); Thread.sleep(25) }
    advance(600)
  }

  /** «Messaggio» con la foto del razzo, il PDF e la foto di Eileen Collins: insieme non ci stanno. */
  private fun messageWithThree(dark: Boolean = false) {
    open(DynamicScene.MessageComposer, dark)
    repeat(3) {
      clickAdd()
      advance(900)
    }
    waitUntilOpens("Foto 1")
    waitUntilOpens("Foto 3")
  }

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

  private fun shot(name: String, dark: Boolean): Bitmap {
    val bitmap = capture()
    val height = px(340f).coerceAtMost(bitmap.height)
    val crop = Bitmap.createBitmap(bitmap, 0, bitmap.height - height, bitmap.width, height)
    File(out, "catture").mkdirs()
    File(out, "catture/$name-${if (dark) "scuro" else "chiaro"}.png").outputStream().use {
      crop.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
    return bitmap
  }

  private fun channel(c: Int, shift: Int) = (c shr shift) and 0xFF
  private fun diff(a: Int, b: Int) = maxOf(abs(channel(a, 16) - channel(b, 16)), abs(channel(a, 8) - channel(b, 8)),
    abs(channel(a, 0) - channel(b, 0)))
  private fun Bitmap.at(x: Int, y: Int): Int = getPixel(x.coerceIn(0, width - 1), y.coerceIn(0, height - 1))

  /** Il bordo sinistro atteso del vetro alto [heightPx], riga per riga: la sagoma del campo (capsula da 26 dp). */
  private fun expectedLeft(widthPx: Int, heightPx: Int): IntArray {
    val outline = ContinuousCornerShape(26.dp).createOutline(Size(widthPx.toFloat(), heightPx.toFloat()), LayoutDirection.Ltr,
      Density(density))
    val path = Path().apply { addOutline(outline) }.asAndroidPath()
    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    Canvas(bitmap).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK })
    return IntArray(heightPx) { y -> (0 until widthPx).firstOrNull { (bitmap.getPixel(it, y) ushr 24) >= 128 } ?: widthPx }
  }

  // --- 1. La finestra della fila è larga quanto il vetro ---------------------------------------------------------------

  @Test fun `la fila che scorre e' larga quanto il vetro, e da ferma resta a 16 dp`() {
    messageWithThree()
    val glass = field()
    val node = tray("Foto 1")
    val viewport = node.boundsInWindow
    val range = node.config[SemanticsProperties.HorizontalScrollAxisRange]
    println("F8.34b · vetro ${dp(glass.left)}–${dp(glass.right)} dp, fila ${dp(viewport.left)}–${dp(viewport.right)} dp, " +
      "scorre di ${dp(range.maxValue())} dp")
    assertTrue("la fila non ci sta e scorre (${range.maxValue()} px)", range.maxValue() > 0f)
    assertEquals("la fila comincia al bordo sinistro del vetro", dp(glass.left), dp(viewport.left), 1f)
    assertEquals("la fila finisce al bordo destro del vetro", dp(glass.right), dp(viewport.right), 1f)
    // Da ferma, all'inizio: il primo allegato a 16 dp dal bordo.
    scrollTray("Foto 1", 0f)
    assertEquals("all'inizio la foto sta a 16 dp dal bordo sinistro", 16f, dp(node("Foto 1").boundsInWindow.left - glass.left), 1f)
    // Alla fine: l'ultima foto a 16 dp dal bordo destro. F8.34c: lo spazio vuoto della sua X (16 dp) entra nel margine;
    // prima si sommava, e sul Tab S9 si vedevano 32 dp (le misure da ferma in `F8p34cTrayEndsTest`).
    scrollTray("Foto 1", 1f)
    val last = node("Foto 3").boundsInWindow
    assertEquals("alla fine l'ultima foto sta a 16 dp dal bordo destro", 16f, dp(glass.right - last.right), 1f)
  }

  // --- 2. Scorsa a metà: fino al bordo, e dietro la curva --------------------------------------------------------------

  /** Quanti pixel, fra 4 e 12 dp dal bordo sinistro e a metà altezza della foto, si staccano dal vetro vuoto [ref]. */
  private fun Bitmap.underTheOldMargin(glass: Rect, photo: Rect, ref: Int): Pair<Int, Int> {
    var content = 0
    var total = 0
    for (y in photo.top.toInt() + px(20f) until photo.bottom.toInt() - px(20f)) {
      for (x in glass.left.toInt() + px(4f) until glass.left.toInt() + px(12f)) {
        total++
        if (diff(at(x, y), ref) > 40) content++
      }
    }
    return content to total
  }

  private fun halfScrolled(dark: Boolean) {
    messageWithThree(dark)
    val glass = field()
    // Ferma all'inizio: fra 4 e 12 dp dal bordo c'è solo vetro (con la chat sfocata dietro): il fondo della misura.
    scrollTray("Foto 1", 0f)
    val rest = node("Foto 1").boundsInWindow
    val still = capture()
    // Il vetro vuoto della fila: in alto a destra, sopra gli allegati (16 dp di vetro sopra di loro), lontano da tutti.
    val ref = still.at(glass.right.toInt() - px(70f), rest.top.toInt() - px(8f))
    val (before, total) = still.underTheOldMargin(glass, rest, ref)
    // Scorsa a metà: la foto passa sotto il vecchio margine (il cielo del razzo, scuro sul vetro chiaro, blu sul vetro scuro).
    scrollTray("Foto 1", 0.5f)
    val photo = node("Foto 1").boundsInWindow
    val screen = shot("messaggio-scorsa-meta", dark)
    val (content, _) = screen.underTheOldMargin(glass, photo, ref)
    println("F8.34b · scorsa a metà (${if (dark) "scuro" else "chiaro"}): foto ${dp(photo.left - glass.left)}–" +
      "${dp(photo.right - glass.left)} dp dal bordo; fra 4 e 12 dp dal bordo $content pixel della foto su $total " +
      "(ferma: $before)")
    assertTrue("scorsa a metà la foto arriva sotto il vecchio margine di 16 dp: $content pixel su $total (ferma $before)",
      content - before > total / 2)
    // Ci sparisce dietro: appena fuori dalla curva del vetro, all'altezza della foto, non c'è la foto ma la pagina.
    val glassTop = photo.top.toInt() - px(16f)
    val edge = expectedLeft(glass.width.roundToInt(), glass.bottom.toInt() - glassTop)
    val row = photo.top.toInt() + px(2f)
    val outsideX = glass.left.toInt() + edge[row - glassTop] - px(1f)
    val page = screen.at(px(2f), row)
    val outside = screen.at(outsideX, row)
    println("F8.34b · fuori dalla curva (${dp(outsideX - glass.left)} dp dal bordo): %08x, pagina %08x".format(outside, page))
    assertTrue("appena fuori dalla curva del vetro c'è la pagina, non la foto: %08x contro %08x".format(outside, page),
      diff(outside, page) < 40)
  }

  @Test fun `scorsa a meta' la fila arriva al bordo curvo e ci sparisce dietro, in chiaro`() = halfScrolled(dark = false)

  @Test fun `scorsa a meta' la fila arriva al bordo curvo e ci sparisce dietro, in scuro`() = halfScrolled(dark = true)

  // --- 3. Il margine dal primo fotogramma ------------------------------------------------------------------------------

  /**
   * Il bordo sinistro della foto del razzo **nei pixel**, nella fascia della fila sopra la riga del testo: la prima colonna
   * col cielo blu scuro della foto (il blu supera il rosso, ed è scuro). La chat dietro il vetro è grigia e non conta.
   */
  private fun photoLeft(screen: Bitmap, glass: Rect): Float? {
    for (x in glass.left.toInt() until glass.right.toInt()) {
      for (y in glass.top.toInt() - px(84f) until glass.top.toInt() - px(4f)) {
        val c = screen.at(x, y)
        if (channel(c, 0) - channel(c, 16) > 25 && channel(c, 16) + channel(c, 8) + channel(c, 0) < 360) return dp(x - glass.left)
      }
    }
    return null
  }

  /**
   * Il centro del cerchio della X della foto **nei pixel** (si disegna anche quando la miniatura non c'è ancora): le
   * colonne con un pixel bianco (la X) fra due scuri a 3 dp (il velo del cerchio), nella fascia della fila.
   */
  private fun xDiscCenter(screen: Bitmap, glass: Rect): Float? {
    val hits = mutableListOf<Int>()
    for (x in glass.left.toInt() + px(3f) until glass.right.toInt() - px(3f)) {
      for (y in glass.top.toInt() - px(84f) until glass.top.toInt() - px(4f)) {
        fun sum(c: Int) = channel(c, 16) + channel(c, 8) + channel(c, 0)
        if (sum(screen.at(x, y)) > 690 && sum(screen.at(x - px(3f), y)) < 330 && sum(screen.at(x + px(3f), y)) < 330) {
          hits += x
          break
        }
      }
    }
    if (hits.isEmpty()) return null
    // Il primo gruppo di colonne (la X della prima foto).
    val group = hits.takeWhile { it - hits.first() < px(14f) }
    return dp(group.average().toFloat() - glass.left)
  }

  /**
   * Quanto è alto il vetro del campo nella fotografia, in dp: dalla riga in basso si sale nella colonna a 70 dp dal bordo
   * destro finché il tono è quello del vetro (verde acqua) e non quello grigio della pagina (lo stesso criterio di
   * `F8p34ComposerFieldPixelsTest`).
   */
  private fun glassHeight(screen: Bitmap, glass: Rect): Float {
    val x = glass.right.toInt() - px(70f)
    fun tone(c: Int) = (channel(c, 16) - channel(c, 8)) to (channel(c, 8) - channel(c, 0))
    fun isGlass(y: Int): Boolean {
      val (a, b) = tone(screen.at(x, y))
      val (pa, pb) = tone(screen.at(px(3f), y))
      return abs(a - pa) + abs(b - pb) >= 6
    }
    var y = glass.center.y.toInt()
    var miss = 0
    var top = y
    while (y > 0 && miss < 3) {
      if (isGlass(y)) { miss = 0; top = y } else miss++
      y--
    }
    return dp(glass.bottom - top)
  }

  private fun firstFrames(label: String): List<String> {
    val glass = field()
    clickAdd()
    val rows = mutableListOf<String>()
    val lefts = mutableListOf<Float>()
    val drawnLefts = mutableListOf<Pair<Float, Float?>>()
    val discLefts = mutableListOf<Float>()
    var hidden = 0
    var discs = 0
    repeat(40) { index ->
      frame()
      val photo = compose.onAllNodes(hasContentDescription("Foto 1")).fetchSemanticsNodes()
        .firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Foto 1") }
      if (photo == null) {
        rows += "${index + 1}: nessuna foto"
      } else if (!photo.layoutInfo.isPlaced) {
        rows += "${index + 1}: foto non posata"
      } else {
        val left = dp(photo.positionInWindow.x - glass.left)
        // I primi tre fotogrammi con la foto, anche nei pixel: dove la foto è disegnata davvero.
        val shot = if (discs++ < 3) capture() else null
        val drawn = shot?.let { photoLeft(it, glass) }
        // Il cerchio della X sta a 16 dp dal bordo destro della foto: la foto comincia lì meno la sua larghezza, più 16.
        val disc = shot?.let { xDiscCenter(it, glass) }?.let { it - (dp(photo.size.width.toFloat()) - 16f) }
        val scroll = tray("Foto 1").config[SemanticsProperties.HorizontalScrollAxisRange].value()
        // La fila sta sopra la riga del testo: si vede solo quando il vetro è cresciuto (alto più della riga da 52 dp).
        val height = shot?.let { glassHeight(it, glass) }
        val visible = height != null && height > 60f
        rows += "${index + 1}: foto ${"%.1f".format(left)}" + (height?.let { ", vetro alto ${"%.1f".format(it)}" } ?: "") +
          (drawn?.let { ", nei pixel ${"%.1f".format(it)}" } ?: "") +
          (disc?.takeIf { visible }?.let { ", dalla X ${"%.1f".format(it)}" } ?: "") +
          (if (shot != null) ", scorrimento ${"%.1f".format(dp(scroll))}" else "")
        lefts += left
        if (discs <= 3) drawnLefts += left to (if (visible) drawn else null)
        if (disc != null && visible) discLefts += disc
        if (shot != null && !visible) hidden++
      }
    }
    println("F8.34b · $label, fotogramma per fotogramma: ${rows.joinToString("; ")}")
    assertTrue("$label: la foto compare", lefts.isNotEmpty())
    // Quello che si vede: in ogni fotogramma in cui la foto è disegnata (i primi tre, nei pixel) sta a 16 dp dal bordo.
    // (Finché la miniatura non c'è, il riquadro è vuoto e nei pixel non si trova: allora conta il layout, qui sotto.)
    val drawn = drawnLefts.mapNotNull { it.second }
    for (left in drawn) assertEquals("$label, la foto disegnata: $rows", 16f, left, 0.75f)
    for (left in discLefts) assertEquals("$label, la foto dal cerchio della X: $rows", 16f, left, 1.5f)
    assertTrue("$label, la foto si vede (nei pixel o dalla X) nei primi fotogrammi: $rows", drawn.isNotEmpty() || discLefts.isNotEmpty())
    // E dove la mette il layout: 16 dp in ogni posa da quando la fila si vede. Nel primo fotogramma il vetro non è ancora
    // cresciuto e la fila, sopra la riga, è tagliata fuori: lì il nodo appena nato a volte segna 0 dp (nel giro lungo), ma
    // quel fotogramma non lo mostra.
    for ((i, left) in lefts.withIndex().drop(hidden)) assertEquals("$label, posa ${i + 1} della foto: $rows", 16f, left, 0.5f)
    return rows
  }

  @Test fun `la prima foto si vede gia' a 16 dp dal bordo, dal primo fotogramma in cui si vede`() {
    // Come nel giro lungo: i file della scena già copiati e le miniature già in memoria, da una prova di prima. La scena
    // si monta due volte (una chiave che cambia), col movimento ridotto: la comparsa sfocata non sposta i confini.
    val mount = mutableIntStateOf(0)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals, LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxSize()) {
            key(mount.intValue) { DynamicElementsPage(onBack = {}, initial = DynamicScene.MessageComposer) }
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    advance(900)
    firstFrames("la prima volta")
    waitUntilOpens("Foto 1")
    compose.runOnUiThread { mount.intValue++ }
    advance(900)
    firstFrames("coi file e la miniatura pronti")
  }

  // --- 4. Le catture di «Aria» ------------------------------------------------------------------------------------------

  private fun assistantHalf(dark: Boolean) {
    open(DynamicScene.AssistantComposer, dark)
    clickAdd("Aggiungi")
    advance(900)
    waitUntilOpens("Pianta del secondo piano")
    scrollTray("Pianta del secondo piano", 0.5f)
    shot("aria-scorsa-meta", dark)
    val glass = field("Scrivi un messaggio…")
    val viewport = tray("Pianta del secondo piano").boundsInWindow
    assertEquals("in «Aria» la fila comincia al bordo sinistro del vetro", dp(glass.left), dp(viewport.left), 1f)
  }

  @Test fun `catture di Aria scorsa a meta', in chiaro`() = assistantHalf(dark = false)

  @Test fun `catture di Aria scorsa a meta', in scuro`() = assistantHalf(dark = true)
}
