package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProtocol.str
import java.security.MessageDigest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** F8.148: formato della migrazione, indipendente dalla versione delle domande in diretta. */
internal object AiAssistImportProtocol {
  const val Version = 1
  const val MaxChunkBytes = 256 * 1024
  // Bundle scrive una String come UTF-16. Si lascia spazio anche all'intestazione della transazione.
  const val MaxChunkChars = 120 * 1024
  const val MaxThreadBytes = 8 * 1024 * 1024
  const val MaxTurns = 4096
  const val MaxTurnsPerChunk = 128
  private const val MaxTextChars = 16 * 1024
  private const val MaxIdChars = 256
  private const val MaxTitleChars = 160
  private val TitleSpaces = Regex("[\\p{Cc}\\s]+")
  private val Hash = Regex("[0-9a-f]{64}")

  enum class Status(val wire: String) {
    Pending("pending"),
    Imported("imported"),
    AlreadyImported("already_imported"),
    Incomplete("incomplete"),
    Rejected("rejected"),
  }

  data class Chunk(
    val header: AiAssistImportThread,
    val digest: String,
    val index: Int,
    val count: Int,
    val turnCount: Int,
    val turns: List<AiAssistImportTurn>,
  ) {
    val last: Boolean get() = index == count - 1
  }

  fun plan(thread: AiAssistImportThread): List<Chunk>? {
    if (thread.turns.size !in 1..MaxTurns) return null
    val header = normalizeHeader(thread.copy(turns = emptyList())) ?: return null
    val turns = thread.turns.toList()
    val digest = digestFor(header)
    // Usa gli indici piu' lunghi possibili per calcolare il costo fisso, prima di sapere quanti blocchi usciranno.
    val envelope = json(Chunk(header, "0".repeat(64), MaxTurns - 1, MaxTurns, MaxTurns, emptyList())).toString()
    val baseBytes = envelope.utf8Size()
    val groups = ArrayList<List<AiAssistImportTurn>>()
    var group = ArrayList<AiAssistImportTurn>()
    var bytes = baseBytes
    var chars = envelope.length
    var threadBytes = headerJson(header).toString().utf8Size()
    for (turn in turns) {
      if (!validTurn(turn)) return null
      val encoded = turnJson(turn).toString()
      val encodedBytes = addTurnToDigest(digest, encoded)
      threadBytes += encodedBytes
      if (threadBytes > MaxThreadBytes) return null
      if (group.size == MaxTurnsPerChunk || bytes + encodedBytes > MaxChunkBytes || chars + encoded.length + 1 > MaxChunkChars) {
        groups += group
        group = ArrayList()
        bytes = baseBytes
        chars = envelope.length
      }
      group += turn
      bytes += encodedBytes
      chars += encoded.length + 1
    }
    groups += group
    val hash = digest.hex()
    return groups.mapIndexed { index, part -> Chunk(header, hash, index, groups.size, turns.size, part) }
  }

  fun supported(response: JsonObject?): Boolean =
    (response?.get("import") as? JsonObject)?.number("version") == Version.toLong()

  fun fits(text: String): Boolean = text.length <= MaxChunkChars && text.utf8Size() <= MaxChunkBytes

  fun json(chunk: Chunk): JsonObject = buildJsonObject {
    put("version", Version)
    headerJson(chunk.header).forEach { (key, value) -> put(key, value) }
    put("digest", chunk.digest)
    put("chunkIndex", chunk.index)
    put("chunkCount", chunk.count)
    put("turnCount", chunk.turnCount)
    put("turns", JsonArray(chunk.turns.map(::turnJson)))
  }

  fun chunkOf(request: JsonObject): Chunk? {
    if (request.number("version") != Version.toLong()) return null
    val externalId = request["externalId"].str() ?: return null
    val title = request["title"].str() ?: return null
    val createdAt = request.number("createdAtMillis") ?: return null
    val updatedAt = request.number("updatedAtMillis") ?: return null
    val header = normalizeHeader(AiAssistImportThread(externalId, title, createdAt, updatedAt, emptyList())) ?: return null
    val digest = request["digest"].str()?.takeIf(Hash::matches) ?: return null
    val turnCount = request.number("turnCount")?.takeIf { it in 1L..MaxTurns.toLong() }?.toInt() ?: return null
    val count = request.number("chunkCount")?.takeIf { it in 1L..turnCount.toLong() }?.toInt() ?: return null
    val index = request.number("chunkIndex")?.takeIf { it in 0L until count.toLong() }?.toInt() ?: return null
    val array = (request["turns"] as? JsonArray)
      ?.takeIf { it.size in 1..minOf(MaxTurnsPerChunk, turnCount - count + 1) } ?: return null
    val turns = array.map { turnOf(it as? JsonObject ?: return null) ?: return null }
    return Chunk(header, digest, index, count, turnCount, turns)
  }

  fun response(chunk: Chunk, status: Status, error: AiAssistError? = null): JsonObject = buildJsonObject {
    put("externalId", chunk.header.externalId)
    put("digest", chunk.digest)
    put("chunkIndex", chunk.index)
    put("status", status.wire)
    error?.let { put("failure", AiAssistProtocol.errorResponse(it)) }
  }

  fun statusOf(response: JsonObject?, chunk: Chunk): Status? {
    if (response == null || response["externalId"].str() != chunk.header.externalId ||
      response["digest"].str() != chunk.digest || response.number("chunkIndex") != chunk.index.toLong()) return null
    return Status.entries.firstOrNull { it.wire == response["status"].str() }
  }

  fun error(code: String, reason: String? = null): AiAssistError = AiAssistError(code, reason = reason)

  fun failureOf(response: JsonObject?): AiAssistError? {
    if (response == null || ("failure" !in response && "error" !in response)) return null
    val error = AiAssistProtocol.errorOf(response) ?: AiAssistProtocol.errorOf(response["failure"] as? JsonObject)
      ?: return error(AiAssistError.Failed, "invalid_response")
    return error.copy(reason = error.reason?.takeIf { it in FailureReasons })
  }

  private val FailureReasons = setOf("invalid_chunk", "missing_chunk", "conflict", "save_failed")

  fun validDigest(chunk: Chunk, turns: List<AiAssistImportTurn>): Boolean {
    val digest = digestFor(chunk.header)
    for (turn in turns) addTurnToDigest(digest, turnJson(turn).toString())
    return digest.hex() == chunk.digest
  }

  fun headerBytes(header: AiAssistImportThread): Int = headerJson(header).toString().utf8Size()

  fun turnBytes(turns: List<AiAssistImportTurn>): Int = turns.sumOf { turnJson(it).toString().utf8Size() + 1 }

  private fun digestFor(header: AiAssistImportThread): MessageDigest = MessageDigest.getInstance("SHA-256").apply {
    addTurnToDigest(this, headerJson(header).toString())
  }

  private fun addTurnToDigest(digest: MessageDigest, encoded: String): Int {
    val bytes = encoded.encodeToByteArray()
    digest.update(bytes)
    digest.update(10.toByte())
    return bytes.size + 1
  }

  private fun MessageDigest.hex(): String = digest().joinToString("") { "%02x".format(it) }

  private fun String.utf8Size(): Int = encodeToByteArray().size

  private fun headerJson(thread: AiAssistImportThread): JsonObject = buildJsonObject {
    put("externalId", thread.externalId)
    put("title", thread.title)
    put("createdAtMillis", thread.createdAtMillis)
    put("updatedAtMillis", thread.updatedAtMillis)
  }

  private fun turnJson(turn: AiAssistImportTurn): JsonObject = buildJsonObject {
    put("role", turn.role.wire)
    put("text", turn.text)
    put("timestampMillis", turn.timestampMillis)
    turn.requestId?.let { put("requestId", it) }
    turn.outcome?.let { put("outcome", it) }
  }

  private fun turnOf(json: JsonObject): AiAssistImportTurn? {
    val role = AiAssistImportRole.entries.firstOrNull { it.wire == json["role"].str() } ?: return null
    val text = json["text"].str() ?: return null
    val timestamp = json.number("timestampMillis") ?: return null
    val requestId = json["requestId"]?.let { it.str() ?: return null }
    val outcome = json["outcome"]?.let { it.str() ?: return null }
    return AiAssistImportTurn(role, text, timestamp, requestId, outcome).takeIf(::validTurn)
  }

  private fun JsonObject.number(field: String): Long? =
    (get(field) as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull

  private fun normalizeHeader(thread: AiAssistImportThread): AiAssistImportThread? {
    if (!validLabel(thread.externalId, MaxIdChars) || thread.createdAtMillis < 0 ||
      thread.updatedAtMillis < thread.createdAtMillis || !thread.title.validUnicode()) return null
    val title = TitleSpaces.replace(thread.title, " ").trim().take(MaxTitleChars)
    return thread.copy(title = title.dropLastWhile { it.isHighSurrogate() })
  }

  private fun validTurn(turn: AiAssistImportTurn): Boolean =
    turn.timestampMillis >= 0 && turn.text.length in 1..MaxTextChars && turn.text.isNotBlank() &&
      '\u0000' !in turn.text && turn.text.validUnicode() &&
      (turn.requestId == null || validLabel(turn.requestId, MaxIdChars)) &&
      (turn.outcome == null || validLabel(turn.outcome, 64))

  private fun validLabel(text: String, max: Int): Boolean =
    text.length in 1..max && text.isNotBlank() && text.none { it.isISOControl() } && text.validUnicode()

  private fun String.validUnicode(): Boolean =
    runCatching { encodeToByteArray(throwOnInvalidSequence = true) }.isSuccess
}
