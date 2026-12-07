package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidBadge
import dev.antigravity.fluidengine.ui.fluid.FluidGlassBadge
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectHost
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidCard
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
 * F8.145b (Ondata C · P8) · Test UI Robolectric per [FluidSelect] (su vero campo SDF AGSL `GlassBody8`),
 * [FluidBadge] (`glass = true`) e [FluidGlassBadge]:
 * - apertura/selezione/disabilitato/chiusura di [FluidSelect] sia standalone (`Popup`) sia in [FluidSelectHost]
 *   con nodo accessibile `Role.DropdownList` unico (zero semantica duplicata dallo specchio visivo);
 * - flip automatico verso l'alto vicino al fondo dello schermo;
 * - supporto RTL (`LayoutDirection.Rtl`);
 * - rispetto di `reducedMotion`;
 * - leggibilità al 100% e 200% `fontScale` in chiaro e in scuro con zero sovrapposizioni;
 * - non-regressione di [FluidBadge] classico di default (`glass = false`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h720dp-xhdpi")
class F8p145SelectAndBadgeUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun setUp() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After
  fun tearDown() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceFrames(count: Int) = repeat(count) { stepFrame() }

  private val demoOptions = listOf(
    FluidSelectOption("automatico", "Automatico", supportingText = "Segue le impostazioni di sistema"),
    FluidSelectOption("chiaro", "Chiaro", supportingText = "Superfici luminose e nitide"),
    FluidSelectOption("scuro", "Scuro", supportingText = "Contrasto riposante la sera"),
    FluidSelectOption("alto_contrasto", "Contrasto elevato", supportingText = "Opzione bloccata dal profilo", enabled = false),
  )

  @Composable
  private fun SelectShowcaseScene(
    dark: Boolean,
    selected: String?,
    onSelect: (String) -> Unit,
    fontScale: Float = 1f,
    reducedMotion: Boolean = false,
    nearBottom: Boolean = false,
    useHost: Boolean = true,
    rtl: Boolean = false,
  ) {
    val settings = remember(dark) {
      EngineSettings(
        themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
        dynamicColorEnabled = false,
      )
    }
    FluidTheme(settings = settings) {
      val baseDensity = LocalDensity.current
      val effectiveDensity = remember(baseDensity, fontScale) {
        Density(density = baseDensity.density, fontScale = fontScale)
      }
      val policy = if (reducedMotion) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current
      val layoutDir = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
      val bgTop = if (dark) Color(0xFF0E1422) else Color(0xFFEAF0FB)
      val bgMid = if (dark) Color(0xFF172034) else Color(0xFFF6F8FC)
      val bgBot = if (dark) Color(0xFF121826) else Color(0xFFE6EEF9)
      val accentA = if (dark) Color(0xFF2D6CDF) else Color(0xFF6BA3F7)
      val accentB = if (dark) Color(0xFF7B42A3) else Color(0xFFCFA2EE)
      val accentC = if (dark) Color(0xFF247A68) else Color(0xFF7AD3BE)

      CompositionLocalProvider(
        LocalDensity provides effectiveDensity,
        LocalFluidMotionPolicy provides policy,
        LocalLayoutDirection provides layoutDir,
      ) {
        val backdrop = rememberGlassBackdrop()
        val body: @Composable () -> Unit = {
          Box(Modifier.fillMaxSize()) {
            Column(
              modifier = Modifier
                .fillMaxSize()
                .glassBackdropSource(backdrop)
                .background(Brush.verticalGradient(listOf(bgTop, bgMid, bgBot)))
                .padding(horizontal = 20.dp, vertical = 28.dp),
              verticalArrangement = if (nearBottom) Arrangement.Bottom else Arrangement.spacedBy(16.dp),
            ) {
              if (!nearBottom) {
                Text(
                  text = "Aspetto e vetro",
                  style = MaterialTheme.typography.headlineMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                )

                FluidSelect(
                  options = demoOptions,
                  selected = selected,
                  onSelect = onSelect,
                  label = "Modalità tema",
                  placeholder = "Scegli una modalità",
                  backdrop = backdrop,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("select-control"),
                )

                listOf(
                  Triple("Profilo di sistema", "Vetro calibrato • 60 fps", accentA),
                  Triple("Sincronizzazione nuvola", "Aggiornato 2 minuti fa", accentB),
                  Triple("Risparmio visivo", "Contrasto adattivo ≥ 4,5:1", accentC),
                ).forEach { (title, subtitle, chipColor) ->
                  FluidCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(14.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Box(
                        Modifier
                          .size(36.dp)
                          .clip(ContinuousCornerShape(11.dp))
                          .background(chipColor),
                      )
                      Spacer(Modifier.width(12.dp))
                      Column(Modifier.weight(1f)) {
                        Text(
                          text = title,
                          style = MaterialTheme.typography.titleMedium,
                          fontWeight = FontWeight.SemiBold,
                          color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                          text = subtitle,
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                    }
                  }
                }
              } else {
                Spacer(Modifier.height(16.dp))
                FluidSelect(
                  options = demoOptions,
                  selected = selected,
                  onSelect = onSelect,
                  label = "Modalità tema",
                  placeholder = "Scegli una modalità",
                  backdrop = backdrop,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("select-control"),
                )
              }
            }
          }
        }

        if (useHost) {
          FluidSelectHost(modifier = Modifier.fillMaxSize()) { body() }
        } else {
          body()
        }
      }
    }
  }

  @Composable
  private fun BadgeShowcaseScene(
    dark: Boolean,
    counter: Int,
    fontScale: Float = 1f,
  ) {
    val settings = remember(dark) {
      EngineSettings(
        themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
        dynamicColorEnabled = false,
      )
    }
    FluidTheme(settings = settings) {
      val baseDensity = LocalDensity.current
      val effectiveDensity = remember(baseDensity, fontScale) {
        Density(density = baseDensity.density, fontScale = fontScale)
      }
      val bgTop = if (dark) Color(0xFF0E1320) else Color(0xFFEDF2FA)
      val bgBot = if (dark) Color(0xFF171E2E) else Color(0xFFE4ECF7)

      val isLargeFont = fontScale > 1.5f
      CompositionLocalProvider(LocalDensity provides effectiveDensity) {
        val backdrop = rememberGlassBackdrop()
        Column(
          modifier = Modifier
            .fillMaxSize()
            .glassBackdropSource(backdrop)
            .background(Brush.verticalGradient(listOf(bgTop, bgBot)))
            .padding(horizontal = 18.dp, vertical = if (isLargeFont) 14.dp else 22.dp),
          verticalArrangement = Arrangement.spacedBy(if (isLargeFont) 10.dp else 14.dp),
        ) {
          Text(
            text = if (isLargeFont) "Scala 200%" else if (dark) "FluidBadge · Tema scuro" else "FluidBadge · Tema chiaro",
            style = if (isLargeFont) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )

          FluidCard(modifier = Modifier.fillMaxWidth()) {
            Column(
              Modifier.padding(if (isLargeFont) 10.dp else 14.dp),
              verticalArrangement = Arrangement.spacedBy(if (isLargeFont) 6.dp else 10.dp),
            ) {
              Text(
                text = "Classico (di serie, glass = false)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                FluidBadge(modifier = Modifier.testTag("badge-classic-dot"))
                FluidBadge(count = counter, modifier = Modifier.testTag("badge-classic-count"))
                FluidBadge(count = 12, color = Color(0xFF34C759))
                FluidBadge(count = 120, color = Color(0xFFE53935))
              }
            }
          }

          FluidCard(modifier = Modifier.fillMaxWidth()) {
            Column(
              Modifier.padding(if (isLargeFont) 10.dp else 14.dp),
              verticalArrangement = Arrangement.spacedBy(if (isLargeFont) 6.dp else 10.dp),
            ) {
              Text(
                text = "Vetro (FluidBadge glass = true)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                FluidBadge(glass = true, backdrop = backdrop, modifier = Modifier.testTag("badge-glass-dot"))
                FluidBadge(count = counter, glass = true, backdrop = backdrop, modifier = Modifier.testTag("badge-glass-count"))
                FluidBadge(count = 12, color = Color(0xFF34C759), glass = true, backdrop = backdrop)
                FluidBadge(count = 120, color = Color(0xFFE53935), glass = true, backdrop = backdrop, modifier = Modifier.testTag("badge-glass-99plus"))
              }
            }
          }

          FluidCard(modifier = Modifier.fillMaxWidth()) {
            Column(
              Modifier.padding(if (isLargeFont) 10.dp else 14.dp),
              verticalArrangement = Arrangement.spacedBy(if (isLargeFont) 6.dp else 10.dp),
            ) {
              Text(
                text = "FluidGlassBadge",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                FluidGlassBadge(text = "Nuovo", backdrop = backdrop, modifier = Modifier.testTag("glass-badge-nuovo"))
                FluidGlassBadge(text = "Beta", color = Color(0xFF5856D6), backdrop = backdrop, modifier = Modifier.testTag("glass-badge-beta"))
                FluidGlassBadge(text = "Pro", color = Color(0xFFD84315), backdrop = backdrop)
              }
            }
          }
        }
      }
    }
  }

  // --- Test funzionali, semantica SDF unificata e accessibilità -----------------------------------------------------

  @Test
  fun standaloneSelectOpensSelectsIgnoresDisabledAndClosesCleanly() {
    var selected by mutableStateOf<String?>("automatico")
    compose.setContent {
      SelectShowcaseScene(
        dark = false,
        selected = selected,
        onSelect = { selected = it },
        useHost = false,
      )
    }
    advanceFrames(6)

    val trigger = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
    trigger.assertIsDisplayed()
    assertEquals(0, compose.onAllNodesWithText("Contrasto riposante la sera").fetchSemanticsNodes().size)

    // Apertura organica rallentata 1,5× (~420–460 ms = 28–36 frame da 16 ms).
    trigger.performClick()
    advanceFrames(36)
    compose.onNodeWithText("Scuro").assertIsDisplayed()
    compose.onNodeWithText("Contrasto elevato").assertIsDisplayed()

    // Opzione disabilitata: il tocco non la seleziona e non chiude la tendina.
    compose.onNodeWithText("Contrasto elevato").performClick()
    advanceFrames(4)
    assertEquals("automatico", selected)
    compose.onNodeWithText("Scuro").assertIsDisplayed()

    // Selezione di un'opzione abilitata: aggiorna il valore e richiude entro ~330–400 ms (28 frame da 16 ms).
    compose.onNodeWithText("Scuro").performClick()
    advanceFrames(28)
    assertEquals("scuro", selected)
    assertEquals(
      "la tendina doveva chiudersi e smontarsi entro ~420 ms",
      0,
      compose.onAllNodesWithText("Contrasto riposante la sera").fetchSemanticsNodes().size,
    )
  }

  @Test
  fun hostedSelectKeepsSingleDropdownSemanticsWhileUnifiedSdfOverlayIsOpen() {
    var selected by mutableStateOf<String?>("automatico")
    compose.setContent {
      SelectShowcaseScene(
        dark = true,
        selected = selected,
        onSelect = { selected = it },
        useHost = true,
      )
    }
    advanceFrames(6)

    val dropdownMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList)
    assertEquals(1, compose.onAllNodes(dropdownMatcher).fetchSemanticsNodes().size)

    compose.onNode(dropdownMatcher).performClick()
    advanceFrames(36)

    // Lo specchio visivo del trigger sul campo SDF GlassBody8 ha semantica nascosta:
    // rimane un solo nodo Role.DropdownList per TalkBack.
    assertEquals(1, compose.onAllNodes(dropdownMatcher).fetchSemanticsNodes().size)
    compose.onNodeWithText("Chiaro").assertIsDisplayed()

    compose.onNodeWithText("Chiaro").performClick()
    advanceFrames(28)
    assertEquals("chiaro", selected)
    assertEquals(0, compose.onAllNodesWithText("Superfici luminose e nitide").fetchSemanticsNodes().size)
  }

  @Test
  fun selectNearBottomFlipsUpwardAboveTrigger() {
    var selected by mutableStateOf<String?>("chiaro")
    compose.setContent {
      SelectShowcaseScene(
        dark = true,
        selected = selected,
        onSelect = { selected = it },
        nearBottom = true,
        useHost = true,
      )
    }
    advanceFrames(6)

    val triggerNode = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
    val triggerBounds = triggerNode.getUnclippedBoundsInRoot()
    triggerNode.performClick()
    advanceFrames(36)

    val optionBounds = compose.onNodeWithText("Automatico").getUnclippedBoundsInRoot()
    assertTrue(
      "vicino al fondo la tendina deve aprirsi sopra al trigger (opzione bottom=${optionBounds.bottom}, trigger top=${triggerBounds.top})",
      optionBounds.bottom <= triggerBounds.top,
    )

    compose.onNodeWithText("Automatico").performClick()
    advanceFrames(28)
    assertEquals("automatico", selected)
  }

  @Test
  fun selectWorksInRtlLayout() {
    var selected by mutableStateOf<String?>("automatico")
    compose.setContent {
      SelectShowcaseScene(
        dark = false,
        selected = selected,
        onSelect = { selected = it },
        useHost = true,
        rtl = true,
      )
    }
    advanceFrames(6)

    val trigger = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
    trigger.performClick()
    advanceFrames(36)
    compose.onNodeWithText("Scuro").assertIsDisplayed()
    compose.onNodeWithText("Scuro").performClick()
    advanceFrames(28)
    assertEquals("scuro", selected)
  }

  @Test
  fun selectRespectsReducedMotion() {
    var selected by mutableStateOf<String?>("automatico")
    compose.setContent {
      SelectShowcaseScene(
        dark = false,
        selected = selected,
        onSelect = { selected = it },
        reducedMotion = true,
        useHost = true,
      )
    }
    advanceFrames(4)

    val trigger = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
    trigger.performClick()
    advanceFrames(8)
    compose.onNodeWithText("Chiaro").assertIsDisplayed()

    compose.onNodeWithText("Chiaro").performClick()
    advanceFrames(10)
    assertEquals("chiaro", selected)
    assertEquals(0, compose.onAllNodesWithText("Superfici luminose e nitide").fetchSemanticsNodes().size)
  }

  @Test
  fun selectAndBadgesScaleCleanlyAt100And200FontScaleWithoutOverlap() {
    var fontScale by mutableStateOf(1f)
    var dark by mutableStateOf(false)
    var selected by mutableStateOf<String?>("automatico")

    compose.setContent {
      SelectShowcaseScene(
        dark = dark,
        selected = selected,
        onSelect = { selected = it },
        fontScale = fontScale,
        useHost = true,
      )
    }
    advanceFrames(6)
    val trigger100 = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
    val h100 = trigger100.getUnclippedBoundsInRoot().let { it.bottom - it.top }

    compose.runOnUiThread {
      fontScale = 2f
      dark = true
    }
    advanceFrames(6)
    val trigger200 = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
    val h200 = trigger200.getUnclippedBoundsInRoot().let { it.bottom - it.top }
    assertTrue("al 200% il trigger deve crescere senza tagliare ($h200 > $h100)", h200 > h100)

    trigger200.performClick()
    advanceFrames(36)
    val b0 = compose.onNodeWithText("Segu", substring = true).getUnclippedBoundsInRoot()
    val b1 = compose.onNodeWithText("Superfici luminose", substring = true).getUnclippedBoundsInRoot()
    assertTrue("nessuna sovrapposizione verticale tra le righe al 200% ($b0 vs $b1)", b0.bottom <= b1.top + 1.dp)
  }

  @Test
  fun classicAndGlassBadgesRenderAndGrowAt200FontScale() {
    var fontScale by mutableStateOf(1f)
    var counter by mutableIntStateOf(12)

    compose.setContent {
      BadgeShowcaseScene(dark = false, counter = counter, fontScale = fontScale)
    }
    advanceFrames(6)

    val classicDot = compose.onNodeWithTag("badge-classic-dot").getUnclippedBoundsInRoot()
    assertEquals("pallino classico invariato a 8 dp", 8f, (classicDot.bottom - classicDot.top).value, 0.8f)

    val classicCount = compose.onNodeWithTag("badge-classic-count").getUnclippedBoundsInRoot()
    assertTrue("capsula classica alta almeno 16 dp", (classicCount.bottom - classicCount.top).value >= 15.5f)

    val glassDot = compose.onNodeWithTag("badge-glass-dot").getUnclippedBoundsInRoot()
    assertEquals("pallino vetro 10 dp", 10f, (glassDot.bottom - glassDot.top).value, 0.8f)

    val nuovo100 = compose.onNodeWithTag("glass-badge-nuovo").getUnclippedBoundsInRoot()
    val count100 = compose.onNodeWithTag("badge-glass-99plus").getUnclippedBoundsInRoot()

    compose.runOnUiThread { fontScale = 2f }
    advanceFrames(6)

    val nuovo200 = compose.onNodeWithTag("glass-badge-nuovo").getUnclippedBoundsInRoot()
    val count200 = compose.onNodeWithTag("badge-glass-99plus").getUnclippedBoundsInRoot()

    assertTrue(
      "FluidGlassBadge('Nuovo') deve allargarsi al 200% (${nuovo200.right - nuovo200.left} > ${nuovo100.right - nuovo100.left})",
      (nuovo200.right - nuovo200.left) > (nuovo100.right - nuovo100.left),
    )
    assertTrue(
      "FluidBadge(99+, glass=true) deve crescere in altezza al 200% (${count200.bottom - count200.top} > ${count100.bottom - count100.top})",
      (count200.bottom - count200.top) > (count100.bottom - count100.top),
    )
  }
}
