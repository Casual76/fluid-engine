package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidDateTimeSheet
import dev.antigravity.fluidengine.ui.fluid.FluidDateTimeSelection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidQuickTimeOption
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class R39Clock(var value: Instant) : Clock() {
  override fun getZone(): ZoneId = ZoneOffset.UTC
  override fun withZone(zone: ZoneId): Clock = this
  override fun instant(): Instant = value
}

/**
 * R39 · M-151 (Pampa Mail, F5.6): il foglio data/ora.
 *
 *  1. «Scegli data e ora» porta il calendario in vista nel foglio (non resta sotto i tasti).
 *  2. «Conferma» resta spento finche' calendario e ora non sono stati in vista (o toccati); una proposta lo accende.
 *  3. Il giorno scelto si distingue sul tema scuro e in AMOLED (nei pixel veri).
 *  4. Il sottotitolo di serie delle proposte non porta i secondi, in italiano e in inglese.
 *  5. Ore e minuti sono ruote (come su iPhone) e non i tasti «-» e «+»; in 12 ore c'e' anche AM/PM; TalkBack ha
 *     ancora il valore, «aumenta» e «diminuisci».
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h900dp-xhdpi", sdk = [35])
class R39M151DateTimeSheetTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val clock = R39Clock(Instant.parse("2026-11-09T10:00:00Z"))
  private val next = clock.instant().plusSeconds(3600)
  private val rome = ZoneId.of("Europe/Rome")
  private val results = mutableListOf<FluidDateTimeSelection>()
  /** Il giorno scelto del calendario (un bottone): non il tasto «Scegli data e ora», che e' un RadioButton scelto anch'esso. */
  private val selectedDay = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and
    SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

  private fun show(
    custom: Boolean = false, english: Boolean = false, mode: ThemeMode = ThemeMode.LIGHT, initial: Instant = next,
    options: List<FluidQuickTimeOption>? = null, use24Hour: Boolean = !english, zone: ZoneId = rome,
  ) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = mode)) {
        val host = rememberFluidGlassModalHostState()
        val density = LocalDensity.current
        var open by remember { mutableStateOf(true) }
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalDensity provides Density(density.density, 1f),
          LocalFluidLanguage provides if (english) FluidLanguage.English else FluidLanguage.Italian,
          LocalFluidLabels provides if (english) FluidLabels.english() else FluidLabels(),
          LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
        ) {
          Box(Modifier.fillMaxSize()) {
            FluidDateTimeSheet(
              open, { open = false }, { results += it },
              quickOptions = options ?: if (custom) emptyList() else listOf(FluidQuickTimeOption("Tomorrow", next)),
              clock = clock, locale = if (english) Locale.US else Locale.ITALY, zone = zone,
              initialInstant = initial, use24Hour = use24Hour,
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun hour(english: Boolean = false) = compose.onNodeWithContentDescription(if (english) "Hour" else "Ora", useUnmergedTree = true)
  private fun minute(english: Boolean = false) = compose.onNodeWithContentDescription(if (english) "Minutes" else "Minuti", useUnmergedTree = true)
  private fun confirm(english: Boolean = false) = compose.onNodeWithText(if (english) "Confirm" else "Conferma")

  /** Il nodo e' tutto dentro la parte visibile del corpo che scorre (non tagliato sopra ne' sotto). */
  private fun fullyInView(node: SemanticsNodeInteraction): Boolean {
    val n = node.fetchSemanticsNode()
    return n.boundsInRoot.height >= n.layoutInfo.height - 1f
  }

  // -------- 1. in vista --------

  @Test
  @Config(qualifiers = "w400dp-h480dp-xhdpi", sdk = [35])
  fun `Scegli data e ora porta il calendario in vista nel foglio`() {
    show()
    compose.onNodeWithText("Scegli data e ora").performClick()
    compose.waitForIdle()
    assertTrue("il giorno scelto sta tutto in vista", fullyInView(compose.onNode(selectedDay)))
    assertTrue("la testata del calendario sta tutta in vista", fullyInView(compose.onNodeWithContentDescription("Mese successivo")))
  }

  @Test
  @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi", sdk = [35])
  fun laLinguaIngleseDellAppPrevaleSulTelefonoItaliano() {
    checkLanguage(true, "Scroll to check the date and time.", "Dismiss")
  }

  @Test
  @Config(qualifiers = "en-rUS-w400dp-h480dp-xhdpi", sdk = [35])
  fun laLinguaItalianaDellAppPrevaleSulTelefonoInglese() {
    checkLanguage(false, "Scorri per controllare la data e l’ora.", "Chiudi")
  }

  private fun checkLanguage(english: Boolean, reason: String, dismiss: String) {
    show(custom = true, english = english)
    confirm(english).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, reason))
    confirm(english).performTouchInput { click() }
    val bubble = compose.onNodeWithText(reason).assertIsDisplayed().fetchSemanticsNode()
    assertEquals(dismiss, bubble.config[SemanticsActions.OnClick].label)
  }

  // -------- 2. «Conferma» su un'ora vista --------

  @Test
  @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi", sdk = [35])
  fun laConfermaSpiegaAlToccoCheMancaLaVerifica() {
    show(custom = true)
    val reason = "Scorri per controllare la data e l’ora."
    confirm().assertIsNotEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, reason))
    confirm().performTouchInput { click() }
    compose.onNodeWithText(reason).assertIsDisplayed()
    assertTrue(results.isEmpty())
    hour().performScrollTo()
    confirm().assertIsEnabled().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    compose.onAllNodesWithText(reason).assertCountEquals(0)
  }

  @Test
  @Config(qualifiers = "en-rUS-w400dp-h480dp-xhdpi", sdk = [35])
  fun ilMotivoInIngleseSiLeggeAncheConTalkBack() {
    show(custom = true, english = true)
    confirm(english = true).assertIsNotEnabled().assert(
      SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Scroll to check the date and time."),
    )
  }

  @Test
  @Config(qualifiers = "w400dp-h480dp-xhdpi", sdk = [35])
  fun `Conferma resta spento finche' l'ora non e' stata in vista, e si accende quando compare`() {
    show()
    compose.onNodeWithText("Scegli data e ora").performClick()
    compose.waitForIdle()
    confirm().assertIsNotEnabled()
    hour().performScrollTo()
    compose.waitForIdle()
    confirm().assertIsEnabled()
    confirm().performClick()
    assertEquals(next, results.single().instant)
  }

  @Test
  @Config(qualifiers = "w400dp-h480dp-xhdpi", sdk = [35])
  fun `senza proposte Conferma aspetta anche l'ora, e un tocco sull'ora vale come vista`() {
    show(custom = true)
    confirm().assertIsNotEnabled()
    // Un cambio dell'ora (anche da TalkBack, senza che sia in vista) e' un'ora vista: la vede chi la sta scegliendo.
    hour().performSemanticsAction(SemanticsActions.SetProgress) { it(15f) }
    compose.waitForIdle()
    confirm().assertIsEnabled()
  }

  @Test
  fun `una proposta accende Conferma subito, senza guardare il calendario`() {
    show()
    confirm().assertIsNotEnabled()
    compose.onNodeWithText("Tomorrow").performClick()
    confirm().assertIsEnabled().performClick()
    assertEquals(next, results.single().instant)
  }

  @Test
  @Config(qualifiers = "w400dp-h480dp-xhdpi", sdk = [35])
  fun `tornare a una proposta e poi a Scegli non fa perdere quel che si e' visto`() {
    show()
    compose.onNodeWithText("Scegli data e ora").performClick()
    hour().performScrollTo()
    compose.waitForIdle()
    confirm().assertIsEnabled()
    compose.onNodeWithText("Tomorrow").performClick()
    compose.onNodeWithText("Scegli data e ora").performClick()
    compose.waitForIdle()
    confirm().assertIsEnabled()
  }

  // -------- 3. il giorno scelto al buio --------

  private fun contrast(a: Color, b: Color): Float {
    val high = max(a.luminance(), b.luminance())
    val low = min(a.luminance(), b.luminance())
    return (high + 0.05f) / (low + 0.05f)
  }

  /** La finestra con PixelCopy: `captureToImage` non gira sotto Robolectric. Coordinate della finestra. */
  private fun window(): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  /** Il contrasto, nei pixel veri, fra il cerchio del giorno scelto e il fondo della cella. */
  private fun selectedDayMarkContrast(mode: ThemeMode): Float {
    // Il 12 novembre, non «oggi» (il 9): «oggi» scelto era gia' pieno anche prima, il giorno qualunque no.
    show(custom = true, mode = mode, initial = Instant.parse("2026-11-12T11:00:00Z"))
    repeat(3) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
    }
    compose.waitForIdle()
    val bounds = compose.onNode(selectedDay).fetchSemanticsNode().boundsInWindow
    val bitmap = window()
    fun pixel(x: Float, y: Float) = Color(bitmap.getPixel(x.toInt(), y.toInt()))
    val h = bounds.height
    // Il cerchio e' alto quanto la cella: a 0,7 del raggio, a sinistra e a destra del numero, c'e' solo il suo riempimento.
    val inside = listOf(
      pixel(bounds.center.x - h * 0.35f, bounds.center.y),
      pixel(bounds.center.x + h * 0.35f, bounds.center.y),
    )
    // L'angolo della cella e' fuori dal cerchio: e' il fondo del foglio.
    val ground = pixel(bounds.left + 1f, bounds.top + 1f)
    return inside.minOf { contrast(it, ground) }
  }

  @Test
  fun `il giorno scelto si distingue sul tema scuro`() {
    val ratio = selectedDayMarkContrast(ThemeMode.DARK)
    assertTrue("segno del giorno scelto sul tema scuro: $ratio:1", ratio >= 3f)
  }

  @Test
  fun `il giorno scelto si distingue in AMOLED`() {
    val ratio = selectedDayMarkContrast(ThemeMode.AMOLED)
    assertTrue("segno del giorno scelto in AMOLED: $ratio:1", ratio >= 3f)
  }

  // -------- 4. niente secondi nel sottotitolo --------

  private val withSeconds = Regex("""\d{1,2}[:.]\d{2}[:.]\d{2}""")

  /** Tutti i testi dell'albero (non fuso): titoli e sottotitoli delle righe, uno per uno. */
  private fun allTexts(): List<String> =
    compose.onAllNodes(SemanticsMatcher("ha un testo") { it.config.contains(SemanticsProperties.Text) }, useUnmergedTree = true)
      .fetchSemanticsNodes().flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

  /** Il sottotitolo della proposta: l'unico testo con l'anno (il calendario non e' aperto). */
  private fun subtitleOf(@Suppress("UNUSED_PARAMETER") optionLabel: String): String = allTexts().first { it.contains("2026") }

  @Test
  fun `il sottotitolo di serie non porta i secondi, in italiano`() {
    val withSecs = Instant.parse("2026-11-09T11:00:30Z")
    show(options = listOf(FluidQuickTimeOption("Tomorrow", withSecs)))
    val subtitle = subtitleOf("Tomorrow")
    assertFalse("senza secondi: $subtitle", withSeconds.containsMatchIn(subtitle))
    assertTrue("l'ora c'e': $subtitle", subtitle.contains("12:00"))
  }

  @Test
  fun `il sottotitolo di serie non porta i secondi, in inglese`() {
    val withSecs = Instant.parse("2026-11-09T11:00:30Z")
    show(english = true, options = listOf(FluidQuickTimeOption("Tomorrow", withSecs)))
    val subtitle = subtitleOf("Tomorrow")
    assertFalse("senza secondi: $subtitle", withSeconds.containsMatchIn(subtitle))
    assertTrue("l'ora c'e': $subtitle", subtitle.contains("12:00"))
  }

  @Test
  fun `il sottotitolo di serie segue il formato dell'ora del telefono`() {
    // In inglese con le 24 ore l'ora e' «12:00» e non «12:00 PM», come nella riga dell'ora del calendario.
    show(english = true, use24Hour = true, options = listOf(FluidQuickTimeOption("Tomorrow", next)))
    val subtitle = subtitleOf("Tomorrow")
    assertTrue("24 ore: $subtitle", subtitle.contains("12:00") && !subtitle.contains("PM"))
  }

  @Test
  fun `un detail dato dall'app si mostra com'e'`() {
    show(options = listOf(FluidQuickTimeOption("Tomorrow", next, detail = "Domani alle 8:00:00")))
    assertTrue(allTexts().contains("Domani alle 8:00:00"))
  }

  // -------- 5. le ruote --------

  @Test
  fun `ore e minuti sono ruote e non i tasti piu e meno`() {
    show(custom = true)
    compose.onAllNodesWithContentDescription("Aumenta Ora").assertCountEquals(0)
    compose.onAllNodesWithContentDescription("Diminuisci Ora").assertCountEquals(0)
    compose.onAllNodesWithContentDescription("Aumenta Minuti").assertCountEquals(0)
    compose.onAllNodesWithContentDescription("Diminuisci Minuti").assertCountEquals(0)
    compose.onAllNodesWithText("+").assertCountEquals(0)
  }

  @Test
  fun `le ruote delle 24 ore cambiano ore e minuti, e si confermano`() {
    show(custom = true)
    hour().performSemanticsAction(SemanticsActions.SetProgress) { it(15f) }
    minute().performSemanticsAction(SemanticsActions.SetProgress) { it(37f) }
    compose.waitForIdle()
    hour().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "15"))
    minute().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "37"))
    confirm().assertIsEnabled().performClick()
    // 15:37 a Roma, in novembre, e' UTC+1.
    assertEquals(Instant.parse("2026-11-09T14:37:00Z"), results.single().instant)
  }

  @Test
  fun `una ruota ha il valore, l'intervallo e le azioni aumenta e diminuisci per TalkBack`() {
    show(custom = true)
    val minuteNode = minute().fetchSemanticsNode()
    val range = minuteNode.config[SemanticsProperties.ProgressBarRangeInfo]
    assertEquals(0f..59f, range.range)
    assertEquals(58, range.steps)
    val actions = minuteNode.config[SemanticsActions.CustomActions].map { it.label }
    assertEquals(listOf("Aumenta", "Diminuisci"), actions)
    val before = minute().fetchSemanticsNode().config[SemanticsProperties.StateDescription].toInt()
    minuteNode.config[SemanticsActions.CustomActions].first { it.label == "Aumenta" }.action()
    compose.waitForIdle()
    val after = minute().fetchSemanticsNode().config[SemanticsProperties.StateDescription].toInt()
    assertEquals((before + 1) % 60, after)
    minute().fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Diminuisci" }.action()
    compose.waitForIdle()
    assertEquals(before, minute().fetchSemanticsNode().config[SemanticsProperties.StateDescription].toInt())
  }

  private val periodWheel = SemanticsMatcher("ruota di AM e PM") {
    it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.range == 0f..1f
  }

  @Test
  fun `a 12 ore ci sono le ruote di ore e minuti e quella di AM e PM`() {
    // Le 08:30 a Roma, cioe' le 7:30Z: AM.
    show(custom = true, english = true, initial = Instant.parse("2026-11-10T07:30:00Z"))
    hour(english = true).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "8"))
    minute(english = true).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "30"))
    compose.onNode(periodWheel, useUnmergedTree = true)
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "AM"))
    compose.onNode(periodWheel, useUnmergedTree = true).performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
    compose.waitForIdle()
    compose.onNode(periodWheel, useUnmergedTree = true)
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "PM"))
    confirm(english = true).assertIsEnabled().performClick()
    // 20:30 a Roma sono le 19:30Z.
    assertEquals(Instant.parse("2026-11-10T19:30:00Z"), results.single().instant)
  }

  @Test
  fun `a 12 ore la ruota delle ore gira da 8 a 10 senza toccare AM e PM`() {
    show(custom = true, english = true, initial = Instant.parse("2026-11-10T07:30:00Z"))
    hour(english = true).performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }
    compose.waitForIdle()
    hour(english = true).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "10"))
    compose.onNode(periodWheel, useUnmergedTree = true)
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "AM"))
    confirm(english = true).assertIsEnabled().performClick()
    // 10:30 a Roma sono le 9:30Z.
    assertEquals(Instant.parse("2026-11-10T09:30:00Z"), results.single().instant)
  }
}
