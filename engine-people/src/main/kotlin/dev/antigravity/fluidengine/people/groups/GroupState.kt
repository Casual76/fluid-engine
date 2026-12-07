package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.GroupSigned
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.crypto.WorkPublic
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** F8.132 · M-26 · I tetti dei gruppi veri (§ 3.8 punti 5 e 17). */
object GroupLimits {
  const val MEMBERS = 100
  /** Il protetto compreso. */
  const val ADMINS = 10
  /** Le impronte delle chiavi d'epoca già usate che lo stato tiene (`ku`). */
  const val KEYS_USED = 256
  const val STATE_MAX_BYTES = 128 * 1024
  const val ACT_MAX_BYTES = 256 * 1024
  /** Id del gruppo, fila, appartenenza `m`, `op`, `n` della creazione: 16 byte. */
  const val ID_BYTES = 16
  /** `seal.n`: 8 byte. */
  const val SEAL_N_BYTES = 8
  /** Le file candidate di uno spostamento: `i` da 1 a 10. */
  const val MOVES = 10
}

/** I gesti di `ops` (§ 3.8 punto 2): un elenco chiuso. */
object GroupGestures {
  const val ENTRA = "entra"
  const val TOGLI = "togli"
  const val ESCE = "esce"
  const val NOMINA = "nomina"
  const val RUOLO_VIA = "ruolo-via"
  const val PROTEZIONE = "protezione"
  const val NOME = "nome"
  const val CHIAVI = "chiavi"
  const val CHIAVI_MEMBRO = "chiavi-membro"
  const val GETTONE = "gettone"
  const val RIALLINEA = "riallinea"
  const val SPOSTA = "sposta"

  val ALL: Set<String> = setOf(ENTRA, TOGLI, ESCE, NOMINA, RUOLO_VIA, PROTEZIONE, NOME, CHIAVI, CHIAVI_MEMBRO, GETTONE, RIALLINEA, SPOSTA)
}

/**
 * Un membro dello stato (§ 3.8 punto 2): come il membro di M-44 (casella, codice, radice, chiavi di lavoro con `sig`,
 * nome) **senza il gettone**, più il seme del minerale, l'ordine d'ingresso [n] e l'appartenenza [m] (16 byte a caso,
 * nuovi a ogni ingresso). Le chiavi si controllano con `GroupMemberKeys.verify`, come in M-44.
 */
class StateMember(
  val name: String,
  val code: String,
  val mailbox: String,
  /** La radice, in base64url. */
  val root: String,
  val work: WorkPublic,
  /** Il seme del minerale, 16 byte. */
  val mineral: ByteArray,
  val n: Int,
  /** L'appartenenza, 16 byte in base64url. */
  val m: String,
) {
  fun toJson(): JsonObject = buildJsonObject {
    put("name", name)
    put("code", code)
    put("mailbox", mailbox)
    put("root", root)
    put("enc", PampaBase64.encode(work.enc))
    put("sign", PampaBase64.encode(work.sign))
    put("workEpoch", work.epoch)
    put("sig", PampaBase64.encode(work.sig))
    put("mineral", PampaBase64.encode(mineral))
    put("n", n)
    put("m", m)
  }

  companion object {
    fun parse(o: JsonObject): StateMember = GroupJson.read("membro") {
      val work = WorkPublic(o.int("workEpoch"), o.bytes("enc", 32), o.bytes("sign", 32), o.bytes("sig", 64))
      StateMember(o.str("name"), o.str("code"), o.id("mailbox"), PampaBase64.encode(o.bytes("root", 32)).also { require(it == o.str("root")) }, work, o.bytes("mineral", 16), o.int("n"), o.id("m"))
    }
  }
}

/**
 * Un gesto di `ops` (§ 3.8 punti 2 e 4): l'[op] dell'atto (16 byte, lo stesso per tutti i gesti dell'atto), chi l'ha
 * fatto ([by], la casella di chi scrive l'atto) e cosa ([gesture] e i suoi campi). Chi è toccato si nomina con casella
 * [a] e appartenenza [m]; i gesti che vengono da una richiesta portano la richiesta firmata ([req], l'involucro di
 * [GroupRequests]) e, per un ingresso approvato da un altro amministratore, l'[inoltro].
 */
class GroupOp(
  val op: String,
  val by: String,
  val gesture: String,
  val a: String? = null,
  val m: String? = null,
  /** Il nome nuovo (`nome`). */
  val name: String? = null,
  /** La fila candidata (`sposta`). */
  val i: Int? = null,
  val req: JsonObject? = null,
  val inoltro: JsonObject? = null,
) {
  init {
    require(gesture in GroupGestures.ALL) { "gesto sconosciuto" }
  }

  fun toJson(): JsonObject = buildJsonObject {
    put("op", op)
    put("by", by)
    put("do", gesture)
    a?.let { put("a", it) }
    m?.let { put("m", it) }
    name?.let { put("name", it) }
    i?.let { put("i", it) }
    req?.let { put("req", it) }
    inoltro?.let { put("inoltro", it) }
  }

  companion object {
    fun parse(o: JsonObject): GroupOp = GroupJson.read("gesto") {
      GroupOp(o.id("op"), o.id("by"), o.str("do"), o.optId("a"), o.optId("m"), o.optStr("name"), o.optInt("i"), o["req"] as? JsonObject, o["inoltro"] as? JsonObject)
    }
  }
}

/**
 * Il contenuto dello stato firmato (§ 3.8 punto 2), il `d` dell'involucro: id del gruppo, fila [f], numero [r], [p]
 * (l'impronta intera, 32 byte, dell'ultimo atto valido; manca solo nel primo atto della fila che crea il gruppo),
 * [ops], nome, epoca, [kc], [ku], [th], amministratori, protetto [pr] (manca se la protezione è spenta) e membri.
 * **Niente chiavi né gettoni**, e niente `ph` (si firma a parte, in `fp`).
 *
 * I campi si scrivono sempre nello stesso ordine, quello dei vettori: due Store fanno gli stessi byte.
 */
class GroupStateBody(
  val group: String,
  val f: String,
  val r: Long,
  val p: ByteArray?,
  val ops: List<GroupOp>,
  val name: String,
  val epoch: Int,
  val kc: ByteArray,
  val ku: List<ByteArray>,
  val th: ByteArray,
  val admins: List<String>,
  val pr: String?,
  val members: List<StateMember>,
) {
  fun toJson(): JsonObject = buildJsonObject {
    put("v", VERSION)
    put("group", group)
    put("f", f)
    put("r", r)
    p?.let { put("p", PampaBase64.encode(it)) }
    putJsonArray("ops") { ops.forEach { add(it.toJson()) } }
    put("name", name)
    put("epoch", epoch)
    put("kc", PampaBase64.encode(kc))
    putJsonArray("ku") { ku.forEach { add(JsonPrimitive(PampaBase64.encode(it))) } }
    put("th", PampaBase64.encode(th))
    putJsonArray("admins") { admins.forEach { add(JsonPrimitive(it)) } }
    pr?.let { put("pr", it) }
    putJsonArray("members") { members.forEach { add(it.toJson()) } }
  }

  /** Il `d` dell'involucro: il testo JSON, così come si firma. */
  fun text(): String = toJson().toString()

  fun member(mailbox: String): StateMember? = members.firstOrNull { it.mailbox == mailbox }

  companion object {
    const val VERSION = 1

    fun parse(d: String): GroupStateBody = GroupJson.read("stato") {
      val o = Json.parseToJsonElement(d) as JsonObject
      GroupStateBody(
        o.id("group"), o.id("f"), o.long("r"), o.optBytes("p", 32),
        o.array("ops").map { GroupOp.parse(it as JsonObject) },
        o.str("name"), o.int("epoch"), o.bytes("kc", 32),
        o.array("ku").map { GroupJson.bytes((it as JsonPrimitive).content, 16) },
        o.bytes("th", 32),
        o.array("admins").map { GroupJson.id((it as JsonPrimitive).content) },
        o.optId("pr"),
        o.array("members").map { StateMember.parse(it as JsonObject) },
      )
    }
  }
}

/**
 * Lo stato firmato `S` (§ 3.8 punto 2): l'involucro di § 2.4 (`d`, `w`, `e`, `s`, `k` facoltativo) firmato da chi fa
 * l'atto con la sua chiave di lavoro, con l'etichetta [GroupLabels.STATE_SIG]. [bytes] sono i byte UTF-8
 * dell'involucro intero, quelli che viaggiano dentro `c` e dentro i `fuori`; `H(S)` è il loro SHA-256.
 */
class SignedState(val envelope: JsonObject, val bytes: ByteArray) {
  val text: String get() = bytes.decodeToString()

  /** `H(S)`: lo SHA-256 dei byte dell'involucro intero. */
  fun hash(): ByteArray = PampaCrypto.sha256(bytes)

  val opened: GroupSigned.Opened get() = GroupSigned.parse(envelope)

  companion object {
    fun seal(body: GroupStateBody, writerMailbox: String, writer: WorkKeys, carryKeys: Boolean = false): SignedState {
      val json = GroupEnvelopes.seal(GroupLabels.STATE_SIG, body.group, writerMailbox, writer, body.text(), carryKeys)
      return SignedState(json, json.toString().toByteArray(Charsets.UTF_8))
    }

    /** Legge `S` dai suoi byte; [PeopleDetected] se non è un involucro. Non controlla la firma. */
    fun parse(bytes: ByteArray): SignedState {
      val o = runCatching { Json.parseToJsonElement(bytes.decodeToString()) as JsonObject }.getOrNull() ?: throw PeopleDetected("stato illeggibile")
      GroupSigned.parse(o)
      return SignedState(o, bytes)
    }
  }
}

/**
 * L'involucro firmato di § 2.4 con un'etichetta diversa da quella dei messaggi: lo stato ([GroupLabels.STATE_SIG]) e le
 * richieste che entrano in `ops` ([GroupLabels.REQUEST_SIG]). La forma è quella di `GroupSigned` (M-44, che resta
 * com'è): cambia solo la prima parte di ciò che si firma, così un involucro non vale in un altro posto.
 */
object GroupEnvelopes {
  fun seal(label: String, groupId: String, writerMailbox: String, writer: WorkKeys, d: String, carryKeys: Boolean): JsonObject {
    val sig = writer.sign.sign(signatureInput(label, groupId, writerMailbox, writer.epoch, d))
    return buildJsonObject {
      put("d", d)
      put("w", writerMailbox)
      put("e", writer.epoch)
      put("s", PampaBase64.encode(sig))
      if (carryKeys) put("k", GroupSigned.workJson(writer.public))
    }
  }

  /** La firma di [opened] è della chiave [signPub], con l'etichetta [label] e per il gruppo [groupId]? */
  fun signedBy(label: String, opened: GroupSigned.Opened, groupId: String, signPub: ByteArray): Boolean =
    Ed25519Key.verify(signPub, signatureInput(label, groupId, opened.writer, opened.writerEpoch, opened.d), opened.signature)

  fun signatureInput(label: String, groupId: String, writer: String, epoch: Int, d: String): ByteArray =
    GroupLabels.utf8(label, "group" to groupId, "w" to writer, "e" to epoch) + d.toByteArray(Charsets.UTF_8)
}

/** La lettura stretta dei JSON dei gruppi: ogni campo che manca o è storto è [PeopleDetected], mai un'altra eccezione. */
internal object GroupJson {
  fun <T> read(what: String, block: () -> T): T = try {
    block()
  } catch (e: PeopleDetected) {
    throw e
  } catch (e: Exception) {
    throw PeopleDetected("$what illeggibile")
  }

  fun id(s: String): String = s.also { require(bytes(it, GroupLimits.ID_BYTES).size == GroupLimits.ID_BYTES) }

  fun bytes(s: String, size: Int): ByteArray = PampaBase64.decode(s).also { require(it.size == size) }
}

internal fun JsonObject.str(k: String): String = (this[k] as JsonPrimitive).also { require(it.isString) }.content
internal fun JsonObject.optStr(k: String): String? = this[k]?.let { (it as JsonPrimitive).also { p -> require(p.isString) }.content }
internal fun JsonObject.long(k: String): Long = (this[k] as JsonPrimitive).also { require(!it.isString) }.content.toLong()
internal fun JsonObject.int(k: String): Int = long(k).also { require(it in 0..Int.MAX_VALUE) }.toInt()
internal fun JsonObject.optInt(k: String): Int? = if (this[k] == null) null else int(k)
internal fun JsonObject.id(k: String): String = GroupJson.id(str(k))
internal fun JsonObject.optId(k: String): String? = optStr(k)?.let(GroupJson::id)
internal fun JsonObject.bytes(k: String, size: Int): ByteArray = GroupJson.bytes(str(k), size)
internal fun JsonObject.optBytes(k: String, size: Int): ByteArray? = optStr(k)?.let { GroupJson.bytes(it, size) }
internal fun JsonObject.array(k: String): JsonArray = this[k] as JsonArray
internal fun JsonElement.obj(): JsonObject = this as JsonObject
