package dev.antigravity.fluidengine.foundation.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F8.36 · E-14 di Pampa Archive, il modello: le operazioni nuove (Elimina nel cestino, Ripristina, Svuota, Proteggi,
 * Pubblica, Taglia), quelle dell'app che si rileggono dal loro nome dopo un processo ucciso, la frase d'attesa dell'app, i
 * due stati che aspettano la persona e le parole al singolare e al plurale. Le app di prima non cambiano: i nomi salvati
 * di prima si rileggono uguali, e un nome sconosciuto senza punto resta uno scaricamento.
 */
class F8p36TransferModelTest {

  private val newOnes = listOf(
    FluidTransferDirection.Trash, FluidTransferDirection.Restore, FluidTransferDirection.EmptyTrash,
    FluidTransferDirection.Protect, FluidTransferDirection.Publish, FluidTransferDirection.Trim,
  )

  @Test fun `le operazioni nuove hanno un nome stabile, si rileggono e non sono di rete`() {
    assertEquals(listOf("trash", "restore", "empty-trash", "protect", "publish", "trim"), newOnes.map { it.name })
    for (direction in FluidTransferDirection.all) {
      assertSame("$direction si rilegge col suo nome", direction, FluidTransferDirection.named(direction.name))
    }
    assertEquals(12, FluidTransferDirection.all.size)
    assertTrue(FluidTransferDirection.all.containsAll(newOnes))
    for (direction in newOnes) assertFalse("$direction non passa dalla rete della coda", direction.network)
  }

  @Test fun `un'operazione dell'app si ricostruisce dal suo nome, mai da una posizione`() {
    val shred = FluidTransferDirection.custom("archivio.distruggi")
    assertEquals("archivio.distruggi", shred.name)
    // Il processo muore: l'app ha salvato solo il nome, e lo rilegge.
    val saved = shred.name
    val restored = FluidTransferDirection.named(saved)
    assertEquals(shred, restored)
    assertEquals(shred.hashCode(), restored.hashCode())
    assertEquals(FluidTransferDirection.custom("dev.pampa.archive.shred"), FluidTransferDirection.named("dev.pampa.archive.shred"))
    assertFalse("non entra fra quelle di serie", shred in FluidTransferDirection.all)
    assertFalse(shred.network)
    assertFalse(shred == FluidTransferDirection.Download)
  }

  @Test fun `il nome di un'operazione dell'app ha un punto, e le parole di serie restano a loro`() {
    for (bad in listOf("trash", "distruggi", "", ".x", "x.", "a..b", "Archivio.Distruggi", "archivio distruggi", "a.é",
      "a".repeat(30) + "." + "b".repeat(40))) {
      try {
        FluidTransferDirection.custom(bad)
        fail("«$bad» non doveva essere accettato")
      } catch (expected: IllegalArgumentException) {
      }
    }
    // Rileggere un nome che non è né di serie né dell'app torna allo scaricamento, come prima della F8.36.
    assertSame(FluidTransferDirection.Download, FluidTransferDirection.named("teletrasporto"))
    assertSame(FluidTransferDirection.Download, FluidTransferDirection.named(""))
    assertSame(FluidTransferDirection.Download, FluidTransferDirection.named("Archivio.Distruggi"))
  }

  @Test fun `conflitto e da controllare aspettano la persona, non sono attivi ne' finiti`() {
    for (state in listOf(FluidTransferState.Conflict, FluidTransferState.Review)) {
      assertTrue(state.attention)
      assertFalse(state.active)
      assertFalse(state.finished)
      assertSame(state, FluidTransferState.named(state.name))
    }
    assertEquals("conflict", FluidTransferState.Conflict.name)
    assertEquals("review", FluidTransferState.Review.name)
    for (state in FluidTransferState.all - setOf(FluidTransferState.Conflict, FluidTransferState.Review)) {
      assertFalse("$state non aspetta la persona", state.attention)
    }
    val items = listOf(
      FluidTransferItem("a", "A", FluidTransferDirection.Copy, FluidTransferState.Conflict),
      FluidTransferItem("b", "B", FluidTransferDirection.Publish, FluidTransferState.Review),
      FluidTransferItem("c", "C", FluidTransferDirection.Copy, FluidTransferState.Running),
      FluidTransferItem("d", "D", FluidTransferDirection.Copy, FluidTransferState.Paused),
    )
    val overview = FluidTransferOverview(items)
    assertEquals(listOf("a", "b"), overview.attention.map { it.id })
    assertEquals(listOf("c"), overview.active.map { it.id })
    assertEquals(listOf("d"), overview.paused.map { it.id })
  }

  @Test fun `la frase d'attesa dell'app sta sull'elemento e di serie non c'e'`() {
    val item = FluidTransferItem("nas", "Foto", FluidTransferDirection.Publish, FluidTransferState.Waiting)
    assertNull(item.waitingPhrase)
    val home = item.copy(waitingPhrase = "Non sei a casa")
    assertEquals("Non sei a casa", home.waitingPhrase)
    assertFalse(home == item)
  }

  @Test fun `le parole di serie ci sono per ogni operazione, non per la rete ne' per l'app`() {
    for (direction in FluidTransferDirection.all) {
      val italian = FluidTransferOperationLabels.italian(direction)
      val english = FluidTransferOperationLabels.english(direction)
      if (direction.network) {
        assertNull(italian)
        assertNull(english)
      } else {
        assertNotNull("$direction in italiano", italian)
        assertNotNull("$direction in inglese", english)
        for (words in listOf(italian!!, english!!)) {
          assertTrue(listOf(words.name, words.running, words.completed, words.failed, words.cancelled, words.spoken).all { it.isNotBlank() })
        }
      }
    }
    assertNull(FluidTransferOperationLabels.italian(FluidTransferDirection.custom("archivio.distruggi")))
    // Le quattro di F8.33 restano parola per parola.
    assertEquals(FluidTransferOperationLabels("Copia", "Copia in corso", "Copia completata", "Copia non riuscita", "Copia annullata"),
      FluidTransferOperationLabels.italian(FluidTransferDirection.Copy))
    assertEquals(FluidTransferOperationLabels("Extraction", "Extracting", "Extraction complete", "Extraction failed",
      "Extraction cancelled"), FluidTransferOperationLabels.english(FluidTransferDirection.Extract))
    // TalkBack sente il senso pieno dove la parola scritta è corta.
    assertEquals("Eliminazione nel cestino", FluidTransferOperationLabels.italian(FluidTransferDirection.Trash)!!.spoken)
    assertEquals("Ripristino dal cestino", FluidTransferOperationLabels.italian(FluidTransferDirection.Restore)!!.spoken)
    assertEquals("Taglio", FluidTransferOperationLabels.italian(FluidTransferDirection.Trim)!!.spoken)
  }

  @Test fun `singolare con uno, plurale con gli altri numeri`() {
    val plural = FluidTransferOperationLabels("Nel cestino", "Sposto nel cestino", "Spostati nel cestino",
      "Non spostati nel cestino", "Spostamento annullato")
    val one = FluidTransferOperationLabels("Nel cestino", "Sposto nel cestino", "Spostato nel cestino",
      "Non spostato nel cestino", "Spostamento annullato", plural = plural)
    assertSame(one, one.forCount(1))
    assertSame(plural, one.forCount(2))
    assertSame(plural, one.forCount(12))
    assertSame(plural, one.forCount(0))
    val same = FluidTransferOperationLabels("Copia", "Copia in corso", "Copia completata", "Copia non riuscita", "Copia annullata")
    assertSame("senza plurale le parole non cambiano", same, same.forCount(7))
    assertEquals("Copia", same.spoken)
  }
}
