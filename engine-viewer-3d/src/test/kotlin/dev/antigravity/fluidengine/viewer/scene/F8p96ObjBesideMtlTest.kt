package dev.antigravity.fluidengine.viewer.scene

import android.os.ParcelFileDescriptor
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import dev.antigravity.fluidengine.viewer.FluidViewerType
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.96 · La richiesta E-68 di Pampa Archive (D15 del 3/12): `cubo.obj` con `mtllib cubo.mtl` accanto, aperto da Sfoglia,
 * mostrava la scheda generica, mentre STL, GLB e glTF si vedevano. Il tipo era giusto (l'estensione registrata vince su
 * un MIME che nessuna famiglia reclama); cadeva l'apertura: da un `content://` il modulo non sa leggere il file accanto,
 * e un MTL che manca fermava il modello («Manca il materiale OBJ»), così il visore passava allo sconosciuto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class F8p96ObjBesideMtlTest {

  @Test
  fun `un OBJ col suo MTL si apre anche da una sorgente che non sa dare il file accanto`() = runBlocking {
    // Come un `content://` di Sfoglia: la sorgente dà solo l'OBJ, non `materiali.mtl` che lui nomina.
    val model = openFluidSceneModel(onlyTheFile("piramide.obj"))
    assertEquals(6L, model.stats.triangles)
    assertEquals(0, model.stats.textures)
  }

  @Test
  fun `una texture che manca lascia il colore del materiale`() = runBlocking {
    // L'MTL c'è, la texture che nomina no.
    val model = openFluidSceneModel(withSidecars("piramide.obj") { path -> if (path.endsWith(".png")) null else resource(path) })
    assertEquals(6L, model.stats.triangles)
    assertEquals(2, model.stats.materials)
    assertEquals(0, model.stats.textures)
  }

  @Test
  fun `l'estensione obj vince su un MIME che nessuna famiglia reclama`() {
    // `MimeTypeMap` di Android può dare per `obj` un MIME che non è `model/obj` (`application/x-tgif`), o nessuno.
    for (mime in listOf(null, "model/obj", "application/x-tgif", "application/octet-stream", "text/plain")) {
      val type = FluidViewerType.of(mime, "cubo.obj")
      assertEquals("famiglia per $mime", "3d", type.family)
      assertEquals("tipo per $mime", "obj", type.familyType)
    }
  }

  private fun onlyTheFile(name: String) = object : FluidViewerSource {
    override val name = name
    override suspend fun open(): InputStream = checkNotNull(resource(name))
    override suspend fun seekable(): ParcelFileDescriptor = error("Non serve un descrittore")
  }

  private fun withSidecars(name: String, sidecar: (String) -> InputStream?) = object : FluidSceneSource {
    override val name = name
    override suspend fun open(): InputStream = checkNotNull(resource(name))
    override suspend fun openRelative(path: String): InputStream? = sidecar(path)
    override suspend fun seekable(): ParcelFileDescriptor = error("Non serve un descrittore")
  }

  private fun resource(name: String): InputStream? = javaClass.getResourceAsStream("/corpus/$name")
}
