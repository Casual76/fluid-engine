package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatBody
import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.SealRite
import dev.antigravity.fluidengine.account.chat.SealRite.Facts
import dev.antigravity.fluidengine.account.chat.SealRite.Shown
import kotlinx.coroutines.runBlocking

/**
 * F8.115c · Il banco esaustivo ([RiteBench]) sul **finto della Chat**: quattro [FakeChatStore], uno per dispositivo,
 * coi gesti attraverso la facciata di Mail ([dev.antigravity.fluidengine.account.chat.PampaChats]) e le buste del rito
 * passate dal banco. Il finto usa la stessa macchina dello Store vero: qui si prova la colla (le voci, le chiavi, i
 * tentativi, il descrittore, il giro).
 *
 * Con [giro] spento (di serie) il giro del rito parte solo agli scatti del banco, come nella macchina: gli stessi passi
 * danno gli stessi stati, e il conto degli stati è lo stesso. Acceso, il finto fa il giro anche all'inizio di ogni
 * chiamata, come fa sempre fuori dal banco: più stati, le stesse garanzie.
 */
internal class FintoRite(private val giro: Boolean = false) : RiteBackend {
  override var now = RiteBench.START
  private val out = ArrayList<RiteItem>()
  private val devs = RiteBench.DEVICES.map { Dev(it) }
  override val devices: List<RiteDevice> get() = devs

  override fun name(n: Int) = "s%02d".format(n)

  override fun drain(): List<RiteItem> {
    for (d in devs) d.collect()
    return ArrayList(out).also { out.clear() }
  }

  private inner class Dev(override val id: String) : RiteDevice {
    val me = RiteBench.person(id)
    val h = FakeChatHarness()
    val store = h.store
    val said = ArrayList<Shown>()
    var nextName: String? = null
    val cid: String

    init {
      runBlocking {
        h.scene.signIn()
        h.scene.grant()
        h.chats.hello()
      }
      cid = h.scene.cidOf(h.scene.addContact(if (me == 'A') "Bruno" else "Ada"))
      store.riteTiming = RiteBench.TIMING
      store.riteClock = { now }
      store.riteNames = { checkNotNull(nextName) { "nome del sigillo non dato" } }
      store.riteNotices = { s, event -> said += Shown(s, event) }
      store.riteGiroOnCall = giro
    }

    fun emit(env: RiteEnvelope) {
      for (d in RiteBench.DEVICES) if (d != id) out += RiteItem(env, d)
    }

    /** Le buste del rito che il finto ha mandato. */
    fun collect() {
      val sent = synchronized(store) { ArrayList(store.riteSent).also { store.riteSent.clear() } }
      for (x in sent) emit(RiteEnvelope(x.kind, x.s, me, if (x.kind == 'V') 0 else x.at, x.genuine))
    }

    fun shown(): Shown? = synchronized(store) { store.people().rites[cid]?.shown }

    override fun facts(): Map<String, Facts> = synchronized(store) { store.riteFacts(cid) }

    override fun keys(): Set<String> = synchronized(store) { store.people().sealKeys.filter { it in store.riteFacts(cid) }.toSet() }

    override fun extra(): String = synchronized(store) {
      val seals = store.people().rites[cid]?.seals?.values.orEmpty()
      val okAt = seals.filter { it.okAt != 0L }.associate { it.s to it.okAt }
      val okFalse = seals.filter { it.okAt != 0L && !it.okGenuine }.map { it.s }.sorted()
      val claims = seals.filter { it.claims.isNotEmpty() }.associate { it.s to it.claims.toSet() }
      "${shown()} ${okAt.toSortedMap()} ${claims.toSortedMap()} $okFalse"
    }

    override fun check(): RiteSend = synchronized(store) {
      try {
        store.sealSendCheck(cid)
        if (store.sealState(cid) is SealRite.State.Active) RiteSend.SEALED else RiteSend.OPEN
      } catch (r: Refusal) {
        if (r.reason == "needs_word") RiteSend.NEEDS_WORD else RiteSend.WAITING
      }
    }

    override fun begin(name: String) {
      nextName = name
      val before = said.size
      val r = runBlocking { h.chats.sealBegin(cid, RiteBench.word(name)) }
      if (r is ChatResult.Ok) said.add(before, Shown(r.value.s, SealRite.PROPOSED))
    }

    override fun enter() {
      val sh = shown() ?: return
      if (sh.event != SealRite.PROPOSED) return
      runBlocking { h.chats.sealEnter(cid, sh.s, RiteBench.word(sh.s)) }
    }

    override fun remove() {
      runBlocking { h.chats.sealRemove(cid) }
    }

    override fun forget() {
      runBlocking { h.chats.sealForget(cid) }
    }

    override fun reboot() = h.scene.restartStore()

    override fun send() {
      val st = synchronized(store) { store.sealState(cid) }
      val r = runBlocking { h.chats.send(cid, ProvaMail.newMid(), ChatBody("ciao")) }
      if (r !is ChatResult.Ok) return
      emit(if (st is SealRite.State.Active) RiteEnvelope('M', st.s, me, now) else RiteEnvelope('C', null, me, now))
    }

    override fun lie(s: String) = emit(RiteEnvelope('M', s, me, now, genuine = false))

    override fun lieOk(s: String) = emit(RiteEnvelope('K', s, me, now, genuine = false))

    override fun descriptor(): RiteDescriptor? {
      synchronized(store) {
        val rite = store.people().rites[cid] ?: return null
        val s = rite.shown?.s ?: return null
        val seal = rite.seals.getValue(s)
        val f = seal.facts
        // Una voce `waiting` di un sigillo senza proposta non ha descrittore.
        if (f.author == null) return null
        val author = if (f.author == SealRite.Who.ME) me else RiteBench.other(me)
        return RiteDescriptor(s, author, f.born!!, SealRite.descriptorState(rite.facts(), s, now, RiteBench.TIMING), store.sealDescriptor(rite, seal))
      }
    }

    override fun wipe() = store.riteLoad(null)

    override fun restore(d: RiteDescriptor) {
      runBlocking { h.chats.sealEnter(cid, d.s, RiteBench.word(d.s), d.data as String) }
    }

    override fun receive(item: RiteItem) = synchronized(store) {
      val e = item.env
      store.riteArrive(cid, e.kind, e.s ?: "", e.by == me, e.at, e.s?.let { RiteBench.word(it) } ?: "", e.genuine)
    }

    override fun tick() = synchronized(store) { store.pumpSeals() }

    override fun notices(): List<Shown> {
      // La coda di Mail del finto non serve al banco: si svuota, perché non cresca ramo dopo ramo.
      synchronized(store) { store.disk.queue?.items?.clear() }
      return ArrayList(said).also { said.clear() }
    }

    override fun save(): Any = store.riteSave()

    override fun load(saved: Any) {
      store.riteLoad(saved)
      synchronized(store) { store.riteSent.clear() }
      said.clear()
    }
  }
}
