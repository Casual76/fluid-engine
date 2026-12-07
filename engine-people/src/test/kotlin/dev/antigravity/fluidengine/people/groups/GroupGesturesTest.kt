package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132 · M-26 · La tabella dei gesti (§ 3.8 punto 4) e le regole del protetto (punto 4 bis): per ogni riga, il gesto
 * permesso passa sul telefono di ogni membro, e quello non permesso lo rifiuta il costruttore e, scritto a mano da uno
 * Store modificato, lo scartano tutti con `who`.
 */
class GroupGesturesTest {
  /** Ada crea (ed è protetta); entrano Bruno, Carlo, Dària e Mara; Bruno e Mara diventano amministratori. */
  private fun classe(): World {
    val w = World("Ada", "Bruno", "Carlo", "Dària", "Mara")
    w.create()
    for (p in w.people.drop(1)) w.join(p)
    w.step(w["Ada"], GroupGesture.Appoint(w["Bruno"].mailbox, w["Bruno"].m), GroupGesture.Appoint(w["Mara"].mailbox, w["Mara"].m))
    return w
  }

  @Test
  fun `creare - chi crea è il protetto, all'atto 1`() {
    val w = World("Ada")
    val built = w.create()
    val ada = w["Ada"]
    assertEquals(listOf(ada.mailbox), built.body.admins)
    assertEquals(ada.mailbox, built.body.pr)
    assertEquals(1, built.body.epoch)
    // Un altro dispositivo di Ada (le stesse chiavi) legge la fila dall'atto 1.
    val v = GroupChecker.created(built.queued(), w.group, w.f, ada.reader())
    assertTrue(v is GroupVerdict.Valid)
    // Una creazione senza protetto, o non all'atto 1, non conta.
    fun forged(r: Long, pr: String?): GroupAct {
      val key = GroupKeys.newEpochKey()
      val rows = listOf(ada.token(w.group, 1))
      return GroupActs.assemble(
        key, w.group, w.f, r, rows,
        stateOf = { th -> GroupStateBody(w.group, w.f, r, null, emptyList(), "Gita", 1, GroupKeys.check(key, w.group, 1), listOf(GroupKeys.used(key, w.group)), th, listOf(ada.mailbox), pr, listOf(ada.member(1))) },
        newEpoch = true, removed = emptyList(), writerMailbox = ada.mailbox, writer = ada.work,
      )
    }
    val noPr = GroupChecker.created(QueuedAct.of(forged(1, null)), w.group, w.f, ada.reader()) as GroupVerdict.Rejected
    assertEquals(GroupFault.PROTECTED, noPr.fault)
    assertEquals(ada.mailbox, noPr.who)
    assertEquals(GroupFault.CHAIN, (GroupChecker.created(QueuedAct.of(forged(2, ada.mailbox)), w.group, w.f, ada.reader()) as GroupVerdict.Rejected).fault)
  }

  @Test
  fun `entra - un amministratore approva da solo, o un altro con l'inoltro di chi ha fatto il QR`() {
    val w = classe()
    val giulia = Person("Giulia")
    // Bruno approva l'ingresso di Giulia, che ha chiesto al QR di Ada: porta l'inoltro di Ada.
    val built = w.build(w["Bruno"], listOf(w.joinGesture(giulia.also { it.m = id() }, forward = w["Ada"])))
    w.commit(built)
    assertEquals(w.truth.body.epoch, built.body.epoch)
    val first = GroupChecker.first(built.queued(), w.group, w.f, giulia.reader(), giulia.m, w["Ada"].mailbox, w["Ada"].root.publicKey, AT) as GroupVerdict.Valid
    assertTrue("non l'ha firmato chi mi ha invitato: da confermare", first.toConfirm)
    // Approvato da chi ha invitato: niente da confermare.
    val nina = Person("Nina")
    nina.m = id()
    val direct = w.build(w["Ada"], listOf(w.joinGesture(nina)))
    w.commit(direct)
    assertFalse((GroupChecker.first(direct.queued(), w.group, w.f, nina.reader(), nina.m, w["Ada"].mailbox, w["Ada"].root.publicKey, AT) as GroupVerdict.Valid).toConfirm)
  }

  @Test
  fun `entra - inoltro di chi non è amministratore, richiesta di un altro, n o m sbagliati non passano`() {
    val w = classe()
    val (bruno, carlo, mara) = listOf(w["Bruno"], w["Carlo"], w["Mara"])
    val giulia = Person("Giulia").also { it.m = id() }
    assertRefused(GroupFault.REQUEST) { w.build(bruno, listOf(w.joinGesture(giulia, forward = carlo))) }
    // A mano: l'inoltro di Carlo, che non è amministratore.
    fun entering(gesture: GroupGesture.Join, member: StateMember = gesture.member) = w.mara(
      mara, listOf(w.op(mara, GroupGestures.ENTRA, giulia, req = gesture.req, inoltro = gesture.inoltro)), newEpoch = true,
      members = w.truth.body.members + member, rows = w.truth.rows + gesture.token,
    )
    assertRejected(w.verdicts(entering(w.joinGesture(giulia, forward = carlo))), GroupFault.REQUEST, mara)
    // La richiesta d'ingresso firmata da Mara al posto di Giulia.
    val tok = giulia.token(w.group, 1)
    val fake = GroupRequests.ingresso(w.group, AT, giulia.m, tok.token, 1, 1, giulia.mailbox, mara.work)
    assertRejected(w.verdicts(entering(GroupGesture.Join(giulia.member(w.nextN()), fake, tok))), GroupFault.REQUEST, mara)
    // n che non è il più alto più uno.
    val good = w.joinGesture(giulia)
    assertRejected(w.verdicts(entering(good, giulia.member(w.nextN() + 3))), GroupFault.STATE, mara)
    // L'appartenenza di un altro.
    val copy = Person("Copia").also { it.m = carlo.m }
    assertRefused(GroupFault.GESTURE) { w.build(bruno, listOf(w.joinGesture(copy).let { GroupGesture.Join(copy.member(w.nextN()), it.req, it.token) })) }
  }

  @Test
  fun `togli - ogni amministratore toglie, anche un amministratore, e chi è tolto legge il suo fuori`() {
    val w = classe()
    val (bruno, carlo, mara) = listOf(w["Bruno"], w["Carlo"], w["Mara"])
    val built = w.build(bruno, listOf(GroupGesture.Remove(carlo.mailbox, carlo.m)))
    val seen = GroupChecker.check(w.views.getValue(carlo), built.queued(), carlo.reader())
    assertTrue(seen.summary(), seen is GroupVerdict.RemovedMe)
    assertEquals(bruno.mailbox, (seen as GroupVerdict.RemovedMe).writer)
    assertEquals(1, built.act.out.size)
    w.commit(built)
    assertNull(w.views[carlo])
    // Un amministratore toglie un altro amministratore.
    w.step(bruno, GroupGesture.Remove(mara.mailbox, mara.m))
    assertFalse(mara.mailbox in w.truth.body.admins)
    // Con un'appartenenza che non è quella di adesso: il costruttore non lo fa, a mano non conta.
    val daria = w["Dària"]
    assertRefused(GroupFault.GESTURE) { w.build(bruno, listOf(GroupGesture.Remove(daria.mailbox, id()))) }
  }

  @Test
  fun `togli - il protetto non lo toglie nessuno`() {
    val w = classe()
    val (ada, bruno) = listOf(w["Ada"], w["Bruno"])
    assertRefused(GroupFault.PROTECTED) { w.build(bruno, listOf(GroupGesture.Remove(ada.mailbox, ada.m))) }
    val act = w.mara(
      bruno, listOf(w.op(bruno, GroupGestures.TOGLI, ada)), newEpoch = true,
      members = w.truth.body.members - w.entry(ada), admins = w.truth.body.admins - ada.mailbox, pr = null,
      removed = listOf(Removed(ada.mailbox, ada.work.enc.publicKey)),
    )
    val v = w.verdicts(act)
    assertRejected(v.filterKeys { it != ada }, GroupFault.PROTECTED, bruno)
    // Ada non ha un pacchetto: legge il suo fuori, e scarta l'atto anche lei.
    assertEquals(GroupFault.PROTECTED, (v.getValue(ada) as GroupVerdict.Rejected).fault)
  }

  @Test
  fun `nomina - un membro, al più 10 amministratori col protetto`() {
    val names = listOf("Ada") + (1..10).map { "Compagno $it" }
    val w = World(*names.toTypedArray())
    w.create()
    for (p in w.people.drop(1)) w.join(p)
    // Ada più nove: dieci amministratori.
    w.step(w["Ada"], *w.people.drop(1).take(9).map { GroupGesture.Appoint(it.mailbox, it.m) }.toTypedArray())
    assertEquals(10, w.truth.body.admins.size)
    val last = w.people.last()
    assertRefused(GroupFault.GESTURE) { w.build(w["Ada"], listOf(GroupGesture.Appoint(last.mailbox, last.m))) }
    val act = w.mara(w["Ada"], listOf(w.op(w["Ada"], GroupGestures.NOMINA, last)), newEpoch = false, admins = w.truth.body.admins + last.mailbox)
    assertRejected(w.verdicts(act), GroupFault.GESTURE, w["Ada"])
    // Chi non è nel gruppo non si nomina.
    val outsider = Person("Fuori")
    assertRefused(GroupFault.GESTURE) { w.build(w["Ada"], listOf(GroupGesture.Appoint(outsider.mailbox, outsider.m))) }
  }

  @Test
  fun `ruolo-via - a sé o a un altro, al protetto solo lui, e ne resta almeno uno`() {
    val w = classe()
    val (ada, bruno, mara) = listOf(w["Ada"], w["Bruno"], w["Mara"])
    w.step(bruno, GroupGesture.Demote(mara.mailbox, mara.m))
    assertRefused(GroupFault.PROTECTED) { w.build(bruno, listOf(GroupGesture.Demote(ada.mailbox, ada.m))) }
    val act = w.mara(bruno, listOf(w.op(bruno, GroupGestures.RUOLO_VIA, ada)), newEpoch = false, admins = w.truth.body.admins - ada.mailbox, pr = null)
    assertRejected(w.verdicts(act), GroupFault.PROTECTED, bruno)
    // Il protetto lascia il ruolo da sé: la protezione si spegne.
    w.step(ada, GroupGesture.Demote(ada.mailbox, ada.m))
    assertNull(w.truth.body.pr)
    // L'ultimo amministratore non lascia il gruppo senza amministratori.
    assertRefused(GroupFault.GESTURE) { w.build(bruno, listOf(GroupGesture.Demote(bruno.mailbox, bruno.m))) }
  }

  @Test
  fun `protezione - solo il protetto la passa o la spegne, a un amministratore, e non si riaccende`() {
    val w = classe()
    val (ada, bruno, carlo, mara) = listOf(w["Ada"], w["Bruno"], w["Carlo"], w["Mara"])
    assertRefused(GroupFault.PROTECTED) { w.build(mara, listOf(GroupGesture.Protect(mara.mailbox, mara.m))) }
    assertRejected(w.verdicts(w.mara(mara, listOf(w.op(mara, GroupGestures.PROTEZIONE, mara)), newEpoch = false, pr = mara.mailbox)), GroupFault.PROTECTED, mara)
    assertRefused(GroupFault.PROTECTED) { w.build(ada, listOf(GroupGesture.Protect(carlo.mailbox, carlo.m))) }
    w.step(ada, GroupGesture.Protect(bruno.mailbox, bruno.m))
    assertEquals(bruno.mailbox, w.truth.body.pr)
    w.step(bruno, GroupGesture.Protect(null, null))
    assertNull(w.truth.body.pr)
    assertRefused(GroupFault.PROTECTED) { w.build(bruno, listOf(GroupGesture.Protect(bruno.mailbox, bruno.m))) }
    assertRejected(w.verdicts(w.mara(bruno, listOf(w.op(bruno, GroupGestures.PROTEZIONE, bruno)), newEpoch = false, pr = bruno.mailbox)), GroupFault.PROTECTED, bruno)
  }

  @Test
  fun `le tre regole del protetto - solo lui si toglie, resta amministratore, spenta non si riaccende`() {
    val w = classe()
    val (ada, bruno) = listOf(w["Ada"], w["Bruno"])
    // 1. Un atto che cambia pr lo firma solo il protetto.
    assertRejected(w.verdicts(w.mara(bruno, listOf(w.op(bruno, GroupGestures.NOME, name = "Altro")), newEpoch = false, name = "Altro", pr = bruno.mailbox)), GroupFault.PROTECTED, bruno)
    // 2. Dopo l'atto pr è un amministratore: Ada la passa a Carlo, che non lo è.
    val carlo = w["Carlo"]
    assertRejected(w.verdicts(w.mara(ada, listOf(w.op(ada, GroupGestures.PROTEZIONE, carlo)), newEpoch = false, pr = carlo.mailbox)), GroupFault.PROTECTED, ada)
    // 3. Spenta non si riaccende, nemmeno da chi la aveva.
    w.step(ada, GroupGesture.Protect(null, null))
    assertRejected(w.verdicts(w.mara(ada, listOf(w.op(ada, GroupGestures.NOME, name = "Altro")), newEpoch = false, name = "Altro", pr = ada.mailbox)), GroupFault.PROTECTED, ada)
  }

  @Test
  fun `protetto - Nomina e passa sta in un atto solo, e uscendo senza passarla si spegne`() {
    val w = World("Ada", "Carlo", "Dària")
    w.create()
    w.join(w["Carlo"])
    w.join(w["Dària"])
    val (ada, carlo) = listOf(w["Ada"], w["Carlo"])
    w.step(ada, GroupGesture.Appoint(carlo.mailbox, carlo.m), GroupGesture.Protect(carlo.mailbox, carlo.m), GroupGesture.Leave(ada.mailbox, ada.m))
    assertEquals(carlo.mailbox, w.truth.body.pr)
    assertEquals(listOf(carlo.mailbox), w.truth.body.admins)
    assertTrue("dopo l'uscita di un amministratore tocca alla rotazione", w.truth.rotationDue)
    w.step(carlo, GroupGesture.Rotate)
    // Il protetto esce senza passarla: la protezione si spegne (resta un altro amministratore).
    val daria = w["Dària"]
    w.step(carlo, GroupGesture.Appoint(daria.mailbox, daria.m))
    w.step(carlo, GroupGesture.Leave(carlo.mailbox, carlo.m))
    assertNull(w.truth.body.pr)
  }

  @Test
  fun `nome - ogni amministratore, senza cambiare epoca`() {
    val w = classe()
    val mara = w["Mara"]
    w.step(mara, GroupGesture.Rename("Classe 3B"))
    assertEquals("Classe 3B", w.truth.body.name)
    assertRejected(w.verdicts(w.mara(mara, listOf(w.op(mara, GroupGestures.NOME, name = "Altro")), newEpoch = true, name = "Altro")), GroupFault.EPOCH, mara)
  }

  @Test
  fun `chiavi - un'epoca nuova con pacchetti per tutti`() {
    val w = classe()
    val bruno = w["Bruno"]
    val epoch = w.truth.body.epoch
    val built = w.step(bruno, GroupGesture.Rotate)
    assertEquals(epoch + 1, built.body.epoch)
    assertEquals(built.body.members.size, built.act.pk.size)
    assertRejected(w.verdicts(w.mara(bruno, listOf(w.op(bruno, GroupGestures.CHIAVI)), newEpoch = false)), GroupFault.EPOCH, bruno)
  }

  @Test
  fun `gettone - per sé, o per un membro col suo rinnova, e cambia solo quella riga`() {
    val w = classe()
    val (ada, bruno, carlo, daria, mara) = w.people
    w.step(bruno, GroupGesture.Token(bruno.mailbox, bruno.m, bruno.token(w.group, 2)))
    val tok = carlo.token(w.group, 2)
    val req = GroupRequests.rinnova(w.group, AT, w.f, carlo.m, tok.token, carlo.work.epoch, 2, carlo.mailbox, carlo.work)
    val before = w.truth.rows
    w.step(ada, GroupGesture.Token(carlo.mailbox, carlo.m, tok, req))
    assertEquals(before.filter { it.a != carlo.mailbox }.map { it.toJson() }, w.truth.rows.filter { it.a != carlo.mailbox }.map { it.toJson() })
    // A mano: col gettone di Carlo cambia anche la riga di Dària.
    val tok3 = carlo.token(w.group, 3)
    val req3 = GroupRequests.rinnova(w.group, AT, w.f, carlo.m, tok3.token, carlo.work.epoch, 3, carlo.mailbox, carlo.work)
    val rows = w.truth.rows.map { if (it.a == carlo.mailbox) tok3 else if (it.a == daria.mailbox) daria.token(w.group, 9) else it }
    assertRejected(w.verdicts(w.mara(mara, listOf(w.op(mara, GroupGestures.GETTONE, carlo, req = req3)), newEpoch = false, rows = rows)), GroupFault.TOKENS, mara)
    // La riga di Carlo non è il gettone della sua richiesta.
    val wrong = w.truth.rows.map { if (it.a == carlo.mailbox) carlo.token(w.group, 4) else it }
    assertRejected(w.verdicts(w.mara(mara, listOf(w.op(mara, GroupGestures.GETTONE, carlo, req = req3)), newEpoch = false, rows = wrong)), GroupFault.TOKENS, mara)
    // Un amministratore la sua riga la rifà da sé.
    assertRefused(GroupFault.GESTURE) { w.build(bruno, listOf(GroupGesture.Token(mara.mailbox, mara.m, mara.token(w.group, 2)))) }
  }

  @Test
  fun `riallinea - lo stato non cambia`() {
    val w = classe()
    val bruno = w["Bruno"]
    val before = w.truth.body
    val built = w.step(bruno, GroupGesture.Realign)
    assertEquals(before.members.map { it.toJson() }, built.body.members.map { it.toJson() })
    assertEquals(before.epoch, built.body.epoch)
    assertRejected(w.verdicts(w.mara(bruno, listOf(w.op(bruno, GroupGestures.RIALLINEA)), newEpoch = false, name = "Altro")), GroupFault.STATE, bruno)
  }

  @Test
  fun `sposta - solo una fila sparita, sulla candidata che calcolo io, e da solo`() {
    val w = classe()
    val bruno = w["Bruno"]
    val x = GroupQueueIds.moveSecret(w.truth.key, w.group, w.f, w.truth.r, 1)
    val move = GroupMove(1, GroupQueueIds.moved(x, w.truth.body.admins, w.truth.body.pr))
    val oldEpoch = w.truth.body.epoch
    val built = w.build(bruno, listOf(GroupGesture.Move(move)))
    w.commit(built, move)
    assertEquals(move.f, w.truth.body.f)
    assertEquals(oldEpoch + 1, w.truth.body.epoch)
    // Uno sposta scritto nella fila viva non conta.
    assertRejected(w.verdicts(w.mara(bruno, listOf(w.op(bruno, GroupGestures.SPOSTA, i = 1)), newEpoch = true)), GroupFault.GESTURE, bruno)
    // Sulla fila nuova, insieme a un altro gesto, o con lo stato cambiato anche altrove.
    val x2 = GroupQueueIds.moveSecret(w.truth.key, w.group, w.f, w.truth.r, 1)
    val move2 = GroupMove(1, GroupQueueIds.moved(x2, w.truth.body.admins, w.truth.body.pr))
    val op = id()
    val two = w.mara(bruno, listOf(w.op(bruno, GroupGestures.SPOSTA, i = 1, op = op), w.op(bruno, GroupGestures.NOME, name = "Altro", op = op)), newEpoch = true, name = "Altro", queue = move2.f)
    assertRejected(w.verdicts(two, move2), GroupFault.GESTURE, bruno)
    val renamed = w.mara(bruno, listOf(w.op(bruno, GroupGestures.SPOSTA, i = 1)), newEpoch = true, name = "Altro", queue = move2.f)
    assertRejected(w.verdicts(renamed, move2), GroupFault.STATE, bruno)
  }

  @Test
  fun `esce - un membro col suo esco, un amministratore da sé senza epoca nuova, poi la sola rotazione`() {
    val w = classe()
    val (ada, bruno, carlo, daria, mara) = w.people
    val epoch = w.truth.body.epoch
    w.step(ada, GroupGesture.Leave(carlo.mailbox, carlo.m, w.esco(carlo)))
    assertEquals(epoch + 1, w.truth.body.epoch)
    assertRefused(GroupFault.REQUEST) { w.build(ada, listOf(GroupGesture.Leave(daria.mailbox, daria.m))) }
    assertRefused(GroupFault.GESTURE) { w.build(bruno, listOf(GroupGesture.Leave(mara.mailbox, mara.m, w.esco(mara)))) }
    // Mara esce da amministratrice: l'atto lo scrive lei, e l'epoca non cambia.
    val exitEpoch = w.truth.body.epoch
    w.step(mara, GroupGesture.Leave(mara.mailbox, mara.m))
    assertEquals(exitEpoch, w.truth.body.epoch)
    assertTrue(w.truth.rotationDue)
    // Adesso tocca alla rotazione: un altro gesto non conta.
    assertRefused(GroupFault.ROTATION) { w.build(bruno, listOf(GroupGesture.Rename("Altro"))) }
    assertRejected(w.verdicts(w.mara(bruno, listOf(w.op(bruno, GroupGestures.NOME, name = "Altro")), newEpoch = false, name = "Altro")), GroupFault.ROTATION, bruno)
    w.step(bruno, GroupGesture.Rotate)
    assertFalse(w.truth.rotationDue)
    // Un amministratore che esce da sé con un'epoca nuova: non conta.
    val act = w.mara(bruno, listOf(w.op(bruno, GroupGestures.ESCE, bruno)), newEpoch = true, members = w.truth.body.members - w.entry(bruno), admins = w.truth.body.admins - bruno.mailbox)
    assertRejected(w.verdicts(act).filterKeys { it != bruno }, GroupFault.EPOCH, bruno)
  }

  @Test
  fun `esce - l'ultimo amministratore nomina il successore, e l'ultimo membro chiude`() {
    val w = World("Ada", "Carlo", "Dària")
    w.create()
    w.join(w["Carlo"])
    w.join(w["Dària"])
    val (ada, carlo, daria) = w.people
    assertRefused(GroupFault.GESTURE) { w.build(ada, listOf(GroupGesture.Leave(ada.mailbox, ada.m))) }
    w.step(ada, GroupGesture.Appoint(carlo.mailbox, carlo.m), GroupGesture.Leave(ada.mailbox, ada.m))
    assertEquals(listOf(carlo.mailbox), w.truth.body.admins)
    w.step(carlo, GroupGesture.Rotate)
    w.step(carlo, GroupGesture.Leave(daria.mailbox, daria.m, w.esco(daria)))
    // Carlo è l'ultimo membro: esce, e lo stato resta vuoto, senza amministratori.
    w.step(carlo, GroupGesture.Leave(carlo.mailbox, carlo.m))
    assertTrue(w.truth.body.members.isEmpty())
    assertTrue(w.truth.body.admins.isEmpty())
  }

  @Test
  fun `chiavi-membro - chiavi più nuove firmate dalla radice, per sé o per un membro`() {
    val w = classe()
    val (ada, bruno, carlo, _, mara) = w.people
    val newWork = carlo.renew()
    val tok = carlo.token(w.group, 1)
    val req = GroupRequests.chiaviMembro(w.group, AT, w.f, carlo.m, tok.token, 1, carlo.mailbox, newWork)
    w.step(ada, GroupGesture.MemberKeys(carlo.mailbox, carlo.m, req, tok))
    assertEquals(newWork.epoch, w.entry(carlo).work.epoch)
    // Bruno, amministratore, rinnova da sé e firma l'atto con la chiave nuova (con k).
    val brunoNew = bruno.renew()
    val btok = bruno.token(w.group, 1)
    val breq = GroupRequests.chiaviMembro(w.group, AT, w.f, bruno.m, btok.token, 1, bruno.mailbox, brunoNew)
    w.step(bruno, GroupGesture.MemberKeys(bruno.mailbox, bruno.m, breq, btok))
    assertEquals(brunoNew.epoch, w.entry(bruno).work.epoch)
    // Chiavi non più nuove: un'altra coppia alla stessa epoca, firmata dalla radice di Dària.
    val daria = w["Dària"]
    val same = WorkKeys.create(daria.root, daria.work.epoch)
    val dtok = TokenRow.token(daria.mailbox, PampaCrypto.random(32), same.epoch, 1)
    val dreq = GroupRequests.chiaviMembro(w.group, AT, w.f, daria.m, dtok.token, 1, daria.mailbox, same)
    assertRefused(GroupFault.REQUEST) { w.build(mara, listOf(GroupGesture.MemberKeys(daria.mailbox, daria.m, dreq, dtok))) }
    val members = w.truth.body.members.map { if (it.mailbox == daria.mailbox) daria.member(it.n, same) else it }
    val rows = w.truth.rows.map { if (it.a == daria.mailbox) dtok else it }
    assertRejected(w.verdicts(w.mara(mara, listOf(w.op(mara, GroupGestures.CHIAVI_MEMBRO, daria, req = dreq)), newEpoch = true, members = members, rows = rows)).filterKeys { it != daria }, GroupFault.MEMBER_KEYS, mara)
  }
}
