package dev.antigravity.fluidengine.account.host

import android.app.Application
import android.content.pm.PackageInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.SealRite
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaChatIds
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealKdf
import dev.antigravity.fluidengine.account.host.custody.AppKeyPurpose
import dev.antigravity.fluidengine.account.host.custody.KeyCustody
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleConfig
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.PersonKeyRole
import dev.antigravity.fluidengine.people.PersonVault
import dev.antigravity.fluidengine.people.PersonaStore
import dev.antigravity.fluidengine.people.chat.ChatSignIn
import dev.antigravity.fluidengine.people.chat.PeopleChatArchive
import dev.antigravity.fluidengine.people.chat.PeopleChatGrants
import dev.antigravity.fluidengine.people.chat.PeopleChatHost
import dev.antigravity.fluidengine.people.chat.PeopleChatMethods
import dev.antigravity.fluidengine.people.chat.PeopleChatPoint
import dev.antigravity.fluidengine.people.chat.PeopleChatProbe
import dev.antigravity.fluidengine.people.chat.PeopleChatOptions
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.groups.GroupArchive
import dev.antigravity.fluidengine.people.groups.PeopleGroups
import dev.antigravity.fluidengine.people.store.AndroidAppNotifier
import dev.antigravity.fluidengine.people.store.PeopleBell
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
import dev.antigravity.fluidengine.people.store.PeopleDispatcher
import dev.antigravity.fluidengine.people.store.PeopleProviderMethods
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.GroupMara
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.io.FileNotFoundException
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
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
 * F8.126 (M-20) · Rifatta col **gestore vero della Chat** acceso ([PeopleChatMethods]), col sì dato a Mail e una voce in
 * coda: Mail bussa a ogni metodo `chat.*` anche col suo `g` giusto, e le altre app con lo stesso `g` (che per loro è un
 * segreto: è il permesso di Mail).
 *
 * F8.115 · M-41 · Rifatta coi sigilli: la mamma e Alessio hanno un sigillo attivo e un messaggio sigillato. Il gestore
 * vero controlla anche il permesso del rito e Mail bussa con la parola giusta. Fra i segreti entrano le chiavi dei
 * sigilli, la chiave dei descrittori, la parola e la sua `K`, e ciò che Mail riceve solo chiuso nel descrittore.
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

  private class World(
    val store: M18Store,
    val custody: KeyCustody,
    val code: RecoveryCode,
    val me: PeopleClient,
    val vault: RecordingVault,
    val chat: PeopleChatMethods,
    /** Il `g` di Mail e la sua coda, da `chat.hello`. */
    val g: String,
    val queue: String,
    /** F8.126 · La conversazione con Alessio, e il `mid` dell'invio che Mail fa da una porta. */
    val cid: String,
    val mid: String,
    val alessio: PeopleClient,
    /** F8.126 · Alessio come lo vede Mail (`pid`), e il `mid` del suo messaggio arrivato, che Mail segna letto. */
    val pid: String,
    val received: String,
    /** F8.115d · Il sigillo con Alessio come lo vede Mail; [seals] e [sealsFile]: il rito della mamma e il suo file. */
    val seal: SealSeen,
    var seals: PeopleChatSeals,
    val sealsFile: File,
    /** F8.132b · Il motore dei gruppi di «Mamma», col suo archivio (chiavi d'epoca, gettoni, inviti). */
    val groups: PeopleGroups,
    /** Uno Store dei sigilli nuovo sullo stesso file (un riavvio, o il file rimesso com'era). */
    val reopen: () -> PeopleChatSeals,
  )

  /** Il sigillo della mamma con Alessio, come lo vede Mail: la conversazione, il nome, il descrittore, un messaggio chiuso. */
  private class SealSeen(val cid: String, val s: String, val sd: String, val ref: JsonObject, val blob: String)

  /** Lo Store visto dal gestore della Chat: l'account si scrive dopo l'ingresso. */
  private class ChatHost(private val me: PeopleClient) : PeopleChatHost {
    @Volatile var who: ChatSignIn? = null
    override fun signedIn() = who
    override fun people() = me
    override fun installedAt(packageName: String) = 1L
  }

  private fun person(server: FakePeopleServer, name: String, vault: PersonVault = MemoryPersonVault()): PeopleClient {
    val dir = tmp.newFolder()
    val device = server.newAccount().devices[0]
    val persona = PersonaStore(dir, vault, clock = { server.now })
    persona.create(name)
    return PeopleClient(persona, PeopleStateStore(File(dir, "persone.bin"), vault), PeopleApi(device.http, device.auth), PeopleConfig(chatSeals = true), clock = { server.now })
      .also { runBlocking { it.publish() } }
  }

  /** Lo Store di «Mamma»: account, cifratura, persona con due contatti di cui uno nuovo, un gruppo e cose arrivate. */
  private suspend fun world(probe: PeopleChatProbe = PeopleChatProbe.None): World {
    val server = FakePeopleServer()
    val vault = RecordingVault()
    val alessioVault = MemoryPersonVault()
    val alessio = person(server, "Alessio", alessioVault)
    val mamma = person(server, "Mamma", vault)
    alessio.request(alessio.lookup(mamma.identity().code), "ciao mamma")
    mamma.accept(mamma.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
    alessio.pickup()
    mamma.pickup()
    // F8.132 · Il gruppo vero (M-26): la fila, l'invito a un contatto, l'ingresso approvato da solo.
    val mammaGroups = PeopleGroups(mamma, GroupArchive(null, null), clock = { server.now })
    val alessioGroups = PeopleGroups(alessio, GroupArchive(null, null), clock = { server.now })
    val group = mammaGroups.create("Famiglia")
    mammaGroups.inviteContact(group, alessio.identity().code)
    alessio.pickup()
    alessioGroups.receive()
    alessioGroups.acceptInvite(group)
    mamma.pickup()
    mammaGroups.sync()
    alessio.pickup()
    alessioGroups.sync()
    // M-41: la mamma sigilla la conversazione con Alessio, lui scrive la stessa parola e le manda un messaggio sigillato.
    val tick = AtomicLong(server.now)
    val clock = { tick.addAndGet(3_000) }
    val mammaFile = File(tmp.newFolder(), PeopleChatSeals.FILE_NAME)
    val mammaSeals = PeopleChatSeals(mamma, mammaFile, vault, profile = { SealKdf.LIGHT }, clock = clock)
    val alessioSeals = PeopleChatSeals(alessio, File(tmp.newFolder(), PeopleChatSeals.FILE_NAME), alessioVault, profile = { SealKdf.LIGHT }, clock = clock)
    val alessioRoot = mamma.contact(alessio.identity().code)!!.card.root
    val cid = PeopleChatIds(mamma).directCid(alessioRoot)
    val s = mammaSeals.handle(ChatWire.SEAL_BEGIN, buildJsonObject { put("cid", cid); put("word", SEAL_WORD) })["s"]!!.jsonPrimitive.content
    for (e in alessio.pickup()) alessioSeals.receive(e)
    val toMamma = PeopleChatIds(alessio).directCid(alessio.contact(mamma.identity().code)!!.card.root)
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

    val chatHost = ChatHost(mamma)
    val chatDir = tmp.newFolder()
    val chat = PeopleChatMethods(
      chatHost, PeopleChatGrants(File(chatDir, "chat-permessi.json")), PeopleChatArchive(File(chatDir, "chat"), vault),
      PeopleChatOptions(groups = true, seals = true), probe,
    )
    // F8.126b · Come lo Store vero: il gestore si collega al cliente delle persone (esiti, guardiano della coda, avviso `people`).
    chat.attach(mamma)
    chat.attachGroups(mamma, mammaGroups)
    chat.attachSeals(mamma, mammaSeals)
    val store = M18Store(tmp.root, chat = chat, people = PeopleProviderMethods(mamma)).also { this.store = it }
    store.signIn()
    chatHost.who = ChatSignIn(store.fake.accountId, "ingresso-1")
    val code = RecoveryCode.generate()
    val custody = store.custody.startEncryption(code)
    // Il sì a Mail, e una voce nella sua coda.
    assertTrue(chat.grant(MAIL))
    chat.recordGap(listOf("no_key"))
    val dispatcher = PeopleDispatcher(mamma, AndroidAppNotifier(context), clock = { server.now }, chat = chat.sink(mamma))
    alessioSeals.handle(ChatWire.SEAL_ENTER, buildJsonObject { put("cid", toMamma); put("s", s); put("word", SEAL_WORD) })
    val mid = ChatTypes.newMid()
    alessio.sendMessage(mamma.identity().code, alessioSeals.sealOutgoing(toMamma, ChatTypes.messaggio(mid, server.now, SEALED_TEXT)))
    val incoming = mamma.pickup()
    dispatcher.dispatch(incoming)
    val sealed = incoming.filterIsInstance<PeopleEvent.Message>()
      .single { ChatTypes.typeOf(it.payload) == ChatTypes.SIGILLATO }.payload
    assertEquals(PeopleChatSeals.ACTIVE, mammaSeals.stateOf(cid))
    val ref = buildJsonObject { put("cid", cid); put("from", PeopleChatIds(mamma).pid(alessioRoot)); put("mid", mid) }
    val seal = SealSeen(cid, s, mammaSeals.descriptorOf(cid)!!, ref, sealed["c"]!!.jsonPrimitive.content)
    // F8.126 · Un messaggio vero di Alessio, ritirato e messo nella coda di Mail dal gestore: la copia ripulita.
    val received = ChatTypes.newMid()
    alessio.sendMessage(mamma.identity().code, ChatTypes.messaggio(received, server.now, "ci sei stasera?"))
    dispatcher.dispatch(mamma.pickup())
    // Uno spazio condiviso con la sua chiave, come lo tiene lo stato (dopo l'ultimo ritiro, che rilegge lo stato).
    mamma.state.spaces["lista"] = buildJsonObject { put("key", PampaBase64.encode(ByteArray(32) { (it * 7 + 3).toByte() })) }
    val root = requireNotNull(mamma.contact(alessio.identity().code)).card.root
    val hello = store.call(MAIL, "chat.hello", buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })
    val g = (hello["grant"] as JsonObject).text("g")!!
    val queue = (hello["queue"] as JsonObject).text("id")!!
    return World(
      store, custody, code, mamma, vault, chat, g, queue, cid, ChatTypes.newMid(), alessio, PeopleChatIds(mamma).pid(root), received,
      seal, mammaSeals, mammaFile, mammaGroups,
    ) { PeopleChatSeals(mamma, mammaFile, vault, profile = { SealKdf.LIGHT }, clock = clock) }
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
    // F8.132b · L'archivio dei gruppi veri (M-26), a parte dallo stato delle persone.
    for ((name, value) in GroupMara.secrets(w.groups)) bytes(name, value)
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
    // F8.126: il permesso della Chat di Mail è solo di Mail.
    if (caller != MAIL) token("g della Chat di Mail", w.g)
    // M-41: le chiavi dei sigilli (dal file dei sigilli, com'è passato dalla cassaforte), la chiave dei descrittori, la
    // parola e la sua chiave K, e ciò che Mail riceve solo chiuso nel descrittore: il sale e le prove.
    for ((_, plain) in w.vault.plain) {
      // F8.115b · Il file tiene le conversazioni (`convs`, coi sigilli di ciascuna), le chiavi e la coda delle buste.
      val file = runCatching { Json.parseToJsonElement(plain.decodeToString()).jsonObject }.getOrNull()?.takeIf { "convs" in it && "keys" in it } ?: continue
      for (k in file["keys"]!!.jsonArray) bytes("chiave di un sigillo", PampaBase64.decode(k.jsonObject["key"]!!.jsonPrimitive.content))
      for (r in file["convs"]!!.jsonArray.flatMap { it.jsonObject["seals"]!!.jsonArray }.map { it.jsonObject }) {
        val salt = PampaBase64.decode(r["salt"]!!.jsonPrimitive.content)
        bytes("sale del sigillo", salt)
        bytes("chiave della parola (K)", PampaSeals.stretch(SEAL_WORD, salt, SealKdf.LIGHT))
        for (p in r["proofs"]!!.jsonArray) bytes("prova del sigillo", PampaBase64.decode(p.jsonObject["chk"]!!.jsonPrimitive.content))
      }
    }
    bytes("chiave dei descrittori", PeopleChatIds(w.me).serviceKey(PampaChatIds.SEAL_DESCRIPTOR))
    token("parola del sigillo", SEAL_WORD)
    token("parola del sigillo, ripulita", PampaSeals.cleanWord(SEAL_WORD))
    // M-27: la chiave della copia della Chat. M-25: le chiavi dei file. Si aggiungono qui, e questa prova si riesegue.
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

  /**
   * Come si bussa ai metodi della Chat: vuoti e con un `g` qualunque; quelli del sigillo anche come li chiama Mail, con
   * la parola giusta e con una sbagliata, il descrittore, un messaggio sigillato al suo posto e spostato.
   */
  private fun chatKnocks(w: World, method: String): List<JsonObject?> {
    val usual = listOf<JsonObject?>(null, buildJsonObject { put("g", "x") })
    val seal = w.seal
    fun req(vararg p: Pair<String, String>) = buildJsonObject { put("g", w.g); put("cid", seal.cid); for ((k, v) in p) put(k, v) }
    fun open(ref: JsonObject) = buildJsonObject {
      put("g", w.g); put("cid", seal.cid); put("s", seal.s)
      putJsonArray("items") { add(buildJsonObject { put("ref", ref); put("blob", seal.blob) }) }
    }
    return usual + when (method) {
      ChatWire.SEAL_BEGIN -> listOf(req("word" to SEAL_WORD), req("word" to SEAL_WORD, "cid" to PampaBase64.encode(ByteArray(16))))
      ChatWire.SEAL_ENTER -> listOf(req("s" to seal.s, "word" to SEAL_WORD), req("s" to seal.s, "word" to SEAL_WORD, "sd" to seal.sd), req("s" to seal.s, "word" to "un'altra parola qualunque"))
      ChatWire.SEAL_OPEN -> listOf(open(seal.ref), open(JsonObject(seal.ref + ("from" to JsonPrimitive("me")))))
      ChatWire.SEAL_FORGET, ChatWire.SEAL_REMOVE -> listOf(req())
      else -> emptyList()
    }
  }

  /**
   * F8.126 · Come si bussa ai metodi `chat.*` col `g` giusto di Mail (le altre app lo provano uguale). Chi aggiunge un
   * metodo al gestore scrive qui la sua richiesta.
   */
  @Test fun realHandlerChecksTheSealGrantAndDetaches() = runBlocking {
    val w = world()
    val request = buildJsonObject { put("cid", w.cid) }
    val g = buildJsonObject { put("g", w.g) }
    val before = w.store.call(MAIL, ChatWire.CONTACTS, g)["groups"] as JsonArray
    assertEquals(1, before.size)
    assertEquals("stale_grant", w.chat.handle(MAIL, ChatWire.SEAL_FORGET, JsonObject(request + ("g" to JsonPrimitive("stale"))))["reason"]?.jsonPrimitive?.content)
    val wipe = buildJsonObject { put("id", "ordine") }
    assertEquals("true", w.store.call(MAIL, ChatWire.WIPE_DONE, wipe).text("ok"))
    assertEquals("not_allowed", w.store.call(NOTES, ChatWire.WIPE_DONE, wipe).text("reason"))
    w.chat.detach(w.me)
    assertNull(w.me.chatDeliveries)
    assertNull(w.me.chatGuard)
    assertNull(w.me.peopleChanged)
    assertEquals(JsonArray(emptyList()), w.store.call(MAIL, ChatWire.CONTACTS, g)["groups"])
    assertEquals("unavailable", w.chat.handle(MAIL, ChatWire.SEAL_FORGET, JsonObject(request + ("g" to JsonPrimitive(w.g))))["reason"]?.jsonPrimitive?.content)
  }

  @Test fun revokedGrantCannotForgetAnOpenSealAtTheExitPoint() = runBlocking {
    var revoke: () -> Unit = {}
    val w = world(PeopleChatProbe { method, point ->
      if (method == ChatWire.SEAL_FORGET && point == PeopleChatPoint.BEFORE_EXIT) revoke()
    })
    revoke = { w.chat.revoke(MAIL) }
    val reply = w.store.call(MAIL, ChatWire.SEAL_FORGET, buildJsonObject { put("g", w.g); put("cid", w.cid) })
    assertEquals("stale_grant", reply.text("reason"))
    assertTrue(w.seals.isOpenHere(w.cid, w.seal.s))
  }

  @Test fun directSendRequiresTheWordAndWaitsForANewProposal() = runBlocking {
    val w = world()
    val base = buildJsonObject { put("g", w.g); put("cid", w.cid) }
    val send = JsonObject(base + buildJsonObject {
      put("mid", w.mid)
      putJsonObject("body") { put("text", "ci sei?") }
    })
    assertEquals("true", w.store.call(MAIL, ChatWire.SEAL_FORGET, base).text("ok"))
    assertEquals("needs_word", w.store.call(MAIL, ChatWire.SEND, send).text("reason"))
    assertEquals("true", w.store.call(MAIL, ChatWire.SEAL_REMOVE, base).text("ok"))
    val begin = JsonObject(base + ("word" to JsonPrimitive(SEAL_WORD)))
    assertEquals("true", w.store.call(MAIL, ChatWire.SEAL_BEGIN, begin).text("ok"))
    assertEquals("not_ready", w.store.call(MAIL, ChatWire.SEND, send).text("reason"))
    w.me.flush()
    assertTrue(w.alessio.pickup().filterIsInstance<PeopleEvent.Message>().none { ChatTypes.midOf(it.payload) == w.mid })
  }

  @Test fun missingProposalIsArchivedAsWaiting() = runBlocking {
    val w = world()
    val base = buildJsonObject { put("g", w.g); put("cid", w.cid) }
    assertEquals("true", w.store.call(MAIL, ChatWire.SEAL_REMOVE, base).text("ok"))
    val s = ChatTypes.newMid()
    val mid = ChatTypes.newMid()
    val cipher = PampaSeals.closeContent(PampaCrypto.random(32), s, w.alessio.identity().mailbox, mid, ByteArray(1))
    w.alessio.sendMessage(w.me.identity().code, ChatTypes.sigillato(mid, System.currentTimeMillis(), s, "testo", cipher))
    val dispatcher = PeopleDispatcher(w.me, AndroidAppNotifier(context), chat = w.chat.sink(w.me))
    dispatcher.dispatch(w.me.pickup())

    val first = w.store.call(MAIL, ChatWire.PULL, base)["items"]!!.jsonArray.map { it.jsonObject }
    val waiting = first.single { it.text("kind") == "seal" && it.text("event") == "waiting" }
    assertEquals(w.cid, waiting.text("cid"))
    assertEquals(s, waiting.text("s"))
    assertNull(waiting["sd"])
    assertTrue(first.any { it.text("mid") == mid })
  }

  private fun chatDoors(w: World): Map<String, List<JsonObject>> {
    fun withG(vararg p: Pair<String, JsonElement>) = buildJsonObject {
      put("g", w.g)
      for ((k, v) in p) put(k, v)
    }
    val queue = JsonPrimitive(w.queue)
    return mapOf(
      "chat.hello" to listOf(buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } }),
      "chat.settings" to listOf(withG(), withG("typing" to JsonPrimitive(false)), withG("mailAlerts" to JsonPrimitive("on"))),
      "chat.contacts" to listOf(withG(), withG("since" to JsonPrimitive(0))),
      "chat.pull" to listOf(withG("max" to JsonPrimitive(100))),
      "chat.ack" to listOf(withG("queue" to queue, "upTo" to JsonPrimitive(0))),
      "chat.alert" to listOf(withG("queue" to queue, "results" to JsonArray(emptyList()))),
      "chat.attach" to listOf(withG("lease" to JsonPrimitive(30))),
      "chat.detach" to listOf(withG()),
      "chat.send" to listOf(
        withG(),
        withG("cid" to JsonPrimitive(w.cid), "mid" to JsonPrimitive(w.mid), "body" to buildJsonObject { put("text", "a che ora?") }),
      ),
      "chat.read" to listOf(
        withG(),
        withG(
          "cid" to JsonPrimitive(w.cid),
          "refs" to buildJsonArray {
            addJsonObject { put("cid", w.cid); put("from", w.pid); put("mid", w.received) }
            addJsonObject { put("cid", w.cid); put("from", "me"); put("mid", w.mid) }
          },
        ),
      ),
      ChatWire.CHAT_WIPE_DONE to listOf(buildJsonObject { put("id", "ordine") }),
      ChatWire.WIPE_DONE to listOf(buildJsonObject { put("id", "ordine") }),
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
    // Le risposte del sigillo, per la controprova: a Mail il rito risponde davvero, e agli altri no.
    val sealSeen = mapOf(ChatWire.SEAL_ENTER to ArrayList<String>(), ChatWire.SEAL_OPEN to ArrayList())
    for (caller in everyApp) {
      val secrets = secretsFor(w, caller)
      // La prova non è cieca per distrazione: tutte le famiglie di segreti ci sono.
      for (family in listOf(
        "chiave dei dati", "codice di recupero", "K_com(rubrica)", "K_com(persona)", "radice della persona", "persona, works.enc",
        "persona, works.sign", "chiave della conversazione", "chiave del gruppo", "gettone mio di un contatto", "gettone di un membro",
        "gettone di una richiesta", "segreto del QR", "chiave dello spazio", "sale degli id delle app",
        "chiave di un sigillo", "chiave dei descrittori", "parola del sigillo", "chiave della parola (K)", "sale del sigillo",
        "prova del sigillo",
      )) assertTrue(family, secrets.names.any { it.startsWith(family) })

      val knocks = doors(w, caller)
      assertEquals("una porta nuova del protocollo: scrivi qui come si bussa", methods, knocks.keys)
      val chatDoors = chatDoors(w)
      val all = knocks + (EVERY_CHAT_CALL + ChatWire.WIPE_DONE).associateWith { chatKnocks(w, it) + chatDoors[it].orEmpty() }
      val uid = w.store.uidOf(caller)
      for ((method, requests) in all) for (request in requests) {
        val answer = w.store.rawCall(uid, method, request)
        answers++
        if (method in sealSeen.keys && request?.get("cid") != null) sealSeen.getValue(method) += "$caller $answer"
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
    // Il rito vero ha risposto a Mail: la parola giusta combacia e il messaggio sigillato si apre (senza chiavi).
    assertTrue(sealSeen.getValue(ChatWire.SEAL_ENTER).toString(), sealSeen.getValue(ChatWire.SEAL_ENTER).any { it.startsWith("$MAIL ") && "\"match\":true" in it })
    assertTrue(sealSeen.getValue(ChatWire.SEAL_OPEN).toString(), sealSeen.getValue(ChatWire.SEAL_OPEN).any { it.startsWith("$MAIL ") && SEALED_TEXT in it })
    assertTrue(sealSeen.values.flatten().filterNot { it.startsWith("$MAIL ") }.none { "\"ok\":true" in it })

    // F8.126 · La prova non è cieca: il gestore vero ha risposto a Mail, col suo g, la rubrica e la coda.
    val contacts = w.store.call(MAIL, "chat.contacts", buildJsonObject { put("g", w.g) })
    assertEquals(contacts.toString(), "true", contacts.text("ok"))
    assertEquals(w.g, contacts.text("g"))
    assertEquals(1, (contacts["people"] as JsonArray).size)
    val pull = w.store.call(MAIL, "chat.pull", buildJsonObject { put("g", w.g) })
    val items = (pull["items"] as JsonArray).map { it.jsonObject }
    val sealed = items.single { (it["body"] as? JsonObject)?.text("t") == ChatWire.Body.SEALED }
    assertEquals(w.seal.blob, (sealed["body"] as JsonObject).text("c"))
    assertTrue(items.any { it.text("kind") == "seal" && it.text("event") == "active" })
    assertTrue(items.any { it.text("mid") == w.received && it.text("unsealed") == "true" })
    // F8.126b · Col gestore collegato (`attach`), se l'invio di Mail è già partito c'è anche il suo esito.
    for (st in items.filter { it.text("kind") == "status" }) assertEquals(listOf(w.mid, "sent"), listOf(st.text("mid"), st.text("state")))
    // L'invio di Mail può essere già partito (le porte `share.*` delle altre app fanno girare la coda in uscita).
    w.me.flush()
    val atAlessio = w.alessio.pickup().filterIsInstance<PeopleEvent.Message>().map { it.payload }
    val sent = atAlessio.single { ChatTypes.midOf(it) == w.mid }
    assertEquals(ChatTypes.SIGILLATO, ChatTypes.typeOf(sent))
    assertNull(sent["text"])
    val receipts = atAlessio.filter { ChatTypes.typeOf(it) == ChatTypes.LETTA }.map { p -> (p["ids"] as JsonArray).map { it.jsonPrimitive.content } }
    assertEquals("la lettura di Mail arriva ad Alessio, una volta sola, col solo mid suo", listOf(listOf(w.received)), receipts)
    assertEquals("not_allowed", w.store.call(NOTES, "chat.contacts", buildJsonObject { put("g", w.g) }).text("reason"))

    // La controprova: il cercatore una chiave la vede. A Mail arriva solo quella del suo backup, che non è della Chat.
    val mine = w.store.rawCall(w.store.uidOf(MAIL), AccountProtocol.METHOD_APP_KEY, buildJsonObject { put("purpose", "backup") })
    val own = Secrets().apply { bytes("backup di Mail", w.custody.appKeys(MAIL, AppKeyPurpose.BACKUP).keys.getValue(1)) }
    assertEquals(listOf("backup di Mail"), own.foundIn(mine))
  }

  /**
   * F8.115d (punto 5) · Un ripristino vero, da Mail attraverso il provider: lo Store conosce il sigillo ancora attivo
   * (il suo file è di prima del «Togli» fatto altrove) e Mail gli dà il descrittore della sua ultima voce, `removed`.
   * Con la parola giusta il fatto entra: il sigillo è tolto anche qui, e i messaggi partono in chiaro.
   */
  @Test
  fun `punto 5 - il descrittore tolto dato da Mail porta il via su un sigillo noto`() = runBlocking {
    val w = world()
    val mail = w.store.uidOf(MAIL)
    fun req(vararg p: Pair<String, String>) = buildJsonObject { put("g", w.g); put("cid", w.seal.cid); for ((k, v) in p) put(k, v) }
    val before = w.sealsFile.readBytes()
    assertTrue(w.store.rawCall(mail, ChatWire.SEAL_REMOVE, req()).contains("\"ok\":true"))
    val removed = checkNotNull(w.seals.descriptorOf(w.seal.cid))
    assertEquals(SealRite.REMOVED, w.seals.stateOf(w.seal.cid))
    // Un altro telefono della mamma, che del «Togli» non sa niente: il file di prima.
    w.sealsFile.writeBytes(before)
    w.seals = w.reopen()
    w.chat.attachSeals(w.me, w.seals)
    assertEquals(PeopleChatSeals.ACTIVE, w.seals.stateOf(w.seal.cid))
    val answer = w.store.rawCall(mail, ChatWire.SEAL_ENTER, req("s" to w.seal.s, "word" to SEAL_WORD, "sd" to removed))
    assertTrue(answer, answer.contains("\"match\":true"))
    assertEquals(SealRite.REMOVED, w.seals.stateOf(w.seal.cid))
    assertEquals(PeopleChatSeals.SendCheck.Open, w.seals.sendCheck(w.seal.cid))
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
    const val SEAL_WORD = "Nuvola arancione sempre"
    const val SEALED_TEXT = "solo per la mamma"
  }
}
