package dev.antigravity.fluidengine.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.antigravity.fluidengine.foundation.FluidConditionPhrases
import dev.antigravity.fluidengine.foundation.FluidFormat
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOperationLabels
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * L'app che tiene la coda nella sua `Application`: il lavoro di WorkManager parte anche a app chiusa, in un processo
 * nuovo, e chiede qui la coda. Serve a un'app con credenziali ([FluidTransferAuthorizer]) o una notifica sua; senza, il
 * lavoro usa [FluidTransfers.open] con le opzioni di serie.
 */
interface FluidTransferHost {
  val fluidTransfers: FluidTransfers
}

/**
 * Il lavoro in sottofondo: fa girare la coda ([FluidTransfers.runQueue]) **col servizio in primo piano di tipo
 * `dataSync`**, cosi' un trasferimento lungo continua con l'app chiusa e il sistema lo sa (la notifica e' quella di
 * [FluidTransfers.notifications]). Un errore che passa chiede di riprovare (pause crescenti di WorkManager); alla fine
 * mette in attesa il giro dopo, coi vincoli giusti per chi aspetta (solo Wi-Fi, in carica).
 *
 * Il servizio in primo piano puo' non partire (da Android 12, se l'app e' in sottofondo quando il lavoro comincia): il
 * lavoro continua lo stesso, con i limiti di un lavoro normale, e riprende da dov'era se il sistema lo ferma.
 */
class FluidTransferWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val transfers = FluidTransfers.from(applicationContext)
    var lastForeground = Long.MIN_VALUE / 2
    val result = transfers.runQueue { overview ->
      val now = SystemClock.elapsedRealtime()
      if (now - lastForeground >= ForegroundIntervalMillis && overview.running != null) {
        lastForeground = now
        // Fuori dal primo piano permesso (Android 12+ in sottofondo) il sistema dice di no: si va avanti senza.
        runCatching { setForeground(transfers.notifications.foregroundInfo(applicationContext, overview)) }
      }
    }
    // L'esito prima del nuovo tentativo: chi e' finito in questo giro lo dice adesso (anche se un altro riprovera'), e
    // la notifica viva comincia il giro dopo da zero.
    val after = transfers.overview.value
    if (after.running == null) runCatching { transfers.notifications.finished(applicationContext, after) }
    if (result.retryLater) return Result.retry()
    // Il giro dopo, coi vincoli di chi aspetta: si accoda a questo (che sta finendo), non lo sostituisce.
    val plan = transfers.plan(replace = false).let { plan ->
      // Un giro che non ha fatto partire niente, con chi aspetta ancora: i vincoli di WorkManager erano soddisfatti ma le
      // condizioni dell'engine no (una simulazione, «Usa pochi dati», un telefono caldo). Si riguarda piu' tardi, non
      // subito: niente giri a vuoto. Con l'app viva, un cambio delle condizioni lo fa ripartire subito.
      if (result.started == 0 && result.waiting > 0 && !plan.runNow) plan.later(transfers.config.recheckMillis) else plan
    }
    if (!plan.idle) FluidTransferWork.schedule(applicationContext, plan)
    return Result.success()
  }

  override suspend fun getForegroundInfo(): ForegroundInfo {
    val transfers = FluidTransfers.from(applicationContext)
    return transfers.notifications.foregroundInfo(applicationContext, transfers.overview.value)
  }

  private companion object {
    /** La notifica si aggiorna al piu' una volta al secondo: piu' spesso il sistema la taglia comunque. */
    const val ForegroundIntervalMillis = 1_000L
  }
}

/**
 * La coda con WorkManager: un lavoro unico ([UniqueName]) coi vincoli del [FluidTransferPlan] (una rete connessa, o una
 * che non costa; la carica; un'attesa), e le pause crescenti di WorkManager dopo un errore che passa.
 */
object FluidTransferWork {
  /** Il nome del lavoro unico. */
  const val UniqueName: String = "fluid-transfers"

  /** Fa girare la coda secondo [plan]. Un piano [FluidTransferPlan.idle] toglie il giro rimasto in attesa. */
  fun schedule(context: Context, plan: FluidTransferPlan) {
    if (plan.idle) {
      WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UniqueName)
      return
    }
    val constraints = Constraints.Builder()
      .setRequiredNetworkType(if (plan.unmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
      .setRequiresCharging(plan.charging)
      .build()
    val builder = OneTimeWorkRequestBuilder<FluidTransferWorker>()
      .setConstraints(constraints)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
    if (plan.delayMillis > 0L) builder.setInitialDelay(plan.delayMillis, TimeUnit.MILLISECONDS)
    // Subito e senza vincoli oltre la rete: un lavoro «accelerato» parte anche con l'app appena chiusa.
    if (plan.runNow && !plan.charging && plan.delayMillis == 0L) {
      builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
    }
    WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
      UniqueName,
      if (plan.replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE,
      builder.build(),
    )
  }

  /** Lo [FluidTransferScheduler] che chiede i giri a WorkManager: e' quello di [FluidTransfers.open]. */
  fun scheduler(context: Context): FluidTransferScheduler {
    val app = context.applicationContext
    return FluidTransferScheduler { plan -> schedule(app, plan) }
  }
}

/**
 * **Il punto d'aggancio della notifica** dei trasferimenti: la notifica del servizio in primo piano mentre la coda gira.
 * Di serie [SimpleTransferNotifications], una notifica semplice con l'avanzamento. `engine-notify` (F8.19) mette la sua,
 * dallo stesso modello ([FluidTransferOverview]): la pillola dentro l'app, la notifica viva fuori.
 *
 * ```
 * FluidTransfers.open(context, notifications = myNotifications)   // oppure: transfers.notifications = …
 * ```
 */
interface FluidTransferNotifications {
  /** La notifica del servizio in primo piano per [overview], col tipo `dataSync`. */
  fun foregroundInfo(context: Context, overview: FluidTransferOverview): ForegroundInfo

  /**
   * Il giro della coda e' finito e non resta niente in corso ([overview] dice com'e' andata: completati, non riusciti, in
   * attesa). La notifica del servizio se ne va col servizio; qui chi ha una notifica viva lascia l'esito (`engine-notify`:
   * `FluidLiveUpdateSink.finish`). Di serie non fa niente.
   */
  fun finished(context: Context, overview: FluidTransferOverview) = Unit
}

/**
 * La notifica semplice dei trasferimenti, con `androidx.core`: un canale silenzioso «Trasferimenti», il titolo di quello in
 * corso, «12,4 MB di 48 MB · ancora 17 s» e la barra. Il tocco apre l'app. Niente stile personalizzato: e' la notifica di
 * un servizio, non una notifica viva (quella e' di `engine-notify`).
 *
 * @param phrases le parole, di serie italiane ([TransferNotificationPhrases.english] per l'inglese).
 */
open class SimpleTransferNotifications(
  private val phrases: TransferNotificationPhrases = TransferNotificationPhrases(),
) : FluidTransferNotifications {
  override fun foregroundInfo(context: Context, overview: FluidTransferOverview): ForegroundInfo {
    val notification = build(context, overview)
    return if (Build.VERSION.SDK_INT >= 29) {
      ForegroundInfo(NotificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
      ForegroundInfo(NotificationId, notification)
    }
  }

  /** La notifica: si puo' cambiare in una sottoclasse. */
  open fun build(context: Context, overview: FluidTransferOverview): Notification {
    ensureChannel(context)
    val item = overview.running ?: overview.active.firstOrNull()
    val upload = item?.direction == FluidTransferDirection.Upload
    val count = overview.active.size
    val title = when {
      item == null -> phrases.title
      count > 1 -> "${item.title} ${phrases.andOthers(count - 1)}"
      else -> item.title
    }
    val line = item?.let(phrases::text)
    val progress = overview.progress
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { intent ->
      PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    return NotificationCompat.Builder(context, ChannelId)
      .setSmallIcon(if (upload) android.R.drawable.stat_sys_upload else android.R.drawable.stat_sys_download)
      .setContentTitle(title)
      .setContentText(line)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setCategory(NotificationCompat.CATEGORY_PROGRESS)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setProgress(100, ((progress ?: 0f) * 100f).toInt(), progress == null)
      .apply { launch?.let(::setContentIntent) }
      .build()
  }

  private fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT < 26) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(ChannelId) != null) return
    manager.createNotificationChannel(
      NotificationChannel(ChannelId, phrases.channel, NotificationManager.IMPORTANCE_LOW).apply {
        description = phrases.channelDescription
        setShowBadge(false)
      },
    )
  }

  companion object {
    /** Il canale delle notifiche dei trasferimenti. */
    const val ChannelId: String = "fluid-transfers"

    /** L'id della notifica del servizio in primo piano. */
    const val NotificationId: Int = 0x00F8_2000
  }
}

/**
 * Le parole della notifica semplice e della notifica viva, di serie italiane.
 *
 * F8.36 (E-14 di Pampa Archive): anche le operazioni sui file, per un'app che mostra la sua coda con [toLiveUpdate]. Il
 * nome dell'operazione va davanti ai numeri («Estrazione · 3 di 12 file · 50,4 MB di 120 MB · ancora 17 s»), l'esito la
 * nomina («Estrazione completata: Vacanze.zip»), un'attesa dice la frase dell'app ([FluidTransferItem.waitingPhrase]) se
 * c'è. Le parole di un'operazione vengono da [operation]: di serie quelle di foundation, le stesse della pagina; un'app con
 * operazioni sue le aggiunge lì.
 */
data class TransferNotificationPhrases(
  val title: String = "Trasferimenti",
  val channel: String = "Trasferimenti",
  val channelDescription: String = "Gli scaricamenti e i caricamenti in corso",
  val of: String = "di",
  val remaining: (String) -> String = { "ancora $it" },
  val andOthers: (Int) -> String = { n -> if (n == 1) "e un altro" else "e altri $n" },
  val conditions: FluidConditionPhrases = FluidConditionPhrases(),
  /** F8.20b · I tasti e gli esiti della notifica viva ([LiveTransferNotifications]). */
  val pause: String = "Pausa",
  val cancel: String = "Annulla",
  val doneOne: (title: String, upload: Boolean) -> String = { title, upload -> if (upload) "$title caricato" else "$title scaricato" },
  val doneMany: (Int) -> String = { "$it trasferimenti completati" },
  val failedOne: (String) -> String = { "$it non riuscito" },
  /**
   * F8.36 · Le parole dell'operazione di un verso (Copia… Taglia, e quelle dell'app); null per scaricare e caricare. Di
   * serie quelle di foundation ([FluidTransferOperationLabels.italian]). Un'app con un'operazione sua:
   * `operation = { mie[it] ?: FluidTransferOperationLabels.italian(it) }`.
   */
  val operation: (FluidTransferDirection) -> FluidTransferOperationLabels? = { FluidTransferOperationLabels.italian(it) },
  /** F8.36 · «3 di 12 file»: [done] e [total] già scritti nella lingua, [count] il totale (per il plurale). */
  val files: (done: String, total: String, count: Int) -> String = { done, total, _ -> "$done di $total file" },
  /** F8.36 · L'esito di un'operazione col suo nome: «Estrazione completata: Vacanze.zip». */
  val operationOutcome: (title: String, phrase: String) -> String = { title, phrase -> "$phrase: $title" },
  /** F8.36 · Un'operazione ferma su un conflitto ([FluidTransferState.Conflict]). */
  val conflict: String = "Serve una scelta",
  /** F8.36 · Un'operazione finita con l'esito da controllare ([FluidTransferState.Review]). */
  val review: String = "Da controllare",
) {
  /** «12,4 MB di 48 MB · ancora 17 s». */
  fun line(done: Long, total: Long, remainingMillis: Long?): String {
    val amount = if (total > 0L) "${FluidFormat.bytes(done)} $of ${FluidFormat.bytes(total)}" else FluidFormat.bytes(done)
    val left = remainingMillis?.let { remaining(FluidFormat.duration(Duration.ofMillis(it), maxUnits = 1)) }
    return if (left != null) "$amount · $left" else amount
  }

  /** F8.36 · Le parole dell'operazione di [item], al singolare o al plurale secondo i suoi file; null per la rete. */
  fun operationOf(item: FluidTransferItem): FluidTransferOperationLabels? =
    operation(item.direction)?.forCount(if (item.filesTotal > 0) item.filesTotal else 1)

  /**
   * F8.36 · Il testo della notifica per [item]: in attesa la frase dell'app o quella del motivo («Non sei a casa»,
   * «Aspetto il Wi-Fi»); un conflitto o un esito da controllare con l'operazione («Copia · Serve una scelta»); se no i
   * numeri, col nome dell'operazione e i file davanti («Estrazione · 3 di 12 file · 50,4 MB di 120 MB · ancora 17 s»).
   * Per scaricare e caricare è [line], come prima.
   */
  fun text(item: FluidTransferItem): String? {
    val operation = operationOf(item)
    return when (item.state) {
      FluidTransferState.Waiting -> item.waitingPhrase ?: conditions.waitingFor(item.waitingFor)
      FluidTransferState.Conflict -> listOfNotNull(operation?.name, conflict).joinToString(" · ")
      FluidTransferState.Review -> listOfNotNull(operation?.name, review).joinToString(" · ")
      else -> {
        val bytes = line(item.bytesDone, item.bytesTotal, item.remainingMillis)
        if (operation == null) bytes
        else {
          val count = item.filesTotal.takeIf { it > 0 }?.let { total ->
            files(FluidFormat.number(item.filesDone.coerceIn(0, total).toDouble()), FluidFormat.number(total.toDouble()), total)
          }
          val amount = if (item.bytesDone > 0L || item.bytesTotal > 0L || count == null) bytes else null
          listOfNotNull(operation.name, count, amount).joinToString(" · ")
        }
      }
    }
  }

  /** F8.36 · L'esito riuscito di [item]: «Pampa Notes 2.4 scaricato», «Estrazione completata: Vacanze.zip». */
  fun done(item: FluidTransferItem): String =
    operationOf(item)?.let { operationOutcome(item.title, it.completed) }
      ?: doneOne(item.title, item.direction == FluidTransferDirection.Upload)

  /** F8.36 · L'esito non riuscito di [item]: «Pampa Notes 2.4 non riuscito», «Estrazione non riuscita: Vacanze.zip». */
  fun failed(item: FluidTransferItem): String =
    operationOf(item)?.let { operationOutcome(item.title, it.failed) } ?: failedOne(item.title)

  companion object {
    fun english(): TransferNotificationPhrases = TransferNotificationPhrases(
      title = "Transfers",
      channel = "Transfers",
      channelDescription = "Downloads and uploads in progress",
      of = "of",
      remaining = { "$it left" },
      andOthers = { n -> if (n == 1) "and 1 more" else "and $n more" },
      conditions = FluidConditionPhrases.english(),
      pause = "Pause",
      cancel = "Cancel",
      doneOne = { title, upload -> if (upload) "$title uploaded" else "$title downloaded" },
      doneMany = { "$it transfers done" },
      failedOne = { "$it failed" },
      operation = { FluidTransferOperationLabels.english(it) },
      files = { done, total, count -> if (count == 1) "$done of $total file" else "$done of $total files" },
      operationOutcome = { title, phrase -> "$phrase: $title" },
      conflict = "Needs a choice",
      review = "Needs checking",
    )
  }
}
