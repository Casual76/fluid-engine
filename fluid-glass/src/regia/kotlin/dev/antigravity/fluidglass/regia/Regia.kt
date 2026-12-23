package dev.antigravity.fluidglass.regia

import android.content.Intent
import androidx.compose.runtime.Composable
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.Regia
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Step

/**
 * La Regia, solo in `debug` e `film`. SEGNAPOSTO di OP1, la riscrive OP3: per ora legge da dove partire, che basta alle prove sul tablet.
 *
 *     adb shell am start -S -n dev.antigravity.fluidglass.film/dev.antigravity.fluidglass.MainActivity --es film.step collect --es film.place costa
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
    )
  }
  @Composable override fun Overlay(start: RegiaStart) {}
}
