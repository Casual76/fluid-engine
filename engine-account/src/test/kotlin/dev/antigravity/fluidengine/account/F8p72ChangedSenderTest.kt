package dev.antigravity.fluidengine.account

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.72 (K-09.4) · Il controllo del mittente dove Android lo permette: da Android 14 il sistema dice chi ha mandato
 * l'avviso, se il mittente lo condivide. Un mittente che non è lo Store (pacchetto fra quelli da provare, stessa firma)
 * è ignorato prima di toccare lo Store; lo Store che dice chi è passa. Senza mittente vale il limite di frequenza.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p72ChangedSenderTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val config = AccountClientConfig(storePackage = "store.production", devStorePackage = "store.development", devBuild = false)

  @After fun reset() = PampaAccount.configure(AccountClientConfig())

  private suspend fun awaitReads(store: F8p72CountingStore, atLeast: Int) {
    withTimeout(5_000) { while (store.count(AccountProtocol.METHOD_STATE) < atLeast) delay(10) }
  }

  @Test fun unMittenteCheNonELoStoreNonToccaLoStore() = runBlocking {
    val store = F8p72CountingStore.install(app, config.storePackage)
    PampaAccount.configure(config)
    val client = PampaAccount.client(app)
    withTimeout(5_000) { client.state.first { it is AccountState.SignedIn } }
    delay(300)
    val before = store.count(AccountProtocol.METHOD_STATE)
    // Da Android 14 il sistema dice chi manda, se il mittente lo condivide: un'altra app non conta.
    val done = AtomicInteger()
    PampaAccount.onChanged(app, listOf("appearance"), senderPackage = "com.altra.app") { done.incrementAndGet() }
    withTimeout(5_000) { while (done.get() == 0) delay(10) }
    delay(300)
    assertEquals(before, store.count(AccountProtocol.METHOD_STATE))
    // Lo Store che dice chi è, invece, passa.
    PampaAccount.onChanged(app, listOf("appearance"), senderPackage = config.storePackage) { done.incrementAndGet() }
    awaitReads(store, before + 1)
    withTimeout(5_000) { while (done.get() < 2) delay(10) }
  }

  @Test fun ilPacchettoDelloStoreERiconosciuto() {
    F8p72CountingStore.install(app, config.storePackage)
    PampaAccount.configure(config)
    assertEquals(true, PampaAccount.isStorePackage(app, config.storePackage))
    assertEquals(false, PampaAccount.isStorePackage(app, "com.altra.app"))
    // Lo Store di sviluppo vale solo per le build di sviluppo (M9).
    assertEquals(false, PampaAccount.isStorePackage(app, config.devStorePackage))
    // L'app stessa: Android dice il mittente anche a chi si manda un avviso da sé.
    assertEquals(true, PampaAccount.isStorePackage(app, app.packageName))
  }
}
