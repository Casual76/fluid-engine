package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F8.72 (K-09.4 della Fluid Keyboard) · Il ricevitore dell'Account resta aperto (lo Store installato manda l'avviso senza
 * permessi), ma una raffica di avvisi, veri o falsi, non fa più una rilettura dello Store per avviso: una subito e una
 * alla fine del secondo. Sulla base erano tante quanti gli avvisi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p72ChangedReceiverTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val config = AccountClientConfig(storePackage = "store.production", devStorePackage = "store.development", devBuild = false)

  @After fun reset() = PampaAccount.configure(AccountClientConfig())

  /** Un avviso come lo manda lo Store installato: esplicito, senza permesso, col `what` in una lista. */
  private fun notice(what: String) {
    app.sendBroadcast(
      Intent(AccountProtocol.ACTION_CHANGED).setPackage(app.packageName)
        .putStringArrayListExtra(AccountProtocol.EXTRA_WHAT, arrayListOf(what)),
    )
    shadowOf(Looper.getMainLooper()).idle()
  }

  private suspend fun awaitReads(store: F8p72CountingStore, atLeast: Int) {
    withTimeout(5_000) { while (store.count(AccountProtocol.METHOD_STATE) < atLeast) delay(10) }
  }

  @Test fun ventiAvvisiCostanoDueRilettureDelloStore() = runBlocking {
    val store = F8p72CountingStore.install(app, config.storePackage)
    PampaAccount.configure(config)
    val client = PampaAccount.client(app)
    withTimeout(5_000) { client.state.first { it is AccountState.SignedIn } }
    // La rilettura dell'avvio è finita; da qui si contano solo quelle degli avvisi.
    delay(300)
    val before = store.count(AccountProtocol.METHOD_STATE)

    repeat(20) { notice(if (it % 2 == 0) "appearance" else "state") }
    awaitReads(store, before + 1)
    delay(300)
    assertEquals("subito: una rilettura sola", before + 1, store.count(AccountProtocol.METHOD_STATE))

    awaitReads(store, before + 2)
    delay(1_500)
    assertEquals("alla fine del secondo: una per tutti gli altri", before + 2, store.count(AccountProtocol.METHOD_STATE))
  }
}
