package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composer
import java.lang.reflect.Method
import java.lang.reflect.Modifier as JavaModifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · FY-67 (Fluidify) · `tint: GlassTint? = null` su `FluidGlassIconButton` (i due overload) e su
 * `FluidGlassButtonGroup`, per un tasto sopra una foto (`GlassDefaults.controlTintOnPhoto()`).
 *
 * La tinta va subito prima del contenuto: il contenuto resta l'ultimo parametro, quindi la lambda in coda di chi chiama
 * continua a essere il contenuto. Le firme della R38 restano nel bytecode, nascoste, per chi è già compilato e non si
 * ricompila: qui ci sono tutte e due, e la nuova è la vecchia con un `GlassTint` in più davanti al contenuto.
 */
class R39FY67SignatureTest {
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  /** Le firme pubbliche di [name] in [file]; un nome con un parametro `value` (Dp) ha il suffisso del compilatore. */
  private fun composables(file: String, name: String): List<List<Class<*>>> =
    Class.forName("dev.antigravity.fluidengine.ui.fluid.$file").declaredMethods
      .filter { (it.name == name || it.name.startsWith("$name-")) && JavaModifier.isPublic(it.modifiers) }
      .map(::realParams)

  private fun assertTintedTwin(all: List<List<Class<*>>>, what: String) {
    val tinted = all.filter { GlassTint::class.java in it }
    val plain = all.filter { GlassTint::class.java !in it }
    assertEquals("$what: una firma nuova per ogni firma di prima ($all)", plain.size, tinted.size)
    for (old in plain) {
      val twin = old.dropLast(1) + GlassTint::class.java + old.last()
      assertTrue("$what: la firma nuova di $old ha la tinta davanti al contenuto ($all)", twin in tinted)
    }
  }

  @Test fun `FluidGlassIconButton - due overload di prima e due con la tinta`() {
    val all = composables("FluidGlassControlsKt", "FluidGlassIconButton")
    assertEquals("due overload di prima e due nuovi: $all", 4, all.size)
    assertTintedTwin(all, "FluidGlassIconButton")
    // L'overload con la taglia e quello con la misura: il secondo parametro distingue.
    assertTrue(all.any { it[1] == Float::class.javaPrimitiveType })
    assertTrue(all.any { it.contains(FluidGlassSize::class.java) })
  }

  @Test fun `FluidGlassButtonGroup - la firma di prima e quella con la tinta`() {
    val all = composables("FluidGlassButtonGroupKt", "FluidGlassButtonGroup")
    assertEquals("la firma di prima e quella nuova: $all", 2, all.size)
    assertTintedTwin(all, "FluidGlassButtonGroup")
  }
}
