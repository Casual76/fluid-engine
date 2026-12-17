package dev.antigravity.fluidengine.foundation.transfer.live

import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.live.FluidLiveAction
import dev.antigravity.fluidengine.foundation.live.FluidLiveKind
import dev.antigravity.fluidengine.foundation.live.FluidLiveOutcome
import dev.antigravity.fluidengine.foundation.live.FluidLiveUpdate
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState

/** L’identificatore di serie dell’attività viva dei trasferimenti, usato anche dalla pillola. */
const val FluidTransferLiveUpdateId: String = "transfers"

/**
 * La chiave del tasto «Pausa» della notifica viva dei trasferimenti (F8.80, E-52): [FluidLiveAction.key] di quel comando.
 * Chi vuole togliere o riconoscere il tasto la confronta con questa, senza scrivere la stringa a mano.
 */
const val FluidTransferPauseKey: String = "pause"

/** La chiave del tasto «Annulla» della notifica viva dei trasferimenti (F8.80, E-52): vedi [FluidTransferPauseKey]. */
const val FluidTransferCancelKey: String = "cancel"

/**
 * La coda come attività viva: il trasferimento in corso (o «Pampa Notes 2.4 e altri 2»), «12,4 MB di 48 MB · ancora 17 s»
 * o il perche' dell'attesa, l'avanzamento di tutto quello che e' in giro, «Pausa» e «Annulla» su quello in corso. Pura.
 *
 * F8.80 (E-52): i due tasti ci sono **solo se il lavoro li ammette**, come nella pagina dei trasferimenti e nella pillola:
 * «Pausa» se [dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem.canPause], «Annulla» se
 * [dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem.canCancel]. Uno spostamento che non si ferma a metà
 * non ha «Pausa»; un'operazione che, cominciata, va finita non ha «Annulla»; se non ammette né l'una né l'altro la
 * notifica non ha tasti. Le chiavi sono [FluidTransferPauseKey] e [FluidTransferCancelKey].
 *
 * F8.36: anche la coda di un'app con le operazioni sui file («Estrazione · 3 di 12 file · …»), la frase d'attesa dell'app
 * («Non sei a casa») e, quando non c'e' altro in giro, quella che aspetta la persona («Copia · Serve una scelta»). Le
 * parole sono quelle di [TransferNotificationPhrases.text].
 *
 * F8.111 (E-81 di Pampa Archive): un lavoro che aspetta la persona non è in pausa: la notifica dice «Copia · Serve una
 * scelta», non «In pausa · Copia · Serve una scelta».
 *
 * @param controls i comandi da chiamare quando si tocca «Pausa» o «Annulla».
 * @param phrases le parole della notifica. Di serie (F8.53) quelle della lingua del processo ([FluidLanguage.current]):
 *   italiano su un telefono in italiano, inglese altrimenti.
 * @param open l’indirizzo dell’app da aprire al tocco della notifica.
 */
fun FluidTransferOverview.toLiveUpdate(
  controls: FluidTransferControls,
  phrases: TransferNotificationPhrases = TransferNotificationPhrases.of(FluidLanguage.current),
  open: String? = null,
): FluidLiveUpdate {
  val item = running ?: active.firstOrNull() ?: attention.firstOrNull()
  val count = active.size + attention.size
  val title = when {
    item == null -> phrases.title
    count > 1 -> "${item.title} ${phrases.andOthers(count - 1)}"
    else -> item.title
  }
  val text = item?.let(phrases::text)
  val actions = if (item != null && item.state == FluidTransferState.Running) {
    listOfNotNull(
      if (item.canPause) FluidLiveAction(phrases.pause, { controls.pause(item.id) }, key = FluidTransferPauseKey) else null,
      if (item.canCancel) {
        FluidLiveAction(phrases.cancel, { controls.cancel(item.id) }, destructive = true, key = FluidTransferCancelKey)
      } else {
        null
      },
    )
  } else {
    emptyList()
  }
  return FluidLiveUpdate(
    id = FluidTransferLiveUpdateId,
    kind = FluidLiveKind.Transfer,
    title = title,
    text = text,
    progress = progress,
    paused = running == null && item?.state?.attention != true,
    actions = actions,
    open = open,
    attention = running == null && item?.state?.attention == true,
  )
}

/**
 * L'esito di un giro della coda per l'attività viva: non riuscito se uno finito da [sinceMillis] non e' riuscito (col
 * suo nome e il motivo), riuscito se almeno uno e' arrivato, in silenzio se non e' finito niente (aspetta o e' in pausa:
 * lo dice la pagina). Pura.
 *
 * F8.36: un'operazione si nomina («Estrazione completata: Vacanze.zip», non «Vacanze.zip scaricato»), e un esito da
 * controllare ([FluidTransferState.Review]) finito nel giro non passa per riuscito: «Da controllare: Foto». Di serie
 * (F8.53) le parole della lingua del processo ([FluidLanguage.current]).
 */
fun fluidTransferOutcome(
  overview: FluidTransferOverview,
  sinceMillis: Long,
  phrases: TransferNotificationPhrases = TransferNotificationPhrases.of(FluidLanguage.current),
): FluidLiveOutcome {
  val ended = overview.items.filter { (it.finishedAtMillis ?: Long.MIN_VALUE) >= sinceMillis }
  val failed = ended.firstOrNull { it.state == FluidTransferState.Failed }
  val review = ended.firstOrNull { it.state == FluidTransferState.Review }
  val done = ended.filter { it.state == FluidTransferState.Completed }
  return when {
    failed != null -> FluidLiveOutcome.failed(phrases.failed(failed))
    review != null -> FluidLiveOutcome.failed(phrases.operationOutcome(review.title, phrases.review))
    done.size == 1 -> FluidLiveOutcome.succeeded(phrases.done(done[0]))
    done.isNotEmpty() -> FluidLiveOutcome.succeeded(phrases.doneMany(done.size))
    else -> FluidLiveOutcome.Silent
  }
}
