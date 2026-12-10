package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.lang.reflect.Method
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · P-09 (Pampa Mail). `FluidFileTile` prende `contentPadding`, in coda, senza rompere chi è già compilato contro la
 * R36: la sua firma JVM (12 parametri veri, più `Composer` e le maschere dei valori di serie) resta nel bytecode, e le
 * chiamate scritte per la R36 compilano ancora, senza ambiguità, contro la nuova.
 */
class R37FileTileSignatureTest {
  private val owner = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidFileTileKt")

  /** I 12 parametri veri della R36, nell'ordine: `sizeBytes` è un `Long?`, le lambda sono `Function0` e `Function2`. */
  private val r36Params: List<Class<*>> = listOf(
    String::class.java, Function0::class.java, Modifier::class.java, String::class.java, java.lang.Long::class.java,
    FluidFileStatus::class.java, Function0::class.java, Function0::class.java, Function0::class.java,
    Function2::class.java, Function2::class.java, Locale::class.java,
  )

  /** I parametri veri di un composable: quelli prima del `Composer` che aggiunge il compilatore di Compose. */
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun tiles(name: String): List<Method> = owner.declaredMethods.filter { it.name == name }

  @Test
  fun `la firma R36 di FluidFileTile resta nel bytecode, pubblica e statica`() {
    val r36 = tiles("FluidFileTile").filter { realParams(it) == r36Params }
    assertEquals("un solo metodo con la firma R36: ${tiles("FluidFileTile").map { realParams(it) }}", 1, r36.size)
    val method = r36.single()
    assertTrue(java.lang.reflect.Modifier.isPublic(method.modifiers))
    assertTrue(java.lang.reflect.Modifier.isStatic(method.modifiers))
  }

  @Test
  fun `la firma R36 ha ancora Composer e le maschere dopo i parametri veri`() {
    // Compose non genera un `FluidFileTile$default` a parte: i valori di serie passano da una maschera `int` in coda al
    // metodo stesso, insieme ai `$changed` (uno ogni 10 parametri). Un'app compilata sulla R36 e non ricompilata chiama
    // proprio questo descrittore: se cambia, cade con `NoSuchMethodError` alla prima tessera.
    val r36 = tiles("FluidFileTile").single { realParams(it) == r36Params }
    val all = r36.parameterTypes.toList()
    assertEquals(Composer::class.java, all[r36Params.size])
    val tail = all.drop(r36Params.size + 1)
    assertTrue("dopo il Composer solo int (changed e maschera): $tail", tail.size >= 2 && tail.all { it == Int::class.javaPrimitiveType })
  }

  @Test
  fun `la firma nuova porta contentPadding in coda, dopo locale`() {
    val next = tiles("FluidFileTile").filter { realParams(it) == r36Params + PaddingValues::class.java }
    assertEquals("un solo metodo con la firma nuova: ${tiles("FluidFileTile").map { realParams(it) }}", 1, next.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(next.single().modifiers))
  }

  @Test
  fun `il valore di serie di contentPadding e il 16 e 12 dp di prima`() {
    val padding = FluidFileTileDefaults.ContentPadding
    assertEquals(PaddingValues(horizontal = 16.dp, vertical = 12.dp), padding)
    for (direction in LayoutDirection.values()) {
      assertEquals(16.dp, padding.calculateLeftPadding(direction))
      assertEquals(16.dp, padding.calculateRightPadding(direction))
    }
    assertEquals(12.dp, padding.calculateTopPadding())
    assertEquals(12.dp, padding.calculateBottomPadding())
    // Le costanti di R36 non si toccano (le tiene anche `R36FControlsAndScrollTest`).
    assertEquals(padding.calculateTopPadding(), FluidFileTileVerticalPadding)
    assertEquals(padding.calculateLeftPadding(LayoutDirection.Ltr), FluidFileTileHorizontalPadding)
  }
}

/**
 * Controllo di compilazione sorgente: le chiamate scritte per la R36 (senza argomenti in più, tutte posizionali fino a
 * `locale`, nominate) compilano senza ambiguità contro la firma nuova, e la nuova chiamata con `contentPadding` anche.
 */
@Composable
@Suppress("unused")
internal fun R37FileTileSourceCompatibilityChecks() {
  FluidFileTile("a.pdf", {})
  FluidFileTile("a.pdf", {}, Modifier, "application/pdf", 1_200L, FluidFileStatus.Ready, null, null, null, null, null, Locale.ITALIAN)
  FluidFileTile(name = "a.pdf", onClick = {}, status = FluidFileStatus.Failed, onRetry = {}, onRemove = {})
  FluidFileTile("a.pdf", {}, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp))
}
