package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.benchGroup
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.GroupMara
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132 · Passo 7 · Lo spostamento della fila sparita, i segnali di `st`, la ripresa e la via (B) sul motore
 * ([PeopleGroups]), su più telefoni e sul server finto con la fila di S16: i casi del § 8.2 del passo (la fila
 * cancellata, la candidata cancellata, la fila rifatta con lo stesso id, lo `st` più avanti, due amministratori che
 * spostano insieme, il telefono che torna dopo 35 giorni, la via (B) su una base buona e su una falsa, due telefoni sulla
 * stessa base falsa, l'uscita da amministratrice da confermare).
 */
class PeopleGroupsMoveTest {
  private val day = 86_400_000L
  private val minute = 61_000L

  private suspend fun sync(vararg people: BenchPerson) {
    for (p in people) {
      p.first.client.pickup()
      p.groups.sync()
    }
  }

  /** Qualche giro per tutti: le note vanno e vengono. */
  private suspend fun rounds(people: List<BenchPerson>) = repeat(3) { sync(*people.toTypedArray()) }

  /** Rileggono la fila adesso (la lettura di ogni giorno), poi il giro. */
  private suspend fun look(g: String, vararg people: BenchPerson) {
    for (p in people) p.groups.read(g)
    sync(*people)
  }

  /** Lo stesso stato per tutti quelli dentro (l'oracolo del § 8). */
  private fun same(g: String, inside: List<BenchPerson>): GroupView {
    val ref = inside.first().groups.view(g)!!
    val key = inside.first().groups.keyAt(g, ref.epoch)
    assertNotNull(key)
    for (p in inside) {
      val v = p.groups.view(g)!!
      assertEquals("stessa fila per ${p.name}", ref.f, v.f)
      assertEquals("stesso elenco per ${p.name}", ref.members.map { it.mailbox }, v.members.map { it.mailbox })
      assertEquals("stesso atto per ${p.name}", ref.r, v.r)
      assertEquals("stessa epoca per ${p.name}", ref.epoch, v.epoch)
      assertEquals("stesso nome per ${p.name}", ref.name, v.name)
      assertEquals(ref.admins, v.admins)
      assertEquals(ref.pr, v.pr)
      assertArrayEquals("la stessa chiave per ${p.name}", key, p.groups.keyAt(g, ref.epoch))
    }
    return ref
  }

  private fun events(p: BenchPerson, g: String, after: Long = 0) = p.groups.facts(g, after).map { it.event }

  private fun lastSeq(p: BenchPerson, g: String) = p.groups.facts(g).lastOrNull()?.seq ?: 0L

  private fun integrity(p: BenchPerson, g: String, after: Long = 0) = p.groups.facts(g, after).filter { it.event == ChatWire.GroupEvent.INTEGRITY }

  private class Team(val server: FakePeopleServer, val prof: BenchPerson, val anna: BenchPerson, val bruno: BenchPerson, val carla: BenchPerson, val g: String) {
    val all get() = listOf(prof, anna, bruno, carla)
    val f: String get() = prof.groups.view(g)!!.f!!
  }

  /** Prof crea (amministratore e protetto), Anna, Bruno e Carla entrano col QR; Anna diventa amministratrice. */
  private fun team(): Team = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    val g = benchGroup(prof, anna, bruno, carla)
    assertEquals(GestureOutcome(GestureOutcome.DONE), prof.groups.outcome(g, prof.groups.appoint(g, anna.mailbox)))
    sync(anna, bruno, carla, prof)
    for (p in listOf(prof, anna, bruno, carla)) GroupMara.noWait(p.groups)
    Team(server, prof, anna, bruno, carla, g)
  }

  /** `f'_i` dalla base [v] (punto 17), come lo calcolano i telefoni e il server. */
  private fun candidate(p: BenchPerson, g: String, v: GroupView, i: Int): String =
    GroupQueueIds.moved(GroupQueueIds.moveSecret(p.groups.keyAt(g, v.epoch)!!, g, v.f!!, v.r, i), v.admins, v.pr)

  // --- Lo spostamento (punto 17) ---------------------------------------------------------------------------------------

  @Test
  fun `fila cancellata - l'amministratore la sposta dalla base comune, gli altri la seguono, rev continua e il gesto parte di là`() = runBlocking {
    val x = team()
    val g = x.g
    val before = same(g, x.all)
    val f0 = before.f!!
    val f1 = candidate(x.prof, g, before, 1)
    x.server.queues.erase(f0)
    x.server.now += minute
    val id = x.prof.groups.rename(g, "Spostata")
    assertEquals(GestureOutcome(GestureOutcome.PENDING), x.prof.groups.outcome(g, id))

    look(g, x.prof)
    look(g, *x.all.toTypedArray())
    rounds(x.all)

    val after = same(g, x.all)
    assertEquals(f1, after.f)
    assertEquals("Spostata", after.name)
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, id))
    // `rev` continua: lo `sposta` è uno, la rinomina l'altro.
    assertEquals(before.rev + 2, after.rev)
    assertEquals(listOf(before.r + 1, before.r + 2), x.server.queues.queues.getValue(f1).acts.map { it.r })
    // Su una fila spostata lo `st` porta anche `f`.
    assertEquals(f1, x.bruno.groups.st(g)!!["f"]!!.jsonPrimitive.content)
    for (p in x.all) assertEquals(emptyList<GroupFact>(), integrity(p, g))
    for (p in x.all) assertEquals("ok", p.groups.view(g)!!.managing)
  }

  @Test
  fun `gone senza reason a chi scrive - il gesto aspetta la lettura, deleted sposta la fila e il gesto parte di la`() = runBlocking {
    val x = team()
    val g = x.g
    val before = same(g, x.all)
    val f0 = before.f!!
    val f1 = candidate(x.prof, g, before, 1)
    // F8.132 · Passo 8 · La fila sparisce fra la lettura di Prof e il suo atto. A chi scrive S16 risponde `gone` senza
    // `reason` (la prova d'incontro): chiusa o cancellata, la risposta non lo dice.
    var erased = false
    x.server.queues.hostile.beforeWrite = { _, f ->
      if (f == f0 && !erased) {
        erased = true
        x.server.queues.erase(f0)
      }
    }
    x.server.now += minute
    val id = x.prof.groups.rename(g, "Spostata")
    assertTrue(erased)
    // Non è `refused` e il gruppo non si chiude dalla sola risposta: il gesto aspetta la lettura.
    assertEquals(GestureOutcome(GestureOutcome.PENDING), x.prof.groups.outcome(g, id))
    assertFalse(x.prof.groups.view(g)!!.closed)
    x.server.queues.hostile.beforeWrite = null

    look(g, x.prof)
    look(g, *x.all.toTypedArray())
    rounds(x.all)

    // La lettura dice `deleted`: la fila si sposta e la rinomina parte sulla fila nuova.
    val after = same(g, x.all)
    assertEquals(f1, after.f)
    assertEquals("Spostata", after.name)
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, id))
    assertEquals(listOf(before.r + 1, before.r + 2), x.server.queues.queues.getValue(f1).acts.map { it.r })
  }

  @Test
  fun `candidata cancellata - deleted vale come chiusa e si passa alla seconda`() = runBlocking {
    val x = team()
    val g = x.g
    val before = same(g, x.all)
    val f1 = candidate(x.prof, g, before, 1)
    val f2 = candidate(x.prof, g, before, 2)
    // La prima candidata c'era ed è stata cancellata: resta il segno.
    x.server.queues.marks[f1] = x.server.now + 396 * day
    x.server.queues.erase(before.f!!)
    x.server.now += minute

    look(g, x.prof)
    look(g, *x.all.toTypedArray())
    rounds(x.all)

    val after = same(g, x.all)
    assertEquals(f2, after.f)
    assertFalse(f1 in x.server.queues.queues)
    assertEquals(listOf(before.r + 1), x.server.queues.queues.getValue(f2).acts.map { it.r })
    assertEquals(before.rev + 1, after.rev)
  }

  @Test
  fun `fila rifatta con lo stesso id - il server risponde gone e il gruppo si sposta ancora senza due atti uguali`() = runBlocking {
    val x = team()
    val g = x.g
    val before = same(g, x.all)
    val x1 = GroupQueueIds.moveSecret(x.prof.groups.keyAt(g, before.epoch)!!, g, before.f!!, before.r, 1)
    val f1 = GroupQueueIds.moved(x1, before.admins, before.pr)
    x.server.queues.erase(before.f!!)
    x.server.now += minute
    look(g, x.prof)
    look(g, *x.all.toTypedArray())
    assertEquals(f1, same(g, x.all).f)

    // Il server cancella anche la fila spostata, col segno. Prof (uno Store modificato) la rifà con lo stesso x_1.
    x.server.queues.erase(f1)
    x.server.now += minute
    val api = PeopleApi(x.prof.first.device.http, x.prof.first.device.auth)
    val again = buildJsonObject {
      put("op", PampaBase64.encode(ByteArray(16) { 7 }))
      put("x", PampaBase64.encode(x1))
      putJsonArray("a") { before.admins.forEach { add(JsonPrimitive(it)) } }
      before.pr?.let { put("pa", it) }
      put("r", before.r + 1)
      fakeAct("di nuovo", pk = 1).forEach { (k, v) -> put(k, v) }
    }
    assertEquals("gone", refusal { api.createQueue(again) }.code)
    assertFalse(f1 in x.server.queues.queues)

    // I telefoni trovano la fila cancellata e la spostano di nuovo, dalla base comune (lo `sposta` di prima).
    x.server.now += day
    look(g, x.prof)
    look(g, *x.all.toTypedArray())
    rounds(x.all)
    val after = same(g, x.all)
    assertNotEquals(f1, after.f)
    assertNotEquals(before.f, after.f)
    assertEquals(listOf(before.r + 2), x.server.queues.queues.getValue(after.f!!).acts.map { it.r })
    assertEquals(before.rev + 2, after.rev)
    for (p in x.all) assertEquals(emptyList<GroupFact>(), integrity(p, g))
  }

  @Test
  fun `due amministratori spostano insieme - il secondo riceve exists, rilegge e trova lo spostamento fatto`() = runBlocking {
    val x = team()
    val g = x.g
    val before = same(g, x.all)
    val f1 = candidate(x.prof, g, before, 1)
    x.server.queues.erase(before.f!!)
    x.server.now += minute
    look(g, x.prof)
    assertEquals(f1, x.prof.groups.view(g)!!.f)

    // Anna legge la candidata un attimo prima che Prof la crei (per lei non c'è ancora), poi la crea anche lei.
    var hidden = false
    x.server.queues.hostile.redirect = { who, f ->
      if (who == x.anna.account.id && f == f1 && !hidden) {
        hidden = true
        "nessuna-fila-qui-000"
      } else {
        null
      }
    }
    look(g, x.anna)
    assertTrue(hidden)
    x.server.queues.hostile.redirect = null
    assertEquals(f1, x.anna.groups.view(g)!!.f)
    // Un gruppo solo: la fila spostata ha un atto solo.
    assertEquals(1, x.server.queues.queues.getValue(f1).acts.size)

    look(g, *x.all.toTypedArray())
    rounds(x.all)
    assertEquals(f1, same(g, x.all).f)
    for (p in x.all) assertEquals(emptyList<GroupFact>(), integrity(p, g))
  }

  // --- I segnali di `st` (punto 13) ------------------------------------------------------------------------------------

  @Test
  fun `st più avanti - rileggo, la fila lo spiega e non succede niente`() = runBlocking {
    val x = team()
    val g = x.g
    x.server.now += minute
    x.anna.groups.rename(g, "Avanti")
    val st = x.anna.groups.st(g)!!
    val seq = lastSeq(x.bruno, g)
    x.bruno.groups.noteSt(g, x.anna.mailbox, st)
    x.bruno.groups.sync()
    assertEquals("Avanti", x.bruno.groups.view(g)!!.name)
    x.server.now += minute
    x.bruno.groups.sync()
    assertEquals(emptyList<GroupFact>(), integrity(x.bruno, g, seq))
  }

  @Test
  fun `st più avanti - la fila non lo spiega, dopo un minuto stuck e la gestione va avanti`() = runBlocking {
    val x = team()
    val g = x.g
    val before = same(g, x.all)
    // Il server nasconde a Bruno gli atti nuovi.
    x.server.queues.hostile.tamperRead = { who, _, acts -> if (who == x.bruno.account.id) acts.filter { it.r <= before.r } else acts }
    x.server.now += minute
    x.anna.groups.rename(g, "Nascosta")
    val seq = lastSeq(x.bruno, g)
    x.bruno.groups.noteSt(g, x.anna.mailbox, x.anna.groups.st(g)!!)
    x.bruno.groups.sync()
    assertEquals(emptyList<GroupFact>(), integrity(x.bruno, g, seq))
    x.server.now += minute
    x.bruno.groups.sync()
    val stuck = integrity(x.bruno, g, seq)
    assertEquals(listOf(ChatWire.GroupIntegrity.STUCK), stuck.map { it.what })
    assertEquals("ok", x.bruno.groups.view(g)!!.managing)
    assertEquals(before.r, x.bruno.groups.view(g)!!.r)

    // Il server smette: alla lettura Bruno va avanti.
    x.server.queues.hostile.tamperRead = null
    look(g, x.bruno)
    assertEquals("Nascosta", x.bruno.groups.view(g)!!.name)
  }

  // --- La ripresa e la via (B) (punto 17 bis) --------------------------------------------------------------------------

  /**
   * Il telefono [away] è spento; Prof cambia la chiave (A1) e poi scrive la base: un'altra rotazione buona, o ([forged])
   * una rotazione con un nome falso nello stato. Gli altri (tranne [away]) leggono tutto, poi si spengono. Il server
   * butta i pacchetti di A1. Ridà A1.
   */
  private suspend fun absence(x: Team, away: List<BenchPerson>, forged: Boolean): Long {
    val g = x.g
    val awake = x.all - away.toSet()
    x.server.now += minute
    x.prof.groups.rotate(g)
    rounds(awake)
    val a1 = x.prof.groups.view(g)!!.r
    x.server.now += minute
    if (forged) GroupMara.forgeRotation(x.prof.groups, g, "Falso") else x.prof.groups.rotate(g)
    rounds(awake)
    x.server.queues.dropPackets(x.f, a1)
    return a1
  }

  @Test
  fun `telefono che torna dopo 35 giorni - i pacchetti buttati tornano con la ripresa e ogni atto è controllato`() = runBlocking {
    val x = team()
    val g = x.g
    val awake = listOf(x.prof, x.anna, x.carla)
    // Ventuno cambi di chiave mentre Bruno è spento: il server butta i pacchetti oltre le 20 epoche dopo 30 giorni.
    repeat(21) {
      x.server.now += minute
      x.prof.groups.rotate(g)
    }
    rounds(awake)
    x.server.now += 35 * day
    x.server.queues.alarm()
    val q = x.server.queues.queues.getValue(x.f)
    assertTrue(q.acts.any { it.packetsGone })
    val seq = lastSeq(x.bruno, g)

    // Bruno torna: non apre il primo cambio, chiede `ripresa`, gli altri gli rifanno i pacchetti.
    look(g, x.bruno)
    assertEquals("waiting", x.bruno.groups.view(g)!!.managing)
    rounds(awake)
    sync(x.bruno)
    rounds(x.all)

    same(g, x.all)
    // Le buste di quel tratto sono scadute (`stale`); il gruppo è cambiato mentre era via, ma ogni atto è controllato:
    // niente da confermare.
    assertEquals(listOf(PeopleGroups.STALE, ChatWire.GroupEvent.CHANGED), events(x.bruno, g, seq))
    assertEquals(emptyList<GroupFact>(), integrity(x.bruno, g, seq))
    val v = x.bruno.groups.view(g)!!
    assertEquals("ok", v.managing)
    assertFalse(v.writingPaused)
    assertFalse(v.readOnly)
  }

  @Test
  fun `via B su una base buona - changed e da confermare, poi riscontro e la conferma completa`() = runBlocking {
    val x = team()
    val g = x.g
    absence(x, listOf(x.bruno), forged = false)
    val seq = lastSeq(x.bruno, g)
    look(g, x.bruno)
    assertEquals("waiting" to "sync", x.bruno.groups.view(g)!!.let { it.managing to it.why })
    // Nessuno risponde per un giorno: la via (B), dall'atto più nuovo che cambia epoca e che so aprire.
    x.server.now += day + minute
    look(g, x.bruno)
    val v = x.bruno.groups.view(g)!!
    assertEquals(listOf(ChatWire.GroupEvent.CHANGED), events(x.bruno, g, seq))
    assertEquals("waiting" to "confirm", v.managing to v.why)
    assertEquals(x.prof.groups.view(g)!!.r, v.r)
    assertEquals(x.prof.groups.view(g)!!.epoch, v.epoch)
    val after = lastSeq(x.bruno, g)

    // Anna si riaccende: pacchetti rifatti e `riscontro` per la base che conta.
    rounds(listOf(x.anna))
    sync(x.bruno)
    rounds(x.all)
    assertEquals(listOf(ChatWire.GroupEvent.RESUMED), events(x.bruno, g, after))
    assertEquals(emptyList<GroupFact>(), integrity(x.bruno, g, seq))
    same(g, x.all)
    val w = x.bruno.groups.view(g)!!
    assertEquals("ok", w.managing)
    assertFalse(w.writingPaused)
  }

  @Test
  fun `via B su una base buona - un gesto aspetta la conferma e parte dopo il riscontro`() = runBlocking {
    val x = team()
    val g = x.g
    absence(x, listOf(x.anna), forged = false)
    val seq = lastSeq(x.anna, g)
    look(g, x.anna)
    x.server.now += day + minute
    look(g, x.anna)
    val v = x.anna.groups.view(g)!!
    assertEquals("waiting" to "confirm", v.managing to v.why)
    assertTrue(ChatWire.GroupEvent.CHANGED in events(x.anna, g, seq))
    val last = x.server.queues.queues.getValue(x.f).last
    val id = x.anna.groups.rename(g, "Dopo")
    sync(x.anna)
    assertEquals(GestureOutcome(GestureOutcome.PENDING), x.anna.groups.outcome(g, id))
    assertEquals(last, x.server.queues.queues.getValue(x.f).last)

    rounds(listOf(x.bruno))
    sync(x.anna)
    rounds(x.all)
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.anna.groups.outcome(g, id))
    assertEquals("Dopo", same(g, x.all).name)
    assertEquals("ok", x.anna.groups.view(g)!!.managing)
    assertTrue(ChatWire.GroupEvent.RESUMED in events(x.anna, g, seq))
    assertEquals(emptyList<GroupFact>(), integrity(x.anna, g, seq))
  }

  @Test
  fun `via B su una base falsa - scartato e i pacchetti, la conferma completa butta la base e dice chi l'ha firmata`() = runBlocking {
    val x = team()
    val g = x.g
    absence(x, listOf(x.bruno), forged = true)
    val seq = lastSeq(x.bruno, g)
    look(g, x.bruno)
    x.server.now += day + minute
    look(g, x.bruno)
    assertEquals("Falso", x.bruno.groups.view(g)!!.name)
    assertEquals("waiting" to "confirm", x.bruno.groups.view(g)!!.let { it.managing to it.why })

    rounds(listOf(x.anna))
    sync(x.bruno)
    rounds(x.all)

    val ev = events(x.bruno, g, seq)
    assertEquals(ev.toString(), listOf(ChatWire.GroupEvent.CHANGED, ChatWire.GroupEvent.INTEGRITY, ChatWire.GroupEvent.CHANGED, ChatWire.GroupEvent.RESUMED), ev)
    val bad = integrity(x.bruno, g, seq).single()
    assertEquals(ChatWire.GroupIntegrity.ACT, bad.what)
    assertEquals(x.prof.mailbox, bad.who)
    val v = same(g, x.all)
    assertEquals("Gita", v.name)
    assertEquals("ok", x.bruno.groups.view(g)!!.managing)
    // F8.132b · Neon B3: buttata la base, la chiave della sua epoca non resta (né nel motore né per i messaggi).
    assertNull(x.bruno.groups.keyAt(g, v.epoch + 1))
  }

  @Test
  fun `due telefoni sulla stessa base falsa - non si confermano fra loro, poi un compagno che ha controllato la butta`() = runBlocking {
    val x = team()
    val g = x.g
    val two = listOf(x.bruno, x.carla)
    absence(x, two, forged = true)
    val seq = two.associateWith { lastSeq(it, g) }
    for (p in two) look(g, p)
    rounds(two)
    x.server.now += day + minute
    for (p in two) look(g, p)
    rounds(two)
    // Si scrivono: ognuno vede nello `st` dell'altro la stessa base, e non conferma niente.
    x.bruno.groups.noteSt(g, x.carla.mailbox, x.carla.groups.st(g)!!)
    x.carla.groups.noteSt(g, x.bruno.mailbox, x.bruno.groups.st(g)!!)
    x.server.now += day + minute
    for (p in two) look(g, p)
    rounds(two)
    for (p in two) {
      val v = p.groups.view(g)!!
      assertEquals("${p.name} da confermare", "waiting" to "confirm", v.managing to v.why)
      assertEquals("Falso", v.name)
      assertFalse(ChatWire.GroupEvent.RESUMED in events(p, g, seq.getValue(p)))
    }

    // Anna (che ha controllato la catena) si riaccende: `scartato` e i pacchetti a tutti e due.
    rounds(listOf(x.anna))
    rounds(two)
    rounds(x.all)
    for (p in two) {
      val ev = events(p, g, seq.getValue(p))
      assertEquals(ev.toString(), listOf(ChatWire.GroupEvent.CHANGED, ChatWire.GroupEvent.INTEGRITY, ChatWire.GroupEvent.CHANGED, ChatWire.GroupEvent.RESUMED), ev)
      assertEquals(x.prof.mailbox, integrity(p, g, seq.getValue(p)).single().who)
    }
    assertEquals("Gita", same(g, x.all).name)
  }

  @Test
  fun `uscita da amministratrice da confermare - per Mail esce subito, l'atto parte solo dopo la conferma e non scade`() = runBlocking {
    val x = team()
    val g = x.g
    absence(x, listOf(x.anna), forged = false)
    look(g, x.anna)
    x.server.now += day + minute
    look(g, x.anna)
    assertEquals("waiting" to "confirm", x.anna.groups.view(g)!!.let { it.managing to it.why })
    val last = x.server.queues.queues.getValue(x.f).last

    x.anna.groups.leave(g)
    assertTrue(x.anna.groups.view(g)!!.removed)
    assertFalse(g in x.anna.groups.listed())
    // Otto giorni senza risposte: l'atto non parte e l'uscita non scade.
    repeat(8) {
      x.server.now += day
      look(g, x.anna)
    }
    assertEquals(last, x.server.queues.queues.getValue(x.f).last)

    // Bruno risponde col `riscontro`: l'uscita parte.
    rounds(listOf(x.bruno))
    sync(x.anna)
    rounds(x.all)
    assertTrue(x.server.queues.queues.getValue(x.f).last > last)
    val rest = x.all - x.anna
    val v = same(g, rest)
    assertTrue(v.members.none { it.mailbox == x.anna.mailbox })
    assertFalse(x.anna.mailbox in v.admins)
  }

  // --- F8.132b · Le correzioni dopo le review ---------------------------------------------------------------------------

  @Test
  fun `ripresa in sospeso - il gruppo è in pausa, il gesto aspetta e parte quando arrivano i pacchetti`() = runBlocking {
    val x = team()
    val g = x.g
    // F8.132b · Sol B2, Neon B3: prima dei pacchetti di ripresa da qui non parte niente.
    absence(x, listOf(x.anna), forged = false)
    look(g, x.anna)
    val v = x.anna.groups.view(g)!!
    assertEquals("waiting" to "sync", v.managing to v.why)
    assertTrue(v.syncing)
    val last = x.server.queues.queues.getValue(x.f).last
    val id = x.anna.groups.rename(g, "Ferma")
    sync(x.anna)
    assertEquals(GestureOutcome(GestureOutcome.PENDING), x.anna.groups.outcome(g, id))
    assertEquals(last, x.server.queues.queues.getValue(x.f).last)

    rounds(listOf(x.prof, x.bruno, x.carla))
    sync(x.anna)
    rounds(x.all)
    assertFalse(x.anna.groups.view(g)!!.syncing)
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.anna.groups.outcome(g, id))
    assertEquals("Ferma", same(g, x.all).name)
  }

  @Test
  fun `via B - lo st di un compagno di prima con un atto che non conto ferma la scrittura anche senza scartato`() = runBlocking {
    val x = team()
    val g = x.g
    // F8.132b · Sol B2: la ripresa ancora aperta non spegne i segnali dei compagni dell'ultimo stato controllato.
    absence(x, listOf(x.bruno), forged = false)
    look(g, x.bruno)
    x.server.now += day + minute
    look(g, x.bruno)
    val v = x.bruno.groups.view(g)!!
    assertEquals("waiting" to "confirm", v.managing to v.why)
    assertFalse(v.writingPaused)
    x.bruno.groups.noteSt(g, x.anna.mailbox, GroupContent.st(v.r + 1, PampaCrypto.random(32)))
    x.bruno.groups.sync()
    assertTrue(x.bruno.groups.view(g)!!.writingPaused)
  }

  @Test
  fun `via B - alla conferma completa la fila dà un'altra impronta al numero della base, forked e non scartata`() = runBlocking {
    val x = team()
    val g = x.g
    // F8.132b · Sol B3: due impronte per lo stesso numero sono due file, non una base da buttare né da confermare.
    absence(x, listOf(x.bruno), forged = false)
    val seq = lastSeq(x.bruno, g)
    look(g, x.bruno)
    x.server.now += day + minute
    look(g, x.bruno)
    val v = x.bruno.groups.view(g)!!
    assertEquals("waiting" to "confirm", v.managing to v.why)
    val f = x.f
    val q = x.server.queues
    val fork = q.fork(f)
    q.replace(fork, v.r, PampaCrypto.random(64))
    q.hostile.redirect = { who, ff -> if (who == x.bruno.account.id && ff == f) fork else null }
    rounds(listOf(x.anna))
    sync(x.bruno)
    rounds(listOf(x.anna, x.bruno))
    val bad = integrity(x.bruno, g, seq)
    assertEquals(bad.toString(), listOf(ChatWire.GroupIntegrity.FORKED), bad.map { it.what })
    assertEquals(v.r, x.bruno.groups.view(g)!!.r)
  }

  @Test
  fun `spostamento con la risposta persa - un solo sposta e gli avvisi arrivano anche a chi non rilegge`() = runBlocking {
    val x = team()
    val g = x.g
    // F8.132b · Sol B7: lo `sposta` è salvato con i suoi avvisi prima della rete; dopo la risposta persa la rilettura lo
    // ritrova e gli avvisi partono.
    val before = same(g, x.all)
    val f1 = candidate(x.prof, g, before, 1)
    x.server.queues.erase(before.f!!)
    x.server.now += minute
    x.server.queues.hostile.loseWrites = 1
    look(g, x.prof)
    assertEquals(0, x.server.queues.hostile.loseWrites)
    assertEquals(f1, x.prof.groups.view(g)!!.f)
    rounds(x.all)
    for (p in x.all) assertEquals(p.name, f1, p.groups.view(g)!!.f)
    assertEquals(listOf(before.r + 1), x.server.queues.queues.getValue(f1).acts.map { it.r })
    for (p in x.all) assertEquals(emptyList<GroupFact>(), integrity(p, g))
  }
}
