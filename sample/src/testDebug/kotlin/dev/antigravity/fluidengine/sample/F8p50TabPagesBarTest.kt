package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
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
 * F8.50 (richiesta M-58 di Pampa Mail) · Le zone di un'app in [FluidTabPages] dentro la radice di un `FluidNavHost`, come
 * il guscio di Mail: la barra in alto la disegna l'host, e deve essere **sempre quella della zona in vista**.
 *
 * Il difetto: la barra dell'host era quella dell'ultima `FluidScreen` registrata nel posto della pagina, e le zone nascoste
 * restavano registrate. Con tutte le zone vive, tornando a una zona già vista restavano il titolo e i tasti dell'ultima
 * zona aperta per la prima volta; col ripiego di Mail (solo la Posta viva) la zona lasciata restava registrata finché
 * usciva di composizione (con la dissolvenza di M5c, per tutto il cambio; dalla F8.58 il cambio è in un fotogramma), e la
 * barra la disegnava sopra la Posta.
 *
 * Cosa si guarda, fotogramma per fotogramma (orologio fermo, un passo da 16 ms alla volta): nell'albero della semantica
 * **unito**, quello di TalkBack, le zone nascoste e quella che si dissolve sono vuote (`clearAndSetSemantics`; nell'albero
 * non unito delle prove i loro nodi restano, e ci sono i titoli di tutte le zone), e il titolo grande della pagina in
 * vista è un'intestazione; i titoli che restano sono quelli che la barra dell'host disegna (il titolo agganciato, che col
 * titolo grande in vista è anche quello che si trasforma nel titolo grande sopra la pagina). I tasti sono le azioni di
 * sempre (`actions`), come nella Posta di Mail, ognuno col nome della sua zona.
 *
 * **Il fotogramma della consegna** (F8.82). Nel fotogramma del cambio `FluidTabPages` lascia a vista la zona di prima (la
 * consegna di M5b), e la barra dell'host è ancora la sua: la barra è sempre quella della pagina che si vede. Dal fotogramma
 * dopo, quello in cui compare la zona nuova, la barra è della zona nuova, anche alla prima composizione di una zona (la sua
 * `FluidScreen` registra la barra nella misura del fotogramma della consegna). Fino alla F8.82 la barra cambiava già nel
 * fotogramma della consegna, un fotogramma prima della pagina (vedi `F8p82ZoneSwitchTitleTest`); per la prima composizione
 * di una zona teneva quella di prima, e mai una barra vuota.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class F8p50TabPagesBarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var nav: NavHostController
  private var zone by mutableStateOf("posta")

  private val zones = mapOf("posta" to "Posta", "cerca" to "Cerca", "chat" to "Chat")

  /** Quali zone restano vive, e quelle composte adesso (per sapere quando una zona si compone per la prima volta). */
  private var alive: (String) -> Boolean = { true }
  private val composed = HashSet<String>()
  private val titles = zones.values + "Dettaglio"

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      frame()
      left -= 16
    }
  }

  @Composable
  private fun ZoneScreen(title: String) {
    FluidScreen(
      title = title,
      actions = { FluidBarAction(icon = FluidIcons.Search, contentDescription = "Tasto $title", onClick = {}) },
    ) {
      items(30) { i -> Text("Riga $title $i", Modifier.fillMaxWidth().height(56.dp)) }
    }
  }

  /** Il guscio: le zone in [FluidTabPages] nella radice dell'host, con [keepAlive] (di serie tutte vive), un dettaglio da destra. */
  private fun scene(keepAlive: (String) -> Boolean = { true }) {
    alive = keepAlive
    composed.clear()
    composed += "posta"
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val controller = rememberFluidNavController()
        nav = controller
        FluidNavHost(navController = controller, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
          composable("zone") {
            FluidTabPages(selected = zone, keepAlive = keepAlive) { key -> ZoneScreen(zones.getValue(key)) }
          }
          composable("dettaglio") {
            FluidScreen(
              title = "Dettaglio",
              onBack = { controller.popBackStack() },
              actions = { FluidBarAction(icon = FluidIcons.Share, contentDescription = "Tasto Dettaglio", onClick = {}) },
            ) {
              items(30) { i -> Text("Riga del dettaglio $i", Modifier.fillMaxWidth().height(56.dp)) }
            }
          }
        }
      }
    }
    advance(1_000)
  }

  /** Quello che la barra dell'host mostra in un fotogramma: i suoi titoli e i suoi tasti. */
  private data class Bar(val titles: List<String>, val keys: List<String>) {
    override fun toString() = "titoli $titles, tasti $keys"
  }

  private fun bar(): Bar {
    val nodes = compose.onAllNodes(SemanticsMatcher("ogni nodo") { true }).fetchSemanticsNodes()
    val shown = nodes.filter { SemanticsProperties.Heading !in it.config }
      .flatMap { node -> node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } }
      .filter { it in titles }
    val keys = nodes.flatMap { node -> node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() } }
      .filter { it.startsWith("Tasto ") }
    return Bar(shown.sorted(), keys.sorted())
  }

  /** Il titolo grande della pagina in vista (l'intestazione), se ce n'è uno. */
  private fun headings(): List<String> =
    compose.onAllNodes(SemanticsMatcher("intestazione") { SemanticsProperties.Heading in it.config })
      .fetchSemanticsNodes()
      .flatMap { node -> node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } }

  /** Un fotogramma in cui la barra non era quella attesa. */
  private data class Wrong(val step: String, val frame: Int, val bar: Bar) {
    override fun toString() = "$step, fotogramma ${frame + 1} dal cambio: $bar"
  }

  private fun barOf(key: String) = zones.getValue(key).let { Bar(listOf(it), listOf("Tasto $it")) }

  /** F8.82 · Quanti fotogrammi al più dura la consegna di `FluidTabPages` qui (orologio fermo, un fotogramma alla volta). */
  private val HandoverFrames = 2

  /**
   * Cambia zona e guarda la barra in ognuno dei [frames] fotogrammi da lì (il primo è quello del cambio). Finché dura la
   * consegna, con a vista ancora la zona di prima, la barra è la sua (F8.82; qui la consegna dura due fotogrammi, vedi
   * `F8p82ZoneSwitchTitleTest`, che lo guarda coi pixel); dal primo fotogramma con la barra della zona nuova, sempre
   * quella, titolo e tasto, e niente di un'altra zona. Mai vuota, mai di una terza zona, anche quando la zona si compone
   * adesso per la prima volta.
   */
  private fun switchTo(key: String, wrong: MutableList<Wrong>, frames: Int = 30) {
    val from = zone
    val expected = barOf(key)
    val firstComposition = key !in composed
    compose.runOnUiThread { zone = key }
    var arrived = false
    for (i in 0 until frames) {
      frame()
      val seen = bar()
      if (seen == expected) arrived = true
      val ok = if (arrived) seen == expected else seen == barOf(from) && i < HandoverFrames
      if (!ok) wrong += Wrong("$from → $key${if (firstComposition) " (prima composizione)" else ""}", i, seen)
    }
    val title = zones.getValue(key)
    assertEquals("finito il cambio, il titolo grande è quello di $title", listOf(title), headings())
    composed.removeAll { it != key && !alive(it) }
    composed += key
  }

  @Test fun `tutte le zone vive, avanti e indietro fra tre zone la barra e' sempre quella della zona in vista`() {
    scene()
    assertEquals(Bar(listOf("Posta"), listOf("Tasto Posta")), bar())
    val wrong = ArrayList<Wrong>()
    for (key in listOf("chat", "cerca", "posta", "chat", "posta", "cerca", "chat", "cerca", "posta")) switchTo(key, wrong)
    assertTrue("in ${wrong.size} fotogrammi la barra non era quella della zona in vista:\n${wrong.joinToString("\n")}", wrong.isEmpty())
  }

  @Test fun `col ripiego di Mail (solo la Posta viva) quando la Posta torna a vista non c'e' il titolo della zona lasciata`() {
    scene(keepAlive = { it == "posta" })
    val wrong = ArrayList<Wrong>()
    for (key in listOf("chat", "posta", "cerca", "posta", "chat", "posta")) switchTo(key, wrong)
    // F8.82: la Posta si vede finita la consegna; da lì la barra della zona lasciata non c'è più (`switchTo`).
    val returns = wrong.filter { it.step.endsWith("→ posta") }
    assertTrue("con la Posta tornata a vista c'era la barra della zona lasciata:\n${returns.joinToString("\n")}",
      returns.isEmpty())
    assertTrue("in ${wrong.size} fotogrammi la barra non era quella della zona in vista:\n${wrong.joinToString("\n")}", wrong.isEmpty())
  }

  @Test fun `un dettaglio sopra una zona ha la sua barra finche' e' in cima, e indietro torna quella della zona`() {
    scene()
    val wrong = ArrayList<Wrong>()
    switchTo("chat", wrong)

    // Il dettaglio arriva da destra: mentre si muove la barra mostra la zona sotto e il dettaglio, nient'altro.
    compose.runOnUiThread { nav.navigate("dettaglio") }
    val pushing = ArrayList<Bar>()
    repeat(60) {
      frame()
      pushing += bar()
    }
    val strangers = pushing.filter { seen -> (seen.titles - setOf("Chat", "Dettaglio")).isNotEmpty() ||
      (seen.keys - setOf("Tasto Chat", "Tasto Dettaglio")).isNotEmpty() }
    assertTrue("durante l'arrivo del dettaglio la barra mostrava altro: $strangers", strangers.isEmpty())
    assertEquals("col dettaglio in cima, la sua barra", Bar(listOf("Dettaglio"), listOf("Tasto Dettaglio")), bar())

    // La zona sotto cambia (un collegamento che riporta alla Posta): il dettaglio è ancora in cima e la barra resta la sua.
    compose.runOnUiThread { zone = "posta" }
    repeat(30) { i ->
      frame()
      val seen = bar()
      if (seen != Bar(listOf("Dettaglio"), listOf("Tasto Dettaglio"))) wrong += Wrong("zona sotto il dettaglio → posta", i, seen)
    }

    // Indietro: la barra torna quella della zona ora in vista, la Posta, mai quella di Chat.
    compose.runOnUiThread { nav.popBackStack() }
    val popping = ArrayList<Bar>()
    repeat(60) {
      frame()
      popping += bar()
    }
    val back = popping.filter { seen -> (seen.titles - setOf("Posta", "Dettaglio")).isNotEmpty() ||
      (seen.keys - setOf("Tasto Posta", "Tasto Dettaglio")).isNotEmpty() }
    assertTrue("durante il ritorno dal dettaglio la barra mostrava altro: $back", back.isEmpty())
    assertEquals("tornati alla zona, la sua barra", Bar(listOf("Posta"), listOf("Tasto Posta")), bar())
    assertEquals(listOf("Posta"), headings())
    assertTrue("in ${wrong.size} fotogrammi la barra non era quella giusta:\n${wrong.joinToString("\n")}", wrong.isEmpty())
  }
}
