package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.ChatOutboxGuard
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.benchGroup
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132 · Passo 5 · I messaggi di gruppo a un cambio d'epoca (§ 3.8 punto 7, § 8.2), su più telefoni e sul server finto
 * con la fila: la busta in coda si richiude con la chiave nuova **senza rifirmare** (stesso contenuto, stesso seme dei
 * sigilli), e il messaggio scritto subito dopo una rimozione arriva anche a chi ritira più tardi.
 */
class F8p132MessaggiTest {
  private val at = 1_764_000_000_000L

  /** Tutto quello che [p] apre ritirando e facendo girare i gruppi (una busta di un'epoca nuova aspetta la sua chiave). */
  private suspend fun opened(p: BenchPerson): List<PeopleEvent.Message> {
    val out = ArrayList<PeopleEvent.Message>()
    repeat(3) {
      out += p.client.pickup().filterIsInstance<PeopleEvent.Message>()
      p.groups.sync()
    }
    return out
  }

  @Test
  fun `il seme dei sigilli resta lo stesso quando la busta in coda si richiude`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    val g = benchGroup(prof, anna, carla)
    // Le buste della Chat partono solo col guardiano della coda (lo mette il gestore della Chat): qui dice sempre sì.
    prof.client.chatGuard = ChatOutboxGuard { true }
    val epoch = prof.groups.view(g)!!.epoch
    val mid = ChatTypes.newMid()
    val n = PampaCrypto.random(GroupLimits.SEAL_N_BYTES)
    val content = GroupContent.withGroupFields(ChatTypes.messaggio(mid, at, "sigillato", seal = "rune"), prof.groups.st(g), n)
    val seed = GroupContent.sealSeed(content, g, prof.mailbox)
    // Il messaggio entra nella coda (provvisorio, come lo mette il gestore della Chat) e lì aspetta.
    val ids = prof.client.stageGroupChat(g, content, mid)
    assertEquals("una busta per Anna e una per Carla", 2, ids.size)
    prof.groups.remove(g, carla.mailbox)
    assertTrue("l'epoca è cambiata", prof.groups.view(g)!!.epoch > epoch)
    prof.client.commitStaged(ids)
    prof.groups.flush()
    val got = opened(anna).single { ChatTypes.midOf(it.payload) == mid }
    assertEquals("seal.n arriva com'era", PampaBase64.encode(n), ((got.payload["seal"] as JsonObject)["n"] as JsonPrimitive).content)
    assertEquals("lo stesso seme prima e dopo la richiusura", seed, GroupContent.sealSeed(got.payload, g, prof.mailbox))
    assertFalse("Carla, tolta, non lo riceve", opened(carla).any { ChatTypes.midOf(it.payload) == mid })
    Unit
  }

  @Test
  fun `cambio d'epoca con un membro in tasca - il messaggio subito dopo arriva a tutti`() = runBlocking {
    val server = FakePeopleServer()
    val marco = BenchPerson(server, "Marco", deviceCount = 1)
    val giulia = BenchPerson(server, "Giulia", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val luca = BenchPerson(server, "Luca", deviceCount = 1)
    val g = benchGroup(marco, giulia, anna, luca)
    // Le riserve dei membri sono arrivate a Marco (le manda chi legge lo stato).
    for (p in listOf(giulia, anna, luca, marco)) {
      p.client.pickup()
      p.groups.sync()
    }
    val epoch = marco.groups.view(g)!!.epoch
    marco.groups.remove(g, luca.mailbox)
    assertTrue("l'epoca è cambiata", marco.groups.view(g)!!.epoch > epoch)
    // Subito dopo, prima che Giulia (in tasca) abbia ritirato lo stato nuovo.
    val mid = ChatTypes.newMid()
    marco.client.groupMessage(g, ChatTypes.messaggio(mid, at, "Domani in aula 3"))
    assertTrue("Anna lo apre", opened(anna).any { ChatTypes.midOf(it.payload) == mid })
    server.now += 10 * 60_000L
    assertTrue("Giulia lo apre quando ritira, 10 minuti dopo", opened(giulia).any { ChatTypes.midOf(it.payload) == mid })
    assertFalse("Luca, tolto, no", opened(luca).any { ChatTypes.midOf(it.payload) == mid })
    assertTrue("niente resta nella coda di Marco", marco.client.state.outbox.isEmpty())
  }
}
