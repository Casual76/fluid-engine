package dev.antigravity.fluidengine.viewer

import android.content.Context
import android.net.Uri
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Modifier

/**
 * R38 · E-131 di Pampa Archive: la richiesta che una famiglia riceve ([FluidViewerRequest.file]) porta il file del
 * documento come lo conosce l'app: lo stesso [FluidViewerFile] aperto con `FluidViewerFile.open`, o quello che il registro
 * fa da una sorgente. Una miniatura non ha documento: `null`. I campi della R37 restano.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E131ViewerRequestFileTest {
  private val context: Context = RuntimeEnvironment.getApplication()
  private val seen = mutableListOf<FluidViewerRequest>()
  private lateinit var dir: File
  private val family = object : FluidViewerFamily {
    override val id = "r38e131-prova"
    override val types = listOf(FluidViewerFamilyType("r38e131", "Prova E-131", setOf("r38e131")))

    override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
      seen += request
      return FluidViewerOpened(FluidViewerContent.Custom {})
    }

    override suspend fun thumbnail(request: FluidViewerRequest, sizePx: Int): androidx.compose.ui.graphics.ImageBitmap? {
      seen += request
      return null
    }
  }

  @Before fun setUp() {
    dir = File(context.cacheDir, "r38e131-${System.nanoTime()}").apply { mkdirs() }
    FluidViewerRegistry.install(family)
  }

  @After fun tearDown() {
    FluidViewerRegistry.uninstall(family.id)
    dir.deleteRecursively()
  }

  private fun file(name: String): File = File(dir, name).apply { writeText("contenuto di $name") }

  @Test fun `due file aperti dall'app, ogni richiesta porta il suo`() = runBlocking {
    val one = file("uno.r38e131")
    val two = file("due.r38e131")
    val first = FluidViewerFile(Uri.fromFile(one), one.name, revision = "a")
    val second = FluidViewerFile(Uri.fromFile(two), two.name, revision = "b")
    val a = first.open(context)
    val b = second.open(context)
    assertEquals(2, seen.size)
    assertSame(first, seen[0].file)
    assertSame(second, seen[1].file)
    a.close()
    b.close()
  }

  @Test fun `aperto dal registro con una sorgente, il file e' quello della sorgente`() = runBlocking {
    val one = file("sorgente.r38e131")
    val document = FluidViewerRegistry.open(context, FluidViewerSource.of(one))
    val request = seen.single()
    assertEquals(Uri.fromFile(one), request.file?.uri)
    assertEquals(one.name, request.file?.name)
    assertSame(document.file, request.file)
    document.close()
  }

  @Test fun `una miniatura non ha documento`() = runBlocking {
    val one = file("miniatura.r38e131")
    FluidViewerRegistry.thumbnail(context, FluidViewerSource.of(one), 64)
    assertTrue("la famiglia ha ricevuto la richiesta della miniatura", seen.isNotEmpty())
    assertNull(seen.last().file)
  }

  @Test fun `i campi della R37 restano e file arriva in coda`() {
    val type = FluidViewerRequest::class.java
    for (name in listOf("getContext", "getSource", "getType", "getOptions", "getOpenWith", "getShare", "getMedia", "getFile")) {
      val method = type.getMethod(name)
      assertTrue("$name è pubblico", Modifier.isPublic(method.modifiers))
    }
    assertEquals(FluidViewerFile::class.java, type.getMethod("getFile").returnType)
  }
}
