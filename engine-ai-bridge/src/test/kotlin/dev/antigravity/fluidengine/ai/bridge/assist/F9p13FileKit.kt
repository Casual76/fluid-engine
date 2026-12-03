package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Files
import kotlinx.coroutines.test.TestScope

// F9.13 · Gli attrezzi delle prove dei file: l'archivio finto (l'app che manda), i PDF finti, il taglio delle pagine
// finto, i modelli finti, lo spazio delle copie in una cartella temporanea.

internal object Archive {
  const val Pkg = "dev.prova.archivio"
  const val Other = "dev.prova.altra"
  val caller = AiAssistCaller(Pkg, "Archivio")
  val other = AiAssistCaller(Other, "Altra")

  /** La tabella: l'archivio risponde e manda file; l'altra app manda file anche lei; la scuola no. */
  val policy = AiAssistPolicy(
    mapOf(
      Pkg to AiAssistPolicy.Entry(Pkg, "Archivio", setOf(AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopeFile)),
      Other to AiAssistPolicy.Entry(Other, "Altra", setOf(AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopeFile)),
      Apps.School to AiAssistPolicy.Entry(Apps.School, "Scuola", AiAssistPolicy.AllScopes),
    ),
  )

  fun consents(file: AiAssistConsentState = AiAssistConsentState.Allowed): InMemoryAiAssistConsentStore = InMemoryAiAssistConsentStore().apply {
    listOf(Pkg, Other, Apps.School).forEach { setAppConsent(it, AiAssistConsentState.Allowed) }
    setFileConsent(Pkg, file)
    setFileConsent(Other, file)
  }
}

/** Un PDF finto: l'intestazione vera, [pages] pagine segnate, e [filler] byte in piu' per il peso. */
internal fun fakePdf(pages: Int, filler: Int = 0): ByteArray =
  ("%PDF-1.7\n" + (1..pages).joinToString("") { "%%PAGINA $it\n" } + "x".repeat(filler) + "\n%%EOF\n").toByteArray(Charsets.ISO_8859_1)

/** Una foto finta: i primi byte di un JPEG. */
internal fun fakeJpeg(size: Int = 2_000): ByteArray = ByteArray(size) { i -> when (i) { 0 -> 0xFF.toByte(); 1 -> 0xD8.toByte(); 2 -> 0xFF.toByte(); else -> (i % 251).toByte() } }

/** Il taglio delle pagine finto: conta i segni «%%PAGINA», tiene quelli scelti. */
internal class FakePdfPages : AiAssistPdfPages {
  var crash = false
  val cuts = ArrayList<Pair<Int, Int>>()

  override fun count(file: File): Int {
    if (crash) throw IllegalStateException("PdfBox e' caduto")
    return Regex("%%PAGINA (\\d+)").findAll(file.readText(Charsets.ISO_8859_1)).count()
  }

  override fun keep(file: File, from: Int, to: Int, out: File) {
    cuts += from to to
    out.writeText("%PDF-1.7\n" + (from..to).joinToString("") { "%%PAGINA $it\n" } + "%%EOF\n", Charsets.ISO_8859_1)
  }
}

/**
 * L'archivio finto visto da PampAI: gli indirizzi che serve (byte, un errore del tubo alla fine, un errore a meta'), chi
 * possiede il provider, quante volte un indirizzo e' stato aperto.
 */
internal class FakeArchive(val pkg: String = Archive.Pkg) : AiAssistFileReader {
  class Served(val bytes: ByteArray, val pipeError: String? = null, val breakAfter: Int? = null)

  val served = HashMap<String, Served>()
  val opened = ArrayList<String>()
  var owners: Map<String, String> = mapOf("$pkg.ai.attach" to pkg)
  private var next = 0

  fun serve(bytes: ByteArray, pipeError: String? = null, breakAfter: Int? = null, authority: String = "$pkg.ai.attach"): String {
    val uri = "content://$authority/f/gettoneDiProva${next++}xxxxxx"
    served[uri] = Served(bytes, pipeError, breakAfter)
    return uri
  }

  override fun providerOwner(authority: String): String? = owners[authority]

  override fun open(uri: String): AiAssistIncoming {
    opened += uri
    val s = served[uri] ?: throw FileNotFoundException("chiuso")
    val base: InputStream = ByteArrayInputStream(s.bytes)
    val stream = if (s.breakAfter == null) base else object : InputStream() {
      var n = 0
      override fun read(): Int {
        if (n >= s.breakAfter) throw IOException("l'app e' morta")
        n++
        return base.read()
      }
      override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (n >= s.breakAfter) throw IOException("l'app e' morta")
        val r = base.read(b, off, minOf(len, s.breakAfter - n))
        if (r > 0) n += r
        return r
      }
    }
    return object : AiAssistIncoming {
      override val stream: InputStream = stream
      override fun checkError() { s.pipeError?.let { throw IOException("Remote error: $it") } }
      override fun close() {}
    }
  }
}

/** I modelli finti: le capacita' della prossima domanda, da cambiare a meta' prova (il modello che cambia). */
internal class FakeModels(var caps: AiAssistFileCapabilities?) : AiAssistFileModels {
  val asked = ArrayList<String?>()
  override fun capabilities(caller: AiAssistCaller, chatId: String?): AiAssistFileCapabilities? { asked += chatId; return caps }
}

internal object Caps {
  /** Un modello che legge i PDF (100 pagine) e guarda le foto. */
  val readsPdf = AiAssistFileCapabilities(
    cost = AiAssistFileCapabilities.CostLow,
    original = AiAssistFileCapabilities.Original(
      types = listOf(
        AiAssistFileCapabilities.OriginalType(AiAssistFileTypes.Pdf, 100),
        AiAssistFileCapabilities.OriginalType(AiAssistFileTypes.Jpeg),
        AiAssistFileCapabilities.OriginalType(AiAssistFileTypes.Png),
      ),
    ),
  )

  /** Lo stesso, che legge al piu' 40 pagine. */
  val forty = readsPdf.copy(original = readsPdf.original.copy(types = listOf(AiAssistFileCapabilities.OriginalType(AiAssistFileTypes.Pdf, 40), AiAssistFileCapabilities.OriginalType(AiAssistFileTypes.Jpeg))))

  /** Un modello che legge solo testo (Groq). */
  val textOnly = AiAssistFileCapabilities.textOnly(chars = 1_000, cost = AiAssistFileCapabilities.CostFree)

  /** Un modello che legge i PDF ma non guarda le foto. */
  val pdfNoPhotos = readsPdf.copy(original = readsPdf.original.copy(types = listOf(AiAssistFileCapabilities.OriginalType(AiAssistFileTypes.Pdf, 100))))
}

/** Le parti di PampAI per i file, con lo spazio in una cartella temporanea. */
internal class FilesKit(caps: AiAssistFileCapabilities? = Caps.readsPdf) {
  val dir: File = Files.createTempDirectory("f9p13").toFile()
  val chats = InMemoryAiAssistChatStore()
  val storage = DirectoryAiAssistFileStorage(dir)
  val pdf = FakePdfPages()
  val archive = FakeArchive()
  val models = FakeModels(caps)
  val host = AiAssistFileHost(chats, storage, pdf, archive, models)

  /** I file rimasti nello spazio: i temporanei e le copie. */
  fun temps(): List<File> = File(dir, "tmp").listFiles()?.toList().orEmpty()
  fun kept(): List<File> = File(dir, "kept").listFiles()?.toList().orEmpty()
}

/** Una domanda della 4 sul filo, come la scriverebbe il cliente. */
internal fun askFile(
  question: String,
  chat: AiAssistChat,
  name: String = "Contratto affitto.pdf",
  type: String = AiAssistFileTypes.Pdf,
  form: String = AiAssistFileForm.Original,
  bytes: ByteArray? = null,
  size: Long? = bytes?.size?.toLong(),
  uri: String? = null,
  pages: AiAssistPageRange? = null,
  sendId: String = AiAssistChatIds.next(),
  tools: String = AiAssistRequest.ToolsNone,
): kotlinx.serialization.json.JsonObject {
  val source = object : AiAssistFileSource() {
    override val size: Long? = size
    override fun open(): InputStream = ByteArrayInputStream(bytes ?: ByteArray(0))
  }
  val file = if (uri != null) AiAssistFile(name, type, form, source, pages) else null
  val request = AiAssistRequest(AiAssistTask.answer(question), chat = chat, file = file, tools = tools, language = "it")
  val json = AiAssistProtocol.askRequest(request, sendId, uri)
  // askRequest scrive sempre `none`: per la prova che l'ospite lo impone, si riscrive quello che chiede l'app.
  return if (tools == AiAssistRequest.ToolsNone) json else kotlinx.serialization.json.JsonObject(json + ("tools" to kotlinx.serialization.json.JsonPrimitive(tools)))
}

/** L'host della 4 nelle prove. */
internal fun TestScope.filesHost(
  executor: AiAssistExecutor,
  kit: FilesKit,
  consents: AiAssistConsentStore = Archive.consents(),
  limits: AiAssistLimits = AiAssistLimits(),
  log: ((String) -> Unit)? = null,
  history: AiAssistHistory? = null,
): AiAssistHost = host(executor, consents, limits = limits, files = kit.host, policy = Archive.policy, log = log, history = history)

/** Un tubo nella memoria, per le prove del provider: chi legge vede l'errore di chi scrive alla fine. */
internal class TestPipe(bufferBytes: Int = 1 shl 20) : AiAssistAttachmentPipe {
  val input = PipedInputStream(bufferBytes)
  override val sink: OutputStream = PipedOutputStream(input)
  @Volatile var error: String? = null
  @Volatile var finished = false

  override fun finish() { finished = true; sink.close() }
  override fun fail(message: String) { error = message; runCatching { sink.close() } }

  /** Come lo vede PampAI: il flusso, e alla fine `checkError`. */
  fun incoming(): AiAssistIncoming = object : AiAssistIncoming {
    override val stream: InputStream = input
    override fun checkError() { error?.let { throw IOException("Remote error: $it") } }
    override fun close() { runCatching { input.close() } }
  }
}

/** I tempi a mano: i lavori si fanno partire con [fire]. */
internal class ManualTimers(private val now: () -> Long) {
  private class Task(val at: Long, val run: () -> Unit) { var cancelled = false }
  private val tasks = ArrayList<Task>()

  fun schedule(delay: Long, run: () -> Unit): () -> Unit {
    val t = Task(now() + delay, run)
    synchronized(tasks) { tasks += t }
    return { t.cancelled = true }
  }

  /** Fa partire i lavori scaduti a [time]. */
  fun fire(time: Long) {
    while (true) {
      val due = synchronized(tasks) { tasks.firstOrNull { !it.cancelled && it.at <= time }?.also { tasks.remove(it) } } ?: break
      due.run()
    }
  }
}
