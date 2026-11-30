package dev.antigravity.fluidengine.sample.novita

import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsLabels
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabels
import dev.antigravity.fluidengine.media.FluidMediaLabels
import dev.antigravity.fluidengine.scan.FluidScanStrings
import dev.antigravity.fluidengine.viewer.archive.FluidArchiveStrings
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F8.35c · Il numero davanti e il plurale giusto, nei moduli opt-in: il registro di «Segnala un problema», il tetto del
 * selettore di foto, il tetto delle pagine dello scanner, i percorsi ignorati e le voci di un archivio. Con 1 il singolare,
 * con gli altri numeri il plurale di prima.
 */
class F8p35cPluralsTest {
  @Test fun `segnala un problema con un evento solo`() {
    assertEquals("L'ultimo evento, senza dati personali", FluidFeedbackLabels().sendsLog(1))
    assertEquals("Gli ultimi 40 eventi, senza dati personali", FluidFeedbackLabels().sendsLog(40))
    assertEquals("The last event, without personal data", FluidFeedbackLabels.english().sendsLog(1))
    assertEquals("The last 40 events, without personal data", FluidFeedbackLabels.english().sendsLog(40))
  }

  @Test fun `il selettore di foto con il tetto di un elemento`() {
    assertEquals("Al massimo 1 elemento alla volta.", FluidMediaLabels().refusedTooMany(1))
    assertEquals("Al massimo 10 elementi alla volta.", FluidMediaLabels().refusedTooMany(10))
    assertEquals("Up to 1 item at a time.", FluidMediaLabels.english().refusedTooMany(1))
    assertEquals("Up to 10 items at a time.", FluidMediaLabels.english().refusedTooMany(10))
  }

  @Test fun `lo scanner con il tetto di una pagina`() {
    assertEquals("Hai raggiunto il massimo di 1 pagina", FluidScanStrings().pagesFull(1))
    assertEquals("Hai raggiunto il massimo di 20 pagine", FluidScanStrings().pagesFull(20))
  }

  @Test fun `un archivio con una voce sola`() {
    assertEquals("1 voce con nome o percorso non valido.", FluidArchiveStrings().ignoredPathsDetail(1))
    assertEquals("3 voci con nomi o percorsi non validi.", FluidArchiveStrings().ignoredPathsDetail(3))
    assertEquals("1 voce", FluidArchiveStrings().entriesFact("1"))
    assertEquals("1.204 voci", FluidArchiveStrings().entriesFact("1.204"))
  }

  @Test fun `la diagnostica con un fotogramma lento e un blocco`() {
    assertEquals("1 fotogramma, 1 lento, 1 blocco", FluidDiagnosticsLabels().framesDetail(1, 1, 1))
    assertEquals("120 fotogrammi, 3 lenti, 2 blocchi", FluidDiagnosticsLabels().framesDetail(120, 3, 2))
    assertEquals("120 fotogrammi, 0 lenti", FluidDiagnosticsLabels().framesDetail(120, 0, 0))
    assertEquals("1 frame, 1 slow, 1 hang", FluidDiagnosticsLabels.english().framesDetail(1, 1, 1))
    assertEquals("120 frames, 3 slow, 2 hangs", FluidDiagnosticsLabels.english().framesDetail(120, 3, 2))
  }
}
