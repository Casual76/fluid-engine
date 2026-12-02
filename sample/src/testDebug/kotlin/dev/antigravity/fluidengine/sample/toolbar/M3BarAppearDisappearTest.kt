@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.toolbar

import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.GlassPieceContent
import dev.antigravity.fluidengine.ui.fluid.GlassPieceContentRole
import dev.antigravity.fluidengine.ui.fluid.glassPieceContentLook
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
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
import org.robolectric.shadows.ShadowLog

/**
 * M3 · i tasti che compaiono e spariscono in una barra (diagnosi `sessioni/movimento/tasti-pop`). Una pagina vera
 * (`FluidScreen` con la barra dichiarata) col gruppo di tre di «Zoom» e l'indietro, che l'app toglie e rimette.
 *
 * Scelte di Alessio del 28/11: un elemento che **sparisce e basta** va leggermente verso il suo centro e svanisce (vetro,
 * luce e ombra insieme, ~300 ms); un tasto **toccato** che poi sparisce esce come il «play» di Apple; un elemento che
 * **compare** cresce dal suo centro (da ~0,6) senza rimbalzo, e le icone arrivano sfocate **alla loro misura**, mai
 * ingrandite due volte.
 *
 * Si legge il palco dal suo registro (`log.tag.FluidGlass` VERBOSE: le lastre di ogni fotogramma, riga `PALCO`) e la
 * parte del contenuto dalla diagnostica del contenitore; Robolectric col vetro vero (verdetti degli shader accettati).
 * I fotogrammi non si catturano qui: il corpo del vetro in viaggio non compila nello shader di Robolectric («program is
 * too large»). Le tavole vengono dalle tracce del banco (`M3BarTraceTest`).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class M3BarAppearDisappearTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var diagnosticsWere = false
  private var actions by mutableStateOf(true)
  private var back by mutableStateOf(false)

  @Before
  fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    ShadowLog.setLoggable("FluidGlass", Log.VERBOSE)
  }

  @After
  fun stop() {
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    ShadowLog.setLoggable("FluidGlass", Log.INFO)
  }

  private fun frame(ms: Long = 16) {
    compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      frame()
      left -= 16
    }
  }

  private fun scene(dark: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        FluidScreen(
          title = "Duna",
          onBack = if (back) ({ back = false }) else null,
          toolbar = {
            if (actions) group("azioni") {
              button("archivia", FluidIcons.Archive, "Archivia", onClick = {})
              button("sposta", FluidIcons.Folder, "Sposta", onClick = {})
              button("elimina", FluidIcons.Delete, "Elimina", onClick = {})
            }
          },
        ) {}
      }
    }
    advance(600)
  }

  private fun change(block: () -> Unit) {
    compose.runOnUiThread(block)
    Snapshot.sendApplyNotifications()
  }

  /** Le lastre del palco dal registro, una lista per fotogramma: (t, campo, lastre). */
  private class Stage(val t: Double, val field: Int, val slabs: List<Rect>)

  private val slabPattern = Regex("""\[(-?[\d.E]+),(-?[\d.E]+),(-?[\d.E]+),(-?[\d.E]+) r=""")

  private fun stageLog(): List<Stage> = ShadowLog.getLogsForTag("FluidGlass").mapNotNull { item ->
    val msg = item.msg ?: return@mapNotNull null
    if (!msg.startsWith("PALCO")) return@mapNotNull null
    val t = Regex("""t=([\d.]+)""").find(msg)!!.groupValues[1].toDouble()
    val field = Regex("""campo=(\d+)""").find(msg)!!.groupValues[1].toInt()
    val slabs = slabPattern.findAll(msg).map { m ->
      val (l, top, r, b) = m.destructured
      Rect(l.toFloat(), top.toFloat(), r.toFloat(), b.toFloat())
    }.toList()
    Stage(t, field, slabs)
  }

  /** `ShadowLog.clear()` azzera anche i livelli: il registro del palco va riacceso subito dopo. */
  private fun clearLog() {
    ShadowLog.clear()
    ShadowLog.setLoggable("FluidGlass", Log.VERBOSE)
  }

  /** Le larghezze, fotogramma per fotogramma, del vetro del solo campo del palco che ha una lastra larga almeno [minPx]. */
  private fun widths(stages: List<Stage>, minPx: Float = 0f, maxPx: Float = Float.MAX_VALUE): List<Pair<Double, Float>> =
    stages.filter { it.slabs.size == 1 && it.slabs.single().width >= minPx && it.slabs.single().width <= maxPx }
      .map { it.t to it.slabs.single().width }

  /** Il solo campo dell'indietro (44 dp, 88 px a xhdpi; il gruppo di tre è 276 px): un campo per volo, non mescolarli. */
  private fun backWidths(stages: List<Stage>) = widths(stages, maxPx = 150f)

  /** La scala più grande che la parte [role] dà al contenuto, dalla partenza al riposo. */
  private fun maxContentScale(role: String): Float {
    val content = GlassPieceContent(GlassPieceContentRole.valueOf(role))
    return (0..200).maxOf { glassPieceContentLook(content, it / 100f).scale }
  }

  @Test fun `il gruppo che sparisce da solo va verso il suo centro e non si allarga mai`() {
    scene()
    clearLog()
    change { actions = false }
    advance(700)
    val w = widths(stageLog(), minPx = 100f)
    assertTrue("il palco del gruppo deve esserci: $w; viaggi ${FluidGlassContainerDiagnostics.totalJourneys}, ultimo ${FluidGlassContainerDiagnostics.lastJourney}", w.size >= 5)
    val rest = w.first().second
    val widest = w.maxOf { it.second }
    assertTrue("mai più largo del riposo ($rest px): il più largo è $widest px, $w", widest <= rest + 0.5f)
    val last = w.last().second
    assertTrue("alla fine è più stretto del riposo, verso il centro: $last su $rest", last <= rest * 0.9f)
    // M3c2: fino a ~0,7, l'entrata vista al contrario (Alessio, 29/11); fino a M3c 0,85, «leggermente».
    assertTrue("ma non in un puntino: $last su $rest", last >= rest * 0.65f)
  }

  @Test fun `il gruppo che compare cresce dal suo centro e le icone non sono mai ingrandite`() {
    actions = false
    scene()
    clearLog()
    change { actions = true }
    frame()
    frame()
    val contents = FluidGlassContainerDiagnostics.lastContents.filter { !it.departed }
    advance(700)
    val w = widths(stageLog(), minPx = 150f)
    assertTrue("il palco del gruppo deve esserci: $w; viaggi ${FluidGlassContainerDiagnostics.totalJourneys}, ultimo ${FluidGlassContainerDiagnostics.lastJourney}", w.size >= 5)
    val rest = w.last().second
    val first = w.first().second
    assertTrue("il primo fotogramma è al più 0,7 del riposo: $first su $rest ($w)", first <= rest * 0.7f)
    assertTrue("non supera mai il riposo: $w", w.all { it.second <= rest + 0.5f })
    // Cresce sempre: nessun rimbalzo.
    w.zipWithNext().forEach { (a, b) -> assertTrue("cresce senza tornare indietro: $a → $b", b.second >= a.second - 0.25f) }
    assertTrue("il contenuto del gruppo che arriva: $contents", contents.isNotEmpty())
    for (record in contents) {
      assertTrue("la parte ${record.role} non ingrandisce le icone (scala massima ${maxContentScale(record.role)})",
        maxContentScale(record.role) <= 1.0001f)
    }
  }

  @Test fun `l'indietro che sparisce da solo va verso il centro, quello toccato esce come il play`() {
    back = true
    scene()
    clearLog()
    change { back = false }
    advance(700)
    val alone = backWidths(stageLog())
    assertTrue("il palco dell'indietro deve esserci: $alone", alone.size >= 5)
    val rest = alone.first().second
    assertTrue("da solo: mai più largo ($alone)", alone.all { it.second <= rest + 0.5f })
    assertTrue("da solo: finisce verso il centro ($alone)", alone.last().second <= rest * 0.9f)

    change { back = true }
    advance(700)
    clearLog()
    // Il dito vero: giù, tenuto 120 ms, su. Il clic arriva al rilascio e l'app toglie l'indietro.
    compose.onNodeWithContentDescription("Indietro").performTouchInput { down(center) }
    Snapshot.sendApplyNotifications()
    advance(128)
    compose.onNodeWithContentDescription("Indietro").performTouchInput { up() }
    Snapshot.sendApplyNotifications()
    advance(700)
    assertEquals("il tocco toglie l'indietro", false, back)
    val touched = backWidths(stageLog())
    assertTrue("il palco dell'indietro toccato deve esserci: $touched", touched.size >= 5)
    val start = touched.first().second
    assertTrue("toccato: esce come il «play», il contorno si allarga ($touched)", touched.maxOf { it.second } >= start * 1.05f)
  }
}
