package dev.antigravity.fluidglass.so3

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.op1.VetroSulPc
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il luogo dentro la scheda torna dopo che la scheda e' uscita dallo schermo. Android butta il disegno di un nodo che per un fotogramma non
 * si vede: la scheda, tornando su, restava con la sola sabbia. Sabbia e vetro veri, shader sul PC.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class], qualifiers = "it-w360dp-h780dp-port-xhdpi")
class LuogoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val fine by lazy { Fine(compose) }
  private var glass: VetroSulPc? = null

  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  /** Una griglia di punti nel mezzo della scheda, dove ci sono solo il luogo e il velo. */
  private fun middle(): IntArray {
    fine.frames(6)
    val shot = Banco.look(compose.activity.window, compose.mainClock)
    val card = fine.card
    val points = IntArray(64) { i ->
      shot.getPixel((card.left + card.width * (.2f + .6f * (i % 8) / 7f)).toInt(), (card.top + card.height * (.35f + .25f * (i / 8) / 7f)).toInt())
    }
    shot.recycle()
    return points
  }

  private fun apart(a: IntArray, b: IntArray) =
    a.indices.sumOf { abs(Color.red(a[it]) - Color.red(b[it])) + abs(Color.green(a[it]) - Color.green(b[it])) + abs(Color.blue(a[it]) - Color.blue(b[it])) } / a.size

  @Test fun `dopo essere uscita dallo schermo la scheda ha ancora il suo luogo`() {
    glass = VetroSulPc()
    fine.world = {
      val context = LocalContext.current; val density = LocalDensity.current
      remember { SandWorld(density.density, Stage.largeText(density.fontScale), context.assets) { null } }
    }
    fine.show(hour = 17.4f)
    val before = middle()
    val bottom = fine.card.bottom
    assertTrue("la pagina si scorre abbastanza: ${fine.scrollMax} su $bottom", fine.scrollMax > bottom)
    // Di colpo, come quando la porta via il lettore di schermo: nessun fotogramma a meta'.
    fine.scrollTo(fine.scrollMax); Banco.look(compose.activity.window, compose.mainClock).recycle()
    fine.scrollTo(0f)
    val after = middle()
    assertTrue("il luogo non e' tornato: differenza ${apart(before, after)}", apart(before, after) < 12)
  }
}
