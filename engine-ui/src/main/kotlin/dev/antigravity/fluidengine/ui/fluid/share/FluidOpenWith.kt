package dev.antigravity.fluidengine.ui.fluid.share

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** F8.30 · Come è finita un'apertura in un'altra app ([FluidOpenWith]). */
enum class FluidOpenResult {
  /** È partito l'`ACTION_VIEW`: l'app predefinita (un'altra), o Android che chiede quale quando questa app non c'entra. */
  Opened,

  /** È partito il selettore di Android, senza questa app. */
  Chooser,

  /** Nessun'altra app apre il file: niente intent a vuoto, l'avviso al suo posto. */
  NoOtherApp,

  /** Android ha rifiutato l'apertura (un permesso sull'indirizzo che manca): chi chiama lo dice a modo suo. */
  Failed,
}

/**
 * F8.30 · **Aprire un file in un'altra app**, in un posto solo: «Apri con…» (chiede sempre) e «Apri nell'app
 * predefinita» (l'app che Android usa per quel tipo). Lo usano il foglio di condivisione
 * ([FluidShareActions.openInDefaultApp]), il menu del file del visore (`engine-viewer`) e l'archivio
 * (`engine-viewer-archive`); un'app lo usa per i suoi «Apri con…».
 *
 * La regola che un'app dimentica (E-04 di Pampa Archive): **mai la propria app**. Un'app che è il visore predefinito di
 * un tipo (l'archivio per i PDF) non deve riaprire sé stessa:
 * - il selettore toglie le attività di questa app che aprirebbero il file (`EXTRA_EXCLUDE_COMPONENTS`, come il Condividi
 *   di [FluidShareIntents.chooser]);
 * - se l'app predefinita è questa app (o non c'è una scelta e questa app è fra le candidate), si passa al selettore senza
 *   di lei; se è un'altra app, va lì. Se questa app non apre quel tipo, Android fa come sempre (l'app di serie, o chiede
 *   quale con «Sempre»);
 * - se **nessun'altra app** apre il file, nessun intent a vuoto: l'avviso «Nessun'altra app apre questo file». Dentro
 *   una pagina l'avviso è quello dell'engine, la notifica di vetro ([rememberFluidNoOtherAppNotice], F8.30b); fuori da
 *   Compose chi chiama passa il suo `onNoOtherApp`, e il ripiego è un `Toast` ([showNoOtherApp]).
 *
 * Le altre app si vedono perché `engine-ui` dichiara nel manifest un `<queries>` per `ACTION_VIEW` sugli indirizzi
 * `content://` di ogni tipo (da Android 11 un'app vede solo le app che dichiara; niente `QUERY_ALL_PACKAGES`).
 *
 * L'indirizzo deve essere uno che l'altra app sa leggere (un `content://` di un `FileProvider`, mai un `file://`): il
 * permesso di lettura va con l'intent (`FLAG_GRANT_READ_URI_PERMISSION` e il `ClipData`).
 */
object FluidOpenWith {
  /**
   * L'avviso quando nessun'altra app apre il file, in italiano. Di serie (F8.53) le funzioni qui sotto usano quello della
   * lingua del telefono (`FluidViewerStrings.noOtherApp` di [FluidLabels.viewer]: questo in italiano, «No other app opens
   * this file» in inglese).
   */
  const val NoOtherAppNotice: String = "Nessun'altra app apre questo file"

  /**
   * F8.30b · L'`id` della notifica dell'avviso ([noOtherAppNotification]): sempre lo stesso, così due tocchi di fila non
   * mettono in coda due card uguali (la coda delle notifiche toglie i doppioni finché la prima è in coda o a vista).
   */
  const val NoOtherAppNotificationId: String = "fluid-open:nessun-altra-app"

  /** `ACTION_VIEW` su [uri] col tipo [mimeType] (se manca, ogni tipo), col permesso di lettura e il `ClipData`. Pura. */
  fun viewIntent(uri: Uri, mimeType: String?, label: CharSequence? = null): Intent =
    Intent(Intent.ACTION_VIEW)
      .setDataAndType(uri, mimeType?.takeIf { it.isNotBlank() } ?: "*/*")
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      .apply { clipData = ClipData.newRawUri(label ?: uri.lastPathSegment.orEmpty(), uri) }

  /** Le attività di **questa** app che aprirebbero [view]: quelle da togliere dal selettore. */
  fun ownComponents(context: Context, view: Intent): List<ComponentName> = runCatching {
    query(context, Intent(view).setComponent(null).setPackage(context.packageName), 0).map { it.component() }.distinct()
  }.getOrDefault(emptyList())

  /** Le attività delle **altre** app che aprono [view] (quelle che il selettore mostrerebbe). */
  fun otherApps(context: Context, view: Intent): List<ComponentName> =
    handlers(context, view).filter { it.activityInfo.packageName != context.packageName }.map { it.component() }.distinct()

  /**
   * L'intent di «Apri con…» per [view]: il selettore di Android senza le attività di questa app, col permesso di lettura.
   * Null se nessun'altra app apre il file (allora l'avviso, mai un selettore vuoto).
   */
  fun chooserIntent(context: Context, view: Intent, title: CharSequence? = null): Intent? {
    if (otherApps(context, view).isEmpty()) return null
    return chooserOf(context, view, title)
  }

  /**
   * L'intent di «Apri nell'app predefinita» per [view]:
   * - questa app non apre quel tipo: [view] com'è (Android usa l'app di serie, o chiede quale con «Sempre»);
   * - la predefinita è un'altra app: [view] diretto a lei;
   * - la predefinita è questa app, o non c'è una scelta: il selettore senza questa app ([chooserIntent]).
   *
   * Null se nessun'altra app apre il file.
   */
  fun defaultAppIntent(context: Context, view: Intent, title: CharSequence? = null): Intent? {
    val all = handlers(context, view)
    val others = all.filter { it.activityInfo.packageName != context.packageName }
    if (others.isEmpty()) return null
    if (all.size == others.size) return Intent(view)
    val preferred = runCatching {
      @Suppress("DEPRECATION")
      context.packageManager.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY)
    }.getOrNull()?.component()
    // `resolveActivity` dà l'app scelta con «Sempre» (o l'unica), oppure il selettore di sistema di Android quando la
    // scelta non c'è: solo un'altra app fra quelle vere vale come predefinita.
    if (preferred != null && others.any { it.component() == preferred }) return Intent(view).setComponent(preferred)
    return chooserOf(context, view, title)
  }

  /**
   * **«Apri con…»**: il selettore di Android su [uri] senza questa app. Se nessun'altra app apre il file, [onNoOtherApp]
   * (di serie il `Toast` con l'avviso nella lingua del telefono) e nessun intent.
   */
  fun openWith(
    context: Context,
    uri: Uri,
    mimeType: String?,
    title: CharSequence? = null,
    onNoOtherApp: () -> Unit = { showNoOtherApp(context) },
  ): FluidOpenResult = launchChooser(context, viewIntent(uri, mimeType, title), title, onNoOtherApp, onBeforeLaunch = {})

  /**
   * **«Apri nell'app predefinita»** su [uri] ([defaultAppIntent]): mai questa app. Se nessun'altra app apre il file,
   * [onNoOtherApp] e nessun intent.
   */
  fun openInDefaultApp(
    context: Context,
    uri: Uri,
    mimeType: String?,
    title: CharSequence? = null,
    onNoOtherApp: () -> Unit = { showNoOtherApp(context) },
  ): FluidOpenResult =
    launchInDefaultApp(context, viewIntent(uri, mimeType, title), title, onNoOtherApp, onBeforeLaunch = {})

  /**
   * R36 · CV-03b · «Apri nell'app predefinita» su [view] con **una risoluzione sola**: [defaultAppIntent] una volta, e
   * quell'intent decide tutto. Nessun'altra app: [onNoOtherApp], [FluidOpenResult.NoOtherApp] e mai [onBeforeLaunch].
   * Se no [onBeforeLaunch] subito prima di `startActivity`, e parte proprio l'intent risolto. Prima chi voleva l'hook
   * (il foglio di condivisione) risolveva per decidere e poi questa funzione risolveva di nuovo per partire.
   */
  internal fun launchInDefaultApp(
    context: Context,
    view: Intent,
    title: CharSequence?,
    onNoOtherApp: () -> Unit,
    onBeforeLaunch: () -> Unit,
  ): FluidOpenResult {
    val intent = defaultAppIntent(context, view, title) ?: return noOtherApp(onNoOtherApp)
    val result = if (intent.action == Intent.ACTION_CHOOSER) FluidOpenResult.Chooser else FluidOpenResult.Opened
    return start(context, intent, result, onNoOtherApp, onBeforeLaunch)
  }

  /**
   * R36 · CV-03b · «Apri con…» su [view] con **una risoluzione sola**: [chooserIntent] una volta; nessun'altra app,
   * [onNoOtherApp] e mai [onBeforeLaunch]; se no [onBeforeLaunch] subito prima di far partire quel selettore.
   */
  internal fun launchChooser(
    context: Context,
    view: Intent,
    title: CharSequence?,
    onNoOtherApp: () -> Unit,
    onBeforeLaunch: () -> Unit,
  ): FluidOpenResult {
    val chooser = chooserIntent(context, view, title) ?: return noOtherApp(onNoOtherApp)
    return start(context, chooser, FluidOpenResult.Chooser, onNoOtherApp, onBeforeLaunch)
  }

  /**
   * Il ripiego dell'avviso, quando non c'è una pagina dell'engine con la sua notifica (fuori da Compose, o un'app senza
   * `FluidNotificationHost`): un `Toast` breve con [text]. Dentro una pagina vale [rememberFluidNoOtherAppNotice].
   */
  fun showNoOtherApp(context: Context, text: CharSequence = fluidNoOtherAppNotice(FluidLanguage.of(context))) {
    runCatching { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
  }

  /**
   * F8.30b · L'avviso come notifica dell'engine (la card di vetro di `FluidNotificationHost`): col nome del file
   * ([detail]) come titolo e [text] sotto; senza nome, solo [text]. Tono `Info`: non è un errore, è una cosa da sapere.
   */
  fun noOtherAppNotification(
    text: String = fluidNoOtherAppNotice(FluidLanguage.current),
    detail: String? = null,
  ): FluidNotification {
    val title = detail?.takeIf { it.isNotBlank() }.orEmpty()
    return FluidNotification(id = NoOtherAppNotificationId, title = title, message = text, tone = FluidNotificationTone.Info)
  }

  private fun noOtherApp(onNoOtherApp: () -> Unit): FluidOpenResult {
    onNoOtherApp()
    return FluidOpenResult.NoOtherApp
  }

  private fun start(
    context: Context,
    intent: Intent,
    result: FluidOpenResult,
    onNoOtherApp: () -> Unit,
    onBeforeLaunch: () -> Unit,
  ): FluidOpenResult {
    // Fuori da un'attività (il contesto dell'applicazione) Android vuole un compito nuovo.
    if (context.findActivity() == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // CV-03b · L'hook (`FluidAppLock.allowLeaving()`) un attimo prima del vero passaggio a un'altra app, mai prima.
    onBeforeLaunch()
    return try {
      context.startActivity(intent)
      result
    } catch (_: ActivityNotFoundException) {
      // L'app è sparita fra la domanda e l'apertura (disinstallata, disattivata).
      noOtherApp(onNoOtherApp)
    } catch (_: SecurityException) {
      FluidOpenResult.Failed
    }
  }

  private fun chooserOf(context: Context, view: Intent, title: CharSequence?): Intent {
    val chooser = Intent.createChooser(view, title)
    val own = ownComponents(context, view)
    if (own.isNotEmpty()) chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, own.toTypedArray())
    // `createChooser` porta già il ClipData e i permessi dell'intent dentro; il flag resta esplicito, come il Condividi.
    if (view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return chooser
  }

  /** Le attività che aprono [view] come farebbe `startActivity` (solo quelle con la categoria `DEFAULT`). */
  private fun handlers(context: Context, view: Intent): List<ResolveInfo> =
    runCatching { query(context, view, PackageManager.MATCH_DEFAULT_ONLY) }.getOrDefault(emptyList())

  @Suppress("DEPRECATION")
  private fun query(context: Context, intent: Intent, flags: Int): List<ResolveInfo> =
    context.packageManager.queryIntentActivities(intent, flags)

  private fun ResolveInfo.component(): ComponentName = ComponentName(activityInfo.packageName, activityInfo.name)

  private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current != null) {
      if (current is Activity) return current
      current = (current as? ContextWrapper)?.baseContext
    }
    return null
  }
}

/**
 * F8.30b · **L'avviso «Nessun'altra app …» con l'avviso dell'engine**: una funzione da passare come `onNoOtherApp` a
 * [FluidOpenWith] o a [FluidShareActions.openInDefaultApp]. Se la pagina ha la notifica dell'engine
 * (`LocalFluidNotificationHostState`, montata alla radice con `FluidNotificationHost`), l'avviso è la card di vetro che
 * scende dalla cima ([FluidOpenWith.noOtherAppNotification]); se no, il ripiego è il `Toast` di sistema
 * ([FluidOpenWith.showNoOtherApp]). Il parametro della funzione è il nome del file (il titolo della card), o null.
 *
 * ```kotlin
 * val avviso = rememberFluidNoOtherAppNotice()
 * FluidOpenWith.openWith(context, uri, tipo, nome, onNoOtherApp = { avviso(nome) })
 * ```
 *
 * La usano da sé il foglio di condivisione del visore, il menu del file del visore e il Condividi di `FluidFileBrowser`.
 */
@Composable
fun rememberFluidNoOtherAppNotice(text: String = LocalFluidLabels.current.viewer.frame.noOtherApp): (detail: String?) -> Unit {
  val host = LocalFluidNotificationHostState.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  return remember(host, context, scope, text) {
    val show: (String?) -> Unit = { detail ->
      if (host == null) {
        FluidOpenWith.showNoOtherApp(context, text)
      } else {
        // Subito nella coda: se la pagina se ne va dopo il tocco, la notifica accodata resta (la coda è dell'app intera).
        scope.launch(start = CoroutineStart.UNDISPATCHED) { host.show(FluidOpenWith.noOtherAppNotification(text, detail)) }
      }
    }
    show
  }
}

/** F8.53 · L'avviso «Nessun'altra app …» nella lingua [language]: lo stesso del visore (`FluidViewerStrings.noOtherApp`). */
internal fun fluidNoOtherAppNotice(language: FluidLanguage): String = FluidLabels.of(language).viewer.frame.noOtherApp
