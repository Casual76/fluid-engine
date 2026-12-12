package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantReasoning
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantReasoningOpen
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantStatusAppIcon
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantStatusRow
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantStatusShown
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * R4 · Le righe di stato di PampAI nell'app che chiede, con le scelte di Alessio del 27/11/2026:
 * - la riga chiusa ([FluidAssistantStatusRow]) e' una riga sola, troncata coi puntini, che non scorre;
 * - al tocco si apre il ragionamento intero ([FluidAssistantReasoning]): i riassunti come paragrafi, i passi brevi e gli
 *   strumenti con l'icona, in ordine; a lavoro finito l'intestazione dice «Ci ho lavorato …» (scelta del 28/11: Aria
 *   parla in prima persona) e si riapre;
 * - il blocco aperto non sposta la risposta sotto in modo strano: la risposta resta attaccata al blocco, scende e risale
 *   senza salti, e torna esattamente dov'era.
 *
 * Le catture (chiaro e scuro) finiscono in `sample/build/r4-pampai-stato/`. **Prima**: la riga della galleria prima della
 * R4 (icona della scuola o la stellina, 18 dp, poi il testo), con le righe che l'ospite della base mandava davvero per le
 * cinque frasi della prova rossa (`AiAssistR4StatoTest`, sul commit «base R5»). **Dopo**: le stesse cinque, con le
 * frasi che sceglie l'ospite della R4 (`AiStatusPhrases.fromLine` e `tool`, le stesse funzioni), e il ragionamento
 * aperto. Le icone delle app sono finte (un tondo del loro colore, dal `PackageManager` di Robolectric): sul telefono c'e'
 * quella vera di Pampa Mail, Fluid Weather, ClasseViva.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R4StatoRigheTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /**
   * Le app Pampa delle righe, con un'icona finta del loro colore: in Robolectric l'icona adattiva vera della galleria non si
   * disegna (la maschera del sistema manca), quindi le icone le da' il `PackageManager` finto.
   */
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

  /** Una scena della tavola: il tema, «Riduci movimento» e le righe. */
  private class Scene(val dark: Boolean, val reduced: Boolean, val content: @Composable () -> Unit)

  private var scene by mutableStateOf<Scene?>(null)
  private var started = false

  /** Mostra una scena nuova (lo stato di quella prima si butta): `setContent` si chiama una volta sola per prova. */
  private fun show(dark: Boolean = false, reduced: Boolean = false, content: @Composable () -> Unit) {
    scene = Scene(dark, reduced, content)
    if (!started) {
      started = true
      compose.mainClock.autoAdvance = false
      compose.setContent {
        val s = scene ?: return@setContent
        key(s) {
          FluidTheme(settings = EngineSettings(themeMode = if (s.dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
            CompositionLocalProvider(LocalFluidMotionPolicy provides if (s.reduced) FluidMotionPolicy(0f) else FluidMotionPolicy.Default) {
              Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(16.dp).testTag("tavola"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) { s.content() }
            }
          }
        }
      }
    }
    advance(200)
  }

  /** La finestra intera, poi il pezzo [area] (in pixel). */
  private fun pixels(area: Rect? = null): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    area ?: return image
    val l = area.left.roundToInt().coerceIn(0, image.width - 1)
    val t = area.top.roundToInt().coerceIn(0, image.height - 1)
    return Bitmap.createBitmap(image, l, t, (area.right.roundToInt() - l).coerceIn(1, image.width - l), (area.bottom.roundToInt() - t).coerceIn(1, image.height - t))
  }

  private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun save(name: String) {
    val dir = File("build/r4-pampai-stato").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { pixels(bounds("tavola")).compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun same(a: Bitmap, b: Bitmap): Boolean = a.width == b.width && a.height == b.height &&
    (0 until a.height).all { y -> (0 until a.width).all { x -> a.getPixel(x, y) == b.getPixel(x, y) } }

  /** Le icone d'app disegnate (non i glifi): si caricano fuori dal filo principale, quindi si aspettano a tempo vero. */
  private fun appIcons(): List<String> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(FluidAssistantStatusAppIcon), useUnmergedTree = true)
    .fetchSemanticsNodes().map { it.config[FluidAssistantStatusAppIcon] }

  private fun waitForIcons(count: Int) {
    repeat(400) {
      if (appIcons().size >= count) return
      advance(32)
      Thread.sleep(5)
    }
  }

  private fun open(): Boolean = compose.onAllNodes(SemanticsMatcher.keyIsDefined(FluidAssistantReasoningOpen), useUnmergedTree = true)
    .fetchSemanticsNodes().isNotEmpty()

  /** I testi della sequenza aperta, in ordine. */
  private fun sequence(): List<String> = compose.onAllNodes(
    SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and hasAnyAncestor(SemanticsMatcher.keyIsDefined(FluidAssistantReasoningOpen)),
    useUnmergedTree = true,
  ).fetchSemanticsNodes().map { n -> n.config[SemanticsProperties.Text].joinToString { it.text } }

  private fun tap(tag: String) {
    compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
    Snapshot.sendApplyNotifications()
    advance(16)
  }

  /** Le cinque righe della prova rossa: cio' che l'esecutore scriveva, e se c'era l'app. */
  private val inputs = listOf(
    "Scrivo a Gemma Rossi" to true,
    "Leggo la mail di Claude Martin" to true,
    "Apro il calendario di Kimi" to false,
    "Cerco gemmazione nel libro" to false,
    "Chiedo a llama-3.1-8b-instant su Groq" to false,
  )

  /** Cio' che l'ospite della base mandava per [inputs] (letto dalla prova rossa sul commit «base R5»). */
  private val before = listOf(
    "Scrivo a [modello] Rossi",
    "Leggo la mail di [modello] Martin",
    "Apro il calendario di [modello]",
    "Cerco [modello] nel libro",
    "Chiedo a [modello] su [modello]",
  )

  /** Il riassunto del ragionamento del PampAI finto, a pezzi come lo manda l'ospite. */
  private val thought = AiStatusPhrases.thought(
    "**Capisco cosa pesa sulla media**\n\nIl voto della pagina ha peso pieno: devo vedere gli altri voti del " +
      "quadrimestre e quanto servirebbe alla verifica di recupero per tornare sopra il 7.",
  )!!

  private val thinking = AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(3), icon = AiStatusPhrases.IconThinking)

  /** Una sequenza come quella della galleria: ragionamento col riassunto, strumento, ragionamento senza, strumento fuori catalogo. */
  private fun steps(): List<AiStatusStep> = listOf(
    thinking.copy(title = thought.title, text = thought.text),
    AiStatusStep(AiStatusPhrases.KindTool, "Controllo i voti", app = school, icon = "grades"),
    AiStatusStep(AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(10), icon = AiStatusPhrases.IconThinking),
    AiStatusStep(AiStatusPhrases.KindTool, AiStatusPhrases.tool("motore_stato", hasApp = true, appName = "Fluid Weather").line, icon = AiStatusPhrases.IconTool),
  )

  /** La riga della galleria prima della R4, com'era in `F9p1AnswerCard`. */
  @Composable
  private fun OldRow(line: String, app: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      FluidIcon(if (app) FluidIcons.School else FluidIcons.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }

  @Composable
  private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)

  @Composable
  private fun NewRows() {
    inputs.forEachIndexed { i, (line, app) ->
      val p = AiStatusPhrases.fromLine(line, hasApp = app, seed = i, appName = if (app) "Pampa Mail" else null)
      FluidAssistantStatusRow(AiStatusStep(p.kind, p.line, app = if (app) mail else null, icon = p.icon), Modifier.testTag("riga-$i"))
    }
    val forecast = AiStatusPhrases.tool("meteo_previsioni")
    FluidAssistantStatusRow(AiStatusStep(forecast.kind, forecast.line, app = weather, icon = forecast.icon))
    FluidAssistantStatusRow(thinking.copy(title = thought.title, text = thought.text))
  }

  @Composable
  private fun Answer() = Text(
    "Nella pagina c'è un 5½ con peso pieno: la media scende di circa tre decimi.",
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.testTag("risposta"),
  )

  @Test fun `catture - prima e dopo, la riga e il ragionamento aperto, in chiaro e in scuro`() {
    for (dark in listOf(false, true)) {
      val side = if (dark) "scuro" else "chiaro"
      show(dark) {
        Label("Prima (base R5)")
        inputs.forEachIndexed { i, (_, app) -> OldRow(before[i], app) }
      }
      advance(400)
      save("prima-$side")
      show(dark) {
        Label("Dopo (R4)")
        NewRows()
      }
      waitForIcons(3) // due righe di Pampa Mail e una di Fluid Weather
      advance(1_200)
      save("dopo-$side")
      show(dark) {
        FluidAssistantReasoning(steps(), working = false, workMillis = 8_200, headerModifier = Modifier.testTag("testata"))
        Answer()
      }
      advance(400)
      save("ragionamento-chiuso-$side")
      tap("testata")
      waitForIcons(1)
      advance(1_200)
      save("ragionamento-aperto-$side")
    }
  }

  @Test fun `l'icona dell'app accanto alla frase, il glifo dell'ambito senza app`() {
    show {
      FluidAssistantStatusRow(AiStatusStep(AiStatusPhrases.KindTool, "Leggo il meteo", app = weather, icon = "weather"))
      FluidAssistantStatusRow(AiStatusStep(AiStatusPhrases.KindTool, "Leggo il meteo", icon = "weather"))
      FluidAssistantStatusRow(AiStatusStep(AiStatusPhrases.KindTool, "Leggo il meteo", app = "dev.pampa.app.che.non.esiste", icon = "weather"))
    }
    waitForIcons(1)
    advance(400)
    assertEquals("solo la riga con un'app visibile ha la sua icona", listOf(weather), appIcons())
  }

  @Test fun `la riga chiusa - una riga sola, troncata coi puntini, ferma`() {
    val long = thinking.copy(text = "Confronto il cinque e mezzo con la media degli altri voti del quadrimestre e calcolo cosa servirebbe alla verifica di recupero")
    show {
      FluidAssistantStatusRow(AiStatusStep(AiStatusPhrases.KindTool, "Controllo i voti", icon = "grades"), Modifier.testTag("corta"))
      FluidAssistantStatusRow(long, Modifier.testTag("lunga"))
    }
    advance(600)
    assertEquals("la riga col riassunto e' alta quanto quella corta", bounds("corta").height, bounds("lunga").height, 2f)
    // Il testo della riga (senza il glifo, che pulsa mentre pensa) non si muove: niente scorrimento.
    val text = compose.onNode(SemanticsMatcher.keyIsDefined(FluidAssistantStatusShown) and hasAnyAncestor(hasTestTag("lunga")), useUnmergedTree = true)
      .fetchSemanticsNode()
    assertTrue("mostra l'inizio del riassunto: ${text.config[FluidAssistantStatusShown]}", long.text!!.startsWith(text.config[FluidAssistantStatusShown].removeSuffix("…")))
    val start = pixels(text.boundsInRoot)
    advance(6_000)
    assertTrue("la riga resta ferma", same(start, pixels(text.boundsInRoot)))
  }

  @Test fun `il ragionamento - si apre al tocco, la sequenza in ordine, si richiude, finito dice Ci ho lavorato`() {
    show {
      FluidAssistantReasoning(steps(), working = false, workMillis = 8_200, headerModifier = Modifier.testTag("testata"))
    }
    advance(400)
    val header = compose.onNodeWithTag("testata", useUnmergedTree = true).fetchSemanticsNode()
    // R4 · scelte del 28/11: Aria parla in prima persona, sullo schermo e per TalkBack.
    assertEquals(listOf("Ci ho lavorato 9 s"), header.config.getOrNull(SemanticsProperties.ContentDescription))
    val shown = compose.onNode(SemanticsMatcher.keyIsDefined(FluidAssistantStatusShown) and hasAnyAncestor(hasTestTag("testata")), useUnmergedTree = true)
      .fetchSemanticsNode().config[FluidAssistantStatusShown]
    assertEquals("Ci ho lavorato 9 s", shown)
    assertEquals("Chiuso", header.config.getOrNull(SemanticsProperties.StateDescription))
    assertEquals(Role.Button, header.config.getOrNull(SemanticsProperties.Role))
    assertEquals("Mostra il ragionamento", header.config.getOrNull(SemanticsActions.OnClick)?.label)
    assertFalse(open())
    tap("testata")
    advance(800)
    assertTrue(open())
    assertEquals(
      listOf(thought.title, thought.text, "Ho controllato i voti", "Ho spremuto le meningi", "Ho usato Fluid Weather"),
      sequence(),
    )
    assertEquals("Aperto", stateOf("testata"))
    tap("testata")
    assertEquals("Chiuso", stateOf("testata"))
    advance(2_000) // la sequenza resta finche' l'uscita non e' finita
    assertFalse("chiuso, la sequenza non c'e' piu'", open())
  }

  private fun stateOf(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

  @Test fun `durante il lavoro l'intestazione e' il passo in corso, e la sequenza aperta cresce`() {
    var live by mutableStateOf(steps().take(1))
    show {
      FluidAssistantReasoning(live, working = true, headerModifier = Modifier.testTag("testata"))
    }
    advance(400)
    fun shown() = compose.onNode(SemanticsMatcher.keyIsDefined(FluidAssistantStatusShown) and hasAnyAncestor(hasTestTag("testata")), useUnmergedTree = true)
      .fetchSemanticsNode().config[FluidAssistantStatusShown]
    assertEquals("la riga chiusa mostra il titolo del riassunto", thought.title, shown())
    tap("testata")
    advance(600)
    assertEquals(2, sequence().size)
    live = steps().take(2)
    advance(600)
    assertEquals("Controllo i voti", shown())
    assertEquals(3, sequence().size)
    live = steps()
    advance(600)
    assertEquals(listOf(thought.title, thought.text, "Controllo i voti", AiStatusPhrases.thinking(10), "Uso Fluid Weather"), sequence())
  }

  @Test fun `a risposta finita si richiude da sola e dice Ci ho lavorato, poi si riapre`() {
    var working by mutableStateOf(true)
    show {
      FluidAssistantReasoning(steps(), working = working, workMillis = if (working) null else 65_000, headerModifier = Modifier.testTag("testata"))
    }
    advance(400)
    tap("testata")
    advance(600)
    assertTrue(open())
    working = false
    advance(200)
    assertEquals("a risposta finita si richiude", "Chiuso", stateOf("testata"))
    advance(2_000)
    assertFalse("e la sequenza esce", open())
    val header = compose.onNodeWithTag("testata", useUnmergedTree = true).fetchSemanticsNode()
    assertEquals(listOf("Ci ho lavorato 1 min 5 s"), header.config.getOrNull(SemanticsProperties.ContentDescription))
    tap("testata")
    advance(800)
    assertTrue("e si riapre", open())
  }

  /**
   * La risposta sotto il blocco: a ogni fotogramma resta attaccata al blocco (la stessa distanza, mai sopra), scende
   * mentre si apre e mentre arrivano i passi, risale mentre si chiude, sempre in una direzione sola, e torna esattamente
   * dov'era.
   */
  @Test fun `il blocco aperto non sposta la risposta in modo strano`() {
    var live by mutableStateOf(steps().take(2))
    show {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidAssistantReasoning(live, working = true, headerModifier = Modifier.testTag("testata"), modifier = Modifier.testTag("blocco"))
        Answer()
      }
    }
    advance(400)
    val gap = with(compose.density) { 8.dp.toPx() }
    val rest = bounds("risposta").top
    fun check(phase: String, frames: Int, direction: Int) {
      var previous = bounds("risposta").top
      repeat(frames) {
        advance(16)
        val block = bounds("blocco")
        val answer = bounds("risposta")
        assertTrue("$phase: la risposta si stacca o sale sul blocco (${answer.top} contro ${block.bottom})", abs(answer.top - block.bottom - gap) <= 1.5f)
        val step = answer.top - previous
        assertTrue("$phase: la risposta torna indietro ($previous -> ${answer.top})", step * direction >= -1f)
        previous = answer.top
      }
    }
    tap("testata")
    check("apertura", 50, +1)
    val opened = bounds("risposta").top
    assertTrue("aperta, la risposta e' scesa: $rest -> $opened", opened > rest + 20)
    live = steps()
    check("passi nuovi", 50, +1)
    assertTrue("coi passi nuovi la risposta scende ancora", bounds("risposta").top > opened)
    tap("testata")
    check("chiusura", 50, -1)
    assertEquals("chiusa, la risposta torna dov'era", rest, bounds("risposta").top, 1f)
  }

  @Test fun `con Riduci movimento il blocco si apre e si chiude fermo`() {
    show(reduced = true) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidAssistantReasoning(steps(), working = false, workMillis = 3_000, headerModifier = Modifier.testTag("testata"), modifier = Modifier.testTag("blocco"))
        Answer()
      }
    }
    advance(200)
    tap("testata")
    val first = bounds("risposta").top
    advance(600)
    assertEquals("si apre in un fotogramma", first, bounds("risposta").top, 1f)
    assertTrue(open())
  }
}
