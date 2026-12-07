package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportProtocol.Chunk
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportProtocol.Status
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportProtocol.error
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportProtocol.response
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/** I blocchi restano separati dalle chat visibili finche' il filo non e' intero e verificato. */
internal class AiAssistImportInbox(private val clock: () -> Long) {
  private data class Key(val callerPackage: String, val externalId: String, val digest: String)

  private class Transfer(val first: Chunk, var touchedAt: Long) {
    val parts = ArrayList<List<AiAssistImportTurn>>()
    var turns = 0
    var bytes = AiAssistImportProtocol.headerBytes(first.header)
  }

  private sealed interface Staged {
    class Reply(val json: JsonObject) : Staged
    class Complete(val turns: List<AiAssistImportTurn>) : Staged
  }

  private val transfers = HashMap<Key, Transfer>()

  fun receive(callerPackage: String, chunk: Chunk, importer: AiAssistChatImporter): JsonObject {
    val staged = synchronized(transfers) { stage(callerPackage, chunk) }
    if (staged is Staged.Reply) return staged.json
    val turns = (staged as Staged.Complete).turns
    if (!AiAssistImportProtocol.validDigest(chunk, turns)) {
      return response(chunk, Status.Rejected, error(AiAssistError.Failed, "invalid_chunk"))
    }
    // L'archivio decide l'idempotenza in transazione anche se l'ack precedente si e' perso dopo il commit.
    return try {
      when (importer.saveComplete(callerPackage, chunk.header.copy(turns = turns))) {
        AiAssistImportSave.Imported -> response(chunk, Status.Imported)
        AiAssistImportSave.AlreadyImported -> response(chunk, Status.AlreadyImported)
        AiAssistImportSave.Conflict -> response(chunk, Status.Rejected, error(AiAssistError.Failed, "conflict"))
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      response(chunk, Status.Incomplete, error(AiAssistError.Failed, "save_failed"))
    }
  }

  private fun stage(callerPackage: String, chunk: Chunk): Staged {
    val now = clock()
    transfers.values.removeAll { now - it.touchedAt >= KeepMillis }
    val key = Key(callerPackage, chunk.header.externalId, chunk.digest)
    val existing = transfers[key]
    val next = existing?.parts?.size ?: 0
    if (chunk.index > next) return Staged.Reply(response(chunk, Status.Incomplete, error(AiAssistError.Interrupted, "missing_chunk")))
    if (existing != null && (existing.first.header != chunk.header || existing.first.count != chunk.count ||
        existing.first.turnCount != chunk.turnCount)) return invalid(chunk)
    if (chunk.index < next) {
      return if (existing?.parts?.get(chunk.index) == chunk.turns) Staged.Reply(response(chunk, Status.Pending)) else invalid(chunk)
    }

    val transfer = existing ?: Transfer(chunk, now)
    val turns = transfer.turns + chunk.turns.size
    val bytes = transfer.bytes + AiAssistImportProtocol.turnBytes(chunk.turns)
    val remaining = chunk.count - chunk.index - 1
    val missing = chunk.turnCount - turns
    if (missing !in remaining..(remaining * AiAssistImportProtocol.MaxTurnsPerChunk)) return invalid(chunk)
    if (bytes > AiAssistImportProtocol.MaxThreadBytes) {
      transfers.remove(key)
      return Staged.Reply(response(chunk, Status.Rejected, error(AiAssistError.TooLarge)))
    }
    if (chunk.last) {
      transfers.remove(key)
      return Staged.Complete(transfer.parts.flatten() + chunk.turns)
    }
    if ((existing == null && transfers.size >= MaxTransfers) ||
      transfers.values.sumOf { it.bytes } - (existing?.bytes ?: 0) + bytes > MaxBufferedBytes) {
      return Staged.Reply(response(chunk, Status.Incomplete, error(AiAssistError.Busy)))
    }
    transfer.parts += chunk.turns
    transfer.turns = turns
    transfer.bytes = bytes
    transfer.touchedAt = now
    transfers[key] = transfer
    return Staged.Reply(response(chunk, Status.Pending))
  }

  fun forget(callerPackage: String) = synchronized(transfers) {
    transfers.keys.removeAll { it.callerPackage == callerPackage }
  }

  private fun invalid(chunk: Chunk): Staged =
    Staged.Reply(response(chunk, Status.Rejected, error(AiAssistError.Failed, "invalid_chunk")))

  private companion object {
    const val KeepMillis = 10 * 60 * 1000L
    const val MaxTransfers = 16
    const val MaxBufferedBytes = 2 * AiAssistImportProtocol.MaxThreadBytes
  }
}
