package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.chat.ChatBody
import dev.antigravity.fluidengine.account.chat.ChatDeliveryState
import dev.antigravity.fluidengine.account.chat.ChatGroup
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatPage
import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.ChatWritingState
import dev.antigravity.fluidengine.account.testing.ProvaMail
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.132 · Passo 5 · Tre delle quattro aggiunte di Domanda 1 **sul gestore vero**, con i telefoni veri della scena
 * ([VeroChatHarness]): `writing` in pausa per il mio ingresso da confermare (con chi conferma) e `chat.send` che risponde
 * `not_ready`; `members[].gone` dal giorno dopo il primo esito `gone`; il `gap` `device_stale` col gruppo in `cids` per
 * un telefono rimasto fuori più a lungo della casella. La quarta (`managing` `waiting` con `sync` e `since`) viene da un
 * atto che il telefono non apre ancora: la scena non lo sa preparare, la provano il motore (`PeopleGroups`) e il finto
 * (`F8p132Domanda1FintoTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p132Domanda1VeroTest {
  @get:Rule val tmp = TemporaryFolder()
  private lateinit var h: VeroChatHarness

  @Before
  fun ready() {
    h = VeroChatHarness(tmp.root)
    h.scene.signIn()
    h.scene.grant()
    runBlocking { h.chats.hello() }
  }

  @After
  fun inShape() {
    try {
      assertEquals("risposte fuori forma", emptyList<String>(), h.violations())
    } finally {
      h.close()
    }
  }

  private fun <T> ChatResult<T>.ok(): T = (this as? ChatResult.Ok<T>)?.value ?: throw AssertionError("atteso Ok, arrivato $this")

  private suspend fun group(cid: String): ChatGroup = h.chats.contacts().ok().groups.firstOrNull { it.cid == cid } ?: throw AssertionError("$cid non è nella rubrica")

  private suspend fun drain(): List<ChatItem> {
    val all = ArrayList<ChatItem>()
    while (true) {
      val page: ChatPage = h.chats.pull().ok()
      if (page.items.isEmpty()) return all
      all += page.items
      h.chats.ack(page.queue, page.lastSeq!!).ok()
      if (!page.more) return all
    }
  }

  @Test
  fun `ingresso da confermare - writing in pausa con join e chi conferma, chat send not_ready`() = runBlocking {
    val ada = h.scene.addContact("Ada")
    val gcid = h.scene.joinedGroup("Classe", listOf(ada), listOf(ada), confirm = true)
    val writing = group(gcid).writing ?: throw AssertionError("writing manca")
    assertEquals(ChatWritingState.PAUSED, writing.state)
    assertEquals("join", writing.why)
    assertEquals("chi conferma è Ada, di cui ho usato il QR", ada, writing.who)
    // F8.132b · Neon M7: anche da quando aspetta, perché Mail conti i 7 giorni sull'ora dello Store.
    assertNotNull("since", writing.since)
    val r = h.chats.send(gcid, ProvaMail.newMid(), ChatBody("ci sei?"))
    assertEquals("not_ready", (r as? ChatResult.Refused)?.wire)
    Unit
  }

  @Test
  fun `membro andato via - gone solo con esiti gone in due giorni diversi, prima no`() = runBlocking {
    // F8.132 · Passo 6 · La regola vera (§ 3.8 punto 4 bis): `gone` quando la casella è stata vista chiusa in due giorni
    // diversi. Marco è un membro, non un amministratore: la prova del giorno dopo non lo riguarda, ci vuole un secondo
    // invio in un altro giorno.
    val marco = h.scene.addContact("Marco")
    val luca = h.scene.addContact("Luca")
    val gcid = h.scene.addGroup("4F", listOf(marco, luca))
    h.scene.gone(marco)
    h.chats.send(gcid, ProvaMail.newMid(), ChatBody("compiti?")).ok()
    val partial = drain().filterIsInstance<ChatItem.Status>().single()
    assertEquals(ChatDeliveryState.PARTIAL, partial.state)
    fun ChatGroup.goneOf(pid: String) = members.single { it.pid == pid }.gone
    assertFalse("lo stesso giorno non è ancora gone", group(gcid).goneOf(marco))
    h.clock.advanceDays(2)
    h.chats.hello().ok()
    assertFalse("un giorno solo non basta", group(gcid).goneOf(marco))
    h.chats.send(gcid, ProvaMail.newMid(), ChatBody("domani?")).ok()
    drain()
    h.chats.hello().ok()
    assertTrue("visto chiuso in due giorni diversi", group(gcid).goneOf(marco))
    assertFalse(group(gcid).goneOf(luca))
    // F8.132b · Neon B4: a chi è `gone` non si manda più, e l'invio dopo è `sent` (non `partial` per sempre).
    val m3 = ProvaMail.newMid()
    h.chats.send(gcid, m3, ChatBody("ci vediamo")).ok()
    val st3 = drain().filterIsInstance<ChatItem.Status>().last { it.mid == m3 }
    assertEquals(ChatDeliveryState.SENT, st3.state)
    assertEquals("solo Luca conta", 1, st3.to?.total)
    // Marco scrive nel gruppo: la sua casella c'è ancora, non è più `gone`.
    h.scene.incoming(gcid, marco, "sono qui")
    drain()
    h.chats.hello().ok()
    assertFalse("di nuovo vivo", group(gcid).goneOf(marco))
  }

  @Test
  fun `telefono rimasto fuori 31 giorni - gap device_stale col gruppo in cids`() = runBlocking {
    val gcid = h.scene.addGroup("4F", listOf(h.scene.addContact("Marco")))
    drain()
    h.clock.advanceDays(31)
    h.chats.hello().ok()
    val gap = drain().filterIsInstance<ChatItem.Gap>().single { "device_stale" in it.causes }
    assertEquals(listOf(gcid), gap.cids)
  }
}
