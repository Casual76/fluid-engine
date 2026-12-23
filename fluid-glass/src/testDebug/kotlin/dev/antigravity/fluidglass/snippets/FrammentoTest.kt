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
    assertTrue("righe lunghe per un telefono", data.code.lines().all { it.length <= 44 })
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

  /** La barra che si muove nel passo 8 e nella fine e' un file di un altro pacchetto: se cambia pezzi, il frammento va aggiornato. */
  @Test fun `il comando dell'app e' fatto degli stessi pezzi del frammento`() {
    val control = File("src/main/kotlin/dev/antigravity/fluidglass/control").walk().filter { it.isFile }.joinToString("\n") { it.readText() }
    for (piece in listOf("fluidGlass(FluidGlass.Clear)", "FluidSlider(")) assertTrue("il comando non usa piu' $piece", piece in control && piece in source)
  }
}
