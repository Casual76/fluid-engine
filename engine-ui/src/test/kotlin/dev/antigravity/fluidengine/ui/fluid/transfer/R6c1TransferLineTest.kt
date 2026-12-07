package dev.antigravity.fluidengine.ui.fluid.transfer

import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * R6 · W1 (Opus), difetto 5: la riga che corre nei «Trasferimenti» è fatta di pezzi interi (il nome dell'operazione, i
 * file, i byte, la velocità, il tempo che manca) che cedono in un ordine fisso quando la colonna è stretta; il numero
 * principale resta. I testi sono gli stessi delle frasi di TalkBack. La prova dei pixel sulla pagina vera è
 * `R6c1TransferRowsUiTest` nel sample. Con Robolectric per le ICU di Android, come [F8p33TransferOperationsTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R6c1TransferLineTest {
  private val labels = FluidTransferLabels()
  private lateinit var locale: Locale

  @Before fun italiano() {
    locale = Locale.getDefault()
    Locale.setDefault(Locale.ITALY)
  }

  @After fun ripristina() = Locale.setDefault(locale)

  private val extraction = FluidTransferItem("estrai", "Vacanze.zip", FluidTransferDirection.Extract, FluidTransferState.Running,
    50_400_000L, 120_000_000L, 2_100_000L, 17_000L, filesDone = 3, filesTotal = 12, canPause = false)
  private val download = FluidTransferItem("apk", "Pampa Notes 2.4", FluidTransferDirection.Download, FluidTransferState.Running,
    12_400_000L, 48_000_000L, 2_100_000L, 17_000L)

  @Test fun `un'estrazione che corre - il nome, i file, i byte, la velocita' e il tempo, gli stessi testi di TalkBack`() {
    val pieces = fluidTransferRunningPieces(extraction, labels)
    assertEquals(listOf("name", "files", "bytes", "speed", "left"), pieces.map { it.key })
    assertEquals(listOf("Estrazione · ", "3 di 12 file", "50,4\u00A0MB di 120\u00A0MB", "2,1\u00A0MB/s"), pieces.take(4).map { it.text })
    assertTrue(pieces[4].text, pieces[4].text.startsWith("ancora "))
    assertEquals("il numero principale sono i file", FluidTransferLinePiece.Main, pieces[1].rank)
    val phrases = fluidTransferPhrases(extraction, labels)
    assertEquals(phrases.amount, "${pieces[1].text} · ${pieces[2].text}")
    assertEquals(phrases.pace, "${pieces[3].text} · ${pieces[4].text}")
  }

  @Test fun `uno scaricamento che corre - i byte sono il numero principale, niente nome`() {
    val pieces = fluidTransferRunningPieces(download, labels)
    assertEquals(listOf("bytes", "speed", "left"), pieces.map { it.key })
    assertEquals(FluidTransferLinePiece.Main, pieces[0].rank)
    assertEquals(listOf(false, true, true), pieces.map { it.separated })
  }

  @Test fun `cedono interi il tempo, la velocita', i byte e il nome, il numero principale resta`() {
    // nome, file (principale), byte, velocità, tempo
    val widths = intArrayOf(200, 300, 350, 200, 220)
    val ranks = intArrayOf(3, FluidTransferLinePiece.Main, 2, 1, 0)
    assertArrayEquals(booleanArrayOf(true, true, true, true, true), fluidTransferLineFit(widths, ranks, 1_270))
    assertArrayEquals(booleanArrayOf(true, true, true, true, false), fluidTransferLineFit(widths, ranks, 1_100))
    assertArrayEquals(booleanArrayOf(true, true, true, false, false), fluidTransferLineFit(widths, ranks, 850))
    assertArrayEquals(booleanArrayOf(true, true, false, false, false), fluidTransferLineFit(widths, ranks, 641))
    assertArrayEquals(booleanArrayOf(false, true, false, false, false), fluidTransferLineFit(widths, ranks, 400))
    assertArrayEquals("anche se non ci sta, il principale resta (la riga ripiega sulla percentuale)",
      booleanArrayOf(false, true, false, false, false), fluidTransferLineFit(widths, ranks, 100))
  }
}
