package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import java.text.BreakIterator
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred

/**
 * Quanto ci mette ogni carattere nuovo a mettersi a fuoco: [FluidTextMotion.ArrivalMillis], **400 ms veri** come Apple
 * (M7, 28 novembre 2026). Fino a M7 era il tempo di una parola, 260 ms sulla carta e ~65 veri.
 */
const val FluidRevealMillis = FluidTextMotion.ArrivalMillis

/**
 * Quanto ci mette una parola riscritta: il riconoscitore che cambia idea su cio' che ha gia' detto,
 * o il modello che chiude un `**`. Piu' corta, perche' al posto della parola vecchia ce n'e' gia'
 * una nuova da leggere.
 */
const val FluidRewriteMillis = 120

private const val NanosPerMilli = 1_000_000L

/** In che pezzi arriva il testo. */
enum class FluidTextArrivalUnit {
  /** Parola per parola, nell'ordine in cui arrivano (F8.1). Dal 28 novembre 2026 il testo generato va per caratteri. */
  Word,

  /**
   * Riga per riga: tutte le parole di una riga insieme, le righe una dopo l'altra. Per chi lo chiede apposta: dalla M7b il
   * testo che compare intero compare e basta ([Whole]).
   */
  Line,

  /**
   * **Carattere per carattere** (M7, scelta di Alessio del 28 novembre 2026: «la cosa più importante è che non sia parola
   * per parola ma carattere per carattere»): ogni grafema ha la sua nascita, nell'ordine, come i glifi dell'effetto di
   * comparsa di Apple (WWDC24 10151). È l'arrivo di serie del testo generato e dettato ([FluidTextArrival.Streaming]).
   */
  Character,

  /**
   * **Tutto insieme, senza animazione**: il testo nuovo compare intero, subito. Scelta di Alessio del 29 novembre 2026 (M7b):
   * «se compare tutto in una volta, non ha animazione». È l'arrivo di serie del testo che compare intero ([FluidArrivingText]:
   * una descrizione caricata, «Cambia») e del resto che si apre dopo «altro» ([FluidExpandableText]). Il testo vecchio,
   * quando il testo cambia, esce come dice [FluidTextArrival.exit]: col preset [FluidTextArrival.Whole] va via di colpo.
   */
  Whole,
}

/**
 * Cosa fa il testo vecchio quando un testo **cambia** (non quando si allunga): lo decide l'app (M7, scelta di Alessio del
 * 28 novembre 2026: «dipende da cosa sceglie l'app e il tipo di utilizzo»).
 */
enum class FluidTextExit {
  /**
   * Esce sfocandosi mentre entra il nuovo, in [FluidTextMotion.ExitMillis]: il contenuto che cambia identità di R7. Di
   * serie: una descrizione che cambia, «Cambia», il riconoscitore che cambia idea, un `**` che si chiude.
   */
  Blur,

  /** Sparisce di colpo e il nuovo arriva sul vuoto: una **risposta rigenerata**, che non è la stessa che cambia. */
  Cut,
}

/**
 * Come arriva il testo nuovo (F8.1, M7): **sfocato, che si mette a fuoco**, e non tutto insieme ma a pezzi, uno dopo
 * l'altro; di serie **carattere per carattere**, ogni carattere in 400 ms veri come Apple, che **sale di un soffio** mentre
 * arriva. È la nota di Alessio: «il testo non appare tutto insieme ma gradualmente, e con il blur», per il testo che si
 * espande e per il testo generato.
 *
 * Il disegno resta un `Text` solo, con un layout solo. Il testo vero si disegna fino al primo carattere non ancora a
 * fuoco; i caratteri che arrivano si disegnano **una volta sola**, nella loro copia sfocata, raggruppati per quanto sono
 * sfocati in al più sei livelli piccoli (alti quanto le righe che arrivano, mai a tutto schermo), ognuno con la
 * sua opacità. Livelli ce ne sono solo mentre qualcosa arriva; da fermo il testo non ridisegna. La sfocatura vuole Android
 * 12; prima restano la dissolvenza e la salita.
 *
 * Col movimento ridotto il testo compare intero, senza sfocatura, senza salita e senza passo.
 *
 * @param unit caratteri (di serie), parole, righe, o tutto insieme senza animazione ([FluidTextArrivalUnit.Whole]).
 * @param staggerMillis il passo fra due pezzi dello stesso arrivo quando non c'è fretta.
 * @param maxSpreadMillis il ritardo massimo di un pezzo sul suo arrivo: con un modello veloce il passo si stringe, i pezzi
 *   restano a distanze uguali e nell'ordine.
 * @param blur falso: solo la dissolvenza, ferma, come prima della 4.0.
 * @param peakBlur σ massima, in frazione dell'altezza delle maiuscole ([FluidTextMotion.ArrivalPeakBlur]).
 * @param lagMillis quanto il testo mostrato resta indietro rispetto a quello arrivato ([FluidTextMotion.ArrivalLagMillis],
 *   qualche millisecondo). In più, finché il testo sta arrivando, l'ultima parola a metà aspetta la sua fine (al più
 *   [FluidTextMotion.TailHoldMillis]), così non compare su una riga per poi saltare sull'altra. Un'app che vuole il
 *   Markdown già calcolato quando il testo appare (PampAI) ne chiede di più, per esempio 300 ms.
 * @param exit cosa fa il testo vecchio quando il testo cambia: di serie esce sfocandosi ([FluidTextExit.Blur]).
 * @param rise di quanto **sale** un carattere mentre arriva, in frazione del corpo; lo sceglie l'app (scelta di Alessio del
 *   29 novembre 2026). Di serie [FluidTextMotion.ArrivalRise], **0,1** (4–5 px a 16 sp sul telefono), per ciò che arriva
 *   svelto: le risposte di Aria, il testo generato o dettato. **0,2** ([FluidTextMotion.ArrivalRiseSlow], 8–9 px) per gli
 *   elementi che devono apparire più lentamente. 0: il carattere arriva fermo. Sale sempre con una molla senza rimbalzo, e
 *   non scende mai.
 * @param waitForWord falso: l'ultima parola non aspetta la sua fine e compare subito (la dettatura, dove il riconoscitore
 *   manda parole intere: [FluidTextArrival.Dictation]). Vero di serie: mentre il testo arriva, una parola a metà aspetta il
 *   resto (al più [FluidTextMotion.TailHoldMillis]) per non saltare a capo dopo essere apparsa.
 */
@Immutable
data class FluidTextArrival(
  val unit: FluidTextArrivalUnit = FluidTextArrivalUnit.Character,
  val staggerMillis: Int = FluidTextMotion.CharStaggerMillis,
  val maxSpreadMillis: Int = FluidTextMotion.ArrivalSpreadMillis,
  val blur: Boolean = true,
  val peakBlur: Float = FluidTextMotion.ArrivalPeakBlur,
  val lagMillis: Int = FluidTextMotion.ArrivalLagMillis,
  val exit: FluidTextExit = FluidTextExit.Blur,
  val rise: Float = FluidTextMotion.ArrivalRise,
  val waitForWord: Boolean = true,
) {
  init {
    require(staggerMillis >= 0 && maxSpreadMillis >= 0 && lagMillis >= 0) { "passo, ritardo e attesa non possono essere negativi" }
    require(peakBlur >= 0f && peakBlur.isFinite()) { "sfocatura non valida: $peakBlur" }
    require(rise >= 0f && rise.isFinite()) { "salita non valida: $rise" }
  }

  companion object {
    /** Il testo generato o dettato: carattere per carattere, sfocato (di serie in [FluidRevealingText] e `FluidMarkdown`). */
    val Streaming: FluidTextArrival = FluidTextArrival()

    /**
     * La dettatura: carattere per carattere come [Streaming], ma l'ultima parola **compare subito**, senza aspettare la
     * parola dopo (scelta di Alessio del 29 novembre 2026, M7b): il riconoscitore manda parole intere. La usa la riga della
     * voce del composer di `engine-ai-ui`.
     */
    val Dictation: FluidTextArrival = FluidTextArrival(waitForWord = false)

    /**
     * Il testo che compare intero: **compare e basta**, senza animazione ([FluidTextArrivalUnit.Whole], scelta di Alessio
     * del 29 novembre 2026). Di serie in [FluidArrivingText] e [FluidExpandableText]. Quando il testo cambia, **anche il
     * vecchio va via di colpo** ([FluidTextExit.Cut], scelta di Alessio del 29 novembre 2026, 13:00): il cambio non ha
     * nessuna animazione. Con l'uscita sfocata il vecchio restava nitido per i primi ~80 ms sopra il nuovo già pieno, e
     * si leggevano due testi uno sopra l'altro. L'app può chiederla lo stesso: `Whole.copy(exit = FluidTextExit.Blur)`.
     */
    val Whole: FluidTextArrival =
      FluidTextArrival(unit = FluidTextArrivalUnit.Whole, staggerMillis = 0, maxSpreadMillis = 0, exit = FluidTextExit.Cut)

    /**
     * Riga per riga, sfocato, per chi lo chiede apposta: fino alla M7 era l'arrivo del testo che compare intero e di quello
     * che si apre; dal 29 novembre 2026 quelli compaiono e basta ([Whole]).
     */
    val Lines: FluidTextArrival = FluidTextArrival(
      unit = FluidTextArrivalUnit.Line,
      staggerMillis = FluidTextMotion.LineStaggerMillis,
      maxSpreadMillis = FluidTextMotion.LineSpreadMillis,
    )

    /** La sola dissolvenza, senza sfocatura, senza salita e senza passo: il testo che arrivava prima della 4.0. */
    val Fade: FluidTextArrival = FluidTextArrival(staggerMillis = 0, maxSpreadMillis = 0, blur = false, rise = 0f)
  }
}

/**
 * Testo che *arriva*: i caratteri nuovi arrivano sfocati, salgono di un soffio e si mettono a fuoco in [revealMillis];
 * quelli gia' visti restano fermi. Un unico `Text`, un solo layout ([FluidTextArrival]).
 *
 * Il primo testo mai visto non si anima (la riapertura di una chat, il cambio di chiave dell'item alla prima risposta), a
 * meno che [animateFirst] non dica che il testo sta proprio nascendo. Con il movimento ridotto dal sistema tutto compare
 * com'e', anche cio' che stava arrivando.
 *
 * L'orologio e' un `LaunchedEffect` che gira solo finche' c'e' qualcosa da rivelare e scrive `now` in uno stato letto
 * **solo nel disegno**: avanzare l'orologio invalida il disegno di questo `Text`, non ricompone niente.
 *
 * @param reveal il testo sta ancora arrivando. Falso (a fine risposta, o per una risposta vecchia): il testo nuovo non si
 *   anima piu', ma i caratteri gia' in volo finiscono il loro arrivo, e cosi' il testo arrivato insieme al «fatto». Resta lo
 *   stesso nodo, quindi il passaggio da "arriva" a "e' arrivato" non rifa' il layout ne' sposta niente. Vero, l'ultima
 *   parola a meta' aspetta la sua fine ([FluidTextArrival.lagMillis]).
 * @param arrival come arriva il testo nuovo e come esce quello vecchio: di serie carattere per carattere e sfocato (M7);
 *   [FluidTextArrival.Fade] e' la sola dissolvenza di prima.
 */
@Composable
fun FluidRevealingText(
  text: AnnotatedString,
  style: TextStyle,
  color: Color,
  modifier: Modifier = Modifier,
  maxLines: Int = Int.MAX_VALUE,
  overflow: TextOverflow = TextOverflow.Clip,
  onTextLayout: ((TextLayoutResult) -> Unit)? = null,
  revealMillis: Int = FluidRevealMillis,
  rewriteMillis: Int = FluidRewriteMillis,
  softWrap: Boolean = true,
  animateFirst: Boolean = false,
  reveal: Boolean = true,
  arrival: FluidTextArrival = FluidTextArrival.Streaming,
) {
  FluidRevealingTextCore(
    text = text,
    style = style,
    color = color,
    modifier = modifier,
    maxLines = maxLines,
    overflow = overflow,
    onTextLayout = onTextLayout,
    revealMillis = revealMillis,
    rewriteMillis = rewriteMillis,
    softWrap = softWrap,
    animateFirst = animateFirst,
    reveal = reveal,
    arrival = arrival,
    rewriteArrives = false,
  )
}

/**
 * Un testo che **compare intero**: una risposta che compare, una descrizione caricata, un testo che cambia identità. Dal
 * 29 novembre 2026 (M7b, scelta di Alessio: «se compare tutto in una volta, non ha animazione») il testo nuovo **compare e
 * basta** ([FluidTextArrival.Whole]); quando [text] cambia, quello che resta uguale non si muove e il vecchio esce come dice
 * `arrival.exit`: di serie **va via di colpo** (il cambio non ha animazione); `Whole.copy(exit = FluidTextExit.Blur)` lo
 * fa uscire sfocandosi, con le curve di chi esce di R7. Chi vuole ancora le righe che arrivano lo chiede apposta con
 * [FluidTextArrival.Lines].
 *
 * È [FluidRevealingText] col testo che cambia trattato come un arrivo: lo stesso primitivo del testo generato da PampAI e
 * del testo che si espande ([FluidExpandableText]).
 *
 * @param animateFirst falso: il testo che c'è alla prima composizione è già dentro (una pagina riaperta). Con l'arrivo di
 *   serie non cambia niente: il testo compare comunque intero.
 */
@Composable
fun FluidArrivingText(
  text: String,
  modifier: Modifier = Modifier,
  style: TextStyle = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
  color: Color = Color.Unspecified,
  animateFirst: Boolean = true,
  arrival: FluidTextArrival = FluidTextArrival.Whole,
  maxLines: Int = Int.MAX_VALUE,
) {
  val ink = if (color.isSpecified) color else style.color.takeIf { it.isSpecified }
    ?: androidx.compose.material3.LocalContentColor.current
  val annotated = remember(text) { AnnotatedString(text) }
  FluidRevealingTextCore(
    text = annotated,
    style = style,
    color = ink,
    modifier = modifier,
    maxLines = maxLines,
    overflow = TextOverflow.Clip,
    onTextLayout = null,
    revealMillis = if (arrival.unit == FluidTextArrivalUnit.Line) FluidTextMotion.LineArrivalMillis else FluidRevealMillis,
    rewriteMillis = if (arrival.unit == FluidTextArrivalUnit.Line) FluidTextMotion.LineArrivalMillis else FluidRevealMillis,
    softWrap = true,
    animateFirst = animateFirst,
    reveal = true,
    arrival = arrival,
    rewriteArrives = true,
    holdTail = false,
  )
}

/**
 * Il cuore comune: [rewriteArrives] vero tratta un testo riscritto come un testo che arriva (col passo e la durata
 * dell'arrivo), ed è quello che serve al testo che si espande, dove «… altro» lascia il posto al resto del paragrafo.
 * [holdTail] falso: il testo è sempre intero (un paragrafo già finito di un Markdown che arriva, un testo che compare
 * intero), e l'ultima parola non aspetta niente.
 */
@Composable
internal fun FluidRevealingTextCore(
  text: AnnotatedString,
  style: TextStyle,
  color: Color,
  modifier: Modifier,
  maxLines: Int,
  overflow: TextOverflow,
  onTextLayout: ((TextLayoutResult) -> Unit)?,
  revealMillis: Int,
  rewriteMillis: Int,
  softWrap: Boolean,
  animateFirst: Boolean,
  reveal: Boolean,
  arrival: FluidTextArrival,
  rewriteArrives: Boolean,
  holdTail: Boolean = true,
) {
  val policy = LocalFluidMotionPolicy.current
  val reducedMotion = policy.reducedMotion
  val tracker = remember { RevealTracker() }
  val clock = remember { RevealClock() }
  val layout = remember { LayoutHolder() }
  val memory = remember { RevealMemory() }
  val graphics = LocalGraphicsContext.current
  val ghost = remember(graphics) { RevealGhost(graphics, RevealLayers) }
  DisposableEffect(ghost) { onDispose { ghost.release() } }
  val probe = LocalFluidRevealProbe.current
  val lead = LocalFluidRevealLead.current
  // «Sta arrivando» vale anche un passaggio dopo la fine (il testo arrivato insieme al «fatto») e finché qualcosa è in
  // volo: la fine della risposta non chiude i caratteri a metà strada (fino a M7 si chiudevano in un fotogramma).
  val animating = !reducedMotion && (reveal || memory.revealing || tracker.hasWork)
  val open = reveal && holdTail && arrival.waitForWord && arrival.unit != FluidTextArrivalUnit.Line &&
    arrival.unit != FluidTextArrivalUnit.Whole
  // Il testo che compare intero non ha animazione (M7b): niente pezzi in arrivo, solo l'uscita del vecchio.
  val incoming = if (arrival.unit == FluidTextArrivalUnit.Whole) 0 else revealMillis
  val rewriting = if (arrival.unit == FluidTextArrivalUnit.Whole) 0 else rewriteMillis
  // In composizione, prima del layout e del disegno del fotogramma: quando il testo nuovo viene disegnato la prima volta il
  // tracker sa gia' quali caratteri nascondere. In un effetto sarebbe un fotogramma tardi, e quel fotogramma mostrerebbe i
  // caratteri nuovi interi prima di sfumarli.
  remember(text, animating, open, reducedMotion) {
    tracker.update(
      newText = text.text,
      revealNanos = if (animating) incoming * NanosPerMilli else 0L,
      rewriteNanos = if (animating) rewriting * NanosPerMilli else 0L,
      animateFirst = animateFirst,
      staggerNanos = arrival.staggerMillis * NanosPerMilli,
      spreadNanos = arrival.maxSpreadMillis * NanosPerMilli,
      unit = arrival.unit,
      rewriteArrives = rewriteArrives,
      lagNanos = arrival.lagMillis * NanosPerMilli,
      open = open,
      reduced = reducedMotion,
      exitNanos = if (animating && arrival.exit == FluidTextExit.Blur) FluidTextMotion.ExitMillis * NanosPerMilli else 0L,
    )
    // Il testo vecchio che esce si disegna dal suo layout: quello di adesso, prima che arrivi il nuovo.
    if (tracker.takeLeavingStart()) layout.leaving = layout.result
    if (!tracker.leaving) layout.leaving = null
    lead?.follow(tracker, Long.MIN_VALUE)
    // Una voce d'elenco ancora vuota mentre il testo arriva: il suo segno aspetta il primo carattere.
    if (lead != null && text.text.isBlank()) lead.hide(reveal && animateFirst && !reducedMotion)
    probe?.invoke(tracker, Long.MIN_VALUE)
    // Il valore ricordato non serve a nessuno (conta l'aggiornamento qui sopra): e' un Boolean solo perche' `remember`
    // non deve restituire `Unit` (RememberReturnType), e il comportamento e' lo stesso.
    tracker.hasWork.also { clock.active.value = it }
  }
  SideEffect { memory.revealing = reveal }
  LaunchedEffect(text, animating, open, policy.durationScale) {
    if (!tracker.hasWork) {
      if (reducedMotion) ghost.release()
      return@LaunchedEffect
    }
    // Una precomposizione può precedere di molto la misura. Il passo per righe richiede il layout di questo testo.
    layout.awaitText(text.text)
    while (true) {
      val frame = withFrameNanos { it }
      val now = clock.advance(frame, policy.durationScale)
      tracker.stamp(now, layout.result, frame, policy.durationScale)
      clock.now.longValue = now
      lead?.follow(tracker, now)
      probe?.invoke(tracker, now)
      if (tracker.settle(now)) {
        clock.active.value = false
        layout.leaving = null
        lead?.follow(tracker, now)
        // I livelli servono solo mentre qualcosa arriva: in una chat lunga non restano cento livelli.
        ghost.release()
        break
      }
    }
  }
  val blurOn = arrival.blur && arrival.peakBlur > 0f && RevealGhost.Available
  val riseOn = arrival.rise > 0f
  Text(
    text = text,
    style = style,
    color = color,
    maxLines = maxLines,
    overflow = overflow,
    softWrap = softWrap,
    onTextLayout = { result ->
      tracker.splitWrappedRuns(result)
      layout.result = result
      onTextLayout?.invoke(result)
    },
    modifier = modifier
      // Un livello suo, senza ritaglio e senza fuori schermo: l'orologio invalida solo questo disegno, e l'alone sfocato
      // sopra la prima riga e sotto l'ultima non viene tagliato ai limiti del nodo (fino a M7 il layer fuori schermo lo
      // tagliava).
      .graphicsLayer { }
      .drawWithContent {
        if (!clock.active.value) {
          drawContent()
          return@drawWithContent
        }
        val result = layout.result ?: return@drawWithContent
        val fontPx = fontSizePx(style)
        drawArrival(
          result = result,
          tracker = tracker,
          now = clock.now.longValue,
          ghost = ghost,
          peakPx = if (blurOn) arrival.peakBlur * FluidTextMotion.CapHeight * fontPx else 0f,
          risePx = if (riseOn) arrival.rise * fontPx else 0f,
          fontPx = fontPx,
          leaving = layout.leaving,
        )
      },
  )
}

// ---- le curve, sul tempo vero -----------------------------------------------------------------------------------------

/** L'opacità di un carattere a [progress] del suo arrivo (0 → 1, tempo lineare): `easeIn(1,4 · t)`, come Apple. */
internal fun fluidArrivalOpacity(progress: Float): Float =
  if (progress <= 0f) 0f else FluidTextMotion.ArrivalEasing.transform((FluidTextMotion.ArrivalOpacityRate * progress).coerceIn(0f, 1f))

/** La sfocatura a [progress], in frazione del picco: `easeIn(1 − t)`, come Apple; 1 all'inizio, 0 alla fine. */
internal fun fluidArrivalBlur(progress: Float): Float =
  FluidTextMotion.ArrivalEasing.transform((1f - progress).coerceIn(0f, 1f))

/**
 * Quanto manca della salita a [progress], in frazione dell'escursione: 1 all'inizio (il carattere è un soffio sotto il suo
 * posto), 0 alla fine. Una molla senza rimbalzo di [FluidTextMotion.ArrivalRiseResponseSeconds], sul tempo di un arrivo di
 * serie ([FluidTextMotion.ArrivalMillis]): un arrivo più corto (una riscrittura) la fa più svelta, e finisce con lui.
 */
internal fun fluidArrivalRise(progress: Float): Float {
  if (progress >= 1f) return 0f
  if (progress <= 0f) return 1f
  val omega = 2.0 * Math.PI / FluidTextMotion.ArrivalRiseResponseSeconds
  val tau = omega * progress * FluidTextMotion.ArrivalMillis / 1000.0
  return ((1.0 + tau) * exp(-tau)).toFloat()
}

/** L'inverso della curva dell'arrivo: il punto in cui `ArrivalEasing` vale [y] (per la salita di un livello di sfocatura). */
internal fun fluidArrivalEasingInverse(y: Float): Float {
  if (y <= 0f) return 0f
  if (y >= 1f) return 1f
  var lo = 0f
  var hi = 1f
  repeat(24) {
    val mid = (lo + hi) / 2f
    if (FluidTextMotion.ArrivalEasing.transform(mid) < y) lo = mid else hi = mid
  }
  return (lo + hi) / 2f
}

private fun DrawScope.fontSizePx(style: TextStyle): Float =
  if (style.fontSize.isSpecified) style.fontSize.toPx() else 16.sp.toPx()

// ---- il disegno ------------------------------------------------------------------------------------------------------

/** In quanti gradini si divide la sfocatura: un livello per gradino ([blurLevel]). */
internal const val MaxBlurLevels = 6

/** I livelli di un testo che arriva: al più [MaxBlurLevels] gruppi sfocati, più l'uscita del testo vecchio. */
internal const val RevealLayers = MaxBlurLevels + 1

/** L'indice del livello del testo che esce. */
private const val LeavingLayer = RevealLayers - 1

private const val HalfPixel = 0.5f

/** Sotto questa σ un carattere è nitido. */
private const val SharpSigma = 0.25f

/**
 * Il gradino di sfocatura di σ = [sigma]: [MaxBlurLevels] gradini **fitti vicino al nitido e larghi in alto** (sulla
 * radice di σ / picco), perché uno scalino di σ si vede su una lettera quasi a fuoco e non su una quasi trasparente.
 * Dieci gradini uguali (il primo giro di M7) davano fino a 40 livelli per fotogramma con un modello veloce; sei bastano.
 */
internal fun blurLevel(sigma: Float, peakPx: Float): Int =
  if (sigma < SharpSigma || peakPx <= 0f) 0 else (MaxBlurLevels * kotlin.math.sqrt(sigma / peakPx)).roundToInt().coerceIn(1, MaxBlurLevels)

/** La σ di un gradino: `picco · (gradino / gradini)²`, mai sotto il mezzo pixel. */
internal fun levelSigma(level: Int, peakPx: Float): Float {
  val f = level.toFloat() / MaxBlurLevels
  return maxOf(HalfPixel, peakPx * f * f)
}

/** Un carattere è a fuoco quando è pieno e la salita è sotto il quarto di pixel. */
private const val SharpRise = 0.25f

/**
 * Disegna un testo che sta arrivando. Il testo vero fino al primo carattere non ancora a fuoco (due ritagli rettangolari:
 * le righe sopra e il pezzo di riga prima); poi i caratteri in volo, ognuno **una volta sola**, raggruppati per livello di
 * sfocatura: ogni gruppo è un livello piccolo (le sue righe, più il margine della sfocatura), spostato della sua salita,
 * con l'opacità di ogni carattere stampata in `DstIn` sulla sua cella. I caratteri non ancora nati non si disegnano.
 * Dietro, se c'è, il testo vecchio che esce, dal suo layout.
 *
 * I ritagli sono solo rettangoli: niente maschere a path (vedi «Ritagli a path e maschere»), e `Layout.draw` di Android
 * disegna solo le righe che toccano il ritaglio, quindi un gruppo disegna una riga o due, non il paragrafo.
 */
private fun ContentDrawScope.drawArrival(
  result: TextLayoutResult,
  tracker: RevealTracker,
  now: Long,
  ghost: RevealGhost,
  peakPx: Float,
  risePx: Float,
  fontPx: Float,
  leaving: TextLayoutResult?,
) {
  val pad = fontPx
  if (leaving != null && tracker.leaving) drawLeaving(leaving, tracker, now, ghost, peakPx, pad)
  val tokens = tracker.revealing
  val n = tokens.size
  ghost.ensure(n)
  val levels = ghost.levels
  val alphas = ghost.alphas
  // Senza sfocatura (prima di Android 12) i gradini sono della salita.
  val riseStep = maxOf(HalfPixel, risePx / MaxBlurLevels)
  val visibleEnd = result.visibleEnd()
  val bidi = ghost.bidi
  var first = -1
  for (i in 0 until n) {
    val token = tokens[i]
    token.place(result, bidi)
    val progress = token.progress(now)
    if (progress < 0f || token.start >= visibleEnd) {
      levels[i] = -1
      alphas[i] = 0f
      if (first < 0) first = i
      continue
    }
    val alpha = fluidArrivalOpacity(progress)
    val rise = risePx * fluidArrivalRise(progress)
    val level = when {
      peakPx > 0f -> blurLevel(peakPx * fluidArrivalBlur(progress), peakPx)
      risePx > 0f -> (rise / riseStep).roundToInt().coerceIn(0, MaxBlurLevels)
      else -> if (alpha >= 0.999f) 0 else 1
    }
    val sharp = level == 0 && alpha >= 0.999f && rise < SharpRise
    levels[i] = if (sharp) 0 else maxOf(level, 1)
    alphas[i] = alpha
    if (!sharp && first < 0) first = i
  }
  // Il testo vero, fino al primo carattere che non è ancora a fuoco.
  if (first < 0) {
    drawContent()
    return
  }
  val front = tokens[first]
  if (front.top > 0f) clipRect(-pad, -pad, size.width + pad, front.top) { this@drawArrival.drawContent() }
  if (front.mixed) {
    // R6-C3 (review R6 W3, Sol 2) · Sulla riga mista il testo vero è fatto dei caratteri prima del fronte, dove il layout
    // li mette: nel tratto rovesciato il bordo del fronte cade dall'altra parte, e il ritaglio fino a lui copriva le lettere
    // in attesa e lasciava fuori quella già letta. Ai capi della riga il margine di sempre, per ciò che sporge.
    val spans = bidi.frontSpans(result, front.line, front.start)
    val lineLeft = result.getLineLeft(front.line)
    val lineRight = result.getLineRight(front.line)
    var k = 0
    while (k < spans.size) {
      val l = if (spans[k] <= lineLeft + HalfPixel) -pad else spans[k]
      val r = if (spans[k + 1] >= lineRight - HalfPixel) size.width + pad else spans[k + 1]
      clipRect(l, front.top, r, front.bottom) { this@drawArrival.drawContent() }
      k += 2
    }
  } else if (front.rtl) {
    clipRect(front.edge, front.top, size.width + pad, front.bottom) { this@drawArrival.drawContent() }
  } else {
    clipRect(-pad, front.top, front.edge, front.bottom) { this@drawArrival.drawContent() }
  }
  // Le celle dei pezzi dal fronte in poi: una volta per fotogramma, in posti riusati.
  val cells = ghost.cells
  for (i in first until n) cellOf(tokens, i, size.width, pad, cells, i * 4)
  // I caratteri già a fuoco dopo il fronte (una riscrittura corta finita prima): nitidi, senza livello.
  for (i in first until n) {
    if (levels[i] != 0) continue
    val token = tokens[i]
    if (token.mixed) {
      val spans = token.spans
      var k = 0
      while (k < spans.size) {
        clipRect(spans[k], token.top, spans[k + 1], token.bottom) { this@drawArrival.drawContent() }
        k += 2
      }
      continue
    }
    clipRect(cells[i * 4], cells[i * 4 + 1], cells[i * 4 + 2], cells[i * 4 + 3]) { this@drawArrival.drawContent() }
  }
  // Un livello per gradino di sfocatura (o di salita, senza sfocatura).
  var layerIndex = 0
  for (level in 1..MaxBlurLevels) {
    var any = false
    for (i in first until n) if (levels[i] == level) { any = true; break }
    if (!any) continue
    if (layerIndex >= LeavingLayer) break
    val sigma = if (peakPx > 0f) levelSigma(level, peakPx) else 0f
    val dy = when {
      peakPx > 0f && risePx > 0f -> risePx * ghost.riseAtLevel(level)
      risePx > 0f -> level * riseStep
      else -> 0f
    }
    drawLevel(tokens, first, n, level, ghost, sigma, dy, ghost.layer(layerIndex++))
    ghost.diagnostics.layers++
  }
}

/** Il gruppo di un livello: le sue celle in righe, spostate della salita, sfocate, ogni carattere con la sua opacità. */
private fun ContentDrawScope.drawLevel(
  tokens: List<RevealToken>,
  first: Int,
  n: Int,
  level: Int,
  ghost: RevealGhost,
  sigma: Float,
  dy: Float,
  layer: GraphicsLayer,
) {
  val levels = ghost.levels
  val alphas = ghost.alphas
  val cells = ghost.cells
  var left = Float.POSITIVE_INFINITY
  var top = Float.POSITIVE_INFINITY
  var right = Float.NEGATIVE_INFINITY
  var bottom = Float.NEGATIVE_INFINITY
  for (i in first until n) {
    if (levels[i] != level) continue
    left = minOf(left, cells[i * 4])
    top = minOf(top, cells[i * 4 + 1])
    right = maxOf(right, cells[i * 4 + 2])
    bottom = maxOf(bottom, cells[i * 4 + 3])
  }
  val margin = ceil(sigma * 3f).toInt() + 1
  val originX = floor(left).toInt() - margin
  val originY = floor(top + minOf(0f, dy)).toInt() - margin
  val width = ceil(right).toInt() + margin - originX
  val height = ceil(bottom + maxOf(0f, dy)).toInt() + margin - originY
  if (width <= 0 || height <= 0) return
  ghost.diagnostics.pixels += width.toLong() * height
  val content = this
  layer.record(IntSize(width, height)) {
    translate(-originX.toFloat(), -originY.toFloat() + dy) {
      // Le celle consecutive sulla stessa riga sono un ritaglio solo: una riga, un disegno del testo.
      var i = first
      while (i < n) {
        if (levels[i] != level) {
          i++
          continue
        }
        // R6-C3: sulla riga mista un pezzo per volta, coi suoi tratti: due pezzi vicini nel testo non lo sono per forza
        // sulla riga, e il ritaglio unico prendeva anche i caratteri in mezzo.
        if (tokens[i].mixed) {
          val spans = tokens[i].spans
          var k = 0
          while (k < spans.size) {
            clipRect(spans[k], cells[i * 4 + 1], spans[k + 1], cells[i * 4 + 3]) { content.drawContent() }
            ghost.diagnostics.textDraws++
            k += 2
          }
          i++
          continue
        }
        var segLeft = cells[i * 4]
        var segRight = cells[i * 4 + 2]
        var j = i + 1
        while (j < n && levels[j] == level && tokens[j].line == tokens[i].line) {
          segLeft = minOf(segLeft, cells[j * 4])
          segRight = maxOf(segRight, cells[j * 4 + 2])
          j++
        }
        clipRect(segLeft, cells[i * 4 + 1], segRight, cells[i * 4 + 3]) { content.drawContent() }
        ghost.diagnostics.textDraws++
        i = j
      }
      // L'opacità di ogni carattere, sulla sua cella.
      for (k in first until n) {
        if (levels[k] != level || alphas[k] >= 0.999f) continue
        if (tokens[k].mixed) {
          val spans = tokens[k].spans
          var s = 0
          while (s < spans.size) {
            drawRect(
              Color.Black,
              Offset(spans[s], cells[k * 4 + 1]),
              Size(spans[s + 1] - spans[s], cells[k * 4 + 3] - cells[k * 4 + 1]),
              alpha = alphas[k],
              blendMode = BlendMode.DstIn,
            )
            s += 2
          }
          continue
        }
        drawRect(
          Color.Black,
          Offset(cells[k * 4], cells[k * 4 + 1]),
          Size(cells[k * 4 + 2] - cells[k * 4], cells[k * 4 + 3] - cells[k * 4 + 1]),
          alpha = alphas[k],
          blendMode = BlendMode.DstIn,
        )
      }
    }
  }
  layer.topLeft = IntOffset(originX, originY)
  layer.alpha = 1f
  layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
  layer.renderEffect = ghost.blur(sigma)
  drawLayer(layer)
}

/** Il testo vecchio che esce, tutto insieme, dal suo layout e nelle sue righe, con le curve di chi esce di R7. */
private fun ContentDrawScope.drawLeaving(
  old: TextLayoutResult,
  tracker: RevealTracker,
  now: Long,
  ghost: RevealGhost,
  peakPx: Float,
  pad: Float,
) {
  val progress = tracker.leavingProgress(now)
  val alpha = FluidTextMotion.exitOpacity(progress, blurred = peakPx > 0f)
  val fading = tracker.leavingFading
  if (alpha <= 0.004f) return
  val sigma = peakPx * FluidTextMotion.exitBlur(progress)
  val length = old.layoutInput.text.length
  val from = tracker.leavingFrom.coerceIn(0, length)
  val to = tracker.leavingTo.coerceIn(from, length)
  if (to <= from) return
  val margin = ceil(sigma * 3f).toInt() + 1
  val firstLine = old.getLineForOffset(from)
  val lastLine = old.getLineForOffset((to - 1).coerceAtLeast(from))
  // Dentro i limiti del nodo (più il margine della sfocatura): un testo nuovo più corto non lascia il vecchio sopra ciò
  // che sta sotto.
  val limit = size.height + margin
  val width = ceil(maxOf(size.width, old.size.width.toFloat()) + 2 * pad).toInt() + 2 * margin
  val height = ceil(minOf(old.size.height.toFloat(), limit)).toInt() + 2 * margin
  if (height <= 2 * margin) return
  val layer = ghost.layer(LeavingLayer)
  val originX = -pad.toInt() - margin
  val originY = -margin
  ghost.diagnostics.pixels += width.toLong() * height
  layer.record(IntSize(width, height)) {
    translate(-originX.toFloat(), -originY.toFloat()) {
      for (line in firstLine..lastLine) {
        val top = old.getLineTop(line)
        if (top >= limit) break
        val bottom = minOf(old.getLineBottom(line), limit)
        // R6-C3: su una riga mista escono i caratteri [from, to) dove il layout vecchio li mette, non il tratto fra i loro
        // bordi nel verso del paragrafo (che sul tratto rovesciato prendeva il prefisso che resta).
        if (ghost.leavingBidi.mixed(old, line)) {
          val spans = ghost.leavingBidi.spans(old, line, from, to)
          var k = 0
          while (k < spans.size) {
            clipRect(spans[k], top, spans[k + 1], bottom) { drawText(old) }
            ghost.diagnostics.textDraws++
            k += 2
          }
          continue
        }
        val rtl = old.getParagraphDirection(old.getLineStart(line)) == ResolvedTextDirection.Rtl
        var l = -pad
        var r = old.size.width + pad
        if (line == firstLine) {
          val x = old.getHorizontalPosition(from, usePrimaryDirection = true)
          if (rtl) r = x else l = x
        }
        if (line == lastLine && to < length && old.getLineForOffset(to) == line) {
          val x = old.getHorizontalPosition(to, usePrimaryDirection = true)
          if (rtl) l = maxOf(l, x) else r = minOf(r, x)
        }
        if (r > l) {
          clipRect(l, top, r, bottom) { drawText(old) }
          ghost.diagnostics.textDraws++
        }
      }
      // Da maskFrom si vedono solo i pezzi tolti: gli altri caratteri proseguono nel testo nuovo.
      val maskFrom = tracker.leavingMaskFrom
      if (maskFrom < to) {
        for (k in maxOf(maskFrom, from) until to) {
          if (fading.any { k >= it.start && k < it.end }) continue
          val box = old.getBoundingBox(k)
          val line = old.getLineForOffset(k)
          drawRect(
            Color.Black,
            Offset(minOf(box.left, box.right), old.getLineTop(line)),
            Size(abs(box.right - box.left), old.getLineBottom(line) - old.getLineTop(line)),
            alpha = 0f,
            blendMode = BlendMode.DstIn,
          )
        }
      }
      // I pezzi che arrivavano e sono stati cancellati: ognuno con l'opacità che aveva, sulle sue celle.
      for (piece in fading) {
        val shown = fluidArrivalOpacity(piece.progress(tracker.fadingAt))
        val a = piece.start.coerceIn(0, length)
        val z = piece.end.coerceIn(a, length)
        for (k in a until z) {
          val box = old.getBoundingBox(k)
          val line = old.getLineForOffset(k)
          drawRect(
            Color.Black,
            Offset(minOf(box.left, box.right), old.getLineTop(line)),
            Size(abs(box.right - box.left), old.getLineBottom(line) - old.getLineTop(line)),
            alpha = shown,
            blendMode = BlendMode.DstIn,
          )
        }
      }
    }
  }
  layer.topLeft = IntOffset(originX, originY)
  layer.alpha = alpha
  // Le opacità dei pezzi cancellati vogliono il livello fuori schermo.
  layer.compositingStrategy = if (fading.isEmpty() && tracker.leavingMaskFrom >= to) {
    androidx.compose.ui.graphics.layer.CompositingStrategy.Auto
  } else {
    androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
  }
  layer.renderEffect = ghost.blur(sigma)
  drawLayer(layer)
  ghost.diagnostics.layers++
}

/** Dove finisce il testo che si vede: con `maxLines` il resto è tagliato, e i suoi caratteri non si disegnano. */
private fun TextLayoutResult.visibleEnd(): Int =
  if (lineCount == 0) 0 else getLineEnd(lineCount - 1, visibleEnd = true)

/**
 * La cella di un carattere (o parola) sulla sua riga, in [out] da [at] (sinistra, sopra, destra, sotto): dal suo bordo
 * d'inizio a quello del pezzo dopo sulla stessa riga (lo spazio dopo compreso), o fino alla fine della riga più [pad] per
 * l'ultimo. Le celle si toccano senza sovrapporsi: ogni pixel della riga è di un pezzo solo, e nessuno si disegna due volte.
 */
private fun cellOf(tokens: List<RevealToken>, index: Int, width: Float, pad: Float, out: FloatArray, at: Int) {
  val token = tokens[index]
  if (token.mixed) {
    // R6-C3: sulla riga mista la cella è l'unione dei tratti del pezzo (per il riquadro del suo livello); si ritaglia e si
    // sfuma tratto per tratto.
    val spans = token.spans
    out[at] = if (spans.isEmpty()) token.edge else spans[0]
    out[at + 2] = if (spans.isEmpty()) token.edge else spans[spans.size - 1]
    out[at + 1] = token.top
    out[at + 3] = token.bottom
    return
  }
  val next = if (index + 1 < tokens.size) tokens[index + 1] else null
  val sameLine = next != null && next.line == token.line
  if (token.rtl) {
    val left = if (sameLine) next!!.edge else -pad
    out[at] = minOf(left, token.edge)
    out[at + 2] = token.edge
  } else {
    val right = if (sameLine) next!!.edge else width + pad
    out[at] = token.edge
    out[at + 2] = maxOf(right, token.edge)
  }
  out[at + 1] = token.top
  out[at + 3] = token.bottom
}

/**
 * Quanto lavora il disegno del testo che arriva, per le prove del costo (M7): livelli registrati, disegni del testo dentro
 * i livelli, pixel dei livelli. Si azzera da fuori; non costa niente (tre somme a gruppo).
 */
internal class RevealDiagnostics {
  var layers = 0L
  var textDraws = 0L
  var pixels = 0L
}

/**
 * I livelli di ciò che si muove (i caratteri che arrivano, le cifre che scorrono): il **testo vero** disegnato in un livello
 * grafico con una sfocatura `RenderEffect` (F8.1). I livelli nascono al primo uso e si liberano con [release]; le
 * sfocature si fanno una volta per gradino di σ (mezzo pixel) e si tengono: niente allocazioni per fotogramma.
 *
 * Non la sagoma dei glifi: `TextLayoutResult.getPathForRange` dà il riquadro della selezione, e il primo giro di F8.1 sul
 * Tab S9 ha mostrato rettangoli al posto delle lettere sfocate. La sfocatura di un livello vuole Android 12 (API 31):
 * prima il livello si disegna senza.
 */
internal class RevealGhost(private val graphics: GraphicsContext, count: Int) {
  private val layers = arrayOfNulls<GraphicsLayer>(count)
  private val clips = Array(count) { Path() }
  private val effects = arrayOfNulls<RenderEffect>(MaxSteps + 1)

  /** Per fotogramma, un posto per carattere: il suo livello (−1 nascosto, 0 a fuoco) e la sua opacità. */
  var levels = IntArray(64)
    private set
  var alphas = FloatArray(64)
    private set

  /** Le celle dei pezzi, quattro numeri a pezzo. */
  var cells = FloatArray(256)
    private set

  /** Il lavoro del disegno, per le prove: condiviso da tutti i testi ([FluidRevealDiagnostics]). */
  val diagnostics: RevealDiagnostics get() = FluidRevealDiagnostics

  private val rises = FloatArray(MaxBlurLevels + 1) { l ->
    val f = l.toFloat() / MaxBlurLevels
    fluidArrivalRise(1f - fluidArrivalEasingInverse(f * f))
  }

  fun ensure(count: Int) {
    if (levels.size >= count) return
    val size = maxOf(count, levels.size * 2)
    levels = IntArray(size)
    alphas = FloatArray(size)
    cells = FloatArray(size * 4)
  }

  /**
   * Quanto manca della salita a un gradino di sfocatura: la salita del punto dell'arrivo in cui la sfocatura vale quella del
   * gradino ([levelSigma]). Un numero per gradino, calcolato una volta.
   */
  fun riseAtLevel(level: Int): Float = rises[level.coerceIn(0, MaxBlurLevels)]

  fun layer(index: Int): GraphicsLayer = layers[index] ?: graphics.createGraphicsLayer().also { layers[index] = it }

  /** Il ritaglio [index], da riempire a ogni fotogramma (si riusa, non si alloca). */
  fun clip(index: Int): Path = clips[index]

  /** La sfocatura di σ = [sigmaPx], a gradini di mezzo pixel; null sotto il mezzo pixel. */
  fun blur(sigmaPx: Float): RenderEffect? {
    if (!Available) return null
    val step = (sigmaPx * 2f).roundToInt().coerceIn(0, MaxSteps)
    if (step == 0) return null
    return effects[step] ?: run {
      val radius = radiusForSigma(step / 2f)
      BlurEffect(radius, radius, TileMode.Decal)
    }.also { effects[step] = it }
  }

  /** R6-C3 · I tratti bidirezionali del testo che arriva e di quello che esce (due layout diversi, due memorie). */
  val bidi = RevealBidi()
  val leavingBidi = RevealBidi()

  fun release() {
    for (index in layers.indices) {
      layers[index]?.let(graphics::releaseGraphicsLayer)
      layers[index] = null
    }
    bidi.clear()
    leavingBidi.clear()
  }

  companion object {
    /** Fino a σ = 24 px a mezzi pixel: oltre, ciò che si muove e' gia' quasi trasparente. */
    private const val MaxSteps = 48

    val Available: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** Skia: σ = 0,57735 · raggio + 0,5 (`SkBlurMask::ConvertRadiusToSigma`), il raggio di `RenderEffect.createBlurEffect`. */
    fun radiusForSigma(sigma: Float): Float = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0.5f)
  }
}

/** Il lavoro del disegno di tutti i testi che arrivano, per le prove del costo ([RevealDiagnostics]). */
internal val FluidRevealDiagnostics = RevealDiagnostics()

/** Nessun tratto. */
internal val EmptySpans = FloatArray(0)

/**
 * R6-C3 (review R6 W3, Sol 2) · I tratti bidirezionali di un layout, per il disegno del testo che arriva: quali righe sono
 * **miste** (un tratto col verso opposto a quello del paragrafo: italiano ed ebraico sulla stessa riga, un numero in una
 * frase araba) e i riquadri dei loro caratteri, dove il layout li mette davvero.
 *
 * Su una riga semplice il disegno ritaglia dal bordo d'inizio di un carattere a quello del successivo, nel verso del
 * paragrafo. Su una riga mista quel bordo cade dall'altra parte del tratto rovesciato: il ritaglio del testo vero copriva
 * le lettere in attesa e lasciava fuori quella già letta, e le celle in volo coprivano lettere d'altri. Lì il disegno usa i
 * riquadri. Una riga si guarda una volta per layout; i riquadri solo delle righe miste.
 */
internal class RevealBidi {
  private var layout: TextLayoutResult? = null
  private var kinds = ByteArray(0)
  private val boxes = HashMap<Int, FloatArray>()
  private var frontLayout: TextLayoutResult? = null
  private var frontLine = -1
  private var frontUntil = -1
  private var front = EmptySpans

  private fun bind(layout: TextLayoutResult) {
    if (this.layout === layout) return
    this.layout = layout
    kinds = ByteArray(layout.lineCount)
    boxes.clear()
    frontLayout = null
  }

  fun clear() {
    layout = null
    kinds = ByteArray(0)
    boxes.clear()
    frontLayout = null
    front = EmptySpans
  }

  /** Vero se la riga [line] ha un tratto col verso opposto a quello del suo paragrafo. */
  fun mixed(layout: TextLayoutResult, line: Int): Boolean {
    bind(layout)
    if (line !in kinds.indices) return false
    if (kinds[line] == KindUnknown) kinds[line] = if (layout.lineIsMixed(line)) KindMixed else KindSimple
    return kinds[line] == KindMixed
  }

  /** I tratti visivi dei caratteri [from, to) della riga [line] (sinistra, destra a coppie), uniti dove si toccano. */
  fun spans(layout: TextLayoutResult, line: Int, from: Int, to: Int): FloatArray {
    bind(layout)
    val start = layout.getLineStart(line)
    val row = boxes.getOrPut(line) { layout.lineBoxes(line) }
    val a = maxOf(from, start) - start
    val z = minOf(to - start, row.size / 2)
    return if (z <= a) EmptySpans else revealMergeSpans(row, a, z)
  }

  /** I tratti del testo vero sulla riga del fronte: i caratteri da inizio riga a [until]. Uno per fronte, non per fotogramma. */
  fun frontSpans(layout: TextLayoutResult, line: Int, until: Int): FloatArray {
    if (frontLayout === layout && frontLine == line && frontUntil == until && this.layout === layout) return front
    front = spans(layout, line, layout.getLineStart(line), until)
    frontLayout = layout
    frontLine = line
    frontUntil = until
    return front
  }

  private companion object {
    const val KindUnknown: Byte = 0
    const val KindSimple: Byte = 1
    const val KindMixed: Byte = 2
  }
}

private fun TextLayoutResult.lineIsMixed(line: Int): Boolean {
  val start = getLineStart(line)
  val end = getLineEnd(line)
  if (end <= start) return false
  val paragraph = getParagraphDirection(start)
  for (k in start until end) if (getBidiRunDirection(k) != paragraph) return true
  return false
}

/** Sinistra e destra del riquadro di ogni carattere della riga [line], dal suo inizio. */
private fun TextLayoutResult.lineBoxes(line: Int): FloatArray {
  val start = getLineStart(line)
  val end = getLineEnd(line)
  val out = FloatArray(2 * (end - start).coerceAtLeast(0))
  for (k in start until end) {
    val box = getBoundingBox(k)
    out[2 * (k - start)] = minOf(box.left, box.right)
    out[2 * (k - start) + 1] = maxOf(box.left, box.right)
  }
  return out
}

/**
 * I riquadri [boxes] (sinistra, destra a coppie) dei caratteri da [from] a [to] escluso, uniti in tratti dove si toccano (a
 * mezzo pixel), da sinistra a destra. I riquadri vuoti (un segno che si combina, un a capo) non fanno tratto. Pura.
 */
internal fun revealMergeSpans(boxes: FloatArray, from: Int, to: Int): FloatArray {
  var count = 0
  val order = IntArray((to - from).coerceAtLeast(0))
  for (k in from until to) if (boxes[2 * k + 1] - boxes[2 * k] > 0.01f) order[count++] = k
  if (count == 0) return EmptySpans
  // Pochi caratteri (una riga): per inserzione, senza scatole.
  for (i in 1 until count) {
    val v = order[i]
    var j = i - 1
    while (j >= 0 && boxes[2 * order[j]] > boxes[2 * v]) {
      order[j + 1] = order[j]
      j--
    }
    order[j + 1] = v
  }
  val out = FloatArray(2 * count)
  var n = 0
  var left = boxes[2 * order[0]]
  var right = boxes[2 * order[0] + 1]
  for (i in 1 until count) {
    val l = boxes[2 * order[i]]
    val r = boxes[2 * order[i] + 1]
    if (l <= right + 0.5f) {
      right = maxOf(right, r)
    } else {
      out[n++] = left
      out[n++] = right
      left = l
      right = r
    }
  }
  out[n++] = left
  out[n++] = right
  return if (n == out.size) out else out.copyOf(n)
}

/**
 * Per le prove (`F8p1MotionTest`, `M7TextAppearsTest`): chiamata col tracker quando il testo cambia (istante
 * `Long.MIN_VALUE`) e a ogni fotogramma dell'arrivo. In Robolectric si guarda lo stato vero del testo, non i pixel.
 */
internal val LocalFluidRevealProbe = androidx.compose.runtime.staticCompositionLocalOf<((RevealTracker, Long) -> Unit)?> { null }

/**
 * Ciò che arriva insieme al primo carattere di un testo: il pallino o il numero di una voce d'elenco (`FluidMarkdown`),
 * che non deve comparire nitido prima della sua parola (M7). Il testo scrive qui l'opacità, la sfocatura (in frazione del
 * picco) e la salita (in frazione dell'escursione) del suo primo carattere; il segno le legge nel suo livello
 * ([fluidRevealLead]), senza ricomporre.
 */
@Stable
internal class FluidRevealLead {
  val alpha = mutableFloatStateOf(1f)
  val blur = mutableFloatStateOf(0f)
  val rise = mutableFloatStateOf(0f)
  private val effects = arrayOfNulls<RenderEffect>(49)

  /**
   * Segue il primo carattere: a ogni fotogramma ([now]) la sua opacità, sfocatura e salita; in composizione
   * (`Long.MIN_VALUE`) lo nasconde se non è ancora nato, così il segno non si vede nemmeno nel primo fotogramma.
   */
  internal fun follow(tracker: RevealTracker, now: Long) {
    val progress = tracker.leadProgress(now)
    if (now == Long.MIN_VALUE && progress in 0f..0.999f) return
    set(fluidArrivalOpacity(progress), if (progress >= 1f) 0f else fluidArrivalBlur(progress.coerceAtLeast(0f)), fluidArrivalRise(progress))
  }

  /** Nascosto (in attesa del primo carattere) o intero. */
  internal fun hide(hidden: Boolean) = if (hidden) set(0f, 1f, 1f) else set(1f, 0f, 0f)

  private fun set(a: Float, b: Float, r: Float) {
    if (alpha.floatValue != a) alpha.floatValue = a
    if (blur.floatValue != b) blur.floatValue = b
    if (rise.floatValue != r) rise.floatValue = r
  }

  internal fun effect(sigmaPx: Float): RenderEffect? {
    if (!RevealGhost.Available) return null
    val step = (sigmaPx * 2f).roundToInt().coerceIn(0, effects.size - 1)
    if (step == 0) return null
    return effects[step] ?: run {
      val radius = RevealGhost.radiusForSigma(step / 2f)
      BlurEffect(radius, radius, TileMode.Decal)
    }.also { effects[step] = it }
  }
}

internal val LocalFluidRevealLead = androidx.compose.runtime.staticCompositionLocalOf<FluidRevealLead?> { null }

/** Il segno che arriva col primo carattere del testo di [lead], nello stile [style] di quel testo. */
internal fun Modifier.fluidRevealLead(lead: FluidRevealLead, style: TextStyle, arrival: FluidTextArrival = FluidTextArrival.Streaming): Modifier =
  graphicsLayer {
    val fontPx = if (style.fontSize.isSpecified) style.fontSize.toPx() else 16.sp.toPx()
    alpha = lead.alpha.floatValue
    translationY = lead.rise.floatValue * arrival.rise * fontPx
    renderEffect = if (arrival.blur) lead.effect(lead.blur.floatValue * arrival.peakBlur * FluidTextMotion.CapHeight * fontPx) else null
  }

/** Nato, ma non ancora uscito (in attesa del suo turno, del suo ritardo o della fine della sua parola). */
internal const val RevealPending = Long.MAX_VALUE

/** Gia' dentro: non si disegna e non si anima. */
internal const val RevealCommitted = Long.MIN_VALUE

/**
 * Un pezzo di testo che si rivela da solo (un grafema, una parola, o le parole di una riga): `[start, end)` sul testo del
 * layout (che coincide con `AnnotatedString.text`), quando e' arrivato, quando e' nato, quanto ci mette.
 *
 * @param slot i pezzi con lo stesso [slot] nascono insieme (le parole di una riscrittura); con le righe conta la riga.
 */
internal class RevealToken(
  val start: Int,
  val end: Int,
  var born: Long,
  val durationNanos: Long,
  val slot: Int = 0,
) {
  /** Il primo fotogramma in cui c'era: da qui contano il ritardo e l'attesa della parola a metà. */
  var arrived: Long = RevealPending

  /** Da quando può nascere: ritardo passato e parola intera (o attesa finita). */
  var ready: Long = RevealPending

  /** Conserva il punto della curva quando il layout divide il pezzo o il testo lo corregge in volo. */
  fun part(start: Int, end: Int) = RevealToken(start, end, born, durationNanos, slot).also {
    it.arrived = arrived
    it.ready = ready
  }

  private var placedFor: TextLayoutResult? = null
  val placed: Boolean get() = placedFor != null
  var line = 0
    private set
  var edge = 0f
    private set
  var top = 0f
    private set
  var bottom = 0f
    private set
  var rtl = false
    private set

  /**
   * R6-C3 · La sua riga è mista ([RevealBidi]): il pezzo si disegna dai riquadri dei suoi caratteri, [spans] (sinistra,
   * destra a coppie), e non dal suo bordo d'inizio a quello del pezzo dopo.
   */
  var mixed = false
    private set
  var spans: FloatArray = EmptySpans
    private set

  /** Dove sta sul layout: la riga e il bordo d'inizio. Una volta per layout (che cambia col testo), non a ogni fotogramma. */
  fun place(layout: TextLayoutResult, bidi: RevealBidi? = null) {
    if (placedFor === layout) return
    placedFor = layout
    val offset = start.coerceIn(0, layout.layoutInput.text.length)
    line = layout.getLineForOffset(offset)
    edge = layout.getHorizontalPosition(offset, usePrimaryDirection = true)
    top = layout.getLineTop(line)
    bottom = layout.getLineBottom(line)
    rtl = layout.getParagraphDirection(offset) == ResolvedTextDirection.Rtl
    mixed = bidi != null && bidi.mixed(layout, line)
    spans = if (mixed) bidi!!.spans(layout, line, start, end) else EmptySpans
  }

  /** Quanto è avanti nel suo arrivo, sul tempo vero: −1 non ancora nato, da 0 a 1 in volo, 1 dentro. */
  fun progress(now: Long): Float = when {
    born == RevealCommitted -> 1f
    born == RevealPending || now < born -> -1f
    durationNanos <= 0L -> 1f
    else -> ((now - born).toFloat() / durationNanos).coerceIn(0f, 1f)
  }

  /** 1 = nascosto, 0 = dentro: quanto manca all'opacità piena. */
  fun mask(now: Long): Float = 1f - fluidArrivalOpacity(progress(now))

  fun finished(now: Long): Boolean = born != RevealPending && (born == RevealCommitted || durationNanos <= 0L || now - born >= durationNanos)
}

/**
 * Sa quali pezzi sono nuovi e quando nascono. I pezzi sono i grafemi non bianchi ([FluidTextArrivalUnit.Character]) o i
 * run massimali di non-spazio (parole e righe); sul testo nuovo si tiene il prefisso comune col precedente, e quel che
 * viene dopo nasce in attesa. Se il nuovo testo diverge *prima* della fine del vecchio e' una riscrittura: la coda dalla
 * divergenza rinasce, col tempo della riscrittura, e quella vecchia **esce** (se l'uscita è sfocata). Un pezzo tagliato
 * dal prefisso tiene la testa com'era e fa nascere solo la coda: cosi' i pezzi di parola non lampeggiano a ogni chunk.
 *
 * **Quando nascono** (M7). Un pezzo arrivato esce dopo il ritardo (`lag`) e, finché il testo sta arrivando (`open`), solo
 * se la sua parola è intera: dopo c'è un'occasione di andare a capo (uno spazio, o un punto di rottura del testo
 * asiatico), oppure ha aspettato l'attesa massima. Poi i pezzi escono **in ordine, a distanze uguali**: al più uno ogni
 * passo, e abbastanza svelti che ognuno esca entro il ritardo massimo (`spread`) dal suo arrivo. Fino a M7 la nascita era
 * tagliata a `adesso + spread`, e un pezzo grande nasceva tutto insieme in fondo.
 *
 * Tiene solo i pezzi non ancora dentro, nell'ordine del testo (un suffisso: si mette dentro solo la testa finita), così
 * una chat lunga non tiene un oggetto per carattere.
 *
 * Pura: non sa nulla di Compose, e si prova sul computer (`FluidTextRevealTest`, `FluidTextArrivalTest`).
 */
internal class RevealTracker {
  private var text = ""
  private var seen = false
  private val tokens = ArrayList<RevealToken>()
  private var staggerNanos = 0L
  private var spreadNanos = 0L
  private var lagNanos = 0L
  private var unit = FluidTextArrivalUnit.Word
  private var open = false
  private var stableEnd = 0
  private var nextSlot = 0

  /** L'ultima nascita data: la prossima non nasce prima. */
  private var lastEmit = Long.MIN_VALUE

  /** Il fotogramma prima: un pezzo non è pronto da prima di lui. */
  private var lastStamp = Long.MIN_VALUE

  private val graphemes: BreakIterator by lazy { BreakIterator.getCharacterInstance() }
  private val lineBreaks: BreakIterator by lazy { BreakIterator.getLineInstance() }

  /** I pezzi non ancora dentro: in attesa o a metà arrivo, nell'ordine del testo. */
  val revealing: List<RevealToken> get() = tokens

  /** Per le prove: gli stessi pezzi (quelli dentro non si tengono). */
  val all: List<RevealToken> get() = tokens

  // ---- il testo vecchio che esce --------------------------------------------------------------------------------------
  var leavingFrom = 0
    private set
  var leavingTo = 0
    private set
  private var leavingBorn = RevealCommitted
  private var leavingNanos = 0L
  private var leavingStarted = false

  /** Dove cominciano, nel testo nuovo, i pezzi che proseguono il loro arrivo: l'uscita aspetta solo chi viene prima. */
  private var leavingUntil = Int.MAX_VALUE

  /**
   * I pezzi ancora in arrivo che escono col testo vecchio, perché il testo nuovo non li ha più (ricontrollo del 12
   * dicembre 2026). Nel testo che esce si disegnano con l'opacità che avevano all'ultimo fotogramma prima della
   * revisione, [fadingAt], e da lì scendono con l'uscita: prima comparivano pieni e poi sfumavano.
   */
  private val fading = ArrayList<RevealToken>()
  val leavingFading: List<RevealToken> get() = fading

  /** Da qui il testo che esce mostra solo i pezzi di [fading]: gli altri proseguono nel testo nuovo. */
  var leavingMaskFrom = Int.MAX_VALUE
    private set
  var fadingAt = Long.MIN_VALUE
    private set

  val leaving: Boolean get() = leavingBorn != RevealCommitted

  /** Vero una volta, quando un'uscita è appena cominciata: il composable tiene il layout vecchio. */
  fun takeLeavingStart(): Boolean = leavingStarted.also { leavingStarted = false }

  fun leavingProgress(now: Long): Float = when {
    !leaving -> 1f
    leavingBorn == RevealPending || now < leavingBorn -> 0f
    leavingNanos <= 0L -> 1f
    else -> ((now - leavingBorn).toFloat() / leavingNanos).coerceIn(0f, 1f)
  }

  val hasWork: Boolean get() = tokens.isNotEmpty() || leaving

  /**
   * Il primo carattere del testo, per ciò che arriva con lui ([FluidRevealLead]): −1 non ancora nato, 1 dentro. In
   * composizione ([now] = `Long.MIN_VALUE`) un carattere già nato dà 0,5: il fotogramma dopo dirà quanto.
   */
  fun leadProgress(now: Long): Float {
    val firstInk = text.indexOfFirst { !it.isWhitespace() }
    val head = tokens.firstOrNull() ?: return 1f
    if (firstInk < 0 || head.start > firstInk) return 1f
    if (head.born == RevealPending) return -1f
    return if (now == Long.MIN_VALUE) 0.5f else head.progress(now)
  }

  fun update(
    newText: String,
    revealNanos: Long,
    rewriteNanos: Long,
    animateFirst: Boolean,
    staggerNanos: Long = 0L,
    spreadNanos: Long = 0L,
    unit: FluidTextArrivalUnit = FluidTextArrivalUnit.Word,
    rewriteArrives: Boolean = false,
    lagNanos: Long = 0L,
    open: Boolean = false,
    reduced: Boolean = false,
    exitNanos: Long = 0L,
  ) {
    this.staggerNanos = staggerNanos
    this.spreadNanos = spreadNanos
    this.lagNanos = lagNanos
    this.unit = unit
    this.open = open
    if (reduced) {
      // «Riduci movimento», anche acceso mentre il testo arriva: tutto dentro subito, niente uscita (R2).
      tokens.clear()
      clearLeaving()
      text = newText
      seen = true
      stableEnd = newText.length
      return
    }
    if (seen && newText == text) {
      // Lo stesso testo: cambia solo se sta ancora arrivando (la parola a metà, alla fine, non aspetta più).
      stableEnd = stableEndOf(newText)
      return
    }
    val old = text
    text = newText
    if (!seen) {
      seen = true
      if (animateFirst && revealNanos > 0L) eachPiece(newText, 0) { start, end -> tokens += RevealToken(start, end, RevealPending, revealNanos, nextSlot++) }
      stableEnd = stableEndOf(newText)
      return
    }
    val common = commonPrefix(old, newText)
    val rewrite = common < old.length && !rewriteArrives
    val duration = if (rewrite) rewriteNanos else revealNanos
    var keep = 0
    while (keep < tokens.size && tokens[keep].end <= common) keep++
    val cut = tokens.getOrNull(keep)
    // La correzione di un arrivo ancora in volo ne prende il posto e il tempo. Far uscire il suo layout
    // lo mostrerebbe di colpo a piena opacità, oppure cancellerebbe l'uscita precedente a testo ancora vuoto.
    val found = if (cut != null && cut.start > common && common < old.length && duration > 0L && exitNanos > 0L) {
      flightInNew(old, newText, common, cut.start)
    } else {
      -1
    }
    val interrupted = if (found < 0 && cut != null && common < old.length && duration > 0L && exitNanos > 0L &&
      (common until cut.start).all { old[it].isWhitespace() }
    ) tokens.subList(keep, tokens.size).toList() else emptyList()
    // Una revisione del testo già letto (il riconoscitore che cambia «Ciao» in «Ciaa») non tocca ciò che stava arrivando
    // dopo: se nel testo nuovo c'è ancora, i suoi pezzi tengono il loro punto della curva. Prima uscivano dal disegno, e
    // la parola quasi arrivata tornava a zero per tre o quattro fotogrammi (riesame del 12 dicembre 2026).
    val flying = if (cut != null && interrupted.isEmpty() && common < old.length && duration > 0L && exitNanos > 0L) {
      tokens.subList(keep, tokens.size).toList()
    } else {
      emptyList()
    }
    val carryFrom = if (flying.isEmpty()) -1 else if (found >= 0) found else afterSameWords(old, newText, common, cut!!.start)
    if (common < old.length && interrupted.isEmpty()) {
      // Il testo vecchio dopo il prefisso: esce sfocandosi (fin dove si vedeva) o sparisce di colpo. Esce anche quando il
      // nuovo compare senza animazione (M7b): l'uscita la sceglie l'app.
      if (exitNanos > 0L) {
        // Fino ai pezzi che proseguono nel testo nuovo. Se non ci sono più, esce anche quel che arrivava, come prima.
        val visible = when {
          cut == null -> old.length
          carryFrom >= 0 -> cut.start
          else -> tokens.firstOrNull { it.start >= common && it.born == RevealPending }?.start ?: old.length
        }
        if (visible > common) {
          leavingFrom = common
          leavingTo = visible
          leavingUntil = if (carryFrom >= 0) carryFrom else Int.MAX_VALUE
          // Ciò che arrivava e non c'è più (una cancellazione) esce dalla sua opacità, non da quella piena.
          fading.clear()
          if (carryFrom < 0) for (token in flying) if (token.born != RevealPending && token.start < visible) fading += token
          fadingAt = lastStamp
          leavingMaskFrom = Int.MAX_VALUE
          leavingBorn = RevealPending
          leavingNanos = if (duration > 0L) minOf(exitNanos, maxOf(duration, FluidRewriteMillis * NanosPerMilli)) else exitNanos
          leavingStarted = true
        } else {
          clearLeaving()
        }
      } else {
        clearLeaving()
      }
    }
    // I pezzi prima del prefisso restano col loro tempo; uno tagliato tiene la testa.
    if (cut != null) {
      tokens.subList(keep, tokens.size).clear()
      if (cut.start < common) tokens += cut.part(cut.start, common)
    }
    if (duration > 0L) {
      // Una riscrittura sostituisce quel che c'era gia': tutta insieme. Un arrivo, un pezzo dopo l'altro.
      val time = interrupted.firstOrNull()?.durationNanos ?: duration
      val burst = if (rewrite && time == rewriteNanos) nextSlot++ else null
      var index = 0
      var flown = 0
      // Le parole nuove dopo il tratto che prosegue non riscrivono niente: arrivano come un arrivo, una dopo l'altra.
      // Dove cominciano si conta in parole se la parola in arrivo è stata riscritta (può essere più corta: «mo bello»,
      // ricontrollo T1), e nel ramo interrupted dopo il resto del testo vecchio ritrovato (una raffica, T2).
      val appended = when {
        interrupted.isNotEmpty() -> restAfter(old, newText, common, cut!!.end)
        carryFrom < 0 -> Int.MAX_VALUE
        found >= 0 -> carryFrom + old.length - cut!!.start
        else -> wordsEnd(newText, carryFrom, wordRuns(old, cut!!.start, old.length))
      }
      val used = if (interrupted.isEmpty() && carryFrom < 0) null else HashSet<RevealToken>()
      eachPiece(newText, common) { start, end ->
        val heir = if (start >= appended) null else interrupted.getOrNull(index++)
        var carried = heir?.part(start, end)
        if (heir != null) used?.add(heir)
        if (carried == null && carryFrom >= 0 && start >= carryFrom && start < appended) {
          // Lo stesso posto nel testo vecchio, e il pezzo che lo copriva.
          val at = start - carryFrom + cut!!.start
          while (flown < flying.size && flying[flown].end <= at) flown++
          val source = flying.getOrNull(flown)?.takeIf { it.start <= at }
          carried = source?.part(start, end)
          if (source != null) used?.add(source)
        }
        tokens += carried ?: if (start >= appended) {
          RevealToken(start, end, RevealPending, revealNanos, nextSlot++)
        } else {
          RevealToken(start, end, RevealPending, time, burst ?: nextSlot++)
        }
      }
      // La parte tolta di una parola in arrivo («mondo» → «mon», ricontrollo di d47cfa36) esce col testo vecchio dalla sua
      // opacità, come una parola cancellata. Solo se al suo posto il testo nuovo non porta niente: altrimenti si
      // leggerebbero due testi uno sopra l'altro, e lascia il posto alle parole nuove come prima.
      if (used != null && exitNanos > 0L && newText.substring(minOf(appended, newText.length)).isBlank()) {
        val from = if (interrupted.isNotEmpty()) interrupted else flying
        val dropped = from.filter { it.born != RevealPending && it.born != RevealCommitted && it !in used }
        if (dropped.isNotEmpty()) dropOut(dropped, cut!!.start, interrupted.isNotEmpty(), duration, exitNanos)
      }
    }
    stableEnd = stableEndOf(newText)
  }

  /**
   * I pezzi [dropped] in arrivo che il testo nuovo ha tolto: escono dalla loro opacità ([fading]); nel testo che esce,
   * da [maskFrom] in poi si vedono solo loro (quelli che proseguono si disegnano già nel testo nuovo). Con il tratto
   * ritrovato l'uscita è appena cominciata e si allunga fino a loro; nel ramo interrupted ne comincia una sua, se non ce
   * n'è già una in corso.
   */
  private fun dropOut(dropped: List<RevealToken>, maskFrom: Int, interrupted: Boolean, duration: Long, exitNanos: Long) {
    if (!interrupted) {
      if (!leavingStarted) return
      fading += dropped
      leavingTo = maxOf(leavingTo, dropped.maxOf { it.end })
      leavingMaskFrom = maskFrom
      return
    }
    if (leaving) return
    leavingFrom = maskFrom
    leavingTo = dropped.maxOf { it.end }
    leavingUntil = maskFrom
    leavingMaskFrom = maskFrom
    fading.clear()
    fading += dropped
    fadingAt = lastStamp
    leavingBorn = RevealPending
    leavingNanos = minOf(exitNanos, maxOf(duration, FluidRewriteMillis * NanosPerMilli))
    leavingStarted = true
  }

  private fun clearLeaving() {
    leavingBorn = RevealCommitted
    leavingStarted = false
    fading.clear()
    leavingMaskFrom = Int.MAX_VALUE
  }

  /**
   * Dove ricomincia nel testo nuovo ciò che arrivava da [flight] in poi nel vecchio, dopo il prefisso comune [common]; −1 se
   * non c'è più intero. Il tratto si cerca col carattere che lo precede (di solito lo spazio) e vale solo se fra il prefisso
   * e lui ci sono tante parole quante nel testo vecchio: «Ciaa mondo mondo» tiene il primo «mondo», «Ciaa a casa» non
   * prende la «a» di «casa», «Ciao, mondo» ritrova «mondo» dopo la virgola (ricontrollo R1–R3).
   */
  private fun flightInNew(old: String, newText: String, common: Int, flight: Int): Int {
    val from = if (flight > common) flight - 1 else flight
    val needle = old.substring(from)
    val gaps = spaceRuns(old, common, from)
    var at = newText.indexOf(needle, common)
    while (at >= 0) {
      if (spaceRuns(newText, common, at) == gaps) return at + (flight - from)
      at = newText.indexOf(needle, at + 1)
    }
    return -1
  }

  /**
   * Se il tratto in arrivo non c'è più intero ma davanti a lui la revisione ha lo stesso numero di parole, il suo posto nel
   * testo nuovo: la parola in arrivo riscritta («mondo» → «monde») ne eredita il tempo, come una correzione in volo
   * (ricontrollo R4). −1 altrimenti.
   */
  private fun afterSameWords(old: String, newText: String, common: Int, flight: Int): Int {
    val gaps = spaceRuns(old, common, flight)
    if (gaps == 0) return -1
    var runs = 0
    var inside = false
    for (i in common until newText.length) {
      val space = newText[i].isWhitespace()
      if (space && !inside) runs++
      if (!space && runs == gaps) return i
      inside = space
    }
    return -1
  }

  /** La fine della [count]-esima parola di [value] da [from]. */
  private fun wordsEnd(value: String, from: Int, count: Int): Int {
    var i = from
    var n = 0
    while (i < value.length && n < count) {
      while (i < value.length && value[i].isWhitespace()) i++
      if (i >= value.length) break
      while (i < value.length && !value[i].isWhitespace()) i++
      n++
    }
    return i
  }

  /** Quante parole ci sono in [from, to) di [value]. */
  private fun wordRuns(value: String, from: Int, to: Int): Int {
    var n = 0
    var inside = false
    for (i in from until to) {
      val ink = !value[i].isWhitespace()
      if (ink && !inside) n++
      inside = ink
    }
    return n
  }

  /** Ramo interrupted: dove finisce nel testo nuovo il resto del vecchio dopo il pezzo corretto [after]; MAX se non c'è. */
  private fun restAfter(old: String, newText: String, common: Int, after: Int): Int {
    if (after >= old.length) return Int.MAX_VALUE
    val needle = old.substring(after)
    val gaps = spaceRuns(old, common, after)
    var at = newText.indexOf(needle, common)
    while (at >= 0) {
      if (spaceRuns(newText, common, at) == gaps) return at + needle.length
      at = newText.indexOf(needle, at + 1)
    }
    return Int.MAX_VALUE
  }

  /** Quanti tratti di spazio ci sono in [from, to) di [value]. */
  private fun spaceRuns(value: String, from: Int, to: Int): Int {
    var runs = 0
    var inside = false
    for (i in from until to) {
      val space = value[i].isWhitespace()
      if (space && !inside) runs++
      inside = space
    }
    return runs
  }

  /** La cella di disegno copre una sola riga. Anche una parola senza spazi può occuparne diverse. */
  fun splitWrappedRuns(layout: TextLayoutResult) {
    if (unit == FluidTextArrivalUnit.Character || tokens.isEmpty() || layout.lineCount < 2) return
    var split: ArrayList<RevealToken>? = null
    for (i in tokens.indices) {
      val token = tokens[i]
      var start = token.start
      var line = layout.lineOfOffset(start)
      while (line < layout.lineCount - 1) {
        val end = layout.getLineEnd(line++)
        if (end <= start || end >= token.end) break
        if (split == null) split = ArrayList(tokens.subList(0, i))
        split.add(token.part(start, end))
        start = end
      }
      split?.add(if (start == token.start) token else token.part(start, token.end))
    }
    if (split != null) {
      tokens.clear()
      tokens.addAll(split)
    }
  }

  /** Fin dove il testo è sicuro della sua riga: fino all'ultima occasione di andare a capo, se sta ancora arrivando. */
  private fun stableEndOf(value: String): Int {
    if (!open || unit == FluidTextArrivalUnit.Line || unit == FluidTextArrivalUnit.Whole || value.isEmpty() || value.last().isWhitespace()) {
      return value.length
    }
    val breaks = lineBreaks
    breaks.setText(value)
    val boundary = breaks.preceding(value.length)
    return if (boundary == BreakIterator.DONE) 0 else boundary
  }

  private inline fun eachPiece(value: String, from: Int, block: (Int, Int) -> Unit) {
    if (unit != FluidTextArrivalUnit.Character) {
      eachRun(value, from, block)
      return
    }
    val iterator = graphemes
    iterator.setText(value)
    var start = from
    val n = value.length
    while (start < n) {
      val next = iterator.following(start).let { if (it == BreakIterator.DONE || it <= start) n else it }
      var ink = false
      for (k in start until next) if (!value[k].isWhitespace()) { ink = true; break }
      if (ink) block(start, next)
      start = next
    }
  }

  /**
   * Il fotogramma [now]: i pezzi arrivati prendono il loro arrivo; quelli pronti (ritardo passato, parola intera) nascono
   * in ordine, a distanze uguali ([staggerNanos] al più, più strette se serve per stare nel ritardo massimo). Con [layout]
   * e le righe, le parole della stessa riga nascono insieme.
   */
  fun stamp(now: Long, layout: TextLayoutResult? = null, frame: Long = now, scale: Float = 1f) {
    emit(now, layout, frame, scale)
    // Il vecchio resta visibile finché può partire la prima cella che lo sostituisce, anche con una parola
    // ancora aperta. Per una cancellazione o un arrivo Whole l'uscita parte subito.
    if (leavingBorn == RevealPending) {
      leavingBorn = tokens.firstOrNull { it.start >= leavingFrom && it.start < leavingUntil }?.born ?: now
    }
  }

  private fun emit(now: Long, layout: TextLayoutResult?, frame: Long, scale: Float) {
    val previousFrame = lastStamp
    lastStamp = now
    var first = -1
    for (index in tokens.indices) {
      val token = tokens[index]
      if (token.born != RevealPending) continue
      if (token.arrived == RevealPending) token.arrived = frame
      if (first < 0) first = index
    }
    if (first < 0) return
    // I pezzi pronti, dal primo in attesa: ci si ferma al primo che non lo è (nessuno nasce prima di chi lo precede).
    var slots = 0
    var previousKey = Int.MIN_VALUE
    var index = first
    while (index < tokens.size) {
      val token = tokens[index]
      if (token.born != RevealPending) {
        index++
        continue
      }
      val held = open && token.end > stableEnd
      val due = token.arrived + lagNanos + if (held) FluidTextMotion.TailHoldMillis * NanosPerMilli else 0L
      if (due > frame) break
      // Pronto da quando poteva esserlo, ma non prima del fotogramma scorso: una parola trattenuta che si libera adesso
      // (è arrivato il resto) non nasce nel passato, a metà del suo arrivo.
      if (token.ready == RevealPending) {
        // Il ritardo esplicito e l'attesa della parola usano il tempo trascorso, la curva il tempo del moto.
        token.ready = maxOf(previousFrame, now - ((frame - due) / scale.toDouble()).toLong())
      }
      val ready = token.ready
      val key = when {
        unit == FluidTextArrivalUnit.Line && layout != null -> layout.lineOfOffset(token.start)
        token.slot < 0 -> -2 - index
        else -> token.slot
      }
      if (key != previousKey) {
        ensureSlots(slots + 1)
        slotReady[slots] = ready
        slotStart[slots] = index
        slots++
        previousKey = key
      }
      slotEnd[slots - 1] = index + 1
      index++
    }
    if (slots == 0) return
    // Il passo: al più quello di serie, e abbastanza stretto che il k-esimo pronto esca entro la sua scadenza.
    val base = if (lastEmit == Long.MIN_VALUE) slotReady[0] else maxOf(lastEmit, slotReady[0])
    var gap = staggerNanos
    for (k in 0 until slots) {
      val room = (slotReady[k] + spreadNanos - base) / (k + 1)
      gap = minOf(gap, room.coerceAtLeast(0L))
    }
    var at = if (lastEmit == Long.MIN_VALUE) slotReady[0] else maxOf(lastEmit + gap, slotReady[0])
    for (k in 0 until slots) {
      if (k > 0) at = maxOf(at + gap, slotReady[k])
      if (at > now) break
      for (t in slotStart[k] until slotEnd[k]) if (tokens[t].born == RevealPending) tokens[t].born = at
      lastEmit = at
    }
  }

  private var slotReady = LongArray(16)
  private var slotStart = IntArray(16)
  private var slotEnd = IntArray(16)

  private fun ensureSlots(count: Int) {
    if (slotReady.size >= count) return
    val size = maxOf(count, slotReady.size * 2)
    slotReady = slotReady.copyOf(size)
    slotStart = slotStart.copyOf(size)
    slotEnd = slotEnd.copyOf(size)
  }

  /** Mette dentro la testa finita e chiude l'uscita finita; vero quando non c'e' piu' niente da fare. */
  fun settle(now: Long): Boolean {
    var done = 0
    while (done < tokens.size && tokens[done].finished(now)) done++
    if (done > 0) {
      for (k in 0 until done) tokens[k].born = RevealCommitted
      tokens.subList(0, done).clear()
    }
    if (leaving && leavingBorn != RevealPending && now - leavingBorn >= leavingNanos) clearLeaving()
    return !hasWork
  }
}

/** La riga di un carattere, anche oltre la fine del testo impaginato (un layout di un fotogramma prima). */
private fun TextLayoutResult.lineOfOffset(offset: Int): Int =
  getLineForOffset(offset.coerceIn(0, layoutInput.text.length))

private inline fun eachRun(text: String, from: Int, block: (Int, Int) -> Unit) {
  var i = from
  val n = text.length
  while (i < n) {
    while (i < n && text[i].isWhitespace()) i++
    if (i >= n) break
    val start = i
    while (i < n && !text[i].isWhitespace()) i++
    block(start, i)
  }
}

private fun commonPrefix(a: String, b: String): Int {
  val n = minOf(a.length, b.length)
  var i = 0
  while (i < n && a[i] == b[i]) i++
  return i
}

/** `now` e' letto solo nel disegno, `active` dal disegno: nessuno dei due ricompone. */
private class RevealClock {
  val now = mutableLongStateOf(0L)
  val active = mutableStateOf(false)
  private var lastFrame = Long.MIN_VALUE

  /** Uno stallo non consuma l'arrivo. A cadenza regolare e scala uno passa il tempo esatto del fotogramma. */
  fun advance(frame: Long, scale: Float): Long {
    val previous = lastFrame
    lastFrame = frame
    if (previous == Long.MIN_VALUE) return frame
    val step = (frame - previous).coerceIn(0L, FluidSteadyMaxStepNanos)
    return now.longValue + (step / scale.toDouble()).toLong()
  }
}

/** Il layout arriva in fase di layout, il disegno lo legge dopo: un contenitore, non uno stato. */
private class LayoutHolder {
  private var measured: CompletableDeferred<Unit>? = null
  var result: TextLayoutResult? = null
    set(value) {
      field = value
      val waiting = measured
      measured = null
      waiting?.complete(Unit)
    }

  /** Prima della misura non chiede fotogrammi. Il layout rimasto dal testo precedente non basta. */
  suspend fun awaitText(text: String) {
    while (result?.layoutInput?.text?.text != text) {
      val next = CompletableDeferred<Unit>()
      measured = next
      next.await()
    }
  }

  /** Il layout del testo vecchio che esce, finché esce. */
  var leaving: TextLayoutResult? = null
}

/** Il `reveal` del passaggio prima: il testo arrivato insieme al «fatto» arriva ancora. */
private class RevealMemory {
  var revealing = false
}
