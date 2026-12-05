package dev.antigravity.fluidengine.aiui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R7 · C5 (Muse 3): in `engine-ai-ui` ogni numero di movimento ha un nome in `FluidMotion`.
 *
 * La regola della fase 10 («Un solo vocabolario di movimento», `regole.md`) dice che un `tween(`, uno `spring(` o un
 * `keyframes` non portano numeri propri: un movimento nuovo si aggiunge a `FluidMotion`. `FluidMotionTokensTest` (in
 * `engine-ui`) prova che i token valgono quanto prima, ma non scansiona i moduli: fuori da `engine-ui` non c'era rete, e
 * `FluidAskAria` aveva scritto a mano la molla del volo (380), la coppia 220/90 del contenuto che segue la forma, il
 * cenno (900) e una dissolvenza ridotta (120) ripetuta in sette posti, due delle quali come costanti private del file.
 *
 * Qui si leggono i sorgenti di `engine-ai-ui` (senza i commenti): ogni chiamata nuda di `tween`, `spring`, `keyframes` o
 * `infiniteRepeatable` può avere come argomenti soltanto token di `FluidMotion` o di `FluidTextMotion` (di `engine-ui`),
 * le easing di Compose e i `RepeatMode`. Un numero, o una costante del file, la fa cadere.
 */
class R7c5MotionVocabularySourceTest {
  /** La cartella della repo: le prove girano dalla cartella del modulo, o dalla radice. */
  private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }

  private fun sources(): List<File> =
    File(root, "engine-ai-ui/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

  /** Il sorgente senza commenti (di blocco e di riga), con le righe al loro posto: i `tween(` dei KDoc non contano. */
  private fun withoutComments(text: String): String {
    val block = Regex("""(?s)/\*.*?\*/""").replace(text) { m -> m.value.replace(Regex("""[^\n]"""), " ") }
    return Regex("""(?m)(?<!:)//.*$""").replace(block, "")
  }

  /** Gli argomenti della chiamata che si apre in [open] (una parentesi tonda o graffa), parentesi annidate comprese. */
  private fun arguments(text: String, open: Int): String {
    val opening = text[open]
    val closing = if (opening == '(') ')' else '}'
    var depth = 0
    for (i in open until text.length) {
      when (text[i]) {
        opening -> depth++
        closing -> { depth--; if (depth == 0) return text.substring(open + 1, i) }
      }
    }
    return text.substring(open + 1)
  }

  /** Gli argomenti separati alla virgola più esterna, senza il nome dell'argomento (`easing = …`). */
  private fun split(args: String): List<String> {
    val out = ArrayList<String>()
    var depth = 0
    val current = StringBuilder()
    for (c in args) {
      when {
        c == '(' || c == '<' || c == '{' || c == '[' -> { depth++; current.append(c) }
        c == ')' || c == '>' || c == '}' || c == ']' -> { depth--; current.append(c) }
        c == ',' && depth == 0 -> { out += current.toString(); current.setLength(0) }
        else -> current.append(c)
      }
    }
    out += current.toString()
    return out.map { it.trim().replace(Regex("""^[A-Za-z]+\s*=\s*"""), "") }.filter { it.isNotEmpty() }
  }

  /** Un argomento di movimento che non porta numeri suoi: un token dell'engine, un'easing di Compose, un `RepeatMode`. */
  private fun isVocabulary(argument: String): Boolean =
    argument.startsWith("FluidMotion.") || argument.startsWith("FluidTextMotion.") || argument.startsWith("RepeatMode.") ||
      argument in setOf("LinearEasing", "FastOutSlowInEasing", "FastOutLinearInEasing", "LinearOutSlowInEasing")

  @Test fun everyMotionNumberOfEngineAiUiLivesInFluidMotion() {
    val call = Regex("""(?<![A-Za-z0-9_.])(tween|spring|keyframes|infiniteRepeatable)\s*(?:<[^>(]*>)?\s*([({])""")
    val offenders = ArrayList<String>()
    var seen = 0
    for (file in sources()) {
      val text = withoutComments(file.readText())
      for (m in call.findAll(text)) {
        seen++
        val open = m.groups[2]!!.range.first
        val args = arguments(text, open)
        val bad = if (m.groupValues[1] == "keyframes") listOf(args.trim().ifEmpty { "{}" }) else split(args).filterNot(::isVocabulary)
        if (bad.isNotEmpty()) {
          val line = text.substring(0, m.range.first).count { it == '\n' } + 1
          offenders += "${file.name}:$line ${m.groupValues[1]}(${bad.joinToString(", ")})"
        }
      }
    }
    println("R7-C5 movimento di engine-ai-ui: $seen chiamate nude, con numeri o costanti proprie ${offenders.size}: $offenders")
    assertTrue("la scansione non ha letto i sorgenti di engine-ai-ui (cartella: ${root.absolutePath})", seen >= 3)
    assertTrue(
      "numeri di movimento scritti a mano in engine-ai-ui (vanno in FluidMotion, con gli stessi valori):\n" + offenders.joinToString("\n"),
      offenders.isEmpty(),
    )
  }
}
