package dev.antigravity.fluidengine.aiui.chat

import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R5 · C3 · La riga di stato di Aria e l'intestazione del ragionamento:
 *
 * - **W3 Opus 1** (il maggiore): l'icona dell'app restava quella del primo strumento. Dopo «Controllo i voti» (l'icona di
 *   ClasseViva) Aria torna a pensare e la riga diceva «Frullo le idee…» ancora con l'icona della scuola, al posto della
 *   scintilla che pulsa; passando da Fluid Weather a Pampa Mail restava l'icona del meteo. Il contenitore di
 *   `produceState` non si azzera quando cambiano le chiavi, e il lavoro caricava l'icona solo se il valore era vuoto.
 * - **W3 Opus 5**: mentre Aria lavora la freccia del ragionamento stava sul bordo destro, a lavoro finito accanto al
 *   testo: nell'istante in cui finiva, correva da destra fino a «Ci ho lavorato 9 s». Come ChatGPT web, sta accanto al
 *   testo in tutti e due gli stati.
 *
 * Le icone delle app sono finte (un tondo del loro colore, dal `PackageManager` di Robolectric), come in
 * `R4StatoRigheTest` della galleria. Le catture (chiaro e scuro, formato telefono) vanno in `build/c3-catture/` (o nella
 * cartella della proprieta' `c3.catture`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class FluidAssistantStatusRowC3Test {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val mail = "dev.pampa.mail"
  private val school = "dev.antigravity.classevivaexpressive"
  private val weather = "dev.pampa.fluidweather"

  @Before fun apps() {
    val pm = shadowOf(compose.activity.packageManager)
    listOf(mail to 0xFF2F7DF6.toInt(), school to 0xFF2E9E62.toInt(), weather to 0xFFF29A1F.toInt()).forEach { (app, color) ->
      pm.setApplicationIcon(app, GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) })
    }
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private class Scene(val dark: Boolean, val content: @Composable () -> Unit)

  private var scene by mutableStateOf<Scene?>(null)
  private var started = false

  /** Mostra una scena nuova: `setContent` si chiama una volta sola per prova, a orologio fermo (il glifo pulsa). */
  private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
    scene = Scene(dark, content)
    if (!started) {
      started = true
      compose.mainClock.autoAdvance = false
      compose.setContent {
        val s = scene ?: return@setContent
        key(s) {
          FluidTheme(settings = EngineSettings(themeMode = if (s.dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
            Column(
              Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(16.dp).testTag("tavola"),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { s.content() }
          }
        }
      }
    }
    advance(200)
  }

  /** I pacchetti delle icone d'app disegnate sotto [tag] (non i glifi). */
  private fun icons(tag: String): List<String> = compose.onAllNodes(
    SemanticsMatcher.keyIsDefined(FluidAssistantStatusAppIcon) and hasAnyAncestor(hasTestTag(tag)),
    useUnmergedTree = true,
  ).fetchSemanticsNodes().map { it.config[FluidAssistantStatusAppIcon] }

  /** Le icone si caricano fuori dal filo principale: si aspettano a tempo vero, poi si guarda cosa c'e'. */
  private fun settle(tag: String, expected: List<String>): List<String> {
    repeat(300) {
      if (icons(tag) == expected) return icons(tag)
      advance(32)
      Thread.sleep(5)
    }
    return icons(tag)
  }

  private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun shownBounds(tag: String) = compose.onNode(
    SemanticsMatcher.keyIsDefined(FluidAssistantStatusShown) and hasAnyAncestor(hasTestTag(tag)),
    useUnmergedTree = true,
  ).fetchSemanticsNode().boundsInRoot

  private val think1 = AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(3), icon = AiStatusPhrases.IconThinking, title = "Capisco cosa pesa sulla media")
  private val grades = AiStatusStep(AiStatusPhrases.KindTool, "Controllo i voti", app = school, icon = "grades")
  private val think2 = AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(10), icon = AiStatusPhrases.IconThinking)
  private val forecast = AiStatusStep(AiStatusPhrases.KindTool, "Leggo il meteo", app = weather, icon = "weather")
  private val reading = AiStatusStep(AiStatusPhrases.KindTool, "Leggo la posta", app = mail, icon = "mail")

  @Test fun `l'icona segue il passo - torna il glifo quando Aria pensa, cambia con l'app dello strumento`() {
    var live by mutableStateOf(listOf(think1))
    show {
      FluidAssistantReasoning(live, working = true, headerModifier = Modifier.testTag("testata"))
      FluidAssistantStatusRow(live.last(), Modifier.testTag("riga"))
    }
    assertEquals(emptyList<String>(), settle("testata", emptyList()))
    live = live + grades
    assertEquals("lo strumento di ClasseViva ha la sua icona", listOf(school), settle("testata", listOf(school)))
    assertEquals(listOf(school), settle("riga", listOf(school)))
    live = live + think2
    assertEquals("Aria pensa di nuovo: il glifo, non l'icona della scuola", emptyList<String>(), settle("testata", emptyList()))
    assertEquals("anche la riga da sola", emptyList<String>(), settle("riga", emptyList()))
    live = live + forecast
    assertEquals(listOf(weather), settle("testata", listOf(weather)))
    live = live + reading
    assertEquals("da Fluid Weather a Pampa Mail: l'icona della posta", listOf(mail), settle("testata", listOf(mail)))
    assertEquals(listOf(mail), settle("riga", listOf(mail)))
  }

  @Test fun `la freccia sta accanto al testo anche mentre Aria lavora`() {
    var working by mutableStateOf(true)
    show {
      FluidAssistantReasoning(listOf(think1, grades), working = working, workMillis = if (working) null else 8_200, headerModifier = Modifier.testTag("testata"))
    }
    advance(400)
    val header = bounds("testata")
    val line = shownBounds("testata")
    // «Controllo i voti» e' corta: la riga abbraccia il testo, e la freccia viene subito dopo (non sul bordo destro).
    assertTrue("mentre lavora la riga occupa ${line.width} px su ${header.width}: la freccia sta sul bordo", line.width < header.width / 2)
    working = false
    advance(400)
    val done = shownBounds("testata")
    assertTrue("a lavoro finito la riga abbraccia «Ci ho lavorato 9 s»", done.width < header.width / 2)
  }

  // ---- Le catture ----------------------------------------------------------------------------------------------

  private val out by lazy { File(System.getProperty("c3.catture") ?: "build/c3-catture").also { it.mkdirs() } }

  private fun save(name: String) {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    val area: Rect = bounds("tavola")
    val l = area.left.roundToInt().coerceIn(0, image.width - 1)
    val t = area.top.roundToInt().coerceIn(0, image.height - 1)
    val crop = Bitmap.createBitmap(image, l, t, (area.right.roundToInt() - l).coerceIn(1, image.width - l), (area.bottom.roundToInt() - t).coerceIn(1, image.height - t))
    File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("C3 cattura ${File(out, "$name.png").absolutePath}")
  }

  @Composable
  private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)

  @Test fun `catture - l'icona dopo uno strumento, la freccia, due letture del meteo`() {
    for (dark in listOf(false, true)) {
      val tone = if (dark) "scuro" else "chiaro"
      var live by mutableStateOf(listOf(think1, grades))
      var row by mutableStateOf(forecast)
      show(dark) {
        Label("Aria torna a pensare dopo «Controllo i voti»")
        FluidAssistantReasoning(live, working = true, headerModifier = Modifier.testTag("testata"))
        Label("Da Fluid Weather a Pampa Mail")
        FluidAssistantStatusRow(row, Modifier.testTag("riga"))
      }
      settle("testata", listOf(school))
      settle("riga", listOf(weather))
      live = live + think2
      row = reading
      settle("riga", listOf(mail))
      advance(1_200)
      save("icona-dopo-strumento-$tone")
      show(dark) {
        Label("Mentre lavora")
        FluidAssistantReasoning(listOf(think1, grades), working = true, headerModifier = Modifier.testTag("testata"))
        Label("A lavoro finito")
        FluidAssistantReasoning(listOf(think1, grades), working = false, workMillis = 8_200, headerModifier = Modifier.testTag("finito"))
      }
      settle("testata", listOf(school))
      advance(1_200)
      save("freccia-$tone")
      // W3 Sol 5: due letture del meteo di fila, messe in fila come fa l'app (AiStatusStep.append), sequenza aperta.
      val twice = AiStatusStep.append(AiStatusStep.append(AiStatusStep.append(emptyList(), think1), forecast), forecast)
      show(dark) {
        Label("Due letture del meteo di fila")
        FluidAssistantReasoning(twice, working = false, workMillis = 4_000, modifier = Modifier.testTag("blocco"), initiallyExpanded = true)
      }
      settle("blocco", List(twice.count { it.app == weather }) { weather })
      advance(1_200)
      save("due-meteo-$tone")
    }
  }
}
