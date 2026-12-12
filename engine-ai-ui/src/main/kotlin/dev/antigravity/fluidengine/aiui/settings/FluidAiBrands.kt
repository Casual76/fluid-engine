package dev.antigravity.fluidengine.aiui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.theme.FluidToneTileSize

/**
 * P-72 · I marchi dei servizi e dei modelli nelle impostazioni dell'assistente, **dati dall'app**: l'engine non porta
 * loghi (sono di chi li possiede, e cambiano), offre solo il posto dove disegnarli. Una forma sola per tutte le righe:
 * le chiavi, l'ordine dei servizi, «Cosa usa ogni compito», il foglio del servizio, i consigliati e «Tutti i modelli».
 *
 * Ogni funzione dice, per un servizio o per un modello, il composable dell'icona, o null per «nessun marchio»: la riga
 * resta allora quella di sempre. Di serie ([None]) nessuna riga cambia.
 *
 * Il marchio sta in una piastrella delle righe Fluid: 32 dp ([FluidToneTileSize]) a inizio riga, 24 dp in coda (come la
 * spunta), con l'angolo continuo da [FluidRadius.Small]. Il composable la riempie (un `Image` con `Modifier.fillMaxSize()`)
 * e non ha bisogno di una descrizione: dove l'engine lo mette il nome del servizio o del modello è già scritto, quindi per
 * TalkBack il marchio è decorativo e il suo albero semantico si toglie.
 *
 * **Crealo con `remember`.** La classe non ha `equals` (come [FluidAiSettingsActions]): scritta direttamente nella chiamata
 * e' un oggetto nuovo a ogni ricomposizione della pagina, e ogni riga che la riceve si ricompone e richiama le funzioni.
 *
 * @param service il marchio di un servizio ([ProviderId]): nelle righe delle chiavi, dell'ordine e del servizio.
 * @param model il marchio di un modello (il servizio e l'id del catalogo): nei compiti, nei consigliati e nei cataloghi.
 */
@Immutable
class FluidAiBrands(
  val service: (ProviderId) -> (@Composable () -> Unit)? = { null },
  val model: (provider: ProviderId, model: String) -> (@Composable () -> Unit)? = { _, _ -> null },
) {
  companion object {
    /** Nessun marchio: le righe di sempre. */
    val None: FluidAiBrands = FluidAiBrands()
  }
}

/** Lo spazio fra il marchio e il testo, quello delle righe Fluid fra la piastrella e il titolo. */
internal val FluidAiBrandGap: Dp = 16.dp

/** Il lato della piastrella del marchio in coda a una riga: quello della spunta ([FluidCheckSlot]). */
internal val FluidAiBrandTrailingSize: Dp = 24.dp

/**
 * La piastrella di un marchio. [description] null (il caso dell'engine: il nome è scritto accanto) la rende decorativa;
 * un testo la fa leggere come immagine con quel nome, per un marchio senza nome accanto.
 */
@Composable
internal fun FluidAiBrandTile(
  icon: @Composable () -> Unit,
  description: String? = null,
  size: Dp = FluidToneTileSize,
) {
  val scale = size / FluidToneTileSize
  Box(
    modifier = Modifier
      .size(size)
      .clip(ContinuousCornerShape(FluidRadius.Small * scale))
      .clearAndSetSemantics {
        if (description != null) {
          contentDescription = description
          role = Role.Image
        }
      },
    contentAlignment = Alignment.Center,
  ) { icon() }
}
