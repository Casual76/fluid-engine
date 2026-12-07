package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportProtocol.Chunk
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportProtocol.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class F8p148ImportTest {
  @Test fun importsInOrderAndReplayConfirmsWithoutDuplicatingTurns() = runTest {
    val endpoint = Endpoint()
    val first = thread("uno").copy(title = "  Conversazione\nA  ")
    val second = thread("due")
    val batch = listOf(first, second)
    val result = endpoint.client().importChats(batch)
    assertEquals(batch.map { it.externalId }, result.threads.map { it.externalId })
    assertEquals(setOf("uno", "due"), result.confirmedIds)
    assertEquals(2, result.imported)
    assertEquals(0, result.failed)
    assertEquals(first.copy(title = "Conversazione A"), endpoint.saved("uno"))
    assertEquals(second, endpoint.saved("due"))

    val replay = endpoint.client().importChats(batch)
    assertEquals(2, replay.alreadyImported)
    assertEquals(result.confirmedIds, replay.confirmedIds)
    assertEquals(first.turns, endpoint.saved("uno")?.turns)
  }

  @Test fun newerSnapshotCanCompleteOrCorrectTheSameThreadAndStaleConflictCannotConfirm() = runTest {
    val endpoint = Endpoint()
    val original = thread("uno")
    val extension = original.copy(turns = original.turns + AiAssistImportTurn(AiAssistImportRole.Assistant, "Terzo", 3))
    val updated = extension.copy(
      updatedAtMillis = 4,
      turns = extension.turns.toMutableList().apply { set(1, get(1).copy(text = "Correzione")) },
    )
    val client = endpoint.client()
    assertEquals(1, client.importChats(listOf(original)).imported)
    assertEquals(1, client.importChats(listOf(extension)).imported)
    assertEquals(1, client.importChats(listOf(original)).alreadyImported)
    assertEquals(1, client.importChats(listOf(updated)).imported)
    val stale = client.importChats(listOf(extension))
    assertEquals(AiAssistImportStatus.Rejected, stale.threads.single().status)
    assertEquals("conflict", stale.threads.single().error?.reason)
    assertTrue(stale.confirmedIds.isEmpty())
    assertEquals(updated, endpoint.saved("uno"))
  }

  @Test fun failureInOneThreadPreservesOtherConfirmationsAndRedactsTheException() = runTest {
    val endpoint = Endpoint().apply {
      importer = AiAssistChatImporter { owner, thread ->
        if (thread.externalId == "guasto") error("private-database-detail")
        store.saveComplete(owner, thread)
      }
    }
    val result = endpoint.client().importChats(listOf(thread("uno"), thread("guasto"), thread("due")))
    assertEquals(setOf("uno", "due"), result.confirmedIds)
    assertEquals(2, result.imported)
    assertEquals(1, result.failed)
    assertEquals(AiAssistImportStatus.Incomplete, result.threads[1].status)
    assertEquals("save_failed", result.threads[1].error?.reason)
    assertFalse(endpoint.responses.joinToString().contains("private-database-detail"))
    assertNull(endpoint.saved("guasto"))
  }

  @Test fun manyThreadsAndOneLargeThreadStayUnderBothBinderBudgets() = runTest {
    val endpoint = Endpoint()
    val many = (1..30).map { thread("c$it", turns = 8, content = "a".repeat(8_000)) }
    val large = thread("lungo", turns = 136, content = "🌿\n\t\"\\à".repeat(900))
    val result = endpoint.client().importChats(many + large)
    assertEquals(31, result.imported)
    assertTrue(endpoint.frames.size > 31)
    assertTrue(endpoint.frames.sumOf { it.toString().encodeToByteArray().size } > 1024 * 1024)
    assertTrue(endpoint.frames.all { it.toString().encodeToByteArray().size <= 256 * 1024 })
    assertTrue(endpoint.frames.all { it.toString().length * 2 + 4096 <= 256 * 1024 })
    assertTrue(endpoint.frames.all { AiAssistImportProtocol.chunkOf(it)!!.turns.size <= 128 })
    val parts = endpoint.responses.filter { it["externalId"] == JsonPrimitive("lungo") }
    assertTrue(parts.size > 1)
    assertTrue(parts.dropLast(1).all { it["status"] == JsonPrimitive("pending") })
    assertEquals(JsonPrimitive("imported"), parts.last()["status"])
    assertEquals(large, endpoint.saved("lungo"))
  }

  @Test fun interruptionNeverConfirmsAnUnfinishedThreadAndReplayResumesIt() = runTest {
    val endpoint = Endpoint().apply {
      dropBefore = { frame -> index(frame) > 0 }
    }
    val large = thread("lungo", turns = 25, content = "a".repeat(12_000))
    val client = endpoint.client()
    val first = client.importChats(listOf(large, thread("breve")))
    assertEquals(setOf("breve"), first.confirmedIds)
    assertEquals(AiAssistImportStatus.Incomplete, first.threads.first().status)
    assertNull(endpoint.saved("lungo"))
    assertEquals(2, endpoint.responses.count { it["status"] == JsonPrimitive("pending") })

    endpoint.dropBefore = { false }
    val retried = client.importChats(listOf(large))
    assertEquals(setOf("lungo"), retried.confirmedIds)
    assertEquals(large, endpoint.saved("lungo"))
    assertEquals(1, client.importChats(listOf(large)).alreadyImported)
  }

  @Test fun responseLostAfterCommitReplaysTheExactThreadOnce() = runTest {
    val endpoint = Endpoint()
    var lost = false
    endpoint.dropAfter = { _, reply ->
      (!lost && reply["status"] == JsonPrimitive("imported")).also { if (it) lost = true }
    }
    val original = thread("uno")
    val result = endpoint.client().importChats(listOf(original))
    assertTrue(lost)
    assertEquals(1, result.alreadyImported)
    assertEquals(setOf("uno"), result.confirmedIds)
    assertEquals(original, endpoint.saved("uno"))
  }

  @Test fun verifiedCallerIsTheOnlyNamespaceAndEveryCallChecksSignatureAndPolicy() = runTest {
    val endpoint = Endpoint()
    val first = thread("uguale")
    val second = first.copy(title = "altra app")
    val chunk = AiAssistImportProtocol.plan(first)!!.single()
    val forged = JsonObject(AiAssistImportProtocol.json(chunk) + mapOf(
      "callerPackage" to JsonPrimitive(Apps.Weather),
      "packageName" to JsonPrimitive(Apps.Weather),
    ))
    val reply = endpoint.raw(forged.toString())
    assertEquals(Status.Imported, AiAssistImportProtocol.statusOf(reply, chunk))
    assertNull(endpoint.saved(first.externalId, Apps.Weather))
    assertEquals(first, endpoint.saved(first.externalId))
    assertEquals(1, endpoint.client(owner = Apps.Weather).importChats(listOf(second)).imported)
    assertEquals(second, endpoint.saved(second.externalId, Apps.Weather))
    assertEquals(first, endpoint.saved(first.externalId))

    val wrongSignature = endpoint.client(sameSignature = false).importChats(listOf(thread("rifiutato")))
    assertEquals(AiAssistError.NotAuthorized, wrongSignature.error?.code)
    val outsidePolicy = endpoint.client(owner = Apps.Stranger).importChats(listOf(thread("rifiutato")))
    assertEquals(AiAssistError.NotAuthorized, outsidePolicy.threads.single().error?.code)
    endpoint.host.setBlocked(Apps.School, true)
    val blocked = endpoint.client().importChats(listOf(thread("rifiutato")))
    assertEquals(AiAssistError.NotAuthorized, blocked.threads.single().error?.code)
    assertNull(endpoint.saved("rifiutato"))
  }

  @Test fun malformedChunksGapsAndWrongDigestsNeverReachTheImporter() = runTest {
    val endpoint = Endpoint()
    val full = thread("uno", turns = 22, content = "a".repeat(12_000))
    val parts = AiAssistImportProtocol.plan(full)!!
    assertTrue(parts.size > 1)
    val missing = endpoint.raw(AiAssistImportProtocol.json(parts.last()).toString())
    assertEquals(Status.Incomplete, AiAssistImportProtocol.statusOf(missing, parts.last()))
    val emptyId = JsonObject(AiAssistImportProtocol.json(parts.first()) + ("externalId" to JsonPrimitive(" ")))
    val stringIndex = JsonObject(AiAssistImportProtocol.json(parts.first()) + ("chunkIndex" to JsonPrimitive("0")))
    for (malformed in listOf("{", "{}", emptyId.toString(), stringIndex.toString())) {
      assertEquals("invalid_chunk", AiAssistProtocol.errorOf(endpoint.raw(malformed))?.reason)
    }
    assertEquals(AiAssistError.TooLarge, AiAssistProtocol.errorOf(endpoint.raw(" ".repeat(256 * 1024 + 1)))?.code)
    val small = AiAssistImportProtocol.plan(thread("manomesso"))!!.single()
    val tampered = small.copy(turns = listOf(small.turns[0].copy(text = "Diverso"), small.turns[1]))
    val response = endpoint.raw(AiAssistImportProtocol.json(tampered).toString())
    assertEquals(Status.Rejected, AiAssistImportProtocol.statusOf(response, tampered))
    assertNull(endpoint.saved("uno"))
    assertNull(endpoint.saved("manomesso"))
  }

  @Test fun rejectsDuplicateIdsAndCorruptTurnsWithoutSilentDataLoss() = runTest {
    val endpoint = Endpoint()
    val client = endpoint.client()
    val copy = thread("stesso")
    val bad = thread("vuoto").copy(turns = listOf(AiAssistImportTurn(AiAssistImportRole.User, " ", 0)))
    val tooLarge = thread("testo-lungo", content = "a".repeat(16 * 1024 + 1))
    val result = client.importChats(listOf(copy, copy, bad, tooLarge, thread(" ")))
    assertEquals(5, result.failed)
    assertTrue(result.confirmedIds.isEmpty())
    assertTrue(endpoint.frames.isEmpty())
  }

  @Test fun earlyOrMismatchedSuccessCanNeverConfirmAThread() = runTest {
    val endpoint = Endpoint().apply {
      mockReply = { chunk -> AiAssistImportProtocol.response(chunk, Status.Imported) }
    }
    val large = thread("lungo", turns = 25, content = "a".repeat(12_000))
    assertTrue(endpoint.client().importChats(listOf(large)).confirmedIds.isEmpty())
    endpoint.mockReply = { chunk -> AiAssistImportProtocol.response(chunk.copy(digest = "0".repeat(64)), Status.Imported) }
    assertTrue(endpoint.client().importChats(listOf(thread("breve"))).confirmedIds.isEmpty())
    endpoint.mockReply = { chunk ->
      AiAssistImportProtocol.response(chunk, Status.Imported, AiAssistError(AiAssistError.Failed))
    }
    assertTrue(endpoint.client().importChats(listOf(thread("breve"))).confirmedIds.isEmpty())
    assertNull(endpoint.saved("lungo"))
    assertNull(endpoint.saved("breve"))
  }

  @Test fun olderHostWithoutImporterReturnsUnsupportedAndReceivesNoContent() = runTest {
    val endpoint = Endpoint().apply { importer = null }
    val result = endpoint.client().importChats(listOf(thread("uno")))
    assertEquals(AiAssistError.ImportUnsupported, result.error?.code)
    assertFalse(result.threads.single().savedComplete)
    assertTrue(endpoint.frames.isEmpty())
    val chunk = AiAssistImportProtocol.plan(thread("uno"))!!.single()
    assertEquals(AiAssistError.ImportUnsupported, AiAssistProtocol.errorOf(endpoint.raw(AiAssistImportProtocol.json(chunk).toString()))?.code)

    val oldNegotiation = AiAssistProtocol.negotiationRequestV3()
    assertNotNull(AiAssistProtocol.agreement(endpoint.host.negotiate(oldNegotiation, supportsImport = true)))
    assertFalse(AiAssistImportProtocol.supported(endpoint.host.negotiate(oldNegotiation, supportsImport = true)))
  }

  /**
   * Trasporto JVM. Fa il giro String JSON come ContentProvider.call, usa lo stesso cancello
   * AiAssistCallerGate e lo stesso smistamento del provider fino all'ospite.
   */
  private class Endpoint {
    val store = InMemoryAiAssistChatImporter()
    var importer: AiAssistChatImporter? = store
    private val policy = AiAssistPolicy(
      apps = listOf(Apps.School, Apps.Weather).associateWith {
        AiAssistPolicy.Entry(it, it, setOf(AiAssistPolicy.ScopeImport))
      },
    )
    val host = AiAssistHost(ScriptedExecutor { _, _ -> error("unexpected model call") }, InMemoryAiAssistConsentStore(), policy)
    val frames = mutableListOf<JsonObject>()
    val responses = mutableListOf<JsonObject>()
    var dropBefore: (JsonObject) -> Boolean = { false }
    var dropAfter: (JsonObject, JsonObject) -> Boolean = { _, _ -> false }
    var mockReply: ((Chunk) -> JsonObject)? = null

    fun saved(id: String, owner: String = Apps.School) = store.get(owner, id)

    fun raw(json: String, owner: String = Apps.School): JsonObject =
      AiAssistHostProvider.dispatchImportOrNegotiate(AiAssistProtocol.METHOD_IMPORT, host, verified(owner, true), json, importer)

    private fun verified(owner: String, sameSignature: Boolean): String =
      AiAssistCallerGate.check(sameSignature, arrayOf(owner), policy) { emptySet() }

    fun client(owner: String = Apps.School, sameSignature: Boolean = true): AiAssistClient = AiAssistClient(
      config = AiAssistClientConfig(),
      locate = { AiAssistClient.Located.Found(AiAssistHostInfo("pampai", "pampai.ai.assist", 123)) },
      connector = AiAssistConnector {
        object : AiAssistConnection {
          override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
            val caller = try {
              verified(owner, sameSignature)
            } catch (_: SecurityException) {
              return AiAssistReply.Denied
            }
            val raw = json.toString()
            if (method == AiAssistProtocol.METHOD_NEGOTIATE) {
              return AiAssistReply.Ok(AiAssistHostProvider.dispatchImportOrNegotiate(method, host, caller, raw, importer))
            }
            check(method == AiAssistProtocol.METHOD_IMPORT)
            frames += json
            if (dropBefore(json)) return AiAssistReply.Failed
            val mock = mockReply
            val reply = if (mock == null) {
              AiAssistHostProvider.dispatchImportOrNegotiate(method, host, caller, raw, importer)
            } else mock(AiAssistImportProtocol.chunkOf(json)!!)
            responses += reply
            return if (dropAfter(json, reply)) AiAssistReply.Failed else AiAssistReply.Ok(AiAssistProtocol.parse(reply.toString()))
          }

          override fun close() = Unit
        }
      },
      io = Dispatchers.Unconfined,
    )
  }

  private companion object {
    fun index(json: JsonObject): Int = (json["chunkIndex"] as JsonPrimitive).intOrNull!!

    fun thread(id: String, turns: Int = 2, content: String = "testo"): AiAssistImportThread =
      AiAssistImportThread(id, "Titolo", 1, 3, List(turns) { index ->
        val role = if (index % 2 == 0) AiAssistImportRole.User else AiAssistImportRole.Assistant
        AiAssistImportTurn(role, "$index $content", index.toLong(), requestId = "r-$index", outcome = "ok")
      })
  }
}
