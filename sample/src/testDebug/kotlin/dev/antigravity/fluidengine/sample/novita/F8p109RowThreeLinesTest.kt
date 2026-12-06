package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.109 · M-112 di Pampa Mail: una `FluidListRow` a tre righe (sopratitolo e sottotitolo, o un sottotitolo che va a capo)
 * metteva l'icona, il badge e la freccia **in alto**, perché il `ListItem` di Material a tre righe li allinea al testo.
 * Come iOS (le celle di Impostazioni e di Mail) ora stanno **a metà** dell'altezza della riga, sempre.
 *
 * Ogni riga si confronta con un `ListItem` di Material con gli stessi pezzi (lo stesso titolo, sopratitolo, sottotitolo,
 * piastrella, badge e freccia), al 100% e al 200% del testo, a densità 1 (un px è un dp):
 * - l'altezza della riga e il punto dove comincia il titolo devono essere **gli stessi** di Material (al pixel): la riga
 *   non cambia misura né sposta il testo;
 * - a una e due righe anche l'icona e il badge stanno dove li mette Material (a metà);
 * - a tre righe icona e badge stanno a metà della riga (entro un pixel). Sulla base stanno in alto, come in Material:
 *   la prova cade lì.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h1600dp-mdpi")
class F8p109RowThreeLinesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private class Case(val id: String, val eyebrow: String?, val subtitle: String)

  private val cases = listOf(
    Case("una", null, ""),
    Case("sotto", null, "Un sottotitolo"),
    Case("sopra", "SOPRATITOLO", ""),
    Case("tre", "SOPRATITOLO", "Un sottotitolo"),
    Case("acapo", null, "Un sottotitolo lungo che non ci sta su una riga sola e va a capo almeno una volta"),
  )

  private fun settle() {
    repeat(20) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Composable
  private fun Icona(tag: String) {
    Icon(FluidIcons.Inbox, contentDescription = null, modifier = Modifier.size(19.dp).testTag(tag))
  }

  @Composable
  private fun Badge(tag: String) = Text("12", Modifier.testTag(tag))

  /** Il `ListItem` di Material con gli stessi pezzi di `FluidListRow`: il metro. */
  @Composable
  private fun Reference(case: Case) {
    ListItem(
      modifier = Modifier.testTag("rif-${case.id}"),
      colors = ListItemDefaults.colors(containerColor = Color.Transparent),
      overlineContent = case.eyebrow?.let {
        { Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) }
      },
      headlineContent = {
        Text(
          "Titolo ${case.id}",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.testTag("rif-titolo-${case.id}"),
        )
      },
      supportingContent = if (case.subtitle.isBlank()) null else {
        {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(case.subtitle, style = MaterialTheme.typography.bodyMedium, overflow = TextOverflow.Ellipsis)
          }
        }
      },
      leadingContent = { FluidToneTile(tone = FluidTone.Neutral) { Icona("rif-icona-${case.id}") } },
      trailingContent = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Badge("rif-badge-${case.id}")
          Icon(FluidIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
      },
    )
  }

  private fun show(fontScale: Float) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
          Column(Modifier.width(360.dp)) {
            cases.forEach { case ->
              FluidListRow(
                title = "Titolo ${case.id}",
                subtitle = case.subtitle,
                eyebrow = case.eyebrow,
                modifier = Modifier.testTag("riga-${case.id}"),
                leading = { Icona("icona-${case.id}") },
                badge = { Badge("badge-${case.id}") },
                onClick = {},
              )
              Reference(case)
            }
          }
        }
      }
    }
    settle()
  }

  private fun box(tag: String): Rect =
    compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot

  /** Il titolo di una `FluidListRow`: il nodo di testo, nell'albero non fuso. */
  private fun title(id: String): Rect =
    compose.onAllNodes(hasText("Titolo $id"), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.single { box("riga-$id").contains(it.center) }

  private fun check(fontScale: Float) {
    show(fontScale)
    val problems = ArrayList<String>()
    cases.forEach { case ->
      val row = box("riga-${case.id}")
      val ref = box("rif-${case.id}")
      val icon = box("icona-${case.id}")
      val badge = box("badge-${case.id}")
      val refIcon = box("rif-icona-${case.id}")
      val refBadge = box("rif-badge-${case.id}")
      val titleTop = title(case.id).top - row.top
      val refTitleTop = box("rif-titolo-${case.id}").top - ref.top
      val iconOff = icon.center.y - row.center.y
      val badgeOff = badge.center.y - row.center.y
      val refIconOff = refIcon.center.y - ref.center.y
      println(
        "F8p109RowThreeLines ${fontScale}x ${case.id}: riga ${row.height} (Material ${ref.height}), titolo a $titleTop " +
          "(Material $refTitleTop), icona ${"%+.1f".format(iconOff)} dal centro (Material ${"%+.1f".format(refIconOff)}), " +
          "badge ${"%+.1f".format(badgeOff)}",
      )
      if (abs(row.height - ref.height) > 0.5f) problems += "${case.id}: riga alta ${row.height}, Material ${ref.height}"
      if (abs(titleTop - refTitleTop) > 0.5f) problems += "${case.id}: titolo a $titleTop, Material a $refTitleTop"
      if (abs(icon.left - row.left - (refIcon.left - ref.left)) > 0.5f) problems += "${case.id}: icona spostata di lato"
      if (abs(iconOff) > 1f) problems += "${case.id}: icona ${"%+.1f".format(iconOff)} dp dal centro della riga"
      if (abs(badgeOff) > 1f) problems += "${case.id}: badge ${"%+.1f".format(badgeOff)} dp dal centro della riga"
      if (abs(refBadge.right - ref.right - (badge.right - row.right)) > 0.5f) problems += "${case.id}: badge spostato di lato"
    }
    assertTrue("al ${(fontScale * 100).toInt()}%:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  @Test fun `al 100 per cento la riga ha le misure di Material e icona e badge a meta'`() = check(1f)

  @Test fun `al 200 per cento la riga ha le misure di Material e icona e badge a meta'`() = check(2f)
}
