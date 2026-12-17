<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-ui-chiedi-ad-aria.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-ai-ui: «Chiedi ad Aria», la superficie

Il modo di chiamare Aria da **qualunque pagina e visore**: una goccia nel posto che la pagina sceglie, il campo in fondo,
e quello che Aria ha da dire nello stesso vetro del campo. Un componente solo, che vive in una `Box` sopra la pagina e non
conosce né il ponte né l'orchestratore: riceve un turno o la lista dei turni (`FluidAskAriaTurn`) e risponde con callback.
Dalla 4.0 (F9.16; F9.16b dopo la review dedicata del 30 novembre 2026; F9.16d dopo la prova col dito di Alessio sul Tab
S9). Il progetto, con le scelte di Alessio del 29 novembre 2026, è in
`artifacts/liquid-glass/sessioni/aria-identita/superficie.md`.

La Perla (`FluidAriaMark`, il logo vivo di Aria, F9.15) ha la sua scheda: [ai-ui-perla.md](ai-ui-perla.md). Il punto d'ingresso del modulo è
[ai-ui.md](ai-ui.md); il catalogo delle firme [../api/ai-ui.md](../api/ai-ui.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| chiamare Aria da una pagina o da un visore | `FluidAskAria` nella `Box` sopra la pagina + `rememberFluidAskAriaState()` |
| chiamarla **dentro un visore** (F9.17) | `FluidAskAria` nello slot `overlay` di `FluidFileViewer`, la goccia in un `item` della sua barra (sotto, «Nel visore») |
| dire che qui Aria **non si può chiamare**, e perché (PampAI manca, la cartella sicura, «Non sei a casa») | `FluidAskAriaUnavailable(riga, azione)` al posto della goccia (sotto, «La goccia spenta») |
| dire dove sta la goccia quando è chiusa | `FluidAskAriaHome(state)` dove voglio: in un angolo, sopra il contenuto. **Nella barra** di una schermata o di un visore, un `item` con `FluidAskAriaHomeMark` dentro (sotto, «Uso» e «Nel visore») |
| la goccia dentro un tasto mio | `FluidAskAriaHomeMark(state)` nel mio tasto, che chiama `state.onHome()` |
| rimpicciolire Aria quando si tocca la pagina | `Modifier.fluidAskAriaPage(state)` sul contenuto, o `state.onPageInteraction()`. **Non allo scorrere** (F9.16d): la chat resta aperta in basso |
| una chat nuova | niente: il tocco sul logo di Aria la comincia da sé; l'app dimentica la domanda in `onNewChat` (di serie `onClose`) |
| mandare la domanda | `onSend = { request -> … }`: `request.text`, e **`request.id` va nella `FluidAskAriaTurn`** che ne nasce |
| dire che la domanda non parte (manca il sì, non c'è PampAI) | `state.release(request.id)`: il campo si sblocca e il testo torna dentro |
| riempire la domanda da `AiAssistProgress` | `FluidAskAriaTurn(id, …)` con `fluidAskAriaState(finished, failed, hasText, thinking)` (sotto, «Dal ponte») |
| non perdere la risposta a una rotazione | la risposta fuori dalla pagina (un ViewModel) e `recovering = true` mentre la si ricollega (sotto, «La ricreazione») |
| far scegliere se la pagina parte con la domanda | un `AiAssistPage` solo per anteprima, conto e invio (sotto, «Cosa vede Aria») |
| le capsule del file nel campo («Pagine 1–40 · cambia», «Cosa vede Aria») | lo slot `tray` |
| una proposta sotto la risposta (il cambio di modello) | lo slot `details` |
| lasciare alla pagina il posto in fondo | `state.occupiedHeightPx` |
| ospitare Aria **dentro una tastiera** (la bozza la scrivono i miei tasti) | `input = FluidAskAriaInput.External(selection)` e `state.submit()` sul mio Invio (sotto, «Dentro una tastiera», F8.68) |
| tenere lo stato **fuori dalla composizione** (un servizio, che non salva niente) | `FluidAskAriaState()` tenuto da me, dato alla superficie a ogni composizione |
| margini di sistema diversi da quelli della finestra (la barra di sistema sotto i miei tasti) | `windowInsets = WindowInsets(0)`, o i miei |
| un tetto all'altezza della superficie | `maxHeight` |
| l'alone accanto alla Perla coi colori di Aria | `FluidHaloColours.aurora()` ([ai-ui-overlay.md](ai-ui-overlay.md)) |
| una conversazione a pagina intera | non qui: [ai-ui-chat.md](ai-ui-chat.md) |
| l'assistente dall'alto o il pannello ancorato di prima | [ai-ui-overlay.md](ai-ui-overlay.md): restano finché le app non passano a questa superficie |

## Le firme

```kotlin
enum class FluidAskAriaStage { Closed, Field, Working, Brief, Open }

@Composable fun rememberFluidAskAriaState(): FluidAskAriaState      // stadio, bozza e invio in attesa, salvati con la pagina
FluidAskAriaState(draft: String = "")                               // F8.68: lo stato tenuto da chi ospita (un servizio)
state.submit(): FluidAskAriaRequest?                                // F8.68: l'Invio di chi scrive la bozza da sé; null se non parte

// F8.68: chi scrive la bozza. Di serie il campo; col campo esterno chi ospita (una tastiera), e il cursore lo disegna la superficie.
sealed interface FluidAskAriaInput {
  object Field : FluidAskAriaInput
  class External(val selection: TextRange? = null, val active: Boolean = true, val onPlaceCursor: ((Int) -> Unit)? = null) : FluidAskAriaInput
}

@Composable
fun BoxScope.FluidAskAria(
  state: FluidAskAriaState,
  turn: FluidAskAriaTurn?,                    // la domanda in corso o l'ultima risposta; null: nessuna
  backdrop: GlassBackdropState,               // quello che `FluidScreen` dà al suo `overlay`
  onSend: (FluidAskAriaRequest) -> Unit,      // un invio, col suo identificatore
  modifier: Modifier = Modifier,
  recovering: Boolean = false,                // l'app sta ricollegando la domanda: null non vuol dire «nessuna»
  onStop: () -> Unit = {},
  onRetry: (() -> Unit)? = null,
  onClose: () -> Unit = {},                   // la X: l'app dimentica la domanda
  suggestions: List<String> = emptyList(),
  onAdd: (() -> Unit)? = null,                // il «+»
  onVoice: (() -> Unit)? = null,              // il microfono, a campo vuoto
  onStopListening: () -> Unit = {},
  level: () -> Float = FluidAriaMarkDefaults.Silent,
  tray: (@Composable RowScope.() -> Unit)? = null,
  details: (@Composable ColumnScope.() -> Unit)? = null,
  onCopy: (() -> Unit)? = null,
  onContinue: (() -> Unit)? = null,           // la capsula «PampAI ↗» sotto la risposta
  strings: FluidAskAriaStrings = FluidAskAriaStrings(),
  maxWidth: Dp = FluidAskAriaDefaults.MaxWidth,
  onNewChat: () -> Unit = onClose,            // F9.16d: il logo toccato, una chat nuova; l'app dimentica la domanda
  input: FluidAskAriaInput = FluidAskAriaInput.Field,            // F8.68: chi scrive la bozza
  windowInsets: WindowInsets = FluidAskAriaDefaults.windowInsets, // F8.68: barra di stato, barra di sistema e tastiera
  maxHeight: Dp = Dp.Unspecified,             // F8.68: il tetto della superficie intera, 8 dp sopra e sotto compresi
)

@Composable
fun FluidAskAriaHome(state: FluidAskAriaState, modifier: Modifier = Modifier, backdrop: GlassBackdropState = currentGlassBackdrop(),
  size: Dp = 44.dp, markSize: Dp = 24.dp, onLongPress: (() -> Unit)? = null, …,
  unavailable: FluidAskAriaUnavailable? = null)                    // F9.17: spenta, con la riga e l'azione

@Composable
fun FluidAskAriaHomeMark(state: FluidAskAriaState, size: Dp = 24.dp, level: () -> Float = …, announce: Boolean = true,
  unavailable: FluidAskAriaUnavailable? = null)                    // la Perla da sola, in un tasto dell'app

// F9.17: Aria qui non si può chiamare. Una riga e, se c'è qualcosa da fare, un'azione; le parole le dà l'app.
class FluidAskAriaUnavailable(val note: String, val actionLabel: String? = null, val onAction: (() -> Unit)? = null)

data class FluidAskAriaRequest(val id: String, val text: String)   // l'identificatore lo dà la superficie

data class FluidAskAriaTurn(
  val id: String,                             // quello dell'invio, o uno dell'app per una domanda che fa partire lei
  val question: String, val state: FluidAriaState, val status: String? = null, val answer: String = "",
  val steps: List<AiStatusStep> = emptyList(), val workMillis: Long? = null,
  val notes: List<FluidAskAriaNote> = emptyList(), val error: String? = null, val retryable: Boolean = false,
  val queued: Boolean = false,
)

enum class FluidAskAriaNoteKind { Done, Info, Uncertain, Failed }
data class FluidAskAriaNote(val text: String, val kind: FluidAskAriaNoteKind)   // l'esito si dice sempre
```

## Uso

```kotlin
// La risposta sta fuori dalla pagina (qui un ViewModel): una rotazione non la perde.
val aria = rememberFluidAskAriaState()
val turn by model.turn.collectAsStateWithLifecycle()
val list = rememberLazyListState()
// Scorrere la pagina NON rimpicciolisce Aria (F9.16d): niente `onPageInteraction()` allo scorrere. Il tocco sì, sotto.

FluidScreen(
  title = "Matematica", onBack = onBack, listState = list,
  toolbar = {                                                  // il posto della goccia: lo sceglie la pagina
    item("aria", "Chiedi ad Aria", onClick = { aria.onHome() }) { FluidAskAriaHomeMark(aria, announce = false) }
  },
  extraBottomPadding = if (aria.isOpen) with(LocalDensity.current) { aria.occupiedHeightPx.toDp() } else 0.dp,
  overlay = { glass ->
    FluidAskAria(
      state = aria, turn = turn, backdrop = glass,
      onSend = { request -> model.ask(request) },             // la domanda che ne nasce porta `request.id`
      recovering = model.recovering,                           // vero mentre il ViewModel rilegge la risposta
      onStop = { model.stop() },
      onClose = { model.forget() },
      suggestions = listOf("Perché questo voto abbassa la media?", "Riassumi la pagina"),
      onAdd = { showWhatAriaSees = true },
    )
  },
) {
  item { Column(Modifier.fluidAskAriaPage(aria)) { /* il contenuto: toccarlo rimpicciolisce Aria */ } }
}
```

### Più turni nel vetro (R38, E-124)

```kotlin
// Ogni consegna porta la chiave conservata quando è partita la raccolta.
val chiave = aria.conversationKey
val consegna by remember(sessione, chiave) { sessione.consegne(chiave) }.collectAsState()
FluidAskAria(
  state = aria, turns = consegna.turni, backdrop = vetro,
  conversationKey = consegna.chiave,
  recovering = consegna.recuperoInCorso,
  onSend = { richiesta -> sessione.aggiungi(richiesta, chiave) },
  onNewChat = { sessione.azzera() },
)
```

**Consegne asincrone.** `FluidAskAriaState.conversationKey` identifica l'apertura corrente del vetro.
Cambia a «Nuova chat» e quando lo stato viene ricreato. L'app cattura il valore all'avvio della raccolta
e conserva insieme chiave e lista. Passare alla callback tardiva la chiave letta al suo arrivo le darebbe
accesso alla conversazione nuova. Una consegna con una chiave diversa viene ignorata per intero, anche
se contiene identificatori mai visti. Il valore di serie di `conversationKey` serve quando l'app garantisce
già che la lista appartenga all'apertura corrente.

Nell'esempio `consegne` restituisce uno `StateFlow` con la chiave di origine in ogni valore. Se parti
da un `Flow` senza valore iniziale, usa una consegna vuota con la stessa chiave e recupero in corso.
Ordina le versioni di ciascun turno nella sorgente. La chiave distingue le aperture, non le revisioni
di una risposta nella stessa apertura.

Dai alla superficie una lista aggiornata in ordine di invio, con un identificatore stabile e distinto per
domanda. L'ultima guida la Perla, Ferma, Riprova, Copia e le azioni dell'app. Il pannello aperto contiene
anche le domande, le risposte e gli esiti precedenti. Il tasto «Risposta precedente» riporta alla domanda
immediatamente prima. Se arriva altro testo mentre rileggi, la superficie conserva il punto di lettura.
Lo scarto e la scelta di seguire il fondo appartengono al turno logico. A parità di ID il punto
si ripristina anche se la ricreazione ha cambiato la chiave della sorgente. Un altro ID non
eredita lo scarto salvato. Con più turni chi segue il fondo raggiunge il testo dell'ultimo anche
quando arriva già concluso o quando l'altezza continua a cambiare dopo la conclusione.

Se durante il recupero arriva prima la sola risposta breve, lo scarto scelto dal lettore
può superare l'altezza disponibile. La superficie lo conserva per quel turno anche a un
secondo salvataggio e lo applica una volta quando la storia torna abbastanza lunga.
Con l'elenco completo e la misura finale lo limita alla storia rimasta. Un gesto di
scorrimento, «Risposta precedente», un altro turno o «Nuova chat» annullano l'attesa.

L'app governa la coda. Quando accetta una seconda domanda mentre la prima è ancora al lavoro, aggiunge
`FluidAskAriaTurn(richiesta.id, richiesta.text, FluidAriaState.UsingTools, queued = true)`. La Perla mostra
tre gocce in fila e la frase è «In coda». Aggiorna il primo turno al suo posto quando arriva la risposta,
anche a superficie rimpicciolita. Quando parte il secondo, aggiorna il suo stato e passa `queued = false`.
Anche se la prima risposta arriva tutta insieme mentre parte la seconda, chi seguiva il fondo vede
l'ultima domanda. Chi aveva richiamato la risposta precedente resta al proprio posto. Se «Ferma» ritira l'ultima domanda, passa la lista senza di lei. Torna in primo piano
l'ultimo turno rimasto, con la sua risposta aggiornata.

Ogni elenco completo è autorevole. L'assenza di un ID già presente lo ritira, anche se un altro turno lo
sostituisce nello stesso aggiornamento o se c'è un invio da confermare. Se l'app ritira B mentre C attende
e poi rifiuta C con `release`, una consegna tardiva di B non lo ripristina. La superficie ignora una lista tardiva che termina con un ID
ritirato e filtra gli ID ritirati in mezzo alla storia. Tiene solo gli identificatori ritirati in questa
apertura e gli identificatori dell'apertura precedente, senza conservare le vecchie risposte. Usa ID
distinti anche fra due aperture consecutive. Il tocco su «Nuova chat» cambia apertura anche se quella
che si chiude è vuota. La chiave della raccolta protegge dalle consegne più vecchie e da quelle che
attraversano una ricreazione.

Alla nuova chat svuota la lista. Alla ricreazione ricollega la sorgente corrente con la nuova chiave.
Durante il recupero passa `recovering = true`. Una pagina con l'ID atteso conferma l'invio senza
ritirare i mancanti. Per esempio, con A ancora in corso puoi confermare B con il solo B in coda e
poi consegnare insieme A concluso e B. Le pagine possono arrivare in tempi diversi. Ogni pagina
rispetta l'ordine di invio, aggiorna i turni noti per ID e può sovrapporsi alle altre. In una pagina
con turni più recenti includi il turno attivo o l'invio da confermare, così la superficie riconosce
il successore. Una pagina senza questi riferimenti integra la storia e mantiene attiva l'ultima
domanda conosciuta.

L'ordine fra pagine è provvisorio finché la sorgente non lo chiarisce. Per esempio, con
`[A, C, D]` e poi `[A, B]` si sa che B segue A. Appena arriva `[B, C, D]`, il comando
«Risposta precedente» di D porta a C. La superficie conserva le precedenze indicate dalle
pagine anche per i turni momentaneamente assenti. Ripetere una pagina non duplica i turni
o le precedenze. Le pagine devono rispettare lo stesso ordine di invio.

Alla fine passa l'elenco completo in ordine con `recovering = false`. Quell'elenco e
«Nuova chat» terminano il recupero e liberano le precedenze provvisorie. Il salvataggio
della superficie contiene stadio, bozza e invio in attesa. La storia valida resta dell'app.

La firma con `turn` continua a mostrare una domanda alla volta. Un vuoto mentre aspetta la conferma
lascia disponibile la risposta precedente. La conferma la sostituisce. Le prove sono
`R38E124AskAriaTurnsTest`, `R38E124RecoveryTest`, `R38E124TransitionTest`, `R38E124ReadingTest`,
`R38E124PageOrderTest`, `R38E124CommandLifetimeTest`, `R38E124ContinuePixelsTest` e `R38E124SignaturesTest`.

### Un invio alla volta

Ogni invio (dal tasto, dalla tastiera, da un suggerimento) è un `FluidAskAriaRequest` con un identificatore che dà la
superficie. Da quel momento, e **prima** che l'app sia chiamata, i suggerimenti non ci sono più, il tasto è «Ferma» e
Aria «pensa»: un secondo tocco non parte, anche se l'app ci mette un secondo a rispondere (il ponte aspetta la
connessione). Il campo si sblocca in uno di tre modi:

- **l'app accetta**: passa una `FluidAskAriaTurn` con `id = request.id`;
- **l'app rifiuta** (manca il sì, non c'è PampAI): chiama `state.release(request.id)`, e il testo torna nel campo;
- **l'utente tocca «Ferma»**: la superficie chiude l'invio e chiama `onStop`. «Ferma» compare dove c'era «Invia»: per
  0,4 secondi dopo un invio un tocco lì non conta (il secondo tocco di un doppio tocco, quando una tastiera fisica
  non fa spostare il campo).

Se l'invio in attesa viene rifiutato o fermato, la superficie aperta riprende subito il turno
superstite aggiornato. Se ci sono risposte precedenti puoi rileggerle anche mentre l'ultima
domanda è in coda o Aria pensa. Non occorre pubblicare di nuovo il turno. Con una bozza nel
campo compare «Invia». Se il campo è vuoto e Aria lavora compare «Ferma». Con
`release(id, restoreDraft = false)` la domanda rifiutata non torna nel campo. Una bozza nuova
resta intatta e la superficie chiusa volontariamente resta chiusa.

Puoi reinviare la bozza dal pannello recuperato. Ogni invio produce una sola chiamata a
`onSend` con un nuovo ID. Un comando o una pressione iniziati sulla risposta precedente
non agiscono sul nuovo turno, anche se il tasto è ancora nello stesso punto. La risposta
che sfuma conserva il testo. Lo slot facoltativo `details` viene smontato all'inizio
dell'uscita perché il suo contenuto può già leggere la domanda successiva. La proposta
torna utilizzabile nel pannello attivo. I comandi della superficie valgono per la singola
composizione, l'apertura e l'ID del turno. Smontare il pannello revoca anche le azioni
semantiche già estratte e lascia disponibile lo stato condiviso. «Riprova» nella pillola
verifica che il turno sia ancora in errore e ammetta un nuovo tentativo.

Quando il pannello si contrae dopo l'invio, un contatto sulla parte ancora coperta
dal vetro, compreso il raccordo fra la goccia e il campo, resta sul vetro anche se
il dito si alza dopo la scomparsa. Se il ritaglio di emergenza lascia un varco
tra i due, la pagina riceve il primo nuovo tocco nel varco. I comandi attivi
restano utilizzabili.
Aria applica [`fluidGlassTouchShield`](../componenti/piano-flottante.md) al piano
del campo, anche con «Riduci movimento». L'app può mantenere `fluidAskAriaPage`
sul contenuto sottostante.

**Azioni dell'app in `details`.** Lo smontaggio interrompe il contatto sui nodi dello slot.
Se l'app conserva una funzione dello slot fuori dall'albero, soltanto l'app può impedire
che quella funzione agisca più tardi. Lega il comando alla durata della proposta e verifica
la chiave e l'ID alla consegna. Nell'esempio `sessione.attuale` consulta il modello corrente
e `sessione.apri` riceve l'ID della proposta che l'utente ha visto.

```kotlin
details = {
  key(chiave, id) {
    val presente = remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
      presente.value = true
      onDispose { presente.value = false }
    }
    FluidButton(etichetta, onClick = {
      if (presente.value && sessione.attuale(chiave, id)) sessione.apri(id)
    })
  }
}
```

Usa come `chiave` e `id` i valori immutabili associati alla proposta, acquisiti prima
di costruire il comando. Rileggerli entrambi dal modello dentro `onClick` farebbe
agire un comando vecchio su una proposta nuova.

Con la firma a un turno, una domanda con un altro `id` è **un'altra domanda**, e la superficie riparte dalla
pillola anche se quella di prima stava scrivendo nel pannello aperto, o se è la stessa frase rimandata. Gli aggiornamenti
**tardivi** della domanda sostituita (o fermata) non arrivano più allo schermo. Una domanda che l'app fa partire da sé (un
tasto «Riassumi» della pagina) ha un `id` suo, per esempio `UUID.randomUUID().toString()`.

### Dal ponte

Le app che chiamano PampAI hanno un `AiAssistProgress` per domanda (`AiAssistClient.ask`). `engine-ai-ui` non conosce il
ponte: la domanda si riempie nell'app, in poche righe.

```kotlin
fun AiAssistProgress.askAriaTurn(request: FluidAskAriaRequest) = FluidAskAriaTurn(
  id = request.id,
  question = request.text,
  state = fluidAskAriaState(finished = finished, failed = error != null, hasText = text.isNotEmpty(), thinking = status?.thinking != false),
  status = status?.line,
  answer = text,
  steps = steps,
  workMillis = workMillis,
  // L'esito di ogni ricevuta: la spunta solo per una cosa fatta. Un'azione incerta («da verificare») o fallita non
  // deve sembrare conclusa.
  notes = receipts.map { receipt ->
    FluidAskAriaNote(
      receipt.line,
      when (receipt.outcome) {
        AiAssistReceipt.OutcomeUncertain -> FluidAskAriaNoteKind.Uncertain
        AiAssistReceipt.OutcomeFailed -> FluidAskAriaNoteKind.Failed
        else -> FluidAskAriaNoteKind.Done
      },
    )
  },
  error = error?.message(),
  retryable = retryable,                       // quello del progresso: non offre «Riprova» dopo una scrittura
)
```

**Cosa resta in PampAI (F8.63, protocollo 5).** Un'app che lo decide domanda per domanda (la tastiera, D-16) passa
`history` ([ai-bridge.md](ai-bridge.md), «`history` e le chat di testo»): `AiAssistRequest.HistoryFull` per Chiedi ad
Aria, con `AiAssistClient.start` e `observe`, e la capsula «PampAI ↗» (`onContinue`) apre la chat con `openChatIntent`;
`AiAssistRequest.HistoryNone` in incognito e nei campi privati, e allora **niente capsula**: in PampAI non c'è niente da
continuare. Il testo del campo entra solo col sì di quella domanda (`AiAssistField.ofThisQuestion`), e non si salva.
Un PampAI di prima non riceve niente: `AiAssistEntry.of(status)` dà «Aggiorna PampAI».

### La ricreazione

La superficie salva lo stadio, la bozza e l'invio che aspetta (della bozza i primi 8.000 caratteri: lo stato salvato di
un'attività ha un tetto, e un testo incollato può superarlo); **la risposta è dell'app**. Se la pagina la tiene in un
`remember`, a ogni rotazione lo stadio salvato torna e la risposta no. Il montaggio giusto:

```kotlin
class AskModel(private val saved: SavedStateHandle) : ViewModel() {
  val turn = MutableStateFlow<FluidAskAriaTurn?>(null)
  // Dopo che Android ha ucciso il processo il ViewModel rinasce vuoto: sa che una risposta c'era dal suo riferimento
  // salvato (l'identificatore della domanda), e la rilegge da dove l'app la tiene.
  var recovering by mutableStateOf(saved.get<String>("ask") != null)
    private set

  init {
    saved.get<String>("ask")?.let { id -> viewModelScope.launch { turn.value = store.read(id); recovering = false } }
  }

  fun ask(request: FluidAskAriaRequest) {
    saved["ask"] = request.id
    viewModelScope.launch { pampai.ask(…).collect { turn.value = it.askAriaTurn(request) } }
  }
}
```

Finché `recovering` è vero un `turn` null non vuol dire «nessuna domanda»: lo stadio salvato resta (due righe restano due
righe), la goccia aspetta sopra il campo, e quando la risposta torna è dove la si era lasciata, senza cenno e senza
ripartire. Solo quando `recovering` torna falso con `turn` ancora null la superficie torna al campo. Una rotazione
semplice (il ViewModel sopravvive) non passa nemmeno da qui: la domanda c'è già al primo fotogramma.

### Nel visore (F9.17)

Nel visore la superficie sta nello slot `overlay` di `FluidFileViewer`, che le dà il fondale (il file) e il posto: il
campo sopra la capsula in basso, fermo anche quando le barre si nascondono. La goccia sta in un tasto della barra del
visore (`item` della barra, con `FluidAskAriaHomeMark` dentro). Vale nel foglio e a tutto schermo.

```kotlin
val aria = rememberFluidAskAriaState()
FluidFileViewer(
  count = files.count, content = files::content, onPageChange = { pagina = it }, onDismissRequest = { aperto = null },
  toolbar = {
    item("aria", "Chiedi ad Aria", onClick = { aria.onHome() }) { FluidAskAriaHomeMark(aria, announce = false, unavailable = spenta) }
  },
  overlay = { vetro ->
    // La domanda è del file in vista: sfogliando verso un altro file la superficie mostra la sua, o niente.
    FluidAskAria(state = aria, turn = sessione(pagina).turn, backdrop = vetro, onSend = { sessione(pagina).ask(it) })
  },
)
```

- **Non serve `fluidAskAriaPage`**: nello slot la superficie sente da sé il tocco sul file e si rimpicciolisce. Quel
  tocco non nasconde le barre del visore. **Scorrere il file no** (F9.16d, seguito): le pagine di un PDF, una foto
  ingrandita, lo sfoglio verso un altro file lasciano Aria aperta, come sulla pagina.
- **L'indietro**: prima Aria (si rimpicciolisce), poi lo strumento attivo, poi il visore. Non c'è niente da scrivere.
- **Uno strumento del visore** che si apre fa rientrare Aria nella goccia.
- Il resto è come in una pagina: la domanda fuori dal visore (un ViewModel, una sessione per file), `recovering` mentre
  la si ricollega.

Il visore è in [../componenti/visori.md](../componenti/visori.md), «Sopra il file».

### La goccia spenta (F9.17)

Quando Aria qui non si può chiamare, la goccia **resta al suo posto, spenta** (attenuata, non nascosta: la scelta di
Alessio del 26/11/2026 per il tasto di F9.1b). Un tocco non apre il campo: mostra **una riga e, se c'è qualcosa da fare,
un'azione**, dove sarebbe comparso il campo. Un altro tocco, un tocco sulla pagina o l'indietro le tolgono.

```kotlin
// Le parole vengono da engine-ai-bridge: il tasto del file (o AiAssistEntry.of(status) per una pagina).
val entry = AiAssistFileEntry.of(status, plan)             // spento: note = «PampAI non c'è», actionLabel = «Installa PampAI»
val spenta = if (entry.enabled) null else FluidAskAriaUnavailable(
  note = entry.note ?: "Aria non è disponibile",
  actionLabel = entry.actionLabel,
  onAction = entry.action?.let { azione -> { when (azione) {
    AiAssistEntry.ActionInstall, AiAssistEntry.ActionUpdate -> client.installIntent()?.let(context::startActivity)
    AiAssistEntry.ActionOpen -> client.openIntent()?.let(context::startActivity)
  } } },
)
FluidAskAriaHome(aria, unavailable = spenta)               // o FluidAskAriaHomeMark(aria, unavailable = spenta) in un tasto mio
```

- **Le parole sono dell'app**, quasi sempre quelle di `AiAssistEntry`: «PampAI non c'è» e «Installa PampAI», «PampAI va
  aggiornata» e «Aggiorna PampAI», «Aria non legge i file della cartella sicura» (senza azione). Una riga sua, come «Non
  sei a casa», ha la stessa forma. La regola è quella di Aria: **PampAI è l'app, Aria l'assistente**.
- **Finché è spenta non parte niente**: il campo non si apre (nemmeno con `openField()`), la tastiera non sale, la
  finestra non cambia modo e nessun `onSend` arriva all'app. Col file della cartella sicura è la garanzia che serve.
- **Diventata spenta mentre era aperta** (si è sfogliato verso un file che Aria non può leggere) la superficie rientra
  nella goccia da sola.
- La riga la disegna `FluidAskAria`: la superficie va montata anche quando Aria è spenta.
- TalkBack: il tasto dice la ragione come stato («Chiedi ad Aria, PampAI non c'è») e l'azione del tocco è «Mostra
  perché»; la riga, quando compare, è un'area viva.

### Dentro una tastiera (F8.68)

Le richieste K-07.2–K-07.5 e K-07.7 della Fluid Keyboard, dalle sue prove sul tablet (T0.3). Nella finestra di una
tastiera (un `InputMethodService`) la superficie non può fare come in un'app: un campo vero non riceve nessuna tastiera
(la tastiera è lei), il servizio non salva mai lo stato, la barra di sistema sta sotto i tasti, e lo spazio sopra i tasti
è poco. Quattro pezzi, tutti con un valore di serie che lascia le app come prima:

- **Il campo esterno** (`input = FluidAskAriaInput.External(…)`). La bozza la scrivono i tasti di chi ospita, in
  `state.draft`; il suo Invio la manda con `state.submit()`, che passa dall'`onSend` della superficie come il tasto
  «Invia» (stesso identificatore, stessi suggerimenti che spariscono, stessa attesa). La superficie **non chiede mai il
  fuoco né una tastiera** (`state.keyboard` resta falso, e l'indietro chiude Aria al primo colpo) e **disegna il cursore**
  dove dice `selection`: 2 dp, il colore d'accento, che lampeggia (fermo con «Riduci movimento»); una selezione
  (`TextRange(da, a)`) si vede col colore delle selezioni del tema; con `active = false` niente cursore. Un tocco nel
  campo dà a chi ospita il carattere più vicino al dito (`onPlaceCursor`).
- **Lo stato tenuto da chi ospita** (`FluidAskAriaState()`). Si crea nel servizio, accanto al resto del suo stato, e si
  dà alla superficie a ogni composizione: dopo una rotazione la finestra rinasce, e stadio, bozza, invio in attesa e
  domanda accettata sono ancora lì (con `rememberFluidAskAriaState()` un servizio la ritrovava chiusa e senza bozza).
  Il cenno di una risposta già arrivata non vibra di nuovo.
- **I margini** (`windowInsets`). Di serie la barra di stato, la barra di sistema e la tastiera; dentro una tastiera
  `WindowInsets(0)`: senza, il campo galleggiava ~48 dp sopra i tasti (il margine della barra di sistema, che lì sta
  sotto).
- **Il tetto** (`maxHeight`). La superficie intera, dalla goccia sopra il campo al fondo (8 dp sopra e sotto compresi),
  non lo supera; la risposta aperta prende quello che resta e scorre dentro. Senza, la risposta arriva al 60% dello
  **schermo**, e in orizzontale spingeva i tasti fuori.

**D-25** (la scelta di Alessio): dalla tastiera «Chiedi ad Aria» è **per sempre una chat semplice**, senza gli strumenti,
le pagine o i file delle app. Quindi niente «+» (`onAdd`), niente `tray` e niente `details`.

```kotlin
class AriaKeyboardService : InputMethodService() {
  // Lo stato di Aria vive nel servizio, come il resto: la finestra rinasce a ogni rotazione, lui resta.
  val aria = FluidAskAriaState()
  var turn by mutableStateOf<FluidAskAriaTurn?>(null)
  val editor = KeyboardEditor()                    // il campo interno della tastiera: testo e cursore

  // Con Aria aperta i tasti scrivono nella sua bozza, non nell'app.
  fun onText(text: String) {
    if (!aria.isOpen) return commitToApp(text)
    editor.insert(text)
    aria.draft = editor.text
  }

  // L'Invio: la domanda parte da `onSend`, come dal tasto «Invia». Partita, la bozza è vuota.
  fun onEnter() {
    if (!aria.isOpen) return enterToApp()
    if (aria.submit() != null) editor.clear()
  }
}

@Composable
fun KeyboardWindow(service: AriaKeyboardService, backdrop: GlassBackdropState, keysHeight: Dp) {
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val above = maxHeight - keysHeight
    Box(Modifier.fillMaxWidth().height(above)) {
      FluidAskAriaHome(service.aria, Modifier.align(Alignment.BottomEnd))
      FluidAskAria(
        state = service.aria, turn = service.turn, backdrop = backdrop,
        onSend = { request -> service.ask(request) },          // la domanda che ne nasce porta `request.id`
        onClose = { service.turn = null },
        input = FluidAskAriaInput.External(
          selection = service.editor.selection,
          onPlaceCursor = { service.editor.moveCursor(it) },
        ),
        windowInsets = WindowInsets(0),                         // la barra di sistema sta sotto i tasti
        maxHeight = above,                                      // i tasti restano in vista, anche in orizzontale
      )                                                         // D-25: niente onAdd, tray, details
    }
    Keys(Modifier.align(Alignment.BottomCenter).height(keysHeight))
  }
}
```

L'indietro: in una finestra senza Activity `FluidAskAria` vuole ancora un `OnBackPressedDispatcherOwner` (K-07.1, un
altro pacchetto, F8.67); fino ad allora chi ospita lo mette sulla sua vista, come fa la prova
`F8p68AskAriaWindowHostTest`.

### Cosa vede Aria

La pagina che parte con la domanda sta **in un posto solo**: un `AiAssistPage`. Da lì vengono l'anteprima del foglio «Cosa
vede Aria» (`page.preview()`), il conto («`page.length` caratteri su 2.400», `AiAssistPage.MaxTotalChars`) e ciò che
parte. La scelta dell'utente si applica **all'invio**:

```kotlin
val page = AiAssistPage("Matematica", listOf("Verifica del 12 novembre: 5½", "Peso: scritto, 100%"))
var withPage by rememberSaveable { mutableStateOf(true) }

onSend = { request ->
  // Spenta in «Cosa vede Aria», la pagina non parte: né adesso né nel «Riprova».
  val ask = AiAssistRequest(AiAssistTask.answer(request.text), page = page.takeIf { withPage })
  model.ask(request, ask)
}
```

Il sì resta quello del ponte: se la risposta è `AiAssistError.ConsentRequired`, l'app chiama `state.release(request.id)`
(il testo torna nel campo) e apre `AiAssistClient.consentIntent(page = AiAssistError.NeedsPage in error.needs)`; dato il
sì, la persona rimanda. Vedi [ai-bridge.md](ai-bridge.md).

## Comportamento

Gli stadi (`state.stage`) e chi li muove. Le regole sono funzioni pure in `FluidAskAriaState.kt`.

| stadio | cosa si vede | come ci si arriva |
|---|---|---|
| `Closed` | solo la goccia, al suo posto; mostra lo stato col solo logo, senza scritte | all'inizio; **toccando** la pagina (scorrerla no, F9.16d); **trascinando in giù la superficie**; la X; il tasto indietro senza tastiera; la pagina che non è più davanti |
| `Field` | il campo in fondo, la goccia sopra il «+», i suggerimenti su una riga | il tocco sulla goccia senza niente da leggere: **la tastiera sale subito**; **il tocco sul logo** (una chat nuova, F9.16d) |
| `Working` | il campo e la goccia in una pillola con la frase di stato | mandata la domanda (subito, prima che l'app risponda): la tastiera scende da sola |
| `Open` | la risposta (o i passaggi svolti) nello stesso vetro del campo | **appena Aria scrive** (il testo compare carattere per carattere); il tocco sulla pillola mentre lavora (i passaggi); il tocco sulla goccia con una risposta |
| `Brief` | la risposta in due righe | la freccia in giù della risposta aperta; un tocco la riapre (e il testo entra carattere per carattere, F9.16d) |

- **Scorrere la pagina non rimpicciolisce** (F9.16d, scelta di Alessio del 30/11 dal tablet). `fluidAskAriaPage` conta
  un **tocco**: il dito che si alza senza essersi spostato oltre la soglia del tocco (anche dopo una pressione lunga).
  Uno scorrimento lascia la chat aperta in basso, anche in due righe. Per chiudere tutto restano il tocco sulla pagina,
  il gesto «trascina giù» e l'indietro (che chiude tutto, anche dalle due righe). Fino a F9.16c bastava il primo contatto,
  e la ricetta diceva di chiamare `onPageInteraction()` allo scorrere: un'app che lo fa va corretta. **Lo stesso nei
  visori** (seguito del 1° dicembre 2026, scelta di Alessio): scorrere il file, le pagine di un PDF o lo sfoglio verso un
  altro file, lascia Aria aperta; il tocco sul file la chiude (`FluidViewerFileTouch`). La regola è una sola in tutto
  l'engine: **Aria si chiude toccando fuori o con l'indietro, mai scorrendo**. Nemmeno col pizzico che ingrandisce una
  foto (R7-C4): un gesto con più dita non è un tocco.
- **Il logo è una chat nuova** (F9.16d). La Perla nella goccia sopra il campo (col campo; non mentre Aria lavora) e in
  testa alla risposta o ai passaggi è un tasto (`FluidAskAriaTags.Logo`, bersaglio di 48 dp): un tocco azzera la conversazione in corso e lascia il campo pronto, con
  la tastiera e i suggerimenti. La superficie lo fa da sé, subito (`state.newChat()`): la domanda di prima non si mostra
  più, e un suo aggiornamento tardivo non conta; l'app la dimentica in `onNewChat` (di serie `onClose`), e se Aria ci
  lavorava ancora prima arriva `onStop`. La bozza resta. La Perla fa **il tuffo**: la piccola si tuffa nella grande e
  riesce, mezzo secondo, il gesto del riposo (lo stato di una chat appena cominciata), chiesto da fuori invece che al suo
  turno. Con «Riduci movimento» il tuffo non c'è. Col campo il tocco sulla goccia non rimanda più Aria al suo posto: è il
  logo. **Mentre Aria lavora** la goccia, Perla compresa, resta il tasto dei passaggi svolti (la scelta 6): nel primo
  secondo dopo l'invio la pillola sta ancora crescendo e il suo centro cade sulla Perla, e un tocco lì fermerebbe la
  domanda appena partita. Per una chat nuova mentre lavora c'è il logo in testa ai passaggi o alla risposta.
- **Il posto della goccia non resta vuoto** (F9.16d). Con Aria scesa il tasto di `FluidAskAriaHome` sfuma (e TalkBack
  non lo trova) e torna mentre la goccia rientra; il suo posto resta, così nella barra niente si sposta. Fino a F9.16c
  restava un tasto di vetro vuoto con un puntino. `FluidAskAriaHomeMark`, dentro un tasto dell'app, tiene il puntino:
  il tasto è dell'app.
- **I suggerimenti spariscono dietro la goccia** (F9.16d). La finestra della fila comincia al centro della goccia: quello
  che scorre verso la goccia sfuma e sparisce dietro il suo bordo curvo, ombra compresa. Fino a F9.16c la finestra
  cominciava 8 dp dopo la goccia e lì tagliava di netto i suggerimenti e la loro ombra. Da ferma la fila comincia dove
  cominciava.
- **La risposta che si espande entra carattere per carattere** (F9.16d). Aperta dalle due righe, o riaperta dalla
  goccia, la risposta già scritta entra col testo che appare di M7 (`FluidMarkdown` con `streaming` per un passaggio),
  come quando arrivava. Una risposta che torna dopo una rotazione no, e con «Riduci movimento» compare e basta.

- **Una Perla sola.** È lo stesso nodo (`movableContentOf`) che si sposta fra il posto della pagina, la pillola e la
  testa della risposta. Nella goccia sopra il campo sta **sopra** il vetro e non dentro: quando la goccia confluisce
  nel campo il suo vetro esce col suo contenuto, e la Perla non deve restarci come un'ombra. In testa alla risposta è
  **contenuto del vetro del campo**, fuori dai contenuti che si danno il cambio (mai due, nemmeno per un fotogramma):
  il vetro e il suo contenuto li disegna il piano, un fotogramma dopo la misura o con la sua molla, e posata sopra i
  vetri la Perla sporgeva per un attimo dal bordo mentre la risposta cresceva (visto sul tablet, R12).
- **La goccia si fonde col campo** (la scelta 2a di Alessio). La goccia e il campo sono due pezzi dello **stesso**
  `FluidGlassContainer`, a 6 dp: quando c'è da leggere la goccia esce dalla composizione e il piano flottante la fa
  **confluire** nel campo (e rinascere dal campo quando Aria torna a lavorare). Il vetro viaggia solo in quel cambio
  (poco meno di un secondo, coda compresa): il resto del tempo il contenitore è `FluidGlassAnimation.None`, perché il campo
  cresce mentre la risposta arriva e con la molla del piano il vetro la inseguirebbe. Dove il piano non c'è (sotto
  Android 13) e con «Riduci movimento» la goccia ha un vetro suo e sfuma: **mai ritagliata**.
- **Il volo.** Fra un posto e l'altro la Perla vola con una molla senza rimbalzo: frena su tutti e due gli assi e il volo
  si chiude appena è arrivata. Se la meta cambia a metà (ci si ripensa) riparte da dov'è, senza salti. In volo tiene il
  lato chiaro o scuro del vetro da cui parte e poi di quello in cui arriva.
- **Rimpicciolita cambia solo il logo.** Se Aria finisce mentre si usa la pagina la superficie resta chiusa: la goccia
  mostra «Finito», fa un cenno (un cerchio che si allarga) e una vibrazione (`ReplyReady`), una volta. Per un errore il
  cerchio è nel colore d'errore e la vibrazione è `FluidHapticEvent.Error`. Un tocco riporta la risposta col campo,
  **senza tastiera**. Una risposta già vista non lascia il segno: la goccia torna a riposo.
  Se il turno finisce a superficie chiusa mentre un altro invio attende conferma, il cenno
  arriva al rifiuto di quell'invio, una sola volta e solo se la risposta è ancora quella
  attiva. Consultare solo l'attesa dell'invio successivo lascia la risposta ancora da
  leggere. Il tasto annuncia «Aria: risposta pronta» senza riaprire il campo.
- **Quando la pagina non è più davanti** (`LocalFluidRouteFront`: un'altra scheda di `FluidTabPages`, una pagina sopra)
  la superficie si rimpicciolisce e lascia la finestra; la domanda resta alla goccia.
- **La tastiera.** Il campo sta a `KeyboardGap` (8 dp) dalla più alta fra tastiera e barra di sistema. Finché c'è, la
  finestra non si sposta (`FluidFieldKeepsWindow`): senza, in una finestra `adjustPan` il campo salirebbe due volte.
  Vale anche dopo che l'app ha lasciato il primo piano ed è tornata (F9.16c): lì Android rimetteva `adjustPan` da sé, e
  il campo ripreso stava molto sopra la tastiera (`componenti/barre.md`, «La finestra non si sposta mai»).
- **Trascinare in giù rimpicciolisce** (F9.16c, scelta di Alessio del 30 novembre 2026). Sulla superficie aperta il
  vetro **segue il dito** (il campo, la goccia, i suggerimenti, la risposta). Lasciato oltre `PullTravel` (64 dp di
  strada) o con un colpo in giù più veloce di `PullVelocity` (900 dp al secondo, la soglia con cui si chiudono i
  fogli) rientra nella goccia, come quando si tocca la pagina: la domanda resta e la tastiera scende. Sotto le soglie,
  o con un colpo verso l'alto, torna su con la molla dei fogli (`FluidMotion.SheetSettle`). **Una risposta lunga scorre
  per prima**: il gesto sposta la superficie solo quando la risposta è in cima e il dito scende ancora, come nei fogli
  di iOS; e una superficie già scesa risale prima che il testo ricominci a scorrere. Dalla testa della risposta, che
  non scorre, si trascina sempre; una bozza di più di sei righe, che scorre nel campo, tiene il gesto come la
  risposta. È solo verticale e non dichiara
  zone escluse: i gesti di sistema dai bordi restano del sistema. Per TalkBack non cambia niente: per rimpicciolire c'è
  il gesto «indietro».
- **Chi si misura per primo.** La riga di scrittura ha sempre i suoi 52 dp e il tasto a destra la sua misura
  (`requiredSize`): con poco spazio cede la risposta, che scorre dentro, mai «Invia». La superficie non passa sopra la
  barra di stato; la risposta aperta è alta al più il 60% dello schermo (col testo grande, tutto il posto). Se non c'è
  posto nemmeno per due righe (in orizzontale con la tastiera) resta la goccia nella pillola.
- **Una risposta interrotta.** L'avviso e «Riprova» stanno **fuori dallo scorrimento**, sopra la riga di scrittura: si
  vedono anche sotto un testo lungo, e il testo parziale resta dove si leggeva.
- **Sotto la risposta** compaiono «Copia» e la capsula «PampAI ↗» (`onContinue`) solo
  se c'è del testo. Scritta e freccia si disegnano sopra il vetro anche quando un nuovo
  invio inverte l'animazione di uscita.
- **I suggerimenti** ci sono solo a campo vuoto e prima della prima domanda: alla prima lettera escono, anche dall'albero
  di TalkBack; e appena uno parte.
- **Il vetro.** Il campo è un pannello `Floating` che cresce col contenuto. Vuoto è una capsula che gira; con del testo
  da leggere scurisce in continuo, come i pannelli (`large`). I tasti e le capsule dentro sono vetro annidato.
- **«Riduci movimento».** Niente volo e niente molle: la Perla sparisce da un posto e compare nell'altro, il tasto a
  destra cambia subito, il campo, la goccia e i suggerimenti sfumano brevi senza spostarsi.
- **TalkBack.** Il tasto della goccia dice «Chiedi ad Aria» e, quando Aria è lì e non è a riposo, lo stato; da solo si
  annuncia solo la **fine** (una risposta pronta, un errore), non ogni passo. Con Aria scesa il tasto sfuma e TalkBack non
  lo trova. Il logo (la goccia sopra il campo, la Perla in testa alla risposta) è un tasto col nome di Aria e lo stato
  («Aria», «Aria: risposta pronta») e l'azione «Nuova chat». La frase di stato della pillola è un'area viva. «Risposta pronta» si annuncia una volta, e solo per
  una risposta: un errore lo dice il suo avviso, con le sue parole. Il pannello aperto si chiama «Risposta di Aria».

## Le misure

`FluidAskAriaDefaults`: il campo 52 dp con raggio 26 (la capsula di F8.34, anche quando cresce); «+», microfono, Invia e
Ferma dischi da 44 dp a 4 dp dal bordo, col centro a 26; il campo a 16 dp dai lati e largo al più 520 dp; la goccia un
tondo da 40 in un bersaglio da 48, a 6 dp dal campo, col centro sull'asse del «+»; la Perla 24 dp; il gesto in giù
`PullTravel` 64 dp e `PullVelocity` 900 dp al secondo.

**«Invia» è il tasto di tutto il sistema** (F9.16c, scelta di Alessio del 30 novembre 2026): il disco di **vetro
tinto** da 44 dp del campo dei messaggi di PampAI, `FluidSendKey` di `engine-ui` ([barre.md](../componenti/barre.md)).
La superficie non ha un tasto suo: prima era un disco pieno d'accento, diverso da quello della chat. E gli 8 dp fra il
vetro e la tastiera ora sono gli stessi nel campo dei messaggi della barra (prima 2).

## Trappole

- **`FluidAskAriaHome` va messo**: senza, chiusa la superficie Aria non si vede e non si può richiamare. Il posto lo
  sceglie l'app: non c'è una regola di serie.
- `fluidAskAriaPage` va sul **contenuto** della pagina, non sulla radice che contiene anche la superficie: lì ogni tocco
  sul campo la chiuderebbe.
- **`turn.id` deve essere quello dell'invio.** Una `FluidAskAriaTurn` con un altro `id` mentre un invio aspetta è, per la
  superficie, un aggiornamento tardivo di un'altra domanda: non la mostra, e il campo resta su «Ferma».
- **La risposta non sta nella pagina**: in un `remember` si perde a ogni rotazione (sopra, «La ricreazione»).
- «Ferma» e la X non dimenticano da sole: `onStop` e `onClose` sono dell'app, che di solito mette `turn = null`. La
  chat nuova invece sì, sullo schermo: la superficie non mostra più la domanda di prima anche se l'app tarda a
  dimenticarla (`onNewChat`).
- **Scorrere la pagina non chiama `onPageInteraction()`** (F9.16d): un'app scritta sulla ricetta di F9.16 (lo
  scorrimento che rimpicciolisce) va corretta, se no la chat si chiude scorrendo, al contrario di quello che Alessio ha
  scelto.
- **Un contenitore di vetro attorno alla superficie non serve**: la goccia e il campo hanno il loro. I pezzi che l'app
  mette nel `tray` e in `details` sono vetro annidato del campo.
- Nelle prove Compose la Perla, mentre Aria lavora, chiede un fotogramma dopo l'altro: orologio a mano
  (`mainClock.autoAdvance = false`). E a orologio fermo ogni fotogramma va chiuso come sul dispositivo:
  `Snapshot.sendApplyNotifications()` prima e `waitForIdle()` dopo. La superficie scrive due stati durante la misura
  (lo spazio stretto, i posti della Perla), e senza quelle chiamate la composizione li vede in ritardo: una pillola che
  «non rientra» in una prova è questo, non il componente (come fa `FluidAskAriaUiTest.advance`).
- Chi scrive un gesto che **sposta il pezzo che tocca** tenga fermo nella finestra chi ascolta il dito. Un nodo che
  segue il dito esattamente non lo vede più muoversi, e Compose non gli consegna l'evento: con `Modifier.draggable` sul
  pezzo la superficie seguiva a metà, e leggendo il dito nelle coordinate della radice a scatti. `askAriaPullDrag`
  ascolta e poi riabbassa quello che viene dopo di lui, e chi posa il pezzo lo mette più su di altrettanto.
- Nelle prove il gesto si inietta **sulla radice**, in coordinate dello schermo, un passo a fotogramma (come fa
  `FluidAskAriaUiTest.finger`): il nodo trascinato si sposta sotto il dito, e un dito tenuto fermo qualche fotogramma
  prima di lasciare toglie lo slancio, così conta solo la strada. Lo scarto del tocco in Robolectric è di 16 dp, non 8:
  si legge da `ViewConfiguration`, non si scrive a mano.
- **Il modo della tastiera che conta è quello che arriva al window manager**, non quello della `Window`: nelle prove si
  legge dal `ViewRootImpl` (`mWindowAttributes`, come `FluidAskAriaUiTest.sentAdjust`), e si prova anche dopo aver
  nascosto e rimostrato la vista radice della finestra, che è quello che Android fa quando l'app lascia il primo piano
  e ci torna (`awayAndBack`). Una prova che guarda solo `window.attributes` resta verde col difetto.
- In Robolectric aprire il campo fa ridistribuire alla finestra i suoi inset veri (zero): barre e tastiera finte vanno
  rimesse dopo l'apertura (come fa `F9p16AskAriaUiTest.settle`).
- Nelle prove con la grafica nativa di Robolectric e i verdetti degli shader accettati il contenitore fuso (goccia e
  campo a 6 dp) cade su «program is too large»: lì i verdetti vanno rifiutati
  (`FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)`). La fusione si prova per stato
  (`FluidGlassContainerDiagnostics.lastJourney`: la goccia `MergeIntoNeighbour` nel campo) e si guarda sul dispositivo.
- **Spenta, la superficie va montata lo stesso**: la riga del perché la disegna `FluidAskAria`. Senza, il tocco sulla
  goccia spenta non mostra niente.
- **`FluidAskAriaUnavailable` si può scrivere dentro la composizione**: lo stato cambia solo se cambiano le parole, e
  il tasto fa sempre l'ultima azione data. Non serve un `remember`.
- **Nel visore la superficie va nello slot `overlay`**, non in una `Box` attorno al visore: lì il campo copre la
  capsula degli strumenti, l'indietro chiude lo strumento prima di Aria, e nel foglio la superficie resta nella
  pagina sotto (`componenti/visori.md`, «Trappole»).
- **Col campo esterno la bozza e il cursore sono di chi ospita** (F8.68). `submit()` svuota la bozza: chi tiene un suo
  cursore lo rimette all'inizio quando dà un invio; `release(id)` la rimette nel campo, e chi ospita porta il suo
  cursore in fondo. La superficie ferma una `selection` fuori dalla bozza al suo bordo, ma non la corregge per chi ospita.
- **`submit()` vuole la superficie in scena e aperta**: con Aria chiusa (i tasti scrivono nell'app) o non ancora
  composta dà null e non manda niente.
- **Uno stato tenuto da chi ospita va a una superficie per volta.** Fra due composizioni (la finestra che rinasce) non
  serve niente: uscendo di scena la superficie lascia lo stato pulito (la Perla posata, il vetro fermo).
- **`maxHeight` è il tetto della superficie, non della `Box`**: la superficie sta in fondo alla `Box` che la contiene e
  non la supera mai; il tetto serve quando la `Box` è più alta del posto che si vuole dare ad Aria.

## Non usarla quando

La conversazione è la pagina (PampAI): lì il composer è `fluidAssistantField` nella barra ([ai-ui-chat.md](ai-ui-chat.md)).
Il campo di questa superficie ne tiene le misure, ma è un altro componente: vive fuori dalla barra, per stare anche nei
visori.

## Dove guardare

| percorso | cosa c'è |
|---|---|
| `engine-ai-ui/…/aiui/aria/FluidAskAriaState.kt` | gli stadi, la domanda e l'invio, le regole pure, lo stato, `fluidAskAriaPage` |
| `engine-ai-ui/…/aiui/aria/FluidAskAria.kt` | la superficie, il posto della goccia, il contenitore di vetro, il volo, il campo, la risposta |
| `engine-ai-ui/src/test/…/aria/FluidAskAriaLogicTest.kt`, `FluidAskAriaUiTest.kt` | le regole e le misure |
| `engine-ai-ui/src/test/…/aria/F8p68AskAriaHostTest.kt`, `F8p68AskAriaWindowHostTest.kt` | F8.68: il campo esterno, i margini, il tetto, lo stato tenuto da chi ospita; la stessa superficie in una finestra senza Activity |
| `sample/…/novita/F9p16Scenes.kt` | le due scene della galleria («Elementi nuovi › Chiedi ad Aria»), con Aria a copione e la risposta fuori dalla pagina |
| `sample/src/testDebug/…/novita/F9p16AskAriaUiTest.kt` | le scene in formato telefono, in chiaro e in scuro, con le catture; la ricreazione; «Cosa vede Aria» |
| `engine-ui/…/ui/fluid/viewer/FluidViewerOverlay.kt` | lo slot `overlay` del visore: il posto, il tocco sul file (`FluidViewerFileTouch`) |
| `sample/…/novita/F9p17Scenes.kt` | la scena «Chiedi ad Aria su un file»: il visore con una foto, un PDF e un file della cartella sicura, e la goccia spenta |
| `sample/src/testDebug/…/novita/F9p17AriaViewerUiTest.kt`, `F9p17AriaViewerBoardsTest.kt`, `F9p17SceneUiTest.kt` | Aria nel visore: lo spazio in fondo, le barre al tocco, l'indietro, il foglio; le catture; la scena coi file veri |
| `sample/src/testDebug/resources/bilanci/f9p16.bilancio` | il bilancio del vetro delle due scene (`F8BalanceTest.f9p16`) |
