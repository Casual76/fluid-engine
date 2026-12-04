package dev.antigravity.fluidengine.viewer.scene

import android.os.ParcelFileDescriptor
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.102 (E-77) · La sicurezza dei file accanto di un OBJ, con la sorgente che c'era già (`FluidSceneSource`), così la
 * prova cade sulla base per quello che fa e non perché manca un'API: un `mtllib` o una texture che escono dalla cartella
 * (`../`, assoluti, uno schema) non si chiedono a nessuno, e un file accanto che chi lo dà non riesce a leggere non ferma
 * il modello. Sulla base un percorso che saliva fermava tutto l'OBJ («fuori dalla cartella»), e un errore della sorgente
 * pure.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class F8p102SidecarSafetyTest {

  @Test
  fun `un percorso che esce dalla cartella non si chiede e il modello si apre`() = runBlocking {
    val obj = """
      mtllib ../../segreto.mtl
      mtllib /etc/hosts
      mtllib content://altra.app/doc/1
      mtllib sotto/../a.mtl
      mtllib buono.mtl
      v 0 0 0
      v 1 0 0
      v 0 1 0
      usemtl rosso
      f 1 2 3
    """.trimIndent()
    val asked = mutableListOf<String>()
    val model = openFluidSceneModel(source("salita.obj", obj.toByteArray()) { path ->
      asked += path
      // Il materiale buono vuole una texture fuori dalla cartella: nemmeno quella si chiede.
      if (path == "buono.mtl") "newmtl rosso\nKd 1 0 0\nmap_Kd ../fuori.png".byteInputStream() else null
    })
    assertEquals(listOf("buono.mtl"), asked)
    assertTrue("il rosso del materiale buono: ${colors(model)}", listOf(1.0, 0.0, 0.0, 1.0) in colors(model))
    assertEquals(0, model.stats.textures)
  }

  @Test
  fun `un file accanto che non si legge non ferma il modello`() = runBlocking {
    val input = checkNotNull(resource("piramide.obj")).readBytes()
    val model = openFluidSceneModel(source("piramide.obj", input) { path ->
      if (path.endsWith(".png")) throw IOException("il NAS non risponde") else resource(path)
    })
    assertTrue("il rame dell'MTL: ${colors(model)}", listOf(0.8, 0.34, 0.14, 1.0) in colors(model))
    assertEquals(0, model.stats.textures)
  }

  private fun source(name: String, input: ByteArray, sidecar: (String) -> InputStream?) = object : FluidSceneSource {
    override val name = name
    override suspend fun open(): InputStream = input.inputStream()
    override suspend fun openRelative(path: String): InputStream? = sidecar(path)
    override suspend fun seekable(): ParcelFileDescriptor = error("Non serve un descrittore")
  }

  /** I colori di base dei materiali del GLB che il modello dà a Filament. */
  private fun colors(model: FluidSceneModel): List<List<Double>> {
    val bytes = FluidSceneModel::class.java.getDeclaredField("bytes").apply { isAccessible = true }.get(model) as ByteArray
    val length = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
    val json = JSONObject(String(bytes, 20, length, Charsets.UTF_8).trimEnd(' ', '\u0000'))
    val materials = json.optJSONArray("materials") ?: return emptyList()
    return (0 until materials.length()).map { index ->
      val factor = materials.getJSONObject(index).getJSONObject("pbrMetallicRoughness").getJSONArray("baseColorFactor")
      (0 until factor.length()).map { Math.round(factor.getDouble(it) * 100) / 100.0 }
    }
  }

  private fun resource(name: String): InputStream? = javaClass.getResourceAsStream("/corpus/$name")
}
