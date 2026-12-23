package dev.antigravity.fluidengine.viewer.archive.sevenz

import dev.antigravity.fluidengine.viewer.archive.SevenZipBlocks

/**
 * R39.2 · E-224 · Nell'intestazione già aperta, anche se cifrata, ogni blocco ha l'elenco completo dei metodi.
 * Lo leggiamo prima di costruire i flussi: per BCJ2 (03 03 01 1B, quattro ingressi) il lettore si ferma prima
 * ancora di dare i metodi della voce. Anche PPMd (03 04 01) e ARM64 (0A) mancano dalla sua tabella.
 */
internal fun SevenZFile.blocks(): SevenZipBlocks {
  val folders = archive.folders.orEmpty()
  val unsupported = BooleanArray(folders.size) { i ->
    folders[i].coders.any { SevenZMethod.byId(it.decompressionMethodId) == null }
  }
  return SevenZipBlocks(archive.streamMap?.fileFolderIndex ?: IntArray(0), unsupported)
}

/** R39.2 · E-225 · Commons può scrivere il CRC sul blocco soltanto. Deve coprire esattamente questa voce. */
internal fun SevenZFile.hasSingleFileCrc(block: Int, bytes: Long): Boolean {
  val folder = archive.folders?.getOrNull(block) ?: return false
  return folder.hasCrc && folder.numUnpackSubStreams == 1 && folder.getUnpackSize() == bytes
}
