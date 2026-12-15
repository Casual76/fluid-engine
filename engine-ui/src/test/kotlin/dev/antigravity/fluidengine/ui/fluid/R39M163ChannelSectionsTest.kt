package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.foundation.notify.FluidNotifyChannelInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * R39 · M-163 (Pampa Mail, ENG-F6-02), primo punto. Come i canali si raccolgono sotto l'intestazione del loro gruppo
 * nelle impostazioni delle notifiche: due account con canali omonimi non sembrano più doppioni.
 */
class R39M163ChannelSectionsTest {
  private fun channel(id: String, name: String, group: String?) = FluidNotifyChannelInfo(id, name, "descrizione di $id", group = group)

  private fun List<FluidNotifyChannelSection>.shape(): List<Pair<String?, List<String>>> = map { it.group to it.channels.map { c -> c.id } }

  @Test
  fun `senza gruppi c'e' una sola sezione senza nome, come prima`() {
    val sections = fluidNotifyChannelSections(listOf(channel("a", "Voti", null), channel("b", "Circolari", null)))
    assertEquals(listOf<Pair<String?, List<String>>>(null to listOf("a", "b")), sections.shape())
  }

  @Test
  fun `nessun canale, nessuna sezione`() {
    assertEquals(emptyList<FluidNotifyChannelSection>(), fluidNotifyChannelSections(emptyList()))
  }

  @Test
  fun `due account con canali omonimi hanno due sezioni, ognuna coi suoi canali`() {
    val sections = fluidNotifyChannelSections(
      listOf(
        channel("a:msg", "Messaggi", "Mario"), channel("a:agenda", "Agenda", "Mario"),
        channel("b:msg", "Messaggi", "Giulia"), channel("b:agenda", "Agenda", "Giulia"),
      ),
    )
    assertEquals(
      listOf<Pair<String?, List<String>>>("Mario" to listOf("a:msg", "a:agenda"), "Giulia" to listOf("b:msg", "b:agenda")),
      sections.shape(),
    )
  }

  @Test
  fun `i canali di un gruppo sparsi nella lista si raccolgono, nell'ordine dell'app`() {
    val sections = fluidNotifyChannelSections(
      listOf(channel("1", "Uno", "A"), channel("2", "Due", "B"), channel("3", "Tre", "A"), channel("4", "Quattro", "B")),
    )
    assertEquals(listOf<Pair<String?, List<String>>>("A" to listOf("1", "3"), "B" to listOf("2", "4")), sections.shape())
  }

  @Test
  fun `i canali senza gruppo vanno per primi, poi un gruppo alla volta nell'ordine in cui compaiono`() {
    val sections = fluidNotifyChannelSections(
      listOf(channel("g1", "Messaggi", "B"), channel("solo1", "Promemoria", null), channel("g2", "Agenda", "A"), channel("solo2", "Altro", null)),
    )
    assertEquals(
      listOf<Pair<String?, List<String>>>(null to listOf("solo1", "solo2"), "B" to listOf("g1"), "A" to listOf("g2")),
      sections.shape(),
    )
    assertNull(sections.first().group)
  }

  @Test
  fun `un nome di gruppo vuoto vale come nessun gruppo`() {
    val sections = fluidNotifyChannelSections(listOf(channel("a", "Voti", ""), channel("b", "Circolari", "  "), channel("c", "Posta", "Mario")))
    assertEquals(listOf<Pair<String?, List<String>>>(null to listOf("a", "b"), "Mario" to listOf("c")), sections.shape())
  }

  @Test
  fun `la chiave di una sezione e' stabile e quella senza gruppo e' quella di prima`() {
    val sections = fluidNotifyChannelSections(listOf(channel("a", "Voti", null), channel("b", "Posta", "Mario")))
    assertEquals(listOf("channels", "channels:Mario"), sections.map { it.key })
  }
}
