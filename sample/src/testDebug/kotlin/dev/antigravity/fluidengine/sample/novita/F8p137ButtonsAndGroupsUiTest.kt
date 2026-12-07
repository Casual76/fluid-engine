@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingCapsule
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupOrientation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupSeparator
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupText
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroups
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButtonCore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.Favorite
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.FormatBold
import dev.antigravity.fluidengine.ui.fluid.icons.FormatItalic
import dev.antigravity.fluidengine.ui.fluid.icons.FormatUnderlined
import dev.antigravity.fluidengine.ui.fluid.icons.Redo
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.icons.Tune
import dev.antigravity.fluidengine.ui.fluid.icons.Undo
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h640dp-xhdpi")
class F8p137ButtonsAndGroupsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var prevEnabled = false
  private var prevWarm = false

  @Before
  fun setUp() {
    prevEnabled = FluidGlassDiagnostics.enabled
    prevWarm = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After
  fun tearDown() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = prevEnabled
    FluidGlassDiagnostics.warmUpEnabled = prevWarm
  }

  private fun frame(stepMs: Long = 16L) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(stepMs)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(stepMs))
  }

  private fun drawWindow(node: RenderNode) {
    val view = compose.activity.window.decorView
    node.setPosition(0, 0, view.width, view.height)
    compose.runOnUiThread {
      val canvas = node.beginRecording()
      try {
        view.draw(canvas)
      } finally {
        node.endRecording()
      }
    }
  }

  private fun capturePng(dir: File, name: String, doubleShot: Boolean = true) {
    dir.mkdirs()
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    repeat(if (doubleShot) 2 else 1) {
      compose.runOnUiThread { PixelCopy.request(window, image, { }, Handler(Looper.getMainLooper())) }
      shadowOf(Looper.getMainLooper()).idle()
    }
    File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test
  fun zeroLagPressAndZeroExtraCapturesOnStandaloneButton() {
    lateinit var iconPress: FluidPressState
    var iconContentRecompositions = 0
    var selectedToggle by mutableStateOf(false)
    var capsuleActionBodyRecompositions = 0

    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          ShowcaseBackdrop(Modifier.fillMaxSize().glassBackdropSource(page), dark = false)
          CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
              val p = rememberFluidPressState(FluidPressFeedback.ExpandRound)
              SideEffect { iconPress = p }
              FluidGlassIconButtonCore(
                onClick = {},
                modifier = Modifier.testTag("solo-icon"),
                backdrop = page,
                enabled = true,
                selected = false,
                shape = FluidCapsuleShape,
                onLongClick = null,
                size = FluidGlassSize.Regular,
                haptic = null,
                longClickHaptic = null,
                press = p,
              ) {
                SideEffect { iconContentRecompositions++ }
                FluidIcon(FluidIcons.Star, "Preferito")
              }

              FluidFloatingCapsule(backdrop = page) {
                SideEffect { capsuleActionBodyRecompositions++ }
                FluidCapsuleAction(
                  icon = FluidIcons.FormatBold,
                  contentDescription = "Grassetto",
                  onClick = { selectedToggle = !selectedToggle },
                  selected = selectedToggle,
                )
                FluidGlassButtonGroupSeparator()
                FluidCapsuleAction(
                  icon = FluidIcons.FormatItalic,
                  contentDescription = "Corsivo",
                  onClick = {},
                )
              }
            }
          }
        }
      }
    }

    repeat(30) { frame() }
    val node = RenderNode("F8137-dopo")
    try {
      drawWindow(node)
      frame()
      drawWindow(node)

      val restCaptures = FluidGlassDiagnostics.totalCaptures
      val restIconRecomp = iconContentRecompositions

      // Frame 0 subito dopo il down (prima di avanzare di 16 ms): progresso gia' > 0!
      compose.onNodeWithTag("solo-icon").performTouchInput { down(center) }
      drawWindow(node)
      val f0Progress = iconPress.progress
      val f0ExtraCaptures = FluidGlassDiagnostics.totalCaptures - restCaptures
      assertTrue("risposta immediata al frame 0: f0Progress=$f0Progress", f0Progress > 0f)

      frame(); drawWindow(node)
      val f1Progress = iconPress.progress
      val f1ExtraCaptures = FluidGlassDiagnostics.totalCaptures - restCaptures
      assertTrue("al frame 1 deve gia' crescere nettamente (prima era 0.0): f1Progress=$f1Progress", f1Progress > f0Progress)

      frame(); drawWindow(node)
      val f2Progress = iconPress.progress
      repeat(10) { frame(); drawWindow(node) }
      val peakProgress = iconPress.progress
      val afterPressCaptures = FluidGlassDiagnostics.totalCaptures - restCaptures
      assertTrue("al piu' 1 cattura per il margine del gel al down (trovate $f0ExtraCaptures)", f0ExtraCaptures <= 1L)
      assertEquals("zero ricatture durante i fotogrammi di tenuta", f0ExtraCaptures, afterPressCaptures)

      // Rilascio
      compose.onNodeWithTag("solo-icon").performTouchInput { up() }
      repeat(40) { frame(); drawWindow(node) }
      val afterReleaseCaptures = FluidGlassDiagnostics.totalCaptures - restCaptures
      assertTrue(
        "al piu' 1 cattura al rientro a riposo dopo il rilascio (prima=$afterPressCaptures dopo=$afterReleaseCaptures)",
        afterReleaseCaptures - afterPressCaptures <= 1L,
      )
      assertEquals("zero ricomposizioni del contenuto durante pressione e rilascio", 0, iconContentRecompositions - restIconRecomp)

      // Cambio selected su FluidCapsuleAction: 1 sola ricomposizione per lo stato, 0 durante i frame dell'animazione disco
      selectedToggle = true
      Snapshot.sendApplyNotifications()
      frame(); drawWindow(node)
      val afterToggleSet = capsuleActionBodyRecompositions
      repeat(20) { frame(); drawWindow(node) }
      assertEquals("zero ricomposizioni durante l'animazione del disco selected", afterToggleSet, capsuleActionBodyRecompositions)

      val outDir = System.getenv("F8_137_METRICS_OUT")?.let(::File)
      val metricsText = buildString {
        appendLine("DOPO_F8_137")
        appendLine("restCaptures=$restCaptures")
        appendLine("f0Progress=$f0Progress")
        appendLine("f1Progress=$f1Progress")
        appendLine("f2Progress=$f2Progress")
        appendLine("peakProgress=$peakProgress")
        appendLine("f0ExtraCaptures=$f0ExtraCaptures")
        appendLine("f1ExtraCaptures=$f1ExtraCaptures")
        appendLine("afterPressExtraCaptures=$afterPressCaptures")
        appendLine("afterReleaseExtraCaptures=$afterReleaseCaptures")
        appendLine("deltaIconContentRecomp=${iconContentRecompositions - restIconRecomp}")
        appendLine("deltaCapsuleAnimRecomp=${capsuleActionBodyRecompositions - afterToggleSet}")
      }
      println(metricsText)
      outDir?.apply { mkdirs() }?.let { File(it, "metrics_dopo.txt").writeText(metricsText) }
    } finally {
      node.discardDisplayList()
    }
  }

  @Test
  fun buttonGroupUsesSingleGlassBodyAndNeverNestsGlassOnGlass() {
    var clicks = 0
    var bold by mutableStateOf(false)
    var itemRecomp = 0

    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          ShowcaseBackdrop(Modifier.fillMaxSize().glassBackdropSource(page), dark = false)
          CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            // Un gruppo di 4 voci + un sottogruppo annidato diretto dentro lo stesso corpo di vetro
            FluidGlassButtonGroup(
              modifier = Modifier.padding(24.dp).testTag("gruppo"),
              backdrop = page,
              label = "Azioni",
            ) {
              FluidGlassButtonGroupItem(
                icon = FluidIcons.Edit,
                contentDescription = "Modifica",
                onClick = { clicks++ },
              )
              FluidGlassButtonGroupSeparator()
              FluidGlassButtonGroupItem(
                icon = FluidIcons.FormatBold,
                contentDescription = "Grassetto",
                selected = bold,
                onClick = { bold = !bold },
              )
              FluidGlassButtonGroupSeparator()
              FluidGlassButtonGroup(label = "Annidato") {
                SideEffect { itemRecomp++ }
                FluidGlassButtonGroupItem(
                  icon = FluidIcons.Share,
                  contentDescription = "Condividi",
                  onClick = { clicks += 10 },
                )
                FluidGlassButtonGroupItem(
                  icon = FluidIcons.Delete,
                  contentDescription = "Elimina",
                  destructive = true,
                  onClick = { clicks += 100 },
                )
              }
            }
          }
        }
      }
    }

    repeat(30) { frame() }
    val node = RenderNode("F8137-group-captures")
    try {
      drawWindow(node)
      frame()
      drawWindow(node)
      // 1 solo nodo di vetro per 4 voci + gruppo annidato diretto (zero vetro-su-vetro).
      assertEquals("un solo corpo di vetro nel gruppo (anche con annidamento diretto)", 1, FluidGlassDiagnostics.liveSurfaces.values.sum())

      val beforeRecomp = itemRecomp
      val beforeCaptures = FluidGlassDiagnostics.totalCaptures
      compose.onNodeWithContentDescription("Modifica").performTouchInput { down(center) }
      frame(); drawWindow(node)
      val afterDownCaptures = FluidGlassDiagnostics.totalCaptures
      assertTrue(
        "al piu' 1 cattura al down per il margine del gel del gruppo (delta=${afterDownCaptures - beforeCaptures})",
        afterDownCaptures - beforeCaptures <= 1L,
      )
      repeat(7) { frame(); drawWindow(node) }
      val afterHoldCaptures = FluidGlassDiagnostics.totalCaptures
      assertEquals("zero ricatture durante i fotogrammi di tenuta del gruppo", afterDownCaptures, afterHoldCaptures)
      compose.onNodeWithContentDescription("Modifica").performTouchInput { up() }
      repeat(30) { frame(); drawWindow(node) }
      val afterReleaseCaptures = FluidGlassDiagnostics.totalCaptures
      assertEquals("il tocco su una voce deve cliccare", 1, clicks)
      assertEquals("zero ricomposizioni durante pressione/rilascio del gruppo", beforeRecomp, itemRecomp)
      assertTrue(
        "al piu' 1 cattura al rientro a riposo del gruppo (delta=${afterReleaseCaptures - afterHoldCaptures})",
        afterReleaseCaptures - afterHoldCaptures <= 1L,
      )

      // Toggle selected verifica Role.Switch / ToggleableState
      compose.onNodeWithContentDescription("Grassetto").performClick()
      repeat(10) { frame() }
      assertTrue(bold)
      val switchNode = compose.onNodeWithContentDescription("Grassetto").fetchSemanticsNode()
      assertEquals(ToggleableState.On, switchNode.config[SemanticsProperties.ToggleableState])

      // Click nella voce dentro il gruppo annidato diretto funziona normalmente
      compose.onNodeWithContentDescription("Condividi").performClick()
      repeat(5) { frame() }
      assertEquals(11, clicks)
    } finally {
      node.discardDisplayList()
    }
  }

  @Test
  fun revealExpandsSmoothlyPreservesTalkBackAndRespectsReducedMotion() {
    var expanded by mutableStateOf(false)
    var reduced by mutableStateOf(false)

    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reduced) 0f else 1f),
        ) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            ShowcaseBackdrop(Modifier.fillMaxSize().glassBackdropSource(page), dark = false)
            FluidGlassButtonGroup(modifier = Modifier.padding(24.dp), backdrop = page) {
              FluidGlassButtonGroupItem(
                icon = FluidIcons.Share,
                contentDescription = "Condividi",
                reveal = "Condividi",
                revealed = expanded,
                modifier = Modifier.testTag("reveal-item"),
                onClick = { expanded = !expanded },
              )
              FluidGlassButtonGroupSeparator()
              FluidGlassButtonGroupItem(
                icon = FluidIcons.Favorite,
                contentDescription = "Preferito",
                onClick = {},
              )
            }
          }
        }
      }
    }

    repeat(12) { frame() }
    val collapsedWidth = compose.onNodeWithTag("reveal-item").getUnclippedBoundsInRoot().let { it.right - it.left }
    // TalkBack ha sempre la contentDescription e mai un nodo testo duplicato.
    assertEquals(1, compose.onAllNodesWithContentDescription("Condividi").fetchSemanticsNodes().size)

    expanded = true
    Snapshot.sendApplyNotifications()
    repeat(30) { frame() }
    val expandedWidth = compose.onNodeWithTag("reveal-item").getUnclippedBoundsInRoot().let { it.right - it.left }
    assertTrue("reveal deve allargare la voce: collapsed=$collapsedWidth expanded=$expandedWidth", expandedWidth > collapsedWidth + 30.dp)
    assertEquals(1, compose.onAllNodesWithContentDescription("Condividi").fetchSemanticsNodes().size)

    // Con reducedMotion = true chiude immediatamente senza attendere la molla.
    reduced = true
    expanded = false
    Snapshot.sendApplyNotifications()
    frame()
    frame()
    val snappedWidth = compose.onNodeWithTag("reveal-item").getUnclippedBoundsInRoot().let { it.right - it.left }
    assertTrue("con reducedMotion deve richiudersi subito: snapped=$snappedWidth collapsed=$collapsedWidth", snappedWidth <= collapsedWidth + 2.dp)
  }

  @Test
  fun standaloneButtonLabelSwapAndNestedGroupsLayout() {
    var label by mutableStateOf("Salva")
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          ShowcaseBackdrop(Modifier.fillMaxSize().glassBackdropSource(page), dark = false)
          Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FluidGlassButton(
              text = label,
              onClick = { label = if (label == "Salva") "Salvato" else "Salva" },
              backdrop = page,
            )
            FluidGlassButtonGroups(backdrop = page) {
              FluidGlassButtonGroup(modifier = Modifier.testTag("g1")) {
                FluidGlassButtonGroupItem(FluidIcons.Undo, "Annulla", onClick = {})
                FluidGlassButtonGroupItem(FluidIcons.Redo, "Ripeti", onClick = {})
              }
              FluidGlassButtonGroup(modifier = Modifier.testTag("g2")) {
                FluidGlassButtonGroupItem(FluidIcons.Delete, "Elimina", destructive = true, onClick = {})
              }
            }
            FluidGlassButtonGroup(
              modifier = Modifier.testTag("vert"),
              backdrop = page,
              orientation = FluidGlassButtonGroupOrientation.Vertical,
            ) {
              FluidGlassButtonGroupItem(text = "Copia", modifier = Modifier.testTag("v1"), onClick = {})
              FluidGlassButtonGroupSeparator()
              FluidGlassButtonGroupItem(text = "Incolla tutto", modifier = Modifier.testTag("v2"), onClick = {})
            }
          }
        }
      }
    }

    repeat(15) { frame() }
    compose.onNodeWithText("Salva").assertIsDisplayed()
    compose.onNodeWithText("Salva").performClick()
    frame()
    // Semantica del nuovo testo subito disponibile, vecchio testo nascosto da TalkBack durante lo scambio 250 ms.
    compose.onNodeWithText("Salvato").assertIsDisplayed()
    assertEquals(0, compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(androidx.compose.ui.text.AnnotatedString("Salva")))).fetchSemanticsNodes().size)

    // Gruppi annidati: due corpi separati con gap esatto di 8 dp.
    val b1 = compose.onNodeWithTag("g1").getUnclippedBoundsInRoot()
    val b2 = compose.onNodeWithTag("g2").getUnclippedBoundsInRoot()
    val gap = b2.left - b1.right
    assertEquals("gap fra gruppi separati = 8 dp", 8f, gap.value, 1.5f)

    // Gruppo verticale: le due voci hanno la stessa larghezza (IntrinsicSize.Max) e v2 sta sotto v1.
    val v1 = compose.onNodeWithTag("v1").getUnclippedBoundsInRoot()
    val v2 = compose.onNodeWithTag("v2").getUnclippedBoundsInRoot()
    assertEquals("voci verticali allineate alla stessa larghezza", (v1.right - v1.left).value, (v2.right - v2.left).value, 1.5f)
    assertTrue("v2 sta sotto v1", v2.top >= v1.bottom)
  }

  @Test
  fun buttonLabelSwapAnimatesWidthSmoothlyInBothDirectionsAndRespectsReducedMotion() {
    var saved by mutableStateOf(false)
    var reduced by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reduced) 0f else 1f),
        ) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            ShowcaseBackdrop(Modifier.fillMaxSize().glassBackdropSource(page), dark = false)
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
              FluidGlassButton(
                text = if (saved) "Salvato" else "Salva",
                onClick = { saved = !saved },
                modifier = Modifier.testTag("swap-btn"),
                backdrop = page,
                leading = { FluidIcon(if (saved) FluidIcons.Check else FluidIcons.Save, null) },
              )
              FluidGlassButtonGroup(
                modifier = Modifier.testTag("swap-group"),
                backdrop = page,
              ) {
                FluidGlassButtonGroupItem(
                  text = if (saved) "Salvato" else "Salva",
                  leading = { FluidIcon(if (saved) FluidIcons.Check else FluidIcons.Save, null) },
                  modifier = Modifier.testTag("swap-group-item"),
                  onClick = { saved = !saved },
                )
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(
                  icon = FluidIcons.Share,
                  contentDescription = "Condividi",
                  onClick = {},
                )
              }
            }
          }
        }
      }
    }

    fun widthDp(tag: String): Float =
      compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { (it.right - it.left).value }

    repeat(15) { frame() }
    val wBtnSalva = widthDp("swap-btn")
    val wItemSalva = widthDp("swap-group-item")
    val wGroupSalva = widthDp("swap-group")

    // 1) Espansione: "Salva" -> "Salvato" (frame per frame ogni 16 ms).
    saved = true
    Snapshot.sendApplyNotifications()
    val expandBtn = mutableListOf<Pair<Long, Float>>()
    val expandItem = mutableListOf<Pair<Long, Float>>()
    val expandGroup = mutableListOf<Pair<Long, Float>>()
    for (step in 0..20) {
      frame(16L)
      val t = step * 16L
      expandBtn += t to widthDp("swap-btn")
      expandItem += t to widthDp("swap-group-item")
      expandGroup += t to widthDp("swap-group")
    }
    val wBtnSalvato = expandBtn.last().second
    val wItemSalvato = expandItem.last().second
    val wGroupSalvato = expandGroup.last().second

    println("F8.137b EXPAND btn (dp): " + expandBtn.joinToString(" ") { "${it.first}ms=${"%.2f".format(it.second)}" })
    println("F8.137b EXPAND grp (dp): " + expandGroup.joinToString(" ") { "${it.first}ms=${"%.2f".format(it.second)}" })

    assertTrue("Salvato deve essere piu' largo di Salva: $wBtnSalva -> $wBtnSalvato", wBtnSalvato > wBtnSalva + 8f)
    assertTrue("Voce gruppo Salvato piu' larga di Salva: $wItemSalva -> $wItemSalvato", wItemSalvato > wItemSalva + 6f)
    assertTrue("Corpo gruppo si allarga: $wGroupSalva -> $wGroupSalvato", wGroupSalvato > wGroupSalva + 6f)

    // Frame 0 subito dopo il cambio: ZERO scatto alla larghezza finale!
    assertTrue(
      "frame 0 non deve saltare a Salvato: f0=${expandBtn[0].second} salva=$wBtnSalva salvato=$wBtnSalvato",
      expandBtn[0].second <= wBtnSalva + 1f,
    )
    assertTrue(
      "frame 0 voce gruppo non deve saltare a Salvato: f0=${expandItem[0].second} salva=$wItemSalva",
      expandItem[0].second <= wItemSalva + 1f,
    )

    // Crescita monotona non-decrescente con almeno 4 fotogrammi intermedi strettamente fra Salva e Salvato.
    for (i in 1 until expandBtn.size) {
      assertTrue("crescita monotona tasto al passo $i: $expandBtn", expandBtn[i].second >= expandBtn[i - 1].second - 0.5f)
      assertTrue("crescita monotona voce gruppo al passo $i: $expandItem", expandItem[i].second >= expandItem[i - 1].second - 0.5f)
    }
    val intermediateExpandBtn = expandBtn.map { it.second }
      .filter { it > wBtnSalva + 1f && it < wBtnSalvato - 1f }
      .map { (it * 2f).toInt() }
      .distinct()
    val intermediateExpandItem = expandItem.map { it.second }
      .filter { it > wItemSalva + 1f && it < wItemSalvato - 1f }
      .map { (it * 2f).toInt() }
      .distinct()
    assertTrue("servono fotogrammi intermedi reali in espansione sul tasto: $expandBtn", intermediateExpandBtn.size >= 4)
    assertTrue("servono fotogrammi intermedi reali in espansione sulla voce gruppo: $expandItem", intermediateExpandItem.size >= 4)

    // 2) Contrazione: "Salvato" -> "Salva" (frame per frame ogni 16 ms).
    saved = false
    Snapshot.sendApplyNotifications()
    val shrinkBtn = mutableListOf<Pair<Long, Float>>()
    val shrinkItem = mutableListOf<Pair<Long, Float>>()
    for (step in 0..20) {
      frame(16L)
      val t = step * 16L
      shrinkBtn += t to widthDp("swap-btn")
      shrinkItem += t to widthDp("swap-group-item")
    }
    println("F8.137b SHRINK btn (dp): " + shrinkBtn.joinToString(" ") { "${it.first}ms=${"%.2f".format(it.second)}" })

    assertTrue(
      "frame 0 contrazione non deve saltare a Salva: f0=${shrinkBtn[0].second} salvato=$wBtnSalvato",
      shrinkBtn[0].second >= wBtnSalvato - 1f,
    )
    for (i in 1 until shrinkBtn.size) {
      assertTrue("contrazione monotona tasto al passo $i: $shrinkBtn", shrinkBtn[i].second <= shrinkBtn[i - 1].second + 0.5f)
      assertTrue("contrazione monotona voce gruppo al passo $i: $shrinkItem", shrinkItem[i].second <= shrinkItem[i - 1].second + 0.5f)
    }
    val intermediateShrinkBtn = shrinkBtn.map { it.second }
      .filter { it < wBtnSalvato - 1f && it > wBtnSalva + 1f }
      .map { (it * 2f).toInt() }
      .distinct()
    assertTrue("servono fotogrammi intermedi reali in contrazione sul tasto: $shrinkBtn", intermediateShrinkBtn.size >= 4)
    assertEquals("al termine contrazione torna esatto a Salva", wBtnSalva, shrinkBtn.last().second, 0.5f)
    assertEquals("al termine contrazione voce gruppo torna esatta a Salva", wItemSalva, shrinkItem.last().second, 0.5f)

    // 3) reducedMotion (durationScale = 0f): cambio immediato senza animazione di larghezza.
    reduced = true
    saved = true
    Snapshot.sendApplyNotifications()
    frame(16L)
    assertEquals("con reducedMotion il tasto cambia larghezza subito", wBtnSalvato, widthDp("swap-btn"), 0.5f)
    assertEquals("con reducedMotion la voce gruppo cambia larghezza subito", wItemSalvato, widthDp("swap-group-item"), 0.5f)
  }

  // ---- Cattura PNG prima/dopo e sequenze 60 fps per video MP4 (solo con F8_137_CAPTURE=1) ----------------

  private fun captureDopoScene(dark: Boolean) {
    Assume.assumeTrue("solo con F8_137_CAPTURE", System.getenv("F8_137_CAPTURE") != null)
    val outDir = File(System.getenv("F8_137_MEDIA_DIR") ?: "build/reports/f8-137/frames")
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          ShowcaseBackdrop(Modifier.fillMaxSize().glassBackdropSource(page), dark = dark)
          CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
              modifier = Modifier.fillMaxSize().padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              Text(
                text = if (dark) "DOPO (F8.137 · scuro)" else "DOPO (F8.137 · chiaro)",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
              )
              // 1. Tasti singoli 0-lag
              Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                FluidGlassButton(text = "Salva", onClick = {}, backdrop = page)
                FluidGlassButton(
                  text = "Conferma",
                  onClick = {},
                  backdrop = page,
                  style = FluidGlassButtonStyle.Prominent,
                )
                FluidGlassIconButton(
                  onClick = {},
                  modifier = Modifier.testTag("touch-btn"),
                  backdrop = page,
                ) { FluidIcon(FluidIcons.Add, "Aggiungi") }
              }

              // 2. Gruppo orizzontale in corpo di vetro unico + separatori + testo
              FluidGlassButtonGroup(backdrop = page, label = "Azioni") {
                FluidGlassButtonGroupItem(FluidIcons.Edit, "Modifica", selected = true, onClick = {})
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(FluidIcons.Share, "Condividi", onClick = {})
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(FluidIcons.Delete, "Elimina", destructive = true, onClick = {})
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupText("100%")
              }

              // 3. Reveal fluido icona→parola (uno aperto + due compatti)
              FluidGlassButtonGroup(backdrop = page, label = "Reveal") {
                FluidGlassButtonGroupItem(
                  icon = FluidIcons.Edit,
                  contentDescription = "Modifica",
                  reveal = "Modifica",
                  selected = true,
                  revealed = true,
                  onClick = {},
                )
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(
                  icon = FluidIcons.Share,
                  contentDescription = "Condividi",
                  reveal = "Condividi",
                  revealed = false,
                  onClick = {},
                )
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(
                  icon = FluidIcons.Favorite,
                  contentDescription = "Preferito",
                  reveal = "Preferito",
                  revealed = false,
                  onClick = {},
                )
              }

              // 4. Gruppo verticale concentrico + gruppi annidati + capsula flottante
              Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
              ) {
                FluidGlassButtonGroup(
                  backdrop = page,
                  orientation = FluidGlassButtonGroupOrientation.Vertical,
                  label = "Verticale",
                ) {
                  FluidGlassButtonGroupItem(
                    text = "Cerca",
                    leading = { FluidIcon(FluidIcons.Search, null) },
                    selected = true,
                    onClick = {},
                  )
                  FluidGlassButtonGroupSeparator()
                  FluidGlassButtonGroupItem(
                    text = "Preferiti",
                    leading = { FluidIcon(FluidIcons.Favorite, null) },
                    onClick = {},
                  )
                  FluidGlassButtonGroupSeparator()
                  FluidGlassButtonGroupItem(
                    text = "Opzioni",
                    leading = { FluidIcon(FluidIcons.Settings, null) },
                    onClick = {},
                  )
                }

                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                  FluidGlassButtonGroups(backdrop = page) {
                    FluidGlassButtonGroup(label = "Storia") {
                      FluidGlassButtonGroupItem(FluidIcons.Undo, "Annulla", onClick = {})
                      FluidGlassButtonGroupSeparator()
                      FluidGlassButtonGroupItem(FluidIcons.Redo, "Ripeti", onClick = {})
                    }
                    FluidGlassButtonGroup(label = "Regola") {
                      FluidGlassButtonGroupItem(FluidIcons.Tune, "Regola", onClick = {})
                    }
                  }

                  FluidFloatingCapsule(backdrop = page) {
                    FluidCapsuleAction(FluidIcons.FormatBold, "Grassetto", onClick = {}, selected = true)
                    FluidGlassButtonGroupSeparator()
                    FluidCapsuleAction(FluidIcons.FormatItalic, "Corsivo", onClick = {})
                    FluidCapsuleAction(FluidIcons.FormatUnderlined, "Sottolineato", onClick = {})
                  }

                  Spacer(Modifier.height(2.dp))
                  FluidGlassButton(
                    text = "Azione",
                    onClick = {},
                    backdrop = page,
                    leading = { FluidIcon(FluidIcons.Star, null) },
                  )
                }
              }
            }
          }
        }
      }
    }
    repeat(30) { frame() }
    val tag = if (dark) "scuro" else "chiaro"
    capturePng(outDir, "dopo_$tag", doubleShot = true)

    if (!dark) {
      // Frame 0 subito dopo il tocco (confronto diretto con prima_touch_f0!)
      compose.onNodeWithTag("touch-btn").performTouchInput { down(center) }
      capturePng(outDir, "dopo_touch_f0", doubleShot = false)
      frame()
      capturePng(outDir, "dopo_touch_f1", doubleShot = false)
      repeat(5) { frame() }
      capturePng(outDir, "dopo_touch_f6", doubleShot = false)
      compose.onNodeWithTag("touch-btn").performTouchInput { up() }
    }
  }

  @Test fun captureDopoChiaro() = captureDopoScene(dark = false)
  @Test fun captureDopoScuro() = captureDopoScene(dark = true)

  @Test
  fun captureVideoSequences60Fps() {
    Assume.assumeTrue("solo con F8_137_CAPTURE", System.getenv("F8_137_CAPTURE") != null)
    val baseDir = File(System.getenv("F8_137_MEDIA_DIR") ?: "build/reports/f8-137/frames")
    // Video 1: tasto 0-lag (pressione + rilascio elastico + cambio etichetta 250 ms)
    var saved by mutableStateOf(false)
    var revealedIdx by mutableIntStateOf(0)
    var vertSel by mutableIntStateOf(0)
    var bold by mutableStateOf(true)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          ShowcaseBackdrop(Modifier.fillMaxSize().glassBackdropSource(page), dark = false)
          CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
              modifier = Modifier.fillMaxSize().padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
              Text(
                text = "F8.137 · Tasti 0-lag e gruppi di vetro",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                FluidGlassButton(
                  text = if (saved) "Salvato" else "Salva",
                  onClick = { saved = !saved },
                  modifier = Modifier.testTag("v-save"),
                  backdrop = page,
                  leading = { FluidIcon(if (saved) FluidIcons.Check else FluidIcons.Save, null) },
                )
                FluidGlassIconButton(
                  onClick = {},
                  modifier = Modifier.testTag("v-plus"),
                  backdrop = page,
                ) { FluidIcon(FluidIcons.Add, "Aggiungi") }
              }

              FluidGlassButtonGroup(backdrop = page, label = "Reveal") {
                FluidGlassButtonGroupItem(
                  icon = FluidIcons.Edit,
                  contentDescription = "Modifica",
                  reveal = "Modifica",
                  selected = revealedIdx == 0,
                  modifier = Modifier.testTag("v-rev-0"),
                  onClick = { revealedIdx = 0 },
                )
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(
                  icon = FluidIcons.Share,
                  contentDescription = "Condividi",
                  reveal = "Condividi",
                  selected = revealedIdx == 1,
                  modifier = Modifier.testTag("v-rev-1"),
                  onClick = { revealedIdx = 1 },
                )
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(
                  icon = FluidIcons.Favorite,
                  contentDescription = "Preferito",
                  reveal = "Preferito",
                  selected = revealedIdx == 2,
                  modifier = Modifier.testTag("v-rev-2"),
                  onClick = { revealedIdx = 2 },
                )
              }

              Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
              ) {
                FluidGlassButtonGroup(
                  backdrop = page,
                  orientation = FluidGlassButtonGroupOrientation.Vertical,
                ) {
                  FluidGlassButtonGroupItem(
                    text = "Cerca",
                    leading = { FluidIcon(FluidIcons.Search, null) },
                    selected = vertSel == 0,
                    modifier = Modifier.testTag("v-vert-0"),
                    onClick = { vertSel = 0 },
                  )
                  FluidGlassButtonGroupSeparator()
                  FluidGlassButtonGroupItem(
                    text = "Regola",
                    leading = { FluidIcon(FluidIcons.Tune, null) },
                    selected = vertSel == 1,
                    modifier = Modifier.testTag("v-vert-1"),
                    onClick = { vertSel = 1 },
                  )
                  FluidGlassButtonGroupSeparator()
                  FluidGlassButtonGroupItem(
                    text = "Opzioni",
                    leading = { FluidIcon(FluidIcons.Settings, null) },
                    selected = vertSel == 2,
                    modifier = Modifier.testTag("v-vert-2"),
                    onClick = { vertSel = 2 },
                  )
                }

                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                  FluidGlassButtonGroups(backdrop = page) {
                    FluidGlassButtonGroup {
                      FluidGlassButtonGroupItem(FluidIcons.Undo, "Annulla", onClick = {})
                      FluidGlassButtonGroupSeparator()
                      FluidGlassButtonGroupItem(FluidIcons.Redo, "Ripeti", onClick = {})
                    }
                    FluidGlassButtonGroup {
                      FluidGlassButtonGroupItem(FluidIcons.Delete, "Elimina", destructive = true, onClick = {})
                    }
                  }
                  FluidFloatingCapsule(backdrop = page) {
                    FluidCapsuleAction(
                      FluidIcons.FormatBold,
                      "Grassetto",
                      modifier = Modifier.testTag("v-cap-bold"),
                      onClick = { bold = !bold },
                      selected = bold,
                    )
                    FluidGlassButtonGroupSeparator()
                    FluidCapsuleAction(FluidIcons.FormatItalic, "Corsivo", onClick = {})
                    FluidCapsuleAction(FluidIcons.FormatUnderlined, "Sottolineato", onClick = {})
                  }
                }
              }
            }
          }
        }
      }
    }
    repeat(30) { frame() }

    val seq1 = File(baseDir, "video1_buttons").apply { deleteRecursively(); mkdirs() }
    var idx = 0
    fun shot(dir: File, warmup: Boolean = false) {
      capturePng(dir, "f%04d".format(idx++), doubleShot = warmup)
    }

    // Sequenza 1 (60 fps): tasto tondo + pressione elastica -> rilascio -> tap "Salva" -> swap "Salvato"
    shot(seq1, warmup = true)
    repeat(4) { frame(); shot(seq1) }
    compose.onNodeWithTag("v-plus").performTouchInput { down(center) }
    shot(seq1) // Frame 0!
    repeat(16) { frame(); shot(seq1) }
    compose.onNodeWithTag("v-plus").performTouchInput { up() }
    repeat(24) { frame(); shot(seq1) }
    // Tap su "Salva" -> pressione + swap etichetta 250 ms con espansione fluida
    compose.onNodeWithTag("v-save").performTouchInput { down(center) }
    shot(seq1)
    repeat(10) { frame(); shot(seq1) }
    compose.onNodeWithTag("v-save").performTouchInput { up() }
    repeat(28) { frame(); shot(seq1) }
    // Tap di ritorno su "Salvato" -> contrazione fluida verso "Salva"
    compose.onNodeWithTag("v-save").performTouchInput { down(center) }
    shot(seq1)
    repeat(10) { frame(); shot(seq1) }
    compose.onNodeWithTag("v-save").performTouchInput { up() }
    repeat(28) { frame(); shot(seq1) }

    // Sequenza 2 (60 fps): gruppi di vetro (reveal Modifica -> Condividi + gruppo verticale + capsula coesa)
    val seq2 = File(baseDir, "video2_groups").apply { deleteRecursively(); mkdirs() }
    idx = 0
    shot(seq2, warmup = true)
    repeat(4) { frame(); shot(seq2) }
    // Tap su "Condividi" nel gruppo reveal
    compose.onNodeWithTag("v-rev-1").performTouchInput { down(center) }
    shot(seq2)
    repeat(8) { frame(); shot(seq2) }
    compose.onNodeWithTag("v-rev-1").performTouchInput { up() }
    repeat(26) { frame(); shot(seq2) }
    // Tap su "Regola" nel gruppo verticale concentrico
    compose.onNodeWithTag("v-vert-1").performTouchInput { down(center) }
    shot(seq2)
    repeat(10) { frame(); shot(seq2) }
    compose.onNodeWithTag("v-vert-1").performTouchInput { up() }
    repeat(20) { frame(); shot(seq2) }
    // Tap su "Grassetto" nella capsula flottante coesa
    compose.onNodeWithTag("v-cap-bold").performTouchInput { down(center) }
    shot(seq2)
    repeat(10) { frame(); shot(seq2) }
    compose.onNodeWithTag("v-cap-bold").performTouchInput { up() }
    repeat(20) { frame(); shot(seq2) }
  }

  @Test
  fun captureSalvaSalvatoFilmstrip() {
    Assume.assumeTrue("solo con F8_137_CAPTURE", System.getenv("F8_137_CAPTURE") != null)
    val baseDir = File(System.getenv("F8_137_MEDIA_DIR") ?: "build/reports/f8-137/frames")
    val stripDir = File(baseDir, "salva_salvato_strip").apply { deleteRecursively(); mkdirs() }
    var saved by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          ShowcaseBackdrop(Modifier.fillMaxSize().glassBackdropSource(page), dark = false)
          CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
              modifier = Modifier.fillMaxSize().padding(24.dp),
              verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                FluidGlassButton(
                  text = if (saved) "Salvato" else "Salva",
                  onClick = { saved = !saved },
                  modifier = Modifier.testTag("strip-save"),
                  backdrop = page,
                  leading = { FluidIcon(if (saved) FluidIcons.Check else FluidIcons.Save, null) },
                )
                FluidGlassIconButton(
                  onClick = {},
                  backdrop = page,
                ) { FluidIcon(FluidIcons.Add, "Aggiungi") }
              }
              FluidGlassButtonGroup(backdrop = page, label = "Azioni") {
                FluidGlassButtonGroupItem(
                  text = if (saved) "Salvato" else "Salva",
                  leading = { FluidIcon(if (saved) FluidIcons.Check else FluidIcons.Save, null) },
                  modifier = Modifier.testTag("strip-group-item"),
                  onClick = { saved = !saved },
                )
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(FluidIcons.Share, "Condividi", onClick = {})
              }
            }
          }
        }
      }
    }
    repeat(30) { frame() }
    // Warmup PixelCopy
    capturePng(stripDir, "_warmup", doubleShot = true)
    File(stripDir, "_warmup.png").delete()

    val targetsMs = setOf(0L, 32L, 64L, 112L, 176L, 256L)
    val density = compose.activity.resources.displayMetrics.density
    val log = StringBuilder("dir,ms,btn_dp,btn_px,grp_item_dp,grp_item_px\n")

    fun recordPass(prefix: String, nextSaved: Boolean) {
      saved = nextSaved
      Snapshot.sendApplyNotifications()
      for (step in 0..18) {
        frame(16L)
        val tMs = step * 16L
        val btnDp = compose.onNodeWithTag("strip-save").getUnclippedBoundsInRoot().let { (it.right - it.left).value }
        val itemDp = compose.onNodeWithTag("strip-group-item").getUnclippedBoundsInRoot().let { (it.right - it.left).value }
        log.append("$prefix,$tMs,${"%.2f".format(java.util.Locale.US, btnDp)},${(btnDp * density).toInt()},${"%.2f".format(java.util.Locale.US, itemDp)},${(itemDp * density).toInt()}\n")
        if (tMs in targetsMs) {
          capturePng(stripDir, "${prefix}_t%03d".format(tMs), doubleShot = false)
        }
      }
      repeat(6) { frame(16L) }
    }

    recordPass("expand", true)
    recordPass("shrink", false)
    File(stripDir, "widths.csv").writeText(log.toString())
  }
}

@Composable
private fun ShowcaseBackdrop(modifier: Modifier, dark: Boolean) {
  val colors = if (dark) {
    listOf(Color(0xFF0E182B), Color(0xFF1F3557), Color(0xFF2D1E42), Color(0xFF12262A))
  } else {
    listOf(Color(0xFF4A90E2), Color(0xFF7B61FF), Color(0xFFF39C6B), Color(0xFF2BB3A3))
  }
  Canvas(modifier.background(Brush.linearGradient(colors))) {
    val step = 36.dp.toPx()
    val lineColor = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.22f)
    var x = 0f
    while (x < size.width) {
      drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
      x += step
    }
    var y = 0f
    while (y < size.height) {
      drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
      y += step
    }
    drawCircle(
      color = if (dark) Color(0xFF4CC9F0).copy(alpha = 0.28f) else Color(0xFFFFE066).copy(alpha = 0.45f),
      radius = size.minDimension * 0.34f,
      center = Offset(size.width * 0.28f, size.height * 0.26f),
    )
    drawCircle(
      color = if (dark) Color(0xFFF72585).copy(alpha = 0.24f) else Color(0xFFFF6B9D).copy(alpha = 0.36f),
      radius = size.minDimension * 0.38f,
      center = Offset(size.width * 0.78f, size.height * 0.62f),
    )
  }
}
