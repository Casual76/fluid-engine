package dev.antigravity.fluidengine.wear.components

import android.content.ComponentName
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.wear.tiles.FluidTileAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class R39CVSignaturesTest {
  private val int = Int::class.javaPrimitiveType!!
  private val string = String::class.java

  @Test fun elencoERigaConComposerEMaschere() {
    val list = Class.forName("dev.antigravity.fluidengine.wear.components.FluidWearListKt")
    list.getMethod("FluidWearList", string, Modifier::class.java, Function1::class.java, Composer::class.java, int, int)
    val rows = Class.forName("dev.antigravity.fluidengine.wear.components.FluidWearRowsKt")
    rows.getMethod(
      "FluidWearListRow", string, Modifier::class.java, string, Function0::class.java, Function0::class.java,
      Function2::class.java, Function3::class.java, Boolean::class.javaPrimitiveType, Composer::class.java, int, int,
    )
  }

  @Test fun anelloConColoreEMargineComeNellaR38() {
    val rings = Class.forName("dev.antigravity.fluidengine.wear.components.FluidEdgeProgressRingKt")
    val long = Long::class.javaPrimitiveType
    val bool = Boolean::class.javaPrimitiveType
    val params = listOf(Function0::class.java, long, bool, Modifier::class.java, bool, long, Float::class.javaPrimitiveType,
      Composer::class.java, int, int)
    assertTrue(rings.methods.any { it.name.startsWith("FluidEdgeGlowRing-") && it.parameterTypes.toList() == params })
  }

  @Test fun costruttoreCopiaEScomposizioneDelTasto() {
    val type = FluidTileAction::class.java
    val params = arrayOf(string, ComponentName::class.java, string)
    type.getConstructor(*params)
    type.getConstructor(*params, int, Class.forName("kotlin.jvm.internal.DefaultConstructorMarker"))
    type.getMethod("copy", *params)
    type.getMethod("copy\$default", type, *params, int, Any::class.java)
    params.forEachIndexed { index, param -> assertEquals(param, type.getMethod("component${index + 1}").returnType) }
  }
}

@Composable
@Suppress("unused")
private fun OldCalls(content: FluidWearListScope.() -> Unit) {
  FluidWearList("A", Modifier, content)
  FluidWearList("A", Modifier, rememberFluidWearListState(), {}, false, content)
  FluidWearList("A", Modifier, content, rememberFluidWearListState(), {}, false)
  FluidWearList(title = "B", content = content)
  FluidWearList(null) { item { FluidWearListRow("C", Modifier, null, null, null, null, null, true) } }
  FluidEdgeGlowRing({ 0L }, 1L, false)
}
