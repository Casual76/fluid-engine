package dev.antigravity.fluidengine.diagnostics

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R7-C2 · La guardia sui sorgenti: nel registro di Android non entrano né il posto né il nome di un file.
 *
 * Due difetti della review R7, della stessa famiglia. **Muse 1**: la cartolina della mappa scriveva `${request.camera.center}`
 * (latitudine e longitudine in chiaro) nei log. **W1 Sol 3**: gli errori multimediali (F8.96, E-65 ed E-73) scrivevano il
 * messaggio intero di Media3 e passavano al logger l'eccezione con tutte le sue cause, e la causa di un video spostato è il
 * percorso del file. La regola è quella di `FluidLog` («si scrive cosa è successo, mai il messaggio di un'eccezione»): il
 * codice tecnico sì, i dati no.
 *
 * Le prove di comportamento stanno nei moduli (`R7c2MediaLogPrivacyTest`, `R7c2PlaybackLogPrivacyTest`,
 * `R7c2MapLogPrivacyTest`, `R7c2PdfBridgeLogTest`); questa guarda **tutte** le chiamate a `Log.*` dei moduli che toccano
 * file, riproduzione, posti e disegni (mappa, visori, riproduzione, PDF, 3D, Markup), anche dove al PC non si può girare (il
 * motore vero della mappa, Filament), e quelle che verranno: una chiamata nuova che passa un'eccezione, il suo messaggio o
 * un posto fa cadere la prova.
 *
 * Una chiamata di log, qui, ha due argomenti: l'etichetta e la frase. Un terzo argomento è un'eccezione, e il logger ne
 * scrive la traccia con il messaggio di ogni causa. Per un'eccezione si scrive [FluidLogFailure.describe].
 */
class R7c2LogPrivacySourceTest {
  /** La cartella della repo: le prove girano dalla cartella del modulo, o dalla radice. */
  private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }

  private class LogCall(val where: String, val text: String, val arguments: List<String>)

  /** I moduli che toccano file, riproduzione e posti, e quante chiamate di log ci sono (per accorgersi di una guardia cieca). */
  private val modules = mapOf(
    "engine-map" to 9,
    "engine-viewer" to 4,
    "engine-playback" to 1,
    "engine-viewer-pdf" to 3,
    "engine-viewer-3d" to 2,
    "engine-ink" to 3,
  )

  /**
   * Le sole chiamate che passano un'eccezione: il `ServiceLoader` che non riesce a caricare un'estensione o una famiglia. Lì la
   * traccia è la diagnosi (una classe tolta da R8, un costruttore che cade) e porta nomi di classi, mai un file aperto.
   */
  private fun allowedWithThrowable(call: LogCall) = call.text.contains("non caricata")

  private val callStart = Regex("""(?<![A-Za-z0-9_])(?:android\.util\.)?Log\.[vdiwe]\(""")
  private val bannedWords = listOf(".message", "localizedMessage", "latitude", "longitude", ".center", "camera")

  // Un'eccezione scritta com'è dentro la frase: `$error`, `${failure}`; non `${e.id}` né `${describe(error)}`.
  private val rawThrowableInText = Regex("""\$\{?(?:error|failure|cause|throwable)\b\}?(?![\w.(])""")

  /** L'indice dopo la stringa che comincia in [from] (alla virgoletta), con i `${…}` e le virgolette che ha dentro. */
  private fun skipString(t: String, from: Int): Int {
    var i = from + 1
    while (i < t.length) {
      when {
        t[i] == '\\' -> i += 2
        t[i] == '"' -> return i + 1
        t[i] == '$' && i + 1 < t.length && t[i + 1] == '{' -> i = skipBraces(t, i + 1)
        else -> i++
      }
    }
    return t.length
  }

  /** L'indice dopo le graffe che si aprono in [from]: dentro c'è codice, con altre stringhe. */
  private fun skipBraces(t: String, from: Int): Int {
    var depth = 0
    var i = from
    while (i < t.length) {
      when (t[i]) {
        '"' -> { i = skipString(t, i); continue }
        '{' -> depth++
        '}' -> { depth--; if (depth == 0) return i + 1 }
      }
      i++
    }
    return t.length
  }

  /** L'indice della parentesi che chiude quella aperta in [open]. */
  private fun callEnd(t: String, open: Int): Int {
    var depth = 0
    var i = open
    while (i < t.length) {
      when (t[i]) {
        '"' -> { i = skipString(t, i); continue }
        '(' -> depth++
        ')' -> { depth--; if (depth == 0) return i }
      }
      i++
    }
    return t.length
  }

  /** Gli argomenti di primo livello di una chiamata: le virgole dentro stringhe, parentesi e graffe non contano. */
  private fun topLevel(args: String): List<String> {
    val out = ArrayList<String>()
    var depth = 0
    var from = 0
    var i = 0
    while (i < args.length) {
      when (args[i]) {
        '"' -> { i = skipString(args, i); continue }
        '(', '[', '{' -> depth++
        ')', ']', '}' -> depth--
        ',' -> if (depth == 0) { out += args.substring(from, i).trim(); from = i + 1 }
      }
      i++
    }
    out += args.substring(from).trim()
    return out.filter { it.isNotEmpty() }
  }

  /** Le chiamate a `Log.*` di [text], tranne quelle dentro un commento. */
  private fun scan(text: String, name: String): List<LogCall> {
    val out = ArrayList<LogCall>()
    for (m in callStart.findAll(text)) {
      val lineStart = text.lastIndexOf('\n', m.range.first) + 1
      val before = text.substring(lineStart, m.range.first).trimStart()
      if (before.startsWith("//") || before.startsWith("*") || before.startsWith("/*")) continue
      val open = m.range.last
      val args = text.substring(open + 1, callEnd(text, open))
      val line = text.substring(0, m.range.first).count { it == '\n' } + 1
      out += LogCall("$name:$line", args, topLevel(args))
    }
    return out
  }

  private fun calls(module: String): List<LogCall> =
    File(root, "$module/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }
      .flatMap { scan(it.readText(), "$module/${it.name}") }.toList()

  @Test
  fun `la guardia legge le chiamate di log come sono`() {
    val call = scan("""    Log.w(Tag, "a, (b) ${'$'}{if (x) "y, z" else "w"}", e)""", "prova").single()
    assertEquals(3, call.arguments.size)
    assertEquals("e", call.arguments.last())
    assertEquals(2, scan("""android.util.Log.d(T, "uno, due ${'$'}{f(a, b)}")""", "prova").single().arguments.size)
    assertTrue("un commento non conta", scan("// Log.w(T, \"x\", e)\n * Log.w(T, \"x\", e)", "prova").isEmpty())
    assertTrue(rawThrowableInText.containsMatchIn("«${'$'}error»"))
    assertTrue(!rawThrowableInText.containsMatchIn("${'$'}{describe(error)} e ${'$'}{e.id}"))
  }

  @Test
  fun `nessun log dei moduli di file riproduzione e mappa porta un'eccezione un messaggio o un posto`() {
    val offenders = ArrayList<String>()
    for ((module, atLeast) in modules) {
      val all = calls(module)
      assertTrue("$module: ${all.size} chiamate di log, ne attendo almeno $atLeast: la guardia non vede più i sorgenti", all.size >= atLeast)
      for (call in all) {
        if (call.arguments.size > 2 && !allowedWithThrowable(call)) offenders += "${call.where}: passa un'eccezione al logger (la traccia porta i messaggi di tutte le cause)"
        for (word in bannedWords) if (call.text.contains(word)) offenders += "${call.where}: scrive «$word»"
        if (rawThrowableInText.containsMatchIn(call.text)) offenders += "${call.where}: scrive un'eccezione dentro la frase"
      }
    }
    assertTrue("nel registro di Android finirebbero dati:\n" + offenders.joinToString("\n"), offenders.isEmpty())
  }
}
