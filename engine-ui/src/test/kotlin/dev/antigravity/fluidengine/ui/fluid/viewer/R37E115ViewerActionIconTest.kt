package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.ui.graphics.vector.ImageVector
import dev.antigravity.fluidengine.ui.fluid.icons.Convert
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.IosShare
import java.lang.reflect.Modifier as JvmModifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · E-115 (Pampa Archive) · Una voce dell'app nel menu del file puo' avere la sua icona:
 * `FluidViewerInfoAction(label, icon, onClick)`.
 *
 * Con l'icona la voce la mostra nel menu come le altre voci con icona; senza, resta com'e'. Le voci che l'engine ha gia'
 * (Condividi, Apri con…, Informazioni…) tengono la loro icona anche se l'app ne da' un'altra. Le firme di prima
 * — `FluidViewerInfoAction(label, onClick)`, `copy`, `component2` — ci sono ancora, al sorgente e sul JVM.
 */
class R37E115ViewerActionIconTest {
  private val strings = FluidViewerStrings()
  private val noop: () -> Unit = {}
  private val convert: ImageVector = FluidIcons.Convert

  private fun menu(actions: FluidViewerFileActions? = null, legacy: List<FluidViewerInfoAction> = emptyList()) =
    viewerFileMenuEntries(actions, legacy, print = null, onInfo = noop, dockLabels = emptySet(), strings = strings)
      .toContextActions { it() }

  // --- Il menu -----------------------------------------------------------------------------------------------------

  @Test fun `una voce dell'app con l'icona la mostra nel menu, senza resta com'e'`() {
    val all = menu(FluidViewerFileActions(more = listOf(
      FluidViewerInfoAction("Converti in…", convert) { },
      FluidViewerInfoAction("Salva in Download", noop),
    )))
    assertSame(convert, all.single { it.label == "Converti in…" }.icon)
    assertNull("senza icona la voce resta com'e'", all.single { it.label == "Salva in Download" }.icon)
  }

  @Test fun `anche le azioni del pannello info di prima, che entrano fra le voci del file, portano l'icona`() {
    val all = menu(legacy = listOf(FluidViewerInfoAction("Apri in Mappe", convert, noop), FluidViewerInfoAction("Altro", noop)))
    assertSame(convert, all.single { it.label == "Apri in Mappe" }.icon)
    assertNull(all.single { it.label == "Altro" }.icon)
  }

  @Test fun `le voci dell'engine tengono la loro icona anche se l'app ne da' un'altra`() {
    val all = menu(legacy = listOf(FluidViewerInfoAction(strings.share, convert, noop)),
      actions = FluidViewerFileActions(openWith = noop))
    assertSame(FluidIcons.IosShare, all.single { it.label == strings.share }.icon)
    assertSame(FluidIcons.Info, all.single { it.label == strings.info }.icon)
  }

  @Test fun `l'icona non cambia l'ordine, i gruppi ne' le voci`() {
    val withIcon = menu(FluidViewerFileActions(rename = noop, delete = noop,
      more = listOf(FluidViewerInfoAction("Converti in…", convert, noop))))
    val without = menu(FluidViewerFileActions(rename = noop, delete = noop,
      more = listOf(FluidViewerInfoAction("Converti in…", noop))))
    assertEquals(without.map { it.label }, withIcon.map { it.label })
    assertEquals(without.map { it.startsSection }, withIcon.map { it.startsSection })
    assertEquals(without.map { it.destructive }, withIcon.map { it.destructive })
  }

  // --- Il sorgente di prima, scritto cosi' come lo scriveva la R36 --------------------------------------------------

  @Test fun `le forme di prima compilano e fanno quello che facevano`() {
    var clicks = 0
    val positional = FluidViewerInfoAction("A", noop)
    val trailing = FluidViewerInfoAction("B") { clicks++ }
    val named = FluidViewerInfoAction(label = "C", onClick = noop)
    listOf(positional, trailing, named).forEach { assertNull(it.icon) }
    trailing.onClick()
    assertEquals(1, clicks)
    // `copy` per nome, come prima.
    assertEquals("Z", positional.copy(label = "Z").label)
    assertSame(noop, positional.copy(label = "Z").onClick)
    assertSame(trailing.onClick, trailing.copy(label = "Z").onClick)
  }

  @Test fun `le forme nuove, con l'icona per posizione e la lambda in coda, per nome, con copy`() {
    val trailing = FluidViewerInfoAction("A", convert) { }
    val named = FluidViewerInfoAction(label = "B", icon = convert, onClick = noop)
    val partial = FluidViewerInfoAction("C", icon = convert, onClick = noop)
    listOf(trailing, named, partial).forEach { assertSame(convert, it.icon) }
    assertNull(FluidViewerInfoAction("D", null) { }.icon)
    assertSame(convert, FluidViewerInfoAction("E", noop).copy(icon = convert).icon)
    assertNull(named.copy(icon = null).icon)
    assertSame(noop, named.copy(label = "F").onClick)
    assertNotEquals("l'icona conta per l'uguaglianza", FluidViewerInfoAction("G", noop), FluidViewerInfoAction("G", convert, noop))
  }

  // --- Le firme JVM di prima ----------------------------------------------------------------------------------------

  private val cls = FluidViewerInfoAction::class.java
  private val function0 = Function0::class.java

  @Test fun `il costruttore (label, onClick) c'e' ancora sul JVM`() {
    val constructor = cls.getDeclaredConstructor(String::class.java, function0)
    assertTrue(JvmModifier.isPublic(constructor.modifiers))
    val made = constructor.newInstance("Vecchia", noop)
    assertEquals("Vecchia", made.label)
    assertNull(made.icon)
    assertSame(noop, made.onClick)
    // …e quello nuovo, con l'icona in mezzo.
    assertNotNull(cls.getDeclaredConstructor(String::class.java, ImageVector::class.java, function0))
  }

  @Test fun `la copy di prima c'e' ancora sul JVM e non perde l'icona`() {
    val copy = cls.getDeclaredMethod("copy", String::class.java, function0)
    assertEquals(cls, copy.returnType)
    val copied = copy.invoke(FluidViewerInfoAction("A", convert, noop), "B", noop) as FluidViewerInfoAction
    assertEquals("B", copied.label)
    assertSame(convert, copied.icon)
    assertNotNull(cls.getDeclaredMethod("copy\$default", cls, String::class.java, function0, Int::class.javaPrimitiveType,
      Any::class.java))
  }

  @Test fun `component1 e component2 di prima restano sul JVM (la label e la lambda)`() {
    assertEquals(String::class.java, cls.getDeclaredMethod("component1").returnType)
    assertTrue("component2 che dava la lambda c'e' ancora",
      cls.declaredMethods.any { it.name == "component2" && it.returnType == function0 && it.parameterCount == 0 })
    val action = FluidViewerInfoAction("A", convert, noop)
    val legacy = cls.declaredMethods.first { it.name == "component2" && it.returnType == function0 }
    assertSame(noop, legacy.invoke(action))
  }
}
