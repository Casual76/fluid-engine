@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.CV05GroupShaders
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R391Optics
import dev.antigravity.fluidengine.sample.R391Window
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidDetailPlaceholder
import dev.antigravity.fluidengine.ui.fluid.FluidFastScroller
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.icons.Menu
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassStateDump
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M-216 di Pampa Mail · Tornando a una zona il vetro della barra in alto **resta**: ☰, campo e avatar hanno la loro lastra
 * anche da fermi, molti fotogrammi dopo l'arrivo.
 *
 * La ricetta di Mail (emulatore, 24/12): sei in Chat, intanto arriva una mail con la sincronizzazione, torni in Posta. La
 * barra della Posta, nascosta, ha avuto l'indicatore del sync che entra ed esce, e la sua lista una riga nuova in cima.
 *
 * Le misure sono quelle del telefono (411 × 914 dp a 420 dpi): a 160 dpi, come in `M201BarNeverEmptyTest`, la superficie
 * della barra resta piccola e prende un'altra strada. Si guardano i pixel attorno a ogni tasto: il bordo della lastra è un
 * contrasto netto sul fondo liscio della pagina, e senza lastra non c'è. I numeri e le strisce vanno in `build/m-216/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h914dp-port-420dpi", application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class, R391Optics::class])
class M216BarGlassStaysTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val window by lazy { R391Window(compose) }
  private val out = File("build/m-216").apply { mkdirs() }

  private var zone by mutableStateOf("posta")

  /** Quello che la Posta mostra: l'indicatore del sync nella barra e le mail della lista (la più nuova in cima). */
  private data class Inbox(val syncing: Boolean, val mails: List<Int>)

  /**
   * Come in Mail i dati arrivano da un flusso letto col ciclo di vita: una scheda nascosta non lo legge, e quello che è
   * successo intanto compare **pochi fotogrammi dopo il ritorno**, mentre la barra si sta ancora posando.
   */
  private val inbox = MutableStateFlow(Inbox(false, (60 downTo 1).toList()))

  private val items = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum),
    FluidTabItem("spenta", "Spenta", FluidIcons.Archive),
  )

  private lateinit var shaders: CV05GroupShaders

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    shaders = CV05GroupShaders()
  }

  @After fun stop() {
    window.close()
    shaders.close()
    GlassStateDump.activateForTesting(false)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  // --- La scena: il guscio di Mail ----------------------------------------------------------------------------------------

  @Composable private fun Avatar() = Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0xFFCACAD8)))

  private val accounts: () -> List<FluidContextAction> = { listOf(FluidContextAction("Tutti gli account") {}, FluidContextAction("Uno") {}) }

  @Composable private fun Posta() {
    val state by inbox.collectAsStateWithLifecycle()
    val (syncing, mails) = state
    val list = rememberLazyListState()
    FluidListDetailScaffold(
      ambient = null,
      showDetail = false,
      sizes = remember { FluidListDetailSizes(listMin = 320.dp).withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = 112.dp) },
      list = { _ ->
        FluidScreen(
          title = "Posta in arrivo",
          listState = list,
          search = FluidSearchSpec.search(
            query = "", onQueryChange = {}, prompt = FieldPrompt, placement = FluidSearchPlacement.TopBar,
            behavior = FluidSearchBehavior.AlwaysVisible, active = false, onActiveChange = {},
          ),
          toolbar = {
            title(menu = accounts)
            button("cartelle", FluidIcons.Menu, "Cartelle", {}, placement = FluidToolbarPlacement.Navigation)
            if (syncing) sync(SyncStatus(SyncState.SYNCING))
            item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing) { Avatar() }
          },
          // Lo scorrimento veloce di Mail: a riposo la sua maniglia è un livello con opacità zero, 12 dp più a destra, che
          // segue la misura della lista. È lui che lasciava la sua opacità alla lastra e il suo posto al titolo.
          overlay = { backdrop ->
            FluidFastScroller(list, label = { "dicembre" }, backdrop = backdrop,
              modifier = Modifier.align(Alignment.CenterEnd).padding(top = 120.dp, bottom = 96.dp))
          },
        ) {
          items(mails.size, key = { mails[it] }) { Box(Modifier.fillMaxWidth().height(96.dp).background(Color(0xFFDDE4F4))) }
        }
      },
      detail = { FluidDetailPlaceholder("Nessuna mail aperta") },
    )
  }

  @Composable private fun Chat() = FluidScreen(title = "Chat", toolbar = {
    search(FluidSearchSpec.search(query = "", onQueryChange = {}, prompt = "Cerca in Chat", placement = FluidSearchPlacement.TopBar,
      behavior = FluidSearchBehavior.CollapseToButton, active = false, onActiveChange = {}))
    button("nuova", FluidIcons.Add, "Nuova chat", {})
    item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing) { Avatar() }
  }) { rows() }

  /** Una zona senza ricerca, o con la ricerca spenta che a riposo non si vede (`zoneSearch(null)` di Mail). */
  @Composable private fun Plain(name: String, off: Boolean) = FluidScreen(title = name, toolbar = {
    if (off) search(FluidSearchSpec(query = "", onQueryChange = {}, placement = FluidSearchPlacement.TopBar, showsAtRest = false))
    item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing) { Avatar() }
  }) { rows() }

  private fun androidx.compose.foundation.lazy.LazyListScope.rows() {
    items(30) { Box(Modifier.fillMaxWidth().height(96.dp).background(Color(0xFFDDE4F4))) }
  }

  private fun show(reduced: Boolean = false, dump: Boolean = false) {
    if (dump) GlassStateDump.activateForTesting(true)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      window.view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides FluidGlassModel.Liquid,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reduced) 0f else 1f),
        ) {
          FluidPageHost(stack = listOf("zone"), onBack = {}, modifier = Modifier.fillMaxSize()) {
            FluidAdaptiveNavigation(items, zone, { zone = it.route }, modifier = Modifier.fillMaxSize(),
              options = remember { FluidAdaptiveNavigationOptions() }) {
              FluidTabPages(selected = zone, modifier = Modifier.fillMaxSize()) {
                when (it) {
                  "posta" -> Posta()
                  "chat" -> Chat()
                  "spenta" -> Plain("Spenta", off = true)
                  else -> Plain("Raccolte", off = false)
                }
              }
            }
          }
        }
      }
    }
    steps(40)
    for (name in listOf("raccolte", "chat", "spenta", "posta")) { zone = name; steps(40) }
    learn()
  }

  private fun steps(count: Int) = repeat(count) { window.step() }

  // --- I pixel --------------------------------------------------------------------------------------------------------------

  private val density get() = compose.activity.resources.displayMetrics.density

  /** Il centro di un comando della barra (il più alto con quel nome), o null. */
  private fun center(label: String): Rect? = (
    compose.onAllNodes(hasContentDescription(label), useUnmergedTree = true).fetchSemanticsNodes() +
      compose.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes()
    ).map { it.boundsInRoot }.filter { it.width > 0f && it.top < 90 * density }.minByOrNull { it.top }

  private fun luma(pixel: Int) = (AndroidColor.red(pixel) + 2 * AndroidColor.green(pixel) + AndroidColor.blue(pixel)) / 4

  /**
   * Il contrasto del bordo della lastra sotto il centro [x]: la differenza fra il più chiaro e il più scuro in una fascia di
   * 10 dp a cavallo del bordo (la lastra è alta 46 dp, 52 il campo: la fascia prende tutti e due). Sopra no: qui la barra di
   * stato è alta zero e il campo tocca il bordo della finestra.
   */
  private fun rim(image: Bitmap, x: Float, y: Float): Int {
    var low = 255
    var high = 0
    for (step in (20 * density).toInt()..(30 * density).toInt()) {
      val value = luma(image.getPixel(x.toInt().coerceIn(0, image.width - 1), (y + step).toInt().coerceIn(0, image.height - 1)))
      low = minOf(low, value)
      high = maxOf(high, value)
    }
    return high - low
  }

  private class Look(val rims: Map<String, Int>, val band: Bitmap) {
    override fun toString() = rims.entries.joinToString(" ") { "${it.key}=${it.value}" }
  }

  /** Dove si guarda, imparato a riposo: i comandi della Posta e quelli delle altre zone. */
  private val places = mutableMapOf<String, Pair<Float, Float>>()
  private lateinit var rest: Look

  private fun look(names: Collection<String> = PostaKeys): Look {
    val image = window.image()
    val band = Bitmap.createBitmap(image, 0, 0, image.width, (150 * density).toInt())
    val rims = names.associateWith { name -> places[name]?.let { (x, y) -> rim(image, x, y) } ?: -1 }
    image.recycle()
    return Look(rims, band)
  }

  private fun learn() {
    val row = center("Cartelle") ?: error("la barra della Posta non ha il tasto delle cartelle")
    val account = center("Account") ?: error("la barra della Posta non ha l'avatar")
    places["cartelle"] = row.center.x to row.center.y
    // Il campo sta fra i due: si guarda al centro, dove non c'è il contenuto di nessuno.
    places["campo"] = (row.center.x + account.center.x) / 2f to row.center.y
    rest = look()
    log.appendLine("a riposo $rest posti=$places")
    save("riposo", rest.band)
    assertTrue("a riposo la barra della Posta ha il suo vetro: $rest", PostaKeys.all { rest.rims.getValue(it) >= 10 })
  }

  private fun dark(look: Look) = look.rims.filter { (name, value) -> value < rest.rims.getValue(name) * 0.5f }.keys

  private val log = StringBuilder()
  private val wrong = mutableListOf<String>()
  private val early = mutableListOf<String>()
  /** I fotogrammi in cui nella fascia della barra non c'è niente, nemmeno il titolo e la prima riga: solo il fondo della pagina. */
  private val empty = mutableListOf<String>()

  private fun save(name: String, band: Bitmap) =
    FileOutputStream(File(out, "$name.png")).use { band.compress(Bitmap.CompressFormat.PNG, 100, it) }

  /** Un colore solo in tutta la fascia: è sparita la pagina, non il vetro. */
  private fun isEmpty(band: Bitmap): Boolean {
    val ground = band.getPixel(4, 4)
    for (y in 0 until band.height step 7) for (x in 0 until band.width step 7) if (band.getPixel(x, y) != ground) return false
    return true
  }

  private fun strip(name: String, looks: List<Look>) {
    val each = looks.first().band.height + 6
    val sheet = Bitmap.createBitmap(looks.first().band.width, each * looks.size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    canvas.drawColor(AndroidColor.BLACK)
    looks.forEachIndexed { i, look -> canvas.drawBitmap(look.band, 0f, (i * each).toFloat(), null) }
    save(name, sheet)
  }

  // --- I passaggi -----------------------------------------------------------------------------------------------------------

  /**
   * Un giro: dalla Posta a [from], quello che succede alla Posta mentre è nascosta, e il ritorno.
   *
   * @param syncOn a quale fotogramma della permanenza entra l'indicatore del sync (negativo: non entra)
   * @param syncOff dopo quanti fotogrammi esce; oltre la permanenza, esce a Posta già in vista
   * @param mail se con l'uscita del sync arriva anche una riga nuova in cima alla lista
   */
  private data class Trip(val from: String, val stay: Int, val syncOn: Int = -1, val syncOff: Int = 0, val mail: Boolean = false) {
    override fun toString() = "$from-$stay" + (if (syncOn >= 0) "-sync$syncOn+$syncOff" else "") + if (mail) "-mail" else ""
  }

  private fun run(name: String, trip: Trip, frames: Int = 5) {
    zone = trip.from
    var clock = 0
    fun tick(count: Int, each: () -> Unit = {}) = repeat(count) {
      if (trip.syncOn >= 0 && clock == trip.syncOn) inbox.update { it.copy(syncing = true) }
      if (clock == trip.syncOn.coerceAtLeast(0) + trip.syncOff) {
        inbox.update { Inbox(false, if (trip.mail) listOf(it.mails.first() + 1) + it.mails else it.mails) }
      }
      window.step()
      clock++
      each()
    }
    tick(trip.stay)
    zone = "posta"
    val looks = mutableListOf<Look>()
    // I primi fotogrammi si guardano uno a uno; poi la barra ferma, molto dopo.
    tick(frames) { looks += look() }
    tick(40)
    val still = look()
    looks += still
    val off = dark(still)
    log.appendLine("$name $trip: primi ${looks.dropLast(1).joinToString(" | ")} · ferma $still${if (off.isEmpty()) "" else "  SPENTO $off"}")
    // Il primo fotogramma è ancora la zona di prima (la consegna).
    looks.dropLast(1).forEachIndexed { i, look -> if (i > 0) dark(look).let { if (it.isNotEmpty()) early += "$name $trip f${i + 1}: $it ($look)" } }
    val gone = looks.withIndex().filter { isEmpty(it.value.band) }.map { if (it.index < frames) "f${it.index + 1}" else "ferma" }
    if (gone.isNotEmpty()) empty += "$name $trip: pagina vuota in $gone"
    // Anche un fotogramma solo senza nessun bordo si guarda: può essere la pagina vuota o la zona di prima rimasta a vista.
    val bare = looks.drop(1).any { look -> look.rims.values.all { it == 0 } }
    if (off.isNotEmpty()) wrong += "$name $trip: senza vetro $off ($still, a riposo $rest)"
    if (off.isNotEmpty() || gone.isNotEmpty() || bare) {
      strip("$name-$trip", looks)
    } else looks.forEach { it.band.recycle() }
  }

  private fun done(name: String) {
    val text = "$log\nSENZA VETRO DA FERMA ${wrong.size}\n${wrong.joinToString("\n")}\n" +
      "NEI PRIMI FOTOGRAMMI ${early.size}\n${early.joinToString("\n")}\nPAGINA VUOTA ${empty.size}\n${empty.joinToString("\n")}\n"
    File(out, "$name.txt").writeText(text)
    println("M-216 $name\n$text")
    assertEquals("$name: la barra ferma è senza vetro ${wrong.size} volte\n${wrong.joinToString("\n")}", 0, wrong.size)
    assertEquals("$name: la pagina è sparita ${empty.size} volte\n${empty.joinToString("\n")}", 0, empty.size)
  }

  /**
   * La ricetta di Mail, coi tempi diversi: la mail arriva mentre si è altrove, col ritorno, subito dopo. Senza la correzione
   * cadono le prime cinque (il giro intero, 18 tempi, il 24/12: sei cadute); l'ultima, senza novità, no.
   */
  private fun recipe(from: String) = listOf(
    Trip(from, 30, syncOff = 15, mail = true),
    Trip(from, 30, syncOn = 4, syncOff = 14, mail = true),
    Trip(from, 30, syncOn = 8, syncOff = 22, mail = true),
    Trip(from, 30, syncOn = 8, syncOff = 24, mail = true),
    Trip(from, 30, syncOn = 8, syncOff = 24),
    Trip(from, 30, syncOn = 8, syncOff = 37, mail = true),
    Trip(from, 30),
  )

  /** Due tempi soli, per le zone e i modi che non sono quelli della segnalazione. */
  private fun shortRecipe(from: String) = recipe(from).take(2)

  @Test fun `una mail arriva mentre si guarda la Chat, al ritorno la barra ha il suo vetro`() {
    show()
    recipe("chat").forEach { run("chat", it) }
    done("chat")
  }

  @Test fun `una mail arriva mentre si guardano le Raccolte, al ritorno la barra ha il suo vetro`() {
    show()
    for (from in listOf("raccolte", "spenta")) shortRecipe(from).forEach { run(from, it) }
    done("raccolte")
  }

  @Test fun `una mail arriva mentre si guarda un'altra zona, col movimento ridotto`() {
    show(reduced = true)
    for (from in listOf("chat", "raccolte")) shortRecipe(from).forEach { run("ridotto", it) }
    done("ridotto")
  }

  /** Giri senza novità, lenti e rapidi: la Posta lasciata e ripresa dopo pochi fotogrammi, anche a metà di un passaggio. */
  @Test fun `giri fra le zone senza novità`() {
    show()
    for (from in listOf("chat", "raccolte", "spenta")) for (stay in listOf(5, 1)) run("giri", Trip(from, stay))
    for (gap in listOf(1, 3)) {
      for (step in listOf("raccolte", "chat", "spenta", "chat", "raccolte")) { zone = step; steps(gap) }
      run("fila$gap", Trip("chat", gap))
    }
    done("giri")
  }

  @Test fun `giri fra le zone senza novità, col movimento ridotto`() {
    show(reduced = true)
    for (from in listOf("chat", "raccolte", "spenta")) for (stay in listOf(5, 1)) run("giri-ridotto", Trip(from, stay))
    done("giri-ridotto")
  }

  // --- M-217: il titolo grande --------------------------------------------------------------------------------------------

  /** Una zona da ferma: da dove a dove va l'inchiostro del titolo grande, e il bordo della lastra dei suoi comandi. */
  private data class Still(val title: IntRange, val rims: Map<String, Int>)

  private val commands = mapOf("posta" to listOf("Cartelle"), "chat" to listOf("Nuova chat"),
    "raccolte" to listOf("Account"), "spenta" to listOf("Account"))

  private fun still(): Still {
    val image = window.image()
    val y = places.getValue("cartelle").second
    var left = image.width
    var right = -1
    // Il titolo grande sta fra la riga dei tasti e la prima riga della lista.
    for (row in (y + 28 * density).toInt()..(y + 70 * density).toInt()) for (x in 0 until image.width * 3 / 4) {
      if (luma(image.getPixel(x, row)) < 90) { left = minOf(left, x); right = maxOf(right, x) }
    }
    val rims = commands.getValue(zone).associateWith { name -> center(name)?.let { rim(image, it.center.x, y) } ?: -1 }
    val band = Bitmap.createBitmap(image, 0, 0, image.width, (150 * density).toInt())
    image.recycle()
    return Still(left..right, rims).also { last = band }
  }

  private var last: Bitmap? = null

  /**
   * M-217 di Pampa Mail · Dalla seconda visita di una zona il titolo grande sta dov'era alla prima, e i comandi hanno la loro
   * lastra. Sulla R39.2, col movimento ridotto, «Chat» restava 32 px più a destra.
   */
  private fun titles(name: String, reduced: Boolean) {
    show(reduced)
    val first = mutableMapOf<String, Still>()
    val away = mutableListOf<String>()
    val route = listOf("chat", "raccolte", "posta", "chat", "posta", "chat", "raccolte", "chat", "spenta", "posta", "raccolte", "posta", "chat")
    route.forEachIndexed { i, next ->
      // Una mail nuova a metà strada, come arriva davvero: con la Posta in vista e con la Posta nascosta.
      if (i % 3 == 2) inbox.update { it.copy(mails = listOf(it.mails.first() + 1) + it.mails) }
      zone = next
      steps(30)
      val now = still()
      log.appendLine("$name $i $next: $now")
      val then = first.getOrPut(next) { now }
      val moved = kotlin.math.abs(now.title.first - then.title.first) > 2 || kotlin.math.abs(now.title.last - then.title.last) > 2
      val dark = now.rims.filter { (label, value) -> value < maxOf(10f, then.rims.getValue(label) * 0.5f) }.keys
      if (moved || dark.isNotEmpty() || now.title.isEmpty()) {
        away += "$name $i $next: titolo ${now.title} (prima ${then.title}), senza vetro $dark"
        last?.let { save("$name-$i-$next", it) }
      }
      last?.recycle()
    }
    File(out, "$name.txt").writeText("$log\nSBAGLIATI ${away.size}\n${away.joinToString("\n")}\n")
    println("M-217 $name\n$log")
    assertEquals("$name: titolo fuori posto o tasti senza vetro\n${away.joinToString("\n")}", 0, away.size)
  }

  @Test fun `il titolo grande resta al suo posto a ogni visita`() = titles("titolo", reduced = false)

  @Test fun `il titolo grande resta al suo posto a ogni visita, col movimento ridotto`() = titles("titolo-ridotto", reduced = true)

  /**
   * Chi porta il difetto: quando la barra è senza vetro si prova a ridisegnare i vetri (`vetri`) e poi a riscrivere le sole
   * proprietà del livello che posa ogni lastra (`posa-proprieta`), con le stesse prove che si danno sul dispositivo.
   */
  @Test fun `quale prova riaccende il vetro`() {
    show(dump = true)
    shortRecipe("chat").forEach { trip ->
      val before = wrong.size
      run("prova", trip)
      if (wrong.size > before) for (action in listOf("vetri", "posa-proprieta")) {
        val lines = GlassStateDump.perform(action)
        steps(4)
        val now = look()
        log.appendLine("   dopo $lines: $now ${if (dark(now).isEmpty()) "ACCESO" else "spento ${dark(now)}"}")
      }
    }
    done("prova")
  }

  private companion object {
    const val FieldPrompt = "Cerca nella posta"

    /**
     * I comandi guardati nella Posta. L'avatar no: ☰, campo e avatar sono una lastra sola, e il compilatore del banco accetta
     * il programma dei gruppi solo con meno pezzi ([CV05GroupShaders]): il terzo qui non si vede nemmeno a riposo (lo stesso
     * nelle strisce di `M201BarNeverEmptyTest`). Sul dispositivo si accende e si spegne con gli altri due.
     */
    val PostaKeys = listOf("cartelle", "campo")
  }
}
