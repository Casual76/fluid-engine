package dev.antigravity.fluidglass.guide

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.world.SandPalette
import kotlin.math.sin

/** Le scritte sulla sabbia: scure o chiare, mai in mezzo. */
internal val DarkInk = Color(0xFF22140C)
internal val LightInk = Color.White

/** Nel passo 3, se il punto [at] della finestra sta nel viola: sotto la curva della duna, la stessa dello shader. */
internal fun Stage.isShade(at: Offset): Boolean = sand.dune.let { (base, height, pace, shift) -> at.y / unit > base + height * sin(at.x / unit * pace + shift) }

/**
 * Quali scritte sono chiare, passo per passo. Lo decide la scena, non una media letta sotto: cosi' una frase non appare mai col colore del
 * passo prima (design 5.3). Nella duna l'alto e' giallo e il basso viola: ognuna segue la sabbia che ha sotto.
 */
internal class SandInk(val phrase: Boolean, val count: Boolean, val statusBar: Boolean, val navigationBar: Boolean) {
  constructor(light: Boolean) : this(light, light, light, light)

  companion object {
    private val Dark = SandInk(false); private val Light = SandInk(true)
    private val Dune = SandInk(phrase = true, count = false, statusBar = false, navigationBar = true)

    fun of(step: Step, hour: Float): SandInk = when (step) {
      Step.Drop, Step.Draw, Step.Engine -> Dark
      Step.Shade -> Dune
      Step.Split, Step.Throw, Step.Place -> Light
      Step.Sun, Step.Collect -> if (isDark(hour)) Light else Dark
    }

    /** La sabbia di quell'ora e' scura: i colori saltano la fascia in cui nessuna scritta arriva a 4,5:1, quindi un confine solo basta. */
    private fun isDark(hour: Float): Boolean = SandPalette.hourColors(hour).let { .2126f * it[0] + .7152f * it[1] + .0722f * it[2] < .2f }
  }
}
