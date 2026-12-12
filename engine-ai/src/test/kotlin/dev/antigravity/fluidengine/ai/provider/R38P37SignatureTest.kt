package dev.antigravity.fluidengine.ai.provider

import org.junit.Assert.*
import org.junit.Test

class R38P37SignatureTest {
  @Test fun previousConstructorsCopiesDefaultMasksAndComponents() {
    val string = String::class.java
    val list = List::class.java
    val bool = Boolean::class.javaPrimitiveType!!
    val int = Int::class.javaPrimitiveType!!
    val long = Long::class.javaPrimitiveType!!
    val nullableInt = Int::class.javaObjectType
    val price = Double::class.javaObjectType
    fun check(type: Class<*>, vararg old: Class<*>, defaults: Boolean = false) {
      type.getConstructor(*old)
      if (defaults) type.getConstructor(*old, int, Class.forName("kotlin.jvm.internal.DefaultConstructorMarker"))
      assertEquals(type, type.getMethod("copy", *old).returnType)
      assertEquals(type, type.getMethod("copy\$default", type, *old, int, Any::class.java).returnType)
      old.forEachIndexed { index, field -> assertEquals(field, type.getMethod("component${index + 1}").returnType) }
      assertTrue(type.declaredConstructors.any { !it.isSynthetic && it.parameterCount > old.size })
    }
    check(dev.antigravity.fluidengine.ai.speech.Transcription::class.java, string, ProviderId::class.java, string)
    dev.antigravity.fluidengine.ai.speech.Transcriber::class.java.getMethod("transcribe", java.io.File::class.java,
      string, string, kotlin.coroutines.Continuation::class.java)
    check(Transcript::class.java, string, string)
    check(TranscribeOptions::class.java, string, string, string)
    check(ModelCatalogue::class.java, list, list)
    check(ModelInfo::class.java, string, string, ModelKind::class.java, nullableInt, nullableInt,
      bool, bool, bool, bool, bool, bool, price, price, bool, bool, defaults = true)
    check(ProviderAttempt::class.java, string, string, string, ProviderDispatch::class.java, bool, int, nullableInt,
      int, long, bool, nullableInt, bool, bool, list, nullableInt, defaults = true)
  }

  @Test fun oldCopyRetainsTheNewFields() {
    val original = Transcript("old", "en", durationMillis = 2000L, detectedLanguage = "it", usage = Usage(0, 0, 0, 0.1))
    val method = Transcript::class.java.getMethod("copy", String::class.java, String::class.java)
    assertEquals(original.copy(text = "new"), method.invoke(original, "new", "en"))
    val image = ModelInfo("id", "Image", ModelKind.IMAGE, pricing = mapOf("image" to 0.1))
    val catalogue = ModelCatalogue(emptyList(), emptyList(), listOf(image))
    val legacy = ModelCatalogue::class.java.getMethod("copy", List::class.java, List::class.java)
    assertEquals(catalogue, legacy.invoke(catalogue, emptyList<ModelInfo>(), emptyList<ModelInfo>()))
  }
}
