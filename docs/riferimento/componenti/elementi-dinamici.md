<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/elementi-dinamici.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Elementi dinamici

Gli **elementi dinamici** (piano «iOS in Android», fase F6B) sono le parti dell'interfaccia che non sono della pagina e
che **si trasformano**: la barra che diventa quella della selezione, il tasto che lavora e dice com'è andata, il tasto
che diventa «Annulla», l'avviso che nasce da un tasto, l'elemento che diventa una pagina. Prima ogni app se li
costruiva da sé («e maluccio», Alessio); ora ognuno ha dei **preset** pronti e una forma dichiarativa per farne uno su
misura, e l'app non scrive una riga di movimento.

Ogni elemento è un **viaggio d'oro**: nasce da qualcosa e ci torna. Non c'è mai un fotogramma in cui la faccia di
partenza e quella d'arrivo si leggono insieme, e il contenuto che cambia identità entra sfocato (lo scambio di R7).
I tempi sono dei profili dell'engine (`FluidMotion`, `FluidActionProfile`, `FluidActionGlyphProfile`, `FluidPageMotion`),
ognuno con la sua fonte nel KDoc.

Questa scheda è l'indice della famiglia e dice, per ogni elemento, cosa fa, quando usarlo, l'API con un esempio, le
scelte di Alessio, cosa fa da solo l'engine e cosa resta all'app, e dove si vede in galleria. I dettagli stanno nelle
schede di casa: la barra in [toolbar.md](toolbar.md), la tab bar in [barre.md](barre.md), gli avvisi in
[notifiche.md](notifiche.md), le pagine in [pagine.md](pagine.md). Le firme: [../api/barre.md](../api/barre.md),
[../api/menu-modali.md](../api/menu-modali.md), [../api/pagine.md](../api/pagine.md).

La prima parte (F6B.12) è la selezione, i tasti con esito, «Annulla», l'avviso dal tasto e l'elemento che diventa
pagina; la seconda (F6B.13) il campo coi preset e «trova», il composer, le pillole dei filtri, la barra sopra la
tastiera, la pillola di attività, il tasto diviso e il titolo che diventa selettore. La pillola di attività, il tasto
diviso, il titolo selettore e la regola dello stesso posto sono **provvisori**: Alessio li deve ancora confermare.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| una lista in cui si scelgono più righe, con le azioni in basso al posto della tab bar | `toolbar { if (selecting) selection(state, count, onSelectAll, onDone, actions = FluidSelectionActions.mail(…)) else selectButton { selecting = true } }` |
| le azioni della selezione in alto (una pagina senza barra in basso) o in una capsula sulla griglia | `selection(…, placement = FluidSelectionBarPlacement.Top)` o `Floating` |
| lo spazio a sinistra della riga che ospita il segno di selezione, senza che la lista salti | `FluidListRow(leading = { FluidSelectionLeading(selecting, selected) { piastrella } }, leadingTile = false)` |
| un tasto che mostra il lavoro e l'esito (invia, salva, copia, scarica, carica, preferito) | `FluidActionButton(FluidActionPreset.Save, runner.state, onClick = { runner.run { salva() } })` con `rememberFluidActionRunner` |
| lo stesso tasto nella barra o nella capsula | `button(…, action = FluidActionPreset.Send, state = …)`, `primary(…)`, `confirm(…)`, `FluidCapsuleAction(…, action, state)` |
| un tasto con esito con icone e parole sue | `FluidActionPreset.custom(idle, success, failure, words)` |
| «Annulla invio» dopo che la pagina si è chiusa, senza un avviso | `primary(id, …, undo = FluidUndoCountdown(rememberFluidUndoCountdownState(timing), onUndo))` |
| un «Annulla» temporaneo che compare nella barra e poi esce | `undoCountdown(id, FluidUndoCountdown(…))` |
| un avviso con testo che nasce dal tasto (non è di serie) | `host.show(FluidNotification.undo(title, seconds, onUndo, source = rememberFluidToolbarTransitionSource(id)))` |
| un mini lettore, una miniatura, una pillola o un tasto della barra che diventa la pagina | `composable(route, zoom = FluidZoomStyle.Rise)` e `Modifier.fluidZoomSource(…)` ([pagine.md](pagine.md)) |
| un campo di ricerca, di messaggio, di nota o per l'assistente, coi suoi tasti e il suo invio | `FluidScreen(search = FluidSearchSpec.search(…))`, `.message(…)`, `.note(…)`, `.assistant(…)` |
| la ricerca in alto che inghiotte i tasti accanto e li restituisce | `FluidSearchSpec.search(…, placement = TopBar, behavior = CollapseToButton, expansion = StayAtTop)` |
| cercare una parola nel testo della pagina, con «3/12» sopra la tastiera | `FluidSearchSpec.findInPage(…)` con `rememberFluidFindState(testo)` |
| un campo che cresce di riga in riga col «+», gli allegati, il microfono che diventa «Invia» | `FluidSearchSpec.message(…, composer = FluidComposerSlots(leading, attachments, trailing, voiceLine))` |
| il campo dell'assistente con l'alone | `fluidAssistantField(state, action, onSend, …)` (engine-ai-ui) |
| una fila di filtri che si raccoglie in «Filtri · N» se non ci sta | `FluidFilterChips(filters, selection, onChange, mode)` |
| i suggerimenti sotto il campo, coi recenti | `FluidSearchSuggestions(query, suggestions, onSuggestionClick, onRemoveRecent = …)` |
| una barra di comandi sopra la tastiera, per campo | `toolbar { keyboard(context = campo) { fieldNavigation(…); suggestions(…); history(…) } }` |
| un lavoro lungo che si vede in ogni barra, al posto del titolo | `FluidActivityHost(state)` alla radice e `state.publish(FluidActivity.sync(…))` |
| «Offline · 3 modifiche in attesa» sopra il contenuto, poi «Di nuovo in linea · sincronizzo», e via | `FluidConnectionCapsule(online, status, onSyncNow = …)` (F8.20) |
| la pillola che dice «Offline» | `FluidActivity.offline(pending, onSyncNow = …)` (F8.20) |
| la pagina «Trasferimenti» e la sua riga | `FluidTransfersPage(items, controls)`, `FluidTransferRow(item, controls)` (F8.20) |
| una copia, uno spostamento, una compressione o un'estrazione dell'app nella stessa pagina | `FluidTransferItem(…, direction = FluidTransferDirection.Extract, filesDone = 3, filesTotal = 12, canPause = …)` (F8.33) |
| i trasferimenti nella pillola, con l'esito alla fine | `FluidTransferActivity(attivita, overview, controls, onOpen = …)` (F8.20) |
| eliminare nel cestino, ripristinare, svuotare, proteggere, pubblicare, tagliare nella stessa pagina | `direction = FluidTransferDirection.Trash` (`Restore`, `EmptyTrash`, `Protect`, `Publish`, `Trim`) (F8.36) |
| un'operazione dell'app, con la sua icona e le sue parole (anche al plurale) | `FluidTransferDirection.custom("archivio.distruggi")` e `FluidTransferLabels(operations = listOf(FluidTransferOperation(verso, icona, parole)))` (F8.36) |
| «Non sei a casa», «Chiavetta scollegata» al posto dell'attesa di serie | `FluidTransferItem(…, state = Waiting, waitingPhrase = "Non sei a casa")` (F8.36) |
| un lavoro in più passi, «Passo 2 di 3», accanto al sottotitolo | `FluidTransferItem(…, subtitle = "Conversione in PDF", phase = "Passo 2 di 3")` (R37 · E-113) |
| un lavoro che corre di cui non si sa a che punto è | `FluidTransferItem(…, state = Running, bytesTotal = -1L)`: la barra è indeterminata (R37 · E-113) |
| un conflitto da scegliere, un esito da controllare | `state = FluidTransferState.Conflict` o `Review`, e `onOpen` della pagina apre il foglio dell'app (F8.36) |
| un'azione con le sue varianti in un vetro solo | `split(id, text, onClick, menu = { … })`, `FluidSplitButton(…)` |
| il titolo che apre la scelta dell'account o della località | `title(mode, menu = { … })` o `title(mode, panel = { … })` |

## La selezione

**Cosa fa.** Una pagina entra in selezione scrivendo `selection { }` nella sua barra al posto della barra di «sfoglia»,
con un `if`. La barra fa il resto con il suo modello: «Seleziona» e «Fine» sono lo stesso tasto (lo stesso vetro che si
stringe e cambia scritta sfocandola); il conteggio («3 selezionati») prende il posto del titolo agganciato ed è un'area
viva per TalkBack (e col testo grande si accorcia al solo numero prima di uscire, F8.110); «Seleziona tutto» sta a
sinistra al posto dell'indietro, scritto per esteso quando c'è posto, e con tutto scelto diventa «Deseleziona tutto»;
le azioni scendono in basso, con priorità e trabocco, e nella capsula hanno la scritta sotto l'icona quando c'è posto. Con una tab bar, **la pillola delle schede diventa la capsula
delle azioni** nello stesso contenitore (F6B.2): le schede escono sfocate, le azioni entrano sfocate, la larghezza
scorre; «Fine» o il back rifanno il viaggio inverso e la tab bar torna com'era, con la scheda scelta, i segni e la
posizione della lista.

**Quando usarla.** Ogni lista in cui si sceglie più di una riga per un'azione di massa: posta, note, foto, file. Non per
una scelta singola (quella è un tocco) né per un modulo con caselle (quello è un elenco di interruttori).

**L'API.**

```kotlin
val selection = rememberFluidSelectionState<Long>()
var selecting by rememberSaveable { mutableStateOf(false) }
FluidScreen(title = "Posta in arrivo", onBack = back, toolbar = {
  if (selecting) {
    selection(
      state = selection,
      count = selection.countIn(total),                      // il numero viene dall'app (anche su liste paginate)
      onSelectAll = { selection.selectAll(snapshot = query) },
      onDone = { selecting = false },
      actions = FluidSelectionActions.mail(onDelete = elimina, onArchive = archivia, onMove = sposta, onMarkRead = leggi),
    )
  } else {
    selectButton(onClick = { selecting = true })
  }
}) {
  items(messages, key = { it.id }) { m ->
    val picked = selecting && selection.isSelected(m.id)
    FluidListRow(m.from, m.subject, leadingTile = false, selected = picked,
      leading = { FluidSelectionLeading(selecting, picked) { FluidToneTile(FluidTone.Primary) { Text(m.from.take(1)) } } },
      onClick = { if (selecting) selection.toggle(m.id) else apri(m.id) })
  }
}
```

- **Le posizioni** (`FluidSelectionBarPlacement`, non un enum): `ReplacingTabBar` (di serie: al posto della tab bar, o
  nella barra in basso della pagina se una tab bar non c'è), `AboveTabBar`, `Top` (accanto a «Fine», per le pagine senza
  barra in basso: le azioni stanno accanto a «Fine» se c'è posto, se no in «Altro»; «Seleziona tutto» sta al posto dell'indietro e resta in barra finché c'è
  posto), `Floating` (una capsula sulla griglia, che non le lascia spazio).
- **I preset** (`FluidSelectionActions`): `mail`, `gallery`, `files`, `deleteOnly`. Ricevono le callback e scrivono
  azioni, priorità e trabocco; un'azione con la callback null non c'è; si spengono da sole a zero elementi. Quelle in una
  barra in basso hanno la scritta sotto l'icona quando c'è posto (`selection(captions = false)` la toglie, F8.110).
  **`mail` ha l'icona dello stato verso cui porta**: la busta aperta per «Segna come letti» (`Drafts`), la busta chiusa
  col pallino per «Segna come non letti» (`MarkEmailUnread`); con una selezione mista vince «letti» (come il menu
  «Segna» di Mail su iOS: non verificato qui). L'app dice `selectionAllRead = true` solo quando **tutte** le email scelte
  sono già lette: lo stesso tasto (stessa identità) cambia nome, icona e scritta.
- **Su misura**: le azioni sono la DSL della barra. Un'azione si spegne a zero con `enabled = selectionHasItems`;
  un'azione distruttiva in una selezione in basso passa `placement = FluidToolbarPlacement.BottomBar`.
- **Le parole**. `FluidSelectionLabels` ha il conteggio, «Seleziona tutto» e «Fine». Passa `FluidSelectionLabels.english()` per l’inglese (F8.46). `FluidSelectionActionLabels` ha le parole delle azioni.
- **Le identità**: `FluidSelectionToolbarIds` (`Toggle`, `SelectAll`, `Count`, `Actions`).

**Le scelte di Alessio.**
- Un vetro solo: la pillola delle schede diventa la capsula delle azioni, il contenuto si incrocia sfocato, e alla fine
  torna com'era (21 novembre). Dopo i video: va bene con l'attimo di vetro vuoto fra le due facce.
- Sul tablet con la barra laterale la barra delle azioni sta nel pannello della lista, come in Notes. Rail e barra
  laterale non si trasformano.

**Cosa fa da solo l'engine.**
- La trasformazione della barra in alto e della tab bar, con i tempi del gruppo che cambia larghezza (535 ms, R4 B2, per
  analogia: Apple non ha una clip della selezione).
- **Il back esce dalla selezione** e non dalla pagina (tasto, gesto del sistema, dito dal bordo), e niente cambia finché il
  gesto indietro non è confermato (D1): un gesto annullato lascia la selezione com'era.
- «Seleziona tutto» su una lista paginata resta la forma «tutto tranne» dello stato: l'engine non carica e non conta
  righe.
- La riga non salta: `FluidSelectionLeading` tiene la misura dello spazio `leading`.

**Cosa resta all'app.** Lo stato «sto selezionando» (`selecting`), il totale per il conteggio, le azioni vere e cosa
fanno, l'ordine in cui si compongono i `BackHandler` dei suoi menu.

**In galleria** (Chrome → «Elementi dinamici», `--es gallery.page DynamicElements`): `--es dynamic.scene
selezione-posta` (Mail: la tab bar che diventa le azioni, un solo «Annulla» per l'archiviazione in blocco; sul tablet
rail e barra laterale), `selezione-note` (Notes: «Seleziona tutto» su 120 note caricate a pagine, le azioni in alto e in «Altro»),
`selezione-foto` (Gallery: la capsula flottante), `selezione-file` (File: la barra in basso senza tab bar). Le scene
sono in `sample/…/dynamic/SelectionScenes.kt`.

## I tasti con esito

**Cosa fa.** Un tasto che, toccato, **lavora** e poi dice com'è andata, con un glifo animato secondo il significato
dell'icona. Invia: l'aeroplanino si carica e, a invio riuscito, parte; a fallimento torna e diventa «Riprova». Salva:
l'anello sottile attorno all'icona, poi la spunta si disegna lungo il suo verso mentre l'icona esce
sfocata; con un lavoro breve (niente anello) la spunta entra con lo scambio sfocato di R7, sovrapposta all'icona che esce:
mai un attimo di vetro vuoto (scelta di Alessio del 22 novembre 2026). Copia: la spunta per un secondo, senza
lavoro. Scarica e Carica: la percentuale nell'anello, con pausa e ripresa; a riuscita la freccia cade e diventa spunta.
Preferito: si riempie subito; se l'app rifiuta torna com'era con una scossa. L'esito negativo ha la tinta d'errore e
**trema solo il contenuto**: il vetro resta fermo e i vicini non saltano.

**Quando usarlo.** Ogni azione che può durare o non riuscire, e il cui esito l'utente deve vedere sul posto: invio,
salvataggio, scaricamento. Non per un'azione che apre qualcosa (lì l'esito è la cosa che si apre).

**L'API.**

```kotlin
val save = rememberFluidActionRunner(FluidActionPreset.Save)
FluidActionButton(FluidActionPreset.Save, save.state, onClick = { save.run { repository.salva(nota) } })

// Nella barra: lo stesso stato, la stessa faccia.
FluidScreen(title = "Nuova mail", toolbar = {
  primary("invia", FluidIcons.Send, "Invia", onClick = { send.run { api.invia(bozza) } },
    action = FluidActionPreset.Send, state = send.state)
}) { … }

// L'avanzamento e il fallimento, da dentro il lavoro.
download.run {
  for (chunk in chunks) { scrivi(chunk); progress = chunk.fine / totale }
  if (!verificato) fail()
}
```

- **Lo stato** (`FluidActionState`): `Idle`, `Working(progress, paused)`, `Succeeded`, `Failed`, `Cancelled`. È dell'app:
  il tasto non ha logica, quindi rotazione e ricomposizione non lo azzerano.
- **L'esecutore** facoltativo (`rememberFluidActionRunner` in un composable, `FluidActionRunner(viewModelScope, …)` in un
  ViewModel): sotto i 300 ms (`FluidActionDefaults.MinWorking`) si vede solo l'esito; il tasto è spento mentre lavora;
  l'esito resta per la tenuta (`FluidActionHold.Preset`, `For(durata)`, `UntilReset`); dopo la ricreazione torna col
  tempo che gli restava.
- **I preset** (`FluidActionPreset`): `Send`, `Save`, `Copy`, `Download`, `Upload`, `Favorite` e `favorite(selected)`;
  **su misura** `FluidActionPreset.custom(idle, success, failure, words, working, successHold, failureHold, showsWork,
  percentInRing)`, con lo scambio sfocato di R7 al posto del glifo.
- **La pausa** è dell'app: `FluidActionState.Working(progress, paused = true)` ferma la percentuale e tiene il tasto spento.
  Con l'esecutore, si mette sopra il suo stato (la scena della galleria lo fa così).
- **Interrompere il lavoro (R39 · FY-68).** `FluidActionButton(…, onCancel = { runner.cancel() })` (in coda, di serie `null`): in
  `Working` col lavoro **visibile** (l'anello c'e': non sotto i 300 ms) il tasto resta toccabile, al posto di icona e percentuale
  mostra il segno di stop (un quadratino di vetro arrotondato dentro l'anello, che continua a girare o a riempirsi) e il tocco
  chiama `onCancel`. TalkBack dice ancora «in corso» e aggiunge l'azione **«Interrompi»** («Stop» in inglese: la parola e'
  `FluidActionLabels.stop`, mai in `FluidLabels`). Senza `onCancel` e' com'era: spento mentre lavora. Restano spenti anche col
  lavoro appena partito (un doppio tocco non annulla subito) e nei preset che non mostrano il lavoro (`Copy`, `Favorite`).
  Sullo scaricamento e sul caricamento la percentuale a vista lascia il posto allo stop (TalkBack la dice sempre). Il tasto a goccia
  (`FluidDropletActionButton`) non ha ancora `onCancel`.
- **Le parole** per TalkBack: `LocalFluidActionLabels` (`FluidActionLabels`, `FluidActionWords`), di serie nella **lingua dell'app**
  (italiano o inglese, vedi [regole](../regole.md)); un'app con altre lingue le da' lei: `CompositionLocalProvider(LocalFluidActionLabels
  provides miePerLaLingua) { … }`, con `FluidActionLabels(send = FluidActionWords("Envoyer", …), stop = "Arrêter", …)`.

**Le scelte di Alessio.**
- I preset della prima versione: invia, salva, copia, scarica/carica, preferito (11 novembre).
- L'esito negativo fa tremare solo il contenuto, con la tinta d'errore dentro il vetro (21 novembre).
- Il lavoro dei preset senza un gesto proprio (Salva, Carica) è un anello sottile attorno all'icona, dentro il vetro.
- «Salva» riuscito: solo la spunta a taglia d'icona, niente disco pieno; il tasto resta di vetro (dopo i video).
- La spunta entra mentre l'icona esce, senza un attimo di vetro vuoto fra le due (22 novembre, sulle riprese di F6B.12).

**Cosa fa da solo l'engine.** I glifi animati, le varianti per il movimento ridotto (l'esito è un cambio d'icona senza
moto), la larghezza fissa (la più larga fra gli stati: il vetro non respira e i vicini non saltano), l'area viva che
dice «Invio in corso…», «Inviato», «Invio non riuscito», l'aptica di un evento per momento. Anello e percentuale sono
contenuto: non ricatturano il vetro.

**Cosa resta all'app.** Il lavoro vero e cosa vuol dire «riuscito»; la pausa e la ripresa di un trasferimento; il
preferito vero (`selected`); un lavoro che deve sopravvivere alla rotazione va in un ViewModel.

**In galleria**: `--es dynamic.scene tasti`. In alto «Invia» nella barra del compositore di Mail; sotto i sei preset e
«Sincronizza» su misura; i chip «Riesce», «Non riesce» e «Lavoro breve» scelgono come finisce il lavoro; «Pausa» e
«Annulla» comandano lo scaricamento. La scena è `sample/…/dynamic/ActionButtonScenes.kt`.

## «Invia» e il contatore «Annulla»

**Cosa fa.** Dopo l'invio la pagina del compositore si chiude, e **un tasto della pagina sotto diventa «Annulla»**: lo
stesso vetro, con la stessa identità, si riempie da un capo all'altro col tempo che resta. A tempo scaduto il contatore
sparisce e il tasto torna com'era. «Annulla» riapre la bozza.

**Quando usarlo.** Ogni azione che si può ancora ritirare per qualche secondo: l'invio di una mail, un'archiviazione in
blocco. È il riscontro di serie dell'engine per «Annulla invio».

**L'API.**

```kotlin
var startedAt by rememberSaveable { mutableLongStateOf(-1L) }            // la finestra è dell'app
val timing = remember(startedAt) { if (startedAt < 0) null else FluidNotificationCountdown(8_000, startedAt) }
val countdown = timing?.let { rememberFluidUndoCountdownState(it) }
FluidScreen(title = "Posta in arrivo", toolbar = {
  primary("nuova", FluidIcons.Add, "Nuova mail", onClick = scrivi,
    undo = countdown?.let { FluidUndoCountdown(it, onUndo = { riapriBozza() }, accessibilityLabel = "Annulla invio") })
}) { … }
```

- `FluidUndoCountdownState(timing)` dice se la finestra è aperta (`isActive`) e accetta **un solo** annullamento
  (`undo`); `rememberFluidUndoCountdownState` ne salva il consumo.
- `FluidUndoCountdown(state, onUndo, label, accessibilityLabel, remainingLabel)` è la faccia: sta su `button`, `primary`,
  `FluidCapsuleAction` e `FluidActionButton` (`undo = …`).
- `undoCountdown(id, countdown)` è un tasto **temporaneo** col suo vetro, che alla fine esce con la lente del piano: un
  «Annulla» che prima non c'era (la scena della posta lo usa per l'archiviazione in blocco).

**Le scelte di Alessio** (dopo i video di F6B.4, 21 novembre): niente avviso grande di serie, «troppo invasivo». Dopo
l'invio la pagina si chiude (lo fa l'app); **quale tasto** diventa «Annulla» lo decide l'app (in Pampa Mail sarà «Nuova
mail»); a tempo scaduto il contatore sparisce e basta; «Annulla» riapre il compositore e l'app decide come (una pagina che
entra normale, di serie, oppure il tasto che diventa la pagina).

**Cosa fa da solo l'engine.** Il riempimento (letto nel disegno, a secondi interi col movimento ridotto), lo scambio
sfocato fra le due facce, la larghezza misurata per faccia, l'area viva che dice «Annulla invio, 6 secondi», il tocco
preso una volta sola sul thread UI, la scadenza seguita da sé. La sorgente del tasto
(`rememberFluidToolbarTransitionSource(id)`) resta la stessa anche mentre il tasto dice «Annulla».

**Cosa resta all'app.** L'operazione e la sua scadenza vera (l'istante di partenza, la durata, sull'orologio monotono),
cosa fa «Annulla», e chiudere la pagina dopo l'invio.

**In galleria**: `--es dynamic.scene invia` (la scena di F6B.4, `sample/…/catalog/NotificationSendDemo.kt`, che si apre
anche dalla voce «Avvisi con azione»); l'archiviazione in blocco di `selezione-posta`.

## L'avviso dal tasto (non di serie)

**Cosa fa.** Un avviso con testo che **nasce dal vetro del tasto** che l'ha pubblicato: la faccia del tasto si spegne
mentre la goccia si raccoglie, la goccia va al punto di posa vicino al tasto (sotto la barra in alto, sopra quella in
basso) e la card si apre attorno a lei col testo sfocato; all'uscita torna nel tasto se c'è ancora, altrimenti scivola via
come le notifiche di sempre. Il preset con «Annulla» ha attorno ad «Annulla» un anello che si svuota.

**Quando usarlo.** Quando l'app vuole davvero un avviso con testo legato a un tasto: un esito da spiegare in una frase
(«Eliminazione non riuscita: la conversazione è condivisa»). Per «Annulla invio» **no**: lì c'è il contatore nel tasto.

**L'API.** È `FluidNotification` con la sorgente in coda (`source`), più tre preset:

```kotlin
val host = LocalFluidNotificationHostState.current
val archive = rememberFluidToolbarTransitionSource("archivia")          // il tasto «archivia» della barra di questa pagina
scope.launch {
  host?.show(FluidNotification.undo("Conversazione archiviata", seconds = 5, onUndo = ripristina,
    source = archive, group = "posta"))
}
// Anche: FluidNotification.result(success = false, "Eliminazione non riuscita", source = …)
//        FluidNotification.reminder(FluidNotificationAction("Apri") { … }, "Bozza salvata", source = …)
```

Il riquadro e la forma della sorgente si leggono **quando si pubblica**: l'avviso nasce da lì anche se la pagina si è già
chiusa. Dettagli in [notifiche.md](notifiche.md), «L'avviso che nasce dal tasto».

**Le scelte di Alessio.** Posa vicino al tasto; il conto alla rovescia di «Annulla» è un anello che si svuota (21
novembre); non di serie per «Invia» (dopo i video).

**Cosa fa da solo l'engine.** Il viaggio in tre tempi (raccolta, viaggio, posa) con le curve del popover di F5B.1, il
ritorno nel tasto o l'uscita di sempre, l'anello attorno ad «Annulla».

**Cosa resta all'app.** La scadenza vera dell'operazione (l'anello non la decide), il testo, e montare l'host alla radice.

**In galleria**: `--es dynamic.scene avviso` (Mail: «Archivia» con «Annulla», «Segna come non letta» ed «Elimina» con un
esito positivo e uno negativo). La scena è `sample/…/dynamic/NoticeFromButtonScene.kt`.

## Un elemento che diventa pagina

**Cosa fa.** Un mini lettore, una miniatura, una pillola o un tasto della barra **diventa la pagina**, e la pagina torna
dentro di lui: la sagoma continua fra la sorgente e la pagina sulla molla di Apple (0,355 s nei due versi), il dito apre
e chiude e si inverte in ogni punto, l'elemento condiviso (la copertina, la foto) viaggia sul suo riquadro, i comandi
d'arrivo salgono per ultimi (dopo il 70% della corsa). La pagina aperta è una **rotta vera**: back, collegamenti,
ripristino dopo la morte del processo.

**Quando usarlo.** Quando l'elemento e la pagina sono la stessa cosa vista più grande: il brano e «In riproduzione», la
foto e il visore, la località e la scelta delle località, «Scrivi» e il compositore.

**L'API** (tutta in [pagine.md](pagine.md), «Un elemento che diventa pagina»):

```kotlin
Row(Modifier.fluidZoomSource("mini", ns, FluidZoomStyle.Rise, FluidCapsuleShape) { nav.navigate("lettore") }) { … }
composable("lettore", zoomSource = { FluidTransitionSource("mini", ns) }, zoom = FluidZoomStyle.Rise) { … }
composable("scrivi", zoom = FluidZoomStyle.fromToolbar("scrivi")) { Compositore() }
```

I preset (`FluidZoomStyle`): `Zoom` (card o miniatura, con `fluidSharedElement`), `Rise` (accessorio in basso, guidato dal
dito), `Grow` / `grow(tint, optics)` («Cresce»: una pillola di vetro, con `FluidGrowingPagePill` e `fluidZoomOpen`),
`fromToolbar(id)` (un tasto della barra).

**Le scelte di Alessio.** La versione completa (11 novembre); «Cresce»: vetro per tutta la corsa, opaca solo all'arrivo,
sfondo che si sfoca e si scurisce in modo progressivo, e lo stesso col dito (21 novembre); gli angoli restano arrotondati
col raggio di un foglio fino all'arrivo e si squadrano per ultimi (dopo i video). Niente migrazione delle app: i casi sono
scene della galleria.

**Cosa fa da solo l'engine.** Il viaggio, il dito, l'elemento condiviso, «Cresce», la sorgente consumata e il ripiego
senza salti, la rotta vera, il pannello del tablet.

**Cosa resta all'app.** Marcare la sorgente (fuori dalla barra) e l'immagine condivisa, e mettere sorgente e destinazione
in un grafo annidato perché un collegamento ricostruisca la pagina sotto.

**In galleria**: `--es dynamic.scene elemento` (le quattro scene di F6B.5c: il mini lettore di Fluidify, la griglia di
Gallery, la pillola di Weather, «Scrivi» di Mail), `sample/…/dynamic/ElementToPage.kt` ed `ElementToPageScenes.kt`.

## Il campo: i preset d'uso

**Cosa fa.** Il campo della barra (la lente che diventa campo, F4B.2) ha cinque **preset**, costruttori di
`FluidSearchSpec`: ognuno sceglie l'icona, il segnaposto, il tasto a destra (cancella o «Invia»), che cosa fa l'invio
(chiude o resta aperto) e se il testo va a capo. In alto, il campo che **resta in cima** (`StayAtTop`) inghiotte la riga:
i tasti accanto si sfocano subito (a 100 ms sono sotto il 6%), i loro vetri confluiscono nel vetro del campo, e alla
chiusura rinascono da lui col viaggio inverso.

**Quando usarlo.** Ogni campo che non è della pagina ma dell'interfaccia: la ricerca, il messaggio di una chat, una nota
veloce, la domanda all'assistente, «trova» (sotto).

**L'API.**

```kotlin
FluidScreen(title = "Posta in arrivo", search = FluidSearchSpec.search(query, { query = it }, prompt = "Cerca nella posta",
  placement = FluidSearchPlacement.TopBar, behavior = FluidSearchBehavior.CollapseToButton,
  expansion = FluidSearchExpansion.StayAtTop)) { … }

FluidScreen(title = "Anna", search = FluidSearchSpec.message(text, { text = it }, onSend = { invia(text); text = "" })) { … }
```

| preset | scopo | icona | tasto a destra | tastiera | invio | righe |
|---|---|---|---|---|---|---|
| `search` | Search | lente | cancella + X | Cerca | `onSearch`, **chiude** (la parola resta) | 1 |
| `message` | Input | fumetti | X → **Invia** con del testo | Invia | `onSend`, **resta aperto**; a testo vuoto niente | 5, va a capo |
| `note` | Input | matita | cancella + X | Fine | `onDone`, **chiude** | 4, va a capo |
| `assistant` | Input | scintilla | X → **Invia** con del testo | Invia | `onAsk`, **resta aperto** | 6, va a capo |
| `findInPage` | Search | lente | cancella + «3/12» ↑ ↓ + X | Cerca | risultato **successivo**, resta aperto | 1 |

I campi in coda a `FluidSearchSpec` (F6B.6), tutti con un valore di serie che rifà il campo di prima: `navigation`,
`onSubmit` (`FluidSearchSubmit.Close` o `StayOpen`; `null` è la regola di prima), `maxLines`, `icon`, `trailing`
(`FluidSearchTrailing`), `showsAtRest`.

**Le parole** (F8.52). Il segnaposto di un preset senza `prompt` e i nomi per TalkBack vengono da
`FluidLabels.search` (`FluidSearchLabels`): di serie nella lingua del telefono (F8.53), in inglese «Search», «Message», «Note»,
«Ask the assistant», «Find on Page»); un `prompt` dell'app vince. `spec.prompt` di un preset resta la parola italiana per
chi lo legge: la traduce chi disegna il campo. Fuori da una composizione (`findInText`) le parole si passano:
`labels = LocalFluidLabels.current.search`.

**Le scelte di Alessio.** Dove sta il campo lo decide **l'app, pagina per pagina** (`expansion = StayAtTop` o
`AboveKeyboard`); i tasti inglobati si sfocano, rientrano nel campo e tornano alla chiusura (11 novembre). **«Tasti più
grandi»** (23 novembre, F6B.8b): i comandi dentro il campo (le frecce, la X, il «+», la dettatura, «Invia», lo stop) sono da
**44 dp** a vista (le icone da 26, il disco di «Invia» da 40 nel posto da 44), «Cancella» da **36** (il cerchio da 22), e il
campo aperto è alto **48 dp** (prima 40): ogni comando ha il bersaglio da 48 dp, disgiunto dai vicini (dove si
toccherebbero lo spazio si divide), tutto dentro il vetro. La lente a riposo e i tasti della barra restano da 46 col
bersaglio da 48.

**Cosa fa da solo l'engine.** Il viaggio della lente da 46 dp nel campo da 48, i vicini che rientrano e tornano, la salita sopra la tastiera, il segnaposto che lascia subito il posto al testo (mai due scritte nello
stesso posto), l'invio che chiude o resta aperto, lo stato salvato.

**Cosa resta all'app.** Il testo (`query`, `onQueryChange`), cosa fa l'invio, e l'apertura se la vuole tenere lei
(`active` e `onActiveChange` insieme).

**In galleria**: `--es dynamic.scene campo` (Mail: la ricerca in alto che inghiotte «Scrivi» e l'account, il titolo che
sceglie l'account; una lista sceglie il preset). La scena è `sample/…/dynamic/FieldScenes.kt`.

## «Trova nella pagina»

**Cosa fa.** Un modo del campo: a riposo **non c'è**; aperto nasce per lente in fondo, sale sopra la tastiera, mostra
«3/12» con le frecce (un'area viva per TalkBack, «3 di 12») e **non tocca la barra in alto**. L'invio passa al risultato
successivo e il campo resta aperto. Se la tastiera scende resta in fondo, come in Apple; si chiude con la X o con
indietro.

**Quando usarlo.** Una pagina lunga di testo in cui si cerca una parola: una trascrizione, un documento, una mail lunga.

**L'API.**

```kotlin
val find = rememberFluidFindState(trascrizione)               // String o AnnotatedString; senza maiuscole né accenti
var finding by rememberSaveable { mutableStateOf(false) }
var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
FluidScreen(title = "Riunione", toolbar = { button("trova", FluidIcons.Search, "Trova", onClick = { finding = true }) },
  search = FluidSearchSpec.findInPage(find.query, find::onQueryChange, find.navigation, finding, { finding = it })) {
  item { Text(find.highlight(FluidFindDefaults.highlights()), onTextLayout = { layout = it }) }
}
LaunchedEffect(find.scrollRequest) { find.scrollRequest?.let { request -> layout?.let { scorriA(request.boundsIn(it).top) } } }
```

`FluidFindState`: `matches`, `total`, `current`, `currentRange`, `next()`, `previous()`, `highlight(…)` e
`scrollRequest` (cambia a ogni cambio dell'occorrenza corrente). Le app con contenuti complessi contano da sé le occorrenze
e passano una `FluidSearchNavigation`.

**Le scelte di Alessio.** «Ci sta sì»: un modo del campo, non un componente a sé (11 novembre).

**Cosa fa da solo l'engine.** La nascita senza predecessore (il contenuto entra da 0,75, R7 A6), la salita con la
tastiera, il contatore e le frecce, l'area viva, la barra in alto ferma (i suoi fissati non vanno in «Altro»).

**Cosa resta all'app.** Portare in vista l'occorrenza corrente (lo scorrimento è suo: `scrollRequest` dice dove).

**In galleria**: `--es dynamic.scene trova` (Notes: una trascrizione). Il banco: la traccia `trova-sopra-tastiera`.

## Il composer dentro il campo

**Cosa fa.** Il campo con più righe (`message`, `note`, `assistant`) **cresce di riga in riga** fino a `maxLines`, poi il
testo scorre dentro. È un pannello che cresce: il **bordo basso resta sopra la tastiera** e sale quello alto. I campi dei
messaggi (`message`, `assistant`) hanno il vetro a **8 dp** dalla tastiera (F9.16c); la nota e la ricerca restano
com'erano. Dentro il
campo ci sono le parti del composer:
- il **vassoio degli allegati** sopra il testo, che cresce verso l'alto e si richiude col bordo basso fermo;
- lo **slot a sinistra** (il «+»);
- `beforeTrailing`, il comando facoltativo di 48 dp prima del tasto finale, anche a campo disteso a riposo.
  Con la bozza chiusa si vede una sola riga. In poco spazio i comandi opzionali si aprono su richiesta
  ([barre.md](barre.md), «Il campo che cresce», R38, P-70);
- il **tasto a destra a stati**, una sagoma sola: il microfono a campo vuoto, «Invia» appena c'è del testo (con l'anello
  del tasto con esito mentre l'invio lavora, poi la spunta), lo stop mentre si detta; le facce si incrociano sfocate;
- la **riga della voce** al posto del testo mentre si ascolta.

**La lista lascia il posto al campo cresciuto** (F6B.13): `FluidScreen` aggiunge in fondo alla lista l'altezza in più del
campo e la quota della tastiera, così a fine scorrimento l'ultima riga si legge sopra il vetro del campo, con e senza
tastiera. Lo spazio si legge mentre la lista si misura: la crescita e la tastiera non ricompongono la pagina. Vale per
ogni campo che occupa il fondo (in basso, o aperto sopra la tastiera); un campo a riposo che si ritira con la barra porta
via anche questo spazio. Conta solo la parte di tastiera che copre davvero la schermata: non quella già tolta da un
`imePadding()` attorno a `FluidScreen`, né quella che Android ha scavalcato spostando in su la finestra (`adjustPan`, il
modo di serie di un'Activity che non dichiara `windowSoftInputMode`).

**Quando usarlo.** Una chat (Messaggi, Mail), una risposta veloce, la domanda all'assistente.

**L'API.**

```kotlin
val send = rememberFluidActionRunner(FluidActionPreset.Send)
FluidScreen(title = "Anna", search = FluidSearchSpec.message(text, { text = it },
  onSend = { val t = text; text = ""; send.run { api.invia(t) } },
  composer = FluidComposerSlots(
    leading = { FluidCapsuleAction(FluidIcons.Add, "Aggiungi un allegato", onClick = scegli, size = FluidSearchFieldDefaults.ActionSize) },
    attachments = if (allegati.isEmpty()) null else { { Row(Modifier.fluidComposerTrayScroll(rememberScrollState())) { Allegati(allegati) } } },
    trailing = if (detta) FluidSearchTrailing.stop(onStop = fermaDettatura)
      else FluidSearchTrailing.voice(onVoice = detta, sending = send.state),
    voiceLine = if (detta) { { FluidComposerVoiceLine(parziale, false, { livello }, onTap = fermaDettatura) } } else null,
  ))) { items(messaggi) { … } }
```

`FluidSearchTrailing` è una classe (non un enum, 3.11): `Clear` e `Send` come prima, più `send(sending)`,
`voice(onVoice, sending)` e `stop(onStop, label, icon)`. Il composer nuovo dell'assistente, con l'alone, è
`fluidAssistantField(…)` di engine-ai-ui: [../moduli/ai-ui-chat.md](../moduli/ai-ui-chat.md), «Il composer dentro il campo».

**Le scelte di Alessio.** «Ne costruiamo uno nuovo sui nuovi componenti aggiornati, sempre reso un po' speciale (tipo
campo di testo con alone attorno)» (21 novembre): il campo dell'engine ospita le parti, engine-ai-ui costruisce su di lui il
composer dell'assistente con l'alone; `FluidComposer` di prima resta com'è. «L'alone deve essere animato» (22 novembre).

**Cosa fa da solo l'engine.** La crescita con la molla del cromo e il piano che la segue **senza viaggio**
(`FluidGlassAnimation.None`); il vetro che sborda dalla riga (i vicini e il bersaglio da 48 dp non si spostano); il
vassoio; lo scambio sfocato delle facce del tasto; **niente doppio invio** (a testo vuoto niente, con l'invio che lavora
niente, e per 345 ms dopo un invio né lo stesso testo né un tocco sul tasto che cambia faccia); la riga della voce; il
margine della lista (sopra).

**Cosa resta all'app.** Gli allegati veri (i launcher, le miniature), la dettatura vera, cosa fa l'invio, e la chat.

**La geometria (F8.34, dopo la prova di Alessio del 29/11 sul Tab S9).** Su una riga il campo è una capsula vera e
quando cresce tiene i suoi angoli (26 dp); il centro della riga del testo, del cursore, del «+» e del tasto a destra stanno
sulla stessa linea, anche sull'ultima di più righe; «+» e tasto a destra a 4 dp dal bordo, concentrici alla capsula; il
vassoio ha lo stesso margine sopra e ai lati (16 dp con gli allegati, raggio 10). **La fila degli allegati che scorre**
(`Modifier.fluidComposerTrayScroll`, F8.34b) arriva fino al bordo curvo del vetro e ci sparisce dietro, come in Messaggi;
da ferma tiene il margine alle due estremità, contato da quello che si vede: anche l'ultima foto sta a 16 dp, perché il
vuoto della sua X entra nel margine (F8.34c). I numeri e il perché in [barre.md](barre.md), «Il campo che cresce». Prove
sui pixel: `F8p34ComposerFieldPixelsTest`, `F8p34bTrayEdgeTest` e `F8p34cTrayEndsTest` (sample).

**In galleria**: `--es dynamic.scene messaggio` (Messaggi e Mail: le righe, il vassoio, il tasto a stati, la lista che
resta sopra il campo) e `assistente` (PampAI: l'alone, i chip, le pillole, la voce; mentre risponde, la pillola di
attività). Le scene sono in `sample/…/dynamic/ComposerScenes.kt`.

## Filtri e suggerimenti a pillole

**Cosa fa.** Una **fila di pillole dichiarata** (`FluidFilterChips`), a scelta singola o multipla, che si usa sotto il
campo (nello slot `suggestions`), nel pannello dei suggerimenti o nella pagina. **Quando non ci sta nella larghezza**,
testo grande compreso, le pillole che non ci stanno si raccolgono in **un** tasto di vetro «Filtri · 2» (il numero conta
le accese che contiene): il menu nasce dal suo vetro **come dal gruppo della barra** (F5A.2), con le stesse voci a
interruttore che lasciano il menu aperto. Un'etichetta non si tronca mai. Una pillola a più valori («Periodo»: 7 giorni,
30 giorni, Altro) si apre nei suoi valori dal suo vetro. I **suggerimenti** (`FluidSearchSuggestions`) sono una lista
sola per pertinenza, coi recenti che si tolgono dalla ✕, e mai «Nessun risultato» prima del primo carattere.

**Quando usarlo.** Ogni ricerca con dei filtri (Transit, Mail, Foto); una fila di ambiti esclusivi; i recenti.

**L'API.**

```kotlin
var filtri by rememberSaveable(stateSaver = FluidFilterSelection.Saver) { mutableStateOf(FluidFilterSelection.of("aperti")) }
FluidScreen(title = "Fermate", search = FluidSearchSpec.search(query, { query = it }, suggestions = {
  Column {
    FluidFilterChips(listOf(FluidFilter("aperti", "Aperti ora", priority = FluidToolbarPriority.High),
      FluidFilter("metro", "Metro", priority = FluidToolbarPriority.Low), FluidFilterPresets.lastDays()),
      filtri, { filtri = it })
    FluidSearchSuggestions(query, suggerimenti, onSuggestionClick = apri, onRemoveRecent = togli)
  }
})) { … }
```

I preset (`FluidFilterPresets`): `scopes` (ambiti, esclusivi), `choices` (scelta multipla), `range` e `lastDays`
(intervalli), `recent`, `nearby`, `popular`, `nearbyAndPopular`. Le parole: `FluidFilterLabels`, che di serie vengono da
`FluidLabels.filters` (F8.52; di serie nella lingua del telefono, F8.53); un `LocalFluidFilterLabels` dato dall'app vince.
Le etichette di `lastDays` (F8.53: di serie nella lingua del processo, col nome `FluidFilterLabels.period` e la voce
`otherPeriod`) sono `FluidFilterPresets.daysLabel` («1 giorno», «7 giorni»); in inglese
`dayLabel = FluidFilterPresets::englishDaysLabel` («1 day», «7 days»). Prima di F8.35c con 1 diceva «1 giorni».

**Le scelte di Alessio.** La fila che diventa menu è un **comportamento di serie** dei filtri, non un componente: quando
non ci sta nella larghezza, testo grande compreso (21 novembre). Il menu nasce come dal gruppo della barra, non dal
tasto singolo (22 novembre, dopo i video).

**Cosa fa da solo l'engine.** La misura delle pillole al testo di adesso, la priorità di chi esce (prima le `Low`, poi
dalla coda), il tasto «Filtri · N», il menu dal vetro, la pillola a più valori, l'ordine dei suggerimenti, la ✕ dei recenti
(48 dp, e la stessa azione per TalkBack sulla riga).

**Cosa resta all'app.** I filtri e cosa vogliono dire, la pertinenza dei suggerimenti, i recenti veri.

**La pillola che diventa gettone** dentro il campo della ricerca è la sezione dopo, «I gettoni nel campo della ricerca»
(F6B.8b).

**In galleria**: `--es dynamic.scene filtri` (Transit: la fila sotto il campo, «Periodo», i recenti; le linee nella
pagina; con `--es gallery.text 2.0` la fila diventa «Filtri · N»). La scena è in `sample/…/dynamic/FilterScenes.kt`.

## I gettoni nel campo della ricerca

**Cosa fa.** I **gettoni** stanno dentro il campo della ricerca, prima del testo, e il testo scorre dopo di loro: è
`searchable(text:tokens:suggestedTokens:)` di SwiftUI. I **gettoni suggeriti** sono una fila di pillole di vetro accanto al
campo aperto (sopra il campo in basso, sotto quello in alto). La pillola scelta **diventa gettone con un viaggio vero**: il
suo vetro vola dentro il campo, si fa piccolo e diventa il gettone tinto d'accento, mentre il suo posto nella fila si
richiude; il gettone tolto rifà il viaggio al contrario e torna pillola nel posto che la fila gli riapre (l'ordine dichiarato,
non in fondo). In nessun fotogramma si leggono insieme la pillola e il gettone: sono un disegno solo che cambia forma, e la
scritta è la stessa (cambia solo l'inchiostro).

Un gettone si toglie **toccandolo**, o col tasto **«cancella» a testo vuoto** come in `UISearchTextField`: il primo colpo lo
**sceglie** (si inverte, e TalkBack lo dice), il secondo lo toglie. Sul telefono a 360 dp tre nomi corti e il testo stanno
nel campo vuoto; quando i gettoni non ci stanno con un po' di testo (64 dp), **i primi si raccolgono in «+N»** (come il campo
«A:» di Mail) e l'ultimo arrivato resta in vista; TalkBack ha un'azione per toglierne ognuno. Un gettone che l'app aggiunge
senza pillola (da un suggerimento, da sé) nasce sfocato al suo posto (R7), e uno tolto che non è nella fila esce sfocato.

**Quando usarlo.** Una ricerca che restringe per categorie: «da: persona» in Mail, i tipi di Foto, le linee di Transit.
Per filtri che non entrano nel campo (interruttori, periodi) restano le pillole di «Filtri e suggerimenti» sopra.

**L'API.**

```kotlin
var gettoni by rememberSaveable(stateSaver = …) { mutableStateOf(emptyList<FluidToken>()) }
val persone = FluidFilterPresets.tokens(listOf(FluidFilterValue("anna", "Anna"), FluidFilterValue("luca", "Luca")))
FluidScreen(title = "Posta", search = FluidSearchSpec.search(query, { query = it }, prompt = "Cerca nella posta",
  tokens = gettoni, onTokensChange = { gettoni = it }, filters = persone)) {
  items(posta.filter { m -> gettoni.isEmpty() || gettoni.any { it.label == m.da } }) { … }
}
```

I campi in coda a `FluidSearchSpec` (F6B.8b): `tokens` (i gettoni, dell'app come `query`), `onTokensChange` (i gettoni
nuovi: una pillola scelta in fondo, un gettone tolto), `filters` (i gettoni suggeriti, un `FluidFilterSet`; in `Single` un
gettone della fila prende il posto dell'altro). `FluidSearchSpec.search(…)` li prende per nome. Il preset **Gettoni** è
`FluidFilterPresets.tokens(values, label, icon, mode)`: una pillola per valore, con l'id e l'etichetta del valore (di serie
senza simbolo, perché tre gettoni stiano sul telefono). Il gettone è `FluidToken(id, label)`. Le parole per TalkBack sono in
`FluidSearchLabels` (`tokenRemove`, `tokenSelected`, `tokensGathered`).

**Le scelte.** Alessio non ha scelto niente per il viaggio (la riga «pillola → gettone» del piano è **a occhio**); le ho
fatte io il 23 novembre seguendo Apple e il piano, e sono nel rapporto di F6B.8b:
- il viaggio sta sulla curva del campo che si apre (334 ms, `CubicBezier(.38, 0, .35, 1)`, F4B.2): la pillola entra nel
  campo nel tempo in cui il campo si apre;
- il vetro svanisce fra il 35% e l'80% del viaggio mentre entra la tinta (al ritorno fra il 20% e il 65%): prima è tutto
  vetro, dopo tutto gettone;
- il gettone è la capsula d'accento alta 28 dp nel campo (da 52 dalla F6B.15; il `tokenBackgroundColor` di iOS è la tinta del campo),
  scelto si inverte; mai più stretto di 48 dp;
- il «cancella» a testo vuoto sceglie e poi toglie (`UISearchTextField`), il tocco toglie subito;
- a campo chiuso o col movimento ridotto il cambio è di colpo; i gettoni a riposo si vedono nel campo ma non si toccano.

**Cosa fa da solo l'engine.** La fila che si richiude e si riapre, il viaggio (che insegue il campo se la tastiera lo
sposta, e si inverte a metà), il gettone e il suo bersaglio da 48 dp, il «cancella» a testo vuoto (anche quello della
tastiera, che a testo vuoto non manda niente: il campo tiene un carattere di guardia, come `FluidTokenField`), «+N», la
nascita e l'uscita sfocate, i gettoni che escono col campo che si chiude.

**Cosa resta all'app.** I gettoni (`tokens`, `onTokensChange`), che cosa vogliono dire per la ricerca, e i gettoni
suggeriti.

**Negli altri campi (F6B.15).** Scelta di Alessio del 23 novembre 2026, pomeriggio: «i gettoni anche negli altri campi».
Il **campo sotto il titolo** (`FluidSearchSpec(placement = FluidSearchPlacement.Principal, …)`, gli stessi `tokens`,
`onTokensChange` e `filters`) e **`FluidSearchField` nella pagina** (tre parametri in coda: `tokens`, `onTokensChange`,
`filters`) hanno lo stesso modello e lo stesso viaggio: la fila delle pillole sta **sotto** il campo ed entra col campo che si
apre; la pillola scelta vola nel campo e diventa gettone, il gettone tolto torna pillola al suo posto, il «cancella» a testo
vuoto sceglie e poi toglie. Senza gettoni né `filters`, `FluidSearchField` è quello di prima, nodo per nodo.

```kotlin
FluidSearchField(query, { query = it }, placeholder = "Cerca nelle note",
  tokens = etichette, onTokensChange = { etichette = it },
  filters = FluidFilterPresets.tokens(listOf(FluidFilterValue("casa", "Casa"), FluidFilterValue("idee", "Idee"))))
```

**Le misure dopo le riprese del 23 novembre (F6B.15).** Il campo aperto è alto **52 dp** e il gettone (28 dp) ci sta con 12 dp
d'aria sopra e sotto; la fila delle pillole sta a 8 dp dal vetro del campo (che nella riga in alto da 46 esce di 3 dp sopra e
sotto). Col campo in alto (il tablet) la lista lascia libera la fila, che prima copriva l'intestazione della lista.

**In galleria**: `--es dynamic.scene gettoni` (Mail, «da: persona»: la ricerca in basso sul telefono, le persone sopra il
campo), `gettoni-titolo` (la stessa posta col campo sotto il titolo grande) e `gettoni-pagina` (Notes, le etichette con
`FluidSearchField` nella pagina). Il banco: la traccia `pillola-gettone` (e `-scuro`). Le scene sono in
`sample/…/dynamic/FilterScenes.kt` e `TokenFieldScenes.kt`.


## La barra sopra la tastiera

**Cosa fa.** Una barra di comandi **sopra la tastiera**, una per campo: si vede quando l'IME è su e un campo ha il fuoco
(o sempre, se lo si chiede), segue l'altezza della tastiera **fotogramma per fotogramma**, e quando la tastiera arriva in
ritardo (Android dà solo l'altezza finale) la insegue con la molla di F4B.2. Fra due campi **si trasforma** come una barra
in alto che cambia stato: gruppi, priorità, trabocco e scambio sfocato sono quelli della barra dichiarata.

**Quando usarlo.** Un modulo con più campi (passare al successivo e «Fatto»), il compositore di una mail (suggerimenti
dei destinatari, allegati, formattazione), un editor (annulla e ripeti), la ricerca nel testo.

**L'API.**

```kotlin
FluidScreen(title = "Nuova mail", toolbar = {
  keyboard(context = campo, fieldFocused = campo != Nessuno) {          // la chiave di contesto: un cambio è una trasformazione
    when (campo) {
      Destinatari -> suggestions(proposte) { aggiungi(it) }
      Oggetto -> quickActions(onAttach = allega, onPhoto = foto)
      Testo -> { button("b", FluidIcons.FormatBold, "Grassetto", grassetto, selected = acceso); history(puoi, rifai, annulla, ripeti) }
    }
    fieldNavigation(focusManager, keyboardController, hasPrevious = campo != Destinatari, hasNext = campo != Testo)
  }
}) { … }
// Fuori da FluidScreen: FluidKeyboardBar(toolbar = { … }) in un Box che riempie la finestra.
```

I preset, funzioni dello scope: `fieldNavigation` (precedente, successivo, «Fatto», col `FocusManager`), `quickActions`
(allega, foto, dettatura, «Scrivi con Aria»), `suggestions` (con `FluidTokenSuggestion`), `history` (annulla e ripeti),
`findInText` (il contatore di «trova»). La **barra del testo ricco** è un preset con la firma di sempre:
[../moduli/richtext.md](../moduli/richtext.md), «La barra e il tasto «Aa»».

**Le scelte di Alessio.** «Ottima idea, con dei preset e poi la possibilità di crearla su misura» (11 novembre); con la
**tastiera fisica** la barra resta in fondo alla finestra (21 novembre).

**Cosa fa da solo l'engine.** La quota dell'IME letta in misura (nessun fotogramma di ritardo quando la tastiera anima i
suoi inset), il ripiego con la molla, la tastiera flottante o divisa (la barra sul bordo basso della finestra), il back
che chiude tastiera e barra insieme, il campo di «trova» sopra la barra, il velo più pieno sul bordo verso la tastiera
(il vetro non rifrange un'altra finestra).

**Cosa resta all'app.** La chiave di contesto (quale campo ha il fuoco), i comandi veri.

**In galleria**: `--es dynamic.scene tastiera` (Mail «Scrivi»: una barra per campo, «Fatto»; in alto «Invia ▾») e
`testo-ricco` (Notes: la barra del testo ricco). Le scene sono in `sample/…/dynamic/KeyboardBarScenes.kt`; la scena
minima di F6B.9 resta in «Barre (prova)» (`--es toolbar.scene keyboard`).

## La pillola di attività

> **Provvisoria.** F6B.10 è integrata in modo provvisorio: Alessio la deve ancora confermare. Restano aperte due domande:
> **i tempi della card** (oggi quelli del popover dalla sorgente, F5B.1: si legge a ~200 ms e si ferma a ~250, più svelta
> del menu della barra; oppure quelli del menu, F5A.2, per la sola card o per tutti i popover) e **il posto dell'anellino
> sul tablet** (oggi al centro della striscia della barra di stato, dove sul Tab S9 c'è la maniglia della finestra di
> Samsung; oppure un poco a destra del centro, ~44 dp, sempre).

**Cosa fa.** Un lavoro lungo dell'app (una sincronizzazione, un trasferimento, una registrazione, l'assistente che
risponde, un timer) si pubblica **una volta alla radice**, e **ogni barra in alto** lo mostra **al posto del titolo**
finché dura: il titolo esce sfocato sopra il vetro che nasce sul posto, e la scritta della pillola entra sfocata (lo
scambio di R7). Tre forme: **compatta** (l'anello o l'icona, una frase breve, la percentuale o il tempo a cifre tabulari),
**minima** (il solo anello, quando la barra è piena o il centro è occupato) ed **estesa** (al tocco, una card che nasce
dalla pillola, con i dettagli, le altre attività e i comandi). **L'esito**: riuscito, la spunta e un battito, poi esce;
non riuscito, il segno d'errore nella tinta d'errore. A barra ritirata della pillola resta **l'anellino**, piccolo, nella
striscia della barra di stato.

**Quando usarlo.** Ogni lavoro che dura più di qualche secondo e che l'utente deve poter seguire da ogni pagina.

**L'API.**

```kotlin
val attivita = rememberFluidActivityHostState()
FluidActivityHost(attivita) {                                  // alla radice, dentro l'host dei modali (la card è un popover)
  App()
}
attivita.publish(FluidActivity.sync(progress = { avanzamento }, detail = "Posta in arrivo"))
attivita.finish("sync", FluidActivityOutcome.succeeded())      // o failed(…), o HandedOff: l'esito lo dice un altro
// In una pagina: activity(hidden = true) per non mostrarla, activity(placement = Trailing) per tenerla fra i tasti.
```

I preset: `FluidActivity.sync`, `.transfer`, `.recording`, `.assistant`, `.timer`. La coda (`FluidActivityHostState`): chi
prende la pillola è l'attività della card aperta, poi un esito in vista, poi la più importante, a parità la prima
arrivata; le altre sono il contatore («+2»). Con due barre in vista (lista e dettaglio) la pillola è **una sola**, di serie
in quella del dettaglio (`pane`).

**Quanto resta «Fatto» (E-174).** A scheda aperta l'esito resta finché la persona la chiude. Per chiuderla
dall'app si usa `attivita.collapse()`. A scheda chiusa «Fatto» dura 1,6 secondi, l'errore 3,2 secondi. Se la scheda
era aperta, il tempo riparte per intero dalla chiusura. I valori sono interni all'engine, in `FluidActivity.kt`
(`FluidActivityProfile.SuccessHoldMs` e `FailureHoldMs`). L'app può togliere subito l'attività con `attivita.remove(id)`.

**Lasciare liberi i comandi della pagina Trasferimenti.** Se la pagina dichiara la propria barra, scrivere
`toolbar = { activity(hidden = true) }` in `FluidScreen`. La scelta riguarda quella barra. Con due pannelli
la pillola può passare all'altra barra. Se si entra nella pagina da «Apri», la scheda si chiude da sola.
Se si entra per un'altra strada con la scheda ancora aperta, l'app può chiamare `attivita.collapse()`.

La pagina pronta `FluidTransfersPage` dichiara da sé la barra con la pillola fra i tasti (`Trailing`).
Non espone un'opzione per nasconderla. Se l'app vuole sospendere la pillola dei trasferimenti ovunque mentre
mostra quella pagina, può comporre `FluidTransferActivity` alla radice solo fuori dalla pagina. Uscendo dalla
composizione si ritira anche l'eventuale copia pubblicata tramite `mirrorOutside`. I lavori della coda continuano.

**Il tocco fuori dalla card** (F8.101, E-76 di Pampa Archive). La card è un popover parallelo: niente velo, la pagina si
legge e si aggiorna sotto, TalkBack ci arriva. I suoi tasti prendono il dito (F8.95). Di serie il primo gesto fuori dalla
card la chiude **e basta** (`cardOutsideTouch = FluidOutsideTouch.Dismiss`): niente del gesto arriva alla pagina, né il
clic né lo scorrimento, come un popover di iOS; la pagina risponde dal tocco dopo. Indietro la chiude come prima.
`FluidOutsideTouch.PassThrough` rimette il comportamento prima di F8.101: il tocco fuori chiude la card e arriva anche alla
pagina. Le regole stanno in [menu-modali](menu-modali.md), «Modalità e velo».

```kotlin
// Pampa Archive (E-76): con una selezione attiva, il tocco che chiude la card non deve arrivare a «Elimina» nella barra
// sotto. È la serie: basta l'host, e lo schermo che il guscio rimetteva sotto l'host dei modali si toglie.
FluidActivityHost(activities) {
  ArchiveShell()
}

// Un'app che vuole il tocco che passa (una mappa che deve continuare a scorrere sotto la card), come prima di F8.101:
FluidActivityHost(activities, cardOutsideTouch = FluidOutsideTouch.PassThrough) {
  App()
}
```

**Le scelte di Alessio.** Una per l'app, pubblicata alla radice e mostrata da ogni barra; una pagina può nasconderla (21
novembre); **al posto del titolo**, «in quanto già il titolo è dinamico in base alla pagina» (21 novembre); a barra
ritirata «resta come anellino» (22 novembre); con due barre in vista una pillola sola (22 novembre). Dopo i video del
secondo giro: niente entrata da fuori, uscita continua, card nel tema (terzo giro, da confermare).

**Cosa fa da solo l'engine.** La coda e le priorità, le tre forme, la comparsa morbida e l'uscita inversa, l'esito, la
card, l'anellino, la larghezza che cambia solo con la frase, TalkBack (nome, stato, «Mostra i dettagli», l'esito).
L'anello, le cifre e il battito si ridisegnano soltanto: non ricatturano il vetro.

**Cosa resta all'app.** Il lavoro vero, il suo avanzamento, i comandi (pausa, annulla, apri) e quando finisce.

**In galleria**: `--es dynamic.scene attivita` (Mail che sincronizza, con la barra dichiarata: la pillola, la card,
l'esito, l'anellino), `titolo-menu` (la pillola accanto al titolo che è un selettore) e `assistente` (la pillola mentre
l'assistente risponde). Le scene sono in `sample/…/dynamic/ActivityPillScene.kt`, `SplitTitleScenes.kt` e `ComposerScenes.kt`.

### Fuori dall'app (F8.19)

La stessa attività **continua fuori dall'app** come notifica viva: su Android 16 un Live Update (il gettone nella barra di
stato, la barra a tappe, la schermata di blocco), prima una notifica con l'avanzamento. **Si pubblica una volta**, nella
pillola; uscendo diventa la notifica, rientrando la notifica se ne va e torna la pillola. È la Live Activity che continua
nella Dynamic Island (ActivityKit). La notifica la fa `engine-notify` (opt-in, scheda [notify](../moduli/notify.md)); il
ponte sta qui e parla col modello puro di `engine-foundation` (`FluidLiveUpdate`, `FluidLiveUpdateSink`).

```kotlin
// Un host per tutta la vita dell'app (nell'Application o in un ViewModel), così il lavoro continua a pagina chiusa:
activities.mirrorOutside(FluidNotify.get(this).liveUpdates.whenOutside, MainScope())
// Oppure, per un host alla radice dell'attività, dentro la composizione:
FluidActivityHost(activities) {
  FluidActivityOutside(activities, FluidNotify.get(LocalContext.current).liveUpdates.whenOutside)
  App()
}
```

- Ogni `publish`, `finish` e `remove` passa subito; l'avanzamento (una lambda letta dalla pillola quando disegna) fuori lo
  rilegge lo specchio una volta al secondo, **solo mentre l'app è fuori**.
- I comandi della card (Pausa, Annulla) sono i tasti della notifica e chiamano le stesse funzioni.
- L'esito di un'attività finita fuori resta nella notifica per quattro ore; `HandedOff` e `remove` la tolgono.
- `FluidActivity.toLiveUpdate(open)` e `FluidActivityOutcome.toLiveOutcome()` sono la traduzione, se serve a mano.
- Scena: `--es novita.scene attivita-fuori` (la conversione di Universal Converter).
## La capsula della rete (F8.20)

**Cosa fa.** Una capsula di vetro che galleggia sul contenuto e dice **«Offline · 3 modifiche in attesa»**; quando la rete
torna, **«Di nuovo in linea · sincronizzo»**, poi **«Tutto aggiornato»**, e sparisce. Con una rete che non porta a internet
dice «Nessuna connessione a internet». Al tocco nasce dalla capsula un **pannello** (il popover dalla sorgente, come la card
della pillola) con l'ultima sincronizzazione («12 min fa»: solo il tempo, mai «Aggiornato adesso» con le modifiche in
attesa), cosa aspetta e **«Sincronizza ora»**, un tasto con esito spento senza rete.

**Apple.** Nessun componente pubblico: è il comportamento di Mail e di Note su iOS quando manca la rete, sopra
`NWPathMonitor`. La forma e i tempi seguono la pillola di attività; le uscite a tempo sono **a occhio** (25/11/2026):
«Tutto aggiornato» resta 1,6 s, «Di nuovo in linea» senza niente da mandare 2 s, «sincronizzo» al più 10 s
(`FluidConnectionCapsuleDefaults`). I tempi contano dall'inizio della fase (R2): prima ogni modifica mandata faceva ripartire
i 10 s. Fase, istante e pannello aperto resistono alla rotazione.

```kotlin
val online by remember { EngineNetwork.states(context) }.collectAsState(initial = EngineNetwork.current(context))
val status by sync.status.collectAsState()                 // engine-sync: SyncStatus con pending
FluidScreen(
  title = "Note",
  // Nell'overlay della schermata, in basso al centro: il vetro rifrange la pagina (il fondale che l'overlay riceve).
  overlay = { pageGlass ->
    FluidConnectionCapsule(
      online = online.online, status = status, connected = online.connected,
      onSyncNow = { sync.syncAll() },
      backdrop = pageGlass,
      modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
    )
  },
) { /* il contenuto */ }
```

**Sta nell'`overlay` della `FluidScreen`** e prende il suo fondale (F8.20b): cosi' il vetro sfoca quello che passa sotto.
Posata in un `Box` sopra il contenuto non ha un fondale (`currentGlassBackdrop()` li' e' vuoto) e il vetro resterebbe
limpido sopra il testo: allora la capsula e' **piena** (il colore del contenitore alto del tema), come un vetro a cui il tetto
della memoria nega la cattura (F7.18). Il vetro è quello dei pannelli (`fluidGlassPanel`), come `FluidFloatingCapsule`: la
capsula porta una frase, e col vetro dei controlli il testo della pagina sotto restava al limite della lettura. Sul Tab S9
(25/11) il pannello della capsula e la card della pillola lasciavano leggere la pagina nitida sotto un velo: un pannello
davanti che trovava la lettura della memoria vecchia aspettava senza cattura e senza pieno. Ora un pannello davanti va subito
al tetto (F8.20b). Le prove dei pixel (`F8p20GlassPixelsTest`) misurano che sotto il pannello, la card della pillola e la
capsula il testo non si legga, anche col tetto del vetro pieno.

- **Non legge la rete da sé**: `engine-ui` non conosce `engine-net`. `online` viene da `EngineNetwork.states`, che ha già la
  tenuta contro le micro-cadute (2,5 s): la capsula non lampeggia per il cambio dal Wi-Fi ai dati o per una caduta di
  mezzo secondo. Le modifiche in attesa vengono da `SyncStatus.pending` (lo riempie `FluidSync.status`).
- **Vetro dell'engine**: un pezzo di un `FluidGlassContainer`, compare e scompare per lente (`Materialize`); la frase che
  cambia entra sfocata (`FluidGlassContentTransition`: la cambia l'app, non il dito). Il vetro rifrange `backdrop`: quello
  dell'`overlay` della schermata; su una foto in una scena, il `rememberGlassBackdrop` della foto.
- **Ferma non ridisegna**: nessuna scrittura di stato a riposo; gira solo il segno di «sincronizzo».
- **TalkBack**: un tasto con la frase come nome, regione viva educata («Offline» si annuncia da solo, e così ogni cambio di
  fase); una modifica in più in attesa non si riannuncia (R2: la regione viva resta solo finché la frase è quella con cui
  la fase è entrata, e toccata la capsula dice sempre il conteggio di adesso); l'azione «Mostra i dettagli»; bersaglio da
  48 dp (`FluidConnectionCapsuleDefaults.TouchTarget`, R38 · MG-12 come MG-04 su `FluidFastScroller`; la capsula visiva ne è alta 36). Col movimento ridotto la lente e la frase cambiano a dissolvenza.
- **Le macchine**: `FluidConnectionPhase` (`Hidden`, `Offline`, `NoInternet`, `BackOnline`, `Synced`); le parole in
  `FluidConnectionLabels` (italiano, `english()`), da `LocalFluidConnectionLabels`.
- **Serve un host dei modali** alla radice per il pannello, come per ogni popover.

**La pillola che dice «Offline».** `FluidActivity.offline(pending, onSyncNow, onOpen)`: il genere `FluidActivityKind.Offline`
(la nuvola sbarrata, ferma, la meno importante: se c'è un lavoro vero la pillola mostra quello), «Offline» nella pillola, «3
modifiche in attesa» nella card. Per chi vuole lo stato della rete nella barra invece che sopra il contenuto.

**L'indicatore e l'avviso** (`FluidSyncIndicator`, `FluidSyncNotice`) con `OFFLINE` sono grigi e dicono «Offline · 3
modifiche in attesa» ([tema.md](tema.md)). **Gli stati pronti** (`FluidEmptyState(FluidEmptyPreset.Offline)`) senza `online`
leggono le condizioni del telefono, se qualcuno le legge (`EngineConditions.install`), e riprovano da soli al ritorno della
rete, al più ogni 5 s.

**In galleria**: «Elementi nuovi › Offline · 3 modifiche in attesa» (`--es novita.scene rete-capsula`), con la rete simulata
(le reti finte di `engine-net`: in linea, senza rete, Wi-Fi senza internet, VPN con sotto niente, micro-caduta, dal Wi-Fi ai
dati), le note che si scrivono e la sincronizzazione vera in memoria.

## La pagina «Trasferimenti» e la pillola dei trasferimenti (F8.20)

**Cosa fa.** La pagina dei trasferimenti lunghi, come gli elenchi di download di Safari e dell'App Store: «In corso» (anche in
coda, in attesa e in pausa), «Non riusciti», «Completati» (con «Togli i completati»). Ogni riga ha l'icona del verso, il nome,
la barra (attenuata quando è ferma), **«12,4 MB di 48 MB · 2,1 MB/s · ancora 17 s»** e **il tasto che serve adesso**: «Pausa»,
«Riprendi», **«Fallo comunque»** per chi aspetta le condizioni, «Riprova» per chi non è riuscito. Chi aspetta dice il perché
(«Aspetto il Wi-Fi · Rete a consumo»), chi non è riuscito il motivo («Il server non risponde (503)»).

```kotlin
val items by transfers.items.collectAsState()               // engine-transfer, o una coda dell'app
FluidTransfersPage(items, controls = transfers, onBack = { … }, onOpen = { item -> apri(item) })
// alla radice, accanto all'host della pillola: i trasferimenti nella pillola, e l'esito alla fine
FluidTransferActivity(attivita, transfers.overview.collectAsState().value, transfers, onOpen = { vaiAiTrasferimenti() })
```

- Con `openFailed = true` (F8.46), toccare una riga «Non riuscito» chiama `onOpen(item)` e TalkBack offre «Apri».
  Il tasto «Riprova» continua a riprovare il lavoro. Il dettaglio e i suoi comandi, per esempio «Salta questo file»,
  sono dell’app.
- Con `failureAction` (F8.121, E-84 di Pampa Archive), l'app può aggiungere un tasto sulla singola riga «Non riuscito».
  Per una pulizia ferma perché manca l'accesso a una cartella, Archive può mostrare «Dai l’accesso» e aprire il proprio
  percorso per scegliere la cartella e concedere il permesso. L'app decide in base al lavoro e alla causa che conosce,
  e fornisce l'etichetta tradotta. Se restituisce `null`, la riga ha «Riprova» come prima. Quando lo spazio si stringe,
  i due tasti vanno su righe diverse. Con `openFailed = true` (R39 · E-169) «Riprova» e il comando dell'app sono
  anche due pulsanti distinti per TalkBack, ciascuno di almeno 48 × 48 dp, con l'etichetta intera. Il testo della
  riga apre il dettaglio se c'è `onOpen`. Il menu delle azioni della riga conserva una voce per comando.
  Con `openFailed = false` (di serie) restano le azioni della riga. Anche «Pausa» e «Riprendi» si trovano
  fra le azioni della rispettiva riga (E-173).

  ```kotlin
  FluidTransfersPage(
    items = items,
    controls = ops.transfers.controls,
    failureAction = { item ->
      if (item.id in pulizieSenzaAccesso) {
        FluidTransferFailureAction(testoDaiAccesso) { apriAccessoAllaCartella(item.id) }
      } else {
        null
      }
    },
    openFailed = true,
    onOpen = { item -> apriFoglioDelLavoro(item.id) },
  )
  ```

- Con `waitingAction` (R39 · E-143, Pampa Archive), l'app può dare un'azione anche alla riga **«In attesa»**. È un'altra
  firma di `FluidTransfersPage`, in cui `waitingAction` è il terzo parametro e **non ha un valore di serie** (le firme di prima
  restano come sono; un `{ null }` di serie in coda avrebbe preso il posto della lambda finale di chi scrive
  `FluidTransfersPage(items, controls) { item -> apri(item) }`). Ha la forma di `failureAction`
  (`(FluidTransferItem) -> FluidTransferAppAction?`); `FluidTransferAppAction` è un altro nome di `FluidTransferFailureAction`:
  la stessa classe, l'etichetta tradotta e il comando dell'app. Una conversione ferma in attesa dei motori deve dire
  «Scarica…» e aprire una domanda dell'app (motore, peso, dati mobili), non forzare: se l'app restituisce un'azione,
  **prende il posto di «Fallo comunque»** in quella riga, e il tocco chiama il suo `onClick` e **mai** `controls.force`.
  TalkBack legge la sua etichetta al posto di «Fallo comunque» (con «Annulla» come prima), e un'etichetta lunga va a capo.
  Se la funzione restituisce `null` per una riga, quella riga è quella di sempre. Se la riga non si può forzare
  (`FluidTransferItem.canForce` falso: ha «Pausa» o «Annulla» e non «Fallo comunque»), l'azione dell'app non toglie niente e
  si **aggiunge** accanto al tasto. La domanda si fa solo per le righe «In attesa»; `failureAction` (di serie `{ null }`) solo
  per quelle «Non riuscito». Prove: `R39E143WaitingActionUiTest` (galleria), `R39ISignaturesTest`.

  ```kotlin
  FluidTransfersPage(
    items = items,
    controls = ops.transfers.controls,
    waitingAction = { item ->
      if (item.id in conversioniInAttesaDeiMotori) FluidTransferAppAction(testoScarica) { chiediDiScaricare(item.id) } else null
    },
  )
  ```

- **La barra indeterminata e il passo** (R37 · E-113, Pampa Archive). Un lavoro che **corre** senza una frazione nota
  (`bytesTotal` ignoto: una conversione di durata incerta) ha la barra indeterminata (`FluidIndeterminateBar`, alta come
  l'altra, 4 dp), non una barra vuota che sembra ferma; appena il peso si sa, la barra è quella di sempre, con la sua
  frazione, e la riga non salta. Un lavoro **fermo** senza frazione (in coda, in pausa, in attesa, un conflitto) non anima
  niente: la sua pista resta quella attenuata di prima. `FluidTransferItem.phase` è il passo di un lavoro in più fasi,
  già nella lingua dell'app («Passo 2 di 3»): sta in un testo suo, **accanto** al sottotitolo (su una riga, senza
  mai entrarci), e TalkBack lo legge dopo lo stato. Il sottotitolo resta quello dell'app, parola per parola; senza `phase`
  (di serie `null`) la riga è quella di sempre. La barra di una riga ha il suo segno per le prove
  (`FluidTransferTags.bar(id)`, con `ProgressBarRangeInfo` indeterminata o a punto). `phase` è l'ultimo campo di
  `FluidTransferItem`: `componentN` di prima non cambiano, e il costruttore e `copy` della R36 restano per i binari già
  compilati. Prove: `R37E113TransferItemPhaseTest` (foundation), `R37E113TransferBarAndPhaseUiTest` (galleria).
- **Il modello è di foundation** (`FluidTransferItem`, `FluidTransferControls`): la pagina non conosce `engine-transfer`, e
  un'app con una coda sua la usa uguale.
- **I numeri cambiano da soli**, quindi scorrono sfocati (`FluidNumericText`) e **al più una volta al secondo**, come in
  Safari (a occhio); la barra segue ogni avanzamento. Lo stato cambia subito.
- **TalkBack** legge insieme nome, stato, quantità e velocità. Le azioni della riga seguono lo stato del lavoro.
  «Controlla» e i due pulsanti di un fallimento con `openFailed = true` hanno anche bersagli propri.
- **La pillola** (`FluidTransferActivity`): pubblica `FluidActivity.transfer` col titolo del trasferimento (o «3
  trasferimenti»), l'avanzamento da uno stato (niente ripubblicazioni a ogni byte), pausa, riprendi, annulla e «Apri»; si
  ripubblica solo quando cambia cosa dice; alla fine si chiude con la spunta **solo se il trasferimento che mostrava è
  finito riuscito** (`Completed`), col motivo se non è riuscito, senza esito se è stato annullato, è sparito dalla lista o
  è finito in un altro modo (F8.111, E-82 di Pampa Archive: l'esito di un altro lavoro della lista non conta). **Fuori dall'app**
  il trasferimento lo mostra il lavoro di WorkManager con la notifica viva di `engine-notify`
  (`LiveTransferNotifications`, genere `Transfer`: su Android 16 un Live Update; scheda [transfer](../moduli/transfer.md)):
  la pillola dei trasferimenti **non** si specchia fuori con `mirrorOutside`, se no le notifiche sarebbero due.
- **Ferma, una frase sola** (F8.20b): «In pausa · 12,7 MB di 48 MB», «Aspetto il Wi-Fi · Rete a consumo», «Non riuscito ·
  Il server non risponde (503)», «Completato · 48 MB», che si tronca invece di accavallarsi (sul Tab S9 due testi affiancati
  si sovrapponevano); mentre corre, i numeri che scorrono e il passo che cede lo spazio.
- **Mentre corre, solo pezzi interi** (R6): la riga sotto la barra resta nella sua colonna e non taglia mai un numero a
  metà. È fatta di pezzi (il nome dell'operazione, i file, i byte, la velocità, il tempo che manca) e quando la colonna è
  stretta (il telefono, il tasto «Annulla», una lingua lunga) cedono **interi**, in quest'ordine: il tempo che manca, la
  velocità, i byte, il nome. Il numero principale (i file di un'operazione, i byte di uno scaricamento) resta; se nemmeno
  lui ci sta, la percentuale. Prima, a 411 dp, un'estrazione scriveva i byte sotto «Annulla» e una compressione finiva
  tagliata dalla card («… 312 MB di 1,5»); uno scaricamento tagliava il passo a metà parola. TalkBack dice sempre la riga
  intera.
- **Le operazioni sui file** (F8.33, E-12 di Pampa Archive): oltre allo scaricare e al caricare, **Copia, Sposta,
  Comprimi ed Estrai**, che un'app fa con una coda sua (`FluidTransferControls`) e mostra qui. Ognuna ha la sua icona
  (`fluidTransferIcon`: `ContentCopy`, `DriveFileMove`, `FolderZip`, `Unarchive`) e le sue parole scritte per intero, col
  genere giusto (`FluidTransferOperationLabels`: «Estrazione · 42%» mentre corre, «Copia · In pausa · 2 di 5 file · 12,7 MB
  di 48 MB», «Compressione completata · 12 file · 48 MB», «Spostamento non riuscito · C'è già un elemento con lo stesso
  nome»). Mentre corre il nome dell'operazione sta fermo davanti ai numeri che scorrono; i file contati (`filesDone` di
  `filesTotal`) vengono prima dei byte. **Pausa e annulla dove hanno senso**: senza `canPause` il tasto della riga è
  «Annulla» (uno spostamento nello stesso disco non si ferma a metà), senza `canCancel` non c'è nemmeno quello, e
  TalkBack offre solo le azioni che ci sono; la pillola lo stesso. **L'errore leggibile**: la frase dell'app
  (`FluidTransferFailure.withPhrase`, o `FluidArchiveException.transferFailure()` per un archivio) vince su quella di serie,
  e ci sono i generi nuovi (password, nome già usato, non si apre qui, danneggiato, cambiato, oltre i limiti). Le righe di
  scaricamento e caricamento non cambiano di una virgola.
- **Le altre operazioni e quelle dell'app** (F8.36, E-14 di Pampa Archive). Accanto alle quattro di F8.33 ci sono
  **Elimina** (nel cestino, `Trash`: «Eliminazione», e TalkBack dice «Eliminazione nel cestino»), **Ripristina**
  (`Restore`), **Svuota** (`EmptyTrash`), **Proteggi** (`Protect`, un posto chiuso), **Pubblica** (`Publish`, una copia che
  si vede altrove: un NAS) e **Taglia** (`Trim`, un pezzo d'audio o di video), con le icone `Delete`, `RestoreFromTrash`,
  `DeleteForever`, `Lock`, `Publish`, `ContentCut` e le parole scritte per intero. **Un'operazione dell'app** si dichiara
  con un nome stabile, `FluidTransferDirection.custom("archivio.distruggi")` (minuscole e almeno un punto, così un verso
  nuovo dell'engine non le prende mai il nome), e una `FluidTransferOperation(verso, icona, parole)` in
  `FluidTransferLabels.operations`. L'app salva solo il nome col suo lavoro e lo rilegge con
  `FluidTransferDirection.named(nome)` anche a processo nuovo: due versi con lo stesso nome sono lo stesso verso, mai
  un indice. Le parole (`FluidTransferOperationLabels`, ora in foundation) hanno `spoken`, il nome per TalkBack, e
  `plural`, le parole per più elementi («Spostato nel cestino», «Spostati nel cestino»): la pagina sceglie con i file
  dell'operazione (`forCount`), il singolare per uno. Dichiarata col verso di una di serie, ne prende il posto (le parole
  e l'icona dell'app per `Trash`). Una non dichiarata si legge lo stesso: l'icona di un documento e le parole generiche.
- **Le attese dell'app** (F8.36): `waitingPhrase` («Non sei a casa», «Chiavetta scollegata», «Serve la password») sta al
  posto della frase di serie del primo motivo, e il motivo del telefono resta accanto se c'è («Pubblicazione · Non sei a
  casa · Senza rete»). La dicono la riga, TalkBack, la pillola e la notifica viva.
- **Chi aspetta la persona** (F8.36): `FluidTransferState.Conflict` («Serve una scelta», fermo a metà fra quelli in
  corso, la barra attenuata) e `FluidTransferState.Review` («Da controllare», finito ma incerto, nella sua sezione, senza
  barra e senza «Annulla»). Il perché è la frase di `failure` («C'è già «Affitto.pdf»», «Il NAS non ha confermato»). Il
  tasto è **«Scegli»** o **«Controlla»** e apre `onOpen`, il foglio dell'app (anche il tocco sulla riga e l'azione di
  TalkBack, senza un «Apri» doppione); senza `onOpen` il conflitto offre «Annulla» e l'esito niente. Non sono attivi né
  finiti (`state.attention`, `overview.attention`): «Togli i completati» non li tocca, e la pillola resta, ferma e senza
  «Riprendi», finché ci sono. La scheda dice «Serve una scelta» o «Da controllare», con il segno dell'operazione.
  TalkBack legge lo stato (`FluidActivity.attention`). Solo `FluidTransferState.Paused` dà «In pausa» (F8.111, E-81).
- **Esiti da controllare (R39 · E-170).** Con uno o più `Review` da soli, la pillola mostra l'icona ferma, senza
  anello. Restano il titolo, «Da controllare» e, se l'app dà `onOpen`, «Apri» nella scheda. I byte dei tentativi
  finiti non producono una percentuale. Anche quando il conteggio include sia lavori sia esiti o conflitti, la pillola,
  la scheda e TalkBack omettono la percentuale. Con un lavoro e quattro esiti si legge «5 trasferimenti» e, nella
  scheda, «Da controllare: 4». L'anello senza percentuale gira solo se un lavoro è davvero in corso: se tutti aspettano (il
  Wi-Fi, il loro turno, la persona) resta l'icona, ferma, e la notifica fuori dall'app non ha la barra che gira.
  I comandi agiscono ancora sul lavoro. Tolto l'ultimo esito, se restano lavori, torna la percentuale calcolata
  sui lavori attivi e in pausa. Se la lista si svuota, la pillola sparisce senza spunta.
- **La pillola dice cosa fa** (F8.36): con un'operazione sola in corso il dettaglio è il suo «in corso» («Eliminazione in
  corso»), e un'attesa dice la frase dell'app. Per una coda dell'app (non quella di `engine-transfer`) è anche ciò che
  dice la notifica viva che la specchia (`mirrorOutside`). Le prove: `F8p36TransferOperationsTest` (engine-ui),
  `F8p36TransfersPageUiTest` (galleria, 411 dp col testo al 200%).
- Le parole in `FluidTransferLabels` (italiano, `english()`), da `LocalFluidTransferLabels`; le frasi di una riga sono pure
  (`fluidTransferPhrases`, con la riga ferma in `line`).

**In galleria**: «Elementi nuovi › Operazioni sui file» (`--es novita.scene trasferimenti-operazioni`, F8.36) con
una coda finta ferma e ogni operazione, le attese dell'app, un conflitto e un esito da controllare; e «Elementi nuovi ›
Centro trasferimenti» (`--es novita.scene trasferimenti`), con la coda vera
(`FluidTransfers.from`: la coda della `GalleryApplication`, con SQLite, WorkManager e la notifica viva di `engine-notify`), il
server di prova sul loopback della galleria o quello del PC (`adb reverse`), e l'interruttore di sviluppo «Simula una rete a
consumo».

## Il tasto diviso

> **Provvisorio.** F6B.11 è integrata in modo provvisorio: Alessio la deve ancora confermare.

**Cosa fa.** Un vetro solo con due zone, l'azione (una scritta o un'icona) e la freccia, divise da un filo sottile.
Toccare l'azione la fa; la freccia, o la pressione lunga sull'azione, apre il menu **dallo stesso vetro** (il vetro intero
del tasto diventa il menu e ci rientra). Due bersagli disgiunti, ognuno di almeno 48 × 48 dp.

**Quando usarlo.** Un'azione principale con delle varianti: «Invia ▾ Programma invio», «Esporta ▾ come PDF».

**L'API.**

```kotlin
toolbar = {
  split("invia", "Invia", onClick = invia, menuLabel = "Opzioni di invio",
    menu = { listOf(FluidContextAction("Programma invio", icon = FluidIcons.Schedule, onClick = programma)) })
  action("allega", FluidIcons.Image, "Allega", onClick = allegaFoto, menu = { altriAllegati })  // tocco = azione, pressione = menu
}
FluidSplitButton(label = "Esporta", onClick = esporta, menu = { formati }, menuLabel = "Formati di esportazione")
```

**Le scelte di Alessio.** Un vetro solo, con un filo sottile fra azione e freccia (21 novembre).

**Cosa fa da solo l'engine.** Il filo e la freccia (`FluidSplitButtonDefaults`, a occhio), i due bersagli, il menu dal
vetro, la faccia che torna quando il menu rientra (F6B.11b), TalkBack (due pulsanti).

**Cosa resta all'app.** L'azione e le voci del menu.

**In galleria**: `--es dynamic.scene tasto-diviso` (Mail «Scrivi»: «Invia ▾» nella barra, «Esporta ▾» da solo) e
`tastiera` («Invia ▾» sopra il compositore con la barra sopra la tastiera).

## Il titolo che diventa selettore

> **Provvisorio.** F6B.11 è integrata in modo provvisorio: Alessio la deve ancora confermare.

**Cosa fa.** Il titolo, grande e agganciato, porta accanto un piccolo disco con la freccia ed è la **sorgente** di un menu
(gli account, le cartelle) o di un pannello (le località). Il menu nasce dal disco e ci rientra; il pannello è un popover
dal titolo, e sul telefono di serie un foglio dal basso (o il popover dal titolo, se l'app lo chiede con
`panelCompactAdaptation`, M1). Per TalkBack il titolo è un «elenco a discesa».

**Quando usarlo.** Quando il titolo dice dove si è e da lì si cambia: la casella di posta, la cartella, la località.

**L'API.**

```kotlin
toolbar = {
  title(FluidToolbarTitleMode.Large, selectorHint = "Cambia casella",
    menu = { account.map { FluidContextAction(it, selected = it == scelto, onClick = { scelto = it }) } })
  // oppure: title(FluidToolbarTitleMode.Inline, panel = { Localita(onScelta = { dismiss() }) })
}
```

**Le scelte di Alessio.** Il titolo nudo con la freccia; la pillola di vetro è uno stile a scelta (21 novembre), che oggi
non c'è.

**Cosa fa da solo l'engine.** Il disco (misure in frazioni del carattere: segue il titolo grande che diventa quello
agganciato), il bersaglio che comprende il disco, l'ancora del menu, il popover dal titolo e, sul telefono, il foglio
dal basso. **Con un'attività
in corso** la pillola **non** prende il posto di un titolo che è un selettore (è un comando): sta minima accanto, fra i
tasti, e la card si apre dall'anello. Se la pagina dichiara `activity(placement = Title)` vince la pagina.

**Cosa resta all'app.** Le voci o il contenuto del pannello, e cosa cambia la scelta.

**In galleria**: `--es dynamic.scene titolo-menu` (Mail: gli account), `titolo-pannello` (Weather: le località) e
`campo` (Mail: il titolo che sceglie l'account accanto alla ricerca che resta in cima).

## Un tasto che cambia resta un vetro solo

> **Provvisorio** come il resto di F6B.11.

Quando nello stesso posto della barra un tasto ne diventa un altro (l'indietro che diventa «Seleziona tutto», Chiudi,
la pillola), **il vetro resta uno**: cambia misura con la molla, se serve, e il contenuto si scambia sfocato (R7). La lente
resta per un tasto che nasce o se ne va **davvero**. È la scelta di Alessio del 22 novembre («è come se ci fossero due
tasti durante lo scambio»). Il dettaglio è in [toolbar.md](toolbar.md), «La regola dello stesso posto».

## Come si prova

**I test.** Un test Robolectric per scena: `FluidDynamicElementsUiTest` (sample, le scene di F6B.12) e
`FluidDynamicFieldsUiTest` (sample, quelle di F6B.13: campo, «trova», composer, pillole, gettoni, barra sopra la tastiera,
testo ricco; e a 360 e 412 dp nessun bersaglio sopra un altro in ognuna, la pillola di attività compresa). `FluidSplitTitleUiTest`
(sample) prova il tasto diviso e il titolo selettore, `FluidActivityPhoneUiTest` la pillola sul telefono. Ogni test: la scena si apre, i bersagli sono di
almeno 48 dp, la semantica è giusta (i nomi dei tasti, il ruolo di pulsante, il conteggio, le aree vive dell'esito e del
contatore), e il gesto principale fa ciò che deve. Sotto, i test di ogni pacchetto: `FluidSelectionToolbarTest` (D1 col
dispatcher vero, «Seleziona tutto» su `AllExcept`), `FluidFloatingTabBarSelectionTest` e `FluidTabSelectionHostTest` (la
tab bar che diventa le azioni e torna al pixel), `FluidActionStateTest`, `FluidActionToolbarTest` e
`FluidActionButtonUiTest` (soglia, tenuta, ripresa, parole, bersagli), `FluidActionGlyphsTest`, `FluidUndoCountdownTest` e
`FluidUndoCountdownUiTest`, `FluidNotificationSourceTest`, `FluidPageOpenGestureTest`, `FluidSharedElementTest`,
`FluidZoomPresetsTest` e `FluidElementToPageUiTest`; della seconda parte `FluidToolbarSearchPresetsTest` (i preset,
«trova»), `FluidComposerInFieldTest` e `ComposerTracesTest` (la crescita, il vassoio, il tasto a stati), `FluidSearchListRoomTest`
e `FluidScreenGrownFieldListTest` (la lista sotto il campo cresciuto, F6B.13, a 360 e 412 dp, una e cinque righe, con e senza
tastiera, e dentro `imePadding()`), `FluidFilterChipsTest` e `FluidFilterChipsUiTest` (la fila che diventa menu alle scale 1,0,
1,3 e 2,0), `FluidKeyboardBarTest` e `FluidKeyboardBarComposeTest` (la quota che segue un IME finto), `FluidActivityQueueTest`
(priorità e contatore), `FluidToolbarSplitTitleTest` e `FluidToolbarMenuSourceTest` (il vetro solo, il tasto diviso, il
titolo, la faccia che torna dopo il menu). Le scene di «Misure» (F7.1) per gli elementi che si ripetono: `selezione`,
`campo-composer`, `tastiera-contesto` (`MeasureScenarioUiTest`).

**I bersagli sotto i 48 dp, dell'engine.** Il test delle scene di F6B.13 li dichiara uno per uno: la lente della ricerca a
riposo (46 × 46 dp: i tasti della barra hanno un bersaglio da 48 attorno al vetro da 46, la lente no); i comandi dentro il
campo (le frecce e la X di «trova», il «+» e il tasto a destra del composer: 40 dp; la X che cancella: 28); le pillole e i
chip del vassoio del composer dell'assistente (30 dp); il titolo grande che è un selettore (≈41 dp, scelta di F6B.11); la
fascia del titolo agganciato che riporta in cima (46 dp). Sono da decidere con Alessio.

**Le tracce del banco** stanno in `tools/glassbench/traces/f6b/`, una cartella per traccia, con le righe del piano (F6B,
«Il banco del movimento»):

| elemento | tracce |
|---|---|
| selezione | `selezione-entra`, `selezione-esce`, `selezione-back-confermato`, `selezione-back-annullato`, `selezione-senza-tabbar` |
| tasti con esito | `tasto-invia-riuscito`, `tasto-invia-fallito`, `tasto-salva`, `tasto-copia`, `tasto-scarica-percentuale`, `tasto-preferito-rifiutato`, `tasto-lavoro-breve` (curve `curve.csv`: i fotogrammi sono riprese della finestra) |
| «Annulla» e avviso | `invia-composto`, `annulla-contatore`, `annulla-scade`, `avviso-dal-tasto`, `avviso-annulla-torna`, `avviso-sorgente-sparita` |
| elemento → pagina | `elemento-zoom`, `elemento-sale-col-dito`, `elemento-cresce`, `elemento-dalla-barra`, `elemento-interrotto-25`, `elemento-interrotto-50`, `elemento-interrotto-75`, `elemento-giu-chiude` |
| campo e composer | `campo-messaggio`, `campo-alto-inghiotte`, `trova-sopra-tastiera`, `composer-righe`, `composer-allegati`, `composer-tasto-stati`, `composer-alone` |
| pillole | `pillole-menu-200`, `pillola-periodo-menu` (`pillola-gettone` manca: manca il gettone nel campo) |
| tastiera | `tastiera-contesto`, `tastiera-in-ritardo` |
| attività | `attivita-compare`, `attivita-estesa`, `attivita-esito`, `attivita-anellino` |
| diviso, titolo, stesso posto | `tasto-diviso-menu` (il «diviso-menu» del piano), `titolo-selettore` (il «titolo-menu»), `titolo-pannello`, `tasto-cambia-un-vetro` |

Il `README.md` della cartella dice, per ogni traccia, il test che la scrive, la variabile d'ambiente e dove sta il collage
di tutti i fotogrammi.

**Non verificato dai test**: come si vede in mano. Il collaudo sul Tab S9 (F6B.14) guarda la tab bar che diventa le
azioni a 120 Hz, il gesto indietro di One UI in selezione, TalkBack sugli esiti e sul contatore, il testo al 200%, il mini
lettore tirato col dito, il ripristino dopo `am kill` e la rotazione a metà viaggio; e, per la seconda parte, la tastiera
vera (Samsung Keyboard, Gboard, flottante e fisica) sotto il campo che cresce e la barra sopra la tastiera, l'alone a 120 Hz e
il suo costo sul GPU, la fila a testo grande, la pillola di attività e il suo anellino.

## Dove guardare

- `engine-ui/…/ui/fluid/toolbar/FluidSelectionToolbar.kt`: `selection`, le posizioni, i preset, `FluidSelectionLeading`.
- `…/ui/fluid/FluidFloatingTabBar.kt` e `FluidAdaptiveNavigation.kt`: la tab bar che diventa le azioni.
- `…/ui/fluid/action/`: `FluidActionState.kt` (stato, esecutore, preset), `FluidActionButton.kt` (il tasto e il tipo della
  barra), `FluidActionGlyphs.kt` (i glifi).
- `…/ui/fluid/FluidUndoCountdown.kt`: il contatore; `FluidNotification.kt` e `FluidNotificationSource.kt`: l'avviso dal tasto.
- `…/ui/page/FluidZoomPresets.kt`, `FluidSharedElement.kt`, `FluidPageHostState.kt`: l'elemento che diventa pagina.
- `…/ui/fluid/FluidSearch.kt` (i preset del campo, `FluidComposerSlots`, `FluidSearchTrailing`), `FluidFindInText.kt`
  («trova»), `toolbar/FluidToolbarSearch.kt` (il campo che cresce, la lista che gli lascia il posto: `ToolbarSearchListRoom`).
- `…/ui/fluid/FluidFilterChips.kt`: la fila, il menu, i suggerimenti, i preset.
- `…/ui/fluid/toolbar/FluidKeyboardBar.kt`: la barra sopra la tastiera, la quota e i preset.
- `…/ui/fluid/activity/FluidActivity.kt`: la pillola di attività, la coda, l'host, la card, l'anellino.
- `…/ui/fluid/FluidSplitButton.kt`, `toolbar/FluidToolbarTitleSelector.kt`: il tasto diviso e il titolo selettore.
- `engine-ai-ui/…/aiui/chat/FluidComposerInField.kt`: il composer dell'assistente con l'alone.
- La galleria: `sample/…/dynamic/` (`DynamicElements.kt` è l'indice). Le scene di F6B.13: `FieldScenes.kt`, `ComposerScenes.kt`, `FilterScenes.kt`,
  `KeyboardBarScenes.kt`; quelle di F6B.10 e F6B.11: `ActivityPillScene.kt`, `SplitTitleScenes.kt`. Gli scenari di «Misure»:
  `sample/…/measure/MeasureScenarioScenes.kt`.
