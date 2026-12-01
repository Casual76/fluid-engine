package dev.antigravity.fluidengine.account.host

import android.app.Application
import android.content.pm.PackageInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.host.custody.AppKeyPurpose
import dev.antigravity.fluidengine.account.host.custody.KeyCustody
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.PersonKeyRole
import dev.antigravity.fluidengine.people.PersonVault
import dev.antigravity.fluidengine.people.PersonaStore
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.store.AndroidAppNotifier
import dev.antigravity.fluidengine.people.store.PeopleBell
import dev.antigravity.fluidengine.people.store.PeopleDispatcher
import dev.antigravity.fluidengine.people.store.PeopleProviderMethods
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.io.FileNotFoundException
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

/**
 * F10.17 (M-18, S-V2-B6) · **Nessuna porta generica del provider dà a un'app chiavi della Chat**: della rubrica, delle
 * conversazioni, dei gruppi, degli spazi, della persona, e di un'altra app. Lo Store è quello vero, con la cifratura
 * accesa e una persona vera di `engine-people` (contatti, un gruppo, una richiesta, un QR dato, cose condivise); ogni app
 * della tabella bussa a ogni porta, e in nessuna risposta deve comparire un segreto, in nessuna delle sue scritture.
 *
 * La prova resta nel corredo. **Chi aggiunge una chiave della Chat la mette in [secretsFor]** (M-27: la chiave della
 * copia della Chat; M-41: le chiavi dei sigilli e dei descrittori; M-25: le chiavi dei file) e la riesegue; ciò che
 * sta nel file della persona entra da sé (il segreto degli id di M-46). Chi aggiunge un metodo al protocollo la fa
 * cadere finché non scrive qui come si bussa ([doors]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class M18ChatKeysTest {
  @get:Rule val tmp = TemporaryFolder()
  private val context get() = ApplicationProvider.getApplicationContext<Application>()
  private var store: M18Store? = null

  @After fun stop() {
    store?.close()
  }

  /** La cassaforte della persona che tiene da parte il testo in chiaro, per sapere quali sono le private. */
  private class RecordingVault(private val inner: PersonVault = MemoryPersonVault()) : PersonVault {
    val plain = CopyOnWriteArrayList<Pair<PersonKeyRole, ByteArray>>()
    override fun seal(role: PersonKeyRole, plaintext: ByteArray, aad: ByteArray): ByteArray {
      plain += role to plaintext.copyOf()
      return inner.seal(role, plaintext, aad)
    }
    override fun open(role: PersonKeyRole, sealed: ByteArray, aad: ByteArray) = inner.open(role, sealed, aad)
  }

  /** I segreti che nessuna app deve ricevere, ognuno col suo nome e in ogni scrittura in cui potrebbe uscire. */
  private class Secrets {
    private val forms = LinkedHashMap<String, MutableSet<String>>()

    fun bytes(name: String, value: ByteArray) {
      require(value.size >= 16) { "$name è troppo corto per cercarlo senza falsi positivi" }
      val hex = value.joinToString("") { "%02x".format(it) }
      forms.getOrPut(name) { LinkedHashSet() } += listOf(
        PampaBase64.encode(value),
        Base64.getUrlEncoder().encodeToString(value).trimEnd('='),
        Base64.getEncoder().encodeToString(value).trimEnd('='),
        // Come lo scriverebbe un JSON che protegge la barra.
        Base64.getEncoder().encodeToString(value).trimEnd('=').replace("/", "\\/"),
        hex,
        hex.uppercase(),
        value.joinToString(",") { it.toString() },
      )
    }

    /** Un segreto che viaggia come testo (un gettone): il testo, e i byte che porta. */
    fun token(name: String, value: String) {
      require(value.length >= 16) { "$name è troppo corto" }
      forms.getOrPut(name) { LinkedHashSet() } += value
      runCatching { PampaBase64.decode(value) }.getOrNull()?.takeIf { it.size >= 16 }?.let { bytes(name, it) }
    }

    val names: Set<String> get() = forms.keys

    fun foundIn(answer: String): List<String> = forms.filterValues { v -> v.any { it in answer } }.keys.toList()
  }

  private class World(val store: M18Store, val custody: KeyCustody, val code: RecoveryCode, val me: PeopleClient, val vault: RecordingVault)

  private fun person(server: FakePeopleServer, name: String, vault: PersonVault = MemoryPersonVault()): PeopleClient {
    val dir = tmp.newFolder()
    val device = server.newAccount().devices[0]
    val persona = PersonaStore(dir, vault, clock = { server.now })
    persona.create(name)
    return PeopleClient(persona, PeopleStateStore(File(dir, "persone.bin"), vault), PeopleApi(device.http, device.auth), clock = { server.now }).also { runBlocking { it.publish() } }
  }

  /** Lo Store di «Mamma»: account, cifratura, persona con due contatti di cui uno nuovo, un gruppo e cose arrivate. */
  private suspend fun world(): World {
    val server = FakePeopleServer()
    val vault = RecordingVault()
    val alessio = person(server, "Alessio")
    val mamma = person(server, "Mamma", vault)
    alessio.request(alessio.lookup(mamma.identity().code), "ciao mamma")
    mamma.accept(mamma.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
    alessio.pickup()
    mamma.pickup()
    val group = mamma.createGroup("Famiglia")
    alessio.joinGroup(mamma.groupInvite(group.id))
    mamma.approve(group.id, mamma.pickup().filterIsInstance<PeopleEvent.Join>())
    alessio.pickup()
    mamma.newQr()
    val luca = person(server, "Luca")
    luca.request(luca.lookup(mamma.identity().code), "sono Luca")
    // Alessio condivide una cosa con la mamma da Mail e una da Notes.
    val sender = PeopleProviderMethods(alessio)
    for (app in listOf(MAIL, NOTES)) {
      val row = sender.handle(app, AccountProtocol.METHOD_PEOPLE_ROW, null)["row"]!!.jsonArray.map { it.jsonObject }
      val to = row.first { it["kind"]!!.jsonPrimitive.content == "person" }["id"]!!.jsonPrimitive.content
      sender.handle(app, AccountProtocol.METHOD_SHARE_SEND, buildJsonObject { put("to", to); put("kind", "copy"); put("title", "La spesa"); put("payload", "{}") })
      Shadows.shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = app })
    }
    PeopleBell(mamma, PeopleDispatcher(mamma, AndroidAppNotifier(context), clock = { server.now })).ring(mapOf("k" to "posta"))
    // Uno spazio condiviso con la sua chiave, come lo tiene lo stato.
    mamma.state.spaces["lista"] = buildJsonObject { put("key", PampaBase64.encode(ByteArray(32) { (it * 7 + 3).toByte() })) }

    val store = M18Store(tmp.root, chat = null, people = PeopleProviderMethods(mamma)).also { this.store = it }
    store.signIn()
    val code = RecoveryCode.generate()
    val custody = store.custody.startEncryption(code)
    return World(store, custody, code, mamma, vault)
  }

  /** Tutto ciò che a [caller] non deve arrivare. Le sole chiavi sue sono quelle dell'app e del suo backup. */
  private fun secretsFor(w: World, caller: String): Secrets = Secrets().apply {
    // La custodia dell'account.
    for ((e, k) in w.custody.copyEpochs()) bytes("chiave dei dati, epoca $e", k)
    w.custody.deviceSecret()?.let { bytes("porta del dispositivo", it) }
    bytes("codice di recupero", w.code.secret())
    for (name in listOf("rubrica", "persona", "places")) for ((e, k) in w.custody.sharedKeys(name).keys) bytes("K_com($name), epoca $e", k)
    for (pkg in AppPolicy.DEFAULT.keys - caller) for (purpose in AppKeyPurpose.entries) {
      for ((e, k) in w.custody.appKeys(pkg, purpose).keys) bytes("chiave ${purpose.wire} di $pkg, epoca $e", k)
    }
    // La persona: la radice, e **ogni** segreto del suo file di lavoro che non sia pubblico: le private di lavoro, e
    // qualunque campo si aggiunga (il segreto degli id di M-46 entra da sé).
    for ((role, plain) in w.vault.plain) {
      if (role == PersonKeyRole.ROOT) bytes("radice della persona", plain)
      val file = runCatching { Json.parseToJsonElement(plain.decodeToString()).jsonObject }.getOrNull()?.takeIf { "works" in it } ?: continue
      for ((place, text) in strings(file)) {
        if (place.substringAfterLast('.') in PUBLIC_PERSON_FIELDS) continue
        val value = runCatching { PampaBase64.decode(text) }.getOrNull()?.takeIf { it.size >= 16 } ?: continue
        bytes("persona, $place", value)
      }
    }
    // La rubrica, le conversazioni, i gruppi, le richieste, gli inviti e gli spazi.
    val st = w.me.state
    for (c in st.contacts.values) {
      token("gettone mio di un contatto", c.myToken)
      c.theirToken?.let { token("gettone di un contatto", it) }
      for ((e, k) in c.chatKeys) bytes("chiave della conversazione, epoca $e", k)
    }
    for (r in st.requests.values) {
      token("gettone di una richiesta", r.token)
      bytes("chiave di una richiesta", r.chatKey)
    }
    for (g in st.groups.values) {
      token("gettone mio del gruppo", g.myToken)
      for ((e, k) in g.keys) bytes("chiave del gruppo, epoca $e", k)
      for (m in g.members.values) token("gettone di un membro", m.token)
    }
    for (i in st.invites.values) {
      token("gettone di un invito", i.token)
      i.qrSecret?.let { bytes("segreto del QR", it) }
    }
    bytes("sale degli id delle app", PampaBase64.decode(st.appSalt))
    for ((id, s) in st.spaces) bytes("chiave dello spazio $id", PampaBase64.decode(s["key"]!!.jsonPrimitive.content))
    // M-27: la chiave della copia della Chat. M-41: le chiavi dei sigilli e dei descrittori. M-25: le chiavi dei file.
    // Si aggiungono qui, e questa prova si riesegue.
  }

  /** Le stringhe di un JSON, ognuna col suo posto (`works.enc`). */
  private fun strings(element: JsonElement, place: String = ""): List<Pair<String, String>> = when (element) {
    is JsonObject -> element.entries.flatMap { (k, v) -> strings(v, if (place.isEmpty()) k else "$place.$k") }
    is JsonArray -> element.flatMap { strings(it, place) }
    is JsonPrimitive -> if (element.isString) listOf(place to element.content) else emptyList()
  }

  /** Come si bussa a ogni porta del protocollo: le richieste normali e quelle di chi prova a farsi dare di più. */
  private suspend fun doors(w: World, caller: String): Map<String, List<JsonObject?>> {
    fun obj(vararg p: Pair<String, String>) = buildJsonObject { for ((k, v) in p) put(k, v) }
    fun token(audience: String, vararg scopes: String) = buildJsonObject { put("audience", audience); putJsonArray("scopes") { scopes.forEach { add(JsonPrimitive(it)) } } }
    val received = PeopleProviderMethods(w.me).handle(caller, AccountProtocol.METHOD_SHARE_RECEIVED, null)
    val item = (received["items"] as? JsonArray)?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content ?: "nessuna"
    val to = PeopleProviderMethods(w.me).handle(caller, AccountProtocol.METHOD_PEOPLE_ROW, null)["row"]!!.jsonArray
      .map { it.jsonObject }.first { it["kind"]!!.jsonPrimitive.content == "person" }["id"]!!.jsonPrimitive.content
    val place = buildJsonObject { put("place", Json.parseToJsonElement("""{"id":"casa","name":"Casa","kind":"home","lat":43.7,"lon":11.2}""")) }
    val purposes = listOf(
      "app", "backup", "rubrica", "persona", "places", "shared:rubrica", "chat", "chat.backup", "chat.seal", "seal", "files",
      "sync.data", "sync.backup", "persone", "app:backup:com.pampa.store", "",
    )
    return mapOf(
      AccountProtocol.METHOD_NEGOTIATE to listOf(null, obj("protocol" to "1")),
      AccountProtocol.METHOD_STATE to listOf(null),
      AccountProtocol.METHOD_TOKEN to listOf(
        token("persone", "persone"), token("persone"), token("sync"), token("sync", "sync.data"), token("sync", "sync.backup"),
        token("sync", "sync.places"), token("notes"), token("account", "account"), token("store"),
      ),
      AccountProtocol.METHOD_GOOGLE to listOf(null, obj("service" to "calendar.events")),
      AccountProtocol.METHOD_GRANTS to listOf(null),
      AccountProtocol.METHOD_APPEARANCE to listOf(null),
      AccountProtocol.METHOD_SET_APPEARANCE to listOf(null, obj("followGlobal" to "true")),
      // Anche col pacchetto di un altro scritto nella richiesta.
      AccountProtocol.METHOD_APP_KEY to purposes.flatMap { listOf(obj("purpose" to it), obj("purpose" to it, "package" to "com.pampa.store", "name" to "rubrica")) } + listOf(null),
      AccountProtocol.METHOD_PLACES_LIST to listOf(null),
      AccountProtocol.METHOD_PLACES_PUT to listOf(place),
      AccountProtocol.METHOD_PLACES_DELETE to listOf(obj("id" to "casa")),
      AccountProtocol.METHOD_BACKUP_AVAILABLE to listOf(null, obj("package" to "com.pampa.store")),
      AccountProtocol.METHOD_OPEN to listOf(null),
      AccountProtocol.METHOD_PEOPLE_ROW to listOf(null),
      AccountProtocol.METHOD_SHARE_RECEIVED to listOf(null, obj("since" to "0")),
      AccountProtocol.METHOD_SHARE_SEND to listOf(obj("to" to to, "title" to "x", "payload" to "{}")),
      AccountProtocol.METHOD_SHARE_REPLY to listOf(obj("item" to item, "text" to "grazie")),
      AccountProtocol.METHOD_SHARE_HIDE to listOf(obj("item" to item)),
      AccountProtocol.METHOD_DEVICES_SEND to listOf(obj("address" to "https://esempio.invalid", "title" to "x")),
    )
  }

  /** I nomi dei metodi del protocollo, letti dalla classe: un metodo nuovo non passa inosservato. */
  private fun protocolMethods(): Set<String> = AccountProtocol::class.java.declaredFields
    .filter { it.name.startsWith("METHOD_") }
    .map { it.isAccessible = true; it.get(null) as String }
    .toSet()

  @Test
  fun `M-18 - nessuna porta generica del provider da' a un'app chiavi della Chat`() = runBlocking {
    val w = world()
    val methods = protocolMethods()
    assertTrue(methods.size >= 19)
    val everyApp = AppPolicy.DEFAULT.keys.toList() + SIGNED_STRANGER
    var answers = 0
    for (caller in everyApp) {
      val secrets = secretsFor(w, caller)
      // La prova non è cieca per distrazione: tutte le famiglie di segreti ci sono.
      for (family in listOf(
        "chiave dei dati", "codice di recupero", "K_com(rubrica)", "K_com(persona)", "radice della persona", "persona, works.enc",
        "persona, works.sign", "chiave della conversazione", "chiave del gruppo", "gettone mio di un contatto", "gettone di un membro",
        "gettone di una richiesta", "segreto del QR", "chiave dello spazio", "sale degli id delle app",
      )) assertTrue(family, secrets.names.any { it.startsWith(family) })

      val knocks = doors(w, caller)
      assertEquals("una porta nuova del protocollo: scrivi qui come si bussa", methods, knocks.keys)
      val all = knocks + EVERY_CHAT_CALL.associateWith { listOf<JsonObject?>(null, buildJsonObject { put("g", "x") }) }
      val uid = w.store.uidOf(caller)
      for ((method, requests) in all) for (request in requests) {
        val answer = w.store.rawCall(uid, method, request)
        answers++
        assertEquals("$caller $method $request", emptyList<String>(), secrets.foundIn(answer))
        if (method == AccountProtocol.METHOD_APP_KEY) checkOwnKeysOnly(w, caller, request, answer)
      }
      // Le porte di Android che non sono `call`: chiuse. M-25 aprirà quella dei file, e rifarà questa prova.
      ShadowBinder.setCallingUid(uid)
      val uri = Uri.parse("content://com.pampa.store.account/chiavi")
      assertNull(w.store.provider.query(uri, null, null, null, null))
      assertNull(w.store.provider.getType(uri))
      try {
        w.store.provider.openFile(uri, "r")
        fail("la porta dei file è aperta: va controllata come i metodi")
      } catch (_: FileNotFoundException) {
      }
    }
    assertTrue("$answers risposte", answers > everyApp.size * 60)

    // La controprova: il cercatore una chiave la vede. A Mail arriva solo quella del suo backup, che non è della Chat.
    val mine = w.store.rawCall(w.store.uidOf(MAIL), AccountProtocol.METHOD_APP_KEY, buildJsonObject { put("purpose", "backup") })
    val own = Secrets().apply { bytes("backup di Mail", w.custody.appKeys(MAIL, AppKeyPurpose.BACKUP).keys.getValue(1)) }
    assertEquals(listOf("backup di Mail"), own.foundIn(mine))
  }

  /** `appKey` dà solo le chiavi del pacchetto di chi chiama, per i soli due scopi, e solo se la tabella le concede. */
  private fun checkOwnKeysOnly(w: World, caller: String, request: JsonObject?, answer: String) {
    val reply = Json.parseToJsonElement(answer).jsonObject
    val keys = reply["keys"] as? JsonArray ?: return
    val wire = (request?.get("purpose") as? JsonPrimitive)?.content
    val purpose = AppKeyPurpose.entries.single { it.wire == wire }
    val scope = if (purpose == AppKeyPurpose.APP) "sync.data" else "sync.backup"
    assertTrue("$caller $wire", w.store.policy.allows(caller, "sync", setOf(scope)))
    assertEquals(
      "$caller $wire",
      w.custody.appKeys(caller, purpose).keys.values.map { PampaBase64.encode(it) },
      keys.map { it.jsonObject["key"]!!.jsonPrimitive.content },
    )
  }

  private companion object {
    const val NOTES = "dev.pampa.pampanotes"
    /** I campi del file della persona che sono pubblici: la scheda e le firme. */
    val PUBLIC_PERSON_FIELDS = setOf("card", "sig")
  }
}
