package dev.antigravity.fluidglass.aspetto

import android.content.res.Resources
import dev.antigravity.fluidengine.ui.fluid.FluidEngineLicenses
import dev.antigravity.fluidengine.ui.fluid.FluidLicense
import dev.antigravity.fluidglass.R

/** La licenza dell'app: quella che il codice dei tasti e delle pagine dell'engine porta con se' (LICENSES/LibrePods.md). */
internal const val AppLicence = "GPL-3.0"

/** La riga che l'engine scrive per un'opera, in inglese. Vuota nelle risorse italiane: resta quella dell'engine. */
internal fun engineRole(name: String): Int? = when (name) {
  "AndroidLiquidGlass (backdrop)" -> R.string.licence_role_backdrop
  "LibrePods" -> R.string.licence_role_librepods
  "Material Symbols" -> R.string.licence_role_symbols
  "Haze" -> R.string.licence_role_haze
  "ThumbHash" -> R.string.licence_role_thumbhash
  "Libraries.dev" -> R.string.licence_role_librariesdev
  "Inter" -> R.string.licence_role_inter
  "Square" -> R.string.licence_role_square
  else -> null
}

/**
 * Crediti e licenze dell'app: l'engine stesso, le opere che porta (`FluidEngineLicenses`), il carattere del percorso e la nota di
 * ispirazione di `LICENSES/LiquidGlassWeb.md`, che l'elenco dell'engine non ha.
 */
internal fun appLicences(resources: Resources, repository: String): List<FluidLicense> {
  fun text(id: Int) = resources.getString(id)
  val engine = FluidLicense("Fluid Engine", "Antigravity", AppLicence, repository, text(R.string.licence_engine_role))
  val carried = FluidEngineLicenses.map { licence ->
    val english = engineRole(licence.name)?.let { text(it) }.orEmpty()
    if (english.isEmpty()) licence else licence.copy(role = english)
  }
  val ours = listOf(
    FluidLicense("Gabarito", "The Gabarito Project Authors", "SIL Open Font License 1.1", "https://github.com/naipefoundry/gabarito", text(R.string.licence_gabarito_role)),
    FluidLicense("liquid-glass", "Bilal Gursen", "MIT", "https://github.com/bilalgursen/liquid-glass", text(R.string.licence_liquidglass_role)),
    // La porta DataStore dalla 1.1.7, dove l'app tiene l'aspetto scelto. La sua licenza chiede la riga anche a chi la distribuisce compilata.
    FluidLicense("Protocol Buffers", "Google Inc.", "BSD-3-Clause", "https://github.com/protocolbuffers/protobuf", text(R.string.licence_protobuf_role), maven = "androidx.datastore:datastore-preferences-external-protobuf"),
  )
  return listOf(engine) + carried + ours
}
