package dev.antigravity.fluidengine.imelink

import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.inputmethod.InputMethodManager
import java.util.concurrent.atomic.AtomicInteger

/**
 * R38 · K-13 · La dettatura in sincronia, **lato app** (§ 4 del contratto v1). Un'app che ha una dettatura sua e la
 * dichiara (`dev.pampa.voice=1`, lo scrive [FluidImeLink]) fa con la tastiera **una sessione sola**: il microfono è
 * dell'app, il tasto microfono della tastiera comanda la dettatura dell'app, lo stato è uno solo.
 *
 * Cosa fa da sé:
 * - **riceve i comandi** della tastiera ([onPrivateImeCommand]; con Compose e con [FluidImeLinkEditText] lo collega
 *   [FluidImeLink]) e li passa al [Listener]. A `query` risponde da solo con lo stato attuale;
 * - **controlla la tastiera** prima di ogni comando (§ 6.2): l'IME attivo deve essere un pacchetto tastiera
 *   dell'elenco con la firma Pampa ([FluidImeLinkTrust.isActiveImeTrusted]). Altrimenti il comando si ignora, e nessun
 *   `listen` apre il microfono;
 * - **manda lo stato e il livello** con `sendAppPrivateCommand`, solo a una tastiera affidabile, e il livello **al più
 *   20 volte al secondo** e solo durante `listening` ([sendLevel]);
 * - **numera le sessioni**: [session] cresce a ogni ascolto nuovo, così la tastiera ignora i messaggi vecchi;
 * - **si spegne** nei campi password e speciali e a schermo bloccato (§ 6.1): niente comandi, niente invii;
 * - **porta l'incognito** ([incognito]): vero se la tastiera lo dice nei comandi o se il campo chiede
 *   `IME_FLAG_NO_PERSONALIZED_LEARNING`. Con l'incognito l'app non usa il vocabolario, non salva la dettatura nella sua
 *   cronologia e non impara; e il segnale `settings` si ignora.
 *
 * Tutto dal thread principale, come gli `InputConnection` dell'app.
 *
 * @param clock l'orologio del limite di frequenza, in millisecondi monotoni.
 */
class FluidVoiceLink(
  context: Context,
  private val listener: Listener,
  private val clock: () -> Long = { SystemClock.uptimeMillis() },
) {

  /** Cosa la tastiera chiede all'app. Il controllo della tastiera è già fatto quando arrivano. */
  interface Listener {
    /** Avvia o continua l'ascolto. L'app apre il suo microfono e chiama [setState] con `listening` (o `error`). */
    fun onListen()

    /** Chiudi e scrivi quello che è stato detto (poi `processing`, `done`). */
    fun onStop()

    /** Butta via (poi `idle`). */
    fun onCancel()

    /**
     * Le impostazioni della voce sono cambiate (§ 5). Se [revision] è nuova
     * ([FluidVoiceSettingsReader.isNewRevision]) l'app rilegge dal provider. Non arriva mai in incognito.
     */
    fun onSettingsChanged(revision: Long) {}

    /**
     * Di chi è la zona dei tasti in dettatura (§ 4.4, 1.1): [FluidVoiceCanvas.available] vero con `topPx` e
     * `bottomPx` quando la zona è trasparente e lascia passare il tocco all'app, falso quando la tastiera è coprente
     * o non a tutta larghezza (fluttuante, a una mano, divisa, incognito). Con falso l'app mostra le parole nella sua
     * pagina e lascia il fascio sotto la tastiera alla tastiera (P4).
     */
    fun onCanvasChanged(canvas: FluidVoiceCanvas) {}
  }

  private val appContext = context.applicationContext

  /** Lo stato della dettatura dell'app, quello che la tastiera vede. */
  var state: FluidVoiceState = FluidVoiceState.Idle
    private set

  /**
   * Il numero della sessione d'ascolto. Il contatore è **unico per processo** e cresce sempre: ogni `listening` nuovo
   * prende il numero dopo l'ultimo dato a qualunque campo, e un campo che si apre parte almeno dall'ultimo. Così un
   * messaggio in ritardo del campo di prima non fa ignorare quelli del campo nuovo (la tastiera accetta la stessa
   * sessione o una più nuova).
   */
  var session: Int = LastSession.get()
    private set

  /** Il codice dell'ultimo `error`, solo mentre [state] è [FluidVoiceState.Error]. */
  var error: FluidVoiceError? = null
    private set

  private var commandIncognito = false
  private var fieldNoLearning = false

  /**
   * La sessione è in incognito: l'app **non usa il vocabolario, non salva la dettatura nella sua cronologia e non
   * impara**. Vero se la tastiera l'ha detto nel `query` o nel `listen` di questo campo, o se il campo chiede
   * `IME_FLAG_NO_PERSONALIZED_LEARNING`.
   */
  val incognito: Boolean get() = commandIncognito || fieldNoLearning

  /**
   * L'ultimo segnale `dev.pampa.voice.canvas` dalla tastiera (§ 4.4, 1.1). Vale [FluidVoiceCanvas.Unavailable] prima
   * del segnale (o con una tastiera v1.0), in incognito, dopo `value: false` o al cambio di connessione/fuoco.
   * Verifica sempre anche la copertura della finestra con [FluidVoiceCanvas.effectiveForWindow].
   */
  var canvas: FluidVoiceCanvas = FluidVoiceCanvas.Unavailable
    private set

  /**
   * P4 (§ 3.6): l'app disegna il fascio sotto la tastiera (vero solo quando [canvas] è disponibile e non in
   * incognito; se la finestra non copre la zona l'app si comporta come con `false`). Con falso il fascio sotto la
   * tastiera lo disegna la tastiera.
   */
  val appDrawsKeyboardGlow: Boolean get() = canvas.available && !incognito

  private var view: View? = null
  private var enabled = false
  private var lastLevelAt: Long? = null

  /** Il numero dell'ultima connessione d'input del campo; i comandi delle connessioni di prima si buttano. */
  private var generation = 0

  /**
   * La fiducia della connessione attuale, presa quando è nata: falsa se in quel momento l'IME attivo non era una
   * tastiera Pampa affidabile, e allora la connessione resta muta per sempre (§ 6.2). Null nel percorso senza
   * connessione ([FluidImeLink.bind] su un `EditText` che non passa da [FluidImeLink.onCreateInputConnection]).
   */
  private var connectionTrusted: Boolean? = null

  /** La fiducia per i `level`, ricontrollata una volta per connessione; gli `state` la ricontrollano sempre. */
  private var levelTrusted: Boolean? = null

  /**
   * Lo stato nuovo della dettatura dell'app, che va subito alla tastiera. Un `listening` dopo uno stato diverso apre
   * una sessione nuova. Con [FluidVoiceState.Error] serve [error].
   */
  fun setState(state: FluidVoiceState, error: FluidVoiceError? = null) {
    require(state != FluidVoiceState.Error || error != null) { "lo stato error vuole il suo codice" }
    if (state == FluidVoiceState.Listening && this.state != FluidVoiceState.Listening) {
      session = LastSession.incrementAndGet()
      lastLevelAt = null
    }
    this.state = state
    this.error = if (state == FluidVoiceState.Error) error else null
    stateChanges += 1
    sendState()
  }

  private var stateChanges = 0

  /**
   * Il livello della voce, da 0 a 1, per il fascio della tastiera. Parte solo durante `listening` e al più
   * [FluidVoiceLinkContract.MaxLevelsPerSecond] volte al secondo: i livelli in più si scartano (il fascio ha attacco e
   * rilascio suoi). Vero se è partito.
   */
  fun sendLevel(level: Float): Boolean {
    if (state != FluidVoiceState.Listening || level.isNaN()) return false
    val now = clock()
    val last = lastLevelAt
    if (last != null && now - last < FluidVoiceLinkContract.MinLevelIntervalMillis) return false
    if (!send(FluidVoiceLinkContract.Level, FluidVoiceLinkContract.levelData(level, session), recheck = false)) return false
    lastLevelAt = now
    return true
  }

  /**
   * Un comando privato della tastiera arrivato **senza** la connessione d'input che lo porta: è il percorso di
   * `TextView.onPrivateIMECommand` per un `EditText` collegato solo con [FluidImeLink.bind]. Controlla la tastiera
   * attiva, ma non può sapere se il comando viene da una connessione di prima: per la protezione intera l'`EditText`
   * passa da [FluidImeLink.onCreateInputConnection] (lo fa [FluidImeLinkEditText]), come Compose. Vero se l'azione è
   * del canale (anche quando si ignora); falso per le azioni di altri.
   */
  fun onPrivateImeCommand(action: String?, data: Bundle?): Boolean = handle(action, data, null)

  /** Un comando arrivato sulla connessione numero [connection]. Lo chiama l'involucro di [FluidImeLink]. */
  internal fun onConnectionCommand(connection: Int, action: String?, data: Bundle?): Boolean = handle(action, data, connection)

  private fun handle(action: String?, data: Bundle?, connection: Int?): Boolean {
    if (action == null || !action.startsWith(FluidVoiceLinkContract.ActionPrefix)) return false
    // Un'azione nuova che la v1 non conosce si ignora (§ 7).
    val command = FluidVoiceLinkContract.commandOf(action) ?: return true
    // Una connessione di prima (la tastiera di prima, o il campo prima di un riavvio) non comanda più.
    if (connection != null && connection != generation) return true
    if (!enabled || isScreenLocked()) return true
    // § 6.2: la connessione deve essere nata con una tastiera Pampa, e lo deve essere ancora adesso.
    if (connectionTrusted == false) return true
    if (!FluidImeLinkTrust.isActiveImeTrusted(appContext)) return true
    when (command) {
      FluidVoiceCommand.Query -> {
        commandIncognito = data?.getBoolean(FluidVoiceLinkContract.ExtraIncognito, false) == true
        if (incognito && canvas.available) setCanvas(FluidVoiceCanvas.Unavailable)
        sendState()
      }
      FluidVoiceCommand.Listen -> {
        commandIncognito = data?.getBoolean(FluidVoiceLinkContract.ExtraIncognito, false) == true
        if (incognito && canvas.available) setCanvas(FluidVoiceCanvas.Unavailable)
        val before = stateChanges
        listener.onListen()
        // «Avvia o continua»: se l'app ascolta già e il Listener non dice niente, lo stato lo rimanda il modulo, così
        // la tastiera non torna a riposo dopo 1 s mentre l'app ascolta.
        if (stateChanges == before && state == FluidVoiceState.Listening) sendState()
      }
      FluidVoiceCommand.Stop -> listener.onStop()
      FluidVoiceCommand.Cancel -> listener.onCancel()
      FluidVoiceCommand.Settings -> {
        val revision = data?.getLong(FluidVoiceLinkContract.ExtraRevision, -1L) ?: -1L
        // § 6.1: in incognito niente segnale `settings`.
        if (!incognito && revision >= 0) listener.onSettingsChanged(revision)
      }
      FluidVoiceCommand.Canvas -> {
        // § 6.1: in incognito la tastiera è sempre coprente -> canvas = Unavailable.
        val next = if (incognito) FluidVoiceCanvas.Unavailable else FluidVoiceLinkContract.readCanvas(data)
        setCanvas(next)
      }
    }
    return true
  }

  /**
   * Una connessione d'input nuova del campo ([view] è la vista che riceve l'IME). [enabled] falso nei campi password e
   * speciali. La fiducia si prende adesso e vale per questa connessione; le connessioni di prima diventano mute.
   * Restituisce il numero della connessione. Lo chiama [FluidImeLink.onCreateInputConnection].
   */
  internal fun newConnection(view: View, enabled: Boolean, noPersonalizedLearning: Boolean): Int {
    bind(view, enabled, noPersonalizedLearning)
    connectionTrusted = enabled && FluidImeLinkTrust.isActiveImeTrusted(appContext)
    return generation
  }

  /** Il percorso senza connessione: [FluidImeLink.bind] su un `EditText`. */
  internal fun bindField(view: View, enabled: Boolean, noPersonalizedLearning: Boolean) {
    bind(view, enabled, noPersonalizedLearning)
    connectionTrusted = null
  }

  private fun bind(view: View, enabled: Boolean, noPersonalizedLearning: Boolean) {
    if (this.view !== view || !enabled) commandIncognito = false
    this.view = view
    this.enabled = enabled
    fieldNoLearning = noPersonalizedLearning
    generation += 1
    levelTrusted = null
    if (canvas.available) setCanvas(FluidVoiceCanvas.Unavailable)
    // Un campo che si apre non parte mai sotto le sessioni già date dal processo.
    if (state != FluidVoiceState.Listening && state != FluidVoiceState.Processing) session = maxOf(session, LastSession.get())
  }

  /** Il campo ha perso la tastiera. */
  internal fun unbindField(view: View) {
    if (this.view === view) {
      this.view = null
      enabled = false
      commandIncognito = false
      connectionTrusted = null
      levelTrusted = null
      generation += 1
      if (canvas.available) setCanvas(FluidVoiceCanvas.Unavailable)
    }
  }

  private fun setCanvas(next: FluidVoiceCanvas) {
    canvas = next
    listener.onCanvasChanged(next)
  }

  private fun sendState() {
    send(FluidVoiceLinkContract.State, FluidVoiceLinkContract.stateData(state, session, error), recheck = true)
  }

  /**
   * Manda alla tastiera, solo se è una tastiera Pampa affidabile: la connessione deve essere nata con lei, e lo `state`
   * ricontrolla l'IME attivo ogni volta (costa una lettura delle impostazioni e una chiamata al PackageManager); il
   * `level`, fino a 20 al secondo, una volta per connessione.
   */
  private fun send(action: String, data: Bundle, recheck: Boolean): Boolean {
    val target = view ?: return false
    if (!enabled || isScreenLocked() || connectionTrusted == false) return false
    val trusted = if (recheck) {
      FluidImeLinkTrust.isActiveImeTrusted(appContext).also { levelTrusted = it }
    } else {
      levelTrusted ?: FluidImeLinkTrust.isActiveImeTrusted(appContext).also { levelTrusted = it }
    }
    if (!trusted) return false
    val imm = appContext.getSystemService(InputMethodManager::class.java) ?: return false
    imm.sendAppPrivateCommand(target, action, data)
    return true
  }

  private fun isScreenLocked(): Boolean =
    runCatching { appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true }.getOrDefault(true)

  private companion object {
    /** L'ultimo numero di sessione dato nel processo (rilievo 6 della revisione). */
    val LastSession = AtomicInteger(0)
  }
}
