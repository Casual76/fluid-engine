package dev.antigravity.fluidengine.sample.r40b4b

import android.os.Looper
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidStepper
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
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
 * R40-B4b · La pressione di uno stepper, a tabella, col dito vero. Le regole sono tre:
 *  - vale se lo stepper era acceso al contatto e lo e' rimasto fino alla fine;
 *  - e' di un dito solo, il primo, e del segno sotto di lui al contatto;
 *  - chi la interrompe (spegnimento, uscita dal segno, lista che scorre) la chiude per sempre: serve un contatto nuovo.
 *
 * Dopo ogni riga lo stepper deve rispondere a un tocco nuovo: nessuna pressione lascia niente a quella dopo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class R40B4bStepperPressTableTest {
  @get:Rule
  val compose = createComposeRule()

  private var value by mutableIntStateOf(10)
  private var on by mutableStateOf(true)
  private var range by mutableStateOf(0..1_000)
  private val scroll = ScrollState(0)
  private val wrong = ArrayList<String>()
  private var rtl = false
  private var row = ""

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun wait(frames: Int) = repeat(frames) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  /** Un segno: dove sta, in frazione della larghezza. */
  private val plus get() = if (rtl) 0.2f else 0.8f
  private val minus get() = 1f - plus

  private fun down(at: Float, id: Int = 0) = compose.onNodeWithTag("s").performTouchInput { down(id, Offset(width * at, height / 2f)) }
  private fun up(id: Int = 0) = compose.onNodeWithTag("s").performTouchInput { up(id) }

  /** Alza il dito dopo averlo tenuto fermo: la lista non prende slancio e lo stepper resta dov'e'. */
  private fun liftStill() = compose.onNodeWithTag("s").performTouchInput { advanceEventTime(300); up() }

  /** Il dito [id] scivola fino a [x] (frazione della larghezza) e [y] (dell'altezza), in otto passi. */
  private fun slide(fromX: Float, x: Float, y: Float = 0.5f, id: Int = 0) = compose.onNodeWithTag("s").performTouchInput {
    for (i in 1..8) moveTo(id, Offset(width * (fromX + (x - fromX) * i / 8f), height * (0.5f + (y - 0.5f) * i / 8f)), delayMillis = 8L)
  }

  private fun light(lit: Boolean) {
    on = lit
    wait(3)
  }

  private fun check(what: String, expected: Int) {
    if (value != expected) wrong += "$row · $what: $value invece di $expected"
  }

  private fun check(what: String, ok: Boolean) {
    if (!ok) wrong += "$row · $what: $value"
  }

  /** Tiene giu' il «+» finche' ripete, e dice il valore a cui e' arrivato. */
  private fun hold(at: Float = plus): Int {
    down(at)
    wait(65)
    return value
  }

  /** Una riga della tabella: da 10, con lo stepper acceso; poi un tocco nuovo sul «+» e uno sul «−» devono contare. */
  private fun row(name: String, lit: Boolean = true, body: () -> Unit) {
    row = name
    range = 0..1_000
    value = 10
    on = lit
    wait(12)
    body()
    // Alla fine della riga nessuno conta piu' da solo.
    val end = value
    wait(40)
    check("dopo l'ultimo dito il valore si muove", end)
    range = 0..1_000
    scroll.dispatchRawDelta(-scroll.value.toFloat())
    light(true)
    wait(6)
    down(plus); wait(4); up(); wait(6)
    check("il tocco dopo, sul «+»", end + 1)
    down(minus); wait(4); up(); wait(6)
    check("il tocco dopo, sul «-»", end)
  }

  private fun table(glass: Boolean, rightToLeft: Boolean = false) {
    rtl = rightToLeft
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val page = if (glass) rememberGlassBackdrop() else null
        CompositionLocalProvider(
          LocalFluidCanvasBackdrop provides page,
          LocalLayoutDirection provides if (rightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          Box(Modifier.fillMaxSize()) {
            if (page != null) Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFF7FA7D9)))
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
              Box(Modifier.height(400.dp))
              Box(Modifier.padding(horizontal = 120.dp)) {
                FluidStepper(value, { value = it }, Modifier.testTag("s"), range = range, enabled = on, label = "Copie")
              }
              Box(Modifier.height(2_000.dp))
            }
          }
        }
      }
    }
    wait(20)

    // Acceso o spento al contatto, durante, al rilascio: tutte e otto. Conta solo acceso-acceso-acceso.
    for (long in listOf(false, true)) for (mask in 0 until 8) {
      val (start, middle, last) = List(3) { mask shr it and 1 == 1 }
      row("${if (long) "tenuto" else "tocco"}, acceso al contatto=$start durante=$middle al rilascio=$last", lit = start) {
        down(plus)
        wait(if (long) 65 else 3)
        val before = value
        check("al contatto", if (start && long) before >= 13 else before == 10)
        light(middle)
        if (!(start && middle)) {
          wait(65)
          check("a dito ancora giu'", before)
        }
        light(last)
        val released = value
        if (!(start && middle && last)) {
          wait(65)
          check("a dito ancora giu', dopo l'ultimo cambio", released)
        }
        up(); wait(1)
        check("al rilascio", if (start && middle && last) (if (long) value >= released else value == 11) else value == released)
      }
    }
    // Un cambio di segno appartiene a un contatto nuovo.
    row("tenuto «+», alzato, subito un tocco sul «-»") {
      val top = hold()
      up(); wait(1)
      down(minus); wait(16)
      check("il «-» eredita la ripetizione del «+»", top)
      up(); wait(6)
      check("il «-»", top - 1)
    }
    row("tenuto «+», alzato, subito tenuto il «-»") {
      val top = hold()
      up(); wait(1)
      down(minus)
      var highest = value
      repeat(65) { wait(1); highest = maxOf(highest, value) }
      check("sale ancora fino a $highest", highest == top)
      check("scende", value <= top - 3)
      up()
    }
    row("tocchi alternati in fretta") {
      repeat(5) {
        down(plus); wait(2); up(); wait(1)
        down(minus); wait(2); up(); wait(1)
      }
      wait(6)
      check("cinque su e cinque giu'", 10)
    }
    row("tenuto «+», il dito scivola sul «-»") {
      hold()
      slide(plus, minus)
      val slid = value
      wait(65)
      check("conta ancora", slid)
      up(); wait(6)
      check("al rilascio", slid)
    }
    row("tocco sul «+» che scivola sul «-» e si alza") {
      down(plus); wait(2)
      slide(plus, minus)
      up(); wait(6)
      check("un tocco trascinato altrove", 10)
    }
    // Due dita: comanda il primo.
    row("due dita, si alza prima il secondo") {
      hold()
      down(minus, 1); wait(20)
      val both = value
      up(1); wait(30)
      check("il primo dito, ancora giu', conta", value > both)
      up(0); wait(1)
      val end = value
      wait(30)
      check("alzato anche il primo", end)
    }
    row("due dita, si alza prima il primo") {
      hold()
      down(minus, 1); wait(20)
      up(0); wait(1)
      val end = value
      wait(65)
      check("il secondo dito non eredita", end)
      up(1); wait(6)
      check("alzato anche il secondo", end)
    }
    row("due dita, spento e riacceso") {
      val top = hold()
      down(minus, 1); wait(2)
      val both = value
      light(false); light(true); wait(65)
      check("con le due dita giu' (da $top)", both)
      up(0); up(1); wait(6)
      check("alzate", both)
    }
    // Ai capi.
    row("tenuto fino al massimo") {
      range = 0..13; wait(2)
      hold(); wait(60)
      check("il massimo", 13)
      up(); wait(6)
      check("al rilascio", 13)
    }
    row("tenuto e il massimo si abbassa") {
      val top = hold()
      range = 0..top; wait(60)
      check("oltre il massimo nuovo", value <= top)
      up()
    }
    row("al massimo da subito") {
      range = 0..10; wait(2)
      down(plus); wait(3); up(); wait(6)
      check("tocco al massimo", 10)
      hold(); up(); wait(6)
      check("tenuto al massimo", 10)
    }
    // Il dito che esce e rientra.
    val out = if (rtl) -0.6f else 1.6f
    row("tenuto, il dito esce di lato e resta fuori") {
      hold()
      slide(plus, out)
      val left = value
      wait(65)
      check("fuori conta ancora", left)
      up(); wait(6)
      check("al rilascio", left)
    }
    row("tenuto, il dito esce e rientra") {
      hold()
      slide(plus, out)
      val left = value
      slide(out, plus); wait(65)
      check("rientrato riprende", left)
      up(); wait(6)
      check("al rilascio", left)
    }
    row("tenuto, il dito trema dentro il margine") {
      hold()
      slide(plus, plus + if (rtl) -0.25f else 0.25f)
      val near = value
      wait(65)
      check("a 5 dp dal bordo smette", value > near)
      up()
    }
    // La lista prende il dito.
    row("tenuto, la lista scorre") {
      hold()
      compose.onNodeWithTag("s").performTouchInput { repeat(10) { moveBy(Offset(0f, -30f), delayMillis = 8L) } }
      check("la lista doveva scorrere", scroll.value > 0)
      val taken = value
      wait(65)
      check("conta ancora", taken)
      liftStill(); wait(6)
      check("al rilascio", taken)
    }
    row("tocco che diventa scorrimento") {
      down(plus); wait(2)
      compose.onNodeWithTag("s").performTouchInput { repeat(10) { moveBy(Offset(0f, -30f), delayMillis = 8L) } }
      liftStill(); wait(6)
      check("scorrendo", 10)
    }
    println("B4B tabella vetro=$glass rtl=$rightToLeft: ${wrong.size} sbagliate\n" + wrong.joinToString("\n"))
    assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
  }

  @Test fun `la tabella, nella lastra di vetro`() = table(glass = true)

  @Test fun `la tabella, sulla pastiglia opaca`() = table(glass = false)

  @Test fun `la tabella, da destra a sinistra`() = table(glass = true, rightToLeft = true)
}
