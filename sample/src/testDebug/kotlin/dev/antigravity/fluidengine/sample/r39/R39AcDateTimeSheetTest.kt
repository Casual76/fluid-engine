package dev.antigravity.fluidengine.sample.r39

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidDateTimeSelection
import dev.antigravity.fluidengine.ui.fluid.FluidDateTimeSheet
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidQuickTimeOption
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

class R39AcClock(var now: Instant) : Clock() {
  override fun getZone(): ZoneId = ZoneOffset.UTC
  override fun withZone(zone: ZoneId): Clock = this
  override fun instant(): Instant = now
}

/** Il foglio data e ora aperto sulla scelta a mano, con l'orologio fermo alle 11:00 di Roma del 9 novembre 2026. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
abstract class R39AcSheetFixture {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  protected val rome: ZoneId = ZoneId.of("Europe/Rome")
  protected val results = mutableListOf<FluidDateTimeSelection>()
  protected val clock = R39AcClock(Instant.parse("2026-11-09T10:00:00Z"))
  protected lateinit var modes: InputModeManager

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  protected fun show(
    initial: Instant = Instant.parse("2026-11-09T11:00:00Z"), use24Hour: Boolean = true, font: Float = 1f,
    mode: ThemeMode = ThemeMode.LIGHT, reduced: Boolean = false, options: List<FluidQuickTimeOption> = emptyList(),
  ) {
    compose.setContent {
      modes = LocalInputModeManager.current
      FluidTheme(settings = remember { EngineSettings(themeMode = mode) }) {
        val host = rememberFluidGlassModalHostState()
        var open by remember { mutableStateOf(true) }
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalDensity provides Density(LocalDensity.current.density, font),
          LocalFluidLabels provides FluidLabels(),
          LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
        ) {
          Box(Modifier.fillMaxSize()) {
            // L'app non chiude il foglio alla conferma: cosi' si vede dove si e' fermata la ruota.
            FluidDateTimeSheet(open, { open = false }, { results += it }, quickOptions = options, clock = clock,
              locale = if (use24Hour) Locale.ITALY else Locale.US, zone = rome, initialInstant = initial, use24Hour = use24Hour)
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  protected fun wheel(name: String) = compose.onNodeWithContentDescription(name, useUnmergedTree = true)
  protected fun value(name: String): String = wheel(name).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
  protected fun confirm() = compose.onNodeWithText("Conferma")

  /** L'ora scritta sopra le ruote, adesso. */
  protected fun written(): String = compose.onAllNodesWithText("/ Europe/Rome", substring = true, useUnmergedTree = true)
    .fetchSemanticsNodes().single().config[SemanticsProperties.Text].single().text.substringBefore(" /")

  protected fun delivered(): LocalTime = results.single().instant.atZone(rome).toLocalTime()

  protected fun tapConfirm() = confirm().performTouchInput { down(center); advanceEventTime(60); up() }

  protected fun fling(name: String, rows: Int = 1) = wheel(name).performTouchInput {
    swipe(center, center.copy(y = center.y - rows * 160f), 120)
  }

  protected fun settle() {
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
  }
}

/** R39-AC, punto 3 del critico: «Conferma» consegna l'ora che sta al centro della ruota nell'istante del tocco. */
class R39AcConfirmWhileTurningTest : R39AcSheetFixture() {
  /** Lancia [names], aspetta [ms], conferma. L'ora consegnata e' quella scritta un istante prima, e li' la ruota resta. */
  private fun lancia(ms: Long, vararg names: String, rows: Int = 1): LocalTime {
    names.forEach { wheel(it).performScrollTo() }
    compose.waitForIdle()
    val before = written()
    compose.mainClock.autoAdvance = false
    names.forEach { fling(it, rows) }
    compose.mainClock.advanceTimeBy(ms)
    val seen = written()
    confirm().assertIsEnabled()
    tapConfirm()
    compose.mainClock.advanceTimeBy(32)
    assertEquals("una conferma, subito", 1, results.size)
    settle()
    compose.mainClock.advanceTimeBy(4_000)
    println("R39-AC $ms ms ${names.toList()}: prima $before, vista $seen, consegnata ${delivered()}, ruota ${value("Ora")}:${value("Minuti")}")
    assertNotEquals("la ruota era gia' partita", before, seen)
    assertEquals("si consegna l'ora vista", seen, "%02d:%02d".format(delivered().hour, delivered().minute))
    assertEquals("la ruota resta li'", listOf(seen.take(2), seen.drop(3)), listOf(value("Ora"), value("Minuti")))
    assertEquals(seen, written())
    assertEquals(1, results.size)
    return delivered()
  }

  @Test fun minutiDopo100ms() { show(); lancia(100, "Minuti") }
  @Test fun minutiDopo300ms() { show(); lancia(300, "Minuti") }
  @Test fun minutiDopo1000ms() { show(); lancia(1000, "Minuti") }
  @Test fun minutiDopo2500ms() { show(); lancia(2500, "Minuti") }
  @Test fun oreDopo300ms() { show(); lancia(300, "Ora") }
  @Test fun oreEMinutiInsieme() {
    show()
    val time = lancia(300, "Ora", "Minuti")
    assertTrue("tutt'e due: $time", time.hour != 12 && time.minute != 0)
  }
  @Test fun animazioniSpente() { show(reduced = true); lancia(48, "Minuti") }
  @Test fun temaScuro() { show(mode = ThemeMode.DARK); lancia(300, "Minuti") }
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun telefonoOrizzontale() { show(); lancia(300, "Minuti") }
  @Test @Config(qualifiers = "it-rIT-w1280dp-h800dp-land-xhdpi") fun tablet() { show(); lancia(300, "Ora", "Minuti") }
  @Test @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi") fun schermoDiviso() { show(); lancia(300, "Minuti") }
  @Test fun testoDoppio() { show(font = 2f); lancia(300, "Minuti") }

  @Test fun colDitoAncoraSullaRuota() {
    show()
    wheel("Minuti").performScrollTo()
    compose.mainClock.autoAdvance = false
    // 200 px in su: mezzo slop per prenderla, poi circa tre voci da 64.
    wheel("Minuti").performTouchInput { down(center); repeat(20) { moveBy(Offset(0f, -10f), 16) } }
    compose.mainClock.advanceTimeBy(32)
    val seen = written()
    assertNotEquals("12:00", seen)
    compose.runOnUiThread { confirm().fetchSemanticsNode().config[SemanticsActions.OnClick].action!!.invoke() }
    assertEquals(seen, delivered().toString())
    wheel("Minuti").performTouchInput { up() }
    settle()
    assertEquals(1, results.size)
  }

  /**
   * Il primo dito su un'ora mai stata in vista la segna come vista. Prima quel segno toglieva un modificatore a gesto in
   * corso: Compose annullava il gesto, la ruota restava ferma e si muoveva il foglio.
   */
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun ilPrimoTrascinamentoSuUnOraNonAncoraVista() {
    show()
    val body = compose.onNode(hasScrollAction() and hasAnyDescendant(hasContentDescription("Minuti")), useUnmergedTree = true)
    while (wheel("Minuti").fetchSemanticsNode().boundsInRoot.height < 100f) {
      compose.runOnUiThread { body.fetchSemanticsNode().config[SemanticsActions.ScrollBy].action!!.invoke(0f, 40f) }
      compose.waitForIdle()
    }
    confirm().assertIsNotEnabled()
    val top = wheel("Minuti").fetchSemanticsNode().positionInRoot.y
    compose.mainClock.autoAdvance = false
    wheel("Minuti").performTouchInput { down(center) }
    repeat(12) { wheel("Minuti").performTouchInput { moveBy(Offset(0f, -16f), 16) } }
    compose.mainClock.advanceTimeBy(32)
    assertTrue(written(), written() > "12:01")
    assertEquals("il foglio non si muove", top, wheel("Minuti").fetchSemanticsNode().positionInRoot.y, 1f)
    confirm().assertIsEnabled()
    wheel("Minuti").performTouchInput { up() }
    settle()
  }

  /** Un gesto che il sistema annulla non e' un lancio: la ruota si posa sulla voce al centro. */
  @Test fun unGestoAnnullatoNonLanciaLaRuota() {
    show()
    wheel("Minuti").performScrollTo()
    compose.mainClock.autoAdvance = false
    wheel("Minuti").performTouchInput { down(center); repeat(12) { moveBy(Offset(0f, -16f), 16) } }
    compose.mainClock.advanceTimeBy(32)
    val seen = written()
    assertNotEquals("12:00", seen)
    wheel("Minuti").performTouchInput { cancel() }
    settle()
    compose.mainClock.advanceTimeBy(4_000)
    assertEquals(seen, written())
    assertEquals(seen.drop(3), value("Minuti"))
  }

  @Test fun unToccoSuUnaVoceLontana() {
    show()
    wheel("Minuti").performScrollTo()
    compose.mainClock.autoAdvance = false
    wheel("Minuti").performTouchInput { click(center.copy(y = center.y + 120f)) }
    compose.mainClock.advanceTimeBy(96)
    val seen = written()
    tapConfirm()
    compose.mainClock.advanceTimeBy(32)
    assertEquals(seen, delivered().toString())
    settle()
  }

  @Test fun colMouse() {
    show()
    wheel("Minuti").performScrollTo()
    // La rotella del mouse sopra la ruota scorre il foglio, come sempre: non cambia l'ora da sola.
    wheel("Minuti").performMouseInput { moveTo(center); scroll(3f); scroll(-3f) }
    compose.waitForIdle()
    assertEquals("12:00", written())
    compose.mainClock.autoAdvance = false
    wheel("Minuti").performMouseInput { moveTo(center); press(); repeat(8) { moveBy(Offset(0f, -20f), 16) }; release() }
    compose.mainClock.advanceTimeBy(150)
    // Il tasto del mouse che scende su «Conferma» ferma la ruota; si consegna quello che si vede col tasto giu'.
    confirm().performMouseInput { moveTo(center); press() }
    compose.mainClock.advanceTimeBy(32)
    val seen = written()
    assertNotEquals("12:00", seen)
    compose.mainClock.advanceTimeBy(400)
    assertEquals("ferma", seen, written())
    confirm().performMouseInput { release() }
    compose.mainClock.advanceTimeBy(32)
    assertEquals(seen, delivered().toString())
    settle()
    assertEquals(seen.drop(3), value("Minuti"))
  }

  // -------- TalkBack --------

  private fun action(name: String, label: String) = compose.runOnUiThread {
    wheel(name).fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }.action()
  }

  @Test fun talkBackAumentaEConfermaSubito() {
    show()
    wheel("Minuti").performScrollTo()
    compose.mainClock.autoAdvance = false
    action("Minuti", "Aumenta")
    compose.mainClock.advanceTimeBy(32)
    // La ruota sta ancora arrivando; TalkBack ha gia' letto 01.
    compose.runOnUiThread { confirm().fetchSemanticsNode().config[SemanticsActions.OnClick].action!!.invoke() }
    assertEquals(LocalTime.of(12, 1), delivered())
    settle()
  }

  @Test fun unAzioneDiTalkBackFermaIlLancio() {
    show()
    wheel("Minuti").performScrollTo()
    compose.mainClock.autoAdvance = false
    fling("Minuti")
    compose.mainClock.advanceTimeBy(300)
    val seen = written().drop(3).toInt()
    action("Minuti", "Aumenta")
    settle()
    compose.mainClock.advanceTimeBy(4_000)
    assertEquals("un passo da quella che c'era, e il lancio non la riscrive", seen + 1, value("Minuti").toInt())
    confirm().performClick()
    assertEquals(seen + 1, delivered().minute)
  }

  // -------- 12 ore --------

  private val period = SemanticsMatcher("ruota di AM e PM") {
    it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.range == 0f..1f
  }

  @Test fun laRuotaDiAmEPm() {
    show(initial = Instant.parse("2026-11-10T07:30:00Z"), use24Hour = false)
    val node = compose.onNode(period, useUnmergedTree = true)
    node.performScrollTo()
    compose.mainClock.autoAdvance = false
    node.performTouchInput { down(center); repeat(8) { moveBy(Offset(0f, -10f), 16) }; up() }
    compose.mainClock.advanceTimeBy(32)
    assertTrue(written(), written().contains("PM"))
    tapConfirm()
    compose.mainClock.advanceTimeBy(32)
    assertEquals(LocalTime.of(20, 30), delivered())
    settle()
    assertEquals("PM", node.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
  }

  @Test fun leOreADodiciOre() {
    show(initial = Instant.parse("2026-11-10T07:30:00Z"), use24Hour = false)
    wheel("Ora").performScrollTo()
    compose.mainClock.autoAdvance = false
    fling("Ora")
    compose.mainClock.advanceTimeBy(300)
    val seen = written()
    assertNotEquals("8:30", seen.take(4))
    tapConfirm()
    compose.mainClock.advanceTimeBy(32)
    val hour = delivered().hour
    assertEquals(seen.substringBefore(':'), (if (hour % 12 == 0) 12 else hour % 12).toString())
    assertEquals(seen.contains("PM"), hour >= 12)
    settle()
    compose.mainClock.advanceTimeBy(4_000)
    assertEquals("AM e PM non girano dopo", seen, written())
  }

  // -------- un'ora che non si puo' scegliere --------

  @Test @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi") fun unOraPassataAlCentroNonSiConsegnaEIlFoglioLoDice() {
    show()
    wheel("Ora").performScrollTo()
    compose.mainClock.autoAdvance = false
    // Indietro di due o tre ore: le 9 o le 10, prima delle 11 di adesso.
    wheel("Ora").performTouchInput { down(center); repeat(17) { moveBy(Offset(0f, 10f), 16) } }
    compose.mainClock.advanceTimeBy(32)
    val seen = written()
    assertTrue(seen, seen < "11:00")
    wheel("Ora").performTouchInput { up() }
    tapConfirm()
    settle()
    assertTrue("niente consegna", results.isEmpty())
    compose.onNodeWithText("Scegli un orario futuro entro i limiti consentiti.").assertIsDisplayed()
    assertEquals("la ruota e' ferma li'", seen.take(2), value("Ora"))
  }

  @Test fun daUnOraPassataIlTastoNonSembraMorto() {
    show()
    wheel("Ora").performScrollTo()
    clock.now = Instant.parse("2026-11-09T12:30:00Z")
    compose.mainClock.advanceTimeBy(1_100)
    compose.waitForIdle()
    confirm().assertIsNotEnabled()
    compose.mainClock.autoAdvance = false
    fling("Ora")
    compose.mainClock.advanceTimeBy(300)
    val seen = written()
    assertTrue(seen, seen > "13:30")
    confirm().assertIsEnabled()
    tapConfirm()
    compose.mainClock.advanceTimeBy(32)
    assertEquals(seen, delivered().toString())
    settle()
  }

  @Test fun fermaNonCostaNiente() {
    show()
    wheel("Minuti").performScrollTo()
    fling("Minuti")
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(5_000)
    var writes = 0
    val observer = Snapshot.registerGlobalWriteObserver { writes++ }
    compose.mainClock.advanceTimeBy(900)
    observer.dispose()
    assertTrue("a riposo scrive solo l'orologio del foglio, una volta al secondo: $writes", writes <= 2)
  }
}
