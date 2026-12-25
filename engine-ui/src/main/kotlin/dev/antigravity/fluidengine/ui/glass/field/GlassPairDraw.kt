package dev.antigravity.fluidengine.ui.glass.field

import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * R40 · E2 · Quello che la CPU prepara, una volta per fotogramma, per il programma a coppie ([GlassBodyPairs8ShaderString]).
 *
 * Serve a non far fare a ogni pixel il lavoro di tutte le coppie: con otto pezzi sono 28, e quelle che contano in un punto
 * sono quasi sempre nessuna, una o due. Sul Tab S9 (25/12/2026) il programma che le provava tutte andava a un terzo della
 * velocità di quello di prima. Qui si preparano:
 *  - [box]: il riquadro oltre cui non c'è niente da disegnare. Fuori, il pixel esce prima di guardare i pezzi;
 *  - [far]: la distanza dal vetro oltre cui la forma del ponte non si vede più;
 *  - [bridge] e [lens]: per ogni pezzo il suo raggio più grande. Chi è più lontano di così dal pezzo più vicino, in quel
 *    punto non fa coppia con nessuno;
 *  - per l'ombra, l'elenco dei **colli vivi** e le quote delle parti comuni ([share]): dove stanno e quanto pesano non
 *    dipende dal punto, quindi si calcola qui.
 *
 * Riquadro, portata e raggi non cambiano l'immagine: tolgono conti che davano zero. L'ombra si ferma a tre sigma, dove ne
 * resta un millesimo. La prova è `R40E2PairShaderTest`.
 */
internal class GlassPairDraw {
  /** `pieceBridge`: per pezzo il più grande dei suoi raggi di coppia. Zero: un pezzo staccato da tutti. */
  val bridge: FloatArray = FloatArray(GlassFieldMaxPieces)

  /** `pieceLens`: lo stesso, coi raggi su cui si pesano normale e centro. */
  val lens: FloatArray = FloatArray(GlassFieldMaxPieces)

  /** `pairBox`: sinistra, alto, destra, basso. */
  val box: FloatArray = FloatArray(4)

  /** `pairFar`. */
  var far: Float = 0f
    private set

  /**
   * `pairShare`: quanto togliere della parte comune di ogni coppia, nell'ombra (E-281). Zero: i due riquadri non si coprono.
   *
   * L'ombra di più pezzi è la somma delle loro meno ciò che si conta due volte. Toglierlo per tutte le coppie è troppo
   * quando si coprono in cerchio; toglierlo lungo un albero che le collega non lo è mai (limite di Hunter e Worsley), ma
   * scegliere un albero fa scattare l'ombra quando la scelta cambia. Qui c'è la media di tutti gli alberi, ognuno col peso
   * delle sue sovrapposizioni: la quota di una coppia è `peso · resistenza` nella rete dei pezzi (teorema di Kirchhoff). È
   * continua, non dipende dalla lista, e vale uno per ogni coppia che non sta in un cerchio.
   */
  val share: FloatArray = FloatArray(GlassFieldMaxPairs)

  /**
   * `pairListed`: quanto l'ombra segue ancora il conto di [GlassShadowMask8], 0..1. Uno con la fusione di prima
   * ([GlassFieldPlan.pairFold]), e dove un viaggio che si posa su due gocce ([GlassFieldPlan.pairGather]) le ha già
   * raccolte in due posti: ferme le disegna il programma a otto pezzi, e con due gocce che si coprono i due conti
   * differiscono (fino a 24 livelli su 255 sullo scuro). Così l'ombra ci arriva negli ultimi pixel invece di scattare. Tre
   * gocce vere quasi nello stesso posto restano tre: quel conto dipende dalla lista.
   */
  var listed: Float = 0f
    private set

  /** `neckCount`: quanti colli hanno un'ombra. */
  var necks: Int = 0
    private set

  /** `neckAt`: per collo il centro lungo l'asse e di traverso, di quanto le due metà se ne scostano, 1 se l'asse è `x`. */
  val neckAt: FloatArray = FloatArray(GlassFieldMaxPairs * 4)

  /** `neckSize`: per collo i mezzi lati di ogni metà, il suo peso, e il peso del ponte fra i tratti dritti. */
  val neckSize: FloatArray = FloatArray(GlassFieldMaxPairs * 4)

  /** `neckStrip`: per collo i mezzi lati di quel ponte, poi la mezza taglia di tutto il collo. */
  val neckStrip: FloatArray = FloatArray(GlassFieldMaxPairs * 4)

  /**
   * @param visible fin dove il corpo disegna qualcosa fuori dalla sagoma, in pixel: la portata dell'ombra.
   * @param slide di quanto è scostata l'ombra: il punto in cui la si legge può stare così più lontano.
   * @param edge la rampa del contorno ([GlassDrawInputs.aa]).
   */
  fun prepare(plan: GlassFieldPlan, visible: Float, slide: Float, edge: Float): GlassPairDraw {
    bridge.fill(0f)
    lens.fill(0f)
    necks = 0
    shares(plan)
    // Uno uniform ad array si manda intero: niente residui oltre il conteggio, o la catena non si riusa da ferma.
    neckAt.fill(0f)
    neckSize.fill(0f)
    neckStrip.fill(0f)
    var left = Float.MAX_VALUE
    var top = Float.MAX_VALUE
    var right = -Float.MAX_VALUE
    var bottom = -Float.MAX_VALUE
    for (i in 0 until plan.count) {
      val at = i * GlassFieldGeometry.FloatsPerPiece
      left = min(left, plan.rects[at] - plan.rects[at + 2])
      top = min(top, plan.rects[at + 1] - plan.rects[at + 3])
      right = max(right, plan.rects[at] + plan.rects[at + 2])
      bottom = max(bottom, plan.rects[at + 1] + plan.rects[at + 3])
      for (j in 0 until i) {
        val pair = glassPairIndex(i, j)
        val blend = plan.pairBlend[pair]
        val wide = plan.pairWide[pair]
        bridge[i] = max(bridge[i], blend)
        bridge[j] = max(bridge[j], blend)
        lens[i] = max(lens[i], wide)
        lens[j] = max(lens[j], wide)
        // Finché la fusione di prima pesa, il collo dell'ombra ha il raggio mescolato, come la distanza.
        neck(plan, i, j, blend + (plan.blend[i] - blend) * plan.pairFold)
      }
    }
    // Una fusione abbassa la distanza al più di mezzo raggio con otto pezzi, qualunque sia la forma; quella di prima,
    // un pezzo alla volta, di un quarto di raggio per pezzo.
    val dip = plan.pairReach * if (plan.pairFold > 0f) 2f else 0.5f
    far = visible + slide + dip + 1f
    val margin = far + max(edge, 0f)
    box[0] = left - margin
    box[1] = top - margin
    box[2] = right + margin
    box[3] = bottom + margin
    return this
  }

  private val network = DoubleArray(GlassFieldMaxPieces * GlassFieldMaxPieces)
  private val inverse = DoubleArray(GlassFieldMaxPieces * GlassFieldMaxPieces)

  /** Quanto ogni pezzo vale da solo: uno, o meno se altri gli coincidono sopra. Due copie valgono mezzo ciascuna. */
  private val single = FloatArray(GlassFieldMaxPieces)

  /** Riempie [share] e [single] dai riquadri di [plan]. */
  private fun shares(plan: GlassFieldPlan) {
    listed = plan.pairFold
    share.fill(0f)
    single.fill(1f)
    network.fill(0.0)
    val n = plan.count
    val rects = plan.rects
    var overlaps = false
    for (i in 1 until n) for (j in 0 until i) {
      val a = i * GlassFieldGeometry.FloatsPerPiece
      val b = j * GlassFieldGeometry.FloatsPerPiece
      val wide = min(rects[a] + rects[a + 2], rects[b] + rects[b + 2]) - max(rects[a] - rects[a + 2], rects[b] - rects[b + 2])
      val high = min(rects[a + 1] + rects[a + 3], rects[b + 1] + rects[b + 3]) - max(rects[a + 1] - rects[a + 3], rects[b + 1] - rects[b + 3])
      if (wide <= 0f || high <= 0f) continue
      val areaI = 4f * rects[a + 2] * rects[a + 3]
      val areaJ = 4f * rects[b + 2] * rects[b + 3]
      val common = (wide * high / min(areaI, areaJ)).coerceIn(0f, 1f)
      if (common <= 0f) continue
      overlaps = true
      val alike = (wide * high / max(areaI, areaJ)).coerceIn(0f, 1f)
      // Due pezzi quasi uguali sono quasi uno: il loro filo è fortissimo, e la quota della loro parte comune va a uno.
      val wire = common / (1f - alike + 0.001f)
      share[glassPairIndex(i, j)] = wire
      network[i * n + j] -= wire.toDouble()
      network[j * n + i] -= wire.toDouble()
      network[i * n + i] += wire.toDouble()
      network[j * n + j] += wire.toDouble()
      // Solo le copie vere: due gocce che si coprono per metà restano due.
      val twin = alike.let { it * it * it * it }.let { it * it }
      single[i] += twin
      single[j] += twin
    }
    if (!overlaps) return
    var places = 0f
    for (i in 0 until n) {
      single[i] = 1f / single[i]
      places += single[i]
    }
    val gathered = ((places - 2f) / GatheredPlaces).coerceIn(0f, 1f)
    listed = max(listed, plan.pairGather * (1f - gathered * gathered * (3f - 2f * gathered)))
    invert(n)
    for (i in 1 until n) for (j in 0 until i) {
      val pair = glassPairIndex(i, j)
      if (share[pair] <= 0f) continue
      val resistance = inverse[i * n + i] + inverse[j * n + j] - 2.0 * inverse[i * n + j]
      share[pair] = (share[pair] * resistance).coerceIn(0.0, 1.0).toFloat()
    }
  }

  /** L'inversa di [network] in [inverse]. La diagonale cresce di un nulla: una rete staccata, da sola, non si inverte. */
  private fun invert(n: Int) {
    inverse.fill(0.0)
    for (i in 0 until n) {
      network[i * n + i] += 1e-6
      inverse[i * n + i] = 1.0
    }
    // Simmetrica e definita positiva: Gauss-Jordan senza scambi di righe.
    for (k in 0 until n) {
      val pivot = 1.0 / network[k * n + k]
      for (c in 0 until n) {
        network[k * n + c] *= pivot
        inverse[k * n + c] *= pivot
      }
      for (r in 0 until n) {
        if (r == k) continue
        val factor = network[r * n + k]
        if (factor == 0.0) continue
        for (c in 0 until n) {
          network[r * n + c] -= factor * network[k * n + c]
          inverse[r * n + c] -= factor * inverse[k * n + c]
        }
      }
    }
  }

  // Un punto e due somme per volta, senza oggetti: gira a ogni fotogramma di un trascinamento.
  private var pointX = 0f
  private var pointY = 0f
  private var area2 = 0f
  private var momentY = 0f
  private var spreadX = 0f
  private var spreadY = 0f

  private fun edge(x0: Float, y0: Float, x1: Float, y1: Float) {
    val cr = x0 * y1 - x1 * y0
    area2 += cr
    momentY += (y0 + y1) * cr
    spreadX += (x0 * x0 + x0 * x1 + x1 * x1) * cr
    spreadY += (y0 * y0 + y0 * y1 + y1 * y1) * cr
  }

  /** `glassNeckPoint`: il punto a distanza [a] da un capo e [b] dall'altro. */
  private fun point(a: Float, b: Float, r: Float, c: Float, anchor: Float) {
    val pa = a + r
    val pb = b + r
    pointX = (pa * pa - pb * pb) / (4f * c)
    pointY = sqrt(max(pa * pa - (pointX + c) * (pointX + c), 0f)) - anchor
  }

  /**
   * La parte di `glassShadowNeck` ([GlassShadowNeckBlock]) che non dipende dal punto, riga per riga: le stesse formule, e
   * chi tocca una tocca l'altra. `R40E2PairShaderTest` confronta le due ombre.
   */
  private fun neck(plan: GlassFieldPlan, i: Int, j: Int, k: Float) {
    if (k <= 0.0001f) return
    val rects = plan.rects
    val a = i * GlassFieldGeometry.FloatsPerPiece
    val b = j * GlassFieldGeometry.FloatsPerPiece
    val apartX = abs(rects[a] - rects[b]) - (rects[a + 2] + rects[b + 2])
    val apartY = abs(rects[a + 1] - rects[b + 1]) - (rects[a + 3] + rects[b + 3])
    val alongX = apartX >= apartY
    val depth = -max(apartX, apartY)
    val rI = corner(plan, i)
    val rJ = corner(plan, j)
    val r = 0.5f * (rI + rJ)
    if (r <= 0.001f) return
    val c = max(max(2f * r - depth, 0f) * 0.5f, 0.001f * r)
    val gap = 2f * (c - r)
    if (gap > 0f && k <= gap) return
    val u = if (alongX) 0 else 1
    val v = 1 - u
    val puI = rects[a + u]
    val puJ = rects[b + u]
    val toward = if (puI < puJ) 1f else -1f
    val midU = 0.5f * (puI + toward * rects[a + 2 + u] + puJ - toward * rects[b + 2 + u])
    val lowI = rects[a + v] - rects[a + 2 + v]
    val lowJ = rects[b + v] - rects[b + 2 + v]
    val highI = rects[a + v] + rects[a + 2 + v]
    val highJ = rects[b + v] + rects[b + 2 + v]
    val midV = 0.5f * (max(lowI, lowJ) + min(highI, highJ))
    val straight = max(min(highI - rI, highJ - rJ) - max(lowI + rI, lowJ + rJ), 0f)

    val kk = min(k, 1.6f * c)
    val joined = gap <= 0f || kk >= 2f * gap
    val tEnd = if (joined) 0f else sqrt(max(kk * (2f * gap - kk), 0f))
    val lowX = if (c >= r) r - c else 0f
    var lowY = if (c >= r) 0f else sqrt(max(r * r - c * c, 0f))
    point(0f, kk, r, c, 0f)
    val footX = pointX
    var footY = pointY
    val anchor = 0.5f * (footY + lowY)
    footY -= anchor
    lowY -= anchor
    area2 = 0f
    momentY = 0f
    spreadX = 0f
    spreadY = 0f
    var prevX = footX
    var prevY = footY
    for (m in 1..3) {
      val t = kk + (tEnd - kk) * m / 3f
      val near = (kk - t) * (kk - t) / (4f * kk)
      point(near, near + t, r, c, anchor)
      if (m == 3 && joined) pointX = 0f
      edge(prevX, prevY, pointX, pointY)
      prevX = pointX
      prevY = pointY
    }
    if (joined && c >= r) {
      edge(prevX, prevY, 0f, -anchor)
      prevX = 0f
      prevY = -anchor
    }
    edge(prevX, prevY, lowX, lowY)
    // L'arco del capo, dal punto più basso al piede: tre punti in mezzo, per bisezione dell'angolo.
    val hubX = -c
    val hubY = -anchor
    val e0 = hypot(lowX - hubX, lowY - hubY)
    val e0X = (lowX - hubX) / e0
    val e0Y = (lowY - hubY) / e0
    val e1 = hypot(footX - hubX, footY - hubY)
    val e1X = (footX - hubX) / e1
    val e1Y = (footY - hubY) / e1
    val half = hypot(e0X + e1X, e0Y + e1Y)
    val halfX = (e0X + e1X) / half
    val halfY = (e0Y + e1Y) / half
    val first = hypot(e0X + halfX, e0Y + halfY)
    val second = hypot(halfX + e1X, halfY + e1Y)
    val arc1X = hubX + r * (e0X + halfX) / first
    val arc1Y = hubY + r * (e0Y + halfY) / first
    val arc2X = hubX + r * halfX
    val arc2Y = hubY + r * halfY
    val arc3X = hubX + r * (halfX + e1X) / second
    val arc3Y = hubY + r * (halfY + e1Y) / second
    edge(lowX, lowY, arc1X, arc1Y)
    edge(arc1X, arc1Y, arc2X, arc2Y)
    edge(arc2X, arc2Y, arc3X, arc3Y)
    edge(arc3X, arc3Y, footX, footY)

    var halfU = 0f
    var halfV = 0f
    var density = 0f
    var rise = 0f
    val area = 0.5f * area2
    if (abs(area) > 0.000001f && (gap <= 0f || kk > gap)) {
      val centre = momentY / (6f * area)
      halfU = max(sqrt(3f * max(spreadX / (12f * area), 0f)), 0.001f)
      halfV = max(sqrt(3f * max(spreadY / (12f * area) - centre * centre, 0f)), 0.001f)
      density = abs(area) / (2f * halfU * halfV)
      rise = 0.5f * straight + anchor + centre
    }
    var filled = 0f
    if (straight > 0f && gap > 0f && k > gap) {
      val t = sqrt(max(k * (2f * gap - k), 0f))
      filled = (if (k >= 2f * gap) gap else (k - t) * (k - t) / (2f * k)) / gap
    }
    if (density <= 0f && filled <= 0f) return
    val at = necks++ * 4
    neckAt[at] = midU
    neckAt[at + 1] = midV
    neckAt[at + 2] = rise
    neckAt[at + 3] = if (alongX) 1f else 0f
    neckSize[at] = halfU
    neckSize[at + 1] = halfV
    // Due copie coincidenti di una goccia fanno due volte lo stesso collo: insieme ne valgono uno.
    val once = 1f + (single[i] * single[j] - 1f) * (1f - plan.pairFold)
    neckSize[at + 2] = density * once
    neckSize[at + 3] = filled * once
    neckStrip[at] = 0.5f * max(gap, 0f)
    neckStrip[at + 1] = 0.5f * straight
    neckStrip[at + 2] = max(halfU, if (filled > 0f) 0.5f * gap else 0f)
    neckStrip[at + 3] = max(if (density > 0f) abs(rise) + halfV else 0f, if (filled > 0f) 0.5f * straight else 0f)
  }

  private fun corner(plan: GlassFieldPlan, index: Int): Float {
    val at = index * GlassFieldGeometry.FloatsPerPiece
    val limit = min(plan.rects[at + 2], plan.rects[at + 3])
    var sum = 0f
    for (side in at until at + 4) sum += min(max(plan.radii[side], 0f), limit)
    return sum / 4f
  }

  private companion object {
    /** Da quanti posti oltre i due l'ombra comincia a seguire quella delle due gocce ferme: gli ultimi pixel del viaggio. */
    const val GatheredPlaces = 0.3f
  }
}

/** Gli uniform che ha solo il nucleo a coppie ([GlassFieldKernelPairs]), dopo quelli della geometria a otto pezzi. */
internal fun RuntimeShader.setGlassPairField(plan: GlassFieldPlan, draw: GlassPairDraw, edge: Float) {
  setFloatUniform("pairBlend", plan.pairBlend)
  setFloatUniform("pairWide", plan.pairWide)
  setFloatUniform("pairReach", plan.pairReach)
  setFloatUniform("pairFold", plan.pairFold)
  setFloatUniform("pieceBridge", draw.bridge)
  setFloatUniform("pieceLens", draw.lens)
  setFloatUniform("pairFar", draw.far)
  setFloatUniform("pairEdge", edge)
}

/** Le parti comuni e i colli vivi, per la maschera dell'ombra ([GlassShadowMaskPairs]). */
internal fun RuntimeShader.setGlassPairShadow(draw: GlassPairDraw) {
  setFloatUniform("pairShare", draw.share)
  setFloatUniform("pairListed", draw.listed)
  setFloatUniform("neckCount", draw.necks.toFloat())
  setFloatUniform("neckAt", draw.neckAt)
  setFloatUniform("neckSize", draw.neckSize)
  setFloatUniform("neckStrip", draw.neckStrip)
}
