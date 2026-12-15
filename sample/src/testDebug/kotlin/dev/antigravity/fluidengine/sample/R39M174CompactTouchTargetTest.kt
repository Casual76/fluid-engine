package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-174 (Pampa Mail, F8.6) · **Il bersaglio del tocco dei tasti di vetro `FluidGlassSize.Compact` arriva a 48 dp?**
 *
 * La taglia `Compact` è alta 40 dp a vista. Si misura, per ogni tasto di vetro di `FluidGlassControls.kt` e
 * `FluidGlassButtonGroup.kt`:
 * - il **nodo che si tocca** (quello col clic, che TalkBack e Accessibility Scanner misurano);
 * - il **dito vero**: un tocco a 23 dp dal centro (dentro un bersaglio da 48, fuori dal vetro da 40) che passa dal hit
 *   test della radice, sopra, sotto e ai lati.
 *
 * Le misure finiscono in `build/reports/r39-m174/misure.txt`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h760dp-xhdpi")
class R39M174CompactTouchTargetTest {
  @get:Rule val compose = createComposeRule()

  private val clicks = mutableMapOf<String, Int>()
  private val out = File("build/reports/r39-m174").also { it.mkdirs() }

  private fun count(name: String): () -> Unit = { clicks[name] = (clicks[name] ?: 0) + 1 }

  private fun scene() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          // Tanto spazio fra un tasto e l'altro: nessun bersaglio vicino ruba il tocco.
          Column(verticalArrangement = Arrangement.spacedBy(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FluidGlassIconButton(onClick = count("tondo"), size = FluidGlassSize.Compact) {
              FluidIcon(FluidIcons.Share, "Condividi")
            }
            FluidGlassButton(text = "Invia", onClick = count("testo"), size = FluidGlassSize.Compact)
            FluidGlassButtonGroup(size = FluidGlassSize.Compact) {
              FluidGlassButtonGroupItem(FluidIcons.Edit, contentDescription = "Modifica", onClick = count("gruppo"))
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun node(name: String): SemanticsNodeInteraction = when (name) {
    "tondo" -> compose.onNode(hasClickAction() and hasContentDescription("Condividi"))
    "testo" -> compose.onNode(hasClickAction() and hasText("Invia"))
    else -> compose.onNode(hasClickAction() and hasContentDescription("Modifica"))
  }

  /** Larghezza e altezza del nodo che si tocca, in dp. */
  private fun size(name: String): Pair<Float, Float> {
    val b = node(name).getUnclippedBoundsInRoot()
    return (b.right - b.left).value to (b.bottom - b.top).value
  }

  /** Un tocco vero a [dxDp], [dyDp] dal centro del nodo: risponde se il clic è arrivato. */
  private fun tapAt(name: String, dxDp: Float, dyDp: Float): Boolean {
    val before = clicks[name] ?: 0
    node(name).performTouchInput {
      val px = 1.dp.toPx()
      click(center + Offset(dxDp * px, dyDp * px))
    }
    compose.waitForIdle()
    return (clicks[name] ?: 0) > before
  }

  @Test
  fun iTastiCompactSiToccanoA48dp() {
    scene()
    val report = StringBuilder("M-174 · FluidGlassSize.Compact, vetro alto 40 dp\n")
    val reach = 23f
    val results = mutableMapOf<String, Map<String, Boolean>>()
    for (name in listOf("tondo", "testo", "gruppo")) {
      val (w, h) = size(name)
      val hits = linkedMapOf(
        "sopra" to tapAt(name, 0f, -reach),
        "sotto" to tapAt(name, 0f, reach),
        "sinistra" to tapAt(name, -maxOf(reach, w / 2f - 1f), 0f),
        "destra" to tapAt(name, maxOf(reach, w / 2f - 1f), 0f),
      )
      results[name] = hits
      report.append("  $name: nodo %.1f × %.1f dp; tocco a %.0f dp dal centro: %s\n".format(
        w, h, reach, hits.entries.joinToString { (k, v) -> "$k ${if (v) "sì" else "no"}" },
      ))
    }
    File(out, "misure.txt").writeText(report.toString())
    println(report)

    // Il tasto tondo e quello col testo: il nodo che si tocca è già di almeno 48 dp per lato.
    for (name in listOf("tondo", "testo")) {
      val (w, h) = size(name)
      assertTrue("$name: il nodo che si tocca è alto ${h} dp\n$report", h >= 48f - 0.5f)
      assertTrue("$name: il nodo che si tocca è largo ${w} dp\n$report", w >= 48f - 0.5f)
    }
    // E il dito arriva a 48 dp per tutti e tre, voce del gruppo compresa (il corpo del gruppo è alto 48).
    for ((name, hits) in results) {
      for ((side, hit) in hits) assertTrue("$name: un tocco a $reach dp $side non arriva\n$report", hit)
    }
    assertEquals(4, clicks["tondo"])
  }
}
