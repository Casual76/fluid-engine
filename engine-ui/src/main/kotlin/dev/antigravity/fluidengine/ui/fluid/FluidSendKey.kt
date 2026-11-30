package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionGlyphContent
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionLook
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionPreset
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.LocalFluidActionLabels
import dev.antigravity.fluidengine.ui.fluid.action.acceptsTap
import dev.antigravity.fluidengine.ui.fluid.action.fluidActionDescribe
import dev.antigravity.fluidengine.ui.fluid.action.rememberFluidActionPresentation
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowUpward
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh

/** Le misure di «Invia» ([FluidSendKey]). */
object FluidSendKeyDefaults {
  /**
   * Il disco: 44 dp, largo quanto il posto di un comando del campo ([FluidSearchFieldDefaults.ActionSize]). Scelta di
   * Alessio del 23 novembre 2026 (F6B.15): in un campo da 52 dp ha 4 dp di vetro tutto intorno.
   */
  val Size: Dp = FluidSearchFieldDefaults.ActionSize

  /** La freccia nel disco. */
  val Glyph: Dp = 24.dp
}

/**
 * «Invia»: il disco di **vetro tinto** dell'accento con la freccia in su. **Un tasto solo in tutto il sistema** (scelta
 * di Alessio del 30 novembre 2026): è quello del campo dei messaggi nella barra (`FluidSearchSpec.message`, e il composer
 * di PampAI, `fluidAssistantField`), ed è lo stesso dove un campo vive fuori dalla barra, come la superficie «Chiedi ad
 * Aria» di `engine-ai-ui`. Chi scrive un campo suo usa questo, non un disco pieno d'accento: così la tinta, l'inchiostro
 * che segue il lato del vetro, la pressione e il bersaglio sono gli stessi ovunque.
 *
 * Va messo **dentro il vetro di un campo**: il disco è vetro dipinto annidato (vedi `FluidTintedGlass.kt`), cioè non
 * aggiunge catture né nodi del vetro. Occupa [FluidSendKeyDefaults.Size] (44 dp); dove il campo dichiara un bersaglio più
 * largo attorno ai suoi comandi il tasto lo prende da sé.
 *
 * @param label quello che dice TalkBack, per esempio «Invia».
 * @param onClick l'invio; null: solo la faccia (un tasto disegnato dentro un campo chiuso), fuori dall'albero di TalkBack.
 * @param sending lo stato dell'invio, se il tasto lo mostra ([stateful]): mentre lavora l'anello gira attorno alla
 *   freccia e un tocco non parte (niente doppio invio), poi la spunta o il fallimento.
 * @param stateful vero se il tasto mostra [sending] e lo dice a TalkBack.
 */
@Composable
fun FluidSendKey(
  label: String,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
  sending: FluidActionState = FluidActionState.Idle,
  stateful: Boolean = false,
) {
  val scheme = MaterialTheme.colorScheme
  val preset = if (stateful) rememberSendKeyPreset() else null
  val labels = LocalFluidActionLabels.current
  // Il bersaglio da 48 dp attorno al posto da 44, che il disco riempie (F6B.15).
  val outset = if (onClick == null) null else LocalFluidTargetOutset.current?.takeUnless { it.isZero }
  val press = if (onClick == null) Modifier.clearAndSetSemantics { } else Modifier
    .fluidPressable(onClick = { if (sending.acceptsTap) onClick() }, role = Role.Button, focusShape = FluidCapsuleShape,
      feedback = FluidPressFeedback.Expand)
    .semantics {
      if (preset != null && sending != FluidActionState.Idle) fluidActionDescribe(this, preset, sending, labels, label, null)
      else contentDescription = label
    }
  Box(modifier.fluidTargetOutset(outset)
    .size(FluidSendKeyDefaults.Size + (outset?.let { it.start + it.end } ?: 0.dp),
      FluidSendKeyDefaults.Size + (outset?.let { it.top + it.bottom } ?: 0.dp))
    .then(press).fluidTargetInner(outset), contentAlignment = Alignment.Center) {
    // F6B.16: il disco è vetro tinto dipinto, annidato nel vetro del campo, con l'inchiostro adattivo del vetro tinto.
    val discInk = rememberFluidTintedGlassInk(scheme.primary)
    Box(Modifier.size(FluidSendKeyDefaults.Size).fluidTintedGlassFill(FluidCapsuleShape, scheme.primary, nested = true), contentAlignment = Alignment.Center) {
      if (preset == null) FluidIcon(FluidIcons.ArrowUpward, null, size = FluidSendKeyDefaults.Glyph, tint = discInk)
      else {
        val presentation = rememberFluidActionPresentation(preset, sending, live = onClick != null)
        // Sull'accento il rosso non si legge: il fallimento resta nell'inchiostro del disco, come sui tasti pieni.
        FluidActionGlyphContent(preset, sending, presentation,
          FluidActionLook(FluidSendKeyDefaults.Glyph, discInk, discInk, LocalFluidMotionPolicy.current.reducedMotion))
      }
    }
  }
}

/** Le parole di «Invia» con lo stato dell'invio (F6B.3a): quelle del preset Invia dell'app. */
@Composable
private fun rememberSendKeyPreset(): FluidActionPreset {
  val words = LocalFluidActionLabels.current.send
  return remember(words) {
    FluidActionPreset.custom(idle = FluidIcons.ArrowUpward, success = FluidIcons.Check, failure = FluidIcons.Refresh, words = words)
  }
}
