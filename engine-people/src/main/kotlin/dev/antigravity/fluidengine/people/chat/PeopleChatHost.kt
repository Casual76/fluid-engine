package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatPushState
import dev.antigravity.fluidengine.people.PeopleClient

/**
 * F8.126 (M-20) · Chi è dentro lo Store adesso, per il gestore della Chat.
 *
 * [signIn] **cambia a ogni ingresso** nell'account (anche rientrando con lo stesso account) e resta uguale quando lo
 * Store riparte: col segno nuovo il gestore dà un `g` nuovo e una coda nuova (§ 1.2, § 3.2). Lo Store lo tiene nella sua
 * sessione; non esce mai verso le app.
 *
 * F8.126b · **Com'è fatto [signIn]**: 16 byte a caso (in base64), fatti dallo Store a ogni ingresso riuscito e salvati con
 * la sua sessione, così restano uguali quando lo Store riparte. Mai un contatore, mai l'ora: uno Store ripartito da zero
 * non può ridare un segno già visto.
 */
data class ChatSignIn(val accountId: String, val signIn: String) {
  override fun toString(): String = "ChatSignIn(account=…)"
}

/**
 * F8.126b · **Chi è dentro adesso, letto in una volta sola** (§ 1.2): l'account col segno dell'ingresso ([who]) e il
 * cliente della sua persona ([people], `null` se la persona non c'è ancora). Il gestore non legge mai l'account e la
 * persona in due momenti diversi: un'uscita o un cambio di account fra le due letture darebbe una coppia che non c'è mai
 * stata.
 */
class ChatSession(val who: ChatSignIn, val people: PeopleClient?) {
  override fun toString(): String = "ChatSession(…)"
}

/** Il campanello dello Store per `chat.hello` (§ 1.8): `fcm`, `polling`, `degraded` col motivo, o `off`. */
data class ChatPush(val state: ChatPushState, val why: String? = null)

/**
 * F8.126 (M-20) · **La porta del gestore della Chat verso lo Store**: quello che il gestore non sa da solo. Lo Store vero
 * la scrive sopra la sua sessione (`AccountSession`), il suo `PeopleClient` e Android; le prove sopra il banco.
 *
 * Il gestore la legge **a ogni chiamata** e non tiene niente in memoria fra una chiamata e l'altra, così un'uscita, un
 * cambio di account o Mail reinstallata si vedono subito anche se nessuno avvisa il gestore.
 */
interface PeopleChatHost {
  /** L'account dentro adesso, o `null` (controllo 4 del § 1.2: `signed_out`). */
  fun signedIn(): ChatSignIn?

  /** Il cliente delle persone dell'account di adesso, o `null` se la persona non è ancora stata creata (`no_people`). */
  fun people(): PeopleClient?

  /**
   * F8.126b · L'account, l'ingresso e la persona di adesso **in una lettura sola** ([ChatSession]). Lo Store vero la
   * scrive sopra un'unica lettura della sua sessione (lo stato dell'account e il cliente delle persone presi insieme). Di
   * serie legge [signedIn] e poi [people]: va bene solo dove i due non cambiano fra una lettura e l'altra (le prove).
   *
   * R39.5 · IA-1 · `null` vuol dire «nessuno è entrato», ed è certo: Mail butta il suo permesso. Se **per ora non si sa** (la
   * sessione non si legge, o si legge e le persone non sono ancora ricollegate) si lancia [java.io.IOException]: Mail
   * riceve `unavailable`, tiene il permesso e riprova.
   */
  fun session(): ChatSession? = signedIn()?.let { ChatSession(it, people()) }

  /**
   * L'ora d'installazione di [packageName] che dà Android (`PackageInfo.firstInstallTime`), o `null` se non c'è. Il sì
   * dell'utente vale solo per l'installazione in cui è stato dato (§ 1.2).
   */
  fun installedAt(packageName: String): Long?

  /** Il telefono non è ancora stato sbloccato dall'accensione: le chiavi di consegna sono chiuse (`locked`). */
  fun locked(): Boolean = false

  /** Il campanello dello Store (M-49). Senza il suo stato vero, `fcm`. */
  fun push(): ChatPush = ChatPush(ChatPushState.FCM)

  /** Lo Store ha il permesso di notifica di Android (la riserva del § 5.2). */
  fun storeAlerts(): Boolean = true

  /** Quanti altri miei dispositivi ha l'account. */
  fun otherDevices(): Int = 0

  /** C'è adesso il canale aperto col server (`chat.attach` → `live`). */
  fun live(): Boolean = false

  /**
   * F8.126 · Il nome di [packageName] da mostrare nella card di una cosa condivisa («Una cosa condivisa da Pampa Notes»,
   * § 1.6): quello della tabella delle app dello Store. Senza nome la card non entra nella Chat (la cosa arriva all'app
   * come sempre).
   */
  fun appName(packageName: String): String? = null

  /**
   * L'avviso `CHANGED` col solo [what] (`chat`), **solo** a [packageName] (§ 1.7): mai col giro della sessione. Lo Store
   * vero usa `AppNotifier.notifyApp`. Si chiama fuori dalla serratura del permesso.
   */
  fun notify(packageName: String, what: String) {}

  /** L'ora di adesso. */
  fun now(): Long = System.currentTimeMillis()

  /**
   * F8.132 · Passo 5 · Un gesto dei gruppi di Mail è entrato nel motore dei gruppi, o chiede la rete (un invito, il QR,
   * un ingresso): lo Store fa girare il motore appena può (`PeopleGroups.sync`), fuori dalla chiamata, e poi chiama
   * `PeopleChatMethods.groupsChanged`.
   */
  fun groupsDue() {}
}
