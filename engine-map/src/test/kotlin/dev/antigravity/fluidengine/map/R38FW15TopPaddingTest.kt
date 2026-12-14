package dev.antigravity.fluidengine.map

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · FW-15 punto 6 · [FluidMapState.topObscured] accanto a [FluidMapState.bottomObscured], integrato in
 * `shiftedForSheet`, `show`, `centerOnUser` e `hides` in modo simmetrico, con piena compatibilita' per chi usa solo
 * `bottomObscured`.
 */
class R38FW15TopPaddingTest {
  private val duomo = FluidGeoPoint(43.77310, 11.25600)
  private val screenDensity = 2f
  private val widthDp = 400
  private val heightDp = 800

  private fun measuredState(camera: FluidMapCamera = FluidMapCamera(duomo, 14.0)): FluidMapState =
    FluidMapState(camera).apply {
      reducedMotion = true
      reportViewport(IntSize((widthDp * screenDensity).toInt(), (heightDp * screenDensity).toInt()), screenDensity)
    }

  @Test
  fun topObscuredAloneShiftsTargetCenterDownToVisibleMidpoint() {
    val state = measuredState()
    state.topObscured = 120.dp
    for (bearing in listOf(0.0, 45.0, 180.0)) {
      val target = FluidMapCamera(duomo, 14.0, bearing)
      val shifted = state.shiftedForSheet(target)
      val projector = FluidMapProjector(shifted, widthDp * screenDensity, heightDp * screenDensity, screenDensity)
      val screen = projector.toScreen(duomo)
      val expectedY = ((120.0 + heightDp) / 2.0 * screenDensity).toFloat()
      assertEquals("bearing=$bearing x centrata", widthDp * screenDensity / 2f, screen.x, 0.5f)
      assertEquals("bearing=$bearing y al centro visibile", expectedY, screen.y, 0.5f)
    }
  }

  @Test
  fun bottomObscuredAlonePreservesLegacyBehaviorExactly() {
    val state = measuredState()
    state.bottomObscured = 240.dp
    val target = FluidMapCamera(duomo, 14.0)
    val shifted = state.shiftedForSheet(target)
    val projector = FluidMapProjector(shifted, widthDp * screenDensity, heightDp * screenDensity, screenDensity)
    val screen = projector.toScreen(duomo)
    val expectedY = ((heightDp - 240.0) / 2.0 * screenDensity).toFloat()
    assertEquals(widthDp * screenDensity / 2f, screen.x, 0.5f)
    assertEquals(expectedY, screen.y, 0.5f)
  }

  @Test
  fun topAndBottomObscuredCombineSymmetricallyInShiftShowAndCenterOnUser() = runBlocking {
    val state = measuredState()
    state.topObscured = 100.dp
    state.bottomObscured = 260.dp

    // 1. centerOnUser mette il punto al centro della fascia [100, 540] -> y = 320 dp.
    state.userLocation = FluidMapUserLocation(duomo)
    assertTrue(state.centerOnUser())
    val userProjector = state.projector()!!
    val userAt = userProjector.toScreen(duomo)
    val expectedMidDp = (100.0 + (heightDp - 260.0)) / 2.0 // 320 dp
    assertEquals(widthDp * screenDensity / 2f, userAt.x, 0.5f)
    assertEquals((expectedMidDp * screenDensity).toFloat(), userAt.y, 0.5f)

    // 2. show(points) adatta lo zoom alla sola altezza visibile (800 - 100 - 260 = 440 dp) e li tiene dentro la fascia.
    val points = listOf(
      FluidGeoPoint(43.65, 11.15),
      FluidGeoPoint(43.90, 11.35),
      FluidGeoPoint(43.77, 11.25),
    )
    val padDp = 32.0
    state.show(points, paddingDp = padDp, maxZoom = 16.0)
    val showProjector = state.projector()!!
    val topBoundPx = ((100.0 + padDp) * screenDensity).toFloat() - 1f
    val bottomBoundPx = ((heightDp - 260.0 - padDp) * screenDensity).toFloat() + 1f
    for (p in points) {
      val s = showProjector.toScreen(p)
      assertTrue("y=${s.y} deve stare sotto topObscured+pad ($topBoundPx)", s.y >= topBoundPx)
      assertTrue("y=${s.y} deve stare sopra height-bottomObscured-pad ($bottomBoundPx)", s.y <= bottomBoundPx)
    }

    // 3. Margini uguali in alto e in basso: centro fermo a H/2 ma zoom ridotto rispetto a 0/0.
    val symmetric = measuredState()
    symmetric.topObscured = 200.dp
    symmetric.bottomObscured = 200.dp
    assertEquals("shift netto nullo con top == bottom", symmetric.camera, symmetric.shiftedForSheet(symmetric.camera))
    val full = measuredState()
    full.show(points, paddingDp = padDp, maxZoom = 16.0)
    symmetric.show(points, paddingDp = padDp, maxZoom = 16.0)
    assertTrue(
      "con top=200 e bottom=200 lo zoom (${symmetric.camera.zoom}) deve essere minore di quello senza margini (${full.camera.zoom})",
      symmetric.camera.zoom < full.camera.zoom,
    )
  }

  @Test
  fun hidesDetectsPointsCoveredByTopObscured() {
    val state = measuredState(FluidMapCamera(duomo, 14.0))
    val projector = state.projector()!!
    val nearTop = projector.toGeo(androidx.compose.ui.geometry.Offset(widthDp * screenDensity / 2f, 120f * screenDensity))
    assertFalse("senza topObscured il punto a 120 dp e' visibile", state.hides(nearTop, topPx = 72f * screenDensity))
    state.topObscured = 100.dp
    assertTrue("con topObscured=100 dp il punto a 120 dp e' coperto", state.hides(nearTop, topPx = 72f * screenDensity))
  }

  @Test
  fun nonFiniteAndNegativeObscuredValuesSanitizeToZeroWithoutCrashing() = runBlocking {
    val invalidValues = listOf(Dp.Unspecified, Dp.Infinity, Float.NEGATIVE_INFINITY.dp, (-40).dp)
    val points = listOf(FluidGeoPoint(43.70, 11.20), FluidGeoPoint(43.84, 11.30))
    for (bad in invalidValues) {
      val state = measuredState(FluidMapCamera(duomo, 14.0))
      state.topObscured = bad
      state.bottomObscured = bad
      assertEquals("topObscured non valido ($bad) deve sanitizzarsi a 0.dp", 0.dp, state.topObscured)
      assertEquals("bottomObscured non valido ($bad) deve sanitizzarsi a 0.dp", 0.dp, state.bottomObscured)

      val shifted = state.shiftedForSheet(state.camera)
      assertEquals(state.camera, shifted)
      state.userLocation = FluidMapUserLocation(duomo)
      assertTrue(state.centerOnUser())
      assertTrue(state.camera.center.latitude.isFinite() && state.camera.center.longitude.isFinite())

      state.show(points, paddingDp = 32.0, maxZoom = 16.0)
      assertTrue(state.camera.zoom.isFinite())

      val projector = state.projector()!!
      val centerPoint = projector.toGeo(androidx.compose.ui.geometry.Offset(widthDp * screenDensity / 2f, heightDp * screenDensity / 2f))
      assertFalse("con obscured sanitizzati e topPx NaN il centro resta visibile", state.hides(centerPoint, topPx = Float.NaN))
    }
  }

  @Test
  fun overlappingObscuredGreaterThanHeightKeepsTargetInsideViewport() = runBlocking {
    val cases = listOf(
      900.dp to 0.dp,
      0.dp to 900.dp,
      600.dp to 300.dp,
      400.dp to 400.dp,
    )
    val points = listOf(FluidGeoPoint(43.65, 11.15), FluidGeoPoint(43.90, 11.35))
    val heightPx = heightDp * screenDensity
    for ((top, bottom) in cases) {
      val state = measuredState(FluidMapCamera(duomo, 14.0))
      state.topObscured = top
      state.bottomObscured = bottom

      val shifted = state.shiftedForSheet(FluidMapCamera(duomo, 14.0))
      val screen = FluidMapProjector(shifted, widthDp * screenDensity, heightPx, screenDensity).toScreen(duomo)
      assertTrue(
        "con top=$top bottom=$bottom su ${heightDp}dp, target y=${screen.y} deve restare dentro (0, $heightPx)",
        screen.y > 0f && screen.y < heightPx,
      )

      state.userLocation = FluidMapUserLocation(duomo)
      assertTrue(state.centerOnUser())
      val userY = state.projector()!!.toScreen(duomo).y
      assertTrue("centerOnUser y=$userY deve restare dentro (0, $heightPx)", userY > 0f && userY < heightPx)

      state.show(points, paddingDp = 32.0, maxZoom = 16.0)
      assertTrue("show zoom finito con top=$top bottom=$bottom", state.camera.zoom.isFinite())
    }
  }
}
