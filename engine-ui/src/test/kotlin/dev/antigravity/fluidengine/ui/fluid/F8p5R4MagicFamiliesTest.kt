package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Mic
import dev.antigravity.fluidengine.ui.fluid.icons.MicOff
import dev.antigravity.fluidengine.ui.fluid.icons.Notifications
import dev.antigravity.fluidengine.ui.fluid.icons.NotificationsActive
import dev.antigravity.fluidengine.ui.fluid.icons.NotificationsOff
import dev.antigravity.fluidengine.ui.fluid.icons.NotificationsUnread
import dev.antigravity.fluidengine.ui.fluid.icons.Pause
import dev.antigravity.fluidengine.ui.fluid.icons.PlayArrow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R4 (W4 opus, difetto 1) · I piani della Magic Replace si leggono pronti e si calcolano in sottofondo: il filo
 * principale legge ([SymbolMagicPlanner.cached]) e non calcola mai; le famiglie di FluidIcons dicono quali piani
 * preparare quando un'icona compare. La prova nell'albero Compose vero, col filo principale misurato, e'
 * `F8p5R4MagicMainThreadTest` nel `sample`.
 */
class F8p5R4MagicFamiliesTest {
  /** Una geometria nuova, fuori dalla memoria dei piani: ogni prova parte da una coppia mai vista. */
  private fun fresh(icon: ImageVector): SymbolGeometry {
    val paths = (0 until icon.root.size).map { (icon.root[it] as VectorPath).pathData }
    return SymbolGeometryBuilder.build(paths, icon.viewportWidth, icon.viewportHeight)
  }

  @Test fun `il piano pronto si legge senza calcolarlo, e chi non e' parente si ricorda come tale`() {
    val bell = fresh(FluidIcons.Notifications)
    val off = fresh(FluidIcons.NotificationsOff)
    assertNull("nessuno l'ha calcolato: la lettura non calcola", SymbolMagicPlanner.cached(bell, off))
    assertFalse(SymbolMagicPlanner.known(bell, off))
    val plan = SymbolMagicPlanner.plan(bell, off)
    assertNotNull(plan)
    assertSame(plan, SymbolMagicPlanner.cached(bell, off))
    assertTrue(SymbolMagicPlanner.known(bell, off))
    // L'altro verso e' un altro piano.
    assertFalse(SymbolMagicPlanner.known(off, bell))
    // Play e pausa: deciso, e non parenti.
    val play = fresh(FluidIcons.PlayArrow)
    val pause = fresh(FluidIcons.Pause)
    assertNull(SymbolMagicPlanner.plan(play, pause))
    assertTrue(SymbolMagicPlanner.known(play, pause))
    assertNull(SymbolMagicPlanner.cached(play, pause))
  }

  @Test fun `le geometrie si leggono senza calcolarle`() {
    val icon = ImageVector.Builder("Prova.Geometria", FluidIcons.Mic.defaultWidth, FluidIcons.Mic.defaultHeight, 24f, 24f)
      .apply { addPath((FluidIcons.Mic.root[0] as VectorPath).pathData) }.build()
    assertNull(SymbolGeometryBuilder.cached(icon))
    val built = SymbolGeometryBuilder.of(icon)
    assertSame(built, SymbolGeometryBuilder.cached(icon))
    assertSame(built, SymbolGeometryBuilder.of(icon))
  }

  @Test fun `quando compare un'icona di una famiglia si preparano i piani verso le parenti e ritorno`() {
    assertEquals(listOf(FluidIcons.Mic to FluidIcons.MicOff, FluidIcons.MicOff to FluidIcons.Mic),
      SymbolMagicFamilies.pairsFor(FluidIcons.Mic))
    // La campana: prima la barrata (la coppia della galleria e di Mail), andata e ritorno, poi le altre.
    val bell = SymbolMagicFamilies.pairsFor(FluidIcons.Notifications)
    assertEquals(FluidIcons.Notifications to FluidIcons.NotificationsOff, bell[0])
    assertEquals(FluidIcons.NotificationsOff to FluidIcons.Notifications, bell[1])
    assertTrue(bell.containsAll(listOf(FluidIcons.Notifications to FluidIcons.NotificationsActive,
      FluidIcons.NotificationsUnread to FluidIcons.Notifications)))
    // Un'icona che non sta in nessuna famiglia (quella di un'app, play): niente.
    assertTrue(SymbolMagicFamilies.pairsFor(FluidIcons.PlayArrow).isEmpty())
    SymbolMagicFamilies.prepare(FluidIcons.Mic)
    val mic = SymbolGeometryBuilder.of(FluidIcons.Mic)
    val micOff = SymbolGeometryBuilder.of(FluidIcons.MicOff)
    assertNotNull(SymbolMagicPlanner.cached(mic, micOff))
    assertNotNull(SymbolMagicPlanner.cached(micOff, mic))
  }

  @Test fun `ogni coppia delle famiglie e' davvero parente`() {
    for (family in SymbolMagicFamilies.all) {
      for (icon in family) {
        for ((from, to) in SymbolMagicFamilies.pairsFor(icon)) {
          if (from != icon) continue
          assertNotNull("${from.name} e ${to.name} sono parenti",
            SymbolMagicPlanner.build(SymbolGeometryBuilder.of(from), SymbolGeometryBuilder.of(to)))
        }
      }
    }
  }

  @Test fun `prepare si ferma quando la coroutine non serve piu'`() {
    var asked = 0
    SymbolMagicFamilies.prepare(FluidIcons.NotificationsUnread) { asked++ < 1 }
    // Un piano solo, il primo, poi si ferma.
    val unread = SymbolGeometryBuilder.of(FluidIcons.NotificationsUnread)
    assertTrue(SymbolMagicPlanner.known(unread, SymbolGeometryBuilder.of(FluidIcons.Notifications)))
    assertEquals(2, asked)
  }
}
