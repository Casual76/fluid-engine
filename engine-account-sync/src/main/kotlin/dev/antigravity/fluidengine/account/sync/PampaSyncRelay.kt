package dev.antigravity.fluidengine.account.sync

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.sync.SyncAccepted
import dev.antigravity.fluidengine.sync.SyncFailure
import dev.antigravity.fluidengine.sync.SyncPullResult
import dev.antigravity.fluidengine.sync.SyncPushBatch
import dev.antigravity.fluidengine.sync.SyncPushResult
import dev.antigravity.fluidengine.sync.SyncRelayException
import dev.antigravity.fluidengine.sync.SyncRemoteRow
import dev.antigravity.fluidengine.sync.SyncSealedPayload
import dev.antigravity.fluidengine.sync.SyncSnapshotRelay
import dev.antigravity.fluidengine.sync.SyncSpaceId
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * F10.9 · E-145 · Il relay di `engine-sync` sopra le righe cifrate del server (`b\api.md` § 4.10; F10.3,
 * `src\routes\sync.ts`): `GET` e `POST /v1/sync/{raccolta}` col token di un'app. Il server vede solo byte sigillati,
 * versioni e numeri d'ordine. E' quello che lo Store usa per i luoghi dalla F10.8 (`AccountSyncRelay`, che ora lo usa
 * da qui) e che un'app usa per i suoi dati ([PampaAppSync.syncRelay]).
 *
 * - Ogni spazio va nella raccolta [collectionOf] (di serie l'identificativo dello spazio).
 * - Una riga va col suo `baseVersion` e la sua epoca (`keyVersion`): una cancellazione senza contenuto porta l'epoca di
 *   oggi ([currentEpoch]).
 * - L'invio porta la chiave d'idempotenza di `engine-sync`: rimandato dopo un errore di rete da' la stessa risposta.
 * - Un cursore scaduto avvia una rilettura da zero, continuata con [pullSnapshot].
 * - Le righe grandi (`blob`) solo con [allowBlobs].
 * - Gli errori ([failureOf]): senza rete e coi `5xx` e' [SyncFailure.Offline]; `429` e `507 storage_full` sono
 *   [SyncFailure.RetryLater]; `507 quota_exceeded` e' [SyncFailure.Rejected] con [SyncFailure.QuotaExceeded] («spazio
 *   pieno», non «offline»); il resto e' [SyncFailure.Rejected] col codice.
 * - Un `401 unauthorized` butta il token ([renewToken]) e riprova una volta.
 */
class PampaSyncRelay(
  private val server: PampaServerCalls,
  private val token: suspend () -> String,
  private val collectionOf: (SyncSpaceId) -> String = { it.value },
  private val allowBlobs: Boolean = false,
  private val currentEpoch: suspend () -> Int,
  private val renewToken: (() -> Unit)? = null,
) : SyncSnapshotRelay {

  override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult =
    guard { readPage(collectionOf(space), since, limit, rescan = false) }

  override suspend fun pullSnapshot(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult =
    guard { readPage(collectionOf(space), since, limit, rescan = true) }

  private suspend fun readPage(collection: String, since: Long, limit: Int, rescan: Boolean): SyncPullResult {
    val query = "since=$since&limit=$limit" + if (rescan) "&rescan=1" else ""
    val access = token()
    val r = server.call("GET", "/v1/sync/$collection?$query", null, access, emptyMap())
    val serverTime = server.serverNow()
    if (r.optionalBoolean("cursorExpired") == true) return SyncPullResult.CursorExpired(serverTime)
    val rows = r.array("records").map { rowOf(collection, it, access) }
    val next = r.number("next")
    val checkpoint = maxOf(r.number("checkpoint") ?: since, rows.maxOfOrNull { it.seq } ?: since)
    return SyncPullResult.Rows(rows, next ?: checkpoint, hasMore = next != null, serverTimeMillis = serverTime)
  }

  override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch): SyncPushResult = guard {
    val collection = collectionOf(space)
    val blobs = mutableMapOf<String, ByteArray>()
    val epoch = if (batch.changes.any { it.payload == null }) currentEpoch() else 0
    val body = buildJsonObject {
      putJsonArray("changes") {
        for (c in batch.changes) addJsonObject {
          put("recordId", c.recordId)
          put("baseVersion", c.baseVersion)
          put("deleted", c.deleted)
          put("keyVersion", c.payload?.keyVersion ?: epoch)
          if (!c.deleted) c.payload?.let {
            val bytes = it.bytes
            if (allowBlobs && bytes.size > InlineMaxBytes) {
              if (bytes.size > BlobMaxBytes) throw SyncRelayException(SyncFailure.Rejected("blob_size", "riga oltre 10 MB"))
              blobs[c.recordId] = bytes
              put("blobSize", bytes.size)
              put("blobSha256", PampaBase64.encode(MessageDigest.getInstance("SHA-256").digest(bytes)))
            } else {
              put("ciphertext", PampaBase64.encode(bytes))
            }
          }
        }
      }
    }
    val access = token()
    val r = server.call("POST", "/v1/sync/$collection", body, access, mapOf(PampaHeaders.IDEMPOTENCY_KEY to batch.idempotencyKey))
    val seq = r.number("seq") ?: 0L
    suspend fun accepted(key: String) = r.array(key).map {
      val row = it as? JsonObject ?: unreadableResponse()
      val version = row.number("version")?.takeIf { v -> v > 0 } ?: unreadableResponse()
      val id = row.recordId()
      if (row.optionalBoolean("uploadBlob") == true) {
        val bytes = blobs[id] ?: unreadableResponse()
        val uploaded = server.upload("PUT", blobPath(collection, id, version), bytes, access, emptyMap())
        if (uploaded.optionalBoolean("ready") != true) unreadableResponse()
      }
      SyncAccepted(id, version, seq)
    }
    SyncPushResult(accepted("accepted") + accepted("applied"), r.array("conflicts").map { rowOf(collection, it, access) }, server.serverNow())
  }

  private suspend fun rowOf(collection: String, value: JsonElement, access: String): SyncRemoteRow {
    val row = value as? JsonObject ?: unreadableResponse()
    val deleted = row.optionalBoolean("deleted") ?: unreadableResponse()
    val version = row.number("version")?.takeIf { it > 0 || deleted } ?: unreadableResponse()
    val seq = row.number("seq") ?: unreadableResponse()
    val keyVersion = row.number("keyVersion")?.takeIf { it in 1..Int.MAX_VALUE.toLong() } ?: unreadableResponse()
    val id = row.recordId()
    val ciphertext = row["ciphertext"]
    val payload = when {
      row["blob"] != null && row["blob"] !is JsonNull -> {
        if (!allowBlobs) throw SyncRelayException(SyncFailure.Rejected("blob", "riga grande in una raccolta che non ne usa"))
        val blob = row["blob"] as? JsonObject ?: unreadableResponse()
        val size = blob.number("size")?.takeIf { it in (InlineMaxBytes + 1L)..BlobMaxBytes.toLong() } ?: unreadableResponse()
        if (blob.optionalBoolean("ready") != true) throw SyncRelayException(SyncFailure.RetryLater(2_000L))
        val bytes = server.download(blobPath(collection, id, version), access)
        if (bytes.size.toLong() != size) unreadableResponse()
        SyncSealedPayload(bytes, keyVersion.toInt())
      }
      deleted && (ciphertext == null || ciphertext is JsonNull) -> null
      ciphertext is JsonPrimitive && ciphertext.isString -> try {
        SyncSealedPayload(PampaBase64.decode(ciphertext.content), keyVersion.toInt())
      } catch (_: IllegalArgumentException) {
        unreadableResponse()
      }
      else -> unreadableResponse()
    }
    return SyncRemoteRow(id, version, deleted, payload, seq)
  }

  private fun blobPath(collection: String, recordId: String, version: Long): String {
    if (!BlobRecordId.matches(recordId)) unreadableResponse()
    return "/v1/sync/$collection/$recordId/blob/$version"
  }

  private fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: unreadableResponse()

  private fun JsonObject.recordId(): String =
    (this["recordId"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content ?: unreadableResponse()

  private fun JsonObject.number(key: String): Long? {
    val value = this[key]
    if (value == null || value is JsonNull) return null
    return (value as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it >= 0 } ?: unreadableResponse()
  }

  private fun JsonObject.optionalBoolean(key: String): Boolean? {
    val value = this[key] ?: return null
    return (value as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: unreadableResponse()
  }

  private fun unreadableResponse(): Nothing =
    throw SyncRelayException(SyncFailure.Rejected("unreadable_response", "risposta illeggibile"))

  private suspend fun <T> guard(block: suspend () -> T): T {
    var renewed = false
    while (true) {
      try {
        return block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: SyncRelayException) {
        throw e
      } catch (e: IOException) {
        throw SyncRelayException(SyncFailure.Offline, e)
      } catch (e: Exception) {
        val error = e as? PampaServerError ?: throw e
        // Un token che il server non prende piu' (scaduto prima del previsto, revocato): uno nuovo, una volta sola.
        // L'invio si rimanda con la stessa chiave d'idempotenza, quindi non scrive due volte.
        if (error.code == "unauthorized" && renewToken != null && !renewed) {
          renewed = true
          renewToken.invoke()
          continue
        }
        throw SyncRelayException(failureOf(error), e)
      }
    }
  }

  companion object {
    private const val InlineMaxBytes = 64 * 1024
    private const val BlobMaxBytes = 10 * 1024 * 1024
    private val BlobRecordId = Regex("[A-Za-z0-9_-]{1,128}")

    /** L'attesa dopo `507 storage_full` senza `retryAfter`: un quarto d'ora, a occhio (13/12/2026). */
    private const val StorageFullWaitSeconds = 900L

    /** La traduzione di un errore del server in un [SyncFailure] di `engine-sync`. */
    fun failureOf(e: PampaServerError): SyncFailure = when {
      e.status == 429 -> SyncFailure.RetryLater((e.retryAfterSeconds ?: 60) * 1000)
      // F10.9 · Lo spazio dell'app e' pieno: non e' «offline», e riprovare non basta (prima diceva Offline per sempre).
      e.code == SyncFailure.QuotaExceeded -> SyncFailure.Rejected(SyncFailure.QuotaExceeded, (e as? Exception)?.message)
      // Lo spazio di tutto Pampa e' pieno: «riprova piu' tardi», come dice il contratto.
      e.code == "storage_full" -> SyncFailure.RetryLater((e.retryAfterSeconds ?: StorageFullWaitSeconds) * 1000)
      e.code == "unavailable" || e.status >= 500 -> SyncFailure.Offline
      else -> SyncFailure.Rejected(e.reason ?: e.code, (e as? Exception)?.message)
    }
  }
}
