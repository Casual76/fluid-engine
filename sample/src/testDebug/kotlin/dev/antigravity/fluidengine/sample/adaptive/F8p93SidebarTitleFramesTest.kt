package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.isDockedTitle
import dev.antigravity.fluidengine.sample.isLargeTitle
import dev.antigravity.fluidengine.sample.novita.NewElementsPageAt
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTitle
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTopBar
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.fluidScreenPadding
import dev.antigravity.fluidengine.ui.fluid.fluidTitleCollapseOrigin
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTitleCollapse
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTitleSnapFling
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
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

/** Quanto deve staccare dal fondo un pixel per essere inchiostro del titolo (luminosità 0..255). */
private const val F8p93InkStep = 90

/** L'inchiostro del titolo in un riquadro: i suoi bordi, quanti pixel e quanto staccano dal fondo. */
private class F8p93Ink(val left: Int, val right: Int, val top: Int, val bottom: Int, val count: Int, val mass: Long)

private fun f8p93Luminance(color: Int): Int =
  (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000

private fun f8p93Ink(image: Bitmap, band: android.graphics.Rect, dark: Boolean, background: Int): F8p93Ink? {
  val w = band.width()
  val h = band.height()
  if (w <= 0 || h <= 0) return null
  val px = IntArray(w * h)
  image.getPixels(px, 0, w, band.left, band.top, w, h)
  var l = Int.MAX_VALUE
  var r = -1
  var t = Int.MAX_VALUE
  var b = -1
  var count = 0
  var mass = 0L
  for (y in 0 until h) for (x in 0 until w) {
    val lum = f8p93Luminance(px[y * w + x])
    val d = if (dark) lum - background else background - lum
    if (d > F8p93InkStep) {
      count++
      mass += d
      l = min(l, x)
      r = max(r, x)
      t = min(t, y)
      b = max(b, y)
    }
  }
  return if (count == 0) null else F8p93Ink(band.left + l, band.left + r, band.top + t, band.top + b, count, mass)
}

/**
 * Il fondo dietro il titolo: la mediana della luminosità delle due righe in cima e delle due in fondo al riquadro, che stanno
 * fuori dalla scritta. Non la luminosità più frequente: su un fondo sfumato (il fondale scuro) la più frequente era
 * l'interno pieno delle lettere.
 */
private fun f8p93Background(image: Bitmap, band: android.graphics.Rect): Int {
  val w = band.width()
  val rows = listOf(band.top, band.top + 1, band.bottom - 2, band.bottom - 1).filter { it in band.top until band.bottom }
  val values = rows.flatMap { y ->
    val px = IntArray(w)
    image.getPixels(px, 0, w, band.left, y, w, 1)
    px.map(::f8p93Luminance)
  }.sorted()
  return values[values.size / 2]
}

/**
 * F8.93 · Il titolo «Posta in arrivo» della scena «Posta su tablet» (la galleria, «Elementi nuovi») **fotogramma per
 * fotogramma** mentre la barra laterale si ripiega (si apre una mail) e torna aperta (si chiude), sul Tab S9 in orizzontale
 * (1205 × 753 dp, hdpi): in chiaro e in scuro, col vetro nuovo e con quello di riserva.
 *
 * Ogni fotogramma: la consegna degli stati scritti dopo il disegno di prima (come il dispatcher di Compose a inizio
 * fotogramma), le animazioni, la composizione e il layout del fotogramma, e subito il disegno (la copia della finestra).
 * Sulla base, finché la lista è più larga della misura di lettura (oltre 800 dp il margine del titolo cresce con lei) il
 * titolo **non c'è**: lo stato del titolo si rifaceva a ogni fotogramma, la copia della barra (stato nuovo, non misurato)
 * si spegneva e quella della lista (ricomposta un fotogramma dopo, con lo stato vecchio) restava spenta. Lo stesso si vede
 * nella ripresa del Tab S9 sulla R23: 5 fotogrammi senza titolo aprendo una mail, una ventina chiudendola, poi un lampeggio.
 *
 * In ogni fotogramma la prova legge il posto del titolo grande (il nodo «Posta in arrivo» che fa da intestazione, cioè il
 * posto che il layout gli dà in quel fotogramma) e i pixel della finestra attorno: dove comincia l'inchiostro del titolo, la
 * sua riga, quanti pixel e quanto scuri. Il titolo deve stare sul suo posto (lo stesso scarto che ha a riposo) in ogni
 * fotogramma, senza mancare e senza cambiare copia. I numeri, i fotogrammi e una striscia del titolo vanno in
 * `build/f8-93/<caso>/`.
 */
// L'italiano dichiarato: la scena è in italiano e si cercano le sue parole.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p93SidebarTitleFramesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private val density get() = compose.activity.resources.displayMetrics.density

  private fun show(theme: ThemeMode, healthy: Boolean) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = healthy)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = theme, dynamicColorEnabled = false) }) {
        NewElementsPageAt(onBack = {}, initial = "posta-su-tablet")
      }
    }
    settle()
  }

  /** A riposo, come le altre prove: il looper gira fra un fotogramma e l'altro. */
  private fun settle(ms: Int = 1_200) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** La finestra disegnata adesso: il disegno fa prima il layout che manca, nella stessa passata. */
  private fun copyWindow(): Bitmap? = runCatching {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    image.takeIf { result == PixelCopy.SUCCESS }
  }.getOrNull()

  /**
   * Un fotogramma nell'ordine del dispositivo: la consegna degli stati di prima, le animazioni e la composizione (con il
   * layout della prova), il disegno. Dopo il disegno il looper gira (la consegna di quello che il layout ha scritto).
   */
  private fun deviceFrame(): Bitmap? {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    return copyWindow()
  }

  private fun headingNode(text: String): SemanticsNode? =
    compose.onAllNodes(hasText(text) and isHeading(), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()

  /** Il pannello della lista: il primo antenato del titolo che scorre (la lista della `FluidScreen`). */
  private fun listPane(title: SemanticsNode): Rect? {
    var node: SemanticsNode? = title.parent
    while (node != null) {
      if (node.config.contains(SemanticsActions.ScrollBy)) return node.boundsInRoot
      node = node.parent
    }
    return null
  }

  private class Frame(
    val index: Int,
    val anchor: Rect,
    val list: Rect,
    val ink: F8p93Ink?,
    val dx: Int?,
    val dy: Int?,
    val countRatio: Float,
    val massRatio: Float,
  ) {
    override fun toString(): String {
      val i = ink
      return "f%02d posto=(%.1f, %.1f) lista=(%.1f..%.1f, %.0f) inchiostro=%s scarto x=%s y=%s pixel=%.3f intensità=%.3f".format(
        index, anchor.left, anchor.top, list.left, list.right, list.width,
        if (i == null) "nessuno" else "(${i.left}..${i.right}, ${i.top}..${i.bottom}) n=${i.count}",
        dx?.toString() ?: "-", dy?.toString() ?: "-", countRatio, massRatio,
      )
    }
  }

  /** Il riquadro dove cercare il titolo: la sua riga, dentro la lista, dal suo posto per la larghezza della scritta. */
  private fun band(anchor: Rect, list: Rect, image: Bitmap): android.graphics.Rect {
    val d = density
    val left = max(list.left, anchor.left - 40 * d).roundToInt().coerceIn(0, image.width)
    val right = min(list.right, anchor.left + 330 * d).roundToInt().coerceIn(left, image.width)
    val top = (anchor.top - 4 * d).roundToInt().coerceIn(0, image.height)
    val bottom = (anchor.bottom + 4 * d).roundToInt().coerceIn(top, image.height)
    return android.graphics.Rect(left, top, right, bottom)
  }

  private class Rest(val dx: Int, val dy: Int, val count: Int, val mass: Long, val background: Int)

  private fun measure(index: Int, image: Bitmap, rest: Rest?, dark: Boolean): Pair<Frame, Rest?> {
    val title = headingNode("Posta in arrivo")
    assertTrue("f$index: il titolo grande non c'è", title != null)
    val anchor = title!!.boundsInRoot
    val list = listPane(title) ?: anchor
    val area = band(anchor, list, image)
    val background = rest?.background ?: f8p93Background(image, area)
    val found = f8p93Ink(image, area, dark, background)
    val dx = found?.let { it.left - anchor.left.roundToInt() }
    val dy = found?.let { it.top - anchor.top.roundToInt() }
    val frame = Frame(
      index, anchor, list, found,
      dx = if (rest == null || dx == null) dx else dx - rest.dx,
      dy = if (rest == null || dy == null) dy else dy - rest.dy,
      countRatio = if (rest == null || found == null) (if (found == null) 0f else 1f) else found.count / rest.count.toFloat(),
      massRatio = if (rest == null || found == null) (if (found == null) 0f else 1f) else found.mass / rest.mass.toFloat(),
    )
    val newRest = if (rest == null && found != null) Rest(dx!!, dy!!, found.count, found.mass, background) else null
    return frame to newRest
  }

  /**
   * La fascia della finestra che va nella striscia: la riga del titolo a riposo (con un po' d'aria), da 90 a 760 dp, sempre
   * la stessa in tutti i fotogrammi.
   */
  private fun stripArea(rest: Frame, image: Bitmap): android.graphics.Rect {
    val d = density
    return android.graphics.Rect(
      (90 * d).roundToInt(),
      (rest.anchor.top - 8 * d).roundToInt().coerceAtLeast(0),
      min((760 * d).roundToInt(), image.width),
      (rest.anchor.bottom + 8 * d).roundToInt().coerceAtMost(image.height),
    )
  }

  /** La striscia: una fascia per fotogramma, con una riga rossa dove deve cominciare l'inchiostro del titolo. */
  private fun strip(rows: List<Pair<Bitmap, Frame>>, area: android.graphics.Rect, rest: Rest, out: File) {
    if (rows.isEmpty()) return
    val rowHeight = area.height()
    val strip = Bitmap.createBitmap(area.width(), (rowHeight + 2) * rows.size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(strip)
    val red = Paint().apply { color = Color.RED }
    val gap = Paint().apply { color = Color.GRAY }
    rows.forEachIndexed { i, (row, frame) ->
      val y = i * (rowHeight + 2)
      canvas.drawBitmap(row, 0f, y.toFloat(), null)
      val expected = frame.anchor.left.roundToInt() + rest.dx - area.left
      canvas.drawRect(expected.toFloat(), y.toFloat(), expected + 1f, (y + rowHeight).toFloat(), red)
      canvas.drawRect(0f, (y + rowHeight).toFloat(), area.width().toFloat(), (y + rowHeight + 2).toFloat(), gap)
    }
    File(out, "striscia.png").outputStream().use { strip.compress(Bitmap.CompressFormat.PNG, 100, it) }
    strip.recycle()
  }

  /** Il passaggio in un verso, [Frames] fotogrammi dal cambio: i numeri, i fotogrammi, la striscia. */
  private fun run(label: String, dark: Boolean, change: () -> Unit): List<Frame> {
    val out = File("build/f8-93/$label").apply { mkdirs() }
    // Due disegni a riposo prima del cambio (il primo può uscire vuoto, e i vetri nascono prima del cambio); il secondo
    // dà lo scarto del titolo dal suo posto a riposo.
    copyWindow()
    var restImage: Bitmap = copyWindow() ?: error("$label: la finestra non si copia")
    var measured = measure(0, restImage, null, dark)
    // Una copia a riposo senza titolo si tiene (riposo-N.png) e se ne fa un'altra, fino a tre: si vede se era la copia.
    var empty = 0
    while (measured.second == null && empty < 3) {
      empty++
      val missing = restImage
      File(out, "riposo-$empty.png").outputStream().use { missing.compress(Bitmap.CompressFormat.PNG, 100, it) }
      missing.recycle()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      restImage = copyWindow() ?: error("$label: la finestra non si copia")
      measured = measure(0, restImage, null, dark)
    }
    val restFrame = measured.first
    val rest = measured.second ?: error("$label: a riposo il titolo non ha inchiostro (copie senza titolo: $empty). $restFrame")
    val log = StringBuilder().appendLine("riposo $restFrame fondo=${rest.background} copie a riposo senza titolo=$empty")
    val area = stripArea(restFrame, restImage)
    val frames = ArrayList<Frame>()
    val rows = ArrayList<Pair<Bitmap, Frame>>()
    rows += Bitmap.createBitmap(restImage, area.left, area.top, area.width(), area.height()) to restFrame
    restImage.recycle()
    change()
    for (i in 1..Frames) {
      val image = deviceFrame()
      assertTrue("$label: la finestra non si copia al fotogramma $i", image != null)
      val (frame, _) = measure(i, image!!, rest, dark)
      frames += frame
      log.appendLine(frame.toString())
      if (i <= StripFrames) rows += Bitmap.createBitmap(image, area.left, area.top, area.width(), area.height()) to frame
      if (i % 4 == 1 && i <= StripFrames) {
        File(out, "f%02d.png".format(i)).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
      image.recycle()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    strip(rows, area, rest, out)
    rows.forEach { it.first.recycle() }
    File(out, "fotogrammi.txt").writeText(log.toString())
    println("F8.93 $label: ${out.absolutePath}\n$log")
    return frames
  }

  /** In ogni fotogramma il titolo c'è, intero, al suo posto (a un pixel), e sempre della stessa copia. */
  private fun check(label: String, frames: List<Frame>) {
    val wrong = frames.filter { f ->
      f.ink == null || abs(f.dx ?: 99) > MaxShiftPx || abs(f.dy ?: 99) > MaxShiftPx ||
        abs(f.countRatio - 1f) > MaxInkChange || abs(f.massRatio - 1f) > MaxInkChange
    }
    assertTrue(
      "$label: il titolo non segue la pagina in ${wrong.size} fotogrammi su ${frames.size}:\n" + wrong.joinToString("\n"),
      wrong.isEmpty(),
    )
  }

  private fun openAndClose(name: String, theme: ThemeMode, healthy: Boolean) {
    show(theme, healthy)
    val dark = theme == ThemeMode.DARK
    val opening = run("$name-apre", dark) { compose.onNodeWithText("Invito a cena").performClick() }
    settle()
    val closing = run("$name-chiude", dark) { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } }
    settle()
    check("$name, aprendo una mail", opening)
    check("$name, chiudendo la mail", closing)
  }

  @Test fun `chiaro col vetro di riserva - il titolo segue la pagina in ogni fotogramma`() =
    openAndClose("chiaro-riserva", ThemeMode.LIGHT, healthy = false)

  @Test fun `scuro col vetro di riserva - il titolo segue la pagina in ogni fotogramma`() =
    openAndClose("scuro-riserva", ThemeMode.DARK, healthy = false)

  @Test fun `chiaro col vetro nuovo - il titolo segue la pagina in ogni fotogramma`() =
    openAndClose("chiaro-nuovo", ThemeMode.LIGHT, healthy = true)

  @Test fun `scuro col vetro nuovo - il titolo segue la pagina in ogni fotogramma`() =
    openAndClose("scuro-nuovo", ThemeMode.DARK, healthy = true)

  private companion object {
    /** Lo scarto concesso dal posto a riposo: un pixel (2/3 di dp). */
    const val MaxShiftPx = 1

    /** Quanto possono cambiare i pixel dell'inchiostro e la loro intensità: la stessa copia, appena spostata. */
    const val MaxInkChange = 0.06f

    const val Frames = 40
    const val StripFrames = 32
  }
}

/**
 * F8.93 · Il titolo grande di una `FluidScreen` la cui larghezza cambia a ogni fotogramma (la lista accanto alla barra laterale
 * del tablet), con **layout e disegno nella stessa passata e nessuna consegna in mezzo**, come la traversata del dispositivo:
 * la larghezza si scrive e si consegna (come un valore d'animazione scritto nel fotogramma), poi la copia della finestra, il
 * cui disegno fa il layout. Niente orologio delle prove, che fra il layout e il disegno consegna gli stati.
 *
 * Attraverso la misura di lettura (da 920 a 680 dp, e ritorno) il margine del titolo cambia a ogni passo: sulla base il
 * titolo spariva (lo stato del titolo si rifaceva a ogni passo). Lo stesso con la testata che collassa delle liste fatte a
 * mano (`rememberFluidTitleCollapse`) e un margine dell'app che segue la larghezza. Sotto la misura di lettura (da 760 a 440 dp) il margine non
 * cambia e il centro della barra, dove sta la copia del titolo, si sposta: il titolo deve restare sul suo posto anche lì (era
 * già così sulla base; resta come guardia). Il titolo deve stare sul suo posto, intero, in ogni passo; le strisce vanno in
 * `build/f8-93/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p93TitleSameFrameTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var widthPx by mutableIntStateOf(0)
  private val density get() = compose.activity.resources.displayMetrics.density
  private fun px(dp: Int) = (dp * density).roundToInt()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  /** La pagina: una `FluidScreen`, o una pagina dell'app con la testata che collassa (`rememberFluidTitleCollapse`). */
  private enum class Page { Screen, Header }

  private fun show(startDp: Int, healthy: Boolean, page: Page) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = healthy)
    widthPx = px(startDp)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Box(Modifier.fillMaxSize()) {
          // La larghezza si legge in layout: cambiarla rifà il layout, non la composizione di chi la contiene.
          Box(
            Modifier.fillMaxHeight().layout { measurable, constraints ->
              val w = widthPx
              val placeable = measurable.measure(Constraints.fixed(w, constraints.maxHeight))
              layout(w, constraints.maxHeight) { placeable.place(0, 0) }
            },
          ) {
            when (page) {
              Page.Screen -> FluidScreen(title = "Posta in arrivo", onBack = {}) {
                items(30) { Text("Riga $it", Modifier.height(56.dp)) }
              }
              Page.Header -> HeaderPage()
            }
          }
        }
      }
    }
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat(60) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /**
   * La pagina della ricetta di `schermata.md` («Titolo che si ritira fuori da FluidScreen»): la lista dell'app, la testata
   * che collassa, la barra sopra. Il margine è dell'app e segue la larghezza come quello di `FluidScreen` (una colonna di
   * lettura centrata: oltre 800 dp cresce).
   */
  @Composable
  private fun HeaderPage() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val padding = fluidScreenPadding(maxWidth, FluidScreenDefaults.HorizontalPadding, FluidScreenDefaults.ContentMaxWidth)
      val listState = rememberLazyListState()
      val collapse = rememberFluidTitleCollapse(title = "Posta in arrivo", listState = listState, horizontalPadding = padding)
      val backdrop = rememberGlassBackdrop()
      Box(Modifier.fillMaxSize().fluidTitleCollapseOrigin(collapse)) {
        LazyColumn(
          state = listState,
          flingBehavior = rememberFluidTitleSnapFling(collapse),
          contentPadding = PaddingValues(start = padding, end = padding, top = FluidScreenDefaults.topBarHeight()),
          modifier = Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.background),
        ) {
          item { FluidCollapsingTitle(title = "Posta in arrivo", collapse = collapse) }
          items(30) { Text("Riga $it", Modifier.height(56.dp)) }
        }
        FluidCollapsingTopBar(title = "Posta in arrivo", collapse = collapse, backdrop = backdrop, onBack = {})
      }
    }
  }

  private fun root(): ViewRootForTest {
    fun find(view: View): ViewRootForTest? = (view as? ViewRootForTest)
      ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }
    return find(compose.activity.window.decorView)!!
  }

  /** La finestra disegnata adesso; dopo, il looper gira (la consegna di quello che il layout ha scritto). */
  private fun copyWindow(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy: $result" }
    return image
  }

  /**
   * Un passo: la larghezza nuova consegnata, poi il disegno, che fa il layout che manca nella stessa passata (come
   * `dispatchDraw` sul dispositivo). Non `measureAndLayoutForTest`: quello, dopo il layout, fa subito anche il lavoro che sul
   * dispositivo va dopo il fotogramma (le composizioni della lista messe da parte, che consegnano gli stati), e la misura
   * scritta dopo il layout arrivava in tempo per il disegno.
   */
  private fun step(toPx: Int): Bitmap {
    widthPx = toPx
    Snapshot.sendApplyNotifications()
    root().view.invalidate()
    return copyWindow()
  }

  /** Il titolo che si vede: quello grande (l'intestazione) o, con la lista scorsa, quello agganciato nella barra. */
  private var docked = false

  private fun anchor(): Rect {
    val title = if (docked) hasText("Posta in arrivo") and isDockedTitle else hasText("Posta in arrivo") and isLargeTitle
    return compose.onAllNodes(title, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
  }

  private fun band(anchor: Rect, image: Bitmap) = android.graphics.Rect(
    (anchor.left - 40 * density).roundToInt().coerceAtLeast(0),
    (anchor.top - 4 * density).roundToInt().coerceAtLeast(0),
    min((anchor.left + 330 * density).roundToInt(), min(widthPx, image.width)),
    (anchor.bottom + 4 * density).roundToInt().coerceAtMost(image.height),
  )

  private fun walk(
    label: String, startDp: Int, endDp: Int, stepDp: Int, healthy: Boolean, page: Page = Page.Screen, scrolled: Boolean = false,
  ) {
    show(startDp, healthy, page)
    if (scrolled) {
      // La lista scorsa: il titolo grande è uscito e il titolo sta agganciato nella barra.
      compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
      repeat(40) {
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      }
      compose.waitForIdle()
      docked = true
    }
    val out = File("build/f8-93/stessa-passata-$label").apply { mkdirs() }
    copyWindow().recycle()
    val restImage = copyWindow()
    val restAnchor = anchor()
    val restArea = band(restAnchor, restImage)
    val background = f8p93Background(restImage, restArea)
    val rest = f8p93Ink(restImage, restArea, dark = false, background = background)
    assertTrue("$label: a riposo il titolo non ha inchiostro", rest != null)
    rest!!
    val restDx = rest.left - restAnchor.left.roundToInt()
    val log = StringBuilder().appendLine("riposo larghezza=${startDp}dp posto=${restAnchor.left} inchiostro=${rest.left} n=${rest.count}")
    val stripTop = restArea.top
    val stripHeight = restArea.height()
    val stripWidth = min(px(maxOf(startDp, endDp)), restImage.width)
    val steps = ((endDp - startDp) / stepDp)
    val strip = Bitmap.createBitmap(stripWidth, (stripHeight + 2) * (steps + 1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(strip)
    val red = Paint().apply { color = Color.RED }
    fun row(i: Int, image: Bitmap, expected: Int) {
      val y = i * (stripHeight + 2)
      canvas.drawBitmap(image, android.graphics.Rect(0, stripTop, stripWidth, stripTop + stripHeight), android.graphics.Rect(0, y, stripWidth, y + stripHeight), null)
      canvas.drawRect(expected.toFloat(), y.toFloat(), expected + 1f, (y + stripHeight).toFloat(), red)
    }
    row(0, restImage, restAnchor.left.roundToInt() + restDx)
    restImage.recycle()
    val wrong = ArrayList<String>()
    for (i in 1..steps) {
      val dp = startDp + stepDp * i
      val image = step(px(dp))
      val at = anchor()
      val found = f8p93Ink(image, band(at, image), dark = false, background = background)
      val dx = found?.let { it.left - at.left.roundToInt() - restDx }
      val line = "passo %02d larghezza=%ddp posto=%.1f inchiostro=%s scarto x=%s pixel=%.3f".format(
        i, dp, at.left, found?.let { "${it.left}..${it.right} n=${it.count}" } ?: "nessuno", dx?.toString() ?: "-",
        (found?.count ?: 0) / rest.count.toFloat(),
      )
      log.appendLine(line)
      if (found == null || abs(dx!!) > 1 || abs(found.count / rest.count.toFloat() - 1f) > 0.06f) wrong += line
      row(i, image, at.left.roundToInt() + restDx)
      image.recycle()
    }
    File(out, "striscia.png").outputStream().use { strip.compress(Bitmap.CompressFormat.PNG, 100, it) }
    strip.recycle()
    File(out, "passi.txt").writeText(log.toString())
    println("F8.93 stessa passata $label: ${out.absolutePath}\n$log")
    assertTrue("$label: il titolo non è al suo posto in ${wrong.size} passi su $steps:\n" + wrong.joinToString("\n"), wrong.isEmpty())
  }

  @Test fun `sotto la misura di lettura il titolo si disegna col posto del suo passo`() =
    walk("sotto-800-riserva", startDp = 760, endDp = 440, stepDp = -20, healthy = false)

  @Test fun `sotto la misura di lettura, vetro nuovo, il titolo si disegna col posto del suo passo`() =
    walk("sotto-800-nuovo", startDp = 760, endDp = 440, stepDp = -20, healthy = true)

  @Test fun `attraverso la misura di lettura, stringendo, il titolo non sparisce`() =
    walk("attraverso-stringe", startDp = 920, endDp = 680, stepDp = -20, healthy = false)

  @Test fun `attraverso la misura di lettura, allargando, il titolo non sparisce`() =
    walk("attraverso-allarga", startDp = 680, endDp = 920, stepDp = 20, healthy = false)

  /**
   * Pampa Mail (F3.6b): «il titolo piccolo della barra sparisce un paio di fotogrammi» con la lista scorsa. Non è questo:
   * col titolo agganciato lo stato rifatto non lo spegneva (a titolo agganciato la copia della barra resta accesa anche con
   * le ancore nuove). Passa anche sulla base, e resta come guardia.
   */
  @Test fun `con la lista scorsa, attraverso la misura di lettura, il titolo agganciato resta`() =
    walk("agganciato-attraverso-stringe", startDp = 920, endDp = 680, stepDp = -20, healthy = false, scrolled = true)

  @Test fun `testata che collassa, margine dell'app attraverso la misura di lettura, stringendo, il titolo non sparisce`() =
    walk("testata-attraverso-stringe", startDp = 920, endDp = 680, stepDp = -20, healthy = false, page = Page.Header)

  @Test fun `testata che collassa, margine dell'app attraverso la misura di lettura, allargando, il titolo non sparisce`() =
    walk("testata-attraverso-allarga", startDp = 680, endDp = 920, stepDp = 20, healthy = false, page = Page.Header)
}

/**
 * F8.93 (M-104 di Pampa Mail, cosmetico) · Con la barra laterale aperta a mano e la lista scorsa, la barra della pagina
 * (che nel guscio di Mail disegna l'host, sopra la pagina) era tagliata da una striscia alta quanto lei fino al bordo destro
 * della colonna più il margine (304 dp), mentre il vetro della barra laterale comincia sotto la barra di stato e il margine
 * e finisce a 292 dp. Sopra il vetro e nei 12 dp alla sua destra una riga della lista si vedeva nitida, senza la fascia.
 * Ora il taglio è la forma del vetro: lì c'è la barra, con la sua fascia, come sul resto della pagina.
 *
 * Il guscio di Mail in piccolo (un host delle pagine, la navigazione con la barra laterale nella sua pagina, la lista con la
 * barra di Mail), il tablet in verticale (800 × 1280 dp, densità 1: un px è un dp), il vetro di riserva (Robolectric lo
 * disegna). Righe nere e bianche, così una riga nitida e una sotto la fascia non si confondono. Si confronta, riga di pixel
 * per riga di pixel, la striscia a destra del vetro e quella sopra il vetro con la barra subito dopo il vecchio taglio, dove
 * la barra c'è sempre stata: devono essere uguali.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-mdpi")
class F8p93SidebarBarCutTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun frames(count: Int) = repeat(count) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun copyWindow(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy: $result" }
    return image
  }

  @Composable
  private fun Zones() {
    var query by remember { mutableStateOf("") }
    FluidAdaptiveNavigation(
      listOf(
        FluidTabItem("posta", "Posta", FluidIcons.Inbox),
        FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
      ),
      "posta", {},
      options = FluidAdaptiveNavigationOptions(
        primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
        sidebar = FluidNavigationSidebar(
          listOf(FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox)))),
          "tutte", {}, title = "Cartelle",
        ),
      ),
    ) {
      FluidScreen(
        title = "Posta in arrivo",
        search = FluidSearchSpec.search(
          query = query,
          onQueryChange = { query = it },
          prompt = "Cerca nella posta",
          placement = FluidSearchPlacement.TopBar,
          behavior = FluidSearchBehavior.AlwaysVisible,
          expansion = FluidSearchExpansion.StayAtTop,
          active = false,
          onActiveChange = {},
        ),
        toolbar = {
          title(FluidToolbarTitleMode.Large)
          item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {
            Box(Modifier.size(32.dp))
          }
        },
      ) {
        items(40) {
          Box(Modifier.fillMaxWidth().height(56.dp).background(if (it % 2 == 0) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White))
        }
      }
    }
  }

  /** La media, riga per riga, della differenza di luminosità fra due fasce verticali larghe [width] px, da [y0] a [y1]. */
  private fun difference(image: Bitmap, x: Int, reference: Int, width: Int, y0: Int, y1: Int): Float {
    var sum = 0f
    var rows = 0
    for (y in y0 until y1) {
      fun mean(from: Int) = (from until from + width).map { f8p93Luminance(image.getPixel(it, y)) }.average().toFloat()
      sum += abs(mean(x) - mean(reference))
      rows++
    }
    return if (rows == 0) 0f else sum / rows
  }

  @Test fun `aperta a mano con la lista scorsa, sopra il vetro e accanto a lui la barra c'è con la sua fascia`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Box(Modifier.fillMaxSize()) {
          val nav = rememberFluidNavController()
          FluidNavHost(navController = nav, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
            composable("zone") { Zones() }
          }
        }
      }
    }
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    frames(75)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(12)
    frames(40)
    copyWindow().recycle()
    compose.onNodeWithTag("fluid-sidebar-toggle").performClick()
    frames(75)
    compose.waitForIdle()
    copyWindow().recycle()
    val image = copyWindow()
    val glass = compose.onAllNodes(hasTestTag("fluid-sidebar"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
    val out = File("build/f8-93/taglio").apply { mkdirs() }
    File(out, "aperta-a-mano.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    // Dove la barra c'è sempre stata: subito dopo il vecchio taglio (il bordo del vetro più il margine), con 16 px d'aria.
    val reference = (glass.right + 12f + 16f).roundToInt()
    // La barra dell'host, dall'alto fino a poco sopra la fine della sua fascia (46 dp di riga, 34 di fascia).
    val barBottom = 70
    val beside = difference(image, x = glass.right.roundToInt() + 3, reference = reference, width = 6, y0 = glass.top.roundToInt() + 8, y1 = barBottom)
    // Sopra il vetro, dove la barra dell'host comincia: dopo la colonna ripiegata (112 dp), non sopra la colonna stessa.
    val above = difference(image, x = 130, reference = reference, width = 60, y0 = 1, y1 = (glass.top - 2f).roundToInt())
    val note = "vetro=$glass accanto=%.1f sopra=%.1f".format(beside, above)
    File(out, "numeri.txt").writeText(note)
    println("F8.93 M-104: $note")
    image.recycle()
    assertTrue("accanto al vetro la barra manca (la riga della lista si vede nitida): $note", beside < MaxDifference)
    assertTrue("sopra il vetro la barra manca (la riga della lista si vede nitida): $note", above < MaxDifference)
  }

  private companion object {
    /** Quanto possono differire, in media, due fasce sotto la stessa barra (luminosità 0..255). */
    const val MaxDifference = 12f
  }
}
