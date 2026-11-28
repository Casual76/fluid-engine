package dev.antigravity.fluidengine.sample.bilanci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.AssumptionViolatedException
import org.junit.Test
import org.junit.runners.model.MultipleFailureException

/**
 * F7.32e (W1 sol 7 della review R4) · Quando una prova NV conferma la NV ([NotVerifiableVerdict]): solo per la causa nota
 * della scena, legata al suo lavoro. Un errore del banco, di `@After` o di un altro lavoro torna a galla, anche insieme a
 * «la scena ora si misura». Fino a F7.32d bastava un errore qualunque che non fosse «ora si misura».
 */
class NotVerifiableVerdictTest {

  private fun <T : Throwable> T.from(vararg frames: String): T = apply {
    stackTrace = frames.map { StackTraceElement(it.substringBeforeLast('.'), it.substringAfterLast('.'), "Prova.kt", 1) }.toTypedArray()
  }

  /** La causa nota di `sfoglia-file`: il PDF gigante che all'uscita trova il documento chiuso. */
  private fun closedDocument() =
    IllegalStateException("document is closed!").from("android.graphics.pdf.PdfDocument.throwIfClosed", "dev.antigravity.fluidengine.sample.novita.F8p18Files.giantPdf")

  private fun assertConfirmed(scene: String, error: Throwable) {
    val outcome = NotVerifiableVerdict.of(scene, error)
    assertTrue("$scene: la NV è confermata da $error, non ${outcome.javaClass.simpleName}", outcome is NotVerifiableVerdict.Confirmed)
  }

  private fun assertRethrown(scene: String, error: Throwable): Throwable {
    val outcome = NotVerifiableVerdict.of(scene, error)
    assertTrue("$scene: $error deve tornare a galla, non confermare la NV", outcome is NotVerifiableVerdict.Rethrow)
    return (outcome as NotVerifiableVerdict.Rethrow).error
  }

  @Test
  fun laCausaNotaDellaScenaConfermaLaNv() {
    assertConfirmed("sfoglia-file", closedDocument())
    assertConfirmed(
      "leggi-testo-pdf",
      NoSuchMethodError("'long java.io.FileDescriptor.getOwnerId$()'").from("dev.antigravity.fluidengine.viewer.PdfRendererBackend.<init>"),
    )
  }

  @Test
  fun unErroreDelBancoTornaAGalla() {
    val bench = IllegalStateException("BalanceHarness.install() prima di disegnare").from("dev.antigravity.fluidengine.sample.bilanci.BalanceHarness.draw")
    assertSame(bench, assertRethrown("sfoglia-file", bench))
    val rule = AssertionError("Compose: un'asserzione della regola").from("androidx.compose.ui.test.AndroidComposeUiTestEnvironment.runTest")
    assertSame(rule, assertRethrown("memo-vocali", rule))
  }

  @Test
  fun unaScenaMisurataConUnErroreInAfterTornaAGalla() {
    val measured = NowMeasurable("F8.18/sfoglia-file: la scena ora si misura al PC")
    val after = IllegalStateException("la chiusura del banco").from("dev.antigravity.fluidengine.sample.bilanci.BalanceHarness\$install\$1.close")
    val rethrown = assertRethrown("sfoglia-file", MultipleFailureException(listOf(measured, after)))
    assertTrue("tornano a galla tutti e due: $rethrown", rethrown === after || rethrown.suppressed.contains(after))
  }

  @Test
  fun unSaltoDiJUnitNonConfermaLaNv() {
    // Nella prova rossa di F7.32e la prova «col PC carico», saltata per le scene senza lavoro in sottofondo, stampava
    // «NV confermata» per il salto stesso.
    val skipped = AssumptionViolatedException("la causa nota non nasce in sottofondo")
    assertSame(skipped, assertRethrown("memo-vocali", skipped))
  }

  @Test
  fun laCausaDiUnAltraScenaTornaAGalla() {
    assertRethrown("memo-vocali", closedDocument())
  }

  @Test
  fun unErroreUgualeNatoFuoriDalLavoroDellaScenaTornaAGalla() {
    val elsewhere = IllegalStateException("document is closed!").from("android.graphics.pdf.PdfDocument.throwIfClosed", "dev.antigravity.fluidengine.viewer.FluidPdfExport.write")
    assertRethrown("sfoglia-file", elsewhere)
  }

  @Test
  fun laCausaNotaInsiemeAOraSiMisuraConfermaLaNv() {
    // La regola di Compose rilancia l'errore della scena a prova finita, dopo «ora si misura»: la scena non si monta.
    val measured = NowMeasurable("F8.18/sfoglia-file: la scena ora si misura al PC")
    measured.addSuppressed(closedDocument())
    assertConfirmed("sfoglia-file", measured)
  }

  @Test
  fun soloOraSiMisuraFaCadereLaProva() {
    val measured = NowMeasurable("F8.18/sfoglia-file: la scena ora si misura al PC")
    assertSame(measured, assertRethrown("sfoglia-file", measured))
  }

  @Test
  fun ogniScenaNvHaLaSuaCausaNota() {
    val scenes = BalanceNotVerifiableTest.scenes().map { it[1] as String }
    assertTrue("ci sono scene NV", scenes.isNotEmpty())
    assertEquals("le scene NV senza causa nota", emptyList<String>(), scenes.filter { NotVerifiableVerdict.KnownCauses[it].isNullOrEmpty() })
  }
}
