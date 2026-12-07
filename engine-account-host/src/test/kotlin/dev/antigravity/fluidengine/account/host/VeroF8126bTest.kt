package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.testing.ChatContractTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.126b · **B06 sul gestore vero**, con testi che una busta vera può portare: lo scenario del corredo (`B06`) usa testi
 * da 8000 caratteri cinesi, oltre i tetti di una busta (8000 caratteri **e** 16 KB in UTF-8, § 2.3), e per il gestore
 * vero resta saltato. Qui 60 messaggi da 16 380 byte in UTF-8 (5460 caratteri) arrivano dalle persone vere e si
 * ritirano a pagine: ogni risposta, misurata dal banco col provider vero (`protocol` e `capabilities` compresi), sta
 * sotto i 256 KB, e nessuna voce si salta o si ripete. B07 (la voce fuori misura) si prova su `ChatBook` in
 * `PeopleChatF8126bTest`: una busta vera non la può portare.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeroF8126bTest : ChatContractTest() {
  @get:Rule val tmp = TemporaryFolder()

  override fun harness() = VeroChatHarness(tmp.root)

  override val capability = AccountChatCapabilities.CHAT

  @Test
  fun `F8126b B06 vera - 60 messaggi da 16 KB in UTF-8 a pagine sotto il tetto, nessuna voce saltata`() = scenario {
    ready()
    val (pid, cid) = contact()
    val text = "漢字".repeat(2_730)
    assertEquals(16_380, text.toByteArray(Charsets.UTF_8).size)
    repeat(60) { scene.incoming(cid, pid, text) }
    var pages = 0
    val seen = ArrayList<ChatItem>()
    while (true) {
      val page = chats.pull().ok()
      if (page.items.isEmpty()) break
      pages++
      seen += page.items
      chats.ack(page.queue, page.lastSeq!!).ok()
      if (!page.more) break
    }
    assertEquals(60, seen.filterIsInstance<ChatItem.Message>().size)
    assertEquals("nessuna voce saltata o ripetuta", (seen.first().seq until seen.first().seq + 60).toList(), seen.map { it.seq })
    assertTrue("più pagine, ognuna sotto il tetto: $pages", pages >= 3)
  }
}
