package dev.antigravity.fluidglass.snippets

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.engine.FineData
import dev.antigravity.fluidglass.engine.frammento.BarraOra
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il codice mostrato e' quello che compila. Il file del frammento sta in un pacchetto suo, con i soli import che il tasto Copia porta con
 * se': se compila qui (compila con l'app), compila anche incollato in un progetto che ha engine-ui.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class FrammentoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val source = File("src/main/kotlin/dev/antigravity/fluidglass/engine/frammento/BarraOra.kt").readText().replace("\r\n", "\n")

  @Test fun `il testo mostrato e copiato e' il file compilato, dagli import in giu'`() {
    val data = checkNotNull(FineData.load(compose.activity))
    val lines = source.split("\n")
    val imports = lines.filter { it.startsWith("import ") }
    assertEquals(imports.joinToString("\n"), data.imports)
    assertEquals(source.substringAfter(imports.last() + "\n").trim(), data.code)
    assertTrue("righe lunghe per un telefono", data.code.lines().all { it.length <= 34 })
    assertEquals(data.imports + "\n\n" + data.code + "\n", data.snippet)
    assertTrue("nel pacchetto del frammento non c'e' niente che si usi senza importarlo", File("src/main/kotlin/dev/antigravity/fluidglass/engine/frammento").list()!!.contentEquals(arrayOf("BarraOra.kt")))
  }

  @Test fun `dentro FluidTheme, senza altro, disegna la barra con l'ora`() {
    compose.setContent { FluidTheme(EngineSettings()) { BarraOra() } }
    compose.waitForIdle()
    val all = compose.onAllNodes(SemanticsMatcher("tutti") { true }, useUnmergedTree = true).fetchSemanticsNodes()
    assertTrue("il cursore", all.any { SemanticsProperties.ProgressBarRangeInfo in it.config })
    assertTrue("l'ora", all.any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "17:24" } == true })
  }

  /**
   * La barra che si muove nel passo 8 e nella fine e' un file di un altro pacchetto: se cambia pezzi, il frammento va aggiornato. Il vetro e' il limpido di
   * serie per tutti e due. L'app gli da' in piu' un ingrandimento che quasi non si vede, `FluidGlass.clear(…)`, che nella 4.0.0 non c'e': il frammento
   * mostra solo quello che chi lo incolla trova.
   */
  @Test fun `il comando dell'app e' fatto degli stessi pezzi del frammento, e il frammento usa solo la 4,0,0`() {
    val control = File("src/main/kotlin/dev/antigravity/fluidglass/control").walk().filter { it.isFile }.joinToString("\n") { it.readText() }
    val glass = Regex("""FluidGlass\.clear\(([^)]*)\)""").find(control)
    assertTrue("il comando non e' piu' di vetro limpido", glass != null && "fluidGlass(" in control)
    assertTrue("lo scurimento non e' piu' quello di serie: ${glass!!.value}", "dimming" !in glass.groupValues[1])
    assertTrue("il comando non usa piu' FluidSlider", "FluidSlider(" in control)
    assertTrue("fluidGlass(FluidGlass.Clear)" in source && "FluidSlider(" in source)
    assertTrue("nella 4.0.0 FluidGlass.clear(…) non c'e'", "FluidGlass.clear(" !in source)
  }
}
