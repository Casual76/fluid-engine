package dev.antigravity.fluidengine.transfer

import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.ForegroundInfo
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.live.FluidLiveOutcome
import dev.antigravity.fluidengine.foundation.live.FluidLiveUpdate
import dev.antigravity.fluidengine.foundation.live.FluidLiveUpdateSink
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.live.FluidTransferLiveUpdateId
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.live.TransferNotificationPhrases
import dev.antigravity.fluidengine.foundation.transfer.live.fluidTransferOutcome as foundationFluidTransferOutcome
import dev.antigravity.fluidengine.foundation.transfer.live.toLiveUpdate as foundationToLiveUpdate

/**
 * **La notifica viva dei trasferimenti** (F8.20b): il punto d'aggancio [FluidTransferNotifications] riempito con
 * l'attività viva di `engine-notify` (F8.19). Il lavoro di WorkManager, che non ha interfaccia, mostra il trasferimento
 * come `FluidLiveKind.Transfer`: chiesto dall'utente, quindi su Android 16 diventa un **Live Update** (il gettone nella
 * barra di stato, la barra, la schermata di blocco), prima una notifica con l'avanzamento. «Pausa» e «Annulla» sono i
 * tasti della notifica; alla fine resta l'esito («Pampa Notes 2.4 scaricato», o non riuscito col motivo).
 *
 * Non dipende da `engine-notify`: prende il pubblicatore dal modello puro di `engine-foundation` e la notifica del servizio
 * da chi la costruisce. Con `engine-notify`, nell'`Application` (che e' un [FluidTransferHost], cosi' il lavoro che
 * riparte a processo morto trova la stessa coda):
 *
 * ```kotlin
 * override val fluidTransfers by lazy {
 *   val live = FluidNotify.get(this).liveUpdates
 *   FluidTransfers.open(this, notifications = LiveTransferNotifications(live, live::foreground))
 * }
 * ```
 *
 * La pillola dentro l'app resta quella di `FluidTransferActivity` (engine-ui); **non** si specchia anche fuori
 * (`mirrorOutside`) con lo stesso trasferimento, se no fuori le notifiche sarebbero due.
 *
 * @param live dove pubblicare e chiudere l'attività: `FluidNotify.get(context).liveUpdates`.
 * @param foreground la notifica del servizio in primo piano per un'attività: `FluidLiveUpdates.foreground`.
 * @param phrases le parole. Di serie (F8.53) quelle della lingua del processo ([FluidLanguage.current]) quando la notifica
 *   nasce: italiano su un telefono (o un'app) in italiano, inglese in tutti gli altri casi.
 * @param open dove porta il tocco sulla notifica (un indirizzo dell'app), o null per aprire l'app.
 * @param controls chi riceve «Pausa» e «Annulla»: di serie la coda dell'app ([FluidTransfers.from]).
 */
class LiveTransferNotifications(
  private val live: FluidLiveUpdateSink,
  private val foreground: (FluidLiveUpdate, Int) -> Notification,
  private val phrases: TransferNotificationPhrases = TransferNotificationPhrases.of(FluidLanguage.current),
  private val open: String? = null,
  private val controls: (Context) -> FluidTransferControls = { FluidTransfers.from(it) },
) : FluidTransferNotifications {
  /** Quando e' cominciato il giro di adesso: l'esito conta solo quelli finiti da li' in poi. */
  @Volatile private var roundStartedAt: Long? = null

  override fun foregroundInfo(context: Context, overview: FluidTransferOverview): ForegroundInfo {
    if (roundStartedAt == null) roundStartedAt = System.currentTimeMillis()
    val update = overview.foundationToLiveUpdate(controls(context), phrases, open)
    val notification = foreground(update, NotificationId)
    return if (Build.VERSION.SDK_INT >= 29) {
      ForegroundInfo(NotificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
      ForegroundInfo(NotificationId, notification)
    }
  }

  override fun finished(context: Context, overview: FluidTransferOverview) {
    val since = roundStartedAt ?: return
    roundStartedAt = null
    live.finish(UpdateId, foundationFluidTransferOutcome(overview, since, phrases))
  }

  companion object {
    /** L'id dell'attività viva dei trasferimenti: lo stesso della pillola (`FluidTransferActivityId` di engine-ui). */
    const val UpdateId: String = FluidTransferLiveUpdateId

    /** L'id della notifica del servizio in primo piano, lo stesso della notifica semplice. */
    const val NotificationId: Int = SimpleTransferNotifications.NotificationId
  }
}

/** Converte la coda in un’attività viva. Rimanda a [foundationToLiveUpdate] in engine-foundation. */
@Deprecated(
  "Usa toLiveUpdate di engine-foundation.",
  ReplaceWith("this.toLiveUpdate(controls, phrases, open)", "dev.antigravity.fluidengine.foundation.transfer.live.toLiveUpdate"),
)
fun FluidTransferOverview.toLiveUpdate(
  controls: FluidTransferControls,
  phrases: TransferNotificationPhrases = TransferNotificationPhrases.of(FluidLanguage.current),
  open: String? = null,
): FluidLiveUpdate = foundationToLiveUpdate(controls, phrases, open)

/** Converte l’esito di un giro della coda. Rimanda a [foundationFluidTransferOutcome] in engine-foundation. */
@Deprecated(
  "Usa fluidTransferOutcome di engine-foundation.",
  ReplaceWith(
    "fluidTransferOutcome(overview, sinceMillis, phrases)",
    "dev.antigravity.fluidengine.foundation.transfer.live.fluidTransferOutcome",
  ),
)
fun fluidTransferOutcome(
  overview: FluidTransferOverview,
  sinceMillis: Long,
  phrases: TransferNotificationPhrases = TransferNotificationPhrases.of(FluidLanguage.current),
): FluidLiveOutcome = foundationFluidTransferOutcome(overview, sinceMillis, phrases)
