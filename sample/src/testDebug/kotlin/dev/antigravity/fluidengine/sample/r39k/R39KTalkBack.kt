package dev.antigravity.fluidengine.sample.r39k

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull

/**
 * R39-K · Dove si ferma TalkBack, in piccolo: le regole di `AccessibilityNodeInfoUtils.shouldFocusNode` di TalkBack
 * (google/talkback) sull'albero **unito** di Compose, che è quello che Compose dà ai servizi di accessibilità (i nodi
 * uniti a un antenato non ci sono).
 *
 * - Un contenitore grande quanto la finestra, con dei figli, che non è né cliccabile né «focusable» per lo screen reader
 *   **non si ferma mai** (è la regola che lasciava senza voce lo zoom delle foto, A11-E24).
 * - Un nodo «focusable» (unisce i discendenti, o è una foglia che parla, o è cliccabile) si ferma se è una foglia o se
 *   parla (testo, descrizione, stato) o ha figli che parlano senza essere azionabili.
 * - Un nodo che non è «focusable» si ferma solo se ha un testo o uno stato e nessun antenato si ferma (il caso
 *   «orfano»).
 *
 * Non è TalkBack (niente WebView, niente finestre, niente ordine di lettura): serve a dire in una prova se le azioni
 * di un nodo sono raggiungibili, con le stesse ragioni per cui prima non lo erano.
 */
internal object R39KTalkBack {
  fun isStop(node: SemanticsNode): Boolean {
    val config = node.config
    val bounds = node.boundsInRoot
    if (bounds.width <= 0f || bounds.height <= 0f) return false
    val children = node.children.filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
    val actionable = focusable(config, children.isEmpty())
    if (coversWindow(node) && children.isNotEmpty() && !actionable) return false
    if (actionable) {
      return children.isEmpty() || config.speaking() ||
        children.any { !focusable(it.config, it.children.isEmpty()) && it.config.speaking() }
    }
    if (!config.hasText() && !config.contains(SemanticsProperties.StateDescription)) return false
    var parent = node.parent
    while (parent != null) {
      if (isStop(parent)) return false
      parent = parent.parent
    }
    return true
  }

  /** Il nome che TalkBack legge per primo: la descrizione, o il testo unito. */
  fun name(node: SemanticsNode): String =
    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(", ").ifBlank {
      node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(", ") { it.text }
    }

  fun actions(node: SemanticsNode): List<String> =
    node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }

  /** Un riassunto per i messaggi delle prove. */
  fun describe(node: SemanticsNode): String =
    "nodo ${node.id} «${name(node)}» stato=${node.config.getOrNull(SemanticsProperties.StateDescription)} " +
      "azioni=${actions(node)} unisce=${node.config.isMergingSemanticsOfDescendants} figli=${node.children.size} " +
      "limiti=${node.boundsInRoot} finestra=${root(node).boundsInRoot} fermata=${isStop(node)}"

  private fun root(node: SemanticsNode): SemanticsNode {
    var at = node
    while (true) at = at.parent ?: return at
  }

  private fun coversWindow(node: SemanticsNode): Boolean {
    val window: Rect = root(node).boundsInRoot
    val bounds = node.boundsInRoot
    return bounds.left <= window.left + 1f && bounds.top <= window.top + 1f &&
      bounds.right >= window.right - 1f && bounds.bottom >= window.bottom - 1f
  }

  private fun SemanticsConfiguration.hasText(): Boolean =
    getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.isNotBlank() } ||
      getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.isNotBlank() } ||
      getOrNull(SemanticsProperties.EditableText)?.text?.isNotBlank() == true

  private fun SemanticsConfiguration.speaking(): Boolean =
    hasText() || contains(SemanticsProperties.StateDescription) || contains(SemanticsProperties.ToggleableState)

  /**
   * Cliccabile, o «focusable» per lo screen reader come lo dice Compose (`isScreenReaderFocusable`: unisce i discendenti,
   * oppure è una foglia che parla), o con un fuoco suo.
   */
  private fun SemanticsConfiguration.actionable(): Boolean =
    contains(SemanticsActions.OnClick) || contains(SemanticsActions.OnLongClick) ||
      contains(SemanticsProperties.Focused) || isMergingSemanticsOfDescendants

  /** Una foglia che parla è «focusable» per lo screen reader anche senza unire niente (Compose). */
  private fun focusable(config: SemanticsConfiguration, leaf: Boolean): Boolean =
    config.actionable() || leaf && config.speaking()
}

internal fun SemanticsNode.isTalkBackStop(): Boolean = R39KTalkBack.isStop(this)
