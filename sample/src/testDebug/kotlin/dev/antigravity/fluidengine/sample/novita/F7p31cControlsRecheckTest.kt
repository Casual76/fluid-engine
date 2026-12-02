package dev.antigravity.fluidengine.sample.novita

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.collection.MutableObjectList
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.AccessibilityAction
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.Gallery
import dev.antigravity.fluidengine.sample.GalleryEntry
import dev.antigravity.fluidengine.sample.GalleryNav
import dev.antigravity.fluidengine.sample.GalleryTools
import dev.antigravity.fluidengine.sample.RouteControls
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidBeforeAfter
import dev.antigravity.fluidengine.ui.fluid.FluidRangeSlider
import dev.antigravity.fluidengine.ui.fluid.FluidSettledSemanticsDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidSlider
import dev.antigravity.fluidengine.ui.fluid.FluidSwitch
import dev.antigravity.fluidengine.ui.fluid.rememberFluidBeforeAfterState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Collections
import java.util.IdentityHashMap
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
import org.robolectric.shadows.ShadowTrace

/**
 * F7.31c · Il cursore della scheda «Controlli» senza ricontrolli.
 *
 * Sul Tab S9, con un servizio di accessibilità acceso («Collegamento a Windows»), trascinare il cursore «Salgono nel
 * vetro» faceva ricontrollare la pagina circa 250 volte per gesto: `checkForSemanticsChanges` ogni ~16 ms, non ogni
 * 100 ms. Quella è la strada dell'**invalidazione della semantica** (`Owner.onSemanticsChange`), che posta un ricontrollo
 * subito, a ogni volta; quella del layout che cambia (F7.31) aspetta 100 ms.
 *
 * Qui la stessa scheda della galleria, con lo stesso gesto (avanti e indietro, 2 × 2 s, a passi di 16 ms): si contano i
 * ricontrolli (le sezioni di traccia `checkForSemanticsChanges` di Compose, come sul tablet) e, per ogni invalidazione
 * della semantica in **ogni finestra** (popup e lenti comprese), il nodo, i suoi modificatori e se quello che TalkBack
 * sente è cambiato davvero. Poi gli altri controlli col dito di F7.24, uno per uno.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w753dp-h1205dp-xhdpi")
class F7p31cControlsRecheckTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before
  fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidSettledSemanticsDiagnostics.resetForTesting()
    // Un servizio di accessibilita' acceso, prima di setContent (come in F7p31GlassHandlesTest).
    val shadow = shadowOf(manager())
    shadow.setEnabled(true)
    shadow.setTouchExplorationEnabled(true)
    shadow.setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
    compose.mainClock.autoAdvance = false
    ShadowTrace.reset()
  }

  @After
  fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidSettledSemanticsDiagnostics.resetForTesting()
    ShadowTrace.reset()
  }

  private fun manager(): AccessibilityManager =
    ApplicationProvider.getApplicationContext<Context>().getSystemService(AccessibilityManager::class.java)

  private fun events(): Int =
    shadowOf(manager()).sentAccessibilityEvents.count { it.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED }

  // ---- Chi invalida la semantica, in ogni finestra ---------------------------------------------------------------

  /** Un'invalidazione della semantica: il fotogramma, la finestra, il nodo, e se quello che TalkBack sente è cambiato. */
  private data class Invalidation(val frame: Int, val window: String, val node: String, val changed: Boolean, val diff: String)

  private val hooked: MutableSet<SemanticsOwner> = Collections.newSetFromMap(IdentityHashMap())
  private val invalidations = ArrayList<Invalidation>()
  private var frame = 0
  private var checks = 0

  /** Tutte le finestre dell'app (WindowManagerGlobal) e, in ognuna, ogni radice di Compose. */
  private fun hookWindows() {
    val global = Class.forName("android.view.WindowManagerGlobal")
    val instance = global.getMethod("getInstance").invoke(null)
    val field = global.getDeclaredField("mViews").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    val roots = ArrayList(field.get(instance) as List<View>)
    roots.forEachIndexed { i, root ->
      visit(root) { v -> if (v is RootForTest) hook(v.semanticsOwner, "finestra $i") }
    }
  }

  private fun visit(v: View, each: (View) -> Unit) {
    each(v)
    if (v is ViewGroup) for (i in 0 until v.childCount) visit(v.getChildAt(i), each)
  }

  // `SemanticsListener` e `SemanticsInfo` sono interni per Kotlin (pubblici nel bytecode): per riflessione, come la lista.
  private val listenerClass = Class.forName("androidx.compose.ui.semantics.SemanticsListener")
  private val configGetter = Class.forName("androidx.compose.ui.semantics.SemanticsInfo").getMethod("getSemanticsConfiguration")

  private fun configOf(info: Any): SemanticsConfiguration? = configGetter.invoke(info) as SemanticsConfiguration?

  private fun hook(owner: SemanticsOwner, window: String) {
    if (!hooked.add(owner)) return
    @Suppress("UNCHECKED_CAST")
    val listeners = SemanticsOwner::class.java.getMethod("getListeners\$ui").invoke(owner) as MutableObjectList<Any>
    val listener = java.lang.reflect.Proxy.newProxyInstance(listenerClass.classLoader, arrayOf(listenerClass)) { self, method, args ->
      when (method.name) {
        "onSemanticsChanged" -> {
          val info = args!![0]!!
          val before = (args[1] as SemanticsConfiguration?)?.let(::heard).orEmpty()
          val after = configOf(info)?.let(::heard).orEmpty()
          val diff = (after - before.toSet()).joinToString { "${it.first}=${it.second}" }
          invalidations += Invalidation(frame, window, describe(info as LayoutInfo), before != after, diff)
          null
        }
        "equals" -> self === args?.get(0)
        "hashCode" -> System.identityHashCode(self)
        "toString" -> "F7p31c"
        else -> null
      }
    }
    listeners.add(listener)
  }

  /** Quello che TalkBack sente di una semantica: i valori, non le lambde delle azioni. */
  private fun heard(config: SemanticsConfiguration): List<Pair<String, String>> = config.mapNotNull { (key, value) ->
    when (value) {
      is AccessibilityAction<*> -> key.name to "azione ${value.label}"
      is Function<*> -> null
      else -> key.name to value.toString()
    }
  }

  /** Il nodo: i suoi modificatori e il nome del primo antenato (o lui) che ne ha uno. */
  private fun describe(info: LayoutInfo): String {
    val elements = info.getModifierInfo().map { it.modifier.javaClass.name.substringAfterLast('.') }
    var label: String? = null
    var at: LayoutInfo? = info
    while (at != null && label == null) {
      val config = configOf(at)
      label = config?.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
        ?: config?.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
        ?: config?.getOrNull(SemanticsProperties.TestTag)
      at = at.parentInfo
    }
    return "«${label ?: "?"}» ${elements.joinToString(" → ")}"
  }

  private fun report(tag: String, firstFrame: Int, list: List<Invalidation>) {
    println("F7p31c $tag: invalidazioni ${list.size} (cambiate per TalkBack ${list.count { it.changed }}), finestre di Compose ${hooked.size}")
    list.groupBy { it.window to it.node }
      .entries.sortedByDescending { it.value.size }
      .take(12)
      .forEach { (key, group) ->
        val changed = group.count { it.changed }
        val sample = group.firstOrNull { it.changed }?.diff.orEmpty()
        println(
          "F7p31c   ${key.first} ×${group.size} (cambiate $changed, dal fotogramma ${group.first().frame - firstFrame}) " +
            "${key.second}${if (sample.isNotEmpty()) " | $sample" else ""}",
        )
      }
  }

  // ---- Il fotogramma --------------------------------------------------------------------------------------------

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      frame++
      hookWindows()
      checks += ShadowTrace.getPreviousSections().count { it == "checkForSemanticsChanges" }
      ShadowTrace.reset()
      left -= 16
    }
  }

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) { content() }
    }
    advance(2_000)
  }

  /** Quanti ricontrolli e invalidazioni in un gesto: giù a [from], [steps] passi da 16 ms lungo [path], su. */
  private class Gesture(val frames: Int, val checks: Int, val events: Int, val invalidations: List<Invalidation>, val firstFrame: Int)

  private fun gesture(from: Offset, steps: Int, path: (Int) -> Offset): Gesture {
    val finger = MaterialFinger(view)
    checks = 0
    invalidations.clear()
    val firstFrame = frame
    val eventsBefore = events()
    finger.down(from)
    advance(16)
    var at = from
    for (i in 1..steps) {
      at = path(i)
      finger.move(at)
      advance(16)
    }
    val result = Gesture(steps + 1, checks, events() - eventsBefore, invalidations.toList(), firstFrame)
    finger.up(at)
    return result
  }

  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  /** Quello che TalkBack riceve per il nodo [tag]: il nodo di accessibilità che il delegato di Compose costruisce. */
  private fun talkBack(tag: String): AccessibilityNodeInfo =
    talkBack(compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().id)

  private fun talkBack(id: Int): AccessibilityNodeInfo = view.accessibilityNodeProvider!!.createAccessibilityNodeInfo(id)!!

  // ---- La scheda «Controlli», come sul tablet --------------------------------------------------------------------

  @Test
  fun `il cursore della scheda Controlli non fa ricontrollare la pagina a ogni passo`() {
    val nav = GalleryNav(listOf(GalleryEntry.Tab(RouteControls)))
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        Gallery(settings = EngineSettings(), onSettingsChange = {}, nav = nav, tools = GalleryTools())
      }
    }
    advance(3_000)
    val slider = compose.onNodeWithContentDescription("Cursore che sale nel vetro", useUnmergedTree = true)
      .fetchSemanticsNode().boundsInRoot
    val y = slider.center.y
    val a = Offset(slider.left + slider.width * 0.45f, y)
    val b = Offset(slider.left + slider.width * 0.85f, y)
    // Il gesto di `gesti.mjs cursore`: avanti in 2 s, indietro in 2 s, senza alzare il dito.
    val half = 2_000 / 16
    val g = gesture(a, half * 2) { i -> if (i <= half) a + (b - a) * (i / half.toFloat()) else b + (a - b) * ((i - half) / half.toFloat()) }
    checks = 0
    advance(1_500)
    println("F7p31c scheda Controlli: ${g.frames} fotogrammi col dito giù, ${g.checks} ricontrolli, ${g.events} eventi; dopo il rilascio $checks ricontrolli")
    report("scheda Controlli", g.firstFrame, g.invalidations)
    // La semantica del cursore si rifà al più una volta al secondo col dito giù (F7.24): quattro in 4 s, e qualcosa
    // d'altro della pagina. Prima di F7.31c un ricontrollo a ogni passo del dito.
    assertTrue("ricontrolli in un gesto di 4 s sulla scheda Controlli: ${g.checks}", g.checks <= 8)
  }

  // ---- Il cursore da solo: i ricontrolli e quello che TalkBack legge ---------------------------------------------

  @Test
  fun `il cursore da solo e quello che TalkBack legge`() {
    var value by mutableFloatStateOf(0.3f)
    show {
      Box(Modifier.fillMaxSize()) {
        val spoken = "${(value * 100).roundToInt()}%"
        FluidSlider(
          value = value,
          onValueChange = { value = it },
          contentDescription = "Volume",
          stateDescription = spoken,
          modifier = Modifier.padding(top = 200.dp).padding(horizontal = 20.dp).testTag("cursore"),
        )
      }
    }
    val b = bounds("cursore")
    val from = Offset(b.left + b.width * 0.3f, b.center.y)
    // 1,5 s di trascinamento a 2 px per passo: la semantica lenta (una volta al secondo) scatta una volta.
    val g = gesture(from, 94) { i -> from + Offset(2f * i, 0f) }
    println("F7p31c cursore da solo: ${g.frames} fotogrammi, ${g.checks} ricontrolli, ${g.events} eventi, valore ${"%.3f".format(value)}")
    report("cursore", g.firstFrame, g.invalidations)
    advance(600)
    assertTrue("il dito ha mosso il cursore: $value", value > 0.4f)
    assertTrue("ricontrolli in 1,5 s di trascinamento: ${g.checks}", g.checks <= 3)

    // Dopo il rilascio TalkBack legge il valore giusto.
    val after = talkBack("cursore")
    assertEquals("il valore per TalkBack dopo il rilascio", value, after.rangeInfo.current, 0.0001f)
    assertEquals("la frase per TalkBack dopo il rilascio", "${(value * 100).roundToInt()}%", after.stateDescription?.toString())

    // Un valore dato da TalkBack («imposta») arriva subito, e TalkBack lo rilegge.
    val args = Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 0.2f) }
    val id = compose.onNodeWithTag("cursore", useUnmergedTree = true).fetchSemanticsNode().id
    val done = view.accessibilityNodeProvider!!.performAction(id, android.R.id.accessibilityActionSetProgress, args)
    advance(100)
    assertTrue("l'azione «imposta» di TalkBack", done)
    assertEquals("il valore dato da TalkBack", 0.2f, value, 0.0001f)
    assertEquals("TalkBack rilegge il valore dato", 0.2f, talkBack("cursore").rangeInfo.current, 0.0001f)
    assertEquals("e la sua frase", "20%", talkBack("cursore").stateDescription?.toString())

    // Un valore cambiato dall'app, senza dito, arriva subito.
    value = 0.75f
    advance(100)
    assertEquals("il valore cambiato dall'app", 0.75f, talkBack("cursore").rangeInfo.current, 0.0001f)
  }

  // ---- Gli altri controlli col dito di F7.24 ---------------------------------------------------------------------

  @Test
  fun `il cursore a due maniglie sotto il dito`() {
    var range by mutableStateOf(0.2f..0.8f)
    show {
      Box(Modifier.fillMaxSize()) {
        FluidRangeSlider(value = range, onValueChange = { range = it }, modifier = Modifier.padding(top = 200.dp).padding(horizontal = 20.dp).testTag("intervallo"))
      }
    }
    val b = bounds("intervallo")
    val from = Offset(b.left + b.width * 0.78f, b.center.y)
    val g = gesture(from, 94) { i -> from - Offset(2f * i, 0f) }
    println("F7p31c due maniglie: ${g.frames} fotogrammi, ${g.checks} ricontrolli, ${g.events} eventi, intervallo $range")
    report("due maniglie", g.firstFrame, g.invalidations)
    advance(600)
    assertTrue("il dito ha mosso la maniglia: $range", range.endInclusive < 0.7f)
    assertTrue("ricontrolli in 1,5 s di trascinamento: ${g.checks}", g.checks <= 3)
  }

  @Test
  fun `l'interruttore sotto il dito`() {
    var checked by mutableStateOf(false)
    show {
      Box(Modifier.fillMaxSize()) {
        FluidSwitch(checked = checked, onCheckedChange = { checked = it }, modifier = Modifier.padding(top = 200.dp, start = 40.dp).testTag("interruttore"))
      }
    }
    val b = bounds("interruttore")
    val from = Offset(b.left + b.height / 2f, b.center.y)
    // Mezzo pixel alla volta, avanti e indietro: il pomello corre sotto il dito senza arrivare in fondo.
    val g = gesture(from, 94) { i -> from + Offset(0.5f * (if (i <= 47) i else 94 - i), 0f) }
    println("F7p31c interruttore: ${g.frames} fotogrammi, ${g.checks} ricontrolli, ${g.events} eventi")
    report("interruttore", g.firstFrame, g.invalidations)
    advance(600)
    assertTrue("ricontrolli in 1,5 s di trascinamento: ${g.checks}", g.checks <= 3)
  }

  @Test
  fun `la tendina prima e dopo sotto il dito`() {
    show {
      val state = rememberFluidBeforeAfterState()
      FluidBeforeAfter(
        before = { Box(Modifier.fillMaxSize().background(Color(0xFF3060C0))) },
        after = { Box(Modifier.fillMaxSize().background(Color(0xFFC06030))) },
        state = state,
        modifier = Modifier.fillMaxWidth().height(320.dp).padding(top = 40.dp).testTag("tendina"),
      )
    }
    val b = bounds("tendina")
    val from = Offset(b.center.x, b.center.y)
    val g = gesture(from, 94) { i -> from + Offset(2f * i, 0f) }
    println("F7p31c tendina: ${g.frames} fotogrammi, ${g.checks} ricontrolli, ${g.events} eventi")
    report("tendina", g.firstFrame, g.invalidations)
    advance(600)
    assertTrue("ricontrolli in 1,5 s di trascinamento: ${g.checks}", g.checks <= 3)
    val handle = compose.onNodeWithContentDescription("Confronto prima e dopo", useUnmergedTree = true).fetchSemanticsNode().id
    val spoken = talkBack(handle).rangeInfo.current
    assertTrue("TalkBack legge la tendina spostata: $spoken", abs(spoken - 0.5f) > 0.05f)
  }
}
