package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.testing.ChatBaseContract
import dev.antigravity.fluidengine.account.testing.ChatShapesContract
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// F8.126 (M-20) · Il corredo del contratto (M-47) sul **gestore vero**, col provider vero e le persone vere: le stesse
// classi del finto (`FintoBaseTest`, `FintoShapesTest`), con la scena di [VeroChatHarness]. Gli scenari che il gestore
// non fa ancora si saltano col motivo scritto in `VeroChatHarness.SKIPS`. Le classi delle capacità figlie (file,
// gruppi, «sta scrivendo», sigilli, copia della Chat) non ci sono: il gestore non le annuncia, e i loro scenari si
// salterebbero tutti. Uno scenario da solo:
//   gradlew :engine-account-host:testDebugUnitTest --tests "*VeroBaseTest*B57*"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeroBaseTest : ChatBaseContract() {
  @get:Rule val tmp = TemporaryFolder()

  override fun harness() = VeroChatHarness(tmp.root)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VeroShapesTest : ChatShapesContract() {
  @get:Rule val tmp = TemporaryFolder()

  override fun harness() = VeroChatHarness(tmp.root)
}
