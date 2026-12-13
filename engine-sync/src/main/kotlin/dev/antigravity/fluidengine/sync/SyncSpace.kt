package dev.antigravity.fluidengine.sync

import java.util.UUID
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Le modifiche di una scrittura ([SyncSpace.edit]): i campi da cambiare o la cancellazione. Tutto quello che si scrive in un
 * blocco prende lo stesso stamp e finisce nel registro in una transazione sola.
 */
class SyncEditor internal constructor() {
  internal val writes = LinkedHashMap<String, SyncValue?>()
  internal var deleting = false

  /** [field] prende [value]; null lo cancella. */
  fun set(field: String, value: SyncValue?) {
    writes[field] = value
  }

  /** Un testo corto: vince l'ultimo. */
  fun text(field: String, text: String?) = set(field, text?.let(SyncValue::Text))

  /** Un testo lungo: si fonde con le modifiche degli altri dispositivi. */
  fun longText(field: String, text: String?) = set(field, text?.let(SyncValue::LongText))

  fun integer(field: String, value: Long?) = set(field, value?.let(SyncValue::Integer))

  fun real(field: String, value: Double?) = set(field, value?.let(SyncValue::Real))

  fun bool(field: String, value: Boolean?) = set(field, value?.let(SyncValue::Bool))

  /** Cancella l'elemento. E' definitivo: vince su ogni modifica arrivata insieme. */
  fun delete() {
    deleting = true
  }
}

/** Una versione di un campo in conflitto, come la mostra il foglio della scelta. */
class SyncVersion(
  /** L'identificativo della revisione: lo stamp in forma di testo. */
  val revision: String,
  val stamp: SyncHlc,
  val value: SyncValue?,
  /** Vero per la versione che l'app mostra adesso (quella con lo stamp piu' grande). */
  val current: Boolean,
) {
  /** Il dispositivo che l'ha scritta (il nodo del suo orologio): l'app sa dargli un nome («Tablet di Alessio»). */
  val node: String get() = stamp.node

  /** Quando e' stata scritta, in millisecondi dell'orologio corretto. */
  val millis: Long get() = stamp.millis

  /** Il testo, se il valore e' un testo. */
  val text: String?
    get() = when (val v = value) {
      is SyncValue.Text -> v.text
      is SyncValue.LongText -> v.text
      else -> null
    }

  override fun toString(): String = "SyncVersion($revision${if (current) ", attuale" else ""})"
}

/**
 * Un campo che aspetta una scelta: le [versions] in ordine (prima quella attuale, poi le altre dalla piu' nuova). Le
 * [revisions] vanno ripassate a [SyncSpace.resolve] come «quelle che ho visto»: se nel frattempo e' arrivata una revisione
 * nuova, la scelta non vale e torna il confronto aggiornato.
 */
class SyncConflict(
  val space: SyncSpaceId,
  val recordId: String,
  val field: String,
  val versions: List<SyncVersion>,
) {
  val revisions: List<String> get() = versions.map { it.revision }

  override fun equals(other: Any?): Boolean =
    other is SyncConflict && other.space == space && other.recordId == recordId && other.field == field &&
      other.revisions == revisions

  override fun hashCode(): Int = (recordId.hashCode() * 31 + field.hashCode()) * 31 + revisions.hashCode()

  override fun toString(): String = "SyncConflict($space/$recordId.$field: $revisions)"
}

/**
 * F10.9 · Q-37 · Com'e' andato [SyncSpace.restore]: dove sta adesso l'elemento ([recordId]), se e' rinato con un
 * identificativo nuovo ([reborn]: quello chiesto aveva la lapide o non c'era), se e' cambiato qualcosa ([changed]) e se
 * bisogna prima sincronizzare lo spazio ([needsSync], R-05: non ha mai finito una lettura dal relay, e niente e' scritto).
 */
data class SyncRestored(val recordId: String, val reborn: Boolean, val changed: Boolean, val needsSync: Boolean = false)

/** Come e' andata una scelta ([SyncSpace.resolve]). */
sealed class SyncResolution {
  /** Fatto. [copies] sono gli elementi nuovi nati da «tieni tutte e due» (vuota se se n'e' tenuta una sola). */
  data class Resolved(val copies: List<String>) : SyncResolution()

  /** Nel frattempo e' cambiato qualcosa: [current] e' il confronto di adesso (null se il conflitto non c'e' piu'). */
  data class Stale(val current: SyncConflict?) : SyncResolution()

  /** L'elemento o il campo non esistono (cancellati). */
  data object NotFound : SyncResolution()
}

/**
 * Lo stato di uno spazio, come lo legge l'interfaccia: gli elementi vivi, i conflitti, le modifiche in attesa e come e'
 * andata l'ultima sincronizzazione.
 */
data class SyncSpaceState(
  /** Gli elementi non cancellati, per identificativo. */
  val records: Map<String, SyncDocument>,
  val conflicts: List<SyncConflict>,
  /**
   * Gli elementi con modifiche non ancora confermate dal relay: «3 modifiche in attesa». Un elemento conta una volta,
   * quanti che siano i campi cambiati; «tieni tutte e due» ne conta due, l'elemento e la sua copia.
   */
  val pending: Int,
  val syncing: Boolean,
  /** L'ora corretta dell'ultima sincronizzazione riuscita, o null. */
  val lastSuccessMillis: Long?,
  /** Perche' l'ultima sincronizzazione non e' riuscita; null dopo una riuscita. */
  val failure: SyncFailure?,
  /** Vero finche' il registro non e' stato letto dal disco. */
  val loading: Boolean = false,
  /**
   * R2 · Gli elementi con una riga del relay che questo dispositivo non sa aprire, messa da parte per non fermare lo
   * spazio ([SyncConfig.unreadableRetries]): la chiave di un'epoca che non c'e' ancora, un engine piu' nuovo, un contenuto
   * rovinato. Si riprovano a ogni sincronizzazione; quando si aprono escono da qui.
   */
  val unreadable: List<String> = emptyList(),
) {
  companion object {
    internal val Loading = SyncSpaceState(emptyMap(), emptyList(), 0, false, null, null, loading = true)
  }
}

/** Cosa ha fatto una sincronizzazione di uno spazio. */
class SyncSpaceReport(
  val space: SyncSpaceId,
  /** Elementi accettati dal relay. */
  val pushed: Int,
  /** Righe arrivate e applicate. */
  val pulled: Int,
  /** Elementi fusi (modifiche di qui e di la' sullo stesso elemento). */
  val merged: Int,
  /** Conflitti nuovi da scegliere. */
  val conflicts: Int,
  /** Voci del registro superate da una cancellazione arrivata da un altro dispositivo. */
  val supersededByDelete: Int,
  /** Pietre tombali tolte dal registro. */
  val purged: Int,
  /** Vero se il dispositivo era fermo da troppo e ha riletto tutto. */
  val fullResync: Boolean,
  val failure: SyncFailure?,
  /** R2 · Gli elementi con una riga messa da parte perche' non si apre ([SyncSpaceState.unreadable]). */
  val unreadable: List<String> = emptyList(),
) {
  override fun toString(): String =
    "SyncSpaceReport($space: mandati $pushed, arrivati $pulled, fusi $merged, conflitti $conflicts, " +
      "superati $supersededByDelete, tolti $purged${if (fullResync) ", riletto tutto" else ""}" +
      "${if (unreadable.isNotEmpty()) ", da parte ${unreadable.size}" else ""}${failure?.let { ", $it" } ?: ""})"
}

/**
 * Uno spazio: i dati di un'app di una persona, oppure uno spazio condiviso. Si apre con [FluidSync.space].
 *
 * **Prima il registro, poi la rete.** [edit], [create] e [delete] scrivono subito nel registro locale, in una transazione
 * con la voce che le ricorda, e l'interfaccia le vede subito ([state]); l'app funziona tutta senza rete. Poi chiedono un
 * invio ([SyncScheduler]): con l'app su WorkManager ([FluidSyncWork]) parte quando c'e' rete.
 *
 * **La sincronizzazione** ([sync]) fa, in ordine:
 * 1. rimanda l'invio rimasto in volo, identico e con la stessa chiave: se il relay l'aveva gia' applicato risponde come la
 *    prima volta, e niente si scrive due volte;
 * 2. legge le novita' dal cursore e le fonde con le modifiche in attesa ([SyncMerge]); se il cursore e' scaduto (fermo per
 *    mesi) rilegge tutto, e un elemento che il relay non ha piu' era stato cancellato;
 * 3. manda le modifiche, sigillate da chi chiama ([SyncSealer]), salvando l'invio prima di partire; i conflitti tornano
 *    indietro, si fondono e ripartono;
 * 4. compatta il registro: le voci confermate se ne vanno, le pietre tombali dopo il loro tempo.
 *
 * Tutto il lavoro (registro, unione, sigillo) gira sul dispatcher dell'engine, mai sul thread principale.
 */
class SyncSpace internal constructor(
  val id: SyncSpaceId,
  private val engine: FluidSync,
) {
  private val key = id.value
  private val store get() = engine.store
  private val clock get() = engine.clock
  private val config get() = engine.config

  /** Le scritture e le applicazioni nel registro, una alla volta. */
  private val mutex = Mutex()

  /** Una sincronizzazione alla volta per spazio. */
  private val syncMutex = Mutex()

  private val mirror = java.util.TreeMap<String, SyncDocument>()
  private var loaded = false
  private var pending = 0
  private var syncing = false
  private var lastSuccess: Long? = null
  private var failure: SyncFailure? = null
  /** R2 · Gli elementi con una riga messa da parte ([SyncSpaceState.unreadable]). */
  private var unreadableIds: List<String> = emptyList()

  private val _state = MutableStateFlow(SyncSpaceState.Loading)

  /** Lo stato dello spazio: cambia dopo ogni scrittura, ogni sincronizzazione e ogni scelta. */
  val state: StateFlow<SyncSpaceState> = _state.asStateFlow()

  /** Legge il registro dal disco, se non l'ha gia' fatto. Le altre chiamate lo fanno da sole. */
  suspend fun load() = withContext(engine.dispatcher) { mutex.withLock { ensureLoadedLocked() } }

  /** Il documento di [recordId] com'e' adesso (anche una pietra tombale), o null. */
  suspend fun document(recordId: String): SyncDocument? = withContext(engine.dispatcher) {
    mutex.withLock {
      ensureLoadedLocked()
      store.transaction { record(key, recordId)?.local }
    }
  }

  /**
   * Scrive in [recordId] le modifiche di [block]. Risponde falso se non c'era niente da scrivere o se l'elemento e' stato
   * cancellato (la cancellazione e' definitiva). Un elemento che non c'e' nasce.
   */
  suspend fun edit(recordId: String, block: SyncEditor.() -> Unit): Boolean {
    require(recordId.isNotBlank() && recordId.length <= 200) { "elemento non valido: «$recordId»" }
    val editor = SyncEditor().apply(block)
    if (editor.writes.isEmpty() && !editor.deleting) return false
    val changed = write(editor) { recordId }
    if (changed) engine.requestSync()
    return changed
  }

  /**
   * Scrive [editor] nell'elemento scelto da [pick], dentro la stessa transazione della scelta. Risponde se ha scritto.
   */
  private suspend fun write(editor: SyncEditor, pick: SyncStoreTransaction.() -> String?): Boolean =
    withContext(engine.dispatcher) {
      mutex.withLock {
        ensureLoadedLocked()
        val result = store.transaction {
          val recordId = pick() ?: return@transaction null
          val rec = record(key, recordId)
          val local = rec?.local ?: SyncDocument.Empty
          if (local.isDeleted) return@transaction null
          var doc = local
          var seq = nextSeq()
          val stamp = clock.now()
          if (editor.deleting) {
            doc = SyncDocument.tombstone(stamp)
            appendJournal(key, SyncJournalEntry(seq++, recordId, stamp, SyncChange.Delete))
          } else {
            for ((field, value) in editor.writes) {
              val prev = doc.fields[field]
              if (prev != null && prev.value == value) continue
              doc = doc.with(field, SyncField(value, stamp, prev?.alternatives.orEmpty()))
              appendJournal(key, SyncJournalEntry(seq++, recordId, stamp, SyncChange.Write(field, value)))
            }
          }
          if (doc == local && rec != null) return@transaction null
          putMeta(key, MetaSeq, SyncStoreCodec.encodeLong(seq - 1))
          putMeta("", MetaClock, SyncStoreCodec.encodeHlc(clock.current))
          val next = (rec ?: SyncStoredRecord(recordId, local, null, 0, false)).copy(local = doc, dirty = true)
          putRecord(key, next)
          next to journalRecordCount(key)
        } ?: return@withLock false
        updateMirrorLocked(listOf(result.first), result.second)
        true
      }
    }

  /**
   * F10.9 · Q-37 · Rimette un elemento del backup che **ora manca** (il ripristino con la sincronizzazione accesa), come
   * una modifica nuova che arriva agli altri dispositivi:
   * - [recordId] con la lapide, o che il registro non conosce (gia' compattato): l'elemento **rinasce** con un
   *   identificativo nuovo e il contenuto di [block] ([SyncRestored.reborn]). La cancellazione resta definitiva sul relay
   *   (una scrittura su una lapide torna come conflitto, e la lapide vince): la rinascita e' un elemento nuovo, che gli
   *   altri dispositivi vedono vivo.
   * - [recordId] vivo: di serie ([onlyIfMissing]) **non lo tocca** (R-13): Q-37 rimette cio' che manca e non riporta
   *   indietro le modifiche fatte dopo il backup. Con [onlyIfMissing] falso lo riscrive con stamp nuovi, che vincono
   *   sulle modifiche piu' vecchie degli altri dispositivi.
   * - Uno spazio che non ha **mai finito una lettura** dal relay (un telefono nuovo, dopo `attach` o `clearSpace`):
   *   un identificativo sconosciuto potrebbe essere vivo sul relay, e farlo rinascere farebbe un doppione (R-05). Non
   *   scrive niente e risponde [SyncRestored.needsSync]: l'app sincronizza ([sync]) e riprova.
   *
   * Controllo e scrittura stanno nella stessa transazione. L'app che tiene l'identificativo nei suoi dati, o in altri
   * spazi (un'etichetta che punta a un preferito), lo cambia con [SyncRestored.recordId] nello stesso giro. [block] non
   * puo' cancellare.
   */
  suspend fun restore(recordId: String, onlyIfMissing: Boolean = true, block: SyncEditor.() -> Unit): SyncRestored {
    require(recordId.isNotBlank() && recordId.length <= 200) { "elemento non valido: «$recordId»" }
    val editor = SyncEditor().apply(block)
    require(!editor.deleting) { "un ripristino non cancella" }
    var reborn = false
    var waiting = false
    var target = recordId
    val changed = write(editor) {
      val rec = record(key, recordId)
      when {
        rec != null && !rec.local.isDeleted -> if (onlyIfMissing) null else recordId
        rec == null && lastSuccess == null -> {
          waiting = true
          null
        }
        else -> {
          reborn = true
          target = newRecordId()
          target
        }
      }
    }
    if (changed) engine.requestSync()
    return SyncRestored(target, reborn, changed, needsSync = waiting)
  }

  /** Crea un elemento nuovo con un identificativo casuale e ci scrive [block]. Risponde l'identificativo. */
  suspend fun create(block: SyncEditor.() -> Unit): String {
    val id = newRecordId()
    edit(id) {
      block()
    }
    return id
  }

  /** Cancella [recordId]. Definitivo: vince su ogni modifica arrivata insieme da un altro dispositivo. */
  suspend fun delete(recordId: String): Boolean = edit(recordId) { delete() }

  /**
   * Sceglie in un conflitto. [keep] sono le revisioni da tenere: una sola («tieni questa»), oppure piu' d'una («tieni tutte
   * e due»: la prima resta nell'elemento, ogni altra diventa un elemento nuovo, copia di questo con quella versione, come
   * «Mantieni entrambi» di File). [seen] sono le revisioni che la persona aveva davanti: se non sono piu' quelle di adesso
   * (e' arrivata una revisione nuova a foglio aperto) la scelta non si applica e torna [SyncResolution.Stale] col confronto
   * aggiornato.
   */
  suspend fun resolve(recordId: String, field: String, keep: List<String>, seen: Collection<String>): SyncResolution {
    require(keep.isNotEmpty()) { "scegli almeno una revisione" }
    val outcome = withContext(engine.dispatcher) {
      mutex.withLock {
        ensureLoadedLocked()
        val result = store.transaction {
          val rec = record(key, recordId) ?: return@transaction SyncResolution.NotFound to null
          if (rec.local.isDeleted) return@transaction SyncResolution.NotFound to null
          val current = rec.local.fields[field] ?: return@transaction SyncResolution.NotFound to null
          val now = conflictOf(id, recordId, field, current)
          if (now == null || now.revisions.toSet() != seen.toSet()) {
            return@transaction SyncResolution.Stale(now) to null
          }
          require(keep.all { it in now.revisions }) { "revisione sconosciuta in $keep" }
          val byRevision = now.versions.associateBy { it.revision }
          val stamp = clock.now()
          var seq = nextSeq()
          val chosen = byRevision.getValue(keep.first()).value
          val doc = rec.local.with(field, SyncField(chosen, stamp, emptyList()))
          appendJournal(key, SyncJournalEntry(seq++, recordId, stamp, SyncChange.Choose(field, keep)))
          val touched = ArrayList<SyncStoredRecord>()
          val updated = rec.copy(local = doc, dirty = true)
          putRecord(key, updated)
          touched += updated
          val copies = ArrayList<String>()
          for (revision in keep.drop(1)) {
            val copyId = newRecordId()
            val fields = doc.fields.mapValues { (_, f) -> SyncField(f.value, stamp, emptyList()) } +
              (field to SyncField(byRevision.getValue(revision).value, stamp, emptyList()))
            val copy = SyncStoredRecord(copyId, SyncDocument(fields), null, 0, true)
            for ((name, f) in copy.local.fields) {
              appendJournal(key, SyncJournalEntry(seq++, copyId, stamp, SyncChange.Write(name, f.value)))
            }
            putRecord(key, copy)
            touched += copy
            copies += copyId
          }
          putMeta(key, MetaSeq, SyncStoreCodec.encodeLong(seq - 1))
          putMeta("", MetaClock, SyncStoreCodec.encodeHlc(clock.current))
          SyncResolution.Resolved(copies) to (touched to journalRecordCount(key))
        }
        result.second?.let { (touched, size) -> updateMirrorLocked(touched, size) }
        result.first
      }
    }
    if (outcome is SyncResolution.Resolved) engine.requestSync()
    return outcome
  }

  /** Il conflitto di [recordId].[field] com'e' adesso, o null. */
  fun conflict(recordId: String, field: String): SyncConflict? =
    _state.value.conflicts.firstOrNull { it.recordId == recordId && it.field == field }

  /** Sincronizza adesso: vedi la descrizione della classe. Non lancia per gli errori di rete: li mette nel resoconto e nello stato. */
  suspend fun sync(): SyncSpaceReport = withContext(engine.dispatcher) {
    syncMutex.withLock {
      mutex.withLock { ensureLoadedLocked() }
      val report = ReportBuilder()
      if (engine.isDetached()) {
        // F10.9 · E-147 · Il registro e' staccato dall'account: niente rete finche' non si ricollega.
        val detached = SyncFailure.Rejected(SyncFailure.Detached, "registro staccato dall'account")
        report.failure = detached
        mutex.withLock {
          failure = detached
          publishLocked()
        }
        return@withLock report.build(id, unreadableIds)
      }
      try {
        setSyncing(true)
        // F10.9 · R-01 · Il lavoro gira in un figlio che [FluidSync.detach] puo' annullare: detach non aspetta una
        // sincronizzazione ferma su un token dello Store (che puo' aspettare proprio chi chiama detach).
        coroutineScope {
          val work = launch(FluidSync.InSyncWork(engine), start = CoroutineStart.LAZY) {
            resendInflight(report)
            pull(report)
            push(report)
            compact(report)
            mutex.withLock {
              lastSuccess = clock.wallMillis()
              failure = null
              store.transaction { putMeta(key, MetaLastSuccess, SyncStoreCodec.encodeLong(lastSuccess!!)) }
              publishLocked()
            }
          }
          running = work
          // detach segna il registro prima di annullare: o lo vede qui, o trova [running].
          if (engine.isDetached()) work.cancel() else work.start()
          work.join()
          running = null
          if (work.isCancelled) throw SyncRelayException(SyncFailure.Rejected(SyncFailure.Detached, "registro staccato durante la sincronizzazione"))
        }
      } catch (e: Exception) {
        // Un errore della rete o del relay, un sigillo che non si fa (la chiave dell'account non c'e' ancora) o un dato
        // rovinato nel registro: diventa lo stato, e la sincronizzazione riprova la prossima volta. Il resto (un difetto,
        // una cancellazione della coroutine) sale.
        val failed = when (e) {
          is SyncRelayException -> e.failure
          is SyncSealException -> SyncFailure.Rejected("seal", e.message)
          is SyncFormatException -> SyncFailure.Rejected("corrupt", e.message)
          else -> throw e
        }
        report.failure = failed
        mutex.withLock {
          failure = failed
          publishLocked()
        }
      } finally {
        running = null
        withContext(NonCancellable) { setSyncing(false) }
      }
      report.build(id, unreadableIds)
    }
  }

  /** F10.9 · R-01 · Il lavoro della sincronizzazione in corso, o `null`. */
  @Volatile private var running: Job? = null

  /** F10.9 · R-01 · Annulla la sincronizzazione in corso, se c'e' ([FluidSync.detach]). */
  internal fun cancelRunningSync() {
    running?.cancel()
  }

  /** F10.9 · E-147 · [block] con lo spazio fermo: nessuna sincronizzazione, nessuna scrittura. */
  internal suspend fun <T> holding(block: suspend () -> T): T = syncMutex.withLock { mutex.withLock { block() } }

  /** F10.9 · E-147 · Rilegge il registro dopo un cambio ([FluidSync.detach] e gli altri), sotto [holding]. */
  internal fun reloadLocked() {
    loaded = false
    failure = null
    ensureLoadedLocked()
  }

  /** F10.9 · E-147 · Come [reloadLocked], per uno spazio non fermato. */
  internal suspend fun reload() = withContext(engine.dispatcher) { mutex.withLock { reloadLocked() } }

  internal suspend fun hasSendableChanges(): Boolean = withContext(engine.dispatcher) {
    mutex.withLock {
      if (pending == 0) return@withLock false
      val parked = unreadableIds.toHashSet()
      store.transaction { records(key).any { it.dirty && it.recordId !in parked } }
    }
  }

  // --- La sincronizzazione, passo per passo ------------------------------------------------------------------------

  private suspend fun resendInflight(report: ReportBuilder) {
    val inflight = mutex.withLock {
      store.transaction {
        val saved = meta(key, MetaInflight)?.let(SyncStoreCodec::decodeInflight) ?: return@transaction null
        // La vecchia coda conteneva anche il documento. Conserva chiave e byte dell'invio e riscrivi solo il formato.
        if (saved.changes.any { it.document != null }) putMeta(key, MetaInflight, SyncStoreCodec.encodeInflight(saved))
        saved
      }
    } ?: return
    val result = engine.callPush(id, inflight.batch())
    applyPush(inflight, result, report)
  }

  private suspend fun pull(report: ReportBuilder) {
    var cursor = mutex.withLock { SyncStoreCodec.decodeLong(store.transaction { meta(key, MetaCursor) }) ?: 0L }
    // Una lettura da zero e' sempre completa: alla fine, un elemento confermato che il relay non ha piu' e' stato
    // cancellato. Vale anche per un dispositivo che ha solo mandato e mai letto (cursore a zero, versioni confermate).
    var full = cursor == 0L
    val seen = HashSet<String>()
    // R2 · Le righe che non si aprono: quelle messe da parte si riprovano qui, prima di leggere le novita'.
    val parked = mutex.withLock { store.transaction { readUnreadable() } }
    retryParked(parked, report)
    while (true) {
      val page = engine.callPull(id, cursor, config.pageSize, full)
      when (page) {
        is SyncPullResult.CursorExpired -> {
          if (full) throw SyncRelayException(SyncFailure.Rejected("cursor_expired", "il relay rifiuta la lettura completa"))
          full = true
          report.fullResync = true
          cursor = 0L
          seen.clear()
          continue
        }
        is SyncPullResult.Rows -> {
          if (page.next < cursor || (page.hasMore && page.next == cursor)) {
            throw SyncRelayException(SyncFailure.Rejected("relay_senza_progressi", "il cursore della pagina non avanza"))
          }
          val opened = ArrayList<Pair<SyncRemoteRow, SyncDocument>>(page.rows.size)
          var stopped: SyncFailure? = null
          var stoppedSeq = 0L
          for (row in page.rows) {
            val doc = try {
              openRow(row)
            } catch (error: Exception) {
              val failure = unreadable(row, error)
              seen += row.recordId
              if (parkUnreadable(parked, row, failure)) continue
              stopped = failure
              stoppedSeq = row.seq
              break
            }
            parked[row.recordId]?.let { if (it.row.version <= row.version) parked.remove(row.recordId) }
            opened += row to doc
          }
          // Il relay può assegnare lo stesso seq a più righe. Con since esclusivo, fermarsi dentro quel gruppo
          // perderebbe sia la riga illeggibile sia quelle che la seguono con lo stesso seq.
          val next = if (stopped == null) page.next else opened.lastOrNull { it.first.seq < stoppedSeq }?.first?.seq ?: cursor
          mutex.withLock {
            val touched = store.transaction {
              val out = ArrayList<SyncStoredRecord>()
              for ((row, doc) in opened) applyRemoteRow(row, doc, report)?.let(out::add)
              if (!full) putMeta(key, MetaCursor, SyncStoreCodec.encodeLong(next))
              putMeta(key, MetaUnreadable, SyncStoreCodec.encodeUnreadable(parked))
              putMeta("", MetaClock, SyncStoreCodec.encodeHlc(clock.current))
              out to journalRecordCount(key)
            }
            unreadableIds = parked.values.filter { it.parked }.map { it.row.recordId }
            updateMirrorLocked(touched.first, touched.second)
          }
          opened.forEach { seen += it.first.recordId }
          stopped?.let { throw SyncRelayException(it) }
          cursor = next
          if (!page.hasMore) break
        }
      }
    }
    if (full && parked.keys.any { it !in seen }) {
      // Una riga da parte che il relay, riletto tutto, non ha piu': l'elemento e' stato cancellato, vale quello.
      parked.keys.retainAll(seen)
      mutex.withLock {
        store.transaction { putMeta(key, MetaUnreadable, SyncStoreCodec.encodeUnreadable(parked)) }
        unreadableIds = parked.values.filter { it.parked }.map { it.row.recordId }
      }
    }
    if (full) {
      // Rilette tutte le righe: un elemento che il relay aveva e che ora non ha piu' e' stato cancellato, e la sua pietra
      // tombale e' gia' scaduta. Vale la cancellazione, come se l'avessimo vista in tempo.
      mutex.withLock {
        val touched = store.transaction {
          val out = ArrayList<SyncStoredRecord>()
          for (rec in records(key)) {
            if (rec.baseVersion > 0 && rec.recordId !in seen && !rec.local.isDeleted) {
              val dropped = removeJournal(key, rec.recordId, Long.MAX_VALUE)
              if (rec.dirty) report.supersededByDelete += dropped
              val tomb = SyncDocument.tombstone(SyncHlc.Zero)
              val next = rec.copy(local = tomb, base = tomb, baseVersion = 0, dirty = false)
              putRecord(key, next)
              out += next
            }
          }
          putMeta(key, MetaCursor, SyncStoreCodec.encodeLong(cursor))
          out to journalRecordCount(key)
        }
        updateMirrorLocked(touched.first, touched.second)
      }
    }
  }

  /**
   * R2 · Riprova le righe messe da parte: quella che ora si apre (e' arrivata la chiave, l'app e' stata aggiornata) si
   * applica come se arrivasse adesso; quella superata da una versione gia' applicata se ne va; le altre restano.
   */
  private suspend fun retryParked(parked: LinkedHashMap<String, SyncUnreadable>, report: ReportBuilder) {
    if (parked.isEmpty()) return
    val opened = ArrayList<Pair<SyncRemoteRow, SyncDocument>>()
    val gone = ArrayList<String>()
    for (entry in parked.values.filter { it.parked }) {
      val row = entry.row
      val base = mutex.withLock { store.transaction { record(key, row.recordId)?.baseVersion } } ?: 0L
      if (base >= row.version) { gone += row.recordId; continue }
      val doc = try {
        openRow(row)
      } catch (error: Exception) {
        unreadable(row, error)
        continue
      }
      opened += row to doc
      gone += row.recordId
    }
    if (gone.isEmpty()) return
    gone.forEach { parked.remove(it) }
    mutex.withLock {
      val touched = store.transaction {
        val out = ArrayList<SyncStoredRecord>()
        for ((row, doc) in opened) applyRemoteRow(row, doc, report)?.let(out::add)
        putMeta(key, MetaUnreadable, SyncStoreCodec.encodeUnreadable(parked))
        putMeta("", MetaClock, SyncStoreCodec.encodeHlc(clock.current))
        out to journalRecordCount(key)
      }
      unreadableIds = parked.values.filter { it.parked }.map { it.row.recordId }
      updateMirrorLocked(touched.first, touched.second)
    }
  }

  private suspend fun push(report: ReportBuilder) {
    repeat(config.maxPushRounds) {
      // 1. Cosa mandare: gli elementi con modifiche, i piu' vecchi prima. Un elemento nato e cancellato senza mai partire
      //    non ha niente da dire al relay: se ne va col suo registro.
      val ready = mutex.withLock {
        val picked = store.transaction {
          val dropped = ArrayList<SyncStoredRecord>()
          val out = ArrayList<Pair<SyncStoredRecord, Long>>()
          val parked = unreadableIds.toHashSet()
          val dirty = records(key).filter { it.dirty && it.recordId !in parked }
          for (rec in dirty) {
            if (rec.local.isDeleted && rec.baseVersion == 0L) {
              removeJournal(key, rec.recordId, Long.MAX_VALUE)
              removeRecord(key, rec.recordId)
              dropped += rec
              continue
            }
            out += rec to lastJournalSeq(key, rec.recordId)
          }
          Triple(out.sortedBy { it.second }.take(config.pushBatchSize), dropped, journalRecordCount(key))
        }
        if (picked.second.isNotEmpty()) {
          picked.second.forEach { mirror.remove(it.recordId) }
          pending = picked.third
          publishLocked()
        }
        picked.first
      }
      if (ready.isEmpty()) return
      // 2. Il sigillo, fuori dal registro: lo mette chi chiama.
      val changes = ready.map { (rec, through) ->
        val version = rec.baseVersion + 1
        val payload = engine.sealer.seal(
          SyncSealContext(id, rec.recordId, version),
          SyncDocumentCodec.encode(rec.local),
        )
        SyncInflightChange(rec.recordId, rec.baseVersion, rec.local.isDeleted, payload, rec.local, through)
      }
      val inflight = SyncInflight(UUID.randomUUID().toString(), changes)
      // 3. Salvato prima di partire: se il processo muore o la rete cade, si rimanda identico.
      mutex.withLock { store.transaction { putMeta(key, MetaInflight, SyncStoreCodec.encodeInflight(inflight)) } }
      val result = engine.callPush(id, inflight.batch())
      applyPush(inflight, result, report)
    }
  }

  private suspend fun applyPush(inflight: SyncInflight, result: SyncPushResult, report: ReportBuilder) {
    // I conflitti tornano sigillati: si aprono fuori dal registro. Uno che non si apre lascia l'elemento com'era.
    val opened = ArrayList<Pair<SyncRemoteRow, SyncDocument>>()
    val blocked = ArrayList<Pair<SyncRemoteRow, SyncFailure>>()
    for (row in result.conflicts) {
      runCatching { openRow(row) }
        .onSuccess { opened += row to it }
        .onFailure { blocked += row to unreadable(row, it) }
    }
    val changes = inflight.changes.associateBy { it.recordId }
    val acceptedChanges = result.accepted.mapNotNull { accepted ->
      changes[accepted.recordId]?.let { change -> Triple(accepted, change, sentDocument(change)) }
    }
    var retry: SyncFailure? = null
    mutex.withLock {
      val touched = store.transaction {
        val out = ArrayList<SyncStoredRecord>()
        val parked = readUnreadable()
        for ((accepted, change, base) in acceptedChanges) {
          val rec = record(key, accepted.recordId) ?: continue
          val next = rec.copy(
            base = base,
            baseVersion = accepted.version,
            dirty = rec.local != base && !(base.isDeleted && rec.local.isDeleted),
          )
          removeJournal(key, rec.recordId, change.throughSeq)
          if (!next.dirty) removeJournal(key, rec.recordId, Long.MAX_VALUE)
          putRecord(key, next)
          out += next
          report.pushed++
        }
        for ((row, doc) in opened) {
          parked[row.recordId]?.let { if (it.row.version <= row.version) parked.remove(row.recordId) }
          val mine = changes[row.recordId]
          val rec = record(key, row.recordId)
          if (mine != null && rec != null && !row.deleted && row.version > rec.baseVersion &&
            (doc == mine.document || (row.version == mine.baseVersion + 1 && row.payload == mine.payload))
          ) {
            // Il «conflitto» e' la nostra stessa scrittura, applicata quando la risposta si era persa e il relay ha gia'
            // dimenticato la chiave: e' una conferma, e la base e' quello che avevamo mandato.
            val next = rec.copy(base = doc, baseVersion = row.version, dirty = rec.local != doc)
            removeJournal(key, rec.recordId, mine.throughSeq)
            if (!next.dirty) removeJournal(key, rec.recordId, Long.MAX_VALUE)
            putRecord(key, next)
            out += next
            report.pushed++
            continue
          }
          applyRemoteRow(row, doc, report, conflict = true)?.let(out::add)
        }
        for ((row, failure) in blocked) {
          val base = record(key, row.recordId)?.baseVersion ?: 0L
          if (row.version > base && !parkUnreadable(parked, row, failure)) retry = failure
        }
        if (result.conflicts.isNotEmpty()) putMeta(key, MetaUnreadable, SyncStoreCodec.encodeUnreadable(parked))
        putMeta(key, MetaInflight, null)
        putMeta("", MetaClock, SyncStoreCodec.encodeHlc(clock.current))
        Triple(out, journalRecordCount(key), parked.values.filter { it.parked }.map { it.row.recordId })
      }
      unreadableIds = touched.third
      updateMirrorLocked(touched.first, touched.second)
    }
    retry?.let { throw SyncRelayException(it) }
  }

  private suspend fun sentDocument(change: SyncInflightChange): SyncDocument {
    change.document?.let { return it }
    val payload = change.payload ?: throw SyncFormatException("invio in volo senza contenuto")
    val context = SyncSealContext(id, change.recordId, change.baseVersion + 1)
    return SyncDocumentCodec.decode(engine.sealer.open(context, payload))
  }

  private fun SyncStoreTransaction.readUnreadable(): LinkedHashMap<String, SyncUnreadable> =
    meta(key, MetaUnreadable)?.let(SyncStoreCodec::decodeUnreadable) ?: LinkedHashMap()

  /** Conserva i tentativi di quella versione e dice se la riga può già restare da parte. */
  private fun parkUnreadable(
    parked: MutableMap<String, SyncUnreadable>,
    row: SyncRemoteRow,
    failure: SyncFailure,
  ): Boolean {
    val known = parked[row.recordId]
    if (known != null && known.parked && known.row.version >= row.version) return true
    val attempts = if (known != null && known.row.version == row.version) known.attempts + 1 else 1
    val aside = known?.parked == true || attempts >= config.unreadableRetries
    parked[row.recordId] = SyncUnreadable(row, attempts, aside, failure.toString())
    return aside
  }

  /** Applica una riga del relay nel registro. Risponde l'elemento cambiato, o null se non c'era niente da fare. */
  private fun SyncStoreTransaction.applyRemoteRow(
    row: SyncRemoteRow,
    remote: SyncDocument,
    report: ReportBuilder,
    conflict: Boolean = false,
  ): SyncStoredRecord? {
    val rec = record(key, row.recordId)
    // Una riga che conosciamo gia' (la nostra scrittura che torna, un invio ripetuto, un relay che ripete): niente.
    if (rec != null && row.version <= rec.baseVersion && !row.deleted) return null
    if (rec != null && rec.local.isDeleted && !rec.dirty && row.deleted) return null
    clock.observe(remote.latestStamp)
    if (!conflict) report.pulled++
    val next = when {
      rec == null -> SyncStoredRecord(row.recordId, remote, remote, row.version, dirty = false)
      remote.isDeleted -> {
        val dropped = removeJournal(key, row.recordId, Long.MAX_VALUE)
        if (rec.dirty && !rec.local.isDeleted) report.supersededByDelete += dropped
        rec.copy(local = remote, base = remote, baseVersion = row.version, dirty = false)
      }
      !rec.dirty -> rec.copy(local = remote, base = remote, baseVersion = row.version, dirty = false)
      else -> {
        val before = rec.local.conflictedFields.toSet()
        val merged = SyncMerge.merge(rec.base, rec.local, remote, clock::now, config.maxMergeEdits)
        report.merged++
        if (merged.conflictedFields.any { it !in before }) report.conflicts++
        val clean = merged == remote
        if (clean) removeJournal(key, row.recordId, Long.MAX_VALUE)
        rec.copy(local = merged, base = remote, baseVersion = row.version, dirty = !clean)
      }
    }
    putRecord(key, next)
    return next
  }

  private suspend fun openRow(row: SyncRemoteRow): SyncDocument {
    val payload = row.payload
    if (payload == null) {
      if (row.deleted) return SyncDocument.tombstone(SyncHlc.Zero)
      throw SyncFormatException("riga ${row.recordId} senza contenuto")
    }
    val plain = engine.sealer.open(SyncSealContext(id, row.recordId, row.version), payload)
    val doc = SyncDocumentCodec.decode(plain)
    if (row.deleted && !doc.isDeleted) return SyncDocument.tombstone(doc.latestStamp)
    return doc
  }

  private fun unreadable(row: SyncRemoteRow, error: Throwable): SyncFailure {
    if (error is SyncRelayException) throw error
    if (error !is SyncSealException && error !is SyncFormatException) throw error
    return SyncFailure.Rejected("unreadable", "${row.recordId}: ${error.message}")
  }

  private suspend fun compact(report: ReportBuilder) {
    val horizon = clock.wallMillis() - config.tombstoneRetentionMillis
    mutex.withLock {
      val removed = store.transaction {
        val gone = ArrayList<String>()
        for (rec in records(key)) {
          val deleted = rec.local.deleted ?: continue
          if (rec.dirty) continue
          // Una pietra tombale confermata resta il tempo del relay, poi se ne va; una mai arrivata al relay subito.
          if (rec.baseVersion == 0L || deleted.millis < horizon) {
            removeJournal(key, rec.recordId, Long.MAX_VALUE)
            removeRecord(key, rec.recordId)
            gone += rec.recordId
          }
        }
        gone to journalRecordCount(key)
      }
      report.purged += removed.first.size
      removed.first.forEach { mirror.remove(it) }
      pending = removed.second
      publishLocked()
    }
  }

  // --- Lo stato ------------------------------------------------------------------------------------------------------

  private fun ensureLoadedLocked() {
    if (loaded) return
    engine.restoreClock()
    val (records, size, last) = store.transaction {
      Triple(records(key), journalRecordCount(key), SyncStoreCodec.decodeLong(meta(key, MetaLastSuccess)))
    }
    unreadableIds = store.transaction { meta(key, MetaUnreadable) }
      ?.let { runCatching { SyncStoreCodec.decodeUnreadable(it) }.getOrNull() }
      ?.values?.filter { it.parked }?.map { it.row.recordId }.orEmpty()
    mirror.clear()
    for (rec in records) mirror[rec.recordId] = rec.local
    pending = size
    lastSuccess = last
    loaded = true
    publishLocked()
  }

  private fun updateMirrorLocked(touched: List<SyncStoredRecord>, pendingRecords: Int) {
    for (rec in touched) mirror[rec.recordId] = rec.local
    pending = pendingRecords
    publishLocked()
  }

  private suspend fun setSyncing(value: Boolean) {
    mutex.withLock {
      syncing = value
      publishLocked()
    }
  }

  private fun publishLocked() {
    val alive = java.util.TreeMap<String, SyncDocument>()
    val conflicts = ArrayList<SyncConflict>()
    for ((recordId, doc) in mirror) {
      if (doc.isDeleted) continue
      alive[recordId] = doc
      for ((name, field) in doc.fields) {
        if (field.inConflict) conflictOf(id, recordId, name, field)?.let(conflicts::add)
      }
    }
    _state.value = SyncSpaceState(
      records = java.util.Collections.unmodifiableMap(alive),
      conflicts = conflicts,
      pending = pending,
      syncing = syncing,
      lastSuccessMillis = lastSuccess,
      failure = failure,
      unreadable = unreadableIds,
    )
    engine.onSpaceChanged()
  }

  private fun SyncStoreTransaction.nextSeq(): Long = (SyncStoreCodec.decodeLong(meta(key, MetaSeq)) ?: 0L) + 1

  private class ReportBuilder {
    var pushed = 0
    var pulled = 0
    var merged = 0
    var conflicts = 0
    var supersededByDelete = 0
    var purged = 0
    var fullResync = false
    var failure: SyncFailure? = null

    fun build(space: SyncSpaceId, unreadable: List<String>) =
      SyncSpaceReport(space, pushed, pulled, merged, conflicts, supersededByDelete, purged, fullResync, failure, unreadable)
  }

  internal companion object {
    const val MetaSeq = "seq"
    const val MetaCursor = "cursor"
    const val MetaInflight = "inflight"
    const val MetaLastSuccess = "last-success"
    const val MetaClock = "clock"
    /** R2 · Le righe che non si aprono: i tentativi su quella che ferma lo spazio, e quelle messe da parte. */
    const val MetaUnreadable = "unreadable"

    /** Un identificativo casuale: 22 caratteri, nessun titolo o nome dentro (sul relay sta in chiaro). */
    fun newRecordId(): String {
      val uuid = UUID.randomUUID()
      val bytes = java.nio.ByteBuffer.allocate(16).putLong(uuid.mostSignificantBits).putLong(uuid.leastSignificantBits).array()
      return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun conflictOf(space: SyncSpaceId, recordId: String, field: String, current: SyncField): SyncConflict? {
      if (!current.inConflict) return null
      val versions = ArrayList<SyncVersion>(current.alternatives.size + 1)
      versions += SyncVersion(current.revision, current.stamp, current.value, current = true)
      for (alt in current.alternatives.sortedByDescending { it.stamp }) {
        versions += SyncVersion(alt.revision, alt.stamp, alt.value, current = false)
      }
      return SyncConflict(space, recordId, field, versions)
    }
  }
}
