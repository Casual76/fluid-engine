package dev.antigravity.fluidengine.sample

import android.content.res.Configuration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.lang.reflect.Modifier
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Solo le risorse dell'APK di debug della galleria aggiungono le traduzioni di prova. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class F8p119LabelsLanguagesTest {
  @get:Rule val compose = createComposeRule()

  @Test
  @Config(qualifiers = "pt")
  fun `le parole portoghesi dell'app entrano nelle liste di serie`() {
    val app = RuntimeEnvironment.getApplication()
    // Sulla base la chiave viene dalla risorsa di prova, con F8.119 dal modulo engine-ui.
    val id = app.resources.getIdentifier("fluid_label_scroll_to_top", "string", app.packageName)
    assertEquals("Voltar ao topo", app.getString(id))
    val words = readLabels()
    assertEquals("Voltar ao topo", words.scrollToTop)
    assertEquals("Atualizado em 10:00", words.sync.updatedOn("10:00"))
    assertEquals("Data e hora", words.dateTime.title)
    assertEquals("Pesquisar", words.search.search)
    assertEquals("Mês seguinte", words.calendar.nextMonth)
    assertEquals("Dismiss", words.notificationDismiss)
  }

  @Test
  @Config(qualifiers = "pt")
  fun `l'azione del titolo ha la descrizione portoghese per TalkBack`() {
    compose.setContent {
      FluidTheme(settings = EngineSettings(), systemBars = false) {
        FluidScreen(title = "Página") { items(20) { Text("Linha $it") } }
      }
    }
    compose.onNodeWithContentDescription("Voltar ao topo", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "fr")
  fun `il francese usa anche l'ordine degli argomenti deciso dall'app`() {
    val words = readLabels()
    assertEquals("2 sur 5 · Mars", words.sectionPosition("Mars", 2, 5))
    assertEquals("Date et heure", words.dateTime.title)
    assertEquals("Ouvrir avec l’application par défaut", words.viewer.frame.openInDefaultApp)
    assertEquals("0 page consultée", words.viewer.frame.pages(0))
    assertEquals("2 pages consultées", words.viewer.frame.pages(2))
    assertEquals("0 lines", words.viewer.frame.lines(0))
    assertEquals("Updating", words.sync.inProgress)
  }

  @Test
  @Config(qualifiers = "de")
  fun `senza traduzioni si usano tutte le parole inglesi`() {
    assertVocabularyEquals(FluidLabels.english(), readLabels())
  }

  @Test
  @Config(qualifiers = "it")
  fun `italiano identico campo per campo`() {
    val words = readLabels()
    assertVocabularyEquals(FluidLabels(), words)
    assertVocabularyEquals(FluidLabels().dateTime, words.dateTime)
  }

  @Test
  @Config(qualifiers = "en")
  fun `inglese identico campo per campo`() {
    val words = readLabels()
    assertVocabularyEquals(FluidLabels.english(), words)
    assertVocabularyEquals(FluidLabels.english().dateTime, words.dateTime)
  }

  @Test
  @Config(qualifiers = "pt")
  fun `le parole passate a mano hanno precedenza`() {
    val explicit = FluidLabels.english().copy(scrollToTop = "Azione dell'app", dateTimeTitle = "Orario dell'app")
    val words = readLabels(explicit)
    assertEquals("Azione dell'app", words.scrollToTop)
    assertEquals("Orario dell'app", words.dateTime.title)
    assertEquals("Updated on 10:00", words.sync.updatedOn("10:00"))
  }

  @Test
  @Config(qualifiers = "en")
  fun `cambiare la lingua del contesto aggiorna la parola gia composta`() {
    val tag = mutableStateOf("en")
    compose.setContent {
      val config = Configuration(LocalConfiguration.current).apply { setLocale(Locale.forLanguageTag(tag.value)) }
      val context = LocalContext.current.createConfigurationContext(config)
      CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides config) {
        Text(LocalFluidLabels.current.scrollToTop)
      }
    }
    compose.onNodeWithText("Back to top").assertIsDisplayed()
    compose.runOnIdle { tag.value = "pt" }
    compose.onNodeWithText("Voltar ao topo").assertIsDisplayed()
  }

  private fun readLabels(explicit: FluidLabels? = null): FluidLabels {
    lateinit var words: FluidLabels
    val read: @Composable () -> Unit = { words = LocalFluidLabels.current }
    compose.setContent {
      if (explicit == null) read() else CompositionLocalProvider(LocalFluidLabels provides explicit, content = read)
    }
    return compose.runOnIdle { words }
  }
}

internal fun assertVocabularyEquals(expected: Any, actual: Any, path: String = expected.javaClass.simpleName) {
  assertEquals(path, expected.javaClass, actual.javaClass)
  for (field in expected.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }) {
    field.isAccessible = true
    val name = "$path.${field.name}"
    val before = requireNotNull(field.get(expected))
    val after = requireNotNull(field.get(actual))
    when (before) {
      is String, is Number -> assertEquals(name, before, after)
      is Function<*> -> assertEquals(name, samples(field.name, before), samples(field.name, after as Function<*>))
      else -> assertVocabularyEquals(before, after, name)
    }
  }
}

@Suppress("UNCHECKED_CAST")
private fun samples(name: String, function: Function<*>): List<String> = when (name) {
  "sectionPosition", "sheet" -> (function as (String, Int, Int) -> String).let { format ->
    listOf(format("A&B", 1, 1), format("A&B", 2, 5))
  }
  "notUpdated", "updatedOn", "passwordMessageFor", "linkExternal" -> listOf((function as (String) -> String)("A&B"))
  "time" -> listOf((function as (String, String) -> String)("0:04", "1:30"))
  "outlineEntry" -> listOf((function as (String, Int) -> String)("A&B", 3))
  "lineRange" -> (function as (Int?) -> String).let { listOf(it(null), it(10)) }
  else -> when (function) {
    is Function1<*, *> -> listOf(-1, 0, 1, 2, 5, 12, 60).map(function as (Int) -> String)
    is Function2<*, *, *> -> listOf(1, 2, 12).map { first -> (function as (Int, Int) -> String)(first, 15) }
    else -> error("Aggiungere un esempio per $name")
  }
}
