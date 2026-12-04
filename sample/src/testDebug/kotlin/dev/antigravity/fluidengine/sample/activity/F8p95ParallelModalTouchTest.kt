@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.activity

import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidBarMinimizeBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationDialog
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidOutsideTouch
import dev.antigravity.fluidengine.ui.fluid.FluidPresentationMode
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivity
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHost
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.fluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.95 (E-64 di Pampa Archive, D3 del Tab S9) · Un modale **parallelo** dell'host (la card della pillola dei trasferimenti,
 * un popover sul tablet, la conferma che sta sopra la sua sorgente) lascia viva la pagina: un tocco **fuori** dal pannello
 * lo chiude e arriva anche alla pagina sotto. Un tocco **sul** pannello invece è solo del pannello: fino alla R24 l'host
 * divideva coi fratelli ogni tocco della finestra, e la riga sotto un tasto della card prendeva il dito prima del tasto
 * (nel passaggio principale di Compose la pagina, aggiunta in coda al percorso, riceve il tocco per prima): il tasto non
 * agiva e la riga apriva le Informazioni.
 *
 * F8.101 (E-76): di serie il tocco fuori chiude e basta (`FluidOutsideTouch.Dismiss`); le prove del tocco che passa
 * alla pagina o al modale sotto dichiarano `PassThrough`, la conferma segue la serie.
 *
 * Il dito è vero (`performTouchInput { click() }`), come nella prova di Archive. Il tablet in verticale (800 × 1280 dp) e il
 * telefono; le parole sono quelle italiane dell'engine (Robolectric di serie è in en-US). I numeri della pillola chiusa
 * vanno in `build/f8-95/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-xhdpi")
class F8p95ParallelModalTouchTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun settle(ms: Long = 800) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    advance(ms)
    compose.waitForIdle()
  }

  private val rowTaps = mutableListOf<Int>()

  /** Una riga di numeri in `build/f8-95/<nome>.txt`, scritta prima dei controlli. */
  private fun note(name: String, line: String) {
    File("build/f8-95").mkdirs()
    File("build/f8-95/$name.txt").appendText(line + "\n")
  }

  private val rowMatcher = SemanticsMatcher("una riga della pagina") {
    it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("riga-") == true
  }

  private fun rows(): List<SemanticsNode> =
    compose.onAllNodes(rowMatcher, useUnmergedTree = true).fetchSemanticsNodes()

  private fun pillMatcher(title: String) = hasContentDescription(title) and SemanticsMatcher("apre la card") {
    it.config.getOrNull(SemanticsActions.OnClick)?.label == "Mostra i dettagli"
  }

  private enum class Scene { Screen, Adaptive, Pages }

  /** Il foglio «Informazioni» che una riga apre nella scena [Scene.Pages], come nel cestino di Archive. */
  private val info = mutableStateOf(false)

  /**
   * La pagina di Archive in piccolo: una cartella con trenta righe che si toccano, la pillola nella barra in alto. In
   * [Scene.Pages] come nel guscio di Archive: la navigazione adattiva, l'host delle pagine, la barra che si ritira
   * scorrendo, e la riga toccata apre un foglio «Informazioni».
   */
  private fun folderPage(activities: FluidActivityHostState, scene: Scene = Scene.Screen) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          FluidActivityHost(activities, cardOutsideTouch = cardTouch) {
            Box(Modifier.fillMaxSize()) {
              val page: @androidx.compose.runtime.Composable () -> Unit = {
                FluidScreen(
                  title = "Cartella",
                  onBack = {},
                  barMinimize = if (scene == Scene.Pages) FluidBarMinimizeBehavior.OnScrollDown else FluidBarMinimizeBehavior.Automatic,
                  toolbar = { title(FluidToolbarTitleMode.Inline) },
                ) {
                  items(30) { i ->
                    Text("Riga $i", Modifier.fillMaxWidth().height(56.dp).testTag("riga-$i").clickable {
                      rowTaps += i
                      if (scene == Scene.Pages) info.value = true
                    })
                  }
                }
                FluidGlassModalPortal(
                  visible = info.value,
                  onDismissRequest = { info.value = false },
                  presentation = FluidGlassModalPresentation.Sheet,
                ) {
                  Text("Informazioni", Modifier.padding(24.dp))
                }
              }
              val tabs = listOf(
                FluidTabItem("recenti", "Recenti", FluidIcons.History),
                FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
              )
              when (scene) {
                Scene.Screen -> page()
                Scene.Adaptive -> FluidAdaptiveNavigation(items = tabs, selectedRoute = "sfoglia", onSelect = {}) { page() }
                Scene.Pages -> FluidAdaptiveNavigation(items = tabs, selectedRoute = "sfoglia", onSelect = {}) {
                  val nav = rememberFluidNavController()
                  FluidNavHost(navController = nav, startDestination = "cartella", modifier = Modifier.fillMaxSize()) {
                    composable("cartella") { page() }
                  }
                }
              }
              FluidGlassModalHost(modals, backdrop = null)
            }
          }
        }
      }
    }
    settle()
  }

  private class Commands {
    var paused = 0
    var cancelled = 0
    var opened = 0
  }

  private fun publish(activities: FluidActivityHostState): Commands {
    val commands = Commands()
    activities.publish(FluidActivity.transfer("copia", progress = { 0.02f }, title = "grande.bin", detail = "1 di 3 file",
      onPause = { commands.paused++ }, onCancel = { commands.cancelled++ }, onOpen = { commands.opened++ }))
    settle()
    return commands
  }

  private fun openCard(activities: FluidActivityHostState) {
    compose.onNode(pillMatcher("grande.bin")).performTouchInput { click() }
    settle()
    assertTrue("il dito sulla pillola apre la card", activities.expanded)
  }

  /** La riga che sta sotto il centro di [label]: la prova ha senso solo se c'è. */
  private fun rowUnder(label: String): Int {
    val center = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.center
    val row = rows().firstOrNull { it.boundsInRoot.contains(center) }
    assertNotNull("sotto «$label» ($center) c'è una riga della pagina", row)
    return row!!.config[SemanticsProperties.TestTag].removePrefix("riga-").toInt()
  }

  private fun tapText(label: String) {
    compose.onNodeWithText(label).performTouchInput { click() }
    settle()
  }

  private fun cardButtonsTakeTheFinger() {
    val activities = FluidActivityHostState()
    folderPage(activities)
    val commands = publish(activities)
    openCard(activities)

    val underPause = rowUnder("Pausa")
    tapText("Pausa")
    note("card-${view.resources.configuration.screenWidthDp}dp", "Pausa sopra la riga $underPause: righe=$rowTaps pausa=${commands.paused} " +
      "aperta=${activities.expanded}")
    assertEquals("«Pausa» non arriva alla riga $underPause sotto", emptyList<Int>(), rowTaps)
    assertEquals("«Pausa» agisce", 1, commands.paused)
    assertTrue("«Pausa» lascia la card aperta", activities.expanded)

    rowUnder("Annulla")
    tapText("Annulla")
    assertEquals("«Annulla» non arriva alla riga sotto", emptyList<Int>(), rowTaps)
    assertEquals("«Annulla» agisce", 1, commands.cancelled)

    rowUnder("Apri")
    tapText("Apri")
    assertEquals("«Apri» non arriva alla riga sotto", emptyList<Int>(), rowTaps)
    assertEquals("«Apri» agisce", 1, commands.opened)
    assertFalse("«Apri» chiude la card", activities.expanded)
  }

  /** F8.101: il gesto fuori dalla card; di serie la chiude e basta, qui `PassThrough` dove la prova vuole il tocco che passa. */
  private var cardTouch = FluidOutsideTouch.Dismiss

  private fun outsideTapClosesAndReachesThePage() {
    cardTouch = FluidOutsideTouch.PassThrough
    val activities = FluidActivityHostState()
    folderPage(activities)
    publish(activities)
    openCard(activities)
    val card = compose.onNodeWithText("Apri").fetchSemanticsNode().boundsInRoot
    val height = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
    // Una riga lontana dalla card, nella metà bassa dello schermo.
    val far = rows().first { it.boundsInRoot.top > card.bottom + 200f && it.boundsInRoot.bottom < height * 0.9f }
    val index = far.config[SemanticsProperties.TestTag].removePrefix("riga-").toInt()
    compose.onNodeWithTag("riga-$index", useUnmergedTree = true).performTouchInput { click() }
    settle()
    assertFalse("il tocco fuori chiude la card", activities.expanded)
    assertEquals("e arriva alla pagina, che resta viva", listOf(index), rowTaps)
  }

  @Test fun `tablet - i tasti della card prendono il dito e la riga sotto no`() = cardButtonsTakeTheFinger()

  @Test fun `tablet - con PassThrough un tocco fuori dalla card la chiude e arriva alla pagina`() =
    outsideTapClosesAndReachesThePage()

  @Test
  @Config(qualifiers = "it-w411dp-h900dp-xhdpi")
  fun `telefono - i tasti della card prendono il dito e la riga sotto no`() = cardButtonsTakeTheFinger()

  @Test
  @Config(qualifiers = "it-w411dp-h900dp-xhdpi")
  fun `telefono - con PassThrough un tocco fuori dalla card la chiude e arriva alla pagina`() =
    outsideTapClosesAndReachesThePage()

  // ---------------------------------------------------------------------------------------------------------------
  // Un popover parallelo sopra un altro modale, e la conferma sopra la sua sorgente
  // ---------------------------------------------------------------------------------------------------------------

  /**
   * Un popover parallelo che nasce dentro un altro modale, che copre la pagina (qui un popover modale con una scatola che
   * si tocca). Un tocco sul popover parallelo è suo; un tocco sul modale sotto, fuori dal popover, chiude il popover e
   * arriva al modale; la pagina sotto non riceve niente. Il registro dei passaggi del tocco e lo stato dell'host vanno in
   * `build/f8-95/sopra-un-modale.txt`.
   *
   * `mode = Parallel` è dichiarato: la forma breve di [FluidGlassModalPortal] (senza sorgente, adattamento né modo) fa un
   * popover **modale**, col suo velo.
   */
  @Test fun `tablet - un popover sopra un altro modale prende il dito, e con PassThrough il tocco fuori va al modale e non alla pagina`() {
    var pageTaps = 0
    var baseTaps = 0
    var picked = 0
    val base = mutableStateOf(false)
    val pop = mutableStateOf(false)
    var anchor: Rect? = null
    var baseOrigin: Rect? = null
    val trace = mutableListOf<String>()
    var host: FluidGlassModalHostState? = null
    fun hostState(): String = host?.entries?.joinToString { e ->
      "[aperto=${e.visible} ordine=${e.openedAt} modo=${e.mode} presentazione=${e.presentation} blocca=${e.blocksPage}]"
    } + " cima=" + host?.topEntry()?.openedAt
    fun Modifier.spy(name: String): Modifier = this
      .then(spyPass(name, PointerEventPass.Initial, trace))
      .then(spyPass(name, PointerEventPass.Main, trace))
      .then(spyPass(name, PointerEventPass.Final, trace))
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        host = modals
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().testTag("pagina").spy("pagina").clickable { pageTaps++ })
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
              Box(Modifier.size(340.dp, 420.dp).testTag("sotto").spy("sotto").clickable { baseTaps++ }) {
                Box(Modifier.padding(16.dp).size(120.dp, 44.dp).onGloballyPositioned { anchor = it.boundsInRoot() })
              }
              FluidGlassModalPortal(
                visible = pop.value,
                onDismissRequest = { pop.value = false },
                origin = { anchor },
                presentation = FluidGlassModalPresentation.Popover,
                mode = FluidPresentationMode.Parallel,
                // F8.101: il tocco fuori che passa al modale sotto è l'opzione; di serie lo tiene il popover.
                outsideTouch = FluidOutsideTouch.PassThrough,
              ) {
                // La spia anche qui: il controllo che il registro sente i tocchi.
                FluidButton("Uno", onClick = { picked++ }, modifier = Modifier.padding(16.dp).spy("uno"))
              }
            }
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    settle()
    base.value = true
    settle()
    pop.value = true
    settle()

    val uno = compose.onNodeWithText("Uno").fetchSemanticsNode().boundsInRoot
    val baseBox = compose.onNodeWithTag("sotto").fetchSemanticsNode().boundsInRoot
    note("sopra-un-modale", "Uno=$uno sotto=$baseBox host: ${hostState()}")
    assertTrue("il popover di sopra è parallelo: ${hostState()}", host?.topEntry()?.blocksPage == false)
    assertTrue("il popover parallelo sta sopra il modale: $uno in $baseBox", baseBox.contains(uno.center))
    trace.clear()
    tapText("Uno")
    note("sopra-un-modale", "Uno: scelto=$picked sotto=$baseTaps pagina=$pageTaps popover=${pop.value}")
    note("sopra-un-modale", trace.joinToString("\n") { "  $it" })
    assertEquals("«Uno» agisce", 1, picked)
    assertEquals("il modale sotto «Uno» non riceve il tocco", 0, baseTaps)
    assertEquals("la pagina non riceve il tocco", 0, pageTaps)

    // Sul modale sotto, nella sua parte bassa: lontano dal popover parallelo, che sta in alto.
    val outside = Offset(baseBox.center.x, baseBox.bottom - 40f * view.resources.displayMetrics.density)
    assertTrue("il punto fuori sta lontano dal popover: $outside, «Uno» $uno", outside.y > uno.bottom + 200f)
    trace.clear()
    compose.onRoot().performTouchInput { click(outside) }
    settle()
    note("sopra-un-modale", "fuori $outside: popover=${pop.value} sotto=$baseTaps pagina=$pageTaps aperto=${base.value}")
    note("sopra-un-modale", trace.joinToString("\n") { "  $it" })
    assertFalse("il tocco sul modale fuori dal popover lo chiude", pop.value)
    assertEquals("e arriva al modale sotto", 1, baseTaps)
    assertEquals("ma non alla pagina", 0, pageTaps)
    assertTrue("il modale sotto resta aperto", base.value)
  }

  /** Scrive in [trace] ogni evento che arriva al nodo nel passaggio [pass]: tipo e se è già consumato. */
  private fun spyPass(name: String, pass: PointerEventPass, trace: MutableList<String>): Modifier =
    Modifier.pointerInput(name, pass) {
      awaitPointerEventScope {
        while (true) {
          val event = awaitPointerEvent(pass)
          trace += "$name $pass ${event.type} consumato=${event.changes.any { it.isConsumed }}"
        }
      }
    }

  /** La conferma sopra la sua sorgente ([FluidConfirmationDialog] con `source`) è parallela anche lei: stessa regola. */
  @Test
  @Config(qualifiers = "it-w411dp-h900dp-xhdpi")
  fun `telefono - la conferma sopra la sorgente prende il dito, e il primo tocco fuori la chiude e basta`() {
    var pageTaps = 0
    var deleted = 0
    val visible = mutableStateOf(false)
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        val namespace = rememberFluidGlassNamespace()
        val source = remember(namespace) { FluidTransitionSource("elimina", namespace) }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().testTag("pagina").clickable { pageTaps++ })
            Box(
              Modifier.align(Alignment.BottomCenter).padding(bottom = 160.dp)
                .fluidTransitionSource("elimina", namespace).size(48.dp),
            )
            FluidConfirmationDialog(
              visible = visible.value,
              onDismissRequest = { visible.value = false },
              source = source,
              title = "Eliminare la voce?",
              actions = listOf(FluidAlertAction("Elimina", { deleted++ }, FluidAlertAction.Emphasis.Destructive)),
            )
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    settle()
    visible.value = true
    settle()
    tapText("Elimina")
    note("conferma", "Elimina: eliminato=$deleted pagina=$pageTaps visibile=${visible.value}")
    assertEquals("«Elimina» agisce", 1, deleted)
    assertEquals("la pagina sotto «Elimina» non riceve il tocco", 0, pageTaps)

    visible.value = true
    settle()
    compose.onRoot().performTouchInput { click(Offset(centerX, 80f * view.resources.displayMetrics.density)) }
    settle()
    assertFalse("il tocco fuori chiude la conferma", visible.value)
    // F8.101: di serie il tocco che chiude non arriva alla pagina; il tocco dopo sì.
    assertEquals("e non arriva alla pagina", 0, pageTaps)
    compose.onRoot().performTouchInput { click(Offset(centerX, 80f * view.resources.displayMetrics.density)) }
    settle()
    assertEquals("a conferma chiusa la pagina risponde", 1, pageTaps)
  }

  // ---------------------------------------------------------------------------------------------------------------
  // La pillola chiusa per TalkBack e per chi legge l'albero (agent-device)
  // ---------------------------------------------------------------------------------------------------------------

  private fun talkBackOn() {
    val manager = ApplicationProvider.getApplicationContext<android.content.Context>()
      .getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
  }

  private val report = StringBuilder()

  /**
   * I nodi che parlano della pillola (il suo nome, o l'azione «Mostra i dettagli») come li vede chi legge l'albero
   * dell'accessibilità: i limiti sullo schermo del fornitore di Compose, e quelli di Compose. Li scrive in [report].
   */
  private fun pillNodes(phase: String, title: String): List<android.graphics.Rect> {
    val provider = checkNotNull(view.accessibilityNodeProvider) { "il fornitore di accessibilità di Compose" }
    val nodes = compose.onAllNodes(SemanticsMatcher("ogni nodo") { true }, useUnmergedTree = true).fetchSemanticsNodes()
    val found = mutableListOf<android.graphics.Rect>()
    report.appendLine("== $phase")
    for (node in nodes) {
      for (id in listOf(node.id, node.id + 1_000_000_000, node.id + 2_000_000_000)) {
        val info = provider.createAccessibilityNodeInfo(id) ?: continue
        val words = listOfNotNull(info.text, info.contentDescription).joinToString(" ")
        val details = info.actionList.any { it.label?.toString() == "Mostra i dettagli" }
        if (!words.contains(title) && !details) continue
        val screen = android.graphics.Rect().also { info.getBoundsInScreen(it) }
        found += screen
        report.appendLine(
          "id=$id «$words» dettagli=$details visibile=${info.isVisibleToUser} schermo=$screen " +
            "compose=${node.boundsInRoot} finestra=${node.boundsInWindow}",
        )
      }
    }
    return found
  }

  private fun closedPillStaysInTheBar(scene: Scene) {
    talkBackOn()
    val activities = FluidActivityHostState()
    folderPage(activities, scene)
    publish(activities)
    val density = view.resources.displayMetrics.density
    val closed = mutableListOf<Pair<String, List<android.graphics.Rect>>>()
    val before = pillNodes("prima della card", "grande.bin")
    openCard(activities)
    pillNodes("card aperta", "grande.bin")
    if (scene == Scene.Pages) {
      // Come sul Tab S9 prima della correzione: con la card aperta si apre il foglio delle Informazioni, poi si chiude.
      info.value = true
      settle(1_200)
      pillNodes("card aperta sotto le Informazioni", "grande.bin")
      info.value = false
      settle(1_200)
      pillNodes("Informazioni chiuse, card aperta", "grande.bin")
    }
    // Chiusa da un tocco fuori, come sul Tab S9 (nella scena delle pagine la riga apre anche le Informazioni).
    val card = compose.onNodeWithText("Apri").fetchSemanticsNode().boundsInRoot
    val far = rows().first { it.boundsInRoot.top > card.bottom + 200f }
    compose.onNodeWithTag(far.config[SemanticsProperties.TestTag], useUnmergedTree = true).performTouchInput { click() }
    settle(1_600)
    assertFalse(activities.expanded)
    if (scene == Scene.Pages) {
      pillNodes("card chiusa, Informazioni aperte", "grande.bin")
      info.value = false
      settle(1_600)
    }
    closed += "card chiusa da un tocco fuori" to pillNodes("card chiusa da un tocco fuori", "grande.bin")
    openCard(activities)
    activities.collapse()
    settle(1_600)
    closed += "card chiusa dall'app" to pillNodes("card chiusa dall'app", "grande.bin")
    if (scene == Scene.Pages) {
      // La lista scorsa: la barra si ritira e della pillola resta l'anellino.
      compose.onNodeWithTag("riga-3", useUnmergedTree = true).performTouchInput { swipeUp(startY = bottom, endY = top - 1600f) }
      settle(1_600)
      closed += "barra ritirata" to pillNodes("barra ritirata", "grande.bin")
    }
    File("build/f8-95").mkdirs()
    File("build/f8-95/pillola-${scene.name.lowercase()}.txt").writeText(report.toString())

    assertTrue("la pillola c'è prima della card: $report", before.isNotEmpty())
    for ((phase, rects) in closed) {
      assertTrue("$phase: la pillola c'è\n$report", rects.isNotEmpty())
      for (rect in rects) {
        assertTrue("$phase: la pillola sta nella barra in alto, non al centro: $rect\n$report",
          rect.bottom <= 260f * density && rect.height() <= 80f * density)
      }
    }
  }

  @Test fun `tablet - la pillola chiusa ha i limiti dove si vede`() = closedPillStaysInTheBar(Scene.Screen)

  @Test fun `tablet - la pillola chiusa ha i limiti dove si vede anche nella navigazione adattiva`() =
    closedPillStaysInTheBar(Scene.Adaptive)

  @Test fun `tablet - la pillola chiusa ha i limiti dove si vede anche nelle pagine come in Archive`() =
    closedPillStaysInTheBar(Scene.Pages)
}
