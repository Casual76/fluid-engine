package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/**
 * R39.2 · E-224, E-225 · 7-Zip 26.01, a.bin = ASCII «0123456789abcdef» quattro volte, b.bin = 80 «Z».
 * Per H = off e on, in una cartella vuota con quei due file:
 *     7z a -t7z -pseminario -mtm=off -ms=off -mhe=H -m0=LZMA2 normal-H.7z a.bin
 *     7z a -t7z -pseminario -mtm=off -ms=off -mhe=H -m0=BCJ2 -m1=LZMA bcj2-H.7z a.bin
 *     7z a -t7z -pseminario -mtm=off -ms=off -mhe=H -m0=PPMd ppmd-H.7z a.bin
 *     7z a -t7z -pseminario -mtm=off -ms=off -mhe=H -m0=ARM64 -m1=LZMA2 arm64-H.7z a.bin
 *     7z a -t7z -pseminario -mtm=off -ms=off -mhe=H -m0=Copy pair-H.7z a.bin b.bin
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R392SevenZipTest {
  private val key = "seminario"
  private val a = ArchiveItem(0, "a.bin", ArchiveKind.File, 64, null, encrypted = true)
  private val b = a.copy(ordinal = 1, path = "b.bin", bytes = 80)
  private val index = ArchiveIndex("7z", null, null, listOf(a, b), ArchiveProtection.Entries, null, sevenZipFallback = true)

  @Before fun available() = assumeTrue(SevenZipAes.available)

  /**
   * R39.2 · E-229 · Lo stesso a.bin da 64 byte, letto dallo standard input per non ridurre il dizionario.
   * Per D = 64 e 96, H = off e on, con 7-Zip 26.01:
   *     7z a -sia.bin -t7z -mx=9 -m0=LZMA2:d=Dm -mmt=1 -mtm=off -pseminario -mhe=H dictD-H.7z < a.bin
   * Con `7z l -slt -pseminario` il metodo è LZMA2:26 o LZMA2:96m.
   */
  @Test fun ultra_dictionary_fits_but_96_mib_still_exceeds_the_limit() = runBlocking {
    for (headers in listOf(false, true)) {
      assertEquals("OK", read("dict64", headers, key))
      assertEquals("WrongPassword", read("dict64", headers, "errata"))
      assertEquals("Limit", read("dict96", headers, key))
    }
  }

  /** R39.2 · E-224 · L'elenco è valido per 7-Zip, ma il dizionario LZMA supera il tetto di Commons. */
  @Test fun inspection_keeps_the_listing_and_extraction_reports_the_decoder_limit() = runBlocking<Unit> {
    val bytes = File("src/test/resources/r392/pair-off.7z").readBytes()
    val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val header = 32 + data.getLong(12).toInt()
    // Il dizionario dell'intestazione passa da 4 KiB a 128 MiB. Aggiorniamo entrambi i CRC dell'involucro.
    assertEquals(4096, data.getInt(header + 19))
    data.putInt(header + 19, 128 * 1024 * 1024)
    data.putInt(28, CRC32().apply { update(bytes, header, bytes.size - header) }.value.toInt())
    data.putInt(8, CRC32().apply { update(bytes, 12, 20) }.value.toInt())
    val file = File(RuntimeEnvironment.getApplication().cacheDir, "limit.7z").apply { writeBytes(bytes) }
    try {
      openArchive(FluidViewerSource.of(file), true, ArchiveFormat.SevenZip, R38ListedDecoder(index),
        null, null, FluidArchiveLimits(), FluidArchiveStrings()).use { archive ->
        assertEquals(listOf(a.path, b.path), archive.entries.map { it.path })
        assertEquals(null, archive.index.blocks)
        assertEquals(null, archive.problem)
        try {
          archive.extract(password = key.toCharArray(), target = FluidArchiveTarget.streams { error("Nessuna uscita") })
          error("Il dizionario supera il limite")
        } catch (failure: FluidArchiveException) {
          assertEquals(FluidArchiveProblem.Limit, failure.problem)
        }
      }
    } finally {
      file.delete()
    }
  }

  @Test(expected = CancellationException::class)
  fun inspection_does_not_swallow_cancellation() = runBlocking<Unit> {
    FluidViewerSource.of(File("src/test/resources/r392/pair-off.7z")).use { source ->
      SevenZipAes.inspect(object : FluidViewerSource by source {
        override suspend fun seekable(): Nothing = throw CancellationException()
      }, index)
    }
  }

  @Test fun unsupported_reaches_the_app_and_transfers_in_the_chosen_language() = runBlocking<Unit> {
    val english = FluidArchiveStrings.english()
    assertEquals("Questo archivio usa un tipo di compressione che qui non si apre ancora.", FluidArchiveStrings().unsupported)
    assertEquals("This archive uses a compression method that can’t be opened here yet.", english.unsupported)
    assertEquals("This file is damaged or has a different password.", english.brokenOrDifferentPassword)
    val strings = english.copy(unsupported = "Metodo non disponibile", brokenOrDifferentPassword = "Altra chiave?")
    assertEquals("Altra chiave?", strings.problem(ArchiveProblem.Broken, uncertainOrdinal = 1))
    assertEquals(english.broken, strings.problem(ArchiveProblem.Broken))
    val file = File("src/test/resources/r392/bcj2-on.7z")
    val locked = index.copy(items = emptyList(), protection = ArchiveProtection.SevenZipHeaders)
    openArchive(FluidViewerSource.of(file), true, ArchiveFormat.SevenZip, R38ListedDecoder(locked),
      null, null, FluidArchiveLimits(), strings).use { archive ->
      archive.unlock(key.toCharArray())
      assertTrue(archive.checkPassword(key.toCharArray()))
      assertFalse(archive.needsPassword())
      try {
        archive.extract(target = FluidArchiveTarget.streams { error("Nessuna uscita") })
        error("BCJ2 non disponibile")
      } catch (failure: FluidArchiveException) {
        assertEquals(FluidArchiveProblem.Unsupported, failure.problem)
        assertEquals("unsupported", failure.problem.name)
        assertEquals(strings.unsupported, failure.phrase)
        assertEquals(FluidTransferFailure.unsupported(strings.unsupported), failure.transferFailure())
      }
    }
  }

  @Test fun methods_and_passwords() = runBlocking {
    val errors = mutableListOf<String>()
    for (method in listOf("normal", "bcj2", "ppmd", "arm64", "pair")) {
      for (headers in listOf(false, true)) {
        for (password in listOf(key, "errata", null)) {
          val expected = when {
            password == null -> "Locked"
            headers && password != key -> "WrongPassword"
            method != "normal" && method != "pair" -> "Unsupported"
            password != key -> "WrongPassword"
            method == "pair" -> "Broken"
            else -> "OK"
          }
          val actual = read(method, headers, password)
          if (actual != expected) errors += "$method headers=$headers password=$password expected=$expected actual=$actual"
        }
      }
    }
    assertEquals(emptyList<String>(), errors)
  }

  @Test fun broken_first_read_after_opening_encrypted_headers() = runBlocking {
    assertEquals("Broken", read("pair", true, key, onlyLast = true))
  }

  @Test fun a_crc_from_the_probe_counts_even_if_the_target_skips_that_file() = runBlocking<Unit> {
    val file = File(RuntimeEnvironment.getApplication().cacheDir, "skip.7z")
    val bytes = File("src/test/resources/r392/pair-off.7z").readBytes()
    bytes[96] = (bytes[96].toInt() xor 1).toByte()
    file.writeBytes(bytes)
    try {
      openArchive(FluidViewerSource.of(file), true, ArchiveFormat.SevenZip, R38ListedDecoder(index),
        null, null, FluidArchiveLimits(), FluidArchiveStrings()).use { archive ->
        val target = object : FluidArchiveTarget {
          override suspend fun open(entry: FluidArchiveEntry) = if (entry.path == a.path) null else ByteArrayOutputStream()
        }
        try {
          archive.extract(password = key.toCharArray(), target = target)
          error("La seconda voce è rotta")
        } catch (failure: FluidArchiveException) {
          assertEquals(FluidArchiveProblem.Broken, failure.problem)
        }
      }
    } finally {
      file.delete()
    }
  }

  @Test fun no_second_prompt_for_an_unsupported_method() {
    val context = RuntimeEnvironment.getApplication()
    val kit = R38ArchiveKit("r392")
    kit.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = { error("Metodo non disponibile") }))
    try {
      for (headers in listOf(false, true)) {
        val listed = if (headers) index.copy(items = emptyList(), protection = ArchiveProtection.SevenZipHeaders)
          else index.copy(items = listOf(a))
        kit.decoder = { _, _ -> R38ListedDecoder(listed) }
        val name = if (headers) "ppmd-on.7z" else "ppmd-off.7z"
        val file = File("src/test/resources/r392", name)
        val document = kit.open(context, file)
        try {
          val session = kit.session(document)
          if (headers) {
            session.requestUnlock()
            session.submitPassword(key.toCharArray())
          } else {
            session.requestExport()
            assertEquals(null, session.pending)
          }
          session.r38Settle()
          assertEquals("Unsupported", (session.index.problem ?: session.problem)?.name)
          session.requestUnlock()
          session.requestOpen(a)
          session.requestExport()
          assertEquals(null, session.pending)
          assertEquals(false, session.canUnlockHeaders)
          assertEquals(false, session.canExport)
        } finally {
          document.close()
        }
      }
    } finally {
      kit.uninstall()
    }
  }

  @Test fun wrong_passwords_stay_wrong() = runBlocking {
    for (headers in listOf(false, true)) repeat(32) {
      assertEquals("WrongPassword", read("normal", headers, "errata-$it"))
    }
  }

  @Test fun prefer_sixteen_bytes_even_when_one_is_cheaper() {
    val tiny = a.copy(bytes = 1)
    val enough = b.copy(bytes = 16)
    val items = listOf(tiny, enough)
    for (sequential in listOf(false, true)) {
      assertEquals(enough, ArchiveExtractor.passwordSample(index.copy(items = items), items, sequential))
      assertEquals(tiny, ArchiveExtractor.passwordSample(index, listOf(tiny), sequential))
    }
  }

  private suspend fun read(method: String, headers: Boolean, password: String?, onlyLast: Boolean = false): String {
    val name = "$method-${if (headers) "on" else "off"}.7z"
    val bytes = File("src/test/resources/r392", name).readBytes()
    // Due blocchi Copy indipendenti. Dopo i 32 byte iniziali e i 64 di a.bin guasto solo b.bin.
    if (method == "pair") bytes[96] = (bytes[96].toInt() xor 1).toByte()
    val file = File(RuntimeEnvironment.getApplication().cacheDir, name).apply { writeBytes(bytes) }
    val source = FluidViewerSource.of(file)
    val files = if (method != "pair") listOf(a) else if (onlyLast) listOf(b) else listOf(a, b)
    return try {
      val listed = if (headers) {
        val locked = index.copy(items = emptyList(), protection = ArchiveProtection.SevenZipHeaders)
        if (password == null) ArchiveGuard.readable(locked)
        SevenZipAes.unlock(source, locked, checkNotNull(password).toCharArray())
      } else index.copy(items = files)
      ArchiveGuard.preflight(listed, listed.files, password?.toCharArray(), FluidArchiveLimits())
      val output = ByteArrayOutputStream()
      SevenZipAes.extract(source, listed.files.filter { !onlyLast || it.ordinal == 1 }, checkNotNull(password).toCharArray()) { _, write ->
        write(output)
      }
      assertEquals("0123456789abcdef".repeat(4), output.toString("US-ASCII"))
      "OK"
    } catch (failure: ArchiveReadFailure) {
      failure.problem.name
    } finally {
      source.close()
      file.delete()
    }
  }
}
