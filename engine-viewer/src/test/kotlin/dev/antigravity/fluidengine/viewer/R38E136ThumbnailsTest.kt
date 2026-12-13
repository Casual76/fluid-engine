package dev.antigravity.fluidengine.viewer

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · E-136 (revisione B3 e M5) · **Le miniature seguono le famiglie del visore.** Le tessere della griglia
 * (`rememberFluidFileThumbnail`, `FluidFileThumbnails.load` e `prefetch`, lo sfoglia-file) passavano da tutte le famiglie e
 * dalla scelta dai soli byte anche quando il visore della cartella sicura li escludeva: `vacanze.jpg` che è uno ZIP finiva
 * alla famiglia degli archivi, che leggeva il file per farne la miniatura. Qui una famiglia finta conta le chiamate a
 * `thumbnail()`: con le opzioni del visore non ne riceve nessuna, di serie sì (come prima).
 *
 * Dati sintetici. Rossa sul commit `8cc5cf1e` per compilazione (`options` delle tessere e di `prefetch` non c'erano).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E136ThumbnailsTest {
  @get:Rule val compose = createComposeRule()

  private val context get() = ApplicationProvider.getApplicationContext<Context>()

  private class Archives : FluidViewerFamily {
    val thumbnails = AtomicInteger()
    override val id = "r38-archivi"
    override val types = listOf(FluidViewerFamilyType("zip", "ZIP", setOf("zip"), setOf("application/zip"),
      FluidViewerSignature.bytes(0x50, 0x4B, 0x03, 0x04)))
    override suspend fun open(request: FluidViewerRequest) = FluidViewerOpened(FluidViewerContent.Custom {})
    override suspend fun thumbnail(request: FluidViewerRequest, sizePx: Int): ImageBitmap? {
      thumbnails.incrementAndGet()
      return null
    }
  }

  private val family = Archives()

  @Before fun install() {
    FluidViewerRegistry.install(family)
    FluidFileThumbnails.clear()
  }

  @After fun uninstall() {
    FluidViewerRegistry.uninstall(family.id)
    FluidFileThumbnails.clear()
  }

  /** `vacanze.jpg` che dentro è uno ZIP: un nome nuovo a ogni prova, per non trovare la cache. */
  private fun disguised(): FluidViewerFile {
    val file = File(context.cacheDir, "vacanze-${System.nanoTime()}.jpg")
    ZipOutputStream(file.outputStream()).use { z ->
      z.putNextEntry(ZipEntry("dentro.txt")); z.write("contenuto sintetico".toByteArray()); z.closeEntry()
    }
    return FluidViewerFile(Uri.fromFile(file), file.name, "image/jpeg", file.length(), file.lastModified())
  }

  private val sealed = FluidViewerOptions(families = setOf("pdf"), familiesFromBytes = false)

  @Test fun `di serie la tessera passa dalla famiglia scelta dai byte, come prima`() = runBlocking {
    runCatching { FluidFileThumbnails.load(context, disguised(), 96) }
    assertEquals(1, family.thumbnails.get())
  }

  @Test fun `load e prefetch con le opzioni del visore non chiamano la famiglia esclusa`() = runBlocking {
    runCatching { FluidFileThumbnails.load(context, disguised(), 96, options = sealed) }
    FluidFileThumbnails.prefetch(context, disguised(), 96, options = sealed)
    runCatching { FluidFileThumbnails.load(context, disguised(), 96, options = FluidViewerOptions(familiesFromBytes = false)) }
    assertEquals("né la famiglia fuori dall'elenco né la scelta dai soli byte", 0, family.thumbnails.get())
  }

  @Test fun `la tessera di Compose con le opzioni non chiama la famiglia esclusa`() {
    val file = disguised()
    compose.setContent { rememberFluidFileThumbnail(file, 96, options = sealed) }
    compose.waitForIdle()
    Thread.sleep(300)
    compose.waitForIdle()
    assertEquals(0, family.thumbnails.get())
  }

  @Test fun `la chiave della cache separa le tessere fatte con opzioni diverse`() = runBlocking {
    val file = disguised()
    FluidFileThumbnails.load(context, file, 96)
    run {
      val reader = dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageRead()
      try {
        assertEquals("di serie la tessera è in cache", true,
          FluidFileThumbnails.cachedForReader(file, 96, FluidThumbnailLook.Light, reader) != null)
        assertEquals("con le opzioni del visore è un'altra tessera", null,
          FluidFileThumbnails.cachedForReader(file, 96, FluidThumbnailLook.Light, reader, sealed))
      } finally {
        reader.close()
      }
    }
  }
}
