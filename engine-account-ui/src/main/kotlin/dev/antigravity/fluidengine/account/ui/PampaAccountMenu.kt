package dev.antigravity.fluidengine.account.ui

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.account.AccountSections
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.account.PampaStoreLinks
import dev.antigravity.fluidengine.foundation.FluidLanguage
import kotlinx.coroutines.flow.StateFlow
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.Apps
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
 * riga. Una funzione pura: per la voce già collegata a [PampaAccount] c'è [rememberPampaAccountMenuAction], che sa anche
 * dell'account chiuso (R39.4); chi usa questa guarda da sé [PampaAccount.accountVisible].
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

/**
 * R39.4 · La voce quando l'account è chiuso e nessuno è entrato. Un menu vuole una voce (le app scrivono
 * `listOf(account(), …)`), quindi al posto dell'invito c'è «Pampa Store», senza una parola su account o accessi: apre lo
 * Store com'è. «Pampa Store» è un nome, uguale in ogni lingua.
 */
internal fun pampaStoreMenuAction(startsSection: Boolean, onOpen: () -> Unit): FluidContextAction = FluidContextAction(
  label = PAMPA_STORE_NAME,
  startsSection = startsSection,
  leading = FluidContextLeading.Icon(FluidIcons.Apps),
  onClick = onOpen,
)

private const val PAMPA_STORE_NAME = "Pampa Store"

/**
 * R39.4 · Apre lo Store sulla sua pagina principale, mai su quella d'accesso. [storeIntent] serve solo a sapere qual è il
 * pacchetto dello Store. `false` se non c'è: il tocco non fa niente.
 */
internal fun openPampaStoreHome(context: Context, storeIntent: (String) -> Intent?): Boolean {
  val section = storeIntent(AccountSections.ACCOUNT) ?: return false
  return PampaStoreLinks.open(context, PampaStoreLinks.intents(context, section, downloadPage = null).filter { it !== section })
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
 *
 * **Sopra un altro stato** (F8.71b, richiesta M-99 di Pampa Mail): [state] e [storeIntent] sono di serie quelli di
 * [PampaAccount]; un'app che ha il suo collegamento, o che prova la voce sopra lo Store finto di `engine-account-testing`
 * (un `PampaAccountClient` col trasporto finto), passa i suoi: `state = client.state`, `storeIntent = client::storeIntent`.
 * Con uno [state] dato la voce non rilegge [PampaAccount] quando compare: rileggere è compito di chi possiede lo stato.
 *
 * **Account chiuso** (R39.4): se Pampa Store ha detto che l'Account Pampa è chiuso e nessuno è entrato
 * ([PampaAccount.accountVisible]), al posto di «Accedi con Pampa Store» c'è la voce neutra «Pampa Store», che apre lo Store
 * com'è senza passare da [onAction] (non è nessuna delle sue azioni). Quando lo Store riapre la voce torna quella di
 * sempre, anche col menu aperto.
 *
 * @param state lo stato da mostrare; `null` (di serie) è `PampaAccount.state(context)`, riletto quando la voce compare.
 * @param storeIntent l'intent dello Store per una pagina, per il tocco di serie; `null` (di serie) è
 *   `PampaAccount.storeIntent(context, pagina)`. Con [onAction] non serve.
 */
@Composable
fun rememberPampaAccountMenuAction(
  labels: PampaAccountLabels = PampaAccountLabels.of(fluidLanguage()),
  startsSection: Boolean = false,
  onAction: ((PampaAccountAction) -> Unit)? = null,
  state: StateFlow<AccountState>? = null,
  storeIntent: ((String) -> Intent?)? = null,
): () -> FluidContextAction {
  val context = LocalContext.current
  val source = state ?: PampaAccount.state(context)
  val current by source.collectAsState()
  val hidden = if (state == null) !PampaAccount.accountVisible(context).collectAsState().value else pampaAccountHidden(current)
  // Solo lo stato dell'engine si rilegge da qui: uno stato dato lo tiene aggiornato chi lo possiede.
  if (state == null) LaunchedEffect(Unit) { PampaAccount.refresh(context) }
  val open = rememberUpdatedState(onAction)
  val intents = rememberUpdatedState(storeIntent)
  val entry = if (hidden) pampaStoreMenuAction(startsSection) {
    openPampaStoreHome(context, intents.value ?: { PampaAccount.storeIntent(context, it) })
  } else pampaAccountMenuAction(
    state = current,
    onAction = { action ->
      val custom = open.value
      if (custom != null) {
        custom(action)
      } else {
        val given = intents.value
        openPampaAccountAction(context, action, storeIntent = given ?: { PampaAccount.storeIntent(context, it) })
      }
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
