package dev.antigravity.fluidengine.people.store

import dev.antigravity.fluidengine.account.crypto.PampaChatIds
import dev.antigravity.fluidengine.people.Contact
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleSnapshot
import dev.antigravity.fluidengine.people.PersonLockedException

/**
 * Identificativi Chat per il gestore nello Store. [PersonLockedException] va tradotta in `locked` dal gestore.
 * Alle chiamate fra app si passano solo le stringhe degli id. Fra Store si usano caselle e id di gruppo.
 */
class PeopleChatIds(private val people: PeopleClient) {
  /** Profilo corrente, per ricollegare l'archivio della Chat dopo un ripristino. */
  fun persona(): String = people.persona.withChatIdSecret(PampaChatIds::persona)

  /** Id della persona, dalla radice pubblica già verificata dal chiamante. */
  fun pid(publicRoot: ByteArray): String =
    people.persona.withChatIdSecret { PampaChatIds.pid(it, publicRoot) }

  /** Id della chat a due, dalla radice pubblica già verificata dell'altra persona. */
  fun directCid(publicRoot: ByteArray): String =
    people.persona.withChatIdSecret { PampaChatIds.directCid(it, publicRoot) }

  /** Id della chat di gruppo, dallo stesso id del gruppo usato fra Store. */
  fun groupCid(groupId: String): String =
    people.persona.withChatIdSecret { PampaChatIds.groupCid(it, groupId) }

  /** Risoluzione interna nella rubrica, fra i contatti accettati e raggiungibili. */
  fun personForPid(pid: String): Contact? = people.persona.withChatIdSecret { secret ->
    people.snapshot().chatContacts().firstOrNull { PampaChatIds.pid(secret, it.card.root) == pid }
  }

  /** Converte il filo di trasporto attivo di un contatto esistente nel suo cid stabile. */
  fun directCidForChatId(chatId: String): String? = people.persona.withChatIdSecret { secret ->
    val contact = people.snapshot().chatContacts().firstOrNull { it.chatId == chatId }
    contact?.let { PampaChatIds.directCid(secret, it.card.root) }
  }

  /** Deriva una chiave per un servizio interno allo Store. Non usarla in una risposta del provider. */
  fun serviceKey(label: String): ByteArray =
    people.persona.withChatIdSecret { PampaChatIds.serviceKey(it, label) }

  /** F8.126b · Dalla fotografia della rubrica: si legge senza aspettare un ritiro sulla rete. */
  private fun PeopleSnapshot.chatContacts(): Sequence<Contact> =
    contacts.values.asSequence().filter { it.accepted && it.card.mailbox !in blocked }
}
