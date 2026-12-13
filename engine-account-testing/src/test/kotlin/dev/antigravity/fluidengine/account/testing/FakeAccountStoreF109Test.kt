package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.AppKeyResult
import dev.antigravity.fluidengine.account.BackupInfo
import dev.antigravity.fluidengine.account.KeyPurpose
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.TokenResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** F10.9 · E-149 · Lo Store finto per le app senza Chat: stato, token, chiavi, backup, uscita da remoto e avvisi. */
class FakeAccountStoreF109Test {
  private fun client(store: FakeAccountStore) = PampaAccountClient({ store.host }, store, elapsed = { store.elapsed })

  @Test fun stateTokenAndKeysFollowTheAccount() = runBlocking {
    val store = FakeAccountStore()
    val client = client(store)
    assertEquals(AccountState.SignedOut, client.refresh())
    assertEquals(TokenResult.SignedOut, client.token("sync", setOf("sync.data")))
    store.signIn("acc-A", "Alessio Pampaloni")
    val state = client.refresh() as AccountState.SignedIn
    assertEquals("acc-A", state.profile.id)
    assertEquals("AP", state.profile.initials)

    val token = client.token("sync", setOf("sync.data")) as TokenResult.Ok
    assertEquals("acc-A", token.accountId)
    assertEquals(FakeAccountToken("acc-A", store.appPackage, "sync", setOf("sync.data"), store.elapsed + 900_000, "telefono"), store.claims(token.token))
    // R-08 · Come lo Store vero: lo stesso token dalla cache, uno nuovo solo se l'app dice che il server l'ha rifiutato.
    assertEquals(token.token, (client.token("sync", setOf("sync.data")) as TokenResult.Ok).token)
    val renewed = client.token("sync", setOf("sync.data"), token.token) as TokenResult.Ok
    assertFalse(renewed.token == token.token)
    assertEquals(renewed.token, (client.token("sync", setOf("sync.data")) as TokenResult.Ok).token)
    store.elapsed += 900_000
    assertNull("scaduto", store.claims(renewed.token))
    assertEquals(TokenResult.NotAllowed, client.token("notes", setOf("notes.sync")))

    val keys = client.appKey(KeyPurpose.APP) as AppKeyResult.Ok
    assertEquals("acc-A", keys.accountId)
    assertEquals(1, keys.current)
    store.rotate()
    assertEquals(setOf(1, 2), (client.appKey(KeyPurpose.APP) as AppKeyResult.Ok).keys.keys)
  }

  @Test fun twoPhonesWithTheSameSeedShareTheKeysButNotTheTokens() = runBlocking {
    val a = FakeAccountStore(device = "telefono").apply { signIn("acc-A") }
    val b = FakeAccountStore(device = "tablet").apply { signIn("acc-A") }
    val ka = client(a).appKey(KeyPurpose.APP) as AppKeyResult.Ok
    val kb = client(b).appKey(KeyPurpose.APP) as AppKeyResult.Ok
    assertArrayEquals(ka.currentKey, kb.currentKey)
    val backup = client(a).appKey(KeyPurpose.BACKUP) as AppKeyResult.Ok
    assertFalse(backup.currentKey.contentEquals(ka.currentKey))
    val ta = (client(a).token("sync", setOf("sync.data")) as TokenResult.Ok).token
    val tb = (client(b).token("sync", setOf("sync.data")) as TokenResult.Ok).token
    assertFalse(ta == tb)
    assertNull(b.claims(ta))
  }

  @Test fun theFaultsAreTheProtocolOnes() = runBlocking {
    val store = FakeAccountStore().apply { signIn() }
    val client = client(store)
    store.offline = true
    assertEquals(TokenResult.Offline, client.token("sync", setOf("sync.data")))
    store.offline = false
    store.disconnected = true
    assertEquals(TokenResult.Disconnected, client.token("sync", setOf("sync.data")))
    store.e2e = false
    assertEquals(AppKeyResult.NoE2e, client.appKey(KeyPurpose.APP))
    store.e2e = true
    store.locked = true
    assertEquals(AppKeyResult.Locked, client.appKey(KeyPurpose.APP))
    store.allowed = setOf("sync.backup")
    assertEquals(AppKeyResult.NotAllowed, client.appKey(KeyPurpose.APP))
    store.installed = false
    client.refresh()
    assertEquals(AppKeyResult.NoStore, client.appKey(KeyPurpose.APP))
  }

  @Test fun backupsRemoteExitAndNotices() = runBlocking {
    val store = FakeAccountStore().apply { signIn() }
    val client = client(store)
    store.onNotice = { what -> runBlocking { client.onChanged(what) } }
    store.backups = listOf(BackupInfo(2, 1_795_000_000_000L, 120, 1))
    assertEquals(store.backups, client.availableBackups())

    val heard = ArrayList<List<String>>()
    client.addChangeListener { heard += it }
    store.notifySyncData()
    assertTrue(heard.any { AccountProtocol.What.SYNC_DATA in it })

    var wiped = 0
    client.onWiped { wiped++ }
    client.refresh()
    store.remoteExit()
    assertEquals(1, wiped)
    assertEquals(AccountState.SignedOut, client.state.value)
    assertNotNull(store.calls.lastOrNull())
  }
}
