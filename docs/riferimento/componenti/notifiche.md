<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/notifiche.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Notifiche in-app

`FluidNotificationHost` è il messaggio transitorio dell'engine: una card di vetro che scende dalla cima dello schermo
(nello spirito dei banner di iOS), resta il tempo di leggerla e se ne va. **Dalla F8.106 l'avviso con un'azione in linea
(«Archiviata · Annulla») sale invece dal basso**, vicino al pollice, sopra la tab bar e le barre in basso (sezione
«L'avviso con un'azione sta in basso»). Sta **fuori dalla navigazione**, alla radice,
accanto all'host dei modali ([menu-modali.md](menu-modali.md)): chiunque nell'app può pubblicare, nessuno deve
possedere la sua interfaccia. È per quello che informa un momento dopo che l'utente ha fatto qualcosa (un
salvataggio finito, una sincronizzazione, un errore passeggero) — non per quello che deve restare nella pagina
(`FluidInlineMessage`) né per quello che chiede una decisione (`FluidAlert`).

Modello mentale: **una coda FIFO con una card sola in scena, e la card è un oggetto che si tocca.** Un dito sopra
ferma il tempo di lettura; tirata in giù si apre (testo intero e azioni, e da aperta non scade più); spinta in su, o
lanciata, se ne va. Fino alla 2.11 il dito non cambiava niente: il conto alla rovescia correva sotto di lui e la card
spariva mentre la si leggeva.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| **prima chiediti se serve un avviso** | l'esito di un tasto si vede **sul tasto** (`FluidActionButton`, o `action` e `state` nella barra); un'azione da annullare diventa «Annulla» **nel tasto** (`undo = FluidUndoCountdown(…)`): [elementi-dinamici.md](elementi-dinamici.md). L'avviso è per ciò che non ha un tasto a vista |
| dire «fatto» / «errore» a chi sta guardando l'app, per qualche secondo | `FluidNotification` pubblicata con `FluidNotificationHostState.show` |
| che la notifica porti uno o due verbi («Annulla», «Apri») | `actions = listOf(FluidNotificationAction(label) { … })`: compaiono a card **aperta** |
| un verbo che deve essere **subito** toccabile («Annulla invio», «Ripristina»), anche a testo grande | `inlineActions = listOf(…)` (fino a due): sempre visibili (sezione «Azioni in linea, gruppo, esito, aggiornamento»); la card sta **in basso** da sé |
| scegliere io se l'avviso sta in alto o in basso | `placement = FluidNotificationPlacement.Top` / `.Bottom` (di serie `Automatic`: in basso con un'azione in linea, in alto senza) |
| che la card in basso non copra un mio pezzo in basso (un tasto flottante) | `Modifier.fluidNotificationAvoidance()` sul pezzo; tab bar, barre in basso, ricerca in basso e capsula lo fanno da sé |
| che una notifica nuova **prenda il posto** di quella vecchia dello stesso tipo, senza fare la coda | `replaceGroup = "invio"` |
| sapere come è finita (azione eseguita, chiusa, scaduta, sostituita) | `host.showForResult(n)`: `FluidNotificationResult` |
| cambiare il testo o le azioni di una card **già a schermo** (il conto alla rovescia di un annulla) | `host.updateCurrent(n.copy(…))`: non rinnova la durata |
| che la notifica non sparisca da sola | non c'è un «per sempre»: `durationMillis` lungo, o un messaggio nella pagina (`FluidInlineMessage`) |
| una domanda, un sì/no | **non così**: `FluidAlert` / `FluidConfirmSheet` |
| un messaggio che deve restare finché non si corregge la causa | **non così**: `FluidInlineMessage` |
| sapere che la notifica è stata *vista* prima di marcarla come consegnata | il valore di ritorno di `show`: `FluidNotificationDelivery.Presented` |
| pubblicare dallo stesso evento da più schermate senza duplicati | lo stesso `id`: la coda deduplica finché la notifica è in coda o a vista |
| «Annulla invio» dopo che il compositore si è chiuso, **senza** un avviso (la scelta di serie dalla 4.0) | non una notifica: il tasto che diventa il contatore, `FluidUndoCountdown` (sezione «Il contatore nel tasto») |
| un avviso con testo che **nasce dal tasto** che l'ha pubblicato e si posa vicino a lui (non di serie) | `FluidNotification(…, source = rememberFluidToolbarTransitionSource(id))`, o i preset `FluidNotification.undo`, `.result`, `.reminder` (sezione «L'avviso che nasce dal tasto») |
| dire «Nessun'altra app apre questo file» dopo «Apri con…» o «Condividi» (F8.30b) | niente da fare: il visore, il foglio di condivisione e `FluidFileBrowser` pubblicano da sé su questa notifica; per un «Apri con…» dell'app `rememberFluidNoOtherAppNotice()` ([condivisione.md](condivisione.md)) |

## Montare l'host

Dal `GalleryActivity` del sample, **alla radice, sopra il resto**:

```kotlin
val notificationHost = rememberFluidNotificationHostState()

CompositionLocalProvider(LocalFluidNotificationHostState provides notificationHost) {
  Box(Modifier.fillMaxSize()) {
    /* la pagina, la tab bar, gli altri host */
    FluidNotificationHost(
      state = notificationHost,
      backdrop = backdrop,                      // il fondale della chrome: senza, la card non è vetro
      modifier = Modifier.align(Alignment.TopCenter),
    )
  }
}
```

Pubblicare, da una coroutine (`show` sospende):

```kotlin
val host = LocalFluidNotificationHostState.current
val scope = rememberCoroutineScope()

scope.launch {
  host?.show(
    FluidNotification(
      id = "sync-$n",
      title = "Sincronizzazione completata",
      message = "Sono arrivati quattro elementi nuovi. Chiusa, la notifica ne mostra due righe; tirata giù si apre.",
      tone = FluidNotificationTone.Success,
      actions = listOf(FluidNotificationAction("Apri") { apri() }),
    ),
  )
}
```

## `FluidNotification`, `FluidNotificationTone`, `FluidNotificationAction`

**Cos'è.** Il dato: un `id`, un titolo, un messaggio, un tono, quanto dura e, se serve, uno o due verbi.

```kotlin
data class FluidNotification(
  val id: String,
  val title: String,
  val message: String,
  val tone: FluidNotificationTone = FluidNotificationTone.Info,   // Info, Success, Warning, Error
  val durationMillis: Long = 6_000L,
  val actions: List<FluidNotificationAction> = emptyList(),
)

data class FluidNotificationAction(val label: String, val onClick: () -> Unit)
```

**Comportamento.**

- **I toni** colorano la piastrella dell'icona (38 dp, icona da 21): `Info` il primario (testo `onPrimary`), `Error` il colore d'errore
  (`onError`), `Success` un verde (`0xFF28A745`) e `Warning` un arancio (`0xFFFF9500`) il cui testo è scelto per **contrasto massimo**
  fra due inchiostri fissi (un nero e un bianco quasi puri), non per tema. L'icona è di serie per tono (info, spunta, triangolo, errore).
  Il tono non tinge la card di vetro; sul ripiego opaco la card prende una velatura dell'accento (9% sul tema scuro, 4,5% sul chiaro).
- **Il messaggio è di due righe a card chiusa**, tutto a card aperta (prima della 2.12 non c'era un limite): la prima riga serve a
  capire, il resto si legge tirando. Il titolo è uno solo, su `titleSmall` semibold.
  Senza titolo il messaggio usa il colore del testo principale.
- **`actions`**: «una o due, con etichetta corta»: stanno in una riga sotto il testo (allineate al testo, non all'icona: sono cose che si
  fanno *su* quel testo) e **una terza non avrebbe dove andare** — l'engine non la rifiuta, la card cresce. Compaiono **solo a card aperta**
  (tirata giù o con l'azione «Espandi» di TalkBack): chi non scopre il gesto non le vede mai, quindi la notifica non deve avere come
  unica via un'azione. Toccare un'azione **esegue `onClick` e poi chiude** la notifica.
- **`durationMillis`** è il tempo di lettura, non un timer d'orologio (vedi sotto): minimo 1,5 s (`NotificationResumeFloorMillis`), e
  se l'utente ha impostato il «tempo per agire» di accessibilità il sistema lo allunga
  (`AccessibilityManager.calculateRecommendedTimeoutMillis`, con icone, testo e controlli).

**Trappole.**

- *`id` o `message` vuoti → la notifica è rifiutata* (`FluidNotificationDelivery.Rejected`) senza entrare in coda; il titolo vuoto invece è
  ammesso. **Senza titolo la card è una riga sola** (F8.40, richiesta M-09 di Pampa Mail): il titolo vuoto non si disegna e la frase sta
  al centro della riga dell'icona e della X («Messaggio archiviato»). Fino alla R14, senza azioni restava un testo vuoto alto una riga e la
  frase scendeva sotto di lui.
- *Lo stesso `id` per due messaggi diversi*: finché il primo è in coda o a vista, il secondo **non crea una card**, attende la consegna del primo.
  Per eventi diversi un `id` diverso («sync-$n»); per lo stesso evento osservato da più schermate, lo stesso.

## `FluidNotificationHostState`

**Cos'è.** Una piccola FIFO per messaggi transitori dell'app intera. Una card alla volta; la seguente parte quando l'uscita della
precedente è davvero finita (`AnimatedVisibility` assestata), non a tempo: una costante non segue una molla né la scala delle animazioni del sistema.

```kotlin
class FluidNotificationHostState {
  suspend fun show(notification: FluidNotification): FluidNotificationDelivery   // Presented | Rejected
  fun dismissCurrent()
  fun cancel(id: String): Boolean        // R39 · FY-75
  val isOnScreen: Boolean                // R39 · MG-23, osservabile da Compose
}
@Composable fun rememberFluidNotificationHostState(): FluidNotificationHostState
val LocalFluidNotificationHostState: ProvidableCompositionLocal<FluidNotificationHostState?>
```

**Comportamento di `show`.**

- **Sospende fino a quando l'`id` è stato davvero presentato da un host attivo** — con un layout reale, non solo accodato — e
  ritorna `Presented`. Non aspetta la chiusura. È fatto per chi ha un produttore *durevole* (un evento che va marcato come consegnato solo se
  è stato visto): «consegnato» vuol dire «a schermo».
- **Chiamate concorrenti per lo stesso `id` aspettano la stessa consegna** invece di duplicare il banner.
- **Un'interruzione dell'host** (la composizione se ne va, l'activity si ricrea) **ri-accoda in cima** la richiesta non ancora presentata: non
  scavalca quelle già in coda, e `show` continua ad aspettare.
- **Annullare la coroutine di `show` non ritira la notifica** già accodata: la protezione `try`/`catch` copre solo l'invio nel canale, non l'attesa.
- **Un solo consumatore alla volta**: se monti due `FluidNotificationHost` sullo stesso stato, il secondo aspetta che il primo se ne sia
  andato del tutto (un mutex), altrimenti due lettori scambierebbero l'ordine.
- `dismissCurrent()` chiude la card in scena (la stessa cosa che fanno il tasto di chiusura, un'azione e il gesto). Non fa niente se non c'è.
- **`cancel(id)` (R39 · FY-75, Fluidify)** ritira una card diventata falsa prima che tocchi a lei («Sessione scaduta», e la
  sessione è già rientrata): **non ancora comparsa** (in coda, o in scena ma non ancora disegnata da un host attivo) esce
  dalla coda e non si vede mai, `show` risponde `Rejected` e `showForResult` `Dismissed`; **a schermo** fa come
  `dismissCurrent()`, con l'uscita di sempre. Lo stesso `id` si può pubblicare di nuovo ed è una card nuova. Risponde
  `false` se non c'era niente da ritirare (un `id` sconosciuto, una card già in uscita). Sul thread UI.
- **`isOnScreen` (R39 · MG-23, MyCloud Gallery)**: una card è a schermo adesso, cioè disegnata da un host attivo (quella
  che `show` conta come presentata), dal primo fotogramma fino a quando comincia a uscire. Non lo è una card in coda, né
  una in scena che nessuno ha ancora visto, né una che esce. Si legge da Compose come uno stato, senza tenerne una copia
  nell'app: `val avvisoAperto = LocalFluidNotificationHostState.current?.isOnScreen == true`.

**Quando conta il tempo.** La notifica è «attiva» solo mentre **l'host è attivo**: ciclo di vita almeno `RESUMED` *e* finestra con il fuoco. Il
conto del tempo di lettura parte dopo la presentazione e scorre solo in quello stato (e **solo a card libera e chiusa**): app in secondo piano,
finestra senza fuoco o un dito sopra lo sospendono. Con un dito sopra il conto si ferma; al rilascio riparte da quello che restava ma **mai da meno di
1,5 s** (chi l'ha tenuta quattro secondi di sei non deve vederla sparire due secondi dopo averla mollata, e chi l'ha toccata all'ultimo istante
non deve vederla sparire sotto il dito: «dopo un tocco c'è sempre il tempo di accorgersi che è ancora lì»). Anche un tocco più breve di un giro del timer
conta (si contano i rilasci, non un booleano). Una card aperta **non scade più**: chi l'ha aperta ha deciso di leggerla, e un conto alla rovescia
su un testo lungo la porterebbe via a metà riga; resta finché qualcuno la chiude, tocca un'azione o la lancia via. Una nuova notifica parte sempre
da ferma e chiusa (il dito e l'apertura erano della card di prima). Un'uscita scaduta vale anche se la finestra ha perso il fuoco proprio ora.

**Trappole.**

- *Nessun host, nessun avviso*: con `LocalFluidNotificationHostState` nullo la chiamata `host?.show(…)` non fa niente. Con uno stato che **nessun host
  disegna**, `show` **non ritorna mai** (resta in attesa di un host attivo): lanciala da una coroutine che puoi abbandonare.
- *App in secondo piano*: la notifica resta in coda e viene presentata quando l'host è di nuovo attivo; il conto riparte da lì.
- *`show` va chiamata da una coroutine* (`scope.launch`), non in composizione.

## `FluidNotificationHost`

**Cos'è.** L'interfaccia: una colonna in cima (`fillMaxWidth`, `statusBarsPadding`, margini 12/8 dp, allineata in alto al centro) con la card
in scena; per un avviso che sta in basso (F8.106) la stessa colonna occupa la finestra e posa la card in fondo, sopra quello che c'è in basso.
Va montato alla radice **sopra** le altre cose: è sopra le tab, e sta sopra anche i modali se è disegnato dopo. Il `modifier` che le app passano
(`Modifier.align(Alignment.TopCenter)`) resta quello: non serve cambiarlo per la card in basso.

```kotlin
@Composable
fun FluidNotificationHost(
  state: FluidNotificationHostState,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState? = null,
)
```

**Comportamento.**

- **Il vetro.** Con `backdrop` la card è `glassSurface` (ruolo `Modal`, `GlassDefaults.panelTint()`, `panelOptics(overSharpPage = true)`: la
  sfocatura più alta, perché nessuno scrim ha sfocato prima la pagina e il testo che passa dietro nitido la card lo deve nascondere da sola),
  angoli da 20 dp, larga al più 560 dp. **Senza `backdrop` non è vetro**: una velatura opaca con un bordo da 0,5 dp dell'accento e l'ombra di
  piattaforma da 12 dp. (Con il vetro l'ombra la disegna il vetro: quella di piattaforma, su una superficie trasparente, trapela dentro la sagoma
  e si vedeva una fascia scura attorno a un rettangolo chiaro.)
- **Arrivo e uscita.** Scende con slide (un terzo della sua altezza) e cresce da 0,97 dall'alto. Se ne va con slide di un quarto,
  dissolvenza di 180 ms e cala a 0,985. Su una card di vetro il contenuto compare in 150 ms e sfuma in uscita. Il vetro mantiene
  la sfocatura finché il contenuto si vede. Dalla 4.0 la crescita e il calo sono **la sagoma della card che cambia misura** (con la stessa molla), non un
  `scaleIn`/`scaleOut` su un antenato del vetro: il contenuto resta della sua misura e il fondale che il vetro campiona non si ingrandisce
  (`FluidNotificationShapeTest`; regola in [../regole.md](../regole.md), «Un ingresso non scala un vetro»). Una card **lanciata via** non ripete l'uscita (`ExitTransition.None`): si è già dissolta, e un'uscita di
  ordinanza sarebbe una scena vuota che tiene in coda la notifica dopo.
- **Il vetro che si muove.** Lo spostamento sta su un `graphicsLayer` *fuori* dal vetro: il vetro lo vede come una pagina intera che scorre. La
  card si muove, il fondale che campiona no. **Mai scala** (scalare un vetro scala il fondale campionato, «la pagina dietro sembra muoversi»);
  l'allungamento del dito è un cambio di *layout*, non di layer. Il contenuto non si disegna sotto un'opacità di 0,004: il primo e l'ultimo
  fotogramma di vita di un nodo possono uscire con le proprietà di default, cioè opachi e al loro posto.
- **Il tasto di chiusura** (un `FluidGlassIconButton` che rifrange la card, non la pagina: la card pubblica il suo materiale) c'è sempre. Le azioni sono
  `FluidGlassButton`. **La «×» prende l'inchiostro del vetro del tasto** (R39 · M-150): niente `onSurfaceVariant` fisso, che su
  una card schiarita da una pagina bianca in tema scuro (o scurita da una nera in tema chiaro) lasciava un segno quasi
  invisibile. Prova `R39M150NotificationCloseInkTest` (segno ≥ 3:1 sul suo fondo, pagina bianca, nera e di testo, tema
  chiaro e scuro).
- **Il testo** ha colore `onSurface` anche fuori da una `Surface` (3.0.1).

### Il gesto

Tutte le decisioni sono funzioni pure provate a numeri, in dp e dp/s (il dito si muove in dp, e un numero sbagliato si vede subito in mano e mai in una revisione).
La tabella dice «giù» e «su» per la card in alto; **per la card in basso (F8.106) il gesto è lo specchio**: tirata **in su**, verso il centro dello
schermo, si apre; spinta **in giù**, verso il bordo da cui è venuta, se ne va. Stessi numeri.

| numero | valore | cosa fa |
|---|---|---|
| tirare in giù | rilascio a ≥ **72 dp** del dito | apre la card (testo intero, azioni, niente scadenza); già aperta, torna |
| spingere in su | rilascio a ≤ **−40 dp** | lancia via: meno dell'apertura, «si butta con meno» |
| spinta | ≥ **1000 dp/s** | batte la distanza: giù apre, su lancia via |
| il ripensamento | passata la soglia da una parte e rilasciata con una spinta dall'altra | **torna al suo posto**: lanciare via una notifica perché si è tirata giù troppo e si è tornati su di scatto sarebbe la peggiore delle sorprese |
| curva elastica in giù | asintoto fisso **160 dp**: a 72 dp di dito la card ha fatto circa 32 dp | la stessa curva di `FluidScrollPhysics`; fisso e non ricavato dalla finestra perché a essere tirata è una card, non una pagina |
| in su | uno a uno | sta andando dove vuole andare |
| allungamento | 0,3 per px di spostamento, al più **14 dp**, di layout | un accenno di «c'è altro»; zero con il movimento ridotto |
| tick sulla soglia | isteresi 6 dp | un dito fermo sulla soglia trema di un paio di dp: senza, ogni tremito è un tick |
| lancio | velocità del dito, almeno **900 dp/s**, con dissolvenza di 200 ms | deve avere dove andare mentre sfuma; a fine dissolvenza la notifica si chiude |
| ritorno | molla `FluidMotion.pixels(DampingStandard, ResponseSnappy)`, quasi critica (0,9) | un contenitore che rimbalza dice «il layout è sciolto»: l'oltrepasso misurato resta sotto il dp |
| movimento ridotto | niente allungamento, lancio = dissolvenza di 100 ms | |

Altri dettagli che servono a chi tocca il codice: la molla di ritorno parte con la velocità **della card** e non quella del dito (in giù
differiscono per la resistenza, e una molla più veloce dell'oggetto che muove fa uno scatto), tenuta sotto `omega · distanza` verso il riposo
(altrimenti oltrepassa); una card ripresa mentre sta tornando riparte da dove è, non da un riposo che non ha ancora raggiunto; la card lanciata
non risponde più al dito e non torna. **Aptica**: un `Tick` a ogni attraversamento della soglia di apertura (con isteresi, in un senso e nell'altro) e un `Threshold` al
lancio. Il trascinamento sta *fuori* dal layer che muove la card, come nel foglio dei modali: il riferimento del dito non si muove con
l'oggetto che il dito sposta.

**Il tasto della card tiene il dito.** Un trascinamento che parte da un tasto (chiudi, un'azione) **non è anche un tocco** e non trascina la card;
un trascinamento che parte dal tasto e si solleva ancora sul tasto è il suo click. Un dito che tocca la card ferma il conto anche se il gesto lo
prende un tasto: l'ascolto è nel passaggio Initial e non consuma.

### Accessibilità

La card è un `paneTitle` («Notifica in-app», da `LocalFluidLabels.current.notification`), una `liveRegion` `Polite` — TalkBack la annuncia senza interrompere —
e ha due azioni custom, **«Espandi»** (solo se non è già aperta) e **«Chiudi»**: le stesse cose del gesto, senza trascinare («il trascinamento non è
per tutti»). Il tasto di chiusura si chiama «Chiudi notifica». Le parole sono tutte da `LocalFluidLabels` e un'app tradotta le fornisce alla radice
(le voci `notification`, `notificationExpand`, `notificationDismiss`, `notificationClose`). Il tempo di lettura rispetta il «tempo per agire» di sistema (vedi sopra).

**Trappole.**

- *La card non è vetro*: `backdrop` non passato. Il default è `null`.
- *La card non compare mai*: l'host non è composto, o l'app è in secondo piano / senza fuoco (non è «attivo»), o l'`id` è già in coda.
- *Un'azione non si vede*: la card è chiusa. Si apre tirando in giù o con «Espandi» di TalkBack.
- *Il dito era sulla card di prima*: il conto di una notifica ascolta solo i tocchi della propria card (`setTouched` confronta l'`id`), quindi un dito rimasto sulla precedente non ferma il tempo della nuova.
- *Il testo è tagliato*: il messaggio chiuso è di due righe, per costruzione.

**Non usarlo quando.** C'è bisogno di una risposta (→ `FluidAlert`, `FluidConfirmSheet`), il messaggio deve restare nella pagina (→ `FluidInlineMessage`) o
dura più di qualche decina di secondi.

**Versione.** `FluidNotificationHost` e la card: prima della 2.4 (la correzione della luminanza è in 2.4.0); il dito, `actions`, le azioni di TalkBack e la card di 2 righe
a card chiusa: **2.12.0**; le parole da `LocalFluidLabels` e il colore del testo: 3.0.1.

## Azioni in linea, gruppo, esito, aggiornamento (Fase 1 di Pampa Mail, 3.1.0)

Quattro aggiunte a `FluidNotification` e a `FluidNotificationHostState`, nate per «Annulla invio»: un verbo subito toccabile, una notifica che ne sostituisce un'altra, un esito che dice come è finita, un aggiornamento della
card già a schermo. **Chi non usa i campi nuovi ha la FIFO, il gesto e l'albero di prima**: sono parametri in coda con default.

```kotlin
FluidNotification(id, title, message, tone, durationMillis,
  actions,                       // a card aperta (come prima)
  inlineActions = emptyList(),   // fino a due, sempre visibili
  replaceGroup = null)           // null = FIFO storica
host.showForResult(n): FluidNotificationResult   // ActionPerformed(label) | Dismissed | TimedOut | Replaced | Rejected
host.updateCurrent(n): Boolean
```

**`inlineActions`: fino a due azioni, subito toccabili.** Stanno su righe dedicate sotto il testo, **anche da chiusa e al 200% del testo** (provato dai test: restano raggiungibili a testo grande, in scuro e a movimento ridotto); `require(inlineActions.size <= 2)`:
una terza non avrebbe dove andare senza spingere la card fuori misura. Sono **in più** di `actions`, che restano a card aperta. Ogni azione, toccata, esegue il suo callback **una volta sola** e **termina questa
presentazione**: per aggregare operazioni ancora valide, l'app pubblica nel callback una nuova card con **id nuovo e lo stesso gruppo**, oppure apre una destinazione durevole. Il tocco su un'azione in linea è un'azione, non
l'inizio di un trascinamento (un trascinamento che parte dal tasto resta del tasto).

**`replaceGroup`: sostituzione per gruppo.** Con lo stesso `replaceGroup`, una richiesta nuova **prende il posto** di quella in coda e di quella a schermo (anche durante la sua uscita); quella sostituita ha esito
`Replaced`. Senza `replaceGroup` (di serie) la coda è la FIFO storica. Il caso: «Messaggio inviato, Annulla» seguito da «Messaggio inviato, Annulla» per un altro invio: l'utente non deve aspettare la coda per l'ultimo. Non
confondere con l'`id`: ripetere un **id ancora pendente** condivide consegna ed esito con la richiesta già presente e **non ne aggiorna il contenuto** (per cambiare il contenuto, `updateCurrent`, o un id nuovo nello stesso gruppo).

**`showForResult`: l'esito, distinto dalla consegna.** `show` ritorna `Presented` (la card è stata vista a schermo); `showForResult` aspetta **come è finita**: `ActionPerformed(label)` (il callback è stato accettato una volta
sola), `Dismissed` (chiusura esplicita, o rimozione dell'host dopo la presentazione), `TimedOut` (il **budget di lettura** è finito), `Replaced` (una richiesta più recente dello stesso gruppo ha preso il posto), `Rejected` (id o
messaggio vuoti). L'esito è **UI, non una garanzia di transazione**: non autorizza né programma niente, e la politica di protezione dell'operazione appartiene all'app. Più osservatori dello stesso id condividono l'esito.
Annullare la coroutine che attende **non ritira la card** (come per `show`).

**`updateCurrent`: aggiornamento in place.** Aggiorna **solo la card visibile con lo stesso id e lo stesso gruppo**, senza riavviare il budget di lettura e senza rifare l'ingresso (ritorna `false` se non c'è: card già andata,
id o gruppo diversi, messaggio vuoto). Un nuovo `durationMillis` **non modifica il timeout già avviato**. È il mezzo con cui l'app toglie dalla card le azioni **scadute** («Annulla» dopo trenta secondi) o cambia il messaggio. Va chiamato sul
thread UI, come gli altri mutatori.

**Le scadenze dell'app sono indipendenti dalla durata della card.** Una card che dice «Annulla invio» non è la prova che l'invio sia ancora annullabile: `durationMillis` è il tempo di **lettura** (si ferma sotto un dito, con
l'app in secondo piano, con la card aperta), mentre la finestra di annullo è una scadenza **dell'app**, che può finire prima (card ancora lì, ma l'operazione non è più annullabile) o dopo (card già andata). Per questo: l'app
**rivalida la propria transazione anche nel callback** dell'azione (il tocco può arrivare dopo la scadenza reale), e **toglie l'azione** con `updateCurrent` quando scade. L'engine non conosce transazioni e non le protegge.

**Trappole.** Il callback termina la presentazione: se l'azione deve restare disponibile dopo il tocco (due tentativi), pubblica una nuova card (id nuovo, stesso gruppo) dal callback. `updateCurrent` non cambia la coda: una
card in coda non si aggiorna, si pubblica di nuovo. `showForResult` aspetta come `show` un host attivo: con uno stato che nessun host disegna non ritorna mai. Lo scadere del `TimedOut` non è lo scadere dell'operazione.

## L'avviso con un'azione sta in basso (F8.106, di serie)

**Cos'è.** Dalla F8.106 (D-90 di Alessio, M-109 di Pampa Mail) un avviso con almeno un'**azione in linea** — «Archiviata ·
Annulla» — compare **in basso**, vicino al pollice, invece che in cima: dopo uno scorrimento a metà lista, con una mano sola su
un telefono grande, un «Annulla» in alto è lontano. Un avviso che informa e basta («Posta aggiornata») **resta in alto** (dalla R39, M-171,
sotto la riga dei tasti della barra: sotto, «La conferma non copre la barra»). Nessuna app deve fare niente: Mail pubblica il suo avviso come prima e l'host montato in alto lo posa in basso.

```kotlin
enum class FluidNotificationPlacement { Automatic, Top, Bottom }

FluidNotification(…, placement = FluidNotificationPlacement.Automatic)   // ultimo parametro, di serie
fun Modifier.fluidNotificationAvoidance(): Modifier                       // un pezzo in basso che la card non copre
```

| avviso | dove sta |
|---|---|
| con `inlineActions` (l'«Annulla»), `placement` di serie | **in basso** |
| senza `inlineActions` ma con `actions` (si vedono solo a card aperta) | in alto, come sempre |
| senza nessuna azione (una conferma: «Messaggio spostato»), `placement` di serie | in alto, **sotto la riga dei tasti della barra** (R39 · M-171) |
| `placement = Top` / `Bottom` | dove dice, azioni o no |
| con una `source` risolta (l'avviso che nasce dal tasto) | vicino al tasto: il posto non conta |

**La conferma non copre la barra (R39 · M-171, Pampa Mail).** Fino alla R38 la card in alto si posava 8 dp sotto la barra
di stato, cioè sopra la riga dei tasti della barra: per i suoi secondi di lettura il dito su Indietro o su un'azione della
barra toccava la card. Ora una card che non ha niente da far fare (nessuna azione, né in linea né all'apertura, e
`placement` di serie) si posa **8 dp sotto la riga dei tasti** (`FluidScreenDefaults.ControlRowHeight`, 46 dp, più la fascia
della capsula delle schede in alto se l'host ci sta dentro): copre il titolo grande o la prima riga del contenuto, mai
Indietro e le azioni. Una card con azioni resta in cima (chi la legge ha qualcosa da fare lì) e così una con
`placement = Top`, che resta il modo per avere il posto di prima. Il tocco fuori dalla card passava già sotto: l'host non
prende niente fuori dalla card. Prova `R39M171NotificationTopBarTest` (sample: Indietro e l'azione toccati col dito, a card
in scena). Da sapere: l'host sta alla radice e non sa se la schermata ha una barra; una schermata senza barra vede la
conferma 46 dp più in basso.

**Dove si posa in basso.** Il fondo della card sta **8 dp sopra il pezzo più alto** fra quelli in basso che le stanno sotto in
larghezza; senza niente in basso, **16 dp sopra i tasti di sistema** (dove si posa una capsula), e mai meno di **8 dp sopra la
tastiera** o un bordo sicuro. Ai lati 12 dp oltre i bordi sicuri. La card è larga al più 560 dp e centrata. Lo stesso riquadro
serve per disegnarla e per stabilire quali pezzi deve evitare.

| caso | la card |
|---|---|
| pillola delle schede (anche piegata nella sua forma piccola) | 8 dp sopra la pillola; scorre la lista, la pillola si piega e la card la segue |
| mini player sopra la pillola (Fluidify, l'accessorio di `FluidFloatingTabBar`) | 8 dp sopra il mini player: conta tutta la tab bar, accessorio compreso |
| barra in basso di una pagina (`FluidToolbarBar.Bottom`) o capsula (`FluidFloatingCapsule`, la selezione) | 8 dp sopra la barra o la capsula |
| tastiera aperta (la barra sopra la tastiera, il campo di ricerca in basso) | 8 dp sopra la barra che sta sulla tastiera, o 8 dp sopra la tastiera se non c'è niente |
| tasti di sistema a tre tasti, bordi sicuri | sopra di loro (16 dp sopra la barra dei tasti) |
| telefono in orizzontale | come in verticale; con la tastiera aperta vedi «Con la tastiera» qui sotto (F8.120): mai sopra il campo, compatta su una riga, o in attesa |
| tablet con la barra laterale (`FluidAdaptiveNavigation`) | in basso **nella colonna del contenuto**, centrata e larga al massimo 560 dp. Sotto i 280 dp di colonna si usa la finestra |
| un tasto flottante dell'app | solo se l'app mette `Modifier.fluidNotificationAvoidance()` sul tasto; e conta solo se sta sotto la card in larghezza |

**Come lo sa.** L'host sta alla radice e non vede la pagina. Sono i pezzi a dirgli dove stanno, nelle coordinate della finestra, sullo
stato che la radice offre già (`LocalFluidNotificationHostState`): `FluidFloatingTabBar`, `FluidToolbarBar.Bottom` e `.Keyboard`, la
riga di ricerca in basso (`FluidToolbarSearchOverlay`, non quando è nascosta) e `FluidFloatingCapsule` lo fanno da sé; la navigazione
adattiva dice la colonna. Un pezzo di una pagina **preparata o nascosta** (`LocalFluidPagePreparing`) o di una rotta che non è davanti
(`LocalFluidRouteFront`) non dice niente, e un pezzo che esce dalla composizione si toglie. Tutto si legge nel layout della card: una tab
bar che si piega o una tastiera che sale spostano la card senza ricomporre.

**Comportamento.**

- **Si decide all'entrata e non cambia fino all'uscita.** `updateCurrent` che toglie l'«Annulla» scaduto non sposta la card in alto.
- **Entra ed esce dal basso** (lo slide di un terzo e di un quarto della sua altezza, ma verso il fondo) e la sagoma cresce dal bordo di sotto:
  l'«Annulla» si vede dal primo fotogramma. Con il **movimento ridotto** nessun viaggio, come in alto.
- **Il gesto è lo specchio** di quello in alto: tirata **su** (verso il centro) si apre, spinta **giù** (verso il bordo) se ne va; stessi numeri,
  stesse soglie e stesso tick. L'allungamento cresce verso l'alto, dalla parte del dito.
- **Due di fila con lo stesso `replaceGroup`** («Archiviata» due volte): la seconda prende il posto della prima, in basso. Una dopo l'altra
  senza gruppo (FIFO): ognuna nel suo posto, la prima in basso e la seconda in alto se non ha azioni.
- **Un dito sopra** ferma il conto come in alto; **TalkBack** la annuncia come in alto (`paneTitle`, `liveRegion` gentile, «Espandi» e
  «Chiudi»); il tasto «Annulla» è un `FluidGlassButton` da almeno 48 dp.
- **La lista sotto scorre**: la card non prende i tocchi fuori dalla sua sagoma.

**Trappole.**

- *`fluidNotificationAvoidance` su un contenitore largo quanto lo schermo*: conta il bordo alto, quindi la card salirebbe troppo. Va sul vetro
  del pezzo. Un riquadro più alto di mezza finestra o nella metà alta è ignorato (non è «in basso»). Con la tastiera aperta la metà
  è quella della fascia sopra la tastiera (F8.120).
- *La pillola nascosta del tutto* (`FluidFloatingTabBar` sostituita o minimizzata fuori schermo) può ancora contare: il suo riquadro
  resta quello in cui è posata. Limite noto.
- *Un visore a tutto schermo sopra la tab bar*: la tab bar della pagina sotto è ancora composta e conta. La card sale un po' più del necessario,
  non copre niente.
- *Un'app che vuole la card in alto anche con un «Annulla»*: `placement = FluidNotificationPlacement.Top`.

**Versione.** 4.0.0 (F8.106). Nessuna firma cambiata: `placement` è l'ultimo parametro con default, `FluidNotificationHost` ha la firma di prima.
**Da sapere (cambia a vista):** un avviso con un'azione in linea che prima stava in alto ora sta in basso.

### Con la tastiera: il campo non si copre, la riga compatta (F8.120, di serie)

**Il difetto.** W3 di Fluidify sul Tab S9 (R30): in orizzontale la persona toglie una voce dalle ricerche recenti, l'avviso con
«Annulla» sale in basso; poi tocca il campo di ricerca, che in Fluidify sta nella tab bar in basso e sale con la tastiera
(`imePadding()`). L'avviso, alto due righe, **copriva il campo**. La causa: un pezzo in basso contava solo se stava nella metà bassa
della **finestra**; con PixelBoard alta quasi mezzo schermo la barra agganciata sopra la tastiera finiva nella metà alta, e la card la
ignorava.

```kotlin
fun Modifier.fluidNotificationFocusedField(): Modifier   // un campo che la card non copre mentre ha il fuoco
```

| caso, tastiera aperta | la card |
|---|---|
| una barra agganciata sopra la tastiera (la tab bar in ricerca di Fluidify, `FluidToolbarBar.Keyboard`) | 8 dp sopra la barra: «in basso» vuol dire nella metà bassa della **fascia sopra la tastiera** |
| un pezzo rimasto dietro la tastiera (una pillola che non sale) | non conta: la card sta 8 dp sopra la tastiera |
| il campo con il fuoco (`FluidTextField`, il campo di `FluidSearchField`, `FluidComposerField`, o un campo dell'app con `fluidNotificationFocusedField()`) | non si copre mai: la card va nel tratto libero più basso fra la barra di stato e i pezzi in basso, sopra o sotto il campo, a 8 dp |
| la card piena prende più di **un terzo** del tratto (il Tab S9 in orizzontale: 136 dp su ~300) | **compatta su una riga**: il testo (titolo sopra, se c'è; una riga ciascuno, coi puntini), l'«Annulla» da 48 dp e la ×, alta 64 dp, come i banner di iOS sopra la tastiera; senza la tessera dell'icona |
| la card piena non ci sta, anche senza tastiera | compatta |
| non c'è posto nemmeno per la riga compatta (telefono in orizzontale con la tastiera e la barra agganciata) | **aspetta**: non si posa (niente da vedere, da toccare né da leggere), il suo tempo di lettura si ferma, e compare appena c'è posto (la tastiera che scende, lo schermo che gira), con almeno 1,5 s davanti |
| la tastiera scende | torna piena, 8 dp sopra la barra |
| la card aperta a mano (tirata su) | piena; se non ci sta, sale fino alla barra di stato come in F8.106, ma mai sotto la tastiera |

**Perché aspettare e non coprire.** Coprire il campo che si sta usando è escluso. La barra agganciata sopra la tastiera di solito
contiene il campo, e da fuori non si sa quale parte: coprirla vuol dire coprire il campo. In alto la card coprirebbe la pagina ma
starebbe lontana dal pollice e dalla tastiera, e in un telefono in orizzontale la fascia sopra la tastiera è tutta lì. Così l'«Annulla»
non si perde: aspetta, col suo tempo fermo, e si vede appena c'è posto.

**Come lo sa.** Un campo con il fuoco lo dice all'host come i pezzi in basso, ma solo **finché ha il fuoco** (`FocusEventModifierNode`).
La forma la decide il layout dell'host (`fluidNotificationBottomSlot`, pura), con le altezze naturali delle due forme che la card scrive
quando si misura (prima della molla di `animateContentSize`); la card la compone al fotogramma dopo, e la molla dell'altezza fa il resto.

**Trappole.**

- *Un editor a tutta pagina* (un campo più alto di mezza finestra) non conta: la card ne copre la parte bassa, come prima. Un
  `BasicTextField` dell'app che sta in una barra registrata (la tab bar, la barra sopra la tastiera) non ha bisogno di niente.
- *Un campo dell'app fuori da una barra*: senza `fluidNotificationFocusedField()` la card non lo vede.
- *La forma compatta* c'è solo per la card in basso con un'azione in linea; una card senza azioni è già di una riga.

**Versione.** 4.0.0 (F8.120). Nessuna firma cambiata; `fluidNotificationFocusedField` è nuovo.

## L'avviso che nasce dal tasto (F6B.4, non di serie)

**Cos'è.** Un campo in coda a `FluidNotification`, `source: FluidTransitionSource? = null`, con tre preset. Con la
sorgente la card **non scende dall'alto**: nasce dal vetro del tasto che l'ha pubblicata. La faccia del tasto si spegne
mentre la goccia si raccoglie, la goccia va al punto di posa vicino al tasto (sotto la barra in alto, sopra quella in
basso: scelta di Alessio) e la card si apre attorno a lei col testo sfocato e piegato dalla lente; poi si posa. All'uscita
torna nel tasto se il tasto è ancora lì, altrimenti scivola via come le notifiche di sempre. È il viaggio in tre tempi del
popover di F5B.1 (raccolta, viaggio, posa; testo leggibile a 167–183 ms e nitido a 267 ms; rientro in 250 ms), estratto in
un punto comune (`FluidSourceJourney`) e usato dalla coda delle notifiche: la strada (a) del piano.

**Non è di serie.** Dopo i video del 21 novembre Alessio l'ha giudicato «troppo invasivo» per «Invia» e «Annulla»: lì il
riscontro è il tasto che diventa il contatore (sotto). L'avviso dal tasto resta per chi vuole un avviso **con testo**
legato a un tasto: un esito da spiegare in una frase, un promemoria con un'azione.

```kotlin
val host = LocalFluidNotificationHostState.current
val archive = rememberFluidToolbarTransitionSource("archivia")       // il tasto «archivia» della barra di questa pagina
scope.launch {
  host?.show(FluidNotification.undo("Conversazione archiviata", seconds = 5, onUndo = ripristina,
    source = archive, group = "posta"))
}
```

| preset | che cosa è |
|---|---|
| `FluidNotification.undo(title, seconds, onUndo, source, group, id, message, undoLabel)` | un solo «Annulla» in linea, con attorno un **anello che si svuota** (scelta di Alessio) in `seconds` secondi; il tempo di lettura comprende quello per vedere l'esito dopo la scadenza |
| `FluidNotification.result(success, title, message, source, id)` | un esito, col tono `Success` o `Error` |
| `FluidNotification.reminder(action, title, message, source, id)` | un promemoria con l'azione già in linea, a card chiusa |

**Comportamento.**
- **La sorgente si legge quando si pubblica**: riquadro e forma del tasto in quel momento restano con la richiesta anche
  mentre aspetta in coda, quindi l'avviso nasce dal punto giusto anche se la pagina si è già chiusa (il compositore). Quando
  arriva il suo turno prova a prendere in consegna il tasto; alla chiusura cerca la sua posizione attuale.
- **L'anello** attorno a un'azione in linea viene da `FluidNotificationAction(label, onClick, countdown)` con un
  `FluidNotificationCountdown(durationMillis, startedAtElapsedRealtimeMillis)`, sullo stesso orologio di
  `SystemClock.elapsedRealtime()`. L'anello **non** cambia né il tempo di lettura né la disponibilità dell'azione: la
  scadenza resta dell'app, che toglie l'azione con `updateCurrent` e la rivalida nel callback (vedi sopra).
- La coda, i gruppi, `showForResult` e `updateCurrent` sono quelli di sempre: con `source = null` (di serie) la card è
  quella di prima, al pixel.

**Trappole.** `rememberFluidToolbarTransitionSource(id)` va chiamata nella composizione della pagina che dichiara la barra:
in un'altra pagina l'`id` è un altro tasto. Una sorgente che a pubblicazione non si risolve (il tasto non è posato) dà la
card di sempre: dall'alto, o dal basso se ha un'azione in linea (F8.106; i preset `undo` e `reminder` ne hanno una).

## Il contatore nel tasto (F6B.4, di serie)

Per «Annulla invio» l'engine non pubblica una notifica: dopo l'invio la pagina si chiude (lo fa l'app) e **un tasto della
pagina sotto diventa «Annulla»**, nello stesso vetro e con lo stesso `id`, e si riempie col tempo che resta; a tempo
scaduto torna com'era. È `FluidUndoCountdown` sui tasti della barra, della capsula e su `FluidActionButton`:

```kotlin
val timing = remember(startedAt) { if (startedAt < 0) null else FluidNotificationCountdown(8_000, startedAt) }
val countdown = timing?.let { rememberFluidUndoCountdownState(it) }
primary("nuova", FluidIcons.Add, "Nuova mail", onClick = scrivi,
  undo = countdown?.let { FluidUndoCountdown(it, onUndo = riapriBozza, accessibilityLabel = "Annulla invio") })
```

`FluidUndoCountdownState(timing)` dice se la finestra è aperta (`isActive`) e accetta un solo annullamento (`undo`), anche
dopo una ricreazione. Il tasto è un'area viva gentile («Annulla invio, 6 secondi»). La sezione completa è in
[toolbar.md](toolbar.md), «Il contatore Annulla»; la famiglia in [elementi-dinamici.md](elementi-dinamici.md). La scena
della galleria: «Elementi dinamici» → «Invia» (anche dalla voce «Avvisi con azione»).

## Token, costanti, Defaults

Non c'è un `object …Defaults` pubblico: le costanti del gesto (`NotificationExpandDistanceDp`, `NotificationDismissDistanceDp`,
`NotificationFlingVelocityDpPerSecond`, `NotificationPullDimensionDp`, `NotificationResumeFloorMillis`, …) sono `internal`, e i numeri di sopra sono quelli del
sorgente. Quello che un'app può regolare è nel dato: `FluidNotification.durationMillis` (6 000 ms di serie, mai meno di 1 500 effettivi) e `tone`.

## Cosa è verificato dai test

- `FluidNotificationHostStateTest` (engine-ui): la coda è FIFO e deduplica gli `id` in coda o a vista; la scadenza chiude la card in scena; un host inattivo
  non presenta né avvia il conto; il budget di lettura si ferma mentre l'host è inattivo; un messaggio senza `id` o senza testo è rifiutato; il riavvio
  dell'host tiene la richiesta corrente non presentata davanti alle altre.
- `FluidNotificationGestureTest` (engine-ui): le decisioni al rilascio (oltre la soglia apre; la spinta batte la distanza; il ripensamento torna; una card aperta
  non si riapre), la curva elastica e l'allungamento (zero con il movimento ridotto), l'isteresi, il tempo minimo dopo il rilascio, il conto fermo sotto un dito,
  una card aperta che non scade mai ma si chiude, una chiusura che arriva anche a dito sceso, il dito sulla card sbagliata, **il ritorno che non oltrepassa
  visibilmente il riposo**.
- `FluidNotificationDragTest` (sample, Robolectric): trascinare in su oltre la soglia lancia via e lascia il posto alla seguente; uno corto torna; in giù apre con le azioni e
  non scade più; il tasto di chiusura chiude; un trascinamento che parte dal tasto non è un tocco; l'azione di una card aperta la esegue e chiude; le azioni di accessibilità
  aprono e chiudono; un dito fermo ferma il conto e al rilascio riparte; con il vetro si comporta come senza.
- `FluidNotificationOutcomeTest` (`engine-ui`, 10; 3.1.0): la sostituzione durante l'uscita non aspetta l'handshake della vecchia; sostituisce anche le richieste in coda senza toccare altri gruppi; **un doppio tocco esegue il callback una volta
  sola** con esito condiviso; **un click arrivato dopo la sostituzione non esegue il callback**; la scadenza dell'app toglie l'azione durante la tenuta senza riavviare il timeout; update e rifiuto di identità diversa; il riavvio
  dell'host riconsegna la card non presentata e conserva l'esito; un'azione prima dell'handshake non lascia la consegna sospesa. `FluidNotificationDragTest` (sample) in più: le azioni in linea sono accessibili subito al 200%, in scuro e
  a movimento ridotto; un trascinamento dal tasto non esegue l'azione; `updateCurrent` toglie subito l'azione scaduta senza espandere la card.
- `FluidHostContentColorTest`: il titolo ha il colore della superficie sul tema scuro.
- `FluidNotificationSourceTest` (engine-ui, F6B.4): la posa sotto una sorgente in alto e sopra una in basso, la card
  dentro lo schermo in uno spazio stretto, un solo «Annulla» per tutti gli osservatori, l'anello che non tocca il tempo di
  lettura, un solo «Annulla» per un'operazione di massa; `FluidNotificationSourceFramesTest` (sample, Robolectric): la
  sorgente letta alla pubblicazione anche se il tasto sparisce mentre la richiesta è in coda, con l'host e il modificatore veri; `FluidNotificationSourceTraceTest`: le tracce `avviso-dal-tasto`,
  `avviso-annulla-torna`, `avviso-sorgente-sparita` (`tools/glassbench/traces/f6b/`).
- `FluidUndoCountdownTest`, `FluidUndoCountdownUiTest` e `FluidUndoCountdownTraceTest` (F6B.4): il contatore nel tasto, un
  solo annullamento, la ricreazione, l'area viva, le tracce `invia-composto`, `annulla-contatore`, `annulla-scade`.
- `FluidDynamicElementsUiTest` (sample, F6B.12): la scena «avviso» della galleria (l'avviso dal tasto con «Annulla» e
  l'esito negativo) e la scena «invia».
- `FluidNotificationPlacementTest` (engine-ui, F8.106): quale avviso va in basso (azione in linea sì, solo `actions` no, la scelta
  esplicita vince, i preset, le chiamate di prima con `Automatic`), quanto sale (8 dp sopra il pezzo più alto, la tastiera se è più
  alta, un pezzo che non sta sotto la card o nella metà alta non conta) e in quale colonna sta. `F8p106BottomNoticeTest` (sample,
  Robolectric, con l'host alla radice come nelle app): in basso 8 dp sopra la pillola col mini player, 8 dp sopra la tastiera, segue
  la pillola che si piega, il gesto specchiato (giù chiude, su apre), `updateCurrent` non la sposta, due di fila, movimento ridotto,
  in orizzontale, sul tablet nella colonna; guardie: l'avviso senza azione resta in alto, 8 dp sotto la riga dei tasti della barra dalla R39 (M-171), la pillola e il
  mini player restano toccabili, «Annulla» ≥ 48 dp e area viva, il dito ferma il conto. `F8BalanceTest.f8p106`: il bilancio del
  vetro della scena (`f8p106.bilancio`, F8.106b). `F8p106NoticeSceneTest`: la scena della
  galleria «Avvisi in basso».
- `FluidNotificationKeyboardTest` (engine-ui, F8.120): con la tastiera la barra agganciata sopra di lei conta anche nella metà alta
  della finestra, un pezzo dietro la tastiera no; il tratto libero più basso, il campo con il fuoco saltato, la forma compatta oltre
  un terzo del tratto (solo a tastiera aperta) o quando la piena non ci sta, l'attesa senza posto. `F8p120KeyboardNoticeTest`
  (sample, Robolectric, la radice di Fluidify in ricerca sul Tab S9 in orizzontale): la tastiera che sale dopo l'avviso non gli fa
  coprire la barra col campo, la card compatta su una riga con «Annulla» da 48 dp, un campo con il fuoco nella pagina non finisce
  sotto, senza posto la card aspetta col tempo fermo e compare a tastiera chiusa; guardie: piena a tastiera chiusa, di nuovo piena
  quando la tastiera scende, un campo in alto o senza fuoco non la sposta.

**Non è provato**: l'aspetto del vetro, i fotogrammi dell'arrivo e dell'uscita, TalkBack su un dispositivo, e il comportamento reale a fotogrammi (è la ragione per cui i
numeri del gesto sono funzioni pure: il resto si guarda in mano).

## Dove guardare

`engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidNotification.kt` (un solo file): i tipi (`FluidNotification`, `FluidNotificationTone`,
`FluidNotificationAction`, `FluidNotificationDelivery`), la coda e il tempo di lettura (`FluidNotificationHostState`, `runQueue`, `awaitDismissalOrActiveTimeout`),
`FluidNotificationHost`, i colori dei toni, **le funzioni pure del gesto** (`fluidNotificationRelease`, la curva, l'allungamento, la velocità di ritorno), `FluidNotificationDragState`,
`FluidNotificationCard`. L'avviso dal tasto è in `FluidNotificationSource.kt` (la lettura della sorgente, la card in viaggio,
l'anello attorno all'azione) con il viaggio comune `FluidSourceJourney`; il contatore nel tasto in `FluidUndoCountdown.kt`.
La card in basso (F8.106) è in `FluidNotificationPlacement.kt`: le regole pure (`fluidNotificationBottomRoom`, `fluidNotificationColumnSpan`),
`fluidNotificationAvoidance` e il layout della card in basso; `FluidNotificationPlacement` e `fluidNotificationAtBottom` stanno in
`FluidNotification.kt`. Con la tastiera (F8.120) nello stesso file: `fluidNotificationBottomSlot` (pura), `fluidNotificationFocusedField`
e `FluidNotificationBottomForm`; la riga compatta (`FluidNotificationCompactRow`) e l'attesa (`setWaiting`) in `FluidNotification.kt`. Scena della galleria: Elementi nuovi → F8.106 «Avvisi in basso» (`sample/…/novita/F8p106Scenes.kt`).
Sample che la usano: `ChromeTab.kt` («Notifica in-app», «Notifica da aprire»), `MaterialTab.kt` (una notifica con un'azione e 60 s di durata, per guardarla
sul vetro), `GalleryActivity.kt` (l'host alla radice). Catalogo delle firme: [api/menu-modali.md](../api/menu-modali.md).
