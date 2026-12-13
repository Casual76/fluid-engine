<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/ime-link.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-ime-link

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ime-link/imelink/FluidImeLink.kt`

- `class FluidImeLink(context: Context, look: FluidKeyboardLook? = null, val voice: FluidVoiceLink? = null, noPersonalizedLearning: Boolean = false)` — R38 · K-13 · Il collegamento di **un campo** dell'app con la Fluid Keyboard: l'aspetto ([look]), la dettatura in sincronia ([voice]) e il segnale «non imparare» ([noPersonalizedLearning]). Scrive `EditorInfo.privateImeOptions` col modulo (nessuno la scrive a mano), riceve i comandi della tastiera e, se l'aspetto cambia mentre il campo è aperto, **fa ripartire il campo da sé** (§ 3.4: va bene per un cambio di stato de…
  - `var look: FluidKeyboardLook?` — L'aspetto chiesto alla tastiera; null per la tastiera normale. Cambiarlo a campo aperto fa ripartire il campo.
  - `var noPersonalizedLearning: Boolean` — Il campo chiede «non imparare» (`IME_FLAG_NO_PERSONALIZED_LEARNING`, per una chat temporanea): la tastiera lo tratta come incognito. Cambiarlo a campo aperto fa ripartire il campo.
  - `fun privateImeOptions(others: String? = null, kind: FluidImeFieldKind = FluidImeFieldKind.Text): String` — I gettoni del contratto per un campo di [kind], dopo i gettoni di altre tastiere in [others].
  - `fun keyboardOptions(base: KeyboardOptions = KeyboardOptions.Default): KeyboardOptions` — Compose: [base] con i gettoni del contratto in `platformImeOptions` (accanto a quelli che [base] ha già). Con una tastiera password, PIN, numeri, telefono, email o URL i gettoni non ci sono (§ 6.1).
  - `fun onCreateInputConnection(outAttrs: EditorInfo, connection: InputConnection?, view: View): InputConnection?` — La strada di ogni connessione d'input: Compose (lo fa [FluidImeLinkHost]), [FluidImeLinkEditText] e ogni vista che costruisce la sua `InputConnection` (dopo `super.onCreateInputConnection`). Completa [outAttrs] secondo il tipo di campo **che c'è adesso** (niente gettoni in un campo password o speciale), aggiunge «non imparare» se il link lo chiede (mai lo toglie), e avvolge [connection] perché i comandi della tastier…
  - `fun onPrivateImeCommand(action: String?, data: Bundle?): Boolean` — Un comando privato della tastiera arrivato senza la sua connessione (da `TextView.onPrivateIMECommand` di un `EditText` collegato solo con [bind]). Controlla la tastiera attiva, ma non sa da quale connessione viene: per la protezione intera passa da [onCreateInputConnection]. Vero se era del contratto.
  - `fun bind(editText: EditText)` — View: collega [editText]. Scrive i gettoni in `privateImeOptions` (accanto a quelli che c'erano), aggiunge «non imparare» in `imeOptions` se il link lo chiede (un flag messo dall'app non lo toglie mai), e d'ora in poi li riscrive e fa ripartire il campo quando [look] cambia. Le connessioni passano da [onCreateInputConnection]: lo fa [FluidImeLinkEditText];
  - `fun unbind()` — View: scollega l'`EditText` collegato con [bind] e toglie i gettoni del contratto.
- `open class FluidImeLinkEditText @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = android.R.attr.editTextStyle) : EditText(context, attrs, defStyleAttr)` — R38 · K-13 · Un `EditText` collegato con la tastiera: ogni sua connessione d'input passa da [FluidImeLink.onCreateInputConnection], come in Compose (tipo di campo riletto a ogni apertura, fiducia per connessione, comandi della tastiera). Con un `EditText` di un'altra libreria (Material, AppCompat) si fa lo stesso nella sua `onCreateInputConnection`.
  - `var imeLink: FluidImeLink?` — Il collegamento con la tastiera; assegnarlo chiama [FluidImeLink.bind].

## `engine-ime-link/imelink/FluidImeLinkCompose.kt`

- `@Composable fun rememberFluidImeLink(look: FluidKeyboardLook? = null, voice: FluidVoiceLink? = null, noPersonalizedLearning: Boolean = false): FluidImeLink` — R38 · K-13 · Il collegamento di un campo Compose con la Fluid Keyboard, ricordato. Quando [look] o [noPersonalizedLearning] cambiano a campo aperto, il campo riparte da sé (§ 3.4). Va con [FluidImeLinkHost] intorno al campo e con `keyboardOptions = link.keyboardOptions(…)`.
- `@Composable fun rememberFluidVoiceLink(listener: FluidVoiceLink.Listener): FluidVoiceLink` — R38 · K-13 · La dettatura in sincronia lato app, ricordata. [listener] può cambiare a ogni composizione: vale l'ultimo.
- `@Composable fun FluidImeLinkHost(link: FluidImeLink, content: @Composable () -> Unit)` — R38 · K-13 · Il contenitore dei campi collegati a [link]. Con Compose fa tutto il modulo (§ 2): completa l'`EditorInfo` (i gettoni del contratto secondo il tipo di campo, `IME_FLAG_NO_PERSONALIZED_LEARNING`), riceve i comandi della tastiera (`performPrivateCommand`) e li passa a [FluidImeLink.voice].

## `engine-ime-link/imelink/FluidImeLinkContract.kt`

- `object FluidImeLinkContract` — R38 · K-13 / K-14 · Il contratto «Tastiera su misura» e la sua versione. **Il contratto e il modulo hanno lo stesso numero di versione** (§ 7): questo è il modulo **v1.1** (v1 + le aggiunte P1…P7 del 13/12: accessibilità § 3.3, luce sotto la barra e fascio della tastiera coprente § 3.6, zona dei tasti dell'app e segnale `canvas` § 4.4, passaggio diretto a `done` § 4.2, TalkBack § 4.3–4.4).
  - `const val ContractVersion: Int` — La versione del contratto, quella che va nei gettoni e nei percorsi.
  - `const val ModuleVersion: String` — La versione del modulo: la v1.1 del contratto (v1 + aggiunte P1…P7).
  - `const val MaxLookTokenLength: Int` — Il tetto del gettone dell'aspetto, in caratteri, dal nome del gettone alla fine (§ 3.1). Un gettone più lungo la tastiera lo ignora tutto; il costruttore dell'app non lo scrive mai (lancia).
- `enum class FluidImeFieldKind` — Che tipo di campo è, per il contratto (§ 6.1). Solo un campo di testo ([Text]) parla con la tastiera: nei campi password e speciali (PIN, numeri, telefono, data, email, URL: D-62) il contratto è **spento tutto**, nei due lati.
  - `val linkable: Boolean get()` — Il contratto vale in questo campo?
  - `companion object`
    - `fun of(inputType: Int): FluidImeFieldKind` — Il tipo di campo da `EditorInfo.inputType` o `TextView.getInputType()`.
    - `fun of(editorInfo: EditorInfo): FluidImeFieldKind` — Il tipo di campo di [editorInfo].
- `fun EditorInfo.fluidNoPersonalizedLearning(): Boolean` — Il campo chiede «non imparare» (`IME_FLAG_NO_PERSONALIZED_LEARNING`, per esempio una chat temporanea)? La tastiera lo tratta come incognito (§ 6.1). Il modulo non aggiunge un modo suo: usa il segnale di Android.

## `engine-ime-link/imelink/FluidImeLinkKeyboard.kt`

- `object FluidImeLinkKeyboard` — R38 · K-13 / K-14 · **Lato tastiera**: cosa vale nel campo che si apre (§ 3.3, § 3.6, § 4.4, § 6.1 e § 6.2 del contratto v1.1). La tastiera lo chiede in `onStartInput` (e quando cambiano accessibilità, incognito, interruttore o disposizione della tastiera) e tiene il risultato in memoria solo finché il campo è aperto (§ 6.4).
  - `enum class Reason` — Perché il contratto vale o non vale nel campo.
  - `enum class LayoutMode` — La disposizione della tastiera sullo schermo (§ 4.4, 1.1). Solo con [Full] la zona dei tasti è larga quanto lo schermo e può diventare dell'app (`canvas: true`); con [Floating], [OneHanded] e [Split] `canvas` è sempre `false`.
  - `data class Decision(val look: FluidKeyboardLook?, val voiceSession: Boolean, val settingsSignal: Boolean, val incognito: Boolean, val reason: Reason, val reading: FluidKeyboardLook.Reading, val lookAnimations: Boolean = true, val allowTransparency: Boolean = true, val canvasAllowed: Boolean = false, val keyboardDrawsGlow: Boolean = true)` — Cosa la tastiera fa nel campo.
    - `fun copy(look: FluidKeyboardLook? = this.look, voiceSession: Boolean = this.voiceSession, settingsSignal: Boolean = this.settingsSignal, incognito: Boolean = this.incognito, reason: Reason = this.reason, reading: FluidKeyboardLook.Reading = this.reading): Decision` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
    - `fun opaqueBedColor(darkTheme: Boolean): Int?` — P1 (§ 3.3): quando le trasparenze sono tolte ([allowTransparency] falso) e c'è un aspetto, il colore coprente per il fondo della tastiera: il primo colore di `under` (o di `bedColors`), reso pienamente opaco (`FFxxxxxx`), così i colori dell'aspetto restano e i tasti si compongono sopra. `null` se le trasparenze restano o non c'è aspetto (o né `under` né `bedColors`).
    - `fun canvasFor(topPx: Int, bottomPx: Int): FluidVoiceCanvas` — P3 (§ 4.4): il segnale `dev.pampa.voice.canvas` da mandare all'app date le misure della zona dei tasti ([topPx] dal bordo alto della tastiera in `WindowInsets.ime`, [bottomPx] dal bordo basso dello schermo). Restituisce [FluidVoiceCanvas.Unavailable] se [canvasAllowed] è falso.
  - `fun decide(context: Context, editorInfo: EditorInfo?, bindingUid: Int?, manualIncognito: Boolean = false, appsMayStyle: Boolean = true, screenLocked: Boolean = isScreenLocked(context), reducedMotion: Boolean = isReducedMotion(context), highContrast: Boolean = isHighContrast(context), reducedTransparency: Boolean = isReducedTransparency(context), layoutMode: LayoutMode = LayoutMode.Full): Decision` — La decisione per [editorInfo]. [bindingUid] è `getCurrentInputBinding().uid`; [manualIncognito] l'incognito acceso a mano; [appsMayStyle] l'interruttore delle impostazioni (acceso di serie); [screenLocked] di serie da `KeyguardManager.isKeyguardLocked`; [reducedMotion], [highContrast] e [reducedTransparency] di serie dalle impostazioni del sistema; [layoutMode] la disposizione della tastiera sullo schermo.
  - `fun decide(context: Context, editorInfo: EditorInfo?, bindingUid: Int?, manualIncognito: Boolean = false, appsMayStyle: Boolean = true, screenLocked: Boolean = isScreenLocked(context)): Decision` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
  - `fun decide(service: InputMethodService, manualIncognito: Boolean = false, appsMayStyle: Boolean = true, reducedMotion: Boolean = isReducedMotion(service), highContrast: Boolean = isHighContrast(service), reducedTransparency: Boolean = isReducedTransparency(service), layoutMode: LayoutMode = LayoutMode.Full): Decision` — La decisione per il campo attuale di [service] (`currentInputEditorInfo`, `currentInputBinding`).
  - `fun decide(service: InputMethodService, manualIncognito: Boolean = false, appsMayStyle: Boolean = true): Decision` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
  - `fun isScreenLocked(context: Context): Boolean` — Lo schermo è bloccato? Se non si sa, sì: il contratto resta spento.
  - `fun isReducedMotion(context: Context): Boolean` — «Riduci movimento» del sistema (`Settings.Global.ANIMATOR_DURATION_SCALE == 0`). Falso se non si legge.
  - `fun isHighContrast(context: Context): Boolean` — Contrasto elevato del sistema (`UiModeManager.getContrast() >= 1f` da Android 14, § 3.3). Falso sotto API 34 o se non si legge.
  - `fun isReducedTransparency(context: Context): Boolean` — «Meno trasparenza» del sistema (§ 3.3): `disable_window_blurs` (AOSP da Android 12) e, su Samsung One UI, `accessibility_reduce_transparency`. Solo lettura, con ripiego a `false` se la chiave non esiste o non è leggibile.

## `engine-ime-link/imelink/FluidImeLinkTrust.kt`

- `object FluidImeLinkTrust` — R38 · K-13 · La fiducia del contratto «Tastiera su misura» (§ 1 e § 6), **in un posto solo**: l'impronta del certificato Pampa e l'elenco dei pacchetti tastiera. Ci si fida solo fra app firmate Pampa, nei due versi:
  - `const val PampaCertSha256: String` — L'impronta SHA-256 del certificato di `pampa.jks` (CN=Pampa, O=PampaStore, C=IT), esadecimale minuscolo. Pubblica.
  - `const val KeyboardPackage: String` — La Fluid Keyboard.
  - `const val KeyboardDebugPackage: String` — La variante di prova della tastiera: vale solo se è firmata con `pampa.jks` (sul PC con la chiave).
  - `val KeyboardPackages: List<String>` — I pacchetti tastiera di cui un'app si fida (§ 1), con la firma Pampa. `dev.pampa.keyboard.misure` no: è firmata sempre con la chiave di debug. Le `<queries>` del manifest del modulo sono gli stessi.
  - `fun isPampaSigned(pm: PackageManager, packageName: String): Boolean` — [packageName] è firmato col certificato Pampa? Falso se il pacchetto non c'è, non si vede o il sistema non risponde.
  - `fun isPampaSigned(pm: PackageManager, uid: Int): Boolean` — L'app con [uid] è firmata col certificato Pampa? Da Android 9 la chiamata per uid; su Android 8 ogni pacchetto dell'uid deve avere l'unico firmatario Pampa.
  - `fun isTrustedKeyboard(pm: PackageManager, packageName: String?): Boolean` — [packageName] è una tastiera dell'elenco con la firma Pampa?
  - `fun activeKeyboardPackage(context: Context): String?` — Il pacchetto dell'IME attivo (`Settings.Secure.DEFAULT_INPUT_METHOD`), o null se non si legge.
  - `fun isActiveImeTrusted(context: Context): Boolean` — L'IME attivo è una tastiera Pampa di cui fidarsi (§ 6.2)? L'app lo chiede prima di un `listen` e di un `settings`.
  - `fun isTrustedClient(pm: PackageManager, bindingUid: Int?, packageName: String?): Boolean` — Lato tastiera (§ 6.1): l'app collegata è affidabile? [bindingUid] è `getCurrentInputBinding().uid`, [packageName] è `EditorInfo.packageName`. L'uid deve possedere quel pacchetto, e il pacchetto deve avere la firma Pampa. Basta la firma: nessun elenco di app.
  - `fun sha256(bytes: ByteArray): String` — L'impronta SHA-256 di [bytes], esadecimale minuscolo.

## `engine-ime-link/imelink/FluidKeyboardLook.kt`

- `data class FluidKeyboardLook(val id: String? = null, val mode: Mode? = null, val bed: Bed? = null, val bedAngle: Int? = null, val radius: Int? = null, val style: Style? = null, val bar: Bar? = null, val pearl: Boolean? = null, val tools: Boolean? = null, val top: Int? = null, val seam: Seam? = null, val glowBy: GlowBy? = null, val colors: Palette = Palette(), val darkColors: Palette = Palette())` — R38 · K-13 · L'aspetto che un campo chiede alla Fluid Keyboard mentre è a fuoco (§ 3 del contratto v1). Tutte le chiavi sono facoltative: una chiave che manca vuol dire «come la tastiera normale».
  - `enum class Mode(val wire: String)` — Quale variante abbinare alla pagina.
  - `enum class Bed(val wire: String)` — Il fondo: [Glass] un velo traslucido (con la sfocatura fra finestre dove c'è, altrimenti il velo di `bedFallback`), [Clear] nessun fondo, [Solid] un colore pieno, [Gradient] una sfumatura.
  - `enum class Style(val wire: String)` — Lo stile di partenza della tastiera. Oggi lo stile normale è [Netta].
  - `enum class Bar(val wire: String)` — La barra: [Normal] col suo fondo, [Clear] senza.
  - `enum class Seam(val wire: String)` — Come la tastiera si stacca dalla pagina sopra.
  - `enum class GlowBy(val wire: String)` — Chi disegna la luce della dettatura in questo campo (§ 3.6).
  - `sealed class Glow` — I colori del fascio della dettatura (`FluidVoiceGlow`, K-12) in questo campo.
    - `object Aurora : Glow()` — I colori di serie del fascio.
    - `data class Tint(val colors: List<Int>) : Glow()` — Da 2 a 4 colori `AARRGGBB`.
  - `data class Palette(val bedColors: List<Int> = emptyList(), val bedFallback: Int? = null, val under: List<Int> = emptyList(), val key: Int? = null, val fn: Int? = null, val ink: Int? = null, val fnInk: Int? = null, val edge: Int? = null, val press: Int? = null, val accent: Int? = null, val glow: Glow? = null)` — I colori di una variante (le chiavi che accettano `d.`). Tutti `AARRGGBB` come `Int`.
    - `val isEmpty: Boolean get()` — Nessun colore dato.
  - `fun token(): String` — Il gettone dell'aspetto, nella scrittura del modulo. Lancia `IllegalStateException` se supera [FluidImeLinkContract.MaxLookTokenLength]: la tastiera lo ignorerebbe tutto.
  - `enum class Status` — Cosa la tastiera ha letto da `EditorInfo.privateImeOptions`.
  - `data class Reading(val look: FluidKeyboardLook?, val status: Status, val ignoredKeys: List<String>, val voice: Boolean, val unknownKeys: Int = 0)` — Il risultato del lettore.
    - `fun logLine(): String` — La riga per i registri di prova della tastiera (§ 6.4): solo l'`id` del campo e «aspetto valido o no».
  - `companion object`
    - `const val LookTokenPrefix: String` — Il nome del gettone dell'aspetto, con l'uguale.
    - `const val DarkPrefix: String` — Il prefisso delle chiavi della variante scura.
    - `val KeyOrder: List<String>` — Le chiavi della v1, nell'ordine della tabella di § 3.2: è anche l'ordine di scrittura.
    - `val PaletteKeys: Set<String>` — Le chiavi che accettano `d.` (i colori).
    - `fun privateImeOptions(look: FluidKeyboardLook?, voice: Boolean, others: String? = null): String` — La stringa intera per `EditorInfo.privateImeOptions`: i gettoni delle altre tastiere che c'erano in [others] (separati da virgole, nell'ordine), poi l'aspetto ([look], se c'è) e la dettatura in sincronia ([voice]). Toglie prima i gettoni del contratto già presenti, così si può richiamare sulla stringa di prima per cambiarla.
    - `fun otherTokens(privateImeOptions: String?): List<String>` — I gettoni di [privateImeOptions] che non sono del contratto.
    - `fun read(privateImeOptions: String?): Reading` — Il lettore lato tastiera: legge i gettoni del contratto da `EditorInfo.privateImeOptions`.

## `engine-ime-link/imelink/FluidVoiceKeyboardSession.kt`

- `class FluidVoiceKeyboardSession(private val clock: () -> Long = { SystemClock.uptimeMillis() })` — R38 · K-13 / K-14 · La sessione unica della dettatura, **lato tastiera** (§ 4.2, § 4.3 e § 4.4 del contratto v1.1). Una per campo con `dev.pampa.voice=1`, quando [FluidImeLinkKeyboard.Decision.voiceSession] lo permette. Il microfono è dell'app: la tastiera in quel campo non apre mai `AudioRecord` né un riconoscitore suo.
  - `enum class Outcome` — Cosa ha fatto un messaggio dell'app.
  - `var active: Boolean` — La sessione è aperta (dopo [start], prima di [end]).
  - `var incognito: Boolean` — I comandi di questo campo portano `incognito: true`.
  - `var state: FluidVoiceState` — Lo stato da mostrare.
  - `var error: FluidVoiceError?` — Il codice dell'ultimo `error`, solo mentre [state] è [FluidVoiceState.Error].
  - `var session: Int` — L'ultima sessione vista; -1 prima del primo `state`.
  - `var appNotResponding: Boolean` — L'app non ha risposto (dopo 1 s da `listen` o dopo 10 s di silenzio in `listening`): «L'app non risponde».
  - `var canvas: FluidVoiceCanvas` — L'ultimo segnale `canvas` mandato all'app in questo campo (§ 4.4, 1.1).
  - `val level: Float get()` — Il livello per il fascio, da 0 a 1: 0 fuori da `listening` e dopo 500 ms senza `level`.
  - `val suggestionsPaused: Boolean get()` — Suggerimenti e correzione in pausa: l'app sta scrivendo nel campo.
  - `val appOwnsKeyZone: Boolean get()` — P2 (§ 4.4): in dettatura la zona dei tasti è trasparente e lascia passare il tocco all'app (la zona toccabile della tastiera resta sui soli pulsanti «Fine» e ✕).
  - `val keyboardDrawsGlow: Boolean get()` — P4 (§ 3.6): in dettatura il fascio (`FluidDictationGlow`) lo disegna la tastiera col [level] ricevuto dall'app (vero quando `canvas` è falso: tastiera coprente, incognito, fluttuante/una mano/divisa o `glowBy:keyboard`).
  - `val appAnnouncesState: Boolean get()` — P6 (§ 4.3): in sessione unica gli stati TalkBack li annuncia solo l'app; la tastiera non li ripete.
  - `fun start(connection: InputConnection?, incognito: Boolean): Boolean` — Il campo si apre: la sessione riparte da capo e manda `query` su [connection].
  - `fun start(connection: InputConnection?, incognito: Boolean, canvas: FluidVoiceCanvas): Boolean` — Il campo si apre (1.1, § 4.4): manda `query` e subito dopo `canvas` su [connection]. In incognito `canvas` viene forzato a [FluidVoiceCanvas.Unavailable] (§ 6.1).
  - `fun sendCanvas(connection: InputConnection?, canvas: FluidVoiceCanvas): Boolean` — Manda `dev.pampa.voice.canvas` su [connection] (§ 4.4, 1.1) e aggiorna [canvas]. In incognito forza sempre [FluidVoiceCanvas.Unavailable] (§ 6.1).
  - `fun listen(connection: InputConnection?): Boolean` — Il tasto microfono: avvia o continua l'ascolto dell'app. Se lo `state` non arriva entro 1 s, [tick] torna a riposo.
  - `fun stop(connection: InputConnection?): Boolean` — Chiudi e scrivi.
  - `fun cancel(connection: InputConnection?): Boolean` — Butta via (✕ «Annulla», § 4.4, 1.1): **rimette subito i tasti** e la zona toccabile intera lato tastiera (`state = Idle`, `suggestionsPaused = false`, `appOwnsKeyZone = false`), senza aspettare la risposta dell'app, e poi manda `cancel`.
  - `fun settingsChanged(connection: InputConnection?, revision: Long): Boolean` — Le impostazioni della voce sono cambiate (o il campo è appena partito): manda `settings` con [revision]. Mai in incognito, e solo se [FluidImeLinkKeyboard.Decision.settingsSignal] lo permette (lo controlla chi chiama).
  - `fun onAppPrivateCommand(action: String?, data: Bundle?): Outcome` — Un messaggio dell'app, da `InputMethodService.onAppPrivateCommand`.
  - `fun nextDeadline(): Long?` — Il prossimo istante (stesso orologio di `clock`) in cui chiamare [tick], o null se non c'è niente che scade.
  - `fun tick(): Boolean` — Applica i tempi limite. Vero se qualcosa è cambiato (ridisegna).
  - `fun end()` — Il campo ha perso il fuoco: la sessione si dimentica.

## `engine-ime-link/imelink/FluidVoiceLink.kt`

- `class FluidVoiceLink(context: Context, private val listener: Listener, private val clock: () -> Long = { SystemClock.uptimeMillis() })` — R38 · K-13 · La dettatura in sincronia, **lato app** (§ 4 del contratto v1). Un'app che ha una dettatura sua e la dichiara (`dev.pampa.voice=1`, lo scrive [FluidImeLink]) fa con la tastiera **una sessione sola**: il microfono è dell'app, il tasto microfono della tastiera comanda la dettatura dell'app, lo stato è uno solo.
  - `interface Listener` — Cosa la tastiera chiede all'app. Il controllo della tastiera è già fatto quando arrivano.
    - `fun onListen()` — Avvia o continua l'ascolto. L'app apre il suo microfono e chiama [setState] con `listening` (o `error`).
    - `fun onStop()` — Chiudi e scrivi quello che è stato detto (poi `processing`, `done`).
    - `fun onCancel()` — Butta via (poi `idle`).
    - `fun onSettingsChanged(revision: Long)` — Le impostazioni della voce sono cambiate (§ 5). Se [revision] è nuova ([FluidVoiceSettingsReader.isNewRevision]) l'app rilegge dal provider. Non arriva mai in incognito.
    - `fun onCanvasChanged(canvas: FluidVoiceCanvas)` — Di chi è la zona dei tasti in dettatura (§ 4.4, 1.1): [FluidVoiceCanvas.available] vero con `topPx` e `bottomPx` quando la zona è trasparente e lascia passare il tocco all'app, falso quando la tastiera è coprente o non a tutta larghezza (fluttuante, a una mano, divisa, incognito). Con falso l'app mostra le parole nella sua pagina e lascia il fascio sotto la tastiera alla tastiera (P4).
  - `var state: FluidVoiceState` — Lo stato della dettatura dell'app, quello che la tastiera vede.
  - `var session: Int` — Il numero della sessione d'ascolto. Il contatore è **unico per processo** e cresce sempre: ogni `listening` nuovo prende il numero dopo l'ultimo dato a qualunque campo, e un campo che si apre parte almeno dall'ultimo. Così un messaggio in ritardo del campo di prima non fa ignorare quelli del campo nuovo (la tastiera accetta la stessa sessione o una più nuova).
  - `var error: FluidVoiceError?` — Il codice dell'ultimo `error`, solo mentre [state] è [FluidVoiceState.Error].
  - `val incognito: Boolean get()` — La sessione è in incognito: l'app **non usa il vocabolario, non salva la dettatura nella sua cronologia e non impara**. Vero se la tastiera l'ha detto nel `query` o nel `listen` di questo campo, o se il campo chiede `IME_FLAG_NO_PERSONALIZED_LEARNING`.
  - `var canvas: FluidVoiceCanvas` — L'ultimo segnale `dev.pampa.voice.canvas` dalla tastiera (§ 4.4, 1.1). Vale [FluidVoiceCanvas.Unavailable] prima del segnale (o con una tastiera v1.0), in incognito, dopo `value: false` o al cambio di connessione/fuoco. Verifica sempre anche la copertura della finestra con [FluidVoiceCanvas.effectiveForWindow].
  - `val appDrawsKeyboardGlow: Boolean get()` — P4 (§ 3.6): l'app disegna il fascio sotto la tastiera (vero solo quando [canvas] è disponibile e non in incognito; se la finestra non copre la zona l'app si comporta come con `false`). Con falso il fascio sotto la tastiera lo disegna la tastiera.
  - `fun setState(state: FluidVoiceState, error: FluidVoiceError? = null)` — Lo stato nuovo della dettatura dell'app, che va subito alla tastiera. Un `listening` dopo uno stato diverso apre una sessione nuova. Con [FluidVoiceState.Error] serve [error].
  - `fun sendLevel(level: Float): Boolean` — Il livello della voce, da 0 a 1, per il fascio della tastiera. Parte solo durante `listening` e al più [FluidVoiceLinkContract.MaxLevelsPerSecond] volte al secondo: i livelli in più si scartano (il fascio ha attacco e rilascio suoi). Vero se è partito.
  - `fun onPrivateImeCommand(action: String?, data: Bundle?): Boolean` — Un comando privato della tastiera arrivato **senza** la connessione d'input che lo porta: è il percorso di `TextView.onPrivateIMECommand` per un `EditText` collegato solo con [FluidImeLink.bind]. Controlla la tastiera attiva, ma non può sapere se il comando viene da una connessione di prima: per la protezione intera l'`EditText` passa da [FluidImeLink.onCreateInputConnection] (lo fa [FluidImeLinkEditText]), come Comp…

## `engine-ime-link/imelink/FluidVoiceLinkContract.kt`

- `object FluidVoiceLinkContract` — R38 · K-13 / K-14 · Il canale della dettatura in sincronia (§ 4 del contratto v1.1): i nomi, i dati, i tempi e le etichette di accessibilità, in un posto solo. Il canale è quello dell'IME, legato al campo a fuoco: esiste solo mentre quel campo è attivo.
  - `const val Token: String` — Il gettone del campo con una dettatura sua che vuole la sessione unica.
  - `const val TokenPrefix: String` — Il nome del gettone con l'uguale: un `dev.pampa.voice=2` è un gettone che la v1 non conosce.
  - `const val ActionPrefix: String` — Il prefisso di tutte le azioni del canale.
  - `const val Query: String` — Tastiera → app: «a che punto sei?», all'inizio del campo. L'app risponde con [State].
  - `const val Listen: String` — Tastiera → app: avvia o continua l'ascolto.
  - `const val Stop: String` — Tastiera → app: chiudi e scrivi quello che è stato detto.
  - `const val Cancel: String` — Tastiera → app: butta via.
  - `const val Settings: String` — Tastiera → app: le impostazioni della voce sono cambiate (§ 5); rileggi dal provider se [ExtraRevision] è nuova.
  - `const val Canvas: String` — Tastiera → app (1.1): di chi è la zona dei tasti in dettatura (§ 4.4, P3).
  - `const val State: String` — App → tastiera: lo stato della dettatura dell'app.
  - `const val Level: String` — App → tastiera: il livello della voce, solo durante `listening`.
  - `const val ExtraIncognito: String` — `Boolean`, solo `true` e solo in incognito, su [Query] e [Listen].
  - `const val ExtraRevision: String` — `Long`, su [Settings]: cresce a ogni cambio delle impostazioni.
  - `const val ExtraValue: String` — Su [State] lo stato ([FluidVoiceState.wire]); su [Level] il livello `Float` 0–1; su [Canvas] `Boolean`.
  - `const val ExtraTop: String` — `Int`, su [Canvas] con `value: true`: px dal bordo alto della tastiera (`WindowInsets.ime`) al bordo alto della zona (altezza barra = tetto luce).
  - `const val ExtraBottom: String` — `Int`, su [Canvas] con `value: true`: px dal bordo basso dello schermo al bordo basso della zona.
  - `const val ExtraSession: String` — `Int`: il numero della sessione d'ascolto, che cresce a ogni ascolto nuovo.
  - `const val ExtraError: String` — Su [State] con `error`: il codice ([FluidVoiceError.wire]).
  - `const val MaxLevelsPerSecond: Int` — Al più 20 livelli al secondo (§ 4.2): il fascio ha attacco e rilascio suoi, 15–20 bastano.
  - `const val MinLevelIntervalMillis: Long` — L'intervallo minimo fra due [Level] che l'aiuto dell'app lascia partire: 1000 / [MaxLevelsPerSecond].
  - `const val ListenReplyTimeoutMillis: Long` — Dopo un [Listen], se non arriva uno [State] entro questo tempo la tastiera torna a riposo: «L'app non risponde».
  - `const val LevelSilenceMillis: Long` — Durante `listening`, se non arriva un [Level] per questo tempo il fascio scende a riposo da solo.
  - `const val ListeningSilenceTimeoutMillis: Long` — Durante `listening`, se non arriva niente dall'app (né [State] né [Level]) per questo tempo la tastiera torna ai tasti e mostra «L'app non risponde» (§ 4.4, 1.1). Durante `processing` non scade: resta sempre disponibile la ✕.
  - `fun commandOf(action: String?): FluidVoiceCommand?` — Il comando della tastiera che corrisponde ad [action], o null se non è del canale o non si conosce.
  - `fun commandData(command: FluidVoiceCommand, incognito: Boolean = false, revision: Long? = null): Bundle?` — I dati di un comando tastiera → app: `incognito: true` su [Query] e [Listen] in incognito, [ExtraRevision] su [Settings], [canvasData] su [Canvas]. Per [Canvas] con misure usa [canvasData].
  - `fun canvasData(canvas: FluidVoiceCanvas): Bundle` — I dati di un [Canvas] (§ 4.4, 1.1): `value: true` con `top` e `bottom` (int, px), oppure `value: false`.
  - `fun readCanvas(data: Bundle?): FluidVoiceCanvas` — Legge i dati di [Canvas] (§ 4.4, 1.1). Un pacchetto mancante, falso o con misure assenti, negative o del tipo sbagliato vale [FluidVoiceCanvas.Unavailable]. Nessun testo dell'utente passa o viene letto.
  - `fun stateData(state: FluidVoiceState, session: Int, error: FluidVoiceError? = null): Bundle` — I dati di uno [State]. [error] c'è solo con [FluidVoiceState.Error].
  - `fun levelData(level: Float, session: Int): Bundle` — I dati di un [Level], col livello stretto fra 0 e 1.
  - `fun doneButtonDescription(context: Context): String` — TalkBack (P6, § 4.3): descrizione del pulsante «Fine» in dettatura («Fine: Aria sistema il testo»).
  - `fun cancelButtonDescription(context: Context): String` — TalkBack (P6, § 4.3): descrizione della ✕ in dettatura («Annulla la dettatura»).
  - `fun liveTextCommitAction(context: Context): String` — TalkBack (P6, § 4.4): azione del pulsante sulle parole dal vivo («inserire così com'è»).
- `class FluidVoiceCanvas private constructor(val available: Boolean, val topPx: Int, val bottomPx: Int)` — R38 · K-14 · Il segnale `dev.pampa.voice.canvas` (§ 4.4 del contratto v1.1, P2/P3/P7): dice di chi è la zona dei tasti durante `listening` e `processing`.
  - `data class Zone(val topPx: Int, val bottomPx: Int)` — Intervallo verticale in px `[topPx, bottomPx)` della zona dei tasti.
    - `val heightPx: Int get()` — Altezza della zona in px.
  - `fun zoneInScreen(screenHeightPx: Int, imeBottomPx: Int): Zone?` — La zona in coordinate dello schermo (`0..screenHeightPx`), dato l'inset basso della tastiera [imeBottomPx] (da `WindowInsets.ime` animato). `null` se [available] è falso o la zona è vuota / tastiera chiusa.
  - `fun glowCeilingInScreen(screenHeightPx: Int, imeBottomPx: Int): Int?` — P7 (§ 3.6): la quota in px dall'alto dello schermo a cui fermare il fascio dell'app (`FluidDictationGlow` `ceiling`) perché non entri nella barra della tastiera: coincide col bordo alto della zona (`keyboardTop + topPx`). `null` se la zona non è attiva.
  - `fun isCoveredBy(windowLeftPx: Int, windowTopPx: Int, windowRightPx: Int, windowBottomPx: Int, screenWidthPx: Int, screenHeightPx: Int, imeBottomPx: Int): Boolean` — La finestra dell'app (`windowLeftPx..windowRightPx`, `windowTopPx..windowBottomPx` in coordinate schermo) copre per intero la zona dei tasti (§ 4.4)? Falso in multi-finestra, finestra libera, pop-up stretto o non edge-to-edge.
  - `fun effectiveForWindow(windowLeftPx: Int, windowTopPx: Int, windowRightPx: Int, windowBottomPx: Int, screenWidthPx: Int, screenHeightPx: Int, imeBottomPx: Int): FluidVoiceCanvas` — Questo segnale se la finestra dell'app copre tutta la zona, altrimenti [Unavailable] (§ 4.4: l'app fa come con `false` anche se la tastiera aveva mandato `true`).
  - `fun zoneInWindow(windowLeftPx: Int, windowTopPx: Int, windowRightPx: Int, windowBottomPx: Int, screenWidthPx: Int, screenHeightPx: Int, imeBottomPx: Int): Zone?` — La zona in coordinate locali della finestra dell'app (`0..windowHeight`), solo se la finestra la copre tutta; altrimenti `null`. Utile anche per posizionare le parole e passare `ceiling` in una finestra ancorata in basso.
  - `companion object`
    - `val Unavailable: FluidVoiceCanvas` — La tastiera è coprente o la zona non è dell'app (`value: false`, o nessuna tastiera 1.1).
    - `fun available(topPx: Int, bottomPx: Int): FluidVoiceCanvas` — La zona dei tasti è dell'app (`value: true`), con [topPx] e [bottomPx] non negativi.
- `enum class FluidVoiceCommand(val action: String)` — I comandi che la tastiera manda all'app (§ 4.2).
- `enum class FluidVoiceState(val wire: String)` — Gli stati della dettatura (§ 4.2), gli stessi della dettatura della tastiera (K-01), descritti qui una volta sola. Lo stato è **uno solo** fra app e tastiera: chi possiede il microfono (l'app) lo decide, la tastiera lo mostra. Suoni e vibrazioni restano quelli della dettatura della tastiera: in una sessione unica li fa e li annuncia (TalkBack) solo chi possiede il microfono, cioè l'app;
  - `companion object`
    - `fun of(wire: String?): FluidVoiceState?` — Lo stato di [wire], o null se non si conosce.
- `enum class FluidVoiceError(val wire: String)` — I codici di errore di uno stato `error` (§ 4.2). La tastiera mostra una frase breve sua per ognuno.
  - `companion object`
    - `fun of(wire: String?): FluidVoiceError` — Il codice di [wire]; un codice sconosciuto vale [Unavailable].

## `engine-ime-link/imelink/FluidVoiceSettings.kt`

- `object FluidVoiceSettingsContract` — R38 · K-13 · Le impostazioni della voce condivise (§ 5 del contratto v1). Lingua, stile e vocabolario della dettatura stanno nella tastiera, l'unica fonte sul telefono; le app firmate Pampa li leggono dal suo provider. Niente login, niente rete.
  - `const val Authority: String` — L'autorità del provider della Fluid Keyboard.
  - `const val DebugAuthority: String` — L'autorità della variante di prova (`dev.pampa.keyboard.debug`).
  - `const val ReadPermission: String` — Il permesso di lettura. Lo dichiara **solo** la tastiera, con `protectionLevel="signature"`.
  - `const val SettingsPath: String` — Il percorso della riga delle impostazioni, con la versione del contratto.
  - `const val VocabularyPath: String` — Il percorso del vocabolario, con la versione del contratto.
  - `const val ColumnRevision: String` — `long`, cresce a ogni cambio.
  - `const val ColumnLanguage: String` — La lingua principale della tastiera, BCP-47 corto (`it`).
  - `const val ColumnLanguages: String` — Le lingue attive, la principale per prima: tag separati da virgole.
  - `const val ColumnStyle: String` — Lo stile: uno di [Styles].
  - `const val ColumnCustomInstruction: String` — L'istruzione dello stile personalizzato, al più [MaxCustomInstructionLength] caratteri; solo con `custom`.
  - `const val ColumnSilenceMs: String` — Il silenzio che chiude la dettatura, uno di [SilenceValues].
  - `const val ColumnWord: String` — Una parola del vocabolario.
  - `val Styles: List<String>` — Gli stili, gli stessi codici del protocollo 5 (K-01).
  - `const val StyleCustom: String` — Lo stile personalizzato: l'unico che ha un'istruzione.
  - `val SilenceValues: List<Int>` — I silenzi ammessi, in millisecondi.
  - `const val MaxCustomInstructionLength: Int` — Il tetto dell'istruzione personalizzata (§ 5.1).
  - `const val MaxVocabularyWords: Int` — Il tetto del vocabolario (§ 5.1): lo stesso che la tastiera usa per K-01 (`AiAssistDictation.MaxVocabularyWords` di engine-ai-bridge, 400 parole). Il modulo non dipende dal ponte: la parità la tiene una prova. Il lettore si ferma qui.
  - `const val MaxWordLength: Int` — Il tetto di una parola del vocabolario, in caratteri, quello di K-01 (`AiAssistDictation.MaxWordChars`, 64): una parola più lunga si scarta.
  - `fun authorityOf(keyboardPackage: String): String` — L'autorità del provider del pacchetto tastiera [keyboardPackage].
  - `fun settingsUri(authority: String = Authority): Uri` — `content://[authority]/settings/1`.
  - `fun vocabularyUri(authority: String = Authority): Uri` — `content://[authority]/vocabulary/1`.
  - `fun settingsCursor(settings: FluidVoiceSettings): Cursor` — Lato tastiera: la riga di `settings/1` per [settings] (il vocabolario va in [vocabularyCursor]).
  - `fun vocabularyCursor(words: List<String>): Cursor` — Lato tastiera: le righe di `vocabulary/1`, una per parola.
  - `fun isCallerTrusted(context: Context): Boolean` — Lato tastiera, dentro `query` del provider: chi chiama (`Binder.getCallingUid`) è firmato Pampa? È la seconda serratura, accanto al permesso: vale anche se il permesso arrivasse a un'app che non lo merita.
- `class FluidVoiceSettings(val revision: Long, val language: String, val languages: List<String>, val style: String, val customInstruction: String?, val silenceMs: Int, val vocabulary: List<String>, val source: Source = Source.Keyboard)` — R38 · K-13 · Le impostazioni della voce lette dalla tastiera (§ 5.1), o i valori di serie dell'app quando il provider non risponde ([source]).
  - `enum class Source` — Da dove vengono i valori.
  - `val fromKeyboard: Boolean get()` — Vengono dalla tastiera.
  - `fun copy(revision: Long = this.revision, language: String = this.language, languages: List<String> = this.languages, style: String = this.style, customInstruction: String? = this.customInstruction, silenceMs: Int = this.silenceMs, vocabulary: List<String> = this.vocabulary, source: Source = this.source): FluidVoiceSettings` — Una copia con altri valori.
  - `companion object`
    - `fun defaults(locale: Locale = Locale.getDefault(), source: Source = Source.NoKeyboard): FluidVoiceSettings` — I valori di serie del modulo: la lingua del telefono, stile `auto`, nessuna istruzione, silenzio 8 000 ms (il valore di mezzo), vocabolario vuoto. Un'app che ha i suoi li passa a [FluidVoiceSettingsReader].
- `class FluidVoiceSettingsReader(context: Context, private val defaults: FluidVoiceSettings = FluidVoiceSettings.defaults())` — R38 · K-13 · L'aiuto di lettura lato app (§ 5.2): legge le impostazioni della voce dal provider della tastiera, le osserva, e quando il provider non risponde usa i valori di serie ([defaults]) e lo dice nel registro di prova (solo il motivo, mai i valori).
  - `var lastRevision: Long?` — La revisione dell'ultima lettura dalla tastiera, o null se non c'è stata.
  - `fun isNewRevision(revision: Long): Boolean` — La `revision` di un segnale `dev.pampa.voice.settings` ([FluidVoiceLink.Listener.onSettingsChanged]) è nuova? Se sì l'app rilegge con [read].
  - `fun trustedAuthority(): String?` — L'autorità del provider affidabile, o null se nessuna tastiera Pampa affidabile ce l'ha. Prima quella della tastiera attiva, se è in elenco (i segnali `settings` portano la sua `revision`); poi l'ordine fisso, la tastiera vera prima della variante di prova.
  - `fun read(): FluidVoiceSettings` — Le impostazioni dalla tastiera, o i valori di serie col motivo in [FluidVoiceSettings.source].
  - `fun observe(handler: Handler? = Handler(Looper.getMainLooper()), onChange: () -> Unit): AutoCloseable` — Osserva i cambi (`notifyChange` della tastiera) sul provider della tastiera affidabile ([trustedAuthority]). [onChange] arriva su [handler] (di serie il thread principale); poi l'app rilegge con [read]. Chiudi il risultato per smettere.
