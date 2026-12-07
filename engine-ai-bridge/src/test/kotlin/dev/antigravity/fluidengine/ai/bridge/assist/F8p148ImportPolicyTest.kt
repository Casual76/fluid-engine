package dev.antigravity.fluidengine.ai.bridge.assist

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class F8p148ImportPolicyTest {
  @Test fun classeVivaMayImportAndOtherAppsMustOptIn() {
    val policy = AiAssistPolicy()
    assertTrue(policy.allows("dev.antigravity.classevivaexpressive", "import"))
    assertFalse(policy.allows(AiAssistPolicy.KeyboardPackage, "import"))
    assertFalse(policy.allows(Apps.Stranger, "import"))
  }
}
