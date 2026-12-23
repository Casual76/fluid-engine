package dev.antigravity.fluidglass.guide

import dev.antigravity.fluidglass.contract.GuideSpring
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Una molla su un numero solo, risolta in forma chiusa: il risultato non dipende da quanti fotogrammi ci sono, e cambiando meta a meta'
 * strada posizione e velocita' restano quelle che erano. [grain] e' lo scarto sotto cui e' ferma, nelle unita' di [value].
 */
internal class Spring(value: Float, private val grain: Float, spec: GuideSpring) {
  var value = value; private set
  var velocity = 0f; private set
  var target = value; private set
  var spec = spec

  val isResting: Boolean get() = value == target && velocity == 0f

  fun aim(target: Float) { this.target = target }
  fun push(velocity: Float) { this.velocity = velocity }
  fun snap(value: Float) { this.value = value; target = value; velocity = 0f }
  /** Cambia le coordinate senza cambiare il moto: tutto [by] piu' in la'. */
  fun shift(by: Float) { value += by; target += by }

  fun advance(dt: Float) {
    if (isResting || dt <= 0f) return
    val w = 2f * PI.toFloat() / spec.response; val z = spec.damping.coerceIn(.05f, 1f)
    val x = value - target; val decay = exp(-z * w * dt)
    if (z < 1f) {
      val d = w * sqrt(1f - z * z); val c = cos(d * dt); val s = sin(d * dt); val b = (velocity + z * w * x) / d
      value = target + decay * (x * c + b * s)
      velocity = decay * (velocity * c - (z * w * b + d * x) * s)
    } else {
      val b = velocity + w * x
      value = target + decay * (x + b * dt)
      velocity = decay * (velocity - w * b * dt)
    }
    // Ferma quando non si vede piu' muovere: meno di un granello di strada, e meno di dieci al secondo.
    if (abs(value - target) < grain && abs(velocity) < grain * 10f) snap(target)
  }
}
