package dev.antigravity.fluidengine.ui.fluid.action

import androidx.compose.runtime.Composer
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · FY-68 (Fluidify). `FluidActionButton(onCancel = …)`: mentre il lavoro si vede, il tasto può essere interrotto. Qui
 * le regole pure (quando si può interrompere, che faccia ha, che parola dice TalkBack) e le firme della R38, che restano
 * nel bytecode. Il comportamento nell'albero è in `R39FY68ActionButtonCancelTest` della galleria.
 */
class R39FY68ActionButtonCancelRulesTest {

  private val working = FluidActionState.Working(progress = null)
  private val withProgress = FluidActionState.Working(progress = { 0.4f })

  // ---- quando si può interrompere ----

  @Test fun `si interrompe un lavoro che si vede, nei preset che lo mostrano`() {
    for (preset in listOf(FluidActionPreset.Send, FluidActionPreset.Save, FluidActionPreset.Download, FluidActionPreset.Upload)) {
      assertTrue("$preset indeterminato", fluidActionCancellable(preset, working))
      assertTrue("$preset con avanzamento", fluidActionCancellable(preset, withProgress))
    }
  }

  @Test fun `in pausa si interrompe ancora`() {
    assertTrue(fluidActionCancellable(FluidActionPreset.Download, FluidActionState.Working(progress = { 0.3f }, paused = true)))
  }

  @Test fun `sotto soglia il lavoro non si vede e il tocco non interrompe - un doppio tocco non annulla appena partito`() {
    assertFalse(fluidActionCancellable(FluidActionPreset.Save, FluidActionState.Working(null, pending = true)))
  }

  @Test fun `copia e preferito non mostrano il lavoro - niente da interrompere`() {
    assertFalse(fluidActionCancellable(FluidActionPreset.Copy, working))
    assertFalse(fluidActionCancellable(FluidActionPreset.Favorite, working))
    assertFalse(fluidActionCancellable(FluidActionPreset.favorite(selected = true), working))
  }

  @Test fun `negli altri stati non c'è niente da interrompere`() {
    for (state in listOf(FluidActionState.Idle, FluidActionState.Succeeded, FluidActionState.Failed, FluidActionState.Cancelled)) {
      assertFalse("$state", fluidActionCancellable(FluidActionPreset.Download, state))
    }
  }

  // ---- la faccia ----

  @Test fun `la faccia interrompibile è l'anello con il segno di stop al posto di icona e cifre`() {
    val plain = fluidActionFace(FluidActionPreset.Download, withProgress)
    assertTrue("senza onCancel le cifre sono nell'anello", plain.digits)
    assertFalse(plain.stop)
    val stop = plain.asStop()
    assertTrue(stop.stop)
    assertNull("niente icona sotto lo stop", stop.icon)
    assertFalse("niente cifre sotto lo stop", stop.digits)
    assertEquals("l'anello resta, è lui il riscontro", plain.ring, stop.ring)
    assertEquals(plain.paused, stop.paused)
    // Una faccia con lo stop non è la stessa di quella senza: il tasto le scambia, non le confonde.
    assertNotEquals(plain, stop)
  }

  @Test fun `la faccia di riposo non ha mai lo stop`() {
    assertFalse(fluidActionFace(FluidActionPreset.Download, FluidActionState.Idle).stop)
    assertFalse(fluidActionFace(FluidActionPreset.Save, working).stop)
  }

  // ---- la parola nuova ----

  @Test fun `la parola di TalkBack per interrompere è nelle liste della lingua`() {
    assertEquals("Interrompi", FluidActionLabels().stop)
    assertEquals("Interrompi", FluidActionLabels.of(FluidLanguage.Italian).stop)
    assertEquals("Stop", FluidActionLabels.english().stop)
    assertEquals("Stop", FluidActionLabels.of(FluidLanguage.English).stop)
    assertSame("la stessa istanza per la stessa lingua", FluidActionLabels.of(FluidLanguage.English), FluidActionLabels.of(FluidLanguage.English))
  }

  @Test fun `un'app con la sua lingua passa la sua parola e le altre restano`() {
    val french = FluidActionLabels.english().copy(stop = "Arrêter")
    assertEquals("Arrêter", french.stop)
    assertEquals(FluidActionLabels.english().send, french.send)
  }

  // ---- compatibilità: le firme della R38 ----

  private val labels = FluidActionLabels::class.java

  @Test fun `FluidActionLabels tiene il costruttore, copy e i componenti della R38`() {
    val percent = Function1::class.java
    val words = FluidActionWords::class.java
    val old = listOf(words, words, words, words, words, words, words, percent)
    assertTrue("costruttore a otto parametri della R38: ${labels.constructors.map { it.parameterTypes.toList() }}",
      labels.constructors.any { it.parameterTypes.toList() == old })
    assertTrue("costruttore con i valori di serie della R38 (maschera): ${labels.declaredConstructors.map { it.parameterTypes.toList() }}",
      labels.declaredConstructors.any { c ->
        val p = c.parameterTypes.toList()
        p.take(8) == old && p.size == 10 && p[8] == Int::class.javaPrimitiveType
      })
    assertNotNull("copy della R38", labels.declaredMethods.firstOrNull { it.name == "copy" && it.parameterTypes.toList() == old })
    assertNotNull("copy\$default della R38", labels.declaredMethods.firstOrNull {
      it.name == "copy\$default" && it.parameterTypes.toList().drop(1).take(8) == old && it.parameterTypes.size == 11
    })
    for (n in 1..8) assertNotNull("component$n", labels.declaredMethods.firstOrNull { it.name == "component$n" })
    // La parola nuova è l'ultima: i componenti di prima non si spostano.
    assertEquals(String::class.java, labels.getDeclaredMethod("component9").returnType)
  }

  private fun assertNotNull(message: String, value: Any?) = org.junit.Assert.assertNotNull(message, value)

  private val owner = Class.forName("dev.antigravity.fluidengine.ui.fluid.action.FluidActionButtonKt")

  /** I parametri veri di un composable: quelli prima del `Composer` che aggiunge il compilatore di Compose. */
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  @Test fun `la firma della R38 di FluidActionButton resta nel bytecode e la nuova porta onCancel in coda`() {
    val buttons = owner.declaredMethods.filter { it.name == "FluidActionButton" }
    val r38Params = buttons.map { realParams(it) }.filter { it.size == 10 }
    assertEquals("una sola firma con i dieci parametri della R38: ${buttons.map { realParams(it) }}", 1, r38Params.size)
    val old = r38Params.single()
    assertEquals(FluidActionPreset::class.java, old[0])
    assertEquals(FluidActionState::class.java, old[1])
    assertEquals(Function0::class.java, old[2])
    val next = buttons.map { realParams(it) }.filter { it.size == 11 && it.take(10) == old }
    assertEquals("la firma nuova ha lo stesso inizio e onCancel in coda: ${buttons.map { realParams(it) }}", 1, next.size)
    assertEquals("onCancel è una lambda senza parametri", Function0::class.java, next.single()[10])
    // La firma della R38 resta pubblica e statica: un binario compilato sulla R38 la chiama così.
    val method = buttons.single { realParams(it) == old }
    assertTrue(java.lang.reflect.Modifier.isPublic(method.modifiers))
    assertTrue(java.lang.reflect.Modifier.isStatic(method.modifiers))
  }
}
