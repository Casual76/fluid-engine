package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.SealRite
import dev.antigravity.fluidengine.account.chat.SealRite.Facts
import dev.antigravity.fluidengine.account.chat.SealRite.Shown
import dev.antigravity.fluidengine.account.chat.SealRite.State
import dev.antigravity.fluidengine.account.chat.SealRite.Who
import java.security.MessageDigest

// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
// F8.115c · Il banco esaustivo del rito della parola (`stati.md` § 9–10 nella cartella di consegna di F8.115)
// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
//
// Due persone (A = Ada, B = Bruno), due dispositivi ciascuna (A1, A2, B1, B2). Ogni busta va ai dispositivi dell'altra
// persona e, come copia, agli altri dispositivi di chi la manda; ogni invio è una busta a sé. Il banco visita tutti gli
// stati raggiungibili da un copione: ogni busta in viaggio arriva subito, più tardi, mai (perdite contate) o due volte
// (doppioni contati); i gesti del copione e gli scatti del tempo si mescolano con le consegne in ogni modo. A ogni passo
// controlla G1 (L1 e L2 contati a parte), G3, G4, G5, le voci per Mail e, per lo Store vero e per il finto, che la
// risposta vera a «posso scrivere?» sia quella della macchina. Alla quiete fa le due continuazioni del modello Python
// («silenzio» e «conversazione») e controlla G2, G1 senza limiti e l'accordo.
//
// I dispositivi sono dietro [RiteBackend]: la macchina sola ([MachineRite]), lo Store vero (le prove di engine-people)
// o il finto della Chat (le prove di questo modulo). Il mondo li fa ripartire, ramo per ramo, dal loro stato salvato.

/** Una busta del rito nel banco: [kind] `P` proposta (con la nascita in [at]), `K` un «sì» (con la sua ora), `M` un
 *  messaggio sigillato, `V` un via, `C` un messaggio in chiaro. [by] è la persona che la manda (`A` o `B`). F8.115d ·
 *  [genuine]: la prova (o il contenuto) è vera; una busta di chi mente no, e chi ha la chiave la butta. */
data class RiteEnvelope(val kind: Char, val s: String?, val by: Char, val at: Long, val genuine: Boolean = true) {
  override fun toString() = buildString {
    append(kind)
    s?.let { append(' ').append(it) }
    append(" di ").append(by)
    if (kind != 'V') append(" @").append(RiteBench.clock(at))
    if (!genuine) append(" falsa")
  }
}

/** Una busta per il dispositivo [to]. [payload] è quello che il dispositivo riceve davvero (l'evento delle persone per
 *  lo Store vero), ignorato nel confronto fra stati. */
class RiteItem(val env: RiteEnvelope, val to: String, val payload: Any? = null)

/** La risposta di un dispositivo a «posso scrivere?» (`chat.send`). */
enum class RiteSend { SEALED, NEEDS_WORD, WAITING, OPEN }

/** Il descrittore che Mail tiene: i fatti che porta (per i controlli di G4) e i suoi byte ([data]). */
class RiteDescriptor(val s: String, val author: Char, val born: Long, val state: String, val data: Any?) {
  val key: String get() = "$s|$author|$born|$state"
}

/** Uno dei quattro dispositivi del banco. Ogni gesto lavora all'ora del mondo ([RiteBackend.now]). */
interface RiteDevice {
  val id: String

  /** I fatti del rito qui. */
  fun facts(): Map<String, Facts>

  /** Le chiavi dei sigilli aperte qui. */
  fun keys(): Set<String>

  /** La risposta vera a «posso scrivere?», senza mandare niente. */
  fun check(): RiteSend

  /** Uno stato in parole, per riconoscere gli stati uguali (oltre ai fatti e alle chiavi). */
  fun extra(): String = ""

  /** «Proponi» con la parola del sigillo [name] (il banco dà a ogni sigillo la sua). */
  fun begin(name: String)

  /** La parola giusta per la proposta mostrata qui, se ce n'è una. */
  fun enter()

  /** «Togli», «Annulla» o «Rifiuta». */
  fun remove()

  /** «Richiudi». */
  fun forget()

  /** Lo Store riparte dal suo file. */
  fun reboot()

  /** Scrive un messaggio, se può: sigillato o in chiaro. */
  fun send()

  /** Un membro che mente: un messaggio «sigillato» col sigillo [s], senza il rito. */
  fun lie(s: String)

  /** F8.115d · Chi deve accettare mente: un «sì» per la proposta [s] con una prova falsa, senza aver scritto la parola. */
  fun lieOk(s: String)

  /** Il descrittore del sigillo mostrato, come lo tiene Mail, o `null`. */
  fun descriptor(): RiteDescriptor?

  /** Esce e rientra senza backup: niente fatti, niente chiavi. */
  fun wipe()

  /** `enter` col descrittore [d] e la parola giusta (un ripristino). */
  fun restore(d: RiteDescriptor)

  fun receive(item: RiteItem)

  /** Il giro dello Store. */
  fun tick()

  /** Le voci per Mail dall'ultima chiamata (la risposta a `begin` conta come voce `proposed`). */
  fun notices(): List<Shown>

  fun save(): Any

  fun load(saved: Any)
}

/** I quattro dispositivi, l'ora del mondo e le buste mandate. */
interface RiteBackend {
  /** A1, A2, B1, B2, in quest'ordine. */
  val devices: List<RiteDevice>

  var now: Long

  /** Il nome del sigillo numero [n] del copione: i nomi stanno nello stesso ordine dei numeri. */
  fun name(n: Int): String

  /** Le buste mandate dall'ultima chiamata, una per destinatario. */
  fun drain(): List<RiteItem>

  /** Le risposte vere confrontate con la macchina (per la macchina sola non serve). */
  val checksParity: Boolean get() = true
}

/**
 * Un copione e i suoi limiti: scatti liberi, doppioni, perdite per sempre; [liar] la persona che mente.
 * [skips]: gli **scavalcamenti**. Ogni dispositivo riceve le sue buste nell'ordine in cui sono partite, salvo al più
 * [skips] volte in tutto il ramo una busta che ne sorpassa altre dirette allo stesso dispositivo; fra dispositivi
 * diversi gli ordini sono tutti. Con [ALL_ORDERS] (di serie) ogni ordine: il banco intero, come il modello Python.
 * [lossy] (F8.115d, facoltativo): le perdite solo su quel percorso (tipo, sigillo del copione, dispositivo), per una
 * prova al contrario che con tutte le perdite non arriva al suo ramo entro il limite.
 */
class RiteScenario(
  val name: String, val script: List<List<String>>, val ticks: Int = 0, val dups: Int = 0, val losses: Int = 1,
  val liar: Char? = null, val skips: Int = ALL_ORDERS, val lossy: Triple<Char, Int, String>? = null,
) {
  /** Lo stesso copione con limiti diversi (per uno Store più lento della macchina). */
  fun with(ticks: Int = this.ticks, dups: Int = this.dups, losses: Int = this.losses, skips: Int = this.skips) =
    RiteScenario(
      "$name (scatti $ticks, doppioni $dups, perdite $losses${if (skips == ALL_ORDERS) "" else ", scavalcamenti $skips"})",
      script, ticks, dups, losses, liar, skips, lossy,
    )

  companion object {
    /** Nessun limite agli scavalcamenti: ogni busta può arrivare dopo qualunque altra. */
    const val ALL_ORDERS = Int.MAX_VALUE

    /** Un copione scritto come «begin A1 5; enter B1; send A2». */
    fun of(
      name: String, script: String, ticks: Int = 0, dups: Int = 0, losses: Int = 1, liar: Char? = null, skips: Int = ALL_ORDERS,
      lossy: Triple<Char, Int, String>? = null,
    ) = RiteScenario(name, script.split(';').map { it.trim().split(' ') }, ticks, dups, losses, liar, skips, lossy)
  }
}

/** Che cosa ha trovato una corsa: stati, quieti, violazioni con il primo esempio, limiti contati. */
class RiteReport(val scenario: String) {
  var states = 0
  var quiet = 0
  var millis = 0L
  val violations = LinkedHashMap<String, Int>()
  val examples = LinkedHashMap<String, Pair<String, List<String>>>()
  val limits = LinkedHashMap<String, Int>()

  fun bad(kind: String, trace: List<String>, detail: String) {
    violations[kind] = (violations[kind] ?: 0) + 1
    examples.putIfAbsent(kind, detail to trace)
  }

  fun limit(kind: String) {
    limits[kind] = (limits[kind] ?: 0) + 1
  }

  override fun toString() = buildString {
    append("$scenario: $states stati, $quiet quieti, ${millis / 1000.0} s | violazioni ${violations.ifEmpty { 0 }} | $limits")
    for ((kind, ex) in examples) {
      append("\n  $kind: ${ex.first}")
      for (x in ex.second) append("\n     $x")
    }
  }
}

object RiteBench {
  const val HOUR = 3_600_000L
  const val DAY = 24 * HOUR

  /** I 7 giorni sono 3 scatti; l'eco e il via rimandato 2 volte (meno della scadenza), come nel modello Python. */
  const val EXP = 3
  const val ECHOES = 2
  val TIMING = SealRite.Timing(EXP * DAY, DAY, HOUR, echoes = ECHOES)

  /** Le continuazioni dalla quiete vanno oltre ogni scadenza e ogni rinvio. */
  const val HORIZON = EXP + ECHOES + 2

  /** Il 30 novembre 2026 a mezzogiorno UTC, come il finto della Chat. */
  const val START = 1_796_040_000_000L

  val DEVICES = listOf("A1", "A2", "B1", "B2")

  /** L'ora del mondo: gli scatti sono giorni, i gesti del copione 10 secondi l'uno dall'altro. */
  fun at(tick: Int, step: Int) = START + tick * DAY + step * 10_000L

  /** Un'ora del banco in parole: «g2+30s». */
  fun clock(at: Long): String = if (at < START) "$at" else "g${(at - START) / DAY}+${(at - START) % DAY / 1000}s"

  /** La parola del sigillo [name]: diversa per ogni sigillo, così due proposte dello stesso dispositivo sono due. */
  fun word(name: String) = "parola del sigillo $name"

  fun person(d: String) = d[0]

  fun other(p: Char) = if (p == 'A') 'B' else 'A'

  fun who(me: Char, p: Char) = if (p == me) Who.ME else Who.PEER

  /** Lo stato che la macchina dice per [facts], e la risposta che ne viene con le chiavi [keys]. */
  fun expected(facts: Map<String, Facts>, keys: Set<String>, now: Long): RiteSend = when (val st = SealRite.state(facts, now, TIMING)) {
    is State.Active -> if (st.s in keys) RiteSend.SEALED else RiteSend.NEEDS_WORD
    State.None -> RiteSend.OPEN
    else -> RiteSend.WAITING
  }

  /** Esplora [scenario] su [backend]. [limit]: oltre quel numero di stati la corsa si ferma con la violazione `limite`. */
  fun explore(backend: RiteBackend, scenario: RiteScenario, limit: Int = 2_000_000, stopOn: String? = null): RiteReport =
    Explorer(backend, scenario, limit, stopOn).run()

  /**
   * Il banco lungo: `gradlew … -PriteLungo` (la proprietà di sistema `rite.lungo`). Ogni caso gira con i limiti interi,
   * tutti gli ordini di consegna, fino a [LONG_LIMIT] stati; il limite raggiunto si dice e non fa cadere la prova.
   */
  val LONG: Boolean get() = System.getProperty("rite.lungo").toBoolean()

  /** Gli stati di un caso nel banco lungo, come nel modello Python. */
  const val LONG_LIMIT = 12_000_000

  /**
   * Un caso che non deve trovare niente: [quick] di serie, [full] nel banco lungo ([LONG]). Cade con una violazione
   * (fuori dal banco lungo anche col limite di [limit] stati) o se nessun ramo arriva alla quiete.
   */
  fun clean(backend: RiteBackend, full: RiteScenario, quick: RiteScenario, limit: Int): RiteReport {
    val r = if (LONG) explore(backend, full, LONG_LIMIT) else explore(backend, quick, limit)
    println(r)
    val bad = if (LONG) r.violations - "limite" else r.violations
    if (bad.isNotEmpty() || r.quiet == 0) throw AssertionError(r.toString())
    return r
  }
}

// ── Il mondo ─────────────────────────────────────────────────────────────────────────────────────────────────────────

private data class ItemKey(val env: RiteEnvelope, val to: String) {
  override fun toString() = "$env → $to"
}

/** Il mondo in un istante. Le mappe e gli insiemi non si cambiano: ogni passo ne fa di nuovi. */
private class World(
  val tick: Int,
  val step: Int,
  val ticks: Int,
  val dups: Int,
  val losses: Int,
  /** Gli scavalcamenti usati nel ramo (solo se il copione li limita). */
  val skips: Int,
  /** Lo stato salvato di ogni dispositivo, e la sua impronta. */
  val saved: List<Any>,
  val prints: List<String>,
  /** Per i controlli: i fatti, le chiavi e la risposta di ogni dispositivo in questo stato. */
  val facts: List<Map<String, Facts>>,
  val keys: List<Set<String>>,
  val sends: List<RiteSend>,
  val pending: Map<ItemKey, Int>,
  /** Le buste in viaggio nell'ordine di partenza (una per chiave: le copie uguali dopo la prima non contano). */
  val order: List<ItemKey>,
  val fast: Map<ItemKey, Int>,
  val payloads: Map<ItemKey, Any?>,
  val delivered: Set<ItemKey>,
  /** Le buste arrivate a ogni dispositivo dall'ultima uscita (per i rinvii uguali: arrivano subito o si perdono). */
  val seen: List<Set<RiteEnvelope>>,
  val snaps: Map<String, RiteDescriptor>,
  /** I sigilli tolti da un gesto; quelli per cui chi accetta ha scritto la parola; nascita e autore di ognuno. */
  val intents: Set<String>,
  val entered: Set<String>,
  val borns: Map<String, Pair<Char, Long>>,
  /** Quello che Mail di ogni dispositivo sa: l'ultima voce di ogni sigillo. */
  val mail: List<Map<String, String>>,
  /** F8.115d · I sigilli su cui chi mente ha mandato una busta falsa (un messaggio o un «sì»). */
  val lies: Set<String> = emptySet(),
) {
  fun now() = RiteBench.at(tick, step)

  /** L'impronta, calcolata una volta. */
  val hash: Long by lazy { print(ordered = orderedPrints) }

  /** Se le impronte contano l'ordine (scavalcamenti limitati): lo decide l'esploratore per tutti i mondi del caso. */
  var orderedPrints = false

  /**
   * L'impronta dello stato (64 bit, come il modello Python). Con gli scavalcamenti limitati ([ordered]) conta anche
   * l'ordine delle buste in viaggio verso ogni dispositivo.
   */
  fun print(withCounters: Boolean = true, ordered: Boolean = false): Long {
    val sb = StringBuilder(512)
    sb.append(tick).append('|').append(step)
    if (withCounters) sb.append('|').append(ticks).append('|').append(dups).append('|').append(losses).append('|').append(skips)
    for (p in prints) sb.append('\n').append(p)
    if (ordered) {
      sb.append("\nP").append(RiteBench.DEVICES.map { d -> order.filter { it.to == d }.map { "${it}x${pending[it]}" } })
    } else {
      sb.append("\nP").append(pending.entries.map { "${it.key}x${it.value}" }.sorted())
    }
    sb.append("\nF").append(fast.entries.map { "${it.key}x${it.value}" }.sorted())
    if (withCounters) sb.append("\nD").append(delivered.map { it.toString() }.sorted())
    sb.append("\nS").append(seen.map { s -> s.map { it.toString() }.sorted() })
    sb.append("\nN").append(snaps.entries.map { "${it.key}=${it.value.key}" }.sorted())
    sb.append("\nI").append(intents.sorted()).append(entered.sorted()).append(borns.toSortedMap()).append(lies.sorted())
    sb.append("\nM").append(mail.map { it.toSortedMap() })
    val h = MessageDigest.getInstance("SHA-1").digest(sb.toString().toByteArray())
    var x = 0L
    for (i in 0 until 8) x = (x shl 8) or (h[i].toLong() and 0xff)
    return x
  }
}

private class Explorer(val b: RiteBackend, val sc: RiteScenario, val limit: Int, val stopOn: String?) {
  val devs = b.devices

  /** Gli scavalcamenti sono limitati: conta l'ordine di partenza delle buste verso ogni dispositivo. */
  val ordered = sc.skips != RiteScenario.ALL_ORDERS
  val ids = devs.map { it.id }
  val report = RiteReport(sc.name)
  val memo = HashMap<Long, Pair<List<Triple<String, String, String>>, List<String>>>()

  /** I dispositivi caricati adesso nel backend (per non ricaricare chi non è cambiato). */
  val loaded = arrayOfNulls<Any>(4)

  fun idx(d: String) = ids.indexOf(d)

  fun run(): RiteReport {
    val t0 = System.currentTimeMillis()
    val w0 = initial()
    val seen = HashSet<Long>()
    val stack = ArrayDeque<Pair<World, Trace?>>()
    stack.addLast(w0 to null)
    while (stack.isNotEmpty()) {
      val (w, trace) = stack.removeLast()
      if (!seen.add(w.hash)) continue
      report.states++
      if (report.states > limit) {
        report.bad("limite", Trace.list(trace), "più di $limit stati")
        break
      }
      checkState(w, trace)
      if (w.step >= sc.script.size && w.pending.isEmpty() && w.fast.isEmpty()) {
        report.quiet++
        val key = w.print(withCounters = false)
        val (out, limits) = memo.getOrPut(key) { quietChecks(w) }
        for ((kind, detail, where) in out) report.bad(kind, Trace.list(trace) + "continua $where", detail)
        for (l in limits) report.limit(l)
      }
      if (stopOn != null && stopOn in report.violations) break
      for ((label, nw) in successors(w)) {
        if (nw.hash in seen) continue
        val nt = Trace(label, trace)
        checkStep(w, nw, label, nt)
        stack.addLast(nw to nt)
      }
    }
    report.millis = System.currentTimeMillis() - t0
    return report
  }

  // ── I passi ────────────────────────────────────────────────────────────────────────────────────────────────────

  fun initial(): World {
    for (d in devs) d.wipe()
    b.drain()
    for (d in devs) d.notices()
    val saved = devs.map { it.save() }
    for (i in 0 until 4) loaded[i] = saved[i]
    return World(
      tick = 0, step = 0, ticks = 0, dups = 0, losses = 0, skips = 0,
      saved = saved, prints = devs.map { print(it) }, facts = devs.map { it.facts() }, keys = devs.map { it.keys() },
      sends = devs.map { it.check() }, pending = emptyMap(), order = emptyList(), fast = emptyMap(), payloads = emptyMap(), delivered = emptySet(),
      seen = List(4) { emptySet() }, snaps = emptyMap(), intents = emptySet(), entered = emptySet(), borns = emptyMap(),
      mail = List(4) { emptyMap() },
    ).also { it.orderedPrints = ordered }
  }

  fun print(d: RiteDevice): String = "${d.id} ${d.facts().mapValues { canon(it.value) }.toSortedMap()} ${d.keys().sorted()} ${d.extra()}"

  /**
   * I fatti per l'impronta, con le ore che il rito confronta solo a giorni: la macchina guarda gli ultimi rinvii con
   * «almeno un'ora» e «almeno 23 ore», e la prima volta vista solo in `min(nascita, prima volta)`. Nel banco i passi
   * distano 10 secondi e gli scatti un giorno: due mondi che differiscono solo per quelle ore dentro lo stesso giorno
   * vanno allo stesso modo, e sono uno. Le ore delle buste (nascita, «detto accettato») restano esatte. Chi ha detto
   * «accettato» è un insieme: si scrive in ordine fisso (lo Store lo rilegge dal file in un ordine suo).
   */
  fun canon(f: Facts): Facts = f.copy(
    said = f.said.sorted().toSet(),
    firstSeen = f.firstSeen?.let { fs -> f.born?.let { minOf(it, fs) } ?: day(fs) },
    lastResend = f.lastResend?.let(::day),
    lastOkResend = f.lastOkResend?.let(::day),
    lastHeal = f.lastHeal?.let(::day),
    lastRecall = f.lastRecall?.let(::day),
    lastPlainRecall = f.lastPlainRecall?.let(::day),
    lastVia = f.lastVia?.let(::day),
  )

  fun day(t: Long): Long = RiteBench.START + Math.floorDiv(t - RiteBench.START, RiteBench.DAY) * RiteBench.DAY

  /** Carica [w] nel backend: solo i dispositivi che non sono già lì. */
  fun load(w: World) {
    b.now = w.now()
    for (i in 0 until 4) {
      if (loaded[i] !== w.saved[i]) {
        devs[i].load(w.saved[i])
        loaded[i] = w.saved[i]
      }
    }
  }

  /** Un passo su [touched] dispositivi: la funzione [op] gira sul mondo caricato, poi si raccoglie il nuovo stato. */
  fun step(
    w: World, touched: List<Int>, tick: Int = w.tick, stepNo: Int = w.step, gesture: Boolean = false,
    op: () -> Unit,
  ): World {
    load(w)
    b.now = RiteBench.at(tick, stepNo)
    op()
    val out = b.drain()
    val saved = w.saved.toMutableList()
    val prints = w.prints.toMutableList()
    val facts = w.facts.toMutableList()
    val keys = w.keys.toMutableList()
    val sends = w.sends.toMutableList()
    val mail = w.mail.toMutableList()
    for (i in touched) {
      saved[i] = devs[i].save()
      loaded[i] = saved[i]
      prints[i] = print(devs[i])
      facts[i] = devs[i].facts()
      keys[i] = devs[i].keys()
      sends[i] = devs[i].check()
      val m = LinkedHashMap(mail[i])
      for (n in devs[i].notices()) m[n.s] = n.event
      mail[i] = m
    }
    // Chi non è stato toccato non deve aver detto niente.
    for (i in 0 until 4) if (i !in touched) check(devs[i].notices().isEmpty()) { "${ids[i]} ha dato voci senza essere toccato" }
    var pending = w.pending
    var order = w.order
    var fast = w.fast
    var payloads = w.payloads
    for (item in out) {
      val k = ItemKey(item.env, item.to)
      if (item.env in w.seen[idx(item.to)]) fast = fast.plus1(k) else {
        if (k !in pending) order = order + k
        pending = pending.plus1(k)
      }
      if (k !in payloads) payloads = payloads + (k to item.payload)
    }
    var intents = w.intents
    var entered = w.entered
    if (gesture) {
      for (item in out) {
        val s = item.env.s ?: continue
        if (item.env.kind == 'V') intents = intents + s
        if (item.env.kind == 'K') entered = entered + s
      }
    }
    return World(
      tick, stepNo, w.ticks, w.dups, w.losses, w.skips, saved, prints, facts, keys, sends, pending, order, fast, payloads,
      w.delivered, w.seen, w.snaps, intents, entered, w.borns, mail, w.lies,
    ).also { it.orderedPrints = ordered }
  }

  fun deliver(w: World, k: ItemKey, fromFast: Boolean, dup: Boolean): World {
    val i = idx(k.to)
    val payload = w.payloads[k]
    val base = if (dup) w else if (fromFast) w.copyWith(fast = w.fast.minus1(k)) else {
      // Le altre copie uguali in viaggio verso lo stesso dispositivo adesso sono rinvii di una busta già arrivata.
      val rest = w.pending.minus1(k)
      val n = rest[k] ?: 0
      if (n > 0) w.copyWith(pending = rest - k, order = w.order - k, fast = w.fast.plusN(k, n)) else w.copyWith(pending = rest, order = w.order - k)
    }
    val nw = step(base, listOf(i)) { devs[i].receive(RiteItem(k.env, k.to, payload)) }
    val seen = nw.seen.toMutableList()
    seen[i] = seen[i] + k.env
    return nw.copyWith(seen = seen, delivered = if (sc.dups > 0) nw.delivered + k else nw.delivered)
  }

  fun tick(w: World): World = step(w, (0 until 4).toList(), tick = w.tick + 1) { for (d in devs) d.tick() }

  fun gesture(w: World, g: List<String>): World {
    val next = w.step + 1
    if (g[0] == "tick") return tick(w).copyWith(step = next)
    val i = idx(g[1])
    val d = devs[i]
    return when (g[0]) {
      "begin" -> {
        val s = b.name(g[2].toInt())
        val nw = step(w, listOf(i), stepNo = next, gesture = true) { d.begin(s) }
        val p = (nw.pending.keys + nw.fast.keys).firstOrNull { it.env.kind == 'P' && it.env.s == s }
        if (p != null && s !in nw.borns) nw.copyWith(borns = nw.borns + (s to (p.env.by to p.env.at))) else nw
      }
      "enter" -> step(w, listOf(i), stepNo = next, gesture = true) { d.enter() }
      "remove" -> step(w, listOf(i), stepNo = next, gesture = true) { d.remove() }
      "forget" -> step(w, listOf(i), stepNo = next, gesture = true) { d.forget() }
      "reboot" -> step(w, listOf(i), stepNo = next, gesture = true) { d.reboot() }
      "send" -> step(w, listOf(i), stepNo = next, gesture = true) { d.send() }
      "lie" -> b.name(g[2].toInt()).let { s -> step(w, listOf(i), stepNo = next, gesture = true) { d.lie(s) }.copyWith(lies = w.lies + s) }
      // Il «sì» falso non è una parola scritta: non entra in `entered` (come nel modello).
      "lie-ok" -> b.name(g[2].toInt()).let { s ->
        step(w, listOf(i), stepNo = next, gesture = true) { d.lieOk(s) }.copyWith(lies = w.lies + s, entered = w.entered)
      }
      "snap" -> {
        // Mail prende il descrittore della voce di adesso: non cambia niente (il dispositivo si ricarica dopo).
        load(w)
        b.now = RiteBench.at(w.tick, next)
        val desc = d.descriptor()
        d.notices()
        b.drain()
        loaded[i] = null
        w.copyWith(step = next, snaps = if (desc == null) w.snaps else w.snaps + (g[2] to desc))
      }
      "wipe" -> {
        val nw = step(w, listOf(i), stepNo = next, gesture = true) { d.wipe() }
        val seen = nw.seen.toMutableList().also { it[i] = emptySet() }
        val mail = nw.mail.toMutableList().also { it[i] = emptyMap() }
        nw.copyWith(seen = seen, mail = mail)
      }
      "restore" -> {
        val desc = w.snaps[g[2]] ?: return w.copyWith(step = next)
        step(w, listOf(i), stepNo = next, gesture = true) { d.restore(desc) }
      }
      else -> error("gesto sconosciuto: $g")
    }
  }

  private fun lossy(k: ItemKey): Boolean =
    sc.lossy?.let { (kind, n, to) -> k.env.kind == kind && k.env.s == b.name(n) && k.to == to } ?: true

  fun successors(w: World): List<Pair<String, World>> {
    val out = ArrayList<Pair<String, World>>()
    if (w.fast.isNotEmpty()) {
      // I rinvii uguali a buste già ricevute arrivano subito (o si perdono): niente altro nel frattempo.
      val k = w.fast.keys.minByOrNull { it.toString() }!!
      out += "arriva $k" to deliver(w, k, fromFast = true, dup = false)
      if (w.losses < sc.losses && lossy(k)) out += "persa $k" to w.copyWith(fast = w.fast.minus1(k), losses = w.losses + 1)
      return out
    }
    if (w.step < sc.script.size) {
      val g = sc.script[w.step]
      out += g.joinToString(" ") to gesture(w, g)
    }
    for (k in w.pending.keys.sortedBy { it.toString() }) {
      if (!ordered) {
        out += "arriva $k" to deliver(w, k, fromFast = false, dup = false)
      } else if (w.order.first { it.to == k.to } == k) {
        out += "arriva $k" to deliver(w, k, fromFast = false, dup = false)
      } else if (w.skips < sc.skips) {
        out += "arriva $k (scavalca)" to deliver(w.copyWith(skips = w.skips + 1), k, fromFast = false, dup = false)
      }
      if (w.losses < sc.losses && lossy(k)) {
        val rest = w.pending.minus1(k)
        out += "persa $k" to w.copyWith(pending = rest, order = if (k in rest) w.order else w.order - k, losses = w.losses + 1)
      }
    }
    if (w.dups < sc.dups) {
      for (k in w.delivered.sortedBy { it.toString() }) {
        if (k !in w.pending) out += "doppione $k" to deliver(w.copyWith(dups = w.dups + 1), k, fromFast = false, dup = true)
      }
    }
    if (w.ticks < sc.ticks) out += "scatto" to tick(w.copyWith(ticks = w.ticks + 1))
    return out
  }

  // ── Le garanzie ────────────────────────────────────────────────────────────────────────────────────────────────

  fun bornOf(w: World, s: String): Pair<Char, Long>? = w.borns[s]

  /** Tolto con una prova autentica: un via voluto da una persona, o il rito completato di un sigillo più nuovo. */
  fun endedGlobally(w: World, s: String): Boolean {
    if (s in w.intents) return true
    val b = bornOf(w, s) ?: return false
    return w.borns.any { (k, v) -> k in w.entered && (v.second > b.second || (v.second == b.second && k > s)) }
  }

  /**
   * Un sigillo del membro che mente, che l'altra persona non ha mai accettato; o (F8.115d) un sigillo su cui chi mente ha
   * mandato una busta falsa senza aver mai scritto la parola.
   */
  fun fake(w: World, s: String) = sc.liar != null && (bornOf(w, s)?.first == sc.liar || s in w.lies) && s !in w.entered

  fun state(w: World, i: Int): State = SealRite.state(w.facts[i], w.now(), RiteBench.TIMING)

  fun aliveForOther(w: World, i: Int): List<Pair<String, String>> {
    val p = RiteBench.other(RiteBench.person(ids[i]))
    return (0 until 4).filter { RiteBench.person(ids[it]) == p }.mapNotNull { e ->
      val st = state(w, e) as? State.Active ?: return@mapNotNull null
      if (endedGlobally(w, st.s) || fake(w, st.s)) null else ids[e] to st.s
    }
  }

  fun expired(f: Facts, now: Long) = SealRite.expired(f, now, RiteBench.TIMING)

  fun checkState(w: World, trace: Trace?) {
    val now = w.now()
    for (i in 0 until 4) {
      val d = ids[i]
      if (w.sends[i] == RiteSend.OPEN) {
        for ((e, s) in aliveForOther(w, i)) {
          val f = w.facts[i][s]
          when {
            f == null -> report.limit("L1 non sa")
            f.author != null && f.said.isEmpty() && !f.removed && expired(f, now) -> report.limit("L2 scaduta senza notizie")
            else -> report.bad("G1", Trace.list(trace), "$d in chiaro, $e attivo su $s; $d sa $f")
          }
        }
      }
      val st = state(w, i)
      if (st is State.Active && st.s !in w.entered && RiteBench.person(d) != sc.liar) {
        report.bad("G5", Trace.list(trace), "$d attivo su ${st.s}, ma la parola per ${st.s} non è mai stata scritta")
      }
      // La risposta vera è quella della macchina.
      if (b.checksParity) {
        val want = RiteBench.expected(w.facts[i], w.keys[i], now)
        if (w.sends[i] != want) report.bad("parità", Trace.list(trace), "$d risponde ${w.sends[i]}, la macchina dice $want ($st)")
      }
      // Le voci: Mail vede un solo sigillo vivo, quello dello stato. F8.115d · Nell'attesa (INCOMPLETE, HELD) Mail vede
      // sempre una voce viva (la proposta di prima, o `waiting`), di un sigillo per cui si aspetta.
      val live = w.mail[i].filterValues { it == SealRite.PROPOSED || it == SealRite.ACTIVE || it == SealRite.WAITING }
      val ok = when (st) {
        is State.Active -> live == mapOf(st.s to SealRite.ACTIVE)
        is State.Proposed -> live == mapOf(st.s to SealRite.PROPOSED)
        State.None -> live.isEmpty()
        else -> live.size == 1 && live.keys.all { it in SealRite.waited(w.facts[i], now, RiteBench.TIMING) }
      }
      if (!ok) report.bad("voci", Trace.list(trace), "$d è $st, Mail vede $live")
    }
  }

  fun closed(w: World, i: Int) = w.sends[i] != RiteSend.OPEN

  fun checkStep(w0: World, w1: World, label: String, trace: Trace) {
    val g = label.split(' ')
    for (i in 0 until 4) {
      val d = ids[i]
      if (g[0] == "wipe" && g.getOrNull(1) == d) continue
      val f1 = w1.facts[i]
      val a0 = state(w0, i)
      val a1 = state(w1, i)
      // G3: un sigillo attivo finisce solo col suo via (o col rito di uno più nuovo).
      if (a0 is State.Active && a1 != a0 && a1 != State.Incomplete && a1 != State.Held) {
        if (!SealRite.finished(f1, a0.s) || !endedGlobally(w1, a0.s)) report.bad("G3", Trace.list(trace), "$d: attivo ${a0.s} -> $a1 con $label")
      }
      // G3: dall'attesa al chiaro solo per una ragione buona.
      if (closed(w0, i) && !closed(w1, i)) {
        fun good(s: String): Boolean {
          val f = f1[s] ?: return false
          if (f.removed && s in w1.intents) return true
          if (SealRite.finished(f1, s) && endedGlobally(w1, s)) return true
          return f.author != null && f.said.isEmpty() && expired(f, w1.now())
        }
        val waited = SealRite.waited(w0.facts[i], w0.now(), RiteBench.TIMING)
        if (!waited.all { good(it) }) report.bad("G3", Trace.list(trace), "$d torna in chiaro con $label: $a0 -> $a1")
      }
      // G4: un descrittore non cambia lo stato di chi sa già di più, e non apre mai.
      if (g[0] == "restore" && g.getOrNull(1) == d) {
        val desc = w1.snaps[g[2]] ?: continue
        val f0 = w0.facts[i][desc.s]
        val me = RiteBench.person(d)
        val knows = f0 != null && f0.author != null && (SealRite.consent(f0) || desc.state != SealRite.ACTIVE) &&
          (f0.removed || desc.state != SealRite.REMOVED)
        // F8.115d · Il ripristino della mia proposta con la parola controlla un «sì» tenuto qui: diventa attivo per quello.
        val vouched = desc.author == me && f0 != null && Who.PEER in f0.said && !f0.checked
        val enteredNow = a1 == State.Active(desc.s) && (desc.author != me || vouched)
        if (knows && a0 != a1 && !enteredNow) report.bad("G4", Trace.list(trace), "$d: $a0 -> $a1 col descrittore di ${desc.s} (${desc.state})")
        if (closed(w0, i) && !closed(w1, i) && desc.state != SealRite.REMOVED) {
          report.bad("G4", Trace.list(trace), "$d: chiuso -> $a1 col descrittore di ${desc.s} (${desc.state})")
        }
      }
    }
  }

  // ── La quiete ──────────────────────────────────────────────────────────────────────────────────────────────────

  /** Tutte le buste in viaggio arrivano, in un ordine fisso. */
  fun flush(start: World): World {
    var w = start
    var n = 0
    while (w.pending.isNotEmpty() || w.fast.isNotEmpty()) {
      w = if (w.fast.isNotEmpty()) {
        deliver(w, w.fast.keys.minByOrNull { it.toString() }!!, fromFast = true, dup = false)
      } else {
        deliver(w, w.pending.keys.minByOrNull { it.toString() }!!, fromFast = false, dup = false)
      }
      check(++n < 5_000) { "le buste non finiscono" }
    }
    return w
  }

  fun sendAll(start: World): World {
    var w = start
    for (i in 0 until 4) w = flush(step(w, listOf(i), gesture = true) { devs[i].send() })
    return w
  }

  /** Un sigillo per cui non c'è più niente da aspettare. */
  fun dead(w: World, s: String): Boolean {
    if (endedGlobally(w, s)) return true
    val born = bornOf(w, s) ?: return s !in w.entered
    return s !in w.entered && w.now() >= born.second + RiteBench.EXP * RiteBench.DAY
  }

  fun quietChecks(w0: World): Pair<List<Triple<String, String, String>>, List<String>> {
    val out = ArrayList<Triple<String, String, String>>()
    val limits = ArrayList<String>()
    fun waited(w: World, i: Int) = SealRite.waited(w.facts[i], w.now(), RiteBench.TIMING)
    // «Silenzio»: nessuno scrive, il tempo passa, tutte le buste arrivano.
    var w = w0
    for (r in 0 until RiteBench.HORIZON) {
      w = flush(w)
      if (r == 1) {
        for (i in 0 until 4) {
          val ws = waited(w, i)
          if (closed(w, i) && ws.isNotEmpty() && ws.all { it in w.intents }) {
            out += Triple("G2 via lento", "${ids[i]} aspetta ancora per ${ws.sorted()}, tolti", "silenzio 1")
          }
        }
      }
      w = tick(w)
    }
    w = flush(w)
    for (i in 0 until 4) {
      when (w.sends[i]) {
        RiteSend.OPEN -> for ((e, s) in aliveForOther(w, i)) {
          if (w.facts[i][s] == null) {
            limits += "L1 alla quiete (non ha mai ricevuto niente e non scrive)"
          } else {
            out += Triple("G1 alla quiete", "${ids[i]} in chiaro per sempre, $e attivo su $s", "silenzio")
          }
        }
        RiteSend.WAITING -> {
          val ws = waited(w, i)
          if (ws.any { fake(w, it) }) {
            limits += "attesa per una bugia (si esce con Rifiuta o Annulla)"
          } else if (ws.isEmpty() || ws.all { dead(w, it) }) {
            out += Triple("G2", "${ids[i]} aspetta per sempre per ${ws.sorted()}, tutti finiti", "silenzio")
          }
        }
        else -> Unit
      }
    }
    // «Conversazione»: lo stesso, ma a ogni giro tutti provano a scrivere.
    w = w0
    for (r in 0 until RiteBench.HORIZON) {
      w = flush(w)
      w = sendAll(w)
      w = tick(w)
    }
    w = flush(w)
    for (i in 0 until 4) {
      when (w.sends[i]) {
        RiteSend.OPEN -> for ((e, s) in aliveForOther(w, i)) {
          out += Triple("G1 alla quiete", "${ids[i]} in chiaro per sempre, $e attivo su $s", "conversazione")
        }
        RiteSend.WAITING -> {
          val ws = waited(w, i)
          if (ws.isEmpty() || !ws.all { fake(w, it) }) {
            out += Triple("G2", "${ids[i]} in attesa per sempre su ${ws.sorted()} ${state(w, i)}", "conversazione")
          } else {
            limits += "attesa per una bugia (si esce con Rifiuta o Annulla)"
          }
        }
        else -> Unit
      }
    }
    if (sc.liar == null) {
      val views = (0 until 4).map { state(w, it) }
      if (views.toSet().size > 1) out += Triple("accordo", ids.zip(views).toString(), "conversazione")
    }
    return out to limits
  }
}

/** La traccia come catena condivisa: si srotola solo per gli esempi. */
private class Trace(val label: String, val parent: Trace?) {
  companion object {
    fun list(t: Trace?): List<String> {
      val out = ArrayList<String>()
      var c = t
      while (c != null) {
        out += c.label
        c = c.parent
      }
      return out.reversed()
    }
  }
}

private fun <K> Map<K, Int>.plus1(k: K): Map<K, Int> = plusN(k, 1)

private fun <K> Map<K, Int>.plusN(k: K, n: Int): Map<K, Int> = this + (k to ((this[k] ?: 0) + n))

private fun <K> Map<K, Int>.minus1(k: K): Map<K, Int> {
  val n = this[k] ?: error("$k non è in viaggio")
  return if (n > 1) this + (k to (n - 1)) else this - k
}

private fun World.copyWith(
  step: Int = this.step,
  dups: Int = this.dups,
  losses: Int = this.losses,
  skips: Int = this.skips,
  pending: Map<ItemKey, Int> = this.pending,
  order: List<ItemKey> = this.order,
  fast: Map<ItemKey, Int> = this.fast,
  delivered: Set<ItemKey> = this.delivered,
  seen: List<Set<RiteEnvelope>> = this.seen,
  snaps: Map<String, RiteDescriptor> = this.snaps,
  borns: Map<String, Pair<Char, Long>> = this.borns,
  mail: List<Map<String, String>> = this.mail,
  ticks: Int = this.ticks,
  lies: Set<String> = this.lies,
  entered: Set<String> = this.entered,
) = World(
  tick, step, ticks, dups, losses, skips, saved, prints, facts, keys, sends, pending, order, fast, payloads, delivered,
  seen, snaps, intents, entered, borns, mail, lies,
).also { it.orderedPrints = orderedPrints }

// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
// La macchina sola: quattro dispositivi fatti solo di [SealRite], come lo Store vero senza buste vere né chiavi
// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

/**
 * I difetti da rimettere apposta nella macchina sola: le **prove al contrario** (`stati.md` § 9). Il banco li deve
 * trovare tutti, ognuno nel suo caso.
 */
enum class RiteFault {
  /** Mentre è proposto si scrive in chiaro (B4 di F8.115b). */
  PROPOSTO_APERTO,

  /** Il «sì» arrivato dopo la scadenza fa inventare un via (B3 di F8.115b). */
  VIA_DA_SCADENZA,

  /**
   * Nessun rinvio della proposta dopo l'attivazione (C2). F8.115d · Senza prova al contrario in [RiteScenarios.REVERSE]:
   * con la conferma e il rinvio della proposta detta accettata, la proposta e il «sì» persi tornano anche per un'altra
   * strada, e in B2-B4 il banco non trova più G1 alla quiete (`stati.md` § 9).
   */
  SENZA_ECO,

  /** Nessun richiamo (C3). */
  SENZA_RICHIAMO,

  /** Il richiamo solo per i messaggi in chiaro, come nella prima versione (R1). */
  RICHIAMO_SOLO_CHIARO,

  /** Un messaggio sigillato dell'altra persona vale come «sì» (R3). */
  CONSENSO_DA_CHIUNQUE,

  /** Il via di un gesto parte una volta sola (R4). */
  SENZA_VIA_RIPETUTO,

  /** F8.115d (N1) · Su una mia proposta vale anche il «sì» dell'altra persona che qui non si può controllare. */
  CONSENSO_SENZA_PROVA,

  /** F8.115d (N2) · Un sigillo già accettato, superato da uno più nuovo accettato, non riceve il via. */
  SENZA_VIA_VECCHIO,

  /** F8.115d (N1 con M4) · «Richiudi» toglie anche la prova attesa: il «sì» che arriva dopo non si controlla più. */
  RICHIUDI_SENZA_PROVA,

  /** F8.115d (N1) · La mia proposta detta accettata da un «sì» non controllato si rimanda solo se è quella mostrata. */
  SENZA_RINVIO_DETTA,
}

/** La macchina sola: i quattro dispositivi del banco senza Store (`stati.md` § 2–4), con i difetti [faults]. */
class MachineRite(val faults: Set<RiteFault> = emptySet()) : RiteBackend {
  override var now = RiteBench.START
  private val out = ArrayList<RiteItem>()
  override val devices: List<RiteDevice> = RiteBench.DEVICES.map { Dev(it) }
  override val checksParity get() = faults.isEmpty()

  override fun name(n: Int) = "s%02d".format(n)

  override fun drain(): List<RiteItem> = ArrayList(out).also { out.clear() }

  private data class Saved(
    val facts: Map<String, Facts>, val keys: Set<String>, val shown: Shown?, val okAt: Map<String, Long>,
    val claims: Map<String, Set<Boolean>>, val okFalse: Set<String>, val verif: Set<String>,
  )

  private inner class Dev(override val id: String) : RiteDevice {
    val me = RiteBench.person(id)
    var facts: Map<String, Facts> = emptyMap()
    var keys: Set<String> = emptySet()
    var shown: Shown? = null
    var okAt: Map<String, Long> = emptyMap()

    /** F8.115d · I sigilli il cui «sì» della mia persona, tenuto qui, è falso (la copia di quello di chi mente): si rimanda falso. */
    var okFalse: Set<String> = emptySet()

    /** F8.115d · I «sì» dell'altra persona arrivati senza la chiave, da controllare quando arriva (`true`: prova vera). */
    var claims: Map<String, Set<Boolean>> = emptyMap()

    /**
     * F8.115d · Le mie proposte fatte qui (`begin`) di cui questo dispositivo tiene la prova attesa dell'altra persona:
     * resta dopo «Richiudi» e basta a controllare il suo «sì», non ad aprire un messaggio né a scrivere.
     */
    var verif: Set<String> = emptySet()
    val said = ArrayList<Shown>()
    val t = RiteBench.TIMING

    override fun facts() = facts

    override fun keys() = keys

    override fun extra() = "$shown ${okAt.toSortedMap()} ${claims.toSortedMap()} ${okFalse.sorted()} ${verif.sorted()}"

    override fun check(): RiteSend {
      val st = SealRite.state(facts, now, t)
      if (RiteFault.PROPOSTO_APERTO in faults && st is State.Proposed) return RiteSend.OPEN
      return RiteBench.expected(facts, keys, now)
    }

    fun emit(env: RiteEnvelope) {
      for (d in RiteBench.DEVICES) if (d != id) out += RiteItem(env, d)
    }

    fun refresh(quiet: Shown? = null) {
      val (sh, o) = SealRite.notices(shown, facts, now, t)
      shown = sh
      for (n in o) if (n != quiet) said += n
    }

    /** I fatti dopo un passo, e le buste. [gesture]: il passo di «Togli» (il via di un sigillo accettato è voluto). */
    fun apply(step0: SealRite.Step, gesture: Boolean = false, drop: (SealRite.Act) -> Boolean = { false }) {
      val step = if (gesture) step0 else withoutOldVia(step0)
      facts = step.seals
      for (a in step.acts) {
        if (drop(a)) continue
        when (a) {
          is SealRite.Act.SendProposal -> emit(RiteEnvelope('P', a.s, me, facts.getValue(a.s).born!!))
          is SealRite.Act.SendOk -> {
            // F8.115d · La conferma (il «sì» della mia persona sulla mia proposta) nasce adesso.
            if (a.s !in okAt) okAt = okAt + (a.s to now)
            emit(RiteEnvelope('K', a.s, me, okAt.getValue(a.s), genuine = a.s !in okFalse))
          }
          is SealRite.Act.SendVia -> emit(RiteEnvelope('V', a.s, me, 0))
        }
      }
    }

    /**
     * [RiteFault.SENZA_VIA_VECCHIO]: il via per un sigillo accettato (anche in questo stesso passo) non parte, e il
     * sigillo resta senza via. Come il modello: il via di un gesto, di ritorno o rimandato resta.
     */
    fun withoutOldVia(step: SealRite.Step): SealRite.Step {
      if (RiteFault.SENZA_VIA_VECCHIO !in faults) return step
      val old = step.acts.filterIsInstance<SealRite.Act.SendVia>().map { it.s }
        .filter { k -> facts[k]?.removed != true && step.seals[k]?.let { SealRite.consent(it) } == true }.toSet()
      if (old.isEmpty()) return step
      val kept = old.associateWith { k ->
        step.seals.getValue(k).copy(removed = false, viaLeft = facts[k]?.viaLeft ?: 0, lastVia = facts[k]?.lastVia)
      }
      return SealRite.Step(step.seals + kept, step.acts.filterNot { it is SealRite.Act.SendVia && it.s in old })
    }

    /** N1 · La chiave di [s] è arrivata qui: i «sì» tenuti si controllano. */
    fun vouch(s: String) {
      val c = claims[s] ?: return
      claims = claims - s
      apply(SealRite.vouch(facts, s, true in c, now, t))
    }

    inline fun op(block: () -> Unit) {
      refresh()
      block()
      refresh()
    }

    override fun begin(name: String) = op {
      val step = SealRite.begin(facts, name, now, t) ?: return@op
      keys = keys + name
      verif = verif + name
      // La risposta a `begin` fa da voce `proposed`, prima delle voci di questo stesso `begin` (come lo Store e il finto).
      val before = said.size
      apply(step)
      refresh(quiet = Shown(name, SealRite.PROPOSED))
      said.add(before, Shown(name, SealRite.PROPOSED))
      if (step.acts.none { it is SealRite.Act.SendProposal && it.s == name }) said += Shown(name, SealRite.CANCELLED)
    }

    override fun enter() = op {
      val st = SealRite.state(facts, now, t) as? State.Proposed ?: return@op
      keys = keys + st.s
      vouch(st.s)
      val step = SealRite.enter(facts, st.s, now, t)
      if (step.acts.any { it is SealRite.Act.SendOk }) mine(st.s)
      apply(step)
    }

    override fun remove() = op { apply(SealRite.remove(facts, now, t), gesture = true) }

    override fun forget() {
      keys = emptySet()
      if (RiteFault.RICHIUDI_SENZA_PROVA in faults) verif = emptySet()
    }

    override fun reboot() = Unit

    override fun send() = op {
      when (check()) {
        RiteSend.SEALED -> {
          val s = (SealRite.state(facts, now, t) as State.Active).s
          emit(RiteEnvelope('M', s, me, now))
          apply(SealRite.sent(facts, now, t), drop = recallDrop(plain = false))
        }
        RiteSend.OPEN -> emit(RiteEnvelope('C', null, me, now))
        else -> Unit
      }
    }

    override fun lie(s: String) = emit(RiteEnvelope('M', s, me, now, genuine = false))

    override fun lieOk(s: String) = emit(RiteEnvelope('K', s, me, now, genuine = false))

    override fun descriptor(): RiteDescriptor? {
      refresh()
      val s = shown?.s ?: return null
      val f = facts.getValue(s)
      // Una voce `waiting` di un sigillo senza proposta non ha descrittore.
      if (f.author == null) return null
      val author = if (f.author == Who.ME) me else RiteBench.other(me)
      return RiteDescriptor(s, author, f.born!!, SealRite.descriptorState(facts, s, now, t), null)
    }

    override fun wipe() {
      facts = emptyMap()
      keys = emptySet()
      shown = null
      okAt = emptyMap()
      okFalse = emptySet()
      claims = emptyMap()
      verif = emptySet()
      said.clear()
    }

    override fun restore(d: RiteDescriptor) = op {
      keys = keys + d.s
      val known = facts[d.s]?.author != null
      // F8.115d · Punto 5: il descrittore porta i suoi fatti anche su un sigillo noto (nel banco i dati sono sempre gli stessi).
      apply(SealRite.restore(facts, d.s, RiteBench.who(me, d.author), d.born, d.state, now, t))
      vouch(d.s)
      val step = SealRite.enter(facts, d.s, now, t)
      if (step.acts.any { it is SealRite.Act.SendOk }) mine(d.s)
      apply(step)
      if (!known) apply(SealRite.restarted(facts, d.s, now, t))
    }

    /** Ho scritto la parola qui: il mio «sì» nasce adesso, vero (come lo Store, che ne fa uno nuovo). */
    fun mine(s: String) {
      okAt = okAt + (s to now)
      okFalse = okFalse - s
    }

    fun recallDrop(plain: Boolean): (SealRite.Act) -> Boolean = { a ->
      a !is SealRite.Act.SendVia && (RiteFault.SENZA_RICHIAMO in faults || (!plain && RiteFault.RICHIAMO_SOLO_CHIARO in faults))
    }

    override fun receive(item: RiteItem) = op {
      val e = item.env
      val who = RiteBench.who(me, e.by)
      // F8.115d (N1) · Chi ha la chiave controlla la prova (o apre il contenuto): una busta falsa si butta. La prova
      // attesa di una mia proposta controlla il «sì» dell'altra persona anche senza la chiave.
      val keyed = e.s != null && e.s in keys
      val expects = e.kind == 'K' && who == Who.PEER && e.s in verif
      if ((keyed || expects) && !e.genuine && e.kind in "KM") return@op
      val checked = who == Who.PEER && (keyed || expects || RiteFault.CONSENSO_SENZA_PROVA in faults)
      when (e.kind) {
        'C' -> apply(SealRite.plain(facts, now, t), drop = recallDrop(plain = true))
        'P' -> apply(SealRite.proposal(facts, e.s!!, who, e.at, now, t))
        'K' -> {
          val f = facts[e.s!!] ?: Facts()
          if (RiteFault.VIA_DA_SCADENZA in faults && f.author != null && !SealRite.consent(f) && SealRite.expired(f, now, t)) {
            facts = facts + (e.s to f.copy(removed = true))
            emit(RiteEnvelope('V', e.s, me, 0))
            return@op
          }
          if (who == Who.ME && e.s !in okAt) {
            okAt = okAt + (e.s to e.at)
            if (!e.genuine) okFalse = okFalse + e.s
          }
          if (who == Who.PEER && !keyed && !expects && f.author != Who.PEER && (claims[e.s]?.size ?: 0) < 4) {
            claims = claims + (e.s to (claims[e.s].orEmpty() + e.genuine))
          }
          apply(SealRite.ok(facts, e.s, who, e.at, now, t, checked = checked))
        }
        'M' -> {
          apply(SealRite.sealed(facts, e.s!!, who, e.at, now, t, checked = checked), drop = recallDrop(plain = false))
          if (RiteFault.CONSENSO_DA_CHIUNQUE in faults && who == Who.PEER) {
            facts = facts + (e.s to facts.getValue(e.s).saying(Who.ME, e.at))
          }
        }
        'V' -> apply(SealRite.via(facts, e.s!!, now, t))
      }
    }

    override fun tick() = op {
      val st = SealRite.state(facts, now, t)
      val current = (st as? State.Proposed)?.s ?: (st as? State.Active)?.s
      apply(SealRite.pump(facts, now, t)) { a ->
        (RiteFault.SENZA_ECO in faults && a is SealRite.Act.SendProposal && st is State.Active) ||
          (RiteFault.SENZA_VIA_RIPETUTO in faults && a is SealRite.Act.SendVia) ||
          (RiteFault.SENZA_RINVIO_DETTA in faults && a is SealRite.Act.SendProposal && a.s != current)
      }
    }

    override fun notices(): List<Shown> = ArrayList(said).also { said.clear() }

    override fun save(): Any = Saved(facts, keys, shown, okAt, claims, okFalse, verif)

    override fun load(saved: Any) {
      val s = saved as Saved
      facts = s.facts
      keys = s.keys
      shown = s.shown
      okAt = s.okAt
      okFalse = s.okFalse
      claims = s.claims
      verif = s.verif
      said.clear()
    }
  }
}

/** I casi di `sol.md`, `sol-2.md` e `opus-3.md` come copioni (gli stessi del modello Python); gli ordini, le perdite e i doppioni li prova tutti il banco. */
object RiteScenarios {
  val RITO = RiteScenario.of("rito", "begin A1 5; enter B1; send A2; send B2", dups = 1)
  val B1 = RiteScenario.of("B1-proposta-vecchia", "begin A1 5; begin A1 3; enter B1; send B2")
  val B2_B4 = RiteScenario.of("B2-B4-copie-perse", "begin A1 5; enter B2; send A2; send B1", ticks = 2)
  val B3_M3 = RiteScenario.of("B3-M3-scadenza", "begin A1 5; enter B1; send A2", ticks = 3)
  val M7 = RiteScenario.of("M7-messaggio-prima", "begin A1 5; enter B1; send A1; remove A1; send B2")
  val DUE = RiteScenario.of("due-proposte", "begin A1 5; begin B1 3; enter A2; remove B1")
  val M1_B5 = RiteScenario.of("M1-B5-descrittore-vecchio", "begin A1 5; enter B1; snap A1 x; remove B1; wipe A2; restore A2 x; send A2")
  val B5 = RiteScenario.of("B5-descrittore-sopra", "begin A1 5; snap A1 x; enter B1; restore A2 x; send A2")
  val R2 = RiteScenario.of("R2-descrittore-proposto", "begin A1 5; snap A1 x; tick; remove B1; wipe A2; restore A2 x; send A2")
  val SOSTITUZIONE = RiteScenario.of("sostituzione", "begin A1 5; enter B1; begin A2 7; send B2")
  val M4_M8 = RiteScenario.of("M4-M8-richiudi", "begin A1 5; enter B1; forget A1; reboot A1; send A1; send B2")
  val R1 = RiteScenario.of("R1-nuovo-dispositivo", "begin A1 5; enter B1; tick; tick; tick; wipe A2; send B1; send A2")
  val R3 = RiteScenario.of("R3-membro-che-mente", "begin A1 5; lie A1 5; send B1; tick; tick; tick; send B2", liar = 'A')
  val R4 = RiteScenario.of("R4-via-perso", "begin A1 5; begin A1 3; remove A1; send B2")
  val VIA_RIPETUTO = RiteScenario.of("via-ripetuto", "begin A1 5; begin A1 3; remove A1")

  /** F8.115d · N1 e G5 nell'altro verso: chi deve accettare mente col suo «sì»; il tablet di Ada non ha la chiave. */
  val R3B = RiteScenario.of("R3b-chi-accetta-mente", "begin A1 5; lie-ok B1 5; send A2; tick; tick; tick; send A1", liar = 'B')

  /**
   * F8.115d · N1 nel verso buono, sul tablet senza chiave: il «sì» vero di Bruno vi arriva prima o dopo la parola di Ada
   * scritta lì, che lo controlla. (Il «sì» vero che aspetta la conferma del telefono, che può perdersi, è il caso `rito`.)
   */
  val N1_PAROLA = RiteScenario.of("N1-parola-sul-tablet", "begin A1 5; enter B1; enter A2; send A2")

  /** F8.115d · N2: due proposte di Ada accettate in parallelo da due dispositivi di Bruno. */
  val DUE_ENTER = RiteScenario.of("due-enter", "begin A1 5; begin A2 7; enter B2; enter B1")

  /**
   * F8.115d · N2 con la sola perdita che serve alla prova al contrario: la copia della proposta 5 verso A2, che del
   * sigillo 5 sa solo il «sì» di Bruno (come `due-enter-stretto` del modello).
   */
  val DUE_ENTER_STRETTO = RiteScenario.of(
    "due-enter-stretto", "begin A1 5; begin A2 7; enter B2; enter B1", lossy = Triple('P', 5, "A2"),
  )

  val ALL = listOf(RITO, B1, B2_B4, B3_M3, M7, DUE, M1_B5, B5, R2, SOSTITUZIONE, M4_M8, R1, R3, R4, VIA_RIPETUTO, R3B, N1_PAROLA, DUE_ENTER)

  /**
   * F8.115d · I copioni brevi per lo Store vero, che costa più di cento millisecondi a stato: le strade nuove di N1 (la
   * conferma, la prova attesa dopo «Richiudi», il «sì» falso nei due ruoli, la parola sul tablet) senza i messaggi dopo. Con le
   * conferme e i rinvii nuovi i copioni interni, anche senza perdite, fanno decine di migliaia di stati.
   */
  val RITO_BREVE = RiteScenario.of("rito-breve", "begin A1 5; enter B1")
  val RICHIUDI_BREVE = RiteScenario.of("richiudi-breve", "begin A1 5; forget A1; enter B1")
  val R3_BREVE = RiteScenario.of("R3-breve", "begin A1 5; lie A1 5; send B1", liar = 'A')
  val R3B_BREVE = RiteScenario.of("R3b-breve", "begin A1 5; lie-ok B1 5; send A2", liar = 'B')
  val N1_BREVE = RiteScenario.of("N1-breve", "begin A1 5; enter B1; enter A2")
  val B5_BREVE = RiteScenario.of("B5-breve", "begin A1 5; snap A1 x; enter B1; restore A2 x")

  /**
   * Le prove al contrario: il difetto, il caso, che cosa il banco deve trovare. Con gli scavalcamenti limitati il banco
   * le trova in pochi secondi; gli esempi sono quelli del modello Python, che le cerca con tutti gli ordini.
   */
  val REVERSE = listOf(
    Triple(RiteFault.PROPOSTO_APERTO, B2_B4.with(skips = 1), "G1"),
    Triple(RiteFault.VIA_DA_SCADENZA, B3_M3.with(losses = 0, skips = 0), "G3"),
    Triple(RiteFault.SENZA_RICHIAMO, R1.with(skips = 0), "G2"),
    Triple(RiteFault.RICHIAMO_SOLO_CHIARO, R1.with(skips = 0), "G2"),
    Triple(RiteFault.CONSENSO_DA_CHIUNQUE, R3.with(skips = 0), "G5"),
    Triple(RiteFault.SENZA_VIA_RIPETUTO, VIA_RIPETUTO.with(skips = 1), "G2 via lento"),
    Triple(RiteFault.CONSENSO_SENZA_PROVA, R3B.with(skips = 0), "G5"),
    Triple(RiteFault.SENZA_VIA_VECCHIO, DUE_ENTER_STRETTO.with(skips = 0), "G2"),
    Triple(RiteFault.RICHIUDI_SENZA_PROVA, M4_M8.with(skips = 0), "G2"),
    Triple(RiteFault.SENZA_RINVIO_DETTA, SOSTITUZIONE.with(skips = 0), "G1 alla quiete"),
  )
}
