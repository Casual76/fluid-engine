package dev.antigravity.fluidengine.sample.activity

import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidOutsideTouch
import dev.antigravity.fluidengine.ui.fluid.FluidPresentationMode
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHost
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.101 (E-76) · L'opzione [FluidOutsideTouch]: `PassThrough` rimette il comportamento prima di F8.101 (il gesto fuori chiude
 * il compito e arriva anche alla pagina), `Dismiss` (di serie) lo tiene per sé. Indietro e TalkBack chiudono e raggiungono
 * la card come prima, nei due modi. Usa l'API nuova: sulla base non compila.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-xhdpi")
class F8p101OutsideTouchOptionTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val page = F8p101Page()

  private fun folder(activities: FluidActivityHostState, touch: FluidOutsideTouch) =
    compose.f8p101Folder(page, activities) { state, content ->
      FluidActivityHost(state, cardOutsideTouch = touch) { content() }
    }

  @Test fun `tablet - con PassThrough il tocco fuori chiude la card e arriva al tasto sotto, come prima`() {
    val activities = FluidActivityHostState()
    folder(activities, FluidOutsideTouch.PassThrough)
    val commands = compose.f8p101Publish(activities)
    compose.f8p101OpenCard(activities)
    compose.f8p101Tap("Pausa")
    assertEquals("«Pausa» agisce", 1, commands.paused)
    assertEquals("e la riga sotto no (F8.95)", emptyList<Int>(), page.rowTaps)
    compose.f8p101Tap("Elimina")
    assertFalse("il tocco fuori chiude la card", activities.expanded)
    assertEquals("e arriva anche a «Elimina»", 1, page.deleted)
  }

  @Test fun `tablet - con PassThrough uno scorrimento fuori scorre la lista e la card resta aperta`() {
    val activities = FluidActivityHostState()
    folder(activities, FluidOutsideTouch.PassThrough)
    compose.f8p101Publish(activities)
    compose.f8p101OpenCard(activities)
    val before = compose.f8p101RowTop(12)
    compose.onNodeWithTag("riga-12", useUnmergedTree = true).performTouchInput {
      swipeUp(startY = centerY, endY = centerY - 600f, durationMillis = 300)
    }
    compose.f8p101Settle()
    assertNotEquals("la lista è scorsa", before, compose.f8p101RowTop(12), 1f)
    assertTrue("e la card è ancora aperta", activities.expanded)
  }

  private fun backClosesTheCard(touch: FluidOutsideTouch) {
    val activities = FluidActivityHostState()
    folder(activities, touch)
    compose.f8p101Publish(activities)
    compose.f8p101OpenCard(activities)
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.f8p101Settle(1_200)
    assertFalse("$touch: Indietro chiude la card", activities.expanded)
    assertEquals("$touch: e non tocca la pagina", 0, page.deleted)
  }

  @Test fun `tablet - Indietro chiude la card di serie`() = backClosesTheCard(FluidOutsideTouch.Dismiss)

  @Test fun `tablet - Indietro chiude la card con PassThrough`() = backClosesTheCard(FluidOutsideTouch.PassThrough)

  /**
   * Con TalkBack la card resta un compito parallelo: i suoi comandi rispondono all'azione di TalkBack, la pagina sotto resta
   * nell'albero e raggiungibile (le sue azioni passano dall'accessibilità, non dal dito), e Indietro chiude la card.
   */
  @Test fun `tablet - con TalkBack di serie la card e la pagina si raggiungono, e Indietro chiude la card`() {
    val manager = ApplicationProvider.getApplicationContext<android.content.Context>()
      .getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
    lateinit var view: View
    val activities = FluidActivityHostState()
    compose.f8p101Folder(page, activities) { state, content ->
      view = LocalView.current
      FluidActivityHost(state) { content() }
    }
    val commands = compose.f8p101Publish(activities)
    compose.f8p101OpenCard(activities)

    compose.onNodeWithText("Pausa").performSemanticsAction(SemanticsActions.OnClick)
    compose.f8p101Settle()
    assertEquals("l'azione di TalkBack su «Pausa» agisce", 1, commands.paused)

    val provider = checkNotNull(view.accessibilityNodeProvider) { "il fornitore di accessibilità di Compose" }
    val row = compose.onNodeWithTag("riga-12", useUnmergedTree = true).fetchSemanticsNode()
    val info = checkNotNull(provider.createAccessibilityNodeInfo(row.id)) { "la riga è nell'albero di TalkBack" }
    assertTrue("la riga sotto la card aperta è raggiungibile", info.isVisibleToUser)
    compose.onNodeWithText("Elimina").performSemanticsAction(SemanticsActions.OnClick)
    compose.f8p101Settle()
    assertEquals("l'azione di TalkBack su un tasto della pagina arriva, come prima", 1, page.deleted)

    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.f8p101Settle(1_200)
    assertFalse("Indietro chiude la card", activities.expanded)
  }

  @Test fun `tablet - con PassThrough un popover parallelo lascia passare il tocco fuori`() {
    val open = mutableStateOf(false)
    var anchor: Rect? = null
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            Box(
              Modifier.align(Alignment.TopCenter).padding(top = 160.dp).size(120.dp, 44.dp)
                .onGloballyPositioned { anchor = it.boundsInRoot() },
            )
            page.DeleteButton(this)
            FluidGlassModalPortal(
              visible = open.value,
              onDismissRequest = { open.value = false },
              origin = { anchor },
              presentation = FluidGlassModalPresentation.Popover,
              outsideTouch = FluidOutsideTouch.PassThrough,
            ) {
              FluidButton("Uno", onClick = {}, modifier = Modifier.padding(16.dp))
            }
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    compose.f8p101Settle()
    open.value = true
    compose.f8p101Settle()
    compose.f8p101Tap("Elimina")
    assertFalse("il tocco fuori chiude il popover", open.value)
    assertEquals("e arriva a «Elimina»", 1, page.deleted)
  }

  /**
   * Un popover parallelo sopra un altro modale (F8.95): di serie il tocco sul modale sotto chiude il popover e basta; con
   * PassThrough chiude il popover e arriva al modale sotto. La pagina, coperta dal modale, non riceve niente nei due modi.
   */
  private fun overAnotherModal(touch: FluidOutsideTouch) {
    run {
      var pageTaps = 0
      var baseTaps = 0
      val base = mutableStateOf(false)
      val pop = mutableStateOf(false)
      var anchor: Rect? = null
      var baseOrigin: Rect? = null
      compose.setContent {
        FluidTheme(settings = remember { EngineSettings() }) {
          val modals = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().testTag("pagina").clickable { pageTaps++ })
              Box(
                Modifier.align(Alignment.TopCenter).padding(top = 120.dp).size(48.dp)
                  .onGloballyPositioned { baseOrigin = it.boundsInRoot() },
              )
              FluidGlassModalPortal(
                visible = base.value,
                onDismissRequest = { base.value = false },
                origin = { baseOrigin },
                presentation = FluidGlassModalPresentation.Popover,
                mode = FluidPresentationMode.Modal,
              ) {
                Box(Modifier.size(340.dp, 420.dp).testTag("sotto").clickable { baseTaps++ }) {
                  Box(Modifier.padding(16.dp).size(120.dp, 44.dp).onGloballyPositioned { anchor = it.boundsInRoot() })
                }
                FluidGlassModalPortal(
                  visible = pop.value,
                  onDismissRequest = { pop.value = false },
                  origin = { anchor },
                  presentation = FluidGlassModalPresentation.Popover,
                  mode = FluidPresentationMode.Parallel,
                  outsideTouch = touch,
                ) {
                  FluidButton("Uno", onClick = {}, modifier = Modifier.padding(16.dp))
                }
              }
              FluidGlassModalHost(modals, backdrop = null)
            }
          }
        }
      }
      compose.f8p101Settle()
      base.value = true
      compose.f8p101Settle()
      pop.value = true
      compose.f8p101Settle()
      val baseBox = compose.onNodeWithTag("sotto").fetchSemanticsNode().boundsInRoot
      val uno = compose.onNodeWithText("Uno").fetchSemanticsNode().boundsInRoot
      val outside = Offset(baseBox.center.x, baseBox.bottom - 80f)
      assertTrue("$touch: il punto fuori sta lontano dal popover: $outside, «Uno» $uno", outside.y > uno.bottom + 200f)
      compose.onRoot().performTouchInput { click(outside) }
      compose.f8p101Settle()
      assertFalse("$touch: il tocco sul modale sotto chiude il popover", pop.value)
      assertEquals("$touch: il modale sotto riceve il tocco solo con PassThrough",
        if (touch == FluidOutsideTouch.PassThrough) 1 else 0, baseTaps)
      assertEquals("$touch: la pagina sotto il modale non riceve niente", 0, pageTaps)
      assertTrue("$touch: il modale sotto resta aperto", base.value)
    }
  }

  @Test fun `tablet - sopra un altro modale di serie il tocco fuori chiude il popover e basta`() =
    overAnotherModal(FluidOutsideTouch.Dismiss)

  @Test fun `tablet - sopra un altro modale con PassThrough il tocco fuori chiude il popover e arriva al modale`() =
    overAnotherModal(FluidOutsideTouch.PassThrough)
}
