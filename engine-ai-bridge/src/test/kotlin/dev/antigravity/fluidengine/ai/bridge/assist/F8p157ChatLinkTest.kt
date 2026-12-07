package dev.antigravity.fluidengine.ai.bridge.assist

import android.app.Activity
import android.content.Intent
import android.os.BadParcelableException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class F8p157ChatLinkTest {
  private class EntryActivity(private val caller: String?, private val request: Intent) : Activity() {
    override fun getCallingPackage(): String? = caller
    override fun getPackageName(): String = Apps.School // Esercita il ramo di firma della stessa app.
    override fun getIntent(): Intent = request
  }

  private class UnreadableRequest : Intent(AiAssistChatLink.ACTION) {
    var reads = 0
      private set

    override fun getStringExtra(name: String): String? {
      reads++
      throw BadParcelableException("extra illeggibile")
    }
  }

  private val policy = AiAssistPolicy(
    apps = mapOf(Apps.School to AiAssistPolicy.Entry(Apps.School, "Scuola", setOf(AiAssistPolicy.ScopeChat))),
  )

  @Test fun noSystemCallerLeavesExtrasUnread() = runTest {
    val request = UnreadableRequest()
    val link = AiAssistChatLink(host(ScriptedExecutor { _, _ -> error("non previsto") }, policy = policy))
    assertEquals(AiAssistChatLink.Target.Home, link.resolve(EntryActivity(null, request)))
    assertEquals(0, request.reads)
  }

  @Test fun sameSignatureWithoutChatScopeLeavesExtrasUnread() = runTest {
    val request = UnreadableRequest()
    val link = AiAssistChatLink(host(ScriptedExecutor { _, _ -> error("non previsto") }))
    assertEquals(AiAssistChatLink.Target.Home, link.resolve(EntryActivity(Apps.School, request)))
    assertEquals(0, request.reads)
  }

  @Test fun deniedCallerLeavesExtrasUnread() = runTest {
    val request = UnreadableRequest()
    val consents = allowedConsents().apply { setAppConsent(Apps.School, AiAssistConsentState.Denied) }
    val link = AiAssistChatLink(host(ScriptedExecutor { _, _ -> error("non previsto") }, consents = consents, policy = policy))
    assertEquals(AiAssistChatLink.Target.Home, link.resolve(EntryActivity(Apps.School, request)))
    assertEquals(0, request.reads)
  }

  @Test fun unreadableExtrasFromAnAllowedCallerGoHome() = runTest {
    val request = UnreadableRequest()
    val link = AiAssistChatLink(host(ScriptedExecutor { _, _ -> error("non previsto") }, policy = policy))
    assertEquals(AiAssistChatLink.Target.Home, link.resolve(EntryActivity(Apps.School, request)))
    assertEquals(1, request.reads)
  }
}
