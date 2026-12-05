package dev.antigravity.fluidengine.diagnostics

// R7-C2 · Come si scrive un errore nel registro di Android (`Log.w`, `Log.e`) senza i dati di chi usa l'app.
//
// `Log.w(tag, frase, eccezione)` scrive la frase **e la traccia**, e la traccia porta il messaggio di ogni causa. Il messaggio
// di un errore di file è il percorso («/storage/emulated/0/Download/Mario Rossi - contratto.mp4: open failed: ENOENT»), quello
// di un errore di rete l'indirizzo, quello di un posto le sue coordinate. `adb logcat` e un bug report lo portano a chi li
// legge. La regola è la stessa di `FluidLog` in engine-diagnostics: si scrive cosa è successo, mai il messaggio di
// un'eccezione. Il codice tecnico sì: il nome del codice d'errore, i **nomi delle classi** della catena di cause e il punto
// dove è nata.

/**
 * Un'eccezione per il registro di Android, **senza nessun messaggio**: i nomi (corti) delle classi, dalla prima all'ultima
 * causa, e il punto del codice dove è nata l'ultima.
 *
 * ```kotlin
 * Log.w(TAG, "Riproduzione non riuscita: ${error.errorCodeName}; ${FluidLogFailure.describe(error)}")
 * // Riproduzione non riuscita: ERROR_CODE_IO_FILE_NOT_FOUND; PlaybackException ← FileNotFoundException (in IoBridge.open)
 * ```
 *
 * Al posto di `Log.w(TAG, frase, error)`, che scriverebbe la traccia coi messaggi, e di `${error.message}`. Non serve altro:
 * il tipo e il punto dicono dove guardare, e i dati restano dove sono.
 */
object FluidLogFailure {
  /** Quante cause si seguono al più: oltre, la catena finisce con «←…». */
  const val MaxCauses: Int = 6

  /**
   * [error] come una riga per il registro: `Classe ← CausaPrima ← CausaUltima (in Classe.metodo)`. Solo nomi di classi e di
   * metodi, mai un messaggio. Una catena che gira su se stessa si ferma alla prima ripetizione.
   */
  @JvmStatic
  fun describe(error: Throwable): String {
    val chain = ArrayList<Throwable>()
    var current: Throwable? = error
    var cut = false
    while (current != null) {
      val link: Throwable = current
      if (chain.any { it === link }) break
      if (chain.size >= MaxCauses) {
        cut = true
        break
      }
      chain += link
      current = link.cause
    }
    val names = chain.joinToString(" ← ") { shortName(it.javaClass.name) } + if (cut) " ←…" else ""
    val frame = chain.last().stackTrace.firstOrNull() ?: return names
    return "$names (in ${shortName(frame.className)}.${frame.methodName})"
  }

  /** `java.io.FileNotFoundException` → `FileNotFoundException`; una classe annidata resta `Esterna$Interna`. */
  private fun shortName(name: String): String = name.substringAfterLast('.')
}
