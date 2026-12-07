package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * F8.132 · Passo 5 · **L'interruttore locale dei gruppi** (Domanda 2 di Alessio: nessun flag remoto). Di serie è spento:
 * il gestore non annuncia `chat.groups` e ogni metodo `chat.group.*` è `unknown_method`, come per uno Store che i gruppi
 * non li sa fare. Acceso (le prove, e lo Store nuovo del Passo 8), annuncia la capacità e serve i metodi.
 */
class F8p132InterruttoreTest {
  private val dir: File = Files.createTempDirectory("chat-interruttore").toFile()

  private class Host : PeopleChatHost {
    override fun signedIn(): ChatSignIn? = null
    override fun people(): PeopleClient? = null
    override fun installedAt(packageName: String): Long? = null
    override fun now() = 1_796_040_000_000L
  }

  private fun store(options: PeopleChatOptions) =
    PeopleChatMethods(Host(), PeopleChatGrants(File(dir, "chat-permessi.json")), PeopleChatArchive(File(dir, "chat"), MemoryPersonVault()), options)

  private fun reason(chat: PeopleChatMethods, method: String): String? =
    (runBlocking { chat.handle(MAIL, method, buildJsonObject {}) }["reason"] as? JsonPrimitive)?.content

  @Test
  fun `di serie spento - niente chat groups e i metodi dei gruppi sono unknown_method`() {
    val chat = store(PeopleChatOptions())
    assertEquals(setOf(AccountChatCapabilities.CHAT), chat.capabilities)
    for (m in GROUP_METHODS) assertEquals(m, "unknown_method", reason(chat, m))
  }

  @Test
  fun `acceso - annuncia chat groups e i metodi dei gruppi passano ai controlli`() {
    val chat = store(PeopleChatOptions(groups = true))
    assertEquals(setOf(AccountChatCapabilities.CHAT, AccountChatCapabilities.GROUPS), chat.capabilities)
    for (m in GROUP_METHODS) assertNotEquals(m, "unknown_method", reason(chat, m))
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
    val GROUP_METHODS = listOf(
      ChatWire.GROUP_CREATE, ChatWire.GROUP_INVITE, ChatWire.GROUP_QR, ChatWire.GROUP_JOIN, ChatWire.GROUP_PENDING, ChatWire.GROUP_APPROVE,
      ChatWire.GROUP_REMOVE, ChatWire.GROUP_ADMIN, ChatWire.GROUP_PROTECT, ChatWire.GROUP_RENAME, ChatWire.GROUP_LEAVE,
    )
  }
}
