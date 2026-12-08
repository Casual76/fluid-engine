package dev.antigravity.fluidengine.account

import dev.antigravity.fluidengine.account.chat.ChatWire
import kotlinx.serialization.json.JsonObject

/**
 * F10.17 · Le capacità della Chat sul telefono (M-18; progetto della Chat di Pampa Mail, § 1.3): `chat` è la base, le
 * altre sono le sue figlie. Lo Store le annuncia **solo a chi le ha** nella sua tabella delle app (`AppPolicy`, solo
 * Pampa Mail) e solo se le sa fare; a ogni metodo `chat.*` controlla quella che serve ([forMethod]). Il protocollo resta
 * `1`: sono capacità nuove, e il server non le conosce.
 */
object AccountChatCapabilities {
  /** La base: `chat.hello`, `chat.settings`, `chat.contacts`, `chat.pull`, `chat.ack`, `chat.send` e gli altri. */
  const val CHAT = "chat"
  /** `chat.file.*` e i descrittori di file. */
  const val FILES = "chat.files"
  /** `chat.group.*`. */
  const val GROUPS = "chat.groups"
  /** `chat.typing` e `chat.live` («sta scrivendo», «in linea»). */
  const val LIVE = "chat.live"
  /** `chat.seal.*` (le conversazioni sigillate). */
  const val SEAL = "chat.seal"
  /** `chat.backup.*` (la copia della Chat, che chiude lo Store). */
  const val BACKUP = "chat.backup"

  val ALL: List<String> = listOf(CHAT, FILES, GROUPS, LIVE, SEAL, BACKUP)

  /** Come cominciano tutti i metodi della Chat. */
  const val METHOD_PREFIX = "chat."

  /**
   * La capacità che serve per il metodo [method], oltre alla base; `null` se non è un metodo della Chat. Un `chat.*` che
   * non si conosce vuole la base: chi non ha la Chat non scopre quali metodi esistono.
   */
  fun forMethod(method: String): String? = when {
    method == ChatWire.WIPE_DONE -> CHAT
    !method.startsWith(METHOD_PREFIX) -> null
    method.startsWith("chat.file.") -> FILES
    method.startsWith("chat.group.") -> GROUPS
    method == "chat.typing" || method == "chat.live" -> LIVE
    method.startsWith("chat.seal.") -> SEAL
    method.startsWith("chat.backup.") -> BACKUP
    else -> CHAT
  }
}

/**
 * F10.17 · Il gestore dei metodi `chat.*` dentro lo Store: lo darà M-20 al provider di `engine-account-host`, come
 * [AccountPeopleMethods] per le persone. [caller] è il pacchetto di chi chiama, preso dal sistema e già controllato:
 * firma, un solo pacchetto per UID, e la capacità che il metodo chiede (`not_allowed` se manca). Il resto (l'account,
 * il sì dell'utente, il numero del permesso) è del gestore. Senza gestore lo Store non annuncia la Chat.
 */
interface AccountChatMethods {
  /** Le capacità che questo Store sa fare ([AccountChatCapabilities.ALL] quando le avrà tutte). */
  val capabilities: Set<String>

  suspend fun handle(caller: String, method: String, request: JsonObject?): JsonObject
}
