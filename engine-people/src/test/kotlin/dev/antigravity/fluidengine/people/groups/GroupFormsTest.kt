package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.GroupSigned
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.PeopleHpke
import dev.antigravity.fluidengine.people.crypto.PeoplePrints
import dev.antigravity.fluidengine.people.crypto.PersonCode
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.crypto.X25519Key
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F8.132 · M-26 · Le forme dei gruppi oltre i vettori: i pacchetti da conti fissi (si rifanno uguali, si aprono con
 * `PeopleHpke` com'è), **nessun campo vietato nei byte diretti al server**, le regole dei byte dello spostamento, le
 * etichette che tengono separati stato, richieste e messaggi, e i tetti.
 */
class GroupFormsTest {
  private val group = PampaBase64.encode(PampaCrypto.random(16))

  private class Person(val name: String) {
    val root = Ed25519Key.random()
    val work = WorkKeys.create(root, 1)
    val mailbox: String = PersonCode.mailboxOf(root.publicKey)
    val m: String = PampaBase64.encode(PampaCrypto.random(16))
    fun member(n: Int) = StateMember(name, PersonCode.of(root.publicKey), mailbox, PampaBase64.encode(root.publicKey), work.public, PampaCrypto.random(16), n, m)
  }

  private val ada = Person("Ada Rossi")
  private val bruno = Person("Bruno Neri")
  private val carlo = Person("Carlo Bianchi")
  private val daria = Person("Daria Verdi")

  /** Un atto di Bruno che toglie Carlo, con l'epoca nuova [key]. */
  private fun removal(key: ByteArray, f: String, r: Long): GroupAct {
    val stay = listOf(ada, bruno, daria)
    val rows = stay.map { TokenRow.token(it.mailbox, GroupTokens.token(GroupTokens.seed(it.work, group, it.m), 2), 1, 2) }
    val op = PampaBase64.encode(PampaCrypto.random(16))
    return GroupActs.assemble(
      key, group, f, r, rows,
      stateOf = { th ->
        GroupStateBody(
          group, f, r, PampaCrypto.random(32), listOf(GroupOp(op, bruno.mailbox, GroupGestures.TOGLI, carlo.mailbox, carlo.m)),
          "Classe 3B", 3, GroupKeys.check(key, group, 3), listOf(GroupKeys.used(key, group)), th,
          listOf(ada.mailbox, bruno.mailbox), ada.mailbox, stay.mapIndexed { i, p -> p.member(i + 1) },
        )
      },
      newEpoch = true, removed = listOf(Removed(carlo.mailbox, carlo.work.enc.publicKey)),
      writerMailbox = bruno.mailbox, writer = bruno.work,
    )
  }

  @Test
  fun `i pacchetti nascono da conti fissi - chi ha la chiave li rifà uguali, e si aprono con PeopleHpke`() {
    val key = GroupKeys.newEpochKey()
    val f = GroupQueueIds.created(GroupQueueIds.newN())
    val one = GroupPackets.packet(key, group, f, 7, 3, daria.mailbox, daria.work.enc.publicKey)
    val two = GroupPackets.packet(key, group, f, 7, 3, daria.mailbox, daria.work.enc.publicKey)
    assertArrayEquals("stessi conti, stessi byte", one, two)
    // La testa è la pubblica della chiave usa-e-getta, che nasce da K.
    val info = GroupPackets.packetInfo(group, f, 7, daria.mailbox)
    assertArrayEquals(X25519Key.fromPrivate(PampaCrypto.hkdfRaw(key, PampaCrypto.EMPTY, info, 32)).publicKey, one.copyOf(32))
    // È HPKE base standard: l'apre PeopleHpke com'è oggi.
    assertTrue(PeopleHpke.open(daria.work.enc, info, PampaCrypto.EMPTY, one).decodeToString().contains("\"chiave-gruppo\""))
    // Un altro atto, un'altra fila, un altro membro o un'altra chiave danno un altro pacchetto.
    assertFalse(one.contentEquals(GroupPackets.packet(key, group, f, 8, 3, daria.mailbox, daria.work.enc.publicKey)))
    assertFalse(one.contentEquals(GroupPackets.packet(key, group, GroupQueueIds.created(GroupQueueIds.newN()), 7, 3, daria.mailbox, daria.work.enc.publicKey)))
    assertFalse(one.contentEquals(GroupPackets.packet(GroupKeys.newEpochKey(), group, f, 7, 3, daria.mailbox, daria.work.enc.publicKey)))
    assertFalse(one.copyOf(32).contentEquals(GroupPackets.packet(key, group, f, 7, 3, ada.mailbox, ada.work.enc.publicKey).copyOf(32)))
    // Verso una chiave di ordine piccolo non si chiude niente.
    try {
      GroupPackets.packet(key, group, f, 7, 3, daria.mailbox, ByteArray(32))
      fail("chiave debole accettata")
    } catch (_: PeopleDetected) {
    }
  }

  @Test
  fun `chi ha la chiave nuova rifà pacchetti e fuori di un atto e li trova uguali, ph torna, e un pacchetto guasto si vede`() {
    val key = GroupKeys.newEpochKey()
    val f = GroupQueueIds.created(GroupQueueIds.newN())
    val act = removal(key, f, 9)
    val opened = GroupStateCipher.open(key, group, f, 9, act.c)
    val body = GroupStateBody.parse(opened.state.opened.d)
    val redone = body.members.map { GroupPackets.packet(key, group, f, 9, body.epoch, it.mailbox, it.work.enc) }
    assertEquals(act.pk.map(PampaBase64::encode), redone.map(PampaBase64::encode))
    assertArrayEquals(act.out.single(), GroupPackets.out(key, group, f, 9, carlo.mailbox, carlo.work.enc.publicKey, opened.state))
    assertArrayEquals(act.ph, GroupPackets.ph(redone.map(GroupPackets::hash), act.out.map(GroupPackets::hash)))
    assertTrue(Ed25519Key.verify(bruno.work.sign.publicKey, GroupStateCipher.fpInput(opened.state.hash(), act.ph), opened.fp))
    assertArrayEquals(act.th, GroupTokenTable.hash(act.tk))
    // L'impronta dell'atto si rifà anche coi pacchetti buttati, dalle impronte che il server tiene.
    assertArrayEquals(act.print, GroupActs.print(9, PampaCrypto.sha256(act.c), PampaCrypto.sha256(act.tk), act.pk.map(GroupPackets::hash), act.out.map(GroupPackets::hash)))
    // Un pacchetto cambiato dopo la firma: ph non torna più con fp.
    val broken = act.pk.toMutableList().also { it[1] = it[1].copyOf().also { b -> b[40] = (b[40].toInt() xor 1).toByte() } }
    val ph2 = GroupPackets.ph(broken.map(GroupPackets::hash), act.out.map(GroupPackets::hash))
    assertFalse(Ed25519Key.verify(bruno.work.sign.publicKey, GroupStateCipher.fpInput(opened.state.hash(), ph2), opened.fp))
    // c e tk legati all'atto: con un altro numero non si aprono.
    for (wrong in listOf({ GroupStateCipher.open(key, group, f, 10, act.c) }, { GroupTokenTable.open(key, group, f, 10, act.tk) })) {
      try {
        wrong()
        fail("aperto con un altro numero")
      } catch (_: PeopleDetected) {
      }
    }
  }

  @Test
  fun `nessun campo vietato nei byte diretti al server - niente chiavi, gettoni, nomi, membri, appartenenze`() {
    val key = GroupKeys.newEpochKey()
    val n = GroupQueueIds.newN()
    val f = GroupQueueIds.created(n)
    val act = removal(key, f, 5)
    val op = PampaBase64.encode(PampaCrypto.random(16))
    val x = GroupQueueIds.moveSecret(key, group, f, 5, 1)
    val bodies = mapOf(
      "crea" to GroupQueueBodies.create(op, n, ada.mailbox, act),
      "sposta" to GroupQueueBodies.move(op, x, listOf(ada.mailbox, bruno.mailbox), ada.mailbox, act),
      "atto" to GroupQueueBodies.act(f, 4, op, listOf(ada.mailbox, bruno.mailbox), ada.mailbox, act),
      "leggi" to GroupQueueBodies.read(f, 4),
    )
    val allowed = mapOf(
      "crea" to setOf("op", "n", "a", "pa", "c", "tk", "pk", "out"),
      "sposta" to setOf("op", "x", "a", "pa", "r", "c", "tk", "pk", "out"),
      "atto" to setOf("f", "expect", "op", "a", "pa", "c", "tk", "pk", "out"),
      "leggi" to setOf("f", "since"),
    )
    val tokens = listOf(ada, bruno, daria).map { GroupTokens.token(GroupTokens.seed(it.work, group, it.m), 2) }
    val secrets = buildList {
      add(PampaBase64.encode(key))
      add(PampaBase64.encode(GroupKeys.stateKey(key, group, f, 5)))
      add(PampaBase64.encode(GroupKeys.tokensKey(key, group, f, 5)))
      add(group) // l'id del gruppo nelle buste: il server vede solo la fila
      tokens.forEach { add(PampaBase64.encode(it)); add(PeoplePrints.delivery(it)) }
      listOf(ada, bruno, carlo, daria).forEach { add(it.name); add(it.m); add(PampaBase64.encode(it.root.publicKey)); add(PersonCode.of(it.root.publicKey)); add(PampaBase64.encode(it.work.enc.publicKey)) }
      add(daria.mailbox) // un membro che non è amministratore
      add(carlo.mailbox) // chi è tolto
      add("Classe 3B")
    }
    for ((name, body) in bodies) {
      assertEquals(name, allowed.getValue(name), body.keys)
      val text = body.toString()
      for (s in secrets) assertFalse("$name contiene un campo vietato", text.contains(s))
      // Neanche dentro i byte cifrati: niente in chiaro.
      for (blob in blobs(body)) {
        val raw = blob.decodeToString()
        for (s in secrets) assertFalse("$name: testo in chiaro in un campo cifrato", raw.contains(s))
        assertFalse((0..blob.size - 32).any { i -> blob.copyOfRange(i, i + 32).contentEquals(key) })
      }
    }
    assertFalse("nell'atto non ci sono x né n", bodies.getValue("atto").containsKey("x") || bodies.getValue("atto").containsKey("n"))
    assertTrue(act.size < GroupLimits.ACT_MAX_BYTES)
  }

  @Test
  fun `i byte dello spostamento seguono le regole del server, e l'id della fila nuova non si sceglie`() {
    val x = PampaCrypto.random(32)
    val boxes = List(11) { PampaBase64.encode(PampaCrypto.random(16)) }
    for (bad in listOf(
      { GroupQueueIds.moveBytes(x, emptyList(), null) },
      { GroupQueueIds.moveBytes(x, boxes, null) },
      { GroupQueueIds.moveBytes(x, listOf(boxes[0], boxes[0]), null) },
      { GroupQueueIds.moveBytes(x, listOf(boxes[0]), boxes[1]) },
      { GroupQueueIds.moveBytes(ByteArray(31), listOf(boxes[0]), null) },
      { GroupQueueIds.moveSecret(x, group, "f", 1, 11) },
    )) {
      try {
        bad()
        fail("accettato")
      } catch (_: IllegalArgumentException) {
      }
    }
    val ten = boxes.take(10)
    val bytes = GroupQueueIds.moveBytes(x, ten, ten[3])
    assertEquals(GroupLabels.MOVE_QUEUE.length + 32 + 1 + 10 * 23 + 1 + 23, bytes.size)
    // L'ordine di `a` conta (è quello dello stato), e le due rotte non si incontrano: un `n` non dà mai l'id di uno spostamento.
    assertFalse(GroupQueueIds.moved(x, ten, ten[3]) == GroupQueueIds.moved(x, ten.reversed(), ten[3]))
    assertFalse(GroupQueueIds.created(x.copyOf(16)) == GroupQueueIds.moved(x, ten, null))
  }

  @Test
  fun `stato, richieste e messaggi hanno etichette diverse - una firma non vale in un altro posto`() {
    val d = """{"t":"esco","v":1,"at":1,"f":"x","m":"y"}"""
    val req = GroupEnvelopes.seal(GroupLabels.REQUEST_SIG, group, daria.mailbox, daria.work, d, carryKeys = false)
    val opened = GroupSigned.parse(req)
    assertTrue(GroupEnvelopes.signedBy(GroupLabels.REQUEST_SIG, opened, group, daria.work.sign.publicKey))
    assertFalse("non vale come stato", GroupEnvelopes.signedBy(GroupLabels.STATE_SIG, opened, group, daria.work.sign.publicKey))
    assertFalse("non vale come messaggio", GroupSigned.signedBy(opened, group, daria.work.sign.publicKey))
    assertFalse("non vale in un altro gruppo", GroupEnvelopes.signedBy(GroupLabels.REQUEST_SIG, opened, PampaBase64.encode(PampaCrypto.random(16)), daria.work.sign.publicKey))
    try {
      GroupRequests.open(req, group, GroupRequests.RINNOVA, daria.work.sign.publicKey)
      fail("un esco letto come rinnova")
    } catch (_: PeopleDetected) {
    }
    // Un messaggio di gruppo firmato (M-44) non vale come richiesta.
    val msg = GroupSigned.seal(group, daria.mailbox, daria.work, d, carryKeys = false)
    try {
      GroupRequests.open(msg, group, GroupRequests.ESCO, daria.work.sign.publicKey)
      fail("un messaggio letto come richiesta")
    } catch (_: PeopleDetected) {
    }
  }

  @Test
  fun `lo stato senza gettoni e il gettone solo come impronta nelle richieste`() {
    val key = GroupKeys.newEpochKey()
    val f = GroupQueueIds.created(GroupQueueIds.newN())
    val act = removal(key, f, 5)
    val text = act.state.text
    val g = GroupTokens.seed(daria.work, group, daria.m)
    val token = GroupTokens.token(g, 2)
    assertFalse(text.contains(PampaBase64.encode(token)))
    assertFalse(text.contains(PampaBase64.encode(key)))
    val req = GroupRequests.rinnova(group, 1, f, daria.m, GroupTokens.token(g, 3), 1, 3, daria.mailbox, daria.work)
    assertFalse(req.toString().contains(PampaBase64.encode(GroupTokens.token(g, 3))))
    assertTrue(req.toString().contains(PeoplePrints.delivery(GroupTokens.token(g, 3))))
    // Le righe di tk si rileggono come sono.
    val rows = GroupTokenTable.open(key, group, f, 5, act.tk)
    assertEquals(listOf(ada.mailbox, bruno.mailbox, daria.mailbox), rows.map { it.a })
    assertArrayEquals(token, rows[2].token)
    assertNotNull(rows.firstOrNull { !it.isReserve })
  }

  @Test
  fun `gesti fuori dall'elenco, stati e righe storte non passano`() {
    try {
      GroupOp(PampaBase64.encode(PampaCrypto.random(16)), ada.mailbox, "proposta")
      fail("gesto fuori dall'elenco")
    } catch (_: IllegalArgumentException) {
    }
    for (bad in listOf("{}", """{"v":1,"group":"x"}""", "non json", """{"rows":[{"a":"x"}]}""")) {
      try {
        GroupStateBody.parse(bad)
        fail("stato storto accettato")
      } catch (_: PeopleDetected) {
      }
    }
    try {
      SignedState.parse("{\"d\":\"x\"}".toByteArray())
      fail("involucro storto accettato")
    } catch (_: PeopleDetected) {
    }
  }

  private fun blobs(o: JsonObject): List<ByteArray> = o.values.flatMap { e -> strings(e) }.mapNotNull { s -> runCatching { PampaBase64.decode(s) }.getOrNull()?.takeIf { it.size > 64 } }

  private fun strings(e: JsonElement): List<String> = when (e) {
    is JsonPrimitive -> if (e.isString) listOf(e.content) else emptyList()
    is JsonArray -> e.flatMap(::strings)
    is JsonObject -> e.values.flatMap(::strings)
  }
}
