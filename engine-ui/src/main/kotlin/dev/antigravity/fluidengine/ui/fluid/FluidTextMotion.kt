package dev.antigravity.fluidengine.ui.fluid

/**
 * I numeri di movimento del testo che si muove (F8.1): le parole e le righe che arrivano sfocate e si mettono a fuoco, le
 * cifre che scorrono, il testo che si espande, l'immagine che arriva. Stanno qui, in un profilo loro, come chiedono le
 * regole del piano («ogni numero di movimento sta nei profili o in `FluidMotion`»), e ognuno dice la fonte e la fiducia
 * oppure «a occhio» con la data.
 *
 * La sfocatura segue la grammatica del contenuto di R7 (F3.4, [GlassContentDefaults]): σ in frazione dell'altezza della
 * sagoma, che per il testo è l'altezza delle maiuscole ([CapHeight] della dimensione del carattere).
 */
object FluidTextMotion {
  /**
   * Quanto ci mette **ogni carattere** che arriva a mettersi a fuoco: **400 ms veri**, come Apple. È `elementDuration`
   * dell'effetto di comparsa del testo di WWDC24 10151 («Create custom visual effects with SwiftUI», 14:01,
   * `AppearanceEffectRenderer`, un glifo alla volta), scelta di Alessio del 28 novembre 2026 (M7: «carattere per
   * carattere, circa 400 ms come Apple»). Il tempo è lineare: le curve di [ArrivalEasing] si calcolano sul tempo, non su
   * una maschera già curvata (fino a M7 i «260 ms» di una parola erano ~65 ms veri). È il tempo di [FluidRevealMillis].
   */
  const val ArrivalMillis: Int = 400

  /**
   * Il passo fra due caratteri dello stesso pezzo, quando non c'è fretta: **16 ms** (circa 60 caratteri al secondo, due
   * fotogrammi a 120 Hz). A occhio il 28 novembre 2026 (M7). Con un modello più veloce il passo si stringe da solo, perché
   * ogni carattere esce al più [ArrivalSpreadMillis] dopo il suo arrivo, in ordine e a distanze uguali.
   */
  const val CharStaggerMillis: Int = 16

  /**
   * Il ritardo massimo di un carattere dietro al testo arrivato: **200 ms**, quello delle parole di F8.1. I caratteri in
   * attesa escono a distanze uguali fra adesso e la loro scadenza: un pezzo di 60 caratteri non nasce tutto insieme in
   * fondo alla finestra (F8.1 lo faceva dalla nona parola in poi), ma uno dopo l'altro.
   */
  const val ArrivalSpreadMillis: Int = 200

  /**
   * Quanto il testo mostrato resta indietro rispetto a quello arrivato, di serie: **16 ms**, «qualche millisecondo» (scelta
   * di Alessio del 28 novembre 2026). È il tempo per impaginare il testo nuovo prima di mostrarlo; in più l'ultima parola,
   * se è a metà, aspetta la sua fine ([TailHoldMillis]), così non compare su una riga per saltare sull'altra. L'app ne
   * può chiedere di più con [FluidTextArrival.lagMillis] (PampAI, per avere il Markdown già calcolato quando appare).
   */
  const val ArrivalLagMillis: Int = 16

  /**
   * Quanto aspetta al più l'ultima parola a metà (un pezzo che finisce dentro una parola) prima di comparire lo stesso:
   * **200 ms**, il ritardo massimo. Un modello manda il pezzo dopo in 30–110 ms; se tace (uno strumento, una pausa) la
   * parola esce comunque, e solo allora potrebbe andare a capo dopo essere apparsa.
   */
  const val TailHoldMillis: Int = 200

  /**
   * La curva dell'arrivo: `UnitCurve.easeIn` di SwiftUI, la cubica (0,42; 0; 1; 1) del codice di Apple
   * (`AppearanceEffectRenderer`): opacità `easeIn(1,4 · t)` (piena a 0,71 del tempo, 286 ms), sfocatura
   * `picco · easeIn(1 − t)` (scende continua fino alla fine), con `t` il tempo lineare dell'arrivo.
   */
  val ArrivalEasing: androidx.compose.animation.core.Easing = androidx.compose.animation.core.CubicBezierEasing(0.42f, 0f, 1f, 1f)

  /** Quanto corre l'opacità rispetto al tempo: **1,4**, dal codice di Apple (`easeIn.value(at: 1.4 * progress)`). */
  const val ArrivalOpacityRate: Float = 1.4f

  /**
   * Di quanto **sale** un carattere che arriva, in frazione del corpo, di serie: **0,1** (4–5 px a 16 sp sul telefono), per
   * ciò che arriva svelto (le risposte di Aria, il testo generato o dettato). Apple lo fa scendere dalla discesa del carattere
   * (`translationY` da `−descent`, circa 0,21 del corpo); Alessio il 28 novembre 2026: «mentre arrivano salgono di un
   * soffio, non scendono». La sceglie l'app ([FluidTextArrival.rise], scelta di Alessio del 29 novembre 2026); per ciò che
   * deve apparire più lentamente c'è [ArrivalRiseSlow].
   */
  const val ArrivalRise: Float = 0.1f

  /**
   * La salita degli elementi che devono apparire **più lentamente**: **0,2** del corpo (8–9 px a 16 sp sul telefono), quanto
   * la discesa del carattere che usa Apple, ma verso l'alto. Scelta di Alessio del 29 novembre 2026 (M7b): 0,1 per le cose
   * più veloci, 0,2 per quelle più lente.
   */
  const val ArrivalRiseSlow: Float = 0.2f

  /**
   * La molla della salita: risposta **0,35 s**, smorzamento 1. Apple usa `.snappy(duration: 0,35, extraBounce: 0,4)`, che
   * supera il punto d'arrivo e torna indietro: qui senza rimbalzo, perché il carattere sale e basta (non scende). A 400 ms
   * resta lo 0,6% dell'escursione.
   */
  const val ArrivalRiseResponseSeconds: Double = 0.35

  /**
   * Quanto ci mette il testo vecchio a uscire sfocandosi mentre entra il nuovo ([FluidTextExit.Blur]): **300 ms**, il T del
   * contenuto che cambia identità di R7 ([GlassContentDefaults.DurationMs]), con le sue curve ([exitOpacity], [exitBlur]).
   */
  const val ExitMillis: Int = 300

  /**
   * L'opacità del testo che esce a [progress] di [ExitMillis] (0 → 1): quella di chi esce nel contenuto che cambia identità
   * di R7 (1 → 0,75 a 0,3 T, 0,35 a 0,47 T, zero a 0,66 T), così il vecchio è già sfocato e leggero quando il nuovo si
   * legge. Senza sfocatura ([blurred] falso, prima di Android 12) il vecchio è via a 0,45 T: un attimo vuoto vale meno di
   * due testi leggibili uno sopra l'altro. Il primo giro di M7 usava l'arrivo all'indietro, e fra 160 e 250 ms i due testi
   * si leggevano tutti e due.
   */
  fun exitOpacity(progress: Float, blurred: Boolean = true): Float =
    GlassContentCurves.alpha(GlassContentRole.Exit, progress, blurAvailable = blurred)

  /** La sfocatura del testo che esce, in frazione del picco: sale fino al massimo a metà di [ExitMillis] e lì resta (R7). */
  fun exitBlur(progress: Float): Float = GlassContentCurves.blur(GlassContentRole.Exit, progress)

  /**
   * Quanto ci mette una parola a mettersi a fuoco con [FluidTextArrivalUnit.Word]: **260 ms**, a occhio il 23 novembre
   * 2026 (F8.1). Dal 28 novembre (M7) il testo arriva carattere per carattere in [ArrivalMillis]; questo tempo resta per i
   * segni che entrano svelti (il calendario).
   */
  const val WordArrivalMillis: Int = 260

  /**
   * Il passo fra due parole con [FluidTextArrivalUnit.Word]: **24 ms**, a occhio il 23 novembre 2026. Un modello manda le
   * parole a pezzi di 3–10: senza passo un pezzo comparirebbe tutto insieme, ed è proprio quello che Alessio non vuole.
   */
  const val WordStaggerMillis: Int = 24

  /** Il ritardo massimo di una parola con [FluidTextArrivalUnit.Word]: **200 ms**, a occhio il 23 novembre 2026. */
  const val WordSpreadMillis: Int = 200

  /**
   * Quanto ci mette una riga che arriva (il testo che si espande, una risposta che compare intera): **380 ms**, a occhio
   * il 23 novembre 2026, vicino alla molla dell'altezza ([ExpandResponseSeconds]) perché l'ultima riga si mette a fuoco
   * quando la cornice si ferma.
   */
  const val LineArrivalMillis: Int = 380

  /** Il passo fra due righe: **55 ms**, a occhio il 23 novembre 2026 (il «non tutto insieme ma gradualmente» di Alessio). */
  const val LineStaggerMillis: Int = 55

  /** Il ritardo massimo di una riga: **440 ms**, a occhio il 23 novembre 2026: un testo di 30 righe non arriva in due secondi. */
  const val LineSpreadMillis: Int = 440

  /**
   * σ della sfocatura di ciò che arriva, al massimo, in frazione dell'altezza delle maiuscole: **0,20** (F8.1b). Scelta di
   * Alessio del 24 novembre 2026, «più forte, come Apple all'inizio», misurata sulla tavola WWDC24 (sessione 10151, 17:57,
   * il titolo che arriva): adattando una gaussiana sulla prima parola, Apple ha σ ≈ 0,14 al primo fotogramma visibile e
   * ≈ 0,06 a metà dell'arrivo. Noi partiamo un poco più forte. Prima era 0,15, la σ del contenuto di R7.
   *
   * Conta anche *chi si vede*: in Apple c'è **una copia sola** del glifo, che diventa visibile e nitida insieme. Dal 28
   * novembre 2026 (M7) anche qui: il carattere vero resta nascosto finché non è a fuoco, e si vede solo nella sua copia
   * sfocata (prima c'erano due copie, una nitida e una sfocata, e a metà il testo era più scuro di quello finito).
   */
  const val ArrivalPeakBlur: Float = 0.20f

  /** L'altezza delle maiuscole di Inter in frazione del corpo: 0,727 (dai dati del carattere, `capHeight / unitsPerEm`). */
  const val CapHeight: Float = 0.727f

  /**
   * La molla delle cifre che scorrono: risposta **0,5 s**, smorzamento 1. È `.smooth`, l'animazione di serie di
   * `withAnimation` da iOS 17 (`Animation.default` è una molla senza rimbalzo di 0,5 s), con cui gira
   * `contentTransition(.numericText(value:))` nei timer di Orologio e nei saldi di Wallet. Fiducia media: la durata è
   * quella documentata, l'aspetto dei saldi è stato confrontato sulle tavole (F8.1).
   */
  const val DigitResponseSeconds: Double = 0.5

  /**
   * Di quanto viaggia una cifra che esce o entra, in frazione dell'altezza della riga: **0,62**. A occhio il 23 novembre
   * 2026 sui timer di Orologio: la cifra nuova non parte da una riga intera di distanza, sale da poco più di metà riga
   * mentre la vecchia esce sfocandosi.
   */
  const val DigitTravel: Float = 0.62f

  /** σ massima di una cifra in viaggio, in frazione dell'altezza delle maiuscole: **0,15**, come [ArrivalPeakBlur] (R7). */
  const val DigitPeakBlur: Float = 0.15f

  /**
   * Sotto questo intervallo fra due cambi le cifre **non scorrono**: il numero cambia di colpo, come faceva prima. **300 ms**,
   * a occhio il 24 novembre 2026 (F8.1b), poco più di metà della molla: un valore che cambia otto volte al secondo (i
   * decibel del quadrante di Sounds) non diventa un tremolio, e un contatore o un cronometro scorrono come devono.
   */
  const val DigitMinIntervalMillis: Int = 300

  /**
   * La dissolvenza delle cifre col movimento ridotto: **200 ms**, quella di [FluidMotion.crossFade]. Apple col movimento
   * ridotto sostituisce lo scorrimento con una dissolvenza (Riduci movimento, «Preferisci le dissolvenze»).
   */
  const val DigitReducedFadeMillis: Int = 200

  /**
   * La molla dell'altezza del testo che si espande: risposta **0,5 s**, smorzamento 1, quella delle superfici grandi
   * ([FluidMotion.ResponseSmooth]) senza il rimbalzo: il testo che si apre nell'App Store non supera la sua altezza.
   * A occhio il 23 novembre 2026.
   */
  const val ExpandResponseSeconds: Double = 0.5

  /**
   * Quanto ci mette un'immagine che arriva a passare dall'impronta alla foto nitida: **300 ms**, il T del contenuto che
   * cambia identità di R7 ([GlassContentDefaults.DurationMs]). `AsyncImage` di SwiftUI non ha una transizione di serie:
   * l'app la sceglie, e qui è quella del contenuto dell'engine.
   */
  const val ImageArrivalMillis: Int = 300

  /** σ massima dell'immagine che arriva: **6 dp**, a occhio il 23 novembre 2026 (leggera: la foto deve leggersi subito). */
  const val ImageArrivalBlurDp: Float = 6f
}
