package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.testing.ChatBaseContract
import dev.antigravity.fluidengine.account.testing.ChatGroupsContract
import dev.antigravity.fluidengine.account.testing.ChatShapesContract
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// F8.126 (M-20) · Il corredo del contratto (M-47) sul **gestore vero**, col provider vero e le persone vere: le stesse
// classi del finto (`FintoBaseTest`, `FintoShapesTest`), con la scena di [VeroChatHarness]. Gli scenari che il gestore
// non fa ancora si saltano col motivo scritto in `VeroChatHarness.SKIPS`. Le classi delle altre capacità figlie (file,
// «sta scrivendo», sigilli, copia della Chat) non ci sono: il gestore non le annuncia, e i loro scenari si salterebbero
// tutti. F8.132 · Passo 5 · I gruppi sì (`VeroGroupsTest`), con l'interruttore locale acceso. Uno scenario da solo:
//   gradlew :engine-account-host:testDebugUnitTest --tests "*VeroBaseTest*B57*"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeroBaseTest : ChatBaseContract() {
  @get:Rule val tmp = TemporaryFolder()

  override fun harness() = VeroChatHarness(tmp.root)

  @org.junit.Test fun wipeDoneReachesTheRealHandler() = kotlinx.coroutines.runBlocking {
    harness().use { h ->
      org.junit.Assert.assertTrue(h.chats.wipeDone("ordine") is dev.antigravity.fluidengine.account.chat.ChatResult.Ok<*>)
    }
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeroShapesTest : ChatShapesContract() {
  @get:Rule val tmp = TemporaryFolder()

  override fun harness() = VeroChatHarness(tmp.root)
}

/** F8.132 · Passo 5 · Il corredo dei gruppi (P13, M-121) sul gestore vero e sui gruppi veri della fila del server finto. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeroGroupsTest : ChatGroupsContract() {
  @get:Rule val tmp = TemporaryFolder()

  override fun harness() = VeroChatHarness(tmp.root)
}
