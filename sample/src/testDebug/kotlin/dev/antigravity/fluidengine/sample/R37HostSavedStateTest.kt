package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Revisione della R37, quarto giro · **Una pagina tolta mentre era coperta perde il suo stato salvato, anche dopo una
 * rotazione o con un host annidato rifatto.**
 *
 * `FluidPageHost` toglie lo stato salvato di una pagina (i suoi `rememberSaveable`: lo scorrimento, il testo, lo strumento
 * del visore) quando la pagina esce dalla pila. Le chiavi da togliere le teneva in un `remember`: dopo una rotazione, o con
 * un host annidato rifatto (la pagina che lo contiene coperta e poi tornata), l'elenco ripartiva vuoto, e una pagina tolta
 * mentre era coperta non perdeva mai lo stato. Rimessa con la stessa chiave, ritrovava quello di una visita vecchia (qui
 * un contatore a 5 invece che a 0). Succedeva dalla 3.0 (uguale su `2fec5dda` ed `e0466b46`). Ora l'elenco si salva con
 * lo stato: le chiavi stanno già nel `Bundle`, le salva il `SaveableStateHolder`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
class R37HostSavedStateTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var stack by mutableStateOf(listOf("home"))
  private var outer by mutableStateOf(listOf("home", "P"))
  private var seen = -1
  private var bump: () -> Unit = {}

  private fun write(block: () -> Unit) {
    compose.runOnIdle {
      block()
      Snapshot.sendApplyNotifications()
    }
    compose.waitForIdle()
  }

  @Composable
  private fun Counter() {
    var n by rememberSaveable { mutableIntStateOf(0) }
    SideEffect {
      seen = n
      bump = { n += 5 }
    }
    Text("n=$n")
  }

  private val content: @Composable () -> Unit = {
    FluidTheme(settings = remember { EngineSettings() }) {
      FluidPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }) { p ->
        if (p == "p") Counter() else Text("Pagina $p")
      }
    }
  }

  /** `home → p (contatore a 5) → a → b`, poi (rotazione) la pila a `[home]` e di nuovo `[home, p]`: il contatore della p rimessa. */
  private fun reopened(rotate: Boolean): Int {
    compose.setContent(content)
    compose.waitForIdle()
    write { stack = listOf("home", "p") }
    write { bump() }
    assertEquals(5, seen)
    write { stack = listOf("home", "p", "a", "b") }
    if (rotate) {
      compose.activityRule.scenario.recreate()
      compose.setContent(content)
      compose.waitForIdle()
    }
    write { stack = listOf("home") }
    seen = -1
    write { stack = listOf("home", "p") }
    return seen
  }

  @Test fun `la pagina tolta da coperta e rimessa riparte da capo`() =
    assertEquals("la pagina rimessa è una visita nuova", 0, reopened(rotate = false))

  @Test fun `anche dopo una rotazione`() =
    assertEquals("dopo la rotazione la pagina rimessa ritrovava lo stato vecchio", 0, reopened(rotate = true))

  @Test fun `anche con un host annidato rifatto`() {
    stack = listOf("x")
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidPageHost(stack = outer, onBack = { outer = outer.dropLast(1) }) { o ->
          if (o == "P") {
            FluidPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }) { i ->
              if (i == "p") Counter() else Text("Interna $i")
            }
          } else {
            Text("Esterna $o")
          }
        }
      }
    }
    compose.waitForIdle()
    write { stack = listOf("x", "p") }
    write { bump() }
    write { stack = listOf("x", "p", "y", "z") }
    // La pagina che contiene l'host interno, coperta e poi tornata: l'host interno è rifatto.
    write { outer = listOf("home", "P", "a", "b") }
    write { outer = listOf("home", "P") }
    write { stack = listOf("x") }
    seen = -1
    write { stack = listOf("x", "p") }
    assertEquals("con l'host interno rifatto la pagina rimessa ritrovava lo stato vecchio", 0, seen)
  }
}
