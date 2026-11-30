<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-ui-chat.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-ai-ui: il kit della chat (bolle, composer, «in fondo», Markdown)

Cio' che serve per una **conversazione a pagina intera**: la lista che si apre in fondo e segue la risposta solo se la si
sta guardando, la bolla della domanda a destra, la risposta senza card, la coda, il composer di vetro con l'alone in ascolto,
le azioni sotto un messaggio. Il testo delle risposte e' `FluidMarkdown` di `engine-ui` (qui c'e' solo l'opzione che nasconde i
marcatori `[[chip]]`). Tutto e' **senza dominio**: i messaggi, le versioni, gli allegati veri, i plugin, la coda come
concetto di runtime, i saluti per ora del giorno sono dell'app; il kit mette gli **slot** dove metterli.

Modello mentale: la pagina tiene una `LazyColumn` di messaggi; `FluidFollowBottom` decide quando scendere; `FluidComposer` e'
un `padding` in fondo alla lista (la sua altezza vera, piu' tastiera e barra di navigazione, e' cio' che la regola del fondo
misura). Il resto sono mattoni da mettere negli item. Overlay e dock sono in [ai-ui-overlay.md](ai-ui-overlay.md); le
parole in [ai-ui-stringhe.md](ai-ui-stringhe.md); le firme complete in [../api/ai-ui.md](../api/ai-ui.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| la domanda dell'utente, a destra | `FluidUserBubble` |
| la risposta (testo a tutta larghezza, stato, chip, azioni) | `FluidAssistantBubble` |
| la risposta in corso quando non c'e' ancora una riga salvata (chat nuova) | `FluidLiveBubble` |
| una domanda scritta mentre l'assistente lavora, in attesa | `FluidQueuedBubble` |
| la pagina vuota con nome, frase e suggerimenti | `FluidEmptyGreeting` |
| cosa dire di una risposta senza testo (fallita, fermata, vuota) | `fluidOutcomeLines` + `FluidBubbleOutcome` |
| il campo dell'assistente **dentro la barra** di `FluidScreen`, che cresce di riga in riga, con l'alone animato | `fluidAssistantField(state, action, onSend, …)` (vedi «Il composer dentro il campo») |
| la barra in fondo (campo, +, chip del modello, microfono/invio/stop) | `FluidComposer` (il composer di prima, che resta) |
| quale tasto mostrare a destra del composer | `fluidComposerAction(...)` |
| il testo scritto dal composer, anche scritto da fuori | `FluidComposerState` / `rememberFluidComposerState()` |
| il chip «Questa pagina» fra le pillole: la pagina passa a PampAI con la domanda (F9.1) | `FluidComposerPagePill(title, included, onIncludedChange, onShowContents)` |
| il lavoro di PampAI in un'app che le chiede: la riga del passo in corso, al tocco il ragionamento intero, poi «Ci ho lavorato …» (R4) | `FluidAssistantReasoning(steps, working, workMillis = …)`; la sola riga: `FluidAssistantStatusRow(step)` |
| l'alone mentre ascolta, e la riga con le parole che arrivano | `rememberFluidListeningGlow` + `FluidComposerVoiceLine` |
| icona sotto un messaggio (Copia, Condividi) | `FluidSmallAction`; con la parola accanto `FluidPillAction` |
| copiare o condividere una risposta | `fluidCopyToClipboard`, `fluidShareText` |
| una lista che si apre in fondo e segue la risposta | `rememberFluidChatScroll` + `FluidFollowBottom` |
| la risposta di una pagina di impostazioni o di un overlay | non qui: [ai-ui-overlay.md](ai-ui-overlay.md) |
| Markdown fuori da una risposta d'assistente (note, novita') | `FluidMarkdown` di `engine-ui`, **senza** `FluidAssistantMarkdownOptions` |

**Non cosi'**: non usare `FluidTextField` nel composer ("un pozzo grigio sotto il testo" e' giusto in un modulo e sbagliato
dentro una capsula di vetro): c'e' `FluidComposerField`, con le parole direttamente sul vetro.

## Montare una chat

```kotlin
val keys = rememberFluidChatScrollKeys()
val scroll = rememberFluidChatScroll(key = keys.keyFor(conversationId, liveShown = live != null))
val composer = rememberFluidComposerState()
val backdrop = rememberGlassBackdrop()

LazyColumn(state = scroll.list, contentPadding = PaddingValues(bottom = composerHeightPlusInsets)) {
  items(messages, key = { it.id }) { m ->
    if (m.fromUser) FluidUserBubble(m.text) else FluidAssistantBubble(m.text, contentKey = m.id, settled = true)
  }
  live?.let { item { FluidLiveBubble(state, pending, onConfirm = { id, yes -> vm.resolve(id, yes) }) } }
}
FluidFollowBottom(scroll)      // niente da disegnare: ascolta la lista e il dito
FluidComposer(
  value = composer.text, onValueChange = { composer.text = it },
  backdrop = backdrop,
  action = fluidComposerAction(composer.text.isNotBlank(), busy = state.isBusy, listening = state is AssistantState.Listening, speaking = speaking),
  onSend = { if (vm.send(composer.text)) { composer.sent(); scroll.revealLatest() } },
  onStop = { vm.cancel() }, onVoice = { vm.startListening() }, onStopListening = { vm.stopListening() }, onMute = { speaker.stop() },
)
```

La chiave della lista cambia quando si apre un'altra conversazione: la lista riparte e va in fondo.

## «In fondo»: `FluidFollowBottom`

**Cos'e'.** Le tre regole delle chat che si usano: (1) la conversazione **si apre gia' in fondo**, senza scorrere davanti a tutti i
messaggi, e tornando dalle impostazioni ritrova il punto; (2) mentre la risposta si forma la lista la segue **solo se si e'
in fondo** (a meno di 48 dp): chi e' risalito a rileggere non viene riportato giu', si riaggancia tornando lui in fondo;
(3) una domanda appena mandata porta in fondo **con la molla**, anche da risaliti.

**Comportamento.**

- **Nessun loop di fotogrammi**: si ascoltano la misura della lista e il dito con `snapshotFlow` (`layoutInfo`,
  `isScrollInProgress`), cosi' a riposo non si chiede nessun fotogramma e la batteria non se ne accorge.
- Attende la prima misura (al massimo 600 ms, poi mostra comunque) e porta in fondo **prima** di impostare `positioned`: finche'
  `positioned` e' falso la lista non si disegna (uno o due fotogrammi), cosi' non si vede la cima un attimo prima del salto.
- Il fondo e' `distanceToEnd()`: dal bordo basso dell'ultimo item (piu' il padding in fondo, cioe' il composer) al bordo basso
  della lista; `null` se l'ultimo item non e' in vista. `jumpToEnd()` e' il salto di una volta.
- Il fondo si insegue **solo quando si allontana da solo** (il contenuto cresce, il composer o la tastiera si alzano): un dito
  lasciato a venti pixel dal fondo resta dov'e'. Item nuovi lontani -> molla; crescita di pochi pixel -> inseguimento senza animazione.
- Con il movimento ridotto la molla diventa un salto (`toEnd(animated = !reducedMotion)`).
- Il dito ha la precedenza: uno scorrimento nostro interrotto dal dito non chiude l'ascolto del fondo (`guarded`).

**La decisione e' pura**: `FluidFollowRule.decide(follow, scrolling, distance, newItems, grew, revealed, slackPx)` ritorna
`FluidFollowDecision(follow, action)` con `FluidFollowAction.None`, `ScrollToEnd`, `ChaseGrowth`. Ordine dei casi: `revealed` ->
in fondo e riaggancia; `scrolling` -> decide il dito; `!follow` -> ci si riaggancia solo tornando in fondo; ultimo item non in
vista, o item nuovo oltre lo scarto -> `ScrollToEnd`; crescita -> `ChaseGrowth`. **La crescita del contenuto non stacca mai il
seguito**: e' la risposta che si allunga. E' la parte che sbaglia in silenzio (una lista che salta sotto il dito di chi
rilegge): per questo e' una funzione e si prova sul computer.

**`FluidChatScroll`** tiene `list` (il `LazyListState`), `positioned`, `follow` e `reveals`. `revealLatest()` (da chiamare quando
parte una domanda) riaggancia il seguito e incrementa `reveals`. Si salva con la pagina (`Saver`: posizione, `positioned`,
`follow`): tornando dalle impostazioni **a meta' risposta** il seguito riprende da solo.

**`FluidChatScrollKeys`** (con `rememberFluidChatScrollKeys()`): quale lista mostra la chat. Una per conversazione; l'eccezione e'
la chat nuova che nasce su disco mentre l'assistente le risponde: e' la stessa pagina, e cambiarle lista vorrebbe dire rifarla
da capo (e nasconderla per un fotogramma) proprio mentre la prima risposta arriva. Allora la conversazione appena nata
**eredita** la chiave della chat nuova. `keyFor(conversationId, liveShown)`: `liveShown` dice se c'e' una risposta viva.

**`FluidFollowAnswer(scroll, following)`**: lo stesso per una colonna con uno scorrimento solo (la card dell'overlay): ogni
120 ms torna in fondo se ci si era, scarto 12 dp (`FluidFollowRule.followColumn`).

**Trappole.**

- Il **padding in fondo** della lista deve essere l'altezza vera del composer + tastiera + barra: la regola misura contro quello.
  Un padding fisso fa "arrivare" l'ultima riga sotto il composer.
- Se non chiami `scroll.revealLatest()` all'invio, una domanda mandata da risaliti non riporta in fondo.
- `FluidFollowBottom` non disegna niente: va dichiarato **una volta** accanto alla lista, non dentro un item.

## Le bolle

### `FluidUserBubble`

**Cos'e'.** La domanda: una bolla `primaryContainer` a destra (angoli `FluidRadius.Card`), larga al massimo l'86% della riga. Non e'
una card a tutta larghezza: in una conversazione le due voci si distinguono per **forma** prima che per etichetta.

**Slot** (li scrive l'app): `leading` (fuori a sinistra, es. una matita «modifica» solo sull'ultima domanda), `attachments`
(le miniature vere: l'engine non conosce una libreria d'immagini), `below` (es. le frecce «‹ 2/3 ›» di versioni).

**Azioni.** `actions: List<FluidMessageAction>` (`label`, `icon`, `onClick`) sono le voci del menu di pressione lunga **e** le azioni
personalizzate di TalkBack (le stesse, una volta). `extraAccessibilityActions` aggiunge azioni solo per TalkBack. Senza `actions`
la pressione lunga non apre niente.

`style = FluidMessageStyle.Card` disegna invece una `FluidCard` con l'etichetta `userLabel`: per le pagine fatte di carte (un
elenco), non per una chat. `glass` mette la carta in vetro.

### `FluidAssistantBubble`

**Cos'e'.** La risposta: testo a tutta larghezza, **senza card**. Una risposta chiusa in un riquadro si legge come una scheda; una
conversazione vuole che le parole stiano sulla pagina.

**Firma essenziale** (i parametri che contano):

```kotlin
FluidAssistantBubble(
  text = answer,
  streaming = false,            // il testo sta arrivando: i caratteri nuovi arrivano sfocati, uno dopo l'altro
  settled = !streaming,         // il lavoro e' finito: azioni e chip si mostrano
  contentKey = message.id,      // identita' del messaggio (vedi sotto)
  status = "…", statusError = false,
  header = { /* la traccia dei passi, dominio */ },
  confirmation = pending, onConfirm = { id, yes -> … },
  outcome = FluidBubbleOutcome.None, busy = streaming,
  chips = chips, onChip = { … }, switchLine = "Ha risposto Gemini: …",
  actions = { FluidSmallAction(icon, "Copia", onClick = { … }) },
  arrival = FluidTextArrival.Streaming, // M7: come arriva il testo e come esce la risposta di prima
)
```

**Comportamento.**

- **La fine della risposta e' un movimento, non cinque.** Prima, al «fatto», la riga di stato spariva di colpo, la traccia
  compariva, i paragrafi diventavano Markdown, le azioni spuntavano e la misura animata si spegneva a meta'. Ora il testo e' lo stesso
  nodo (`FluidMarkdown` con `streaming` che torna falso), azioni e chip **sfumano dentro**, e la colonna anima la sua misura
  (`animateSize`, di serie = `streaming`; molla `DampingChrome`/`ResponseSnappy`). Dal 28/11 (M7) la misura **non ritaglia**
  (la riga nuova usciva tagliata in orizzontale mentre la bolla si allungava: `animateContentSize` ritaglia ai limiti
  animati) e una molla partita **finisce anche dopo la fine della risposta** (prima, con `animateSize` che tornava falso,
  l'altezza saltava a meta'). Con `style = Card` la carta resta un contenitore che si apre e ritaglia.
- `contentKey`: «e' nato adesso?» si decide **al primo passaggio per messaggio** (se al primo passaggio il testo c'era gia' ed
  e' fermo, la chat e' stata riaperta e il testo e' gia' letto: non si rivela; se sta arrivando, e' nato adesso anche quando il
  suo primo pezzo e' gia' li'). Una versione vecchia ritrovata con le frecce non si ri-rivela.
  Senza `contentKey` ogni ricomposizione ripartirebbe da zero. Il tuo `id` di messaggio va bene.
- **Una risposta nuova parte dal vuoto** (M7). Quando `contentKey` cambia, o il testo torna vuoto, la risposta di prima lascia
  il posto alla nuova come dice `arrival.exit`: di serie **esce sfocandosi** (le curve di chi esce di R7: sparita a 200 ms) mentre la nuova
  arriva; con `FluidTextExit.Cut` **sparisce di colpo**. Una risposta **rigenerata** vuole il taglio:
  `arrival = FluidTextArrival.Streaming.copy(exit = FluidTextExit.Cut)`. Fino a M7 «Ripeti» teneva fermo il prefisso uguale
  («Certo! Ecco») e faceva sparire il resto in un fotogramma.
- **Il ritardo** (`arrival.lagMillis`, di serie pochi millisecondi): un ritardo piu' lungo (PampAI, per esempio 300 ms) fa
  comparire il testo quando il Markdown sa gia' che blocco e' (un elenco, un titolo, una tabella).
- I chip arrivano con il messaggio finale (`AnimatedVisibility` con `fadeIn`, nessuna con movimento ridotto) e sono `FluidChip`.
- `switchLine` sta sotto i chip: la riserva automatica e' accesa di default, un servizio che cambia in silenzio e' un modello
  che cambia in silenzio. Costruiscila con `FluidAssistantTexts.switchLine(switches, assistantStrings)`.
- Le `actions` stanno in una riga che compare **solo a `settled`**.
- `status` e' la riga sopra il testo (blu `primary`, rossa se `statusError`): di solito `FluidAssistantTexts.statusLine(state, assistantStrings)`.
- Con `style = Card`: una `FluidCard` con l'etichetta `assistantLabel`, evidenziata se l'esito e' `Failed`.

### `FluidBubbleOutcome` e `fluidOutcomeLines`

**Cos'e'.** Come finisce una risposta senza (o oltre) il suo testo, come **tabella pura**: la parte che si dimentica un caso (una
risposta fermata a meta' che sembra tronca per un guasto). Esiti: `None`, `Failed(message)`, `Cancelled`, `Empty`, `Interrupted`.

`fluidOutcomeLines(outcome, hasText, busy, settled, strings)` ritorna `FluidOutcomeLines(instead, after)`:

| esito | senza testo (`instead`) | con testo (`after`) |
|---|---|---|
| `Failed(msg)` | `msg` in rosso | testo resta, `msg` piccola e rossa sotto |
| `Cancelled` | «Fermata prima della risposta.» (grigio) | «Fermata qui.» solo a lavoro finito (`settled`) |
| `Empty` | «Nessuna risposta: il servizio non ha scritto niente.» (se non `busy`) | niente |
| `Interrupted` | «Interrotta: l'app si e' chiusa prima della risposta.» (se non `busy`) | niente |
| `None` | niente | niente |

Mentre lavora (`busy`) `Empty` e `Interrupted` non dicono nulla: lo dice la riga di stato. Il `message` di `Failed` viene di solito
da `FluidAssistantTexts.failure(...)` (vedi [ai-ui-stringhe.md](ai-ui-stringhe.md)).

### `FluidLiveBubble`

**Cos'e'.** La risposta in corso quando la conversazione e' nuova e non c'e' ancora un messaggio salvato: la domanda (dallo stato, finche'
la riga non arriva) e sotto riga di stato e testo. Tutto da `AssistantState`. Mostra anche il testo di `Done`, `Failed` e `Cancelled`:
fra la fine della risposta e il primo messaggio salvato passa un fotogramma, e in quel fotogramma il testo non deve sparire. La bolla della
domanda e' la stessa che `FluidUserBubble` disegna un attimo dopo, nello stesso posto: il cambio non si vede. Passa `contentKey = "live"`.

### `FluidQueuedBubble`

La domanda scritta mentre l'assistente lavorava: la bolla piu' tenue (alpha 0,6), con sotto «In coda» e una X (`FluidSmallAction`) che la
riporta nel campo. Il **concetto di coda e' dell'app** (un runtime che la tiene): qui c'e' solo come si vede. `attachmentCount > 0`
aggiunge «N allegati».

### `FluidEmptyGreeting`

Un segno (slot `mark`), il nome al centro, una frase, e dei suggerimenti toccabili (`FluidChip`). La frase e i suggerimenti li sceglie
l'app (sono dominio) e si scelgono **una volta per apertura**, non a ogni ricomposizione: e' esattamente il contrario di un saluto.
In una lista passa `Modifier.fillParentMaxHeight()`; `bottomInset` (96 dp) lascia spazio al composer.

## Azioni sotto un messaggio

- `FluidSmallAction(icon, description, onClick, enabled)`: **48 dp** di bersaglio (erano 32, poi 44: il minimo di Android per un dito),
  icona da 18 dp leggibile; spenta, alpha 0,38 e il tocco non passa. Senza aptica propria.
- `FluidPillAction(icon, label, onClick, enabled)`: l'azione con la parola («Riprova», «Dettagli»): sotto una risposta fallita l'icona da sola non
  basta. La pillola e' bassa (32 dp), il bersaglio resta 48.
- `fluidCopyToClipboard(context, text, label, confirmation)`: da Android 13 la conferma la mostra il sistema; **sotto il 33** un tocco
  sembrava non fare niente, quindi mostra un `Toast` con `confirmation` **solo se lo passi**. `label` di serie e' «Assistente»
  (non tradotto: passalo).
- `fluidShareText(context, markdown, chooserTitle)`: condivide come testo semplice (`plainText` con elenchi e codice, senza marcatori `[[chip]]`).

## Il composer

**Cos'e'.** La barra in fondo, nella forma delle chat che si usano: il campo sopra; sotto la riga con `leading` (il «+»), `chips` (il chip del
modello) e il tasto a destra. Sopra la barra, `pills` (allegati, plugin, la strada per le impostazioni se manca una chiave).

**Firma essenziale.**

```kotlin
FluidComposer(
  value: String, onValueChange: (String) -> Unit,
  backdrop: GlassBackdropState,
  action: FluidComposerAction,          // di solito fluidComposerAction(...)
  onSend: () -> Unit,
  placeholder: String = FluidChatStrings().composerPlaceholder,
  strings: FluidChatStrings = FluidChatStrings(),
  onStop, onVoice, onStopListening, onMute,
  pills, leading: (RowScope.(controlBackdrop: GlassBackdropState) -> Unit)?, chips, voiceLine,
  glow: FluidListeningGlow? = null,
  maxLines = 6, requestMicPermission = true, onBoundsChange, resampleIntervalMillis = 0L,
  voiceActive: Boolean = action == FluidComposerAction.StopListening,
)
```

Tutti i parametri: [../api/ai-ui.md](../api/ai-ui.md).

**Uso** (da `FluidAiUiDemo`, la pagina di prova):

```kotlin
val composer = rememberFluidComposerState()
FluidComposer(
  value = composer.text, onValueChange = { composer.text = it },
  backdrop = backdrop,
  action = fluidComposerAction(hasInput = composer.text.isNotBlank(), busy = false, listening = false, speaking = false),
  onSend = { composer.sent() },
  chips = { FluidComposerChip(label = "Modello · Auto", onClick = {}) },
)
```

**Comportamento.**

- **Il campo e' sempre usabile.** Mentre l'assistente lavora si scrive e si manda lo stesso: la domanda va in coda e parte quando ha finito
  (`StopAndQueue` tiene lo stop **e** l'invio). `onSend` svuota il campo (`composer.sent()`) **solo se la domanda e' partita davvero**, e lo
  lascia se non e' potuta partire (assistente spento, senza chiavi).
- **Il tasto a destra** e' `fluidComposerAction(hasInput, busy, listening, speaking, micAvailable = true)`, pura. Ordine: ascolta > lavora con
  qualcosa di scritto > lavora > legge ad alta voce e campo vuoto > campo vuoto con microfono > invio. Cioe': `StopListening` (sempre, qualunque
  altra cosa), `StopAndQueue`, `Stop`, `Mute`, `Voice`, `Send`. Con testo scritto «Zitta» non prende il posto dell'invio.
- **Il vetro.** La capsula rifrange `backdrop` (fondale e lista insieme) e **esporta** il proprio materiale finito: i tasti tondi che ci stanno
  sopra piegano la capsula e non la pagina tre strati piu' giu'. Prima campionavano la pagina direttamente e ogni tasto era un buco nitido. `leading`
  riceve quel fondale (`controlBackdrop`) per i suoi tasti. Ruolo `GlassRole.Floating`, forma `ComposerShape` (raggio `ComposerCorner` 26 dp),
  film all'80% di quello dei `floatingTint` (era un velo bianco che copriva il vetro).
- **Slot che restano all'app**: allegati (i launcher e le miniature sono suoi), i menu del «+» e del modello (si aprono con `FluidGlassModalPortal`,
  ancorati a `onBoundsChange`: il rettangolo della capsula in coordinate di radice), la modifica di un messaggio, i plugin.
- **Il microfono.** Il tasto `Voice` chiama `onVoice` se il permesso c'e' (o se `requestMicPermission = false`), altrimenti lancia la richiesta e, se
  concessa, chiama `onVoice`. Se `micAvailable` e' falso (`fluidComposerAction`), il campo vuoto offre `Send`, non il microfono.
- **`voiceActive`** (3.0.4): la riga della voce (`voiceLine`) resta al posto del campo. Di serie solo mentre ascolta; durante la **trascrizione** il tasto
  e' lo stop dell'assistente e il campo tornava, mentre la riga ha la sua scritta «Trascrivo…». Passa `state.isVoiceActive()` (vero in `Listening` e
  `Transcribing`) per tenerla anche li'. Senza `voiceLine` il campo resta.
- `resampleIntervalMillis`: ogni quanto, al massimo, la capsula rifa' la sua cattura; zero e' «quando serve». Sopra un fondale animato lo alza chi anima il fondale.

**Trappole.**

- **`placeholder` di serie e' `FluidChatStrings().composerPlaceholder`**, cioe' il default **italiano**, anche se passi `strings = FluidChatStrings.english()`:
  passa `placeholder = strings.composerPlaceholder` (e `composerBusyPlaceholder` mentre lavora: nessun componente lo usa da solo).
- Con `micAvailable = false` e campo vuoto il tasto e' `Send`: `onSend` deve ignorare il testo vuoto.
- Il permesso del microfono nel composer si legge **una volta** (`remember`), non a ogni `ON_RESUME`: va bene perche' il lancio con permesso gia' concesso
  ritorna subito, ma non aspettarti una riga che si aggiorna da sola.
- `FluidComposerState.fill(value)` **aggiunge** a quello gia' scritto (separato da una riga vuota; uno spazio non e' testo), non lo cancella: un suggerimento
  toccato mentre lavora finisce nel campo senza perdere quello che si stava scrivendo. Si salva con la pagina (una rotazione non lo perde).
- `FluidComposerPill(removeDescription = "Togli")` ha il default italiano **non tradotto**: passalo.

### `FluidComposerState`, `fluidComposerAction`

`FluidComposerState(text)`: `text`, `fill(value)`, `sent()`, `Saver`. Sta **fuori** dal composer perche' anche la pagina ci scrive (un suggerimento, una domanda
tolta dalla coda che torna qui) e perche' un'anteprima possa costruire un composer con una riga sola. Lo «stato di modifica» («modifica e rinvia») e' dominio: l'app lo
tiene accanto.

### L'alone in ascolto e la riga della voce

- `rememberFluidListeningGlow(listening, transcribing, level: () -> Float, colours, blend)` costruisce `FluidListeningGlow`: l'orologio segue il microfono (letto **nel
  loop di frame**, non in composizione: lo `StateFlow` a 50 Hz non ricompone nessuno) e la presenza sfuma dentro (220 ms) e fuori (260 ms). Mentre trascrive
  l'alone **rallenta e si assesta** (ampiezza 0,30, un terzo del passo): la voce e' finita, si aspetta. Nel silenzio l'ampiezza resta a 0,25: fra due sillabe non
  si spegne.
- `Modifier.fluidListeningGlow(glow, shape)` (che `FluidComposer` applica da solo se passi `glow`) va su un contenitore **esterno** al pannello di vetro, che non
  clippa: dentro la capsula le macchie le copre il vetro, fuori sbordano di ~20 dp e diventano l'alone; l'anello (1,5 dp, colori che girano un giro ogni 8 s,
  alpha da 0,25 a 0,70 con la voce) e' disegnato **dopo** `drawContent`, sul filo del bordo. **Non** si scala ne' si sposta il vetro (scalare un layer di vetro
  scala anche l'immagine campionata): la capsula resta ferma, e' la luce a muoversi. Sotto la soglia di presenza non si disegna niente.
- Movimento ridotto: l'orologio non avanza e l'ampiezza va al bersaglio (stesso `rememberFluidHaloClock` del campo di luce).
- `FluidComposerVoiceLine(partial, transcribing, amplitude, onTap, strings)` e' la riga al posto del campo: un punto che pulsa con la voce e le parole riconosciute che
  **arrivano**, non che si sostituiscono. Il riconoscitore riemette l'intera frase due-cinque volte al secondo; qui va a `FluidRevealingText`, che tiene ferme le parole
  gia' viste e sfuma dentro solo le nuove (e riscrive in fretta la coda quando il riconoscitore cambia idea). Le parole dette **compaiono subito**, senza aspettare la
  parola dopo (`FluidTextArrival.Dictation`, M7b, scelta di Alessio del 29/11). Senza parole mostra «Ti ascolto…» (`strings.listening`), in
  trascrizione «Trascrivo…» (`strings.transcribing`) piu' tenue. E' alta quanto il campo a una riga (`VoiceLineHeight` 48 dp: la capsula non cambia misura passando
  dalla penna alla voce; a 44 dp il bordo saltava di 4 dp). Il transcript sta in una finestra alta una riga e mezza che segue la fine; un tocco sulla riga **annulla l'ascolto**
  (`onTap`). **Le parole stanno in `FluidAssistantStrings`, non in `FluidChatStrings`.**
- `AssistantState.isVoiceActive()`: `Listening` o `Transcribing`.

### I pezzi

`FluidComposerField` (campo sul vetro, `ImeAction.Send`), `FluidComposerChip(label, onClick)` (30 dp, con freccia), `FluidComposerPill(icon, label, onClick, accent, removable,
trailingLink)` (toccarla la toglie; `removable = false` e' un collegamento e al posto della X c'e' una freccia), `FluidGlassRoundButton(icon, description, backdrop, tint, onClick)`
(40 dp, lo stesso disco per «+», microfono, invio, stop). Dalla 4.0 (F3.2b) `tint` di serie e' `FluidAssistantInk.Default`,
«l'inchiostro del lato» (sul lato del tema `onSurface`, com'era); un colore dell'app resta il suo. Sulla capsula e' vetro
annidato (campiona il materiale che la capsula esporta e ne prende il lato); da solo sulla pagina gira chiaro/scuro con
lo sfondo (un contenitore con un pezzo solo). **La capsula del composer gira** (F3.2e): e' un pannello del piano
(`fluidGlassPanel`, ruolo `Floating`, la sua pellicola, `large = false`) in un contenitore con un pezzo solo, l'alone resta
fuori, attorno a lei: [ai-ui-overlay.md](ai-ui-overlay.md), «Il vetro e il lato».

### Il chip «Questa pagina» (F9.1)

`FluidComposerPagePill(title, included, onIncludedChange, onShowContents, modifier, strings = FluidPageContextStrings())` sta fra le **pillole** del composer
(`pills = { … }`) e dice se la pagina che l'utente ha davanti parte con la domanda ad Aria, l'assistente di PampAI (`AiAssistPage` di `engine-ai-bridge`, [ai-bridge.md](ai-bridge.md),
«L'assistenza»). **Acceso** e' la pillola dell'accento con l'icona del documento, «Questa pagina» e la X: un tocco sul nome chiama `onShowContents` (l'app mostra un foglio
con `AiAssistPage.preview()`, lo stesso testo che passa), un tocco sulla X chiama `onIncludedChange(false)`. **Spento** e' «+ Aggiungi questa pagina», e un tocco la rimette.
Alto come le altre pillole (30 dp in `FluidComposer`, 40 nel composer del campo) col bersaglio da 48 dp; la X ha il suo bersaglio largo 40. Non si anima.

- **TalkBack**: un nodo solo (`clearAndSetSemantics`), «Questa pagina: <titolo>», lo stato («Passa ad Aria con la domanda» / «Non passa»), il tocco (mostra o aggiunge)
  e le azioni «Mostra cosa passa» e «Togli la pagina» (spento: «Aggiungi la pagina»). Le parole in `FluidPageContextStrings` (`english()` per l'inglese).
- **Aria, non PampAI** (F9.11): nei testi per la persona l'assistente è Aria («Passa ad Aria», «Cosa vede Aria» nel foglio
  dell'app, «Chiedi ad Aria» nel campo e nel tasto), PampAI è l'app; le regole e gli esempi in [ai-bridge.md](ai-bridge.md),
  «Aria e PampAI». Le parole generiche dei componenti di questo modulo («Assistente» sopra le bolle, «Chiudi l'assistente»)
  restano generiche: il nome lo passa l'app.
- **Trappola**: il chip non decide niente. Il sì per la pagina lo chiede PampAI (`AiAssistClient.consentIntent()`); l'app manda `page` solo se il chip e' acceso.

### Il ragionamento di PampAI (R4)

`FluidAssistantReasoning(steps, working, modifier, workMillis = null, headerModifier, initiallyExpanded = false, strings = FluidAssistantReasoningStrings(), style)`
disegna il lavoro di PampAI nell'app che le ha chiesto qualcosa (`AiAssistProgress` di `engine-ai-bridge`, [ai-bridge.md](ai-bridge.md), «Le righe di stato e il ragionamento»):
`FluidAssistantReasoning(steps = p.steps, working = !p.finished, workMillis = p.workMillis)`. Sono le scelte di Alessio del 27/11/2026, sul modello di ChatGPT web.

- **Da chiuso** è un'intestazione alta 40 dp con una freccia, **subito dopo il testo** in tutti e due gli stati (R5 C3, come ChatGPT web: prima, mentre
  lavorava, stava sul bordo destro e a lavoro finito correva accanto a «Ci ho lavorato»). Mentre PampAI lavora mostra il passo in corso, **su una riga sola, troncata coi puntini**: l'icona
  dell'app (o il glifo, che pulsa mentre pensa) e la frase fissa, o l'inizio del riassunto del ragionamento (il suo titolo, se c'è). A lavoro finito dice
  «Ci ho lavorato 8 s» (`workMillis`; «22 min 10 s», «1 h 3 min»): è Aria che parla in prima persona (scelta di Alessio del 28/11; prima «Elaborato per»). Non scorre e non gira: la frase cambia solo quando cambia il passo, e arriva sfocata.
- **Al tocco si apre la sequenza** di `steps`, in ordine:
  - i riassunti come paragrafi in testo pieno, col titolo sopra come passo breve;
  - i passi brevi come righe in testo secondario (un ragionamento senza riassunto: la sua frase);
  - gli strumenti come righe con l'icona a sinistra («Leggo il meteo» con Fluid Weather, «Uso Fluid Weather»), troncate coi puntini; due azioni con la
    stessa frase (il meteo di due località di fila) sono due righe (R5 C3: prima diventavano una).

  Durante il lavoro la sequenza cresce; a lavoro finito si richiude da sola (come ChatGPT) e si riapre al tocco. Niente vetro per riga: testo e icone di `FluidIcons` o delle app.
- **Il movimento**: aprire e chiudere lo chiede il dito e resta nitido, in altezza con la molla della chrome (niente rimbalzo); i passi che arrivano a
  sequenza aperta li porta l'app ed entrano sfocati; l'altezza segue la sequenza senza salti, quindi la risposta sotto resta attaccata, scende e risale in una
  direzione sola e torna dov'era. «Riduci movimento»: si apre e si chiude fermo.
- **TalkBack**: l'intestazione è un tasto («Mostra il ragionamento» / «Nascondi il ragionamento», stato «Aperto» / «Chiuso») che legge la frase di PampAI
  o «Ci ho lavorato …», non il riassunto che cresce; la regione viva la mette chi chiama in `headerModifier`. Le parole in `FluidAssistantReasoningStrings`
  (`english()`: «Worked for 8s»).
- **L'icona dell'app**: letta dal `PackageManager` fuori dal filo principale e tenuta (24 in memoria, anche il «non c'è»); il modulo dichiara i `<queries>`
  delle app Pampa (PampAI, ClasseViva, Fluid Transit, Fluid Weather, Pampa Notes, Pampa Mail, MyCloud Gallery, Universal Converter, Fluidify). Senza l'app,
  o finché l'icona non c'è, il glifo dell'ambito (`icon`: `weather` → il sole, `calendar` → il calendario…; una chiave sconosciuta è il glifo generico).
  **L'icona segue il passo** (R5 C3, W3 Opus 1): quando Aria torna a pensare torna la scintilla che pulsa, e passando a un'altra app arriva l'icona di quella.
  Prima restava l'icona del primo strumento (il contenitore di `produceState` non si azzera quando cambiano le chiavi): «Frullo le idee…» con l'icona della
  scuola, la posta con quella del meteo.

`FluidAssistantStatusRow(step, modifier, style, color, iconTint, iconSize = 20.dp)` è la sola riga chiusa, per chi non vuole il blocco. Per le prove:
`FluidAssistantStatusShown` (cosa dice la riga), `FluidAssistantStatusAppIcon` (l'icona d'app disegnata), `FluidAssistantReasoningOpen` (la sequenza aperta);
TalkBack non le legge.

## Il composer dentro il campo

**Cos'è.** Il composer **nuovo** dell'assistente (F6B.7), costruito sul campo della barra di `engine-ui` invece che su una
capsula sua: `fluidAssistantField(…)` restituisce una `FluidSearchSpec` già piena (il preset `assistant` con le parti del
composer, `FluidComposerSlots`), da passare a `FluidScreen(search = …)`. Il campo sta in basso sopra la tastiera, **cresce di
riga in riga** col bordo basso fermo e sale con la tastiera; la lista della chat gli lascia il posto in fondo, con e senza
tastiera (F6B.13). Le meccaniche del campo (la crescita, il vassoio, il tasto a stati, niente doppio invio) sono in
[../componenti/barre.md](../componenti/barre.md), «Il campo che cresce».

È la scelta di Alessio del 21 novembre: «ne costruiamo uno nuovo sui nuovi componenti aggiornati, sempre reso un po'
speciale (tipo campo di testo con alone attorno può essere un'idea)»; e del 22: «l'alone deve essere animato».
**`FluidComposer` di prima resta com'è**: le app che lo usano (ClasseViva, PampAI) passano al nuovo a mano, quando lo decide
Alessio.

**Uso.**

```kotlin
val composer = rememberFluidComposerState()
val action = fluidComposerAction(composer.text.isNotBlank(), busy = state.isBusy,
  listening = state is AssistantState.Listening, speaking = speaking)
FluidScreen(
  title = "Assistente",
  search = fluidAssistantField(composer, action, onSend = { if (vm.send(composer.text)) composer.sent() },
    onStop = vm::cancel, onVoice = vm::startListening, onStopListening = vm::stopListening, onAdd = { menu = true },
    chips = { FluidComposerChip("Modello · Auto", onClick = {}) },
    pills = if (allegato != null) { {
      FluidComposerAttachment(allegato.nome, onRemove = togli, onOpen = { aperto = allegato },   // il riquadro apre, la X toglie
        style = FluidComposerAttachmentStyle.Photo) {
        rememberFluidFileThumbnail(allegato.file, px)?.let { FluidFileThumbnailImage(it) }   // engine-viewer, F6C.17
      }
    } } else null,
    voiceLine = { FluidComposerVoiceLine(partial, transcribing, amplitude = { level }, onTap = vm::stopListening) },
    voiceActive = state.isVoiceActive(), level = { micLevel }, failed = state is AssistantState.Failed),
) { /* la conversazione: FluidUserBubble, FluidAssistantBubble, … */ }
```

**Le parti.** Il «+» (`onAdd`, o un `leading` suo), il vassoio sopra il testo con `chips` e `pills` (una riga che scorre di
lato fino al bordo del vetro, `fluidComposerTrayScroll`, F8.34b: mentre scorre gli allegati spariscono dietro la curva del
campo, da ferma la fila sta a 16 dp alle due estremità, anche con una foto per ultima, F8.34c), la riga della voce al posto del testo (`voiceLine`, finché `voiceActive`), il tasto a destra e l'alone. `sending` dà
alla faccia «Invia» lo stato del tasto con esito (l'anello mentre lavora). `halo = false` toglie l'alone.

**Gli allegati con l'anteprima** (`FluidComposerAttachment`, F6B.16; Alessio, 23 novembre 2026: «voglio anche le anteprime
delle foto caricate»). Nel vassoio un allegato è un riquadro alto 64 dp (`FluidComposerAttachmentDefaults.Height`, a occhio:
a 40 dp, l'altezza della pillola, una foto ritagliata non si riconosce): con `FluidComposerAttachmentStyle.Photo` la foto
riempie il riquadro senza scritta (il nome lo legge TalkBack) e con la X in un cerchio scuro nell'angolo. **Una foto si vede
nelle sue proporzioni** (F8.34, 29/11/2026) se l'app le passa in `aspectRatio` (larghezza su altezza): alta 64 dp, larga fra
48 e 128 (`FluidComposerAttachmentDefaults.MinPhotoAspect` 0,75 e `MaxPhotoAspect` 2, a occhio), intera; oltre si ritaglia
a quei limiti. Sul Tab S9 la foto del razzo (3:2) ritagliata nel quadrato «sembrava schiacciata». L'app le sa prima della
miniatura (le misure del file, MediaStore): passarle subito evita che il riquadro nasca quadrato e si allarghi quando
arriva l'anteprima (e che l'ultimo allegato, appena portato in vista, esca di nuovo dal vassoio); la miniatura conviene
chiederla grande quanto il lato lungo. Senza `aspectRatio` la foto resta il quadrato ritagliato di prima. **Il raggio è
concentrico al campo** (F8.34): nel vassoio del campo un allegato sta a 16 dp dal bordo, sopra e di lato, e il riquadro ha
26 − 16 = 10 dp (`FluidComposerAttachmentDefaults.Radius`, prima i 12 dei controlli); l'anteprima di un file, a 6 dp dal
bordo del riquadro, 10 − 6 = 4 dp. Con
`File` la miniatura (un foglio da 44 × 56 dp) sta accanto al nome, su due righe, e la X nell'angolo come su una foto (R6-C1, sotto). L'anteprima la dà l'app
(`preview`): il composer non legge file; con `engine-viewer` è la miniatura vera di `FluidFileThumbnails` con la sua cache
(`rememberFluidFileThumbnail(file, px)` e `FluidFileThumbnailImage`), che per un PDF è la prima pagina. **Il tocco sul
riquadro apre l'allegato** (`onOpen`, di solito il foglio del visore: `FluidFileViewer(…, onDismissRequest)`); senza `onOpen`
non fa niente. **Togliere è solo della X**, che ha sempre il suo bersaglio da 48 dp nell'angolo (F8.27b, 28/11/2026: prima,
senza `onOpen`, il riquadro toglieva l'allegato come la pillola, e sul Tab S9 chi toccava la foto per aprirla la perdeva).
**Su una foto il bersaglio della X sta nell'angolo e sporge verso fuori** (F8.27c, 28/11/2026), come la X degli allegati in
Messaggi e in Mail: il cerchio della X resta dov'era (22 dp, a 5 dp dall'angolo in alto a destra), e il suo bersaglio è
**un cerchio da 48 dp col centro 8 dp dentro l'angolo**, sulla diagonale. Dentro la foto prende solo l'angolo attorno alla
X; il resto sta a destra e sopra il riquadro. Il centro della foto la apre sempre: il bersaglio ne resta a 9,9 dp (la X
disegnata arriva a 11,6; un quadrato da 48 avrebbe preso l'angolo verso il centro, a 5,7 dp). Prima il bersaglio era un
quadrato da 48 dp tutto dentro la miniatura da 64 e ne copriva il 56%, centro compreso: sul Tab S9, in «Messaggio» e
«Aria», toccare la foto nel mezzo la toglieva. **Una foto occupa 16 dp in più a destra** (80 × 64 dp, e il `modifier`
vale per tutti e 80): così il riquadro accanto comincia dopo il bersaglio e non lo taglia, e due X vicine non si
toccano. Alla fine di una fila che scorre fino al bordo (`fluidComposerTrayScroll`) quello spazio entra nel margine:
l'ultima foto si ferma a 16 dp dal vetro come la prima, non a 32 (F8.34c; la foto lo dice con
`FluidComposerTray.SeenRight`). In un vassoio senza posto cede prima quello spazio, poi la foto: un vassoio che può
riempirsi conviene che scorra di lato (`fluidComposerTrayScroll`), come quelli di «Aria» e, da F8.27c, di «Messaggio»
nella galleria. Sopra, il bersaglio esce dal riquadro di 16 dp senza occupare spazio nella riga, e
**il riquadro chiede al campo quei 16 dp di vetro sopra di sé** (`FluidComposerTray.RoomAbove`, vedi
[../componenti/barre.md](../componenti/barre.md)): scelta di Alessio (28/11, B), con gli allegati il vassoio ha 16 dp di
vetro sopra invece di 6 e il campo è 10 dp più alto, così il cerchio della X sta tutto nel vetro e si tocca anche sopra
la foto (oltre il bordo del vetro il campo non lascia passare il tocco). Lo chiede anche un file, perché con gli allegati
il vassoio abbia sempre la stessa altezza. Il vassoio non deve ritagliare in alto (`horizontalScroll` lascia sporgere
30 dp, e va bene). Da destra a sinistra tutto si specchia. **Un documento ha la stessa X di una foto** (R6-C1, scelta di
Alessio del 30/11/2026, come Messaggi di iOS): il cerchio scuro da 22 dp con la X bianca nell'angolo in alto a destra del
riquadro, lo stesso bersaglio da 48 dp che sporge di 16 dp a destra e sopra, e quindi anche lui 16 dp in più a destra; il
nome si ferma prima del cerchio (prima una X nuda in fondo alla riga, col bersaglio dentro il riquadro). Prove:
`F8p27cPhotoRemoveTargetUiTest` (sample, col dito vero, anche nelle scene «Messaggio» e «Aria») e
`R6c1DocumentRemoveTargetUiTest` (il documento: il bersaglio, il nome, la foto accanto, da destra a sinistra, i pixel).
Per TalkBack il riquadro dice il nome (e apre, con `onOpen`); la X è un tasto suo, «Togli …». Il vassoio cresce sopra il testo quanto il riquadro, più il vetro che il riquadro chiede sopra di sé. **L'allegato che compare si porta in
vista** (`BringIntoViewRequester`): nel vassoio dell'assistente, che scorre di lato sotto il chip del modello, l'ultimo
aggiunto si vede intero con la sua X anche a 360 dp (prima, sul telefono, il PDF usciva a destra finché non si scorreva a
mano); un vassoio che non scorre non si muove. `FluidComposerPill` resta per ciò che non è un file (il plugin, la
modalità, la strada per le impostazioni).

**Il tasto a destra** viene da `fluidComposerAction`, come nel composer di prima, ma è **un tasto solo** sulla stessa sagoma
(`fluidAssistantFieldTrailing`, pura):

| `FluidComposerAction` | il tasto |
|---|---|
| `Voice`, e `Send` con del testo | il microfono a campo vuoto, «Invia» con del testo (`FluidSearchTrailing.voice`) |
| `Send` a campo vuoto (niente microfono) | «Invia», che a campo vuoto è la X |
| `Stop`, `StopAndQueue` | lo stop; con del testo la tastiera manda in coda (il composer di prima aveva due tasti) |
| `StopListening` | lo stop dell'ascolto |
| `Mute` | «Zitta», con l'altoparlante barrato |

**L'alone** (`FluidAssistantFieldHalo`, da `rememberFluidAssistantFieldHalo`): **una luce continua** (dalla F6B.16) che
abbraccia il bordo del vetro e sfuma verso l'esterno, disegnata **dietro** di lui (dentro la copre il vetro). Niente macchie,
anello né scia: Alessio, 23 novembre 2026, «un alone non è composto da sfere, ma è qualcosa più dinamico», con l'alone di
Gemini come riferimento. I tre colori del tema (o quelli dell'errore, con `failed`) scorrono piano lungo il perimetro (un
giro in 14 s a campo aperto) e un'onda larga di luce, due creste, gira in 9 s: il colore cambia solo lungo il bordo e la
luce solo allontanandosi da lui, quindi niente punti né macchie tonde. A riposo è ferma al 70% e **non chiede fotogrammi**.
A campo attivo (aperto, o l'assistente che ascolta, lavora o legge) **si muove**, la voce la accende e la allarga (fino al
30% in più), tutto respira del 12% in 4,5 s, e il moto entra in 400 ms ed esce in 600 rallentando fino a fermarsi. Col
movimento ridotto è **una luce ferma**. È **un disegno solo** per fotogramma: un rettangolo attorno al vetro con uno shader
AGSL (Android 13+); sotto, un filo col gradiente a ventaglio sul bordo. Sta nella barra, sopra la pagina: **non entra nella
cattura del vetro** e non la fa rifare. I numeri della luce sono in `FluidAssistantFieldGlowProfile`
(`FluidAssistantFieldGlow.kt`): l'intensità è una, la vivida della tavola di F6B.16 (la luce cala a un terzo in 13 dp, filo
da 2,2 dp), scelta da Alessio il 23 novembre 2026; la discreta non è rimasta nel codice. Presenza, ampiezze, passi, respiro e
dissolvenze restano in `FluidAssistantFieldHaloProfile`, dove `Spec`, `Ring…` e `Comet…` restano per compatibilità e non si
disegnano più.

**Trappole.**

- `addDescription = "Aggiungi"` è in italiano e non sta in `FluidChatStrings`: un'app tradotta lo passa.
- Il campo dice all'alone se è aperto (`FluidComposerHalo.fieldActiveChanged`): un alone su misura deve ascoltarlo, o resta
  fermo anche a campo aperto.
- Le pillole e i chip del vassoio (`FluidComposerPill`, `FluidComposerChip`) sono alti 30 dp, e il «+» e il tasto a destra
  40 dp: sotto i 48 dp degli altri tasti (lo dice il test delle scene di F6B.13; da decidere con Alessio).

**In galleria**: «Elementi dinamici», `--es dynamic.scene assistente` (PampAI, con la pillola di attività mentre risponde) e
`messaggio` (il campo «Messaggio» con le parti, senza alone). La scena è `sample/…/dynamic/ComposerScenes.kt`.

**I test.** `FluidComposerInFieldTest` (engine-ai-ui: il tasto per ogni azione, l'umore dell'alone, il respiro e il giro di
luce senza salti, fermo a riposo e col movimento ridotto), `FluidComposerInFieldTest` e `ComposerTracesTest` (engine-ui: la
crescita, il vassoio, il tasto a stati, le tracce del banco `composer-righe`, `composer-allegati`, `composer-tasto-stati`,
`composer-alone`), `FluidAssistantFieldHaloTest` (galleria: l'alone fermo a riposo, animato a campo aperto senza catture), e
le scene in `FluidDynamicFieldsUiTest`.

## Il Markdown dell'assistente

`FluidAssistantMarkdownOptions = FluidMarkdownOptions(hideChipMarkers = true)`: i marcatori `[[chip]]` che il modello scrive per i chip sotto la risposta spariscono dal testo (a fine
risposta diventano chip, e mostrarli mentre arrivano non dice niente). `FluidMarkdown` di `engine-ui` di serie **non** li tocca (un testo qualunque puo' usare le parentesi doppie per se').
Bolle, card, dock, voce e condivisione lo passano da soli; chi disegna una risposta per conto suo (una cronologia, un'anteprima) lo passa come `options`.

## Cosa e' verificato dai test

`FluidChatLogicTest` (23 test, JVM): la regola del fondo per ogni caso (domanda nuova riporta giu' anche da risaliti, il dito decide mentre scorre, chi rilegge non e' trascinato giu',
riaggancio tornando in fondo, molla per item lontani e inseguimento per crescite piccole, dito lasciato vicino al fondo resta fermo), la card che segue la risposta, le chiavi della lista (una per
conversazione, la chat che nasce su disco **eredita**, una chat nuova senza domanda in corso non ruba la chiave), il tasto del composer per ogni combinazione (incl. «ascoltando e' sempre lo stop
dell'ascolto» su tutte le 8 combinazioni e «senza microfono il campo vuoto non offre la voce»), `fill`/`sent`, la tabella degli esiti. `FluidEnglishStringsTest`: la riga della voce resta anche mentre
trascrive (`fluidComposerShowsVoiceLine`). `FluidPageContextStringsTest`: le parole del chip «Questa pagina» tradotte tutte; il chip per TalkBack e il bersaglio da 48 dp sono in `F9p1AssistUiTest` (sample, Robolectric). `R4StatoRigheTest` (sample, Robolectric): la riga chiusa su una riga sola, troncata e ferma; l'icona dell'app e il glifo; il ragionamento che si apre al tocco con la sequenza in ordine e si richiude, «Ci ho lavorato 9 s» sullo schermo e per TalkBack; la sequenza che cresce durante il lavoro; la risposta sotto che resta attaccata al blocco, scende e risale in una direzione sola e torna dov'era; «Riduci movimento»; le catture prima e dopo, chiuso e aperto, in chiaro e in scuro, in `sample/build/r4-pampai-stato/`. **Non verificati** (si guardano in mano): il vetro del composer, l'alone, il movimento delle bolle, il fondo su una lista vera.

## Dove guardare

| file (`.../aiui/chat/`) | cosa c'e' |
|---|---|
| `FluidFollowBottom.kt` | `FluidFollowRule`, `FluidChatScroll`, `FluidChatScrollKeys`, `FluidFollowBottom`, `FluidFollowAnswer`, `distanceToEnd`, `jumpToEnd` |
| `FluidChatBubbles.kt` | bolle, esiti (`FluidBubbleOutcome`, `fluidOutcomeLines`), `FluidLiveBubble`, `FluidEmptyGreeting`, `FluidMessageStyle` |
| `FluidChatActions.kt` | `FluidSmallAction`, `FluidPillAction`, copia e condividi |
| `FluidComposer.kt` | composer, stato, tasto, alone, riga della voce, chip e pillole |
| `FluidAssistantStatusRow.kt` | il lavoro di PampAI nelle app (R4): `FluidAssistantReasoning`, `FluidAssistantReasoningStrings`, `FluidAssistantStatusRow`, le chiavi delle prove |
| `FluidComposerInField.kt` | il composer nuovo dentro il campo: `fluidAssistantField`, il tasto a destra, l'alone e il suo profilo (F6B.7) |
| `../markdown/FluidAssistantMarkdown.kt` | `FluidAssistantMarkdownOptions` |

## Il consiglio sui modelli: `FluidModelTipCard` (4.0, F9.12)

Una volta sola, sotto una risposta finita, mai mentre Aria scrive (scelta di Alessio del 29/11, domanda 4): «Un consiglio» con la forma della scheda
«Vuoi che lo ricordi?» della memoria, «Scegli» e «No, grazie». `FluidModelTip.shouldShow(choice, answers)` dice quando: la persona non ha mai scelto
(`AiModelStyleChoice.chosen`), il consiglio non e' gia' comparso (`tipShown`), e almeno `FluidModelTip.MIN_ANSWERS` (5) risposte. `rotating` sceglie la
frase: i gratuiti che cambiano a ogni domanda (`openrouter/free`, `FluidModelTip.rotating`) o i modelli scelti da Aria. L'app segna `tipShown` quando la
mostra (`AiSettingsStore.setModelStyle`), e «Scegli» apre la scelta guidata (`FluidAiStyleGuide(…, inSheet = true)`, R6-C2) in un foglio dal basso.

Il chip del modello nel composer usa il nome umano: `FluidModelWords.name(provider, model, catalogue)` («Gratuiti a rotazione», «Qwen 3.8 27B»), mai
`servizio / codice`.

## Il file ad Aria: `FluidAssistFileDisclosure`, `FluidAssistPagesPill`, `FluidAssistToolsNotice`, `FluidAssistFileModelSwitch` (4.0, F9.13)

I pezzi di interfaccia del file aperto che va ad Aria (il contratto in [ai-bridge.md](ai-bridge.md), «Il file aperto e una
chat»). Non dipendono da `engine-ai-bridge`: prendono numeri e parole semplici, che l'app prende dalle capacita' annunciate
da PampAI (`AiAssistFilePlan`, `AiAssistFileCapabilities`), mai scritti a mano. Ognuno e' **un nodo per TalkBack** con le
sue azioni. Le parole: `FluidAssistFileStrings` (italiano di serie, `english()`).

| pezzo | dove | cosa |
|---|---|---|
| `FluidAssistFileDisclosure(facts)` | il campo del visore | «Cosa vede Aria»: il file e il peso («peso non noto»), la forma e le pagine (o i caratteri del testo), il costo a parole, che va al fornitore, quanto resta in PampAI (`keepDays` dall'ultima domanda), che in PampAI gli strumenti partono spenti, che Aria non vede altro. `FluidAssistFileFacts` e' il fatto; `fluidAssistFileLines` le righe (le stesse di TalkBack) |
| `FluidAssistPagesPill(pages, pageCount, onChange)` | il campo, per un PDF lungo | «Pagine 1–40 · cambia»; il tocco apre il foglio delle pagine dell'app |
| `FluidAssistToolsNotice(appName, toolsOn, onToolsChange)` | in cima a una chat nata da un file, in PampAI | spenti di serie con **Accendi gli strumenti**; accesi, la frase delle conferme e **Spegni** (§ 10.2) |
| `FluidAssistFileModelSwitch(reason, ...)` | la card quando il modello cambia | **con il nome** (`modelName`, in PampAI): «<modello> non legge questo PDF così com'è» con **Torna a <modello di prima>** e «Per mandarlo come testo, chiedi da <app>»; **senza** (dal visore, le app non ricevono nomi): la frase di Aria con **Mandalo come testo** o **Scegli le pagine** e **Apri PampAI**. `FluidAssistSwitchReason`: `NeedsText`, `NoReader`, `Pages` |

Provati in `F9p13AssistFileUiTest` (Robolectric, telefono, chiaro e scuro: un nodo per pezzo, le azioni, i numeri passati,
il nome del modello solo in PampAI) e in `FluidEnglishStringsTest`. Le catture con la galleria: `F9p13AssistFilesUiTest`.
