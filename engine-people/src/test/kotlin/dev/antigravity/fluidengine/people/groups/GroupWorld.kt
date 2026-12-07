package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.PersonCode
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

/**
 * F8.132 · M-26 · Il banco delle prove del controllore e del costruttore: persone vere (radice, chiavi di lavoro, semi
 * dei gettoni), un gruppo con **un telefono per persona** (ognuno tiene il suo ultimo atto valido e controlla ogni atto
 * da sé), e **Mara**: uno Store modificato che scrive gli atti a mano coi pezzi del passo 1, firmandoli lei.
 */
internal fun id(): String = PampaBase64.encode(PampaCrypto.random(16))

internal const val AT = 1_764_000_000_000L

internal class Person(val name: String) {
  val root: Ed25519Key = Ed25519Key.random()
  val works = sortedMapOf(1 to WorkKeys.create(root, 1))
  val work: WorkKeys get() = works.getValue(works.lastKey())
  val mailbox: String = PersonCode.mailboxOf(root.publicKey)
  val code: String = PersonCode.of(root.publicKey)
  val mineral: ByteArray = PampaCrypto.random(16)
  var m: String = id()

  fun member(n: Int, work: WorkKeys = this.work) = StateMember(name, code, mailbox, PampaBase64.encode(root.publicKey), work.public, mineral, n, m)

  fun reader(known: Map<String, ByteArray> = emptyMap()) = GroupReader(mailbox, code, root.publicKey, works.toMap(), known)

  fun seed(group: String, w: Int = work.epoch): ByteArray = GroupTokens.seed(works.getValue(w), group, m)

  fun token(group: String, n: Long, w: Int = work.epoch) = TokenRow.token(mailbox, GroupTokens.token(seed(group, w), n), w, n)

  fun reserve(group: String, admin: Person, i: Long) = TokenRow.reserve(mailbox, GroupTokens.reserve(seed(group), admin.mailbox, i), work.epoch, admin.mailbox, i)

  /** Chiavi di lavoro nuove, firmate dalla radice (punto 18). */
  fun renew(): WorkKeys = WorkKeys.create(root, work.epoch + 1).also { works[it.epoch] = it }

  override fun toString(): String = name
}

/** Un gruppo vero, con un telefono per ogni membro. Il primo nome crea il gruppo. */
internal class World(vararg names: String) {
  val group: String = id()
  val n: ByteArray = PampaCrypto.random(16)
  var f: String = GroupQueueIds.created(n)
  val people: List<Person> = names.map(::Person)

  /** L'ultimo atto valido secondo il costruttore. */
  lateinit var truth: ValidState

  /** L'ultimo numero dato dal server, anche a un atto scartato. */
  var lastR = 0L

  /** Ogni telefono e il suo ultimo atto valido, controllato da sé. */
  val views = linkedMapOf<Person, ValidState>()

  operator fun get(name: String): Person = people.first { it.name == name }

  fun create(name: String = "Gita in Val d’Orcia"): GroupBuilt {
    val p = people[0]
    val built = GroupBuilder.create(group, f, name, p.member(1), p.work, p.token(group, 1))
    lastR = 1
    truth = built.next
    val v = GroupChecker.created(built.queued(), group, f, p.reader())
    assertTrue("$v", v is GroupVerdict.Valid)
    views[p] = (v as GroupVerdict.Valid).state
    return built
  }

  fun nextN(): Int = truth.body.members.maxOf { it.n } + 1

  /** [p] chiede di entrare (`ingresso` col suo primo gettone) e [by] scrive l'atto; con [forward] porta l'`inoltro` di un altro. */
  fun join(p: Person, by: Person = people[0], forward: Person? = null): GroupBuilt {
    p.m = id()
    val built = build(by, listOf(joinGesture(p, forward)))
    commit(built)
    val inviter = forward ?: by
    val v = GroupChecker.first(built.queued(), group, f, p.reader(), p.m, inviter.mailbox, inviter.root.publicKey, AT)
    assertTrue("${p.name}: $v", v is GroupVerdict.Valid)
    views[p] = (v as GroupVerdict.Valid).state
    return built
  }

  fun joinGesture(p: Person, forward: Person? = null): GroupGesture.Join {
    val tok = p.token(group, 1)
    val req = GroupRequests.ingresso(group, AT, p.m, tok.token, p.work.epoch, 1, p.mailbox, p.work)
    val fw = forward?.let { GroupForward.sign(group, f, p.m, p.mailbox, AT + GroupForward.VALID_MS, it.mailbox, it.work) }
    return GroupGesture.Join(p.member(nextN()), req, tok, fw)
  }

  fun esco(p: Person): JsonObject = GroupRequests.esco(group, AT, f, p.m, p.mailbox, p.work)

  fun build(writer: Person, gestures: List<GroupGesture>, reserves: Map<String, TokenRow> = emptyMap(), r: Long = lastR + 1): GroupBuilt =
    GroupBuilder.build(truth, r, writer.mailbox, writer.work, gestures, reserves)

  /** Scrive l'atto e lo fa controllare a ogni telefono: tutti lo trovano valido. */
  fun step(writer: Person, vararg gestures: GroupGesture, reserves: Map<String, TokenRow> = emptyMap()): GroupBuilt =
    build(writer, gestures.toList(), reserves).also { commit(it) }

  /**
   * Il server prende l'atto: ogni telefono lo controlla. Chi resta nel gruppo lo trova valido, con la stessa impronta;
   * chi esce o è tolto lo lascia.
   */
  fun commit(built: GroupBuilt, move: GroupMove? = null) {
    lastR = built.act.r
    truth = built.next
    if (move != null) f = move.f
    val q = built.queued()
    for ((p, view) in views.toMap()) {
      val stays = built.body.member(p.mailbox) != null
      when (val v = GroupChecker.check(view, q, p.reader(), move)) {
        is GroupVerdict.Valid -> {
          assertArrayEquals(built.act.print, v.state.print)
          assertEquals(built.body.text(), v.state.body.text())
          if (stays) views[p] = v.state else views.remove(p)
        }
        is GroupVerdict.RemovedMe, GroupVerdict.Unopened -> if (stays) fail("${p.name}: $v") else views.remove(p)
        is GroupVerdict.Rejected -> fail("${p.name}: $v ${v.why}")
      }
    }
  }

  /** Il verdetto di ogni telefono su [act], senza applicarlo. */
  fun verdicts(act: QueuedAct, move: GroupMove? = null): Map<Person, GroupVerdict> =
    views.mapValues { (p, view) -> GroupChecker.check(view, act, p.reader(), move) }

  fun verdicts(act: GroupAct, move: GroupMove? = null) = verdicts(QueuedAct.of(act), move)

  /** Un atto scartato da tutti consuma comunque il suo numero (punto 1). */
  fun skipped(act: GroupAct) {
    lastR = act.r
  }

  fun op(by: Person, gesture: String, a: Person? = null, name: String? = null, i: Int? = null, req: JsonObject? = null, inoltro: JsonObject? = null, op: String = id()) =
    GroupOp(op, by.mailbox, gesture, a?.mailbox, a?.m, name, i, req, inoltro)

  /**
   * **Mara**: un atto scritto a mano, firmato da [signer] (uno Store modificato), coi pezzi del passo 1 nell'ordine del
   * punto 1. Ogni campo dello stato si sceglie; i pacchetti si possono guastare con [pk] **prima** della firma, così la
   * colpa si vede sui byte firmati.
   */
  fun mara(
    signer: Person,
    ops: List<GroupOp>,
    newEpoch: Boolean,
    members: List<StateMember> = truth.body.members,
    admins: List<String> = truth.body.admins,
    pr: String? = truth.body.pr,
    name: String = truth.body.name,
    key: ByteArray = if (newEpoch) GroupKeys.newEpochKey() else truth.key,
    epoch: Int = truth.body.epoch + if (newEpoch) 1 else 0,
    ku: List<ByteArray>? = null,
    kc: ByteArray? = null,
    rows: List<TokenRow>? = null,
    removed: List<Removed> = emptyList(),
    r: Long = lastR + 1,
    p: ByteArray = truth.print,
    queue: String = f,
    signerWork: WorkKeys = signer.work,
    prev: ValidState = truth,
    pk: (GroupStateBody, List<ByteArray>) -> List<ByteArray> = { _, x -> x },
  ): GroupAct {
    val kuNew = ku ?: if (newEpoch) (prev.body.ku + listOf(GroupKeys.used(key, group))).takeLast(GroupLimits.KEYS_USED) else prev.body.ku
    val kcNew = kc ?: if (newEpoch) GroupKeys.check(key, group, epoch) else prev.body.kc
    val rowsNew = rows ?: members.map { x -> prev.row(x.mailbox) ?: error("manca la riga di ${x.name}") }
    val tk = GroupTokenTable.seal(key, group, queue, r, rowsNew)
    val th = GroupTokenTable.hash(tk)
    val body = GroupStateBody(group, queue, r, p, ops, name, epoch, kcNew, kuNew, th, admins, pr, members)
    val carry = signerWork.epoch != prev.body.member(signer.mailbox)?.work?.epoch
    val state = SignedState.seal(body, signer.mailbox, signerWork, carry)
    val packets = pk(body, if (newEpoch) members.map { GroupPackets.packet(key, group, queue, r, epoch, it.mailbox, it.work.enc) } else emptyList())
    val outs = removed.map { GroupPackets.out(key, group, queue, r, it.mailbox, it.enc, state) }
    val ph = GroupPackets.ph(packets.map(GroupPackets::hash), outs.map(GroupPackets::hash))
    val fp = GroupStateCipher.fp(signerWork, state.hash(), ph)
    val c = GroupStateCipher.seal(key, group, queue, r, state, fp)
    return GroupAct(r, tk, th, state, packets, outs, ph, fp, c)
  }

  /** La voce di [x] nello stato di adesso. */
  fun entry(x: Person): StateMember = truth.body.member(x.mailbox) ?: error("${x.name} non è nel gruppo")
}

/** In breve, per confrontare i verdetti di telefoni diversi. */
internal fun GroupVerdict.summary(): String = when (this) {
  is GroupVerdict.Valid -> "valido " + PampaBase64.encode(state.print)
  is GroupVerdict.RemovedMe -> "tolto " + PampaBase64.encode(print)
  is GroupVerdict.Rejected -> "scartato $fault ${who ?: "-"}"
  GroupVerdict.Unopened -> "in sospeso"
}

/** Tutti i telefoni scartano l'atto per [fault], e `who` è [who] (o manca). */
internal fun assertRejected(verdicts: Map<Person, GroupVerdict>, fault: GroupFault, who: Person?) {
  assertTrue("nessun telefono", verdicts.isNotEmpty())
  for ((p, v) in verdicts) {
    assertTrue("${p.name}: ${v.summary()}", v is GroupVerdict.Rejected)
    v as GroupVerdict.Rejected
    assertEquals("${p.name}: ${v.why}", fault, v.fault)
    assertEquals("${p.name}: who", who?.mailbox, v.who)
  }
}

internal fun assertRejected(verdicts: Map<Person, GroupVerdict>, fault: GroupFault) {
  for ((p, v) in verdicts) {
    assertTrue("${p.name}: ${v.summary()}", v is GroupVerdict.Rejected)
    assertEquals("${p.name}: ${(v as GroupVerdict.Rejected).why}", fault, v.fault)
  }
}

/** Il costruttore rifiuta il gesto con [fault]: uno Store onesto non lo manda. */
internal fun assertRefused(fault: GroupFault, block: () -> Unit) {
  try {
    block()
    fail("il costruttore ha scritto un atto che gli altri scartano")
  } catch (e: GroupRuleBroken) {
    assertEquals(e.message, fault, e.fault)
  }
}
