package dev.antigravity.fluidengine.sample.r39

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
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
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.withKeyDown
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
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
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
    page(font, mode, reduced) {
      var open by remember { mutableStateOf(true) }
      // L'app non chiude il foglio alla conferma: cosi' si vede dove si e' fermata la ruota.
      FluidDateTimeSheet(open, { open = false }, { results += it }, quickOptions = options, clock = clock,
        locale = if (use24Hour) Locale.ITALY else Locale.US, zone = rome, initialInstant = initial, use24Hour = use24Hour)
    }
  }

  /** Una pagina col suo host dei modali, e [content] sopra. */
  protected fun page(
    font: Float = 1f, mode: ThemeMode = ThemeMode.LIGHT, reduced: Boolean = false, haptics: FluidHaptics? = null,
    content: @Composable () -> Unit,
  ) {
    compose.setContent {
      modes = LocalInputModeManager.current
      FluidTheme(settings = remember { EngineSettings(themeMode = mode) }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalDensity provides Density(LocalDensity.current.density, font),
          LocalFluidLabels provides FluidLabels(),
          LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
          LocalFluidHaptics provides (haptics ?: LocalFluidHaptics.current),
        ) {
          Box(Modifier.fillMaxSize()) {
            content()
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

  /**
   * Un dito per ruota, tutti insieme: ogni ruota gira del numero di voci detto (avanti se positivo), il dito si ferma e si alza
   * senza lancio. Le ruote partono e si posano negli stessi fotogrammi. A xhdpi una voce e' 64 px; i primi 20 fanno la presa.
   */
  protected fun insieme(vararg drags: Pair<String, Int>) {
    val centres = drags.map { (name, _) -> wheel(name).fetchSemanticsNode().let { it.positionInRoot + Offset(it.size.width / 2f, it.size.height / 2f) } }
    val origin = wheel(drags[0].first).fetchSemanticsNode().positionInRoot
    wheel(drags[0].first).performTouchInput {
      centres.forEachIndexed { i, c -> down(i, c - origin) }
      fun all(by: (Int) -> Float) { drags.forEachIndexed { i, (_, rows) -> updatePointerBy(i, Offset(0f, -by(rows))) }; move(16) }
      all { if (it > 0) 20f else -20f }
      repeat(8) { all { rows -> rows * 8f } }
      repeat(3) { all { 0.5f }; all { -0.5f } }
      advanceEventTime(200)
      centres.indices.forEach { up(it) }
    }
  }

  /** Un fotogramma alla volta, a tempo fermo: [each] vede ogni stato in mezzo. */
  protected fun frames(count: Int, each: (Int) -> Unit = {}) = repeat(count) {
    compose.runOnUiThread { Snapshot.sendApplyNotifications() }
    compose.mainClock.advanceTimeByFrame()
    each(it)
  }

  protected fun settle() {
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
  }

  // -------- tastiera fisica --------

  protected fun key(key: Key) { compose.onRoot().performKeyInput { pressKey(key) }; compose.waitForIdle() }

  protected fun keyboard() {
    compose.runOnUiThread { modes.requestInputMode(InputMode.Keyboard) }
    compose.waitForIdle()
  }

  protected fun focused(): String = compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString("|") { n ->
    (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
      ?: n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }).orEmpty()
  }

  /** Tab fino a [name]; dice quante fermate. */
  protected fun tabTo(name: String): Int {
    repeat(120) { key(Key.Tab); if (focused() == name) return it + 1 }
    error("il Tab non arriva a «$name»; ora e' su «${focused()}»")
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

  /** La notte in cui le 2 ci sono due volte: i minuti cambiati in corsa fanno richiedere quale delle due, come da fermi. */
  @Test fun lOraRipetutaSiRichiedeSeIMinutiCambiano() {
    clock.now = Instant.parse("2026-10-24T10:00:00Z")
    show(initial = Instant.parse("2026-10-25T00:30:00Z"))
    compose.onNodeWithText("UTC+01:00").performScrollTo().performClick()
    compose.waitForIdle()
    wheel("Minuti").performScrollTo()
    compose.mainClock.autoAdvance = false
    wheel("Minuti").performTouchInput { down(center); repeat(8) { moveBy(Offset(0f, -10f), 16) } }
    compose.mainClock.advanceTimeBy(32)
    val seen = written()
    assertNotEquals("02:30", seen)
    wheel("Minuti").performTouchInput { up() }
    tapConfirm()
    settle()
    assertTrue("prima si sceglie quale delle due", results.isEmpty())
    compose.onNodeWithText("UTC+01:00").performScrollTo().performClick()
    confirm().performClick()
    compose.waitForIdle()
    assertEquals(Instant.parse("2026-10-25T01:${seen.drop(3)}:00Z"), results.single().instant)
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

/** R39-AC, punto 4 del critico: data e ora a mano con la sola tastiera fisica, senza confermare un'ora mai vista (M-151). */
class R39AcKeyboardTest : R39AcSheetFixture() {
  /** La fascia del valore scelto sta tutta nella parte visibile del corpo che scorre. */
  private fun bandVisible(name: String, font: Float): Boolean {
    val node = wheel(name).fetchSemanticsNode()
    val middle = node.positionInRoot.y + node.size.height / 2f
    val reach = 17f * minOf(font, 1.6f) * 2f
    return node.boundsInRoot.top <= middle - reach && node.boundsInRoot.bottom >= middle + reach
  }

  private fun sceltaAMano(font: Float = 1f, mode: ThemeMode = ThemeMode.LIGHT) {
    show(font = font, mode = mode)
    keyboard()
    tabTo("Ora")
    assertTrue("la fascia delle ore e' in vista", bandVisible("Ora", font))
    repeat(3) { key(Key.DirectionDown) }
    assertEquals("freccia giu' porta la voce sotto", "15", value("Ora"))
    key(Key.DirectionUp)
    assertEquals("14", value("Ora"))
    key(Key.Tab)
    assertEquals("Minuti", focused())
    assertTrue("la fascia dei minuti e' in vista", bandVisible("Minuti", font))
    key(Key.DirectionUp)
    assertEquals("gira: dopo 00 c'e' 59", "59", value("Minuti"))
    key(Key.DirectionLeft)
    assertEquals("sinistra passa alle ore", "Ora", focused())
    confirm().assertIsEnabled()
    tabTo("Conferma")
    key(Key.Enter)
    assertEquals(LocalTime.of(14, 59), delivered())
  }

  @Test fun telefono() = sceltaAMano()
  @Test fun telefonoScuro() = sceltaAMano(mode = ThemeMode.DARK)
  @Test fun telefonoTestoDoppio() = sceltaAMano(font = 2f)
  @Test @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi") fun schermoDiviso() = sceltaAMano()
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun telefonoOrizzontale() = sceltaAMano()
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun telefonoOrizzontaleTestoDoppio() = sceltaAMano(font = 2f)
  @Test @Config(qualifiers = "it-rIT-w1280dp-h800dp-land-xhdpi") fun tablet() = sceltaAMano()

  /** Chi accetta l'ora proposta la deve solo vedere: il Tab ci passa, e basta quello. */
  private fun soloTab(font: Float = 1f) {
    show(font = font)
    keyboard()
    tabTo("Ora")
    confirm().assertIsEnabled()
    tabTo("Conferma")
    key(Key.Enter)
    assertEquals(LocalTime.of(12, 0), delivered())
  }

  @Test fun senzaCambiareNiente() = soloTab()
  @Test @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi") fun senzaCambiareNienteSchermoDiviso() = soloTab()
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun senzaCambiareNienteOrizzontale() = soloTab()
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun senzaCambiareNienteOrizzontaleTestoDoppio() = soloTab(2f)

  /** M-151 resta: finche' il fuoco non arriva alle ruote, «Conferma» aspetta. */
  @Test @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi") fun primaDiVedereLOraNonSiConferma() {
    show()
    keyboard()
    repeat(4) { key(Key.Tab) }
    confirm().assertIsNotEnabled()
  }

  @Test fun tenutaPremutaLaRuotaStaDietroAlValore() {
    show()
    keyboard()
    tabTo("Minuti")
    compose.mainClock.autoAdvance = false
    repeat(12) {
      compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
      // Col tempo fermo lo dice la prova che qualcosa e' cambiato; sul telefono lo fa il ciclo dei messaggi.
      compose.runOnUiThread { Snapshot.sendApplyNotifications() }
      compose.mainClock.advanceTimeBy(48)
      assertEquals("12:%02d".format(it + 1), written())
    }
    assertEquals("12:12", written())
    compose.runOnUiThread { confirm().fetchSemanticsNode().config[SemanticsActions.OnClick].action!!.invoke() }
    assertEquals(LocalTime.of(12, 12), delivered())
    settle()
    assertEquals("12", value("Minuti"))
  }

  @Test fun aDodiciOreAncheAmEPm() {
    show(initial = Instant.parse("2026-11-10T10:30:00Z"), use24Hour = false)
    keyboard()
    tabTo("Ora")
    assertEquals("11:30 AM", written().replace('\u202f', ' '))
    key(Key.DirectionDown)
    assertEquals("oltre le 11 gira anche AM e PM", "12:30 PM", written().replace('\u202f', ' '))
    tabTo("AM/PM")
    key(Key.DirectionUp)
    assertEquals("12:30 AM", written().replace('\u202f', ' '))
    tabTo("Conferma")
    key(Key.Enter)
    // Mezzanotte e mezza del 10 e' dopo le 11 del 9: si puo'.
    assertEquals(LocalTime.of(0, 30), delivered())
  }

  /** L'anello del fuoco nei pixel: attorno al valore scelto della colonna, dell'accento, e via quando il fuoco passa. */
  private fun ring(mode: ThemeMode, font: Float = 1f) {
    show(font = font, mode = mode)
    keyboard()
    tabTo("Ora")
    val hour = wheel("Ora").fetchSemanticsNode().boundsInWindow
    val band = 17f * 2f * minOf(font, 1.6f)
    fun ink(): Int {
      repeat(3) { compose.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
      val image = checkNotNull(R39Pixels.copyWindow(compose.activity))
      val y = (hour.center.y - band + 2f).toInt()
      // Il colore pieno dell'anello sul bordo alto della fascia, in mezzo alla colonna.
      return image.getPixel(hour.center.x.toInt(), y).also { image.recycle() }
    }
    val on = ink()
    key(Key.Tab)
    val off = ink()
    fun lum(c: Int) = androidx.compose.ui.graphics.Color(c).luminance()
    val ratio = (maxOf(lum(on), lum(off)) + 0.05f) / (minOf(lum(on), lum(off)) + 0.05f)
    println("R39-AC anello $mode: ${Integer.toHexString(on)} su ${Integer.toHexString(off)}, $ratio:1")
    assertTrue("l'anello si distingue: $ratio", ratio >= 3f)
  }
  @Test fun anelloChiaro() = ring(ThemeMode.LIGHT)
  @Test fun anelloScuro() = ring(ThemeMode.DARK)
  @Test fun anelloAmoledTestoDoppio() = ring(ThemeMode.AMOLED, 2f)

  @Test fun ilTabTornaIndietro() {
    show()
    keyboard()
    tabTo("Minuti")
    compose.onRoot().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
    compose.waitForIdle()
    assertEquals("Ora", focused())
  }

  /** Le frecce con Ctrl, Alt o Meta sono scorciatoie di altri: la ruota non gira e non se le tiene. */
  @Test fun leFrecceConUnModificatoreNonSonoDellaRuota() {
    show()
    keyboard()
    for (modifier in listOf(Key.CtrlLeft, Key.AltLeft, Key.MetaLeft)) for (arrow in listOf(Key.DirectionDown, Key.DirectionUp)) {
      tabTo("Minuti")
      compose.onRoot().performKeyInput { withKeyDown(modifier) { pressKey(arrow) } }
      compose.waitForIdle()
      assertEquals("$modifier e $arrow", "12:00", written())
    }
    tabTo("Minuti")
    key(Key.DirectionDown)
    assertEquals("da sola si'", "12:01", written())
  }

  /** Col dito nessuno mette il fuoco su una ruota, nemmeno chi lo chiede: porterebbe il foglio a scorrere da solo. */
  @Test fun ilFuocoSullaRuotaSoloConLaTastiera() {
    show()
    fun ask() = compose.runOnUiThread { wheel("Minuti").fetchSemanticsNode().config[SemanticsActions.RequestFocus].action!!.invoke() }
    ask()
    compose.waitForIdle()
    assertNotEquals("Minuti", focused())
    keyboard()
    ask()
    compose.waitForIdle()
    assertEquals("Minuti", focused())
  }

  /** Col dito il foglio si apre com'era: il fuoco non va sulle ruote e il corpo non scorre da solo. */
  @Test @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi") fun colDitoNienteFuoco() {
    show()
    assertTrue(focused(), focused() != "Ora")
    wheel("Ora").performScrollTo()
    fling("Ora")
    compose.waitForIdle()
    assertTrue(focused(), focused() !in listOf("Ora", "Minuti"))
  }
}

/** La ruota in vista per un lettore di schermo o col dito basta che mostri il valore scelto, anche a telefono girato. */
class R39AcSeenTest : R39AcSheetFixture() {
  private fun reach() {
    show()
    wheel("Minuti").performScrollTo()
    compose.waitForIdle()
    confirm().assertIsEnabled()
  }
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun orizzontale() = reach()
}
