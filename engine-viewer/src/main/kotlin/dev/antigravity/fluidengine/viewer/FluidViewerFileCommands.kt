package dev.antigravity.fluidengine.viewer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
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
 *   shareableUri = { file -> FileProvider.getUriForFile(context, autorita, File(file.uri.path!!)) })
 * FluidFileViewer(count = files.count, content = files::content, fileActions = { i -> files.fileActions(i, commands) })
 * ```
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
   */
  val shareableUri: ((FluidViewerFile) -> Uri?)? = null,
  /**
   * F8.30 · L'avviso di «Apri con…» di serie quando nessun'altra app apre il file: questa app non compare mai nel
   * selettore ([FluidOpenWith]), e un selettore vuoto non parte. F8.30b: l'avviso è la notifica di vetro dell'engine
   * (`rememberFluidNoOtherAppNotice`, col nome del file), il `Toast` solo se l'app non ha la notifica.
   */
  val noOtherApp: String = FluidOpenWith.NoOtherAppNotice,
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
 * - le voci dell'app ([commands]): Duplica, Sposta, Rinomina, le sue in più, Elimina.
 *
 * Null se la pagina non c'è. Si chiama dentro `fileActions` di `FluidFileViewer`.
 */
@Composable
fun FluidViewerFiles.fileActions(index: Int, commands: FluidViewerFileCommands = FluidViewerFileCommands()): FluidViewerFileActions? {
  val file = files.getOrNull(index) ?: return null
  val context = LocalContext.current
  val notice = rememberFluidNoOtherAppNotice(commands.noOtherApp)
  val address = commands.shareableUri?.invoke(file) ?: file.uri.takeIf { fluidViewerUriLeavesApp(it) }
  val appShare = share
  val appOpenWith = openWith
  return FluidViewerFileActions(
    share = appShare?.let { { it(file) } } ?: address?.let { { fluidShareViewerFile(context, file, it) } },
    openWith = appOpenWith?.let { { it(file) } } ?: address?.let { { fluidOpenViewerFileWith(context, file, it, onNoOtherApp = { notice(file.name) }) } },
    copy = address?.let { { fluidCopyViewerFile(context, file, it) } },
    rename = commands.rename?.let { { it(file) } },
    move = commands.move?.let { { it(file) } },
    duplicate = commands.duplicate?.let { { it(file) } },
    delete = commands.delete?.let { { it(file) } },
    more = commands.more?.invoke(file).orEmpty(),
    // R5 (`review/R5/w2/sol.md` W2-S1): il «Condividi» dell'app vince. Con l'oggetto di serie il tasto in alto a destra
    // del foglio apriva il foglio di condivisione dell'engine col file di partenza, e il comando dell'app (una copia
    // senza posizione, un file preparato) non arrivava mai. L'oggetto c'è solo quando l'app usa la condivisione di serie.
    shareItem = if (appShare != null) null else fluidViewerShareItem(file, address),
  )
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
private fun fluidCopyViewerFile(context: Context, file: FluidViewerFile, uri: Uri) {
  val clipboard = context.getSystemService(ClipboardManager::class.java)
  clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, file.name, uri))
}
