package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.foundation.eraseFile
import dev.antigravity.fluidengine.foundation.readOrAbsent
import dev.antigravity.fluidengine.people.PersonKeyRole
import dev.antigravity.fluidengine.people.PersonVault
import java.io.File
import java.io.IOException
import java.security.UnrecoverableKeyException
import java.util.TreeMap
import java.util.TreeSet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** I tetti della coda di Mail nello Store (§ 3.2). Si cambiano solo nelle prove. */
data class PeopleChatLimits(
  /** Quante voci normali tiene la coda prima di buttare le più vecchie con un `gap` `overflow`. */
  val queueItems: Int = 10_000,
  /** Il peso della coda, contato come le risposte (§ 3.2: proposta 20 MB). */
  val queueBytes: Long = 20_000_000,
  /** Quanti giorni resta una voce che Mail non conferma (§ 3.2). */
  val queueDays: Int = 30,
  /** Al più quante voci `gap` (§ 1.6): oltre, le più vecchie si fondono. */
  val maxGaps: Int = 100,
)

/** Una voce della coda di Mail: la forma che esce in `chat.pull` ([json]) e i segni dello Store. */
internal class ChatQueueItem(
  val seq: Long,
  val kind: String,
  val cid: String?,
  var json: JsonObject,
  val createdAt: Long,
  val notify: Boolean,
  var delivered: Boolean = false,
) {
  val bytes: Int get() = ChatWire.itemBytes(json)
}

/** Chi suona per una voce da annunciare (§ 5.2). Senza la riserva dello Store (M-29) suona sempre Mail. */
internal class ChatRing(val seq: Long, val cid: String?, val createdAt: Long, var ring: Boolean? = null, var alerted: String? = null)

/**
 * F8.126 · **La riga di un `mid`** (§ 3.1): un invio di Mail preso dallo Store, con l'impronta del contenuto ([hash]),
 * la casella di chi riceve ([to]), il punto dell'ordine dei due archivi ([stage]) e com'è andata ([state]: `null` finché
 * è in coda e nessuno ha detto niente). Si ricorda fino a 30 giorni dopo l'esito finale ([finalAt]).
 */
internal class ChatSend(
  val mid: String,
  val cid: String,
  val to: String,
  val hash: String,
  val at: Long,
  var stage: String = PREPARING,
  var state: String? = null,
  var reason: String? = null,
  var until: Long? = null,
  var finalAt: Long? = null,
  /**
   * L'ultimo stato detto a Mail con una voce `status`, come chiave intera ([statusKey]: stato, motivo e `until`): la stessa
   * voce non si ripete, ma un `waiting` che cambia motivo o ora (`offline` → `daily_limit`) si dice.
   */
  var emitted: String? = null,
  /**
   * F8.132 · Passo 5 · In un gruppo, l'esito per ogni destinatario (casella → [ChatRcpt]); [to] è l'id del gruppo. Lo
   * stato della riga ([state]) si rifà da qui ([settleGroup]): `partial` quando alcuni l'hanno avuto e altri no.
   */
  val rcpt: LinkedHashMap<String, ChatRcpt>? = null,
) {
  val group: Boolean get() = rcpt != null

  /**
   * F8.132 · Passo 5 · Lo stato della riga di gruppo dagli esiti per destinatario, come il finto: chi è tolto
   * ([ChatRcpt.CANCELLED]) non conta; uno che aspetta fa `waiting`; uno in coda lascia la riga senza esito; poi `sent`,
   * `failed` o `partial`. Ridà `true` se lo stato è cambiato.
   */
  fun settleGroup(now: Long): Boolean {
    val all = rcpt?.values?.filter { it.phase != ChatRcpt.CANCELLED } ?: return false
    val before = statusKey()
    val waiting = all.firstOrNull { it.phase == ChatRcpt.WAITING }
    val failed = all.filter { it.phase == ChatRcpt.FAILED }
    when {
      all.isEmpty() -> settle(SENT, null, now)
      waiting != null -> {
        state = WAITING
        reason = waiting.reason
        until = waiting.until
        finalAt = null
      }
      all.any { it.phase == ChatRcpt.PENDING } -> {
        state = null
        reason = null
        until = null
        finalAt = null
      }
      failed.isEmpty() -> settle(SENT, null, now)
      failed.size == all.size -> settle(FAILED, failed.first().reason, now)
      else -> settle(PARTIAL, failed.first().reason, now)
    }
    return statusKey() != before
  }

  /** F8.132 · Passo 5 · I numeri di `to` della voce `status` di un gruppo (§ 1.6): chi conta, presi, in attesa, falliti. */
  fun counts(): IntArray {
    val all = rcpt?.values?.filter { it.phase != ChatRcpt.CANCELLED }.orEmpty()
    return intArrayOf(
      all.size,
      all.count { it.phase == ChatRcpt.ACCEPTED },
      all.count { it.phase == ChatRcpt.WAITING || it.phase == ChatRcpt.PENDING },
      all.count { it.phase == ChatRcpt.FAILED },
    )
  }

  /** Un esito finale: `sent` o `failed`. Da qui la riga non torna indietro, se non con Riprova. */
  fun settle(state: String, reason: String?, now: Long) {
    this.state = state
    this.reason = reason
    until = null
    finalAt = now
  }

  /** F8.126b · La chiave della voce `status` di adesso (stato, motivo, `until`), o `null` senza esito. */
  fun statusKey(): String? {
    val s = state ?: return null
    val reason = if (s == SENT) "" else reason.orEmpty()
    val until = if (s == WAITING) until?.toString().orEmpty() else ""
    val to = if (group) "|" + counts().joinToString(",") else ""
    return "$s|$reason|$until$to"
  }

  /** Riprova: di nuovo *in preparazione*, senza esito. */
  fun reopen() {
    stage = PREPARING
    state = null
    reason = null
    until = null
    finalAt = null
    emitted = null
  }

  /** Per rimettere la riga com'era se Riprova non passa il punto d'uscita. */
  fun snapshot(): () -> Unit {
    val rcpt0 = rcpt?.mapValues { (_, r) -> Triple(r.phase, r.reason, r.until) }
    val stage0 = stage
    val state0 = state
    val reason0 = reason
    val until0 = until
    val final0 = finalAt
    val emitted0 = emitted
    return {
      stage = stage0
      state = state0
      reason = reason0
      until = until0
      finalAt = final0
      emitted = emitted0
      rcpt0?.forEach { (k, v) -> rcpt?.get(k)?.let { r -> r.phase = v.first; r.reason = v.second; r.until = v.third } }
    }
  }

  companion object {
    /** La riga c'è, le buste forse non ancora. */
    const val PREPARING = "preparing"
    /** Le buste sono nella coda in uscita: l'invio è dello Store. */
    const val QUEUED = "queued"

    const val WAITING = "waiting"
    const val SENT = "sent"
    const val FAILED = "failed"
    /** F8.132 · Passo 5 · Un gruppo dove qualcuno l'ha avuto e qualcuno no (`to` dice quanti). */
    const val PARTIAL = "partial"
  }
}

/** F8.132 · Passo 5 · L'esito di un invio di gruppo per un destinatario: la fase, e il motivo (con `until`) di chi aspetta o fallisce. */
internal class ChatRcpt(val to: String, var phase: String = PENDING, var reason: String? = null, var until: Long? = null) {
  companion object {
    const val PENDING = "pending"
    const val WAITING = "waiting"
    const val ACCEPTED = "accepted"
    const val FAILED = "failed"
    /** Tolto dal gruppo mentre aspettava: la consegna si annulla e non conta più nei numeri. */
    const val CANCELLED = "cancelled"
  }
}

/**
 * L'archivio della Chat di un account, aperto in memoria: la coda di Mail, le impostazioni, la versione della rubrica.
 * Legato a un account, a una persona e a un ingresso: se uno dei tre cambia, la coda riparte con un nome nuovo.
 */
internal class ChatBook(val accountId: String, val persona: String, val signIn: String, var queueId: String) {
  var nextSeq: Long = 1
  var deliveredUpTo: Long = 0
  val items = ArrayList<ChatQueueItem>()
  val rings = TreeMap<Long, ChatRing>()

  /**
   * Le conversazioni in silenzio. F8.126b: le altre scelte (conferme di lettura, «sta scrivendo», presenza, notifiche di
   * Mail) sono dell'account e stanno coi permessi ([ChatPrefs]); `quiet` è della coda e riparte con lei.
   */
  val quiet = TreeSet<String>()

  var contactsVersion = 0L
  var contactsDigest: String? = null

  /** F8.126 · Le righe dei `mid` presi (§ 3.1), in ordine d'arrivo. */
  val sends = LinkedHashMap<String, ChatSend>()

  /**
   * F8.126 · Le buste già scritte nella coda di Mail, per la loro identità (casella di chi manda, filo, id della busta,
   * in un'impronta): una busta ritirata due volte entra una volta sola (§ 3.2). 30 giorni.
   */
  val seen = HashMap<String, Long>()

  /**
   * F8.126b · Le letture già prese da `chat.read` (§ 3.4), per riferimento (un'impronta di `cid`, autore e `mid`): una
   * chiamata ripetuta dopo una risposta persa non manda di nuovo le stesse `letta`. Al più [READS_MAX], 30 giorni.
   */
  val reads = LinkedHashMap<String, Long>()

  /**
   * F8.126c · **Le letture prese e le loro buste**, una voce per `chat.read`, scritte insieme alle letture ([reads])
   * prima che le buste diventino spedibili: se lo Store cade in mezzo, la riconciliazione trova le
   * [PendingRead.envelopes] ancora provvisorie e dimentica anche le letture ([PendingRead.keys]), così Mail, ripetendo
   * `chat.read`, le rimanda. Ogni lettura nuova tiene solo le voci con buste ancora provvisorie; la riconciliazione le
   * toglie tutte.
   */
  val pendingReads = ArrayList<PendingRead>()

  /** F8.126c · Le buste provvisorie ([envelopes], id della coda in uscita) e le letture ([keys]) di una `chat.read`. */
  class PendingRead(val envelopes: List<String>, val keys: List<String>)

  // F8.132 · Passo 5 · I gruppi.
  /** I gesti di gestione di Mail per `op`: il metodo, l'impronta del corpo, il gruppo e i gesti del motore. */
  val groupOps = LinkedHashMap<String, GroupOpRow>()
  /** Per ogni gruppo, l'ultimo fatto del motore già scritto nella coda di Mail. */
  val groupFacts = HashMap<String, Long>()
  /**
   * F8.132 · Passo 6 · L'uscita provvisoria per Mail (§ 3.8 punto 9): la scadenza nell'ora dello Store (`removed` con
   * `until`), e le voci dei messaggi del gruppo tenute da parte, che passano a Mail solo con `restored`.
   */
  val groupUntil = HashMap<String, Long>()
  val groupHeld = HashMap<String, ArrayList<Held>>()

  /** Una voce tenuta da parte: quello che [enqueue] avrebbe scritto. */
  class Held(val kind: String, val cid: String?, val notify: Boolean, val fields: JsonObject, val at: Long?)

  fun hold(group: String, h: Held) {
    val list = groupHeld.getOrPut(group) { ArrayList() }
    list += h
    while (list.size > HELD_MAX) list.removeAt(0)
  }

  /**
   * Un gesto di Mail (`op`) sui gruppi: [state] è `pending` finché il motore non ha finito tutti i suoi [gestures]
   * (un'ammissione di più di 20 persone ne fa più d'uno), poi `done` o `refused`. Per `chat.group.create` [cid] è il
   * gruppo nuovo e i gesti non ci sono.
   */
  class GroupOpRow(val op: String, val method: String, val hash: String, val cid: String, val gestures: List<String>, val at: Long, var state: String = PENDING) {
    companion object {
      const val PENDING = "pending"
      const val DONE = "done"
      const val REFUSED = "refused"
    }
  }

  /** F8.126b · Una lettura presa adesso; oltre [READS_MAX] si dimenticano le più vecchie. */
  fun rememberRead(key: String, now: Long) {
    reads.remove(key)
    reads[key] = now
    val over = reads.size - READS_MAX
    if (over > 0) reads.keys.take(over).forEach { reads.remove(it) }
  }

  fun regular(): List<ChatQueueItem> = items.filter { it.kind != ChatWire.Kind.GAP }

  /**
   * Una voce nuova in fondo alla coda. Una voce fuori misura (§ 1.5: sopra 136 kB) entra come `gap` con `oversize`, e il
   * suo `seq` non si riusa. Ridà `true` se Mail ha qualcosa di nuovo da ritirare.
   */
  fun enqueue(kind: String, cid: String?, notify: Boolean, fields: JsonObject, at: Long?, now: Long, limits: PeopleChatLimits): Boolean {
    val shouldNotify = notify && (cid == null || cid !in quiet)
    val seq = nextSeq++
    val json = buildJsonObject {
      put("seq", seq)
      put("kind", kind)
      cid?.let { put("cid", it) }
      put("at", at ?: now)
      put("notify", shouldNotify)
      for ((k, v) in fields) put(k, v)
    }
    if (ChatWire.itemBytes(json) > ChatWire.ITEM_LIMIT_BYTES) {
      addGap(listOf("oversize"), seq, seq, at ?: now, at ?: now, listOfNotNull(cid), 1, now, limits)
      return true
    }
    items += ChatQueueItem(seq, kind, cid, json, now, shouldNotify)
    if (shouldNotify) {
      rings[seq] = ChatRing(seq, cid, now)
      // F8.126b · Un tetto anche qui: la risposta di `chat.ack` le elenca tutte, e deve stare sotto i 256 KB.
      while (rings.size > RINGS_MAX) rings.pollFirstEntry()
    }
    trim(limits, now)
    return true
  }

  /** Butta le voci oltre i tetti (numero e peso), le più vecchie, lasciando un `gap` `overflow`. */
  fun trim(limits: PeopleChatLimits, now: Long) {
    val regular = regular()
    var drop = (regular.size - limits.queueItems).coerceAtLeast(0)
    var weight = items.sumOf { it.bytes.toLong() }
    var i = 0
    while (i < drop) weight -= regular[i++].bytes
    while (weight > limits.queueBytes && drop < regular.size - 1) weight -= regular[drop++].bytes
    if (drop > 0) dropItems(regular.take(drop), "overflow", now, limits)
  }

  /**
   * La coda è di passaggio: dopo [PeopleChatLimits.queueDays] giorni una voce non confermata diventa un `gap` `expired`.
   * F8.126: dopo [MEMORY_DAYS] giorni si dimenticano anche i `mid` con un esito finale e le buste già ritirate.
   */
  fun expire(now: Long, limits: PeopleChatLimits): Boolean {
    val forgot = sends.values.removeAll { s -> s.finalAt?.let { now - it >= MEMORY_DAYS * DAY } == true } or
      seen.values.removeAll { now - it >= MEMORY_DAYS * DAY } or
      reads.values.removeAll { now - it >= MEMORY_DAYS * DAY }
    val old = items.filter { it.kind != ChatWire.Kind.GAP && now - it.createdAt >= limits.queueDays * DAY }
    if (old.isEmpty()) return forgot
    dropItems(old, "expired", now, limits)
    return true
  }

  private fun dropItems(dropped: List<ChatQueueItem>, cause: String, now: Long, limits: PeopleChatLimits) {
    items.removeAll(dropped.toSet())
    for (d in dropped) rings.remove(d.seq)
    addGap(
      listOf(cause),
      dropped.minOf { it.seq }, dropped.maxOf { it.seq },
      dropped.minOf { it.json.long("at") ?: it.createdAt }, dropped.maxOf { it.json.long("at") ?: it.createdAt },
      dropped.mapNotNull { it.cid }.distinct(), dropped.size, now, limits,
    )
  }

  /**
   * Una voce `gap` (§ 1.6): ha posto riservato (entra anche a coda piena), si fonde con un `gap` vicino non ancora
   * consegnato (le cause si sommano), e `lost` c'è solo se lo Store sa quante voci mancano.
   */
  fun addGap(causes: List<String>, fromSeq: Long?, toSeq: Long?, from: Long?, to: Long?, cids: List<String>, lost: Int?, now: Long, limits: PeopleChatLimits) {
    val near = items.lastOrNull { it.kind == ChatWire.Kind.GAP && !it.delivered && overlaps(it.json, fromSeq, toSeq, from, to) }
    if (near != null) {
      near.json = merged(near.seq, near.createdAt, near.json, gapJson(0, 0, causes, fromSeq, toSeq, from, to, cids, lost))
      return
    }
    val seq = nextSeq++
    items += ChatQueueItem(seq, ChatWire.Kind.GAP, null, gapJson(seq, now, causes, fromSeq, toSeq, from, to, cids, lost), now, false)
    val gaps = items.filter { it.kind == ChatWire.Kind.GAP && !it.delivered }
    if (gaps.size > limits.maxGaps) {
      val (a, b) = gaps[0] to gaps[1]
      items.remove(a)
      b.json = merged(b.seq, b.createdAt, b.json, a.json)
    }
  }

  /**
   * La pagina di `chat.pull`: le voci più vecchie non ancora confermate, al più [max], sotto il tetto di una risposta
   * contato come Android, e sempre almeno una voce.
   */
  fun page(max: Int, reserved: Int): List<ChatQueueItem> {
    val page = ArrayList<ChatQueueItem>()
    var used = reserved
    for (item in items) {
      if (page.size >= max) break
      val size = item.bytes
      if (page.isNotEmpty() && used + size > ChatWire.REPLY_LIMIT_BYTES) break
      used += size
      page += item
    }
    return page
  }

  fun markDelivered(page: List<ChatQueueItem>) {
    for (item in page) item.delivered = true
    page.lastOrNull()?.let { deliveredUpTo = maxOf(deliveredUpTo, it.seq) }
  }

  companion object {
    const val DAY = 86_400_000L

    /** F8.132 · Passo 6 · Al più quante voci di un gruppo tolto da confermare si tengono da parte: oltre, le più vecchie si perdono. */
    const val HELD_MAX = 2_000

    /** F8.126 · Quanti giorni lo Store ricorda un `mid` dopo l'esito finale, e l'identità di una busta ritirata (§ 3.1, § 3.2). */
    const val MEMORY_DAYS = 30

    /**
     * F8.126b · Al più quante voci aspettano chi suona (§ 5.2): oltre, le più vecchie non suonano più. Con mille voci la
     * risposta di `chat.ack` resta sotto i 60 KB.
     */
    const val RINGS_MAX = 1_000

    /** F8.126b · Al più quante letture ricorda `chat.read` (dieci chiamate piene di fila). */
    const val READS_MAX = 2_000

    private fun overlaps(o: JsonObject, fromSeq: Long?, toSeq: Long?, from: Long?, to: Long?): Boolean {
      val a1 = o.long("fromSeq")
      val a2 = o.long("toSeq")
      if (a1 != null && a2 != null && fromSeq != null && toSeq != null) return fromSeq <= a2 + 1 && toSeq >= a1 - 1
      val t1 = o.long("from")
      val t2 = o.long("to")
      if (t1 != null && t2 != null && from != null && to != null) return from <= t2 && to >= t1
      return false
    }

    private fun merged(seq: Long, at: Long, a: JsonObject, b: JsonObject): JsonObject {
      fun min(x: Long?, y: Long?) = if (x == null) y else if (y == null) x else minOf(x, y)
      fun max(x: Long?, y: Long?) = if (x == null) y else if (y == null) x else maxOf(x, y)
      val la = a.long("lost")
      val lb = b.long("lost")
      return gapJson(
        seq, at, (a.strings("causes") + b.strings("causes")).distinct(),
        min(a.long("fromSeq"), b.long("fromSeq")), max(a.long("toSeq"), b.long("toSeq")),
        min(a.long("from"), b.long("from")), max(a.long("to"), b.long("to")),
        (a.strings("cids") + b.strings("cids")).distinct(),
        if (la != null && lb != null) (la + lb).toInt() else null,
      )
    }

    fun gapJson(seq: Long, at: Long, causes: List<String>, fromSeq: Long?, toSeq: Long?, from: Long?, to: Long?, cids: List<String>, lost: Int?) =
      buildJsonObject {
        put("seq", seq)
        put("kind", ChatWire.Kind.GAP)
        put("at", at)
        put("notify", false)
        putJsonArray("causes") { causes.forEach { add(JsonPrimitive(it)) } }
        fromSeq?.let { put("fromSeq", it) }
        toSeq?.let { put("toSeq", it) }
        from?.let { put("from", it) }
        to?.let { put("to", it) }
        putJsonArray("cids") { cids.forEach { add(JsonPrimitive(it)) } }
        lost?.let { put("lost", it) }
      }
  }
}

/**
 * F8.126 (M-20) · **L'archivio della Chat nello Store** (§ 3.2): un file per account, fuori dallo stato delle persone
 * (che si riscrive tutto a ogni salvataggio), chiuso con la cassaforte della persona come quello ([PersonKeyRole.WORK]):
 * dentro ci sono i messaggi che aspettano Mail.
 *
 * Il file è legato all'account, alla persona e all'ingresso: con uno dei tre diverso la coda riparte con un nome nuovo
 * (uscita, cambio di persona, rientro). Un file che non si apre più (chiave persa, file rotto) si mette da parte e la
 * coda riparte: Mail lo vede dal nome nuovo della coda, come vuole il § 1.6.
 *
 * F8.126b · **Memoria e disco sempre d'accordo**: se un salvataggio non riesce, l'archivio in memoria si butta e la
 * chiamata dopo rilegge l'ultima copia buona dal disco (chi aveva l'archivio di prima lo vede da [isOpen], e il suo lavoro
 * si butta). La copia buona non si toglie mai prima che quella nuova sia al suo posto: dove la rinomina non sostituisce
 * (Windows), la vecchia passa da `.vecchio`, che si rilegge se il file manca.
 */
class PeopleChatArchive(private val dir: File, private val vault: PersonVault, private val newId: () -> String = { PampaBase64.encode(PampaCrypto.random(16)) }) {
  @Volatile private var open: ChatBook? = null

  /** L'archivio dell'account [who] con la persona [persona]: quello in memoria, quello sul disco, o uno nuovo. */
  @Synchronized
  internal fun open(who: ChatSignIn, persona: String): ChatBook {
    open?.let { if (it.accountId == who.accountId && it.persona == persona && it.signIn == who.signIn) return it }
    val f = fileFor(who.accountId)
    val old = File(f.parentFile, f.name + OLD)
    // R39.5 · IA-1 · Una coda nuova nasce solo se di sicuro non ce n'è una: se il disco non risponde l'errore sale, e la
    // chiamata dopo rilegge. Prima la coda ripartiva subito, e i messaggi già ritirati per Mail si perdevano.
    val sealed = readOrAbsent(f)
    val read = if (sealed != null) read(f, sealed) else readOrAbsent(old)?.let { read(old, it) }
    read?.takeIf { it.accountId == who.accountId && it.persona == persona && it.signIn == who.signIn }?.let {
      open = it
      return it
    }
    // Una coda nuova si scrive subito: il suo nome non deve cambiare se lo Store riparte prima della prima voce.
    val book = ChatBook(who.accountId, persona, who.signIn, newId())
    save(book)
    return book
  }

  /** F8.126 · [book] è ancora l'archivio aperto: nessuna uscita, cambio di account o coda nuova nel frattempo. */
  @Synchronized
  internal fun isOpen(book: ChatBook): Boolean = open === book

  /**
   * Scrive l'archivio in un colpo solo. F8.126b: se non riesce, l'archivio in memoria si butta (la chiamata dopo rilegge
   * il disco) e l'errore sale; la copia sul disco resta quella di prima.
   */
  @Synchronized
  internal fun save(book: ChatBook) {
    try {
      val f = fileFor(book.accountId)
      f.parentFile?.mkdirs()
      val tmp = File(f.parentFile, f.name + NEW)
      write(tmp, vault.seal(PersonKeyRole.WORK, toJson(book).toString().toByteArray(), AAD))
      if (!tmp.renameTo(f)) {
        val old = File(f.parentFile, f.name + OLD)
        if (old.exists()) old.delete()
        if (f.exists() && !f.renameTo(old)) throw IOException("non riesco a mettere da parte ${f.name}")
        if (!tmp.renameTo(f)) {
          old.renameTo(f)
          throw IOException("non riesco a scrivere ${f.name}")
        }
        old.delete()
      }
      open = book
    } catch (x: Exception) {
      open = null
      throw x
    }
  }

  /** F8.126b · La scrittura di un file; le prove la cambiano per far cadere un salvataggio. */
  internal var write: (File, ByteArray) -> Unit = { f, bytes -> f.writeBytes(bytes) }

  /** Lo Store riparte: la memoria si perde, il disco resta. */
  @Synchronized
  fun forgetMemory() {
    open = null
  }

  /**
   * Uscita dall'account (o dati cancellati): la coda e le impostazioni di quell'account se ne vanno. F8.126b: anche la
   * copia di passaggio (`.vecchio`) e i file messi da parte (`.rotto-*`).
   */
  @Synchronized
  fun wipe(accountId: String) {
    val f = fileFor(accountId)
    val aside = f.parentFile?.listFiles { x -> x.name.startsWith(f.name + ".rotto-") }.orEmpty().toList()
    for (x in listOf(f, File(f.parentFile, f.name + NEW), File(f.parentFile, f.name + OLD)) + aside) eraseFile(x)
    if (open?.accountId == accountId) open = null
  }

  private fun fileFor(accountId: String): File =
    File(dir, "chat-" + PampaBase64.encode(PampaCrypto.sha256(accountId.toByteArray())).take(16) + ".bin")

  private fun read(f: File, sealed: ByteArray): ChatBook? {
    val opened = try {
      vault.open(PersonKeyRole.WORK, sealed, AAD)
    } catch (_: UnrecoverableKeyException) {
      return setAside(f)
    } catch (_: PampaCryptoException) {
      return setAside(f)
    }
    return try {
      fromJson(Json.parseToJsonElement(opened.decodeToString()) as JsonObject)
    } catch (_: Exception) {
      setAside(f)
    } finally {
      opened.fill(0)
    }
  }

  private fun setAside(f: File): ChatBook? {
    val aside = File(f.parentFile, "${f.name}.rotto-${System.currentTimeMillis()}")
    if (!f.renameTo(aside)) f.delete()
    return null
  }

  private companion object {
    val AAD = "pampa/v1/chat|archivio".toByteArray()
    const val NEW = ".nuovo"
    const val OLD = ".vecchio"

    fun toJson(b: ChatBook): JsonObject = buildJsonObject {
      put("v", 1)
      put("account", b.accountId)
      put("persona", b.persona)
      put("signIn", b.signIn)
      putJsonObject("queue") {
        put("id", b.queueId)
        put("next", b.nextSeq)
        put("deliveredUpTo", b.deliveredUpTo)
        putJsonArray("items") {
          for (i in b.items) addJsonObject {
            put("json", i.json)
            put("createdAt", i.createdAt)
            put("delivered", i.delivered)
          }
        }
        putJsonArray("rings") {
          for (r in b.rings.values) addJsonObject {
            put("seq", r.seq)
            r.cid?.let { put("cid", it) }
            put("createdAt", r.createdAt)
            r.ring?.let { put("ring", it) }
            r.alerted?.let { put("alerted", it) }
          }
        }
      }
      putJsonObject("settings") {
        putJsonArray("quiet") { b.quiet.forEach { add(JsonPrimitive(it)) } }
      }
      putJsonObject("contacts") {
        put("version", b.contactsVersion)
        b.contactsDigest?.let { put("digest", it) }
      }
      putJsonArray("sends") {
        for (s in b.sends.values) addJsonObject {
          put("mid", s.mid)
          put("cid", s.cid)
          put("to", s.to)
          put("hash", s.hash)
          put("at", s.at)
          put("stage", s.stage)
          s.state?.let { put("state", it) }
          s.reason?.let { put("reason", it) }
          s.until?.let { put("until", it) }
          s.finalAt?.let { put("finalAt", it) }
          s.emitted?.let { put("emitted", it) }
          s.rcpt?.let { rc ->
            putJsonArray("rcpt") {
              for (r in rc.values) addJsonObject {
                put("a", r.to)
                put("p", r.phase)
                r.reason?.let { put("r", it) }
                r.until?.let { put("u", it) }
              }
            }
          }
        }
      }
      putJsonArray("seen") {
        for ((k, at) in b.seen) addJsonObject {
          put("k", k)
          put("at", at)
        }
      }
      putJsonArray("reads") {
        for ((k, at) in b.reads) addJsonObject {
          put("k", k)
          put("at", at)
        }
      }
      if (b.groupOps.isNotEmpty()) {
        putJsonArray("groupOps") {
          for (g in b.groupOps.values) addJsonObject {
            put("op", g.op); put("method", g.method); put("hash", g.hash); put("cid", g.cid); put("at", g.at); put("state", g.state)
            putJsonArray("gestures") { g.gestures.forEach { add(JsonPrimitive(it)) } }
          }
        }
      }
      if (b.groupFacts.isNotEmpty()) putJsonObject("groupFacts") { b.groupFacts.forEach { (k, v) -> put(k, v) } }
      if (b.groupUntil.isNotEmpty()) putJsonObject("groupUntil") { b.groupUntil.forEach { (k, v) -> put(k, v) } }
      if (b.groupHeld.isNotEmpty()) {
        putJsonObject("groupHeld") {
          for ((g, list) in b.groupHeld) putJsonArray(g) {
            for (h in list) addJsonObject {
              put("kind", h.kind); h.cid?.let { put("cid", it) }; put("notify", h.notify); put("fields", h.fields); h.at?.let { put("at", it) }
            }
          }
        }
      }
      if (b.pendingReads.isNotEmpty()) {
        putJsonArray("pendingReads") {
          for (p in b.pendingReads) {
            addJsonObject {
              putJsonArray("e") { p.envelopes.forEach { add(JsonPrimitive(it)) } }
              putJsonArray("k") { p.keys.forEach { add(JsonPrimitive(it)) } }
            }
          }
        }
      }
    }

    fun fromJson(o: JsonObject): ChatBook {
      val q = o["queue"] as JsonObject
      val b = ChatBook(o.str("account")!!, o.str("persona")!!, o.str("signIn")!!, q.str("id")!!)
      b.nextSeq = q.long("next")!!
      b.deliveredUpTo = q.long("deliveredUpTo") ?: 0
      for (e in q["items"] as JsonArray) {
        val x = e as JsonObject
        val json = x["json"] as JsonObject
        b.items += ChatQueueItem(
          json.long("seq")!!, json.str("kind")!!, json.str("cid"), json, x.long("createdAt")!!,
          (json["notify"] as? JsonPrimitive)?.booleanOrNull == true, (x["delivered"] as? JsonPrimitive)?.booleanOrNull == true,
        )
      }
      for (e in q["rings"] as JsonArray) {
        val x = e as JsonObject
        val seq = x.long("seq")!!
        b.rings[seq] = ChatRing(seq, x.str("cid"), x.long("createdAt")!!, (x["ring"] as? JsonPrimitive)?.booleanOrNull, x.str("alerted"))
      }
      (o["settings"] as? JsonObject)?.let { s -> b.quiet += s.strings("quiet") }
      (o["contacts"] as? JsonObject)?.let { c ->
        b.contactsVersion = c.long("version") ?: 0
        b.contactsDigest = c.str("digest")
      }
      for (e in (o["sends"] as? JsonArray).orEmpty()) {
        val x = e as JsonObject
        val rcpt = (x["rcpt"] as? JsonArray)?.let { arr ->
          LinkedHashMap<String, ChatRcpt>().apply {
            for (e2 in arr) {
              val r = e2 as JsonObject
              val a = r.str("a")!!
              put(a, ChatRcpt(a, r.str("p")!!, r.str("r"), r.long("u")))
            }
          }
        }
        val s = ChatSend(x.str("mid")!!, x.str("cid")!!, x.str("to")!!, x.str("hash")!!, x.long("at")!!, x.str("stage")!!, rcpt = rcpt)
        s.state = x.str("state")
        s.reason = x.str("reason")
        s.until = x.long("until")
        s.finalAt = x.long("finalAt")
        s.emitted = x.str("emitted")
        b.sends[s.mid] = s
      }
      for (e in (o["seen"] as? JsonArray).orEmpty()) {
        val x = e as JsonObject
        b.seen[x.str("k")!!] = x.long("at")!!
      }
      for (e in (o["reads"] as? JsonArray).orEmpty()) {
        val x = e as JsonObject
        b.reads[x.str("k")!!] = x.long("at")!!
      }
      (o["groupOps"] as? JsonArray)?.forEach { e ->
        val g = e as JsonObject
        b.groupOps[g.str("op")!!] = ChatBook.GroupOpRow(g.str("op")!!, g.str("method")!!, g.str("hash")!!, g.str("cid")!!, g.strings("gestures"), g.long("at") ?: 0, g.str("state") ?: ChatBook.GroupOpRow.PENDING)
      }
      (o["groupFacts"] as? JsonObject)?.forEach { (k, v) -> b.groupFacts[k] = (v as JsonPrimitive).longOrNull ?: 0 }
      (o["groupUntil"] as? JsonObject)?.forEach { (k, v) -> (v as JsonPrimitive).longOrNull?.let { b.groupUntil[k] = it } }
      (o["groupHeld"] as? JsonObject)?.forEach { (k, v) ->
        b.groupHeld[k] = (v as JsonArray).mapTo(ArrayList()) { e ->
          val h = e as JsonObject
          ChatBook.Held(h.str("kind")!!, h.str("cid"), (h["notify"] as? JsonPrimitive)?.booleanOrNull == true, h["fields"] as JsonObject, h.long("at"))
        }
      }
      (o["pendingReads"] as? JsonArray)?.forEach { e ->
        val p = e as JsonObject
        b.pendingReads += ChatBook.PendingRead(p.strings("e"), p.strings("k"))
      }
      return b
    }
  }
}

internal fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.long(k: String): Long? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

internal fun JsonObject.strings(k: String): List<String> =
  (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty()

internal fun JsonElement.objOrNull(): JsonObject? = this as? JsonObject
