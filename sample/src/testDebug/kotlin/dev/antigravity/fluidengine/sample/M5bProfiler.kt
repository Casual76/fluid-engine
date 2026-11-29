package dev.antigravity.fluidengine.sample

import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.locks.LockSupport

/**
 * M5b · Dove va il tempo di un fotogramma al PC, in due modi che si completano.
 *
 * - [M5bStackSampler]: un filo a parte legge lo stack del filo principale (quello della prova, sotto Robolectric) ogni
 *   ~0,25 ms mentre un'etichetta è accesa. Ogni campione dice la fase (composizione, misura, posa, disegno, effetti) e i
 *   metodi dell'engine e della galleria che stavano lavorando: è il profilo della misura, che le tracce di Compose sul
 *   tablet non spezzano per nodo.
 * - [M5bCompositionTracer]: il tracciatore del runtime di Compose (`Composer.setTracer`, gli stessi segnaposto del
 *   compilatore che usa `GlassFlipRecompositionTest`): quali composable girano in un fotogramma e quanto tempo ci passano,
 *   anche dentro le sottocomposizioni fatte in misura (liste, `BoxWithConstraints`).
 *
 * Solo per le prove di M5b; niente asserzioni qui.
 */
internal class M5bStackSampler(private val target: Thread, private val periodNanos: Long = 250_000L) {
  @Volatile var tag: String = ""
  private val samples = ConcurrentLinkedQueue<Pair<String, Array<StackTraceElement>>>()
  @Volatile private var running = true
  private val thread = Thread {
    while (running) {
      val t = tag
      if (t.isNotEmpty()) samples += t to target.stackTrace
      LockSupport.parkNanos(periodNanos)
    }
  }.apply {
    isDaemon = true
    name = "m5b-campionatore"
    start()
  }

  fun stop() {
    running = false
    thread.join(1_000)
  }

  /** La fase di un campione, dal fondo dello stack verso la cima: l'ultima che si incontra vince. */
  private fun phaseOf(stack: Array<StackTraceElement>): String {
    var phase = "altro"
    for (i in stack.indices.reversed()) {
      val e = stack[i]
      val c = e.className
      val m = e.methodName
      phase = when {
        c.endsWith("Recomposer") && (m.contains("runFrameUpdate") || m.contains("performRecompose") || m.contains("recompose")) -> "composizione"
        c.contains("CompositionImpl") && m.contains("applyChanges") -> "composizione:applica"
        c.contains("CompositionImpl") && m.contains("applyLateChanges") -> "composizione:applica"
        c.endsWith("AndroidComposeView") && (m == "onMeasure" || m == "measureAndLayout" || m.startsWith("measureAndLayout")) -> "misura"
        c.endsWith("AndroidComposeView") && m == "onLayout" -> "posa"
        c.contains("MeasurePassDelegate") && m.contains("place") -> "posa"
        c.contains("LayoutNodeLayoutDelegate") && m.contains("layoutChildren") -> "posa"
        c.endsWith("AndroidComposeView") && (m == "dispatchDraw" || m == "draw") -> "disegno"
        c.contains("SubcomposeLayoutState") || c.contains("LayoutNodeSubcompositionsState") -> if (phase.startsWith("misura")) "misura:sottocomposizione" else phase
        c.contains("OnGloballyPositioned") || m == "dispatchOnPositionedCallbacks" -> "posa:callback"
        else -> phase
      }
    }
    return phase
  }

  private fun simple(e: StackTraceElement): String {
    val cls = e.className.substringAfterLast('.').substringBefore('$')
    val method = e.methodName.substringBefore('$').let { if (it.startsWith("lambda")) "λ" else it }
    return "$cls.$method"
  }

  private fun ours(e: StackTraceElement) = e.className.startsWith("dev.antigravity.")

  /** Il resoconto: per etichetta, campioni per fase e i metodi nostri più presenti (inclusivo) e più in cima (esclusivo). */
  fun report(top: Int = 45): String = buildString {
    val byTag = samples.groupBy({ it.first }, { it.second })
    for ((tag, stacks) in byTag.toSortedMap()) {
      appendLine("== $tag: ${stacks.size} campioni")
      val phases = stacks.groupingBy(::phaseOf).eachCount().entries.sortedByDescending { it.value }
      appendLine("fasi: " + phases.joinToString("; ") { "${it.key} ${it.value}" })
      for ((phase, _) in phases.take(5)) {
        val inPhase = stacks.filter { phaseOf(it) == phase }
        val inclusive = HashMap<String, Int>()
        val self = HashMap<String, Int>()
        for (stack in inPhase) {
          stack.filter(::ours).map(::simple).toSet().forEach { inclusive[it] = (inclusive[it] ?: 0) + 1 }
          stack.firstOrNull(::ours)?.let { self[simple(it)] = (self[simple(it)] ?: 0) + 1 }
        }
        appendLine("  [$phase] ${inPhase.size} — inclusivo:")
        inclusive.entries.sortedByDescending { it.value }.take(top).forEach { appendLine("    ${it.value}\t${it.key}") }
        appendLine("  [$phase] il nostro più in cima:")
        self.entries.sortedByDescending { it.value }.take(20).forEach { appendLine("    ${it.value}\t${it.key}") }
      }
    }
  }
}

@OptIn(InternalComposeTracingApi::class)
internal class M5bCompositionTracer : CompositionTracer {
  /** Vuota: il tracciatore non registra. */
  var tag: String = ""
  private val stack = ArrayDeque<Pair<String, Long>>()
  /** etichetta → composable → (volte, ns inclusivi). */
  val totals = LinkedHashMap<String, HashMap<String, LongArray>>()

  override fun isTraceInProgress(): Boolean = tag.isNotEmpty()

  override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
    stack.addLast(info to System.nanoTime())
  }

  override fun traceEventEnd() {
    val (info, began) = stack.removeLastOrNull() ?: return
    if (tag.isEmpty()) return
    val name = info.substringBefore(" (").let { full ->
      val pkg = full.substringBeforeLast('.', "")
      val short = full.substringAfterLast('.')
      if (pkg.startsWith("dev.antigravity.")) short else "${pkg.substringAfterLast('.')}.$short"
    }
    val row = totals.getOrPut(tag) { HashMap() }.getOrPut(name) { LongArray(2) }
    row[0]++
    row[1] += System.nanoTime() - began
  }

  fun report(top: Int = 50): String = buildString {
    for ((tag, rows) in totals) {
      val count = rows.values.sumOf { it[0] }
      appendLine("== $tag: $count composable eseguiti")
      rows.entries.sortedByDescending { it.value[1] }.take(top).forEach { (name, v) ->
        appendLine("    %7.2f ms\t%5d×\t%s".format(v[1] / 1e6, v[0], name))
      }
    }
  }
}
