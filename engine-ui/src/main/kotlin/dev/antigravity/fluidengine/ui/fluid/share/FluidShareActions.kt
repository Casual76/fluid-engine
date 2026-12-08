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
   *
   * CV-03b · [onBeforeExternalLaunch] viene invocato esattamente prima di lanciare un'Activity o il selettore esterno (e
   * mai se nessun'altra app apre il file). Quando l'azione è eseguita dentro [FluidShareSheet], eredita anche il suo
   * `onBeforeExternalLaunch`. R36 · **Senza valore di serie, di proposito** (come `largeTitleMaxLines` di `FluidScreen`):
   * nessuna chiamata R35, per nome, per posizione o con la lambda in coda (che resta [onNoOtherApp]), arriva qui; questa
   * firma si sceglie solo scrivendolo. Sta prima di [noOtherApp], dove una chiamata R35 per posizione passa una `String` e
   * mai una lambda, così le due firme non si contendono mai la stessa chiamata.
   */
  fun openInDefaultApp(
    context: Context,
    title: String = FluidLabels.of(FluidLanguage.of(context)).viewer.frame.openInDefaultApp,
    icon: ImageVector = FluidIcons.OpenInNew,
    onBeforeExternalLaunch: () -> Unit,
    noOtherApp: String = fluidNoOtherAppNotice(FluidLanguage.of(context)),
    onNoOtherApp: ((FluidShareItem) -> Unit)? = null,
  ): FluidShareAction = FluidShareAction(OpenInDefaultAppId, title, icon) { item ->
    val notice: () -> Unit = onNoOtherApp?.let { { it(item) } } ?: { FluidOpenWith.showNoOtherApp(context, noOtherApp) }
    openInDefault(context, item, notice, onBeforeExternalLaunch)
  }

  /**
   * [openInDefaultApp] senza l'hook dei lanci esterni: la firma della R35, intera e visibile (anche nel bytecode), per le
   * chiamate per nome, per posizione e con la lambda in coda, che resta [onNoOtherApp]
   * (`openInDefaultApp(context) { item -> avviso(item.fileName) }`). Dentro [FluidShareSheet] l'azione eredita comunque
   * l'`onBeforeExternalLaunch` del foglio.
   */
  fun openInDefaultApp(
    context: Context,
    title: String = FluidLabels.of(FluidLanguage.of(context)).viewer.frame.openInDefaultApp,
    icon: ImageVector = FluidIcons.OpenInNew,
    noOtherApp: String = fluidNoOtherAppNotice(FluidLanguage.of(context)),
    onNoOtherApp: ((FluidShareItem) -> Unit)? = null,
  ): FluidShareAction = openInDefaultApp(
    context = context,
    title = title,
    icon = icon,
    onBeforeExternalLaunch = NoOpExternalLaunch,
    noOtherApp = noOtherApp,
    onNoOtherApp = onNoOtherApp,
  )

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

  private fun notifyBeforeExternalLaunch(explicit: () -> Unit) {
    val sheetHook = ActiveSheetExternalLaunchHook.get()
    if (sheetHook != null && sheetHook !== explicit) {
      sheetHook()
    }
    explicit()
  }

  /**
   * R36 · CV-03b · Una risoluzione sola per ogni tentativo: la stessa decide se chiamare l'hook e cosa far partire
   * ([FluidOpenWith.launchInDefaultApp], poi, se Android rifiuta, [FluidOpenWith.launchChooser]). Prima si risolveva una
   * volta per l'hook e un'altra per l'avvio.
   */
  private fun openInDefault(
    context: Context,
    item: FluidShareItem,
    notice: () -> Unit,
    onBeforeExternalLaunch: () -> Unit,
  ) {
    val uri = item.uris.firstOrNull() ?: return
    val before = { notifyBeforeExternalLaunch(onBeforeExternalLaunch) }
    val view = FluidOpenWith.viewIntent(uri, item.mimeType, item.title)
    val result = FluidOpenWith.launchInDefaultApp(context, view, item.title, onNoOtherApp = notice, onBeforeLaunch = before)
    if (result == FluidOpenResult.Failed) {
      // Un permesso sull'indirizzo che Android rifiuta: il selettore senza questa app, che lo dice con le sue parole.
      val retry = FluidOpenWith.viewIntent(uri, item.mimeType, item.title)
      FluidOpenWith.launchChooser(context, retry, item.title, onNoOtherApp = notice, onBeforeLaunch = before)
    }
  }
}

private val NoOpExternalLaunch: () -> Unit = {}

private val ActiveSheetExternalLaunchHook = ThreadLocal<(() -> Unit)?>()

/**
 * CV-03b · Rende disponibile l'hook `onBeforeExternalLaunch` del [FluidShareSheet] durante l'esecuzione di
 * un'azione del foglio (così [FluidShareActions.openInDefaultApp] lo invoca subito prima di lanciare un'altra app,
 * senza farlo scattare per azioni puramente in-app).
 */
internal inline fun <R> withFluidShareExternalLaunchHook(
  noinline hook: () -> Unit,
  block: () -> R,
): R {
  val previous = ActiveSheetExternalLaunchHook.get()
  ActiveSheetExternalLaunchHook.set(hook)
  return try {
    block()
  } finally {
    if (previous == null) ActiveSheetExternalLaunchHook.remove() else ActiveSheetExternalLaunchHook.set(previous)
  }
}
