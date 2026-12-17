package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.isDockedTitle
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOpensOn
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il colore dei segni delle righe della Posta e della Chat: dice quale pagina si vede (come in F8.84). */
private val F8p103PostaInk = Color(0xFF1E5BD8)
private val F8p103ChatInk = Color(0xFF2E9E44)

/**
 * F8.103 · Il guscio di Pampa Mail in piccolo, coi soli pezzi dell'engine e messi come li mette Mail (`PampaMailShell`,
 * `ZonePages`, `InboxScreen`): un `FluidNavHost` solo; nella radice la navigazione adattiva con la barra laterale (le zone e
 * le cartelle, il fondale della finestra); dentro `FluidTabPages` con le zone Posta e Chat, vive; nella Posta
 * `FluidListDetailScaffold` con le misure di Mail (lista di almeno 320 dp, due colonne da 840 dp di finestra con la colonna
 * ripiegata tolta) e la lista con la barra di Mail: il titolo che sceglie l'account (col disco «⌄»), il campo della ricerca
 * sempre visibile in alto, l'avatar fissato a destra che apre il suo menu al tocco, il fondale e il tira-per-aggiornare.
 * Accanto, la mail con la sua «‹». Ogni riga ha un segno colorato (blu nella Posta, verde nella Chat), come gli avatar
 * delle righe di Mail: dice quale zona si vede.
 */
internal class MailShellHarness {
  var zone by mutableStateOf("posta")
  var open by mutableStateOf<String?>(null)
  var query by mutableStateOf("")
  var syncing by mutableStateOf(false)
  /** F8.107: il titolo della Posta (le prove di F8.107 lo allungano). */
  var inboxTitle by mutableStateOf("Posta in arrivo")
  var list: LazyListState? = null

  private val zones = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum),
  )
  private val groups = listOf(
    FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox, detail = "12"))),
    FluidSidebarGroup("Casella di prova", listOf(FluidSidebarItem("casella", "Posta in arrivo", FluidIcons.Inbox))),
  )
  private val sizes = FluidListDetailSizes(listMin = 320.dp).withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = 112.dp)

  @Composable
  fun Content() {
    val controller = rememberFluidNavController()
    FluidNavHost(navController = controller, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
      composable("zone") {
        val ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) }
        FluidAdaptiveNavigation(
          zones, zone, { zone = it.route; open = null },
          modifier = Modifier.fillMaxSize(),
          options = FluidAdaptiveNavigationOptions(
            primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
            sidebar = FluidNavigationSidebar(
              groups, "tutte", {}, collapsed = open != null, title = "Cartelle", ambient = ambient,
            ),
          ),
        ) {
          FluidTabPages(selected = zone, modifier = Modifier.fillMaxSize()) { key ->
            if (key == "posta") Posta() else Chat()
          }
        }
      }
    }
  }

  @Composable
  private fun Posta() {
    val ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) }
    FluidListDetailScaffold(
      ambient = ambient,
      showDetail = open != null,
      sizes = sizes,
      list = { _ -> Inbox() },
      detail = {
        FluidScreen(title = "Offerta sintetica 202", onBack = { open = null }) {
          items(12) { Text("Riga della mail $it", Modifier.height(48.dp)) }
        }
      },
    )
  }

  @Composable
  private fun MarkedRow(text: String, ink: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.padding(horizontal = 12.dp).size(36.dp).clip(CircleShape).background(ink))
      Text(text)
    }
  }

  @Composable
  private fun Inbox() {
    val state = remember { LazyListState() }
    list = state
    FluidScreen(
      title = inboxTitle,
      listState = state,
      onRefresh = {},
      ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) },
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
        title(FluidToolbarTitleMode.Large, menu = { listOf(FluidContextAction("Tutte le caselle") {}) }, selectorHint = "Cambia account")
        if (syncing) item("sync", label = "Sync", placement = FluidToolbarPlacement.Automatic) {
          Box(Modifier.size(20.dp).clip(CircleShape).background(Color(0xFFD03030)))
        }
        item(
          "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing,
          menu = { listOf(FluidContextAction("Impostazioni") {}) }, opensOn = FluidMenuOpensOn.Tap,
        ) {
          Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF9AA0A6)))
        }
      },
    ) {
      items(40) { index ->
        MarkedRow("Giulio Fontana $index · Offerta sintetica", F8p103PostaInk, Modifier.clickable { open = "mail-$index" })
      }
    }
  }

  @Composable
  private fun Chat() {
    FluidScreen(title = "Chat") {
      items(30) { MarkedRow("Tutto tranquillo $it", F8p103ChatInk) }
    }
  }
}

/** La luminosità di un colore, 0..255. */
private fun f8p103Luminance(color: Int): Int =
  (android.graphics.Color.red(color) * 299 + android.graphics.Color.green(color) * 587 + android.graphics.Color.blue(color) * 114) / 1000

/**
 * Il guscio di Mail sullo schermo di una prova: lo mostra, fa passare i fotogrammi come il dispositivo (le scritture
 * consegnate, le animazioni e la composizione del fotogramma, poi il disegno, che fa il layout) e copia la finestra.
 * Col vetro sano ([healthy]) Robolectric non compila i programmi del piano: niente copie, solo i posti e i record del
 * contenitore.
 */
abstract class F8p103ShellTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  internal val shell = MailShellHarness()
  protected lateinit var view: View
  protected var healthy = false

  @Before fun startGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @After fun stopGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  protected fun show(healthy: Boolean, statusBarPx: Int = 0) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = healthy)
    this.healthy = healthy
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        shell.Content()
      }
    }
    if (statusBarPx > 0) compose.runOnUiThread { installFakeStatusBar(view, statusBarPx) }
    settle(1_500)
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

  /** La finestra disegnata adesso, o null (col vetro sano, o se la copia non riesce). */
  protected fun copy(): Bitmap? = if (healthy) null else runCatching {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    image.takeIf { result == PixelCopy.SUCCESS }
  }.getOrNull()

  /** Un fotogramma: le scritture consegnate, le animazioni e la composizione, poi il disegno (la copia). */
  protected fun frame(): Bitmap? {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    val image = copy()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    return image
  }

  protected fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  /** Il primo nodo di [matcher] nella fascia della barra in alto (sopra i 130 px), il suo riquadro nella radice. */
  protected fun inBar(matcher: SemanticsMatcher): Rect? = nodes(matcher).firstOrNull { it.boundsInRoot.top < 130f }?.boundsInRoot

  /** La colonna della lista della Posta: il nodo che scorre e porta le sue righe. */
  protected fun listColumn(): Rect? =
    nodes(SemanticsMatcher("scorre") { SemanticsActions.ScrollBy in it.config } and hasAnyDescendant(hasText("Giulio Fontana", substring = true)))
      .firstOrNull()?.boundsInRoot

  /** La Posta scorsa di 900 px (l'azione di scorrimento, quella di TalkBack), e il tempo di posarsi. */
  protected fun scroll() {
    val listNode = nodes(SemanticsMatcher("scorre") { SemanticsActions.ScrollBy in it.config } and
      hasAnyDescendant(hasText("Giulio Fontana", substring = true))).first()
    compose.runOnUiThread { listNode.config[SemanticsActions.ScrollBy].action?.invoke(0f, 900f) }
    settle(600)
  }

  /** Il vetro a riposo, nel contenitore, del pezzo il cui `id` contiene [part], dall'ultimo riposo pubblicato. */
  protected fun restGlass(part: String): Rect? =
    FluidGlassContainerDiagnostics.lastRest.firstOrNull { it.id.toString().contains(part) }?.bounds

  /** Il fondo di un riquadro: la mediana della luminosità delle due righe in cima e delle due in fondo (come F8.93). */
  protected fun background(image: Bitmap, box: android.graphics.Rect): Int {
    val w = box.width()
    val rows = listOf(box.top, box.top + 1, box.bottom - 2, box.bottom - 1).filter { it in box.top until box.bottom }
    val values = rows.flatMap { y ->
      val px = IntArray(w)
      image.getPixels(px, 0, w, box.left, y, w, 1)
      px.map(::f8p103Luminance)
    }.sorted()
    return values[values.size / 2]
  }

  /**
   * Quanti pixel di [box] sono inchiostro: più scuri del fondo di oltre [InkStep] (come il titolo di F8.93) e **neutri**
   * (i tre canali a meno di [InkTint] l'uno dall'altro). Le scritte e la freccia del disco sono nere; i segni colorati delle
   * righe, anche sfocati sotto la fascia, non sono inchiostro.
   */
  protected fun ink(image: Bitmap, box: android.graphics.Rect): Int {
    if (box.width() <= 0 || box.height() <= 0) return 0
    val ground = background(image, box)
    val px = IntArray(box.width() * box.height())
    image.getPixels(px, 0, box.width(), box.left, box.top, box.width(), box.height())
    return px.count { c ->
      val r = android.graphics.Color.red(c)
      val g = android.graphics.Color.green(c)
      val b = android.graphics.Color.blue(c)
      ground - f8p103Luminance(c) > InkStep && maxOf(r, g, b) - minOf(r, g, b) < InkTint
    }
  }

  /** Il riquadro [rect] in pixel interi, dentro l'immagine. */
  protected fun pixels(image: Bitmap, rect: Rect): android.graphics.Rect = android.graphics.Rect(
    rect.left.roundToInt().coerceIn(0, image.width), rect.top.roundToInt().coerceIn(0, image.height),
    rect.right.roundToInt().coerceIn(0, image.width), rect.bottom.roundToInt().coerceIn(0, image.height),
  )

  protected fun save(image: Bitmap, file: File) {
    file.parentFile?.mkdirs()
    file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  protected companion object {
    /** Quanto deve staccare dal fondo un pixel per essere inchiostro (luminosità 0..255), come in F8.93. */
    const val InkStep = 90

    /** Quanto possono differire i canali di un pixel d'inchiostro: oltre, è un colore (un segno blu), non una scritta. */
    const val InkTint = 48
  }
}

/**
 * F8.103 (M-103 di Pampa Mail) · Aprendo e chiudendo una mail con la barra laterale aperta, **il vetro del campo e
 * dell'avatar segue la colonna della lista in ogni fotogramma**, insieme al suo contenuto: col vetro di un dispositivo sano
 * come con quello di riserva.
 *
 * Il difetto delle riprese del 4/12 (scena 2, cinque aperture, col segno del sync e senza): il campo e l'avatar restavano
 * sopra la colonna della mail per ~250 ms, la scritta del campo usciva dalla sua capsula vuota, la «‹» della mail ci passava
 * sopra; chiudendo la capsula si allungava e l'avatar si staccava. La causa: il contenitore del vetro misura i pezzi
 * nella fase delle animazioni, cioè dove li aveva messi il layout del fotogramma **prima**; il contenuto stava già al posto
 * nuovo. Un fotogramma di ritardo: in Robolectric fino a 67 px a 60 Hz, sul Tab S9, coi fotogrammi lunghi dell'apertura,
 * centinaia. Il vetro di riserva (che ogni pezzo disegna da sé) non ritardava.
 *
 * Col vetro sano Robolectric non compila i programmi del piano: si guardano i posti. In ogni fotogramma: il centro del vetro
 * a riposo dell'avatar (l'ultimo riposo del contenitore, nella colonna) contro il centro del suo bersaglio, e il bordo del
 * vetro del campo contro la sua scritta (lo scarto di riposo tolto). Al più [MaxGapPx]. I numeri in `build/f8-103/segue/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p103BarGlassFollowsTest : F8p103ShellTest() {
  private class Look(val frame: Int, val avatar: Float?, val field: Float?, val note: String) {
    override fun toString() = "f%02d avatar=%s campo=%s %s".format(frame, avatar?.let { "%.1f".format(it) } ?: "-",
      field?.let { "%.1f".format(it) } ?: "-", note)
  }

  /** Lo scarto della scritta del campo dal bordo del suo vetro, a riposo: la lente e il suo margine. */
  private fun fieldInset(): Float {
    val column = listColumn()!!
    val prompt = inBar(hasText("Cerca nella posta", substring = true))!!
    return prompt.left - (restGlass("ToolbarFieldId")!!.left + column.left)
  }

  private fun look(frame: Int, inset: Float): Look {
    val column = listColumn()
    val avatar = inBar(hasContentDescription("Account"))
    val prompt = inBar(hasText("Cerca nella posta", substring = true))
    val avatarGlass = restGlass("account")
    val fieldGlass = restGlass("ToolbarFieldId")
    val a = if (column != null && avatar != null && avatarGlass != null) avatarGlass.center.x + column.left - avatar.center.x else null
    val f = if (column != null && prompt != null && fieldGlass != null) prompt.left - (fieldGlass.left + column.left) - inset else null
    return Look(frame, a, f, "lista=${column?.let { "%.0f..%.0f".format(it.left, it.right) }} avatar=${avatar?.center?.x} " +
      "vetro avatar=${avatarGlass?.let { "%.0f..%.0f".format(it.left, it.right) }} vetro campo=${fieldGlass?.let { "%.0f..%.0f".format(it.left, it.right) }}")
  }

  private fun run(label: String, change: () -> Unit): List<Look> {
    val inset = fieldInset()
    change()
    return (1..40).map { i ->
      frame()
      look(i, inset)
    }
  }

  @Test fun `col vetro sano il campo e l'avatar seguono la colonna della lista in ogni fotogramma, aprendo e chiudendo una mail`() {
    show(healthy = true)
    val opening = run("apre") { shell.open = "mail-1" }
    settle(1_200)
    val closing = run("chiude") { shell.open = null }
    val report = "apre:\n  " + opening.joinToString("\n  ") + "\nchiude:\n  " + closing.joinToString("\n  ")
    File("build/f8-103/segue").apply { mkdirs() }.resolve("numeri.txt").writeText(report)
    println("F8.103 M-103\n$report")
    for ((name, looks) in listOf("aprendo" to opening, "chiudendo" to closing)) {
      val measured = looks.filter { it.avatar != null && it.field != null }
      assertTrue("$name: misurati solo ${measured.size} fotogrammi su 40\n$report", measured.size >= 36)
      // Il passaggio c'è davvero: la colonna si è mossa.
      val worstAvatar = measured.maxOf { abs(it.avatar!!) }
      val worstField = measured.maxOf { abs(it.field!!) }
      assertTrue("$name: il vetro dell'avatar resta indietro di %.1f px\n$report".format(worstAvatar), worstAvatar <= MaxGapPx)
      assertTrue("$name: il vetro del campo resta indietro di %.1f px rispetto alla sua scritta\n$report".format(worstField),
        worstField <= MaxGapPx)
    }
  }

  private companion object {
    /** Lo scarto ammesso fra vetro e contenuto: gli arrotondamenti del nodo del vetro e dei bersagli. */
    const val MaxGapPx = 2f
  }
}

/**
 * F8.103 (M-105 di Pampa Mail) · Con la lista scorsa, aprendo e chiudendo una mail **il titolo agganciato e il suo disco
 * «⌄» vanno insieme**: o «P…⌄», o niente. Mai il disco da solo (o coi soli puntini).
 *
 * Il difetto delle riprese del 4/12 (scena 2b, tre aperture e tre chiusure): mentre la colonna si stringe il posto del
 * titolo si stringe con lei, la scritta finisce coi puntini e poi sparisce, ma il disco restava, dopo la fine di una riga
 * vuota: «⌄» da solo per qualche fotogramma (e chiudendo, col vetro in ritardo di M-103, sopra l'avatar). La causa: il disco
 * si disegna dopo l'ultima riga del titolo, che sia vuota o no.
 *
 * In ogni fotogramma: dall'impaginazione del titolo (l'azione di semantica che la dà) se la scritta mostra almeno una lettera
 * (la riga mostrata più larga dei soli puntini, misurati qui nello stesso stile, di almeno 0,15 della taglia: una «i»); e
 * l'inchiostro scuro dove il titolo si può disegnare (la riga della barra, dalla colonna della lista a prima della lente
 * del campo). Senza lettera, nessun inchiostro; con la lettera, inchiostro (il titolo non sparisce quando c'è). Col vetro
 * di riserva, che si disegna: il titolo non è vetro, e il codice è lo stesso col vetro sano. Le immagini in
 * `build/f8-103/disco/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p103DockedTitleDiscTest : F8p103ShellTest() {
  private class Look(val frame: Int, val letter: Boolean, val ink: Int, val note: String) {
    override fun toString() = "f%02d %s inchiostro=%d %s".format(frame, if (letter) "lettera" else "SENZA lettera", ink, note)
  }

  private fun look(frame: Int, image: Bitmap): Look? {
    val node = nodes(hasText("Posta in arrivo") and isDockedTitle).firstOrNull { it.boundsInRoot.top < 130f } ?: return null
    val layouts = ArrayList<TextLayoutResult>()
    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
    val text = layouts.firstOrNull() ?: return null
    val input = text.layoutInput
    // I soli puntini, nello stesso stile: una riga coi puntini che non li passa di almeno 0,15 della taglia (una «i») non
    // mostra nessuna lettera.
    val dots = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
      .measure("…", input.style, maxLines = 1, softWrap = false).let { it.getLineRight(0) - it.getLineLeft(0) }
    val em = with(input.density) { input.style.fontSize.toPx() }
    val shown = if (text.lineCount == 0) 0f else text.getLineRight(0) - text.getLineLeft(0)
    val letter = text.lineCount > 0 && (!text.isLineEllipsized(0) || shown > dots + 0.15f * em)
    // Dove il titolo agganciato si può disegnare: la riga della barra dalla colonna della lista a prima della lente del campo.
    // Non il riquadro del nodo: il titolo si sposta col suo layer (la pagina che si muove sotto la barra), il nodo no.
    val column = listColumn() ?: return null
    val prompt = inBar(hasText("Cerca nella posta", substring = true)) ?: return null
    val right = prompt.left - FieldLensPx
    if (right - column.left < 40f) return null
    val box = pixels(image, Rect(column.left + 4f, 0f, right, BarRowPx))
    return Look(frame, letter, ink(image, box), "riga=%.1f puntini=%.1f riquadro=%s".format(shown, dots, box))
  }

  private fun run(label: String, change: () -> Unit): List<Look> {
    copy()?.recycle()
    change()
    val out = File("build/f8-103/disco/$label").apply { mkdirs() }
    return (1..40).mapNotNull { i ->
      val image = frame() ?: return@mapNotNull null
      val seen = look(i, image)
      if (seen != null && (!seen.letter || i % 10 == 0)) save(image, File(out, "f%02d.png".format(i)))
      image.recycle()
      seen
    }
  }

  @Test fun `con la lista scorsa il disco del titolo agganciato non resta mai senza la scritta, aprendo e chiudendo una mail`() {
    show(healthy = false)
    scroll()
    val opening = run("apre") { shell.open = "mail-1" }
    settle(1_200)
    val closing = run("chiude") { shell.open = null }
    val report = "apre:\n  " + opening.joinToString("\n  ") + "\nchiude:\n  " + closing.joinToString("\n  ")
    File("build/f8-103/disco/numeri.txt").writeText(report)
    println("F8.103 M-105\n$report")
    for ((name, looks) in listOf("aprendo" to opening, "chiudendo" to closing)) {
      // F8.107: il campo sempre visibile della barra in alto lascia al titolo agganciato il suo posto (non scende sotto
      // 120 dp), e in questo guscio il titolo non resta più senza lettere mentre la colonna si stringe. Senza fotogrammi
      // senza lettera la prova guarda l'altra metà: il titolo con la sua lettera si vede in ogni fotogramma.
      assertTrue("$name: nessun fotogramma guardato\n$report", looks.isNotEmpty())
      val alone = looks.filter { !it.letter && it.ink > NoiseInk }
      assertTrue("$name: in ${alone.size} fotogrammi il disco (o i puntini) resta senza la scritta\n$report", alone.isEmpty())
      val lost = looks.filter { it.letter && it.ink <= NoiseInk }
      assertTrue("$name: in ${lost.size} fotogrammi il titolo con la sua lettera non si vede\n$report", lost.isEmpty())
    }
  }

  private companion object {
    /** La riga della barra in alto, in px (46 dp a 1,5). */
    const val BarRowPx = 69f

    /** Dalla scritta del campo al bordo sinistro della sua capsula, col margine: la lente (69 px a riposo) e 11 px d'aria. */
    const val FieldLensPx = 80f

    /** Qualche pixel scuro del fondo che passa sotto la barra (le righe velate) non è un disco. */
    const val NoiseInk = 3
  }
}

/**
 * F8.103 (F8.84 in verticale, riprese di Pampa Mail del 4/12, scena 8) · Tornando dalla Chat alla Posta scorsa, **in ogni
 * fotogramma in cui si vede la Posta c'è la sua fascia in cima e non c'è il titolo «Chat»**. In verticale e in orizzontale.
 *
 * Il difetto: in verticale, nel primo fotogramma della Posta le righe nitide fino in cima, senza la fascia (e senza il campo
 * e l'avatar); in tutte e due il titolo grande «Chat» ancora un fotogramma sopra la Posta. La causa: la fine della consegna
 * di `FluidTabPages` (M5b) si scriveva dopo il fotogramma, a composizione già fatta: la pagina nuova si vedeva (la legge il
 * disegno) e la barra dell'host, che si compone, restava quella della Chat per un fotogramma.
 *
 * In ogni fotogramma: quale zona si vede (il colore dei segni delle righe); nella Posta l'inchiostro scuro **nella fascia**
 * (a sinistra nella barra, prima del campo: le righe nitide ne hanno, quelle velate no) e **dove sta il titolo «Chat»**,
 * contro la Posta a riposo; nella Chat, il titolo c'è. Anche l'altro verso (Posta → Chat), dal fotogramma in cui la Chat
 * compare. Col vetro di riserva, che si disegna; la barra dell'host che cambia è la stessa col vetro sano.
 *
 * Non si guarda il fotogramma della consegna verso la Chat (la Posta ancora a vista, già «coperta»): quando la Posta disegna
 * la sua barra nella pagina (due colonne, in orizzontale) lì la sua fascia manca. È un'altra cosa, della M5b e della F8.58
 * (la pagina che esce smette di leggere il vetro dal fotogramma del cambio), scritta nel rapporto della F8.103.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p103ZoneSwitchTopTest : F8p103ShellTest() {
  private class Look(val frame: Int, val to: String, val page: String, val fascia: Int, val title: Int, val wrong: String?) {
    override fun toString() = "verso la $to, f%02d: si vede la $page, inchiostro nella fascia %d, sul titolo della Chat %d%s".format(
      frame, fascia, title, wrong?.let { " — $it" } ?: "")
  }

  private fun pageOf(image: Bitmap, rows: android.graphics.Rect): String {
    val px = IntArray(rows.width() * rows.height())
    image.getPixels(px, 0, rows.width(), rows.left, rows.top, rows.width(), rows.height())
    fun near(c: Int, ink: Color) = abs(android.graphics.Color.red(c) - (ink.red * 255).roundToInt()) < 40 &&
      abs(android.graphics.Color.green(c) - (ink.green * 255).roundToInt()) < 40 &&
      abs(android.graphics.Color.blue(c) - (ink.blue * 255).roundToInt()) < 40
    val blue = px.count { near(it, F8p103PostaInk) }
    val green = px.count { near(it, F8p103ChatInk) }
    return if (blue >= green) "posta" else "chat"
  }

  /** La zona a riposo, disegnata due volte (la prima può uscire vuota). */
  private fun rest(): Bitmap {
    settle(900)
    copy()?.recycle()
    return copy()!!
  }

  private fun run(label: String) {
    show(healthy = false)
    scroll()
    val column = listColumn()!!
    val field = inBar(hasText("Cerca nella posta", substring = true))!!
    shell.zone = "chat"
    val chatRest = rest()
    val chatTitle = nodes(hasText("Chat") and isHeading()).first { it.boundsInRoot.top >= 0f }.boundsInRoot
    shell.zone = "posta"
    val postaRest = rest()
    // La fascia: a sinistra nella barra, dalla colonna (la navigazione resta fuori) a prima del campo, dal bordo dello schermo
    // a dentro la sua sfumatura. Il titolo della Chat: dove la Chat a riposo lo scrive.
    val fascia = android.graphics.Rect((column.left + 8f).roundToInt(), 2,
      min(field.left - 16f, column.left + 420f).roundToInt(), 60)
    val title = pixels(postaRest, Rect(chatTitle.left, chatTitle.top, chatTitle.left + 200f, chatTitle.bottom))
    // Dove si guarda la zona: i segni delle righe, sotto la cima.
    val rows = android.graphics.Rect((column.left).roundToInt(), (chatTitle.bottom + 120f).roundToInt(),
      (column.left + 400f).roundToInt(), (chatTitle.bottom + 520f).roundToInt())
    val postaFascia = ink(postaRest, fascia)
    val postaTitle = ink(postaRest, title)
    val chatTitleInk = ink(chatRest, title)
    val base = "a riposo: Posta fascia=$postaFascia titolo=$postaTitle, Chat titolo=$chatTitleInk; fascia=$fascia titolo=$title righe=$rows"
    assertTrue("il titolo della Chat a riposo non si vede: $base", chatTitleInk > postaTitle + 4 * TitleMargin)
    chatRest.recycle()
    postaRest.recycle()
    val out = File("build/f8-103/zone/$label").apply { mkdirs() }
    val looks = ArrayList<Look>()
    repeat(2) { round ->
      for (to in listOf("chat", "posta")) {
        shell.zone = to
        for (i in 1..6) {
          val image = frame() ?: continue
          val page = pageOf(image, rows)
          val f = ink(image, fascia)
          val t = ink(image, title)
          // Il fotogramma della consegna verso la Chat non si guarda (vedi sopra).
          val judged = !(to == "chat" && page == "posta" && i == 1)
          val wrong = when {
            !judged -> null
            page == "posta" && f > postaFascia + FasciaMargin -> "le righe nitide in cima, senza la fascia"
            page == "posta" && t > postaTitle + TitleMargin -> "il titolo «Chat» sopra la Posta"
            page == "chat" && t < chatTitleInk / 2 -> "la Chat senza il suo titolo"
            else -> null
          }
          looks += Look(i, to, page, f, t, wrong)
          if (round == 0) save(Bitmap.createBitmap(image, 0, 0, image.width, min(image.height, rows.bottom)), File(out, "verso-$to-f%02d.png".format(i)))
          image.recycle()
        }
        rest().recycle()
      }
    }
    val report = "$base\n  " + looks.joinToString("\n  ")
    File(out, "numeri.txt").writeText(report)
    println("F8.103 cambio di zona $label\n$report")
    for (to in listOf("chat", "posta")) {
      val last = looks.filter { it.to == to }.chunked(6).map { it.last() }
      assertTrue("$label: finito il cambio verso la $to si vede un'altra zona\n$report", last.all { it.page == to })
    }
    val wrong = looks.filter { it.wrong != null }
    assertTrue("$label: in ${wrong.size} fotogrammi la cima non era quella della zona che si vede\n$report", wrong.isEmpty())
  }

  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-hdpi")
  fun `in verticale tornando alla Posta la fascia c'e' e il titolo della Chat no, in ogni fotogramma`() = run("verticale")

  @Test fun `in orizzontale tornando alla Posta la fascia c'e' e il titolo della Chat no, in ogni fotogramma`() = run("orizzontale")

  private companion object {
    /** Qualche pixel scuro in più nella fascia (le righe velate che passano) non è una riga nitida (ne ha centinaia). */
    const val FasciaMargin = 40

    /** Qualche pixel scuro in più dove sta il titolo della Chat non è il titolo (ne ha più di mille). */
    const val TitleMargin = 150
  }
}

/**
 * F8.103 (scena 6 delle riprese del 4/12, punto 5) · In verticale, con la barra di stato e la barra laterale aperta a mano
 * sopra la Posta scorsa, **sopra il vetro della barra laterale c'è la fascia della barra in alto**, come accanto a lui.
 *
 * Nelle riprese (APK della R23) fra la barra di stato e il vetro le righe della lista si vedevano nitide: il taglio della
 * barra dell'host era un rettangolo fino al bordo destro del vetro. L'ha già corretto M-104 (F8.93, nella R25): il taglio
 * è la forma del vetro. Qui si verifica sul guscio di Mail in verticale con la barra di stato (finta, 36 px come quella
 * del Tab S9): sopra il vetro, dalla colonna a quasi il suo bordo destro, e accanto a lui la luminosità media riga per riga
 * differisce al più di [MaxDifference] (le righe nitide dei segni blu ci passerebbero sotto).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w753dp-h1205dp-port-hdpi")
class F8p103SidebarOverPageTest : F8p103ShellTest() {
  /** La media, riga per riga, della differenza di luminosità fra due fasce larghe [width] px, da [y0] a [y1]. */
  private fun difference(image: Bitmap, x: Int, reference: Int, width: Int, y0: Int, y1: Int): Float {
    var sum = 0f
    var rows = 0
    for (y in y0 until y1) {
      fun mean(from: Int) = (from until from + width).map { f8p103Luminance(image.getPixel(it, y)) }.average().toFloat()
      sum += abs(mean(x) - mean(reference))
      rows++
    }
    return if (rows == 0) 0f else sum / rows
  }

  @Test fun `in verticale con la barra di stato sopra il vetro della barra laterale aperta a mano c'e' la fascia`() {
    show(healthy = false, statusBarPx = StatusBarPx)
    scroll()
    copy()?.recycle()
    val column = listColumn()!!
    nodes(hasTestTag("fluid-sidebar-toggle")).first().config[SemanticsActions.OnClick].action?.invoke()
    settle(1_200)
    copy()?.recycle()
    val image = copy()!!
    val glass = nodes(hasTestTag("fluid-sidebar")).first().boundsInRoot
    val field = inBar(hasText("Cerca nella posta", substring = true))!!
    save(image, File("build/f8-103/sopra-il-vetro/aperta-a-mano.png"))
    // Sopra il vetro, dalla colonna (la barra dell'host comincia lì); il riferimento accanto al vetro, prima del campo: due
    // fasce larghe uguali, sotto la stessa barra e lo stesso velo.
    val x = (column.left + 8f).roundToInt()
    val reference = (glass.right + 24f).roundToInt()
    val width = minOf(60, (glass.right - 16f).roundToInt() - x, (field.left - 8f).roundToInt() - reference)
    val note = "colonna=$column vetro=$glass campo=$field"
    assertTrue("le fasce di prova non stanno sopra il vetro e fra il vetro e il campo: $note", width >= 20)
    val above = difference(image, x, reference, width, y0 = 2, y1 = (glass.top - 2f).roundToInt())
    val report = "$note sopra=%.1f (fra x=%d e %d, righe 2..%d)".format(above, x, x + width, (glass.top - 2f).roundToInt())
    File("build/f8-103/sopra-il-vetro/numeri.txt").writeText(report)
    println("F8.103 sopra il vetro: $report")
    image.recycle()
    assertTrue("sopra il vetro la fascia manca (le righe della lista si vedono nitide): $report", above < MaxDifference)
  }

  private companion object {
    const val StatusBarPx = 36
    const val MaxDifference = 12f
  }
}

/**
 * F8.103 · Diagnosi: i fotogrammi del guscio di Mail nei casi delle riprese del 4/12 (M-103, M-105, la fascia nel cambio di
 * zona in verticale, la fascia sopra la barra laterale aperta a mano). Scrive le fasce in cima di ogni fotogramma e i posti
 * dei pezzi della barra in `build/f8-103/diagnosi/<caso>/`. Non giudica niente, e gira solo con `F8P103_DIAGNOSI`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p103MailShellDiagTest : F8p103ShellTest() {
  @Before fun onlyWhenAsked() {
    assumeTrue("la diagnosi gira solo con F8P103_DIAGNOSI", System.getenv("F8P103_DIAGNOSI")?.isNotBlank() == true)
  }

  private fun places(): String {
    fun at(r: Rect?) = r?.let { "(%.0f..%.0f, %.0f..%.0f)".format(it.left, it.right, it.top, it.bottom) } ?: "-"
    val column = listColumn()
    return "lista=${column?.let { "%.0f..%.0f".format(it.left, it.right) } ?: "-"} " +
      "campo=${at(inBar(hasText("Cerca nella posta", substring = true)))} avatar=${at(inBar(hasContentDescription("Account")))} " +
      "indietro=${at(inBar(hasContentDescription("Indietro")))} titolo=${at(inBar(hasText("Posta in arrivo") and isDockedTitle))} " +
      "chat=${at(inBar(hasText("Chat") and isHeading()))} " +
      "viaggi=${FluidGlassContainerDiagnostics.totalJourneys} ripartiti=${FluidGlassContainerDiagnostics.totalRetargets} " +
      "arrivi=${FluidGlassContainerDiagnostics.totalArrivals} " +
      "riposo=${FluidGlassContainerDiagnostics.lastRest.joinToString { "${it.id}@%.0f..%.0f".format(it.bounds.left, it.bounds.right) }}"
  }

  /** [count] fotogrammi dal cambio: la fascia in cima alta [band] px di ognuno, in fila, e i posti dei pezzi. */
  private fun record(case: String, band: Int, count: Int, change: () -> Unit) {
    val out = File("build/f8-103/diagnosi/$case").apply { mkdirs() }
    copy()?.recycle()
    val rows = ArrayList<Bitmap>()
    val log = StringBuilder()
    copy()?.let { rows += Bitmap.createBitmap(it, 0, 0, it.width, band.coerceAtMost(it.height)); it.recycle() }
    log.appendLine("riposo ${places()}")
    change()
    for (i in 1..count) {
      val image = frame()
      if (image != null) {
        rows += Bitmap.createBitmap(image, 0, 0, image.width, band.coerceAtMost(image.height))
        if (i == 3 || i == 8) save(image, File(out, "f%02d.png".format(i)))
        image.recycle()
      }
      log.appendLine("f%02d ".format(i) + (if (image == null) "(nessuna copia) " else "") + places())
    }
    if (rows.isNotEmpty()) {
      val w = rows.first().width
      val strip = Bitmap.createBitmap(w, rows.sumOf { it.height + 3 }, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(strip)
      val gap = Paint().apply { color = android.graphics.Color.RED }
      var y = 0
      for (row in rows) {
        canvas.drawBitmap(row, 0f, y.toFloat(), null)
        canvas.drawRect(0f, (y + row.height).toFloat(), w.toFloat(), (y + row.height + 3).toFloat(), gap)
        y += row.height + 3
      }
      save(strip, File(out, "striscia.png"))
    }
    File(out, "fotogrammi.txt").writeText(log.toString())
    println("F8.103 $case\n$log")
  }

  private fun openClose(prefix: String, healthy: Boolean, scrolled: Boolean) {
    show(healthy)
    if (scrolled) scroll()
    record("$prefix-apre", band = 120, count = 40) { shell.open = "mail-1" }
    settle(1_200)
    record("$prefix-chiude", band = 120, count = 40) { shell.open = null }
  }

  @Test fun orizzontaleRiserva() = openClose("orizzontale-riserva", healthy = false, scrolled = false)

  @Test fun orizzontaleRiservaScorsa() = openClose("orizzontale-riserva-scorsa", healthy = false, scrolled = true)

  @Test fun orizzontaleNuovo() = openClose("orizzontale-nuovo", healthy = true, scrolled = false)

  @Test fun orizzontaleNuovoScorsa() = openClose("orizzontale-nuovo-scorsa", healthy = true, scrolled = true)

  private fun zoneSwitch(prefix: String, healthy: Boolean) {
    show(healthy)
    scroll()
    shell.zone = "chat"
    settle(900)
    record("$prefix-chat-posta", band = 200, count = 8) { shell.zone = "posta" }
  }

  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-hdpi")
  fun verticaleZonaNuovo() = zoneSwitch("verticale-zona-nuovo", healthy = true)

  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-hdpi")
  fun verticaleZonaRiserva() = zoneSwitch("verticale-zona-riserva", healthy = false)

  @Test fun orizzontaleZonaNuovo() = zoneSwitch("orizzontale-zona-nuovo", healthy = true)

  @Test fun orizzontaleZonaRiserva() = zoneSwitch("orizzontale-zona-riserva", healthy = false)

  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-hdpi")
  fun verticaleBarraAMano() {
    show(healthy = false, statusBarPx = 36)
    scroll()
    record("verticale-barra-a-mano", band = 200, count = 30) {
      nodes(hasTestTag("fluid-sidebar-toggle")).first().config[SemanticsActions.OnClick].action?.invoke()
    }
  }
}
