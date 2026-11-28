package dev.antigravity.fluidengine.ui.fluid.share

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.lang.reflect.InvocationTargetException
import java.nio.ByteBuffer
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FluidCopyLocationR4Test {
  @get:Rule val folder = TemporaryFolder()
  private val resolver get() = RuntimeEnvironment.getApplication().contentResolver

  @Test
  @Config(sdk = [34, 35])
  fun theCopyVerifierAcceptsARealJpegPairWithUltraHdrMetadata() {
    val hdr = ultraHdr("ultra-hdr.jpg")
    ExifInterface(hdr.file.path).apply {
      setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
      saveAttributes()
    }
    val offset = assertJpegPair(hdr)
    verifyCopy(hdr.file)
    assertEquals(offset, assertJpegPair(hdr))
    val bytes = hdr.file.readBytes()
    val tiff = bytes.toString(Charsets.ISO_8859_1).indexOf("MPF\u0000") + 4
    assertTrue("indice MPF assente", tiff >= 4)
    assertEquals(offset, ByteBuffer.wrap(bytes).getInt(tiff + MpfEntriesAt + 4))
    assertFalse(FluidCopyTools.hasLocation(hdr.file))
    assertEquals(ExifInterface.ORIENTATION_ROTATE_90,
      ExifInterface(hdr.file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
  }

  @Test fun theCopyVerifierRejectsLocationEvenInAnHdrPacket() {
    val hdr = ultraHdr("ultra-hdr-con-gps.jpg", withLocation = true)
    assertJpegPair(hdr)
    val tagged = hdr.file.readText(Charsets.ISO_8859_1)
    for (value in listOf(Regex("""(?<![\d.])43\.781953(?![\d.])"""), Regex("""(?<![\d.])11\.259817(?![\d.])"""))) {
      assertTrue("coordinata assente dalla fixture: $value", value.containsMatchIn(tagged))
    }
    val error = runCatching { verifyCopy(hdr.file) }.exceptionOrNull()
    assertTrue("la verifica deve rifiutare il JPEG con coordinate: $error", error is java.io.IOException)
  }

  // Stesso punto di pubblicazione su entrambe le versioni. Robolectric non espone il gain map nativo.
  private fun verifyCopy(file: File) {
    val verify = FluidCopyTools::class.java.getDeclaredMethod("verifyPrivateJpeg", File::class.java)
    verify.isAccessible = true
    try {
      verify.invoke(FluidCopyTools, file)
    } catch (e: InvocationTargetException) {
      throw e.targetException
    }
  }

  private data class HdrFixture(val file: File, val gainmap: ByteArray)

  private fun ultraHdr(name: String, withLocation: Boolean = false): HdrFixture {
    val iso = Build.VERSION.SDK_INT >= 35
    val exif = if (withLocation) {
      "xmlns:place=\"http://ns.adobe.com/exif/1.0/\" place:GPSLatitude=\"43.781953\" place:GPSLongitude=\"11.259817\""
    } else ""
    val gainMetadata = xmp("""
      <rdf:Description rdf:about="" hdrgm:Version="1.0" hdrgm:GainMapMax="1.584963" hdrgm:HDRCapacityMax="1.584963"
          hdrgm:BaseRenditionIsHDR="False" $exif></rdf:Description>
    """)
    val gainImage = jpeg(8, 6)
    val gainIso = if (iso) isoGainmap(ByteBuffer.allocate(61).apply {
      putInt(0).put(0x40)
      for (numerator in listOf(0, 1_584_963, 0, 1_584_963, 1_000_000, 0, 0)) {
        putInt(numerator).putInt(1_000_000)
      }
    }.array()) else byteArrayOf()
    val gainmap = gainImage.copyOfRange(0, 2) + gainMetadata + gainIso + gainImage.copyOfRange(2, gainImage.size)
    val directory = xmp("""
      <rdf:Description xmlns:Container="http://ns.google.com/photos/1.0/container/"
          xmlns:Item="http://ns.google.com/photos/1.0/container/item/" hdrgm:Version="1.0">
        <Container:Directory><rdf:Seq>
          <rdf:li rdf:parseType="Resource"><Container:Item Item:Semantic="Primary" Item:Mime="image/jpeg"/></rdf:li>
          <rdf:li rdf:parseType="Resource"><Container:Item Item:Semantic="GainMap" Item:Mime="image/jpeg"
              Item:Length="${gainmap.size}"/></rdf:li>
        </rdf:Seq></Container:Directory>
      </rdf:Description>
    """)
    val base = jpeg(32, 24)
    val primaryMetadata = directory + if (iso) isoGainmap(ByteArray(4)) else byteArrayOf()
    val mpfStart = 2 + primaryMetadata.size
    val primarySize = base.size + primaryMetadata.size + 90
    val mpf = segment(0xE2, "MPF\u0000".toByteArray(Charsets.US_ASCII) + ByteBuffer.allocate(82).apply {
      putShort(0x4D4D).putShort(42).putInt(8)
      putShort(3)
      putShort(0xB000.toShort()).putShort(7).putInt(4).putInt(0x30313030)
      putShort(0xB001.toShort()).putShort(4).putInt(1).putInt(2)
      putShort(0xB002.toShort()).putShort(7).putInt(32).putInt(MpfEntriesAt)
      putInt(0)
      putInt(0x00030000).putInt(primarySize).putInt(0).putInt(0)
      putInt(0).putInt(gainmap.size).putInt(primarySize - (mpfStart + 8)).putInt(0)
    }.array())
    assertEquals(90, mpf.size)
    val file = folder.newFile(name)
    file.writeBytes(base.copyOfRange(0, 2) + primaryMetadata + mpf + base.copyOfRange(2, base.size) + gainmap)
    return HdrFixture(file, gainmap)
  }

  private fun jpeg(width: Int, height: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(0xFF405678.toInt())
    val out = ByteArrayOutputStream()
    assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out))
    bitmap.recycle()
    return out.toByteArray()
  }

  private fun isoGainmap(parameters: ByteArray) =
    segment(0xE2, "urn:iso:std:iso:ts:21496:-1\u0000".toByteArray(Charsets.US_ASCII) + parameters)

  private fun xmp(description: String) = segment(0xE1, (
    "http://ns.adobe.com/xap/1.0/\u0000" +
      """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
         xmlns:hdrgm="http://ns.adobe.com/hdr-gain-map/1.0/">${description.trimIndent()}</rdf:RDF></x:xmpmeta>"""
    ).toByteArray(Charsets.UTF_8))

  private fun segment(marker: Int, bytes: ByteArray): ByteArray {
    val out = ByteArrayOutputStream(bytes.size + 4)
    DataOutputStream(out).apply {
      writeShort(0xFF00 or marker)
      writeShort(bytes.size + 2)
      write(bytes)
    }
    return out.toByteArray()
  }

  private fun assertJpegPair(hdr: HdrFixture): Int {
    val bytes = hdr.file.readBytes()
    val offset = bytes.size - hdr.gainmap.size
    assertArrayEquals("il JPEG del gain map deve restare identico", hdr.gainmap, bytes.copyOfRange(offset, bytes.size))
    val pixels = BitmapFactory.decodeByteArray(bytes, 0, offset)!!
    assertEquals(32, pixels.width)
    assertEquals(24, pixels.height)
    pixels.recycle()
    val gain = BitmapFactory.decodeByteArray(bytes, offset, hdr.gainmap.size)!!
    assertEquals(8, gain.width)
    assertEquals(6, gain.height)
    gain.recycle()
    return offset
  }

  private companion object {
    const val MpfEntriesAt = 50
  }



  @Test fun theCopyWithoutLocationRemovesExifAndSeparateXmp() {
    val original = folder.newFile("originale.jpg")
    val image = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888)
    original.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
    image.recycle()
    ExifInterface(original.path).apply {
      setAttribute(ExifInterface.TAG_GPS_LATITUDE, "43/1,46/1,1200/100")
      setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
      setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "11/1,15/1,600/100")
      setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
      setAttribute(ExifInterface.TAG_MAKE, "Pampa")
      setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
      saveAttributes()
    }
    val jpeg = original.readBytes()
    val xmp = ("http://ns.adobe.com/xap/1.0/\u0000" +
      """<rdf:Description xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
        xmlns:exif="http://ns.adobe.com/exif/1.0/" exif:GPSLatitude="43.781953" exif:GPSLongitude="11.259817"/>
      """.trimIndent()).toByteArray(Charsets.UTF_8)
    DataOutputStream(original.outputStream()).use { out ->
      out.write(jpeg, 0, 2)
      out.writeShort(0xFFE1)
      out.writeShort(xmp.size + 2)
      out.write(xmp)
      out.write(jpeg, 2, jpeg.size - 2)
    }
    val source = Uri.fromFile(original)
    val before = original.readBytes()
    val coordinates = listOf(Regex("""(?<![\d.])43\.781953(?![\d.])"""), Regex("""(?<![\d.])11\.259817(?![\d.])"""))
    assertTrue(FluidCopyTools.hasLocation(original))
    val standard = folder.newFile("standard.jpg")
    FluidCopyTools.copy(resolver, source, standard)
    assertArrayEquals(before, standard.readBytes())
    for (value in coordinates) assertTrue(value.containsMatchIn(standard.readText(Charsets.ISO_8859_1)))

    val redacted = folder.newFile("senza-posizione.jpg")
    val abandoned = folder.newFile(".fluid-photo-123.tmp")
    assertTrue(abandoned.setLastModified(System.currentTimeMillis() - 48 * 60 * 60 * 1_000L))
    val recent = folder.newFile(".fluid-photo-124.tmp")
    FluidCopyTools.copyWithoutLocation(resolver, source, redacted)
    assertFalse("temporaneo del giorno prima ancora presente", abandoned.exists())
    assertTrue("temporaneo recente rimosso", recent.isFile)
    for (value in coordinates) assertFalse("coordinata XMP ancora presente: $value", value.containsMatchIn(redacted.readText(Charsets.ISO_8859_1)))
    assertFalse(FluidCopyTools.hasLocation(redacted))
    val exif = ExifInterface(redacted.path)
    assertFalse(exif.getLatLong(FloatArray(2)))
    assertEquals("Pampa", exif.getAttribute(ExifInterface.TAG_MAKE))
    assertEquals(ExifInterface.ORIENTATION_ROTATE_90, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
    val pixels = redacted.inputStream().use { BitmapFactory.decodeStream(it) }!!
    assertEquals(32, pixels.width)
    assertEquals(24, pixels.height)
    pixels.recycle()
    assertArrayEquals(before, original.readBytes())
  }
}
