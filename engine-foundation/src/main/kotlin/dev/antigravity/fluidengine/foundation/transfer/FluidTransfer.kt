package dev.antigravity.fluidengine.foundation.transfer

import dev.antigravity.fluidengine.foundation.FluidConditionReason

// F8.20 · Centro trasferimenti (`centro-trasferimenti`): il modello che la coda (`engine-transfer`) produce e che la
// pagina «Trasferimenti» e la pillola (`engine-ui`) disegnano. Sta qui, in foundation, per la stessa ragione di
// `SyncStatus`: l'interfaccia non deve tirarsi dentro il modulo che parla di rete e di WorkManager, e un'app che fa i
// trasferimenti a modo suo puo' usare la stessa pagina.

/**
 * Il verso di un trasferimento, o l'operazione sui file che la riga mostra. Non e' un `enum` (regola 3.11): un verso
 * nuovo non rompe i `when` delle app.
 *
 * - [Download], [Upload]: dalla rete e verso la rete (F8.20; la coda di `engine-transfer` fa solo questi);
 * - [Copy], [Move], [Compress], [Extract] (F8.33, E-12 di Pampa Archive): le operazioni lunghe sui file che un'app fa con
 *   una coda sua e mostra nella stessa pagina «Trasferimenti», con la loro icona e le loro parole. Non usano la rete
 *   ([network] falso): per loro l'attesa del Wi-Fi non c'entra, ma la pausa, l'annullamento e l'errore leggibile si.
 * - [Trash], [Restore], [EmptyTrash], [Protect], [Publish], [Trim] (F8.36, E-14 di Pampa Archive): le altre operazioni di
 *   un gestore di file, con la loro icona e le loro parole come le quattro di prima.
 * - **Un'operazione dell'app** (F8.36): [custom] con un nome stabile scelto dall'app («archivio.distruggi»). Si salva col
 *   suo [name] e si rilegge con [named], anche dopo che il processo è stato ucciso: due versi con lo stesso nome sono lo
 *   stesso verso, mai un indice o una posizione in una lista. L'icona e le parole le dichiara l'app nella pagina
 *   (`FluidTransferOperation` di engine-ui) e, per la notifica, nelle parole di `engine-transfer`.
 */
class FluidTransferDirection private constructor(val name: String) {
  /** Passa dalla rete: lo scaricamento e il caricamento. */
  val network: Boolean get() = this == Download || this == Upload

  override fun equals(other: Any?): Boolean = other is FluidTransferDirection && other.name == name
  override fun hashCode(): Int = name.hashCode()
  override fun toString(): String = "FluidTransferDirection($name)"

  companion object {
    val Download: FluidTransferDirection = FluidTransferDirection("download")
    val Upload: FluidTransferDirection = FluidTransferDirection("upload")

    /** Una copia di file o cartelle (F8.33): l'originale resta. */
    val Copy: FluidTransferDirection = FluidTransferDirection("copy")

    /** Uno spostamento (F8.33): alla fine l'originale non c'e' piu'. */
    val Move: FluidTransferDirection = FluidTransferDirection("move")

    /** La creazione di un archivio (F8.33): file e cartelle in uno ZIP, un 7z… */
    val Compress: FluidTransferDirection = FluidTransferDirection("compress")

    /** L'estrazione di un archivio, tutto o alcune voci (F8.33). */
    val Extract: FluidTransferDirection = FluidTransferDirection("extract")

    /** F8.36 · Un'eliminazione che mette nel cestino: si può ancora ripristinare. */
    val Trash: FluidTransferDirection = FluidTransferDirection("trash")

    /** F8.36 · Un ripristino dal cestino, al posto di prima. */
    val Restore: FluidTransferDirection = FluidTransferDirection("restore")

    /** F8.36 · Lo svuotamento del cestino: quello che c'era non si ripristina più. */
    val EmptyTrash: FluidTransferDirection = FluidTransferDirection("empty-trash")

    /** F8.36 · La protezione: file e cartelle che entrano in un posto chiuso (una cartella sicura, una cassaforte). */
    val Protect: FluidTransferDirection = FluidTransferDirection("protect")

    /** F8.36 · La pubblicazione: una copia che diventa visibile in un altro posto (un NAS, una cartella condivisa). */
    val Publish: FluidTransferDirection = FluidTransferDirection("publish")

    /** F8.36 · Il taglio di un audio o di un video: un pezzo diventa un file. */
    val Trim: FluidTransferDirection = FluidTransferDirection("trim")

    /** Tutti i versi di serie (le operazioni dell'app non ci sono: le conosce solo lei). */
    val all: List<FluidTransferDirection> by lazy {
      listOf(Download, Upload, Copy, Move, Compress, Extract, Trash, Restore, EmptyTrash, Protect, Publish, Trim)
    }

    /**
     * F8.36 · Un'operazione dell'app, col nome stabile [name]: minuscole, cifre, `-` e `_`, con **almeno un punto**
     * («archivio.distruggi», «dev.pampa.archive.shred»), lungo da 3 a 64 caratteri. Il punto la tiene separata dai versi
     * di serie, che non ne hanno: un verso nuovo dell'engine non prende mai il nome di un'operazione dell'app. Il nome è
     * l'identità: si salva così com'è e [named] lo rilegge uguale, anche a processo nuovo.
     *
     * @throws IllegalArgumentException se il nome non ha quella forma.
     */
    fun custom(name: String): FluidTransferDirection {
      require(appName(name)) {
        "Il nome di un'operazione dell'app vuole minuscole, cifre, '-', '_' e almeno un punto (archivio.distruggi): «$name»"
      }
      return FluidTransferDirection(name)
    }

    /**
     * Il verso col nome [name] (quello salvato): uno di serie, o dalla F8.36 l'operazione dell'app con quel nome
     * ([custom]); un nome che non è né l'uno né l'altro torna [Download], come prima.
     */
    fun named(name: String): FluidTransferDirection =
      all.firstOrNull { it.name == name } ?: if (appName(name)) FluidTransferDirection(name) else Download

    private fun appName(name: String): Boolean =
      name.length in 3..64 && '.' in name && name.first() != '.' && name.last() != '.' && !name.contains("..") &&
        name.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' || it == '_' }
  }
}

/**
 * Dove sta un trasferimento. Non e' un `enum` (regola 3.11): uno stato nuovo non rompe i `when` delle app.
 *
 * - [Queued]: in coda, partira' appena tocca a lui;
 * - [Running]: sta trasferendo;
 * - [Waiting]: aspetta le condizioni (il Wi-Fi, la carica, la rete): il perche' e' in [FluidTransferItem.waitingFor];
 * - [Paused]: l'ha fermato l'utente, riprende da dov'era;
 * - [Failed]: non e' riuscito, il motivo e' in [FluidTransferItem.failure]; si riprova;
 * - [Completed], [Cancelled]: finito;
 * - [Conflict], [Review] (F8.36): **chiedono la persona**, e fino a lei restano li' ([attention]). Il dettaglio («C'è già
 *   «Foto.jpg» nella cartella») e' la frase di [FluidTransferItem.failure]; la scelta o il controllo li fa il foglio
 *   dell'app, che la pagina apre col tocco o col tasto della riga.
 */
class FluidTransferState private constructor(val name: String) {
  /** In coda, in corso o in attesa: non e' fermo per scelta e non e' finito. */
  val active: Boolean get() = this == Queued || this == Running || this == Waiting

  /** Finito: riuscito o annullato. */
  val finished: Boolean get() = this == Completed || this == Cancelled

  /** F8.36 · Aspetta la persona: un conflitto da scegliere o un esito da controllare. Non e' attivo e non e' finito. */
  val attention: Boolean get() = this == Conflict || this == Review

  override fun equals(other: Any?): Boolean = other is FluidTransferState && other.name == name
  override fun hashCode(): Int = name.hashCode()
  override fun toString(): String = "FluidTransferState($name)"

  companion object {
    val Queued: FluidTransferState = FluidTransferState("queued")
    val Running: FluidTransferState = FluidTransferState("running")
    val Waiting: FluidTransferState = FluidTransferState("waiting")
    val Paused: FluidTransferState = FluidTransferState("paused")
    val Failed: FluidTransferState = FluidTransferState("failed")
    val Completed: FluidTransferState = FluidTransferState("completed")
    val Cancelled: FluidTransferState = FluidTransferState("cancelled")

    /**
     * F8.36 · Fermo a meta' su un conflitto: nella destinazione c'e' gia' un elemento con quel nome, o l'originale e'
     * cambiato, e l'operazione non decide da sola (sostituire, tenere tutti e due, saltare). Riparte dopo la scelta.
     */
    val Conflict: FluidTransferState = FluidTransferState("conflict")

    /**
     * F8.36 · Finito, ma l'esito non e' certo e va controllato: la destinazione non ha confermato la scrittura (un NAS
     * caduto a meta'), o una verifica non torna. Non si toglie con «Togli i completati».
     */
    val Review: FluidTransferState = FluidTransferState("review")

    /** Tutti gli stati. */
    val all: List<FluidTransferState> by lazy {
      listOf(Queued, Running, Waiting, Paused, Failed, Completed, Cancelled, Conflict, Review)
    }

    /** Lo stato col nome [name] (quello salvato), di serie [Queued]. */
    fun named(name: String): FluidTransferState = all.firstOrNull { it.name == name } ?: Queued
  }
}

/**
 * Perche' un trasferimento non e' riuscito. [retryable] dice se ha senso riprovare da soli (la rete caduta, un server
 * occupato) o se serve qualcuno (il file non c'e' piu', l'accesso e' negato, il disco e' pieno). Il tasto «Riprova»
 * c'e' sempre.
 *
 * Non e' un `enum` (regola 3.11): [kind] e' il genere, [code] il codice HTTP quando c'e', [message] il testo tecnico.
 *
 * **La frase per la persona** (F8.33): [phrase], se c'e', e' gia' scritta nella lingua dell'app e la pagina la mostra
 * cosi' com'e' al posto della frase di serie del genere. Serve quando chi fa l'operazione sa dire meglio cosa e' successo
 * («Questo archivio RAR protetto non si apre qui», dalle parole del visore degli archivi). [message] resta il testo
 * tecnico, per i registri, e non si mostra mai.
 */
class FluidTransferFailure private constructor(
  val kind: String,
  val retryable: Boolean,
  val code: Int? = null,
  val message: String? = null,
  val phrase: String? = null,
) {
  override fun equals(other: Any?): Boolean =
    other is FluidTransferFailure && other.kind == kind && other.code == code && other.message == message && other.phrase == phrase
  override fun hashCode(): Int = ((kind.hashCode() * 31 + (code ?: 0)) * 31 + (message?.hashCode() ?: 0)) * 31 + (phrase?.hashCode() ?: 0)
  override fun toString(): String = "FluidTransferFailure($kind${code?.let { ", $it" } ?: ""}${message?.let { ", $it" } ?: ""})"

  /** Lo stesso genere con un altro testo tecnico. */
  fun withMessage(message: String?): FluidTransferFailure = FluidTransferFailure(kind, retryable, code, message, phrase)

  /** Lo stesso genere con la frase per la persona [phrase] (F8.33), che la pagina mostra al posto di quella di serie. */
  fun withPhrase(phrase: String?): FluidTransferFailure = FluidTransferFailure(kind, retryable, code, message, phrase)

  companion object {
    /** La connessione si e' interrotta o non si e' aperta. */
    fun network(message: String? = null): FluidTransferFailure = FluidTransferFailure(Network, true, null, message)

    /** Il server ha risposto con un errore suo ([code]): 5xx e 429 si riprovano da soli, gli altri no. */
    fun server(code: Int, message: String? = null): FluidTransferFailure =
      FluidTransferFailure(Server, code >= 500 || code == 429 || code == 408, code, message)

    /** Il file non c'e' (404, 410). */
    fun notFound(code: Int = 404): FluidTransferFailure = FluidTransferFailure(NotFound, false, code, null)

    /** L'accesso e' negato (401, 403): servono credenziali nuove. */
    fun unauthorized(code: Int = 401): FluidTransferFailure = FluidTransferFailure(Unauthorized, false, code, null)

    /** Non c'e' spazio, o il file non si scrive o non si legge. */
    fun storage(message: String? = null): FluidTransferFailure = FluidTransferFailure(Storage, false, null, message)

    /** Il file arrivato non e' quello atteso (dimensione o impronta diverse). */
    fun integrity(message: String? = null): FluidTransferFailure = FluidTransferFailure(Integrity, true, null, message)

    /** Altro. */
    fun unknown(message: String? = null): FluidTransferFailure = FluidTransferFailure(Unknown, true, null, message)

    /** F8.33 · Serve una password, o quella data non e' giusta: si riprova dopo averla chiesta di nuovo. */
    fun password(phrase: String? = null, message: String? = null): FluidTransferFailure =
      FluidTransferFailure(Password, false, null, message, phrase)

    /** F8.33 · Nella destinazione c'e' gia' un elemento con quel nome, e l'operazione non lo sostituisce. */
    fun conflict(phrase: String? = null, message: String? = null): FluidTransferFailure =
      FluidTransferFailure(Conflict, false, null, message, phrase)

    /** F8.33 · Il file c'e', ma qui non si sa trattare (un archivio protetto con una cifratura che non si apre qui). */
    fun unsupported(phrase: String? = null, message: String? = null): FluidTransferFailure =
      FluidTransferFailure(Unsupported, false, null, message, phrase)

    /** F8.33 · Il file e' danneggiato o incompleto. */
    fun damaged(phrase: String? = null, message: String? = null): FluidTransferFailure =
      FluidTransferFailure(Damaged, false, null, message, phrase)

    /** F8.33 · Il file e' cambiato da quando l'operazione e' cominciata (una ripresa che trova un altro file). */
    fun changed(phrase: String? = null, message: String? = null): FluidTransferFailure =
      FluidTransferFailure(Changed, false, null, message, phrase)

    /** F8.33 · Supera un limite di sicurezza (un archivio che si gonfia troppo, troppe voci). */
    fun limit(phrase: String? = null, message: String? = null): FluidTransferFailure =
      FluidTransferFailure(Limit, false, null, message, phrase)

    /** Rilegge un motivo salvato; [phrase] la frase per la persona, se era stata salvata. */
    fun restore(kind: String, retryable: Boolean, code: Int?, message: String?, phrase: String? = null): FluidTransferFailure =
      FluidTransferFailure(kind, retryable, code, message, phrase)

    const val Network: String = "network"
    const val Server: String = "server"
    const val NotFound: String = "not-found"
    const val Unauthorized: String = "unauthorized"
    const val Storage: String = "storage"
    const val Integrity: String = "integrity"
    const val Unknown: String = "unknown"
    const val Password: String = "password"
    const val Conflict: String = "conflict"
    const val Unsupported: String = "unsupported"
    const val Damaged: String = "damaged"
    const val Changed: String = "changed"
    const val Limit: String = "limit"
  }
}

/**
 * Un trasferimento come si mostra: la riga della pagina «Trasferimenti», la pillola, la notifica.
 *
 * @param id l'identita', stabile per tutta la vita del trasferimento.
 * @param title il nome («Pampa Notes 2.4.apk»).
 * @param subtitle una riga dell'app, facoltativa («Aggiornamento di Pampa Notes»).
 * @param bytesTotal il peso, o -1 se il server non lo dice.
 * @param bytesPerSecond la velocita' media recente, o 0 se non si sa ancora.
 * @param remainingMillis il tempo che manca, o null se non si sa (peso ignoto, velocita' non ancora stabile).
 * @param waitingFor perche' aspetta (in [FluidTransferState.Waiting]): il primo e' il principale.
 * @param canForce «Fallo comunque» lo farebbe partire (aspetta solo per motivi che si possono forzare).
 * @param resumable il server riprende da dove si era fermato (accetta `Range`); falso dopo un server che ha ricominciato
 *   da capo.
 * @param attempts i tentativi fatti dopo un errore.
 * @param wifiOnly, chargingOnly i vincoli scelti per questo trasferimento.
 * @param filesDone, filesTotal per un'operazione su piu' file (F8.33: una copia, un'estrazione) quanti sono fatti e
 *   quanti in tutto; [filesTotal] -1 se non si conta per file. La riga dice «3 di 12 file» prima dei byte.
 * @param canPause la pausa ha senso (F8.33): falso per un'operazione che non si ferma a meta' (uno spostamento nello
 *   stesso disco, che e' un cambio di nome). Senza, la riga non offre «Pausa».
 * @param canCancel si puo' annullare (F8.33): falso per un'operazione che, cominciata, va finita.
 * @param waitingPhrase la frase d'attesa dell'app (F8.36), gia' nella sua lingua: «Non sei a casa», «Chiavetta
 *   scollegata», «Serve la password». In [FluidTransferState.Waiting] la pagina, la pillola e la notifica la dicono al
 *   posto di quella di serie del primo motivo di [waitingFor] (che resta accanto, se c'e'), e TalkBack la legge. Serve
 *   quando l'app aspetta qualcosa che le condizioni del telefono non conoscono.
 * @param phase R37 · E-113 · il passo di un lavoro in piu' fasi, gia' nella lingua dell'app («Passo 2 di 3», «Conversione»).
 *   La pagina «Trasferimenti» lo scrive **separato** dal sottotitolo, accanto a lui, e TalkBack lo legge; non e' mai dentro
 *   [subtitle]. Null (di serie): nessun passo, la riga e' quella di sempre.
 */
data class FluidTransferItem(
  val id: String,
  val title: String,
  val direction: FluidTransferDirection,
  val state: FluidTransferState,
  val bytesDone: Long = 0L,
  val bytesTotal: Long = -1L,
  val bytesPerSecond: Long = 0L,
  val remainingMillis: Long? = null,
  val subtitle: String? = null,
  val failure: FluidTransferFailure? = null,
  val waitingFor: List<FluidConditionReason> = emptyList(),
  val canForce: Boolean = false,
  val resumable: Boolean = true,
  val attempts: Int = 0,
  val wifiOnly: Boolean = false,
  val chargingOnly: Boolean = false,
  val createdAtMillis: Long = 0L,
  val finishedAtMillis: Long? = null,
  val filesDone: Int = 0,
  val filesTotal: Int = -1,
  val canPause: Boolean = true,
  val canCancel: Boolean = true,
  val waitingPhrase: String? = null,
  val phase: String? = null,
) {
  // R37 · E-113: `phase` e' l'ultimo campo, quindi i `componentN` di prima restano dove erano. Le firme JVM della R36 — il
  // costruttore a 23 campi (col suo ponte dei valori di serie) e `copy` (col suo `copy$default`) — restano per i binari gia'
  // compilati; nascoste al sorgente con `DeprecationLevel.HIDDEN`, che vede solo il costruttore e la `copy` con `phase`.
  @Deprecated("La firma della R36, per i binari gia' compilati: usa il costruttore con phase", level = DeprecationLevel.HIDDEN)
  constructor(
    id: String,
    title: String,
    direction: FluidTransferDirection,
    state: FluidTransferState,
    bytesDone: Long = 0L,
    bytesTotal: Long = -1L,
    bytesPerSecond: Long = 0L,
    remainingMillis: Long? = null,
    subtitle: String? = null,
    failure: FluidTransferFailure? = null,
    waitingFor: List<FluidConditionReason> = emptyList(),
    canForce: Boolean = false,
    resumable: Boolean = true,
    attempts: Int = 0,
    wifiOnly: Boolean = false,
    chargingOnly: Boolean = false,
    createdAtMillis: Long = 0L,
    finishedAtMillis: Long? = null,
    filesDone: Int = 0,
    filesTotal: Int = -1,
    canPause: Boolean = true,
    canCancel: Boolean = true,
    waitingPhrase: String? = null,
  ) : this(
    id, title, direction, state, bytesDone, bytesTotal, bytesPerSecond, remainingMillis, subtitle, failure, waitingFor,
    canForce, resumable, attempts, wifiOnly, chargingOnly, createdAtMillis, finishedAtMillis, filesDone, filesTotal,
    canPause, canCancel, waitingPhrase, null,
  )

  @Deprecated("La firma della R36, per i binari gia' compilati: usa copy con phase", level = DeprecationLevel.HIDDEN)
  fun copy(
    id: String = this.id,
    title: String = this.title,
    direction: FluidTransferDirection = this.direction,
    state: FluidTransferState = this.state,
    bytesDone: Long = this.bytesDone,
    bytesTotal: Long = this.bytesTotal,
    bytesPerSecond: Long = this.bytesPerSecond,
    remainingMillis: Long? = this.remainingMillis,
    subtitle: String? = this.subtitle,
    failure: FluidTransferFailure? = this.failure,
    waitingFor: List<FluidConditionReason> = this.waitingFor,
    canForce: Boolean = this.canForce,
    resumable: Boolean = this.resumable,
    attempts: Int = this.attempts,
    wifiOnly: Boolean = this.wifiOnly,
    chargingOnly: Boolean = this.chargingOnly,
    createdAtMillis: Long = this.createdAtMillis,
    finishedAtMillis: Long? = this.finishedAtMillis,
    filesDone: Int = this.filesDone,
    filesTotal: Int = this.filesTotal,
    canPause: Boolean = this.canPause,
    canCancel: Boolean = this.canCancel,
    waitingPhrase: String? = this.waitingPhrase,
  ): FluidTransferItem = FluidTransferItem(
    id, title, direction, state, bytesDone, bytesTotal, bytesPerSecond, remainingMillis, subtitle, failure, waitingFor,
    canForce, resumable, attempts, wifiOnly, chargingOnly, createdAtMillis, finishedAtMillis, filesDone, filesTotal,
    canPause, canCancel, waitingPhrase, phase,
  )

  /** L'avanzamento da 0 a 1, o null se il peso non si sa. */
  val progress: Float?
    get() = if (bytesTotal > 0L) (bytesDone.toDouble() / bytesTotal.toDouble()).toFloat().coerceIn(0f, 1f)
    else if (state == FluidTransferState.Completed) 1f else null
}

/**
 * Tutti i trasferimenti insieme, per la pillola e la notifica: quanti ce ne sono in giro, l'avanzamento complessivo, la
 * velocita' e il tempo che manca.
 */
data class FluidTransferOverview(val items: List<FluidTransferItem> = emptyList()) {
  /** In coda, in corso o in attesa. */
  val active: List<FluidTransferItem> get() = items.filter { it.state.active }

  /** Quello che sta trasferendo adesso, o null. */
  val running: FluidTransferItem? get() = items.firstOrNull { it.state == FluidTransferState.Running }

  /** Quelli in attesa delle condizioni. */
  val waiting: List<FluidTransferItem> get() = items.filter { it.state == FluidTransferState.Waiting }

  /** Quelli non riusciti. */
  val failed: List<FluidTransferItem> get() = items.filter { it.state == FluidTransferState.Failed }

  /** Quelli fermati dall'utente. */
  val paused: List<FluidTransferItem> get() = items.filter { it.state == FluidTransferState.Paused }

  /** F8.36 · Quelli che aspettano la persona: un conflitto da scegliere, un esito da controllare. */
  val attention: List<FluidTransferItem> get() = items.filter { it.state.attention }

  /**
   * L'avanzamento di tutti quelli in giro (attivi e in pausa), pesato sui byte, o null se qualcuno non ha un peso.
   */
  val progress: Float?
    get() {
      val shown = items.filter { it.state.active || it.state == FluidTransferState.Paused }
      if (shown.isEmpty() || shown.any { it.bytesTotal <= 0L }) return null
      val total = shown.sumOf { it.bytesTotal }
      return if (total <= 0L) null else (shown.sumOf { it.bytesDone }.toDouble() / total).toFloat().coerceIn(0f, 1f)
    }

  /** La velocita' di quello in corso, o 0. */
  val bytesPerSecond: Long get() = running?.bytesPerSecond ?: 0L

  /** Il tempo che manca a tutti quelli in giro alla velocita' di adesso, o null. */
  val remainingMillis: Long?
    get() {
      val speed = bytesPerSecond.takeIf { it > 0L } ?: return null
      val shown = items.filter { it.state.active }
      if (shown.any { it.bytesTotal <= 0L }) return null
      val left = shown.sumOf { (it.bytesTotal - it.bytesDone).coerceAtLeast(0L) }
      return left * 1000L / speed
    }
}

/**
 * I comandi di un trasferimento, quelli della pagina e della pillola. `FluidTransfers` di `engine-transfer` li
 * implementa; un'app con una coda sua li implementa per usare la stessa pagina.
 */
interface FluidTransferControls {
  /** Ferma il trasferimento: riprende da dov'era. */
  fun pause(id: String)

  /** Riprende un trasferimento fermato. */
  fun resume(id: String)

  /** Riprova un trasferimento non riuscito. */
  fun retry(id: String)

  /** «Fallo comunque»: parte anche se le condizioni direbbero di aspettare (non senza rete). */
  fun force(id: String)

  /** Annulla e toglie il file a meta'. */
  fun cancel(id: String)

  /** Toglie dalla lista quelli finiti. */
  fun clearFinished()
}
