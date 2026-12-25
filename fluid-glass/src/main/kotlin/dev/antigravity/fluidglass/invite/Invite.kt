package dev.antigravity.fluidglass.invite

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidglass.contract.InviteGesture
import kotlin.coroutines.coroutineContext
import kotlin.math.pow
import kotlinx.coroutines.delay

/**
 * I tempi e la forma del dito, in secondi: quelli della pagina di riferimento (`invita` in `app.js`). Senza Compose.
 *
 * Dopo [Quiet] di quiete il dito compare, si posa, percorre il gesto e se ne va; torna ogni [Period]. [Shown] e' la parte in cui si vede.
 */
internal object InviteTiming {
  const val Quiet = 2.2f
  const val Period = 4.4f
  const val Travel = 1.5f
  const val Shown = 2f
  /** Quando il dito mostrato si posa: li' il gesto puo' far tremare la goccia (`InviteGesture.onTouch`). */
  const val Touch = .35f
  private const val Lift = .35f

  private fun ramp(from: Float, to: Float, x: Float): Float { val t = ((x - from) / (to - from)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

  /** Quanto si vede il dito, da 0 a 1, [c] secondi dopo che e' comparso. */
  fun alpha(c: Float): Float = if (c < 0f) 0f else ramp(0f, .22f, c) * (1f - ramp(Travel, Travel + Lift, c))

  /** Quanta strada del gesto ha fatto: parte dopo un quarto di secondo, con la curva cubica in entrata e in uscita. */
  fun along(c: Float): Float {
    val u = ((c - .25f) / (Travel - .35f)).coerceIn(0f, 1f)
    return if (u < .5f) 4f * u * u * u else 1f - (-2f * u + 2f).pow(3) / 2f
  }

  /** Il dito che si posa sul vetro: si stringe un poco, e si riallarga quando lascia. */
  fun press(c: Float): Float = ramp(.12f, .3f, c) * (1f - ramp(Travel - .1f, Travel + .1f, c))

  /** L'anello di un tocco, da 0 a 1; negativo se non c'e'. */
  fun ring(c: Float): Float = if (c < TapAt || c > TapAt + TapLength) -1f else (c - TapAt) / TapLength

  private const val TapAt = .42f
  private const val TapLength = .7f
}

/**
 * L'invito: un dito leggero mostra il gesto, senza farlo. Torna ogni quattro secondi e sparisce al primo tocco.
 *
 * Il guscio lo compone solo quando ha senso: passo fermo, gesto non ancora riuscito, movimento non ridotto. Sta sopra le scene e sotto il
 * foglio Aspetto, e **non ha nessun nodo dei puntatori**: non prende tocchi e non li guarda. Guardarli, anche solo dividendoli coi fratelli,
 * mette il gesto della scena in coda a questo nodo: quando il guscio toglie l'invito a meta' gesto, il dito della scena viene annullato. Che
 * il dito sia ancora giu' lo dice il guscio, che lo vede passare. Fra un invito e l'altro si aspetta con un ritardo, non contando fotogrammi:
 * da fermo sono zero.
 *
 * @param touches cambia a ogni dito posato: l'invito sparisce e ricomincia ad aspettare.
 * @param touched un dito e' ancora giu', anche fermo: l'attesa comincia quando si alza.
 */
@Composable
internal fun Invite(gesture: InviteGesture, touches: Int, touched: Boolean) {
  val current by rememberUpdatedState(gesture)
  val count by rememberUpdatedState(touches)
  val clock = remember { InviteClock() }

  LaunchedEffect(touches, touched) {
    clock.time = -1f
    if (touched) return@LaunchedEffect
    delay((InviteTiming.Quiet * 1000).toLong())
    while (true) {
      val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
      if (scale <= 0f) return@LaunchedEffect
      clock.at = touches
      var start = 0L
      var shivered = false
      do {
        withFrameNanos { now -> if (start == 0L) start = now; clock.time = (now - start) / 1e9f / scale }
        // Una volta per invito. Se l'invito si interrompe prima, questa riga non ci arriva.
        if (!shivered && clock.time >= InviteTiming.Touch) { shivered = true; current.onTouch?.invoke() }
      } while (clock.time < InviteTiming.Shown)
      clock.time = -1f
      delay(((InviteTiming.Period - InviteTiming.Shown) * 1000).toLong())
    }
  }

  Spacer(
    Modifier.fillMaxSize().drawWithCache {
      val finger = Finger(fingerUnit(IntSize(size.width.toInt(), size.height.toInt()), density))
      onDrawBehind {
        val c = clock.time
        // Un tocco nuovo lo toglie nello stesso fotogramma, prima ancora che il conto riparta.
        if (c >= 0f && clock.at == count) finger.draw(this, current, c)
      }
    },
  )
}

private class InviteClock {
  var time by mutableFloatStateOf(-1f)
  var at by mutableIntStateOf(-1)
}

/** Pixel per dp della sabbia: sul tablet in piedi un dp della sabbia vale 1,3 volte quello di Android (come in `SandLayout`). */
private fun fingerUnit(size: IntSize, density: Float): Float = if (size.height > size.width && size.width / density >= 600f) density * 1.3f else density

/** Il dito della pagina: un disco appena bianco, il bordo bianco, un'ombra morbida. Gli oggetti si fanno una volta per finestra. */
private class Finger(private val unit: Float) {
  private val radius = 21f * unit
  private val shade = Brush.radialGradient(
    0f to Color.Black.copy(alpha = .34f), .55f to Color.Black.copy(alpha = .30f), .72f to Color.Black.copy(alpha = .12f), 1f to Color.Transparent,
    center = Offset.Zero, radius = radius * 1.75f,
  )
  private val rim = Stroke(2.4f * unit)
  private val edge = Stroke(1f * unit)
  private val wave = Stroke(2.8f * unit)

  fun draw(scope: DrawScope, gesture: InviteGesture, c: Float) = with(scope) {
    val alpha = InviteTiming.alpha(c)
    if (alpha <= .005f) return@with
    val e = InviteTiming.along(c)
    val from = gesture.path(0f)
    val to = gesture.path(1f)
    val tap = (to - from).getDistanceSquared() < unit * unit
    val at = gesture.path(if (gesture.accompanies) e * Accompany else e)
    val shrink = 1f - .13f * InviteTiming.press(c)
    if (tap) {
      val r = InviteTiming.ring(c)
      if (r >= 0f) {
        val wide = radius * (1f + 1.3f * r)
        // In un tocco l'anello e' l'unico segno del gesto: resta pieno per buona parte della strada, e sbiadisce alla fine.
        val left = 1f - r * r
        drawCircle(Color.Black, wide + 2f * unit, from, alpha = .28f * left * alpha, style = wave)
        drawCircle(Color.White, wide, from, alpha = .95f * left * alpha, style = wave)
      }
    } else {
      // Una scia di tre ombre dietro: in un colpo d'occhio si vede da che parte va.
      for (k in 3 downTo 1) {
        val back = e - k * .07f
        if (back <= 0f) continue
        val p = gesture.path(if (gesture.accompanies) back * Accompany else back)
        if ((p - at).getDistanceSquared() < radius * radius * .09f) continue
        val a = alpha * (.34f - .09f * k)
        drawCircle(Color.White, radius * shrink * (1f - .13f * k), p, alpha = a)
        drawCircle(Color.Black, radius * shrink * (1f - .13f * k), p, alpha = a * .35f, style = edge)
      }
    }
    translate(at.x, at.y + 3f * unit) { drawCircle(shade, radius * 1.75f * shrink, Offset.Zero, alpha = alpha) }
    drawCircle(Color.White, radius * shrink, at, alpha = .34f * alpha)
    drawCircle(Color.White, radius * shrink, at, alpha = alpha, style = rim)
    // Un filo scuro fuori dal bianco: sulla sabbia bianca del disegno e sul giallo il dito si vede lo stesso.
    drawCircle(Color.Black, radius * shrink + 1.7f * unit, at, alpha = .28f * alpha, style = edge)
  }

  private companion object { const val Accompany = .62f }
}
