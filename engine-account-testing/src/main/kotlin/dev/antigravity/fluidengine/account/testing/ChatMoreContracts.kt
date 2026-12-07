package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatBackupIndex
import dev.antigravity.fluidengine.account.chat.ChatBackupPiece
import dev.antigravity.fluidengine.account.chat.ChatBody
import dev.antigravity.fluidengine.account.chat.ChatDeliveryState
import dev.antigravity.fluidengine.account.chat.ChatFileDraft
import dev.antigravity.fluidengine.account.chat.ChatFileKind
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatGroup
import dev.antigravity.fluidengine.account.chat.ChatGroupChange
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatManaging
import dev.antigravity.fluidengine.account.chat.ChatManagingState
import dev.antigravity.fluidengine.account.chat.ChatManagingWhy
import dev.antigravity.fluidengine.account.chat.ChatMessageBody
import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatRefusal
import dev.antigravity.fluidengine.account.chat.ChatSealedItem
import dev.antigravity.fluidengine.account.chat.ChatSettingsChange
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Il corredo del contratto, i gruppi** (capacità `chat.groups`, P13; § 3.8 corretto fino a F7.1i, M-121). Niente
 * titolare: ogni amministratore fa i gesti da sé, il creatore è protetto, chi è tolto ha 7 giorni per tornare. Gli
 * scenari parlano con la facciata e con la scena, così il gestore vero (M-20 con M-26) li fa girare uguali.
 */
abstract class ChatGroupsContract : ChatContractTest() {
  override val capability = AccountChatCapabilities.GROUPS

  private fun groupEvents(items: List<ChatItem>) = items.filterIsInstance<ChatItem.Group>()

  private suspend fun events() = groupEvents(drain())

  private suspend fun group(cid: String): ChatGroup? = chats.contacts().ok().groups.firstOrNull { it.cid == cid }

  /** Il mio `pid`, come sta negli amministratori e nel protetto. */
  private suspend fun me(): String = chats.hello().ok().me!!.pid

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
  fun `G02 ogni gesto ha il suo esito - pending, il fatto con op, done`() = scenario {
    ready()
    val gcid = scene.addGroup("4F", listOf(scene.addContact("Marco"), scene.addContact("Luca")))
    drain()
    val op = mid()
    assertEquals(ChatGroupChange.PENDING, chats.groupRename(gcid, op, "Nuovo nome").ok())
    val events = events()
    assertEquals(listOf("pending", "renamed", "done"), events.map { it.event })
    assertTrue(events.all { it.op == op })
    val revs = events.mapNotNull { it.rev }
    assertEquals("in ordine di rev", revs.sorted(), revs)
    assertEquals(ChatGroupChange.DONE, chats.groupRename(gcid, op, "Nuovo nome").ok())
    assertEquals(ChatRefusal.BAD_REQUEST, chats.groupRename(gcid, op, "Un altro corpo").refusal())
    assertEquals(ChatGroupChange.DONE, chats.groupRename(gcid, mid(), "Nuovo nome").ok())
  }

  @Test
  fun `G03 tolto - fuori dall'elenco attivo, poi restored coi messaggi tenuti`() = scenario {
    val me = ready().me!!.pid
    val marco = scene.addContact("Marco")
    val gcid = scene.addGroup("4F", listOf(marco))
    drain()
    scene.removedFromGroup(gcid)
    scene.incoming(gcid, marco, "tenuto da parte")
    val items = drain()
    val removed = groupEvents(items).single()
    assertEquals("removed", removed.event)
    assertEquals(me, removed.target)
    val until = removed.until!!
    assertEquals(h.clock.now + 7 * FakeChatClock.DAY, until)
    assertTrue(items.filterIsInstance<ChatItem.Message>().isEmpty())
    assertEquals(until, group(gcid)!!.removedUntil)
    assertEquals(ChatRefusal.UNKNOWN_CONVERSATION, chats.send(gcid, mid(), ChatBody("ciao")).refusal())
    scene.restoredToGroup(gcid)
    val back = drain()
    assertEquals("restored", groupEvents(back).single().event)
    assertEquals(1, back.filterIsInstance<ChatItem.Message>().size)
    assertNull(group(gcid)!!.removedUntil)
  }

  @Test
  fun `G04 alla scadenza removed senza until, poi più niente e mai restored`() = scenario {
    ready()
    val marco = scene.addContact("Marco")
    val gcid = scene.addGroup("4F", listOf(marco))
    drain()
    scene.removedFromGroup(gcid)
    scene.incoming(gcid, marco, "buttato")
    h.clock.advanceDays(7)
    val items = drain()
    val removed = groupEvents(items).filter { it.event == "removed" }
    assertEquals(2, removed.size)
    assertNotNull(removed[0].until)
    assertNull(removed[1].until)
    assertTrue(items.filterIsInstance<ChatItem.Message>().isEmpty())
    assertNull(group(gcid))
    scene.restoredToGroup(gcid)
    scene.incoming(gcid, marco, "dopo")
    assertTrue(drain().isEmpty())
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
    assertEquals(listOf("created", "pending", "renamed", "done"), groupEvents(drain()).map { it.event })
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
    assertEquals(ChatGroupChange.PENDING, chats.groupApprove(gcid, mid(), ids.take(1)).ok())
    assertEquals(listOf("pending", "joined", "done"), groupEvents(drain()).map { it.event })
  }

  @Test
  fun `G07 inviti, QR e uscita, poi più niente`() = scenario {
    ready()
    val marco = scene.addContact("Marco")
    val gcid = scene.addGroup("4F", listOf(marco))
    assertEquals(ChatRefusal.BAD_REQUEST, chats.groupInvite(gcid, listOf("non-e-un-contatto")).refusal())
    chats.groupInvite(gcid, listOf(marco)).ok()
    val qr = chats.groupQr(gcid).ok()
    assertFalse(qr.contains("PMP-"))
    // Domande 8.1 e 8.2: un QR che non si legge e un invito che non c'è hanno un no; il QR vero del gruppo no.
    assertEquals(ChatRefusal.BAD_REQUEST, chats.groupJoin(qr = "pampa-gruppo:altro").refusal())
    assertEquals(ChatRefusal.UNKNOWN_CONVERSATION, chats.groupJoin(invite = "AAAAAAAAAAAAAAAAAAAAAA").refusal())
    chats.groupJoin(qr = qr).ok()
    drain()
    chats.groupLeave(gcid).ok()
    scene.incoming(gcid, marco, "dopo l'uscita")
    val items = drain()
    assertEquals("left", groupEvents(items).single().event)
    assertTrue(items.filterIsInstance<ChatItem.Message>().isEmpty())
    assertNull(group(gcid))
  }

  @Test
  fun `G08 la rubrica dei gruppi - iAdmin, managing, protetto, membri in ordine d'ingresso`() = scenario {
    val me = ready().me!!.pid
    val marco = scene.addContact("Marco")
    val luca = scene.addContact("Luca")
    val gcid = scene.addGroup("4F", listOf(marco, luca))
    val join = scene.joinRequest(gcid, "Ospite")
    chats.groupApprove(gcid, mid(), listOf(join)).ok()
    drain()
    val g = group(gcid)!!
    assertTrue(g.iAdmin)
    assertEquals(ChatManaging.OK, g.managing)
    assertEquals(me, g.protectedPid)
    assertEquals(listOf(me), g.admins)
    assertEquals(listOf(marco, luca), g.members.take(2).map { it.pid })
    // Chi non è un mio contatto ha comunque il suo minerale.
    val guest = g.members.last()
    assertFalse(guest.pid in listOf(marco, luca))
    assertNotNull(guest.mineral)
  }

  @Test
  fun `G09 il protetto non si toglie, e la protezione si passa solo da lui`() = scenario {
    ready()
    val pia = scene.addContact("Pia")
    val bruno = scene.addContact("Bruno")
    val gcid = scene.addGroup("4F", listOf(pia, bruno), otherAdmins = listOf(bruno), protectedPid = pia)
    assertEquals(ChatRefusal.PROTECTED, chats.groupRemove(gcid, mid(), listOf(pia)).refusal())
    assertEquals(ChatRefusal.PROTECTED, chats.groupAdmin(gcid, mid(), pia, false).refusal())
    assertEquals(ChatRefusal.PROTECTED, chats.groupProtect(gcid, mid(), bruno).refusal())
    drain()
    scene.passProtection(gcid, bruno)
    val passed = events().single()
    assertEquals("protected", passed.event)
    assertEquals(bruno, passed.target)
    assertEquals(bruno, group(gcid)!!.protectedPid)
    scene.passProtection(gcid, null)
    assertNull(events().single().target)
    assertNull(group(gcid)!!.protectedPid)
  }

  @Test
  fun `G10 io protetto passo la protezione, e spenta non si riaccende`() = scenario {
    val me = ready().me!!.pid
    val bruno = scene.addContact("Bruno")
    val luca = scene.addContact("Luca")
    val gcid = scene.addGroup("4F", listOf(bruno, luca), otherAdmins = listOf(bruno))
    assertEquals(ChatRefusal.BAD_REQUEST, chats.groupProtect(gcid, mid(), luca).refusal())
    drain()
    assertEquals(ChatGroupChange.PENDING, chats.groupProtect(gcid, mid(), bruno).ok())
    assertEquals(listOf("pending", "protected", "done"), events().map { it.event })
    assertEquals(bruno, group(gcid)!!.protectedPid)
    assertEquals(ChatRefusal.PROTECTED, chats.groupProtect(gcid, mid(), me).refusal())
  }

  @Test
  fun `G11 l'undicesimo amministratore - too_many`() = scenario {
    ready()
    val nine = (1..9).map { scene.addContact("Admin $it") }
    val other = scene.addContact("Undici")
    val gcid = scene.addGroup("4F", nine + other, otherAdmins = nine)
    assertEquals(ChatRefusal.TOO_MANY, chats.groupAdmin(gcid, mid(), other, true).refusal())
  }

  @Test
  fun `G12 la rinuncia con soli amministratori gone - last_admin`() = scenario {
    val me = ready().me!!.pid
    val pia = scene.addContact("Pia")
    val gcid = scene.addGroup("4F", listOf(pia, scene.addContact("Marco")), otherAdmins = listOf(pia), protectedPid = pia)
    scene.gone(pia)
    h.clock.advanceDays(2)
    assertEquals(ChatRefusal.LAST_ADMIN, chats.groupAdmin(gcid, mid(), me, false).refusal())
  }

  @Test
  fun `G13 il passaggio della protezione mentre un altro agisce - stale e protected`() = scenario {
    ready()
    val x = scene.addContact("Ics")
    val y = scene.addContact("Ipsilon")
    val pia = scene.addContact("Pia")
    val gcid = scene.addGroup("4F", listOf(x, y, pia), otherAdmins = listOf(pia), protectedPid = pia)
    drain()
    scene.serverDown(true)
    val toX = mid()
    assertEquals(ChatGroupChange.PENDING, chats.groupAdmin(gcid, toX, x, true).ok())
    val removeY = mid()
    assertEquals(ChatGroupChange.PENDING, chats.groupRemove(gcid, removeY, listOf(y)).ok())
    scene.removeMember(gcid, x)
    scene.setAdmin(gcid, y, true)
    scene.passProtection(gcid, y)
    scene.serverDown(false)
    val refused = events().filter { it.event == "refused" }.associateBy { it.op }
    assertEquals("stale", refused[toX]?.why)
    assertEquals("protected", refused[removeY]?.why)
  }

  @Test
  fun `G14 il ruolo tolto mentre il gesto aspetta - refused con not_admin`() = scenario {
    ready()
    val bruno = scene.addContact("Bruno")
    val gcid = scene.addGroup("4F", listOf(bruno), otherAdmins = listOf(bruno), protectedPid = bruno)
    drain()
    scene.serverDown(true)
    chats.groupRename(gcid, mid(), "Nuovo").ok()
    scene.setAdmin(gcid, ChatRef.ME, false)
    scene.serverDown(false)
    assertEquals("not_admin", events().single { it.event == "refused" }.why)
    assertFalse(group(gcid)!!.iAdmin)
    assertEquals(ChatRefusal.NOT_ADMIN, chats.groupRename(gcid, mid(), "Ancora").refusal())
  }

  @Test
  fun `G15 conflict - fino a 5 volte si rifà, poi refused`() = scenario {
    ready()
    val gcid = scene.addGroup("4F", listOf(scene.addContact("Marco")))
    drain()
    scene.groupConflicts(gcid, 4)
    val passes = mid()
    chats.groupRename(gcid, passes, "Quattro").ok()
    assertTrue(events().any { it.event == "done" && it.op == passes })
    scene.groupConflicts(gcid, 5)
    val fails = mid()
    chats.groupRename(gcid, fails, "Cinque").ok()
    val refused = events().single { it.event == "refused" }
    assertEquals(fails, refused.op)
    assertEquals("conflict", refused.why)
  }

  @Test
  fun `G16 l'esito che non si sa - unknown, e senza rete per 7 giorni expired`() = scenario {
    ready()
    val a = scene.addGroup("A", listOf(scene.addContact("Marco")))
    val b = scene.addGroup("B", listOf(scene.addContact("Luca")))
    drain()
    scene.serverDown(true)
    val lost = mid()
    chats.groupRename(a, lost, "Persa").ok()
    val late = mid()
    chats.groupRename(b, late, "Tardi").ok()
    scene.filaLost(a)
    h.clock.advanceDays(8)
    val refused = events().filter { it.event == "refused" }.associateBy { it.op }
    assertEquals("unknown", refused[lost]?.why)
    assertEquals("expired", refused[late]?.why)
  }

  @Test
  fun `G17 l'uscita provvisoria resta provvisoria dopo un riavvio e un ripristino della rubrica`() = scenario {
    ready()
    val gcid = scene.addGroup("4F", listOf(scene.addContact("Marco")))
    scene.removedFromGroup(gcid)
    val until = group(gcid)!!.removedUntil!!
    scene.restartStore()
    assertEquals(until, group(gcid)?.removedUntil)
    scene.losePeopleState()
    assertEquals(until, group(gcid)?.removedUntil)
    h.clock.advanceDays(7)
    scene.losePeopleState()
    assertNull("un'uscita definitiva non torna", group(gcid))
  }

  @Test
  fun `G18 chi entra e riceve il no - integrity con join toglie il gruppo`() = scenario {
    ready()
    val ada = scene.addContact("Ada")
    val gcid = scene.joinedGroup("Classe", listOf(ada), listOf(ada), confirm = true)
    val g = group(gcid)!!
    assertEquals(ChatManagingState.WAITING, g.managing.state)
    assertEquals(ChatManagingWhy.CONFIRM, g.managing.why)
    assertFalse(g.iAdmin)
    drain()
    scene.joinRefused(gcid)
    val integrity = events().single()
    assertEquals("integrity", integrity.event)
    assertEquals("join", integrity.what)
    assertNull(group(gcid))
  }

  @Test
  fun `G19 il protetto rifà la sua riga e sa chi l'ha guastata`() = scenario {
    ready()
    val mara = scene.addContact("Mara")
    val bea = scene.addContact("Bea")
    val gcid = scene.addGroup("4F", listOf(mara, bea), otherAdmins = listOf(mara))
    drain()
    scene.tokenSpoiled(gcid, mara, bea)
    assertTrue("la riga di Bea la controlla solo Bea", events().isEmpty())
    scene.tokenSpoiled(gcid, mara, ChatRef.ME)
    val token = events().single()
    assertEquals("integrity", token.event)
    assertEquals("token", token.what)
    assertEquals(mara, token.who)
    assertTrue(scene.groupActs.last().let { it.startsWith(gcid) && "gettone" in it })
  }

  @Test
  fun `G20 il server non mi vede amministratore - why server, i gesti aspettano`() = scenario {
    ready()
    val gcid = scene.addGroup("4F", listOf(scene.addContact("Marco")))
    drain()
    scene.serverSeesMeAdmin(gcid, false)
    assertEquals("server", events().single().what)
    assertEquals(ChatManaging(ChatManagingState.STOPPED, why = ChatManagingWhy.SERVER), group(gcid)!!.managing)
    assertEquals(ChatGroupChange.PENDING, chats.groupRename(gcid, mid(), "Aspetta").ok())
    assertEquals(listOf("pending"), events().map { it.event })
    scene.serverSeesMeAdmin(gcid, true)
    assertEquals(listOf("resumed", "renamed", "done"), events().map { it.event })
    assertEquals(ChatManaging.OK, group(gcid)!!.managing)
  }

  @Test
  fun `G21 la ripresa dopo una lunga assenza - changed, conferma, o la base buttata`() = scenario {
    ready()
    val gcid = scene.addGroup("4F", listOf(scene.addContact("Marco")))
    drain()
    scene.groupChanged(gcid)
    assertEquals(listOf("changed"), events().map { it.event })
    assertEquals(ChatManaging(ChatManagingState.WAITING, why = ChatManagingWhy.CONFIRM), group(gcid)!!.managing)
    chats.groupRename(gcid, mid(), "Dopo").ok()
    assertEquals(listOf("pending"), events().map { it.event })
    scene.groupConfirmed(gcid)
    assertEquals(listOf("resumed", "renamed", "done"), events().map { it.event })
    scene.groupChanged(gcid)
    scene.groupBaseDiscarded(gcid)
    val again = events()
    assertEquals(listOf("changed", "integrity", "changed", "resumed"), again.map { it.event })
    assertEquals("act", again[1].what)
  }

  @Test
  fun `G22 Nomina e passa - il protetto unico amministratore esce con un atto solo`() = scenario {
    ready()
    val marco = scene.addContact("Marco")
    val gcid = scene.addGroup("4F", listOf(marco, scene.addContact("Luca")))
    drain()
    assertEquals(ChatRefusal.BAD_REQUEST, chats.groupLeave(gcid, successor = "nessuno").refusal())
    chats.groupLeave(gcid, successor = marco).ok()
    assertEquals(listOf("left"), events().map { it.event })
    val act = scene.groupActs.last()
    assertTrue(act, act.startsWith(gcid) && "nomina:$marco" in act && "protezione:$marco" in act && "esce" in act)
    assertNull(group(gcid))
  }

  @Test
  fun `G23 paused e resumed, managing coerente con l'ultimo evento`() = scenario {
    ready()
    val gcid = scene.addGroup("4F", listOf(scene.addContact("Ada")), iAmAdmin = false)
    drain()
    scene.groupPaused(gcid, true)
    assertEquals(listOf("paused"), events().map { it.event })
    val managing = group(gcid)!!.managing
    assertEquals(ChatManagingState.WAITING, managing.state)
    assertEquals(ChatManagingWhy.ADMINS, managing.why)
    assertNotNull(managing.since)
    scene.groupPaused(gcid, false)
    assertEquals(listOf("resumed"), events().map { it.event })
    assertEquals(ChatManaging.OK, group(gcid)!!.managing)
  }

  @Test
  fun `G24 integrity - act con who, stuck non ferma, forked sì`() = scenario {
    ready()
    val mara = scene.addContact("Mara")
    val gcid = scene.addGroup("4F", listOf(mara), otherAdmins = listOf(mara))
    drain()
    scene.actRejected(gcid, mara)
    val act = events().single()
    assertEquals("act", act.what)
    assertEquals(mara, act.who)
    scene.groupSplit(gcid, proven = false)
    assertEquals("stuck", events().single().what)
    assertEquals(ChatManaging.OK, group(gcid)!!.managing)
    scene.groupSplit(gcid, proven = true)
    assertEquals("forked", events().single().what)
    assertEquals(ChatManaging(ChatManagingState.STOPPED, why = ChatManagingWhy.INTEGRITY), group(gcid)!!.managing)
  }

  @Test
  fun `G25 la chiave da cambiare - why rotation`() = scenario {
    ready()
    val gcid = scene.addGroup("4F", listOf(scene.addContact("Marco")))
    scene.rotationPending(gcid, true)
    assertEquals(ChatManagingWhy.ROTATION, group(gcid)!!.managing.why)
    scene.rotationPending(gcid, false)
    assertEquals(ChatManaging.OK, group(gcid)!!.managing)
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
    val (pid, cid) = contact()
    val s = scene.sealActiveElsewhere(cid, "parola del rito")
    scene.incomingSealed(cid, pid, s, "dal backup")
    val before = drain()
    val sd = before.filterIsInstance<ChatItem.Seal>().single().sd!!
    // F8.115b · Mail tiene nel backup la forma chiusa del messaggio, col suo riferimento.
    val kept = before.filterIsInstance<ChatItem.Message>().single()
    scene.wipeStoreData()
    scene.signIn()
    scene.grant()
    chats.hello().ok()
    assertFalse(chats.sealEnter(cid, s, "sbagliata", sd).ok().match)
    h.clock.advanceSeconds(2)
    assertTrue(chats.sealEnter(cid, s, "parola del rito", sd).ok().match)
    // Il contatto qui non c'è, ma il messaggio dell'altra persona si apre lo stesso.
    val opened = chats.sealOpen(cid, s, listOf(ChatSealedItem(kept.ref, (kept.body as ChatMessageBody.Sealed).c))).ok()
    assertEquals("dal backup", (opened.items.single().body as ChatMessageBody.Text).text)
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
    // F8.115c · La mia è partita comunque: se ha vinto la sua, la mia riceve `cancelled` e la sua `proposed`; se ha vinto
    // la mia, la sua qui non si è mai vista e non riceve voci.
    val mineWon = scene.sealLog.contains("proposta:$winner")
    if (!mineWon) assertTrue(events.any { it.event == "cancelled" && it.s != winner })
    assertTrue(events.none { it.event == "cancelled" && it.s == winner })
    assertTrue(events.filter { it.event == "proposed" }.all { it.s == winner })
    // C1 (D-99): mentre la proposta aspetta, niente parte in chiaro.
    assertEquals(ChatRefusal.NOT_READY, chats.send(cid, mid(), ChatBody("in chiaro?")).refusal())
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

  @Test
  fun `S09 il descrittore e' chiuso - Mail non lo legge e non lo falsifica, e vale solo per la sua conversazione`() = scenario {
    ready()
    val (_, cid) = contact()
    val (_, other) = contact()
    val s = scene.sealActiveElsewhere(cid, "parola del rito")
    val sd = drain().filterIsInstance<ChatItem.Seal>().single().sd!!
    // Dentro non si legge niente: né il nome, né la conversazione.
    val bytes = unb64(sd)!!.toString(Charsets.ISO_8859_1)
    assertFalse(bytes.contains(s) || bytes.contains(cid))
    // Un telefono nuovo, senza i dati del sigillo: conta solo il descrittore.
    scene.wipeStoreData()
    scene.signIn()
    scene.grant()
    chats.hello().ok()
    // Uno fatto a mano con la prova di una parola scelta da Mail, o quello di un'altra conversazione, non porta i dati
    // del sigillo: `not_ready`, come senza descrittore, e nessun `match`.
    val forged = b64("sd1|$s|$cid|${sealProof("mia parola", s)}".toByteArray())
    assertEquals(ChatRefusal.NOT_READY, chats.sealEnter(cid, s, "mia parola", forged).refusal())
    h.clock.advanceSeconds(2)
    assertEquals(ChatRefusal.NOT_READY, chats.sealEnter(other, s, "parola del rito", sd).refusal())
    h.clock.advanceSeconds(2)
    assertTrue(chats.sealEnter(cid, s, "parola del rito", sd).ok().match)
  }

  @Test
  fun `S10 con un sigillo attivo il rito non ricomincia - prima si toglie`() = scenario {
    ready()
    val (_, cid) = contact()
    val s = chats.sealBegin(cid, "nuvola").ok().s
    scene.peerAcceptsSeal(cid, "nuvola")
    drain()
    assertEquals(ChatRefusal.BAD_REQUEST, chats.sealBegin(cid, "un'altra parola").refusal())
    assertEquals(listOf("proposta:$s"), scene.sealLog.filter { it.startsWith("proposta:") })
    chats.sealRemove(cid).ok()
    assertTrue(chats.sealBegin(cid, "un'altra parola").ok().s != s)
  }

  @Test
  fun `S11 una proposta che nessuno completa scade dopo 7 giorni, la mia e quella dell'altro`() = scenario {
    ready()
    val (_, cid) = contact()
    val (_, other) = contact()
    val mine = chats.sealBegin(cid, "nuvola").ok().s
    val theirs = scene.peerProposesSeal(other, "la sua parola")
    drain()
    h.clock.advanceDays(6)
    assertTrue(drain().filterIsInstance<ChatItem.Seal>().none { it.event == "cancelled" })
    h.clock.advanceDays(1)
    val ended = drain().filterIsInstance<ChatItem.Seal>().filter { it.event == "cancelled" }
    assertEquals(setOf(mine, theirs), ended.map { it.s }.toSet())
  }

  @Test
  fun `S12 il contenuto chiuso non si legge e non si cambia - un byte diverso no, e il mio da un altro dispositivo si apre come mio`() = scenario {
    ready()
    val (pid, cid) = contact()
    val s = chats.sealBegin(cid, "nuvola").ok().s
    scene.peerAcceptsSeal(cid, "nuvola")
    scene.incomingSealed(cid, pid, s, "solo per noi due")
    scene.incomingSealed(cid, ChatRef.ME, s, "dal mio tablet")
    val (theirs, mine) = drain().filterIsInstance<ChatItem.Message>()
    val c = (theirs.body as ChatMessageBody.Sealed).c
    // Mail vede solo byte chiusi: né il testo, né il sigillo, né il messaggio.
    val raw = unb64(c)!!.toString(Charsets.ISO_8859_1)
    assertFalse(raw.contains("solo per noi") || raw.contains(s) || raw.contains(theirs.ref.mid))
    // Un byte cambiato, in qualunque punto, e il contenuto non torna.
    val bytes = unb64(c)!!
    for (i in listOf(0, bytes.size / 2, bytes.size - 1)) {
      val bad = bytes.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
      assertTrue("byte $i", chats.sealOpen(cid, s, listOf(ChatSealedItem(theirs.ref, b64(bad)))).ok().items.isEmpty())
    }
    // Un mio messaggio scritto da un altro mio dispositivo si apre come mio, e solo come mio.
    val myC = (mine.body as ChatMessageBody.Sealed).c
    val opened = chats.sealOpen(cid, s, listOf(ChatSealedItem(mine.ref, myC))).ok().items.single()
    assertEquals("dal mio tablet", (opened.body as ChatMessageBody.Text).text)
    assertTrue(chats.sealOpen(cid, s, listOf(ChatSealedItem(mine.ref.copy(from = pid), myC))).ok().items.isEmpty())
  }

  @Test
  fun `S13 un sigillo vecchio riaperto per i suoi messaggi non prende il posto di quello attivo`() = scenario {
    ready()
    val (pid, cid) = contact()
    val first = chats.sealBegin(cid, "prima parola").ok()
    scene.peerAcceptsSeal(cid, "prima parola")
    scene.incomingSealed(cid, pid, first.s, "dal primo sigillo")
    val old = drain().filterIsInstance<ChatItem.Message>().single()
    chats.sealRemove(cid).ok()
    val second = scene.peerProposesSeal(cid, "seconda parola")
    h.clock.advanceSeconds(2)
    assertTrue(chats.sealEnter(cid, second, "seconda parola").ok().match)
    drain()
    // «Richiudi»: vanno via le chiavi di tutti e due. Poi Mail riapre il primo, col suo descrittore, per i messaggi di prima.
    chats.sealForget(cid).ok()
    h.clock.advanceSeconds(2)
    assertTrue(chats.sealEnter(cid, first.s, "prima parola", first.sd).ok().match)
    val opened = chats.sealOpen(cid, first.s, listOf(ChatSealedItem(old.ref, (old.body as ChatMessageBody.Sealed).c))).ok()
    assertEquals("dal primo sigillo", (opened.items.single().body as ChatMessageBody.Text).text)
    // Il sigillo di adesso resta il secondo, e qui è richiuso: niente parte in chiaro, e «Togli» toglie quello.
    assertEquals(ChatRefusal.NEEDS_WORD, chats.send(cid, mid(), ChatBody("in chiaro?")).refusal())
    chats.sealRemove(cid).ok()
    assertEquals(listOf("removed"), drain().filterIsInstance<ChatItem.Seal>().filter { it.s == second }.map { it.event })
  }

  @Test
  fun `S14 un sigillo tolto, ripristinato col descrittore della sua ultima voce, non torna attivo`() = scenario {
    ready()
    val (_, cid) = contact()
    val s = chats.sealBegin(cid, "nuvola").ok().s
    scene.peerAcceptsSeal(cid, "nuvola")
    chats.sealRemove(cid).ok()
    val sd = drain().filterIsInstance<ChatItem.Seal>().last { it.s == s }.sd!!
    // Un telefono nuovo: la rubrica torna, i dati del sigillo no. Mail ha il descrittore dell'ultima voce.
    scene.wipeStoreData()
    ready()
    assertEquals(cid, contact().second)
    assertTrue(chats.sealEnter(cid, s, "nuvola", sd).ok().match)
    // La chiave serve ai messaggi vecchi; il sigillo resta tolto: richiuso qui, i messaggi partono come sempre.
    chats.sealForget(cid).ok()
    chats.send(cid, mid(), ChatBody("di nuovo in chiaro")).ok()
  }

  @Test
  fun `S15 una proposta in corso - niente parte in chiaro, per chi propone e per chi riceve (D-99)`() = scenario {
    ready()
    val (_, cid) = contact()
    val (_, other) = contact()
    chats.sealBegin(cid, "nuvola").ok()
    assertEquals(ChatRefusal.NOT_READY, chats.send(cid, mid(), ChatBody("in chiaro?")).refusal())
    if (AccountChatCapabilities.FILES in h.capabilities) {
      val draft = ChatFileDraft(cid, mid(), ChatFileKind.FILE, "compiti.pdf", "application/pdf", 4)
      assertEquals(ChatRefusal.NOT_READY, chats.prepareFile(draft).refusal())
    }
    scene.peerProposesSeal(other, "la sua parola")
    assertEquals(ChatRefusal.NOT_READY, chats.send(other, mid(), ChatBody("in chiaro?")).refusal())
    // «Annulla»: la proposta finisce e i messaggi tornano a partire in chiaro.
    chats.sealRemove(cid).ok()
    chats.send(cid, mid(), ChatBody("di nuovo in chiaro")).ok()
  }

  @Test
  fun `S16 un messaggio in chiaro dove la chat e' sigillata - la prova si rimanda, al piu' una volta l'ora`() = scenario {
    ready()
    val (pid, cid) = contact()
    val s = scene.peerProposesSeal(cid, "nuvola")
    assertTrue(chats.sealEnter(cid, s, "nuvola").ok().match)
    assertEquals(1, scene.sealLog.count { it == "ok:$s" })
    scene.incoming(cid, pid, "in chiaro")
    drain()
    assertEquals("il richiamo", 2, scene.sealLog.count { it == "ok:$s" })
    scene.incoming(cid, pid, "ancora in chiaro")
    drain()
    assertEquals("non due volte nella stessa ora", 2, scene.sealLog.count { it == "ok:$s" })
    h.clock.advanceSeconds(3_600)
    scene.incoming(cid, pid, "dopo un'ora")
    drain()
    assertEquals(3, scene.sealLog.count { it == "ok:$s" })
  }

  @Test
  fun `S17 dopo l'attivazione la mia proposta si rimanda uguale, fino a 3 volte, una al giorno`() = scenario {
    ready()
    val (_, cid) = contact()
    val s = chats.sealBegin(cid, "nuvola").ok().s
    scene.peerAcceptsSeal(cid, "nuvola")
    assertEquals("active", drain().filterIsInstance<ChatItem.Seal>().single().event)
    repeat(5) { h.clock.advanceDays(1) }
    assertEquals("la proposta e tre echi", 4, scene.sealLog.count { it == "proposta:$s" })
    assertTrue(drain().filterIsInstance<ChatItem.Seal>().isEmpty())
  }

  @Test
  fun `S18 il via di Togli si rimanda fino a 3 volte, uno al giorno`() = scenario {
    ready()
    val (_, cid) = contact()
    val s = chats.sealBegin(cid, "nuvola").ok().s
    scene.peerAcceptsSeal(cid, "nuvola")
    chats.sealRemove(cid).ok()
    assertEquals(1, scene.sealLog.count { it == "via:$s" })
    repeat(5) { h.clock.advanceDays(1) }
    assertEquals(4, scene.sealLog.count { it == "via:$s" })
    chats.send(cid, mid(), ChatBody("in chiaro")).ok()
  }

  @Test
  fun `S19 un file preparato prima di una proposta non parte in chiaro, e un commit gia' fatto risponde uguale (D-99)`() = scenario {
    ready()
    if (AccountChatCapabilities.FILES !in h.capabilities) return@scenario
    val (_, cid) = contact()
    val bytes = "compiti".toByteArray()
    val sha = sha256(bytes)
    val size = bytes.size.toLong()
    val sent = chats.prepareFile(ChatFileDraft(cid, mid(), ChatFileKind.FILE, "prima.pdf", "application/pdf", size)).ok()
    chats.write(sent.ticket) { it.write(bytes) }.ok()
    assertEquals(ChatDeliveryState.QUEUED, chats.commitFile(sent.ref, sent.attempt, size, sha).ok())
    val held = chats.prepareFile(ChatFileDraft(cid, mid(), ChatFileKind.FILE, "dopo.pdf", "application/pdf", size)).ok()
    chats.write(held.ticket) { it.write(bytes) }.ok()
    chats.sealBegin(cid, "nuvola").ok()
    assertEquals(ChatRefusal.NOT_READY, chats.commitFile(held.ref, held.attempt, size, sha).refusal())
    // La risposta del primo `commit` persa: ripetuto, risponde come allora.
    assertEquals(ChatDeliveryState.QUEUED, chats.commitFile(sent.ref, sent.attempt, size, sha).ok())
  }

  @Test
  fun `S20 un messaggio in chiaro dove la chat e' sigillata porta unsealed true, gli altri no`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incoming(cid, pid, "prima del sigillo")
    assertFalse(drain().filterIsInstance<ChatItem.Message>().single().unsealed)
    val s = scene.peerProposesSeal(cid, "nuvola")
    assertTrue(chats.sealEnter(cid, s, "nuvola").ok().match)
    drain()
    scene.incoming(cid, pid, "in chiaro")
    assertTrue(drain().filterIsInstance<ChatItem.Message>().single().unsealed)
    scene.incomingSealed(cid, pid, s, "sigillato")
    assertFalse(drain().filterIsInstance<ChatItem.Message>().single().unsealed)
  }

  @Test
  fun `S21 un messaggio sigillato senza la proposta - voce waiting senza sd, e Togli la chiude`() = scenario {
    ready()
    val (pid, cid) = contact()
    val s = PampaBase64.encode(ByteArray(16) { (it * 7 + 3).toByte() })
    scene.incomingSealed(cid, pid, s, "prima della proposta")
    val waiting = drain().filterIsInstance<ChatItem.Seal>().single()
    assertEquals(ChatWire.SealEvent.WAITING, waiting.event)
    assertEquals(s, waiting.s)
    assertNull(waiting.sd)
    assertEquals(ChatRefusal.NOT_READY, chats.send(cid, mid(), ChatBody("in chiaro?")).refusal())
    chats.sealRemove(cid).ok()
    val end = drain().filterIsInstance<ChatItem.Seal>().single()
    assertEquals(s, end.s)
    assertTrue(end.event, end.event == ChatWire.SealEvent.REMOVED || end.event == ChatWire.SealEvent.CANCELLED)
    chats.send(cid, mid(), ChatBody("di nuovo in chiaro")).ok()
  }

  @Test
  fun `S22 il descrittore tolto di un sigillo gia' noto qui porta il via`() = scenario {
    ready()
    val (_, cid) = contact()
    val s = chats.sealBegin(cid, "nuvola").ok().s
    scene.peerAcceptsSeal(cid, "nuvola")
    val active = drain().filterIsInstance<ChatItem.Seal>().single { it.s == s }.sd!!
    chats.sealRemove(cid).ok()
    val removed = drain().filterIsInstance<ChatItem.Seal>().last { it.s == s }.sd!!
    // Un telefono nuovo: Mail ripristina prima col descrittore vecchio (attivo), poi con quello dell'ultima voce.
    scene.wipeStoreData()
    ready()
    assertEquals(cid, contact().second)
    assertTrue(chats.sealEnter(cid, s, "nuvola", active).ok().match)
    assertEquals("active", drain().filterIsInstance<ChatItem.Seal>().last { it.s == s }.event)
    h.clock.advanceSeconds(2)
    assertTrue(chats.sealEnter(cid, s, "nuvola", removed).ok().match)
    assertEquals("removed", drain().filterIsInstance<ChatItem.Seal>().last { it.s == s }.event)
    chats.sealForget(cid).ok()
    chats.send(cid, mid(), ChatBody("di nuovo in chiaro")).ok()
  }

  @Test
  fun `S23 il descrittore attivo di un sigillo gia' noto qui come proposto lo attiva`() = scenario {
    ready()
    val (_, cid) = contact()
    val start = chats.sealBegin(cid, "nuvola").ok()
    scene.peerAcceptsSeal(cid, "nuvola")
    val active = drain().filterIsInstance<ChatItem.Seal>().single { it.s == start.s }.sd!!
    scene.wipeStoreData()
    ready()
    assertEquals(cid, contact().second)
    // Prima col descrittore della risposta a `begin` (proposto): il sigillo qui è noto, e aspetta.
    assertTrue(chats.sealEnter(cid, start.s, "nuvola", start.sd).ok().match)
    assertEquals(ChatRefusal.NOT_READY, chats.send(cid, mid(), ChatBody("in chiaro?")).refusal())
    h.clock.advanceSeconds(2)
    assertTrue(chats.sealEnter(cid, start.s, "nuvola", active).ok().match)
    assertEquals("active", drain().filterIsInstance<ChatItem.Seal>().last { it.s == start.s }.event)
    chats.sealForget(cid).ok()
    assertEquals(ChatRefusal.NEEDS_WORD, chats.send(cid, mid(), ChatBody("in chiaro?")).refusal())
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
