package dev.antigravity.fluidglass.regia

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.compose.runtime.Composable
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.contract.Levers
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.Regia
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.world.SandOptions

/**
 * La Regia, solo in `debug` e `film`. SEGNAPOSTO di OP1, la riscrive OP3: per ora legge da dove partire, che basta alle prove sul tablet.
 *
 *     adb shell am start -S -n dev.antigravity.fluidglass.film/dev.antigravity.fluidglass.MainActivity --es film.step collect --es film.place costa
 *
 * `film.strappo` 80 o 60: nel passo 4 la goccia si stacca dopo quei dp di dito, invece di 106. Da provare in mano.
 *
 * Le leve di misura, da sole o insieme: `film.vetro` 0..8 (pezzi di vetro disegnati), `film.sassi` 0..8 (vetri che la sabbia vede), `film.sabbia`
 * `tinta`, `ferma` o `toppa`, `film.scala` 1, 0.75 o 0.5, `film.ombre` 1..9 (passi dell'ombra). Con `film.registro 1` una riga al secondo, tag
 * `FluidGlassApp`: che cosa ha ricalcolato la sabbia, con quale programma si disegna il gruppo di gocce, a che punto e' il riscaldamento del vetro.
 */
val regia: Regia = object : Regia {
  override fun start(intent: Intent?): RegiaStart? {
    val extras = intent?.extras ?: return null
    if (extras.keySet().none { it.startsWith("film.") }) return null
    return RegiaStart(
      step = Step.of(extras.getString("film.step")) ?: Step.Drop,
      hour = extras.getString("film.hour")?.toFloatOrNull()?.takeIf { it in 0f..24f },
      place = extras.getString("film.place")?.takeIf { it in PlaceKeys },
      phrases = extras.getString("film.phrases") != "0",
      bare = extras.getString("film.nudo") == "1",
      levers = Levers(
        glass = extras.getString("film.vetro")?.toIntOrNull() ?: Int.MAX_VALUE, tearAt = extras.getString("film.strappo")?.toFloatOrNull()?.takeIf { it in 40f..106f } ?: 0f,
        sand = sand(extras),
      ),
      log = if (extras.getString("film.registro") == "1") { line -> Log.i("FluidGlassApp", "$line ${glass()}") } else null,
    )
  }

  private fun sand(extras: Bundle): ((SandOptions) -> SandOptions)? {
    val kind = extras.getString("film.sabbia"); val scale = extras.getString("film.scala")?.toFloatOrNull()?.takeIf { it in .25f..1f }
    val stones = extras.getString("film.sassi")?.toIntOrNull()?.takeIf { it in 0..8 }; val shadows = extras.getString("film.ombre")?.toIntOrNull()?.takeIf { it in 1..9 }
    if (kind == null && scale == null && stones == null && shadows == null) return null
    return { o ->
      o.copy(
        scale = scale ?: o.scale, stones = stones ?: o.stones, shadowSteps = shadows ?: o.shadowSteps,
        flat = kind == "tinta", frozen = kind == "ferma", patchOnly = kind == "toppa",
      )
    }
  }

  /** Il programma delle gocce, e le famiglie di programmi gia' scaldate. */
  private fun glass(): String {
    val name = "GlassBodyPairs8ShaderString"; val verdicts = FluidGlassDiagnostics.shaderVerdicts
    val pairs = if (Log.isLoggable("FluidR40NoPairs", Log.VERBOSE)) "spente" else if (name !in verdicts) "mai-chieste" else if (verdicts[name] == null) "ok" else "RIFIUTATE"
    return "coppie=$pairs caldo=" + FluidGlassDiagnostics.warmUp.filter { it.state.name != "Idle" }.joinToString(",") { "${it.family}:${it.state}" }
  }
  @Composable override fun Overlay(start: RegiaStart) {}
}
