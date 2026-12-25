package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R39.4 · L'account chiuso nello Store finto, con le stesse risposte degli esempi condivisi (`esempi/state.json`). */
class R394AccountOpenFintoTest {
  private val replies = Json.parseToJsonElement(ChatExamples.text("state.json")).jsonObject.getValue("replies").jsonObject

  private fun reply(store: FakeAccountStore) =
    (store.call("com.pampa.store.account", AccountProtocol.METHOD_STATE, JsonObject(emptyMap())) as CallResult.Ok).json

  @Test
  fun `il finto risponde come gli esempi`() {
    val store = FakeAccountStore()
    assertEquals(replies["storeDiPrima"], reply(store))
    store.accountOpen = false
    assertEquals(replies["chiuso"], reply(store))
    store.accountOpen = true
    assertEquals(replies["aperto"], reply(store))
    store.accountOpen = false
    store.signIn("acc_1", "Ada Lovelace")
    assertFalse("chi e' dentro non riceve il campo", AccountProtocol.KEY_ACCOUNT_OPEN in reply(store))
  }

  @Test
  fun `un'app prova chiuso, riaperto, dentro e uscita con l'avviso state`() = runBlocking {
    val store = FakeAccountStore().apply { accountOpen = false }
    val client = PampaAccountClient({ store.host }, store, elapsed = { store.elapsed })
    store.onNotice = { what -> runBlocking { client.onChanged(what) } }
    assertEquals(AccountState.SignedOut, client.refresh())
    assertFalse(client.accountVisible.value)
    store.accountOpen = true
    store.notify(AccountProtocol.What.STATE)
    assertTrue(client.accountVisible.value)
    store.accountOpen = false
    store.signIn()
    assertTrue("dentro si vede anche da chiuso", client.accountVisible.value)
    store.signOut()
    assertFalse("uscito, con l'account chiuso", client.accountVisible.value)
  }
}
