package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import java.lang.reflect.Method
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · M-151. Il foglio data/ora e le ruote cambiano dentro, non fuori: le firme JVM di prima restano com'erano, cosi' un'app
 * compilata sulla R38 e non ricompilata trova ancora i suoi metodi (`NoSuchMethodError` altrimenti, alla prima apertura).
 */
class R39M151SignatureTest {
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun methods(file: String, name: String): List<Method> =
    Class.forName("dev.antigravity.fluidengine.ui.fluid.$file").declaredMethods.filter { it.name == name }

  @Test
  fun `FluidDateTimeSheet ha ancora i 13 parametri della R38, nello stesso ordine`() {
    val r38 = listOf(
      java.lang.Boolean.TYPE, Function0::class.java, Function1::class.java, List::class.java, Instant::class.java,
      Instant::class.java, Instant::class.java, ZoneId::class.java, Clock::class.java, Locale::class.java,
      java.lang.Boolean.TYPE, String::class.java, String::class.java,
    )
    val found = methods("FluidDateTimeSheetKt", "FluidDateTimeSheet").filter { realParams(it) == r38 }
    assertEquals("un solo metodo con la firma R38: ${methods("FluidDateTimeSheetKt", "FluidDateTimeSheet").map { realParams(it) }}", 1, found.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(found.single().modifiers))
    assertTrue(java.lang.reflect.Modifier.isStatic(found.single().modifiers))
  }

  @Test
  fun `FluidTimeWheel ha ancora i 9 parametri della R38, nello stesso ordine`() {
    val r38 = listOf(
      LocalTime::class.java, Function1::class.java, Modifier::class.java, java.lang.Boolean.TYPE, Locale::class.java,
      Integer.TYPE, String::class.java, String::class.java, java.lang.Boolean.TYPE,
    )
    val found = methods("FluidWheelPresetsKt", "FluidTimeWheel").filter { realParams(it) == r38 }
    assertEquals("un solo metodo con la firma R38: ${methods("FluidWheelPresetsKt", "FluidTimeWheel").map { realParams(it) }}", 1, found.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(found.single().modifiers))
  }

  @Test
  fun `FluidWheelPicker a colonne e a una colonna restano come nella R38`() {
    val one = methods("FluidWheelPickerKt", "FluidWheelPicker").map { realParams(it) }
    assertTrue("una colonna (10 parametri): $one", one.any { it.size == 10 && it.first() == Integer.TYPE })
    assertTrue("colonne (3 parametri): $one", one.any { it == listOf(List::class.java, Modifier::class.java, java.lang.Boolean.TYPE) })
  }

  @Test
  fun `le classi pubbliche del foglio tengono costruttore, copy e componentN di prima`() {
    val option = FluidQuickTimeOption("a", Instant.EPOCH)
    assertEquals(FluidQuickTimeOption("a", Instant.EPOCH, null), option)
    assertEquals(Instant.EPOCH, option.component2())
    val selection = FluidDateTimeSelection(Instant.EPOCH, ZoneId.of("UTC"))
    assertEquals(selection, selection.copy())
    assertEquals(ZoneId.of("UTC"), selection.component2())
  }
}
