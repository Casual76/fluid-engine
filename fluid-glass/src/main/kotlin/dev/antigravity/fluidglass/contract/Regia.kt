package dev.antigravity.fluidglass.contract

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import dev.antigravity.fluidglass.world.SandOptions

/**
 * Le riprese (piano, 6). `src/regia` e `src/senzaRegia` definiscono tutte e due `val regia: Regia` nel pacchetto `regia`; la seconda non fa
 * niente. Il guscio la chiama da un punto solo.
 */
interface Regia {
  /** Gli extra di lancio. Nullo: avvio normale. */
  fun start(intent: Intent?): RegiaStart?
  /** Il cerchio del dito e i gesti automatici, sopra tutto il resto. */
  @Composable fun Overlay(start: RegiaStart)
}

/**
 * Come comincia una ripresa. Con una ripresa in corso il passo non si salva.
 * @param phrases falso nasconde le frasi. @param bare niente barra di stato, freccia e contatore. @param script quali gesti rifare da sola.
 * @param levers che cosa si spegne per misurare quanto costa. @param log dove va una riga al secondo, solo nei secondi in cui si disegna.
 */
@Immutable
data class RegiaStart(
  val step: Step = Step.Drop, val hour: Float? = null, val place: String? = null, val phrases: Boolean = true,
  val script: String? = null, val bare: Boolean = false, val touch: Boolean = false, val store: Int? = null,
  val levers: Levers = Levers(), val log: ((String) -> Unit)? = null,
)

/**
 * Le leve di misura. Le scrive solo la Regia, quindi solo `debug` e `film`: di serie non cambiano niente.
 *
 * @param glass quanti pezzi del vetro-guida disegna l'engine; zero, il vetro non c'e'. La sabbia e il dito continuano a vederli tutti.
 * @param tearAt passo 4: a quanti dp di dito si stacca la goccia; zero, la strada di sempre.
 * @param sand cambia la resa della sabbia ([SandOptions]); nullo, quella di serie. Con una leva la resa non scende da sola.
 */
@Immutable
data class Levers(val glass: Int = Int.MAX_VALUE, val tearAt: Float = 0f, val sand: ((SandOptions) -> SandOptions)? = null)
