package dev.antigravity.fluidengine.account.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Person

/**
 * F8.71 (M-82, Pampa Mail) · La riga «Account Pampa» come **voce di menu**, per il menu dell'avatar di un'app. Il menu
 * dell'engine prende voci ([FluidContextAction]), non righe composte: questa è [PampaAccountRow] fatta voce, con le stesse
 * regole e le stesse parole ([pampaAccountRowModel]):
 * - `NoStore`: «Account Pampa · L'Account Pampa si usa con Pampa Store», col glifo di una persona nell'inchiostro del menu
 *   (discreta: nessun colore, nessun avviso);
 * - `StoreTooOld`: «Aggiorna Pampa Store per usare l'account», lo stesso glifo;
 * - `SignedOut`: «Accedi con Pampa Store», lo stesso glifo;
 * - `SignedIn`: il nome e «Account Pampa» (o la sessione di recupero), con l'avatar piccolo dell'account
 *   ([FluidContextLeading.Avatar], M-81): le iniziali sul colore che viene dall'id, lo stesso in ogni app Pampa.
 *
 * Al tocco chiama [onAction] con l'azione dello stato ([PampaAccountAction]); [openPampaAccountAction] la fa come la
 * riga. Una funzione pura: per la voce già collegata a [PampaAccount] c'è [rememberPampaAccountMenuAction].
 *
 * @param startsSection la voce apre una sezione (la banda sopra): di solito no, perché sta in cima al menu e la
 *   sezione la apre la voce che la segue.
 */
fun pampaAccountMenuAction(
  state: AccountState,
  onAction: (PampaAccountAction) -> Unit,
  labels: PampaAccountLabels = PampaAccountLabels.of(FluidLanguage.current),
  startsSection: Boolean = false,
): FluidContextAction {
  val model = pampaAccountRowModel(state, labels)
  return FluidContextAction(
    label = model.title,
    subtitle = model.subtitle,
    startsSection = startsSection,
    leading = pampaAccountMenuLeading(state, model),
    onClick = { onAction(model.action) },
  )
}

/** Il segno della voce: l'avatar dell'account quando si è entrati, il glifo di una persona negli altri stati. */
internal fun pampaAccountMenuLeading(state: AccountState, model: PampaAccountRowModel): FluidContextLeading =
  if (state is AccountState.SignedIn) {
    FluidContextLeading.Avatar(name = model.avatarName, key = model.avatarKey)
  } else {
    FluidContextLeading.Icon(FluidIcons.Person)
  }

/**
 * F8.71 (M-82) · La voce «Account Pampa» già collegata a [PampaAccount]: legge lo stato dal vivo, lo rilegge quando
 * compare, e al tocco fa [onAction] (di serie [openPampaAccountAction]: lo Store sulla pagina giusta, o senza Store la
 * pagina da cui si scarica, [dev.antigravity.fluidengine.account.PampaStoreLinks.DOWNLOAD_PAGE]).
 *
 * Restituisce **la voce di adesso** da leggere quando il menu si costruisce: dentro un `FluidMenuActions` con la lambda,
 * lo Store che arriva, se ne va o cambia stato col menu aperto cambia la voce sotto gli occhi. Nella barra dichiarata
 * (F8.67) sta in cima al menu dell'avatar, che si apre dal suo vetro:
 *
 * ```kotlin
 * val account = rememberPampaAccountMenuAction()
 * // nella barra dichiarata (FluidToolbarScope):
 * item("avatar", label = "Account", opensOn = FluidMenuOpensOn.Tap, menu = {
 *   FluidMenuActions { listOf(account(), FluidContextAction("Impostazioni", startsSection = true) { … }) }
 * }) { FluidAvatar(name, key = id) }
 * ```
 */
@Composable
fun rememberPampaAccountMenuAction(
  labels: PampaAccountLabels = PampaAccountLabels.of(fluidLanguage()),
  startsSection: Boolean = false,
  onAction: ((PampaAccountAction) -> Unit)? = null,
): () -> FluidContextAction {
  val context = LocalContext.current
  val state by PampaAccount.state(context).collectAsState()
  LaunchedEffect(Unit) { PampaAccount.refresh(context) }
  val open = rememberUpdatedState(onAction)
  val entry = pampaAccountMenuAction(
    state = state,
    onAction = { action ->
      val custom = open.value
      if (custom != null) custom(action) else openPampaAccountAction(context, action)
    },
    labels = labels,
    startsSection = startsSection,
  )
  return rememberCurrent(entry)
}

/** La voce di adesso come lambda che la legge da uno stato di Compose: chi la chiama dentro un menu vivo si aggiorna. */
@Composable
private fun rememberCurrent(entry: FluidContextAction): () -> FluidContextAction {
  val current: State<FluidContextAction> = rememberUpdatedState(entry)
  return remember(current) { { current.value } }
}
