package dev.antigravity.fluidengine.ui.fluid.share

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.vector.ImageVector
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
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
   * serie, Android chiede quale usare (e se l'utente ne sceglie una «Sempre», la prossima volta va lì). «Apri con…» (che
   * chiede sempre) resta nel menu del file del visore.
   *
   * F8.30 (E-04 di Pampa Archive) · **Mai questa app**: se l'app che apre il foglio è lei stessa la predefinita per quel
   * tipo (l'archivio per i PDF), si passa al selettore di Android senza di lei; se nessun'altra app apre il file, niente
   * intent a vuoto ma l'avviso: [onNoOtherApp] se c'è (F8.30b: dentro una pagina la notifica di vetro dell'engine,
   * `onNoOtherApp = { item -> avviso(item.fileName) }` con `val avviso = rememberFluidNoOtherAppNotice(noOtherApp)`; il
   * foglio del visore lo fa da sé), se no il ripiego, un `Toast` con [noOtherApp]. La regola sta in
   * [FluidOpenWith.openInDefaultApp].
   *
   * Il foglio passa l'oggetto già pronto: un file dell'app fuori dalla cartella dell'engine è già copiato lì, quindi l'Uri è
   * un `content://` che l'altra app può leggere.
   *
   * F8.53 · Di serie [title] e [noOtherApp] sono quelli del visore (`FluidViewerStrings`) nella lingua di [context]:
   * «Apri nell'app predefinita» in italiano, «Open in Default App» in inglese.
   */
  fun openInDefaultApp(
    context: Context,
    title: String = FluidLabels.of(FluidLanguage.of(context)).viewer.frame.openInDefaultApp,
    icon: ImageVector = FluidIcons.OpenInNew,
    noOtherApp: String = fluidNoOtherAppNotice(FluidLanguage.of(context)),
    onNoOtherApp: ((FluidShareItem) -> Unit)? = null,
  ): FluidShareAction = FluidShareAction(OpenInDefaultAppId, title, icon) { item ->
    val notice: () -> Unit = onNoOtherApp?.let { { it(item) } } ?: { FluidOpenWith.showNoOtherApp(context, noOtherApp) }
    openInDefault(context, item, notice)
  }

  /**
   * L'`ACTION_VIEW` di [openInDefaultApp] per [item], così com'è, o null se l'oggetto non ha un file. Puro, per le prove:
   * **non toglie questa app**. Per partire senza di lei serve [defaultAppIntent] col `Context`.
   */
  fun defaultAppIntent(item: FluidShareItem): Intent? {
    val uri = item.uris.firstOrNull() ?: return null
    return FluidOpenWith.viewIntent(uri, item.mimeType, item.fileName ?: item.title)
  }

  /**
   * F8.30 · L'intent che «Apri nell'app predefinita» fa partire per [item], senza questa app
   * ([FluidOpenWith.defaultAppIntent]): l'`ACTION_VIEW` (verso l'app di serie quando è un'altra), o il selettore di Android
   * senza questa app. Null se l'oggetto non ha un file o se nessun'altra app lo apre.
   */
  fun defaultAppIntent(context: Context, item: FluidShareItem): Intent? {
    val view = defaultAppIntent(item) ?: return null
    return FluidOpenWith.defaultAppIntent(context, view, item.title)
  }

  private fun openInDefault(context: Context, item: FluidShareItem, notice: () -> Unit) {
    val uri = item.uris.firstOrNull() ?: return
    val result = FluidOpenWith.openInDefaultApp(context, uri, item.mimeType, item.title, onNoOtherApp = notice)
    if (result == FluidOpenResult.Failed) {
      // Un permesso sull'indirizzo che Android rifiuta: il selettore senza questa app, che lo dice con le sue parole.
      FluidOpenWith.openWith(context, uri, item.mimeType, item.title, onNoOtherApp = notice)
    }
  }
}
