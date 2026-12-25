package dev.antigravity.fluidengine.notify

import dev.antigravity.fluidengine.foundation.FluidRecurrenceRule
import dev.antigravity.fluidengine.foundation.notify.FluidReminderDelivery
import dev.antigravity.fluidengine.foundation.readOrAbsent
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

// F8.19 · La memoria di engine-notify: i promemoria in programma, il registro di quelli arrivati, il riepilogo (le
// scelte dell'utente e le notifiche che aspettano). Un file JSON in `noBackupFilesDir`: sopravvive a riavvio e
// aggiornamento dell'app; non va nel backup, perché un promemoria rimesso su un telefono nuovo suonerebbe due volte (lì
// lo rimette l'app, coi suoi dati). Scritto per intero a ogni cambio, in un file nuovo e poi rinominato in un colpo solo
// (`ATOMIC_MOVE`): un processo che muore a metà lascia il file di prima.
//
// R2 (review `muse-f8-prime`, n. 11 e due minori): la scrittura va su un filo suo, subito dopo il cambio (prima stava sul
// thread di chi chiamava, spesso il principale), e una scrittura che fallisce (il disco pieno) non sembra più riuscita:
// lo dice «Le notifiche non arrivano?», e la scrittura dopo riscrive tutto. Un file rovinato (o un elemento illeggibile)
// non si perde in silenzio: si copia in `fluid_notify.json.bak` e lo dice la stessa pagina. La copia in memoria resta la
// verità del processo anche se il disco rifiuta: così un promemoria messo in programma suona finché il processo vive.
//
// R39.5 · IA-1 · Un disco che non risponde per un istante all'avvio non è una memoria vuota: prima lo sembrava, e la prima
// scrittura cancellava i promemoria. Adesso quella lettura non si ricorda e la prossima rilegge. Un cambio chiesto intanto
// aspetta, e si rifà sopra i promemoria veri appena si leggono; fino ad allora non si scrive niente. Solo se il file non si
// legge per un minuto intero si riparte, e lui va accanto (`.bak`).

/** Un promemoria come sta nella memoria. [lastScheduledMillis] è l'ultimo appuntamento già consegnato. */
internal data class FluidStoredReminder(
  val id: String,
  val time: FluidReminderTime,
  val content: FluidReminderContent,
  val repeat: FluidRecurrenceRule?,
  val exact: Boolean,
  val alarm: Boolean,
  val lastScheduledMillis: Long? = null,
  /** Il prossimo appuntamento armato, per la pagina «Cosa succederà» (null: finito). */
  val nextMillis: Long? = null,
  /** Vero se l'appuntamento armato è esatto (l'allarme esatto era concesso). */
  val armedExact: Boolean = false,
)

/** Tutto ciò che engine-notify ricorda. */
internal data class FluidNotifyMemory(
  val reminders: List<FluidStoredReminder> = emptyList(),
  val deliveries: List<FluidReminderDelivery> = emptyList(),
  val digestEnabled: Boolean = false,
  val digestTimes: List<Int> = listOf(8 * 60, 18 * 60),
  val digestChannels: Set<String> = emptySet(),
  val digestQueue: List<FluidNotifyMessage> = emptyList(),
)

/**
 * Il file della memoria, con accesso serializzato. La copia in memoria è la verità del processo; il disco la segue su un
 * filo suo ([Writer]), sempre con l'ultima versione. [elapsed] è un orologio in millisecondi che va solo avanti.
 */
internal class FluidNotifyStore(
  private val file: File?,
  private val elapsed: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) {
  private var cached: FluidNotifyMemory? = null

  /** L'ultima versione ancora da scrivere, o null. */
  private var dirty: FluidNotifyMemory? = null

  /** Vero se l'ultima scrittura su disco è fallita (il disco pieno): un riavvio perderebbe gli ultimi cambi. */
  @Volatile
  var writeFailed: Boolean = false
    private set

  /**
   * Quanti elementi (promemoria, arrivi, notifiche in attesa) non si sono potuti leggere dal file, o -1 se il file intero
   * era illeggibile. Il file com'era sta in `fluid_notify.json.bak`. Torna a zero alla prima scrittura riuscita di un
   * cambio venuto dopo l'avvio ([started]): da lì il file è di nuovo intero.
   */
  @Volatile
  var unreadable: Int = 0
    private set

  /** Vero dopo [started]. */
  private var running = false

  /** Vero se [dirty] porta un cambio venuto dopo [started]. */
  private var dirtyClears = false

  /**
   * R39.5 · IA-1 · I cambi chiesti mentre il disco non legge il file: si rifanno sopra la memoria vera appena si legge
   * ([current]). Prima partivano da una memoria vuota, che poi copriva i promemoria.
   */
  private val waiting = ArrayList<(FluidNotifyMemory) -> FluidNotifyMemory>()

  /** Vero mentre [catchUp] sta riprovando. */
  private var catching = false

  /** Da quando il disco non legge il file ([elapsed]), o `null`: l'avviso si dà una volta, e si toglie alla lettura buona. */
  private var silentSince: Long? = null

  /**
   * Il file non si è letto per [GiveUpMillis] e la memoria è ripartita: prima di scrivere il file nuovo quello va accanto
   * ([writeDirty]), mai coperto. [unreadable] allora resta: di quello che c'era dentro non si sa niente.
   */
  private var gaveUp = false
  private var unreadOnDisk = false

  /** R38 · M-160 · Vero mentre [writeDirty] sta scrivendo e spostando il file su disco (sotto il monitor dello store). */
  private var writing = false

  /** Chiamata (da un filo qualsiasi) quando [writeFailed] o [unreadable] cambiano. */
  @Volatile
  var onTrouble: (() -> Unit)? = null

  /**
   * L'avvio di engine-notify è finito (i canali, i promemoria rimessi, il riepilogo). Le scritture che l'avvio fa da sé
   * non spengono [unreadable]: la pagina «Le notifiche non arrivano?» non avrebbe mai avuto il tempo di dirlo (R4).
   */
  @Synchronized
  fun started() {
    running = true
  }

  /** La memoria. Se il disco adesso non legge il file sono solo i cambi in attesa, e la prossima chiamata riprova. */
  @Synchronized
  fun read(): FluidNotifyMemory = current() ?: provisional()

  /** La memoria vera coi cambi in attesa rifatti sopra, o `null` se il disco adesso non la legge. */
  private fun current(): FluidNotifyMemory? {
    cached?.let { return it }
    val loaded = load() ?: return null
    if (waiting.isEmpty()) return loaded.also { cached = it }
    val caught = waiting.fold(loaded) { memory, change -> change(memory) }
    waiting.clear()
    return keep(caught)
  }

  private fun provisional(): FluidNotifyMemory = waiting.fold(FluidNotifyMemory()) { memory, change -> change(memory) }

  /** La memoria sul disco, vuota se il file non c'è; `null` se il file c'è (o forse c'è) e il disco adesso non lo legge. */
  private fun load(): FluidNotifyMemory? {
    val target = file ?: return FluidNotifyMemory()
    val text = try {
      readOrAbsent(target)?.decodeToString() ?: return FluidNotifyMemory()
    } catch (_: IOException) {
      val since = silentSince
      if (since == null) {
        silentSince = elapsed()
        unreadable = -1
        onTrouble?.invoke()
      } else if (waiting.isNotEmpty() && elapsed() - since >= GiveUpMillis) {
        gaveUp = true
        unreadOnDisk = true
        return FluidNotifyMemory()
      }
      return null
    }
    val back = silentSince != null
    silentSince = null
    val decoded = runCatching { FluidNotifyCodec.decodeCounting(text) }.getOrNull()
    if (decoded == null || decoded.second > 0) {
      // Rovinato, tutto o in parte: la copia com'era, prima che la prossima scrittura la sostituisca.
      runCatching { File(target.parentFile, target.name + ".bak").writeText(text) }
      unreadable = decoded?.second ?: -1
      onTrouble?.invoke()
    } else if (back) {
      // La lettura di prima non era riuscita, questa sì: non manca niente.
      unreadable = 0
      onTrouble?.invoke()
    }
    return decoded?.first ?: FluidNotifyMemory()
  }

  @Synchronized
  fun update(change: (FluidNotifyMemory) -> FluidNotifyMemory): FluidNotifyMemory {
    current()?.let { return keep(change(it)) }
    waiting += change
    current()?.let { return it } // aspettava già da troppo: si riparte
    if (!writeFailed) {
      writeFailed = true
      onTrouble?.invoke()
    }
    catchUp()
    return provisional()
  }

  /** Riprova a leggere il file sul filo delle scritture, per poco più di un secondo; poi riprova la prossima chiamata. */
  private fun catchUp() {
    if (catching) return
    catching = true
    Writer.execute {
      for (pause in CatchUpPauses) {
        Thread.sleep(pause)
        if (synchronized(this) { current() } != null) break
      }
      synchronized(this) { catching = false }
      // Subito, e non in fondo alla fila: chi aspetta le scritture già chieste ([flush], [afterWrites]) aspetta anche questa.
      writeDirty()
    }
  }

  private fun keep(next: FluidNotifyMemory): FluidNotifyMemory {
    cached = next
    if (file != null) {
      dirty = next
      if (running) dirtyClears = true
      Writer.execute(::writeDirty)
    }
    return next
  }

  private fun writeDirty() {
    var clears = false
    val memory = synchronized(this) {
      val next = dirty ?: return
      clears = dirtyClears
      dirtyClears = false
      dirty = null
      writing = true
      next
    }
    val target = file
    if (target == null) {
      synchronized(this) { writing = false }
      return
    }
    val ok = try {
      runCatching {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeText(FluidNotifyCodec.encode(memory))
        if (synchronized(this) { unreadOnDisk }) {
          // Solo adesso che quello nuovo è scritto. Se non si sposta non si copre: l'errore si vede in «Le notifiche non
          // arrivano?», e la scrittura dopo riprova.
          val aside = File(target.parentFile, target.name + ".bak").toPath()
          if (!Files.notExists(target.toPath())) Files.move(target.toPath(), aside, StandardCopyOption.REPLACE_EXISTING)
          synchronized(this) { unreadOnDisk = false }
        }
        // In un colpo solo: niente «cancella e rinomina», che con una morte in mezzo lasciava la memoria vuota.
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
      }.isSuccess
    } finally {
      synchronized(this) { writing = false }
    }
    // Una scrittura riuscita riscrive tutto: dopo l'avvio spegne anche la spia del file rovinato (R2 n. 11, R4).
    val healed = ok && clears && unreadable != 0 && !synchronized(this) { gaveUp }
    if (healed) unreadable = 0
    if (writeFailed == ok || healed) {
      writeFailed = !ok
      onTrouble?.invoke()
    }
  }

  /** Aspetta che le scritture già chieste siano su disco (al più cinque secondi). */
  fun flush() {
    if (file == null) return
    runCatching { Writer.submit(Runnable {}).get(5, TimeUnit.SECONDS) }
  }

  /** Vero se ci sono scritture su disco ancora in sospeso o in corso per questo file. */
  @Synchronized
  fun hasPendingWrites(): Boolean = file != null && (dirty != null || writing || catching)

  /** Esegue [done] sul filo delle scritture, dopo quelle già chieste. */
  fun afterWrites(done: () -> Unit) {
    Writer.execute(done)
  }

  /** Dimentica la copia in memoria (le prove simulano un processo nuovo). */
  fun forget() {
    flush()
    synchronized(this) {
      cached = null
      waiting.clear()
    }
  }

  private companion object {
    /** Dopo quanto un file che non si legge non si aspetta più. */
    const val GiveUpMillis = 60_000L

    val CatchUpPauses = longArrayOf(0L, 250L, 1_000L)

    /** Il filo delle scritture, uno per il processo; si spegne da solo quando non c'è niente da scrivere. */
    val Writer: ThreadPoolExecutor = ThreadPoolExecutor(
      1, 1, 2L, TimeUnit.SECONDS, LinkedBlockingQueue(),
      { runnable -> Thread(runnable, "fluid-notify-store").apply { isDaemon = true } },
    ).apply { allowCoreThreadTimeOut(true) }
  }
}

/** Il formato del file: JSON scritto a mano (niente plugin di serializzazione nell'engine), con una versione. */
internal object FluidNotifyCodec {
  const val Version: Int = 1

  private val json = Json { ignoreUnknownKeys = true }

  fun encode(memory: FluidNotifyMemory): String = buildJsonObject {
    put("v", Version)
    put("reminders", buildJsonArray { memory.reminders.forEach { add(reminder(it)) } })
    put("deliveries", buildJsonArray { memory.deliveries.forEach { add(delivery(it)) } })
    put("digestEnabled", memory.digestEnabled)
    put("digestTimes", buildJsonArray { memory.digestTimes.forEach { add(JsonPrimitive(it)) } })
    put("digestChannels", buildJsonArray { memory.digestChannels.sorted().forEach { add(JsonPrimitive(it)) } })
    put("digestQueue", buildJsonArray { memory.digestQueue.forEach { add(message(it)) } })
  }.toString()

  fun decode(text: String): FluidNotifyMemory = decodeCounting(text).first

  /** Come [decode], e quanti elementi illeggibili ha saltato (promemoria, arrivi, notifiche in attesa). */
  fun decodeCounting(text: String): Pair<FluidNotifyMemory, Int> {
    val root = json.parseToJsonElement(text).jsonObject
    var skipped = 0
    fun <T : Any> List<JsonElement>.readEach(read: (JsonObject) -> T): List<T> = mapNotNull { element ->
      runCatching { read(element.jsonObject) }.getOrNull().also { if (it == null) skipped++ }
    }
    val memory = FluidNotifyMemory(
      reminders = root.array("reminders").readEach { reminder(it) },
      deliveries = root.array("deliveries").readEach { delivery(it) },
      digestEnabled = root.bool("digestEnabled") ?: false,
      digestTimes = root.array("digestTimes").mapNotNull { it.jsonPrimitive.contentOrNull?.toIntOrNull() }
        .ifEmpty { listOf(8 * 60, 18 * 60) },
      digestChannels = root.array("digestChannels").mapNotNull { it.jsonPrimitive.contentOrNull }.toSet(),
      digestQueue = root.array("digestQueue").readEach { message(it) },
    )
    return memory to skipped
  }

  private fun reminder(r: FluidStoredReminder): JsonObject = buildJsonObject {
    put("id", r.id)
    r.time.epochMillis?.let { put("at", it) }
    r.time.wall?.let { put("wall", it.toString()) }
    put("content", content(r.content))
    r.repeat?.let { put("repeat", it.toRRule()) }
    put("exact", r.exact)
    put("alarm", r.alarm)
    r.lastScheduledMillis?.let { put("last", it) }
    r.nextMillis?.let { put("next", it) }
    put("armedExact", r.armedExact)
  }

  private fun reminder(o: JsonObject): FluidStoredReminder {
    val at = o.long("at")
    val wall = o.string("wall")?.let(LocalDateTime::parse)
    val time = when {
      wall != null -> FluidReminderTime.local(wall)
      at != null -> FluidReminderTime.at(at)
      else -> error("promemoria senza ora")
    }
    return FluidStoredReminder(
      id = o.string("id") ?: error("promemoria senza id"),
      time = time,
      content = content(o["content"]!!.jsonObject),
      repeat = o.string("repeat")?.let { FluidRecurrenceRule.parseRRule(it) },
      exact = o.bool("exact") ?: true,
      alarm = o.bool("alarm") ?: false,
      lastScheduledMillis = o.long("last"),
      nextMillis = o.long("next"),
      armedExact = o.bool("armedExact") ?: false,
    )
  }

  private fun content(c: FluidReminderContent): JsonObject = buildJsonObject {
    put("title", c.title)
    c.text?.let { put("text", it) }
    c.channel?.let { put("channel", it) }
    c.open?.let { put("open", it) }
    c.thread?.let { put("thread", it) }
    put("actions", actions(c.actions))
  }

  private fun content(o: JsonObject): FluidReminderContent = FluidReminderContent(
    title = o.string("title") ?: "",
    text = o.string("text"),
    channel = o.string("channel"),
    open = o.string("open"),
    actions = actions(o.array("actions")),
    thread = o.string("thread"),
  )

  private fun actions(list: List<FluidNotifyAction>): JsonArray = buildJsonArray {
    list.forEach { a ->
      add(buildJsonObject { put("label", a.label); put("key", a.key); put("opensApp", a.opensApp) })
    }
  }

  private fun actions(array: List<JsonElement>): List<FluidNotifyAction> = array.mapNotNull { element ->
    val o = element.jsonObject
    val label = o.string("label") ?: return@mapNotNull null
    val key = o.string("key") ?: return@mapNotNull null
    FluidNotifyAction(label, key, o.bool("opensApp") ?: false)
  }

  private fun delivery(d: FluidReminderDelivery): JsonObject = buildJsonObject {
    put("id", d.id)
    put("title", d.title)
    put("scheduled", d.scheduledMillis)
    put("delivered", d.deliveredMillis)
    d.reason?.let { put("reason", it) }
    if (!d.shown) put("shown", false)
  }

  private fun delivery(o: JsonObject): FluidReminderDelivery = FluidReminderDelivery(
    id = o.string("id") ?: error("senza id"),
    title = o.string("title") ?: "",
    scheduledMillis = o.long("scheduled") ?: 0L,
    deliveredMillis = o.long("delivered") ?: 0L,
    reason = o.string("reason"),
    shown = o.bool("shown") ?: true,
  )

  private fun message(m: FluidNotifyMessage): JsonObject = buildJsonObject {
    put("id", m.id)
    put("channel", m.channel)
    put("title", m.title)
    m.text?.let { put("text", it) }
    m.thread?.let { put("thread", it) }
    m.open?.let { put("open", it) }
    put("actions", actions(m.actions))
    m.reply?.let { r ->
      put("reply", buildJsonObject {
        put("label", r.label); put("hint", r.hint)
        put("choices", buildJsonArray { r.choices.forEach { add(JsonPrimitive(it)) } })
      })
    }
    m.person?.let { put("person", it) }
    m.conversationKey?.let { put("conversationKey", it) }
    // L'immagine resta nel processo: la coda su disco contiene solo i dati della notifica.
    put("time", m.timeMillis)
    m.urgent?.let { put("urgent", it) }
    put("sensitive", m.sensitive)
    if (m.onlyAlertOnce) put("onlyAlertOnce", true)
  }

  private fun message(o: JsonObject): FluidNotifyMessage = FluidNotifyMessage(
    id = o.string("id") ?: error("senza id"),
    channel = o.string("channel") ?: error("senza canale"),
    title = o.string("title") ?: error("senza titolo"),
    text = o.string("text"),
    thread = o.string("thread"),
    open = o.string("open"),
    actions = actions(o.array("actions")),
    reply = (o["reply"] as? JsonObject)?.let { r ->
      FluidNotifyReply(
        label = r.string("label") ?: "Rispondi",
        hint = r.string("hint") ?: "",
        choices = r.array("choices").mapNotNull { it.jsonPrimitive.contentOrNull },
      )
    },
    person = o.string("person"),
    timeMillis = o.long("time") ?: 0L,
    urgent = o.bool("urgent"),
    sensitive = o.bool("sensitive") ?: false,
    conversationKey = o.string("conversationKey")?.takeIf { it.isNotBlank() },
    onlyAlertOnce = o.bool("onlyAlertOnce") ?: false,
  )

  private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
  private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
  private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
  private fun JsonObject.array(key: String): List<JsonElement> = (this[key] as? JsonArray)?.jsonArray ?: emptyList()
}
