package dev.antigravity.fluidengine.ai.local

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R38 · P-38b · Il motore del nano portato dal nucleo di P-38a ([LocalNanoEngine]) con **sessioni finte**: i due
 * tokenizer, la divisione in parole, l'allineamento (CTC e confini), il ciclo del decoder col tetto ai gettoni, i tempi
 * spostati del silenzio tagliato, i rifiuti senza ripiego silenzioso e il taglio del silenzio della prova. Nessun modello
 * vero: la parita' coi riferimenti (le 2.201 parole, PipelinePcTest) si rifa' sul PC coi file veri.
 */
class R38P38bNanoEngineTest {
  private lateinit var tmp: File

  @Before fun setUp() { tmp = Files.createTempDirectory("r38-nano").toFile() }
  @After fun tearDown() { tmp.deleteRecursively() }

  private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  /** Il tokenizer del testo sintetico: gli speciali sotto 255, i pezzi da 255, due pezzi di byte per «è». */
  private val textJson = """
    {"added_tokens":[{"id":0,"content":"<unk>","special":true},{"id":3,"content":"<|endoftext|>","special":true}],
     "model":{"type":"BPE","vocab":{"<unk>":0,"<|startofcontext|>":1,"<|startoftranscript|>":2,"<|endoftext|>":3,
       "<|pnc|>":4,"<|verbatim|>":5,"<|clean|>":6,"<|it|>":7,"<|en|>":8,"▁":9,
       "▁ciao":255,"▁mondo":256,"<0xC3>":257,"<0xA8>":258,"▁perch":259,"▁ehm":260},"merges":[]}}
  """.trimIndent()

  /** Il tokenizer dei tempi sintetico: ▁ e' il vuoto (id 1), le lettere, due byte, due unioni. */
  private val alignmentJson: String by lazy {
    val vocab = LinkedHashMap<String, Int>()
    vocab["<unk>"] = 0
    vocab["▁"] = 1
    ('a'..'z').forEach { vocab[it.toString()] = vocab.size }
    vocab["<0xC3>"] = vocab.size
    vocab["<0xA8>"] = vocab.size
    vocab["▁c"] = vocab.size
    vocab["ia"] = vocab.size
    val entries = vocab.entries.joinToString(",") { "\"${it.key}\":${it.value}" }
    """{"model":{"type":"BPE","unk_token":"<unk>","vocab":{$entries},"merges":["▁ c","i a"]}}"""
  }

  private val align: LocalNanoAlignmentTokenizer by lazy { LocalNanoAlignmentTokenizer(LocalTokenizer.fromJson(alignmentJson)) }
  private val text: LocalNanoTextTokenizer by lazy { LocalNanoTextTokenizer(LocalTokenizer.fromJson(textJson)) }

  private fun id(token: String) = align.vocab.getValue(token)

  // -----------------------------------------------------------------------------------------------------------------
  // I tokenizer e le parole
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `il tokenizer del testo fa il prompt e ricompone i byte`() {
    assertArrayEquals(longArrayOf(9, 1, 2, 4, 5, 7), text.prompt("it", "verbatim"))
    assertArrayEquals(longArrayOf(9, 1, 2, 4, 6, 8), text.prompt("en", "clean"))
    assertNull("una lingua che il vocabolario non ha", text.prompt("fr", "verbatim"))
    assertEquals("ciao mondo", text.decode(listOf(255, 256, 3)))
    assertEquals("perchè", text.decode(listOf(259, 257, 258)))
    assertEquals("gli speciali non diventano testo", "ciao", text.decode(listOf(1, 2, 255, 7)))
  }

  @Test fun `il tokenizer dei tempi normalizza, unisce per rango e ripiega sui byte`() {
    assertEquals(listOf(id("▁c"), id("ia"), id("o")), align.encode(casefold(nfkc("Ciao,"))))
    assertEquals(
      listOf(id("▁"), id("p"), id("e"), id("r"), id("c"), id("h"), id("<0xC3>"), id("<0xA8>")),
      align.encode(casefold(nfkc("perchè!"))),
    )
    // Due lettere fuori dal vocabolario e senza byte: un solo <unk> (fuse_unk).
    assertEquals(listOf(id("▁"), 0), align.encode("жж"))
    assertEquals("strasse", casefold("Straße"))
    assertEquals("σοφοσ", casefold("σοφος"))
    assertTrue(align.encode(casefold(nfkc("..."))).isEmpty())
  }

  @Test fun `le parole come le divide il processore`() {
    assertEquals(listOf("ciao", "mondo", "", "x"), splitWords("ciao\tmondo  x"))
    assertEquals(listOf("Ciao,", "perchè!"), splitWords("Ciao, perchè!"))
    assertTrue(splitWords("").isEmpty())
  }

  // -----------------------------------------------------------------------------------------------------------------
  // L'allineamento: la CTC a 80 ms e i confini a 10 ms
  // -----------------------------------------------------------------------------------------------------------------

  private val specFrames = 400
  private val classes: Int get() = align.maxId + 1

  /** La testa CTC sintetica: «ciao» nei fotogrammi 5–7, «mondo» nei 20–24, il vuoto altrove. */
  private fun ctc(): FloatArray {
    val frames = (specFrames + 7) / 8
    val out = FloatArray(frames * classes) { -10f }
    val placed = mapOf(5 to id("▁c"), 6 to id("ia"), 7 to id("o"), 20 to id("m"), 21 to id("o"), 22 to id("n"), 23 to id("d"), 24 to id("o"))
    for (f in 0 until frames) out[f * classes + (placed[f] ?: id("▁"))] = 10f
    return out
  }

  /** La testa dei confini sintetica: inizi a 42 e 163, fini a 62 e 197 (fotogrammi da 10 ms). */
  private fun boundaries(): FloatArray {
    val out = FloatArray(specFrames * 2) { -10f }
    for (t in listOf(42, 163)) out[2 * t] = 10f
    for (t in listOf(62, 197)) out[2 * t + 1] = 10f
    return out
  }

  @Test fun `l'allineamento della CTC e poi dei confini`() {
    val aligner = LocalNanoAligner(align, blank = id("▁"))
    val onlyCtc = aligner.align("ciao mondo", ctc(), classes, null, specFrames)
    assertNull(onlyCtc.error)
    assertEquals(listOf("ciao" to (0.40 to 0.64), "mondo" to (1.60 to 2.00)), onlyCtc.words.map { it.text to (r2(it.startS) to r2(it.endS)) })
    val refined = aligner.align("ciao mondo", ctc(), classes, boundaries(), specFrames)
    assertEquals(listOf("ciao" to (0.42 to 0.62), "mondo" to (1.63 to 1.97)), refined.words.map { it.text to (r2(it.startS) to r2(it.endS)) })
    // Troppe etichette per i fotogrammi: niente tempi, col motivo.
    val short = aligner.align("ciao mondo", ctc().copyOf(2 * classes), classes, null, 16)
    assertTrue(short.words.isEmpty() && short.error != null)
  }

  /** F3 · R8: sul pareggio x1 == x2 > x0 in forcedAlign sceglie il massimo (x1, come torchaudio), mai x0. */
  @Test fun `forcedAlign sul pareggio x1 uguale a x2 maggiore di x0 sceglie il massimo`() {
    val logp = floatArrayOf(
      -1f, -1f, -10f,
      -1f, -1f, -9f,
      -10f, -10f, -1f,
    )
    val path = LocalNanoAligner.forcedAlign(logp, frames = 3, classes = 3, targets = intArrayOf(1, 2), blank = 0)
    assertArrayEquals(intArrayOf(1, 0, 2), path)
  }

  private fun r2(x: Double) = Math.round(x * 100) / 100.0

  // -----------------------------------------------------------------------------------------------------------------
  // Il motore con le sessioni finte
  // -----------------------------------------------------------------------------------------------------------------

  /** Le sessioni finte: lo spettrogramma da' [specFrames], il decoder dice [script] e poi la fine (o mai, con [loop]). */
  private inner class FakeRunner(
    private val script: List<Int>,
    private val loop: Boolean = false,
    private val ctcClasses: Int = classes,
  ) : LocalNanoRunner {
    val steps = ArrayList<LongArray>()
    var closed = false

    override fun encode(audio: FloatArray): LocalNanoEncoded {
      var next = 0
      val decoder = object : LocalNanoDecoder {
        override fun step(ids: LongArray): FloatArray {
          steps += ids
          val logits = FloatArray(text.vocabSize) { -5f }
          val token = when {
            loop -> 256
            next < script.size -> script[next++]
            else -> LocalNanoTextTokenizer.Eos
          }
          logits[token] = 5f
          return logits
        }

        override fun close() = Unit
      }
      val frames = (specFrames + 7) / 8
      val logits = if (ctcClasses == classes) ctc() else FloatArray(frames * ctcClasses)
      return LocalNanoEncoded(logits, frames, ctcClasses, boundaries(), specFrames, decoder)
    }

    override fun close() {
      closed = true
    }
  }

  private fun file(path: String, role: String, bytes: ByteArray) = Triple(path, role, bytes)

  private suspend fun installed(alignment: Boolean = true, probes: Map<String, List<Int>> = emptyMap()): LocalInstalledModel {
    val files = buildList {
      add(file("preprocessor.onnx", LocalModelFile.Preprocessor, ByteArray(64) { 1 }))
      add(file("encoder.onnx", LocalModelFile.Encoder, ByteArray(64) { 2 }))
      add(file("decoder.onnx", LocalModelFile.Decoder, ByteArray(64) { 3 }))
      add(file("tokenizer.json", LocalModelFile.Tokenizer, textJson.toByteArray()))
      if (alignment) add(file("alignment_tokenizer/tokenizer.json", LocalModelFile.AlignmentTokenizer, alignmentJson.toByteArray()))
    }
    val manifest = LocalModelManifest(
      id = "nano", version = 1, title = "Nano (sintetico)", license = "Apache-2.0", languages = listOf("it", "en"),
      modes = listOf(LocalSpeechMode.Verbatim, LocalSpeechMode.Clean), alignmentProbes = probes,
      files = files.map { (path, role, bytes) -> LocalModelFile(path, sha(bytes), bytes.size.toLong(), "https://example.org/$path", role) },
    )
    val store = LocalModelStore(File(tmp, "models"), freeSpace = { Long.MAX_VALUE / 4 })
    for ((path, _, bytes) in files) assertTrue(store.receive(manifest, path, File(tmp, "in").apply { writeBytes(bytes) }))
    assertTrue(store.commit(manifest).committed)
    return store.open("nano")!!
  }

  /** Un secondo di silenzio e poi 3 s di «voce» (un tono): il modello taglia 0,8 s in testa. */
  private val clip: FloatArray = FloatArray(4 * 16_000) { i -> if (i < 16_000) 0f else (0.3 * sin(i * 2 * Math.PI * 220 / 16_000)).toFloat() }

  @Test fun `il ciclo del decoder, il testo e i tempi spostati del silenzio tagliato`() = runBlocking {
    val runner = FakeRunner(listOf(255, 256))
    val engine = LocalNanoEngine { _, _ -> runner }
    val model = LocalSpeechModel(installed(), engine).also { it.load() }
    val result = model.transcribe(clip, language = "it")
    assertEquals("ciao mondo", result.text)
    assertEquals(2, result.tokens)
    assertTrue(!result.truncated)
    assertEquals(LocalTiming.Word, result.timing)
    assertEquals(800L, result.trimmedMillis)
    assertEquals(listOf("ciao" to (1_220L to 1_420L), "mondo" to (2_430L to 2_770L)), result.words.map { it.text to (it.startMillis to it.endMillis) })
    // Il prompt al primo passo, poi un gettone alla volta.
    assertArrayEquals(longArrayOf(9, 1, 2, 4, 5, 7), runner.steps[0])
    assertArrayEquals(longArrayOf(255), runner.steps[1])
    assertArrayEquals(longArrayOf(256), runner.steps[2])
    assertEquals(3, runner.steps.size)
    model.close()
    assertTrue(runner.closed)
  }

  @Test fun `il tetto ai gettoni ferma il decoder`() = runBlocking {
    val runner = FakeRunner(emptyList(), loop = true)
    val model = LocalSpeechModel(installed(), LocalNanoEngine { _, _ -> runner }).also { it.load() }
    val result = model.transcribe(clip, language = "it", mode = LocalSpeechMode.Clean)
    // 3,2 s dopo il taglio: 6 gettoni al secondo, almeno 16 → 20.
    assertEquals(20, result.tokens)
    assertTrue(result.truncated)
    assertEquals(20, runner.steps.size)
    assertEquals("la modalita' nel prompt", 6L, runner.steps[0][4])
  }

  @Test fun `senza lingua o con una lingua che il vocabolario non ha, il motore rifiuta`() = runBlocking {
    val engine = LocalNanoEngine { _, _ -> FakeRunner(listOf(255)) }
    engine.load(installed(), LocalSpeechOptions())
    val none = runCatching { engine.decode(clip, null, LocalSpeechMode.Verbatim, 16) }.exceptionOrNull() as LocalSpeechException
    assertEquals(LocalSpeechException.LanguageRequired, none.reason)
    val fr = runCatching { engine.decode(clip, "fr", LocalSpeechMode.Verbatim, 16) }.exceptionOrNull() as LocalSpeechException
    assertEquals(LocalSpeechException.LanguageUnsupported, fr.reason)
  }

  @Test fun `senza il tokenizer dei tempi, o con quello sbagliato, segment e il motivo`() = runBlocking {
    val missing = LocalSpeechModel(installed(alignment = false), LocalNanoEngine { _, _ -> FakeRunner(listOf(255, 256)) }).also { it.load() }
    missing.transcribe(clip, language = "it").let {
      assertEquals("ciao mondo", it.text)
      assertEquals(LocalTiming.Segment, it.timing)
      assertEquals(LocalTiming.AlignmentTokenizerMissing, it.timingReason)
      assertTrue(it.words.isEmpty())
    }
    tmp.listFiles()?.forEach { it.deleteRecursively() }
    // Una parola di prova del manifesto che non torna: nessun ripiego silenzioso.
    val probe = LocalSpeechModel(installed(probes = mapOf("ciao" to listOf(1, 2, 3))), LocalNanoEngine { _, _ -> FakeRunner(listOf(255)) }).also { it.load() }
    probe.transcribe(clip, language = "it").let {
      assertEquals(LocalTiming.Segment, it.timing)
      assertEquals(LocalNanoEngine.AlignmentTokenizerMismatch, it.timingReason)
    }
    tmp.listFiles()?.forEach { it.deleteRecursively() }
    // La prova giusta passa.
    val good = LocalSpeechModel(installed(probes = mapOf("ciao" to listOf(id("▁c"), id("ia"), id("o")))), LocalNanoEngine { _, _ -> FakeRunner(listOf(255)) }).also { it.load() }
    assertEquals(LocalTiming.Word, good.transcribe(clip, language = "it").timing)
    tmp.listFiles()?.forEach { it.deleteRecursively() }
    // Le classi della testa CTC che non sono le posizioni del tokenizer dei tempi.
    val classesOff = LocalSpeechModel(installed(), LocalNanoEngine { _, _ -> FakeRunner(listOf(255), ctcClasses = classes + 1) }).also { it.load() }
    classesOff.transcribe(clip, language = "it").let {
      assertEquals(LocalTiming.Segment, it.timing)
      assertEquals(LocalNanoEngine.AlignmentTokenizerMismatch, it.timingReason)
    }
  }

  /** N3 · wordTiming riflette davvero lo stato del nano, non duplica il tokenizer dei tempi e timestamps = false salta la CTC. */
  @Test fun `il nano non duplica il tokenizer dei tempi, allinea wordTiming e salta i tempi se non chiesti`() = runBlocking {
    // 1. Con un probe sbagliato, wordTiming deve essere subito falso dopo load().
    val badProbe = LocalSpeechModel(installed(probes = mapOf("ciao" to listOf(1, 2, 3))), LocalNanoEngine { _, _ -> FakeRunner(listOf(255)) }).also { it.load() }
    assertFalse("con probe fallito wordTiming e' falso", badProbe.wordTiming)
    tmp.listFiles()?.forEach { it.deleteRecursively() }

    // 2. Con il nano, LocalSpeechModel non tiene una seconda copia del tokenizer dei tempi, e timestamps = false salta la CTC.
    val engine = LocalNanoEngine { _, _ -> FakeRunner(listOf(255, 256), ctcClasses = classes + 1) }
    val model = LocalSpeechModel(installed(), engine).also { it.load() }
    assertTrue(model.wordTiming)
    val field = LocalSpeechModel::class.java.getDeclaredField("alignment").apply { isAccessible = true }
    assertNull("LocalSpeechModel non duplica il tokenizer dei tempi del nano", field.get(model))

    val noTs = model.transcribe(clip, language = "it", timestamps = false)
    assertEquals("ciao mondo", noTs.text)
    assertEquals(LocalTiming.Segment, noTs.timing)
    assertEquals(LocalTiming.NotRequested, noTs.timingReason)
    assertNull("con timestamps = false il nano non esegue l'allineamento CTC", engine.timingProblem)
    assertTrue(model.wordTiming)

    // Chiedendo i tempi, il mismatch sulle classi CTC viene rilevato e aggiorna wordTiming.
    val withTs = model.transcribe(clip, language = "it", timestamps = true)
    assertEquals(LocalTiming.Segment, withTs.timing)
    assertEquals(LocalNanoEngine.AlignmentTokenizerMismatch, withTs.timingReason)
    assertFalse("dopo il mismatch CTC wordTiming diventa falso", model.wordTiming)
  }

  @Test fun `il taglio del silenzio della prova P-38a`() {
    val rate = 16_000
    val audio = FloatArray(rate * 7)
    val random = java.util.Random(38)
    for (i in audio.indices) audio[i] = (random.nextGaussian() * 0.0005).toFloat()
    for (i in 5 * rate until audio.size) audio[i] += (0.3 * sin(i * 2 * Math.PI * 220 / rate)).toFloat()
    val cut = LocalAudio.leadingSilenceToTrim(audio, LocalSpeechOptions())
    assertEquals(4.8, cut / rate.toDouble(), 0.02)
    assertEquals(0, LocalAudio.leadingSilenceToTrim(audio.copyOfRange(5 * rate - 4000, audio.size), LocalSpeechOptions()))
  }
}
