package dev.antigravity.fluidglass.guide

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.places.distanceTo
import dev.antigravity.fluidglass.world.SandPalette
import dev.antigravity.fluidglass.world.frontRadius
import kotlin.math.hypot
import kotlin.math.max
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

/** Le icone di Android, chiare o no: in alto l'ora, in basso i tasti o la maniglia dei gesti. */
internal data class BarsInk(val status: Boolean, val navigation: Boolean)

/**
 * Le icone seguono **quello che hanno sotto adesso**, non il passo in cui si e' arrivati: il fronte e' un cerchio e in cima alla finestra ci mette
 * quasi mezzo secondo. In alto conta dove sta scritta l'ora, perche' il fronte non la copre insieme alle icone di destra.
 */
internal fun Journey.barsInk(): BarsInk {
  val dp = stage.density.density; val bar = 24f * dp
  val clock = Offset(stage.insets.left + 42f * dp, max(stage.insets.top.toFloat(), bar) / 2f)
  val hand = Offset(stage.size.width / 2f, stage.size.height - max(stage.insets.bottom.toFloat(), bar) / 2f)
  return BarsInk(isLightAt(clock) { it.statusBar }, isLightAt(hand) { it.navigationBar })
}

private inline fun Journey.isLightAt(at: Offset, of: (SandInk) -> Boolean): Boolean {
  // Un luogo aperto copre la sabbia, e in alto e in basso ha il suo velo scuro. Nella fine la scheda passa sotto la sfumatura della sabbia: non conta.
  if ((step == Step.Place || step == Step.Collect) && guide.pieces.any { distanceTo(it, at.x, at.y) <= 0f }) return true
  return of(SandInk.of(stepUnder(at), input.hour))
}

/** Di quale passo e' la sabbia in un punto: durante un passaggio, da che parte del fronte sta. */
private fun Journey.stepUnder(at: Offset): Step {
  val p = passage ?: return step; val front = p.front ?: return p.to
  val d = stage.unit; val x = front.center.x / d; val y = front.center.y / d
  return if (hypot(at.x / d - x, at.y / d - y) < frontRadius(stage.sand.frontReach(x, y), front.progress)) p.to else p.from
}
