package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOpensOn
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Le finestre della prova: l'AVD di Mail (1280 × 800 dp) e il Tab S9 (1205 × 753 dp), in orizzontale e in verticale. */
private const val EngNew01Avd = "it-w1280dp-h800dp-land-xhdpi"
private const val EngNew01TabS9 = "it-w1205dp-h753dp-land-hdpi"
private const val EngNew01AvdPortrait = "it-w800dp-h1280dp-port-xhdpi"
private const val EngNew01TabS9Portrait = "it-w753dp-h1205dp-port-hdpi"

/** Il prefisso dei segni delle righe: `eng01-riga-3`, `eng01-avatar-3`, `eng01-ora-3`. */
private const val RowTag = "eng01-riga-"
private const val AvatarTag = "eng01-avatar-"
private const val TimeTag = "eng01-ora-"
private const val PreviewPrefix = "Anteprima "

/** I segni della barra laterale (`FluidNavigationSidebarTags`, interni all'engine): il suo vetro e il ☰. */
private const val SidebarPanelTag = "fluid-sidebar"
private const val SidebarToggleTag = "fluid-sidebar-toggle"

/**
 * ENG-NEW-01 · Il guscio della prova: la catena di Pampa Mail (come [MailShellHarness]: `FluidNavHost` → navigazione adattiva con
 * la barra laterale a sezioni → `FluidTabPages` → `FluidListDetailScaffold` con le misure di Mail), ma con **righe vere**:
 * `fluidGroupedItems` (con `animateItems` di serie) e `FluidListRow` col mittente, l'oggetto lungo, due etichette,
 * l'anteprima su due righe, l'orario e il pallino a destra. I testi vanno a capo in modo diverso fra la lista accanto alla
 * mail (~450 dp) e quella in largo (~900 dp): è quello che cambia l'altezza delle righe durante il passaggio.
 */
internal class EngNew01Shell {
  var zone by mutableStateOf("posta")
  var open by mutableStateOf<String?>(null)
  /** Il movimento ridotto (`LocalFluidMotionPolicy` a zero): si sceglie prima di mostrare il guscio. */
  var reduced = false
  /**
   * Le righe larghe quanto la colonna, senza la larghezza di lettura di `FluidScreen` (760 dp, quella di Mail): si sceglie
   * prima di mostrare il guscio. Serve al ☰ con la posta in largo: la lista è più larga di 760 dp sia con la barra aperta
   * sia ripiegata, e con la larghezza di lettura le righe non cambierebbero misura.
   */
  var wideRows = false

  private val zones = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum),
  )
  private val groups = listOf(
    FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox, detail = "12"))),
    FluidSidebarGroup("Casella di prova", listOf(FluidSidebarItem("casella", "Posta in arrivo", FluidIcons.Inbox))),
  )
  private val sizes = FluidListDetailSizes(listMin = 320.dp).withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = 112.dp)

  @Composable
  fun Content() {
    val motion = if (reduced) FluidMotionPolicy(0f) else LocalFluidMotionPolicy.current
    CompositionLocalProvider(LocalFluidMotionPolicy provides motion) {
      val controller = rememberFluidNavController()
      FluidNavHost(navController = controller, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
        composable("zone") {
          val ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) }
          FluidAdaptiveNavigation(
            zones, zone, { zone = it.route; open = null },
            modifier = Modifier.fillMaxSize(),
            options = FluidAdaptiveNavigationOptions(
              primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
              sidebar = FluidNavigationSidebar(
                groups, "tutte", {}, collapsed = open != null, title = "Cartelle", ambient = ambient,
              ),
            ),
          ) {
            FluidTabPages(selected = zone, modifier = Modifier.fillMaxSize()) { key ->
              if (key == "posta") Posta() else Chat()
            }
          }
        }
      }
    }
  }

  @Composable
  private fun Posta() {
    val ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) }
    FluidListDetailScaffold(
      ambient = ambient,
      showDetail = open != null,
      sizes = sizes,
      list = { _ -> Inbox() },
      detail = {
        FluidScreen(title = "Offerta sintetica 202", onBack = { open = null }) {
          items(12) { Text("Riga della mail $it", Modifier.height(48.dp)) }
        }
      },
    )
  }

  @Composable
  private fun Inbox() {
    val state = remember { LazyListState() }
    FluidScreen(
      title = "Posta in arrivo",
      modifier = Modifier.testTag("eng01-lista"),
      listState = state,
      contentMaxWidth = if (wideRows) Dp.Infinity else FluidScreenDefaults.ContentMaxWidth,
      ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) },
      search = FluidSearchSpec.search(
        query = "",
        onQueryChange = {},
        prompt = "Cerca nella posta",
        placement = FluidSearchPlacement.TopBar,
        behavior = FluidSearchBehavior.AlwaysVisible,
        expansion = FluidSearchExpansion.StayAtTop,
        active = false,
        onActiveChange = {},
      ),
      toolbar = {
        title(FluidToolbarTitleMode.Large, menu = { listOf(FluidContextAction("Tutte le caselle") {}) }, selectorHint = "Cambia account")
        item(
          "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing,
          menu = { listOf(FluidContextAction("Impostazioni") {}) }, opensOn = FluidMenuOpensOn.Tap,
        ) {
          Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF9AA0A6)))
        }
      },
    ) {
      fluidGroupedItems(count = RowCount, key = { "mail-$it" }) { index -> MailRow(index) }
    }
  }

  @Composable
  private fun MailRow(index: Int) {
    val key = "mail-$index"
    FluidListRow(
      title = "${Subjects[index % Subjects.size]} $index",
      subtitle = "$PreviewPrefix$index: ${Previews[index % Previews.size]}",
      modifier = Modifier.testTag("$RowTag$index"),
      eyebrow = Senders[index % Senders.size],
      labels = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Pill("Lavoro", Color(0xFFE0782B))
          Pill(if (index % 2 == 0) "Fattura" else "Da leggere", Color(0xFF1E5BD8))
        }
      },
      leading = {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF6A5ACD)).testTag("$AvatarTag$index"))
      },
      leadingTile = false,
      badge = {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("10:%02d".format(59 - index % 60), style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("$TimeTag$index"))
          Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF1E5BD8)))
        }
      },
      disclosure = false,
      subtitleMaxLines = 2,
      selected = open == key,
      onClick = { open = key },
    )
  }

  @Composable
  private fun Pill(text: String, color: Color) {
    Text(
      text,
      style = MaterialTheme.typography.labelSmall,
      color = color,
      modifier = Modifier.clip(CircleShape).background(color.copy(alpha = .14f)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
  }

  @Composable
  private fun Chat() {
    FluidScreen(title = "Chat") {
      items(30) { Text("Tutto tranquillo $it", Modifier.height(64.dp)) }
    }
  }

  companion object {
    const val RowCount = 40

    private val Senders = listOf("Giulio Fontana", "Agenzia delle Entrate", "Martina Ricci", "Circolo di lettura", "Banca")
    // Lunghezze diverse, le lunghe prima: accanto alla mail (~450 dp) quasi tutte vanno a capo, in largo con la barra aperta
    // (~900–980 dp) solo le più lunghe, in largo con la barra ripiegata (~1100–1170 dp) quasi nessuna. Così ogni passaggio,
    // anche il ☰, cambia l'altezza di qualche riga in vista.
    private val Subjects = listOf(
      "Aggiornamento sullo stato della pratica edilizia, con i documenti mancanti, le firme da raccogliere e il calendario dei sopralluoghi",
      "Offerta sintetica per il rinnovo del contratto di fornitura dell'ufficio",
      "Riepilogo trimestrale delle spese condivise del condominio, con il dettaglio delle quote e le scadenze",
      "Promemoria: la riunione di giovedì è spostata",
      "Invito alla presentazione del nuovo programma di formazione per il personale tecnico e amministrativo della sede",
      "La tua fattura di novembre è disponibile nell'area riservata del sito",
      "Notizie della settimana",
      "Conferma dell'ordine e dettagli della spedizione con il corriere espresso",
      "Ciao!",
    )
    private val Previews = listOf(
      "nella cartella condivisa trovi le bozze dei capitoli, le note della revisione e l'elenco delle immagini da sistemare prima della stampa definitiva",
      "ti mando in allegato la proposta aggiornata con le condizioni di cui abbiamo parlato al telefono ieri",
      "ti scrivo per confermare l'appuntamento di martedì: porto io i preventivi delle tre ditte, tu pensa alle foto del tetto",
      "ricordati di portare i documenti firmati",
      "il documento è pronto: lo trovi nella sezione delle fatture, insieme al riepilogo dei pagamenti dell'anno",
      "questa settimana parliamo di tre libri usciti da poco e di un incontro con l'autrice in biblioteca",
      "il pacco partirà domani mattina dal magazzino di Bologna e arriverà entro due giorni lavorativi",
      "ci vediamo stasera?",
    )
  }
}

/**
 * ENG-NEW-01 (Pampa Mail, R37) · **Le righe della lista seguono il bordo che si muove.** Su un tablet in orizzontale, aprendo e
 * chiudendo una mail (posta a tre colonne e a due), la lista cambia larghezza a ogni fotogramma insieme alla barra laterale:
 * le righe vanno a capo di nuovo e cambiano altezza. Sulla base R36 le righe sotto restavano al posto vecchio e ci
 * arrivavano con la molla di posizione della lista (`animateItem`): vuoti fra le righe chiudendo, righe coperte aprendo,
 * poi tutto scattava al posto giusto. Il passo A toglie la molla di posizione mentre l'engine cambia la larghezza di un
 * pannello.
 *
 * In ogni fotogramma (riquadri delle righe nella radice, albero non unito, solo le righe posate in quel fotogramma):
 *  - **attaccate**: due righe in vista di fila stanno a filo (lo scarto misurato a riposo, al più 1 px di differenza);
 *  - **nessuna riga sparita**: gli indici in vista sono di fila, e ogni riga ha avatar, orario e anteprima nel suo riquadro;
 *  - **ferme dopo la corsa**: nel fotogramma in cui la corsa si ferma (a mezzo pixel) e 600 ms dopo ogni riga è allo
 *    stesso posto;
 *  - **barra laterale con le colonne**: la sua larghezza cambia in un verso solo e arriva insieme al bordo della lista
 *    (all'uno per cento della strada di ognuno, al più un fotogramma di scarto: la stessa molla, strade diverse);
 *  - **i pixel**, col vetro di riserva che Robolectric disegna: una colonna 8 dp dentro il bordo sinistro delle righe, dalla
 *    prima riga in vista all'ultima, è tutta fondo di riga (mai il fondale; il velo che sfuma solo dentro la riga scelta).
 *    Le immagini dei fotogrammi sbagliati, e un campione a metà corsa per passaggio, in `build/eng-new-01/`.
 *
 * Nel rapporto (non fa cadere la prova): quanti fotogrammi di ogni passaggio hanno righe di altezza diversa da quella
 * finale (il riflusso dal vivo, che il passo A non cambia). Rotazione e finestra divisa non sono coperte.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = EngNew01Avd)
class EngNew01RowsFollowEdgeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val shell = EngNew01Shell()
  private val out = File("build/eng-new-01").apply { mkdirs() }
  private val density get() = compose.activity.resources.displayMetrics.density

  @Before fun startGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @After fun stopGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  // ---------------------------------------------------------------- il guscio e i fotogrammi

  /** Il guscio col vetro di riserva (Robolectric lo disegna: la copia della finestra mostra quello che si vede). */
  private fun show(reduced: Boolean = false, wideRows: Boolean = false) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    shell.reduced = reduced
    shell.wideRows = wideRows
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        shell.Content()
      }
    }
    settle(1_500)
  }

  private fun settle(ms: Int) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** Le copie della finestra chieste e quelle non riuscite (col perché): una copia che non riesce non salta il controllo. */
  private var copies = 0
  private val failedCopies = mutableListOf<String>()

  /** La finestra disegnata adesso, o null se la copia non riesce (contata in [failedCopies]: la prova cade). */
  private fun copy(): Bitmap? {
    copies++
    return try {
      val window = compose.activity.window
      val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
      var result = -1
      PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
      shadowOf(Looper.getMainLooper()).idle()
      if (result != PixelCopy.SUCCESS) failedCopies += "esito $result"
      image.takeIf { result == PixelCopy.SUCCESS }
    } catch (e: Exception) {
      failedCopies += e.toString()
      null
    }
  }

  /** Un fotogramma a 60 Hz come in F8.103: le scritture consegnate, le animazioni e la composizione, poi il disegno (la copia). */
  private fun frame(pixels: Boolean): Bitmap? {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    val image = if (pixels) copy() else null
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    return image
  }

  /**
   * Un fotogramma lento come in F8.128 (l'emulatore di Mail, 4–5 al secondo): [steps] passi d'orologio senza layout né disegno,
   * poi il layout e il disegno una volta sola, col salto intero.
   */
  private fun slowFrame(steps: Int, pixels: Boolean): Bitmap? {
    repeat(steps) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
    }
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    return if (pixels) copy() else null
  }

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  /**
   * Il nodo è posato in questo fotogramma, lui e tutti i suoi antenati. Una riga che la lista non posa più (uscita dalla
   * vista, o preparata fuori schermo) resta nell'albero qualche fotogramma col posto vecchio: non si vede, e non si conta.
   */
  private fun placed(node: SemanticsNode): Boolean = generateSequence(node.layoutInfo) { it.parentInfo }.all { it.isPlaced }

  /** Il riquadro di un nodo nella radice, senza il ritaglio degli antenati: una riga mezza fuori resta intera. */
  private fun unclipped(node: SemanticsNode): Rect = Rect(node.positionInRoot, node.size.toSize())

  private fun tagged(prefix: String): Map<Int, Rect> =
    nodes(SemanticsMatcher("segno $prefix") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true })
      .filter(::placed)
      .mapNotNull { node ->
        node.config[SemanticsProperties.TestTag].removePrefix(prefix).toIntOrNull()?.let { it to unclipped(node) }
      }.toMap()

  private fun previews(): Map<Int, Rect> =
    nodes(SemanticsMatcher("anteprima") { node ->
      node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith(PreviewPrefix) } == true
    }).filter(::placed).mapNotNull { node ->
      val text = node.config[SemanticsProperties.Text].first { it.text.startsWith(PreviewPrefix) }.text
      text.removePrefix(PreviewPrefix).substringBefore(':').toIntOrNull()?.let { it to unclipped(node) }
    }.toMap()

  private fun box(tag: String): Rect? = nodes(hasTestTag(tag)).firstOrNull()?.boundsInRoot

  /** La colonna che scorre della lista (il suo riquadro ritagliato: dove le righe si vedono). */
  private fun viewport(): Rect? =
    nodes(SemanticsMatcher("scorre") { SemanticsActions.ScrollBy in it.config } and hasAnyDescendant(hasTestTag("${RowTag}0")))
      .firstOrNull()?.boundsInRoot

  // ---------------------------------------------------------------- quello che si guarda in un fotogramma

  private class RowLook(val index: Int, val box: Rect, val avatar: Rect?, val time: Rect?, val preview: Rect?)

  private class Shot(
    val label: String,
    val rows: List<RowLook>,
    val list: Rect?,
    val viewport: Rect?,
    val sidebar: Float?,
    val image: Bitmap?,
  ) {
    /** Le righe in vista: almeno un pixel dentro la colonna che scorre. */
    val inView: List<RowLook> = if (viewport == null) emptyList() else rows.filter {
      it.box.height > 0f && it.box.bottom > viewport.top + 1f && it.box.top < viewport.bottom - 1f
    }.sortedBy { it.index }
  }

  private fun look(label: String, image: Bitmap?): Shot {
    val rows = tagged(RowTag)
    val avatars = tagged(AvatarTag)
    val times = tagged(TimeTag)
    val previews = previews()
    return Shot(
      label = label,
      rows = rows.map { (i, r) -> RowLook(i, r, avatars[i], times[i], previews[i]) },
      list = box("eng01-lista"),
      viewport = viewport(),
      sidebar = box(SidebarPanelTag)?.width,
      image = image,
    )
  }

  /** Lo scarto fra il fondo di una riga e la cima della successiva, a riposo: lo spazio che le righe unite riassorbono. */
  private fun restJoin(shot: Shot): Float {
    val joins = shot.inView.zipWithNext().filter { (a, b) -> b.index == a.index + 1 }.map { (a, b) -> b.box.top - a.box.bottom }
    assertTrue("a riposo ci sono almeno due righe di fila in vista (${shot.inView.map { it.index }})", joins.isNotEmpty())
    return joins.sorted()[joins.size / 2]
  }

  // ---------------------------------------------------------------- i controlli

  private class Verdict {
    val attached = mutableListOf<String>()
    val missing = mutableListOf<String>()
    val still = mutableListOf<String>()
    val sidebar = mutableListOf<String>()
    val pixels = mutableListOf<String>()
    val notes = StringBuilder()
    fun all(): List<String> = attached + missing + still + sidebar + pixels
    fun summary(name: String) = "$name: attaccate ${attached.size}, sparite ${missing.size}, ferme ${still.size}, " +
      "barra ${sidebar.size}, pixel ${pixels.size}"
  }

  /** Righe attaccate: due righe in vista di fila stanno allo scarto di riposo, al più 1 px di differenza. */
  private fun checkAttached(shot: Shot, join: Float, verdict: Verdict) {
    for ((a, b) in shot.inView.zipWithNext()) {
      if (b.index != a.index + 1) continue
      val gap = b.box.top - a.box.bottom - join
      if (abs(gap) > 1f) {
        val what = if (gap > 0f) "un vuoto di %.0f px${gapInk(shot, a.box.bottom, b.box.top)}".format(gap)
        else "la riga ${b.index} copre la ${a.index} di %.0f px".format(-gap)
        verdict.attached += "${shot.label}: fra la riga ${a.index} e la ${b.index} $what " +
          "(${a.index}: %.0f..%.0f, ${b.index}: %.0f..%.0f)".format(a.box.top, a.box.bottom, b.box.top, b.box.bottom)
      }
    }
  }

  /** Il colore a metà di un vuoto, nella colonna dei pixel (per il rapporto). */
  private fun gapInk(shot: Shot, top: Float, bottom: Float): String {
    val image = shot.image ?: return ""
    val first = shot.inView.firstOrNull() ?: return ""
    val x = (first.box.left + 8f * density).roundToInt()
    val y = ((top + bottom) / 2f).roundToInt()
    if (x !in 0 until image.width || y !in 0 until image.height) return ""
    return " (nel vuoto #%06X)".format(image.getPixel(x, y) and 0xFFFFFF)
  }

  /** Nessuna riga sparita: gli indici in vista sono di fila, e ogni riga ha avatar, orario e anteprima nel suo riquadro. */
  private fun checkMissing(shot: Shot, verdict: Verdict) {
    val seen = shot.inView.map { it.index }
    if (seen.isEmpty()) {
      verdict.missing += "${shot.label}: nessuna riga in vista"
      return
    }
    if (seen.last() - seen.first() + 1 != seen.size) verdict.missing += "${shot.label}: gli indici in vista non sono di fila: $seen"
    for (row in shot.inView) {
      for ((name, part) in listOf("avatar" to row.avatar, "orario" to row.time, "anteprima" to row.preview)) {
        val inside = part != null && part.left >= row.box.left - 1f && part.right <= row.box.right + 1f &&
          part.top >= row.box.top - 1f && part.bottom <= row.box.bottom + 1f
        if (!inside) verdict.missing += "${shot.label}: la riga ${row.index} non ha $name nel suo riquadro ($part in ${row.box})"
      }
    }
  }

  /**
   * Ogni riga in vista in [a] che è in vista anche in [b] sta allo stesso posto e ha la stessa altezza (al più 1 px). Solo
   * quelle in vista: una riga che la lista prepara fuori schermo (composta, non posata) non ha un posto da confrontare.
   */
  private fun moved(a: Shot, b: Shot): List<String> {
    val there = b.inView.associateBy { it.index }
    return a.inView.mapNotNull { row ->
      val other = there[row.index] ?: return@mapNotNull null
      if (abs(row.box.top - other.box.top) > 1f || abs(row.box.height - other.box.height) > 1f) {
        "riga ${row.index}: %.0f..%.0f contro %.0f..%.0f".format(row.box.top, row.box.bottom, other.box.top, other.box.bottom)
      } else {
        null
      }
    }
  }

  /** Il primo fotogramma da cui [value] resta a [target] (a meno di [tolerance] px) fino alla fine, o null se non ci arriva. */
  private fun settledFrom(shots: List<Shot>, value: (Shot) -> Float?, target: Float?, tolerance: Float = .5f): Int? {
    if (target == null) return null
    var from: Int? = null
    for ((i, s) in shots.withIndex()) {
      val v = value(s)
      if (v != null && abs(v - target) <= tolerance) {
        if (from == null) from = i
      } else {
        from = null
      }
    }
    return from
  }

  /**
   * La barra laterale con le colonne: la sua larghezza cambia in un verso solo ([rising]: si apre) e si posa insieme al bordo
   * della lista, al più un fotogramma di scarto. Restituisce il fotogramma in cui la corsa si posa (o null).
   */
  private fun checkSidebar(name: String, shots: List<Shot>, final: Shot, rising: Boolean?, verdict: Verdict): Int? {
    if (rising != null) {
      for (i in 1 until shots.size) {
        val a = shots[i - 1].sidebar ?: continue
        val b = shots[i].sidebar ?: continue
        if (if (rising) b < a - .5f else b > a + .5f) {
          verdict.sidebar += "$name: la barra laterale torna indietro fra ${shots[i - 1].label} e ${shots[i].label} (%.1f → %.1f px)".format(a, b)
        }
      }
    }
    // Fermi davvero: a mezzo pixel dall'arrivo (il fotogramma da cui si guarda che le righe non si muovano più).
    val bar = settledFrom(shots, { it.sidebar }, final.sidebar)
    val left = settledFrom(shots, { it.list?.left }, final.list?.left)
    val right = settledFrom(shots, { it.list?.right }, final.list?.right)
    val edge = if (left == null || right == null) null else max(left, right)
    verdict.notes.appendLine("$name: la barra si ferma al fotogramma ${bar?.plus(1)}, il bordo della lista al ${edge?.plus(1)}")
    if (bar == null || edge == null) {
      verdict.sidebar += "$name: la corsa non si posa nei ${shots.size} fotogrammi (barra $bar, lista $edge)"
      return null
    }
    // Insieme: la stessa molla porta la barra e il bordo, ma il bordo fa una strada tre o quattro volte più lunga e arriva a
    // mezzo pixel qualche fotogramma dopo. Si confronta quando ognuno è all'uno per cento della sua strada.
    if (rising != null) {
      fun near(value: (Shot) -> Float?, target: Float?): Int? {
        val from = shots.first().let(value) ?: return null
        val to = target ?: return null
        return settledFrom(shots, value, to, tolerance = max(.5f, abs(to - from) * .01f))
      }
      val barNear = near({ it.sidebar }, final.sidebar)
      val edgeNear = listOfNotNull(near({ it.list?.left }, final.list?.left), near({ it.list?.right }, final.list?.right)).maxOrNull()
      verdict.notes.appendLine("$name: all'uno per cento della strada la barra al fotogramma ${barNear?.plus(1)}, il bordo al ${edgeNear?.plus(1)}")
      if (barNear == null || edgeNear == null || abs(barNear - edgeNear) > 1) {
        verdict.sidebar += "$name: la barra laterale arriva (all'uno per cento) al fotogramma ${barNear?.plus(1)}, il bordo della lista al ${edgeNear?.plus(1)}"
      }
    }
    return max(bar, edge)
  }

  /** Ferme dopo la corsa: nel fotogramma in cui si posa e 600 ms dopo ogni riga è allo stesso posto. */
  private fun checkStill(name: String, shots: List<Shot>, settledAt: Int?, after: Shot, verdict: Verdict) {
    val at = settledAt ?: return
    val diff = moved(shots[at], after)
    if (diff.isNotEmpty()) {
      verdict.still += "$name: nel fotogramma in cui la corsa si posa (${shots[at].label}) le righe non sono al posto di 600 ms dopo: " +
        diff.take(6).joinToString("; ")
    }
  }

  /**
   * I colori del fondo di riga: il fondo e il velo della riga scelta (lo stesso, se non ce n'è una). Il fondale in chiaro è
   * a pochi livelli dal fondo (#F0F0F7 contro #F7F8FD) e cade proprio sul tratto fra fondo e velo: il fondo si confronta
   * stretto, e il velo vale solo dentro la riga scelta.
   */
  private class Fills(val fill: Int, val wash: Int) {
    /** Il fondo, a meno di [Tolerance] livelli per canale. */
    fun isFill(c: Int): Boolean =
      abs(android.graphics.Color.red(c) - android.graphics.Color.red(fill)) <= Tolerance &&
        abs(android.graphics.Color.green(c) - android.graphics.Color.green(fill)) <= Tolerance &&
        abs(android.graphics.Color.blue(c) - android.graphics.Color.blue(fill)) <= Tolerance

    /**
     * Sul tratto fra il fondo e il velo, a meno di [WashTolerance]: il velo della riga scelta sfuma in uno spazio di colore
     * che non è quello dei pixel, e a metà strada si scosta dalla retta fino a sette livelli di blu.
     */
    fun isRow(c: Int): Boolean {
      val p = floatArrayOf(android.graphics.Color.red(c).toFloat(), android.graphics.Color.green(c).toFloat(), android.graphics.Color.blue(c).toFloat())
      val a = floatArrayOf(android.graphics.Color.red(fill).toFloat(), android.graphics.Color.green(fill).toFloat(), android.graphics.Color.blue(fill).toFloat())
      val b = floatArrayOf(android.graphics.Color.red(wash).toFloat(), android.graphics.Color.green(wash).toFloat(), android.graphics.Color.blue(wash).toFloat())
      val d = FloatArray(3) { b[it] - a[it] }
      val len = d.sumOf { (it * it).toDouble() }.toFloat()
      val t = if (len == 0f) 0f else ((0 until 3).sumOf { ((p[it] - a[it]) * d[it]).toDouble() }.toFloat() / len).coerceIn(0f, 1f)
      return (0 until 3).all { abs(p[it] - (a[it] + d[it] * t)) <= WashTolerance }
    }

    companion object {
      const val Tolerance = 3
      const val WashTolerance = 10
    }
  }

  /** La colonna di pixel 8 dp dentro il bordo sinistro delle righe, dalla prima riga in vista all'ultima. */
  private fun columnOf(shot: Shot): Triple<Int, Int, Int>? {
    val viewport = shot.viewport ?: return null
    val first = shot.inView.firstOrNull() ?: return null
    val last = shot.inView.last()
    val x = (first.box.left + 8f * density).roundToInt()
    // L'angolo tondo in cima alla sezione lascia vedere il fondale: si parte sotto.
    val top = max(viewport.top, if (first.index == 0) first.box.top + 22f * density else first.box.top).roundToInt() + 1
    val bottom = (min(viewport.bottom, last.box.bottom) - 2f).roundToInt()
    return if (bottom > top) Triple(x, top, bottom) else null
  }

  private fun sampleFill(shot: Shot, index: Int): Int? {
    val image = shot.image ?: return null
    val row = shot.rows.firstOrNull { it.index == index } ?: return null
    return image.getPixel((row.box.left + 8f * density).roundToInt(), row.box.center.y.roundToInt())
  }

  /** Il pixel ([x], [y]) è fondo di riga: il fondo, o il velo dentro la riga scelta (un pixel di margine). */
  private fun isRowPixel(shot: Shot, image: Bitmap, fills: Fills, x: Int, y: Int): Boolean {
    val c = image.getPixel(x, y)
    if (fills.isFill(c)) return true
    val chosen = shot.rows.firstOrNull { it.index == SelectedIndex }?.box ?: return false
    return y >= chosen.top - 1f && y <= chosen.bottom + 1f && fills.isRow(c)
  }

  private fun checkPixels(name: String, shot: Shot, fills: Fills, verdict: Verdict, saved: IntArray) {
    val image = shot.image ?: return
    val (x, top, bottom) = columnOf(shot) ?: return
    if (x !in 0 until image.width) return
    var bad = 0
    var firstBad = -1
    for (y in top until min(bottom, image.height)) {
      if (!isRowPixel(shot, image, fills, x, y)) {
        if (firstBad < 0) firstBad = y
        bad++
      }
    }
    if (bad > 0) {
      val c = image.getPixel(x, firstBad)
      verdict.pixels += "${shot.label}: $bad pixel di fondale nella colonna x=$x fra y=$top e y=$bottom, il primo a y=$firstBad " +
        "(#%06X, fondo #%06X)".format(c and 0xFFFFFF, fills.fill and 0xFFFFFF)
      if (saved[0] < MaxSavedImages) {
        saved[0]++
        save(image, File(out, "${javaClass.simpleName}-${widthDp()}dp-$name-${shot.label.replace(' ', '_')}.png"))
      }
    }
  }

  private fun widthDp(): Int = compose.activity.resources.configuration.screenWidthDp

  private fun save(image: Bitmap, file: File) {
    file.parentFile?.mkdirs()
    file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** Quante righe in vista hanno un'altezza diversa da quella che avranno a riposo ([after]). */
  private fun reflowing(shot: Shot, after: Shot): Int {
    val rest = after.rows.associateBy { it.index }
    return shot.inView.count { row -> rest[row.index]?.let { abs(it.box.height - row.box.height) > 1f } == true }
  }

  // ---------------------------------------------------------------- un passaggio

  private class Pass(val name: String, val shots: List<Shot>, val after: Shot)

  /**
   * Un passaggio: [change] e poi i fotogrammi, a 60 Hz ([frames]) o lenti ([steps]); [midway] cambia ancora qualcosa a un
   * fotogramma dato (la corsa interrotta). Dopo, 600 ms per posarsi e il riposo.
   */
  private fun pass(
    name: String,
    change: () -> Unit,
    frames: Int = 60,
    steps: IntArray? = null,
    pixels: Boolean = true,
    midway: Map<Int, () -> Unit> = emptyMap(),
  ): Pass {
    compose.runOnUiThread(change)
    val shots = mutableListOf<Shot>()
    if (steps != null) {
      for ((i, n) in steps.withIndex()) shots += look("f%02d(+%d)".format(i + 1, n), slowFrame(n, pixels))
    } else {
      for (i in 1..frames) {
        midway[i]?.let { compose.runOnUiThread(it) }
        shots += look("f%02d".format(i), frame(pixels))
      }
    }
    settle(600)
    val after = look("riposo", if (pixels) copy() else null)
    return Pass(name, shots, after)
  }

  /** I controlli di un passaggio, scritti in [verdict]. [rising]: la barra si apre (true), si ripiega (false), o null. */
  private fun judge(pass: Pass, join: Float, fills: Fills?, rising: Boolean?, verdict: Verdict, saved: IntArray) {
    for (shot in pass.shots) {
      checkAttached(shot, join, verdict)
      checkMissing(shot, verdict)
      if (fills != null) checkPixels(pass.name, shot, fills, verdict, saved)
    }
    // Un campione a metà corsa, sbagliato o no, per guardarlo: il fotogramma con più righe che vanno ancora a capo.
    pass.shots.filter { it.image != null }.maxByOrNull { reflowing(it, pass.after) }?.let { s ->
      save(s.image!!, File(out, "${javaClass.simpleName}-${widthDp()}dp-${pass.name}-campione-${s.label.replace(' ', '_')}.png"))
    }
    checkMissing(pass.after, verdict)
    val settledAt = checkSidebar(pass.name, pass.shots, pass.after, rising, verdict)
    checkStill(pass.name, pass.shots, settledAt, pass.after, verdict)
    val reflow = pass.shots.count { reflowing(it, pass.after) > 0 }
    verdict.notes.appendLine("${pass.name}: $reflow fotogrammi su ${pass.shots.size} con righe di altezza diversa da quella finale")
    pass.shots.forEach { s ->
      verdict.notes.appendLine(
        "${pass.name} ${s.label} barra %s lista %s righe %s".format(
          s.sidebar?.let { "%.0f".format(it) } ?: "-",
          s.list?.let { "%.0f..%.0f".format(it.left, it.right) } ?: "-",
          s.inView.joinToString(" ") { "${it.index}:%.0f+%.0f".format(it.box.top, it.box.height) },
        ),
      )
    }
  }

  private fun report(test: String, verdicts: List<Pair<String, Verdict>>, join: Float, fills: Fills? = null) {
    val text = buildString {
      appendLine("$test (${compose.activity.resources.configuration.screenWidthDp} dp, densità $density): scarto di riposo fra due righe %.1f px".format(join))
      appendLine("copie della finestra: $copies, non riuscite ${failedCopies.size} ${failedCopies.distinct().take(3)}")
      if (fills != null) appendLine("fondo di riga #%06X, velo della scelta #%06X".format(fills.fill and 0xFFFFFF, fills.wash and 0xFFFFFF))
      verdicts.forEach { (name, v) -> appendLine(v.summary(name)) }
      verdicts.forEach { (_, v) -> append(v.notes) }
      verdicts.forEach { (_, v) -> v.all().take(40).forEach { appendLine("  ! $it") } }
    }
    File(out, "${javaClass.simpleName}-$test.txt").writeText(text)
    println("EngNew01 $test\n$text")
    val wrong = verdicts.sumOf { it.second.all().size }
    assertTrue("$wrong fotogrammi sbagliati:\n$text", wrong == 0)
    assertTrue("${failedCopies.size} copie della finestra non riuscite: ${failedCopies.distinct()}\n$text", failedCopies.isEmpty())
  }

  /** Apre la mail della riga 2, aspetta che si posi e prende i colori del fondo di riga e del velo della scelta. */
  private fun openAndSample(): Fills {
    compose.runOnUiThread { shell.open = "mail-$SelectedIndex" }
    settle(1_200)
    val rest = look("aperta", copy())
    assertTrue("aperta la mail, la lista sta accanto al dettaglio", box("eng01-lista")!!.width < compose.activity.window.decorView.width * .5f)
    val fill = checkNotNull(sampleFill(rest, 3)) { "a riposo non si legge il fondo della riga 3 (copie non riuscite: $failedCopies)" }
    val wash = sampleFill(rest, SelectedIndex) ?: fill
    val fills = Fills(fill, wash)
    val column = columnOf(rest)
    if (column != null && rest.image != null) {
      val (x, top, bottom) = column
      val bad = (top until bottom).count { !isRowPixel(rest, rest.image, fills, x, it) }
      assertTrue("a riposo la colonna x=$x ($top..$bottom) è tutta fondo di riga ($bad pixel no)", bad == 0)
    }
    return fills
  }

  // ---------------------------------------------------------------- i casi

  /** Casi 1 e 2: chiusura (da 3 a 2 colonne) e apertura (da 2 a 3), a 60 Hz, un fotogramma ogni 16 ms per 60 fotogrammi. */
  private fun closeAndOpenAt60Hz(test: String) {
    show()
    val fills = openAndSample()
    val join = restJoin(look("riposo", null))
    val saved = intArrayOf(0)
    val closing = Verdict()
    judge(pass("chiusura", { shell.open = null }), join, fills, rising = true, closing, saved)
    val opening = Verdict()
    judge(pass("apertura", { shell.open = "mail-2" }), join, fills, rising = false, opening, saved)
    report(test, listOf("chiusura" to closing, "apertura" to opening), join, fills)
  }

  @Test fun `caso 1 e 2 - chiudendo e aprendo una mail a 60 Hz le righe restano attaccate (AVD)`() =
    closeAndOpenAt60Hz("60hz-avd")

  @Test @Config(qualifiers = EngNew01TabS9)
  fun `caso 1 e 2 - chiudendo e aprendo una mail a 60 Hz le righe restano attaccate (Tab S9)`() =
    closeAndOpenAt60Hz("60hz-tabs9")

  /** Caso 3: chiusura e apertura a fotogrammi lenti, coi passi di F8.128. */
  private fun closeAndOpenSlow(test: String) {
    show()
    val fills = openAndSample()
    val join = restJoin(look("riposo", null))
    val saved = intArrayOf(0)
    val closing = Verdict()
    judge(pass("chiusura-lenta", { shell.open = null }, steps = SlowSteps), join, fills, rising = true, closing, saved)
    val opening = Verdict()
    judge(pass("apertura-lenta", { shell.open = "mail-2" }, steps = SlowSteps), join, fills, rising = false, opening, saved)
    report(test, listOf("chiusura lenta" to closing, "apertura lenta" to opening), join, fills)
  }

  @Test fun `caso 3 - a fotogrammi lenti le righe restano attaccate (AVD)`() = closeAndOpenSlow("lenti-avd")

  @Test @Config(qualifiers = EngNew01TabS9)
  fun `caso 3 - a fotogrammi lenti le righe restano attaccate (Tab S9)`() = closeAndOpenSlow("lenti-tabs9")

  /**
   * Caso 4: il ☰ ripiega e riapre a mano la barra con la posta «in largo». Con la larghezza di lettura di `FluidScreen`
   * (760 dp, quella di Mail) le righe non cambiano misura né con la barra aperta né ripiegata, e non c'è niente da vedere:
   * qui la lista è larga quanto la colonna ([EngNew01Shell.wideRows]), come quella di un'app che la allarga.
   */
  private fun toggleByHand(test: String) {
    show(wideRows = true)
    val join = restJoin(look("riposo", null))
    val rest = look("in largo", copy())
    val fill = checkNotNull(sampleFill(rest, 3)) { "in largo non si legge il fondo della riga 3 (copie non riuscite: $failedCopies)" }
    val fills = Fills(fill, fill)
    val saved = intArrayOf(0)
    fun tap() {
      // Il tocco del ☰ (o, se non lo dichiara, la sua azione «comprimi» / «espandi» di TalkBack: la stessa funzione).
      val config = nodes(hasTestTag(SidebarToggleTag)).first().config
      val action = config.getOrNull(SemanticsActions.OnClick) ?: config.getOrNull(SemanticsActions.Collapse)
        ?: config.getOrNull(SemanticsActions.Expand)
      checkNotNull(action?.action) { "il ☰ non ha un'azione" }.invoke()
    }
    val folding = Verdict()
    judge(pass("ripiega", ::tap), join, fills, rising = false, folding, saved)
    val unfolding = Verdict()
    judge(pass("riapre", ::tap), join, fills, rising = true, unfolding, saved)
    report(test, listOf("☰ ripiega" to folding, "☰ riapre" to unfolding), join, fills)
  }

  @Test fun `caso 4 - il menu che ripiega e riapre a mano la barra con la posta in largo (AVD)`() = toggleByHand("menu-avd")

  @Test @Config(qualifiers = EngNew01TabS9)
  fun `caso 4 - il menu che ripiega e riapre a mano la barra con la posta in largo (Tab S9)`() = toggleByHand("menu-tabs9")

  /** Caso 5: una corsa interrotta. Apre, chiude a metà, riapre. */
  private fun interrupted(test: String) {
    show()
    val fills = openAndSample()
    compose.runOnUiThread { shell.open = null }
    settle(1_200)
    val join = restJoin(look("riposo", null))
    val saved = intArrayOf(0)
    val verdict = Verdict()
    val run = pass(
      "interrotta", { shell.open = "mail-2" }, frames = 70,
      midway = mapOf(12 to { shell.open = null }, 22 to { shell.open = "mail-2" }),
    )
    judge(run, join, fills, rising = null, verdict, saved)
    report(test, listOf("apre, chiude a metà, riapre" to verdict), join, fills)
  }

  @Test fun `caso 5 - una corsa interrotta lascia le righe attaccate (AVD)`() = interrupted("interrotta-avd")

  @Test @Config(qualifiers = EngNew01TabS9)
  fun `caso 5 - una corsa interrotta lascia le righe attaccate (Tab S9)`() = interrupted("interrotta-tabs9")

  /** Caso 6: col movimento ridotto, nel primo fotogramma dopo il cambio tutto è già al posto finale. */
  private fun reducedMotion(test: String) {
    show(reduced = true)
    val join = restJoin(look("riposo", null))
    val verdicts = mutableListOf<Pair<String, Verdict>>()
    for ((name, change) in listOf<Pair<String, () -> Unit>>("apertura" to { shell.open = "mail-2" }, "chiusura" to { shell.open = null })) {
      val verdict = Verdict()
      val run = pass(name, change, frames = 3, pixels = false)
      for (shot in run.shots) {
        checkAttached(shot, join, verdict)
        checkMissing(shot, verdict)
      }
      val first = run.shots.first()
      val diff = moved(first, run.after)
      if (diff.isNotEmpty()) verdict.still += "$name: nel primo fotogramma le righe non sono al posto finale: ${diff.take(6).joinToString("; ")}"
      if (first.list != null && run.after.list != null &&
        (abs(first.list.left - run.after.list.left) > .5f || abs(first.list.right - run.after.list.right) > .5f)
      ) {
        verdict.sidebar += "$name: nel primo fotogramma la lista non è al posto finale (${first.list} contro ${run.after.list})"
      }
      if (first.sidebar != null && run.after.sidebar != null && abs(first.sidebar - run.after.sidebar) > .5f) {
        verdict.sidebar += "$name: nel primo fotogramma la barra laterale non è alla larghezza finale (%.0f contro %.0f)".format(first.sidebar, run.after.sidebar)
      }
      verdicts += name to verdict
    }
    report(test, verdicts, join)
  }

  @Test fun `caso 6 - col movimento ridotto tutto e al posto finale dal primo fotogramma (AVD)`() = reducedMotion("ridotto-avd")

  @Test @Config(qualifiers = EngNew01TabS9)
  fun `caso 6 - col movimento ridotto tutto e al posto finale dal primo fotogramma (Tab S9)`() = reducedMotion("ridotto-tabs9")

  /** Caso 7: in verticale un pannello solo; aprire e chiudere una mail non muove nessuna riga (guardia, verde sulla base). */
  private fun portraitGuard(test: String) {
    show()
    val rest = look("riposo", null)
    val join = restJoin(rest)
    val verdicts = mutableListOf<Pair<String, Verdict>>()
    for ((name, change) in listOf<Pair<String, () -> Unit>>("apertura" to { shell.open = "mail-2" }, "chiusura" to { shell.open = null })) {
      val verdict = Verdict()
      val run = pass(name, change, frames = 30, pixels = false)
      for (shot in run.shots) {
        checkAttached(shot, join, verdict)
        checkMissing(shot, verdict)
        val diff = moved(shot, rest)
        if (diff.isNotEmpty()) verdict.still += "$name ${shot.label}: una riga si è mossa: ${diff.take(4).joinToString("; ")}"
      }
      if (box("eng01-lista")?.width?.let { abs(it - rest.list!!.width) > .5f } == true) verdict.sidebar += "$name: la lista ha cambiato larghezza"
      verdicts += name to verdict
    }
    report(test, verdicts, join)
  }

  @Test @Config(qualifiers = EngNew01AvdPortrait)
  fun `caso 7 - in verticale aprire e chiudere una mail non muove le righe (AVD)`() = portraitGuard("verticale-avd")

  @Test @Config(qualifiers = EngNew01TabS9Portrait)
  fun `caso 7 - in verticale aprire e chiudere una mail non muove le righe (Tab S9)`() = portraitGuard("verticale-tabs9")

  private companion object {
    /** I passi di 16 ms fra un fotogramma e l'altro di F8.128 (`F8p128PhoneMailBarTest.SlowSteps`, lì privati). */
    val SlowSteps = intArrayOf(1, 11, 12, 14, 17, 15, 15, 8, 3)

    /** Le immagini dei fotogrammi sbagliati salvate per prova, non di più. */
    const val MaxSavedImages = 8

    /** La mail aperta nelle prove: la sua riga è scelta e porta il velo. */
    const val SelectedIndex = 2
  }
}
