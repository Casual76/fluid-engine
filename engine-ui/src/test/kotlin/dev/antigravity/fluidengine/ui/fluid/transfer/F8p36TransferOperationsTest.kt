package dev.antigravity.fluidengine.ui.fluid.transfer

import dev.antigravity.fluidengine.foundation.FluidConditionReason
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.icons.CloudDownload
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCut
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.DeleteForever
import dev.antigravity.fluidengine.ui.fluid.icons.DeleteSweep
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Lock
import dev.antigravity.fluidengine.ui.fluid.icons.Publish
import dev.antigravity.fluidengine.ui.fluid.icons.RestoreFromTrash
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * F8.36 · E-14 di Pampa Archive nelle frasi della pagina «Trasferimenti»: le operazioni nuove (Elimina nel cestino,
 * Ripristina, Svuota, Proteggi, Pubblica, Taglia) come le quattro di F8.33, un'operazione dell'app con la sua icona e le sue
 * parole (anche al plurale e per TalkBack), la frase d'attesa dell'app, e i due stati che aspettano la persona con il tasto
 * che apre il foglio dell'app. Le righe di prima sono nelle prove di F8.33, che restano verdi.
 *
 * Con Robolectric: le frasi usano le ICU di Android (`FluidFormat`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p36TransferOperationsTest {
  private val labels = FluidTransferLabels()
  private lateinit var locale: Locale

  @Before fun italiano() {
    locale = Locale.getDefault()
    Locale.setDefault(Locale.ITALY)
  }

  @After fun ripristina() = Locale.setDefault(locale)

  private fun item(
    direction: FluidTransferDirection,
    state: FluidTransferState,
    done: Long = 0L,
    total: Long = -1L,
    filesDone: Int = 0,
    filesTotal: Int = -1,
    failure: FluidTransferFailure? = null,
    waitingFor: List<FluidConditionReason> = emptyList(),
    waitingPhrase: String? = null,
  ) = FluidTransferItem(
    "id", "Foto 2025", direction, state, bytesDone = done, bytesTotal = total, bytesPerSecond = 2_100_000L,
    remainingMillis = 17_000L, failure = failure, filesDone = filesDone, filesTotal = filesTotal, waitingFor = waitingFor,
    waitingPhrase = waitingPhrase,
  )

  private val shred = FluidTransferDirection.custom("archivio.distruggi")
  private val shredMany = FluidTransferOperationLabels("Distruzione", "Distruggo", "Distrutti per sempre",
    "Non distrutti", "Distruzione annullata", spoken = "Distruzione sicura")
  private val shredWords = FluidTransferOperationLabels("Distruzione", "Distruggo", "Distrutto per sempre",
    "Non distrutto", "Distruzione annullata", spoken = "Distruzione sicura", plural = shredMany)
  private val appLabels = labels.copy(operations = listOf(FluidTransferOperation(shred, FluidIcons.DeleteSweep, shredWords)))

  @Test fun `ogni operazione nuova ha la sua icona`() {
    assertSame(FluidIcons.Delete, fluidTransferIcon(FluidTransferDirection.Trash))
    assertSame(FluidIcons.RestoreFromTrash, fluidTransferIcon(FluidTransferDirection.Restore))
    assertSame(FluidIcons.DeleteForever, fluidTransferIcon(FluidTransferDirection.EmptyTrash))
    assertSame(FluidIcons.Lock, fluidTransferIcon(FluidTransferDirection.Protect))
    assertSame(FluidIcons.Publish, fluidTransferIcon(FluidTransferDirection.Publish))
    assertSame(FluidIcons.ContentCut, fluidTransferIcon(FluidTransferDirection.Trim))
    // Quelle di prima non cambiano.
    assertSame(FluidIcons.CloudDownload, fluidTransferIcon(FluidTransferDirection.Download))
    assertSame(FluidIcons.ContentCopy, fluidTransferIcon(FluidTransferDirection.Copy, labels))
    // Un'operazione dell'app: la sua icona se dichiarata, se no un documento (mai la nuvola dello scaricamento).
    assertSame(FluidIcons.DeleteSweep, fluidTransferIcon(shred, appLabels))
    assertSame(FluidIcons.Description, fluidTransferIcon(shred, labels))
    assertSame(FluidIcons.Description, fluidTransferIcon(shred))
  }

  @Test fun `le operazioni nuove parlano come le altre`() {
    fun line(direction: FluidTransferDirection, state: FluidTransferState, done: Long = 0L, total: Long = -1L,
      filesDone: Int = 0, filesTotal: Int = -1, failure: FluidTransferFailure? = null) =
      fluidTransferPhrases(item(direction, state, done, total, filesDone, filesTotal, failure), labels).line

    val running = fluidTransferPhrases(item(FluidTransferDirection.Trash, FluidTransferState.Running, 12_000_000L, 48_000_000L,
      30, 120), labels)
    assertEquals("Eliminazione · 25%", running.status)
    assertEquals("30 di 120 file · 12\u00A0MB di 48\u00A0MB", running.amount)
    assertEquals("Eliminazione", fluidTransferRunningPrefix(item(FluidTransferDirection.Trash, FluidTransferState.Running), labels))
    assertEquals("Ripristino completato · 12 file · 48\u00A0MB",
      line(FluidTransferDirection.Restore, FluidTransferState.Completed, 48_000_000L, 48_000_000L, 12, 12))
    assertEquals("Svuotamento completato · 1 file",
      line(FluidTransferDirection.EmptyTrash, FluidTransferState.Completed, filesDone = 1, filesTotal = 1))
    assertEquals("Protezione · In pausa · 2 di 5 file · 12,7\u00A0MB di 48\u00A0MB",
      line(FluidTransferDirection.Protect, FluidTransferState.Paused, 12_700_000L, 48_000_000L, 2, 5))
    assertEquals("Pubblicazione · In coda", line(FluidTransferDirection.Publish, FluidTransferState.Queued))
    assertEquals("Taglio non riuscito · Il file è danneggiato",
      line(FluidTransferDirection.Trim, FluidTransferState.Failed, failure = FluidTransferFailure.damaged()))
    assertEquals("Taglio annullato", line(FluidTransferDirection.Trim, FluidTransferState.Cancelled))
  }

  @Test fun `TalkBack sente il nome pieno dell'operazione`() {
    val trash = item(FluidTransferDirection.Trash, FluidTransferState.Running, 12_000_000L, 48_000_000L, 30, 120)
    val spoken = fluidTransferSpoken(trash, fluidTransferPhrases(trash, labels), labels)
    assertTrue(spoken, spoken.startsWith("Foto 2025, Eliminazione nel cestino, Eliminazione · 25%, 30 di 120 file"))
    // Dove il nome scritto basta, come prima: «Documenti, Copia, In pausa, …» e niente doppione mentre corre.
    val copy = item(FluidTransferDirection.Copy, FluidTransferState.Paused, 12_700_000L, 48_000_000L, 2, 5)
    assertTrue(fluidTransferSpoken(copy, fluidTransferPhrases(copy, labels), labels).startsWith("Foto 2025, Copia, In pausa, 2 di 5 file"))
    val extract = item(FluidTransferDirection.Extract, FluidTransferState.Running, 12_000_000L, 48_000_000L)
    assertTrue(fluidTransferSpoken(extract, fluidTransferPhrases(extract, labels), labels).startsWith("Foto 2025, Estrazione · 25%"))
  }

  @Test fun `un'operazione dell'app ha le sue parole, al singolare e al plurale`() {
    fun phrases(state: FluidTransferState, filesDone: Int = 0, filesTotal: Int = -1, words: FluidTransferLabels = appLabels) =
      fluidTransferPhrases(item(shred, state, filesDone = filesDone, filesTotal = filesTotal), words)

    assertEquals("Distrutto per sempre", phrases(FluidTransferState.Completed).line)
    assertEquals("Distrutto per sempre · 1 file", phrases(FluidTransferState.Completed, 1, 1).line)
    assertEquals("Distrutti per sempre · 12 file", phrases(FluidTransferState.Completed, 12, 12).line)
    assertEquals("Non distrutti", phrases(FluidTransferState.Failed, 3, 12).status)
    assertEquals("Distruzione · In coda", phrases(FluidTransferState.Queued, 0, 12).line)
    assertEquals("Distruggo", phrases(FluidTransferState.Running).status)
    val running = item(shred, FluidTransferState.Running, filesDone = 3, filesTotal = 12)
    val spoken = fluidTransferSpoken(running, fluidTransferPhrases(running, appLabels), appLabels)
    assertTrue(spoken, spoken.startsWith("Foto 2025, Distruzione sicura, Distruggo, 3 di 12 file"))
    // Senza la dichiarazione la riga resta leggibile, con le parole generiche.
    assertEquals("Completato", phrases(FluidTransferState.Completed, words = labels).status)
    assertNull(labels.operation(shred))
  }

  @Test fun `un'operazione dichiarata col verso di una di serie ne prende il posto`() {
    val words = FluidTransferOperationLabels("Nel cestino", "Sposto nel cestino", "Spostato nel cestino",
      "Non spostato nel cestino", "Spostamento annullato")
    val custom = labels.copy(operations = listOf(FluidTransferOperation(FluidTransferDirection.Trash, FluidIcons.DeleteSweep, words)))
    assertSame(words, custom.operation(FluidTransferDirection.Trash))
    assertSame(FluidIcons.DeleteSweep, fluidTransferIcon(FluidTransferDirection.Trash, custom))
    assertEquals("Spostato nel cestino", fluidTransferPhrases(item(FluidTransferDirection.Trash, FluidTransferState.Completed), custom).status)
    assertSame("le altre restano di serie", labels.copy, custom.operation(FluidTransferDirection.Copy))
  }

  @Test fun `l'attesa dice la frase dell'app, anche a TalkBack`() {
    val home = item(FluidTransferDirection.Publish, FluidTransferState.Waiting, filesTotal = 40, waitingPhrase = "Non sei a casa")
    val phrases = fluidTransferPhrases(home, labels)
    assertEquals("Non sei a casa", phrases.pace)
    assertEquals("Pubblicazione · Non sei a casa", phrases.line)
    assertEquals("In attesa", phrases.status)
    assertTrue(fluidTransferSpoken(home, phrases, labels).contains("Non sei a casa"))
    // Accanto al motivo del telefono, se c'è anche quello.
    val both = fluidTransferPhrases(home.copy(waitingFor = listOf(FluidConditionReason.Offline)), labels)
    assertEquals("Pubblicazione · Non sei a casa · Senza rete", both.line)
    // Senza la frase dell'app, quella di serie di prima.
    assertEquals("Aspetto il Wi-Fi · Solo col Wi-Fi", fluidTransferPhrases(item(FluidTransferDirection.Download,
      FluidTransferState.Waiting, waitingFor = listOf(FluidConditionReason.NotWifi)), labels).line)
  }

  @Test fun `un conflitto chiede una scelta, un esito incerto un controllo`() {
    val conflict = item(FluidTransferDirection.Copy, FluidTransferState.Conflict, 12_700_000L, 48_000_000L, 2, 5,
      failure = FluidTransferFailure.conflict("C'è già «Foto.jpg»"))
    val conflictPhrases = fluidTransferPhrases(conflict, labels)
    assertEquals("Serve una scelta", conflictPhrases.status)
    assertEquals("Copia · Serve una scelta · C'è già «Foto.jpg»", conflictPhrases.line)
    assertEquals("Scegli", fluidTransferAction(conflict, labels, canOpen = true)?.label)
    assertTrue(fluidTransferAction(conflict, labels, canOpen = true)!!.opens)
    assertEquals(listOf("Scegli", "Annulla"), fluidTransferAccessibilityLabels(conflict, labels, canOpen = true))
    assertEquals("senza il foglio dell'app resta Annulla", "Annulla", fluidTransferAction(conflict, labels)?.label)

    val review = item(FluidTransferDirection.Publish, FluidTransferState.Review)
    assertEquals("Pubblicazione · Da controllare", fluidTransferPhrases(review, labels).line)
    val withWhy = review.copy(failure = FluidTransferFailure.unknown().withPhrase("Il NAS non ha confermato"))
    assertEquals("Pubblicazione · Da controllare · Il NAS non ha confermato", fluidTransferPhrases(withWhy, labels).line)
    assertEquals("Controlla", fluidTransferAction(review, labels, canOpen = true)?.label)
    assertEquals("niente Annulla su un esito finito", listOf("Controlla"), fluidTransferAccessibilityLabels(review, labels, canOpen = true))
    assertNull(fluidTransferAction(review, labels))
    assertFalse(fluidTransferAction(item(FluidTransferDirection.Copy, FluidTransferState.Running), labels, canOpen = true)!!.opens)
  }

  @Test fun `in inglese anche le operazioni nuove e gli stati nuovi`() {
    val english = FluidTransferLabels.english()
    assertEquals("Moved to Trash · 3 files", fluidTransferPhrases(item(FluidTransferDirection.Trash, FluidTransferState.Completed,
      filesDone = 3, filesTotal = 3), english).line)
    assertEquals("Trim · Needs a choice", fluidTransferPhrases(item(FluidTransferDirection.Trim, FluidTransferState.Conflict), english).line)
    assertEquals("Check", fluidTransferAction(item(FluidTransferDirection.Publish, FluidTransferState.Review), english, canOpen = true)?.label)
  }
}
