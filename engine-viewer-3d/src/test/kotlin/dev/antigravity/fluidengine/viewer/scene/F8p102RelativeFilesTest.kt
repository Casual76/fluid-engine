package dev.antigravity.fluidengine.viewer.scene

import android.net.Uri
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import dev.antigravity.fluidengine.viewer.open
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * F8.102 · La richiesta E-77 di Pampa Archive, il seguito di E-68: da Sfoglia un `cubo.obj` si apriva grigio, perché il
 * visore non sapeva leggere il `cubo.mtl` accanto. Ora l'app dà i file accanto con `FluidViewerOptions.relative` (o una
 * sorgente con `relative`), e la famiglia 3D li usa per il `mtllib` e per le texture. Il corpo di prova è
 * `piramide.obj`: `mtllib materiali.mtl`, un materiale «rame» col colore e uno «tessuto» con la texture `tessuto.png`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class F8p102RelativeFilesTest {

  private val files = ArrayList<File>()

  @After fun clean() = files.forEach { it.delete() }

  @Test
  fun `l'MTL dato dall'aggancio colora il modello e porta la texture`() = runBlocking {
    val asked = mutableListOf<String>()
    val model = openFluidSceneModel(FluidViewerSource.of(copy("piramide.obj"), "piramide.obj", relative = { path ->
      asked += path
      resource(path)
    }))
    assertEquals(listOf("materiali.mtl", "tessuto.png"), asked)
    assertTrue("il rame dell'MTL: ${colors(model)}", Rame in colors(model))
    assertEquals(1, model.stats.textures)
  }

  @Test
  fun `con null l'OBJ resta grigio e senza texture`() = runBlocking {
    val asked = mutableListOf<String>()
    val model = openFluidSceneModel(FluidViewerSource.of(copy("piramide.obj"), "piramide.obj", relative = { path ->
      asked += path
      null
    }))
    assertEquals(listOf("materiali.mtl"), asked)
    assertTrue("tutto grigio: ${colors(model)}", colors(model).all { it == Grigio })
    assertEquals(0, model.stats.textures)
    assertEquals(6L, model.stats.triangles)
  }

  @Test
  fun `il visore passa l'aggancio delle opzioni con il file aperto`() = runBlocking {
    val file = FluidViewerFile(Uri.fromFile(copy("piramide.obj")), "piramide.obj", sizeBytes = null)
    val asked = mutableListOf<Pair<FluidViewerFile, String>>()
    val document = file.open(RuntimeEnvironment.getApplication(), FluidViewerOptions(relative = { opened, path ->
      asked += opened to path
      resource(path)
    }))
    document.use {
      assertNull(it.failure)
      assertEquals("3d", it.type.family)
      assertEquals(listOf(file to "materiali.mtl", file to "tessuto.png"), asked)
      val textures = it.details.single { detail -> detail.label == FluidSceneStrings.current.textures }.value
      assertEquals("1", textures)
    }
  }

  /** I colori di base dei materiali del GLB che il modello dà a Filament. */
  private fun colors(model: FluidSceneModel): List<List<Double>> {
    val bytes = FluidSceneModel::class.java.getDeclaredField("bytes").apply { isAccessible = true }.get(model) as ByteArray
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val length = buffer.getInt(12)
    val json = JSONObject(String(bytes, 20, length, Charsets.UTF_8).trimEnd(' ', '\u0000'))
    val materials = json.optJSONArray("materials") ?: return emptyList()
    return (0 until materials.length()).map { index ->
      val factor = materials.getJSONObject(index).getJSONObject("pbrMetallicRoughness").getJSONArray("baseColorFactor")
      (0 until factor.length()).map { Math.round(factor.getDouble(it) * 100) / 100.0 }
    }
  }

  private fun resource(name: String): InputStream? = javaClass.getResourceAsStream("/corpus/$name")

  private fun copy(name: String): File =
    File.createTempFile("f8p102", "-$name").also { files += it; it.writeBytes(checkNotNull(resource(name)).readBytes()) }

  private fun write(name: String, text: String): File =
    File.createTempFile("f8p102", "-$name").also { files += it; it.writeText(text) }

  private companion object {
    val Rame = listOf(0.8, 0.34, 0.14, 1.0)
    val Grigio = listOf(0.7, 0.73, 0.76, 1.0)
  }
}
