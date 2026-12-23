package dev.antigravity.fluidglass.engine

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.guide.ChromePlaces
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Le misure della fine, quelle della pagina di riferimento (design 4): una colonna sul telefono, sul tablet in piedi e sul telefono
 * sdraiato; due colonne, senza scorrere, sul tablet sdraiato. Tutto e' in dp della sabbia e si converte con [Stage.px]: la scheda del
 * luogo e' quindi una funzione della finestra, e la posa del vetro pure.
 */
@Immutable
internal class FineGeometry(val stage: Stage) {
  private val places = ChromePlaces(stage)
  private val fontScale = stage.density.fontScale

  /** Il tablet sdraiato: due colonne. Un telefono sdraiato e' largo ma basso, e resta a una colonna. */
  val twoColumns: Boolean = stage.landscape && stage.height >= 600f

  /** Il bordo sinistro di titoli, frasi, schede e pannelli: uno solo. */
  val left: Float = places.left
  private val right: Float = places.right
  /** La larghezza della colonna (la sinistra, con due). */
  val column: Float = if (twoColumns) (stage.width - 2 * stage.margin) * .52f else min(right - left, MaxColumn)
  /** La colonna di destra, per chi crea app. */
  val rightColumnX: Float = left + column + 44f
  val rightColumn: Float = right - rightColumnX
  /** Tutta la larghezza, per «Rivedi un passo» sul tablet. */
  val full: Float = right - left

  val titleSize: Float = if (twoColumns) 48f else 38f
  val subtitleSize: Float = if (twoColumns) 20f else 16.5f
  val headingSize: Float = if (twoColumns) 32f else 27f

  private val lift = max(0f, stage.insets.bottom / stage.unit - 28f)
  private val statusBar = stage.insets.top / stage.unit

  /** La linea di base del titolo, sotto il tasto Indietro (una colonna) o accanto (due). */
  val titleBaseline: Float = if (twoColumns) max(80f, statusBar + 52f) else places.backY + ChromePlaces.Radius + titleSize * .98f + 2f
  /** Il titolo, accanto a Indietro sul tablet. */
  val titleInset: Float = if (twoColumns) 76f else 0f
  /** Dalla linea di base del titolo a quella della frase. */
  val subtitleGap: Float = if (twoColumns) 32f * scaled(20f) / 20f else scaled(16.5f) * 1.75f
  val cardGap: Float = if (twoColumns) 26f else 18f

  /** La scala del tablet sdraiato rispetto a quello della pagina (753 dp di altezza). */
  private val tall = if (twoColumns) stage.height / 753f else 1f
  /** Il tablet sdraiato ancora: la riga di «Rivedi un passo» e quella dei tasti larghi in fondo. */
  val stepsTop: Float = stage.height - 122f * tall - lift
  val linksTop: Float = stepsTop - 72f * tall
  /** La colonna di destra: intestazione, schede, pannello. */
  val makersBaseline: Float = titleBaseline
  val tabsTop: Float = titleBaseline + 24f

  /** La scheda del luogo, prima di scorrere. */
  val card: Rect = run {
    val top = titleBaseline + subtitleGap + cardGap
    val height = if (twoColumns) {
      val words = 2 * scaled(20f) * 1.3f + scaled(17f) * 1.4f + 20f
      (linksTop - top - words - 24f).coerceAtLeast(MinCard)
    } else {
      val natural = when {
        stage.largeText -> column * 1.16f
        column > 480f -> min(column * .94f, stage.height * .47f)
        else -> column * .80f
      }
      // Un telefono sdraiato e' basso: la scheda sta in uno schermo.
      if (stage.size.width > stage.size.height) min(natural, max(MinCard, stage.height * .70f)) else natural
    }
    val x = stage.px(left); val y = stage.px(top)
    Rect(Offset(x.roundToInt().toFloat(), y.roundToInt().toFloat()), Size(stage.px(column).roundToInt().toFloat(), stage.px(height).roundToInt().toFloat()))
  }

  private fun scaled(dp: Float) = Stage.scaledType(dp, fontScale)

  companion object {
    const val CardCorner = 30f
    private const val MaxColumn = 560f
    private const val MinCard = 240f

    /** La posa del vetro-guida: la scheda del luogo, col vetro di un luogo. */
    fun pose(stage: Stage, card: Rect): GuidePose {
      val u = stage.unit
      return GuidePose(
        listOf(stage.slab(card.center.x / u, card.center.y / u, card.width / u, card.height / u, CardCorner)),
        GuideMaterial.Place, blend = androidx.compose.ui.unit.Dp(0f),
      )
    }
  }
}
