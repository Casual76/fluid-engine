package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationTestTags
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSweepController
import dev.antigravity.fluidengine.ui.fluid.FluidSweepHost
import dev.antigravity.fluidengine.ui.fluid.FluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.FluidSweepPalette
import dev.antigravity.fluidengine.ui.fluid.FluidSweepPhase
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Lock
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.fluid.icons.Shield
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSweepController
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Prove UI Compose/Robolectric per F8.146b · Ondata C · P9 (`FluidSweep` nato dal tasto premuto +
 * `FluidFullScreenConfirmation` con `GlassBody8` / `fluidPhysicsSurfaceInked`):
 *  - `Modifier.fluidSweepOrigin()` cattura la posizione reale del tasto premuto e lancia `triggerFromButton`;
 *  - Rendering di `FluidSweepHost` (da tasto `FromButton` e da bordo `Top`, `reducedMotion`, rilascio input);
 *  - Rendering e interazione di `FluidFullScreenConfirmation` (`Success`, `Sent`, `SignedIn`, `Custom`, aptica
 *    sincronizzata, TalkBack `LiveRegionMode.Polite`, auto-dismiss, tap/action dismiss, `reducedMotion`, e verifica
 *    al **200% `fontScale`** in chiaro e scuro).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h740dp-xhdpi")
class F8p146SweepAndConfirmationUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var rootView: View

  private class RecordingHaptics : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Composition
    val events = mutableListOf<FluidHapticEvent>()
    override fun play(event: FluidHapticEvent) {
      events += event
    }
  }

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceFrames(ms: Int) {
    repeat(((ms + 15) / 16).coerceAtLeast(1)) { stepFrame() }
  }

  private fun captureWindowBitmap(): Bitmap {
    val bitmap = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(
      compose.activity.window,
      android.graphics.Rect(0, 0, rootView.width, rootView.height),
      bitmap,
      { result = it },
      Handler(Looper.getMainLooper()),
    )
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun meanPixelDiff(a: Bitmap, b: Bitmap): Double {
    var sum = 0L
    var count = 0L
    val step = 6
    var y = 0
    while (y < a.height) {
      var x = 0
      while (x < a.width) {
        val pa = a.getPixel(x, y)
        val pb = b.getPixel(x, y)
        sum += abs(((pa shr 16) and 0xFF) - ((pb shr 16) and 0xFF))
        sum += abs(((pa shr 8) and 0xFF) - ((pb shr 8) and 0xFF))
        sum += abs((pa and 0xFF) - (pb and 0xFF))
        count += 3
        x += step
      }
      y += step
    }
    return sum.toDouble() / count.coerceAtLeast(1L)
  }

  @Composable
  private fun TestHarness(
    dark: Boolean = false,
    fontScale: Float = 1f,
    reducedMotion: Boolean = false,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    haptics: FluidHaptics = remember { RecordingHaptics() },
    content: @Composable () -> Unit,
  ) {
    val density = LocalDensity.current
    val settings = remember(dark) {
      EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
    }
    FluidTheme(settings = settings) {
      rootView = LocalView.current
      CompositionLocalProvider(
        LocalDensity provides Density(density.density, fontScale),
        LocalLayoutDirection provides layoutDirection,
        LocalFluidLabels provides FluidLabels(),
        LocalFluidMotionPolicy provides FluidMotionPolicy(if (reducedMotion) 0f else 1f),
        LocalFluidHaptics provides haptics,
      ) {
        content()
      }
    }
  }

  @Composable
  private fun RealisticAppScreen(
    dark: Boolean,
    primaryButtonLabel: String = "Conferma e invia",
    onPrimaryClick: () -> Unit = {},
  ) {
    val bgBrush = if (dark) {
      Brush.verticalGradient(listOf(Color(0xFF0E1320), Color(0xFF151C2D), Color(0xFF101522)))
    } else {
      Brush.verticalGradient(listOf(Color(0xFFEEF3FC), Color(0xFFF7F9FE), Color(0xFFF0F4FA)))
    }
    val cardBg = if (dark) Color(0xFF1A2234) else Color.White
    val primaryText = if (dark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val secondaryText = if (dark) Color(0xFF94A3B8) else Color(0xFF475569)
    val accent = if (dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val dividerColor = if (dark) Color.White.copy(alpha = 0.08f) else Color(0xFF0F172A).copy(alpha = 0.08f)

    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(bgBrush)
        .padding(horizontal = 20.dp, vertical = 28.dp),
    ) {
      Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column {
              Text(text = "Pampa Pay", style = MaterialTheme.typography.labelLarge, color = accent)
              Text(
                text = "Riepilogo invio",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = primaryText,
              )
            }
            Box(
              modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = if (dark) 0.20f else 0.12f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(imageVector = FluidIcons.Shield, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            }
          }

          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = ContinuousCornerShape(FluidRadius.Card),
            color = cardBg,
            tonalElevation = 0.dp,
            shadowElevation = if (dark) 0.dp else 2.dp,
          ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(text = "Importo immediato", style = MaterialTheme.typography.labelMedium, color = secondaryText)
              Text(
                text = "€ 128,50",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = primaryText,
              )
              Text(
                text = "Commissione azzerata · Accredito istantaneo",
                style = MaterialTheme.typography.bodyMedium,
                color = if (dark) Color(0xFF34D399) else Color(0xFF047857),
              )
            }
          }

          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = ContinuousCornerShape(FluidRadius.Card),
            color = cardBg,
            tonalElevation = 0.dp,
            shadowElevation = if (dark) 0.dp else 1.dp,
          ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
              DetailRow(FluidIcons.Send, accent, "Destinatario", "Studio Design Milano", primaryText, secondaryText, dark)
              HorizontalDivider(modifier = Modifier.padding(start = 62.dp), color = dividerColor)
              DetailRow(
                FluidIcons.Lock,
                if (dark) Color(0xFF34D399) else Color(0xFF059669),
                "Protezione",
                "Verifica biometrica attiva",
                primaryText,
                secondaryText,
                dark,
              )
              HorizontalDivider(modifier = Modifier.padding(start = 62.dp), color = dividerColor)
              DetailRow(
                FluidIcons.Check,
                if (dark) Color(0xFFA78BFA) else Color(0xFF6D28D9),
                "Ricevuta",
                "Archivio automatico",
                primaryText,
                secondaryText,
                dark,
              )
            }
          }
        }

        // Pulsante primario in fondo collegato in 1 riga con Modifier.fluidSweepOrigin().
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .testTag("sweep_primary_button")
            .fluidSweepOrigin()
            .fluidPressable(onClick = onPrimaryClick)
            .clip(FluidCapsuleShape)
            .background(accent)
            .padding(vertical = 16.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = primaryButtonLabel,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
          )
        }
      }
    }
  }

  @Composable
  private fun DetailRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    value: String,
    primaryText: Color,
    secondaryText: Color,
    dark: Boolean,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(ContinuousCornerShape(10.dp))
          .background(iconTint.copy(alpha = if (dark) 0.18f else 0.12f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column {
        Text(text = title, style = MaterialTheme.typography.labelMedium, color = secondaryText)
        Text(text = value, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = primaryText)
      }
    }
  }

  // --- 1. FluidSweepHost + Modifier.fluidSweepOrigin: partenza reale dal tasto premuto + rilascio input ----------

  @Test
  fun `FluidSweepHost parte dal tasto premuto con fluidSweepOrigin, anima anche da bordo e rilascia gli input`() {
    compose.mainClock.autoAdvance = false
    lateinit var controller: FluidSweepController
    var midpoints = 0
    var finished = 0
    var buttonClicks by mutableIntStateOf(0)

    compose.setContent {
      TestHarness(dark = false) {
        controller = rememberFluidSweepController()
        FluidSweepHost(controller = controller) {
          RealisticAppScreen(
            dark = false,
            onPrimaryClick = {
              buttonClicks++
              controller.triggerFromButton(
                palette = FluidSweepPalette.Emerald,
                durationMs = 420,
                anticipateMs = 60,
                onMidpoint = { midpoints++ },
                onFinished = { finished++ },
              )
            },
          )
        }
      }
    }
    advanceFrames(48)
    val restBitmap = captureWindowBitmap()

    // 1. Tocco reale sul pulsante primario -> cattura automatica della sagoma e onda FromButton.
    compose.onNodeWithTag("sweep_primary_button").performClick()
    advanceFrames(200)
    assertEquals(1, buttonClicks)
    assertTrue("onda dal tasto in corso a 200 ms", controller.isRunning)
    val capturedOrigin = controller.activeOrigin as? FluidSweepOrigin.FromButton
    assertNotNull("l'onda deve nascere da FluidSweepOrigin.FromButton", capturedOrigin)
    assertTrue(
      "il centro catturato deve stare nella fascia del pulsante in basso (y=${capturedOrigin!!.center.y})",
      capturedOrigin.center.y > 0.78f,
    )
    val midBtnBitmap = captureWindowBitmap()
    val diffBtn = meanPixelDiff(restBitmap, midBtnBitmap)
    assertTrue("l'onda nata dal tasto deve disegnare pixel visibili (diff=$diffBtn)", diffBtn > 1.2)

    advanceFrames(480)
    assertFalse("onda terminata e rientrata in Idle", controller.isRunning)
    assertEquals(FluidSweepPhase.Idle, controller.phase)
    assertEquals(1, midpoints)
    assertEquals(1, finished)

    // 2. Onda ampia organica dal bordo superiore (Iris).
    compose.runOnIdle {
      controller.trigger(
        origin = FluidSweepOrigin.Top,
        palette = FluidSweepPalette.Iris,
        durationMs = 420,
        anticipateMs = 80,
        onMidpoint = { midpoints++ },
        onFinished = { finished++ },
      )
    }
    advanceFrames(260)
    val midTopBitmap = captureWindowBitmap()
    val diffTop = meanPixelDiff(restBitmap, midTopBitmap)
    assertTrue("l'onda Top deve disegnare pixel visibili (diff=$diffTop)", diffTop > 1.2)

    advanceFrames(460)
    assertEquals(FluidSweepPhase.Idle, controller.phase)
    assertEquals(2, midpoints)
    assertEquals(2, finished)

    // Nessun blocco degli input dopo il termine dell'onda.
    compose.onNodeWithTag("sweep_primary_button").performClick()
    advanceFrames(32)
    assertEquals(2, buttonClicks)
  }

  // --- 2. FluidSweepHost con reducedMotion -----------------------------------------------------------------------

  @Test
  fun `FluidSweepHost con reducedMotion rispetta i callback senza lean`() {
    compose.mainClock.autoAdvance = false
    lateinit var controller: FluidSweepController
    var mid = 0
    var done = 0

    compose.setContent {
      TestHarness(dark = true, reducedMotion = true) {
        controller = rememberFluidSweepController()
        FluidSweepHost(controller = controller) {
          RealisticAppScreen(dark = true)
        }
      }
    }
    advanceFrames(32)
    compose.runOnIdle {
      controller.triggerFromButton(
        palette = FluidSweepPalette.Ocean,
        onMidpoint = { mid++ },
        onFinished = { done++ },
      )
    }
    advanceFrames(450)
    assertEquals(1, mid)
    assertEquals(1, done)
    assertEquals(FluidSweepPhase.Idle, controller.phase)
  }

  // --- 3. FluidFullScreenConfirmation: onda dal tasto + medaglione + aptica + TalkBack + auto-dismiss ------------

  @Test
  fun `FluidFullScreenConfirmation mostra medaglione, suona aptica, annuncia TalkBack e si chiude da sola`() {
    compose.mainClock.autoAdvance = false
    val haptics = RecordingHaptics()
    var visible by mutableStateOf(false)
    var dismissed = 0

    compose.setContent {
      TestHarness(dark = false, haptics = haptics) {
        val sweepController = rememberFluidSweepController()
        FluidSweepHost(controller = sweepController) {
          Box(Modifier.fillMaxSize()) {
            RealisticAppScreen(dark = false, onPrimaryClick = { visible = true })
            FluidFullScreenConfirmation(
              visible = visible,
              title = "Pagamento confermato",
              subtitle = "Ricevuta salvata nel tuo archivio.",
              preset = FluidConfirmationPreset.Success,
              holdDurationMs = 500L,
              onDismiss = {
                dismissed++
                visible = false
              },
            )
          }
        }
      }
    }
    advanceFrames(32)

    // L'utente preme il tasto -> parte la conferma dalla sua posizione reale.
    compose.onNodeWithTag("sweep_primary_button").performClick()
    advanceFrames(480)
    compose.onNodeWithTag(FluidConfirmationTestTags.Medallion, useUnmergedTree = true).assertIsDisplayed()
    compose.onNodeWithText("Pagamento confermato", useUnmergedTree = true).assertIsDisplayed()
    compose.onNodeWithText("Ricevuta salvata nel tuo archivio.", useUnmergedTree = true).assertIsDisplayed()
    assertTrue("deve aver suonato FluidHapticEvent.Success: ${haptics.events}", FluidHapticEvent.Success in haptics.events)

    compose.onNode(
      SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
    ).assertIsDisplayed()

    // Dopo holdDurationMs + chiusura ariosa si chiude automaticamente.
    advanceFrames(1100)
    assertEquals(1, dismissed)
    assertFalse(visible)
  }

  // --- 4. FluidFullScreenConfirmation: pulsante azione, tap-to-dismiss e reducedMotion ---------------------------

  @Test
  fun `FluidFullScreenConfirmation gestisce pulsante azione, tap-to-dismiss e reducedMotion`() {
    compose.mainClock.autoAdvance = false
    var visible by mutableStateOf(true)
    var actionClicks = 0
    var dismissals = 0
    var reduced by mutableStateOf(false)
    var preset by mutableStateOf<FluidConfirmationPreset>(FluidConfirmationPreset.SignedIn)

    compose.setContent {
      TestHarness(dark = true, reducedMotion = reduced) {
        Box(Modifier.fillMaxSize()) {
          RealisticAppScreen(dark = true)
          FluidFullScreenConfirmation(
            visible = visible,
            title = "Accesso verificato",
            subtitle = "Dispositivo riconosciuto in sicurezza.",
            preset = preset,
            actionLabel = "Continua",
            onAction = {
              actionClicks++
              visible = false
            },
            onDismiss = {
              dismissals++
              visible = false
            },
          )
        }
      }
    }

    advanceFrames(640)
    compose.onNodeWithTag(FluidConfirmationTestTags.ActionButton).assertIsDisplayed().performClick()
    advanceFrames(360)
    assertEquals(1, actionClicks)
    assertFalse(visible)

    compose.runOnIdle {
      reduced = true
      preset = FluidConfirmationPreset.Custom(icon = FluidIcons.Star, palette = FluidSweepPalette.Sunset)
      visible = true
    }
    advanceFrames(240)
    compose.onNodeWithTag(FluidConfirmationTestTags.Overlay).performTouchInput { click() }
    advanceFrames(240)
    assertEquals(1, dismissals)
    assertFalse(visible)
  }

  // --- 5. FluidFullScreenConfirmation al 200% fontScale chiaro e scuro ------------------------------------------

  @Test
  fun `FluidFullScreenConfirmation resta leggibile e senza tagli al 200 percento di fontScale`() {
    compose.mainClock.autoAdvance = false
    var dark by mutableStateOf(false)
    var preset by mutableStateOf<FluidConfirmationPreset>(FluidConfirmationPreset.Success)

    compose.setContent {
      TestHarness(dark = dark, fontScale = 2.0f) {
        Box(Modifier.fillMaxSize()) {
          RealisticAppScreen(dark = dark)
          FluidFullScreenConfirmation(
            visible = true,
            title = "Pagamento confermato",
            subtitle = "Ricevuta salvata nel tuo archivio.",
            preset = preset,
            actionLabel = "Continua",
            holdDurationMs = null,
            onDismiss = {},
          )
        }
      }
    }

    for (themeDark in listOf(false, true)) {
      compose.runOnIdle {
        dark = themeDark
        preset = if (themeDark) FluidConfirmationPreset.Sent else FluidConfirmationPreset.Success
      }
      advanceFrames(680)
      compose.onNodeWithTag(FluidConfirmationTestTags.Medallion, useUnmergedTree = true).assertIsDisplayed()
      compose.onNodeWithTag(FluidConfirmationTestTags.Title, useUnmergedTree = true).assertIsDisplayed()
      compose.onNodeWithTag(FluidConfirmationTestTags.Subtitle, useUnmergedTree = true).assertIsDisplayed()
      compose.onNodeWithTag(FluidConfirmationTestTags.ActionButton, useUnmergedTree = true).assertIsDisplayed()
    }
  }
}
