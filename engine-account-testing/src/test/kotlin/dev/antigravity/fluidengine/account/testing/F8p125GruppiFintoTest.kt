package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.ChatWire
import java.lang.reflect.InvocationTargetException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.125 (M-121, M-22 di Pampa Mail) · Le forme nuove dei gruppi sul motore finto, una prova per forma, **lette come le
 * vede Mail sul filo** (`chats.raw`): così la classe si compila anche sulla base, e lì cade sulle forme vecchie. I
 * comandi di scena nuovi si chiamano per nome ([scene]): sulla base mancano, e la prova cade dicendolo. Gli scenari
 * con le API scritte sono nel corredo (`ChatGroupsContract`, P13).
 */
class F8p125GruppiFintoTest {
  private lateinit var h: FakeChatHarness
  private val store get() = h.store
  private val day = FakeChatClock.DAY
  private lateinit var me: String

  @Before
  fun ready() {
    h = FakeChatHarness()
    h.scene.signIn()
    h.scene.grant()
    val hello = runBlocking { h.chats.hello() }
    me = ((hello as ChatResult.Ok).value.me ?: error("manca me")).pid
  }

  @After
  fun inShape() {
    assertEquals("risposte fuori forma", emptyList<String>(), h.violations())
  }

  // ── Gli aiuti: il filo come lo vede Mail ──────────────────────────────────────────────────────────────────────────

  private fun json(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(pairs.associate { (k, v) -> k to el(v) })

  private fun el(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is List<*> -> JsonArray(v.map(::el))
    else -> error("tipo $v")
  }

  private fun call(method: String, body: JsonObject): ChatResult<JsonObject> = runBlocking { h.chats.raw(method, body) }

  private fun ok(method: String, vararg pairs: Pair<String, Any?>): JsonObject {
    val r = call(method, json(*pairs))
    return (r as? ChatResult.Ok)?.value ?: throw AssertionError("$method: atteso Ok, arrivato $r")
  }

  /** Il motivo di un «no» come l'ha scritto lo Store. */
  private fun no(method: String, vararg pairs: Pair<String, Any?>): String {
    val r = call(method, json(*pairs))
    return (r as? ChatResult.Refused)?.wire ?: throw AssertionError("$method: atteso un no, arrivato $r")
  }

  /** Ritira e conferma tutto: le voci come JSON. */
  private fun drain(): List<JsonObject> {
    val all = ArrayList<JsonObject>()
    while (true) {
      val page = ok(ChatWire.PULL, "max" to 100)
      val items = (page["items"] as JsonArray).map { it as JsonObject }
      if (items.isEmpty()) return all
      all += items
      ok(ChatWire.ACK, "queue" to page.s("queue"), "upTo" to items.maxOf { it.l("seq")!! })
      if (page["more"]?.let { (it as JsonPrimitive).booleanOrNull } != true) return all
    }
  }

  private fun groupItems() = drain().filter { it.s("kind") == ChatWire.Kind.GROUP }

  /** I gruppi della rubrica, tutte le pagine. */
  private fun groups(): List<JsonObject> {
    val all = ArrayList<JsonObject>()
    var after: String? = null
    while (true) {
      val page = ok(ChatWire.CONTACTS, *listOfNotNull(after?.let { "after" to it }).toTypedArray())
      all += (page["groups"] as JsonArray).map { it as JsonObject }
      after = page.s("after") ?: return all
    }
  }

  private fun group(cid: String): JsonObject? = groups().firstOrNull { it.s("cid") == cid }

  private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
  private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
  private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
  private fun JsonObject.o(k: String) = this[k] as? JsonObject
  private fun List<JsonObject>.events() = map { it.s("event") }

  /** Un comando di scena per nome, con tutti i suoi argomenti: sulla base i comandi nuovi non ci sono. */
  private fun scene(name: String, vararg args: Any?): Any? {
    val m = FakeChatStore::class.java.methods.firstOrNull { it.name == name && it.parameterCount == args.size }
      ?: throw AssertionError("il finto non ha il comando di scena $name con ${args.size} argomenti")
    return try {
      m.invoke(store, *args)
    } catch (e: InvocationTargetException) {
      throw e.targetException
    }
  }

  /** Un gruppo con [admins] oltre a me (o senza di me) e il protetto [protectedPid] ([ChatRef.ME] = io). */
  private fun groupOf(members: List<String>, iAmAdmin: Boolean, admins: List<String>, protectedPid: String?): String =
    scene("addGroup", "4F", members, iAmAdmin, admins, protectedPid) as String

  private fun op() = ProvaMail.newMid()

  // ── Le prove ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `un gesto risponde pending, poi le voci pending, il fatto con op e done`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    drain()
    val op = op()
    assertEquals("pending", ok(ChatWire.GROUP_RENAME, "cid" to gcid, "op" to op, "name" to "4F gita").s("state"))
    val items = groupItems()
    assertEquals(listOf("pending", "renamed", "done"), items.events())
    assertTrue("ogni voce del mio gesto porta op", items.all { it.s("op") == op })
    assertEquals("done", ok(ChatWire.GROUP_RENAME, "cid" to gcid, "op" to op, "name" to "4F gita").s("state"))
  }

  @Test
  fun `la rubrica dei gruppi ha iAdmin, managing come oggetto e protected, senza holder`() {
    val marco = store.addContact("Marco")
    val gcid = store.addGroup("4F", listOf(marco))
    val g = group(gcid)!!
    assertNull("holder è tolto", g["holder"])
    assertEquals(true, g.b("iAdmin"))
    assertEquals("ok", g.o("managing")?.s("state"))
    assertEquals(me, g.s("protected"))
    assertNull(g["removed"])
  }

  @Test
  fun `il protetto non si toglie, né dal gruppo né dal ruolo - protected subito`() {
    val pia = store.addContact("Pia")
    val gcid = groupOf(listOf(pia, store.addContact("Marco")), iAmAdmin = true, admins = listOf(pia), protectedPid = pia)
    assertEquals("protected", no(ChatWire.GROUP_REMOVE, "cid" to gcid, "op" to op(), "pids" to listOf(pia)))
    assertEquals("protected", no(ChatWire.GROUP_ADMIN, "cid" to gcid, "op" to op(), "pid" to pia, "on" to false))
  }

  @Test
  fun `chat group protect passa la protezione, e spenta non si riaccende`() {
    val bruno = store.addContact("Bruno")
    val gcid = groupOf(listOf(bruno), iAmAdmin = true, admins = listOf(bruno), protectedPid = ChatRef.ME)
    drain()
    assertEquals("pending", ok("chat.group.protect", "cid" to gcid, "op" to op(), "pid" to bruno).s("state"))
    val passed = groupItems().single { it.s("event") == "protected" }
    assertEquals(bruno, passed.s("target"))
    assertEquals(bruno, group(gcid)!!.s("protected"))
    assertEquals("protected", no("chat.group.protect", "cid" to gcid, "op" to op(), "pid" to null))
  }

  @Test
  fun `l'undicesimo amministratore risponde too_many`() {
    val nine = (1..9).map { store.addContact("Admin $it") }
    val other = store.addContact("Undici")
    val gcid = groupOf(nine + other, iAmAdmin = true, admins = nine, protectedPid = ChatRef.ME)
    assertEquals("too_many", no(ChatWire.GROUP_ADMIN, "cid" to gcid, "op" to op(), "pid" to other, "on" to true))
  }

  @Test
  fun `il gesto si ricontrolla quando parte - stale e protected`() {
    val x = store.addContact("Ics")
    val y = store.addContact("Ipsilon")
    val pia = store.addContact("Pia")
    val gcid = groupOf(listOf(x, y, pia), iAmAdmin = true, admins = listOf(pia), protectedPid = pia)
    drain()
    store.serverDown(true)
    val toX = op()
    assertEquals("pending", ok(ChatWire.GROUP_ADMIN, "cid" to gcid, "op" to toX, "pid" to x, "on" to true).s("state"))
    val removeY = op()
    assertEquals("pending", ok(ChatWire.GROUP_REMOVE, "cid" to gcid, "op" to removeY, "pids" to listOf(y)).s("state"))
    store.removeMember(gcid, x)
    scene("setAdmin", gcid, y, true)
    scene("passProtection", gcid, y)
    store.serverDown(false)
    val refused = groupItems().filter { it.s("event") == "refused" }.associateBy { it.s("op") }
    assertEquals("stale", refused[toX]?.s("why"))
    assertEquals("protected", refused[removeY]?.s("why"))
  }

  @Test
  fun `conflict - si rifà fino a 5 volte, poi refused con conflict`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    drain()
    scene("groupConflicts", gcid, 4)
    val passes = op()
    ok(ChatWire.GROUP_RENAME, "cid" to gcid, "op" to passes, "name" to "Quattro")
    assertTrue(groupItems().any { it.s("event") == "done" && it.s("op") == passes })
    scene("groupConflicts", gcid, 5)
    val fails = op()
    ok(ChatWire.GROUP_RENAME, "cid" to gcid, "op" to fails, "name" to "Cinque")
    val refused = groupItems().single { it.s("event") == "refused" }
    assertEquals(fails, refused.s("op"))
    assertEquals("conflict", refused.s("why"))
  }

  @Test
  fun `il ruolo tolto mentre il gesto aspetta - refused con not_admin`() {
    val bruno = store.addContact("Bruno")
    val gcid = groupOf(listOf(bruno), iAmAdmin = true, admins = listOf(bruno), protectedPid = bruno)
    drain()
    store.serverDown(true)
    val op = op()
    ok(ChatWire.GROUP_RENAME, "cid" to gcid, "op" to op, "name" to "Nuovo")
    scene("setAdmin", gcid, ChatRef.ME, false)
    store.serverDown(false)
    val items = groupItems()
    assertEquals("not_admin", items.single { it.s("event") == "refused" }.s("why"))
    assertEquals(false, group(gcid)!!.b("iAdmin"))
    assertEquals("not_admin", no(ChatWire.GROUP_RENAME, "cid" to gcid, "op" to op(), "name" to "Ancora"))
  }

  @Test
  fun `rinuncia al ruolo con soli amministratori gone - last_admin`() {
    val pia = store.addContact("Pia")
    val gcid = groupOf(listOf(pia, store.addContact("Marco")), iAmAdmin = true, admins = listOf(pia), protectedPid = pia)
    store.gone(pia)
    store.advance(day + 1)
    assertEquals("last_admin", no(ChatWire.GROUP_ADMIN, "cid" to gcid, "op" to op(), "pid" to me, "on" to false))
  }

  @Test
  fun `tolto - removed con until, fuori dall'elenco attivo, poi restored coi messaggi tenuti`() {
    val marco = store.addContact("Marco")
    val gcid = store.addGroup("4F", listOf(marco))
    drain()
    store.removedFromGroup(gcid)
    val removed = groupItems().single()
    assertEquals("removed", removed.s("event"))
    assertEquals(me, removed.s("target"))
    val until = removed.l("until")
    assertEquals(store.clock.now + 7 * day, until)
    assertEquals(until, group(gcid)?.o("removed")?.l("until"))
    store.incoming(gcid, marco, "tenuto da parte")
    assertTrue(drain().none { it.s("kind") == ChatWire.Kind.MESSAGE })
    scene("restoredToGroup", gcid)
    val items = drain()
    assertEquals("restored", items.first { it.s("kind") == ChatWire.Kind.GROUP }.s("event"))
    assertEquals(1, items.count { it.s("kind") == ChatWire.Kind.MESSAGE })
    assertNull(group(gcid)!!["removed"])
  }

  @Test
  fun `alla scadenza removed senza until, poi più niente e mai restored`() {
    val marco = store.addContact("Marco")
    val gcid = store.addGroup("4F", listOf(marco))
    drain()
    store.removedFromGroup(gcid)
    store.incoming(gcid, marco, "buttato")
    store.advance(7 * day)
    val items = drain()
    val removed = items.filter { it.s("event") == "removed" }
    assertEquals(2, removed.size)
    assertNotNull(removed[0]["until"])
    assertNull(removed[1]["until"])
    assertTrue(items.none { it.s("kind") == ChatWire.Kind.MESSAGE })
    assertNull(group(gcid))
    scene("restoredToGroup", gcid)
    assertTrue(groupItems().isEmpty())
  }

  @Test
  fun `l'uscita provvisoria resta provvisoria dopo un riavvio e dopo un ripristino della rubrica`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    store.removedFromGroup(gcid)
    val until = group(gcid)?.o("removed")?.l("until")
    assertNotNull(until)
    store.restartStore()
    assertEquals(until, group(gcid)?.o("removed")?.l("until"))
    store.losePeopleState()
    assertEquals(until, group(gcid)?.o("removed")?.l("until"))
    store.advance(7 * day)
    store.losePeopleState()
    assertNull("un'uscita definitiva non torna dalla copia", group(gcid))
  }

  @Test
  fun `integrity con join toglie il gruppo di chi stava entrando`() {
    val ada = store.addContact("Ada")
    val gcid = scene("joinedGroup", "Classe", listOf(ada), listOf(ada), true) as String
    assertEquals("confirm", group(gcid)?.o("managing")?.s("why"))
    assertEquals("waiting", group(gcid)?.o("managing")?.s("state"))
    drain()
    scene("joinRefused", gcid)
    val integrity = groupItems().single()
    assertEquals("integrity", integrity.s("event"))
    assertEquals("join", integrity.s("what"))
    assertNull(group(gcid))
  }

  @Test
  fun `who in integrity token solo nella voce di chi ha la riga`() {
    val mara = store.addContact("Mara")
    val bea = store.addContact("Bea")
    val gcid = groupOf(listOf(mara, bea), iAmAdmin = true, admins = listOf(mara), protectedPid = ChatRef.ME)
    drain()
    scene("tokenSpoiled", gcid, mara, bea)
    assertTrue("la riga di Bea la controlla solo Bea", groupItems().isEmpty())
    scene("tokenSpoiled", gcid, mara, ChatRef.ME)
    val token = groupItems().single()
    assertEquals("integrity", token.s("event"))
    assertEquals("token", token.s("what"))
    assertEquals(mara, token.s("who"))
    @Suppress("UNCHECKED_CAST")
    val acts = scene("getGroupActs") as List<String>
    assertTrue(acts.last().startsWith(gcid) && "gettone" in acts.last())
  }

  @Test
  fun `il server non mi vede amministratore - why server, i gesti aspettano e poi partono`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    drain()
    scene("serverSeesMeAdmin", gcid, false)
    assertEquals("server", groupItems().single { it.s("event") == "integrity" }.s("what"))
    assertEquals("stopped", group(gcid)?.o("managing")?.s("state"))
    assertEquals("server", group(gcid)?.o("managing")?.s("why"))
    val op = op()
    assertEquals("pending", ok(ChatWire.GROUP_RENAME, "cid" to gcid, "op" to op, "name" to "Aspetta").s("state"))
    assertEquals(listOf("pending"), groupItems().events())
    scene("serverSeesMeAdmin", gcid, true)
    assertEquals(listOf("resumed", "renamed", "done"), groupItems().events())
    assertEquals("ok", group(gcid)?.o("managing")?.s("state"))
  }

  @Test
  fun `la ripresa - changed e why confirm, la conferma fa partire i gesti, la base buttata`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    drain()
    scene("groupChanged", gcid)
    assertEquals(listOf("changed"), groupItems().events())
    assertEquals("confirm", group(gcid)?.o("managing")?.s("why"))
    val op = op()
    assertEquals("pending", ok(ChatWire.GROUP_RENAME, "cid" to gcid, "op" to op, "name" to "Dopo").s("state"))
    assertEquals(listOf("pending"), groupItems().events())
    scene("groupConfirmed", gcid)
    assertEquals(listOf("resumed", "renamed", "done"), groupItems().events())
    scene("groupChanged", gcid)
    scene("groupBaseDiscarded", gcid)
    val items = groupItems()
    assertEquals(listOf("changed", "integrity", "changed", "resumed"), items.events())
    assertEquals("act", items[1].s("what"))
  }

  @Test
  fun `Nomina e passa - il protetto unico amministratore esce con un atto solo`() {
    val marco = store.addContact("Marco")
    val gcid = store.addGroup("4F", listOf(marco, store.addContact("Luca")))
    drain()
    assertEquals("bad_request", no(ChatWire.GROUP_LEAVE, "cid" to gcid, "successor" to "nessuno"))
    ok(ChatWire.GROUP_LEAVE, "cid" to gcid, "successor" to marco)
    assertEquals(listOf("left"), groupItems().events())
    @Suppress("UNCHECKED_CAST")
    val acts = scene("getGroupActs") as List<String>
    val last = acts.last()
    assertTrue(last, last.startsWith(gcid) && "nomina:$marco" in last && "protezione:$marco" in last && "esce" in last)
    assertNull(group(gcid))
  }

  @Test
  fun `l'esito che non si sa - unknown, e senza rete per 7 giorni expired`() {
    val a = store.addGroup("A", listOf(store.addContact("Marco")))
    val b = store.addGroup("B", listOf(store.addContact("Luca")))
    drain()
    store.serverDown(true)
    val lost = op()
    ok(ChatWire.GROUP_RENAME, "cid" to a, "op" to lost, "name" to "Persa")
    val late = op()
    ok(ChatWire.GROUP_RENAME, "cid" to b, "op" to late, "name" to "Tardi")
    scene("filaLost", a)
    store.advance(7 * day + 1)
    val refused = groupItems().filter { it.s("event") == "refused" }.associateBy { it.s("op") }
    assertEquals("unknown", refused[lost]?.s("why"))
    assertEquals("expired", refused[late]?.s("why"))
  }

  @Test
  fun `paused e resumed, e managing segue l'ultimo evento`() {
    val ada = store.addContact("Ada")
    val gcid = store.addGroup("4F", listOf(ada), false)
    drain()
    store.groupPaused(gcid, true)
    assertEquals(listOf("paused"), groupItems().events())
    val managing = group(gcid)!!.o("managing")!!
    assertEquals("waiting", managing.s("state"))
    assertEquals("admins", managing.s("why"))
    assertNotNull(managing.l("since"))
    assertEquals(false, group(gcid)!!.b("iAdmin"))
    store.groupPaused(gcid, false)
    assertEquals(listOf("resumed"), groupItems().events())
    assertEquals("ok", group(gcid)!!.o("managing")!!.s("state"))
  }

  @Test
  fun `un atto che non torna dà integrity act con who, due file provate fermano la gestione`() {
    val mara = store.addContact("Mara")
    val gcid = groupOf(listOf(mara), iAmAdmin = true, admins = listOf(mara), protectedPid = ChatRef.ME)
    drain()
    scene("actRejected", gcid, mara)
    val act = groupItems().single()
    assertEquals("act", act.s("what"))
    assertEquals(mara, act.s("who"))
    scene("groupSplit", gcid, false)
    assertEquals("stuck", groupItems().single().s("what"))
    assertEquals("ok", group(gcid)!!.o("managing")!!.s("state"))
    scene("groupSplit", gcid, true)
    assertEquals("forked", groupItems().single().s("what"))
    assertEquals("integrity", group(gcid)!!.o("managing")!!.s("why"))
    assertEquals("stopped", group(gcid)!!.o("managing")!!.s("state"))
  }

  @Test
  fun `la rotazione che tarda - managing waiting con why rotation`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    scene("rotationPending", gcid, true)
    assertEquals("rotation", group(gcid)!!.o("managing")!!.s("why"))
    scene("rotationPending", gcid, false)
    assertEquals("ok", group(gcid)!!.o("managing")!!.s("state"))
  }

  @Test
  fun `chat group holder non c'è più`() {
    val gcid = store.addGroup("4F", listOf(store.addContact("Marco")))
    assertFalse("chat.group.holder" in ChatWire.METHODS)
    val r = call("chat.group.holder", json("cid" to gcid, "op" to op(), "pid" to me))
    assertEquals(ChatResult.FeatureAbsent, r)
  }
}
