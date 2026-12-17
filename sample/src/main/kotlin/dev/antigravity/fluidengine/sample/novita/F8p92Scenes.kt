package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.icons.CloudOff
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.VisibilityOff
import dev.antigravity.fluidengine.ui.fluid.lab.fluidExperimentsSection
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidTone

// F8.92 · Le funzioni sperimentali «native» (FY-01 di Fluidify), nella pagina «Elementi nuovi»: le impostazioni di una
// Fluidify finta con la sezione «Funzioni sperimentali» dell'engine e tre funzioni finte. Soloist è come la dichiara la
// ricetta di Fluidify (solo arm64, con l'avviso e la conferma); «Testi sincronizzati» è una funzione semplice; «Coda
// condivisa» chiede un account, che la scena non ha. Sotto, due interruttori fanno da file remoto: spengono Soloist da
// remoto e nascondono «Testi sincronizzati», senza toccare la scelta. Nessun numero di movimento qui: righe di impostazioni.

internal val F8p92Section = NewElementSection(
  pack = "F8.92",
  title = "Funzioni sperimentali",
  scenes = listOf(
    NewElementScene(
      "funzioni-sperimentali", "Funzioni sperimentali",
      "Le impostazioni di una Fluidify finta con la sezione «Funzioni sperimentali». Accendi Soloist: prima chiede " +
        "conferma. Più giù, «Dal file remoto» fa quello che farebbe il manifest: spegne Soloist da remoto (la scelta resta, " +
        "e torna quando lo riaccendi) o nasconde una funzione.",
    ) { onBack -> F8p92ExperimentsScene(onBack) },
  ),
  detail = "La sezione delle impostazioni, l'avviso con conferma, il kill switch remoto e i requisiti",
)

/** I tag dei test della scena. */
internal object F8p92Tags {
  const val Screen = "f8p92:schermata"
  const val KillSoloist = "f8p92:spegni-soloist"
  const val HideLyrics = "f8p92:nascondi-testi"
}

/** Le funzioni finte della scena (le stesse delle prove). */
internal object F8p92Experiments {
  /** Soloist come la ricetta di Fluidify: solo arm64, l'avviso e la conferma. [requirement] per le prove; di serie il telefono. */
  fun soloist(requirement: FluidExperimentRequirement = FluidExperimentRequirement.Arm64) = FluidExperiment(
    key = "soloist",
    title = "Soloist",
    summary = "Spotify's official player inside Fluidify, instead of the built-in one.",
    summaryItalian = "Il player ufficiale di Spotify dentro Fluidify, al posto di quello di serie.",
    warning = "May not work on every phone, and uses your Spotify account.",
    warningItalian = "Può non funzionare su ogni telefono, e usa il tuo account Spotify.",
    requirements = listOf(requirement),
    confirmBeforeEnabling = true,
    // F8.99 (FY-30) · Soloist ha una pagina sua: accesa, la riga mostra «Impostazioni di Soloist ›».
    hasSettings = true,
  )

  val Lyrics = FluidExperiment(
    key = "testi-sincronizzati",
    title = "Synced lyrics",
    titleItalian = "Testi sincronizzati",
    summary = "The lyrics follow the song, line by line.",
    summaryItalian = "Il testo segue la canzone, riga per riga.",
  )

  /** Una funzione che chiede un account: nella scena l'account non c'è. */
  val SharedQueue = FluidExperiment(
    key = "coda-condivisa",
    title = "Shared queue",
    titleItalian = "Coda condivisa",
    summary = "Friends add songs to what you're playing.",
    summaryItalian = "Gli amici aggiungono canzoni a quello che ascolti.",
    requirements = listOf(FluidExperimentRequirement("account", "Needs a Pampa Account", "Serve un Account Pampa") { false }),
  )

  fun all(requirement: FluidExperimentRequirement = FluidExperimentRequirement.Arm64): List<FluidExperiment> =
    listOf(soloist(requirement), Lyrics, SharedQueue)
}

/**
 * Il manifest finto della scena: [killSoloist] mette `experiment.soloist.off`, [hideLyrics] `experiment.testi-sincronizzati.hidden`,
 * come le righe `flags` del file di controllo di `engine-config`.
 */
internal fun f8p92Remote(killSoloist: Boolean, hideLyrics: Boolean): EngineConfig = EngineConfig(
  flags = buildMap {
    if (killSoloist) put("experiment.soloist.off", true)
    if (hideLyrics) put("experiment.testi-sincronizzati.hidden", true)
  },
)

/** La scena: le impostazioni con la sezione dell'engine e, sotto, il file remoto finto. [lab] per le prove. */
@Composable
internal fun F8p92ExperimentsScene(
  onBack: () -> Unit,
  lab: FluidLab = remember { FluidLab(F8p92Experiments.all(), FluidLabStore.inMemory()) },
) {
  var killSoloist by rememberSaveable { mutableStateOf(false) }
  var hideLyrics by rememberSaveable { mutableStateOf(false) }
  // F8.99 (FY-30) · Il collegamento alla pagina di una funzione: nella scena un avviso dice dove porterebbe.
  var settingsOf by rememberSaveable { mutableStateOf<String?>(null) }
  // Il file remoto della scena: lo stesso `applyRemote` che chiama `followRemoteConfig` a ogni manifest.
  LaunchedEffect(lab, killSoloist, hideLyrics) { lab.applyRemote(f8p92Remote(killSoloist, hideLyrics)) }
  FluidScreen(title = "Impostazioni", onBack = onBack, modifier = Modifier.testTag(F8p92Tags.Screen)) {
    item(key = "intro") {
      FluidSectionFootnote(
        "Fluidify finta: le funzioni sperimentali sono dichiarate dall'app e la sezione è quella dell'engine, uguale in " +
          "ogni app Pampa.",
      )
    }
    fluidExperimentsSection(lab, onOpenSettings = { experiment -> settingsOf = experiment.key })
    item(key = "remoto") {
      Column {
        FluidSectionHeader("Dal file remoto")
        FluidListGroup {
          FluidToggleRow(
            title = "Spegni Soloist da remoto",
            subtitle = "experiment.soloist.off",
            checked = killSoloist,
            onCheckedChange = { killSoloist = it },
            modifier = Modifier.testTag(F8p92Tags.KillSoloist),
            leading = { FluidIcon(FluidIcons.CloudOff, contentDescription = null) },
            tone = FluidTone.Warning,
          )
          FluidListDivider()
          FluidToggleRow(
            title = "Nascondi «Testi sincronizzati»",
            subtitle = "experiment.testi-sincronizzati.hidden",
            checked = hideLyrics,
            onCheckedChange = { hideLyrics = it },
            modifier = Modifier.testTag(F8p92Tags.HideLyrics),
            leading = { FluidIcon(FluidIcons.VisibilityOff, contentDescription = null) },
            tone = FluidTone.Neutral,
          )
        }
        FluidSectionFootnote(
          "Fanno quello che farebbe il manifest di engine-config: la funzione si spegne o sparisce, la scelta resta salvata " +
            "e torna com'era quando il flag si rispegne.",
        )
      }
    }
  }
  if (settingsOf != null) {
    FluidAlert(
      onDismissRequest = { settingsOf = null },
      title = "Impostazioni di Soloist",
      message = "Qui Fluidify apre la pagina di Soloist: account, build, qualità, registro.",
      actions = listOf(FluidAlertAction("OK", { settingsOf = null })),
    )
  }
}
