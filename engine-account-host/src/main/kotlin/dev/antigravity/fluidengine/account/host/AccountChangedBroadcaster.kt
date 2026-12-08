package dev.antigravity.fluidengine.account.host

import android.app.BroadcastOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dev.antigravity.fluidengine.account.AccountProtocol

/**
 * F10.8 · L'avviso dello Store alle app quando cambia qualcosa (`b\api.md` § 5.4): `dev.pampa.account.CHANGED`, con
 * dentro solo `what` (`appearance`, `places`, `state`, …). **Esplicito**, uno per app: si mandano solo alle app che
 * hanno il ricevitore di `engine-account` **e la firma dello Store**. Un'app con un'altra firma non sa nemmeno che
 * qualcosa è cambiato.
 *
 * L'app rilegge dal provider. Solo l'uscita da remoto (`wiped`) include i pacchetti fermi: è un avviso di sicurezza.
 * La rilettura all'avvio recupera un avviso perso, anche dopo il primo sblocco del telefono.
 *
 * R36 · FW-11 · Un avviso può andare anche a una sola app ([sendTo]): così `sync.data` ([notifySyncData]), quando il
 * relay ha scritto in una collezione di quell'app.
 *
 * Il manifest di `engine-account-host` dichiara la `<queries>` per vedere i ricevitori.
 */
class AccountChangedBroadcaster(private val context: Context) {

  /** I pacchetti che ricevono l'avviso adesso: quelli col ricevitore e la firma dello Store, tranne lo Store. */
  fun receivers(): List<String> {
    val pm = context.packageManager
    val intent = Intent(AccountProtocol.ACTION_CHANGED)
    @Suppress("DEPRECATION")
    val found = if (Build.VERSION.SDK_INT >= 33) {
      pm.queryBroadcastReceivers(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
      pm.queryBroadcastReceivers(intent, 0)
    }
    return found.mapNotNull { it.activityInfo?.packageName }.distinct()
      .filter { it != context.packageName }
      .filter { runCatching { pm.checkSignatures(context.packageName, it) == PackageManager.SIGNATURE_MATCH }.getOrDefault(false) }
  }

  /** Manda l'avviso [what] a ogni app ([receivers]); risponde a quante. */
  fun send(what: List<String>): Int {
    val targets = receivers()
    for (pkg in targets) deliver(pkg, what)
    return targets.size
  }

  /**
   * R36 · FW-11 · L'avviso [what] a **una sola** app, [packageName], con le stesse regole di [send]: parte solo se l'app
   * ha il ricevitore di `engine-account` e la firma dello Store (mai allo Store stesso), e solo `wiped` sveglia anche
   * un'app ferma. Risponde se è partito.
   */
  fun sendTo(packageName: String, what: List<String>): Boolean {
    if (packageName !in receivers()) return false
    deliver(packageName, what)
    return true
  }

  /**
   * R36 · FW-11 · Il campanello FCM ha detto allo Store che il relay ha scritto in una collezione `sync.data` di
   * [packageName]: l'avviso [AccountProtocol.What.SYNC_DATA] va solo a quell'app, **senza dati personali** (dentro c'è
   * solo `what`: né l'account, né la collezione, né il contenuto). L'app risincronizza col suo token. Un'app ferma non si
   * sveglia: la rilettura al prossimo avvio recupera l'avviso perso. Risponde se è partito ([sendTo]).
   */
  fun notifySyncData(packageName: String): Boolean = sendTo(packageName, listOf(AccountProtocol.What.SYNC_DATA))

  private fun deliver(pkg: String, what: List<String>) {
    val intent = Intent(AccountProtocol.ACTION_CHANGED)
      .setPackage(pkg)
      .putStringArrayListExtra(AccountProtocol.EXTRA_WHAT, ArrayList(what))
    if (AccountProtocol.What.WIPED in what) intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
    if (Build.VERSION.SDK_INT >= 34) {
      context.sendBroadcast(intent, null, BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle())
    } else {
      context.sendBroadcast(intent)
    }
  }
}
