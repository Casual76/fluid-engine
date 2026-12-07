package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import java.util.TreeMap
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * F8.132 · Passo 7 · **La ripresa in corso** (§ 3.8 punto 17 bis): torno dopo molto, e un atto ha il mio pacchetto
 * cancellato (o mancano atti, oltre i 500). Mando `ripresa` ai membri del mio ultimo stato valido e a quelli dell'atto più
 * nuovo che so aprire ([deliver]), col mio gettone di risposta (`risposta|<n>`, dal seme dell'epoca di lavoro [w] e
 * dell'appartenenza [m]); la ripeto una volta al giorno ([sentAt]). I pacchetti rifatti che arrivano stanno in [redo]
 * finché la lettura non li usa: valgono solo se la loro impronta è quella che il server tiene.
 */
internal class Resume(
  /** Il numero da cui chiedo i pacchetti: l'ultimo atto giudicato prima di quello che non si apre. */
  var since: Long,
  val n: Long,
  val w: Int,
  val m: String,
  val startedAt: Long,
  var sentAt: Long,
  /** Il primo atto con un mio pacchetto cancellato (o il primo che manca): da qui in avanti servono i pacchetti. */
  var need: Long,
  /** Mancano atti (oltre i 500): la conferma completa non può arrivare, solo quella leggera. */
  var gap: Boolean = false,
  /** I pacchetti rifatti arrivati: numero dell'atto → (posizione in `pk[]`, byte). */
  val redo: TreeMap<Long, MutableList<Pair<Int, ByteArray>>> = TreeMap(),
  /** A chi mando `ripresa` oltre ai membri del mio ultimo stato valido: dal `tk` dell'atto più nuovo che so aprire. */
  val deliver: TreeMap<String, Deliver> = TreeMap(),
) {
  /**
   * I pacchetti rifatti per l'atto [r] alla posizione [i] arrivati fin qui. F8.132b · Più d'uno per posizione (Sol M1):
   * uno sbagliato arrivato prima non tiene fuori quello giusto; vale quello con l'impronta del server.
   */
  fun packets(r: Long, i: Int): List<ByteArray> = redo[r]?.filter { it.first == i }?.map { it.second }.orEmpty()
}

/** Un destinatario di `ripresa` fuori dal mio ultimo stato valido: la sua chiave di cifratura, l'epoca e il gettone. */
internal class Deliver(val enc: ByteArray, val epoch: Int, val token: ByteArray)

/**
 * F8.132 · Passo 7 · **La base della via (B)** (punto 17 bis): l'atto [r] con l'impronta [print], firmato da [writer], preso
 * a [at] dopo un giorno senza risposte. [state] è [PENDING] (da confermare: niente gesti di gestione, `managing` con
 * `confirm`) o [LIGHT] (confermata solo da un `riscontro`: la ripresa completa ha ancora l'ultima parola, e io non mando
 * `riscontro`). [stopped]: uno `scartato` o lo `st` di un compagno mi ha fermato (`writing` `paused` con `confirm`).
 */
internal class ViaB(
  val r: Long,
  val print: ByteArray,
  val writer: String,
  val at: Long,
  var state: String,
  var stopped: Boolean = false,
  /** F8.132b · Le chiavi delle epoche che avevo prima della base: se la base si butta, restano solo queste e quelle confermate. */
  val keysBefore: Map<Int, ByteArray> = emptyMap(),
) {
  val pending: Boolean get() = state == PENDING

  companion object {
    const val PENDING = "pending"
    const val LIGHT = "light"
  }
}

/** Uno `st` da controllare (punto 13): il numero, i primi 16 byte dell'impronta (base64), la fila se c'è, l'ora. */
internal class StWant(val r: Long, val h: String, val f: String?, val at: Long)

/**
 * Una `ripresa` arrivata da [from] (appartenenza [m]): le rispondo al giro, dopo [notBefore] (un tempo a caso fino a 60
 * secondi), col suo gettone di risposta [token], chiudendo la `CDXB` per la sua chiave [enc] dell'epoca [epoch].
 */
internal class Ask(
  val from: String,
  val m: String,
  val since: Long,
  val baseR: Long?,
  val baseH: ByteArray?,
  val token: ByteArray,
  val enc: ByteArray,
  val epoch: Int,
  val notBefore: Long,
)

/**
 * Un atto che ho scartato e che so aprire, tenuto 30 giorni per `scartato` (punto 13): l'impronta, l'ora, e per ogni
 * membro del suo stato la chiave di cifratura, l'epoca e il gettone del suo `tk` (chi vive su quello stato lo raggiungo
 * solo così).
 */
internal class Dropped(val print: ByteArray, val at: Long, val to: TreeMap<String, Deliver> = TreeMap())

/** Il JSON dei campi del Passo 7 di un gruppo (dentro l'archivio dei gruppi, sotto `p7`). */
internal object GroupResumeJson {
  private fun b(x: ByteArray) = PampaBase64.encode(x)
  private fun d(x: String) = PampaBase64.decode(x)

  fun json(r: GroupRecord): JsonObject = buildJsonObject {
    r.vanished?.let { put("vanished", it) }
    put("fullRead", r.fullRead)
    put("validAt", r.validAt)
    putJsonObject("prints") { r.prints.forEach { (k, v) -> put(k.toString(), v) } }
    r.signal?.let { put("signal", it) }
    putJsonObject("rereads") { r.rereads.forEach { (k, v) -> put(k, v) } }
    putJsonObject("stWant") {
      r.stWant.forEach { (k, s) -> putJsonObject(k) { put("r", s.r); put("h", s.h); s.f?.let { put("f", it) }; put("at", s.at) } }
    }
    put("ahead", r.ahead)
    put("aheadAt", r.aheadAt)
    r.resume?.let { x ->
      putJsonObject("resume") {
        put("since", x.since); put("n", x.n); put("w", x.w); put("m", x.m); put("startedAt", x.startedAt); put("sentAt", x.sentAt)
        put("need", x.need); put("gap", x.gap)
        putJsonArray("redo") { x.redo.forEach { (rr, list) -> list.forEach { (i, bytes) -> addJsonObject { put("r", rr); put("i", i); put("p", b(bytes)) } } } }
        putJsonObject("deliver") { x.deliver.forEach { (k, v) -> putJsonObject(k) { put("enc", b(v.enc)); put("epoch", v.epoch); put("token", b(v.token)) } } }
      }
    }
    r.viaB?.let { x ->
      putJsonObject("viaB") {
        put("r", x.r); put("print", b(x.print)); put("writer", x.writer); put("at", x.at); put("state", x.state); put("stopped", x.stopped)
        putJsonObject("keysBefore") { x.keysBefore.forEach { (e, k) -> put(e.toString(), b(k)) } }
      }
    }
    r.lastGood?.let { put("lastGood", GroupJsonArchive.validJson(it)) }
    put("readOnly", r.readOnly)
    putJsonObject("dropped") {
      r.dropped.forEach { (k, v) ->
        putJsonObject(k.toString()) {
          put("print", b(v.print)); put("at", v.at)
          putJsonObject("to") { v.to.forEach { (box, x) -> putJsonObject(box) { put("enc", b(x.enc)); put("epoch", x.epoch); put("token", b(x.token)) } } }
        }
      }
    }
    putJsonArray("asks") {
      r.asks.forEach { q ->
        addJsonObject {
          put("from", q.from); put("m", q.m); put("since", q.since)
          q.baseR?.let { put("baseR", it) }; q.baseH?.let { put("baseH", b(it)) }
          put("token", b(q.token)); put("enc", b(q.enc)); put("epoch", q.epoch); put("notBefore", q.notBefore)
        }
      }
    }
    put("unopenedGiven", r.unopenedGiven)
    put("epochWant", r.epochWant)
    put("scartatoAt", r.scartatoAt)
    put("scartatoWant", r.scartatoWant)
    put("moveTried", r.moveTried)
    put("moved", r.moved)
    put("epochAt", r.epochAt)
  }

  fun read(o: JsonObject?, r: GroupRecord) {
    o ?: return
    r.vanished = o.s("vanished")
    r.fullRead = o.l("fullRead")
    r.validAt = o.l("validAt")
    o.obj("prints")?.forEach { (k, v) -> k.toLongOrNull()?.let { r.prints[it] = (v as JsonPrimitive).content } }
    r.signal = o.s("signal")
    o.obj("rereads")?.forEach { (k, v) -> r.rereads[k] = (v as JsonPrimitive).longOrNull ?: 0L }
    o.obj("stWant")?.forEach { (k, v) -> val s = v.jsonObject; r.stWant[k] = StWant(s.l("r"), s.s("h") ?: "", s.s("f"), s.l("at")) }
    r.ahead = o.l("ahead")
    r.aheadAt = o.l("aheadAt")
    r.resume = o.obj("resume")?.let { x ->
      Resume(x.l("since"), x.l("n"), x.l("w").toInt(), x.s("m") ?: "", x.l("startedAt"), x.l("sentAt"), x.l("need"), x.bool("gap")).also { res ->
        x.arr("redo").forEach { e -> val p = e.jsonObject; res.redo.getOrPut(p.l("r")) { mutableListOf() } += p.l("i").toInt() to d(p.s("p")!!) }
        x.obj("deliver")?.forEach { (k, v) -> val p = v.jsonObject; res.deliver[k] = Deliver(d(p.s("enc")!!), p.l("epoch").toInt(), d(p.s("token")!!)) }
      }
    }
    r.viaB = o.obj("viaB")?.let { x ->
      val before = TreeMap<Int, ByteArray>()
      x.obj("keysBefore")?.forEach { (e, k) -> e.toIntOrNull()?.let { before[it] = d((k as JsonPrimitive).content) } }
      ViaB(x.l("r"), d(x.s("print")!!), x.s("writer") ?: "", x.l("at"), x.s("state") ?: ViaB.PENDING, x.bool("stopped"), before)
    }
    r.lastGood = o.obj("lastGood")?.let(GroupJsonArchive::valid)
    r.readOnly = o.bool("readOnly")
    o.obj("dropped")?.forEach { (k, v) ->
      val p = v.jsonObject
      val to = TreeMap<String, Deliver>()
      p.obj("to")?.forEach { (box, x) -> val q = x.jsonObject; to[box] = Deliver(d(q.s("enc")!!), q.l("epoch").toInt(), d(q.s("token")!!)) }
      k.toLongOrNull()?.let { r.dropped[it] = Dropped(d(p.s("print")!!), p.l("at"), to) }
    }
    o.arr("asks").forEach { e ->
      val q = e.jsonObject
      r.asks += Ask(q.s("from")!!, q.s("m")!!, q.l("since"), (q["baseR"] as? JsonPrimitive)?.longOrNull, q.s("baseH")?.let(::d), d(q.s("token")!!), d(q.s("enc")!!), q.l("epoch").toInt(), q.l("notBefore"))
    }
    r.unopenedGiven = o.l("unopenedGiven")
    r.epochWant = o.l("epochWant").toInt()
    r.scartatoAt = o.l("scartatoAt")
    r.scartatoWant = o.l("scartatoWant")
    r.moveTried = o.l("moveTried")
    r.moved = o.bool("moved")
    r.epochAt = o.l("epochAt")
  }

  private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content
  private fun JsonObject.l(k: String): Long = (this[k] as? JsonPrimitive)?.longOrNull ?: 0L
  private fun JsonObject.bool(k: String): Boolean = (this[k] as? JsonPrimitive)?.booleanOrNull == true
  private fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
  private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray) ?: emptyList()
}
