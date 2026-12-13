package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

// R38 · P-35 · Il cliente di `assist_images` per le app (Fluid Keyboard):
// - `fetchImage(resultId, itemId)`: chiede l'immagine intera in modo `once` (`images_fetch`), poi l'app la legge una
//   volta con `AiAssistResultReader` (SHA-256), la copia nella sua cache e chiama `releaseResults`;
// - `imageEditStatusFor(resultId, itemId)`: ritrova la modifica di un'immagine se la tastiera e' morta prima di
//   ricevere `edit_started` (V2-3, prova 30).

/**
 * R38 · P-35 § 5 · Chiede a PampAI l'immagine intera di `(resultId, itemId)` ricevuta in un evento `images`.
 *
 * PampAI scarica dal sito d'origine (web, al piu' 20 s) o chiede la consegna alla galleria (al piu' 60 s, con
 * `withoutLocation`), ricodifica senza EXIF/GPS e consegna un riferimento P-31a in modo `once`.
 * Senza `assist_images` (PampAI vecchia) torna [AiAssistImageFetchResult.Failed] con `needs_update` (`needs = [images]`).
 */
suspend fun AiAssistClient.fetchImage(resultId: String, itemId: String): AiAssistImageFetchResult = try {
  withFeature(AiAssistFeatures.Images) { _, connection ->
    val result = CompletableDeferred<AiAssistImageFetchResult>()
    val reply = connection.call(
      AiAssistImages.MethodFetch,
      AiAssistImagesWire.fetchRequest(resultId, itemId),
      onBatch = { batch ->
        AiAssistImagesWire.fetchResultOf(batch)?.let { result.complete(it) }
      },
      onHostDied = {
        result.complete(AiAssistImageFetchResult.Failed(AiAssistError(AiAssistError.Interrupted)))
      },
    )
    val body = (reply as? AiAssistReply.Ok)?.json
    val error = if (reply is AiAssistReply.Ok) AiAssistProtocol.errorOf(body) else reply.error()
    if (error != null) return@withFeature AiAssistImageFetchResult.Failed(error)
    withTimeoutOrNull(60_000L + config.graceMillis) { result.await() }
      ?: AiAssistImageFetchResult.Failed(AiAssistError(AiAssistError.Timeout))
  }
} catch (e: AiAssistException) {
  AiAssistImageFetchResult.Failed(e.error)
}

/**
 * R38 · P-35 § 6 (V2-3, prova 30) · Ritrova lo stato della modifica piu' recente su `(resultId, itemId)` per questa
 * app (per esempio quando la tastiera muore prima di ricevere l'evento `edit_started`).
 */
suspend fun AiAssistClient.imageEditStatusFor(resultId: String, itemId: String): AiAssistImageEditProgress = try {
  withFeature(AiAssistFeatures.ImageEdit) { _, connection ->
    val reply = connection.call(
      AiAssistImageEdit.MethodStatus,
      AiAssistImageEditWire.statusRequestForSource(resultId, itemId),
    )
    if (reply !is AiAssistReply.Ok) AiAssistImageEditProgress("", known = false, error = reply.error())
    else AiAssistImageEditWire.progressOf("", reply.json)
  }
} catch (e: AiAssistException) {
  AiAssistImageEditProgress("", known = false, error = e.error)
}
