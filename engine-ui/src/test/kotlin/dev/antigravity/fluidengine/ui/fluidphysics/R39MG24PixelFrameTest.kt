package dev.antigravity.fluidengine.ui.fluidphysics

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * R39 · MG-24 (MyCloud Gallery) · Il nodo delle voci del menu morph sta al pixel più vicino al vetro, bordo per bordo.
 *
 * Fino alla R38 il nodo si posava a `left.toInt()` con la misura arrotondata: con un vetro a 10,9 px e largo 100,4 px il
 * nodo andava da 10 a 110, il vetro da 10,9 a 111,3. Il ritaglio della goccia in viaggio (il vetro, nelle coordinate del
 * nodo) toglieva allora quasi un pixel sul lato sinistro delle voci: a `mdpi` un dp.
 */
class R39MG24PixelFrameTest {

  @Test
  fun ogniBordoStaEntroMezzoPixelDalVetro() {
    val cases = listOf(
      Rect(10.9f, 20.6f, 111.3f, 220.4f),
      Rect(10.2f, 20.4f, 110.7f, 220.6f),
      Rect(0.49f, 0.51f, 0.5f, 0.52f),
      Rect(-3.6f, -0.4f, 44.4f, 47.5f),
      Rect(359.5f, 711.5f, 719.5f, 1199.5f),
    )
    for (glass in cases) {
      val node = morphMenuPixelFrame(glass)
      for ((edge, value) in listOf(
        node.left to glass.left, node.top to glass.top, node.right to glass.right, node.bottom to glass.bottom,
      )) {
        assertTrue("$glass → $node: bordo $edge contro $value", abs(edge - value) <= 0.5f + 1e-4f)
      }
      assertTrue("$glass → $node: misura negativa", node.width >= 0 && node.height >= 0)
    }
  }

  @Test
  fun ilCasoDiMyCloudGallery() {
    // Il vetro a 10,9 px: la R38 posava il nodo a 10, e il ritaglio sul vetro partiva da 0,9 px dentro il nodo.
    val node = morphMenuPixelFrame(Rect(10.9f, 20.6f, 111.3f, 220.4f))
    assertEquals(IntRect(11, 21, 111, 220), node)
    val clipLeftInNode = 10.9f - node.left
    assertTrue("il ritaglio non entra nelle voci: $clipLeftInNode", clipLeftInNode <= 0.5f)
  }

  @Test
  fun numeriNonFinitiNonFannoUnNodoStorto() {
    val node = morphMenuPixelFrame(Rect(Float.NaN, 4f, Float.POSITIVE_INFINITY, 2f))
    assertTrue(node.width >= 0)
    assertTrue(node.height >= 0)
  }
}
