package dev.antigravity.fluidengine.imelink

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * R38 · K-13 / K-14 · Il contratto «Tastiera su misura» e la sua versione. **Il contratto e il modulo hanno lo stesso
 * numero di versione** (§ 7): questo è il modulo **v1.1** (v1 + le aggiunte P1…P7 del 13/12: accessibilità § 3.3, luce
 * sotto la barra e fascio della tastiera coprente § 3.6, zona dei tasti dell'app e segnale `canvas` § 4.4, passaggio
 * diretto a `done` § 4.2, TalkBack § 4.3–4.4). Una chiave nuova e facoltativa, o un'azione nuova che chi non la
 * conosce può ignorare, resta nella v1 e il modulo passa a 1.1, 1.2 e così via; un cambio che rompe fa una v2.
 *
 * Le app e la tastiera dichiarano la versione nei gettoni (`look=1`, `voice=1`) e nel percorso del provider (`/1`).
 * La copia di riferimento del contratto sta nella skill dell'engine,
 * `references/contratti/k13-tastiera-su-misura-v1.1.md`.
 */
object FluidImeLinkContract {

  /** La versione del contratto, quella che va nei gettoni e nei percorsi. */
  const val ContractVersion: Int = 1

  /** La versione del modulo: la v1.1 del contratto (v1 + aggiunte P1…P7). */
  const val ModuleVersion: String = "1.1"

  /**
   * Il tetto del gettone dell'aspetto, in caratteri, dal nome del gettone alla fine (§ 3.1). Un gettone più lungo la
   * tastiera lo ignora tutto; il costruttore dell'app non lo scrive mai (lancia).
   */
  const val MaxLookTokenLength: Int = 1024
}

/**
 * Che tipo di campo è, per il contratto (§ 6.1). Solo un campo di testo ([Text]) parla con la tastiera: nei campi
 * password e speciali (PIN, numeri, telefono, data, email, URL: D-62) il contratto è **spento tutto**, nei due lati.
 */
enum class FluidImeFieldKind {
  /** Un campo di testo normale: il contratto vale. */
  Text,

  /** Password, password visibile, password web, PIN (numero con variante password). */
  Password,

  /** Numeri, telefono, data e ora, email, URL. */
  Special,

  /** `TYPE_NULL`: non è un editor di testo (un terminale, una vista che riceve i tasti grezzi). */
  None;

  /** Il contratto vale in questo campo? */
  val linkable: Boolean get() = this == Text

  companion object {
    /** Il tipo di campo da `EditorInfo.inputType` o `TextView.getInputType()`. */
    fun of(inputType: Int): FluidImeFieldKind {
      val variation = inputType and InputType.TYPE_MASK_VARIATION
      return when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_NULL -> None
        InputType.TYPE_CLASS_TEXT -> when (variation) {
          InputType.TYPE_TEXT_VARIATION_PASSWORD,
          InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
          InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> Password
          InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
          InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
          InputType.TYPE_TEXT_VARIATION_URI -> Special
          else -> Text
        }
        InputType.TYPE_CLASS_NUMBER -> if (variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) Password else Special
        else -> Special // telefono, data e ora
      }
    }

    /** Il tipo di campo di [editorInfo]. */
    fun of(editorInfo: EditorInfo): FluidImeFieldKind = of(editorInfo.inputType)
  }
}

/**
 * Il campo chiede «non imparare» (`IME_FLAG_NO_PERSONALIZED_LEARNING`, per esempio una chat temporanea)? La tastiera
 * lo tratta come incognito (§ 6.1). Il modulo non aggiunge un modo suo: usa il segnale di Android.
 */
fun EditorInfo.fluidNoPersonalizedLearning(): Boolean = imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
