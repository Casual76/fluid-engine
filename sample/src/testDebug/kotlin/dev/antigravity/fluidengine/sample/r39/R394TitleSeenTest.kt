@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.LayoutNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R391Optics
import dev.antigravity.fluidengine.sample.toolbar.ToolbarHostPage
import dev.antigravity.fluidengine.sample.toolbar.ToolbarPagesContent
import dev.antigravity.fluidengine.sample.toolbar.ToolbarPagesLaunch
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.FluidPageMove
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * E-155, seguito: il titolo agganciato come lo vede la persona. In una colonna stretta il titolo è troncato, quindi non si trasforma: la
 * copia della barra compare quando quella della lista è uscita, e deve seguire lo scorrimento. La stessa strada tre volte: coi livelli
 * del titolo rieseguiti a ogni fotogramma, com'è, e se i livelli sono diversi ancora rieseguiti, per confrontare le immagini.
 * Livelli e immagini si leggono appena la finestra è registrata: quello che lo schermo riceve ([R394Screen]).
 *
 * È un confronto del codice con se stesso: trova gli aggiornamenti persi, non un titolo che manca sempre. Quello lo prova
 * [R394TitleInkTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi", application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class, R391Optics::class])
class R394TitleSeenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val screen by lazy { R394Screen(compose) }
  private var turn by mutableIntStateOf(0)
  private lateinit var titles: List<String>
  private lateinit var out: File
  private lateinit var list: LazyListState
  private var host: FluidPageHostState? = null
  private var steadied = false

  /** Che cosa fa un giro coi suoi fotogrammi: il nome del fotogramma e i livelli del titolo in quel momento. */
  private var each: (String) -> Unit = {}
  private var prepare: () -> Unit = {}

  @After fun stop() {
    host = null
    screen.close()
  }

  /** Le copie dei titoli, col loro posto: nella lista o nella barra. */
  private fun copies(): List<Pair<String, LayoutNode>> = titles.flatMap { title ->
    compose.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes().map { copy ->
      val inList = generateSequence(copy.layoutNode as LayoutNode?) { it.parent }.any { it.semanticsConfiguration?.contains(SemanticsProperties.VerticalScrollAxisRange) == true }
      "$title ${if (inList) "nella lista" else "nella barra"}" to copy.layoutNode
    }
  }

  /**
   * Ogni copia dei titoli: l'opacità di tutta la catena e lo spostamento dei suoi soli livelli (quello della pagina che passa non è suo).
   * Due pagine in viaggio possono avere lo stesso titolo nello stesso ruolo: la seconda si conta a parte.
   */
  private fun titleLayers(): Map<String, FloatArray> {
    val seen = LinkedHashMap<String, FloatArray>()
    for ((name, node) in copies()) {
      val layers = R394Screen.layersAbove(node)
      val own = layers.filter { it.first === node }.map { it.second }
      seen[if (name in seen) "$name, seconda" else name] = floatArrayOf(layers.fold(1f) { all, it -> all * it.second.alpha },
        own.sumOf { it.translationX.toDouble() }.toFloat(), own.sumOf { it.translationY.toDouble() }.toFloat())
    }
    return seen
  }

  /** Prima del disegno ogni livello dei titoli riesegue il suo blocco, a scritture già applicate: così si vede il valore giusto. */
  private fun heal() {
    Snapshot.sendApplyNotifications()
    copies().forEach { (_, node) -> R394Screen.refreshLayersAbove(node) }
  }

  private fun save(name: String, image: Bitmap) = File(out, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }

  /** Dove stanno adesso le copie dei titoli nella finestra, trasformazioni comprese, con un pixel di margine per lo sfumato. */
  private fun boxes(): List<Rect> = titles.flatMap { title ->
    compose.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInWindow }
  }.filter { it.width > 0f && it.height > 0f }.map { it.inflate(1f) }

  /** I pixel diversi fra due immagini, solo dentro [where]: quanti, e il riquadro che li contiene. Il resto della finestra non conta. */
  private fun differing(a: Bitmap, b: Bitmap, where: List<Rect>): Pair<Int, Rect> {
    var n = 0
    var spot = Rect.Zero
    for (y in 0 until a.height) for (x in 0 until a.width) {
      if (where.none { x >= it.left && x < it.right && y >= it.top && y < it.bottom }) continue
      val p = a.getPixel(x, y)
      val q = b.getPixel(x, y)
      if (abs(AndroidColor.red(p) - AndroidColor.red(q)) + abs(AndroidColor.green(p) - AndroidColor.green(q)) + abs(AndroidColor.blue(p) - AndroidColor.blue(q)) <= 60) continue
      val dot = Rect(x.toFloat(), y.toFloat(), x + 1f, y + 1f)
      spot = if (n++ == 0) dot else Rect(minOf(spot.left, dot.left), minOf(spot.top, dot.top), maxOf(spot.right, dot.right), maxOf(spot.bottom, dot.bottom))
    }
    return n to spot
  }

  /**
   * Il cambio di scheda conta il suo primo passo con l'orologio vero, dalla posa della pagina al fotogramma dopo: due corse uguali
   * restano sfasate dei millisecondi che il PC ci ha messo, e tutta la pagina con loro. Appena la pagina è posata l'orologio riparte
   * senza quell'istante, quindi le corse hanno gli stessi fotogrammi e il confronto non ha bisogno di tolleranze.
   */
  private fun steadyPeerClock() {
    val state = host ?: return
    if (state.kind != FluidPageMove.Peer) { steadied = false; return }
    if (steadied || state.peerTime != 0f || state.pendingPlacement != null) return
    compose.runOnUiThread { RunPeerClock.invoke(state, null) }
    steadied = true
  }

  private fun frames(name: String, count: Int, before: (Int) -> Unit = {}) = repeat(count) {
    compose.runOnUiThread { before(it) }
    screen.step(before = { prepare() }, look = { each("$name-${it.toString().padStart(2, '0')}") })
    steadyPeerClock()
  }

  private fun compare(label: String, names: List<String>, road: () -> Unit, content: @Composable () -> Unit) {
    titles = names
    out = File("build/r394-visto/$label").apply { deleteRecursively(); mkdirs() }
    compose.mainClock.autoAdvance = false
    compose.setContent {
      screen.view = LocalView.current
      key(turn) { content() }
    }
    fun go(before: () -> Unit = {}, action: (String) -> Unit) {
      repeat(75) { screen.step() }
      prepare = before
      each = action
      road()
      prepare = {}
      each = {}
      turn++
      repeat(5) { screen.step() }
    }

    val right = LinkedHashMap<String, Map<String, FloatArray>>()
    go(::heal) { right[it] = titleLayers() }
    assertTrue("$label: in ogni fotogramma c'è almeno una copia del titolo", right.values.all { it.isNotEmpty() })
    val suspects = LinkedHashMap<String, String>()
    val unpaired = ArrayList<String>()
    val places = HashMap<String, List<Rect>>()
    go { name ->
      val now = titleLayers()
      val then = right.getValue(name)
      if (now.keys != then.keys) unpaired += "$name: com'è ${now.keys}, giusto ${then.keys}"
      val off = now.filter { (copy, v) -> then[copy]?.let { w -> abs(v[0] - w[0]) > .02f || abs(v[1] - w[1]) > Rounding || abs(v[2] - w[2]) > Rounding } ?: false }
      if (off.isNotEmpty()) {
        suspects[name] = off.entries.joinToString { (copy, v) -> "$copy è ${v.toList()}, giusto ${then.getValue(copy).toList()}" }
        places[name] = boxes()
        screen.photo()?.let { save("$name-ora.png", it) }
      }
    }
    // Le foto giuste, solo dove servono.
    if (suspects.isNotEmpty()) go({ heal(); screen.view.invalidate() }) { name ->
      if (name in suspects) {
        places[name] = places.getValue(name) + boxes()
        screen.photo()?.let { save("$name-giusto.png", it) }
      }
    }
    var visible = 0
    val said = ArrayList<String>()
    for ((name, what) in suspects) {
      val now = File(out, "$name-ora.png").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
      val then = File(out, "$name-giusto.png").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
      // Senza una delle due foto (il banco non l'ha disegnata) valgono i livelli: si conta come visto.
      val (n, spot) = if (now != null && then != null) differing(now, then, places.getValue(name)) else Int.MAX_VALUE to Rect.Zero
      val line = "$name: $n pixel nel riquadro del titolo, in $spot | $what"
      if (n > 40) { visible++; said += line }
      if (n <= 40 || visible > 3 && name != suspects.keys.last()) { File(out, "$name-ora.png").delete(); File(out, "$name-giusto.png").delete() }
      println("VISTO $label $line")
    }
    println("VISTO $label TOTALE: ${right.size} fotogrammi, livelli sbagliati in ${suspects.size}, a schermo in $visible")
    assertTrue("$label: le copie del titolo sono le stesse: ${unpaired.take(3)}", unpaired.isEmpty())
    assertTrue("$label: il titolo si vede sbagliato in $visible fotogrammi su ${right.size}. I primi: ${said.take(3)}", visible == 0)
  }

  private fun back() = compose.activity.onBackPressedDispatcher.onBackPressed()

  /** Avanti di due pagine, indietro col tasto, avanti di nuovo, indietro col gesto (anche annullato), e un cambio di scheda. */
  private fun pages(label: String, font: Float, still: Boolean, scrolled: Float = 0f) = compare(label, ToolbarHostPage.entries.map { it.title }, {
    fun tap(tag: String) = compose.onAllNodesWithTag(tag).let { rows -> rows[rows.fetchSemanticsNodes().lastIndex] }.performClick()
    fun lower() {
      if (scrolled != 0f) compose.onAllNodes(hasScrollAction()).let { all -> all[all.fetchSemanticsNodes().lastIndex] }
        .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, scrolled) }
      repeat(20) { screen.step() }
    }
    lower(); tap("toolbar-pages-open"); frames("1-avanti", 60); lower()
    tap("toolbar-pages-open"); frames("2-avanti", 60)
    compose.runOnUiThread { back() }; frames("3-indietro-tasto", 60)
    val dispatcher = compose.activity.onBackPressedDispatcher
    fun event(progress: Float) = BackEventCompat(progress * 300f, 900f, progress, BackEventCompat.EDGE_LEFT)
    compose.runOnUiThread { dispatcher.dispatchOnBackStarted(event(0f)) }
    frames("4-gesto-annullato", 20) { dispatcher.dispatchOnBackProgressed(event(it / 20f)) }
    compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }; frames("5-dopo-annullo", 50)
    compose.runOnUiThread { dispatcher.dispatchOnBackStarted(event(0f)) }
    frames("6-gesto", 20) { dispatcher.dispatchOnBackProgressed(event(it / 20f)) }
    compose.runOnUiThread { back() }; frames("7-dopo-gesto", 60)
    tap("toolbar-pages-tab"); frames("8-scheda", 60)
    tap("toolbar-pages-tab"); frames("9-scheda-ritorno", 60)
  }) {
    FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font),
        LocalFluidMotionPolicy provides if (still) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current) {
        ToolbarPagesContent(ToolbarPagesLaunch.Request(ToolbarHostPage.Notes, 0L, follow = false, legacyOnly = false),
          bottomInset = 0.dp, onBack = {}, hostState = rememberFluidPageHostState().also { host = it })
      }
    }
  }

  /** Una pagina col campo sempre in alto, da sola o in un host: si scorre a passi o col dito, ogni tanto ci si ferma. */
  private fun scrolls(label: String, title: String, narrow: Boolean, step: Float, finger: Boolean = false, field: Boolean = true, hosted: Boolean = false) = compare(label, listOf(title), {
    if (finger) for (way in listOf(-1f, 1f)) repeat(3) { n ->
      val body = compose.onNode(hasScrollAction())
      body.performTouchInput { down(Offset(width / 2f, if (way < 0) height * .7f else height * .4f)) }
      repeat(10) { body.performTouchInput { moveBy(Offset(0f, way * step)) }; frames("dito$way-$n-$it", 1) }
      body.performTouchInput { up() }
      frames("dito$way-$n-dopo", 40)
    } else
    for (delta in listOf(step, -step)) for (part in 0..7) {
      frames("$delta-$part-scorre", 6) { list.dispatchRawDelta(delta) }
      frames("$delta-$part-ferma", 12)
    }
  }) {
    FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
      list = rememberLazyListState()
      Box(if (narrow) Modifier.width(360.dp).fillMaxHeight() else Modifier.fillMaxSize()) {
        val page = @Composable {
          FluidScreen(title = title, onBack = {}, listState = list, toolbar = {
            if (field) search(FluidSearchSpec.search("", {}, prompt = "Cerca nella posta", placement = FluidSearchPlacement.TopBar, behavior = FluidSearchBehavior.AlwaysVisible))
            item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {}
          }) { items(40) { Box(Modifier.fillMaxWidth().height(64.dp).background(Color(if (it % 2 == 0) 0xFFDDE4F4 else 0xFFEEF1FA))) } }
        }
        if (hosted) FluidPageHost(stack = listOf("pagina"), onBack = {}, modifier = Modifier.fillMaxSize()) { page() } else page()
      }
    }
  }

  // Senza la correzione cadono le cinque della lista stretta col campo: il titolo agganciato manca, anche da fermo.
  @Test @Config(qualifiers = Tablet) fun tabletStretta() = scrolls("tablet-stretta", "Posta in arrivo - Account personale", narrow = true, step = 5f)
  @Test @Config(qualifiers = Tablet) fun tabletStrettaVeloce() = scrolls("tablet-stretta-veloce", "Posta in arrivo", narrow = true, step = 12f)
  @Test @Config(qualifiers = Tablet) fun tabletStrettaColDito() = scrolls("tablet-stretta-dito", "Posta in arrivo", narrow = true, step = 8f, finger = true)
  @Test @Config(qualifiers = Tablet) fun tabletStrettaConHost() = scrolls("tablet-stretta-host", "Posta in arrivo - Account personale", narrow = true, step = 5f, hosted = true)
  @Test @Config(qualifiers = Tablet) fun tabletStrettaConHostColDito() = scrolls("tablet-stretta-host-dito", "Posta in arrivo", narrow = true, step = 8f, finger = true, hosted = true)
  // I casi vicini: erano già a posto e lo restano.
  @Test @Config(qualifiers = Tablet) fun tabletStrettaSenzaCampo() = scrolls("tablet-stretta-senza-campo", "Posta in arrivo", narrow = true, step = 8f, field = false)
  @Test @Config(qualifiers = Tablet) fun tabletIntero() = scrolls("tablet-intero", "Posta in arrivo", narrow = false, step = 8f)
  @Test @Config(qualifiers = "it-w700dp-h840dp-port-xhdpi") fun pieghevole() = scrolls("pieghevole", "Posta in arrivo", narrow = false, step = 8f)
  @Test @Config(qualifiers = "it-w891dp-h411dp-land-xhdpi") fun telefonoOrizzontale() = scrolls("telefono-orizzontale", "Posta in arrivo", narrow = false, step = 8f)
  @Test fun telefonoColDito() = scrolls("telefono-dito", "Posta in arrivo", narrow = false, step = 16f, finger = true)
  @Test fun telefonoSenzaCampo() = scrolls("telefono-senza-campo", "Posta in arrivo", narrow = false, step = 8f, field = false)
  @Test fun telefonoPagine() = pages("telefono-pagine", 1f, still = false)
  @Test fun telefonoPagineRidotto() = pages("telefono-pagine-ridotto", 1f, still = true)
  @Test fun telefonoPagineScorse() = pages("telefono-pagine-scorse", 1f, still = false, scrolled = 40f)
  @Test fun telefonoPagineTestoGrande() = pages("telefono-pagine-testo-grande", 1.5f, still = false, scrolled = 60f)
  @Test @Config(qualifiers = Tablet) fun tabletPagineScorse() = pages("tablet-pagine-scorse", 1f, still = false, scrolled = 60f)

  private companion object {
    /** In px, l'arrotondamento della posa. */
    const val Rounding = 1.5f
    val RunPeerClock = FluidPageHostState::class.java.declaredMethods.single { it.name == "runPeerClock" }.apply { isAccessible = true }
    const val Tablet = "it-w1205dp-h753dp-land-hdpi"
  }
}
