package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileNotFoundException

data class AiAssistTranscribeAudio(val uri: String, val bytes: Long, val fingerprint: String? = null) {
  override fun toString() = "AiAssistTranscribeAudio(bytes=$bytes)"
}

/** Verifica il provider e l'impronta ad ogni riapertura, rinnovo compreso. Il preparatore chiude il descrittore. */
fun AiAssistTranscribeAudio.open(context: Context, packageName: String): ParcelFileDescriptor {
  AiAssistTranscribe.checkUri(packageName, uri)
  val address = Uri.parse(uri)
  @Suppress("DEPRECATION")
  if (context.packageManager.resolveContentProvider(address.authority!!, 0)?.packageName != packageName) {
    assistFail(AiAssistError.NotAuthorized)
  }
  val fd = try {
    context.contentResolver.openFileDescriptor(address, "r") ?: assistFail("uri_lost")
  } catch (e: FileNotFoundException) {
    assistFail(if (e.message == "audio_changed") "audio_changed" else "uri_lost")
  } catch (_: SecurityException) { assistFail("uri_lost") }
  try {
    if (fd.statSize != bytes || (fingerprint != null && audioFingerprint(FileInputStream(fd.fileDescriptor).channel) != fingerprint)) {
      assistFail("audio_changed")
    }
    return fd
  } catch (e: Exception) {
    fd.close()
    if (e is AiAssistException) throw e
    assistFail("uri_lost")
  }
}

/** Il taglio vero, senza sovrapposizione. La chiave del temporaneo è in [fileKey], mai nel protocollo. */
data class AiAssistTranscribePart(
  val startMillis: Long, val endMillis: Long, val bytes: Long, val fileKey: String = "", val sha256: String = "",
  val split: Boolean = false,
) {
  init { require(startMillis in 0 until endMillis && bytes > 0) }
  override fun toString() = "AiAssistTranscribePart(bytes=$bytes)"
}

/** Checkpoint cumulativo del preparatore. complete solo dopo l'ultimo file rinominato. */
class AiAssistPreparedAudio(
  val fingerprint: String, val bytes: Long, val mime: String, val durationMillis: Long,
  val parts: List<AiAssistTranscribePart>, val complete: Boolean = true,
)

/**
 * Adattatore del codec di PampAI, fuori dal filo di Binder. [prepare] riparte dalla fine di
 * job.parts e produce intervalli contigui di almeno 60 secondi, salvo l'ultimo anche più breve.
 * [split] può dividere ciascun intervallo originale una sola volta in due parti contigue.
 * Il massimo stimato presuppone questi tagli, tariffe e minimi per richiesta invariati e nessuna
 * ripetizione fatturata. Con altri tagli o prezzi non determinabili il massimo è sconosciuto.
 */
interface AiAssistTranscribeTemps {
  fun availableBytes(): Long
  suspend fun prepare(job: AiAssistTranscribeJob): AiAssistPreparedAudio
  fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart): List<AiAssistTranscribePart> = emptyList()
  /** null toglie l'intera cartella. Idempotente anche se un altro filo ha annullato la preparazione. */
  fun delete(job: AiAssistTranscribeJob, part: AiAssistTranscribePart?)
  fun cleanOrphans(live: List<AiAssistTranscribeJob>) {}
}

data class AiAssistTranscribeAttempt(
  val attemptId: String,
  val packageName: String,
  val jobId: String,
  val index: Int,
  val part: AiAssistTranscribePart,
  val service: AiAssistTranscribeService,
  val reservedMicros: Long,
  val request: AiAssistTranscribeRequest,
  val dispatched: Boolean = false,
) {
  override fun toString() = "AiAssistTranscribeAttempt(index=$index)"
}

/** Risposta del servizio già normalizzata dal fornitore. I tempi sono relativi al pezzo. */
class AiAssistPiece(
  val text: String,
  val segments: List<AiAssistTimedSegment> = emptyList(),
  val language: String? = null,
  val chargedMicros: Long? = null,
  val languageSource: String = if (language == null) "unknown" else "service",
  /** Precisione effettiva di Transcript.timing in minuscolo. Il ponte verifica anche la copertura. */
  val timing: String? = null,
) {
  @Deprecated("Firma precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    text: String, segments: List<AiAssistTimedSegment> = emptyList(), language: String? = null,
    chargedMicros: Long? = null, languageSource: String = if (language == null) "unknown" else "service",
  ) : this(text, segments, language, chargedMicros, languageSource, null)

  init {
    require(chargedMicros == null || chargedMicros >= 0)
    require(timing == null || timing in AiAssistTranscribe.Timings)
  }
}

/**
 * Il trasporto distingue il rifiuto senza costo, la risposta fatturata e l'esito economico ignoto.
 * Per compatibilità il costruttore breve indica un rifiuto accertato per i soli stati elencati.
 * Se il servizio non lo garantisce, usare [uncertain] anche in presenza di un codice HTTP.
 */
class AiAssistCloudFailure private constructor(
  val status: Int, val eligibleAt: Long?, val chargedMicros: Long?, val applicationStatus: Int?,
) : Exception() {
  private constructor(status: Int, eligibleAt: Long?, chargedMicros: Long?) : this(status, eligibleAt, chargedMicros, null)

  /** Il termine può arrivare indipendentemente da HTTP, dal codice applicativo e dal costo. */
  val quotaLimited get() = status == 429 || applicationStatus == 429 || eligibleAt != null
  constructor(status: Int, eligibleAt: Long? = null) :
    this(status, eligibleAt, if (status in setOf(400, 401, 413, 429)) 0L else null)

  companion object {
    fun refused(status: Int, eligibleAt: Long? = null) = AiAssistCloudFailure(status, eligibleAt, 0)
    fun billed(status: Int, micros: Long): AiAssistCloudFailure {
      require(micros > 0)
      return AiAssistCloudFailure(status, null, micros)
    }
    fun uncertain(status: Int) = AiAssistCloudFailure(status, null, null)

    /** Esito attestato dall'adattatore. Costo assente significa esito economico incerto, zero richiede una prova. */
    fun response(httpStatus: Int, applicationStatus: Int?, chargedMicros: Long?, eligibleAt: Long?): AiAssistCloudFailure {
      require(chargedMicros == null || chargedMicros >= 0)
      return AiAssistCloudFailure(httpStatus, eligibleAt, chargedMicros, applicationStatus)
    }
  }
}

/** Il trasporto attesta NOT_DISPATCHED per questo tentativo, anche se aveva già scritto il marcatore. */
class AiAssistNotDispatched : Exception()

interface AiAssistLongTranscriber {
  fun capabilities(packageName: String): AiAssistTranscribeCapabilities
  fun budget(packageName: String, key: String?, kind: String): AiAssistBudgetStatus
  /**
   * Una sola richiesta. Eseguire onDispatch dopo le ammissioni, immediatamente prima del primo byte,
   * e fermarsi se lancia. Non usarlo come pre-ammissione. Per un diniego certo senza rete si usa
   * AiAssistNotDispatched. Correlare attemptId al tentativo fisico e chiudere una sola prenotazione.
   */
  suspend fun transcribe(attempt: AiAssistTranscribeAttempt, onDispatch: () -> Unit): AiAssistPiece
  /** Il sì permanente, per app e modello, letto da PampAI. */
  fun approved(packageName: String, service: AiAssistTranscribeService): Boolean = false
  fun blockedBy(job: AiAssistTranscribeJob): String? = null
}

/**
 * R38 · P-36b · Pausa recuperabile del trascrittore locale (`where = device`): batteria, temperatura,
 * dettatura in corso, limite di 6 ore Android (`onTimeout`), primo piano rifiutato o modello rimosso a metà.
 */
class AiAssistDevicePause(val reason: String) : Exception() {
  init {
    require(reason in setOf(
      AiAssistError.Battery, AiAssistError.Thermal, AiAssistError.DeviceBusy,
      AiAssistError.DeviceTimeLimit, "waiting_foreground", AiAssistError.ModelNotInstalled,
      AiAssistError.DeviceUnsupported,
    ))
  }
}

/**
 * R38 · P-36b · Il motore locale sul dispositivo (il nano, `engine-ai-local`) collegato da PampAI a
 * [AiAssistTranscriptionHost]. Non usa mai rete ne' spesa; condivide il modello con la dettatura a pezzi (P-39).
 */
interface AiAssistDeviceTranscriber {
  /** Stato del nano sul dispositivo per [packageName], senza caricare il modello ne' aprire audio. */
  fun capabilities(packageName: String): AiAssistTranscribeDeviceCapabilities

  /**
   * Avvia o verifica il servizio in primo piano legato al tocco (`mediaProcessing` API 35+ / `dataSync` API <= 34).
   * Falso se Android rifiuta (`ForegroundServiceStartNotAllowedException`): all'accettazione da'
   * `foreground_not_allowed` prima di leggere l'audio; alla ripresa in secondo piano `waiting_foreground`.
   */
  fun startForeground(packageName: String, jobId: String): Boolean = true

  /**
   * Controllo prima di ogni pezzo (batteria, temperatura, stato del modello, primo piano).
   * null se si puo' procedere, altrimenti il motivo di pausa (`battery`, `thermal`, `device_busy`,
   * `device_time_limit`, `waiting_foreground`, `model_not_installed`, `device_unsupported`).
   */
  fun blockedBy(job: AiAssistTranscribeJob): String? = null

  /**
   * Trascrive un pezzo (<= 10 min, tagliato dal motore in finestre <= 30 s con taglio del silenzio in testa).
   * Per pause recuperabili lanciare [AiAssistDevicePause].
   */
  suspend fun transcribe(attempt: AiAssistTranscribeAttempt): AiAssistPiece

  /**
   * Rileva la lingua dal testo uscito quando `language = "auto"` (in PampAI: `TextClassifier.detectLanguage`,
   * API 29+). Ritorna un BCP-47 valido o null (`languageSource = "detected_text"`).
   */
  fun detectLanguage(text: String): String? = null
}

/** Solo per il foglio in PampAI. La revisione è un contatore opaco, mai il nome o il contenuto della chiave. */
class AiAssistSpendQuote(
  val service: String, val model: String, val keyRevision: Long, val estimatedMicros: Long?, val currency: String,
)

/**
 * Salvare con la riga anche le scelte. [waitRoute] identifica il modello atteso, con revisione
 * per la quota di una chiave o con suffisso @* per la sola precisione. [checkAt] è un orario di
 * riesame indipendente da quel vincolo. Conservarlo durante la prenotazione anticipata di una
 * revisione diversa e nelle due metà di un pezzo diviso. [fallbackRoute] identifica le condizioni
 * delle alternative con parole e a segmenti, incluse le assenze. Dopo il sì identifica solo
 * la scelta applicata. Le offerte precedenti incomplete richiedono una decisione nuova.
 * Questi valori sono opachi per il deposito e non contengono credenziali.
 */
data class AiAssistTranscribeControl(
  val decisionId: String? = null,
  val quotas: Map<String, AiAssistServiceQuota> = emptyMap(),
  val previousResults: Map<String, Long> = emptyMap(),
  val quote: AiAssistSpendQuote? = null,
  val waitRoute: String? = null,
  val consentRevision: Long = 0,
  val fallbackRoute: String? = null,
  val checkAt: Long? = null,
  val approvedCeilings: Map<String, Long> = emptyMap(),
  val waitTiming: String? = null,
) {
  @Deprecated("Firma precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    decisionId: String? = null, quotas: Map<String, AiAssistServiceQuota> = emptyMap(),
    previousResults: Map<String, Long> = emptyMap(), quote: AiAssistSpendQuote? = null, waitRoute: String? = null,
  ) : this(decisionId, quotas, previousResults, quote, waitRoute, 0, null, null, emptyMap())

  @Deprecated("Firma precedente.", level = DeprecationLevel.HIDDEN)
  fun copy(
    decisionId: String? = this.decisionId, quotas: Map<String, AiAssistServiceQuota> = this.quotas,
    previousResults: Map<String, Long> = this.previousResults, quote: AiAssistSpendQuote? = this.quote,
    waitRoute: String? = this.waitRoute,
  ) = AiAssistTranscribeControl(decisionId, quotas, previousResults, quote, waitRoute, consentRevision,
    fallbackRoute, checkAt, approvedCeilings, waitTiming)

  override fun toString() = "AiAssistTranscribeControl()"
}

/** [eligibleAt] è solo il termine del servizio. [checkAt] è interno, anche senza Retry-After. */
data class AiAssistServiceQuota(val eligibleAt: Long?, val checkAt: Long, val failures: Int)

/** La riga completa del lavoro. Scriverla insieme ai pezzi in un'unica transazione, senza backup. */
data class AiAssistTranscribeJob(
  val packageName: String,
  val jobId: String,
  val createdAt: Long,
  val request: AiAssistTranscribeRequest?,
  val audio: AiAssistTranscribeAudio?,
  val receipt: AiAssistTranscriptionReceipt,
  val state: String = "preparing",
  val reason: String? = null,
  val parts: List<AiAssistTranscribePart> = emptyList(),
  val chunks: List<AiAssistTranscriptionChunk> = emptyList(),
  val segments: List<AiAssistTimedSegment> = emptyList(),
  val language: String? = null,
  val languageSource: String = "unknown",
  val durationMillis: Long? = request?.durationMillis,
  val audioReleased: Boolean = false,
  val expiresAt: Long = createdAt + AiAssistTranscribe.Lifetime,
  val finishedAt: Long? = null,
  val attempt: AiAssistTranscribeAttempt? = null,
  val eligibleAt: Long? = null,
  val confirmModels: Set<String> = emptySet(),
  val approvedModels: Set<String> = emptySet(),
  val preferred: String? = null,
  val fallback: String? = null,
  val resumed: Boolean = false,
  val pauseScreenMillis: Long? = null,
  val notified: Boolean = false,
  val read: Boolean = false,
  val resultId: String? = null,
  val partialAt: Long? = null,
  val released: Boolean = false,
  val control: AiAssistTranscribeControl = AiAssistTranscribeControl(),
) {
  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    packageName: String, jobId: String, createdAt: Long, request: AiAssistTranscribeRequest?,
    audio: AiAssistTranscribeAudio?, receipt: AiAssistTranscriptionReceipt, state: String = "preparing",
    reason: String? = null, parts: List<AiAssistTranscribePart> = emptyList(),
    chunks: List<AiAssistTranscriptionChunk> = emptyList(), segments: List<AiAssistTimedSegment> = emptyList(),
    language: String? = null, languageSource: String = "unknown",
    durationMillis: Long? = request?.durationMillis, audioReleased: Boolean = false,
    expiresAt: Long = createdAt + AiAssistTranscribe.Lifetime, finishedAt: Long? = null,
    attempt: AiAssistTranscribeAttempt? = null, eligibleAt: Long? = null,
    confirmModels: Set<String> = emptySet(), approvedModels: Set<String> = emptySet(),
    preferred: String? = null, fallback: String? = null, resumed: Boolean = false,
    pauseScreenMillis: Long? = null, notified: Boolean = false, read: Boolean = false, resultId: String? = null,
    partialAt: Long? = null, released: Boolean = false,
  ) : this(
    packageName, jobId, createdAt, request, audio, receipt, state, reason, parts, chunks, segments, language,
    languageSource, durationMillis, audioReleased, expiresAt, finishedAt, attempt, eligibleAt, confirmModels,
    approvedModels, preferred, fallback, resumed, pauseScreenMillis, notified, read, resultId, partialAt,
    released, AiAssistTranscribeControl(),
  )

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  fun copy(
    packageName: String = this.packageName, jobId: String = this.jobId, createdAt: Long = this.createdAt,
    request: AiAssistTranscribeRequest? = this.request, audio: AiAssistTranscribeAudio? = this.audio,
    receipt: AiAssistTranscriptionReceipt = this.receipt, state: String = this.state,
    reason: String? = this.reason, parts: List<AiAssistTranscribePart> = this.parts,
    chunks: List<AiAssistTranscriptionChunk> = this.chunks,
    segments: List<AiAssistTimedSegment> = this.segments, language: String? = this.language,
    languageSource: String = this.languageSource, durationMillis: Long? = this.durationMillis,
    audioReleased: Boolean = this.audioReleased, expiresAt: Long = this.expiresAt,
    finishedAt: Long? = this.finishedAt, attempt: AiAssistTranscribeAttempt? = this.attempt,
    eligibleAt: Long? = this.eligibleAt, confirmModels: Set<String> = this.confirmModels,
    approvedModels: Set<String> = this.approvedModels, preferred: String? = this.preferred,
    fallback: String? = this.fallback, resumed: Boolean = this.resumed,
    pauseScreenMillis: Long? = this.pauseScreenMillis, notified: Boolean = this.notified,
    read: Boolean = this.read, resultId: String? = this.resultId, partialAt: Long? = this.partialAt,
    released: Boolean = this.released,
  ) = AiAssistTranscribeJob(
    packageName, jobId, createdAt, request, audio, receipt, state, reason, parts, chunks, segments, language,
    languageSource, durationMillis, audioReleased, expiresAt, finishedAt, attempt, eligibleAt, confirmModels,
    approvedModels, preferred, fallback, resumed, pauseScreenMillis, notified, read, resultId, partialAt,
    released, control,
  )

  val finished get() = finishedAt != null
  val key get() = packageName to jobId
  override fun toString() = "AiAssistTranscribeJob(state=$state)"
}

/**
 * PampAI usa Room. [put] è atomico con il registro delle spese.
 * Un tentativo nuovo prenota, dispatched segna la partenza. Un saldo chiude il tentativo precedente.
 * Verificare l'identità di quel tentativo e aggiornare riga, quota e spesa in un'unica transazione.
 * Dopo un errore, [get] deve mostrare lo stato effettivo del commit o segnalare l'indisponibilità.
 * Finché lo stesso attemptId risulta aperto il ponte può riproporre la liquidazione già calcolata.
 * Un rollback verificato vale per la sola scrittura riletta. [all] deve identificare con
 * precisione app, ID, data di creazione, tentativo corrente e stato del rilascio.
 * Un esito sconosciuto della scrittura non autorizza un altro invio. La prima lettura utile
 * dopo una conferma persa serve anche a verificare il termine originale del medesimo avanzamento.
 */
interface AiAssistTranscribeJobs {
  fun all(): List<AiAssistTranscribeJob>
  fun get(packageName: String, jobId: String): AiAssistTranscribeJob?
  fun put(job: AiAssistTranscribeJob, settlement: String? = null)
  fun remove(packageName: String, jobId: String)
}

/**
 * Contratto di PampAI per il tentativo. [reserve] salva riga e prenotazione nella medesima transazione.
 * [AiAssistAdmission.Refused] certifica che non ha scritto nulla. Se il commit è incerto lancia,
 * il ponte non invia e rilegge il checkpoint prima di riprendere.
 */
interface AiAssistAtomicTranscribeJobs : AiAssistTranscribeJobs {
  fun reserve(job: AiAssistTranscribeJob): AiAssistAdmission
}

sealed interface AiAssistAdmission {
  data object Committed : AiAssistAdmission
  class Refused(val reason: String) : AiAssistAdmission {
    init { require(reason in setOf("budget", "busy", "not_ready", "waiting_network", "charge_unresolved")) }
  }
}

class InMemoryAiAssistTranscribeJobs : AiAssistTranscribeJobs {
  private val rows = linkedMapOf<Pair<String, String>, AiAssistTranscribeJob>()
  @Synchronized override fun all() = rows.values.toList()
  @Synchronized override fun get(packageName: String, jobId: String) = rows[packageName to jobId]
  @Synchronized override fun put(job: AiAssistTranscribeJob, settlement: String?) { rows[job.key] = job }
  @Synchronized override fun remove(packageName: String, jobId: String) { rows.remove(packageName to jobId) }
}

/** Collegamenti a WorkManager, al foglio e alle notifiche di PampAI. Non passano il titolo o il testo. */
interface AiAssistTranscribeEvents {
  /** Accodare lavoro unico KEEP. Il lavoratore chiama runWorker, anche dopo la morte del processo. */
  fun enqueue(packageName: String, jobId: String, atMillis: Long)
  fun bell(packageName: String, jobId: String, state: String)
  fun notifyChoice(packageName: String, jobId: String)
  /** Contatore cumulativo persistente del solo tempo di schermo acceso. */
  fun screenMillis(): Long
  fun confirmUri(packageName: String, jobId: String): String = "pampai://transcribe/confirm/$jobId"

  companion object {
    const val Action = "dev.pampa.pampai.TRANSCRIPTION"
    /** Permesso signature dichiarato una volta sola dall'ospite e richiesto dall'app che ascolta. */
    fun ring(context: Context, packageName: String, jobId: String, state: String) {
      require(AiAssistDictation.validOpId(jobId))
      require(state == "paused" || state in AiAssistTranscribe.End)
      context.sendBroadcast(Intent(Action).setPackage(packageName).putExtra("jobId", jobId).putExtra("state", state),
        context.packageName + ".permission.TRANSCRIPTION")
    }
  }
}
