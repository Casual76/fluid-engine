package dev.antigravity.fluidengine.people.groups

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
 * F8.132 · M-26 · I controlli di ogni atto (§ 3.8 punto 3, da 1 a 6), «Chi è stato», l'atto che non so aprire, il
 * primo stato di chi entra (punto 8) e «il mio gettone» (punti 3 e 6).
 */
class GroupChecksTest {
  /** Ada crea; entrano Bruno, Carlo, Dària e Mara; Bruno e Mara diventano amministratori. */
  private fun classe(): World {
    val w = World("Ada", "Bruno", "Carlo", "Dària", "Mara")
    w.create()
    for (p in w.people.drop(1)) w.join(p)
    w.step(w["Ada"], GroupGesture.Appoint(w["Bruno"].mailbox, w["Bruno"].m), GroupGesture.Appoint(w["Mara"].mailbox, w["Mara"].m))
    return w
  }

  private fun World.rename(signer: Person, name: String = "Altro") = op(signer, GroupGestures.NOME, name = name)

  // --- Controllo 1: p, r, f -------------------------------------------------------------------------------------------

  @Test
  fun `controllo 1 - p che non è l'ultimo atto valido, senza who`() {
    val w = classe()
    val mara = w["Mara"]
    val act = w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", p = PampaCrypto.random(32))
    assertRejected(w.verdicts(act), GroupFault.CHAIN, null)
  }

  @Test
  fun `controllo 1 - un numero che non viene dopo l'ultimo valido, senza who`() {
    val w = classe()
    val mara = w["Mara"]
    val act = w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", r = w.truth.r)
    assertRejected(w.verdicts(act), GroupFault.CHAIN, null)
  }

  @Test
  fun `controllo 1 - lo stato di un'altra fila non si apre`() {
    val w = classe()
    val mara = w["Mara"]
    val act = w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", queue = GroupQueueIds.created(PampaCrypto.random(16)))
    assertRejected(w.verdicts(act), GroupFault.UNREADABLE, null)
  }

  @Test
  fun `un atto scartato consuma il suo numero e il valido dopo vale`() {
    val w = classe()
    val (bruno, mara) = listOf(w["Bruno"], w["Mara"])
    val bad = w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", members = w.truth.body.members.dropLast(1))
    assertRejected(w.verdicts(bad), GroupFault.STATE, mara)
    w.skipped(bad)
    val good = w.step(bruno, GroupGesture.Rename("Classe 3B"))
    assertEquals(bad.r + 1, good.act.r)
  }

  // --- Controllo 2: la firma -----------------------------------------------------------------------------------------

  @Test
  fun `controllo 2 - firmato da chi non è amministratore, con who`() {
    val w = classe()
    val carlo = w["Carlo"]
    assertRejected(w.verdicts(w.mara(carlo, listOf(w.rename(carlo)), newEpoch = false, name = "Altro")), GroupFault.NOT_ADMIN, carlo)
  }

  @Test
  fun `controllo 2 - una firma che non vale, o di chi non è nel gruppo, senza who`() {
    val w = classe()
    val (bruno, mara) = listOf(w["Bruno"], w["Mara"])
    // Lo stato dice «Bruno», ma la firma è di Mara.
    assertRejected(w.verdicts(w.mara(bruno, listOf(w.rename(bruno)), newEpoch = false, name = "Altro", signerWork = mara.work)), GroupFault.SIGNATURE, null)
    val outsider = Person("Fuori")
    assertRejected(w.verdicts(w.mara(outsider, listOf(w.rename(outsider)), newEpoch = false, name = "Altro")), GroupFault.SIGNATURE, null)
  }

  @Test
  fun `controllo 2 - k più nuove vanno firmate dalla radice di chi firma`() {
    val w = classe()
    val bruno = w["Bruno"]
    // Chiavi all'epoca 2 «di Bruno», ma firmate da un'altra radice.
    val forged = WorkKeys.create(Ed25519Key.random(), 2)
    assertRejected(w.verdicts(w.mara(bruno, listOf(w.rename(bruno)), newEpoch = false, name = "Altro", signerWork = forged)), GroupFault.SIGNATURE, null)
    // Le sue vere, più nuove: valgono anche prima che lo stato le abbia.
    val real = bruno.renew()
    val v = w.verdicts(w.mara(bruno, listOf(w.rename(bruno)), newEpoch = false, name = "Altro", signerWork = real))
    for ((p, x) in v) assertTrue("${p.name}: ${x.summary()}", x is GroupVerdict.Valid)
  }

  // --- Controllo 3: lo stato atteso ----------------------------------------------------------------------------------

  @Test
  fun `controllo 3 - ogni campo dello stato è quello atteso`() {
    val w = classe()
    val (carlo, mara) = listOf(w["Carlo"], w["Mara"])
    val renamed = w.truth.body.members.map { if (it.mailbox == carlo.mailbox) StateMember("Carlo M.", it.code, it.mailbox, it.root, it.work, it.mineral, it.n, it.m) else it }
    assertRejected(w.verdicts(w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", members = renamed)), GroupFault.STATE, mara)
    assertRejected(w.verdicts(w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", members = w.truth.body.members.reversed())), GroupFault.STATE, mara)
    assertRejected(w.verdicts(w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Ancora un altro")), GroupFault.STATE, mara)
    assertRejected(w.verdicts(w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", admins = w.truth.body.admins.reversed())), GroupFault.STATE, mara)
    // Gesti con op diversi, o fatti a nome di un altro.
    val two = listOf(w.op(mara, GroupGestures.NOME, name = "Altro"), w.op(mara, GroupGestures.NOMINA, carlo))
    assertRejected(w.verdicts(w.mara(mara, two, newEpoch = false, name = "Altro", admins = w.truth.body.admins + carlo.mailbox)), GroupFault.GESTURE, mara)
    assertRejected(w.verdicts(w.mara(mara, listOf(w.op(w["Bruno"], GroupGestures.NOME, name = "Altro")), newEpoch = false, name = "Altro")), GroupFault.GESTURE, mara)
    assertRejected(w.verdicts(w.mara(mara, emptyList(), newEpoch = false)), GroupFault.GESTURE, mara)
  }

  // --- Controllo 4: i membri -----------------------------------------------------------------------------------------

  @Test
  fun `controllo 4 - chiavi di un membro non firmate dalla sua radice, o arretrate`() {
    val w = classe()
    val (ada, carlo, mara) = listOf(w["Ada"], w["Carlo"], w["Mara"])
    val swapped = w.truth.body.members.map { if (it.mailbox == carlo.mailbox) carlo.member(it.n, WorkKeys.create(mara.root, 2)) else it }
    assertRejected(w.verdicts(w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", members = swapped)), GroupFault.MEMBER_KEYS, mara)
    // Carlo rinnova; poi uno stato con la sua chiave vecchia.
    val tok = carlo.token(w.group, 1, carlo.renew().epoch)
    w.step(ada, GroupGesture.MemberKeys(carlo.mailbox, carlo.m, GroupRequests.chiaviMembro(w.group, AT, w.f, carlo.m, tok.token, 1, carlo.mailbox, carlo.work), tok))
    val back = w.truth.body.members.map { if (it.mailbox == carlo.mailbox) carlo.member(it.n, carlo.works.getValue(1)) else it }
    assertRejected(w.verdicts(w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", members = back)), GroupFault.KEYS_BACK, mara)
  }

  // --- Controllo 5: le chiavi ----------------------------------------------------------------------------------------

  @Test
  fun `controllo 5 - kc, ku, pacchetti e fuori rifatti byte per byte`() {
    val w = classe()
    val (bruno, carlo, mara) = listOf(w["Bruno"], w["Carlo"], w["Mara"])
    val rotate = listOf(w.op(mara, GroupGestures.CHIAVI))
    val other = GroupKeys.newEpochKey()
    // kc di un'altra chiave.
    assertRejected(w.verdicts(w.mara(mara, rotate, newEpoch = true, kc = GroupKeys.check(other, w.group, w.truth.body.epoch + 1))), GroupFault.KEY_CHECK, mara)
    // ku senza la chiave nuova.
    assertRejected(w.verdicts(w.mara(mara, rotate, newEpoch = true, ku = w.truth.body.ku)), GroupFault.STATE, mara)
    // L'epoca cambia di due.
    assertRejected(w.verdicts(w.mara(mara, rotate, newEpoch = true, epoch = w.truth.body.epoch + 2)), GroupFault.EPOCH, mara)
    // La chiave di adesso, con un'epoca nuova e i pacchetti.
    assertRejected(w.verdicts(w.mara(mara, rotate, newEpoch = true, key = w.truth.key)), GroupFault.KEY_USED, mara)
    // Senza epoca nuova: kc o ku cambiati, o pacchetti in più.
    assertRejected(w.verdicts(w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", kc = GroupKeys.check(other, w.group, w.truth.body.epoch))), GroupFault.KEY_CHECK, mara)
    assertRejected(w.verdicts(w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", ku = w.truth.body.ku + listOf(GroupKeys.used(other, w.group)))), GroupFault.STATE, mara)
    val extra = w.mara(mara, listOf(w.rename(mara)), newEpoch = false, name = "Altro", pk = { body, _ ->
      listOf(GroupPackets.packet(w.truth.key, w.group, w.f, body.r, body.epoch, carlo.mailbox, carlo.work.enc.publicKey))
    })
    assertRejected(w.verdicts(extra), GroupFault.PACKETS, mara)
    // Un fuori per chi non è tolto, o un togli senza il fuori.
    val removeCarlo = listOf(w.op(bruno, GroupGestures.TOGLI, carlo))
    val noOut = w.mara(bruno, removeCarlo, newEpoch = true, members = w.truth.body.members - w.entry(carlo))
    assertRejected(w.verdicts(noOut).filterKeys { it != carlo }, GroupFault.PACKETS, bruno)
    val wrongOut = w.mara(bruno, removeCarlo, newEpoch = true, members = w.truth.body.members - w.entry(carlo), removed = listOf(Removed(mara.mailbox, mara.work.enc.publicKey)))
    assertRejected(w.verdicts(wrongOut).filterKeys { it != carlo }, GroupFault.PACKETS, bruno)
  }

  // --- Controllo 6: th e fp ------------------------------------------------------------------------------------------

  @Test
  fun `controllo 6 - th e fp sui byte della fila, senza who`() {
    val w = classe()
    val (bruno, carlo) = listOf(w["Bruno"], w["Carlo"])
    val built = w.build(bruno, listOf(GroupGesture.Remove(carlo.mailbox, carlo.m)))
    val q = built.queued()
    // Un tk rifatto dal server: th non torna.
    val tk = GroupTokenTable.seal(built.key, w.group, w.f, q.r, built.rows)
    assertRejected(w.verdicts(QueuedAct(q.r, q.c, tk, q.pk, q.out)).filterKeys { it != carlo }, GroupFault.TH, null)
    // Due pacchetti scambiati dal server: ph non torna, quindi fp non vale.
    val swapped = q.pk.toMutableList().also { val x = it[0]; it[0] = it[1]; it[1] = x }
    assertRejected(w.verdicts(QueuedAct(q.r, q.c, q.tk, swapped, q.out)).filterKeys { it != carlo }, GroupFault.FP, null)
    // Un pacchetto che non torna con l'impronta data dal server.
    val lying = q.pk.mapIndexed { i, p -> if (i == 0) QueuedPiece(p.bytes, PampaCrypto.random(32)) else p }
    assertRejected(w.verdicts(QueuedAct(q.r, q.c, q.tk, lying, q.out)), GroupFault.PIECES, null)
    // Un pacchetto già buttato dal server (solo l'impronta) si controlla con l'impronta.
    val gone = q.pk.mapIndexed { i, p -> if (i == q.pk.lastIndex) QueuedPiece.gone(p.hash) else p }
    val v = w.verdicts(QueuedAct(q.r, q.c, q.tk, gone, q.out)).filterKeys { it != carlo && built.body.members.last().mailbox != it.mailbox }
    for ((p, x) in v) assertTrue("${p.name}: ${x.summary()}", x is GroupVerdict.Valid)
  }

  @Test
  fun `c guastato dal server non si apre, senza who`() {
    val w = classe()
    val bruno = w["Bruno"]
    val built = w.build(bruno, listOf(GroupGesture.Rename("Altro")))
    val q = built.queued()
    val c = q.c.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
    assertRejected(w.verdicts(QueuedAct(q.r, c, q.tk, q.pk, q.out)), GroupFault.UNREADABLE, null)
    val rotate = w.build(bruno, listOf(GroupGesture.Rotate))
    val q2 = rotate.queued()
    val c2 = q2.c.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
    assertRejected(w.verdicts(QueuedAct(q2.r, c2, q2.tk, q2.pk, q2.out)), GroupFault.UNREADABLE, null)
  }

  // --- L'atto che non so aprire --------------------------------------------------------------------------------------

  @Test
  fun `un atto che non so aprire resta in sospeso, poi non conta e senza who`() {
    val w = classe()
    val (bruno, carlo, mara) = listOf(w["Bruno"], w["Carlo"], w["Mara"])
    val broken = w.mara(mara, listOf(w.op(mara, GroupGestures.CHIAVI)), newEpoch = true, pk = { body, pieces ->
      pieces.mapIndexed { i, x -> if (body.members[i].mailbox == carlo.mailbox) GroupPackets.packet(w.truth.key, w.group, w.f, body.r, body.epoch, carlo.mailbox, X25519Key.random().publicKey) else x }
    })
    val v = w.verdicts(broken)
    assertSame(GroupVerdict.Unopened, v.getValue(carlo))
    assertRejected(v.filterKeys { it != carlo }, GroupFault.PACKETS, mara)
    // Carlo riprende le sue chiavi e riprova: ancora niente. L'atto non conta, e lui non sa chi l'ha firmato.
    val again = GroupChecker.check(w.views.getValue(carlo), QueuedAct.of(broken), carlo.reader())
    assertSame(GroupVerdict.Unopened, again)
    val final = GroupChecker.giveUp()
    assertEquals(GroupFault.UNOPENED, final.fault)
    assertNull(final.who)
    w.skipped(broken)
    // Il gruppo per tutti resta com'era: l'atto dopo vale, anche per Carlo.
    w.step(bruno, GroupGesture.Rotate)
  }

  @Test
  fun `il mio pacchetto con una chiave di lavoro vecchia che ho ancora si apre`() {
    val w = classe()
    val (ada, carlo) = listOf(w["Ada"], w["Carlo"])
    // Carlo ha già chiavi più nuove, ma lo stato ha ancora le vecchie: il pacchetto è per quelle, e lui le tiene tutte.
    carlo.renew()
    w.step(ada, GroupGesture.Rotate)
  }

  // --- Il primo stato di chi entra (punto 8) -------------------------------------------------------------------------

  @Test
  fun `primo stato - l'inoltro scaduto conta solo per chi entra, e mai se firma chi invita`() {
    val w = classe()
    val (ada, bruno) = listOf(w["Ada"], w["Bruno"])
    val giulia = Person("Giulia").also { it.m = id() }
    val built = w.build(bruno, listOf(w.joinGesture(giulia, forward = ada)))
    w.commit(built)
    val late = AT + GroupForward.VALID_MS + 1
    val v = GroupChecker.first(built.queued(), w.group, w.f, giulia.reader(), giulia.m, ada.mailbox, ada.root.publicKey, late) as GroupVerdict.Rejected
    assertEquals(GroupFault.REQUEST, v.fault)
    assertEquals(bruno.mailbox, v.who)
    // Un'altra appartenenza (non l'ho chiesta io), o un altro che mi ha invitato.
    assertEquals(GroupFault.STATE, (GroupChecker.first(built.queued(), w.group, w.f, giulia.reader(), id(), ada.mailbox, ada.root.publicKey, AT) as GroupVerdict.Rejected).fault)
    val carlo = w["Carlo"]
    assertEquals(GroupFault.GESTURE, (GroupChecker.first(built.queued(), w.group, w.f, giulia.reader(), giulia.m, carlo.mailbox, carlo.root.publicKey, AT) as GroupVerdict.Rejected).fault)
    // Approvato da chi invita: la scadenza non c'entra.
    val nina = Person("Nina").also { it.m = id() }
    val direct = w.build(ada, listOf(w.joinGesture(nina)))
    w.commit(direct)
    val ok = GroupChecker.first(direct.queued(), w.group, w.f, nina.reader(), nina.m, ada.mailbox, ada.root.publicKey, late) as GroupVerdict.Valid
    assertFalse(ok.toConfirm)
    assertTrue(ok.mine)
    // Chi non è nell'atto non trova il suo pacchetto.
    assertSame(GroupVerdict.Unopened, GroupChecker.first(direct.queued(), w.group, w.f, Person("Altra").reader(), id(), ada.mailbox, ada.root.publicKey, AT))
  }

  @Test
  fun `primo stato - un secondo dispositivo di chi crea legge l'atto 1`() {
    val w = World("Ada")
    val built = w.create()
    val ada = w["Ada"]
    val tablet = GroupReader(ada.mailbox, ada.code, ada.root.publicKey, ada.works.toMap())
    val v = GroupChecker.created(built.queued(), w.group, w.f, tablet) as GroupVerdict.Valid
    assertTrue(v.mine)
    assertEquals(ada.mailbox, v.writer)
    // Un altro non ha un pacchetto.
    assertSame(GroupVerdict.Unopened, GroupChecker.created(built.queued(), w.group, w.f, Person("Bea").reader()))
  }

  // --- Il mio gettone (punti 3 e 6) ----------------------------------------------------------------------------------

  @Test
  fun `il mio gettone - riserva giusta, già usata, di un altro amministratore, w che non ho`() {
    val w = classe()
    val (bruno, carlo, mara) = listOf(w["Bruno"], w["Carlo"], w["Mara"])
    val before = w.truth.row(carlo.mailbox)
    val reserve = carlo.reserve(w.group, bruno, 1)
    val built = w.build(bruno, listOf(GroupGesture.Rotate), reserves = mapOf(carlo.mailbox to reserve))
    val v = w.verdicts(built.queued()).getValue(carlo) as GroupVerdict.Valid
    w.commit(built)
    assertTrue(v.tokensChange)
    assertFalse(v.mine)
    val row = v.myRow!!
    val seed = { x: Int -> if (x in carlo.works) carlo.seed(w.group, x) else null }
    assertEquals(GroupMyToken.Row.OK, GroupMyToken.check(row, before, v.writer, v.tokensChange, v.mine, seed, GroupMyToken.Used()))
    val used = GroupMyToken.Used().plus(row)
    assertEquals(GroupMyToken.Row.REDO, GroupMyToken.check(row, before, v.writer, true, false, seed, used))
    // La stessa riserva in un atto di Mara: era per Bruno.
    assertEquals(GroupMyToken.Row.REDO, GroupMyToken.check(row, before, mara.mailbox, true, false, seed, GroupMyToken.Used()))
    // Un w che questo dispositivo non ha: prima riprendo la persona.
    assertEquals(GroupMyToken.Row.REFRESH, GroupMyToken.check(row, before, v.writer, true, false, { null }, GroupMyToken.Used()))
    // Riga uguale a prima: va bene; cambiata senza che i gettoni cambino: la rifaccio.
    assertEquals(GroupMyToken.Row.OK, GroupMyToken.check(row, row, v.writer, false, false, seed, GroupMyToken.Used()))
    assertEquals(GroupMyToken.Row.REDO, GroupMyToken.check(row, before, v.writer, false, false, seed, GroupMyToken.Used()))
  }

  @Test
  fun `il mio gettone - dopo un mio gesto la riga è il mio prossimo gettone`() {
    val w = classe()
    val (ada, carlo) = listOf(w["Ada"], w["Carlo"])
    val tok = carlo.token(w.group, 2)
    val req = GroupRequests.rinnova(w.group, AT, w.f, carlo.m, tok.token, carlo.work.epoch, 2, carlo.mailbox, carlo.work)
    val built = w.build(ada, listOf(GroupGesture.Token(carlo.mailbox, carlo.m, tok, req)))
    val v = w.verdicts(built.queued()).getValue(carlo) as GroupVerdict.Valid
    w.commit(built)
    assertTrue(v.mine)
    val seed = { x: Int -> if (x in carlo.works) carlo.seed(w.group, x) else null }
    val row = v.myRow!!
    assertEquals(GroupMyToken.Row.OK, GroupMyToken.check(row, null, v.writer, v.tokensChange, true, seed, GroupMyToken.Used()))
    assertEquals(GroupMyToken.Row.REDO, GroupMyToken.check(row, null, v.writer, v.tokensChange, true, seed, GroupMyToken.Used().plus(row)))
    assertEquals(GroupMyToken.Row.REDO, GroupMyToken.check(carlo.reserve(w.group, ada, 1), null, v.writer, v.tokensChange, true, seed, GroupMyToken.Used()))
    assertEquals(GroupMyToken.Row.REFRESH, GroupMyToken.check(row, null, v.writer, v.tokensChange, true, { null }, GroupMyToken.Used()))
  }
}
