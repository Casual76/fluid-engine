package dev.antigravity.fluidengine.imelink

import android.os.Bundle
import android.os.SystemClock
import android.view.inputmethod.InputConnection

/**
 * R38 · K-13 / K-14 · La sessione unica della dettatura, **lato tastiera** (§ 4.2, § 4.3 e § 4.4 del contratto v1.1).
 * Una per campo con `dev.pampa.voice=1`, quando [FluidImeLinkKeyboard.Decision.voiceSession] lo permette. Il microfono
 * è dell'app: la tastiera in quel campo non apre mai `AudioRecord` né un riconoscitore suo.
 *
 * Il filo:
 * - [start] all'inizio del campo: manda `query` (e, con l'overload 1.1, subito dopo `canvas`); l'app risponde con lo
 *   stato (se sta già ascoltando, il fascio subito);
 * - [sendCanvas] a ogni cambio che incide sulla zona dei tasti (incognito, trasparenza, contrasto, interruttore,
 *   altezza, rotazione, disposizione);
 * - [listen], [stop], [cancel] dal tasto microfono / barra; [settingsChanged] quando le impostazioni cambiano a campo
 *   aperto. **La ✕ ([cancel]) rimette subito i tasti** lato tastiera (stato [FluidVoiceState.Idle]) senza aspettare la
 *   risposta dell'app, poi manda `cancel` (§ 4.4);
 * - [onAppPrivateCommand] da `InputMethodService.onAppPrivateCommand`: legge `state` e `level`, ignora le sessioni
 *   vecchie (tiene l'ultima vista); il passaggio diretto da `listening` (o `processing`) a `done` è normale (P5);
 * - [tick] quando scade [nextDeadline]: **dopo un `listen` senza `state` entro 1 s** torna a riposo con
 *   [appNotResponding] («L'app non risponde», senza aprire un microfono proprio), tranne se l'ultimo stato è già
 *   `listening`; **durante `listening` senza `level` per 500 ms** il fascio scende a riposo ([level] 0); **durante
 *   `listening` senza alcun messaggio dell'app (né `state` né `level`) per 10 s** la tastiera torna ai tasti con
 *   [appNotResponding] (§ 4.4). Durante `processing` il timeout dei 10 s non scatta: resta disponibile la ✕;
 * - [end] quando il campo perde il fuoco: la sessione si dimentica. Se la tastiera si chiude non manda niente.
 *
 * Mentre l'app scrive, quando arriva `listening`, [onAppPrivateCommand] risponde [Outcome.StartedListening]: la
 * tastiera chiude la sua composizione (`finishComposingText`) e mette in pausa suggerimenti e correzione
 * ([suggestionsPaused]) fino a `done`, `idle` o `error`.
 *
 * **TalkBack (P6, § 4.3):** mentre [appAnnouncesState] è vero gli stati li annuncia solo l'app; la tastiera non li
 * ripete, e usa le etichette di [FluidVoiceLinkContract.doneButtonDescription] e
 * [FluidVoiceLinkContract.cancelButtonDescription].
 *
 * Il livello non si salva mai (§ 6.4). Tutto dal thread principale della tastiera.
 *
 * @param clock l'orologio dei tempi limite, in millisecondi monotoni.
 */
class FluidVoiceKeyboardSession(private val clock: () -> Long = { SystemClock.uptimeMillis() }) {

  /** Cosa ha fatto un messaggio dell'app. */
  enum class Outcome {
    /** Ignorato: non del canale, sessione vecchia, valore sbagliato, o nessuna sessione aperta. */
    Ignored,

    /** Lo stato o il livello sono cambiati: ridisegna. */
    Updated,

    /** È arrivato `listening`: chiudi la composizione (`finishComposingText`) e metti in pausa i suggerimenti. */
    StartedListening,
  }

  /** La sessione è aperta (dopo [start], prima di [end]). */
  var active: Boolean = false
    private set

  /** I comandi di questo campo portano `incognito: true`. */
  var incognito: Boolean = false
    private set

  /** Lo stato da mostrare. */
  var state: FluidVoiceState = FluidVoiceState.Idle
    private set

  /** Il codice dell'ultimo `error`, solo mentre [state] è [FluidVoiceState.Error]. */
  var error: FluidVoiceError? = null
    private set

  /** L'ultima sessione vista; -1 prima del primo `state`. */
  var session: Int = -1
    private set

  /** L'app non ha risposto (dopo 1 s da `listen` o dopo 10 s di silenzio in `listening`): «L'app non risponde». */
  var appNotResponding: Boolean = false
    private set

  /** L'ultimo segnale `canvas` mandato all'app in questo campo (§ 4.4, 1.1). */
  var canvas: FluidVoiceCanvas = FluidVoiceCanvas.Unavailable
    private set

  private var rawLevel = 0f
  private var lastLevelAt: Long? = null
  private var listeningSince = 0L
  private var lastAppActivityAt = 0L
  private var listenDeadline: Long? = null
  private var levelResting = true
  private var dismissedSession = -1

  /** Il livello per il fascio, da 0 a 1: 0 fuori da `listening` e dopo 500 ms senza `level`. */
  val level: Float get() = if (state == FluidVoiceState.Listening && !levelResting) rawLevel else 0f

  /** Suggerimenti e correzione in pausa: l'app sta scrivendo nel campo. */
  val suggestionsPaused: Boolean get() = active && (state == FluidVoiceState.Listening || state == FluidVoiceState.Processing)

  /**
   * P2 (§ 4.4): in dettatura la zona dei tasti è trasparente e lascia passare il tocco all'app (la zona toccabile della
   * tastiera resta sui soli pulsanti «Fine» e ✕).
   */
  val appOwnsKeyZone: Boolean get() = active && canvas.available && (state == FluidVoiceState.Listening || state == FluidVoiceState.Processing)

  /**
   * P4 (§ 3.6): in dettatura il fascio (`FluidDictationGlow`) lo disegna la tastiera col [level] ricevuto dall'app
   * (vero quando `canvas` è falso: tastiera coprente, incognito, fluttuante/una mano/divisa o `glowBy:keyboard`).
   */
  val keyboardDrawsGlow: Boolean get() = active && !canvas.available && (state == FluidVoiceState.Listening || state == FluidVoiceState.Processing)

  /** P6 (§ 4.3): in sessione unica gli stati TalkBack li annuncia solo l'app; la tastiera non li ripete. */
  val appAnnouncesState: Boolean get() = active

  /** Il campo si apre: la sessione riparte da capo e manda `query` su [connection]. */
  fun start(connection: InputConnection?, incognito: Boolean): Boolean {
    reset()
    active = true
    this.incognito = incognito
    return send(connection, FluidVoiceCommand.Query)
  }

  /**
   * Il campo si apre (1.1, § 4.4): manda `query` e subito dopo `canvas` su [connection].
   * In incognito `canvas` viene forzato a [FluidVoiceCanvas.Unavailable] (§ 6.1).
   */
  fun start(connection: InputConnection?, incognito: Boolean, canvas: FluidVoiceCanvas): Boolean {
    val queried = start(connection, incognito)
    val effective = if (incognito) FluidVoiceCanvas.Unavailable else canvas
    val sentCanvas = sendCanvas(connection, effective)
    return queried && sentCanvas
  }

  /**
   * Manda `dev.pampa.voice.canvas` su [connection] (§ 4.4, 1.1) e aggiorna [canvas].
   * In incognito forza sempre [FluidVoiceCanvas.Unavailable] (§ 6.1).
   */
  fun sendCanvas(connection: InputConnection?, canvas: FluidVoiceCanvas): Boolean {
    if (!active) return false
    val effective = if (incognito) FluidVoiceCanvas.Unavailable else canvas
    this.canvas = effective
    connection ?: return false
    return connection.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(effective))
  }

  /** Il tasto microfono: avvia o continua l'ascolto dell'app. Se lo `state` non arriva entro 1 s, [tick] torna a riposo. */
  fun listen(connection: InputConnection?): Boolean {
    if (!active) return false
    val sent = send(connection, FluidVoiceCommand.Listen)
    if (sent) {
      dismissedSession = -1
      listenDeadline = clock() + FluidVoiceLinkContract.ListenReplyTimeoutMillis
    }
    return sent
  }

  /** Chiudi e scrivi. */
  fun stop(connection: InputConnection?): Boolean = active && send(connection, FluidVoiceCommand.Stop)

  /**
   * Butta via (✕ «Annulla», § 4.4, 1.1): **rimette subito i tasti** e la zona toccabile intera lato tastiera
   * (`state = Idle`, `suggestionsPaused = false`, `appOwnsKeyZone = false`), senza aspettare la risposta dell'app, e
   * poi manda `cancel`.
   */
  fun cancel(connection: InputConnection?): Boolean {
    if (!active) return false
    if (session >= 0) dismissedSession = session
    state = FluidVoiceState.Idle
    error = null
    listenDeadline = null
    appNotResponding = false
    rawLevel = 0f
    lastLevelAt = null
    levelResting = true
    return send(connection, FluidVoiceCommand.Cancel)
  }

  /**
   * Le impostazioni della voce sono cambiate (o il campo è appena partito): manda `settings` con [revision]. Mai in
   * incognito, e solo se [FluidImeLinkKeyboard.Decision.settingsSignal] lo permette (lo controlla chi chiama).
   */
  fun settingsChanged(connection: InputConnection?, revision: Long): Boolean =
    active && !incognito && send(connection, FluidVoiceCommand.Settings, revision)

  /** Un messaggio dell'app, da `InputMethodService.onAppPrivateCommand`. */
  fun onAppPrivateCommand(action: String?, data: Bundle?): Outcome {
    if (!active || data == null) return Outcome.Ignored
    if (!data.containsKey(FluidVoiceLinkContract.ExtraSession)) return Outcome.Ignored
    val messageSession = data.getInt(FluidVoiceLinkContract.ExtraSession)
    return when (action) {
      FluidVoiceLinkContract.State -> onState(messageSession, data)
      FluidVoiceLinkContract.Level -> onLevel(messageSession, data)
      else -> Outcome.Ignored
    }
  }

  /** Il prossimo istante (stesso orologio di `clock`) in cui chiamare [tick], o null se non c'è niente che scade. */
  fun nextDeadline(): Long? {
    if (!active) return null
    val listen = listenDeadline
    val levelSilence = if (state == FluidVoiceState.Listening && !levelResting) (lastLevelAt ?: listeningSince) + FluidVoiceLinkContract.LevelSilenceMillis else null
    val appSilence = if (state == FluidVoiceState.Listening) lastAppActivityAt + FluidVoiceLinkContract.ListeningSilenceTimeoutMillis else null
    return listOfNotNull(listen, levelSilence, appSilence).minOrNull()
  }

  /** Applica i tempi limite. Vero se qualcosa è cambiato (ridisegna). */
  fun tick(): Boolean {
    if (!active) return false
    val now = clock()
    var changed = false
    val deadline = listenDeadline
    if (deadline != null && now >= deadline && state == FluidVoiceState.Listening) {
      // L'ultimo stato dell'app dice che ascolta già: il `listen` era un «continua», e l'app non sta morta. Niente
      // riposo e niente «L'app non risponde»; il fascio resta legato ai `level` (500 ms) e al tetto dei 10 s.
      listenDeadline = null
    } else if (deadline != null && now >= deadline) {
      listenDeadline = null
      state = FluidVoiceState.Idle
      error = null
      appNotResponding = true
      rawLevel = 0f
      levelResting = true
      changed = true
    }
    if (state == FluidVoiceState.Listening && now - lastAppActivityAt >= FluidVoiceLinkContract.ListeningSilenceTimeoutMillis) {
      // § 4.4 (1.1): 10 s di silenzio dell'app (né state né level) durante listening -> ritorno automatico ai tasti.
      if (session >= 0) dismissedSession = session
      listenDeadline = null
      state = FluidVoiceState.Idle
      error = null
      appNotResponding = true
      rawLevel = 0f
      lastLevelAt = null
      levelResting = true
      return true
    }
    if (state == FluidVoiceState.Listening && !levelResting) {
      val last = lastLevelAt ?: listeningSince
      if (now - last >= FluidVoiceLinkContract.LevelSilenceMillis) {
        levelResting = true
        changed = true
      }
    }
    return changed
  }

  /** Il campo ha perso il fuoco: la sessione si dimentica. */
  fun end() {
    reset()
  }

  private fun onState(messageSession: Int, data: Bundle): Outcome {
    if (messageSession < session) return Outcome.Ignored
    val newState = FluidVoiceState.of(data.getString(FluidVoiceLinkContract.ExtraValue)) ?: return Outcome.Ignored
    if (messageSession == dismissedSession &&
      (newState == FluidVoiceState.Listening || newState == FluidVoiceState.Processing)
    ) {
      return Outcome.Ignored
    }
    if (messageSession > dismissedSession) dismissedSession = -1
    val wasListening = state == FluidVoiceState.Listening
    session = messageSession
    listenDeadline = null
    appNotResponding = false
    state = newState
    error = if (newState == FluidVoiceState.Error) FluidVoiceError.of(data.getString(FluidVoiceLinkContract.ExtraError)) else null
    if (newState == FluidVoiceState.Listening) {
      val now = clock()
      lastAppActivityAt = now
      if (!wasListening) {
        listeningSince = now
        lastLevelAt = null
        rawLevel = 0f
        levelResting = false
        return Outcome.StartedListening
      }
    } else {
      rawLevel = 0f
      lastLevelAt = null
      levelResting = true
    }
    return Outcome.Updated
  }

  @Suppress("DEPRECATION") // Bundle.get: il livello può arrivare Float (il modulo) o Double (un'app che lo scrive da sé)
  private fun onLevel(messageSession: Int, data: Bundle): Outcome {
    if (messageSession != session || state != FluidVoiceState.Listening) return Outcome.Ignored
    val value = (data.get(FluidVoiceLinkContract.ExtraValue) as? Number)?.toFloat() ?: return Outcome.Ignored
    if (value.isNaN()) return Outcome.Ignored
    val now = clock()
    rawLevel = value.coerceIn(0f, 1f)
    lastLevelAt = now
    lastAppActivityAt = now
    levelResting = false
    return Outcome.Updated
  }

  private fun send(connection: InputConnection?, command: FluidVoiceCommand, revision: Long? = null): Boolean {
    connection ?: return false
    val data = FluidVoiceLinkContract.commandData(command, incognito, revision)
    return connection.performPrivateCommand(command.action, data)
  }

  private fun reset() {
    active = false
    incognito = false
    state = FluidVoiceState.Idle
    error = null
    session = -1
    appNotResponding = false
    canvas = FluidVoiceCanvas.Unavailable
    rawLevel = 0f
    lastLevelAt = null
    listeningSince = 0L
    lastAppActivityAt = 0L
    listenDeadline = null
    levelResting = true
    dismissedSession = -1
  }
}
