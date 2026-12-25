package dev.antigravity.fluidengine.ui.fluidphysics

import dev.antigravity.fluidengine.ui.fluid.gelPose
import dev.antigravity.fluidengine.ui.fluid.fluidPressGrowth
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtLeast
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.GlassMaterialAccessibility
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import dev.antigravity.fluidengine.ui.fluid.clampGlassUnit
import dev.antigravity.fluidengine.ui.fluid.glassTintLiquidMode
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScope
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassNestingScope
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.effects.runtimeShaderEffect
import dev.antigravity.fluidengine.ui.glass.backdrop.isRuntimeShaderSupported
import dev.antigravity.fluidengine.ui.glass.field.GlassBodyChain
import dev.antigravity.fluidengine.ui.glass.field.GlassBodyKernel
import dev.antigravity.fluidengine.ui.glass.field.GlassCostLevers
import dev.antigravity.fluidengine.ui.glass.field.GlassDrawInputs
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldHealth
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldMaxPieces
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldRingVertices
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidDispersion
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidVariant
import dev.antigravity.fluidengine.ui.glass.field.GlassMaterializeChannels
import dev.antigravity.fluidengine.ui.glass.field.GlassRecipe
import dev.antigravity.fluidengine.ui.glass.field.GlassRingField
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.glass.field.glassBody
import dev.antigravity.fluidengine.ui.glass.field.glassLiquidLargeVeilGain
import dev.antigravity.fluidengine.ui.glass.field.glassMaterializeRecipe
import dev.antigravity.fluidengine.ui.glass.field.glassNodeClipCorner
import dev.antigravity.fluidengine.ui.glass.field.glassPairIndex
import dev.antigravity.fluidengine.ui.glass.field.glassPreferenceFrost
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import dev.antigravity.fluidengine.ui.glass.field.glassSlabGeometry
import dev.antigravity.fluidengine.ui.glass.field.glassSlabIsSmall
import dev.antigravity.fluidengine.ui.glass.field.glassTravelPaddingDp
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.glassTravelRecipe
import dev.antigravity.fluidengine.ui.glass.field.glassJourneyRecipe
import dev.antigravity.fluidengine.ui.glass.field.lerpGlassRecipe
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Gli array di lavoro per gli uniform, uno per superficie: il piano è in pixel di layout e lo
 * shader vuole pixel di scope, e la conversione non deve allocare a ogni fotogramma.
 */
internal class PhysicsUniformScratch {
  val rects = FloatArray(PhysicsMaxPieces * 4)
  val radii = FloatArray(PhysicsMaxPieces * 4)
  val blends = FloatArray(PhysicsMaxPieces)
  val verts = FloatArray(PhysicsMaxRingVertices * 2)
}

/** Larghezza dell'antialias della maschera, in pixel di scope. */
private const val MaskAntialiasPx = 1.25f

/**
 * Su quale distanza la normale di una sagoma libera si media fra i lati vicini (3.0): abbastanza da
 * sciogliere lo spigolo fra due lati della goccia, poco rispetto a un lato.
 */
private val PolyNormalSmooth = 4.dp

/**
 * La profondità della lente come PESO (3.0): 0 è il bordo piatto, 1 la lente con profondità.
 *
 * Lo shader prendeva già un `float` (`grad + depthEffect * normalize(coord)`), era solo il Kotlin a
 * passare 0 o 1. Con un peso la profondità si sfuma lungo un viaggio fra due materiali — il menu che
 * parte da un tasto con profondità e arriva a un pannello senza — invece di accendersi di colpo a
 * metà strada. Chi passa un Boolean ottiene 0f / 1f, cioè esattamente quello di prima.
 */
internal fun Boolean.asDepthWeight(): Float = if (this) 1f else 0f

/**
 * Il valore che arriva all'uniform: tenuto fra 0 e 1 perché oltre non sarebbe più una miscela fra
 * la normale del bordo e quella radiale, ma una spinta che lo shader non ha mai avuto il compito di
 * reggere (un peso che sfora per un'interpolazione con overshoot non deve rovesciare la rifrazione).
 */
internal fun depthEffectUniform(weight: Float): Float = weight.coerceIn(0f, 1f)

/**
 * Il peso della frangia che arriva allo shader: fra 0 e 1, e zero sotto un millesimo (la sorgente
 * senza frangia costa un settimo dei campioni nella banda della lente) o se il driver ha rifiutato
 * la variante con la frangia — la lente resta, la frangia no.
 */
internal fun dispersionUniform(weight: Float): Float {
  if (!(weight > 0.001f)) return 0f
  if (!FluidPhysicsShaderHealth.dispersionHealthy()) return 0f
  return weight.coerceAtMost(1f)
}

/**
 * La lente di Fluid-physics per pezzi rettangolari (uno o molti, fusi con lo smin).
 *
 * Stessa disciplina di `lens()` (Lens.kt): salta sotto API 33 lasciando in piedi sfocatura e
 * vividezza già in catena, e sconta dal padding l'altezza di rifrazione — con un **padding che non
 * cambia mai durante il morph**, così la cattura non viene mai sporcata a metà viaggio (vedi il
 * contratto in DrawBackdropModifier).
 *
 * Blur e altezza, dalla regola della taglia (`glassSizedOptics`), crescono con la sagoma mentre
 * viaggia, quindi non sono piu' costanti: a restare ferma e' la loro *differenza*. La sfocatura non
 * supera mai l'altezza che la copre, e il padding (`max(0, sfocatura - altezza)`) vale zero a ogni
 * taglia. Chi chiama questa funzione con numeri propri deve rispettare lo stesso patto.
 *
 * A differenza della lente di serie, qui lo shader porta anche la **maschera** della silhouette
 * (il clip del layer è un rettangolo fisso) e, quando i pezzi sono più d'uno, la **tinta**: il
 * ponte dello smin è materiale che nessun path descrive, e una pellicola disegnata come path lo
 * lascerebbe nudo.
 */
internal fun BackdropEffectScope.slabGroupMorphLens(
  plan: PhysicsRenderPlan,
  scopeFactor: Float,
  scratch: PhysicsUniformScratch,
  refractionHeightPx: Float,
  refractionAmountPx: Float,
  depthEffect: Float,
  tintInShader: Color,
  /**
   * Il peso della frangia cromatica, 0..1 (3.0): quella di `glassSurface` per le ottiche che la
   * chiedono. A zero — o se il driver ha rifiutato la variante — si usa la sorgente di sempre.
   */
  chromaticAberration: Float = 0f,
  /** L'ingrandimento della goccia in moto (3.0, [liquidMagnify]): zero a riposo. */
  magnify: Float = 0f,
) {
  if (!isRuntimeShaderSupported()) return

  val height = refractionHeightPx.fastCoerceAtLeast(0.0001f)
  if (padding > 0f) {
    padding = physicsLensPadding(padding, height)
  }

  val count = plan.pieceCount.coerceIn(1, PhysicsMaxPieces)
  for (i in 0 until count * 4) {
    scratch.rects[i] = plan.pieceRects[i] * scopeFactor
    scratch.radii[i] = plan.pieceRadii[i] * scopeFactor
  }
  // Gli slot oltre pieceCount non vengono letti dal loop, ma l'array uniform va riempito per
  // intero: un residuo del fotogramma prima non deve poter diventare un pezzo fantasma.
  for (i in count * 4 until scratch.rects.size) {
    scratch.rects[i] = 0f
    scratch.radii[i] = 0f
  }
  for (i in 0 until PhysicsMaxPieces) {
    scratch.blends[i] = if (i < count) plan.pieceBlend[i] * scopeFactor else 0f
  }

  val currentPadding = padding
  val chroma = dispersionUniform(chromaticAberration)
  if (chroma > 0f) {
    runtimeShaderEffect("FluidPhysicsSlabGroupDispersion", SlabGroupDispersionShaderString, "content") {
      setFloatUniform("offset", -currentPadding, -currentPadding)
      setFloatUniform("pieceCount", count.toFloat())
      setFloatUniform("pieceRect", scratch.rects)
      setFloatUniform("pieceRadii", scratch.radii)
      setFloatUniform("pieceBlend", scratch.blends)
      setFloatUniform("refractionHeight", height)
      setFloatUniform("refractionAmount", -refractionAmountPx)
      setFloatUniform("depthEffect", depthEffectUniform(depthEffect))
      setFloatUniform("magnify", magnify)
      setFloatUniform(
        "fieldCenter",
        plan.bounds.center.x * scopeFactor,
        plan.bounds.center.y * scopeFactor,
      )
      setFloatUniform(
        "fieldHalfSize",
        plan.bounds.width / 2f * scopeFactor,
        plan.bounds.height / 2f * scopeFactor,
      )
      setFloatUniform("chromaticAberration", chroma)
      setFloatUniform("aa", MaskAntialiasPx)
      setColorUniform("tintColor", tintInShader)
    }
    return
  }
  runtimeShaderEffect("FluidPhysicsSlabGroup", SlabGroupRefractionShaderString, "content") {
    setFloatUniform("offset", -currentPadding, -currentPadding)
    setFloatUniform("pieceCount", count.toFloat())
    setFloatUniform("pieceRect", scratch.rects)
    setFloatUniform("pieceRadii", scratch.radii)
    setFloatUniform("pieceBlend", scratch.blends)
    setFloatUniform("refractionHeight", height)
    setFloatUniform("refractionAmount", -refractionAmountPx)
    setFloatUniform("depthEffect", depthEffectUniform(depthEffect))
    setFloatUniform("magnify", magnify)
    setFloatUniform(
      "fieldCenter",
      plan.bounds.center.x * scopeFactor,
      plan.bounds.center.y * scopeFactor,
    )
    setFloatUniform("aa", MaskAntialiasPx)
    setColorUniform("tintColor", tintInShader)
  }
}

/**
 * La stessa lente con la profondità come interruttore: lo era prima della 3.0 e i chiamanti che
 * hanno ancora un `GlassOptics.depthEffect` booleano restano com'erano (0f / 1f, nessun cambio di
 * resa). Il peso fra 0 e 1 è l'overload sopra.
 */
internal fun BackdropEffectScope.slabGroupMorphLens(
  plan: PhysicsRenderPlan,
  scopeFactor: Float,
  scratch: PhysicsUniformScratch,
  refractionHeightPx: Float,
  refractionAmountPx: Float,
  depthEffect: Boolean,
  tintInShader: Color,
) {
  slabGroupMorphLens(
    plan, scopeFactor, scratch, refractionHeightPx, refractionAmountPx, depthEffect.asDepthWeight(), tintInShader,
  )
}

/** La lente di Fluid-physics per una sagoma libera: stesso contratto di quella sopra. */
internal fun BackdropEffectScope.polyMorphLens(
  plan: PhysicsRenderPlan,
  scopeFactor: Float,
  scratch: PhysicsUniformScratch,
  refractionHeightPx: Float,
  refractionAmountPx: Float,
  depthEffect: Float,
  tintInShader: Color,
  /** Il peso della frangia cromatica: vedi [slabGroupMorphLens]. */
  chromaticAberration: Float = 0f,
  /** L'ingrandimento della goccia in moto: vedi [slabGroupMorphLens]. */
  magnify: Float = 0f,
) {
  if (!isRuntimeShaderSupported()) return

  val height = refractionHeightPx.fastCoerceAtLeast(0.0001f)
  if (padding > 0f) {
    padding = physicsLensPadding(padding, height)
  }

  val count = plan.vertCount.coerceIn(3, PhysicsMaxRingVertices)
  for (i in 0 until count * 2) {
    scratch.verts[i] = plan.verts[i] * scopeFactor
  }
  for (i in count * 2 until scratch.verts.size) {
    scratch.verts[i] = 0f
  }
  // Il riquadro fuori dal quale lo shader esce subito (3.0), allargato di quanto la sagoma puo' sporgere
  // dal proprio anello (l'erosione) e dell'antialias.
  val margin = (plan.soften + MaskAntialiasPx) * scopeFactor + 2f
  val bx0 = plan.bounds.left * scopeFactor - margin
  val by0 = plan.bounds.top * scopeFactor - margin
  val bx1 = plan.bounds.right * scopeFactor + margin
  val by1 = plan.bounds.bottom * scopeFactor + margin
  val smoothPx = PolyNormalSmooth.toPx() * scopeFactor
  val smooth = smoothPx * smoothPx
  // La fascia della goccia: la sagoma a riposo e quanto il contorno se ne puo' allontanare, piu' la
  // corda dell'anello e un pixel di margine. Negativa fuori dalla goccia: nessuna scorciatoia.
  val rest = plan.dropRest
  val restFrame = rest?.frame
  val restRadii = rest?.cornerRadii
  val reach = if (rest != null) (plan.dropReach + DropReachMarginPx) * scopeFactor else -1f

  val currentPadding = padding
  val chroma = dispersionUniform(chromaticAberration)
  if (chroma > 0f) {
    runtimeShaderEffect("FluidPhysicsPolyDispersion", PolyMorphDispersionShaderString, "content") {
      setFloatUniform("offset", -currentPadding, -currentPadding)
      setFloatUniform("vertCount", count.toFloat())
      setFloatUniform("verts", scratch.verts)
      setFloatUniform("bbox", bx0, by0, bx1, by1)
      setFloatUniform("normalSmooth", smooth)
      setDropBand(restFrame, restRadii, reach, scopeFactor)
      setFloatUniform("soften", plan.soften * scopeFactor)
      setFloatUniform("refractionHeight", height)
      setFloatUniform("refractionAmount", -refractionAmountPx)
      setFloatUniform("depthEffect", depthEffectUniform(depthEffect))
      setFloatUniform("magnify", magnify)
      setFloatUniform(
        "fieldCenter",
        plan.bounds.center.x * scopeFactor,
        plan.bounds.center.y * scopeFactor,
      )
      setFloatUniform(
        "fieldHalfSize",
        plan.bounds.width / 2f * scopeFactor,
        plan.bounds.height / 2f * scopeFactor,
      )
      setFloatUniform("chromaticAberration", chroma)
      setFloatUniform("aa", MaskAntialiasPx)
      setColorUniform("tintColor", tintInShader)
    }
    return
  }
  runtimeShaderEffect("FluidPhysicsPoly", PolyMorphRefractionShaderString, "content") {
    setFloatUniform("offset", -currentPadding, -currentPadding)
    setFloatUniform("vertCount", count.toFloat())
    setFloatUniform("verts", scratch.verts)
    setFloatUniform("bbox", bx0, by0, bx1, by1)
    setFloatUniform("normalSmooth", smooth)
    setDropBand(restFrame, restRadii, reach, scopeFactor)
    setFloatUniform("soften", plan.soften * scopeFactor)
    setFloatUniform("refractionHeight", height)
    setFloatUniform("refractionAmount", -refractionAmountPx)
    setFloatUniform("depthEffect", depthEffectUniform(depthEffect))
    setFloatUniform("magnify", magnify)
    setFloatUniform(
      "fieldCenter",
      plan.bounds.center.x * scopeFactor,
      plan.bounds.center.y * scopeFactor,
    )
    setFloatUniform("aa", MaskAntialiasPx)
    setColorUniform("tintColor", tintInShader)
  }
}

/** Le uniform della fascia della goccia: vedi `PhysicsDropBandBlock`. */
private fun RuntimeShader.setDropBand(frame: Rect?, radii: FluidCornerRadii?, reach: Float, scopeFactor: Float) {
  if (frame == null || radii == null || reach < 0f) {
    setFloatUniform("restCenter", 0f, 0f)
    setFloatUniform("restHalfSize", 0f, 0f)
    setFloatUniform("restRadii", 0f, 0f, 0f, 0f)
    setFloatUniform("dropReach", -1f)
    return
  }
  setFloatUniform("restCenter", frame.center.x * scopeFactor, frame.center.y * scopeFactor)
  setFloatUniform("restHalfSize", frame.width / 2f * scopeFactor, frame.height / 2f * scopeFactor)
  setFloatUniform(
    "restRadii",
    radii.topLeft * scopeFactor,
    radii.topRight * scopeFactor,
    radii.bottomRight * scopeFactor,
    radii.bottomLeft * scopeFactor,
  )
  setFloatUniform("dropReach", reach)
}

/**
 * Il margine della fascia della goccia oltre lo scarto massimo dei suoi vertici, in pixel di layout:
 * la corda dell'anello sull'arco (meno di un quarto di pixel) e un pixel per gli arrotondamenti.
 */
internal const val DropReachMarginPx = 1.25f

/** La lente per sagoma libera con la profondità come interruttore: vedi l'overload a peso sopra. */
internal fun BackdropEffectScope.polyMorphLens(
  plan: PhysicsRenderPlan,
  scopeFactor: Float,
  scratch: PhysicsUniformScratch,
  refractionHeightPx: Float,
  refractionAmountPx: Float,
  depthEffect: Boolean,
  tintInShader: Color,
) {
  polyMorphLens(
    plan, scopeFactor, scratch, refractionHeightPx, refractionAmountPx, depthEffect.asDepthWeight(), tintInShader,
  )
}

// ----------------------------------------------------------------------------------------------------------
// Il materiale nuovo (4.0, F1B.1): Fluid-physics disegnato dal campo di `glass/field`
// ----------------------------------------------------------------------------------------------------------
//
// A `Full`, dove il materiale nuovo può esistere (`resolvePhysicsGlass`), le due lenti qui sopra non si
// chiamano: la sagoma la disegna lo stesso corpo di `glassSurface` (`GlassBody8`, `GlassBodyRing`), con la
// stessa ricetta. Qui c'è la traduzione, tutta pura: dal piano del motore ai pezzi del campo, dal materiale del
// viaggio alla ricetta, e i due insieme negli ingressi del disegno. Le scene e le tracce del banco le scrivono
// queste stesse funzioni (`test/.../trace/`), quindi ciò che si guarda sul PC è ciò che l'engine imposta.

/** Su quale distanza la normale di un anello si media fra i lati vicini: vedi [PolyNormalSmooth]. */
internal const val PhysicsRingNormalSmoothDp: Float = 4f

/**
 * Il lato corto su cui una superficie fisica chiede la ricetta, in pixel di layout.
 *
 * La ricetta di `glassSurface` dipende dalla taglia solo attraverso il lato corto (banda della lente, cupola,
 * crescita dei grandi, velo scuro dei grandi), e un campo ha **una** ricetta per tutti i suoi pezzi: qui è quella
 * del pezzo col lato corto più grande. Per i tasti di una barra, che sono alti uguali, è la ricetta di ognuno; per
 * una lastra sola è la sua. Per la goccia è la sagoma a riposo che insegue, non il contorno che oscilla: la
 * ricetta non trema con la gelatina, e all'arrivo è quella della lastra ferma.
 */
internal fun physicsRecipeShortPx(plan: PhysicsRenderPlan): Float {
  plan.dropRest?.let { return it.frame.minDimension }
  if (plan.mode == PlanModePoly) return plan.bounds.minDimension
  var widest = 0f
  for (i in 0 until plan.pieceCount.coerceIn(0, PhysicsMaxPieces)) {
    widest = max(widest, 2f * min(plan.pieceRects[i * 4 + 2], plan.pieceRects[i * 4 + 3]))
  }
  return widest
}

/** Il lato corto su cui una forma ferma chiederebbe la ricetta, in pixel di layout: la regola di [physicsRecipeShortPx]. */
internal fun physicsFormShortPx(form: FluidForm): Float = when (form) {
  is FluidForm.Group -> form.pieces.maxOf { it.frame.minDimension }
  else -> form.frame.minDimension
}

/**
 * Sotto questa velocità dei lati (dp al secondo) un pezzo del piano flottante è fermo per il materiale: vedi
 * [physicsPlaneMotion].
 */
internal const val PhysicsPlaneStillDpPerSecond: Float = 40f

/** Da questa velocità dei lati in su il materiale è tutto quello in viaggio: vedi [physicsPlaneMotion]. */
internal const val PhysicsPlaneMovingDpPerSecond: Float = 300f

/** In quanti millisecondi dalla partenza il materiale in viaggio si accende: vedi [physicsPlaneMotion]. */
internal const val PhysicsPlaneMotionRiseMs: Float = 40f

/**
 * Quanto un campo del piano flottante si sta muovendo, 0..1: il peso del materiale **in viaggio** (`glassTravelRecipe`,
 * la scelta B di Alessio, «un po' limpido») per i viaggi di `GlassPlaneJourney` (F3.3). È l'equivalente di
 * `LiquidDrop.lens` per una sagoma che non ha una goccia.
 *
 * Viene dalla velocità del lato più veloce ([speedDpPerSecond]): pieno sopra [PhysicsPlaneMovingDpPerSecond], zero sotto
 * [PhysicsPlaneStillDpPerSecond]. Con la molla del piano (300 ms) il vetro torna smerigliato da ~110 ms, cioè negli ultimi
 * istanti in cui la sagoma si vede ancora muovere: è il «limpido in viaggio, smerigliato negli ultimi 100–150 ms» di R4 B1
 * (media). Alla partenza una molla da ferma ha velocità zero e al fotogramma dopo è già veloce: la salita in
 * [PhysicsPlaneMotionRiseMs] ([elapsedMs], il tempo da quando il contenitore si muove, che **non** si azzera a
 * un'interruzione) tiene la mescola senza un salto al primo fotogramma.
 */
internal fun physicsPlaneMotion(speedDpPerSecond: Float, elapsedMs: Float): Float {
  if (!speedDpPerSecond.isFinite() || !elapsedMs.isFinite()) return 0f
  val moving = liquidSmoothstep(PhysicsPlaneStillDpPerSecond, PhysicsPlaneMovingDpPerSecond, speedDpPerSecond)
  return moving * liquidSmoothstep(0f, PhysicsPlaneMotionRiseMs, elapsedMs)
}

/** Quanto ci mette il velo di una superficie che viaggia a passare tutto da quello dei piccoli a quello dei grandi. */
internal const val PhysicsLargeVeilSeconds: Float = 0.3f

/**
 * Il passo più lungo che [PhysicsLargeVeil] accetta fra due disegni dello stesso viaggio: un fotogramma perso conta
 * come un fotogramma a 30 Hz, non come il tempo passato. Il primo disegno di un viaggio non fa passi (vedi
 * [PhysicsLargeVeil]).
 */
internal const val PhysicsLargeVeilMaxStepSeconds: Float = 1f / 30f

/**
 * Il peso del velo dei grandi che una superficie fisica mostra (F1B.2, sessione sul tablet dopo F1B.1, riga 14): sul
 * lato scuro un tasto ha il velo dei piccoli e un pannello quello dei grandi, più profondo di 33 livelli su 255 sul
 * fondo scuro (`GlassLiquidVeils.DarkLighter` e `DarkLarge`). Il peso seguiva il lato corto di ogni fotogramma, e la
 * molla che apre un menu gli fa attraversare la fascia dei due veli (48–96 dp) in due o tre fotogrammi: sul tablet il
 * tasto grigio diventava il pannello scuro a −6 e −22 livelli, a +92…+141 ms. Nessuna funzione della taglia o del
 * progresso lo può spalmare: la forma cambia quasi tutta in una decina di fotogrammi.
 *
 * Qui il peso è uno stato che va **verso quello della forma d'arrivo** ([target]) a passo costante, tutto il passaggio
 * in [PhysicsLargeVeilSeconds]: parte con la forma e arriva prima che la forma si posi (un menu si apre in ~450 ms,
 * si chiude in ~430), quindi al passaggio di consegne con la lastra ferma (o col tasto che torna) è già quello della
 * lastra. Fra due forme della stessa famiglia di taglia (i tasti della barra, un tasto che diventa due) non si muove.
 * Al primo disegno parte dal peso della forma di partenza ([origin]): la superficie che nasce col viaggio prende il
 * posto di un vetro fermo con il suo velo.
 *
 * **Il tempo parte col viaggio** (giro di correzione di F1B.2, dal test di parità di F1B.6): quando la meta cambia
 * (una superficie ferma che parte, un viaggio che cambia strada) quel disegno non fa passi, e il tempo si conta da
 * lì. Prima il primo disegno del viaggio, che arriva dopo la pausa della superficie ferma, faceva il passo massimo
 * ([PhysicsLargeVeilMaxStepSeconds]): sul tema scuro l'11% della strada fra i due veli, ~3–4 livelli a schermo, nel
 * fotogramma in cui la sagoma è ancora quella ferma. Ora il primo fotogramma del viaggio è la superficie ferma.
 *
 * Il tempo è quello del disegno, passato da chi chiama: l'engine il `System.nanoTime` del disegno, il banco
 * l'istante del fotogramma.
 */
internal class PhysicsLargeVeil {
  private var shown = Float.NaN
  private var goal = Float.NaN
  private var lastNanos = 0L

  /** Il peso da disegnare adesso, 0..1. */
  fun next(origin: Float, target: Float, nowNanos: Long): Float {
    val wanted = clampGlassUnit(if (target.isFinite()) target else 0f)
    if (!shown.isFinite()) {
      shown = clampGlassUnit(if (origin.isFinite()) origin else wanted)
      goal = wanted
      lastNanos = nowNanos
      return shown
    }
    if (wanted != goal) {
      // Un viaggio che parte (o cambia meta): il tempo si azzera qui, e questo disegno resta quello di prima.
      goal = wanted
      lastNanos = nowNanos
      return shown
    }
    val dt = ((nowNanos - lastNanos).coerceAtLeast(0L) / 1_000_000_000f).coerceAtMost(PhysicsLargeVeilMaxStepSeconds)
    lastNanos = nowNanos
    val step = dt / PhysicsLargeVeilSeconds
    shown = if (goal > shown) min(goal, shown + step) else max(goal, shown - step)
    return shown
  }

  /**
   * Fermo su [value], subito (giro di correzione unico di F1B, rilievi A1, C R2 e D 8): una superficie a riposo ha il
   * velo della sua forma. Una superficie ferma non si ridisegna, quindi un velo che a riposo «cammina ancora» resta a
   * metà finché qualcosa non ridisegna: dopo un salto (`snapTo`, il movimento ridotto) il pannello restava col velo del
   * tasto. Nei viaggi normali il cammino arriva prima della posa ([PhysicsLargeVeilSeconds]), quindi qui non c'è scatto.
   */
  fun settle(value: Float, nowNanos: Long): Float {
    shown = clampGlassUnit(if (value.isFinite()) value else 0f)
    goal = shown
    lastNanos = nowNanos
    return shown
  }

  /** Dimentica: il prossimo disegno riparte dalla forma di partenza. */
  fun reset() {
    shown = Float.NaN
    goal = Float.NaN
  }
}

/**
 * Di quanto il progresso di una guida deve scendere sotto l'arrivo perché il gesto conti come un ritorno, e salire sopra
 * la partenza perché conti come una riapertura: l'oltrepasso della molla d'apertura torna verso l'1 scendendo, il
 * sottopasso di quella di chiusura (`FluidMotion.dropClose`, ζ 0,72: 3,8% sotto lo zero) torna verso lo 0 salendo, e
 * l'uno e l'altro, rientrando, restano entro l'1%. Vedi [PhysicsDriveHeading].
 */
internal const val PhysicsDriveReturnMargin: Float = 0.02f

/** Lo spostamento minimo del progresso fra due disegni che dice un verso. */
internal const val PhysicsDriveHeadingEpsilon: Float = 0.0005f

/**
 * **Dove va il gesto** di una guida esterna (giro di correzione unico di F1B; rilievo 1 del critico A, R2 del critico C).
 * Una guida è tasto → pannello per tutta la vita del menu: aprendo il progresso sale, richiudendo scende, e i capi non
 * cambiano. Il velo dei grandi mirava al pannello anche nel ritorno, e sul tablet, in scuro, il tasto ripreso restava col
 * velo del pannello per ~330 ms da fermo e tornava grigio in un fotogramma (−31 livelli su «Ordina», −33 su «altro»).
 *
 * Il verso è quello del progresso: sale, sopra la partenza di più di [PhysicsDriveReturnMargin] → verso l'arrivo; scende,
 * sotto l'arrivo di più dello stesso margine → verso la partenza; fermo → quello di prima. L'oltrepasso che torna all'1
 * non è un ritorno, e il sottopasso della chiusura che risale allo 0 non è una riapertura: la prima stesura contava come
 * riapertura ogni salita, e sul tablet, in scuro, la molla della chiusura che rientra da sotto lo zero (~+420…+600 ms
 * dal dito) riportava il velo verso il pannello per metà strada, −15 livelli sul tasto ormai fermo, poi +17 in un
 * fotogramma alla posa, su «Ordina» e su «altro», tre chiusure su tre. Un annullo a metà è un ritorno; una riapertura
 * durante il ritorno torna verso l'arrivo.
 */
internal class PhysicsDriveHeading {
  private var last = Float.NaN

  /** Vero se adesso il gesto va verso l'arrivo (`to`), falso se torna alla partenza (`from`). */
  var towardEnd: Boolean = true
    private set

  fun update(progress: Float): Boolean {
    if (last.isFinite() && progress.isFinite()) {
      if (progress > last + PhysicsDriveHeadingEpsilon && progress > PhysicsDriveReturnMargin) {
        towardEnd = true
      } else if (progress < last - PhysicsDriveHeadingEpsilon && progress < 1f - PhysicsDriveReturnMargin) {
        towardEnd = false
      }
    }
    if (progress.isFinite()) last = progress
    return towardEnd
  }

  /** A un capo, fermi: da lì il gesto può solo ripartire verso l'altro. */
  fun restAt(progress: Float) {
    last = progress
    towardEnd = progress < 0.5f
  }
}

/**
 * I pezzi del piano di Fluid-physics come li riceve il campo ([GlassFieldPlan]), nello spazio di chi disegna.
 *
 * Tre cose separano i due piani, e sono il motivo per cui questa funzione esiste:
 *  - i **raggi** e il **raccordo** sono quelli che il campo vede ([PhysicsRenderPlan.fieldRadii],
 *    [PhysicsRenderPlan.fieldSmooth]), cioè la regola forma → piano di `glassSurface`: a riposo una lastra fisica
 *    ha la sagoma della lastra ferma, pixel per pixel;
 *  - il **raggio di fusione** è quello del collo ([PhysicsRenderPlan.fusion]): zero a riposo, dove due pezzi
 *    distinti sono separati del tutto. Nei viaggi di `morphTo` il collo vive nel tempo e il raccordo è quello di
 *    [physicsTimedNeckBlend] (F1B.9); nelle guide esterne e nei piani costruiti a mano è ancora il raggio del gruppo
 *    per il peso del progresso ([physicsNeckBlend]);
 *  - le lunghezze passano per [scale] (pixel di chi disegna per pixel di layout: la frazione di risoluzione della
 *    cattura).
 */
internal fun physicsFieldPlan(
  plan: PhysicsRenderPlan,
  scale: Float,
  out: GlassFieldPlan,
  /**
   * L'esponente della vita del collo nel tempo. Non finito (di serie): quello del piano ([PhysicsRenderPlan.neckPinch]:
   * [PhysicsNeckPinchExponent], lo stesso per i viaggi di `morphTo` e per il piano flottante: un collo solo per tutto
   * l'engine, 2026-11-16). Un numero lo scavalca: lo fanno le varianti delle tavole di gusto di F3.3.
   */
  neckPinch: Float = Float.NaN,
): GlassFieldPlan {
  out.clear()
  val count = plan.pieceCount.coerceIn(0, min(PhysicsMaxPieces, out.pieces))
  val pinch = if (neckPinch.isFinite()) neckPinch else plan.neckPinch
  val timed = physicsNeckIsTimed(plan.fusion)
  val neck = if (timed) physicsNeckDecode(plan.fusion) else -1f
  val fusion = if (timed) 0f else plan.fusion.coerceIn(0f, 1f)
  for (i in 0 until count) {
    val at = i * 4
    out.add(
      soft = if (i == 0) 0f else physicsPieceSoft(plan, i) * scale,
      centerX = plan.pieceRects[at] * scale,
      centerY = plan.pieceRects[at + 1] * scale,
      halfWidth = plan.pieceRects[at + 2] * scale,
      halfHeight = plan.pieceRects[at + 3] * scale,
      topLeft = plan.fieldRadii[at] * scale,
      topRight = plan.fieldRadii[at + 1] * scale,
      bottomRight = plan.fieldRadii[at + 2] * scale,
      bottomLeft = plan.fieldRadii[at + 3] * scale,
      blend = when {
        i == 0 -> 0f
        // Il piano flottante (F3.2c): le unioni hanno sempre il collo pieno, i pezzi distinti quello dell'orologio.
        plan.planeNeck -> physicsPlaneNeckBlend(plan, i, neck, pinch) * scale
        timed -> physicsTimedNeckBlend(plan, i, neck, pinch) * scale
        else -> physicsNeckBlend(plan, i) * fusion * scale
      },
      smoothing = plan.fieldSmooth[i],
    )
  }
  if (plan.paired && timed && count > 2 && physicsPairsReady()) {
    physicsPairPlan(plan, scale, neck, pinch, out)
  }
  return out
}

/**
 * R40 · E2 · Falso se il compilatore del dispositivo ha rifiutato il programma a coppie, o se la leva di misura lo spegne:
 * un gruppo `restFused` torna alla fusione uno alla volta, che dipende dall'ordine dei pezzi. Lo chiedono il campo e
 * l'ordine dei viaggi (`needsPairs`), con la stessa risposta: con due risposte diverse la sagoma scatta alla partenza e
 * alla posa. La prima domanda può compilare: si fa solo per un gruppo che lo userebbe.
 */
internal fun physicsPairsReady(): Boolean =
  GlassCostLevers.pairs && !GlassFieldHealth.refused(GlassShaderSources.BodyPairs8)

/**
 * R40 · E-280 · [physicsPairsReady] per chi non disegna: l'ordine di un viaggio. Il programma a coppie serve solo al
 * materiale nuovo ([FluidPhysicsState.drawnLiquid]): col vetro di prima, o a un livello più basso, non lo si fa compilare e
 * il viaggio tiene l'ordine della lista.
 *
 * Senza ancora una superficie (una guida accesa nella stessa composizione) non si sa, e si va per posto solo se il programma è
 * **già** accettato. Nel dubbio la lista: col programma accettato la sagoma è la stessa in ogni ordine, senza è la sola che
 * alla posa coincide con la forma ferma. Il contrario perdeva un ponte di colpo, se il rifiuto arrivava a viaggio partito.
 */
internal fun physicsPairsOrder(drawnLiquid: Boolean?): Boolean = when (drawnLiquid) {
  true -> physicsPairsReady()
  false -> false
  null -> GlassCostLevers.pairs && GlassFieldHealth.knownAccepted(GlassShaderSources.BodyPairs8)
}

/** I raggi di coppia di un gruppo `restFused` con tre pezzi o più ([GlassFieldPlan.paired]), nello spazio di chi disegna. */
private fun physicsPairPlan(plan: PhysicsRenderPlan, scale: Float, neck: Float, pinch: Float, out: GlassFieldPlan) {
  var reach = 0f
  for (i in 1 until out.count) for (j in 0 until i) {
    val at = glassPairIndex(i, j)
    val blend = physicsPairNeckBlend(plan, i, j, neck, pinch) * scale
    val wide = physicsPairWide(plan, i, j, blend, scale)
    out.pairBlend[at] = blend
    out.pairWide[at] = wide
    reach = max(reach, wide)
  }
  if (plan.pairFold > 0f) {
    // Finche' la fusione uno alla volta pesa, l'uscita anticipata del nucleo deve lasciar passare anche i suoi raggi.
    for (i in 1 until out.count) {
      val quarter = if (out.soft[i] > 0f) 0.5f * min(out.rects[i * 4 + 2], out.rects[i * 4 + 3]) else 0f
      reach = max(reach, max(max(out.blend[i], out.soft[i]), quarter))
    }
  }
  out.paired = true
  out.pairReach = reach
  out.pairFold = plan.pairFold
}

/**
 * Il raggio di fusione del pezzo [index] col già fuso, per il materiale nuovo, prima del peso del collo
 * ([PhysicsRenderPlan.fusion]), in pixel di layout (giro di correzione unico di F1B, rilievo 3 del critico A). Dopo
 * F1B.9 vale per il collo che segue il **progresso** (guide esterne, piani costruiti a mano); i viaggi di `morphTo`
 * usano [physicsTimedNeckBlend].
 *
 * Il vetro di prima spegne il ponte con la compenetrazione misurata **sul raggio di fusione** (`effectiveBlendRadius`):
 * due pezzi che si compenetrano di più di quel raggio si uniscono netti, e ai capi di una fusione (pezzi coincidenti)
 * non resta l'alone di k/4 di uno smooth minimum. Ma il ponte serve proprio lì: un tasto che diventa due è, per quasi
 * tutto il viaggio, due cerchi che si compenetrano, e con il ponte spento la sagoma aveva due cuspidi a V, poi due
 * cerchi staccati in un fotogramma («due monete che scivolano», sul tablet in (a) e in (c)).
 *
 * Qui il raccordo resta finché c'è una V da raccordare, con due tetti che tengono via l'alone:
 *  - **i fianchi**: due pezzi che si compenetrano di meno della somma dei raggi dei loro capi si toccano coi capi
 *    arrotondati, e la V c'è (due cerchi: fino a coincidere); oltre, i loro fianchi dritti coincidono, non c'è una V e un
 *    raccordo gonfierebbe il fianco comune di un quarto del suo raggio. Il raccordo si spegne nell'ultimo quarto di quella
 *    compenetrazione;
 *  - **i centri**: mai più di metà della distanza fra i centri. Dove i due campi differiscono di più del raggio di fusione
 *    lo smooth minimum non gonfia niente, e sugli archi lontani dalla V differiscono quanto i centri sono lontani: così
 *    l'alone sta solo nella V, e due pezzi che coincidono (la fine di ogni riunione) non ne hanno.
 * Fra pezzi staccati è il raggio del gruppo, come prima.
 */
internal fun physicsNeckBlend(plan: PhysicsRenderPlan, index: Int): Float {
  val nominal = plan.nominalBlend
  if (!(nominal > 0f)) return 0f
  val at = index * 4
  var blend = nominal
  for (j in 0 until index) {
    val bt = j * 4
    val dx = abs(plan.pieceRects[at] - plan.pieceRects[bt])
    val dy = abs(plan.pieceRects[at + 1] - plan.pieceRects[bt + 1])
    val depth = -max(dx - (plan.pieceRects[at + 2] + plan.pieceRects[bt + 2]), dy - (plan.pieceRects[at + 3] + plan.pieceRects[bt + 3]))
    if (!(depth > 0f)) continue
    val ends = physicsPieceCorner(plan, index) + physicsPieceCorner(plan, j)
    val flanks = if (ends > 0f) 1f - liquidSmoothstep(0.75f * ends, ends, depth) else 0f
    blend = min(blend, min(nominal * flanks, 0.5f * hypot(dx, dy)))
  }
  return blend
}

/** Il raggio d'angolo medio del pezzo [index] nel campo, in pixel di layout: quanto sono tondi i suoi capi. */
private fun physicsPieceCorner(plan: PhysicsRenderPlan, index: Int): Float {
  val at = index * 4
  return (plan.fieldRadii[at] + plan.fieldRadii[at + 1] + plan.fieldRadii[at + 2] + plan.fieldRadii[at + 3]) / 4f
}

/**
 * Il raggio su cui il pezzo [index] pesa normale e centro col già fuso (`pieceSoft`, F1B.2), in pixel di layout: il
 * suo raggio di fusione **nominale** (non quello del collo di adesso) per quanto si sovrappone ai pezzi che lo
 * precedono. Zero fra pezzi che non si toccano, cioè a riposo e alle due estremità di ogni viaggio fra tasti.
 *
 * Perché: in viaggio il collo nasce e muore col progresso ([PhysicsRenderPlan.fusion]), e verso l'arrivo di un gruppo
 * che diventa un menu i tre pezzi si coprono quasi del tutto con il collo già spento. Lì l'unione netta sceglie a
 * scatto di quale pezzo è un punto, e normale e centro saltano da uno all'altro: la lente mostrava due righe
 * verticali per 3–4 fotogrammi (`moto/f1b/gruppo-diventa-menu/gruppo-diventa-menu-cuciture.png`). Con questo raggio
 * la lente vede i pezzi sovrapposti come una lente sola; la sagoma non cambia.
 *
 * La sovrapposizione è quella dei riquadri: quanto entrano l'uno nell'altro lungo l'asse dove entrano meno, sul
 * raggio nominale, addolcita. Continua nel tempo, perché lo è la geometria.
 */
internal fun physicsPieceSoft(plan: PhysicsRenderPlan, index: Int): Float {
  // Il raggio chiesto, non quello effettivo: dove i pezzi si compenetrano il varco spegne il secondo, ed è proprio lì
  // che normale e centro vanno pesati.
  val nominal = plan.nominalBlend
  if (!(nominal > 0f)) return 0f
  val at = index * 4
  var overlap = 0f
  for (j in 0 until index) {
    val bt = j * 4
    val gapX = abs(plan.pieceRects[at] - plan.pieceRects[bt]) - (plan.pieceRects[at + 2] + plan.pieceRects[bt + 2])
    val gapY = abs(plan.pieceRects[at + 1] - plan.pieceRects[bt + 1]) - (plan.pieceRects[at + 3] + plan.pieceRects[bt + 3])
    val depth = -max(gapX, gapY)
    if (depth > 0f) overlap = max(overlap, (depth / nominal).coerceIn(0f, 1f))
  }
  return nominal * overlap * overlap * (3f - 2f * overlap)
}

/**
 * L'anello del piano di Fluid-physics come lo riceve il nucleo ad anello, nello spazio della cattura.
 *
 * @param scale pixel della cattura per pixel di layout.
 * @param density pixel della cattura per dp.
 * @param bandOuter fin dove la distanza deve essere vera fuori dalla sagoma, in pixel della cattura.
 * @param bandInner lo stesso dentro: almeno quanto il corpo legge accanto al contorno.
 */
internal fun physicsRingField(
  plan: PhysicsRenderPlan,
  scale: Float,
  density: Float,
  bandOuter: Float,
  bandInner: Float,
  out: GlassRingField,
): GlassRingField {
  val count = plan.vertCount.coerceIn(0, GlassFieldRingVertices)
  out.count = count
  for (i in 0 until count * 2) out.verts[i] = plan.verts[i] * scale
  // Le caselle oltre il conteggio non si leggono, ma lo uniform va mandato per intero: niente residui.
  for (i in count * 2 until out.verts.size) out.verts[i] = 0f
  val bounds = plan.bounds
  val soften = plan.soften * scale
  // L'erosione del campo allarga la sagoma di `soften`: il riquadro la deve contenere.
  val margin = soften + bandOuter
  out.bbox[0] = bounds.left * scale - margin
  out.bbox[1] = bounds.top * scale - margin
  out.bbox[2] = bounds.right * scale + margin
  out.bbox[3] = bounds.bottom * scale + margin
  val smoothPx = PhysicsRingNormalSmoothDp * density
  out.normalSmooth = smoothPx * smoothPx
  out.soften = soften
  out.centerX = bounds.center.x * scale
  out.centerY = bounds.center.y * scale
  out.bandOuter = bandOuter
  out.bandInner = bandInner
  val rest = plan.dropRest
  if (rest == null) {
    out.restCenterX = 0f
    out.restCenterY = 0f
    out.restHalfWidth = 0f
    out.restHalfHeight = 0f
    out.restRadii.fill(0f)
    out.restSmooth = 0f
    out.restBlend = 0f
    out.dropReach = -1f
  } else {
    val f = rest.frame
    val half = f.minDimension / 2f
    out.restCenterX = f.center.x * scale
    out.restCenterY = f.center.y * scale
    out.restHalfWidth = f.width / 2f * scale
    out.restHalfHeight = f.height / 2f * scale
    // La lastra a riposo come la vede il campo (F1B.2): gli stessi raggi e lo stesso raccordo del nucleo a lastre
    // che la sostituirà (`buildRestPlan`), non i nominali ad arco di cerchio. È la sagoma su cui l'anello si posa
    // (`RoundedRectPerimeter.setField`), quella della scorciatoia della fascia e quella verso cui va il campo.
    val smoothing = if (rest.smoothing.isFinite()) rest.smoothing else 0f
    val g = glassSlabGeometry(
      width = f.width,
      height = f.height,
      topLeft = rest.cornerRadii.topLeft,
      topRight = rest.cornerRadii.topRight,
      bottomRight = rest.cornerRadii.bottomRight,
      bottomLeft = rest.cornerRadii.bottomLeft,
      smoothing = smoothing,
      continuous = smoothing > 0f,
      small = glassSlabIsSmall(f.maxDimension),
      out = out.restGeometry,
    )
    out.restRadii[0] = g.topLeft.coerceIn(0f, half) * scale
    out.restRadii[1] = g.topRight.coerceIn(0f, half) * scale
    out.restRadii[2] = g.bottomRight.coerceIn(0f, half) * scale
    out.restRadii[3] = g.bottomLeft.coerceIn(0f, half) * scale
    out.restSmooth = g.smoothing
    out.restBlend = plan.dropSettle
    out.dropReach = (plan.dropReach + DropReachMarginPx) * scale
  }
  return out
}

/**
 * La lente della goccia deformata (4.0, la nascita del menu contestuale, [FluidDropWarp]): sopra la ricetta in viaggio,
 * l'ingrandimento ([FluidDropWarp.magnify], il `magnify` del corpo, se piu' grande di quello del profilo) e la limpidezza
 * ([FluidDropWarp.clarity], la mescola verso il nitido) della goccia di Apple a 67–117 ms (B1 b). Scrive [recipe] sul
 * posto. Senza deformazione non tocca niente, al bit; con lei cambiano solo uniform: niente catture ne' passate.
 */
internal fun physicsDropLensRecipe(recipe: GlassRecipe, warp: FluidDropWarp?): GlassRecipe {
  if (warp == null) return recipe
  if (warp.magnify > recipe.magnify) recipe.magnify = warp.magnify
  val clear = clampGlassUnit(warp.clarity) * clampGlassUnit(recipe.materialize)
  if (clear > 0f) {
    recipe.mix = recipe.mix + (1f - recipe.mix) * clear
    // La goccia limpida e' una lente, non un pannello smerigliato: il velo si dirada con lei e torna con lei. La pellicola
    // resta: nel contestuale porta anche il nero dello sfondo (la finestra campiona la pagina cruda), e senza la goccia
    // si accendeva piu' chiara del menu che diventa (provato sul banco, giro di correzione del 2026-11-19).
    recipe.veilColor = recipe.veilColor.copy(alpha = recipe.veilColor.alpha * (1f - clear))
  }
  return recipe
}

/** Sopra questa lente in moto (`LiquidDrop.lens`) il campo della goccia è tutto anello: vedi [physicsDropSettle]. */
internal const val DropSettleLensFrom: Float = 0.05f

/** Sotto questa lente in moto il campo è tutto lastra: la soglia di quiete della goccia (`LiquidDrop.QuietLens`). */
internal const val DropSettleLensTo: Float = 0.002f

/** Sopra questo scarto dalla sagoma a riposo, in dp, il campo è tutto anello. */
internal const val DropSettleReachFromDp: Float = 2.5f

/** Sotto questo scarto il contorno sta già sulla lastra: lo scarto non trattiene più il campo. */
internal const val DropSettleReachToDp: Float = 0.25f

/**
 * Quanto il campo di una goccia è già quello della lastra che la sostituirà (F1B.2, `restBlend` di
 * `GlassFieldKernelRing`): zero in volo, uno quando si posa.
 *
 * Perché: la goccia si posa cambiando nucleo, dall'anello alla lastra, e i due nuclei danno la stessa sagoma ma non
 * lo stesso campo dentro: la normale dell'anello è la media delle normali dei lati, quella della lastra è allargata
 * negli angoli. Il riflesso la legge, e alla posa del menu negli angoli c'era uno scalino fino a 74 livelli su 255
 * (63 anche con gli angoli dell'anello sul contorno della lastra). Questo peso porta il campo dall'uno all'altro
 * mentre la goccia si calma, così al cambio di nucleo non resta niente da cambiare.
 *
 * È il prodotto di due rampe sullo stesso stato che decide la posa: la lente in moto ([lens], che decresce in modo
 * esponenziale) e lo scarto del contorno dalla sagoma a riposo ([reachDp]), tutte e due **in scala logaritmica**,
 * cioè lineari nel tempo per una coda che si smorza: il passaggio dura una decina di fotogrammi (a 60 Hz) invece di
 * uno. Lo scarto tiene il peso a zero finché la goccia è ancora deformata: la gelatina in volo resta quella di
 * sempre, e il contorno si sposta verso la lastra di meno di mezzo pixel. Senza stato: si legge dal fotogramma.
 */
internal fun physicsDropSettle(lens: Float, reachDp: Float): Float {
  fun logRamp(value: Float, from: Float, to: Float): Float {
    if (!value.isFinite()) return 0f
    if (value <= to) return 1f
    if (value >= from) return 0f
    return (ln(from / value) / ln(from / to)).coerceIn(0f, 1f)
  }
  return logRamp(lens, DropSettleLensFrom, DropSettleLensTo) * logRamp(reachDp, DropSettleReachFromDp, DropSettleReachToDp)
}

/** Gli appoggi di [physicsLiquidRecipe]: la ricetta del capo d'arrivo (che è anche il risultato) e quella di partenza. */
internal class PhysicsLiquidRecipes {
  val to = GlassRecipe()
  val from = GlassRecipe()

  /** La ricetta dell'altro lato quando il lato è a metà (F2.3b, `glassRecipe(scratch)`). */
  val side = GlassRecipe()

  /** R6-C3d · La ricetta senza misura mentre una prima lettura tardiva entra (`glassRecipe(firstReading)`): nasce quando serve. */
  var firstReading: GlassRecipe? = null
}

private val NeutralPlaneFilm = GlassTint(Color.Transparent, Color.Transparent, Color.Transparent, GlassTintMode.Neutral)

/**
 * La ricetta del materiale nuovo per una superficie fisica in un fotogramma: **quella di `glassSurface`** per lo
 * stesso ruolo, la stessa ottica, la stessa taglia e lo stesso lato, più ciò che è del viaggio.
 *
 *  - l'**ottica** è quella mescolata fra partenza e arrivo ([PhysicsMaterialSource], la stessa aritmetica
 *    `a + (b − a) · f` di sempre): ai due capi è l'ottica del capo, alla lettera;
 *  - la **tinta** di partenza e quella d'arrivo danno due ricette, mescolate campo per campo ([lerpGlassRecipe]):
 *    una pellicola dipinta com'è (`Fixed`) prende il posto del velo, una tinta di Apple (`Colored`) gli sta
 *    sopra, e fra le due il viaggio scivola senza un fotogramma in cui il velo scatta;
 *  - la **frangia** è un peso ([PhysicsMaterial.dispersion]), non l'interruttore dell'ottica: un tasto con la
 *    frangia che diventa un pannello senza la perde lungo il viaggio;
 *  - il materiale **in viaggio** ([glassTravelRecipe]) al peso [motion]: a zero niente cambia;
 *  - il **carattere del viaggio** del piano flottante ([glassJourneyRecipe], F3.9, agganciato da F3.10) al livello
 *    [journeyLight]: luce, alone e smerigliatura del cambio di contesto. A zero (menu, Fluid-physics fuori dal piano,
 *    campi per lente, partenza e arrivo) niente cambia, al bit.
 *
 * Con [motion] e [journeyLight] a zero, senza partenza, è `glassRecipe` e basta: lo prova `PhysicsLiquidRecipeTest`.
 *
 * @param shortDp il lato corto in dp ([physicsRecipeShortPx] per la densità dello schermo).
 * @param motion quanto la sagoma si muove, 0..1 (`LiquidDrop.lens`: zero esatto a goccia posata).
 */
internal fun physicsLiquidRecipe(
  role: GlassRole,
  material: PhysicsMaterial,
  shortDp: Float,
  darkSide: Boolean,
  amount: Float,
  quality: Float,
  press: Float,
  tint: GlassTint,
  tintFrom: GlassTint?,
  tintBlend: Float,
  nested: Boolean,
  motion: Float,
  profile: GlassLiquidProfile = GlassLiquidProfile.Default,
  scratch: PhysicsLiquidRecipes = PhysicsLiquidRecipes(),
  /** Il peso del velo dei grandi ([PhysicsLargeVeil]); non finito = dalla taglia [shortDp], come una lastra ferma. */
  largeVeil: Float = Float.NaN,
  /** Ciò che lo sfondo chiede al materiale (F2.3b), come in `GlassLiquidSurface`; null = il lato del tema. */
  adaptive: GlassAdaptiveMaterial? = null,
  /**
   * Vero se [tintFrom] è la pellicola **fissa del lato del tema** di un grande a riposo (F2.3b: la finestra del pop-up,
   * pannello più la sua quota di scrim): vale sul lato del tema, e via via che il grande scurisce verso l'altro lato
   * ([adaptive], `darkness`) lascia il posto alla ricetta adattiva di [tint]. Senza, una pellicola fissa chiara si
   * dipingerebbe uguale su tutti e due i lati, e il corpo di un pop-up sopra il nero resterebbe chiaro (136 su 255 sul
   * tablet) mentre il suo testo è già passato al bianco. Falso (di serie): [tintFrom] com'è, per i viaggi dei menu.
   */
  restingFilmYields: Boolean = false,
  /**
   * Il cursore dell'utente (`LocalFluidGlassPreference`, giro di correzione di F2), lo stesso che riceve la lastra
   * ferma: muove diffusione e velo di tutte e due le ricette del viaggio. Senza, a cursore non di serie un menu si
   * apriva col vetro di serie da un tasto che non lo era, e alla posa cambiava. Di serie a metà corsa, dove non tocca
   * niente.
   */
  preference: Float = FluidGlassPreference.Default,
  /**
   * La variante del vetro (F3.2c, piano 3.6): [GlassLiquidVariant.Clear] è il limpido vero della ricetta (la mescola a
   * nitido col raggio che resta, lo scurimento, niente velo né adattività), lo stesso di una lastra ferma. Di serie
   * [GlassLiquidVariant.Regular], cioè la ricetta di prima, al bit. Un limpido con la lente scelta dall'app
   * ([GlassLiquidVariant.ownsLens], R40 · E1) non prende la lente in moto: la sua ricetta non dipende da [motion].
   */
  variant: GlassLiquidVariant = GlassLiquidVariant.Regular,
  /**
   * Il livello della luce del carattere del viaggio del piano flottante (F3.9, `PhysicsPlaneShape.journeyLight`), 0..1.
   * Zero (di serie) = nessun carattere: i menu e Fluid-physics fuori dal piano restano «un po' limpidi» (scelta B).
   */
  journeyLight: Float = 0f,
  /**
   * Il bagliore del dito che il viaggio del piano porta (F3.10, `PhysicsPlaneTouch.amount`), 0..1: porta l'alone del
   * carattere verso quello di Apple (F3.12b, `GlassLiquidJourney.glowWith`). Zero (di serie) = senza tocco. Conta solo
   * con [journeyLight] sopra zero.
   */
  journeyTouch: Float = 0f,
  /**
   * Il livello dell'alone del carattere del viaggio (F3.12c, `PhysicsPlaneShape.journeyGlow`), 0..1: sale con la luce e
   * si spegne prima. Di serie [journeyLight]: l'alone segue la luce, com'era fino a F3.12b, al bit.
   */
  journeyGlow: Float = journeyLight,
  /** Quanto il filo del bordo ha ceduto alla luce (CV-21, `PhysicsPlaneShape.journeyWire`), 0..1. Di serie [journeyLight]. */
  journeyWire: Float = journeyLight,
  accessibility: GlassMaterialAccessibility = GlassMaterialAccessibility.Default,
): GlassRecipe {
  fun fill(of: GlassTint, out: GlassRecipe): GlassRecipe {
    val mode = glassTintLiquidMode(of)
    return glassRecipe(
      role = role,
      widthDp = shortDp,
      heightDp = shortDp,
      darkSide = darkSide,
      variant = variant,
      optics = material.optics,
      intensity = amount,
      quality = quality,
      pressed = press,
      film = if (mode == GlassTintMode.Fixed) of.overlay else Color.Unspecified,
      tint = if (mode == GlassTintMode.Colored) of.overlay else Color.Unspecified,
      nested = nested,
      profile = profile,
      largeVeil = largeVeil,
      adaptive = adaptive,
      preference = preference,
      out = out,
      scratch = scratch.side,
      accessibility = accessibility,
      filmCeiling = of.darkCeiling,
      firstReading = if (adaptive != null && adaptive.measured && adaptive.measureShare < 1f) {
        scratch.firstReading ?: GlassRecipe().also { scratch.firstReading = it }
      } else {
        null
      },
    )
  }
  val recipe = fill(tint, scratch.to)
  val blend = clampGlassUnit(tintBlend)
  if (tintFrom != null && blend < 1f) {
    val away = if (restingFilmYields) physicsAwayFromThemeSide(adaptive, darkSide, profile.adaptive.darkCeiling) else 0f
    if (away > 0f && adaptive != null && glassTintLiquidMode(tintFrom) == GlassTintMode.Fixed) {
      // La pellicola fissa del lato del tema, letta col lato del tema (com'era prima di F2.3b, al bit a lato del tema)...
      val darkness = adaptive.darkness
      adaptive.darkness = if (darkSide) 1f else 0f
      fill(tintFrom, scratch.from)
      adaptive.darkness = darkness
      // ...che cede alla ricetta adattiva di adesso quanto il grande si è allontanato dal lato del tema.
      lerpGlassRecipe(scratch.from, recipe, away, scratch.from)
    } else {
      fill(tintFrom, scratch.from)
    }
    lerpGlassRecipe(scratch.from, recipe, blend, recipe)
  }
  recipe.dispersion = if (quality > 0.75f) GlassLiquidDispersion * clampGlassUnit(material.dispersion) else 0f
  // R40 · E1: la lente che l'app ha scelto per il suo limpido è la stessa in viaggio e da ferma.
  if (!variant.ownsLens) glassTravelRecipe(recipe, profile.travel, motion, quality)
  if (accessibility.reduceTransparency || accessibility.contrast > 0f || accessibility.receded) return recipe
  // Dopo il vetro in viaggio, e prima della comparsa per lente (che il chiamante applica dopo): in un campo per lente
  // il livello è zero e il carattere non tocca niente. Il lato corto dà la geometria dell'alone (F3.12b).
  return glassJourneyRecipe(
    recipe, profile.journey, journeyLight, darkSide, variant, shortDp = shortDp, finger = journeyTouch,
    glowLevel = journeyGlow, wireLevel = journeyWire,
  )
}

/**
 * Il bagliore che una superficie fisica disegna in un fotogramma: quello della sua pressione ([press] per [glowWeight],
 * col dito [finger] in pixel del nodo) o la **luce del dito** del piano flottante ([touch], F3.10), il più forte dei due.
 * Il riempimento del dito porta il `glowFill` della ricetta verso la sagoma intera, sul posto. Restituisce il centro in
 * [out] (`x`, `y`, non finiti = il centro della sagoma) e la forza. Pura, salvo la ricetta.
 */
internal fun physicsLiquidGlow(
  press: Float,
  glowWeight: Float,
  finger: androidx.compose.ui.geometry.Offset?,
  bounds: Rect,
  touch: PhysicsPlaneTouch?,
  recipe: GlassRecipe,
  out: FloatArray,
): Float {
  val own = clampGlassUnit(press) * glowWeight
  val carried = touch?.amount?.takeIf { it.isFinite() }?.let(::clampGlassUnit) ?: 0f
  if (touch != null && carried > own) {
    out[0] = touch.x
    out[1] = touch.y
    val fill = if (touch.fill.isFinite()) clampGlassUnit(touch.fill) else 0f
    recipe.glowFill = recipe.glowFill + (1f - recipe.glowFill) * fill
    return carried
  }
  out[0] = if (finger != null) bounds.left + finger.x else Float.NaN
  out[1] = if (finger != null) bounds.top + finger.y else Float.NaN
  return own
}

/**
 * Quanto la pellicola fissa del lato del tema di un grande a riposo deve cedere alla ricetta adattiva, 0..1 (F2.3b).
 *
 * Sul tema chiaro: quanto il grande ha scurito ([adaptive], `darkness`). Sul tema scuro un grande non schiarisce, quindi
 * il lato resta pieno, ma sopra uno sfondo chiaro deve prendere il soffitto del velo dei grandi ([ceiling]): la pellicola
 * cede quanto la parte chiara dello sfondo (`lightLevel`) sale oltre il soffitto, fino al bianco. Sopra la pagina scura del
 * tema resta zero, cioè la pellicola di prima al bit. Zero anche senza una misura.
 */
internal fun physicsAwayFromThemeSide(adaptive: GlassAdaptiveMaterial?, darkSide: Boolean, ceiling: Float): Float {
  val d = adaptive?.darkness ?: return 0f
  if (!d.isFinite()) return 0f
  val side = clampGlassUnit(d)
  if (!darkSide) return side
  val light = adaptive.lightLevel
  val under = if (adaptive.measured && light.isFinite() && ceiling < 1f) {
    clampGlassUnit((light - ceiling) / (1f - ceiling))
  } else {
    0f
  }
  return maxOf(1f - side, under)
}

/** Cresce i pezzi attorno al centro comune mantenendo le bande ottiche nelle unità della cattura. */
internal fun growPhysicsField(inputs: GlassDrawInputs, center: Offset, growth: Float) {
  if (growth == 1f) return
  fun x(value: Float) = center.x + (value - center.x) * growth
  fun y(value: Float) = center.y + (value - center.y) * growth
  if (inputs.kernel == GlassBodyKernel.Ring) {
    val ring = inputs.ring
    for (i in 0 until ring.count) {
      ring.verts[2 * i] = x(ring.verts[2 * i])
      ring.verts[2 * i + 1] = y(ring.verts[2 * i + 1])
    }
    val margin = ring.bandOuter
    ring.bbox[0] = x(ring.bbox[0] + margin) - margin
    ring.bbox[1] = y(ring.bbox[1] + margin) - margin
    ring.bbox[2] = x(ring.bbox[2] - margin) + margin
    ring.bbox[3] = y(ring.bbox[3] - margin) + margin
    ring.soften *= growth
    ring.restCenterX = x(ring.restCenterX)
    ring.restCenterY = y(ring.restCenterY)
    ring.restHalfWidth *= growth
    ring.restHalfHeight *= growth
    for (i in ring.restRadii.indices) ring.restRadii[i] *= growth
    if (ring.dropReach >= 0f) ring.dropReach *= growth
  } else {
    inputs.body.grow(center.x, center.y, growth)
  }
}

/**
 * Gli ingressi del disegno di una superficie fisica col materiale nuovo: il piano del motore e la ricetta,
 * insieme, **nelle unità di chi li riceve** ([GlassDrawInputs]).
 *
 * La luce sta **sempre nel corpo** (`lightInBody`), ferma o in viaggio, lastra o anello: il corpo compone filo,
 * riflesso e bagliore sulla sagoma di quel fotogramma, ponti compresi. Una superficie fisica ferma è così lo
 * stesso programma con gli stessi uniform del primo fotogramma del suo viaggio: fra le due non c'è niente che
 * possa scattare. (La prima stesura teneva la luce sul nodo da ferma, come `glassSurface`: sul banco quei due
 * disegni, che il palco non ritaglia sulla sagoma, lasciavano sul contorno un anello di un pixel diverso dal
 * viaggio.) Contro una `glassSurface` la differenza è dentro due livelli su 255, e sul pixel di contorno la
 * chiude il **ritaglio emulato** ([GlassDrawInputs.nodeClip]).
 *
 * @param scale pixel della cattura per pixel di layout.
 * @param screenDensity pixel dello schermo per dp.
 * @param paddingPx il margine della cattura, in pixel suoi, già intero: quello fisso del viaggio.
 * @param touchX con [touchY], il dito in pixel di layout (non finito = il centro della sagoma).
 */
internal fun physicsLiquidInputs(
  plan: PhysicsRenderPlan,
  recipe: GlassRecipe,
  scale: Float,
  screenDensity: Float,
  paddingPx: Float,
  glowAmount: Float = 0f,
  touchX: Float = Float.NaN,
  touchY: Float = Float.NaN,
  /** Il ritaglio emulato ([GlassDrawInputs.nodeClip]); falso solo dalla manopola di diagnosi `travelclip=off`. */
  nodeClip: Boolean = true,
  out: GlassDrawInputs = GlassDrawInputs(GlassFieldMaxPieces),
  /** L'esponente della vita del collo: vedi [physicsFieldPlan] (non finito: quello del piano). */
  neckPinch: Float = Float.NaN,
): GlassDrawInputs {
  val captureDensity = screenDensity * scale
  out.setBodyMaterial(recipe, captureDensity, paddingPx)
  val bounds = plan.bounds
  val finger = touchX.isFinite() && touchY.isFinite()
  out.setLightMaterial(
    recipe = recipe,
    density = screenDensity,
    glowAmount = glowAmount,
    glowCenterX = if (finger) touchX.coerceIn(bounds.left, max(bounds.left, bounds.right)) else bounds.center.x,
    glowCenterY = if (finger) touchY.coerceIn(bounds.top, max(bounds.top, bounds.bottom)) else bounds.center.y,
    glowRadius = bounds.maxDimension,
  )
  out.setBodyLight(recipe, captureDensity, scale)
  // L'ombra in corpo (F1B.2): quella della maschera a riposo di una lastra di questa taglia. È ciò che fa sparire
  // l'ombra a parte di Fluid-physics sotto il materiale nuovo.
  out.setBodyShadow(recipe, screenDensity, scale)
  if (plan.mode == PlanModePoly) {
    out.kernel = GlassBodyKernel.Ring
    out.lightInBody = true
    // Dentro, la distanza deve essere vera fin dove il corpo la legge: la banda della lente, l'ombreggiatura, e
    // la luce (filo, riga chiara, rientro del riflesso: `GlassLightBlock` esce oltre questa profondità).
    val light = out.bodyRimWidth * 4f + out.bodyReflexDepth + 2f
    val inner = max(max(out.thickness, out.bodyShadeDepth), light) + out.aa + 1f
    // Fuori, la distanza deve essere vera solo fin dove arriva il **contatto** (giro di correzione di F1B.2): è la sola
    // parte dell'ombra che la legge. L'ambiente legge la maschera del nucleo (per l'anello il rettangolo sostituto), e
    // oltre la fascia il nucleo dà una distanza per difetto senza il ciclo sui lati. Con la fascia a tutta l'ombra
    // (~85 dp per un pannello) il ciclo girava su circa quattro volte i pixel di F1B.1, e il menu a goccia costava il
    // triplo di GPU sul tablet.
    val outer = out.shadowContactReach + out.aa + 1f
    physicsRingField(plan, scale, captureDensity, bandOuter = outer, bandInner = inner, out = out.ring)
    out.body.clear()
    // Il margine d'angolo del ritaglio emulato: un anello non ne ha. Una goccia che si posa prende quello della lastra
    // che la sostituirà, con lo stesso peso del campo (F1B.2): senza, all'ultimo fotogramma ad anello i pixel del
    // contorno negli angoli restavano fino a 20 livelli diversi dal primo a lastra.
    val ring = out.ring
    out.nodeClipCorner = if (ring.dropReach >= 0f && ring.restBlend > 0f) {
      val widest = max(max(ring.restRadii[0], ring.restRadii[1]), max(ring.restRadii[2], ring.restRadii[3]))
      glassNodeClipCorner(widest, ring.restSmooth) * ring.restBlend
    } else {
      0f
    }
  } else {
    out.lightInBody = true
    physicsFieldPlan(plan, scale, out.body, neckPinch)
    // Un gruppo `restFused` con tre pezzi o più ha un raggio per coppia (R40 · E2); tutti gli altri il nucleo di sempre.
    out.kernel = if (out.body.paired) GlassBodyKernel.Pairs else GlassBodyKernel.Eight
    // La terza correzione di Haze (R3 cap. 2, F3.3): l'ottica non viene dalla taglia del layer. La ricetta è già quella
    // del pezzo col lato corto più grande ([physicsRecipeShortPx]), mai quella del palco; ma in un campo con pezzi di
    // taglie diverse (un tasto che entra in un pannello) la banda della lente e quella dell'ombreggiatura di un pannello
    // superano mezzo lato corto del tasto, e sul suo asse le bande dei due lati si incontrano: la normale salta lì.
    // Il contratto del corpo (`thickness`, `bodyShadeDepth`: «mai oltre mezzo lato corto del pezzo più piccolo») lo
    // garantisce qui. Con pezzi uguali, o uno solo, non tocca niente: la ricetta tiene già la banda dentro mezzo lato.
    var smallest = Float.POSITIVE_INFINITY
    for (i in 0 until min(plan.pieceCount, GlassFieldMaxPieces)) {
      smallest = min(smallest, min(plan.pieceRects[i * 4 + 2], plan.pieceRects[i * 4 + 3]) * scale)
    }
    if (smallest.isFinite() && smallest > 0f) {
      out.thickness = min(out.thickness, smallest)
      out.bodyShadeDepth = min(out.bodyShadeDepth, smallest)
    }
    // Il margine d'angolo del ritaglio emulato: quello del pezzo che ne chiede di più.
    var corner = 0f
    for (i in 0 until min(plan.pieceCount, GlassFieldMaxPieces)) {
      val at = i * 4
      val widest =
        max(max(plan.fieldRadii[at], plan.fieldRadii[at + 1]), max(plan.fieldRadii[at + 2], plan.fieldRadii[at + 3]))
      corner = max(corner, glassNodeClipCorner(widest * scale, plan.fieldSmooth[i]))
    }
    out.nodeClipCorner = corner
  }
  out.light.clear()
  // Il ritaglio hardware di una superficie fisica è il rettangolo del nodo: la sagoma la ritaglia il corpo, che
  // emula anche l'antialias del ritaglio che una lastra ha dal suo nodo.
  out.clipScale = 1f
  out.nodeClip = nodeClip
  return out
}

/**
 * Lo stato di una superficie fisica disegnata dal materiale nuovo: ciò che `fluidPhysicsSurface` ricorda fra
 * una composizione e l'altra, e le due lambda che dà al nodo. È il gemello di `GlassLiquidSurface` per una
 * sagoma che può viaggiare.
 *
 * Tutto ciò che cambia per fotogramma (intensità, miscele, qualità, pressione, e la sagoma, che sta nello stato)
 * si legge **in disegno**: uno stato letto negli effetti rifà la sola catena, senza ricomporre.
 *
 * Il **margine della cattura** si decide qui, una volta ([paddingDp]): non dipende dalla taglia della sagoma,
 * quindi un viaggio non rifà la cattura a ogni fotogramma.
 */
@Stable
internal class PhysicsLiquidSurface(
  private val state: FluidPhysicsState,
  private val role: GlassRole,
  private val material: PhysicsMaterialSource,
  private val darkSide: Boolean,
  private val screenDensity: Float,
  private val tint: GlassTint,
  private val tintFrom: GlassTint?,
  private val pressState: FluidPressState?,
  private val glowWeight: Float,
  private val profile: GlassLiquidProfile,
  private val intensity: () -> Float,
  private val tintBlend: () -> Float,
  private val opticsBlend: () -> Float,
  private val quality: () -> Float,
  private val layoutWidth: () -> Float,
  private val onPanel: () -> Boolean,
  /** L'istante del disegno, in nanosecondi: il velo dei grandi cammina col tempo ([PhysicsLargeVeil]). */
  private val clock: () -> Long = System::nanoTime,
  /**
   * Ciò che lo sfondo chiede al materiale (4.0, F2.3b: i menu che scuriscono), come in `GlassLiquidSurface`: riempie il
   * contenitore che riceve sapendo se la sagoma è annidata, e lo restituisce, o null (il lato [darkSide]). Letto negli
   * effetti, che le letture animate rifanno.
   */
  private val adaptive: ((out: GlassAdaptiveMaterial, nested: Boolean) -> GlassAdaptiveMaterial?)? = null,
  /** Vedi `physicsLiquidRecipe(restingFilmYields)`: solo la finestra del pop-up. */
  private val restingFilmYields: Boolean = false,
  /**
   * Il cursore dell'utente (`LocalFluidGlassPreference`), come in `GlassLiquidSurface`: vedi
   * `physicsLiquidRecipe(preference)`. Fisso per la vita della superficie, perché decide anche il margine
   * ([paddingDp]): chi lo legge in composizione la rifà quando cambia, come `glassSurface`.
   */
  private val preference: Float = FluidGlassPreference.Default,
  /** La variante del vetro: vedi `physicsLiquidRecipe(variant)`. Fissa per la vita della superficie. */
  private val variant: GlassLiquidVariant = GlassLiquidVariant.Regular,
  /**
   * Vero per un campo del **palco del piano flottante** (F3.10): la superficie porta il carattere del viaggio
   * (`PhysicsPlaneShape.journeyLight`), e il margine della cattura è quello del carattere al colmo (`glassTravelPaddingDp`
   * con `journey`), deciso una volta per tutta la sua vita (invariante 1). Falso (di serie): menu, Fluid-physics fuori
   * dal piano e i grappoli fermi del contenitore, al bit come prima.
   */
  private val planeJourney: Boolean = false,
  private val accessibility: () -> GlassMaterialAccessibility = { GlassMaterialAccessibility.Default },
  private val reducedMotion: Boolean = false,
) {

  private val adaptiveMaterial = GlassAdaptiveMaterial()
  private val materializeChannels = GlassMaterializeChannels()

  /**
   * Il margine della cattura per tutta la vita della superficie: vedi [glassTravelPaddingDp]. Il cursore dell'utente
   * moltiplica il raggio di sfocatura ([glassPreferenceFrost]), e il margine con lui, perché resti un tetto. Di serie
   * (e per ogni valore della vecchia metà colorata, F10.8c) il tetto vale uno e il margine è quello di serie al bit;
   * all'estremo trasparente segue [GlassLiquidPreference.frostClear] (F8.134), restando sempre un tetto per ogni taglia.
   */
  val paddingDp: Float = glassTravelPaddingDp(
    role, material.target, material.origin, profile, journey = if (planeJourney) profile.journey else null,
  ) * glassPreferenceFrost(preference, profile.preference)

  /** Il centro del bagliore di questo disegno: vedi [physicsLiquidGlow]. */
  private val glowAt = FloatArray(2)

  private val inputs = GlassDrawInputs(GlassFieldMaxPieces)
  private val recipes = PhysicsLiquidRecipes()
  private val chain = GlassBodyChain()
  private val largeVeil = PhysicsLargeVeil()
  private val driveHeading = PhysicsDriveHeading()

  /** Il peso del velo dei grandi dell'ultimo disegno (0..1, non finito prima del primo). Per i test. */
  internal var largeVeilShown: Float = Float.NaN
    private set

  private fun veilGain(form: FluidForm): Float = glassLiquidLargeVeilGain(physicsFormShortPx(form) / screenDensity)

  /**
   * Il peso del velo dei grandi per questo disegno ([now]: quello della taglia di adesso). Va verso quello della forma
   * a cui va **il gesto** a passo costante ([PhysicsLargeVeil], F1B.2), e a riposo è quello della forma ferma, subito
   * (giro di correzione unico di F1B):
   * - con una guida esterna (i menu, il modale, la pillola che diventa player) la meta è il capo verso cui va il
   *   progresso ([PhysicsDriveHeading]): richiudendo un menu il velo torna a quello del tasto, e a progresso esattamente
   *   0 o 1 (la molla del chiamante posata) è quello di quel capo;
   * - con `morphTo` la meta è la forma d'arrivo (un ritorno a metà la cambia), e a riposo, anche dopo un salto
   *   (`snapTo`, il movimento ridotto), è la forma ferma.
   */
  private fun largeVeilWeight(now: Float): Float {
    val t = clock()
    val drive = state.externalDriveNow()
    if (drive != null) {
      val from = veilGain(drive.from)
      val to = veilGain(drive.to)
      val p = drive.progress
      if (p == 0f || p == 1f) {
        driveHeading.restAt(p)
        return largeVeil.settle(if (p == 0f) from else to, t)
      }
      return largeVeil.next(origin = from, target = if (driveHeading.update(p)) to else from, nowNanos = t)
    }
    val target = state.journeyTargetNow() ?: return largeVeil.settle(now, t)
    val origin = state.journeyOriginNow()?.let(::veilGain) ?: now
    return largeVeil.next(origin = origin, target = veilGain(target), nowNanos = t)
  }

  // Il vetro annidato, come in `GlassLiquidSurface`: lo dice il nodo (o il fondo), al primo giro degli effetti. Lo legge
  // solo il corpo, qui negli effetti: un campo semplice. F7.29c (D5): fino a F7.29c c'era anche uno stato, che nessuno
  // leggeva e che gli effetti scrivevano nel disegno.
  private var nestedSeen = false

  private fun noteNesting(scope: BackdropEffectScope) {
    val panel = onPanel()
    nestedSeen = (scope as? GlassNestingScope)?.standsOnGlass == true || panel
  }

  /**
   * Riempie [inputs] per il fotogramma di adesso. Falso se non c'è niente da disegnare.
   *
   * @param scale pixel della cattura per pixel di layout (uno per chi disegna sul nodo).
   */
  private fun fill(scale: Float, nested: Boolean): Boolean {
    val amount = clampGlassUnit(intensity())
    if (amount <= 0.001f || !(scale > 0f) || !(screenDensity > 0f)) return false
    val plan = state.ensurePlan()
    val q = quality()
    val press = pressState?.progress ?: 0f
    // Il piano flottante (F3.2c) porta nella sua forma il vetro in viaggio e la comparsa per lente.
    val planeShape = state.planeShapeNow()
    // Il grappolo fermo con un pezzo premuto sceglie la ricetta sul lato corto a riposo (F6-c): la pressione è sagoma.
    val restShort = planeShape?.recipeShortPx
    val shortDp = (if (restShort != null && restShort.isFinite() && restShort > 0f) restShort else physicsRecipeShortPx(plan)) /
      screenDensity
    val large = largeVeilWeight(glassLiquidLargeVeilGain(shortDp))
    largeVeilShown = large
    val access = accessibility()
    val animatedJourney = planeJourney && !reducedMotion
    val recipe = physicsLiquidRecipe(
      role = role,
      material = material.at(opticsBlend()),
      shortDp = shortDp,
      darkSide = darkSide,
      amount = amount,
      quality = q,
      press = press,
      tint = if (planeShape?.slabFilms == null) tint else NeutralPlaneFilm,
      tintFrom = tintFrom,
      tintBlend = tintBlend(),
      nested = nested,
      // La lente in moto: zero esatto a goccia posata, quindi a riposo la ricetta è quella della lastra. Per il piano
      // flottante, la velocità dei suoi lati (`physicsPlaneMotion`): zero da fermi.
      motion = if (reducedMotion) 0f else planeShape?.motion ?: state.liquid.lens,
      profile = profile,
      scratch = recipes,
      largeVeil = large,
      adaptive = adaptive?.invoke(adaptiveMaterial, nested),
      restingFilmYields = restingFilmYields,
      preference = preference,
      variant = variant,
      // Il carattere del viaggio del piano (F3.10): solo sul palco, zero ovunque altrove.
      journeyLight = if (animatedJourney) planeShape?.journeyLight ?: 0f else 0f,
      // La luce del dito porta l'alone verso quello di Apple (F3.12b): lo stesso bagliore che `physicsLiquidGlow` disegna.
      journeyTouch = if (animatedJourney) planeShape?.touch?.amount ?: 0f else 0f,
      // L'alone ha la sua curva (F3.12c): sale con la luce e si spegne prima.
      journeyGlow = if (animatedJourney) planeShape?.journeyGlow ?: 0f else 0f,
      // Il filo cede piano e torna piano (CV-21).
      journeyWire = if (animatedJourney) planeShape?.journeyWire ?: 0f else 0f,
      accessibility = access,
    )
    // La lente della goccia deformata (la nascita del contestuale): solo uniform, e solo mentre la deformazione c'e'.
    if (!reducedMotion && !access.reduceTransparency) physicsDropLensRecipe(recipe, plan.dropWarp)
    // La comparsa per lente (F3.3): contorno, poi lente, col raggio di sfocatura che cresce con lei. A uno non tocca niente.
    if (planeShape != null && planeShape.materialize < 1f) {
      glassMaterializeRecipe(recipe, planeShape.materialize, materializeChannels, soft = planeShape.softMaterialize)
    }
    val bounds = plan.bounds
    // Il bagliore: quello della pressione di questa superficie, o la luce del dito che il palco porta (F3.10).
    val glow = physicsLiquidGlow(
      press = press,
      glowWeight = glowWeight,
      finger = pressState?.glow,
      bounds = bounds,
      touch = planeShape?.takeIf { planeJourney || it.resting }?.touch,
      recipe = recipe,
      out = glowAt,
    )
    physicsLiquidInputs(
      plan = plan,
      recipe = recipe,
      scale = scale,
      screenDensity = screenDensity,
      paddingPx = floor(max(paddingDp * screenDensity * scale, 0f)),
      glowAmount = glow,
      touchX = glowAt[0],
      touchY = glowAt[1],
      nodeClip = profile.travelNodeClip,
      out = inputs,
    )
    // Se la superficie riceve direttamente una pressione, il suo centro è quello della sagoma nel palco.
    // La matrice comune interroga anche anelli e gruppi; la luce in corpo percorre lo stesso campo.
    pressState?.let { state ->
      if (state.progress != 0f || state.lean != Offset.Zero || state.fingerSpeed != Offset.Zero) {
        val pose = state.gelPose(bounds.width, bounds.height, screenDensity)
        // F7.26h2: la punta (il rigonfiamento verso il dito) è in pixel di layout: nelle unità della cattura, come il
        // centro e la deriva qui sotto e come `glassSurface`. Con l'uscita ridotta (il campione separato, il gradino più
        // basso) era 2, 4 o 8 volte più grande del dovuto. A scala piena resta quella di prima, al bit.
        inputs.bodyGel = if (scale == 1f) pose else pose.copy(tip = pose.tip * scale)
        inputs.gelCenter = bounds.center * scale
        growPhysicsField(inputs, inputs.gelCenter, pose.growth)
        val margin = kotlin.math.ceil((bounds.maxDimension * fluidPressGrowth(state.feedback, bounds.width, bounds.height, screenDensity) * 0.5f +
          bounds.minDimension * 0.42f) * scale)
        inputs.paddingPx += margin
        inputs.bodyOffsetX -= margin + pose.drift.x * scale
        inputs.bodyOffsetY -= margin + pose.drift.y * scale
      } else {
        inputs.bodyGel = null
        inputs.gelCenter = Offset.Unspecified
      }
    }
    inputs.slabFilms = planeShape?.slabFilms
    inputs.materialAccessibility = access
    return true
  }

  /** `effects` di `drawBackdrop`: la catena del corpo, sulla cattura. */
  val effects: BackdropEffectScope.() -> Unit = {
    noteNesting(this)
    // L'intensità si legge per prima, anche a taglia ignota (giro di correzione di F1B.2, riga 17 del tablet: la barra
    // senza vetro nei ritorni). Dal giro di correzione unico la radice è chiusa nel nodo (`BackdropEffectsUpdates`: anche
    // il giro del disegno che porta la taglia è osservato); questa lettura resta, e costa una chiamata.
    intensity()
    if (size.isSpecified && size.width > 0f && size.height > 0f) {
      if (fill(scopeFactor(size.width, layoutWidth()), nestedSeen)) glassBody(inputs, chain)
    }
  }

  /**
   * `onDrawLight` di `drawBackdrop`: non disegna niente, perché la luce di una superficie fisica è nel corpo
   * ([physicsLiquidInputs]). C'è perché è da lei che il nodo sa di portare il materiale nuovo (il censimento di
   * `FluidGlassDiagnostics` e l'osservazione degli effetti in disegno).
   */
  val onDrawLight: DrawScope.() -> Unit = dev.antigravity.fluidengine.ui.glass.field.NativeGlassFinish
}
