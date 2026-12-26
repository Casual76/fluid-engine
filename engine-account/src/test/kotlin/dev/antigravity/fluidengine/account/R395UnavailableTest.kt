package dev.antigravity.fluidengine.account

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.5 · IA-1 · `unavailable` vuol dire «adesso no, riprova»: lo Store lo risponde quando la sua sessione per un momento non si
 * legge. Per il token di Google e per le persone diventava «non permesso», che un'app prende per una scelta della persona.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R395UnavailableTest {
  private fun client(reason: String) = PampaAccountClient(
    { StoreHost("com.pampa.store", "com.pampa.store.account", "2.0.0") },
    { _, method, _ ->
      when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> CallResult.Ok(buildJsonObject {
          putJsonArray("capabilities") { listOf("state", "google", "people").forEach { add(JsonPrimitive(it)) } }
        })
        AccountProtocol.METHOD_STATE -> CallResult.Ok(buildJsonObject {
          put("signedIn", true)
          put("accountId", "acc-1")
          put("displayName", "Ada")
        })
        else -> CallResult.Ok(buildJsonObject {
          put("ok", false)
          put("reason", reason)
        })
      }
    },
    elapsed = { 1_000L },
  )

  @Test
  fun `unavailable è un guasto che passa, not_allowed no`() = runBlocking {
    val later = client("unavailable").apply { refresh() }
    assertEquals(GoogleTokenResult.Offline, later.google("calendar"))
    assertEquals(ShareResult.NoPeople, PeopleCalls.send(later, "p1", ShareKind.COPY, "titolo", "{}"))
    assertEquals(ShareResult.NoPeople, PeopleCalls.reply(later, "i1", "grazie"))
    assertEquals(ShareResult.NoPeople, PeopleCalls.devices(later, "indirizzo", "titolo"))

    val never = client("not_allowed").apply { refresh() }
    assertEquals(GoogleTokenResult.NotGranted, never.google("calendar"))
    assertEquals(ShareResult.NotAllowed, PeopleCalls.send(never, "p1", ShareKind.COPY, "titolo", "{}"))
  }
}
