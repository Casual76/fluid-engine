package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.PeopleHpke
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.crypto.X25519Key
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Una riga di `tk` (§ 3.8 punto 6): il gettone del membro [a] e da dove viene. Per un gettone [w] e [n]; per una riserva
 * [w], la casella dell'amministratore a cui l'ha data ([adm]) e il suo numero [i]. Senza il seme del membro questi
 * numeri non dicono niente.
 */
class TokenRow private constructor(val a: String, val token: ByteArray, val w: Int, val n: Long?, val adm: String?, val i: Long?) {
  val isReserve: Boolean get() = adm != null

  fun toJson(): JsonObject = buildJsonObject {
    put("a", a)
    put("t", PampaBase64.encode(token))
    put("w", w)
    n?.let { put("n", it) }
    adm?.let { put("adm", it) }
    i?.let { put("i", it) }
  }

  companion object {
    fun token(a: String, token: ByteArray, w: Int, n: Long) = TokenRow(a, token.also { require(it.size == 32) }, w, n, null, null)
    fun reserve(a: String, token: ByteArray, w: Int, adm: String, i: Long) = TokenRow(a, token.also { require(it.size == 32) }, w, null, adm, i)

    fun parse(o: JsonObject): TokenRow = GroupJson.read("riga dei gettoni") {
      val adm = o.optId("adm")
      if (adm == null) token(o.id("a"), o.bytes("t", 32), o.int("w"), o.long("n"))
      else reserve(o.id("a"), o.bytes("t", 32), o.int("w"), adm, o.long("i"))
    }
  }
}

/**
 * `tk`: la tabella dei gettoni di tutti i membri, nell'ordine dei membri dello stato, cifrata con la chiave
 * dell'atto ([GroupKeys.tokensKey]): `nonce (12) ‖ AES-256-GCM`, coi dati associati
 * `"pampa/v1/gruppo-gettoni|<gruppo>|<f>|<r>"`. Dentro: `{"rows": […]}`. Il nonce è casuale: due amministratori che
 * preparano lo stesso numero con la stessa chiave d'epoca (un atto che non la cambia) non riusano mai la coppia.
 */
object GroupTokenTable {
  fun plain(rows: List<TokenRow>): ByteArray =
    buildJsonObject { putJsonArray("rows") { rows.forEach { add(it.toJson()) } } }.toString().toByteArray(Charsets.UTF_8)

  fun seal(key: ByteArray, group: String, f: String, r: Long, rows: List<TokenRow>, nonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES)): ByteArray {
    val aad = GroupLabels.utf8(GroupLabels.TOKENS_KEY, "group" to group, "f" to f, "r" to r)
    return nonce + PampaCrypto.aesGcmSeal(GroupKeys.tokensKey(key, group, f, r), nonce, plain(rows), aad)
  }

  fun open(key: ByteArray, group: String, f: String, r: Long, tk: ByteArray): List<TokenRow> {
    if (tk.size <= PampaCrypto.NONCE_BYTES + PampaCrypto.TAG_BYTES) throw PeopleDetected("gettoni illeggibili")
    val aad = GroupLabels.utf8(GroupLabels.TOKENS_KEY, "group" to group, "f" to f, "r" to r)
    val plain = try {
      PampaCrypto.aesGcmOpen(GroupKeys.tokensKey(key, group, f, r), tk.copyOf(12), tk.copyOfRange(12, tk.size), aad)
    } catch (_: PampaCryptoException) {
      throw PeopleDetected("gettoni che non si aprono")
    }
    return GroupJson.read("gettoni") { (Json.parseToJsonElement(plain.decodeToString()) as JsonObject).array("rows").map { TokenRow.parse(it.obj()) } }
  }

  /** `th`: lo SHA-256 dei byte di `tk` **così come stanno nella fila, cifrati**. */
  fun hash(tk: ByteArray): ByteArray = PampaCrypto.sha256(tk)
}

/** Il contenuto del pacchetto della chiave (`chiave-gruppo`): gruppo, `r`, epoca e la sola chiave nuova. */
class KeyPacket(val group: String, val r: Long, val epoch: Int, val key: ByteArray)

/**
 * I pacchetti dell'atto (`pk[]`) e i `fuori` (`out[]`), fatti da conti fissi (§ 3.8 punto 5), e le loro impronte.
 *
 * - Il pacchetto per il membro Y: HPKE base verso la chiave di lavoro di Y presa dallo stato, con la privata
 *   usa-e-getta `e_Y = HKDF(K, "pampa/v1/gruppo-pacchetto|<gruppo>|<f>|<r>|<casella di Y>")` e quella stessa etichetta
 *   come `info`; dati associati vuoti. Dentro: `{"t":"chiave-gruppo","v":1,"group","r","epoch","key"}`, senza ora né
 *   `mid`, così il contenuto è fisso anche lui.
 * - Il `fuori` per la persona tolta X: allo stesso modo, con l'etichetta `pampa/v1/gruppo-fuori`, verso la sua chiave di
 *   lavoro dello stato di prima. Dentro: i byte dello stato firmato `S` che la toglie, e nient'altro.
 */
object GroupPackets {
  const val KEY_PACKET = "chiave-gruppo"

  fun keyContent(group: String, r: Long, epoch: Int, key: ByteArray): ByteArray = buildJsonObject {
    put("t", KEY_PACKET)
    put("v", 1)
    put("group", group)
    put("r", r)
    put("epoch", epoch)
    put("key", PampaBase64.encode(key))
  }.toString().toByteArray(Charsets.UTF_8)

  fun packetInfo(group: String, f: String, r: Long, mailbox: String): ByteArray =
    GroupLabels.utf8(GroupLabels.PACKET, "group" to group, "f" to f, "r" to r, "a" to mailbox)

  fun outInfo(group: String, f: String, r: Long, mailbox: String): ByteArray =
    GroupLabels.utf8(GroupLabels.OUT, "group" to group, "f" to f, "r" to r, "a" to mailbox)

  /** Il pacchetto della chiave [key] (epoca [epoch]) per il membro con la casella [mailbox] e la chiave di cifratura [enc]. */
  fun packet(key: ByteArray, group: String, f: String, r: Long, epoch: Int, mailbox: String, enc: ByteArray): ByteArray {
    val info = packetInfo(group, f, r, mailbox)
    return GroupHpke.seal(enc, GroupKeys.hkdf(key, info), info, PampaCrypto.EMPTY, keyContent(group, r, epoch, key))
  }

  /** Il `fuori` per la persona tolta con la casella [mailbox], verso la sua chiave [enc] dello stato di prima. */
  fun out(key: ByteArray, group: String, f: String, r: Long, mailbox: String, enc: ByteArray, state: SignedState): ByteArray {
    val info = outInfo(group, f, r, mailbox)
    return GroupHpke.seal(enc, GroupKeys.hkdf(key, info), info, PampaCrypto.EMPTY, state.bytes)
  }

  /** Apre un pacchetto con una mia chiave di lavoro; `null` se non è mio (un pacchetto si riconosce provando ad aprirlo). */
  fun openPacket(mine: X25519Key, group: String, f: String, r: Long, myMailbox: String, packet: ByteArray): KeyPacket? {
    val plain = try {
      PeopleHpke.open(mine, packetInfo(group, f, r, myMailbox), PampaCrypto.EMPTY, packet)
    } catch (_: PampaCryptoException) {
      return null
    }
    return GroupJson.read("pacchetto della chiave") {
      val o = Json.parseToJsonElement(plain.decodeToString()) as JsonObject
      require(o.str("t") == KEY_PACKET && o.id("group") == group && o.long("r") == r)
      KeyPacket(group, r, o.int("epoch"), o.bytes("key", 32))
    }
  }

  /** Apre un `fuori` con una mia chiave di lavoro; `null` se non è mio. Dentro c'è lo stato firmato che mi toglie. */
  fun openOut(mine: X25519Key, group: String, f: String, r: Long, myMailbox: String, out: ByteArray): SignedState? {
    val plain = try {
      PeopleHpke.open(mine, outInfo(group, f, r, myMailbox), PampaCrypto.EMPTY, out)
    } catch (_: PampaCryptoException) {
      return null
    }
    return SignedState.parse(plain)
  }

  /** L'impronta di un pacchetto o di un `fuori`: SHA-256 dei suoi byte. È quella che il server tiene dopo averlo buttato. */
  fun hash(bytes: ByteArray): ByteArray = PampaCrypto.sha256(bytes)

  /** L'impronta di un elenco: SHA-256 di `u32(quanti)` seguito dalle impronte, in ordine. */
  fun listHash(hashes: List<ByteArray>): ByteArray = PampaCrypto.sha256(u32(hashes.size.toLong()), *hashes.toTypedArray())

  /**
   * `ph` (§ 3.8 punto 1) dalle impronte dei pacchetti e dei `fuori`: SHA-256 di `u32(quanti pacchetti)`, l'impronta di
   * ciascuno, `u32(quanti fuori)`, l'impronta di ciascuno. Si rifà anche coi pacchetti già buttati dal server.
   */
  fun ph(pkHashes: List<ByteArray>, outHashes: List<ByteArray>): ByteArray =
    PampaCrypto.sha256(u32(pkHashes.size.toLong()), *pkHashes.toTypedArray(), u32(outHashes.size.toLong()), *outHashes.toTypedArray())

  internal fun u32(v: Long): ByteArray {
    require(v in 0..0xFFFFFFFFL) { "fuori da u32" }
    return byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
  }
}

/**
 * `fp` e `c` (§ 3.8 punto 1). `fp` è la firma di chi fa l'atto, con la stessa chiave dello stato, su
 * `"pampa/v1/gruppo-pacchetti|" ‖ H(S) ‖ ph`. `c` cifra `S` e `fp` insieme con `sk` ([GroupKeys.stateKey]):
 * `nonce (12) ‖ AES-256-GCM(u32(byte di S) ‖ S ‖ fp (64))`, coi dati associati `"pampa/v1/gruppo-stato|<gruppo>|<f>|<r>"`.
 * Il nonce è casuale, per la stessa ragione di `tk`.
 */
object GroupStateCipher {
  class Opened(val state: SignedState, val fp: ByteArray)

  fun fpInput(stateHash: ByteArray, ph: ByteArray): ByteArray = GroupLabels.PACKETS_SIG.toByteArray(Charsets.UTF_8) + stateHash + ph

  fun fp(writer: WorkKeys, stateHash: ByteArray, ph: ByteArray): ByteArray = writer.sign.sign(fpInput(stateHash, ph))

  fun seal(key: ByteArray, group: String, f: String, r: Long, state: SignedState, fp: ByteArray, nonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES)): ByteArray {
    require(fp.size == 64) { "fp è una firma di 64 byte" }
    val plain = GroupPackets.u32(state.bytes.size.toLong()) + state.bytes + fp
    val aad = GroupLabels.utf8(GroupLabels.STATE_KEY, "group" to group, "f" to f, "r" to r)
    return nonce + PampaCrypto.aesGcmSeal(GroupKeys.stateKey(key, group, f, r), nonce, plain, aad)
  }

  fun open(key: ByteArray, group: String, f: String, r: Long, c: ByteArray): Opened {
    if (c.size <= PampaCrypto.NONCE_BYTES + PampaCrypto.TAG_BYTES) throw PeopleDetected("stato illeggibile")
    val aad = GroupLabels.utf8(GroupLabels.STATE_KEY, "group" to group, "f" to f, "r" to r)
    val plain = try {
      PampaCrypto.aesGcmOpen(GroupKeys.stateKey(key, group, f, r), c.copyOf(12), c.copyOfRange(12, c.size), aad)
    } catch (_: PampaCryptoException) {
      throw PeopleDetected("stato che non si apre")
    }
    if (plain.size < 4 + 64) throw PeopleDetected("stato illeggibile")
    val n = ((plain[0].toLong() and 0xFF) shl 24) or ((plain[1].toLong() and 0xFF) shl 16) or ((plain[2].toLong() and 0xFF) shl 8) or (plain[3].toLong() and 0xFF)
    if (n != (plain.size - 4 - 64).toLong()) throw PeopleDetected("stato illeggibile")
    return Opened(SignedState.parse(plain.copyOfRange(4, 4 + n.toInt())), plain.copyOfRange(plain.size - 64, plain.size))
  }
}

/** Le parti di un atto, nell'ordine del § 3.8 punto 1, e la sua impronta. */
class GroupAct(
  val r: Long,
  val tk: ByteArray,
  val th: ByteArray,
  val state: SignedState,
  val pk: List<ByteArray>,
  val out: List<ByteArray>,
  val ph: ByteArray,
  val fp: ByteArray,
  val c: ByteArray,
) {
  /** L'impronta dell'atto, 32 byte: la usano `p` (intera) e `st` (i primi 16 byte). */
  val print: ByteArray = GroupActs.print(r, PampaCrypto.sha256(c), PampaCrypto.sha256(tk), pk.map(GroupPackets::hash), out.map(GroupPackets::hash))

  /** I byte dell'atto che il server conta per il tetto ([GroupLimits.ACT_MAX_BYTES]). */
  val size: Int get() = c.size + tk.size + pk.sumOf { it.size } + out.sumOf { it.size }
}

/** Chi è tolto in un atto e riceve il suo `fuori`: la casella e la chiave di cifratura dello stato di prima. */
class Removed(val mailbox: String, val enc: ByteArray)

object GroupActs {
  /**
   * L'impronta di un atto: SHA-256 di `u32(r)`, dell'impronta di `c`, di quella di `tk`, e delle impronte degli elenchi
   * `pk[]` e `out[]` ([GroupPackets.listHash]). Si calcola anche coi pacchetti già buttati, dalle impronte che il server
   * tiene.
   */
  fun print(r: Long, cHash: ByteArray, tkHash: ByteArray, pkHashes: List<ByteArray>, outHashes: List<ByteArray>): ByteArray =
    PampaCrypto.sha256(GroupPackets.u32(r), cHash, tkHash, GroupPackets.listHash(pkHashes), GroupPackets.listHash(outHashes))

  /** I primi 16 byte dell'impronta, in base64url: `h` di `st`. */
  fun shortPrint(print: ByteArray): String = PampaBase64.encode(print.copyOf(16))

  /**
   * Prepara un atto nell'ordine del § 3.8 punto 1:
   * 1. `tk`, cifrato con la chiave dell'atto; 2. `th`; 3. lo stato firmato `S`, che contiene `th` ([stateOf] riceve
   * `th` e dà il contenuto); 4. `pk[]` (solo se l'atto cambia epoca: [newEpoch]), uno per membro nell'ordine dello
   * stato, e `out[]`, uno per ogni persona di [removed] nell'ordine di `ops`; 5. `ph`; 6. `fp`; 7. `c`.
   * L'impronta dell'atto (8) è [GroupAct.print].
   *
   * [key] è la chiave dell'epoca dello stato: quella nuova se l'atto la cambia, e allora **va creata per questo atto**.
   */
  fun assemble(
    key: ByteArray,
    group: String,
    f: String,
    r: Long,
    rows: List<TokenRow>,
    stateOf: (th: ByteArray) -> GroupStateBody,
    newEpoch: Boolean,
    removed: List<Removed>,
    writerMailbox: String,
    writer: WorkKeys,
    carryKeys: Boolean = false,
    tkNonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES),
    cNonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES),
  ): GroupAct {
    val tk = GroupTokenTable.seal(key, group, f, r, rows, tkNonce)
    val th = GroupTokenTable.hash(tk)
    val body = stateOf(th)
    require(body.group == group && body.f == f && body.r == r && body.th.contentEquals(th)) { "lo stato non è di questo atto" }
    require(body.members.map { it.mailbox } == rows.map { it.a }) { "tk: una riga per membro, nell'ordine dello stato" }
    val state = SignedState.seal(body, writerMailbox, writer, carryKeys)
    require(state.bytes.size <= GroupLimits.STATE_MAX_BYTES) { "stato oltre ${GroupLimits.STATE_MAX_BYTES} byte" }
    val pk = if (newEpoch) body.members.map { GroupPackets.packet(key, group, f, r, body.epoch, it.mailbox, it.work.enc) } else emptyList()
    val out = removed.map { GroupPackets.out(key, group, f, r, it.mailbox, it.enc, state) }
    val ph = GroupPackets.ph(pk.map(GroupPackets::hash), out.map(GroupPackets::hash))
    val fp = GroupStateCipher.fp(writer, state.hash(), ph)
    val c = GroupStateCipher.seal(key, group, f, r, state, fp, cNonce)
    return GroupAct(r, tk, th, state, pk, out, ph, fp, c).also {
      require(it.size <= GroupLimits.ACT_MAX_BYTES) { "atto oltre ${GroupLimits.ACT_MAX_BYTES} byte" }
    }
  }
}

/**
 * I corpi delle tre rotte della fila (§ 3.8 punto 21, S16): **forma proposta da M-26**, che S16 fissa sul server. Solo
 * ciò che il server usa: niente chiavi, gettoni, nomi, membri, appartenenze. `a` e `pa` sono gli amministratori e il
 * protetto **dopo** l'atto.
 */
object GroupQueueBodies {
  /** `POST /v1/people/fila` per creare: `op`, `n`, `a` (la sola casella di chi crea), `pa` (la stessa) e il primo atto. */
  fun create(op: String, n: ByteArray, creator: String, act: GroupAct): JsonObject = buildJsonObject {
    put("op", op)
    put("n", PampaBase64.encode(n))
    putJsonArray("a") { add(JsonPrimitive(creator)) }
    put("pa", creator)
    putAct(act)
  }

  /** `POST /v1/people/fila` per spostare: `op`, `x`, `a` e `pa` della base, `r` del primo atto, e il primo atto. */
  fun move(op: String, x: ByteArray, admins: List<String>, pa: String?, act: GroupAct): JsonObject = buildJsonObject {
    put("op", op)
    put("x", PampaBase64.encode(x))
    putJsonArray("a") { admins.forEach { add(JsonPrimitive(it)) } }
    pa?.let { put("pa", it) }
    put("r", act.r)
    putAct(act)
  }

  /** `POST /v1/people/fila/atto`: `f`, `expect`, `op`, `a`, `pa`, `c`, `tk`, `pk[]`, `out[]`. */
  fun act(f: String, expect: Long, op: String, admins: List<String>, pa: String?, act: GroupAct): JsonObject = buildJsonObject {
    put("f", f)
    put("expect", expect)
    put("op", op)
    putJsonArray("a") { admins.forEach { add(JsonPrimitive(it)) } }
    pa?.let { put("pa", it) }
    putAct(act)
  }

  /** `POST /v1/people/fila/leggi`: `f` e `since`. */
  fun read(f: String, since: Long): JsonObject = buildJsonObject { put("f", f); put("since", since) }

  private fun kotlinx.serialization.json.JsonObjectBuilder.putAct(act: GroupAct) {
    put("c", PampaBase64.encode(act.c))
    put("tk", PampaBase64.encode(act.tk))
    putJsonArray("pk") { act.pk.forEach { add(JsonPrimitive(PampaBase64.encode(it))) } }
    putJsonArray("out") { act.out.forEach { add(JsonPrimitive(PampaBase64.encode(it))) } }
  }
}
