package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatBackupIndex
import dev.antigravity.fluidengine.account.chat.ChatBackupPiece
import dev.antigravity.fluidengine.account.chat.ChatBody
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatGroupChange
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatMessageBody
import dev.antigravity.fluidengine.account.chat.ChatRefusal
import dev.antigravity.fluidengine.account.chat.ChatSealedItem
import dev.antigravity.fluidengine.account.chat.ChatSettingsChange
import dev.antigravity.fluidengine.account.chat.ChatWire
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Il corredo del contratto, i gruppi** (capacità `chat.groups`, P13). **PROVVISORIO** (D-75): segue il § 3.8 della v3
 * (il titolare sul telefono), che si riscrive con la fila dei cambiamenti sul server. Mail non costruisce le pagine dei
 * gruppi prima della rilettura; questi scenari si riscrivono con lei.
 */
abstract class ChatGroupsContract : ChatContractTest() {
  override val capability = AccountChatCapabilities.GROUPS

  private fun groupEvents(items: List<ChatItem>) = items.filterIsInstance<ChatItem.Group>()

  @Test
  fun `G01 eventi in ordine di rev, uno stato vecchio si ignora`() = scenario {
    ready()
    val members = listOf(scene.addContact("Marco"), scene.addContact("Luca"))
    val gcid = scene.addGroup("4F", members)
    scene.groupEvent(gcid, "renamed", rev = 5, name = "4F · gita")
    scene.groupEvent(gcid, "renamed", rev = 3, name = "nome vecchio")
    val events = groupEvents(drain())
    assertEquals(listOf(5L), events.map { it.rev })
    assertEquals("4F · gita", chats.contacts().ok().groups.single().name)
  }

  @Test
  fun `G02 una proposta con il suo esito - proposta, poi fatta o rifiutata`() = scenario {
    ready()
    val members = listOf(scene.addContact("Marco"), scene.addContact("Luca"))
    val gcid = scene.addGroup("4F", members, holderIsMe = false)
    val op = mid()
    assertEquals(ChatGroupChange.PROPOSED, chats.groupRename(gcid, op, "Nuovo nome").ok())
    scene.holderDecides(gcid, op, accept = true)
    val op2 = mid()
    chats.groupRename(gcid, op2, "Rifiutato").ok()
    scene.holderDecides(gcid, op2, accept = false)
    val events = groupEvents(drain())
    assertEquals(listOf("proposed", "renamed", "proposed", "refused"), events.map { it.event })
    val revs = events.map { it.rev!! }
    assertEquals("in ordine di rev", revs.sorted(), revs)
    assertEquals(ChatRefusal.BAD_REQUEST, chats.groupAdmin(gcid, mid(), members[1], true).refusal())
  }

  @Test
  fun `G03 dopo removed più niente da quel gruppo`() = scenario {
    ready()
    val marco = scene.addContact("Marco")
    val gcid = scene.addGroup("4F", listOf(marco), holderIsMe = false)
    scene.removedFromGroup(gcid)
    scene.incoming(gcid, marco, "non lo vedi")
    val items = drain()
    assertEquals("removed", groupEvents(items).single().event)
    assertTrue(items.filterIsInstance<ChatItem.Message>().isEmpty())
    assertEquals(ChatRefusal.UNKNOWN_CONVERSATION, chats.send(gcid, mid(), ChatBody("ciao")).refusal())
  }

  @Test
  fun `G04 gestione ferma - paused, e i gesti restano proposte`() = scenario {
    ready()
    val gcid = scene.addGroup("4F", listOf(scene.addContact("Marco")))
    scene.groupPaused(gcid, true)
    assertFalse(chats.contacts().ok().groups.single().managing)
    assertEquals(ChatGroupChange.PROPOSED, chats.groupRename(gcid, mid(), "Aspetta").ok())
    assertTrue(groupEvents(drain()).map { it.event }.containsAll(listOf("paused", "proposed")))
  }

  @Test
  fun `G05 un gesto ripetuto sul suo op non si fa due volte`() = scenario {
    ready()
    val op = mid()
    val cid = chats.groupCreate(op, "Nuovo").ok()
    assertEquals(cid, chats.groupCreate(op, "Nuovo").ok())
    val rename = mid()
    chats.groupRename(cid, rename, "Rinominato").ok()
    chats.groupRename(cid, rename, "Rinominato").ok()
    assertEquals(listOf("created", "renamed"), groupEvents(drain()).map { it.event })
  }

  @Test
  fun `G06 chi chiede di entrare, a pagine, e l'ammissione`() = scenario {
    ready()
    val gcid = scene.addGroup("4F", listOf(scene.addContact("Marco")))
    val ids = (1..60).map { scene.joinRequest(gcid, "Ragazzo $it") }
    val first = chats.groupPending(gcid).ok()
    assertNotNull(first.after)
    val second = chats.groupPending(gcid, first.after).ok()
    assertEquals(60, first.joins.size + second.joins.size)
    assertEquals(ChatGroupChange.DONE, chats.groupApprove(gcid, mid(), ids.take(1)).ok())
    assertEquals("joined", groupEvents(drain()).last().event)
  }

  @Test
  fun `G07 inviti, QR e uscita`() = scenario {
    ready()
    val marco = scene.addContact("Marco")
    val gcid = scene.addGroup("4F", listOf(marco))
    assertEquals(ChatRefusal.BAD_REQUEST, chats.groupInvite(gcid, listOf("non-e-un-contatto")).refusal())
    chats.groupInvite(gcid, listOf(marco)).ok()
    assertFalse(chats.groupQr(gcid).ok().contains("PMP-"))
    chats.groupJoin(qr = "pampa-gruppo:altro").ok()
    chats.groupLeave(gcid).ok()
    scene.incoming(gcid, marco, "dopo l'uscita")
    val items = drain()
    assertEquals("left", groupEvents(items).single().event)
    assertTrue(items.filterIsInstance<ChatItem.Message>().isEmpty())
  }
}

/** **Il corredo del contratto, «sta scrivendo» e «in linea»** (capacità `chat.live`, P15 di § 8.1, § 3.6). */
abstract class ChatLiveContract : ChatContractTest() {
  override val capability = AccountChatCapabilities.LIVE

  @Test
  fun `L01 in linea spento - né domande né risposte, e non vedo gli altri`() = scenario {
    ready()
    val (pid, cid) = contact()
    chats.settings(ChatSettingsChange(presence = false)).ok()
    chats.attach(cid).ok()
    scene.peerOpens(cid, pid)
    scene.peerTyping(cid, pid)
    chats.typing(cid, true).ok()
    assertTrue(scene.channelLog.none { it.startsWith("ci-sei") || it.startsWith("ci-sono") })
    val live = chats.live().ok()
    assertTrue(live.online.isEmpty() && live.typing.isEmpty())
  }

  @Test
  fun `L02 fine toglie subito`() = scenario {
    ready()
    val (pid, cid) = contact()
    chats.attach(cid).ok()
    assertEquals(listOf("ci-sei:$cid"), scene.channelLog)
    scene.peerOpens(cid, pid)
    assertEquals(1, chats.live().ok().online.size)
    scene.peerCloses(cid, pid)
    assertTrue(chats.live().ok().online.isEmpty())
  }

  @Test
  fun `L03 scadenza a 60 secondi senza fine`() = scenario {
    ready()
    val (pid, cid) = contact()
    chats.attach(cid, leaseSeconds = 120).ok()
    scene.peerOpens(cid, pid)
    h.clock.advanceSeconds(59)
    assertEquals(1, chats.live().ok().online.size)
    h.clock.advanceSeconds(2)
    assertTrue(chats.live().ok().online.isEmpty())
  }

  @Test
  fun `L04 sta scrivendo solo verso una sessione viva con scrive acceso, al più ogni 3 secondi`() = scenario {
    ready()
    val (pid, cid) = contact()
    chats.attach(cid).ok()
    scene.peerOpens(cid, pid, typing = false)
    chats.typing(cid, true).ok()
    assertTrue(scene.channelLog.none { it.startsWith("scrive") })
    scene.peerOpens(cid, pid, typing = true)
    chats.typing(cid, true).ok()
    chats.typing(cid, true).ok()
    assertEquals(1, scene.channelLog.count { it.startsWith("scrive") })
    h.clock.advanceSeconds(3)
    chats.typing(cid, true).ok()
    assertEquals(2, scene.channelLog.count { it.startsWith("scrive") })
    chats.detach().ok()
    assertEquals("fine:$cid", scene.channelLog.last())
  }

  @Test
  fun `L05 l'aggancio scade da solo se Mail muore`() = scenario {
    ready()
    val (pid, cid) = contact()
    chats.attach(cid, leaseSeconds = 60).ok()
    h.clock.advanceSeconds(61)
    assertEquals("fine:$cid", scene.channelLog.last())
    scene.peerOpens(cid, pid)
    assertTrue(scene.channelLog.none { it.startsWith("ci-sono") })
  }
}

/** **Il corredo del contratto, i sigilli** (capacità `chat.seal`, P14 di § 8.1, § 3.9). */
abstract class ChatSealContract : ChatContractTest() {
  override val capability = AccountChatCapabilities.SEAL

  @Test
  fun `S01 needs_word su send e seal_open senza il sigillo aperto qui`() = scenario {
    ready()
    val (pid, cid) = contact()
    val s = scene.sealActiveElsewhere(cid, "nuvola arancione")
    assertEquals(ChatRefusal.NEEDS_WORD, chats.send(cid, mid(), ChatBody("in chiaro?")).refusal())
    scene.incomingSealed(cid, pid, s, "segreto")
    val m = drain().filterIsInstance<ChatItem.Message>().single()
    val sealed = m.body as ChatMessageBody.Sealed
    assertEquals(ChatRefusal.NEEDS_WORD, chats.sealOpen(cid, s, listOf(ChatSealedItem(m.ref, sealed.c))).refusal())
  }

  @Test
  fun `S02 il rito - parola sbagliata no, giusta sì con la gemma, e il sigillo si apre`() = scenario {
    ready()
    val (pid, cid) = contact()
    val s = scene.peerProposesSeal(cid, "Nuvola arancione")
    val seal = drain().filterIsInstance<ChatItem.Seal>().single()
    assertEquals("proposed", seal.event)
    assertEquals(s, seal.s)
    assertFalse(chats.sealEnter(cid, s, "altra parola").ok().match)
    h.clock.advanceSeconds(2)
    val ok = chats.sealEnter(cid, s, "nuvola, ARANCIONE!").ok()
    assertTrue(ok.match)
    assertNotNull(ok.gem)
    assertTrue(scene.sealLog.contains("ok:$s"))
    scene.incomingSealed(cid, pid, s, "solo per noi")
    val m = drain().filterIsInstance<ChatItem.Message>().single()
    val opened = chats.sealOpen(cid, s, listOf(ChatSealedItem(m.ref, (m.body as ChatMessageBody.Sealed).c))).ok()
    assertEquals("solo per noi", (opened.items.single().body as ChatMessageBody.Text).text)
  }

  @Test
  fun `S03 su un telefono nuovo col descrittore - si apre con la parola giusta, anche senza il contatto`() = scenario {
    ready()
    val (_, cid) = contact()
    val s = scene.sealActiveElsewhere(cid, "parola del rito")
    val sd = drain().filterIsInstance<ChatItem.Seal>().single().sd!!
    scene.wipeStoreData()
    scene.signIn()
    scene.grant()
    chats.hello().ok()
    assertFalse(chats.sealEnter(cid, s, "sbagliata", sd).ok().match)
    h.clock.advanceSeconds(2)
    assertTrue(chats.sealEnter(cid, s, "parola del rito", sd).ok().match)
  }

  @Test
  fun `S04 una derivazione alla volta, una prova ogni 2 secondi e 10 l'ora`() = scenario {
    ready()
    val (_, cid) = contact()
    val s = scene.peerProposesSeal(cid, "giusta")
    val gate = ChatGate()
    scene.fault(ChatWire.SEAL_ENTER, FaultPoint.ENTRY, FaultAction.Hold(gate))
    coroutineScope {
      val slow = async(Dispatchers.IO) { chats.sealEnter(cid, s, "prima") }
      assertTrue(gate.awaitEntered())
      assertEquals(ChatRefusal.RATE_LIMITED, chats.sealEnter(cid, s, "seconda").refusal())
      gate.open()
      slow.await().ok()
    }
    assertEquals(ChatRefusal.RATE_LIMITED, chats.sealEnter(cid, s, "subito").refusal())
    repeat(9) {
      h.clock.advanceSeconds(2)
      chats.sealEnter(cid, s, "tentativo $it").ok()
    }
    h.clock.advanceSeconds(2)
    assertEquals("la decima nell'ora è già passata", ChatRefusal.RATE_LIMITED, chats.sealEnter(cid, s, "undicesima").refusal())
  }

  @Test
  fun `S05 due proposte insieme - resta quella col nome più piccolo`() = scenario {
    ready()
    val (_, cid) = contact()
    val winner = scene.bothProposeSeal(cid, "mia parola", "sua parola")
    val events = drain().filterIsInstance<ChatItem.Seal>()
    assertTrue(events.any { it.event == "cancelled" && it.s != winner })
    assertTrue(events.none { it.event == "cancelled" && it.s == winner })
  }

  @Test
  fun `S06 il sigillo-ok perso - la proposta si rimanda e il sigillo diventa attivo`() = scenario {
    ready()
    val (_, cid) = contact()
    val start = chats.sealBegin(cid, "nuvola").ok()
    scene.peerAcceptsSeal(cid, "nuvola", lost = true)
    assertTrue(drain().filterIsInstance<ChatItem.Seal>().isEmpty())
    h.clock.advanceDays(1)
    assertEquals(2, scene.sealLog.count { it == "proposta:${start.s}" })
    assertEquals("active", drain().filterIsInstance<ChatItem.Seal>().single().event)
  }

  @Test
  fun `S07 richiudi su questo telefono - serve di nuovo la parola`() = scenario {
    ready()
    val (pid, cid) = contact()
    val s = chats.sealBegin(cid, "nuvola").ok().s
    scene.peerAcceptsSeal(cid, "nuvola")
    scene.incomingSealed(cid, pid, s, "prima di richiudere")
    val m = drain().filterIsInstance<ChatItem.Message>().single()
    val item = ChatSealedItem(m.ref, (m.body as ChatMessageBody.Sealed).c)
    chats.sealOpen(cid, s, listOf(item)).ok()
    chats.sealForget(cid).ok()
    assertEquals(ChatRefusal.NEEDS_WORD, chats.sealOpen(cid, s, listOf(item)).refusal())
    assertEquals(ChatRefusal.NEEDS_WORD, chats.send(cid, mid(), ChatBody("ciao")).refusal())
  }

  @Test
  fun `S08 un contenuto spostato su un altro messaggio non si apre, e i sigilli solo a due`() = scenario {
    ready()
    val (pid, cid) = contact()
    val s = chats.sealBegin(cid, "nuvola").ok().s
    scene.peerAcceptsSeal(cid, "nuvola")
    scene.incomingSealed(cid, pid, s, "uno")
    scene.incomingSealed(cid, pid, s, "due")
    val (a, b) = drain().filterIsInstance<ChatItem.Message>()
    val moved = ChatSealedItem(b.ref, (a.body as ChatMessageBody.Sealed).c)
    assertTrue(chats.sealOpen(cid, s, listOf(moved)).ok().items.isEmpty())
    val gcid = scene.addGroup("4F", listOf(pid))
    assertEquals(ChatRefusal.BAD_REQUEST, chats.sealBegin(gcid, "nuvola").refusal())
  }
}

/** **Il corredo del contratto, la copia della Chat** (capacità `chat.backup`, P16 di § 8.1, § 4.3). */
abstract class ChatBackupContract : ChatContractTest() {
  override val capability = AccountChatCapabilities.BACKUP

  private suspend fun put(name: String, bytes: ByteArray): ChatBackupPiece {
    val up = chats.backupPut(name, bytes.size.toLong(), sha256(bytes)).ok()
    chats.write(up.ticket) { it.write(bytes) }.ok()
    return ChatBackupPiece(name, sha256(bytes), bytes.size.toLong())
  }

  @Test
  fun `K01 un giro intero coi flussi, senza chiavi`() = scenario {
    ready()
    val month = "novembre".toByteArray()
    val piece = put("2026-11", month)
    val snap = chats.backupCommit(ChatBackupIndex(listOf(piece)), base = null).ok()
    assertEquals(listOf(snap), chats.backupList().ok().map { it.name })
    val ticket = chats.backupGet(snap, "2026-11").ok()
    assertArrayEquals(month, chats.read(ticket) { it.readBytes() }.ok())
    val index = chats.backupGet(snap).ok()
    assertTrue(chats.read(index) { String(it.readBytes()) }.ok().contains("2026-11"))
  }

  @Test
  fun `K02 due dispositivi - stale_base, poi si fonde e si riprova`() = scenario {
    ready()
    val a = put("2026-10", "ottobre".toByteArray())
    val first = chats.backupCommit(ChatBackupIndex(listOf(a)), base = null).ok()
    val b = put("2026-11", "novembre".toByteArray())
    assertEquals(ChatRefusal.STALE_BASE, chats.backupCommit(ChatBackupIndex(listOf(b)), base = null).refusal())
    val merged = chats.backupCommit(ChatBackupIndex(listOf(a, b)), base = first).ok()
    assertEquals(first, chats.backupList().ok().last { it.name == merged }.base)
  }

  @Test
  fun `K03 una fotografia eredita la base - si toglie solo con una lapide`() = scenario {
    ready()
    val a = put("a", "uno".toByteArray())
    val b = put("b", "due".toByteArray())
    val first = chats.backupCommit(ChatBackupIndex(listOf(a, b)), base = null).ok()
    val c = put("c", "tre".toByteArray())
    assertEquals(ChatRefusal.BAD_REQUEST, chats.backupCommit(ChatBackupIndex(listOf(c)), base = first).refusal())
    val second = chats.backupCommit(ChatBackupIndex(listOf(a, b, c)), base = first).ok()
    val third = chats.backupCommit(ChatBackupIndex(listOf(a, c), tombstones = listOf("b")), base = second).ok()
    assertEquals(3, chats.backupList().ok().size)
    assertEquals(ChatRefusal.NOT_READY, chats.backupGet(third, "b").refusal())
  }

  @Test
  fun `K04 un telefono che non ha deciso il ripristino non pubblica sopra`() = scenario {
    ready()
    chats.backupCommit(ChatBackupIndex(listOf(put("2026-10", "ottobre".toByteArray()))), base = null).ok()
    assertEquals(ChatRefusal.STALE_BASE, chats.backupCommit(ChatBackupIndex(listOf(put("2026-11", "solo questo mese".toByteArray()))), base = null).refusal())
    assertEquals(1, chats.backupList().ok().size)
  }

  @Test
  fun `K05 un indice con un pezzo mai arrivato - la fotografia non si vede`() = scenario {
    ready()
    val ghost = ChatBackupPiece("2026-09", sha256("mai scritto".toByteArray()), 11)
    assertEquals(ChatRefusal.NOT_READY, chats.backupCommit(ChatBackupIndex(listOf(ghost)), base = null).refusal())
    assertTrue(chats.backupList().ok().isEmpty())
  }

  @Test
  fun `K06 revoca durante il ripristino - il tubo si chiude, niente esce dopo`() = scenario {
    ready()
    val snap = chats.backupCommit(ChatBackupIndex(listOf(put("2026-11", ByteArray(4_000) { it.toByte() }))), base = null).ok()
    val ticket = chats.backupGet(snap, "2026-11").ok()
    val r = chats.read(ticket) { input ->
      input.read(ByteArray(100))
      scene.revoke()
      input.readBytes()
    }
    assertEquals(ChatRefusal.STREAM_BROKEN, r.refusal())
    assertEquals(ChatRefusal.NOT_GRANTED, chats.backupGet(snap, "2026-11").refusal())
  }

  @Test
  fun `K07 un commit ripetuto dopo una risposta persa - una fotografia sola`() = scenario {
    ready()
    val piece = put("2026-11", "novembre".toByteArray())
    scene.fault(ChatWire.BACKUP_COMMIT, FaultPoint.AFTER_EXIT, FaultAction.LoseReply)
    val snap = chats.backupCommit(ChatBackupIndex(listOf(piece)), base = null).ok()
    assertEquals(snap, chats.backupCommit(ChatBackupIndex(listOf(piece)), base = null).ok())
    assertEquals(1, chats.backupList().ok().size)
  }
}
