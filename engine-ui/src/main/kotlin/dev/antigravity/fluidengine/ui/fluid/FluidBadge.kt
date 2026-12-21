package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import kotlin.math.min

/** Le misure del [FluidBadge] e del [FluidGlassBadge]. */
object FluidBadgeDefaults {
  /** Il diametro del pallino: 8 dp. Non cresce con il testo di sistema: non contiene niente da leggere. */
  val DotSize: Dp = 8.dp

  /** L'altezza minima della capsula col numero: 16 dp. Col testo grande la capsula cresce con il numero. */
  val MinHeight: Dp = 16.dp

  /** Il numero oltre il quale la capsula dice «99+». */
  const val Max: Int = 99

  /** Il diametro del pallino in variante vetro: 10 dp per ospitare il bordo vetroso dell'engine. */
  val GlassDotSize: Dp = 10.dp

  /** Altezza minima della capsula numerica in variante vetro (cresce con il testo di sistema). */
  val GlassMinHeight: Dp = 20.dp

  /** Altezza minima della capsula di testo breve ([FluidGlassBadge]), cresce al 200% `fontScale`. */
  val GlassLabelMinHeight: Dp = 22.dp
}

/**
 * Il testo di una capsula numerica: il numero, o «99+» se supera [max]; vuoto per zero e per i valori
 * negativi (un badge a zero non si disegna).
 *
 * Pura, perche' il troncamento e' la parte che sbagliano tutti («100+» invece di «99+», «0» in un
 * cerchietto) e si prova senza una composizione.
 */
fun fluidBadgeText(count: Int, max: Int = FluidBadgeDefaults.Max): String {
  val cap = max.coerceAtLeast(1)
  return when {
    count <= 0 -> ""
    count > cap -> "$cap+"
    else -> count.toString()
  }
}

/**
 * Firma JVM mantenuta per la compatibilita' binaria dei chiamanti compilati prima della variante vetro
 * (`glass = false` di serie).
 */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
@Suppress("ModifierParameter")
fun FluidBadge(
  count: Int? = null,
  modifier: Modifier = Modifier,
  max: Int = FluidBadgeDefaults.Max,
  color: Color = Color.Unspecified,
  contentDescription: String? = null,
) = FluidBadge(
  count = count,
  modifier = modifier,
  max = max,
  color = color,
  contentDescription = contentDescription,
  glass = false,
  backdrop = null,
)

/**
 * Il segno piccolo di «c'e' qualcosa»: un pallino, o una capsula con un numero («3», «99+»).
 *
 * **Perche' esiste.** Le non lette di una cartella, gli aggiornamenti di un negozio, le comunicazioni
 * di una scuola, il «c'e' qualcosa di nuovo» di una zona della barra: la stessa cosa disegnata in
 * cinque modi, con il numero a 99 che in tre di questi usciva dalla capsula e in uno non andava a
 * capo ma si tagliava. Qui il segno e' uno, con le cifre di larghezza fissa (nessun salto di
 * larghezza mentre il numero cambia) e il contrasto calcolato.
 *
 * **Tre stati, e zero non e' il pallino.**
 * - [count] null: il **pallino**, «c'e' qualcosa» senza dire quanto.
 * - [count] 0 (o negativo, che e' un dato sbagliato e non un caso): **niente**, non si disegna nulla
 *   e non occupa spazio. Zero non diventa un pallino per conto suo: un pallino acceso su «0 non lette»
 *   e' una bugia.
 * - [count] > 0: la capsula col numero, «99+» oltre [max].
 *
 * **Accessibilita': il numero si dice una volta.** E' muto di serie ([contentDescription] null): lo
 * porta una riga o una voce che gia' dice «Posta in arrivo, 3 non lette» in un nodo solo, e dirlo
 * anche dal badge sarebbe «3, Posta in arrivo, 3 non lette». Un badge che sta da solo (un'icona
 * con un numero) passa la frase intera, **con la quantita' vera**: «150 non lette» anche se il disegno
 * dice «99+». Un pallino senza descrizione non e' leggibile da nessuno, ed e' voluto: vale per i segni
 * che non devono disturbare (la zona Chat con novita').
 *
 * **Misure.** Il pallino e' [FluidBadgeDefaults.DotSize] e non cresce; la capsula e' alta almeno
 * [FluidBadgeDefaults.MinHeight] e **cresce con il testo di sistema** (a 200% «99+» resta dentro la sua
 * capsula, che si allarga): il numero e' informazione, il pallino no.
 *
 * **Contrasto.** Il colore passato e' un'identita' (l'accento, il colore di un account), non una
 * garanzia di leggibilita': il riempimento si porta, **del minimo che serve**, dove si stacca a 3:1 da
 * tutte le superfici (anche dalla pellicola del vetro, che in tema scuro e' quasi bianca) e la cifra
 * che ci sta sopra arriva a 4,5:1 ([fluidBadgeColors]). Il colore che si vede puo' quindi essere un
 * poco piu' scuro (o chiaro) di quello passato.
 *
 * **Variante vetro (`glass = true`, F8.145b).** Opt-in e retrocompatibile al 100%: con `glass = false`
 * (di serie) disegna in modo identico al bit a prima. Con `glass = true` usa la vera superficie di
 * vetro dell'engine (`glassSurface` con `GlassDefaults.buttonOptics()` su API 33+, zero 3D finto o
 * gradienti a bolla, e ripiego pulito con filo sottile sotto API 31 / `reduceTransparency`),
 * mantenendo il contrasto ≥ 4,5:1 sul testo e ≥ 3:1 dalle superfici in chiaro, scuro e 200% `fontScale`.
 *
 * **Il numero scorre** (F8.1b): quando cambia, scorrono solo le cifre cambiate, in su se cresce e in giu' se cala,
 * sfocate mentre viaggiano ([FluidNumericText], come le cifre di `numericText` di SwiftUI). La capsula segue la larghezza
 * nuova; col movimento ridotto il numero cambia a dissolvenza.
 *
 * **Entrata e uscita fluide** (R40 · n. 2): il passaggio `0 -> N` (`null -> N` in barra) cresce dal centro con scala e
 * opacita' ([FluidMotion.fluid]), mentre `N -> 0` rientra dolcemente ([FluidMotion.snappy]) tenendo visibile l'ultimo
 * valore senza mai mostrare `"0"` e smontandosi a fine corsa (0 fotogrammi e nessuna semantica a riposo; cambio diretto
 * con movimento ridotto).
 *
 * @param count vedi sopra.
 * @param max oltre questo numero la capsula scrive «max+»; da 1 in su.
 * @param color il colore del segno; di serie l'accento del tema.
 * @param contentDescription la frase letta da TalkBack, o null per un badge muto.
 * @param glass se `true`, disegna il badge con il vetro pulito dell'engine; di serie `false` (invariato).
 * @param backdrop fondale opzionale da rifrangere quando [glass] è `true`; di serie segue il contesto di pagina.
 */
@Composable
@Suppress("ModifierParameter") // firma pubblicata: la posizione di `modifier` e' compatibilita' sorgente (le protegge Compat*), spostarla rompe le chiamate posizionali
fun FluidBadge(
  count: Int? = null,
  modifier: Modifier = Modifier,
  max: Int = FluidBadgeDefaults.Max,
  color: Color = Color.Unspecified,
  contentDescription: String? = null,
  glass: Boolean = false,
  backdrop: GlassBackdropState? = null,
) {
  val targetVisible = count == null || count > 0
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  // R40-B4a · n. 2 · Tiene vivo l'ultimo conteggio visibile durante l'uscita N -> 0 (cosi' non mostra mai "0").
  val memory = remember { FluidBadgeVisibilityMemory(count) }
  if (targetVisible) {
    memory.count = count
  }
  val progress = remember { Animatable(if (targetVisible) 1f else 0f) }
  var mounted by remember { mutableStateOf(targetVisible) }
  LaunchedEffect(targetVisible, reduced) {
    if (targetVisible) {
      mounted = true
      if (reduced) {
        progress.snapTo(1f)
      } else if (progress.value != 1f) {
        progress.animateTo(1f, FluidMotion.fluid())
      }
    } else {
      if (reduced) {
        progress.snapTo(0f)
        mounted = false
      } else if (progress.value != 0f) {
        progress.animateTo(0f, FluidMotion.snappy())
        mounted = false
      } else {
        mounted = false
      }
    }
  }
  if (!targetVisible && (reduced || !mounted)) return

  val shownCount = if (targetVisible) count else memory.count
  if (shownCount != null && shownCount <= 0) return

  val animatingProgress by remember {
    derivedStateOf { progress.value != 1f || progress.isRunning }
  }
  val animatingVisibility = !reduced && (!targetVisible || animatingProgress)

  val scheme = MaterialTheme.colorScheme
  val base = if (color != Color.Unspecified) color else scheme.primary
  val film = GlassDefaults.glassFilm()
  // Un nodo solo in tutti e due i casi: con la frase, la frase e basta (la cifra «99+» che il disegno
  // mostra non si legge, o TalkBack direbbe «100 non lette, 99 piu»); muto, niente. Durante l'uscita
  // (`!targetVisible`) il badge non annuncia piu' un conteggio chiuso.
  val semanticsModifier = if (targetVisible && contentDescription != null) {
    Modifier.clearAndSetSemantics { this.contentDescription = contentDescription }
  } else {
    Modifier.clearAndSetSemantics { }
  }
  val visibilityLayerBlock: (GraphicsLayerScope.() -> Unit)? = if (animatingVisibility) {
    {
      val p = progress.value
      val scale = (FluidBadgeEnterMinScale + (1f - FluidBadgeEnterMinScale) * p).coerceAtLeast(0f)
      transformOrigin = TransformOrigin.Center
      scaleX = scale
      scaleY = scale
      alpha = p.coerceIn(0f, 1f)
    }
  } else {
    null
  }
  val visibilityModifier = if (visibilityLayerBlock != null) {
    Modifier.graphicsLayer(visibilityLayerBlock)
  } else {
    Modifier
  }

  if (!glass) {
    val colors = remember(base, scheme, film) { fluidBadgeColors(base, scheme, film) }
    if (shownCount == null) {
      Box(
        modifier = modifier
          .then(semanticsModifier)
          .then(visibilityModifier)
          .size(FluidBadgeDefaults.DotSize)
          .clip(FluidCapsuleShape)
          .background(colors.fill),
      )
      return
    }

    Box(
      modifier = modifier
        .then(semanticsModifier)
        .then(visibilityModifier)
        .defaultMinSize(minWidth = FluidBadgeDefaults.MinHeight, minHeight = FluidBadgeDefaults.MinHeight)
        .clip(FluidCapsuleShape)
        .background(colors.fill)
        .padding(horizontal = 5.dp),
      contentAlignment = Alignment.Center,
    ) {
      // Il numero scorre (F8.1b): solo le cifre cambiate, nel verso del cambio, col blur durante lo scorrimento. Muto per
      // TalkBack come prima: la frase (o il silenzio) l'ha messa il nodo del badge, qui sopra.
      FluidNumericText(
        text = fluidBadgeText(shownCount, max),
        value = shownCount.toDouble(),
        color = colors.ink,
        style = MaterialTheme.typography.labelSmall.copy(
          fontWeight = FontWeight.SemiBold,
          // Cifre di larghezza fissa: «11» e «88» occupano lo stesso, e un contatore che sale non fa
          // ballare la riga.
          fontFeatureSettings = "tnum",
          textAlign = TextAlign.Center,
        ),
      )
    }
    return
  }

  // Variante vetro pulita dell'engine (F8.145b): vera `glassSurface` + contrasto garantito, zero 3D finto.
  val dark = GlassDefaults.isDarkSurface()
  val reduceTransparency = currentFluidReduceTransparency()
  val activeBackdrop = backdrop ?: currentCanvasBackdrop() ?: LocalGlassBackdrop.current
  val glassColors = remember(base, scheme, film, dark, reduceTransparency) {
    fluidGlassBadgeColors(base, scheme, film, dark, reduceTransparency)
  }

  if (shownCount == null) {
    FluidGlassBadgeContainer(
      modifier = modifier
        .then(semanticsModifier)
        .size(FluidBadgeDefaults.GlassDotSize),
      colors = glassColors,
      dark = dark,
      backdrop = activeBackdrop,
      reduceTransparency = reduceTransparency,
      layerBlock = visibilityLayerBlock,
    ) { }
    return
  }

  FluidGlassBadgeContainer(
    modifier = modifier
      .then(semanticsModifier)
      .defaultMinSize(
        minWidth = FluidBadgeDefaults.GlassMinHeight,
        minHeight = FluidBadgeDefaults.GlassMinHeight,
      ),
    colors = glassColors,
    dark = dark,
    backdrop = activeBackdrop,
    reduceTransparency = reduceTransparency,
    layerBlock = visibilityLayerBlock,
  ) {
    Box(
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
      contentAlignment = Alignment.Center,
    ) {
      FluidNumericText(
        text = fluidBadgeText(shownCount, max),
        value = shownCount.toDouble(),
        color = glassColors.ink,
        style = MaterialTheme.typography.labelSmall.copy(
          fontWeight = FontWeight.SemiBold,
          fontFeatureSettings = "tnum",
          textAlign = TextAlign.Center,
        ),
      )
    }
  }
}

private const val FluidBadgeEnterMinScale = 0.35f

private class FluidBadgeVisibilityMemory(var count: Int?)

/**
 * Badge di testo breve in stile vetro pulito dell'engine (es. `"Nuovo"`, `"Beta"`, `"Pro"`).
 *
 * - Usa il vero materiale di vetro dell'engine (`glassSurface` con `GlassDefaults.buttonOptics()` su
 *   API 33+, zero 3D finto e zero gradienti a bolla) con ripiego pulito sotto API 31 o con
 *   `reduceTransparency`.
 * - Contrasto garantito ≥ 4,5:1 sul testo e ≥ 3:1 dalle superfici in chiaro e in scuro.
 * - Cresce naturalmente con `fontScale` fino al 200% senza mai tagliare l'etichetta.
 *
 * @param text etichetta breve da mostrare; se vuota o composta solo da spazi, il badge non si disegna.
 * @param modifier modificatore applicato alla capsula.
 * @param color colore d'identità della goccia di vetro; di serie l'accento primario del tema.
 * @param backdrop fondale opzionale da rifrangere; di serie segue il contesto di pagina.
 * @param contentDescription descrizione opzionale per TalkBack; se `null`, TalkBack legge [text].
 */
@Composable
fun FluidGlassBadge(
  text: String,
  modifier: Modifier = Modifier,
  color: Color = Color.Unspecified,
  backdrop: GlassBackdropState? = null,
  contentDescription: String? = null,
) {
  if (text.isBlank()) return
  val scheme = MaterialTheme.colorScheme
  val base = if (color != Color.Unspecified) color else scheme.primary
  val film = GlassDefaults.glassFilm()
  val dark = GlassDefaults.isDarkSurface()
  val reduceTransparency = currentFluidReduceTransparency()
  val activeBackdrop = backdrop ?: currentCanvasBackdrop() ?: LocalGlassBackdrop.current
  val glassColors = remember(base, scheme, film, dark, reduceTransparency) {
    fluidGlassBadgeColors(base, scheme, film, dark, reduceTransparency)
  }

  val semanticsModifier = if (contentDescription != null) {
    Modifier.clearAndSetSemantics { this.contentDescription = contentDescription }
  } else {
    Modifier
  }

  FluidGlassBadgeContainer(
    modifier = modifier
      .then(semanticsModifier)
      .defaultMinSize(
        minWidth = FluidBadgeDefaults.GlassLabelMinHeight,
        minHeight = FluidBadgeDefaults.GlassLabelMinHeight,
      ),
    colors = glassColors,
    dark = dark,
    backdrop = activeBackdrop,
    reduceTransparency = reduceTransparency,
  ) {
    Text(
      text = text,
      color = glassColors.ink,
      style = MaterialTheme.typography.labelSmall.copy(
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
      ),
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
    )
  }
}

/**
 * Forma rapida di [FluidGlassBadge] per un contatore numerico o un pallino in stile vetro (`count == null`).
 * Delega a [FluidBadge] con `glass = true`, mantenendo cifre tabulari scorrevoli ([FluidNumericText]) e
 * semantica identica.
 */
@Composable
fun FluidGlassBadge(
  count: Int?,
  modifier: Modifier = Modifier,
  max: Int = FluidBadgeDefaults.Max,
  color: Color = Color.Unspecified,
  backdrop: GlassBackdropState? = null,
  contentDescription: String? = null,
) = FluidBadge(
  count = count,
  modifier = modifier,
  max = max,
  color = color,
  contentDescription = contentDescription,
  glass = true,
  backdrop = backdrop,
)

// ---------------------------------------------------------------------------------------------------------------------
// Contenitore vetro pulito dell'engine (vera `glassSurface`, zero 3D finto, zero gradienti a bolla)
// ---------------------------------------------------------------------------------------------------------------------

@Composable
private fun FluidGlassBadgeContainer(
  modifier: Modifier,
  colors: FluidGlassBadgeColors,
  dark: Boolean,
  backdrop: GlassBackdropState?,
  reduceTransparency: Boolean,
  layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  val useLiveGlass = backdrop != null && !reduceTransparency && isRenderEffectSupported()
  val fallbackRim = remember(dark) { glassRimRecipe(dark) }

  val surfaceModifier = if (useLiveGlass) {
    // Vero materiale vetro dell'engine (`GlassBody1` + `GlassLight1` + `GlassShadow` in Liquid,
    // lente + bordo speculare nativi in Classic): nessuna ombra finta né bolle dipinte.
    // Quando l'entrata/uscita anima, la trasformazione sta dentro `layerBlock` così `drawBackdrop`
    // la inverte campionando lo sfondo reale; a riposo `layerBlock` è null.
    Modifier.glassSurface(
      state = backdrop!!,
      tint = GlassTint(
        overlay = colors.fill,
        fallback = colors.solidFill,
        hairline = colors.outerHairline,
        mode = GlassTintMode.Fixed,
      ),
      shape = FluidCapsuleShape,
      role = GlassRole.Interactive,
      optics = GlassDefaults.buttonOptics(),
      layerBlock = layerBlock,
    )
  } else {
    // Ripiego pulito (API < 31, senza fondale o `reduceTransparency`): tinta calibrata + filo sottilissimo
    // dell'engine (`glassRimRecipe`), zero 3D finto e zero gradienti verticali.
    Modifier
      .then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
      .clip(FluidCapsuleShape)
      .background(colors.fill)
      .drawWithContent {
        drawContent()
        if (size.minDimension > 0f) {
          val strokePx = 0.75.dp.toPx()
          val inset = strokePx / 2f
          val inner = Rect(inset, inset, size.width - inset, size.height - inset)
          if (inner.width > 0f && inner.height > 0f) {
            val r = min(inner.width, inner.height) / 2f
            val path = Path().apply { addRoundRect(RoundRect(inner, CornerRadius(r))) }
            drawPath(
              path = path,
              color = fallbackRim.color.copy(alpha = fallbackRim.color.alpha * 0.75f),
              style = Stroke(width = strokePx),
              blendMode = fallbackRim.blendMode,
            )
          }
        }
      }
  }

  Box(
    modifier = modifier.then(surfaceModifier),
    contentAlignment = Alignment.Center,
  ) {
    content()
  }
}

// ---------------------------------------------------------------------------------------------------------------------
// Aritmetica pura dei colori (classico invariato + variante vetro con contrasto garantito)
// ---------------------------------------------------------------------------------------------------------------------

/**
 * Il riempimento di un [FluidBadge] e la cifra che ci sta sopra.
 *
 * Due passi, nell'ordine: il riempimento si porta a 3:1 da ogni superficie su cui puo' stare (la
 * pagina, una card, una card piu' alta e la pellicola del vetro: [legibleFill], la stessa regola delle
 * barre di avanzamento), poi la cifra si porta a 4,5:1 sul riempimento ([fluidReadableOn]). I due
 * passi spingono dalla stessa parte (via dalla superficie, verso il contrasto con l'inchiostro), quindi
 * il secondo non disfa il primo.
 *
 * Pura: e' aritmetica di colori da provare su tutta la palette, in chiaro e in scuro.
 */
internal fun fluidBadgeColors(color: Color, scheme: ColorScheme, glassFilm: Color? = null): FluidReadableColors {
  val surfaces = buildList {
    add(scheme.surface)
    add(scheme.surfaceContainerLow)
    add(scheme.surfaceContainerHigh)
    glassFilm?.let { add(it) }
  }
  return fluidReadableOn(legibleFill(color.copy(alpha = 1f), surfaces))
}

/** Colori risolti per la goccia di vetro di [FluidBadge] (`glass = true`) e [FluidGlassBadge]. */
@Immutable
internal data class FluidGlassBadgeColors(
  /** Riempimento traslucido (o opaco con `reduceTransparency`) che regge ≥ 3:1 composto su tutte le superfici. */
  val fill: Color,
  /** Versione opaca di ripiego sotto API 31 o senza fondale. */
  val solidFill: Color,
  /** Inchiostro di cifre/etichetta, garantito ≥ 4,5:1 sul riempimento composto su ogni superficie. */
  val ink: Color,
  /** Filo perimetrale sottile di definizione. */
  val outerHairline: Color,
  /** Riflesso morbido laterale/inferiore lungo il bordo. */
  val rim: Color,
  /** Luce speculare superiore sul filo del bordo. */
  val topSpecular: Color,
  /** Ombra soffusa di stacco tinta col colore della goccia. */
  val shadow: Color,
)

private val GlassBadgeInkLight = Color(0xFFFDFDFF)
private val GlassBadgeInkDark = Color(0xFF121214)

/**
 * Calcola i colori della goccia di vetro garantendo **entrambi** i vincoli WCAG su tutte le superfici
 * (`surface`, `surfaceContainerLow`, `surfaceContainerHigh` e [glassFilm]):
 * - stacco della goccia composta dal fondo `≥ 3:1` ([FluidFillMinContrast]);
 * - leggibilità dell'etichetta/cifra sopra la goccia composta `≥ 4,5:1` ([FluidInkMinContrast]).
 *
 * Pura e verificata su tutta la palette in chiaro e in scuro in `F8p145SelectAndGlassBadgeTest`.
 */
internal fun fluidGlassBadgeColors(
  color: Color,
  scheme: ColorScheme,
  glassFilm: Color? = null,
  dark: Boolean = false,
  reduceTransparency: Boolean = false,
): FluidGlassBadgeColors {
  val surfaces = buildList {
    add(scheme.surface)
    add(scheme.surfaceContainerLow)
    add(scheme.surfaceContainerHigh)
    glassFilm?.let { add(it) }
  }

  val baseOpaque = color.copy(alpha = 1f)
  val targetAlpha = if (reduceTransparency) 1f else if (dark) 0.80f else 0.82f

  fun bestInkOn(candidateFill: Color): Pair<Color, Float> {
    val inks = listOf(GlassBadgeInkLight, GlassBadgeInkDark, Color.White, Color.Black)
    var chosenInk = Color.White
    var bestWorst = -1f
    for (ink in inks) {
      val worst = surfaces.minOf { behind ->
        fluidContrastRatio(ink, candidateFill.compositeOver(behind))
      }
      if (worst > bestWorst) {
        bestWorst = worst
        chosenInk = ink
      }
    }
    // Preferisci gli inchiostri morbidi del design system se già soddisfano 4,5:1 su tutti i fondi.
    val softCandidates = listOf(GlassBadgeInkLight, GlassBadgeInkDark)
    val bestSoft = softCandidates.maxBy { ink ->
      surfaces.minOf { behind -> fluidContrastRatio(ink, candidateFill.compositeOver(behind)) }
    }
    val softRatio = surfaces.minOf { behind -> fluidContrastRatio(bestSoft, candidateFill.compositeOver(behind)) }
    return if (softRatio >= FluidInkMinContrast) bestSoft to softRatio else chosenInk to bestWorst
  }

  fun worstSurfaceContrast(candidateFill: Color): Float =
    surfaces.minOf { behind -> fluidContrastRatio(candidateFill.compositeOver(behind), behind) }

  // Passo 1: porta il riempimento traslucido ad almeno 3:1 da tutte le superfici.
  var fill = legibleFill(baseOpaque.copy(alpha = targetAlpha), surfaces, minContrast = FluidFillMinContrast)
  var (ink, inkRatio) = bestInkOn(fill)

  // Passo 2: se un colore di mezzo tono composto sulle diverse superfici scende sotto 4,5:1 con l'inchiostro,
  // spingilo del minimo necessario verso il polo opposto finché entrambi i vincoli reggono ovunque.
  if (inkRatio < FluidInkMinContrast) {
    val toward = if (worstSurfaceContrast(Color.Black) >= worstSurfaceContrast(Color.White)) {
      Color.Black
    } else {
      Color.White
    }
    var low = 0f
    var high = 1f
    repeat(14) {
      val mid = (low + high) / 2f
      val probe = lerp(fill, toward, mid)
      val okSurface = worstSurfaceContrast(probe) >= FluidFillMinContrast
      val okInk = bestInkOn(probe).second >= FluidInkMinContrast
      if (okSurface && okInk) high = mid else low = mid
    }
    val nudged = lerp(fill, toward, high)
    val nudgedInk = bestInkOn(nudged)
    if (worstSurfaceContrast(nudged) >= FluidFillMinContrast - 0.01f && nudgedInk.second >= FluidInkMinContrast - 0.01f) {
      fill = nudged
      ink = nudgedInk.first
    } else {
      // Ripiego matematicamente garantito dal contratto di fluidBadgeColors.
      val fallback = fluidBadgeColors(baseOpaque, scheme, glassFilm)
      fill = fallback.fill
      ink = fallback.ink
    }
  }

  val solidFill = fill.copy(alpha = 1f)
  val outerHairline = if (dark) {
    Color.White.copy(alpha = 0.24f)
  } else {
    Color.Black.copy(alpha = 0.14f)
  }
  val rim = Color.White.copy(alpha = if (dark) 0.28f else 0.34f)
  val topSpecular = Color.White.copy(alpha = if (dark) 0.54f else 0.70f)
  val shadow = lerp(Color.Black, solidFill, 0.30f).copy(alpha = if (dark) 0.32f else 0.20f)

  return FluidGlassBadgeColors(
    fill = fill,
    solidFill = solidFill,
    ink = ink,
    outerHairline = outerHairline,
    rim = rim,
    topSpecular = topSpecular,
    shadow = shadow,
  )
}
