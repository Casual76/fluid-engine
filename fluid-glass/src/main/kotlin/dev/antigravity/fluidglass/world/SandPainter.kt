package dev.antigravity.fluidglass.world

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.asAndroidBitmap
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.WorldInput
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * La sabbia con gli shader.
 *
 * Un nodo di disegno porta tutte e due le passate: il suo contenuto e' l'altezza, disegnata piccola nell'angolo; il suo effetto e' la
 * luce, che la legge a piena risoluzione. Android calcola il contenuto in un'immagine, poi l'effetto. Se niente cambia riusa il risultato.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class SandPainter(private val store: SandStore) {
  private val programs = ConcurrentHashMap<SandProgramKey, SandProgram>()
  /** Programmi pronti ma mai disegnati: il primo disegno li compila per la scheda grafica, e si fa in un angolo coperto. */
  private val cold = ConcurrentLinkedQueue<SandProgramKey>()

  /** I nodi di una passata intera. L'app ne usa una; il banco ne usa molte per caricare la scheda grafica. */
  private inner class Nodes {
    val whole = SandNode("sabbia")
    val still = SandNode("sabbia ferma")
    val stillImage = RenderNode("sabbia ferma, immagine").apply { setUseCompositingLayer(true, null) }
    val patch = SandNode("sabbia attorno al vetro")
    val places = List(3) { SandNode("luogo $it") }
    var stillKey: Any? = null
    var lastHour = Float.NaN; var lastScroll = Float.NaN
  }
  private val passes = ArrayList<Nodes>()
  private val warm = SandNode("sabbia, prova")

  /**
   * Quante volte si disegna tutto, una sopra l'altra. Nell'app e' sempre uno. Il banco lo alza per far lavorare la scheda senza pause: solo
   * cosi' il tempo fra un fotogramma e l'altro dice il lavoro vero, senza le attese che Android conta dentro `GPU_DURATION`.
   */
  var load = 1

  private val stones = FloatArray(32); private val stoneShapes = FloatArray(32); private val stonePairs = FloatArray(28); private var stoneReach = 0f; private var stoneSight = 0f; private val stoneAt = IntArray(8); private val stoneBox = FloatArray(4); private var stoneCount = 0
  private val ripples = FloatArray(24)
  private val clip = Path()
  private val veilPaint = Paint()

  /**
   * Che cosa si e' ricalcolato dall'ultima domanda. Ogni conto e' una passata d'altezza piu' una di luce. Un nodo che non si ricalcola non costa: Android
   * ne riusa l'immagine. Sei interi, scritti disegnando.
   */
  private val tally = IntArray(6)
  private var tallyArea = 0L; private var tallyScale = 0f
  fun takeTally(): String? {
    val t = tally; if (t[0] == 0) return null
    val line = "fotogrammi=${t[0]} intera=${t[1]} toppa=${t[2]} areaToppa=${if (t[2] == 0) 0 else tallyArea / t[2]} ferma=${t[3]} luoghi=${t[4]} luoghiPersi=${t[5]} scala=$tallyScale"
    t.fill(0); tallyArea = 0L
    return line
  }

  // --- preparazione, su un altro filo

  fun prepare(step: Step, layout: SandLayout, options: SandOptions) {
    store.noise(); store.grain(layout.pxPerDp * options.scale)
    when (step) {
      Step.Drop -> store.title(layout)
      Step.Sun -> for (d in 0..9) store.digit(d)
      Step.Place, Step.Collect, Step.Engine -> for (p in SandPlace.entries) store.relief(p, layout.landscape)
      else -> Unit
    }
    val before = Step.entries.getOrNull(step.ordinal - 1)
    val keys = buildList {
      add(key(step, step, false, options))
      if (before != null) add(key(before, step, true, options))
      if (step == Step.Place || step == Step.Collect || step == Step.Engine) add(placeKey(options))
    }
    keys.forEach { k -> if (!programs.containsKey(k)) { programs.computeIfAbsent(k) { SandProgram(it) }; cold.add(k) } }
  }

  private fun key(from: Step, to: Step, front: Boolean, o: SandOptions): SandProgramKey {
    val steps = if (front) setOf(from, to) else setOf(to)
    if (o.singleProgram) return SandProgramKey(SandKind.entries.toSet() - SandKind.Place, true, true, true, o.noiseLevels, o.shadowSteps)
    return SandProgramKey(
      steps.mapTo(LinkedHashSet()) { SandPalette.kindOf(it) }, front && from != to, Step.Draw in steps,
      // Le onde nascono in mezzo a un gesto: il programma le sa gia' fare, cosi' non si compila niente al primo urto.
      steps.any { it == Step.Drop || it == Step.Throw || it == Step.Collect }, o.noiseLevels, o.shadowSteps,
    )
  }

  private fun placeKey(o: SandOptions) = SandProgramKey(setOf(SandKind.Place), false, false, false, o.noiseLevels, o.shadowSteps)
  private fun program(k: SandProgramKey): SandProgram = programs[k] ?: programs.computeIfAbsent(k) { SandProgram(it) }

  // --- disegno

  fun draw(canvas: Canvas, layout: SandLayout, o: SandOptions, from: Step, to: Step, front: Front?, input: WorldInput) {
    warmOne(canvas, layout, o)
    tally[0]++; tallyScale = o.scale
    while (passes.size < load) passes.add(Nodes())
    while (passes.size > load) passes.removeAt(passes.lastIndex)
    for (i in 0 until load) draw(canvas, passes[i], layout, o, from, to, front, input)
  }

  private fun draw(canvas: Canvas, n: Nodes, layout: SandLayout, o: SandOptions, from: Step, to: Step, front: Front?, input: WorldInput) {
    val w = layout.widthPx; val h = layout.heightPx
    val views = input.place?.views.orEmpty()
    val covered = views.any { covers(it, w, h) }
    if (!covered && o.flat) {
      val c = SandPalette.look(to, input.hour).color(0)
      canvas.drawColor(android.graphics.Color.rgb(c[0].pow(1f / 2.2f), c[1].pow(1f / 2.2f), c[2].pow(1f / 2.2f)))
    } else if (!covered) {
      readStones(layout, from, to, front, input, o.stones)
      val p = program(key(from, to, front != null, o))
      val area = if (!(o.patchOnly || o.frozen) || front != null || input.trace != null || input.ripples.isNotEmpty() || !steady(n, to, input)) null else if (o.frozen) IntArray(4) else patchArea(layout, to)
      n.lastHour = input.hour; n.lastScroll = input.scroll
      if (area == null) {
        bind(p, layout, from, to, front, input, true)
        n.whole.record(p, 0, 0, w, h, 0f, 0f, layout, o); tally[1]++
        val gap = hole(views, w, h)
        if (gap == null) n.whole.drawOn(canvas) else strips(gap, w, h) { a, b, c, d -> n.whole.drawOn(canvas, a, b, c, d) }
      } else {
        val k = listOf(layout, to, o, if (to == Step.Collect) input.hour else 0f, if (to == Step.Engine) input.scroll else 0f)
        if (k != n.stillKey || !n.stillImage.hasDisplayList()) {
          n.stillKey = k
          bind(p, layout, from, to, null, input, false)
          n.still.record(p, 0, 0, w, h, 0f, 0f, layout, o); tally[3]++
          n.stillImage.setPosition(0, 0, w, h)
          n.still.drawOn(n.stillImage.beginRecording(w, h)); n.stillImage.endRecording()
        }
        canvas.drawRenderNode(n.stillImage)
        if (area[2] > area[0] && area[3] > area[1]) {
          bind(p, layout, from, to, null, input, true)
          n.patch.record(p, area[0], area[1], area[2] - area[0], area[3] - area[1], area[0] / layout.pxPerDp, area[1] / layout.pxPerDp, layout, o)
          n.patch.drawOn(canvas); tally[2]++; tallyArea += (area[2] - area[0]).toLong() * (area[3] - area[1])
        }
      }
    }
    n.places.forEachIndexed { i, node -> if (i < views.size) drawPlace(canvas, node, layout, o, views[i]) else node.release() }
  }

  /** Vero se attorno al vetro la sabbia non cambia: col sole cambia sempre, col comando solo finche' l'ora si muove, nella fine finche' si scorre. */
  private fun steady(n: Nodes, step: Step, input: WorldInput): Boolean = when (step) {
    Step.Sun -> false
    Step.Collect -> input.hour == n.lastHour
    Step.Engine -> input.scroll == n.lastScroll
    else -> true
  }

  /** Il riquadro dove il vetro cambia la sabbia, allineato alla griglia dell'altezza (anche a tre quarti di risoluzione); nullo se conviene rifare tutto. */
  private fun patchArea(layout: SandLayout, step: Step): IntArray? {
    if (stoneCount == 0) return IntArray(4)
    // Oltre l'ultimo solco ad anello, l'ombra e la luce raccolta non cambia niente. Nel titolo i solchi del vetro e delle lettere si legano.
    val ring = SandPalette.ringOf(step) * layout.ringScale
    val margin = if (step == Step.Drop) ring + 62f else max(ring, 40f) + 14f
    val grid = 24; val d = layout.pxPerDp
    fun low(v: Float) = max(0, floor((v - margin) * d / grid).toInt() * grid)
    fun high(v: Float, top: Int) = min(top, ceil((v + margin) * d / grid).toInt() * grid)
    val a = intArrayOf(
      low(stoneBox[0] - stoneBox[2]), low(stoneBox[1] - stoneBox[3]),
      high(stoneBox[0] + stoneBox[2], layout.widthPx), high(stoneBox[1] + stoneBox[3], layout.heightPx),
    )
    val area = (a[2] - a[0]).coerceAtLeast(0).toFloat() * (a[3] - a[1]).coerceAtLeast(0)
    return if (area > .8f * layout.widthPx * layout.heightPx) null else a
  }

  private fun readStones(layout: SandLayout, from: Step, to: Step, front: Front?, input: WorldInput, most: Int) {
    val d = layout.pxPerDp; val ring = SandPalette.ringOf(to) * layout.ringScale
    var n = 0; var x0 = 1e9f; var y0 = 1e9f; var x1 = -1e9f; var y1 = -1e9f
    stonePairs.fill(0f); stoneReach = 0f
    for ((at, s) in input.stones.withIndex()) {
      if (n == 8 || n >= most) break
      if (s.presence <= .02f || s.size.width > layout.widthPx + 60f * d) continue
      val x = s.center.x / d; val y = s.center.y / d; val a = s.size.width / d / 2f; val b = s.size.height / d / 2f; val i = n * 4
      stones[i] = x; stones[i + 1] = y; stones[i + 2] = a; stones[i + 3] = b
      stoneShapes[i] = s.corner / d; stoneShapes[i + 1] = 0f; stoneShapes[i + 2] = s.presence.coerceIn(0f, 1f); stoneShapes[i + 3] = ring
      // I vetri saltati qui sopra non hanno posto: i raccordi si leggono coi posti della lista e si scrivono coi loro.
      stoneAt[n] = at
      for (j in 0 until n) { val k = (s.bridges.getOrNull(stoneAt[j]) ?: 0f) / d; stonePairs[n * (n - 1) / 2 + j] = k; stoneReach = max(stoneReach, k) }
      x0 = min(x0, x - a); y0 = min(y0, y - b); x1 = max(x1, x + a); y1 = max(y1, y + b); n++
    }
    stoneCount = n
    // Come il margine di [patchArea], piu' quanto un ponte puo' abbassare la distanza: con otto vetri meno di 0,45 raccordi.
    stoneSight = max(ring, 40f) + (if (from == Step.Drop || to == Step.Drop) 62f else 14f) + .45f * stoneReach
    if (n == 0) stoneBox.fill(0f) else { stoneBox[0] = (x0 + x1) / 2; stoneBox[1] = (y0 + y1) / 2; stoneBox[2] = (x1 - x0) / 2; stoneBox[3] = (y1 - y0) / 2 }
  }

  private fun SandShader.look(l: SandLook, side: String) {
    set("uS0$side", l.s0()); set("uS1$side", l.s1()); set("uS2$side", l.s2()); set("uS3$side", l.s3()); set("uS4$side", l.s4())
    for (i in 0..6) set("uCol$i$side", l.color(i))
  }

  private fun bind(p: SandProgram, layout: SandLayout, from: Step, to: Step, front: Front?, input: WorldInput, glass: Boolean) {
    val d = layout.pxPerDp; val new = SandPalette.look(to, input.hour); val old = if (front != null) SandPalette.look(from, input.hour) else new
    val clock = if (from == Step.Sun || to == Step.Sun) ClockFace(input.hour) else null
    ripples.fill(0f)
    input.ripples.takeLast(6).forEachIndexed { i, r -> val k = i * 4; ripples[k] = r.center.x / d; ripples[k + 1] = r.center.y / d; ripples[k + 2] = r.age; ripples[k + 3] = r.strength }
    val shadow = if (to == Step.Engine) mix(1f, .35f, front?.progress?.coerceIn(0f, 1f) ?: 1f) else 1f
    for (s in arrayOf(p.height, p.light)) {
      // Senza fronte si disegna solo la scena nuova, che sta al posto «a».
      s.look(old, "a"); s.look(new, "b")
      if (front != null) {
        val x = front.center.x / d; val y = front.center.y / d; val u = front.progress.coerceIn(0f, 1f)
        val far = hypot(max(x, layout.width - x), max(y, layout.height - y)) + 60f
        val r = far * (1f - (1f - u).pow(2.1f)) + 20f * u
        s.set("uFr", x, y, r, (1.15f - r / far).coerceIn(0f, 1f) * .999f + .001f)
      } else s.set("uFr", 0f, 0f, -1e4f, 0f)
      s.set("uGamma", -16f, 72f)
      s.set("uGiu", if (front != null && from == Step.Engine || front == null && to == Step.Engine) input.scroll / d else 0f, if (to == Step.Engine) input.scroll / d else 0f)
      s.set("uN", if (glass) stoneCount.toFloat() else 0f); s.set("uP", stones); s.set("uQ", stoneShapes); s.set("uK", stonePairs); s.set("uKm", stoneReach); s.set("uVista", stoneSight)
      s.set("uCalma", layout.calmBelow); s.set("uCalmaSu", layout.calmAbove); s.set("uDu", layout.dune)
      s.set("uEl", layout.orbitX, layout.orbitY, layout.orbitA, layout.orbitB)
      s.set("uOnde", ripples)
      if (clock != null) {
        s.set("uTc", clock.blend); s.set("uScala", layout.clockScale); s.set("uC", layout.clockX(input.hour), layout.orbitY)
        val half = (clock.tensWidth + layout.clockGap + clock.unitsWidth) / 2f
        s.set("uDist", half - clock.tensWidth / 2f, half - clock.unitsWidth / 2f)
        s.set("cifraA0", store.digit(clock.tensNow)); s.set("cifraA1", store.digit(clock.tensNext))
        s.set("cifraB0", store.digit(clock.unitsNow)); s.set("cifraB1", store.digit(clock.unitsNext))
      } else { s.set("uScala", 1f); s.set("cifraA0", SandTables.empty); s.set("cifraA1", SandTables.empty); s.set("cifraB0", SandTables.empty); s.set("cifraB1", SandTables.empty) }
      if (from == Step.Drop || to == Step.Drop) {
        val b = layout.titleBox
        s.set("titoloT", store.title(layout)); s.set("uTR", b.left, b.top, b.width, b.height); s.set("uTk", 1f / SandTables.TitleDpPerTexel)
      } else { s.set("titoloT", SandTables.empty); s.set("uTR", 0f, 0f, 2f, 2f) }
      val trace = input.trace?.asAndroidBitmap()
      s.set("traccia", trace ?: SandTables.empty)
      if (trace != null) s.set("uTraR", 0f, 0f, trace.width / layout.width, trace.height / layout.height) else s.set("uTraR", 0f, 0f, 1f, 1f)
      s.set("rumore", store.noise(), repeat = true)
    }
    p.light.set("uBox", if (glass) stoneBox else NoBox)
    val light = input.light
    if (light != null) p.light.set("uPunto", light.x / d, light.y / d) else p.light.set("uPunto", layout.width / 2f, layout.height / 2f)
    p.light.set("uLc", layout.glowX, layout.glowY); p.light.set("uLr", layout.glowRadius); p.light.set("uOmV", shadow); p.light.set("uFumo", .42f)
  }

  // --- i luoghi

  private fun drawPlace(canvas: Canvas, node: SandNode, layout: SandLayout, o: SandOptions, v: PlaceView) {
    val b = v.bounds
    val x0 = max(0, floor(b.left).toInt()); val y0 = max(0, floor(b.top).toInt()); val x1 = min(layout.widthPx, ceil(b.right).toInt()); val y1 = min(layout.heightPx, ceil(b.bottom).toInt())
    if (v.alpha <= .01f || x1 <= x0 || y1 <= y0) return
    val place = SandPlace.of(v.place); val d = layout.pxPerDp; val land = layout.landscape
    // Il luogo copre il riquadro come una foto ritagliata attorno al punto dove cade lo sguardo; aprendosi si centra.
    val bw = b.width / d; val bh = b.height / d; val k = max(bw / layout.width, bh / layout.height)
    val grown = ((bw - layout.width * .72f) / (layout.width * .4f)).coerceIn(0f, 1f); val eye = mix(if (land) .45f else .42f, .5f, grown)
    val seenX = bw / k / layout.width; val seenY = bh / k / layout.height
    val z = k * v.zoom.coerceAtLeast(.1f)
    val fromX = ((1f - seenX) / 2f + seenX * (1f - 1f / v.zoom) / 2f) * layout.width
    val fromY = ((eye - seenY / 2f).coerceIn(0f, max(0f, 1f - seenY)) + seenY * (1f - 1f / v.zoom) / 2f) * layout.height
    val dpPerPx = 1f / (d * z)
    val originX = fromX + (x0 - b.left) * dpPerPx; val originY = fromY + (y0 - b.top) * dpPerPx
    val content = listOf(place, v.hour, layout, o, x1 - x0, y1 - y0, originX, originY, dpPerPx)
    if (node.content != content || node.isLost) {
      tally[4]++; if (node.content == content) tally[5]++
      val p = program(placeKey(o)); val look = SandPalette.placeLook(place, v.hour, land); val relief = store.relief(place, land)
      val cover = max(layout.width / SandTables.baseWidth(land), layout.height / SandTables.baseHeight(land))
      for (s in arrayOf(p.height, p.light)) {
        s.look(look, "a"); s.set("uGamma", -16f, 28f + look.relief); s.set("uN", 0f); s.set("uP", stones); s.set("uQ", stoneShapes); s.set("uK", stonePairs); s.set("uKm", 0f); s.set("uVista", 0f)
        s.set("uGiu", 0f, 0f); s.set("uCalma", 1e5f, 1f); s.set("uCalmaSu", -1e5f, 1f)
        s.set("rilievo", relief.bitmap); s.set("uZT", relief.bitmap.width.toFloat(), relief.bitmap.height.toFloat()); s.set("uZk", SandTables.SlopeSpan / cover)
        s.set("uZR", layout.width / 2f - relief.width / 2f * cover, layout.height * SandTables.focusY(land) - (SandTables.baseHeight(land) * SandTables.focusY(land) + (relief.height - SandTables.baseHeight(land)) / 2f) * cover,
          relief.width * cover, relief.height * cover)
        s.set("rumore", store.noise(), repeat = true)
      }
      p.light.set("uBox", NoBox); p.light.set("uPunto", 0f, 0f); p.light.set("uOmV", 0f); p.light.set("uFumo", .34f)
      p.light.set("uLc", layout.width * .4f, layout.height * .35f); p.light.set("uLr", layout.height * 1.3f)
      node.record(p, x0, y0, x1 - x0, y1 - y0, originX, originY, layout, o, dpPerPx)
      node.content = content
    }
    node.place(x0, y0)
    canvas.save()
    val r = min(v.corner, min(b.width, b.height) / 2f)
    clip.rewind(); clip.addRoundRect(b.left, b.top, b.right, b.bottom, r, r, Path.Direction.CW); canvas.clipPath(clip)
    node.alpha(v.alpha.coerceIn(0f, 1f)); node.drawOn(canvas)
    v.veil?.let { veil ->
      val c = SandPalette.veil(place, v.hour)
      band(canvas, c, veil.topAlpha * v.alpha, b.left, b.right, b.top + veil.top * .25f, b.top + veil.top, b.top)
      band(canvas, c, veil.bottomAlpha * v.alpha, b.left, b.right, b.bottom - veil.bottom * .35f, b.bottom - veil.bottom, b.bottom)
    }
    canvas.restore()
  }

  /** Una fascia piena da [edge] a [full], che sfuma fino a [gone]. */
  private fun band(canvas: Canvas, c: FloatArray, alpha: Float, left: Float, right: Float, full: Float, gone: Float, edge: Float) {
    if (alpha <= .005f || full == gone) return
    veilPaint.shader = LinearGradient(0f, full, 0f, gone, IntArray(6) { i -> android.graphics.Color.argb(alpha * (1f - ss(0f, 1f, i / 5f)), c[0], c[1], c[2]) }, null, Shader.TileMode.CLAMP)
    canvas.drawRect(left, min(edge, gone), right, max(edge, gone), veilPaint)
  }

  /** Disegna un programma mai usato in un quadratino che la sabbia coprira' subito: la compilazione cade qui, non in un gesto. */
  private fun warmOne(canvas: Canvas, layout: SandLayout, o: SandOptions) {
    val k = cold.poll() ?: return
    val p = program(k)
    for (s in arrayOf(p.height, p.light)) {
      s.set("rumore", store.noise(), repeat = true)
      for (n in Inputs) s.set(n, SandTables.empty)
      s.set("uGamma", 0f, 1f); s.set("uZT", 2f, 2f); s.set("uZR", 0f, 0f, 1f, 1f)
    }
    warm.record(p, 0, 0, 8, 8, 0f, 0f, layout, o)
    warm.drawOn(canvas)
  }

  /** Vero finche' [warmOne] ha ancora da fare: chi disegna chiede un altro fotogramma, uno per programma. */
  val isCold: Boolean get() = cold.isNotEmpty()

  private inner class SandNode(name: String) {
    private val node = RenderNode(name)
    private val paint = Paint().apply { blendMode = BlendMode.SRC; isDither = false }
    private var x = 0; private var y = 0; private var w = 0; private var h = 0; private var stretch = 1f
    private var roomW = 0; private var roomH = 0
    var content: Any? = null

    /**
     * Registra le due passate per un riquadro di [w] x [h] pixel posato in ([x], [y]). Il pixel zero sta a ([originX], [originY]) dp, e
     * ogni pixel vale [dpPerPx] dp. Gli ingressi di scena del programma sono gia' scritti.
     */
    fun record(p: SandProgram, x: Int, y: Int, w: Int, h: Int, originX: Float, originY: Float, layout: SandLayout, o: SandOptions, dpPerPx: Float = 1f / layout.pxPerDp) {
      this.x = x; this.y = y; this.w = w; this.h = h; content = null; stretch = 1f / o.scale
      val rw = ceil(w * o.scale).toInt(); val rh = ceil(h * o.scale).toInt(); val dp = dpPerPx * stretch; val step = dp * o.heightDivisor
      // Un bordo di 20 dp oltre il riquadro: l'ombra piu' lunga cerca sabbia fino a 17,6.
      val border = ceil(20f / step).toInt()
      val hw = ceil(rw / o.heightDivisor.toFloat()).toInt() + 2 * border; val hh = ceil(rh / o.heightDivisor.toFloat()).toInt() + 2 * border
      for (s in arrayOf(p.height, p.light)) { s.set("uTex", step, step); s.set("uOri", originX - border * step, originY - border * step) }
      p.light.set("uLim", .5f, .5f, hw - .5f, hh - .5f); p.light.set("uPx", dp, dp); p.light.set("uOriPx", originX, originY)
      p.light.set("uSchermo", (x * o.scale).roundToInt().toFloat(), (y * o.scale).roundToInt().toFloat())
      // La grana e' dello schermo, non del luogo: ingrandendo un luogo i granelli restano granelli.
      p.light.set("grana", store.grain(layout.pxPerDp * o.scale), linear = false, repeat = true)
      makeRoom(max(rw, hw), max(rh, hh), ceil(layout.widthPx * o.scale).toInt(), ceil(layout.heightPx * o.scale).toInt())
      node.setPosition(0, 0, roomW, roomH)
      paint.shader = p.height.shader
      val c = node.beginRecording(roomW, roomH)
      c.drawRect(0f, 0f, hw.toFloat(), hh.toFloat(), paint)
      node.endRecording()
      node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(p.light.shader, "altezza"))
    }

    /**
     * Lo spazio del nodo cresce al piu' una volta. Android rifa' l'immagine di un nodo quando il nodo cambia misura: un luogo che si apre la
     * cambierebbe a ogni fotogramma. Chi resta piccolo ha lo spazio che gli serve, chi cresce prende subito quello della finestra.
     *
     * Sempre con [Spare] pixel in piu'. Ingrandita, la luce chiede un pixel oltre il suo riquadro: se l'immagine finisce esattamente li', Android le da'
     * un'altezza vuota e la sabbia resta piatta, senza ombre ne' solchi. Visto sul Tab S9 aprendo un luogo a tre quarti di risoluzione (25/12/2026).
     */
    private fun makeRoom(needW: Int, needH: Int, windowW: Int, windowH: Int) {
      if (needW <= roomW && needH <= roomH) return
      val first = roomW == 0
      roomW = (if (first) needW else max(needW, windowW)) + Spare; roomH = (if (first) needH else max(needH, windowH)) + Spare
    }

    /**
     * Android ha buttato quello che c'era disegnato: lo fa coi nodi che per un fotogramma non si vedono (la scheda della fine, scorsa via). [content] non
     * lo sa, e senza guardare qui si disegnerebbe un nodo vuoto.
     */
    val isLost: Boolean get() = !node.hasDisplayList()

    /** Lascia andare l'immagine: il luogo non c'e' piu'. */
    fun release() { if (roomW == 0) return; roomW = 0; roomH = 0; content = null; node.discardDisplayList() }

    fun place(x: Int, y: Int) { this.x = x; this.y = y }
    fun alpha(a: Float) { node.alpha = a }

    /** Disegna il riquadro, o solo la sua parte fra ([left], [top]) e ([right], [bottom]): l'effetto si calcola soltanto li'. */
    fun drawOn(canvas: Canvas, left: Int = 0, top: Int = 0, right: Int = w, bottom: Int = h) {
      canvas.save(); canvas.translate(x.toFloat(), y.toFloat()); canvas.clipRect(left, top, right, bottom)
      if (stretch != 1f) canvas.scale(stretch, stretch)
      canvas.drawRenderNode(node); canvas.restore()
    }
  }

  private companion object {
    val NoBox = FloatArray(4)
    /** Il margine di un nodo, in pixel: [SandNode.makeRoom]. */
    const val Spare = 8
    val Inputs = arrayOf("titoloT", "cifraA0", "cifraA1", "cifraB0", "cifraB1", "rilievo", "traccia")
  }
}
