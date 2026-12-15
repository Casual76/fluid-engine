package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39-F · Le firme di prima di [FluidChip] (A11-E18 / N-E1: `selectable` in coda), [FluidTokenField] (M-155:
 * `inputFocusRequester` in coda) e [FluidToken] (M-155: `detail` in coda, non più `data class`) restano nel bytecode,
 * pubbliche, con gli stessi descrittori della R38 (`2f13ea06d`): un'app compilata sulla R38 e non ricompilata le trova.
 * Le firme nuove ci sono accanto. In fondo al file, le chiamate scritte per la R38 compilano ancora, senza ambiguità.
 */
class R39ControlsSignatureTest {
  private val controls = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidControlsKt")
  private val tokenField = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidTokenFieldKt")

  /** I parametri veri di un composable: quelli prima del `Composer` che aggiunge il compilatore di Compose. */
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun single(owner: Class<*>, name: String, params: List<Class<*>>, ints: Int): Method {
    val found = owner.declaredMethods.filter { it.name == name && realParams(it) == params }
    assertEquals("$name ${params.map { it.simpleName }}: ${owner.declaredMethods.filter { it.name == name }.map { realParams(it).map { p -> p.simpleName } }}", 1, found.size)
    val method = found.single()
    assertTrue("$name pubblica", java.lang.reflect.Modifier.isPublic(method.modifiers))
    assertTrue("$name statica", java.lang.reflect.Modifier.isStatic(method.modifiers))
    val tail = method.parameterTypes.toList().drop(params.size)
    assertEquals("$name: Composer e $ints int in coda ($tail)", listOf(Composer::class.java) + List(ints) { Int::class.javaPrimitiveType }, tail)
    return method
  }

  private val chipR38: List<Class<*>> = listOf(
    String::class.java, Boolean::class.javaPrimitiveType!!, Function0::class.java, Modifier::class.java,
    Boolean::class.javaPrimitiveType!!, Function2::class.java,
  )

  private val tokenFieldR38: List<Class<*>> = listOf(
    FluidTokenFieldValue::class.java, Function1::class.java, Function2::class.java, Modifier::class.java, String::class.java,
    String::class.java, Set::class.java, Boolean::class.javaPrimitiveType!!, KeyboardOptions::class.java, Function1::class.java,
    List::class.java, Function1::class.java,
  )

  @Test fun `FluidChip ha la firma della R38 e quella con selectable`() {
    // R38: (String, boolean, Function0, Modifier, boolean, Function2, Composer, int, int), descrittore di `javap -s`.
    single(controls, "FluidChip", chipR38, ints = 2)
    single(controls, "FluidChip", chipR38 + Boolean::class.javaPrimitiveType!!, ints = 2)
  }

  @Test fun `FluidTokenField ha la firma della R38 e quella con inputFocusRequester`() {
    single(tokenField, "FluidTokenField", tokenFieldR38, ints = 3)
    single(tokenField, "FluidTokenField", tokenFieldR38 + FocusRequester::class.java, ints = 3)
  }

  @Test fun `FluidToken tiene costruttori, copy e componentN della R38`() {
    val type = FluidToken::class.java
    val string = String::class.java
    val bool = Boolean::class.javaPrimitiveType!!
    val int = Int::class.javaPrimitiveType!!
    val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
    // I costruttori della R38: (String, String, boolean) e quello sintetico dei valori di serie.
    val r38 = type.getConstructor(string, string, bool)
    val r38Default = type.getConstructor(string, string, bool, int, marker)
    type.getConstructor(string, string, bool, string)
    // copy e copy$default della R38.
    val copy = type.getMethod("copy", string, string, bool)
    val copyDefault = type.getMethod("copy\$default", type, string, string, bool, int, Any::class.java)
    assertTrue(java.lang.reflect.Modifier.isStatic(copyDefault.modifiers))
    type.getMethod("copy", string, string, bool, string)
    assertEquals(string, type.getMethod("component1").returnType)
    assertEquals(string, type.getMethod("component2").returnType)
    assertEquals(bool, type.getMethod("component3").returnType)
    assertEquals(string, type.getMethod("component4").returnType)
    assertEquals(string, type.getMethod("getId").returnType)
    assertEquals(string, type.getMethod("getLabel").returnType)
    assertEquals(bool, type.getMethod("isError").returnType)

    // Il comportamento delle firme di prima: detail nullo, e la copy di prima tiene il detail del gettone.
    val old = r38.newInstance("a", "Anna", true) as FluidToken
    assertNull(old.detail)
    assertEquals(FluidToken("a", "Anna", isError = true), old)
    val defaulted = r38Default.newInstance("a", "Anna", false, 0b100, null) as FluidToken
    assertFalse(defaulted.isError)
    val withDetail = FluidToken("a", "Anna", detail = "anna@" + "esempio.it")
    val copied = copy.invoke(withDetail, "b", "Anna", true) as FluidToken
    assertEquals(FluidToken("b", "Anna", true, "anna@" + "esempio.it"), copied)
    val copiedDefault = copyDefault.invoke(null, withDetail, null, "Bea", false, 0b101, null) as FluidToken
    assertEquals(FluidToken("a", "Bea", false, "anna@" + "esempio.it"), copiedDefault)
  }

  @Test fun `FluidToken si comporta come la data class di prima, e conta anche detail`() {
    val token = FluidToken("a", "Anna", true)
    val (id, label, error) = token
    assertEquals(Triple("a", "Anna", true), Triple(id, label, error))
    assertEquals(FluidToken("a", "Anna", true), token)
    assertEquals(FluidToken("a", "Anna", true).hashCode(), token.hashCode())
    assertEquals(token.copy(isError = false), FluidToken("a", "Anna"))
    assertEquals("FluidToken(id=a, label=Anna, isError=true, detail=null)", token.toString())
    val withDetail = token.copy(detail = "anna@" + "esempio.it")
    assertNotEquals(token, withDetail)
    assertEquals("anna@esempio.it", withDetail.component4())
    assertEquals(withDetail, withDetail.copy(isError = true))
    // L'ID vuoto resta vietato, come prima.
    assertTrue(runCatching { FluidToken("", "x") }.exceptionOrNull() is IllegalArgumentException)
  }

  @Test fun `TalkBack legge nome e detail, o solo il nome`() {
    assertEquals("Anna", fluidTokenSpokenLabel(FluidToken("a", "Anna")))
    assertEquals("Anna", fluidTokenSpokenLabel(FluidToken("a", "Anna", detail = " ")))
    assertEquals("Anna, anna@esempio.it", fluidTokenSpokenLabel(FluidToken("a", "Anna", detail = "anna@" + "esempio.it")))
  }

  @Test fun `il Saver del campo tiene anche detail`() {
    val original = FluidTokenFieldValue(listOf(
      FluidToken("a", "Anna", false, "anna@" + "esempio.it"),
      FluidToken("b", "nessuno@", true),
    ))
    val scope = object : SaverScope { override fun canBeSaved(value: Any) = true }
    val saved = with(FluidTokenFieldValue.Saver) { scope.save(original) }!!
    assertEquals(original, FluidTokenFieldValue.Saver.restore(saved))
  }

  @Test fun `le parole del tasto in corso nelle due lingue`() {
    assertEquals("In corso", FluidControlStrings.of(FluidLanguage.Italian).inProgress)
    assertEquals("In progress", FluidControlStrings.of(FluidLanguage.English).inProgress)
    assertEquals(FluidControlStrings.english(), FluidControlStrings.of(FluidLanguage.English))
    assertEquals(FluidControlStrings(), FluidControlStrings.of(FluidLanguage.Italian))
  }
}

/**
 * Controllo di compilazione sorgente: le chiamate scritte per la R38 (posizionali, con la lambda finale per l'icona del
 * chip e per `onSuggestionClick`, nominate) compilano senza ambiguità contro le firme nuove, e le nuove chiamate anche.
 */
@Composable
@Suppress("unused")
internal fun R39ControlsSourceCompatibilityChecks(value: FluidTokenFieldValue) {
  FluidChip("Filtro", false, {})
  FluidChip("Filtro", true, {}, Modifier, true, null)
  FluidChip("Filtro", true, {}) { FluidIcon(FluidIcons.Close, null) }
  FluidChip(label = "Apri", selected = false, onClick = {}, selectable = false)
  FluidChip("Apri", false, {}, Modifier, true, null, false)
  FluidTokenField(value, {}, { _, _ -> null })
  FluidTokenField(value, {}, { _, _ -> null }, Modifier, "A", null, setOf(','), true, KeyboardOptions.Default, null, emptyList(), {})
  FluidTokenField(value, {}, { _, _ -> null }, label = "A") { suggestion -> suggestion.id }
  val focus = remember { FocusRequester() }
  FluidTokenField(value, {}, { _, _ -> null }, inputFocusRequester = focus)
}

/** Le chiamate della R38 a [FluidToken] compilano ancora: posizionali, nominate, destrutturazione e `copy`. */
@Suppress("unused")
internal fun r39TokenSourceCompatibilityChecks(): List<Any> {
  val token = FluidToken("a", "Anna", true)
  val (id, label, error) = token
  return listOf(
    FluidToken("a", "Anna"), FluidToken(id = "a", label = "Anna", isError = false), token.copy(label = "Bea"),
    token.copy("b", "Bea", false), id, label, error,
  )
}
