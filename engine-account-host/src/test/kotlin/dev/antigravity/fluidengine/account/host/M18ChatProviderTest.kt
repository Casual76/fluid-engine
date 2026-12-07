package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountPeopleMethods
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.TokenResult
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F10.17 (M-18) · Il provider dello Store e la Chat: la capacità controllata a ogni metodo `chat.*`, annunciata solo a
 * chi l'ha, e nessun cambio per le altre app. Il gestore vero dei metodi è di M-20: qui è finto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class M18ChatProviderTest {
  @get:Rule val tmp = TemporaryFolder()
  private val stores = mutableListOf<M18Store>()

  @After fun stop() = stores.forEach { it.close() }

  private fun store(
    chat: FakeChat? = FakeChat(),
    people: AccountPeopleMethods? = null,
    devBuild: Boolean = false,
    timeoutMillis: Long = 20_000L,
  ) = M18Store(tmp.root, chat, people, devBuild, timeoutMillis).also { stores += it }

  private val fakePeople = AccountPeopleMethods { _, method, _ -> buildJsonObject { put("ok", true); put("method", method) } }

  /** Le capacità di sempre, scritte a mano: la prova che per le altre app l'elenco non cambia. */
  private val usual = listOf("state", "token", "google", "appearance", "appKey", "places", "backup", "open")
  private val usualWithPeople = usual + listOf("people", "share", "devices")

  private val others: List<String> = (AppPolicy.DEFAULT.keys - MAIL).toList() +
    listOf(SIGNED_STRANGER, "$MAIL.debug", "$MAIL.dev", "dev.pampa.mailx")

  @Test
  fun `M-18 - ogni altra app firmata come noi riceve not_allowed su ogni metodo della Chat, e non la vede annunciata`() {
    val chat = FakeChat()
    val store = store(chat, fakePeople)
    for (signedIn in listOf(false, true)) {
      if (signedIn) store.signIn()
      for (pkg in others) {
        for (method in EVERY_CHAT_CALL) {
          val r = store.call(pkg, method, buildJsonObject { put("g", "x") })
          val where = "$pkg $method signedIn=$signedIn"
          assertEquals(where, false, (r["ok"] as JsonPrimitive).booleanOrNull)
          assertEquals(where, "not_allowed", r.text("reason"))
          assertEquals(where, setOf("ok", "reason", "protocol", "capabilities"), r.keys)
          assertEquals(where, usualWithPeople, r.capabilityList())
        }
        for (method in listOf(AccountProtocol.METHOD_NEGOTIATE, AccountProtocol.METHOD_STATE, AccountProtocol.METHOD_APPEARANCE)) {
          assertEquals("$pkg $method", usualWithPeople, store.call(pkg, method).capabilityList())
        }
      }
    }
    assertEquals("al gestore della Chat non arriva niente", emptyList<Pair<String, String>>(), chat.calls.toList())
    assertEquals("e lo Store non gli chiede nemmeno cosa sa fare", 0, chat.asked.get())
  }

  @Test
  fun `M-18 - a Mail le sei capacita, e ogni metodo arriva al gestore col pacchetto detto dal sistema`() = runBlocking {
    val chat = FakeChat()
    val store = store(chat, fakePeople)
    // Anche senza account: `chat.hello` deve rispondere, e il resto lo decide il gestore (M-20, M-45).
    for (signedIn in listOf(false, true)) {
      if (signedIn) store.signIn()
      chat.calls.clear()
      for (method in EVERY_CHAT_CALL) {
        // Il pacchetto scritto nella richiesta non conta.
        val r = store.call(MAIL, method, buildJsonObject { put("package", "com.pampa.store") })
        assertEquals(method, "chat", r.text("from"))
        assertEquals(method, usualWithPeople + AccountChatCapabilities.ALL, r.capabilityList())
        assertEquals(method, "1", r.text("protocol"))
      }
      assertEquals(EVERY_CHAT_CALL.map { MAIL to it }, chat.calls.toList())
    }
    // Il cliente vero dell'app le legge dalla negoziazione.
    val mail = store.clientFor(MAIL).also { it.refresh() }
    assertTrue(mail.storeCapabilities.containsAll(AccountChatCapabilities.ALL))
    val pampai = store.clientFor("dev.pampa.pampai").also { it.refresh() }
    assertEquals(usualWithPeople.toSet(), pampai.storeCapabilities)
  }

  @Test
  fun `M-18 - il controllo si rifa a ogni chiamata, non resta attaccato a chi ha chiamato prima`() {
    val chat = FakeChat()
    val store = store(chat)
    repeat(3) {
      assertEquals("chat", store.call(MAIL, "chat.pull").text("from"))
      assertEquals("not_allowed", store.call("dev.pampa.pampai", "chat.pull").text("reason"))
      assertEquals("not_allowed", store.call(SIGNED_STRANGER, "chat.send").text("reason"))
    }
    assertEquals(List(3) { MAIL to "chat.pull" }, chat.calls.toList())
  }

  @Test
  fun `M-18 - un'altra firma e un UID condiviso non arrivano nemmeno al controllo della tabella`() {
    val chat = FakeChat()
    val store = store(chat)
    // Un'app che si chiama come Mail ma ha un'altra firma, e un UID con Mail e un'altra app insieme.
    val impostor = store.withOtherSignature(MAIL)
    val shared = store.sharedUid(MAIL, "dev.pampa.pampai")
    for (uid in listOf(impostor, shared)) for (method in EVERY_CHAT_CALL) {
      try {
        store.rawCall(uid, method)
        fail("$method doveva rifiutare")
      } catch (_: SecurityException) {
      }
    }
    assertTrue(chat.calls.isEmpty())
  }

  @Test
  fun `M-18 - le varianti di sviluppo di Mail hanno la Chat solo nello Store di sviluppo`() {
    val chat = FakeChat()
    val dev = store(chat, devBuild = true)
    for (variant in listOf("$MAIL.debug", "$MAIL.dev")) {
      val r = dev.call(variant, "chat.hello")
      assertEquals(variant, "chat", r.text("from"))
      assertEquals(variant, usual + AccountChatCapabilities.ALL, r.capabilityList())
    }
    assertEquals("not_allowed", dev.call("dev.pampa.pampai.debug", "chat.hello").text("reason"))
    val release = store(FakeChat())
    assertEquals("not_allowed", release.call("$MAIL.debug", "chat.hello").text("reason"))
  }

  @Test
  fun `M-18 - uno Store senza gestore della Chat non la annuncia a nessuno`() {
    val store = store(chat = null)
    store.signIn()
    for (method in EVERY_CHAT_CALL) {
      val mine = store.call(MAIL, method)
      // La forma di «metodo sconosciuto»: Mail la legge come «funzione assente». Da F8.126 (M-20) anche al primo
      // livello `ok: false` e `unknown_method`, con `error` per i clienti di prima.
      assertEquals("metodo sconosciuto: $method", mine.text("error"))
      assertEquals("false", mine.text("ok"))
      assertEquals("unknown_method", mine.text("reason"))
      assertEquals(usual, mine.capabilityList())
      assertEquals("not_allowed", store.call("dev.pampa.pampai", method).text("reason"))
    }
  }

  @Test
  fun `M-18 - uno Store con la sola base annuncia solo quella, e una figlia senza base niente`() {
    val base = FakeChat(setOf(AccountChatCapabilities.CHAT, "chat.altro"))
    val one = store(base)
    assertEquals(usual + "chat", one.call(MAIL, "chat.hello").capabilityList())
    for ((capability, methods) in CHAT_METHODS) for (method in methods) {
      val r = one.call(MAIL, method)
      if (capability == AccountChatCapabilities.CHAT) assertEquals(method, "chat", r.text("from"))
      else {
        assertEquals(method, "metodo sconosciuto: $method", r.text("error"))
        assertEquals(method, "unknown_method", r.text("reason"))
      }
    }
    assertEquals(CHAT_METHODS.getValue("chat").map { MAIL to it }, base.calls.drop(1))

    val orphan = FakeChat(setOf(AccountChatCapabilities.FILES))
    val two = store(orphan)
    for (method in EVERY_CHAT_CALL) assertEquals(usual, two.call(MAIL, method).capabilityList())
    assertTrue(orphan.calls.isEmpty())
  }

  /** Precisazione Muse 5b: l'`unavailable` che il provider scrive da sé non porta `capabilities`. */
  @Test
  fun `M-18 - un unavailable scritto dal provider per un guasto o per il tempo scaduto non porta capabilities`() {
    val broken = FakeChat().apply { reply = { throw IllegalStateException("guasto di prova") } }
    val r = store(broken).call(MAIL, "chat.pull")
    assertEquals("unavailable", r.text("reason"))
    assertEquals(setOf("ok", "reason", "error"), r.keys)

    val slow = FakeChat().apply { reply = { delay(10_000); buildJsonObject { put("ok", true) } } }
    val late = store(slow, timeoutMillis = 200L).call(MAIL, "chat.pull")
    assertEquals("unavailable", late.text("reason"))
    assertEquals(setOf("ok", "reason"), late.keys)

    // Un «no» del gestore invece è una risposta come le altre, e le porta.
    val refusing = FakeChat().apply { reply = { buildJsonObject { put("ok", false); put("reason", "unavailable") } } }
    assertTrue("capabilities" in store(refusing).call(MAIL, "chat.pull"))
  }

  /**
   * «Le altre app non cambiano né pagano»: lo stesso Store, con e senza la Chat, risponde a ciascuna byte per byte allo
   * stesso modo, e il gestore della Chat non viene mai toccato.
   */
  @Test
  fun `M-18 - le altre app ricevono le stesse risposte con e senza la Chat nello Store, e la Chat non lavora per loro`() = runBlocking {
    val chat = FakeChat()
    val store = store(chat, fakePeople)
    store.signIn()
    store.custody.startEncryption(RecoveryCode.generate())
    val without = store.handlerWith(null)

    fun scopes(vararg s: String) = buildJsonObject { put("audience", "sync"); putJsonArray("scopes") { s.forEach { add(JsonPrimitive(it)) } } }
    val requests: List<Pair<String, JsonObject?>> = listOf(
      AccountProtocol.METHOD_NEGOTIATE to null,
      AccountProtocol.METHOD_STATE to null,
      AccountProtocol.METHOD_TOKEN to scopes("sync.backup"),
      AccountProtocol.METHOD_TOKEN to scopes("sync.data"),
      AccountProtocol.METHOD_TOKEN to buildJsonObject { put("audience", "persone"); put("scopes", JsonArray(listOf(JsonPrimitive("persone")))) },
      AccountProtocol.METHOD_GOOGLE to null,
      AccountProtocol.METHOD_GRANTS to null,
      AccountProtocol.METHOD_APPEARANCE to null,
      AccountProtocol.METHOD_APP_KEY to buildJsonObject { put("purpose", "app") },
      AccountProtocol.METHOD_APP_KEY to buildJsonObject { put("purpose", "backup") },
      AccountProtocol.METHOD_PLACES_LIST to null,
      AccountProtocol.METHOD_BACKUP_AVAILABLE to null,
      AccountProtocol.METHOD_OPEN to null,
      AccountProtocol.METHOD_PEOPLE_ROW to null,
      AccountProtocol.METHOD_SHARE_RECEIVED to null,
      "wipe.done" to null,
      "metodo.che.non.esiste" to null,
    )
    for (pkg in AppPolicy.DEFAULT.keys - MAIL + SIGNED_STRANGER) {
      for ((method, request) in requests) {
        val served = store.handler.handle(pkg, method, request)
        assertEquals("$pkg $method", without.handle(pkg, method, request).toString(), served.toString())
        assertEquals("$pkg $method", usualWithPeople, served.capabilityList())
      }
    }
    assertTrue(chat.calls.isEmpty())
    assertEquals(0, chat.asked.get())
  }

  /** S7 dal lato del telefono: lo Store di Mail non chiede più al server un token delle persone. */
  @Test
  fun `M-18 e S7 - il token persone a Mail e' rifiutato dallo Store senza chiederlo al server`() = runBlocking {
    val store = store()
    store.signIn()
    val mail = store.clientFor(MAIL)
    assertTrue(mail.refresh() is AccountState.SignedIn)
    val before = store.fake.appTokens
    assertEquals(TokenResult.NotAllowed, mail.token("persone", setOf("persone")))
    assertEquals(TokenResult.NotAllowed, mail.token("persone", emptySet()))
    assertEquals(TokenResult.NotAllowed, mail.token("sync", setOf("sync.data")))
    assertEquals("nessuna richiesta di token al server", before, store.fake.appTokens)
    assertFalse(store.fake.recorded.any { it.path == "/v1/token" && "persone" in it.body })
    // Il backup di oggi resta.
    assertTrue(mail.token("sync", setOf("sync.backup")) is TokenResult.Ok)
  }
}
