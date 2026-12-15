package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.ui.R
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * K-14 · Il testo dal vivo della dettatura: le parole che il riconoscitore sta sentendo, grandi, **senza fondo**, sopra
 * la luce della voce. Toccarle vuol dire «inserisci così com'è» ([onCommit]): niente dettatura avanzata, niente attesa.
 *
 * Il nome segue il catalogo: `FluidLive…` per ciò che cambia mentre lo guardi ([FluidLiveTime], [FluidLiveDot]),
 * `Dictation` per la famiglia della dettatura (accanto alla luce della dettatura), `Text` perché è un testo e non un
 * campo. [FluidSpokenText] è l'opposto: un testo già scritto che si accende mentre l'audio va.
 *
 * Lo usano due app con lo stesso aspetto (§ 4.1 del contratto «Tastiera su misura»: il testo dal vivo viene
 * dall'engine):
 * - **la Fluid Keyboard**, nella dettatura normale e quando la tastiera è coprente;
 * - **PampAI**, nel pop-up di Aria: in dettatura la tastiera toglie i tasti e lascia la sua zona trasparente e non
 *   toccabile, e PampAI disegna qui le parole, sotto quella zona, ricevendo lei il tocco.
 *
 * **Le parole** (D-112, D-113; `design/T15/NOTE.md` della tastiera): 24 sp al centro, al più le ultime
 * [FluidLiveDictationDefaults.MaxLines] righe; quelle di prima salgono e sfumano in alto. La parola appena detta
 * ([latestWord]) è del colore [FluidLiveDictationColors.accent] per 0,9 s, poi torna come le altre.
 *
 * **L'alone** ([haloColor], il primo colore di `under`, il foglio dell'app): un contorno di 5 dp del colore del foglio
 * sotto le lettere, sfumato da tre ombre dello stesso colore da 6, 12 e 20 dp. Sul foglio non si vede; sopra la luce più
 * forte tiene le parole a ≥ 3:1 (la soglia del testo grande). Non è un fondo: segue le lettere. Costa poco per come è
 * disegnato:
 * - il testo si misura solo quando cambia (il layout resta in cache, anche quando il contenitore si sposta);
 * - l'alone e l'inchiostro delle sole righe in vista stanno in un livello composto fuori schermo una volta per testo:
 *   il sistema ne tiene la texture, e la salita, la pressione e il colore della parola nuova cambiano solo proprietà dei
 *   livelli, senza ridisegnarlo né ricomporre maschere a ogni fotogramma;
 * - il livello copre al più le quattro righe in vista (e, durante la sola salita, la riga che esce), mai tutta la
 *   dettatura e mai lo schermo intero;
 * - nessuna sfocatura a schermo intero: le ombre sono quelle del testo, grandi quanto le lettere.
 *
 * **La pressione** (D-113): sotto il dito le parole si stringono al 97 % verso il dito in 100 ms, e dal dito nasce un
 * alone morbido largo 180 dp che cresce in 280 ms ([FluidLiveDictationColors.press]). Niente rimbalzi: solo curve che
 * rallentano. Al rilascio sopra le parole parte [onCommit], subito; un dito che esce o un gesto annullato non inserisce
 * niente. L'area che si tocca è larga quanto il componente e alta quanto le righe, con 16 dp di margine: il dito non
 * deve centrare le lettere.
 *
 * **TalkBack**: l'area è un pulsante; il nome sono le parole, l'azione «inserire così com'è» (le risorse dell'engine, o
 * [commitLabel]). **Niente `liveRegion`**, come il testo che cresce di `FluidLiveBubble`: una regione viva
 * ripeterebbe la frase intera a ogni risultato parziale del riconoscitore, cioè più volte al secondo, sopra lo stato
 * che l'app annuncia già (§ 4.3: gli stati li dice solo chi possiede il microfono). Le parole si leggono quando il
 * pulsante prende il fuoco, e lì TalkBack le dice tutte.
 *
 * **Movimento ridotto** ([reducedMotion], o la policy del tema a zero): le righe cambiano di colpo alle ultime quattro,
 * senza salita e senza sfumatura animata; la pressione mette l'alone subito e senza scala; la parola nuova **non si
 * colora**. Una parola colorata ferma resterebbe accesa sempre sull'ultima, cioè il colore salterebbe di parola in
 * parola a ogni parola detta, e sarebbe la parte meno leggibile del testo (3,80 e 3,90:1 contro 10,57 e 6,75 delle
 * altre, NOTE.md): senza colore tutte le parole stanno al contrasto pieno. Lo stesso vale col **contrasto alto** del
 * sistema ([LocalFluidSystemContrast]). Il testo grande al 200 % allarga le righe e l'area: il componente cresce in
 * altezza e non taglia niente.
 *
 * **La lucentezza** (R39, K-16, [processing]): mentre l'app ripulisce o invia le parole (la dettatura avanzata, l'invio),
 * una fascia del colore [FluidLiveDictationColors.accent] scorre sulle lettere nel verso della lettura, in
 * [FluidLiveDictationDefaults.ShineMillis], poi una pausa di [FluidLiveDictationDefaults.ShinePauseMillis] e di nuovo. È
 * disegnata **dentro** il componente, sulle sole lettere e sopra alone e inchiostro già composti: l'alone non si accende
 * e non serve uno `SrcAtop` da fuori (che prenderebbe anche l'alone, perché alone e inchiostro stanno nello stesso
 * livello). Costa un livello con la sagoma delle lettere, registrato una volta per testo, e a ogni fotogramma del
 * passaggio la registrazione di due operazioni (la sagoma e la fascia); niente misure, l'alone non si registra di nuovo,
 * e nella pausa nessun fotogramma. Col **movimento ridotto** non si muove: le lettere prendono una tinta ferma del
 * colore della parola nuova, senza fotogrammi. Col **contrasto alto** del sistema non c'è né luce né tinta, come per la
 * parola nuova. TalkBack la dice come stato del pulsante («in elaborazione», [processingLabel]), senza regione viva.
 * Spenta (di serie) il componente disegna come prima e non chiede fotogrammi.
 *
 * **Dentro la zona della tastiera** (PampAI) il tocco arriva attraverso la parte non toccabile della finestra della
 * tastiera, quindi con `MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED`. L'app **non** deve mettere
 * `filterTouchesWhenObscured` (né sulla vista che ospita il componente né sulla finestra), se no Android butta via
 * proprio quei tocchi e le parole non si toccano più.
 *
 * Dove sta: il componente è largo quanto i vincoli. Se riceve un'altezza minima (per esempio `fillMaxSize()` nella zona
 * dei tasti) mette le righe al centro di quell'altezza, e l'area che si tocca resta quella delle righe; senza, è alto
 * quanto le righe più i margini. Con [text] vuoto non disegna niente e non riceve tocchi.
 *
 * @param text le parole dette finora, il testo finale del riconoscitore seguito dal parziale
 *   ([FluidLiveDictation.join]). Cresce, e il riconoscitore può riscriverne la coda.
 * @param haloColor il colore del foglio sotto le parole: il primo di `under`.
 * @param onCommit il tocco (o il doppio tocco di TalkBack): l'app inserisce le parole così come sono.
 * @param latestWord la parola appena detta, che si colora. Di serie l'ultima di [text]
 *   ([FluidLiveDictation.latestWord]); `null` non colora niente. La parola si colora di nuovo quando cambia lei o la sua
 *   posizione fra le parole, non quando il riconoscitore riscrive una parola prima.
 * @param colors l'inchiostro, la parola nuova e la pressione.
 * @param style il testo, di serie [FluidLiveDictationDefaults.textStyle] (24 sp). L'allineamento è sempre al centro.
 * @param enabled falso: il tocco e l'azione di TalkBack non ci sono (resta un pulsante disabilitato, senza azione di tocco).
 * @param reducedMotion forza il movimento ridotto anche se la policy del tema lo consente.
 * @param commitLabel l'azione detta da TalkBack («Tocca due volte per …»).
 * @param processing R39 (K-16) · vero mentre l'app ripulisce o invia le parole (nella Fluid Keyboard gli stati
 *   `CLEANING` e `SENDING`; nel ponte la fase `cleaning` della dettatura avanzata): la lucentezza scorre sulle lettere
 *   (vedi sopra). Di serie falso: niente luce e nessun fotogramma in più.
 * @param processingLabel lo stato detto da TalkBack quando [processing] è vero: di serie «in elaborazione»
 *   («processing» in inglese), dalle risorse dell'engine.
 */
@Composable
fun FluidLiveDictationText(
  text: String,
  haloColor: Color,
  onCommit: () -> Unit,
  modifier: Modifier = Modifier,
  latestWord: TextRange? = FluidLiveDictation.latestWord(text),
  colors: FluidLiveDictationColors = FluidLiveDictationDefaults.colors(),
  style: TextStyle = FluidLiveDictationDefaults.textStyle(),
  enabled: Boolean = true,
  reducedMotion: Boolean = false,
  commitLabel: String = stringResource(R.string.fluid_live_dictation_commit),
  processing: Boolean = false,
  processingLabel: String = stringResource(R.string.fluid_live_dictation_processing),
) {
  val policy = LocalFluidMotionPolicy.current
  val still = reducedMotion || policy.reducedMotion
  val highContrast = LocalFluidSystemContrast.current >= FluidSystemContrast.High
  val plainInk = still || highContrast
  val specScale = policy.specScale
  val measurer = rememberTextMeasurer(cacheSize = 0)
  val scope = rememberCoroutineScope()
  val model = remember { LiveDictationModel() }
  val density = LocalDensity.current
  val direction = LocalLayoutDirection.current
  val fonts = LocalFontFamilyResolver.current
  val textStyle = style.copy(textAlign = TextAlign.Center)
  val commit by rememberUpdatedState(onCommit)
  val pressStill by rememberUpdatedState(still)
  val pressScale by rememberUpdatedState(specScale)

  // La parola nuova: una per parola detta. Il cronometro nasce in composizione, a zero, quindi la parola è già colorata
  // nel fotogramma in cui compare (un LaunchedEffect da solo la lascerebbe un fotogramma del colore delle altre).
  // derivedStateOf evita disegni inutili nei 700 ms in cui il peso resta fermo a 1.
  val word = latestWord?.takeIf { !plainInk && it.min >= 0 && it.max <= text.length && !it.collapsed }
  val wordKey = word?.let { text.substring(it.min, it.max) to FluidLiveDictation.wordsBefore(text, it.min) }
  val clock = remember(wordKey) { Animatable(0f) }
  val accentWeight = remember(clock, wordKey) {
    derivedStateOf { if (wordKey == null) 0f else FluidLiveDictationDefaults.accentWeight(clock.value) }
  }
  LaunchedEffect(clock) {
    if (wordKey != null) {
      clock.animateTo(1f, tween((FluidLiveDictationDefaults.LatestWordMillis * specScale).toInt(), easing = LinearEasing))
    }
  }
  SideEffect {
    model.inputs(
      word = word,
      accentWeight = accentWeight,
      colors = colors,
      halo = haloColor,
    )
  }

  // Quattro livelli stabili per l'intera vita del composable: crescere da una a quattro righe non ne crea di nuovi.
  val baseLayer = rememberGraphicsLayer()
  val accentLayer = rememberGraphicsLayer()
  val wordsLayer = rememberGraphicsLayer()
  val leavingLayer = rememberGraphicsLayer()
  val drawModifier = remember(model, baseLayer, accentLayer, wordsLayer, leavingLayer) {
    Modifier.drawBehind { model.draw(this, baseLayer, accentLayer, wordsLayer, leavingLayer) }
  }

  // R39 (K-16) · La lucentezza. I suoi due livelli nascono solo la prima volta che serve (un testo dal vivo che non la
  // accende mai non li ha) e vivono finché vive il componente. Il passaggio della fascia gira solo se si muove.
  val shine = when {
    !processing || highContrast -> LiveShine.Off
    still -> LiveShine.Still
    else -> LiveShine.Moving
  }
  val graphics = LocalGraphicsContext.current
  SideEffect { model.shine(shine, graphics) }
  DisposableEffect(model) { onDispose { model.releaseShine() } }
  val sweeps = shine == LiveShine.Moving && text.isNotBlank()
  LaunchedEffect(model, sweeps, specScale) { model.sweep(sweeps, specScale) }

  val band = Modifier
    // Un RenderNode suo: una luce che si muove accanto o sotto non fa ridisegnare le parole.
    .graphicsLayer()
    .then(
      if (text.isBlank()) Modifier else Modifier.semantics {
        role = Role.Button
        contentDescription = text.trim()
        if (processing) stateDescription = processingLabel
        if (enabled) onClick(label = commitLabel) { commit(); true } else disabled()
      },
    )
    .then(
      if (text.isBlank() || !enabled) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
          val down = awaitFirstDown()
          model.press(scope, down.position, pressStill, pressScale)
          try {
            val up = waitForUpOrCancellation()
            if (up != null) {
              up.consume()
              model.release(scope, pressStill, pressScale)
              commit()
            } else {
              model.release(scope, pressStill, pressScale)
            }
          } catch (cancelled: CancellationException) {
            model.release(scope, pressStill, pressScale)
            throw cancelled
          }
        }
      },
    )
    .then(drawModifier)

  Layout(content = { Box(band) }, modifier = modifier) { measurables, constraints ->
    val margin = FluidLiveDictationDefaults.TouchMargin.roundToPx()
    val result = model.measure(measurer, text, textStyle, constraints, margin, direction, density, fonts)
    val visible = model.measuredVisible()
    val width = when {
      constraints.hasBoundedWidth -> constraints.maxWidth
      visible != null -> (ceil(visible.size.width.toFloat()).toInt() + 2 * margin).coerceAtLeast(constraints.minWidth)
      else -> constraints.minWidth
    }
    val lines = result?.lineCount ?: 0
    val first = max(0, lines - FluidLiveDictationDefaults.MaxLines)
    val window = if (visible == null) 0 else ceil(visible.getLineBottom(visible.lineCount - 1) - visible.getLineTop(0)).toInt()
    val bandHeight = if (visible == null) 0 else window + 2 * margin
    val height = bandHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
    val bandTop = (height - bandHeight) / 2
    val child = measurables.first().measure(Constraints.fixed(width, bandHeight))
    model.place(scope, measurer, result, textStyle, first, bandTop, margin, still, specScale)
    layout(width, height) { child.place(0, bandTop) }
  }
}

/** La firma della R38, senza `processing` e `processingLabel` (R39, K-16): mantenuta per la compatibilità binaria. */
@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidLiveDictationText(
  text: String,
  haloColor: Color,
  onCommit: () -> Unit,
  modifier: Modifier = Modifier,
  latestWord: TextRange? = FluidLiveDictation.latestWord(text),
  colors: FluidLiveDictationColors = FluidLiveDictationDefaults.colors(),
  style: TextStyle = FluidLiveDictationDefaults.textStyle(),
  enabled: Boolean = true,
  reducedMotion: Boolean = false,
  commitLabel: String = stringResource(R.string.fluid_live_dictation_commit),
) = FluidLiveDictationText(
  text = text, haloColor = haloColor, onCommit = onCommit, modifier = modifier, latestWord = latestWord, colors = colors,
  style = style, enabled = enabled, reducedMotion = reducedMotion, commitLabel = commitLabel, processing = false,
)

/** R39 (K-16) · La lucentezza: spenta, ferma (movimento ridotto: una tinta) o in passaggio. */
private enum class LiveShine { Off, Still, Moving }

/** I colori del testo dal vivo. L'alone ha il suo parametro, `haloColor`, perché viene dal foglio dell'app. */
@Immutable
data class FluidLiveDictationColors(
  /** Le parole: l'`ink` dell'aspetto (`FF141925` in chiaro e `FFFFFFFF` in scuro in PampAI). */
  val ink: Color,
  /** La parola appena detta, per 0,9 s: il viola di Aria in PampAI (`FF5B3FE8` e `FFC9BCFF`). */
  val accent: Color,
  /** L'alone morbido sotto il dito: l'inchiostro al 14 % nel tema chiaro e al 18 % nello scuro. */
  val press: Color,
)

/** Le misure del testo dal vivo, tutte da `design/T15/NOTE.md` della tastiera tranne dove è scritto. */
object FluidLiveDictationDefaults {
  /** Le parole sono grandi: 24 sp (D-113), quindi vale la soglia del testo grande, 3:1. */
  val TextSize = 24.sp

  /** L'interlinea: scelta dell'engine, 1,25 volte la misura, come i titoli di [fluidTypography]. */
  val LineHeight = 30.sp

  /** Le righe in vista: le ultime quattro. */
  const val MaxLines: Int = 4

  /** Il margine dell'area che si tocca attorno alle righe. */
  val TouchMargin = 16.dp

  /** Il contorno del colore del foglio sotto le lettere (centrato sul bordo delle lettere, come `-webkit-text-stroke`). */
  val HaloStroke = 5.dp

  /**
   * Le tre ombre del colore del foglio, con il raggio di sfocatura **del prototipo** (CSS `text-shadow`, dove il raggio
   * è il doppio della deviazione standard). Sul disegno diventano raggi di Android con [shadowRadius].
   */
  val HaloShadows: List<Dp> = listOf(6.dp, 12.dp, 20.dp)

  /** Quanto resta colorata la parola appena detta, ritorno compreso. */
  const val LatestWordMillis: Int = 900

  /** Gli ultimi millisecondi di [LatestWordMillis], in cui il colore torna quello delle altre (scelta dell'engine). */
  const val LatestWordFadeMillis: Int = 200

  /** La salita delle righe quando ne arriva una nuova (scelta dell'engine: la curva che rallenta, senza rimbalzo). */
  const val RiseMillis: Int = 320

  /** Le parole sotto il dito: al 97 %, verso il dito. */
  const val PressScale: Float = .97f

  /** Quanto ci mettono le parole a stringersi sotto il dito: 100 ms. */
  const val PressScaleMillis: Int = 100

  /** L'alone sotto il dito: largo 180 dp. */
  val PressDiameter = 180.dp

  /** Quanto ci mette a crescere l'alone sotto il dito: 280 ms. */
  const val PressGrowMillis: Int = 280

  /** L'uscita dell'alone sotto il dito al rilascio (scelta dell'engine). */
  const val PressReleaseMillis: Int = 200

  /** L'opacità dell'alone sotto il dito nel tema chiaro (inchiostro scuro): 14 %. */
  const val PressAlphaLight: Float = .14f

  /** L'opacità dell'alone sotto il dito nel tema scuro (inchiostro chiaro): 18 %. */
  const val PressAlphaDark: Float = .18f

  /**
   * R39 (K-16) · Quanto ci mette la lucentezza di `processing` ad attraversare le parole, da un bordo all'altro (scelta
   * dell'engine: un passaggio calmo, più lento della parola nuova). Segue la scala delle animazioni del sistema.
   */
  const val ShineMillis: Int = 1_200

  /** R39 (K-16) · La pausa fra un passaggio della lucentezza e il successivo: in pausa nessun fotogramma. */
  const val ShinePauseMillis: Int = 600

  /**
   * Lo stile di serie: la famiglia dei titoli del tema a 24 sp, seminero (scelta dell'engine: il prototipo non dice il
   * peso; il seminero tiene le lettere piene sopra la luce senza diventare un titolo).
   */
  @Composable
  fun textStyle(): TextStyle = MaterialTheme.typography.headlineSmall.copy(
    fontSize = TextSize,
    lineHeight = LineHeight,
    fontWeight = FontWeight.SemiBold,
    textAlign = TextAlign.Center,
  )

  /**
   * I colori di serie dal tema: le parole in `onSurface`, la parola nuova in `primary`, la pressione nell'inchiostro
   * al 14 % (o al 18 % se l'inchiostro è chiaro, cioè nel tema scuro). PampAI passa i colori del suo aspetto.
   */
  @Composable
  fun colors(
    ink: Color = MaterialTheme.colorScheme.onSurface,
    accent: Color = MaterialTheme.colorScheme.primary,
    press: Color = pressColor(ink),
  ): FluidLiveDictationColors = FluidLiveDictationColors(ink = ink, accent = accent, press = press)

  /** L'inchiostro al 14 % se è scuro (tema chiaro), al 18 % se è chiaro (tema scuro). */
  fun pressColor(ink: Color): Color =
    ink.copy(alpha = if (ink.luminance() > .5f) PressAlphaDark else PressAlphaLight)

  /**
   * Il raggio di `Paint.setShadowLayer` (px) che dà la stessa sfocatura di un `text-shadow` CSS di [cssBlurPx]. Il
   * CSS usa una gaussiana con deviazione standard metà del raggio; Android (Skia, HWUI) la ricava dal raggio come
   * `0,57735 × r + 0,5`. Senza questa conversione le ombre sarebbero più larghe di circa un sesto, e più deboli
   * vicino alle lettere, dove servono.
   */
  fun shadowRadius(cssBlurPx: Float): Float = ((cssBlurPx / 2f - .5f) / .57735f).coerceAtLeast(.01f)

  /**
   * Quanto è colorata la parola nuova, da 1 a 0, a una frazione [progress] di [LatestWordMillis]: piena fino a 700 ms,
   * poi torna lineare negli ultimi [LatestWordFadeMillis].
   */
  fun accentWeight(progress: Float): Float {
    val hold = 1f - LatestWordFadeMillis.toFloat() / LatestWordMillis
    return when {
      progress <= hold -> 1f
      progress >= 1f -> 0f
      else -> 1f - (progress - hold) / (1f - hold)
    }
  }
}

/** Gli aiuti puri del testo dal vivo: senza Compose attorno, e provati in `FluidLiveDictationTextTest`. */
object FluidLiveDictation {
  private const val Joiners = "'’-‐"

  private fun isCombiningMark(cp: Int): Boolean = when (Character.getType(cp)) {
    Character.NON_SPACING_MARK.toInt(),
    Character.COMBINING_SPACING_MARK.toInt(),
    Character.ENCLOSING_MARK.toInt(),
    -> true
    else -> false
  }

  private fun isJoiner(cp: Int): Boolean = cp < 0x10000 && cp.toChar() in Joiners

  /**
   * Se i code point subito prima di [pos] (eventuali segni combinanti preceduti da una lettera o cifra) formano una
   * lettera o cifra coi suoi segni, restituisce l'indice di inizio di quella lettera o cifra; altrimenti -1.
   */
  private fun wordClusterStart(text: String, pos: Int): Int {
    var p = pos
    while (p > 0) {
      val cp = text.codePointBefore(p)
      val prev = p - Character.charCount(cp)
      when {
        Character.isLetterOrDigit(cp) -> return prev
        isCombiningMark(cp) -> p = prev
        else -> return -1
      }
    }
    return -1
  }

  /**
   * L'ultima parola di [text], senza la punteggiatura attorno: lettere e cifre Unicode (compresi segni combinanti
   * attaccati e code point fuori dal BMP), con l'apostrofo e il trattino quando stanno fra due lettere
   * («dell'acqua», «Emilia-Romagna»). `null` se non ce n'è.
   */
  fun latestWord(text: String): TextRange? {
    var end = text.length
    while (end > 0) {
      if (wordClusterStart(text, end) >= 0) break
      val cp = text.codePointBefore(end)
      end -= Character.charCount(cp)
    }
    if (end == 0) return null
    var start = end
    while (start > 0) {
      val cluster = wordClusterStart(text, start)
      if (cluster >= 0) {
        start = cluster
      } else {
        val cp = text.codePointBefore(start)
        val beforeJoiner = start - Character.charCount(cp)
        if (isJoiner(cp) && beforeJoiner > 0 && wordClusterStart(text, beforeJoiner) >= 0) {
          start = beforeJoiner
        } else {
          break
        }
      }
    }
    return TextRange(start, end)
  }

  /** Quante parole stanno prima di [index]: l'identità della parola nuova insieme al suo testo. */
  fun wordsBefore(text: String, index: Int): Int {
    val limit = index.coerceIn(0, text.length)
    var count = 0
    var inWord = false
    var i = 0
    while (i < limit) {
      val cp = text.codePointAt(i)
      val step = Character.charCount(cp)
      if (i + step > limit) break
      val core = Character.isLetterOrDigit(cp)
      val mark = isCombiningMark(cp)
      if (core && !inWord) count++
      inWord = core || (inWord && (mark || isJoiner(cp)))
      i += step
    }
    return count
  }

  /** Il testo finale e il parziale del riconoscitore, uniti con uno spazio solo. */
  fun join(final: String, partial: String): String {
    val a = final.trim()
    val b = partial.trim()
    return when {
      a.isEmpty() -> b
      b.isEmpty() -> a
      else -> "$a $b"
    }
  }
}

/**
 * I contatori delle prove del testo dal vivo: **non sono API per le app**, come [FluidSettledSemanticsDiagnostics].
 * [layouts] conta le misure del testo, [recordings] le registrazioni dei livelli delle parole (alone, inchiostro e
 * parola nuova), [haloRecordings] quelle del solo alone, [draws] i disegni del componente e [drawNanos] il loro tempo
 * sul filo principale.
 */
object FluidLiveDictationDiagnostics {
  var layouts: Long = 0
    internal set
  var recordings: Long = 0
    internal set
  var haloRecordings: Long = 0
    internal set
  var draws: Long = 0
    internal set
  var drawNanos: Long = 0
    internal set

  fun reset() {
    layouts = 0
    recordings = 0
    haloRecordings = 0
    draws = 0
    drawNanos = 0
  }
}

/** Lo stato del componente fra misura, disegno e dito. Vive sul filo principale. */
@Stable
private class LiveDictationModel {
  // La misura in cache: si rifà solo se cambia una di queste.
  private var measuredText: String? = null
  private var measuredStyle: TextStyle? = null
  private var measuredWidth = -1
  private var measuredBounded = false
  private var measuredDirection: LayoutDirection? = null
  private var measuredDensity: Density? = null
  private var measuredFonts: FontFamily.Resolver? = null

  /** Il testo completo misurato, fuori dagli stati: la misura non deve osservare quello che scrive. */
  private var cached: TextLayoutResult? = null
  /** Le sole righe in vista (al più 4), fuori dagli stati per la fase di misura. */
  private var cachedVisible: TextLayoutResult? = null
  /** Le sole righe in vista come stato di Compose, così il disegno si rifà quando cambia il testo. */
  private var visibleLayout by mutableStateOf<TextLayoutResult?>(null)
  /** L'indice in `text` da cui inizia [visibleLayout]. */
  private var visibleOffset by mutableStateOf(0)
  private var margin = 0

  // Dove sta l'origine del testo completo nel componente: il bersaglio della misura più lo scarto della salita.
  private var target by mutableStateOf(0f)
  private var rise by mutableStateOf<Rise?>(null)
  private var riseJob: Job? = null
  private var placedLines = -1
  private var placedFirst = -1

  // La pressione.
  private val squeeze = Animatable(1f)
  private val glow = Animatable(0f)
  private var pressAt by mutableStateOf(Offset.Zero)

  // Gli ingressi del disegno: stati di Compose, così cambiare colore, alone o parola ridisegna anche a testo fermo.
  private var word by mutableStateOf<TextRange?>(null)
  private var accentWeight by mutableStateOf<State<Float>?>(null)
  private var colors by mutableStateOf<FluidLiveDictationColors?>(null)
  private var haloColor by mutableStateOf(Color.Transparent)

  // Le registrazioni fatte: campi primitivi/riferimento per non allocare liste o boxing in `draw()`.
  private var baseVis: TextLayoutResult? = null
  private var baseHalo = Color.Unspecified
  private var baseInk = Color.Unspecified
  private var baseSize = IntSize.Zero
  private var baseStrokePx = Float.NaN

  private var accentVis: TextLayoutResult? = null
  private var accentWord = TextRange.Zero
  private var accentColor = Color.Unspecified
  private var accentSize = IntSize.Zero
  private var hasAccentRecorded = false

  private var wordsSize = IntSize.Zero
  private var wordsHasAccent = false
  private var hasWordsRecorded = false

  private var leavingRef: TextLayoutResult? = null
  private var leavingHalo = Color.Unspecified
  private var leavingInk = Color.Unspecified
  private var leavingSize = IntSize.Zero
  private var leavingStrokePx = Float.NaN

  private var pressColorsKey = Color.Unspecified
  private var pressColors: List<Color> = emptyList()
  private var pressBrushColor = Color.Unspecified
  private var pressBrushCenter = Offset.Unspecified
  private var pressBrushRadius = Float.NaN
  private var pressBrush: PressRadialBrush? = null

  // R39 (K-16) · La lucentezza: il modo (uno stato, così cambiarlo ridisegna), i due livelli (nascono la prima volta che
  // servono), il passaggio della fascia da 0 a 1, e quello che è già registrato, per non registrarlo di nuovo.
  private var shineMode by mutableStateOf(LiveShine.Off)
  private var graphics: GraphicsContext? = null
  private var maskLayer: GraphicsLayer? = null
  private var shineLayer: GraphicsLayer? = null
  private val sweepProgress = Animatable(0f)
  private var maskVis: TextLayoutResult? = null
  private var maskSize = IntSize.Zero
  private var maskX = Float.NaN
  private var maskY = Float.NaN
  private var shineRecorded = LiveShine.Off
  private var shineColor = Color.Unspecified
  private var shineLeft = Float.NaN
  private var shineBrush: Brush? = null
  private var shineBrushColor = Color.Unspecified
  private var shineBrushWidth = Float.NaN
  private var shineWidth = 0f
  private var shineHeight = 0f
  private var shineDensity: Density? = null
  private var wordsHasShine = false

  /** Il passaggio della fascia, registrato senza allocare: la sagoma delle lettere e sopra, solo dentro, la fascia. */
  private val drawSweep: DrawScope.() -> Unit = {
    val mask = maskLayer
    val brush = shineBrush
    if (mask != null && brush != null) {
      drawLayer(mask)
      val left = shineLeft
      // Il pennello è legato alla tela: spostando la tela la fascia si sposta, il rettangolo (che copre tutto il
      // livello, così dove la fascia è trasparente la sagoma si cancella) torna al suo posto.
      translate(left = left) {
        drawRect(brush, topLeft = Offset(-left, 0f), size = Size(shineWidth, shineHeight), blendMode = BlendMode.SrcIn)
      }
    }
  }

  /** La tinta ferma del movimento ridotto: la sagoma delle lettere tinta tutta allo stesso modo. */
  private val drawTint: DrawScope.() -> Unit = {
    val mask = maskLayer
    if (mask != null) {
      drawLayer(mask)
      drawRect(color = shineColor, alpha = ShineStillAlpha, blendMode = BlendMode.SrcIn)
    }
  }

  private class Rise(
    val from: Float,
    val progress: Animatable<Float, *>,
    val leaving: TextLayoutResult?,
    val leavingHeight: Float,
  )

  fun inputs(word: TextRange?, accentWeight: State<Float>, colors: FluidLiveDictationColors, halo: Color) {
    this.word = word
    this.accentWeight = accentWeight
    this.colors = colors
    this.haloColor = halo
  }

  fun measuredVisible(): TextLayoutResult? = cachedVisible

  /** R39 (K-16) · Il modo della lucentezza; la prima volta che serve nascono i suoi due livelli. */
  fun shine(mode: LiveShine, context: GraphicsContext) {
    if (mode != LiveShine.Off && shineLayer == null) {
      graphics = context
      maskLayer = context.createGraphicsLayer()
      // Fuori schermo: la fascia entra solo dove ci sono le lettere (SrcIn sulla sagoma), poi il livello si posa sopra.
      shineLayer = context.createGraphicsLayer().also { it.compositingStrategy = CompositingStrategy.Offscreen }
    }
    shineMode = mode
  }

  /** R39 (K-16) · Il componente esce: i due livelli della lucentezza tornano al sistema. */
  fun releaseShine() {
    val context = graphics ?: return
    shineLayer?.let(context::releaseGraphicsLayer)
    maskLayer?.let(context::releaseGraphicsLayer)
    shineLayer = null
    maskLayer = null
    graphics = null
  }

  /**
   * R39 (K-16) · Il passaggio della fascia: da un bordo all'altro in [FluidLiveDictationDefaults.ShineMillis], poi la
   * pausa (nessun fotogramma), e di nuovo, finché [moves] resta vero. Con [moves] falso torna all'inizio e non chiede
   * niente.
   */
  suspend fun sweep(moves: Boolean, specScale: Float) {
    if (!moves) {
      sweepProgress.snapTo(0f)
      return
    }
    val millis = (FluidLiveDictationDefaults.ShineMillis * specScale).toInt()
    if (millis <= 0) return
    val pause = (FluidLiveDictationDefaults.ShinePauseMillis * specScale).toLong().coerceAtLeast(1L)
    while (true) {
      sweepProgress.snapTo(0f)
      sweepProgress.animateTo(1f, tween(millis, easing = LinearEasing))
      delay(pause)
    }
  }

  private fun ensureShineBrush(color: Color, band: Float): Brush {
    val cached = shineBrush
    if (cached != null && color == shineBrushColor && band == shineBrushWidth) return cached
    // Trasparente ai due lati dello stesso colore: la sfumatura non scurisce i bordi della fascia.
    return Brush.horizontalGradient(
      listOf(color.copy(alpha = 0f), color.copy(alpha = color.alpha * ShinePeak), color.copy(alpha = 0f)),
      startX = 0f,
      endX = band,
    ).also {
      shineBrush = it
      shineBrushColor = color
      shineBrushWidth = band
    }
  }

  fun measure(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    constraints: Constraints,
    margin: Int,
    direction: LayoutDirection,
    density: Density,
    fonts: FontFamily.Resolver,
  ): TextLayoutResult? {
    this.margin = margin
    if (text.isBlank()) {
      measuredText = null
      cached = null
      cachedVisible = null
      if (visibleLayout != null) visibleLayout = null
      if (visibleOffset != 0) visibleOffset = 0
      return null
    }
    val bounded = constraints.hasBoundedWidth
    val width = if (bounded) (constraints.maxWidth - 2 * margin).coerceAtLeast(0) else Constraints.Infinity
    val same = text == measuredText && style == measuredStyle && width == measuredWidth && bounded == measuredBounded &&
      direction == measuredDirection && density == measuredDensity && fonts === measuredFonts
    if (!same || cached == null) {
      FluidLiveDictationDiagnostics.layouts++
      // Con larghezza finita si fissa minWidth = width, così TextAlign.Center centra davvero le righe nel componente.
      val measureConstraints = if (bounded) Constraints.fixedWidth(width) else Constraints(maxWidth = Constraints.Infinity)
      val full = measurer.measure(
        text = text,
        style = style,
        constraints = measureConstraints,
        layoutDirection = direction,
        density = density,
        fontFamilyResolver = fonts,
        skipCache = true,
      )
      cached = full
      measuredText = text
      measuredStyle = style
      measuredWidth = width
      measuredBounded = bounded
      measuredDirection = direction
      measuredDensity = density
      measuredFonts = fonts
      val lines = full.lineCount
      val first = max(0, lines - FluidLiveDictationDefaults.MaxLines)
      if (first == 0) {
        cachedVisible = full
        visibleLayout = full
        visibleOffset = 0
      } else {
        val start = full.getLineStart(first)
        val vis = measurer.measure(
          text = text.substring(start),
          style = style,
          constraints = measureConstraints,
          layoutDirection = direction,
          density = density,
          fontFamilyResolver = fonts,
          skipCache = true,
        )
        cachedVisible = vis
        visibleLayout = vis
        visibleOffset = start
      }
    }
    return cached
  }

  /**
   * Il posto delle righe. La salita parte solo quando cambiano le righe (una nuova, o una riscritta dal riconoscitore):
   * se si sposta solo il contenitore (la tastiera che sale), le parole lo seguono senza ritardo.
   */
  fun place(
    scope: CoroutineScope,
    measurer: TextMeasurer,
    result: TextLayoutResult?,
    style: TextStyle,
    first: Int,
    bandTop: Int,
    margin: Int,
    still: Boolean,
    specScale: Float,
  ) {
    val lines = result?.lineCount ?: 0
    val newTarget = bandTop + margin - (result?.getLineTop(first) ?: 0f)
    val changed = lines != placedLines || first != placedFirst
    // Anima solo quando la finestra precedente [placedFirst, placedLines-1] e la nuova [first, lines-1] si toccano:
    // ripartenze da molte righe a una sola o salti improvvisi >= MaxLines scattano subito senza lanciare il testo fuori
    // riquadro né costruire righe `leaving` mai viste.
    val overlaps = placedLines > 0 && lines > 0 && first < placedLines && placedFirst < lines
    val duration = (FluidLiveDictationDefaults.RiseMillis * specScale).toInt()
    val animate = changed && !still && duration > 0 && overlaps
    if (animate && result != null) {
      // Letto senza osservarlo: la misura non deve rifarsi a ogni fotogramma della salita.
      val current = Snapshot.withoutReadObservation { target + riseOffset() }
      val delta = current - newTarget
      val leaving: TextLayoutResult?
      val leavingHeight: Float
      if (first > placedFirst && placedFirst >= 0) {
        val fromLine = placedFirst.coerceIn(0, first - 1)
        val endLine = minOf(first - 1, placedLines - 1).coerceAtLeast(fromLine)
        val start = result.getLineStart(fromLine)
        val end = result.getLineEnd(endLine, visibleEnd = true).coerceAtLeast(start)
        val leavingText = result.layoutInput.text.text.substring(start, end)
        if (leavingText.isNotBlank()) {
          leaving = measurer.measure(
            text = leavingText,
            style = style,
            constraints = result.layoutInput.constraints,
            layoutDirection = result.layoutInput.layoutDirection,
            density = result.layoutInput.density,
            fontFamilyResolver = result.layoutInput.fontFamilyResolver,
            skipCache = true,
          )
          leavingHeight = result.getLineTop(first) - result.getLineTop(fromLine)
        } else {
          leaving = null
          leavingHeight = 0f
        }
      } else {
        leaving = null
        leavingHeight = 0f
      }
      if (abs(delta) >= .5f || leaving != null) {
        riseJob?.cancel()
        val progress = Animatable(0f)
        rise = Rise(delta, progress, leaving, leavingHeight)
        riseJob = scope.launch {
          progress.animateTo(1f, tween(duration, easing = LinearEasing))
          rise = null
        }
      } else {
        riseJob?.cancel()
        rise = null
      }
    } else if (changed || still) {
      riseJob?.cancel()
      rise = null
    }
    placedLines = lines
    placedFirst = first
    target = newTarget
  }

  private fun riseOffset(): Float {
    val r = rise ?: return 0f
    return r.from * (1f - FluidMotion.EaseOut.transform(r.progress.value))
  }

  fun press(scope: CoroutineScope, at: Offset, still: Boolean, specScale: Float) {
    pressAt = at
    scope.launch {
      if (still) squeeze.snapTo(1f)
      else squeeze.animateTo(FluidLiveDictationDefaults.PressScale, tween((FluidLiveDictationDefaults.PressScaleMillis * specScale).toInt(), easing = FluidMotion.EaseOut))
    }
    scope.launch {
      glow.snapTo(0f)
      if (still) glow.snapTo(1f)
      else glow.animateTo(1f, tween((FluidLiveDictationDefaults.PressGrowMillis * specScale).toInt(), easing = FluidMotion.EaseOut))
    }
  }

  fun release(scope: CoroutineScope, still: Boolean, specScale: Float) {
    scope.launch {
      if (still) squeeze.snapTo(1f)
      else squeeze.animateTo(1f, tween((FluidLiveDictationDefaults.PressScaleMillis * specScale).toInt(), easing = FluidMotion.EaseOut))
    }
    scope.launch {
      if (still) glow.snapTo(0f)
      else glow.animateTo(0f, tween((FluidLiveDictationDefaults.PressReleaseMillis * specScale).toInt(), easing = FluidMotion.EaseOut))
    }
  }

  fun draw(
    scope: DrawScope,
    base: GraphicsLayer,
    accent: GraphicsLayer,
    words: GraphicsLayer,
    leavingLayer: GraphicsLayer,
  ) = with(scope) {
    val vis = visibleLayout ?: return@with
    val colors = colors ?: return@with
    val started = System.nanoTime()
    FluidLiveDictationDiagnostics.draws++
    base.compositingStrategy = CompositingStrategy.Offscreen
    leavingLayer.compositingStrategy = CompositingStrategy.Offscreen

    // Quanto l'alone esce dalle lettere: metà del contorno e tre deviazioni standard dell'ombra più larga.
    val strokePx = FluidLiveDictationDefaults.HaloStroke.toPx()
    var widest = 0f
    val shadows = FluidLiveDictationDefaults.HaloShadows
    for (i in shadows.indices) {
      val px = shadows[i].toPx()
      if (px > widest) widest = px
    }
    val bleed = ceil(strokePx / 2f + 1.5f * widest + 2f)
    val bleedX = max(0f, bleed - margin)
    val layerSize = IntSize(ceil(size.width + 2 * bleedX).toInt(), ceil(vis.size.height + 2 * bleed).toInt())
    val padX = max(0f, (size.width - 2 * margin - vis.size.width) / 2f)
    val inLayerX = margin + bleedX + padX
    val inLayerY = bleed

    if (vis !== baseVis || haloColor != baseHalo || colors.ink != baseInk || layerSize != baseSize || strokePx != baseStrokePx) {
      FluidLiveDictationDiagnostics.recordings++
      if (haloColor.alpha > 0f) FluidLiveDictationDiagnostics.haloRecordings++
      record(base, layerSize) {
        translate(inLayerX, inLayerY) { drawHaloAndInk(vis, haloColor, colors.ink, strokePx) }
      }
      baseVis = vis
      baseHalo = haloColor
      baseInk = colors.ink
      baseSize = layerSize
      baseStrokePx = strokePx
    }
    val offset = visibleOffset
    val visLen = vis.layoutInput.text.length
    val visWord = word?.let {
      val s = (it.min - offset).coerceAtLeast(0)
      val e = (it.max - offset).coerceAtMost(visLen)
      if (s < e) TextRange(s, e) else null
    }
    if (visWord != null) {
      if (!hasAccentRecorded || vis !== accentVis || visWord != accentWord || colors.accent != accentColor || layerSize != accentSize) {
        FluidLiveDictationDiagnostics.recordings++
        val path = vis.getPathForRange(visWord.min, visWord.max)
        record(accent, layerSize) {
          translate(inLayerX, inLayerY) {
            clipPath(path) { drawText(vis, color = colors.accent, shadow = Shadow.None, drawStyle = Fill) }
          }
        }
        accentVis = vis
        accentWord = visWord
        accentColor = colors.accent
        accentSize = layerSize
        hasAccentRecorded = true
      }
    }
    val weight = if (visWord == null) 0f else (accentWeight?.value ?: 0f).coerceIn(0f, 1f)
    accent.alpha = weight
    val hasAccent = visWord != null

    // R39 (K-16) · La lucentezza: la sagoma delle sole lettere, registrata una volta per testo, e sopra la fascia (o la
    // tinta ferma) solo dentro la sagoma. Sta nel livello delle parole sopra alone e inchiostro già composti: si stringe
    // col dito e sale con le righe come loro, e l'alone non la vede.
    val mode = shineMode
    val mask = maskLayer
    val shine = shineLayer
    val hasShine = mode != LiveShine.Off && mask != null && shine != null
    if (mode != LiveShine.Off && mask != null && shine != null) {
      if (vis !== maskVis || layerSize != maskSize || inLayerX != maskX || inLayerY != maskY) {
        FluidLiveDictationDiagnostics.recordings++
        record(mask, layerSize) {
          translate(inLayerX, inLayerY) { drawText(vis, color = Color.Black, shadow = Shadow.None, drawStyle = Fill) }
        }
        maskVis = vis
        maskSize = layerSize
        maskX = inLayerX
        maskY = inLayerY
        shineRecorded = LiveShine.Off
      }
      val layerDensity = shineDensity?.takeIf { it.density == density && it.fontScale == fontScale }
        ?: Density(density, fontScale).also { shineDensity = it }
      if (mode == LiveShine.Still) {
        if (shineRecorded != LiveShine.Still || colors.accent != shineColor) {
          shineColor = colors.accent
          shine.record(layerDensity, layoutDirection, layerSize, drawTint)
          shineRecorded = LiveShine.Still
        }
      } else {
        // Il verso della lettura: da sinistra, o da destra in una lingua che si scrive da destra. Ai due capi del
        // passaggio la fascia è tutta fuori dal livello, quindi la ripartenza e la pausa non si vedono.
        val width = layerSize.width.toFloat()
        val band = max(width * ShineBandFraction, ShineBandMin.toPx())
        val travel = width + band
        val p = sweepProgress.value
        val left = if (layoutDirection == LayoutDirection.Rtl) width - p * travel else p * travel - band
        if (shineRecorded != LiveShine.Moving || colors.accent != shineColor || left != shineLeft) {
          shineColor = colors.accent
          ensureShineBrush(colors.accent, band)
          shineLeft = left
          shineWidth = width
          shineHeight = layerSize.height.toFloat()
          shine.record(layerDensity, layoutDirection, layerSize, drawSweep)
          shineRecorded = LiveShine.Moving
        }
      }
    }

    if (!hasWordsRecorded || layerSize != wordsSize || hasAccent != wordsHasAccent || hasShine != wordsHasShine) {
      record(words, layerSize) {
        drawLayer(base)
        if (hasAccent) drawLayer(accent)
        if (hasShine && shine != null) drawLayer(shine)
      }
      wordsSize = layerSize
      wordsHasAccent = hasAccent
      wordsHasShine = hasShine
      hasWordsRecorded = true
    }

    // Il livello delle parole nel componente: margine in alto più lo scarto residuo della salita, meno il bordo dell'alone.
    val currentRise = rise
    val eased = if (currentRise == null) 1f else FluidMotion.EaseOut.transform(currentRise.progress.value)
    val riseDelta = if (currentRise == null) 0f else currentRise.from * (1f - eased)
    val originX = -bleedX
    val originY = margin + riseDelta - bleed
    val s = squeeze.value
    words.pivotOffset = Offset(pressAt.x - originX, pressAt.y - originY)
    words.scaleX = s
    words.scaleY = s

    // L'alone del dito sta sotto le parole.
    val g = glow.value
    if (g > 0f) {
      val radius = FluidLiveDictationDefaults.PressDiameter.toPx() / 2f * (0.2f + 0.8f * g)
      val press = colors.press
      if (press != pressColorsKey) {
        pressColorsKey = press
        pressColors = listOf(press, press.copy(alpha = press.alpha * .5f), press.copy(alpha = 0f))
      }
      val brush = if (pressBrush != null && press == pressBrushColor && pressAt == pressBrushCenter && radius == pressBrushRadius) {
        pressBrush!!
      } else {
        PressRadialBrush(pressAt, radius, pressColors).also {
          pressBrush = it
          pressBrushColor = press
          pressBrushCenter = pressAt
          pressBrushRadius = radius
        }
      }
      drawCircle(
        brush = brush,
        radius = radius,
        center = pressAt,
        alpha = (g * 2f).coerceAtMost(1f),
      )
    }

    // La riga uscita in alto durante la salita: registrata una volta sola, sfuma cambiando solo alpha del livello.
    val leaving = currentRise?.leaving
    if (currentRise != null && leaving != null) {
      val leavingAlpha = (1f - eased).coerceIn(0f, 1f)
      if (leavingAlpha > 0f) {
        val currentLeavingSize = IntSize(layerSize.width, ceil(leaving.size.height + 2 * bleed).toInt())
        val leavingPadX = max(0f, (size.width - 2 * margin - leaving.size.width) / 2f)
        val leavingInX = margin + bleedX + leavingPadX
        if (leaving !== leavingRef || haloColor != leavingHalo || colors.ink != leavingInk || currentLeavingSize != leavingSize || strokePx != leavingStrokePx) {
          FluidLiveDictationDiagnostics.recordings++
          record(leavingLayer, currentLeavingSize) {
            translate(leavingInX, inLayerY) { drawHaloAndInk(leaving, haloColor, colors.ink, strokePx) }
          }
          leavingRef = leaving
          leavingHalo = haloColor
          leavingInk = colors.ink
          leavingSize = currentLeavingSize
          leavingStrokePx = strokePx
        }
        val leavingOriginY = originY - currentRise.leavingHeight
        leavingLayer.alpha = leavingAlpha
        leavingLayer.pivotOffset = Offset(pressAt.x - originX, pressAt.y - leavingOriginY)
        leavingLayer.scaleX = s
        leavingLayer.scaleY = s
        translate(originX, leavingOriginY) { drawLayer(leavingLayer) }
      }
    }

    translate(originX, originY) { drawLayer(words) }
    FluidLiveDictationDiagnostics.drawNanos += System.nanoTime() - started
  }

  /**
   * Disegna alone e inchiostro di [result].
   * Passa sempre esplicitamente `shadow` e `drawStyle`: `AndroidTextPaint` riusa il proprio stato mutabile fra
   * chiamate `drawText` sullo stesso `TextLayoutResult`, e `null` lascia attivi l'ombra o il contorno precedenti.
   */
  private fun DrawScope.drawHaloAndInk(result: TextLayoutResult, haloColor: Color, inkColor: Color, strokePx: Float) {
    if (haloColor.alpha > 0f) {
      val shadows = FluidLiveDictationDefaults.HaloShadows
      for (i in shadows.indices) {
        val radius = FluidLiveDictationDefaults.shadowRadius(shadows[i].toPx())
        drawText(result, color = haloColor, shadow = Shadow(haloColor, Offset.Zero, radius), drawStyle = Fill)
      }
      drawText(
        result,
        color = haloColor,
        shadow = Shadow.None,
        drawStyle = Stroke(width = strokePx, join = StrokeJoin.Round, cap = StrokeCap.Round),
      )
    }
    drawText(result, color = inkColor, shadow = Shadow.None, drawStyle = Fill)
  }

  /**
   * Registra [layer] con una densità sua. L'estensione `GraphicsLayer.record` di `DrawScope` passa come densità la
   * scena stessa, e dentro il disegno di un nodo la scena rimanda alla tela che la ospita: la densità chiede sé stessa
   * all'infinito.
   */
  private fun DrawScope.record(layer: GraphicsLayer, size: IntSize, block: DrawScope.() -> Unit) =
    layer.record(Density(density, fontScale), layoutDirection, size, block)
}

private val PressRadialStops = listOf(0f, .55f, 1f)

/** R39 (K-16) · La fascia della lucentezza: quattro decimi della larghezza delle parole, e mai meno di 64 dp. */
private const val ShineBandFraction = .4f
private val ShineBandMin = 64.dp

/** R39 (K-16) · Quanto è piena la fascia al centro: le lettere prendono quasi tutto il colore della parola nuova. */
private const val ShinePeak = .9f

/** R39 (K-16) · La tinta ferma del movimento ridotto: un terzo del colore della parola nuova sulle lettere. */
private const val ShineStillAlpha = .35f

private class PressRadialBrush(
  private val center: Offset,
  private val radius: Float,
  private val colors: List<Color>,
) : ShaderBrush() {
  override fun createShader(size: Size): Shader = RadialGradientShader(center, radius, colors, PressRadialStops)
}
