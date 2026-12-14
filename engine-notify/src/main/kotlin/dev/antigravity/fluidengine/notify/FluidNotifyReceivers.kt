package dev.antigravity.fluidengine.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import androidx.core.app.RemoteInput
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Job

// F8.19 · I ricevitori dell'engine. Il ripristino riceve gli annunci del sistema ed è spento finché non serve.

/** I tocchi sulle notifiche, i promemoria che scadono e il riepilogo. */
class FluidNotifyReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val notify = FluidNotify.get(context)
    val id = intent.getStringExtra(ExtraId)
    val key = intent.getStringExtra(ExtraKey)
    when (intent.action) {
      ActionReminder -> if (id != null) afterNotifyWrites(notify) {
        notify.reminders.deliver(id, scheduledHint = null, afterRestore = false)
      }
      ActionDigest -> afterNotifyWrites(notify) { notify.deliverDigest() }
      ActionMessageAction -> if (id != null && key != null) runAsyncAction(notify) {
        notify.onMessageAction(id, key)
      }
      // Una conversazione tolta dall'utente: se non ha più notifiche esce dal menu dell'icona.
      ActionMessageDismissed -> runAsyncAction(notify) { notify.tidyConversations() }
      ActionReply -> if (id != null) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(FluidNotify.ReplyKey)?.toString()
        if (!text.isNullOrBlank()) runAsyncAction(notify) { notify.onReply(id, text) }
      }
      ActionReminderAction -> if (id != null && key != null) runAsyncAction(notify) {
        notify.dispatch(FluidNotifyEvent.ReminderAction(id, key))
        notify.cancelReminderNotification(id)
      }
      ActionLiveAction -> if (id != null && key != null) {
        val session = intent.getLongExtra(ExtraSession, 0L)
        val epoch = intent.getLongExtra(ExtraEpoch, -1L)
        runAsyncAction(notify) { notify.liveUpdates.onAction(id, key, session, epoch) }
      }
      ActionLiveDismissed -> if (id != null) {
        val epoch = intent.getLongExtra(ExtraEpoch, -1L)
        runAsyncAction(notify) { notify.liveUpdates.onDismissed(id, epoch) }
      }
    }
  }

  internal companion object {
    const val ActionReminder = "dev.antigravity.fluidengine.notify.REMINDER"
    const val ActionDigest = "dev.antigravity.fluidengine.notify.DIGEST"
    const val ActionMessageAction = "dev.antigravity.fluidengine.notify.MESSAGE_ACTION"
    const val ActionMessageDismissed = "dev.antigravity.fluidengine.notify.MESSAGE_DISMISSED"
    const val ActionReply = "dev.antigravity.fluidengine.notify.REPLY"
    const val ActionReminderAction = "dev.antigravity.fluidengine.notify.REMINDER_ACTION"
    const val ActionLiveAction = "dev.antigravity.fluidengine.notify.LIVE_ACTION"
    const val ActionLiveDismissed = "dev.antigravity.fluidengine.notify.LIVE_DISMISSED"
    const val ExtraId = "fluid.notify.id"
    const val ExtraKey = "fluid.notify.key"
    const val ExtraSession = "fluid.notify.session"
    const val ExtraEpoch = "fluid.notify.epoch"
    const val ExtraOpenMessage = "fluid.notify.open"
  }
}

/**
 * Il ripristino: dopo un riavvio (gli allarmi di Android si cancellano allo spegnimento), un aggiornamento dell'app, un
 * cambio d'ora o di fuso e un cambio del permesso degli allarmi esatti, rimette promemoria e riepilogo. Un promemoria
 * scaduto mentre il telefono era spento arriva subito, segnato «in ritardo» nel registro.
 */
class FluidNotifyRestoreReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val notify = FluidNotify.get(context)
    val afterBoot = intent.action == Intent.ACTION_BOOT_COMPLETED
    afterNotifyWrites(notify) {
      notify.reminders.restore(afterBoot = afterBoot)
      notify.armDigest()
      notify.center.refresh()
    }
  }
}

/**
 * R38 · M-160 · Custodisce [BroadcastReceiver.PendingResult] garantendo che `finish()` sia chiamato esattamente una
 * volta (mai doppio `finish()` né leak) entro il timeout di sicurezza [timeoutMs] (di serie 8 s).
 */
private class SafePendingResult(
  private val pending: BroadcastReceiver.PendingResult?,
  private val handler: Handler,
  timeoutMs: Long,
  private val onTimeout: (() -> Unit)? = null,
) {
  private val finished = AtomicBoolean(false)
  private val timeoutTask = Runnable {
    if (finished.compareAndSet(false, true)) {
      runCatching { onTimeout?.invoke() }
      runCatching { pending?.finish() }
    }
  }

  init {
    if (pending != null && timeoutMs > 0L) {
      handler.postDelayed(timeoutTask, timeoutMs)
    }
  }

  val isFinished: Boolean get() = finished.get()

  fun finish() {
    handler.removeCallbacks(timeoutTask)
    if (finished.compareAndSet(false, true)) {
      runCatching { pending?.finish() }
    }
  }
}

/**
 * R38 · M-160 · Protegge i tocchi/azioni delle notifiche con `goAsync()`, aspetta l'eventuale
 * [FluidNotifyConfig.onEventAsync] (e le scritture pendenti dello store) prima di chiamare `pending.finish()`,
 * garantendo chiusura esatta una volta entro il timeout di sicurezza anche in caso di eccezione.
 */
private fun BroadcastReceiver.runAsyncAction(notify: FluidNotify, block: () -> Unit) {
  val pending = goAsync()
  val jobs = AtomicReference<List<Job>>(emptyList())
  val safe = SafePendingResult(
    pending = pending,
    handler = notify.handler,
    timeoutMs = notify.receiverTimeoutMs,
    onTimeout = { jobs.get().forEach { it.cancel() } },
  )
  notify.onMain {
    var asyncTracked = false
    try {
      val launched = notify.runWithAsyncEvents(
        block = block,
        onDone = {
          if (pending != null && notify.store.hasPendingWrites()) {
            notify.store.afterWrites { safe.finish() }
          } else {
            safe.finish()
          }
        },
      )
      jobs.set(launched)
      if (safe.isFinished) launched.forEach { it.cancel() }
      asyncTracked = true
    } finally {
      if (!asyncTracked) safe.finish()
    }
  }
}

/** Il processo resta attivo finché lo scrittore ha gestito i cambi già richiesti dall'annuncio. */
private fun BroadcastReceiver.afterNotifyWrites(notify: FluidNotify, block: () -> Unit) {
  val pending = goAsync()
  val safe = SafePendingResult(pending = pending, handler = notify.handler, timeoutMs = notify.receiverTimeoutMs)
  notify.onMain {
    try {
      block()
    } finally {
      if (pending != null) notify.store.afterWrites { safe.finish() } else safe.finish()
    }
  }
}
