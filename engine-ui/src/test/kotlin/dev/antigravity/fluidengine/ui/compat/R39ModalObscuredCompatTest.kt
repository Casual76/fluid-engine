package dev.antigravity.fluidengine.ui.compat

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import org.junit.Assert.assertNotNull
import org.junit.Test

/*
 * R39 · A11-E6 · La variante di `fluidGlassModalObscured` che toglie anche i discendenti si aggiunge accanto alla firma di
 * sempre, che resta com'è (stesso nome, stessi parametri, stesso comportamento). Le app compilano l'engine dai sorgenti:
 * la prova è prima di tutto la compilazione delle due chiamate; poi la riflessione controlla che nel bytecode ci siano
 * tutte e due le firme JVM (`(Modifier, Composer, int)` di sempre e `(Modifier, boolean, Composer, int)` nuova).
 */

@Composable
internal fun ObscuredCallsBeforeR39() {
  Box(Modifier.fluidGlassModalObscured())
}

@Composable
internal fun ObscuredCallsInR39() {
  Box(Modifier.fluidGlassModalObscured(descendants = true))
  Box(Modifier.fluidGlassModalObscured(false))
}

class R39ModalObscuredCompatTest {
  private val host = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostKt")

  @Test fun `la firma di sempre resta nel bytecode`() {
    assertNotNull(host.getMethod("fluidGlassModalObscured", Modifier::class.java, Composer::class.java, Int::class.javaPrimitiveType))
  }

  @Test fun `la variante coi discendenti e' nel bytecode`() {
    assertNotNull(
      host.getMethod(
        "fluidGlassModalObscured", Modifier::class.java, Boolean::class.javaPrimitiveType, Composer::class.java,
        Int::class.javaPrimitiveType,
      ),
    )
  }
}
