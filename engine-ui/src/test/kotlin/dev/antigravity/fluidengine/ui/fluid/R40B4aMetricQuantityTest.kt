package dev.antigravity.fluidengine.ui.fluid

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40-B4a · E7 · Prove pure su [isAnimatedMetricQuantity] e [animatedMetricQuantityValue]:
 * distingue le quantita' numeriche (interi, decimali, migliaia, percentuali, valute, unita', gradi)
 * da date, orari, versioni, IP, codici/identificativi e testo generico.
 */
class R40B4aMetricQuantityTest {

  @Test
  fun `accetta quantita' numeriche con segno, separatori, valute, percentuali e unita' brevi`() {
    val quantities = listOf(
      "0",
      "42",
      "-5",
      "+12",
      "−3",
      "12,5%",
      "12.5%",
      "92%",
      "+25%",
      "-4,2 %",
      "3,4 GB",
      "512 MB",
      "12 KB",
      "1,2 TB",
      "€ 18,90",
      "€18,90",
      "$1,240.50",
      "18,90 €",
      "EUR 120",
      "-€ 5,00",
      "€ -5,00",
      "+12°",
      "-3°C",
      "21,5 °C",
      "72°F",
      "1.240",
      "1,240",
      "1 240",
      "1.234.567",
      "1,234,567",
      "1.234,56",
      "1,234.56",
      "4,2K",
      "1,5M",
      "4,2T",
      "60 fps",
      "120 Hz",
      "45 ms",
      "12 min",
      "8,5 km/h",
      "42 elementi",
      "1,5x",
      "~42 ms",
    )
    for (sample in quantities) {
      assertTrue("attesa quantita' animabile per '$sample'", isAnimatedMetricQuantity(sample))
      assertNotNull("atteso valore numerico per '$sample'", animatedMetricQuantityValue(sample, Locale.ITALY))
    }
  }

  @Test
  fun `esclude date, orari, versioni, IP, codici, intervalli e testo generico`() {
    val nonQuantities = listOf(
      "",
      "   ",
      "Attivo",
      "Nessuno",
      "Spento",
      "21/12/2026",
      "2026-12-21",
      "21.12.2026",
      "21/12",
      "21 dic 2026",
      "21 dic",
      "3 mar",
      "12 Jan",
      "12 lunedì",
      "12 lunedi",
      "5 martedì",
      "3 mercoledì",
      "4 giovedì",
      "6 venerdì",
      "7 sabato",
      "8 domenica",
      "5 Monday",
      "2 Tuesday",
      "9 Wednesday",
      "1 Thursday",
      "3 Friday",
      "4 Saturday",
      "6 Sunday",
      "14:30",
      "14:30:05",
      "09:05",
      "9:00 AM",
      "9 AM",
      "12 PM",
      "v4.0.0",
      "v4.0",
      "V1.2",
      "1.2.0",
      "1.2.3",
      "3.1.3-beta.1",
      "192.168.1.1",
      "192.168.100.200",
      "10.0.0.1",
      "#42",
      "R40",
      "M-200",
      "E-215",
      "00123",
      "00100",
      "07",
      "Android 15",
      "API 35",
      "1st",
      "2nd",
      "12A",
      "123-456-7890",
      "+39 333 1234567",
      "10-20",
      "10–20",
      "3/12",
      "3 giorni fa",
      "1234 XYZ",
    )
    for (sample in nonQuantities) {
      assertFalse("NON deve animare '$sample'", isAnimatedMetricQuantity(sample))
      assertNull("valore deve essere null per '$sample'", animatedMetricQuantityValue(sample, Locale.ITALY))
    }
  }

  @Test
  fun `il verso del valore numerico gestisce separatori italiani, inglesi, segni e scale di unita'`() {
    val it = Locale.ITALY
    val us = Locale.US
    assertEquals(12.0, animatedMetricQuantityValue("12", it)!!, 1e-6)
    assertEquals(48.0, animatedMetricQuantityValue("48", it)!!, 1e-6)
    assertEquals(12.5, animatedMetricQuantityValue("12,5%", it)!!, 1e-6)
    assertEquals(1240.0, animatedMetricQuantityValue("1.240", it)!!, 1e-6)
    assertEquals(1240.0, animatedMetricQuantityValue("1,240", us)!!, 1e-6)
    assertEquals(1234.56, animatedMetricQuantityValue("1.234,56", it)!!, 1e-6)
    assertEquals(1234.56, animatedMetricQuantityValue("1,234.56", us)!!, 1e-6)
    assertEquals(-18.9, animatedMetricQuantityValue("-€ 18,90", it)!!, 1e-6)
    assertEquals(-18.9, animatedMetricQuantityValue("€ -18,90", it)!!, 1e-6)
    assertTrue(
      "1.000 deve risultare maggiore di 999 per scorrere verso l'alto",
      animatedMetricQuantityValue("1.000", it)!! > animatedMetricQuantityValue("999", it)!!,
    )
    assertTrue(
      "1,2 GB deve risultare maggiore di 950 MB per scorrere verso l'alto",
      animatedMetricQuantityValue("1,2 GB", it)!! > animatedMetricQuantityValue("950 MB", it)!!,
    )
    // R40-B4a giro 2: distinzione B (miliardi attaccato) vs B (byte spaziato), g (grammi) vs kg/mg, e rapporti con `/`.
    assertTrue(
      "1 KB deve risultare maggiore di 500 B (spaziato = byte)",
      animatedMetricQuantityValue("1 KB", it)!! > animatedMetricQuantityValue("500 B", it)!!,
    )
    assertTrue(
      "5B (attaccato = miliardi) deve risultare maggiore di 900M",
      animatedMetricQuantityValue("5B", it)!! > animatedMetricQuantityValue("900M", it)!!,
    )
    assertTrue(
      "1 kg deve risultare maggiore di 500 g (grammi, non giorni!)",
      animatedMetricQuantityValue("1 kg", it)!! > animatedMetricQuantityValue("500 g", it)!!,
    )
    assertTrue(
      "1 g deve risultare maggiore di 500 mg",
      animatedMetricQuantityValue("1 g", it)!! > animatedMetricQuantityValue("500 mg", it)!!,
    )
    assertTrue(
      "1 d (giorno) deve risultare maggiore di 12 h",
      animatedMetricQuantityValue("1 d", it)!! > animatedMetricQuantityValue("12 h", it)!!,
    )
    assertTrue(
      "1,2 GB/s deve risultare maggiore di 500 MB/s (scala al numeratore)",
      animatedMetricQuantityValue("1,2 GB/s", it)!! > animatedMetricQuantityValue("500 MB/s", it)!!,
    )
    assertTrue(
      "2 KB/s deve risultare maggiore di 500 B/s",
      animatedMetricQuantityValue("2 KB/s", it)!! > animatedMetricQuantityValue("500 B/s", it)!!,
    )
    // R40-B4a giro 3: distinzione case-sensitive mW (milliwatt) vs MW (megawatt) e denominatori mese/anno.
    val mw500 = animatedMetricQuantityValue("500 mW", it)!!
    val w1 = animatedMetricQuantityValue("1 W", it)!!
    val kw1 = animatedMetricQuantityValue("1 kW", it)!!
    val bigMw1 = animatedMetricQuantityValue("1 MW", it)!!
    assertTrue("500 mW ($mw500) < 1 W ($w1) < 1 kW ($kw1) < 1 MW ($bigMw1)", mw500 < w1 && w1 < kw1 && kw1 < bigMw1)
    assertTrue(
      "500 mHz < 1 Hz < 1 MHz",
      animatedMetricQuantityValue("500 mHz", it)!! < animatedMetricQuantityValue("1 Hz", it)!! &&
        animatedMetricQuantityValue("1 Hz", it)!! < animatedMetricQuantityValue("1 MHz", it)!!,
    )
    val perDay = animatedMetricQuantityValue("10 €/giorno", it)!!
    val perMonth = animatedMetricQuantityValue("10 €/mese", it)!!
    val perYear = animatedMetricQuantityValue("10 €/anno", it)!!
    assertTrue("10 €/giorno ($perDay) > 10 €/mese ($perMonth) > 10 €/anno ($perYear)", perDay > perMonth && perMonth > perYear)
    assertTrue(
      "10 €/month > 10 €/year",
      animatedMetricQuantityValue("10 €/month", it)!! > animatedMetricQuantityValue("10 €/year", it)!!,
    )
  }

  @Test
  fun `fluidChartEnterStart restituisce 1 con movimento ridotto, stampa o gia' riprodotto`() {
    assertEquals(0f, fluidChartEnterStart(reducedMotion = false, alreadyPlayed = false, printing = false), 0f)
    assertEquals(1f, fluidChartEnterStart(reducedMotion = true, alreadyPlayed = false, printing = false), 0f)
    assertEquals(1f, fluidChartEnterStart(reducedMotion = false, alreadyPlayed = true, printing = false), 0f)
    assertEquals(1f, fluidChartEnterStart(reducedMotion = false, alreadyPlayed = false, printing = true), 0f)
  }
}
