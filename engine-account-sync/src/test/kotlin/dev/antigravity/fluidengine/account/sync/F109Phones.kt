package dev.antigravity.fluidengine.account.sync

import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.testing.FakePampaServer
import dev.antigravity.fluidengine.account.testing.FakeServerToken
import dev.antigravity.fluidengine.account.testing.FakeAccountStore
import dev.antigravity.fluidengine.sync.FluidSync
import dev.antigravity.fluidengine.sync.InMemorySyncStore
import dev.antigravity.fluidengine.sync.SyncConfig
import dev.antigravity.fluidengine.sync.SyncSpace
import dev.antigravity.fluidengine.sync.SyncSpaceId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** F10.9 · I telefoni delle prove: ognuno col suo Store finto (stesso seme: stesse chiavi), e un server finto per tutti. */
class F109Cloud {
  val phones = ArrayList<F109Phone>()
  val server = FakePampaServer({ token ->
    phones.firstNotNullOfOrNull { it.store.claims(token) }?.let { FakeServerToken(it.accountId, it.packageName, it.scopes, it.device) }
  })

  fun phone(name: String): F109Phone = F109Phone(this, name).also { phones += it }
}

class F109Phone(val cloud: F109Cloud, val name: String) {
  val store = FakeAccountStore(device = name)
  val client = PampaAccountClient({ store.host }, store, elapsed = { store.elapsed })
  val app = PampaAppSync(client, PACKAGE, cloud.server, elapsed = { store.elapsed })
  val sync = FluidSync(InMemorySyncStore(), app.syncRelay(), app.syncSealer(), name, dispatcher = Dispatchers.IO, config = SyncConfig(pushBatchSize = 40))
  val favorites: SyncSpace get() = sync.space(FAVORITES)
  val servers: SyncSpace get() = sync.space(SERVERS)

  init {
    app.bind(sync)
    // Gli spazi dell'app aperti dall'avvio, come fa l'app: syncAll sincronizza quelli aperti e quelli nel registro.
    sync.space(FAVORITES)
    sync.space(SERVERS)
    store.onNotice = { what -> runBlocking { client.onChanged(what) } }
  }

  /** Entra nello Store e allinea il registro (Q-36): nessuna domanda attesa. */
  suspend fun signIn(account: String = "acc-A"): SyncAlignment {
    store.signIn(account)
    client.refresh()
    return PampaSyncAccount.align(sync, client.state.value) { error("nessuna domanda attesa") }
  }

  fun names(space: SyncSpace = favorites): Set<String> = space.state.value.records.values.mapNotNull { it.text("nome") }.toSet()

  companion object {
    const val PACKAGE = "dev.pampa.archive"
    val FAVORITES = SyncSpaceId("preferiti")
    val SERVERS = SyncSpaceId("server")
  }
}
