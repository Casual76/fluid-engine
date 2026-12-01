package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatAlertOutcome
import dev.antigravity.fluidengine.account.chat.ChatAlertResult
import dev.antigravity.fluidengine.account.chat.ChatBody
import dev.antigravity.fluidengine.account.chat.ChatGrantState
import dev.antigravity.fluidengine.account.chat.ChatHello
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatMessageBody
import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatRefusal
import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.ChatWipe
import dev.antigravity.fluidengine.account.chat.PampaChats
import java.security.SecureRandom
import java.util.Base64

/**
 * **La piccola Mail di prova** (M-47, «È finita quando»): una Mail ridotta all'osso, scritta **solo** contro la facciata
 * [PampaChats], che fa le cose che il contratto chiede a Mail (§ 3.1, § 3.2, § 4.2, § 4.4, § 5.2): gli ordini di
 * cancellazione prima di tutto, l'archivio che si apre solo dopo un saluto vivo, il ritiro scritto in una transazione e
 * poi confermato, i doppioni fermati dal riferimento intero, gli invii ripetuti con lo stesso `mid`, la coda che cambia
 * nome, le notifiche da fare. Il corredo la usa per gli scenari «A» di § 8.2; a Mail mostra come si usa la facciata.
 *
 * Il [disk] è ciò che dura quando Mail viene uccisa: una `ProvaMail` nuova sullo stesso disco è Mail ripartita.
 */
class ProvaMail(private val chats: PampaChats, val disk: Disk = Disk(), private val now: () -> Long) {

  /** Il disco di Mail: archivi (uno per account e persona), notifiche da fare, righe negli avvisi. */
  class Disk {
    val archives = LinkedHashMap<String, Archive>()
    val notifications = ArrayList<Notification>()
    val warnings = ArrayList<String>()
    /** Gli account cancellati per un ordine dello Store, in ordine. */
    val wiped = ArrayList<String>()
  }

  /** L'archivio delle conversazioni di un account e di una persona (§ 4.1). Mai mischiati. */
  class Archive(val account: String, val persona: String) {
    val messages = LinkedHashMap<ChatRef, ChatMessageBody>()
    /** Stesso riferimento, contenuto diverso: vale il primo, il secondo va in diagnostica. */
    val conflicts = ArrayList<ChatRef>()
    var queue: String? = null
    var seq = 0L
    val sends = LinkedHashMap<String, Outgoing>()
    val gaps = ArrayList<ChatItem.Gap>()
    /** Le voci che questa Mail mette da parte (sconosciute), confermate lo stesso. */
    val asides = ArrayList<ChatItem>()
    val others = ArrayList<ChatItem>()
    /** Il profilo precedente («Ricomincia»): resta, in sola lettura. */
    var previous = false
  }

  /** Un mio messaggio: «in attesa» in Mail finché lo Store non l'ha preso, poi gli esiti dello Store. */
  class Outgoing(val mid: String, val cid: String, val body: ChatBody, val firstAt: Long) {
    var state: String = PENDING
    var reason: String? = null
  }

  /** Una notifica da fare, scritta nella stessa transazione del messaggio; mostrata una volta. */
  class Notification(val account: String, val queue: String, val seq: Long, val ref: ChatRef) {
    var shown = false
    var sound: Boolean? = null
  }

  enum class Zone { OPEN, READ_ONLY, CLOSED }

  /** Mail uccisa a metà (un gancio delle prove). */
  class Killed : RuntimeException("Mail uccisa")

  var zone = Zone.CLOSED
    private set
  /** La riga in cima alla zona, se c'è. */
  var line: String? = null
    private set
  var lastHello: ChatHello? = null
    private set
  private var openedThisRun = false
  private var current: Archive? = null

  /** Gancio: uccide Mail dopo la transazione del ritiro, prima di `chat.ack`. */
  var killAfterArchive = false
  /** Gancio: uccide Mail dopo aver confermato, prima di mostrare le notifiche. */
  var killAfterAck = false
  /** Gancio: uccide Mail a metà di una cancellazione, prima di `wipe.done`. */
  var killMidWipe = false

  /** L'archivio aperto adesso. */
  val archive: Archive? get() = current

  /** Avvio nuovo di Mail (§ 4.2): ordini di cancellazione, poi l'archivio solo dopo un saluto vivo. */
  suspend fun start(): Zone {
    openedThisRun = false
    current = null
    zone = Zone.CLOSED
    return refresh()
  }

  /** Un avviso `state`, `wiped` o `chat` con la zona chiusa: si saluta di nuovo. */
  suspend fun refresh(): Zone {
    when (val h = chats.hello()) {
      is ChatResult.Ok -> {
        lastHello = h.value
        runWipes(h.value.wipes)
        val v = h.value
        when {
          !v.signedIn -> close("Accedi con Pampa Store per vedere le tue conversazioni.")
          v.grant.state == ChatGrantState.NOT_ASKED -> close("Accendi la Chat")
          v.grant.state == ChatGrantState.DENIED -> close("Hai spento la Chat in Pampa Store.")
          !v.granted || v.account == null || v.persona == null -> close("Accendi la Chat")
          else -> openArchive(v.account!!, v.persona!!)
        }
      }
      ChatResult.StoreAbsent -> close("La Chat si usa con Pampa Store.")
      ChatResult.FeatureAbsent -> degrade("Aggiorna Pampa Store per scrivere e ricevere.")
      ChatResult.Uncertain, ChatResult.StaleReply -> degrade("Pampa Store non risponde. Riprovo…")
      is ChatResult.Refused -> when (h.reason) {
        ChatRefusal.CLIENT_TOO_OLD -> degrade("Aggiorna Pampa Mail per leggere i messaggi.")
        else -> close(h.wire)
      }
    }
    return zone
  }

  private fun close(why: String) {
    zone = Zone.CLOSED
    line = why
    current = null
  }

  /** Sola lettura solo se l'archivio era già aperto **in questo avvio** (§ 4.2, regola 3); se no resta chiuso. */
  private fun degrade(why: String) {
    line = why
    zone = if (openedThisRun && current != null) Zone.READ_ONLY else Zone.CLOSED
    if (zone == Zone.CLOSED) current = null
  }

  private fun openArchive(account: String, persona: String) {
    // «Ricomincia»: l'archivio della persona di prima resta, a parte e in sola lettura.
    for (a in disk.archives.values) if (a.account == account && a.persona != persona) a.previous = true
    current = disk.archives.getOrPut("$account|$persona") { Archive(account, persona) }
    zone = Zone.OPEN
    line = null
    openedThisRun = true
  }

  /** Gli ordini di cancellazione, **prima di tutto** (§ 4.4): solo i dati dell'account indicato, poi `wipe.done`. */
  private suspend fun runWipes(wipes: List<ChatWipe>) {
    for (w in wipes) {
      disk.archives.entries.removeAll { it.value.account == w.account }
      disk.notifications.removeAll { it.account == w.account }
      if (current?.account == w.account) current = null
      if (killMidWipe) {
        killMidWipe = false
        throw Killed()
      }
      if (chats.wipeDone(w.id) is ChatResult.Ok) disk.wiped += w.account
    }
  }

  /**
   * Ritira e conferma finché c'è (§ 3.2): pagina, transazione (voci, posizione, notifiche da fare), `chat.ack`, notifiche,
   * `chat.alert`. Ridà quante voci ha visto.
   */
  suspend fun sync(): Int {
    if (zone != Zone.OPEN) return 0
    var seen = 0
    finishNotifications()
    while (true) {
      val a = current ?: return seen
      val page = when (val r = chats.pull()) {
        is ChatResult.Ok -> r.value
        is ChatResult.Refused -> {
          if (r.reason == ChatRefusal.STALE_GRANT || r.reason == ChatRefusal.NOT_GRANTED || r.reason == ChatRefusal.SIGNED_OUT) refresh()
          return seen
        }
        ChatResult.StaleReply -> {
          refresh()
          return seen
        }
        else -> return seen
      }
      if (a.queue != null && a.queue != page.queue) queueChanged(a)
      // Una transazione sola: le voci, la posizione, le notifiche da fare.
      for (item in page.items) applyItem(a, page.queue, item)
      a.queue = page.queue
      page.lastSeq?.let { a.seq = maxOf(a.seq, it) }
      seen += page.items.size
      if (killAfterArchive) {
        killAfterArchive = false
        throw Killed()
      }
      val last = page.lastSeq ?: return seen
      if (!ackAndNotify(a, page.queue, last)) return seen
      if (!page.more) return seen
    }
  }

  private suspend fun ackAndNotify(a: Archive, queue: String, upTo: Long): Boolean {
    val ack = when (val r = chats.ack(queue, upTo)) {
      is ChatResult.Ok -> r.value
      is ChatResult.Refused -> {
        if (r.reason == ChatRefusal.STALE_QUEUE) refresh()
        return false
      }
      else -> return false
    }
    if (killAfterAck) {
      killAfterAck = false
      throw Killed()
    }
    val results = ArrayList<ChatAlertResult>()
    for (alert in ack.alerts) {
      val n = disk.notifications.firstOrNull { it.account == a.account && it.queue == queue && it.seq == alert.seq } ?: continue
      if (!n.shown) {
        n.shown = true
        n.sound = alert.ring
      }
      results += ChatAlertResult(alert.seq, ChatAlertOutcome.SHOWN)
    }
    if (results.isNotEmpty()) chats.alert(queue, results)
    return true
  }

  /** Le notifiche da fare rimaste da prima (Mail caduta dopo la conferma): si richiama `chat.ack` e si mostrano. */
  private suspend fun finishNotifications() {
    val a = current ?: return
    val q = a.queue ?: return
    if (disk.notifications.any { it.account == a.account && it.queue == q && !it.shown } && a.seq > 0) ackAndNotify(a, q, a.seq)
  }

  private fun applyItem(a: Archive, queue: String, item: ChatItem) {
    when (item) {
      is ChatItem.Message -> {
        val ref = item.ref
        val known = a.messages[ref]
        when {
          known == null -> {
            a.messages[ref] = item.body
            if (item.notify) disk.notifications += Notification(a.account, queue, item.seq, ref)
          }
          known != item.body -> a.conflicts += ref
        }
      }
      is ChatItem.Status -> a.sends[item.mid]?.let {
        it.state = item.state.wire
        it.reason = item.reason
      }
      is ChatItem.Gap -> a.gaps += item
      is ChatItem.Unknown, is ChatItem.Unrecognized -> a.asides += item
      else -> a.others += item
    }
  }

  /**
   * La coda ha cambiato nome (§ 1.4): da capo, una riga negli avvisi, e i messaggi «in coda» di meno di 7 giorni rimandati
   * **con lo stesso `mid`**; i più vecchi diventano «non inviato» con Riprova.
   */
  private suspend fun queueChanged(a: Archive) {
    a.seq = 0
    disk.warnings += "Pampa Store è ripartito: i messaggi arrivati nel frattempo potrebbero mancare su questo telefono"
    for (o in a.sends.values) {
      if (o.state != QUEUED && o.state != WAITING && o.state != PENDING) continue
      if (now() - o.firstAt >= SEVEN_DAYS) {
        o.state = NOT_SENT
        continue
      }
      push(o)
    }
  }

  /** Scrive un messaggio: prima nell'archivio («in attesa»), poi allo Store. Ridà il messaggio con lo stato di adesso. */
  suspend fun send(cid: String, text: String, mid: String = newMid()): Outgoing {
    val a = current ?: error("zona chiusa")
    val o = a.sends.getOrPut(mid) { Outgoing(mid, cid, ChatBody(text), now()) }
    push(o)
    return o
  }

  /** «Riprova» (o il rinvio a un avviso): **lo stesso `mid`**. */
  suspend fun retry(mid: String): Outgoing {
    val o = current?.sends?.get(mid) ?: error("messaggio sconosciuto")
    push(o)
    return o
  }

  /** I messaggi ancora «in attesa» in Mail ripartono, solo se hanno meno di 7 giorni (§ 3.1). */
  suspend fun resendPending() {
    val a = current ?: return
    for (o in a.sends.values) {
      if (o.state != PENDING) continue
      if (now() - o.firstAt >= SEVEN_DAYS) o.state = NOT_SENT else push(o)
    }
  }

  private suspend fun push(o: Outgoing) {
    when (val r = chats.send(o.cid, o.mid, o.body)) {
      is ChatResult.Ok -> o.state = r.value.state.wire
      is ChatResult.Refused -> {
        o.state = NOT_SENT
        o.reason = r.wire
      }
      else -> Unit
    }
  }

  companion object {
    /** Lo stato di un messaggio che lo Store non ha ancora preso: «in attesa», ed è di Mail. */
    const val PENDING = "pending"
    const val QUEUED = "queued"
    const val WAITING = "waiting"
    /** «non inviato», con Riprova. */
    const val NOT_SENT = "not_sent"
    const val SEVEN_DAYS = 7 * 86_400_000L

    private val random = SecureRandom()

    /** Un `mid`: 16 byte da un generatore crittografico, in base64url (§ 1.4). */
    fun newMid(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also(random::nextBytes))
  }
}
