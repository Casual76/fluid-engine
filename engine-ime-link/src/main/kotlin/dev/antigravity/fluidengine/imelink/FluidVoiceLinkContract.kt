package dev.antigravity.fluidengine.imelink

import android.content.Context
import android.os.Bundle

/**
 * R38 · K-13 / K-14 · Il canale della dettatura in sincronia (§ 4 del contratto v1.1): i nomi, i dati, i tempi e le
 * etichette di accessibilità, in un posto solo. Il canale è quello dell'IME, legato al campo a fuoco: esiste solo
 * mentre quel campo è attivo.
 *
 * | verso | chiamata | azione | dati |
 * |---|---|---|---|
 * | tastiera → app | `InputConnection.performPrivateCommand` | [Query], [Listen] | [ExtraIncognito] `true`, solo in incognito |
 * | | | [Stop], [Cancel] | — |
 * | | | [Settings] | [ExtraRevision] (long) |
 * | | | [Canvas] (1.1) | [ExtraValue] `true` con [ExtraTop] e [ExtraBottom] (int, px), oppure [ExtraValue] `false` |
 * | app → tastiera | `InputMethodManager.sendAppPrivateCommand` | [State] | [ExtraValue] (stato), [ExtraSession] (int), [ExtraError] solo con `error` |
 * | | | [Level] | [ExtraValue] (float, da 0 a 1), [ExtraSession] |
 *
 * **Nel canale niente testo e niente dati dell'utente** (§ 6.3): solo comandi, stato, livello, numero di sessione,
 * codici di errore, `revision` e, con `canvas` (1.1), un sì o un no e due misure in px della finestra della tastiera.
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

  /** Tastiera → app (1.1): di chi è la zona dei tasti in dettatura (§ 4.4, P3). */
  const val Canvas: String = "dev.pampa.voice.canvas"

  /** App → tastiera: lo stato della dettatura dell'app. */
  const val State: String = "dev.pampa.voice.state"

  /** App → tastiera: il livello della voce, solo durante `listening`. */
  const val Level: String = "dev.pampa.voice.level"

  /** `Boolean`, solo `true` e solo in incognito, su [Query] e [Listen]. */
  const val ExtraIncognito: String = "incognito"

  /** `Long`, su [Settings]: cresce a ogni cambio delle impostazioni. */
  const val ExtraRevision: String = "revision"

  /** Su [State] lo stato ([FluidVoiceState.wire]); su [Level] il livello `Float` 0–1; su [Canvas] `Boolean`. */
  const val ExtraValue: String = "value"

  /** `Int`, su [Canvas] con `value: true`: px dal bordo alto della tastiera (`WindowInsets.ime`) al bordo alto della zona (altezza barra = tetto luce). */
  const val ExtraTop: String = "top"

  /** `Int`, su [Canvas] con `value: true`: px dal bordo basso dello schermo al bordo basso della zona. */
  const val ExtraBottom: String = "bottom"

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

  /**
   * Durante `listening`, se non arriva niente dall'app (né [State] né [Level]) per questo tempo la tastiera torna ai
   * tasti e mostra «L'app non risponde» (§ 4.4, 1.1). Durante `processing` non scade: resta sempre disponibile la ✕.
   */
  const val ListeningSilenceTimeoutMillis: Long = 10_000L

  /** Il comando della tastiera che corrisponde ad [action], o null se non è del canale o non si conosce. */
  fun commandOf(action: String?): FluidVoiceCommand? = FluidVoiceCommand.entries.firstOrNull { it.action == action }

  /**
   * I dati di un comando tastiera → app: `incognito: true` su [Query] e [Listen] in incognito, [ExtraRevision] su
   * [Settings], [canvasData] su [Canvas]. Per [Canvas] con misure usa [canvasData].
   */
  fun commandData(command: FluidVoiceCommand, incognito: Boolean = false, revision: Long? = null): Bundle? = when (command) {
    FluidVoiceCommand.Query, FluidVoiceCommand.Listen -> if (incognito) Bundle().apply { putBoolean(ExtraIncognito, true) } else null
    FluidVoiceCommand.Settings -> Bundle().apply { putLong(ExtraRevision, requireNotNull(revision) { "settings vuole la revision" }) }
    FluidVoiceCommand.Canvas -> canvasData(FluidVoiceCanvas.Unavailable)
    FluidVoiceCommand.Stop, FluidVoiceCommand.Cancel -> null
  }

  /** I dati di un [Canvas] (§ 4.4, 1.1): `value: true` con `top` e `bottom` (int, px), oppure `value: false`. */
  fun canvasData(canvas: FluidVoiceCanvas): Bundle = Bundle().apply {
    if (canvas.available) {
      putBoolean(ExtraValue, true)
      putInt(ExtraTop, canvas.topPx)
      putInt(ExtraBottom, canvas.bottomPx)
    } else {
      putBoolean(ExtraValue, false)
    }
  }

  /**
   * Legge i dati di [Canvas] (§ 4.4, 1.1). Un pacchetto mancante, falso o con misure assenti, negative o del tipo
   * sbagliato vale [FluidVoiceCanvas.Unavailable]. Nessun testo dell'utente passa o viene letto.
   */
  @Suppress("DEPRECATION") // Bundle.get controlla il tipo esatto senza coercizioni silenziose
  fun readCanvas(data: Bundle?): FluidVoiceCanvas {
    if (data == null || !data.getBoolean(ExtraValue, false)) return FluidVoiceCanvas.Unavailable
    if (!data.containsKey(ExtraTop) || !data.containsKey(ExtraBottom)) return FluidVoiceCanvas.Unavailable
    val top = (data.get(ExtraTop) as? Int) ?: return FluidVoiceCanvas.Unavailable
    val bottom = (data.get(ExtraBottom) as? Int) ?: return FluidVoiceCanvas.Unavailable
    if (top < 0 || bottom < 0) return FluidVoiceCanvas.Unavailable
    return FluidVoiceCanvas.available(top, bottom)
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

  /** TalkBack (P6, § 4.3): descrizione del pulsante «Fine» in dettatura («Fine: Aria sistema il testo»). */
  fun doneButtonDescription(context: Context): String = context.getString(R.string.fluid_ime_link_done_aria)

  /** TalkBack (P6, § 4.3): descrizione della ✕ in dettatura («Annulla la dettatura»). */
  fun cancelButtonDescription(context: Context): String = context.getString(R.string.fluid_ime_link_cancel_dictation)

  /** TalkBack (P6, § 4.4): azione del pulsante sulle parole dal vivo («inserire così com'è»). */
  fun liveTextCommitAction(context: Context): String = context.getString(R.string.fluid_ime_link_commit_live_text)
}

/**
 * R38 · K-14 · Il segnale `dev.pampa.voice.canvas` (§ 4.4 del contratto v1.1, P2/P3/P7): dice di chi è la zona dei
 * tasti durante `listening` e `processing`.
 *
 * - Con [available] vero: la tastiera toglie i tasti, lascia la zona trasparente e non toccabile e l'app ci disegna le
 *   parole dal vivo e riceve il tocco. [topPx] è la distanza in px dal bordo alto della tastiera (come lo vede l'app in
 *   `WindowInsets.ime`, anche animato) al bordo alto della zona (altezza della barra, e tetto della luce P7);
 *   [bottomPx] è la distanza in px dal bordo basso dello schermo al bordo basso della zona.
 * - Con [available] falso ([Unavailable]): la tastiera è coprente (o fluttuante, a una mano, divisa, o in incognito, o
 *   non conosce la 1.1). L'app mostra le parole nella sua pagina sopra la tastiera, e il fascio lo disegna la tastiera
 *   (P4).
 *
 * Anche con [available] vero, l'app fa come con [Unavailable] se la sua finestra non copre tutta la zona (multi-finestra,
 * finestra libera, pop-up non a schermo intero): usa [effectiveForWindow] o [zoneInWindow].
 */
class FluidVoiceCanvas private constructor(
  val available: Boolean,
  val topPx: Int,
  val bottomPx: Int,
) {
  /** Intervallo verticale in px `[topPx, bottomPx)` della zona dei tasti. */
  data class Zone(val topPx: Int, val bottomPx: Int) {
    /** Altezza della zona in px. */
    val heightPx: Int get() = bottomPx - topPx
  }

  override fun equals(other: Any?): Boolean =
    other is FluidVoiceCanvas && available == other.available && topPx == other.topPx && bottomPx == other.bottomPx

  override fun hashCode(): Int = (available.hashCode() * 31 + topPx) * 31 + bottomPx

  override fun toString(): String = "FluidVoiceCanvas(available=$available, topPx=$topPx, bottomPx=$bottomPx)"

  /**
   * La zona in coordinate dello schermo (`0..screenHeightPx`), dato l'inset basso della tastiera [imeBottomPx] (da
   * `WindowInsets.ime` animato). `null` se [available] è falso o la zona è vuota / tastiera chiusa.
   */
  fun zoneInScreen(screenHeightPx: Int, imeBottomPx: Int): Zone? {
    if (!available || screenHeightPx <= 0 || imeBottomPx <= 0) return null
    val keyboardTop = screenHeightPx - imeBottomPx
    val zoneTop = keyboardTop + topPx
    val zoneBottom = screenHeightPx - bottomPx
    if (zoneTop < 0 || zoneBottom <= zoneTop || zoneBottom > screenHeightPx) return null
    return Zone(zoneTop, zoneBottom)
  }

  /**
   * P7 (§ 3.6): la quota in px dall'alto dello schermo a cui fermare il fascio dell'app (`FluidDictationGlow` `ceiling`)
   * perché non entri nella barra della tastiera: coincide col bordo alto della zona (`keyboardTop + topPx`). `null` se
   * la zona non è attiva.
   */
  fun glowCeilingInScreen(screenHeightPx: Int, imeBottomPx: Int): Int? =
    zoneInScreen(screenHeightPx, imeBottomPx)?.topPx

  /**
   * La finestra dell'app (`windowLeftPx..windowRightPx`, `windowTopPx..windowBottomPx` in coordinate schermo) copre
   * per intero la zona dei tasti (§ 4.4)? Falso in multi-finestra, finestra libera, pop-up stretto o non edge-to-edge.
   */
  fun isCoveredBy(
    windowLeftPx: Int,
    windowTopPx: Int,
    windowRightPx: Int,
    windowBottomPx: Int,
    screenWidthPx: Int,
    screenHeightPx: Int,
    imeBottomPx: Int,
  ): Boolean {
    if (screenWidthPx <= 0) return false
    val zone = zoneInScreen(screenHeightPx, imeBottomPx) ?: return false
    return windowLeftPx <= 0 && windowRightPx >= screenWidthPx && windowTopPx <= zone.topPx && windowBottomPx >= zone.bottomPx
  }

  /**
   * Questo segnale se la finestra dell'app copre tutta la zona, altrimenti [Unavailable] (§ 4.4: l'app fa come con
   * `false` anche se la tastiera aveva mandato `true`).
   */
  fun effectiveForWindow(
    windowLeftPx: Int,
    windowTopPx: Int,
    windowRightPx: Int,
    windowBottomPx: Int,
    screenWidthPx: Int,
    screenHeightPx: Int,
    imeBottomPx: Int,
  ): FluidVoiceCanvas = if (
    isCoveredBy(windowLeftPx, windowTopPx, windowRightPx, windowBottomPx, screenWidthPx, screenHeightPx, imeBottomPx)
  ) this else Unavailable

  /**
   * La zona in coordinate locali della finestra dell'app (`0..windowHeight`), solo se la finestra la copre tutta;
   * altrimenti `null`. Utile anche per posizionare le parole e passare `ceiling` in una finestra ancorata in basso.
   */
  fun zoneInWindow(
    windowLeftPx: Int,
    windowTopPx: Int,
    windowRightPx: Int,
    windowBottomPx: Int,
    screenWidthPx: Int,
    screenHeightPx: Int,
    imeBottomPx: Int,
  ): Zone? {
    if (!isCoveredBy(windowLeftPx, windowTopPx, windowRightPx, windowBottomPx, screenWidthPx, screenHeightPx, imeBottomPx)) return null
    val zone = zoneInScreen(screenHeightPx, imeBottomPx) ?: return null
    return Zone(zone.topPx - windowTopPx, zone.bottomPx - windowTopPx)
  }

  companion object {
    /** La tastiera è coprente o la zona non è dell'app (`value: false`, o nessuna tastiera 1.1). */
    val Unavailable: FluidVoiceCanvas = FluidVoiceCanvas(available = false, topPx = 0, bottomPx = 0)

    /** La zona dei tasti è dell'app (`value: true`), con [topPx] e [bottomPx] non negativi. */
    fun available(topPx: Int, bottomPx: Int): FluidVoiceCanvas {
      require(topPx >= 0 && bottomPx >= 0) { "canvas: top e bottom devono essere >= 0" }
      return FluidVoiceCanvas(available = true, topPx = topPx, bottomPx = bottomPx)
    }
  }
}

/** I comandi che la tastiera manda all'app (§ 4.2). */
enum class FluidVoiceCommand(val action: String) {
  Query(FluidVoiceLinkContract.Query),
  Listen(FluidVoiceLinkContract.Listen),
  Stop(FluidVoiceLinkContract.Stop),
  Cancel(FluidVoiceLinkContract.Cancel),
  Settings(FluidVoiceLinkContract.Settings),
  Canvas(FluidVoiceLinkContract.Canvas),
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
   * scende a riposo da solo; se non arriva niente (né `state` né `level`) per 10 s la tastiera torna ai tasti (§ 4.4).
   * Quando arriva, la tastiera chiude la sua composizione e mette in pausa suggerimenti e correzione.
   */
  Listening("listening"),

  /** L'ascolto è chiuso e l'app sta trascrivendo o scrivendo. Suggerimenti e correzione ancora in pausa. */
  Processing("processing"),

  /**
   * L'app ha scritto il testo nel suo campo. La tastiera torna ai tasti e riparte dal cursore nuovo.
   * Il passaggio diretto da [Listening] (o [Processing]) a [Done] senza passare da [Processing] è normale (1.1, P5:
   * l'utente ha toccato le parole dal vivo per inserirle così come sono).
   */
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
