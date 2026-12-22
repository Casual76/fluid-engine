package dev.antigravity.fluidengine.viewer.archive.sevenz

/**
 * R39.2 · E-224 · Nell'intestazione già aperta, anche se cifrata, ogni blocco ha l'elenco completo dei metodi.
 * Lo leggiamo prima di costruire i flussi: per BCJ2 (03 03 01 1B, quattro ingressi) il lettore si ferma prima
 * ancora di dare i metodi della voce. Anche PPMd (03 04 01) e ARM64 (0A) mancano dalla sua tabella.
 */
internal fun SevenZFile.hasUnsupportedMethod(): Boolean =
  archive.folders.orEmpty().any { folder ->
    folder.coders.any { SevenZMethod.byId(it.decompressionMethodId) == null }
  }
