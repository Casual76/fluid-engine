package dev.antigravity.fluidengine.feedback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.98 · Le parole di «Segnala un problema» e il nome di una sezione dell'app dalle risorse Android, la riga «Aspetto» e
 * le maiuscole. Qui le «risorse dell'app» sono tre stringhe di sistema, che Android ha in tutte le lingue; il foglio
 * intero con le risorse di un'app è in `F8p98FeedbackLanguagesUiTest` (sample).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-night", fontScale = 2f)
class F8p98FeedbackWordsTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val config = FluidFeedbackConfig("Pampa Notes")

  @After
  fun tearDown() {
    FluidReportSections.clear()
  }

  private fun collected(): FluidFeedbackInfo =
    FluidFeedbackInfo.collect(context, config, diagnostics = null, locale = Locale.GERMANY)

  @Test
  fun `le voci con un id vengono dalle risorse nella lingua, le altre restano di serie`() {
    val ids = FluidFeedbackLabelResources(title = android.R.string.copy, sends = android.R.string.paste)
    val words = FluidFeedbackLabels.fromResources(context, ids)
    assertEquals(context.getString(android.R.string.copy), words.title)
    assertEquals(context.getString(android.R.string.paste), words.sends)
    assertNotEquals("il sistema è in tedesco", "Copy", words.title)
    // Il tedesco l'engine non ce l'ha: le voci senza id restano in inglese.
    assertEquals(FluidFeedbackLabels.english().whatsWrong, words.whatsWrong)
    assertEquals(FluidFeedbackLabels.english().sendsCrashes(3), words.sendsCrashes(3))
    assertEquals("de", words.locale?.language)
  }

  @Test
  fun `senza id le parole sono quelle di serie`() {
    val words = FluidFeedbackLabels.fromResources(context, FluidFeedbackLabelResources(), FluidFeedbackLabels())
    assertEquals(FluidFeedbackLabels().title, words.title)
    assertEquals(FluidFeedbackLabels().sendsLog(2), words.sendsLog(2))
    assertEquals(FluidFeedbackLabels().issueCredit("", "Pampa Notes"), words.issueCredit("", "Pampa Notes"))
    assertNull(words.locale)
  }

  @Test
  fun `il nome di una sezione con titleRes e' nella lingua di chi segnala, e la funzione aspetta l'invio`() = runBlocking<Unit> {
    val calls = AtomicInteger()
    FluidReportSections.add("soloist", titleRes = android.R.string.copy) { "avvio ${calls.incrementAndGet()}" }
    val name = context.getString(android.R.string.copy)
    val info = collected()
    assertEquals(name, info.appSections.single().title)
    assertEquals(0, calls.get())
    val draft = FluidFeedbackDraft(description = "Geht nicht")
    val sent = info.collectAppSections(draft)
    assertEquals(name, sent.appSections.single().title)
    assertEquals("avvio 1", sent.appSections.single().text)
    assertTrue(FluidFeedbackFile.readme(draft, sent).contains(name.uppercase(Locale.GERMANY), ignoreCase = true))
    assertTrue(FluidFeedbackFile.json(draft, sent, withScreenshot = false).contains(name))
  }

  @Test
  fun `la riga Aspetto e' nelle parole del rapporto e nel JSON resta com'era`() {
    val info = collected()
    assertEquals("dark · text 200%", info.appearance)
    assertEquals("scuro · testo 200%", info.deviceRows(FluidFeedbackLabels()).last().second)
    val own = FluidFeedbackLabels.english().copy(appearanceValue = { dark, percent -> "dunkel=$dark $percent" })
    assertEquals("dunkel=true 200", info.deviceRows(own).last().second)
    val json = FluidFeedbackFile.json(FluidFeedbackDraft(description = "x"), info, withScreenshot = false)
    assertTrue(Json.parseToJsonElement(json).jsonObject.toString().contains("dark · text 200%"))
  }

  @Test
  fun `in turco le parole dell'app vogliono la i col punto, quelle dell'engine no`() {
    val turkish = Locale.forLanguageTag("tr")
    assertEquals("GÖNDERİLECEKLER", feedbackCaps("Gönderilecekler", turkish))
    assertEquals("SCREENSHOT", feedbackCaps(FluidFeedbackLabels.of(FluidLanguage.English).screenshot, turkish))
    assertEquals("COSA PARTE", feedbackCaps(FluidFeedbackLabels.of(FluidLanguage.Italian).sends, turkish))
  }
}
