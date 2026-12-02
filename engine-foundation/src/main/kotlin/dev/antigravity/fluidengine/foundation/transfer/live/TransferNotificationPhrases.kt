package dev.antigravity.fluidengine.foundation.transfer.live

import dev.antigravity.fluidengine.foundation.FluidConditionPhrases
import dev.antigravity.fluidengine.foundation.FluidFormat
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOperationLabels
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.time.Duration

/**
 * Le parole della notifica semplice e della notifica viva. Di serie (F8.53) seguono la lingua del telefono: italiano su un
 * telefono (o un'app) in italiano, inglese in tutti gli altri casi ([Companion.of]). `TransferNotificationPhrases()` resta
 * l'italiano, [english] l'inglese; un'app che passa le sue parole vince sempre.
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
  /** I tasti e gli esiti della notifica viva. */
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
    private val ByLanguage = FluidLanguageWords({ TransferNotificationPhrases() }, { english() })

    /**
     * F8.53 · Le parole di una lingua: `TransferNotificationPhrases()` in italiano, [english] in inglese. Di serie le notifiche
     * usano quelle della lingua del telefono. (Non è il campo [of], la preposizione «di».)
     */
    @JvmStatic
    fun of(language: FluidLanguage): TransferNotificationPhrases = ByLanguage.of(language)

    /** Le parole inglesi per i trasferimenti e le operazioni sui file. */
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
