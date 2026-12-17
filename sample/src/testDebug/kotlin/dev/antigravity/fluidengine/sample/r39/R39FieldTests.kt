@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r39

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.*
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.FluidComposerState
import dev.antigravity.fluidengine.aiui.chat.fluidAssistantField
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.toolbar.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h400dp-land-mdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
abstract class R39FieldFixture {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var root: View
  protected val draft = FluidComposerState()

  protected fun screen(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        root = LocalView.current
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f), content = content)
      }
    }
    compose.waitForIdle()
  }

  protected fun insetsRoot(view: View) { root = view }

  protected fun keyboard(px: Int) = insets(0, px)

  protected fun insets(status: Int, px: Int) {
    compose.runOnIdle {
      ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, status, 0, 0))
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
        .setVisible(WindowInsetsCompat.Type.ime(), px > 0).build())
    }
    compose.waitForIdle()
  }

  @Composable
  protected fun assistant(lines: Int = 6, pills: (@Composable () -> Unit)? = null) =
    fluidAssistantField(draft, FluidComposerAction.Voice, onSend = {}, active = true, onActiveChange = {},
      strings = FluidChatStrings(voiceStart = "Parla adesso"), halo = false, maxLines = lines, pills = pills,
      requestMicPermission = false)
}

class R39P89AssistantScreenTest : R39FieldFixture() {
  @Test fun aperturaGestitaDallaPaginaNellHost() {
    var builds = 0
    var items = 0
    screen {
      FluidPageHost(stack = listOf("chat"), onBack = {}) {
        val spec = fluidAssistantField(draft, FluidComposerAction.Send, onSend = {}, halo = false, active = true)
        FluidScreen("Chat", search = spec) {
          builds++
          items(15) { i ->
            SideEffect { items++ }
            Text("Riga $i")
          }
        }
      }
    }
    val editor = compose.onNode(hasSetTextAction())
    editor.performClick()
    compose.runOnIdle {
      assertTrue(builds > 0 && items > 0)
      builds = 0
      items = 0
    }
    "abcdefghij".forEach { editor.performTextInput(it.toString()); compose.waitForIdle() }
    editor.assertTextEquals("abcdefghij")
    assertEquals(listOf(0, 0), listOf(builds, items))
    compose.runOnIdle { draft.fill("nota") }
    editor.assertTextEquals("abcdefghij\n\nnota")
  }

  @Test fun dieciCaratteriNonRicompongonoLaLista() {
    var builds = 0
    var items = 0
    var calls = 0
    screen {
      val spec = assistant()
      SideEffect { calls++ }
      FluidScreen(title = "Chat", search = spec) {
        builds++
        items(15) { i ->
          SideEffect { items++ }
          Text("Riga $i")
        }
      }
    }
    val editor = compose.onNode(hasSetTextAction())
    editor.performClick()
    compose.runOnIdle {
      assertTrue(builds > 0 && items > 0)
      builds = 0
      items = 0
      calls = 0
    }
    "abcdefghij".forEach { editor.performTextInput(it.toString()); compose.waitForIdle() }
    editor.assertTextEquals("abcdefghij")
    assertEquals("abcdefghij", draft.text)
    println("10 caratteri, pagina=$calls, content=$builds, righe=$items")
    assertEquals(listOf(0, 0, 0), listOf(calls, builds, items))
    compose.runOnIdle { draft.sent() }
    editor.assertTextEquals("")
  }
}

class R39P90TabletSearchTest : R39FieldFixture() {
  @Test fun campoCentratoComeLaLista() = measure(false)
  @Test fun campoCentratoNellHost() = measure(true)

  private fun measure(host: Boolean) {
    screen {
      val page: @Composable () -> Unit = {
        FluidScreen("Chat", contentMaxWidth = 600.dp, search = assistant()) {
          item { Box(Modifier.fillMaxWidth().height(40.dp).testTag("colonna")) }
        }
      }
      if (host) FluidPageHost(stack = listOf("chat"), onBack = {}) { page() } else page()
    }
    val column = compose.onNodeWithTag("colonna").getUnclippedBoundsInRoot()
    val editor = compose.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
    println("colonna=$column, editor=$editor")
    assertEquals(600f, column.width.value, 1f)
    assertTrue(editor.left >= column.left && editor.right <= column.right)
    assertEquals((column.left + column.right).value / 2, (editor.left + editor.right).value / 2, 8f)
    assertTrue(editor.width > 450.dp)
  }
}

class R39P91VoiceSearchTest : R39FieldFixture() {
  @Test fun ilMicrofonoLeggeIlNomeDellAssistente() {
    screen { FluidScreen("Chat", search = assistant()) {} }
    compose.onNodeWithContentDescription("Parla adesso").assertExists()
  }

  @Test fun senzaEtichettaRestaDettatura() {
    var label = ""
    screen {
      label = LocalFluidLabels.current.search.dictate
      val spec = FluidSearchSpec.assistant("", {}, {}, active = true, onActiveChange = {},
        composer = FluidComposerSlots(trailing = FluidSearchTrailing.voice({})))
      FluidScreen("Chat", search = spec) {}
    }
    compose.onNodeWithContentDescription(label).assertExists()
  }
}

class R39P92LandscapeComposerTest : R39FieldFixture() {
  /**
   * R39-AC · Fino al 16 dicembre 2026 questa prova chiedeva il campo sempre sotto il velo, anche quando li' non ci sta una
   * riga: col testo al 200% la schiacciava, e con una tastiera piu' alta arrivava a 0 dp. **Scelta di Alessio**: quando non
   * c'e' posto vince la riga di testo. Il campo la tiene intera e sale sopra il velo, come nella R38; non esce dalla finestra
   * e non finisce dietro la tastiera.
   */
  @Test fun unaRigaConPocoSpazio() = checkBounds(1, 2f, underVeil = false)
  @Test fun seiRigheConPocoSpazio() = checkBounds(6, 1f, underVeil = true)

  private fun checkBounds(lines: Int, scale: Float, underVeil: Boolean) {
    var inset = 0.dp
    draft.text = "una\ndue\ntre\nquattro\ncinque\nsei"
    screen {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
        FluidScreen("Chat", search = assistant(lines), overlay = { inset = FluidScreenDefaults.topOverlayInset() }) {}
      }
    }
    val height = compose.onRoot().getUnclippedBoundsInRoot().height
    val ime = (height - inset - 48.dp).value.toInt()
    assertTrue(ime > 0)
    keyboard(ime)
    val editor = compose.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
    println("velo=$inset, editor=$editor, tastiera=${height - ime.dp}")
    assertTrue("una riga intera", editor.height >= 23.dp * scale.coerceAtMost(1.7f) && editor.bottom <= height - ime.dp)
    if (underVeil) assertTrue(editor.top >= inset - 1.dp) else assertTrue(editor.top >= 0.dp)
  }
}

/** R39-AC, punto 5 del critico: poco spazio fra il velo e la tastiera. La riga si legge intera in ogni finestra. */
abstract class R39AcTightComposerFixture : R39FieldFixture() {
  /** Con la barra di stato alta [status] e la tastiera alta [ime]; [tray]: con un allegato nel vassoio. */
  protected fun check(ime: Int, scale: Float = 1f, lines: Int = 6, text: String = "ciao", status: Int = 24,
    dark: Boolean = false, tray: Boolean = false) {
    draft.text = text
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        insetsRoot(LocalView.current)
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
          LocalDensity provides Density(LocalDensity.current.density, scale)) {
          val spec = if (!tray) assistant(lines) else FluidSearchSpec.assistant(draft.text, { draft.text = it }, {}, active = true,
            onActiveChange = {}, composer = FluidComposerSlots(attachments = { Box(Modifier.size(80.dp, 60.dp).testTag("vassoio")) }))
          FluidScreen("Chat", search = spec) {
            items(20) { Text("Riga $it") }
          }
        }
      }
    }
    compose.waitForIdle()
    val free = compose.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
    insets(status, ime)
    val height = compose.onRoot().getUnclippedBoundsInRoot().height
    val node = compose.onNode(hasSetTextAction())
    val editor = node.getUnclippedBoundsInRoot()
    val shown = node.fetchSemanticsNode().boundsInRoot
    println("R39-AC campo finestra=$height tastiera=$ime testo=$scale libero=${free.height} campo=$editor in vista=${shown.height}")
    val line = if (text.contains('\n')) 23.dp * scale.coerceAtMost(1.7f) else free.height
    assertTrue("una riga intera: ${editor.height} contro $line", editor.height >= line - 1.dp)
    assertTrue("tutta in vista: ${shown.height}", shown.height >= line.value - 1f)
    assertTrue("sopra la tastiera: ${editor.bottom}", editor.bottom <= height - ime.dp)
    assertTrue("dentro la finestra: ${editor.top}", editor.top >= 0.dp)
  }
}

@Config(qualifiers = "w800dp-h360dp-land-mdpi")
class R39AcLandscapeComposerTest : R39AcTightComposerFixture() {
  @Test fun tastiera200() = check(200)
  @Test fun tastiera230() = check(230)
  @Test fun tastiera230Scuro() = check(230, dark = true)
  @Test fun tastiera200TestoDoppio() = check(200, 2f)
  @Test fun tastiera230TestoDoppio() = check(230, 2f)
  @Test fun tastiera230UnaRigaSola() = check(230, lines = 1)
  @Test fun tastiera230PiuRighe() = check(230, text = "una\ndue\ntre\nquattro")
  @Test fun tastiera230ColVassoio() = check(230, tray = true)
  @Test fun tastiera280() = check(280)
  @Test fun tastiera280TestoDoppio() = check(280, 2f)
}

@Config(qualifiers = "w800dp-h411dp-land-mdpi")
class R39AcTallLandscapeComposerTest : R39AcTightComposerFixture() {
  @Test fun tastiera220() = check(220)
  @Test fun tastiera220TestoDoppio() = check(220, 2f)
}

@Config(qualifiers = "w411dp-h420dp-port-mdpi")
class R39AcSplitComposerTest : R39AcTightComposerFixture() {
  @Test fun tastiera270() = check(270)
  @Test fun tastiera270TestoDoppio() = check(270, 2f)
  @Test fun tastiera340() = check(340)
}

@Config(qualifiers = "w412dp-h800dp-port-mdpi")
class R39AcPortraitComposerTest : R39AcTightComposerFixture() {
  @Test fun telefono() = check(300)
  @Test fun telefonoTestoDoppio() = check(300, 2f)
  @Test fun telefonoPiuRighe() = check(300, text = "una\ndue\ntre\nquattro")
}

@Config(qualifiers = "w1280dp-h800dp-land-mdpi")
class R39AcTabletComposerTest : R39AcTightComposerFixture() {
  @Test fun tablet() = check(360)
  @Test fun tabletTestoDoppio() = check(360, 2f)
}

/**
 * R39-AC · I tasti del campo quando sopra la tastiera resta meno della sua riga: interi e raggiungibili, mai dietro la tastiera
 * ([dev.antigravity.fluidengine.ui.fluid.toolbar] `toolbarSearchTightRow`); e i comandi ripiegati, che li' si aprono.
 */
@Config(qualifiers = "it-w800dp-h360dp-land-mdpi")
class R39AcComposerCommandsTest : R39FieldFixture() {
  private var added = 0
  private var dictated = 0
  private var sent = 0

  private fun chat(scale: Float = 1f, text: String = "ciao") {
    draft.text = text
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }, systemBars = false) {
        insetsRoot(LocalView.current)
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
          LocalDensity provides Density(LocalDensity.current.density, scale)) {
          val spec = fluidAssistantField(draft, FluidComposerAction.Send, onSend = { sent++ }, onAdd = { added++ }, active = true,
            onActiveChange = {}, halo = false, requestMicPermission = false,
            beforeTrailing = { FluidCapsuleAction(FluidIcons.Add, "Dettatura", { dictated++ }, size = 40.dp) })
          FluidScreen("Chat", search = spec) { items(20) { Text("Riga $it") } }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun command(name: String) = compose.onNode(hasContentDescription(name) and hasClickAction())

  /** [names] interi sopra la tastiera alta [ime], e la riga di testo pure. */
  private fun check(ime: Int, vararg names: String) {
    val bottom = compose.onRoot().getUnclippedBoundsInRoot().height.value - ime
    val editor = compose.onNode(hasSetTextAction())
    assertTrue("tastiera $ime: la riga sta a ${editor.getUnclippedBoundsInRoot()}", editor.getUnclippedBoundsInRoot().bottom.value <= bottom)
    assertTrue("tastiera $ime: la riga si legge", editor.fetchSemanticsNode().boundsInRoot.height >= 22.5f)
    names.forEach { name ->
      val box = command(name).fetchSemanticsNode().boundsInRoot
      assertTrue("tastiera $ime: «$name» sta a $box, la tastiera a $bottom", box.height >= 39f && box.top >= 0f && box.bottom <= bottom + 0.5f)
    }
  }

  /** La tastiera sale fino a lasciare 60 dp, e scende. */
  private fun upAndDown(scale: Float, text: String = "ciao") {
    chat(scale, text)
    for (ime in (0..300 step 25) + (300 downTo 0 step 50)) { insets(24, ime); check(ime, "Invia", "Dettatura", "Aggiungi") }
    insets(24, 300)
    command("Invia").performTouchInput { click() }
    assertEquals(1, sent)
  }
  @Test fun laTastieraSaleEScende() = upAndDown(1f)
  @Test fun laTastieraSaleEScendeTestoDoppio() = upAndDown(2f)
  @Test fun laTastieraSaleEScendeSeiRighe() = upAndDown(1f, "a\nb\nc\nd\ne\nf")

  /** In un campo stretto i comandi stanno dietro un tasto: aperti si vedono e si toccano anche quando avanza una riga sola. */
  private fun folded(ime: Int, scale: Float = 1f) {
    chat(scale)
    insets(24, ime)
    check(ime, "Invia", "Mostra comandi del campo")
    val send = command("Invia").fetchSemanticsNode().boundsInRoot
    command("Mostra comandi del campo").performClick()
    compose.waitForIdle()
    check(ime, "Invia", "Nascondi comandi del campo", "Aggiungi", "Dettatura")
    assertEquals("«Invia» non si sposta", send, command("Invia").fetchSemanticsNode().boundsInRoot)
    command("Aggiungi").performTouchInput { click() }
    command("Dettatura").performTouchInput { click() }
    assertEquals(listOf(1, 1), listOf(added, dictated))
    val open = compose.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
    command("Nascondi comandi del campo").performClick()
    compose.waitForIdle()
    command("Aggiungi").assertDoesNotExist()
    assertEquals("la riga di testo resta dov'era", open, compose.onNode(hasSetTextAction()).getUnclippedBoundsInRoot())
  }
  @Test @Config(qualifiers = "it-w200dp-h420dp-port-mdpi") fun ripiegatiConUnaRigaSola() = folded(270)
  @Test @Config(qualifiers = "it-w200dp-h420dp-port-mdpi") fun ripiegatiConUnaRigaSolaTestoDoppio() = folded(270, 2f)
  @Test @Config(qualifiers = "it-w200dp-h420dp-port-mdpi") fun ripiegatiAMetaVelo() = folded(220)
  @Test @Config(qualifiers = "it-w200dp-h780dp-port-mdpi") fun ripiegatiConLoSpazio() = folded(270)
}

class R39P77AboveChromeScreenTest : R39FieldFixture() {
  @After fun reset() = FluidGlassDiagnostics.resetForTesting()
  @Test fun sopraIlVelo() = measure(false)
  @Test fun sopraIlVeloDellHost() = measure(true)

  private fun measure(host: Boolean) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    var bar = 0.dp
    var veil = 0.dp
    var taps = 0
    var shift by mutableStateOf(0.dp)
    screen {
      val page: @Composable () -> Unit = {
        val list = rememberLazyListState(initialFirstVisibleItemIndex = 5)
        FluidScreen("Chat", modifier = Modifier.padding(start = shift), listState = list, overlayAboveChrome = {
          bar = FluidScreenDefaults.topBarHeight()
          veil = FluidScreenDefaults.topOverlayInset()
          Box(Modifier.size(140.dp, 32.dp).testTag("pillola").clickable { taps++ }.background(Color.White, CircleShape)
            .drawBehind {
              for (x in 20..112 step 8) drawRect(Color.Black, Offset(x.toFloat(), -8f), Size(4f, 35f))
            })
        }) { items(40) { Box(Modifier.fillMaxWidth().height(54.dp).background(Color.White)) } }
      }
      if (host) FluidPageHost(stack = listOf("chat"), onBack = {}) { page() } else page()
    }
    keyboard(230)
    compose.runOnIdle { R39Pixels.copyWindow(compose.activity)?.recycle() }
    val image = compose.runOnIdle { checkNotNull(R39Pixels.copyWindow(compose.activity)) }
    val edge = bar.value.toInt()
    fun contrast(y: Int, x: Int = 0, capture: android.graphics.Bitmap = image): Int {
      val lum = (24..108).map { R39Pixels.luminance(capture.getPixel(x + it, y)) }
      return lum.max() - lum.min()
    }
    println("host=$host, barra=$bar, velo=$veil, contrasto=${contrast(edge + 6)}, sopra=${contrast(edge - 5)}")
    assertTrue(veil > bar + 6.dp)
    assertTrue(contrast(edge + 6) >= 250)
    assertTrue(contrast(edge - 5) < 70)
    if (host) {
      // La pagina si sposta rispetto alla barra dell'host. La pillola la segue e non lascia una copia.
      compose.runOnIdle { shift = 160.dp }
      compose.waitForIdle()
      val moved = compose.runOnIdle { checkNotNull(R39Pixels.copyWindow(compose.activity)) }
      assertTrue(contrast(edge + 6, 160, moved) >= 250)
      assertTrue(contrast(edge + 6, 0, moved) < 70)
      moved.recycle()
    }
    image.recycle()
    compose.onNodeWithTag("pillola").performTouchInput { click() }
    compose.runOnIdle { assertEquals(1, taps) }
  }
}

@Config(qualifiers = "w412dp-h800dp-port-mdpi")
class R39A11E7ScreenTest : R39FieldFixture() {
  @Test fun barraPrimaDellaLista() = checkBar(false)
  @Test fun barraDellHostPrimaDellaLista() = checkBar(true)

  private fun checkBar(host: Boolean) {
    var back = ""
    screen {
      back = LocalFluidLabels.current.back
      val page: @Composable () -> Unit = {
        FluidScreen("Posta", onBack = {}, actions = { FluidBarAction(FluidIcons.Add, "Scrivi", {}) }) {
          items(20) { Text("Messaggio $it") }
        }
      }
      if (host) FluidPageHost(stack = listOf("posta"), onBack = {}) { page() } else page()
    }
    fun ancestors(node: SemanticsNode) = generateSequence(node) { it.parent }
    fun group(node: SemanticsNode) = ancestors(node).firstOrNull {
      it.config.getOrNull(SemanticsProperties.IsTraversalGroup) == true
    } ?: error("Gruppo mancante per $node")
    val list = group(compose.onNodeWithText("Messaggio 0", useUnmergedTree = true).fetchSemanticsNode())
    val nav = group(compose.onNodeWithContentDescription(back, useUnmergedTree = true).fetchSemanticsNode())
    val action = group(compose.onNodeWithContentDescription("Scrivi", useUnmergedTree = true).fetchSemanticsNode())
    assertEquals(nav.id, action.id)
    // I contenitori intermedi dell'host possono avere semantica senza formare gruppi di attraversamento.
    // Verifichiamo il genitore comune fra i gruppi, cioè il livello in cui si confrontano gli indici.
    fun parentGroup(node: SemanticsNode) = ancestors(node).drop(1).firstOrNull {
      it.config.getOrNull(SemanticsProperties.IsTraversalGroup) == true || it.parent == null
    }?.id
    assertEquals(parentGroup(list), parentGroup(nav))
    assertTrue((nav.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f) <
      (list.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f))
    fun heading(): SemanticsNode {
      val titles = compose.onAllNodesWithText("Posta", useUnmergedTree = true).fetchSemanticsNodes()
      return titles.single { node -> ancestors(node).none { SemanticsProperties.HideFromAccessibility in it.config } }
        .also { assertTrue(SemanticsProperties.Heading in it.config) }
    }
    assertEquals(list.id, group(heading()).id)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
    compose.waitForIdle()
    assertEquals(nav.id, group(heading()).id)
  }
}

/** A11-E7 · Senza il testo del titolo: il selettore resta un tasto con un nome, il resto non lascia intestazioni vuote. */
@Config(qualifiers = "w400dp-h860dp-mdpi")
class R39A11E7EmptyTitleTest : R39FieldFixture() {
  @Test @Config(qualifiers = "it-w400dp-h860dp-mdpi") fun ilSelettoreGrandeSenzaTitolo() =
    checkSelector(FluidToolbarTitleMode.Large, null, "Mostra opzioni")
  @Test @Config(qualifiers = "en-w400dp-h860dp-mdpi") fun ilSelettoreGrandeSenzaTitoloInInglese() =
    checkSelector(FluidToolbarTitleMode.Large, null, "Show options")
  @Test fun ilSelettoreGrandeColNomeDellApp() = checkSelector(FluidToolbarTitleMode.Large, "Cambia casella", "Cambia casella")
  /** Di lato il titolo parte già nella barra. */
  @Test @Config(qualifiers = "w800dp-h400dp-land-mdpi") fun ilSelettoreDiLatoColNomeDellApp() =
    checkSelector(FluidToolbarTitleMode.Large, "Cambia casella", "Cambia casella")
  @Test fun ilSelettoreInLineaColNomeDellApp() = checkSelector(FluidToolbarTitleMode.Inline, "Cambia casella", "Cambia casella")
  @Test fun ilSelettoreDellHostColNomeDellApp() =
    checkSelector(FluidToolbarTitleMode.Large, "Cambia casella", "Cambia casella", host = true)
  @Test fun ilSelettoreColSegnoColNomeDellApp() =
    checkSelector(FluidToolbarTitleMode.Inline, "Cambia casella", "Cambia casella", icon = true)

  private fun reachable(matcher: SemanticsMatcher) =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().filter { node ->
      generateSequence(node) { it.parent }.none { SemanticsProperties.HideFromAccessibility in it.config }
    }

  private fun page(host: Boolean, toolbar: FluidToolbarScope.() -> Unit) = screen {
    val modals = rememberFluidGlassModalHostState()
    val chrome = rememberFluidChromeController()
    val fallback = rememberGlassBackdrop()
    CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
      ProvideFluidChrome(chrome, 0.dp, remember { FluidScrollToTopBus() }) {
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().fluidChromePages()) {
            val content: @Composable () -> Unit = {
              FluidScreen("", toolbar = toolbar) { items(40) { Text("Messaggio $it", Modifier.height(48.dp)) } }
            }
            if (host) FluidPageHost(stack = listOf("posta"), onBack = {}) { content() } else content()
          }
          FluidGlassModalHost(modals, chrome.activeBackdrop.value ?: fallback)
        }
      }
    }
  }

  private fun checkSelector(mode: FluidToolbarTitleMode, hint: String?, name: String, host: Boolean = false, icon: Boolean = false) {
    page(host) {
      title(mode, menu = { listOf(FluidContextAction("Personale") {}) }, selectorHint = hint,
        icon = if (icon) ({ Box(Modifier.size(12.dp)) }) else null)
    }
    val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList)
    fun check(where: String) {
      val node = reachable(button).single()
      assertEquals(where, listOf(name), node.config.getOrNull(SemanticsProperties.ContentDescription))
      assertTrue(where, SemanticsActions.OnClick in node.config)
    }
    check("in cima")
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
    compose.waitForIdle()
    check("scorsa")
    val node = reachable(button).single()
    compose.runOnIdle { node.config[SemanticsActions.OnClick].action!!() }
    compose.waitForIdle()
    assertTrue("il menu non si apre", compose.onAllNodesWithText("Personale").fetchSemanticsNodes().isNotEmpty())
  }

  @Test fun senzaTitoloNessunaIntestazioneVuota() = checkNoHeading(false)
  @Test fun nellHostSenzaTitoloNessunaIntestazioneVuota() = checkNoHeading(true)

  @Test fun inLineaColSoloSottotitoloLIntestazioneResta() {
    page(false) { title(FluidToolbarTitleMode.Inline, subtitle = "Tre nuovi", inlineSubtitle = true) }
    assertEquals(1, reachable(isHeading()).size)
  }

  private fun checkNoHeading(host: Boolean) {
    page(host) { title(FluidToolbarTitleMode.Large) }
    assertEquals("in cima", 0, reachable(isHeading()).size)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
    compose.waitForIdle()
    assertEquals("scorsa", 0, reachable(isHeading()).size)
  }
}

class R39E144ToolbarReasonTest : R39FieldFixture() {
  @Test fun selezioneSpenta() = checkTap(true, false, "Serve la connessione")
  @Test fun tastoSpento() = checkTap(false, false, "Serve la connessione")
  @Test fun senzaMotivo() = checkTap(false, false, null)
  @Test fun tastoAcceso() = checkTap(false, true, "Serve la connessione")

  @Test fun ilTastoDivisoSpiegaEntrambeLeZone() {
    var calls = 0
    screen {
      FluidScreen("Posta", toolbar = {
        split("send", "Invia", { calls++ }, menuLabel = "Altre opzioni", enabled = false,
          disabledReason = "Manca il destinatario") { calls++; emptyList() }
      }) {}
    }
    for (name in listOf("Invia", "Altre opzioni")) {
      val button = compose.onNodeWithContentDescription(name)
      button.assertIsNotEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Manca il destinatario"))
      button.performTouchInput { click() }
      compose.onNodeWithText("Manca il destinatario").assertExists()
      assertEquals(0, calls)
    }
  }

  private fun checkTap(selectionBar: Boolean, enabled: Boolean, why: String?) {
    var calls = 0
    val state = FluidSelectionState<Int>().apply { select(1) }
    val command: FluidToolbarScope.() -> Unit = {
      button("add", FluidIcons.Add, "Salva", { calls++ }, enabled = enabled, disabledReason = why)
    }
    screen {
      FluidScreen("Posta", toolbar = {
        if (selectionBar) selection(state, 1, null, {}, actions = command) else command()
      }) { item { Text("Contenuto") } }
    }
    val button = compose.onNodeWithContentDescription("Salva")
    if (!enabled) button.assertIsNotEnabled() else button.assertIsEnabled()
    button.performTouchInput { click() }
    compose.waitForIdle()
    assertEquals(if (enabled) 1 else 0, calls)
    if (!enabled && why != null) {
      button.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, why))
      compose.onNodeWithText(why).assertExists()
    } else compose.onNodeWithTag(FluidDisabledReasonBubbleTag).assertDoesNotExist()
  }
}
