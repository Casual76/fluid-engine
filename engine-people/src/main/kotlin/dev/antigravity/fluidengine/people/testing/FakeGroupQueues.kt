package dev.antigravity.fluidengine.people.testing

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.client.PeopleResponse
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * F8.132 · La fila dei gruppi del server finto (S16, § 3.8 punto 21): `POST /v1/people/fila` (crea o sposta),
 * `/v1/people/fila/atto` e `/v1/people/fila/leggi`, con l'ordine dei controlli del contratto, i tetti, le durate e le
 * manopole del server ostile ([hostile]). Le scelte che il contratto non fissa (codici HTTP, pagine, finestre dei tetti)
 * sono quelle di `domande.md` (sezione 6) e del file dei casi condivisi con S16 (`vettori/fila-s16.json`).
 *
 * L'ordine, per un atto: la sessione (la fa [FakePeopleServer]) → la forma del corpo (`bad_request`, `too_large`) →
 * `op` già visto per fila e account (stesso corpo: la risposta di allora, senza addebito; corpo diverso: `op_reused`) →
 * fila che non c'è (`not_found`), cancellata col segno o chiusa (`gone`) → chi scrive fra gli amministratori di adesso
 * (`not_admin`) → `expect` (`conflict`, con l'ultimo `r`) → il protetto (`protected`) → le regole di `a`
 * (`bad_request`) → i tetti (`rate_limited`). Per creare o spostare: la forma → `f` calcolato → `op` già visto → segno
 * (`gone`) → `exists` → le regole di `a` → i tetti.
 *
 * Il tempo passa solo con [alarm], come l'allarme del Durable Object: toglie i pacchetti vecchi (ne resta l'impronta),
 * le file chiuse o ferme, i segni scaduti, gli `op` di più di 7 giorni. **Leggere non scrive niente.**
 */
class FakeGroupQueues(private val clock: () -> Long) {

  /** Un pacchetto o un `fuori`: i byte finché il server li tiene, poi solo l'impronta (SHA-256). */
  class Piece(var bytes: ByteArray?, val hash: ByteArray) {
    constructor(bytes: ByteArray) : this(bytes, PampaCrypto.sha256(bytes))
  }

  /** Un atto nella fila: senza `a`, `pa` e chi l'ha scritto (punto 12). [at] è l'ora del server, che non si legge. */
  class Act(val r: Long, val c: ByteArray, val tk: ByteArray, val pk: List<Piece>, val out: List<Piece>, val at: Long) {
    val packetsGone: Boolean get() = (pk + out).any { it.bytes == null }

    /** I byte che contano per le pagine: `c`, `tk`, i pacchetti che ci sono e 32 byte per ogni impronta. */
    val size: Long get() = c.size.toLong() + tk.size + (pk + out).sumOf { (it.bytes?.size ?: 32).toLong() }
  }

  /** Una fila: gli amministratori e il protetto di adesso, gli atti, l'ultimo numero, se è chiusa. */
  class Queue(val f: String, var admins: List<String>, var pa: String?) {
    val acts = ArrayList<Act>()
    var last = 0L
    var lastActAt = 0L
    var closedAt: Long? = null
  }

  /** Le manopole del server ostile: ognuna, se c'è, cambia quello che il server fa o rende. */
  class Hostile {
    /** File diverse a persone diverse: per l'account e la fila chiesta, l'id della fila da usare (vedi [fork]). */
    var redirect: ((account: String, f: String) -> String?)? = null

    /** Atti nascosti o cambiati alla lettura: riceve gli atti dopo `since` e rende quelli da dare. */
    var tamperRead: ((account: String, f: String, acts: List<Act>) -> List<Act>)? = null

    /** Le prossime [loseWrites] scritture riescono, ma la risposta si perde ([IOException]). */
    var loseWrites = 0

    /** F8.132c · Chiamata quando una risposta si perde ([loseWrites]): una prova fa cadere la rete subito dopo. */
    var afterLost: (() -> Unit)? = null

    /**
     * F8.132 · Chiamata all'inizio di ogni scrittura di un atto, con l'account e la fila: qui una prova fa passare
     * qualcun altro prima (un atto in più nella fila, [append]), per i `conflict`.
     */
    var beforeWrite: ((account: String, f: String) -> Unit)? = null
  }

  private class Seen(val print: String, val response: JsonObject, val at: Long)

  private class Counter(val until: Long, var n: Int)

  private class Refuse(val status: Int, val code: String, override val message: String, val reason: String? = null, val last: Long? = null, val retryAfter: Long? = null) : Exception(message)

  private class Incoming(val c: ByteArray, val tk: ByteArray, val pk: List<ByteArray>, val out: List<ByteArray>) {
    val size: Long get() = c.size.toLong() + tk.size + pk.sumOf { it.size.toLong() } + out.sumOf { it.size.toLong() }
  }

  val hostile = Hostile()
  val queues = HashMap<String, Queue>()

  /** I segni delle file cancellate: l'id e la scadenza, nient'altro (punto 17). */
  val marks = HashMap<String, Long>()
  private val ops = HashMap<String, Seen>()
  private val counters = HashMap<String, Counter>()
  private var forks = 0

  /** Il tempo passa: l'allarme del server, che fa tutte le pulizie delle durate di S16.2. */
  fun alarm() {
    val now = clock()
    for (q in queues.values) dropOldPackets(q, now)
    for (q in queues.values.toList()) {
      val due = q.closedAt?.let { it + CLOSED_KEEP } ?: (q.lastActAt + IDLE_KEEP)
      if (due <= now) delete(q.f, due + MARK_KEEP)
    }
    marks.entries.removeAll { it.value <= now }
    ops.entries.removeAll { it.value.at + OP_KEEP <= now }
    counters.entries.removeAll { it.value.until <= now }
  }

  /** Cancellazione anticipata del server ostile: via la fila, col segno ([mark]) o senza. */
  fun erase(f: String, mark: Boolean = true) {
    delete(f, if (mark) clock() + MARK_KEEP else null)
  }

  /**
   * F8.132 · Un atto messo in coda alla fila [f] senza i controlli: quello di un amministratore che scrive prima di me, o
   * di un server che mente. Rende il numero dato all'atto.
   */
  fun append(f: String, c: ByteArray, tk: ByteArray, pk: List<ByteArray> = emptyList(), out: List<ByteArray> = emptyList()): Long {
    val q = queues.getValue(f)
    val r = q.last + 1
    q.acts += Act(r, c, tk, pk.map(::Piece), out.map(::Piece), clock())
    q.last = r
    q.lastActAt = clock()
    return r
  }

  /** Una copia della fila [f] con un id suo, da dare ad alcune persone con [Hostile.redirect]. */
  fun fork(f: String): String {
    val q = queues.getValue(f)
    val id = "$f~${++forks}"
    queues[id] = Queue(id, q.admins, q.pa).also { c ->
      c.acts += q.acts.map { a -> Act(a.r, a.c, a.tk, a.pk.map { Piece(it.bytes, it.hash) }, a.out.map { Piece(it.bytes, it.hash) }, a.at) }
      c.last = q.last; c.lastActAt = q.lastActAt; c.closedAt = q.closedAt
    }
    return id
  }

  /** F8.132 · Passo 7 · Il server butta prima del tempo i pacchetti e i `fuori` dell'atto [r] di [f]: ne resta l'impronta. */
  fun dropPackets(f: String, r: Long) {
    val a = queues.getValue(f).acts.first { it.r == r }
    (a.pk + a.out).forEach { it.bytes = null }
  }

  /** F8.132 · Passo 7 · L'atto [r] di [f] con un altro `c` (su una copia della fila data a qualcuno con [Hostile.redirect]). */
  fun replace(f: String, r: Long, c: ByteArray) {
    val q = queues.getValue(f)
    val i = q.acts.indexOfFirst { it.r == r }
    val a = q.acts[i]
    q.acts[i] = Act(a.r, c, a.tk, a.pk, a.out, a.at)
  }

  /** Tutto quello che il server tiene, in un testo solo: per provare che leggere non scrive niente. */
  fun dump(): String = buildString {
    for (q in queues.values.sortedBy { it.f }) {
      append("q ${q.f} a=${q.admins} pa=${q.pa} last=${q.last} at=${q.lastActAt} closed=${q.closedAt}\n")
      for (a in q.acts) append(" ${a.r} ${a.at} ${hex(a.c)} ${hex(a.tk)} ${(a.pk + a.out).joinToString { (it.bytes?.let(::hex) ?: "-") + "/" + hex(it.hash) }}\n")
    }
    for ((f, until) in marks.toSortedMap()) append("m $f $until\n")
    for ((k, s) in ops.toSortedMap()) append("o $k ${s.print} ${s.at} ${s.response}\n")
    for ((k, c) in counters.toSortedMap()) append("c $k ${c.until} ${c.n}\n")
  }

  internal fun route(path: String, body: JsonObject, account: String, mailbox: String?): PeopleResponse = try {
    PeopleResponse(200, when (path) {
      "/v1/people/fila" -> create(body, account, mailbox)
      "/v1/people/fila/atto" -> write(body, account, mailbox)
      "/v1/people/fila/leggi" -> read(body, account, mailbox)
      else -> throw Refuse(404, "not_found", "Rotta sconosciuta: $path")
    })
  } catch (e: Refuse) {
    PeopleResponse(e.status, buildJsonObject {
      put("error", e.code)
      put("message", e.message)
      e.reason?.let { put("reason", it) }
      e.last?.let { put("last", it) }
      e.retryAfter?.let { put("retryAfter", it) }
    })
  }

  // --- Crea o sposta -------------------------------------------------------------------------------------------------

  private fun create(b: JsonObject, account: String, mailbox: String?): JsonObject {
    val now = clock()
    val moving = b.containsKey("x")
    if (moving == b.containsKey("n")) throw bad("Serve «n» per creare o «x» per spostare.", "shape")
    val op = b.id("op")
    val admins = b.boxes("a")
    val pa = b.optBox("pa")
    val act = b.act()
    val r = if (moving) b.number("r", min = 1) else 1L
    val f = if (moving) movedId(b.bytes("x", 32), admins, pa) else createdId(b.bytes("n", 16))
    if (act.size > ACT_MAX) throw Refuse(413, "too_large", "Un atto va fino a 256 KB.")
    seen(f, account, op, b)?.let { return it }
    if (f in marks) throw Refuse(410, "gone", "Questa fila è stata cancellata: l'id non si ricrea.")
    if (f in queues) throw Refuse(409, "exists", "Questa fila c'è già.")
    checkAdmins(admins, pa, closing = false)
    if (!moving) {
      if (mailbox == null || admins != listOf(mailbox) || pa != mailbox) throw bad("Chi crea è il solo amministratore e il protetto.", "creator")
      if (act.out.isNotEmpty()) throw bad("Una fila nuova non toglie nessuno.", "out")
    } else if (mailbox == null || mailbox !in admins) {
      throw bad("Chi sposta la fila sta fra gli amministratori.", "mover")
    }
    charge(f, account, byPa = mailbox == pa, now)
    val q = Queue(f, admins, pa)
    q.acts += act.toAct(r, now)
    q.last = r
    q.lastActAt = now
    queues[f] = q
    return done(f, account, op, b, buildJsonObject { put("f", f); put("r", r) }, now)
  }

  // --- Un atto -------------------------------------------------------------------------------------------------------

  private fun write(b: JsonObject, account: String, mailbox: String?): JsonObject {
    val now = clock()
    val asked = b.id("f")
    val expect = b.number("expect", min = 0)
    val op = b.id("op")
    val admins = b.boxes("a")
    val pa = b.optBox("pa")
    val act = b.act()
    if (act.size > ACT_MAX) throw Refuse(413, "too_large", "Un atto va fino a 256 KB.")
    val f = hostile.redirect?.invoke(account, asked) ?: asked
    hostile.beforeWrite?.invoke(account, f)
    seen(f, account, op, b)?.let { return it }
    // F8.132 · Passo 8 · Come S16 (`routes/fila.ts`; lo conta la prova d'incontro): `gone` senza `reason`, chiusa o
    // cancellata che sia.
    val q = queues[f] ?: if (f in marks) throw Refuse(410, "gone", "Questa fila è stata cancellata.") else throw Refuse(404, "not_found", "Nessuna fila con questo id.")
    if (q.closedAt != null) throw Refuse(410, "gone", "Questa fila è chiusa.")
    if (mailbox == null || mailbox !in q.admins) throw Refuse(403, "not_admin", "Non sei fra gli amministratori di questa fila.")
    if (expect != q.last) throw Refuse(409, "conflict", "La fila è andata avanti.", last = q.last)
    val current = q.pa
    if (current == null) {
      if (pa != null) throw Refuse(403, "protected", "Un protetto sparito non torna.", "returns")
    } else {
      if ((pa != current || current !in admins) && mailbox != current) throw Refuse(403, "protected", "Solo il protetto si toglie o si cambia.", "only_pa")
      if (pa != null && pa != current && pa !in admins) throw Refuse(403, "protected", "Il protetto nuovo sta fra gli amministratori.", "new_pa")
    }
    checkAdmins(admins, pa, closing = admins.isEmpty())
    charge(f, account, byPa = mailbox == current, now)
    val r = q.last + 1
    q.acts += act.toAct(r, now)
    q.last = r
    q.lastActAt = now
    q.admins = admins
    q.pa = pa
    if (admins.isEmpty()) q.closedAt = now
    while (q.acts.size > MAX_ACTS) q.acts.removeAt(0)
    return done(f, account, op, b, buildJsonObject { put("r", r) }, now)
  }

  /** `a` non vuota salvo la chiusura (e allora niente `pa`), al più 10 caselle, senza doppioni, `pa` in `a`. */
  private fun checkAdmins(admins: List<String>, pa: String?, closing: Boolean) {
    if (closing) {
      if (pa != null) throw bad("Chi chiude la fila non manda «pa».", "pa")
      return
    }
    if (admins.isEmpty()) throw bad("«a» non può essere vuota.", "a_empty")
    if (admins.size > ADMINS) throw bad("Al più $ADMINS amministratori.", "a_size")
    if (admins.toSet().size != admins.size) throw bad("«a» ha un doppione.", "a_twice")
    if (pa != null && pa !in admins) throw bad("«pa» sta in «a».", "pa")
  }

  /** I tetti: 200 atti al giorno per gruppo (quelli del protetto fuori), 50 per account e gruppo, 10 al minuto. */
  private fun charge(f: String, account: String, byPa: Boolean, now: Long) {
    val dayEnd = (now / DAY + 1) * DAY
    val minuteEnd = (now / MINUTE + 1) * MINUTE
    val group = "g|$f|$dayEnd"
    val mine = "a|$account|$f|$dayEnd"
    val minute = "m|$account|$minuteEnd"
    fun full(k: String, max: Int) = (counters[k]?.n ?: 0) >= max
    fun secondsTo(until: Long) = (until - now + 999) / 1000
    if (!byPa && full(group, GROUP_DAY)) throw Refuse(429, "rate_limited", "Oggi questo gruppo ha cambiato abbastanza.", "group_day", retryAfter = secondsTo(dayEnd))
    if (full(mine, ACCOUNT_GROUP_DAY)) throw Refuse(429, "rate_limited", "Oggi hai cambiato abbastanza questo gruppo.", "account_group_day", retryAfter = secondsTo(dayEnd))
    if (full(minute, ACCOUNT_MINUTE)) throw Refuse(429, "rate_limited", "Troppi cambiamenti in un minuto.", "account_minute", retryAfter = secondsTo(minuteEnd))
    if (!byPa) counters.getOrPut(group) { Counter(dayEnd, 0) }.n++
    counters.getOrPut(mine) { Counter(dayEnd, 0) }.n++
    counters.getOrPut(minute) { Counter(minuteEnd, 0) }.n++
  }

  /** `op` già visto per fila e account, entro 7 giorni: stesso corpo, la risposta di allora; corpo diverso, `op_reused`. */
  private fun seen(f: String, account: String, op: String, b: JsonObject): JsonObject? {
    val s = ops["$f|$account|$op"] ?: return null
    if (s.print != bodyPrint(b)) throw Refuse(409, "op_reused", "Questo tentativo aveva un altro corpo.")
    return s.response
  }

  private fun done(f: String, account: String, op: String, b: JsonObject, response: JsonObject, now: Long): JsonObject {
    ops["$f|$account|$op"] = Seen(bodyPrint(b), response, now)
    if (hostile.loseWrites > 0) {
      hostile.loseWrites--
      hostile.afterLost?.invoke()
      throw IOException("risposta persa dopo la scrittura")
    }
    return response
  }

  // --- La lettura ----------------------------------------------------------------------------------------------------

  private fun read(b: JsonObject, account: String, mailbox: String?): JsonObject {
    val asked = b.id("f")
    val since = b.number("since", min = 0)
    val f = hostile.redirect?.invoke(account, asked) ?: asked
    val q = queues[f] ?: if (f in marks) throw Refuse(410, "deleted", "Questa fila è stata cancellata.") else throw Refuse(404, "not_found", "Nessuna fila con questo id.")
    var rows: List<Act> = q.acts.filter { it.r > since }
    hostile.tamperRead?.let { rows = it(account, asked, rows) }
    val page = ArrayList<Act>()
    var bytes = 0L
    for (a in rows) {
      if (page.size >= PAGE_ACTS || (page.isNotEmpty() && bytes + a.size > PAGE_BYTES)) break
      page += a
      bytes += a.size
    }
    return buildJsonObject {
      putJsonArray("acts") {
        for (a in page) addJsonObject {
          put("r", a.r)
          put("c", PampaBase64.encode(a.c))
          put("tk", PampaBase64.encode(a.tk))
          if (a.packetsGone) {
            putJsonArray("pkh") { a.pk.forEach { add(JsonPrimitive(PampaBase64.encode(it.hash))) } }
            putJsonArray("outh") { a.out.forEach { add(JsonPrimitive(PampaBase64.encode(it.hash))) } }
          } else {
            putJsonArray("pk") { a.pk.forEach { add(JsonPrimitive(PampaBase64.encode(it.bytes!!))) } }
            putJsonArray("out") { a.out.forEach { add(JsonPrimitive(PampaBase64.encode(it.bytes!!))) } }
          }
        }
      }
      put("last", q.last)
      put("more", page.size < rows.size)
      put("closed", q.closedAt != null)
      putJsonObject("me") {
        put("admin", mailbox != null && mailbox in q.admins)
        put("protected", mailbox != null && mailbox == q.pa)
      }
    }
  }

  // --- Le durate -----------------------------------------------------------------------------------------------------

  /**
   * I pacchetti (e i `fuori`) delle epoche superate da più di 30 giorni, tranne quelli degli ultimi 20 cambi d'epoca. Il
   * server non sa le epoche: un cambio d'epoca è un atto con dei pacchetti, ed è superato quando arriva il cambio dopo.
   */
  private fun dropOldPackets(q: Queue, now: Long) {
    val changes = q.acts.filter { it.pk.isNotEmpty() }
    for (i in 0 until changes.size - KEEP_EPOCHS) {
      if (changes[i + 1].at + PACKET_KEEP <= now) (changes[i].pk + changes[i].out).forEach { it.bytes = null }
    }
  }

  private fun delete(f: String, markUntil: Long?) {
    queues.remove(f)
    ops.keys.removeAll { it.startsWith("$f|") }
    counters.keys.removeAll { it.startsWith("g|$f|") || (it.startsWith("a|") && it.split('|')[2] == f) }
    if (markUntil != null) marks[f] = markUntil
  }

  // --- Gli id e le forme ---------------------------------------------------------------------------------------------

  private fun createdId(n: ByteArray): String = PampaBase64.encode(PampaCrypto.sha256(NEW_LABEL.toByteArray(Charsets.UTF_8), n).copyOf(16))

  /** I byte dello spostamento del punto 17, rifatti dal server senza le regole di `a` (quelle vengono dopo). */
  private fun movedId(x: ByteArray, admins: List<String>, pa: String?): String {
    if (admins.size > 255) throw bad("«a» troppo lunga.", "a_size")
    val out = ByteArrayOutputStream()
    out.write(MOVE_LABEL.toByteArray(Charsets.UTF_8))
    out.write(x)
    out.write(admins.size)
    fun box(s: String) = s.toByteArray(Charsets.UTF_8).let { out.write(it.size); out.write(it) }
    admins.forEach(::box)
    if (pa == null) out.write(0) else { out.write(1); box(pa) }
    return PampaBase64.encode(PampaCrypto.sha256(out.toByteArray()).copyOf(16))
  }

  private fun Incoming.toAct(r: Long, now: Long) = Act(r, c, tk, pk.map(::Piece), out.map(::Piece), now)

  private fun JsonObject.act() = Incoming(bytes("c"), bytes("tk"), list("pk").map { decode(it, "pk") }, list("out").map { decode(it, "out") })

  private fun JsonObject.text(k: String): String =
    (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw bad("Manca «$k».", "shape")

  /** Un id di 16 byte in base64url (22 caratteri): `f`, `op`, una casella. */
  private fun JsonObject.id(k: String): String = text(k).also { if (!isId(it)) throw bad("«$k» non è un id.", "shape") }

  private fun JsonObject.bytes(k: String, size: Int? = null): ByteArray {
    val b = decode(text(k), k)
    if (size != null && b.size != size) throw bad("«$k» deve avere $size byte.", "shape")
    return b
  }

  private fun JsonObject.list(k: String): List<String> =
    ((this[k] as? JsonArray) ?: throw bad("Manca «$k».", "shape")).map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: throw bad("«$k» non valido.", "shape") }

  private fun JsonObject.boxes(k: String): List<String> = list(k).onEach { if (!isId(it)) throw bad("«$k» ha una casella non valida.", "shape") }

  private fun JsonObject.optBox(k: String): String? {
    val v = this[k] ?: return null
    if (v is JsonNull) return null
    return id(k)
  }

  private fun JsonObject.number(k: String, min: Long): Long =
    (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.takeIf { it in min..U32_MAX } ?: throw bad("«$k» non valido.", "shape")

  private fun decode(s: String, k: String): ByteArray {
    val b = runCatching { PampaBase64.decode(s) }.getOrElse { throw bad("«$k» non è base64url.", "shape") }
    if (b.isEmpty()) throw bad("«$k» è vuoto.", "shape")
    return b
  }

  private fun isId(s: String) = s.length == 22 && runCatching { PampaBase64.decode(s).size == 16 }.getOrDefault(false)

  private fun bad(message: String, reason: String) = Refuse(400, "bad_request", message, reason)

  companion object {
    const val DAY = 86_400_000L
    const val MINUTE = 60_000L
    const val ADMINS = 10
    const val ACT_MAX = 256L * 1024
    const val MAX_ACTS = 500
    const val PAGE_ACTS = 50
    const val PAGE_BYTES = 1024L * 1024
    const val GROUP_DAY = 200
    const val ACCOUNT_GROUP_DAY = 50
    const val ACCOUNT_MINUTE = 10
    const val KEEP_EPOCHS = 20
    const val OP_KEEP = 7 * DAY
    const val PACKET_KEEP = 30 * DAY
    const val CLOSED_KEEP = 30 * DAY

    /** 12 mesi dopo l'ultimo atto: 365 giorni. */
    const val IDLE_KEEP = 365 * DAY

    /** Il segno, 13 mesi: 396 giorni (365 + 31). */
    const val MARK_KEEP = 396 * DAY
    const val U32_MAX = 0xFFFFFFFFL
    const val NEW_LABEL = "pampa/v1/gruppo-fila-nuova|"
    const val MOVE_LABEL = "pampa/v1/gruppo-fila|"

    /** L'impronta del corpo, per riconoscere `op_reused`: SHA-256 del JSON con le chiavi in ordine, senza spazi. */
    fun bodyPrint(b: JsonObject): String = hex(PampaCrypto.sha256(canonical(b).toByteArray(Charsets.UTF_8)))

    private fun canonical(e: JsonElement): String = when (e) {
      is JsonObject -> e.entries.sortedBy { it.key }.joinToString(",", "{", "}") { JsonPrimitive(it.key).toString() + ":" + canonical(it.value) }
      is JsonArray -> e.joinToString(",", "[", "]") { canonical(it) }
      else -> e.toString()
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
  }
}
