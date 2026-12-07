package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealKdf
import dev.antigravity.fluidengine.account.crypto.SealDerivations
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertTrue

/**
 * F8.115b · Il banco del rito della parola: un dispositivo col suo Store dei sigilli ([SealSide]) e due persone amiche
 * ([SealPair]). Le buste si possono ritirare senza passarle al rito ([SealSide.pickupRaw]) e passare dopo, in un altro
 * ordine o mai ([SealSide.feed]): così si provano le buste in ritardo, in disordine e perse **su un dispositivo solo**.
 */
internal class SealSide(val dev: BenchDevice, derivations: SealDerivations = SealDerivations(), profile: SealKdf = SealKdf.LIGHT) {
  val notices = ArrayList<PeopleChatSeals.SealNotice>()
  val seals = PeopleChatSeals(dev.client, File(dev.dir, PeopleChatSeals.FILE_NAME), dev.vault, derivations, { profile }, { dev.person.server.now }) { notices += it }
  val ids = PeopleChatIds(dev.client)
  val client get() = dev.client

  /** Ritira e passa al rito ogni busta, come farà il gestore della Chat (M-20). */
  suspend fun pickup(): List<PeopleEvent> = dev.client.pickup().also { feed(it) }

  /** Ritira senza passare al rito: le buste si passano dopo con [feed], o si perdono. */
  suspend fun pickupRaw(): List<PeopleEvent> = dev.client.pickup()

  suspend fun feed(events: List<PeopleEvent>) {
    for (e in events) seals.receive(e)
  }

  suspend fun feed(vararg events: PeopleEvent) = feed(events.toList())

  fun cidOf(other: BenchPerson) = ids.directCid(dev.client.contact(other.code)!!.card.root)
  fun pidOf(other: BenchPerson) = ids.pid(dev.client.contact(other.code)!!.card.root)
  fun events() = notices.map { it.event }

  suspend fun call(method: String, build: JsonObjectBuilder.() -> Unit) = seals.handle(method, buildJsonObject(build))

  /** `chat.seal.begin` che deve riuscire: rende il nome del sigillo. */
  suspend fun begin(cid: String, word: String): String {
    val r = call(ChatWire.SEAL_BEGIN) { put("cid", cid); put("word", word) }
    assertTrue(r.toString(), r.ok())
    return r.text("s")
  }

  suspend fun enter(cid: String, s: String, word: String, sd: String? = null) = call(ChatWire.SEAL_ENTER) {
    put("cid", cid)
    put("s", s)
    put("word", word)
    sd?.let { put("sd", it) }
  }

  suspend fun open(cid: String, s: String, vararg items: JsonObject) = call(ChatWire.SEAL_OPEN) {
    put("cid", cid)
    put("s", s)
    put("items", JsonArray(items.toList()))
  }

  suspend fun forget(cid: String) = call(ChatWire.SEAL_FORGET) { put("cid", cid) }

  suspend fun remove(cid: String) = call(ChatWire.SEAL_REMOVE) { put("cid", cid) }
}

/** Alessio ([alessioDevices] dispositivi) e Marco ([marcoDevices]), amici, col rito acceso e i loro Store dei sigilli. */
internal class SealPair(alessioDevices: Int = 2, marcoDevices: Int = 1) {
  val server = FakePeopleServer()
  val alessio = BenchPerson(server, "Alessio", deviceCount = alessioDevices, config = SEALS_ON)
  val marco = BenchPerson(server, "Marco", deviceCount = marcoDevices, config = SEALS_ON)

  init {
    befriendForSeals(alessio, marco)
    runBlocking {
      for (d in alessio.devices.drop(1)) d.client.pickup()
      for (d in marco.devices.drop(1)) d.client.pickup()
    }
  }

  val a = SealSide(alessio.first)
  val tablet = if (alessioDevices > 1) SealSide(alessio.device(1)) else null
  val m = SealSide(marco.first)
  val mTablet = if (marcoDevices > 1) SealSide(marco.device(1)) else null
  val cidA = a.cidOf(marco)
  val cidM = m.cidOf(alessio)

  /** Tutto il rito: Alessio propone, Marco scrive la stessa parola, Alessio riceve il sì. Rende il nome e la gemma. */
  fun rite(word: String = SEAL_WORD): Pair<String, String> = runBlocking {
    val start = a.call(ChatWire.SEAL_BEGIN) { put("cid", cidA); put("word", word) }
    m.pickup()
    server.now += 3_000
    val enter = m.enter(cidM, start.text("s"), word)
    assertTrue(enter.toString(), enter.match() == true)
    a.pickup()
    start.text("s") to start.text("gem")
  }

  /** Quante buste di [box] ci sono nella casella [to]. */
  fun from(box: String, to: String) = server.mailboxes[to]!!.envelopes.count { it.from == box }

  /** Le buste di [box] nella casella [to] si perdono, per tutti i dispositivi. */
  fun lose(box: String, to: String) = server.mailboxes[to]!!.envelopes.removeIf { it.from == box }
}

internal val SEALS_ON = PeopleConfig(chatSeals = true)
internal const val SEAL_WORD = "Nuvola arancione, sempre"
internal const val SEAL_AT = 1_764_900_000_000L
internal const val DAY_MS = 24 * 3_600_000L

internal fun befriendForSeals(a: BenchPerson, b: BenchPerson) = runBlocking {
  a.client.request(a.client.lookup(b.code), "Ciao ${b.name}!")
  b.client.accept(b.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
  a.client.pickup()
  b.client.pickup()
  a.client.pickup()
}

internal fun JsonObject.text(k: String) = this[k]!!.jsonPrimitive.content
internal fun JsonObject.ok() = this["ok"]?.jsonPrimitive?.booleanOrNull == true
internal fun JsonObject.reason() = this["reason"]?.jsonPrimitive?.content
internal fun JsonObject.match() = this["match"]?.jsonPrimitive?.booleanOrNull

internal fun sealRef(cid: String, from: String, mid: String) = buildJsonObject { put("cid", cid); put("from", from); put("mid", mid) }
internal fun sealItem(ref: JsonObject, blob: String) = buildJsonObject { put("ref", ref); put("blob", blob) }

/** Il tipo del rito di una busta (dell'altro o la copia di una mia), o `null`. */
internal fun PeopleEvent.rite(): String? = when (this) {
  is PeopleEvent.Message -> ChatTypes.typeOf(payload)
  is PeopleEvent.MyCopy -> ChatTypes.typeOf(payload)
  else -> null
}?.takeIf { it in ChatTypes.SEAL_TYPES }

/** Il nome del sigillo di una busta del rito, o `null`. */
internal fun PeopleEvent.sealName(): String? = when (this) {
  is PeopleEvent.Message -> payload["s"]
  is PeopleEvent.MyCopy -> payload["s"]
  else -> null
}?.let { (it as? JsonPrimitive)?.content }
