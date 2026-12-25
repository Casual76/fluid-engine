package dev.antigravity.fluidglass.world

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.World
import dev.antigravity.fluidglass.contract.WorldInput
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * La sabbia dell'app. Da Android 13 la calcolano gli shader ([SandPainter]); prima, immagini gia' pronte ([SandImages]).
 *
 * Da ferma non chiede fotogrammi: disegna solo quando chi la usa cambia qualcosa che [draw] legge, piu' uno alla fine di [prepare],
 * che serve a far compilare i programmi del passo dopo mentre nessuno guarda.
 *
 * Si usa dal filo principale, salvo [prepare]. [draw] su un passo mai preparato funziona, ma fa i conti li' per li'.
 *
 * @param options la resa; nullo, quella di serie per la finestra ([SandOptions.forWindow]).
 * @param pace decide se questo dispositivo ha bisogno di meno pixel ([SandPace]); nullo, la resa non cambia mai. Non vale quando c'e' [options].
 * @param tune ritocca la resa scelta, per misurare; nullo, niente.
 * @param density pixel per dp della finestra. @param largeText il testo di sistema e' al 200%: il titolo sale, come nella pagina.
 */
class SandWorld(
  private val density: Float,
  private val largeText: Boolean = false,
  private val assets: AssetManager? = null,
  private val pace: SandPace? = null,
  private val tune: ((SandOptions) -> SandOptions)? = null,
  private val options: () -> SandOptions? = { null },
) : World {
  private val store = SandStore()
  private val painter: SandPainter? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SandPainter(store) else null
  private val images = SandImages(assets)
  private var prepared by mutableIntStateOf(0)

  /** La risoluzione scelta da [pace] e gia' in uso. Diversa da quella scelta solo fra la decisione e il passaggio dopo. */
  @Volatile private var adopted: Float? = pace?.scale
  private var inPassage = false

  private fun chosen(layout: SandLayout): SandOptions {
    val o = options() ?: SandOptions.forWindow(layout.widthPx, layout.heightPx).let { o -> adopted?.let { o.copy(scale = minOf(it, o.scale)) } ?: o }
    return tune?.invoke(o) ?: o
  }

  override fun report(): String? {
    val p = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) painter?.takeTally() else null
    return p?.let { "$it ritmo=${pace?.scale ?: "aperto"}" }
  }

  /** Ascolta il ritmo, e adotta la scelta quando un passaggio comincia: il fronte la nasconde. */
  private fun follow(layout: SandLayout, passage: Boolean) {
    val pace = pace ?: return
    if (options() != null) return
    val starts = passage && !inPassage; inPassage = passage
    if (starts && pace.scale != adopted && painter != null && store.hasGrain(layout.pxPerDp * (pace.scale ?: 1f))) adopted = pace.scale
    val now = chosen(layout).scale
    if (pace.frame(System.nanoTime(), now)) {
      // La grana di quella risoluzione si calcola adesso, su un altro filo: al passaggio dopo e' pronta.
      val density = layout.pxPerDp * (pace.scale ?: 1f)
      kotlin.concurrent.thread(name = "grana") { store.grain(density) }
    }
  }

  /** Solo per il banco: quante volte si disegna tutto ([SandPainter.load]). */
  internal fun load(times: Int) { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) painter?.load = times }

  /** Dove stanno pista, cifre, duna e titolo per una finestra di queste misure. */
  fun layout(size: IntSize): SandLayout = store.layout(size.width, size.height, density, largeText)

  override suspend fun prepare(step: Step, size: IntSize) {
    if (size.width <= 0 || size.height <= 0) return
    withContext(Dispatchers.Default) {
      val layout = layout(size)
      if (painter != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) painter.prepare(step, layout, chosen(layout)) else images.prepare(step, layout)
    }
    prepared++
  }

  override fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput) {
    prepared // letta apposta: un prepare finito vale un fotogramma
    val layout = store.layout(size.width.roundToInt(), size.height.roundToInt(), density, largeText)
    val canvas = drawContext.canvas.nativeCanvas
    if (painter != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated) {
      painter.draw(canvas, layout, chosen(layout), from, to, front, input)
      if (painter.isCold) { prepared++; pace?.skip() } else follow(layout, front != null && from != to)
    } else {
      images.draw(canvas, layout, from, to, front, input)
    }
  }
}

/** Le immagini di numeri gia' calcolate. La stessa richiesta fatta due volte, anche da due fili, si calcola una volta. */
internal class SandStore {
  private val bitmaps = ConcurrentHashMap<Any, Bitmap>()
  private val reliefs = ConcurrentHashMap<Any, SandTables.Relief>()
  @Volatile private var last: SandLayout? = null

  fun layout(width: Int, height: Int, density: Float, largeText: Boolean): SandLayout =
    last?.takeIf { it.sameAs(width, height, density, largeText) } ?: SandLayout(width, height, density, largeText).also { last = it }

  fun noise(): Bitmap = bitmaps.getOrCompute("rumore") { SandTables.noise() }
  fun grain(pxPerDp: Float): Bitmap = ((pxPerDp * 64f).roundToInt()).let { k -> bitmaps.getOrCompute("grana" to k) { SandTables.grain(k / 64f) } }
  fun hasGrain(pxPerDp: Float): Boolean = ("grana" to (pxPerDp * 64f).roundToInt()) in bitmaps.keys
  fun digit(d: Int): Bitmap = bitmaps.getOrCompute("cifra" to d) { SandTables.digit(d) }
  fun relief(place: SandPlace, landscape: Boolean): SandTables.Relief = reliefs.getOrCompute(place to landscape) { SandTables.relief(place, landscape) }

  /** Del titolo si tiene solo quello della finestra di adesso: girando il tablet il vecchio si lascia andare. */
  @Volatile private var title: Pair<List<Float>, Bitmap>? = null
  fun title(layout: SandLayout): Bitmap {
    val key = listOf(layout.width, layout.titleBaseline, layout.titleSize)
    title?.takeIf { it.first == key }?.let { return it.second }
    synchronized(this) {
      title?.takeIf { it.first == key }?.let { return it.second }
      return SandTables.title(layout).also { title = key to it }
    }
  }

  private fun <V : Any> ConcurrentHashMap<Any, V>.getOrCompute(key: Any, make: () -> V): V = get(key) ?: computeIfAbsent(key) { make() }
}
