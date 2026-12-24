package dev.antigravity.fluidengine.account.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import dev.antigravity.fluidengine.account.AccountSections
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.account.PampaAccountInternalApi
import dev.antigravity.fluidengine.account.PampaStoreLinks
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.FluidAvatar
import dev.antigravity.fluidengine.ui.fluid.FluidAvatarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Person
import dev.antigravity.fluidengine.ui.theme.FluidListRow

/**
 * Le parole della riga «Account Pampa» (`b\architettura.md` § 2.4). Di serie (F8.53) seguono la lingua del telefono:
 * italiano su un telefono (o un'app) in italiano, inglese in tutti gli altri casi ([of]). `PampaAccountLabels()` resta
 * l'italiano, [english] l'inglese; un'app che passa le sue parole vince sempre. Sono di base: la grafica e le parole finali
 * arrivano con F10.11.
 */
data class PampaAccountLabels(
  val title: String = "Account Pampa",
  val noStore: String = "L'Account Pampa si usa con Pampa Store",
  val storeTooOld: String = "Aggiorna Pampa Store per usare l'account",
  val signedOut: String = "Accedi con Pampa Store",
  val signedIn: String = "Account Pampa",
  /** Accanto al nome, se la sessione è nata dal codice di recupero e non è ancora normale. */
  val recoverySession: String = "Entrato col codice di recupero",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ PampaAccountLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `PampaAccountLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): PampaAccountLabels = ByLanguage.of(language)

    /** F8.53 · Le stesse parole in inglese. */
    fun english(): PampaAccountLabels = PampaAccountLabels(
      title = "Pampa Account",
      noStore = "Pampa Account works with Pampa Store",
      storeTooOld = "Update Pampa Store to use your account",
      signedOut = "Sign in with Pampa Store",
      signedIn = "Pampa Account",
      recoverySession = "Signed in with a recovery code",
    )
  }
}

/** Cosa fa un tocco sulla riga, secondo lo stato. */
enum class PampaAccountAction {
  /** Lo Store non c'è: la pagina da cui si scarica ([PampaStoreLinks.DOWNLOAD_PAGE]). */
  DOWNLOAD_STORE,
  /** Lo Store è vecchio: la sua pagina, per aggiornarlo. */
  UPDATE_STORE,
  /** Nessuno è entrato: lo Store sulla pagina d'accesso. */
  SIGN_IN,
  /** Dentro: lo Store sulla pagina dell'account. */
  OPEN_ACCOUNT,
  ;

  /**
   * F8.71 · La pagina dello Store per quest'azione ([AccountSections]): lo Store vecchio si apre sull'account, e da lì si
   * aggiorna. `null` per [DOWNLOAD_STORE]: lo Store non c'è.
   */
  val storeSection: String?
    get() = when (this) {
      DOWNLOAD_STORE -> null
      UPDATE_STORE -> AccountSections.ACCOUNT
      SIGN_IN -> AccountSections.SIGN_IN
      OPEN_ACCOUNT -> AccountSections.ACCOUNT
    }
}

/**
 * F8.71 (M-82, M-83) · Fa quello che dice [action], come la riga «Account Pampa» e la sua voce di menu: apre lo Store
 * sulla pagina giusta ([storeIntent], di serie [PampaAccount.storeIntent]); se lo Store è vecchio e non conosce la
 * pagina, lo Store com'è; senza Store la pagina da cui si scarica ([downloadPage], di serie
 * [PampaStoreLinks.DOWNLOAD_PAGE]; `null` se l'app ha un suo ripiego). `false` se niente sul telefono sa aprirli: il
 * tocco non fa niente, mai un crash. **Nessuna rete e nessun login**: si aprono solo lo Store o quella pagina.
 */
fun openPampaAccountAction(
  context: Context,
  action: PampaAccountAction,
  storeIntent: (String) -> Intent? = { PampaAccount.storeIntent(context, it) },
  downloadPage: String? = PampaStoreLinks.DOWNLOAD_PAGE,
): Boolean = PampaStoreLinks.open(context, PampaStoreLinks.intents(context, action.storeSection?.let(storeIntent), downloadPage))

/** Quello che mostra la riga, ricavato dallo stato senza Compose: titolo, sottotitolo, nome per l'avatar, azione. */
data class PampaAccountRowModel(val title: String, val subtitle: String, val avatarName: String, val avatarKey: String, val action: PampaAccountAction)

/**
 * La riga per [state]. Una funzione pura: le prove la controllano stato per stato. Di serie le parole della lingua del
 * processo ([FluidLanguage.current]); i componenti passano quelle della composizione.
 */
fun pampaAccountRowModel(state: AccountState, labels: PampaAccountLabels = PampaAccountLabels.of(FluidLanguage.current)): PampaAccountRowModel = when (state) {
  AccountState.NoStore -> PampaAccountRowModel(labels.title, labels.noStore, "", "pampa", PampaAccountAction.DOWNLOAD_STORE)
  is AccountState.StoreTooOld -> PampaAccountRowModel(labels.title, labels.storeTooOld, "", "pampa", PampaAccountAction.UPDATE_STORE)
  AccountState.SignedOut -> PampaAccountRowModel(labels.title, labels.signedOut, "", "pampa", PampaAccountAction.SIGN_IN)
  is AccountState.SignedIn -> PampaAccountRowModel(
    title = state.profile.displayName.ifBlank { labels.title },
    subtitle = if (state.profile.recoverySession) labels.recoverySession else labels.signedIn,
    avatarName = state.profile.displayName,
    avatarKey = state.profile.id.ifBlank { state.profile.displayName },
    action = PampaAccountAction.OPEN_ACCOUNT,
  )
}

/**
 * F8.79 (M-95) · Vero se l'avatar dell'account è **neutro**: nessuno è entrato (`NoStore`, `StoreTooOld`, `SignedOut`).
 * Il colore d'identità (quello che viene dall'id dell'account, lo stesso in ogni app Pampa) è di chi è entrato: senza
 * Store un tondo ocra pieno diceva «c'è un account» dove non c'è niente, ed era la sola cosa colorata di una riga che
 * il menu dell'avatar, nello stesso stato, mostra grigia e discreta.
 */
val PampaAccountRowModel.neutralAvatar: Boolean get() = action != PampaAccountAction.OPEN_ACCOUNT

/**
 * L'avatar dell'account: le iniziali del nome su un colore che viene dall'id dell'account (lo stesso in ogni app), o,
 * quando nessuno è entrato, il glifo di una persona **neutro** ([neutralAvatar], F8.79, M-95): un tondo appena velato
 * nell'inchiostro del testo secondario (`onSurfaceVariant`) col glifo nello stesso inchiostro, senza il colore
 * d'identità. È [FluidAvatar] dell'engine: nessuna crittografia, nessuna chiave (progetto, T10). Con l'account chiuso
 * (R39.4) resta com'è, una sagoma senza parole e senza tocco: un tasto che serve solo ad aprire il menu dell'account lo
 * toglie l'app, con [PampaAccount.accountVisible].
 */
@Composable
fun PampaAccountAvatar(state: AccountState, modifier: Modifier = Modifier, size: Dp = FluidAvatarDefaults.Size) {
  val model = pampaAccountRowModel(state, PampaAccountLabels.of(fluidLanguage()))
  PampaAvatarFor(model, modifier, size)
}

/** L'avatar di [model]: quello dell'account se si è entrati, quello neutro negli altri stati. */
@Composable
private fun PampaAvatarFor(model: PampaAccountRowModel, modifier: Modifier = Modifier, size: Dp = FluidAvatarDefaults.Size) {
  if (model.neutralAvatar) {
    PampaNeutralAvatar(modifier, size)
  } else {
    FluidAvatar(name = model.avatarName, key = model.avatarKey, modifier = modifier, size = size)
  }
}

/**
 * F8.79 (M-95) · L'avatar di chi non è entrato: il glifo di una persona in `onSurfaceVariant` su un tondo dello stesso
 * inchiostro al 14% (si legge su ogni fondo del tema, chiaro e scuro, e non porta nessun colore dell'identità). Decorativo:
 * la riga dice già «Account Pampa» e cosa fare.
 */
@Composable
private fun PampaNeutralAvatar(modifier: Modifier = Modifier, size: Dp = FluidAvatarDefaults.Size) {
  val ink = MaterialTheme.colorScheme.onSurfaceVariant
  Box(
    modifier = modifier.size(size).clip(FluidCapsuleShape).background(ink.copy(alpha = NeutralAvatarFill)).clearAndSetSemantics { },
    contentAlignment = Alignment.Center,
  ) {
    FluidIcon(imageVector = FluidIcons.Person, contentDescription = null, tint = ink, size = size * NeutralAvatarGlyph)
  }
}

/** Il velo del tondo neutro: il 14% dell'inchiostro, quanto la selezione di una riga della barra laterale. */
private const val NeutralAvatarFill = 0.14f

/** Il glifo in frazione del lato: poco più della metà del tondo, come quello di [FluidAvatar]. */
private const val NeutralAvatarGlyph = 0.58f

/**
 * La riga «Account Pampa» per le impostazioni di un'app, nei quattro stati di [AccountState]:
 * - `NoStore`: «L'Account Pampa si usa con Pampa Store», il tocco porta alla pagina da cui si scarica lo Store;
 * - `StoreTooOld`: «Aggiorna Pampa Store per usare l'account»;
 * - `SignedOut`: «Accedi con Pampa Store», che apre lo Store sulla pagina giusta;
 * - `SignedIn`: «Alessio · Account Pampa», con l'avatar.
 *
 * È una riga di gruppo dell'engine ([FluidListRow]): sta dentro un `FluidListGroup` come le altre.
 *
 * **Account chiuso** (R39.4): se Pampa Store ha detto che l'Account Pampa è chiuso e nessuno è entrato la riga **non
 * c'è**, e torna da sola quando lo Store riapre. Il titolo e il gruppo intorno sono dell'app: li toglie con
 * [PampaAccount.accountVisible].
 */
@Composable
fun PampaAccountRow(
  state: AccountState,
  onAction: (PampaAccountAction) -> Unit,
  modifier: Modifier = Modifier,
  labels: PampaAccountLabels = PampaAccountLabels.of(fluidLanguage()),
) {
  if (pampaAccountHidden(state)) return
  val model = pampaAccountRowModel(state, labels)
  FluidListRow(
    title = model.title,
    subtitle = model.subtitle,
    modifier = modifier,
    leading = { PampaAvatarFor(model) },
    leadingTile = false,
    onClick = { onAction(model.action) },
  )
}

/**
 * R39.4 · Con uno [state] passato dall'app: vero se nessuno è entrato e l'account è chiuso, o lo Store non ha ancora
 * risposto. Lo dice il cliente di questo processo, che parla con lo stesso Store; qui non si crea, così un'anteprima resta
 * com'è.
 */
@OptIn(PampaAccountInternalApi::class)
@Composable
internal fun pampaAccountHidden(state: AccountState): Boolean {
  val hidden by PampaAccount.accountHidden.collectAsState()
  return hidden && state !is AccountState.SignedIn
}

/**
 * La riga già collegata a [PampaAccount]: legge lo stato, lo rilegge quando la riga compare, e al tocco apre lo Store
 * sulla pagina giusta ([openPampaAccountAction]). Senza Store, di serie, apre la pagina da cui si scarica
 * ([PampaStoreLinks.DOWNLOAD_PAGE], F8.71, M-83); un'app che vuole fare altro passa [onDownloadStore], che vale anche
 * quando lo Store c'è ma niente sa aprirlo. Segue [PampaAccount.accountVisible] (R39.4): con l'account chiuso non c'è.
 */
@Composable
fun PampaAccountRow(
  onDownloadStore: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
  labels: PampaAccountLabels = PampaAccountLabels.of(fluidLanguage()),
) {
  val context = LocalContext.current
  val state by PampaAccount.state(context).collectAsState()
  val visible by PampaAccount.accountVisible(context).collectAsState()
  LaunchedEffect(Unit) { PampaAccount.refresh(context) }
  if (!visible) return
  PampaAccountRow(state, modifier = modifier, labels = labels, onAction = { action ->
    val opened = openPampaAccountAction(context, action, downloadPage = if (onDownloadStore == null) PampaStoreLinks.DOWNLOAD_PAGE else null)
    if (!opened) onDownloadStore?.invoke()
  })
}
