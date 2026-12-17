package dev.antigravity.fluidengine.sample

import android.content.res.Configuration
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.ui.fluid.FluidCalendar
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmSheet
import dev.antigravity.fluidengine.ui.fluid.FluidDateCapsule
import dev.antigravity.fluidengine.ui.fluid.FluidDateSelection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.lastSyncLabel
import dev.antigravity.fluidengine.viewer.FluidViewerErrorStrings
import dev.antigravity.fluidengine.viewer.archive.FluidArchiveFamily
import dev.antigravity.fluidengine.viewer.data.FluidDataFamily
import dev.antigravity.fluidengine.viewer.data.FluidDataTypeStrings
import dev.antigravity.fluidengine.viewer.graphics.FluidGraphicsStrings
import dev.antigravity.fluidengine.viewer.office.FluidOfficeStrings
import dev.antigravity.fluidengine.viewer.scene.FluidSceneStrings
import dev.antigravity.fluidengine.viewer.ocr.FluidLiveText
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfFamily
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfLicenses
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfLicensesEnglish
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfStrings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.53 · La lingua di ripiego è l'inglese (scelta di Alessio del 1/12/2026; M-63 e M-64 di Pampa Mail). Di serie le parole
 * che l'engine scrive in Kotlin seguono la lingua del telefono: italiano se è italiano, inglese in tutti gli altri casi, date
 * comprese; quelle che l'app passa vincono.
 *
 * Le prove usano solo API che c'erano già, così girano anche sulla base (c4a27e6 + F8.49): lì quelle col telefono in
 * francese, la ricreazione e la lingua dell'app in inglese cadono, perché le parole erano italiane per ogni lingua.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p53LanguageTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var seen: FluidLabels? = null
  private val day = LocalDate.of(2026, 11, 24)
  private val now = 1_795_000_000_000L
  private val threeDaysAgo = SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = now - 3 * 86_400_000L)

  /** Le liste globali dei visori tornano a «nessuna parola dell'app»: un'altra prova della stessa JVM può averle date. */
  @Before
  fun noWordsFromTheApp() {
    resetGlobal(FluidPdfStrings::class.java, "explicit")
    resetGlobal(FluidLiveText::class.java, "explicitStrings")
    resetGlobal(FluidViewerErrorStrings::class.java, "explicit")
    resetGlobal(FluidOfficeStrings::class.java, "explicit")
    resetGlobal(FluidGraphicsStrings::class.java, "explicit")
    resetGlobal(FluidSceneStrings::class.java, "explicit")
  }

  /** Mette a null il campo privato di una lista globale: sulla base non c'è, e la prova va avanti lo stesso. */
  private fun resetGlobal(owner: Class<*>, name: String) {
    val field = runCatching { owner.getDeclaredField(name) }.getOrNull() ?: return
    field.isAccessible = true
    val target = if (java.lang.reflect.Modifier.isStatic(field.modifiers)) null else owner.getField("INSTANCE").get(null)
    field.set(target, null)
  }

  /** Una pagina con le parole dell'engine: il calendario, la capsula della data e un foglio di conferma aperto. */
  @Composable
  private fun Screen(confirmLabel: String? = null, cancelLabel: String? = null) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          seen = LocalFluidLabels.current
          Column {
            FluidDateCapsule(selection = FluidDateSelection.Single(day), onSelectionChange = {})
            FluidCalendar(selection = FluidDateSelection.Single(day), onSelectionChange = {})
          }
          if (confirmLabel != null && cancelLabel != null) {
            FluidConfirmSheet(
              visible = true, onDismissRequest = {}, title = "Titolo", onConfirm = {},
              confirmLabel = confirmLabel, cancelLabel = cancelLabel,
            )
          } else {
            FluidConfirmSheet(visible = true, onDismissRequest = {}, title = "Titolo", onConfirm = {})
          }
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun englishDate(): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.ENGLISH).format(day)

  @Test
  @Config(qualifiers = "fr-rFR")
  fun `telefono in francese - le parole dell'engine sono inglesi, date comprese`() {
    compose.setContent { Screen() }
    compose.waitForIdle()
    val labels = seen!!
    assertEquals("Back", labels.back)
    assertEquals("Close", labels.close)
    assertEquals(FluidLabels.english().sync.retry, labels.sync.retry)
    assertEquals(FluidLabels.english().viewer.frame.share, labels.viewer.frame.share)
    // Il foglio di conferma senza parole sue (M-63): prima «Conferma» e «Annulla» in ogni lingua.
    compose.onNodeWithText("Confirm", useUnmergedTree = true).assertExists()
    compose.onNodeWithText("Cancel", useUnmergedTree = true).assertExists()
    // Il calendario: le frecce del mese, e la data della capsula scritta in inglese («Nov 24, 2026», non «24 nov. 2026»).
    compose.onNodeWithContentDescription("Previous month", useUnmergedTree = true).assertExists()
    compose.onNodeWithText(englishDate(), useUnmergedTree = true).assertExists()
  }

  @Test
  @Config(qualifiers = "fr-rFR")
  fun `telefono in francese - sincronizzazione e visori senza righe all'avvio`() {
    // La data dell'ultimo sync dopo il primo giorno (M-63): prima «dd/MM HH:mm» anche in inglese.
    val expected = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(Locale.ENGLISH)
      .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(threeDaysAgo.lastSuccessfulSyncEpochMillis!!))
    assertEquals("Updated on $expected", threeDaysAgo.lastSyncLabel(now))
    assertEquals("Never updated", SyncStatus(state = SyncState.IDLE).lastSyncLabel(now))
    // Le liste globali dei visori, senza le righe all'avvio di F8.49.
    assertEquals(FluidPdfStrings.english().cannotOpen, FluidPdfStrings.current.cannotOpen)
    assertEquals("PDF Document", FluidPdfFamily().types.single().label)
    assertEquals("Live Text", FluidLiveText.strings.liveText)
    assertEquals("Archive", FluidArchiveFamily().strings.root)
    assertEquals("ZIP archive", FluidArchiveFamily().types.first().label)
    // Le liste di F8.52: gli errori dei visori, Office, grafica, 3D, i nomi dei tipi dei dati e le licenze.
    assertEquals(FluidViewerErrorStrings.english().notOpened("x"), FluidViewerErrorStrings.current.notOpened("x"))
    assertEquals(FluidOfficeStrings.english().word, FluidOfficeStrings.current.word)
    assertEquals(FluidGraphicsStrings.english().preview, FluidGraphicsStrings.current.preview)
    assertEquals(FluidSceneStrings.english().format, FluidSceneStrings.current.format)
    assertEquals(FluidDataTypeStrings.english().csv, FluidDataFamily().types.first { it.id == FluidDataFamily.Csv }.label)
    assertEquals(FluidPdfLicensesEnglish, FluidPdfLicenses)
  }

  @Test
  @Config(qualifiers = "it-rIT")
  fun `telefono in italiano - le parole restano italiane come oggi`() {
    compose.setContent { Screen() }
    compose.waitForIdle()
    val labels = seen!!
    assertVocabularyEquals(FluidLabels(), labels)
    compose.onNodeWithText("Conferma", useUnmergedTree = true).assertExists()
    compose.onNodeWithText("Annulla", useUnmergedTree = true).assertExists()
    compose.onNodeWithContentDescription("Mese precedente", useUnmergedTree = true).assertExists()
    val italianDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.ITALY).format(day)
    compose.onNodeWithText(italianDate, useUnmergedTree = true).assertExists()
    val expected = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault())
      .format(Instant.ofEpochMilli(threeDaysAgo.lastSuccessfulSyncEpochMillis!!))
    assertEquals("Aggiornato il $expected", threeDaysAgo.lastSyncLabel(now))
    assertEquals("Documento PDF", FluidPdfFamily().types.single().label)
    assertEquals("Leggi testo", FluidLiveText.strings.liveText)
    assertEquals("Archivio", FluidArchiveFamily().strings.root)
    assertEquals(FluidOfficeStrings().word, FluidOfficeStrings.current.word)
    assertEquals(FluidDataTypeStrings().csv, FluidDataFamily().types.first { it.id == FluidDataFamily.Csv }.label)
  }

  @Test
  @Config(qualifiers = "it-rIT")
  fun `telefono in italiano - le parole passate dall'app vincono`() {
    compose.setContent {
      CompositionLocalProvider(LocalFluidLabels provides FluidLabels.english()) {
        Screen(confirmLabel = "Elimina dal telefono", cancelLabel = "Lascia stare")
      }
    }
    compose.waitForIdle()
    assertEquals("Back", seen!!.back)
    compose.onNodeWithText("Elimina dal telefono", useUnmergedTree = true).assertExists()
    compose.onNodeWithText("Lascia stare", useUnmergedTree = true).assertExists()
    // Il calendario prende le parole dall'app anche lui (prima le sceglieva dalla Locale).
    compose.onNodeWithContentDescription("Previous month", useUnmergedTree = true).assertExists()
    // Le liste globali dei visori: quelle date dall'app all'avvio restano.
    val own = FluidPdfStrings(documentType = "PDF di Alessio")
    FluidPdfStrings.current = own
    try {
      assertEquals("PDF di Alessio", FluidPdfFamily().types.single().label)
    } finally {
      resetGlobal(FluidPdfStrings::class.java, "explicit")
    }
  }

  @Test
  @Config(qualifiers = "it-rIT")
  fun `cambio di lingua con la ricreazione - da italiano a inglese`() {
    val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    var labels: FluidLabels? = null
    controller.get().setContent { labels = LocalFluidLabels.current }
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals("Indietro", labels!!.back)

    // La lingua cambia mentre l'app è aperta: Android ricrea l'attività, che rimette il suo contenuto in onCreate.
    RuntimeEnvironment.setQualifiers("fr-rFR")
    controller.recreate()
    labels = null
    controller.get().setContent { labels = LocalFluidLabels.current }
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals("Back", labels!!.back)
    controller.pause().stop().destroy()
  }

  @Test
  @Config(qualifiers = "it-rIT")
  fun `la lingua dell'app conta - inglese su un telefono italiano`() {
    // `setApplicationLocales` cambia la configurazione del Context dell'app: qui la si dà a mano, perché Robolectric non
    // applica la lingua dell'app. Le parole seguono le risorse del Context, non la lingua del sistema.
    compose.setContent {
      val base = LocalContext.current
      val configuration = LocalConfiguration.current
      val english = remember(base, configuration) {
        base.createConfigurationContext(Configuration(configuration).apply { setLocales(LocaleList(Locale.US)) })
      }
      CompositionLocalProvider(LocalContext provides english) { seen = LocalFluidLabels.current }
    }
    compose.waitForIdle()
    assertEquals("Back", seen!!.back)
  }

  @Test
  @Config(qualifiers = "fr-rFR")
  fun `la lingua dell'app conta - italiano su un telefono francese`() {
    compose.setContent {
      val base = LocalContext.current
      val configuration = LocalConfiguration.current
      val italian = remember(base, configuration) {
        base.createConfigurationContext(Configuration(configuration).apply { setLocales(LocaleList(Locale.ITALY)) })
      }
      CompositionLocalProvider(LocalContext provides italian) { seen = LocalFluidLabels.current }
    }
    compose.waitForIdle()
    assertEquals("Indietro", seen!!.back)
    assertVocabularyEquals(FluidLabels(), seen!!)
  }
}
