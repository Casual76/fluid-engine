package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.GroupSigned
import dev.antigravity.fluidengine.people.crypto.PersonCode
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132 · M-26 · Il peso di uno stato da 100 membri (§ 3.8 punto 17: «si misura presto, prima dei vettori»). Lo stato
 * pieno: 100 membri con chiavi vere e firme della radice, 256 impronte in `ku`, 10 amministratori col protetto, `k`
 * nell'involucro e un `ops` con due richieste firmate e un `inoltro`. Due misure: nomi normali, e il caso peggiore che il
 * server permette (40 virgolette: l'escape le raddoppia nel `d` e di nuovo nell'involucro).
 */
class GroupStateSizeTest {
  private val group = PampaBase64.encode(ByteArray(16) { (0xb0 + it).toByte() })
  private val f = PampaBase64.encode(ByteArray(16) { (0xf0 + it).toByte() })

  private class Person(val root: Ed25519Key, val work: WorkKeys) {
    val mailbox: String = PersonCode.mailboxOf(root.publicKey)
  }

  private fun people(n: Int) = List(n) { val root = Ed25519Key.random(); Person(root, WorkKeys.create(root, 1 + it % 3)) }

  private fun state(people: List<Person>, nameOf: (Int) -> String): SignedState {
    val members = people.mapIndexed { i, p ->
      StateMember(nameOf(i), PersonCode.of(p.root.publicKey), p.mailbox, PampaBase64.encode(p.root.publicKey), p.work.public, PampaCrypto.random(16), i + 1, PampaBase64.encode(PampaCrypto.random(16)))
    }
    val admins = people.take(GroupLimits.ADMINS).map { it.mailbox }
    val writer = people[1]
    val joiner = people.last()
    val op = PampaBase64.encode(PampaCrypto.random(16))
    val ingresso = GroupEnvelopes.seal(GroupLabels.REQUEST_SIG, group, joiner.mailbox, joiner.work, buildJsonObject {
      put("t", "ingresso"); put("v", 1); put("at", 1_764_000_000_000L); put("m", members.last().m)
      put("tp", PampaBase64.encode(PampaCrypto.random(32))); put("w", joiner.work.epoch); put("n", 1)
    }.toString(), carryKeys = false)
    val inoltro = buildJsonObject { put("w", people[0].mailbox); put("e", 1); put("exp", 1_764_604_800_000L); put("s", PampaBase64.encode(PampaCrypto.random(64))) }
    val keysOf = people[5]
    val chiavi = GroupEnvelopes.seal(GroupLabels.REQUEST_SIG, group, keysOf.mailbox, keysOf.work, buildJsonObject {
      put("t", "chiavi-membro"); put("v", 1); put("at", 1_764_000_000_000L); put("f", f); put("m", members[5].m)
      put("tp", PampaBase64.encode(PampaCrypto.random(32))); put("w", keysOf.work.epoch); put("n", 3)
    }.toString(), carryKeys = true)
    val ops = listOf(
      GroupOp(op, writer.mailbox, GroupGestures.ENTRA, joiner.mailbox, members.last().m, req = ingresso, inoltro = inoltro),
      GroupOp(op, writer.mailbox, GroupGestures.CHIAVI_MEMBRO, keysOf.mailbox, members[5].m, req = chiavi),
    )
    val body = GroupStateBody(
      group, f, 4_000_000_000L, PampaCrypto.random(32), ops, nameOf(1000), 9999, PampaCrypto.random(32),
      List(GroupLimits.KEYS_USED) { PampaCrypto.random(16) }, PampaCrypto.random(32), admins, admins[0], members,
    )
    return SignedState.seal(body, writer.mailbox, writer.work, carryKeys = true)
  }

  @Test
  fun `uno stato da 100 membri pesa meno di 128 KB, anche coi nomi peggiori`() {
    val people = people(GroupLimits.MEMBERS)
    val normal = state(people) { "Compagno ${it + 1}" }
    val worst = state(people) { "\"".repeat(40) }
    val accented = state(people) { "è".repeat(40) }
    println("[peso-stato] membri=${GroupLimits.MEMBERS} nomi-normali=${normal.bytes.size} nomi-accentati-40=${accented.bytes.size} nomi-peggiori-40-virgolette=${worst.bytes.size} tetto=${GroupLimits.STATE_MAX_BYTES}")
    assertTrue("nomi normali: ${normal.bytes.size} byte", normal.bytes.size < GroupLimits.STATE_MAX_BYTES)
    assertTrue("nomi peggiori: ${worst.bytes.size} byte", worst.bytes.size < GroupLimits.STATE_MAX_BYTES)
    assertTrue("nomi accentati: ${accented.bytes.size} byte", accented.bytes.size < GroupLimits.STATE_MAX_BYTES)
    // Lo stato si rilegge com'è: stessi byte del `d`, e la firma torna con la chiave di chi scrive.
    val back = SignedState.parse(worst.bytes)
    val body = GroupStateBody.parse(back.opened.d)
    assertEquals(back.opened.d, body.text())
    assertEquals(100, body.members.size)
    assertTrue(GroupEnvelopes.signedBy(GroupLabels.STATE_SIG, back.opened, group, people[1].work.sign.publicKey))
    assertTrue("non vale come messaggio", !GroupSigned.signedBy(back.opened, group, people[1].work.sign.publicKey))
  }
}
