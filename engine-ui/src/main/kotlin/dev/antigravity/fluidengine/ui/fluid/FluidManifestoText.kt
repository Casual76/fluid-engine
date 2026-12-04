package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.math.floor

// F8.99 (FY-12 di Fluidify) · Il testo «manifesto»: i numeri enormi e i titoli delle storie (il Wrapped di Fluidify, le
// novità di un'app, il riepilogo del mese), più grandi di qualunque stile delle pagine. Lo stile è una piccola scala in
// `FluidTextStyles` (40, 52, 64 e 72 sp); qui la regola che lo tiene dentro lo schermo.

/** I numeri di [FluidManifestoText]. */
object FluidManifestoDefaults {
  /**
   * Fin dove si rimpicciolisce una scritta che non entra: **metà** della sua misura (un 72 sp scende fino a 36, un 40 fino
   * a 20). Sotto la metà non è più un manifesto; se non entra nemmeno lì, l'ultima riga finisce coi puntini.
   */
  const val MinScale: Float = 0.5f

  /** Il passo con cui si cerca la misura che entra: un sp. */
  val Step: TextUnit = 1.sp
}

/**
 * F8.99 (FY-12) · Una scritta «manifesto» che **non esce mai dallo schermo**: la misura dello stile ([style], di serie
 * [FluidTextStyles.manifesto]) se entra, altrimenti la più grande che entra, fino a metà ([minScale]), **a parole intere**.
 *
 * - **Col testo grande di sistema** la scritta cresce come vuole Android (da Android 14 i corpi grandi crescono poco: un 72 sp
 *   al 200% è circa 75 dp; prima di Android 14 crescerebbe del doppio) e poi, se non entra nella larghezza o nell'altezza che
 *   ha, si rimpicciolisce. Tracking e interlinea degli stili «manifesto» sono in `em`: restano nella proporzione giusta.
 * - **A parole intere**: una parola non va mai a capo a metà. Un numero («1.234.567») è una parola sola, quindi resta su una
 *   riga e si rimpicciolisce; un titolo va a capo fra le parole. Dopo un trattino o una barra si può andare a capo.
 * - **Dentro lo spazio che ha**: con un'altezza limitata (lo spazio di una storia sotto le barre) si rimpicciolisce anche per
 *   stare in altezza; [maxLines] limita le righe (1 per un numero).
 * - Se nemmeno a metà entra resta a metà: un testo troppo lungo per le righe che ha finisce coi puntini (un paragrafo, che non
 *   è un manifesto), e una parola sola più larga dello spazio anche a metà va a capo dentro di sé.
 *
 * ```kotlin
 * FluidManifestoText("12.345", style = FluidTextStyles.manifestoNumeric, maxLines = 1, textAlign = TextAlign.Center)
 * FluidManifestoText("Le tue canzoni dell'anno", style = FluidTextStyles.manifestoSmall)
 * ```
 */
@Composable
fun FluidManifestoText(
  text: String,
  modifier: Modifier = Modifier,
  style: TextStyle = FluidTextStyles.manifesto,
  color: Color = Color.Unspecified,
  textAlign: TextAlign? = null,
  maxLines: Int = Int.MAX_VALUE,
  minScale: Float = FluidManifestoDefaults.MinScale,
  onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
  val size = style.fontSize
  val autoSize = remember(size, minScale) {
    if (size.isSp) {
      FluidManifestoAutoSize(min = (size.value * minScale.coerceIn(0.1f, 1f)).sp, max = size, step = FluidManifestoDefaults.Step)
    } else {
      null
    }
  }
  Text(
    text = text,
    modifier = modifier,
    color = color,
    style = if (textAlign != null) style.copy(textAlign = textAlign) else style,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    autoSize = autoSize,
    onTextLayout = onTextLayout,
  )
}

/**
 * F8.99 (FY-12) · La misura di [FluidManifestoText]: la più grande fra [max] e [min], a passi di [step], a cui il testo sta
 * nei limiti **e** va a capo solo fra le parole. `TextAutoSize.StepBased` di Compose guarda solo i limiti, e una parola
 * spezzata a metà per lui «entra»: «1.234.567» al 200% andava a capo dopo «1.234.».
 */
internal data class FluidManifestoAutoSize(val min: TextUnit, val max: TextUnit, val step: TextUnit) : TextAutoSize {
  override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
    val steps = floor((max.value - min.value) / step.value).toInt().coerceAtLeast(0)
    fun sizeAt(i: Int): TextUnit = (max.value - i * step.value).coerceAtLeast(min.value).sp
    fun fits(i: Int): Boolean {
      val layout = performLayout(constraints, text, sizeAt(i))
      return !layout.hasVisualOverflow && fluidBreaksBetweenWords(layout, text.text)
    }
    if (fits(0)) return sizeAt(0)
    // La più grande che entra: la prima, dall'alto, fra le misure di sotto (entrare è monotono con la misura).
    var low = 1
    var high = steps
    var best = steps
    while (low <= high) {
      val middle = (low + high) ushr 1
      if (fits(middle)) {
        best = middle
        high = middle - 1
      } else {
        low = middle + 1
      }
    }
    return sizeAt(best)
  }
}

/**
 * F8.99 (FY-12) · Vero se ogni riga di [layout] finisce fra due parole: dopo uno spazio, prima di uno spazio, o dopo un
 * trattino o una barra. Una riga che finisce dentro una parola è una parola spezzata.
 */
internal fun fluidBreaksBetweenWords(layout: TextLayoutResult, text: String): Boolean {
  for (line in 0 until layout.lineCount - 1) {
    val end = layout.getLineEnd(line, visibleEnd = false)
    if (end <= 0 || end >= text.length) continue
    if (!fluidIsWordBreak(text[end - 1], text[end])) return false
  }
  return true
}

/** F8.99 · Un a capo fra [before] e [after] cade fra due parole. */
internal fun fluidIsWordBreak(before: Char, after: Char): Boolean =
  before.isWhitespace() || after.isWhitespace() || before in ManifestoBreakAfter

/** Dopo questi segni si va a capo anche dentro una parola composta: i trattini, la barra, il trattino morbido. */
private const val ManifestoBreakAfter = "-‐–—/­"
