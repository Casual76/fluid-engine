package dev.antigravity.fluidengine.aiui.aria

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F9.15 · La Perla sul JVM: forme, passaggi e pause, senza Android. La simulazione è Kotlin puro, e il campo
 * ([AriaPearlSim.distance]) è lo stesso dello shader: quello che qui passa è quello che il telefono disegna.
 *
 * Cosa fissa:
 * - ogni stato ha la sua sagoma, diversa dalle altre, dentro il suo quadrato, in tutte e tre le taglie;
 * - da piccola ci sono meno pezzi;
 * - fra due stati qualunque, e anche cambiando a metà di un passaggio, non c'è mai un taglio: nessun pezzo visibile
 *   salta, la sagoma cambia poco per fotogramma e non sparisce mai;
 * - a riposo da piccola, in «finito» e in «errore» la Perla si ferma e dice per quanto; mentre lavora no.
 */
class AriaPearlSimTest {

  private val states = FluidAriaState.entries
  private val sizes = AriaPearlSize.entries

  private fun sim(state: FluidAriaState, size: AriaPearlSize, still: Boolean = false): AriaPearlSim =
    AriaPearlSim(state, size).also {
      it.breathing = size == AriaPearlSize.Large
      it.still = still
      it.snap()
    }

  private fun AriaPearlSim.run(seconds: Float, voice: Float = 0.5f, fps: Int = 120, each: (AriaPearlSim) -> Unit = {}) {
    val n = (seconds * fps).toInt()
    repeat(n) {
      step(1f / fps, voice)
      each(this)
    }
  }

  /** La sagoma su una griglia: la copertura di ogni cella, da 0 a 1, come la calcola lo shader a 24 pixel per unità. */
  private fun AriaPearlSim.silhouette(cells: Int = Grid): FloatArray {
    val out = FloatArray(cells * cells)
    val unit = cells / 2.4f
    for (j in 0 until cells) {
      for (i in 0 until cells) {
        val x = (i + 0.5f) / cells * 2.4f - 1.2f
        val y = (j + 0.5f) / cells * 2.4f - 1.2f
        out[j * cells + i] = (0.5f - distance(x, y) * unit).coerceIn(0f, 1f)
      }
    }
    return out
  }

  private fun area(s: FloatArray): Float = s.sum() / s.size

  private fun difference(a: FloatArray, b: FloatArray): Float {
    var sum = 0f
    for (i in a.indices) sum += abs(a[i] - b[i])
    return sum / a.size
  }

  @Test
  fun `ogni stato vuole i suoi pezzi e da piccola ne vuole meno`() {
    fun pieces(state: FluidAriaState, size: AriaPearlSize) = sim(state, size, still = true).wantedPieces()
    for (size in sizes) {
      assertEquals("riposo $size", 2, pieces(FluidAriaState.Idle, size))
      assertEquals("errore $size", 2, pieces(FluidAriaState.Error, size))
      assertEquals("risponde $size", 4, pieces(FluidAriaState.Answering, size))
    }
    // Finito: le due gocce, più il cerchio che ogni tanto parte dalla piccola (fermo è senza spessore: non si vede).
    // Da piccola il cerchio non c'è: la piccola batte.
    assertEquals(3, pieces(FluidAriaState.Done, AriaPearlSize.Large))
    assertEquals(3, pieces(FluidAriaState.Done, AriaPearlSize.Medium))
    assertEquals(2, pieces(FluidAriaState.Done, AriaPearlSize.Small))
    // Ascolta: cinque colonne, tre da piccola. Pensa: tre lune, due da piccola. Strumenti: la spola c'è solo da media in su.
    assertEquals(5, pieces(FluidAriaState.Listening, AriaPearlSize.Large))
    assertEquals(5, pieces(FluidAriaState.Listening, AriaPearlSize.Medium))
    assertEquals(3, pieces(FluidAriaState.Listening, AriaPearlSize.Small))
    assertEquals(4, pieces(FluidAriaState.Thinking, AriaPearlSize.Large))
    assertEquals(3, pieces(FluidAriaState.Thinking, AriaPearlSize.Small))
    assertEquals(5, pieces(FluidAriaState.UsingTools, AriaPearlSize.Large))
    assertEquals(4, pieces(FluidAriaState.UsingTools, AriaPearlSize.Small))
    for (state in states) {
      assertTrue("$state: mai più di otto pezzi", pieces(state, AriaPearlSize.Large) <= AriaPieces)
      assertTrue("$state: da piccola non più pezzi che da grande", pieces(state, AriaPearlSize.Small) <= pieces(state, AriaPearlSize.Large))
    }
  }

  @Test
  fun `la posa ferma di ogni stato sta nel suo quadrato`() {
    val box = FloatArray(4)
    for (state in states) for (size in sizes) {
      val s = sim(state, size, still = true)
      assertTrue("$state $size: nessun pezzo", s.bounds(box))
      // Il riquadro è già allargato del ponte di fusione (0,08): la sagoma vera sta dentro il quadrato.
      assertTrue("$state $size: esce dal quadrato ${box.toList()}", box[0] >= -1.09f && box[1] >= -1.09f && box[2] <= 1.09f && box[3] <= 1.09f)
      assertTrue("$state $size: la sagoma è vuota", area(s.silhouette()) > 0.02f)
    }
  }

  @Test
  fun `anche in movimento ogni stato resta nel suo quadrato`() {
    val box = FloatArray(4)
    for (state in states) for (size in sizes) {
      val s = sim(state, size)
      var worst = 0f
      s.run(seconds = 8f, voice = 1f) {
        if (it.bounds(box)) worst = max(worst, max(max(-box[0], -box[1]), max(box[2], box[3])))
      }
      // Le molle possono sporgere di poco oltre il bersaglio; ombra e alone hanno comunque mezzo lato d'aria. In
      // «finito» il cerchio che parte dalla piccola si allarga fino a 0,52 unità mentre si assottiglia fino a sparire:
      // esce dal quadrato come un alone, dentro quel mezzo lato.
      val limit = if (state == FluidAriaState.Done && size != AriaPearlSize.Small) 1.24f else 1.16f
      assertTrue("$state $size: arriva a $worst unità dal centro", worst <= limit)
    }
  }

  @Test
  fun `le sagome degli stati sono diverse fra loro`() {
    // Finito ed errore sono gesti che finiscono col logo: dal riposo si distinguono per la piccola (accesa in finito,
    // scesa in errore) e per il colore, non per una sagoma tutta diversa. Quella differenza la guarda la prova dopo.
    val gestures = setOf(FluidAriaState.Idle, FluidAriaState.Done, FluidAriaState.Error)
    for (size in sizes) {
      val shapes = states.associateWith { sim(it, size, still = true).silhouette() }
      for (a in states) for (b in states) {
        if (a.ordinal >= b.ordinal) continue
        val d = difference(shapes.getValue(a), shapes.getValue(b))
        if (a in gestures && b in gestures) continue
        assertTrue("$size: $a e $b si somigliano troppo (differenza $d)", d > 0.06f)
      }
    }
  }

  @Test
  fun `finito ed errore si distinguono dal riposo anche da piccola`() {
    for (size in sizes) {
      val idle = sim(FluidAriaState.Idle, size, still = true)
      val done = sim(FluidAriaState.Done, size, still = true)
      val failed = sim(FluidAriaState.Error, size, still = true)
      val small = 1 * AriaChannels
      // Finito: la piccola è accesa (a riposo è spenta), e da piccola è anche più grossa.
      assertEquals(0f, idle.p[small + AriaLight], 0f)
      assertTrue("$size: in finito la piccola deve essere accesa", done.p[small + AriaLight] > 0.9f)
      if (size == AriaPearlSize.Small) {
        assertEquals("da piccola la goccia accesa è del tutto accesa", 1f, done.p[small + AriaLight], 0f)
        assertTrue("da piccola la goccia accesa è più grossa che a riposo", done.p[small + AriaRadius] > idle.p[small + AriaRadius] + 0.03f)
      }
      // Errore: rossa, con la piccola scesa sotto la metà e la grande schiacciata.
      assertEquals(1f, failed.error, 0f)
      assertEquals(0f, idle.error, 0f)
      assertTrue("$size: a riposo la piccola sta in alto", idle.p[small + AriaY] < -0.4f)
      assertTrue("$size: in errore la piccola è scesa (${failed.p[small + AriaY]})", failed.p[small + AriaY] > 0.5f)
      assertTrue("$size: in errore la grande è a testa bassa", failed.p[AriaHalfH] < failed.p[AriaHalfW])
    }
  }

  private fun AriaPearlSim.outside(from: Int = 2, until: Int = AriaPieces): Int =
    (from until until).count { min(p[it * AriaChannels + AriaHalfW], p[it * AriaChannels + AriaHalfH]) > 0.035f }

  @Test
  fun `in finito le gocce tornano a casa una alla volta e la piccola esce accesa`() {
    val s = sim(FluidAriaState.Answering, AriaPearlSize.Large)
    // Dopo due secondi e mezzo le righe scritte sono tre: tre pezzi fuori dalla grande.
    s.run(2.6f)
    val outside = s.outside()
    assertTrue("mentre risponde ci sono righe fuori dalla grande", outside >= 2)
    s.set(FluidAriaState.Done)
    // Appena cambia lo stato le righe aspettano dov'erano; poi rientrano, e alla fine restano solo le due gocce.
    s.run(0.08f)
    assertEquals("all'inizio nessuna è ancora rientrata", outside, s.outside())
    var litBig = 0f
    s.run(1.0f) { litBig = max(litBig, it.p[AriaLight]) }
    assertTrue("a ogni arrivo la grande fa un lampo ($litBig)", litBig > 0.12f)
    s.run(1.4f)
    assertEquals("tornate tutte a casa", 0, s.outside(until = 5))
    assertTrue("la piccola è uscita in alto a destra", s.p[AriaChannels + AriaX] > 0.45f && s.p[AriaChannels + AriaY] < -0.45f)
    assertTrue("ed è accesa", s.p[AriaChannels + AriaLight] > 0.6f)
    assertEquals("la grande è tornata intera", 0.6f, s.p[AriaHalfW], 0.04f)
  }

  @Test
  fun `in finito ogni tanto parte un cerchio dalla piccola, e da piccola un battito`() {
    val medium = sim(FluidAriaState.Thinking, AriaPearlSize.Medium)
    medium.run(1f)
    medium.set(FluidAriaState.Done)
    var thick = 0f
    var wide = 0f
    medium.run(6f) {
      val b = 5 * AriaChannels
      // Lo spessore del cerchio: il raggio meno il foro. Fermo è sotto zero (non si vede); nella finestra è un filo.
      thick = max(thick, it.p[b + AriaRadius] - it.p[b + AriaHole])
      wide = max(wide, it.p[b + AriaRadius])
    }
    assertTrue("il cerchio non è mai comparso (spessore $thick)", thick > 0.02f)
    assertTrue("il cerchio non si è allargato ($wide)", wide > 0.4f)
    val parked = sim(FluidAriaState.Done, AriaPearlSize.Medium, still = true)
    assertTrue("fermo, il cerchio non ha spessore", parked.p[5 * AriaChannels + AriaRadius] < parked.p[5 * AriaChannels + AriaHole])
    // E quindi non disegna niente: la sagoma della posa ferma è quella delle due gocce da sole.
    val alone = sim(FluidAriaState.Done, AriaPearlSize.Small, still = true)
    assertTrue("il cerchio fermo non deve cambiare la sagoma", parked.distance(0.6f, -0.6f) < 0f && parked.distance(0.6f, -0.15f) > 0.05f)
    assertTrue(alone.wantedPieces() == 2)

    val small = sim(FluidAriaState.Thinking, AriaPearlSize.Small)
    small.run(1f)
    small.set(FluidAriaState.Done)
    var flash = 0f
    var beat = 0f
    var asleep = 0
    var frames = 0
    small.run(9f) {
      flash = max(flash, it.p[AriaLight])
      beat = max(beat, it.p[AriaChannels + AriaRadius])
      frames++
      if (it.settled()) asleep++
    }
    assertTrue("da piccola all'uscita della piccola tutta la Perla fa un lampo ($flash)", flash > 0.4f)
    assertTrue("da piccola la goccia accesa batte ($beat)", beat > 0.3f)
    assertTrue("e fra un battito e l'altro è ferma ($asleep fotogrammi su $frames)", asleep > frames * 4 / 10)
  }

  @Test
  fun `in errore fa di no, e poi un piccolo no ogni tanto`() {
    for (size in sizes) {
      val s = sim(FluidAriaState.UsingTools, size)
      s.run(1f)
      s.set(FluidAriaState.Error)
      var swing = 0f
      var stretched = 0f
      s.run(0.6f) {
        swing = max(swing, abs(it.shake))
        stretched = max(stretched, it.wave2)
      }
      assertTrue("$size: lo scossone non c'è ($swing)", swing > 0.08f)
      assertTrue("$size: mentre si scuote si allunga di lato ($stretched)", stretched > 0.03f)
      s.run(1.7f)
      assertEquals("$size: finito lo scossone è ferma", 0f, s.shake, 0.002f)
      // Il piccolo no torna ogni 3,2 secondi: in sette secondi ce ne sono almeno due, e fra l'uno e l'altro è ferma.
      var nods = 0
      var inside = false
      var asleep = 0
      var frames = 0
      s.run(7f) {
        val moving = abs(it.shake) > 0.01f
        if (moving && !inside) nods++
        inside = moving
        frames++
        if (it.settled()) asleep++
      }
      assertTrue("$size: i piccoli no sono $nods", nods >= 2)
      assertTrue("$size: fra un no e l'altro deve fermarsi ($asleep su $frames)", asleep > frames / 2)
    }
  }

  @Test
  fun `fra due stati qualunque non c'e mai un taglio`() {
    val problems = ArrayList<String>()
    for (size in sizes) for (from in states) for (to in states) {
      if (from == to) continue
      val s = sim(from, size)
      s.run(1.3f)
      s.set(to)
      problems += watch(s, "$size $from → $to", seconds = 1.6f)
    }
    assertTrue(problems.joinToString("\n"), problems.isEmpty())
  }

  @Test
  fun `cambiare stato a meta di un passaggio non fa un taglio`() {
    val problems = ArrayList<String>()
    for (size in sizes) for (from in states) for (via in states) for (to in states) {
      if (from == via || via == to) continue
      val s = sim(from, size)
      s.run(0.9f)
      s.set(via)
      // A un quinto di secondo il passaggio è nel pieno: i pezzi sono a metà strada e le molle sono morbide.
      problems += watch(s, "$size $from → $via…", seconds = 0.2f)
      s.set(to)
      problems += watch(s, "$size $from → $via → $to", seconds = 1.2f)
    }
    assertTrue(problems.take(12).joinToString("\n"), problems.isEmpty())
  }

  @Test
  fun `cambiare taglia non fa un taglio`() {
    val problems = ArrayList<String>()
    for (state in states) for (from in sizes) for (to in sizes) {
      if (from == to) continue
      val s = sim(state, from)
      s.run(1.2f)
      s.size = to
      s.breathing = to == AriaPearlSize.Large
      problems += watch(s, "$state $from → $to", seconds = 1.2f)
    }
    assertTrue(problems.joinToString("\n"), problems.isEmpty())
  }

  /**
   * Guarda [seconds] di simulazione a 120 fotogrammi al secondo e dice dove c'è un taglio: un pezzo visibile che salta,
   * la sagoma che cambia troppo in un fotogramma, o che sparisce.
   */
  private fun watch(s: AriaPearlSim, what: String, seconds: Float): List<String> {
    val problems = ArrayList<String>()
    var before = s.p.copyOf()
    var shape = s.silhouette(SmallGrid)
    var frame = 0
    s.run(seconds, voice = 0.6f) {
      frame++
      val now = it.p
      for (i in 0 until AriaPieces) {
        val b = i * AriaChannels
        val wasVisible = min(before[b + AriaHalfW], before[b + AriaHalfH]) >= VisiblePiece
        val isVisible = min(now[b + AriaHalfW], now[b + AriaHalfH]) >= VisiblePiece
        if (!wasVisible || !isVisible) continue
        val jump = max(abs(now[b + AriaX] - before[b + AriaX]), abs(now[b + AriaY] - before[b + AriaY]))
        val grow = max(abs(now[b + AriaHalfW] - before[b + AriaHalfW]), abs(now[b + AriaHalfH] - before[b + AriaHalfH]))
        if (jump > MaxJump) problems += "$what: al fotogramma $frame il pezzo $i salta di $jump unità"
        if (grow > MaxJump) problems += "$what: al fotogramma $frame il pezzo $i cambia taglia di $grow unità"
      }
      // Una goccia non è mai squadrata: ogni pezzo è un cerchio o una capsula, anche a metà di un passaggio.
      for (i in 0 until AriaPieces) {
        val b = i * AriaChannels
        val round = min(now[b + AriaHalfW], now[b + AriaHalfH])
        if (abs(now[b + AriaRadius] - round) > 1.0e-4f) problems += "$what: al fotogramma $frame il pezzo $i ha gli angoli (raggio ${now[b + AriaRadius]}, mezzo lato corto $round)"
      }
      val next = it.silhouette(SmallGrid)
      val change = difference(shape, next)
      if (change > MaxShapeChange) problems += "$what: al fotogramma $frame la sagoma cambia del ${(change * 100).toInt()}% del quadrato"
      if (area(next) < 0.01f) problems += "$what: al fotogramma $frame la sagoma sparisce"
      shape = next
      before = now.copyOf()
    }
    return problems.take(3)
  }

  @Test
  fun `a riposo da piccola dorme fra un gesto e l'altro`() {
    for (size in listOf(AriaPearlSize.Small, AriaPearlSize.Medium)) {
      val s = sim(FluidAriaState.Idle, size)
      var awake = 0
      var total = 0
      var slept = 0f
      // Come il ciclo del componente: se è ferma dorme fino al prossimo gesto, se no fa un passo.
      while (s.time < 60f) {
        if (s.settled()) {
          val nap = s.quietSeconds()
          assertTrue("$size: il sonno deve avere una durata finita a riposo ($nap)", nap.isFinite() && nap >= 0f)
          s.sleep(max(nap, 0.02f))
          slept += max(nap, 0.02f)
        } else {
          s.step(1f / 120f, 0f)
          awake++
        }
        total++
        assertTrue("$size: il ciclo non avanza", total < 200_000)
      }
      val awakeSeconds = awake / 120f
      // Un gesto ogni sei secondi e mezzo: la finestra dura un secondo e mezzo, più l'assestamento delle molle.
      assertTrue("$size: sveglia per $awakeSeconds s su 60 (dormiti $slept)", awakeSeconds < 60f * 0.45f)
      assertTrue("$size: non ha mai dormito", slept > 20f)
    }
  }

  @Test
  fun `a riposo da grande respira e non dorme`() {
    val s = sim(FluidAriaState.Idle, AriaPearlSize.Large)
    s.run(3f)
    assertFalse(s.settled())
    assertEquals(0f, s.quietSeconds(), 0f)
    assertTrue("a riposo da grande il respiro è calmo", s.calm())
    val r0 = s.p[AriaHalfW]
    var moved = 0f
    s.run(3f) { moved = max(moved, abs(it.p[AriaHalfW] - r0)) }
    assertTrue("la grande non respira ($moved)", moved > 0.005f)
  }

  @Test
  fun `finito ed errore dormono fra un segnale e l'altro e dopo tre si fermano`() {
    for (state in listOf(FluidAriaState.Done, FluidAriaState.Error)) for (size in listOf(AriaPearlSize.Small, AriaPearlSize.Medium)) {
      val s = sim(FluidAriaState.Thinking, size)
      s.run(1f)
      s.set(state)
      assertFalse("$state $size: appena arrivato non è fermo", s.settled())
      // Come il ciclo del componente: se è ferma dorme fino al prossimo segnale, se no fa un passo. Dopo il terzo
      // segnale il sonno non ha più una fine: la Perla resta ferma finché lo stato non cambia.
      var awake = 0
      var slept = 0f
      var naps = 0
      var guard = 0
      var rested = false
      while (s.sinceChange < 40f) {
        if (s.settled()) {
          val nap = s.quietSeconds()
          if (nap.isInfinite()) {
            rested = true
            break
          }
          assertTrue("$state $size: il sonno non può essere negativo ($nap)", nap >= 0f)
          s.sleep(max(nap, 0.02f))
          slept += max(nap, 0.02f)
          naps++
        } else {
          s.step(1f / 120f, 0f)
          awake++
        }
        assertTrue("$state $size: il ciclo non avanza", ++guard < 100_000)
      }
      assertTrue("$state $size: dopo i tre segnali deve fermarsi del tutto", rested)
      assertTrue("$state $size: si è fermata a ${s.sinceChange} s, prima dei tre segnali", s.sinceChange > 2f * AriaPearlSim.DoneSignalEvery)
      assertTrue("$state $size: si è fermata tardi (${s.sinceChange} s)", s.sinceChange < 14f)
      assertTrue("$state $size: fra un segnale e l'altro deve dormire ($naps sonni, $slept s)", naps >= 2 && slept > 2.5f)
      // Ferma: la posa non cambia più, e resta quella che dice lo stato (la piccola accesa; rossa e a testa bassa).
      val pose = s.p.copyOf()
      s.run(3f)
      for (j in pose.indices) assertEquals("$state $size: canale $j", pose[j], s.p[j], 0.004f)
      if (state == FluidAriaState.Done) assertTrue(s.p[AriaChannels + AriaLight] > 0.9f) else assertEquals(1f, s.error, 0.01f)
    }
    // Da grande, in finito, respira come a riposo: non dorme, ma fra un cerchio e l'altro le bastano trenta fotogrammi.
    val large = sim(FluidAriaState.Thinking, AriaPearlSize.Large)
    large.run(1f)
    large.set(FluidAriaState.Done)
    var calm = 0
    large.run(8f) { if (it.calm()) calm++ }
    assertTrue("da grande, in finito, il respiro è calmo fra un cerchio e l'altro ($calm fotogrammi)", calm > 200)
  }

  @Test
  fun `mentre lavora non si ferma`() {
    for (state in listOf(FluidAriaState.Listening, FluidAriaState.Thinking, FluidAriaState.UsingTools, FluidAriaState.Answering)) {
      val s = sim(state, AriaPearlSize.Small)
      var settled = 0
      s.run(6f) { if (it.settled()) settled++ }
      assertEquals("$state: si è fermata mentre lavorava", 0, settled)
      assertEquals(0f, s.quietSeconds(), 0f)
    }
  }

  @Test
  fun `la posa ferma non si muove da sola`() {
    for (state in states) for (size in sizes) {
      val s = sim(state, size, still = true)
      assertTrue("$state $size: la posa ferma non risulta ferma", s.settled())
      assertTrue(s.quietSeconds().isInfinite())
      val pose = s.p.copyOf()
      s.run(2f, voice = 1f)
      for (j in pose.indices) assertEquals("$state $size: canale $j", pose[j], s.p[j], 1.0e-4f)
    }
  }

  @Test
  fun `da ferma a viva i pezzi non saltano`() {
    for (state in states) for (size in sizes) {
      val s = sim(state, size, still = true)
      s.still = false
      // Il livello della voce è quello della posa ferma: così anche le colonne ripartono da dove sono.
      val problems = watch(s, "$state $size: da ferma a viva", seconds = 0.6f)
      assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
  }

  @Test
  fun `in ascolto le colonne salgono con la voce e nel silenzio si fondono`() {
    for (size in sizes) {
      val quiet = sim(FluidAriaState.Listening, size)
      quiet.run(2f, voice = 0f)
      val loud = sim(FluidAriaState.Listening, size)
      // La voce piena, per due secondi: ogni colonna vibra, ma la media è alta.
      var tall = 0f
      loud.run(2f, voice = 1f) { tall = max(tall, it.p[AriaHalfH]) }
      assertTrue("$size: la colonna al centro non sale (${quiet.p[AriaHalfH]} → $tall)", tall > quiet.p[AriaHalfH] + 0.25f)
      // Nel silenzio le colonne sono una pastiglia sola: fra due colonne vicine si è dentro la sagoma. Da piccola le tre
      // colonne si sfiorano (il bordo è a 0,0025 unità: a 24 dp meno di un decimo di pixel, cioè coperto).
      val pitch = if (size == AriaPearlSize.Small) 0.36f + (0.53f - 0.36f) * 0.12f else 0.225f + (0.335f - 0.225f) * 0.12f
      val bridge = quiet.distance(pitch / 2f, 0f)
      assertTrue("$size: nel silenzio fra due colonne c'è un vuoto ($bridge)", bridge < if (size == AriaPearlSize.Small) 0.01f else 0f)
      // A voce piena sono staccate: a metà fra due colonne, in alto, si è fuori.
      val open = if (size == AriaPearlSize.Small) 0.53f else 0.335f
      assertTrue("$size: a voce piena le colonne non si staccano", loud.distance(open / 2f, 0.3f) > 0f)
    }
  }

  @Test
  fun `l'errore vira al rosso e il resto resta dei colori di Aria`() {
    val s = sim(FluidAriaState.Thinking, AriaPearlSize.Large)
    s.run(1f)
    assertEquals(0f, s.error, 0.001f)
    s.set(FluidAriaState.Error)
    s.run(2.2f)
    assertTrue("il rosso non arriva (${s.error})", s.error > 0.97f)
    assertEquals("finito lo scossone il bordo torna liscio", 0f, s.wave2, 0.01f)
    val tones = FloatArray(9)
    AriaPearlPalette.mix(s.error, tones)
    assertTrue("il primo tono non è rosso", tones[0] > tones[2] + 0.4f)
    s.set(FluidAriaState.Idle)
    s.run(1.5f)
    AriaPearlPalette.mix(s.error, tones)
    assertTrue("tornando a riposo il blu non torna", tones[2] > tones[0] + 0.6f)
  }

  @Test
  fun `i numeri per gli shader seguono la taglia`() {
    val u = AriaPearlUniforms()
    val small = sim(FluidAriaState.Thinking, AriaPearlSize.Small, still = true)
    val of = floatArrayOf(0.06f, 0f, 0.62f, 0.5f) // «Di luce»
    u.fill(small, AriaPearlOptics().set(24f), 3f, 0.08f, of[0], of[1], of[2], of[3], dense = false)
    assertTrue(u.visible)
    assertEquals("da piccola niente alone", 0f, u.glow, 0f)
    assertEquals("da piccola niente frangia", 0f, u.dispersion, 0f)
    assertTrue("da piccola la tinta copre di più", u.tint >= 0.74f)
    assertTrue("da piccola quello che la goccia posa fuori è quasi spento", u.cast < 0.25f)
    val large = sim(FluidAriaState.Thinking, AriaPearlSize.Large, still = true)
    u.fill(large, AriaPearlOptics().set(160f), 3f, 0.08f, of[0], of[1], of[2], of[3], dense = false)
    assertTrue("da grande c'è l'alone", u.glow > 0.15f)
    assertEquals("da grande la luce che passa è quella scelta", 0.62f, u.cast, 0.001f)
    assertEquals("e l'ombra scura è appena un filo al bordo", 0.06f, u.contact, 0.001f)
    assertEquals(0f, u.veil, 0f)
    assertTrue("da grande c'è la frangia", u.dispersion > 0f)
    assertEquals(0.52f, u.tint, 0.001f)
    // Il filo: tre quarti di pixel per unità di densità, mai sotto la misura a densità 1.
    assertEquals(1.7f * 2.25f, u.filoWidth, 0.01f)
    // Ombra e alone si regolano senza toccare lo shader, e a zero spariscono.
    u.fill(large, AriaPearlOptics().set(160f), 3f, 0.92f, 0f, 0f, 0f, 0f, dense = false)
    assertEquals(0f, u.contact, 0f)
    assertEquals(0f, u.cast, 0f)
    assertEquals(0f, u.glow, 0f)
    assertEquals(AriaPearlUniforms.EdgeReach, u.reach, 0f)
    // «Riduci trasparenza» e il contrasto alto: la tinta copre quasi tutto.
    u.fill(large, AriaPearlOptics().set(160f), 3f, 0.92f, of[0], of[1], of[2], of[3], dense = true)
    assertTrue(u.tint >= AriaPearlUniforms.DenseTint)
    // I pezzi arrivano allo shader com'erano nella simulazione.
    for (i in 0 until AriaPieces) {
      assertEquals(large.p[i * AriaChannels + AriaX], u.pieces[i * 4], 0f)
      assertEquals(large.p[i * AriaChannels + AriaHalfH], u.pieces[i * 4 + 3], 0f)
      assertEquals(large.p[i * AriaChannels + AriaBlend], u.shapes[i * 4 + 1], 0f)
    }
  }

  @Test
  fun `il lato della goccia sfuma in tre decimi di secondo e non salta`() {
    val sim = AriaPearlSim(FluidAriaState.Thinking, AriaPearlSize.Large)
    sim.backdrop = 0.08f
    sim.snap()
    assertEquals(0.08f, sim.lum, 0f)
    assertFalse(sim.turning)
    sim.backdrop = 0.92f
    assertTrue("appena il lato gira la goccia deve chiedere fotogrammi", sim.turning)
    assertEquals("al primo istante il lato è ancora quello di prima", 0.08f, sim.lum, 0f)
    var previous = sim.lum
    var biggest = 0f
    var frames = 0
    while (sim.turning && frames < 200) {
      sim.step(1f / 120f)
      assertTrue("il lato non torna mai indietro (fotogramma $frames: $previous → ${sim.lum})", sim.lum >= previous)
      biggest = max(biggest, sim.lum - previous)
      previous = sim.lum
      frames++
    }
    assertTrue("a 120 Hz tre decimi di secondo sono 36 fotogrammi: $frames", frames in 36..37)
    assertEquals(0.92f, sim.lum, 1.0e-4f)
    assertTrue("il passo più grande è $biggest: una sfumatura, non uno scatto", biggest < 0.05f)
    // A 30 fotogrammi al secondo il passaggio dura lo stesso tempo.
    sim.backdrop = 0.08f
    var seconds = 0f
    while (sim.turning) {
      sim.step(1f / 30f)
      seconds += 1f / 30f
    }
    assertEquals(0.08f, sim.lum, 1.0e-4f)
    assertTrue("a 30 fotogrammi al secondo dura $seconds s", seconds in 0.29f..0.35f)
  }

  @Test
  fun `se il lato cambia di nuovo a meta riparte da dov'e, senza scatti`() {
    val sim = AriaPearlSim(FluidAriaState.Idle, AriaPearlSize.Medium)
    sim.backdrop = 0.08f
    sim.snap()
    sim.backdrop = 0.92f
    repeat(18) { sim.step(1f / 120f) }
    val half = sim.lum
    assertTrue("a metà strada: $half", half in 0.3f..0.7f)
    sim.backdrop = 0.08f
    assertEquals("cambiare idea non sposta il lato in quell'istante", half, sim.lum, 0f)
    var previous = sim.lum
    while (sim.turning) {
      sim.step(1f / 120f)
      assertTrue(abs(sim.lum - previous) < 0.05f)
      previous = sim.lum
    }
    assertEquals(0.08f, sim.lum, 1.0e-4f)
  }

  @Test
  fun `una goccia posata che cambia lato non e ferma finche non ha finito, e poi lo e`() {
    val sim = AriaPearlSim(FluidAriaState.Idle, AriaPearlSize.Small)
    sim.breathing = false
    sim.backdrop = 0.08f
    sim.snap()
    assertTrue("a riposo, da piccola, posata", sim.settled())
    sim.backdrop = 0.92f
    assertFalse("mentre il lato sfuma servono fotogrammi", sim.settled())
    assertFalse("e tutti: il respiro lento non basta", sim.calm())
    val before = sim.p.copyOf()
    repeat(40) { sim.step(1f / 120f) }
    assertTrue("finito il passaggio torna ferma", sim.settled())
    for (j in before.indices) assertEquals("canale $j: sfumare il lato non muove i pezzi", before[j], sim.p[j], 2.0e-3f)
    // La posa ferma («Riduci movimento», una Perla non animata) non sfuma: arriva.
    sim.backdrop = 0.08f
    sim.snap()
    assertEquals(0.08f, sim.lum, 0f)
    assertFalse(sim.turning)
  }

  private companion object {
    const val Grid = 48
    const val SmallGrid = 28

    /** Sotto questo mezzo lato un pezzo è ancora (o già) dentro un altro: lì può saltare al suo posto senza che si veda. */
    const val VisiblePiece = 0.06f

    /** Quanto può spostarsi un pezzo visibile in un fotogramma a 120 Hz, in unità (un quadrato è largo due). */
    const val MaxJump = 0.12f

    /** Quanta parte del quadrato può cambiare in un fotogramma a 120 Hz. */
    const val MaxShapeChange = 0.07f
  }
}
