package dev.antigravity.fluidengine.imelink

import android.os.Bundle
import android.os.SystemClock
import android.view.inputmethod.InputConnection

/**
 * R38 · K-13 · La sessione unica della dettatura, **lato tastiera** (§ 4.2 e § 4.3 del contratto v1). Una per campo
 * con `dev.pampa.voice=1`, quando [FluidImeLinkKeyboard.Decision.voiceSession] lo permette. Il microfono è dell'app:
 * la tastiera in quel campo non apre mai `AudioRecord` né un riconoscitore suo.
 *
 * Il filo:
 * - [start] all'inizio del campo: manda `query`; l'app risponde con lo stato (se sta già ascoltando, il fascio subito);
 * - [listen], [stop], [cancel] dal tasto microfono; [settingsChanged] quando le impostazioni cambiano a campo aperto;
 * - [onAppPrivateCommand] da `InputMethodService.onAppPrivateCommand`: legge `state` e `level`, ignora le sessioni
 *   vecchie (tiene l'ultima vista);
 * - [tick] quando scade [nextDeadline]: **dopo un `listen` senza `state` entro 1 s** torna a riposo con
 *   [appNotResponding] (la tastiera mostra «L'app non risponde» e non apre un microfono suo), **tranne se l'ultimo
 *   stato dell'app è `listening`**: allora il `listen` era un «continua» e l'app ascolta già; **durante `listening`
 *   senza `level` per 500 ms** il fascio scende a riposo ([level] 0), e torna su al prossimo `level`;
 * - [end] quando il campo perde il fuoco: la sessione si dimentica. Se la tastiera si chiude non manda niente.
 *
 * Mentre l'app scrive, quando arriva `listening`, [onAppPrivateCommand] risponde [Outcome.StartedListening]: la
 * tastiera chiude la sua composizione (`finishComposingText`) e mette in pausa suggerimenti e correzione
 * ([suggestionsPaused]) fino a `done`, `idle` o `error`.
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

  /** Dopo un `listen` l'app non ha risposto entro 1 s: «L'app non risponde». Si spegne al prossimo `state`. */
  var appNotResponding: Boolean = false
    private set

  private var rawLevel = 0f
  private var lastLevelAt: Long? = null
  private var listeningSince = 0L
  private var listenDeadline: Long? = null
  private var levelResting = true

  /** Il livello per il fascio, da 0 a 1: 0 fuori da `listening` e dopo 500 ms senza `level`. */
  val level: Float get() = if (state == FluidVoiceState.Listening && !levelResting) rawLevel else 0f

  /** Suggerimenti e correzione in pausa: l'app sta scrivendo nel campo. */
  val suggestionsPaused: Boolean get() = active && (state == FluidVoiceState.Listening || state == FluidVoiceState.Processing)

  /** Il campo si apre: la sessione riparte da capo e manda `query` su [connection]. */
  fun start(connection: InputConnection?, incognito: Boolean): Boolean {
    reset()
    active = true
    this.incognito = incognito
    return send(connection, FluidVoiceCommand.Query)
  }

  /** Il tasto microfono: avvia o continua l'ascolto dell'app. Se lo `state` non arriva entro 1 s, [tick] torna a riposo. */
  fun listen(connection: InputConnection?): Boolean {
    if (!active) return false
    val sent = send(connection, FluidVoiceCommand.Listen)
    if (sent) listenDeadline = clock() + FluidVoiceLinkContract.ListenReplyTimeoutMillis
    return sent
  }

  /** Chiudi e scrivi. */
  fun stop(connection: InputConnection?): Boolean = active && send(connection, FluidVoiceCommand.Stop)

  /** Butta via. */
  fun cancel(connection: InputConnection?): Boolean = active && send(connection, FluidVoiceCommand.Cancel)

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
    val listen = listenDeadline
    val silence = if (state == FluidVoiceState.Listening && !levelResting) (lastLevelAt ?: listeningSince) + FluidVoiceLinkContract.LevelSilenceMillis else null
    return listOfNotNull(listen, silence).minOrNull()
  }

  /** Applica i tempi limite. Vero se qualcosa è cambiato (ridisegna). */
  fun tick(): Boolean {
    if (!active) return false
    val now = clock()
    var changed = false
    val deadline = listenDeadline
    if (deadline != null && now >= deadline && state == FluidVoiceState.Listening) {
      // L'ultimo stato dell'app dice che ascolta già: il `listen` era un «continua», e l'app non sta morta. Niente
      // riposo e niente «L'app non risponde»; il fascio resta legato ai `level` (500 ms).
      listenDeadline = null
    } else if (deadline != null && now >= deadline) {
      listenDeadline = null
      state = FluidVoiceState.Idle
      error = null
      appNotResponding = true
      levelResting = true
      changed = true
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
    val wasListening = state == FluidVoiceState.Listening
    session = messageSession
    listenDeadline = null
    appNotResponding = false
    state = newState
    error = if (newState == FluidVoiceState.Error) FluidVoiceError.of(data.getString(FluidVoiceLinkContract.ExtraError)) else null
    if (newState == FluidVoiceState.Listening) {
      if (!wasListening) {
        listeningSince = clock()
        lastLevelAt = null
        rawLevel = 0f
        levelResting = false
        return Outcome.StartedListening
      }
    } else {
      rawLevel = 0f
      levelResting = true
    }
    return Outcome.Updated
  }

  @Suppress("DEPRECATION") // Bundle.get: il livello può arrivare Float (il modulo) o Double (un'app che lo scrive da sé)
  private fun onLevel(messageSession: Int, data: Bundle): Outcome {
    if (messageSession != session || state != FluidVoiceState.Listening) return Outcome.Ignored
    val value = (data.get(FluidVoiceLinkContract.ExtraValue) as? Number)?.toFloat() ?: return Outcome.Ignored
    if (value.isNaN()) return Outcome.Ignored
    rawLevel = value.coerceIn(0f, 1f)
    lastLevelAt = clock()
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
    rawLevel = 0f
    lastLevelAt = null
    listeningSince = 0L
    listenDeadline = null
    levelResting = true
  }
}
