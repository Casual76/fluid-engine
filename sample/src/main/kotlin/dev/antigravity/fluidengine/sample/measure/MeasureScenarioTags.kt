package dev.antigravity.fluidengine.sample.measure

/**
 * F7.32f (W1 muse 6 della review R4) · I nodi con cui due scene di misura dichiarano l'effetto del loro gesto, per
 * `MeasureScenarioUiTest`: senza, lo scenario scriveva `INIZIO` e `FINE` anche se il gesto non aveva preso niente.
 * Il loro stato (`stateDescription`) si legge nel blocco della semantica: non ricompone e non cambia la misura.
 */
internal object MeasureScenarioTags {
  /** «capsula-premuta»: «N pressioni», le volte che il dito è sceso sulla capsula. */
  const val Capsule = "misura-capsula"

  /** «f1b-c»: «N viaggi · Forma», i viaggi della forma del palco e quella in cui si è posata ([F1bStagePhase]). */
  const val F1bStage = "misura-palco-f1b"
}
