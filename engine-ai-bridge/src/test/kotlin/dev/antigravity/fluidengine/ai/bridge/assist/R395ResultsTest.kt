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

  /** Rilasciata o revocata mentre il disco non la trovava: tornava leggibile, e restava sul telefono fino alla scadenza. */
  @Test
  fun `un rilascio o una revoca valgono anche per una foto che il disco non trova`() {
    val ways = listOf<(AiAssistResultRegistry, String) -> Unit>(
      { r, id -> assertEquals(1, r.release(app, listOf(id))) },
      { r, _ -> r.revoke(app, setOf(AiAssistResult.KindEdit)) },
      { r, _ -> r.revokeAll(app) },
    )
    for ((n, way) in ways.withIndex()) {
      val edit = publish()
      val file = dir.walkTopDown().single { it.isFile }
      val kept = File(Files.createTempDirectory("r395-tenuto").toFile(), "tenuto")
      Files.move(file.toPath(), kept.toPath())
      Files.createSymbolicLink(file.toPath(), file.toPath().fileName)
      val later = registry()
      later.sweep(startup = true)
      way(later, edit.id)

      Files.deleteIfExists(file.toPath())
      Files.move(kept.toPath(), file.toPath())
      later.sweep()
      assertNull("$n: non torna", later.get(app, edit.id))
      assertTrue("$n: nemmeno dopo un riavvio", index.all().isEmpty())
      assertTrue("$n: e il file se ne va", dir.walkTopDown().none { it.isFile })
    }
  }

  @Test
  fun `una riga rovinata che punta fuori non ferma la pulizia`() {
    publish()
    val good = index.all().single()
    index.put(good.copy(id = "rovinata", file = ".."))
    val stray = File(dir, "${AiAssistResult.KindEdit}/senza-voce.png").apply { writeText("x") }
    registry().sweep(startup = true)
    assertEquals(listOf(good.id), index.all().map { it.id })
    assertTrue("i file senza voce si tolgono", !stray.exists())
  }

  @Test
  fun `una voce il cui file manca davvero se ne va`() {
    publish()
    dir.walkTopDown().filter { it.isFile }.toList().forEach { assertTrue(it.delete()) }
    registry().sweep(startup = true)
    assertTrue(index.all().isEmpty())
  }
}
