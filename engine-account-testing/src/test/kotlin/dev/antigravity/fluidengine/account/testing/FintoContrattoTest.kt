package dev.antigravity.fluidengine.account.testing

// M-47 · Il corredo del contratto sul motore finto, capacità per capacità (§ 8.1). Ogni scenario si fa girare da solo:
//   gradlew :engine-account-testing:testDebugUnitTest --tests "*FintoBaseTest*B14*"
// Al passo 2 il gestore vero (M-20) avrà le stesse classi, con la sua scena al posto del finto.

class FintoBaseTest : ChatBaseContract() {
  override fun harness() = FakeChatHarness()
}

class FintoFilesTest : ChatFilesContract() {
  override fun harness() = FakeChatHarness()
}

/** Provvisorio (D-75): i gruppi seguono il § 3.8 della v3. */
class FintoGroupsTest : ChatGroupsContract() {
  override fun harness() = FakeChatHarness()
}

class FintoLiveTest : ChatLiveContract() {
  override fun harness() = FakeChatHarness()
}

class FintoSealTest : ChatSealContract() {
  override fun harness() = FakeChatHarness()
}

class FintoBackupTest : ChatBackupContract() {
  override fun harness() = FakeChatHarness()
}

class FintoShapesTest : ChatShapesContract() {
  override fun harness() = FakeChatHarness()
}
