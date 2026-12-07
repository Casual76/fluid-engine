package dev.antigravity.fluidengine.transfer

import dev.antigravity.fluidengine.foundation.FluidConditionReason
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOperationLabels
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.36 · E-14 di Pampa Archive nella notifica viva ([toLiveUpdate], [fluidTransferOutcome]): un'operazione sui file dice
 * il suo nome davanti ai numeri e nell'esito (prima un'estrazione finita diceva «Vacanze.zip scaricato»), l'attesa dice la
 * frase dell'app, un conflitto o un esito incerto non passano per riusciti, e le operazioni dell'app hanno le parole che
 * l'app dà. Gli scaricamenti dicono quello che dicevano.
 *
 * Con Robolectric: i numeri usano le ICU di Android (`FluidFormat`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// Usa gli import storici per verificare che rimangano disponibili.
@Suppress("DEPRECATION")
class F8p36LiveTransferTest {
  private lateinit var locale: Locale

  @Before fun italiano() {
    locale = Locale.getDefault()
    Locale.setDefault(Locale.ITALY)
  }

  @After fun ripristina() = Locale.setDefault(locale)

  private object Controls : FluidTransferControls {
    override fun pause(id: String) {}
    override fun resume(id: String) {}
    override fun retry(id: String) {}
    override fun force(id: String) {}
    override fun cancel(id: String) {}
    override fun clearFinished() {}
  }

  private val extract = FluidTransferItem("estrai", "Vacanze.zip", FluidTransferDirection.Extract, FluidTransferState.Running,
    50_400_000L, 120_000_000L, 2_100_000L, 17_000L, filesDone = 3, filesTotal = 12)

  @Test fun `un'operazione dice il suo nome e i file davanti ai numeri`() {
    val update = FluidTransferOverview(listOf(extract)).toLiveUpdate(Controls)
    assertEquals("Vacanze.zip", update.title)
    assertEquals("Estrazione · 3 di 12 file · 50,4\u00A0MB di 120\u00A0MB · ancora 17 s", update.text)
    val trash = FluidTransferItem("cestino", "Foto 2025", FluidTransferDirection.Trash, FluidTransferState.Running,
      filesDone = 40, filesTotal = 120)
    assertEquals("Eliminazione · 40 di 120 file", FluidTransferOverview(listOf(trash)).toLiveUpdate(Controls).text)
    // Lo scaricamento resta com'era.
    val apk = FluidTransferItem("apk", "Pampa Notes 2.4", FluidTransferDirection.Download, FluidTransferState.Running,
      12_400_000L, 48_000_000L, 2_100_000L, 17_000L)
    assertEquals("12,4\u00A0MB di 48\u00A0MB · ancora 17 s", FluidTransferOverview(listOf(apk)).toLiveUpdate(Controls).text)
  }

  @Test fun `l'attesa dice la frase dell'app, se no quella del motivo`() {
    val waiting = FluidTransferItem("nas", "Foto", FluidTransferDirection.Publish, FluidTransferState.Waiting,
      waitingFor = listOf(FluidConditionReason.NotWifi))
    assertEquals("Aspetto il Wi-Fi", FluidTransferOverview(listOf(waiting)).toLiveUpdate(Controls).text)
    val home = waiting.copy(waitingPhrase = "Non sei a casa")
    assertEquals("Non sei a casa", FluidTransferOverview(listOf(home)).toLiveUpdate(Controls).text)
    assertEquals("Chiavetta scollegata", SimpleTransferNotificationsText.of(home.copy(waitingPhrase = "Chiavetta scollegata")))
  }

  @Test fun `un conflitto si vede anche da solo, e un esito incerto non e' riuscito`() {
    val conflict = FluidTransferItem("copia", "Documenti", FluidTransferDirection.Copy, FluidTransferState.Conflict,
      failure = FluidTransferFailure.conflict("C'è già «Foto.jpg»"))
    val update = FluidTransferOverview(listOf(conflict)).toLiveUpdate(Controls)
    assertEquals("Documenti", update.title)
    assertEquals("Copia · Serve una scelta", update.text)
    assertTrue("niente Pausa su un conflitto", update.actions.isEmpty())

    val since = 1_000L
    val review = FluidTransferItem("nas", "Foto", FluidTransferDirection.Publish, FluidTransferState.Review, finishedAtMillis = 2_000L)
    val outcome = fluidTransferOutcome(FluidTransferOverview(listOf(review)), since)
    assertTrue("$outcome", outcome.failed)
    assertEquals("Da controllare: Foto", outcome.message)
  }

  @Test fun `l'esito nomina l'operazione, e gli scaricamenti restano scaricati`() {
    val done = extract.copy(state = FluidTransferState.Completed, finishedAtMillis = 2_000L)
    val ok = fluidTransferOutcome(FluidTransferOverview(listOf(done)), 1_000L)
    assertTrue(ok.succeeded)
    assertEquals("Estrazione completata: Vacanze.zip", ok.message)
    val failed = extract.copy(state = FluidTransferState.Failed, finishedAtMillis = 2_000L)
    assertEquals("Estrazione non riuscita: Vacanze.zip", fluidTransferOutcome(FluidTransferOverview(listOf(failed)), 1_000L).message)
    val apk = FluidTransferItem("apk", "Pampa Notes 2.4", FluidTransferDirection.Download, FluidTransferState.Completed,
      finishedAtMillis = 2_000L)
    assertEquals("Pampa Notes 2.4 scaricato", fluidTransferOutcome(FluidTransferOverview(listOf(apk)), 1_000L).message)
    val two = fluidTransferOutcome(FluidTransferOverview(listOf(apk, done)), 1_000L)
    assertEquals("2 trasferimenti completati", two.message)
  }

  @Test fun `le operazioni dell'app hanno le parole dell'app, col plurale giusto`() {
    val shred = FluidTransferDirection.custom("archivio.distruggi")
    val many = FluidTransferOperationLabels("Distruzione", "Distruggo", "Distrutti", "Non distrutti", "Annullata")
    val words = FluidTransferOperationLabels("Distruzione", "Distruggo", "Distrutto", "Non distrutto", "Annullata", plural = many)
    val phrases = TransferNotificationPhrases(operation = { if (it == shred) words else FluidTransferOperationLabels.italian(it) })
    val one = FluidTransferItem("d1", "Segreto.pdf", shred, FluidTransferState.Completed, finishedAtMillis = 2_000L)
    assertEquals("Distrutto: Segreto.pdf", fluidTransferOutcome(FluidTransferOverview(listOf(one)), 1_000L, phrases).message)
    val twelve = one.copy(filesDone = 12, filesTotal = 12)
    assertEquals("Distrutti: Segreto.pdf", fluidTransferOutcome(FluidTransferOverview(listOf(twelve)), 1_000L, phrases).message)
    val running = one.copy(state = FluidTransferState.Running, filesDone = 1, filesTotal = 1, finishedAtMillis = null)
    assertEquals("Distruzione · 1 di 1 file", FluidTransferOverview(listOf(running)).toLiveUpdate(Controls, phrases).text)
    // Senza parole dell'app un'operazione sua si mostra coi numeri, come un trasferimento qualsiasi.
    assertEquals(TransferNotificationPhrases().line(0L, -1L, null),
      FluidTransferOverview(listOf(running.copy(filesTotal = -1))).toLiveUpdate(Controls).text)
  }

  @Test fun `in inglese`() {
    val english = TransferNotificationPhrases.english()
    Locale.setDefault(Locale.US)
    val update = FluidTransferOverview(listOf(extract.copy(filesDone = 1, filesTotal = 1))).toLiveUpdate(Controls, english)
    assertTrue(update.text.orEmpty(), update.text.orEmpty().startsWith("Extraction · 1 of 1 file · "))
    val done = extract.copy(state = FluidTransferState.Completed, finishedAtMillis = 2_000L)
    assertEquals("Extraction complete: Vacanze.zip", fluidTransferOutcome(FluidTransferOverview(listOf(done)), 1_000L, english).message)
  }

  /** Il testo della notifica semplice è lo stesso della notifica viva. */
  private object SimpleTransferNotificationsText {
    fun of(item: FluidTransferItem): String? = TransferNotificationPhrases().text(item)
  }
}
