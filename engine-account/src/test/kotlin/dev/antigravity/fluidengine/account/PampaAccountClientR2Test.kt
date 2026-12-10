package dev.antigravity.fluidengine.account

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R2 (review `muse-account`): l'uscita da remoto segnata «già fatta» prima di cancellare, e le risposte storte dello
 * Store che facevano cadere l'app. Lo Store qui è un trasporto finto che risponde quello che gli si dice.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PampaAccountClientR2Test {

  private class MemoryCache : AccountCache {
    val map = HashMap<String, String>()
    override suspend fun read(key: String) = map[key]
    override suspend fun write(key: String, value: String?) {
      if (value == null) map.remove(key) else map[key] = value
    }
  }

  private fun client(state: () -> JsonObject?, cache: AccountCache?, answers: Map<String, JsonObject> = emptyMap()) = PampaAccountClient(
    { StoreHost("com.pampa.store", "com.pampa.store.account", "1.10.0") },
    { _, method, _ ->
      when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> CallResult.Ok(buildJsonObject {
          putJsonArray("capabilities") {
            add(JsonPrimitive("state"))
            add(JsonPrimitive("appKey"))
            if (AccountProtocol.METHOD_APPEARANCE in answers) add(JsonPrimitive("appearance"))
          }
        })
        AccountProtocol.METHOD_STATE -> state()?.let { CallResult.Ok(it) } ?: CallResult.Failed("stato indisponibile")
        else -> answers[method]?.let { CallResult.Ok(it) } ?: CallResult.Failed("nessuna risposta")
      }
    },
    cache,
    elapsed = { 0L },
  )

  @Test fun remoteWipeReportsLiveReadAndDurableCleanup() = runBlocking {
    val cache = MemoryCache()
    var live = false
    var reads = 0
    var failHandler = true
    val account = client({ if (!live || ++reads == 2) null else exited }, cache)
    account.onWiped { if (failHandler) throw IOException("cleanup failed") }

    assertEquals(RemoteWipeSyncResult.Inconclusive, account.syncRemoteWipe())
    live = true
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(null, cache.map["wipedHandledAt"])
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(null, cache.map["wipedHandledAt"])
    failHandler = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    assertEquals("1764000000000", cache.map["wipedHandledAt"])
  }

  @Test fun remoteWipeDoesNotConfirmWhenItsMarkerCannotBeSaved() = runBlocking {
    val cache = object : AccountCache {
      override suspend fun read(key: String): String? = null
      override suspend fun write(key: String, value: String?) {
        if (key == "wipedHandledAt") throw IOException("marker unavailable")
      }
    }
    val account = client({ exited }, cache)
    var calls = 0
    account.onWiped { calls++ }

    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(2, calls)
    val noExit = client({ buildJsonObject { put("signedIn", false) } }, cache)
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), noExit.syncRemoteWipe())
  }

  @Test fun chatRequestRetainsTheCallingActivity() = runBlocking {
    val account = client({ exited }, null)
    assertEquals(null, account.chatRequestIntent())
    account.refresh()
    val intent = checkNotNull(account.chatRequestIntent())
    assertEquals("com.pampa.store", intent.`package`)
    assertEquals(AccountProtocol.ACTION_OPEN, intent.action)
    assertEquals("chat.request", intent.getStringExtra(AccountProtocol.EXTRA_SECTION))
    assertEquals(0, intent.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  @Test fun isolatedClientDoesNotAccessTheAndroidContext() = runBlocking {
    PampaAccount.configure(AccountClientConfig())
    try {
      val isolated = PampaAccount.client(android.content.ContextWrapper(null)) { true }
      assertEquals(AccountState.NoStore, isolated.refresh())
      // R37 · FW-13 · Senza Store (qui non c'è modo di parlargli) l'esito è definitivo, non «da riprovare».
      assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), isolated.syncRemoteWipe())
      assertEquals(null, isolated.chatRequestIntent())
    } finally {
      PampaAccount.configure(AccountClientConfig())
    }
  }

  private val exited = buildJsonObject {
    put("signedIn", false)
    put("remoteExitAt", 1_764_000_000_000)
  }

  @Test
  fun `un lavoro di wiped che cade - l'uscita non risulta gestita, e al riavvio si rifa'`() = runBlocking {
    val cache = MemoryCache()
    val first = client({ exited }, cache)
    var tries = 0
    first.onWiped { tries++; throw IOException("il disco è pieno, o il processo muore a metà") }
    first.onChanged(listOf("state", "wiped"))
    assertEquals(1, tries)
    assertEquals(null, cache.map["wipedHandledAt"])
    // L'app riparte (un processo nuovo con la stessa copia locale): alla prima lettura dallo Store si cancella.
    val second = client({ exited }, cache)
    var wiped = 0
    second.onWiped { wiped++ }
    second.refresh()
    assertEquals("le copie si cancellano al primo contatto", 1, wiped)
    // E una volta sola: finito, è segnato.
    second.onChanged(listOf("wiped"))
    second.refresh()
    assertEquals(1, wiped)
  }

  @Test
  fun deliversAnExitReadBeforeTheFirstHandlerAndIncludesConcurrentRegistrations() = runBlocking {
    // The Store already reported a remote exit before this process created its client.
    val account = client({ exited }, MemoryCache())
    assertEquals(AccountState.SignedOut, account.refresh())

    val firstEntered = CompletableDeferred<Unit>()
    val releaseFirst = CompletableDeferred<Unit>()
    val calls = java.util.concurrent.ConcurrentLinkedQueue<Int>()
    account.onWiped {
      calls += 1
      firstEntered.complete(Unit)
      releaseFirst.await()
    }
    try {
      withTimeout(5_000) { firstEntered.await() }
      val added = CompletableDeferred<Unit>()
      val registrations = (2..5).map { id ->
        async(kotlinx.coroutines.Dispatchers.Default) { account.onWiped { calls += id; Unit } }
      }
      registrations.forEach { it.await() }
      account.onWiped { added.complete(Unit); Unit }
      val refreshes = List(3) { async { account.refresh() } }
      releaseFirst.complete(Unit)
      withTimeout(5_000) { added.await() }
      refreshes.forEach { it.await() }
      assertEquals((1..5).toList(), calls.sorted())
    } finally {
      releaseFirst.complete(Unit)
    }
  }

  @Test
  fun aDelayedRemoteExitCannotWipeTheNewAccount() = runBlocking {
    withTimeout(5_000) {
      val readingMarker = CompletableDeferred<Unit>()
      val releaseMarker = CompletableDeferred<Unit>()
      val cache = object : AccountCache {
        override suspend fun read(key: String): String? {
          if (key == "wipedHandledAt") {
            readingMarker.complete(Unit)
            releaseMarker.await()
          }
          return null
        }
        override suspend fun write(key: String, value: String?) = Unit
      }
      val reply = AtomicReference(exited)
      val account = client(reply::get, cache)
      val copies = AtomicReference("copie-b")
      account.onWiped { copies.set(null) }

      val old = async { account.refresh() }
      try {
        readingMarker.await()
        reply.set(buildJsonObject { put("signedIn", true); put("accountId", "account-b") })
        assertTrue(account.refresh() is AccountState.SignedIn)
      } finally {
        releaseMarker.complete(Unit)
      }
      old.await()
      assertEquals("copie-b", copies.get())
    }
  }

  @Test
  fun anAdmittedWipeCanRereadItsStateWithoutPublishingTheNewAccess() = runBlocking {
    withTimeout(5_000) {
      val next = buildJsonObject { put("signedIn", true); put("accountId", "account-b") }
      val reply = AtomicReference(exited)
      val account = client(reply::get, MemoryCache())
      var calls = 0
      account.onWiped {
        calls++
        reply.set(next)
        assertEquals(AccountState.SignedOut, account.refresh())
        assertEquals(AppKeyResult.SignedOut, account.appKey(KeyPurpose.APP))
      }
      assertEquals(AccountState.SignedOut, account.refresh())
      assertEquals(1, calls)
      assertEquals("account-b", (account.refresh() as AccountState.SignedIn).profile.id)
    }
  }

  @Test
  fun anUnavailableReplyFromTheStoreAsksForAKeyRetry() = runBlocking {
    val unavailable = buildJsonObject { put("ok", false); put("reason", "unavailable") }
    val account = client({ buildJsonObject { put("signedIn", true) } }, null, mapOf(AccountProtocol.METHOD_APP_KEY to unavailable))
    assertEquals(AppKeyResult.Locked, account.appKey(KeyPurpose.APP))
  }

  @Test
  fun aLocalAppearanceChangeWinsOverTheStartupCache() = runBlocking {
    val cache = MemoryCache()
    cache.write("appearance", """{"version":1,"global":{"appearance.mode":"dark"}}""")
    val updated = buildJsonObject {
      put("version", 2)
      put("global", buildJsonObject { put("appearance.mode", "light") })
    }
    val account = client({ exited }, cache, mapOf(AccountProtocol.METHOD_SET_APPEARANCE to updated))

    account.refresh()
    account.setAppearanceException(true, null)
    account.restoreCache()

    assertEquals("light", account.appearance.value.global["appearance.mode"])
  }

  @Test
  fun aFailedStartupReadStillRestoresTheCachedAccountWhileKeepingFreshAppearance() = runBlocking {
    val cache = MemoryCache()
    cache.write("state", """{"signedIn":true,"accountId":"account-cache"}""")
    cache.write("appearance", """{"version":1,"global":{"appearance.mode":"dark"}}""")
    val appearance = buildJsonObject {
      put("version", 2)
      put("global", buildJsonObject { put("appearance.mode", "light") })
    }
    val account = client({ null }, cache, mapOf(AccountProtocol.METHOD_APPEARANCE to appearance))

    account.refresh()
    account.restoreCache()

    assertEquals("account-cache", (account.state.value as? AccountState.SignedIn)?.profile?.id)
    assertEquals("light", account.appearance.value.global["appearance.mode"])
  }

  @Test
  fun aFreshAccountStateKeepsTheCachedAppearanceWhenTheStoreCannotReadIt() = runBlocking {
    val cache = MemoryCache()
    cache.write("state", """{"signedIn":true,"accountId":"account-cache"}""")
    cache.write("appearance", """{"version":1,"global":{"appearance.mode":"dark"}}""")
    val answers = mapOf(AccountProtocol.METHOD_APPEARANCE to buildJsonObject { put("ok", false) })
    val account = client({ exited }, cache, answers)

    account.refresh()
    account.restoreCache()

    assertEquals(AccountState.SignedOut, account.state.value)
    assertEquals("dark", account.appearance.value.global["appearance.mode"])
  }

  @Test
  fun aFailedAppearanceReadKeepsTheLastGoodThemeAndItsOfflineCopy() = runBlocking {
    val cache = MemoryCache()
    val appearance = buildJsonObject {
      put("version", 13)
      put("global", buildJsonObject { put("appearance.mode", "dark") })
    }
    val answers = mutableMapOf(AccountProtocol.METHOD_APPEARANCE to appearance)
    val account = client({ buildJsonObject { put("signedIn", true) } }, cache, answers)
    account.refresh()
    answers[AccountProtocol.METHOD_APPEARANCE] = buildJsonObject {
      put("ok", false)
      put("reason", "unavailable")
    }
    account.refresh()
    assertEquals("dark", account.appearance.value.global["appearance.mode"])
    assertEquals(appearance.toString(), cache.read("appearance"))
  }

  @Test
  fun `risposte storte dello Store - un esito, mai un crash`() = runBlocking {
    val signedIn = buildJsonObject {
      put("signedIn", true)
      put("accountId", "acc_1")
      put("displayName", "Alessio")
    }
    val c = client({ signedIn }, null, mapOf(
      AccountProtocol.METHOD_APP_KEY to buildJsonObject { put("ok", true); put("current", 1); put("keys", "strano") },
      AccountProtocol.METHOD_TOKEN to buildJsonObject { put("ok", true); put("expiresIn", 900) },
      AccountProtocol.METHOD_PLACES_LIST to buildJsonObject { put("ok", true); putJsonArray("places") { add(buildJsonObject { put("id", 1) }) } },
      AccountProtocol.METHOD_GOOGLE to buildJsonObject { put("ok", true) },
      AccountProtocol.METHOD_BACKUP_AVAILABLE to buildJsonObject { putJsonArray("items") { add(JsonPrimitive("x")) } },
      AccountProtocol.METHOD_GRANTS to buildJsonObject { putJsonArray("grants") { add(buildJsonObject { put("state", "granted") }) } },
    ))
    c.refresh()
    assertEquals(AppKeyResult.NoStore, c.appKey(KeyPurpose.APP))
    assertTrue(c.token("sync", setOf("sync.data")) is TokenResult.Unavailable)
    assertEquals(PlacesResult.NoStore, c.places())
    assertEquals(GoogleTokenResult.NoStore, c.google("drive"))
    assertEquals(emptyList<BackupInfo>(), c.availableBackups())
    assertEquals(emptySet<String>(), c.refreshGrants())
  }

  @Test
  fun `chiavi dell'app con un'epoca corrente che non c'e' - non le si usa`() = runBlocking {
    val signedIn = buildJsonObject { put("signedIn", true) }
    val c = client({ signedIn }, null, mapOf(
      AccountProtocol.METHOD_APP_KEY to buildJsonObject {
        put("ok", true)
        put("current", 2)
        putJsonArray("keys") { add(buildJsonObject { put("epoch", 1); put("key", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA") }) }
      },
    ))
    c.refresh()
    assertEquals(AppKeyResult.NoStore, c.appKey(KeyPurpose.APP))
  }
}
