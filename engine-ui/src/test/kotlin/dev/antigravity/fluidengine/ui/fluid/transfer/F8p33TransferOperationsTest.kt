package dev.antigravity.fluidengine.ui.fluid.transfer

import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.icons.CloudDownload
import dev.antigravity.fluidengine.ui.fluid.icons.CloudUpload
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.DriveFileMove
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.FolderZip
import dev.antigravity.fluidengine.ui.fluid.icons.Unarchive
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
 * F8.33 · E-12 di Pampa Archive: nella pagina «Trasferimenti» una riga non e' piu' solo uno scaricamento o un
 * caricamento. Copia, Sposta, Comprimi ed Estrai hanno la loro icona, le loro parole (con il genere giusto: «Copia
 * completata», «Spostamento completato»), «3 di 12 file» prima dei byte, la pausa e l'annullamento solo dove hanno
 * senso, e l'errore leggibile (la frase dell'app, se la da'). Le righe di prima (scaricare, caricare) restano identiche.
 *
 * Con Robolectric: le frasi usano le ICU di Android (`FluidFormat.percent`, `number`, `duration`), che sul JVM puro non ci
 * sono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p33TransferOperationsTest {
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
    canPause: Boolean = true,
    canCancel: Boolean = true,
  ) = FluidTransferItem(
    "id", "Vacanze.zip", direction, state, bytesDone = done, bytesTotal = total, bytesPerSecond = 2_100_000L,
    remainingMillis = 17_000L, failure = failure, filesDone = filesDone, filesTotal = filesTotal, canPause = canPause,
    canCancel = canCancel,
  )

  @Test fun `i versi nuovi si salvano e si rileggono, e quelli di rete restano di rete`() {
    for (direction in listOf(FluidTransferDirection.Download, FluidTransferDirection.Upload, FluidTransferDirection.Copy,
      FluidTransferDirection.Move, FluidTransferDirection.Compress, FluidTransferDirection.Extract)) {
      assertEquals(direction, FluidTransferDirection.named(direction.name))
    }
    assertEquals("un nome che non si conosce resta uno scaricamento", FluidTransferDirection.Download,
      FluidTransferDirection.named("teletrasporto"))
    assertTrue(FluidTransferDirection.Download.network)
    assertTrue(FluidTransferDirection.Upload.network)
    assertFalse(FluidTransferDirection.Extract.network)
    assertFalse(FluidTransferDirection.Copy.network)
  }

  @Test fun `ogni operazione ha la sua icona`() {
    assertSame(FluidIcons.CloudDownload, fluidTransferIcon(FluidTransferDirection.Download))
    assertSame(FluidIcons.CloudUpload, fluidTransferIcon(FluidTransferDirection.Upload))
    assertSame(FluidIcons.ContentCopy, fluidTransferIcon(FluidTransferDirection.Copy))
    assertSame(FluidIcons.DriveFileMove, fluidTransferIcon(FluidTransferDirection.Move))
    assertSame(FluidIcons.FolderZip, fluidTransferIcon(FluidTransferDirection.Compress))
    assertSame(FluidIcons.Unarchive, fluidTransferIcon(FluidTransferDirection.Extract))
  }

  @Test fun `un'estrazione in corso dice cosa fa, i file e i byte`() {
    val phrases = fluidTransferPhrases(item(FluidTransferDirection.Extract, FluidTransferState.Running, 50_400_000L,
      120_000_000L, filesDone = 3, filesTotal = 12), labels)
    assertEquals("Estrazione · 42%", phrases.status)
    assertEquals("3 di 12 file · 50,4\u00A0MB di 120\u00A0MB", phrases.amount)
    assertTrue(phrases.pace.orEmpty(), phrases.pace.orEmpty().startsWith("2,1\u00A0MB/s"))
    assertEquals("Estrazione", fluidTransferRunningPrefix(item(FluidTransferDirection.Extract, FluidTransferState.Running), labels))
  }

  @Test fun `ferme, una frase sola col nome dell'operazione e il genere giusto`() {
    fun line(direction: FluidTransferDirection, state: FluidTransferState, done: Long = 0L, total: Long = -1L,
      filesDone: Int = 0, filesTotal: Int = -1, failure: FluidTransferFailure? = null) =
      fluidTransferPhrases(item(direction, state, done, total, filesDone, filesTotal, failure), labels).line

    assertEquals("Copia · In pausa · 2 di 5 file · 12,7\u00A0MB di 48\u00A0MB",
      line(FluidTransferDirection.Copy, FluidTransferState.Paused, 12_700_000L, 48_000_000L, 2, 5))
    assertEquals("Copia · In coda", line(FluidTransferDirection.Copy, FluidTransferState.Queued))
    assertEquals("Compressione completata · 12 file · 48\u00A0MB",
      line(FluidTransferDirection.Compress, FluidTransferState.Completed, 48_000_000L, 48_000_000L, 12, 12))
    assertEquals("Spostamento completato · 1 file · 3\u00A0MB",
      line(FluidTransferDirection.Move, FluidTransferState.Completed, 3_000_000L, 3_000_000L, 1, 1))
    assertEquals("Estrazione annullata", line(FluidTransferDirection.Extract, FluidTransferState.Cancelled))
    assertEquals("Spostamento non riuscito · C'è già un elemento con lo stesso nome",
      line(FluidTransferDirection.Move, FluidTransferState.Failed, failure = FluidTransferFailure.conflict()))
    assertEquals("Estrazione non riuscita · Questo archivio RAR protetto non si apre qui",
      line(FluidTransferDirection.Extract, FluidTransferState.Failed,
        failure = FluidTransferFailure.unsupported("Questo archivio RAR protetto non si apre qui")))
    assertEquals("Estrazione non riuscita · Serve la password giusta",
      line(FluidTransferDirection.Extract, FluidTransferState.Failed, failure = FluidTransferFailure.password()))
    assertEquals("Estrazione non riuscita",
      fluidTransferPhrases(item(FluidTransferDirection.Extract, FluidTransferState.Failed), labels).status)
  }

  @Test fun `le righe di prima non cambiano`() {
    val download = fluidTransferPhrases(item(FluidTransferDirection.Download, FluidTransferState.Running, 12_400_000L,
      48_000_000L), labels)
    assertEquals("26%", download.status)
    assertEquals("12,4\u00A0MB di 48\u00A0MB", download.amount)
    assertNull(fluidTransferRunningPrefix(item(FluidTransferDirection.Download, FluidTransferState.Running), labels))
    assertEquals("In pausa · 12,7\u00A0MB di 48\u00A0MB", fluidTransferPhrases(item(FluidTransferDirection.Download,
      FluidTransferState.Paused, 12_700_000L, 48_000_000L), labels).line)
    assertEquals("Completato · 48\u00A0MB", fluidTransferPhrases(item(FluidTransferDirection.Download,
      FluidTransferState.Completed, 48_000_000L, 48_000_000L), labels).line)
    assertEquals("Non riuscito · Il server non risponde (503)", fluidTransferPhrases(item(FluidTransferDirection.Upload,
      FluidTransferState.Failed, 3_000_000L, 24_000_000L, failure = FluidTransferFailure.server(503)), labels).line)
  }

  @Test fun `la frase dell'app vince su quella di serie, anche per la rete`() {
    assertEquals("Il NAS dorme", labels.failure(FluidTransferFailure.server(503).withPhrase("Il NAS dorme")))
    assertEquals("Il file è danneggiato", labels.failure(FluidTransferFailure.damaged()))
    assertEquals("Il file è cambiato nel frattempo", labels.failure(FluidTransferFailure.changed()))
    assertEquals("Supera i limiti di sicurezza", labels.failure(FluidTransferFailure.limit()))
    assertEquals("Questo file non si apre qui", labels.failure(FluidTransferFailure.unsupported()))
  }

  @Test fun `pausa e annulla solo dove hanno senso`() {
    fun action(direction: FluidTransferDirection, state: FluidTransferState, canPause: Boolean = true,
      canCancel: Boolean = true) = fluidTransferAction(item(direction, state, canPause = canPause, canCancel = canCancel), labels)?.label

    assertEquals("Pausa", action(FluidTransferDirection.Copy, FluidTransferState.Running))
    assertEquals("Pausa", action(FluidTransferDirection.Download, FluidTransferState.Running))
    assertEquals("uno spostamento che non si ferma offre «Annulla»", "Annulla",
      action(FluidTransferDirection.Move, FluidTransferState.Running, canPause = false))
    assertNull("ne' pausa ne' annulla: nessun tasto",
      action(FluidTransferDirection.Move, FluidTransferState.Running, canPause = false, canCancel = false))
    assertEquals("Riprendi", action(FluidTransferDirection.Extract, FluidTransferState.Paused))
    assertEquals("Annulla", action(FluidTransferDirection.Compress, FluidTransferState.Waiting, canPause = false))
    assertEquals("Riprova", action(FluidTransferDirection.Extract, FluidTransferState.Failed))
    assertEquals("Annulla c'e' fra le azioni di TalkBack solo se si puo' annullare", listOf("Pausa"),
      fluidTransferAccessibilityLabels(item(FluidTransferDirection.Copy, FluidTransferState.Running, canCancel = false), labels))
    assertEquals(listOf("Annulla"),
      fluidTransferAccessibilityLabels(item(FluidTransferDirection.Move, FluidTransferState.Running, canPause = false), labels))
    assertEquals(listOf("Pausa", "Annulla"),
      fluidTransferAccessibilityLabels(item(FluidTransferDirection.Download, FluidTransferState.Running), labels))
  }

  @Test fun `in inglese anche le operazioni`() {
    val english = FluidTransferLabels.english()
    assertEquals("Extraction failed · This file can't be opened here", fluidTransferPhrases(item(FluidTransferDirection.Extract,
      FluidTransferState.Failed, failure = FluidTransferFailure.unsupported()), english).line)
    assertEquals("Copy complete · 3 files · 48\u00A0MB", fluidTransferPhrases(item(FluidTransferDirection.Copy,
      FluidTransferState.Completed, 48_000_000L, 48_000_000L, 3, 3), english).line)
  }
}
