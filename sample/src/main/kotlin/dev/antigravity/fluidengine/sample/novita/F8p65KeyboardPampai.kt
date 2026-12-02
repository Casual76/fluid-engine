package dev.antigravity.fluidengine.sample.novita

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationReceipts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistExecutor
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHistoryEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscriber
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscript
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscription
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatStore
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

// F8.65 · K-06 della Fluid Keyboard (`Fluid-keyboard/PIANO.md`, § 5.6): il PampAI finto della galleria parla anche il
// protocollo 5 di F8.63 (le chat di testo, `history none/full`, gli strumenti di scrittura) e detta come F8.64, con
// l'ospite vero dell'engine ([AiAssistHost]) e un modello finto che risponde sempre le stesse cose. Accetta la tastiera
// (`dev.pampa.keyboard.debug`, firmata con pampa.jks: e' un ospite di sviluppo), mostra cosa ha salvato e sa simulare un
// PampAI vecchio, il sì negato, la morte a meta', le risposte lente, l'attesa dell'annullamento e il riavvio: dal suo
// pannello («Prove della Fluid Keyboard») o con `adb` ([F8p65PampaiControl], protetto da DUMP). Tutto vive nel processo
// `:pampai` della galleria di debug (`dev.antigravity.fluidglass.debug`): un altro pacchetto da PampAI, niente in comune.

/** Il log del PampAI finto per la tastiera: `adb logcat -s F8p65`. Mai il testo dell'utente, solo cosa succede. */
internal const val F8p65LogTag = "F8p65"

/** I pacchetti della tastiera: quella vera e la build di prova firmata con pampa.jks. */
internal val F8p65KeyboardPackages: Set<String> = setOf(AiAssistPolicy.KeyboardPackage, AiAssistPolicy.KeyboardDevPackage)

/**
 * Le simulazioni, nelle `SharedPreferences` del processo `:pampai` (restano anche dopo un riavvio, finche' non si
 * spengono). Le legge l'ospite a ogni passo: si cambiano anche a dettatura in corso.
 */
internal object F8p65Lab {
  const val PrefsFile = "f8p65-pampai-prove"

  /** Dove muore il processo: una domanda o uno strumento (a meta' della risposta), la trascrizione, la pulizia. */
  const val DieAsk = "ask"
  const val DieTranscribe = "transcribe"
  const val DieClean = "clean"
  val DiePoints = listOf(DieAsk, DieTranscribe, DieClean)

  /** «Aspetta l'annullamento»: il passo resta fermo fino a qui (i limiti dell'ospite scadono prima). */
  const val HoldMaxMillis = 600_000L

  /** Quanto aspetta la morte dopo essere arrivata nel suo punto: il tempo di far partire gli invii gia' fatti. */
  const val DieAfterMillis = 300L

  /** Il tetto della lentezza (oltre non serve: tutti i limiti dell'ospite stanno sotto). */
  const val MaxSlowMillis = 600_000L

  /**
   * @param old PampAI vecchio: risponde col protocollo 4, senza `assist_history` ne' la dettatura (`needs_update`).
   * @param refuseSheet il foglio del sì risponde da solo «Non consentire» (il sì negato dalla persona).
   * @param voice il servizio della voce c'e' (spento: la dettatura con l'audio dice `not_ready`, resta il solo testo).
   * @param slowMillis quanto aspetta ogni passo prima di rispondere (domande, strumenti, trascrizione, pulizia).
   * @param hold ogni passo aspetta l'annullamento (o i limiti dell'ospite).
   * @param dieAt dove il processo muore, **una volta sola** ([DiePoints]); null: mai.
   * @param galleryAsKeyboard la galleria stessa ha la voce della tastiera (solo per le prove fra due processi).
   */
  data class Modes(
    val old: Boolean = false,
    val refuseSheet: Boolean = false,
    val voice: Boolean = true,
    val slowMillis: Long = 0L,
    val hold: Boolean = false,
    val dieAt: String? = null,
    val galleryAsKeyboard: Boolean = false,
  ) {
    fun summary(): String =
      "vecchio=${old.bit()} rifiuta=${refuseSheet.bit()} voce=${voice.bit()} lento=$slowMillis aspetta=${hold.bit()} " +
        "muore=${dieAt ?: "-"} galleria-tastiera=${galleryAsKeyboard.bit()}"

    private fun Boolean.bit() = if (this) 1 else 0
  }

  private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PrefsFile, Context.MODE_PRIVATE)

  fun modes(context: Context): Modes = prefs(context).let { p ->
    Modes(
      old = p.getBoolean("old", false),
      refuseSheet = p.getBoolean("refuse", false),
      voice = p.getBoolean("voice", true),
      slowMillis = p.getLong("slow", 0L),
      hold = p.getBoolean("hold", false),
      dieAt = p.getString("die", null)?.takeIf { it in DiePoints },
      galleryAsKeyboard = p.getBoolean("asKeyboard", false),
    )
  }

  /** Scrive subito (`commit`): chi muore un attimo dopo non deve ritrovare la stessa morte al riavvio. */
  fun update(context: Context, change: (Modes) -> Modes): Modes {
    val m = change(modes(context))
    prefs(context).edit()
      .putBoolean("old", m.old)
      .putBoolean("refuse", m.refuseSheet)
      .putBoolean("voice", m.voice)
      .putLong("slow", m.slowMillis.coerceIn(0L, MaxSlowMillis))
      .putBoolean("hold", m.hold)
      .putString("die", m.dieAt?.takeIf { it in DiePoints })
      .putBoolean("asKeyboard", m.galleryAsKeyboard)
      .commit()
    F8p65Diary.add("simulazioni: ${m.summary()}")
    return m
  }

  /** Come muore il processo `:pampai`. Le prove lo sostituiscono (sulla JVM c'e' un processo solo). */
  @Volatile var killer: () -> Unit = { Process.killProcess(Process.myPid()) }

  /** Prima di un passo: la lentezza, o l'attesa dell'annullamento. */
  suspend fun pace(context: Context, point: String) {
    val m = modes(context)
    if (m.hold) {
      F8p65Diary.add("aspetta l'annullamento: $point")
      delay(HoldMaxMillis)
    } else if (m.slowMillis > 0) {
      delay(m.slowMillis)
    }
  }

  /** Se la morte e' armata in [point]: la spegne (una volta sola) e muore. Non torna. */
  suspend fun dieIfArmed(context: Context, point: String) {
    if (modes(context).dieAt != point) return
    update(context) { it.copy(dieAt = null) }
    F8p65Diary.add("il processo muore: $point", F8p65Diary.Deaths)
    Log.i(F8p65LogTag, "MUORE $point")
    // Gli invii gia' fatti (il passo, «speso») partono ogni 50 ms: la tastiera li riceve, poi PampAI sparisce.
    delay(DieAfterMillis)
    killer()
    awaitCancellation()
  }
}

/** Il diario del PampAI finto: cosa e' successo, senza il testo dell'utente (solo tipi, lunghezze, codici). In memoria. */
internal object F8p65Diary {
  const val AsksNone = "domande_none"
  const val AsksFull = "domande_full"
  const val Transcriptions = "trascrizioni"
  const val Cleanings = "pulizie"
  const val Stopped = "fermate"
  const val Deaths = "morti"

  private const val Keep = 60
  private val lines = ArrayDeque<String>()
  private val counts = ConcurrentHashMap<String, Int>()

  fun add(line: String, count: String? = null) {
    val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ITALY).format(java.util.Date())
    synchronized(lines) {
      lines.addFirst("$time · $line")
      while (lines.size > Keep) lines.removeLast()
    }
    count?.let { counts.merge(it, 1) { a, b -> a + b } }
    Log.i(F8p65LogTag, line)
  }

  fun lines(): List<String> = synchronized(lines) { lines.toList() }
  fun count(key: String): Int = counts[key] ?: 0
  fun counts(): Map<String, Int> = counts.toSortedMap()

  fun clear() {
    synchronized(lines) { lines.clear() }
    counts.clear()
  }
}

/**
 * Le chat di testo della tastiera come le salva il PampAI finto (la sua «base di dati», in memoria): domanda e risposta,
 * **mai il testo del campo**. Le scrive solo una domanda con `history = full`.
 */
internal class F8p65Turns {
  data class Turn(val question: String, val answer: String, val atMillis: Long)

  private val map = ConcurrentHashMap<String, List<Turn>>()

  fun of(chatId: String): List<Turn> = map[chatId].orEmpty()
  fun add(chatId: String, turn: Turn) { map.merge(chatId, listOf(turn)) { a, b -> a + b } }
  fun remove(chatId: String) { map.remove(chatId) }
  fun all(): Map<String, List<Turn>> = map.toMap()
  fun clear() = map.clear()
}

/**
 * Le ricevute delle dettature in un file (`SharedPreferences`), come le terrebbe PampAI nel suo database: restano dopo
 * un riavvio, e cosi' i doppioni si scartano anche li'. Senza contenuto: la chiave (un'impronta), l'ora, i passi, l'esito.
 */
internal class F8p65Receipts(context: Context) : AiAssistDictationReceipts {
  private val prefs = context.applicationContext.getSharedPreferences(PrefsFile, Context.MODE_PRIVATE)

  /** Solo per le prove: dopo la «morte» il processo vecchio non scrive piu' (su un telefono vero non c'e' piu'). */
  @Volatile var frozen: Boolean = false

  override fun get(key: String): AiAssistDictationReceipt? = prefs.getString(key, null)?.let(::decode)

  override fun put(receipt: AiAssistDictationReceipt) {
    if (frozen) return
    prefs.edit().putString(receipt.key, encode(receipt)).commit()
  }

  override fun all(): List<AiAssistDictationReceipt> = prefs.all.values.mapNotNull { (it as? String)?.let(::decode) }

  override fun removeBefore(millis: Long) {
    if (frozen) return
    val old = all().filter { it.atMillis < millis }
    if (old.isEmpty()) return
    prefs.edit().apply { old.forEach { remove(it.key) } }.commit()
  }

  fun clear() { prefs.edit().clear().commit() }

  companion object {
    const val PrefsFile = "f8p65-ricevute"

    fun encode(r: AiAssistDictationReceipt): String = JSONObject()
      .put("key", r.key).put("at", r.atMillis).put("accepted", r.accepted).put("finished", r.finished)
      .put("outcome", r.outcome ?: JSONObject.NULL).put("spent", r.spent).toString()

    fun decode(s: String): AiAssistDictationReceipt? = runCatching {
      val o = JSONObject(s)
      AiAssistDictationReceipt(
        key = o.getString("key"),
        atMillis = o.getLong("at"),
        accepted = o.getBoolean("accepted"),
        finished = o.getBoolean("finished"),
        outcome = if (o.isNull("outcome")) null else o.getString("outcome"),
        spent = o.getBoolean("spent"),
      )
    }.getOrNull()
  }
}

/**
 * La tabella del PampAI finto, che cambia con [F8p65Lab.Modes.galleryAsKeyboard]: per le prove fra due processi la
 * galleria stessa prende la voce della tastiera (gli stessi ambiti, sempre col 5). Altrimenti e' [base].
 */
internal class F8p65Apps(private val context: Context, private val base: Map<String, AiAssistPolicy.Entry>) : AbstractMap<String, AiAssistPolicy.Entry>() {
  private val pkg = context.packageName

  private fun current(): Map<String, AiAssistPolicy.Entry> =
    if (F8p65Lab.modes(context).galleryAsKeyboard) base + (pkg to galleryAsKeyboard(pkg)) else base

  override val entries: Set<Map.Entry<String, AiAssistPolicy.Entry>> get() = current().entries
  override fun get(key: String): AiAssistPolicy.Entry? = current()[key]
  override fun containsKey(key: String): Boolean = current().containsKey(key)

  companion object {
    /** La galleria con la voce della tastiera: gli stessi ambiti e lo stesso «solo col 5». */
    fun galleryAsKeyboard(pkg: String): AiAssistPolicy.Entry =
      AiAssistPolicy.DEFAULT.getValue(AiAssistPolicy.KeyboardPackage).copy(packageName = pkg, name = "Fluid Glass come Fluid Keyboard")
  }
}

/**
 * Le risposte prevedibili del modello finto (funzioni pure, per le prove della tastiera). Tengono a capo, emoji,
 * @menzioni, indirizzi e siti: toccano solo parole intere.
 */
internal object F8p65Answers {
  /** Correggi: solo questi errori, parola intera; un testo senza errori torna uguale. */
  val Corrections: List<Pair<String, String>> = listOf(
    "un pò" to "un po'",
    "pò" to "po'",
    "perche" to "perché",
    "poiche" to "poiché",
    "qual'è" to "qual è",
    "qual'e" to "qual è",
    "c'e" to "c'è",
    "sopratutto" to "soprattutto",
    "daccordo" to "d'accordo",
    "propio" to "proprio",
    "teh" to "the",
    "recieve" to "receive",
    "definately" to "definitely",
    "dont" to "don't",
  )

  /** Rendi più chiaro: Correggi, poi via questi riempitivi (con la virgola dopo) e gli spazi doppi. */
  val Fillers: List<String> = listOf("cioè", "praticamente", "diciamo", "insomma", "tipo", "basically", "actually")

  /** I riempitivi della voce, che la pulizia della dettatura toglie. */
  val SpokenFillers: List<String> = listOf("ehm", "uhm", "eh", "allora", "so")

  private const val Before = "(?<![\\p{L}\\p{N}@._/'-])"
  private const val After = "(?![\\p{L}\\p{N}'@])"

  fun proofread(text: String): String = Corrections.fold(text) { t, (wrong, right) ->
    Regex(Before + Regex.escape(wrong) + After, RegexOption.IGNORE_CASE).replace(t) { m ->
      if (m.value.first().isUpperCase()) right.replaceFirstChar { it.uppercaseChar() } else right
    }
  }

  fun clarify(text: String): String {
    var t = proofread(text)
    Fillers.forEach { f -> t = Regex(Before + Regex.escape(f) + After + ",?[ \\t]*", RegexOption.IGNORE_CASE).replace(t, "") }
    t = t.replace(Regex("[ \\t]{2,}"), " ").replace(Regex("[ \\t]+(?=[,.;:!?])"), "")
    return t.lines().joinToString("\n") { it.trim(' ', '\t') }
  }

  /** Riscrivi con un'istruzione: «maiuscolo» e «minuscolo» si fanno; ogni altra istruzione si scrive in fondo, fra quadre. */
  fun custom(text: String, instruction: String): String {
    val i = instruction.lowercase()
    return when {
      "maiuscol" in i || "upper" in i -> text.uppercase()
      "minuscol" in i || "lower" in i -> text.lowercase()
      else -> text.trimEnd() + " [" + instruction.trim() + "]" + text.substring(text.trimEnd().length)
    }
  }

  /** Gli strumenti di scrittura per stile (`proofread`, `clarify`, `custom`; gli altri stili con lo stile davanti). */
  fun rewrite(text: String, style: String?, instruction: String?): String = when (style) {
    AiAssistTask.StyleProofread -> proofread(text)
    AiAssistTask.StyleClarify -> clarify(text)
    AiAssistTask.StyleCustom -> custom(text, instruction.orEmpty())
    else -> "[${style ?: AiAssistTask.StyleRewrite}] $text"
  }

  /** Traduci: la lingua d'arrivo davanti, il testo com'e'. */
  fun translate(text: String, target: String?): String = "[${target ?: "?"}] $text"

  private val ItalianWords = Regex("(?i)(?<![\\p{L}])(il|la|che|di|per|non|sono|ciao|grazie|perché|perche|è|questo|questa)(?![\\p{L}])")

  /** La lingua del testo, se la tastiera non la dice: «it» se ci sono parole italiane comuni, altrimenti «en». */
  fun detect(text: String): String = if (ItalianWords.containsMatchIn(text)) "it" else "en"

  /** La domanda: la ripete; nella chat dice il numero e la domanda di prima; il testo del campo solo contato, mai salvato. */
  fun answer(question: String, turn: Int?, previous: String?, fieldChars: Int?): String = buildString {
    if (turn == null) append("Aria finta: hai chiesto «").append(question.trim()).append("».")
    else {
      append("Aria finta, risposta ").append(turn).append(" in questa chat: hai chiesto «").append(question.trim()).append("».")
      if (previous != null) append(" Prima mi avevi chiesto «").append(previous.trim()).append("».")
    }
    if (fieldChars != null) append(" Ho letto anche il testo del campo (").append(fieldChars).append(" caratteri), che non salvo.")
  }

  /** I secondi di un WAV a 16 kHz mono a 16 bit (almeno 1). */
  fun seconds(bytes: Long): Int = ((bytes - AiAssistDictation.WavHeaderBytes).coerceAtLeast(0) / (AiAssistDictation.SampleRate * 2.0)).roundToInt().coerceAtLeast(1)

  /** Il testo grezzo della trascrizione finta: sempre lo stesso per la stessa durata, lingua e vocabolario. */
  fun transcript(bytes: Long, mime: String, language: String, vocabulary: List<String>): String {
    val english = language.lowercase().startsWith("en")
    val base = when {
      mime != AiAssistDictation.Wav && english -> "uhm so this is a compressed test dictation"
      mime != AiAssistDictation.Wav -> "ehm allora questa è una dettatura di prova compressa"
      english -> seconds(bytes).let { s -> "uhm so this is a test dictation of $s ${if (s == 1) "second" else "seconds"}" }
      else -> seconds(bytes).let { s -> "ehm allora questa è una dettatura di prova di $s ${if (s == 1) "secondo" else "secondi"}" }
    }
    val words = vocabulary.take(2)
    if (words.isEmpty()) return base
    return base + (if (english) " with " else " con ") + words.joinToString(if (english) " and " else " e ")
  }

  /**
   * La pulizia della dettatura: via i riempitivi della voce, la maiuscola, il punto; poi lo stile: `chat` minuscola e
   * senza punto, `email` col saluto e la firma, `notes` un punto elenco, `custom` l'istruzione fra quadre.
   */
  fun clean(raw: String, style: String?, instruction: String?, language: String?): String {
    var t = raw.trim()
    while (true) {
      val f = SpokenFillers.firstOrNull { f -> Regex("(?i)^" + Regex.escape(f) + "(?![\\p{L}])[,]?\\s*").containsMatchIn(t) } ?: break
      t = Regex("(?i)^" + Regex.escape(f) + "(?![\\p{L}])[,]?\\s*").replace(t, "")
    }
    t = Regex("(?i)(?<![\\p{L}])(ehm|uhm)(?![\\p{L}])[,]?\\s*").replace(t, "").trim()
    if (t.isEmpty()) return ""
    val sentence = t.replaceFirstChar { it.uppercaseChar() }.let { if (it.last() in ".!?") it else "$it." }
    val english = language?.lowercase()?.startsWith("en") == true
    return when (style) {
      AiAssistDictation.StyleChat -> sentence.replaceFirstChar { it.lowercaseChar() }.removeSuffix(".")
      AiAssistDictation.StyleEmail -> if (english) "Hello,\n\n$sentence\n\nBest regards" else "Buongiorno,\n\n$sentence\n\nCordiali saluti"
      AiAssistDictation.StyleNotes -> "- " + sentence.removeSuffix(".")
      AiAssistDictation.StyleCustom -> "$sentence [${instruction.orEmpty().trim()}]"
      else -> sentence
    }
  }

  /** I caratteri del testo del campo nel turno montato dall'ospite (`<field-…>`), null se non c'e'. */
  fun fieldChars(promptUser: String?): Int? {
    val user = promptUser ?: return null
    val m = Regex("<field-([0-9a-f]+)>\\n").find(user) ?: return null
    val end = user.indexOf("\n</field-${m.groupValues[1]}>", m.range.last + 1).takeIf { it >= 0 } ?: return null
    return end - (m.range.last + 1)
  }
}

/**
 * L'esecutore del PampAI finto: le domande del 5 (la tastiera) con le risposte di [F8p65Answers]; quelle della 3 e della
 * 4 (la galleria, Pampa Archive) restano al modello di prima ([inner]). Mantiene la promessa del 5: con `none` non
 * scrive niente; con `full` salva domanda e risposta nella chat ([turns]), mai il testo del campo.
 */
internal class F8p65KeyboardModel(
  private val context: Context,
  private val turns: F8p65Turns,
  private val inner: AiAssistExecutor,
  private val wallClock: () -> Long = { System.currentTimeMillis() },
) : AiAssistExecutor {
  override suspend fun execute(call: AiAssistCall, sink: AiAssistSink) {
    val history = call.history ?: return inner.execute(call, sink)
    val task = call.task
    val dictation = task.kind == AiAssistTask.KindDictate
    val point = if (dictation) F8p65Lab.DieClean else F8p65Lab.DieAsk
    val what = if (dictation) "pulizia (${task.style})" else listOfNotNull(task.kind, task.style).joinToString(" ")
    F8p65Diary.add(
      "$what · history $history · ${task.text.length} caratteri",
      when {
        dictation -> F8p65Diary.Cleanings
        history == AiAssistRequest.HistoryFull -> F8p65Diary.AsksFull
        else -> F8p65Diary.AsksNone
      },
    )
    try {
      F8p65Lab.pace(context, point)
      val chatId = call.chat?.chatId?.takeIf { history == AiAssistRequest.HistoryFull }
      val out = when (task.kind) {
        AiAssistTask.KindDictate -> F8p65Answers.clean(task.text, task.style, task.instruction, task.textLanguage)
        AiAssistTask.KindRewrite -> F8p65Answers.rewrite(task.text, task.style, task.instruction)
        AiAssistTask.KindTranslate -> {
          if (task.textLanguage == null) sink.textLanguage(F8p65Answers.detect(task.text))
          F8p65Answers.translate(task.text, task.targetLanguage)
        }
        else -> {
          val before = chatId?.let { turns.of(it) }
          F8p65Answers.answer(task.text, before?.let { it.size + 1 }, before?.lastOrNull()?.question, F8p65Answers.fieldChars(call.prompt?.user))
        }
      }
      stream(out, sink, point)
      // La chat di «Chiedi ad Aria» si salva a risposta finita: la domanda (call.task.text) e la risposta, mai il campo.
      if (chatId != null) turns.add(chatId, F8p65Turns.Turn(task.text, out, wallClock()))
    } catch (e: CancellationException) {
      F8p65Diary.add("fermata: $what", F8p65Diary.Stopped)
      throw e
    }
  }

  /** La risposta a parole (20 ms l'una); a meta' la morte, se e' armata qui. */
  private suspend fun stream(text: String, sink: AiAssistSink, point: String) {
    val words = Regex("\\S+\\s*|\\s+").findAll(text).map { it.value }.toList()
    words.forEachIndexed { i, w ->
      if (i == words.size / 2) F8p65Lab.dieIfArmed(context, point)
      delay(20)
      sink.text(w)
    }
    if (words.isEmpty()) F8p65Lab.dieIfArmed(context, point)
  }
}

/**
 * Il servizio di trascrizione finto: WAV e Ogg, italiano e inglese, la lingua rilevata (`auto`), 224 gettoni di
 * vocabolario come Whisper. Il grezzo e' sempre lo stesso ([F8p65Answers.transcript]). Spento con
 * [F8p65Lab.Modes.voice] falso: niente audio, resta il solo testo.
 */
internal class F8p65FakeTranscriber(private val context: Context) : AiAssistTranscriber {
  override fun capabilities(caller: AiAssistCaller): AiAssistDictationCapabilities? =
    if (F8p65Lab.modes(context).voice) Capabilities else null

  override suspend fun transcribe(call: AiAssistTranscription): AiAssistTranscript {
    F8p65Diary.add("trascrizione · ${call.bytes} byte · ${call.mime} · ${call.language ?: "auto"} · ${call.vocabulary.size} parole", F8p65Diary.Transcriptions)
    try {
      F8p65Lab.dieIfArmed(context, F8p65Lab.DieTranscribe)
      F8p65Lab.pace(context, F8p65Lab.DieTranscribe)
    } catch (e: CancellationException) {
      F8p65Diary.add("fermata: trascrizione", F8p65Diary.Stopped)
      throw e
    }
    val language = call.language ?: "it"
    return AiAssistTranscript(F8p65Answers.transcript(call.bytes, call.mime, language, call.vocabulary), language = language)
  }

  companion object {
    val Capabilities = AiAssistDictationCapabilities(
      formats = listOf(AiAssistDictation.Wav, "audio/ogg"),
      languages = listOf("it", "en"),
      auto = true,
    )
  }
}

/**
 * Cosa tiene il PampAI finto delle app che parlano come la tastiera: le voci in «Dalle app», le chat di testo con le
 * domande e le risposte salvate, le ricevute delle dettature (senza contenuto), le copie dell'audio rimaste.
 */
internal data class F8p65Inventory(
  val apps: Set<String>,
  val fromApps: List<AiAssistHistoryEntry>,
  val chats: List<Chat>,
  val receipts: List<AiAssistDictationReceipt>,
  val audioCopies: Int,
) {
  data class Chat(val chatId: String, val owner: String, val ready: Boolean, val questions: Int, val turns: List<F8p65Turns.Turn>)

  /** Qualcosa col testo dell'utente: con solo domande `none`, strumenti e dettature dev'essere falso. */
  val keepsText: Boolean get() = fromApps.isNotEmpty() || chats.isNotEmpty() || audioCopies > 0

  fun summary(): String =
    "dalle-app=${fromApps.size} chat=${chats.size} turni=${chats.sumOf { it.turns.size }} audio=$audioCopies ricevute=${receipts.size}"

  fun toJson(): JSONObject = JSONObject()
    .put("apps", JSONArray(apps.sorted()))
    .put("dalleApp", JSONArray(fromApps.map { e -> JSONObject().put("app", e.app).put("kind", e.kind).put("question", e.question).put("answer", e.answer).put("at", e.atMillis) }))
    .put("chat", JSONArray(chats.map { c ->
      JSONObject().put("chatId", c.chatId).put("owner", c.owner).put("ready", c.ready).put("questions", c.questions)
        .put("turns", JSONArray(c.turns.map { t -> JSONObject().put("question", t.question).put("answer", t.answer).put("at", t.atMillis) }))
    }))
    .put("ricevute", JSONArray(receipts.sortedBy { it.atMillis }.map { r -> JSONObject(F8p65Receipts.encode(r)) }))
    .put("copieAudio", audioCopies)

  companion object {
    /** Le app che contano: la tastiera, e la galleria quando ne fa le veci. */
    fun apps(context: Context): Set<String> =
      if (F8p65Lab.modes(context).galleryAsKeyboard) F8p65KeyboardPackages + context.packageName else F8p65KeyboardPackages

    fun of(context: Context): F8p65Inventory {
      val parts = F9p1FakePampai.parts(context)
      val apps = apps(context)
      val chats = parts.textChats.all().filter { it.owner in apps }.sortedBy { it.createdAtMillis }.map { r ->
        Chat(r.chatId, r.owner, r.ready, r.questions, parts.turns.of(r.chatId))
      }
      return F8p65Inventory(
        apps = apps,
        fromApps = F9p1FakePampai.history.entries().filter { it.app in apps },
        chats = chats,
        receipts = parts.receipts.all(),
        audioCopies = parts.audioDir.listFiles()?.size ?: 0,
      )
    }

    /** Svuota tutto quello che il PampAI finto tiene di queste app (anche le ricevute: i doppioni non si riconoscono piu'). */
    fun clear(context: Context) {
      val parts = F9p1FakePampai.parts(context)
      val apps = apps(context)
      apps.forEach { F9p1FakePampai.history.forget(it) }
      clearChats(parts.textChats, apps)
      parts.turns.clear()
      parts.receipts.clear()
      F8p65Diary.clear()
      F8p65Diary.add("svuotato: «Dalle app», chat, ricevute e diario")
    }

    private fun clearChats(store: AiAssistChatStore, apps: Set<String>) {
      store.all().filter { it.owner in apps }.forEach { store.remove(it.chatId) }
    }
  }
}

/**
 * I comandi di scena per `adb` (e per le prove fra due processi), nel processo `:pampai`. Il ricevitore
 * ([F8p65PampaiControl]) e' esportato **solo con `android.permission.DUMP`**: la shell di adb lo ha, le altre app no.
 *
 * ```
 * adb shell am broadcast -a dev.antigravity.fluidengine.sample.PAMPAI_FINTO \
 *   -n dev.antigravity.fluidglass.debug/dev.antigravity.fluidengine.sample.novita.F8p65PampaiControl --es cmd <comando> …
 * ```
 *
 * | `cmd` | Parametri | Che cosa fa |
 * |---|---|---|
 * | `state` | — | scrive `files/f8p65/stato.json` (simulazioni, cosa ha salvato, diario) e lo riassume nella risposta |
 * | `old` | `--ez on` | PampAI vecchio (protocollo 4): la tastiera riceve `needs_update` |
 * | `consent` | `--es state yes/no/ask`, `--es app` (di serie la `.debug`) | il sì della tastiera: dato, negato (blocco), da chiedere |
 * | `refuse` | `--ez on` | il foglio del sì risponde da solo «Non consentire» |
 * | `voice` | `--ez on` | il servizio della voce (spento: la dettatura con l'audio dice `not_ready`) |
 * | `slow` | `--ei ms` | ogni passo aspetta tanto prima di rispondere (0: spento) |
 * | `hold` | `--ez on` | ogni passo aspetta l'annullamento (o i limiti dell'ospite) |
 * | `die` | `--es at ask/transcribe/clean/off` | il processo muore la prossima volta in quel passo (una volta sola) |
 * | `restart` | — | il processo muore adesso; si riavvia alla prossima chiamata |
 * | `as-keyboard` | `--ez on` | la galleria stessa ha la voce della tastiera (per le prove fra due processi) |
 * | `reset` | — | spegne tutte le simulazioni (il sì resta com'e') |
 * | `clear` | — | svuota «Dalle app», le chat e le ricevute della tastiera, e il diario coi suoi conti |
 *
 * Esito: `result=1` se fatto, `0` se no, con una riga in `data`.
 */
internal object F8p65Control {
  const val Action = "dev.antigravity.fluidengine.sample.PAMPAI_FINTO"
  const val ExtraCommand = "cmd"

  /** L'extra che apre la pagina della tastiera nell'Activity del PampAI finto: `--es pagina tastiera`. */
  const val ExtraPage = "pagina"
  const val PageKeyboard = "tastiera"

  /** Il file dello stato, nella cartella dell'app (lo legge anche la prova strumentale, che ha lo stesso uid). */
  fun stateFile(context: Context): File = File(context.filesDir, "f8p65/stato.json")

  class Outcome(val ok: Boolean, val word: String, val restart: Boolean = false)

  fun run(context: Context, command: String?, extras: Bundle?): Outcome {
    val on = extras?.getBoolean("on", true) ?: true
    return when (command) {
      "state" -> {
        val file = stateFile(context)
        file.parentFile?.mkdirs()
        file.writeText(state(context).toString(2))
        Outcome(true, summary(context))
      }
      "old" -> modes(context) { it.copy(old = on) }
      "refuse" -> modes(context) { it.copy(refuseSheet = on) }
      "voice" -> modes(context) { it.copy(voice = on) }
      "hold" -> modes(context) { it.copy(hold = on) }
      "as-keyboard" -> modes(context) { it.copy(galleryAsKeyboard = on) }
      "slow" -> {
        // `--ei ms 20000` (o `--el`).
        val ms = extras?.takeIf { it.containsKey("ms") }?.let { b ->
          b.getInt("ms", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }?.toLong() ?: b.getLong("ms", -1L)
        } ?: return Outcome(false, "bad_ms")
        if (ms !in 0..F8p65Lab.MaxSlowMillis) return Outcome(false, "bad_ms")
        modes(context) { it.copy(slowMillis = ms) }
      }
      "die" -> {
        val at = extras?.getString("at")
        if (at != "off" && at !in F8p65Lab.DiePoints) return Outcome(false, "bad_at")
        modes(context) { it.copy(dieAt = at.takeIf { a -> a != "off" }) }
      }
      "consent" -> {
        val app = extras?.getString("app") ?: AiAssistPolicy.KeyboardDevPackage
        val host = F9p1FakePampai.host(context)
        if (host.policy.entryFor(app) == null) return Outcome(false, "bad_app")
        when (extras?.getString("state")) {
          "yes" -> host.setAppConsent(app, AiAssistConsentState.Allowed)
          "no" -> host.setAppConsent(app, AiAssistConsentState.Denied)
          "ask" -> host.forget(app)
          else -> return Outcome(false, "bad_state")
        }
        F8p65Diary.add("il sì di $app: ${host.consents.appConsent(app)}")
        Outcome(true, "consent=${host.consents.appConsent(app).name.lowercase()}")
      }
      "reset" -> {
        F8p65Lab.update(context) { F8p65Lab.Modes() }
        Outcome(true, summary(context))
      }
      "clear" -> {
        F8p65Inventory.clear(context)
        Outcome(true, summary(context))
      }
      "restart" -> {
        F8p65Diary.add("riavvio chiesto")
        Outcome(true, "restarting", restart = true)
      }
      else -> Outcome(false, "unknown_cmd")
    }
  }

  private fun modes(context: Context, change: (F8p65Lab.Modes) -> F8p65Lab.Modes): Outcome {
    F8p65Lab.update(context, change)
    return Outcome(true, summary(context))
  }

  /** Una riga: le simulazioni, cosa ha salvato, i conti del diario, il processo. */
  fun summary(context: Context): String {
    val d = F8p65Diary
    return F8p65Lab.modes(context).summary() + " | " + F8p65Inventory.of(context).summary() +
      " | none=${d.count(d.AsksNone)} full=${d.count(d.AsksFull)} trascrizioni=${d.count(d.Transcriptions)} " +
      "pulizie=${d.count(d.Cleanings)} fermate=${d.count(d.Stopped)} pid=${Process.myPid()}"
  }

  fun state(context: Context): JSONObject {
    val m = F8p65Lab.modes(context)
    return JSONObject()
      .put("pid", Process.myPid())
      .put("simulazioni", JSONObject().put("old", m.old).put("refuseSheet", m.refuseSheet).put("voice", m.voice)
        .put("slowMillis", m.slowMillis).put("hold", m.hold).put("dieAt", m.dieAt ?: JSONObject.NULL).put("galleryAsKeyboard", m.galleryAsKeyboard))
      .put("consensi", JSONObject().apply {
        val host = F9p1FakePampai.host(context)
        F8p65Inventory.apps(context).sorted().forEach { put(it, host.consents.appConsent(it).name.lowercase()) }
      })
      .put("salvato", F8p65Inventory.of(context).toJson())
      .put("conti", JSONObject(F8p65Diary.counts()))
      .put("diario", JSONArray(F8p65Diary.lines()))
  }
}

/** Il ricevitore dei comandi di scena (solo nella build di debug, processo `:pampai`, protetto da DUMP). */
class F8p65PampaiControl : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != F8p65Control.Action) return
    val outcome = runCatching { F8p65Control.run(context, intent.getStringExtra(F8p65Control.ExtraCommand), intent.extras) }
      .getOrElse { F8p65Control.Outcome(false, "error") }
    Log.i(F8p65LogTag, "COMANDO ${intent.getStringExtra(F8p65Control.ExtraCommand)} -> ${outcome.word}")
    resultCode = if (outcome.ok) 1 else 0
    resultData = outcome.word
    // Il riavvio dopo la risposta: adb la riceve, poi il processo muore.
    if (outcome.restart) Handler(Looper.getMainLooper()).postDelayed({ F8p65Lab.killer() }, 300)
  }
}

// ── Il pannello ──────────────────────────────────────────────────────────────────────────────────────────────

internal object F8p65Tags {
  const val Page = "f8p65-pagina"
  const val Saved = "f8p65-salvato"
  const val Old = "f8p65-vecchio"
  const val Diary = "f8p65-diario"
}

private fun F8p65Lab.Modes.slowLabel(): String = when {
  hold -> "Aspetta l'annullamento"
  slowMillis == 0L -> "No"
  else -> "${slowMillis / 1000.0} s".replace(".0 s", " s").replace('.', ',')
}

/** I passi della lentezza, a giro: niente, 5 s, 20 s, 70 s (oltre il minuto della trascrizione). */
private val SlowSteps = listOf(0L, 5_000L, 20_000L, 70_000L)

/**
 * «Prove della Fluid Keyboard», nel processo del PampAI finto: il sì della tastiera, le simulazioni, cosa ha salvato
 * (con «Svuota») e il diario. Si apre dalle sue impostazioni, o con
 * `adb shell am start -n dev.antigravity.fluidglass.debug/dev.antigravity.fluidengine.sample.novita.F9p1FakePampaiActivity --es pagina tastiera`.
 */
@Composable
internal fun F8p65KeyboardPage(onBack: () -> Unit) {
  val context = LocalContext.current
  var tick by remember { mutableIntStateOf(0) }
  // Il pannello si rinfresca da solo: la tastiera lavora mentre lo guardi.
  LaunchedEffect(Unit) { while (true) { delay(1_000); tick++ } }
  fun change(f: (F8p65Lab.Modes) -> F8p65Lab.Modes) { F8p65Lab.update(context, f); tick++ }
  val host = F9p1FakePampai.host(context)
  val app = AiAssistPolicy.KeyboardDevPackage
  // Tutto si rilegge a ogni giro di [tick].
  val modes = remember(tick) { F8p65Lab.modes(context) }
  val inventory = remember(tick) { F8p65Inventory.of(context) }
  val consent = remember(tick) { host.consents.appConsent(app) }
  val diaryLines = remember(tick) { F8p65Diary.lines().take(15) }
  FluidScreen(title = "Prove della Fluid Keyboard", subtitle = "PampAI finto della galleria", onBack = onBack, modifier = Modifier.testTag(F8p65Tags.Page)) {
    item(key = "sì") {
      Column {
        FluidSectionHeader(title = "Fluid Keyboard di prova")
        FluidListGroup {
          FluidToggleRow(
            title = "Può usare Aria",
            subtitle = when (consent) {
              AiAssistConsentState.Allowed -> "Sì: domande, strumenti, dettatura, chat"
              AiAssistConsentState.Denied -> "No: riceve «non autorizzata»"
              AiAssistConsentState.NotAsked -> "Non ancora chiesto: alla prima richiesta si apre il foglio del sì"
            },
            checked = consent == AiAssistConsentState.Allowed,
            onCheckedChange = { yes -> host.setAppConsent(app, if (yes) AiAssistConsentState.Allowed else AiAssistConsentState.Denied); tick++ },
          )
          FluidListDivider()
          FluidListRow(title = "Dimentica il sì", subtitle = "Alla prossima richiesta il foglio chiede di nuovo", onClick = { host.forget(app); tick++ })
        }
        FluidSectionFootnote("La tastiera di prova è $app, firmata con pampa.jks: questo PampAI finto è di sviluppo e la accetta.")
      }
    }
    item(key = "simulazioni") {
      Column {
        FluidSectionHeader(title = "Simulazioni")
        FluidListGroup {
          FluidToggleRow(
            title = "PampAI vecchio",
            subtitle = "Parla il protocollo 4: la tastiera mostra «Aggiorna PampAI» e non manda niente",
            checked = modes.old,
            onCheckedChange = { v -> change { it.copy(old = v) } },
            modifier = Modifier.testTag(F8p65Tags.Old),
          )
          FluidListDivider()
          FluidToggleRow(
            title = "Il foglio del sì dice no",
            subtitle = "Alla prima richiesta il foglio risponde da solo «Non consentire»",
            checked = modes.refuseSheet,
            onCheckedChange = { v -> change { it.copy(refuseSheet = v) } },
          )
          FluidListDivider()
          FluidToggleRow(
            title = "Servizio della voce",
            subtitle = if (modes.voice) "Pronto: WAV e Ogg, italiano e inglese, lingua rilevata" else "Spento: la dettatura con l'audio riceve «Apri PampAI», resta il solo testo",
            checked = modes.voice,
            onCheckedChange = { v -> change { it.copy(voice = v) } },
          )
          FluidListDivider()
          FluidListRow(
            title = "Risposte lente",
            subtitle = modes.slowLabel() + " · tocca per cambiare (5 s, 20 s, 70 s: oltre il minuto della trascrizione)",
            onClick = { change { m -> m.copy(slowMillis = SlowSteps[(SlowSteps.indexOf(m.slowMillis).coerceAtLeast(0) + 1) % SlowSteps.size], hold = false) } },
          )
          FluidListDivider()
          FluidToggleRow(
            title = "Aspetta l'annullamento",
            subtitle = "Ogni passo resta fermo finché la tastiera annulla (o scade il tempo)",
            checked = modes.hold,
            onCheckedChange = { v -> change { it.copy(hold = v) } },
          )
          F8p65Lab.DiePoints.forEach { point ->
            FluidListDivider()
            FluidToggleRow(
              title = when (point) {
                F8p65Lab.DieAsk -> "Muori a metà di una risposta"
                F8p65Lab.DieTranscribe -> "Muori durante la trascrizione"
                else -> "Muori durante la pulizia"
              },
              subtitle = "Una volta sola: il processo di PampAI si chiude in quel punto",
              checked = modes.dieAt == point,
              onCheckedChange = { v -> change { it.copy(dieAt = if (v) point else null) } },
            )
          }
          FluidListDivider()
          FluidListRow(
            title = "Riavvia PampAI adesso",
            subtitle = "Il processo si chiude (anche questa pagina) e riparte alla prossima richiesta; le ricevute restano",
            onClick = { F8p65Diary.add("riavvio dal pannello"); F8p65Lab.killer() },
          )
          FluidListDivider()
          FluidListRow(title = "Spegni tutte le simulazioni", subtitle = "Il sì resta com'è", onClick = { change { F8p65Lab.Modes() } })
        }
      }
    }
    item(key = "salvato") {
      Column(Modifier.testTag(F8p65Tags.Saved)) {
        FluidSectionHeader(title = "Cosa ha salvato", detail = if (inventory.keepsText) null else "Niente col testo della tastiera")
        FluidListGroup {
          FluidListRow(
            title = "Dalle app",
            subtitle = if (inventory.fromApps.isEmpty()) "Nessuna voce della tastiera" else "${inventory.fromApps.size} voci: " + inventory.fromApps.joinToString(" · ") { it.question.take(40) },
            disclosure = false,
          )
          FluidListDivider()
          FluidListRow(
            title = "Chat di «Chiedi ad Aria»",
            subtitle = if (inventory.chats.isEmpty()) "Nessuna chat" else "${inventory.chats.size} chat, ${inventory.chats.sumOf { it.turns.size }} domande salvate",
            disclosure = false,
          )
          inventory.chats.forEach { c ->
            FluidListDivider()
            FluidListRow(
              eyebrow = "chat ${c.chatId.take(8)} · ${if (c.ready) "pronta" else "in attesa"}",
              title = c.turns.lastOrNull()?.question ?: "Nessuna domanda ancora",
              titleMaxLines = 2,
              subtitle = c.turns.lastOrNull()?.answer ?: "—",
              subtitleMaxLines = 3,
              disclosure = false,
            )
          }
          FluidListDivider()
          FluidListRow(
            title = "Ricevute delle dettature",
            subtitle = if (inventory.receipts.isEmpty()) "Nessuna" else "${inventory.receipts.size}, senza testo: " +
              inventory.receipts.sortedByDescending { it.atMillis }.take(4).joinToString(" · ") { (it.outcome ?: "in corso") + if (it.spent) " (spesa)" else "" },
            disclosure = false,
          )
          FluidListDivider()
          FluidListRow(
            title = "Copie dell'audio",
            subtitle = if (inventory.audioCopies == 0) "Nessuna: cancellate appena trascritte" else "${inventory.audioCopies} file",
            disclosure = false,
          )
          FluidListDivider()
          FluidListRow(title = "Svuota", subtitle = "«Dalle app», le chat e le ricevute della tastiera", onClick = { F8p65Inventory.clear(context); tick++ })
        }
        FluidSectionFootnote("Con «none» (strumenti, dettature, incognito) qui non deve restare niente. Le ricevute non hanno testo: servono a non rifare una dettatura dopo un riavvio.")
      }
    }
    item(key = "diario") {
      Column(Modifier.testTag(F8p65Tags.Diary)) {
        val d = F8p65Diary
        FluidSectionHeader(
          title = "Diario",
          detail = "none ${d.count(d.AsksNone)} · full ${d.count(d.AsksFull)} · trascrizioni ${d.count(d.Transcriptions)} · pulizie ${d.count(d.Cleanings)} · fermate ${d.count(d.Stopped)}",
        )
        val lines = diaryLines
        FluidListGroup {
          if (lines.isEmpty()) FluidListRow(title = "Ancora niente", subtitle = "Qui compare cosa fa PampAI finto, senza il testo", disclosure = false)
          lines.forEachIndexed { i, line ->
            if (i > 0) FluidListDivider()
            FluidListRow(title = line.substringAfter(" · "), subtitle = line.substringBefore(" · "), disclosure = false, titleMaxLines = 2)
          }
        }
        FluidSectionFootnote(
          "Le stesse cose da adb: am broadcast -a ${F8p65Control.Action} -n ${context.packageName}/${F8p65PampaiControl::class.java.name} --es cmd state",
          Modifier.padding(bottom = 24.dp),
        )
      }
    }
  }
}
