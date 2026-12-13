package dev.antigravity.fluidengine.transfer

import dev.antigravity.fluidengine.foundation.FluidConditionReason
import dev.antigravity.fluidengine.foundation.FluidWork
import dev.antigravity.fluidengine.foundation.FluidWorkNeeds
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.io.File
import java.util.UUID

/**
 * Un trasferimento da mettere in coda ([FluidTransfers.enqueue]). L'app dice cosa, dove e con quali vincoli; le
 * credenziali non si salvano: le da' [FluidTransferAuthorizer] a ogni tentativo.
 *
 * Si costruisce con [download] o [upload].
 */
data class FluidTransferRequest(
  val id: String,
  val direction: FluidTransferDirection,
  val url: String,
  /** Il file: dove scrivere (scaricamento) o cosa mandare (caricamento). Un percorso assoluto dell'app. */
  val file: File,
  val title: String,
  val subtitle: String? = null,
  /** Il peso atteso (dal manifest, dal server): uno scaricamento di un altro peso non e' riuscito. -1 se non si sa. */
  val expectedBytes: Long = -1L,
  /** L'impronta SHA-256 attesa (esadecimale), o null. */
  val sha256: String? = null,
  val wifiOnly: Boolean = false,
  val chargingOnly: Boolean = false,
  /** Il genere di lavoro per la regola delle condizioni ([FluidWork.LargeDownload] o [FluidWork.LargeUpload] di serie). */
  val work: FluidWork = if (direction == FluidTransferDirection.Upload) FluidWork.LargeUpload else FluidWork.LargeDownload,
  /** Un'etichetta dell'app, per ritrovare i suoi trasferimenti («apk», «foto»). */
  val tag: String? = null,
  /** Caricamento: il tipo del contenuto (`Content-Type`). */
  val mimeType: String? = null,
  /** Caricamento: il metodo HTTP (`PUT` o `POST`). */
  val method: String = if (direction == FluidTransferDirection.Upload) "PUT" else "GET",
  /**
   * Caricamento: il server riprende a pezzi con `Content-Range` (il protocollo delle sessioni riprendibili di Google
   * Cloud Storage e di Drive: ogni pezzo riceve `308` con `Range`). Falso: un invio solo, che dopo una pausa ricomincia.
   */
  val resumableUpload: Boolean = false,
  /**
   * R38 · E-122 (Pampa Archive). Quanti nuovi tentativi **da zero** dopo un file arrivato diverso da quello atteso
   * ([sha256] o [expectedBytes] che non tornano, [FluidTransferFailure.Integrity]). Null (di serie): come gli altri errori
   * che passano, fino a [FluidTransferConfig.maxAutoRetries]. Con 1: un solo scaricamento nuovo, poi l'errore; con 0:
   * l'errore subito. Il conto e' quello dei tentativi automatici della richiesta ([FluidTransferRecord.attempts]): un
   * errore di rete di prima conta anche qui, cosi' i download interi non superano mai il numero chiesto. «Riprova»
   * azzera il conto come sempre.
   */
  val maxIntegrityRetries: Int? = null,
) {
  init {
    require(maxIntegrityRetries == null || maxIntegrityRetries >= 0) { "maxIntegrityRetries non puo' essere negativo: $maxIntegrityRetries" }
  }

  /** La firma della R37, senza [maxIntegrityRetries]: mantenuta per la compatibilita' binaria (E-122). */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    id: String,
    direction: FluidTransferDirection,
    url: String,
    file: File,
    title: String,
    subtitle: String? = null,
    expectedBytes: Long = -1L,
    sha256: String? = null,
    wifiOnly: Boolean = false,
    chargingOnly: Boolean = false,
    work: FluidWork = if (direction == FluidTransferDirection.Upload) FluidWork.LargeUpload else FluidWork.LargeDownload,
    tag: String? = null,
    mimeType: String? = null,
    method: String = if (direction == FluidTransferDirection.Upload) "PUT" else "GET",
    resumableUpload: Boolean = false,
  ) : this(
    id, direction, url, file, title, subtitle, expectedBytes, sha256, wifiOnly, chargingOnly, work, tag, mimeType, method,
    resumableUpload, maxIntegrityRetries = null,
  )

  /**
   * Il `copy` della R37, scritto a mano (E-122): un binario compilato contro la R37 chiama questa firma (e il suo
   * `copy$default`); il campo nuovo resta quello che era.
   */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    id: String = this.id,
    direction: FluidTransferDirection = this.direction,
    url: String = this.url,
    file: File = this.file,
    title: String = this.title,
    subtitle: String? = this.subtitle,
    expectedBytes: Long = this.expectedBytes,
    sha256: String? = this.sha256,
    wifiOnly: Boolean = this.wifiOnly,
    chargingOnly: Boolean = this.chargingOnly,
    work: FluidWork = this.work,
    tag: String? = this.tag,
    mimeType: String? = this.mimeType,
    method: String = this.method,
    resumableUpload: Boolean = this.resumableUpload,
  ): FluidTransferRequest = FluidTransferRequest(
    id, direction, url, file, title, subtitle, expectedBytes, sha256, wifiOnly, chargingOnly, work, tag, mimeType, method,
    resumableUpload, maxIntegrityRetries,
  )

  companion object {
    /**
     * Uno scaricamento da [url] in [target] (scritto prima in `<target>.part`, rinominato alla fine).
     *
     * @param maxIntegrityRetries (R38 · E-122) i nuovi tentativi da zero dopo un file diverso da quello atteso; null: come
     *   gli altri errori ([FluidTransferRequest.maxIntegrityRetries]).
     */
    fun download(
      url: String,
      target: File,
      title: String,
      id: String = UUID.randomUUID().toString(),
      subtitle: String? = null,
      expectedBytes: Long = -1L,
      sha256: String? = null,
      wifiOnly: Boolean = false,
      chargingOnly: Boolean = false,
      work: FluidWork = FluidWork.LargeDownload,
      tag: String? = null,
      maxIntegrityRetries: Int? = null,
    ): FluidTransferRequest = FluidTransferRequest(
      id = id, direction = FluidTransferDirection.Download, url = url, file = target, title = title, subtitle = subtitle,
      expectedBytes = expectedBytes, sha256 = sha256, wifiOnly = wifiOnly, chargingOnly = chargingOnly, work = work, tag = tag,
      maxIntegrityRetries = maxIntegrityRetries,
    )

    /** La firma della R37 di [download], senza `maxIntegrityRetries`: mantenuta per la compatibilita' binaria (E-122). */
    @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
    fun download(
      url: String,
      target: File,
      title: String,
      id: String = UUID.randomUUID().toString(),
      subtitle: String? = null,
      expectedBytes: Long = -1L,
      sha256: String? = null,
      wifiOnly: Boolean = false,
      chargingOnly: Boolean = false,
      work: FluidWork = FluidWork.LargeDownload,
      tag: String? = null,
    ): FluidTransferRequest = download(
      url, target, title, id, subtitle, expectedBytes, sha256, wifiOnly, chargingOnly, work, tag, maxIntegrityRetries = null,
    )

    /** Un caricamento di [source] verso [url]. Con [resumable] il server riprende a pezzi (`Content-Range`). */
    fun upload(
      url: String,
      source: File,
      title: String,
      id: String = UUID.randomUUID().toString(),
      subtitle: String? = null,
      mimeType: String? = null,
      method: String = "PUT",
      resumable: Boolean = false,
      wifiOnly: Boolean = false,
      chargingOnly: Boolean = false,
      work: FluidWork = FluidWork.LargeUpload,
      tag: String? = null,
    ): FluidTransferRequest = FluidTransferRequest(
      id = id, direction = FluidTransferDirection.Upload, url = url, file = source, title = title, subtitle = subtitle,
      wifiOnly = wifiOnly, chargingOnly = chargingOnly, work = work, tag = tag, mimeType = mimeType, method = method,
      resumableUpload = resumable,
    )
  }
}

/**
 * Un trasferimento come sta nella coda salvata: la richiesta e dove e' arrivato. E' la forma su disco
 * ([FluidTransferStore]); l'interfaccia legge [toItem].
 *
 * @property validator l'`ETag` forte o il `Last-Modified` del primo scaricamento: si rimanda con `If-Range`, cosi' un
 *   file cambiato sul server non viene cucito a meta' con quello vecchio.
 * @property uploadAcked caricamento a pezzi: i byte che il server ha confermato.
 */
data class FluidTransferRecord(
  val request: FluidTransferRequest,
  val state: FluidTransferState = FluidTransferState.Queued,
  val bytesDone: Long = 0L,
  val bytesTotal: Long = request.expectedBytes,
  val validator: String? = null,
  val resumable: Boolean = true,
  val failure: FluidTransferFailure? = null,
  val waitingFor: List<FluidConditionReason> = emptyList(),
  val attempts: Int = 0,
  val forced: Boolean = false,
  val createdAtMillis: Long = 0L,
  val updatedAtMillis: Long = 0L,
  val finishedAtMillis: Long? = null,
  val uploadAcked: Long = 0L,
) {
  val id: String get() = request.id

  /** I vincoli del trasferimento per la regola delle condizioni. */
  val needs: FluidWorkNeeds get() = FluidWorkNeeds(wifiOnly = request.wifiOnly, chargingOnly = request.chargingOnly)

  /** Il trasferimento come si mostra. [bytesPerSecond] e [remainingMillis] li sa solo chi lo sta facendo. */
  fun toItem(bytesPerSecond: Long = 0L, remainingMillis: Long? = null): FluidTransferItem = FluidTransferItem(
    id = id,
    title = request.title,
    direction = request.direction,
    state = state,
    bytesDone = bytesDone,
    bytesTotal = bytesTotal,
    bytesPerSecond = if (state == FluidTransferState.Running) bytesPerSecond else 0L,
    remainingMillis = if (state == FluidTransferState.Running) remainingMillis else null,
    subtitle = request.subtitle,
    failure = failure,
    waitingFor = if (state == FluidTransferState.Waiting) waitingFor else emptyList(),
    canForce = state == FluidTransferState.Waiting && waitingFor.isNotEmpty() && waitingFor.all { it.forceable } && !forced,
    resumable = resumable,
    attempts = attempts,
    wifiOnly = request.wifiOnly,
    chargingOnly = request.chargingOnly,
    createdAtMillis = createdAtMillis,
    finishedAtMillis = finishedAtMillis,
  )
}
