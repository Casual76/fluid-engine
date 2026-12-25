@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.so2

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.invite.Invite
import dev.antigravity.fluidglass.invite.InviteTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** L'invito da solo, con l'orologio di prova: quando si posa, quante volte, e i suoi tempi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class InvitoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var calls = 0
  private var touches by mutableIntStateOf(0)
  private var held by mutableStateOf(false)
  private var shown by mutableStateOf(true)

  private fun show() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      // Un gesto nuovo a ogni ricomposizione, come fa il guscio: l'invito non deve ripartire per questo.
      if (shown) Invite(InviteGesture(onTouch = { calls++ }) { Offset(100f, 100f + 200f * it) }, touches, held)
    }
  }

  /** Avanza fino a [seconds] dall'inizio. */
  private var at = 0L
  private fun until(seconds: Float) {
    val goal = (seconds * 1000).toLong()
    compose.mainClock.advanceTimeBy(goal - at); at = goal
  }
  private val first = InviteTiming.Quiet
  private val touch = InviteTiming.Touch

  @Test fun `si posa una volta sola per invito, 0,35 secondi dopo che il dito compare`() {
    show()
    until(first + touch - .1f); assertEquals("troppo presto", 0, calls)
    until(first + touch + .15f); assertEquals(1, calls)
    until(first + InviteTiming.Shown + .2f); assertEquals("un invito, una chiamata", 1, calls)
    until(first + InviteTiming.Period + touch - .1f); assertEquals(1, calls)
    until(first + InviteTiming.Period + touch + .15f); assertEquals("il secondo invito", 2, calls)
    until(first + 3 * InviteTiming.Period - .3f); assertEquals(3, calls)
  }

  @Test fun `un tocco prima che si posi e l'invito non chiama niente, e ricomincia ad aspettare`() {
    show()
    until(first + .15f); compose.runOnUiThread { touches++ }
    until(first + 1.2f); assertEquals(0, calls)
    until(first + .15f + first + touch - .1f); assertEquals("aspetta di nuovo da capo", 0, calls)
    until(first + .15f + first + touch + .25f); assertEquals(1, calls)
  }

  @Test fun `con un dito fermo sullo schermo non compare, e aspetta da quando si alza`() {
    show()
    // A fotogrammi fermi nessuno racconta a Compose che lo stato e' cambiato: lo si fa qui.
    until(1f); compose.runOnUiThread { touches++; held = true; Snapshot.sendApplyNotifications() }
    until(1f + 3 * InviteTiming.Period); assertEquals("a dito giu'", 0, calls)
    val up = 1f + 3 * InviteTiming.Period; compose.runOnUiThread { held = false; Snapshot.sendApplyNotifications() }
    until(up + first + touch - .1f); assertEquals(0, calls)
    until(up + first + touch + .25f); assertEquals(1, calls)
  }

  @Test fun `tolto prima che si posi non chiama niente`() {
    show()
    until(first + .15f); compose.runOnUiThread { shown = false }
    until(first + 12f); assertEquals(0, calls)
    assertTrue(!shown)
  }
}
