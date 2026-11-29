package dev.antigravity.fluidengine.account.host.sync

import dev.antigravity.fluidengine.account.host.server.AccountHttp
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.ServerRequest
import dev.antigravity.fluidengine.account.host.server.ServerResponse
import dev.antigravity.fluidengine.sync.SyncPullResult
import dev.antigravity.fluidengine.sync.SyncPushBatch
import dev.antigravity.fluidengine.sync.SyncPushChange
import dev.antigravity.fluidengine.sync.SyncSealedPayload
import dev.antigravity.fluidengine.sync.SyncSpaceId
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AccountSyncBlobC4Test {
  @Test fun digestAndBlobUseTheSameSealedBytes() = runBlocking {
    val bytes = ByteArray(70_000) { (it % 251).toByte() }
    val requests = mutableListOf<ServerRequest>()
    val client = AccountServerClient("https://account.test", "1", AccountHttp { _, request ->
      requests += request
      val response = when (request.method) {
        "POST" -> """{"seq":1,"accepted":[{"recordId":"foto","version":1,"uploadBlob":true}],"applied":[],"conflicts":[]}""".encodeToByteArray()
        "PUT" -> """{"recordId":"foto","version":1,"ready":true}""".encodeToByteArray()
        else -> if (request.path.contains("/blob/")) bytes
        else """{"records":[{"recordId":"foto","version":1,"deleted":false,"keyVersion":1,"seq":1,"blob":{"size":70000,"ready":true}}],"next":null}"""
          .encodeToByteArray()
      }
      ServerResponse(200, response, null)
    })
    val relay = AccountSyncRelay(client, { "token-${""}di-prova" }, "memories", allowBlobs = true) { 1 }
    val space = SyncSpaceId("memories")
    val payload = SyncSealedPayload(bytes, 1)
    val pushed = relay.push(space, SyncPushBatch("c4", listOf(SyncPushChange("foto", 0, false, payload))))
    assertEquals("foto", pushed.accepted.single().recordId)
    val outgoing = Json.parseToJsonElement(requests[0].body!!.decodeToString()).jsonObject
      .getValue("changes").jsonArray.single().jsonObject
    val digest = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes))
    assertEquals(digest, outgoing.getValue("blobSha256").jsonPrimitive.content)
    assertEquals("70000", outgoing.getValue("blobSize").jsonPrimitive.content)
    assertFalse("ciphertext" in outgoing)
    assertEquals("/v1/sync/memories/foto/blob/1", requests[1].path)
    assertArrayEquals(bytes, requests[1].body)
    val pulled = relay.pull(space, 0, 10) as SyncPullResult.Rows
    assertEquals(payload, pulled.rows.single().payload)
    assertEquals("/v1/sync/memories/foto/blob/1", requests.last().path)
  }
}
