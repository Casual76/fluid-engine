package dev.antigravity.fluidengine.sample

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCompactAdaptation
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassMenuButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.140 (Ondata B · P5) · Test UI Robolectric per i popover ancorati con fisica `MORPH` pulita:
 * - apertura rapida (~250 ms) e chiusura calma (~200 ms) con smontaggio pulito;
 * - retargeting a metà corsa (apertura -> chiusura -> apertura) senza blocchi o crash;
 * - rispetto di `reducedMotion` (pura dissolvenza da ~120 ms);
 * - popover aperto da [FluidTransitionSource] con rilascio pulito della sorgente;
 * - non-regressione dei menu (`FluidGlassMenuButton`), che restano intatti;
 * - cattura di fotogrammi reali (Robolectric + PixelCopy) solo quando `F8P140_CAPTURE_DIR` è impostata.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h720dp-xhdpi")
class F8p140PopoverMorphUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var rootView: View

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

  private fun captureBitmap(): Bitmap {
    val window = compose.activity.window
    val bmp = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
    var code = -1
    compose.runOnUiThread {
      PixelCopy.request(
        window,
        android.graphics.Rect(0, 0, rootView.width, rootView.height),
        bmp,
        { code = it },
        Handler(Looper.getMainLooper()),
      )
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, code)
    return bmp
  }

  private fun savePng(file: File, bmp: Bitmap) {
    file.parentFile?.mkdirs()
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
  }

  @Composable
  private fun DemoScene(
    dark: Boolean,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    reducedMotion: Boolean = false,
    onActionPicked: () -> Unit = {},
  ) {
    val settings = remember(dark) {
      EngineSettings(
        themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
        dynamicColorEnabled = false,
      )
    }
    FluidTheme(settings = settings) {
      rootView = LocalView.current
      val host = rememberFluidGlassModalHostState()
      val pageBackdrop = rememberGlassBackdrop()
      var anchorOrigin by remember { mutableStateOf<Rect?>(null) }

      val bgTop = if (dark) Color(0xFF0E1320) else Color(0xFFEAF0FA)
      val bgMid = if (dark) Color(0xFF19243A) else Color(0xFFF6F8FC)
      val bgBot = if (dark) Color(0xFF141826) else Color(0xFFE7EEF9)
      val stripeA = if (dark) Color(0xFF28559A) else Color(0xFF8BB7FA)
      val stripeB = if (dark) Color(0xFF7B3D8C) else Color(0xFFE9A8D8)
      val stripeC = if (dark) Color(0xFF256D62) else Color(0xFF88D9C6)

      val policy = if (reducedMotion) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalFluidMotionPolicy provides policy,
      ) {
        Box(Modifier.fillMaxSize()) {
          // Pagina con card, accenti e testo nitido così la rifrazione e la smerigliatura del popover sono ben leggibili.
          Column(
            modifier = Modifier
              .fillMaxSize()
              .glassBackdropSource(pageBackdrop)
              .background(Brush.verticalGradient(listOf(bgTop, bgMid, bgBot)))
              .padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            Text(
              text = "Agenda di oggi",
              style = MaterialTheme.typography.headlineMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            // Ancora centrata in alto: spazio comodo sotto per vedere l'espansione del popover.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
              FluidButton(
                text = "Promemoria",
                onClick = { onOpenChange(!open) },
                style = FluidButtonStyle.Tinted,
                size = FluidButtonSize.Medium,
                modifier = Modifier
                  .testTag("popover-anchor")
                  .fluidExpandOrigin { anchorOrigin = it },
              )
            }
            // Righe colorate di sfondo dietro il popover per leggere vetro, bordi e ritaglio.
            listOf(
              Triple("Revisione progetto", "10:30 · Studio centrale", stripeA),
              Triple("Consegna materiali", "14:00 · Laboratorio", stripeB),
              Triple("Chiamata di squadra", "17:15 · Sala Nord", stripeC),
              Triple("Appunti della serata", "20:00 · Personale", stripeA),
            ).forEach { (title, subtitle, accent) ->
              FluidCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(
                    Modifier
                      .size(38.dp)
                      .clip(ContinuousCornerShape(12.dp))
                      .background(accent),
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
          }

          FluidGlassModalPortal(
            visible = open,
            onDismissRequest = { onOpenChange(false) },
            origin = { anchorOrigin },
            presentation = FluidGlassModalPresentation.Popover,
            paneTitle = "Promemoria",
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = "Imposta promemoria",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Scegli quando ricevere l'avviso per questa attività senza lasciare la schermata.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
              )
              Spacer(Modifier.height(2.dp))
              FluidButton(
                text = "Tra un'ora",
                onClick = {
                  onActionPicked()
                  onOpenChange(false)
                },
                style = FluidButtonStyle.Tinted,
                size = FluidButtonSize.Medium,
                fillWidth = true,
              )
              FluidButton(
                text = "Domani mattina",
                onClick = { onOpenChange(false) },
                style = FluidButtonStyle.Filled,
                size = FluidButtonSize.Medium,
                fillWidth = true,
              )
            }
          }

          FluidGlassModalHost(state = host, backdrop = pageBackdrop)
        }
      }
    }
  }

  @Test
  fun anchoredPopoverOpensInQuickTempoAndClosesCleanlyBy200ms() {
    var open by mutableStateOf(false)
    var picked by mutableStateOf(false)
    compose.setContent {
      DemoScene(
        dark = false,
        open = open,
        onOpenChange = { open = it },
        onActionPicked = { picked = true },
      )
    }
    advanceFrames(8)
    assertEquals(0, compose.onAllNodesWithText("Imposta promemoria").fetchSemanticsNodes().size)

    // Apertura in tempo quick (~250 ms = 16 frame da 16 ms).
    compose.runOnUiThread { open = true }
    advanceFrames(18)
    compose.onNodeWithText("Imposta promemoria").assertIsDisplayed()
    compose.onNodeWithText("Tra un'ora").assertIsDisplayed()

    // Interazione sul contenuto del popover e chiusura calma (~200 ms = 13..16 frame).
    compose.onNodeWithText("Tra un'ora").performClick()
    stepFrame()
    assertTrue("l'azione interna al popover deve essere eseguita", picked)

    // Intorno a ~96 ms il layer è ancora vivo mentre il vetro rientra sull'ancora.
    advanceFrames(5)
    assertTrue(
      "a ~96 ms il popover deve stare ancora completando il rientro",
      compose.onAllNodesWithText("Imposta promemoria").fetchSemanticsNodes().isNotEmpty(),
    )

    // Entro ~240 ms (15 frame totali) il layer è smontato in modo pulito, senza vetro residuo.
    advanceFrames(12)
    assertEquals(
      "il popover doveva smontarsi entro ~200–240 ms",
      0,
      compose.onAllNodesWithText("Imposta promemoria").fetchSemanticsNodes().size,
    )
  }

  @Test
  fun anchoredPopoverSupportsMidFlightRetargetingOpenCloseOpen() {
    var open by mutableStateOf(false)
    compose.setContent {
      DemoScene(dark = true, open = open, onOpenChange = { open = it })
    }
    advanceFrames(8)

    // Apri, inverti a ~64 ms, riapri dopo altri ~64 ms e lascia posare.
    compose.runOnUiThread { open = true }
    advanceFrames(4)
    compose.runOnUiThread { open = false }
    advanceFrames(4)
    compose.runOnUiThread { open = true }
    advanceFrames(20)
    compose.onNodeWithText("Imposta promemoria").assertIsDisplayed()

    // Chiusura finale pulita.
    compose.runOnUiThread { open = false }
    advanceFrames(18)
    assertEquals(0, compose.onAllNodesWithText("Imposta promemoria").fetchSemanticsNodes().size)
  }

  @Test
  fun anchoredPopoverRespectsReducedMotionWithFastPureFade() {
    var open by mutableStateOf(false)
    compose.setContent {
      DemoScene(dark = false, open = open, onOpenChange = { open = it }, reducedMotion = true)
    }
    advanceFrames(6)

    compose.runOnUiThread { open = true }
    advanceFrames(10) // 160 ms (> 120 ms di reducedFade)
    compose.onNodeWithText("Imposta promemoria").assertIsDisplayed()

    compose.runOnUiThread { open = false }
    advanceFrames(12) // 192 ms: dissolvenza da 120 ms già chiusa
    assertEquals(0, compose.onAllNodesWithText("Imposta promemoria").fetchSemanticsNodes().size)
  }

  @Test
  fun sourceAnchoredPopoverOpensAndClosesCleanly() {
    var open by mutableStateOf(false)
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        val ns = rememberFluidGlassNamespace()
        val source = remember(ns) { FluidTransitionSource("pill-source", ns) }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .glassBackdropSource(backdrop)
                .padding(24.dp),
              contentAlignment = Alignment.TopCenter,
            ) {
              FluidButton(
                text = "Sorgente",
                onClick = { open = true },
                modifier = Modifier
                  .fluidTransitionSource("pill-source", ns, ContinuousCornerShape(22.dp))
                  .testTag("source-trigger"),
              )
            }
            FluidGlassModalPortal(
              visible = open,
              onDismissRequest = { open = false },
              presentation = FluidGlassModalPresentation.Popover,
              source = source,
              compactAdaptation = FluidCompactAdaptation.Popover,
              paneTitle = "Dettaglio sorgente",
            ) {
              Text("Contenuto da sorgente", modifier = Modifier.padding(16.dp))
            }
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    advanceFrames(8)
    compose.onNodeWithTag("source-trigger").performClick()
    advanceFrames(18)
    compose.onNodeWithText("Contenuto da sorgente").assertIsDisplayed()

    compose.runOnUiThread { open = false }
    advanceFrames(18)
    assertEquals(0, compose.onAllNodesWithText("Contenuto da sorgente").fetchSemanticsNodes().size)
  }

  @Test
  @Suppress("DEPRECATION")
  fun expandMenuButtonRemainsUntouchedAndFunctional() {
    var chosen by mutableStateOf("")
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .glassBackdropSource(backdrop)
                .padding(24.dp),
              contentAlignment = Alignment.TopEnd,
            ) {
              FluidGlassMenuButton(
                text = "Opzioni",
                onClick = {},
                actions = {
                  listOf(
                    FluidContextAction("Ordina per data") { chosen = "data" },
                    FluidContextAction("Ordina per nome") { chosen = "nome" },
                  )
                },
                backdrop = backdrop,
              )
            }
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    advanceFrames(8)
    val menuButton = compose.onAllNodesWithText("Opzioni")
      .fetchSemanticsNodes()
      .first { SemanticsActions.OnLongClick in it.config }
    compose.runOnUiThread { menuButton.config[SemanticsActions.OnLongClick].action?.invoke() }
    advanceFrames(24)
    compose.onNodeWithText("Ordina per data").assertIsDisplayed()
    compose.onNodeWithText("Ordina per data").performClick()
    advanceFrames(24)
    assertEquals("data", chosen)
  }

  @Test
  fun captureMediaWhenRequested() {
    val dirPath = System.getenv("F8P140_CAPTURE_DIR")
    assumeTrue("Imposta F8P140_CAPTURE_DIR per esportare i fotogrammi", !dirPath.isNullOrBlank())
    val outRoot = File(dirPath!!)

    var dark by mutableStateOf(false)
    var open by mutableStateOf(false)
    compose.setContent {
      DemoScene(dark = dark, open = open, onOpenChange = { open = it })
    }

    // Ogni frame avanza esattamente 1 fotogramma Compose (16 ms ≈ 60 fps):
    //  - 0..11   (12 frame = 192 ms): chiuso a riposo
    //  - 12..47  (36 frame = 576 ms): apertura (t=0, 16, 32, 48, ..., 560 ms) + breve posa
    //  - 48..73  (26 frame = 416 ms): chiusura (t=0, 16, 32, ..., 400 ms) + atterraggio
    //  - 74..85  (12 frame = 192 ms): chiuso finale
    val openStart = 12
    val closeStart = 48
    val totalFrames = 86

    for (theme in listOf("chiaro" to false, "scuro" to true)) {
      val (label, isDark) = theme
      compose.runOnUiThread {
        open = false
        dark = isDark
      }
      advanceFrames(36)

      for (frame in 0 until totalFrames) {
        if (frame == openStart) compose.runOnUiThread { open = true }
        if (frame == closeStart) compose.runOnUiThread { open = false }
        stepFrame()
        savePng(File(outRoot, "frames60/$label/f_${frame.toString().padStart(4, '0')}.png"), captureBitmap())
      }
      advanceFrames(24)
    }
  }
}
