@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextMenuController
import dev.antigravity.fluidengine.ui.fluid.FluidDisabledReasonBubbleTag
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · E-144 (Archive, F8.6b): una voce di menu spenta che dice perche'. `FluidContextAction(enabled = false,
 * disabledReason = …)`:
 *
 * - la voce resta spenta (attenuata, «disattivato» per TalkBack) e TalkBack legge anche il motivo (`stateDescription`);
 * - il tocco sulla voce **e** il rilascio del dito che ha aperto il menu sopra di lei mostrano il motivo in un fumetto
 *   dell'engine ([FluidDisabledReasonBubbleTag]) e non chiamano mai `onClick`;
 * - il menu resta aperto mentre il motivo e' a schermo: il fumetto se ne va da solo dopo qualche secondo, al tocco dopo o
 *   quando il menu si chiude;
 * - senza motivo, come prima: niente fumetto, niente `onClick`, il menu resta aperto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class R39E144MenuReasonTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val reason = "Serve la connessione"
  private lateinit var menu: FluidContextMenuController
  private var copied = 0
  private var deleted = 0
  private var moved = 0

  /**
   * L'aptica del menu, registrata e poi passata a quella vera del tema: il colpo del rifiuto dice che la scelta ha preso
   * la strada del motivo, e la vibrazione vera resta sulla strada come sul telefono.
   */
  private val played = mutableListOf<FluidHapticEvent>()
  private fun recording(real: FluidHaptics): FluidHaptics = object : FluidHaptics {
    override val engine: FluidHapticEngine get() = real.engine
    override fun play(event: FluidHapticEvent) {
      played += event
      real.play(event)
    }
  }

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun step(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun actions(extra: Int): List<FluidContextAction> = buildList {
    add(FluidContextAction("Elimina", enabled = false, disabledReason = reason) { deleted++ })
    add(FluidContextAction("Copia") { copied++ })
    add(FluidContextAction("Sposta", enabled = false) { moved++ })
    repeat(extra) { add(FluidContextAction("Voce $it") {}) }
  }

  private fun show(extra: Int = 0) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }, systemBars = false) {
        val modals = rememberFluidGlassModalHostState()
        val real = LocalFluidHaptics.current
        val haptics = remember(real) { recording(real) }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals, LocalFluidHaptics provides haptics) {
          Box(Modifier.fillMaxSize().testTag("radice")) {
            menu = rememberFluidContextMenu(actions = { actions(extra) })
            Box(
              Modifier
                .padding(start = 48.dp, top = 120.dp)
                .size(220.dp, 72.dp)
                .fluidContextMenuAnchor(menu)
                .pointerInput(menu) { detectTapGestures(onLongPress = { menu.open() }) }
                .background(Color.Gray)
                .testTag("elemento"),
            )
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    step(320)
  }

  /** Disegna la finestra una volta, come fa il telefono a ogni fotogramma: Robolectric disegna solo quando la si copia. */
  private fun drawWindow() {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, {},
        Handler(Looper.getMainLooper()))
    }
    compose.waitForIdle()
  }

  /**
   * Il menu aperto senza dito (TalkBack, un altro bersaglio). In Robolectric le voci arrivano piu' tardi che col dito
   * (dopo il primo secondo, gia' sulla base `2f13ea06d`), e l'ancora registra la sua faccia al primo disegno dopo il
   * sollevamento: le si aspetta disegnando la finestra a ogni passo, come fa il telefono a ogni fotogramma.
   */
  private fun openWithoutFinger() {
    compose.runOnIdle { assertTrue(menu.open()) }
    var waited = 0
    while (compose.onAllNodesWithText("Copia").fetchSemanticsNodes().isEmpty()) {
      assertTrue("il menu aperto senza dito compare entro 4 s", waited < 4000)
      drawWindow()
      step(100)
      waited += 100
    }
    // Le voci ci sono: il menu finisce di nascere (fermo, la mappa delle voci torna l'identita') prima del tocco.
    repeat(6) {
      drawWindow()
      step(250)
    }
  }

  /**
   * Il dito si solleva. Il motivo lo scrive la scelta, fuori dalla composizione: sul telefono la modifica arriva alla
   * composizione da sola al fotogramma dopo. In Robolectric, dalla seconda prova della stessa sessione in poi, ci arriva solo
   * quando qualcuno manda le notifiche delle modifiche (misurato: `show` chiamato, il fumetto mai ricomposto in 320 ms; con
   * le notifiche mandate, il fumetto al fotogramma dopo). Le si manda qui, come in `DataTypeActionsTest`.
   */
  private fun release() {
    page.performTouchInput { up() }
    Snapshot.sendApplyNotifications()
  }

  private fun row(label: String): SemanticsNode = compose.onAllNodesWithText(label).fetchSemanticsNodes().single()

  // Il fumetto e' un `Popup`, un'altra radice: il dito passa dalla radice della pagina (il riquadro «radice»), non da onRoot().
  private val page get() = compose.onNodeWithTag("radice")
  private fun local(root: Offset): Offset = root - page.fetchSemanticsNode().boundsInRoot.topLeft

  /** Lo stato del menu e del dito, nei messaggi: se una prova cade, dice perche'. */
  private var lastTap = ""

  private fun tap(label: String) {
    val at = local(row(label).boundsInRoot.center)
    page.performTouchInput { down(at) }
    step(48)
    val pressed = compose.runOnIdle {
      val s = menu.entry.selection
      "dito=${s.owner} accesa=${s.hovered} sceglibili=${s.geometry?.enabled}"
    }
    val before = played.size
    release()
    step(320)
    lastTap = "tocco su «$label» a $at: $pressed; poi aperto=${compose.runOnIdle { menu.isOpen }} " +
      "copia=$copied elimina=$deleted sposta=$moved fumetti=${bubbles()} aptica=${played.drop(before)}"
  }

  private fun bubbles(): Int = compose.onAllNodesWithTag(FluidDisabledReasonBubbleTag, useUnmergedTree = true).fetchSemanticsNodes().size
  private fun reasonShown(): Boolean = compose.onAllNodesWithText(reason, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  @Test fun `il tocco su una voce spenta col motivo mostra il motivo e non chiama onClick`() {
    show()
    openWithoutFinger()
    assertFalse("prima del tocco niente fumetto", reasonShown())
    tap("Elimina")
    assertTrue("il motivo si vede ($lastTap)", reasonShown())
    assertEquals("un fumetto", 1, bubbles())
    assertTrue("col colpo del rifiuto ($lastTap)", FluidHapticEvent.Reject in played)
    assertEquals("onClick non parte", 0, deleted)
    assertTrue("il menu resta aperto mentre il motivo e' a schermo", compose.runOnIdle { menu.isOpen })
  }

  @Test fun `il rilascio del dito sopra la voce spenta mostra il motivo e non chiama onClick`() {
    show()
    val start = local(compose.onNodeWithTag("elemento").fetchSemanticsNode().boundsInRoot.center)
    page.performTouchInput { down(start) }
    step(900)
    assertTrue("la pressione lunga apre il menu", compose.runOnIdle { menu.isOpen })
    val target = local(row("Elimina").boundsInRoot.center)
    for (i in 1..6) {
      val p = start + (target - start) * (i / 6f)
      page.performTouchInput { moveTo(p, delayMillis = 0) }
      step(32)
    }
    release()
    step(320)
    assertTrue("il motivo si vede", reasonShown())
    assertTrue("col colpo del rifiuto", FluidHapticEvent.Reject in played)
    assertEquals("onClick non parte", 0, deleted)
    assertTrue("il menu resta aperto", compose.runOnIdle { menu.isOpen })
  }

  @Test fun `senza motivo come prima, niente fumetto e niente onClick`() {
    show()
    openWithoutFinger()
    tap("Sposta")
    assertEquals("niente fumetto", 0, bubbles())
    assertFalse("e niente colpo del rifiuto ($lastTap)", FluidHapticEvent.Reject in played)
    assertEquals("onClick non parte", 0, moved)
    assertTrue("il menu resta aperto, come prima", compose.runOnIdle { menu.isOpen })
  }

  @Test fun `TalkBack legge disattivato e il motivo`() {
    show()
    openWithoutFinger()
    val off = row("Elimina")
    assertTrue("la voce col motivo e' spenta per TalkBack", SemanticsProperties.Disabled in off.config)
    assertEquals("e porta il motivo nello stato", reason, off.config.getOrNull(SemanticsProperties.StateDescription))
    val plain = row("Sposta")
    assertTrue(SemanticsProperties.Disabled in plain.config)
    assertNull("senza motivo nessuno stato in piu'", plain.config.getOrNull(SemanticsProperties.StateDescription))
    val on = row("Copia")
    assertFalse(SemanticsProperties.Disabled in on.config)
  }

  @Test fun `il fumetto se ne va da solo e quando il menu si chiude`() {
    show()
    openWithoutFinger()
    tap("Elimina")
    assertTrue("il motivo si vede ($lastTap)", reasonShown())
    step(8000)
    assertFalse("dopo qualche secondo il fumetto se ne va", reasonShown())
    assertTrue("e il menu e' ancora aperto", compose.runOnIdle { menu.isOpen })
    tap("Elimina")
    assertTrue("si rivede al tocco dopo ($lastTap)", reasonShown())
    tap("Copia")
    step(600)
    assertEquals("una voce accesa fa la sua azione", 1, copied)
    assertFalse("il menu si chiude", compose.runOnIdle { menu.isOpen })
    assertFalse("e il fumetto se ne va con lui", reasonShown())
  }

  @Config(qualifiers = "w412dp-h520dp-xhdpi")
  @Test fun `nel menu che scorre il tocco sulla voce col motivo mostra il motivo`() {
    show(extra = 18)
    openWithoutFinger()
    assertTrue(
      "il pannello scorre",
      compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty(),
    )
    tap("Elimina")
    assertTrue("il motivo si vede", reasonShown())
    assertEquals("onClick non parte", 0, deleted)
    assertTrue(compose.runOnIdle { menu.isOpen })
  }
}
