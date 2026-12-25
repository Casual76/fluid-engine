package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39.5 · IA-1 · All'avvio il registro dei risultati toglie le voci pagate senza file. «Senza file» detto per errore (il
 * disco che non risponde per un istante) buttava una foto modificata o una trascrizione già pagate. Qui il file c'è e il
 * disco non sa dirlo: al suo posto c'è un collegamento che gira su sé stesso (`ELOOP`).
 */
class R395ResultsTest {
  private val dir: File = Files.createTempDirectory("r395-risultati").toFile()
  private val index = InMemoryAiAssistResultIndex()
  private val app = "dev.prova.galleria"

  private fun registry() = AiAssistResultRegistry("dev.pampa.pampai.ai.result", dir, index, uidOf = { 10_500 })

  private fun publish(): AiAssistResult {
    val first = registry()
    val f = first.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(100) { 7 }) }
    return first.publish(app, AiAssistResult.KindEdit, "image/png", f, opId = "op")
  }

  @Test
  fun `una foto pagata non si butta se il disco non risponde all'avvio`() {
    val edit = publish()
    val file = dir.walkTopDown().single { it.isFile }
    val kept = File(Files.createTempDirectory("r395-tenuto").toFile(), "tenuto")
    Files.move(file.toPath(), kept.toPath())
    Files.createSymbolicLink(file.toPath(), file.toPath().fileName)

    val later = registry()
    later.sweep(startup = true)
    assertEquals("la voce resta", listOf(edit.id), index.all().map { it.id })
    assertTrue("e nessuno tocca il file", Files.isSymbolicLink(file.toPath()))
    assertNull("intanto non si offre", later.get(app, edit.id))

    Files.delete(file.toPath())
    Files.move(kept.toPath(), file.toPath())
    later.sweep()
    assertNotNull("alla pulizia dopo torna", later.get(app, edit.id))
  }

  @Test
  fun `una voce il cui file manca davvero se ne va`() {
    publish()
    dir.walkTopDown().filter { it.isFile }.toList().forEach { assertTrue(it.delete()) }
    registry().sweep(startup = true)
    assertTrue(index.all().isEmpty())
  }
}
