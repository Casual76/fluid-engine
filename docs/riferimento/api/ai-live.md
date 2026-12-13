<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/ai-live.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-ai-live

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ai-live/ai/live/LiveApi.kt`

- `interface LiveVoiceProvider` — P-65a · **Un servizio che sa parlare dal vivo**: una conversazione a voce continua, interrompibile parlando. La v1 ne ha uno, Gemini Live; l'interfaccia non sa di Gemini, cosi' un altro servizio entra dopo senza toccare l'app.
  - `val provider: ProviderId`
  - `suspend fun open(config: LiveSessionConfig, audio: LiveAudioIo, tools: LiveToolHandler): LiveSession` — Apre la sessione e torna quando il servizio ha detto «pronto» (`setupComplete`): l'audio e' aperto, il microfono manda, lo stato e' [LiveState.Listening]. Prova i modelli di [LiveSessionConfig.models] nell'ordine, ma passa al successivo **solo** se il servizio risponde «modello inesistente» (e lo segnala con [LiveWarning.ModelFallback]).
- `data class LiveSessionConfig(val models: List<String>, val systemInstruction: String, val context: List<Message> = emptyList(), val language: String = "it-IT", val voice: String? = null, val tools: List<ToolSpec> = emptyList(), val asyncTools: Set<String> = emptySet(), val transcripts: Boolean = true, val wordTimestamps: Boolean = false, val vad: LiveVad = LiveVad.Server(), val compression: Boolean = true, val googleSearch: Boolean = false, val maxDurationMillis: Long = 30 * 60_000L, val warnBeforeEndMillis: Long = 60_000L, val confirmTimeoutMillis: Long = AiConfirmationGate.DEFAULT_TIMEOUT_MILLIS, val toolTimeoutMillis: Long = 30_000L, val route: LiveRoute = LiveRoute.Speaker)` — Come aprire una sessione. [models] e' l'ordine che da' l'app (dalla sua configurazione remota): il primo di serie, poi le riserve. Niente qui e' scritto per Gemini: il dialetto lo traduce il servizio.
- `enum class LiveSensitivity`
- `sealed interface LiveVad` — Chi decide che la persona ha smesso di parlare.
  - `data class Server(val startSensitivity: LiveSensitivity = LiveSensitivity.High, val endSensitivity: LiveSensitivity = LiveSensitivity.High, val silenceMillis: Int = 700, val prefixPaddingMillis: Int = 300) : LiveVad` — Il VAD del servizio: chi parla sopra Aria la interrompe (`START_OF_ACTIVITY_INTERRUPTS`).
  - `data object Client : LiveVad` — Il silenzio lo decide il telefono: l'app chiama [LiveSession.activity] all'inizio e alla fine. Per il mezzo duplex.
- `interface LiveSession` — La sessione aperta. Gli stati e gli eventi non portano mai audio; il testo solo negli eventi della trascrizione.
  - `val model: String` — Il modello davvero aperto: il primo di [LiveSessionConfig.models], o una riserva.
  - `val state: StateFlow<LiveState>`
  - `val events: Flow<LiveEvent>` — Gli eventi, nell'ordine. **Un solo raccoglitore**: non si perdono quelli arrivati prima che si cominci a raccogliere (il ripiego del modello, l'assenza della cancellazione dell'eco), e il flusso finisce quando la sessione finisce. La coda tiene gli ultimi 4096: un raccoglitore che non legge perde i piu' vecchi invece di far crescere la memoria.
  - `val inputLevel: () -> Float` — 0–1, la voce di chi parla, dai fotogrammi del microfono. Si legge nel ciclo dei fotogrammi: nessuna ricomposizione.
  - `val outputLevel: () -> Float` — 0–1, la voce di Aria, da quello che l'audio sta suonando ([LiveAudioIo.outputLevel]): guida il fascio di P-78.
  - `fun setMuted(muted: Boolean)` — Chiude il microfono senza chiudere la sessione: al servizio va silenzio (§ 10, i 120 s).
  - `fun interrupt()` — Il tocco sulla Perla: Aria si zittisce subito, come quando le si parla sopra.
  - `fun setRoute(route: LiveRoute)` — Altoparlante, auricolare, cuffie.
  - `fun activity(start: Boolean)` — Solo con [LiveVad.Client]: la persona comincia ([start] vero) o smette di parlare.
  - `suspend fun pause(reason: LivePause)` — Una chiamata, la perdita del focus: microfono chiuso, Aria zitta, connessione chiusa pulita (la maniglia resta).
  - `suspend fun resume()` — Riprende dopo [pause] con la maniglia di ripresa.
  - `suspend fun close(reason: LiveEnd = LiveEnd.User): LiveSummary` — Chiude tutto (audio compreso) e restituisce il riepilogo. Una seconda chiamata restituisce lo stesso.
- `sealed interface LiveState`
  - `data object Connecting : LiveState`
  - `data object Listening : LiveState`
  - `data object Thinking : LiveState` — Fra la fine della voce (o la risposta a uno strumento) e il primo audio di Aria.
  - `data object Speaking : LiveState` — Aria parla: la Perla e' in `Answering`, col fascio di P-78 guidato da [LiveSession.outputLevel].
  - `data class UsingTools(val names: List<String>) : LiveState`
  - `data class Reconnecting(val attempt: Int) : LiveState`
  - `data class Paused(val reason: LivePause) : LiveState`
  - `data class Ended(val reason: LiveEnd) : LiveState`
- `sealed interface LiveEvent`
  - `data class Heard(val turnId: String, val text: String, val final: Boolean) : LiveEvent` — La trascrizione di chi parla; [final] quando il turno e' chiuso.
  - `data class Said(val turnId: String, val text: String, val final: Boolean) : LiveEvent` — Quello che Aria ha detto finora nel turno; [final] quando il turno e' chiuso.
  - `data class Interrupted(val turnId: String, val heardText: String, val playedMillis: Long, val exact: Boolean) : LiveEvent` — Aria interrotta: [heardText] e' solo quello che e' uscito dall'altoparlante. [exact] vero se il taglio viene dai tempi per parola del servizio; falso se e' in proporzione ai ms suonati (arrotondato alla parola prima).
  - `data class ToolStarted(val callId: String, val name: String) : LiveEvent`
  - `data class ToolCancelled(val callId: String, val alreadyRan: Boolean) : LiveEvent` — Il servizio ha annullato una chiamata: [alreadyRan] vero se lo strumento era gia' partito (la card resta con Annulla).
  - `data class ToolOrphaned(val callId: String, val name: String) : LiveEvent` — Uno strumento e' finito mentre la connessione si riapriva, o prima di una ripresa da una maniglia presa prima della chiamata: il servizio ripreso non conosce piu' quella chiamata. L'azione **e' stata fatta**: l'engine l'ha detto al modello come testo del cliente («non rifarla»), e l'app tiene la sua card con Annulla invece di ripeterla.
  - `data class Usage(val delta: LiveUsage, val total: LiveUsage) : LiveEvent`
  - `data class Warning(val kind: LiveWarning) : LiveEvent`
  - `data class Failed(val error: AiError) : LiveEvent` — Gli [AiError] di engine-ai: la chiave sbagliata, il 429, il modello ritirato, la rete.
- `sealed interface LiveWarning`
  - `data class EndingSoon(val millisLeft: Long) : LiveWarning` — Manca [millisLeft] al tetto di [LiveSessionConfig.maxDurationMillis].
  - `data object NoEchoCanceller : LiveWarning` — L'audio non ha la cancellazione dell'eco ([EchoCancel.None]): con l'altoparlante, il mezzo duplex (§ 4.4).
  - `data object Resumed : LiveWarning` — La connessione e' stata riaperta con la maniglia (dopo `goAway`, una rete caduta o una pausa).
  - `data class ModelFallback(val from: String, val to: String) : LiveWarning` — [from] non esiste per il servizio: si e' aperto [to], nella stessa apertura.
- `enum class LiveCertainty`
- `data class LiveUsage(val audioInMillis: Long = 0, val audioOutMillis: Long = 0, val audioInTokens: Long? = null, val audioOutTokens: Long? = null, val textInTokens: Long? = null, val textOutTokens: Long? = null, val cost: Long? = null, val certainty: LiveCertainty = LiveCertainty.ESTIMATED)` — I consumi. Il costo e' in **micro-unita'** della valuta del listino (5_000 = 0,005 $), mai in virgola mobile; null se il listino non ha il modello.
- `enum class LiveWho`
- `data class LiveTurn(val id: String, val who: LiveWho, val text: String, val interrupted: Boolean, val startedAt: Long)` — Un turno della conversazione, per la chat salvata. [text] di Aria interrotta e' solo la parte sentita.
- `data class LiveSummary(val durationMillis: Long, val usage: LiveUsage, val turns: List<LiveTurn>, val end: LiveEnd, val model: String)`
- `fun interface LiveToolHandler` — L'app esegue gli strumenti (con le sue regole: conferme, impostazioni, telefono bloccato); l'engine fa il giro col servizio.
  - `suspend fun run(call: LiveToolCall): LiveToolReply`
- `data class LiveToolCall(val callId: String, val name: String, val args: JsonObject, val execution: ToolExecution)`
- `sealed interface LiveToolReply`
  - `data class Done(val output: ToolOutput) : LiveToolReply`
  - `data class AwaitingTap(val prompt: ConfirmationText, val outcome: Deferred<ToolOutput>, val tapped: Deferred<Boolean>? = null) : LiveToolReply` — L'azione aspetta un tocco: l'engine risponde subito al modello «in attesa di conferma» (e Aria lo dice), poi, quando [outcome] arriva e Aria ha finito di parlare, gli manda l'esito vero. Un «sì» a voce non conta: decide [outcome]. Si costruisce di solito con [LiveTools.awaitingTap], sopra il cancello delle conferme dell'app.
  - `data class Refused(val reasonForModel: String) : LiveToolReply` — Lo strumento non si fa (il telefono bloccato, un'impostazione): [reasonForModel] e' la frase per il modello.
- `enum class LiveRoute`
- `enum class LivePause`
- `enum class LiveEnd`
- `sealed interface LiveRefusal` — Perche' la voce dal vivo non si apre: il tasto spento dice questo.
  - `data class FreeOnly(val provider: ProviderId) : LiveRefusal` — DC-26: con «Solo modelli gratuiti» acceso si apre solo Gemini Live.
  - `data class NotLive(val provider: ProviderId) : LiveRefusal` — Il servizio non ha una voce dal vivo nell'engine.
  - `data object FreeOnlyChain : LiveRefusal` — La catena trascrizione → modello → voce, coi gratuiti: esclusa (DC-17/DC-26).
  - `data object NoKey : LiveRefusal` — Nessuna chiave per il servizio.
  - `data class NoPrice(val model: String) : LiveRefusal` — Il listino non ha un prezzo valido (assente o scaduto) per [model]: «Non so quanto costa adesso».
  - `data class AudioUnavailable(val message: String) : LiveRefusal` — L'audio non si e' aperto (il permesso, il dispositivo).
  - `data class Service(val error: AiError) : LiveRefusal` — Il servizio ha rifiutato o non si e' raggiunto: chiave, modello, 429, rete.
- `class LiveOpenException(val reason: LiveRefusal) : Exception("voce dal vivo non aperta: $reason")`
- `sealed interface LiveAvailability` — Il risultato del cancello: un servizio pronto da aprire, o il motivo per cui non c'e'.
  - `data class Ready(val provider: LiveVoiceProvider) : LiveAvailability`
  - `data class Closed(val reason: LiveRefusal) : LiveAvailability`

## `engine-ai-live/ai/live/LiveAudioIo.kt`

- `data class PcmSpec(val sampleRate: Int, val channels: Int = 1)` — Il formato di un flusso PCM: sempre 16 bit little-endian, mono.
  - `fun millisOf(bytes: Int): Long` — I millisecondi di [bytes] byte in questo formato.
- `class PcmFrame(val pcm: ByteArray, val sampleRate: Int)` — Un fotogramma del microfono: PCM 16 bit little-endian mono, alla frequenza [sampleRate] (20–40 ms ciascuno).
  - `val millis: Long get()`
- `enum class EchoCancel` — Chi cancella l'eco: la sorgente da se' ([Platform]), l'effetto `AcousticEchoCanceler` acceso ([Effect]), nessuno ([None]).
- `data class LiveAudioReport(val echo: EchoCancel, val inputRate: Int, val route: LiveRoute)` — Cosa ha trovato l'audio all'apertura. Va nel registro diagnostico: niente audio, solo questo.
- `interface LiveAudioIo` — P-65a · **L'audio della voce dal vivo**, separato dalla sessione perche' la sessione si provi in JVM. Uno solo, qui in engine-ai-live. In questa parte c'e' il contratto e il finto (`FakeLiveAudioIo` nei testFixtures); l'implementazione Android (sorgente `VOICE_COMMUNICATION`, `MODE_IN_COMMUNICATION`, `AcousticEchoCanceler`, `AudioTrack` a 24 kHz, il focus, le cuffie) e' della P-65b.
  - `fun open(input: PcmSpec, output: PcmSpec, route: LiveRoute): LiveAudioReport` — Apre microfono e riproduzione. [input] e' la frequenza preferita (16 kHz), [output] quella del servizio (24 kHz). Un errore (il permesso, il dispositivo occupato) si lancia: la sessione non parte e lo dice.
  - `val frames: Flow<PcmFrame>` — I fotogrammi del microfono, finche' l'audio e' aperto. Si raccoglie una volta.
  - `fun play(pcm: ByteArray)` — Accoda [pcm] (16 bit, alla frequenza di uscita) alla riproduzione. Non blocca.
  - `fun flush(): Long` — Svuota **subito** la coda di riproduzione (l'interruzione: obiettivo silenzio entro 150 ms). Restituisce i ms davvero suonati **dall'apertura**, contati fino al taglio: la parte buttata non si conta.
  - `val playedMillis: Long` — I ms suonati dall'apertura, fino a adesso.
  - `fun outputLevel(): Float` — 0–1, il livello dei campioni nel momento in cui vanno all'altoparlante (non quando arrivano): guida il fascio di P-78.
  - `fun setRoute(route: LiveRoute): LiveRoute` — Cambia l'uscita; restituisce quella davvero scelta (cuffie staccate: l'altoparlante).
  - `fun close()` — Chiude tutto. Si puo' chiamare piu' volte; dopo, [frames] finisce.

## `engine-ai-live/ai/live/LiveProviders.kt`

- `class LiveKey(value: String)` — La chiave dell'utente per la voce dal vivo. **Non si legge da fuori dal modulo**, e il `toString` non la contiene: va solo nell'intestazione della richiesta (o nella richiesta del token effimero), mai nell'indirizzo ne' nei registri.
- `class LiveOptions(val transport: LiveTransport = LiveTransport.Default, val dispatcher: CoroutineDispatcher? = null, val clock: () -> Long = System::currentTimeMillis, val log: (String) -> Unit = {}, val setupTimeoutMillis: Long = 15_000, val reconnectDelaysMillis: List<Long> = listOf(500, 2_000, 5_000), tokens: LiveTokenMinter? = null)` — Come gira il servizio dal vivo. Di serie: il client WebSocket dell'engine, l'ora del telefono, un thread alla volta per sessione (tutto lo stato di una sessione vive su un solo esecutore). Le prove passano un trasporto finto, l'ora e il dispatcher del test.
- `object LiveProviders` — P-65a · **Il punto d'ingresso della voce dal vivo**, col cancello dentro. `ProviderFactory` di engine-ai resta com'e': la voce dal vivo e' un modulo a parte, e chi non la usa non la porta.
  - `val LIVE: Set<ProviderId>` — I servizi che hanno una voce dal vivo nell'engine.
  - `fun gate(provider: ProviderId, freeOnly: Boolean): LiveRefusal?` — Il cancello, da solo: null = aperto; altrimenti il motivo da dire sul tasto spento.
  - `fun turnChain(freeOnly: Boolean): LiveRefusal?` — Le mani libere a turni (la catena del § 2.2): coi gratuiti no (DC-17, confermata da DC-26).
  - `fun availability(provider: ProviderId, freeOnly: Boolean, key: LiveKey?, tariffs: LiveTariffBook, options: LiveOptions = LiveOptions()): LiveAvailability` — Il servizio dal vivo di [provider], dopo il cancello: [LiveAvailability.Ready] con un [LiveVoiceProvider] da aprire, o [LiveAvailability.Closed] col motivo. Non apre niente e non usa la rete.
  - `suspend fun open(provider: ProviderId, freeOnly: Boolean, key: LiveKey?, tariffs: LiveTariffBook, config: LiveSessionConfig, audio: LiveAudioIo, tools: LiveToolHandler, options: LiveOptions = LiveOptions()): LiveSession` — Il cancello, il listino e l'apertura in una chiamata.
  - `fun price(model: String, tariffs: LiveTariffBook, nowMillis: Long = System.currentTimeMillis()): LiveRefusal?` — Il prezzo per il tasto: null se [model] ha un prezzo valido adesso, altrimenti [LiveRefusal.NoPrice].
- `object LiveTools` — Gli strumenti dal vivo con la conferma col tocco.
  - `fun awaitingTap(gate: AiConfirmationGate, prompt: ConfirmationText, scope: CoroutineScope, action: suspend () -> ToolOutput): LiveToolReply.AwaitingTap` — Una risposta [LiveToolReply.AwaitingTap] sopra il cancello delle conferme dell'app ([AiConfirmationGate]): la card compare (`gate.current`), e [action] parte **solo** al tocco su Conferma. Un no o il tempo scaduto danno al modello un esito che dice di non averlo fatto. [scope] e' quello della sessione dell'app: chiuderlo ferma l'attesa.
- `fun interface LiveTokenMinter` — Chi chiede un token effimero per il WebSocket. La chiave ([LiveKey]) non si legge da fuori dal modulo: un richiedente dell'app (un server suo, una prova) restituisce un token senza vederla.
  - `suspend fun mint(key: LiveKey): String`

## `engine-ai-live/ai/live/LiveTariff.kt`

- `data class LiveTariff(val model: String, val currency: String, val audioInPerMinute: Long, val audioOutPerMinute: Long, val audioInPerMillion: Long, val audioOutPerMillion: Long, val textInPerMillion: Long, val textOutPerMillion: Long, val verifiedOn: String, val source: String, val freeTier: Boolean = true, val freeTierImprovesProducts: Boolean = true, val maxAgeDays: Int? = null)` — P-65a · **Il prezzo di un modello dal vivo**, in micro-unita' intere della valuta (5_000 = 0,005 $), come `TariffProof` di PampAI: mai virgola mobile. Il servizio non dice il prezzo dalle API: lo dice il listino, con la data in cui e' stato letto ([verifiedOn], `yyyy-MM-dd`) e la pagina da cui viene ([source]).
- `enum class LiveTariffOrigin` — Il listino viene dalla copia di serie del modulo ([LiveTariffBook.BUILT_IN]) o dalla configurazione remota dell'app.
- `class LiveTariffBook(val tariffs: List<LiveTariff>, val maxAgeDays: Int = DEFAULT_MAX_AGE_DAYS, val origin: LiveTariffOrigin = LiveTariffOrigin.BuiltIn)` — P-65a · **Il listino dal vivo**: un prezzo per modello. Un prezzo vale [maxAgeDays] giorni (o quelli della sua riga, [LiveTariff.maxAgeDays]) a contare da [LiveTariff.verifiedOn]: il giorno della lettura e' il primo, quindi con 120 giorni l'ultimo valido e' il 120°, e il giorno dopo no. I giorni sono quelli del fuso del telefono.
  - `fun valid(model: String, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): LiveTariff?` — Il prezzo di [model], solo se c'e' e non e' scaduto a [nowMillis] nel fuso [zone]. Una data di lettura nel futuro di piu' di un giorno (un orologio indietro) non vale: nel dubbio si chiude.
  - `companion object`
    - `const val DEFAULT_MAX_AGE_DAYS`
    - `const val GEMINI_PRICING` — La pagina dei prezzi di Gemini (ai.google.dev/gemini-api/docs/pricing rimanda qui).
    - `val BUILT_IN: LiveTariffBook` — La copia di serie, letta il 12/12/2026 su [GEMINI_PRICING] (livello a pagamento, per milione di token in USD): audio in entrata 3,00 o 0,005 $/min, in uscita 12,00 o 0,018 $/min, testo 0,75 e 4,50. `gemini-3.8-live` ha la stessa riga (con 3.8 Extended Thinking e 3.1 Flash Live Preview). Il livello gratuito c'e' («Free of charge») e i suoi dati «migliorano i prodotti» di Google.
    - `fun parse(json: String): LiveTariffBook?` — Il listino dalla configurazione remota, **validato**: null se qualcosa non torna (JSON rotto, una valuta che non e' di tre lettere, un prezzo negativo o enorme, una data illeggibile, una fonte che non e' `https://`, un modello doppio). Un listino a meta' non si usa: o tutto, o niente.
    - `fun resolve(remoteJson: String?, builtIn: LiveTariffBook = BUILT_IN): LiveTariffBook` — Il listino da usare. Se il remoto c'e' ed e' valido ([parse]), per ogni modello vale **la riga letta piu' di recente** fra il remoto e [builtIn] (a pari data, il remoto); ogni riga tiene i suoi giorni di validita', cosi' il `maxAgeDays` del remoto vale solo per le righe remote. Un remoto rotto, o piu' vecchio, non toglie la copia di serie.
- `data class LiveEstimate(val currency: String, val listenPerMinute: Long, val speakPerMinute: Long, val minutes: Int, val speakingPercent: Int, val forMinutes: Long, val atLeast: Boolean = true)` — Quanto costa a stima, per il foglio della prima volta: [listenPerMinute] mentre si ascolta, [speakPerMinute] mentre Aria parla (l'audio in uscita, piu' quello in entrata che il microfono continua a mandare), [forMinutes] minuti contando che Aria parli il [speakingPercent] % del tempo. Micro-unita' di [currency].
- `data class LiveNotice(val estimate: LiveEstimate?, val costIfBilling: Boolean, val privacyFreeTier: Boolean)` — Cosa dice il foglio della prima volta (DC-26). [estimate] null = il costo non c'e' (la chiave e' gratuita); [costIfBilling] vero = il costo vale solo «se la tua chiave ha la fatturazione attiva» (non lo sappiamo: le API non lo dicono); [privacyFreeTier] vero = l'avviso «col livello gratuito Google puo' usare la voce per migliorare i suoi prodotti».
- `object LiveCosts`
  - `fun estimate(tariff: LiveTariff, minutes: Int = 10, speakingPercent: Int = 40): LiveEstimate` — La stima di [tariff] per [minutes] minuti, con Aria che parla il [speakingPercent] % del tempo (il 40 % della proposta).
  - `fun notice(tariff: LiveTariff, billing: AiKeyBilling, freeOnly: Boolean): LiveNotice` — Il foglio della prima volta con DC-26. Lo stato della chiave e' quello che l'utente ha detto in «Chiavi» ([AiKeyBilling]): le API di Gemini non dicono se una chiave ha la fatturazione.

## `engine-ai-live/ai/live/LiveTransport.kt`

- `interface LiveSocket` — Un canale WebSocket aperto, visto dalla sessione: messaggi di testo in entrata e in uscita, e la chiusura col codice. I messaggi binari del servizio (Gemini li manda anche cosi') arrivano come testo UTF-8.
  - `suspend fun receive(): String?` — Il prossimo messaggio, o null quando il canale si e' chiuso: allora ci sono [closeCode] e [closeReason].
  - `suspend fun send(text: String)` — Manda un messaggio di testo. Un canale gia' chiuso lancia `IOException`.
  - `fun close(code: Int = 1000, reason: String = "")` — Chiude il canale (di serie 1000, chiusura normale). Si puo' chiamare piu' volte e non aspetta mai una scrittura.
  - `val closeCode: Int?` — Il codice di chiusura: 1006 se la rete e' caduta senza un frame di chiusura; null finche' e' aperto.
  - `val closeReason: String?`
- `fun interface LiveTransport` — Apre un [LiveSocket]. Di serie ([LiveTransport.Default]) e' il client WebSocket dell'engine; le prove ne danno uno finto (`FakeLiveTransport` nei testFixtures). L'indirizzo **non porta mai la chiave**: le credenziali stanno in [headers].
  - `suspend fun connect(url: String, headers: Map<String, String>): LiveSocket`
  - `companion object`
    - `val Default: LiveTransport` — Il client RFC 6455 dell'engine, senza librerie: testo, binario come testo, frammenti, ping/pong col tetto del pong, tetti di tempo su apertura, stretta di mano e scrittura, chiusura che non aspetta.
- `class LiveHandshakeException(val httpCode: Int, val body: String) : IOException("apertura del canale rifiutata: HTTP $httpCode")` — L'apertura del canale rifiutata con un codice HTTP ([httpCode]); [body] e' corto e senza chiavi.
