package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.JsonObject

// F8.64 · Gli attrezzi delle prove della dettatura (K-01): l'audio WAV finto, il servizio di trascrizione finto, la
// tastiera vista da PampAI (gli indirizzi del suo provider), la tastiera vera col registro degli indirizzi, l'ospite con
// la dettatura e il collegamento fra cliente e ospite.

internal object Dict {
  /** Un'altra app che detta (per i doppioni d'altri e le dettature d'altri). */
  const val Second = "dev.prova.altra.dettatura"
  val second = AiAssistCaller(Second, "Altra che detta")

  val pampai = AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 10_123)

  val policy = AiAssistPolicy(
    Kbd.policy.apps + (Second to AiAssistPolicy.Entry(Second, "Altra che detta", setOf(AiAssistPolicy.ScopeDictate), requiresHistory = true)),
  )

  fun consents(): InMemoryAiAssistConsentStore = Kbd.consents().apply { setAppConsent(Second, AiAssistConsentState.Allowed) }

  /** Il grezzo del servizio finto, con un riempitivo e una virgola detta. */
  const val Raw = "ehm ciao Marco virgola ci vediamo domani alle cinque"

  /** Il ripulito dell'esecutore finto. */
  const val Clean = "Ciao Marco, ci vediamo domani alle 5."
}

/** Un WAV canonico di [seconds] secondi: un tono di ampiezza [amplitude] (una voce finta), o silenzio con 0. */
internal fun wav(seconds: Double = 1.0, amplitude: Int = 4_000): ByteArray {
  val samples = (seconds * AiAssistDictation.SampleRate).toInt()
  val data = ByteArray(samples * 2)
  for (i in 0 until samples) {
    val v = (amplitude * sin(2 * PI * 440 * i / AiAssistDictation.SampleRate)).toInt()
    data[2 * i] = (v and 0xFF).toByte()
    data[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
  }
  return AiAssistDictation.wavHeader(data.size.toLong()) + data
}

/** Lo stesso WAV con [values] scritti a partire dal byte [at] (un'intestazione sbagliata). */
internal fun ByteArray.patched(at: Int, vararg values: Int): ByteArray = copyOf().also { b -> values.forEachIndexed { i, v -> b[at + i] = v.toByte() } }

/** L'audio della dettatura dai byte, col peso dichiarato [size]. */
internal fun audioOf(bytes: ByteArray, mime: String = AiAssistDictation.Wav, size: Long? = bytes.size.toLong()): AiAssistDictationAudio =
  AiAssistDictationAudio(object : AiAssistFileSource() {
    override val size: Long? = size
    override fun open(): InputStream = ByteArrayInputStream(bytes)
  }, mime)

/** Il servizio di trascrizione finto: le capacita' da cambiare, il copione, le chiamate e cosa ha visto. */
internal class FakeTranscriber(
  var caps: AiAssistDictationCapabilities? = AiAssistDictationCapabilities(),
  var script: suspend (AiAssistTranscription) -> AiAssistTranscript = { delay(100); AiAssistTranscript(Dict.Raw, "it") },
) : AiAssistTranscriber {
  val calls = ArrayList<AiAssistTranscription>()

  /** Quanti byte c'erano nella copia di PampAI quando il servizio l'ha letta (-1: la copia non c'era). */
  val sawBytes = ArrayList<Long>()
  var cancelled = 0

  override fun capabilities(caller: AiAssistCaller): AiAssistDictationCapabilities? = caps

  override suspend fun transcribe(call: AiAssistTranscription): AiAssistTranscript {
    calls += call
    sawBytes += if (call.audio.isFile) call.audio.length() else -1L
    try {
      return script(call)
    } catch (e: CancellationException) {
      cancelled++
      throw e
    }
  }
}

/**
 * La tastiera vista da PampAI: gli indirizzi del suo provider (i byte, un errore del tubo alla fine, un flusso che si
 * ferma: `read` da' 0 byte), chi possiede le autorita', quante volte un indirizzo e' stato aperto.
 */
internal class FakeKeyboardFiles : AiAssistFileReader {
  class Served(val bytes: ByteArray, val pipeError: String?, val pauseAt: Int?, val pauseReads: Int)

  val served = HashMap<String, Served>()
  val opened = ArrayList<String>()
  var owners: Map<String, String> = listOf(Kbd.Pkg, Dict.Second, Kbd.Other).associate { "$it.ai.attach" to it }
  private var next = 0

  /**
   * Un indirizzo che serve [bytes]. Con [pauseAt] il flusso, arrivato a quel byte, da' 0 byte per [pauseReads] letture
   * (ognuna e' una pausa di 10 ms dell'ospite: 5.000 letture sono 50 s); con [pauseReads] = [Int.MAX_VALUE] non riparte.
   */
  fun serve(bytes: ByteArray, pipeError: String? = null, pauseAt: Int? = null, pauseReads: Int = Int.MAX_VALUE, pkg: String = Kbd.Pkg, authority: String = "$pkg.ai.attach"): String {
    val uri = "content://$authority/f/gettoneDellaVoce${next++}xxxxx"
    served[uri] = Served(bytes, pipeError, pauseAt, pauseReads)
    return uri
  }

  override fun providerOwner(authority: String): String? = owners[authority]

  override fun open(uri: String): AiAssistIncoming {
    opened += uri
    val s = served[uri] ?: throw FileNotFoundException("chiuso")
    var position = 0
    var paused = 0
    var closed = false
    val stream = object : InputStream() {
      override fun read(): Int = throw UnsupportedOperationException()
      override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (closed) throw IOException("chiuso")
        if (s.pauseAt != null && position >= s.pauseAt && paused < s.pauseReads) { paused++; return 0 }
        if (position >= s.bytes.size) return -1
        val limit = if (s.pauseAt != null && position < s.pauseAt) s.pauseAt - position else s.bytes.size - position
        val n = minOf(len, limit)
        System.arraycopy(s.bytes, position, b, off, n)
        position += n
        return n
      }
    }
    return object : AiAssistIncoming {
      override val stream: InputStream = stream
      override fun checkError() { s.pipeError?.let { throw IOException("Remote error: $it") } }
      override fun close() { closed = true }
    }
  }
}

/** Le parti di PampAI per la dettatura, con lo spazio dell'audio in una cartella temporanea. */
internal class DictKit(caps: AiAssistDictationCapabilities? = AiAssistDictationCapabilities(), reader: AiAssistFileReader? = null) {
  val dir: File = Files.createTempDirectory("f8p64").toFile()
  val transcriber = FakeTranscriber(caps)
  val files = FakeKeyboardFiles()
  val receipts = InMemoryAiAssistDictationReceipts()
  val host = AiAssistDictationHost(transcriber, reader ?: files, DirectoryAiAssistAudioTemps(dir), receipts)

  /** Le copie dell'audio rimaste in PampAI. */
  fun temps(): List<File> = dir.listFiles()?.toList().orEmpty()
}

/** L'ospite con la dettatura ([kit]; null: un PampAI di F8.63, col 5 ma senza la dettatura). */
internal fun TestScope.dictHost(
  executor: AiAssistExecutor,
  kit: DictKit?,
  history: AiAssistHistory? = InMemoryAiAssistHistory(),
  texts: AiAssistTextChats? = AiAssistTextChats(InMemoryAiAssistChatStore()),
  consents: AiAssistConsentStore = Dict.consents(),
  limits: AiAssistLimits = AiAssistLimits(),
  policy: AiAssistPolicy = Dict.policy,
  ready: () -> ReadyState = { ReadyState(true) },
): AiAssistHost = AiAssistHost(
  executor, consents, policy, limits, ready, this, clock = { testScheduler.currentTime }, history = history,
  wallClock = { 1_764_000_000_000L + testScheduler.currentTime }, io = StandardTestDispatcher(testScheduler),
  texts = texts, dictation = kit?.host,
)

/** L'esecutore che pulisce: risponde [text] dopo 10 ms, per ogni dettatura. */
internal fun cleaner(text: String = Dict.Clean) = ScriptedExecutor { _, sink -> delay(10); sink.text(text) }

/** Una dettatura sul filo, come la scrive il cliente, con l'indirizzo [uri]. */
internal fun dictJson(request: AiAssistDictationRequest, uri: String? = null): JsonObject = AiAssistDictationProtocol.dictateRequest(request, uri)

/** Una dettatura dell'audio [bytes] servito dalla tastiera finta di [kit]. */
internal fun DictKit.audioJson(
  bytes: ByteArray,
  request: (AiAssistDictationAudio) -> AiAssistDictationRequest = { AiAssistDictationRequest(audio = it) },
  mime: String = AiAssistDictation.Wav,
  size: Long? = bytes.size.toLong(),
  pipeError: String? = null,
  pauseAt: Int? = null,
  pauseReads: Int = Int.MAX_VALUE,
  pkg: String = Kbd.Pkg,
): Pair<AiAssistDictationRequest, JsonObject> {
  val r = request(audioOf(bytes, mime, size))
  return r to dictJson(r, files.serve(bytes, pipeError, pauseAt, pauseReads, pkg))
}

/** Lo stato della dettatura dagli invii del canale finto. */
internal fun RecordingListener.dictation(opId: String): AiAssistDictationProgress = AiAssistDictationAssembler(opId).also { it.add(events) }.progress

/** I tipi degli eventi arrivati, coi passi e lo stato dell'audio: `phase:accepted`, `audio:received`, `raw`, `text`… */
internal fun RecordingListener.kinds(): List<String> = events.map { e ->
  when (e.type) {
    AiAssistProtocol.TYPE_PHASE, AiAssistProtocol.TYPE_AUDIO -> "${e.type}:${e.state}"
    else -> e.type
  }
}

/** La tastiera vera: gli indirizzi del suo provider (il registro dell'engine), i permessi dati e tolti. */
internal class KeyboardSide {
  val grants = ArrayList<Pair<String, String>>()
  val revokes = ArrayList<Pair<String, String>>()
  var offered = 0
  val timers = ManualTimers { 0L }
  val registry = AiAssistAttachmentRegistry(
    authority = "${Kbd.Pkg}.ai.attach",
    grant = { p, u -> grants += p to u },
    revoke = { p, u -> revokes += p to u },
    schedule = { d, t -> timers.schedule(d, t) },
    run = { it() },
  )
  val attacher = object : AiAssistAttacher {
    override fun offer(source: AiAssistFileSource, host: AiAssistHostInfo): AiAssistAttachmentHandle = error("la tastiera non manda file")

    override fun offerAudio(source: AiAssistFileSource, host: AiAssistHostInfo, transferMillis: Long): AiAssistAttachmentHandle {
      offered++
      return registry.offer(source, host.packageName, host.uid, transferMillis, transferMillis)
    }
  }

  /** PampAI legge l'indirizzo dal provider della tastiera (lo stesso registro), col suo uid. */
  val reader: AiAssistFileReader = object : AiAssistFileReader {
    override fun providerOwner(authority: String): String? = if (authority == "${Kbd.Pkg}.ai.attach") Kbd.Pkg else null

    override fun open(uri: String): AiAssistIncoming {
      val token = registry.tokenOf(uri) ?: throw FileNotFoundException()
      return registry.open(token, Dict.pampai.uid) { val p = TestPipe(); p.incoming() to p }
    }
  }
}

/**
 * Il collegamento fra il cliente della tastiera e l'ospite senza Binder, con la dettatura: ricorda i metodi e tutto quello
 * che passa ([wire]); sa perdere la risposta di `dictate` e far morire PampAI dopo tanti invii (da li' ogni chiamata
 * fallisce).
 */
internal class DictConnector(
  private val host: AiAssistHost?,
  private val caller: AiAssistCaller,
  private val negotiateWith: (JsonObject?) -> JsonObject = { host?.negotiate(it) ?: AiAssistProtocol.negotiate(it) },
) : AiAssistConnector {
  val wire = ArrayList<String>()
  val methods = ArrayList<String>()
  var loseDictateReplies = 0
  var dieAfterBatches: Int? = null
  var dead = false
  private var batches = 0
  private var hostDied: (() -> Unit)? = null

  /** PampAI muore adesso: il cliente lo sente, e da qui ogni chiamata fallisce. */
  fun kill() {
    dead = true
    hostDied?.invoke()
  }

  override fun open(host: AiAssistHostInfo): AiAssistConnection = object : AiAssistConnection {
    override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
      methods += method
      wire += json.toString()
      if (dead) return AiAssistReply.Failed
      val h = this@DictConnector.host
      val response = when (method) {
        AiAssistProtocol.METHOD_NEGOTIATE -> negotiateWith(json)
        AiAssistProtocol.METHOD_SCOPE -> h?.scope(caller, json)
        AiAssistProtocol.METHOD_DICTATE -> h?.let { host ->
          if (onHostDied != null) hostDied = onHostDied
          val listener = onBatch?.let { send ->
            AiAssistListener { batch ->
              if (dead) return@AiAssistListener true
              val index = batches++
              wire += batch
              dieAfterBatches?.let { if (index >= it) { dead = true; onHostDied?.invoke(); return@AiAssistListener true } }
              send(batch)
              true
            }
          }
          host.dictate(caller, json, listener).response
        }
        AiAssistProtocol.METHOD_DICTATE_STATUS -> h?.dictationStatus(caller, json)
        AiAssistProtocol.METHOD_DICTATE_CANCEL -> h?.cancelDictation(caller, json)
        AiAssistProtocol.METHOD_POLL -> h?.poll(caller, json)
        AiAssistProtocol.METHOD_CANCEL -> h?.cancel(caller, json)
        else -> BridgeProtocol.errorResponse("metodo sconosciuto: $method")
      }
      response?.let { wire += it.toString() }
      if (method == AiAssistProtocol.METHOD_DICTATE && loseDictateReplies > 0) { loseDictateReplies--; return AiAssistReply.Failed }
      return AiAssistReply.Ok(response)
    }

    override fun close() {}
  }
}

/** Il cliente della tastiera (solo il 5), con la tastiera vera per gli indirizzi dell'audio. */
internal fun TestScope.keyboardClient(connector: AiAssistConnector, side: KeyboardSide = KeyboardSide()): AiAssistClient =
  AiAssistClient(
    AiAssistClientConfig(requireHistory = true), { AiAssistClient.Located.Found(Dict.pampai) }, connector,
    StandardTestDispatcher(testScheduler), attacher = side.attacher,
  )
