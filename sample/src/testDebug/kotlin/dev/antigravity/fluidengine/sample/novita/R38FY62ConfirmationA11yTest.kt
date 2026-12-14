package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationTestTags
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Prove UI Compose/Robolectric per R38 · Pacchetto 18 · FY-62 ([FluidFullScreenConfirmation]):
 *  - lo strato `clickable` a tutto schermo (`dismissOnTap = true`) è uno strato fratello separato dietro i contenuti,
 *    con `onClickLabel`, `contentDescription` e azione `Dismiss` localizzati («Chiudi» in IT, «Dismiss» in EN);
 *  - nell'albero semantico unificato (`useUnmergedTree = false`) NON inghiotte la `contentDescription` di
 *    `iconContent`, né titolo/sottotitolo, né `VerticalScrollAxisRange`/`ScrollBy` della `Column`, e NON crea alcun
 *    annidamento cliccabile-dentro-cliccabile con `FluidConfirmationActionButton`;
 *  - con `dismissOnTap = false` non compare alcun nodo «Chiudi»/«Dismiss» né azione di chiusura sul fondo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h740dp-xhdpi")
class R38FY62ConfirmationA11yTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advanceFrames(ms: Int = 240) {
    repeat(((ms + 15) / 16).coerceAtLeast(1)) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun collectAll(node: SemanticsNode, out: MutableList<SemanticsNode>) {
    out += node
    for (child in node.children) collectAll(child, out)
  }

  private fun mergedTreeNodes(): List<SemanticsNode> {
    val nodes = mutableListOf<SemanticsNode>()
    collectAll(compose.onRoot(useUnmergedTree = false).fetchSemanticsNode(), nodes)
    return nodes
  }

  private fun hasDescendant(parent: SemanticsNode, predicate: (SemanticsNode) -> Boolean): Boolean {
    for (child in parent.children) {
      if (predicate(child) || hasDescendant(child, predicate)) return true
    }
    return false
  }

  private fun assertCleanMergedDismissTree(
    expectedDismissLabel: String,
    expectedIconDesc: String,
    expectedTitle: String,
    expectedSubtitle: String,
    expectedActionLabel: String,
  ) {
    val allNodes = mergedTreeNodes()
    val dismissNodes = allNodes.filter {
      it.config.getOrNull(SemanticsActions.OnClick)?.label == expectedDismissLabel
    }
    assertEquals("deve esistere esattamente un nodo di chiusura '$expectedDismissLabel'", 1, dismissNodes.size)
    val dismissNode = dismissNodes.single()
    val dismissConfig = dismissNode.config

    // 1. Etichetta, descrizione esatta e azione Dismiss sul solo nodo fratello.
    assertEquals(
      "il nodo di chiusura deve avere solo '$expectedDismissLabel' senza inghiottire iconContent o testi",
      listOf(expectedDismissLabel),
      dismissConfig.getOrNull(SemanticsProperties.ContentDescription),
    )
    val dismissAction = dismissConfig.getOrNull(SemanticsActions.Dismiss)
    assertNotNull("azione semantica Dismiss attesa per TalkBack", dismissAction)
    assertEquals("label azione Dismiss", expectedDismissLabel, dismissAction!!.label)

    // 2. Non deve assorbire VerticalScrollAxisRange / ScrollBy dalla Column dei contenuti.
    assertNull(
      "lo strato di chiusura non deve assorbire VerticalScrollAxisRange",
      dismissConfig.getOrNull(SemanticsProperties.VerticalScrollAxisRange),
    )
    assertNull(
      "lo strato di chiusura non deve assorbire ScrollBy",
      dismissConfig.getOrNull(SemanticsActions.ScrollBy),
    )
    assertNull(
      "lo strato di chiusura non deve assorbire ScrollByOffset",
      dismissConfig.getOrNull(SemanticsActions.ScrollByOffset),
    )

    // 3. Nessun annidamento cliccabile-dentro-cliccabile (es. FluidConfirmationActionButton) né contenuti dentro dismissNode.
    assertFalse(
      "il nodo di chiusura non deve avere discendenti cliccabili (nessun cliccabile-dentro-cliccabile)",
      hasDescendant(dismissNode) { it.config.contains(SemanticsActions.OnClick) },
    )
    assertFalse(
      "il nodo di chiusura non deve contenere il pulsante azione",
      hasDescendant(dismissNode) { it.config.getOrNull(SemanticsProperties.TestTag) == FluidConfirmationTestTags.ActionButton },
    )

    // 4. iconContent resta un nodo distinto nell'albero semantico unificato.
    val iconNodes = allNodes.filter {
      it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(expectedIconDesc) == true
    }
    assertEquals("iconContent '$expectedIconDesc' deve restare un nodo autonomo", 1, iconNodes.size)
    assertTrue("iconContent non deve essere fuso col nodo di chiusura", iconNodes.single().id != dismissNode.id)

    // 5. Blocco testo (LiveRegionMode.Polite) e pulsante azione restano distinti e senza antenato cliccabile.
    val liveNodes = allNodes.filter { it.config.getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite }
    assertEquals("un solo blocco LiveRegion Polite", 1, liveNodes.size)
    val liveText = liveNodes.single().config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
    assertTrue("titolo presente nel blocco LiveRegion: $liveText", expectedTitle in liveText)
    assertTrue("sottotitolo presente nel blocco LiveRegion: $liveText", expectedSubtitle in liveText)

    val actionNode = allNodes.singleOrNull {
      it.config.getOrNull(SemanticsProperties.TestTag) == FluidConfirmationTestTags.ActionButton
    }
    assertNotNull("pulsante azione presente nell'albero unificato", actionNode)
    assertEquals(Role.Button, actionNode!!.config.getOrNull(SemanticsProperties.Role))
    assertEquals(listOf(expectedActionLabel), actionNode.config.getOrNull(SemanticsProperties.Text)?.map { it.text })
    var ancestor = actionNode.parent
    while (ancestor != null) {
      assertFalse(
        "FluidConfirmationActionButton non deve avere alcun antenato cliccabile (trovato id=${ancestor.id})",
        ancestor.config.contains(SemanticsActions.OnClick),
      )
      ancestor = ancestor.parent
    }
  }

  @Test
  fun `in italiano lo strato dismissOnTap e fratello separato con onClickLabel Chiudi senza inghiottire contenuti ne annidare cliccabili`() {
    compose.mainClock.autoAdvance = false
    var dismissed = 0
    var actionClicks = 0

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) {
          FluidFullScreenConfirmation(
            visible = true,
            title = "Collegamento riuscito",
            subtitle = "Pronto per iniziare.",
            preset = FluidConfirmationPreset.Success,
            actionLabel = "Continua",
            onAction = { actionClicks++ },
            holdDurationMs = null,
            dismissOnTap = true,
            onDismiss = { dismissed++ },
            iconContent = { _, _ ->
              Box(
                Modifier
                  .size(32.dp)
                  .semantics { contentDescription = "Icona di successo" },
              )
            },
          )
        }
      }
    }
    advanceFrames(360)

    assertCleanMergedDismissTree(
      expectedDismissLabel = "Chiudi",
      expectedIconDesc = "Icona di successo",
      expectedTitle = "Collegamento riuscito",
      expectedSubtitle = "Pronto per iniziare.",
      expectedActionLabel = "Continua",
    )

    // Il pulsante azione scatta indipendentemente dal fondo.
    compose.onNodeWithTag(FluidConfirmationTestTags.ActionButton).performClick()
    advanceFrames(48)
    assertEquals(1, actionClicks)
    assertEquals(0, dismissed)

    // Il nodo fratello di chiusura risponde a OnClick.
    compose.onNodeWithContentDescription("Chiudi").performSemanticsAction(SemanticsActions.OnClick)
    advanceFrames(48)
    assertEquals(1, dismissed)

    // Un tap diretto sul fondo (angolo in alto) e uno al centro (sopra la Column) chiudono esattamente una volta ciascuno.
    compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).performTouchInput { click(Offset(20f, 20f)) }
    advanceFrames(48)
    assertEquals("tap su sfondo chiude una sola volta", 2, dismissed)

    compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).performTouchInput { click() }
    advanceFrames(48)
    assertEquals("tap su area centrale chiude una sola volta", 3, dismissed)
  }

  @Test
  @Config(sdk = [35], qualifiers = "en-w412dp-h740dp-xhdpi")
  fun `in inglese lo strato dismissOnTap e fratello separato con onClickLabel Dismiss e azione Dismiss`() {
    compose.mainClock.autoAdvance = false
    var dismissed = 0

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) {
          FluidFullScreenConfirmation(
            visible = true,
            title = "Connected",
            subtitle = "Ready to go.",
            preset = FluidConfirmationPreset.Success,
            actionLabel = "Continue",
            onAction = {},
            holdDurationMs = null,
            dismissOnTap = true,
            onDismiss = { dismissed++ },
            iconContent = { _, _ ->
              Box(
                Modifier
                  .size(32.dp)
                  .semantics { contentDescription = "Success icon" },
              )
            },
          )
        }
      }
    }
    advanceFrames(360)

    assertCleanMergedDismissTree(
      expectedDismissLabel = "Dismiss",
      expectedIconDesc = "Success icon",
      expectedTitle = "Connected",
      expectedSubtitle = "Ready to go.",
      expectedActionLabel = "Continue",
    )

    compose.onNodeWithContentDescription("Dismiss").performSemanticsAction(SemanticsActions.Dismiss)
    advanceFrames(48)
    assertEquals(1, dismissed)
  }

  @Test
  fun `con dismissOnTap spento nessun nodo espone Chiudi Dismiss o OnClick sul fondo`() {
    compose.mainClock.autoAdvance = false

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) {
          FluidFullScreenConfirmation(
            visible = true,
            title = "Confermato",
            subtitle = "Operazione completata.",
            preset = FluidConfirmationPreset.Success,
            actionLabel = "Continua",
            onAction = {},
            holdDurationMs = null,
            dismissOnTap = false,
            onDismiss = {},
            iconContent = { _, _ ->
              Box(
                Modifier
                  .size(32.dp)
                  .semantics { contentDescription = "Icona di successo" },
              )
            },
          )
        }
      }
    }
    advanceFrames(360)

    val allNodes = mergedTreeNodes()
    val spuriousDismissLabel = allNodes.filter { node ->
      val descs = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
      val clickLbl = node.config.getOrNull(SemanticsActions.OnClick)?.label
      descs.any { it.equals("Chiudi", ignoreCase = true) || it.equals("Dismiss", ignoreCase = true) } ||
        clickLbl.equals("Chiudi", ignoreCase = true) ||
        clickLbl.equals("Dismiss", ignoreCase = true) ||
        node.config.contains(SemanticsActions.Dismiss)
    }
    assertTrue("con dismissOnTap = false nessun nodo 'Chiudi'/'Dismiss' deve esistere: $spuriousDismissLabel", spuriousDismissLabel.isEmpty())

    val overlayConfig = compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).fetchSemanticsNode().config
    assertNull("con dismissOnTap = false nessuna azione OnClick sul contenitore Overlay", overlayConfig.getOrNull(SemanticsActions.OnClick))

    val clickableNodes = allNodes.filter { it.config.contains(SemanticsActions.OnClick) }
    assertEquals("l'unico nodo cliccabile deve essere il pulsante azione", 1, clickableNodes.size)
    assertEquals(
      FluidConfirmationTestTags.ActionButton,
      clickableNodes.single().config.getOrNull(SemanticsProperties.TestTag),
    )
  }
}
