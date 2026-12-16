package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class R39SavedStateCompatibilityTest {
  private val header = listOf("bozza", 4, 1, "id1")
  private val scope = object : SaverScope { override fun canBeSaved(value: Any) = true }

  private fun legacy(count: Int) {
    val tokens = (1..count).map { FluidToken("id$it", "Nome $it", it % 2 == 0) }
    val saved = header + tokens.flatMap { listOf(it.id, it.label, it.isError) }
    assertEquals(
      FluidTokenFieldValue(tokens, TextFieldValue("bozza", TextRange(4, 1)), "id1"),
      FluidTokenFieldValue.Saver.restore(saved),
    )
  }

  @Test fun bozzaR38SenzaGettoneSelezionato() {
    for (count in listOf(0, 1, 2, 4)) {
      val tokens = (1..count).map { FluidToken("id$it", "Nome $it") }
      val saved = listOf("bozza", 5, 5, "") + tokens.flatMap { listOf(it.id, it.label, false) }
      assertEquals(
        FluidTokenFieldValue(tokens, TextFieldValue("bozza", TextRange(5))),
        FluidTokenFieldValue.Saver.restore(saved),
      )
    }
  }

  @Test fun unGettoneR38() = legacy(1)
  @Test fun quattroGettoniR38ConLunghezzaMultiplaAncheDiQuattro() = legacy(4)

  @Test fun treGettoniR39ConLunghezzaMultiplaAncheDiTre() {
    val value = FluidTokenFieldValue(
      listOf(FluidToken("id1", "Uno"), FluidToken("id2", "Due", true, "Dettaglio"), FluidToken("id3", "Tre")),
      TextFieldValue("bozza", TextRange(4, 1)), "id1",
    )
    val saved = with(FluidTokenFieldValue.Saver) { scope.save(value) }!!
    assertEquals(value, FluidTokenFieldValue.Saver.restore(saved))
  }

  @Test fun salvataggioIlleggibileRiparteVuoto() {
    for (state in listOf(
      "non una lista", emptyList<Any>(), header.take(3), listOf(1, 0, 0, ""),
      listOf("a", -1, 0, ""), listOf("a", 0, 2, ""), listOf("a", "0", 0, ""),
      header + listOf("id1", "Uno"), header + listOf("", "Uno", false),
      header + listOf("id1", "Uno", false, 4), header + listOf("id1", "Uno", false, "", "id2", "Due", 0, ""),
      header + listOf("id1", "Uno", false, null),
    )) assertEquals("Stato: $state", FluidTokenFieldValue(), FluidTokenFieldValue.Saver.restore(state))
  }

  // Il Saver delle date è privato. Verifichiamo il formato scritto su Android senza esporre lo stato del foglio.
  @Suppress("UNCHECKED_CAST")
  private val dates: Saver<Any, Any> get() = Class.forName("dev.antigravity.fluidengine.ui.fluid.DateTimeState")
    .getDeclaredField("Saver").apply { isAccessible = true }.get(null) as Saver<Any, Any>

  private val oldDate = listOf("2026-12-14T13:40", "2026-12", "true", "", "", "false")

  @Test fun laDataR38NonHaAncoraIFlagDiVisibilita() {
    val current = oldDate + listOf("false", "false")
    with(dates) {
      assertEquals(current, scope.save(restore(oldDate)!!))
      val seen = oldDate + listOf("true", "true")
      assertEquals(seen, scope.save(restore(seen)!!))
    }
  }

  @Test fun laDataIlleggibileLasciaReinizializzareIlFoglio() {
    for (state in listOf(
      emptyList<Any>(), oldDate.take(5), oldDate + "true", oldDate + listOf(true, false),
      oldDate.toMutableList().apply { set(0, "data") }, oldDate.toMutableList().apply { set(1, "mese") },
      oldDate.toMutableList().apply { set(3, "istante") }, oldDate.toMutableList().apply { set(4, "fuso") },
    )) assertNull("Stato: $state", dates.restore(state))
  }
}
