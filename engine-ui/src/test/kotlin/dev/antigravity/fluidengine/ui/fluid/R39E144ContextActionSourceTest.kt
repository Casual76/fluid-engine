package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · E-144 · Le chiamate a `FluidContextAction` come le scrivono le app, prima e dopo `disabledReason`, e cosa resta della
 * vecchia `data class` ora che la classe tiene a mano `copy`, `componentN`, `equals`, `hashCode` e `toString` (come
 * `FluidSearchSpec`, M-144).
 */
class R39E144ContextActionSourceTest {

  /** Le forme della R38 e della 3.x: per nome, a sette per posizione, con la lambda in coda, con dieci per posizione e la coda. */
  private fun asBefore(log: MutableList<String>): List<FluidContextAction> = listOf(
    FluidContextAction("Sette", null, false, true, false, false, { log += "sette" }),
    FluidContextAction(label = "Nomi", icon = null, destructive = false, enabled = true, startsSection = false, selected = false, onClick = { log += "nomi" }),
    FluidContextAction("Coda") { log += "coda" },
    FluidContextAction("Coda", Icons.Rounded.Delete, destructive = true) { log += "distruttiva" },
    FluidContextAction("Dieci", null, false, true, false, false, "Sotto", emptyList(), false, null) { log += "dieci" },
    // Undici per posizione, con la lambda dentro le parentesi: la tiene viva il costruttore a undici della R38.
    FluidContextAction("Parentesi", null, false, true, false, false, null, emptyList(), false, null, { log += "parentesi" }),
    FluidContextAction(
      label = "Undici", icon = null, destructive = false, enabled = true, startsSection = true, selected = false, subtitle = null,
      children = emptyList(), keepsMenuOpen = false, leading = FluidContextLeading.Dot(Color.Red), onClick = { log += "undici" },
    ),
  )

  @Test fun `le chiamate di prima compilano e restano l'azione di sempre, senza motivo`() {
    val log = mutableListOf<String>()
    val actions = asBefore(log)
    actions.forEach { it.onClick() }
    assertEquals(listOf("sette", "nomi", "coda", "distruttiva", "dieci", "parentesi", "undici"), log)
    actions.forEach { assertNull("${it.label}: di serie nessun motivo", it.disabledReason) }
    assertEquals("Sotto", actions[4].subtitle)
  }

  @Test fun `il motivo si passa per nome e la lambda in coda resta l'azione`() {
    var hits = 0
    val off = FluidContextAction("Elimina", enabled = false, disabledReason = "Serve la connessione") { hits++ }
    assertEquals("Serve la connessione", off.disabledReason)
    assertFalse(off.enabled)
    off.onClick()
    assertEquals("la lambda in coda e' ancora onClick", 1, hits)
    // Anche con tutti gli undici per nome e il dodicesimo nuovo.
    val all = FluidContextAction(
      label = "Tutti", icon = null, destructive = false, enabled = false, startsSection = false, selected = false,
      subtitle = null, children = emptyList(), keepsMenuOpen = false, leading = null, disabledReason = "Perche' no",
      onClick = { hits++ },
    )
    assertEquals("Perche' no", all.disabledReason)
  }

  @Test fun `copy, componentN, equals, hashCode e toString come una data class`() {
    val onClick = {}
    val action = FluidContextAction("X", null, false, true, false, false, onClick)
    val off = action.copy(enabled = false, disabledReason = "Motivo")
    assertEquals("Motivo", off.disabledReason)
    assertTrue(off.onClick === onClick)
    assertEquals("copy senza argomenti e' uguale", action, action.copy())
    assertEquals(action.hashCode(), action.copy().hashCode())
    assertFalse("il motivo conta nell'uguaglianza", off == off.copy(disabledReason = "Altro"))
    assertFalse(action == action.copy(subtitle = "Sotto"))
    assertFalse(action == action.copy(leading = FluidContextLeading.Dot(Color.Red)))
    // La destrutturazione a undici e' quella della R38: l'undicesimo e' ancora l'azione.
    val (label, icon, destructive, enabled, starts, selected, subtitle, children, keeps, leading, eleventh) = off
    assertEquals("X", label)
    assertNull(icon)
    assertFalse(destructive)
    assertFalse(enabled)
    assertFalse(starts)
    assertFalse(selected)
    assertNull(subtitle)
    assertTrue(children.isEmpty())
    assertFalse(keeps)
    assertNull(leading)
    assertTrue("component11 e' onClick", eleventh === onClick)
    assertEquals("component12 e' il motivo", "Motivo", off.component12())
    assertTrue(off.toString(), off.toString().startsWith("FluidContextAction(label=X,"))
    assertTrue(off.toString(), off.toString().contains("disabledReason=Motivo"))
  }
}
