package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import dev.antigravity.fluidengine.account.PeopleRowEntry
import dev.antigravity.fluidengine.account.PeopleRowKind
import dev.antigravity.fluidengine.account.ui.FluidPeopleRow
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-170 (`ENG-COSM-F7-03`, Pampa Mail). In `FluidPeopleRow` il nome sotto l'avatar, quando va su due righe, è
 * centrato: la riga più corta sta sotto il centro dell'avatar e non attaccata a sinistra. Vale anche per «Altri…».
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w360dp-h640dp-xhdpi")
class R39M170PeopleRowTest {
  @get:Rule val compose = createComposeRule()

  private fun person(id: String, name: String) = PeopleRowEntry(id, PeopleRowKind.PERSON, name, name.take(2), null, false)

  private fun show(entries: List<PeopleRowEntry>, onMore: (() -> Unit)? = null) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT)) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxWidth()) { FluidPeopleRow(entries = entries, onPick = {}, onMore = onMore) }
        }
      }
    }
    compose.waitForIdle()
  }

  /** L'impaginazione del testo che mostra [text] (quella che c'è sotto un avatar, non l'avatar stesso). */
  private fun layoutOf(text: String): TextLayoutResult {
    val nodes: List<SemanticsNode> = compose.onAllNodes(
      SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true,
    ).fetchSemanticsNodes().filter { node -> node.config[SemanticsProperties.Text].joinToString("") { it.text } == text }
    val layouts = mutableListOf<TextLayoutResult>()
    for (node in nodes) node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
    return layouts.first()
  }

  @Test
  fun `il nome su due righe sotto l'avatar e centrato`() {
    show(listOf(person("p1", "Alessandro Li Rossi")))
    val layout = layoutOf("Alessandro Li Rossi")
    assertEquals("due righe", 2, layout.lineCount)
    assertEquals(TextAlign.Center, layout.layoutInput.style.textAlign)
    // La riga corta («Li Rossi») sta in mezzo alla lunga: se partisse da sinistra, il suo bordo sinistro sarebbe a zero.
    val shorter = if (layout.getLineRight(0) < layout.getLineRight(1)) 0 else 1
    assertTrue("la riga corta parte a ${layout.getLineLeft(shorter)} px", layout.getLineLeft(shorter) > 2f)
    // E le due righe hanno lo stesso centro.
    val center0 = (layout.getLineLeft(0) + layout.getLineRight(0)) / 2f
    val center1 = (layout.getLineLeft(1) + layout.getLineRight(1)) / 2f
    assertEquals(center0, center1, 1.5f)
  }

  @Test
  fun `un nome corto su una riga resta in mezzo, come prima`() {
    show(listOf(person("p1", "Ale")))
    val layout = layoutOf("Ale")
    assertEquals(1, layout.lineCount)
    assertEquals(TextAlign.Center, layout.layoutInput.style.textAlign)
  }

  @Test
  fun `anche Altri e centrato`() {
    val many = (1..9).map { person("p$it", "Persona $it") }
    show(many, onMore = {})
    assertEquals(TextAlign.Center, layoutOf("Altri…").layoutInput.style.textAlign)
  }
}
