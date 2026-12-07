package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.SharedAppearance
import dev.antigravity.fluidengine.account.chat.ChatDeliveryState
import dev.antigravity.fluidengine.account.chat.ChatFileState
import dev.antigravity.fluidengine.account.chat.SealRite
import java.security.MessageDigest
import java.util.Base64
import java.util.Random
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * **Il disco del motore finto** (M-47, punto 2): ciò che resta quando lo Store viene ucciso e ripartito. Un finto nuovo
 * costruito con lo stesso disco è lo Store riacceso. Dentro ci sono i due archivi dello Store (§ 3.2) — la coda di Mail e
 * lo stato delle persone — che si possono perdere uno alla volta, più ciò che sta fuori da tutti e due: la sessione
 * dell'account, il sì per account, gli ordini di cancellazione, e il server.
 */
class FakeChatDisk {
  internal var session: FakeSession? = null
  internal var remoteExitAt = 0L
  internal var appearance = SharedAppearance.EMPTY
  /** Il sì per account (§ 1.2): fuori dallo stato delle persone, legato all'installazione di Mail. */
  internal val grants = HashMap<String, FakeGrant>()
  /** Il numero del permesso di adesso; `null` senza sì. */
  internal var g: String? = null
  internal val wipes = ArrayList<FakeWipe>()
  internal var queue: FakeQueue? = null
  internal var people: FakePeople? = null
  internal val server = FakeServer()
  /** L'installazione di Mail che lo Store vede (`firstInstallTime`). */
  internal var mailInstall = 1L
  internal var personaSerial = 0
  /** La persona di ogni account: torna con la radice (dalla copia), anche dopo i dati dello Store cancellati. */
  internal val personas = HashMap<String, String>()
}

internal class FakeSession(val account: String, val name: String, var persona: String)

internal class FakeGrant(var state: String, var install: Long)

internal class FakeWipe(val id: String, val account: String, val at: Long)

// ── La coda di Mail ────────────────────────────────────────────────────────────────────────────────────────────

/** L'archivio della coda di Mail (§ 3.2): un nome, `seq` mai riusati, le voci, lo stato di chi suona voce per voce. */
internal class FakeQueue(val id: String, val peopleGeneration: String) {
  var nextSeq = 1L
  val items = ArrayList<FakeItem>()
  var deliveredUpTo = 0L
  /** L'identità delle buste già messe in coda (casella di chi manda + filo + id della busta), per 30 giorni. */
  val envelopeKeys = HashMap<String, Long>()
  val rings = LinkedHashMap<Long, FakeRing>()
}

internal class FakeItem(val seq: Long, val kind: String, var json: JsonObject, val notify: Boolean, val cid: String?, val createdAt: Long) {
  var delivered = false
}

internal enum class RingPhase { WAITING, FALLBACK, MAIL, MAIL_TIMEOUT }

/** Chi suona per una voce (§ 5.2): in attesa, ha suonato la riserva, tocca a Mail, fatto. Scade dopo 24 ore. */
internal class FakeRing(val seq: Long, val cid: String?, val createdAt: Long) {
  var phase = RingPhase.WAITING
  var decidedAt = 0L
  var ring: Boolean? = null
  var alerted: String? = null
  var fallbackShown = false
  val settled: Boolean get() = alerted != null
}

// ── Lo stato delle persone ─────────────────────────────────────────────────────────────────────────────────────

/** Lo stato delle persone (il file unico dello Store, § 3.2): rubrica, gruppi, impostazioni, invii, file, sigilli. */
internal class FakePeople(val generation: String) {
  val contacts = LinkedHashMap<String, FakeContact>()
  val groups = LinkedHashMap<String, FakeGroup>()
  var version = 1L
  var requests = 0
  var receipts = true
  var typing = true
  var presence = true
  val quiet = LinkedHashSet<String>()
  var mailAlerts: Boolean? = null
  /** Il registro dei `mid` presi (§ 3.1): impronta del contenuto, stato, consegne per destinatario. */
  val sends = LinkedHashMap<String, FakeSend>()
  /** La coda in uscita: una busta per destinatario, col suo `mid` accanto. */
  val outbox = ArrayList<FakeEnvelope>()
  /** Il punto del ritiro dalla casella sul server. */
  var pickupPoint = 0
  val files = LinkedHashMap<String, FakeFile>()
  /** F8.115c · Il rito di ogni conversazione: i fatti di ogni sigillo visto (di adesso e di prima) e l'ultima voce detta. */
  val rites = LinkedHashMap<String, FakeRite>()
  /** I sigilli aperti su questo telefono (la chiave sta nella custodia). */
  val sealKeys = HashSet<String>()
  /** F8.115c · I tentativi di `chat.seal.enter` dell'ultima ora per conversazione: restano dopo un riavvio (M6). */
  val sealTries = HashMap<String, ArrayList<Long>>()
  val backupStaged = HashMap<String, FakeStagedPiece>()
  /** F8.132 · Passo 6 · I QR dei gruppi dati da `chat.group.qr` e gli inviti arrivati (domande 8.1 e 8.2). */
  val groupQrs = HashSet<String>()
  val groupInvites = HashSet<String>()
}

internal class FakeContact(val pid: String, val cid: String, var name: String, val mineral: String, var verified: Boolean) {
  var how: String? = if (verified) "qr" else null
  var notice: String? = null
  var blocked = false
}

/**
 * Un gruppo del finto (§ 3.8, M-121): niente titolare, ogni amministratore fa i gesti da sé. «me» sono io, negli
 * amministratori e nel protetto; [members] sono gli altri, in ordine d'ingresso.
 */
internal class FakeGroup(val cid: String, var name: String) {
  val admins = LinkedHashSet<String>()
  val members = LinkedHashMap<String, Long>()
  /** L'amministratore protetto; `null` = la protezione è spenta (non si riaccende). */
  var protectedPid: String? = "me"
  var rev = 1L
  /** Sono stato tolto: l'uscita è da confermare fino a quest'ora (§ 3.8 punto 9). Le voci intanto stanno in [held]. */
  var removedUntil: Long? = null
  /** Fuori per sempre: uscito, tolto dopo la scadenza, o l'ingresso non valido. Il gruppo non è più in rubrica. */
  var definitive = false
  val meInside: Boolean get() = removedUntil == null && !definitive
  val held = ArrayList<FakeHeldItem>()
  /** Gli `op` di `chat.group.create`. */
  val ops = HashMap<String, String>()
  /** I miei gesti per `op`, nella coda della fila finché non partono. */
  val acts = LinkedHashMap<String, FakeGroupAct>()
  val joins = LinkedHashMap<String, Pair<String, Long>>()
  val invited = LinkedHashSet<String>()

  // ── Lo stato della gestione (`managing`) ──
  /** Da quando la gestione aspetta un amministratore (`paused`). */
  var pausedSince: Long? = null
  /** Il server mi fa gestire (§ 3.8 punto 3 bis). */
  var serverSeesMe = true
  var rotation = false
  /** Due file provate: la gestione è ferma. */
  var forked = false
  /** Lo stato è da confermare (ripresa via (B), ingresso nuovo). */
  var confirm = false
  /** I conflitti che la fila darà ai prossimi gesti (5 di fila: `refused` con `conflict`). */
  var conflicts = 0
  /** La fila non si legge più: l'esito di un gesto che aspetta non si potrà sapere. */
  var filaLost = false

  // ── F8.132 · Le aggiunte di Domanda 1 ──
  /** Da quando il gruppo è in sospeso (`managing` `waiting` con `sync`: un atto da aprire, una ripresa in corso). */
  var syncSince: Long? = null
  /** Chi deve confermare il mio ingresso (`writing` `paused` con `join`): lo Store non scrive finché non conferma. */
  var joinConfirmBy: String? = null
  /** Il gruppo è solo da leggere (`writing` `stopped` con `read_only`). */
  var readOnly = false
}

/** Una voce tenuta da parte durante un'uscita da confermare: torna con `restored`, si butta alla scadenza. */
internal class FakeHeldItem(val kind: String, val notify: Boolean, val fields: JsonObject, val at: Long?)

/** Un mio gesto: il metodo e il corpo (per riconoscere la ripetizione), il cambio, l'esito. */
internal class FakeGroupAct(val op: String, val method: String, val body: String, val change: GroupChange, val at: Long) {
  /** `pending`, `done` o `refused`. */
  var state = "pending"
  var why: String? = null
}

internal enum class SendStage { PREPARING, QUEUED }

internal enum class DeliveryPhase { PENDING, ACCEPTED, WAITING, FAILED, CANCELLED }

internal class FakeDelivery(val pid: String) {
  var phase = DeliveryPhase.PENDING
  var reason: String? = null
  var until: Long? = null
}

internal class FakeSend(val mid: String, val cid: String, val hash: String, val at: Long, val group: Boolean) {
  var stage = SendStage.PREPARING
  val deliveries = LinkedHashMap<String, FakeDelivery>()
  var emitted: ChatDeliveryState? = null
  var lost = false
  var cancelled = false
  /** Un file: il messaggio parte dopo il caricamento. */
  var fileRef: String? = null
}

internal class FakeEnvelope(val mid: String, val to: String)

internal class FakeAttempt(val id: String, val ticket: String) {
  var used = false
  var state = ChatFileState.WRITING
  var bytes: ByteArray? = null
  var commit: JsonObject? = null
}

/** Un file della Chat nello Store (§ 3.7): mandato (coi tentativi) o ricevuto (da scaricare). */
internal class FakeFile(val refKey: String, val cid: String, val from: String, val mid: String, val outgoing: Boolean) {
  var draftHash = ""
  var size = 0L
  var mime = ""
  var sha = ""
  var exp = 0L
  var state = ChatFileState.UNKNOWN
  val attempts = LinkedHashMap<String, FakeAttempt>()
  var current: String? = null
  var doneByMail = false
  var sealed: String? = null
}

/** F8.115c · Il rito di una conversazione: i sigilli visti qui e la voce mostrata a Mail ([SealRite.notices]). */
internal class FakeRite(val cid: String) {
  val seals = LinkedHashMap<String, FakeSeal>()
  var shown: SealRite.Shown? = null

  fun facts(): Map<String, SealRite.Facts> = seals.mapValues { it.value.facts }
}

/**
 * Un sigillo visto qui: i suoi fatti ([SealRite.Facts]) e i dati che servono al finto. [proof] è vuota per un sigillo
 * visto solo da un messaggio. [peerMatched]: l'altra persona ha già scritto la parola (a ogni proposta uguale i suoi
 * dispositivi rimandano il «sì» dell'ora [peerOkAt]); [okAt]: l'ora del mio «sì» (su una mia proposta, la conferma).
 * F8.115d · [claims]: i «sì» dell'altra persona arrivati senza la chiave, da controllare quando arriva (`true` se la
 * prova era vera); come le prove tenute dello Store vero, al più quattro diversi. [verifier]: questo finto ha fatto la
 * proposta e tiene la prova attesa dell'altra persona (resta dopo «Richiudi»): basta a controllare il suo «sì».
 */
internal class FakeSeal(val s: String, val cid: String, var proof: String) {
  var facts = SealRite.Facts()
  var gem = ""
  var sd = ""
  var peerMatched = false
  var peerOkAt = 0L
  var okAt = 0L

  /** F8.115d · Il mio «sì» tenuto qui è vero; falso se è la copia di quello di chi mente (si rimanda falso). */
  var okGenuine = true
  val claims = LinkedHashSet<Boolean>()
  var verifier = false
}

internal class FakeStagedPiece(val attempt: String, val ticket: String, val size: Long, val sha: String) {
  var bytes: ByteArray? = null
}

// ── Il server ──────────────────────────────────────────────────────────────────────────────────────────────────

/** Il server visto dal finto: buste consegnate, casella, file caricati, copie della Chat. Sopravvive allo Store. */
internal class FakeServer {
  var down = false
  var dailyLimitUntil = 0L
  val full = HashSet<String>()
  val gone = HashSet<String>()
  /** Da quando ognuno è `gone`: conta per i gruppi dopo un giorno («due giorni diversi», § 3.8 punto 10). */
  val goneSince = HashMap<String, Long>()
  /** Quante buste di ogni `mid` sono arrivate a ciascun destinatario. */
  val delivered = HashMap<String, HashMap<String, Int>>()
  val mailbox = ArrayList<FakeServerEnvelope>()
  val files = HashMap<String, ByteArray>()
  val snapshots = ArrayList<FakeSnapshot>()
  val commits = HashMap<String, String>()
  /** F8.115 · La chiave dei descrittori di ogni persona: come il segreto degli id, torna con la persona dopo un ripristino. */
  val sealDescriptorKeys = HashMap<String, ByteArray>()
}

internal class FakeServerEnvelope(val index: Int, val key: String, val at: Long, val kind: String, val cid: String?, val notify: Boolean, val fields: JsonObject)

internal class FakeSnapshot(val name: String, val at: Long, val base: String?, val index: JsonObject, val pieces: Map<String, ByteArray>, val shas: Map<String, String>)

// ── Gli aiuti ──────────────────────────────────────────────────────────────────────────────────────────────────

/** Id a caso ma **ripetibili**: lo stesso scenario dà gli stessi byte a ogni corsa. */
internal class FakeIds(seed: Long) {
  private val random = Random(seed)

  /** 16 byte in base64url senza riempimento, come `mid`, `queue`, `g`, `pid`, `cid`. */
  fun id16(): String = b64(ByteArray(16).also(random::nextBytes))

  fun long(): Long = random.nextLong()
}

internal fun b64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

internal fun unb64(text: String): ByteArray? = runCatching { Base64.getUrlDecoder().decode(text) }.getOrNull()

internal fun sha256(bytes: ByteArray): String = b64(MessageDigest.getInstance("SHA-256").digest(bytes))

internal fun sha256(text: String): String = sha256(text.toByteArray(Charsets.UTF_8))

/** Una richiesta storta: il finto risponde `bad_request`. */
internal class BadRequest(message: String) : Exception(message)

/** Un «no» dello Store con il suo motivo. */
internal class Refusal(val reason: String) : Exception(reason)

internal fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content
internal fun JsonObject.sReq(k: String): String = s(k) ?: throw BadRequest(k)
internal fun JsonObject.l(k: String): Long? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
internal fun JsonObject.lReq(k: String): Long = l(k) ?: throw BadRequest(k)
internal fun JsonObject.b(k: String): Boolean? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
internal fun JsonObject.o(k: String): JsonObject? = this[k] as? JsonObject
internal fun JsonObject.a(k: String): JsonArray? = this[k] as? JsonArray
internal fun JsonElement.str(): String = (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw BadRequest("testo")
internal fun JsonElement.obj(): JsonObject = this as? JsonObject ?: throw BadRequest("oggetto")
