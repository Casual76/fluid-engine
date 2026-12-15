package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R39P101BillingTest {
  @Test fun soloIlServizioPassaSulFiloELaRevisioneRestaInPampAI() = runTest {
    scenario {
      val selected = free.copy(billing = AiKeyBilling.Unknown, keyRevision = 42)
      services = listOf(selected, paid)
      start()
      assertEquals("key_billing", state().reason)
      assertEquals(42L, row().control.quote?.keyRevision)
      assertEquals(selected.model, row().control.quote?.model)
      steps()
      services = listOf(paid, selected)
      restart(true)
      val s = state()
      assertEquals("pampai", s.answerIn)
      val wire = AiAssistTranscribeWire.status(s)
      assertEquals(selected.service, s.service)
      assertEquals(selected.service, wire.string("service"))
      val old = kotlinx.serialization.json.JsonObject(wire - "service")
      assertNull(AiAssistTranscribeWire.statusOf(First, old).service)
      assertFalse("keyRevision" in wire || "model" in wire || "quote" in wire)
      assertFalse(s.toString().contains(selected.service))
      services = listOf(free)
      worker.billingChanged(NotesP7, First)
      assertNull(row().control.quote)
      assertFalse("service" in AiAssistTranscribeWire.status(state()))
    }
  }

  @Test fun firmeCompresiIDefaultELeCopieR38() {
    val t = AiAssistTranscriptionStatus::class.java
    for (n in listOf(21, 23, 25)) {
      val last = if (n == 23) java.lang.Long::class.java else String::class.java
      val ctor = t.constructors.single { it.parameterCount == n && it.parameterTypes.last() == last }
      assertNotNull(t.getMethod("copy", *ctor.parameterTypes))
      assertNotNull(t.getMethod("copy\$default", t, *ctor.parameterTypes, Int::class.java, Any::class.java))
      assertNotNull(t.getConstructor(*ctor.parameterTypes, Int::class.java, Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")))
    }
    for (n in 1..25) assertNotNull(t.getMethod("component$n"))
    assertTrue(AiAssistTranscriptionHost::class.java.constructors.any { it.parameterCount == 5 })
    assertTrue(AiAssistHost::class.java.constructors.any { it.parameterTypes.last() == List::class.java })
  }
}
