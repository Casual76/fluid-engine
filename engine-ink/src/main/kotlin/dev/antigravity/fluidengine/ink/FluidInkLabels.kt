package dev.antigravity.fluidengine.ink

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords

/**
 * Le parole del disegno. Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti inglese
 * ([Companion.of]); `FluidInkLabels()` resta l'italiano, [english] l'inglese, e le app in un'altra lingua passano le
 * loro. Sono quelle di Markup dove ci sono («Penna», «Evidenziatore», «Matita», «Gomma», «Lazo», «Righello»), e le dice
 * anche TalkBack.
 */
@Immutable
data class FluidInkLabels(
  val pen: String = "Penna",
  val highlighter: String = "Evidenziatore",
  val pencil: String = "Matita",
  val monoline: String = "Monolinea",
  val eraser: String = "Gomma",
  val lasso: String = "Lazo",
  val ruler: String = "Righello",
  val color: String = "Colore",
  val undo: String = "Annulla",
  val redo: String = "Ripristina",
  val done: String = "Fine",
  val cancel: String = "Chiudi",
  val more: String = "Altre opzioni",
  val width: (Int) -> String = { "Spessore ${it + 1} di 5" },
  val opacity: String = "Opacità",
  val objectEraser: String = "Gomma per oggetti",
  val areaEraser: String = "Gomma a pixel",
  val delete: String = "Elimina",
  val duplicate: String = "Duplica",
  val recolor: String = "Colora",
  val clearAll: String = "Cancella tutto",
  val stylusOnly: String = "Disegna solo con la penna",
  val autoMinimize: String = "Riduci automaticamente",
  val shapes: String = "Forme perfette",
  val moveToTop: String = "Sposta in alto",
  val moveToBottom: String = "Sposta in basso",
  val expand: String = "Mostra gli strumenti",
  val discardTitle: String = "Eliminare le modifiche?",
  val discard: String = "Elimina le modifiche",
  val keepEditing: String = "Continua",
  /** La descrizione del foglio per TalkBack: quanti tratti ci sono. */
  val canvas: (Int) -> String = { n ->
    when (n) {
      0 -> "Foglio da disegno, vuoto"
      1 -> "Foglio da disegno, un tratto"
      else -> "Foglio da disegno, $n tratti"
    }
  },
  /** I tratti scelti col lazo, detti da TalkBack. */
  val selected: (Int) -> String = { n -> if (n == 1) "Un tratto selezionato" else "$n tratti selezionati" },
  val rulerAngle: (Int) -> String = { "$it°" },
  val loading: String = "Apertura…",
) {
  /** Il nome di uno strumento. */
  fun of(tool: FluidInkTool): String = when (tool) {
    FluidInkTool.Pen -> pen
    FluidInkTool.Highlighter -> highlighter
    FluidInkTool.Pencil -> pencil
    FluidInkTool.Monoline -> monoline
    FluidInkTool.Eraser -> eraser
    FluidInkTool.Lasso -> lasso
    else -> tool.toString()
  }

  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidInkLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidInkLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidInkLabels = ByLanguage.of(language)

    /** F8.53 · Le stesse parole in inglese: quelle di Markup in inglese dove ci sono. */
    fun english(): FluidInkLabels = FluidInkLabels(
      pen = "Pen",
      highlighter = "Highlighter",
      pencil = "Pencil",
      monoline = "Monoline",
      eraser = "Eraser",
      lasso = "Lasso",
      ruler = "Ruler",
      color = "Color",
      undo = "Undo",
      redo = "Redo",
      done = "Done",
      cancel = "Close",
      more = "More options",
      width = { "Width ${it + 1} of 5" },
      opacity = "Opacity",
      objectEraser = "Object eraser",
      areaEraser = "Pixel eraser",
      delete = "Delete",
      duplicate = "Duplicate",
      recolor = "Recolor",
      clearAll = "Clear all",
      stylusOnly = "Draw with stylus only",
      autoMinimize = "Auto-minimize",
      shapes = "Perfect shapes",
      moveToTop = "Move to top",
      moveToBottom = "Move to bottom",
      expand = "Show tools",
      discardTitle = "Discard changes?",
      discard = "Discard changes",
      keepEditing = "Keep editing",
      canvas = { n ->
        when (n) {
          0 -> "Drawing canvas, empty"
          1 -> "Drawing canvas, one stroke"
          else -> "Drawing canvas, $n strokes"
        }
      },
      selected = { n -> if (n == 1) "One stroke selected" else "$n strokes selected" },
      rulerAngle = { "$it°" },
      loading = "Opening…",
    )
  }
}
