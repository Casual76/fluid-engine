package dev.antigravity.fluidengine.ai.local

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.Locale
import java.util.regex.Pattern

// R38 · P-38b · I due tokenizer del nano, portati dal nucleo Kotlin della prova P-38a (app di prova, commit 87b18ea,
// `Tokenizers.kt`): la stessa logica, letta dal formato veloce del gestore ([LocalTokenizer]) invece che da org.json.
// La parita' col processore di Transformers (2.201 parole con gli stessi id, i testi divisi uguali) la ricontrolla
// l'orchestratore sul PC coi file veri (NucleoTest, PipelinePcTest).

/** Il segno d'inizio parola di SentencePiece, che e' anche il «vuoto» della testa CTC del nano. */
internal const val WordStart: String = "▁"

/** Python `str.casefold()` per quel che serve qui: ß → ss, ς → σ, İ → i̇. */
internal fun casefold(s: String): String =
  // Java applica la regola del sigma finale in lowercase(); casefold() di Python no: ς → σ sempre
  s.uppercase(Locale.ROOT).lowercase(Locale.ROOT).replace('ς', 'σ')

internal fun nfkc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC)

/** Le parole di un testo come `_split_words` del processore (lingue con gli spazi). */
internal fun splitWords(text: String): List<String> {
  var s = nfkc(text)
  s = buildString(s.length) { for (c in s) append(if (c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\u000C') ' ' else c) }
  if (s.isEmpty()) return emptyList()
  s = WordStart + s.replace(" ", WordStart)
  val pieces = ArrayList<String>()
  val cur = StringBuilder()
  for (c in s) {
    if (c.toString() == WordStart && cur.isNotEmpty()) {
      pieces.add(cur.toString())
      cur.setLength(0)
    }
    cur.append(c)
  }
  if (cur.isNotEmpty()) pieces.add(cur.toString())
  return pieces.map { p ->
    val w = p.replace(WordStart, " ")
    if (w.startsWith(" ")) w.substring(1) else w
  }
}

/**
 * Il tokenizer dei tempi del nano: il BPE di `alignment_tokenizer/tokenizer.json`, rifatto come in Hugging Face tokenizers
 * (normalizzatore, unione per rango, ripiego sui byte, `fuse_unk`). Gli id sono le classi della testa CTC.
 */
internal class LocalNanoAlignmentTokenizer(source: LocalTokenizer) {
  val vocab: Map<String, Int> = source.vocab
  private val ranks: Map<String, Int> = source.merges
  private val unkId: Int = source.unkId.takeIf { it >= 0 } ?: vocab["<unk>"] ?: 0
  val maxId: Int = vocab.values.maxOrNull() ?: -1
  val size: Int = vocab.size

  fun normalize(input: String): String {
    var s = Spaces.matcher(input).replaceAll(" ")
    s = ArabicDecimal.matcher(s).replaceAll(".")
    s = Drop.matcher(s).replaceAll("")
    s = s.trim { it == ' ' }
    s = nfkc(s)
    if (s.isEmpty()) return s
    return WordStart + s.replace(" ", WordStart)
  }

  /** Gli id del tokenizer dei tempi per una parola gia' passata da NFKC e casefold (vuoto compreso). */
  fun encode(word: String): List<Int> {
    val s = normalize(word)
    if (s.isEmpty()) return emptyList()
    val symbols = ArrayList<String>()
    var i = 0
    while (i < s.length) {
      val cp = s.codePointAt(i)
      val ch = String(Character.toChars(cp))
      i += Character.charCount(cp)
      if (vocab.containsKey(ch)) {
        symbols.add(ch)
      } else {
        val bytes = ch.toByteArray(Charsets.UTF_8).map { "<0x%02X>".format(it.toInt() and 0xFF) }
        if (bytes.all { vocab.containsKey(it) }) {
          symbols.addAll(bytes)
        } else if (symbols.isEmpty() || symbols.last() != "<unk>") {
          symbols.add("<unk>")
        }
      }
    }
    while (symbols.size > 1) {
      var best = Int.MAX_VALUE
      var bestIndex = -1
      for (k in 0 until symbols.size - 1) {
        val rank = ranks[symbols[k] + " " + symbols[k + 1]] ?: continue
        if (rank < best) {
          best = rank
          bestIndex = k
        }
      }
      if (bestIndex < 0) break
      symbols[bestIndex] = symbols[bestIndex] + symbols[bestIndex + 1]
      symbols.removeAt(bestIndex + 1)
    }
    return symbols.map { vocab[it] ?: unkId }
  }

  private companion object {
    // gli spazi Unicode (White_Space) scritti a mano: Android (ICU) rifiuta UNICODE_CHARACTER_CLASS e il \s del JVM
    // senza quel flag e' solo ASCII (avvertenza della prova P-38a)
    val Spaces: Pattern = Pattern.compile("[\\t\\n\\x{0B}\\f\\r\\x{1C}-\\x{1F}\\x{85}\\p{Z}]+")
    val ArabicDecimal: Pattern = Pattern.compile("(?<=[\\p{Nd}\\p{No}])\\x{066B}(?=[\\p{Nd}\\p{No}])")
    val Drop: Pattern = Pattern.compile("[[\\p{C}\\p{P}\\p{S}]&&[^.]]|\\.(?![\\p{Nd}\\p{No}])|(?<![\\p{Nd}\\p{No}])\\.")
  }
}

/**
 * Il tokenizer del testo del nano: dagli id del decoder al testo (i pezzi del vocabolario, gli speciali sotto
 * [SpecialTokens] saltati, i pezzi `<0xNN>` ricomposti in UTF-8) e il prompt del decoder.
 */
internal class LocalNanoTextTokenizer(source: LocalTokenizer) {
  private val ids: Map<String, Int> = source.vocab
  private val pieces: Array<String?> = arrayOfNulls<String>((ids.values.maxOrNull() ?: -1) + 1).also { array ->
    for ((piece, id) in ids) if (id >= 0) array[id] = piece
  }

  /** Quanti id ha il vocabolario del decoder. */
  val vocabSize: Int get() = pieces.size

  /** L'id di [token], o null. */
  fun id(token: String): Int? = ids[token]

  /**
   * Il prompt del decoder: ▁, inizio del contesto, della trascrizione, punteggiatura, modalita' ([mode] = `verbatim` o
   * `clean`), lingua. Null se il vocabolario non ha uno dei gettoni (una lingua o una modalita' che il modello non ha).
   */
  fun prompt(language: String, mode: String): LongArray? {
    val tokens = listOf(WordStart, "<|startofcontext|>", "<|startoftranscript|>", "<|pnc|>", "<|$mode|>", "<|$language|>")
    return LongArray(tokens.size) { (ids[tokens[it]] ?: return null).toLong() }
  }

  fun decode(tokens: List<Int>): String {
    val out = StringBuilder()
    val bytes = ByteArrayOutputStream()
    fun flush() {
      if (bytes.size() == 0) return
      val raw = bytes.toByteArray()
      val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
      try {
        out.append(decoder.decode(ByteBuffer.wrap(raw)))
      } catch (e: CharacterCodingException) {
        repeat(raw.size) { out.append('�') }
      }
      bytes.reset()
    }
    for (t in tokens) {
      if (t < SpecialTokens) continue
      val p = pieces.getOrNull(t) ?: continue
      if (p.length == 6 && p.startsWith("<0x") && p.endsWith(">")) {
        bytes.write(p.substring(3, 5).toInt(16))
        continue
      }
      flush()
      out.append(p.replace(WordStart, " "))
    }
    flush()
    var s = out.toString()
    if (s.startsWith(" ")) s = s.substring(1)
    return s.trim()
  }

  companion object {
    /** Gli id sotto questo sono gettoni speciali (il prompt, la fine): non diventano testo. */
    const val SpecialTokens: Int = 255

    /** La fine della trascrizione. */
    const val Eos: Int = 3
  }
}
