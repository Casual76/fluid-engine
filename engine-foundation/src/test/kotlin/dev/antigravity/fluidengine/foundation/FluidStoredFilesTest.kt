package dev.antigravity.fluidengine.foundation

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** R39.5 · IA-1 · «Non c'è» si dice solo di un file che non c'è. */
class FluidStoredFilesTest {
  @get:Rule val tmp = TemporaryFolder()

  @Test
  fun `un file che manca davvero è null, anche senza la sua cartella`() {
    assertNull(readOrAbsent(File(tmp.root, "mai-scritto.bin")))
    assertNull(readOrAbsent(File(File(tmp.root, "cartella-che-non-c'è"), "file.bin")))
  }

  @Test
  fun `un file che c'è si legge, e zero byte non è un file che manca`() {
    val file = tmp.newFile("dati.bin")
    assertEquals(0, readOrAbsent(file)!!.size)
    file.writeBytes(byteArrayOf(1, 2, 3))
    assertArrayEquals(byteArrayOf(1, 2, 3), readOrAbsent(file))
  }

  @Test
  fun `un errore del disco esce come errore`() {
    // Un collegamento che gira su sé stesso: c'è, ma `exists()` dice di no.
    val loop = File(tmp.root, "giro.bin")
    Files.createSymbolicLink(loop.toPath(), loop.toPath().fileName)
    assertFalse(loop.exists())
    assertTrue(runCatching { readOrAbsent(loop) }.exceptionOrNull() is IOException)
    // E una cartella al posto del file.
    assertTrue(runCatching { readOrAbsent(tmp.newFolder("cartella")) }.exceptionOrNull() is IOException)
  }

  @Test
  fun `vuoto si dice solo di un file dove non c'è niente`() {
    val missing = File(File(tmp.root, "mai-nata"), "chiavi.pb")
    assertEquals(missing, requireKnown(missing))
    requireNothingIn(missing)
    val file = tmp.newFile("chiavi.pb")
    requireNothingIn(file)
    file.writeText("tre chiavi")
    assertEquals(file, requireKnown(file))
    assertTrue(runCatching { requireNothingIn(file) }.exceptionOrNull() is IOException)

    val loop = File(tmp.root, "giro.bin")
    Files.createSymbolicLink(loop.toPath(), loop.toPath().fileName)
    assertTrue(runCatching { requireKnown(loop) }.exceptionOrNull() is IOException)
    assertTrue(runCatching { requireNothingIn(loop) }.exceptionOrNull() is IOException)
  }

  @Test
  fun `di un file rovinato va accanto una copia, e se ne tengono due`() {
    val file = File(tmp.root, "tema.pb")
    for (day in 1L..3L) {
      file.writeText("rovinato il giorno $day")
      assertEquals(File(tmp.root, "tema.pb.rovinato-$day"), setAsideDamaged(file, now = day))
      // DataStore lo rilegge subito dopo: se non lo trovasse, butterebbe il valore con cui ripartire.
      assertEquals("il file resta dov'è", "rovinato il giorno $day", file.readText())
    }
    // Chi non riesce a ripartire ci riprova, sullo stesso file: la copia c'è già.
    assertEquals(File(tmp.root, "tema.pb.rovinato-3"), setAsideDamaged(file, now = 4L))
    assertEquals(listOf("rovinato il giorno 2", "rovinato il giorno 3"), damagedCopiesOf(file).map { it.readText() })
    file.delete()
    assertNull("un file che manca non si mette da parte", setAsideDamaged(file, now = 9L))
    assertEquals(2, damagedCopiesOf(file).size)
  }

  @Test
  fun `cancellare non fa nascere un file, e dice se è rimasto qualcosa`() {
    val file = tmp.newFile("dati.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    assertTrue(eraseFile(file))
    assertFalse(file.exists())
    assertTrue("cancellare due volte va bene", eraseFile(file))
    assertFalse(file.exists())

    val loop = File(tmp.root, "giro.bin")
    Files.createSymbolicLink(loop.toPath(), loop.toPath().fileName)
    assertTrue("se ne va anche quello che `exists()` non vede", eraseFile(loop))
    assertFalse(Files.isSymbolicLink(loop.toPath()))

    val full = tmp.newFolder("cartella").also { File(it, "dentro").writeText("x") }
    assertFalse("una cartella piena resta, e si dice", eraseFile(full))
  }
}
