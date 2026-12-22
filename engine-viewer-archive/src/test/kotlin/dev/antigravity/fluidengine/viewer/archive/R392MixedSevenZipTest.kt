package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * R39.2 · E-224, E-225 · 7-Zip 26.01. prog.exe contiene solo i byte da 0 a 127 due volte, uno.txt 64 A,
 * due.txt 96 B. f1…f5 contengono il proprio numero come byte, ripetuto rispettivamente 64, 16, 48, 80 e 96 volte.
 * Per H = off e on, Z = 7z a -t7z -pseminario -mtm=off -mhe=H. Due passate per fissare l'ordine dei blocchi.
 *     Z first-H.7z -m0=BCJ -m1=LZMA2 uno.txt due.txt
 *     Z first-H.7z -m0=BCJ2 -m1=LZMA prog.exe
 *     Z last-H.7z -m0=LZMA2 uno.txt due.txt
 *     Z last-H.7z -m0=BCJ2 -m1=LZMA prog.exe
 *     Z arm-H.7z -m0=ARM64 -m1=LZMA prog.exe
 *     Z arm-H.7z -m0=LZMA2 uno.txt due.txt
 *     Z five-H.7z -ms=off -m0=Copy f1 f2 f3 f4 f5
 * Per solid-lzma.7z, con Python 3.11 e random.Random(225), a.bin e b.bin sono due randbytes consecutivi, 512 e 1024 byte.
 *     7z a -t7z -pseminario -mtm=off -mhe=off -ms=on -m0=LZMA2 solid-lzma.7z a.bin b.bin
 *     7z a -t7z -pprima -mtm=off -mhe=off -m0=Copy multi.7z uno.txt
 *     7z a -t7z -pseconda -mtm=off -mhe=off -m0=Copy multi.7z due.txt
 * Per tiny.7z uno.txt contiene una A, unok.bin 1024 B.
 *     7z a -t7z -pprima -mtm=off -mhe=off -ms=off -m0=Copy tiny.7z uno.txt
 *     7z a -t7z -pseconda -mtm=off -mhe=off -ms=off -m0=Copy tiny.7z unok.bin
 * Per cost.7z big contiene 8 MiB più una B, small sei A.
 *     7z a -t7z -pseminario -mtm=off -mhe=off -ms=off -m0=LZMA2:d=1m cost.7z big small
 * commons.7z è scritto da SevenZOutputFile(file, "seminario".toCharArray()) di Commons Compress 1.28.0,
 * setContentCompression(SevenZMethod.COPY), prima uno.txt con 64 A, poi due.txt con 96 B, senza date.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R392MixedSevenZipTest {
  private val key = "seminario".toCharArray()
  private val texts = listOf("due.txt", "uno.txt")
  private val sizes = mapOf("due.txt" to 96, "uno.txt" to 64, "prog.exe" to 256,
    "f1" to 64, "f2" to 16, "f3" to 48, "f4" to 80, "f5" to 96, "a.bin" to 512, "b.bin" to 1024)
  private val uncertain = "Questo file è rovinato, oppure ha una password diversa."

  @Before fun available() = assumeTrue(SevenZipAes.available)

  private fun file(name: String) = File("src/test/resources/r392/$name.7z")
  private fun listed(name: String): ArchiveIndex {
    val names = when {
      name.endsWith("-on") -> emptyList()
      name.startsWith("five") -> (1..5).map { "f$it" }
      name == "solid-lzma" -> listOf("a.bin", "b.bin")
      name == "multi" || name == "commons" -> texts.reversed()
      name.startsWith("first") -> listOf("prog.exe") + texts
      else -> texts + "prog.exe"
    }
    val entries = names.mapIndexed { i, path ->
      ArchiveItem(i, path, ArchiveKind.File, sizes.getValue(path).toLong(), null, encrypted = true)
    }
    return ArchiveIndex("7z", null, null, entries,
      if (entries.isEmpty()) ArchiveProtection.SevenZipHeaders else ArchiveProtection.Entries, null, sevenZipFallback = true)
  }

  private suspend fun archive(name: String, damageTwo: Boolean = false, test: suspend (FluidArchive) -> Unit) {
    val damaged = name.startsWith("five") || name == "solid-lzma"
    val input = if (!damaged) file(name) else {
      val bytes = file(name).readBytes()
      // Nei cinque blocchi Copy, f2 inizia dopo i 32 byte iniziali e i 64 di f1. Nel blocco solid si guasta solo b.bin.
      val offset = if (name == "solid-lzma") 800 else 96
      bytes[offset] = (bytes[offset].toInt() xor 1).toByte()
      if (damageTwo) bytes[112] = (bytes[112].toInt() xor 1).toByte()
      File(RuntimeEnvironment.getApplication().cacheDir, "$name.7z").apply { writeBytes(bytes) }
    }
    try {
      openArchive(FluidViewerSource.of(input), true, ArchiveFormat.SevenZip, R38ListedDecoder(listed(name)),
        null, null, FluidArchiveLimits(), FluidArchiveStrings()).use {
        if (it.needsPasswordToList) it.unlock(key)
        test(it)
      }
    } finally {
      if (damaged) input.delete()
    }
  }

  private class Target(val skip: String? = null) : FluidArchiveTarget {
    val opened = mutableListOf<String>()
    val done = mutableListOf<String>()
    val abandoned = mutableListOf<String>()
    val output = ByteArrayOutputStream()
    override suspend fun open(entry: FluidArchiveEntry): ByteArrayOutputStream? {
      opened += entry.path
      return if (entry.path == skip) null else output
    }
    override suspend fun completed(entry: FluidArchiveEntry) { done += entry.path }
    override suspend fun abandoned(entry: FluidArchiveEntry) { abandoned += entry.path }
  }

  private suspend fun fails(reason: FluidArchiveProblem, block: suspend () -> Unit): FluidArchiveException {
    try { block() } catch (e: FluidArchiveException) {
      assertEquals(reason, e.problem)
      return e
    }
    error("Atteso $reason")
  }

  @Test fun texts_alone_before_bcj2() = justTexts("last-off")
  @Test fun texts_alone_after_bcj2() = justTexts("first-off")
  @Test fun texts_alone_after_bcj2_hidden() = justTexts("first-on")
  @Test fun texts_alone_before_bcj2_hidden() = justTexts("last-on")

  private fun justTexts(name: String) = runBlocking {
    archive(name) { ar ->
      val target = Target()
      ar.extract(ar.entries.filter { it.path in texts }, key, target)
      assertEquals(texts, target.done)
      assertEquals("B".repeat(96) + "A".repeat(64), target.output.toString("US-ASCII"))
    }
  }

  @Test fun wrong_password_on_mixed() = runBlocking {
    archive("first-off") { ar ->
      val target = Target()
      assertFalse(ar.checkPassword("errata".toCharArray()))
      fails(FluidArchiveProblem.WrongPassword) { ar.extract(password = "errata".toCharArray(), target = target) }
      assertTrue(target.opened.isEmpty())
    }
  }

  @Test fun executable_first() = mixed("first")
  @Test fun executable_last() = mixed("last")
  @Test fun arm64() = mixed("arm")

  private fun mixed(method: String) = runBlocking {
    for (h in listOf("off", "on")) archive("$method-$h") { ar ->
      val exe = ar.entries.filter { it.path == "prog.exe" }
      val readable = ar.entries.filter { it.path in texts }
      val target = Target()
      fails(FluidArchiveProblem.Unsupported) { ar.extract(exe, null, target) }
      fails(FluidArchiveProblem.Unsupported) { ar.extract(exe, key, target) }
      fails(FluidArchiveProblem.WrongPassword) { ar.extract(password = "errata".toCharArray(), target = target) }
      assertTrue(target.opened.isEmpty())
      ar.extract(readable.takeLast(1), key, target)
      assertEquals("A".repeat(64), target.output.toString("US-ASCII"))
      val all = Target()
      fails(FluidArchiveProblem.Unsupported) { ar.extract(password = key, target = all) }
      assertEquals(texts, all.done)
      assertEquals(texts + "prog.exe", all.opened)
      assertEquals(exe.map { it.path }, all.abandoned)
      assertEquals("B".repeat(96) + "A".repeat(64), all.output.toString("US-ASCII"))
      val skipped = ar.extract(password = key, target = Target("prog.exe"))
      assertEquals(exe, skipped.skipped)
      assertEquals(readable, skipped.completed)
    }
  }

  @Test fun damaged_probe_plain() = damaged("off")
  @Test fun damaged_probe_encrypted() = damaged("on")

  private fun damaged(h: String) = runBlocking {
    archive("five-$h") { ar ->
      assertTrue(ar.checkPassword(key))
      assertFalse(ar.checkPassword("errata".toCharArray()))
      if (h == "on") assertTrue(ar.checkPassword(key, listOf(ar.entries[1])))
    }
    archive("five-$h") { ar ->
      val target = Target()
      val failure = fails(FluidArchiveProblem.Broken) { ar.extract(password = key, target = target) }
      assertEquals(listOf("f1"), target.done)
      assertEquals(listOf("f2"), target.abandoned)
      assertEquals(if (h == "on") FluidArchiveStrings().broken else uncertain, failure.phrase)
      fails(FluidArchiveProblem.Broken) { ar.extract(ar.entries.drop(1), key, target) }
      ar.extract(ar.entries.drop(2), key, target)
      assertEquals(listOf("f1", "f3", "f4", "f5"), target.done)
    }
  }

  @Test fun proof_survives_when_only_the_damaged_entry_remains() = runBlocking {
    archive("five-off") { ar ->
      val target = Target()
      ar.extract(ar.entries.take(1), key, target)
      val damaged = listOf(ar.entries[1])
      fails(FluidArchiveProblem.Broken) { ar.extract(damaged, key, target) }
      assertFalse(ar.checkPassword("altra".toCharArray(), damaged))
    }
  }

  @Test fun same_block_is_certain() = runBlocking {
    archive("solid-lzma") { ar ->
      val target = Target()
      val failure = fails(FluidArchiveProblem.Broken) { ar.extract(password = key, target = target) }
      assertEquals(FluidArchiveStrings().broken, failure.phrase)
      assertEquals(listOf("a.bin"), target.done)
      assertEquals(listOf("b.bin"), target.abandoned)
    }
  }

  @Test fun no_third_probe_even_when_the_third_would_pass() = runBlocking {
    archive("five-off", damageTwo = true) { ar ->
      assertFalse(ar.checkPassword(key))
      assertTrue(ar.checkPassword(key, ar.entries.take(1)))
    }
  }

  @Test fun one_byte_does_not_prove_a_password() = runBlocking {
    val items = listOf(ArchiveItem(0, "uno.txt", ArchiveKind.File, 1, null, encrypted = true),
      ArchiveItem(1, "unok.bin", ArchiveKind.File, 1024, null, encrypted = true))
    val source = FluidViewerSource.of(file("tiny"))
    val proof = SevenZipPasswordProof()
    try {
      SevenZipAes.extract(source, items.take(1), "prima".toCharArray(), proof = proof) { _, write ->
        val out = ByteArrayOutputStream()
        write(out)
        assertEquals("A", out.toString("US-ASCII"))
      }
      try {
        SevenZipAes.extract(source, items.takeLast(1), "prima".toCharArray(), proof = proof) { _, write ->
          write(ByteArrayOutputStream())
        }
        error("La seconda voce ha un'altra password")
      } catch (failure: ArchiveReadFailure) {
        assertEquals(ArchiveProblem.WrongPassword, failure.problem)
      }
      assertFalse(proof.verified)
    } finally { source.close() }
  }

  @Test fun different_passwords() = runBlocking {
    archive("multi") { ar ->
      val target = Target()
      ar.extract(ar.entries.take(1), "prima".toCharArray(), target)
      val second = ar.entries.takeLast(1)
      val e = fails(FluidArchiveProblem.Broken) { ar.extract(second, "prima".toCharArray(), target) }
      assertEquals(uncertain, e.phrase)
      assertTrue(ar.checkPassword("seconda".toCharArray(), second))
      ar.extract(second, "seconda".toCharArray(), target)
      assertEquals(texts.reversed(), target.done)
    }
  }

  private fun session(name: String, input: File = file(name), target: Target? = null, test: (ArchiveSession) -> Unit) {
    val kit = R38ArchiveKit("r392mix")
    kit.decoder = { _, _ -> R38ListedDecoder(listed(name)) }
    kit.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = { if (target != null) it.writeTo(target) }))
    try {
      val document = kit.open(RuntimeEnvironment.getApplication(), input)
      try { test(kit.session(document)) } finally { document.close() }
    } finally { kit.uninstall() }
  }

  @Test fun mixed_session() {
    for (h in listOf("off", "on")) session("first-$h") { s ->
      if (h == "on") {
        s.requestUnlock()
        s.submitPassword(key.copyOf())
        s.r38Settle()
      }
      val exe = s.index.files.first()
      s.requestOpen(exe)
      s.r38Settle()
      assertNull(s.pending)
      assertEquals(ArchiveProblem.Unsupported, s.problem)
      assertTrue(s.canSelect)
      s.startSelection()
      s.shownItems = s.index.files
      s.selectAll()
      assertEquals(texts, s.selectedItems.map { it.path })
      s.endSelection()
      s.requestOpen(s.index.files.last())
      if (h == "off") s.submitPassword(key.copyOf())
      s.r38Settle()
      assertNotNull(s.preview)
    }
  }

  @Test fun different_passwords_session() = session("multi") { s ->
    val (a, b) = s.index.files
    s.requestOpen(a)
    s.submitPassword("prima".toCharArray())
    s.r38Settle()
    assertNotNull(s.preview)
    s.dismissPreview()
    s.requestOpen(b)
    s.r38Settle()
    assertNull(s.pending)
    assertEquals(ArchiveProblem.Broken, s.problem)
    assertEquals(uncertain, s.problemText)
    repeat(3) {
      s.requestOpen(b)
      assertTrue(s.pending is ArchiveAction.Open)
      s.submitPassword("seconda".toCharArray())
      s.r38Settle()
      assertNotNull(s.preview)
      s.dismissPreview()
    }
    s.requestOpen(a)
    s.r38Settle()
    assertNotNull(s.preview)
  }

  @Test fun export_retries_the_selected_entry_with_its_own_password() {
    val target = Target()
    session("multi", target = target) { s ->
      val (a, b) = s.index.files
      s.requestOpen(a)
      s.submitPassword("prima".toCharArray())
      s.r38Settle()
      s.dismissPreview()
      s.startSelection()
      s.toggle(b)
      s.requestExtractSelected()
      s.r38Settle()
      assertEquals(uncertain, s.problemText)
      assertNull(s.pending)
      s.requestExtractSelected()
      s.r38Settle()
      assertTrue(s.pending is ArchiveAction.Export)
      s.submitPassword("seconda".toCharArray())
      s.r38Settle()
      assertNull(s.pending)
      assertEquals(listOf(b.path), target.done)
      assertFalse(s.selecting)
      s.startSelection()
      s.toggle(b)
      s.requestExtractSelected()
      assertTrue(s.pending is ArchiveAction.Export)
    }
  }

  @Test fun check_password_does_not_accept_a_proof_for_an_unrelated_block() = runBlocking {
    archive("multi") { ar ->
      val first = "prima".toCharArray()
      assertTrue(ar.checkPassword(first, ar.entries.take(1)))
      val error = fails(FluidArchiveProblem.Broken) { ar.checkPassword(first, ar.entries.takeLast(1)) }
      assertEquals(uncertain, error.phrase)
    }
    archive("five-off") { ar ->
      assertTrue(ar.checkPassword(key, ar.entries.take(1)))
      assertTrue(ar.checkPassword(key, ar.entries.drop(1)))
    }
  }

  @Test fun zip_probe_still_reads_only_six_bytes() = runBlocking {
    val items = listOf(6L, 60L shl 20, 60L shl 20).mapIndexed { i, size ->
      ArchiveItem(i, "f$i", ArchiveKind.File, size, null, encrypted = true)
    }
    val index = ArchiveIndex("ZIP", null, 121L shl 20, items, ArchiveProtection.Entries, null)
    var bytes = 0L
    val decoder = object : ArchiveDecoder {
      override suspend fun index(encoding: ArchiveEncoding) = index
      override suspend fun extract(items: List<ArchiveItem>, encoding: ArchiveEncoding, password: CharArray?,
        write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit) {
        val buffer = ByteArray(65536)
        for (item in items) write(item) { out ->
          var left = checkNotNull(item.bytes)
          while (left > 0) {
            val n = minOf(left, buffer.size.toLong()).toInt()
            out.write(buffer, 0, n)
            bytes += n
            left -= n
          }
        }
      }
    }
    FluidViewerSource.of(file("normal-off")).use { source ->
      ArchiveExtractor(source, decoder, ArchiveNoLimits).checkPassword(index, items, ArchiveEncoding.Cp437, key)
      assertEquals(6L, bytes)
    }
  }

  @Test fun seven_zip_does_not_prefer_a_probe_above_eight_mib() = runBlocking {
    val big = ArchiveItem(0, "big", ArchiveKind.File, (8L shl 20) + 1, null, encrypted = true)
    val small = ArchiveItem(1, "small", ArchiveKind.File, 6, null, encrypted = true)
    val index = listed("multi").copy(items = listOf(big, small))
    val sample = checkNotNull(ArchiveExtractor.passwordSample(index, index.items, false))
    var bytes = 0L
    FluidViewerSource.of(file("cost")).use { source ->
      val inspected = SevenZipAes.inspect(source, index)
      assertEquals(small, ArchiveExtractor.passwordSample(inspected, inspected.items, sequential = true))
      SevenZipAes.extract(source, listOf(sample), key, ArchiveNoLimits) { _, write ->
        write(object : OutputStream() {
          override fun write(b: Int) { bytes++ }
          override fun write(b: ByteArray, off: Int, len: Int) { bytes += len }
        })
      }
    }
    assertEquals(6L, bytes)
    val edge = big.copy(bytes = 8L shl 20)
    assertEquals(edge, ArchiveExtractor.passwordSample(index, listOf(small, edge), false))
  }

  @Test fun a_one_byte_entry_cannot_be_the_second_probe() = runBlocking {
    val items = listOf(ArchiveItem(0, "uno.txt", ArchiveKind.File, 1, null, encrypted = true),
      ArchiveItem(1, "unok.bin", ArchiveKind.File, 1024, null, encrypted = true))
    val index = listed("multi").copy(items = items)
    openArchive(FluidViewerSource.of(file("tiny")), true, ArchiveFormat.SevenZip, R38ListedDecoder(index),
      null, null, FluidArchiveLimits(), FluidArchiveStrings()).use { ar ->
      // «prima» apre davvero solo il byte singolo. Dopo il no di unok.bin non va provato quel byte.
      assertFalse(ar.checkPassword("prima".toCharArray()))
    }
  }

  @Test fun commons_single_file_folder_crc_proves_the_password() = runBlocking {
    val proof = SevenZipPasswordProof()
    FluidViewerSource.of(file("commons")).use { source ->
      SevenZipAes.extract(source, listed("commons").files.take(1), key, proof = proof) { _, write ->
        write(ByteArrayOutputStream())
      }
    }
    assertTrue(proof.certain(0))
  }

  @Test fun same_password_on_a_damaged_entry_stays_uncertain() {
    val bytes = file("five-off").readBytes()
    bytes[96] = (bytes[96].toInt() xor 1).toByte()
    val input = File(RuntimeEnvironment.getApplication().cacheDir, "damaged.7z").apply { writeBytes(bytes) }
    try {
      session("five-off", input) { s ->
        val (a, b) = s.index.files
        s.requestOpen(a)
        s.submitPassword(key.copyOf())
        s.r38Settle()
        s.dismissPreview()
        s.requestOpen(b)
        s.r38Settle()
        assertEquals(uncertain, s.problemText)
        s.requestOpen(b)
        assertNotNull(s.pending)
        s.submitPassword(key.copyOf())
        s.r38Settle()
        assertEquals(uncertain, s.problemText)
        assertNull(s.pending)
      }
    } finally { input.delete() }
  }

  @Test fun target_open_failure() = targetFailure("open")
  @Test fun target_close_failure() = targetFailure("close")
  @Test fun target_completed_failure() = targetFailure("completed")

  @Test fun cancellation_wins_on_open() = cancelAndFail("open")
  @Test fun cancellation_wins_on_write() = cancelAndFail("write")
  @Test fun cancellation_wins_on_close() = cancelAndFail("close")
  @Test fun cancellation_wins_on_completed() = cancelAndFail("completed")

  /** R39.2 · E-225 · L'uscita annulla il lavoro e lancia nello stesso istante. Osserviamo l'errore nel lavoro stesso. */
  private fun cancelAndFail(stage: String) = runBlocking {
    val index = listed("multi")
    var failure: Exception? = null
    FluidViewerSource.of(file("multi")).use { source ->
      val extractor = ArchiveExtractor(source, R38ListedDecoder(index), FluidArchiveLimits())
      launch {
        val job = currentCoroutineContext().job
        fun stop(at: String) {
          if (at == stage) {
            job.cancel()
            throw IOException(at)
          }
        }
        val target = object : FluidArchiveTarget {
          override suspend fun open(entry: FluidArchiveEntry): OutputStream {
            stop("open")
            return object : ByteArrayOutputStream() {
              override fun write(b: ByteArray, off: Int, len: Int) {
                stop("write")
                super.write(b, off, len)
              }
              override fun close() = stop("close")
            }
          }
          override suspend fun completed(entry: FluidArchiveEntry) = stop("completed")
        }
        try {
          extractor.run(index, index.files.take(1), ArchiveEncoding.Cp437, "prima".toCharArray(), target,
            passwordChecked = true)
        } catch (e: Exception) {
          failure = e
        }
      }.join()
    }
    assertTrue("$stage: $failure", failure is CancellationException)
  }

  private fun targetFailure(stage: String) = runBlocking {
    archive("multi") { ar ->
      var abandoned = 0
      val target = object : FluidArchiveTarget {
        override suspend fun open(entry: FluidArchiveEntry): OutputStream {
          if (stage == "open") throw IOException(stage)
          return object : ByteArrayOutputStream() {
            override fun close() { if (stage == "close") throw IOException(stage) }
          }
        }
        override suspend fun completed(entry: FluidArchiveEntry) { if (stage == "completed") throw IOException(stage) }
        override suspend fun abandoned(entry: FluidArchiveEntry) { abandoned++ }
      }
      fails(FluidArchiveProblem.Unreadable) { ar.extract(ar.entries.take(1), "prima".toCharArray(), target) }
      assertEquals(if (stage == "close") 1 else 0, abandoned)
    }
  }
}
