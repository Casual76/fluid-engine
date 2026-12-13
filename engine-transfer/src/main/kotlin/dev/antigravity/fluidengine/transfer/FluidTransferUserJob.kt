package dev.antigravity.fluidengine.transfer

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import java.util.IdentityHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * R38 · P-38b (rilievo R-21 di PampAI) · **Il lavoro di trasferimento avviato dall'utente** (user-initiated data transfer
 * job, Android 14 e dopo) al posto del servizio `dataSync` di WorkManager, per gli scaricamenti grandi chiesti con un tocco
 * (un modello da 300–700 MB, i motori di un convertitore). Da Android 15 `dataSync` ha il tetto di sei ore al giorno; un
 * lavoro avviato dall'utente no, e il sistema lo tiene in vita finche' la rete c'e'.
 *
 * ```
 * transfers.enqueue(request)                                   // come sempre
 * FluidTransferUserJobs.start(context, estimatedBytes = 626_012_124L, unmetered = !mobileData)   // dal tocco
 * ```
 *
 * - **Va chiamato dal tocco**, con l'app davanti: Android lo accetta solo cosi'. Sotto Android 14, o se il sistema dice
 *   di no, restituisce falso e la coda va avanti con WorkManager come prima (niente si perde).
 * - Mentre il lavoro e' in attesa o gira, la coda **non** chiede giri a WorkManager ([FluidTransferWork.scheduler]): un giro
 *   di WorkManager gia' partito si ferma e il trasferimento riprende da dov'era (`Range`) nel lavoro nuovo.
 * - La notifica e' quella dei trasferimenti ([FluidTransfers.notifications], di serie silenziosa), attaccata al lavoro con
 *   `setNotification`; alla fine se ne va col lavoro.
 * - Alla fine, o se **il sistema** lo ferma (la rete, la quota), quello che resta torna a WorkManager, coi suoi vincoli.
 * - Se lo ferma **la persona** (Gestione attivita', `STOP_REASON_USER`), i trasferimenti del giro vanno **in pausa** e non
 *   tornano a WorkManager: restano fermi, e la pagina lo dice, finche' l'app non li riavvia ([FluidTransfers.resume], o un
 *   [start] nuovo dal tocco).
 *
 * Il manifesto del modulo dichiara il servizio ([FluidTransferJobService], non esportato) e il permesso normale
 * `RUN_USER_INITIATED_JOBS`.
 */
object FluidTransferUserJobs {
  /** L'id del lavoro nel `JobScheduler` dell'app. */
  const val JobId: Int = 0x00F8_2001

  /** Protegge [startGeneration] insieme a `JobScheduler.schedule`: un `start()` fuori dal main thread non si incrocia con `onStartJob`. */
  private val generationLock = Any()

  /** Cresce a ogni [start] riuscito: un giro precedente finito o fermato dal sistema non fa handBack sopra un lavoro nuovo. */
  private var startGeneration: Long = 0L

  internal fun generation(): Long = synchronized(generationLock) { startGeneration }

  /** Vero dove il lavoro avviato dall'utente esiste (Android 14, API 34, e dopo). */
  fun supported(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= 34

  /**
   * Avvia il lavoro: **dal tocco della persona**. [estimatedBytes] e' il peso da scaricare (aiuta il sistema a decidere
   * quanto tenerlo); con [unmetered] aspetta una rete che non costa. Falso se non si puo' (Android 13 o prima, il sistema
   * che rifiuta): la coda resta a WorkManager.
   */
  fun start(context: Context, estimatedBytes: Long = -1L, unmetered: Boolean = false): Boolean {
    if (Build.VERSION.SDK_INT < 34) return false
    val app = context.applicationContext
    val scheduler = app.getSystemService(JobScheduler::class.java) ?: return false
    return try {
      val scheduled = synchronized(generationLock) {
        val ok = scheduler.schedule(buildJob(app, estimatedBytes, unmetered)) == JobScheduler.RESULT_SUCCESS
        if (ok) startGeneration++
        ok
      }
      // Un giro di WorkManager gia' in corso si ferma: riprende da dov'era nel lavoro nuovo.
      if (scheduled) runCatching { androidx.work.WorkManager.getInstance(app).cancelUniqueWork(FluidTransferWork.UniqueName) }
      scheduled
    } catch (error: RuntimeException) {
      // Il sistema non lo permette (l'app non e' davanti, il permesso o il servizio tolti dal manifesto): resta WorkManager.
      false
    }
  }

  @RequiresApi(34)
  internal fun buildJob(context: Context, estimatedBytes: Long, unmetered: Boolean): JobInfo =
    JobInfo.Builder(JobId, ComponentName(context, FluidTransferJobService::class.java))
      .setUserInitiated(true)
      .setRequiredNetworkType(if (unmetered) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
      .apply { if (estimatedBytes > 0L) setEstimatedNetworkBytes(estimatedBytes, JobInfo.NETWORK_BYTES_UNKNOWN.toLong()) }
      .build()

  /**
   * Vero se la coda deve lasciar fare al lavoro avviato dall'utente: il lavoro e' nel `JobScheduler` (in attesa o in
   * corso), anche dopo che il processo e' morto ed e' ripartito. Se il sistema (o la persona) l'ha tolto, si torna a
   * WorkManager: la coda non resta mai senza nessuno che la faccia girare.
   */
  internal fun holding(context: Context): Boolean {
    if (!supported()) return false
    return runCatching { context.getSystemService(JobScheduler::class.java)?.getPendingJob(JobId) }.getOrNull() != null
  }

  /**
   * Il lavoro e' finito o fermato dal sistema: quello che resta torna a WorkManager, ma mai sopra un altro lavoro avviato
   * dall'utente ancora nel `JobScheduler` (quando [checkHolding] e' vero).
   */
  internal fun handBack(context: Context, transfers: FluidTransfers, checkHolding: Boolean = true) {
    if (checkHolding && holding(context)) return
    val plan = transfers.plan(replace = true)
    if (!plan.idle) FluidTransferWork.schedule(context, plan)
  }

  /**
   * La persona ha fermato il lavoro (Gestione attivita'): i trasferimenti del giro (in coda, in corso, in attesa) vanno in
   * pausa in blocco, e niente torna a WorkManager finche' l'app non li riavvia.
   */
  internal fun pauseAfterUserStop(transfers: FluidTransfers) {
    transfers.pauseAllActive()
  }

  /** Vero se [stopReason] (`JobParameters.getStopReason`, Android 12+) dice che il lavoro l'ha fermato la persona. */
  internal fun stoppedByUser(sdk: Int, stopReason: Int): Boolean = sdk >= 31 && stopReason == JobParameters.STOP_REASON_USER

  /** Vero se [stopReason] dice che l'app ha sostituito o annullato il lavoro (es. un nuovo [start]). */
  internal fun cancelledByApp(sdk: Int, stopReason: Int): Boolean = sdk >= 31 && stopReason == JobParameters.STOP_REASON_CANCELLED_BY_APP
}

/**
 * Il servizio del lavoro avviato dall'utente ([FluidTransferUserJobs]): fa girare la coda ([FluidTransfers.runQueue]) con la
 * notifica dei trasferimenti attaccata al lavoro. Lo dichiara il manifesto del modulo; non si usa a mano.
 */
class FluidTransferJobService : JobService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val runsLock = Any()
  private val runs = IdentityHashMap<JobParameters, ActiveRun>()
  private var current: ActiveRun? = null

  private class ActiveRun(val params: JobParameters, val startGeneration: Long) {
    @Volatile var stopReason: Int? = null
    @Volatile var job: Job? = null
  }

  override fun onStartJob(params: JobParameters): Boolean {
    val transfers = FluidTransfers.from(applicationContext)
    val run = ActiveRun(params, FluidTransferUserJobs.generation())
    attachNotification(params, transfers)
    val launched = scope.launch(start = CoroutineStart.LAZY) {
      var lastShown = Long.MIN_VALUE / 2
      try {
        val result = transfers.runQueue { _ ->
          val now = SystemClock.elapsedRealtime()
          if (now - lastShown >= NotificationIntervalMillis) {
            lastShown = now
            attachNotification(params, transfers)
          }
        }
        // Un errore che passa (un server occupato, result.retryLater) torna a WorkManager in handBack, con le sue pause:
        // il lavoro avviato dall'utente non si ripete da se'.
        if (result.started > 0) runCatching { transfers.notifications.finished(applicationContext, transfers.overview.value) }
      } finally {
        val reason = synchronized(runsLock) {
          runs.remove(params)
          if (current === run) current = null
          run.stopReason
        }
        when {
          reason != null && FluidTransferUserJobs.stoppedByUser(Build.VERSION.SDK_INT, reason) ->
            FluidTransferUserJobs.pauseAfterUserStop(transfers)
          reason != null && FluidTransferUserJobs.cancelledByApp(Build.VERSION.SDK_INT, reason) ->
            Unit
          else -> {
            // Fuori dal sistema (le prove) il motore del servizio non c'e': chiudere non deve far cadere niente.
            if (reason == null) runCatching { jobFinished(params, false) }
            if (FluidTransferUserJobs.generation() == run.startGeneration) {
              FluidTransferUserJobs.handBack(applicationContext, transfers, checkHolding = false)
            }
          }
        }
      }
    }
    synchronized(runsLock) {
      run.job = launched
      runs[params] = run
      current = run
    }
    launched.start()
    return true
  }

  override fun onStopJob(params: JobParameters): Boolean {
    // La persona (Gestione attivita'): i trasferimenti restano in pausa. L'app (un nuovo start): niente handBack sopra il
    // lavoro nuovo. Il sistema (la rete, la quota): la coda salva dov'e' arrivata e il resto torna a WorkManager in
    // handBack. In tutti i casi il lavoro non si ripete da se'.
    val reason = if (Build.VERSION.SDK_INT >= 31) params.stopReason else 0
    val run = synchronized(runsLock) {
      val found = runs.remove(params) ?: current
      if (current === found) current = null
      found?.stopReason = reason
      found
    }
    run?.job?.cancel()
    return false
  }

  override fun onDestroy() {
    val active = synchronized(runsLock) {
      val all = runs.values.toList()
      runs.clear()
      current = null
      all
    }
    active.forEach { it.job?.cancel() }
    super.onDestroy()
  }

  private fun attachNotification(params: JobParameters, transfers: FluidTransfers) {
    if (Build.VERSION.SDK_INT < 34) return
    runCatching {
      val info = transfers.notifications.foregroundInfo(applicationContext, transfers.overview.value)
      setNotification(params, info.notificationId, info.notification, JOB_END_NOTIFICATION_POLICY_REMOVE)
    }
  }

  private companion object {
    const val NotificationIntervalMillis = 1_000L
  }
}
