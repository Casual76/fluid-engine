package dev.antigravity.fluidengine.aiui.chat

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R39 · P-95 (PampAI, 15/12) · «Ci ho lavorato… ⌄» senza l'onda Material, con la freccia che gira.
 *
 * L'intestazione di [FluidAssistantReasoning] era l'unico `clickable` di `engine-ai-ui` senza `indication = null`: al tocco
 * disegnava il rettangolo grigio di Material sopra la chat. Ora usa la pressione Fluid (`fluidPressable`, il dito alla pagina
 * che scorre) e la freccia gira di mezzo giro con una molla dell'engine invece di saltare fra due icone; con «Riduci
 * movimento» gira ferma.
 *
 * L'onda si prova con un'indicazione spia al posto di quella di Material ([LocalIndication]): un `clickable` qualunque la
 * crea (lo dice il controllo nella stessa scena), l'intestazione no. E una scansione dei sorgenti tiene fuori dal modulo
 * ogni `clickable` con l'indicazione di serie.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class R39P95ReasoningHeaderTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Un'indicazione che conta quante volte qualcuno la usa: Material la userebbe per l'onda. */
  private class Spy : IndicationNodeFactory {
    var created = 0
    override fun create(interactionSource: InteractionSource): DelegatableNode {
      created++
      return object : Modifier.Node() {}
    }
    override fun equals(other: Any?) = other === this
    override fun hashCode() = System.identityHashCode(this)
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private val think = AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(3), icon = AiStatusPhrases.IconThinking, title = "Capisco cosa pesa", text = "Le verifiche contano il doppio.")
  private val grades = AiStatusStep(AiStatusPhrases.KindTool, "Controllo i voti", icon = "grades")

  private fun show(spy: Spy, reduced: Boolean = false, content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT)) {
        CompositionLocalProvider(
          LocalIndication provides spy,
          LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
        ) {
          Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(16.dp)) { content() }
        }
      }
    }
    advance(200)
  }

  private fun angle(): Float = compose.onNode(
    SemanticsMatcher.keyIsDefined(FluidAssistantReasoningChevron) and hasAnyAncestor(hasTestTag("testata")),
    useUnmergedTree = true,
  ).fetchSemanticsNode().config[FluidAssistantReasoningChevron]

  private fun open(): Boolean = compose.onAllNodes(SemanticsMatcher.keyIsDefined(FluidAssistantReasoningOpen), useUnmergedTree = true)
    .fetchSemanticsNodes().isNotEmpty()

  @Test fun `la freccia gira con continuita' all'apertura e alla chiusura`() {
    show(Spy()) {
      FluidAssistantReasoning(listOf(think, grades), working = false, workMillis = 8_200, headerModifier = Modifier.testTag("testata"))
    }
    assertEquals(0f, angle(), 0.01f)
    compose.onNodeWithTag("testata").performClick()
    advance(48)
    val midway = angle()
    assertTrue("dopo tre fotogrammi la freccia e' a meta' strada, non a un salto: $midway", midway > 1f && midway < 179f)
    advance(1_200)
    assertEquals("aperta: mezzo giro, la punta in su", 180f, angle(), 0.5f)
    assertTrue(open())
    compose.onNodeWithTag("testata").performClick()
    advance(48)
    val back = angle()
    assertTrue("torna indietro girando: $back", back > 1f && back < 179f)
    advance(1_200)
    assertEquals(0f, angle(), 0.5f)
  }

  @Test fun `con Riduci movimento la freccia gira ferma`() {
    show(Spy(), reduced = true) {
      FluidAssistantReasoning(listOf(think, grades), working = false, workMillis = 8_200, headerModifier = Modifier.testTag("testata"))
    }
    compose.onNodeWithTag("testata").performClick()
    advance(48)
    // Con la molla, a 48 ms la freccia sarebbe a meta' strada (la prova sopra): qui e' gia' arrivata.
    assertEquals(180f, angle(), 0.01f)
  }

  @Test fun `l'intestazione non usa l'indicazione di Material, un clickable qualunque si'`() {
    val spy = Spy()
    show(spy) {
      FluidAssistantReasoning(listOf(think, grades), working = true, headerModifier = Modifier.testTag("testata"))
      Box(Modifier.size(48.dp).testTag("controllo").clickable { })
    }
    // Il controllo prova che la spia funziona: il `clickable` di serie prende l'indicazione del tema (dalla prima pressione).
    compose.onNodeWithTag("controllo").performTouchInput { down(center) }
    advance(100)
    compose.onNodeWithTag("controllo").performTouchInput { up() }
    advance(200)
    assertTrue("il clickable di controllo usa l'indicazione", spy.created > 0)
    val before = spy.created
    compose.onNodeWithTag("testata").performTouchInput { down(center) }
    advance(100)
    compose.onNodeWithTag("testata").performTouchInput { up() }
    advance(400)
    assertEquals("l'intestazione non crea nessuna onda", before, spy.created)
    assertTrue("e si apre al tocco", open())
    // TalkBack legge ancora l'azione del tocco col suo nome («Nascondi» ora che e' aperta).
    val label = compose.onNodeWithTag("testata").fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label
    assertEquals("Nascondi il ragionamento", label)
  }

  // ---- La scansione dei sorgenti --------------------------------------------------------------------------------

  /** La cartella della repo: le prove girano dalla cartella del modulo, o dalla radice. */
  private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }

  private fun withoutComments(text: String): String {
    val block = Regex("""(?s)/\*.*?\*/""").replace(text) { m -> m.value.replace(Regex("""[^\n]"""), " ") }
    return Regex("""(?m)(?<!:)//.*$""").replace(block, "")
  }

  private fun arguments(text: String, open: Int): String {
    var depth = 0
    for (i in open until text.length) {
      when (text[i]) {
        '(' -> depth++
        ')' -> { depth--; if (depth == 0) return text.substring(open + 1, i) }
      }
    }
    return text.substring(open + 1)
  }

  @Test fun `in engine-ai-ui nessun tocco disegna l'onda di Material`() {
    val sources = File(root, "engine-ai-ui/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    assertTrue(sources.size > 20)
    val touch = Regex("""(?<![A-Za-z0-9_])(clickable|combinedClickable|selectable|toggleable|triStateToggleable)\s*\(""")
    val offenders = ArrayList<String>()
    for (file in sources) {
      val text = withoutComments(file.readText())
      for (m in touch.findAll(text)) {
        // `TranscriptionModels.selectable(…)` e' una funzione di un oggetto, non un modificatore: si salta.
        val receiver = Regex("""([A-Z][A-Za-z0-9_]*)\.\s*$""").find(text.substring(maxOf(0, m.range.first - 60), m.range.first))?.groupValues?.get(1)
        if (receiver != null && receiver != "Modifier") continue
        val args = arguments(text, m.range.last)
        if (!Regex("""indication\s*=\s*null""").containsMatchIn(args)) {
          offenders += "${file.name}:${text.substring(0, m.range.first).count { it == '\n' } + 1} ${m.groupValues[1]}(…) senza indication = null"
        }
      }
      for (bad in listOf("ripple(", "rememberRipple", "LocalIndication", ".indication(")) {
        if (text.contains(bad)) offenders += "${file.name}: $bad"
      }
    }
    assertTrue("tocchi con l'onda di Material:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    // L'intestazione del ragionamento in particolare: la pressione Fluid e una freccia sola che gira.
    val row = File(root, "engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/chat/FluidAssistantStatusRow.kt").readText()
    assertTrue(row.contains("FluidPressGrip.YieldsToScroll"))
    assertFalse("niente piu' salto fra due icone", row.contains("FluidIcons.ExpandLess"))
  }
}
