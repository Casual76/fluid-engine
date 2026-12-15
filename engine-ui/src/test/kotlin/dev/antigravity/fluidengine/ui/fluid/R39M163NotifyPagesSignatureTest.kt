package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCenter
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · M-163 (Pampa Mail, ENG-F6-02). `FluidNotificationSettingsPage` e `FluidNotificationHealthPage` prendono in coda
 * `ambient`, `glass`, `footer` e `contentMaxWidth`, senza rompere chi è già compilato contro la R38: le firme JVM di prima
 * (parametri veri, più `Composer` e le maschere dei valori di serie) restano nel bytecode, e le chiamate scritte per la R38
 * compilano ancora, senza ambiguità, contro le nuove.
 */
class R39M163NotifyPagesSignatureTest {
  private val owner = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidNotifyPagesKt")

  private val boolean = Boolean::class.javaPrimitiveType!!

  /** I parametri veri della R38 delle impostazioni. */
  private val settingsR38: List<Class<*>> = listOf(
    FluidNotifyCenter::class.java, Function0::class.java, Modifier::class.java, Function0::class.java, Function0::class.java,
    FluidNotifyPageLabels::class.java,
  )

  /** I parametri veri della R38 della salute. */
  private val healthR38: List<Class<*>> = listOf(
    FluidNotifyCenter::class.java, Function0::class.java, Modifier::class.java, FluidNotifyPageLabels::class.java,
  )

  /** In coda: `ambient`, `glass`, `footer` e `contentMaxWidth` (un `Dp` è un `float` nel bytecode). */
  private val tail: List<Class<*>> = listOf(FluidAmbient::class.java, boolean, Function1::class.java, Float::class.javaPrimitiveType!!)

  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  /** Il nome col segno del `Dp` (`...-1a2b3c`) o senza: conta il prefisso. */
  private fun pages(name: String): List<Method> = owner.declaredMethods.filter { it.name == name || it.name.startsWith("$name-") }

  private fun checkOld(name: String, params: List<Class<*>>) {
    val old = pages(name).filter { realParams(it) == params }
    assertEquals("un solo metodo con la firma R38: ${pages(name).map { realParams(it) }}", 1, old.size)
    val method = old.single()
    assertEquals("la firma R38 ha il nome di sempre, senza segno", name, method.name)
    assertTrue(java.lang.reflect.Modifier.isPublic(method.modifiers))
    assertTrue(java.lang.reflect.Modifier.isStatic(method.modifiers))
    val all = method.parameterTypes.toList()
    assertEquals(Composer::class.java, all[params.size])
    val after = all.drop(params.size + 1)
    assertTrue("dopo il Composer solo int (changed e maschera): $after", after.size >= 2 && after.all { it == Int::class.javaPrimitiveType })
  }

  private fun checkNew(name: String, params: List<Class<*>>) {
    val next = pages(name).filter { realParams(it) == params + tail }
    assertEquals("un solo metodo con la firma nuova: ${pages(name).map { realParams(it) }}", 1, next.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(next.single().modifiers))
  }

  @Test
  fun `la firma R38 di FluidNotificationSettingsPage resta nel bytecode`() = checkOld("FluidNotificationSettingsPage", settingsR38)

  @Test
  fun `la firma R38 di FluidNotificationHealthPage resta nel bytecode`() = checkOld("FluidNotificationHealthPage", healthR38)

  @Test
  fun `la firma nuova delle impostazioni porta ambient, glass, footer e contentMaxWidth in coda`() =
    checkNew("FluidNotificationSettingsPage", settingsR38)

  @Test
  fun `la firma nuova della salute porta ambient, glass, footer e contentMaxWidth in coda`() =
    checkNew("FluidNotificationHealthPage", healthR38)
}

/**
 * Controllo di compilazione sorgente: le chiamate scritte per la R38 (per nome, per posizione, con la lambda in coda e
 * senza) compilano senza ambiguità contro le firme nuove, e le chiamate nuove anche.
 */
@Composable
@Suppress("unused")
internal fun R39M163NotifyPagesSourceCompatibilityChecks(center: FluidNotifyCenter) {
  // Come nella R38.
  FluidNotificationSettingsPage(center = center, onBack = {})
  FluidNotificationSettingsPage(center, null, Modifier, { }, { }, FluidNotifyPageLabels())
  FluidNotificationSettingsPage(center = center, onBack = null, onOpenUpcoming = {}, onOpenHealth = {}, labels = FluidNotifyPageLabels.english())
  FluidNotificationHealthPage(center = center, onBack = {})
  FluidNotificationHealthPage(center, null, Modifier, FluidNotifyPageLabels())
  // Con le novita'.
  val footer: LazyListScope.() -> Unit = { item(key = "piede") { Text("Versione 1") } }
  FluidNotificationSettingsPage(center = center, onBack = {}, ambient = null, glass = true, footer = footer, contentMaxWidth = 520.dp)
  FluidNotificationHealthPage(center = center, onBack = {}, ambient = null, glass = true, footer = footer, contentMaxWidth = 520.dp)
}
