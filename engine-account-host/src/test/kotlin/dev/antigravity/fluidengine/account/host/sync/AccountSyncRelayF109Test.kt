package dev.antigravity.fluidengine.account.host.sync

import dev.antigravity.fluidengine.account.host.server.AccountHttp
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.ServerResponse
import dev.antigravity.fluidengine.sync.SyncFailure
import dev.antigravity.fluidengine.sync.SyncPushBatch
import dev.antigravity.fluidengine.sync.SyncPushChange
import dev.antigravity.fluidengine.sync.SyncRelayException
import dev.antigravity.fluidengine.sync.SyncSealedPayload
import dev.antigravity.fluidengine.sync.SyncSpaceId
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F10.9 · E-145 · Il relay dello Store passa dal relay comune di `engine-account-sync`, con le stesse firme: `507
 * quota_exceeded` ora dice «spazio pieno» e non «offline» (prima era `AccountSync.kt:203-207`); la rete e il resto
 * come prima.
 */
class AccountSyncRelayF109Test {
  private fun relay(status: Int, body: String) = AccountSyncRelay(
    AccountServerClient("http://finto", "1.10.0", AccountHttp { _, _ -> ServerResponse(status, body.toByteArray(), null) }),
    { "tok" },
    "places",
  ) { 1 }

  private suspend fun failureOf(relay: AccountSyncRelay): SyncFailure = try {
    relay.push(SyncSpaceId("places"), SyncPushBatch("k", listOf(SyncPushChange("r1", 0, false, SyncSealedPayload(ByteArray(8), 1)))))
    error("doveva fallire")
  } catch (e: SyncRelayException) {
    e.failure
  }

  @Test fun quotaExceededIsQuotaNotOffline() = runBlocking {
    val f = failureOf(relay(507, """{"error":"quota_exceeded","message":"Lo spazio di quest'app è finito."}"""))
    assertEquals(SyncFailure.QuotaExceeded, (f as SyncFailure.Rejected).code)
  }

  @Test fun theRestIsAsBefore() = runBlocking {
    assertEquals(SyncFailure.RetryLater(30_000), failureOf(relay(429, """{"error":"rate_limited","message":"x","retryAfter":30}""")))
    assertEquals(SyncFailure.Offline, failureOf(relay(503, """{"error":"unavailable","message":"x"}""")))
    assertEquals("forbidden", (failureOf(relay(403, """{"error":"forbidden","message":"x"}""")) as SyncFailure.Rejected).code)
    val offline = AccountSyncRelay(AccountServerClient("http://finto", "1.10.0", AccountHttp { _, _ -> throw IOException("niente rete") }), { "tok" }, "places") { 1 }
    assertEquals(SyncFailure.Offline, failureOf(offline))
  }
}
