package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.106 (D-90, M-109 di Pampa Mail) · Le regole pure dell'avviso in basso: quale avviso ci va, quanto sale sopra quello
 * che c'è già in basso, in quale colonna sta. I numeri sono px di una finestra di telefono 1080 × 2400 (densità 3, quindi
 * 8 dp = 24 px) e di un tablet 1280 × 800 a densità 1.
 */
class FluidNotificationPlacementTest {
  private val undo = FluidNotificationAction("Annulla") {}

  @Test fun `di serie un avviso con un'azione in linea va in basso`() {
    assertTrue(fluidNotificationAtBottom(FluidNotification("a", "", "Archiviata", inlineActions = listOf(undo))))
  }

  @Test fun `di serie un avviso che informa e basta resta in alto`() {
    assertFalse(fluidNotificationAtBottom(FluidNotification("a", "Posta", "Posta aggiornata")))
  }

  @Test fun `le azioni che si vedono solo a card aperta non lo spostano`() {
    assertFalse(fluidNotificationAtBottom(FluidNotification("a", "Posta", "Testo", actions = listOf(undo))))
  }

  @Test fun `la scelta esplicita vince sulle azioni`() {
    assertFalse(fluidNotificationAtBottom(FluidNotification("a", "", "Archiviata", inlineActions = listOf(undo), placement = FluidNotificationPlacement.Top)))
    assertTrue(fluidNotificationAtBottom(FluidNotification("a", "Posta", "Testo", placement = FluidNotificationPlacement.Bottom)))
  }

  @Test fun `i preset con un'azione vanno in basso, l'esito resta in alto`() {
    assertTrue(fluidNotificationAtBottom(FluidNotification.undo("Archiviata", seconds = 5, onUndo = {})))
    assertTrue(fluidNotificationAtBottom(FluidNotification.reminder(undo, "Promemoria")))
    assertFalse(fluidNotificationAtBottom(FluidNotification.result(true, "Inviata")))
  }

  @Test fun `le chiamate di prima compilano e hanno il posto automatico`() {
    val historic = FluidNotification("a", "Titolo", "Testo", FluidNotificationTone.Info, 2_000L, emptyList(), listOf(undo), "gruppo", null)
    assertEquals(FluidNotificationPlacement.Automatic, historic.placement)
    assertEquals(FluidNotificationPlacement.Bottom, historic.copy(placement = FluidNotificationPlacement.Bottom).placement)
  }

  // --- Quanto sale ----------------------------------------------------------------------------------------------------

  private val phoneTop = 0f
  private val phoneBottom = 2400f
  private val gap = 24f
  private val system = 48f // 16 dp sopra i tasti di sistema (zero qui)

  private fun room(vararg avoided: Rect, left: Float = 36f, right: Float = 1044f, systemRoom: Float = system) =
    fluidNotificationBottomRoom(phoneTop, phoneBottom, left, right, avoided.toList(), systemRoom, gap)

  @Test fun `senza niente in basso la card sta 16 dp sopra il fondo`() {
    assertEquals(system, room(), 0f)
  }

  @Test fun `con la pillola e il mini player la card sta 8 dp sopra di loro`() {
    // La pillola col mini player: 186 dp dal fondo (558 px), 48 px di margine.
    val pill = Rect(42f, 2400f - 48f - 558f, 1038f, 2400f - 48f)
    assertEquals(48f + 558f + gap, room(pill), 0f)
  }

  @Test fun `vince il pezzo più alto, e la tastiera se è più alta di tutti`() {
    val pill = Rect(42f, 2200f, 1038f, 2352f)
    val capsule = Rect(300f, 2000f, 780f, 2150f)
    assertEquals(400f + gap, room(pill, capsule), 0f)
    assertEquals(1000f, room(pill, capsule, systemRoom = 1000f), 0f)
  }

  @Test fun `un pezzo che non sta sotto la card in larghezza non conta`() {
    // Un tasto flottante a destra di una card stretta (tablet): la card non sale.
    val fab = Rect(1100f, 2100f, 1250f, 2250f)
    assertEquals(system, room(fab, left = 360f, right = 920f), 0f)
  }

  @Test fun `un pezzo nella metà alta, vuoto, sotto lo schermo o alto come la pagina non conta`() {
    val top = Rect(0f, 100f, 1080f, 300f)
    val empty = Rect(0f, 2200f, 0f, 2200f)
    val below = Rect(0f, 2400f, 1080f, 2500f)
    val wholePage = Rect(0f, 0f, 1080f, 2400f)
    assertEquals(system, room(top, empty, below, wholePage), 0f)
  }

  // --- In quale colonna -----------------------------------------------------------------------------------------------

  @Test fun `senza colonne la card usa la finestra intera`() {
    assertEquals(0 to 1280, fluidNotificationColumnSpan(emptyList(), 0f, 1280, 280))
  }

  @Test fun `con la barra laterale la card sta nella colonna del contenuto`() {
    val content = Rect(328f, 0f, 1280f, 800f)
    assertEquals(328 to 1280, fluidNotificationColumnSpan(listOf(content), 0f, 1280, 280))
  }

  @Test fun `due colonne si intersecano, e una colonna troppo stretta non vale`() {
    val outer = Rect(112f, 0f, 1280f, 800f)
    val inner = Rect(0f, 0f, 900f, 800f)
    assertEquals(112 to 900, fluidNotificationColumnSpan(listOf(outer, inner), 0f, 1280, 280))
    assertEquals(0 to 1280, fluidNotificationColumnSpan(listOf(Rect(1100f, 0f, 1280f, 800f)), 0f, 1280, 280))
  }

  @Test fun `la colonna si legge dal bordo dell'host`() {
    val content = Rect(428f, 0f, 1380f, 800f)
    assertEquals(328 to 1280, fluidNotificationColumnSpan(listOf(content), 100f, 1280, 280))
  }
}
