package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.crypto.X25519Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132 · M-26 · **Mara**, uno Store modificato che scrive gli atti a mano coi pezzi del passo 1: i casi «atto
 * costruito a mano» del § 8.2, e lo stesso verdetto su tre telefoni indipendenti.
 */
class GroupMaraTest {
  /** Ada crea (ed è protetta); entrano Bruno, Carlo, Bea e Mara; Bruno e Mara diventano amministratori. */
  private fun classe(): World {
    val w = World("Ada", "Bruno", "Carlo", "Bea", "Mara")
    w.create()
    for (p in w.people.drop(1)) w.join(p)
    w.step(w["Ada"], GroupGesture.Appoint(w["Bruno"].mailbox, w["Bruno"].m), GroupGesture.Appoint(w["Mara"].mailbox, w["Mara"].m))
    return w
  }

  /** Il pacchetto di [victim] chiuso per una chiave che non è la sua: lui non lo apre, gli altri lo rifanno diverso. */
  private fun World.brokenFor(victim: Person): (GroupStateBody, List<ByteArray>) -> List<ByteArray> = { body, pieces ->
    pieces.mapIndexed { i, x -> if (body.members[i].mailbox == victim.mailbox) GroupPackets.packet(truth.key, group, f, body.r, body.epoch, victim.mailbox, X25519Key.random().publicKey) else x }
  }

  private fun World.missingFor(victim: Person): (GroupStateBody, List<ByteArray>) -> List<ByteArray> = { body, pieces ->
    pieces.filterIndexed { i, _ -> body.members[i].mailbox != victim.mailbox }
  }

  private fun World.rotate(signer: Person) = listOf(op(signer, GroupGestures.CHIAVI))

  private fun World.rename(signer: Person, name: String = "Altro") = listOf(op(signer, GroupGestures.NOME, name = name))

  @Test
  fun `un amministratore sostituisce la chiave di un membro - non conta, con who`() {
    val w = classe()
    val (carlo, mara) = listOf(w["Carlo"], w["Mara"])
    // Chiavi di Mara al posto di quelle di Carlo, nella voce di Carlo.
    val mine = w.truth.body.members.map { if (it.mailbox == carlo.mailbox) carlo.member(it.n, WorkKeys.create(mara.root, carlo.work.epoch + 1)) else it }
    assertRejected(w.verdicts(w.mara(mara, w.rename(mara), newEpoch = false, name = "Altro", members = mine)), GroupFault.MEMBER_KEYS, mara)
    // Una radice nuova per la casella di Carlo.
    val root = Ed25519Key.random()
    val other = w.truth.body.members.map { if (it.mailbox == carlo.mailbox) StateMember(it.name, it.code, it.mailbox, PampaBase64.encode(root.publicKey), WorkKeys.create(root, 2).public, it.mineral, it.n, it.m) else it }
    assertRejected(w.verdicts(w.mara(mara, w.rename(mara), newEpoch = false, name = "Altro", members = other)), GroupFault.MEMBER_KEYS, mara)
    // Con il gesto chiavi-membro e una richiesta firmata da Mara.
    val fake = WorkKeys.create(mara.root, 2)
    val tok = TokenRow.token(carlo.mailbox, PampaCrypto.random(32), 2, 1)
    val req = GroupRequests.chiaviMembro(w.group, AT, w.f, carlo.m, tok.token, 1, carlo.mailbox, fake)
    val members = w.truth.body.members.map { if (it.mailbox == carlo.mailbox) carlo.member(it.n, fake) else it }
    val rows = w.truth.rows.map { if (it.a == carlo.mailbox) tok else it }
    assertRejected(w.verdicts(w.mara(mara, listOf(w.op(mara, GroupGestures.CHIAVI_MEMBRO, carlo, req = req)), newEpoch = true, members = members, rows = rows)).filterKeys { it != carlo }, GroupFault.MEMBER_KEYS, mara)
  }

  @Test
  fun `una rinomina con un membro in più - non conta per nessuno, con who`() {
    val w = classe()
    val mara = w["Mara"]
    val friend = Person("Amico")
    val members = w.truth.body.members + friend.member(w.nextN())
    val rows = w.truth.rows + friend.token(w.group, 1)
    assertRejected(w.verdicts(w.mara(mara, w.rename(mara), newEpoch = false, name = "Altro", members = members, rows = rows)), GroupFault.STATE, mara)
  }

  @Test
  fun `una rinomina con un undicesimo amministratore - non conta per nessuno, con who`() {
    val names = listOf("Ada", "Mara") + (1..10).map { "Compagno $it" }
    val w = World(*names.toTypedArray())
    w.create()
    for (p in w.people.drop(1)) w.join(p)
    val (ada, mara) = listOf(w["Ada"], w["Mara"])
    w.step(ada, *w.people.drop(1).take(9).map { GroupGesture.Appoint(it.mailbox, it.m) }.toTypedArray())
    assertEquals(10, w.truth.body.admins.size)
    val eleventh = w.people.last()
    assertRejected(w.verdicts(w.mara(mara, w.rename(mara), newEpoch = false, name = "Altro", admins = w.truth.body.admins + eleventh.mailbox)), GroupFault.STATE, mara)
  }

  @Test
  fun `chiave guasta per un membro qualunque - guasta, mancante o in un altro ordine`() {
    val w = classe()
    val (bea, mara) = listOf(w["Bea"], w["Mara"])
    // Guasta: chi ha la chiave rifà il pacchetto e lo trova diverso; Bea non apre il suo.
    val broken = w.verdicts(w.mara(mara, w.rotate(mara), newEpoch = true, pk = w.brokenFor(bea)))
    assertRejected(broken.filterKeys { it != bea }, GroupFault.PACKETS, mara)
    assertSame(GroupVerdict.Unopened, broken.getValue(bea))
    // Mancante.
    val missing = w.verdicts(w.mara(mara, w.rotate(mara), newEpoch = true, pk = w.missingFor(bea)))
    assertRejected(missing.filterKeys { it != bea }, GroupFault.PACKETS, mara)
    assertSame(GroupVerdict.Unopened, missing.getValue(bea))
    // In un altro ordine: tutti aprono il loro, e tutti lo scartano.
    assertRejected(w.verdicts(w.mara(mara, w.rotate(mara), newEpoch = true, pk = { _, x -> x.reversed() })), GroupFault.PACKETS, mara)
  }

  @Test
  fun `una chiave già usata, anche di prima che Giulia entrasse - non conta per nessuno`() {
    val w = World("Ada", "Bruno", "Mara", "Giulia")
    w.create()
    val old = w.truth.key
    w.join(w["Bruno"])
    w.join(w["Mara"])
    w.step(w["Ada"], GroupGesture.Appoint(w["Mara"].mailbox, w["Mara"].m))
    w.step(w["Ada"], GroupGesture.Rotate)
    w.join(w["Giulia"])
    val mara = w["Mara"]
    val v = w.verdicts(w.mara(mara, w.rotate(mara), newEpoch = true, key = old))
    assertTrue(w["Giulia"] in v.keys)
    assertRejected(v, GroupFault.KEY_USED, mara)
  }

  @Test
  fun `chiavi di lavoro che arretrano - non conta`() {
    val w = classe()
    val (ada, bea, mara) = listOf(w["Ada"], w["Bea"], w["Mara"])
    val newer = bea.renew()
    val tok = bea.token(w.group, 1)
    w.step(ada, GroupGesture.MemberKeys(bea.mailbox, bea.m, GroupRequests.chiaviMembro(w.group, AT, w.f, bea.m, tok.token, 1, bea.mailbox, newer), tok))
    val back = w.truth.body.members.map { if (it.mailbox == bea.mailbox) bea.member(it.n, bea.works.getValue(1)) else it }
    assertRejected(w.verdicts(w.mara(mara, w.rename(mara), newEpoch = false, name = "Altro", members = back)), GroupFault.KEYS_BACK, mara)
  }

  @Test
  fun `atto di chi non è amministratore - i telefoni lo saltano`() {
    val w = classe()
    val carlo = w["Carlo"]
    val act = w.mara(carlo, w.rename(carlo), newEpoch = false, name = "Altro")
    assertRejected(w.verdicts(act), GroupFault.NOT_ADMIN, carlo)
    w.skipped(act)
    w.step(w["Bruno"], GroupGesture.Rename("Classe 3B"))
  }

  @Test
  fun `ingresso con un inoltro su uno stato falso - i vecchi membri scartano, Nina da confermare`() {
    val w = classe()
    val (ada, mara) = listOf(w["Ada"], w["Mara"])
    val nina = Person("Nina").also { it.m = id() }
    val join = w.joinGesture(nina, forward = ada)
    val friends = listOf(Person("Amico 1"), Person("Amico 2"))
    val members = w.truth.body.members + join.member + friends.mapIndexed { i, p -> p.member(join.member.n + 1 + i) }
    val rows = w.truth.rows + join.token + friends.map { it.token(w.group, 1) }
    val act = w.mara(mara, listOf(w.op(mara, GroupGestures.ENTRA, nina, req = join.req, inoltro = join.inoltro)), newEpoch = true, members = members, rows = rows)
    assertRejected(w.verdicts(act), GroupFault.STATE, mara)
    // Nina non ha lo stato di prima: lo prende, ma da confermare (non l'ha firmato Ada).
    val first = GroupChecker.first(QueuedAct.of(act), w.group, w.f, nina.reader(), nina.m, ada.mailbox, ada.root.publicKey, AT) as GroupVerdict.Valid
    assertTrue(first.toConfirm)
    assertEquals(mara.mailbox, first.writer)
  }

  @Test
  fun `tolto con un atto che gli altri scartano - Carlo da confermare, gli altri con who`() {
    val w = classe()
    val (bea, carlo, mara) = listOf(w["Bea"], w["Carlo"], w["Mara"])
    val act = w.mara(
      mara, listOf(w.op(mara, GroupGestures.TOGLI, carlo)), newEpoch = true,
      members = w.truth.body.members - w.entry(carlo), removed = listOf(Removed(carlo.mailbox, carlo.work.enc.publicKey)), pk = w.brokenFor(bea),
    )
    val v = w.verdicts(act)
    val removed = v.getValue(carlo) as GroupVerdict.RemovedMe
    assertEquals(mara.mailbox, removed.writer)
    assertSame(GroupVerdict.Unopened, v.getValue(bea))
    assertRejected(v.filterKeys { it != carlo && it != bea }, GroupFault.PACKETS, mara)
    // La continuazione: un riallinea sopra l'ultimo valido, che Carlo controlla e trova buono.
    w.skipped(act)
    w.step(w["Bruno"], GroupGesture.Realign)
    assertTrue(carlo in w.views.keys)
  }

  @Test
  fun `il server altera tk solo per Bea - scarta senza who`() {
    val w = classe()
    val (ada, bea, carlo) = listOf(w["Ada"], w["Bea"], w["Carlo"])
    val built = w.build(ada, listOf(GroupGesture.Remove(carlo.mailbox, carlo.m)))
    val q = built.queued()
    val forBea = QueuedAct(q.r, q.c, GroupTokenTable.seal(built.key, w.group, w.f, q.r, built.rows), q.pk, q.out)
    val v = GroupChecker.check(w.views.getValue(bea), forBea, bea.reader()) as GroupVerdict.Rejected
    assertEquals(GroupFault.TH, v.fault)
    assertNull(v.who)
    val others = w.verdicts(q).filterKeys { it != bea && it != carlo }
    for ((p, x) in others) assertTrue("${p.name}: ${x.summary()}", x is GroupVerdict.Valid)
  }

  @Test
  fun `chiave guasta al protetto per cento atti, alternati a rinomine`() {
    val w = classe()
    val (ada, bruno, mara) = listOf(w["Ada"], w["Bruno"], w["Mara"])
    repeat(100) { i ->
      val act = w.mara(mara, w.rotate(mara), newEpoch = true, pk = w.brokenFor(ada))
      val v = w.verdicts(act)
      assertSame(GroupVerdict.Unopened, v.getValue(ada))
      assertRejected(v.filterKeys { it != ada }, GroupFault.PACKETS, mara)
      w.skipped(act)
      w.step(mara, GroupGesture.Rename("Classe $i"))
    }
    // Il protetto ha sempre la chiave: l'atto dopo vale per tutti.
    w.step(bruno, GroupGesture.Rotate)
    assertEquals(ada.mailbox, w.truth.body.pr)
  }

  @Test
  fun `la riga del protetto guastata due volte - lui la rifà e sa chi è stato`() {
    val w = classe()
    val (ada, mara) = listOf(w["Ada"], w["Mara"])
    val seed = { x: Int -> if (x in ada.works) ada.seed(w.group, x) else null }
    var used = GroupMyToken.Used().plus(w.truth.row(ada.mailbox)!!)
    var next = 2L
    repeat(2) {
      val before = w.truth.row(ada.mailbox)
      val rows = w.truth.rows.map { if (it.a == ada.mailbox) TokenRow.token(ada.mailbox, PampaCrypto.random(32), ada.work.epoch, 7) else it }
      val key = GroupKeys.newEpochKey()
      val act = w.mara(mara, w.rotate(mara), newEpoch = true, key = key, rows = rows)
      // Per tutti l'atto vale: la riga di Ada la può controllare solo Ada.
      val v = w.verdicts(act)
      for ((p, x) in v) assertTrue("${p.name}: ${x.summary()}", x is GroupVerdict.Valid)
      val mine = v.getValue(ada) as GroupVerdict.Valid
      assertEquals(GroupMyToken.Row.REDO, GroupMyToken.check(mine.myRow!!, before, mine.writer, mine.tokensChange, mine.mine, seed, used))
      assertEquals(mara.mailbox, mine.writer)
      // L'atto vale: lo prendono tutti.
      val state = mine.state
      for (p in w.views.keys.toList()) w.views[p] = (v.getValue(p) as GroupVerdict.Valid).state
      w.truth = state
      w.lastR = act.r
      // Ada la rifà da sé, col gesto gettone.
      val tok = ada.token(w.group, next++)
      used = used.plus(tok)
      w.step(ada, GroupGesture.Token(ada.mailbox, ada.m, tok))
    }
  }

  @Test
  fun `il secondo dispositivo di un membro rifà la riserva dal seme e la trova giusta`() {
    val w = classe()
    val (bruno, carlo, bea) = listOf(w["Bruno"], w["Carlo"], w["Bea"])
    val before = w.truth.row(bea.mailbox)
    val reserve = bea.reserve(w.group, bruno, 1)
    val built = w.build(bruno, listOf(GroupGesture.Remove(carlo.mailbox, carlo.m)), reserves = mapOf(bea.mailbox to reserve))
    val tablet = GroupReader(bea.mailbox, bea.code, bea.root.publicKey, bea.works.toMap())
    val v = GroupChecker.check(w.views.getValue(bea), built.queued(), tablet) as GroupVerdict.Valid
    val seed = { x: Int -> if (x in bea.works) bea.seed(w.group, x) else null }
    assertEquals(GroupMyToken.Row.OK, GroupMyToken.check(v.myRow!!, before, v.writer, v.tokensChange, v.mine, seed, GroupMyToken.Used()))
    w.commit(built)
  }

  @Test
  fun `un atto vecchio rimandato non si riapplica`() {
    val w = classe()
    val bruno = w["Bruno"]
    val old = w.step(bruno, GroupGesture.Rename("Uno"))
    w.step(bruno, GroupGesture.Rename("Due"))
    assertRejected(w.verdicts(old.queued()), GroupFault.CHAIN, null)
  }

  @Test
  fun `stessi dati, stesso verdetto su tre telefoni indipendenti`() {
    val w = classe()
    val (ada, bruno, carlo, bea, mara) = w.people
    val acts = buildList {
      add("valido" to w.build(bruno, listOf(GroupGesture.Rename("Altro"))).queued())
      add("p" to QueuedAct.of(w.mara(mara, w.rename(mara), newEpoch = false, name = "Altro", p = PampaCrypto.random(32))))
      add("non amministratore" to QueuedAct.of(w.mara(carlo, w.rename(carlo), newEpoch = false, name = "Altro")))
      val friend = Person("Amico")
      add("membro in più" to QueuedAct.of(w.mara(mara, w.rename(mara), newEpoch = false, name = "Altro", members = w.truth.body.members + friend.member(w.nextN()), rows = w.truth.rows + friend.token(w.group, 1))))
      add("pacchetto guasto" to QueuedAct.of(w.mara(mara, w.rotate(mara), newEpoch = true, pk = w.brokenFor(ada))))
      add("chiave di adesso" to QueuedAct.of(w.mara(mara, w.rotate(mara), newEpoch = true, key = w.truth.key)))
      add("kc" to QueuedAct.of(w.mara(mara, w.rotate(mara), newEpoch = true, kc = GroupKeys.check(GroupKeys.newEpochKey(), w.group, w.truth.body.epoch + 1))))
      val q = w.build(bruno, listOf(GroupGesture.Rotate)).queued()
      add("th" to QueuedAct(q.r, q.c, q.tk.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }, q.pk, q.out))
      add("fp" to QueuedAct(q.r, q.c, q.tk, q.pk.reversed(), q.out))
      add("protetto" to QueuedAct.of(w.mara(bruno, listOf(w.op(bruno, GroupGestures.RUOLO_VIA, ada)), newEpoch = false, admins = w.truth.body.admins - ada.mailbox, pr = null)))
    }
    // Tre telefoni: Bruno, Bea e un tablet di Bea con le stesse chiavi, ognuno col suo ultimo atto valido.
    val tablet = GroupReader(bea.mailbox, bea.code, bea.root.publicKey, bea.works.toMap())
    val phones = listOf(bruno.reader() to w.views.getValue(bruno), bea.reader() to w.views.getValue(bea), tablet to w.views.getValue(bea))
    val expected = mapOf(
      "p" to "scartato CHAIN -", "non amministratore" to "scartato NOT_ADMIN ${carlo.mailbox}", "membro in più" to "scartato STATE ${mara.mailbox}",
      "pacchetto guasto" to "scartato PACKETS ${mara.mailbox}", "chiave di adesso" to "scartato KEY_USED ${mara.mailbox}", "kc" to "scartato KEY_CHECK ${mara.mailbox}",
      "th" to "scartato TH -", "fp" to "scartato FP -", "protetto" to "scartato PROTECTED ${bruno.mailbox}",
    )
    for ((label, act) in acts) {
      val seen = phones.map { (reader, view) -> GroupChecker.check(view, act, reader).summary() }
      val again = phones.map { (reader, view) -> GroupChecker.check(view, act, reader).summary() }
      assertEquals(label, 1, seen.toSet().size)
      assertEquals(label, seen, again)
      if (label == "valido") assertTrue(seen[0].startsWith("valido")) else assertEquals(label, expected.getValue(label), seen[0])
    }
    assertFalse(acts.isEmpty())
  }
}
