package dev.antigravity.fluidengine.viewer

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * F8.102 · La richiesta E-77 di Pampa Archive: i file accanto (il `mtllib` di un OBJ, le texture) si chiedono all'app con
 * `FluidViewerOptions.relative`, e prima di arrivarle il percorso, che viene dal file, si ripulisce. Qui la regola
 * ([FluidViewerRelativePath.clean]) e le sorgenti di serie ([FluidViewerSource.openRelative]): un percorso che sale di
 * cartella, assoluto o con uno schema non arriva all'app, e un suo errore vale «non c'è».
 */
class F8p102RelativePathTest {

  @Test
  fun `la regola dei percorsi tiene quelli dentro la cartella e scarta gli altri`() {
    val kept = mapOf(
      "cubo.mtl" to "cubo.mtl",
      "./tex//legno.png" to "tex/legno.png",
      "tex\\legno.png" to "tex/legno.png",
      "materiali/rame.mtl" to "materiali/rame.mtl",
      "con spazi è.png" to "con spazi è.png",
    )
    for ((path, clean) in kept) assertEquals(path, clean, FluidViewerRelativePath.clean(path))
    val refused = listOf(
      "", ".", "./", "../segreto.mtl", "../../segreto.mtl", "tex/../legno.png", "tex/../../fuori.png",
      "..\\fuori.png", "/etc/hosts", "\\\\server\\share\\a.png", "content://altra.app/doc/1", "file:///sdcard/a.png",
      "C:\\Windows\\a.png", "a\u0000b.png", "riga\nnuova.png", "x".repeat(FluidViewerRelativePath.MaxLength + 1),
    )
    for (path in refused) assertNull("passa «$path»", FluidViewerRelativePath.clean(path))
  }

  @Test
  fun `una sorgente di serie chiede all'app solo il percorso ripulito`() = runBlocking {
    val asked = mutableListOf<String>()
    val file = File.createTempFile("f8p102", ".obj")
    try {
      val source = FluidViewerSource.of(file, "cubo.obj", relative = { path ->
        asked += path
        if (path == "rotto.mtl") throw IOException("il disco non risponde")
        "newmtl rame".byteInputStream()
      })
      assertEquals("newmtl rame", source.openRelative("./cubo.mtl")?.use { it.readBytes().decodeToString() })
      assertNull(source.openRelative("../../segreto.mtl"))
      assertNull(source.openRelative("content://altra.app/doc/1"))
      assertNull(source.openRelative("/etc/hosts"))
      // Un errore dell'app non fa cadere chi legge: vale «non c'è».
      assertNull(source.openRelative("rotto.mtl"))
      assertEquals(listOf("cubo.mtl", "rotto.mtl"), asked)
      // Senza l'aggancio, come prima: nessun vicino.
      assertNull(FluidViewerSource.of(file, "cubo.obj").openRelative("cubo.mtl"))
    } finally {
      file.delete()
    }
  }
}
