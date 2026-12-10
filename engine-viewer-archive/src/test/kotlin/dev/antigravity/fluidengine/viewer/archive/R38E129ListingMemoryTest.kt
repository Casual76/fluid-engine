package dev.antigravity.fluidengine.viewer.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · revisione di E-129, bloccante 2: con l'estrazione dell'app l'elenco non ha più il numero di `FluidArchiveLimits`,
 * e il tetto delle voci da solo non basta: 200.000 nomi da 1.000 caratteri tenevano 222 MiB (un `.tar.gz` di ~20 MB
 * faceva cadere l'app). Ora c'è anche un budget di caratteri dei nomi, cartelle implicite comprese
 * ([ArchiveListingChars]): oltre, l'elenco è letto in parte (`Limit`) e non si estrae.
 *
 * La misura è quella della JVM delle prove (stringhe compatte, come ART per i nomi ASCII): l'elenco e il suo albero,
 * dopo `sanitize`, sotto [MaxMiB]. Sulla `f6560875` i 200.000 nomi da 1.000 caratteri tenevano 222 MiB e le cartelle
 * profonde finivano la memoria (`OutOfMemoryError`).
 */
class R38E129ListingMemoryTest {
  private fun used(): Long {
    repeat(3) { System.gc(); Thread.sleep(100) }
    val runtime = Runtime.getRuntime()
    return runtime.totalMemory() - runtime.freeMemory()
  }

  private class Measure(val index: ArchiveIndex, val mib: Long)

  /**
   * L'elenco come lo fa il lettore nativo (`NativeArchive.scan`): ogni voce passa dal guardiano prima di entrare nella
   * lista, poi la pagina ripulisce l'elenco (`sanitize`). In una funzione a parte: quando torna, resta solo l'elenco.
   */
  private fun listed(count: Int, kind: ArchiveKind = ArchiveKind.File, name: (Int) -> String): ArchiveIndex {
    val listing = ArchiveGuard.listing(FluidArchiveLimits(), appManaged = true)
    val guard = ArchiveListingGuard(listing, 15L shl 20)
    val items = ArrayList<ArchiveItem>()
    var problem: ArchiveProblem? = null
    try {
      for (i in 0 until count) {
        val path = name(i)
        guard.entry(i, path, kind, 1)
        items += ArchiveItem(i, path, kind, 1, null)
      }
    } catch (e: ArchiveReadFailure) {
      problem = e.problem
    }
    return ArchiveGuard.sanitize(ArchiveIndex("TAR", "gzip", 15L shl 20, items, ArchiveProtection.None, problem), listing)
  }

  private fun measure(label: String, count: Int, kind: ArchiveKind = ArchiveKind.File, name: (Int) -> String): Measure {
    val before = used()
    val index = listed(count, kind, name)
    val after = used()
    val mib = (after - before) shr 20
    println("R38 · memoria dell'elenco, $label: ${index.items.size} voci, ${index.tree.extractable.size} estraibili, " +
      "${index.tree.folderCount} cartelle, ${index.problem}, $mib MiB")
    return Measure(index, mib)
  }

  @Test fun `200000 nomi corti stanno nel tetto`() {
    val short = measure("nomi corti", ArchiveListingCeiling) { "cartella-${it % 100}/file-$it.txt" }
    assertEquals(null, short.index.problem)
    assertEquals(ArchiveListingCeiling, short.index.items.size)
    assertTrue("nomi corti: ${short.mib} MiB", short.mib < MaxMiB)
  }

  @Test fun `200000 nomi da 1000 caratteri si fermano al budget dei caratteri`() {
    val long = measure("nomi da 1000", ArchiveListingCeiling) { "%06d".format(it) + "x".repeat(994) }
    assertEquals(ArchiveProblem.Limit, long.index.problem)
    assertTrue("al più ${ArchiveListingChars / 1000} voci: ${long.index.items.size}",
      long.index.items.size <= ArchiveListingChars / 1000)
    assertTrue("nomi da 1000: ${long.mib} MiB", long.mib < MaxMiB)
  }

  @Test fun `le cartelle implicite profonde contano nel budget`() {
    // 31 livelli di cartelle tutte diverse per ogni file (~810 caratteri di percorso, ~12.500 di cartelle implicite):
    // senza contarle, 8.000 file sono 100 milioni di caratteri di cartelle.
    val deep = measure("cartelle profonde", 8_000) { i -> (0 until 31).joinToString("/") { "c$i-$it-" + "y".repeat(16) } + "/f.txt" }
    assertTrue("i percorsi sono validi", deep.index.hiddenPaths == 0)
    assertEquals(ArchiveProblem.Limit, deep.index.problem)
    assertTrue("cartelle profonde: ${deep.mib} MiB", deep.mib < MaxMiB)
  }

  @Test fun `le voci-cartella con lo stesso nome pagano ognuna il suo nome`() {
    // Revisione R38 (secondo giro): 200.000 voci-cartella `d` + 999 `x`, ognuna con la sua stringa (come le legge il
    // lettore), in un `.tar.gz` da 1,6 MB. Su `9ded3488` le ripetute non pagavano il budget: 207 MiB senza nessun problema.
    val repeated = measure("cartelle ripetute", ArchiveListingCeiling, ArchiveKind.Folder) { String(("d" + "x".repeat(999)).toCharArray()) }
    assertEquals(ArchiveProblem.Limit, repeated.index.problem)
    assertTrue("al più ${ArchiveListingChars / 1000} voci: ${repeated.index.items.size}",
      repeated.index.items.size <= ArchiveListingChars / 1000)
    assertTrue("cartelle ripetute: ${repeated.mib} MiB", repeated.mib < MaxMiB)
  }

  private companion object {
    /** Il tetto della memoria dell'elenco a riposo, sulla JVM delle prove. */
    const val MaxMiB = 96L
  }
}
