package dev.antigravity.fluidengine.sample.adaptive

import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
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
 * F8.107 · La barra della Posta di Pampa Mail (il guscio di F8.103, [MailShellHarness]) con un tema, una direzione e un
 * testo grande scelti dalla prova, e la misura della barra in alto: il titolo agganciato (il nodo nella riga della barra),
 * se è intero, quanto è largo, il vetro del campo e se qualcosa si sovrappone. Col vetro sano: si guardano i posti.
 */
abstract class F8p107MailBarTest : F8p103ShellTest() {
  /** Il riassunto della barra, in dp. */
  protected class Bar(
    val title: Rect?, val titleText: Float, val whole: Boolean, val field: Float, val fieldRoot: Rect?,
    val overlaps: List<String>,
    /**
     * Se il titolo agganciato mostra almeno una lettera (la riga più larga dei soli puntini di 0,15 della taglia, come
     * F8.103): senza, la regola di F8.103 non lo disegna, né lui né il disco.
     */
    val letter: Boolean = false,
  ) {
    override fun toString() = "titolo %s%s (testo %.1f dp, nodo %.1f dp) · campo %.1f dp · sovrapposizioni %s".format(
      if (whole) "intero" else "TRONCATO", if (letter) "" else " senza lettere", titleText, title?.width ?: -1f, field,
      overlaps.ifEmpty { listOf("nessuna") })
  }

  private var rtl = false

  protected fun showWith(dark: Boolean = false, rtl: Boolean = false, fontScale: Float = 1f, title: String? = null) {
    if (title != null) shell.inboxTitle = title
    this.rtl = rtl
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    healthy = true
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val base = LocalDensity.current
        CompositionLocalProvider(
          LocalDensity provides Density(base.density, fontScale),
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) { shell.Content() }
      }
    }
    settle(1_500)
  }

  private val density get() = compose.activity.resources.displayMetrics.density

  /** Il fondo della riga della barra, in px (la barra di stato in Robolectric è zero). */
  private val barBottom get() = FluidScreenDefaults.ControlRowHeight.value * density

  private fun inRow(matcher: SemanticsMatcher): List<SemanticsNode> =
    nodes(matcher).filter { it.boundsInRoot.center.y < barBottom && it.boundsInRoot.width > 0f }

  protected fun bar(): Bar {
    val title = inRow(hasText(shell.inboxTitle)).firstOrNull()
    val layout = title?.let { node ->
      val out = mutableListOf<TextLayoutResult>()
      node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
      out.firstOrNull()
    }
    val whole = layout != null && !layout.isLineEllipsized(0) && !layout.didOverflowWidth
    val textWidth = layout?.let { (it.getLineRight(0) - it.getLineLeft(0)) / density } ?: -1f
    val letter = layout != null && layout.lineCount > 0 && run {
      val input = layout.layoutInput
      val dots = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
        .measure("…", input.style, maxLines = 1, softWrap = false).let { it.getLineRight(0) - it.getLineLeft(0) }
      val em = with(input.density) { input.style.fontSize.toPx() }
      !layout.isLineEllipsized(0) || layout.getLineRight(0) - layout.getLineLeft(0) > dots + 0.15f * em
    }
    val glass = restGlass("ToolbarFieldId")
    val column = listColumn()
    val fieldRoot = if (glass != null && column != null) glass.translate(column.left, 0f) else null
    val others = buildList {
      inRow(hasText("Cerca nella posta", substring = true)).forEach { add("campo" to it.boundsInRoot) }
      inRow(hasContentDescription("Account")).forEach { add("avatar" to it.boundsInRoot) }
      // Il riposo del contenitore è da sinistra a destra: da destra a sinistra bastano i nodi.
      if (fieldRoot != null && !rtl) {
        add("vetro del campo" to fieldRoot)
      }
    }
    val box = title?.boundsInRoot
    val overlaps = if (box == null) listOf("titolo assente") else others.filter { (_, r) ->
      // Un pixel di tolleranza per l'arrotondamento.
      r.left < box.right - 1f && box.left < r.right - 1f
    }.map { it.first }
    return Bar(box?.let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) }, textWidth,
      whole, (glass?.width ?: -density) / density, fieldRoot, overlaps, letter)
  }

  protected fun record(case: String, vararg lines: String) {
    val text = lines.joinToString("\n")
    println("F8.107 $case\n$text")
    File("build/f8-107/$case.txt").apply { parentFile?.mkdirs() }.writeText(text + "\n")
  }

  protected fun openMailAndScroll(): Pair<Bar, Bar> {
    shell.open = "mail-1"
    settle(1_500)
    val top = bar()
    scroll()
    settle(600)
    return top to bar()
  }
}

/**
 * F8.107 (M-110 di Pampa Mail, scelta D-91 di Alessio) · Sul tablet, con la lista scorsa, il titolo agganciato
 * «Posta in arrivo» nella barra in alto della lista si legge **intero**, e il campo di ricerca sempre visibile (D-82) è più
 * corto: prende lo spazio che resta, non meno di 120 dp. Niente si sovrappone. Prima il campo era largo quanto poteva e il
 * titolo, centrato coi margini uguali ai due lati, restava senza posto («Po…», poi niente per la regola di F8.103).
 *
 * Il Tab S9 in orizzontale, con una mail aperta (la lista accanto alla barra laterale ripiegata e alla mail), in chiaro, in
 * scuro e da destra a sinistra; il campo è largo uguale con la lista in cima e scorsa (la riga non cambia mentre si scorre).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p107TabletBarTitleTest : F8p107MailBarTest() {
  private fun check(case: String, top: Bar, scrolled: Bar) {
    record(case, "lista in cima: $top", "lista scorsa: $scrolled")
    assertTrue("$case: il titolo agganciato si tronca ($scrolled)", scrolled.whole)
    assertTrue("$case: qualcosa copre il titolo ($scrolled)", scrolled.overlaps.isEmpty())
    assertTrue("$case: il campo è più stretto di 120 dp ($scrolled)", scrolled.field >= 119f)
    // R38 · CV-04 (D1 a, resa continua): col titolo grande in vista il campo prende il posto del titolo fino a 200 dp, e
    // quando il titolo si aggancia si accorcia fino a lasciargli il posto (147 dp qui): prima restava 147 anche in cima.
    assertTrue("$case: col titolo grande in vista il campo arriva ad almeno 200 dp (${top.field})", top.field >= 199f)
    assertTrue("$case: scorrendo il campo non cresce ($top, $scrolled)", scrolled.field <= top.field + 1f)
  }

  @Test fun `mail aperta in chiaro, il titolo agganciato e' intero e il campo e' piu' corto`() {
    showWith()
    val (top, scrolled) = openMailAndScroll()
    check("tablet-chiaro", top, scrolled)
  }

  @Test fun `mail aperta in scuro, il titolo agganciato e' intero e il campo e' piu' corto`() {
    showWith(dark = true)
    val (top, scrolled) = openMailAndScroll()
    check("tablet-scuro", top, scrolled)
  }

  @Test fun `mail aperta da destra a sinistra, il titolo agganciato e' intero e il campo e' piu' corto`() {
    showWith(rtl = true)
    val (top, scrolled) = openMailAndScroll()
    check("tablet-rtl", top, scrolled)
  }

  @Test fun `senza mail aperta, il titolo agganciato e' intero`() {
    showWith()
    val top = bar()
    scroll()
    settle(600)
    check("tablet-senza-mail", top, bar())
  }

  /**
   * Il testo grande dell'accessibilità (1,3 e 2): il titolo non ci sta intero accanto al campo minimo. Il campo resta a
   * 120 dp (non sparisce e non diventa la lente) e il titolo si tronca nello spazio che resta, senza coprire niente.
   */
  @Test fun `col testo a 1,3 il campo resta di almeno 120 dp e niente si sovrappone`() = largeText(1.3f)

  @Test fun `col testo a 2 il campo resta di almeno 120 dp e niente si sovrappone`() = largeText(2f)

  private fun largeText(scale: Float) {
    showWith(fontScale = scale)
    val (top, scrolled) = openMailAndScroll()
    record("tablet-testo-$scale", "lista in cima: $top", "lista scorsa: $scrolled")
    assertTrue("testo $scale: qualcosa copre il titolo ($scrolled)", scrolled.overlaps.isEmpty())
    assertTrue("testo $scale: il campo è più stretto di 120 dp ($scrolled)", scrolled.field >= 119f)
    assertTrue("testo $scale: col titolo troncato il campo deve essere alla misura minima ($scrolled)",
      scrolled.whole || scrolled.field <= 121f)
  }

  /** Un titolo molto lungo: il campo si ferma a 120 dp e il titolo si tronca prima del campo. */
  @Test fun `con un titolo molto lungo il campo si ferma a 120 dp e il titolo si tronca prima`() {
    showWith(title = "Posta in arrivo di tutte le caselle, di lavoro e di casa")
    val (top, scrolled) = openMailAndScroll()
    record("tablet-titolo-lungo", "lista in cima: $top", "lista scorsa: $scrolled")
    assertTrue("titolo lungo: qualcosa copre il titolo ($scrolled)", scrolled.overlaps.isEmpty())
    assertEquals("titolo lungo: il campo deve restare a 120 dp ($scrolled)", 120f, scrolled.field, 1.5f)
    assertTrue("titolo lungo: il titolo non c'è ($scrolled)", scrolled.title != null)
  }
}

/**
 * Seguito di F8.107 (scelta di Alessio del 5/12) · Lo stesso guscio sul telefono in verticale, finestra larga 412 dp: sotto
 * i 600 dp il titolo agganciato **non** ha la precedenza. Il campo resta lungo come prima della F8.107 (320 dp, «Cerca
 * nella posta» intero) con la lista in cima e scorsa, e accanto al campo non c'è un titolo piccolo (nessuna lettera: la
 * regola di F8.103 non lo disegna). Sulla prima consegna di F8.107 il campo era 121 dp e il titolo intero accanto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-xhdpi")
class F8p107PhoneBarTitleTest : F8p107MailBarTest() {
  @Test fun `sul telefono in verticale il campo e' lungo come prima e il titolo agganciato non gli sta accanto`() {
    showWith()
    val top = bar()
    scroll()
    settle(600)
    val scrolled = bar()
    record("telefono-verticale", "lista in cima: $top", "lista scorsa: $scrolled")
    assertEquals("telefono: il campo con la lista in cima ($top)", 320f, top.field, 1f)
    assertEquals("telefono: il campo con la lista scorsa ($scrolled)", 320f, scrolled.field, 1f)
    assertTrue("telefono: accanto al campo si vede il titolo agganciato ($scrolled)", !scrolled.letter)
  }
}

/**
 * Seguito di F8.107 · Il telefono in orizzontale, finestra larga 915 dp: da 600 dp in su il titolo agganciato ha la
 * precedenza. Col titolo grande che parte agganciato (D-92) «Posta in arrivo» sta intero nella barra dalla prima apertura,
 * accanto al campo, senza che niente lo copra; il campo non scende sotto 120 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w915dp-h412dp-land-xhdpi")
class F8p107PhoneLandscapeBarTitleTest : F8p107MailBarTest() {
  @Test fun `sul telefono in orizzontale il titolo agganciato e' intero accanto al campo`() {
    showWith()
    val top = bar()
    scroll()
    settle(600)
    val scrolled = bar()
    record("telefono-orizzontale", "lista in cima: $top", "lista scorsa: $scrolled")
    for ((name, look) in listOf("in cima" to top, "scorsa" to scrolled)) {
      assertTrue("orizzontale, $name: il titolo agganciato non è intero ($look)", look.whole && look.letter)
      assertTrue("orizzontale, $name: qualcosa copre il titolo ($look)", look.overlaps.isEmpty())
      assertTrue("orizzontale, $name: il campo è più stretto di 120 dp ($look)", look.field >= 119f)
    }
  }
}

/**
 * F8.107 · Una pagina col titolo grande (la Posta in piccolo, senza barra dichiarata) e la misura di quello che si vede in
 * cima: il titolo agganciato nella barra (l'inchiostro nel suo nodo, col vetro di riserva), il titolo grande nella lista
 * (il suo nodo sotto la barra) e dove comincia la prima riga.
 */
abstract class F8p107LargeTitleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  protected val state = LazyListState()

  /** La finestra della pagina, in dp, e la configurazione che la pagina legge (null: quella vera). */
  protected var pageSize by mutableStateOf<Pair<Int, Int>?>(null)

  @Before fun startGlass() = FluidGlassDiagnostics.resetForTesting()

  @After fun stopGlass() = FluidGlassDiagnostics.resetForTesting()

  protected fun show(dark: Boolean = false, rtl: Boolean = false, subtitle: String? = null) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val size = pageSize
        val real = LocalConfiguration.current
        val configuration = if (size == null) real else remember(size, real) {
          Configuration(real).apply {
            screenWidthDp = size.first
            screenHeightDp = size.second
            orientation = if (size.first > size.second) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
          }
        }
        CompositionLocalProvider(
          LocalConfiguration provides configuration,
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          Box(if (size == null) Modifier else Modifier.requiredSize(size.first.dp, size.second.dp), contentAlignment = Alignment.TopStart) {
            FluidScreen(title = "Posta in arrivo", subtitle = subtitle, listState = state) {
              items(40) { Text("Riga $it", Modifier.fillMaxWidth().height(64.dp)) }
            }
          }
        }
      }
    }
    settle(900)
  }

  protected fun settle(ms: Int) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  protected val density get() = compose.activity.resources.displayMetrics.density
  private val barBottom get() = FluidScreenDefaults.ControlRowHeight.value * density

  private fun titleNodes(): List<SemanticsNode> =
    compose.onAllNodes(hasText("Posta in arrivo"), useUnmergedTree = true).fetchSemanticsNodes()

  /** Il nodo del titolo agganciato (nella riga della barra). */
  protected fun docked(): Rect? = titleNodes().firstOrNull { it.boundsInRoot.center.y < barBottom }?.boundsInRoot

  /** Il nodo del titolo grande (sotto la barra), o null. */
  protected fun large(): Rect? = titleNodes().firstOrNull { it.boundsInRoot.center.y >= barBottom }?.boundsInRoot

  /** Dove comincia la riga [index], in px dalla cima della finestra, o null se non c'è. */
  protected fun rowTop(index: Int): Float? =
    compose.onAllNodes(hasText("Riga $index"), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top

  protected fun copy(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("la copia della finestra", PixelCopy.SUCCESS, result)
    return image
  }

  private fun luminance(c: Int): Int =
    (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114) / 1000

  /** Quanti pixel d'inchiostro (neutri e lontani dal fondo di oltre 90 su 255, chiaro o scuro) nel titolo agganciato. */
  protected fun dockedInk(): Int {
    val box = docked() ?: return 0
    val image = copy()
    val left = box.left.toInt().coerceIn(0, image.width - 1)
    val right = box.right.toInt().coerceIn(left + 1, image.width)
    val top = box.top.toInt().coerceIn(0, image.height - 1)
    val bottom = box.bottom.toInt().coerceIn(top + 1, image.height)
    val w = right - left
    val rows = listOf(top, top + 1, bottom - 2, bottom - 1).filter { it in top until bottom }
    val ground = rows.flatMap { y -> IntArray(w).also { image.getPixels(it, 0, w, left, y, w, 1) }.map(::luminance) }.sorted()
      .let { it[it.size / 2] }
    val px = IntArray(w * (bottom - top))
    image.getPixels(px, 0, w, left, top, w, bottom - top)
    return px.count { c ->
      val r = android.graphics.Color.red(c)
      val g = android.graphics.Color.green(c)
      val b = android.graphics.Color.blue(c)
      abs(luminance(c) - ground) > 90 && maxOf(r, g, b) - minOf(r, g, b) < 48
    }
  }

  protected fun record(case: String, vararg lines: String) {
    val text = lines.joinToString("\n")
    println("F8.107 $case\n$text")
    File("build/f8-107/$case.txt").apply { parentFile?.mkdirs() }.writeText(text + "\n")
  }

  /** Quanto spazio resta alla lista sotto la barra: dalla prima riga al fondo della finestra, in dp. */
  protected fun listRoom(windowHeightDp: Int): Float = windowHeightDp - (rowTop(0) ?: Float.NaN) / density

  protected fun scrollTo(index: Int, offsetPx: Int) {
    compose.runOnUiThread { runBlocking { state.scrollToItem(index, offsetPx) } }
    settle(300)
  }

  protected companion object {
    /** Quanti pixel d'inchiostro dicono «il titolo agganciato si vede» (il titolo intero ne ha alcune centinaia). */
    const val InkSeen = 40

    /** Sotto questo il titolo agganciato non si vede (bordi, aloni). */
    const val InkNone = 10
  }
}

/**
 * F8.107 (M-111 di Pampa Mail, scelta D-92 di Alessio) · Col telefono in orizzontale il titolo grande parte **già
 * agganciato** nella barra, come in iOS con l'altezza compatta: in cima si vede il titolo nella barra, il titolo grande non
 * c'è, e la prima riga comincia subito sotto la barra. Per tutte le pagine di `FluidScreen`, senza parametri. Prima il
 * titolo grande prendeva una parte dell'altezza che alla lista mancava.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w915dp-h412dp-land-xhdpi")
class F8p107LandscapeTitleTest : F8p107LargeTitleTest() {
  private fun check(case: String) {
    val ink = dockedInk()
    val barBottom = FluidScreenDefaults.ControlRowHeight.value * density
    val first = rowTop(0)!!
    record(case, "inchiostro del titolo agganciato $ink px · titolo grande ${large()} · prima riga a %.1f dp dalla barra · alla lista %.1f dp su 412"
      .format((first - barBottom) / density, listRoom(412)))
    assertTrue("$case: in cima il titolo agganciato non si vede ($ink px d'inchiostro)", ink >= InkSeen)
    assertEquals("$case: c'è ancora il titolo grande", null, large())
    assertTrue("$case: la prima riga non comincia sotto la barra (%.1f dp)".format((first - barBottom) / density),
      first - barBottom <= (FluidScreenDefaults.ItemSpacing.value + 1f) * density)
  }

  @Test fun `in orizzontale in chiaro il titolo parte agganciato e la lista comincia sotto la barra`() {
    show()
    check("orizzontale-chiaro")
  }

  @Test fun `in orizzontale in scuro e da destra a sinistra il titolo parte agganciato`() {
    show(dark = true, rtl = true)
    check("orizzontale-scuro-rtl")
  }

  /** Senza barra dichiarata il sottotitolo resta in cima alla lista, sotto la barra. */
  @Test fun `in orizzontale il sottotitolo resta in cima alla lista`() {
    show(subtitle = "12 da leggere")
    val subtitle = compose.onAllNodes(hasText("12 da leggere"), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    val barBottom = FluidScreenDefaults.ControlRowHeight.value * density
    record("orizzontale-sottotitolo", "sottotitolo $subtitle · prima riga ${rowTop(0)} · inchiostro ${dockedInk()}")
    assertTrue("il sottotitolo non c'è", subtitle != null)
    assertTrue("il sottotitolo non sta fra la barra e la prima riga", subtitle!!.top >= barBottom - 1f && subtitle.bottom <= rowTop(0)!! + 1f)
    assertTrue("il titolo agganciato non si vede", dockedInk() >= InkSeen)
  }
}

/** F8.107 (M-111) · La guardia: in verticale il telefono ha il titolo grande com'era. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-xhdpi")
class F8p107PortraitTitleTest : F8p107LargeTitleTest() {
  @Test fun `in verticale il titolo grande resta nella lista e la barra e' vuota`() {
    show()
    val ink = dockedInk()
    record("verticale", "inchiostro del titolo agganciato $ink px · titolo grande ${large()} · alla lista %.1f dp su 915".format(listRoom(915)))
    assertTrue("in verticale manca il titolo grande", large() != null)
    assertTrue("in verticale il titolo agganciato si vede in cima ($ink px)", ink <= InkNone)
  }
}

/**
 * F8.107 (M-111) · La rotazione, con una pagina che la vive senza ricrearsi (la configurazione e la misura cambiano
 * insieme, come in un'attività che gestisce da sé l'orientamento). A metà scorrimento la riga in vista resta dov'era nei
 * due versi; in cima, in orizzontale il titolo è agganciato e tornando in verticale il titolo grande torna com'era.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w915dp-h915dp-xhdpi")
class F8p107RotationTitleTest : F8p107LargeTitleTest() {
  private val portrait = 412 to 915
  private val landscape = 915 to 412

  @Test fun `a meta' scorrimento la rotazione non fa saltare la lista`() {
    pageSize = portrait
    show()
    scrollTo(10, 30)
    val before = rowTop(10)!!
    pageSize = landscape
    settle(300)
    val turned = rowTop(10)!!
    val index = state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
    pageSize = portrait
    settle(300)
    val back = rowTop(10)!!
    record("rotazione-meta", "riga 10: verticale %.1f, orizzontale %.1f, di nuovo verticale %.1f (px); in orizzontale la lista a %s"
      .format(before, turned, back, index))
    assertEquals("ruotando in orizzontale la riga 10 salta", before, turned, 1f)
    assertEquals("tornando in verticale la riga 10 salta", before, back, 1f)
  }

  @Test fun `in cima in orizzontale il titolo e' agganciato e in verticale torna grande`() {
    pageSize = portrait
    show()
    val largeBefore = large()
    pageSize = landscape
    settle(300)
    val inkLandscape = dockedInk()
    val largeLandscape = large()
    pageSize = portrait
    settle(300)
    val largeAfter = large()
    val inkAfter = dockedInk()
    record("rotazione-cima", "verticale: titolo grande $largeBefore", "orizzontale: inchiostro agganciato $inkLandscape, titolo grande $largeLandscape",
      "di nuovo verticale: titolo grande $largeAfter, inchiostro agganciato $inkAfter, lista a ${state.firstVisibleItemIndex}/${state.firstVisibleItemScrollOffset}")
    assertTrue("in verticale manca il titolo grande", largeBefore != null)
    assertTrue("in orizzontale il titolo agganciato non si vede ($inkLandscape px)", inkLandscape >= InkSeen)
    assertEquals("in orizzontale c'è ancora il titolo grande", null, largeLandscape)
    assertEquals("tornando in verticale il titolo grande non è al suo posto", largeBefore!!.top, largeAfter?.top ?: Float.NaN, 1f)
    assertTrue("tornando in verticale il titolo agganciato resta ($inkAfter px)", inkAfter <= InkNone)
  }
}
