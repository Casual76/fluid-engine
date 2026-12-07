package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.ChatOutboxGuard
import dev.antigravity.fluidengine.people.PersonIdentity
import dev.antigravity.fluidengine.people.benchGroup
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.GroupMara
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132d · Gli ultimi tre punti della terza verifica (Sol `sol-3.md`, Neon `neon-3.md`) sul motore dei gruppi: lo `st`
 * di un compagno arrivato fra il permesso calcolato e la consegna (D1), e i tratti della via (B) con un atto intero senza
 * il mio pacchetto, una rimozione prima di un buco o di un atto senza di me, e una base agganciata a un atto scartato
 * dopo un buco vero (D3).
 */
class F8p132dMotoreTest {
  private val minute = 61_000L
  private val day = 86_400_000L
  private val at = 1_764_000_000_000L

  private suspend fun sync(vararg people: BenchPerson) {
    for (p in people) {
      p.first.client.pickup()
      p.groups.sync()
    }
  }

  private suspend fun rounds(people: List<BenchPerson>) = repeat(3) { sync(*people.toTypedArray()) }

  /** Rileggono la fila adesso (la lettura di ogni giorno), poi il giro. */
  private suspend fun look(g: String, vararg people: BenchPerson) {
    for (p in people) p.groups.read(g)
    sync(*people)
  }

  private class Team(val server: FakePeopleServer, val prof: BenchPerson, val anna: BenchPerson, val bruno: BenchPerson, val carla: BenchPerson, val g: String) {
    val all get() = listOf(prof, anna, bruno, carla)
    val awake get() = listOf(prof, anna, carla)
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

  /** Le buste di [from] arrivate nella casella di [to] e non ancora prese. */
  private fun envelopes(x: Team, from: BenchPerson, to: BenchPerson): Int =
    x.server.mailboxes[to.mailbox]?.envelopes?.count { it.from == from.mailbox } ?: 0

  /** Prof cambia la chiave e gli svegli leggono: ridà il numero dell'atto. */
  private suspend fun rotate(x: Team): Long {
    x.server.now += minute
    x.prof.groups.rotate(x.g)
    rounds(x.awake)
    return x.prof.groups.view(x.g)!!.r
  }

  /** Bruno, spento da prima di A1 (i pacchetti di A1 il server li butta), rilegge oggi e dopo un giorno: la via (B). */
  private suspend fun viaB(x: Team, a1: Long) {
    x.server.queues.dropPackets(x.f, a1)
    look(x.g, x.bruno)
    assertEquals("waiting" to "sync", x.bruno.groups.view(x.g)!!.let { it.managing to it.why })
    x.server.now += day + minute
    look(x.g, x.bruno)
  }

  /** Un cambio di chiave fatto a mano da [prev], col numero [r] (e, per le prove, un nome firmato falso). */
  private fun rotation(prev: ValidState, r: Long, me: PersonIdentity, forged: String? = null): GroupBuilt =
    GroupBuilder.build(prev, r, me.mailbox, me.work, listOf(GroupGesture.Rotate), emptyMap(), GroupBuilder.newOp(), null, forgedName = forged)

  // --- D1 · Sol C2 · Lo `st` fra il permesso calcolato e la consegna ----------------------------------------------------

  @Test
  fun `via B - lo st di un compagno arriva dopo il calcolo di ready e prima della consegna - la busta resta in coda`() = runBlocking {
    val x = team()
    val g = x.g
    val a1 = rotate(x)
    rotate(x)
    viaB(x, a1)
    val v = x.bruno.groups.view(g)!!
    assertEquals("waiting" to "confirm", v.managing to v.why)
    assertFalse("adesso si scrive", v.writingPaused)
    val mid = ChatTypes.newMid()
    x.bruno.client.groupMessage(g, ChatTypes.messaggio(mid, at, "sulla base da confermare"), flush = false)
    val toAnna = envelopes(x, x.bruno, x.anna)
    // Il motore rilegge e mette il gruppo fra quelli pronti; poi, dentro lo svuotamento e prima della consegna (qui il
    // guardiano della Chat, che gira proprio lì), la ricezione registra lo `st` di Anna: un atto che Bruno non conta.
    x.bruno.client.chatGuard = ChatOutboxGuard {
      x.bruno.groups.noteSt(g, x.anna.mailbox, GroupContent.st(v.r + 1, PampaCrypto.random(32)))
      true
    }
    x.bruno.groups.flushForWork()
    assertTrue("la busta resta in coda", x.bruno.client.state.outbox.any { it.group && it.label == "gruppo $g" })
    assertEquals("ad Anna non è arrivato niente", toAnna, envelopes(x, x.bruno, x.anna))
    assertTrue("la scrittura è ferma", x.bruno.groups.view(g)!!.writingPaused)
  }

  // --- D3 · Sol C4, Neon C4 · I tratti della via (B) attraverso i buchi -----------------------------------------------

  @Test
  fun `via B - atto intermedio senza il mio pacchetto (bytes presenti) e base agganciata a lui - la base non passa`() = runBlocking {
    val x = team()
    val g = x.g
    val before = x.bruno.groups.view(g)!!
    val a1 = rotate(x)
    rotate(x)
    // 23: un cambio di chiave intero, ma senza il pacchetto di Bruno (gli altri ci sono); 24: la base, agganciata al 23,
    // col pacchetto di Bruno e un nome falso.
    val work = x.bruno.first.persona.identity()!!.work
    x.prof.groups.forgeActs(g) { v, f, r, me ->
      val a23 = rotation(v, r, me)
      val pk = a23.act.pk.filter { runCatching { GroupPackets.openPacket(work.enc, g, f, r, x.bruno.mailbox, it) }.getOrNull() == null }
      check(pk.size == a23.act.pk.size - 1)
      val act23 = a23.act.let { GroupAct(it.r, it.tk, it.th, it.state, pk, it.out, it.ph, it.fp, it.c) }
      val b24 = rotation(ValidState(a23.body, act23.print, a23.key, a23.rows), r + 1, me, forged = "Falso")
      listOf(a23 to act23, b24 to b24.act)
    }
    viaB(x, a1)
    val v = x.bruno.groups.view(g)!!
    assertTrue("la base non passa: il gruppo si legge soltanto", v.readOnly)
    assertEquals("Bruno resta al suo ultimo stato controllato", before.r, v.r)
    assertNotEquals("Falso", v.name)
  }

  @Test
  fun `via B - rimozione nel tratto apribile, atto successivo senza di me e due atti falsi dopo - la base non passa`() = removedThenForged(drop = false)

  @Test
  fun `via B - rimozione nel tratto apribile, atto successivo coi pacchetti caduti e due atti falsi dopo - la base non passa`() = removedThenForged(drop = true)

  /**
   * D3 (b): 22 valido; 23 Prof toglie Bruno; 24 un cambio di chiave senza Bruno ([drop]: coi pacchetti buttati dal
   * server); 25 lo stato di prima della rimozione (Bruno dentro, con la sua `m`) rimesso in fila sopra il 24; 26 un cambio
   * di chiave sopra il 25, la base.
   */
  private fun removedThenForged(drop: Boolean) = runBlocking {
    val x = team()
    val g = x.g
    val before = x.bruno.groups.view(g)!!
    val a1 = rotate(x)
    rotate(x)
    var s22: ValidState? = null
    x.prof.groups.forgeActs(g) { v, _, _, _ -> s22 = v; emptyList() }
    x.server.now += minute
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, x.prof.groups.remove(g, x.bruno.mailbox)))
    rounds(x.awake)
    val r24 = rotate(x)
    x.prof.groups.forgeActs(g) { v, _, r, me ->
      val old = s22!!
      val b25 = rotation(ValidState(old.body, v.print, old.key, old.rows), r, me)
      val b26 = rotation(b25.next, r + 1, me)
      listOf(b25 to b25.act, b26 to b26.act)
    }
    if (drop) x.server.queues.dropPackets(x.f, r24)
    viaB(x, a1)
    val v = x.bruno.groups.view(g)!!
    assertTrue("la base non passa: il gruppo si legge soltanto", v.readOnly)
    assertEquals("Bruno resta al suo ultimo stato controllato", before.r, v.r)
  }

  @Test
  fun `via B - atto scartato nel tratto apribile, poi lacuna reale e base agganciata all'impronta scartata - la base non passa`() = runBlocking {
    val x = team()
    val g = x.g
    val before = x.bruno.groups.view(g)!!
    val a1 = rotate(x)
    rotate(x)
    // 23: lo stato falsato (scartato dal controllo di ogni giorno); 24: un atto qualsiasi, coi pacchetti poi buttati dal
    // server (un buco vero); 25: la base, agganciata al 23.
    var r24 = 0L
    x.prof.groups.forgeActs(g) { v, _, r, me ->
      val a23 = rotation(v, r, me, forged = "Falso")
      val a24 = rotation(a23.next, r + 1, me)
      val b25 = rotation(a23.next, r + 2, me)
      r24 = r + 1
      listOf(a23 to a23.act, a24 to a24.act, b25 to b25.act)
    }
    x.server.queues.dropPackets(x.f, r24)
    viaB(x, a1)
    val v = x.bruno.groups.view(g)!!
    assertTrue("la base non passa: il gruppo si legge soltanto", v.readOnly)
    assertEquals("Bruno resta al suo ultimo stato controllato", before.r, v.r)
    assertNotEquals("Falso", v.name)
  }
}
