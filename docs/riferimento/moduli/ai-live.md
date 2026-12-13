<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-live.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-ai-live

**La voce dal vivo** (P-65a, 12/12/2026): una conversazione a voce continua con l'assistente, interrompibile parlando,
sopra **Gemini Live** (`BidiGenerateContent` su WebSocket). Il modulo fa il dialetto del servizio (setup, audio a 16 kHz,
interruzione, strumenti per id, ripresa dopo `goAway`, compressione, consumi), tiene il **listino** con data e fonte e
contiene il **cancello DC-26**. Pacchetto `dev.antigravity.fluidengine.ai.live`. **Opt-in**; porta [`engine-ai`](ai-orchestrator.md)
(`ProviderId`, `ToolSpec`, `ToolOutput`, `AiError`, `AiConfirmationGate`) e nessuna libreria: il WebSocket è un client
RFC 6455 minimo scritto nel modulo, perché `engine-net` non ne ha uno.

Catalogo completo delle firme: [`../api/ai-live.md`](../api/ai-live.md).

In questa parte (P-65a) c'è **l'API, il dialetto e i finti**. L'audio Android (`LiveAudioIo` con
`VOICE_COMMUNICATION`, la cancellazione dell'eco, `AudioTrack` a 24 kHz, le cuffie, il focus) e il pannello
FluidLiveVoice sono della **P-65b**.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| sapere se il tasto «Parla dal vivo» è acceso, e perché no | `LiveProviders.availability(provider, freeOnly, key, tariffs)` → `Ready` o `Closed(reason)`; il prezzo: `LiveProviders.price(model, tariffs)` |
| aprire la sessione | `(availability as LiveAvailability.Ready).provider.open(config, audio, tools)`, oppure `LiveProviders.open(...)` in una chiamata |
| il listino (copia di serie + configurazione remota validata) | `LiveTariffBook.resolve(remoteJson)`; quella di serie è `LiveTariffBook.BUILT_IN` |
| il foglio della prima volta (costo o avviso sulla privacy, DC-26) | `LiveCosts.notice(tariff, billing, freeOnly)` e `LiveCosts.estimate(tariff)` |
| uno strumento che chiede un tocco | `LiveTools.awaitingTap(gate, ConfirmationText(…), scope) { esegui() }` |
| la Perla | `session.state` (Listening, Thinking, Speaking, UsingTools…), `session.inputLevel` e `session.outputLevel` letti nel ciclo dei fotogrammi |
| i sottotitoli e la chat salvata | gli eventi `LiveEvent.Heard` / `Said` / `Interrupted`, e `LiveSummary.turns` da `close()` |
| i consumi | gli eventi `LiveEvent.Usage` (`total.cost` in micro-unità) e `LiveSummary.usage` |
| provare senza rete né chiave | `FakeLiveVoiceProvider(liveScript { … }, testScheduler)` e `FakeLiveAudioIo` dai testFixtures |

## Il confine (§ 3.1 della richiesta)

| Pezzo | Dove |
|---|---|
| sessione, WebSocket, setup, ripresa, `goAway`, compressione, riconnessione | **engine-ai-live** |
| ricampionamento a 16 kHz, livelli 0–1, svuotamento all'interruzione | **engine-ai-live** (la sessione), sopra il contratto `LiveAudioIo` |
| microfono, cancellazione dell'eco, riproduzione, cuffie, focus | `LiveAudioIo` Android: **P-65b** (qui solo il contratto e il finto) |
| interruzione e taglio della trascrizione a quello che si è sentito | **engine-ai-live** |
| strumenti: dichiarazioni, `toolCall` → `toolResponse` per id, `toolCallCancellation` | **engine-ai-live**; quali strumenti e con che regole (conferme, telefono bloccato) li decide **l'app** in `LiveToolHandler` |
| consumi: token per tipo dal servizio, o stima dai secondi | **engine-ai-live** |
| il listino con data e fonte, aggiornabile da remoto | **engine-ai-live** (`LiveTariffBook`); l'app passa il JSON della sua configurazione remota |
| il cancello DC-26 | **engine-ai-live** (`LiveProviders`); `ProviderFactory` di engine-ai non cambia |
| la Perla dal vivo, il pannello, i sottotitoli | `engine-ai-ui`, **P-65b** (`Speaking` = `Answering` col fascio di P-78 su `outputLevel`) |
| servizio in primo piano, permesso del microfono, foglio del costo, trascrizione nella chat, tetto del giorno | **l'app** |

## Il cancello DC-26

- **«Solo modelli gratuiti» acceso:** si apre **solo Gemini Live** (ha un livello gratuito). Ogni altro servizio dal vivo
  resta chiuso con `LiveRefusal.FreeOnly(provider)`; le mani libere a turni (trascrizione → modello → voce) restano
  escluse: `LiveProviders.turnChain(freeOnly = true)` dà `LiveRefusal.FreeOnlyChain`. Il foglio mostra l'avviso sulla
  privacy (`LiveNotice.privacyFreeTier`).
- **Interruttore spento:** nessun cancello. Resta chiuso solo un servizio che nell'engine non ha la voce dal vivo
  (`LiveRefusal.NotLive`: oggi tutti tranne Gemini).
- **Il prezzo:** senza un prezzo valido per il modello da aprire la sessione **non si apre** (`LiveRefusal.NoPrice`,
  «Non so quanto costa adesso»), prima di toccare l'audio o la rete. Un prezzo vale `maxAgeDays` (120 di serie) dalla
  data in cui è stato letto.

## Ricette per PampAI

### Aprire

```kotlin
val tariffs = LiveTariffBook.resolve(remoteConfig.string("liveTariffs"))     // validato; se rotto, la copia di serie
when (val a = LiveProviders.availability(ProviderId.GEMINI, freeOnly, geminiKey?.let(::LiveKey), tariffs)) {
  is LiveAvailability.Closed -> showDisabled(a.reason)                         // FreeOnly, NotLive, NoKey
  is LiveAvailability.Ready -> {
    val config = LiveSessionConfig(
      models = remoteConfig.liveModels(),                                      // ["gemini-4-live", "gemini-3.8-live"]
      systemInstruction = prompt,                                              // con le regole del telefono bloccato
      context = chatTail,                                                      // accorciata dall'app: solo il testo
      tools = catalog.liveSpecs(),                                             // niente longRunning, niente pagine intere
      asyncTools = emptySet(),                                                 // le letture restano sincrone
    )
    val session = try {
      a.provider.open(config, audio, handler)                                  // dopo servizio in primo piano e focus
    } catch (e: LiveOpenException) {
      return showRefused(e.reason)                                             // NoPrice, AudioUnavailable, Service(AiError)
    }
    scope.launch { session.events.collect(::onLiveEvent) }                     // un solo raccoglitore
  }
}
```

L'ordine dei modelli lo dà l'app; l'engine apre il primo e, **solo** se il servizio risponde «modello inesistente»,
prova il successivo nella stessa apertura: lo dice `LiveWarning.ModelFallback(from, to)` e `session.model`. Un altro errore
(chiave, quota, richiesta) non fa provare la riserva.

### Strumenti con la conferma col tocco

```kotlin
val handler = LiveToolHandler { call ->
  if (phoneLocked() && call.name !in lockCatalog) return@LiveToolHandler LiveToolReply.Refused("il telefono è bloccato: chiedi di sbloccarlo")
  val tool = registry.find(call.name) ?: return@LiveToolHandler LiveToolReply.Refused("strumento sconosciuto")
  if (tool.needsConfirmation) {
    val prompt = tool.describe(call.args, ctx) ?: ConfirmationText("Confermi?")
    LiveTools.awaitingTap(gate, prompt, sessionScope) { tool.run(call.args, ctx, call.execution) }
  } else {
    LiveToolReply.Done(tool.run(call.args, ctx, call.execution))
  }
}
```

1. Il modello chiama lo strumento; l'app risponde `AwaitingTap`. La card compare (`gate.current`).
2. L'engine risponde **subito** al servizio con `{"stato": "in_attesa_di_conferma", "conferma": …}`: Aria dice «te l'ho
   messo sullo schermo, tocca Conferma». **Un «sì» a voce non conta**: decide solo l'esito di `AwaitingTap.outcome`.
3. Al tocco lo strumento parte; quando **Aria ha finito di parlare** (`turnComplete`) l'engine manda l'esito al modello
   come testo del cliente (`clientContent`, `turnComplete: true`), e Aria lo dice. Senza tocco entro
   `confirmTimeoutMillis` (60 s, come `AiConfirmationGate`) il modello riceve «non fatto».
   **La finestra copre il tocco, non l'azione:** `LiveTools.awaitingTap` segnala il tocco a parte
   (`AwaitingTap.tapped`); dopo un sì l'azione non viene mai interrotta dalla sessione, e se non finisce entro
   `toolTimeoutMillis` il modello sente che l'esito non è noto (non «non fatto»). Un `AwaitingTap` costruito a mano senza
   `tapped` aspetta conferma più azione, e allo scadere dice lo stesso «esito non noto».
4. `toolCallCancellation`: uno strumento **non ancora partito** non parte (`ToolCancelled(alreadyRan = false)`), una
   conferma in attesa si ritira (`false`); uno **già partito**, o una conferma già toccata, dà
   `ToolCancelled(alreadyRan = true)` e l'azione confermata non si annulla: la card resta con Annulla e l'app dice
   «l'avevo già fatto».
5. **Uno strumento che finisce mentre la connessione si riapre**, o prima di una ripresa da una maniglia presa prima
   della chiamata: il servizio ripreso non conosce più quella chiamata. L'engine dice l'esito al modello come testo del
   cliente («è già stato fatto, non rifarlo») ed emette `LiveEvent.ToolOrphaned(callId, name)`: l'app tiene la card con
   Annulla e non ripete l'azione. Dopo la ripresa lo stato viene dagli strumenti ancora in corso, non da quello di prima.

Il controllo del telefono bloccato sta **nel `LiveToolHandler`**, quando lo strumento parte: le dichiarazioni mandate
all'apertura restano quelle.

### Interruzione

- **Parlando sopra:** il servizio manda `interrupted`; l'engine svuota l'altoparlante **nello stesso giro** (prima di
  leggere altro), torna in `Listening` ed emette `Interrupted(turnId, heardText, playedMillis, exact)`.
- **Toccando la Perla:** `session.interrupt()` fa lo stesso, poi manda un testo del cliente con `turnComplete: false`
  (ferma la generazione senza chiedere una risposta nuova) e butta il resto del turno finché il servizio non lo chiude.
- **I turni della chat:** la trascrizione della persona arriva «senza un ordine garantito», anche dopo il primo audio di
  Aria. Il turno della persona resta aperto finché quello di Aria non si chiude (o finché il servizio non segnala con
  `voiceActivity` `ACTIVITY_START` che la persona ricomincia a parlare), e nella chat va sempre prima della risposta
  (`Heard(final)` prima di `Said(final)`). Un turno di Aria senza parole sentite non diventa una riga vuota.
- **La trascrizione salvata** di Aria interrotta è solo `heardText`: coi tempi per parola (`wordTimestamps = true`, da
  accendere solo dopo la prova col servizio vero) il taglio è esatto, senza è in proporzione ai ms suonati, arrotondato
  alla parola prima (`exact = false`).

### Consumi

- `LiveEvent.Usage(delta, total)`: con `usageMetadata` per tipo (`promptTokensDetails`/`responseTokensDetails`, il
  ragionamento come testo in uscita) la certezza è `REPORTED`; senza, la stima dai secondi mandati e ricevuti è
  `ESTIMATED` (a ogni fine turno). `cost` è in **micro-unità** della valuta del listino, arrotondato verso l'alto. Al
  primo `usageMetadata` per tipo la stima della parte di prima resta nel conto: `total.cost` non scende mai e `delta.cost`
  non è mai negativo (il riporto nel `BudgetLedger` resta giusto). Entrano anche i token degli strumenti
  (`toolUsePromptTokensDetails`); i conti non traboccano (un prezzo assurdo resta al massimo).
- Per la prenotazione nel `BudgetLedger`: `LiveCosts.estimate(tariff, minutes = 30)` per la durata massima; il riporto
  ogni minuto si fa con l'ultimo `total`.
- La stima del foglio è un «almeno» (`LiveEstimate.atLeast`): il contesto che il servizio forse rilegge a ogni turno non
  è dentro (vedi le risposte qui sotto).

### Durata, pause, ripresa

- **Una sola macchina delle riprese**, con un solo tentativo vivo alla volta: `goAway`, rete caduta e `resume()` passano
  tutte di lì.
- `goAway` (ogni ~10 minuti) ha la precedenza: l'engine apre un canale nuovo **con la maniglia** mentre il vecchio parla
  ancora, e chiude il vecchio **solo dopo il `setupComplete` del nuovo**; i fotogrammi del microfono di quel mezzo secondo
  restano in coda e partono dopo, in ordine. Se intanto il servizio chiude il vecchio, non parte una seconda
  riconnessione. Se il nuovo non viene su (per esempio la sessione doppia sulla stessa maniglia, chiusa con 1008
  `ALREADY_EXISTS`, che l'engine tratta come transitoria), l'engine chiude il vecchio e riprova come per una rete caduta.
  `Warning(Resumed)`.
- Rete caduta (1006, un 1011 che non è la quota, il 1008 per inattività o `ALREADY_EXISTS`): `Reconnecting(1..3)` con le
  attese 0,5 / 2 / 5 s; ogni tentativo (connessione e `setupComplete`) ha al più `setupTimeoutMillis` (15 s), quindi
  `Failed(AiError.Network)` e `Ended(Network)` arrivano al più tardi dopo circa 52 s. L'audio di quel tempo si perde; senza
  maniglia la sessione riparte nuova e riceve di nuovo la chat iniziale. Nelle riprese il prezzo non si ricontrolla.
- **Il client WebSocket scopre la rete morta** anche senza chiusura TCP: un ping dopo 15 s senza niente dal servizio, e la
  chiusura (1006, quindi la ripresa) se poi per 10 s non arriva niente; una scrittura ferma oltre 10 s chiude allo stesso
  modo. La sua `close()` non aspetta mai una scrittura bloccata: il socket si chiude comunque dopo 2 s.
- `pause(LivePause.Call)` ferma anche una ripresa in corso (il canale in apertura si chiude), chiude il canale pulito (il
  servizio chiuderebbe dopo 120 s senza niente) e resta in `Paused`; `resume()` riapre con la maniglia (valida 2 ore).
- Annullare `open()` o chiudere la sessione mentre si aspetta un `setupComplete` chiude anche quel canale e l'audio.
- Il tetto dell'app (`maxDurationMillis`, 30 min) con l'avviso un minuto prima (`EndingSoon`); la compressione a
  finestra scorrevole resta accesa, se no Gemini chiude a 15 minuti.

### Prove dell'app (testFixtures)

```groovy
// build.gradle dell'app; gradle.properties: android.experimental.enableTestFixturesKotlinSupport=true
testImplementation testFixtures(project(':engine-ai-live'))
```

```kotlin
@Test fun conversazione() = runTest {
  val script = liveScript {
    onUserSpeech { hear("Ciao Aria"); say("Ciao Alessio, dimmi", millis = 800) }
    onUserSpeech { say("Allora, ti dicevo che domani", millis = 2_000); interruptAfter(600) }
    toolCall("crea_promemoria", args = buildJsonObject { put("testo", "dentista") })
    goAway(timeLeft = 5_000); resumeWithHandle()
    dropConnection(); usage(audioIn = 1_500, audioOut = 600)
  }
  val provider = FakeLiveVoiceProvider(script, testScheduler)
  val audio = FakeLiveAudioIo(clock = liveTestClock(testScheduler))
  val session = provider.open(config, audio, handler)
  audio.push(frame)                       // il microfono «sente»
  advanceTimeBy(1_000)
  // script.log.toolResponses, script.log.setups, audio.flushes, audio.played …
  session.close()
}
```

Il servizio finto è **la sessione vera dell'engine** (passata dal cancello) con un WebSocket finto: dall'altra parte uno
script costruito sullo schema dei messaggi della documentazione (`GeminiLiveMessages`), mai con risposte vere. **Non fa
mai rete:** anche il token effimero (quando una prova fa rifiutare l'intestazione con `transport.refuse`) viene da un
`LiveTokenMinter` finto, sostituibile col parametro `tokens`. `freeOnly` e `service` passano davvero dal cancello:
`FakeLiveVoiceProvider(script, testScheduler, freeOnly = true, service = ProviderId.OPENROUTER).open(…)` lancia
`LiveOpenException(LiveRefusal.FreeOnly)` come `LiveProviders.open`.
`FakeLiveAudioIo` suona in tempo reale sull'orologio della prova, così `flush()` dice quanto si è sentito.

## Il dialetto Gemini Live

- **Indirizzo:** `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent`,
  la chiave in `x-goog-api-key`. Se l'apertura non la accetta (HTTP 401/403, o una chiusura 1008 per credenziali prima di
  `setupComplete`) l'engine chiede un **token effimero** (`POST /v1beta/auth_tokens`, chiave nell'intestazione, `uses: 1`,
  30 minuti) e apre `…BidiGenerateContentConstrained` con `Authorization: Token …`. **Mai `?key=` né `?access_token=`.**
  Una chiave «not valid» è `AiError.Unauthorized` e non fa chiedere il token. Il token si tiene per le riprese (finché ha
  meno di 25 minuti); una sessione nuova ne chiede uno nuovo. Un'app con un suo server dei token lo passa in
  `LiveOptions(tokens = …)`.
- **Il trasporto:** `LiveTransport.Default` vuole `wss://`; `ws://` in chiaro solo verso il telefono stesso (loopback) e
  senza intestazioni, cioè mai con una credenziale. La connessione e la stretta di mano (TLS con SNI e controllo del nome
  come HTTPS, poi HTTP) hanno 15 s ciascuna e si possono annullare. I frame che la RFC 6455 vieta chiudono il canale (1002,
  1007 per un testo non UTF-8, 1009 oltre 8 MB); la coda dei messaggi in arrivo è limitata.
- **Setup:** `models/<id>`, `responseModalities: [AUDIO]`, `speechConfig.languageCode` (e la voce se c'è),
  `systemInstruction`, `tools[].functionDeclarations` con lo schema filtrato da `GeminiSchema.sanitize` e `behavior`
  esplicito (`BLOCKING` di serie, `NON_BLOCKING` per `asyncTools`), `realtimeInputConfig` (VAD del server con
  `START_OF_ACTIVITY_INTERRUPTS`, oppure disattivato per `LiveVad.Client`), `sessionResumption` (con la maniglia nelle
  riprese), `contextWindowCompression.slidingWindow`, `inputAudioTranscription` e `outputAudioTranscription`. Niente
  `thinkingConfig`: il minimo è il default di `gemini-4-live` e `gemini-3.8-live` non lo accetta.
- **La chat iniziale:** dopo `setupComplete`, prima del microfono, come `clientContent` (solo testo, `user` e `model`). Sui
  modelli 3.8 e 3.1 il setup porta `historyConfig.initialHistoryInClientContent: true` e la storia si chiude con
  `turnComplete: true` (il servizio non risponde); su `gemini-4-live` va con `turnComplete: false`. **Da confermare col
  servizio vero** (P-65b): la riserva di serie è un 3.8.
- **Audio:** in uscita fotogrammi PCM 16 bit a 16 kHz in base64 (`realtimeInput.audio`, `audio/pcm;rate=16000`); dal
  microfono a 48 kHz (o 44,1) la sessione ricampiona con un passa-basso prima di scartare i campioni. In entrata
  `modelTurn.parts[].inlineData` a 24 kHz. Col muto al servizio va silenzio della stessa durata.
- **Errori dalla chiusura:** 1007 → `BadRequest` (mai la riserva, anche se il motivo nomina il modello); 1008 → credenziali
  (`Unauthorized`), modello inesistente (`BadRequest` con `MODEL_UNAVAILABLE`, l'unico caso che fa passare alla riserva:
  `is not found for API version`, `not supported for bidiGenerateContent`, o NOT_FOUND col modello), `ALREADY_EXISTS`
  (transitorio) o altro; 1011 con la quota → `RateLimited` (niente riconnessione), altrimenti si riprova; 1006 → rete. Un
  HTTP 404 dell'apertura non è «modello inesistente»: il modello non è ancora stato mandato. Il motivo, anche per gli
  errori HTTP dell'apertura, passa da `AiErrorMapper.shorten` dopo aver tolto i token effimeri (`auth_tokens/…`,
  `Token …`).
- **Registri:** `LiveOptions.log` riceve solo stati, codici, durate, modelli e `EchoCancel`. Niente audio, testo,
  chiave o token; `toString` di configurazione, eventi e turni contano i caratteri invece di scriverli.

## Per PampAI: le risposte del passo 0 (§ 10)

Lette il 12/12/2026 sulla documentazione pubblica (gli indirizzi `ai.google.dev/...` rimandano ad
`aistudio.google.com/...`), senza chiamate e senza chiavi. «Da verificare» = la documentazione non basta: si prova col
servizio vero nella P-65b.

**3 · La chiave sul WebSocket.** La guida del WebSocket mostra **solo** `?key=` nell'indirizzo; i token effimeri vanno in
`access_token` o nell'intestazione `Authorization: Token …`. `x-goog-api-key` è documentata per le chiamate REST (anche per
creare i token effimeri), non per l'apertura del WebSocket: **da verificare**. L'engine usa l'intestazione e, se non è
accettata, passa da solo al token effimero in `Authorization`; non mette mai la chiave nell'indirizzo, quindi non può
finire negli URL dei registri di rete. Fonti: https://aistudio.google.com/docs/live-api/get-started-websocket,
https://aistudio.google.com/docs/live-api/ephemeral-tokens, https://aistudio.google.com/api-reference/live (sezione
«Ephemeral authentication tokens»), https://aistudio.google.com/docs/api-key.

**4 · Le conferme col tocco.** `NON_BLOCKING` con `scheduling` (`INTERRUPT`, `WHEN_IDLE`, `SILENT`) c'è su `gemini-4-live`
(ragionamento minimo) e `gemini-3.8-live`, ma `scheduling` sta **nella** risposta di una chiamata, abbinata per id: una
seconda risposta per lo stesso id non è documentata (**da verificare**). Il testo del cliente (`clientContent`) è
supportato per tutta la sessione, e con `turnComplete: true` fa rispondere il modello, ma «interrompe la generazione in
corso». L'engine quindi risponde subito «in attesa di conferma» e manda l'esito come testo del cliente **dopo**
`turnComplete`: è `WHEN_IDLE` fatto dall'engine, con messaggi documentati su tutti e due i modelli. Che il modello lo dica
bene è **da verificare**. Fonti: https://aistudio.google.com/docs/live-api/tools («Asynchronous function calling»),
https://aistudio.google.com/api-reference/live (`BidiGenerateContentClientContent`),
https://aistudio.google.com/docs/live-api/capabilities (tabella dei modelli, «Client content»).

**5 · Il tocco sulla Perla.** Il riferimento dice che un `clientContent` «will interrupt any current model generation»;
sui 3.8 e 3.1 `turnComplete: true` la interrompe «unconditionally». Col VAD del cliente si usa `activityStart`. L'engine
svuota l'altoparlante, manda un testo del cliente con `turnComplete: false` (ferma senza chiedere una risposta nuova) e
butta il resto del turno. Che `turnComplete: false` fermi davvero `gemini-4-live` è **da verificare**. Fonti:
https://aistudio.google.com/api-reference/live, https://aistudio.google.com/docs/live-api/capabilities.

**6 · La trascrizione di Aria tagliata.** `wordTimestamp` è un campo di `AudioTranscriptionConfig`, il tipo sia di
`inputAudioTranscription` sia di `outputAudioTranscription`, e le trascrizioni hanno `startOffset`/`endOffset` «rispetto
all'inizio dell'audio»; che valga per l'uscita, e rispetto a quale audio, **non è detto: da verificare** (per questo
`wordTimestamps` è spento di serie: un parametro rifiutato chiude con 1007). Il taglio in proporzione va bene come
ripiego, ed è quello di serie. In più: all'interruzione «only the information already sent to the client is retained in
the session history», cioè nel contesto resta anche l'audio mandato e non ancora suonato. Fonti:
https://aistudio.google.com/api-reference/live (`AudioTranscriptionConfig`, `BidiGenerateContentTranscription`),
https://aistudio.google.com/docs/live-api/capabilities («Voice Activity Detection»).

**7 · I consumi.** `usageMetadata` può stare in ogni messaggio del servizio, e la guida dice che arriva
«periodicamente», non a ogni turno: **da verificare** quanto spesso, e se ogni messaggio porta il pezzo nuovo (l'engine
somma, come per un delta) o il totale. I dettagli per tipo ci sono (`promptTokensDetails`, `responseTokensDetails` con
`modality` e `tokenCount`; `thoughtsTokenCount`). Se il contesto si paga a ogni turno: `promptTokenCount` è «the total
effective prompt size», quindi probabilmente sì, ma la pagina dei prezzi non lo dice: **da verificare**; per questo la
stima è un «almeno». Fonti: https://aistudio.google.com/api-reference/live (`LiveUsageMetadata`),
https://aistudio.google.com/api-reference/live/bidi-generate-content, https://aistudio.google.com/docs/live-api/capabilities
(«Token count»), https://aistudio.google.com/docs/pricing.

**9 · Gli strumenti a sessione aperta.** Su `gemini-4-live` **sì**: il messaggio `contextUpdate` (`send_context_update`)
sostituisce gli strumenti o il prompt di sistema senza riconnettere (lista vuota = nessuno strumento). Per gli altri
modelli la pagina della sessione dice che la configurazione, tranne il modello, si cambia alla ripresa con la maniglia.
L'engine in questa parte **non** usa `contextUpdate`: resta il controllo quando lo strumento parte (`Refused`), che serve
comunque. Fonti: https://aistudio.google.com/docs/live-api/session-management («Mid-session instruction and tool
updates»), https://aistudio.google.com/api-reference/live/bidi-generate-content.

**10 · Il muto lungo e i 120 s.** Dopo 120 s senza messaggi del cliente il servizio chiude con 1008 («Session closed due
to client inactivity.», nessun `goAway`); il ping del WebSocket non conta, e `audioStreamEnd` da solo non basta. La
documentazione dà due strade: chiudere pulito e riaprire quando l'input riprende, **oppure mandare silenzio PCM a 16 kHz**
(«billed at standard audio input token rates»). L'engine col muto manda silenzio (al listino di serie 0,005 $/min, gratis
col livello gratuito); per una pausa lunga c'è `pause()`/`resume()` con la maniglia (2 ore). Fonti:
https://aistudio.google.com/docs/live-api/session-management («Client inactivity timeout»),
https://aistudio.google.com/api-reference/live («WebSocket close codes»).

**13 · La riserva.** Decisa: l'ordine lo dà l'app, l'engine prova il successivo **nella stessa apertura** solo per
«modello inesistente», e lo segnala. La pagina degli errori mappa `404 NOT_FOUND` e «unsupported model/region» sulla
chiusura 1008 e per `model_not_found` consiglia «fall back to a different model»; il testo esatto del motivo della
chiusura **non è documentato**: l'engine riconosce le frasi di Gemini REST (`is not found for API version`,
`not supported for bidiGenerateContent`, o `NOT_FOUND` col modello), **da verificare** col servizio. Fonte:
https://aistudio.google.com/docs/api-errors («Live API WebSocket close codes»).

**In più · Dall'API si capisce se la chiave ha la fatturazione?** **No.** Il livello (Free, Tier 1–3) è del conto di
fatturazione del progetto e si vede solo in AI Studio (pagina «Projects», colonna «Billing Tier»; pagina «Billing»);
nessuna chiamata documentata lo restituisce. Si potrebbe indovinare dai limiti (per `gemini-4-live`: 65 000 token al minuto
col livello gratuito, 250 000 col Tier 1), ma non è affidabile. Resta la risposta dell'utente in «Chiavi»
(`AiKeyBilling`), che `LiveCosts.notice` usa. Fonti: https://aistudio.google.com/docs/billing («Verify billing status»),
https://aistudio.google.com/docs/rate-limits.

**Nota sul R10 (dopo la revisione):** per la chat iniziale sui modelli 3.8 e 3.1 la guida chiede
`historyConfig.initialHistoryInClientContent` («For Gemini 3.8 and 3.1 models, if you want to seed initial conversation
history using `send_client_content` before starting a realtime stream…», https://aistudio.google.com/docs/live-api/capabilities,
«Incremental content updates»). L'engine lo manda; che `gemini-3.8-live`, la riserva di serie, tratti così la storia è
**da confermare col servizio vero**.

**Altri fatti letti** (stesse pagine): la Live API è «in preview»; connessione di ~10 minuti, maniglia valida 2 ore dopo
la fine della sessione, sessione solo audio di 15 minuti senza compressione; un `goAway` non ascoltato su `gemini-4-live`
chiude con 1011 (`504 DEADLINE_EXCEEDED`); `gemini-4-live` e `gemini-3.8-live` costano uguale (audio 3,00 $/1M in entrata
o 0,005 $/min, 12,00 $/1M o 0,018 $/min in uscita; testo 0,75 e 4,50) e hanno il livello gratuito, i cui dati «migliorano i
prodotti» di Google; `gemini-3.8-live` non accetta `thinkingLevel`; `gemini-3.1-flash-live-preview` ha solo strumenti
sincroni.

## Limiti e da verificare

- **Niente servizio vero in questa parte:** le prove usano un WebSocket finto con messaggi costruiti sullo schema della
  documentazione. L'intestazione sull'apertura, le frasi dei motivi di chiusura, `turnComplete: false` per il tocco,
  l'esito della conferma come testo, `wordTimestamp` in uscita e la frequenza di `usageMetadata` si provano nella P-65b.
- **Uno strumento che finisce durante una riconnessione** non ha più la sua `toolResponse` (il servizio, ripreso da una
  maniglia presa prima della chiamata, non la aspetta più): l'esito va al modello come testo e all'app come
  `ToolOrphaned`. Come il modello tratti quel testo è da provare col servizio vero.
- **Il turno della persona** si chiude con quello di Aria: un pezzo della frase nuova che il servizio trascrive prima di
  `interrupted` (o di `ACTIVITY_START`, se arriva) finisce nel turno di prima.
- **La stima** non conta il contesto riletto a ogni turno; l'audio in entrata è contato per tutto il tempo (anche il
  silenzio), quindi per l'audio sta per eccesso.
- **Il listino scade:** una riga vale 120 giorni contando quello della lettura, nel fuso del telefono (la copia di serie
  fino al 10/4/2027 compreso). Fra la copia di serie e quella remota vale per ogni modello la riga letta più di recente, e
  il `maxAgeDays` del remoto vale solo per le sue righe. Senza un prezzo valido la voce dal vivo si spegne con «Non so
  quanto costa adesso». Un orologio del telefono indietro di più di un giorno rispetto alla data del listino lo fa
  sembrare non valido.
- **Il tocco sulla Perla a turno già chiuso** svuota la coda ma non riscrive il turno salvato (raro: il servizio manda
  `turnComplete` quando pensa che l'audio sia finito).
- **`contextUpdate`** (strumenti a sessione aperta su `gemini-4-live`) non è usato.

## Cosa resta per la P-65b

- `LiveAudioIo` Android: `VOICE_COMMUNICATION` + `MODE_IN_COMMUNICATION`, `AcousticEchoCanceler` e `NoiseSuppressor`,
  `AudioTrack` a 24 kHz con `USAGE_VOICE_COMMUNICATION`, `outputLevel` sui campioni mentre vanno all'altoparlante, le
  cuffie (`setCommunicationDevice` / `clearCommunicationDevice`), il focus, `LiveAudioReport.echo`.
- Il mezzo duplex (§ 4.4) col `LiveVad.Client` e `session.activity(…)`, deciso dalle misure dell'eco.
- FluidLiveVoice in `engine-ai-ui` e `LiveState.ariaState()` (Speaking = `Answering` col fascio di P-78 su `outputLevel`).
- Le verifiche col servizio vero elencate sopra (comprese la chat iniziale coi 3.8, l'esito degli strumenti orfani come
  testo e la sessione doppia `ALREADY_EXISTS`), e la decisione su `wordTimestamps` e su `contextUpdate`.

## Licenze

Nessun codice di terzi copiato e nessuna libreria nuova nel modulo. Il client WebSocket segue la RFC 6455 ed è scritto
sul modello di `PeopleSocket` (engine-people). Solo nelle prove: `mockwebserver` e `okhttp-tls` 4.12.0 di OkHttp
(Apache-2.0, i certificati di prova del TLS locale), già usati da engine-net, engine-people ed engine-account-host.
