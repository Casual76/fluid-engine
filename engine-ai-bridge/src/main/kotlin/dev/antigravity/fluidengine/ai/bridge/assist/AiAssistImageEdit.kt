package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

// R38 · P-32 · `assist_image_edit` v1: la modifica delle foto, con la maschera (proposta § P-32, Allegato A). Qui i tipi
// comuni: le costanti, i limiti, la richiesta dell'app, cio' che l'app vede (stato, risultato, blocco di `assist_scope`),
// i pezzi che PampAI riempie (il servizio, lo spazio, il lavoro accelerato) e le ricevute durevoli. L'ospite e' in
// `AiAssistImageEditHost.kt`, il filo in `AiAssistImageEditWire.kt`, il cliente in `AiAssistImageEditClient.kt`, le
// immagini (intestazioni, maschera, ritaglio e ricomposizione) in `AiAssistImageEditImaging.kt`.

/**
 * R38 · P-32 · Le costanti della modifica delle foto: i metodi del ponte, le fasi, i costi, i modi della maschera, i motivi
 * e le **azioni** dei tasti per gli errori ([actionFor], Allegato A § 5 e § 7).
 */
object AiAssistImageEdit {
  /** La versione del blocco `imageEdit` (negoziazione e `assist_scope`). */
  const val Version = 1

  const val MethodEdit = "image_edit"
  const val MethodStatus = "image_edit_status"
  const val MethodCancel = "image_edit_cancel"
  const val MethodRelease = "image_edit_release"

  /** L'istruzione dell'utente: da 1 a 1.000 caratteri, senza caratteri di controllo. */
  const val MaxInstructionChars = 1_000

  // Le fasi (gli eventi `phase` e lo stato).
  const val PhaseAccepted = "accepted"
  const val PhaseReceiving = "receiving"
  const val PhaseConfirming = "confirming"
  const val PhaseQueued = "queued"
  const val PhaseEditing = "editing"
  const val PhaseDelivering = "delivering"

  // Gli stati della ricevuta durevole ([AiAssistImageEditReceipt.state]).
  /** Presa: PampAI legge la foto, aspetta il sì o il posto. Dopo un riavvio: `interrupted` senza spesa. */
  const val StateAccepted = "accepted"

  /** Il lavoro accelerato e' chiesto ad Android, non ancora partito. Dopo un riavvio: `interrupted` senza spesa. */
  const val StateScheduled = "scheduled"

  /** Scritto prima della rete. Al riavvio si recupera la foto indicizzata, altrimenti `interrupted` con spesa. */
  const val StateEditing = "editing"

  /** Finita col risultato (pubblicato nel provider dei risultati). */
  const val StateDone = "done"

  /** Finita con un errore ([AiAssistImageEditReceipt.outcome]). */
  const val StateFailed = "failed"

  // Il costo del modello che PampAI userebbe adesso (`unknown` si tratta come `paid`).
  const val CostFree = "free"
  const val CostPaid = "paid"
  const val CostUnknown = "unknown"

  // I modi della maschera nella ricevuta del risultato.
  const val MaskNative = "native"
  const val MaskComposited = "composited"

  // Da dove viene la maschera (solo per i contatori di PampAI; al modello non va).
  const val OriginBrush = "brush"
  const val OriginAuto = "auto"
  const val OriginMixed = "mixed"

  /** L'uscita del formato dell'originale (una HEIC, una WebP tornano JPEG; un PNG torna PNG). */
  const val OutputSame = "same"

  // I motivi.
  /** `file_unsupported`: la maschera e' illeggibile o non e' un PNG. */
  const val ReasonMask = "mask"

  /** `file_unsupported`: la maschera ha proporzioni diverse dalla foto (oltre lo 0,5%). */
  const val ReasonMaskSize = "mask_size"

  /** `failed`: nessun pixel da cambiare, prima di chiamare il servizio. */
  const val ReasonMaskEmpty = "mask_empty"

  /** `image_no_result`: la risposta ha proporzioni diverse dal ritaglio (oltre il 2%): non si ricompone a caso. */
  const val ReasonMisaligned = "misaligned"

  /** `file_too_large`: la foto (o la maschera) ha troppi pixel (oltre 50 MP o 12.000 px di lato), non troppi byte. */
  const val ReasonPixels = "pixels"

  /** `file_too_large`: la memoria del telefono non basta per lavorare la foto. Niente speso. */
  const val ReasonMemory = "memory"

  /**
   * `failed`: il modello scelto in PampAI e' cambiato dopo l'accettazione (ora a pagamento, o un altro servizio) e il sì
   * non vale piu' (A2). Chiusa prima della rete, senza spesa: si riprova, e PampAI richiede il sì.
   */
  const val ReasonModelChanged = "model_changed"

  /** La ricevuta prima dell'invio non è stata salvata. Il servizio non è stato chiamato. */
  const val ReasonNotSent = "not_sent"

  /** Il servizio ha già risposto, ma la consegna locale non è finita in 60 secondi. Verificare lo stato
   * dello stesso lavoro. Un nuovo invio potrebbe costare una seconda volta. */
  const val ReasonDeliveryTimeout = "delivery_timeout"

  /** `failed`: la zona non si ritaglia nelle proporzioni che il modello accetta. Chiusa prima della rete. */
  const val ReasonCropAspect = "crop_aspect"

  /** I motivi che passano dall'ospite all'app: gli altri (la frase di un servizio) non escono mai. */
  internal val Reasons: Set<String> = setOf(ReasonMask, ReasonMaskSize, ReasonMaskEmpty, ReasonMisaligned, ReasonPixels, ReasonMemory, ReasonModelChanged, ReasonNotSent, ReasonCropAspect, ReasonDeliveryTimeout)

  // Le azioni dei tasti accanto all'errore ([actionFor]).
  /** «Apri PampAI»: scegliere un modello, spegnere «Solo gratuiti», aggiungere una chiave, liberare spazio. */
  const val ActionOpen = AiAssistEntry.ActionOpen

  /** «Aggiorna PampAI». */
  const val ActionUpdate = AiAssistEntry.ActionUpdate

  /** «Installa PampAI». */
  const val ActionInstall = AiAssistEntry.ActionInstall

  /** Il foglio del sì: `AiAssistClient.consentIntent(error.needs)`. */
  const val ActionConsent = "consent"

  /** «Riprova» (dopo `retryAfterMillis`, se c'e'): la stessa modifica, con un `opId` nuovo, solo se l'utente lo tocca. */
  const val ActionRetry = "retry_edit"

  /**
   * Il tasto da mostrare accanto a [error] (Allegato A § 3.8, § 5 e § 7): `image_free_only`, `image_no_model`,
   * `not_ready` e `no_space` aprono PampAI; `needs_update` aggiorna; `not_installed` installa; `consent_required` apre il
   * foglio del sì; `image_no_result`, `busy`, `limit_reached`, `timeout`, `interrupted` e `failed` (non per una maschera
   * vuota o sbagliata) riprovano. Per [ReasonDeliveryTimeout] si rilegge lo stato senza proporre un nuovo invio.
   * Null: nessun tasto (`image_refused`: si cambia l'istruzione; `not_authorized`;
   * `file_sensitive`; `cancelled`).
   */
  fun actionFor(error: AiAssistError): String? = when (error.code) {
    AiAssistError.ImageFreeOnly, AiAssistError.ImageNoModel, AiAssistError.NotReady, AiAssistError.NoSpace, AiAssistError.PriceUnknownWithCap -> ActionOpen
    AiAssistError.NeedsUpdate -> ActionUpdate
    AiAssistError.NotInstalled -> ActionInstall
    AiAssistError.ConsentRequired -> ActionConsent
    AiAssistError.Timeout -> if (error.reason == ReasonDeliveryTimeout) null else ActionRetry
    AiAssistError.ImageNoResult, AiAssistError.Busy, AiAssistError.LimitReached, AiAssistError.Interrupted ->
      ActionRetry
    AiAssistError.Failed -> when (error.reason) {
      ReasonModelChanged, ReasonNotSent -> ActionRetry
      in Reasons -> null
      else -> ActionRetry
    }
    else -> null
  }

  private val random = SecureRandom()

  /** Un identificativo nuovo per una modifica: 128 bit a caso (22 caratteri). */
  fun newOpId(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also { random.nextBytes(it) })

  /** Un indirizzo nuovo per una sola attesa. Il gettone casuale non contiene né l'opId né dati della foto. */
  fun newConfirmUri(): String = "pampai://image-edit/confirm/${newOpId()}"

  private val confirmation = Regex("pampai://image-edit/confirm/[A-Za-z0-9_-]{22}")
  internal fun validConfirmUri(value: String?): String? = value?.takeIf { confirmation.matches(it) }

  /** La chiave della ricevuta: l'impronta di pacchetto e identificativo (come la dettatura). */
  internal fun receiptKey(packageName: String, opId: String): String = AiAssistDictation.receiptKey("image_edit|$packageName", opId)

  /** L'istruzione ripulita: senza caratteri di controllo, gli spazi stretti, al piu' una riga vuota. */
  internal fun cleanInstruction(text: String): String =
    text.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ').replace(Control, "").replace(Regex("[ \\u00A0]+"), " ")
      .replace(Regex("\\n{3,}"), "\n\n").trim()

  private val Control = Regex("[\\p{Cc}\\p{Cf}&&[^\\n]]")
}

/**
 * R38 · P-32 · I numeri della modifica delle foto (Allegato A § 4, decisione A5), a parte da [AiAssistLimits] perche' il
 * pezzo li porta con se' (PampAI e le prove li cambiano qui):
 *
 * @param maxBytes la foto in arrivo (20 MiB); [maxPixels] i suoi pixel (50 MP) e [maxLongSide] il lato lungo (12.000).
 * @param maskMaxBytes la maschera (4 MiB, e gli stessi 50 MP).
 * @param outputMaxBytes il risultato (20 MiB): un PNG che li supererebbe esce JPEG (qualita' 95, `recompressed`).
 * @param maxOutputPixels con la maschera il risultato ha la misura dell'originale fino a qui (16 MP); oltre, l'originale si
 *   riduce (P-32 § 8). E' **anche il tetto della decodifica**: foto e maschera si leggono gia' ridotte di potenze di due
 *   finche' ci stanno (`inSampleSize`), quindi una foto da 50 MP (8000×6000) si lavora a 4000×3000 (12 MP, 48 MB ARGB) e
 *   mai a piena misura. Il calcolo della memoria di picco e' nella scheda `moduli/ai-bridge.md`.
 * @param running le modifiche in corso **in tutto** (1, preso dopo il sì); [queuePerApp] e [queueTotal] quelle in coda
 *   (1 e 2), per non piu' di [queueMillis] (60 s, contati da dopo il sì).
 * @param perMinute le partenze per app in un minuto (6); [perDay] in 24 ore (30, PampAI lo cambia per app:
 *   [AiAssistImageEditCapabilities.perDay]).
 * @param transferMillis la lettura di foto e maschera (60 s); [editMillis] la chiamata al servizio (120 s); [deliverMillis]
 *   la vita del risultato (1 ora: e' pagato); [confirmMillis] l'attesa del sì (120 s, fuori dalle fasi).
 * @param workStartMillis quanto si aspetta che Android faccia partire il lavoro accelerato (10 s): oltre, `busy` senza spesa.
 * @param receiptMillis quanto restano le ricevute senza contenuto (24 ore), per i doppioni dopo un riavvio.
 */
data class AiAssistImageEditLimits(
  val maxBytes: Long = 20L * 1024 * 1024,
  val maxPixels: Long = 50_000_000L,
  val maxLongSide: Int = 12_000,
  val maskMaxBytes: Long = 4L * 1024 * 1024,
  val outputMaxBytes: Long = 20L * 1024 * 1024,
  val maxOutputPixels: Long = 16_000_000L,
  val running: Int = 1,
  val queuePerApp: Int = 1,
  val queueTotal: Int = 2,
  val queueMillis: Long = 60_000L,
  val perMinute: Int = 6,
  val perDay: Int = 30,
  val transferMillis: Long = 60_000L,
  val editMillis: Long = 120_000L,
  val deliverMillis: Long = 3_600_000L,
  val confirmMillis: Long = 120_000L,
  val workStartMillis: Long = 10_000L,
  val receiptMillis: Long = 86_400_000L,
  /** R38 · P-35 (H2): al piu' 3 modifiche della tastiera senza sì in 5 minuti; dalla quarta chiede il sì. */
  val keyboardBurstCount: Int = 3,
  val keyboardBurstWindowMillis: Long = 300_000L,
) {
  /** La firma di P-32 (18 parametri), senza i limiti di raffica H2: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    maxBytes: Long = 20L * 1024 * 1024,
    maxPixels: Long = 50_000_000L,
    maxLongSide: Int = 12_000,
    maskMaxBytes: Long = 4L * 1024 * 1024,
    outputMaxBytes: Long = 20L * 1024 * 1024,
    maxOutputPixels: Long = 16_000_000L,
    running: Int = 1,
    queuePerApp: Int = 1,
    queueTotal: Int = 2,
    queueMillis: Long = 60_000L,
    perMinute: Int = 6,
    perDay: Int = 30,
    transferMillis: Long = 60_000L,
    editMillis: Long = 120_000L,
    deliverMillis: Long = 3_600_000L,
    confirmMillis: Long = 120_000L,
    workStartMillis: Long = 10_000L,
    receiptMillis: Long = 86_400_000L,
  ) : this(maxBytes, maxPixels, maxLongSide, maskMaxBytes, outputMaxBytes, maxOutputPixels, running, queuePerApp, queueTotal, queueMillis, perMinute, perDay, transferMillis, editMillis, deliverMillis, confirmMillis, workStartMillis, receiptMillis, 3, 300_000L)

  /** La `copy` di P-32 (18 parametri): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    maxBytes: Long = this.maxBytes,
    maxPixels: Long = this.maxPixels,
    maxLongSide: Int = this.maxLongSide,
    maskMaxBytes: Long = this.maskMaxBytes,
    outputMaxBytes: Long = this.outputMaxBytes,
    maxOutputPixels: Long = this.maxOutputPixels,
    running: Int = this.running,
    queuePerApp: Int = this.queuePerApp,
    queueTotal: Int = this.queueTotal,
    queueMillis: Long = this.queueMillis,
    perMinute: Int = this.perMinute,
    perDay: Int = this.perDay,
    transferMillis: Long = this.transferMillis,
    editMillis: Long = this.editMillis,
    deliverMillis: Long = this.deliverMillis,
    confirmMillis: Long = this.confirmMillis,
    workStartMillis: Long = this.workStartMillis,
    receiptMillis: Long = this.receiptMillis,
  ): AiAssistImageEditLimits = AiAssistImageEditLimits(maxBytes, maxPixels, maxLongSide, maskMaxBytes, outputMaxBytes, maxOutputPixels, running, queuePerApp, queueTotal, queueMillis, perMinute, perDay, transferMillis, editMillis, deliverMillis, confirmMillis, workStartMillis, receiptMillis, keyboardBurstCount, keyboardBurstWindowMillis)
}

// ── l'app (MyCloud Gallery, Fluid Keyboard) ───────────────────────────────────────────────────────────────────

/**
 * R38 · P-32 · Un file della richiesta (la foto o la maschera): la sorgente (offerta a PampAI come un indirizzo usa e getta,
 * F9.13), il MIME e il peso **dichiarati**, e la misura della foto **come si vede** (orientamento gia' applicato). PampAI
 * rilegge tutto dai byte: non si fida di quello che si dichiara qui.
 */
class AiAssistImageEditInput(
  val source: AiAssistFileSource,
  val mime: String,
  val size: Long,
  val width: Int,
  val height: Int,
) {
  override fun toString(): String = "AiAssistImageEditInput(size=$size, ${width}x$height)"
}

/**
 * R38 · P-32 · **Una modifica chiesta dall'app** (`AiAssistClient.editImage`): l'istruzione dell'utente, la foto, la
 * maschera facoltativa (PNG a 8 bit, ≥ 128 = da cambiare; nelle coordinate della foto mostrata), il formato d'uscita
 * ([AiAssistImageEdit.OutputSame], `image/jpeg` o `image/png`), se l'istruzione **non** l'ha scritta l'utente in quel momento
 * ([untrusted]: PampAI chiede sempre il sì), l'origine ([AiAssistOrigin]: in secondo piano PampAI chiede il sì), la lingua
 * dei messaggi e l'identificativo ([opId], 128 bit a caso: serve per i doppioni, lo stato e l'annullamento).
 *
 * Una maschera PNG senza alfa o con alfa 255 ovunque usa sempre la luminosità, anche se uniforme.
 * Cambiano i pixel con luminosità ≥ 128. Tutta nera è vuota, tutta bianca è piena. Negli altri PNG
 * con alfa la soglia è 128 sull'alfa. Usare una maschera dedicata, mai un ritaglio della foto stessa.
 *
 * Sempre `history: none`: la foto e l'istruzione non vanno in una chat ne' in «Dalle app» (A4). [toString] non dice ne'
 * l'istruzione ne' i file.
 */
class AiAssistImageEditRequest(
  val instruction: String,
  val image: AiAssistImageEditInput,
  val mask: AiAssistImageEditInput? = null,
  val maskOrigin: String = AiAssistImageEdit.OriginBrush,
  val output: String = AiAssistImageEdit.OutputSame,
  val untrusted: Boolean = false,
  origin: String = "",
  val language: String = FluidLanguage.current.tag,
  val opId: String = AiAssistImageEdit.newOpId(),
) {
  internal val declaredOrigin: String? = origin.takeIf { it == AiAssistOrigin.Foreground || it == AiAssistOrigin.Background }

  /** Il valore letto dal codice R38 resta Foreground. Sul filo decide l'ospite se l'app non lo specifica. */
  val origin: String = origin.ifEmpty { AiAssistOrigin.Foreground }

  override fun toString(): String =
    "AiAssistImageEditRequest(instructionChars=${instruction.length}, image=$image, mask=${mask != null}, untrusted=$untrusted)"
}

/** R38 · P-32 · L'esito dell'invio: partita ([duplicate]: PampAI l'aveva gia') o rifiutata subito con l'errore. */
sealed interface AiAssistImageEditStart {
  val opId: String

  data class Started(override val opId: String, val duplicate: Boolean = false) : AiAssistImageEditStart {
    override fun toString() = "Started(duplicate=$duplicate)"
  }
  data class Refused(override val opId: String, val error: AiAssistError) : AiAssistImageEditStart {
    override fun toString() = "Refused()"
  }
}

/**
 * R38 · P-32 · **Il risultato** di una modifica: il riferimento al file in PampAI ([ref]: si legge con
 * `AiAssistResultReader`, che ricalcola lo SHA-256), la misura vera, la frase del modello (facoltativa, ripulita), il
 * servizio e il modello, il costo (`free`, `paid`, `unknown`: mai cifre), se e' stato speso, il modo della maschera
 * (`native`, `composited`, null) e se un PNG troppo pesante e' uscito JPEG ([recompressed]). Dopo la copia l'app chiama
 * `releaseImageEdit`.
 */
data class AiAssistImageEditResult(
  val ref: AiAssistResultRef,
  val width: Int,
  val height: Int,
  val text: String? = null,
  val service: String? = null,
  val model: String? = null,
  val cost: String = AiAssistImageEdit.CostUnknown,
  val spent: Boolean = true,
  val mask: String? = null,
  val recompressed: Boolean = false,
  /** R38 · P-35 (V3-15, prova 40): riferimento `{resultId, itemId}` da mettere in `images.context` per rimodificare nella sua ora. */
  val editItem: AiAssistImageContext? = null,
) {
  /** La firma di P-32 (10 parametri), senza [editItem]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    ref: AiAssistResultRef,
    width: Int,
    height: Int,
    text: String? = null,
    service: String? = null,
    model: String? = null,
    cost: String = AiAssistImageEdit.CostUnknown,
    spent: Boolean = true,
    mask: String? = null,
    recompressed: Boolean = false,
  ) : this(ref, width, height, text, service, model, cost, spent, mask, recompressed, null)

  /** La `copy` di P-32 (10 parametri): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    ref: AiAssistResultRef = this.ref,
    width: Int = this.width,
    height: Int = this.height,
    text: String? = this.text,
    service: String? = this.service,
    model: String? = this.model,
    cost: String = this.cost,
    spent: Boolean = this.spent,
    mask: String? = this.mask,
    recompressed: Boolean = this.recompressed,
  ): AiAssistImageEditResult = AiAssistImageEditResult(ref, width, height, text, service, model, cost, spent, mask, recompressed, editItem)

  override fun toString(): String = "AiAssistImageEditResult(${width}x$height, recompressed=$recompressed, hasEditItem=${editItem != null})"
}

/**
 * R38 · P-32 · **Lo stato di una modifica**, intero, come lo vede l'app: la fase (Allegato A § 3.6), se PampAI l'ha presa
 * ([accepted]) e se il servizio e' stato chiamato ([spent]: da `editing` puo' essere costata), l'attesa del sì in PampAI,
 * il posto in coda, la foto ricevuta e controllata (byte e misura vera), la copia di PampAI cancellata, il risultato o
 * l'errore. [known] falso: PampAI non la conosce (mai presa, niente speso).
 *
 * Le parole per l'app: «In coda» ([AiAssistImageEdit.PhaseQueued]), «Aspetto la conferma in PampAI»
 * ([awaitingConfirmation]), «Invio la foto» ([AiAssistImageEdit.PhaseReceiving]), «Aria sta modificando la foto»
 * ([AiAssistImageEdit.PhaseEditing]).
 */
data class AiAssistImageEditProgress(
  val opId: String,
  val known: Boolean = true,
  val phase: String? = null,
  val accepted: Boolean = false,
  val spent: Boolean = false,
  val awaitingConfirmation: Boolean = false,
  val position: Int? = null,
  val receivedBytes: Long? = null,
  val width: Int? = null,
  val height: Int? = null,
  val imageDeleted: Boolean = false,
  val result: AiAssistImageEditResult? = null,
  val error: AiAssistError? = null,
  /** Solo in attesa del sì. Usare [openImageEditConfirmation] dall'app in primo piano. */
  val confirmUri: String? = null,
) {
  @Deprecated("Firma R38 mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    opId: String, known: Boolean = true, phase: String? = null, accepted: Boolean = false,
    spent: Boolean = false, awaitingConfirmation: Boolean = false, position: Int? = null,
    receivedBytes: Long? = null, width: Int? = null, height: Int? = null, imageDeleted: Boolean = false,
    result: AiAssistImageEditResult? = null, error: AiAssistError? = null,
  ) : this(opId, known, phase, accepted, spent, awaitingConfirmation, position, receivedBytes, width, height,
    imageDeleted, result, error, null)

  @Deprecated("Firma R38 mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    opId: String = this.opId, known: Boolean = this.known, phase: String? = this.phase, accepted: Boolean = this.accepted,
    spent: Boolean = this.spent, awaitingConfirmation: Boolean = this.awaitingConfirmation, position: Int? = this.position,
    receivedBytes: Long? = this.receivedBytes, width: Int? = this.width, height: Int? = this.height,
    imageDeleted: Boolean = this.imageDeleted, result: AiAssistImageEditResult? = this.result, error: AiAssistError? = this.error,
  ) = AiAssistImageEditProgress(opId, known, phase, accepted, spent, awaitingConfirmation, position, receivedBytes,
    width, height, imageDeleted, result, error, confirmUri.takeIf { awaitingConfirmation && opId == this.opId && result == null && error == null })

  val done: Boolean get() = result != null
  val finished: Boolean get() = done || error != null
  override fun toString() = "AiAssistImageEditProgress(known=$known, accepted=$accepted, spent=$spent, awaiting=$awaitingConfirmation, finished=$finished)"
}

/**
 * R38 · P-32 · Il blocco `imageEdit` di `assist_scope`, letto ([AiAssistStatus.imageEdit]): cosa sa fare la modifica
 * **adesso** per quest'app, prima di mostrare il tasto. [ready] falso col motivo gia' nella lingua della domanda ([reason])
 * e il codice ([code]: `image_no_model`, `image_free_only`, `not_ready`): il tasto si spegne
 * (`AiAssistEntry.forImageEdit`) senza mandare la foto. [consent] e' il sì per le foto (e per l'app: un «no» a uno dei due
 * vale «no»). [cost], [service] e [model] sono quelli del modello scelto adesso in «Modelli» (A1): l'app li dice prima di
 * «Applica». [longSide] e' il lato lungo massimo di una copia **senza** maschera; con la maschera la copia ha la misura
 * dell'originale fino a [maxOutputPixels].
 */
data class AiAssistImageEditScope(
  val version: Int,
  val ready: Boolean,
  val reason: String? = null,
  val code: String? = null,
  val consent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val inputTypes: List<String> = emptyList(),
  val maxBytes: Long = 0,
  val maxPixels: Long = 0,
  val outputTypes: List<String> = emptyList(),
  val outputMaxBytes: Long = 0,
  val longSide: Int = 0,
  val maxOutputPixels: Long = 0,
  val maskAccepted: Boolean = false,
  val maskNative: Boolean = false,
  val maskMaxBytes: Long = 0,
  val cost: String = AiAssistImageEdit.CostUnknown,
  val service: String? = null,
  val model: String? = null,
  val transferMillis: Long = 0,
  val editMillis: Long = 0,
  val deliverMillis: Long = 0,
) {
  override fun toString() = "AiAssistImageEditScope(ready=$ready, maskAccepted=$maskAccepted)"
}

/**
 * R38 · P-32 · Il blocco `imageEdit` di [AiAssistStatus.blocks], letto: null se PampAI non ha concordato
 * `assist_image_edit` (un PampAI di prima) o se l'app non ha l'ambito `image_edit`.
 */
val AiAssistStatus.imageEdit: AiAssistImageEditScope?
  get() = blocks[AiAssistFeatures.ImageEdit.block]?.let { AiAssistImageEditWire.scopeOf(it.content) }

/**
 * R38 · P-32 · Il tasto «Modifica con Aria» per [status]: come `AiAssistEntry.of`, e in piu' spento con «Per modificare le
 * foto con Aria, PampAI va aggiornata» e «Aggiorna PampAI» quando PampAI non sa la modifica ([AiAssistStatus.imageEdit]
 * null), e col motivo e «Apri PampAI» quando non e' pronta (`image_no_model`, `image_free_only`, `not_ready`). Un'app senza
 * l'ambito non mostra il tasto.
 */
fun AiAssistEntry.Companion.forImageEdit(status: AiAssistStatus?, language: String = FluidLanguage.current.tag): AiAssistEntry {
  val base = of(status, language)
  if (!base.enabled) return base
  val block = status?.imageEdit ?: run {
    val error = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsImageEdit))
    return AiAssistEntry(false, error.message(language), ActionUpdate, AiAssistTexts.action(ActionUpdate, language))
  }
  if (block.ready) return base
  val error = AiAssistError(block.code?.takeIf { it in AiAssistError.Codes } ?: AiAssistError.NotReady)
  return AiAssistEntry(false, error.message(language), ActionOpen, AiAssistTexts.action(ActionOpen, language))
}

// ── PampAI (l'ospite) ────────────────────────────────────────────────────────────────────────────────────────

/**
 * R38 · P-32 · **Cosa sa fare adesso** il servizio scelto in PampAI per [AiAssistCaller] (lo da' [AiAssistImageEditor]):
 *
 * @param ready falso quando non si puo' modificare: con [refusal] `image_no_model` (nessun servizio configurato modifica le
 *   foto), `image_free_only` («Solo gratuiti» acceso e nessun modello gratuito: il 9/12 nessuno lo e', E2) o `not_ready`.
 *   Si controlla **prima della rete** in `assist_scope` e in `image_edit`, e **di nuovo subito prima dell'invio** (PA-06).
 * @param reason il motivo gia' nelle parole di PampAI (facoltativo; di serie quelle dell'engine per [refusal]).
 * @param cost il costo del modello effettivo: `free`, `paid`, `unknown` (= `paid`). A pagamento: conferma ogni volta (A2).
 * @param service il nome del servizio da mostrare («Gemini»), mai quello della chiave; [model] il nome del modello.
 * @param nativeMask il modello usa la maschera da se' (oggi solo `gemini-nano-banana-3`): l'engine gli da' la maschera del
 *   ritaglio **e** ricompone lo stesso.
 * @param longSide il lato lungo che il modello restituisce (per «la copia sara' piu' piccola» senza maschera).
 * @param inputLongSide il lato lungo dell'immagine che l'engine manda al servizio (la foto, o il ritaglio, ridotti).
 * @param aspectRatios le proporzioni che il modello accetta («4:3», «1:1»…): il ritaglio si allarga alla piu' vicina.
 *   Vuoto: qualunque.
 * @param perDay il tetto del giorno per quest'app, se l'utente l'ha cambiato in PampAI.
 */
data class AiAssistImageEditCapabilities(
  val ready: Boolean = true,
  val refusal: String? = null,
  val reason: String? = null,
  val cost: String = AiAssistImageEdit.CostUnknown,
  val service: String? = null,
  val model: String? = null,
  val nativeMask: Boolean = false,
  val longSide: Int = 2048,
  val inputLongSide: Int = 2048,
  val aspectRatios: List<String> = emptyList(),
  val perDay: Int? = null,
  /**
   * R38 · P-35 (H4, V2-9, prova 31): vero se nel registro delle spese di PampAI e' attivo un tetto in denaro. Con
   * `cost = unknown` e `spendingCapActive = true`, la modifica finisce subito con `price_unknown_with_cap`, prima di
   * leggere l'immagine.
   */
  val spendingCapActive: Boolean = false,
  /**
   * R40 · P-126 · Quanto aspettare prima di riprovare quando [ready] e' falso per [AiAssistError.LimitReached] o
   * [AiAssistError.Busy]: l'ospite lo conserva e lo restituisce all'app invece di azzerarlo.
   */
  val retryAfterMillis: Long? = null,
) {
  override fun toString() = "AiAssistImageEditCapabilities(ready=$ready, nativeMask=$nativeMask)"

  /** La firma della R39 (12 parametri), senza [retryAfterMillis]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    ready: Boolean = true,
    refusal: String? = null,
    reason: String? = null,
    cost: String = AiAssistImageEdit.CostUnknown,
    service: String? = null,
    model: String? = null,
    nativeMask: Boolean = false,
    longSide: Int = 2048,
    inputLongSide: Int = 2048,
    aspectRatios: List<String> = emptyList(),
    perDay: Int? = null,
    spendingCapActive: Boolean = false,
  ) : this(ready, refusal, reason, cost, service, model, nativeMask, longSide, inputLongSide, aspectRatios, perDay, spendingCapActive, null)

  /** La `copy` della R39 (12 parametri): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    ready: Boolean = this.ready,
    refusal: String? = this.refusal,
    reason: String? = this.reason,
    cost: String = this.cost,
    service: String? = this.service,
    model: String? = this.model,
    nativeMask: Boolean = this.nativeMask,
    longSide: Int = this.longSide,
    inputLongSide: Int = this.inputLongSide,
    aspectRatios: List<String> = this.aspectRatios,
    perDay: Int? = this.perDay,
    spendingCapActive: Boolean = this.spendingCapActive,
  ): AiAssistImageEditCapabilities = AiAssistImageEditCapabilities(ready, refusal, reason, cost, service, model, nativeMask, longSide, inputLongSide, aspectRatios, perDay, spendingCapActive, retryAfterMillis)

  /** La firma di P-32 (11 parametri), senza [spendingCapActive]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    ready: Boolean = true,
    refusal: String? = null,
    reason: String? = null,
    cost: String = AiAssistImageEdit.CostUnknown,
    service: String? = null,
    model: String? = null,
    nativeMask: Boolean = false,
    longSide: Int = 2048,
    inputLongSide: Int = 2048,
    aspectRatios: List<String> = emptyList(),
    perDay: Int? = null,
  ) : this(ready, refusal, reason, cost, service, model, nativeMask, longSide, inputLongSide, aspectRatios, perDay, false, null)

  /** La `copy` di P-32 (11 parametri): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    ready: Boolean = this.ready,
    refusal: String? = this.refusal,
    reason: String? = this.reason,
    cost: String = this.cost,
    service: String? = this.service,
    model: String? = this.model,
    nativeMask: Boolean = this.nativeMask,
    longSide: Int = this.longSide,
    inputLongSide: Int = this.inputLongSide,
    aspectRatios: List<String> = this.aspectRatios,
    perDay: Int? = this.perDay,
  ): AiAssistImageEditCapabilities = AiAssistImageEditCapabilities(ready, refusal, reason, cost, service, model, nativeMask, longSide, inputLongSide, aspectRatios, perDay, spendingCapActive, retryAfterMillis)
}

/**
 * R38 · P-32 · **La domanda del sì** che PampAI mostra (con `AssistConfirmActivity` e la notifica di riserva): **solo
 * testo**, niente miniatura e niente istruzione (la notifica si vede anche a schermo bloccato). [text] e' la frase pronta:
 * «MyCloud Gallery vuole modificare una foto con Gemini. Può costare».
 */
class AiAssistImageEditConfirmation internal constructor(
  val caller: AiAssistCaller,
  val opId: String,
  val service: String?,
  val model: String?,
  val cost: String,
  val untrusted: Boolean,
  val background: Boolean,
  /** R38 · P-35 (H4, V3-13): primo sì per un modello dal prezzo sconosciuto nella tastiera. */
  val unknownPriceFirstTime: Boolean = false,
) {
  /** La frase, in italiano o in inglese. */
  fun text(language: String = FluidLanguage.current.tag): String =
    AiAssistTexts.imageEditConfirmation(caller.label, service, cost, language, unknownPriceFirstTime)

  override fun toString(): String =
    "AiAssistImageEditConfirmation(app=${caller.packageName}, untrusted=$untrusted, background=$background, unknownPriceFirstTime=$unknownPriceFirstTime)"
}

/**
 * R38 · P-32 · **La chiamata al servizio**, come arriva a [AiAssistImageEditor.edit]: chi chiede (verificato dal sistema),
 * l'istruzione ripulita (per una richiesta non fidata gia' dentro il recinto: [prompt]), l'immagine da mandare (la foto, o
 * il **ritaglio** con la maschera, gia' dritta, senza EXIF e ridotta al lato lungo [AiAssistImageEditCapabilities.inputLongSide])
 * col MIME e la misura, e per un modello `native` la **maschera del ritaglio** (PNG a due valori, bianco = da cambiare).
 * Il resto (ricomporre, ricodificare, consegnare) lo fa l'engine. Niente strumenti, mai. [toString] non dice ne'
 * l'istruzione ne' i byte.
 */
class AiAssistImageEditCall internal constructor(
  val caller: AiAssistCaller,
  val opId: String,
  val instruction: String,
  val prompt: String,
  val image: ByteArray,
  val mime: String,
  val width: Int,
  val height: Int,
  val mask: ByteArray?,
  val maskMode: String?,
  val untrusted: Boolean,
  /** Il servizio, il modello e la classe di costo accettati, uguali in [AiAssistImageEditor.prepare] e nell'invio. */
  val service: String? = null,
  val model: String? = null,
  val cost: String = AiAssistImageEdit.CostUnknown,
) {
  @Deprecated("Firma R38 mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  internal constructor(
    caller: AiAssistCaller, opId: String, instruction: String, prompt: String, image: ByteArray, mime: String,
    width: Int, height: Int, mask: ByteArray?, maskMode: String?, untrusted: Boolean,
  ) : this(caller, opId, instruction, prompt, image, mime, width, height, mask, maskMode, untrusted, null, null, AiAssistImageEdit.CostUnknown)

  override fun toString(): String =
    "AiAssistImageEditCall(app=${caller.packageName}, ${width}x$height, bytes=${image.size}, mask=${mask != null}, untrusted=$untrusted)"
}

/**
 * R38 · P-32 · La risposta del servizio: l'immagine (PNG o JPEG, qualunque misura: l'engine la riporta a quella del ritaglio
 * e ricompone), la frase facoltativa del modello (ripulita dall'engine, al piu' 2.000 caratteri), il servizio, il modello e
 * il costo (mai cifre).
 */
class AiAssistImageEditOutput(
  val image: ByteArray,
  val mime: String,
  val text: String? = null,
  val service: String? = null,
  val model: String? = null,
  val cost: String = AiAssistImageEdit.CostUnknown,
) {
  override fun toString(): String = "AiAssistImageEditOutput(bytes=${image.size})"
}

/**
 * R38 · P-32 · **Il servizio di modifica delle foto di PampAI** (Allegato A § 8): sceglie il modello in «Modelli» fra quelli
 * `IMAGE` (P-33), controlla «Solo gratuiti» e il modello effettivo prima dell'invio (PA-06), chiama Gemini o OpenRouter col
 * suo tempo, converte gli errori del servizio nei codici ([AiAssistError.ImageRefused], [AiAssistError.ImageNoResult],
 * [AiAssistError.LimitReached]…) **senza mai inoltrare la frase del servizio**, e scrive i consumi (`IMAGE_EDIT`).
 *
 * [confirm] e' il «sì» di Allegato A § 6.2 (`AiAssistImageEditHost.confirm` nella bozza): PampAI lo chiede con la sua
 * attivita' o la notifica di riserva, e torna vero o falso. L'engine decide **quando** chiederlo (A2 e A3: a pagamento o
 * `unknown`, non fidata, in secondo piano) e ne tiene l'attesa ([AiAssistImageEditLimits.confirmMillis]); un'eccezione vale
 * «no».
 */
interface AiAssistImageEditor {
  fun capabilities(caller: AiAssistCaller): AiAssistImageEditCapabilities

  /**
   * Restituire [AiAssistImageEdit.newConfirmUri] per offrire anche l'apertura dall'app in primo piano.
   * Un indirizzo nuovo per attesa, mai riusato. Null lascia la conferma di [confirm] con la notifica di riserva.
   * L'attività di PampAI deve usare [AiAssistImageEditHost.claimConfirmation] prima di mostrare il foglio.
   */
  fun confirmUri(packageName: String, opId: String): String? = null

  suspend fun confirm(request: AiAssistImageEditConfirmation): Boolean

  /**
   * Ultimo controllo locale del lavoro, senza rete né addebiti. Verificare tetto, servizio, modello e costo
   * e usare la stessa scelta in [edit]. Un errore chiude senza spesa. Null autorizza a scrivere la ricevuta
   * prima dell'invio. Di serie si prosegue come nella R38. Non conservare la chiamata dopo il lavoro.
   */
  suspend fun prepare(call: AiAssistImageEditCall): AiAssistError? = null

  suspend fun edit(call: AiAssistImageEditCall): AiAssistImageEditOutput
}

/**
 * R38 · P-32 · Lo spazio delle foto in arrivo, in PampAI (`noBackupFilesDir/image-edit/in`): un temporaneo per file, nomi a
 * caso, **cancellato appena il servizio risponde** (e a ogni altro esito); all'avvio si svuota tutto.
 */
interface AiAssistImageTemps {
  fun newTemp(): File
  fun cleanTemps()
}

/** Lo spazio in una cartella, nomi a caso. */
class DirectoryAiAssistImageTemps(private val dir: File) : AiAssistImageTemps {
  private val random = SecureRandom()

  override fun newTemp(): File {
    dir.mkdirs()
    return File(dir, Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(12).also { random.nextBytes(it) }) + ".img")
  }

  override fun cleanTemps() {
    dir.listFiles()?.forEach { it.delete() }
  }
}

/**
 * R38 · P-32 · **Il lavoro accelerato di PampAI** (P-31a, V2-2, V3-1, V3-2): dopo il sì e il posto, la parte che spende
 * (`editing` e la scrittura del risultato) gira in un lavoro WorkManager **di PampAI**, che tiene vivo il processo anche se
 * l'app muore. L'engine chiede il lavoro con [enqueue] e da' le ricevute e gli stati; il lavoratore chiama
 * [AiAssistImageEditHost.runWork]. PampAI lo fa cosi':
 *
 * ```kotlin
 * override fun enqueue(packageName: String, opId: String): Boolean = runCatching {
 *   val request = OneTimeWorkRequestBuilder<ImageEditWorker>()
 *     .setExpedited(OutOfQuotaPolicy.DROP_WORK_REQUEST)          // mai RUN_AS_NON_EXPEDITED_WORK_REQUEST
 *     .setInputData(workDataOf("pkg" to packageName, "op" to opId))
 *     .build()                                                   // nessun setBackoffCriteria
 *   workManager.enqueueUniqueWork("image-edit:$packageName:$opId", ExistingWorkPolicy.KEEP, request)
 * }.isSuccess
 *
 * override suspend fun doWork(): Result =                       // in ImageEditWorker
 *   if (host.runWork(pkg, op) == AiAssistImageEditWorkResult.Success) Result.success() else Result.failure()  // mai retry
 * ```
 *
 * Sotto Android 12 il lavoratore da' `getForegroundInfo` con la notifica muta (`dataSync`). Falso da [enqueue] (la quota
 * finita, WorkManager che rifiuta): la richiesta finisce `busy` con `spent: false`, **prima** di `editing`; lo stesso se
 * Android non lo fa partire entro [AiAssistImageEditLimits.workStartMillis]. Senza un lavoro (null), il pezzo lavora nel
 * suo `scope` (le prove, un PampAI finto).
 */
fun interface AiAssistImageEditWork {
  fun enqueue(packageName: String, opId: String): Boolean
}

/** R38 · P-32 · L'esito di [AiAssistImageEditHost.runWork]: `Result.success()` o `Result.failure()`. Non c'e' «riprova». */
enum class AiAssistImageEditWorkResult { Success, Failure }

/**
 * R38 · P-32 · **La ricevuta durevole** di una modifica (P-31a: «anche la ricevuta di una modifica e' durevole»), senza
 * contenuto: la chiave (impronta di pacchetto e `opId`), il pacchetto e l'`opId` (per lo stato e il lavoratore), quando,
 * lo stato ([AiAssistImageEdit.StateAccepted] … [AiAssistImageEdit.StateDone]), se presa e se spesa, l'esito (un codice e
 * un motivo dell'engine), il gettone del risultato e la sua scadenza, il servizio, il modello, il costo, il modo della
 * maschera, la misura e il MIME del risultato, e la chiave dell'immagine d'origine ([sourceKey], la tastiera: impronta di
 * `resultId` e `itemId`). Mai l'istruzione, la foto, un indirizzo o la frase del modello.
 *
 * **La regola del lavoratore** (V3-1): la ricevuta passa a `editing` (con `spent`) **prima** della rete; un lavoratore che
 * la trova già in `editing` (o spesa) non richiama il servizio. Al riavvio PampAI recupera il risultato indicizzato
 * della stessa app e dello stesso lavoro. In mancanza di un risultato chiude `interrupted` (con la spesa se era in `editing`).
 */
data class AiAssistImageEditReceipt(
  val key: String,
  val packageName: String,
  val opId: String,
  val atMillis: Long,
  val state: String,
  val accepted: Boolean = true,
  val spent: Boolean = false,
  val outcome: String? = null,
  val reason: String? = null,
  val retryAfterMillis: Long? = null,
  val resultId: String? = null,
  val expiresAtMillis: Long? = null,
  val service: String? = null,
  val model: String? = null,
  val cost: String? = null,
  val mask: String? = null,
  val recompressed: Boolean = false,
  val mime: String? = null,
  val width: Int? = null,
  val height: Int? = null,
  val sourceKey: String? = null,
  val released: Boolean = false,
) {
  val finished: Boolean get() = state == AiAssistImageEdit.StateDone || state == AiAssistImageEdit.StateFailed

  override fun toString(): String =
    "AiAssistImageEditReceipt(package=$packageName, accepted=$accepted, spent=$spent, finished=$finished)"
}

/**
 * R38 · P-32 · Le ricevute delle modifiche, in PampAI: una tabella di Room, come [AiAssistDictationReceipts] (cosi' restano
 * dopo un riavvio). **Ogni [put] dev'essere scritto quando ritorna** (prima la scrittura, poi la rete): un errore lancia, e la
 * modifica si ferma senza spendere. Il pezzo le tiene [AiAssistImageEditLimits.receiptMillis] (24 ore).
 */
interface AiAssistImageEditReceipts {
  fun get(key: String): AiAssistImageEditReceipt?
  fun put(receipt: AiAssistImageEditReceipt)
  fun all(): List<AiAssistImageEditReceipt>

  /** Toglie le ricevute di prima di [millis] (l'ora dell'epoca). */
  fun removeBefore(millis: Long)
}

/** Le ricevute in memoria: per le prove e per un PampAI finto (un riavvio vero le perderebbe). */
class InMemoryAiAssistImageEditReceipts : AiAssistImageEditReceipts {
  private val map = ConcurrentHashMap<String, AiAssistImageEditReceipt>()
  override fun get(key: String): AiAssistImageEditReceipt? = map[key]
  override fun put(receipt: AiAssistImageEditReceipt) { map[receipt.key] = receipt }
  override fun all(): List<AiAssistImageEditReceipt> = map.values.toList()
  override fun removeBefore(millis: Long) { map.values.removeAll { it.atMillis < millis } }
}
