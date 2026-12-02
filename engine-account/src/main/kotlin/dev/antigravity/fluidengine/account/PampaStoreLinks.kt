package dev.antigravity.fluidengine.account

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * F8.71 (M-83, Pampa Mail) · Dove si va per Pampa Store, in un posto solo per tutto l'ecosistema.
 *
 * Senza Store un'app Pampa manda la persona a [DOWNLOAD_PAGE], la pagina da cui si scarica lo Store: oggi i rilasci del
 * suo repository pubblico (lo Store non e' su Google Play). Il giorno in cui nascera' una pagina su `pampa-apps.com` si
 * cambia qui, e la seguono `PampaAccountRow`, la voce del menu dell'account e ogni app.
 *
 * **Nessuna rete e nessun login**: queste funzioni preparano e aprono degli intent. La pagina la carica il browser, se la
 * persona la tocca; lo Store lo apre il sistema.
 */
object PampaStoreLinks {
  /** La pagina da cui si scarica Pampa Store, quando sul telefono non c'e'. */
  const val DOWNLOAD_PAGE: String = "https://github.com/Casual76/Pampa-store/releases/latest"

  /** L'intent che apre [page] nel browser, in un compito suo. */
  @JvmStatic
  @JvmOverloads
  fun downloadPageIntent(page: String = DOWNLOAD_PAGE): Intent =
    Intent(Intent.ACTION_VIEW, Uri.parse(page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  /**
   * Gli intent da provare per aprire lo Store, nell'ordine: [storeIntent] (lo Store sulla sua pagina, di solito
   * [PampaAccount.storeIntent]); lo Store com'e', dalla sua attivita' principale, per uno Store vecchio che non conosce
   * `dev.pampa.account.OPEN`; la pagina [downloadPage]. Senza Store ([storeIntent] `null`) resta solo la pagina. Con
   * [downloadPage] `null` la pagina non c'e' (l'app ha un suo ripiego).
   */
  @JvmStatic
  @JvmOverloads
  fun intents(context: Context, storeIntent: Intent?, downloadPage: String? = DOWNLOAD_PAGE): List<Intent> {
    val launch = storeIntent?.`package`
      ?.let { runCatching { context.packageManager.getLaunchIntentForPackage(it) }.getOrNull() }
      ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return listOfNotNull(storeIntent, launch, downloadPage?.let(::downloadPageIntent))
  }

  /**
   * Apre il primo di [intents] che il telefono sa aprire. `false` se nessuno: il tocco non fa niente, mai un crash
   * (un'attivita' che manca o che non e' esportata per noi passa alla prossima).
   */
  @JvmStatic
  fun open(context: Context, intents: List<Intent>): Boolean {
    for (intent in intents) {
      try {
        context.startActivity(intent)
        return true
      } catch (_: ActivityNotFoundException) {
        // La prossima della fila.
      } catch (_: SecurityException) {
        // Un'attivita' non esportata col nostro filtro: per noi non c'e'.
      }
    }
    return false
  }
}
