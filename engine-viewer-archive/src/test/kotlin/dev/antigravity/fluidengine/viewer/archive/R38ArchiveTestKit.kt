package dev.antigravity.fluidengine.viewer.archive

import android.content.Context
import android.os.Looper
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * R38 · Gli attrezzi comuni delle prove di E-129…E-133: la pagina vera dell'archivio ([FluidArchiveFamily.openSession])
 * con un decodificatore sul JVM al posto di libarchive, aperta dal registro con un'estensione sua ([extension]), così la
 * richiesta ([FluidViewerRequest]) la fa il registro come nell'app.
 */
internal class R38ArchiveKit(private val extension: String) {
  /** Il decodificatore di ogni file aperto, scelto dalla prova; riceve i limiti dell'elenco che la famiglia gli dà. */
  var decoder: (File, FluidArchiveLimits) -> ArchiveDecoder = { file, _ -> NaiveZipDecoder(file) }
  /** I limiti dell'elenco che la famiglia ha dato al decodificatore all'ultima apertura. */
  var lastListing: FluidArchiveLimits? = null
  private var real: FluidArchiveFamily = FluidArchiveFamily()

  private val family = object : FluidViewerFamily {
    override val id = "archive-r38-$extension"
    override val types = listOf(FluidViewerFamilyType(ArchiveFormat.Zip.name, "Archivio ZIP", setOf(extension),
      kind = FluidFileKind.Archive))

    override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
      val file = File(files.getValue(request.source.name))
      return real.openSession(request, ArchiveFormat.Zip,
        readRowFile = { _, _ -> throw java.io.IOException("nessuna miniatura in queste prove") }) { listing ->
        lastListing = listing
        decoder(file, listing)
      }
    }
  }

  /** Il nome con cui il registro apre un file → il file vero sul disco. */
  private val files = HashMap<String, String>()

  fun install(archive: FluidArchiveFamily) {
    real = archive
    FluidViewerRegistry.install(family)
  }

  fun uninstall() = FluidViewerRegistry.uninstall(family.id)

  /** Il nome di [file] per il registro: col suo nome e l'estensione di queste prove. */
  fun nameOf(file: File): String = "${file.nameWithoutExtension}.$extension".also { files[it] = file.path }

  fun open(context: Context, file: File): FluidViewerDocument = runBlocking {
    FluidViewerRegistry.open(context, FluidViewerSource.of(file, nameOf(file)))
  }

  fun session(document: FluidViewerDocument): ArchiveSession =
    checkNotNull(archiveSessionOf(document.content)) { "non è la pagina dell'archivio: ${document.failure}" }
}

/** Aspetta [condition] facendo girare il looper principale di Robolectric (dove la pagina fa le sue operazioni). */
internal fun r38WaitOnMain(timeoutMillis: Long = 20_000, condition: () -> Boolean) {
  val end = System.currentTimeMillis() + timeoutMillis
  while (!condition()) {
    check(System.currentTimeMillis() < end) { "tempo scaduto" }
    shadowOf(Looper.getMainLooper()).idle()
    Thread.sleep(5)
  }
  shadowOf(Looper.getMainLooper()).idle()
}

/** Aspetta che la pagina abbia finito l'operazione in corso. */
internal fun ArchiveSession.r38Settle() {
  r38WaitOnMain { !busy }
}

internal fun r38Zip(file: File, vararg entries: Pair<String, ByteArray>): File {
  ZipOutputStream(file.outputStream().buffered()).use { zip ->
    for ((path, bytes) in entries) {
      zip.putNextEntry(ZipEntry(path).apply { time = 1_764_000_000_000L })
      zip.write(bytes)
      zip.closeEntry()
    }
  }
  return file
}

/** Un decodificatore che dà l'elenco che si vuole (collegamenti e file speciali compresi) e voci di un byte. */
internal class R38ListedDecoder(private val index: ArchiveIndex) : ArchiveDecoder {
  override suspend fun index(encoding: ArchiveEncoding): ArchiveIndex = index

  override suspend fun extract(
    items: List<ArchiveItem>,
    encoding: ArchiveEncoding,
    password: CharArray?,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
  ) {
    for (item in items.sortedBy { it.ordinal }) write(item) { it.write(ByteArray((item.bytes ?: 1L).toInt())) }
  }
}
