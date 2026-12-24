package dev.antigravity.fluidglass.contract

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.world.SandLayout
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Le scritte del guscio in questa finestra, misurate col carattere vero nella lingua di adesso (`measureWords`). In dp della sabbia.
 *
 * @param phraseSize il corpo delle frasi. E' piu' piccolo del solito solo dove, se no, al vetro non resterebbe posto.
 * @param phrases quanto e' larga e quante righe prende la frase di ogni passo; la piu' grande, se un passo ne ha due.
 * @param count quanto e' largo «3 di 8».
 */
@Immutable
data class StageWords(val phraseSize: Float, val phrases: Map<Step, Phrase>, val count: Float) {
  @Immutable data class Phrase(val width: Float, val lines: Int)
}

/**
 * La finestra, con le misure della pagina di riferimento.
 *
 * Le misure della pagina sono **dp della sabbia**: un telefono da 360 x 780, un tablet sdraiato da 1205 x 753. Un dp della sabbia vale
 * [unit] pixel; sul tablet in piedi e' 1,3 volte quello di Android (design 7). Chi scrive un passo ragiona in quei dp e converte qui:
 * [at], [circle], [slab]. Pista, cifre, duna e titolo si leggono da [sand]: non si ricalcolano.
 *
 * Due finestre uguali danno due [Stage] uguali, quindi `pose(stage)` e' una funzione pura.
 *
 * **Una regola per tutte le finestre:** nessuna scritta e nessun comando tocca un altro, una goccia o un luogo. Che cosa c'e' gia' lo dice [taken], dove
 * c'e' posto [free], e [fit] ci fa stare una posa.
 *
 * @param insets quanto prendono in pixel barra di stato, barra di navigazione e ritaglio della fotocamera, lato per lato.
 * @param words le scritte misurate. Le mette il guscio; senza, si va a stima: due righe, tre col testo grande.
 */
@Immutable
data class Stage(val size: IntSize, val density: Density, val insets: IntRect = IntRect.Zero, val words: StageWords? = null) {
  val sand: SandLayout = SandLayout(size.width, size.height, density.density, largeText(density.fontScale))

  /** Pixel per dp della sabbia. */
  val unit: Float get() = sand.pxPerDp
  /** La finestra in dp della sabbia. */
  val width: Float get() = sand.width
  val height: Float get() = sand.height
  /** Il tablet sdraiato: titolo su una riga, luoghi affiancati, fine su due colonne. */
  val landscape: Boolean get() = sand.landscape
  /** Il testo di sistema e' molto grande: di solito la frase sale e lascia il posto alla freccia ([SandLayout.raised]). */
  val largeText: Boolean get() = sand.largeText
  /** La griglia unica, in dp della sabbia: nome, frasi, freccia, contatore, schede e pannelli stanno tutti li'. */
  val margin: Float get() = sand.margin

  /** Le gocce crescono con la finestra: 1 sul telefono, 1,2 sul tablet sdraiato, 1,35 oltre 468 dp di larghezza. */
  val dropScale: Float get() = if (landscape) 1.2f else if (width / 360f > 1.3f) 1.35f else 1f

  /** Quanto si sale, in dp della sabbia, quando la barra di navigazione e' piu' alta di quella dei gesti. */
  internal val lift: Float get() = max(0f, insets.bottom / unit - 28f)
  /** La linea di base dell'ultima riga della frase, e il corpo della frase, in dp della sabbia. */
  val phraseY: Float get() = height - lift - if (landscape) 58f else if (sand.raised) 124f else 46f
  val phraseSize: Float get() = words?.phraseSize ?: fullPhrase
  internal val fullPhrase: Float get() = scaledType(if (landscape) 56f else 44f, density.fontScale)

  // --- il guscio: dove stanno i tasti e le scritte, in dp della sabbia

  /** Il margine, o il ritaglio della fotocamera di lato col telefono sdraiato. */
  internal val left: Float get() = max(margin, insets.left / unit + 8f)
  internal val right: Float get() = width - max(margin, insets.right / unit + 8f)
  internal val backY: Float get() = max(if (landscape) 78f else 76f, insets.top / unit + 8f + ButtonRadius)
  internal val nextY: Float get() = height - lift - when { landscape -> 66f; sand.raised -> 56f; else -> 62f }
  internal val countY: Float get() = backY + if (landscape) 6.3f else 5.6f
  /** La frase si ferma prima della freccia; se le sta sopra prende tutta la riga. */
  internal val phraseWidth: Float get() = right - left - if (sand.raised) 0f else 2 * NextRadius + 8f

  /** Quello che il guscio mette in [step], in pixel: indietro, numero, frase, avanti. Niente di un passo ci passa sopra. */
  fun taken(step: Step): List<FluidForm.Slab> = buildList {
    if (step != Step.Drop) add(circle(left + ButtonRadius, backY, ButtonRadius))
    if (step != Step.Drop && step != Step.Engine) {
      val type = scaledType(if (landscape) 18f else 16f, density.fontScale)
      add(box(right - (words?.count ?: (type * 2.9f)), countY - type * .76f, right, countY + type * .2f))
    }
    phrase(step)?.let { add(it) }
    if (step != Step.Drop && step != Step.Place && step != Step.Engine) add(circle(right - NextRadius, nextY, NextRadius))
  }

  private fun phrase(step: Step): FluidForm.Slab? {
    if (step == Step.Engine) return null
    val (wide, lines) = words?.phrases?.get(step) ?: StageWords.Phrase(phraseWidth, if (largeText && !landscape) 3 else 2)
    return box(left, phraseY - (lines - 1 + .76f) * phraseSize, left + wide, phraseY + .22f * phraseSize)
  }

  /** Lo spazio di [step] fra i comandi in alto e la frase in basso, largo quanto la finestra. In pixel. */
  fun free(step: Step): Rect {
    val top = if (step == Step.Drop) max(px(44f), insets.top.toFloat()) else px(backY + ButtonRadius + Gap)
    val words = phrase(step)?.frame?.top; val arrow = if (words == null || step == Step.Drop || step == Step.Place) null else px(nextY - NextRadius)
    val bottom = if (words == null) size.height - max(px(Gap), insets.bottom.toFloat()) else min(words, arrow ?: words) - px(Gap)
    return Rect(insets.left + px(Gap), top, size.width - insets.right - px(Gap), max(top, bottom))
  }

  /** Le due zone del passo 3 dentro [free]: sopra la duna, tutta al sole, e sotto, tutta all'ombra. */
  val sunny: Rect get() = free(Step.Shade).let { it.copy(bottom = max(it.top, px(sand.dune[0] - sand.dune[1] - 2f))) }
  val shady: Rect get() = free(Step.Shade).let { it.copy(top = min(it.bottom, px(sand.dune[0] + sand.dune[1] + 2f))) }

  /**
   * [pose] com'e', se i suoi pezzi stanno sullo schermo e non toccano niente di [taken]. Se no la stessa, spostata e piu' piccola quanto basta per stare
   * in [free]. Le gocce che si tengono per mano restano un gruppo; quelle separate (`blend` zero) si distribuiscono nello spazio che c'e'.
   *
   * @param area se c'e', la posa deve starci dentro tutta: per esempio [sunny].
   */
  fun fit(step: Step, pose: GuidePose, area: Rect? = null): GuidePose {
    val busy = taken(step); val gap = px(Gap) - .5f; val screen = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
    val all = pose.pieces.map { it.frame }.reduce { a, b -> Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom)) }
    fun Rect.holds(r: Rect) = r.left >= left - .5f && r.top >= top - .5f && r.right <= right + .5f && r.bottom <= bottom + .5f
    if (screen.holds(all) && area?.holds(all) != false && pose.pieces.none { p -> busy.any { distance(p, it) < gap } }) return pose
    val room = area ?: free(step); val k = minOf(1f, room.width / all.width, room.height / all.height).coerceAtLeast(.1f)
    val apart = pose.blend.value <= 0f && pose.pieces.size > 1
    // Il riquadro nuovo: dov'era, se ci sta; se no a ridosso del bordo. Chi si distribuisce prende tutto lo spazio nel verso in cui non ci stava.
    fun span(low: Float, high: Float, from: Float, to: Float): Pair<Float, Float> {
      val long = if (apart) min(high - low, to - from) else (high - low) * k
      val start = ((low + high - long) / 2f).coerceIn(from, max(from, to - long)); return start to start + long
    }
    val (x0, x1) = span(all.left, all.right, room.left, room.right); val (y0, y1) = span(all.top, all.bottom, room.top, room.bottom)
    /** Da un bordo all'altro: il primo pezzo resta attaccato al suo, l'ultimo al suo. */
    fun place(low: Float, high: Float, oldLow: Float, oldHigh: Float, from: Float, to: Float): Float {
      val long = high - low; val spare = oldHigh - oldLow - long
      return from + (if (spare > .01f) (low - oldLow) / spare else .5f) * (to - from - long * k)
    }
    return pose.copy(blend = if (pose.blend.isSpecified) pose.blend * k else pose.blend, pieces = pose.pieces.map { p ->
      val f = p.frame; val x = place(f.left, f.right, all.left, all.right, x0, x1); val y = place(f.top, f.bottom, all.top, all.bottom, y0, y1)
      FluidForm.Slab(Rect(x, y, x + f.width * k, y + f.height * k), FluidCornerRadii.all(p.cornerRadii.topLeft * k), p.smoothing)
    })
  }

  private fun box(left: Float, top: Float, right: Float, bottom: Float) = FluidForm.Slab(Rect(px(left), px(top), px(right), px(bottom)), FluidCornerRadii.all(0f), 0f)

  /**
   * Il punto piu' vicino a [center] dove un pezzo grande [piece] sta tutto in vista: sotto la barra di stato e sopra la frase. Per chi
   * trascina; tutto in pixel. Un pezzo piu' grande dello spazio resta in mezzo.
   */
  fun inside(center: Offset, piece: Size): Offset {
    fun within(v: Float, low: Float, high: Float) = if (low > high) (low + high) / 2f else v.coerceIn(low, high)
    val bottom = if (landscape) size.height - max(px(40f), insets.bottom.toFloat()) else px(phraseY - phraseSize * 2f)
    return Offset(
      within(center.x, insets.left + px(6f) + piece.width / 2f, size.width - insets.right - px(6f) - piece.width / 2f),
      within(center.y, max(px(44f), insets.top.toFloat()) + piece.height / 2f, bottom - piece.height / 2f),
    )
  }

  fun px(dp: Float): Float = dp * unit
  fun at(x: Float, y: Float): Offset = Offset(x * unit, y * unit)

  /** Una goccia: centro e raggio in dp della sabbia. */
  fun circle(x: Float, y: Float, radius: Float): FluidForm.Slab = FluidForm.circle(at(x, y), px(radius))

  /** Un pezzo rettangolare: centro, misure e angolo in dp della sabbia. Un angolo a mezzo lato e' una capsula. */
  fun slab(x: Float, y: Float, width: Float, height: Float, corner: Float): FluidForm.Slab {
    val round = corner >= minOf(width, height) / 2f - .01f
    return FluidForm.Slab(
      Rect(px(x - width / 2f), px(y - height / 2f), px(x + width / 2f), px(y + height / 2f)),
      FluidCornerRadii.all(px(corner)), if (round) 0f else CardSmoothing,
    )
  }

  /**
   * Il corpo di una scritta che nella pagina misura [dp]. Segue il testo di sistema con la curva di Android 14, la stessa su ogni versione:
   * prima, al 200%, una frase da 44 diventerebbe da 88 e non starebbe in nessuno schermo.
   */
  fun type(dp: Float): TextUnit = with(density) { (scaledType(dp, fontScale) * unit).toSp() }

  companion object {
    private const val CardSmoothing = .6f
    /** Indietro e avanti: 56 dp; avanti a gesto riuscito cresce fino a 66. */
    internal const val ButtonRadius = 28f
    internal const val NextRadius = 33f
    /** Quanto resta almeno fra il vetro e quello che gli sta attorno. */
    internal const val Gap = 8f

    /** Quanti pixel ci sono fra due sagome con gli angoli tondi; negativo se si toccano. */
    fun distance(a: FluidForm.Slab, b: FluidForm.Slab): Float {
      val ra = min(a.cornerRadii.topLeft, min(a.frame.width, a.frame.height) / 2f); val rb = min(b.cornerRadii.topLeft, min(b.frame.width, b.frame.height) / 2f)
      val dx = abs(a.frame.center.x - b.frame.center.x) - (a.frame.width + b.frame.width) / 2f + ra + rb
      val dy = abs(a.frame.center.y - b.frame.center.y) - (a.frame.height + b.frame.height) / 2f + ra + rb
      return (if (dx > 0f && dy > 0f) hypot(dx, dy) else max(dx, dy)) - ra - rb
    }

    /** Da quale grandezza del testo la frase sale. Vale anche per la sabbia, che le lascia il posto. */
    fun largeText(fontScale: Float): Boolean = fontScale >= 1.3f

    /** Quanto misura una scritta da [dp] col testo di sistema a [fontScale]: al 200% e' la tabella di Android, in mezzo una via dritta. */
    internal fun scaledType(dp: Float, fontScale: Float): Float {
      if (fontScale <= 1f) return dp * fontScale.coerceAtLeast(.85f)
      val double = when {
        dp <= Table.first().first -> dp * 2f
        else -> Table.zipWithNext().firstOrNull { (_, b) -> dp <= b.first }
          ?.let { (a, b) -> a.second + (b.second - a.second) * (dp - a.first) / (b.first - a.first) } ?: dp
      }
      return dp + (double - dp) * (fontScale - 1f).coerceAtMost(1f)
    }

    private val Table = listOf(8f to 16f, 10f to 20f, 12f to 24f, 14f to 26f, 18f to 30f, 20f to 34f, 24f to 36f, 30f to 38f, 100f to 100f)
  }
}
