package dev.antigravity.fluidengine.people.crypto

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.GroupMember
import dev.antigravity.fluidengine.people.PeopleGroup
import dev.antigravity.fluidengine.people.PeopleState
import dev.antigravity.fluidengine.people.TestResources
import dev.antigravity.fluidengine.people.b64
import dev.antigravity.fluidengine.people.obj
import dev.antigravity.fluidengine.people.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F10.16 · M-44 + S4 · I vettori dei tipi della Chat e della firma dei gruppi (`people.chat.vectors` della copia di
 * `e2e.json`), scritti dal codice del server con WebCrypto (`Pampa-account`, `test/fake/chat-vectors.ts`). L'engine
 * rifà **gli stessi byte** con Bouncy Castle: contenuti, involucri firmati, PMX1, membri dello stato `gruppo`. E i casi
 * da rifiutare non passano.
 */
class ChatVectorsTest {
  private val chat = TestResources.json("contract/e2e.json").obj("people").obj("chat")
  private val v = chat.obj("vectors")
  private val people = v["people"]!!.jsonArray.map { it.jsonObject }
  private fun person(name: String) = people.single { it.str("name") == name }
  private val alessio = person("Alessio")
  private val marco = person("Marco")
  private val bruno = person("Bruno")
  private val group = v.obj("group")
  private val contents = v.obj("contents")

  private fun root(p: JsonObject) = Ed25519Key.fromPrivate(b64(p.str("rootSeed")))
  private fun workJson(p: JsonObject, epoch: Int) = p["works"]!!.jsonArray.map { it.jsonObject }.single { it["epoch"]!!.jsonPrimitive.int == epoch }
  private fun work(p: JsonObject, epoch: Int): WorkKeys {
    val w = workJson(p, epoch)
    val enc = X25519Key.fromPrivate(b64(w.str("encSeed")))
    val sign = Ed25519Key.fromPrivate(b64(w.str("signSeed")))
    return WorkKeys(epoch, enc, sign, root(p).sign(WorkPublic.signatureInput(epoch, enc.publicKey, sign.publicKey)))
  }
  private fun parsed(name: String) = Json.parseToJsonElement(contents.str(name)).jsonObject
  private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
  private fun JsonObject.l(k: String) = this[k]!!.jsonPrimitive.long

  @Test
  fun `le persone dei vettori - radice, codice, casella e chiavi di lavoro sono gli stessi byte`() {
    for (p in people) {
      val r = root(p)
      assertEquals(p.str("rootPub"), PampaBase64.encode(r.publicKey))
      assertEquals(p.str("code"), PersonCode.of(r.publicKey))
      assertEquals(p.str("mailbox"), PersonCode.mailboxOf(r.publicKey))
      for (w in p["works"]!!.jsonArray.map { it.jsonObject }) {
        val keys = work(p, w["epoch"]!!.jsonPrimitive.int)
        assertEquals(w.str("enc"), PampaBase64.encode(keys.enc.publicKey))
        assertEquals(w.str("sign"), PampaBase64.encode(keys.sign.publicKey))
        assertEquals("la firma della radice sulle chiavi di lavoro, al byte", w.str("sig"), PampaBase64.encode(keys.sig))
      }
    }
  }

  @Test
  fun `i costruttori dei tipi rifanno i contenuti dei vettori al byte`() {
    val m = parsed("messaggio")
    val re = m.obj("re")
    assertEquals(contents.str("messaggio"), ChatTypes.messaggio(m.s("id"), m.l("at"), m.s("text"), ChatTypes.Ref(re.s("id"), re.s("a")), m.obj("seal").s("k")).toString())
    val g = parsed("messaggioGruppo")
    assertEquals(contents.str("messaggioGruppo"), ChatTypes.messaggio(g.s("id"), g.l("at"), g.s("text")).toString())

    val foto = parsed("fileFoto")
    val fotoFields = ChatTypes.FileFields(
      k = foto.s("k"), name = foto.s("name"), mime = foto.s("mime"), size = foto.l("size"), f = foto.s("f"), key = b64(foto.s("key")),
      sha = b64(foto.s("sha")), exp = foto.l("exp"), w = foto["w"]!!.jsonPrimitive.int, h = foto["h"]!!.jsonPrimitive.int, thumb = b64(foto.s("thumb")), text = foto.s("text"),
    )
    assertEquals(contents.str("fileFoto"), ChatTypes.file(foto.s("id"), foto.l("at"), fotoFields).toString())
    val voce = parsed("fileVoce")
    val voceFields = ChatTypes.FileFields(
      k = voce.s("k"), name = voce.s("name"), mime = voce.s("mime"), size = voce.l("size"), f = voce.s("f"), key = b64(voce.s("key")),
      sha = b64(voce.s("sha")), exp = voce.l("exp"), dur = voce.l("dur"), wave = voce["wave"]!!.jsonArray.map { it.jsonPrimitive.int },
    )
    assertEquals(contents.str("fileVoce"), ChatTypes.file(voce.s("id"), voce.l("at"), voceFields).toString())

    val letta = parsed("letta")
    assertEquals(contents.str("letta"), ChatTypes.letta(letta.s("id"), letta.l("at"), letta["ids"]!!.jsonArray.map { it.jsonPrimitive.content }).toString())
    val c = parsed("condivisione")
    assertEquals(contents.str("condivisione"), ChatTypes.condivisione(c.s("id"), c.s("app"), c.s("kind"), c.s("title"), c.s("payload")).toString())
    val r = parsed("risposta")
    assertEquals(contents.str("risposta"), ChatTypes.risposta(r.s("item"), r.s("app"), r.s("text")).toString())

    val copia = parsed("copia")
    assertEquals(contents.str("copia"), ChatTypes.copia(copia.s("id"), copia.l("at"), copia.s("to"), m).toString())
    val wrapper = GroupSigned.seal(group.str("id"), alessio.str("mailbox"), work(alessio, 1), contents.str("messaggioGruppo"), carryKeys = false)
    assertEquals(contents.str("copiaGruppo"), ChatTypes.copia(g.s("id"), g.l("at"), group.str("id"), wrapper).toString())
    val lm = parsed("lettaMia")
    val refs = lm["refs"]!!.jsonArray.map { it.jsonObject.let { o -> ChatTypes.ReadRef(o.s("a"), o.s("id")) } }
    assertEquals(contents.str("lettaMia"), ChatTypes.lettaMia(lm.s("id"), lm.l("at"), lm.s("to"), refs).toString())
  }

  @Test
  fun `lo stato gruppo coi membri firmati dalla radice e gli stessi byte, e ogni membro passa`() {
    val state = parsed("gruppo")
    val members = state["members"]!!.jsonArray.map { PeopleState.member(it.jsonObject) }
    val keys = state.obj("keys").entries.associate { it.key.toInt() to b64(it.value.jsonPrimitive.content) }
    val g = PeopleGroup(state.s("group"), state.s("name"), members[0].code, state["epoch"]!!.jsonPrimitive.int, keys, members.associateBy { it.code }, members[1].token)
    assertEquals(contents.str("gruppo"), PeopleState.groupStateJson(g).toString())
    assertEquals(v.obj("member").str("json"), PeopleState.memberJson(members[0]).toString())
    assertArrayEquals(b64(v.obj("member").str("input")), WorkPublic.signatureInput(members[0].workEpoch, b64(members[0].enc), b64(members[0].sign)))
    val me = myKeys(marco, listOf(1))
    for (m in members) assertNotNull(m.name, verify(m, me))
  }

  @Test
  fun `l'involucro firmato e gli stessi byte, senza e con k, e la firma non copre l'epoca del gruppo`() {
    val s = v.obj("signed")
    val d = s.str("d")
    assertEquals(contents.str("messaggioGruppo"), d)
    assertArrayEquals(b64(s.str("input")), GroupSigned.signatureInput(group.str("id"), alessio.str("mailbox"), 1, d))
    assertEquals("pampa/v1/gruppo-firma|${group.str("id")}|${alessio.str("mailbox")}|1|$d", GroupSigned.signatureInput(group.str("id"), alessio.str("mailbox"), 1, d).decodeToString())
    assertEquals(s.str("json"), GroupSigned.seal(group.str("id"), alessio.str("mailbox"), work(alessio, 1), d, carryKeys = false).toString())
    assertArrayEquals(b64(s.str("inputK")), GroupSigned.signatureInput(group.str("id"), alessio.str("mailbox"), 2, d))
    assertEquals(s.str("jsonK"), GroupSigned.seal(group.str("id"), alessio.str("mailbox"), work(alessio, 2), d, carryKeys = true).toString())
    assertTrue(wrapperOk(group.str("id"), s.str("json")))
    assertTrue(wrapperOk(group.str("id"), s.str("jsonK")))
  }

  @Test
  fun `le PMX1 dei vettori - chat a due e gruppo, senza e con k - sono gli stessi byte e si aprono`() {
    val expected = mapOf("messaggio" to contents.str("messaggio"), "signed.json" to v.obj("signed").str("json"), "signed.jsonK" to v.obj("signed").str("jsonK"))
    for (name in listOf("chat", "group", "groupK")) {
      val p = v.obj("pmx1").obj(name)
      val plain = expected.getValue(p.str("content")).toByteArray(Charsets.UTF_8)
      val data = Pmx1.sealWith(b64(p.str("key")), p["epoch"]!!.jsonPrimitive.int, p.str("from"), p.str("to"), p.str("thread"), plain, b64(p.str("id")), b64(p.str("nonce")))
      assertEquals(name, p.str("data"), PampaBase64.encode(data))
      assertArrayEquals(plain, Pmx1.open(mapOf(p["epoch"]!!.jsonPrimitive.int to b64(p.str("key"))), p.str("from"), p.str("to"), p.str("thread"), data))
      assertNull("spostata a un altro mittente non si apre", Pmx1.open(mapOf(p["epoch"]!!.jsonPrimitive.int to b64(p.str("key"))), bruno.str("mailbox"), p.str("to"), p.str("thread"), data))
    }
  }

  @Test
  fun `i casi da rifiutare non passano - firma, gruppo, scrittore, contenuto, chiavi, epoca`() {
    val rejected = v["rejected"]!!.jsonArray.map { it.jsonObject }
    assertEquals(listOf("firma-sbagliata", "altro-gruppo", "scrittore-falso", "contenuto-cambiato", "chiavi-non-della-radice", "epoca-cambiata"), rejected.map { it.str("case") })
    for (r in rejected) assertFalse(r.str("case"), wrapperOk(r.str("group"), r.str("json")))
  }

  @Test
  fun `i membri da rifiutare non passano - chiave sostituita, senza sig, codice o casella falsi`() {
    val rejected = v["rejectedMembers"]!!.jsonArray.map { it.jsonObject }
    assertEquals(listOf("chiave-sostituita", "senza-sig", "codice-falso", "casella-falsa"), rejected.map { it.str("case") })
    val me = myKeys(marco, listOf(1))
    for (r in rejected) assertNull(r.str("case"), verify(PeopleState.member(Json.parseToJsonElement(r.str("json")).jsonObject), me))
  }

  @Test
  fun `la radice di una persona che conosco non cambia, e nella mia voce vale solo una chiave mia`() {
    val members = parsed("gruppo")["members"]!!.jsonArray.map { PeopleState.member(it.jsonObject) }
    val a = members[0]
    // La casella o il codice di Alessio che conosco con un'altra radice (un codice di 40 bit si può cercare).
    assertNull(verify(a, myKeys(marco, listOf(1)), known = listOf(b64(bruno.str("rootPub")))))
    assertNotNull(verify(a, myKeys(marco, listOf(1)), known = listOf(b64(alessio.str("rootPub")))))
    // Io sono Alessio: la mia voce con la mia epoca 1 passa, anche se qui ho già la 2 (una mia chiave vecchia).
    assertNotNull(verify(a, myKeys(alessio, listOf(1, 2))))
    // Un'epoca più nuova di quelle che ho qui, firmata dalla mia radice: l'ha rinnovata un altro mio dispositivo.
    val a2 = work(alessio, 2).public
    val newer = a.copy(enc = PampaBase64.encode(a2.enc), sign = PampaBase64.encode(a2.sign), workEpoch = 2, sig = PampaBase64.encode(a2.sig))
    assertNotNull(verify(newer, myKeys(alessio, listOf(1))))
    // Una chiave dell'epoca 1 firmata dalla mia radice ma che non è mai stata mia: lo stato si scarta.
    val stranger = WorkKeys.create(root(alessio), 1).public
    val neverMine = a.copy(enc = PampaBase64.encode(stranger.enc), sign = PampaBase64.encode(stranger.sign), sig = PampaBase64.encode(stranger.sig))
    assertNull(verify(neverMine, myKeys(alessio, listOf(1, 2))))
    // Il mio codice su un membro con la radice di un altro.
    assertNull(verify(members[2].copy(code = alessio.str("code")), myKeys(alessio, listOf(1))))
  }

  @Test
  fun `i contenuti dei vettori hanno la forma giusta, e senza i campi comuni non passano`() {
    for ((name, json) in contents) {
      val o = Json.parseToJsonElement(json.jsonPrimitive.content).jsonObject
      assertNull(name, ChatTypes.problem(o))
    }
    val m = parsed("messaggio")
    assertNotNull(ChatTypes.problem(JsonObject(m - "id")))
    assertNotNull(ChatTypes.problem(JsonObject(m - "v")))
    assertNotNull(ChatTypes.problem(JsonObject(m - "at")))
    assertNotNull(ChatTypes.problem(JsonObject(m + ("id" to JsonPrimitive(PampaBase64.encode(ByteArray(12)))))))
    assertNotNull(ChatTypes.problem(JsonObject(m + ("text" to JsonPrimitive("a".repeat(8001))))))
    assertNull(ChatTypes.problem(JsonObject(m + ("text" to JsonPrimitive("è".repeat(8000))))))
    assertNotNull("16 KB in UTF-8", ChatTypes.problem(JsonObject(m + ("text" to JsonPrimitive("🌅".repeat(4097))))))
    assertNotNull(ChatTypes.problem(JsonObject(m + ("re" to buildJsonObject { put("id", m.s("id")); put("a", "PMP-4K3K-3RJD") }))))
    assertNull("un campo nuovo si ignora", ChatTypes.problem(JsonObject(m + ("nuovo" to JsonPrimitive(1)))))
    val letta = parsed("letta")
    assertNotNull("una spunta è silenziosa", ChatTypes.problem(JsonObject(letta - "q")))
    assertNotNull(ChatTypes.problem(JsonObject(letta + ("ids" to JsonArray(List(101) { JsonPrimitive(m.s("id")) })))))
    val foto = parsed("fileFoto")
    assertNotNull(ChatTypes.problem(JsonObject(foto + ("key" to JsonPrimitive(PampaBase64.encode(ByteArray(31)))))))
    assertNotNull(ChatTypes.problem(JsonObject(foto + ("thumb" to JsonPrimitive(PampaBase64.encode(ByteArray(12 * 1024 + 1)))))))
    val voce = parsed("fileVoce")
    assertNotNull(ChatTypes.problem(JsonObject(voce + ("wave" to JsonArray(List(65) { JsonPrimitive(1) })))))
    assertNotNull(ChatTypes.problem(JsonObject(voce + ("wave" to JsonArray(listOf(JsonPrimitive(256)))))))
    val lm = parsed("lettaMia")
    assertNotNull(ChatTypes.problem(JsonObject(lm + ("to" to JsonPrimitive("filo-qualunque")))))
  }

  @Test
  fun `i tipi, i nomi riservati e i tetti sono quelli del contratto`() {
    val kinds = chat.obj("kinds")
    assertEquals(kinds.obj("pmx1").keys, ChatTypes.PMX1_FIXED)
    assertEquals(kinds.obj("cdxbSelf").keys, ChatTypes.SELF_FIXED)
    assertEquals(chat.obj("reserved").obj("pmx1").keys, ChatTypes.RESERVED)
    val lim = chat.obj("limits")
    fun n(k: String) = lim[k]!!.jsonPrimitive.int
    assertEquals(listOf(n("envelopeBytes"), n("textChars"), n("textBytes"), n("readIds"), n("readRefs"), n("thumbBytes"), n("waveValues"), n("waveMax"), n("midBytes")),
      listOf(ChatTypes.ENVELOPE_MAX_BYTES, ChatTypes.TEXT_MAX_CHARS, ChatTypes.TEXT_MAX_BYTES, ChatTypes.READ_MAX, ChatTypes.READ_MAX, ChatTypes.THUMB_MAX_BYTES, ChatTypes.WAVE_MAX_VALUES, ChatTypes.WAVE_MAX, ChatTypes.MID_BYTES))
    assertEquals(chat.obj("groupSigned")["fields"]!!.jsonArray.map { it.jsonPrimitive.content }, listOf("d", "w", "e", "s", "k"))
    assertEquals(kinds.obj("cdxb").obj("gruppo")["member"]!!.jsonArray.map { it.jsonPrimitive.content }, PeopleState.memberJson(PeopleState.member(Json.parseToJsonElement(v.obj("member").str("json")).jsonObject)).keys.toList())
  }

  @Test
  fun `in nessuna busta dei vettori compare un pid, un cid, la persona o il filo`() {
    val forbidden = setOf("pid", "cid", "persona", "chatId", "thread")
    for ((name, json) in contents) assertEquals(name, emptySet<String>(), keysOf(Json.parseToJsonElement(json.jsonPrimitive.content)) intersect forbidden)
  }

  // --- Gli attrezzi ----------------------------------------------------------------------------------------------------

  private fun myKeys(p: JsonObject, epochs: List<Int>) =
    MyKeys(p.str("mailbox"), p.str("code"), b64(p.str("rootPub")), epochs.associateWith { work(p, it).public })

  /** [GroupMemberKeys.verify] come lo chiama il ritiro: le chiavi se il membro passa, `null` se si scarta. */
  private fun verify(m: GroupMember, me: MyKeys, known: List<ByteArray> = emptyList()): WorkPublic? = try {
    GroupMemberKeys.verify(m.code, m.mailbox, m.root, m.enc, m.sign, m.workEpoch, m.sig, known, me)
  } catch (_: PeopleDetected) {
    null
  }

  /** Il controllo di chi riceve per un involucro (§ 2.4) quando lo scrittore è uno dei vettori: la sua chiave, o `k` dalla sua radice. */
  private fun wrapperOk(groupId: String, json: String): Boolean {
    val o = try {
      GroupSigned.parse(Json.parseToJsonElement(json).jsonObject)
    } catch (_: PeopleDetected) {
      return false
    }
    val writer = people.firstOrNull { it.str("mailbox") == o.writer } ?: return false
    val sign = o.writerKeys?.let { k -> k.takeIf { it.epoch == o.writerEpoch && it.signedBy(b64(writer.str("rootPub"))) }?.sign ?: return false }
      ?: writer["works"]!!.jsonArray.map { it.jsonObject }.firstOrNull { it["epoch"]!!.jsonPrimitive.int == o.writerEpoch }?.let { b64(it.str("sign")) }
      ?: return false
    return GroupSigned.signedBy(o, groupId, sign)
  }

  private fun keysOf(e: JsonElement, out: MutableSet<String> = HashSet()): Set<String> {
    when (e) {
      is JsonObject -> e.forEach { (k, x) -> out += k; keysOf(x, out) }
      is JsonArray -> e.forEach { keysOf(it, out) }
      is JsonPrimitive -> if (e.isString && e.content.startsWith("{")) runCatching { keysOf(Json.parseToJsonElement(e.content), out) }
    }
    return out
  }
}
