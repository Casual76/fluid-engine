package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Canvas as ComposeCanvas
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCheckbox
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabsSize
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMark
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMarkDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMarkShape
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidCard
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.135 · Prove UI su grafica nativa Robolectric per [FluidGlassTabs], [FluidSelectionMark] rinnovato
 * e [FluidCheckbox]: larghezza adattiva non a tutta larghezza, pillola/lente a larghezza dinamica su
 * tocco e trascinamento, RTL, scala testo 200%, movimento ridotto, ripiego Classic/API < 33, semantica
 * TalkBack e cattura dei fotogrammi prima/dopo + sequenza video.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h640dp-xhdpi")
class F8p135GlassTabsAndCheckboxUiTest : R4EgPhoneBase() {

  @Test
  fun adaptiveTabsWrapContentAndAnimatePillPositionAndWidthOnTapAndDrag() {
    val options = listOf("Giorno", "Settimana", "Trimestre", "Anno")
    val chosen = mutableListOf<String>()
    mount(scene = null, dark = false, settleMs = 320) {
      var selected by remember { mutableStateOf(options[0]) }
      Column(
        modifier = Modifier
          .fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.Start,
      ) {
        FluidSegmentedControl(
          options = options,
          selected = selected,
          onSelect = {},
          modifier = Modifier.testTag("segmented-full"),
          label = { it },
        )
        FluidGlassTabs(
          options = options,
          selected = selected,
          onSelect = {
            selected = it
            chosen += it
          },
          modifier = Modifier.testTag("glass-tabs"),
          label = { it },
        )
      }
    }

    val segmentedBounds = compose.onNodeWithTag("segmented-full").fetchSemanticsNode().boundsInWindow
    val tabsNode = compose.onNodeWithTag("glass-tabs").fetchSemanticsNode()
    val tabsBounds = tabsNode.boundsInWindow
    val probe = pillProbe(tabsNode)
    assertNotNull("La sonda interna della pillola deve essere presente", probe)
    probe!!

    // 1. FluidSegmentedControl resta intatto a tutta larghezza; FluidGlassTabs avvolge il contenuto.
    assertTrue(
      "FluidSegmentedControl deve restare a tutta larghezza (${segmentedBounds.width})",
      segmentedBounds.width >= 370f * px,
    )
    assertTrue(
      "FluidGlassTabs NON deve essere a tutta larghezza: tabs=${tabsBounds.width}, segmented=${segmentedBounds.width}",
      tabsBounds.width < segmentedBounds.width - 16f * px,
    )

    // 2. Le opzioni hanno larghezze diverse secondo la parola.
    val tabNodes = tabsNode.children.flatMap { it.children }.filter {
      it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
    }
    assertEquals(4, tabNodes.size)
    val giornoBounds = tabNodes[0].boundsInWindow
    val trimestreBounds = tabNodes[2].boundsInWindow
    val annoBounds = tabNodes[3].boundsInWindow
    assertTrue(
      "Trimestre (${trimestreBounds.width}) deve essere nettamente più largo di Anno (${annoBounds.width})",
      trimestreBounds.width > annoBounds.width * 1.25f,
    )

    // 3. Fotogramma zero: la pillola è già posizionata esattamente su «Giorno» (zero salti).
    val giornoLocalCx = giornoBounds.center.x - tabsBounds.left
    assertEquals(giornoLocalCx, probe.centerX(), 2.5f)
    assertEquals(giornoBounds.width, probe.width(), 2.5f)
    assertTrue("A riposo la lente è chiusa", probe.pressProgress() <= 0.02f)

    // 4. Tocco su «Trimestre»: la pillola anima insieme centro E larghezza e apre la lente durante il viaggio.
    val trimestreLocalCx = trimestreBounds.center.x - tabsBounds.left
    compose.onNodeWithTag("glass-tabs").performTouchInput {
      down(Offset(trimestreLocalCx, tabsBounds.height / 2f))
      up()
    }
    var sawIntermediateWidth = false
    var sawLensSwell = false
    repeat(32) {
      advance(16)
      val w = probe.width()
      val cx = probe.centerX()
      if (w > giornoBounds.width + 4f && w < trimestreBounds.width - 4f && cx > giornoLocalCx + 6f) {
        sawIntermediateWidth = true
      }
      if (probe.pressProgress() > 0.15f) {
        sawLensSwell = true
      }
    }
    assertTrue("La larghezza della pillola deve interpolarsi durante il viaggio", sawIntermediateWidth)
    assertTrue("La lente deve aprirsi durante il viaggio fra le schede", sawLensSwell)
    assertEquals("Trimestre", chosen.lastOrNull())
    assertEquals(trimestreLocalCx, probe.centerX(), 3f)
    assertEquals(trimestreBounds.width, probe.width(), 3f)
    assertTrue("A fine viaggio la lente torna a riposo", probe.pressProgress() <= 0.05f)

    // 5. Trascinamento continuo dalla pillola su «Trimestre» verso «Anno»: la larghezza si restringe e sceglie «Anno».
    val annoLocalCx = annoBounds.center.x - tabsBounds.left
    compose.onNodeWithTag("glass-tabs").performTouchInput {
      down(Offset(trimestreLocalCx, tabsBounds.height / 2f))
    }
    advance(64)
    val dragDx = (annoLocalCx - trimestreLocalCx) / 10f
    repeat(10) {
      compose.onNodeWithTag("glass-tabs").performTouchInput {
        moveBy(Offset(dragDx, 0f), 16)
      }
      advance(16)
    }
    val draggedWidth = probe.width()
    assertTrue(
      "Durante il trascinamento verso Anno la pillola si restringe (prima=${trimestreBounds.width}, ora=$draggedWidth)",
      draggedWidth < trimestreBounds.width - 4f,
    )
    compose.onNodeWithTag("glass-tabs").performTouchInput { up() }
    advance(400)
    assertEquals("Anno", chosen.lastOrNull())
    assertEquals(annoLocalCx, probe.centerX(), 3f)
    assertEquals(annoBounds.width, probe.width(), 3f)
  }

  @Test
  fun rtlAndFontScale200AndReducedMotionAndClassicFallbackWorkCleanly() {
    val options = listOf("Giorno", "Trimestre", "Anno")

    // A. RTL: l'ordine fisico è specchiato (Giorno a destra, Anno a sinistra) e la pillola si sposta verso sinistra.
    mount(scene = null, dark = false, settleMs = 240) {
      var selected by remember { mutableStateOf(options[0]) }
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        ) {
          FluidGlassTabs(
            options = options,
            selected = selected,
            onSelect = { selected = it },
            modifier = Modifier.testTag("rtl-tabs"),
            label = { it },
          )
        }
      }
    }
    val rtlNode = compose.onNodeWithTag("rtl-tabs").fetchSemanticsNode()
    val rtlTabs = rtlNode.children.flatMap { it.children }.filter {
      it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
    }
    assertEquals(3, rtlTabs.size)
    assertTrue("In RTL la prima scheda sta più a destra della seconda", rtlTabs[0].boundsInWindow.left > rtlTabs[1].boundsInWindow.left)
    assertTrue("In RTL la seconda scheda sta più a destra della terza", rtlTabs[1].boundsInWindow.left > rtlTabs[2].boundsInWindow.left)
    val rtlProbe = pillProbe(rtlNode)!!
    val rtlStartCx = rtlProbe.centerX()
    val rtlAnnoLocalCx = rtlTabs[2].boundsInWindow.center.x - rtlNode.boundsInWindow.left
    compose.onNodeWithTag("rtl-tabs").performTouchInput {
      down(Offset(rtlAnnoLocalCx, rtlNode.boundsInWindow.height / 2f))
      up()
    }
    advance(480)
    assertTrue("In RTL il passaggio ad Anno sposta la pillola verso sinistra", rtlProbe.centerX() < rtlStartCx - 20f)

    // B. Scala testo 200% in genitore stretto: scorre in modo sicuro e cresce in altezza senza troncare.
    mount(scene = null, dark = false, settleMs = 240) {
      val baseDensity = LocalDensity.current
      var selected by remember { mutableStateOf(options[0]) }
      CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 2.0f)) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        ) {
          FluidGlassTabs(
            options = listOf("Giorno", "Settimana", "Trimestre", "Semestre", "Anno"),
            selected = selected,
            onSelect = { selected = it },
            modifier = Modifier.width(280.dp).testTag("scale200-tabs"),
            label = { it },
          )
        }
      }
    }
    val scaleBounds = compose.onNodeWithTag("scale200-tabs").fetchSemanticsNode().boundsInWindow
    assertTrue("A 200% il contenitore resta entro il genitore da 280 dp (${scaleBounds.width})", scaleBounds.width <= 282f * px)
    assertTrue("A 200% l'altezza cresce per non tagliare il testo (${scaleBounds.height})", scaleBounds.height >= 40f * px)

    // C. reducedMotion = true: cambio netto senza rigonfiamento della lente.
    mount(scene = null, dark = false, reduced = true, settleMs = 240) {
      var selected by remember { mutableStateOf(options[0]) }
      Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp)) {
        FluidGlassTabs(
          options = options,
          selected = selected,
          onSelect = { selected = it },
          modifier = Modifier.testTag("reduced-tabs"),
          label = { it },
        )
      }
    }
    val reducedNode = compose.onNodeWithTag("reduced-tabs").fetchSemanticsNode()
    val reducedTabs = reducedNode.children.flatMap { it.children }.filter {
      it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
    }
    val reducedProbe = pillProbe(reducedNode)!!
    val targetCx = reducedTabs[1].boundsInWindow.center.x - reducedNode.boundsInWindow.left
    compose.onNodeWithTag("reduced-tabs").performTouchInput {
      down(Offset(targetCx, reducedNode.boundsInWindow.height / 2f))
      up()
    }
    var maxPress = 0f
    repeat(12) {
      advance(16)
      maxPress = max(maxPress, reducedProbe.pressProgress())
    }
    assertEquals(0f, maxPress, 0.001f)
    assertEquals(targetCx, reducedProbe.centerX(), 2.5f)
    assertEquals(reducedTabs[1].boundsInWindow.width, reducedProbe.width(), 2.5f)

    // D. Ripiego Classic (equivale a sotto API 33): pillola animata in posizione e larghezza senza crash.
    mount(scene = null, dark = true, settleMs = 240) {
      var selected by remember { mutableStateOf(options[0]) }
      CompositionLocalProvider(LocalFluidGlassModel provides FluidGlassModel.Classic) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp)) {
          FluidGlassTabs(
            options = options,
            selected = selected,
            onSelect = { selected = it },
            modifier = Modifier.testTag("classic-tabs"),
            label = { it },
          )
        }
      }
    }
    val classicNode = compose.onNodeWithTag("classic-tabs").fetchSemanticsNode()
    val classicTabs = classicNode.children.flatMap { it.children }.filter {
      it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
    }
    val classicProbe = pillProbe(classicNode)!!
    val classicTargetCx = classicTabs[1].boundsInWindow.center.x - classicNode.boundsInWindow.left
    compose.onNodeWithTag("classic-tabs").performTouchInput {
      down(Offset(classicTargetCx, classicNode.boundsInWindow.height / 2f))
      up()
    }
    advance(450)
    assertEquals(classicTargetCx, classicProbe.centerX(), 3f)
    assertEquals(classicTabs[1].boundsInWindow.width, classicProbe.width(), 3f)
  }

  @Test
  fun checkboxAndSelectionMarkExposeAccessibilityStatesAndToggleCleanly() {
    var checked by mutableStateOf(false)
    var indeterminate by mutableStateOf(true)
    mount(scene = null, dark = false, settleMs = 240) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        FluidCheckbox(
          checked = checked,
          onCheckedChange = { checked = it },
          label = "Sincronizza",
          modifier = Modifier.testTag("cb-main"),
        )
        FluidCheckbox(
          checked = false,
          indeterminate = indeterminate,
          onCheckedChange = { indeterminate = !indeterminate },
          label = "Parziale",
          modifier = Modifier.testTag("cb-indeterminate"),
        )
        FluidCheckbox(
          checked = true,
          onCheckedChange = {},
          enabled = false,
          label = "Bloccata",
          modifier = Modifier.testTag("cb-disabled"),
        )
        // Firma classica a 7 parametri: cerchio, su foto e con numero d'ordine.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          FluidSelectionMark(selected = true, modifier = Modifier.testTag("mark-legacy"))
          FluidSelectionMark(selected = true, onPhoto = true, number = 2, contentDescription = "Selezionato, numero 2")
        }
      }
    }

    val cbNode = compose.onNodeWithTag("cb-main").fetchSemanticsNode()
    assertEquals(Role.Checkbox, cbNode.config.getOrNull(SemanticsProperties.Role))
    assertEquals(ToggleableState.Off, cbNode.config.getOrNull(SemanticsProperties.ToggleableState))
    assertTrue("Bersaglio tattile minimo >= 48 dp", cbNode.boundsInWindow.height >= 47.5f * px)

    compose.onNodeWithTag("cb-main").performClick()
    advance(350)
    assertTrue(checked)
    assertEquals(
      ToggleableState.On,
      compose.onNodeWithTag("cb-main").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState),
    )

    val indNode = compose.onNodeWithTag("cb-indeterminate").fetchSemanticsNode()
    assertEquals(ToggleableState.Indeterminate, indNode.config.getOrNull(SemanticsProperties.ToggleableState))

    compose.onNodeWithTag("cb-disabled").assertIsNotEnabled()
    assertFalse(
      compose.onNodeWithContentDescription("Selezionato, numero 2").fetchSemanticsNode().boundsInWindow.isEmpty,
    )
    assertFalse(compose.onNodeWithTag("mark-legacy").fetchSemanticsNode().boundsInWindow.isEmpty)
  }

  @Test
  fun captureBeforeAfterImagesAndInteractionVideoFrames() {
    val out = File("build/reports/f8-135").apply { mkdirs() }
    val framesDir = File(out, "video-frames").apply {
      deleteRecursively()
      mkdirs()
    }

    // 1. Immagini prima/dopo in tema chiaro e tema scuro: FluidSegmentedControl vs FluidGlassTabs.
    for (dark in listOf(false, true)) {
      val suffix = theme(dark)
      mount(scene = null, dark = dark, settleMs = 360) {
        val stageBackdrop = rememberGlassBackdrop()
        val stageBrush = remember {
          Brush.linearGradient(
            colors = listOf(Color(0xFF3A7BD5), Color(0xFFE96443), Color(0xFFF5C451), Color(0xFF2E8B57)),
            start = Offset.Zero,
            end = Offset(900f, 400f),
          )
        }
        Column(
          modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
          Text(
            text = "F8.135 · Prima vs Dopo — Tab adattivi (${if (dark) "Scuro" else "Chiaro"})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
          )
          FluidCard {
            Text(
              text = "PRIMA · FluidSegmentedControl (tutta larghezza, intatto)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            FluidSegmentedControl(
              options = listOf("Giorno", "Settimana", "Trimestre", "Anno"),
              selected = "Trimestre",
              onSelect = {},
              label = { it },
            )
          }
          FluidCard {
            Text(
              text = "DOPO · FluidGlassTabs (adattivo al contenuto, pillola dinamica)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            FluidGlassTabs(
              options = listOf("Giorno", "Settimana", "Trimestre", "Anno"),
              selected = "Trimestre",
              onSelect = {},
              label = { it },
            )
            Spacer(Modifier.height(10.dp))
            FluidGlassTabs(
              options = listOf("Recenti", "In evidenza", "Archivio"),
              selected = "In evidenza",
              onSelect = {},
              size = FluidGlassTabsSize.Compact,
              icon = { option, _ ->
                FluidIcon(
                  imageVector = when (option) {
                    "Recenti" -> FluidIcons.CalendarMonth
                    "In evidenza" -> FluidIcons.AutoAwesome
                    else -> FluidIcons.Archive
                  },
                  contentDescription = null,
                )
              },
              label = { it },
            )
          }
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(108.dp)
              .clip(ContinuousCornerShape(FluidRadius.Card)),
            contentAlignment = Alignment.Center,
          ) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .glassBackdropSource(stageBackdrop)
                .drawBehind { drawRect(stageBrush) },
            )
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "DOPO · FluidGlassTabs su sfondo colorato",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
              )
              CompositionLocalProvider(LocalGlassBackdrop provides stageBackdrop) {
                FluidGlassTabs(
                  options = listOf("Giorno", "Trimestre", "Anno"),
                  selected = "Trimestre",
                  onSelect = {},
                  label = { it },
                )
              }
            }
          }
        }
      }
      val bmp = capture()
      savePng(File(out, "confronto-tab-$suffix.png"), bmp)
      bmp.recycle()
    }

    // 2. Immagini prima/dopo in tema chiaro e tema scuro: Checkbox / FluidSelectionMark.
    for (dark in listOf(false, true)) {
      val suffix = theme(dark)
      mount(scene = null, dark = dark, settleMs = 360) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          Text(
            text = "F8.135 · Prima vs Dopo — Checkbox vetro (${if (dark) "Scuro" else "Chiaro"})",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
          )
          FluidCard {
            Text(
              text = "PRIMA · Segno piatto di serie (cerchio senza profondità)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(
              horizontalArrangement = Arrangement.spacedBy(18.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              LegacyFlatMark(selected = false, accent = MaterialTheme.colorScheme.primary, check = MaterialTheme.colorScheme.onPrimary)
              LegacyFlatMark(selected = true, accent = MaterialTheme.colorScheme.primary, check = MaterialTheme.colorScheme.onPrimary)
              Text(
                text = "Spento · Selezionato (piatto)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          FluidCard {
            Text(
              text = "DOPO · Cappuccio vetro calibrato, spunta fluida e contrasto >= 4,5:1",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(10.dp))
            Row(
              horizontalArrangement = Arrangement.spacedBy(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              MarkSample("Spento") { FluidSelectionMark(selected = false, shape = FluidSelectionMarkShape.Rounded) }
              MarkSample("Attivo") { FluidSelectionMark(selected = true, shape = FluidSelectionMarkShape.Rounded) }
              MarkSample("Parziale") { FluidSelectionMark(selected = false, shape = FluidSelectionMarkShape.Rounded, indeterminate = true) }
              MarkSample("Premuto") { FluidSelectionMark(selected = true, shape = FluidSelectionMarkShape.Rounded, pressed = true) }
              MarkSample("Cerchio") { FluidSelectionMark(selected = true, shape = FluidSelectionMarkShape.Circle) }
              MarkSample("Off") { FluidSelectionMark(selected = true, shape = FluidSelectionMarkShape.Rounded, enabled = false) }
            }
            Spacer(Modifier.height(12.dp))
            FluidCheckbox(
              checked = true,
              onCheckedChange = {},
              label = "Sincronizza automaticamente",
              description = "Angoli continui morbidi e filo speculare sobrio.",
            )
            FluidCheckbox(
              checked = false,
              indeterminate = true,
              onCheckedChange = {},
              label = "Elementi selezionati in parte",
            )
            FluidCheckbox(
              checked = false,
              onCheckedChange = {},
              label = "Mostra anteprima compatta",
            )
          }
        }
      }
      val bmp = capture()
      savePng(File(out, "confronto-checkbox-$suffix.png"), bmp)
      bmp.recycle()
    }

    // 3. Sequenza di fotogrammi a 60 fps per il video MP4 dimostrativo di entrambe le interazioni.
    var tabSelected by mutableStateOf("Giorno")
    var cbChecked by mutableStateOf(false)
    var cbCircleChecked by mutableStateOf(false)
    var cbIndeterminate by mutableStateOf(false)
    mount(scene = null, dark = false, settleMs = 320) {
      val stageBackdrop = rememberGlassBackdrop()
      val stageBrush = remember {
        Brush.linearGradient(
          colors = listOf(Color(0xFF3A7BD5), Color(0xFFE96443), Color(0xFFF5C451), Color(0xFF2E8B57)),
          start = Offset.Zero,
          end = Offset(900f, 360f),
        )
      }
      Column(
        modifier = Modifier
          .fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
      ) {
        Text(
          text = "Fluid Engine · F8.135",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
          text = "FluidGlassTabs adattivo + FluidCheckbox vetro calibrato",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FluidCard {
          Text(
            text = "Tab adattivi su scheda neutra",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(Modifier.height(8.dp))
          FluidGlassTabs(
            options = listOf("Giorno", "Settimana", "Trimestre", "Anno"),
            selected = tabSelected,
            onSelect = { tabSelected = it },
            modifier = Modifier.testTag("video-tabs"),
            label = { it },
          )
        }
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(ContinuousCornerShape(FluidRadius.Card)),
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .glassBackdropSource(stageBackdrop)
              .drawBehind { drawRect(stageBrush) },
          )
          CompositionLocalProvider(LocalGlassBackdrop provides stageBackdrop) {
            FluidGlassTabs(
              options = listOf("Giorno", "Settimana", "Trimestre", "Anno"),
              selected = tabSelected,
              onSelect = { tabSelected = it },
              label = { it },
            )
          }
        }
        FluidCard {
          Text(
            text = "Caselle di spunta con cappuccio vetro calibrato",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(Modifier.height(6.dp))
          FluidCheckbox(
            checked = cbChecked,
            onCheckedChange = { cbChecked = it },
            label = "Cappuccio vetro arrotondato",
            description = "Spunta progressiva fluida e rigonfiamento sobrio.",
            modifier = Modifier.testTag("video-cb-rounded"),
          )
          FluidCheckbox(
            checked = cbCircleChecked,
            onCheckedChange = { cbCircleChecked = it },
            shape = FluidSelectionMarkShape.Circle,
            label = "Selezione circolare compatibile",
            modifier = Modifier.testTag("video-cb-circle"),
          )
          FluidCheckbox(
            checked = false,
            indeterminate = cbIndeterminate,
            onCheckedChange = { cbIndeterminate = !cbIndeterminate },
            label = "Stato indeterminato",
            modifier = Modifier.testTag("video-cb-indet"),
          )
        }
      }
    }

    val videoTabsNode = compose.onNodeWithTag("video-tabs").fetchSemanticsNode()
    val videoTabsBounds = videoTabsNode.boundsInWindow
    val videoTabs = videoTabsNode.children.flatMap { it.children }.filter {
      it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
    }
    fun tabCenterX(index: Int) = videoTabs[index].boundsInWindow.center.x - videoTabsBounds.left
    val tabMidY = videoTabsBounds.height / 2f

    var frameIndex = 0
    fun snapFrames(count: Int) {
      repeat(count) {
        val img = capture()
        savePng(File(framesDir, "frame-${frameIndex.toString().padStart(4, '0')}.png"), img)
        img.recycle()
        frameIndex++
        advance(16)
      }
    }

    // Posa iniziale su «Giorno» (corta).
    snapFrames(15)

    // Tocco su «Trimestre» (larga: la pillola si allarga e si gonfia in vetro).
    compose.onNodeWithTag("video-tabs").performTouchInput {
      down(Offset(tabCenterX(2), tabMidY))
      up()
    }
    snapFrames(34)

    // Tocco su «Anno» (cortissima: la pillola si restringe fluidamente).
    compose.onNodeWithTag("video-tabs").performTouchInput {
      down(Offset(tabCenterX(3), tabMidY))
      up()
    }
    snapFrames(30)

    // Trascinamento continuo della lente da «Anno» fino a «Settimana» passando sopra «Trimestre».
    compose.onNodeWithTag("video-tabs").performTouchInput {
      down(Offset(tabCenterX(3), tabMidY))
    }
    snapFrames(6)
    val steps = 18
    val dragStepX = (tabCenterX(1) - tabCenterX(3)) / steps
    repeat(steps) {
      compose.onNodeWithTag("video-tabs").performTouchInput {
        moveBy(Offset(dragStepX, 0f), 16)
      }
      snapFrames(1)
    }
    compose.onNodeWithTag("video-tabs").performTouchInput { up() }
    snapFrames(24)

    // Interazione sulle caselle di spunta: pressione visibile + spunta fluida arrotondata, cerchio e indeterminato.
    compose.onNodeWithTag("video-cb-rounded").performTouchInput { down(center) }
    snapFrames(8)
    compose.onNodeWithTag("video-cb-rounded").performTouchInput { up() }
    snapFrames(26)

    compose.onNodeWithTag("video-cb-circle").performTouchInput { down(center) }
    snapFrames(7)
    compose.onNodeWithTag("video-cb-circle").performTouchInput { up() }
    snapFrames(22)

    compose.onNodeWithTag("video-cb-indet").performClick()
    snapFrames(26)

    assertTrue("Devono essere stati salvati almeno 180 fotogrammi per il video ($frameIndex)", frameIndex >= 180)
  }

  @Composable
  private fun MarkSample(caption: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
      content()
      Text(
        text = caption,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }

  /** Riproduzione fedele del vecchio disco piatto (pre-F8.135) per il confronto fotografico prima/dopo. */
  @Composable
  private fun LegacyFlatMark(selected: Boolean, accent: Color, check: Color) {
    val idle = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    ComposeCanvas(modifier = Modifier.size(FluidSelectionMarkDefaults.Size)) {
      val radius = size.minDimension / 2f
      val ring = FluidSelectionMarkDefaults.RingWidth.toPx()
      if (selected) {
        drawCircle(color = accent, radius = radius)
        val path = Path().apply {
          moveTo(0.30f * size.width, 0.52f * size.height)
          lineTo(0.435f * size.width, 0.655f * size.height)
          lineTo(0.70f * size.width, 0.365f * size.height)
        }
        drawPath(
          path = path,
          color = check,
          style = Stroke(width = 0.085f * size.minDimension, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
      } else {
        drawCircle(color = idle, radius = radius - ring / 2f, style = Stroke(width = ring))
      }
    }
  }

  private class PillProbeHandle(private val read: () -> FloatArray) {
    fun centerX(): Float = read()[0]
    fun width(): Float = read()[1]
    fun pressProgress(): Float = read()[2]
  }

  @Suppress("UNCHECKED_CAST")
  private fun pillProbe(node: SemanticsNode): PillProbeHandle? {
    val entry = node.config.firstOrNull { (key, _) -> key.name == "FluidGlassTabsPillProbe" } ?: return null
    val fn = entry.value as? (() -> FloatArray) ?: return null
    return PillProbeHandle(fn)
  }

  private fun savePng(file: File, bitmap: Bitmap) {
    // Assicura larghezza/altezza pari (richiesto da H.264 yuv420p).
    val evenW = bitmap.width and 1.inv()
    val evenH = bitmap.height and 1.inv()
    val toWrite = if (evenW == bitmap.width && evenH == bitmap.height) {
      bitmap
    } else {
      Bitmap.createBitmap(evenW, evenH, Bitmap.Config.ARGB_8888).also { cropped ->
        Canvas(cropped).drawBitmap(bitmap, 0f, 0f, Paint())
      }
    }
    file.outputStream().use { toWrite.compress(Bitmap.CompressFormat.PNG, 100, it) }
    if (toWrite !== bitmap) toWrite.recycle()
  }
}
