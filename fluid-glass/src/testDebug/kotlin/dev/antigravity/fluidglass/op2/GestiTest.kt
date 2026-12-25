@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op2

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidglass.contract.Apart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.steps.s01.DropScene
import dev.antigravity.fluidglass.steps.s04.SplitScene
import dev.antigravity.fluidglass.steps.s05.DrawScene
import dev.antigravity.fluidglass.steps.s05.Groove
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** I gesti dei passi 1, 4 e 5, col guscio vero e una sabbia finta: che cosa succede sotto il dito, fotogramma per fotogramma. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class GestiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val p by lazy { Prova(compose) }

  @Before fun start() = acceptPairs()
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun near(what: String, a: Offset, b: Offset, by: Float) = assertTrue("$what: $a invece di $b", (a - b).getDistance() <= by)
  private val broken get() = p.tatto.count(FluidHapticEvent.Threshold)

  /** Chi si ricompone mentre gira [block]: il nome di ogni funzione, quante volte. */
  @OptIn(InternalComposeTracingApi::class)
  private fun recomposed(block: () -> Unit): Map<String, Int> {
    val seen = HashMap<String, Int>()
    Composer.setTracer(object : CompositionTracer {
      override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { seen.merge(info, 1, Int::plus) }
      override fun traceEventEnd() {}
      override fun isTraceInProgress() = true
    })
    try { block() } finally { Composer.setTracer(null) }
    return seen
  }

  @Test fun `mentre si trascina non si ricompone niente, in nessuno dei tre passi`() {
    p.show(Step.Drop); p.shot().recycle(); p.rest(); val mine = ArrayList<String>()
    for (step in listOf(Step.Drop, Step.Split, Step.Draw)) {
      if (step != Step.Drop) p.go(step)
      val from = p.center(if (step == Step.Split) 1 else 0); p.drag(from, from + Offset(20f, -32f), 10, lift = false)
      // Il vetro si sveglia una volta, al primo movimento o quando nasce la coda. Dopo, niente.
      val seen = recomposed { for (i in 1..18) p.move(from + Offset(20f + i, -32f - 1.5f * i)) }
      println("$step: ${seen.entries.sortedByDescending { it.value }.take(12)}")
      mine += seen.keys.filter { it.startsWith("dev.antigravity.fluidglass.") }.map { "$step: $it" }; p.up(); p.rest()
    }
    assertEquals("", mine.joinToString("\n"))
  }

  // --- passo 4

  @Test fun `il ponte si rompe una volta, un colpo solo, nel fotogramma in cui si vede sparire`() {
    p.show(Step.Split); val from = p.center(1); val salti = Salti(p, without = 1)
    var seen = -1; var felt = -1
    p.drag(from, from + Offset(80f, -100f), steps = 40, lift = false) { i ->
      val of = IntArray(5); p.field().islands(of)
      if (seen < 0 && of.withIndex().none { (j, n) -> j != 1 && n == of[1] }) seen = i
      if (felt < 0 && broken > 0) felt = i
      if (felt < 0) assertFalse("riuscito prima di sentirlo, al passo $i", p.journey.current.isDone)
      near("sotto il dito", p.center(1), from + Offset(80f, -100f) * (i / 40f), .6f); salti.look("passo $i")
    }
    assertTrue("mai staccata", seen > 5); assertTrue("si vede al passo $seen, si sente al $felt", abs(seen - felt) <= 1)
    assertEquals(1, broken); assertTrue(p.journey.current.isDone)
    // Le altre si muovono, ma piano: mai piu' di quanto si muove il dito.
    assertTrue("${salti.worst} px, ${salti.where}", salti.worst in .1f..3.2f)
    p.up(); p.rest(); assertEquals(1, broken)
  }

  @Test fun `le altre gocce le vanno dietro finche' il ponte tiene, poi tornano al loro posto`() {
    p.show(Step.Split); val rest = p.guide.pieces.map { it.frame.center }; val from = p.center(1)
    var most = 0f
    fun look() { if (broken == 0) for (i in listOf(0, 2, 3, 4)) most = maxOf(most, (p.center(i) - rest[i]).getDistance()) }
    p.drag(from, from + Offset(62f, -20f), steps = 24, lift = false) { look() }
    repeat(20) { p.frame(); look() }
    assertTrue("si sporge di $most", most > 1.5f && most < SplitScene.Lean + 1f)
    p.move(from + Offset(150f, -120f)); p.up(); p.rest()
    for (i in listOf(0, 2, 3, 4)) near("goccia $i", p.center(i), rest[i], .1f)
  }

  @Test fun `lasciata vicino resta attaccata, da ferma, e non chiede fotogrammi`() {
    p.show(Step.Split); val from = p.center(1)
    p.drag(from, from + Offset(34f, -14f), steps = 20); p.rest()
    near("dove l'ha lasciata", p.center(1), from + Offset(34f, -14f), 12f)
    assertEquals("resta una sagoma sola", 1, p.field().islands()); assertEquals(0, broken); assertFalse(p.journey.current.isDone)
    p.still("gocce fuse"); assertEquals(1, p.field().islands())
  }

  @Test fun `si stacca, si riattacca e si ristacca senza salti`() {
    p.show(Step.Split); val from = p.center(1); val far = from + Offset(110f, -70f)
    p.touch { down(from) }; p.frame(); val salti = Salti(p, without = 1)
    fun go(a: Offset, b: Offset) { for (i in 1..30) { p.move(a + (b - a) * (i / 30f)); salti.look("$a>$b, $i") } }
    go(from, far); assertEquals(1, broken); assertEquals(2, p.field().islands())
    go(far, from); p.frames(30); assertEquals("riattaccarsi non e' rompersi", 1, broken); assertEquals(1, p.field().islands())
    go(from, far); assertEquals(2, broken); assertEquals(2, p.field().islands())
    p.up(); p.rest(); assertTrue("${salti.worst} px, ${salti.where}", salti.worst < 4.5f)
  }

  @Test fun `si stacca anche dopo che il dito l'ha lasciata`() {
    p.show(Step.Split); val from = p.center(1)
    p.touch { down(from) }; p.frame(); for (i in 1..4) p.move(from + Offset(12f * i, -7f * i)); assertEquals(0, broken); p.up()
    val salti = Salti(p); var n = 0; while (!p.guide.isResting && n++ < 200) { p.frame(); salti.look("dopo $n") }
    assertEquals(1, broken); assertTrue(p.journey.current.isDone); assertTrue("${salti.worst} px, ${salti.where}", salti.worst < 14f)
  }

  @Test fun `lanciata forte non esce dallo schermo`() {
    p.show(Step.Split); val s = p.stage
    for (to in listOf(Offset(90f, 0f), Offset(-90f, 0f), Offset(0f, -90f), Offset(0f, 90f))) {
      val from = p.center(1); p.touch { down(from) }; p.frame(); for (i in 1..3) p.move(from + to * (i / 1f)); p.up()
      var n = 0
      while (!p.guide.isResting && n++ < 200) { p.frame(); val f = p.guide.pieces[1].frame; assertTrue("$to: $f", f.left >= -2f && f.right <= s.size.width + 2f && f.top >= 0f && f.bottom <= s.size.height) }
      val f = p.guide.pieces[1].frame; assertTrue("$to: $f sulla frase", f.bottom <= s.px(s.phraseY - s.phraseSize * 2f) + 1f)
    }
  }

  @Test fun `due dita tirano due gocce, e alzandone uno l'altra resta in mano`() {
    p.show(Step.Split); val a = p.center(1); val b = p.center(3)
    p.touch { down(0, a); down(1, b) }; p.frame()
    // Quando una si stacca le altre tornano indietro, e possono ritoccarla per un fotogramma: non e' una rottura in piu'.
    val alone = BooleanArray(5); var seen = 0
    fun look() { val of = IntArray(5); p.field().islands(of); for (k in listOf(1, 3)) { val now = of.withIndex().none { (j, n) -> j != k && n == of[k] }; if (now && !alone[k]) seen++; alone[k] = now } }
    for (i in 1..20) { p.touch { updatePointerTo(0, a + Offset(4f * i, -3f * i)); updatePointerTo(1, b + Offset(-2f * i, 5f * i)); move(16) }; p.frame(); look() }
    near("la prima", p.center(1), a + Offset(80f, -60f), 1f); near("la seconda", p.center(3), b + Offset(-40f, 100f), 1f)
    assertTrue("tutte e due libere", alone[1] && alone[3]); assertEquals("un colpo per goccia; rotture viste: $seen", 2, broken); p.up(0)
    p.move(b + Offset(-20f, 120f), 1); near("la seconda resta sotto il dito", p.center(3), b + Offset(-20f, 120f), 1f)
    p.up(1); p.rest(); assertEquals(3, p.field().islands())
  }

  @Test fun `alzando un dito l'altra goccia resta sotto il suo, anche se quel dito e' fermo`() {
    // Senza movimento le gocce vanno subito dove devono: chi non e' piu' in mano si vede in un fotogramma.
    p.show(Step.Split, EngineSettings(reducedMotion = true)); val a = p.center(1); val b = p.center(3); val to = b + Offset(-20f, 90f)
    p.touch { down(0, a); down(1, b) }; p.frame(); p.move(to, 1); near("sotto il dito", p.center(3), to, .5f)
    p.up(0); p.frames(12); near("l'altro dito si e' alzato", p.center(3), to, .5f)
    p.touch { advanceEventTime(300); up(1) }; p.rest(); near("lasciata li'", p.center(3), to, 1f)
  }

  @Test fun `se il dito si ferma prima di alzarsi la goccia resta li', nei passi 1 e 4`() {
    p.show(Step.Drop); p.shot().recycle(); p.rest(); var from = p.center(); var to = from + Offset(-90f, -80f)
    p.drag(from, to, 3, lift = false); p.touch { advanceEventTime(300); up() }; p.rest(); assertEquals(Step.Drop, p.journey.step); near("passo 1", p.center(), to, 12f)
    p.go(Step.Split); from = p.center(1); to = from + Offset(60f, -90f)
    p.drag(from, to, 3, lift = false); p.touch { advanceEventTime(300); up() }; p.rest(); near("passo 4", p.center(1), to, .5f)
  }

  @Test fun `mentre un dito tira la goccia sotto il dito fermo non si muove`() {
    p.show(Step.Split); val a = p.center(1); val b = p.center(3); val to = b + Offset(-14f, 26f)
    p.touch { down(0, a); down(1, b) }; p.frame(); for (i in 1..8) p.move(b + (to - b) * (i / 8f), 1); p.frames(3)
    for (i in 1..22) { p.move(a + Offset(3.6f * i, -4f * i), 0); near("passo $i", p.center(3), to, .5f) }
    p.up(0); p.frames(20); near("dopo", p.center(3), to, .5f); p.up(1); p.rest()
  }

  @Test fun `un tocco la fa cedere e basta`() {
    p.show(Step.Split); val before = p.guide.pieces
    p.touch { down(p.center(1)) }; p.frames(12); assertTrue("cede", p.guide.pieces[1].frame.width > before[1].frame.width * 1.04f); p.up(); p.rest()
    p.guide.pieces.zip(before).forEach { (x, y) -> near("non si sposta", x.frame.center, y.frame.center, .1f); assertEquals(y.frame.width, x.frame.width, .1f) }
    assertFalse(p.journey.current.isDone); assertTrue(p.tatto.played.isEmpty())
  }

  @Test fun `arrivare e tornare non contano come gesto riuscito, e la goccia staccata si ritrova`() {
    p.show(Step.Shade); p.ui { p.journey.next() }; p.rest()
    assertEquals(Step.Split, p.journey.step); assertFalse(p.journey.current.isDone); assertEquals(0, broken)
    val from = p.center(1); p.drag(from, from + Offset(100f, -80f), 24); p.rest(); val left = p.center(1); assertTrue(p.journey.current.isDone)
    // Avanti, e a meta' ci si ripensa: la goccia torna dove era stata lasciata.
    p.ui { p.journey.next() }; val salti = Salti(p); repeat(18) { p.frame(); salti.look("avanti $it") }
    p.ui { p.journey.commitBack() }; repeat(60) { p.frame(); salti.look("indietro $it") }; p.rest()
    near("dove l'avevo lasciata", p.center(1), left, .5f); assertEquals(1, broken); assertTrue("${salti.worst}, ${salti.where}", salti.worst < 24f)
    p.ui { p.journey.next() }; p.rest(); p.ui { p.journey.commitBack() }; p.rest()
    assertFalse("una visita nuova ricomincia", p.journey.current.isDone); assertEquals(1, p.field().islands())
  }

  @Test fun `col dito ancora giu' si va avanti, e la goccia non torna in mano da sola`() {
    p.show(Step.Split); val from = p.center(1)
    p.drag(from, from + Offset(80f, -60f), 16, lift = false); p.ui { p.journey.next() }; p.frames(12); p.ui { p.journey.commitBack() }; p.frames(3)
    val salti = Salti(p); for (i in 1..6) { p.move(from + Offset(-60f - i, 200f)); salti.look("$i") }
    p.up(); assertTrue("${salti.worst}, ${salti.where}", salti.worst < 45f); p.rest()
  }

  @Test fun `girando la finestra la goccia staccata resta dalla sua parte`() {
    p.show(Step.Split); val from = p.center(1); p.drag(from, from + Offset(90f, -110f), 24); p.rest()
    p.size = DpSize(360.dp, 560.dp); p.frames(2); p.rest()
    val f = p.guide.pieces[1].frame; assertTrue("$f", f.center.x > 220f && f.right <= 360f && f.top >= 0f); assertTrue(p.journey.current.isDone)
  }

  /** Chi copia un gesto si ferma prima: l'invito deve mostrarne un tratto che riesce anche fatto per tre quarti. Dice anche quanti dp servono. */
  @Test fun `chi copia l'invito stacca la goccia anche fermandosi a tre quarti, in ogni finestra`() {
    p.show(Step.Shade); val wrong = ArrayList<String>()
    for (window in Prova.Windows) for (text in listOf(1f, 2f)) {
      if (p.journey.step != Step.Shade) p.go(Step.Shade)
      p.window(window, text); p.go(Step.Split)
      val finger = checkNotNull(p.journey.current.scene.invite(p.journey.current)).path.let { path -> List(41) { path(it / 40f) } }
      val whole = (finger.last() - finger.first()).getDistance(); var torn = -1f
      p.touch { down(finger.first()) }; p.frame()
      for (at in finger) { p.move(at); if (torn < 0f && p.journey.current.isDone) torn = (at - finger.first()).getDistance() }
      p.up(); p.rest()
      val line = "$window, testo $text: mostra ${(whole / p.stage.unit).toInt()} dp, si stacca a ${(torn / p.stage.unit).toInt()}"
      println("INVITO $line"); if (torn < 0f || torn > .75f * whole) wrong += line
    }
    assertEquals("", wrong.joinToString("\n"))
  }

  @Test fun `staccata la goccia l'invito non torna, e da fermo nessuno chiede fotogrammi`() {
    p.show(Step.Split)
    // Due inviti: due secondi l'uno. Se qui non li conta, il conto di sotto non dice niente.
    val before = p.asked(550); assertTrue("l'invito ha chiesto $before fotogrammi", before in 200..320)
    val from = p.center(1); p.drag(from, from + Offset(80f, -110f), 24); p.rest(); assertTrue(p.journey.current.isDone)
    assertEquals("fotogrammi chiesti da fermo, dopo il gesto", 0, p.asked(550))
  }

  @Test fun `senza dito la goccia si stacca lo stesso`() {
    p.show(Step.Split); p.click("Stacca una goccia"); p.rest()
    assertTrue(p.journey.current.isDone); assertEquals(1, broken); assertEquals(2, p.field().islands())
    p.click("Stacca una goccia"); p.rest(); assertEquals(2, broken); assertEquals(3, p.field().islands())
  }

  @Test fun `in ogni finestra le gocce si staccano senza dito, e non vanno su una scritta`() = everywhere("Stacca una goccia")
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun `in ogni finestra le gocce si staccano senza dito, in inglese`() = everywhere("Pull a drop away")

  private fun everywhere(action: String) {
    p.show(Step.Shade); val wrong = ArrayList<String>()
    for (window in Prova.Windows) for (text in listOf(1f, 2f)) {
      if (p.journey.step != Step.Shade) p.go(Step.Shade)
      p.window(window, text); p.go(Step.Split)
      for (n in 1..3) {
        val islands = p.field().islands(); if (islands != n) wrong += "$window, testo $text: $islands sagome invece di $n"
        p.touching().let { if (it.isNotEmpty()) wrong += "$window, testo $text, staccate ${n - 1}: $it" }
        if (n < 3) { p.click(action); p.rest() }
      }
    }
    assertEquals("", wrong.joinToString("\n"))
  }

  @Test fun `lasciata su una scritta o su un tasto la goccia si scosta, anche cambiando finestra`() {
    p.show(Step.Split)
    fun leave(at: Offset) { p.drag(p.center(1), at, 24, lift = false); p.touch { advanceEventTime(300); up() }; p.rest() }
    leave(Offset(312f, 84f)); assertEquals("sul numero", "", p.touching()); assertTrue("resta li' vicino: ${p.center(1)}", p.center(1).x > 290f && p.center(1).y < 170f)
    leave(Offset(56f, 80f)); assertEquals("su Indietro", "", p.touching()); assertTrue("resta li' vicino: ${p.center(1)}", p.center(1).x < 70f && p.center(1).y < 170f)
    // Dove non c'e' niente resta dov'e', anche fra i due tasti.
    leave(Offset(180f, 92f)); near("in mezzo", p.center(1), Offset(180f, 92f), .5f)
    leave(Offset(300f, 180f)); p.window(DpSize(360.dp, 390.dp), 1f); assertEquals("schermo diviso", "", p.touching())
  }

  @Test fun `col movimento ridotto le gocce si staccano, ma nessun'altra si muove`() {
    p.show(Step.Split, EngineSettings(reducedMotion = true)); val rest = p.guide.pieces; val from = p.center(1)
    p.drag(from, from + Offset(100f, -80f), 24) { for (i in listOf(0, 2, 3, 4)) assertEquals(rest[i], p.guide.pieces[i]) }
    p.rest(); assertEquals(1, broken); assertTrue(p.journey.current.isDone)
  }

  // --- passo 5

  private val trace get() = p.journey.input.trace
  private fun level(x: Float, y: Float): Int = trace?.let { val a = IntArray(1); it.readPixels(a, x.toInt(), y.toInt(), 1, 1); a[0] and 0xFF } ?: 0

  @Test fun `si comincia ovunque, il vetro arriva sotto il dito e ci resta`() {
    p.show(Step.Draw); val a = Offset(300f, 200f); val salti = Salti(p, without = -1)
    p.touch { down(a) }; p.frame(); salti.look("giu'"); assertEquals("scava subito", 255, level(300f, 200f))
    repeat(24) { p.frame(); salti.look("arriva $it") }
    near("sotto il dito", p.center(), a, .5f); assertTrue("il vetro salta: ${salti.worst}, ${salti.where}", salti.worst < 70f)
    for (i in 1..20) { p.move(a + Offset(-9f * i, 6f * i)); near("incollata, $i", p.center(), a + Offset(-9f * i, 6f * i), .5f) }
    assertEquals("cinque pezzi", 1 + DrawScene.Tail, p.guide.pieces.size); assertEquals("una sagoma sola", 1, p.field().islands())
    p.frames(40); p.still("col dito fermo sullo schermo")
    p.up(); p.rest(); assertEquals(1, p.guide.pieces.size); near("sulla punta", p.center(), a + Offset(-180f, 120f), .5f)
    assertEquals(255, level(210f, 260f)); assertTrue(p.journey.current.isDone); p.still("a disegno finito")
  }

  @Test fun `riesce dopo centosettanta dp, anche in piu' tratti`() {
    p.show(Step.Draw)
    p.drag(Offset(100f, 300f), Offset(200f, 300f), 12); assertFalse(p.journey.current.isDone)
    p.drag(Offset(100f, 400f), Offset(220f, 400f), 12); assertTrue(p.journey.current.isDone)
    assertTrue("si sente scavare: ${p.tatto.played}", p.tatto.count(FluidHapticEvent.FrequentTick) in 6..12)
  }

  @Test fun `un tocco lascia un segno, e il gesto Indietro dal bordo no`() {
    p.show(Step.Draw); val rest = p.center()
    p.touch { down(Offset(4f, 300f)) }; p.frame(); p.move(Offset(9f, 300f)); p.touch { cancel() }; p.frames(3)
    assertNull("niente solco dal bordo", trace); near("il vetro non si e' mosso", p.center(), rest, .1f)
    p.touch { down(Offset(200f, 300f)) }; p.frame(); p.up(); p.rest(); assertEquals(255, level(200f, 300f)); near("il vetro e' li'", p.center(), Offset(200f, 300f), .5f)
    // Dal bordo si disegna lo stesso, appena si capisce che non e' Indietro.
    p.drag(Offset(6f, 420f), Offset(160f, 420f), 14); p.rest(); assertEquals(255, level(100f, 420f))
  }

  @Test fun `il settimo tratto richiude il primo, a poco a poco, e gli altri restano`() {
    p.show(Step.Draw)
    for (n in 0..5) { val y = 120f + 70f * n; p.drag(Offset(80f, y), Offset(280f, y), 8); p.frames(4) }
    for (n in 0..5) assertEquals("tratto $n", 255, level(180f, 120f + 70f * n))
    p.touch { down(Offset(60f, 580f)) }; p.frame(); val seen = ArrayList<Int>(); val stop = System.nanoTime() + 20_000_000_000L
    var i = 0; while (level(180f, 120f) > 0) { check(System.nanoTime() < stop) { "non si richiude: $seen" }; if (i < 40) i++; p.move(Offset(60f + 5f * i, 580f)); Thread.sleep(3); seen += level(180f, 120f) }
    assertTrue("a poco a poco: $seen", seen.zipWithNext().all { (a, b) -> b <= a && a - b < 40 } && seen.count { it in 1..254 } > 15)
    for (n in 1..5) assertEquals("tratto $n", 255, level(180f, 120f + 70f * n))
    p.up(); p.rest(); assertEquals("e quello che si stava facendo", 255, level(120f, 580f)); p.still("dopo la sabbia richiusa")
    assertEquals(Groove.Most, 6)
  }

  @Test fun `si va avanti mentre si disegna, e tornando il disegno c'e' ancora`() {
    p.show(Step.Draw); p.drag(Offset(80f, 300f), Offset(280f, 380f), 14, lift = false)
    p.ui { p.journey.next() }; p.frames(12); assertNotNull(trace); val salti = Salti(p)
    p.ui { p.journey.commitBack() }; repeat(50) { p.frame(); salti.look("$it") }; p.rest()
    assertEquals(255, level(180f, 340f)); near("la punta dov'era", p.center(), Offset(280f, 380f), 1f); assertTrue("${salti.worst}, ${salti.where}", salti.worst < 24f)
    p.up(); p.ui { p.journey.next() }; p.rest(); assertNull("nel passo 6 il solco non c'e' piu'", trace)
  }

  @Test fun `la linea senza dito si disegna da sola, e un dito la interrompe`() {
    p.show(Step.Draw); p.click("Disegna una linea"); p.frames(30); assertTrue(p.guide.pieces.size > 2); p.frames(90); p.rest()
    assertTrue(p.journey.current.isDone); val end = DrawScene.sample(p.stage, 1f, 0); near("in fondo", p.center(), end, 2f); assertEquals(255, level(end.x, end.y))
    p.click("Disegna una linea"); p.frames(20); p.drag(Offset(100f, 150f), Offset(200f, 150f), 10); p.rest(); near("comanda il dito", p.center(), Offset(200f, 150f), 1f)
  }

  @Test fun `finito su una scritta il disegno resta, e il vetro si scosta`() {
    p.show(Step.Draw)
    p.drag(Offset(180f, 300f), Offset(316f, 84f), 24); p.rest(); assertEquals("sul numero", "", p.touching()); assertEquals(255, level(316f, 84f)); assertTrue("${p.center()}", p.center().x > 290f && p.center().y < 180f)
    p.drag(Offset(100f, 400f), Offset(110f, 720f), 24); p.rest(); assertEquals("sulla frase", "", p.touching()); assertEquals("fin dove si puo'", 255, level(110f, 638f)); near("appena sopra", p.center(), Offset(110f, 600f), 8f)
    p.window(DpSize(360.dp, 390.dp), 1f); assertEquals("schermo diviso", "", p.touching())
  }

  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun `col testo grande e una frase di tre righe il solco si ferma sopra`() {
    p.show(Step.Draw); p.window(DpSize(360.dp, 780.dp), 2f)
    assertEquals(3, p.stage.words!!.phrases.getValue(Step.Draw).lines); val phrase = p.stage.taken(Step.Draw).map { it.frame }.first { it.left < 30f && it.top > 300f }
    p.drag(Offset(100f, 250f), Offset(120f, 700f), 24); p.rest(); assertEquals("", p.touching())
    assertEquals("scava fino a li'", 255, level(118f, phrase.top - 18f)); assertEquals("sotto la frase no", 0, level(118f, phrase.top + 14f))
  }

  @Test fun `la finestra cambia e il disegno la segue`() {
    p.show(Step.Draw); p.drag(Offset(80f, 300f), Offset(280f, 300f), 14); p.rest()
    p.size = DpSize(360.dp, 560.dp); p.frames(2); p.rest()
    val t = trace!!; assertEquals(560, t.height); val row = IntArray(560); t.readPixels(row, 180, 0, 1, 560); assertTrue(row.any { it and 0xFF == 255 })
    val f = p.guide.pieces.single().frame; assertTrue("$f", f.top >= 0f && f.bottom <= 560f)
  }

  @Test fun `col movimento ridotto si disegna senza coda`() {
    p.show(Step.Draw, EngineSettings(reducedMotion = true))
    p.drag(Offset(80f, 300f), Offset(280f, 300f), 14) { assertEquals(1, p.guide.pieces.size) }; p.rest()
    near("sotto il dito", p.center(), Offset(280f, 300f), .5f); assertTrue(p.journey.current.isDone)
    p.click("Disegna una linea"); p.rest(); assertTrue(level(200f, 390f) >= 0)
  }

  // --- passo 1

  @Test fun `la goccia aspetta di essere vista, poi rotola una volta lungo la parola`() {
    p.show(Step.Drop); val start = DropScene.startOf(p.stage); val rest = DropScene.restOf(p.stage)
    // Sul banco la finestra si disegna solo quando le si chiede una fotografia: e' come la schermata d'avvio.
    if ((p.center() - start).getDistance() > .5f) println("la finestra di prova si e' gia' disegnata da sola")
    p.shot().recycle(); val xs = ArrayList<Float>(); val salti = Salti(p); var n = 0
    do { p.frame(); xs += p.center().x; salti.look("$n") } while ((!p.guide.isResting || n < 5) && n++ < 400)
    assertTrue("va solo avanti", xs.zipWithNext().all { (a, b) -> b >= a - .6f }); near("si ferma sulle due s", p.center(), rest, .1f)
    val there = xs.indexOfFirst { abs(it - rest.x) < 2f } * 16; assertTrue("arriva in $there ms", there in 900..1900); assertTrue("${salti.worst}", salti.worst < 8f)
    p.still("a corsa finita")
  }

  @Test fun `tocca, e il colore nuovo parte da li' nello stesso evento`() {
    p.show(Step.Drop); p.shot().recycle(); p.frames(40)
    val at = p.center() + Offset(20f, -15f)
    p.touch { down(at) }; p.frames(3); assertEquals(Step.Drop, p.journey.step); p.touch { up() }
    assertEquals("nello stesso evento, senza aspettare un fotogramma", Step.Sun, p.journey.step); near("dal dito", p.journey.passage!!.origin, at, .1f)
    p.frame(); assertTrue(p.journey.passage!!.front!!.progress > 0f); assertEquals(listOf(FluidHapticEvent.Success), p.tatto.played)
    val salti = Salti(p); repeat(60) { p.frame(); salti.look("$it") }; assertTrue("${salti.worst}, ${salti.where}", salti.worst < 26f); p.rest()
  }

  @Test fun `trascinata segue il dito e non manda avanti, e la sabbia fa solo un'onda`() {
    p.show(Step.Drop); p.shot().recycle(); p.rest()
    val from = p.center(); val salti = Salti(p)
    p.drag(from, from + Offset(-150f, -110f), 30) { salti.look("$it") }; p.rest()
    assertEquals(Step.Drop, p.journey.step); near("dove l'ho lasciata", p.center(), from + Offset(-150f, -110f), 14f); assertTrue("${salti.worst}", salti.worst < 9f)
    assertTrue(p.tatto.played.isEmpty()); assertTrue(p.journey.input.ripples.isEmpty())
    p.touch { down(Offset(300f, 650f)); up() }; p.frame(); assertEquals(1, p.journey.input.ripples.size); assertEquals(Step.Drop, p.journey.step); p.rest()
    // Ripresa mentre rotola: si ferma dov'e'.
    p.ui { p.journey.next() }; p.rest(); p.ui { p.journey.commitBack() }; p.rest(); near("tornando arriva e basta", p.center(), DropScene.restOf(p.stage), .1f)
  }

  @Test fun `il dito dell'invito la fa tremare, e poi torna com'era`() {
    p.show(Step.Drop); p.shot().recycle(); p.rest(); val rest = p.guide.pieces.single().frame; val gesture = p.journey.current.scene.invite(p.journey.current)!!
    near("il dito va sulla goccia", gesture.path(.5f), rest.center, .1f)
    p.ui { gesture.onTouch!!() }; var wide = 0f; var low = Float.MAX_VALUE; repeat(30) { p.frame(); p.guide.pieces.single().frame.let { wide = maxOf(wide, it.width); low = minOf(low, it.height) } }
    assertTrue("larga $wide, alta $low, da ferma ${rest.width}", wide > rest.width + 3f && low < rest.height - 3f)
    assertTrue("trema, non diventa una pillola: larga $wide, alta $low, da ferma ${rest.width}", wide < rest.width * 1.12f && low > rest.height * .88f)
    p.rest(); assertEquals(rest.width, p.guide.pieces.single().frame.width, .1f); assertEquals(Step.Drop, p.journey.step); assertTrue(p.tatto.played.isEmpty())
  }

  @Test fun `toccata prima che il passo 2 sia pronto cede e aspetta li', senza diventare una pillola`() {
    val ready = CompletableDeferred<Unit>(); p.show(Step.Drop, ready = ready); p.shot().recycle(); p.frames(120); val rest = p.guide.pieces.single().frame
    p.touch { down(rest.center); up() }; var wide = 0f; var low = Float.MAX_VALUE
    repeat(60) { p.frame(); p.guide.pieces.single().frame.let { wide = maxOf(wide, it.width); low = minOf(low, it.height) } }
    assertEquals(Step.Drop, p.journey.step); near("aspetta li'", p.center(), rest.center, 1f)
    assertTrue("cede: larga $wide, alta $low, da ferma ${rest.width}", wide in rest.width * 1.05f..rest.width * 1.35f && low > rest.height * .65f)
    ready.complete(Unit); p.rest(); assertEquals(Step.Sun, p.journey.step)
  }

  @Test fun `la riga sotto il nome non tocca ne' la goccia ne' la frase, e manca solo dove non ci sta`() {
    p.show(Step.Sun); val wrong = ArrayList<String>()
    fun shown() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(Apart), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0f }?.boundsInRoot
    for (window in Prova.Windows) for (text in listOf(1f, 2f)) {
      if (p.journey.step != Step.Sun) p.go(Step.Sun)
      p.window(window, text); p.go(Step.Drop); val where = "${window.width.value.toInt()}x${window.height.value.toInt()}, testo $text"
      val line = shown(); if (line == null) { wrong += "$where: non c'e'"; continue }
      val box = FluidForm.Slab(line, FluidCornerRadii.all(0f), 0f)
      for (other in p.stage.taken(Step.Drop) + p.guide.pieces) if (Stage.distance(box, other) < 0f) wrong += "$where: $line e ${other.frame}"
      if (line.right > p.stage.size.width) wrong += "$where: $line esce"
    }
    assertEquals("", wrong.joinToString("\n"))
    // Cosi' stretta la riga ne prende tre, e nemmeno a ridosso della goccia ci sta: meglio senza che sulla frase.
    p.window(DpSize(240.dp, 390.dp), 2f); assertNull(shown())
  }

  @Test fun `trascinata, se la finestra cambia torna sul nome`() {
    p.show(Step.Drop); p.shot().recycle(); p.rest(); val from = p.center(); p.drag(from, from + Offset(-120f, 180f), 24); p.rest()
    p.window(DpSize(360.dp, 390.dp), 1f); near("schermo diviso", p.center(), DropScene.restOf(p.stage), .1f); assertEquals(Step.Drop, p.journey.step)
  }

  @Test fun `presa al volo mentre rotola si ferma sotto il dito`() {
    p.show(Step.Drop); p.shot().recycle(); p.frames(25); val at = p.center(); assertFalse(p.guide.isResting)
    p.touch { down(at) }; p.frames(6); near("ferma", p.center(), at, .1f)
    p.touch { cancel() }; p.rest(); near("annullato il tocco finisce la corsa", p.center(), DropScene.restOf(p.stage), .1f); assertEquals(Step.Drop, p.journey.step)
  }

  @Test fun `col movimento ridotto la goccia e' gia' al suo posto`() {
    p.show(Step.Drop, EngineSettings(reducedMotion = true)); near("subito", p.center(), DropScene.restOf(p.stage), .01f)
  }

  @Test fun `il gesto Indietro col dito che disegna non lascia il vetro in mano`() {
    p.show(Step.Draw); p.drag(Offset(100f, 300f), Offset(240f, 300f), 10); p.rest(); val left = p.center()
    val back = compose.activity.onBackPressedDispatcher
    p.ui { back.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; p.frame()
    p.ui { back.dispatchOnBackProgressed(BackEventCompat(80f, 400f, .7f, BackEventCompat.EDGE_LEFT)) }; p.frame(); p.ui { back.dispatchOnBackCancelled() }; p.rest()
    near("ci si ripensa", p.center(), left, 1f); assertEquals(255, level(170f, 300f))
  }
}
