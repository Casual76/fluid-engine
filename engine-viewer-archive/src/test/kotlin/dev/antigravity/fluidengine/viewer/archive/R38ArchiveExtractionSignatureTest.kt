package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.viewer.FluidViewerFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier
import kotlin.coroutines.Continuation

/**
 * R38 · E-130, E-131, E-133: `FluidArchiveExtraction` riceve `file`, `password()` e `accepted()` senza togliere niente
 * della R37 (il costruttore è `internal`: nessuna app lo chiama). Un'app compilata sulla R37 e non ricompilata chiama questi descrittori JVM: se uno sparisce, cade con
 * `NoSuchMethodError` alla prima estrazione. La classe resta una classe normale (non una data class: niente `copy` né
 * `componentN` da tenere).
 */
class R38ArchiveExtractionSignatureTest {
  private val type = FluidArchiveExtraction::class.java

  private fun method(name: String, vararg params: Class<*>) = type.getMethod(name, *params).also {
    assertTrue("$name è pubblico", Modifier.isPublic(it.modifiers))
    assertFalse("$name non è statico", Modifier.isStatic(it.modifiers))
  }

  @Test fun `i metodi della R37 restano`() {
    assertEquals(List::class.java, method("getFiles").returnType)
    assertEquals(Boolean::class.javaPrimitiveType, method("getWhole").returnType)
    assertEquals(FluidArchiveFingerprint::class.java, method("getFingerprint").returnType)
    assertEquals(Object::class.java, method("writeFiles", Function2::class.java, Continuation::class.java).returnType)
    assertEquals(Object::class.java, method("writeTo", FluidArchiveTarget::class.java, Continuation::class.java).returnType)
  }

  @Test fun `i metodi nuovi della R38`() {
    assertEquals(FluidViewerFile::class.java, method("getFile").returnType)
    assertEquals(CharArray::class.java, method("password").returnType)
    assertEquals(Boolean::class.javaPrimitiveType, method("accepted").returnType)
    assertEquals(Boolean::class.javaPrimitiveType, method("getFitsWriteTo").returnType)
  }

  @Test fun `nessuna data class`() {
    assertTrue(type.methods.none { it.name == "copy" || it.name.startsWith("component") })
  }

  @Test fun `FluidArchiveFamily tiene i suoi costruttori pubblici`() {
    val family = FluidArchiveFamily::class.java
    family.getConstructor()
    family.getConstructor(Function2::class.java)
    family.getConstructor(FluidArchiveStrings::class.java, Function2::class.java, Function2::class.java,
      FluidArchiveLimits::class.java)
  }
}
