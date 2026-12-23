package dev.antigravity.fluidglass.places

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.PlaceVeil
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.guide.Spring
import dev.antigravity.fluidglass.world.SandPalette
import kotlin.math.abs
import kotlin.math.floor

/**
 * La luce che si vede in un luogo. Il comando dice l'ora, e la luce ci va con una molla: un tocco lontano sulla pista non la fa saltare.
 *
 * **Il giorno e la notte sono due rese diverse**, e fra una e l'altra (le 5:24 e le 19:48) la sabbia passa di netto. Qui, attraversando quel
 * confine, si vedono tutte e due per un terzo di secondo, la notte sopra il giorno: e' il sole che cala, non una lampadina che si spegne.
 *
 * L'ora puo' passare le 24: e' il giorno dopo, e la sabbia lo sa.
 */
@Stable
internal class PlaceLight(hour: Float) {
  private val sun = Spring(hour, .002f, Follow)
  private val dusk = Spring(if (isNight(hour)) 1f else 0f, .004f, Dusk)

  /** L'ora che si vede. Cambia a ogni fotogramma: si legge disegnando. */
  var hour: Float by mutableFloatStateOf(hour); private set
  /** Quanta notte c'e', da 0 a 1. */
  var night: Float by mutableFloatStateOf(dusk.value); private set

  val isMoving: Boolean get() = !sun.isResting || !dusk.isResting

  /** La luce va a quell'ora. Un salto grande (un tocco sulla pista) prende un po' piu' di tempo del dito che trascina. */
  fun aim(hour: Float, spring: GuideSpring = if (abs(hour - sun.value) > Leap) Jump else Follow) { sun.spec = spring; sun.aim(hour) }
  /** L'ora la scrive chi chiama, a ogni fotogramma; il tramonto si fa lo stesso a poco a poco. */
  fun put(hour: Float) { sun.snap(hour); show() }
  /** Tutto li', subito. */
  fun snap(hour: Float) { sun.snap(hour); finish() }
  fun finish() { sun.snap(sun.target); dusk.snap(if (isNight(sun.value)) 1f else 0f); show() }

  /** Vero finche' c'e' ancora da muovere. */
  fun advance(dt: Float): Boolean {
    sun.advance(dt)
    dusk.aim(if (isNight(sun.value)) 1f else 0f); dusk.advance(dt)
    show()
    return isMoving
  }

  private fun show() { dusk.aim(if (isNight(sun.value)) 1f else 0f); hour = sun.value; night = dusk.value }

  /** Il luogo [key] dentro [piece] con questa luce: sempre tre posti, il suo e' l'ultimo. Durante il tramonto ne prende due. */
  fun views(piece: FluidForm.Slab, key: String, veil: PlaceVeil?): List<PlaceView> {
    val n = night
    return when {
      n <= 0f -> listOf(NoPlace, NoPlace, placeIn(piece, key, dayHour(hour), 1f, veil))
      n >= 1f -> listOf(NoPlace, NoPlace, placeIn(piece, key, nightHour(hour), 1f, veil))
      else -> listOf(NoPlace, placeIn(piece, key, dayHour(hour), 1f, veil), placeIn(piece, key, nightHour(hour), n, veil))
    }
  }

  internal companion object {
    /** La luce sotto il dito che trascina il comando, e dopo un tocco lontano. */
    val Follow = GuideSpring(.16f, 1f)
    val Jump = GuideSpring(.42f, 1f)
    private val Dusk = GuideSpring(.34f, 1f)
    private const val Leap = 1.5f
    /** I confini della sabbia (`SandPalette.isDay`), e quanto starne lontani. */
    private const val Dawn = 5.4f
    private const val Sunset = 19.8f
    private const val Edge = .01f

    fun isNight(hour: Float) = !SandPalette.isDay(hour)

    /** La stessa ora se e' giorno; se no l'ultima, o la prima, che lo era ancora. */
    fun dayHour(hour: Float): Float = if (!isNight(hour)) hour else midnight(hour) + if (SandPalette.wrap(hour) <= Dawn) Dawn + Edge else Sunset - Edge
    /** La stessa ora se e' notte; se no la prima, o l'ultima, che lo e'. */
    fun nightHour(hour: Float): Float = if (isNight(hour)) hour else midnight(hour) + if (SandPalette.wrap(hour) < 12.6f) Dawn - Edge else Sunset + Edge
    private fun midnight(hour: Float) = floor(hour / 24f) * 24f
  }
}
