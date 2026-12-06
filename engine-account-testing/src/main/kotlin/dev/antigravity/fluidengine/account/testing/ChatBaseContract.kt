package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatAlertOutcome
import dev.antigravity.fluidengine.account.chat.ChatAlertResult
import dev.antigravity.fluidengine.account.chat.ChatBody
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatDeliveryState
import dev.antigravity.fluidengine.account.chat.ChatGrantState
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatMessageBody
import dev.antigravity.fluidengine.account.chat.ChatPushState
import dev.antigravity.fluidengine.account.chat.ChatQuote
import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatRefusal
import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.ChatSettingsChange
import dev.antigravity.fluidengine.account.chat.ChatSignal
import dev.antigravity.fluidengine.account.chat.ChatWire
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Il corredo del contratto, la base** (capacità `chat`): il permesso, il tetto delle risposte, il ritiro, il cambio di
 * coda, l'invio, gli esiti, chi suona, le cancellazioni, i `gap`, gli sconosciuti (P1–P11 di § 8.1) e gli scenari «A» di
 * § 8.2 che toccano la base. Il codice in testa a ogni prova è quello del catalogo ([ChatScenarios]).
 */
abstract class ChatBaseContract : ChatContractTest() {
  override val capability = AccountChatCapabilities.CHAT

  private fun messages(items: List<ChatItem>) = items.filterIsInstance<ChatItem.Message>()
  private fun statuses(items: List<ChatItem>) = items.filterIsInstance<ChatItem.Status>()

  // ── P1 · Il permesso ─────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B01 una risposta col g di prima si butta`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    val gate = ChatGate()
    scene.fault(ChatWire.PULL, FaultPoint.AFTER_EXIT, FaultAction.Hold(gate))
    coroutineScope {
      val pending = async(Dispatchers.IO) { chats.pull() }
      assertTrue(gate.awaitEntered())
      scene.revoke()
      scene.grant()
      chats.hello().ok()
      gate.open()
      assertEquals(ChatResult.StaleReply, pending.await())
    }
    // Col g nuovo la stessa voce arriva: la risposta buttata non era stata confermata.
    assertEquals(1, messages(drain()).size)
  }

  @Test
  fun `B02 revoca prima del punto d'uscita - nessuna voce esce`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    scene.fault(ChatWire.PULL, FaultPoint.BEFORE_EXIT, FaultAction.Revoke)
    assertEquals(ChatRefusal.STALE_GRANT, chats.pull().refusal())
    assertFalse("dopo un no la facciata dimentica il permesso", chats.granted)
    scene.grant()
    chats.hello().ok()
    val page = chats.pull().ok()
    assertEquals("la voce non era uscita: arriva intera, la prima volta", 1, page.items.size)
  }

  @Test
  fun `B03 revoca dopo il punto d'uscita - la risposta vale, il saluto dopo chiude`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    scene.fault(ChatWire.PULL, FaultPoint.AFTER_EXIT, FaultAction.Revoke)
    assertEquals(1, chats.pull().ok().items.size)
    val hello = chats.hello().ok()
    assertFalse(hello.granted)
    assertEquals(ChatGrantState.DENIED, hello.grant.state)
  }

  @Test
  fun `B04 cambio di account con un invio in volo - stale_grant e niente sotto il nuovo account`() = scenario {
    ready()
    val (_, cid) = contact()
    val m = mid()
    scene.fault(ChatWire.SEND, FaultPoint.BEFORE_EXIT, FaultAction.SwitchAccount("acc-bruno"))
    assertEquals(ChatRefusal.STALE_GRANT, chats.send(cid, m, ChatBody("ciao")).refusal())
    assertTrue(scene.deliveries(m).isEmpty())
    val hello = chats.hello().ok()
    assertEquals(ChatGrantState.NOT_ASKED, hello.grant.state)
  }

  @Test
  fun `B05 senza saluto la facciata non chiama lo Store`() = scenario {
    scene.signIn()
    scene.grant()
    val before = scene.calls.count { it.startsWith("chat.") }
    assertEquals(ChatRefusal.STALE_GRANT, chats.pull().refusal())
    assertEquals(before, scene.calls.count { it.startsWith("chat.") })
  }

  // ── P2 · Il tetto delle risposte ─────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B06 pagine sotto il tetto con caratteri non latini, nessuna voce saltata`() = scenario {
    ready()
    val (pid, cid) = contact()
    repeat(40) { scene.incoming(cid, pid, "漢字".repeat(4_000)) }
    var pages = 0
    val seen = ArrayList<ChatItem>()
    while (true) {
      val page = chats.pull().ok()
      if (page.items.isEmpty()) break
      pages++
      seen += page.items
      chats.ack(page.queue, page.lastSeq!!).ok()
      if (!page.more) break
    }
    assertEquals(40, messages(seen).size)
    assertTrue("più pagine, ognuna sotto il tetto: $pages", pages >= 3)
    assertEquals((1L..40L).toList(), seen.map { it.seq })
  }

  @Test
  fun `B07 una voce fuori misura diventa un gap con oversize`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ü".repeat(70_000))
    scene.incoming(cid, pid, "dopo")
    val items = drain()
    val gap = items.filterIsInstance<ChatItem.Gap>().single()
    assertEquals(listOf("oversize"), gap.causes)
    assertEquals(1, gap.lost)
    assertEquals("dopo", (messages(items).single().body as ChatMessageBody.Text).text)
  }

  @Test
  fun `B08 una rubrica grande va a pagine, nessuna sopra il tetto`() = scenario {
    ready()
    val pids = (1..500).map { scene.addContact("Persona numero $it con un nome lungo") }
    if (AccountChatCapabilities.GROUPS in h.capabilities) repeat(10) { scene.addGroup("Gruppo $it", pids.take(100)) }
    var after: String? = null
    var pages = 0
    var people = 0
    var groups = 0
    do {
      val page = chats.contacts(after = after).ok()
      pages++
      people += page.people.size
      groups += page.groups.size
      after = page.after
    } while (after != null)
    assertEquals(500, people)
    if (AccountChatCapabilities.GROUPS in h.capabilities) assertEquals(10, groups)
    assertTrue(pages >= 2)
    val version = chats.contacts().ok().version
    assertTrue(chats.contacts(since = version).ok().notModified)
  }

  @Test
  fun `B09 una chiamata grande alla volta, e due chiamate insieme`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    val gate = ChatGate()
    scene.fault(ChatWire.PULL, FaultPoint.ENTRY, FaultAction.Hold(gate))
    coroutineScope {
      val pull = async(Dispatchers.IO) { chats.pull() }
      assertTrue(gate.awaitEntered())
      val contacts = async(Dispatchers.IO) { chats.contacts() }
      // Un invio dallo schermo passa mentre il ritiro in sottofondo è fermo.
      assertEquals(ChatDeliveryState.QUEUED, chats.send(cid, mid(), ChatBody("intanto")).ok().state)
      Thread.sleep(150)
      assertFalse("la rubrica aspetta il ritiro", scene.calls.contains(ChatWire.CONTACTS))
      gate.open()
      assertEquals(1, messages(pull.await().ok().items).size)
      contacts.await().ok()
    }
  }

  @Test
  fun `B10 una risposta troppo grande e' un esito incerto, non uno Store assente`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    assertEquals(ProvaMail.Zone.OPEN, mail.start())
    scene.fault(ChatWire.PULL, FaultPoint.AFTER_EXIT, FaultAction.TooLarge, times = 20)
    val before = scene.calls.count { it == ChatWire.PULL }
    assertEquals(ChatResult.Uncertain, chats.pull())
    assertEquals("una chiamata e quattro ripetizioni", 5, scene.calls.count { it == ChatWire.PULL } - before)
    assertEquals(ProvaMail.Zone.OPEN, mail.zone)
  }

  // ── P3 · Il ritiro ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B11 pull ridà le stesse voci finché non confermi, ack si ferma al consegnato`() = scenario {
    ready()
    val (pid, cid) = contact()
    repeat(3) { scene.incoming(cid, pid, "messaggio $it") }
    val first = chats.pull(max = 2).ok()
    assertEquals(listOf(1L, 2L), first.items.map { it.seq })
    assertEquals(listOf(1L, 2L), chats.pull(max = 2).ok().items.map { it.seq })
    assertEquals("un numero più alto si ferma al consegnato", 1, chats.ack(first.queue, 99).ok().left)
    assertEquals("uno più basso non fa niente", 1, chats.ack(first.queue, 1).ok().left)
    assertEquals(listOf(3L), chats.pull().ok().items.map { it.seq })
  }

  @Test
  fun `B12 una conferma con la coda di prima - stale_queue, e nessuna voce tolta`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "prima")
    val old = chats.pull().ok()
    scene.resetQueue()
    scene.incoming(cid, pid, "dopo")
    assertEquals(ChatRefusal.STALE_QUEUE, chats.ack(old.queue, old.lastSeq!!).refusal())
    val page = chats.pull().ok()
    assertNotEquals(old.queue, page.queue)
    assertEquals(1, page.items.size)
  }

  @Test
  fun `B13 Store ucciso fra ritiro e conferma - le stesse voci, nessun doppione in Mail`() = scenario {
    val disk = ProvaMail.Disk()
    val mail = h.mail(disk = disk)
    scene.signIn()
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    val page = chats.pull().ok()
    scene.restartStore()
    assertEquals(page.items.map { it.seq }, chats.pull().ok().items.map { it.seq })
    mail.sync()
    mail.sync()
    assertEquals(1, mail.archive!!.messages.size)
    assertEquals(0, scene.pending)
  }

  // ── P4 · Il cambio di coda ───────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B14 la coda cambia nome - da capo, una riga, rinvio con lo stesso mid solo sotto i 7 giorni`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    mail.sync()
    val (pid, cid) = contact()
    scene.serverDown(true)
    val old = mail.send(cid, "vecchio")
    h.clock.advanceDays(8)
    val recent = mail.send(cid, "recente")
    scene.resetQueue()
    scene.serverDown(false)
    mail.sync()
    assertEquals(ProvaMail.NOT_SENT, old.state)
    assertTrue(mail.disk.warnings.isNotEmpty())
    mail.sync()
    assertEquals(ChatDeliveryState.SENT.wire, recent.state)
    assertEquals(mapOf(pid to 1), scene.deliveries(recent.mid))
  }

  @Test
  fun `B15 si perde solo l'archivio della coda - coda nuova, nessun gap inventato`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "perso")
    val before = chats.hello().ok().queue!!.id
    scene.resetQueue()
    val after = chats.hello().ok().queue!!.id
    assertNotEquals(before, after)
    assertTrue("lo Store ripartito non sa cosa aveva: niente gap", chats.pull().ok().items.isEmpty())
  }

  @Test
  fun `B16 si perde solo lo stato - stessa coda, nessun doppione`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "uno")
    val q = chats.hello().ok().queue!!.id
    scene.losePeopleState()
    scene.incoming(cid, pid, "due")
    val items = drain()
    assertEquals(q, chats.hello().ok().queue!!.id)
    assertEquals(listOf("uno", "due"), messages(items).map { (it.body as ChatMessageBody.Text).text })
  }

  // ── P5 · L'invio ─────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B17 stesso mid stesso contenuto, contenuto diverso, campo sconosciuto`() = scenario {
    ready()
    val (pid, cid) = contact()
    val m = mid()
    assertEquals(ChatDeliveryState.QUEUED, chats.send(cid, m, ChatBody("ciao")).ok().state)
    assertTrue(chats.send(cid, m, ChatBody("ciao")).ok().state in setOf(ChatDeliveryState.QUEUED, ChatDeliveryState.SENT))
    assertEquals(ChatRefusal.MID_REUSED, chats.send(cid, m, ChatBody("altro")).refusal())
    assertEquals(mapOf(pid to 1), scene.deliveries(m))
    val unknown = mid()
    val r = chats.raw(ChatWire.SEND, buildJsonObject {
      put("cid", cid)
      put("mid", unknown)
      putJsonObject("body") { put("text", "ciao"); put("colore", "rosso") }
    })
    assertEquals(ChatRefusal.UNSUPPORTED, r.refusal())
    assertTrue(scene.deliveries(unknown).isEmpty())
  }

  @Test
  fun `B18 limiti e forma di Mail - too_large, bad_request, from me, conversazione sconosciuta`() = scenario {
    ready()
    val (pid, cid) = contact()
    assertEquals(ChatRefusal.TOO_LARGE, chats.send(cid, mid(), ChatBody("a".repeat(8_001))).refusal())
    assertEquals(ChatRefusal.BAD_REQUEST, chats.send(cid, mid(), ChatBody("re", ChatQuote(mid(), "un-pid-che-non-c-e"))).refusal())
    val reply = mid()
    val quoted = mid()
    val withoutAuthor = chats.raw(ChatWire.SEND, buildJsonObject {
      put("cid", cid)
      put("mid", reply)
      putJsonObject("body") {
        put("text", "x")
        putJsonObject("re") { put("mid", quoted) }
      }
    })
    assertEquals(ChatRefusal.BAD_REQUEST, withoutAuthor.refusal())
    assertTrue(scene.deliveries(reply).isEmpty())
    chats.send(cid, reply, ChatBody("x", ChatQuote(quoted, pid))).ok()
    chats.send(cid, mid(), ChatBody("re mio", ChatQuote(mid(), ChatRef.ME))).ok()
    chats.send(cid, mid(), ChatBody("re suo", ChatQuote(mid(), pid))).ok()
    assertEquals(ChatRefusal.BAD_REQUEST, chats.send(cid, "corto", ChatBody("x")).refusal())
    assertEquals(ChatRefusal.UNKNOWN_CONVERSATION, chats.send("conversazione-che-non-c-e", mid(), ChatBody("x")).refusal())
  }

  @Test
  fun `B19 Store ucciso durante un invio - il messaggio arriva una volta sola`() = scenario {
    ready()
    val (pid, cid) = contact()
    for (point in listOf(FaultPoint.SEND_PREPARED, FaultPoint.SEND_OUTBOX, FaultPoint.AFTER_EXIT)) {
      val m = mid()
      scene.fault(ChatWire.SEND, point, FaultAction.Crash)
      assertNotNull(chats.send(cid, m, ChatBody("caduto in $point")).valueOrNullSafe())
      drain()
      assertEquals("$point", mapOf(pid to 1), scene.deliveries(m))
    }
  }

  @Test
  fun `B20 risposta persa dopo l'azione - send e ack si ripetono senza doppioni`() = scenario {
    ready()
    val (pid, cid) = contact()
    val m = mid()
    scene.fault(ChatWire.SEND, FaultPoint.AFTER_EXIT, FaultAction.LoseReply)
    chats.send(cid, m, ChatBody("ciao")).ok()
    drain()
    assertEquals(mapOf(pid to 1), scene.deliveries(m))
    scene.incoming(cid, pid, "uno")
    scene.incoming(cid, pid, "due")
    val page = chats.pull().ok()
    scene.fault(ChatWire.ACK, FaultPoint.AFTER_EXIT, FaultAction.Unavailable)
    chats.ack(page.queue, page.lastSeq!!).ok()
    assertTrue("niente voci saltate né doppie", chats.pull().ok().items.isEmpty())
  }

  @Test
  fun `B21 Store ucciso dopo in coda con le buste perse - failed lost, poi Riprova`() = scenario {
    ready()
    val (pid, cid) = contact()
    val m = mid()
    scene.serverDown(true)
    chats.send(cid, m, ChatBody("perso")).ok()
    scene.loseOutbox()
    val failed = statuses(drain()).last { it.mid == m }
    assertEquals(ChatDeliveryState.FAILED, failed.state)
    assertEquals("lost", failed.reason)
    scene.serverDown(false)
    assertEquals(ChatDeliveryState.QUEUED, chats.send(cid, m, ChatBody("perso")).ok().state)
    assertEquals(ChatDeliveryState.SENT, statuses(drain()).last { it.mid == m }.state)
    assertEquals(mapOf(pid to 1), scene.deliveries(m))
  }

  @Test
  fun `B22 chat_send non aspetta la rete - queued subito, waiting offline, poi sent`() = scenario {
    ready()
    val (pid, cid) = contact()
    val m = mid()
    scene.serverDown(true)
    assertEquals(ChatDeliveryState.QUEUED, chats.send(cid, m, ChatBody("ciao")).ok().state)
    val waiting = statuses(drain()).single { it.mid == m }
    assertEquals(ChatDeliveryState.WAITING, waiting.state)
    assertEquals("offline", waiting.reason)
    scene.serverDown(false)
    assertEquals(ChatDeliveryState.SENT, statuses(drain()).single { it.mid == m }.state)
    assertEquals(mapOf(pid to 1), scene.deliveries(m))
  }

  // ── P6 · Gli esiti ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B23 tetto del giorno - waiting con until, poi parte una volta`() = scenario {
    ready()
    val (pid, cid) = contact()
    val until = h.clock.now + 10 * 3_600_000L
    scene.dailyLimit(until)
    val m = mid()
    chats.send(cid, m, ChatBody("tardi")).ok()
    val waiting = statuses(drain()).single()
    assertEquals(ChatDeliveryState.WAITING, waiting.state)
    assertEquals("daily_limit", waiting.reason)
    assertEquals(until, waiting.until)
    h.clock.advanceHours(10)
    assertEquals(ChatDeliveryState.SENT, statuses(drain()).single().state)
    assertEquals(mapOf(pid to 1), scene.deliveries(m))
  }

  @Test
  fun `B24 casella piena - waiting, dopo 7 giorni failed expired, Riprova`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.mailboxFull(pid, true)
    val m = mid()
    chats.send(cid, m, ChatBody("ciao")).ok()
    assertEquals("recipient_full", statuses(drain()).single().reason)
    h.clock.advanceDays(7)
    val failed = statuses(drain()).single()
    assertEquals(ChatDeliveryState.FAILED, failed.state)
    assertEquals("expired", failed.reason)
    scene.mailboxFull(pid, false)
    chats.send(cid, m, ChatBody("ciao")).ok()
    assertEquals(ChatDeliveryState.SENT, statuses(drain()).single().state)
    assertEquals(mapOf(pid to 1), scene.deliveries(m))
  }

  @Test
  fun `B25 mai indietro da un esito finale`() = scenario {
    ready()
    val (_, cid) = contact()
    val m = mid()
    chats.send(cid, m, ChatBody("ciao")).ok()
    assertEquals(ChatDeliveryState.SENT, statuses(drain()).single().state)
    assertEquals(ChatDeliveryState.SENT, chats.send(cid, m, ChatBody("ciao")).ok().state)
    scene.serverDown(true)
    h.clock.advanceDays(8)
    assertTrue(statuses(drain()).isEmpty())
  }

  @Test
  fun `B26 gruppo con consegne fallite - partial 28 di 30, Riprova non tocca le prese`() = scenario {
    ready()
    val members = (1..30).map { scene.addContact("Compagno $it") }
    val gcid = scene.addGroup("4F", members)
    scene.gone(members[0])
    scene.gone(members[1])
    val m = mid()
    chats.send(gcid, m, ChatBody("compiti?")).ok()
    val partial = statuses(drain()).single()
    assertEquals(ChatDeliveryState.PARTIAL, partial.state)
    assertEquals(30, partial.to!!.total)
    assertEquals(28, partial.to!!.accepted)
    assertEquals(2, partial.to!!.failed)
    assertEquals("gone", partial.reason)
    chats.send(gcid, m, ChatBody("compiti?")).ok()
    drain()
    val got = scene.deliveries(m)
    assertEquals(28, got.size)
    assertTrue(got.values.all { it == 1 })
  }

  @Test
  fun `B27 un destinatario tolto mentre aspetta esce dai numeri`() = scenario {
    ready()
    val members = (1..3).map { scene.addContact("Compagno $it") }
    val gcid = scene.addGroup("Tre", members)
    scene.mailboxFull(members[2], true)
    val m = mid()
    chats.send(gcid, m, ChatBody("ciao")).ok()
    assertEquals(ChatDeliveryState.WAITING, statuses(drain()).single().state)
    scene.removeMember(gcid, members[2])
    val sent = statuses(drain()).single()
    assertEquals(ChatDeliveryState.SENT, sent.state)
    assertEquals(2, sent.to!!.total)
    assertEquals(0, sent.to!!.waiting)
  }

  // ── P7 · Chi suona ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B28 Mail in tempo - ring true, nessuna riserva`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    chats.settings(ChatSettingsChange(mailAlerts = true)).ok()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    h.clock.advanceSeconds(3)
    mail.sync()
    assertEquals(true, mail.disk.notifications.single().sound)
    h.clock.advanceSeconds(30)
    assertTrue(scene.fallbackLog.isEmpty())
  }

  @Test
  fun `B29 Mail in ritardo - la riserva suona, poi ring false e la riserva sparisce`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    chats.settings(ChatSettingsChange(mailAlerts = true)).ok()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    h.clock.advanceSeconds(8)
    assertEquals(listOf(true), scene.fallbackLog.map { it.sound })
    assertTrue(scene.fallbackVisible)
    mail.sync()
    assertEquals(false, mail.disk.notifications.single().sound)
    assertFalse(scene.fallbackVisible)
  }

  @Test
  fun `B30 la riserva segue Mail - mai detto in silenzio, spento niente, Store senza permesso niente`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "mai detto")
    h.clock.advanceSeconds(8)
    assertEquals(listOf(false), scene.fallbackLog.map { it.sound })
    drain()
    chats.settings(ChatSettingsChange(mailAlerts = false)).ok()
    scene.incoming(cid, pid, "spento")
    h.clock.advanceSeconds(8)
    assertEquals(1, scene.fallbackLog.size)
    drain()
    chats.settings(ChatSettingsChange(mailAlerts = true, quiet = setOf(cid))).ok()
    scene.incoming(cid, pid, "silenziata")
    h.clock.advanceSeconds(8)
    assertEquals(1, scene.fallbackLog.size)
    assertFalse("una conversazione silenziata non merita notifica", drain().single().notify)
    chats.settings(ChatSettingsChange(quiet = emptySet())).ok()
    scene.storeAlerts(false)
    assertEquals(false, chats.hello().ok().storeAlerts)
    scene.incoming(cid, pid, "Store senza permesso")
    h.clock.advanceSeconds(8)
    assertEquals(1, scene.fallbackLog.size)
  }

  @Test
  fun `B31 Mail cade fra conferma e notifica - riserva in silenzio, al riavvio Mail mostra`() = scenario {
    val disk = ProvaMail.Disk()
    val mail = h.mail(disk = disk)
    scene.signIn()
    scene.grant()
    mail.start()
    chats.settings(ChatSettingsChange(mailAlerts = true)).ok()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    mail.killAfterAck = true
    runCatching { mail.sync() }.exceptionOrNull().let { assertTrue(it is ProvaMail.Killed) }
    h.clock.advanceSeconds(8)
    assertEquals("la riserva esce in silenzio", listOf(false), scene.fallbackLog.map { it.sound })
    val again = h.mail(h.restartMail(), disk)
    again.start()
    again.sync()
    val n = disk.notifications.single()
    assertTrue(n.shown)
    assertEquals("il telefono suona una volta: Mail", true, n.sound)
    assertFalse(scene.fallbackVisible)
  }

  @Test
  fun `B32 pagina mista - due esiti diversi, nessuna riserva`() = scenario {
    ready()
    val (p1, c1) = contact("Marco")
    val (p2, c2) = contact("Luca")
    scene.incoming(c1, p1, "a schermo")
    scene.incoming(c2, p2, "da notificare")
    val page = chats.pull().ok()
    val ack = chats.ack(page.queue, page.lastSeq!!).ok()
    assertEquals(listOf(true, true), ack.alerts.map { it.ring })
    chats.alert(page.queue, listOf(ChatAlertResult(1, ChatAlertOutcome.MUTED), ChatAlertResult(2, ChatAlertOutcome.SHOWN))).ok()
    h.clock.advanceSeconds(20)
    assertTrue(scene.fallbackLog.isEmpty())
    assertEquals("ripetuto, ridà gli stessi valori", 0, chats.ack(page.queue, page.lastSeq!!).ok().alerts.count { !it.ring })
  }

  @Test
  fun `B33 la riserva resta finché tutto ciò che copre è sistemato`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "primo")
    h.clock.advanceSeconds(8)
    scene.incoming(cid, pid, "secondo")
    h.clock.advanceSeconds(8)
    assertTrue(scene.fallbackVisible)
    val first = chats.pull(max = 1).ok()
    chats.ack(first.queue, first.lastSeq!!).ok()
    chats.alert(first.queue, listOf(ChatAlertResult(first.lastSeq!!, ChatAlertOutcome.SHOWN))).ok()
    assertTrue("il secondo non è ancora di Mail", scene.fallbackVisible)
    val second = chats.pull().ok()
    chats.ack(second.queue, second.lastSeq!!).ok()
    chats.alert(second.queue, listOf(ChatAlertResult(second.lastSeq!!, ChatAlertOutcome.SHOWN))).ok()
    assertFalse(scene.fallbackVisible)
  }

  @Test
  fun `B34 chi ha detto no - un avviso al giorno, senza riserva`() = scenario {
    scene.signIn()
    scene.deny()
    val (pid, cid) = contact()
    repeat(10) { scene.incoming(cid, pid, "messaggio $it") }
    h.clock.advanceSeconds(10)
    assertEquals(1, scene.dailyNotices)
    assertTrue(scene.fallbackLog.isEmpty())
    h.clock.advanceHours(24)
    scene.incoming(cid, pid, "domani")
    h.clock.advanceSeconds(10)
    assertEquals(2, scene.dailyNotices)
  }

  // ── P8 · Le cancellazioni ────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B35 uscita da remoto - ordini sempre nel saluto, Mail cancella e conferma, rifatto non fa danni`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    mail.sync()
    scene.remoteWipe()
    val hello = chats.hello().ok()
    assertFalse(hello.signedIn)
    assertEquals(1, hello.wipes.size)
    mail.refresh()
    assertTrue(mail.disk.archives.isEmpty())
    assertEquals(listOf("acc-ada"), mail.disk.wiped)
    assertTrue(scene.wipeOrders.isEmpty())
    mail.refresh()
    assertEquals(ChatResult.Ok(Unit), chats.wipeDone("ordine-gia-confermato"))
  }

  @Test
  fun `B36 uscita da remoto con l'avviso perso e subito un altro account - si cancella prima di aprire`() = scenario {
    val disk = ProvaMail.Disk()
    val mail = h.mail(disk = disk)
    scene.signIn()
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "di Ada")
    mail.sync()
    scene.notices(NoticeMode.DROP)
    scene.remoteWipe()
    scene.signIn("acc-bruno", "Bruno")
    scene.grant()
    val again = h.mail(h.restartMail(), disk)
    assertEquals(ProvaMail.Zone.OPEN, again.start())
    assertEquals(listOf("acc-bruno"), disk.archives.values.map { it.account })
    assertTrue(again.archive!!.messages.isEmpty())
  }

  @Test
  fun `B37 due ordini di fila per due account - tutti e due eseguiti`() = scenario {
    val disk = ProvaMail.Disk()
    val mail = h.mail(disk = disk)
    scene.signIn("acc-ada", "Ada")
    scene.grant()
    mail.start()
    scene.remoteWipe()
    scene.signIn("acc-bruno", "Bruno")
    scene.grant()
    mail.start()
    scene.remoteWipe()
    mail.start()
    assertEquals(setOf("acc-ada", "acc-bruno"), disk.wiped.toSet())
    assertTrue(scene.wipeOrders.isEmpty())
  }

  @Test
  fun `B38 pulizia interrotta - l'ordine resta e si rifà, conferma solo alla fine`() = scenario {
    val disk = ProvaMail.Disk()
    val mail = h.mail(disk = disk)
    scene.signIn()
    scene.grant()
    mail.start()
    scene.remoteWipe()
    mail.killMidWipe = true
    assertTrue(runCatching { mail.refresh() }.exceptionOrNull() is ProvaMail.Killed)
    assertEquals(1, scene.wipeOrders.size)
    h.mail(h.restartMail(), disk).start()
    assertTrue(scene.wipeOrders.isEmpty())
  }

  @Test
  fun `B39 avvio nuovo con lo Store che non risponde - archivio chiuso, sola lettura solo nello stesso avvio`() = scenario {
    val disk = ProvaMail.Disk()
    scene.signIn()
    scene.grant()
    scene.storeSilent(true)
    assertEquals(ProvaMail.Zone.CLOSED, h.mail(disk = disk).start())
    scene.storeSilent(false)
    val mail = h.mail(disk = disk)
    assertEquals(ProvaMail.Zone.OPEN, mail.start())
    scene.storeSilent(true)
    assertEquals(ProvaMail.Zone.READ_ONLY, mail.refresh())
    assertEquals("Pampa Store non risponde. Riprovo…", mail.line)
  }

  // ── P9 · I gap ───────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B40 Mail chiusa più di 30 giorni - gap expired con quante, il resto arriva`() = scenario {
    ready()
    val (pid, cid) = contact()
    repeat(3) { scene.incoming(cid, pid, "vecchio $it") }
    h.clock.advanceDays(31)
    scene.incoming(cid, pid, "nuovo")
    val items = drain()
    val gap = items.filterIsInstance<ChatItem.Gap>().single()
    assertEquals(listOf("expired"), gap.causes)
    assertEquals(3, gap.lost)
    assertEquals(1L, gap.fromSeq)
    assertEquals(3L, gap.toSeq)
    assertEquals(listOf(cid), gap.cids)
    assertEquals("nuovo", (messages(items).single().body as ChatMessageBody.Text).text)
  }

  @Test
  fun `B41 coda che trabocca - gap overflow col posto riservato, seq mai riusati`() = scenario {
    ready()
    scene.queueCap(5)
    val (pid, cid) = contact()
    repeat(8) { scene.incoming(cid, pid, "m$it") }
    val items = drain()
    val gap = items.filterIsInstance<ChatItem.Gap>().single()
    assertEquals(listOf("overflow"), gap.causes)
    assertEquals(3, gap.lost)
    assertEquals(listOf(4L, 5L, 6L, 8L, 9L), messages(items).map { it.seq })
    assertEquals("il gap ha un seq suo, mai riusato", 7L, gap.seq)
    assertEquals(items.size, items.map { it.seq }.distinct().size)
  }

  @Test
  fun `B42 due gap sovrapposti con cause diverse - una riga sola`() = scenario {
    ready()
    val (_, cid) = contact()
    val t = h.clock.now
    scene.gap("no_key", listOf(cid), from = t - 5_000, to = t)
    scene.gap("too_new", listOf(cid), from = t - 2_000, to = t + 1_000)
    val gap = drain().filterIsInstance<ChatItem.Gap>().single()
    assertEquals(setOf("no_key", "too_new"), gap.causes.toSet())
    assertNull("lo Store non sa quante: nessun numero inventato", gap.lost)
  }

  @Test
  fun `B43 un gap su una pagina già letta - Mail segna solo ciò che non ha`() = scenario {
    val disk = ProvaMail.Disk()
    val mail = h.mail(disk = disk)
    scene.signIn()
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    repeat(4) { scene.incoming(cid, pid, "m$it") }
    mail.killAfterArchive = true
    assertTrue(runCatching { mail.sync() }.exceptionOrNull() is ProvaMail.Killed)
    val had = disk.archives.values.single().seq
    h.clock.advanceDays(31)
    val again = h.mail(h.restartMail(), disk)
    again.start()
    again.sync()
    val gap = again.archive!!.gaps.single()
    assertTrue("tutto il tratto perso era già nell'archivio", gap.toSeq!! <= had)
    assertEquals(4, again.archive!!.messages.size)
  }

  // ── P10 · Gli sconosciuti ────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B44 voci sconosciute - messe da parte e confermate, la coda non si ferma`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    h.expectFutureKind("nuova-cosa")
    scene.inventedItem("nuova-cosa")
    scene.unknownEnvelope(cid)
    scene.incoming(cid, pid, "dopo")
    mail.sync()
    assertEquals(2, mail.archive!!.asides.size)
    assertEquals(1, mail.archive!!.messages.size)
    assertEquals(0, scene.pending)
  }

  // ── Lo Store e l'account ─────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B45 Store assente - zona chiusa, nessuna chiamata`() = scenario {
    scene.storeInstalled(false)
    val mail = h.mail()
    assertEquals(ProvaMail.Zone.CLOSED, mail.start())
    assertEquals("La Chat si usa con Pampa Store.", mail.line)
    assertEquals(ChatResult.StoreAbsent, chats.hello())
    assertTrue(scene.calls.none { it.startsWith("chat.") })
  }

  @Test
  fun `B46 Store con un'altra firma - Store assente, mai incerto`() = scenario {
    ready()
    scene.storeForeign(true)
    assertEquals(ChatResult.StoreAbsent, chats.hello())
    assertFalse(chats.granted)
  }

  @Test
  fun `B47 Store vecchio - senza chat la funzione manca, senza chat_files manca solo quella`() = scenario {
    scene.signIn()
    scene.grant()
    scene.capabilities(setOf("state", "token", "appKey", "people", "share"))
    assertEquals(ChatResult.FeatureAbsent, chats.hello())
    val mail = h.mail()
    assertEquals(ProvaMail.Zone.CLOSED, mail.start())
    scene.capabilities(FakeChatStore.ALL_CAPABILITIES - AccountChatCapabilities.FILES)
    chats.hello().ok()
    assertTrue(chats.has(AccountChatCapabilities.CHAT))
    assertFalse(chats.has(AccountChatCapabilities.FILES))
    assertEquals(ChatResult.FeatureAbsent, chats.fileStatus(emptyList()))
  }

  @Test
  fun `B48 metodo sconosciuto nelle due forme - funzione assente, mai guasto, mai un no`() = scenario {
    ready()
    scene.unknownMethodForm(old = true)
    assertEquals(ChatResult.FeatureAbsent, chats.raw("chat.cosa-nuova", buildJsonObject {}))
    scene.unknownMethodForm(old = false)
    assertEquals(ChatResult.FeatureAbsent, chats.raw("chat.cosa-nuova", buildJsonObject {}))
    assertTrue(chats.granted)
  }

  @Test
  fun `B49 chiamata fallita senza risposta - si ripete con pause crescenti, poi incerto`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    scene.storeSilent(true)
    val before = scene.calls.count { it == ChatWire.PULL }
    assertEquals(ChatResult.Uncertain, chats.pull())
    assertEquals(5, scene.calls.count { it == ChatWire.PULL } - before)
    assertEquals(ProvaMail.Zone.READ_ONLY, mail.refresh())
    assertNotEquals("La Chat si usa con Pampa Store.", mail.line)
  }

  @Test
  fun `B50 il sì tolto nello Store - not_granted, zona chiusa, la coda aspetta`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    scene.revoke()
    scene.incoming(cid, pid, "aspetta")
    assertEquals(ChatRefusal.NOT_GRANTED, chats.pull().refusal())
    assertEquals(ProvaMail.Zone.CLOSED, mail.refresh())
    assertEquals(1, scene.pending)
  }

  @Test
  fun `B51 uscita volontaria e rientro - l'archivio resta e riappare`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    mail.sync()
    scene.signOut()
    assertEquals(ProvaMail.Zone.CLOSED, mail.refresh())
    assertEquals(1, mail.disk.archives.size)
    scene.signIn()
    assertEquals("il sì si ritrova, con un g nuovo", ProvaMail.Zone.OPEN, mail.refresh())
    assertEquals(1, mail.archive!!.messages.size)
  }

  @Test
  fun `B52 cambio di account - due archivi mai mischiati, tornando il primo riappare`() = scenario {
    val mail = h.mail()
    scene.signIn("acc-ada", "Ada")
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "per Ada")
    mail.sync()
    scene.switchAccount("acc-bruno", "Bruno")
    assertEquals(ProvaMail.Zone.CLOSED, mail.refresh())
    scene.grant()
    mail.refresh()
    assertEquals("acc-bruno", mail.archive!!.account)
    assertTrue(mail.archive!!.messages.isEmpty())
    scene.switchAccount("acc-ada", "Ada")
    mail.refresh()
    assertEquals(1, mail.archive!!.messages.size)
  }

  @Test
  fun `B53 persona nuova - l'archivio di prima diventa il profilo precedente`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    val persona = mail.lastHello!!.persona
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "prima")
    mail.sync()
    scene.newPersona()
    mail.refresh()
    assertNotEquals(persona, mail.lastHello!!.persona)
    assertTrue(mail.archive!!.messages.isEmpty())
    assertTrue(mail.disk.archives.values.single { it.persona == persona }.previous)
  }

  @Test
  fun `B54 Mail reinstallata - il sì va ridato`() = scenario {
    ready()
    scene.reinstallMail()
    assertEquals(ChatRefusal.NOT_GRANTED, chats.pull().refusal())
    assertEquals(ChatGrantState.NOT_ASKED, chats.hello().ok().grant.state)
  }

  @Test
  fun `B55 telefono mai sbloccato - locked, poi tutto`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.locked(true)
    scene.incoming(cid, pid, "dopo lo sblocco")
    assertEquals(ChatRefusal.LOCKED, chats.pull().refusal())
    scene.locked(false)
    chats.hello().ok()
    assertEquals(1, drain().size)
  }

  @Test
  fun `B56 Mail vecchia e Store nuovo - client_too_old, e il livello comune`() = scenario {
    scene.signIn()
    scene.grant()
    scene.contract(1, 2)
    assertEquals(1..2, chats.hello().ok().contract)
    scene.contract(2, 2)
    assertEquals(ChatRefusal.CLIENT_TOO_OLD, chats.hello().refusal())
    assertEquals(ProvaMail.Zone.CLOSED, h.mail().start())
  }

  @Test
  fun `B57 saluto col sì e senza - limiti, coda, campanello, permesso dello Store`() = scenario {
    scene.signIn()
    val without = chats.hello().ok()
    assertTrue(without.signedIn)
    assertEquals(ChatGrantState.NOT_ASKED, without.grant.state)
    assertNull(without.persona)
    assertNull(without.queue)
    scene.grant()
    scene.push(ChatPushState.DEGRADED, "standby")
    scene.otherDevices(1)
    val hello = chats.hello().ok()
    assertEquals(ChatWire.REPLY_LIMIT_BYTES, hello.limits!!.replyBytes)
    assertEquals(ChatPushState.DEGRADED, hello.push!!.state)
    assertEquals("standby", hello.push!!.why)
    assertEquals(true, hello.storeAlerts)
    assertEquals(1, hello.otherDevices)
    assertNotNull(hello.me)
  }

  // ── Messaggi ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `B58 stesso mid da due autori nello stesso gruppo - due messaggi`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    val marco = scene.addContact("Marco")
    val luca = scene.addContact("Luca")
    val gcid = scene.addGroup("4F", listOf(marco, luca))
    val same = mid()
    scene.incoming(gcid, marco, "di Marco", mid = same)
    scene.incoming(gcid, luca, "di Luca", mid = same)
    mail.sync()
    assertEquals(setOf(ChatRef(gcid, marco, same), ChatRef(gcid, luca, same)), mail.archive!!.messages.keys)
  }

  @Test
  fun `B59 stesso riferimento con un contenuto diverso - resta il primo`() = scenario {
    val mail = h.mail()
    scene.signIn()
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    val same = mid()
    scene.incoming(cid, pid, "primo", mid = same)
    scene.incoming(cid, pid, "secondo", mid = same)
    mail.sync()
    assertEquals("primo", (mail.archive!!.messages.values.single() as ChatMessageBody.Text).text)
    assertEquals(1, mail.archive!!.conflicts.size)
  }

  @Test
  fun `B60 Mail uccisa fra scrittura e conferma - nessun doppione, una notifica`() = scenario {
    val disk = ProvaMail.Disk()
    val mail = h.mail(disk = disk)
    scene.signIn()
    scene.grant()
    mail.start()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "ciao")
    mail.killAfterArchive = true
    assertTrue(runCatching { mail.sync() }.exceptionOrNull() is ProvaMail.Killed)
    val again = h.mail(h.restartMail(), disk)
    again.start()
    again.sync()
    assertEquals(1, again.archive!!.messages.size)
    assertEquals(1, disk.notifications.size)
    assertTrue(disk.notifications.single().shown)
    assertEquals(0, scene.pending)
  }

  @Test
  fun `B61 avvisi doppi, in ritardo o persi - sono suggerimenti`() = scenario {
    ready()
    val (pid, cid) = contact()
    val signals = ArrayList<ChatSignal>()
    coroutineScope {
      val job = launch(start = CoroutineStart.UNDISPATCHED) { chats.signals.collect { synchronized(signals) { signals += it } } }
      scene.notices(NoticeMode.DOUBLE)
      scene.incoming(cid, pid, "doppio")
      repeat(3) { yield() }
      assertEquals(2, synchronized(signals) { signals.count { it == ChatSignal.CHAT } })
      scene.notices(NoticeMode.HELD)
      scene.incoming(cid, pid, "in ritardo")
      repeat(3) { yield() }
      assertEquals(2, synchronized(signals) { signals.count { it == ChatSignal.CHAT } })
      scene.flushNotices()
      repeat(3) { yield() }
      assertEquals(3, synchronized(signals) { signals.count { it == ChatSignal.CHAT } })
      scene.notices(NoticeMode.DROP)
      scene.incoming(cid, pid, "perso")
      job.cancel()
    }
    assertEquals("l'avviso perso non perde il messaggio", 3, messages(drain()).size)
  }

  @Test
  fun `B62 copia ripulita - i miei dagli altri dispositivi e le cose condivise in silenzio`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incomingFromMe(cid, "dal tablet")
    scene.incomingShare(cid, pid, "dev.pampa.notes")
    val items = messages(drain())
    assertEquals(ChatRef.ME, items[0].from)
    assertFalse(items[0].notify)
    val card = items[1].body as ChatMessageBody.Share
    assertEquals("dev.pampa.notes", card.app)
    assertFalse(items[1].notify)
  }

  @Test
  fun `B63 letture - al più 100, spunte solo con le conferme accese`() = scenario {
    ready()
    val (pid, cid) = contact()
    val m = scene.incoming(cid, pid, "letto")
    chats.read(cid, listOf(ChatRef(cid, pid, m))).ok()
    assertEquals(listOf("letta:$cid:$m", "letta-mia:$cid:$m"), scene.receiptsSent)
    chats.settings(ChatSettingsChange(receipts = false)).ok()
    chats.read(cid, listOf(ChatRef(cid, pid, m))).ok()
    assertEquals("letta-mia:$cid:$m", scene.receiptsSent.last())
    assertEquals(3, scene.receiptsSent.size)
    assertEquals(ChatRefusal.BAD_REQUEST, chats.read(cid, (1..101).map { ChatRef(cid, pid, mid()) }).refusal())
  }

  @Test
  fun `B64 aggancio e impostazioni - stato voluto, ripetibile`() = scenario {
    ready()
    val (_, cid) = contact()
    val a = chats.attach(cid).ok()
    assertTrue(a.live)
    assertEquals(60, a.lease)
    scene.serverDown(true)
    assertFalse(chats.attach(cid).ok().live)
    chats.detach().ok()
    val s1 = chats.settings(ChatSettingsChange(typing = false, quiet = setOf(cid), mailAlerts = true)).ok()
    val s2 = chats.settings(ChatSettingsChange(typing = false, quiet = setOf(cid), mailAlerts = true)).ok()
    assertEquals(s1, s2)
    assertEquals(s1, chats.settings().ok())
    assertFalse(s1.typing)
    assertEquals(true, s1.mailAlerts)
  }

  private fun <T> ChatResult<T>.valueOrNullSafe(): T? = (this as? ChatResult.Ok<T>)?.value
}
