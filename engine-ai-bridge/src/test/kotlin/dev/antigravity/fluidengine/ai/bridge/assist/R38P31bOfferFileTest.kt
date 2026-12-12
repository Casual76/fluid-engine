package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class R38P31bOfferFileTest {
  @Test fun offertaNuovaAccantoAlleDueFirmeDellaPipe() {
    val api = AiAssistAttachments::class.java
    assertEquals(setOf(5, 7), api.methods.filter { it.name == "offer" }.map { it.parameterCount }.toSet())
    assertNotNull(api.getMethod("offerFile", Context::class.java, File::class.java, String::class.java, String::class.java))
  }

  @Test fun saltoAlMoovRiavvioRinnovoECambioAPesoUguale() {
    val root = java.nio.file.Files.createTempDirectory("p31b").toFile()
    try {
      val source = File(root, "sintetico.m4a")
      val audio = javaClass.getResourceAsStream("/assist/silenzio.m4a")!!.use { it.readBytes() }
      source.writeBytes(audio)
      val grants = mutableSetOf<String>()
      var uid = 71
      fun process() = AiAssistFileOffers(root, "notes.ai.attach", { uid },
        { pkg, uri -> assertEquals("pampai", pkg); grants.add(uri) }, { _, uri -> grants.remove(uri) })
      val id = AiAssistDictation.newOpId()
      val first = process().offer(source, id, "pampai")
      assertFalse(first.toString().contains(id) || first.uri.contains(source.name))
      fun read() = process().open(first.uri, 71).use { fd ->
        FileInputStream(fd.fileDescriptor).use {
          val index = audio.toString(Charsets.ISO_8859_1).indexOf("moov")
          assertTrue(index > audio.toString(Charsets.ISO_8859_1).indexOf("mdat"))
          it.channel.position(index.toLong())
          assertEquals('m'.code, it.read())
          it.channel.position(0)
          assertArrayEquals(audio, it.readBytes())
        }
      }
      read()
      read()
      assertThrows(SecurityException::class.java) { process().open(first.uri, 72) }
      uid = 72
      assertThrows(SecurityException::class.java) { process().open(first.uri, 71) }
      uid = 71
      grants.clear()
      assertEquals(first.uri, process().offer(source, id, "pampai").uri)
      assertEquals(setOf(first.uri), grants)
      read()
      source.writeBytes(audio.apply { this[lastIndex]++ })
      assertEquals("audio_changed", assertThrows(FileNotFoundException::class.java) { process().open(first.uri, 71) }.message)
      assertEquals("audio_changed", assertThrows(AiAssistAttachmentRefused::class.java) { process().offer(source, id, "pampai") }.error.code)
      first.close()
      assertTrue(grants.isEmpty())
      assertThrows(FileNotFoundException::class.java) { process().open(first.uri, 71) }
    } finally { root.deleteRecursively() }
  }

  @Test fun ilProviderRiapreDopoLaRicreazioneESoloAlLettore() {
    val context = RuntimeEnvironment.getApplication()
    val pkg = AiAssistClientConfig.PampaiPackage
    val pm = shadowOf(context.packageManager)
    pm.installPackage(PackageInfo().apply {
      packageName = pkg
      applicationInfo = ApplicationInfo().apply { packageName = pkg; uid = 10_771 }
    })
    pm.setPackagesForUid(10_771, pkg)
    val source = File(context.filesDir, "prova.m4a")
    source.writeBytes(javaClass.getResourceAsStream("/assist/silenzio.m4a")!!.use { it.readBytes() })
    val authority = AiAssistAttachments.authority(context)
    val key = AiAssistDictation.newOpId()
    val offer = AiAssistFileOffers.of(context).offer(source, key, pkg)
    try {
      val uri = Uri.parse(offer.uri)
      repeat(2) {
        val provider = Robolectric.buildContentProvider(AiAssistAttachmentProvider::class.java).create(authority).get()
        ShadowBinder.setCallingUid(10_771)
        assertThrows(SecurityException::class.java) { provider.openFile(uri, "rw") }
        provider.openFile(uri, "r").use { fd ->
          FileInputStream(fd.fileDescriptor).use { stream ->
            stream.channel.position(104)
            assertEquals("moov", ByteArray(4).also { stream.read(it) }.toString(Charsets.US_ASCII))
          }
        }
        ShadowBinder.setCallingUid(10_772)
        assertThrows(SecurityException::class.java) { provider.openFile(uri, "r") }
      }
    } finally { ShadowBinder.reset(); offer.close(); source.delete() }
  }

  @Test fun ilRifiutoTardivoNonRitiraUnOffertaRiutilizzataDaUnAltroFilo() {
    val root = java.nio.file.Files.createTempDirectory("p7-offer").toFile()
    val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
    val reused = java.util.concurrent.CountDownLatch(1)
    val finish = java.util.concurrent.CountDownLatch(1)
    try {
      val file = File(root, "s.m4a").apply { writeBytes(ByteArray(256) { it.toByte() }) }
      val key = AiAssistDictation.newOpId()
      fun process(grant: () -> Unit = {}) = AiAssistFileOffers(root, "notes.ai.attach", { 71 }, { _, _ -> grant() }, { _, _ -> })
      val original = process().offer(file, key, "pampai")
      val second = pool.submit<AiAssistAudioOffer> {
        process {
          reused.countDown()
          check(finish.await(10, java.util.concurrent.TimeUnit.SECONDS))
        }.offer(file, key, "pampai")
      }
      assertTrue(reused.await(10, java.util.concurrent.TimeUnit.SECONDS))
      val late = pool.submit { original.onRefused() }
      finish.countDown()
      val active = second.get(10, java.util.concurrent.TimeUnit.SECONDS)
      late.get(10, java.util.concurrent.TimeUnit.SECONDS)
      assertEquals(original.uri, active.uri)
      process().open(active.uri, 71).close()
      active.close()
      assertThrows(FileNotFoundException::class.java) { process().open(active.uri, 71) }
    } finally {
      finish.countDown()
      pool.shutdownNow()
      root.deleteRecursively()
    }
  }
}
