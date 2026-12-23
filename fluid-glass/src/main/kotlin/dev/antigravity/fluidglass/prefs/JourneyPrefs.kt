package dev.antigravity.fluidglass.prefs

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import dev.antigravity.fluidglass.BuildConfig
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.Step

/**
 * Quello che l'app ricorda del percorso: poche voci in un file piccolo, lette subito nel primo fotogramma. L'aspetto invece e' dell'engine
 * (`EngineSettingsStore`).
 */
class JourneyPrefs(context: Context) {
  private val file = context.applicationContext.getSharedPreferences("percorso", Context.MODE_PRIVATE)

  /** Da dove si riprende. Chi era arrivato alla fine ricomincia dal primo passo. */
  val resume: Step get() = Step.of(file.getString("passo", null))?.takeIf { it != Step.Engine } ?: Step.Drop
  val place: String get() = file.getString("luogo", null)?.takeIf { it in PlaceKeys } ?: "cratere"
  val hour: Float get() = file.getFloat("ora", 17.4f).takeIf { it in 0f..24f } ?: 17.4f

  fun arrived(step: Step, place: String, hour: Float) = file.edit { putString("passo", step.key); putString("luogo", place); putFloat("ora", hour) }

  /** La risoluzione che la sabbia ha scelto su questo dispositivo. Si dimentica quando cambia la versione dell'app o quella di Android. */
  var sandScale: Float?
    get() = if (file.getString("sabbia.per", null) == build) file.getFloat("sabbia", 0f).takeIf { it > 0f } else null
    set(value) = file.edit { if (value == null) { remove("sabbia"); remove("sabbia.per") } else { putFloat("sabbia", value); putString("sabbia.per", build) } }

  private val build = "${BuildConfig.VERSION_CODE}/${Build.VERSION.SDK_INT}/${Build.VERSION.RELEASE}"
}
