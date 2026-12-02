package dev.antigravity.fluidengine.aiui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.provider.ModelRouting
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Shuffle
import dev.antigravity.fluidengine.ui.theme.FluidCard

/**
 * Quando invitare a scegliere i modelli (4.0, F9.12; scelta di Alessio del 29/11, domanda 4: «il consiglio in chat una
 * volta»): niente pop-up e niente avvisi all'apertura, **una scheda sotto una risposta, una volta sola**.
 */
object FluidModelTip {

  /** Dopo quante risposte il consiglio puo' comparire: abbastanza per sapere che la persona usa Aria. */
  const val MIN_ANSWERS = 5

  /**
   * Il consiglio si mostra se la persona non ha mai scelto (ne' la scelta guidata, ne' uno stile, ne' un modello a mano:
   * [AiModelStyleChoice.chosen]), se non e' gia' comparso ([AiModelStyleChoice.tipShown]) e dopo [minAnswers] risposte.
   * L'app lo segna come comparso quando lo mostra (`AiSettingsStore.setModelStyle(choice.copy(tipShown = true))`), e mai
   * mentre Aria scrive: solo sotto una risposta finita.
   */
  fun shouldShow(choice: AiModelStyleChoice, answers: Int, minAnswers: Int = MIN_ANSWERS): Boolean =
    !choice.chosen && !choice.tipShown && answers >= minAnswers

  /** La frase da usare: quella dei modelli che cambiano a ogni domanda se la chat e' un router di modelli (`openrouter/free`). */
  fun rotating(provider: ProviderId, chatModel: String?): Boolean = ModelRouting.isRouter(provider, chatModel)
}

/**
 * «Un consiglio» sotto una risposta (4.0, F9.12), con la forma della scheda «Vuoi che lo ricordi?» della memoria: l'icona,
 * una frase, «Scegli» e «No, grazie». [rotating] sceglie la frase: i modelli che cambiano a ogni domanda
 * (`openrouter/free`) o quelli scelti da Aria. «Scegli» porta alla scelta guidata (o alla pagina dei modelli); tutti e due
 * i tasti la tolgono per sempre. Quando mostrarla lo dice [FluidModelTip.shouldShow].
 */
@Composable
fun FluidModelTipCard(
  rotating: Boolean,
  onChoose: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
  glass: Boolean = true,
) {
  FluidCard(modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }, glass = glass) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidIcon(
        imageVector = if (rotating) FluidIcons.Shuffle else FluidIcons.AutoAwesome,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(22.dp),
      )
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(strings.tipTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(if (rotating) strings.tipRotating else strings.tipDefault, style = MaterialTheme.typography.bodyMedium)
        // Sotto la frase e non a fianco: due tasti accanto a una frase lunga la stringerebbero a una parola per riga.
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FluidPillAction(icon = FluidIcons.Check, label = strings.tipChoose, onClick = onChoose)
          FluidPillAction(icon = FluidIcons.Close, label = strings.tipDismiss, onClick = onDismiss)
        }
      }
    }
  }
}
