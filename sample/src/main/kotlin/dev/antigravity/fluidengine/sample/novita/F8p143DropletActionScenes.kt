package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionButton
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionPreset
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Scena autonoma F8.143 (Ondata C · P7 — Action Button con goccia liquida che si fonde e si separa).
 *
 * Resta autonoma (senza modificare `NewElements.kt`) per evitare conflitti con le altre patch in corso;
 * pronta per il collegamento in galleria e usata dalle prove UI/render del pacchetto.
 */
internal val F8p143DropletActionSection = NewElementSection(
  pack = "F8.143",
  title = "Action Button con goccia",
  scenes = listOf(
    NewElementScene(
      "action-button-goccia",
      "Goccia che si fonde e si separa",
      "Ondata C · P7 — A riposo la freccia galleggia staccata; al tocco si fonde con ponte liquido nel corpo, " +
        "ruota lo spinner, disegna la spunta col respiro del vetro e si risepara su errore o reset",
    ) { onBack -> F8p143DropletActionScene(onBack) },
  ),
  detail = "FluidDropletActionButton e supporto retrocompatibile su FluidActionButton(droplet = true)",
)

internal object F8p143Tags {
  const val Scene = "f8p143:scena"
  const val PrimaryDroplet = "f8p143:goccia-principale"
  const val ProminentDroplet = "f8p143:goccia-evidenza"
  const val ResetButton = "f8p143:ripristina"
  const val ClassicAction = "f8p143:classico"
}

private enum class F8p143Outcome(val title: String) {
  Success("Riesce"),
  Failure("Fallisce"),
}

@Composable
internal fun F8p143DropletActionScene(onBack: () -> Unit) {
  val scope = rememberCoroutineScope()
  var outcome by remember { mutableStateOf(F8p143Outcome.Success) }
  var primaryState by remember { mutableStateOf<FluidActionState>(FluidActionState.Idle) }
  var prominentState by remember { mutableStateOf<FluidActionState>(FluidActionState.Idle) }
  var resetKey by remember { mutableIntStateOf(0) }

  fun launchAction(setter: (FluidActionState) -> Unit) {
    scope.launch {
      setter(FluidActionState.Working())
      delay(1_100L)
      setter(if (outcome == F8p143Outcome.Success) FluidActionState.Succeeded else FluidActionState.Failed)
    }
  }

  FluidScreen(
    title = "Action Button a goccia",
    subtitle = "F8.143 · Fusione e separazione liquida",
    onBack = onBack,
    ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) },
    modifier = Modifier.testTag(F8p143Tags.Scene),
  ) {
    item("outcome-picker") {
      FluidSectionHeader("Esito simulato")
      FluidSegmentedControl(
        options = F8p143Outcome.entries,
        selected = outcome,
        onSelect = { outcome = it },
        label = { it.title },
      )
      FluidSectionFootnote(
        "Con «Riesce» la goccia resta fusa, disegna la spunta e il vetro respira; con «Fallisce» la goccia si " +
          "risepara fluidamente pronta per un nuovo tocco.",
      )
    }

    item("primary-demo") {
      FluidSectionHeader("Vetro di serie & In evidenza")
      Column(
        Modifier
          .fillMaxWidth()
          .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        FluidDropletActionButton(
          label = "Pubblica",
          pendingLabel = "Pubblicazione…",
          successLabel = "Pubblicato",
          errorLabel = "Errore · Riprova",
          state = primaryState,
          onClick = { launchAction { primaryState = it } },
          resetKey = resetKey,
          onReset = { primaryState = FluidActionState.Idle },
          modifier = Modifier.testTag(F8p143Tags.PrimaryDroplet),
        )
        FluidDropletActionButton(
          preset = FluidActionPreset.Send,
          state = prominentState,
          onClick = { launchAction { prominentState = it } },
          icon = FluidIcons.Send,
          resetAfterMillis = 2_200L,
          onReset = { prominentState = FluidActionState.Idle },
          style = FluidGlassButtonStyle.Prominent,
          size = FluidGlassSize.Large,
          modifier = Modifier.testTag(F8p143Tags.ProminentDroplet),
        )
        FluidGlassButton(
          text = "Ripristina goccia",
          onClick = { resetKey++ },
          size = FluidGlassSize.Compact,
          modifier = Modifier.testTag(F8p143Tags.ResetButton),
        )
      }
    }

    item("classic-comparison") {
      FluidSectionHeader("Confronto retrocompatibile")
      Row(
        Modifier
          .fillMaxWidth()
          .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FluidActionButton(
          preset = FluidActionPreset.Save,
          state = primaryState,
          onClick = { launchAction { primaryState = it } },
          label = "Salva",
          modifier = Modifier.testTag(F8p143Tags.ClassicAction),
        )
        FluidActionButton(
          preset = FluidActionPreset.Save,
          state = primaryState,
          onClick = { launchAction { primaryState = it } },
          label = "Salva",
          droplet = true,
          size = FluidGlassSize.Compact,
        )
      }
      Spacer(Modifier.height(16.dp))
    }
  }
}
