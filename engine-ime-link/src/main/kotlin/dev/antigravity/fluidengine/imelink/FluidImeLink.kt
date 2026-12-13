package dev.antigravity.fluidengine.imelink

import android.content.Context
import android.os.Bundle
import android.util.AttributeSet
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PlatformImeOptions

/**
 * R38 · K-13 · Il collegamento di **un campo** dell'app con la Fluid Keyboard: l'aspetto ([look]), la dettatura in
 * sincronia ([voice]) e il segnale «non imparare» ([noPersonalizedLearning]). Scrive `EditorInfo.privateImeOptions`
 * col modulo (nessuno la scrive a mano), riceve i comandi della tastiera e, se l'aspetto cambia mentre il campo è
 * aperto, **fa ripartire il campo da sé** (§ 3.4: va bene per un cambio di stato della pagina, non per animare).
 *
 * Con Compose:
 * ```
 * val voice = rememberFluidVoiceLink(listener)
 * val link = rememberFluidImeLink(look = ariaLook, voice = voice)
 * FluidImeLinkHost(link) {
 *   BasicTextField(state, keyboardOptions = link.keyboardOptions(KeyboardOptions(imeAction = ImeAction.Send)))
 * }
 * ```
 * Con le View: [FluidImeLinkEditText] (passa ogni connessione da [onCreateInputConnection], come Compose); con un
 * `EditText` di un'altra libreria usa [bind] e delega la sua `onCreateInputConnection` a [onCreateInputConnection] (in
 * ripiego i comandi da `onPrivateIMECommand` via [onPrivateImeCommand]). Una vista propria che costruisce la sua
 * `InputConnection` chiama [onCreateInputConnection].
 *
 * **Dove si spegne** (§ 6.1): nei campi password e speciali ([FluidImeFieldKind]) il modulo non scrive i gettoni e
 * ignora i comandi; a schermo bloccato ignora i comandi e non manda niente ([FluidVoiceLink]). Il segnale «non
 * imparare» invece vale sempre: è di Android, non del contratto.
 *
 * Tutto dal thread principale.
 */
class FluidImeLink(
  context: Context,
  look: FluidKeyboardLook? = null,
  /** La dettatura in sincronia del campo, se l'app ne ha una sua: il campo dichiara `dev.pampa.voice=1`. */
  val voice: FluidVoiceLink? = null,
  noPersonalizedLearning: Boolean = false,
) {
  private val appContext = context.applicationContext

  private var lookState by mutableStateOf(look)
  private var noLearningState by mutableStateOf(noPersonalizedLearning)

  /** L'aspetto chiesto alla tastiera; null per la tastiera normale. Cambiarlo a campo aperto fa ripartire il campo. */
  var look: FluidKeyboardLook?
    get() = lookState
    set(value) {
      if (value == lookState) return
      value?.token() // il tetto si controlla qui, non a metà di un onCreateInputConnection
      lookState = value
      refresh()
    }

  /**
   * Il campo chiede «non imparare» (`IME_FLAG_NO_PERSONALIZED_LEARNING`, per una chat temporanea): la tastiera lo
   * tratta come incognito. Cambiarlo a campo aperto fa ripartire il campo.
   */
  var noPersonalizedLearning: Boolean
    get() = noLearningState
    set(value) {
      if (value == noLearningState) return
      noLearningState = value
      refresh()
    }

  init {
    look?.token()
  }

  private var boundEditText: EditText? = null
  private var composeView: View? = null
  private var connections = 0
  private var addedNoLearning = false

  /** I gettoni del contratto per un campo di [kind], dopo i gettoni di altre tastiere in [others]. */
  fun privateImeOptions(others: String? = null, kind: FluidImeFieldKind = FluidImeFieldKind.Text): String =
    if (kind.linkable) {
      FluidKeyboardLook.privateImeOptions(look, voice != null, others)
    } else {
      FluidKeyboardLook.privateImeOptions(null, false, others)
    }

  /**
   * Compose: [base] con i gettoni del contratto in `platformImeOptions` (accanto a quelli che [base] ha già). Con una
   * tastiera password, PIN, numeri, telefono, email o URL i gettoni non ci sono (§ 6.1).
   */
  fun keyboardOptions(base: KeyboardOptions = KeyboardOptions.Default): KeyboardOptions {
    val kind = kindOf(base.keyboardType)
    return base.copy(platformImeOptions = PlatformImeOptions(privateImeOptions(base.platformImeOptions?.privateImeOptions, kind)))
  }

  /**
   * La strada di ogni connessione d'input: Compose (lo fa [FluidImeLinkHost]), [FluidImeLinkEditText] e ogni vista che
   * costruisce la sua `InputConnection` (dopo `super.onCreateInputConnection`). Completa [outAttrs] secondo il tipo di
   * campo **che c'è adesso** (niente gettoni in un campo password o speciale), aggiunge «non imparare» se il link lo
   * chiede (mai lo toglie), e avvolge [connection] perché i comandi della tastiera arrivino a [voice].
   *
   * Ogni connessione ha un numero e la sua fiducia, presa quando nasce (§ 6.2): i comandi di una connessione di prima
   * (la tastiera di prima, durante il passaggio a un'altra) o di una connessione nata con una tastiera che non è Pampa
   * si buttano, anche se nel frattempo l'IME attivo è diventato la Fluid Keyboard. [view] è la vista che riceve l'IME.
   */
  fun onCreateInputConnection(outAttrs: EditorInfo, connection: InputConnection?, view: View): InputConnection? {
    connections += 1
    val kind = FluidImeFieldKind.of(outAttrs)
    outAttrs.privateImeOptions = privateImeOptions(outAttrs.privateImeOptions, kind)
    if (noPersonalizedLearning) outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    val voice = voice ?: return connection
    val number = voice.newConnection(view, kind.linkable, outAttrs.fluidNoPersonalizedLearning())
    if (connection == null) return null
    return object : InputConnectionWrapper(connection, false) {
      override fun performPrivateCommand(action: String?, data: Bundle?): Boolean =
        voice.onConnectionCommand(number, action, data) || super.performPrivateCommand(action, data)
    }
  }

  /**
   * Un comando privato della tastiera arrivato senza la sua connessione (da `TextView.onPrivateIMECommand` di un
   * `EditText` collegato solo con [bind]). Controlla la tastiera attiva, ma non sa da quale connessione viene: per la
   * protezione intera passa da [onCreateInputConnection]. Vero se era del contratto.
   */
  fun onPrivateImeCommand(action: String?, data: Bundle?): Boolean = voice?.onPrivateImeCommand(action, data) ?: false

  /**
   * View: collega [editText]. Scrive i gettoni in `privateImeOptions` (accanto a quelli che c'erano), aggiunge «non
   * imparare» in `imeOptions` se il link lo chiede (un flag messo dall'app non lo toglie mai), e d'ora in poi li
   * riscrive e fa ripartire il campo quando [look] cambia. Le connessioni passano da [onCreateInputConnection]: lo fa
   * [FluidImeLinkEditText]; con un `EditText` di un'altra libreria, chiamalo dalla sua `onCreateInputConnection`.
   */
  fun bind(editText: EditText) {
    if (boundEditText != null && boundEditText !== editText) unbind()
    boundEditText = editText
    applyTo(editText)
  }

  /** View: scollega l'`EditText` collegato con [bind] e toglie i gettoni del contratto. */
  fun unbind() {
    val editText = boundEditText ?: return
    boundEditText = null
    editText.privateImeOptions = FluidKeyboardLook.privateImeOptions(null, false, editText.privateImeOptions)
    if (addedNoLearning) editText.imeOptions = editText.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING.inv()
    addedNoLearning = false
    voice?.unbindField(editText)
  }

  internal fun attachCompose(view: View) {
    composeView = view
  }

  internal fun detachCompose(view: View) {
    if (composeView === view) composeView = null
    voice?.unbindField(view)
  }

  private fun applyTo(editText: EditText) {
    val kind = FluidImeFieldKind.of(editText.inputType)
    editText.privateImeOptions = privateImeOptions(editText.privateImeOptions, kind)
    val flag = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    // Il «non imparare» messo dall'app resta: il modulo toglie solo quello che ha messo lui (privacy, § 6.1).
    if (noPersonalizedLearning) {
      if (editText.imeOptions and flag == 0) {
        editText.imeOptions = editText.imeOptions or flag
        addedNoLearning = true
      }
    } else if (addedNoLearning) {
      editText.imeOptions = editText.imeOptions and flag.inv()
      addedNoLearning = false
    }
    voice?.bindField(editText, kind.linkable, editText.imeOptions and flag != 0)
  }

  /** § 3.4: la tastiera legge l'aspetto in `onStartInput`; per cambiarlo a campo aperto il campo riparte. */
  private fun refresh() {
    val imm = appContext.getSystemService(InputMethodManager::class.java)
    boundEditText?.let { editText ->
      applyTo(editText)
      if (editText.hasFocus()) imm?.restartInput(editText)
    }
    composeView?.let { view ->
      // Compose fa già ripartire il campo quando le sue KeyboardOptions cambiano (link.keyboardOptions con la stringa
      // nuova). Se dopo questo giro una connessione nuova c'è già, non serve un secondo onStartInput; se non c'è (l'app
      // non passa le opzioni del modulo, o cambia solo «non imparare» con le stesse opzioni) riparte il modulo.
      val seen = connections
      view.post { if (composeView === view && connections == seen) imm?.restartInput(view) }
    }
  }

  private fun kindOf(type: KeyboardType): FluidImeFieldKind = when (type) {
    KeyboardType.Password, KeyboardType.NumberPassword -> FluidImeFieldKind.Password
    KeyboardType.Number, KeyboardType.Decimal, KeyboardType.Phone, KeyboardType.Email, KeyboardType.Uri -> FluidImeFieldKind.Special
    else -> FluidImeFieldKind.Text
  }
}

/**
 * R38 · K-13 · Un `EditText` collegato con la tastiera: ogni sua connessione d'input passa da
 * [FluidImeLink.onCreateInputConnection], come in Compose (tipo di campo riletto a ogni apertura, fiducia per
 * connessione, comandi della tastiera). Con un `EditText` di un'altra libreria (Material, AppCompat) si fa lo stesso
 * nella sua `onCreateInputConnection`.
 */
open class FluidImeLinkEditText @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
  defStyleAttr: Int = android.R.attr.editTextStyle,
) : EditText(context, attrs, defStyleAttr) {

  /** Il collegamento con la tastiera; assegnarlo chiama [FluidImeLink.bind]. */
  var imeLink: FluidImeLink? = null
    set(value) {
      if (field === value) return
      field?.unbind()
      field = value
      value?.bind(this)
    }

  override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
    val connection = super.onCreateInputConnection(outAttrs)
    return imeLink?.onCreateInputConnection(outAttrs, connection, this) ?: connection
  }
}
