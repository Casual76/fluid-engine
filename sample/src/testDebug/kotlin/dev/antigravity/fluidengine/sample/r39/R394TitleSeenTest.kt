@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.node.LayoutNode
import androidx.compose.ui.node.NodeCoordinator
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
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
import dev.antigravity.fluidengine.sample.R391Window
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
 * del titolo rieseguiti a ogni fotogramma, com'è, e di nuovo rieseguiti dove i livelli erano diversi, per confrontare le immagini.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi", application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class, R391Optics::class])
class R394TitleSeenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val window by lazy { R391Window(compose) }
  private var turn by mutableIntStateOf(0)
  private lateinit var titles: List<String>
  private lateinit var out: File
  private lateinit var list: LazyListState

  /** Che cosa fa un giro coi suoi fotogrammi: il nome del fotogramma e i livelli del titolo in quel momento. */
  private var each: (String) -> Unit = {}

  @After fun stop() = window.close()

  private fun layerOf(owned: Any): GraphicsLayer? =
    generateSequence<Class<*>>(owned.javaClass) { it.superclass }.flatMap { it.declaredFields.asSequence() }
      .firstOrNull { it.name == "graphicsLayer" }?.apply { isAccessible = true }?.get(owned) as? GraphicsLayer

  /**
   * Ogni copia dei titoli: l'opacità di tutta la catena e lo spostamento dei suoi soli livelli (quello della pagina che passa dipende
   * dal momento). Con [heal] ogni blocco si riesegue prima, a scritture già applicate: quello che esce è il valore giusto.
   */
  private fun titleLayers(heal: Boolean): Map<String, FloatArray> {
    val seen = LinkedHashMap<String, FloatArray>()
    for (title in titles) compose.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes().forEachIndexed { i, copy ->
      var alpha = 1f
      var x = 0f
      var y = 0f
      var node: LayoutNode? = copy.layoutNode
      while (node != null) {
        var part: NodeCoordinator? = node.outerCoordinator
        while (part != null) {
          part.layer?.let(::layerOf)?.let { layer ->
            if (heal) Update.invoke(part, false)
            alpha *= layer.alpha
            if (node === copy.layoutNode) { x += layer.translationX; y += layer.translationY }
          }
          if (part === node!!.innerCoordinator) break
          part = part.wrapped
        }
        node = node!!.parent
      }
      seen["$title#$i"] = floatArrayOf(alpha, x, y)
    }
    return seen
  }

  private fun shot(): Bitmap {
    val decor = compose.activity.window.decorView
    repeat(5) {
      val node = RenderNode("R394")
      node.setPosition(0, 0, decor.width, decor.height)
      val canvas = node.beginRecording()
      try { decor.draw(canvas) } finally { node.endRecording() }
      val hardware = Render.invoke(null, node, decor.width, decor.height) as Bitmap
      val image = hardware.copy(Bitmap.Config.ARGB_8888, false)!!
      hardware.recycle()
      if (AndroidColor.alpha(image.getPixel(4, image.height / 2)) == 255) return image
    }
    error("cinque catture vuote di fila")
  }

  private fun save(name: String, image: Bitmap) = File(out, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }

  private fun differing(a: Bitmap, b: Bitmap): Int {
    val p = IntArray(a.width * a.height); val q = IntArray(p.size)
    a.getPixels(p, 0, a.width, 0, 0, a.width, a.height); b.getPixels(q, 0, a.width, 0, 0, a.width, a.height)
    return p.indices.count {
      abs(AndroidColor.red(p[it]) - AndroidColor.red(q[it])) + abs(AndroidColor.green(p[it]) - AndroidColor.green(q[it])) +
        abs(AndroidColor.blue(p[it]) - AndroidColor.blue(q[it])) > 60
    }
  }

  private fun frames(name: String, count: Int, before: (Int) -> Unit = {}) = repeat(count) {
    compose.runOnUiThread { before(it) }
    window.step()
    each("$name-${it.toString().padStart(2, '0')}")
  }

  private fun compare(label: String, names: List<String>, road: () -> Unit, content: @Composable () -> Unit) {
    titles = names
    out = File("build/r394-visto/$label").apply { deleteRecursively(); mkdirs() }
    compose.mainClock.autoAdvance = false
    compose.setContent {
      window.view = LocalView.current
      key(turn) { content() }
    }
    fun go(action: (String) -> Unit) { each = {}; repeat(75) { window.step() }; each = action; road(); each = {}; turn++; repeat(5) { window.step() } }

    val right = LinkedHashMap<String, Map<String, FloatArray>>()
    go { Snapshot.sendApplyNotifications(); right[it] = titleLayers(heal = true) }
    val suspects = LinkedHashMap<String, String>()
    go { name ->
      val now = titleLayers(heal = false)
      val then = right.getValue(name)
      val off = now.filter { (copy, v) -> then[copy]?.let { w -> abs(v[0] - w[0]) > .02f || abs(v[1] - w[1]) > Moving || abs(v[2] - w[2]) > Moving } ?: false }
      if (off.isNotEmpty()) {
        suspects[name] = off.entries.joinToString { (copy, v) -> "$copy è ${v.toList()}, giusto ${then.getValue(copy).toList()}" }
        save("$name-ora.png", shot())
      }
    }
    go { name ->
      Snapshot.sendApplyNotifications()
      titleLayers(heal = true)
      if (name in suspects) save("$name-giusto.png", shot())
    }
    var visible = 0
    for ((name, what) in suspects) {
      val now = BitmapFactory.decodeFile(File(out, "$name-ora.png").path)
      val then = BitmapFactory.decodeFile(File(out, "$name-giusto.png").path)
      val n = differing(now, then)
      if (n > 40) visible++
      if (n <= 40 || visible > 3 && name != suspects.keys.last()) { File(out, "$name-ora.png").delete(); File(out, "$name-giusto.png").delete() }
      println("VISTO $label $name: $n pixel | $what")
    }
    println("VISTO $label TOTALE: ${right.size} fotogrammi, livelli sbagliati in ${suspects.size}, a schermo in $visible")
    assertTrue("$label: il titolo si vede sbagliato in $visible fotogrammi su ${right.size}", visible == 0)
  }

  private fun back() = compose.activity.onBackPressedDispatcher.onBackPressed()

  /** Avanti di due pagine, indietro col tasto, avanti di nuovo, indietro col gesto (anche annullato), e un cambio di scheda. */
  private fun pages(label: String, font: Float, still: Boolean, scrolled: Float = 0f) = compare(label, ToolbarHostPage.entries.map { it.title }, {
    fun tap(tag: String) = compose.onAllNodesWithTag(tag).let { rows -> rows[rows.fetchSemanticsNodes().lastIndex] }.performClick()
    fun lower() {
      if (scrolled != 0f) compose.onAllNodes(hasScrollAction()).let { all -> all[all.fetchSemanticsNodes().lastIndex] }
        .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, scrolled) }
      repeat(20) { window.step() }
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
          bottomInset = 0.dp, onBack = {}, hostState = rememberFluidPageHostState())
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
    /** In px: sotto, è lo stesso movimento preso un istante prima o dopo (il cambio di scheda segue il tempo, non i fotogrammi). */
    const val Moving = 8f
    const val Tablet = "it-w1205dp-h753dp-land-hdpi"
    val Update = NodeCoordinator::class.java.declaredMethods.single { it.name == "updateLayerParameters" && it.parameterCount == 1 }.apply { isAccessible = true }
    val Render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java,
      Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
  }
}
