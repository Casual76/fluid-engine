package dev.antigravity.fluidengine.sample.bilanci

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.sample.novita.LocalDemoSyncDispatcher
import dev.antigravity.fluidengine.sample.novita.NewElementsPageAt
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.widget.FluidWidgetShowcaseTags
import java.lang.reflect.Method
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 (W3 opus 1) · Le guardie di F7.28 sullo sfoglio delle taglie della vetrina dei widget (`widget-vetrina`).
 *
 * Il moto comune dei bilanci ([BalanceRuns.measureElement]) è il dito che trascina in su: la vetrina scorre come una
 * pagina e il pager delle taglie non si muove. Qui il dito sfoglia le taglie della prima scheda, Piccolo → Medio →
 * Grande e indietro fino a Piccolo, a 12 px per fotogramma con il rilascio e l'assestamento, e tutto il tratto è
 * «stabile»: sfogliare non deve costruire niente (`fab` 0 nella riga `moto:sfoglio` di `f8p25.bilancio`), perché le
 * anteprime delle taglie sono pronte e tenute. Prima la pagina che entrava componeva Glance e gonfiava le RemoteViews
 * (layer, viste e bitmap nuovi a ogni sfoglio, anche tornando a una taglia già vista).
 *
 * Accanto, il lavoro del filo principale nei fotogrammi dello sfoglio: i byte che alloca, al più, in un fotogramma (il
 * contatore di HotSpot del filo, come [GlassHotPathAllocationTest]). Al PC non è il tempo del telefono: è il segno del
 * lavoro che c'era (la composizione di Glance e il gonfiaggio, in un fotogramma solo). Il tempo vero è la traccia Perfetto
 * sul tablet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "w411dp-h891dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [
    GlassBenchHeap::class, CountingRenderNode::class, CountingBitmap::class, TracingRenderEffect::class,
    CountingRuntimeShader::class,
  ],
)
class WidgetSwipeBalanceTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val harness = BalanceHarness(compose)
  private lateinit var restore: AutoCloseable

  @Before
  fun start() {
    compose.mainClock.autoAdvance = false
    restore = harness.install()
  }

  @After
  fun stop() = restore.close()

  private val allocated: () -> Long = run {
    val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    val method: Method = Class.forName("com.sun.management.ThreadMXBean").getMethod("getCurrentThreadAllocatedBytes")
    ({ method.invoke(bean) as Long })
  }

  @Test
  fun sfogliareLeTaglieNonCostruisceNiente() {
    val file = GlassBalanceRegistry.require(Fragment)
    harness.awaitsBackground = file.background.contains(Scene)
    val meter = harness.meter(Scene, file.margins[Scene] ?: 0)
    // L'entrata e l'assestamento come nel copione comune, senza misura: qui conta lo sfoglio.
    harness.show {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalDemoSyncDispatcher provides Dispatchers.Main) {
          Box(Modifier.fillMaxSize()) {
            NewElementsPageAt(onBack = {}, initial = Scene)
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    repeat(40) { harness.frame() }
    harness.idle(3_000, drawEvery = 8)

    val pager = checkNotNull(
      harness.semantics().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == FluidWidgetShowcaseTags.Pager },
    ) { "$Scene: il pager delle taglie non c'è" }.boundsInWindow
    // Le anteprime devono essere arrivate (se no lo sfoglio non costruisce niente per forza): almeno quella della taglia
    // in vista di ogni scheda (due schede). Prima di R4 sono 2, una per scheda; dopo 6, tutte le taglie.
    val previews = shownPreviews(harness.view())
    println("Bilancio $Scene/$Phase: anteprime mostrate prima dello sfoglio: $previews")
    check(previews >= 2) { "$Scene: le anteprime non sono arrivate prima dello sfoglio ($previews)" }
    val finger = MaterialFinger(harness.view())
    var heaviest = 0L
    var heaviestAt = ""
    var frames = 0
    val effects = ArrayList<String>()
    fun frame(what: String) {
      val before = allocated()
      harness.frame(meter)
      val bytes = allocated() - before
      TracingRenderEffect.take().takeIf { it.isNotEmpty() }?.let { effects += "$what, fotogramma $frames: ${it.groupingBy { o -> o }.eachCount()}" }
      if (bytes > heaviest) {
        heaviest = bytes
        heaviestAt = "$what, fotogramma $frames"
      }
      frames++
    }
    TracingRenderEffect.take()
    meter.begin(Phase, stableFrames = 0..Int.MAX_VALUE)
    // Avanti due volte (dito da destra a sinistra), indietro due volte.
    for ((n, toNext) in listOf(true, true, false, false).withIndex()) {
      val sign = if (toNext) -1f else 1f
      val start = Offset(pager.center.x - sign * SwipeSpan / 2, pager.center.y)
      harness.runOnUi { finger.down(start) }
      for (i in 1..SwipeFrames) {
        harness.runOnUi { finger.move(start + Offset(sign * StepPx * i, 0f)) }
        frame("sfoglio ${n + 1}")
      }
      harness.runOnUi { finger.up(start + Offset(sign * StepPx * SwipeFrames, 0f)) }
      repeat(SettleFrames) { frame("assestamento ${n + 1}") }
    }
    meter.end()
    println("Bilancio $Scene/$Phase: il filo principale alloca al più $heaviest B in un fotogramma ($heaviestAt), su $frames fotogrammi")
    for (line in effects) println("Bilancio $Scene/$Phase, filtri nuovi: $line")

    val problems = ArrayList(meter.compare(file, Scene, version = "F8.25r4", proof = "WidgetSwipeBalanceTest"))
    if (heaviest > MainBytesPerFrame) {
      problems += "$Scene/$Phase: il filo principale alloca $heaviest B in un fotogramma ($heaviestAt), oltre $MainBytesPerFrame: " +
        "un'anteprima costruita sul filo principale mentre si sfoglia"
    }
    assertTrue("$Scene:\n  ${problems.joinToString("\n  ")}", problems.isEmpty())
  }

  /** I telai delle anteprime (`PreviewFrame`, interno di engine-widget) che mostrano già il widget. */
  private fun shownPreviews(root: android.view.View): Int {
    var count = 0
    fun walk(v: android.view.View) {
      if (v.javaClass.simpleName == "PreviewFrame" && (v as android.view.ViewGroup).childCount > 0) count++
      if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
    }
    walk(root)
    return count
  }

  companion object {
    const val Fragment = "f8p25.bilancio"
    const val Scene = "widget-vetrina"
    const val Phase = "moto:sfoglio"

    /** Lo sfoglio: 20 fotogrammi a 12 px, 240 px (più di metà della pagina, 347 px), poi il rilascio. */
    const val SwipeFrames = 20
    const val StepPx = 12f
    const val SwipeSpan = StepPx * SwipeFrames

    /** L'assestamento dopo il rilascio: 40 fotogrammi, 640 ms (la molla del pager finisce prima). */
    const val SettleFrames = 40

    /**
     * Il tetto dei byte allocati dal filo principale in un fotogramma dello sfoglio: 4 MiB. Prima di R4 13,2 MB (la
     * composizione di Glance e il gonfiaggio in un fotogramma, all'inizio di uno sfoglio); dopo, al più 0,5–1,2 MB, nel
     * fotogramma del rilascio del primo sfoglio (la molla e la ricomposizione della scheda a JIT freddo). Il numero sul
     * JVM non è quello di ART: serve a vedere il lavoro che torna sul filo principale, non a dire quanto alloca il telefono.
     */
    const val MainBytesPerFrame = 4L shl 20
  }
}
