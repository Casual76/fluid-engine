package dev.antigravity.fluidengine.sync

import android.content.Context
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.foundation.text.FluidTextDiff
import dev.antigravity.fluidengine.storage.EngineInstallId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Le regole di lavoro della sincronizzazione. I valori di serie vengono dall'Account Pampa (`b/architettura.md` § 5.3). */
data class SyncConfig(
  /** Numero di righe richieste per pagina (da 1 a 500). */
  val pageSize: Int = 200,
  /** Elementi per invio (il relay accetta 1 MB per invio). */
  val pushBatchSize: Int = 100,
  /** Quanti giri di invio in una sincronizzazione, contando quelli dopo un conflitto. */
  val maxPushRounds: Int = 4,
  /** Quanto resta una pietra tombale confermata: 90 giorni, come le lapidi del relay e di Notes (`TOMBSTONE_RETENTION_DAYS`). */
  val tombstoneRetentionMillis: Long = 90L * 24 * 60 * 60 * 1000,
  /** Il tetto di lavoro per fondere un testo lungo; oltre, si chiede la scelta ([FluidTextDiff.DefaultMaxEdits]). */
  val maxMergeEdits: Int = FluidTextDiff.DefaultMaxEdits,
  /**
   * R2 · Quante sincronizzazioni di fila si fermano su una riga che non si apre (la chiave di un'epoca che non c'è
   * ancora, un formato più nuovo, un contenuto rovinato) prima di metterla da parte ([SyncSpaceState.unreadable]) e
   * andare avanti. Tre, a occhio (26/11/2026): il tempo perché una chiave in ritardo arrivi da sola. La riga messa da
   * parte si riprova a ogni sincronizzazione, e si applica quando si apre.
   */
  val unreadableRetries: Int = 3,
) {
  init {
    require(pageSize in 1..500) { "pageSize fra 1 e 500: $pageSize" }
    require(pushBatchSize in 1..1000) { "pushBatchSize fra 1 e 1000: $pushBatchSize" }
    require(maxPushRounds >= 1) { "almeno un giro di invio" }
    require(tombstoneRetentionMillis > 0) { "le pietre tombali restano per un tempo positivo" }
    require(unreadableRetries >= 1) { "almeno un tentativo prima di mettere da parte una riga" }
  }
}

/** Chi fa partire un invio quando c'e' qualcosa da mandare. Con WorkManager: [FluidSyncWork.scheduler]. */
fun interface SyncScheduler {
  fun requestSync()

  /**
   * F10.9 · E-147 · Annulla gli invii in attesa: lo chiama [FluidSync.detach] prima di staccare il registro, cosi' un
   * lavoro gia' in coda non parte col registro di prima. Di serie non fa niente.
   */
  fun cancelSync() {}

  companion object {
    /** Nessuno: l'app chiama [FluidSync.syncAll] quando vuole (le prove, le scene). */
    val None: SyncScheduler = SyncScheduler { }
  }
}

/** Lo stato di tutti gli spazi insieme. */
data class SyncOverview(
  /** Gli elementi con modifiche in attesa, in tutti gli spazi ([SyncSpaceState.pending]). */
  val pending: Int = 0,
  /** I conflitti che aspettano una scelta. */
  val conflicts: Int = 0,
  val syncing: Boolean = false,
  /** L'ultima sincronizzazione riuscita di tutti gli spazi (la piu' vecchia fra le loro), o null. */
  val lastSuccessMillis: Long? = null,
  /** Il primo errore fra gli spazi, o null. */
  val failure: SyncFailure? = null,
  /** Gli spazi la cui ultima sincronizzazione non e' riuscita. */
  val failedSpaces: List<SyncSpaceId> = emptyList(),
  /** Gli spazi aperti. */
  val spaces: Int = 0,
)

/**
 * Le frasi dello stato, nella lingua dell'app. Di serie (F8.53) seguono la lingua del telefono: italiano su un telefono
 * (o un'app) in italiano, inglese in tutti gli altri casi ([of]). `SyncPhrases()` resta l'italiano, [english] l'inglese;
 * un'app che passa le sue frasi vince sempre.
 */
data class SyncPhrases(
  val pendingOffline: (Int) -> String = { n ->
    if (n == 1) "Una modifica in attesa: parte quando torna la rete." else "$n modifiche in attesa: partono quando torna la rete."
  },
  val offline: String = "Sei offline: le modifiche restano qui.",
  val retryLater: String = "Il servizio chiede di aspettare: riprovo da solo.",
  val rejected: String = "La sincronizzazione si è fermata.",
  val unreadable: String = "Un elemento arrivato non si apre: resta com'era.",
  /** Il sigillo di chi chiama non c'e' ancora (la chiave dell'account): le modifiche aspettano sul telefono. */
  val waitingForKey: String = "Le modifiche aspettano la chiave dell'account: restano qui.",
  /** F10.9 · E-145 · Il relay ha detto che lo spazio dell'app sull'account e' pieno ([SyncFailure.QuotaExceeded]). */
  val quotaFull: String = "Lo spazio dell'account per quest'app è pieno: le modifiche restano qui.",
  /** F10.9 · E-147 · Il registro e' staccato dall'account ([FluidSync.detach]): niente parte finche' non si ricollega. */
  val detached: String = "La sincronizzazione è spenta: i dati restano su questo telefono.",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ SyncPhrases() }, { english() })

    /** F8.53 · Le parole di una lingua: `SyncPhrases()` in italiano, [english] in inglese. Di serie [toSyncStatus] usa quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): SyncPhrases = ByLanguage.of(language)

    fun english() = SyncPhrases(
      pendingOffline = { n -> if (n == 1) "One change waiting: it goes out when you're back online." else "$n changes waiting: they go out when you're back online." },
      offline = "You're offline: your changes stay here.",
      retryLater = "The service asked to wait: retrying on its own.",
      rejected = "Sync stopped.",
      unreadable = "Something that arrived can't be opened: it was left as it was.",
      waitingForKey = "Your changes are waiting for the account key: they stay here.",
      quotaFull = "This app's account storage is full: your changes stay here.",
      detached = "Sync is off: your data stays on this phone.",
    )
  }
}

/**
 * Lo stato da mostrare con i componenti che ci sono gia' (`FluidSyncIndicator`, `FluidSyncNotice`, `FluidSyncAction`):
 * - in corso: [SyncState.SYNCING];
 * - senza rete: [SyncState.OFFLINE], con le modifiche in attesa nella frase;
 * - un errore in tutti gli spazi: [SyncState.ERROR]; in alcuni: [SyncState.PARTIAL] con gli spazi in `failedSections`;
 * - altrimenti [SyncState.IDLE], con l'ora dell'ultima riuscita.
 *
 * In ogni caso [SyncStatus.pending] dice quante modifiche aspettano di partire (F8.20): la capsula «Offline · 3 modifiche
 * in attesa» la legge da qui.
 *
 * [label] da' il nome di uno spazio per `failedSections` (di serie il suo identificativo). Di serie (F8.53) le frasi della
 * lingua del processo ([FluidLanguage.current]).
 */
fun SyncOverview.toSyncStatus(
  phrases: SyncPhrases = SyncPhrases.of(FluidLanguage.current),
  label: (SyncSpaceId) -> String = { it.value },
): SyncStatus {
  if (syncing) return SyncStatus(state = SyncState.SYNCING, lastSuccessfulSyncEpochMillis = lastSuccessMillis, pending = pending)
  val failure = failure
    ?: return SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = lastSuccessMillis, pending = pending)
  val message = when (failure) {
    SyncFailure.Offline -> if (pending > 0) phrases.pendingOffline(pending) else phrases.offline
    is SyncFailure.RetryLater -> phrases.retryLater
    is SyncFailure.Rejected -> when (failure.code) {
      "unreadable" -> phrases.unreadable
      "seal" -> phrases.waitingForKey
      SyncFailure.QuotaExceeded -> phrases.quotaFull
      SyncFailure.Detached -> phrases.detached
      else -> phrases.rejected
    }
  }
  val state = when {
    failure == SyncFailure.Offline -> SyncState.OFFLINE
    failedSpaces.size in 1 until spaces -> SyncState.PARTIAL
    else -> SyncState.ERROR
  }
  return SyncStatus(
    state = state,
    lastSuccessfulSyncEpochMillis = lastSuccessMillis,
    message = message,
    failedSections = if (state == SyncState.PARTIAL) failedSpaces.map(label) else emptyList(),
    pending = pending,
  )
}

/**
 * F10.9 · E-147 · A quale account e' legato il registro ([FluidSync.accountLink]):
 * - [attached] l'account collegato adesso, o `null`;
 * - [last] l'ultimo account collegato, che resta anche dopo [FluidSync.detach]: rientrando con lo stesso si unisce senza
 *   chiedere, con un altro si chiede (Q-39);
 * - [detached] vero dopo [FluidSync.detach] e finche' non si ricollega: la sincronizzazione non parte. Un registro mai
 *   collegato (un'app di prima della F10.9) ha tutto `null` e falso, e sincronizza come prima.
 */
data class SyncAccountLink(val attached: String?, val last: String?, val detached: Boolean)

/** Cosa ha fatto [FluidSync.syncAll]: un resoconto per spazio. */
class SyncReport(val spaces: List<SyncSpaceReport>) {
  /** Il primo errore, o null. */
  val failure: SyncFailure? get() = spaces.firstNotNullOfOrNull { it.failure }

  /** Vero per rete assente, relay occupato o una riga illeggibile che deve ancora raggiungere la soglia dei tentativi. */
  val shouldRetry: Boolean
    get() = spaces.any {
      when (val failure = it.failure) {
        SyncFailure.Offline, is SyncFailure.RetryLater -> true
        is SyncFailure.Rejected -> failure.code == "unreadable"
        null -> false
      }
    }

  override fun toString(): String = "SyncReport($spaces)"
}

/**
 * Il motore della sincronizzazione di un dispositivo: apre gli spazi ([space]), li sincronizza ([syncAll]) e ne riassume lo
 * stato ([overview], [status]).
 *
 * Si crea una volta per processo (di solito nell'`Application`, che implementa [FluidSyncHost] per il lavoro in
 * sottofondo):
 * ```
 * val account = PampaAppSync.of(context)    // F10.9 · engine-account-sync: il relay e il sigillo dell'Account Pampa
 * val sync = FluidSync.open(context, relay = account.syncRelay(), sealer = account.syncSealer())
 * account.bind(sync)
 * val notes = sync.space(SyncSpaceId("notes"))
 * notes.edit(id) { text("title", "Spesa"); longText("body", "latte\npane\n") }
 * ```
 *
 * @param store il registro ([SqliteSyncStore] su disco, [InMemorySyncStore] per le prove).
 * @param relay la destinazione ([SyncRelay]).
 * @param sealer il sigillo di chi chiama ([SyncSealer]): l'engine non vede chiavi.
 * @param node il nome del dispositivo per l'orologio logico, unico per installazione ([EngineInstallId]).
 * @param dispatcher dove gira tutto il lavoro: mai il thread principale.
 */
class FluidSync internal constructor(
  internal val store: SyncStore,
  private val relay: SyncRelay,
  internal val sealer: SyncSealer,
  private val nodeProvider: () -> String,
  private val wall: () -> Long,
  internal val dispatcher: CoroutineDispatcher,
  val config: SyncConfig,
  private val scheduler: SyncScheduler,
) {
  constructor(
    store: SyncStore,
    relay: SyncRelay,
    sealer: SyncSealer,
    node: String,
    wall: () -> Long = System::currentTimeMillis,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    config: SyncConfig = SyncConfig(),
    scheduler: SyncScheduler = SyncScheduler.None,
  ) : this(store, relay, sealer, { node }, wall, dispatcher, config, scheduler)

  /**
   * L'orologio logico del dispositivo. Nasce alla prima scrittura o lettura, e alla prima apertura di uno spazio riprende
   * l'ultimo stamp salvato nel registro: monotono anche fra un avvio e l'altro. Il nodo si legge solo allora, fuori dal
   * thread principale.
   */
  val clock: SyncClock by lazy { SyncClock(node = nodeProvider(), wall = wall) }

  @Volatile
  private var clockRestored = false

  /** Riprende l'ultimo stamp salvato. Si chiama dentro il dispatcher, alla prima apertura di uno spazio. */
  internal fun restoreClock() {
    if (clockRestored) return
    synchronized(this) {
      if (clockRestored) return
      val (hlc, read) = store.transaction { SyncStoreCodec.decodeHlc(meta("", SyncSpace.MetaClock)) to readLink() }
      hlc?.let(clock::observe)
      link = read
      clockRestored = true
    }
  }

  private val spaces = ConcurrentHashMap<SyncSpaceId, SyncSpace>()
  private val _overview = MutableStateFlow(SyncOverview())

  /** Lo stato di tutti gli spazi aperti. */
  val overview: StateFlow<SyncOverview> = _overview.asStateFlow()

  private val _status = MutableStateFlow(SyncStatus())

  /** Lo stato nella forma dei componenti dell'engine ([toSyncStatus] con le frasi italiane). */
  val status: StateFlow<SyncStatus> = _status.asStateFlow()

  /** Il nome di questo dispositivo nell'orologio logico: e' il [SyncVersion.node] delle sue revisioni. */
  val node: String get() = clock.node

  /** Lo spazio [id], aperto la prima volta che si chiede. */
  fun space(id: SyncSpaceId): SyncSpace = spaces.getOrPut(id) { SyncSpace(id, this) }

  /** Gli spazi aperti. */
  val openSpaces: List<SyncSpace> get() = spaces.values.sortedBy { it.id.value }

  /**
   * Sincronizza ogni spazio aperto e ogni spazio che ha qualcosa nel registro (dopo un avvio a freddo, il lavoro in
   * sottofondo non sa quali spazi l'app aprira'). Uno spazio che fallisce non ferma gli altri.
   */
  suspend fun syncAll(): SyncReport {
    val known = kotlinx.coroutines.withContext(dispatcher) {
      restoreClock()
      store.transaction { spaces() }
    }
    known.forEach { space(SyncSpaceId(it)) }
    return SyncReport(openSpaces.map { it.sync() })
  }

  // --- F10.9 · E-147 · Il registro e l'account ------------------------------------------------------------------

  /** L'ultimo legame letto dal registro (in [restoreClock]); `null` finche' non si legge. */
  @Volatile
  private var link: SyncAccountLink? = null

  /** Vero se il registro e' staccato dall'account ([detach]): la sincronizzazione non parte. */
  internal fun isDetached(): Boolean = link?.detached == true

  private fun SyncStoreTransaction.readLink(): SyncAccountLink {
    val attached = meta("", MetaAccount)?.toString(Charsets.UTF_8)
    val last = meta("", MetaAccountLast)?.toString(Charsets.UTF_8)?.takeIf { it.isNotEmpty() }
    return SyncAccountLink(attached?.takeIf { it.isNotEmpty() }, last, detached = attached != null && attached.isEmpty())
  }

  /** F10.9 · E-147 · A quale account e' legato il registro adesso ([SyncAccountLink]). */
  suspend fun accountLink(): SyncAccountLink = link ?: kotlinx.coroutines.withContext(dispatcher) {
    restoreClock()
    store.transaction { readLink() }.also { link = it }
  }

  /**
   * F10.9 · R-14 · Il legame com'e' in memoria, senza toccare il registro: `null` solo prima della prima lettura
   * ([accountLink], o la prima apertura di uno spazio). Cambia con [attach] e [detach]. Per chi lo guarda a ogni riga
   * (il sigillo dell'account).
   */
  val accountLinkNow: SyncAccountLink? get() = link

  /**
   * F10.9 · Q-39 · R-02 · Quanti elementi di ogni spazio esistono **solo su questo telefono**: vivi e mai arrivati a un
   * relay (nati qui, anche da staccato, o rimasti in coda), oppure cambiati qui senza che il cambio sia partito. Sono
   * quelli che `attach(account, merge = false)` («Non unire») toglie per sempre: la domanda li dice prima, col numero
   * («3 preferiti non sono salvati in nessun account e andranno persi»). Solo gli spazi con almeno uno. Non cambia niente.
   */
  suspend fun localOnlyCounts(): Map<SyncSpaceId, Int> = kotlinx.coroutines.withContext(dispatcher) {
    restoreClock()
    store.transaction {
      allSpaces().mapNotNull { space ->
        val n = records(space).count { !it.local.isDeleted && (it.dirty || it.baseVersion == 0L) }
        if (n > 0) SyncSpaceId(space) to n else null
      }.toMap()
    }
  }

  /**
   * F10.9 · E-147 · Q-38 · Svuota lo spazio [id] **sul telefono**: elementi, coda, invio in volo, cursore e righe messe
   * da parte, in una transazione. Gli altri spazi non cambiano, e il relay nemmeno. Si puo' rifare; funziona con lo
   * spazio aperto (aspetta la sua sincronizzazione in corso e poi lo rilegge vuoto). Col registro ancora collegato, la
   * prossima sincronizzazione rilegge le righe del relay da capo: per l'uscita da remoto si usa `detach(clearing = …)`.
   */
  suspend fun clearSpace(id: SyncSpaceId) {
    exclusive { clearSpaceIn(id.value) }
  }

  /**
   * F10.9 · E-147 · Stacca il registro dall'account (uscita da remoto, uscita volontaria, cambio d'account), in una
   * transazione:
   * - **i dati locali restano**, con quello che si sa di loro: cosa era gia' sul relay e cosa no ([localOnlyCounts]);
   *   anche le modifiche e le cancellazioni ancora in coda restano, e partono quando si ricollega lo stesso account
   *   (R-04); le lapidi gia' confermate se ne vanno;
   * - se ne vanno gli invii in volo, i cursori e le righe messe da parte di **tutti** gli spazi, anche di quelli con il
   *   solo cursore;
   * - gli spazi in [clearing] si svuotano del tutto, come [clearSpace] (Q-38: l'elenco dei server dopo un'uscita da
   *   remoto);
   * - l'invio in attesa si annulla ([SyncScheduler.cancelSync]) e, finche' non si ricollega ([attach]), la
   *   sincronizzazione non chiama il relay: risponde [SyncFailure.Detached]. Si scrive ancora, in locale.
   *
   * **Non aspetta le sincronizzazioni in corso** (R-01): segna subito il registro come staccato, le annulla (finiscono
   * con [SyncFailure.Detached]) e poi fa il suo lavoro. Cosi' si puo' chiamare da un gestore di `PampaAccount.onWiped`
   * anche mentre una sincronizzazione aspetta un token dallo Store. L'ultimo account resta in [SyncAccountLink.last]. Si
   * puo' rifare, e funziona con gli spazi aperti.
   */
  suspend fun detach(clearing: Set<SyncSpaceId> = emptySet()) {
    checkOutsideSyncWork("detach")
    scheduler.cancelSync()
    kotlinx.coroutines.withContext(dispatcher) {
      restoreClock()
      // Prima il segno, su disco e in memoria: una sincronizzazione che parte da qui in avanti lo trova e non chiama il
      // relay; quelle gia' partite si annullano.
      link = store.transaction {
        putMeta("", MetaAccount, ByteArray(0))
        readLink()
      }
      openSpaces.forEach { it.cancelRunningSync() }
    }
    val wipe = clearing.mapTo(HashSet()) { it.value }
    exclusive {
      for (space in allSpaces()) if (space in wipe) clearSpaceIn(space) else detachSpace(space)
      putMeta("", MetaAccount, ByteArray(0))
    }
  }

  /**
   * F10.9 · E-147 · Q-39 · Collega il registro ad [account], in una transazione:
   * - [merge] vero unisce i dati di questo telefono con quelli del relay di [account]: ogni elemento vivo torna «da
   *   mandare» (e ogni cancellazione rimasta in coda), e la prima sincronizzazione rilegge tutto da capo e fonde, senza
   *   doppioni (gli elementi hanno gli stessi identificativi). Rientrando con lo stesso account di prima e' l'unione
   *   normale (Q-38).
   * - [merge] falso («Non unire») toglie prima **tutti** i dati di questo telefono da tutti gli spazi, anche quelli che non
   *   sono in nessun account: si riparte da quelli del relay. Decisione di Alessio (13/12/2026): «Si tolgono, con
   *   l'avviso». La domanda li conta prima con [localOnlyCounts].
   *
   * Collegato a un altro account, prima stacca ([detach]). Gia' collegato ad [account] con [merge] vero non fa niente.
   * Il primo collegamento di un registro mai collegato (un'app che sincronizzava gia' prima della F10.9) con [merge] vero
   * lo prende com'e': si suppone che fosse gia' di [account]. Dopo chiede una sincronizzazione.
   */
  suspend fun attach(account: String, merge: Boolean) {
    require(account.isNotBlank()) { "account vuoto" }
    exclusive {
      val now = readLink()
      if (now.attached == account && merge) return@exclusive
      val spaces = allSpaces()
      if (now.attached != null && now.attached != account) spaces.forEach { detachSpace(it) }
      when {
        !merge -> spaces.forEach { clearSpaceIn(it) }
        now.attached != account && (now.detached || now.attached != null) -> spaces.forEach { prepareMerge(it) }
      }
      putMeta("", MetaAccount, account.toByteArray(Charsets.UTF_8))
      putMeta("", MetaAccountLast, account.toByteArray(Charsets.UTF_8))
    }
    scheduler.requestSync()
  }

  private fun SyncStoreTransaction.clearSpaceIn(space: String) {
    clearRecords(space)
    for (key in SpaceMetaKeys) putMeta(space, key, null)
  }

  /** Staccato: via le lapidi confermate e cio' che lega al relay; il resto (basi, versioni, coda) resta com'e'. */
  private fun SyncStoreTransaction.detachSpace(space: String) {
    for (rec in records(space)) if (rec.local.isDeleted && !rec.dirty) removeRecord(space, rec.recordId)
    for (key in LinkMetaKeys) putMeta(space, key, null)
  }

  /**
   * L'unione con un account: ogni elemento vivo e ogni cancellazione in coda tornano «mai mandati» e da mandare, con le
   * loro voci (gli stamp sono quelli di prima: niente di nuovo). La prima lettura, completa, li fonde con le righe del
   * relay: una cancellazione in coda trova la riga viva e parte con la sua versione (R-03, R-04).
   */
  private fun SyncStoreTransaction.prepareMerge(space: String) {
    clearJournal(space)
    var seq = (SyncStoreCodec.decodeLong(meta(space, SyncSpace.MetaSeq)) ?: 0L) + 1
    for (rec in records(space)) {
      val deleted = rec.local.deleted
      when {
        deleted != null && !rec.dirty -> removeRecord(space, rec.recordId)
        deleted != null -> {
          appendJournal(space, SyncJournalEntry(seq++, rec.recordId, deleted, SyncChange.Delete))
          putRecord(space, rec.copy(base = null, baseVersion = 0, dirty = true))
        }
        else -> {
          for ((name, field) in rec.local.fields) {
            appendJournal(space, SyncJournalEntry(seq++, rec.recordId, field.stamp, SyncChange.Write(name, field.value)))
          }
          putRecord(space, rec.copy(base = null, baseVersion = 0, dirty = true))
        }
      }
    }
    putMeta(space, SyncSpace.MetaSeq, SyncStoreCodec.encodeLong(seq - 1))
  }

  /** F10.9 · R-01 · Contrassegno della coroutine di lavoro di [SyncSpace.sync] di questo motore. */
  internal class InSyncWork(val engine: FluidSync) : kotlin.coroutines.AbstractCoroutineContextElement(Key) {
    companion object Key : kotlin.coroutines.CoroutineContext.Key<InSyncWork>
  }

  private suspend fun checkOutsideSyncWork(operation: String) {
    check(kotlinx.coroutines.currentCoroutineContext()[InSyncWork]?.engine !== this) {
      "$operation() non si può chiamare dalla stessa coroutine della sincronizzazione"
    }
  }

  /**
   * Un cambio del registro con tutti gli spazi fermi: aspetta le loro sincronizzazioni e scritture, fa [block] in una
   * transazione, e rilegge gli spazi aperti.
   */
  private suspend fun <T> exclusive(block: SyncStoreTransaction.() -> T): T {
    checkOutsideSyncWork("exclusive")
    return kotlinx.coroutines.withContext(dispatcher) {
      restoreClock()
      store.transaction { allSpaces() }.forEach { space(SyncSpaceId(it)) }
      val locked = openSpaces
      holding(locked, 0) {
        val out = store.transaction(block)
        link = store.transaction { readLink() }
        locked.forEach { it.reloadLocked() }
        out
      }.also {
        // Uno spazio aperto a meta' strada (non era fra quelli fermati) si rilegge adesso.
        openSpaces.filter { it !in locked }.forEach { it.reload() }
      }
    }
  }

  private suspend fun <T> holding(spaces: List<SyncSpace>, index: Int, block: () -> T): T =
    if (index == spaces.size) block() else spaces[index].holding { holding(spaces, index + 1, block) }

  internal fun requestSync() = scheduler.requestSync()

  internal suspend fun callPull(space: SyncSpaceId, since: Long, limit: Int, full: Boolean): SyncPullResult {
    val before = clock.wallMillis() - clock.offsetMillis
    val result = if (full && since > 0 && relay is SyncSnapshotRelay) {
      relay.pullSnapshot(space, since, limit)
    } else {
      relay.pull(space, since, limit)
    }
    adjustClock(before, result.serverTimeMillis)
    return result
  }

  internal suspend fun callPush(space: SyncSpaceId, batch: SyncPushBatch): SyncPushResult {
    val before = clock.wallMillis() - clock.offsetMillis
    val result = relay.push(space, batch)
    adjustClock(before, result.serverTimeMillis)
    return result
  }

  /** L'ora del relay a meta' della chiamata contro l'orologio del telefono: la correzione dell'orologio logico. */
  private fun adjustClock(beforeRaw: Long, serverTime: Long) {
    if (serverTime <= 0) return
    val afterRaw = clock.wallMillis() - clock.offsetMillis
    clock.offsetMillis = serverTime - (beforeRaw + afterRaw) / 2
  }

  @Synchronized
  internal fun onSpaceChanged() {
    val states = spaces.values.map { it.id to it.state.value }.filter { !it.second.loading }
    val failed = states.filter { it.second.failure != null }.map { it.first }.sortedBy { it.value }
    val overview = SyncOverview(
      pending = states.sumOf { it.second.pending },
      conflicts = states.sumOf { it.second.conflicts.size },
      syncing = states.any { it.second.syncing },
      lastSuccessMillis = states.mapNotNull { it.second.lastSuccessMillis }.minOrNull()
        ?.takeIf { states.all { s -> s.second.lastSuccessMillis != null } },
      failure = states.firstNotNullOfOrNull { it.second.failure },
      failedSpaces = failed,
      spaces = states.size,
    )
    _overview.value = overview
    _status.value = overview.toSyncStatus()
  }

  companion object {
    /** F10.9 · E-147 · L'account collegato (vuoto: staccato) e l'ultimo collegato, nello spazio riservato. */
    private const val MetaAccount = "account"
    private const val MetaAccountLast = "account-last"

    /** I dati dell'engine di uno spazio che legano al relay: cursore, invio in volo, righe da parte, ultima riuscita. */
    private val LinkMetaKeys = listOf(SyncSpace.MetaCursor, SyncSpace.MetaInflight, SyncSpace.MetaUnreadable, SyncSpace.MetaLastSuccess)

    /** Tutti quelli di uno spazio tranne il contatore delle voci, che resta monotono. */
    private val SpaceMetaKeys = LinkMetaKeys

    /**
     * Il motore per un'app: il registro su disco in `noBackupFilesDir` ([SqliteSyncStore], fuori dal backup automatico:
     * un registro copiato su un telefono nuovo si crederebbe un altro dispositivo), il nodo dell'installazione
     * ([EngineInstallId]) e l'invio con WorkManager ([FluidSyncWork]).
     */
    fun open(
      context: Context,
      relay: SyncRelay,
      sealer: SyncSealer,
      config: SyncConfig = SyncConfig(),
    ): FluidSync {
      val app = context.applicationContext
      return FluidSync(
        store = SqliteSyncStore(app),
        relay = relay,
        sealer = sealer,
        nodeProvider = { EngineInstallId.get(app) },
        wall = System::currentTimeMillis,
        dispatcher = Dispatchers.IO,
        config = config,
        scheduler = FluidSyncWork.scheduler(app),
      )
    }
  }
}
