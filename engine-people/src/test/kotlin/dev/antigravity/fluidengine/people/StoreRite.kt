package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.SealRite
import dev.antigravity.fluidengine.account.chat.SealRite.Facts
import dev.antigravity.fluidengine.account.chat.SealRite.Shown
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealKdf
import dev.antigravity.fluidengine.account.crypto.SealDerivations
import dev.antigravity.fluidengine.account.testing.RiteBackend
import dev.antigravity.fluidengine.account.testing.RiteBench
import dev.antigravity.fluidengine.account.testing.RiteDescriptor
import dev.antigravity.fluidengine.account.testing.RiteDevice
import dev.antigravity.fluidengine.account.testing.RiteEnvelope
import dev.antigravity.fluidengine.account.testing.RiteItem
import dev.antigravity.fluidengine.account.testing.RiteSend
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/**
 * F8.115c · Il banco esaustivo ([RiteBench]) sullo **Store vero**: quattro [PeopleChatSeals] (Ada e Bruno, due
 * dispositivi ciascuno) sopra il server finto delle persone, con le buste vere (PMX1 all'altra persona, CDXB per la
 * copia ai miei), le prove vere e il file vero, cifrato. Il banco ritira le buste da ogni dispositivo e le passa in ogni
 * ordine, con perdite e doppioni; ogni ramo riparte dal file salvato, con uno Store nuovo (è anche la prova del
 * riavvio). Argon2id è sostituito da un'impronta: i tempi di Argon2id li provano le prove dello Store.
 */
internal class StoreRite : RiteBackend {
  private val server = FakePeopleServer()
  private val ada = BenchPerson(server, "Ada", deviceCount = 2, config = SEALS_ON)
  private val bruno = BenchPerson(server, "Bruno", deviceCount = 2, config = SEALS_ON)

  init {
    befriendForSeals(ada, bruno)
    runBlocking {
      for (d in ada.devices.drop(1)) d.client.pickup()
      for (d in bruno.devices.drop(1)) d.client.pickup()
      for (p in listOf(ada, bruno)) for (d in p.devices) d.client.pickup()
    }
  }

  override var now = RiteBench.START

  /** F8.115d · Le buste di chi mente, per `mid`: nel banco sono «false» (una prova o un contenuto che non torna). */
  private val lies = HashSet<String>()
  private val devs = listOf(Dev("A1", ada.device(0), bruno), Dev("A2", ada.device(1), bruno), Dev("B1", bruno.device(0), ada), Dev("B2", bruno.device(1), ada))
  override val devices: List<RiteDevice> get() = devs

  /** 16 byte col numero nei primi 6 bit: il nome in base64 comincia con la lettera del numero, e l'ordine è quello. */
  override fun name(n: Int): String = PampaBase64.encode(ByteArray(PampaSeals.ID_BYTES).also { it[0] = (n shl 2).toByte() })

  /** Le buste mandate: ogni dispositivo ritira dalla sua casella, se c'è qualcosa di nuovo. */
  override fun drain(): List<RiteItem> {
    val out = ArrayList<RiteItem>()
    for (d in devs) {
      val box = server.mailboxes.getValue(d.bench.person.mailbox)
      if (box.next - 1 <= d.picked) continue
      val events = runBlocking { d.bench.client.pickup() }
      d.picked = box.next - 1
      for (e in events) d.classify(e)?.let { out += it }
    }
    return out
  }

  private inner class Dev(override val id: String, val bench: BenchDevice, val peer: BenchPerson) : RiteDevice {
    val me = RiteBench.person(id)
    val file = File(bench.dir, PeopleChatSeals.FILE_NAME)
    val said = ArrayList<Shown>()
    var picked = server.mailboxes.getValue(bench.person.mailbox).next - 1
    var nextName: String? = null
    var seals = make()
    val cid: String = PeopleChatIds(bench.client).directCid(bench.client.contact(peer.code)!!.card.root)

    fun make() = PeopleChatSeals(bench.client, file, bench.vault, DERIVATIONS, { SealKdf.LIGHT }, { now }, RiteBench.TIMING) { n ->
      said += Shown(n.s, n.event)
    }.also { it.newSealName = { checkNotNull(nextName) { "nome del sigillo non dato" } } }

    fun call(method: String, build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject =
      runBlocking { seals.handle(method, buildJsonObject { put("cid", cid); build() }) }

    override fun facts(): Map<String, Facts> = seals.factsOf(cid).first

    override fun keys(): Set<String> = facts().keys.filter { seals.isOpenHere(cid, it) }.toSet()

    override fun extra(): String = "${seals.factsOf(cid).second} ${seals.claimsOf(cid).toSortedMap()}"

    override fun check(): RiteSend = when (seals.sendCheck(cid)) {
      is PeopleChatSeals.SendCheck.Sealed -> RiteSend.SEALED
      PeopleChatSeals.SendCheck.NeedsWord -> RiteSend.NEEDS_WORD
      PeopleChatSeals.SendCheck.Waiting -> RiteSend.WAITING
      PeopleChatSeals.SendCheck.Open -> RiteSend.OPEN
    }

    override fun begin(name: String) {
      nextName = name
      val before = said.size
      val r = call(ChatWire.SEAL_BEGIN) { put("word", RiteBench.word(name)) }
      // La risposta a `begin` fa da voce `proposed` (prima delle voci di questo stesso `begin`).
      if (r.ok()) said.add(before, Shown(r.text("s"), SealRite.PROPOSED))
    }

    override fun enter() {
      val shown = seals.factsOf(cid).second ?: return
      if (shown.event != SealRite.PROPOSED) return
      call(ChatWire.SEAL_ENTER) { put("s", shown.s); put("word", RiteBench.word(shown.s)) }
    }

    override fun remove() {
      call(ChatWire.SEAL_REMOVE) {}
    }

    override fun forget() {
      call(ChatWire.SEAL_FORGET) {}
    }

    override fun reboot() {
      seals = make()
    }

    override fun send() = runBlocking {
      val inner = ChatTypes.messaggio(ChatTypes.newMid(), now, "ciao")
      when (seals.sendCheck(cid)) {
        is PeopleChatSeals.SendCheck.Sealed -> {
          val sealed = seals.sealOutgoing(cid, inner)
          bench.client.sendMessage(peer.code, sealed, copyToMyDevices = true)
          seals.flush()
        }
        PeopleChatSeals.SendCheck.Open -> {
          bench.client.sendMessage(peer.code, inner, copyToMyDevices = true)
          Unit
        }
        else -> Unit
      }
    }

    override fun lie(s: String) = runBlocking {
      // Un membro che mente: un contenuto chiuso con una chiave qualunque, per un sigillo che l'altro non ha accettato.
      val mid = ChatTypes.newMid()
      lies += mid
      val c = PampaSeals.closeContent(PampaCrypto.random(32), s, bench.person.mailbox, mid, "falso".toByteArray())
      bench.client.sendMessage(peer.code, ChatTypes.sigillato(mid, now, s, "testo", c), copyToMyDevices = true)
      Unit
    }

    override fun lieOk(s: String) = runBlocking {
      // Chi deve accettare mente: un «sì» con una prova che non viene dalla parola (sempre la stessa, così i rami si
      // riconoscono uguali).
      val mid = ChatTypes.newMid()
      lies += mid
      val chk = PampaCrypto.sha256("prova falsa|$s".toByteArray())
      bench.client.sendMessage(peer.code, ChatTypes.sigilloOk(mid, now, s, chk), copyToMyDevices = true)
      Unit
    }

    override fun descriptor(): RiteDescriptor? {
      val (f, shown) = seals.factsOf(cid)
      val s = shown?.s ?: return null
      val sd = seals.descriptorOf(cid) ?: return null
      val author = if (f.getValue(s).author == SealRite.Who.ME) me else RiteBench.other(me)
      return RiteDescriptor(s, author, f.getValue(s).born!!, SealRite.descriptorState(f, s, now, RiteBench.TIMING), sd)
    }

    override fun wipe() {
      seals.wipe()
      seals = make()
    }

    override fun restore(d: RiteDescriptor) {
      call(ChatWire.SEAL_ENTER) { put("s", d.s); put("word", RiteBench.word(d.s)); put("sd", d.data as String) }
    }

    override fun receive(item: RiteItem) {
      runBlocking { seals.receive(item.payload as PeopleEvent) }
    }

    override fun tick() = runBlocking { seals.pump() }

    override fun notices(): List<Shown> = ArrayList(said).also { said.clear() }

    override fun save(): Any = if (file.exists()) file.readBytes() else EMPTY

    override fun load(saved: Any) {
      val bytes = saved as ByteArray
      if (bytes === EMPTY) file.delete() else file.writeBytes(bytes)
      seals = make()
      said.clear()
    }

    /** Una busta ritirata, come busta del banco per questo dispositivo. */
    fun classify(e: PeopleEvent): RiteItem? {
      val (payload, mine) = when (e) {
        is PeopleEvent.Message -> e.payload to false
        is PeopleEvent.MyCopy -> e.payload to true
        else -> return null
      }
      val kind = when (ChatTypes.typeOf(payload)) {
        ChatTypes.SIGILLO_PROPOSTA -> 'P'
        ChatTypes.SIGILLO_OK -> 'K'
        ChatTypes.SIGILLO_VIA -> 'V'
        ChatTypes.SIGILLATO -> 'M'
        ChatTypes.MESSAGGIO -> 'C'
        else -> return null
      }
      val s = (payload["s"] as? JsonPrimitive)?.content
      val at = (payload["at"] as JsonPrimitive).long
      val by = if (mine) me else RiteBench.other(me)
      val genuine = ChatTypes.midOf(payload) !in lies
      return RiteItem(RiteEnvelope(kind, s, by, if (kind == 'V') 0 else at, genuine), id, e)
    }
  }

  private companion object {
    val EMPTY = ByteArray(0)

    /** Argon2id sostituito da un'impronta: stessa forma, nessun costo. */
    val DERIVATIONS = SealDerivations(stretch = { word, salt, _ -> PampaCrypto.sha256(word.toByteArray() + salt) })
  }
}
