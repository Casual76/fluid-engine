package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.FluidGlassEdgeShift
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.fluidDockedTitleHasPrecedence
import dev.antigravity.fluidengine.ui.fluid.fluidLargeTitleFolded
import dev.antigravity.fluidengine.ui.fluid.fluidTopBarTitleLeft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.107 · Le regole in numeri: il campo sempre visibile della barra in alto lascia il posto al titolo agganciato intero
 * (M-110, fino a 120 dp), il titolo che al centro non ci sta va nello spazio libero, e il titolo grande che parte
 * agganciato col telefono in orizzontale (M-111). E il vetro in viaggio che segue i bordi di un pezzo che cambia misura
 * (il campo che cresce con la colonna mentre il segno del sync viaggia).
 */
internal class F8p107TitleRoomTest {
  private val spec = FluidSearchSpec("", {}).copy(placement = FluidSearchPlacement.TopBar, behavior = FluidSearchBehavior.AlwaysVisible)
  private val avatar = FluidToolbarModel(listOf(FluidToolbarItem("account", placement = FluidToolbarPlacement.PinnedTrailing)))
  private val metrics = fluidToolbarMetrics()

  private fun pose(title: Float, width: Float = 426f, active: Boolean = false, declared: Boolean = true) =
    ToolbarSearch(spec.copy(active = active), FluidToolbarBar.Top, declared, titleWidthDp = title).layout(avatar, width, metrics)

  @Test fun `il campo lascia il posto al titolo intero e al suo respiro`() {
    val alone = pose(0f)
    val titled = pose(180f)
    assertTrue("senza titolo il campo prende quanto può (${alone.width})", alone.width > 250f)
    // Il titolo intero, 8 dp per lato, sta fra il margine e il campo; il campo prende tutto quello che resta fino
    // all'avatar, che resta al bordo.
    assertEquals("il campo comincia dopo il titolo", metrics.edgeMarginDp + 180f + 16f, titled.left, 0.5f)
    val pin = titled.neighbours.element("account")!!
    assertEquals("fra il campo e l'avatar", pin.leftDp, titled.left + titled.width + metrics.groupSpacingDp, 0.5f)
    assertEquals(426f - metrics.edgeMarginDp, pin.leftDp + pin.widthDp, 0.5f)
    assertTrue("il campo è più corto (${titled.width} contro ${alone.width})", titled.width < alone.width)
  }

  @Test fun `sotto 120 dp il campo si ferma e si tronca il titolo`() {
    assertEquals(120f, pose(260f).width, 0.01f)
    assertEquals(120f, pose(600f).width, 0.01f)
    assertFalse("il campo sempre visibile non diventa la lente", pose(600f).compact)
    // Una riga troppo stretta anche per 120 dp: il campo prende quello che c'è, come prima.
    assertEquals(pose(0f, width = 200f).width, pose(600f, width = 200f).width, 0.01f)
  }

  @Test fun `aperto, senza barra dichiarata o senza titolo il campo e' quello di prima`() {
    assertEquals(pose(0f, active = true).width, pose(180f, active = true).width, 0.01f)
    assertEquals(pose(0f, declared = false).width, pose(180f, declared = false).width, 0.01f)
  }

  @Test fun `il titolo che al centro non ci sta va nello spazio libero il piu' vicino al centro`() {
    // Ci sta al centro fra 24 e 300: centrato.
    assertEquals(150, fluidTopBarTitleLeft(width = 400, slot = 100, start = 24, end = 100))
    // Centrato passerebbe il campo (a 400 − 200 = 200): spinto verso l'inizio.
    assertEquals(40, fluidTopBarTitleLeft(width = 400, slot = 160, start = 24, end = 200))
    // Non ci sta nemmeno lì: dall'inizio (si tronca prima del campo).
    assertEquals(24, fluidTopBarTitleLeft(width = 400, slot = 176, start = 24, end = 200))
  }

  @Test fun `il titolo grande parte agganciato solo col telefono in orizzontale`() {
    assertTrue(fluidLargeTitleFolded(widthDp = 915, heightDp = 412))
    assertTrue(fluidLargeTitleFolded(widthDp = 800, heightDp = 360))
    assertTrue(fluidLargeTitleFolded(widthDp = 600, heightDp = 479))
    assertFalse("il telefono in verticale", fluidLargeTitleFolded(widthDp = 412, heightDp = 915))
    assertFalse("il Tab S9 in orizzontale", fluidLargeTitleFolded(widthDp = 1205, heightDp = 753))
    assertFalse("un pieghevole aperto", fluidLargeTitleFolded(widthDp = 841, heightDp = 673))
    assertFalse("una finestra bassa ma in verticale", fluidLargeTitleFolded(widthDp = 411, heightDp = 430))
    assertFalse("alto 480 dp", fluidLargeTitleFolded(widthDp = 800, heightDp = 480))
    assertFalse("senza misura", fluidLargeTitleFolded(widthDp = 0, heightDp = 0))
  }

  @Test fun `il titolo agganciato ha la precedenza sul campo solo con la finestra larga almeno 600 dp`() {
    assertFalse("il telefono in verticale", fluidDockedTitleHasPrecedence(windowWidthDp = 412))
    assertFalse("un telefono stretto", fluidDockedTitleHasPrecedence(windowWidthDp = 360))
    assertFalse("appena sotto", fluidDockedTitleHasPrecedence(windowWidthDp = 599))
    assertTrue("600 dp", fluidDockedTitleHasPrecedence(windowWidthDp = 600))
    assertTrue("il telefono in orizzontale", fluidDockedTitleHasPrecedence(windowWidthDp = 915))
    assertTrue("il Tab S9 in orizzontale", fluidDockedTitleHasPrecedence(windowWidthDp = 1205))
    assertTrue("il Tab S9 in verticale", fluidDockedTitleHasPrecedence(windowWidthDp = 800))
    assertTrue("senza misura", fluidDockedTitleHasPrecedence(windowWidthDp = 0))
  }

  @Test fun `in viaggio il vetro segue i bordi del pezzo, non solo il centro`() {
    // Il campo a 820..1202 passa a 860..1363 nello stesso passo (la colonna si allarga): il vetro, a 820..1202 anche lui,
    // arriva a 860..1363. Spostato del solo centro restava largo 382 px, a 900..1282, e il contenuto ancorato all'inizio
    // (a 860) ne usciva di 40 px.
    val place = Rect(820f, 0f, 1202f, 92f)
    val now = Rect(860f, 0f, 1363f, 92f)
    val edges = FluidGlassEdgeShift.between(place, now)
    assertEquals(now, edges.applyTo(place))
    assertTrue(edges.resizes(0.5f))
    // Il ritaglio del contenuto in volo, dall'angolo del pezzo: cresce della stessa misura.
    assertEquals(Rect(-4f, -2f, 386f + 121f, 96f), edges.resize(Rect(-4f, -2f, 386f, 96f)))
    // Uno spostamento puro: lo stesso di prima (il centro), nessun cambio di misura.
    val moved = FluidGlassEdgeShift.between(place, place.translate(40f, 0f))
    assertFalse(moved.resizes(0.5f))
    assertEquals(place.translate(40f, 0f), moved.applyTo(place))
    // Per chi se ne va (nessuna misura nuova) si prende dal vicino solo lo spostamento del centro.
    assertEquals(Rect(1000.5f, 0f, 1382.5f, 92f), edges.asShift().applyTo(Rect(900f, 0f, 1282f, 92f)))
    // La media di due pezzi di un grappolo.
    val mean = FluidGlassEdgeShift.mean(listOf(edges, moved))
    assertEquals(40f, mean.left, 0.01f)
    assertEquals((161f + 40f) / 2f, mean.right, 0.01f)
  }
}
