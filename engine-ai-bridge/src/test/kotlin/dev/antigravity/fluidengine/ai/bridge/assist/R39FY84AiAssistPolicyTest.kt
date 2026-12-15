package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class R39FY84AiAssistPolicyTest {
  private val base = "dev.pampa.fluidify"
  private val variant = "$base.e4"
  // Fluidify offre strumenti, ma di serie non chiede ad Aria. Qui l'ospite la ammette esplicitamente.
  private val entry = AiAssistPolicy.Entry(base, "Fluidify", setOf(AiAssistPolicy.ScopeAnswer))

  @Test fun soloAppNoteConGliStessiAmbitiInSviluppo() {
    val policy = AiAssistPolicy(mapOf(base to entry), devBuild = true)
    assertEquals(entry.copy(packageName = variant), policy.entryFor(variant))
    assertFalse(policy.allows(variant, AiAssistPolicy.ScopeFile))
    assertNull(AiAssistPolicy(devBuild = true).entryFor(variant))
  }

  @Test fun nienteSuffissoInProduzione() {
    assertNull(AiAssistPolicy(mapOf(base to entry)).entryFor(variant))
    assertNull(AiAssistPolicy(devBuild = false).entryFor("dev.pampa.fluidweather.e4"))
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test fun nomeDelloStrumentoDiFluidifyInSviluppo() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      sink.tool("motore_stato", variant)
      sink.text("Fatto.")
    }, policy = AiAssistPolicy(Apps.policy.apps, devBuild = true))
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    assertEquals(listOf("Uso Fluidify"), listener.events.filter { it.type == AiAssistProtocol.TYPE_STATUS }.mapNotNull { it.line })
  }
}
