package dev.antigravity.fluidengine.viewer

import android.content.ClipData
import android.net.Uri

/**
 * F8.49 (E-35 di Pampa Archive) · **Il gesto con cui un file esce verso un'altra app** dal menu del file del visore:
 * quello che [FluidViewerFileCommands.outgoing] riceve, al tocco. Non è un `enum` (regola 3.11): un'uscita nuova è una
 * costante in più, e un `when` di un'app non si rompe.
 */
class FluidViewerExit private constructor(val name: String) {
  override fun toString(): String = name

  companion object {
    /** «Condividi», anche dal tasto in alto a destra del foglio del visore. */
    val Share: FluidViewerExit = FluidViewerExit("Share")

    /** «Apri con…». */
    val OpenWith: FluidViewerExit = FluidViewerExit("OpenWith")

    /** «Copia»: il file negli appunti, che un'altra app incolla. */
    val Copy: FluidViewerExit = FluidViewerExit("Copy")
  }
}

/**
 * F8.49 · **Ciò che esce** al tocco ([FluidViewerFileCommands.outgoing]).
 *
 * @param uri l'indirizzo che l'altra app legge: un `content://` (per esempio di un `FileProvider`) o una risorsa
 *   dell'app (`android.resource://`). Un altro schema, `file://` compreso, non esce: l'azione dice che non è riuscita.
 *   «Condividi» e «Apri con…» lo passano col permesso di lettura (`FLAG_GRANT_READ_URI_PERMISSION` e il `ClipData`).
 * @param clip il `ClipData` di «Copia», se l'app ne vuole uno suo (un nome diverso, il contenuto segnato delicato).
 *   Null: `ClipData.newUri` col nome del file e [uri]. Negli appunti il permesso di leggere [uri] lo dà Android a chi
 *   incolla, purché il provider abbia `android:grantUriPermissions="true"` (il `FileProvider` ce l'ha). «Condividi» e
 *   «Apri con…» non lo usano.
 */
class FluidViewerOutgoing(val uri: Uri, val clip: ClipData? = null)
