package dev.antigravity.fluidengine.map

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · punto 5 della review R36 · [fluidMapRasterTileUrlValid] rifiuta un'autorita' con due punti doppi.
 *
 * Il conto prendeva la porta dopo l'**ultimo** `:` e lasciava tutto il resto all'host: `host::80`, `a:b:80` e `host:80:90`
 * passavano perche' l'host diventava `host:`, `a:b` o `host:80`. Un host senza parentesi non puo' avere `:` (gli IPv6 si
 * scrivono fra parentesi quadre); l'indirizzo con i due punti in piu' non e' una tessera che MapLibre sappia aprire.
 */
class R37MapRasterAuthorityTest {

  @Test fun `due due punti nell'autorita' si rifiutano`() {
    for (url in listOf(
      "https://host::80/{z}/{x}/{y}.png",
      "https://a:b:80/{z}/{x}/{y}.png",
      "http://host:80:90/{z}/{x}/{y}.png",
      "https://host:443:/{z}/{x}/{y}.png",
      "https://::1/{z}/{x}/{y}.png",
      "https://utente:parola@host::80/{z}/{x}/{y}.png",
      "https://[::1]::80/{z}/{x}/{y}.png",
    )) {
      assertFalse(url, fluidMapRasterTileUrlValid(url))
    }
  }

  @Test fun `gli indirizzi giusti passano come prima`() {
    for (url in listOf(
      "https://tile.example.org/{z}/{x}/{y}.png",
      "https://tile.example.org:8443/{z}/{x}/{y}.png",
      "http://localhost:8080/{z}/{x}/{y}.png",
      "https://utente:parola@host:8080/{z}/{x}/{y}.png",
      "https://[::1]:8080/{z}/{x}/{y}.png",
      "https://[2001:db8::1]/{z}/{x}/{y}.png",
      "https://host:00443/{z}/{x}/{y}.png",
      "asset://tiles/{z}/{x}/{y}.png",
      "file:///sdcard/tiles/{z}/{x}/{y}.png",
      "mbtiles://tiles/mondo.mbtiles",
    )) {
      assertTrue(url, fluidMapRasterTileUrlValid(url))
    }
  }

  @Test fun `host vuoto, porta vuota, fuori misura o non numerica restano rifiutati`() {
    for (url in listOf(
      "https://:80/{z}/{x}/{y}.png",
      "https://host:/{z}/{x}/{y}.png",
      "https://host:0/{z}/{x}/{y}.png",
      "https://host:65536/{z}/{x}/{y}.png",
      "https://host:abc/{z}/{x}/{y}.png",
      "https://?q={z}",
    )) {
      assertFalse(url, fluidMapRasterTileUrlValid(url))
    }
  }
}
