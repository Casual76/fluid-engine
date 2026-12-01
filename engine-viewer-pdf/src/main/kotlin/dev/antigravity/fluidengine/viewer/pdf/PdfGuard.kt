package dev.antigravity.fluidengine.viewer.pdf

/**
 * F8.31c · La guardia del processo isolato ([FluidPdfService]): quando una domanda va fermata, e perché.
 *
 * Fino a F8.31b contava il **tempo totale** di una domanda (30 s): un PDF dal NAS che legge piano veniva preso per un PDF
 * ostile e il documento passava a «rotto» per sempre. Ora conta il **tempo senza leggere**: un motore che aspetta il file
 * non sta girando a vuoto.
 *
 * - [PdfProtocol.ExitReason.Idle]: nessuna lettura in corso e nessuna finita da [Limits.idleMillis]. Il motore gira su sé
 *   stesso: un PDF fatto per non finire mai. Il documento passa a «rotto», come prima.
 * - [PdfProtocol.ExitReason.StalledRead]: una lettura non torna da [Limits.stalledReadMillis]. Il file non risponde (il NAS, il
 *   fornitore): il PDF non c'entra, e il documento si riapre alla domanda dopo.
 * - [PdfProtocol.ExitReason.TooLong]: la domanda dura oltre [Limits.callMillis] pur leggendo. Un file troppo lento per questa
 *   pagina (o un PDF che legge all'infinito): si riprova, ma non all'infinito ([PdfSession]).
 *
 * Pura: la provano i test sulla JVM.
 */
internal object PdfGuard {
  /** Le soglie. Quelle di serie a occhio (30/11/2026); le prove sul dispositivo le accorciano ([PdfProtocol.Tune]). */
  data class Limits(
    /** Senza leggere: 30 s, come la guardia di F8.31. Una pagina normale sta sotto il secondo. */
    val idleMillis: Long = 30_000,
    /** Una lettura sola: 90 s. Il NAS dell'archivio risponde `EIO` dopo 15 s, e i tentativi sono tre: ~46 s al peggio. */
    val stalledReadMillis: Long = 90_000,
    /** Una domanda intera: 5 minuti, anche leggendo. */
    val callMillis: Long = 300_000,
    /** Ogni quanto guarda: 1 s. */
    val tickMillis: Long = 1_000,
  ) {
    init {
      require(idleMillis > 0 && stalledReadMillis > 0 && callMillis > 0 && tickMillis > 0) { "Soglie della guardia non positive" }
    }
  }

  /**
   * Il motivo per fermare il processo adesso ([PdfProtocol.ExitReason]), o 0. [busySince] è l'inizio della domanda in corso
   * (0 se nessuna), [readingSince] l'inizio della lettura in corso (0 se nessuna), [lastProgress] la fine dell'ultima
   * lettura; tutti in `elapsedRealtime`.
   */
  fun verdict(now: Long, busySince: Long, readingSince: Long, lastProgress: Long, limits: Limits): Int {
    if (busySince == 0L) return 0
    if (now - busySince > limits.callMillis) return PdfProtocol.ExitReason.TooLong
    if (readingSince != 0L) return if (now - readingSince > limits.stalledReadMillis) PdfProtocol.ExitReason.StalledRead else 0
    val since = maxOf(busySince, lastProgress)
    return if (now - since > limits.idleMillis) PdfProtocol.ExitReason.Idle else 0
  }

  /** Vero se l'uscita [reason] è colpa del file che arriva piano, non del PDF: il documento si riapre. */
  fun slowFile(reason: Int): Boolean = reason == PdfProtocol.ExitReason.StalledRead || reason == PdfProtocol.ExitReason.TooLong
}
