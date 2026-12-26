<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-provider.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# AI: provider, modelli e livelli

Questa scheda racconta la parte di `engine-ai` che **parla con i servizi**: i quattro provider a chiave
dell'utente (Groq, Gemini, OpenRouter e Mistral per la trascrizione), il modello neutro dei messaggi che l'orchestratore vede, i
cataloghi dei modelli e i **tre livelli** (router, chat, profondo) con cui un provider si usa. Sta
sotto l'orchestratore ([ai-orchestrator.md](ai-orchestrator.md)) e sopra la rete ([ai-chiavi-rete-voce.md](ai-chiavi-rete-voce.md)).
Le firme complete stanno in [`../api/ai-provider.md`](../api/ai-provider.md); la guida generale in [`../ai.md`](../ai.md).

Modello mentale in due frasi. Un `ChatProvider` e' un adattatore **stateless** fra il modello neutro
(`Message`, `ContentPart`, `ToolSpec`, `ChatRequest`, `ChatDelta`) e il dialetto di un servizio: costruisce il JSON,
legge la risposta o lo stream, e traduce ogni guasto in un `AiError`. Un `ReadyProvider` e' quel client
piu' i **tre modelli** con cui lo si vuole usare adesso: e' quello che l'app passa a `AskInput.providers`, nell'ordine di preferenza.

```
   chiavi (AiKeyStore) + impostazioni (AiSettingsStore) + cataloghi (ModelCatalogStore)
                              |
                     ProviderFactory.ordered(CHAT)            un ReadyProvider per provider con chiave VERIFICATA,
                              |                               nell'ordine scelto dall'utente
        +---------------------+----------------------+
   GroqProvider           GeminiProvider        OpenRouterProvider     tutti dietro l'interfaccia ChatProvider
   (OpenAiCompat*)        (GeminiCodec)         (OpenAiCompat*)
        |                       |                      |
   AiHttp: POST JSON / POST SSE / multipart / GET   ->   AiError (AiErrorMapper)
```

## Scegliere in fretta

| ho bisogno di... | uso |
|---|---|
| i provider pronti per una domanda, nell'ordine dell'utente | `ProviderFactory.ordered(ProviderFactory.Kind.CHAT)` -> `AskInput.providers` |
| i provider per la voce (stesso meccanismo, altro ordine) | `ProviderFactory.ordered(ProviderFactory.Kind.STT)` -> `Transcriber` (vedi [ai-chiavi-rete-voce.md](ai-chiavi-rete-voce.md)) |
| un client anche senza chiave verificata, per verificarla | `ProviderFactory.forVerification(provider)` (lo usa `AiKeyVerifier`) |
| sapere che modello usa un livello | `ReadyProvider.model(ModelTier.ROUTER / CHAT / DEEP)` |
| sapere se un modello vede immagini / legge PDF | `ReadyProvider.capabilities(model)` (catalogo se c'e', altrimenti `ProviderCapabilities.guess`) |
| una chiamata diretta, senza orchestratore (un riassunto, una classificazione) | `ready.provider.complete(ChatRequest(...))` |
| una risposta a pezzi | `ready.provider.stream(request)` + `ToolCallAssembler` |
| una risposta strutturata (JSON) | `ChatRequest(jsonSchema = ...)` (e' cosi' che lavora il router) |
| cercare sul web | `ChatRequest(webSearch = true)` -> `ChatTurn.citations`; su Groq **senza strumenti locali**, in una chiamata a parte |
| l'elenco dei modelli per un picker | `ChatProvider.listModels()` -> `ModelCatalogue`; per OpenRouter `OpenRouterCatalog.recommended` |
| un involucro per iniettare guasti in debug | `ProviderFactory(decorate = { Faulty(it) })` |
| un client di prova nei test | implementare `ChatProvider` a mano (il copione dei test dell'orchestratore e' il modello da copiare) |
| una scelta di modello che il catalogo non riesce a fare | **non** nel codice dell'app: `AiKeyVerifier.reconcile` (vedi [ai-chiavi-rete-voce.md](ai-chiavi-rete-voce.md)) |

Non cosi': non costruire `GroqProvider`/`GeminiProvider`/`OpenRouterProvider` a mano in un'app. La fabbrica rilegge la chiave
**a ogni domanda** (una chiave cambiata nelle impostazioni vale alla domanda dopo, senza riavvii) e applica ordine, modelli e
politica dati scelti dall'utente. Un client costruito a mano salta tutto questo.


## R38 · Trascrizione cloud, immagini e ricerca web

**P-37 · Scegliere l'operazione.** La dettatura conserva la firma a tre argomenti e le sue riserve.
Per i lavori lunghi usare la firma estesa di `Transcriber` con `timestamps` esplicito, anche se vale `NONE`,
oppure un solo client della fabbrica con `longJob = true`. La scelta vale indipendentemente dal tetto e dai tempi.

```kotlin
val voce = Transcriber { factory.ordered(ProviderFactory.Kind.STT) }
val frase = voce.transcribe(file, "it", hint)                  // dettatura storica
val altra = voce.dictate(file, "it", hint, TranscriptionTiming.WORD)
val pezzo = voce.transcribe(file, null, hint, TranscriptionTiming.NONE) // un tentativo
val opzioni = TranscribeOptions(model, null, hint, longJob = true)
```

Per un pezzo installare il `ProviderExecutionContext` dell'ospite. L'errore torna al chiamante anche dopo un EOF
con esito incerto, un 200 inutilizzabile con consumi o una quota con attesa. Nessuna riserva automatica, nemmeno
in presenza di altro budget. Una nuova richiesta richiede la decisione dell'ospite.

`ModelInfo.timing` indica la capacità dichiarata. `Transcript.timing` arriva a `WORD` solo se le parole coprono
il parlato dopo avere ignorato maiuscole, spazi e punteggiatura. I tempi parziali restano consultabili nei segmenti.
Le parole a cavallo vanno al segmento con la maggior sovrapposizione. Per una parola nella pausa conta la
distanza dal bordo più vicino. A parità vince il primo segmento, anche per un istante sul confine condiviso.
I tempi sono millisecondi dall'inizio del pezzo. Senza segmenti, le parole formano un segmento tra il primo
inizio e l'ultima fine. `durationMillis` rimane null se il servizio omette la durata. `language` conserva la richiesta.
`detectedLanguage` è il BCP-47 del servizio (anche da «italian»). Su OpenRouter una lingua uguale al suggerimento,
anche con diversa regione, potrebbe esserne l'eco e rimane null. `servedModel` è null in assenza del modello nella
risposta. Per il modello richiesto si usa `attempt.dispatch.model`.

- [Groq Whisper](https://console.groq.com/docs/speech-to-text) usa multipart. Con le parole manda
  `response_format=verbose_json` e due campi `timestamp_granularities[]` per parola e segmento. Per la dettatura manda
  `json`. La tabella e il commento dell'esempio discordano. Resta da verificare la combinazione su Groq.
  L'allegato diretto è limitato a 25 MB. I 100 MB del piano Developer si riferiscono al file con altre
  modalità di consegna. Minimo fatturato 10 secondi.
- **P-73 · Il catalogo con le modalità.** Il catalogo generale di OpenRouter si legge da
  `/models?output_modalities=text,transcription` (`OpenRouterProvider.MODELS_PATH`): di serie `/models` elenca solo i
  modelli che scrivono testo (466 il 12/12/2026), e i 39 di trascrizione coi loro prezzi restavano fuori. Le chiamate sono
  le stesse di prima (generale, capacità della voce, immagini). I modelli che l'elenco delle capacità non ha ancora entrano
  coi soli prezzi e capacità prudenti (niente tempi, vocabolario solo se dichiarato), tranne le varianti `:batch`: il primo
  gratuito, `fish-audio/transcribe-2-pro:free`, e' fra questi. Gratuito vuol dire `:free` o tutti i prezzi noti a zero.
  **L'unita' di `pricing.prompt` per la trascrizione non e' certa**: il listino del Models API la chiama «per token», la
  guida STT dice «al secondo per alcuni fornitori, per token per altri», e nello stesso campo convivono 0,0001 (Whisper,
  al secondo secondo gli esempi della guida) e 0,1 o 0,36 (MAI). Per questo il prezzo di un modello a pagamento resta a
  parole («a pagamento, prezzo sconosciuto») e nessuno lo converte al minuto. **La cache di prima** (dopo il riesame): un
  `models-openrouter.json` scritto prima del catalogo con le modalita' non ha il segno `sttModalities`; caricandolo,
  `CatalogRefresh.modalitiesStale` rende dovuto il primo `refreshIfStale` anche prima del giorno, e una lettura riuscita
  scrive il segno. Una lettura fallita (`deferMain`) riscrive la cache senza segno, e il rinfresco resta dovuto dopo l'attesa.
  Senza rete il file della cache resta com'e', e ogni `refreshIfStale` riprova finche' una lettura riesce.
  Intanto la cache vecchia resta usabile come prima. Prove: `R38P73OpenRouterTranscriptionTest`, `R38P73CatalogCacheTest`,
  sulle fixture ridotte in `src/test/resources/r38-p73/`.
- [OpenRouter STT](https://openrouter.ai/docs/guides/overview/multimodal/stt) elenca le trascrizioni in
  `/audio/transcriptions/models`. Si leggono i parametri della modalità `transcription`, compresa la granularità in
  `timestamp_granularities.items.values`. La dettatura conserva il JSON in base64. Per i tempi, con la politica
  `ACCOUNT` si usa multipart
  (25 MB, timeout a monte di 60 s). Si accettano WAV, MP3, FLAC, M4A, Ogg, WebM e AAC, nei limiti del singolo modello.
  Un MIME ignoto ferma la richiesta. Se il catalogo dichiara `keytermLimit`, il suggerimento viene diviso per
  virgole e righe, deduplicato e limitato prima dell'invio come `keyterms` o parti ripetute `keyterms[]`.
  Negli altri casi passa come `prompt` quando supportato. Con `DENY` si usa il JSON anche per i tempi,
  con lo stesso modello, i termini, `verbose_json`, la granularità e `provider.data_collection = "deny"`.
  Il JSON tiene in memoria l'audio, il base64 e il corpo codificato. Preparare pezzi di circa 4 MB come
  per i lavori lunghi P-37 e valutare la memoria disponibile prima di passare un file più grande.
  In una prova locale con heap JVM da 96 MiB, un WAV da 4.000.044 byte è arrivato all'ammissione,
  uno da 19.200.044 byte ha esaurito la memoria prima del veto. Questi valori dipendono dalla JVM
  e non stabiliscono un limite Android o del servizio. Resta da verificare `transcript_mode` di Cohere. Per il ripiego con parole si preferisce `cohere/transcribe-2` quando disponibile.
  Senza scelta salvata, se manca il predefinito la fabbrica propone un modello disponibile. Se sparisce una
  scelta esplicita, il passaggio a un altro modello a pagamento richiede una nuova selezione.
- [Gemini 3.5 Transcribe](https://ai.google.dev/gemini-api/docs/models/gemini-3.5-transcribe) offre il livello gratuito,
  fino a 30 minuti con tempi. L'adattatore usa [Interactions](https://ai.google.dev/gemini-api/docs/speech-to-text)
  con `store=false`, modo `verbatim`, annotazioni `word_info`, offset in secondi. I tempi escludono
  `custom_vocabulary`. Se manca il testo di una parola gli indici si leggono sui byte UTF-8. La guida corrente mostra anche `gemini-transcribe-1`. L'abbinamento di questa versione
  della richiesta al 3.5 va confermato. I modelli Flash di chat conservano il percorso audio in linea.
- [Mistral Voxtral 3](https://docs.mistral.ai/studio/audio/speech-to-text/transcribe-files) usa multipart,
  `context_bias` e `timestamp_granularities=segment`. Senza lingua imposta manda `return_language=true`. Per `WORD` chiede direttamente segmenti, evitando il
  [400 documentato](https://docs.mistral.ai/studio/audio/speech-to-text/troubleshooting) e un secondo invio.

**P-33 · Modifica della foto.** Si sceglie un modello in `ready.catalogue.image` e si chiama
`(ready.provider as ImageEditProvider).editImage(request)`. Il decoratore facoltativo di debug deve mantenere
anche questa interfaccia. La foto è già orientata e senza metadati, in JPEG, PNG o WebP fino a 20 MiB.
L'ospite verifica pixel, proporzioni e maschera, ricompone il risultato e lo ricodifica se supera il limite di
consegna. L'engine accetta fino a 4 MiB di maschera, una misura come `1K` e una sola richiesta di 120 secondi.

- [Gemini generateContent](https://ai.google.dev/api/generate-content) riceve le parti in linea e le modalità
  `TEXT` e `IMAGE`. Per la [maschera nativa](https://ai.google.dev/gemini-api/docs/image-generation#hard-mask-editing)
  soltanto `gemini-nano-banana-3` riceve le due parti con `imageMetadata.referenceType` pari a `BASE_IMAGE` e `MASK`.
  Il PNG binario ha le dimensioni orientate della foto, bianco dove modificare. Base da 512×512 entro il limite
  2K indicato da Google, rapporto massimo 8 a 1. Il ritorno è in `inlineData`. Il riferimento di generateContent
  conferma entrambi i ruoli. Resta da provare l'esecuzione col modello e la chiave scelti.
- OpenRouter deve dichiarare `image` sia in ingresso sia in uscita. Per l'uscita mista la
  [risposta chat](https://openrouter.ai/blog/insights/image-generation-models-compared/) contiene
  `choices[0].message.images` e testo facoltativo. Si leggono solo dati incorporati da `image_url.url` o `imageUrl.url`,
  senza scaricare indirizzi esterni. Per la sola immagine (`imageOnly`) la [guida Image API](https://openrouter.ai/docs/guides/overview/multimodal/image-generation)
  richiede `/images`, `input_references` e `data[].b64_json` con `media_type`. La scelta precede la rete.
  Lo SDK ufficiale conferma [il messaggio](https://github.com/OpenRouterTeam/typescript-sdk/blob/main/src/models/chatassistantmessage.ts)
  e [il campo image_url](https://github.com/OpenRouterTeam/typescript-sdk/blob/main/src/models/chatassistantimages.ts).
  Per `/images` si incrocia anche `/images/models`. Si richiedono un riferimento ammesso e un formato raster
  dichiarato, inviato con `output_format`. Se mancano queste prove il modello resta fuori, anche se potrebbe
  funzionare con un formato predefinito. Esclusi gli SVG come [Recraft V4 Vector](https://openrouter.ai/recraft/recraft-v4-vector).
  Si controllano firme di PNG, JPEG e WebP statico e, su Android, una decodifica ridotta. Un risultato non
  utilizzabile può avere un costo e non autorizza un altro invio. Resta da verificare la misura per modello.

**Ammissione e prezzo.** La fabbrica applica [la regola delle chiavi](ai-chiavi-rete-voce.md) al catalogo e alla richiesta.
Con «Solo gratuiti» la trascrizione passa per i Whisper di Groq e Gemini 3.5 Transcribe solo con chiave `Free`,
per OpenRouter col prezzo gratuito confermato dal catalogo, mai per Mistral. La fabbrica dà precedenza ai gratuiti
già confermati con il filtro attivo. Senza una dichiarazione e senza alternative gratuite emerge `key_billing`.
Per i pezzi lunghi la chiave non dichiarata ferma la spesa anche a filtro spento e senza tempi.
**`ProviderAdmissionDenied` estende intenzionalmente `CancellationException`** (P-31c / P-37) affinché un diniego
di fatturazione (`key_billing`) o di selezione (`selection_changed`) non venga mangiato come failover silenzioso verso
altri provider cloud: i chiamanti che hanno `catch (e: CancellationException) { throw e }` e vogliono gestire
`key_billing` (ad esempio chiedere lo stato della chiave o ripiegare su STT locale/Android nella dettatura breve)
devono intercettare `ProviderAdmissionDenied` **prima** di `CancellationException`.
**Il servizio nel diniego** (R39 · P-88, PampAI 14/12): `ProviderAdmissionDenied(reason, provider: ProviderId? = null)` porta il
`ProviderId` che ha negato l'ammissione, per i log di un'app con piu' servizi (`DualSttEngine`): `denied.provider` dice se a dire no
e' stato Groq, Gemini, OpenRouter o Mistral. **Il costruttore `(reason)` di R38 resta com'era nel bytecode** (`@JvmOverloads`),
`provider` e' nullo di serie, `message` resta il solo `reason` (niente chiavi, niente dati dell'utente) e il diniego e' sempre una
`CancellationException`. Lo mette chi lancia il diniego quando lo sa (la fabbrica, `OpenRouterProvider`, `GeminiProvider`); se chi lo
lancia non lo sa (il registro del budget dell'app in `ProviderAttemptLifecycle.beforeAttempt`, la revisione della scelta) lo mette il
primo passaggio che lo sa: il tentativo (`ProviderAttempt.dispatch.provider`), la fabbrica o `Transcriber`. **Il primo che lo sa
vince**: un diniego che porta gia' un servizio non viene corretto. Resta nullo solo per un diniego creato a mano e mai passato da un
tentativo, dalla fabbrica o da `Transcriber`. Prova: `R39P88AdmissionServiceTest`.
Le immagini Gemini con chiave gratuita danno `image_no_model` finché l'elenco
esplicito dei modelli gratuiti resta vuoto. Le chiavi sconosciute per immagini contano a pagamento.
Su OpenRouter le voci `prompt`, `completion`, `request`, `image`, `image_output`, `image_token` e `web_search`
devono essere presenti e tutte a zero, come qualunque voce aggiuntiva. Una tariffa variabile (-1) esclude il gratuito.
Per gli avvisi locali l'app può usare le risorse `fluid_ai_image_no_model`, `fluid_ai_image_gemini_billing`,
`fluid_ai_image_free_only`, `fluid_ai_image_refused`, `fluid_ai_image_no_result`, `fluid_ai_key_billing` e
`fluid_ai_language_unsupported` in italiano e inglese. Il blocco `image_free_only` avviene prima dell'ammissione. Il rifiuto di contenuto è `image_refused` senza dettagli,
il testo senza immagine è `image_no_result`. Restano distinti 401, 413 e 429 con l'attesa quando comunicata.

### Dal consenso alla partenza, R38

Chiave, impronta, verifica e fatturazione arrivano dalla stessa lettura. Usare i depositi dell'engine nel medesimo
processo. Le scritture che possono cambiare il prezzo, la chiave o il catalogo aggiornano le revisioni osservate
dalla fabbrica. L'ordine della voce e il modello STT sono pertinenti solo alle trascrizioni. La validazione si
ripete sul dispatcher del trasporto, dopo le ammissioni. La lettura sospesa di un deposito non nasconde una
scrittura intervenuta su un altro. Con `selection_changed` rifare la selezione prima di proporre un nuovo invio.
**P-85 · Restrizioni del chiamante in `ProviderFactory.build(provider, settings)`:** il controllo di invio confronta
lo stato dello store catturato al momento di `build()` contro quello attuale su `freeOnly`, `sttModels`, `sttOrder`,
`openRouterDataPolicy`, `openRouterRouting` e `openRouterFallbacks`. Rispetto al parametro `settings` passato dal
chiamante: su `sttModels`, `sttOrder`, `openRouterDataPolicy` e `openRouterRouting` richiede corrispondenza stretta
con lo store corrente (impedendo finestre TOCTOU e bypass come `DENY` → `ACCOUNT` o routing/voce obsoleti); su
`openRouterFallbacks` accetta esclusivamente una sottosequenza ordinata delle riserve dello store (ad esempio
`emptyList()` per lo spend coordinator o un sottoinsieme nello stesso ordine, respingendo ampliamenti e riordini);
su `freeOnly` impedisce di aggirare `freeOnly = true` passando `freeOnly = false`. Ogni mutazione dello store dopo
`build()` continua a lanciare `ProviderAdmissionDenied("selection_changed")`.
Prove: `R38P85ProviderFactoryTest`.

Aprire ciascun file delle preferenze una sola volta. Le facciate dell'engine, anche su delegati trasparenti
dello stesso DataStore, condividono contatori di revisione per tipo di deposito, operazione e servizio.
I contatori sono locali al processo, senza chiavi o impronte. Una scrittura concorrente dello stesso tipo
in un altro profilo può fermare per prudenza il tentativo. Una riscrittura del catalogo dello stesso servizio
durante la consegna può fermare anche la chat. Il solo cambio di preferenze vocali lascia passare la chat.
Restano fuori le modifiche dirette ai file, quelle fatte senza le facciate e gli altri processi.

Una cancellazione già presente all'ingresso impedisce di intraprendere la modifica. Dopo l'avvio,
il chiamante può interrompere l'attesa. Il contatore rimane attivo fino alla risposta effettiva di DataStore,
compresi errore o chiusura del deposito. La trasformazione resta cancellabile. Una modifica già pubblicata
può quindi essere riletta mentre la consegna è ancora impedita. Il controllo finale e la chiusura di questa
finestra di scrittura usano lo stesso monitor, tenuto solo per i contatori e la consegna locale.
Le modifiche annidate conservano il controllo di AndroidX. Rientrare nello stesso DataStore dalla
trasformazione provoca subito `IllegalStateException`, anche attraverso un delegato o un altro deposito.
Una scrittura che passa dalle chiavi a un diverso DataStore per le impostazioni è ammessa.

Per il ponte di trascrizione l'adattatore dell'ospite può installare il segnale di partenza così.

```kotlin
val piece = withContext(
  ProviderExecutionContext(jobId, "piece", observer) + ProviderTransportStart { attempt ->
    check(attempt.kind == ProviderAttemptKind.TRANSCRIPTION && attempt.dispatch.model == model)
    onDispatch()
  }
) {
  ready.provider.transcribe(file, "audio/wav", TranscribeOptions(model, null, null, longJob = true))
}
```

1. `beforeDispatch` è il vecchio controllo preliminare. Può essere seguito da un diniego.
2. Gli osservatori ricevono `beforeAttempt`. Ogni prenotazione accettata riceve una sola chiusura in
   `afterAttempt`, anche se l'osservatore successivo nega il budget.
3. Sul dispatcher di invio, dopo i controlli locali, `ProviderTransportStart` riceve il tentativo prima
   dell'apertura di HTTP. L'ospite associa `attemptId` alla propria ricevuta e persiste la partenza in
   `onDispatch`. Se il callback lancia, l'invio si ferma.
4. Subito al ritorno del callback, il controllo finale delle revisioni e il passaggio a `MAY_HAVE_DISPATCHED`
   avvengono insieme. Nessun blocco di sincronizzazione del controllo comprende callback, letture sospese o rete.
   Se durante la scrittura è cambiata la selezione o è arrivato un annullamento, `NOT_DISPATCHED` è certo.
   Il ponte deve liberare la prenotazione anche se aveva già salvato il marcatore. Se il processo muore senza
   una chiusura certa, conservare il dubbio. Una revoca dopo il passaggio al trasporto non ritira i dati.

### Come leggere il saldo

`ProviderAttempt.kind` distingue chat, trascrizione e `IMAGE_EDIT`. Per la foto si contano i byte effettivi,
compresa la maschera solo quando viene inviata. L'osservatore riceve `ProviderSettlement.usage` anche con
un prezzo senza gettoni. Si leggono anche `input_tokens` e `output_tokens`. La mancanza di un contatore
lascia zero in quella posizione, come richiesto dal tipo `Usage`. `ProviderSettlement.httpStatus` conserva
lo stato HTTP. Per trascrizione e foto `applicationStatus` riporta il codice numerico 400–599 di un errore
nel corpo di un 2xx. `retryAfterSec` conserva l'attesa relativa. Convertirla in scadenza con l'orologio reale.
Un 429 può accompagnare un costo. Tenere separati termine di quota ed esito economico. Un 200 inutilizzabile
può essere già pagato. Un corpo di errore che il client HTTP non espone non permette di dedurre la spesa.
L'assenza di un prezzo non dimostra uno zero.
Per STT OpenRouter si legge `ModelInfo.pricing` da `/models` a parità di id
(`audio` o `request`). Un prezzo mancante resta ignoto. L'app registra `usage.costUsd` e, se conosce la durata,
può ricavare il prezzo al secondo per il pezzo successivo. Il registro e i tetti in denaro restano nell'app.
Per la stima riportare il risultato di `TranscriptionModels.cost` per il modello effettivo. Una chiave Gemini
`Free` non rende gratuita la trascrizione Flash. Per Groq considerare il minimo fatturabile per ogni richiesta
anche dopo la divisione di un pezzo. Conservare `Transcript.timing`, i tempi relativi al pezzo e anche le parole
parziali. La lingua richiesta rimane distinta da `detectedLanguage`.

**P-41 · Da verificare su Groq.** [Browser Search](https://console.groq.com/docs/tool-use/built-in-tools/browser-search)
su `openai/gpt-oss-120b` usa il solo strumento ospitato, senza schema JSON. Il vincolo
`tool_choice=required` rimane anche con una cache di rifiuti della chat. Un 400 che nomina quel parametro
torna all'ospite. È un caso simulato. Il [tipo del messaggio dello SDK](https://github.com/groq/groq-python/blob/main/src/groq/types/chat/chat_completion_message.py)
espone `executed_tools[].browser_results` e `search_results.results`. Si deduplicano gli URL, anche nei delta.
Le annotazioni nel solo testo non bastano a ricostruire gli indirizzi. L'eventuale ripiego su un motore pubblico è dell'app.

**Provenienza delle prove, 11/12/2026.** D3 esclude chiamate reali e chiavi. Le guide collegate forniscono gli
esempi ridotti di OpenRouter STT, Mistral senza tempi e Gemini Transcribe, oltre ai dati di un segmento Whisper.
La [risposta STT completa](https://openrouter.ai/docs/guides/overview/multimodal/stt#response-format) è riprodotta in
`R38P8WireTest`. Per `/images` la forma e i consumi derivano dall'esempio pubblicato da OpenRouter. Le immagini
di prova sono PNG e WebP del corpus locale e un piccolo JPEG generato, senza contenuti del servizio.
Sono sintetici i corpi di Groq con parole o ricerca web, Voxtral con tempi, le immagini Gemini e in chat,
gli errori e i cataloghi. Le prove riproducono i conteggi della proposta del 9/12 (36 trascrizioni,
22 con parole, 78 modelli con uscita immagine). Il materiale non contiene le catture complete.
I test `R38P37TranscriptionTest`, `R38P33ImageModelsTest`, `R38P41BrowserSearchTest` e `R38P37SignatureTest`
verificano il contratto locale. Restano da confermare sui servizi disponibilità, listini e formati effettivi.

## I tre livelli (`ModelTier`)

**Cos'e'.** Un provider non e' un modello: e' tre, scelti per il compito. `ROUTER` e' il modello piccolo e veloce che sceglie i gruppi
di strumenti (stadio 1); `CHAT` risponde e chiama i tool; `DEEP` entra quando servono documenti, immagini o un contesto grande.
Perche': i limiti dei free tier sono **per modello** (Groq: 30 richieste e 8K token al minuto per modello), quindi spostare il
router su un modello piccolo libera la chat; e il modello grosso si paga (in tempo, in quota) solo dove serve.

**Come si sceglie il modello di un livello.**

| livello | impostazione | default | se manca |
|---|---|---|---|
| `ROUTER` | `AiSettings.classifierModel(provider)` | Groq `AiDefaults.GROQ_CLASSIFIER`, Gemini `AiDefaults.GEMINI_CLASSIFIER` (poi riallineati al catalogo), OpenRouter il primo di `AiDefaults.OPENROUTER_CLASSIFIER_PREFERRED` presente nel catalogo (altrimenti nessuno) | `ReadyProvider.classifierModel == null` -> **la chat fa anche da router** |
| `CHAT` | `AiSettings.chatModel(provider)` | Groq `AiDefaults.GROQ_CHAT`, Gemini `AiDefaults.GEMINI_CHAT`, OpenRouter il primo di `AiDefaults.OPENROUTER_CHAT_PREFERRED` presente (dalla 4.0, F9.10j, `openrouter/free`, il router dei gratuiti), poi l'euristica, alla verifica | OpenRouter senza scelta: `AiDefaults.OPENROUTER_CHAT_FALLBACK` (a pagamento); Groq/Gemini non mancano mai |
| `DEEP` | `AiSettings.deepModel(provider)` | **nessun default scritto**: lo sceglie `TierDefaults.pickDeep` dal catalogo vivo alla verifica della chiave | `ReadyProvider.deepModel == null` -> **la chat fa anche da profondo** |

`ReadyProvider.model(tier)` implementa esattamente queste due regole di ripiego (`ROUTER -> classifierModel ?: chatModel`,
`DEEP -> deepModel ?: chatModel`). Conseguenza che l'orchestratore sfrutta: `model(DEEP) == model(CHAT)` significa «niente da guadagnare», e
`modello_avanzato` non si offre al modello.

Per Gemini `AiSettings.classifierModel` applica il default senza conoscere il catalogo.
Per decidere il destinatario di una richiesta usare `ReadyProvider.model(ModelTier.ROUTER)`.
Se il catalogo è presente e il default automatico non compare fra le chat utilizzabili,
la fabbrica lascia il livello senza modello dedicato e usa la chat selezionata. La regola vale
anche prima del riallineamento, con esclusioni vuote e alla riapertura senza GET. Un sostituto
valido salvato al riallineamento resta utilizzabile. Un elenco di chat vuoto sospende la chat.

Su tutti e tre i livelli Gemini una preferenza G1 può contenere un solo prefisso `models/`.
Le mappe e i getter di `AiSettings` conservano la forma salvata. La fabbrica, il riallineamento,
le esclusioni e il controllo del destinatario confrontano l'ID senza quel prefisso. Il modello
restituito dal livello è pronto per `complete` e `stream`. Il doppio prefisso `models/models/`
è invalido anche senza catalogo. Una richiesta esplicita con quel prefisso viene respinta prima
dell'ammissione. Se la preferenza è invalida, router e profondo usano la chat. Con un elenco
presente la chat deve essere fra quelle utilizzabili. Senza elenco la preferenza di chat col
doppio prefisso ricade sul default di codice. Una scelta esplicita valida con un solo prefisso
rimane utilizzabile. Un modello solo immagine è escluso anche senza elenco.

**Uso.**

```kotlin
val ready = factory.ordered(ProviderFactory.Kind.CHAT).first()
val chat = ready.model(ModelTier.CHAT)
val deep = ready.model(ModelTier.DEEP)          // == chat se l'utente non ha un profondo diverso
val sees = ready.capabilities(deep).vision      // il catalogo se c'e', il nome altrimenti
```

**Dove scegliere i default** (`TierDefaults.pickDeep`, il profondo). Prima le scelte di prodotto quando il catalogo le ha: su
Gemini l'ultimo `pro` (`AiDefaults.latestGemini(ids, "pro")`: l'alias `gemini-pro-latest` se esiste, altrimenti la versione piu'
alta); su OpenRouter i gratuiti di `AiDefaults.OPENROUTER_DEEP_PREFERRED` in ordine; su Groq nessuna. Altrimenti punteggio
(`TierDefaults.score`): documenti +4, visione +3, ragionamento +2, contesto >= 128k +2 (>= 64k +1, >= 500k un altro +1), «pro» non
«preview» +2, nomi da piccolo (`lite`, `mini`, `nano`, `8b`, `instant`) -3, `preview`/`exp` -1; su OpenRouter gratuito +3, oltre 5 dollari/M in
ingresso -2. **Se il migliore non batte la chat il profondo e' la chat** (un livello in piu' che non aggiunge niente e' solo un modello in piu'
da spiegare). I modelli di `AiDefaults.OPENROUTER_AVOID` non sono mai candidati.

**Trappole.**
- Il profondo **cambia chi risponde dal giro dopo**, con la stessa storia: i pezzi grezzi (`Message.Assistant.raw`) scritti dall'altro modello si
  buttano. Un'app che rimonta i messaggi a mano deve farlo (l'orchestratore lo fa da solo).
- Con `AiOrchestratorConfig.deepTierEnabled = false` i provider **non si ritoccano**: l'orchestratore li vede senza `deepModel`. Non fare
  `copy(deepModel = null)` per spegnere il profondo: la verifica della chiave continuerebbe a sceglierne uno e salvarlo.
- Il router di Groq (`AiDefaults.GROQ_CLASSIFIER`) e' un default scritto nel codice che il provider puo' ritirare: `AiKeyVerifier.reconcile` lo sostituisce
  quando il catalogo non lo ha piu' (il primo dei piccoli, poi `openai/gpt-oss-20b`, poi la chat). Dalla 4.0 (F9.10j) il default **e'** `openai/gpt-oss-20b`:
  `llama-3.1-8b-instant` Groq l'ha spento il 16/08/2026 per i piani gratuito e Developer, indicando gpt-oss 20B come sostituto.
- Se un'app non verifica mai le chiavi ne' rinfresca i cataloghi (il banco vero, per esempio), un 404 del router finisce nel ripiego; dalla 4.0 (F9.10j)
  l'orchestratore **se lo ricorda per la sessione** (`AiDiagnosticsLog.unavailableModels`) e le domande dopo non lo richiamano: vedi
  [ai-orchestrator.md](ai-orchestrator.md), «Il modello di servizio sparito». Prima costava un 404 a ogni domanda.

**Il router dei gratuiti di OpenRouter (4.0, F9.10j).** `openrouter/free` («Free Models Router», `AiDefaults.OPENROUTER_FREE_ROUTER`) e' la chat di
serie su OpenRouter per chi non ha scelto (scelta di Alessio del 29/11). Nel catalogo e' un modello come gli altri: gratuito (prezzo 0), con `tools`,
`tool_choice`, `response_format` e `structured_outputs`, immagini in ingresso, 200.000 gettoni di contesto. Cosa dice la documentazione pubblica di
OpenRouter (letta il 29/11):
- a **ogni richiesta** sceglie a caso un modello gratuito fra quelli che reggono quello che la richiesta chiede (immagini, strumenti, JSON strutturato);
  il contesto non e' fra i filtri dichiarati (oggi tutti i gratuiti hanno almeno 256k);
- la risposta dice quale nel suo `model` (per esempio `upstage/solar-pro-3:free`). L'engine lo legge nella risposta intera e nei pezzi dello stream
  (`ChatTurn.servedModel`, `ChatDelta.Finish.servedModel`) e lo scrive dove l'app lo legge: `AiRequestLog.modelsUsed` (`ModelUse.model` = il modello
  vero, `ModelUse.requested` = `openrouter/free`) e `AiUsageEvent.servedModel`;
- niente stickiness documentata: nella stessa domanda, un giro con gli strumenti e il giro dopo possono andare a due modelli diversi; i
  `reasoning_details` del primo tornano al secondo come per ogni modello di OpenRouter (da guardare sul banco);
- le richieste valgono come gratuite (non si pagano); se contino nel tetto giornaliero dei `:free` (50 o 1.000 al giorno) la pagina dei limiti non lo dice.

**Il profondo resta una lista** (`OPENROUTER_DEEP_PREFERRED`, oggi solo `nvidia/nemotron-3-ultra-550b-a55b:free`): deve essere piu' capace della chat e
sempre lo stesso, mentre il router dei gratuiti puo' finire sul piu' piccolo del catalogo (oggi c'e' anche `liquid/lfm-3-1.7b:free`).

## `ProviderId` e l'ordine

La chat usa `ProviderId.defaultOrder`, con Groq, Gemini e OpenRouter. Per la voce `ProviderId.transcriptionOrder`
aggiunge `ProviderId.MISTRAL`. `ProviderId.fromId` legge anche `mistral`. L'ordine salvato della voce lo accoda
se manca. Un client Mistral rifiuta la chat prima della rete. Il campo `chatModel` del suo `ReadyProvider` è vuoto.
Nei `when` esaustivi servono i nuovi casi `ProviderId.MISTRAL` e `ModelKind.IMAGE`.

## `ProviderFactory` e `ReadyProvider`

**Firma essenziale.**

```kotlin
class ProviderFactory(
  http: AiHttp, keys: AiKeyStore, settings: AiSettingsStore,
  referer: String, appTitle: String,                 // vanno a OpenRouter (HTTP-Referer, X-Title)
  catalogs: ModelCatalogStore? = null,               // per sapere cosa vede/legge ogni modello
  decorate: (ChatProvider) -> ChatProvider = { it }, // involucro per iniettare guasti in debug
) {
  enum class Kind { CHAT, STT }
  suspend fun ordered(kind: Kind): List<ReadyProvider>
  suspend fun build(provider: ProviderId, settings: AiSettings): ReadyProvider?
  suspend fun forVerification(provider: ProviderId): ChatProvider?
}
```

Tutti i parametri: [`../api/ai-provider.md`](../api/ai-provider.md).

**Uso.**

```kotlin
val http = AiHttp(userAgent = "MiaApp/1.0")
val keys = AiKeyStore(context)
val settings = AiSettingsStore(context)
val catalogs = ModelCatalogStore(File(context.cacheDir, "ai"))
val factory = ProviderFactory(http, keys, settings, referer = "https://example.com/miaapp", appTitle = "MiaApp", catalogs = catalogs)

val providers = factory.ordered(ProviderFactory.Kind.CHAT)     // vuoto se manca una chat utilizzabile
```

Per ciascun profilo collegare le fabbriche di invio e di verifica e `AiKeyVerifier` allo stesso
`ModelCatalogStore`, oppure alla stessa directory canonica. Il verificatore passa al client le attese
del proprio deposito anche se la fabbrica fornita ha `catalogs = null`. Vale anche in presenza di un
decoratore. Una fabbrica di invio senza deposito non vede le variazioni della cache condivisa.
Usare un deposito distinto per ciascun profilo. Il coordinamento è interno al processo.

Il client collegato e la lettura in corso mantengono vivo il deposito anche in coda I/O.
Si può quindi rilasciare la fabbrica e riaprire la stessa directory canonica. Finché il
client è in uso vede anche le nuove scadenze pubblicate per quel servizio tramite l'alias.
Il registro delle directory mantiene riferimenti deboli. Dopo il rilascio di client, letture
e facciate, la memoria del catalogo può essere raccolta dalla JVM. La prova
`R38P8CatalogOwnerTest` controlla anche questo rilascio.

Il turno di un rinnovo serve a ordinare le pubblicazioni. Alla consegna di ogni GET di catalogo
il trasporto controlla ancora l'[attesa della risorsa](ai-chiavi-rete-voce.md), anche per una
pagina successiva Gemini, per la voce e per gli elenchi e i dettagli immagine OpenRouter.
Un decoratore che delega il GET deve mantenere il contesto della coroutine. Un trasporto
esterno che effettua una propria richiesta non passa da questo controllo.

Per una lettura amministrativa diretta, `forVerification(provider)?.listModels()` usa lo stesso
controllo sui quattro servizi. Durante l'attesa condivisa del GET principale restituisce la cache
disponibile. Su OpenRouter il client ripropone il proprio errore del principale finché è attiva
la sua attesa privata. Alla scadenza, se deve ancora attendere per il deposito condiviso,
restituisce la cache. Se attende solo la voce o le immagini, può aggiornare il principale.
La sola lettura non conferma la credenziale e non pubblica nel deposito condiviso. Per verificare
la chiave usare `AiKeyVerifier.verify`. Senza decoratori il client amministrativo OpenRouter
rimane un `OpenRouterProvider` e `keyInfo()` continua a essere una richiesta separata.

Per Gemini un ID riconosciuto come immagine è escluso da chat, router e livello profondo già alla prima
lettura. La fabbrica sceglie una chat compatibile e il riallineamento corregge la preferenza. Se la chat
manca, `ordered(CHAT)` esclude il servizio. La voce e le immagini restano valutate separatamente.
Con un catalogo Gemini disponibile, i client della fabbrica controllano anche che il destinatario
di `complete` e `stream` sia presente nell'elenco utilizzabile, prima delle ammissioni.
Un ID immagine viene rifiutato anche senza catalogo. La semplice assenza temporanea di un ID non lo classifica come immagine.

Quando l'ospite segnala un modello Gemini con `AiKeyVerifier.markUnavailable`, la fabbrica collegata
usa subito l'elenco filtrato anche per il ripiego. Se manca Flash può scegliere Pro e viceversa. Se non
restano candidati, nessun invio di chat o stream raggiunge un modello esterno alla lista. Una segnalazione
durante il marcatore di partenza ferma la chat prima dell'apertura di HTTP. Per riabilitare l'ID nella
stessa sessione serve una lettura del servizio avviata dopo l'esclusione che ne confermi la presenza.
Il dettaglio delle [verifiche e delle esclusioni](ai-chiavi-rete-voce.md) vale anche per le nuove
fabbriche costruite sulla stessa directory. La selezione verifica inoltre che il listino OpenRouter
ricevuto dal verificatore sia riferito alla conferma attuale della credenziale.

**Comportamento.**
- `ordered` legge **a ogni chiamata** impostazioni e stati delle chiavi: ordine di `chatOrder` o `sttOrder`, filtrato su `KeyState.verified` (chiave presente **e** verificata),
  poi `build` per ognuno. Costa letture di DataStore, non rete: si puo' chiamare a ogni domanda.
- `build` torna `null` se la chiave non si legge (manca, o il Keystore non la decifra piu' e `AiKeyStore.key` l'ha tolta).
- `ReadyProvider.catalogue` viene da `ModelCatalogStore.load`: senza catalogo salvato (o senza `catalogs`) le capacita' si indovinano dal nome.
- OpenRouter riceve `settings.openRouterFallbacks` (fino a due modelli di riserva che prova **lui**, lato server), `settings.openRouterDataPolicy` e, dalla 4.0 (F9.10d), `settings.openRouterRouting`.
- Tutti i provider costruiti con lo stesso `http` condividono la memoria dei campi rifiutati (`RejectedFields.of(http)`, F9.10d): per questo conviene **un** `AiHttp` per app.
- `decorate` si applica a **ogni** client costruito qui, anche a quello di `forVerification`. L'involucro nasconde il tipo concreto: `AiKeyVerifier` fa
  `client as? OpenRouterProvider`, quindi con un involucro attivo i crediti di OpenRouter non si leggono (`keyInfo` resta vuoto). Va bene per una build di prova.

**Trappole.**
- Un `ordered` vuoto non e' un errore della fabbrica: l'orchestratore lo traduce in `AssistantFailure(FailureKind.NO_KEYS)` alla prima domanda. Per la chat verificare `ordered(CHAT)`. Anche una chiave solo voce rende vero `AiKeyStore.anyVerified`.
- `referer` e `appTitle` sono **obbligatori** anche se l'utente non usera' mai OpenRouter: la fabbrica li passa al client solo se serve.
- L'ordine **non e' un failover cieco**: `AskInput.pinProvider = true` toglie il «prossimo» dal giro (vedi [ai-orchestrator.md](ai-orchestrator.md)).

## `ChatProvider` e il modello neutro

**Cos'e'.** Il contratto comune dei quattro adattatori. Per la chat i tre servizi parlano due dialetti
(OpenAI-compatibile per Groq e OpenRouter, `contents/parts` per Gemini) e l'orchestratore non deve saperlo.

**Firma essenziale.**

```kotlin
interface ChatProvider {
  val id: ProviderId
  suspend fun complete(request: ChatRequest): ChatTurn            // risposta intera
  fun stream(request: ChatRequest): Flow<ChatDelta>               // a pezzi, flusso freddo
  suspend fun listModels(): ModelCatalogue
  suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript
}

sealed interface Message {                     // System, User(parts), Assistant(text, toolCalls, raw, rawProvider), ToolResult(callId, name, content)
}
sealed interface ContentPart {                 // Text, Image(bytes, mime), Document(bytes, mime, name)
}
data class ChatRequest(
  val model: String, val messages: List<Message>,
  val tools: List<ToolSpec> = emptyList(), val toolChoice: ToolChoice = ToolChoice.Auto,
  val parallelToolCalls: Boolean = true, val reasoning: ReasoningLevel = ReasoningLevel.MEDIUM,
  val jsonSchema: JsonObject? = null, val maxOutputTokens: Int? = null, val temperature: Double? = null,
  val webSearch: Boolean = false, val webSearchMaxResults: Int = 5,
  val readTimeoutMillis: Int? = null,
  val cacheKey: String? = null,                // 4.0, F9.10c
  val reasoningMaxTokens: Int? = null,         // 4.0, F9.10d: il posto del ragionamento, sopra maxOutputTokens
)
```

**Uso (una chiamata diretta e un flusso).**

```kotlin
val turn = ready.provider.complete(
  ChatRequest(
    model = ready.chatModel,
    messages = listOf(Message.System("Rispondi in una frase."), Message.User("Cos'e' un elemento?")),
    reasoning = ReasoningLevel.NONE, maxOutputTokens = 200, temperature = 0.2,
  ),
)
val text = turn.message.text           // null se il modello ha chiuso senza una parola (vedi Trappole)

val assembler = ToolCallAssembler()
val out = StringBuilder()
ready.provider.stream(request).collect { delta ->
  when (delta) {
    is ChatDelta.Text -> out.append(delta.text)
    is ChatDelta.ToolCallPart -> assembler.add(delta)
    is ChatDelta.Thinking -> Unit         // R39: un pezzo di pensiero del modello, MAI nel testo (vedi sotto)
    is ChatDelta.Raw -> Unit              // da conservare in Message.Assistant.raw se si continua il giro
    is ChatDelta.Finish -> Unit           // reason, usage, rateLimit, citations
  }
}
val calls = assembler.build()             // List<ToolCall>, con id anche per Gemini
```

**Comportamento.**
- `Message.User(text)` e' un costruttore di comodo per una sola parte di testo. Con parti binarie (`Image`, `Document`) il messaggio diventa una lista: `ContentPart` viaggia in
  **base64 dentro la richiesta** (nessun provider dei tre offre un upload a parte che valga la pena): chi mette una parte ha gia' deciso che e' abbastanza piccola.
- `Message.Assistant.raw` / `rawProvider`: cio' che **quel provider pretende di rivedere identico** al giro dopo — le thought signature di Gemini sulle `functionCall`, i
  `reasoning_details` di OpenRouter. Un adattatore li rimanda solo se `rawProvider` e' il suo; altrimenti li ignora e ricostruisce (Gemini: con `GeminiCodec.SKIP_SIGNATURE`).
- `ReasoningLevel` (`NONE`, `LOW`, `MEDIUM`, `HIGH`) si traduce per provider e, dalla 4.0 (F9.10d), **per famiglia di modelli** (`ModelProfiles`, la sezione sotto): Groq `reasoning_effort`
  (+ `reasoning_format` se il modello ragiona, perche' con i tool Groq accetta solo `parsed` o `hidden`; gpt-oss `include_reasoning`), Gemini `thinkingConfig.thinkingLevel`
  (o `thinkingBudget` sui 2.5), OpenRouter `reasoning.effort`.
- **I pensieri del modello (R39, P-94): `ChatDelta.Thinking(text, summary)`.** Nello **stream** ogni adattatore li chiede e li manda a parte, mai come `Text`:
  OpenRouter senza `reasoning.exclude` (riassunti e tracce di Claude, OpenAI, DeepSeek, Qwen…), Groq con `reasoning_format: "parsed"` (gpt-oss
  `include_reasoning: true`), Gemini con `thinkingConfig.includeThoughts: true` quando il modello pensa davvero (non con un budget 0). Il codec li legge da
  `delta.reasoning_details` (`reasoning.summary`, `reasoning.text`; `reasoning.encrypted` no), `delta.reasoning` e `delta.reasoning_content`, nell'ordine e una volta sola
  (OpenRouter ripete lo stesso testo in due campi: `OpenAiCompatCodec.thinking(delta)`); Gemini dalle parti `thought: true` (`summary = true`), che restano fuori dalle
  parti grezze da rimandare come prima. **Senza stream** (il router, il riassunto della storia, la riprova dopo uno stream rotto) tutto resta com'era: `exclude: true`,
  `hidden`, `include_reasoning: false`, niente `includeThoughts`. Un Gemini che rifiuta `includeThoughts` per nome riprova senza (solo quello: il livello resta) e lo ricorda.
  Un servizio che non manda pensieri da' gli stessi pezzi di prima. Il `toString` di `Thinking` dice solo la lunghezza (SEC-35): **chi consuma lo stream non mette mai un
  pensiero nel testo, nei titoli, nella memoria ne' in un registro**. L'orchestratore li divide in passi ([ai-orchestrator.md](ai-orchestrator.md), «I pensieri del modello»).
  I blocchi `reasoning_details` che arrivano a pezzi (testo, testo, firma) si **ricompongono** prima di rimandarli (R39-AB, come il client ufficiale di OpenRouter):
  pezzi vicini dello stesso tipo (`reasoning.text`, `reasoning.summary`) in un blocco solo, con la firma attaccata al suo testo; una firma chiude il blocco;
  `reasoning.encrypted` e i tipi sconosciuti passano com'erano, e l'ordine non cambia mai.
  Le voci `reasoning_details` di OpenRouter (ora anche col testo) restano nelle parti grezze per il giro dopo, in memoria, come le firme,
  **solo finche' la domanda gira fra uno strumento e l'altro** (R39-AB): finita la domanda l'orchestratore le toglie da `Exchange.messages`. Il `toString` di
  `ChatDelta.Raw` e di `Message.Assistant` non dice ne' i pensieri ne' il testo.
- `ChatRequest.reasoningMaxTokens` (4.0, F9.10d): il posto per il ragionamento **sopra** `maxOutputTokens`, che resta per la risposta. I tre servizi contano il ragionamento dentro il
  tetto d'uscita; l'adattatore somma i due solo quando il modello ragiona davvero (`ModelProfile.thinks`). OpenRouter da' al ragionamento una quota di `max_tokens` (alto 80%, medio 50%,
  basso 20%): il tetto lascia comunque alla risposta i suoi `maxOutputTokens` (1.500 allo sforzo alto = 7.500). Null = come prima, un tetto solo. L'orchestratore lo riempie da
  `AiOrchestratorConfig.reasoningOutputTokens`.
- `ChatRequest.readTimeoutMillis`: in stream il **silenzio massimo fra due pezzi**, senza stream l'attesa della risposta intera; null = i default di `AiHttp` (45 s stream, 60 s). Un modello che pensa tace anche piu' di mezzo minuto.
- `Usage` somma con `+` (anche il costo); `costUsd` lo dice solo OpenRouter. Dalla 4.0 (F9.10a) anche
  `cachedPromptTokens` (i gettoni d'ingresso ripresi dalla cache del fornitore: `prompt_tokens_details.cached_tokens`, anche
  dentro `x_groq.usage`; su Gemini `cachedContentTokenCount`), `reasoningTokens` (`completion_tokens_details.reasoning_tokens`,
  su Gemini `thoughtsTokenCount`, gia' dentro `completionTokens`) e `cachedShare`. Null = non detto, mai zero per ipotesi.
- `Citation(url, title, snippet)`: le fonti di una risposta con `webSearch`, deduplicate per indirizzo.
- `ChatRequest.cacheKey` (4.0, F9.10c): la chiave della cache della conversazione, uguale per tutte le sue richieste.
  OpenRouter la manda come `session_id` (al piu' 256 caratteri), che tiene la conversazione sullo stesso fornitore e
  quindi sulla sua cache; a un modello `anthropic/*` manda anche `cache_control: {type: ephemeral}`, la cache automatica.
  Groq e Gemini non ricevono niente: la loro cache e' implicita. Un 400 che nomina `session_id` o `cache_control` li toglie,
  come gli altri campi facoltativi.
- `ModelCapabilities.accepts(part)`: testo sempre; immagine se `vision`; documento se `documents`. E' la funzione con cui l'orchestratore decide se una parte entra come tale, passa dal fallback dell'app o diventa una riga.

**Trappole.**
- `ChatTurn.message.text == null` e' una risposta **senza parole**: succede con `FinishReason.LENGTH` (Gemini conta il thinking nel tetto di uscita; anche `CONTINUATION`) e con le risposte malformate di Gemini (`MALFORMED_FUNCTION_CALL` / `MALFORMED_RESPONSE` -> messaggio vuoto, `FinishReason.OTHER`, dalla R39.5 anche nello stream, senza emettere parti grezze e scartando le chiamate gia' ricevute).
  L'orchestratore la riprova e non la tratta mai come successo; chi chiama `complete` direttamente deve fare lo stesso controllo.
- Gli errori escono **come `AiError`** (vedi [ai-chiavi-rete-voce.md](ai-chiavi-rete-voce.md)), anche quelli arrivati dentro un 200 (`error` nel corpo o in un pezzo di stream, `finish_reason: "error"` anche in `OpenAiCompatCodec.parseCompletion` dalla R39.5, `blockReason` di Gemini). Un'eccezione non-`AiError` e' un bug del provider o dell'involucro.
- `stream` e' **freddo** e ogni raccolta e' una richiesta nuova: non raccoglierlo due volte.
- `ToolCall.arguments` puo' essere `{"_raw": "..."}` se il modello ha scritto JSON rotto (vedi `ToolCallAssembler`). Dalla 4.0 (F9.10g) l'orchestratore non fa partire lo strumento e risponde al modello con un errore chiaro; chi usa `ChatProvider` da solo lo riconosce con `ToolCallAssembler.unreadable(arguments)`. Dalla R39.5 (A2), se uno stream SSE OpenAI-compat chiude senza `finish_reason` (a EOF o dopo `[DONE]`) con il nome di uno strumento che dichiara parametri ma senza alcun frammento di argomenti, il provider lancia `AiError.Parse` (`UnconfirmedSseEnd`) e l'orchestratore fallisce senza eseguire lo strumento ne' ripetere la richiesta (`FailureKind.PROVIDER`, `SwitchReason.PARSE`); argomenti JSON completi (incluso `{}` scritto dal modello), argomenti tronchi (`_raw`), strumenti senza parametri e chiamate intere di Gemini chiuse senza `finishReason` continuano a passare (`R395A2UnconfirmedToolStreamTest`).
- `ChatRequest.jsonSchema` su Groq/OpenRouter parte come `response_format: json_schema` **strict**, ma dalla 4.0 (F9.10d) nella forma che la famiglia regge (`StructuredOutput`): su Groq solo gpt-oss ha lo schema stretto,
  Kimi e Llama 4 lo schema senza `strict`, i Llama 3 il solo `json_object` (la forma la dice il prompt del router). Su Gemini come `responseJsonSchema`.
  Il router di serie di Groq (gpt-oss 20B dalla 4.0, F9.10j) ha lo schema stretto; non spegne il ragionamento e lo conta nel tetto d'uscita, quindi la
  richiesta del router porta `reasoningMaxTokens = 512` sopra i 120 gettoni del JSON (l'adattatore li somma solo a un modello che ragiona davvero).
  Uno schema che Gemini rifiuta (400 con «schema») riparte una volta con `GeminiSchema.sanitize`.

## I profili dei modelli: `ModelProfiles`, `ModelProfile`, `RejectedFields` (4.0, F9.10d)

**Cos'e'.** Come parlare a una famiglia di modelli. Prima ogni adattatore mandava a tutti la stessa forma, e quella che un modello non conosceva era un 400 e una riprova, a ogni domanda.
`ModelProfiles.of(provider, model)` sceglie il profilo dal nome; un modello che non si conosce ha quello di prima del suo servizio.

```kotlin
data class ModelProfile(
  val family: String,
  val reasoning: Map<ReasoningLevel, String>,           // il valore per livello; un livello assente = il campo non parte
  val thinkingBudget: Map<ReasoningLevel, Int>? = null, // i Gemini 2.5
  val acceptsTemperature: Boolean = true,
  val structuredOutput: StructuredOutput = StructuredOutput.STRICT_SCHEMA,               // STRICT_SCHEMA, SCHEMA, JSON_OBJECT
  val reasoningVisibility: ReasoningVisibility = ReasoningVisibility.FORMAT_HIDDEN,      // FORMAT_HIDDEN, INCLUDE_FALSE, NONE
) { fun reasoningValue(level: ReasoningLevel): String?; fun thinks(level: ReasoningLevel): Boolean }

class RejectedFields { fun of(provider, endpoint, model): Set<String>; fun remember(...); companion object { fun of(http: AiHttp): RejectedFields } }
```

| servizio | famiglia | ragionamento (`NONE`, `LOW`, `MEDIUM`, `HIGH`) | altro |
|---|---|---|---|
| Groq | gpt-oss | `low`, `low`, `medium`, `high` (non si spegne) | `include_reasoning` (`true` nello stream, R39; `false` senza) al posto di `reasoning_format`; schema stretto |
| Groq | Qwen 3.8 e dopo | `none`, `low`, `medium`, `high` | `reasoning_format` (`parsed` nello stream, R39; `hidden` senza); schema senza `strict` |
| Groq | Qwen 3 (`qwen3-32b`) | `none`, poi `default` | come sopra |
| Groq | Llama 3, Gemma, Mistral | niente | `json_object` per il router |
| Groq | Llama 4, Kimi | niente | schema senza `strict` |
| Groq | gli altri | come prima | come prima |
| Gemini | Flash fino al 3.6, Flash-Lite | `minimal`, `low`, `medium`, `high` | dal 3.6 niente temperatura |
| Gemini | Pro dal 3.1, Flash dal 3.7, gli alias `-latest`, un nome che non si legge | `low`, `low`, `medium`, `high` | |
| Gemini | 3 Pro (anteprima) | `low`, `low`, `high`, `high` | |
| Gemini | 2.5 | `thinkingBudget` 0 (Pro 128), 1.024, 4.096, 16.384 | |
| Gemini | 2.0 e prima | niente `thinkingConfig` | |
| OpenRouter | tutti | `none`, `low`, `medium`, `high` (li normalizza OpenRouter) | |

**Comportamento.**
- La tabella segue la documentazione dei servizi del 27/11/2026 (Groq: un valore fuori dall'insieme di un modello e' un 400; Google: `minimal` rifiutato dai Pro e dal 3.7 Flash, temperatura
  ignorata dal 3.6). Un servizio che cambia idea si vede come un 400: l'adattatore toglie il campo e, se la riprova va, lo ricorda.
- `RejectedFields`: una memoria per client (`of(http)`), solo in memoria, al piu' 128 modelli; la chiave e' servizio, indirizzo e modello. Si scrive **solo dopo una riprova riuscita**, mai sul
  solo 400. Un'app riavviata riprova i campi.

**Trappole.** Un modello nuovo di una famiglia nota prende il profilo della famiglia dal nome (`gemini-3.9-flash` e' un Flash dal 3.7): se il servizio gli da' un'altra regola, il primo 400 la
insegna e la memoria la tiene fino al riavvio. La tabella va aggiornata quando un servizio cambia i valori.

## `ToolCallAssembler`

**Cos'e'.** Ricompone le tool call di uno stream. Groq e OpenRouter mandano il nome nel primo pezzo e gli argomenti a **frammenti di stringa JSON**; Gemini una `functionCall` intera per parte. Si accumula per `index` e si parsa **una volta, alla fine**.

**Comportamento.**
- Un pezzo senza nome non produce una chiamata (`build` scarta le voci senza nome); un `id` mancante o vuoto riceve `ToolCallAssembler.localCallId()` («`call_`» + 24 caratteri, stile OpenAI, cosi' Groq lo accetta anche se la chiamata e' nata su Gemini).
- Argomenti vuoti -> `{}`; argomenti non-JSON -> `{"_raw": "<testo>"}` (`ToolCallAssembler.RAW_ARGUMENTS`; `unreadable(arguments)` ne da' il testo). Non lancia mai: un giro non cade per un JSON rotto.
- `thoughtSignature` (Gemini 3) passa dal pezzo alla `ToolCall` e va rimandata verbatim.

**Trappole.** L'`index` e' la chiave: due chiamate parallele con lo stesso indice si fondono (i provider OpenAI-compatibili lo danno sempre; Gemini lo assegna l'adattatore, in ordine di arrivo).

## `OpenAiCompatProvider`, `GroqProvider`, `OpenRouterProvider`

**Cos'e'.** `OpenAiCompatProvider` e' la base astratta che Groq e OpenRouter condividono: costruzione del corpo, **giro di auto-riparazione**, stream col suo stato. Le sottoclassi
aggiungono base URL, header e campi extra (`providerFields`) e, se serve, riscrivono la richiesta (`effectiveRequest`). `GroqProvider` e `OpenRouterProvider` sono `open` (dalla 1.26.0) per poterli sottoclassare.

**Comportamento comune.**
- **Auto-riparazione.** Un 400 il cui messaggio nomina un campo opzionale si ritenta **senza** quel campo, uno alla volta, in ordine di sospetto: `reasoning_effort`, `reasoning_format`, `include_reasoning`, `reasoning`, `response_format`,
  `parallel_tool_calls`, `stream_options`, `temperature`, `top_p`, `tool_choice`, `max_completion_tokens` (gli ultimi quattro dalla 1.29.0: i modelli di solo ragionamento rifiutano la temperatura, qualche gratuito di
  OpenRouter il `tool_choice` esplicito o il nome nuovo del tetto di uscita). **Mai** per `BadReason.TOOL_USE_FAILED` o `BLOCKED` (il messaggio puo' citare per caso un parametro dello schema di un tool, e togliere quel campo non
  aggiusta niente), e in stream **mai dopo il primo pezzo**. Dalla 4.0 (F9.10d) **il campo tolto da una riprova riuscita si ricorda** per quel servizio e quel modello (`RejectedFields`):
  la domanda dopo, con un provider nuovo costruito dalla `ProviderFactory`, parte gia' senza. Prima si ripagava lo stesso 400 a ogni domanda (col router di Groq, a ogni domanda).
- La temperatura parte solo se la richiesta la chiede e il profilo la accetta (`ModelProfile.acceptsTemperature`); di serie l'orchestratore non la chiede (`AiOrchestratorConfig.temperature = null`).
- Il corpo mette `tools` + `tool_choice` + `parallel_tool_calls` solo se ci sono tool; in stream chiede `stream_options.include_usage`.
- I messaggi `Message.ToolResult` partono come ruolo `tool` con `tool_call_id` e `name`; gli argomenti delle chiamate come **stringa** JSON.
- Uno stream con `error` aperto a meta' (Groq) o un choice con `finish_reason: "error"` (OpenRouter) lancia un `AiError` (un `AiError.BadRequest` col suo perche' se si sa leggere); il `tool_use_failed` di Groq arriva proprio cosi'.

**`GroqProvider`.**
- Catalogo in `GET /models`, Whisper in multipart, base `GroqProvider.BASE_URL`. I documenti **non** si leggono mai: `OpenAiCompatCodec.messages(..., fileParts = false)` trasforma un `ContentPart.Document` nella riga «[allegato nome: questo modello non legge i documenti]» (meglio di un 400); le immagini passano come `image_url` data-URL solo con modelli che il nome dichiara di visione.
- Con `webSearch = true` usa il modello `GroqProvider.SEARCH_MODEL` e lo strumento `browser_search` (P-41).
- `GroqProvider.PROMPT_MAX_CHARS`: il prompt di Whisper vale al massimo 224 token; 800 caratteri.

**`OpenRouterProvider`.**
- Aggiunge `HTTP-Referer` e `X-Title`; `models` con i modelli di riserva (il primario piu' fino a due, senza doppioni); `usage.include = true` (per il costo); il `reasoning` unificato.
- **`OpenRouterRouting`** (4.0, F9.10d; scelta di Alessio 4 B), il parametro `routing` del costruttore: `RELIABLE` (di serie) non manda `provider.sort`, e OpenRouter sceglie da se' (per le richieste
  con gli strumenti ordina i fornitori per qualita' delle chiamate, Auto Exacto, e bilancia il carico); `CHEAPEST` manda `provider.sort: "price"`, come faceva sempre l'engine fino alla 4.0.
  Senza niente da chiedere (politica dell'account e piu' affidabile) l'oggetto `provider` non parte.
- Documenti: parte `file` (`fileParts = true`) + plugin `file-parser` con motore `pdf-text` (gratuito; per le scansioni ci pensa l'app con le immagini). F9.13: con `ChatRequest.pdfEngine = native` (un modello che legge i file cosi' come sono, `ModelInfo.fileInput`) il motore e' `native`: Claude e Gemini leggono anche le immagini dentro il PDF. Ricerca web: plugin `web` con `webSearchMaxResults`. I due plugin possono stare insieme.
- `OpenRouterProvider.keyInfo()` -> `OpenRouterKeyInfo` (etichetta, limite e residuo in dollari, uso totale e giornaliero, `isFreeTier`): per la scheda delle impostazioni.
- Le trascrizioni viaggiano in JSON base64 o con multipart per i tempi su `/audio/transcriptions`. Il suggerimento di vocabolario (`TranscribeOptions.prompt`) parte come `prompt` solo se non e' bianco e, come su Groq, al piu' `GroqProvider.PROMPT_MAX_CHARS` (800) caratteri (R36).

**`OpenRouterDataPolicy`.** `ACCOUNT` lascia la scelta all'account, come prima. `DENY` richiede il vincolo di
[instradamento del fornitore](https://openrouter.ai/docs/guides/routing/provider-selection) in chat, nella
modifica di foto e nell'audio. La [guida STT](https://openrouter.ai/docs/guides/overview/multimodal/stt)
elenca `provider.data_collection` tra i campi JSON. La lista dei campi multipart omette `provider`, quindi per
`DENY` si richiede il JSON senza ripiego a una forma meno restrittiva. Il filtro è distinto da `zdr`.
Non prova come il servizio tratti o conservi i dati. Il comportamento remoto resta da verificare.
Perche' non `DENY` di serie: un'app che lo manda a ogni richiesta **sovrascrive l'account con la piu' stretta**, e su un modello i cui endpoint gratuiti registrano i prompt il conto e' zero endpoint — «No endpoints found matching your data policy»,
che `AiErrorMapper` legge come `MODEL_UNAVAILABLE`. Il modello smette di funzionare senza che nessuno abbia cambiato niente (1.30.0).

**Trappole.**
- Un 400 che nomina un campo opzionale **non** e' mai la fine della domanda, ma ogni auto-riparazione e' una richiesta in piu' sul tetto giornaliero (su OpenRouter gratuito e' lo stesso per qualunque modello).
- Sottoclassare `OpenAiCompatProvider` per un altro servizio compatibile OpenAI funziona (`providerFields`, `extraHeaders`, `supportsFileParts`, `optionalFields`), ma `ProviderId` ha quattro valori: l'integrazione in `ProviderFactory` e' dell'engine.
- Su Groq la ricerca web **non** convive con i tool: se la domanda li ha, la ricerca fatta nella stessa richiesta li azzera.

## `GeminiProvider`, `GeminiCodec`, `GeminiSchema`

**Cos'e'.** Gemini via `generateContent` / `streamGenerateContent?alt=sse` (stabile; l'Interactions API e' ancora beta). Autenticazione con l'header `x-goog-api-key`. Il dialetto vive in `GeminiCodec` (puro, testabile).

**Comportamento.**
- **Le parti del modello si conservano grezze** in `Message.Assistant.raw` (`rawProvider = GEMINI`) e si rimandano identiche: Gemini 3 pretende di rivedere le sue **thought signature** sulle `functionCall`, e una parte ricostruita a mano senza firma e' un 400. Per le chiamate nate altrove
  (dopo un cambio di provider) si usa il valore di bypass `GeminiCodec.SKIP_SIGNATURE`. Le parti marcate `thought` non si mostrano e non si conservano.
- I risultati dei tool consecutivi si **fondono in un solo turno `user`** di `functionResponse`; il system prompt va in `systemInstruction`.
- Dalla 4.0 (F9.10g) la `functionResponse` porta l'`id` della `functionCall` a cui risponde, quando Gemini gliel'ha dato (Gemini 3 lo da' a ogni chiamata, e la documentazione chiede di
  rimandarlo): con due chiamate parallele allo stesso strumento le risposte non si appaiano piu' per ordine. Una chiamata nata altrove (un altro servizio, un Gemini che l'id non lo dava)
  resta senza, come prima.
- Ricerca web: `google_search` nello stesso elenco `tools` delle funzioni; le fonti vengono dai `groundingChunks` del candidato.
- `GeminiSchema.sanitize`: Gemini accetta un sottoinsieme di JSON Schema e risponde 400 a `additionalProperties`, `$schema`, `default`, `examples`; si tengono solo le chiavi che capisce (`type`, `description`, `enum`, `properties`, `required`, `items`, `nullable`, `format`, `minimum`, `maximum`, `anyOf`, `title`), ricorsivamente. Vale per ogni tool, sempre.
- **Degradazioni su un 400 generico** (solo `BadReason.GENERIC`; un modello sparito il cui nome contiene «thinking», o un contesto troppo lungo, non si aggiustano cosi'): se il messaggio parla di «thinking» prima `thinkingLevel = low`, poi via tutto il `thinkingConfig`; se parla di «schema» il `jsonSchema` passa da `responseJsonSchema` a `responseSchema` ripulito.
  Dalla 4.0 (F9.10d) il ripiego che ha funzionato **si ricorda** per quel modello (`RejectedFields`), come i campi di Groq e OpenRouter.
- Il pensiero segue il profilo (F9.10d): niente `minimal` ai Pro e ai Flash dal 3.7 (arriva `low`), `thinkingBudget` ai 2.5, niente `thinkingConfig` ai 2.0; il posto per il pensiero
  (`reasoningMaxTokens`) si somma a `maxOutputTokens` quando pensa. Dal 3.6 la temperatura non parte (Google: e' ignorata).
- Uso: `promptTokenCount` come ingresso, **uscita = candidati + pensieri** (il thinking si paga e conta nel tetto di uscita).
- `finishReason`: `MAX_TOKENS` -> `LENGTH`; `SAFETY`, `RECITATION`, `PROHIBITED_CONTENT`, `BLOCKLIST`, `SPII` -> `BLOCKED`; un `promptFeedback.blockReason` e' un `AiError.BadRequest` «bloccato: ...» (`BadReason.BLOCKED`).
- Trascrizione con un modello di chat, senza tempi (per Gemini Transcribe vedi P-37). L'audio va in linea (`inlineData`) con un prompt «Transcribe the speech ... verbatim» e, se c'e', `Context: <hint>`; se il modello risulta indisponibile (400 o 404 riconosciuto nella sola dettatura senza tempi) si può riprovare con `GeminiProvider.FALLBACK_TRANSCRIBE_MODEL`. Il ripiego e' un tentativo a parte: se il budget dell'app (`ProviderAttemptLifecycle.beforeAttempt`) non lo ammette, esce `ProviderAdmissionDenied` con il 400 del primo modello fra le eccezioni soppresse (`suppressed`, R36).
- `listModels` scorre le pagine (200 per pagina, fino a 2000 modelli).

**Trappole.**
- Una `functionCall` **senza** thought signature e senza bypass e' un 400 su Gemini 3: non costruire a mano `Message.Assistant` con `toolCalls` per Gemini senza `raw` o senza `ToolCall.thoughtSignature` (il bypass lo mette il codec, ma e' un valore documentato, non una garanzia eterna).
- Gemini non manda **nessun header di limiti**: `RateLimitInfo` resta `EMPTY` e il `retry-after` si legge da `RetryInfo.retryDelay` nei dettagli dell'errore.
- `GeminiProvider.FALLBACK_TRANSCRIBE_MODEL` e' un nome scritto nel codice: se Google lo ritira, il ripiego smette di funzionare (il default della trascrizione, `AiDefaults.GEMINI_STT`, ha lo stesso rischio e viene dal catalogo solo se l'utente lo cambia).

## `ModelCatalog` e `ModelCatalogue`

`ModelCatalogue(chat, stt, image)` separa i tre usi. `ModelInfo` descrive un modello, le modalità e i prezzi
dichiarati. Per le immagini e le trascrizioni vedi P-33 e P-37 sopra.

**Firma essenziale.**

```kotlin
ModelCatalog.groq(body)        // GET /models di Groq     -> ModelCatalogue
ModelCatalog.gemini(models)    // elenco `models` di Gemini
ModelCatalog.openRouter(body)  // GET /models di OpenRouter
ModelCatalog.openRouterTranscriptions(sttBody, body) // capacità e prezzi di OpenRouter
ModelCatalog.mistral(body) // GET /models di Mistral
ModelCatalog.preferredFirst(models, preferred)   // il preferito in testa, poi contesto decrescente e nome
```

**Comportamento (cosa entra nella chat).**

| provider | fuori dalla chat | note |
|---|---|---|
| Groq | `whisper` -> trascrizione; poi `tts`, `orpheus`, `playai`, `guard`, `safeguard`, `embed`, `compound`, `moderation`; `active: false` | `supportsTools = true` per tutti; ragionamento se il nome ha `qwen`, `gpt-oss`, `deepseek`, `r1`; visione solo da `ProviderCapabilities.guess`; documenti mai |
| Gemini | senza `generateContent`; `embedding`, `imagen`, `image`, `tts`, `veo`, `robotics`, `computer-use`, `gemma` (niente tool), `transcribe`, `live`, `native-audio`, `aqa` | tutti con visione + documenti + audio in linea; i `transcribe` (non `live`) vanno nella lista STT; i **flash non-lite** si aggiungono in coda alla lista STT come «(audio inline)» di ripiego |
| OpenRouter | uscita senza `text`; nomi con `embedding`, `imagen`, `tts`, `veo`, `guard`, `moderation`, `rerank`, `whisper`, `transcribe`, `-stt`; **modelli senza `tools` fra i parametri supportati** | gratuito se finisce in `:free` **o** prezzi a zero; visione dalle `input_modalities`; documenti **sempre** (il parser di OpenRouter legge i PDF per chiunque); la lista chat ha i gratuiti in testa, poi per nome |

**Trappole.**
- Una regola per sottostringa **sbaglia sui nomi nuovi**: un modello di chat con «image» nel nome sparisce dalla lista di Gemini. E' il compromesso voluto; si corregge nelle liste di `ModelCatalog`, non nell'app.
- `ModelCatalogue.chat(id)` e' una ricerca lineare per id esatto: l'id di Gemini non porta il prefisso `models/` (si toglie nel catalogo).
- OpenRouter: il catalogo e' pubblico e grande, e i `:free` cambiano ogni settimana. **Non si scrivono liste di modelli nel codice dell'app**: si usano le euristiche di `OpenRouterCatalog`.

## `ProviderCapabilities`

**Cos'e'.** Cosa un modello sa prendere in ingresso **quando il catalogo non lo dice**: `ProviderCapabilities.of(provider, model, catalogue)` torna `ModelInfo.capabilities` se il modello e' nel catalogo, altrimenti `ProviderCapabilities.guess`.
Gemini e' multimodale per intero; OpenRouter legge i documenti di chiunque col suo parser e vede le immagini dove il nome lo suggerisce; Groq vede solo coi modelli che lo dicono nel nome e non legge documenti mai.

**Comportamento.** Il nome e' di visione se contiene uno di: `vision`, `llama-4`, `scout`, `maverick`, `gemini`, `gpt-4o`, `gpt-5`, `claude`, `pixtral`, `qwen-vl`, `qwen3-vl`, `vl-`.

**Trappole.** Un catalogo vecchio di un modello rinominato fa cadere nell'euristica: un PDF puo' arrivare a un modello che non lo legge (OpenRouter: lo legge il parser, quindi va bene; Groq: `attachmentFallback` o riga «non leggibile»).

## Cosa legge ogni modello: `AiFileReading`, `AiFileTokens`, `AiFileCost` (4.0, F9.13)

- `AiFileReading.of(provider, model, catalogue, visionHelper, officeVerified)`: i tipi letti cosi' come sono (`nativeTypes`), le pagine di un PDF, il tetto di un originale, se e' un router. Gemini: PDF (1.000 pagine) e foto, Office solo dopo la prova (`officeVerified`), 14 MB in linea (prudente, da verificare). OpenRouter: il PDF solo se il catalogo dice `file` (`ModelInfo.fileInput`, letto da `architecture.input_modalities`), 600 pagine per Claude (100 coi modelli da 200.000), 1.000 per Gemini, 100 per gli altri; le foto solo se il catalogo dice `image`. Groq: mai PDF, le foto coi modelli che vedono. Un router (`openrouter/…`): niente, le foto solo col «Supporto visivo». Senza catalogo: il caso prudente, niente.
- `AiFileTokens.estimate(original, mime, pages, chars, provider, model)`: testo = caratteri / 4; PDF su Gemini 258 a pagina (560 coi Gemini 3), su Claude 2.250, altrove 1.500; foto 1.800 (1.120 su Gemini 3). `part(...)` pesa una parte della storia (un PDF col parser di OpenRouter 800 a pagina, su Groq il testo dell'app, al piu' 3.000). `corrected(promptTokens, restEstimate)` dopo la prima domanda.
- `AiModelCost` (F9.12 e F9.13, **in un posto solo**): la domanda tipica (6.000 gettoni in ingresso, 600 in uscita) e
  `centsPerQuestion(model)`; la usano `FluidModelWords.cost` di `engine-ai-ui` e il segno dei file.
- `AiFileCost.of(provider, model)`: `free`, `low`, `medium`, `high` (la domanda tipica di F9.12: 6.000 in ingresso, 600 in uscita), mai nomi o prezzi.

## `OpenRouterCatalog`

**Cos'e'.** Le **euristiche** sul catalogo di OpenRouter: quale gratuito con tool diventa il predefinito alla verifica della chiave (`pickDefaultFree`) e quali otto stanno sotto «Consigliati» (`recommended`). Sono euristiche, non liste: una lista nel codice sarebbe vecchia alla prima release.
L'unica lista e' `AiDefaults.OPENROUTER_AVOID`.

**Comportamento.** `score`: ragionamento +3, contesto >= 64k +2 (>= 128k un altro +1), famiglia nota con function calling (`qwen`, `nemotron`, `glm`, `deepseek`, `llama`, `mistral`, `kimi`, `minimax`, `gemini`, `claude`, `gpt`, `grok`, `hermes`; non Gemma: niente tool) +2, `preview`/`exp` -1;
`Int.MIN_VALUE` se il modello non ha tool o e' da evitare. `recommended(catalogue, limit = 8)`: solo punteggio >= 2, gratuiti in testa, poi punteggio, prezzo crescente, contesto.

**Trappole.** `AiDefaults.OPENROUTER_AVOID` (Inkling di Thinking Machines: risponde solo dentro un harness agentico e a una domanda di chat si rifiuta) vale in **tutti** i punti di scelta; una scelta salvata su un modello da evitare conta come nessuna scelta (1.29.0).

## Token, costanti, Defaults

| costante | valore | dove |
|---|---|---|
| `GroqProvider.BASE_URL` | `https://api.groq.com/openai/v1` | |
| `GeminiProvider.BASE_URL` | `https://generativelanguage.googleapis.com/v1beta` | |
| `OpenRouterProvider.BASE_URL` | `https://openrouter.ai/api/v1` | |
| `GroqProvider.SEARCH_MODEL` | `openai/gpt-oss-120b` | ricerca web su Groq |
| `GroqProvider.PROMPT_MAX_CHARS` | 800 | prompt di Whisper, anche per la trascrizione di OpenRouter (R36) |
| `GeminiProvider.FALLBACK_TRANSCRIBE_MODEL` | `gemini-3.6-flash` | ripiego della trascrizione |
| `GeminiCodec.SKIP_SIGNATURE` | `skip_thought_signature_validator` | bypass delle thought signature |
| `AiDefaults.GROQ_CHAT` / `GROQ_CLASSIFIER` / `GROQ_STT` | `qwen/qwen3.8-27b` / `openai/gpt-oss-20b` / `whisper-large-v3` | il router era `llama-3.1-8b-instant` fino alla 4.0 (F9.10j); Qwen 3.8 e' fra i modelli «Preview» di Groq |
| `AiDefaults.GEMINI_CHAT` / `GEMINI_CLASSIFIER` / `GEMINI_STT` | `gemini-3.6-flash` / `gemini-3.5-flash-lite` / `gemini-3.5-transcribe` | poi riallineati al catalogo (`latestGemini`) |
| `AiDefaults.OPENROUTER_STT` / `OPENROUTER_CHAT_FALLBACK` | `openai/whisper-large-v3` / `google/gemini-3.6-flash` | il secondo e' a pagamento |
| `AiDefaults.OPENROUTER_FREE_ROUTER` | `openrouter/free` | il router dei gratuiti, in testa alla chat (4.0, F9.10j) |
| `AiDefaults.OPENROUTER_CHAT_PREFERRED` / `OPENROUTER_DEEP_PREFERRED` / `OPENROUTER_CLASSIFIER_PREFERRED` | `openrouter/free`, `nvidia/nemotron-3.5-lightning:free` / `nvidia/nemotron-3-ultra-550b-a55b:free` / `google/gemma-4-26b-a4b-it:free`, `nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free` | usate se presenti nel catalogo; i due MiniMax gratuiti tolti nella 4.0 (F9.10j: OpenRouter non li offre piu') |
| `AiDefaults.OPENROUTER_AVOID` | due id di Inkling | mai proposti |

Questi sono default di **prodotto**, rivisti a ogni release dell'engine: un'app non li copia, li legge (`AiDefaults`) o, meglio, lascia fare a `AiKeyVerifier`.

## Cosa e' verificato dai test

- `CodecTest`: forma esatta del JSON OpenAI (ruoli, `tool_calls` con argomenti stringa, `tool_call_id`), due tool call parallele, stream a frammenti con uso e ragione, argomenti malformati che non fanno cadere il giro, dialetto Gemini (`systemInstruction`, `functionCall` con firma, `functionResponse` fusi), parti grezze rimandate identiche, `GeminiSchema.sanitize`, cataloghi Groq e OpenRouter su elenchi veri.
- `ContentPartsTest`: utente di solo testo = stringa, con parti = lista; un documento e' parte `file` solo dove il provider la accetta; `inlineData` su Gemini; capacita' da catalogo o da nome; scelta del profondo (documenti, visione, contesto, non un modello piccolo); catalogo su disco con visione e documenti.
- `FailureCodecTest`: la chiamata malformata di Gemini e' una risposta vuota con fine `OTHER`; un blocco porta la sua ragione; un errore a stream aperto si classifica.
- `OpenRouterDataPolicyTest`: senza scelta non si manda niente, `DENY` manda `data_collection`.
- F9.10g: `GeminiCallIdTest` (l'`id` nella `functionResponse` solo per le chiamate che Gemini ha visto).
- F9.10d: `ModelProfileWireTest` (sul filo: il router Llama di Groq senza ragionamento e col `json_object`, gpt-oss che non si spegne e senza `reasoning_format`, Kimi, Qwen e un modello
  sconosciuto come prima, i Gemini senza `minimal`, il budget dei 2.5, niente pensiero ai 2.0, OpenRouter senza `sort`), `RejectedFieldsMemoryTest` (il campo e il ripiego ricordati per
  modello e per client, anche in stream), `OutputCapTest` (il posto del ragionamento su Gemini e Groq), `OpenRouterRoutingTest` (l'interruttore, la quota di OpenRouter).
- F9.10j: in `ModelProfileWireTest` la richiesta vera di `AiRouter` sul filo di Groq: gpt-oss chiede `max_completion_tokens` 632 (120 + 512), un Llama e un
  Qwen spento restano a 120.
- `WebSearchCodecTest`: plugin `web` solo con la ricerca (accanto al parser PDF), Groq su GPT OSS senza strumenti locali, fonti da `annotations` / `search_results` / `groundingChunks` senza doppioni, accumulo nello stream.
- `StreamTimeoutTest` (in `net`): il timeout della richiesta arriva alla socket, in stream e senza; un `tool_use_failed` non passa dall'auto-riparazione anche se nomina un campo.
- R39 · P-94: `R39P94ThinkingWireTest`, con stream finti scritti a mano (niente rete, niente chiavi): OpenRouter chiede i pensieri solo nello stream (senza `exclude`) e manda
  la traccia di Claude come `Thinking` una volta sola anche se arriva in `reasoning` e in `reasoning_details`; i riassunti di OpenAI con `summary`, le voci cifrate non lette ma
  rimandate; Groq `parsed` e `include_reasoning: true` nello stream, `hidden` e `false` senza; `reasoning_content` di DeepSeek e Qwen; un servizio senza pensieri da' gli stessi
  pezzi; Gemini `includeThoughts` solo nello stream e non con budget 0, le parti `thought` fuori da testo e parti grezze, la riprova senza `includeThoughts`; il `toString`.
- **Non coperto**: le chiamate di rete vere ai quattro servizi (i test usano un server locale e fixture); il comportamento di Gemini con le thought signature reali.

## Dove guardare

Radice: `engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/provider/`.

| file | cosa c'e' dentro |
|---|---|
| `Model.kt` | il modello neutro (`Message`, `ContentPart`, `ToolCall`, `ToolSpec`, `ChatRequest`, `ChatTurn`, `ChatDelta`, `Usage`, `Citation`), `ModelTier`, `ModelInfo`, `ModelCatalogue`, `ChatProvider` |
| `ProviderId.kt`, `ProviderFactory.kt` | i quattro servizi e la fabbrica (`ReadyProvider`) |
| `OpenAiCompatCodec.kt`, `OpenAiCompatProvider.kt` | dialetto OpenAI e giro di auto-riparazione |
| `GroqProvider.kt`, `OpenRouterProvider.kt` | le due sottoclassi, `OpenRouterKeyInfo`, `OpenRouterDataPolicy` |
| `GeminiProvider.kt` | `GeminiProvider`, `GeminiCodec`, `GeminiSchema` |
| `ModelCatalog.kt`, `OpenRouterCatalog.kt`, `Capabilities.kt` | cataloghi, euristiche, `ProviderCapabilities`, `TierDefaults` |
| `ToolCallAssembler.kt` | ricomposizione delle tool call di uno stream |

Altre schede: il giro dei tool e il failover in [ai-orchestrator.md](ai-orchestrator.md); chiavi, impostazioni e rete in [ai-chiavi-rete-voce.md](ai-chiavi-rete-voce.md); l'interfaccia in [ai-ui.md](ai-ui.md); i tool federati in [ai-bridge.md](ai-bridge.md); le regole trasversali in [`../regole.md`](../regole.md).

## Novita 3.0.7: tentativi del provider

`ChatRequest.beforeDispatch` osserva la preparazione del tentativo, riprove dei parametri comprese.
Per il segnale finale usare `ProviderTransportStart`, descritto sopra. `lifecycle` ammette e liquida ogni
tentativo tramite `ProviderAttemptLifecycle`.
`ProviderExecutionContext` propaga identita, scopo e observer alle richieste interne.
I default sono inerti. Un rifiuto di ammissione o un errore dell'observer interrompe il giro senza
failover automatico. La liquidazione avviene anche in cancellazione; una risposta non prova un addebito.
`ModelInfo.visionVerified` distingue modalita dichiarate dal catalogo da capacita ipotizzate.
`ModelCatalog.openRouter` mantiene il filtro storico; `includeModelsWithoutTools = true`
include anche modelli testuali senza tool. Le app scelgono esplicitamente questa estensione.
