package dev.antigravity.fluidglass.contract

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable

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
 */
@Immutable
data class RegiaStart(
  val step: Step = Step.Drop, val hour: Float? = null, val place: String? = null, val phrases: Boolean = true,
  val script: String? = null, val bare: Boolean = false, val touch: Boolean = false, val store: Int? = null,
)
