package dev.antigravity.fluidengine.ui.fluid

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R4 · W4 opus 3 e 13: i controlli sui sorgenti, come quello delle ruote di F8.2.
 *
 * - **Il carattere (3).** Un `TextStyle(` di Compose scritto da zero non ha famiglia, e il testo esce col carattere del
 *   sistema (su un Samsung con lo «stile del carattere» scelto, in quello): il calendario, la capsula della data, l'onda
 *   audio e la mappa erano così, accanto al resto della pagina in Inter. In `engine-ui` e in `engine-map` uno stile nasce
 *   da uno del tema (`MaterialTheme.typography.<slot>.copy(…)` o `FluidTextStyles`), oppure dice la sua famiglia.
 * - **Corpi e raggi a mano (13).** Nello scanner e nell'editor delle foto i corpi del testo vengono dalla scala del tema
 *   (niente `fontSize = 13.sp`) e i raggi da `FluidRadius` (niente `ContinuousCornerShape(6.dp)`).
 */
class R4TextStyleSourceTest {
  /** La cartella della repo: le prove girano dalla cartella del modulo, o dalla radice. */
  private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }

  private fun sources(module: String): List<File> =
    File(root, "$module/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

  /** Gli argomenti della chiamata che si apre in [open] (la parentesi tonda), parentesi annidate comprese. */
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

  @Test fun ogniStileDiTestoNuovoDiceLaSuaFamiglia() {
    val call = Regex("""(?<![A-Za-z0-9_.])TextStyle\(""")
    val offenders = ArrayList<String>()
    var seen = 0
    for (module in listOf("engine-ui", "engine-map")) {
      for (file in sources(module)) {
        val text = file.readText()
        // Solo il TextStyle di Compose (Glance ne ha uno suo, senza famiglie).
        if (!text.contains("import androidx.compose.ui.text.TextStyle")) continue
        for (m in call.findAll(text)) {
          seen++
          val args = arguments(text, m.range.last)
          if (!args.contains("fontFamily")) {
            val line = text.substring(0, m.range.first).count { it == '\n' } + 1
            offenders += "$module/${file.name}:$line"
          }
        }
      }
    }
    println("R4 TextStyle(: $seen chiamate, senza famiglia ${offenders.size}: $offenders")
    assertTrue("TextStyle( senza famiglia (carattere del sistema):\n" + offenders.joinToString("\n"), offenders.isEmpty())
  }

  @Test fun scannerEdEditorPrendonoCorpiERaggiDalTema() {
    val files = listOf(
      "engine-scan/src/main/kotlin/dev/antigravity/fluidengine/scan/ScanCameraScreen.kt",
      "engine-scan/src/main/kotlin/dev/antigravity/fluidengine/scan/ScanReviewScreen.kt",
      "engine-editor/src/main/kotlin/dev/antigravity/fluidengine/editor/FluidImageEditor.kt",
      "engine-editor/src/main/kotlin/dev/antigravity/fluidengine/editor/EditorAdjustStrip.kt",
    )
    val size = Regex("""fontSize\s*=\s*[0-9.]+\.sp""")
    val radius = Regex("""(?:ContinuousCornerShape|RoundedCornerShape)\(\s*[0-9.]+\.dp\s*\)""")
    val offenders = ArrayList<String>()
    for (path in files) {
      val text = File(root, path).readText()
      for (m in size.findAll(text) + radius.findAll(text)) {
        val line = text.substring(0, m.range.first).count { it == '\n' } + 1
        offenders += "${File(path).name}:$line ${m.value}"
      }
    }
    println("R4 corpi e raggi a mano: ${offenders.size}: $offenders")
    assertTrue("corpi o raggi scritti a mano:\n" + offenders.joinToString("\n"), offenders.isEmpty())
  }
}
