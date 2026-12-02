package dev.antigravity.fluidengine.viewer.data

import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords

/**
 * F8.53 · Il valore di serie di [FluidDataSettings.strings]: un'istanza a sé, con l'italiano dentro, che vuol dire «l'app
 * non ha dato parole sue». Quando un file si apre, la famiglia la cambia con le parole della lingua del telefono
 * ([forLanguage]); qualunque altra istanza, anche `FluidDataStrings()` passato dall'app, vince.
 */
internal val UnsetDataStrings = FluidDataStrings()

private val DataStringsByLanguage = FluidLanguageWords({ FluidDataStrings() }, { FluidDataStrings.english() })

/** F8.53 · Le parole di una lingua: `FluidDataStrings()` in italiano, `FluidDataStrings.english()` in inglese. */
fun FluidDataStrings.Companion.of(language: FluidLanguage): FluidDataStrings = DataStringsByLanguage.of(language)

/**
 * F8.53 · Le impostazioni con le parole di [language] se l'app non ne ha date di sue: la riga all'avvio di F8.49
 * (`FluidDataSettings(strings = FluidDataStrings.english())`) non serve più, ma resta valida.
 */
internal fun FluidDataSettings.forLanguage(language: FluidLanguage): FluidDataSettings =
  if (strings === UnsetDataStrings) copy(strings = FluidDataStrings.of(language)) else this
