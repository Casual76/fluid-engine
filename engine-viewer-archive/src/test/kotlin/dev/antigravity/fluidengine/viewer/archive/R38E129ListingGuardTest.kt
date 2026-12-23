package dev.antigravity.fluidengine.viewer.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

/**
 * R38 · revisione di E-129: i limiti dell'elenco stanno in [ArchiveListingGuard], lo stesso per il lettore nativo
 * (`NativeArchive.scan`, che sul JVM non gira: libarchive non si carica) e per lo sblocco dei 7z cifrati
 * (`SevenZipAes.unlock`). Qui si prova il guardiano da solo: il numero, i caratteri dei nomi (cartelle implicite comprese),
 * i pesi dichiarati, e la guardia larga dell'elenco in flusso (TAR, `.gz`), che con l'estrazione dell'app smette di
 * leggere i dati oltre 1.000:1. E il campione della prova della password: il meno costoso da raggiungere.
 */
class R38E129ListingGuardTest {
  private val app = ArchiveGuard.listing(FluidArchiveLimits(), appManaged = true)
  private val viewer = FluidArchiveLimits()

  private fun limit(block: () -> Unit) {
    try {
      block()
      fail("doveva fermarsi con Limit")
    } catch (e: ArchiveReadFailure) {
      assertEquals(ArchiveProblem.Limit, e.problem)
    }
  }

  @Test fun `con l'estrazione dell'app pesi enormi passano, il numero si ferma al tetto`() {
    val guard = ArchiveListingGuard(app, 1L shl 20)
    guard.entry(0, "disco.img", ArchiveKind.File, 10L shl 30)
    guard.skipped(ArchiveKind.File, 10L shl 30)
    guard.entry(ArchiveListingCeiling - 1, "ultimo", ArchiveKind.File, 1)
    limit { guard.entry(ArchiveListingCeiling, "oltre", ArchiveKind.File, 1) }
  }

  @Test fun `senza l'estrazione dell'app i limiti del visore restano`() {
    val guard = ArchiveListingGuard(viewer, 1L shl 30)
    limit { guard.entry(0, "film.mkv", ArchiveKind.File, 200L shl 20) }
    limit { ArchiveListingGuard(viewer, 1L shl 30).entry(ArchiveMaxEntries, "oltre", ArchiveKind.File, 1) }
  }

  @Test fun `un peso negativo ferma l'elenco anche senza tetti`() {
    limit { ArchiveListingGuard(app, 1L shl 20).entry(0, "strano", ArchiveKind.File, -1) }
  }

  @Test fun `i caratteri dei nomi, cartelle implicite comprese, hanno un budget`() {
    val guard = ArchiveListingGuard(app, 1L shl 20)
    val name = "x".repeat(999)
    var ordinal = 0
    // ~16.000 nomi da 1.000 caratteri.
    try {
      while (ordinal < ArchiveListingCeiling) guard.entry(ordinal++, "%06d".format(ordinal) + name, ArchiveKind.File, 1)
      fail("doveva fermarsi")
    } catch (e: ArchiveReadFailure) {
      assertEquals(ArchiveProblem.Limit, e.problem)
    }
    assertEquals(ArchiveListingChars / 1005 + 1, ordinal.toLong())
    // Le cartelle implicite contano una volta sola.
    val folders = ArchiveListingGuard(app, 1L shl 20)
    val deep = (0 until 30).joinToString("/") { "cartella-$it" }
    folders.entry(0, "$deep/a.txt", ArchiveKind.File, 1)
    for (i in 1 until 40_000) folders.entry(i, "$deep/f$i.txt", ArchiveKind.File, 1)
  }

  @Test fun `una voce-cartella ripetuta paga sempre il suo nome, la cartella implicita no`() {
    val guard = ArchiveListingGuard(app, 1L shl 20)
    var ordinal = 0
    try {
      while (ordinal < ArchiveListingCeiling) guard.entry(ordinal++, String(("d" + "x".repeat(999)).toCharArray()), ArchiveKind.Folder, null)
      fail("doveva fermarsi")
    } catch (e: ArchiveReadFailure) {
      assertEquals(ArchiveProblem.Limit, e.problem)
    }
    assertEquals(ArchiveListingChars / 1000 + 1, ordinal.toLong())
    // La cartella implicita di tanti file conta una volta sola (lo stesso con la voce-cartella dopo i suoi file).
    val files = ArchiveListingGuard(app, 1L shl 20)
    val folder = "c".repeat(1000)
    for (i in 0 until 10_000) files.entry(i, "$folder/f$i", ArchiveKind.File, 1)
  }

  @Test fun `sanitize ferma anche le voci-cartella ripetute`() {
    val items = List(20_000) { ArchiveItem(it, String(("d" + "x".repeat(999)).toCharArray()), ArchiveKind.Folder, null, null) }
    val index = ArchiveGuard.sanitize(ArchiveIndex("TAR", null, 1L shl 20, items, ArchiveProtection.None, null), app)
    assertEquals(ArchiveProblem.Limit, index.problem)
    assertEquals((ArchiveListingChars / 1000).toInt(), index.items.size)
  }

  @Test fun `sanitize ferma l'elenco di un altro decodificatore al budget dei caratteri`() {
    val items = List(20_000) { ArchiveItem(it, "%06d".format(it) + "x".repeat(994), ArchiveKind.File, 1, null) }
    val index = ArchiveGuard.sanitize(ArchiveIndex("ZIP", null, 1L shl 20, items, ArchiveProtection.None, null), app)
    assertEquals(ArchiveProblem.Limit, index.problem)
    assertEquals((ArchiveListingChars / 1000).toInt(), index.items.size)
  }

  @Test fun `l'elenco in flusso dell'app smette di leggere oltre 1000 a 1`() {
    // 1 MiB compresso: fino a 1.000 MiB letti.
    val guard = ArchiveListingGuard(app, 1L shl 20)
    guard.streamed(999L shl 20)
    try {
      guard.streamed(2L shl 20)
      fail("doveva fermarsi")
    } catch (_: ArchiveStreamStop) {
    }
    // Un archivio piccolo ha almeno 64 MiB.
    val small = ArchiveListingGuard(app, 10_000)
    small.streamed(63L shl 20)
    try {
      small.streamed(2L shl 20)
      fail("doveva fermarsi")
    } catch (_: ArchiveStreamStop) {
    }
    // Coi limiti del visore la guardia è il budget di sempre (200:1, 512 MiB): il flusso non ne aggiunge un'altra.
    ArchiveListingGuard(viewer, 1L shl 20).streamed(10L shl 30)
  }

  @Test fun `il campione della password e' il meno costoso da raggiungere`() {
    val big = ArchiveItem(0, "film.enc", ArchiveKind.File, 1L shl 30, null, encrypted = true)
    // R39.2 · E-226b · Entrambe le voci sono abbastanza grandi per la prova della password.
    val tiny = ArchiveItem(1, "nota.enc", ArchiveKind.File, 16, null, encrypted = true)
    val index = ArchiveIndex("7z", null, 1L shl 30, listOf(big, tiny), ArchiveProtection.Entries, null)
    // Un 7z solid (o un TAR): per arrivare a nota.enc si decomprime tutto film.enc; per film.enc basta la prova (32 MiB).
    assertSame(big, ArchiveExtractor.passwordSample(index, index.items, sequential = true))
    // Uno ZIP salta le voci senza leggerle: la più piccola.
    assertSame(tiny, ArchiveExtractor.passwordSample(index, index.items, sequential = false))
    // A parità di costo, la prima.
    val a = ArchiveItem(0, "a.enc", ArchiveKind.File, 5, null, encrypted = true)
    val b = ArchiveItem(1, "b.enc", ArchiveKind.File, 5, null, encrypted = true)
    assertSame(a, ArchiveExtractor.passwordSample(index.copy(items = listOf(a, b)), listOf(a, b), sequential = true))
  }
}
