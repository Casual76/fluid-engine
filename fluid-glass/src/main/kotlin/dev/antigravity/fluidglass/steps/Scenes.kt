package dev.antigravity.fluidglass.steps

import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.engine.EngineScene
import dev.antigravity.fluidglass.steps.s01.DropScene
import dev.antigravity.fluidglass.steps.s02.SunScene
import dev.antigravity.fluidglass.steps.s03.ShadeScene
import dev.antigravity.fluidglass.steps.s04.SplitScene
import dev.antigravity.fluidglass.steps.s05.DrawScene
import dev.antigravity.fluidglass.steps.s06.ThrowScene
import dev.antigravity.fluidglass.steps.s07.PlaceScene
import dev.antigravity.fluidglass.steps.s08.CollectScene

/** Una scena nuova per ogni visita. Ogni pacchetto riscrive la sua classe, con lo stesso nome: questo file non cambia. */
fun sceneOf(step: Step): StepScene = when (step) {
  Step.Drop -> DropScene()
  Step.Sun -> SunScene()
  Step.Shade -> ShadeScene()
  Step.Split -> SplitScene()
  Step.Draw -> DrawScene()
  Step.Throw -> ThrowScene()
  Step.Place -> PlaceScene()
  Step.Collect -> CollectScene()
  Step.Engine -> EngineScene()
}
