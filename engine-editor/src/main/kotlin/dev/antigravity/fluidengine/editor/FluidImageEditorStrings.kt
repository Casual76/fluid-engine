package dev.antigravity.fluidengine.editor

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords

/**
 * Le parole dell'editor: quelle di Foto in iOS 26 dove ci sono («Annulla», «Fine», «Regola», «Ritaglia», «Ripristina
 * originale»), le altre scritte allo stesso modo. Di serie (F8.53) seguono la lingua del telefono: italiano se è
 * italiano, altrimenti inglese ([of]). `FluidImageEditorStrings()` resta l'italiano, [english] l'inglese; un'app in
 * un'altra lingua le passa tutte.
 *
 * In Foto «Annulla» e' sia il tasto in alto (lascia la modifica) sia la freccia (toglie l'ultimo passo); qui la freccia
 * dice a TalkBack «Annulla l'ultima modifica», per non confondere le due.
 */
@Immutable
data class FluidImageEditorStrings(
  val cancel: String = "Annulla",
  val done: String = "Fine",
  val adjust: String = "Regola",
  val crop: String = "Ritaglia",
  val undo: String = "Annulla l'ultima modifica",
  val redo: String = "Ripristina",
  val more: String = "Altro",
  val revert: String = "Ripristina originale",
  val splitCompare: String = "Confronto a tendina",
  val splitCompareOff: String = "Chiudi il confronto",
  val markup: String = "Annota",
  val auto: String = "Auto",
  val autoOn: String = "Auto acceso",
  val autoOff: String = "Auto spento",
  val original: String = "Originale",
  val edited: String = "Modificata",
  val reset: String = "Reimposta",
  val rotate: String = "Ruota a sinistra",
  val flip: String = "Specchia",
  val aspect: String = "Proporzioni",
  val straighten: String = "Raddrizza",
  val portrait: String = "Verticale",
  val landscape: String = "Orizzontale",
  val loading: String = "Apertura della foto…",
  val loadFailed: String = "Impossibile aprire la foto",
  val discardTitle: String = "Annullare le modifiche?",
  val discard: String = "Annulla modifiche",
  val keepEditing: String = "Continua a modificare",
  val cropFrame: String = "Ritaglio",
  val zoomIn: String = "Stringi il ritaglio",
  val zoomOut: String = "Allarga il ritaglio",
  val photo: String = "Foto",
  val holdToCompare: String = "Tieni premuto per vedere l'originale",
  /** Il nome di una regolazione, sulla ruota e sopra la foto. */
  val adjustmentName: (FluidAdjustment) -> String = ::italianName,
  /** Il nome delle proporzioni nella fila. */
  val aspectName: (FluidCropAspect) -> String = ::italianAspect,
  /** I gradi del raddrizzamento sul righello. */
  val degrees: (Float) -> String = { v -> "${if (v < 0) "−" else ""}${kotlin.math.abs(v).toInt()}°" },
  /** Il tasto sotto «Impossibile aprire la foto» (R1): riapre la foto senza uscire dall'editor. */
  val retry: String = "Riprova",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidImageEditorStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidImageEditorStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidImageEditorStrings = ByLanguage.of(language)

    /** F8.53 · Le stesse parole in inglese: quelle di Photos in iOS 26 in inglese dove ci sono. */
    fun english(): FluidImageEditorStrings = FluidImageEditorStrings(
      cancel = "Cancel",
      done = "Done",
      adjust = "Adjust",
      crop = "Crop",
      undo = "Undo last edit",
      redo = "Redo",
      more = "More",
      revert = "Revert to original",
      splitCompare = "Split comparison",
      splitCompareOff = "Close comparison",
      markup = "Markup",
      auto = "Auto",
      autoOn = "Auto on",
      autoOff = "Auto off",
      original = "Original",
      edited = "Edited",
      reset = "Reset",
      rotate = "Rotate left",
      flip = "Flip",
      aspect = "Aspect ratio",
      straighten = "Straighten",
      portrait = "Portrait",
      landscape = "Landscape",
      loading = "Opening photo…",
      loadFailed = "Can't open the photo",
      discardTitle = "Discard changes?",
      discard = "Discard changes",
      keepEditing = "Keep editing",
      cropFrame = "Crop area",
      zoomIn = "Zoom in",
      zoomOut = "Zoom out",
      photo = "Photo",
      holdToCompare = "Touch and hold to see the original",
      adjustmentName = ::englishName,
      aspectName = ::englishAspect,
      degrees = { v -> "${if (v < 0) "−" else ""}${kotlin.math.abs(v).toInt()}°" },
      retry = "Try again",
    )

    private fun englishName(a: FluidAdjustment): String = when (a) {
      FluidAdjustment.Exposure -> "Exposure"
      FluidAdjustment.Brilliance -> "Brilliance"
      FluidAdjustment.Highlights -> "Highlights"
      FluidAdjustment.Shadows -> "Shadows"
      FluidAdjustment.Contrast -> "Contrast"
      FluidAdjustment.Brightness -> "Brightness"
      FluidAdjustment.BlackPoint -> "Black point"
      FluidAdjustment.Saturation -> "Saturation"
      FluidAdjustment.Vibrance -> "Vibrance"
      FluidAdjustment.Warmth -> "Warmth"
      FluidAdjustment.Tint -> "Tint"
      FluidAdjustment.Sharpness -> "Sharpness"
      FluidAdjustment.Definition -> "Definition"
      FluidAdjustment.Vignette -> "Vignette"
      else -> a.id
    }

    private fun englishAspect(a: FluidCropAspect): String = when (a) {
      FluidCropAspect.Freeform -> "Freeform"
      FluidCropAspect.Original -> "Original"
      FluidCropAspect.Square -> "Square"
      FluidCropAspect.Circle -> "Circle"
      else -> "${a.width}:${a.height}"
    }

    private fun italianName(a: FluidAdjustment): String = when (a) {
      FluidAdjustment.Exposure -> "Esposizione"
      FluidAdjustment.Brilliance -> "Brillantezza"
      FluidAdjustment.Highlights -> "Luci"
      FluidAdjustment.Shadows -> "Ombre"
      FluidAdjustment.Contrast -> "Contrasto"
      FluidAdjustment.Brightness -> "Luminosità"
      FluidAdjustment.BlackPoint -> "Punto di nero"
      FluidAdjustment.Saturation -> "Saturazione"
      FluidAdjustment.Vibrance -> "Vividezza"
      FluidAdjustment.Warmth -> "Calore"
      FluidAdjustment.Tint -> "Tinta"
      FluidAdjustment.Sharpness -> "Nitidezza"
      FluidAdjustment.Definition -> "Definizione"
      FluidAdjustment.Vignette -> "Vignettatura"
      else -> a.id
    }

    private fun italianAspect(a: FluidCropAspect): String = when (a) {
      FluidCropAspect.Freeform -> "Libero"
      FluidCropAspect.Original -> "Originale"
      FluidCropAspect.Square -> "Quadrato"
      FluidCropAspect.Circle -> "Tondo"
      else -> "${a.width}:${a.height}"
    }
  }
}
