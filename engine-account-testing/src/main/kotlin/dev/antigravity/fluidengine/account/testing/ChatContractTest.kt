package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatHello
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatPage
import dev.antigravity.fluidengine.account.chat.ChatRefusal
import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.PampaChats
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestName

/**
 * La base di ogni classe del **corredo del contratto** (M-47, punto 8). Una classe per capacità; ogni prova è uno
 * scenario del catalogo ([ChatScenarios]), col suo codice in testa al nome (`B07`, `F03`, …). Scritte contro la facciata
 * e la scena, girano uguali sul motore finto e, capacità per capacità, sul gestore vero.
 *
 * Per farle girare su uno Store: si estende la classe della capacità e si dà [harness]. Gli scenari di una capacità che
 * lo Store non ha ancora si saltano. Alla fine di ogni scenario nessuna risposta deve essere uscita fuori schema, con un
 * campo vietato o sopra il tetto.
 */
abstract class ChatContractTest {
  /** Lo Store sotto prova, nuovo per ogni scenario. */
  protected abstract fun harness(): ChatContractHarness

  /** La capacità che gli scenari di questa classe provano. */
  /** La capacità che gli scenari di questa classe provano ([AccountChatCapabilities]). */
  protected abstract val capability: String

  protected lateinit var h: ChatContractHarness

  /** Il nome dello scenario che gira: il suo codice (`B07`) decide se lo Store sotto prova lo salta. */
  @get:Rule val scenarioName = TestName()
  protected val chats: PampaChats get() = h.chats
  protected val scene: ChatScene get() = h.scene

  @Before
  fun prepareHarness() {
    h = harness()
    assumeTrue("lo Store sotto prova non ha ancora $capability", capability in h.capabilities)
    h.skip(scenarioName.methodName.substringBefore(' '))?.let { assumeTrue(it, false) }
  }

  @After
  fun repliesInShape() {
    if (!::h.isInitialized) return
    try {
      assertEquals("risposte fuori forma", emptyList<String>(), h.violations())
    } finally {
      // Uno Store sotto prova che tiene risorse (un server finto, cartelle) le lascia qui.
      (h as? AutoCloseable)?.close()
    }
  }

  /** Uno scenario: gira in una coroutine, e una prova JUnit deve rendere `Unit`. */
  protected fun scenario(block: suspend () -> Unit) = runBlocking { block() }

  protected fun <T> ChatResult<T>.ok(): T = (this as? ChatResult.Ok<T>)?.value ?: throw AssertionError("atteso Ok, arrivato $this")

  protected fun ChatResult<*>.refusal(): ChatRefusal = (this as? ChatResult.Refused)?.reason ?: throw AssertionError("atteso un no, arrivato $this")

  /** Account dentro, sì dato, saluto fatto: la facciata ha il suo `g`. */
  protected suspend fun ready(): ChatHello {
    scene.signIn()
    scene.grant()
    return chats.hello().ok()
  }

  /** Un contatto nuovo e la conversazione con lui: (`pid`, `cid`). */
  protected fun contact(name: String = "Marco"): Pair<String, String> {
    val pid = scene.addContact(name)
    return pid to scene.cidOf(pid)
  }

  /** L'impronta SHA-256 in base64url, come la vogliono `chat.file.commit` e `chat.backup.put`. */
  protected fun sha256(bytes: ByteArray): String =
    java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(bytes))

  /** Un `mid` nuovo: 16 byte a caso. */
  protected fun mid(): String = ProvaMail.newMid()

  /** Ritira tutto quello che c'è, pagina dopo pagina, confermando: le voci viste. */
  protected suspend fun drain(): List<ChatItem> {
    val all = ArrayList<ChatItem>()
    while (true) {
      val page: ChatPage = chats.pull().ok()
      if (page.items.isEmpty()) return all
      all += page.items
      chats.ack(page.queue, page.lastSeq!!).ok()
      if (!page.more) return all
    }
  }
}
