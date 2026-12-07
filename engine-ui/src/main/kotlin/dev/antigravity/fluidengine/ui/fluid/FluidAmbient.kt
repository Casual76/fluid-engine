// R5 C9: `FluidHeroMotif` è deprecato ma resta nel costruttore di FluidAmbient, che lo accetta e lo ignora.
@file:Suppress("DEPRECATION")

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import dev.antigravity.fluidengine.ui.theme.fluidOpaqueThemeBackground

/**
 * Il fondale di una schermata: una lavata di colore, e nient'altro.
 *
 * Esiste per una ragione sola, e vale la pena scriverla: **il vetro sopra il grigio è invisibile per
 * costruzione.** Una superficie che rifrange una pagina piatta produce una pagina piatta, quindi in
 * un'app di superfici grigie il materiale non ha niente da fare e la sua assenza si legge come un
 * bug. Il canvas è quello che si guarda *attraverso*.
 *
 * Riusa l'anello di toni che [FluidHero] ha già — stessa mappa fra sezione e colore, così
 * l'intestazione di una schermata e il suo fondale non possono divergere — ma lo porta a schermo
 * intero e molto più diluito. La lavata è procedurale, quindi il fondale segue accento dinamico,
 * tema AMOLED e Material You senza un asset e senza altro lavoro.
 *
 * **Niente disegni (4.0, R5 C9).** Fino alla R5 sopra la lavata c'era un motivo ([FluidHeroMotif]: puntini, barre,
 * onde) nell'angolo in alto a destra. Stava dietro i titoli e fra le card, e in «Liste lunghe» le barre sembravano tasti
 * spenti: Alessio ha scelto di toglierlo del tutto (29/11, domanda 9, «D»). [motif] e [showMotif] restano nel
 * costruttore, deprecati e ignorati, così le chiamate di prima compilano.
 *
 * **Il canvas è opaco.** È l'invariante che tiene in piedi tutto il resto: le transizioni di rotta
 * esigono esattamente una pagina leggibile a ogni pixel di ogni fotogramma, e la traslucenza di
 * questo disegno è *interna* alla pagina, mai fra pagine.
 */
@Immutable
data class FluidAmbient(
  val tone: FluidHeroTone,
  /** Deprecato e ignorato dalla 4.0 (R5 C9): il fondale non ha più disegni. Vedi [FluidHeroMotif]. */
  @Deprecated("Il fondale non ha più disegni (4.0, R5 C9): togli motif, basta il tono.")
  val motif: FluidHeroMotif = FluidHeroMotif.Glow,
  /**
   * Quanto il fondale si allontana dal fondo piatto. 0 è esattamente il fondo di oggi, 1 la lavata
   * piena.
   */
  val intensity: Float = 1f,
  /** Promuove qualunque tono alla famiglia dell'errore, come fa [FluidHero]. */
  val urgent: Boolean = false,
  /**
   * Deprecato e ignorato dalla 4.0 (R5 C9): spegneva il motivo, che non si disegna più. [FluidScreen] lo spegneva da sé
   * sulle pagine a colonne di un tablet; la lavata resta comunque, come prima.
   */
  @Deprecated("Il fondale non ha più disegni (4.0, R5 C9): showMotif non cambia niente, toglilo.")
  val showMotif: Boolean = true,
  /**
   * Uno sfondo vivo al posto della lavata (F8.11, `sfondi-vivi`): l'aurora, le onde o le stelle coi colori
   * di [tone], pesati da [intensity]. Solo per le pagine speciali (un benvenuto, un traguardo, la pagina vuota
   * dell'assistente), mai per quelle di tutti i giorni. Il fondale resta opaco e la chrome lo rifrange; si ferma da solo
   * col movimento ridotto, la batteria scarica e a pagina nascosta ([FluidLiveBackgroundCanvas]). Null: il fondale fermo.
   */
  val live: FluidLiveBackground? = null,
)

/**
 * Sotto il contenuto c'e' uno sfondo vivo (F8.28): il canvas della pagina e' un [FluidAmbient] con [FluidAmbient.live].
 * Lo danno [FluidScreen] (al suo corpo, quando dipinge il canvas da se') e [FluidAmbientSurface] (a tutta la finestra).
 *
 * Lo legge chi di serie scrive in grigio del tema (`onSurfaceVariant`), che e' fatto per la pagina piatta: sui colori
 * dell'aurora le voci non scelte del controllo segmentato scendevano a 1,8:1 (R4, W4 opus 7), e con questo segnale
 * prendono l'inchiostro pieno. Dentro un foglio o un pop-up (`LocalFluidCanvasIsGlass`) sotto c'e' il loro vetro, non
 * lo sfondo: li' non vale. Uno sfondo vivo dipinto dall'app dietro il canvas (`FluidLiveBackgroundCanvas` in un `Box`)
 * non lo dice nessuno.
 */
internal val LocalFluidVividCanvas = staticCompositionLocalOf { false }

/**
 * Il fondale a schermo intero e la sua registrazione per il vetro ([source]), come li vogliono [FluidScreen] e
 * [FluidAmbientSurface]. Fermo, è il canvas dentro la sorgente com'è sempre stato. Vivo ([FluidAmbient.live]), sono due
 * strati (F7.38, [FluidLiveAmbientLayers]): il vetro vede lo sfondo un passo su tre, l'occhio a 30 Hz.
 *
 * @param held vero mentre la pagina scorre (vedi [FluidLiveGlass.HeldRefreshMillis]).
 */
@Composable
internal fun FluidAmbientSource(ambient: FluidAmbient, source: GlassBackdropState, held: () -> Boolean = { false }) {
  val live = ambient.live
  if (live != null) {
    FluidLiveAmbientLayers(live, source, ambient.tone, ambient.intensity, held)
    return
  }
  Box(modifier = Modifier.fillMaxSize().glassBackdropSource(source)) {
    FluidAmbientCanvas(ambient)
  }
}

/**
 * Il fondale, disegnato a schermo intero.
 *
 * Due strati, dal fondo:
 *
 *  1. **Il fondo dell'app**, opaco. Se [FluidAmbient.intensity] è 0 il disegno finisce qui.
 *  2. **La lavata**: un alone del colore-contenitore della sezione nell'angolo in alto, che si
 *     esaurisce ben prima del fondo dello schermo. Concentrarla in alto non è estetica: è dove sta
 *     la chrome (che deve avere qualcosa da rifrangere) e dove *non* sta il grosso del testo lungo.
 *
 * Fino alla R5 c'era un terzo strato, il motivo in alto a destra ([FluidHeroMotif]): l'unica parte con dei bordi, messa
 * perché la rifrazione della chrome si leggesse *come* rifrazione anche a pagina ferma. Dalla 4.0 (R5 C9) non c'è più:
 * la chrome rifrange il contenuto che le scorre sotto, come su iOS 26.
 */
/**
 * I tre colori del fondale, risolti su una palette.
 *
 * Funzione pura, e la ragione per cui è separata dal disegno è che l'unica cosa che vale la pena
 * verificare qui non si può verificare disegnando: che a `intensity` 0 il fondale sia *esattamente*
 * il fondo di oggi, e che sette toni diano sette colori diversi. Sono le due proprietà che si
 * rompono in silenzio quando qualcuno tocca l'anello.
 */
@Immutable
internal data class FluidAmbientColors(
  val base: Color,
  val wash: Color,
  val glow: Color,
)

internal fun fluidAmbientColors(
  scheme: ColorScheme,
  ambient: FluidAmbient,
  background: Color = scheme.background,
): FluidAmbientColors {
  val amount = ambient.intensity.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 1f }
  // Il contenitore del tono è già una superficie chiara in tema chiaro e scura in tema scuro, quindi
  // mescolarcelo dentro non può ribaltare la polarità del fondo: `onBackground` resta leggibile
  // sopra il risultato in entrambi i temi.
  val colors = fluidHeroColors(scheme, ambient.tone, ambient.urgent)
  return FluidAmbientColors(
    base = lerp(background, colors.container, AmbientBaseStrength * amount),
    wash = lerp(background, colors.accent, AmbientWashStrength * amount),
    glow = lerp(background, colors.accent, AmbientGlowStrength * amount),
  )
}

@Composable
fun FluidAmbientCanvas(
  ambient: FluidAmbient,
  modifier: Modifier = Modifier,
) {
  val scheme = MaterialTheme.colorScheme
  val background = fluidOpaqueThemeBackground()
  val colors = remember(scheme, ambient, background) { fluidAmbientColors(scheme, ambient, background) }
  val amount = ambient.intensity.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 1f }

  val live = ambient.live
  if (live != null) {
    FluidLiveBackgroundCanvas(live, modifier.fillMaxSize(), tone = ambient.tone, intensity = ambient.intensity)
    return
  }
  Box(modifier = modifier.fillMaxSize()) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .drawBehind {
          drawRect(background)
          if (amount <= 0.001f) return@drawBehind
          // La lavata: aloni decentrati, non un gradiente verticale. Un gradiente da bordo a bordo
          // dà a ogni riga della lista lo stesso colore e il fondale sparisce di nuovo; tre aloni
          // fuori asse danno alla pagina un *sopra* e un *sotto*, che è quello che il vetro poi
          // mostra muovendosi.
          drawRect(
            brush = Brush.radialGradient(
              colors = listOf(colors.base, colors.base.copy(alpha = 0f)),
              center = Offset(size.width * 0.5f, size.height * -0.10f),
              radius = size.height * 0.92f,
            ),
          )
          drawRect(
            brush = Brush.radialGradient(
              colors = listOf(colors.wash, colors.wash.copy(alpha = 0f)),
              center = Offset(size.width * 0.92f, size.height * 0.02f),
              radius = size.height * 0.52f,
            ),
          )
          drawRect(
            brush = Brush.radialGradient(
              colors = listOf(colors.glow, colors.glow.copy(alpha = 0f)),
              center = Offset(size.width * -0.05f, size.height * 0.34f),
              radius = size.height * 0.40f,
            ),
          )
        },
    )
  }
}

/** Il contenitore del tono, largo e centrato in alto: il letto su cui stanno gli altri due. */
private const val AmbientBaseStrength = 0.75f

/**
 * L'accento vero, in alto a destra.
 *
 * Circa un sesto, e non di più: l'accento in tema chiaro è un colore saturo e scuro, e oltre questa
 * soglia il testo di contenuto comincia a perdere il contrasto che il vetro gli deve.
 */
private const val AmbientWashStrength = 0.17f

/** Lo stesso accento nell'angolo opposto, più debole: dà alla pagina una diagonale. */
private const val AmbientGlowStrength = 0.10f
