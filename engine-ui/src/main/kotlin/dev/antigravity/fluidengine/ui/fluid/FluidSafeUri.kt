package dev.antigravity.fluidengine.ui.fluid

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import dev.antigravity.fluidengine.ui.R
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * R39 · E-152 (Pampa Archive, F11.1) · **Aprire un collegamento senza che l'app si chiuda**, in un posto solo.
 *
 * `UriHandler.openUri` lancia quando nessuna app apre l'indirizzo (`git@github.com:….git`, un telefono senza browser,
 * un'app disattivata): Compose 1.11 trasforma l'`ActivityNotFoundException` in un `IllegalArgumentException`, e se nessuno
 * lo prende l'app si chiude. L'engine apre i link in più punti (la lista delle licenze, «Sorgenti», il Markdown, la
 * privacy di ARCore): tutti passano di qui.
 *
 * - [open] è la parte pura: prova ad aprire e dice se c'è riuscita. Prende le eccezioni di `openUri`
 *   (`ActivityNotFoundException`, `IllegalArgumentException`, `SecurityException` e le altre `RuntimeException`, per
 *   esempio il `FileUriExposedException` di un `file://`); un `Error` non si prende mai.
 * - [rememberFluidSafeUriOpener] è quella da usare in un componente: apre con il gestore dei link in scope
 *   (`LocalUriHandler`) e, se non riesce, **dice «Nessuna app apre questo collegamento»**: con la card di vetro
 *   dell'engine se la pagina ha l'host degli avvisi (`LocalFluidNotificationHostState`), altrimenti con un `Toast`. Un'app
 *   che vuole dirlo a modo suo passa `onOpenFailed` e l'engine tace.
 *
 * Pubblica, non solo per l'engine: un'app che apre un link di un'altra fonte può usarla invece di avvolgere `openUri` in un
 * `runCatching` e lasciare la persona senza una parola.
 */
object FluidSafeUri {
  /** L'identificatore dell'avviso: un tocco ripetuto mentre la card è ancora in scena non ne accoda un'altra. */
  const val NoticeId: String = "fluid-safe-uri:nessuna-app"

  /**
   * Apre [uri] con [handler]. Vero se `openUri` è tornato normalmente; falso se ha lanciato una `RuntimeException`
   * (nessuna app apre l'indirizzo, o Android ha rifiutato l'apertura). Non mostra niente: dire cosa è successo tocca a chi
   * chiama ([rememberFluidSafeUriOpener] lo fa per i componenti).
   */
  @JvmStatic
  fun open(handler: UriHandler, uri: String): Boolean =
    try {
      handler.openUri(uri)
      true
    } catch (_: RuntimeException) {
      false
    }

  /** L'avviso «Nessuna app apre questo collegamento» come notifica dell'engine: tono `Info`, senza titolo. */
  internal fun notification(text: String): FluidNotification =
    FluidNotification(id = NoticeId, title = "", message = text, tone = FluidNotificationTone.Info)

  /** Il ripiego senza host degli avvisi: un `Toast` breve. Mai un'eccezione, nemmeno con un contesto senza finestra. */
  internal fun showToast(context: Context, text: CharSequence) {
    runCatching { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
  }
}

/**
 * R39 · E-152 · Una funzione che apre un indirizzo **senza mai lanciare** ([FluidSafeUri.open]) e, se l'apertura non riesce,
 * lo dice: [onOpenFailed] se l'app l'ha dato (riceve l'indirizzo e l'engine non mostra niente), se no l'avviso
 * [noAppText] come card dell'engine (`LocalFluidNotificationHostState`) o, senza host, come `Toast`.
 *
 * ```kotlin
 * val open = rememberFluidSafeUriOpener()
 * FluidButton("Privacy", onClick = { open("https://example.org/privacy") })
 * ```
 *
 * @param onOpenFailed cosa fare quando l'indirizzo non si apre; null (di serie) è l'avviso dell'engine. Si legge quando
 *   serve: cambiarlo non rifà la funzione restituita.
 * @param noAppText le parole dell'avviso; null (di serie) le legge dalle risorse nel momento in cui servono, nella lingua
 *   del telefono («No app opens this link» / «Nessuna app apre questo collegamento»). Un componente che si ricompone
 *   spesso, come il Markdown in uno stream, non paga niente finché nessun link fallisce.
 * @param useNotificationHost vero (di serie): l'avviso è la card dell'engine se la pagina ha un host degli avvisi. Falso:
 *   sempre un `Toast`. Serve dentro una finestra a parte (un avviso `Dialog`, un foglio): la card starebbe sulla finestra
 *   della pagina, dietro il velo, e non si vedrebbe.
 */
@Composable
fun rememberFluidSafeUriOpener(
  onOpenFailed: ((String) -> Unit)? = null,
  noAppText: String? = null,
  useNotificationHost: Boolean = true,
): (String) -> Unit {
  val handler = LocalUriHandler.current
  val host = if (useNotificationHost) LocalFluidNotificationHostState.current else null
  val context = LocalContext.current
  val resources = LocalResources.current
  val scope = rememberCoroutineScope()
  val failed by rememberUpdatedState(onOpenFailed)
  return remember(handler, host, context, resources, scope, noAppText) {
    { uri: String ->
      if (!FluidSafeUri.open(handler, uri)) {
        val own = failed
        if (own != null) {
          own(uri)
        } else {
          val text = noAppText ?: resources.getString(R.string.fluid_safe_uri_no_app)
          // Subito nella coda: se la pagina se ne va dopo il tocco, la notifica accodata resta (la coda è dell'app intera).
          if (host != null) scope.launch(start = CoroutineStart.UNDISPATCHED) { host.show(FluidSafeUri.notification(text)) }
          else FluidSafeUri.showToast(context, text)
        }
      }
    }
  }
}
