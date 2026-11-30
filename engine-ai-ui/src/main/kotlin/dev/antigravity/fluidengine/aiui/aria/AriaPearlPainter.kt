package dev.antigravity.fluidengine.aiui.aria

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.asComposeShader
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Il pittore della Perla: disegna la goccia dai numeri di [AriaPearlUniforms]. Con lo shader un rettangolo solo, grande
 * quanto il riquadro dei pezzi più l'ombra e l'alone (di solito metà del quadrato); senza, le sagome colorate.
 *
 * Lo shader lo riceve ([shader]), non lo chiede: il verdetto del compilatore si chiede fuori dal disegno
 * (`FluidGlassPearl.bodyUsable`, in composizione), e qui dentro non c'è nessuna sonda. Fino a F9.15 il primo disegno
 * della prima Perla di un processo provava e costruiva i due programmi (Sol 6 della review).
 *
 * Tiene pennello, tracciato e colori: niente allocazioni per fotogramma.
 */
internal class AriaPearlPainter {
  /**
   * Lo shader del corpo della goccia, quello condiviso del processo (`FluidGlassPearl.bodyShader`), o `null` per il
   * disegno a sagome: sotto Android 13, o se il compilatore del dispositivo rifiuta la sorgente. Lo scrive chi monta la
   * Perla, fuori dal disegno.
   */
  var shader: RuntimeShader? = null

  private var brush: ShaderBrush? = null
  private var brushFor: RuntimeShader? = null
  private val path = Path()
  private val piece = Path()
  private val rings = Path()
  private val matrix = Matrix()
  private var gradient: Brush? = null
  private var gradientKey = Float.NaN
  private var gradientSide = 0f
  private var gradientLum = Float.NaN

  /** Vero se l'ultimo disegno ha usato lo shader; falso col ripiego a sagome. Per le prove. */
  var shaded: Boolean = false
    private set

  /** Il rettangolo dell'ultimo disegno, in pixel del nodo: quanto si è dipinto davvero. Per le prove del costo. */
  var lastRect: Rect = Rect.Zero
    private set

  /**
   * Disegna la goccia col centro nel centro del nodo e il lato di [side] pixel. Disegna anche fuori dal quadrato del
   * segno (luce e alone), mai oltre un quarto del lato per parte: in tutto una volta e mezza il lato.
   */
  fun DrawScope.drawPearl(u: AriaPearlUniforms, side: Float) {
    if (!u.visible || side <= 0f) {
      lastRect = Rect.Zero
      return
    }
    val unit = side / 2f
    val cx = size.width / 2f + u.shake * unit
    val cy = size.height / 2f
    val shader = shader
    if (shader == null) {
      shaded = false
      drawShapes(u, cx, cy, unit)
      return
    }
    shaded = true
    val limit = MaxReach * unit
    val left = max(floor(cx + (u.box[0] - u.reach) * unit), floor(size.width / 2f - limit))
    val top = max(floor(cy + (u.box[1] - u.reach) * unit), floor(size.height / 2f - limit))
    val right = min(ceil(cx + (u.box[2] + u.reach) * unit), ceil(size.width / 2f + limit))
    val bottom = min(ceil(cy + (u.box[3] + u.reach) * unit), ceil(size.height / 2f + limit))
    if (right <= left || bottom <= top) {
      lastRect = Rect.Zero
      return
    }
    lastRect = Rect(left, top, right, bottom)
    shader.setFloatUniform("uCenter", cx, cy)
    shader.setFloatUniform("uUnit", unit)
    shader.setFloatUniform("uPc", u.pieces)
    shader.setFloatUniform("uPr", u.shapes)
    shader.setFloatUniform("uRot", u.turns)
    shader.setFloatUniform("uW2", u.waves[0], u.waves[1])
    shader.setFloatUniform("uW3", u.waves[2], u.waves[3])
    shader.setFloatUniform("uW4", u.waves[4], u.waves[5])
    shader.setFloatUniform("uCA", u.tones[0], u.tones[1], u.tones[2])
    shader.setFloatUniform("uCB", u.tones[3], u.tones[4], u.tones[5])
    shader.setFloatUniform("uCC", u.tones[6], u.tones[7], u.tones[8])
    shader.setFloatUniform("uLight", u.light[0], u.light[1])
    shader.setFloatUniform("uFlow", u.flow)
    shader.setFloatUniform("uLum", u.lum)
    shader.setFloatUniform("uBevel", u.bevel)
    shader.setFloatUniform("uDome", u.dome)
    shader.setFloatUniform("uTint", u.tint)
    shader.setFloatUniform("uEmis", u.emission)
    shader.setFloatUniform("uGlow", u.glow)
    shader.setFloatUniform("uContact", u.contact)
    shader.setFloatUniform("uVeil", u.veil)
    shader.setFloatUniform("uCast", u.cast)
    shader.setFloatUniform("uDetail", u.detail)
    shader.setFloatUniform("uFiloW", u.filoWidth)
    shader.setFloatUniform("uFilo", u.filo)
    shader.setFloatUniform("uAlone", u.alone)
    shader.setFloatUniform("uSolid", u.solid)
    val paint = brush.takeIf { brushFor === shader } ?: ShaderBrush(shader.asComposeShader()).also { brush = it; brushFor = shader }
    drawRect(brush = paint, topLeft = Offset(left, top), size = Size(right - left, bottom - top))
  }

  /**
   * Il ripiego senza AGSL (sotto Android 13, o se il compilatore rifiuta gli shader): le sagome colorate e pulite, senza
   * vetro. Ogni pezzo è il suo cerchio, il suo ovale o la sua capsula ([ariaShapeLongRadius]), tutti riempiti dallo
   * stesso gradiente dei tre toni di Aria (lungo la stessa diagonale del colore che scorre nello shader); i pezzi
   * accesi sono schiariti. Niente ponti fra le gocce, niente lente, niente ombra: le sagome restano, la materia no. È
   * la stessa regola del vetro `Classic`.
   */
  private fun DrawScope.drawShapes(u: AriaPearlUniforms, cx: Float, cy: Float, unit: Float) {
    path.rewind()
    var hollow = false
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    for (i in 0 until AriaPieces) {
      val o = i * 4
      val hw = u.pieces[o + 2] * unit
      val hh = u.pieces[o + 3] * unit
      if (min(hw, hh) < AriaPearlSim.MinPiece * unit) continue
      val x = cx + u.pieces[o] * unit
      val y = cy + u.pieces[o + 1] * unit
      val r = min(u.shapes[o] * unit, min(hw, hh))
      val long = ariaShapeLongRadius(hw, hh, r)
      val round = RoundRect(Rect(x - hw, y - hh, x + hw, y + hh), if (hw >= hh) CornerRadius(long, r) else CornerRadius(r, long))
      val cos = u.turns[i * 2]
      val sin = u.turns[i * 2 + 1]
      // Un pezzo col foro è un anello (il cerchio di «finito»): la sua sagoma e il cerchio di dentro, in un tracciato
      // suo a riempimento pari-dispari. Nel tracciato degli altri pezzi, che si riempie per avvolgimento perché i pezzi
      // si sovrappongono, il foro si richiuderebbe. Col foro più largo del pezzo non c'è niente da disegnare: è
      // l'anello parcheggiato, senza spessore.
      val hole = u.shapes[o + 2] * unit
      if (hole > 0f) {
        if (hole >= min(hw, hh)) continue
        if (!hollow) {
          // `rewind` rimette il riempimento di serie: lo si dice ogni volta.
          rings.rewind()
          rings.fillType = PathFillType.EvenOdd
          hollow = true
        }
        rings.addRoundRect(round)
        rings.addOval(Rect(x - hole, y - hole, x + hole, y + hole))
      } else if (sin == 0f) {
        path.addRoundRect(round)
      } else {
        piece.rewind()
        piece.addRoundRect(round)
        matrix.reset()
        matrix.translate(x, y)
        matrix.rotateZ(Math.toDegrees(kotlin.math.atan2(sin, cos).toDouble()).toFloat())
        matrix.translate(-x, -y)
        piece.transform(matrix)
        path.addPath(piece)
      }
      val reach = max(hw, hh)
      left = min(left, x - reach)
      top = min(top, y - reach)
      right = max(right, x + reach)
      bottom = max(bottom, y + reach)
    }
    if (left > right) {
      lastRect = Rect.Zero
      return
    }
    lastRect = Rect(left, top, right, bottom)
    val fill = shapesBrush(u, cx - u.shake * unit, cy, unit)
    drawPath(path, fill)
    if (hollow) drawPath(rings, fill)
    // I pezzi accesi: un velo chiaro sopra la loro sagoma. Un anello non si vela: il velo ne chiuderebbe il foro.
    for (i in 0 until AriaPieces) {
      val o = i * 4
      val light = u.shapes[o + 3]
      if (light <= 0.02f || u.shapes[o + 2] > 0f) continue
      val hw = u.pieces[o + 2] * unit
      val hh = u.pieces[o + 3] * unit
      if (min(hw, hh) < AriaPearlSim.MinPiece * unit || u.turns[i * 2 + 1] != 0f) continue
      val x = cx + u.pieces[o] * unit
      val y = cy + u.pieces[o + 1] * unit
      val r = min(u.shapes[o] * unit, min(hw, hh))
      val long = ariaShapeLongRadius(hw, hh, r)
      // Un pezzo acceso è schiarito; uno bianco pieno (`solid`, «finito» da piccola) è bianco, e sul chiaro tiene un
      // bordo del suo colore, se no sparirebbe nel fondo.
      val keep = 1f - ShapesSolidRim * u.solid * u.lum
      drawRoundRect(
        color = Color.White,
        topLeft = Offset(x - hw * keep, y - hh * keep),
        size = Size(hw * 2f * keep, hh * 2f * keep),
        cornerRadius = if (hw >= hh) CornerRadius(long * keep, r * keep) else CornerRadius(r * keep, long * keep),
        alpha = (light * (ShapesLightAlpha + (ShapesSolidAlpha - ShapesLightAlpha) * u.solid)).coerceIn(0f, 1f),
      )
    }
  }

  /** Il gradiente delle sagome: si rifà solo quando cambiano la misura, il lato del tema o il rosso dell'errore. */
  private fun shapesBrush(u: AriaPearlUniforms, cx: Float, cy: Float, unit: Float): Brush {
    val key = u.tones[0] + u.tones[4] * 2f + u.tones[8] * 4f
    gradient?.let { if (key == gradientKey && unit == gradientSide && u.lum == gradientLum) return it }
    // Sul chiaro i toni si fanno più fondi, come la tinta dello shader: la sagoma deve staccare dal fondo.
    val bright = u.lum * u.lum
    val deepR = (u.tones[0] + u.tones[3]) * 0.5f * 0.56f
    val deepG = (u.tones[1] + u.tones[4]) * 0.5f * 0.56f
    val deepB = (u.tones[2] + u.tones[5]) * 0.5f * 0.56f
    fun tone(i: Int): Color {
      val k = 0.58f * bright
      val gain = 1f - 0.14f * bright
      return Color(
        red = ((u.tones[i] + (deepR - u.tones[i]) * k) * gain).coerceIn(0f, 1f),
        green = ((u.tones[i + 1] + (deepG - u.tones[i + 1]) * k) * gain).coerceIn(0f, 1f),
        blue = ((u.tones[i + 2] + (deepB - u.tones[i + 2]) * k) * gain).coerceIn(0f, 1f),
      )
    }
    val dx = ShapesAxisX * unit
    val dy = ShapesAxisY * unit
    return Brush.linearGradient(
      0f to tone(0), 0.5f to tone(3), 1f to tone(6),
      start = Offset(cx - dx, cy - dy),
      end = Offset(cx + dx, cy + dy),
    ).also {
      gradient = it
      gradientKey = key
      gradientSide = unit
      gradientLum = u.lum
    }
  }

  companion object {
    /** Oltre una volta e mezza il mezzo lato dal centro non si disegna niente: il margine del prototipo, [AriaPearl.DrawBox]. */
    private const val MaxReach = AriaPearl.DrawBox

    /** Fino a questo rapporto fra i lati un pezzo, nel disegno a sagome, è un ovale. */
    const val ShapesOvalAspect = 1.25f

    /** Da questo rapporto in su è una capsula, coi fianchi dritti: una riga, una colonna. */
    const val ShapesCapsuleAspect = 1.6f

    /**
     * Il raggio degli angoli lungo il **lato lungo** di un pezzo nel disegno a sagome ([halfW] × [halfH] i mezzi lati,
     * [short] il raggio lungo il lato corto, cioè il mezzo lato corto): il mezzo lato lungo per un pezzo quasi tondo
     * (con i due raggi uguali ai due mezzi lati il rettangolo arrotondato è un'ellisse), [short] per una capsula, e in
     * mezzo una via di mezzo, senza scatti mentre una riga si allunga.
     *
     * Perché: nello shader un pezzo più largo che alto è una goccia, perché il bordo ha la sua fascia, il suo filo e la
     * sua onda. A sagome piene lo stesso pezzo, disegnato come capsula, ha due tratti dritti: lo «Scossone» (0,62 × 0,57)
     * diventava una lapide con la testa piatta (Opus 13 della review).
     */
    fun ariaShapeLongRadius(halfW: Float, halfH: Float, short: Float): Float {
      val long = max(halfW, halfH)
      val small = min(halfW, halfH)
      if (small <= 0f || long <= short) return short
      val t = ((long / small - ShapesOvalAspect) / (ShapesCapsuleAspect - ShapesOvalAspect)).coerceIn(0f, 1f)
      val capsule = t * t * (3f - 2f * t)
      return long + (short - long) * capsule
    }

    /** Quanto schiarisce un pezzo acceso al massimo, nel disegno a sagome. */
    private const val ShapesLightAlpha = 0.42f

    /** Quanto è bianco un pezzo acceso e pieno (`solid`), e quanto bordo del suo colore tiene sul chiaro. */
    private const val ShapesSolidAlpha = 0.96f
    private const val ShapesSolidRim = 0.26f

    // L'asse del gradiente: la diagonale (0,34; 0,40) lungo cui scorre il colore nello shader, da un capo all'altro.
    private const val ShapesAxisX = 0.617f
    private const val ShapesAxisY = 0.726f
  }
}
