package dev.antigravity.fluidengine.ui.fluid

import android.os.Looper
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.output.LocalFluidPrinting
import java.time.Duration
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R36-F · Test TDD per MG-02, MG-04, ENG-NEW-02a, ENG-NEW-02b, PS-01a, PS-01b, FT-02b e FluidFileTile.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R36FControlsAndScrollTest {

  private class NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
  }

  private fun <T> composed(block: @Composable () -> T): T {
    val recomposer = Recomposer(EmptyCoroutineContext)
    val composition = Composition(NoNodes(), recomposer)
    var result: Result<T>? = null
    try {
      composition.setContent { result = Result.success(block()) }
    } finally {
      composition.dispose()
      recomposer.cancel()
    }
    return checkNotNull(result).getOrThrow()
  }

  @Test
  fun `MG-02 overscroll senza fling non resta appeso dopo ScrollByOffset`() {
    val state = FluidEdgeOverscrollState(reducedMotion = false, canScroll = { true })
    state.updateViewport(1_200f)

    // Simula SemanticsActions.ScrollByOffset / performScrollToNode: onPostScroll senza onPostFling.
    state.onPostScroll(
      consumed = Offset(0f, -722f),
      available = Offset(0f, -278f),
      source = NestedScrollSource.UserInput,
    )
    assertTrue("durante lo scorrimento iniziale l'overscroll si accumula", state.offsetPx < 0f)

    // Nessun fling arriva: l'overscroll deve rientrare automaticamente a 0f.
    repeat(60) {
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
    }
    assertEquals("senza fling offsetPx non deve restare bloccato fuori schermo", 0f, state.offsetPx, 0.01f)
  }

  @Test
  fun `MG-02 con isScrollInProgress attende fine gesto e poi rientra subito`() {
    var scrolling = true
    val state = FluidEdgeOverscrollState(reducedMotion = false, canScroll = { true })
    state.updateViewport(1_200f)
    state.isScrollInProgress = { scrolling }

    state.onPostScroll(Offset.Zero, Offset(0f, -240f), NestedScrollSource.UserInput)
    val pulled = state.offsetPx
    assertTrue(pulled < 0f)

    // Finche' lo scorrimento e' attivo, l'overscroll resta fermo.
    repeat(15) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)) }
    assertEquals(pulled, state.offsetPx, 0.01f)

    // Appena lo scorrimento termina senza fling, rientra a 0f.
    scrolling = false
    repeat(50) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)) }
    assertEquals(0f, state.offsetPx, 0.01f)
  }

  @Test
  fun `MG-02 il pull-to-refresh con onPreFling e onPostFling resta invariato`() = runTest {
    val state = FluidEdgeOverscrollState(reducedMotion = true, canScroll = { true })
    state.updateViewport(2_400f)
    // Con reducedMotion = false per accumulare overscroll e poi testare il trigger refresh.
    val elastic = FluidEdgeOverscrollState(reducedMotion = false, canScroll = { true })
    elastic.updateViewport(2_400f)
    elastic.refreshTriggerPx = 80f
    elastic.refreshHoldPx = 64f
    var refreshes = 0
    elastic.onRefresh = { refreshes++ }

    elastic.onPostScroll(Offset.Zero, Offset(0f, 300f), NestedScrollSource.UserInput)
    assertTrue("superata la soglia di refresh", elastic.offsetPx >= elastic.refreshTriggerPx)

    // Un gesto tenuto fermo 400 ms per pull-to-refresh non viene annullato prematuramente.
    repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)) }
    assertTrue("pull-to-refresh ancora armato durante la tenuta", elastic.offsetPx >= elastic.refreshTriggerPx)

    // Arriva onPreFling: annulla il watchdog orfano.
    elastic.onPreFling(Velocity.Zero)
    assertEquals(0, refreshes)
    assertEquals(0f, state.offsetPx, 0f)
  }

  @Test
  fun `MG-04 AccessibilityStrip di FluidFastScroller e' 48 dp`() {
    assertEquals(48.dp, FluidFastScrollerDefaults.AccessibilityStrip)
  }

  @Test
  fun `ENG-NEW-02a FluidFastScroll shouldShowThumb sopprime il pull-to-refresh in cima e mostra lo scorrimento reale`() {
    assertFalse(
      "pull-to-refresh fermo a 0 non deve far apparire la maniglia",
      FluidFastScroll.shouldShowThumb(
        isScrollInProgress = true,
        scrubbing = false,
        fractionalFirstIndex = 0f,
        scrolledAwayFromTop = false,
      ),
    )
    assertTrue(
      "scorrimento reale oltre la cima mostra la maniglia",
      FluidFastScroll.shouldShowThumb(
        isScrollInProgress = true,
        scrubbing = false,
        fractionalFirstIndex = 0.25f,
        scrolledAwayFromTop = true,
      ),
    )
    assertTrue(
      "rientro in cima nello stesso gesto non fa sfarfallare la maniglia prima del rilascio",
      FluidFastScroll.shouldShowThumb(
        isScrollInProgress = true,
        scrubbing = false,
        fractionalFirstIndex = 0f,
        scrolledAwayFromTop = true,
      ),
    )
    assertTrue(
      "scrubbing diretto del thumb la tiene visibile anche a indice 0",
      FluidFastScroll.shouldShowThumb(
        isScrollInProgress = false,
        scrubbing = true,
        fractionalFirstIndex = 0f,
        scrolledAwayFromTop = false,
      ),
    )
    assertFalse(
      "a lista ferma la maniglia e' nascosta",
      FluidFastScroll.shouldShowThumb(
        isScrollInProgress = false,
        scrubbing = false,
        fractionalFirstIndex = 12f,
        scrolledAwayFromTop = false,
      ),
    )
  }

  @Test
  fun `ENG-NEW-02b la goccia di FluidFastScroller adatta la faccia al tema scuro invece di restare bianca`() {
    val lightFace = fluidFastScrollerThumbFace(dark = false)
    val darkFace = fluidFastScrollerThumbFace(dark = true)
    assertEquals("in tema chiaro resta bianca", Color.White, lightFace)
    assertTrue(
      "in tema scuro non deve essere un faro bianco (luminanza dark=${darkFace.luminance()} vs light=${lightFace.luminance()})",
      darkFace != Color.White && darkFace.luminance() < 0.25f,
    )
    val darkFallback = fluidFastScrollerFallbackColor(Color(0xFF2B2B2E), dark = true)
    val lightFallback = fluidFastScrollerFallbackColor(Color(0xFFECECEF), dark = false)
    assertEquals(0.90f, darkFallback.alpha, 0.005f)
    assertEquals(0.96f, lightFallback.alpha, 0.005f)
  }

  @Test
  fun `PS-01a rememberFluidChartEnter e rememberFluidChartEmphasis nascono pronti con LocalFluidPrinting`() {
    assertEquals(1f, fluidChartEnterStart(reducedMotion = false, alreadyPlayed = false, printing = true), 0f)
    assertEquals(0f, fluidChartEnterStart(reducedMotion = false, alreadyPlayed = false, printing = false), 0f)

    var startEnter = Float.NaN
    var startEmphasis = Float.NaN
    var startShown = -99
    composed {
      CompositionLocalProvider(
        LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f),
        LocalFluidPrinting provides true,
      ) {
        startEnter = rememberFluidChartEnter().value
        val (emphasis, shown) = rememberFluidChartEmphasis(selected = 2)
        startEmphasis = emphasis.value
        startShown = shown.value
      }
    }
    assertEquals("in stampa/export offscreen i grafici devono nascere a enter = 1f", 1f, startEnter, 0f)
    assertEquals("in stampa/export offscreen la selezione nasce gia' evidenziata", 1f, startEmphasis, 0f)
    assertEquals(2, startShown)
  }

  @Test
  fun `PS-01b fluidGaugeReading e fluidGaugeRangeInfo non producono mai NaN ne' eccezioni con input non finiti`() {
    val nanRange = fluidGaugeReading(Float.NaN, Float.NaN..100f)
    assertTrue("fraction deve essere finita anche con range NaN: ${nanRange.fraction}", nanRange.fraction.isFinite())
    assertEquals(0f, nanRange.fraction, 0f)
    assertTrue(nanRange.clamped)

    val infRange = fluidGaugeReading(
      value = 50f,
      range = 0f..Float.POSITIVE_INFINITY,
      thresholds = listOf(FluidGaugeThreshold(Float.NaN), FluidGaugeThreshold(10f)),
    )
    assertTrue("fraction deve essere finita anche con range infinito: ${infRange.fraction}", infRange.fraction.isFinite())
    assertTrue(infRange.thresholdFractions.all { it.isFinite() })

    val overflowSpan = fluidGaugeReading(0f, -Float.MAX_VALUE..Float.MAX_VALUE)
    assertTrue("span infinito per overflow deve produrre fraction finita", overflowSpan.fraction.isFinite())

    // ProgressBarRangeInfo lancia IllegalArgumentException se current e' NaN: verifica tutte le guardie.
    val nanInfo = fluidGaugeRangeInfo(Float.NaN, 0f..100f)
    assertEquals(0f, nanInfo.current, 0f)
    assertEquals(0f..100f, nanInfo.range)

    val infInfo = fluidGaugeRangeInfo(Float.POSITIVE_INFINITY, 10f..100f)
    assertEquals(10f, infInfo.current, 0f)
    assertEquals(10f..100f, infInfo.range)

    val badRangeInfo = fluidGaugeRangeInfo(Float.NaN, Float.NaN..Float.POSITIVE_INFINITY)
    assertTrue(badRangeInfo.current.isFinite())
    assertEquals(0f, badRangeInfo.current, 0f)

    val reversedInfo = fluidGaugeRangeInfo(50f, 100f..0f)
    assertEquals(100f, reversedInfo.current, 0f)
    assertEquals(100f..100f, reversedInfo.range)

    val normalInfo = fluidGaugeRangeInfo(42f, 0f..100f)
    assertEquals(42f, normalInfo.current, 0f)
    assertEquals(0f..100f, normalInfo.range)
  }

  @Test
  fun `FT-02b liveOn usa dicitura neutra in IT ed EN`() {
    assertEquals(
      "Accesi: le attività in corso stanno nella barra di stato",
      FluidNotifyPageLabels().liveOn,
    )
    assertEquals(
      "On: ongoing activities stay in the status bar",
      FluidNotifyPageLabels.english().liveOn,
    )
    assertEquals(
      "Personalizzato",
      FluidNotifyPageLabels(liveOn = "Personalizzato").liveOn,
    )
  }

  @Test
  fun `Mail FluidFileTile allinea l'inset orizzontale a 16 dp come FluidListRow`() {
    assertEquals(16.dp, FluidFileTileHorizontalPadding)
    assertEquals(12.dp, FluidFileTileVerticalPadding)
  }
}
