package dev.antigravity.fluidengine.viewer.archive

import android.os.ParcelFileDescriptor
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apache.commons.compress.MemoryLimitException
import org.apache.commons.compress.PasswordRequiredException
import dev.antigravity.fluidengine.viewer.archive.sevenz.SevenZArchiveEntry
import dev.antigravity.fluidengine.viewer.archive.sevenz.SevenZFile
import dev.antigravity.fluidengine.viewer.archive.sevenz.SevenZMethod
import dev.antigravity.fluidengine.viewer.archive.sevenz.blocks
import dev.antigravity.fluidengine.viewer.archive.sevenz.hasSingleFileCrc
import java.io.IOException
import java.io.OutputStream

internal object SevenZipAes {
  const val available = true
  private const val WorkFactorLimit = "7z AES work factor exceeds supported limit"
  // R39.2 · E-229 · XZ conta anche il decodificatore: con il dizionario da 64 MiB di «Ultra» LZMA2 richiede
  // 65.640 KiB. Riserviamo 1 MiB di margine oltre il dizionario. Quello da 96 MiB resta fuori.
  private const val MaxDecoderMemoryKiB = (64 + 1) * 1024

  /**
   * R39.2 · E-224 · Sull'elenco in chiaro proviamo a riconoscere i blocchi prima di chiedere la password.
   * Se Commons non legge l'intestazione resta l'elenco di libarchive. Il motivo preciso arriverà all'estrazione.
   */
  suspend fun inspect(source: FluidViewerSource, index: ArchiveIndex): ArchiveIndex {
    if (!index.sevenZipFallback || index.protection != ArchiveProtection.Entries || index.problem != null) return index
    return try {
      read(source, null) { archive, _ -> index.withBlocks(archive.blocks()) }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      currentCoroutineContext().ensureActive()
      if (index.blocks == null) index else index.copy(blocks = null)
    }
  }

  /** R39.2 · E-225 · Una password diversa da quella dello sblocco deve riaprire l'elenco cifrato. */
  suspend fun verifyHeaders(source: FluidViewerSource, password: CharArray) {
    read(source, password) { _, _ -> Unit }
  }

  suspend fun unlock(
    source: FluidViewerSource,
    index: ArchiveIndex,
    password: CharArray,
    limits: FluidArchiveLimits = FluidArchiveLimits(),
  ): ArchiveIndex =
    read(source, password) { archive, compressedSize ->
      // R38 · revisione di E-129: gli stessi limiti dell'elenco del lettore nativo ([ArchiveListingGuard]).
      val guard = ArchiveListingGuard(limits, compressedSize)
      val items = mutableListOf<ArchiveItem>()
      var hidden = 0
      for ((ordinal, entry) in archive.entries.withIndex()) {
        currentCoroutineContext().ensureActive()
        val item = entry.item(ordinal)
        guard.entry(ordinal, item?.path, entry.kind, entry.size.takeIf { entry.kind == ArchiveKind.File })
        guard.skipped(entry.kind, entry.size)
        if (item == null) hidden++ else items += item
      }
      index.copy(items = items, hiddenPaths = hidden, compressedSize = compressedSize,
        protection = ArchiveProtection.Entries, problem = null, sevenZipFallback = true,
        encryptedHeaders = index.protection == ArchiveProtection.SevenZipHeaders).withBlocks(archive.blocks())
    }

  suspend fun extract(
    source: FluidViewerSource,
    items: List<ArchiveItem>,
    password: CharArray,
    limits: FluidArchiveLimits = FluidArchiveLimits(),
    proof: SevenZipPasswordProof = SevenZipPasswordProof(),
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
  ) {
    if (items.isEmpty()) return
    read(source, password, proof) { archive, compressedSize ->
      val budget = ArchiveBudget(compressedSize, limits)
      val metadata = archive.entries.toList()
      // Validate the cumulative size before traversing solid blocks, including entries not being extracted.
      for (entry in metadata) {
        if (entry.kind == ArchiveKind.File) budget.addEntry(entry.size)
      }
      val blocks = archive.blocks()
      val (unsupported, readable) = items.sortedBy { it.ordinal }.partition(blocks::unsupported)
      if (readable.isEmpty()) throw ArchiveProblem.Unsupported.error()
      val buffer = ByteArray(ArchiveBufferSize)
      var next = 0
      for (item in readable + unsupported) {
        currentCoroutineContext().ensureActive()
        val entry = metadata.getOrNull(item.ordinal) ?: throw ArchiveProblem.Changed.error()
        if (entry.kind != ArchiveKind.File || entry.item(item.ordinal)?.path != item.path || entry.size != item.bytes) {
          throw ArchiveProblem.Changed.error()
        }
        // R39.2 · E-224 · La destinazione può saltare anche una voce illeggibile. Apriamo il flusso solo se la vuole.
        deliver(item, write) { output ->
          if (blocks.unsupported(item)) throw ArchiveProblem.Unsupported.error()
          val block = blocks.block(item)
          var written = 0L
          try {
            // nextEntry costruirebbe il decodificatore anche per le voci saltate. Con getInputStream
            // Commons prosegue in avanti nello stesso blocco solid e riparte solo quando cambia blocco.
            if (item.ordinal == next) {
              archive.nextEntry ?: throw ArchiveProblem.Changed.error()
            } else archive.getInputStream(entry)
            next = item.ordinal + 1
            while (true) {
              currentCoroutineContext().ensureActive()
              val count = archive.read(buffer)
              if (count < 0) break
              written += count
              if (written > entry.size) throw ArchiveProblem.Broken.error()
              try {
                output.write(buffer, 0, count)
              } catch (e: ArchiveReadFailure) {
                throw e
              } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                throw ArchiveProblem.Unreadable.error(e)
              }
            }
          } catch (e: IOException) {
            if (e is ArchiveReadFailure || e is MemoryLimitException || e is PasswordRequiredException ||
              e.message == WorkFactorLimit || !proof.verified || proof.certain(block)) throw e
            throw ArchiveReadFailure(ArchiveProblem.Broken, e, uncertainOrdinal = item.ordinal)
          }
          if (written != entry.size) throw ArchiveProblem.Broken.error()
          // R39.2 · E-225, E-226b · Una voce troppo corta non prova la password, neppure per il suo blocco.
          if (written >= ArchivePasswordSampleBytes && (entry.hasCrc || archive.hasSingleFileCrc(block, written)) &&
            entry.contentMethods?.any { it.method == SevenZMethod.AES256SHA256 } == true) {
            proof.record(block)
          }
        }
      }
    }
  }

  /**
   * R39.2 · E-225 · Il decodificatore legge dentro la chiamata alla destinazione. Solo una sua eccezione può
   * indicare una password sbagliata o un guasto. Aprire, chiudere o pubblicare l'uscita può fallire anche a disco pieno.
   */
  private suspend fun deliver(
    item: ArchiveItem,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
    decode: suspend (OutputStream) -> Unit,
  ) {
    var decoderFailure: IOException? = null
    try {
      write(item) { output ->
        try {
          decode(output)
        } catch (e: IOException) {
          decoderFailure = e
          throw e
        }
      }
    } catch (e: IOException) {
      currentCoroutineContext().ensureActive()
      if (e === decoderFailure || e is ArchiveReadFailure) throw e
      throw ArchiveProblem.Unreadable.error(e)
    }
  }

  private suspend fun <T> read(
    source: FluidViewerSource,
    password: CharArray?,
    proof: SevenZipPasswordProof = SevenZipPasswordProof(),
    use: suspend (SevenZFile, Long) -> T,
  ): T {
    var opened = false
    return try {
      ParcelFileDescriptor.AutoCloseInputStream(source.seekable()).use { input ->
        val size = input.channel.size()
        val builder = SevenZFile.builder().setSeekableByteChannel(input.channel).setMaxMemoryLimitKiB(MaxDecoderMemoryKiB)
        if (password != null) builder.setPassword(password)
        builder.get().use {
          opened = true
          use(it, size)
        }
      }
    } catch (e: ArchiveReadFailure) {
      throw e
    } catch (e: MemoryLimitException) {
      throw ArchiveProblem.Limit.error(e)
    } catch (e: PasswordRequiredException) {
      throw ArchiveProblem.Locked.error(e)
    } catch (e: IOException) {
      throw when {
        e.message == WorkFactorLimit -> ArchiveProblem.Limit.error(e)
        password == null || proof.verified || brokenWithoutPassword(source, opened) -> ArchiveProblem.Broken.error(e)
        else -> ArchiveProblem.WrongPassword.error(e)
      }
    }
  }

  /**
   * R39.2 · E-225 · Se l'elenco si è aperto con la password ([opened]) e senza la richiede, la password è giusta:
   * sono i dati a essere rotti. Come in R2, se neanche senza password si legge la struttura, è rotto l'archivio.
   */
  private suspend fun brokenWithoutPassword(source: FluidViewerSource, opened: Boolean): Boolean = try {
    ParcelFileDescriptor.AutoCloseInputStream(source.seekable()).use { input ->
      SevenZFile.builder().setSeekableByteChannel(input.channel).setMaxMemoryLimitKiB(MaxDecoderMemoryKiB).get().close()
    }
    false
  } catch (e: CancellationException) {
    throw e
  } catch (_: PasswordRequiredException) {
    opened
  } catch (_: MemoryLimitException) {
    false
  } catch (_: IOException) {
    true
  } catch (_: Exception) {
    false
  }

  private val SevenZArchiveEntry.kind: ArchiveKind
    get() {
      // 7-Zip stores the Unix mode in the high word of Windows attributes, including symlinks.
      val mode = if (hasWindowsAttributes) (windowsAttributes ushr 16) and 0xf000 else 0
      return when {
        isAntiItem -> ArchiveKind.Special
        mode == 0xa000 || hasWindowsAttributes && windowsAttributes and 0x400 != 0 -> ArchiveKind.Link
        isDirectory -> ArchiveKind.Folder
        mode == 0 || mode == 0x8000 -> ArchiveKind.File
        else -> ArchiveKind.Special
      }
    }

  private fun SevenZArchiveEntry.item(ordinal: Int): ArchiveItem? {
    val path = archiveSafePath(name.orEmpty()) ?: return null
    val modified = if (hasLastModifiedDate) lastModifiedDate.time / 1000 else null
    return ArchiveItem(ordinal, path, kind, size, modified, encrypted = kind == ArchiveKind.File && hasStream())
  }
}
