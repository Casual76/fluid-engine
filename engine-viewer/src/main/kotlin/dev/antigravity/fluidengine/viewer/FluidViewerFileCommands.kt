package dev.antigravity.fluidengine.viewer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.share.FluidOpenWith
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareIntents
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.rememberFluidNoOtherAppNotice
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoAction

/**
 * F6C.19 · Le azioni sul file che solo l'app sa fare, per il menu del nome in cima al visore ([FluidViewerFileActions]).
 * Ognuna compare solo se l'app la dà; l'engine le chiama col file della pagina.
 *
 * ```kotlin
 * val files = rememberFluidViewerFiles(list, openWith = ::apri, share = ::condividi)
 * val commands = FluidViewerFileCommands(rename = { file -> rinomina(file) }, delete = { file -> chiediElimina(file) },
 *   outgoing = { file, exit -> FluidViewerOutgoing(FileProvider.getUriForFile(context, autorita, File(file.uri.path!!))) })
 * FluidFileViewer(count = files.count, content = files::content, fileActions = { i -> files.fileActions(i, commands) })
 * ```
 *
 * **Dare il permesso solo al tocco** (F8.49): con [outgoing] il menu del file non chiede nessun indirizzo mentre disegna
 * la pagina, né per le pagine accanto; lo chiede quando la persona tocca «Condividi», «Apri con…» o «Copia», e lì l'app
 * può concedere all'altra app di leggere. Senza [outgoing] vale il modo di prima ([shareableUri]), che l'indirizzo lo
 * chiede mentre la pagina si disegna.
 */
data class FluidViewerFileCommands(
  val rename: ((FluidViewerFile) -> Unit)? = null,
  val move: ((FluidViewerFile) -> Unit)? = null,
  val duplicate: ((FluidViewerFile) -> Unit)? = null,
  /** Elimina, in rosso in fondo al menu. La conferma la chiede l'app. */
  val delete: ((FluidViewerFile) -> Unit)? = null,
  /** Le voci dell'app che non hanno un posto fisso («Salva in Download», «Converti in…»). */
  val more: ((FluidViewerFile) -> List<FluidViewerInfoAction>)? = null,
  /**
   * L'indirizzo che un'altra app può leggere (un `content://`, per esempio di un `FileProvider`). Serve a «Copia» e,
   * se l'app non dà `share` e `openWith` a [rememberFluidViewerFiles], a «Condividi» e «Apri con…». Senza, vale
   * l'indirizzo del file quando non è un `file://`, che Android non lascia uscire dall'app.
   *
   * Si chiama **mentre la pagina si disegna**, anche per le pagine accanto, e a ogni ridisegno: per un indirizzo che
   * costa o che concede un permesso c'è [outgoing] (F8.49), che prende il suo posto.
   */
  val shareableUri: ((FluidViewerFile) -> Uri?)? = null,
  /**
   * F8.30 · L'avviso di «Apri con…» di serie quando nessun'altra app apre il file: questa app non compare mai nel
   * selettore ([FluidOpenWith]), e un selettore vuoto non parte. F8.30b: l'avviso è la notifica di vetro dell'engine
   * (`rememberFluidNoOtherAppNotice`, col nome del file), il `Toast` solo se l'app non ha la notifica. F8.49: lasciata
   * di serie ([FluidOpenWith.NoOtherAppNotice]) vale la frase delle parole del visore, nella loro lingua
   * (`LocalFluidLabels.current.viewer.frame.noOtherApp`).
   */
  val noOtherApp: String = FluidOpenWith.NoOtherAppNotice,
  /**
   * F8.49 (E-35 di Pampa Archive) · **L'indirizzo, chiesto solo al tocco** di «Condividi», «Apri con…» e «Copia» (e del
   * tasto in alto a destra del foglio del visore, che è un «Condividi»). Riceve il file della pagina e il gesto, e dà ciò
   * che esce ([FluidViewerOutgoing]): qui l'app concede il permesso all'altra app. Null: il file non esce, e il visore
   * dice che l'azione non è riuscita (niente ripiego sull'indirizzo del file); lo stesso se lancia un'eccezione o dà un
   * indirizzo che non è `content://` né `android.resource://`.
   *
   * Si chiama una volta per tocco, sul thread principale: deve essere veloce. Mai mentre la pagina si disegna.
   * Con [outgoing] non si usano [shareableUri] né l'indirizzo del file. «Condividi» e «Apri con…» che l'app dà a
   * [rememberFluidViewerFiles] restano i primi (si chiamano al tocco anche loro): [outgoing] vale per quelle che mancano
   * e per «Copia». Nel foglio di condivisione che si apre dal tasto in alto a destra l'indirizzo è quello dato per
   * [FluidViewerExit.Share], e vale per le sue azioni (copiare, aprire nell'app predefinita); se l'attività si ricrea il
   * foglio resta, senza chiederlo di nuovo.
   */
  val outgoing: ((file: FluidViewerFile, exit: FluidViewerExit) -> FluidViewerOutgoing?)? = null,
  /**
   * F8.49 · Con [outgoing], quali file escono con lui: di serie tutti. Per gli altri le voci che passano da [outgoing]
   * («Copia», e «Condividi» e «Apri con…» che l'app non dà a [rememberFluidViewerFiles]) non ci sono. Si chiama mentre la
   * pagina si disegna, quindi risponde sì o no senza preparare indirizzi né concedere niente (un file della cassaforte:
   * no). Senza [outgoing] non si usa.
   */
  val canLeave: (file: FluidViewerFile) -> Boolean = { true },
)

/**
 * F6C.19 · Le voci del menu del file per la pagina [index]:
 * - **Condividi** e **Apri con…**: le callback di [rememberFluidViewerFiles] se l'app le dà, altrimenti l'engine col
 *   selettore di sistema (`ACTION_SEND` e `ACTION_VIEW`) sull'indirizzo che si può dare alle altre app, **senza questa
 *   app** (F8.30, E-04 di Pampa Archive: un'app che è il visore predefinito di un tipo non riapre sé stessa); se nessun'altra
 *   app apre il file, l'avviso [FluidViewerFileCommands.noOtherApp] al posto di un selettore vuoto ([FluidOpenWith]),
 *   con la notifica di vetro dell'engine (F8.30b);
 * - **Copia**: il file negli appunti (`ClipData.newUri`), con lo stesso indirizzo;
 * - **il foglio di condivisione** del foglio del visore (`shareItem`, con «Apri nell'app predefinita»): solo se l'app non
 *   dà il suo `share`, che altrimenti è quello del tasto in alto a destra (R5);
 * - **Stampa** la fa il visore per un documento a pagine; **Informazioni** la aggiunge il visore;
 * - le voci dell'app ([commands]): Duplica, Sposta, Rinomina, le sue in più, Elimina. F8.89: per un file con
 *   `FluidViewerOptions.readOnly` (anche solo il suo, con `optionsFor`) niente Rinomina, Sposta ed Elimina.
 *
 * L'indirizzo che esce viene da [FluidViewerFileCommands.outgoing] al tocco (F8.49), o, senza, da
 * [FluidViewerFileCommands.shareableUri] o dall'indirizzo del file, preparato mentre la pagina si disegna, come prima.
 *
 * Null se la pagina non c'è. Si chiama dentro `fileActions` di `FluidFileViewer`.
 */
@Composable
fun FluidViewerFiles.fileActions(index: Int, commands: FluidViewerFileCommands = FluidViewerFileCommands()): FluidViewerFileActions? {
  val file = files.getOrNull(index) ?: return null
  val context = LocalContext.current
  // La frase di serie segue le parole del visore; una frase dell'app vale com'è.
  val words = LocalFluidLabels.current.viewer.frame
  val notice = rememberFluidNoOtherAppNotice(
    if (commands.noOtherApp == FluidOpenWith.NoOtherAppNotice) words.noOtherApp else commands.noOtherApp)
  val onTap = commands.outgoing != null
  // Il modo di prima: l'indirizzo preparato adesso. Con `outgoing` qui non si chiede niente.
  val prepared = if (onTap) null else commands.shareableUri?.invoke(file) ?: file.uri.takeIf { fluidViewerUriLeavesApp(it) }
  val exit = fluidViewerFileExit(file, commands, prepared)
  val readOnly = optionsOf(file).readOnly
  val appShare = share
  val appOpenWith = openWith
  return FluidViewerFileActions(
    share = appShare?.let { { it(file) } }
      ?: exit?.let { ask -> { fluidShareViewerFile(context, file, ask(FluidViewerExit.Share).uri) } },
    openWith = appOpenWith?.let { { it(file) } } ?: exit?.let { ask -> {
      fluidOpenViewerFileWith(context, file, ask(FluidViewerExit.OpenWith).uri, onNoOtherApp = { notice(file.name) })
    } },
    copy = exit?.let { ask -> { fluidCopyViewerFile(context, file, ask(FluidViewerExit.Copy)) } },
    // F8.89 (E-61): un file «solo lettura» (FluidViewerOptions.readOnly) non si rinomina, non si sposta, non si elimina.
    rename = commands.rename?.takeUnless { readOnly }?.let { { it(file) } },
    move = commands.move?.takeUnless { readOnly }?.let { { it(file) } },
    duplicate = commands.duplicate?.let { { it(file) } },
    delete = commands.delete?.takeUnless { readOnly }?.let { { it(file) } },
    more = commands.more?.invoke(file).orEmpty(),
    // R5 (`review/R5/w2/sol.md` W2-S1): il «Condividi» dell'app vince. Con l'oggetto di serie il tasto in alto a destra
    // del foglio apriva il foglio di condivisione dell'engine col file di partenza, e il comando dell'app (una copia
    // senza posizione, un file preparato) non arrivava mai. L'oggetto c'è solo quando l'app usa la condivisione di serie:
    // preparato prima nel modo di prima, chiesto al tocco con `outgoing` (F8.49).
    shareItem = if (appShare != null || onTap) null else fluidViewerShareItem(file, prepared),
    shareItemAtTap = if (appShare != null || !onTap) null
      else exit?.let { ask -> { fluidViewerShareItem(file, ask(FluidViewerExit.Share).uri) } },
  )
}

/**
 * F8.49 · Come il menu del file ottiene ciò che esce, per «Condividi», «Apri con…» e «Copia»; null se il file non esce
 * (le voci non ci sono). Con [FluidViewerFileCommands.outgoing] si chiede quando la funzione resa si chiama, cioè al
 * tocco, e [FluidViewerFileCommands.canLeave] decide solo se le voci ci sono; senza, il modo di prima adattato alla
 * stessa forma: l'indirizzo [prepared] (di [FluidViewerFileCommands.shareableUri] o del file).
 *
 * Al tocco, un rifiuto dell'app (null), una sua eccezione e un indirizzo che non può uscire diventano un'eccezione, che il
 * visore dice come «Impossibile completare l’azione» senza far partire niente.
 */
internal fun fluidViewerFileExit(
  file: FluidViewerFile,
  commands: FluidViewerFileCommands,
  prepared: Uri?,
): ((FluidViewerExit) -> FluidViewerOutgoing)? {
  val outgoing = commands.outgoing
  if (outgoing == null) {
    val given = prepared?.let { FluidViewerOutgoing(it) } ?: return null
    return { _ -> given }
  }
  if (!commands.canLeave(file)) return null
  return { exit ->
    val given = try {
      outgoing(file, exit)
    } catch (failure: Exception) {
      throw IllegalStateException("L'app non ha dato il file per $exit", failure)
    }
    checkNotNull(given) { "Il file non esce ($exit)" }
    check(fluidViewerUriLeavesApp(given.uri)) { "Un indirizzo ${given.uri.scheme} non esce dall'app" }
    given
  }
}

/**
 * F8.27 · Il file come oggetto del foglio di condivisione (il tasto in alto a destra del foglio del visore): l'indirizzo
 * che le altre app leggono se c'è, altrimenti il file dell'app (`file://`), che il foglio copia nella sua cartella quando
 * si apre. Null per un indirizzo che non è un file (una pagina web, uno schema dell'app). Pura.
 */
internal fun fluidViewerShareItem(file: FluidViewerFile, address: Uri?): FluidShareItem? {
  val uri = address ?: file.uri.takeIf { it.scheme == ContentResolver.SCHEME_FILE } ?: return null
  return FluidShareItem.file(uri, file.name, file.mimeType ?: "application/octet-stream", sizeBytes = file.sizeBytes)
}

/** Se un'altra app può leggere [uri]: un `content://` o una risorsa dell'app, mai un `file://`. Pura. */
internal fun fluidViewerUriLeavesApp(uri: Uri): Boolean =
  uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_ANDROID_RESOURCE

/**
 * «Condividi» di serie: il foglio di Android col file ([FluidShareIntents.chooser]), col permesso di lettura e **senza le
 * attività di questa app** che ricevono una condivisione (F8.30: prima il selettore le mostrava).
 */
internal fun fluidShareViewerFile(context: Context, file: FluidViewerFile, uri: Uri) {
  val item = FluidShareItem.file(uri, file.name, file.mimeType ?: "application/octet-stream", sizeBytes = file.sizeBytes)
  context.startActivity(FluidShareIntents.chooser(context, item, file.name))
}

/**
 * «Apri con…» di serie: il selettore senza questa app, o [onNoOtherApp] se nessun'altra app apre il file (F8.30; nel menu
 * la notifica dell'engine, F8.30b; di serie il ripiego, il `Toast`).
 */
internal fun fluidOpenViewerFileWith(
  context: Context,
  file: FluidViewerFile,
  uri: Uri,
  onNoOtherApp: () -> Unit = { FluidOpenWith.showNoOtherApp(context) },
) {
  FluidOpenWith.openWith(context, uri, file.mimeType, file.name, onNoOtherApp = onNoOtherApp)
}

/** Il file negli appunti, come «Copia» in File di iOS: un'altra app lo incolla. Android 13+ mostra la sua conferma. */
private fun fluidCopyViewerFile(context: Context, file: FluidViewerFile, outgoing: FluidViewerOutgoing) {
  val clipboard = context.getSystemService(ClipboardManager::class.java)
  clipboard.setPrimaryClip(outgoing.clip ?: ClipData.newUri(context.contentResolver, file.name, outgoing.uri))
}
