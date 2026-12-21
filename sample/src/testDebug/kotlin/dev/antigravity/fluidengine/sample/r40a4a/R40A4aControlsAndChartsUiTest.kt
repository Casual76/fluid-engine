package dev.antigravity.fluidengine.sample.r40a4a

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarChart
import dev.antigravity.fluidengine.ui.fluid.FluidBarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSizing
import dev.antigravity.fluidengine.ui.fluid.FluidChartEntry
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidCodeField
import dev.antigravity.fluidengine.ui.fluid.FluidDonutChart
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidLineChart
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidPasswordField
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChartLocale
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidCodeFieldState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.util.Locale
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
 * R40-A4a · Prove UI Compose/Robolectric (prima rosse poi verdi) per FW-28, FW-29, ST-01, P-120, P-121, M-198 e M-197.
 * Le prove di P-119 (stati pubblici delle ruote) vivono in `R40A4aWheelStatesUiTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class R40A4aControlsAndChartsUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private fun show(
    fontScale: Float = 1f,
    density: Float = 2f,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    english: Boolean = false,
    content: @Composable () -> Unit,
  ) {
    compose.setContent {
      FluidTheme(
        settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) },
        systemBars = false,
      ) {
        CompositionLocalProvider(
          LocalDensity provides Density(density = density, fontScale = fontScale),
          LocalLayoutDirection provides layoutDirection,
          LocalFluidLabels provides (if (english) FluidLabels.english() else FluidLabels()),
          LocalFluidChartLocale provides (if (english) Locale.US else Locale.ITALIAN),
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) {
          Box(Modifier.fillMaxSize().background(Color.White)) {
            content()
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun windowBitmap(): Bitmap {
    compose.waitForIdle()
    val window = compose.activity.window
    val content = window.findViewById<View>(android.R.id.content)
    val location = IntArray(2)
    content.getLocationInWindow(location)
    val bounds = android.graphics.Rect(location[0], location[1], location[0] + content.width, location[1] + content.height)
    val bitmap = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      PixelCopy.request(window, bounds, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("acquisizione finestra", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun layoutOf(node: SemanticsNode): TextLayoutResult {
    val layouts = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    return layouts.first()
  }

  // ==============================================================================================================
  // FW-28 · Bottone flessibile stretto alto 1.611 dp
  // ==============================================================================================================

  @Test
  fun `FW-28 bottone flessibile Large 211dp al 200 percento con spinner non esplode a 1611dp`() {
    show(fontScale = 2.0f, density = 2f) {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        Box(Modifier.width(211.dp)) {
          FluidGlassButton(
            text = "Ripristina la copia (28 mag 2026, 23:59)",
            onClick = {},
            size = FluidGlassSize.Large,
            sizing = FluidButtonSizing.Flexible,
            leading = { FluidSpinner(size = 18.dp) },
            modifier = Modifier.testTag("fw28-btn"),
          )
        }
      }
    }
    val bounds = compose.onNodeWithTag("fw28-btn").fetchSemanticsNode().boundsInRoot
    val heightDp = bounds.height / 2f
    println("FW-28 heightDp=$heightDp (widthDp=${bounds.width / 2f})")
    assertTrue("altezza deve restare ragionevole (5-6 righe, <= 420 dp), invece era $heightDp dp", heightDp in 150f..420f)
  }

  @Test
  fun `FW-28 senza tetto maxLines l altezza cresce con le righe e non esplode`() {
    var longText by mutableStateOf("Ripristina la copia")
    show(fontScale = 2.0f, density = 2f) {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        Box(Modifier.width(211.dp)) {
          FluidGlassButton(
            text = longText,
            onClick = {},
            size = FluidGlassSize.Large,
            sizing = FluidButtonSizing.Flexible,
            leading = { FluidSpinner(size = 18.dp) },
            modifier = Modifier.testTag("fw28-grow"),
          )
        }
      }
    }
    val shortH = compose.onNodeWithTag("fw28-grow").fetchSemanticsNode().boundsInRoot.height / 2f
    compose.runOnIdle {
      longText = "Ripristina la copia di sicurezza (28 mag 2026, 23:59) dal telefono"
    }
    compose.waitForIdle()
    val longH = compose.onNodeWithTag("fw28-grow").fetchSemanticsNode().boundsInRoot.height / 2f
    println("FW-28 grow: shortH=$shortH dp, longH=$longH dp")
    assertTrue("deve crescere con piu' righe ($longH > $shortH)", longH > shortH)
    assertTrue("senza esplodere (< 580 dp), invece era $longH dp", longH < 580f)
  }

  // ==============================================================================================================
  // FW-29 · Cambio vibrazione col dito giu' non fa perdere il tocco
  // ==============================================================================================================

  @Test
  fun `FW-29 cambiare haptic col dito giu' non annulla il gesto e non perde il click`() {
    var haptic by mutableStateOf<FluidHapticEvent?>(FluidHapticEvent.Tap)
    var clicks = 0
    lateinit var press: FluidPressState
    show {
      val state = rememberFluidPressState(FluidPressFeedback.Expand)
      SideEffect { press = state }
      Box(
        Modifier
          .padding(24.dp)
          .size(200.dp, 56.dp)
          .testTag("fw29-btn")
          .fluidPressable(
            onClick = { clicks++ },
            haptic = haptic,
            pressState = state,
          ),
      )
    }

    // Dito giu' e piccolo trascinamento (il gesto prende il dito, quindi il click al rilascio e' del gesto).
    compose.onNodeWithTag("fw29-btn").performTouchInput {
      down(center)
      advanceEventTime(40)
      moveBy(Offset(24f, 0f), delayMillis = 16)
    }
    compose.waitForIdle()
    assertTrue("pressione attiva al contatto: ${press.progress}", press.progress > 0.5f)

    // Cambio vibrazione mentre il dito e' ancora giu'.
    compose.runOnIdle { haptic = null }
    compose.waitForIdle()

    assertTrue("il tasto deve restare premuto dopo cambio haptic col dito giu': ${press.progress}", press.progress > 0.5f)

    // Il dito continua e si solleva sopra il tasto: il click scatta.
    compose.onNodeWithTag("fw29-btn").performTouchInput {
      moveBy(Offset(10f, 0f), delayMillis = 16)
      up()
    }
    compose.waitForIdle()
    assertEquals("il click non va perso dopo cambio haptic col dito giu'", 1, clicks)

    // Anche il passaggio inverso (null -> Tap) col dito giu' non annulla il gesto.
    compose.onNodeWithTag("fw29-btn").performTouchInput {
      down(center)
      advanceEventTime(40)
      moveBy(Offset(-24f, 0f), delayMillis = 16)
    }
    compose.waitForIdle()
    compose.runOnIdle { haptic = FluidHapticEvent.Tap }
    compose.waitForIdle()
    assertTrue("resta premuto passando da null a Tap: ${press.progress}", press.progress > 0.5f)
    compose.onNodeWithTag("fw29-btn").performTouchInput { up() }
    compose.waitForIdle()
    assertEquals(2, clicks)
  }

  // ==============================================================================================================
  // ST-01 · Etichetta legata al campo per TalkBack su tutte le varianti
  // ==============================================================================================================

  private fun talkBackStops(): List<SemanticsNode> = compose.onAllNodes(
    SemanticsMatcher("fermata TalkBack") { node ->
      val c = node.config
      !c.contains(SemanticsProperties.HideFromAccessibility) &&
        (c.contains(SemanticsProperties.ContentDescription) ||
          c.contains(SemanticsProperties.Text) ||
          c.contains(SemanticsProperties.EditableText) ||
          c.contains(SemanticsProperties.Role) ||
          c.contains(SemanticsActions.OnClick) ||
          c.contains(SemanticsActions.SetText))
    },
  ).fetchSemanticsNodes()

  @Test
  fun `ST-01 etichetta legata al campo per TalkBack su normale, segreto, righe multiple, password e codice senza duplicare testo`() {
    show {
      Column(Modifier.padding(16.dp)) {
        FluidTextField(value = "mario@pampa.it", onValueChange = {}, label = "Indirizzo email", showClearButton = false)
        FluidTextField(value = "segreto", onValueChange = {}, label = "Chiave API", secret = true)
        FluidTextField(value = "Prima riga\nSeconda riga", onValueChange = {}, label = "Note personali", singleLine = false)
        FluidPasswordField(value = "Abcdef12", onValueChange = {}, label = "Nuova password", rules = null, showStrength = false)
        FluidCodeField(state = rememberFluidCodeFieldState(4), onComplete = {}, label = "Codice PIN", pasteButton = false)
      }
    }

    val fields = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
    assertEquals(5, fields.size)
    val expectedLabels = listOf("Indirizzo email", "Chiave API", "Note personali", "Nuova password", "Codice PIN")
    fields.zip(expectedLabels).forEach { (field, expected) ->
      val cd = field.config.getOrNull(SemanticsProperties.ContentDescription)
      assertEquals("campo «$expected» deve avere l'etichetta in ContentDescription", listOf(expected), cd)
    }

    // Nessuna etichetta visiva separata resta fermata TalkBack accanto al campo.
    val stops = talkBackStops()
    for (lbl in listOf("Indirizzo email", "Chiave API", "Note personali", "Nuova password")) {
      val redundant = stops.filter {
        !it.config.contains(SemanticsActions.SetText) &&
          it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == lbl } == true
      }
      assertTrue("etichetta visiva «$lbl» non deve creare una seconda fermata TalkBack", redundant.isEmpty())
      // Ma `onNodeWithText(lbl)` trova esattamente 1 nodo (nessuna rottura o duplicazione per i test esistenti).
      assertEquals("onNodeWithText(\"$lbl\") deve restare unico", 1, compose.onAllNodesWithText(lbl).fetchSemanticsNodes().size)
    }
  }

  // ==============================================================================================================
  // P-120 · Nodo unico TalkBack con selectedIndex = null + Togli la scelta + fuoco tastiera
  // ==============================================================================================================

  private fun chartStops(): List<SemanticsNode> = compose.onAllNodes(
    SemanticsMatcher("fermata grafico") { node ->
      val c = node.config
      !c.contains(SemanticsProperties.HideFromAccessibility) &&
        (c.contains(SemanticsProperties.ContentDescription) || c.contains(SemanticsActions.CustomActions))
    },
  ).fetchSemanticsNodes()

  private fun chartCustomActions(): List<CustomAccessibilityAction> =
    chartStops().firstOrNull { it.config.contains(SemanticsActions.CustomActions) }
      ?.config?.getOrNull(SemanticsActions.CustomActions)
      ?: emptyList()

  private fun performChartAction(label: String) {
    val action = chartCustomActions().first { it.label == label }
    compose.runOnUiThread { action.action() }
    compose.waitForIdle()
  }

  @Test
  fun `P-120 con selectedIndex sempre null il nodo ricorda la voce raggiunta, vince un indice non-null e si azzera al cambio dati`() {
    val log = mutableListOf<Int?>()
    var externalSelected by mutableStateOf<Int?>(null)
    var groups by mutableStateOf(
      listOf(
        FluidBarGroup("Lun", listOf(10f)),
        FluidBarGroup("Mar", listOf(20f)),
        FluidBarGroup("Mer", listOf(30f)),
        FluidBarGroup("Gio", listOf(40f)),
        FluidBarGroup("Ven", listOf(50f)),
      ),
    )
    show {
      FluidBarChart(
        groups = groups,
        series = listOf(FluidChartSeries("Mail")),
        selectedIndex = externalSelected,
        onSelectedChange = { log += it },
        contentDescription = "Settimana",
      )
    }

    // L'app tiene selectedIndex = null (apre un dettaglio): 3 passi avanti raggiungono 0, 1, 2 (non 0, 0, 0).
    performChartAction("Valore successivo")
    performChartAction("Valore successivo")
    performChartAction("Valore successivo")
    assertEquals("riparte dall'ultima voce raggiunta", listOf<Int?>(0, 1, 2), log)

    // Passo indietro va a 1.
    performChartAction("Valore precedente")
    assertEquals(listOf<Int?>(0, 1, 2, 1), log)

    // Se l'app passa un indice non-null vince quello.
    compose.runOnIdle { externalSelected = 3 }
    compose.waitForIdle()
    performChartAction("Valore successivo")
    assertEquals(listOf<Int?>(0, 1, 2, 1, 4), log)

    // Torna null e cambiano i dati: il cursore si azzera e riparte da 0.
    compose.runOnIdle {
      externalSelected = null
      groups = listOf(FluidBarGroup("Sab", listOf(15f)), FluidBarGroup("Dom", listOf(25f)))
    }
    compose.waitForIdle()
    performChartAction("Valore successivo")
    assertEquals(listOf<Int?>(0, 1, 2, 1, 4, 0), log)
  }

  @Test
  fun `P-120 azione Togli la scelta e Clear selection riportano anche una ciambella con 1 fetta al totale`() {
    val log = mutableListOf<Int?>()
    show {
      var selected by remember { mutableStateOf<Int?>(null) }
      FluidDonutChart(
        entries = listOf(FluidChartEntry("Unica", 5f)),
        centerValue = "5",
        centerLabel = "Totale",
        selectedIndex = selected,
        onSelectedChange = { selected = it; log += it },
        contentDescription = "Ripartizione",
      )
    }
    // Nessuna selezione -> niente «Togli la scelta».
    assertFalse(chartCustomActions().any { it.label == "Togli la scelta" })
    performChartAction("Valore successivo")
    assertEquals(listOf<Int?>(0), log)
    compose.onNodeWithText("100%", useUnmergedTree = true).assertExists()

    // Con 1 sola fetta scelta non ci sono successivo/precedente, ma c'e' «Togli la scelta».
    assertEquals(listOf("Togli la scelta"), chartCustomActions().map { it.label })
    performChartAction("Togli la scelta")
    assertEquals(listOf<Int?>(0, null), log)
    compose.onNodeWithText("5", useUnmergedTree = true).assertExists()
    assertFalse(chartCustomActions().any { it.label == "Togli la scelta" })
  }

  @Test
  fun `P-120 azione inglese Clear selection quando una voce e' scelta`() {
    show(english = true) {
      FluidDonutChart(
        entries = listOf(FluidChartEntry("Only", 5f)),
        centerValue = "5",
        contentDescription = "Breakdown",
      )
    }
    assertFalse(chartCustomActions().any { it.label == "Clear selection" })
    performChartAction("Next value")
    assertEquals(listOf("Clear selection"), chartCustomActions().map { it.label })
    performChartAction("Clear selection")
    assertFalse(chartCustomActions().any { it.label == "Clear selection" })
  }

  @OptIn(ExperimentalComposeUiApi::class)
  @Test
  fun `P-120 le righe interne delle barre orizzontali non prendono il fuoco da tastiera`() {
    val beforeReq = FocusRequester()
    var afterFocused = false
    lateinit var focusManager: androidx.compose.ui.focus.FocusManager
    show {
      val inputMode = LocalInputModeManager.current
      SideEffect { inputMode.requestInputMode(InputMode.Keyboard) }
      focusManager = LocalFocusManager.current
      Column {
        Box(Modifier.size(48.dp).focusRequester(beforeReq).focusable())
        FluidBarChart(
          groups = listOf(
            FluidBarGroup("Lavoro", listOf(100f)),
            FluidBarGroup("Casa", listOf(40f)),
          ),
          series = listOf(FluidChartSeries("Mail")),
          horizontal = true,
          contentDescription = "Etichette",
        )
        Box(Modifier.size(48.dp).onFocusChanged { afterFocused = it.isFocused }.focusable())
      }
    }
    compose.runOnIdle {
      beforeReq.requestFocus()
      focusManager.moveFocus(FocusDirection.Next)
    }
    compose.waitForIdle()
    assertTrue("il Tab deve saltare le righe interne nascoste a TalkBack e arrivare direttamente al controllo dopo", afterFocused)
  }

  @OptIn(ExperimentalComposeUiApi::class)
  @Test
  fun `P-120 anche la legenda nascosta della ciambella non cattura il fuoco da tastiera`() {
    val beforeReq = FocusRequester()
    var afterFocused = false
    lateinit var focusManager: androidx.compose.ui.focus.FocusManager
    show {
      val inputMode = LocalInputModeManager.current
      SideEffect { inputMode.requestInputMode(InputMode.Keyboard) }
      focusManager = LocalFocusManager.current
      Column {
        Box(Modifier.size(48.dp).focusRequester(beforeReq).focusable())
        FluidDonutChart(
          entries = listOf(FluidChartEntry("A", 60f), FluidChartEntry("B", 40f)),
          showLegend = true,
          contentDescription = "Ripartizione",
        )
        Box(Modifier.size(48.dp).onFocusChanged { afterFocused = it.isFocused }.focusable())
      }
    }
    compose.runOnIdle {
      beforeReq.requestFocus()
      focusManager.moveFocus(FocusDirection.Next)
    }
    compose.waitForIdle()
    assertTrue("il Tab deve saltare la legenda nascosta dentro fluidChartNode", afterFocused)
  }

  // ==============================================================================================================
  // P-121 · RTL nelle barre orizzontali (e scala)
  // ==============================================================================================================

  private val red = Color(0xFFD00000)

  private fun isRed(argb: Int): Boolean =
    ((argb shr 16) and 0xFF) in 0xC0..0xE0 && ((argb shr 8) and 0xFF) < 0x20 && (argb and 0xFF) < 0x20

  private fun redSpan(bitmap: Bitmap, fromY: Int, toY: Int): Pair<Int, Int> {
    var left = Int.MAX_VALUE
    var right = -1
    for (y in fromY until toY) for (x in 0 until bitmap.width) {
      if (isRed(bitmap.getPixel(x, y))) {
        if (x < left) left = x
        if (x > right) right = x
      }
    }
    check(right >= 0) { "nessuna barra rossa nella fascia $fromY..$toY" }
    return left to right
  }

  private fun scaleLabel(text: String): Rect =
    compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes()
      .maxBy { it.boundsInRoot.top }.boundsInRoot

  @Test
  fun `P-121 in RTL il riempimento parte dallo zero a destra, in LTR identico a sinistra`() {
    // Caso RTL con barra al 40% (cosi' si distingue chiaramente il lato di partenza!).
    show(layoutDirection = LayoutDirection.Rtl) {
      Box(Modifier.fillMaxSize().padding(8.dp)) {
        FluidBarChart(
          groups = listOf(FluidBarGroup("Lavoro", listOf(100f)), FluidBarGroup("Casa", listOf(40f))),
          series = listOf(FluidChartSeries("Mail", red)),
          horizontal = true,
          valueText = { it.toInt().toString() },
        )
      }
    }
    val bmpRtl = windowBitmap()
    val zeroRtl = scaleLabel("0")
    val maxRtl = scaleLabel("100")
    // In RTL lo zero sta a destra e 100 a sinistra.
    assertTrue("in RTL lo 0 sta a destra di 100 (${zeroRtl.right} vs ${maxRtl.left})", zeroRtl.right > maxRtl.left)
    // Seconda barra (40%): deve partire dallo stesso lato destro dello zero (zeroRtl.right), non da x = 0 a sinistra!
    val fullRowCenterY = 16 + 48 // 8dp padding + meta' prima riga 48dp (a 2px/dp)
    val secondRowCenterY = fullRowCenterY + 100 // + 48dp riga + 2dp spazio = 50dp = 100px
    val fullBarRtl = redSpan(bmpRtl, fullRowCenterY - 4, fullRowCenterY + 4)
    val shortBarRtl = redSpan(bmpRtl, secondRowCenterY - 4, secondRowCenterY + 4)
    println("P-121 RTL: zero=${zeroRtl.left}..${zeroRtl.right}, fullBar=$fullBarRtl, shortBar40=$shortBarRtl")
    assertEquals("in RTL la barra 40% parte dal bordo destro dello 0", fullBarRtl.second.toFloat(), shortBarRtl.second.toFloat(), 4f)
    assertEquals("in RTL il bordo destro delle barre coincide con lo 0", zeroRtl.right, fullBarRtl.second.toFloat() + 1f, 4f)
    assertTrue("la barra 40% non tocca il lato sinistro", shortBarRtl.first > fullBarRtl.first + 20)
  }

  @Test
  fun `P-121 in LTR il riempimento resta identico al pixel partendo da sinistra`() {
    show(layoutDirection = LayoutDirection.Ltr) {
      Box(Modifier.fillMaxSize().padding(8.dp)) {
        FluidBarChart(
          groups = listOf(FluidBarGroup("Lavoro", listOf(100f)), FluidBarGroup("Casa", listOf(40f))),
          series = listOf(FluidChartSeries("Mail", red)),
          horizontal = true,
          valueText = { it.toInt().toString() },
        )
      }
    }
    val bmpLtr = windowBitmap()
    val zeroLtr = scaleLabel("0")
    val fullRowCenterY = 16 + 48
    val secondRowCenterY = fullRowCenterY + 100
    val fullBarLtr = redSpan(bmpLtr, fullRowCenterY - 4, fullRowCenterY + 4)
    val shortBarLtr = redSpan(bmpLtr, secondRowCenterY - 4, secondRowCenterY + 4)
    assertEquals("in LTR la barra 40% parte dal bordo sinistro dello 0", fullBarLtr.first.toFloat(), shortBarLtr.first.toFloat(), 4f)
    assertEquals("in LTR lo 0 coincide col bordo sinistro delle barre", zeroLtr.left, fullBarLtr.first.toFloat(), 4f)
    assertTrue("la barra 40% non tocca il lato destro", shortBarLtr.second < fullBarLtr.second - 20)
  }

  @Test
  fun `P-121 i grafici cartesiani in RTL mantengono assi ed etichette allineati alle barre e alla linea`() {
    show(layoutDirection = LayoutDirection.Rtl) {
      Column(Modifier.padding(8.dp)) {
        FluidLineChart(
          series = listOf(FluidChartSeries("Mail", red)),
          points = listOf(listOf(10f, 30f, 20f)),
          xLabels = listOf("Lun", "Mar", "Mer"),
        )
      }
    }
    val lun = compose.onAllNodes(hasText("Lun"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
    val mer = compose.onAllNodes(hasText("Mer"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
    assertTrue("piano cartesiano coerente in RTL: Lun a sinistra di Mer", lun.center.x < mer.center.x)
  }

  @Test
  fun `P-121 in RTL con valori negativi lo zero in mezzo divide positive a sinistra e negative a destra`() {
    show(layoutDirection = LayoutDirection.Rtl) {
      Box(Modifier.fillMaxSize().padding(8.dp)) {
        FluidBarChart(
          groups = listOf(FluidBarGroup("Entrate", listOf(100f)), FluidBarGroup("Uscite", listOf(-60f))),
          series = listOf(FluidChartSeries("Mail", red)),
          horizontal = true,
          valueText = { it.toInt().toString() },
        )
      }
    }
    val bmp = windowBitmap()
    val zero = scaleLabel("0")
    val firstY = 16 + 48
    val secondY = firstY + 100
    val positive = redSpan(bmp, firstY - 4, firstY + 4)
    val negative = redSpan(bmp, secondY - 4, secondY + 4)
    println("P-121 RTL signed: zero.center=${zero.center.x}, positive=$positive, negative=$negative")
    // In RTL: positivo (+100) parte dallo zero e va a SINISTRA; negativo (-60) parte dallo zero e va a DESTRA.
    assertEquals("positiva parte dallo zero sul lato destro", zero.center.x, positive.second.toFloat(), 4f)
    assertTrue("positiva cresce a sinistra", positive.first < zero.center.x - 20f)
    assertEquals("negativa parte dallo zero sul lato sinistro", zero.center.x, negative.first.toFloat(), 4f)
    assertTrue("negativa cresce a destra", negative.second > zero.center.x + 20f)
  }

  // ==============================================================================================================
  // M-198 · Barre orizzontali al 200%: binario alto abbastanza + layout impilato
  // ==============================================================================================================

  @Test
  fun `M-198 al 200 percento le barre orizzontali impilano nome sopra barra senza spezzare parole e col binario alto per i numeri`() {
    show(fontScale = 2.0f, density = 2f) {
      Box(Modifier.fillMaxSize().padding(8.dp)) {
        FluidBarChart(
          groups = listOf(
            FluidBarGroup("Promozioni", listOf(412f, 180f)),
            FluidBarGroup("Documenti", listOf(-95f, 220f)),
          ),
          series = listOf(FluidChartSeries("Ricevute", red), FluidChartSeries("Inviate", Color(0xFF0060D0))),
          horizontal = true,
          valueText = { it.toInt().toString() },
          contentDescription = "Per categoria",
        )
      }
    }
    val labelNode = compose.onAllNodes(hasText("Promozioni"), useUnmergedTree = true).fetchSemanticsNodes().first()
    val labelLayout = layoutOf(labelNode)
    // A 200% su 344dp con layout impilato «Promozioni» sta su 1 riga intera (prima con peso 0.36 si spezzava in 2 righe a meta' parola).
    assertEquals("al 200% «Promozioni» non deve spezzarsi a meta' parola", 1, labelLayout.lineCount)

    // Il numero sul binario (412) deve stare SOTTO l'etichetta «Promozioni» (layout impilato) e non sovrapporsi al secondo numero (180).
    val val1 = compose.onAllNodes(hasText("412"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
    val val2 = compose.onAllNodes(hasText("180"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
    println("M-198 200%: label=${labelNode.boundsInRoot}, val1=$val1, val2=$val2")
    assertTrue("layout impilato: la barra sta sotto l'etichetta (${val1.top} >= ${labelNode.boundsInRoot.bottom - 2f})",
      val1.top >= labelNode.boundsInRoot.bottom - 2f)
    assertTrue("due serie al 200% non si toccano in verticale (${val2.top} >= ${val1.bottom})", val2.top >= val1.bottom)

    // E la barra rossa (prima serie) deve essere alta almeno quanto il numero 412 (non schiacciata a 20 dp = 40 px).
    val bmp = windowBitmap()
    val redTopY = (val1.top.toInt() - 10).coerceAtLeast(0)
    val redBottomY = (val1.bottom.toInt() + 10).coerceAtMost(bmp.height - 1)
    var minRedY = Int.MAX_VALUE
    var maxRedY = -1
    for (y in redTopY..redBottomY) for (x in 0 until bmp.width) {
      if (isRed(bmp.getPixel(x, y))) {
        if (y < minRedY) minRedY = y
        if (y > maxRedY) maxRedY = y
      }
    }
    val barHeightPx = (maxRedY - minRedY + 1).toFloat()
    println("M-198 200% red bar height=$barHeightPx px vs val1 height=${val1.height} px")
    assertTrue("il binario ($barHeightPx px) deve contenere in verticale il numero (${val1.height} px)", barHeightPx >= val1.height)
  }

  @Test
  fun `M-198 al 100 percento su larghezza normale le barre orizzontali restano affiancate con spessore 20dp`() {
    show(fontScale = 1.0f, density = 2f) {
      Box(Modifier.fillMaxSize().padding(8.dp)) {
        FluidBarChart(
          groups = listOf(FluidBarGroup("Lavoro", listOf(100f)), FluidBarGroup("Casa", listOf(40f))),
          series = listOf(FluidChartSeries("Mail", red)),
          horizontal = true,
          valueText = { it.toInt().toString() },
        )
      }
    }
    val label = compose.onAllNodes(hasText("Lavoro"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
    val value = compose.onAllNodes(hasText("100"), useUnmergedTree = true).fetchSemanticsNodes().minBy { it.boundsInRoot.top }.boundsInRoot
    assertTrue("a 100% nome e barra restano affiancati (stessa fascia verticale)", kotlin.math.abs(label.center.y - value.center.y) < 16f)
    assertTrue("a 100% la barra sta a destra dell'etichetta", value.left > label.right)
  }

  // ==============================================================================================================
  // M-197 · FluidStatusBadge con ellissi quando non entra e nome intero nella semantica
  // ==============================================================================================================

  @Test
  fun `M-197 FluidStatusBadge mostra nome intero quando entra, ellissi quando stretto e semantica intera in entrambe le varianti e RTL`() {
    val fullName = "In attesa di approvazione"
    show(fontScale = 2.0f, density = 2f) {
      Column(Modifier.padding(8.dp)) {
        // Variante tono, stretto (2 colonne): deve avere ellissi.
        Row(Modifier.fillMaxWidth()) {
          Box(Modifier.weight(1f)) {
            FluidStatusBadge(label = fullName, tone = FluidTone.Warning, modifier = Modifier.testTag("badge-tone-narrow"))
          }
          Box(Modifier.weight(1f)) {
            FluidStatusBadge(label = fullName, color = Color(0xFF1565C0), modifier = Modifier.testTag("badge-color-narrow"))
          }
        }
        // Varianti larghe (tono e colore esplicito): entrano intere senza ellissi.
        FluidStatusBadge(label = "Attivo", tone = FluidTone.Success, modifier = Modifier.testTag("badge-fits"))
        FluidStatusBadge(label = "Attivo", color = Color(0xFF1565C0), modifier = Modifier.testTag("badge-color-fits"))
        // Variante RTL stretta.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
          Box(Modifier.width(120.dp)) {
            FluidStatusBadge(label = fullName, color = Color(0xFF2E7D32), modifier = Modifier.testTag("badge-rtl-narrow"))
          }
        }
      }
    }

    for (tag in listOf("badge-tone-narrow", "badge-color-narrow", "badge-rtl-narrow")) {
      val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
      val layout = layoutOf(node)
      assertEquals("$tag deve usare TextOverflow.Ellipsis", TextOverflow.Ellipsis, layout.layoutInput.overflow)
      assertTrue("$tag deve ellissare il testo quando non entra", layout.isLineEllipsized(0))
      assertEquals(
        "$tag deve mantenere il nome intero nella semantica",
        listOf(fullName),
        node.config[SemanticsProperties.Text].map { it.text },
      )
    }

    for (tag in listOf("badge-fits", "badge-color-fits")) {
      val fitsNode = compose.onNodeWithTag(tag).fetchSemanticsNode()
      val fitsLayout = layoutOf(fitsNode)
      assertEquals("$tag usa TextOverflow.Ellipsis", TextOverflow.Ellipsis, fitsLayout.layoutInput.overflow)
      assertFalse("$tag: quando entra non deve ellissare", fitsLayout.isLineEllipsized(0))
      assertFalse("$tag: quando entra non esce in altezza", fitsLayout.didOverflowHeight)
      assertEquals("$tag: mostra tutti i caratteri", "Attivo".length, fitsLayout.getLineEnd(0, visibleEnd = true))
      assertTrue(
        "$tag: la riga resta dentro la larghezza misurata (${fitsLayout.getLineRight(0)} vs ${fitsLayout.size.width})",
        fitsLayout.getLineRight(0) <= fitsLayout.size.width + 1f,
      )
      assertEquals(listOf("Attivo"), fitsNode.config[SemanticsProperties.Text].map { it.text })
    }
  }
}
