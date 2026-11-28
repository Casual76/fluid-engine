package dev.antigravity.fluidengine.ui.fluid.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.vector.ImageVector
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.OpenInNew

/**
 * Azioni pronte per il foglio di condivisione ([FluidShareSheet], parametro `actions`).
 */
object FluidShareActions {
  /** L'`id` di [openInDefaultApp], anche per i tag di prova ([FluidShareSheetTags.action]). */
  const val OpenInDefaultAppId: String = "fluid-share:apri-predefinita"

  /**
   * F8.27 · **«Apri nell'app predefinita»** (la scelta di Alessio del 28/11 per il foglio del visore): il file nell'app che
   * Android usa di serie per quel tipo (`ACTION_VIEW` sull'Uri e sul tipo, col permesso di lettura). Se non c'è un'app di
   * serie, Android chiede quale usare (e se l'utente ne sceglie una «Sempre», la prossima volta va lì); se nessuna app apre
   * quel tipo, Android lo dice nel suo foglio. «Apri con…» (che chiede sempre) resta nel menu del file del visore.
   *
   * Il foglio passa l'oggetto già pronto: un file dell'app fuori dalla cartella dell'engine è già copiato lì, quindi l'Uri è
   * un `content://` che l'altra app può leggere.
   */
  fun openInDefaultApp(
    context: Context,
    title: String = "Apri nell'app predefinita",
    icon: ImageVector = FluidIcons.OpenInNew,
  ): FluidShareAction = FluidShareAction(OpenInDefaultAppId, title, icon) { item -> openInDefault(context, item) }

  /** L'intent di [openInDefaultApp] per [item], o null se l'oggetto non ha un file. Puro, per le prove. */
  fun defaultAppIntent(item: FluidShareItem): Intent? {
    val uri = item.uris.firstOrNull() ?: return null
    return Intent(Intent.ACTION_VIEW)
      .setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      .apply { clipData = ClipData.newRawUri(item.fileName ?: item.title, uri) }
  }

  private fun openInDefault(context: Context, item: FluidShareItem) {
    val view = defaultAppIntent(item) ?: return
    try {
      context.startActivity(view)
    } catch (_: ActivityNotFoundException) {
      // Nessuna app per questo tipo: il foglio di Android lo dice con le sue parole.
      runCatching { context.startActivity(Intent.createChooser(view, item.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    } catch (_: SecurityException) {
      runCatching { context.startActivity(Intent.createChooser(view, item.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
  }
}
