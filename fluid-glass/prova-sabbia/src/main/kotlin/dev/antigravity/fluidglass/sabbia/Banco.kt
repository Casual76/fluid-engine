package dev.antigravity.fluidglass.sabbia

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.PlaceVeil
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Ripple
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.Stone
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.world.SandLayout
import dev.antigravity.fluidglass.world.SandOptions
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Lo stato del banco. Tutto quello che si muove dipende da [t], i secondi del caso: stesso [t], stesso disegno. */
@Stable
class Banco {
  var caso by mutableStateOf(Casi.vuoto)
  var opzioni by mutableStateOf(SandOptions())
  var formato by mutableStateOf(Formato.Intero)
  var vetro by mutableStateOf(false)
  var t by mutableFloatStateOf(0f)
}

/** Il punto di partenza del vetro finto piu' una curva fissa: due seni che non si ripetono in cinque secondi. */
private fun curva(t: Float, dx: Float, dy: Float) = Offset(dx * sin(t * 2f * PI.toFloat() / 2.5f), dy * sin(t * 2f * PI.toFloat() / 1.7f + .6f) - dy * sin(.6f))
private fun mix(a: Float, b: Float, u: Float) = a + (b - a) * u
private fun ss(a: Float, b: Float, x: Float) = ((x - a) / (b - a)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** Gli ingressi della sabbia per un caso a un certo istante. */
class Copione(private val banco: Banco, private val world: SandWorld, private val size: IntSize) : WorldInput {
  private val layout: SandLayout = world.layout(size)
  private val d = layout.pxPerDp
  private val largo = layout.landscape
  private val pose = if (largo) Pose.tablet else Pose.telefono
  private val zoomX = layout.width / (if (largo) 1205f else 360f); private val zoomY = layout.height / (if (largo) 753f else 780f)
  private val solco = Solco(layout)

  private fun posa(s: Step): List<Stone> = pose.getValue(s).mapIndexed { i, p ->
    val k = min(zoomX, zoomY); Stone(Offset(p.x * zoomX, p.y * zoomY) * d, Size(p.w * k, p.h * k) * d, p.r * k * d, List(i) { p.b * k * d })
  }

  private val t get() = banco.t
  private val caso get() = banco.caso

  /** Nella fine si scorre, avanti e indietro di 240 dp: vetri e luogo salgono con la pagina. */
  override val scroll: Float get() = if (caso.a == Step.Engine && caso.moto == Moto.Vetro) 120f * d * (1f - cos(t * 2f * PI.toFloat() / 2.5f)) else 0f
  private fun su(s: Stone) = s.copy(center = s.center - Offset(0f, scroll))

  override val hour: Float get() = when {
    caso.moto == Moto.Vuoto -> 12f
    caso.moto == Moto.Ingresso -> mix(7f, 17.4f, ss(.25f, 2.1f, giro()))
    caso.moto == Moto.Luogo || (caso.moto == Moto.Vetro && (caso.a == Step.Sun || caso.a == Step.Collect)) -> (7.5f + t * 24f / 5f) % 24f
    caso.a == Step.Collect || caso.da == Step.Collect -> 17.4f
    else -> 7.5f
  }

  /** L'ingresso e la raccolta durano due secondi e mezzo e ricominciano. */
  private fun giro() = t % 2.5f

  val front: Front? get() = if (caso.moto != Moto.Fronte) null else {
    val p = stones.first(); Front(p.center, ((t % 1f) / .85f).coerceIn(0f, 1f))
  }

  override val stones: List<Stone> get() {
    if (caso.moto == Moto.Nero || caso.moto == Moto.Vuoto || caso.moto == Moto.Luogo) return emptyList()
    if (caso.moto == Moto.Ingresso) return posa(Step.Place).mapIndexed { i, s -> if (i == 0) s.copy(size = Size(aperto().width, aperto().height), center = aperto().center) else s.copy(presence = 1f - ss(0f, .35f, giro())) }
    if (caso.moto == Moto.Raccolta) return raccolto().let { listOf(Stone(it.center, it.size, angolo())) }
    val s = posa(caso.a); val w = size.width.toFloat(); val h = size.height.toFloat()
    return when (caso.a) {
      Step.Sun -> { val a = layout.sunAngle(hour); listOf(s[0].copy(center = Offset(layout.orbitX + cos(a) * layout.orbitA, layout.orbitY + sin(a) * layout.orbitB) * d)) }
      Step.Draw -> s.mapIndexed { i, p -> val (x, y) = Pose.tratto((avanti() - i * .035f).coerceAtLeast(0f), largo, layout.width, layout.height); p.copy(center = Offset(x, y) * d) }
      Step.Shade -> s.map { it.copy(center = it.center + curva(t, w * .10f, h * .22f)) }
      Step.Split -> s.mapIndexed { i, p -> if (i == 1) p.copy(center = p.center + curva(t, w * .14f, h * .10f)) else p }
      Step.Throw -> s.map { it.copy(center = it.center + curva(t, w * -.25f, h * .20f)) }
      Step.Engine -> s.map { su(it) }
      Step.Collect, Step.Place -> s
      else -> s.map { it.copy(center = it.center + curva(t, w * -.28f, h * .12f)) }
    }
  }

  override val light: Offset? get() = if (caso.a == Step.Sun || caso.da == Step.Sun) layout.sunAngle(hour).let { Offset(layout.orbitX + cos(it) * layout.orbitA, layout.orbitY + sin(it) * layout.orbitB) * d } else null

  override val ripples: List<Ripple> get() = if (caso.a != Step.Throw || caso.moto != Moto.Vetro) emptyList() else
    // Un urto ogni mezzo secondo: cinque o sei onde sempre in vista, il caso peggiore del lancio.
    (0..5).mapNotNull { i -> val n = floor(t / .5f).toInt() - i; if (n < 0) null else Ripple(Offset(size.width * ((n * 37) % 100) / 100f, size.height * ((n * 61) % 100) / 100f), t - n * .5f, 1f) }.filter { it.age < 2.6f }

  /** Quanto disegno e' fatto: parte da un decimo e non arriva mai in fondo, cosi' l'immagine cambia a ogni fotogramma. */
  private fun avanti() = .1f + .9f * (t / 5.6f).coerceAtMost(1f)
  override val trace: ImageBitmap? get() = if (caso.a == Step.Draw && caso.moto == Moto.Vetro) solco.fino(avanti()) else null

  private fun aperto(): Rect {
    val s = posa(Step.Place)[0]; val u = 1f - exp(-giro() * 7f) * (1f + giro() * 7f); val w = size.width.toFloat(); val h = size.height.toFloat()
    return Rect(Offset(mix(s.center.x, w / 2, u) - mix(s.size.width, w + 170 * d, u) / 2, mix(s.center.y, h / 2, u) - mix(s.size.height, h + 170 * d, u) / 2), Size(mix(s.size.width, w + 170 * d, u), mix(s.size.height, h + 170 * d, u)))
  }
  private fun tiro() = .5f - .5f * cos(t * 2f * PI.toFloat() / 2.5f)
  private fun raccolto(): Rect {
    val r = 62f * (if (largo) 1.2f else 1f) * d; val u = ss(0f, 1f, tiro()); val w = mix(size.width + 170 * d, 2 * r, u.pow(.62f)); val h = mix(size.height + 170 * d, 2 * r, u.pow(.70f))
    val x = size.width / 2f; val y = mix(size.height / 2f, size.height * .7f, u)
    return Rect(Offset(x - w / 2, y - h / 2), Size(w, h))
  }
  private fun angolo() = mix(120f, 62f * (if (largo) 1.2f else 1f), min(1f, tiro() * 1.2f)) * d

  override val place: PlaceFrame? get() {
    fun tondo(s: Stone) = Rect(s.center - Offset(s.size.width, s.size.height) / 2f, s.size)
    val nomi = listOf("cratere", "duna", "costa"); val ore = listOf(9.6f, 8.2f, 10.4f)
    val velo = PlaceVeil((222 + 85) * d, .88f, (330 + 85) * d, .90f)
    return when (caso.moto) {
      Moto.Ingresso -> PlaceFrame(posa(Step.Place).mapIndexed { i, s ->
        if (i == 0) PlaceView(nomi[0], hour, aperto(), 120f * d, veil = velo) else PlaceView(nomi[i], ore[i], tondo(s), s.corner, alpha = 1f - ss(0f, .35f, giro()))
      })
      Moto.Luogo -> PlaceFrame(listOf(PlaceView("cratere", hour, Rect(-85 * d, -85 * d, size.width + 85 * d, size.height + 85 * d), 120f * d, veil = velo)))
      Moto.Raccolta -> PlaceFrame(listOf(PlaceView("cratere", 17.4f, raccolto(), angolo())))
      Moto.Vetro -> when (caso.a) {
        Step.Place -> PlaceFrame(posa(Step.Place).mapIndexed { i, s -> PlaceView(nomi[i], ore[i], tondo(if (i == 0) s.copy(center = s.center + curva(t, size.width * .04f, size.height * .04f)) else s), s.corner) })
        Step.Collect -> PlaceFrame(listOf(posa(Step.Collect)[0].let { PlaceView("cratere", hour, tondo(it), it.corner) }))
        Step.Engine -> PlaceFrame(listOf(su(posa(Step.Engine)[0]).let { PlaceView("cratere", (12f + t) % 24f, tondo(it), it.corner) }))
        else -> null
      }
      else -> null
    }
  }

  /** Dove va la goccia vera dell'engine: il pezzo che si muove, mai piu' grande di mezzo schermo. */
  fun goccia(): Rect {
    val s = when { caso.moto == Moto.Vuoto || caso.moto == Moto.Luogo -> posa(Step.Drop)[0].let { it.copy(center = it.center + curva(t, size.width * -.28f, size.height * .12f)) }
      caso.a == Step.Split && caso.moto == Moto.Vetro -> stones[1]
      caso.a == Step.Collect || caso.a == Step.Engine -> su(posa(caso.a)[1]).let { it.copy(center = it.center + curva(t, size.width * .03f, size.height * .03f)) }
      else -> stones[0] }
    val w = min(s.size.width, size.width * .5f); val h = min(s.size.height, size.height * .5f)
    return Rect(Offset(s.center.x - w / 2, s.center.y - h / 2), Size(w, h))
  }

  /** Quanto e' grande la goccia nel caso di adesso: non cambia mentre si muove. */
  fun misuraGoccia(): Size = when (caso.a) { Step.Split -> posa(Step.Split)[1].size; Step.Collect, Step.Engine -> posa(caso.a)[1].size; else -> posa(caso.a)[0].size }
}

/** Il solco del dito, che cresce un pezzetto alla volta: si aggiunge solo l'ultimo tratto, un pixel per dp. */
private class Solco(private val layout: SandLayout) {
  private var bitmap: Bitmap? = null
  private var fatto = 0f
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN) }

  fun fino(u: Float): ImageBitmap {
    val b = bitmap ?: Bitmap.createBitmap(layout.width.toInt(), layout.height.toInt(), Bitmap.Config.ARGB_8888).also { bitmap = it; it.eraseColor(Color.BLACK) }
    if (u < fatto) { b.eraseColor(Color.BLACK); fatto = 0f }
    if (u > fatto) {
      val c = Canvas(b); val k = if (layout.landscape) 1.2f else 1f; val passi = max(1, ((u - fatto) / .01f).toInt())
      for ((largo, tono) in listOf(46f to 0x55, 32f to 0xAA, 17f to 0xFF)) {
        paint.strokeWidth = largo * k; paint.color = Color.rgb(tono, tono, tono)
        for (i in 0 until passi) {
          val (x0, y0) = Pose.tratto(mix(fatto, u, i / passi.toFloat()), layout.landscape, layout.width, layout.height); val (x1, y1) = Pose.tratto(mix(fatto, u, (i + 1) / passi.toFloat()), layout.landscape, layout.width, layout.height)
          c.drawLine(x0, y0, x1, y1, paint)
        }
      }
      fatto = u
    }
    return b.asImageBitmap()
  }
}
