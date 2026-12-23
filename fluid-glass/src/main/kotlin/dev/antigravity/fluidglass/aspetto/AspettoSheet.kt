package dev.antigravity.fluidglass.aspetto

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.AppUpdater
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.net.EngineHttp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateController
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection
import dev.antigravity.fluidengine.ui.fluid.fluidUpdateSection
import dev.antigravity.fluidengine.update.AndroidAppUpdateInstaller
import dev.antigravity.fluidengine.update.EngineAppUpdater
import dev.antigravity.fluidengine.update.UpdateSource
import dev.antigravity.fluidglass.BuildConfig
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.engine.FineData

/** L'id dello Store. Le build di prova ne hanno un altro (suffisso) e non si aggiornano. */
private const val StoreId = "dev.antigravity.fluidglass"

/**
 * Il foglio Aspetto: tema, nero assoluto, accento, tatto, trasparenza; aggiornamento; licenze e crediti. Si apre con
 * `StepScope.openAppearance()` dal tasto in alto a destra della fine; l'host dei fogli c'e' gia', nel guscio.
 */
@Composable
internal fun AspettoSheet(visible: Boolean, onDismiss: () -> Unit, settings: EngineSettings, onSettingsChange: (EngineSettings) -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val run = rememberCoroutineScope()
  // Il foglio e' composto con l'app, anche chiuso: dati e aggiornatore si preparano solo quando si apre, non al primo fotogramma.
  val data = remember { lazy { FineData.load(context) } }
  val updates = remember { lazy { data.value?.let { FluidUpdateController(updater(context, it.updates), run, BuildConfig.VERSION_NAME) } } }
  val title = stringResource(R.string.aspetto_title)
  val licencesTitle = stringResource(R.string.aspetto_licenses)
  val updatesTitle = stringResource(R.string.aspetto_updates)

  FluidGlassSheet(visible, onDismiss, paneTitle = title) {
    val licences = remember(resources) { appLicences(resources, data.value?.repository.orEmpty()) }
    val controller = updates.value
    val supported = remember { context.packageName == StoreId }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
      fluidAppearanceSection(
        settings, onSettingsChange, title = title,
        glassPreference = settings.glassPreference ?: FluidGlassPreference.Default,
        onGlassPreferenceChange = { onSettingsChange(settings.copy(glassPreference = it)) },
      )
      if (controller != null) {
        item(key = "aggiornamenti") { FluidSectionHeader(title = updatesTitle) }
        fluidUpdateSection(
          controller.state, onCheck = controller::check, onInstall = controller::install, currentVersion = BuildConfig.VERSION_NAME,
          lastCheckedAtMillis = controller.lastCheckedAtMillis, supported = supported,
        )
      }
      fluidLicensesSection(title = licencesTitle, licences = licences)
    }
  }
}

/** L'aggiornamento dal manifest del repository, lo stesso che legge Pampa Store: una fonte sola. */
private fun updater(context: Context, manifestUrl: String): AppUpdater {
  val http = EngineHttp(userAgent = "FluidGlass/${BuildConfig.VERSION_NAME}")
  return EngineAppUpdater(http, UpdateSource(manifestUrl, context.packageName), AndroidAppUpdateInstaller(context.applicationContext, http))
}
