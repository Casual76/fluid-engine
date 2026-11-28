@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.bilanci

import android.graphics.Outline
import android.graphics.Path
import android.graphics.PathIterator
import android.graphics.RenderNode
import androidx.compose.ui.node.LayoutModifierNodeCoordinator
import androidx.compose.ui.node.LayoutNode
import androidx.compose.ui.node.NodeCoordinator
import java.lang.ref.WeakReference
import java.util.IdentityHashMap
import java.util.WeakHashMap

/**
 * F7.37 · I ritagli a percorso che HWUI riceverebbe, contati sull'albero dei RenderNode com'è adesso.
 *
 * Sul telefono (HWUI con Skia, Tab S9) un RenderNode con `clipToOutline` e un contorno a **percorso** diventa un
 * `clipPath` antialias (`RenderNodeDrawable::clipOutline`), e Skia lo fa con una **maschera disegnata dalla CPU** e
 * caricata sulla GPU per ogni disegno sotto quel ritaglio (`ClipStack::apply`, `GetSWMaskFP`, quando il bersaglio non ha
 * MSAA), rifatta a ogni fotogramma in cui sotto si ridisegna qualcosa: sono le `Texture upload` delle tracce di F7.34. Un
 * percorso che è un rettangolo arrotondato (fatto con `addRoundRect`: Compose lo fa per un `Outline.Rounded` con angoli
 * diversi) Skia lo riconosce (`SkCanvas::clipPath` → `isRRect` → `clipRRect`) e lo ritaglia sulla GPU, come il contorno
 * a rettangolo arrotondato vero. Al PC le maschere non ci sono (Robolectric non ha la GPU di Android): qui si conta la
 * loro causa, al livello di HWUI, per tutti i layer, quelli dei modificatori e quelli fatti a mano.
 *
 * Le ombre [ClipOutlineRenderNode] e [ClipOutlineRecordingCanvas] chiamano i metodi `@JvmStatic` di qui. L'albero:
 * ogni registrazione di un nodo azzera i suoi figli, ogni `drawRenderNode` durante la registrazione ne aggiunge uno.
 * Un nodo è nell'albero se lo si raggiunge dal nodo della finestra dei bilanci ([GlassFactoryCounters.harnessNode])
 * attraverso l'ultima registrazione di ognuno (quella che HWUI disegnerebbe).
 */
internal object PathClipProbe {

  /** Che contorno ha ricevuto un nodo. */
  enum class Kind {
    /** Nessuno, o vuoto. */
    None,

    /** Un rettangolo o un rettangolo arrotondato con un raggio solo (`setRoundRect`): la GPU. */
    RoundRect,

    /** Un percorso di soli archi conici e segmenti, cioè un `addRoundRect`: Skia lo riconosce e lo fa sulla GPU. */
    RoundRectPath,

    /** Un percorso con curve (cubiche, quadratiche): una maschera della CPU sul telefono. */
    CurvedPath,

    /** Un percorso di soli segmenti (un poligono). */
    PolygonPath,
  }

  class NodeState {
    var kind: Kind = Kind.None
    var clip: Boolean = false
    var verbs: String = ""
    val children = ArrayList<WeakReference<RenderNode>>()
  }

  private val states = WeakHashMap<RenderNode, NodeState>()
  private val stack = ArrayDeque<RenderNode>()

  private fun state(node: RenderNode): NodeState = states.getOrPut(node) { NodeState() }

  @JvmStatic
  fun begin(node: RenderNode) {
    state(node).children.clear()
    stack.addLast(node)
  }

  @JvmStatic
  fun end(node: RenderNode) {
    if (stack.lastOrNull() === node) stack.removeLast() else stack.remove(node)
  }

  @JvmStatic
  fun child(child: RenderNode) {
    val parent = stack.lastOrNull() ?: return
    state(parent).children += WeakReference(child)
  }

  @JvmStatic
  fun clipToOutline(node: RenderNode, clip: Boolean) {
    state(node).clip = clip
  }

  @JvmStatic
  fun outline(node: RenderNode, outline: Outline?) {
    val s = state(node)
    if (outline == null) {
      s.kind = Kind.None
      return
    }
    val mode = ModeField.getInt(outline)
    s.kind = when (mode) {
      ModeRoundRect -> Kind.RoundRect
      ModePath -> classify(PathField.get(outline) as Path?, s)
      else -> Kind.None
    }
  }

  private fun classify(path: Path?, s: NodeState): Kind {
    if (path == null) return Kind.None
    var cubic = 0
    var quad = 0
    var conic = 0
    var line = 0
    val iterator = path.pathIterator
    val points = FloatArray(8)
    while (iterator.hasNext()) {
      when (iterator.next(points, 0)) {
        PathIterator.VERB_CUBIC -> cubic++
        PathIterator.VERB_QUAD -> quad++
        PathIterator.VERB_CONIC -> conic++
        PathIterator.VERB_LINE -> line++
      }
    }
    s.verbs = "cubiche $cubic, quadratiche $quad, coniche $conic, segmenti $line"
    return when {
      cubic > 0 || quad > 0 -> Kind.CurvedPath
      conic > 0 -> Kind.RoundRectPath
      else -> Kind.PolygonPath
    }
  }

  /** Un ritaglio trovato: il nodo, quanto è grande, che contorno ha e di chi è (dal lato di Compose, se si trova). */
  data class Found(val kind: Kind, val width: Int, val height: Int, val owner: String, val verbs: String) {
    override fun toString(): String = "$owner ${width}×$height px ($verbs)"
  }

  /** Quello che c'è nell'albero adesso. */
  class Census(val nodes: Int, val clipped: Map<Kind, Int>, val pathClips: List<Found>, val rrectPathClips: List<Found>)

  /** Svuota lo stato (fra una prova e l'altra: i RenderNode di prima sono comunque fuori dall'albero). */
  fun reset() {
    states.clear()
    stack.clear()
  }

  /**
   * Butta le tele di registrazione tenute da Android per riusarle (`RecordingCanvas.sPool`, fino a 25): quelle nate in
   * una prova di un'altra classe, nella stessa JVM, hanno l'ombra di serie di Robolectric, e la nostra
   * ([ClipOutlineRecordingCanvas]) non le può prendere (`ClassCastException` al primo `drawRenderNode`, visto nella
   * galleria intera). Le tele nuove nascono con l'ombra di questa prova. Restituisce quante ne ha buttate.
   */
  fun drainRecordingCanvasPool(): Int {
    val field = android.graphics.RecordingCanvas::class.java.getDeclaredField("sPool").apply { isAccessible = true }
    val pool = field.get(null) ?: return 0
    val acquire = pool.javaClass.getMethod("acquire")
    var drained = 0
    while (acquire.invoke(pool) != null) drained++
    return drained
  }

  /**
   * L'albero dal nodo della finestra: quanti nodi, quanti ritagliano e a che contorno, e i ritagli a percorso con le
   * curve (le maschere) e quelli a percorso di rettangolo arrotondato (la GPU), ciascuno col suo padrone in [root]
   * (il modificatore di Compose e la catena del nodo di layout; «a mano» se non sta in un coordinatore).
   */
  fun census(root: LayoutNode?): Census {
    val window = GlassFactoryCounters.harnessNode as? RenderNode ?: error("PathClipProbe: il banco non ha la finestra")
    val owners = owners(root)
    val seen = IdentityHashMap<RenderNode, Boolean>()
    val clipped = LinkedHashMap<Kind, Int>()
    val curved = ArrayList<Found>()
    val rrect = ArrayList<Found>()
    fun visit(node: RenderNode) {
      if (seen.put(node, true) != null) return
      val s = states[node] ?: return
      if (s.clip && s.kind != Kind.None) {
        clipped[s.kind] = (clipped[s.kind] ?: 0) + 1
        val found = Found(s.kind, node.width, node.height, owners[node] ?: "a mano", s.verbs)
        when (s.kind) {
          Kind.CurvedPath, Kind.PolygonPath -> curved += found
          Kind.RoundRectPath -> rrect += found
          else -> Unit
        }
      }
      for (ref in s.children.toList()) ref.get()?.let(::visit)
    }
    visit(window)
    return Census(seen.size, clipped, curved, rrect)
  }

  /** Il RenderNode dentro un layer di Compose (OwnedLayer → GraphicsLayer → GraphicsLayerImpl → RenderNode). */
  private fun renderNodeOf(obj: Any?, depth: Int = 0): RenderNode? {
    if (obj == null || depth > 3) return null
    if (obj is RenderNode) return obj
    var type: Class<*>? = obj.javaClass
    while (type != null && type != Any::class.java) {
      for (field in type.declaredFields) {
        if (java.lang.reflect.Modifier.isStatic(field.modifiers)) continue
        val t = field.type
        if (!RenderNode::class.java.isAssignableFrom(t) && "GraphicsLayer" !in t.name) continue
        val value = runCatching { field.isAccessible = true; field.get(obj) }.getOrNull() ?: continue
        renderNodeOf(value, depth + 1)?.let { return it }
      }
      type = type.superclass
    }
    return null
  }

  /** La forma di un modificatore di layer (`SimpleGraphicsLayerModifier.shape`), se ce l'ha. */
  private fun shapeOf(modifier: Any?): String? {
    if (modifier == null) return null
    var type: Class<*>? = modifier.javaClass
    while (type != null && type != Any::class.java) {
      val field = type.declaredFields.firstOrNull { it.name == "shape" }
      if (field != null) {
        return runCatching { field.isAccessible = true; field.get(modifier)?.toString()?.take(140) }.getOrNull()
      }
      type = type.superclass
    }
    return null
  }

  private fun chain(layout: LayoutNode): String {
    val names = ArrayList<String>()
    var node: androidx.compose.ui.Modifier.Node? = layout.nodes.head
    while (node != null) {
      val name = node.javaClass.name.substringAfterLast('.')
      if (name != "TailModifierNode") names += name
      node = node.child
    }
    return names.joinToString(",").take(220)
  }

  private fun owners(root: LayoutNode?): Map<RenderNode, String> {
    val out = IdentityHashMap<RenderNode, String>()
    if (root == null) return out
    fun visit(layout: LayoutNode) {
      var coordinator: NodeCoordinator? = layout.outerCoordinator
      while (coordinator != null) {
        val node = renderNodeOf(coordinator.layer)
        if (node != null && node !in out) {
          val modifier = (coordinator as? LayoutModifierNodeCoordinator)?.layoutModifierNode
          val owner = modifier?.javaClass?.name?.substringAfterLast('.') ?: coordinator.javaClass.simpleName
          val shape = shapeOf(modifier)?.let { " $it" } ?: ""
          out[node] = "$owner$shape in [${chain(layout)}]"
        }
        if (coordinator === layout.innerCoordinator) break
        coordinator = coordinator.wrapped
      }
      for (child in layout.children) visit(child)
    }
    runCatching { visit(root) }
    return out
  }

  private val ModeField = Outline::class.java.getDeclaredField("mMode").apply { isAccessible = true }
  private val PathField = Outline::class.java.getDeclaredField("mPath").apply { isAccessible = true }
  private const val ModeRoundRect = 1
  private const val ModePath = 2
}
