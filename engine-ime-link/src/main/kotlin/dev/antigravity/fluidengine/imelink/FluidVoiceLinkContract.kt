package dev.antigravity.fluidengine.imelink

import android.os.Bundle

/**
 * R38 · K-13 · Il canale della dettatura in sincronia (§ 4 del contratto v1): i nomi, i dati e i tempi, in un posto
 * solo. Il canale è quello dell'IME, legato al campo a fuoco: esiste solo mentre quel campo è attivo.
 *
 * | verso | chiamata | azione | dati |
 * |---|---|---|---|
 * | tastiera → app | `InputConnection.performPrivateCommand` | [Query], [Listen] | [ExtraIncognito] `true`, solo in incognito |
 * | | | [Stop], [Cancel] | — |
 * | | | [Settings] | [ExtraRevision] (long) |
 * | app → tastiera | `InputMethodManager.sendAppPrivateCommand` | [State] | [ExtraValue] (stato), [ExtraSession] (int), [ExtraError] solo con `error` |
 * | | | [Level] | [ExtraValue] (float, da 0 a 1), [ExtraSession] |
 *
 * **Nel canale niente testo e niente dati dell'utente** (§ 6.3): solo comandi, stato, livello, numero di sessione,
 * codici di errore e `revision`.
 */
object FluidVoiceLinkContract {

  /** Il gettone del campo con una dettatura sua che vuole la sessione unica. */
  const val Token: String = "dev.pampa.voice=1"

  /** Il nome del gettone con l'uguale: un `dev.pampa.voice=2` è un gettone che la v1 non conosce. */
  const val TokenPrefix: String = "dev.pampa.voice="

  /** Il prefisso di tutte le azioni del canale. */
  const val ActionPrefix: String = "dev.pampa.voice."

  /** Tastiera → app: «a che punto sei?», all'inizio del campo. L'app risponde con [State]. */
  const val Query: String = "dev.pampa.voice.query"

  /** Tastiera → app: avvia o continua l'ascolto. */
  const val Listen: String = "dev.pampa.voice.listen"

  /** Tastiera → app: chiudi e scrivi quello che è stato detto. */
  const val Stop: String = "dev.pampa.voice.stop"

  /** Tastiera → app: butta via. */
  const val Cancel: String = "dev.pampa.voice.cancel"

  /** Tastiera → app: le impostazioni della voce sono cambiate (§ 5); rileggi dal provider se [ExtraRevision] è nuova. */
  const val Settings: String = "dev.pampa.voice.settings"

  /** App → tastiera: lo stato della dettatura dell'app. */
  const val State: String = "dev.pampa.voice.state"

  /** App → tastiera: il livello della voce, solo durante `listening`. */
  const val Level: String = "dev.pampa.voice.level"

  /** `Boolean`, solo `true` e solo in incognito, su [Query] e [Listen]. */
  const val ExtraIncognito: String = "incognito"

  /** `Long`, su [Settings]: cresce a ogni cambio delle impostazioni. */
  const val ExtraRevision: String = "revision"

  /** Su [State] lo stato ([FluidVoiceState.wire]); su [Level] il livello, `Float` da 0 a 1. */
  const val ExtraValue: String = "value"

  /** `Int`: il numero della sessione d'ascolto, che cresce a ogni ascolto nuovo. */
  const val ExtraSession: String = "session"

  /** Su [State] con `error`: il codice ([FluidVoiceError.wire]). */
  const val ExtraError: String = "error"

  /** Al più 20 livelli al secondo (§ 4.2): il fascio ha attacco e rilascio suoi, 15–20 bastano. */
  const val MaxLevelsPerSecond: Int = 20

  /** L'intervallo minimo fra due [Level] che l'aiuto dell'app lascia partire: 1000 / [MaxLevelsPerSecond]. */
  const val MinLevelIntervalMillis: Long = 1000L / MaxLevelsPerSecond

  /** Dopo un [Listen], se non arriva uno [State] entro questo tempo la tastiera torna a riposo: «L'app non risponde». */
  const val ListenReplyTimeoutMillis: Long = 1_000L

  /** Durante `listening`, se non arriva un [Level] per questo tempo il fascio scende a riposo da solo. */
  const val LevelSilenceMillis: Long = 500L

  /** Il comando della tastiera che corrisponde ad [action], o null se non è del canale o non si conosce. */
  fun commandOf(action: String?): FluidVoiceCommand? = FluidVoiceCommand.entries.firstOrNull { it.action == action }

  /** I dati di un comando tastiera → app: solo `incognito: true` su [Query] e [Listen] in incognito, [ExtraRevision] su [Settings]. */
  fun commandData(command: FluidVoiceCommand, incognito: Boolean = false, revision: Long? = null): Bundle? = when (command) {
    FluidVoiceCommand.Query, FluidVoiceCommand.Listen -> if (incognito) Bundle().apply { putBoolean(ExtraIncognito, true) } else null
    FluidVoiceCommand.Settings -> Bundle().apply { putLong(ExtraRevision, requireNotNull(revision) { "settings vuole la revision" }) }
    FluidVoiceCommand.Stop, FluidVoiceCommand.Cancel -> null
  }

  /** I dati di uno [State]. [error] c'è solo con [FluidVoiceState.Error]. */
  fun stateData(state: FluidVoiceState, session: Int, error: FluidVoiceError? = null): Bundle = Bundle().apply {
    putString(ExtraValue, state.wire)
    putInt(ExtraSession, session)
    if (state == FluidVoiceState.Error) putString(ExtraError, (error ?: FluidVoiceError.Unavailable).wire)
  }

  /** I dati di un [Level], col livello stretto fra 0 e 1. */
  fun levelData(level: Float, session: Int): Bundle = Bundle().apply {
    putFloat(ExtraValue, level.coerceIn(0f, 1f))
    putInt(ExtraSession, session)
  }
}

/** I comandi che la tastiera manda all'app (§ 4.2). */
enum class FluidVoiceCommand(val action: String) {
  Query(FluidVoiceLinkContract.Query),
  Listen(FluidVoiceLinkContract.Listen),
  Stop(FluidVoiceLinkContract.Stop),
  Cancel(FluidVoiceLinkContract.Cancel),
  Settings(FluidVoiceLinkContract.Settings),
}

/**
 * Gli stati della dettatura (§ 4.2), gli stessi della dettatura della tastiera (K-01), descritti qui una volta sola.
 * Lo stato è **uno solo** fra app e tastiera: chi possiede il microfono (l'app) lo decide, la tastiera lo mostra.
 * Suoni e vibrazioni restano quelli della dettatura della tastiera: in una sessione unica li fa e li annuncia (TalkBack)
 * solo chi possiede il microfono, cioè l'app; la tastiera non li ripete (§ 4.3).
 */
enum class FluidVoiceState(val wire: String) {
  /** A riposo: nessun ascolto. È lo stato d'inizio di ogni campo. */
  Idle("idle"),

  /**
   * L'app ascolta. Arrivano i [FluidVoiceLinkContract.Level] (al più 20 al secondo); se tacciono per 500 ms il fascio
   * scende a riposo da solo. Quando arriva, la tastiera chiude la sua composizione e mette in pausa suggerimenti e
   * correzione.
   */
  Listening("listening"),

  /** L'ascolto è chiuso e l'app sta trascrivendo o scrivendo. Suggerimenti e correzione ancora in pausa. */
  Processing("processing"),

  /** L'app ha scritto il testo nel suo campo. La tastiera riparte dal cursore nuovo. */
  Done("done"),

  /** Qualcosa è andato storto: il codice è in [FluidVoiceLinkContract.ExtraError]. La tastiera mostra una frase sua. */
  Error("error");

  companion object {
    /** Lo stato di [wire], o null se non si conosce. */
    fun of(wire: String?): FluidVoiceState? = entries.firstOrNull { it.wire == wire }
  }
}

/** I codici di errore di uno stato `error` (§ 4.2). La tastiera mostra una frase breve sua per ognuno. */
enum class FluidVoiceError(val wire: String) {
  /** Il permesso del microfono dell'app manca. */
  MicDenied("mic_denied"),

  /** Il microfono è occupato (una chiamata, un'altra app). */
  Busy("busy"),

  /** La rete non c'è o il servizio di trascrizione non risponde. */
  Network("network"),

  /** Non è stato detto niente. */
  NoSpeech("no_speech"),

  /** La dettatura ha superato la durata massima dell'app. */
  TooLong("too_long"),

  /** La dettatura non c'è (servizio non configurato, o un codice che questa versione non conosce). */
  Unavailable("unavailable");

  companion object {
    /** Il codice di [wire]; un codice sconosciuto vale [Unavailable]. */
    fun of(wire: String?): FluidVoiceError = entries.firstOrNull { it.wire == wire } ?: Unavailable
  }
}
