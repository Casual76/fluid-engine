package dev.antigravity.fluidengine.ui.fluid.share

import android.media.ExifInterface
import android.util.Xml
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/** Verifica il JPEG appena scritto da Android, inclusi i metadati della seconda immagine Ultra HDR. */
internal object FluidPrivateJpeg {
  private const val Exif = "Exif\u0000\u0000"
  private const val Xmp = "http://ns.adobe.com/xap/1.0/\u0000"
  private const val Mpf = "MPF\u0000"
  private const val IsoGainmap = "urn:iso:std:iso:ts:21496:-1\u0000"

  fun verify(file: File): Boolean {
    val exif = ExifInterface(file.path)
    val gainmapStart = RandomAccessFile(file, "rw").use { input ->
      val primary = checkHeader(input)
      checkMarker(input, input.length() - 2, 0xFFD9)
      val hdr = primary.hasGainmapMetadata || primary.index != null
      checkExif(exif, hdr)
      if (!hdr) return false
      val index = primary.index ?: invalid("indice MPF assente")
      if (!primary.hasGainmapMetadata || index.gainmapStart <= primary.scanStart ||
        index.gainmapStart + index.gainmapSize != input.length()
      ) invalid("offset del gain map non validi")
      checkMarker(input, index.gainmapStart - 2, 0xFFD9)
      input.seek(index.gainmapStart)
      val gainmap = checkHeader(input, secondary = true)
      if (!gainmap.hasGainmapMetadata) invalid("metadati del gain map assenti")
      // Riscrivere l'EXIF sposta l'MPF e il gain map insieme. Il puntatore relativo resta valido, la misura no.
      if (index.primarySize != index.gainmapStart) {
        if (index.gainmapStart > 0xFFFFFFFFL) invalid("immagine primaria troppo grande")
        input.seek(index.primarySizeAt)
        val size = index.gainmapStart.toInt()
        input.writeInt(if (index.order == ByteOrder.LITTLE_ENDIAN) Integer.reverseBytes(size) else size)
      }
      index.gainmapStart
    }
    file.inputStream().use { input ->
      if (input.skip(gainmapStart) != gainmapStart) invalid("gain map troncato")
      checkExif(ExifInterface(input), hdr = true)
    }
    return true
  }

  private fun checkExif(exif: ExifInterface, hdr: Boolean) {
    if (FluidCopyTools.LocationTags.any { exif.getAttribute(it) != null }) invalid("dati GPS nell'EXIF")
    exif.getAttribute(ExifInterface.TAG_XMP)?.let {
      if (!hdr) invalid("XMP inatteso")
      checkHdrXmp(it)
    }
  }

  private data class Header(val scanStart: Long, val hasGainmapMetadata: Boolean, val index: MpfIndex?)

  private fun checkHeader(input: RandomAccessFile, secondary: Boolean = false): Header {
    if (input.readUnsignedShort() != 0xFFD8) invalid("intestazione JPEG non valida")
    var index: MpfIndex? = null
    var hasGainmapMetadata = false
    while (true) {
      if (input.readUnsignedByte() != 0xFF) invalid("segmento JPEG non valido")
      var marker = input.readUnsignedByte()
      while (marker == 0xFF) marker = input.readUnsignedByte()
      // Il codificatore scrive una scansione per immagine, dopo tutti i metadati.
      if (marker == 0xDA) return Header(input.filePointer, hasGainmapMetadata, index)
      val size = input.readUnsignedShort() - 2
      val start = input.filePointer
      if (size < 0 || start + size > input.length()) invalid("segmento JPEG troncato")
      if (marker !in 0xE0..0xEF && marker != 0xFE) {
        input.seek(start + size)
        continue
      }
      val data = ByteArray(size).also(input::readFully)
      when {
        marker == 0xE0 && data.hasPrefix("JFIF\u0000") -> Unit
        marker == 0xE1 && data.hasPrefix(Exif) -> Unit
        marker == 0xE2 && data.hasPrefix("ICC_PROFILE\u0000") -> Unit
        marker == 0xEE && data.hasPrefix("Adobe") -> Unit
        marker == 0xE1 && data.hasPrefix(Xmp) -> {
          checkHdrXmp(String(data, Xmp.length, size - Xmp.length, Charsets.UTF_8))
          hasGainmapMetadata = true
        }
        marker == 0xE2 && data.hasPrefix(IsoGainmap) -> {
          checkIsoGainmap(data, secondary)
          hasGainmapMetadata = true
        }
        marker == 0xE2 && data.hasPrefix(Mpf) -> {
          if (secondary) {
            if (size !in 12..128) invalid("attributi MPF inattesi")
          } else {
            if (index != null) invalid("indici MPF duplicati")
            index = readMpfIndex(data, start + Mpf.length)
          }
        }
        else -> invalid("metadati JPEG imprevisti")
      }
    }
  }

  private data class MpfIndex(
    val order: ByteOrder, val primarySizeAt: Long, val primarySize: Long, val gainmapStart: Long, val gainmapSize: Long,
  )

  private fun readMpfIndex(data: ByteArray, tiffStart: Long): MpfIndex {
    val tiff = ByteBuffer.wrap(data, Mpf.length, data.size - Mpf.length).slice()
    if (tiff.remaining() < 14) invalid("indice MPF troncato")
    val order = when (tiff.short.toInt()) {
      0x4949 -> ByteOrder.LITTLE_ENDIAN
      0x4D4D -> ByteOrder.BIG_ENDIAN
      else -> invalid("ordine dei byte MPF non valido")
    }
    tiff.order(order)
    if (tiff.short.toInt() != 42) invalid("intestazione MPF non valida")
    val directory = tiff.int
    if (directory !in 8..tiff.limit() - 6) invalid("directory MPF non valida")
    tiff.position(directory)
    val tags = tiff.short.toInt() and 0xFFFF
    if (tags > (tiff.remaining() - 4) / 12) invalid("directory MPF troncata")
    var images = 0
    var entries = -1
    repeat(tags) {
      val tag = tiff.short.toInt() and 0xFFFF
      val type = tiff.short.toInt() and 0xFFFF
      val count = tiff.int
      val value = tiff.int
      if (tag == 0xB001 && type == 4 && count == 1) images = value
      if (tag == 0xB002 && type == 7 && count == 32) entries = value
    }
    if (images != 2 || entries !in tiff.position() + 4..tiff.limit() - 32 || tiff.getInt(entries + 8) != 0) {
      invalid("indice Ultra HDR non valido")
    }
    fun unsigned(offset: Int) = tiff.getInt(offset).toLong() and 0xFFFFFFFFL
    return MpfIndex(order, tiffStart + entries + 4, unsigned(entries + 4),
      tiffStart + unsigned(entries + 24), unsigned(entries + 20))
  }

  private fun checkMarker(input: RandomAccessFile, at: Long, marker: Int) {
    if (at < 0 || at > input.length() - 2) invalid("fine immagine JPEG fuori dal file")
    input.seek(at)
    if (input.readUnsignedShort() != marker) invalid("fine immagine JPEG non valida")
  }

  private fun checkIsoGainmap(data: ByteArray, secondary: Boolean) {
    val parameters = ByteBuffer.wrap(data, IsoGainmap.length, data.size - IsoGainmap.length).slice()
    if (parameters.remaining() < 4 || parameters.short.toInt() != 0) invalid("versione ISO 21496-1 non valida")
    parameters.short // Versione dello scrittore.
    if (!secondary) {
      if (parameters.hasRemaining()) invalid("versione ISO 21496-1 con dati inattesi")
      return
    }
    if (!parameters.hasRemaining()) invalid("parametri ISO 21496-1 mancanti")
    val flags = parameters.get().toInt() and 0xFF
    if (flags and 0x3F != 0) invalid("flag ISO 21496-1 non validi")
    val channels = if (flags and 0x80 == 0) 1 else 3
    // Due rapporti per i quadri e cinque frazioni per canale.
    val rationals = 2 + 5 * channels
    if (parameters.remaining() != 8 * rationals) invalid("misura ISO 21496-1 non valida")
    repeat(rationals) {
      parameters.int
      if (parameters.int == 0) invalid("denominatore ISO 21496-1 nullo")
    }
  }

  private fun ByteArray.hasPrefix(prefix: String) =
    size >= prefix.length && prefix.indices.all { this[it] == prefix[it].code.toByte() }

  private const val MetaNs = "adobe:ns:meta/"
  private const val RdfNs = "http://www.w3.org/1999/02/22-rdf-syntax-ns#"
  private const val HdrNs = "http://ns.adobe.com/hdr-gain-map/1.0/"
  private const val ContainerNs = "http://ns.google.com/photos/1.0/container/"
  private const val ItemNs = "http://ns.google.com/photos/1.0/container/item/"
  private val hdrNamespaces = setOf(MetaNs, RdfNs, HdrNs, ContainerNs, ItemNs)
  private val gainFields = setOf("GainMapMin", "GainMapMax", "Gamma", "OffsetSDR", "OffsetHDR", "HDRCapacityMin", "HDRCapacityMax")
  private val toolkit = Regex("""(?:Adobe )?XMP Core \d+(?:\.\d+)*""")
  private val number = Regex("""[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?""")

  private fun checkHdrXmp(xmp: String) {
    try {
      val xml = Xml.newPullParser()
      xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
      xml.setInput(StringReader(xmp))
      var version = false
      val tags = ArrayList<Pair<String, String>>()
      while (true) {
        when (xml.nextToken()) {
          XmlPullParser.END_DOCUMENT -> {
            if (!version) invalid("XMP privo di versione HDR")
            return
          }
          XmlPullParser.START_TAG -> {
            val tag = xml.namespace to xml.name
            if (!allowedElement(tag, tags.lastOrNull())) invalid("campo XMP estraneo all'HDR")
            for (i in xml.getNamespaceCount(xml.depth - 1) until xml.getNamespaceCount(xml.depth)) {
              if (xml.getNamespaceUri(i) !in hdrNamespaces) invalid("namespace XMP estraneo all'HDR")
            }
            tags += tag
            for (i in 0 until xml.attributeCount) {
              val namespace = xml.getAttributeNamespace(i)
              val name = xml.getAttributeName(i)
              if (!allowedAttribute(namespace, name, xml.getAttributeValue(i))) invalid("attributo XMP estraneo all'HDR")
              if (namespace == HdrNs && name == "Version") version = true
            }
          }
          XmlPullParser.END_TAG -> tags.removeAt(tags.lastIndex)
          XmlPullParser.TEXT, XmlPullParser.IGNORABLE_WHITESPACE -> {
            val value = xml.text.trim()
            if (value.isNotEmpty()) {
              val numericText = tags.lastOrNull() == (RdfNs to "li") &&
                tags.getOrNull(tags.size - 3)?.first == HdrNs
              if (!numericText || !number.matches(value)) invalid("testo XMP estraneo all'HDR")
            }
          }
          else -> invalid("istruzione XMP inattesa")
        }
      }
    } catch (e: XmlPullParserException) {
      throw IOException("XMP HDR non valido", e)
    }
  }

  private fun allowedElement(tag: Pair<String, String>, parent: Pair<String, String>?) = when (tag) {
    MetaNs to "xmpmeta" -> parent == null
    RdfNs to "RDF" -> parent == (MetaNs to "xmpmeta") || parent == null
    RdfNs to "Description" -> parent == (RdfNs to "RDF")
    RdfNs to "Seq" -> parent == (ContainerNs to "Directory") || parent?.first == HdrNs
    RdfNs to "li" -> parent == (RdfNs to "Seq")
    ContainerNs to "Directory" -> parent == (RdfNs to "Description")
    ContainerNs to "Item" -> parent == (RdfNs to "li")
    else -> tag.first == HdrNs && tag.second in gainFields && parent == (RdfNs to "Description")
  }

  private fun allowedAttribute(namespace: String, name: String, value: String) = when (namespace) {
    MetaNs -> name == "xmptk" && toolkit.matches(value)
    RdfNs -> (name == "about" && value.isEmpty()) || (name == "parseType" && value == "Resource")
    HdrNs -> when (name) {
      "Version" -> value == "1.0"
      "BaseRenditionIsHDR" -> value == "True" || value == "False"
      else -> name in gainFields && number.matches(value)
    }
    ItemNs -> when (name) {
      "Semantic" -> value == "Primary" || value == "GainMap"
      "Mime" -> value == "image/jpeg"
      "Length", "Padding" -> value.toLongOrNull()?.let { it >= 0 } == true
      else -> false
    }
    else -> false
  }

  private fun invalid(reason: String): Nothing = throw IOException("Copia JPEG non verificata: $reason")
}
