package dev.antigravity.fluidengine.aiui.aria

/**
 * Che cosa sta facendo Aria: è quello che la Perla ([FluidAriaMark]) mostra.
 *
 * Sette stati, uno per sagoma, perché si riconoscano da lontano senza leggere: una palla e un punto ([Idle]), barre in
 * piedi ([Listening]), gocce che girano ([Thinking]), tre gocce al lavoro ([UsingTools]), righe sdraiate
 * ([Answering]). «Rimpicciolita» **non** è uno stato: è una misura (`size` di [FluidAriaMark]), e da piccola la Perla
 * mostra lo stato che ha, con meno pezzi.
 *
 * [Done] ed [Error] sono **gesti**, non segni: finiscono col logo. In «finito» le gocce tornano a casa e la piccola
 * resta accesa; in «errore» la Perla fa di no e resta rossa, a testa bassa. Sono le scelte di Alessio del secondo giro
 * del prototipo («Ritorno» e «Scossone»).
 */
enum class FluidAriaState {
  /** A riposo: Aria c'è, tranquilla. Respira (da grande) e ogni sei o sette secondi fa un gesto. */
  Idle,

  /** Ti sta sentendo: le colonne salgono con la voce (`level` di [FluidAriaMark]). */
  Listening,

  /** Sta ragionando: la grande si stringe e le gocce le girano attorno. */
  Thinking,

  /** Sta cercando o facendo qualcosa nell'app: tre gocce lavorano a turno. */
  UsingTools,

  /** Sta scrivendo la risposta: righe che si scrivono da sinistra a destra. */
  Answering,

  /** La risposta è pronta: le gocce tornano a casa una alla volta, la piccola resta accesa e ogni tanto manda un segnale. */
  Done,

  /** Qualcosa non è andato: uno scossone, poi rossa e a testa bassa, con un piccolo no ogni tanto. */
  Error,
}
