package dev.antigravity.fluidengine.wear.sync

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39FW19PayloadTest {
  @get:Rule val folder = TemporaryFolder()
  private val weather = FluidWearStatus("meteo", "Oggi", "9°", updatedAtMillis = 12)
  private val forecast = """{"v":1,"ore":[8,9],"allerta":"pioggia","città":"Forlì"}"""

  @Test fun ilLettoreRifiutaUnCampoNoveTroppoGrande() {
    val size = 64 * 1024 + 1
    val extra = ByteBuffer.allocate(5 + size).put(9).putInt(size).put(ByteArray(size)).array()
    val message = FluidWearFormat.encode(weather) + extra
    assertTrue(FluidWearFormat.decode(message) is FluidWearDecoded.Unreadable)
  }

  @Test fun versioneUnoECampoAppendibileAncheVuoto() {
    val old = FluidWearFormat.encode(weather)
    assertEquals(1, old[3].toInt())
    assertNull((FluidWearFormat.decode(old) as FluidWearDecoded.Status).status.payload)
    for (text in listOf("", forecast, "à".repeat(32 * 1024))) {
      val rich = weather.copy(payload = text)
      val encoded = FluidWearFormat.encode(rich)
      assertArrayEquals(old, encoded.copyOf(old.size))
      val extra = ByteBuffer.wrap(encoded, old.size, encoded.size - old.size)
      assertEquals(9, extra.get().toInt())
      assertEquals(text.toByteArray().size, extra.int)
      assertEquals(FluidWearDecoded.Status(rich), FluidWearFormat.decode(encoded))
    }
    assertThrows(IllegalArgumentException::class.java) { weather.copy(payload = "à".repeat(32 * 1024) + "a") }
  }

  @Test fun ultimoStatoDopoRiavvioERitiro() {
    val path = FluidWearPaths.status(weather.key)
    val store = FluidWearFileStore(folder.newFolder())
    fun restart() = FluidWearSync(FluidWearRole.Watch, store)
    val watch = restart()
    val next = weather.copy(payload = forecast, updatedAtMillis = 13)
    watch.route(path, FluidWearFormat.encode(weather))
    watch.route(path, FluidWearFormat.encode(next))
    watch.route(path, FluidWearFormat.encode(weather))
    assertEquals(next, restart().statuses.get(weather.key))
    restart().routeDeleted(path)
    assertNull(restart().statuses.get(weather.key))
  }

  @Test fun vecchioCostruttoreCopyEMaschereSenzaPerdereIlContenuto() {
    val type = FluidWearStatus::class.java
    val str = String::class.java
    val int = Int::class.javaPrimitiveType!!
    val args = arrayOf(str, str, str, str, Float::class.javaObjectType, Long::class.javaPrimitiveType!!, Long::class.javaObjectType, str)
    type.getConstructor(*args)
    type.getConstructor(*args, int, Class.forName("kotlin.jvm.internal.DefaultConstructorMarker"))
    type.getMethod("copy", *args)
    args.forEachIndexed { index, arg -> assertEquals(arg, type.getMethod("component${index + 1}").returnType) }
    val rich = weather.copy(payload = forecast)
    val copy = type.getMethod("copy\$default", type, *args, int, Any::class.java)
    assertEquals(rich, copy.invoke(null, rich, null, null, null, null, null, 0L, null, null, 255, null))
  }
}
