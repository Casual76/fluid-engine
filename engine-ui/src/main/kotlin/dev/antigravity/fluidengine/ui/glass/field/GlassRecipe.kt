/*
 * La RICETTA del materiale `Liquid`: da ciò che una superficie chiede (ruolo, ottica, taglia, lato del tema,
 * variante, intensità, profondità, qualità, pressione) a **tutti** i numeri che servono a disegnarla: la
 * catena a monte, gli uniform del corpo e della luce, l'ombra.
 *
 * È una sola, per tutte le strade del vetro (`glassSurface`, `glassControlSurface`, e da F1B
 * `fluidPhysicsSurface`, goccia, puck, piano flottante: piano 3.1), ed è pura: niente Compose, niente densità,
 * niente stato. Le lunghezze escono in **dp**; chi imposta gli uniform le porta nello spazio dello shader
 * (`gf/GlassFieldEffects.kt`, F1A.6). I numeri di gusto li legge dal profilo ([GlassLiquidProfile]) e non ne
 * contiene: qui c'è solo *come* un profilo diventa una lastra di una certa taglia.
 *
 * Le scene del banco, le tavole di gusto e le immagini di riferimento `golden/liquid` sono scritte da questa
 * funzione (`test/glass/field/trace/GlassSceneExportTest.kt`): ciò che si misura e si sceglie è ciò che
 * l'engine disegnerà.
 */
package dev.antigravity.fluidengine.ui.glass.field

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassBlurFloor
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassMaterialAccessibility
import dev.antigravity.fluidengine.ui.fluid.GlassOptics
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.clampGlassUnit
import dev.antigravity.fluidengine.ui.fluid.glassEdgeDepth
import dev.antigravity.fluidengine.ui.fluid.glassResolutionScale
import dev.antigravity.fluidengine.ui.fluid.glassSizeGain
import dev.antigravity.fluidengine.ui.fluid.sharper
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * La variante di vetro, nel senso di Apple. Il tipo pubblico (`FluidGlass.Regular` / `Clear` / `Identity`)
 * nasce in F2.2 e si traduce in questo; `Identity` è `intensity` zero.
 */
@Immutable
internal data class GlassLiquidVariant(
  /** Vero per il limpido; i tre numeri che seguono contano solo per lui. */
  val isClear: Boolean,
  /** Lo scurimento sotto il vetro, 0..1. Di serie [GlassLiquidClearDim]. */
  val dimming: Float = GlassLiquidClearDim,
  /** L'ingrandimento attorno al centro del pezzo, in viaggio come da fermo (`magnify` del corpo). Di serie zero. */
  val magnification: Float = 0f,
  /** Quanta della rifrazione del profilo resta. Di serie uno. */
  val refraction: Float = 1f,
) {
  /**
   * R40 · E1 · Quanto la lastra è un limpido **nudo**, 0..1: zero con lo scurimento di serie (o più), uno senza
   * scurimento, in linea in mezzo. È il peso con cui entra [GlassLiquidBareClear], cioè luce, filo e velo che fanno
   * leggere il vetro quando non c'è più lo scurimento a staccarlo dal fondo.
   */
  val bareShare: Float = if (isClear) clampGlassUnit(1f - dimming / GlassLiquidClearDim) else 0f

  /**
   * R40 · E1 · Vero se l'app ha scelto lei il limpido: allora la lente è quella che ha chiesto, e il viaggio non la
   * ritocca ([glassTravelRecipe]). Il limpido di serie viaggia come sempre.
   */
  val ownsLens: Boolean =
    isClear && (dimming != GlassLiquidClearDim || magnification != 0f || refraction != 1f)

  companion object {
    /** Il materiale del profilo: smerigliato, col suo velo. */
    val Regular: GlassLiquidVariant = GlassLiquidVariant(isClear = false)

    /**
     * Limpido: nessuna smerigliatura (la mescola `w` va a uno, **il raggio resta**: così fra le due varianti si
     * può animare senza rifare la cattura, piano 3.6), nessun velo, e sotto il vetro lo scurimento
     * [GlassLiquidClearDim] che tiene leggibile il contenuto. Lente, bordo e ombra restano.
     */
    val Clear: GlassLiquidVariant = GlassLiquidVariant(isClear = true)

    /** Le due varianti di serie. */
    val entries: List<GlassLiquidVariant> = listOf(Regular, Clear)
  }
}

/**
 * Ciò che [glassRecipe] calcola. È un contenitore che chi chiama **riusa**: la ricetta lo riscrive per intero
 * e non alloca, quindi si può chiamare a ogni fotogramma di una pressione.
 *
 * Le lunghezze sono in dp (`…Dp`), i colori non premoltiplicati, come gli uniform `layout(color)`. I nomi sono
 * quelli degli uniform dove ce n'è uno.
 *
 * Cosa **non** c'è, perché non è del materiale: la geometria (`offset`, `flex`, i pezzi: è il piano del
 * campo, `GlassFieldPlan`), `lightInBody` (lo decide il motore: 1 in viaggio),
 * `glowCenter`, `glowRadius` e il `glow` del momento (li dà il tocco; qui ci sono il massimo e il
 * riempimento), il filetto di `GlassEdge`.
 */
internal class GlassRecipe {

  // ---- La catena a monte: ColorFilter(saturazione) -> Blur(Clamp) -> mescola `w` -> corpo -------------------

  /** La saturazione prima della sfocatura. 1 = nessun filtro. */
  var saturation: Float = 1f

  /** Il raggio di sfocatura **di adesso** (scende con la qualità, mai con l'intensità). */
  var blurDp: Float = 0f

  /** La mescola `w`: quanto del nitido resta sopra lo sfocato. 1 = tutto nitido, 0 = tutto smerigliato. */
  var mix: Float = 1f

  /**
   * Il margine della cattura: `max(0, sfocatura − spessore della lente)`, calcolato sulla sfocatura **a
   * qualità piena** perché resti fermo mentre la qualità scende durante uno scorrimento (un margine che cambia
   * rifà la cattura: invariante 1). Chi monta la catena ci somma il margine del campo.
   */
  var paddingDp: Float = 0f

  /**
   * La frazione di risoluzione a cui catturare, prima del fattore di qualità: quella di oggi
   * (`glassResolutionScale` per `backdropResolution` dell'ottica), mai sotto [GlassLiquidMinCaptureScale].
   *
   * Si decide sulla sfocatura **del ruolo**, prima della regola della taglia: l'innesto la fissa in
   * composizione (`glassLiquidCaptureScale`), quando la taglia non c'è ancora, e la ricetta deve dire lo stesso
   * numero perché scene e lastre vere catturino uguale. Su una lastra grande, che sfoca un poco di più, vuol
   * dire una risoluzione un poco più alta del necessario: dalla parte sicura. Con la smerigliatura di 12 dp le
   * due strade davano lo stesso numero (oltre 10 dp la scala tocca il pavimento); con i 4,5 dp di serie no.
   */
  var captureScale: Float = 1f

  // ---- Il corpo (GlassBodyUniformsBlock) ---------------------------------------------------------------------

  var thicknessDp: Float = 0f

  /** Già **negato**, come lo vuole lo shader: un valore negativo campiona verso l'interno. */
  var refractionDp: Float = 0f
  var dome: Float = 0f
  var dispersion: Float = 0f

  /**
   * L'ingrandimento attorno al centro del pezzo. Zero a riposo, salvo un limpido che l'app ha voluto ingrandente
   * ([GlassLiquidVariant.magnification], R40 · E1); in viaggio lo accende [glassTravelRecipe].
   */
  var magnify: Float = 0f
  var materialize: Float = 0f
  var veilColor: Color = Color.Transparent
  var veilAdapt: Float = 0f
  var tintColor: Color = Color.Transparent
  var tintMode: Float = 0f
  var tintFollow: Float = 0f
  var bodyShade: Color = Color.Transparent
  var bodyShadeDepthDp: Float = 0f
  var bodyShadeLeanX: Float = 0f
  var bodyShadeLeanY: Float = 0f
  var dim: Float = 0f
  var grain: Float = 0f
  var aa: Float = GlassLiquidAa

  /**
   * F7.18: il materiale pieno che prende il posto del fondale quando la cattura è negata dal tetto della memoria del
   * vetro ([GlassBodyFallback]). È il velo della trasparenza ridotta (iOS «Riduci trasparenza», One UI «Riduci effetti
   * di trasparenza»), quello di [glassAccessibleFilm] a pieno: sul lato chiaro il velo neutro opaco, sul lato scuro lo
   * stesso velo avvicinato al nero come per la leggibilità, e per una pellicola fissa la pellicola piena. Opaco, perché
   * un vetro senza cattura sopra un testo leggibile è vetro limpido: il difetto del popover della capsula della data
   * sul Tab S9 (24 novembre 2026). Non specificato = nessun pieno calcolato (lo deduce [glassDeniedSolid]).
   */
  var deniedSolid: Color = Color.Unspecified

  // ---- La luce (GlassLightBlock) -----------------------------------------------------------------------------

  var rimWidthDp: Float = 0f
  var rimDark: Color = Color.Transparent
  var rimFeather: Float = 0f
  var rimLift: Float = 0f
  var reflexDirX: Float = 0f
  var reflexDirY: Float = -1f
  var reflexHalfWidth: Float = 0f
  var reflexOppositeHalfWidth: Float = 0f
  var reflexStrength: Float = 0f
  var reflexDepthDp: Float = 0f
  var reflexFloor: Float = 0f
  var reflexHalo: Float = 0f
  var lightColor: Color = Color.White

  /** `glow` quando la pressione è piena; il `glow` di adesso è questo per la pressione. */
  var glowPeak: Float = 0f
  var glowFill: Float = 0f

  // ---- L'ombra (GlassShadowSpec, e gli uniform di GlassTravelShadowBlock) ------------------------------------

  var shadowContactRadiusDp: Float = 0f
  var shadowAmbientRadiusDp: Float = 0f
  var shadowOffsetXDp: Float = 0f
  var shadowOffsetYDp: Float = 0f
  var shadowContactAlpha: Float = 0f
  var shadowAmbientAlpha: Float = 0f
  var shadowColor: Color = Color.Black

  /** Vero se a riposo c'è una luce da sommare (il disegno in `Plus`); il bagliore del tocco lo riaccende. */
  val drawsReflex: Boolean get() = materialize > 0f && reflexStrength > 0f && lightColor.alpha > 0f

  /** Vero se c'è un filo da posare (il disegno in `SrcOver`): falso sul lato scuro di serie. */
  val drawsRim: Boolean get() = materialize > 0f && rimDark.alpha > 0f

  /** Vero se c'è un'ombra da disegnare. */
  val drawsShadow: Boolean
    get() = (shadowContactAlpha + shadowAmbientAlpha) * shadowColor.alpha > GlassShadowMinAlpha

  /**
   * L'ombra come la vuole il nodo a riposo (`Modifier.glassShadow`), o `null` se non c'è. **Alloca**: chi la
   * legge in disegno la tiene finché i numeri non cambiano.
   */
  fun shadowSpec(): GlassShadowSpec? =
    if (!drawsShadow) {
      null
    } else {
      GlassShadowSpec(
        contactRadius = shadowContactRadiusDp.dp,
        ambientRadius = shadowAmbientRadiusDp.dp,
        offset = DpOffset(shadowOffsetXDp.dp, shadowOffsetYDp.dp),
        contactAlpha = shadowContactAlpha,
        ambientAlpha = shadowAmbientAlpha,
        color = shadowColor,
      )
    }
}

/**
 * Ciò che lo sfondo chiede al materiale (F2.2, piano 3.9): gli ingressi **adattivi** della ricetta, già filtrati e
 * animati da chi possiede la sonda (`rememberGlassAdaptiveState`, in `ui/fluid/FluidGlassAdaptive.kt`). Come
 * [GlassRecipe] è un contenitore che chi chiama **riusa**: si riempie prima di ogni ricetta, senza allocare.
 *
 * Due specie di numeri:
 *  - [darkness] è il **lato**, continuo: 0 = il lato chiaro del profilo, 1 = lo scuro, in mezzo la mescola delle due
 *    ricette. Non finito = il lato del tema (`darkSide`). Vale anche senza misura: è il punto a cui si aggancia il
 *    giro dei piccoli (F2.3), che lo anima coi tempi di R4 B6; per i grandi lo scrive l'adattività stessa (la quota di
 *    nero, [glassBlackShare]);
 *  - tutto il resto vale **solo** con [measured] vero. Con [measured] falso la ricetta è quella del lato, al bit.
 *
 * @property luminance la luminanza media dello sfondo (0..1).
 * @property darkLevel la luma della **parte scura** dello sfondo (0..1): [glassAdaptiveDarkLevel]. Decide il
 *   pavimento del velo chiaro ([GlassLiquidAdaptive.lightFloor]).
 * @property lightLevel la luma della **parte chiara** dello sfondo: decide quanto il velo scuro dei piccoli passa a
 *   quello dei grandi ([GlassLiquidAdaptive.darkDeepenFrom]).
 * @property texture quanto lo sfondo è fitto, 0..1 (`GlassBackdropStats.texture`): l'ombra sul testo.
 * @property color il colore medio dello sfondo: il colore dell'ombra ([GlassLiquidAdaptive.shadowHue]).
 * @property holdsSide vero se questo vetro **non gira** perché il suo contenuto non segue l'inchiostro (F2.3: un
 *   `glassSurface` qualunque, le barre che non danno l'inchiostro): sul lato scuro prende allora il soffitto del velo
 *   dei grandi ([GlassLiquidAdaptive.darkCeiling]), l'unico modo che gli resta di tenere leggibile il testo chiaro
 *   sopra una pagina bianca. Falso di serie: chi gira, gira.
 * @property holdShare M3c: con [holdsSide], quanta parte di quel soffitto la ricetta mette adesso, 0..1 (uno di serie:
 *   tutto). Lo abbassa solo lo stato adattivo mentre il gruppo di un contenitore entra o esce dall'essere a cavallo di un
 *   confine (`GlassAdaptiveState.groupHoldsSide`), perché al buio il corpo non cambi di ~30 livelli in un fotogramma.
 * @property onTextFade M4 (B2): quanta parte dell'ombra sul testo ([glassShadowOnText]) la ricetta mette adesso, 0..1.
 *   Uno di serie e dopo ogni [measure]: lo abbassa solo lo stato adattivo nella dissolvenza della **prima** lettura
 *   (`GlassAdaptiveState`), che scrive qui il suo valore dopo la misura. La dissolvenza va sull'effetto e non sulla
 *   trama perché il tetto ([GlassLiquidShadowOnTextCap]) la taglierebbe: sul lato scuro l'ombra arriva al tetto con
 *   poco più di un terzo della trama, e i 300 ms diventerebbero 45.
 * @property measureShare R6-C3d: quanta parte della ricetta **misurata** [glassRecipe] mette adesso, 0..1, contro quella
 *   senza misura dello stesso lato (uno di serie e dopo ogni [measure] e [unmeasured]: tutta la misura). Lo abbassa solo
 *   lo stato adattivo quando la **prima** lettura arriva tardi, col vetro già visto senza misura, e quando una decisione
 *   della barra continua da dove era la decisione di prima (`GlassAdaptiveState.enterFrom`): la misura entra in ~300 ms
 *   invece che in un fotogramma. Sul Tab S9, chiudendo «Duna» al buio, il corpo dei tasti della barra passava da 94 a 63
 *   livelli fra due vsync.
 */
internal class GlassAdaptiveMaterial {
  var measured: Boolean = false
  var darkness: Float = Float.NaN
  var luminance: Float = Float.NaN
  var darkLevel: Float = Float.NaN
  var lightLevel: Float = Float.NaN
  var texture: Float = 0f
  var color: Color = Color.Unspecified
  var holdsSide: Boolean = false
  var holdShare: Float = 1f
  var onTextFade: Float = 1f
  var measureShare: Float = 1f

  /**
   * R39 · AD-2 (E-179) · La pellicola fissa di questa superficie resta chiara anche sopra il nero, e il suo testo resta
   * scuro: sul lato scuro è piena, non un grigio medio su cui non si legge né un sottotitolo né una voce in rosso.
   */
  var filmStaysLight: Boolean = false

  /** Nessuna misura e il lato del tema: la ricetta di oggi. Restituisce sé stesso. */
  fun unmeasured(): GlassAdaptiveMaterial {
    measured = false
    darkness = Float.NaN
    luminance = Float.NaN
    darkLevel = Float.NaN
    lightLevel = Float.NaN
    texture = 0f
    color = Color.Unspecified
    holdsSide = false
    holdShare = 1f
    onTextFade = 1f
    measureShare = 1f
    filmStaysLight = false
    return this
  }

  /**
   * Una misura: la luminanza media [luminance] e la sua deviazione standard [deviation] (0..1), la trama [texture], il
   * colore medio [color]. Le due parti dello sfondo le ricava [glassAdaptiveDarkLevel] con lo scarto [spread] del
   * profilo. Il lato ([darkness]) non lo tocca. Restituisce sé stesso.
   */
  fun measure(
    luminance: Float,
    deviation: Float,
    texture: Float,
    color: Color,
    spread: Float = GlassLiquidAdaptives.Shipped.darkLevelSpread,
  ): GlassAdaptiveMaterial {
    measured = luminance.isFinite()
    this.luminance = luminance
    darkLevel = glassAdaptiveDarkLevel(luminance, deviation, spread)
    lightLevel = glassAdaptiveLightLevel(luminance, deviation, spread)
    this.texture = if (texture.isFinite()) clampGlassUnit(texture) else 0f
    this.color = color
    onTextFade = 1f
    measureShare = 1f
    return this
  }
}

/**
 * La luma della parte **scura** dello sfondo: [spread] deviazioni standard sotto la media, mai sotto zero. Su un fondo
 * uniforme è la media; su metà nero e metà bianco è zero, cioè il pavimento del velo chiaro guarda il nero, che è dove
 * il corpo chiaro si legge peggio. Non finito se la media non lo è.
 */
internal fun glassAdaptiveDarkLevel(luminance: Float, deviation: Float, spread: Float): Float {
  if (!luminance.isFinite()) return Float.NaN
  val dev = if (deviation.isFinite()) max(deviation, 0f) else 0f
  return clampGlassUnit(luminance - max(spread, 0f) * dev)
}

/** La luma della parte **chiara** dello sfondo: [spread] deviazioni standard sopra la media. Vedi [glassAdaptiveDarkLevel]. */
internal fun glassAdaptiveLightLevel(luminance: Float, deviation: Float, spread: Float): Float {
  if (!luminance.isFinite()) return Float.NaN
  val dev = if (deviation.isFinite()) max(deviation, 0f) else 0f
  return clampGlassUnit(luminance + max(spread, 0f) * dev)
}

/**
 * La **quota di nero** sotto un vetro, 0..1, dalla luminanza media [luminance] e dalla sua varianza [variance] della
 * miniatura: ciò che fa scurire i grandi (R4 A6: il velo segue la quota di nero).
 *
 * La media da sola non la dà: metà nero e metà bianco e un grigio uniforme hanno la stessa media, e il grigio non deve
 * scurire niente (sarebbe il testo sopra un pannello chiaro letto su un corpo grigio: F2-e). Due stime, e vale la più
 * alta:
 *  - **due parti**: se lo sfondo è nero per una quota `q` e chiaro (a qualunque livello) per il resto, allora
 *    `varianza / (varianza + media²) = q` esattamente. Un fondo uniforme ha varianza zero e dà zero;
 *  - **tutto scuro**: un fondo scuro uniforme (la pagina scura, una foto notturna) non ha due parti, ma è nero quanto
 *    basta: da [GlassAdaptiveUniformDarkFrom] di media in giù la quota sale fino a uno a [GlassAdaptiveUniformDarkTo].
 *
 * Il testo nero su una pagina bianca (media 0,85, deviazione 0,03–0,06 sulla miniatura 16×16) dà meno dell'1%.
 */
internal fun glassBlackShare(luminance: Float, variance: Float): Float {
  if (!luminance.isFinite()) return 0f
  val m = clampGlassUnit(luminance)
  val v = if (variance.isFinite()) max(variance, 0f) else 0f
  val parts = if (v + m * m > 1e-6f) v / (v + m * m) else 0f
  val uniform = clampGlassUnit(
    (GlassAdaptiveUniformDarkFrom - m) / (GlassAdaptiveUniformDarkFrom - GlassAdaptiveUniformDarkTo),
  )
  return clampGlassUnit(max(parts, uniform))
}

/**
 * L'alfa che il velo [veil] deve avere perché il corpo, sopra uno sfondo di luma [darkLevel], non scenda sotto la luma
 * [floor]: `(floor − sfondo) / (velo − sfondo)`, nelle luma sRGB pesate come nello shader. Zero se non serve (sfondo già
 * sopra il pavimento, o un velo che non ci arriva). Il corpo è `velo · a + sfondo · (1 − a)` prima dell'ispessimento
 * per pixel (`veilAdapt`), che può solo aggiungere: il pavimento resta un pavimento.
 */
internal fun glassVeilFloorAlpha(veil: Color, darkLevel: Float, floor: Float): Float {
  if (!darkLevel.isFinite() || !(floor > 0f)) return 0f
  val v = 0.2126f * veil.red + 0.7152f * veil.green + 0.0722f * veil.blue
  val b = clampGlassUnit(darkLevel)
  if (!(v > floor) || !(b < floor)) return 0f
  return clampGlassUnit((floor - b) / (v - b))
}

/**
 * Lo specchio di [glassVeilFloorAlpha] sul lato scuro (F2.3): l'alfa che il velo [veil] deve avere perché il corpo,
 * sopra uno sfondo di luma [lightLevel], non salga sopra la luma [ceiling]: `(sfondo − soffitto) / (sfondo − velo)`.
 * Zero se non serve (sfondo già sotto il soffitto, o un velo che non ci scende).
 *
 * È ciò che tiene leggibile il testo chiaro di un pannello del tema scuro sopra una pagina bianca: i grandi non girano
 * (R4 A6), e senza soffitto il loro corpo sul bianco sta a 154 di luma, col testo chiaro a 2,5:1.
 */
internal fun glassVeilCeilingAlpha(veil: Color, lightLevel: Float, ceiling: Float): Float {
  if (!lightLevel.isFinite() || !(ceiling < 1f)) return 0f
  val v = 0.2126f * veil.red + 0.7152f * veil.green + 0.0722f * veil.blue
  val b = clampGlassUnit(lightLevel)
  if (!(v < ceiling) || !(b > ceiling)) return 0f
  return clampGlassUnit((b - ceiling) / (b - v))
}

/**
 * M3c · Quanta parte del soffitto del lato scuro ([glassVeilCeilingAlpha], [glassFilmCeilingAlpha]) prende una ricetta:
 * tutto per chi scurisce in continuo ([continuous], un grande); per un piccolo che non gira ([GlassAdaptiveMaterial.holdsSide])
 * la parte di adesso ([GlassAdaptiveMaterial.holdShare]); niente senza misura o per chi gira. Pura.
 */
internal fun glassCeilingShare(sensed: GlassAdaptiveMaterial?, continuous: Boolean): Float = when {
  sensed == null -> 0f
  continuous -> 1f
  sensed.holdsSide -> if (sensed.holdShare.isFinite()) clampGlassUnit(sensed.holdShare) else 1f
  else -> 0f
}

/**
 * M3c · L'alfa che una ricetta mette fra la sua [alpha] e quella del soffitto [ceiling], per la parte [share]: il soffitto
 * esatto (al bit) a uno, nessun cambio a zero. Pura.
 */
internal fun glassCeilingAlpha(alpha: Float, ceiling: Float, share: Float): Float =
  if (share >= 1f) ceiling else alpha + (ceiling - alpha) * clampGlassUnit(share)

/**
 * F6C.20 · Il soffitto del lato scuro per una **pellicola fissa** [film] (quella di un menu, che porta dentro la sua quota
 * di scrim e si legge `Fixed`): l'alfa di [glassVeilCeilingAlpha], e uno (la pellicola piena, il corpo più profondo che
 * può dare) se la pellicola stessa sta sopra il soffitto. Zero se lo sfondo è già sotto il soffitto, o senza misura.
 */
internal fun glassFilmCeilingAlpha(film: Color, lightLevel: Float, ceiling: Float): Float {
  if (!lightLevel.isFinite() || !(ceiling < 1f)) return 0f
  val v = 0.2126f * film.red + 0.7152f * film.green + 0.0722f * film.blue
  val b = clampGlassUnit(lightLevel)
  if (!(b > ceiling)) return 0f
  return if (v < ceiling) clampGlassUnit((b - ceiling) / (b - v)) else 1f
}

/**
 * Quanto il velo scuro dei piccoli è passato a quello dei grandi, 0..1, con la parte chiara dello sfondo a luma
 * [lightLevel] (un passo morbido fra [GlassLiquidAdaptive.darkDeepenFrom] e [GlassLiquidAdaptive.darkDeepenTo]).
 */
internal fun glassAdaptiveDeepen(lightLevel: Float, adaptive: GlassLiquidAdaptive): Float {
  if (!lightLevel.isFinite() || !(adaptive.darkDeepenTo > adaptive.darkDeepenFrom)) return 0f
  val t = clampGlassUnit((lightLevel - adaptive.darkDeepenFrom) / (adaptive.darkDeepenTo - adaptive.darkDeepenFrom))
  return t * t * (3f - 2f * t)
}

/**
 * Il colore dell'ombra sopra uno sfondo di colore medio [backdrop]: [base] (il nero del profilo) che va verso una tinta
 * profonda dello stesso colore (portato a [GlassAdaptiveShadowShade] sul canale più forte) per la saturazione dello
 * sfondo per [hue]. Un'ombra nera su un colore saturo lo ingrigisce; questa lo scurisce restando sua (R3 cap. 6: «ombre
 * colorate dal colore medio»). Su uno sfondo **neutro** (bianco, grigio, nero) restituisce [base] al bit.
 */
internal fun glassAdaptiveShadowColor(base: Color, backdrop: Color, hue: Float): Color {
  if (!(hue > 0f) || !backdrop.isSpecified) return base
  val r = backdrop.red
  val g = backdrop.green
  val b = backdrop.blue
  val hi = max(r, max(g, b))
  val chroma = hi - min(r, min(g, b))
  if (!(chroma > 0f) || !(hi > 0f)) return base
  val k = GlassAdaptiveShadowShade / hi
  val shade = Color(red = r * k, green = g * k, blue = b * k, alpha = base.alpha)
  return lerpSrgb(base, shade, clampGlassUnit(chroma * hue))
}

/**
 * Di quanto si moltiplicano le alfa dell'ombra sopra uno sfondo di trama [texture] (0 = piatto, 1 = testo o foto):
 * in linea da uno a [onText], ma mai oltre il tetto [GlassLiquidShadowOnTextCap] sulla somma delle due alfa, che senza
 * rinforzo è [restTotal] (e un'ombra già oltre il tetto non scende). Uno al bit sopra uno sfondo piatto.
 */
internal fun glassShadowOnText(texture: Float, onText: Float, restTotal: Float): Float {
  if (!(texture > 0f) || !(onText > 1f)) return 1f
  val wanted = 1f + (onText - 1f) * clampGlassUnit(texture)
  if (!(restTotal > 0f)) return wanted
  return min(wanted, max(1f, GlassLiquidShadowOnTextCap / restTotal))
}

/**
 * Quanto scurisce la variante limpida, in frazione di [GlassLiquidClearDim], sopra uno sfondo di luminanza media
 * [luminance]: uno di serie (il 35% sempre: HIG); con [follow] a uno, pieno sopra uno sfondo chiaro e niente sopra
 * uno già scuro («su contenuto già scuro non serve»: R1 M2), con un passo morbido fra luma 0,15 e 0,6.
 */
internal fun glassClearDimScale(luminance: Float, follow: Float): Float {
  if (!(follow > 0f) || !luminance.isFinite()) return 1f
  val t = clampGlassUnit((luminance - GlassClearDimDarkBelow) / (GlassClearDimBrightAbove - GlassClearDimDarkBelow))
  val bright = t * t * (3f - 2f * t)
  return 1f - clampGlassUnit(follow) * (1f - bright)
}

/** Sotto questa luminanza media lo scurimento di `Clear` che segue lo sfondo è nullo. Vedi [glassClearDimScale]. */
internal const val GlassClearDimDarkBelow: Float = 0.15f

/** Sopra questa è pieno. Vedi [glassClearDimScale]. */
internal const val GlassClearDimBrightAbove: Float = 0.6f

/**
 * Quota dell'estremo «Trasparente» del cursore dell'utente (F8.134), 0..1: **zero al bit** da
 * [FluidGlassPreference.Default] (0,5) in su e per ogni valore non finito ([FluidGlassPreference.effective]), uno a
 * [FluidGlassPreference.Transparent] (0), in linea nel mezzo.
 */
internal fun glassPreferenceClearShare(preference: Float): Float {
  val p = FluidGlassPreference.effective(preference)
  if (p == FluidGlassPreference.Default) return 0f
  return clampGlassUnit(1f - p / FluidGlassPreference.Default)
}

/**
 * Peso di taglia per il velo e i ritocchi dell'estremo trasparente (F8.134): zero fino a
 * [GlassLiquidPreferenceSmallEndDp] (64 dp: tasti, capsule, barre), uno da [GlassLiquidPreferenceLargeStartDp] (96 dp:
 * card, menu, fogli) o quando chi chiama dichiara esplicitamente un pannello grande (`largeVeil >= 1f`, es. fogli e
 * avvisi dipinti), in mezzo passo morbido (smoothstep).
 */
internal fun glassPreferenceLargeGain(shortDp: Float, largeVeil: Float = Float.NaN): Float {
  if (largeVeil.isFinite() && largeVeil >= 1f) return 1f
  if (shortDp == Float.POSITIVE_INFINITY) return 1f
  if (!shortDp.isFinite()) return 0f
  val t = clampGlassUnit(
    (shortDp - GlassLiquidPreferenceSmallEndDp) / (GlassLiquidPreferenceLargeStartDp - GlassLiquidPreferenceSmallEndDp),
  )
  return t * t * (3f - 2f * t)
}

/**
 * Il raggio di sfocatura col cursore dell'utente a [preference], come multiplo di quello del profilo: **uno al bit** di
 * serie, cioè a [FluidGlassPreference.Default], e per ogni valore che si legge di serie (oltre, o non finito: F10.8c,
 * [FluidGlassPreference.effective]; la metà colorata di prima non c'è più).
 *
 * **La metà trasparente dipende dalla taglia e dalla trama dello sfondo** (F10.8b, F8.134, F8.134b):
 * - un pezzo **piccolo** (lato corto fino a 64 dp: tasti, capsule, barre) va **a zero** su sfondi puliti o foto morbide
 *   ([texture] = 0), e sale in modo continuo fino a [GlassLiquidPreference.textBlurClear] quando sotto scorre testo
 *   fitto o trama ad alto contrasto ([texture] → 1);
 * - un pezzo **grande** (da 320 dp) segue [GlassLiquidPreference.frostClear] (0,82 di serie: resta sfocato per la
 *   leggibilità del testo, ma più arioso e cristallino);
 * - in mezzo, la mescola dei due con il guadagno della taglia ([glassSizeGain]).
 *
 * Di serie [shortDp] è infinito, cioè il multiplo più grande a ogni cursore e trama: lo usa chi ne vuole un tetto (il
 * margine della cattura di Fluid-physics). Non passa mai uno: il cursore non sfoca oltre il vetro di serie.
 */
internal fun glassPreferenceFrost(
  preference: Float,
  profile: GlassLiquidPreference,
  shortDp: Float = Float.POSITIVE_INFINITY,
  texture: Float = 0f,
): Float {
  val p = FluidGlassPreference.effective(preference)
  if (p == FluidGlassPreference.Default) return 1f
  val t = p / FluidGlassPreference.Default
  val large = max(profile.frostClear, 0f).pow(1f - t)
  val textFloor = clampGlassUnit(profile.textBlurClear)
  if (shortDp == Float.POSITIVE_INFINITY) {
    val smallCeil = t + (1f - t) * textFloor
    return max(large, smallCeil)
  }
  val size = glassSizeGain(shortDp)
  val tex = if (texture.isFinite()) clampGlassUnit(texture) else 0f
  val smallAtZero = textFloor * tex
  val small = smallAtZero + (1f - smallAtZero) * t
  return small + (large - small) * size
}

/**
 * L'alfa del velo col cursore dell'utente a [preference], come multiplo di quella del profilo: **uno al bit** di serie
 * (e per ogni valore che si legge di serie, [FluidGlassPreference.effective]), in linea verso il bersaglio dell'estremo
 * trasparente per lato ([darkSide]), peso di taglia/scurimento ([largeWeight]: 0 = piccolo, 1 = grande o piccolo scuro
 * spinto verso il velo dei grandi da `darkDeepen`) e trama dello sfondo ([texture]: sui piccoli, pesato da
 * `1 - sizeLargeWeight`, rinforza dinamicamente il velo sopra testo/trama fino a `textVeilClear` / `darkTextVeilClear`).
 */
internal fun glassPreferenceVeil(
  preference: Float,
  profile: GlassLiquidPreference,
  darkSide: Boolean = false,
  largeWeight: Float = 0f,
  texture: Float = 0f,
  sizeLargeWeight: Float = largeWeight,
): Float {
  val c = glassPreferenceClearShare(preference)
  if (c == 0f) return 1f
  val tex = if (texture.isFinite()) clampGlassUnit(texture) else 0f
  val smallBase = clampGlassUnit(if (darkSide) profile.darkVeilClear else profile.veilClear)
  val smallText = clampGlassUnit(if (darkSide) profile.darkTextVeilClear else profile.textVeilClear)
  val small = mixFloat(smallBase, max(smallBase, smallText), tex)
  val large = clampGlassUnit(if (darkSide) profile.darkLargeVeilClear else profile.largeVeilClear)
  val baseTarget = mixFloat(small, large, clampGlassUnit(largeWeight))
  // Sui piccoli (sizeLargeWeight < 1), se `deepen` spinge `largeWeight` a 1 sullo scuro ma `smallText` supera
  // `darkLargeVeilClear`, il rinforzo dinamico su testo resta pieno sui piccoli e sfuma sui grandi.
  val sizeSmall = 1f - clampGlassUnit(sizeLargeWeight)
  val textFloor = mixFloat(baseTarget, max(baseTarget, small), tex * sizeSmall)
  val target = max(baseTarget, textFloor)
  return 1f + (target - 1f) * c
}

/**
 * Quota (0..1) di oscuramento cromatico del velo sui controlli piccoli del **lato scuro** all'estremo trasparente
 * sopra testo/trama (F8.134b): **zero al bit** di serie, sul lato chiaro, sui grandi (`sizeLargeWeight >= 1`), su
 * sfondi puliti/morbidi (`texture <= 0`) o se [GlassLiquidPreference.darkTextShadeClear] è zero.
 */
internal fun glassPreferenceDarkTextShade(
  preference: Float,
  profile: GlassLiquidPreference,
  darkSide: Boolean,
  sizeLargeWeight: Float,
  texture: Float,
): Float {
  if (!darkSide) return 0f
  val c = glassPreferenceClearShare(preference)
  if (c == 0f) return 0f
  if (!(profile.darkTextShadeClear > 0f)) return 0f
  val tex = if (texture.isFinite()) clampGlassUnit(texture) else 0f
  if (!(tex > 0f)) return 0f
  return c * tex * (1f - clampGlassUnit(sizeLargeWeight))
}

/**
 * Quanto resta dell'ispessimento del velo (`veilAdapt`) col cursore a [preference], come multiplo di quello del profilo:
 * uno al bit di serie, in linea verso [GlassLiquidPreference.veilAdaptClear] sui piccoli e sempre uno sui grandi
 * ([largeWeight] = 1).
 */
internal fun glassPreferenceVeilAdapt(
  preference: Float,
  profile: GlassLiquidPreference,
  largeWeight: Float = 0f,
): Float {
  val c = glassPreferenceClearShare(preference)
  if (c == 0f) return 1f
  val target = mixFloat(clampGlassUnit(profile.veilAdaptClear), 1f, clampGlassUnit(largeWeight))
  return 1f + (target - 1f) * c
}

/**
 * Quota aggiuntiva di nitido (`mix`) sulle superfici grandi all'estremo trasparente: zero al bit di serie e sui piccoli.
 */
internal fun glassPreferenceMix(
  preference: Float,
  profile: GlassLiquidPreference,
  shortDp: Float,
): Float {
  val c = glassPreferenceClearShare(preference)
  if (c == 0f) return 0f
  val mixClear = clampGlassUnit(profile.mixClear)
  if (mixClear == 0f) return 0f
  return mixClear * c * glassSizeGain(shortDp)
}

/**
 * Multiplo dello spostamento della lente (`refraction`) col cursore a [preference]: uno al bit di serie e sui grandi,
 * verso [GlassLiquidPreference.bendClear] sui controlli piccoli all'estremo trasparente.
 */
internal fun glassPreferenceBend(
  preference: Float,
  profile: GlassLiquidPreference,
  shortDp: Float,
): Float {
  val c = glassPreferenceClearShare(preference)
  if (c == 0f) return 1f
  val target = max(profile.bendClear, 0f)
  if (target == 1f) return 1f
  return 1f + (target - 1f) * c * (1f - glassSizeGain(shortDp))
}

/** Multiplo dell'alfa del filo del bordo col cursore a [preference]: uno al bit di serie. */
internal fun glassPreferenceRim(
  preference: Float,
  profile: GlassLiquidPreference,
  darkSide: Boolean,
): Float {
  val c = glassPreferenceClearShare(preference)
  if (c == 0f) return 1f
  val target = max(if (darkSide) profile.darkRimClear else profile.rimClear, 0f)
  return 1f + (target - 1f) * c
}

/** Multiplo della sfumatura interna del filo (`rimFeather`) col cursore a [preference]: uno al bit di serie. */
internal fun glassPreferenceRimFeather(
  preference: Float,
  profile: GlassLiquidPreference,
): Float {
  val c = glassPreferenceClearShare(preference)
  if (c == 0f) return 1f
  val target = clampGlassUnit(profile.rimFeatherClear)
  return 1f + (target - 1f) * c
}

/**
 * Multiplo della forza del riflesso speculare (`reflexStrength`) col cursore a [preference]: uno al bit di serie; il
 * rinforzo all'estremo trasparente è pesato da [tinyWeight] (0 sotto 20 dp, 1 da 44 dp) per non cerchiare i pallini.
 */
internal fun glassPreferenceReflex(
  preference: Float,
  profile: GlassLiquidPreference,
  tinyWeight: Float = 1f,
): Float {
  val c = glassPreferenceClearShare(preference)
  if (c == 0f) return 1f
  val target = max(profile.reflexClear, 0f)
  return 1f + (target - 1f) * c * clampGlassUnit(tinyWeight)
}

/** Multiplo dell'alone del riflesso (`reflexHalo`) col cursore a [preference]: uno al bit di serie e sui grandi. */
internal fun glassPreferenceReflexHalo(
  preference: Float,
  profile: GlassLiquidPreference,
  largeWeight: Float = 0f,
): Float {
  val c = glassPreferenceClearShare(preference)
  if (c == 0f) return 1f
  val target = clampGlassUnit(profile.reflexHaloClear)
  return 1f + (target - 1f) * c * (1f - clampGlassUnit(largeWeight))
}

/**
 * La ricetta del materiale `Liquid`.
 *
 * ### Il lato, la sonda, il cursore (F2.2)
 * - [adaptive] porta il **lato continuo** (`darkness`: fra 0 e 1 la ricetta è la mescola, campo per campo, della
 *   ricetta del lato chiaro e di quella del lato scuro, con [lerpGlassRecipe]; agli estremi è quella del lato, al bit)
 *   e, se la sonda ha misurato, ciò che lo sfondo chiede: il pavimento del velo chiaro, il velo scuro dei piccoli che
 *   passa a quello dei grandi, l'ombra più forte sul testo e col colore dello sfondo, lo scurimento di `Clear`. Vedi
 *   [GlassLiquidAdaptive]. La variante limpida non ha comportamento adattivo (R1 M2), salvo il suo scurimento;
 * - [preference] è il **cursore dell'utente** (`LocalFluidGlassPreference`): a metà non tocca niente, verso zero toglie
 *   diffusione, verso uno ne aggiunge e ispessisce il velo ([GlassLiquidPreference]). Non tocca la risoluzione della
 *   cattura, che l'innesto fissa in composizione dal ruolo (vedi `captureScale`);
 * - un vetro **tinto** (`tint`) prende, se il profilo lo chiede, l'ombra del suo colore e il filo chiaro di iOS 26
 *   ([GlassLiquidAdaptive.tintHalo], [GlassLiquidAdaptive.tintRim]: di serie accesi, scelta di Alessio del 2026-11-12).
 *
 * ### Cosa decide chi
 * - il **profilo** decide l'aspetto: velo, bordo, ombra, smerigliatura, lente, e di quanto crescono i grandi;
 * - la **taglia** ([widthDp] x [heightDp]) decide lo spessore: la banda della lente è una frazione del lato
 *   corto, la cupola sparisce sui grandi, e la regola della taglia dell'engine (`glassSizeGain`, per
 *   `sizeResponse` dell'ottica) fa crescere **smerigliatura e ombra**. **Il filo no**: `rimWidthDp` e
 *   `reflexDepthDp` sono gli stessi su un tasto e su un pannello (R4 A1; piano, tabella dei bersagli);
 * - il **lato** ([darkSide]) sceglie bordo, velo e ombra del profilo. In F1A viene dal tema; in F2 dalla sonda.
 *   Sul lato scuro anche il velo dipende dalla taglia: dai piccoli ai grandi passa da [GlassLiquidProfile.darkVeil]
 *   a [GlassLiquidProfile.darkLargeVeil] (vedi [GlassLiquidDarkLargeStartDp]), perché il testo secondario si legga
 *   su fogli, card e pannelli;
 * - i **piccolissimi** (lato corto sotto [GlassLiquidTinyBelowDp]) hanno l'ombra in scala col lato e un
 *   riflesso più tenue e meno profondo; il filo no;
 * - una lastra **annidata** ([nested]: sta dentro un'altra lastra di vetro e ne campiona il materiale) ha il velo
 *   e l'ombra del profilo moltiplicati per [GlassLiquidProfile.nesting] del suo lato: il materiale che campiona
 *   ha già un velo, e posarne un secondo pieno fa una toppa (S1-ter, difetto 4). Filo, riflesso, lente,
 *   smerigliatura, pellicola e tinta restano quelli di una lastra sulla pagina;
 * - l'**ottica** ([optics]) è quella di oggi, e in `Liquid` ogni suo campo è un attenuatore: dal valore più
 *   basso che ha in un ruolo di serie in su il materiale è quello del profilo, sotto ne resta la frazione
 *   (vedi [GlassLiquidFullBlurScale]). Così i ruoli di serie sono un vetro solo, e un'ottica scritta a mano
 *   che chiede zero ottiene zero. **Una eccezione**: `blurScale` oltre quello di serie del ruolo fa crescere la
 *   smerigliatura in proporzione, fino a [GlassLiquidFrostRequestMax] (vedi [glassOpticsFrost]): chi chiede
 *   più smerigliatura la ottiene. Tradotti: `blurScale` → sfocatura; `refractionHeight` → banda;
 *   `refractionAmount` → spostamento; `highlightAlpha` → forza di filo e riflesso; `shadowAlpha` → forza
 *   dell'ombra (zero = nessuna: `Bar`, `Content`). Fanno eccezione, perché non sono attenuatori: `vibrancy` →
 *   saturazione **in proporzione** (1 resta «spenta», 1,6 dà quella del profilo, di più dà di più), e
 *   `dispersion`, `pressedDepthBoost`, `edgeFloor`, `backdropResolution` (mai sotto
 *   [GlassLiquidMinCaptureScale]), `sizeResponse` come oggi. **Non si leggono**:
 *   `depthEffect` (la cupola dipende dalla taglia), `highlightWidth` e `highlightAngle` (il filo è del
 *   profilo), `innerShadow…`, `shadowRadius`;
 * - il **ruolo** ([role]) oggi sceglie soltanto l'ottica di serie, quando [optics] non è data: nessuna misura
 *   di R4 o R5 distingue il materiale per ruolo.
 *
 * ### `intensity`, `opticalDepth`, qualità, pressione (piano 3.3)
 * - [intensity] (0 = il vetro non c'è, 1 = pieno): è `materialize`, che nello shader scala lente, velo, tinta,
 *   ombreggiatura e luce; qui scala la saturazione, la mescola `w` (da nitido a smerigliato) e l'alfa
 *   dell'ombra. **Il raggio non cambia**, quindi il margine della cattura resta fermo. A zero: `w` = 1,
 *   saturazione 1, `materialize` 0, nessuna ombra, cioè lo sfondo com'è;
 * - [opticalDepth]: lo spostamento della lente; bordo e ombra attraverso `edgeFloor` (`glassEdgeDepth`, come
 *   oggi). Non velo né smerigliatura. La banda della lente resta: a profondità zero la lente è piatta perché
 *   lo spostamento è zero, e il margine della cattura non si muove;
 * - [quality] (`FluidGlassQuality`, 0..1): spostamento della lente, forza di filo e riflesso, raggio di
 *   sfocatura fra [FluidGlassBlurFloor] e 1, frangia spenta fino a 0,75. Mai il velo, e dalla 4.0 (M4) mai l'ombra:
 *   resta quella del vetro fermo mentre la pagina corre o cambia. La risoluzione della cattura la scala chi monta la
 *   catena (`backdropScaleFactor`), come oggi;
 * - [pressed]: approfondisce lo spostamento di `pressedDepthBoost`, come oggi.
 *
 * ### Velo, pellicola, tinta
 * Di serie il velo è quello del profilo. [film] specificato (la pellicola di una tinta che si legge
 * `GlassTintMode.Fixed`: scritta a mano, di serie con un colore cambiato, o resa densa dal contrasto di sistema;
 * vedi `glassTintLiquidMode`) **prende il posto del velo**: è il colore dipinto com'è, cioè il
 * comportamento di oggi, e sommarlo al velo darebbe un vetro opaco. [tint] specificato è la tinta di Apple
 * (`Colored`): sta sopra il velo e la sua luminosità segue lo sfondo.
 *
 * @param optics l'ottica chiesta, già passata da `sanitized()`.
 * @param nested vero per una lastra dentro un'altra lastra di vetro. Non lo decide chi chiama a mano: lo dice il
 *   nodo del vetro, che sa su quale pannello sta (`GlassLiquidSurface.nested`). Falso = una lastra sulla pagina.
 * @param largeVeil quanto la lastra ha del velo dei grandi, 0..1, se lo decide chi chiama; non finito (di serie) =
 *   dalla taglia ([glassLiquidLargeVeilGain]). Lo passa solo una superficie che viaggia (F1B.2,
 *   `PhysicsLargeVeil`): fra un tasto e un pannello il lato corto attraversa la fascia dei due veli in due o tre
 *   fotogrammi, e il velo che lo seguiva cambiava di colpo.
 * @param adaptive ciò che lo sfondo chiede al materiale (F2.2): il lato continuo e, se c'è, la misura della sonda. Null
 *   (di serie) = il lato [darkSide] e nessuna misura, cioè la ricetta di prima, al bit.
 * @param preference il cursore dell'utente, 0..1; di serie a metà ([FluidGlassPreference.Default]), dove non tocca niente.
 * @param out il contenitore da riscrivere; di serie uno nuovo.
 * @param scratch un secondo contenitore per la ricetta dell'altro lato, quando il lato è a metà strada; se manca e
 *   serve, se ne alloca uno. Chi chiama a ogni fotogramma ne tiene uno.
 * @param firstReading R6-C3d: un terzo contenitore, per la ricetta **senza misura** mentre una misura entra
 *   ([GlassAdaptiveMaterial.measureShare] sotto uno, ~300 ms dopo una prima lettura tardiva); se manca e serve, se ne
 *   alloca uno. Chi chiama a ogni fotogramma ne tiene uno.
 */
internal fun glassRecipe(
  role: GlassRole,
  widthDp: Float,
  heightDp: Float,
  darkSide: Boolean,
  variant: GlassLiquidVariant = GlassLiquidVariant.Regular,
  optics: GlassOptics = GlassDefaults.optics(role),
  intensity: Float = 1f,
  opticalDepth: Float = 1f,
  quality: Float = 1f,
  pressed: Float = 0f,
  film: Color = Color.Unspecified,
  tint: Color = Color.Unspecified,
  nested: Boolean = false,
  profile: GlassLiquidProfile = GlassLiquidProfile.Default,
  largeVeil: Float = Float.NaN,
  adaptive: GlassAdaptiveMaterial? = null,
  preference: Float = FluidGlassPreference.Default,
  out: GlassRecipe = GlassRecipe(),
  scratch: GlassRecipe? = null,
  accessibility: GlassMaterialAccessibility = GlassMaterialAccessibility.Default,
  filmCeiling: Float = Float.NaN,
  firstReading: GlassRecipe? = null,
): GlassRecipe {
  val darkness = adaptive?.darkness ?: Float.NaN
  val side = if (darkness.isFinite()) clampGlassUnit(darkness) else if (darkSide) 1f else 0f
  val live = adaptive?.takeIf { it.measured }
  // R6-C3d: una misura che entra (la prima lettura arrivata tardi, col vetro già visto senza misura) è la ricetta senza
  // misura dello stesso lato che cede a quella misurata per [GlassAdaptiveMaterial.measureShare], campo per campo: a uno è
  // la ricetta misurata al bit, a zero quella senza misura al bit. Prima la misura entrava in un fotogramma.
  val share = live?.measureShare ?: 1f
  if (live == null || !(share < 1f)) {
    return glassRecipeLive(
      side, role, widthDp, heightDp, variant, optics, intensity, opticalDepth, quality, pressed, film, tint, nested,
      profile, largeVeil, live, preference, out, scratch, accessibility, filmCeiling,
    )
  }
  glassRecipeLive(
    side, role, widthDp, heightDp, variant, optics, intensity, opticalDepth, quality, pressed, film, tint, nested,
    profile, largeVeil, live, preference, out, scratch, accessibility, filmCeiling,
  )
  val before = glassRecipeLive(
    side, role, widthDp, heightDp, variant, optics, intensity, opticalDepth, quality, pressed, film, tint, nested,
    profile, largeVeil, null, preference, firstReading ?: GlassRecipe(), scratch, accessibility, filmCeiling,
  )
  return lerpGlassRecipe(before, out, share, out)
}

/** La ricetta di [glassRecipe] per il lato continuo [side] e la misura [live] (o nessuna): un lato, o la mescola dei due. */
private fun glassRecipeLive(
  side: Float,
  role: GlassRole,
  widthDp: Float,
  heightDp: Float,
  variant: GlassLiquidVariant,
  optics: GlassOptics,
  intensity: Float,
  opticalDepth: Float,
  quality: Float,
  pressed: Float,
  film: Color,
  tint: Color,
  nested: Boolean,
  profile: GlassLiquidProfile,
  largeVeil: Float,
  live: GlassAdaptiveMaterial?,
  preference: Float,
  out: GlassRecipe,
  scratch: GlassRecipe?,
  accessibility: GlassMaterialAccessibility,
  filmCeiling: Float,
): GlassRecipe {
  if (side <= 0f || side >= 1f) {
    return glassRecipeSide(
      role, widthDp, heightDp, side >= 1f, variant, optics, intensity, opticalDepth, quality, pressed, film, tint,
      nested, profile, largeVeil, live, preference, out, accessibility, filmCeiling,
    )
  }
  glassRecipeSide(
    role, widthDp, heightDp, false, variant, optics, intensity, opticalDepth, quality, pressed, film, tint,
    nested, profile, largeVeil, live, preference, out, accessibility, filmCeiling,
  )
  val dark = glassRecipeSide(
    role, widthDp, heightDp, true, variant, optics, intensity, opticalDepth, quality, pressed, film, tint,
    nested, profile, largeVeil, live, preference, scratch ?: GlassRecipe(), accessibility, filmCeiling,
  )
  return lerpGlassRecipe(out, dark, side, out)
}

/**
 * La ricetta di **un lato**: tutto ciò che [glassRecipe] dice, con il lato deciso. [live] è la misura della sonda, o
 * null se non c'è (allora i soli ingressi che contano sono quelli di prima di F2.2, più il cursore).
 */
private fun glassRecipeSide(
  role: GlassRole,
  widthDp: Float,
  heightDp: Float,
  darkSide: Boolean,
  variant: GlassLiquidVariant,
  optics: GlassOptics,
  intensity: Float,
  opticalDepth: Float,
  quality: Float,
  pressed: Float,
  film: Color,
  tint: Color,
  nested: Boolean,
  profile: GlassLiquidProfile,
  largeVeil: Float,
  live: GlassAdaptiveMaterial?,
  preference: Float,
  out: GlassRecipe,
  accessibility: GlassMaterialAccessibility,
  filmCeiling: Float = Float.NaN,
): GlassRecipe {
  val amount = clampGlassUnit(intensity)
  val q = clampGlassUnit(quality)
  val press = clampGlassUnit(pressed)
  val short = finiteSide(min(widthDp, heightDp))
  val gain = glassSizeGain(short) * clampGlassUnit(optics.sizeResponse)
  val clear = variant.isClear
  // Ciò che la sonda chiede al corpo, all'ombra e al velo: niente per la variante limpida, che non ha comportamento
  // adattivo (R1 M2) salvo il suo scurimento.
  val adapt = profile.adaptive
  val sensed = if (clear) null else live
  // R40 · E1: ciò che l'app ha scelto per il limpido (scurimento, lente, e la luce che prende il posto dello scurimento)
  // cede al limpido di serie quando il sistema chiede leggibilità. Per ogni altro vetro i tre numeri sono quelli di serie.
  val yields = if (variant.ownsLens) glassClearYield(accessibility) else 0f
  val bare = variant.bareShare * (1f - yields)

  // ---- La catena ---------------------------------------------------------------------------------------------
  val frost = profile.frost
  val pref = profile.preference
  val sensedTexture = sensed?.texture ?: 0f
  // La smerigliatura del ruolo, prima della regola della taglia: è anche quella su cui si decide la
  // risoluzione della cattura (vedi `captureScale`). Il cursore dell'utente non ci entra: la risoluzione la fissa
  // l'innesto in composizione dal ruolo, e la ricetta deve dire lo stesso numero.
  val roleBlur = frost.blur.value * glassOpticsFrost(optics.blurScale, glassLiquidRoleBlurScale(role))
  // Quanto la lastra è «grande» (0 fino a 48 dp di lato corto, 1 da 96): dalla taglia, o il peso che passa una superficie
  // che viaggia ([largeVeil], guidato nel tempo). Lo usano la smerigliatura dei `Modal` qui sotto e il velo dei grandi.
  val largeWeight = if (largeVeil.isFinite()) clampGlassUnit(largeVeil) else glassLiquidLargeVeilGain(short)
  // R39 · FY-82: un pannello `Modal` (menu, foglio, popover, notifica) smeriglia di più ([GlassLiquidProfile.modalFrost],
  // D-1 = A), a peso [largeWeight]. Non entra nella smerigliatura del ruolo: la cattura resta alla risoluzione decisa in
  // composizione, quella di prima, dalla parte sicura (una sfocatura più larga ne chiederebbe di meno).
  val modalBlur = frost.blur.value * glassLiquidRoleFrost(role, optics, profile, large = largeWeight)
  // A metà corsa il cursore vale uno, e per uno si moltiplica al bit.
  val frostScale = glassPreferenceFrost(preference, pref, short, sensedTexture)
  val fullBlur = modalBlur * (1f + profile.growth.frost * gain) * frostScale
  out.blurDp = fullBlur * (FluidGlassBlurFloor + (1f - FluidGlassBlurFloor) * q)
  val prefMix = glassPreferenceMix(preference, pref, short)
  val baseMix = if (clear) 1f else clampGlassUnit(if (prefMix == 0f) frost.mix else frost.mix + prefMix)
  out.mix = 1f - (1f - baseMix) * amount
  // `vibrancy` 1 resta «nessun filtro»; quella di serie (1,6) dà la saturazione del profilo; in mezzo, in
  // proporzione. Sale con il materiale, come oggi: una barra i cui colori si accendono un fotogramma prima di
  // avere la sfocatura si annuncia come un effetto.
  val saturation = 1f + (optics.vibrancy - 1f) * (frost.saturation - 1f) / (GlassLiquidReferenceVibrancy - 1f)
  out.saturation = 1f + (saturation - 1f) * amount

  // ---- La lente ----------------------------------------------------------------------------------------------
  val lens = profile.lens
  val band = min(min(lens.band * short, GlassLiquidLensBandMaxDp), short / 2f) *
    glassOpticsDimmer(optics.refractionHeight.value, GlassLiquidFullRefractionHeightDp)
  val rawBend = band * lens.bend *
    glassOpticsDimmer(optics.refractionAmount.value, GlassLiquidFullRefractionAmountDp) *
    clampGlassUnit(opticalDepth) * q * (1f + press * optics.pressedDepthBoost)
  val bendScale = glassPreferenceBend(preference, pref, short)
  val stockBend = if (bendScale == 1f) rawBend else rawBend * bendScale
  val chosenBend = mixEnds(variant.refraction, 1f, yields)
  val bend = if (chosenBend == 1f) stockBend else stockBend * chosenBend
  out.thicknessDp = band
  out.refractionDp = -bend
  out.dome = lens.dome * clampGlassUnit(
    (GlassLiquidDomeFadeEndDp - short) / (GlassLiquidDomeFadeEndDp - GlassLiquidDomeFadeStartDp),
  )
  // Tre campioni per pixel sono la prima cosa che se ne va: a pagina in movimento la frangia non si distingue.
  out.dispersion = if (optics.dispersion && q > 0.75f) GlassLiquidDispersion else 0f
  out.magnify = variant.magnification * (1f - yields)
  // Il margine della cattura usa il tetto della sfocatura su trama (`texture = 1f`): resta invariante al bit di serie
  // (dove `frostScale == 1f`), zero per ogni controllo standard con lente, e fermo mentre `sensed.texture` scorre
  // durante lo scorrimento (invariante 1: nessuna ricattura).
  val paddingFrost = if (frostScale == 1f) 1f else max(frostScale, glassPreferenceFrost(preference, pref, short, texture = 1f))
  val paddingBlur = if (paddingFrost == frostScale) fullBlur else modalBlur * (1f + profile.growth.frost * gain) * paddingFrost
  out.paddingDp = max(0f, paddingBlur - band)
  out.captureScale = max(
    glassResolutionScale(roleBlur) * optics.backdropResolution,
    GlassLiquidMinCaptureScale,
  ).coerceAtMost(1f)

  // ---- Velo, tinta, ombreggiatura ----------------------------------------------------------------------------
  // Dai piccoli ai grandi il velo passa da quello dei piccoli a quello dei grandi del lato (sul chiaro sono lo
  // stesso), senza scatti: un tasto largo e una card piccola restano vicini.
  val veil = profile.veil(darkSide)
  val bigVeil = profile.largeVeil(darkSide)
  var large = largeWeight
  val prefLarge = glassPreferenceLargeGain(short, largeVeil)
  // Il velo scuro dei piccoli passa a quello dei grandi sopra uno sfondo che ha una parte chiara (F2.2): sul chiaro
  // `largeVeil` è lo stesso velo dei piccoli, e qui non cambia niente.
  val deepen = if (sensed != null && darkSide) glassAdaptiveDeepen(sensed.lightLevel, adapt) else 0f
  if (sensed != null && darkSide) large = max(large, deepen)
  val veilLarge = if (sensed != null && darkSide) max(prefLarge, deepen) else prefLarge
  // Annidata: il materiale sotto ha già il suo velo; del velo di questa lastra ne resta la frazione del profilo.
  // Si moltiplica l'alfa e non il colore: il grigio resta quello del velo, scende quanto copre.
  val nesting = if (nested) profile.nesting(darkSide) else null
  val sharedVeil = lerpSrgb(veil.color, bigVeil.color, large)
  var veilColor = if (nesting == null) {
    sharedVeil
  } else {
    sharedVeil.copy(alpha = sharedVeil.alpha * clampGlassUnit(nesting.veil))
  }
  // Il cursore dell'utente: a metà corsa vale uno, e il velo non si tocca.
  val darkTextShade = glassPreferenceDarkTextShade(preference, pref, darkSide, prefLarge, sensedTexture)
  if (darkTextShade > 0f) {
    val deep = lerpSrgb(bigVeil.color.copy(alpha = 1f), Color.Black, clampGlassUnit(pref.darkTextShadeClear))
    val shaded = lerpSrgb(veilColor.copy(alpha = 1f), deep, darkTextShade)
    veilColor = shaded.copy(alpha = veilColor.alpha)
  }
  val veilScale = glassPreferenceVeil(preference, pref, darkSide, veilLarge, sensedTexture, prefLarge)
  if (veilScale != 1f) veilColor = veilColor.copy(alpha = clampGlassUnit(veilColor.alpha * veilScale))
  // Il pavimento del velo chiaro (F2.2): il corpo non scende sotto `lightFloor` sopra la parte scura dello sfondo.
  if (sensed != null && !darkSide) {
    val floor = glassVeilFloorAlpha(veilColor, sensed.darkLevel, adapt.lightFloor)
    if (floor > veilColor.alpha) veilColor = veilColor.copy(alpha = floor)
  }
  // Il soffitto del velo scuro dei grandi (F2.3): sopra la parte chiara dello sfondo il corpo non sale oltre
  // `darkCeiling`. I grandi non schiariscono e non girano: si fanno piu' profondi. I piccoli girano; quelli che non
  // possono (il loro contenuto non segue l'inchiostro: `holdsSide`) fanno come i grandi.
  // M3c: chi non gira lo prende tutto; il gruppo di un contenitore a cavallo di un confine ci va e ne torna in ~300 ms
  // ([GlassAdaptiveMaterial.holdShare]): in un fotogramma, al buio, il corpo cambiava di ~30 livelli.
  val ceilingShare = glassCeilingShare(sensed, adapt.darkensContinuously(role))
  if (sensed != null && darkSide && ceilingShare > 0f) {
    val ceiling = glassVeilCeilingAlpha(veilColor, sensed.lightLevel, adapt.darkCeiling)
    if (ceiling > veilColor.alpha) veilColor = veilColor.copy(alpha = glassCeilingAlpha(veilColor.alpha, ceiling, ceilingShare))
  }
  out.materialize = amount
  val fixedFilm = film.isSpecified
  // F6C.20: il soffitto vale anche per una pellicola fissa, che prende il posto del velo: quella di un menu porta dentro
  // la sua quota di scrim e si legge `Fixed`, e sul tema scuro sopra la carta bianca di un PDF il suo corpo stava a 132
  // («Elimina» a 1,33:1, riprese del 23 novembre 2026), mentre il velo, che il menu non usa, sarebbe salito al soffitto.
  // La pellicola si fa più densa (e piena, se non ci arriva), col suo colore. [filmCeiling] è un soffitto più basso
  // chiesto dalla tinta (il menu, l'avviso); senza soffitto nel profilo (`Off`) non c'è nemmeno quello.
  var filmColor = film
  if (fixedFilm && !clear && sensed != null && darkSide && adapt.darkCeiling < 1f && ceilingShare > 0f) {
    val ceiling = if (filmCeiling.isFinite()) min(filmCeiling, adapt.darkCeiling) else adapt.darkCeiling
    val need = if (sensed.filmStaysLight) 1f else glassFilmCeilingAlpha(film, sensed.lightLevel, ceiling)
    if (need > film.alpha) filmColor = film.copy(alpha = glassCeilingAlpha(film.alpha, need, ceilingShare))
  }
  out.veilColor = when {
    // Il limpido nudo sul lato scuro: un velo bianco appena visibile, o sul nero la goccia non c'è (R40 · E1).
    bare > 0f && darkSide && !fixedFilm -> Color.White.copy(alpha = clampGlassUnit(profile.bareClear.darkVeil * bare))
    fixedFilm || clear -> veilColor.copy(alpha = 0f)
    else -> veilColor
  }
  val baseAdapt = if (fixedFilm || clear) 0f else mixFloat(veil.adapt, bigVeil.adapt, large)
  val adaptScale = glassPreferenceVeilAdapt(preference, pref, veilLarge)
  out.veilAdapt = if (adaptScale == 1f) baseAdapt else clampGlassUnit(baseAdapt * adaptScale)
  when {
    fixedFilm -> {
      out.tintColor = filmColor
      out.tintMode = 0f
    }
    tint.isSpecified -> {
      out.tintColor = tint
      out.tintMode = 1f
    }
    else -> {
      out.tintColor = Color.Transparent
      out.tintMode = 0f
    }
  }
  out.tintFollow = GlassLiquidTintFollow
  out.bodyShade = lerpSrgb(veil.shade, bigVeil.shade, large)
  out.bodyShadeDepthDp = min(mixFloat(veil.shadeDepth.value, bigVeil.shadeDepth.value, large), short / 2f)
  out.bodyShadeLeanX = mixFloat(veil.shadeLeanX, bigVeil.shadeLeanX, large)
  out.bodyShadeLeanY = mixFloat(veil.shadeLeanY, bigVeil.shadeLeanY, large)
  val dimming = if (yields > 0f) max(variant.dimming, mixEnds(variant.dimming, GlassLiquidClearDim, yields)) else variant.dimming
  out.dim = if (clear) dimming * glassClearDimScale(live?.luminance ?: Float.NaN, adapt.clearDimFollow) else 0f
  out.grain = GlassLiquidGrain
  out.aa = GlassLiquidAa

  // ---- La luce -----------------------------------------------------------------------------------------------
  // Quanto bordo mostra la lastra: la profondità (con il suo pavimento) per la qualità, come oggi; l'intensità
  // no, perché è `materialize`, che lo shader applica a tutta la luce.
  val edgeAmount = glassEdgeDepth(optics.edgeFloor, opticalDepth) * q
  val lightAmount = edgeAmount * glassOpticsDimmer(optics.highlightAlpha, GlassLiquidFullHighlightAlpha)
  val edge = profile.edge(darkSide)
  // R40 · E1: la luce del limpido nudo, campo per campo. A peso zero è [edge], al bit.
  val lit = if (bare > 0f) profile.bareClear.edge(darkSide) else edge
  val rimColor = lerpSrgb(edge.rim, lit.rim, bare)
  val rimScale = glassPreferenceRim(preference, pref, darkSide)
  val rimFeatherScale = glassPreferenceRimFeather(preference, pref)
  val baseRimAlpha = rimColor.alpha * lightAmount
  out.rimWidthDp = mixEnds(edge.rimWidth.value, lit.rimWidth.value, bare)
  out.rimDark = rimColor.copy(alpha = if (rimScale == 1f) baseRimAlpha else clampGlassUnit(baseRimAlpha * rimScale))
  val feather = mixEnds(edge.rimFeather, lit.rimFeather, bare)
  out.rimFeather = if (rimFeatherScale == 1f) feather else clampGlassUnit(feather * rimFeatherScale)
  out.rimLift = mixEnds(edge.rimLift, lit.rimLift, bare)
  out.reflexDirX = mixEnds(edge.reflexDirX, lit.reflexDirX, bare)
  out.reflexDirY = mixEnds(edge.reflexDirY, lit.reflexDirY, bare)
  out.reflexHalfWidth = mixEnds(edge.reflexHalfWidth, lit.reflexHalfWidth, bare)
  out.reflexOppositeHalfWidth = mixEnds(edge.reflexOppositeHalfWidth, lit.reflexOppositeHalfWidth, bare)
  // Un piccolissimo tiene il filo (è assoluto) ma non l'anello chiaro: il riflesso cala in forza sotto
  // [GlassLiquidTinyBelowDp] e rientra al più per una frazione del lato (a 44 dp sono i 7 dp di serie).
  val tiny = clampGlassUnit(
    (short - GlassLiquidTinyReflexFromDp) / (GlassLiquidTinyBelowDp - GlassLiquidTinyReflexFromDp),
  )
  val baseReflex = mixEnds(edge.reflexStrength, lit.reflexStrength, bare) * lightAmount *
    (GlassLiquidTinyReflexFloor + (1f - GlassLiquidTinyReflexFloor) * tiny)
  val reflexScale = glassPreferenceReflex(preference, pref, tiny)
  out.reflexStrength = if (reflexScale == 1f) baseReflex else clampGlassUnit(baseReflex * reflexScale)
  out.reflexDepthDp = min(
    mixEnds(edge.reflexDepth.value, lit.reflexDepth.value, bare), short * GlassLiquidTinyReflexDepthFraction,
  )
  out.reflexFloor = mixEnds(edge.reflexFloor, lit.reflexFloor, bare)
  val haloScale = glassPreferenceReflexHalo(preference, pref, prefLarge)
  val halo = mixEnds(edge.reflexHalo, lit.reflexHalo, bare)
  out.reflexHalo = if (haloScale == 1f) halo else clampGlassUnit(halo * haloScale)
  out.lightColor = lerpSrgb(edge.light, lit.light, bare)
  out.glowPeak = GlassLiquidGlowPeak
  out.glowFill = GlassLiquidGlowFill
  // Il filo di un vetro tinto (`Colored`), se il profilo lo chiede: la tinta schiarita e meno satura di iOS 26 (R4 A7).
  val tinted = tint.isSpecified && !fixedFilm
  if (tinted && adapt.tintRim > 0f) {
    val lighter = lerpSrgb(tint.copy(alpha = 1f), Color.White, GlassLiquidTintRimLighten)
    out.rimDark = lerpSrgb(
      out.rimDark,
      lighter.copy(alpha = GlassLiquidTintRimAlpha * lightAmount),
      clampGlassUnit(adapt.tintRim),
    )
  }

  // ---- L'ombra -----------------------------------------------------------------------------------------------
  // Cresce con la regola della taglia, cala sotto i piccoli se il profilo lo chiede, e segue intensità e
  // profondità. I raggi non dipendono da nessuna delle due: le maschere restano buone.
  // M4 (B1, scelta del 28/11 «sempre piena, si assottiglia solo la lente»): **non** segue la qualità. Fino a R8 la
  // seguiva, e l'ombra perdeva i tre quarti in un fotogramma quando la pagina partiva per un lancio, restava a un quarto
  // per tutto un cambio di pagina e, all'arrivo, ci restava finché niente la ridisegnava (il tetto delle transizioni non
  // è osservato). Apple non la assottiglia, e non costa: è l'alfa di un layer, o due uniform in viaggio.
  // Sotto [GlassLiquidTinyBelowDp] raggi e scostamento scendono col lato: l'ombra larga di un tasto sotto un
  // pallino da 26 dp sarebbe più grande dell'oggetto.
  val shadow = profile.shadow(darkSide)
  val growth = profile.growth.shadow
  val reach = (1f + growth.radius * gain) * clampGlassUnit(short / GlassLiquidTinyBelowDp)
  val small = clampGlassUnit(
    (short - GlassLiquidSmallShadowStartDp) / (GlassLiquidSmallShadowEndDp - GlassLiquidSmallShadowStartDp),
  )
  // Sopra uno sfondo fitto (testo, foto) l'ombra si rinforza (R4 A3: ×4,9 in iOS 26), con la stessa forma: cambiano
  // solo le due alfa, insieme, quindi il nodo non rifà le maschere (le alfa le mette il layer in disegno).
  // Il rinforzo ha un tetto ([GlassLiquidShadowOnTextCap]): l'ombra B scura (0,18) per ×4,9 farebbe una nube.
  val restAmount = amount * glassEdgeDepth(optics.edgeFloor, opticalDepth) *
    glassOpticsDimmer(optics.shadowAlpha, GlassLiquidFullShadowAlpha) *
    (1f + growth.alpha * gain) *
    (profile.smallShadow + (1f - profile.smallShadow) * small) *
    (if (nesting == null) 1f else clampGlassUnit(nesting.shadow))
  // M4 (B2): alla prima lettura il rinforzo entra in dissolvenza ([GlassAdaptiveMaterial.onTextFade]), sull'effetto.
  val onText = glassShadowOnText(sensed?.texture ?: 0f, adapt.shadowOnText, (shadow.contactAlpha + shadow.ambientAlpha) * restAmount)
  val shadowAmount = restAmount * (1f + (onText - 1f) * clampGlassUnit(sensed?.onTextFade ?: 1f))
  out.shadowContactRadiusDp = shadow.contactRadius.value * reach
  out.shadowAmbientRadiusDp = shadow.ambientRadius.value * reach
  out.shadowOffsetXDp = shadow.offset.x.value * reach
  out.shadowOffsetYDp = shadow.offset.y.value * reach
  out.shadowContactAlpha = clampGlassUnit(shadow.contactAlpha * shadowAmount)
  out.shadowAmbientAlpha = clampGlassUnit(shadow.ambientAlpha * shadowAmount)
  // Il colore: quello del profilo; con la sonda prende la tonalità dello sfondo (mai su uno sfondo neutro); un vetro
  // tinto, se il profilo lo chiede, proietta l'alone del suo colore (R4 A7). Il colore lo mette il layer in disegno.
  var shadowColor = shadow.color
  if (sensed != null) shadowColor = glassAdaptiveShadowColor(shadowColor, sensed.color, adapt.shadowHue)
  if (tinted && adapt.tintHalo > 0f) {
    shadowColor = lerpSrgb(shadowColor, tint.copy(alpha = shadowColor.alpha), clampGlassUnit(adapt.tintHalo))
  }
  out.shadowColor = shadowColor
  out.deniedSolid = glassReducedTransparencySolid(veilColor, darkSide, if (fixedFilm) filmColor else null)
  out.applyMaterialAccessibility(accessibility, darkSide, veilColor, fixedFilm)
  return out
}

/**
 * R40 · E1 · Quanto il limpido scelto dall'app cede a quello di serie, 0..1, quando il sistema chiede leggibilità: tutto con
 * la trasparenza ridotta e dal contrasto medio in su, in linea sotto. È lo stesso peso con cui il velo va verso il nero in
 * [applyMaterialAccessibility]. Pura.
 */
internal fun glassClearYield(accessibility: GlassMaterialAccessibility): Float =
  if (accessibility.reduceTransparency) 1f
  else clampGlassUnit(FluidSystemContrast.veil(accessibility.contrast) / FluidSystemContrast.MediumVeil)

private const val ReducedTransparencyOpacity = 0.96f
private const val RecededVeilShare = 0.28f
private const val RecededLight = 0.55f
private const val MediumContrastOpacity = 0.82f
private const val HighContrastOpacity = 0.92f
private const val AccessibleDarkVeilBlackShare = 0.55f
private const val ContrastRimFloor = 0.28f
private const val ContrastRimWidthDp = 0.85f

/**
 * Il pieno della trasparenza ridotta per una ricetta (F7.18): vedi [GlassRecipe.deniedSolid]. Pura.
 *
 * @param neutralVeil il velo neutro della ricetta prima che una pellicola fissa o il limpido lo spengano: se ne usa
 *   il colore, a opacità piena.
 * @param darkSide il lato della ricetta: sul lato scuro il velo va verso il nero di [AccessibleDarkVeilBlackShare], come
 *   quando l'utente chiede la trasparenza ridotta (il grigio luminoso dei piccoli sul lato scuro, pieno, si leggerebbe
 *   male sotto un inchiostro chiaro).
 * @param fixedFilm la pellicola di una tinta fissa, che prende il posto del velo; nulla se non c'è.
 */
internal fun glassReducedTransparencySolid(neutralVeil: Color, darkSide: Boolean, fixedFilm: Color?): Color {
  if (fixedFilm != null && fixedFilm.isSpecified && fixedFilm.alpha > 0f) return fixedFilm.copy(alpha = 1f)
  if (!neutralVeil.isSpecified) return Color.Unspecified
  val opaque = neutralVeil.copy(alpha = 1f)
  return if (darkSide) lerpSrgb(opaque, Color.Black, AccessibleDarkVeilBlackShare) else opaque
}

/** La stessa densità vale per una pellicola singola e per quelle dei pezzi del campo. */
internal fun Color.glassAccessibleFilm(accessibility: GlassMaterialAccessibility): Color {
  val contrast = FluidSystemContrast.level(accessibility.contrast)
  if (!isSpecified || (contrast == 0f && !accessibility.reduceTransparency && !accessibility.receded)) return this
  // Pavimento anziché una seconda applicazione di forContrast: le pellicole già dense restano tali.
  val minimum = if (accessibility.reduceTransparency) {
    ReducedTransparencyOpacity
  } else if (contrast <= FluidSystemContrast.Medium) {
    MediumContrastOpacity * contrast / FluidSystemContrast.Medium
  } else {
    val aboveMedium = (contrast - FluidSystemContrast.Medium) / (FluidSystemContrast.High - FluidSystemContrast.Medium)
    mixFloat(MediumContrastOpacity, HighContrastOpacity, aboveMedium)
  }
  val opacity = max(alpha, minimum)
  val result = if (accessibility.receded) opacity + (1f - opacity) * RecededVeilShare else opacity
  return if (result == alpha) this else copy(alpha = result)
}

private fun GlassRecipe.applyMaterialAccessibility(
  accessibility: GlassMaterialAccessibility,
  darkSide: Boolean,
  neutralVeil: Color,
  fixedFilm: Boolean,
) {
  val contrastVeil = FluidSystemContrast.veil(accessibility.contrast)
  if (contrastVeil == 0f && !accessibility.reduceTransparency && !accessibility.receded) return
  if (fixedFilm) {
    tintColor = tintColor.glassAccessibleFilm(accessibility)
  } else {
    // Anche il limpido acquista un velo. Parte dalla sua opacità effettiva, zero a riposo.
    val base = neutralVeil.copy(alpha = veilColor.alpha)
    val opaque = base.glassAccessibleFilm(accessibility)
    // Il grigio dei piccoli sul lato scuro è luminoso per far vedere il vetro. Sul bianco si legge
    // peggio anche quasi pieno, quindi avviciniamo il velo neutro al nero quando è richiesta leggibilità.
    val blackShare = if (accessibility.reduceTransparency) 1f else min(contrastVeil / FluidSystemContrast.MediumVeil, 1f)
    veilColor = if (darkSide && blackShare > 0f) {
      lerpSrgb(opaque, Color.Black.copy(alpha = opaque.alpha), AccessibleDarkVeilBlackShare * blackShare)
    } else {
      opaque
    }
    if (contrastVeil > 0f || accessibility.reduceTransparency) veilAdapt = 0f
  }
  if (contrastVeil > 0f) {
    val share = contrastVeil / FluidSystemContrast.HighVeil
    val ink = if (darkSide) Color.White else Color.Black
    val line = if (rimDark.alpha > 0f) rimDark.sharper(contrastVeil) else ink
    val opacity = max(if (rimDark.alpha > 0f) line.alpha else 0f, ContrastRimFloor * share)
    rimDark = line.copy(alpha = opacity)
    rimWidthDp = max(rimWidthDp, ContrastRimWidthDp * share)
    rimLift *= 1f - share
    rimFeather *= 1f - share
  }
  if (accessibility.receded) {
    lightColor = lightColor.copy(alpha = lightColor.alpha * RecededLight)
  }
}

/**
 * Un campo di un'ottica di oggi come attenuatore: uno da [full] in su, la frazione sotto, zero a zero. Vedi
 * [GlassLiquidFullBlurScale].
 */
internal fun glassOpticsDimmer(value: Float, full: Float): Float =
  if (!value.isFinite() || !(full > 0f)) 0f else (value / full).coerceIn(0f, 1f)

/**
 * Il `blurScale` di un'ottica come fattore sulla smerigliatura del profilo: un attenuatore sotto
 * [GlassLiquidFullBlurScale] (come gli altri campi), uno fino a [roleBlurScale] (il più alto dei valori di
 * serie del ruolo), e oltre la **crescita** in proporzione, fino a [GlassLiquidFrostRequestMax]. Non scende mai
 * quando [blurScale] sale: chi chiede più smerigliatura non ne ottiene meno.
 *
 * Il pannello del lettore di Fluidify (`Modal`, `blurScale` 7 su 3,5 di serie) prende due volte la
 * smerigliatura del profilo: 9 dp invece di 4,5, prima della regola della taglia.
 */
internal fun glassOpticsFrost(blurScale: Float, roleBlurScale: Float): Float = when {
  !blurScale.isFinite() -> 0f
  !(roleBlurScale > 0f) || blurScale <= roleBlurScale -> glassOpticsDimmer(blurScale, GlassLiquidFullBlurScale)
  else -> min(blurScale / roleBlurScale, GlassLiquidFrostRequestMax)
}

/**
 * Il `blurScale` più alto fra le ottiche di serie che l'engine usa con [role]: per `Interactive` anche quella
 * dei tasti di vetro, per `Content` quella delle card impilate, per `Modal` le quattro dei pannelli. Fin lì
 * un'ottica non chiede «più del ruolo» (vedi [glassOpticsFrost]). Letto dalle ottiche, non riscritto: se un
 * ruolo di serie cambia, la soglia lo segue.
 */
internal fun glassLiquidRoleBlurScale(role: GlassRole): Float = GlassLiquidRoleBlurScales[role.ordinal]

/**
 * R39 · FY-82 · La smerigliatura di una superficie di ruolo [role] con l'ottica [optics], in volte quella del profilo:
 * [glassOpticsFrost] (gli attenuatori e la crescita oltre il ruolo), più la smerigliatura di serie dei pannelli `Modal`
 * ([GlassLiquidProfile.modalFrost], la scelta D-1 = A: menu e fogli dietro cui si vedono colori e forme, non parole).
 *
 * Per i ruoli che non sono `Modal`, o con `modalFrost` a 1, è [glassOpticsFrost] com'era, al bit. Per un `Modal` la
 * smerigliatura in più va col peso [large] della lastra, lo stesso del velo dei grandi ([glassLiquidLargeVeilGain]):
 * - un **pannello** (un menu, un foglio, un popover, una notifica: da 96 dp di lato corto in su) l'ha piena; sotto i
 *   48 dp non ne ha, e in mezzo sale senza scalini. Un `Modal` piccolo come un tasto resta il vetro di prima;
 * - una sagoma che **viaggia** (Fluid-physics: il menu che nasce da un tasto) passa il peso guidato nel tempo
 *   (`PhysicsLargeVeil`), che va dal tasto al pannello a passo costante e non salta quando la forma cambia modo.
 *   Il primo fotogramma, dove la sagoma è il tasto, ha la ricetta del tasto fermo; l'ultimo quella del pannello fermo.
 *   Non dipende dalla mescola delle ottiche: dove la mescola salta (due forme uguali) la smerigliatura non salta;
 * - un velo che non è un pannello, cioè lo **scrim** dei modali, resta com'era: la smerigliatura in più segue
 *   `sizeResponse` come la regola della taglia, e lo scrim ne è fuori (0) perché deve restare appena sfocato;
 * - un'ottica che chiede **meno** della soglia degli attenuatori ne ha la stessa frazione, quindi zero resta zero;
 * - un'ottica che chiede **più** del ruolo (il pannello del lettore di Fluidify, ×2) ha il più largo fra la sua
 *   richiesta e la serie nuova, mai meno di prima. Le due non si moltiplicano: ×2 sopra ×2,6 sarebbe un pannello che
 *   trasmette solo la sua media.
 *
 * Con [large] a 1 (di serie) è il pannello pieno: lo usa il margine della cattura in viaggio ([glassTravelPaddingDp]),
 * che deve coprire il raggio più largo.
 */
internal fun glassLiquidRoleFrost(
  role: GlassRole,
  optics: GlassOptics,
  profile: GlassLiquidProfile,
  roleBlurScale: Float = glassLiquidRoleBlurScale(role),
  large: Float = 1f,
): Float {
  val requested = glassOpticsFrost(optics.blurScale, roleBlurScale)
  val stock = if (role == GlassRole.Modal) profile.modalFrost else 1f
  if (!(stock > 0f) || stock == 1f || !stock.isFinite()) return requested
  val weight = clampGlassUnit(optics.sizeResponse) * (if (large.isFinite()) clampGlassUnit(large) else 1f)
  if (weight == 0f) return requested
  val modal = 1f + (stock - 1f) * weight
  return if (requested > 1f) max(requested, modal) else requested * modal
}

private val GlassLiquidRoleBlurScales: FloatArray by lazy {
  FloatArray(GlassRole.entries.size) { index ->
    val role = GlassRole.entries[index]
    val stock = when (role) {
      GlassRole.Interactive -> listOf(GlassDefaults.optics(role), GlassDefaults.buttonOptics())
      GlassRole.Content -> listOf(GlassDefaults.optics(role), GlassDefaults.stackedContentOptics())
      GlassRole.Modal -> listOf(
        GlassDefaults.optics(role),
        GlassDefaults.panelOptics(),
        GlassDefaults.panelOptics(compact = true),
        GlassDefaults.panelOptics(overSharpPage = true),
        GlassDefaults.panelOptics(compact = true, overSharpPage = true),
      )
      else -> listOf(GlassDefaults.optics(role))
    }
    stock.maxOf { it.blurScale }
  }
}

/**
 * Quanto una lastra di lato corto [shortSideDp] ha del velo dei grandi: zero fino a
 * [GlassLiquidDarkLargeStartDp], uno da [GlassLiquidDarkLargeEndDp], in mezzo un passo morbido (smoothstep).
 */
internal fun glassLiquidLargeVeilGain(shortSideDp: Float): Float {
  if (!shortSideDp.isFinite()) return 0f
  val t = clampGlassUnit(
    (shortSideDp - GlassLiquidDarkLargeStartDp) / (GlassLiquidDarkLargeEndDp - GlassLiquidDarkLargeStartDp),
  )
  return t * t * (3f - 2f * t)
}

/**
 * Due colori sRGB mescolati componente per componente, alfa compresa (non in Oklab come `lerp` di Compose: il
 * banco rifà lo stesso conto, e due veli dello stesso grigio devono restare grigi). Agli estremi restituisce i
 * colori stessi, al bit.
 */
private fun lerpSrgb(a: Color, b: Color, t: Float): Color = when {
  t <= 0f -> a
  t >= 1f -> b
  else -> Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t,
  )
}

private fun mixFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** [mixFloat] che ai due capi restituisce i capi, al bit. */
private fun mixEnds(a: Float, b: Float, t: Float): Float = if (t <= 0f) a else if (t >= 1f) b else mixFloat(a, b, t)

private fun finiteSide(value: Float): Float = if (value.isFinite()) max(value, 0f) else 0f

// ------------------------------------------------------------------------------------------------------------
// In viaggio (F1B.1)
// ------------------------------------------------------------------------------------------------------------

/**
 * Il margine della cattura di una superficie che **viaggia**, deciso una volta per tutta la sua vita.
 *
 * Quello di una lastra ferma è `max(0, sfocatura − spessore della lente)` ([GlassRecipe.paddingDp]), e lo
 * spessore della lente è una frazione del lato corto: un tasto da 44 dp che diventa un pannello lo muoverebbe a
 * ogni fotogramma, e un margine che cambia rifà la cattura (invariante 1, piano 3.7). Qui la lente non si sconta
 * e la taglia non c'entra: è la sfocatura piena del ruolo alla crescita massima dei grandi. È un tetto, non una
 * stima: una sagoma che tocca il bordo del proprio nodo ha sotto di sé pixel veri a qualunque taglia arrivi.
 * Costa qualche pixel di cattura in più per lato (con la smerigliatura di serie 6,75 dp).
 *
 * Il **raggio** di sfocatura invece può cambiare lungo il viaggio, e cambia (cresce con la sagoma): un raggio
 * nuovo è un effetto nuovo, non una cattura nuova.
 *
 * L'ombra in corpo (F1B.2) non c'entra: nel margine il corpo non legge lo sfondo per l'ombra, e il layer di una
 * superficie è comunque ritagliato sul suo nodo (`DrawBackdropModifier`, `clip = true`). Perché l'ombra in viaggio
 * si veda per intero il **nodo** deve contenerla: vedi [glassTravelShadowReachDp].
 *
 * Un viaggio del **piano flottante** col suo carattere ([journey], F3.9) sfoca di più nel mezzo: il tetto allora è la
 * sfocatura al colmo del carattere, `1 + frost` volte. Senza [journey] (menu, Fluid-physics fuori dal piano) il margine
 * è quello di sempre, al bit.
 *
 * @param optics i capi del viaggio (l'ottica d'arrivo e, se c'è, quella di partenza): vale il più largo.
 */
internal fun glassTravelPaddingDp(
  role: GlassRole,
  optics: GlassOptics,
  opticsFrom: GlassOptics? = null,
  profile: GlassLiquidProfile = GlassLiquidProfile.Default,
  journey: GlassLiquidJourney? = null,
): Float {
  val roleScale = glassLiquidRoleBlurScale(role)
  fun full(o: GlassOptics): Float =
    profile.frost.blur.value * glassLiquidRoleFrost(role, o, profile, roleScale) *
      (1f + max(profile.growth.frost, 0f))
  var widest = max(full(optics), opticsFrom?.let(::full) ?: 0f)
  if (journey != null && journey.frost > 0f) widest *= 1f + journey.frost
  return if (widest.isFinite()) max(widest, 0f) else 0f
}

/**
 * Fin dove arriva, oltre il contorno, l'ombra in corpo di una superficie che viaggia con [optics] (F1B.2), in dp: il
 * più largo dei due lati del profilo, alla crescita [gain] della regola della taglia (0 = un tasto, 1 = un pannello
 * grande), zero se l'ottica non ha ombra. Il mezzo pixel della piattaforma è contato come mezzo dp: per eccesso, a
 * ogni densità.
 *
 * Serve a chi ha un nodo **stretto** attorno alla sagoma: il layer del vetro è ritagliato sul nodo, e un'ombra che
 * ne esce è tagliata. La barra fra le pagine allarga di tanto il nodo della superficie che viaggia; i palchi grandi
 * quanto la finestra (menu, modale, Playground) non ne hanno bisogno. Con l'ombra B di serie, per un tasto: 66 dp.
 *
 * Con il carattere del viaggio del piano ([journey], F3.9) l'ombra diventa un alone: la sua portata è quella della
 * stessa maschera, quindi cambia solo se l'ombra di un lato non c'era (l'alone c'è comunque). Il rigonfiamento
 * ([glassJourneySwellDp]) allarga la sagoma, non l'ombra: lo aggiunge chi conosce il lato corto. Da F3.12b l'alone ha la
 * sua geometria (fino a [GlassJourneyGlowSideMaxDp] di lato corto): la portata è anche la sua, al lato più grande. Con
 * l'ombra B di serie è la stessa di prima (l'alone arriva a 61 dp, l'ombra a 67).
 */
internal fun glassTravelShadowReachDp(
  optics: GlassOptics,
  gain: Float = 1f,
  profile: GlassLiquidProfile = GlassLiquidProfile.Default,
  journey: GlassLiquidJourney? = null,
): Float {
  if (!(optics.shadowAlpha > 0f)) return 0f
  val grow = 1f + max(profile.growth.shadow.radius, 0f) * clampGlassUnit(gain)
  val glow = if (journey != null && journey.glow > 0f) clampGlassUnit(journey.glow) else 0f
  var reach = 0f
  if (journey != null && journey.glows) {
    // L'alone nella sua geometria (F3.12b), al lato più grande per cui cresce.
    val glowSide = GlassJourneyGlowSideMaxDp
    reach = GlassShadowProfile.reach(
      contactRadius = 0f,
      ambientRadius = max(journey.glowRadius, 0f) * glowSide,
      contactAlpha = 0f,
      ambientAlpha = 1f,
      slide = max(journey.glowDrop, 0f) * glowSide,
    )
  }
  for (dark in booleanArrayOf(false, true)) {
    val spec = profile.shadow(dark)
    val ambientAlpha = max(spec.ambientAlpha, if (spec.ambientRadius.value > 0f) glow else 0f)
    if (!(spec.contactAlpha + ambientAlpha > 0f) || !(spec.color.alpha > 0f || glow > 0f)) continue
    reach = max(
      reach,
      GlassShadowProfile.reach(
        contactRadius = spec.contactRadius.value * grow,
        ambientRadius = spec.ambientRadius.value * grow,
        contactAlpha = spec.contactAlpha,
        ambientAlpha = ambientAlpha,
        slide = kotlin.math.hypot(spec.offset.x.value, spec.offset.y.value) * grow,
      ),
    )
  }
  return if (reach.isFinite()) reach else 0f
}

// ------------------------------------------------------------------------------------------------------------
// Il carattere del viaggio del piano flottante (F3.9)
// ------------------------------------------------------------------------------------------------------------

/**
 * La ricetta di un viaggio del **piano flottante** al livello di luce [level] del suo carattere ([GlassLiquidJourney],
 * `journey.light(fase, entrata)`): riscrive [recipe] sul posto e la restituisce. Si chiama **dopo** `glassTravelRecipe`
 * (e dopo la comparsa, se c'è): parte dal vetro in viaggio e lo porta verso ciò che le immagini di Apple mostrano nel
 * mezzo di un cambio di contesto (`sessioni/f3-9/misure.md`):
 *  - **luce**: il velo va verso il colore della luce ([GlassRecipe.lightColor], il bianco) e verso l'alfa piena, quanto
 *    [GlassLiquidJourney.light] al colmo (sul lato scuro per [GlassLiquidJourney.darkLight]); il filo scuro del bordo
 *    sfuma con la stessa quota, perché un blocco di luce non ha un contorno scuro (nel render di Apple non c'è), e così
 *    l'ombreggiatura del corpo verso i bordi (sotto un velo bianco lascerebbe un punto caldo al centro di ogni pezzo,
 *    dove il blocco di Apple è piatto); e
 *    l'adattività del velo (`veilAdapt`) cede della stessa quota: altrimenti ispessirebbe il velo già schiarito e la
 *    luce si spegnerebbe più tardi della sua curva (sul banco, metà della discesa in ritardo di ~5% della fase);
 *  - **alone**: l'ombra in viaggio va verso il colore della luce e la sua alfa d'ambiente verso
 *    [GlassLiquidJourney.glow]: sotto la sagoma il fondo si illumina invece di scurire (render: +74 livelli). Con la
 *    luce del dito ([finger], F3.12b) l'alfa va verso [GlassLiquidJourney.glowFinger] ([GlassLiquidJourney.glowWith]). E
 *    con il lato corto [shortDp] l'alone prende la **sua** geometria (F3.12b): la sagoma scesa di
 *    [GlassLiquidJourney.glowDrop] e sfocata di [GlassLiquidJourney.glowRadius] del lato corto (non oltre
 *    [GlassJourneyGlowSideMaxDp]), cioè la luce che il render mostra a ridosso del bordo basso, quasi bianca quanto il
 *    corpo, invece del velo largo dell'ombra B. La porta il canale di **contatto** dell'ombra in viaggio (la caduta sulla
 *    distanza del campo fuso dal punto spostato), non la maschera a pezzi dell'ambiente: vedi il commento nel codice.
 *    Raggi, scostamento e la quota fra i due canali vanno dall'ombra all'alone con la stessa quota con cui il colore va
 *    dal nero alla luce: dove la mescola è ancora ombra, l'ombra è ancora quella di riposo;
 *  - **smerigliatura**: il raggio cresce di `1 + frost` e la mescola `w` torna verso lo smerigliato di `min(frost, 1)`,
 *    cioè la limpidezza del viaggio ([GlassLiquidTravel.clarity], la scelta B) cede al vetro lattiginoso. Il margine
 *    della cattura che la regge è [glassTravelPaddingDp] con lo stesso [GlassLiquidJourney].
 *
 * La variante [GlassLiquidVariant.Clear] resta limpida: niente velo, niente smerigliatura (è la sua ragione d'essere);
 * prende l'alone e il rigonfiamento. Con [level] a zero non tocca niente, nemmeno un bit: alla partenza e da
 * [GlassJourneyLightSettle] in poi il materiale è quello della lastra ferma, e il passaggio palco → riposo non salta.
 *
 * Costa niente in più nello shader: l'alone sono i due canali che il corpo valuta già per l'ombra in viaggio, con altri
 * numeri; al colmo il canale d'ambiente è a zero e il corpo non valuta nemmeno la maschera a pezzi (una valutazione del
 * campo nel punto spostato al suo posto). Fino a [GlassJourneyGlowSideMaxDp] la portata resta sotto quella dell'ombra B
 * di serie, quindi la fascia in cui il corpo lavora non si allarga.
 *
 * @param level il livello della luce del carattere, 0..1.
 * @param darkSide il lato del tema della ricetta (il velo scuro prende [GlassLiquidJourney.darkLight] della luce).
 * @param shortDp il lato corto della sagoma di adesso, in dp (`physicsRecipeShortPx` per la densità): dà la geometria
 *   dell'alone. Non finito (di serie) = l'alone resta nella geometria dell'ombra, come fino a F3.11.
 * @param finger il bagliore del dito che il viaggio porta (`PhysicsPlaneTouch.amount`, 0..1; zero senza tocco): porta
 *   l'alone verso [GlassLiquidJourney.glowFinger], e il filo scuro del bordo cala anche di lui (F3.12c: col dito il vetro
 *   è il blocco bianco del render, che ha tutto il bordo morbido).
 * @param glowLevel il livello dell'**alone** (F3.12c, [GlassLiquidJourney.glowLevel]): sale con la luce, resta pieno
 *   fino a ~0,31 del viaggio e si spegne a ~0,69, prima del corpo, come nel render di Apple. Di serie [level]: l'alone
 *   segue la luce, com'era fino a F3.12b, al bit.
 * @param wireLevel quanto il filo scuro del bordo ha ceduto alla luce (CV-21, [GlassLiquidJourney.wire]). Di serie
 *   [level]: il filo segue la luce, com'era fino alla R39, al bit.
 */
internal fun glassJourneyRecipe(
  recipe: GlassRecipe,
  journey: GlassLiquidJourney,
  level: Float,
  darkSide: Boolean,
  variant: GlassLiquidVariant = GlassLiquidVariant.Regular,
  shortDp: Float = Float.NaN,
  finger: Float = 0f,
  glowLevel: Float = level,
  wireLevel: Float = level,
): GlassRecipe {
  val e = if (level.isFinite()) clampGlassUnit(level) else 0f
  val side = if (darkSide) clampGlassUnit(journey.darkLight) else 1f
  val regular = !variant.isClear
  // Il filo ha la sua curva (CV-21), più lenta della luce e che finisce dopo di lei: di serie quella della luce.
  val thinned = clampGlassUnit(journey.light) * side * (if (wireLevel.isFinite()) clampGlassUnit(wireLevel) else e)
  if (regular && thinned > 0f) recipe.rimDark = recipe.rimDark.copy(alpha = recipe.rimDark.alpha * (1f - thinned))
  if (e <= 0f) return recipe
  val lit = clampGlassUnit(journey.light) * side * e
  if (regular && lit > 0f) {
    val veil = recipe.veilColor
    val toward = lerpSrgb(veil.copy(alpha = 1f), recipe.lightColor.copy(alpha = 1f), lit)
    recipe.veilColor = toward.copy(alpha = veil.alpha + (1f - veil.alpha) * lit)
    recipe.veilAdapt = recipe.veilAdapt * (1f - lit)
    recipe.bodyShade = recipe.bodyShade.copy(alpha = recipe.bodyShade.alpha * (1f - lit))
  }
  // Il filo col dito (F3.12c): il bagliore che il viaggio porta (già sulla curva della luce, `fingerGlow`) toglie anche
  // lui il filo scuro del bordo. Senza dito niente cambia, al bit.
  val touched = if (finger.isFinite() && journey.finger.isFinite()) {
    clampGlassUnit(finger) * clampGlassUnit(journey.finger) * side
  } else {
    0f
  }
  if (regular && touched > 0f) recipe.rimDark = recipe.rimDark.copy(alpha = recipe.rimDark.alpha * (1f - touched))
  // L'alone ha la sua curva (F3.12c): di serie quella della luce.
  val eg = if (glowLevel.isFinite()) clampGlassUnit(glowLevel) else e
  val glow = journey.glowWith(finger) * side * recipe.lightColor.alpha
  if (glow > 0f && eg > 0f && recipe.shadowAmbientRadiusDp > 0f) {
    // Una dissolvenza incrociata fra ombra e alone, premoltiplicata: la stessa maschera d'ambiente porta `(1 − e)` del
    // nero dell'ombra ed `e` della luce dell'alone. Così a metà strada il fondo non scurisce più dell'ombra (mescolare
    // il colore a parte darebbe un grigio scuro più forte dell'ombra) e al colmo resta la sola luce.
    val shade = recipe.shadowColor
    val ambient = recipe.shadowAmbientAlpha * shade.alpha
    val total = (1f - eg) * ambient + eg * glow
    if (total > 0f) {
      val lightShare = eg * glow / total
      recipe.shadowColor = lerpSrgb(shade.copy(alpha = 1f), recipe.lightColor.copy(alpha = 1f), lightShare)
      recipe.shadowAmbientAlpha = clampGlassUnit(total)
      recipe.shadowContactAlpha = recipe.shadowContactAlpha * shade.alpha * (1f - eg)
      // La geometria dell'alone (F3.12b), con la stessa quota del colore: è dell'ombra quanto la mescola è ombra.
      val glowSide = glassJourneyGlowSideDp(shortDp)
      if (glowSide > 0f && lightShare > 0f) {
        val radius = max(journey.glowRadius, 0f) * glowSide
        val drop = max(journey.glowDrop, 0f) * glowSide
        if (radius.isFinite() && drop.isFinite()) {
          // L'alone passa dal canale d'ambiente (la maschera a pezzi) a quello di contatto (la caduta sulla distanza del
          // campo fuso, vista dal punto spostato di tutto lo scostamento: i due raggi uguali danno al contatto la quota
          // uno). Sotto un gruppo che viaggia la maschera conta male le parti comuni dei pezzi (fino a 0,13: con l'ombra
          // al 9% non si vede, con un alone pieno sono valli di 20–40 livelli lungo il fondo del blob, sul banco); la
          // distanza fusa non vede i pezzi, segue i colli, e sotto un lato dritto è la maschera esatta.
          val total01 = clampGlassUnit(total)
          recipe.shadowContactAlpha = recipe.shadowContactAlpha + lightShare * total01
          recipe.shadowAmbientAlpha = (1f - lightShare) * total01
          recipe.shadowContactRadiusDp = mixFloat(recipe.shadowContactRadiusDp, radius, lightShare)
          recipe.shadowAmbientRadiusDp = mixFloat(recipe.shadowAmbientRadiusDp, radius, lightShare)
          recipe.shadowOffsetXDp = mixFloat(recipe.shadowOffsetXDp, 0f, lightShare)
          recipe.shadowOffsetYDp = mixFloat(recipe.shadowOffsetYDp, drop, lightShare)
        }
      }
    }
  }
  if (regular && journey.frost > 0f) {
    recipe.blurDp = recipe.blurDp * (1f + journey.frost * e)
    recipe.mix = recipe.mix * (1f - min(journey.frost, 1f) * e)
  }
  return recipe
}

/**
 * Il lato su cui si misura la geometria dell'alone (F3.12b), in dp: il lato corto della sagoma [shortDp], non oltre
 * [GlassJourneyGlowSideMaxDp]. Zero se il lato non c'è (non finito o non positivo): l'alone resta nella geometria
 * dell'ombra.
 */
internal fun glassJourneyGlowSideDp(shortDp: Float): Float =
  if (shortDp.isFinite() && shortDp > 0f) min(shortDp, GlassJourneyGlowSideMaxDp) else 0f

/**
 * Di quanto si sposta in fuori **ogni lato** di un pezzo del piano al livello [level] del rigonfiamento
 * (`journey.swell(fase, entrata)`), in dp: metà di [GlassLiquidJourney.swell] del lato corto [shortDp]. Chi monta il
 * campo allarga di tanto il riquadro e i quattro raggi del pezzo (una capsula resta una capsula, un angolo resta
 * concentrico), e il palco di altrettanto. Zero a livello zero: all'arrivo la geometria è quella del piano al bit.
 */
internal fun glassJourneySwellDp(shortDp: Float, level: Float, journey: GlassLiquidJourney): Float {
  if (!shortDp.isFinite() || !level.isFinite() || !(journey.swell > 0f)) return 0f
  return 0.5f * journey.swell * clampGlassUnit(level) * max(shortDp, 0f)
}

/**
 * [slab] rigonfiato: ogni lato in fuori di [growPx] (lo dà [glassJourneySwellDp] per la densità), ogni raggio di
 * altrettanto e mai oltre il mezzo lato nuovo, cioè la sagoma spostata in fuori della stessa distanza ovunque (una
 * capsula resta una capsula, un angolo stretto resta concentrico). Con [growPx] zero restituisce [slab] stessa.
 */
internal fun glassJourneySwollen(slab: FluidForm.Slab, growPx: Float): FluidForm.Slab {
  if (!(growPx > 0f) || !growPx.isFinite()) return slab
  val f = slab.frame
  val frame = Rect(f.left - growPx, f.top - growPx, f.right + growPx, f.bottom + growPx)
  val half = frame.minDimension / 2f
  val r = slab.cornerRadii
  return FluidForm.Slab(
    frame = frame,
    cornerRadii = FluidCornerRadii(
      topLeft = (r.topLeft + growPx).coerceIn(0f, half),
      topRight = (r.topRight + growPx).coerceIn(0f, half),
      bottomRight = (r.bottomRight + growPx).coerceIn(0f, half),
      bottomLeft = (r.bottomLeft + growPx).coerceIn(0f, half),
    ),
    smoothing = slab.smoothing,
  )
}

/**
 * La ricetta **in viaggio**: [recipe] (quella di riposo per la taglia di adesso) con il materiale di
 * [GlassLiquidTravel] al peso [motion]. Riscrive [recipe] sul posto e la restituisce.
 *
 * Con [motion] a zero non tocca niente, nemmeno un bit: a viaggio fermo, alla partenza e all'arrivo il
 * materiale è quello di riposo. Cambia la mescola `w` (verso il nitido), lo spostamento della lente, la cupola,
 * l'ingrandimento e la frangia; **non** il raggio di sfocatura né la banda della lente (tengono il margine), né
 * velo, tinta, bordo e ombra: una sagoma che viaggia resta dello stesso vetro, più limpido.
 *
 * Un limpido con la lente scelta dall'app non passa di qui (`physicsLiquidRecipe`, R40 · E1): la sua lente è già quella
 * giusta, e un'altra piega in moto romperebbe le lettere che l'app ci mette sotto.
 *
 * @param motion quanto la sagoma si sta muovendo, 0..1 (`LiquidDrop.lens`).
 * @param quality la qualità del vetro (`FluidGlassQuality`): sotto 0,75 la frangia non si accende, come a riposo.
 */
internal fun glassTravelRecipe(
  recipe: GlassRecipe,
  travel: GlassLiquidTravel,
  motion: Float,
  quality: Float = 1f,
): GlassRecipe {
  val w = clampGlassUnit(motion)
  if (w <= 0f) return recipe
  val amount = clampGlassUnit(recipe.materialize)
  recipe.mix = recipe.mix + (1f - recipe.mix) * clampGlassUnit(travel.clarity) * w * amount
  recipe.refractionDp = recipe.refractionDp * (1f + max(travel.bend, 0f) * w)
  recipe.dome = recipe.dome + (1f - recipe.dome) * clampGlassUnit(travel.dome) * w
  recipe.magnify = max(travel.magnify, 0f) * w
  if (quality > 0.75f) recipe.dispersion = max(recipe.dispersion, clampGlassUnit(travel.dispersion) * w)
  return recipe
}

/**
 * Due ricette mescolate campo per campo: [a] a zero, [b] a uno, in mezzo `a + (b − a) · t`. Ai due capi
 * restituisce i numeri del capo, al bit (non un'interpolazione che ci arriva vicino): è ciò che fa di un viaggio
 * fra due materiali una cosa che parte dal primo e arriva al secondo senza uno scalino.
 *
 * La usa Fluid-physics per la tinta di partenza e d'arrivo (`tintFrom`, `tint`): le due ricette nascono dalla
 * stessa ottica e dalla stessa taglia e differiscono solo in velo e tinta, quindi su tutti gli altri campi
 * `a + (a − a) · t` restituisce `a`. I colori si mescolano in sRGB componente per componente, come il resto
 * della ricetta. Scrive in [out], che può essere [a] o [b].
 */
internal fun lerpGlassRecipe(a: GlassRecipe, b: GlassRecipe, t: Float, out: GlassRecipe = GlassRecipe()): GlassRecipe {
  val f = clampGlassUnit(t)
  fun mix(x: Float, y: Float): Float = if (f <= 0f) x else if (f >= 1f) y else x + (y - x) * f
  fun mix(x: Color, y: Color): Color = lerpSrgb(x, y, f)
  out.saturation = mix(a.saturation, b.saturation)
  out.blurDp = mix(a.blurDp, b.blurDp)
  out.mix = mix(a.mix, b.mix)
  out.paddingDp = mix(a.paddingDp, b.paddingDp)
  out.captureScale = mix(a.captureScale, b.captureScale)
  out.thicknessDp = mix(a.thicknessDp, b.thicknessDp)
  out.refractionDp = mix(a.refractionDp, b.refractionDp)
  out.dome = mix(a.dome, b.dome)
  out.dispersion = mix(a.dispersion, b.dispersion)
  out.magnify = mix(a.magnify, b.magnify)
  out.materialize = mix(a.materialize, b.materialize)
  out.veilColor = mix(a.veilColor, b.veilColor)
  out.veilAdapt = mix(a.veilAdapt, b.veilAdapt)
  out.tintColor = mix(a.tintColor, b.tintColor)
  out.tintMode = mix(a.tintMode, b.tintMode)
  out.tintFollow = mix(a.tintFollow, b.tintFollow)
  // F7.18: il pieno di ripiego segue il lato come il velo; se un capo non lo ha, vale l'altro.
  out.deniedSolid = when {
    !a.deniedSolid.isSpecified -> b.deniedSolid
    !b.deniedSolid.isSpecified -> a.deniedSolid
    else -> mix(a.deniedSolid, b.deniedSolid)
  }
  out.bodyShade = mix(a.bodyShade, b.bodyShade)
  out.bodyShadeDepthDp = mix(a.bodyShadeDepthDp, b.bodyShadeDepthDp)
  out.bodyShadeLeanX = mix(a.bodyShadeLeanX, b.bodyShadeLeanX)
  out.bodyShadeLeanY = mix(a.bodyShadeLeanY, b.bodyShadeLeanY)
  out.dim = mix(a.dim, b.dim)
  out.grain = mix(a.grain, b.grain)
  out.aa = mix(a.aa, b.aa)
  out.rimWidthDp = mix(a.rimWidthDp, b.rimWidthDp)
  out.rimDark = mix(a.rimDark, b.rimDark)
  out.rimFeather = mix(a.rimFeather, b.rimFeather)
  out.rimLift = mix(a.rimLift, b.rimLift)
  out.reflexDirX = mix(a.reflexDirX, b.reflexDirX)
  out.reflexDirY = mix(a.reflexDirY, b.reflexDirY)
  out.reflexHalfWidth = mix(a.reflexHalfWidth, b.reflexHalfWidth)
  out.reflexOppositeHalfWidth = mix(a.reflexOppositeHalfWidth, b.reflexOppositeHalfWidth)
  out.reflexStrength = mix(a.reflexStrength, b.reflexStrength)
  out.reflexDepthDp = mix(a.reflexDepthDp, b.reflexDepthDp)
  out.reflexFloor = mix(a.reflexFloor, b.reflexFloor)
  out.reflexHalo = mix(a.reflexHalo, b.reflexHalo)
  out.lightColor = mix(a.lightColor, b.lightColor)
  out.glowPeak = mix(a.glowPeak, b.glowPeak)
  out.glowFill = mix(a.glowFill, b.glowFill)
  out.shadowContactRadiusDp = mix(a.shadowContactRadiusDp, b.shadowContactRadiusDp)
  out.shadowAmbientRadiusDp = mix(a.shadowAmbientRadiusDp, b.shadowAmbientRadiusDp)
  out.shadowOffsetXDp = mix(a.shadowOffsetXDp, b.shadowOffsetXDp)
  out.shadowOffsetYDp = mix(a.shadowOffsetYDp, b.shadowOffsetYDp)
  out.shadowContactAlpha = mix(a.shadowContactAlpha, b.shadowContactAlpha)
  out.shadowAmbientAlpha = mix(a.shadowAmbientAlpha, b.shadowAmbientAlpha)
  out.shadowColor = mix(a.shadowColor, b.shadowColor)
  return out
}
