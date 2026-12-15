package dev.antigravity.fluidengine.ui.compat

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import dev.antigravity.fluidengine.ui.fluid.FluidImageViewerStrings
import dev.antigravity.fluidengine.ui.fluid.FluidPinchColumnsState
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGridLabels
import dev.antigravity.fluidengine.ui.fluid.FluidReorderState
import dev.antigravity.fluidengine.ui.fluid.FluidReorderStrings
import dev.antigravity.fluidengine.ui.fluid.FluidZoomState
import java.lang.reflect.Method
import java.lang.reflect.Modifier as Jvm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39-K (FY-69, A11-E24, A11-E25) · I parametri nuovi stanno in coda, con un valore di serie, e le firme JVM della R38
 * restano nel bytecode (nascoste a chi compila, presenti per chi è già compilato): `fluidReorderable` (lista e griglia)
 * senza `longPressToLift`, `fluidPinchColumns` senza `contentDescription`, `fluidZoomable` senza `contentDescription`,
 * `FluidImageViewer` senza `pageDescription`, e il costruttore e la `copy` di `FluidReorderStrings` senza `handle`.
 */
class R39KSignatureTest {
  private fun owner(name: String) = Class.forName("dev.antigravity.fluidengine.ui.fluid.$name")

  /** I parametri veri di un composable: quelli prima del `Composer` che aggiunge il compilatore di Compose. */
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  /** Il metodo pubblico e statico [name] (anche col nome storpiato dalle classi in linea) con questi parametri veri. */
  private fun single(owner: Class<*>, name: String, params: List<Class<*>>): Method {
    val candidates = owner.declaredMethods.filter { it.name == name || it.name.startsWith("$name-") }
    val found = candidates.filter { realParams(it) == params }
    assertEquals("un solo $name${params.map { it.simpleName }}: ${candidates.map { m -> realParams(m).map { it.simpleName } }}",
      1, found.size)
    val method = found.single()
    assertTrue(Jvm.isPublic(method.modifiers))
    assertTrue(Jvm.isStatic(method.modifiers))
    val tail = method.parameterTypes.toList().drop(params.size)
    assertEquals("dopo i parametri veri il Composer: $tail", Composer::class.java, tail.first())
    assertTrue("poi solo int (changed e maschere): $tail", tail.drop(1).isNotEmpty() && tail.drop(1).all { it == Int::class.javaPrimitiveType })
    return method
  }

  private val bool = Boolean::class.javaPrimitiveType!!

  @Test
  fun `fluidReorderable - la firma R38 resta, la nuova ha longPressToLift in coda`() {
    val kt = owner("FluidReorderableKt")
    for (scope in listOf(LazyItemScope::class.java, LazyGridItemScope::class.java)) {
      val r38 = listOf(scope, FluidReorderState::class.java, Any::class.java, bool, Shape::class.java, FluidReorderStrings::class.java)
      single(kt, "fluidReorderable", r38)
      single(kt, "fluidReorderable", r38 + bool)
    }
    single(kt, "fluidReorderHandle", listOf(Modifier::class.java, FluidReorderState::class.java, Any::class.java, bool,
      FluidReorderStrings::class.java))
  }

  @Test
  fun `fluidPinchColumns - la firma R38 resta, la nuova ha contentDescription in coda`() {
    val kt = owner("FluidPinchColumnsKt")
    val r38 = listOf(Modifier::class.java, FluidPinchColumnsState::class.java, LazyListState::class.java, List::class.java,
      FluidPreviewGridLabels::class.java)
    single(kt, "fluidPinchColumns", r38)
    single(kt, "fluidPinchColumns", r38 + String::class.java)
  }

  @Test
  fun `fluidZoomable e FluidImageViewer - le firme R38 restano, le nuove hanno il nome in piu`() {
    val kt = owner("FluidImageViewerKt")
    val zoomR38 = listOf(Modifier::class.java, FluidZoomState::class.java, java.lang.Float::class.java, bool,
      Function0::class.java, FluidImageViewerStrings::class.java)
    single(kt, "fluidZoomable", zoomR38)
    single(kt, "fluidZoomable", zoomR38 + String::class.java)

    // FluidImageViewer: `background` è un `Color?` (in scatola), `page` una lambda composable (Function3).
    val color = Class.forName("androidx.compose.ui.graphics.Color")
    val head = listOf(bool, Function0::class.java, Modifier::class.java, Int::class.javaPrimitiveType!!,
      Int::class.javaPrimitiveType!!, Function1::class.java, Function2::class.java, Float::class.javaPrimitiveType!!,
      Function1::class.java, FluidImageViewerStrings::class.java, color)
    single(kt, "FluidImageViewer", head + Function3::class.java)
    // La nuova: `pageDescription` prima di `page`, che resta l'ultima per la lambda in coda.
    single(kt, "FluidImageViewer", head + Function2::class.java + Function3::class.java)
  }

  @Test
  fun `FluidReorderStrings - costruttore e copy di prima restano, il nome della maniglia ha le due lingue`() {
    val type = FluidReorderStrings::class.java
    val string = String::class.java
    val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
    type.getConstructor(string, string)
    type.getConstructor(string, string, Int::class.javaPrimitiveType, marker)
    type.getConstructor()
    type.getConstructor(string, string, string)
    type.getMethod("copy", string, string)
    type.getMethod("copy", string, string, string)
    type.getMethod("component1")
    type.getMethod("component2")
    type.getMethod("component3")

    assertEquals("Riordina", FluidReorderStrings().handle)
    assertEquals("Reorder", FluidReorderStrings.english().handle)
    assertNotEquals(FluidReorderStrings().handle, FluidReorderStrings.english().handle)
    // Le parole di prima non cambiano.
    assertEquals("Sposta prima", FluidReorderStrings().moveBefore)
    assertEquals("Move later", FluidReorderStrings.english().moveAfter)
  }
}
