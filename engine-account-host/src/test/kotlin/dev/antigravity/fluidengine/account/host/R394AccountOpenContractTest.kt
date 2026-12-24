package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.AccountChatMethods
import dev.antigravity.fluidengine.account.AccountPeopleMethods
import dev.antigravity.fluidengine.account.AccountProfile
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.StoreHost
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyring
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import dev.antigravity.fluidengine.account.testing.ChatExamples
import java.io.File
import java.io.IOException
import kotlin.jvm.functions.Function0
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.4 · `accountOpen` fra lo Store e le app, nelle **quattro combinazioni** di vecchio e nuovo. Lo Store nuovo è il
 * gestore col parametro `accountOpen`, quello vecchio (la 1.9.1) è lo stesso gestore senza: le risposte sono confrontate
 * con gli esempi condivisi. L'app nuova è [PampaAccountClient], quella vecchia è la lettura di `state` della R39.3
 * ricopiata qui ([AppR393]), che non deve cambiare mai.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R394AccountOpenContractTest {
  @get:Rule val tmp = TemporaryFolder()

  private val replies = Json.parseToJsonElement(ChatExamples.text("state.json")).jsonObject.getValue("replies").jsonObject

  /** Come la R39.3 legge la risposta di `state` (`PampaAccountClient.stateFrom` al commit 6715dae7e), parola per parola. */
  private object AppR393 {
    fun stateFrom(s: JsonObject): AccountState {
      if ((s["signedIn"] as? JsonPrimitive)?.booleanOrNull != true) return AccountState.SignedOut
      fun str(k: String) = (s[k] as? JsonPrimitive)?.content
      val name = str("displayName") ?: ""
      return AccountState.SignedIn(
        AccountProfile(
          id = str("accountId") ?: "",
          displayName = name,
          initials = str("initials") ?: PampaAccountClient.initialsOf(name),
          recovery = (s["recovery"] as? JsonPrimitive)?.booleanOrNull == true,
          recoverySession = str("sessionKind") == "recovery",
        ),
      )
    }
  }

  private inner class Store {
    private val dir: File = tmp.newFolder()
    private val fake = FakeAccountHttp()
    private val client = AccountServerClient("https://account.example", "2.0.0") { _, _ -> throw IOException("niente rete") }
    private val vault = MemoryCustodyVault()
    private val keyring = CustodyKeyring(vault, File(dir, "chiavi"))
    private val deviceKey = SoftwareDeviceKey()
    private val policy = AppPolicy()
    private val session = AccountSession(client, "https://account.example", SessionStore(vault, File(dir, "s")), deviceKey, TokenCache({ 0L }), keyring, policy)
    private val custody = CustodyService(client, session, keyring, policy, { fake.accountId })
    private val places = PlacesStore(vault, File(dir, "luoghi"), policy)
    private val appearance = AppearanceStore(File(dir, "aspetto"))

    /** Il valore del catalogo, letto a ogni risposta. */
    var open = false
    val old = AccountProtocolHandler(session, custody, policy, places, appearance, { emptyList() }, "1.9.1")
    val new = AccountProtocolHandler(session, custody, policy, places, appearance, { emptyList() }, "2.0.0", accountOpen = { open })

    fun signIn() = session.adopt(fake.login(deviceKey.publicJwk), "Ada Lovelace", "com.pampa.store")
  }

  private fun AccountProtocolHandler.state(): JsonObject = runBlocking { handle(APP, AccountProtocol.METHOD_STATE, null) }

  private fun AccountProtocolHandler.app() = PampaAccountClient(
    { StoreHost("com.pampa.store", "com.pampa.store.account", "2.0.0") },
    { _, method, request -> CallResult.Ok(runBlocking { handle(APP, method, request) }) },
  )

  @Test
  fun `app nuova e Store nuovo - chiuso nasconde, aperto mostra, l'avviso basta`() = runBlocking {
    val store = Store()
    assertEquals(replies["chiuso"], store.new.state())
    val app = store.new.app()
    assertEquals(AccountState.SignedOut, app.refresh())
    assertFalse(app.accountVisible.value)
    store.open = true
    assertEquals(replies["aperto"], store.new.state())
    app.onChanged(listOf(AccountProtocol.What.STATE))
    assertEquals(AccountState.SignedOut, app.state.value)
    assertTrue(app.accountVisible.value)
  }

  @Test
  fun `app nuova e Store vecchio - come prima`() = runBlocking {
    val store = Store()
    assertEquals(replies["storeDiPrima"], store.old.state())
    val app = store.old.app()
    assertEquals(AccountState.SignedOut, app.refresh())
    assertTrue(app.accountVisible.value)
    store.signIn()
    assertEquals("Ada Lovelace", (app.refresh() as AccountState.SignedIn).profile.displayName)
    assertTrue(app.accountVisible.value)
  }

  @Test
  fun `app vecchia e Store nuovo - legge le stesse cose di prima`() {
    val store = Store()
    for (open in listOf(false, true)) {
      store.open = open
      val reply = store.new.state()
      assertEquals(AccountState.SignedOut, AppR393.stateFrom(reply))
      assertEquals("solo un campo in piu'", store.old.state(), JsonObject(reply - AccountProtocol.KEY_ACCOUNT_OPEN))
    }
    store.signIn()
    store.open = false
    assertEquals("chi e' dentro riceve la risposta di prima, intera", store.old.state(), store.new.state())
    assertEquals("Ada Lovelace", (AppR393.stateFrom(store.new.state()) as AccountState.SignedIn).profile.displayName)
    // Anche tutto il resto del protocollo resta identico, da chiuso.
    for (method in listOf(AccountProtocol.METHOD_APPEARANCE, AccountProtocol.METHOD_GRANTS, AccountProtocol.METHOD_OPEN, AccountProtocol.METHOD_APP_KEY)) {
      assertEquals(method, runBlocking { store.old.handle(APP, method, null) }, runBlocking { store.new.handle(APP, method, null) })
    }
  }

  @Test
  fun `app vecchia e Store vecchio - niente e' cambiato`() {
    val store = Store()
    val reply = store.old.state()
    assertEquals(setOf("signedIn", "protocol", "capabilities"), reply.keys)
    assertEquals(AccountState.SignedOut, AppR393.stateFrom(reply))
    store.signIn()
    assertEquals(replies.getValue("dentro").jsonObject.keys, store.old.state().keys)
  }

  @Test
  fun `gia' dentro, da chiuso - l'account resta com'e'`() = runBlocking {
    val store = Store()
    store.signIn()
    val app = store.new.app()
    val state = app.refresh() as AccountState.SignedIn
    assertEquals("Ada Lovelace", state.profile.displayName)
    assertTrue(app.accountVisible.value)
    assertFalse(AccountProtocol.KEY_ACCOUNT_OPEN in store.new.state())
  }

  @Test
  fun `il costruttore della R39_3 c'e' ancora nel bytecode`() {
    val names = AccountProtocolHandler::class.java.constructors.map { c -> c.parameterTypes.map { it.name } }
    val r393 = listOf(
      AccountSession::class.java, CustodyService::class.java, AppPolicy::class.java, PlacesStore::class.java, AppearanceStore::class.java,
      BackupDirectory::class.java, String::class.java, Function0::class.java, AccountPeopleMethods::class.java, AccountChatMethods::class.java,
    ).map { it.name }
    assertTrue("$names", r393 in names)
    assertTrue("quello coi valori di serie", r393 + listOf("int", "kotlin.jvm.internal.DefaultConstructorMarker") in names)
  }

  private companion object {
    const val APP = "dev.pampa.fluidweather"
  }
}
