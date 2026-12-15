package dev.antigravity.fluidengine.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidFileStatus
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import java.lang.reflect.Method
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39-G · le firme che le app hanno già compilato restano nel bytecode, e le chiamate di prima compilano ancora.
 *
 * - `FluidEmptyState` (FY-76): `detail` diventa `String?` (stesso descrittore JVM). `centered` **non** va in coda, perché
 *   l'ultimo parametro è la lambda dell'illustrazione e `FluidEmptyState(t, d) { … }` non compilerebbe più: per chi vuole
 *   centrare ci sono due overload nuovi con `centered` prima dell'illustrazione; i due di prima restano così come sono.
 * - `FluidMetricTile` (FY-77): `locale` in coda; la firma di prima resta come nascosta.
 * - `FluidInlineMessage` (M-153): `statusIcon` in coda; la firma di prima resta come nascosta.
 * - `FluidFileTile` (M-156): `statusText` in coda; la firma R37 (con `contentPadding`) resta come nascosta, come quella R36.
 */
class R39ComponentsSignatureTest {
  private val theme = Class.forName("dev.antigravity.fluidengine.ui.theme.FluidComponentsKt")
  private val fileTile = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidFileTileKt")

  private val bool = Boolean::class.javaPrimitiveType!!

  /** I parametri veri di un composable: quelli prima del `Composer` che aggiunge il compilatore di Compose. */
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun methods(owner: Class<*>, name: String): List<Method> = owner.declaredMethods.filter { it.name == name }

  private fun assertHasPublicStatic(owner: Class<*>, name: String, params: List<Class<*>>) {
    val found = methods(owner, name).filter { realParams(it) == params }
    assertEquals("un solo metodo $name($params): ${methods(owner, name).map { realParams(it) }}", 1, found.size)
    val method = found.single()
    assertTrue("$name pubblico", java.lang.reflect.Modifier.isPublic(method.modifiers))
    assertTrue("$name statico", java.lang.reflect.Modifier.isStatic(method.modifiers))
    // Il `Composer` e le maschere restano dopo i parametri veri: e' il descrittore che un'app gia' compilata chiama.
    val all = method.parameterTypes.toList()
    assertEquals(Composer::class.java, all[params.size])
    assertTrue("dopo il Composer solo int: ${all.drop(params.size + 1)}", all.drop(params.size + 1).all { it == Int::class.javaPrimitiveType })
  }

  // --- FluidEmptyState (FY-76) ---------------------------------------------------------------------------------------

  @Test
  fun `FluidEmptyState tiene le due firme di prima, con detail che puo essere nullo`() {
    val s = String::class.java
    val illustration = Function2::class.java
    assertHasPublicStatic(theme, "FluidEmptyState", listOf(s, s, Modifier::class.java, illustration))
    assertHasPublicStatic(theme, "FluidEmptyState", listOf(s, s, s, Function0::class.java, Modifier::class.java, illustration))
  }

  @Test
  fun `FluidEmptyState ha i due overload con centered, prima dell'illustrazione`() {
    val s = String::class.java
    val illustration = Function2::class.java
    assertHasPublicStatic(theme, "FluidEmptyState", listOf(s, s, Modifier::class.java, bool, illustration))
    assertHasPublicStatic(theme, "FluidEmptyState", listOf(s, s, s, Function0::class.java, Modifier::class.java, bool, illustration))
  }

  // --- FluidMetricTile (FY-77) ---------------------------------------------------------------------------------------

  private val metricOld = listOf(
    String::class.java, String::class.java, String::class.java, Modifier::class.java, FluidTone::class.java,
    Function0::class.java, bool, bool,
  )

  @Test
  fun `FluidMetricTile tiene la firma di prima e ha quella nuova con locale in coda`() {
    assertHasPublicStatic(theme, "FluidMetricTile", metricOld)
    assertHasPublicStatic(theme, "FluidMetricTile", metricOld + Locale::class.java)
  }

  // --- FluidInlineMessage (M-153) ------------------------------------------------------------------------------------

  private val messageOld = listOf(
    String::class.java, Modifier::class.java, String::class.java, FluidTone::class.java, Function0::class.java,
    Function0::class.java, String::class.java, Function2::class.java, bool,
  )

  @Test
  fun `FluidInlineMessage tiene la firma di prima e ha quella nuova con statusIcon in coda`() {
    assertHasPublicStatic(theme, "FluidInlineMessage", messageOld)
    assertHasPublicStatic(theme, "FluidInlineMessage", messageOld + bool)
  }

  // --- FluidFileTile (M-156) -----------------------------------------------------------------------------------------

  private val fileR36 = listOf(
    String::class.java, Function0::class.java, Modifier::class.java, String::class.java, java.lang.Long::class.java,
    FluidFileStatus::class.java, Function0::class.java, Function0::class.java, Function0::class.java,
    Function2::class.java, Function2::class.java, Locale::class.java,
  )

  @Test
  fun `FluidFileTile tiene le firme R36 e R37 e ha quella nuova con statusText in coda`() {
    assertHasPublicStatic(fileTile, "FluidFileTile", fileR36)
    assertHasPublicStatic(fileTile, "FluidFileTile", fileR36 + PaddingValues::class.java)
    assertHasPublicStatic(fileTile, "FluidFileTile", fileR36 + PaddingValues::class.java + String::class.java)
  }

  // --- I colori dei toni (M-157) -------------------------------------------------------------------------------------

  @Test
  fun `i colori dei toni sono pubblici`() {
    val owner = Class.forName("dev.antigravity.fluidengine.ui.theme.FluidToneColorsKt")
    assertTrue(methods(owner, "fluidToneColors").isNotEmpty())
    assertTrue(methods(owner, "fluidToneColor").isNotEmpty())
    assertTrue(methods(owner, "fluidToneColorsFor").any { java.lang.reflect.Modifier.isPublic(it.modifiers) })
  }
}

/**
 * Controllo di compilazione sorgente: le chiamate scritte per la R38 compilano senza ambiguita' contro le firme nuove, e le
 * chiamate nuove (senza `detail`, con `centered`, con `locale`, con `statusIcon`, con `statusText`) anche.
 */
@Composable
@Suppress("unused")
internal fun R39ComponentsSourceCompatibilityChecks() {
  // --- FluidEmptyState: le chiamate di prima, una per una (anche quelle di Compat307SourceTest) ---
  FluidEmptyState("Vuoto", "Niente qui")
  FluidEmptyState("Vuoto", "Niente qui", Modifier)
  FluidEmptyState("Vuoto", "Niente qui", Modifier, null)
  FluidEmptyState("Vuoto", "Niente qui") { Box(Modifier) }
  FluidEmptyState("Vuoto", "Niente qui", Modifier) { Box(Modifier) }
  FluidEmptyState(title = "Vuoto", detail = "Niente qui", illustration = { Box(Modifier) })
  FluidEmptyState("Errore", "Non e' andata", "Riprova", {})
  FluidEmptyState("Errore", "Non e' andata", "Riprova", {}, Modifier)
  FluidEmptyState("Errore", "Non e' andata", "Riprova", {}, Modifier, null)
  FluidEmptyState("Errore", "Non e' andata", "Riprova", {}) { Box(Modifier) }
  FluidEmptyState(title = "Errore", detail = "Non e' andata", actionLabel = "Riprova", onAction = {})
  // --- FluidEmptyState: le chiamate nuove ---
  FluidEmptyState("Vuoto")
  FluidEmptyState("Vuoto", null)
  FluidEmptyState(title = "Vuoto", detail = null, modifier = Modifier)
  FluidEmptyState("Vuoto", centered = true)
  FluidEmptyState("Vuoto", "Niente qui", centered = true)
  FluidEmptyState("Vuoto", "Niente qui", Modifier, true)
  FluidEmptyState("Vuoto", "Niente qui", centered = true) { Box(Modifier) }
  FluidEmptyState("Errore", actionLabel = "Riprova", onAction = {})
  FluidEmptyState("Errore", null, "Riprova", {})
  FluidEmptyState("Errore", "Non e' andata", "Riprova", {}, Modifier, true)
  FluidEmptyState("Errore", "Non e' andata", "Riprova", {}, centered = true)
  FluidEmptyState("Errore", "Non e' andata", "Riprova", {}, centered = true) { Box(Modifier) }

  // --- FluidMetricTile ---
  FluidMetricTile("Spazio", "92%", "quasi pieno")
  FluidMetricTile("Spazio", "92%", "quasi pieno", Modifier, FluidTone.Warning, {}, true, false)
  FluidMetricTile(label = "Spazio", value = "92%", detail = "quasi pieno", tone = FluidTone.Warning, glass = true)
  FluidMetricTile("Spazio", "92%")
  FluidMetricTile("Spazio", "92%", null)
  FluidMetricTile("Spazio", "92%", tone = FluidTone.Info)
  FluidMetricTile("Spazio", "92%", "quasi pieno", locale = Locale.forLanguageTag("tr"))

  // --- FluidInlineMessage ---
  FluidInlineMessage("Una cosa")
  FluidInlineMessage("Una cosa", Modifier, "Titolo", FluidTone.Warning, null, null, null, null, false)
  FluidInlineMessage(message = "Una cosa", title = "Titolo", tone = FluidTone.Danger, onClick = {}, action = "Apri", glass = true)
  FluidInlineMessage(message = "Una cosa", leading = { Box(Modifier) })
  FluidInlineMessage(message = "Una cosa", statusIcon = false)
  FluidInlineMessage("Una cosa", Modifier, null, FluidTone.Info, null, null, null, null, false, false)

  // --- FluidFileTile ---
  FluidFileTile("a.pdf", {})
  FluidFileTile("a.pdf", {}, Modifier, "application/pdf", 1_200L, FluidFileStatus.Ready, null, null, null, null, null, Locale.ITALIAN)
  FluidFileTile("a.pdf", {}, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp))
  FluidFileTile(
    "a.pdf", {}, Modifier, "application/pdf", 1_200L, FluidFileStatus.Ready, null, null, null, null, null, Locale.ITALIAN,
    PaddingValues(0.dp),
  )
  FluidFileTile("a.pdf", {}, statusText = "Pronto: parte con la mail")
  FluidFileTile(name = "a.pdf", onClick = {}, status = FluidFileStatus.Failed, onRetry = {}, statusText = "Non partito")

  // --- I colori dei toni ---
  val colors = fluidToneColors()
  val warning = colors.warning
  val byTone = fluidToneColor(FluidTone.Danger)
  warning.color
  warning.onColor
  warning.container
  warning.onContainer
  byTone.color
  colors[FluidTone.Info].color
}
