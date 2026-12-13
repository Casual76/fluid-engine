package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * R38 · E-137 ed E-139 di Pampa Archive · **La regola di un visore**: che cosa il visore lascia uscire dal file che
 * mostra. Vale per il visore (e per tutto ciò che compone: i preset, le pagine delle famiglie, «Leggi testo»), non per
 * l'app: due visori nella stessa app, anche in finestre affiancate, hanno ognuno la sua. Si dà con
 * [FluidViewerPolicyProvider] (o con [LocalFluidViewerPolicy]) attorno a `FluidFileViewer`:
 *
 * ```kotlin
 * // La cartella sicura: si guarda e basta.
 * FluidViewerPolicyProvider(FluidViewerPolicy(sealed = true, print = false)) {
 *   FluidFileViewer(count = files.count, content = files::content, fileActions = { files.fileActions(it, comandi) })
 * }
 * ```
 *
 * Le voci del menu del file che l'app dà (Condividi, Apri con…, Copia, `FluidViewerFileCommands.canLeave`) restano
 * dell'app: la regola riguarda **il contenuto**, cioè quello che l'engine stesso offrirebbe dentro il file.
 */
@Immutable
class FluidViewerPolicy(
  /**
   * R38 · E-139 · **Il visore sigillato.** Niente esce dal contenuto: i menu della selezione (testo, PDF, «Leggi testo»)
   * non hanno «Copia» né «Condividi», non c'è «Copia il testo», le righe del pannello Informazioni non si copiano con la
   * presa lunga, non ci sono «Aggiungi al calendario», «Aggiungi ai contatti» né le azioni rapide di «Leggi testo»
   * (chiama, mappa, link, mail), i collegamenti non si aprono; nella pagina web della famiglia dei dati (HTML, EPUB, mail)
   * niente selezione, appunti e navigazione. Il file si legge, si cerca, si scorre e si ingrandisce come sempre; il testo
   * resta per TalkBack. Di serie falso.
   */
  val sealed: Boolean = false,
  /**
   * R38 · E-137 · Falso: **niente «Stampa»** nel menu del file, né quella che il visore aggiunge a un documento a pagine né
   * quella che l'app dà in `FluidViewerFileActions.print`: la regola vince. Di serie vero.
   */
  val print: Boolean = true,
) {
  override fun equals(other: Any?): Boolean = other is FluidViewerPolicy && sealed == other.sealed && print == other.print
  override fun hashCode(): Int = sealed.hashCode() * 31 + print.hashCode()
  override fun toString(): String = "FluidViewerPolicy(sealed=$sealed, print=$print)"

  companion object {
    /** Quella di serie: tutto come prima della R38. */
    val Default: FluidViewerPolicy = FluidViewerPolicy()
  }
}

/** R38 · La regola del visore che sta componendo ([FluidViewerPolicy]); di serie [FluidViewerPolicy.Default]. */
val LocalFluidViewerPolicy: ProvidableCompositionLocal<FluidViewerPolicy> = staticCompositionLocalOf { FluidViewerPolicy.Default }

/** R38 · Dà [policy] al visore in [content] (e a tutto ciò che compone). */
@Composable
fun FluidViewerPolicyProvider(policy: FluidViewerPolicy, content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalFluidViewerPolicy provides policy, content = content)
}

/** R38 · E-139 · Vero se il visore che sta componendo è sigillato. */
@Composable
fun currentFluidViewerSealed(): Boolean = LocalFluidViewerPolicy.current.sealed
