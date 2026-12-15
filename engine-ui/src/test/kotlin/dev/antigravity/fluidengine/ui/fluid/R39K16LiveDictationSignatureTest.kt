package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import java.io.File
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39 · K-16 (Fluid Keyboard) · `FluidLiveDictationText` prende `processing` e `processingLabel` in coda, senza
 * rompere chi è compilato contro la R38: la firma R38 (10 parametri veri, più `Composer` e le maschere) resta nel
 * bytecode, nascosta al sorgente; la parola nuova per TalkBack sta nelle stringhe del componente, in inglese e in
 * italiano. Il comportamento coi pixel è in `R39K16LiveDictationShineTest` (sample).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39K16LiveDictationSignatureTest {
  private val owner = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationTextKt")

  /**
   * I 10 parametri veri della R38: `haloColor` è un `Color` (un `long`), `latestWord` un `TextRange?` (la classe in
   * scatola). Il nome del metodo ha il suffisso delle classi in linea (`FluidLiveDictationText-…`).
   */
  private val r38Params: List<Class<*>> = listOf(
    String::class.java, Long::class.javaPrimitiveType!!, Function0::class.java, Modifier::class.java, TextRange::class.java,
    FluidLiveDictationColors::class.java, TextStyle::class.java, Boolean::class.javaPrimitiveType!!,
    Boolean::class.javaPrimitiveType!!, String::class.java,
  )

  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun texts(): List<Method> =
    owner.declaredMethods.filter { it.name == "FluidLiveDictationText" || it.name.startsWith("FluidLiveDictationText-") }

  @Test fun `la firma R38 resta nel bytecode, pubblica, statica, nascosta, con Composer e maschere`() {
    val r38 = texts().filter { realParams(it) == r38Params }
    assertEquals("un solo metodo con la firma R38: ${texts().map { "${it.name}${realParams(it)}" }}", 1, r38.size)
    val method = r38.single()
    assertTrue(java.lang.reflect.Modifier.isPublic(method.modifiers))
    assertTrue(java.lang.reflect.Modifier.isStatic(method.modifiers))
    val all = method.parameterTypes.toList()
    assertEquals(Composer::class.java, all[r38Params.size])
    val tail = all.drop(r38Params.size + 1)
    assertTrue("dopo il Composer solo int: $tail", tail.size >= 2 && tail.all { it == Int::class.javaPrimitiveType })
    assertEquals(DeprecationLevel.HIDDEN, method.getAnnotation(Deprecated::class.java)?.level)
  }

  @Test fun `la firma nuova porta processing e processingLabel in coda`() {
    val next = texts().filter { realParams(it) == r38Params + Boolean::class.javaPrimitiveType!! + String::class.java }
    assertEquals("un solo metodo con la firma nuova: ${texts().map { "${it.name}${realParams(it)}" }}", 1, next.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(next.single().modifiers))
    assertNull("la firma nuova non è deprecata", next.single().getAnnotation(Deprecated::class.java))
  }

  /**
   * Le prove di `engine-ui` girano senza le risorse Android (niente `includeAndroidResources` nel modulo): qui si leggono
   * i due file delle stringhe del componente. Che TalkBack la dica davvero lo prova `R39K16LiveDictationShineTest`.
   */
  @Test fun `la parola nuova per TalkBack e' nelle stringhe del componente, in inglese e in italiano`() {
    fun word(folder: String): String? {
      val file = File("src/main/res/$folder/fluid_live_dictation.xml")
      assertTrue("manca ${file.absolutePath}", file.isFile)
      return Regex("""<string name="fluid_live_dictation_processing">([^<]*)</string>""").find(file.readText())
        ?.groupValues?.get(1)
    }
    assertEquals("processing", word("values"))
    assertEquals("in elaborazione", word("values-it"))
  }

  @Test fun `il passaggio della luce e la pausa sono numeri dell'engine, piu' lenti della parola nuova`() {
    assertTrue(FluidLiveDictationDefaults.ShineMillis > FluidLiveDictationDefaults.LatestWordMillis)
    assertTrue(FluidLiveDictationDefaults.ShinePauseMillis in 1 until FluidLiveDictationDefaults.ShineMillis)
  }
}
