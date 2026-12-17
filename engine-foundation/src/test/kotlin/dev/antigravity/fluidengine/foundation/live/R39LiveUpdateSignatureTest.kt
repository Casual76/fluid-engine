package dev.antigravity.fluidengine.foundation.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R39 · E-170 · `attention` in coda: le firme JVM di prima restano per le app già compilate, e `copy` di prima lo conserva. */
class R39LiveUpdateSignatureTest {
  private val type = FluidLiveUpdate::class.java
  private val before: Array<Class<*>> = arrayOf(
    String::class.java, FluidLiveKind::class.java, String::class.java, String::class.java, Float::class.javaObjectType,
    List::class.java, List::class.java, FluidLiveTime::class.java, String::class.java, Boolean::class.javaPrimitiveType!!,
    List::class.java, String::class.java, Boolean::class.javaObjectType, FluidLiveOrigin::class.java,
  )
  private val int = Int::class.javaPrimitiveType!!

  @Test fun costruttoreECopyDiPrimaRestano() {
    val old = type.getConstructor(*before)
      .newInstance("id", FluidLiveKind.Transfer, "Foto", null, null, emptyList<Any>(), emptyList<Any>(), null, null, false,
        emptyList<Any>(), null, null, FluidLiveOrigin.User)
    assertFalse(old.attention)
    val waiting = old.copy(attention = true)
    val copied = type.getMethod("copy", *before).invoke(waiting, "id", FluidLiveKind.Transfer, "Altro", null, null,
      emptyList<Any>(), emptyList<Any>(), null, null, false, emptyList<Any>(), null, null, FluidLiveOrigin.User) as FluidLiveUpdate
    assertEquals("Altro", copied.title)
    assertTrue("la copia di prima non perde il campo nuovo", copied.attention)
  }

  @Test fun iPontiDeiValoriDiSerieDiPrimaRestano() {
    val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
    type.getDeclaredConstructor(*before, int, marker)
    type.getDeclaredMethod("copy\$default", type, *before, int, Any::class.java)
    assertEquals(FluidLiveOrigin::class.java, type.getMethod("component14").returnType)
    assertEquals(Boolean::class.javaPrimitiveType, type.getMethod("component15").returnType)
  }
}
