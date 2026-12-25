/*
 * L'ombra del materiale `Liquid`: una ricetta, due modi di disegnarla.
 *
 *  - **a riposo** ([GlassShadowLayer], dentro [GlassShadowNode]): due maschere sfumate dal contorno del campo
 *    (contatto e ambiente), scavate sotto la sagoma, registrate una volta in un layer solo;
 *  - **in viaggio** ([GlassTravelShadowBlock], la maschera del nucleo, [GlassTravelShadowFunctionBlock]): la stessa
 *    ombra calcolata dentro lo shader del corpo, che in viaggio si riesegue comunque a ogni fotogramma. Da F1B.2 è
 *    la stessa sagoma sfocata delle maschere, in forma chiusa (riquadro sfocato meno gli angoli), non più la caduta
 *    di un bordo dritto sulla distanza.
 *
 * I due modi partono dagli stessi numeri ([GlassShadowSpec]) e dalla stessa legge di caduta
 * ([GlassShadowProfile]): ciò che li separa è misurato, e sta scritto in [GlassTravelShadowFunctionBlock].
 */
package dev.antigravity.fluidengine.ui.glass.field

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassLayerKind
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassNodeKind
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassNodeCensus
import dev.antigravity.fluidengine.ui.glass.backdrop.highlight.HighlightLayerMaxPx
import dev.antigravity.fluidengine.ui.glass.backdrop.highlight.layerResolutionScale
import dev.antigravity.fluidengine.ui.glass.backdrop.internal.blur
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.intellij.lang.annotations.Language

// ------------------------------------------------------------------------------------------------------------
// La legge di caduta, comune a riposo e viaggio
// ------------------------------------------------------------------------------------------------------------

/**
 * Da raggio di sfocatura a deviazione standard: `sigma = 0,57735 * raggio + 0,5`.
 *
 * Non è un numero di gusto: è il conto con cui la piattaforma traduce il raggio di un `BlurMaskFilter`
 * (`Blur::convertRadiusToSigma` di HWUI, lo stesso di Skia). La maschera a riposo lo subisce; lo shader in
 * viaggio lo ripete, perché le due ombre partano dallo stesso raggio e arrivino alla stessa larghezza.
 */
internal const val GlassShadowSigmaPerRadius: Float = 0.57735f

/** Il mezzo pixel che la piattaforma aggiunge a ogni sigma. Vedi [GlassShadowSigmaPerRadius]. */
internal const val GlassShadowSigmaFloor: Float = 0.5f

/**
 * Fin dove si disegna un'ombra oltre il proprio contorno, in deviazioni standard.
 *
 * A tre sigma una maschera gaussiana vale lo 0,13% del pieno: con un'ombra al 10% è un quarantesimo di
 * livello, e tagliarla lì (il riquadro del layer a riposo, l'uscita anticipata dello shader in viaggio) non si
 * vede. È anche dove la piattaforma taglia la maschera di un `BlurMaskFilter`.
 *
 * Scritto `3.0f` e non `3f` di proposito: entra nella sorgente AGSL come testo, e il lettore del banco
 * ricopia le cifre come sono scritte qui. Con `3f` il banco compilerebbe `3 * sigma` e l'engine
 * `3.0 * sigma`: due sorgenti diverse, e la sonda del banco non sarebbe più la copia della costante.
 */
internal const val GlassShadowReachSigmas: Float = 3.0f

/**
 * Sotto quest'alfa complessiva l'ombra non si disegna e non si registra: un quarto di livello su una pagina
 * bianca. Serve alla comparsa (`materialize` che parte da zero): i primi fotogrammi non pagano due maschere
 * per un'ombra che non si vede.
 */
internal const val GlassShadowMinAlpha: Float = 0.001f

/**
 * Di quanto può spostarsi il peso del contatto sul totale prima che le maschere si rifacciano.
 *
 * Le due maschere stanno in un layer solo, quindi il loro **rapporto** è registrato (vedi [GlassShadowLayer]).
 * Chi scala le due alfa insieme non lo cambia, ma il conto in virgola mobile sì, di un'unghia: senza una
 * soglia un'ombra che compare rifarebbe le maschere a ogni fotogramma. Un 255-esimo del totale è meno di
 * quanto distingue il layer, che è a 8 bit.
 */
internal const val GlassShadowWeightStep: Float = 1f / 255f

/**
 * La legge di caduta dell'ombra in Kotlin puro: gli specchi di `glassShadowSigma`, `glassShadowFall` e
 * `glassTravelShadow` di [GlassTravelShadowBlock], e i conti che il nodo a riposo fa con gli stessi numeri.
 *
 * Esiste perché riposo e viaggio sono due algoritmi (una maschera sfumata dalla piattaforma, una formula
 * nello shader) che devono dare la stessa ombra: l'unico modo di tenerli insieme è che partano dalle stesse
 * funzioni, e che quelle funzioni si possano provare su JVM.
 */
internal object GlassShadowProfile {

  /** La deviazione standard, in pixel, di una maschera sfumata con raggio [radius] (pixel). */
  fun sigma(radius: Float): Float = GlassShadowSigmaPerRadius * max(radius, 0f) + GlassShadowSigmaFloor

  /** L'inverso di [sigma]: il raggio che dà quella deviazione; zero se la deviazione è sotto il mezzo pixel. */
  fun radiusForSigma(sigma: Float): Float = max((sigma - GlassShadowSigmaFloor) / GlassShadowSigmaPerRadius, 0f)

  /**
   * Il raggio da usare in uno spazio rimpicciolito di [scale] perché l'ombra, riportata in scala, sia larga
   * come quella di raggio [radius] a piena risoluzione.
   *
   * Non è `radius * scale`: il mezzo pixel di [GlassShadowSigmaFloor] non scala con il resto. Serve in due
   * posti: al layer a riposo quando il tetto di 1024 px lo rimpicciolisce, e a chi riempie `shadowRadii`
   * quando la cattura del corpo è a risoluzione ridotta.
   */
  fun scaledRadius(radius: Float, scale: Float): Float = radiusForSigma(sigma(radius) * scale)

  /**
   * Quanto resta di una sagoma piena, a [x] pixel fuori dal suo contorno, dopo una sfocatura gaussiana di
   * deviazione [sigma]: un mezzo sul contorno, uno ben dentro, zero lontano. È `0,5 * erfc(x / (sigma * √2))`
   * con l'approssimazione 7.1.27 di Abramowitz e Stegun (errore sotto 0,0005: un ottavo di livello a piena
   * alfa, niente a un'alfa d'ombra), che non chiede `exp` allo shader.
   *
   * È esatto per un bordo dritto. Dove il contorno curva una maschera vera vale un poco meno (sotto di lei
   * c'è meno sagoma): è lo scarto fra riposo e viaggio, misurato in [GlassTravelShadowBlock].
   */
  fun fall(x: Float, sigma: Float): Float {
    val z = abs(x) / (sigma * 1.41421356f)
    var poly = 1f + z * (0.278393f + z * (0.230389f + z * (0.000972f + z * 0.078108f)))
    poly *= poly
    val tail = 0.5f / (poly * poly)
    return if (x >= 0f) tail else 1f - tail
  }

  /**
   * La quota dello scostamento che tocca al contatto: il rapporto fra i due raggi, mai oltre uno.
   *
   * Lo scostamento è uno solo ([GlassShadowSpec.offset], quello dell'ambiente) e il contatto ne prende la
   * parte che gli spetta per il suo raggio: è la stessa luce che allontana di più l'ombra più larga. Così
   * in viaggio le due componenti costano **una** valutazione del campo in più e non due (la distanza del
   * contatto si interpola fra quella del punto e quella del punto spostato), e riposo e viaggio non possono
   * avere due scostamenti diversi.
   */
  fun contactShare(contactRadius: Float, ambientRadius: Float): Float =
    if (ambientRadius > 0f) (contactRadius / ambientRadius).coerceIn(0f, 1f) else 1f

  /**
   * Fin dove arriva l'ombra oltre il contorno della sagoma, in pixel: oltre, lo shader esce senza valutare
   * il campo, e sotto `-reach` restituisce l'ombra piena.
   *
   * @param slide la lunghezza dello scostamento, in pixel.
   */
  fun reach(
    contactRadius: Float,
    ambientRadius: Float,
    contactAlpha: Float,
    ambientAlpha: Float,
    slide: Float,
  ): Float {
    val share = contactShare(contactRadius, ambientRadius)
    val contact = if (contactAlpha > 0f) GlassShadowReachSigmas * sigma(contactRadius) + share * slide else 0f
    val ambient = if (ambientAlpha > 0f) GlassShadowReachSigmas * sigma(ambientRadius) + slide else 0f
    return max(contact, ambient)
  }

  /**
   * `glassTravelShadow` senza il colore: l'alfa dell'ombra in un punto, **non scavata**.
   *
   * @param d la distanza con segno del punto dal contorno, in pixel.
   * @param seen la distanza con segno del punto spostato indietro di tutto lo scostamento (`p - shadowOffset`).
   */
  fun travel(
    d: Float,
    seen: Float,
    contactRadius: Float,
    ambientRadius: Float,
    contactAlpha: Float,
    ambientAlpha: Float,
    slide: Float,
  ): Float {
    val contact = max(contactAlpha, 0f)
    val ambient = max(ambientAlpha, 0f)
    if (contact + ambient <= 0f) return 0f
    val reach = reach(contactRadius, ambientRadius, contact, ambient, slide)
    if (d > reach) return 0f
    if (d < -reach) return min(contact + ambient, 1f)
    val share = contactShare(contactRadius, ambientRadius)
    val amount = contact * fall(d + (seen - d) * share, sigma(contactRadius)) +
      ambient * fall(seen, sigma(ambientRadius))
    return min(amount, 1f)
  }

  /**
   * `glassShadowBox`: un riquadro di mezza taglia [halfWidth] x [halfHeight], centrato nell'origine, pieno e sfocato
   * con una gaussiana di deviazione [sigma], nel punto ([relX], [relY]). Esatto: la gaussiana è separabile.
   */
  fun box(relX: Float, relY: Float, halfWidth: Float, halfHeight: Float, sigma: Float): Float =
    max(fall(relX - halfWidth, sigma) - fall(relX + halfWidth, sigma), 0f) *
      max(fall(relY - halfHeight, sigma) - fall(relY + halfHeight, sigma), 0f)

  /**
   * `glassShadowNotch`: ciò che un angolo di raggio [radius] (raccordo speso [spend]) toglie al riquadro sfocato,
   * come un punto della sua area nel suo baricentro. [tipX], [tipY] è il vertice dell'angolo, ([inwardX], [inwardY])
   * la diagonale che entra nel pezzo (componenti ±1).
   */
  fun notch(
    relX: Float,
    relY: Float,
    tipX: Float,
    tipY: Float,
    inwardX: Float,
    inwardY: Float,
    radius: Float,
    spend: Float,
    sigma: Float,
  ): Float {
    if (radius <= 0.0001f) return 0f
    val reach = GlassFieldGeometry.cornerReach(radius, spend)
    val t = GlassFieldGeometry.cornerPower(spend) - 2f
    val area = reach * reach * (GlassShadowNotchArea0 - t * (GlassShadowNotchArea1 - GlassShadowNotchArea2 * t))
    val along = reach * (GlassShadowNotchAt0 - t * (GlassShadowNotchAt1 - GlassShadowNotchAt2 * t))
    val vx = relX - (tipX + inwardX * along)
    val vy = relY - (tipY + inwardY * along)
    return area * exp(-(vx * vx + vy * vy) / (2f * sigma * sigma)) / (6.2831853f * sigma * sigma)
  }

  /**
   * `glassShadowPiece`: un pezzo del campo pieno e sfocato con deviazione [sigma], nel punto ([relX], [relY])
   * centrato sul pezzo: il riquadro sfocato ([box]) meno i quattro angoli ([notch]). I raggi seguono la regola del
   * nucleo ([GlassFieldGeometry.slab]): limitati a mezzo lato corto, col raccordo che il lato lascia spendere,
   * oppure, nel ramo largo, come sono e circolari.
   */
  fun piece(
    relX: Float,
    relY: Float,
    halfWidth: Float,
    halfHeight: Float,
    radii: FloatArray,
    radiiAt: Int,
    smoothing: Float,
    sigma: Float,
  ): Float {
    val box = box(relX, relY, halfWidth, halfHeight, sigma)
    if (box <= 0f) return 0f
    val minHalf = min(halfWidth, halfHeight)
    val wide = GlassFieldGeometry.isWide(halfWidth, halfHeight, radii, radiiAt)
    var notches = 0f
    for (k in 0 until 4) {
      val nominal = radii[radiiAt + k]
      val radius = if (wide) max(nominal, 0f) else nominal.coerceIn(0f, max(minHalf, 0f))
      val spend = if (wide) 0f else GlassFieldGeometry.effectiveSmoothing(radius, minHalf, smoothing)
      // Alto-sinistra, alto-destra, basso-destra, basso-sinistra.
      val sx = if (k == 1 || k == 2) 1f else -1f
      val sy = if (k >= 2) 1f else -1f
      notches += notch(relX, relY, sx * halfWidth, sy * halfHeight, -sx, -sy, radius, spend, sigma)
    }
    return max(box - notches, 0f)
  }

  /**
   * La parte «pezzi» di `glassShadowMask` del nucleo a otto ([GlassShadowMask8]), senza il collo: ogni pezzo con la
   * sua ombra meno la più grande delle parti comuni (riquadri) con i pezzi già contati. Pezzi separati: la somma;
   * pezzi uguali: uno solo. [rects] e [radii] come gli uniform (centro e mezza taglia; quattro raggi).
   */
  fun group(
    x: Float,
    y: Float,
    count: Int,
    rects: FloatArray,
    radii: FloatArray,
    smooth: FloatArray,
    sigma: Float,
  ): Float {
    var cover = 0f
    for (i in 0 until count) {
      val at = i * 4
      val own = piece(x - rects[at], y - rects[at + 1], rects[at + 2], rects[at + 3], radii, at, smooth[i], sigma)
      var overlap = 0f
      for (j in 0 until i) {
        val bt = j * 4
        val loX = max(rects[at] - rects[at + 2], rects[bt] - rects[bt + 2])
        val loY = max(rects[at + 1] - rects[at + 3], rects[bt + 1] - rects[bt + 3])
        val hiX = min(rects[at] + rects[at + 2], rects[bt] + rects[bt + 2])
        val hiY = min(rects[at + 1] + rects[at + 3], rects[bt + 1] + rects[bt + 3])
        if (hiX > loX && hiY > loY) {
          overlap = max(overlap, box(x - (loX + hiX) / 2f, y - (loY + hiY) / 2f, (hiX - loX) / 2f, (hiY - loY) / 2f, sigma))
        }
      }
      cover += max(own - overlap, 0f)
    }
    return cover.coerceIn(0f, 1f)
  }
}

// ------------------------------------------------------------------------------------------------------------
// In viaggio: i blocchi AGSL
// ------------------------------------------------------------------------------------------------------------

/**
 * Di quanta area un angolo arrotondato toglie al suo quadrato, in frazioni del semiasse al quadrato, e dove sta
 * il baricentro di ciò che toglie, in frazioni del semiasse dal vertice verso dentro: due polinomi in
 * `t = esponente − 2` della superellisse dell'angolo (2 è il cerchio: `1 − π/4` e `0,22337`). Ricavati per F1B.2
 * da una griglia fitta (`artifacts/liquid-glass/bench/f1b-2/ombra/angolo.py`): entro lo 0,5% fra `t` = 0 e 0,5,
 * cioè fino allo `smoothing` 0,6 di iOS, il solo che l'engine usa. I coefficienti negativi sono scritti positivi
 * e il segno sta nella formula, così il banco li ricopia senza un meno unario.
 */
internal const val GlassShadowNotchArea0: Float = 0.2146f

/** Vedi [GlassShadowNotchArea0]. */
internal const val GlassShadowNotchArea1: Float = 0.1414f

/** Vedi [GlassShadowNotchArea0]. */
internal const val GlassShadowNotchArea2: Float = 0.04348f

/** Vedi [GlassShadowNotchArea0]. */
internal const val GlassShadowNotchAt0: Float = 0.22337f

/** Vedi [GlassShadowNotchArea0]. */
internal const val GlassShadowNotchAt1: Float = 0.06966f

/** Vedi [GlassShadowNotchArea0]. */
internal const val GlassShadowNotchAt2: Float = 0.01552f

/**
 * La **legge** dell'ombra in viaggio del materiale `Liquid`, come blocco AGSL: gli uniform, la caduta e la sagoma
 * sfocata in forma chiusa di un pezzo del campo. È la prima delle tre parti dell'ombra in viaggio; le altre due
 * sono la maschera del nucleo ([GlassShadowMask1], [GlassShadowMask8], [GlassShadowMaskRing]) e la funzione che il
 * corpo chiama ([GlassTravelShadowFunctionBlock]). Il corpo le include in quest'ordine, dopo il nucleo.
 *
 * A riposo l'ombra sono due maschere sfumate in cache ([GlassShadowLayer]). In viaggio la sagoma cambia a ogni
 * fotogramma (un ponte fra due pezzi non ha un path) e rifare due maschere sfocate su CPU a quella cadenza non
 * sta nel fotogramma: l'ombra esce allora dal campo, dentro lo shader del corpo, che in viaggio si riesegue
 * comunque.
 *
 * ### uniform (piano 3.4)
 * - `float2 shadowOffset`: di quanto l'ombra d'**ambiente** è scostata dalla sagoma, in pixel dello spazio
 *   dello shader nel sistema del campo (y positiva = verso il basso). L'ombra in `p` è la sagoma vista da
 *   `p - shadowOffset`. Il **contatto** ne prende la quota `shadowRadii.x / shadowRadii.y`
 *   ([GlassShadowProfile.contactShare]);
 * - `float2 shadowRadii`: i raggi delle due componenti, in pixel dello spazio dello shader: `x` del contatto,
 *   `y` dell'ambiente. Sono **gli stessi numeri** del nodo a riposo (il raggio di sfocatura della maschera):
 *   la funzione li porta alla deviazione standard con il conto della piattaforma. Se la cattura è a
 *   risoluzione ridotta non basta moltiplicarli per la scala: li dà [GlassShadowProfile.scaledRadius];
 * - `float2 shadowAlphas`: 0..1, l'alfa di ogni componente **ben sotto la sagoma**: `x` contatto, `y`
 *   ambiente. Senza `materialize`, che applica il corpo;
 * - `layout(color) half4 shadowColor`: il colore dell'ombra, non premoltiplicato; la sua alfa moltiplica le
 *   due componenti.
 *
 * Uno uniform non impostato vale zero: con `shadowAlphas` a zero l'ombra esce subito e non disegna.
 *
 * ### La sagoma sfocata in forma chiusa (F1B.2)
 * La maschera a riposo è la sagoma piena sfocata con una gaussiana. Fino a F1B.1 lo shader la approssimava con
 * la caduta di un bordo **dritto** sulla distanza dal contorno: esatta lungo un lato lungo, troppo forte dove il
 * contorno curva e dove la lastra è piccola rispetto alla sfocatura (con l'ombra B di serie, raggio 34 dp:
 * 6 livelli sotto un tasto da 44 dp, 3 sotto un menu, su bianco). Ora un pezzo è il suo **riquadro sfocato**, che
 * è esatto e separabile (`glassShadowBox`: due differenze di caduta per asse), **meno i quattro angoli** che
 * l'arrotondamento toglie, ognuno come un punto della sua area nel suo baricentro (`glassShadowNotch`): sul banco
 * numerico entro 0,11 livelli dalla gaussiana vera, su tasto, capsula, menu e pannello
 * (`artifacts/liquid-glass/bench/f1b-2/ombra/studio3.py`). I raggi seguono la regola del nucleo: limitati a mezzo
 * lato corto col raccordo che il lato lascia spendere, oppure, nel ramo largo di `glassSlab`, come sono e
 * circolari.
 *
 * ### Le funzioni di servizio
 * `glassShadowSigma(radius)` e `glassShadowFall(x, sigma)` sono gli specchi di [GlassShadowProfile.sigma] e
 * [GlassShadowProfile.fall]; `glassShadowBox`, `glassShadowNotch` e `glassShadowPiece` di
 * [GlassShadowProfile.box], [GlassShadowProfile.notch] e [GlassShadowProfile.piece]. Chi tocca una formula qui
 * tocca la gemella là.
 */
@Language("AGSL")
internal const val GlassTravelShadowBlock = """
uniform float2 shadowOffset;
uniform float2 shadowRadii;
uniform float2 shadowAlphas;
layout(color) uniform half4 shadowColor;

float glassShadowSigma(float radius) {
    return $GlassShadowSigmaPerRadius * max(radius, 0.0) + $GlassShadowSigmaFloor;
}

float glassShadowFall(float x, float sigma) {
    float z = abs(x) / (sigma * 1.41421356);
    float poly = 1.0 + z * (0.278393 + z * (0.230389 + z * (0.000972 + z * 0.078108)));
    poly = poly * poly;
    float tail = 0.5 / (poly * poly);
    return x >= 0.0 ? tail : 1.0 - tail;
}

float glassShadowBox(float2 rel, float2 halfSize, float sigma) {
    return max(glassShadowFall(rel.x - halfSize.x, sigma) - glassShadowFall(rel.x + halfSize.x, sigma), 0.0)
        * max(glassShadowFall(rel.y - halfSize.y, sigma) - glassShadowFall(rel.y + halfSize.y, sigma), 0.0);
}

float glassShadowNotch(float2 rel, float2 tip, float2 inward, float radius, float spend, float sigma) {
    if (radius <= 0.0001) return 0.0;
    float s2 = spend * spend;
    float reach = radius * (1.0 + s2 * ($GlassCornerReachSquare + $GlassCornerReachCube * spend));
    float t = s2 * ($GlassCornerPowerSquare + $GlassCornerPowerCube * spend);
    float area = reach * reach * ($GlassShadowNotchArea0 - t * ($GlassShadowNotchArea1 - $GlassShadowNotchArea2 * t));
    float along = reach * ($GlassShadowNotchAt0 - t * ($GlassShadowNotchAt1 - $GlassShadowNotchAt2 * t));
    float2 v = rel - (tip + inward * along);
    return area * exp(-dot(v, v) / (2.0 * sigma * sigma)) / (6.2831853 * sigma * sigma);
}

float glassShadowSpend(float radius, float minHalf, float smoothing) {
    return radius > 0.0001 ? clamp(min(smoothing, minHalf / radius - 1.0), 0.0, 1.0) : 0.0;
}

float glassShadowPiece(float2 rel, float2 halfSize, float4 radii, float smoothing, float sigma) {
    float box = glassShadowBox(rel, halfSize, sigma);
    if (box <= 0.0) return 0.0;
    float minHalf = min(halfSize.x, halfSize.y);
    float4 r = clamp(radii, float4(0.0), float4(minHalf));
    float spend = smoothing;
    // Il ramo largo di `glassSlab`: un angolo oltre mezzo lato corto, se i raggi stanno nei lati, resta com'e'.
    if (max(max(radii.x, radii.y), max(radii.z, radii.w)) > minHalf * $GlassFieldWideSlack) {
        float2 room = halfSize * (2.0 * $GlassFieldWideSlack);
        if (max(radii.x + radii.y, radii.w + radii.z) <= room.x
            && max(radii.x + radii.w, radii.y + radii.z) <= room.y) {
            r = max(radii, float4(0.0));
            spend = 0.0;
        }
    }
    float notch = glassShadowNotch(rel, -halfSize, float2(1.0, 1.0), r.x, glassShadowSpend(r.x, minHalf, spend), sigma)
        + glassShadowNotch(rel, float2(halfSize.x, -halfSize.y), float2(-1.0, 1.0), r.y,
            glassShadowSpend(r.y, minHalf, spend), sigma)
        + glassShadowNotch(rel, halfSize, float2(-1.0, -1.0), r.z, glassShadowSpend(r.z, minHalf, spend), sigma)
        + glassShadowNotch(rel, float2(-halfSize.x, halfSize.y), float2(1.0, -1.0), r.w,
            glassShadowSpend(r.w, minHalf, spend), sigma);
    return max(box - notch, 0.0);
}"""

/**
 * La maschera dell'ombra di **una lastra** ([GlassFieldKernel1]): `float glassShadowMask(float2 q, float sigma,
 * out float seen)` è la sagoma piena sfocata con deviazione `sigma` nel punto `q` (0..1), e `seen` la distanza con
 * segno della sagoma in `q`. Va dopo [GlassTravelShadowBlock] e prima di [GlassTravelShadowFunctionBlock].
 */
@Language("AGSL")
internal const val GlassShadowMask1 = """
float glassShadowMask(float2 q, float sigma, out float seen) {
    seen = glassSlab(q - pieceRect[0].xy, pieceRect[0].zw, pieceRadii[0], pieceSmooth[0]).x;
    return glassShadowPiece(q - pieceRect[0].xy, pieceRect[0].zw, pieceRadii[0], pieceSmooth[0], sigma);
}"""

/** Il collo di una coppia di pezzi nell'ombra, per [GlassShadowMask8]. [GlassPairDraw] ne ha la copia in Kotlin. */
@Language("AGSL")
internal const val GlassShadowNeckBlock = """
float2 glassNeckPoint(float a, float b, float r, float c, float anchor) {
    float pa = a + r;
    float pb = b + r;
    float u = (pa * pa - pb * pb) / (4.0 * c);
    return float2(u, sqrt(max(pa * pa - (u + c) * (u + c), 0.0)) - anchor);
}

void glassNeckEdge(float2 p0, float2 p1, inout float2 first, inout float2 second) {
    float cr = p0.x * p1.y - p1.x * p0.y;
    first += float2(cr, (p0.y + p1.y) * cr);
    second += float2(p0.x * p0.x + p0.x * p1.x + p1.x * p1.x, p0.y * p0.y + p0.y * p1.y + p1.y * p1.y) * cr;
}

float glassShadowNeck(float2 q, float4 ri, float4 radI, float4 rj, float4 radJ, float k, float sigma) {
    // I due capi che si guardano, come li vede la CPU: l'asse dove i pezzi entrano meno, il raggio medio.
    float2 apart = abs(ri.xy - rj.xy) - (ri.zw + rj.zw);
    bool alongX = apart.x >= apart.y;
    float depth = -max(apart.x, apart.y);
    float rI = dot(clamp(radI, float4(0.0), float4(min(ri.z, ri.w))), float4(0.25));
    float rJ = dot(clamp(radJ, float4(0.0), float4(min(rj.z, rj.w))), float4(0.25));
    float r = 0.5 * (rI + rJ);
    if (r <= 0.001) return 0.0;
    float c = max(max(2.0 * r - depth, 0.0) * 0.5, 0.001 * r);
    float gap = 2.0 * (c - r);
    if (gap > 0.0 && k <= gap) return 0.0;
    float2 pu = alongX ? float2(ri.x, rj.x) : float2(ri.y, rj.y);
    float2 hu = alongX ? float2(ri.z, rj.z) : float2(ri.w, rj.w);
    float2 pv = alongX ? float2(ri.y, rj.y) : float2(ri.x, rj.x);
    float2 hv = alongX ? float2(ri.w, rj.w) : float2(ri.z, rj.z);
    float toward = pu.x < pu.y ? 1.0 : -1.0;
    float midU = 0.5 * (pu.x + toward * hu.x + pu.y - toward * hu.y);
    float midV = 0.5 * (max(pv.x - hv.x, pv.y - hv.y) + min(pv.x + hv.x, pv.y + hv.y));
    float straight = max(min(pv.x + hv.x - rI, pv.y + hv.y - rJ) - max(pv.x - hv.x + rI, pv.y - hv.y + rJ), 0.0);
    float2 local = alongX ? q : q.yx;

    // Mezzo collo dalla parte del capo A (centro in (-c, 0)): il contorno dal piede sul capo al punto di mezzo,
    // giu' fino all'asse, e l'arco del capo che torna al piede. Il raccordo ha un tetto (la CPU resta sotto 1,64 c),
    // oltre il quale il piede girerebbe dietro al capo.
    float kk = min(k, 1.6 * c);
    bool joined = gap <= 0.0 || kk >= 2.0 * gap;
    float tEnd = joined ? 0.0 : sqrt(max(kk * (2.0 * gap - kk), 0.0));
    float2 low = c >= r ? float2(r - c, 0.0) : float2(0.0, sqrt(max(r * r - c * c, 0.0)));
    float2 foot = glassNeckPoint(0.0, kk, r, c, 0.0);
    float anchor = 0.5 * (foot.y + low.y);
    foot.y -= anchor;
    low.y -= anchor;
    float2 first = float2(0.0);
    float2 second = float2(0.0);
    float2 prev = foot;
    for (int m = 1; m <= 3; ++m) {
        float t = kk + (tEnd - kk) * float(m) / 3.0;
        float a = (kk - t) * (kk - t) / (4.0 * kk);
        float2 next = glassNeckPoint(a, a + t, r, c, anchor);
        if (m == 3 && joined) next.x = 0.0;
        glassNeckEdge(prev, next, first, second);
        prev = next;
    }
    if (joined && c >= r) {
        float2 axis = float2(0.0, -anchor);
        glassNeckEdge(prev, axis, first, second);
        prev = axis;
    }
    glassNeckEdge(prev, low, first, second);
    float2 hub = float2(-c, -anchor);
    float2 e0 = normalize(low - hub);
    float2 e1 = normalize(foot - hub);
    float2 half1 = normalize(e0 + e1);
    float2 arc1 = hub + r * normalize(e0 + half1);
    float2 arc2 = hub + r * half1;
    float2 arc3 = hub + r * normalize(half1 + e1);
    glassNeckEdge(low, arc1, first, second);
    glassNeckEdge(arc1, arc2, first, second);
    glassNeckEdge(arc2, arc3, first, second);
    glassNeckEdge(arc3, foot, first, second);

    float neck = 0.0;
    float area = 0.5 * first.x;
    if (abs(area) > 0.000001 && (gap <= 0.0 || kk > gap)) {
        float centre = first.y / (6.0 * area);
        float spreadU = max(second.x / (12.0 * area), 0.0);
        float spreadV = max(second.y / (12.0 * area) - centre * centre, 0.0);
        float2 halfSize = max(sqrt(3.0 * float2(spreadU, spreadV)), float2(0.001));
        float density = abs(area) / (2.0 * halfSize.x * halfSize.y);
        float rise = 0.5 * straight + anchor + centre;
        neck = density * (glassShadowBox(local - float2(midU, midV + rise), halfSize, sigma)
            + glassShadowBox(local - float2(midU, midV - rise), halfSize, sigma));
    }
    // Il ponte fra due tratti dritti che si guardano: pieno quando il collo e' unito, due veli quando non lo e'.
    if (straight > 0.0 && gap > 0.0 && k > gap) {
        float t = sqrt(max(k * (2.0 * gap - k), 0.0));
        float filled = k >= 2.0 * gap ? gap : (k - t) * (k - t) / (2.0 * k);
        neck += filled / gap * glassShadowBox(local - float2(midU, midV), float2(0.5 * gap, 0.5 * straight), sigma);
    }
    return neck;
}"""

/**
 * La maschera dell'ombra di **un gruppo** ([GlassFieldKernel8]), la stessa firma di [GlassShadowMask1].
 *
 * Una gaussiana è lineare: l'ombra di pezzi **separati** è la somma delle loro (è il caso dei capi di ogni viaggio,
 * dove la superficie passa il vetro ai tasti, e dei gruppi a riposo). Dove i pezzi si sovrappongono (in viaggio)
 * la somma conterebbe due volte la parte comune, e sotto due tasti che si toccano l'ombra raddoppierebbe: ogni
 * pezzo porta allora la sua ombra **meno** la più grande delle sue parti comuni con i pezzi già contati, ognuna
 * come il riquadro sfocato dell'intersezione dei due riquadri. È esatto per due pezzi e per una fila; per tre
 * pezzi che si coprono tutti (un gruppo che diventa un menu) eccede di poco, mai di un'ombra intera.
 *
 * Il **collo** non è un pezzo, e la sua ombra si **aggiunge**: per ogni coppia con un raccordo
 * (`glassShadowNeck`, dentro il ciclo delle parti comuni, che c'era già) l'area che lo smooth minimum mette fra i
 * due pezzi, sfocata. È la stessa geometria con cui la CPU sceglie il raccordo (`physicsNeckPairBlend`): due capi
 * tondi di raggio medio `r` che si guardano lungo l'asse dove i pezzi entrano meno, coi centri a `2c`. In quelle
 * coordinate il collo è una regione fissa del piano delle due distanze `(a, b)` (fra i due capi, fino a dove il
 * rigonfiamento `(k - |a - b|)² / 4k` arriva a zero), e la mappa bipolare la riporta nel piano: un poligono di nove
 * vertici, il cui laccio dà area, baricentro e momenti secondi di mezzo collo. Ogni metà (sopra e sotto l'asse)
 * diventa il riquadro sfocato con la stessa area e gli stessi momenti, che è esatto in forma chiusa
 * (`glassShadowBox`). Fra due tratti dritti che si guardano si aggiunge il ponte, un riquadro largo quanto il varco.
 *
 * Fino a F1B.9 il collo entrava come rapporto fra la caduta del campo fuso e quella dell'unione netta, moltiplicato
 * per la somma dei pezzi: accanto a un ponte la somma conta già due pezzi, e il rapporto di due code di gaussiana
 * gonfia anche i residui degli angoli. Sopra e sotto la vita l'ombra usciva fino a una maschera piena dove la vera è
 * quasi nulla: la banda scura del collo che dura. Contro la gaussiana vera della sagoma fusa
 * (`artifacts/liquid-glass/bench/ombra-collo/`), due tasti tondi a cinque larghezze del collo: oggi fino a 0,14,
 * così entro 0,010. Dove non c'è raccordo (`pieceBlend` a zero: a riposo, pezzi separati, una fila) la maschera è
 * quella di prima al bit; al crescere del raccordo da zero il collo nasce da un'area nulla, senza scalini.
 *
 * Cosa resta, misurato: la parte comune di due pezzi sovrapposti è ancora il riquadro dell'intersezione dei
 * riquadri (per due tondi è una lente, e l'ombra lì esce più chiara: fino a 0,13 di maschera); e il pezzo stesso
 * (riquadro meno quattro angoli puntiformi) si allontana dalla gaussiana quando la sfocatura è meno di metà del
 * raggio d'angolo (0,04 a 0,4 r, 0,29 a 0,22 r: i tondi grandi della scena del tablet). Il collo su quei tondi
 * resta entro 0,11 (oggi 0,99).
 *
 * Costo: niente cicli nuovi sui pezzi. Per coppia con raccordo acceso il collo costa un poligono di nove vertici
 * (cinque radici) e due o tre riquadri sfocati, circa quanto due pezzi; una coppia senza raccordo, un confronto.
 *
 * `seen` è la distanza del campo fuso, con le stesse righe di `glassField` (senza normale né centro).
 */
@Language("AGSL")
internal const val GlassShadowMask8 = """$GlassShadowNeckBlock

float glassShadowMask(float2 q, float sigma, out float seen) {
    float cover = 0.0;
    float neck = 0.0;
    float fused = 1000000.0;
    for (int i = 0; i < $GlassFieldMaxPieces; ++i) {
        if (float(i) >= pieceCount) break;
        float4 ri = pieceRect[i];
        float d = glassSlab(q - ri.xy, ri.zw, pieceRadii[i], pieceSmooth[i]).x;
        float blend = pieceBlend[i];
        if (i == 0) {
            fused = d;
        } else {
            float k = max(blend, 0.0001);
            float h = clamp(0.5 + 0.5 * (d - fused) / k, 0.0, 1.0);
            fused = d + (fused - d) * h - k * h * (1.0 - h);
        }
        float own = glassShadowPiece(q - ri.xy, ri.zw, pieceRadii[i], pieceSmooth[i], sigma);
        float overlap = 0.0;
        for (int j = 0; j < $GlassFieldMaxPieces; ++j) {
            if (j >= i) break;
            float4 rj = pieceRect[j];
            float2 lo = max(ri.xy - ri.zw, rj.xy - rj.zw);
            float2 hi = min(ri.xy + ri.zw, rj.xy + rj.zw);
            if (hi.x > lo.x && hi.y > lo.y) {
                overlap = max(overlap, glassShadowBox(q - (lo + hi) * 0.5, (hi - lo) * 0.5, sigma));
            }
            if (blend > 0.0001) {
                neck += glassShadowNeck(q, ri, pieceRadii[i], rj, pieceRadii[j], blend, sigma);
            }
        }
        cover += max(own - overlap, 0.0);
    }
    seen = fused;
    return clamp(cover + neck, 0.0, 1.0);
}"""

/**
 * R40 · E2 · La maschera dell'ombra di un gruppo con **un raggio per coppia** ([GlassFieldKernelPairs]): quella di
 * [GlassShadowMask8], ma il collo di ogni coppia ha il raggio di quella coppia, e l'ombra resta attaccata alla sagoma che
 * il corpo disegna. La distanza (`seen`) non la dà la maschera: la chiede [GlassPairsTravelShadowBlock], dove serve.
 *
 * E-281 · Dove i pezzi si coprono, la parte in comune si conta una volta sola. [GlassShadowMask8] toglie a ogni pezzo la
 * sovrapposizione più grande con quelli **prima di lui**: con tre pezzi che si coprono il valore cambia con la lista, e
 * l'ombra scattava quando una goccia ci cambiava posto. Qui si toglie ogni sovrapposizione, col peso `pairShare` che
 * [GlassPairDraw] prepara: uno dove i pezzi si coprono a due a due o in fila, meno dove si coprono in cerchio e toglierle
 * tutte sarebbe troppo. Non c'è un prima e un dopo, e con due pezzi è lo stesso conto. Una sovrapposizione non vale mai più
 * dell'ombra dei due pezzi, così due copie coincidenti pesano come una sola (quattro gocce che diventano due), e la somma
 * non scende mai sotto il pezzo che copre di più. A `pairListed` 1 resta il conto di [GlassShadowMask8]: un viaggio che
 * arriva da lì, o che si posa su due gocce, non scatta al cambio di programma.
 *
 * ### Il costo
 * Con otto pezzi l'ombra era tre quarti del lavoro di un pixel. Qui un pezzo, una sovrapposizione o un collo più lontani di
 * [GlassShadowReachSigmas] sigma non si calcolano: è la soglia a cui tutta l'ombra finisce, e ne resta un millesimo. I colli
 * arrivano già pronti da [GlassPairDraw] (`neckAt`, `neckSize`, `neckStrip`), solo quelli vivi: al pixel restano due
 * riquadri sfocati per collo, invece di un poligono di nove vertici.
 */
@Language("AGSL")
internal const val GlassShadowMaskPairs = """
uniform float pairShare[$GlassFieldMaxPairs];
uniform float pairListed;
uniform float neckCount;
uniform float4 neckAt[$GlassFieldMaxPairs];
uniform float4 neckSize[$GlassFieldMaxPairs];
uniform float4 neckStrip[$GlassFieldMaxPairs];

float glassShadowMask(float2 q, float sigma) {
    float cover = 0.0;
    float most = 0.0;
    float listed = 0.0;
    float neck = 0.0;
    float own[$GlassFieldMaxPieces];
    for (int i = 0; i < $GlassFieldMaxPieces; ++i) {
        if (float(i) >= pieceCount) break;
        // Meno di zero: troppo lontano da qui per fare ombra.
        own[i] = -1.0;
        float4 ri = pieceRect[i];
        float2 beyond = abs(q - ri.xy) - ri.zw;
        if (max(beyond.x, beyond.y) >= $GlassShadowReachSigmas * sigma) continue;
        own[i] = glassShadowPiece(q - ri.xy, ri.zw, pieceRadii[i], pieceSmooth[i], sigma);
        cover += own[i];
        most = max(most, own[i]);
        float overlap = 0.0;
        for (int j = 0; j < $GlassFieldMaxPieces; ++j) {
            if (j >= i) break;
            float shared = pairShare[i * (i - 1) / 2 + j];
            if (shared <= 0.0 || own[j] < 0.0) continue;
            float4 rj = pieceRect[j];
            float2 lo = max(ri.xy - ri.zw, rj.xy - rj.zw);
            float2 hi = min(ri.xy + ri.zw, rj.xy + rj.zw);
            float both = glassShadowBox(q - (lo + hi) * 0.5, (hi - lo) * 0.5, sigma);
            cover -= shared * min(both, min(own[i], own[j]));
            overlap = max(overlap, both);
        }
        listed += max(own[i] - overlap, 0.0);
    }
    for (int n = 0; n < $GlassFieldMaxPairs; ++n) {
        if (float(n) >= neckCount) break;
        float4 at = neckAt[n];
        float4 size = neckSize[n];
        float4 strip = neckStrip[n];
        float2 local = (at.w > 0.5 ? q : q.yx) - at.xy;
        float2 beyond = abs(local) - strip.zw;
        if (max(beyond.x, beyond.y) >= $GlassShadowReachSigmas * sigma) continue;
        if (size.z > 0.0) {
            neck += size.z * (glassShadowBox(local - float2(0.0, at.z), size.xy, sigma)
                + glassShadowBox(local + float2(0.0, at.z), size.xy, sigma));
        }
        if (size.w > 0.0) neck += size.w * glassShadowBox(local, strip.xy, sigma);
    }
    cover = mix(max(cover, most), listed, pairListed);
    return clamp(cover + neck, 0.0, 1.0);
}"""

/**
 * R40 · E2 · [GlassTravelShadowFunctionBlock] per il programma a coppie: le stesse formule. La distanza della sagoma nel
 * punto spostato serve solo al **contatto**, che finisce a pochi pixel dal bordo: oltre, non si calcola.
 */
@Language("AGSL")
internal const val GlassPairsTravelShadowBlock = """
half4 glassTravelShadow(float2 p, float d) {
    float contactAlpha = max(shadowAlphas.x, 0.0);
    float ambientAlpha = max(shadowAlphas.y, 0.0);
    if (contactAlpha + ambientAlpha <= 0.0) return half4(0.0);
    float contactSigma = glassShadowSigma(shadowRadii.x);
    float ambientSigma = glassShadowSigma(shadowRadii.y);
    float share = shadowRadii.y > 0.0 ? clamp(shadowRadii.x / shadowRadii.y, 0.0, 1.0) : 1.0;
    float slide = length(shadowOffset);
    float contactReach = contactAlpha > 0.0 ? $GlassShadowReachSigmas * contactSigma + share * slide : 0.0;
    float ambientReach = ambientAlpha > 0.0 ? $GlassShadowReachSigmas * ambientSigma + slide : 0.0;
    float reach = max(contactReach, ambientReach);
    if (d > reach) return half4(0.0);

    float amount = contactAlpha + ambientAlpha;
    if (d >= -reach) {
        float contact = 0.0;
        // `seen` sta entro `slide` da `d`: oltre la sua portata il contatto e' finito, qualunque sia.
        if (contactAlpha > 0.0 && d < contactReach) {
            float seen = d;
            if (slide > 0.0) {
                float2 seenNormal;
                float2 seenCenter;
                seen = glassField(p - shadowOffset, seenNormal, seenCenter);
            }
            contact = glassShadowFall(mix(d, seen, share), contactSigma);
        }
        float ambient = ambientAlpha > 0.0 ? glassShadowMask(p - shadowOffset, ambientSigma) : 0.0;
        amount = contactAlpha * contact + ambientAlpha * ambient;
    }
    half strength = half(min(amount, 1.0)) * shadowColor.a;
    return half4(shadowColor.rgb * strength, strength);
}"""

/**
 * La maschera dell'ombra di **una sagoma ad anello** ([GlassFieldKernelRing]), la stessa firma di
 * [GlassShadowMask1].
 *
 * Un poligono qualsiasi non ha una forma chiusa: la maschera è quella del **rettangolo arrotondato che gli fa da
 * sostituto** (il riquadro della sagoma, cioè `bbox` senza il margine `soften + ringBand.x`, coi raggi della goccia
 * a riposo tenuti dentro mezzo lato; angoli vivi per una sagoma libera), corretta col rapporto fra la caduta della
 * sagoma vera e quella del sostituto nel punto. Quando la goccia si posa sulla sua lastra le due sagome coincidono
 * e la maschera è quella della lastra. Per l’ambiente della goccia la distanza viene da un contorno di al più
 * 24 segmenti: la sfocatura è larga e il suo profilo deve continuare anche oltre il riquadro del corpo.
 */
@Language("AGSL")
internal const val GlassShadowMaskRing = """
void glassShadowRingEdge(float2 p, float2 a, float2 b, inout float nearest2, inout float winding) {
    float2 edge = b - a;
    float2 rel = p - a;
    float along = clamp(dot(rel, edge) / max(dot(edge, edge), 0.000001), 0.0, 1.0);
    float2 delta = rel - along * edge;
    nearest2 = min(nearest2, dot(delta, delta));
    bool above = p.y >= a.y;
    bool below = p.y < b.y;
    bool left = edge.x * rel.y > edge.y * rel.x;
    if ((above && below && left) || (!above && !below && !left)) winding = -winding;
}

// Distanza continua della sola ombra ambiente. I limiti economici di glassField sono adatti
// al ritaglio e al contatto; usati come distanze ottiche colorerebbero anche gli angoli di bbox.
float glassShadowRingDistance(float2 q) {
    int count = int(vertCount);
    int stride = count <= 24 ? 1 : (count <= 48 ? 2 : 4);
    float2 first = verts[0];
    float2 prev = first;
    float nearest2 = 1.0e20;
    float winding = 1.0;
    for (int i = 1; i < 24; ++i) {
        if (i * stride >= count) break;
        // AGSL richiede indici costanti dopo lo srotolamento del ciclo.
        float2 v = stride == 1 ? verts[i] : (stride == 2 ? verts[2 * i] : verts[4 * i]);
        glassShadowRingEdge(q, prev, v, nearest2, winding);
        prev = v;
    }
    glassShadowRingEdge(q, prev, first, nearest2, winding);
    float d = winding * sqrt(nearest2) - soften;
    if (restBlend > 0.0) {
        float settled = glassSlab(q - restCenter, restHalfSize, restRadii, restSmooth).x;
        d = mix(d, settled, clamp(restBlend, 0.0, 1.0));
    }
    return d;
}

float glassShadowMask(float2 q, float sigma, out float seen) {
    // Una sagoma libera può avere punte tra due campioni. Conserva il suo campo originale.
    bool drop = dropReach >= 0.0;
    seen = 0.0;
    if (!drop || shadowAlphas.x > 0.0) {
        float2 normal;
        float2 center;
        seen = glassField(q, normal, center);
    }
    float ambientD = drop ? glassShadowRingDistance(q) : seen;
    float margin = soften + ringBand.x;
    float2 halfSize = max((bbox.zw - bbox.xy) * 0.5 - float2(margin), float2(0.0));
    float4 radii = dropReach >= 0.0 ? min(max(restRadii, float4(0.0)), float4(min(halfSize.x, halfSize.y))) : float4(0.0);
    float stand = glassShadowPiece(q - fieldCenter, halfSize, radii, 0.0, sigma);
    float standD = glassSlab(q - fieldCenter, halfSize, radii, 0.0).x;
    float ratio = glassShadowFall(ambientD, sigma) / max(glassShadowFall(standD, sigma), 0.000001);
    return clamp(stand * ratio, 0.0, 1.0);
}"""

/**
 * L'**ombra in viaggio** del materiale `Liquid`: `half4 glassTravelShadow(float2 p, float d)`, la terza parte
 * dell'ombra in viaggio (dopo [GlassTravelShadowBlock] e la maschera del nucleo). Il corpo la chiama con
 * `lightInBody` a 1.
 *
 * - `p`: il punto nel sistema del campo, cioè `glassFieldPoint(coord)`;
 * - `d`: la distanza con segno in `p` che il corpo ha già calcolato (negativa dentro, in pixel).
 *
 * Restituisce l'ombra in quel punto come colore **premoltiplicato**, e **non scavata**: vale anche sotto la
 * sagoma, e non contiene né la copertura né `materialize`. La scava e la compone chi chiama, sotto il corpo:
 *
 *     half4 shade = glassTravelShadow(p, d) * half(materialize);
 *     return colour * half(coverage) + shade * half(1.0 - coverage);
 *
 * L'**ambiente** è la maschera del nucleo nel punto spostato (`glassShadowMask(p - shadowOffset)`): la stessa
 * sagoma sfocata della maschera a riposo. Il **contatto** (stretto: lì la sfocatura è piccola rispetto alla sagoma
 * e la caduta di un bordo dritto basta) resta la caduta sulla distanza, interpolata fra quella del punto e quella
 * del punto spostato (la quota del contatto, [GlassShadowProfile.contactShare]).
 *
 * Perché l'ombra si veda il corpo deve disegnare anche **fuori** dalla sagoma, e il layer del vetro è ritagliato sul
 * suo nodo: il nodo deve contenere [GlassShadowProfile.reach] attorno alla sagoma, o l'ombra finisce contro il suo
 * bordo. I palchi grandi quanto la finestra lo fanno da sé; un nodo stretto si allarga di
 * `glassTravelShadowReachDp` (la barra fra le pagine). Lì l'ombra non legge lo sfondo, quindi il margine della
 * cattura non c'entra. Oltre quella distanza dal contorno esce con zero, e più in dentro di altrettanto con l'ombra
 * piena (scavata comunque), in entrambi i casi senza valutare il campo.
 *
 * ### Quanto costa
 * Una maschera del nucleo per pixel, nella sola fascia dell'ombra: per una lastra una valutazione del pezzo, quattro
 * cadute e quattro esponenziali; per un gruppo lo stesso per pezzo, più un confronto di riquadri per coppia (le
 * coppie che non si toccano non costano altro); per un anello il ciclo sui lati, come prima, più il sostituto.
 * Il corpo non la chiama dove la sagoma copre tutto (lì l'ombra è scavata a zero): la fascia è quella fuori dal
 * contorno, più il pixel dell'antialias.
 *
 * ### Quanto dista dall'ombra a riposo
 * Contro la gaussiana vera (banco numerico) entro 0,11 livelli con l'ombra di serie; contro la maschera di Skia sul
 * banco, la misura è nel rapporto di F1B.2. Resta, come prima, l'anello di un pixel dove vive l'antialias del
 * contorno: la maschera a riposo è scavata con la copertura del path e poi coperta dal corpo, e lì porta circa metà
 * dell'ombra, dove in viaggio il corpo la compone intera.
 */
@Language("AGSL")
internal const val GlassTravelShadowFunctionBlock = """
half4 glassTravelShadow(float2 p, float d) {
    float contactAlpha = max(shadowAlphas.x, 0.0);
    float ambientAlpha = max(shadowAlphas.y, 0.0);
    if (contactAlpha + ambientAlpha <= 0.0) return half4(0.0);

    float contactSigma = glassShadowSigma(shadowRadii.x);
    float ambientSigma = glassShadowSigma(shadowRadii.y);
    float share = shadowRadii.y > 0.0 ? clamp(shadowRadii.x / shadowRadii.y, 0.0, 1.0) : 1.0;
    float slide = length(shadowOffset);
    float contactReach = contactAlpha > 0.0 ? $GlassShadowReachSigmas * contactSigma + share * slide : 0.0;
    float ambientReach = ambientAlpha > 0.0 ? $GlassShadowReachSigmas * ambientSigma + slide : 0.0;
    float reach = max(contactReach, ambientReach);
    if (d > reach) return half4(0.0);

    float amount = contactAlpha + ambientAlpha;
    if (d >= -reach) {
        // La sagoma vista dal punto spostato: la maschera del nucleo, che da' anche la distanza la'.
        float seen = d;
        float ambient = 0.0;
        if (ambientAlpha > 0.0) {
            ambient = glassShadowMask(p - shadowOffset, ambientSigma, seen);
        } else if (slide > 0.0) {
            float2 seenNormal;
            float2 seenCenter;
            seen = glassField(p - shadowOffset, seenNormal, seenCenter);
        }
        amount = contactAlpha * glassShadowFall(mix(d, seen, share), contactSigma) + ambientAlpha * ambient;
    }
    half strength = half(min(amount, 1.0)) * shadowColor.a;
    return half4(shadowColor.rgb * strength, strength);
}"""

// ------------------------------------------------------------------------------------------------------------
// La ricetta: i numeri dell'ombra
// ------------------------------------------------------------------------------------------------------------

/**
 * I numeri di un'ombra: gli stessi a riposo (il nodo) e in viaggio (gli uniform di [GlassTravelShadowBlock]).
 *
 * Due componenti, perché una sola non sa fare tutte e due le cose: il **contatto** è stretto e sta a ridosso
 * del bordo (è la riga più scura che dice «questo oggetto tocca quasi la pagina»), l'**ambiente** è largo,
 * leggero e scende sotto la lastra (dice da che parte viene la luce). Un'ombra sola, larga abbastanza da
 * fare l'ambiente, al bordo è un alone uniforme.
 *
 * @param contactRadius il raggio di sfocatura della maschera di contatto.
 * @param ambientRadius quello della maschera d'ambiente.
 * @param offset di quanto scende l'ambiente. Il contatto ne prende la quota `contactRadius / ambientRadius`
 *   ([GlassShadowProfile.contactShare]): lo scostamento è uno solo, perché in viaggio uno solo ne arriva allo
 *   shader.
 * @param contactAlpha 0..1, l'alfa del contatto ben sotto la sagoma (sul contorno ne resta circa metà).
 * @param ambientAlpha lo stesso per l'ambiente.
 * @param color il colore; la sua alfa moltiplica le due componenti. Cambiarlo non rifà le maschere.
 */
@Immutable
internal data class GlassShadowSpec(
  val contactRadius: Dp,
  val ambientRadius: Dp,
  val offset: DpOffset,
  val contactAlpha: Float,
  val ambientAlpha: Float,
  val color: Color = Color.Black,
) {

  /**
   * La stessa ombra a un'altra forza: [amount] moltiplica le due alfa (è `intensity` per `opticalDepth` per
   * qualità, e più avanti il rinforzo della sonda). Il rapporto fra le due non cambia, quindi le maschere
   * registrate restano buone.
   */
  fun scaled(amount: Float): GlassShadowSpec {
    val k = if (amount.isFinite()) max(amount, 0f) else 0f
    return if (k == 1f) this else copy(contactAlpha = contactAlpha * k, ambientAlpha = ambientAlpha * k)
  }

  /**
   * L'ombra di una lastra più grande: [gain] è il guadagno della regola della taglia dell'engine
   * (`glassSizeGain`: zero fino a 64 dp di lato corto, uno da 320 dp), [growth] dice quanto crescono raggi,
   * scostamento e alfa a guadagno pieno. Lo scostamento cresce con i raggi: la luce viene dalla stessa parte.
   */
  fun grown(gain: Float, growth: GlassShadowGrowth): GlassShadowSpec {
    val g = if (gain.isFinite()) gain.coerceIn(0f, 1f) else 0f
    if (g <= 0f || (growth.radius == 0f && growth.alpha == 0f)) return this
    val reach = 1f + growth.radius * g
    val weight = 1f + growth.alpha * g
    return copy(
      contactRadius = contactRadius * reach,
      ambientRadius = ambientRadius * reach,
      offset = DpOffset(offset.x * reach, offset.y * reach),
      contactAlpha = (contactAlpha * weight).coerceIn(0f, 1f),
      ambientAlpha = (ambientAlpha * weight).coerceIn(0f, 1f),
    )
  }
}

/**
 * Di quanto cresce l'ombra dal tasto al pannello: a guadagno pieno della regola della taglia i raggi (e lo
 * scostamento) si moltiplicano per `1 + radius`, le alfa per `1 + alpha`. Vedi [GlassShadowSpec.grown].
 */
@Immutable
internal data class GlassShadowGrowth(val radius: Float, val alpha: Float)

/**
 * I nomi con cui F1A.4 chiamava i valori di serie dell'ombra. **I numeri non sono più qui**: da F1A.5 stanno
 * nel profilo, in [GlassLiquidShadows] e [GlassLiquidGrowths] (`GlassLiquidProfile.kt`), con le loro fonti, e
 * questi sono rimandi. Restano perché `GlassShadowTest` li nomina; il codice nuovo legge il profilo.
 */
internal object GlassShadowDefaults {

  /** L'ombra di serie del lato chiaro: [GlassLiquidShadows.Ios27]. */
  val Ios27: GlassShadowSpec get() = GlassLiquidShadows.Ios27

  /** La variante «iOS 26» delle tavole: [GlassLiquidShadows.Ios26]. */
  val Ios26: GlassShadowSpec get() = GlassLiquidShadows.Ios26

  /** La variante «oggi» delle tavole: [GlassLiquidShadows.today]. */
  fun today(radius: Dp, alpha: Float, darkSide: Boolean): GlassShadowSpec =
    GlassLiquidShadows.today(radius, alpha, darkSide)

  /** I grandi «come una barra»: l'ombra di [GlassLiquidGrowths.None]. */
  val GrowthNone: GlassShadowGrowth get() = GlassLiquidGrowths.None.shadow

  /** I grandi «un passo in più»: l'ombra di [GlassLiquidGrowths.Step]. */
  val GrowthStep: GlassShadowGrowth get() = GlassLiquidGrowths.Step.shadow

  /** I grandi «due passi in più»: l'ombra di [GlassLiquidGrowths.TwoSteps]. */
  val GrowthTwoSteps: GlassShadowGrowth get() = GlassLiquidGrowths.TwoSteps.shadow
}

// ------------------------------------------------------------------------------------------------------------
// A riposo: la sagoma, i numeri del layer, il contorno
// ------------------------------------------------------------------------------------------------------------

/**
 * La sagoma ferma di cui si fa l'ombra, **nella forma in cui la conosce il campo**: gli stessi pezzi che il
 * corpo riceve negli uniform (`pieceRect`, `pieceRadii`, `pieceSmooth`), in pixel del nodo.
 *
 * L'ombra parte da qui e non da una `Shape` perché nel materiale `Liquid` la sagoma che si vede non la
 * disegna un path: la disegna il campo, con il suo raccordo. Un'ombra presa dal path dell'engine avrebbe,
 * accanto al bordo dei grandi, una curva che dista dal vetro fino allo 0,44% del raggio; presa dagli stessi
 * numeri del corpo non può distare.
 *
 * A riposo i pezzi di un grappolo non si fondono (`pieceBlend` vale zero: il collo esiste solo in viaggio),
 * quindi la sagoma è l'unione netta dei pezzi e qui il raggio di fusione non c'è.
 *
 * È un contenitore che chi chiama riusa: si riempie a ogni disegno senza allocare.
 */
internal class GlassShadowPieces {

  /** Quanti pezzi sono vivi, da 0 a [GlassFieldMaxPieces]. */
  var count: Int = 0
    private set

  /** Per pezzo: centro x, centro y, mezza larghezza, mezza altezza. */
  val rects: FloatArray = FloatArray(GlassFieldMaxPieces * GlassFieldGeometry.FloatsPerPiece)

  /** Per pezzo i raggi nominali: alto-sinistra, alto-destra, basso-destra, basso-sinistra. */
  val radii: FloatArray = FloatArray(GlassFieldMaxPieces * GlassFieldGeometry.FloatsPerPiece)

  /** Per pezzo lo `smoothing` chiesto, 0..1: la riduzione del lato corto la fa il campo. */
  val smooth: FloatArray = FloatArray(GlassFieldMaxPieces)

  fun clear() {
    count = 0
  }

  /** Aggiunge un pezzo; oltre [GlassFieldMaxPieces] non fa niente, come lo shader che non li leggerebbe. */
  fun add(
    centerX: Float,
    centerY: Float,
    halfWidth: Float,
    halfHeight: Float,
    topLeft: Float,
    topRight: Float,
    bottomRight: Float,
    bottomLeft: Float,
    smoothing: Float,
  ): GlassShadowPieces {
    if (count >= GlassFieldMaxPieces) return this
    val at = count * GlassFieldGeometry.FloatsPerPiece
    rects[at] = centerX
    rects[at + 1] = centerY
    rects[at + 2] = halfWidth
    rects[at + 3] = halfHeight
    radii[at] = topLeft
    radii[at + 1] = topRight
    radii[at + 2] = bottomRight
    radii[at + 3] = bottomLeft
    smooth[count] = smoothing
    count++
    return this
  }

  /** Il caso di ogni `glassSurface`: un pezzo solo, grande quanto il nodo. */
  fun setSlab(
    width: Float,
    height: Float,
    topLeft: Float,
    topRight: Float,
    bottomRight: Float,
    bottomLeft: Float,
    smoothing: Float,
  ): GlassShadowPieces {
    clear()
    return add(width / 2f, height / 2f, width / 2f, height / 2f, topLeft, topRight, bottomRight, bottomLeft, smoothing)
  }

  fun copyFrom(other: GlassShadowPieces) {
    count = other.count
    other.rects.copyInto(rects)
    other.radii.copyInto(radii)
    other.smooth.copyInto(smooth)
  }

  /** Gli stessi pezzi, numero per numero: è la «forma» fra le condizioni che rifanno le maschere. */
  fun sameAs(other: GlassShadowPieces): Boolean {
    if (count != other.count) return false
    for (i in 0 until count * GlassFieldGeometry.FloatsPerPiece) {
      if (rects[i] != other.rects[i] || radii[i] != other.radii[i]) return false
    }
    for (i in 0 until count) {
      if (smooth[i] != other.smooth[i]) return false
    }
    return true
  }

  /** Vero se nessun pezzo ha un'area: non c'è niente di cui fare l'ombra. */
  fun isEmpty(): Boolean {
    for (i in 0 until count) {
      val at = i * GlassFieldGeometry.FloatsPerPiece
      if (rects[at + 2] > 0f && rects[at + 3] > 0f) return false
    }
    return true
  }
}

/**
 * Chi sa dire la sagoma ferma di una superficie. Lo implementa chi traduce la forma nel piano del campo
 * (F1A.6, «forma → piano» del piano 3.7): gli stessi numeri che manda al corpo li scrive qui.
 */
internal fun interface GlassShadowOutline {
  /** Scrive in [out] i pezzi della sagoma, in pixel del nodo che sta disegnando (la sua taglia è `size`). */
  fun DrawScope.resolve(out: GlassShadowPieces)
}

/**
 * I numeri del layer dell'ombra a riposo, da soli: dove sta, quanto è grande, a che risoluzione, con quali
 * raggi e scostamenti si registrano le due maschere. Puri, per poterli provare su JVM.
 *
 * È un contenitore che il nodo riusa: [resolve] lo riscrive.
 */
internal class GlassShadowMetrics {

  /** L'angolo in alto a sinistra del layer, in pixel del nodo: interi, perché il layer non si ricampioni. */
  var originX: Float = 0f
    private set
  var originY: Float = 0f
    private set

  /** La frazione di risoluzione a cui il layer è registrato: 1 finché il lato lungo sta in [maxPx]. */
  var resolution: Float = 1f
    private set

  /** La taglia del layer registrato, in pixel suoi. */
  var layerWidth: Int = 0
    private set
  var layerHeight: Int = 0
    private set

  /** I raggi di sfocatura delle due maschere **nel layer** (già corretti per [resolution]). */
  var contactBlur: Float = 0f
    private set
  var ambientBlur: Float = 0f
    private set

  /** Gli scostamenti delle due maschere nel layer (già moltiplicati per [resolution]). */
  var contactOffsetX: Float = 0f
    private set
  var contactOffsetY: Float = 0f
    private set
  var ambientOffsetX: Float = 0f
    private set
  var ambientOffsetY: Float = 0f
    private set

  /**
   * I raggi ([contactRadius], [ambientRadius]) sono quelli delle due maschere in pixel dello schermo;
   * ([offsetX], [offsetY]) è lo scostamento dell'ambiente in pixel, e il contatto ne prende la sua quota;
   * [contact] e [ambient] dicono quali componenti si disegnano: una spenta non allarga il layer.
   *
   * @param maxPx il tetto del lato lungo del layer ([HighlightLayerMaxPx]).
   */
  fun resolve(
    pieces: GlassShadowPieces,
    contactRadius: Float,
    ambientRadius: Float,
    offsetX: Float,
    offsetY: Float,
    contact: Boolean,
    ambient: Boolean,
    maxPx: Float = HighlightLayerMaxPx,
  ) {
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    for (i in 0 until pieces.count) {
      val at = i * GlassFieldGeometry.FloatsPerPiece
      left = min(left, pieces.rects[at] - pieces.rects[at + 2])
      top = min(top, pieces.rects[at + 1] - pieces.rects[at + 3])
      right = max(right, pieces.rects[at] + pieces.rects[at + 2])
      bottom = max(bottom, pieces.rects[at + 1] + pieces.rects[at + 3])
    }
    if (pieces.count <= 0) {
      left = 0f
      top = 0f
      right = 0f
      bottom = 0f
    }

    val share = GlassShadowProfile.contactShare(contactRadius, ambientRadius)
    val contactX = offsetX * share
    val contactY = offsetY * share
    val contactReach = if (contact) GlassShadowReachSigmas * GlassShadowProfile.sigma(contactRadius) else 0f
    val ambientReach = if (ambient) GlassShadowReachSigmas * GlassShadowProfile.sigma(ambientRadius) else 0f
    // Per lato, quanto sporge la maschera che sporge di più; mai meno di zero: lo scavo vuole tutta la sagoma.
    var growLeft = 0f
    var growTop = 0f
    var growRight = 0f
    var growBottom = 0f
    if (contact) {
      growLeft = max(growLeft, contactReach - contactX)
      growTop = max(growTop, contactReach - contactY)
      growRight = max(growRight, contactReach + contactX)
      growBottom = max(growBottom, contactReach + contactY)
    }
    if (ambient) {
      growLeft = max(growLeft, ambientReach - offsetX)
      growTop = max(growTop, ambientReach - offsetY)
      growRight = max(growRight, ambientReach + offsetX)
      growBottom = max(growBottom, ambientReach + offsetY)
    }
    originX = floor(left - growLeft)
    originY = floor(top - growTop)
    val width = ceil(right + growRight) - originX
    val height = ceil(bottom + growBottom) - originY

    resolution = layerResolutionScale(width, height, maxPx)
    layerWidth = max(ceil(width * resolution).toInt(), 1)
    layerHeight = max(ceil(height * resolution).toInt(), 1)
    contactBlur = GlassShadowProfile.scaledRadius(contactRadius, resolution)
    ambientBlur = GlassShadowProfile.scaledRadius(ambientRadius, resolution)
    contactOffsetX = contactX * resolution
    contactOffsetY = contactY * resolution
    ambientOffsetX = offsetX * resolution
    ambientOffsetY = offsetY * resolution
  }
}

/**
 * Il contorno di un pezzo del campo come spezzata: i punti dove `glassSlab` vale zero.
 *
 * Serve alla maschera a riposo, che è un path. Per un angolo circolare un path ha l'arco esatto, e lì la
 * spezzata non si usa ([isCircular]); per l'angolo raccordato (la superellisse di [GlassCornerReachSquare])
 * un path non ha una curva pronta, e questa è la curva del campo campionata abbastanza fitta da distare dal
 * vero meno di 0,04 px (`artifacts/liquid-glass/bench/f1a-4/studio_ombra.py`, e `GlassShadowTest`).
 */
internal object GlassShadowContour {

  const val MinSegments: Int = 6
  const val MaxSegments: Int = 64

  /** Quanti numeri può scrivere [slab]: quattro angoli, ognuno con un punto in più dei suoi segmenti. */
  const val MaxFloats: Int = 4 * (MaxSegments + 1) * 2

  /**
   * In quanti segmenti si divide un angolo che consuma [reachPx] pixel di lato. La freccia di una corda
   * cresce col quadrato della sua lunghezza e cala col raggio, quindi a scarto costante i segmenti crescono
   * con la radice del raggio: tre per radice di pixel tengono lo scarto a 0,035 px da 4 a 480 px.
   */
  fun segments(reachPx: Float): Int =
    ceil(3f * sqrt(max(reachPx, 0f))).toInt().coerceIn(MinSegments, MaxSegments)

  /**
   * Vero se i quattro angoli del pezzo sono archi di cerchio: nessun raccordo da spendere (una capsula, un
   * piccolo che l'engine disegna già circolare, `smoothing` zero). Allora il pezzo è un `RoundRect`, che la
   * piattaforma sfoca senza passare da una maschera su CPU.
   */
  fun isCircular(halfWidth: Float, halfHeight: Float, radii: FloatArray, radiiAt: Int, smoothing: Float): Boolean {
    // Il ramo largo del nucleo (un angolo oltre mezzo lato corto, coi raggi nei lati) ha solo archi di cerchio.
    if (GlassFieldGeometry.isWide(halfWidth, halfHeight, radii, radiiAt)) return true
    val minHalf = min(halfWidth, halfHeight)
    for (k in 0 until 4) {
      val radius = max(min(radii[radiiAt + k], minHalf), 0f)
      if (GlassFieldGeometry.effectiveSmoothing(radius, minHalf, smoothing) > 0f) return false
    }
    return true
  }

  /**
   * Scrive in [out] il contorno del pezzo, in senso orario sullo schermo (y verso il basso) a partire dal
   * lato alto, come coppie x, y. Restituisce quanti **punti** ha scritto.
   *
   * Gli argomenti sono quelli di [GlassFieldGeometry.slab]: stesso centro, stessa mezza taglia, stessi raggi
   * nominali, stesso `smoothing` chiesto. Le riduzioni (raggio a mezzo lato corto, raccordo che il lato
   * lascia spendere) sono le sue.
   */
  fun slab(
    centerX: Float,
    centerY: Float,
    halfWidth: Float,
    halfHeight: Float,
    radii: FloatArray,
    radiiAt: Int,
    smoothing: Float,
    out: FloatArray,
  ): Int {
    val minHalf = min(halfWidth, halfHeight)
    // Il ramo largo del nucleo (F1B.1): un angolo oltre mezzo lato corto, se i raggi stanno nei lati, resta com'è
    // ed è un arco di cerchio. Fino a F1B.2 qui ogni raggio era limitato a mezzo lato, e l'ombra di un fumetto
    // `22/22/22/6` alto 40 dp aveva l'angolo di un altro vetro.
    val wide = GlassFieldGeometry.isWide(halfWidth, halfHeight, radii, radiiAt)
    var points = 0
    // In senso orario dal lato alto: alto-destra, basso-destra, basso-sinistra, alto-sinistra. Per ogni
    // angolo il lato da cui si entra e quello da cui si esce, come direzioni che puntano fuori dal pezzo.
    for (corner in 0 until 4) {
      val nominal: Float
      val entryX: Float
      val entryY: Float
      val exitX: Float
      val exitY: Float
      when (corner) {
        0 -> { nominal = radii[radiiAt + 1]; entryX = 0f; entryY = -1f; exitX = 1f; exitY = 0f }
        1 -> { nominal = radii[radiiAt + 2]; entryX = 1f; entryY = 0f; exitX = 0f; exitY = 1f }
        2 -> { nominal = radii[radiiAt + 3]; entryX = 0f; entryY = 1f; exitX = -1f; exitY = 0f }
        else -> { nominal = radii[radiiAt]; entryX = -1f; entryY = 0f; exitX = 0f; exitY = -1f }
      }
      val radius = if (wide) max(nominal, 0f) else max(min(nominal, minHalf), 0f)
      val s = if (wide) 0f else GlassFieldGeometry.effectiveSmoothing(radius, minHalf, smoothing)
      val reach = GlassFieldGeometry.cornerReach(radius, s)
      val power = GlassFieldGeometry.cornerPower(s)
      // Il vertice dell'angolo e il centro della superellisse, che sta `reach` più in dentro su ogni asse.
      val tipX = centerX + (entryX + exitX) * halfWidth
      val tipY = centerY + (entryY + exitY) * halfHeight
      if (reach <= 0.0001f) {
        out[points * 2] = tipX
        out[points * 2 + 1] = tipY
        points++
        continue
      }
      val coreX = tipX - (entryX + exitX) * reach
      val coreY = tipY - (entryY + exitY) * reach
      val steps = segments(reach)
      val exponent = 2.0 / power
      for (i in 0..steps) {
        val t = (PI / 2.0) * i / steps
        // |x|^n + |y|^n = reach^n: seno e coseno alla 2/n. Con n = 2 è l'arco di cerchio.
        // Fermati a [0, 1] (F3.8b): con 13, 26, 47 o 52 segmenti `(π/2)·i/steps` all'ultimo punto supera π/2 di
        // 2·10⁻¹⁶, il coseno vale −1,6·10⁻¹⁶, e un negativo alla 2/n non intera è NaN. Bastava un punto: la sagoma
        // intera non era più finita e la piattaforma non disegnava niente, cioè la lastra restava **senza ombra** (il
        // pannello `glassSurface` di «Parità», 200 × 120 dp con angoli continui da 28 dp: 26 segmenti sul Tab S9).
        val along = (reach * sin(t).coerceIn(0.0, 1.0).pow(exponent)).toFloat()
        val across = (reach * cos(t).coerceIn(0.0, 1.0).pow(exponent)).toFloat()
        out[points * 2] = coreX + entryX * across + exitX * along
        out[points * 2 + 1] = coreY + entryY * across + exitY * along
        points++
      }
    }
    return points
  }
}

// ------------------------------------------------------------------------------------------------------------
// A riposo: il layer e il nodo
// ------------------------------------------------------------------------------------------------------------

/**
 * L'ombra a riposo di una lastra `Liquid`: **due maschere sfumate in un layer solo**, registrate una volta.
 *
 * ### Cosa c'è nel layer
 * Il contorno del campo ([GlassShadowContour]) disegnato due volte in **bianco**, con due `BlurMaskFilter`:
 * il contatto (stretto, appena scostato) e l'ambiente (largo, scostato in basso), sommati, e poi la sagoma
 * scavata via: sotto il vetro non resta ombra, come fa `ShadowNode` con una maschera sola. Il layer è
 * `Offscreen`, tenuto dalla piattaforma finché non lo si registra di nuovo.
 *
 * ### Cosa non è nel layer: colore e alfa
 * `ShadowNode` registra il colore nel pennello, e un colore che cambia gli rifà la maschera (due sfocature su
 * CPU e un caricamento). Qui le maschere sono sola alfa: il **colore** lo mette il filtro di colore del layer
 * e l'**alfa** la sua proprietà `alpha`, tutte e due in disegno. In F2 una sonda le cambierà più volte al
 * secondo, e non deve costare altro che una proprietà di un `RenderNode`. C'è anche un guadagno di resa: nel
 * layer la maschera usa tutti gli 8 bit, e l'alfa di un'ombra al 4% si applica dopo, in virgola mobile; con
 * l'alfa nel pennello la maschera avrebbe dieci livelli in tutto.
 *
 * Ciò che il layer **non** può separare è il **rapporto** fra le due alfa: le maschere vi si sommano già
 * pesate (un layer ha un'alfa sola). Chi scala le due insieme (forza, comparsa, qualità, rinforzo della
 * sonda) non rifà niente; chi cambia il peso dell'una rispetto all'altra rifà le maschere, come per un
 * raggio. Le separerebbe un layer a due canali con una matrice di colore, ma i canali si mescolano appena la
 * finestra non è sRGB: non vale il rischio per un caso che la ricetta non ha.
 *
 * ### Quando si rifanno le maschere
 * Sagoma (pezzi, raggi, raccordo: quindi anche la taglia), i due raggi, lo scostamento, il rapporto fra le
 * due alfa oltre [GlassShadowWeightStep], una componente che si accende o si spegne. Mai per colore o alfa.
 *
 * ### La lambda di `record` dipende solo da questo layer
 * Registrato una volta non vuol dire eseguito una volta: Compose riesegue la lambda da sé quando la
 * piattaforma ha buttato la display list (`ref/regole.md`, «La lambda di `record` dipende solo dal proprio
 * layer»; è così che è nato il contorno fantasma della 3.x). Per questo la lambda legge soltanto valori
 * catturati alla registrazione e il [path] e i pennelli **di questo oggetto**, che nessun altro riscrive e
 * che cambiano solo un attimo prima di una registrazione nuova dello stesso layer. Niente `Path`, pennello o
 * contenitore condiviso fra superfici: il contorno si calcola in un appoggio, e nel [path] si copia.
 * `GlassShadowTest` lo prova con il doppio della piattaforma di `PhysicsShadowSlotsTest`.
 *
 * @param layer il layer di questa lastra, e di nessun'altra. Chi lo crea lo rilascia.
 */
internal class GlassShadowLayer(private val layer: GraphicsLayer) {

  /** La sagoma registrata, in pixel del layer. La legge la lambda di `record`: è solo di questo oggetto. */
  private val path = Path()

  /** I pennelli delle due maschere e dello scavo: anche questi solo di questo oggetto. */
  private val contactPaint = Paint()
  private val ambientPaint = Paint().apply { blendMode = BlendMode.Plus }
  private val carvePaint = Paint().apply { blendMode = BlendMode.Clear }

  // Ciò che è registrato: se uno di questi non torna, le maschere si rifanno.
  private val recordedPieces = GlassShadowPieces()
  private var recordedContactRadius = Float.NaN
  private var recordedAmbientRadius = Float.NaN
  private var recordedOffsetX = Float.NaN
  private var recordedOffsetY = Float.NaN
  private var recordedWeight = Float.NaN
  private var recorded = false

  // Dove va disegnato ciò che è registrato.
  private val metrics = GlassShadowMetrics()

  // Solo per costruire il path prima di registrare: nessuna lambda li legge.
  private val contour = FloatArray(GlassShadowContour.MaxFloats)
  private val scaledRadii = FloatArray(GlassFieldGeometry.FloatsPerPiece)

  private var tintColor: Color = Color.Unspecified
  private var tint: ColorFilter? = null

  /** Quante volte le maschere sono state registrate: per la diagnostica e per i test. */
  var recordCount: Int = 0
    private set

  init {
    layer.compositingStrategy = CompositingStrategy.Offscreen
  }

  /**
   * Disegna l'ombra di [pieces] con i numeri di [spec], registrando le maschere solo se serve.
   *
   * [scope] è quello del nodo che ospita la lastra: l'origine è il suo angolo in alto a sinistra e i pixel
   * sono i suoi. Va chiamato **prima** del contenuto e fuori dal ritaglio della lastra.
   */
  fun draw(scope: DrawScope, pieces: GlassShadowPieces, spec: GlassShadowSpec) {
    val contactAlpha = finiteUnit(spec.contactAlpha)
    val ambientAlpha = finiteUnit(spec.ambientAlpha)
    val total = contactAlpha + ambientAlpha
    val alpha = (total * spec.color.alpha).coerceIn(0f, 1f)
    if (!(alpha > GlassShadowMinAlpha) || pieces.isEmpty()) return

    // `scope` è anche la densità: i numeri della ricetta sono in dp, il layer è in pixel.
    val contactRadius = finiteLength(with(scope) { spec.contactRadius.toPx() })
    val ambientRadius = finiteLength(with(scope) { spec.ambientRadius.toPx() })
    val offsetX = finiteOffset(with(scope) { spec.offset.x.toPx() })
    val offsetY = finiteOffset(with(scope) { spec.offset.y.toPx() })
    // Il peso del contatto sul totale: è il solo modo in cui le due alfa entrano nella registrazione.
    val weight = contactAlpha / total

    val stale = !recorded ||
      !recordedPieces.sameAs(pieces) ||
      recordedContactRadius != contactRadius ||
      recordedAmbientRadius != ambientRadius ||
      recordedOffsetX != offsetX ||
      recordedOffsetY != offsetY ||
      // Una componente che si accende o si spegne cambia ciò che si disegna, non solo di quanto.
      (weight > 0f) != (recordedWeight > 0f) ||
      (weight < 1f) != (recordedWeight < 1f) ||
      abs(weight - recordedWeight) > GlassShadowWeightStep
    if (stale) {
      record(scope, pieces, contactRadius, ambientRadius, offsetX, offsetY, weight)
    }

    layer.alpha = alpha
    layer.colorFilter = tintFor(spec.color)
    val enlarge = 1f / metrics.resolution
    with(scope) {
      translate(metrics.originX, metrics.originY) {
        if (enlarge == 1f) {
          drawLayer(layer)
        } else {
          scale(enlarge, enlarge, pivot = Offset.Zero) { drawLayer(layer) }
        }
      }
    }
  }

  private fun record(
    scope: DrawScope,
    pieces: GlassShadowPieces,
    contactRadius: Float,
    ambientRadius: Float,
    offsetX: Float,
    offsetY: Float,
    weight: Float,
  ) {
    val drawContact = weight > 0f
    val drawAmbient = weight < 1f
    metrics.resolve(pieces, contactRadius, ambientRadius, offsetX, offsetY, drawContact, drawAmbient)
    buildPath(pieces)

    // Bianco, e il peso nell'alfa del pennello: sommate (`Plus`) le due maschere non superano mai uno, e
    // l'alfa del layer le riporta alle due alfa chieste.
    contactPaint.color = Color.White.copy(alpha = weight)
    contactPaint.blur(metrics.contactBlur)
    ambientPaint.color = Color.White.copy(alpha = 1f - weight)
    ambientPaint.blur(metrics.ambientBlur)

    // Tutto ciò che la lambda legge: valori catturati qui, e il path e i pennelli di questo oggetto.
    val silhouette = path
    val contact = contactPaint
    val ambient = ambientPaint
    val carve = carvePaint
    val contactX = metrics.contactOffsetX
    val contactY = metrics.contactOffsetY
    val ambientX = metrics.ambientOffsetX
    val ambientY = metrics.ambientOffsetY
    with(scope) {
      layer.record(IntSize(metrics.layerWidth, metrics.layerHeight)) {
        val canvas = drawContext.canvas
        if (drawContact) {
          canvas.translate(contactX, contactY)
          canvas.drawPath(silhouette, contact)
          canvas.translate(-contactX, -contactY)
        }
        if (drawAmbient) {
          canvas.translate(ambientX, ambientY)
          canvas.drawPath(silhouette, ambient)
          canvas.translate(-ambientX, -ambientY)
        }
        canvas.drawPath(silhouette, carve)
      }
    }

    recordedPieces.copyFrom(pieces)
    recordedContactRadius = contactRadius
    recordedAmbientRadius = ambientRadius
    recordedOffsetX = offsetX
    recordedOffsetY = offsetY
    recordedWeight = weight
    recorded = true
    recordCount++
  }

  /** La sagoma nel sistema del layer: ogni pezzo spostato dell'origine e portato alla sua risoluzione. */
  private fun buildPath(pieces: GlassShadowPieces) {
    val res = metrics.resolution
    path.rewind()
    for (i in 0 until pieces.count) {
      val at = i * GlassFieldGeometry.FloatsPerPiece
      val halfWidth = pieces.rects[at + 2] * res
      val halfHeight = pieces.rects[at + 3] * res
      if (!(halfWidth > 0f) || !(halfHeight > 0f)) continue
      val centerX = (pieces.rects[at] - metrics.originX) * res
      val centerY = (pieces.rects[at + 1] - metrics.originY) * res
      val minHalf = min(halfWidth, halfHeight)
      for (k in 0 until GlassFieldGeometry.FloatsPerPiece) {
        scaledRadii[k] = pieces.radii[at + k] * res
      }
      // La regola del nucleo: nel ramo largo i raggi restano come sono (archi di cerchio, `isCircular` vero),
      // altrimenti ognuno si ferma a mezzo lato corto.
      if (!GlassFieldGeometry.isWide(halfWidth, halfHeight, scaledRadii, 0)) {
        for (k in 0 until GlassFieldGeometry.FloatsPerPiece) scaledRadii[k] = max(min(scaledRadii[k], minHalf), 0f)
      } else {
        for (k in 0 until GlassFieldGeometry.FloatsPerPiece) scaledRadii[k] = max(scaledRadii[k], 0f)
      }
      val smoothing = pieces.smooth[i]
      if (GlassShadowContour.isCircular(halfWidth, halfHeight, scaledRadii, 0, smoothing)) {
        path.addRoundRect(
          RoundRect(
            left = centerX - halfWidth,
            top = centerY - halfHeight,
            right = centerX + halfWidth,
            bottom = centerY + halfHeight,
            topLeftCornerRadius = CornerRadius(scaledRadii[0]),
            topRightCornerRadius = CornerRadius(scaledRadii[1]),
            bottomRightCornerRadius = CornerRadius(scaledRadii[2]),
            bottomLeftCornerRadius = CornerRadius(scaledRadii[3]),
          ),
          Path.Direction.Clockwise,
        )
      } else {
        val points =
          GlassShadowContour.slab(centerX, centerY, halfWidth, halfHeight, scaledRadii, 0, smoothing, contour)
        path.moveTo(contour[0], contour[1])
        for (j in 1 until points) {
          path.lineTo(contour[j * 2], contour[j * 2 + 1])
        }
        path.close()
      }
    }
  }

  /** Il filtro che colora le maschere bianche: uno per colore, non uno per fotogramma. */
  private fun tintFor(color: Color): ColorFilter {
    val opaque = color.copy(alpha = 1f)
    val current = tint
    if (current != null && tintColor == opaque) return current
    val made = ColorFilter.tint(opaque, BlendMode.SrcIn)
    tintColor = opaque
    tint = made
    return made
  }

  /** Dimentica ciò che è registrato: la prossima chiamata a [draw] rifà le maschere. */
  fun invalidate() {
    recorded = false
  }

  private fun finiteUnit(value: Float): Float = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

  private fun finiteLength(value: Float): Float = if (value.isFinite()) max(value, 0f) else 0f

  private fun finiteOffset(value: Float): Float = if (value.isFinite()) value else 0f
}

/**
 * L'ombra a riposo sotto una lastra `Liquid`: va **prima** della lastra nella catena dei modificatori, fuori
 * dal suo ritaglio (piano 3.3), al posto di `ShadowNode`.
 *
 * @param outline la sagoma ferma nella forma del campo: gli stessi pezzi che riceve il corpo. A ogni disegno
 *   si risolve **prima** di chiedere [shadow].
 * @param shadow i numeri dell'ombra, letti **in disegno**: uno stato letto qui dentro (la forza, il colore
 *   della sonda) ridisegna il layer senza ricomporre e senza rifare le maschere. `null` = nessuna ombra (un
 *   ruolo senza, o una lastra che sta viaggiando e la disegna nello shader).
 */
internal fun Modifier.glassShadow(outline: GlassShadowOutline, shadow: () -> GlassShadowSpec?): Modifier =
  this then GlassShadowElement(outline, shadow)

internal class GlassShadowElement(
  val outline: GlassShadowOutline,
  val shadow: () -> GlassShadowSpec?,
) : ModifierNodeElement<GlassShadowNode>() {

  override fun create(): GlassShadowNode = GlassShadowNode(outline, shadow)

  override fun update(node: GlassShadowNode) {
    node.outline = outline
    node.shadow = shadow
    node.noteChanged()
    node.invalidateDraw()
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "glassShadow"
    properties["outline"] = outline
    properties["shadow"] = shadow
  }

  override fun equals(other: Any?): Boolean =
    this === other || (other is GlassShadowElement && outline == other.outline && shadow == other.shadow)

  override fun hashCode(): Int = 31 * outline.hashCode() + shadow.hashCode()
}

/** I layer appartengono alla finestra. Una maschera in prestito a due nodi è immutabile fino
 * all'uscita di uno dei due: anche alfa e filtro sono proprietà del layer nella display list. */
private class SharedGlassShadow(val context: GraphicsContext) {
  val layer = context.createGraphicsLayer()
  val painter = GlassShadowLayer(layer)
  val outline = GlassShadowPieces()
  var density = 0f
  var spec: GlassShadowSpec? = null
  var users = 0
  val counted = FluidGlassDiagnostics.enabled

  /**
   * F8.58 · La maschera che il primo utente ha lasciato per fare questa, quando quella restava ad altri: chi la tiene
   * ancora e cambia forma nello stesso modo trova qui la compagna che si muove con lui.
   */
  var from: SharedGlassShadow? = null

  /** F8.58 · Questa maschera è nata da due lastre che hanno cambiato forma insieme (vedi [GlassShadowPool.acquire]). */
  var coMoved = false

  /**
   * F8.84 · Quanti dei suoi utenti hanno un'ombra nuova (il loro elemento è cambiato: al cambio di tema la superficie si
   * ricrea) e non l'hanno ancora disegnata. Quando sono tutti, l'ombra cambia per tutti nello stesso fotogramma: vedi
   * `together` in [GlassShadowPool.acquire].
   */
  var changing = 0

  init {
    if (counted) FluidGlassDiagnostics.countLayer(FluidGlassLayerKind.Shadow, 1)
  }

  fun matches(pieces: GlassShadowPieces, paint: GlassShadowSpec, scale: Float) =
    scale == density && paint == spec && outline.sameAs(pieces)
}

private object GlassShadowPool {
  // Solo layer in uso sul filo UI. L'ultimo detach libera anche l'ultimo riferimento alla finestra.
  private val active = mutableListOf<SharedGlassShadow>()

  fun acquire(
    old: SharedGlassShadow?,
    context: GraphicsContext,
    pieces: GlassShadowPieces,
    spec: GlassShadowSpec,
    density: Float,
    /**
     * F8.84 · Tutti gli utenti di [old] hanno un'ombra nuova da disegnare in questo fotogramma (un cambio di tema). Allora
     * la maschera comune si aggiorna sul posto, e chi disegna dopo la trova già uguale alla sua. Fino alla F8.84 il primo
     * ne faceva una nuova e gli altri la raggiungevano: un layer nato a metà fotogramma, che in quel fotogramma non si
     * vedeva (il pomello degli interruttori senza ombra subito dopo il cambio di tema, nelle sezioni con più di uno).
     */
    together: Boolean = false,
  ): SharedGlassShadow {
    if (old != null && old.matches(pieces, spec, density)) return old
    val same = if (GlassCostLevers.shadows) {
      active.firstOrNull { it.context === context && it.matches(pieces, spec, density) }
    } else null
    // F8.58 · Due lastre uguali che cambiano forma insieme, fotogramma dopo fotogramma (le due barre della dissolvenza
    // della tab bar, che con gli elementi condivisi stanno sugli stessi limiti per tutta la piega). La prima che disegna
    // lascia la maschera comune e ne fa una nuova (`from`); la seconda la trova uguale alla sua forma nuova, la raggiunge e
    // libera la vecchia. Al fotogramma dopo da capo: un layer creato e uno liberato a ogni fotogramma del moto (la
    // «fabbrica a ogni fotogramma» dei bilanci, F7.29). Dal secondo passo insieme la seconda non raggiunge più la
    // compagna: tiene la sua maschera, sola, e la aggiorna sul posto, come la prima. Restano due layer finché si muovono
    // insieme, nessuno nuovo. Un passo solo (una forma che si assesta) e il ritorno di una lastra alla forma di un'altra
    // (il tasto premuto che torna a riposo) si uniscono come prima.
    val split = same != null && old != null && old.users == 1 && same.from === old
    if (same != null && !(split && old!!.coMoved)) {
      same.users++
      if (split) same.coMoved = true
      release(old)
      return same
    }
    val entry = if (old != null && (old.users == 1 || together)) old else {
      release(old)
      SharedGlassShadow(context).also {
        it.users = 1
        it.from = old
        active.add(it)
      }
    }
    entry.outline.copyFrom(pieces)
    entry.spec = spec
    entry.density = density
    return entry
  }

  fun release(entry: SharedGlassShadow?) {
    if (entry == null) return
    entry.users--
    if (entry.users > 0) return
    entry.from = null
    active.remove(entry)
    entry.context.releaseGraphicsLayer(entry.layer)
    if (entry.counted) FluidGlassDiagnostics.countLayer(FluidGlassLayerKind.Shadow, -1)
  }
}

/**
 * M4 · Per le prove: chi vuole sapere quale ombra un nodo a riposo disegna, a ogni suo disegno ([GlassShadowNode.draw]:
 * `spec` nullo = nessuna ombra). Un nodo che non si ridisegna non chiama: è proprio ciò che una prova dell'ombra «ferma
 * al 25 % dopo il cambio di pagina» deve vedere. Nullo in produzione: costa un confronto per disegno. Come
 * [glassBodyProbe].
 */
@Volatile
internal var glassShadowDrawProbe: ((node: Any, spec: GlassShadowSpec?) -> Unit)? = null

/** Il nodo conserva la sua iscrizione anche quando un'altra lastra disegna la stessa maschera. */
internal class GlassShadowNode(
  var outline: GlassShadowOutline,
  var shadow: () -> GlassShadowSpec?,
) : DrawModifierNode, Modifier.Node() {

  override val shouldAutoInvalidate: Boolean = false

  private var shared: SharedGlassShadow? = null
  private val pieces = GlassShadowPieces()
  private val census = GlassNodeCensus(FluidGlassNodeKind.Shadow)

  /** F8.84 · La maschera su cui questo nodo è contato fra quelli che cambiano ([SharedGlassShadow.changing]), o null. */
  private var countedOn: SharedGlassShadow? = null

  /** F8.84 · L'elemento è cambiato: l'ombra nuova arriva col prossimo disegno. */
  fun noteChanged() {
    if (countedOn == null) countedOn = shared?.also { it.changing++ }
  }

  private fun drewChange() {
    countedOn?.let { it.changing-- }
    countedOn = null
  }

  override fun ContentDrawScope.draw() {
    pieces.clear()
    with(outline) { resolve(pieces) }
    val paint = shadow()
    glassShadowDrawProbe?.invoke(this, paint)
    val old = shared
    // F8.84: contato prima di disegnare, compreso questo nodo.
    val together = old != null && old.users > 1 && old.changing >= old.users
    drewChange()
    if (paint == null || pieces.isEmpty()) {
      GlassShadowPool.release(old)
      shared = null
    } else {
      val entry = GlassShadowPool.acquire(old, requireGraphicsContext(), pieces, paint, density, together)
      shared = entry
      entry.painter.draw(this, pieces, paint)
    }
    drawContent()
  }

  override fun onAttach() = census.attached()

  override fun onDetach() {
    drewChange()
    GlassShadowPool.release(shared)
    shared = null
    census.detached()
  }
}
