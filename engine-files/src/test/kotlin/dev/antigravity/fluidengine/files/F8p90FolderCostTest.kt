package dev.antigravity.fluidengine.files

import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale
import kotlin.coroutines.CoroutineContext

/**
 * F8.90 (E-62 di Pampa Archive) · Quanto costa **una pagina** di una cartella da 200.000 voci: il tempo non deve crescere
 * con quante voci sono già arrivate. Tre casi: la sorgente che ordina da sé (il NAS), l'ordine fatto dall'engine, la
 * ricerca fatta dall'engine (che legge tutta la cartella). Di ogni pagina si contano la lettura ([FluidFileFolderState.loadMore])
 * e ciò che la pagina poi legge ([FluidFileFolderState.items] e [FluidFileFolderState.files]).
 *
 * I numeri finiscono in `build/f8-90-tempi.txt` del modulo. I margini sono larghi di proposito (la macchina fa anche
 * altro): passano i tempi che restano piccoli, non quelli che crescono di centinaia di volte. Che le voci già arrivate
 * non si ricopino lo prova, senza orologio, `F8p90RowsTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p90FolderCostTest {
  private class QueueDispatcher : CoroutineDispatcher() {
    val queue = ArrayDeque<Runnable>()
    override fun dispatch(context: CoroutineContext, block: Runnable) {
      queue.add(block)
    }
  }

  private class PagedSource(private val pages: List<List<FluidFileItem>>, override val sorts: Boolean) : FluidFileSource {
    override val id = "nas"
    override val title = "NAS"
    override suspend fun list(query: FluidFileQuery): FluidFilePage {
      val index = query.cursor?.toInt() ?: 0
      return FluidFilePage(pages[index], next = if (index + 1 < pages.size) (index + 1).toString() else null)
    }
  }

  private class Case(val name: String, val sorts: Boolean, val query: String, val label: (Int, Int) -> String)

  private val cases = listOf(
    Case("ordine della sorgente", sorts = true, query = "") { i, _ -> "File %06d.txt".format(i) },
    // 7919 è primo con 200.000 e con 20.000: nomi tutti diversi, in ordine sparso.
    Case("ordine dell'engine", sorts = false, query = "") { i, total -> "File %06d.txt".format((i * 7919L % total).toInt()) },
    Case("ricerca dell'engine", sorts = true, query = "foto") { i, _ -> (if (i % 2 == 0) "Foto %06d.jpg" else "Nota %06d.txt").format(i) },
  )

  /** I tempi in millisecondi di una pagina: la mediana di [Window] pagine di fila. */
  private class Sample(val loaded: Int, val load: Double, val items: Double, val files: Double) {
    val total get() = load + items + files
  }

  private fun pages(case: Case, total: Int): List<List<FluidFileItem>> = List(total / PageSize) { page ->
    List(PageSize) { row ->
      val i = page * PageSize + row
      FluidFileItem("/dati/$i", case.label(i, total), isFolder = i % 50 == 49, sizeBytes = i.toLong(),
        modifiedAtMillis = 1_000L * i, uri = Uri.parse("content://nas/$i"))
    }
  }

  private fun median(values: List<Double>) = values.sorted()[values.size / 2]

  /** Carica la cartella e misura [Window] pagine a ogni punto di [starts] (il numero di pagine già arrivate). */
  private fun measure(case: Case, pages: List<List<FluidFileItem>>, starts: List<Int>): Pair<List<Sample>, Double> {
    val dispatcher = QueueDispatcher()
    val folder = FluidFileFolderState(PagedSource(pages, case.sorts), null, "Foto", CoroutineScope(dispatcher + Job()),
      FluidFileSort(), Locale.ITALIAN)
    if (case.query.isNotEmpty()) folder.search(case.query) else folder.loadMore()
    val samples = mutableListOf<Sample>()
    val load = mutableListOf<Double>()
    val items = mutableListOf<Double>()
    val files = mutableListOf<Double>()
    var loadTotal = 0.0
    for (page in pages.indices) {
      if (dispatcher.queue.isEmpty()) folder.loadMore()
      val measured = starts.any { page >= it && page < it + Window }
      // La pagina in vista ha gia' letto le righe di prima: la prima misura non deve pagare anche quelle.
      if (page in starts) {
        folder.items.size
        folder.files.size
      }
      val t0 = System.nanoTime()
      dispatcher.queue.removeFirst().run()
      val t1 = System.nanoTime()
      loadTotal += (t1 - t0) / 1e6
      if (!measured) continue
      folder.items.size
      val t2 = System.nanoTime()
      folder.files.size
      val t3 = System.nanoTime()
      load += (t1 - t0) / 1e6
      items += (t2 - t1) / 1e6
      files += (t3 - t2) / 1e6
      if (load.size == Window) {
        samples += Sample((page + 1) * PageSize, median(load), median(items), median(files))
        load.clear()
        items.clear()
        files.clear()
      }
    }
    assertTrue(folder.complete)
    assertEquals(pages.size * PageSize, folder.loadedCount)
    return samples to loadTotal
  }

  @Test
  fun `the time of a page does not grow with the rows already loaded`() {
    val report = StringBuilder("caso;voci caricate;loadMore ms;items ms;files ms;totale ms\n")
    val failures = mutableListOf<String>()
    for (case in cases) {
      // Un giro di riscaldamento più piccolo, per non misurare il compilatore della JVM.
      measure(case, pages(case, 20_000), listOf(10, 75))
      val pages = pages(case, Total)
      val (samples, loadTotal) = measure(case, pages, listOf(10, 250, 500, Total / PageSize - Window))
      for (sample in samples) {
        report.append("%s;%d;%.3f;%.3f;%.3f;%.3f\n".format(Locale.ROOT, case.name, sample.loaded, sample.load,
          sample.items, sample.files, sample.total))
      }
      report.append("%s;tutte le %d pagine, solo loadMore;%.0f ms\n".format(Locale.ROOT, case.name, pages.size, loadTotal))
      val first = samples.first().total
      val last = samples.last().total
      if (last > maxOf(first * Growth, FloorMillis)) {
        failures += "%s: %.3f ms a pagina con %d voci, %.3f ms con %d".format(Locale.ROOT, case.name, first,
          samples.first().loaded, last, samples.last().loaded)
      }
      File("build").mkdirs()
      File("build/f8-90-tempi.txt").writeText(report.toString())
    }
    println(report)
    assertTrue("il tempo per pagina cresce: $failures", failures.isEmpty())
  }

  private companion object {
    const val Total = 200_000
    const val PageSize = 200
    const val Window = 25
    /** Di quante volte può crescere la pagina fra 2.000 e 200.000 voci (cento volte tante). */
    const val Growth = 5.0
    /** Sotto questo tempo una pagina va bene comunque: il rumore della macchina. Meno di un terzo di un fotogramma. */
    const val FloorMillis = 5.0
  }
}
