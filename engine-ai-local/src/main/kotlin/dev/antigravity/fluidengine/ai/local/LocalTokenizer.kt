package dev.antigravity.fluidengine.ai.local

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Un tokenizer BPE nel formato di Hugging Face (`tokenizer.json`: `model.vocab`, `model.merges`, `added_tokens`, il
 * pre-tokenizer `Metaspace` o `ByteLevel`), per i due usi del motore locale:
 *
 * - **il testo** ([decode]): dagli id del decoder alle parole;
 * - **i tempi** ([encodeWord]): le parole del testo negli id del tokenizer dei tempi (`alignment_tokenizer/`), che
 *   l'allineamento CTC ([LocalCtcAligner]) cerca nelle uscite delle teste dei tempi.
 *
 * **Il formato veloce** (avvertenza P-38a § 2.4: il JSON da 1,8 MB costa 0,6–0,7 s a ogni caricamento): [writeCache] scrive
 * accanto al JSON un file binario `<nome>.fluidtok` con l'impronta del JSON d'origine; [load] lo legge se l'impronta torna e
 * ripiega sul JSON se no (e lo riscrive). Il gestore lo prepara al [LocalModelStore.commit], nella cartella che ha creato.
 *
 * La parita' con il tokenizer ufficiale (2.201 parole con gli stessi id nella prova P-38a) si ricontrolla col file vero,
 * sul PC o sul tablet: qui le prove usano un tokenizer sintetico.
 */
class LocalTokenizer internal constructor(
  internal val vocab: Map<String, Int>,
  /** I ranghi delle unioni BPE, per coppia scritta «a b». */
  internal val merges: Map<String, Int>,
  internal val added: Map<Int, Boolean>,
  internal val unkId: Int,
  private val metaspace: String?,
  private val byteLevel: Boolean,
  /** L'impronta del JSON d'origine (vuota se non si sa). */
  val sourceSha256: String,
) {
  private val tokens: Array<String?> = arrayOfNulls<String>((vocab.values.maxOrNull() ?: -1) + 1).also { array ->
    vocab.forEach { (token, id) -> if (id >= 0) array[id] = token }
  }

  /** Quanti id ha il vocabolario (il piu' alto piu' uno). */
  val size: Int get() = tokens.size

  /** L'id di [token], o null. */
  fun id(token: String): Int? = vocab[token]

  /** Il pezzo con l'id [id], o null. */
  fun token(id: Int): String? = tokens.getOrNull(id)

  /**
   * Gli id di una parola (senza spazi), come il tokenizer di Hugging Face la scrive dopo uno spazio. Un carattere che il
   * vocabolario non ha diventa `unk` se c'e', se no si salta: l'allineamento lo tratta come una parola senza tempi.
   */
  fun encodeWord(word: String): IntArray {
    if (word.isEmpty()) return IntArray(0)
    val text = when {
      byteLevel -> ByteLevel.encode(" $word")
      metaspace != null -> metaspace + word
      else -> word
    }
    var symbols = ArrayList<String>()
    var i = 0
    while (i < text.length) {
      val cp = text.codePointAt(i)
      symbols += String(Character.toChars(cp))
      i += Character.charCount(cp)
    }
    while (symbols.size > 1) {
      var best = -1
      var bestRank = Int.MAX_VALUE
      for (j in 0 until symbols.size - 1) {
        val rank = merges[symbols[j] + " " + symbols[j + 1]] ?: continue
        if (rank < bestRank) {
          bestRank = rank
          best = j
        }
      }
      if (best < 0) break
      val merged = ArrayList<String>(symbols.size - 1)
      var j = 0
      while (j < symbols.size) {
        if (j < symbols.size - 1 && symbols[j] + " " + symbols[j + 1] == symbols[best] + " " + symbols[best + 1]) {
          merged += symbols[j] + symbols[j + 1]
          j += 2
        } else {
          merged += symbols[j]
          j++
        }
      }
      symbols = merged
    }
    val out = ArrayList<Int>(symbols.size)
    for (symbol in symbols) {
      val id = vocab[symbol]
      when {
        id != null -> out += id
        unkId >= 0 -> out += unkId
      }
    }
    return out.toIntArray()
  }

  /** Il testo degli id [ids]; i gettoni speciali ([skipSpecial]) si saltano. */
  fun decode(ids: IntArray, skipSpecial: Boolean = true): String {
    val builder = StringBuilder()
    for (id in ids) {
      if (skipSpecial && added[id] == true) continue
      builder.append(token(id) ?: continue)
    }
    val raw = builder.toString()
    return when {
      byteLevel -> ByteLevel.decode(raw)
      metaspace != null -> raw.replace(metaspace, " ")
      else -> raw
    }.trim()
  }

  companion object {
    /** Il suffisso del formato veloce, accanto al JSON. */
    const val CacheSuffix: String = ".fluidtok"

    private const val Magic = 0x464C544B // "FLTK"
    private const val FormatVersion = 1

    /** Legge un `tokenizer.json` di Hugging Face (BPE). */
    fun fromJson(text: String, sourceSha256: String = ""): LocalTokenizer {
      val root = Json.parseToJsonElement(text).jsonObject
      val model = root.getValue("model").jsonObject
      val type = model["type"]?.jsonPrimitive?.contentOrNull
      require(type == null || type == "BPE") { "Tokenizer non BPE: $type" }
      val vocab = HashMap<String, Int>()
      model.getValue("vocab").jsonObject.forEach { (token, id) -> vocab[token] = id.jsonPrimitive.int }
      val merges = HashMap<String, Int>()
      model["merges"]?.jsonArray?.forEachIndexed { rank, element ->
        val pair = when (element) {
          is JsonPrimitive -> element.content
          is JsonArray -> element.joinToString(" ") { it.jsonPrimitive.content }
          else -> return@forEachIndexed
        }
        merges.putIfAbsent(pair, rank)
      }
      val added = HashMap<Int, Boolean>()
      root["added_tokens"]?.jsonArray?.forEach { element ->
        val token = element.jsonObject
        val id = token.getValue("id").jsonPrimitive.int
        val content = token.getValue("content").jsonPrimitive.content
        vocab.putIfAbsent(content, id)
        added[id] = token["special"]?.jsonPrimitive?.booleanOrNull ?: true
      }
      val unk = model["unk_token"]?.jsonPrimitive?.contentOrNull?.let(vocab::get) ?: -1
      val pre = preTokenizers(root["pre_tokenizer"])
      val meta = pre.firstOrNull { it["type"]?.jsonPrimitive?.contentOrNull == "Metaspace" }
      val metaspace = meta?.let { it["replacement"]?.jsonPrimitive?.contentOrNull ?: "▁" }
      val byteLevel = pre.any { it["type"]?.jsonPrimitive?.contentOrNull == "ByteLevel" }
      return LocalTokenizer(vocab, merges, added, unk, metaspace, byteLevel, sourceSha256)
    }

    private fun preTokenizers(element: JsonElement?): List<JsonObject> {
      val obj = element as? JsonObject ?: return emptyList()
      val nested = obj["pretokenizers"] as? JsonArray ?: return listOf(obj)
      return nested.flatMap(::preTokenizers)
    }

    /**
     * Il tokenizer di [json]: dal formato veloce accanto se c'e', se la sua impronta d'origine e' [sha256] e, quando
     * [cacheSha256] c'e' (il gestore la scrive al commit), se **il file veloce stesso** ha quell'impronta: un formato
     * veloce diverso, anche con l'intestazione giusta, non si usa mai (R4 della revisione). Se no dal JSON, e il formato
     * veloce si riscrive (uguale byte per byte a quello del commit: la scrittura e' deterministica).
     */
    fun load(json: File, sha256: String, cacheSha256: String? = null): LocalTokenizer {
      val cache = File(json.path + CacheSuffix)
      val trusted = cacheSha256 == null || (cache.isFile && sha256Of(cache).equals(cacheSha256, ignoreCase = true))
      if (trusted) readCache(cache, sha256)?.let { return it }
      val tokenizer = fromJson(json.readText(), sha256)
      runCatching { tokenizer.writeTo(cache) }
      return tokenizer
    }

    private fun sha256Of(file: File): String {
      val digest = java.security.MessageDigest.getInstance("SHA-256")
      file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
          val read = input.read(buffer)
          if (read < 0) break
          digest.update(buffer, 0, read)
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Scrive il formato veloce di [json] (con l'impronta d'origine [sha256]) accanto al JSON. */
    fun writeCache(json: File, sha256: String): File {
      val cache = File(json.path + CacheSuffix)
      fromJson(json.readText(), sha256).writeTo(cache)
      return cache
    }

    /** Il tokenizer dal formato veloce [cache], o null se manca, e' di un'altra versione o di un altro JSON. */
    fun readCache(cache: File, sha256: String): LocalTokenizer? {
      if (!cache.isFile) return null
      return runCatching {
        DataInputStream(BufferedInputStream(cache.inputStream(), 1 shl 16)).use { input ->
          if (input.readInt() != Magic || input.readInt() != FormatVersion) return null
          val source = input.readUTF()
          if (!source.equals(sha256, ignoreCase = true)) return null
          val metaspace = if (input.readBoolean()) input.readUTF() else null
          val byteLevel = input.readBoolean()
          val unk = input.readInt()
          val vocab = HashMap<String, Int>()
          repeat(input.readInt()) { vocab[input.readUTF()] = input.readInt() }
          val merges = HashMap<String, Int>()
          repeat(input.readInt()) { rank -> merges[input.readUTF()] = rank }
          val added = HashMap<Int, Boolean>()
          repeat(input.readInt()) { added[input.readInt()] = input.readBoolean() }
          LocalTokenizer(vocab, merges, added, unk, metaspace, byteLevel, source)
        }
      }.getOrNull()
    }
  }

  private fun writeTo(cache: File) {
    val temp = File(cache.path + ".tmp")
    DataOutputStream(BufferedOutputStream(temp.outputStream(), 1 shl 16)).use { out ->
      out.writeInt(Magic)
      out.writeInt(FormatVersion)
      out.writeUTF(sourceSha256)
      out.writeBoolean(metaspace != null)
      metaspace?.let(out::writeUTF)
      out.writeBoolean(byteLevel)
      out.writeInt(unkId)
      // In un ordine fisso (id, poi testo): lo stesso JSON da' sempre lo stesso file, e la stessa impronta.
      out.writeInt(vocab.size)
      vocab.entries.sortedWith(compareBy<Map.Entry<String, Int>>({ it.value }, { it.key })).forEach { (token, id) ->
        out.writeUTF(token)
        out.writeInt(id)
      }
      val ordered = merges.entries.sortedWith(compareBy<Map.Entry<String, Int>>({ it.value }, { it.key }))
      out.writeInt(ordered.size)
      ordered.forEach { out.writeUTF(it.key) }
      out.writeInt(added.size)
      added.entries.sortedBy { it.key }.forEach { (id, special) ->
        out.writeInt(id)
        out.writeBoolean(special)
      }
    }
    if (!temp.renameTo(cache)) {
      cache.delete()
      check(temp.renameTo(cache)) { "Il tokenizer veloce non si scrive" }
    }
  }

  /** La mappa dei byte di GPT-2 (`ByteLevel`): ogni byte un carattere stampabile. */
  private object ByteLevel {
    private val toChar = CharArray(256)
    private val toByte = HashMap<Char, Int>()

    init {
      val printable = (33..126) + (161..172) + (174..255)
      var extra = 0
      for (b in 0..255) {
        val c = if (b in printable) b else 256 + extra++
        toChar[b] = c.toChar()
        toByte[c.toChar()] = b
      }
    }

    fun encode(text: String): String = text.toByteArray(Charsets.UTF_8).joinToString("") { toChar[it.toInt() and 0xFF].toString() }

    fun decode(text: String): String =
      String(ByteArray(text.length) { (toByte[text[it]] ?: '?'.code).toByte() }, Charsets.UTF_8)
  }
}
