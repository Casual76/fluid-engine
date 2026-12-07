package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.TestResources
import dev.antigravity.fluidengine.people.b64
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.GroupMemberKeys
import dev.antigravity.fluidengine.people.crypto.GroupSigned
import dev.antigravity.fluidengine.people.crypto.MyKeys
import dev.antigravity.fluidengine.people.crypto.PeoplePrints
import dev.antigravity.fluidengine.people.crypto.PersonCard
import dev.antigravity.fluidengine.people.crypto.PersonCode
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.crypto.WorkPublic
import dev.antigravity.fluidengine.people.crypto.X25519Key
import dev.antigravity.fluidengine.people.toHex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132 · M-26 · I vettori dei gruppi veri (§ 3.8 punto 22), scritti **senza** l'engine da
 * `vettori/genera-vettori-gruppi.mjs.txt` (Node 24 e OpenSSL; HPKE fatto a mano dall'RFC 9180). L'engine rifà gli
 * stessi byte con Bouncy Castle: la rimozione completa nell'ordine del punto 1, i byte dello spostamento nei tre casi,
 * la creazione, i semi, le forme delle `CDXB`, il `riscontro`, `st` e `seal.n`.
 */
class GroupVectorsTest {
  private val v = TestResources.json("vettori/gruppi-m26.json")
  private val group = v.s("group")
  private val at = v.l("at")
  private val people = v["people"]!!.jsonArray.map { it.jsonObject }
  private fun person(name: String, epoch: Int = 1) = people.single { it.s("name") == name && it.l("workEpoch") == epoch.toLong() }
  private val ada = person("Ada")
  private val bruno = person("Bruno")
  private val carlo = person("Carlo")
  private val daria = person("Dària")
  private val daria2 = person("Dària", 2)
  private val elena = person("Elena")

  private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
  private fun JsonObject.l(k: String) = this[k]!!.jsonPrimitive.content.toLong()
  private fun JsonObject.o(k: String) = this[k]!!.jsonObject
  private fun JsonObject.list(k: String) = this[k]!!.jsonArray.map { it.jsonPrimitive.content }

  private fun root(p: JsonObject) = Ed25519Key.fromPrivate(b64(p.s("rootSeed")))
  private fun work(p: JsonObject): WorkKeys {
    val enc = X25519Key.fromPrivate(b64(p.s("encSeed")))
    val sign = Ed25519Key.fromPrivate(b64(p.s("signSeed")))
    val epoch = p.l("workEpoch").toInt()
    return WorkKeys(epoch, enc, sign, root(p).sign(WorkPublic.signatureInput(epoch, enc.publicKey, sign.publicKey)))
  }
  private fun member(p: JsonObject) = StateMember(p.s("name"), p.s("code"), p.s("mailbox"), p.s("rootPub"), work(p).public, b64(p.s("mineral")), p.l("n").toInt(), p.s("m"))
  private fun card(name: String) = v.o("cards").o(name).let { PersonCard.verify(it.s("card"), it.s("sig")) }

  @Test
  fun `le persone - radice, codice, casella, chiavi di lavoro e membri dello stato sono gli stessi byte`() {
    for (p in people) {
      val r = root(p)
      assertEquals(p.s("rootPub"), PampaBase64.encode(r.publicKey))
      assertEquals(p.s("code"), PersonCode.of(r.publicKey))
      assertEquals(p.s("mailbox"), PersonCode.mailboxOf(r.publicKey))
      val w = work(p)
      assertEquals(p.s("enc"), PampaBase64.encode(w.enc.publicKey))
      assertEquals(p.s("sign"), PampaBase64.encode(w.sign.publicKey))
      assertEquals(p.s("sig"), PampaBase64.encode(w.sig))
      val m = member(p)
      val me = MyKeys("x", "x", ByteArray(32), emptyMap())
      assertEquals(w.public, GroupMemberKeys.verify(m.code, m.mailbox, m.root, PampaBase64.encode(m.work.enc), PampaBase64.encode(m.work.sign), m.work.epoch, PampaBase64.encode(m.work.sig), emptyList(), me))
    }
    // Le schede firmate di Ada e di Elena (dentro invito-gruppo e l'ingresso inoltrato) sono quelle del contratto.
    assertEquals(ada.s("mailbox"), card("ada").mailbox)
    assertEquals(elena.s("mailbox"), card("elena").mailbox)
  }

  @Test
  fun `la creazione, kc e ku sono gli stessi byte`() {
    val c = v.o("creation")
    assertEquals(c.s("f"), GroupQueueIds.created(b64(c.s("n"))))
    val k = v.o("keys")
    assertEquals(k.s("kc3"), PampaBase64.encode(GroupKeys.check(b64(k.s("K3")), group, 3)))
    for (i in 1..3) assertEquals(k.s("ku$i"), PampaBase64.encode(GroupKeys.used(b64(k.s("K$i")), group)))
  }

  @Test
  fun `i byte dello spostamento - senza protetto, con protetto e con dieci amministratori`() {
    val m = v.o("move")
    val key = b64(m.s("key"))
    assertEquals(m.s("x1"), PampaBase64.encode(GroupQueueIds.moveSecret(key, group, m.s("f"), m.l("r"), 1)))
    assertEquals(m.s("x2"), PampaBase64.encode(GroupQueueIds.moveSecret(key, group, m.s("f"), m.l("r"), 2)))
    val cases = m["cases"]!!.jsonArray.map { it.jsonObject }
    assertEquals(listOf("senza-protetto", "con-protetto", "dieci-amministratori"), cases.map { it.s("name") })
    for (c in cases) {
      val pa = (c["pa"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
      val bytes = GroupQueueIds.moveBytes(b64(c.s("x")), c.list("a"), pa)
      assertEquals(c.s("name"), c.s("bytes"), bytes.toHex())
      assertEquals(c.s("name"), c.s("f"), GroupQueueIds.moved(b64(c.s("x")), c.list("a"), pa))
    }
    assertEquals(10, cases[2].list("a").size)
    // Lo stesso segreto con un altro `a`, o senza il protetto, dà un'altra fila: nessun telefono onesto la segue.
    assertFalse(cases[0].s("f") == cases[1].s("f"))
  }

  @Test
  fun `i semi - gettoni, riserve e gettoni di risposta di ogni dispositivo sono gli stessi`() {
    val s = v.o("seeds")
    val g = GroupTokens.seed(work(daria), group, s.s("m"))
    assertEquals(s.s("g"), PampaBase64.encode(g))
    assertEquals(s.s("token1"), PampaBase64.encode(GroupTokens.token(g, 1)))
    assertEquals(s.s("token2"), PampaBase64.encode(GroupTokens.token(g, 2)))
    assertEquals(s.s("reserveBruno1"), PampaBase64.encode(GroupTokens.reserve(g, bruno.s("mailbox"), 1)))
    assertEquals(s.s("reply7"), PampaBase64.encode(GroupTokens.reply(g, 7)))
    assertEquals(s.s("token1Print"), PeoplePrints.delivery(GroupTokens.token(g, 1)))
    // Con le chiavi di lavoro nuove il seme cambia: un telefono rubato, dopo il rinnovo, non sa i gettoni nuovi.
    assertFalse(g.contentEquals(GroupTokens.seed(work(daria2), group, s.s("m"))))
  }

  @Test
  fun `il seme dei sigilli - le formule e i vettori di F8_115, e st e seal_n in un messaggio`() {
    val s = v.o("sealSeed")
    assertEquals(s.s("withN"), GroupSealSeed.withN(b64(s.s("n")), s.s("mid")).toString())
    assertEquals(s.s("withoutN"), GroupSealSeed.withoutN(s.s("group"), s.s("author"), s.s("mid")).toString())
    val c = v.o("content")
    val r = v.o("removal")
    val base = ChatTypes.messaggio(c.s("mid"), at, "Ci vediamo alle 9", seal = "sorpresa")
    val withFields = GroupContent.withGroupFields(base, GroupContent.st(r.l("r"), b64(r.s("print"))), b64(c.s("n")))
    assertEquals(c.s("messaggio"), withFields.toString())
    assertEquals(c.s("seed"), GroupContent.sealSeed(withFields, group, bruno.s("mailbox")).toString())
    assertEquals(c.s("seedWithoutN"), GroupContent.sealSeed(base, group, bruno.s("mailbox")).toString())
    val moved = v.o("move")["cases"]!!.jsonArray[1].jsonObject.s("f")
    assertEquals(c.s("stMoved"), GroupContent.st(1, b64(r.s("print")), moved).toString())
  }

  @Test
  fun `la rimozione completa nell'ordine del punto 1 - tk, th, stato, pk, out, ph, fp, c e impronta`() {
    val r = v.o("removal")
    val key = b64(r.s("key"))
    val f = v.o("creation").s("f")
    val rr = r.l("r")
    val seedAda = GroupTokens.seed(work(ada), group, ada.s("m"))
    val seedBruno = GroupTokens.seed(work(bruno), group, bruno.s("m"))
    val seedDaria = GroupTokens.seed(work(daria), group, daria.s("m"))
    val rows = listOf(
      TokenRow.reserve(ada.s("mailbox"), GroupTokens.reserve(seedAda, bruno.s("mailbox"), 1), 1, bruno.s("mailbox"), 1),
      TokenRow.token(bruno.s("mailbox"), GroupTokens.token(seedBruno, 2), 1, 2),
      TokenRow.reserve(daria.s("mailbox"), GroupTokens.reserve(seedDaria, bruno.s("mailbox"), 1), 1, bruno.s("mailbox"), 1),
    )
    assertEquals(r.s("tkPlain"), GroupTokenTable.plain(rows).decodeToString())
    val stated = Json.parseToJsonElement(r.s("d")).jsonObject
    val k = v.o("keys")
    val act = GroupActs.assemble(
      key = key, group = group, f = f, r = rr, rows = rows,
      stateOf = { th ->
        GroupStateBody(
          group, f, rr, b64(r.s("p")),
          listOf(GroupOp(r.s("op"), bruno.s("mailbox"), GroupGestures.TOGLI, carlo.s("mailbox"), carlo.s("m"))),
          stated.s("name"), r.l("epoch").toInt(), GroupKeys.check(key, group, 3),
          listOf(GroupKeys.used(b64(k.s("K1")), group), GroupKeys.used(b64(k.s("K2")), group), GroupKeys.used(key, group)), th,
          listOf(ada.s("mailbox"), bruno.s("mailbox")), ada.s("mailbox"), listOf(member(ada), member(bruno), member(daria)),
        )
      },
      newEpoch = true,
      removed = listOf(Removed(carlo.s("mailbox"), work(carlo).enc.publicKey)),
      writerMailbox = bruno.s("mailbox"), writer = work(bruno),
      tkNonce = b64(r.s("tkNonce")), cNonce = b64(r.s("cNonce")),
    )
    // 1–2. tk cifrato e th
    assertEquals(r.s("tk"), PampaBase64.encode(act.tk))
    assertEquals(r.s("th"), PampaBase64.encode(act.th))
    // 3. lo stato firmato, che contiene th
    assertEquals(r.s("d"), act.state.opened.d)
    assertEquals(r.s("state"), act.state.text)
    assertEquals(r.s("stateHash"), PampaBase64.encode(act.state.hash()))
    // 4. pk[] nell'ordine dei membri, e out[] per Carlo
    assertEquals(r.s("keyContent"), GroupPackets.keyContent(group, rr, 3, key).decodeToString())
    assertEquals(r.list("pk"), act.pk.map(PampaBase64::encode))
    assertEquals(r.list("out"), act.out.map(PampaBase64::encode))
    // 5–8. ph, fp, c, l'impronta dell'atto
    assertEquals(r.s("ph"), PampaBase64.encode(act.ph))
    assertEquals(r.s("fp"), PampaBase64.encode(act.fp))
    assertEquals(r.s("c"), PampaBase64.encode(act.c))
    assertEquals(r.s("print"), PampaBase64.encode(act.print))
    assertEquals(r.s("short"), GroupActs.shortPrint(act.print))
    // Il corpo per il server.
    assertEquals(r.s("serverBody"), GroupQueueBodies.act(f, 4, r.s("op"), listOf(ada.s("mailbox"), bruno.s("mailbox")), ada.s("mailbox"), act).toString())

    // Chi ha la chiave apre tutto: c dà S e fp, fp vale su H(S) e ph, tk dà le righe.
    val opened = GroupStateCipher.open(key, group, f, rr, act.c)
    assertEquals(r.s("state"), opened.state.text)
    assertTrue(Ed25519Key.verify(work(bruno).sign.publicKey, GroupStateCipher.fpInput(opened.state.hash(), act.ph), opened.fp))
    assertTrue(GroupEnvelopes.signedBy(GroupLabels.STATE_SIG, opened.state.opened, group, work(bruno).sign.publicKey))
    assertEquals(r.s("tkPlain"), GroupTokenTable.plain(GroupTokenTable.open(key, group, f, rr, act.tk)).decodeToString())
    // Ogni membro apre il suo pacchetto, e solo il suo; Carlo apre il suo fuori e ci trova lo stato che lo toglie.
    for ((i, p) in listOf(ada, bruno, daria).withIndex()) {
      val mine = GroupPackets.openPacket(work(p).enc, group, f, rr, p.s("mailbox"), act.pk[i])
      assertNotNull(mine)
      assertArrayEquals(key, mine!!.key)
      assertEquals(3, mine.epoch)
      assertNull(GroupPackets.openPacket(work(p).enc, group, f, rr, p.s("mailbox"), act.pk[(i + 1) % 3]))
    }
    assertNull(GroupPackets.openPacket(work(carlo).enc, group, f, rr, carlo.s("mailbox"), act.pk[0]))
    assertEquals(r.s("state"), GroupPackets.openOut(work(carlo).enc, group, f, rr, carlo.s("mailbox"), act.out[0])!!.text)
  }

  @Test
  fun `le forme delle CDXB e invito-gruppo sono gli stessi byte, e le firme tornano`() {
    val forms = v.o("forms")
    val f = v.o("creation").s("f")
    val r = v.o("removal")
    val rr = r.l("r")
    val print = b64(r.s("print"))
    fun mid(from: Int) = PampaBase64.encode(ByteArray(16) { (from + it).toByte() })
    val seedDaria = GroupTokens.seed(work(daria), group, daria.s("m"))
    val seedDaria2 = GroupTokens.seed(work(daria2), group, daria.s("m"))
    val seedElena = GroupTokens.seed(work(elena), group, elena.s("m"))
    val elenaToken = GroupTokens.token(seedElena, 1)
    val ingressoReq = GroupRequests.ingresso(group, at, elena.s("m"), elenaToken, 1, 1, elena.s("mailbox"), work(elena))
    val escoReq = GroupRequests.esco(group, at, f, daria.s("m"), daria.s("mailbox"), work(daria))
    val newToken = GroupTokens.token(seedDaria2, 1)
    val chiaviReq = GroupRequests.chiaviMembro(group, at, f, daria.s("m"), newToken, 1, daria.s("mailbox"), work(daria2))
    val renewToken = GroupTokens.token(seedDaria, 3)
    val rinnovaReq = GroupRequests.rinnova(group, at, f, daria.s("m"), renewToken, 1, 3, daria.s("mailbox"), work(daria))
    val exp = at + GroupForward.VALID_MS
    val inoltro = GroupForward.sign(group, f, elena.s("m"), elena.s("mailbox"), exp, ada.s("mailbox"), work(ada))
    val invite = PampaBase64.encode(ByteArray(32) { (0x99 + it).toByte() })
    val name = Json.parseToJsonElement(r.s("d")).jsonObject.s("name")

    val built = mapOf(
      "fila" to GroupMessages.fila(mid(0x41), at, group, f, rr),
      "riserva" to GroupMessages.riserva(mid(0x42), at, group, daria.s("m"), 1, 1, GroupTokens.reserve(seedDaria, bruno.s("mailbox"), 1)),
      "esco" to GroupMessages.esco(mid(0x43), at, group, escoReq),
      "chiavi-membro" to GroupMessages.chiaviMembro(mid(0x44), at, group, chiaviReq, newToken),
      "rinnova" to GroupMessages.rinnova(mid(0x45), at, group, rinnovaReq, renewToken),
      "ingresso" to GroupMessages.ingresso(mid(0x46), at, group, ingressoReq, elenaToken, invite = invite),
      "inoltro" to GroupMessages.ingresso(mid(0x47), at, group, ingressoReq, elenaToken, joiner = card("elena"), inoltro = inoltro),
      "ingresso-mio" to GroupMessages.ingressoMio(mid(0x48), at, group, elena.s("m"), ada.s("mailbox"), ada.s("rootPub")),
      "ingresso-esito" to GroupMessages.ingressoEsito(mid(0x49), at, group, f, rr, print, elena.s("m"), true),
      "riallinea" to GroupMessages.riallinea(mid(0x4a), at, group, f, rr),
      "scartato" to GroupMessages.scartato(mid(0x4b), at, group, f, rr, print),
      "ripresa" to GroupMessages.ripresa(mid(0x4c), at, group, f, ada.s("m"), 2, GroupTokens.reply(seedDaria, 7), rr, print),
      "pacchetti-ripresa" to GroupMessages.pacchettiRipresa(mid(0x4d), at, group, f, ada.s("m"), listOf(GroupMessages.Redo(rr, 0, b64(r.list("pk")[0]))), emptyList()),
      "riscontro" to GroupMessages.riscontro(mid(0x4e), at, group, f, rr, print, ada.s("m"), work(daria)),
      "invito-gruppo" to GroupMessages.invitoGruppo(mid(0x4f), at, group, name, invite, card("ada")),
    )
    assertEquals(forms.keys, built.keys)
    for ((k, o) in built) assertEquals(k, forms.s(k), o.toString())
    // Le 13 forme delle CDXB, più l'inoltro (un ingresso) e invito-gruppo (una PMX1).
    assertEquals(GroupMessages.CDXB_TYPES, built.values.map { it.s("t") }.toSet() - GroupMessages.INVITO_GRUPPO)

    // Le richieste firmate si aprono con la chiave di chi chiede, e solo col loro tipo.
    assertEquals(elena.s("m"), GroupRequests.open(ingressoReq, group, GroupRequests.INGRESSO, work(elena).sign.publicKey).s("m"))
    assertEquals(f, GroupRequests.open(escoReq, group, GroupRequests.ESCO, work(daria).sign.publicKey).s("f"))
    val keys = GroupSigned.parse(chiaviReq).writerKeys!!
    assertTrue(keys.signedBy(b64(daria.s("rootPub"))))
    assertEquals(PeoplePrints.delivery(newToken), GroupRequests.open(chiaviReq, group, GroupRequests.CHIAVI_MEMBRO, keys.sign).s("tp"))
    assertEquals(3L, GroupRequests.open(rinnovaReq, group, GroupRequests.RINNOVA, work(daria).sign.publicKey).l("n"))
    assertTrue(GroupForward.valid(inoltro, group, f, elena.s("m"), elena.s("mailbox"), work(ada).sign.publicKey, at))
    assertFalse("scaduto", GroupForward.valid(inoltro, group, f, elena.s("m"), elena.s("mailbox"), work(ada).sign.publicKey, exp + 1))
    assertFalse("per un'altra appartenenza", GroupForward.valid(inoltro, group, f, daria.s("m"), elena.s("mailbox"), work(ada).sign.publicKey, at))
    assertTrue(GroupMessages.riscontroValid(built.getValue("riscontro"), work(daria).sign.publicKey))
    assertFalse(GroupMessages.riscontroValid(built.getValue("riscontro"), work(ada).sign.publicKey))
  }
}
