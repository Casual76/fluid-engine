package dev.antigravity.fluidengine.ai.bridge.assist

import android.app.Activity
import android.content.Intent
import androidx.core.net.toUri
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive

// R38 · P-32 · Il cliente della modifica delle foto, per le app (MyCloud Gallery, Fluid Keyboard): `editImage`,
// `observeImageEdit`, `imageEditStatus`, `cancelImageEdit`, `releaseImageEdit`. Il risultato si legge con
// `AiAssistResultReader` (P-31a), che ricalcola lo SHA-256.

/** Ogni quanto, se PampAI tace, il cliente chiede lo stato di una modifica che segue (PampAI morta, un invio perso). */
internal const val ImageEditIdleMillis = 5_000L

/** Una modifica avviata da questo cliente: lo stato dagli invii di PampAI e gli indirizzi della foto e della maschera. */
internal class AiAssistImageEditLive(val opId: String, val handles: List<AiAssistAttachmentHandle>) {
  val state = MutableStateFlow(AiAssistImageEditProgress(opId, accepted = true, phase = AiAssistImageEdit.PhaseAccepted))

  fun update(batch: String) {
    synchronized(this) {
      val next = AiAssistImageEditWire.fold(state.value, batch)
      // La foto ricevuta e controllata: gli indirizzi si chiudono (il permesso si toglie). Lo stesso a modifica finita.
      if (next.receivedBytes != null || next.finished) close()
      state.value = next
    }
  }

  fun close() { handles.forEach { runCatching { it.close() } } }
}

/**
 * R38 · P-32 · **Manda una modifica** a PampAI. Nell'ordine:
 * - una sorgente della cartella sicura (`AiAssistFileSource.sensitive`) si rifiuta **qui**, senza creare l'indirizzo
 *   (`file_sensitive`): una foto nascosta non passa mai;
 * - la negoziazione: senza il 5 e `assist_image_edit` (un PampAI di prima) **nessun indirizzo** e niente mandato:
 *   `needs_update` con `needs = [image_edit]` («Aggiorna PampAI»);
 * - gli indirizzi usa e getta della foto e della maschera (sola lettura, solo per PampAI, una lettura, 60 s);
 * - `image_edit`, sempre con `history: none`.
 *
 * Torna [AiAssistImageEditStart.Started] (la si segue con [observeImageEdit]; smettere di seguirla non la ferma) o
 * [AiAssistImageEditStart.Refused] (gli indirizzi si chiudono subito). Un doppione (lo stesso `opId`) e' `Started` con
 * `duplicate`: PampAI non la rifa'. **Mai** una modifica nuova da sola: un esito incerto si chiede con [imageEditStatus].
 */
suspend fun AiAssistClient.editImage(request: AiAssistImageEditRequest): AiAssistImageEditStart {
  val opId = request.opId
  if (request.image.source.sensitive || request.mask?.source?.sensitive == true) {
    runCatching { request.image.source.close() }
    runCatching { request.mask?.source?.close() }
    return AiAssistImageEditStart.Refused(opId, AiAssistError(AiAssistError.FileSensitive))
  }
  return try {
    withFeature(AiAssistFeatures.ImageEdit) { host, connection ->
      val handles = ArrayList<AiAssistAttachmentHandle>()
      try {
        val image = offerForImageEdit(request.image.source, host).also { handles += it }
        val mask = request.mask?.let { offerForImageEdit(it.source, host).also { h -> handles += h } }
        val live = AiAssistImageEditLive(opId, handles)
        val reply = connection.call(AiAssistImageEdit.MethodEdit, AiAssistImageEditWire.request(request, image.uri, mask?.uri), onBatch = { live.update(it) })
        val body = (reply as? AiAssistReply.Ok)?.json
        val error = if (reply is AiAssistReply.Ok) AiAssistProtocol.errorOf(body) else reply.error()
        if (error != null) {
          live.close()
          return@withFeature AiAssistImageEditStart.Refused(opId, error)
        }
        if (body?.get("duplicate")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } == "true") {
          live.close()
          imageEdits.remove(opId)
          return@withFeature AiAssistImageEditStart.Started(opId, duplicate = true)
        }
        imageEdits[opId] = live
        AiAssistImageEditStart.Started(opId)
      } catch (e: AiAssistAttachmentRefused) {
        handles.forEach { runCatching { it.close() } }
        AiAssistImageEditStart.Refused(opId, e.error)
      } catch (e: Exception) {
        handles.forEach { runCatching { it.close() } }
        throw e
      }
    }
  } catch (e: AiAssistException) {
    runCatching { request.image.source.close() }
    runCatching { request.mask?.source?.close() }
    AiAssistImageEditStart.Refused(opId, e.error)
  }
}

/**
 * Segue la modifica fino al risultato o all'errore. Dopo `delivery_timeout` il flusso si chiude.
 * Richiedere `imageEditStatus(opId)` con lo stesso identificativo per ritrovare la foto quando è pronta.
 * Non proporre «Riprova». Un cliente R38 non riconosce questo motivo e mostra ancora «Riprova».
 * Aggiornare le app insieme a PampAI per evitare una seconda spesa.
 *
 * Per una modifica avviata da questo cliente riceve gli stati da PampAI. Dopo la ricreazione dell'app
 * chiede lo stato fino alla fine del lavoro. PampAI riconsegna il risultato con un permesso nuovo.
 */
fun AiAssistClient.observeImageEdit(opId: String): Flow<AiAssistImageEditProgress> = flow {
  // La foto può essere già pronta anche se è mancata la ricevuta finale. Verificare una volta
  // prima di mostrare un errore che suggerirebbe di rifare un lavoro a pagamento.
  suspend fun checked(state: AiAssistImageEditProgress): AiAssistImageEditProgress {
    if (!state.spent || (state.error?.code != AiAssistError.NoSpace && state.error?.code != AiAssistError.Interrupted)) return state
    return imageEditStatus(opId).takeIf { it.opId == opId && it.done } ?: state
  }
  val live = imageEdits[opId]
  if (live != null) {
    var current = live.state.value
    emit(checked(current))
    while (!current.finished) {
      // Gli invii di PampAI; se tacciono per un po' (PampAI morta, un invio perso), lo stato chiesto di nuovo.
      val next = withTimeoutOrNull(ImageEditIdleMillis) { live.state.first { it != current } }
      if (next == null) {
        val polled = imageEditStatus(opId)
        if (polled.finished) synchronized(live) { if (!live.state.value.finished) live.state.value = polled }
      }
      val now = live.state.value
      if (now != current) { current = now; emit(checked(now)) }
    }
    return@flow
  }
  var wait = 250L
  while (true) {
    val s = imageEditStatus(opId)
    emit(checked(s))
    if (s.finished || !s.known) break
    delay(wait)
    wait = (wait * 2).coerceAtMost(5_000L)
  }
}

/**
 * R38 · P-32 · Lo stato di una modifica **adesso** (`image_edit_status`), dal suo `opId`: dopo una caduta dell'app o di
 * PampAI. Se e' finita col risultato, PampAI ridà il permesso per il resto della sua ora. [AiAssistImageEditProgress.known]
 * falso: PampAI non la conosce (mai presa, niente speso).
 */
suspend fun AiAssistClient.imageEditStatus(opId: String): AiAssistImageEditProgress = call(opId, AiAssistImageEdit.MethodStatus)

/**
 * R39 · P-113. Serve un'[Activity] in primo piano sul thread principale. La tastiera è un servizio e deve
 * passare da una propria attività d'appoggio. Senza attività resta la notifica. Rilegge lo stato dalla connessione
 * verificata e apre solo il foglio ancora atteso di quella PampAI. [requestCode] permette ad Android di comunicare
 * a PampAI il pacchetto del chiamante. Il risultato dell'attività non concede il sì, che resta in PampAI.
 * Se l'indirizzo è assente, scaduto o non si può aprire, torna false e resta disponibile la notifica.
 */
suspend fun AiAssistClient.openImageEditConfirmation(
  activity: Activity,
  progress: AiAssistImageEditProgress,
  requestCode: Int = 0,
): Boolean {
  if (!progress.awaitingConfirmation || progress.finished || requestCode !in 0..65535 || !AiAssistDictation.validOpId(progress.opId)) return false
  val uri = AiAssistImageEdit.validConfirmUri(progress.confirmUri) ?: return false
  return try {
    val verified = withFeature(AiAssistFeatures.ImageEdit) { host, connection ->
      val reply = connection.call(AiAssistImageEdit.MethodStatus, AiAssistImageEditWire.statusRequest(progress.opId))
      val current = AiAssistImageEditWire.progressOf("", (reply as? AiAssistReply.Ok)?.json)
      host.takeIf { current.known && current.accepted && current.opId == progress.opId && current.confirmUri == uri }
    } ?: return false
    if (activity.isFinishing || activity.isDestroyed || host() != verified) return false
    // Nessun Intent dal filo. Con startActivityForResult PampAI può verificare callingPackage.
    val intent = Intent(Intent.ACTION_VIEW, uri.toUri()).setPackage(verified.packageName)
    activity.startActivityForResult(intent, requestCode)
    true
  } catch (_: Exception) {
    false
  }
}

/**
 * R38 · P-32 · **Annulla** una modifica: prima che PampAI l'abbia presa non parte piu' (PampAI se lo ricorda: «annullata
 * prima dell'accettazione», niente speso); dopo, PampAI smette, cancella la sua copia e il risultato. Lo stato dice se
 * era stata presa e se e' stata spesa. Da chiamare anche quando la foto viene nascosta o l'AppLock si chiude.
 */
suspend fun AiAssistClient.cancelImageEdit(opId: String): AiAssistImageEditProgress {
  imageEdits[opId]?.close()
  return call(opId, AiAssistImageEdit.MethodCancel).also { p -> imageEdits[opId]?.let { it.state.value = p } }
}

/**
 * Chiamare a lavoro finito dopo aver copiato o scartato la foto. Durante il lavoro non libera nulla
 * e va richiamato alla fine. Restituisce `true` se PampAI ha risposto senza errori, anche con zero rilasci.
 * Quando rilascia il risultato, PampAI toglie il permesso e cancella il file.
 * Per interrompere il lavoro usare [cancelImageEdit].
 */
suspend fun AiAssistClient.releaseImageEdit(opId: String): Boolean = try {
  withFeature(AiAssistFeatures.ImageEdit) { _, connection ->
    val reply = connection.call(AiAssistImageEdit.MethodRelease, AiAssistImageEditWire.statusRequest(opId))
    // Un rilascio anticipato non deve chiudere gli indirizzi in lettura o perdere gli eventi.
    val live = imageEdits[opId]
    val released = ((reply as? AiAssistReply.Ok)?.json?.get("released") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
    if (live != null && (released > 0 || live.state.value.finished) && imageEdits.remove(opId, live)) live.close()
    reply is AiAssistReply.Ok && AiAssistProtocol.errorOf(reply.json) == null
  }
} catch (e: AiAssistException) {
  false
}

private suspend fun AiAssistClient.call(opId: String, method: String): AiAssistImageEditProgress = try {
  withFeature(AiAssistFeatures.ImageEdit) { _, connection ->
    val reply = connection.call(method, AiAssistImageEditWire.statusRequest(opId))
    if (reply !is AiAssistReply.Ok) AiAssistImageEditProgress(opId, error = reply.error())
    else AiAssistImageEditWire.progressOf(opId, reply.json)
  }
} catch (e: AiAssistException) {
  AiAssistImageEditProgress(opId, error = e.error)
}
