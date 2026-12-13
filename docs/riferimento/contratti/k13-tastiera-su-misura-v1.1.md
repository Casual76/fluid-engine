<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/contratti/k13-tastiera-su-misura-v1.1.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

<!--
  COPIA DI RIFERIMENTO del contratto «Tastiera su misura» v1.1 (versione 3 della Fluid Keyboard, 13 dicembre 2026,
  bloccata), con le aggiunte P1…P7 di T15.2b (D-112 e D-113) accettate dall'engine il 13/12.
  Origine: Fluid-keyboard v3 (lo stesso testo di k13-tastiera-su-misura-v1.1.md dei materiali R38).
  Sotto questa intestazione il testo è identico all'originale, byte per byte (SHA-256 del testo:
  f72d5c8b3d19b9cc5c8fce4d5847f1e30c9d81242608d5d2f11e9a3ae31da30d; lo controlla K13ApiTest di engine-ime-link).
  Non si modifica qui: un cambio passa dalla tastiera e fa una versione nuova del contratto e del modulo (§ 7).
  Il modulo che lo realizza è engine-ime-link v1.1; la scheda è ../moduli/ime-link.md.
-->
# Contratto «Tastiera su misura» · v1.1

Versione 3 della Fluid Keyboard, 13 dicembre 2026. È la v1 (approvata dall'engine e da PampAI il 12/12) con le aggiunte
della **1.1**: le proposte P1…P7 del secondo giro del prototipo (T15.2b, D-112 e D-113), accettate dall'engine il 13/12.
Viene da D-107 e K-13. La copia di riferimento sta nell'engine, insieme al modulo `engine-ime-link`. **Il contratto e il
modulo hanno lo stesso numero di versione**, così le app e la tastiera vanno di pari passo con ogni release.

Le parti nuove della 1.1 sono segnate «(1.1)». Il prototipo che le mostra è `design/T15/modo-aria.html`, con i conti di
leggibilità in `design/T15/NOTE.md`.

## 0. In breve

- Un'app Pampa può chiedere alla tastiera di **vestirsi col suo stile** mentre il suo campo è a fuoco. Può farlo anche
  in modo pesante, ma soprattutto visivo (§ 3). **Non è obbligatorio**: come usarlo lo decide l'app.
- Se l'app ha una **dettatura sua**, la tastiera e l'app fanno **una sessione sola**: un microfono, gli stessi stati
  nello stesso momento, lo stesso aspetto (§ 4).
- **Lingua, stile e vocabolario della dettatura** stanno nella tastiera, che è l'unica fonte sul telefono. Le app
  Pampa li leggono da lì (§ 5).
- **In dettatura la zona dei tasti può diventare dell'app** (1.1): l'app ci disegna le parole dette, e toccandole
  entrano così come sono (§ 4.4).
- **Ci si fida solo fra app firmate Pampa**, in tutte e due le direzioni. Nel canale passano solo comandi, stato,
  livello e due misure della finestra della tastiera, mai testo o dati dell'utente (§ 6).

Le parole «deve», «può» e «mai» hanno il loro senso pieno.

## 1. Chi c'è

**Il certificato Pampa:** `CN=Pampa, O=PampaStore, C=IT`, SHA-256
`825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`. Sta nel modulo, in un posto solo.

**Come ci si fida, nei due versi:**

| Chi controlla | Chi è controllato | Regola |
|---|---|---|
| la tastiera | l'app collegata | **basta la firma**, senza elenco. Qualsiasi app firmata col certificato Pampa può usare il contratto, così un'app nuova non chiede un modulo nuovo. Il primo caso è PampAI (`dev.pampa.pampai`, `dev.pampa.pampai.debug`) |
| l'app | l'IME attivo | **firma e un elenco** dei pacchetti tastiera, che sta nel modulo: `dev.pampa.keyboard` e `dev.pampa.keyboard.debug`. `dev.pampa.keyboard.misure` no |

**Le varianti di prova sono firmate col certificato Pampa.** Non ci si fida mai di un nome di pacchetto da solo.
- La tastiera lo fa già. La variante `.debug` è firmata con `pampa.jks` quando la chiave è sul PC.
- Dove la chiave non c'è (la VM, per esempio), la `.debug` prende la chiave di debug di Android. Quella chiave ce l'ha
  chiunque, quindi la variante non è affidabile e il contratto con lei resta spento, dai due lati.
- `.misure` è firmata sempre con la chiave di debug, quindi non vale mai.
- Lo stesso vale per le varianti di prova delle app (K-03 lo chiede già a PampAI).

**La visibilità dei pacchetti (Android 11+)**, che serve per controllare le firme:
- **la tastiera vede l'app collegata** senza dichiarare niente: Android dà a un'IME la vista dell'app a cui sta
  scrivendo, e a un provider la vista di chi lo chiama;
- **l'app non è detto che veda la tastiera.** Il manifest del modulo porta le `<queries>` coi pacchetti tastiera, e
  arrivano all'app con l'unione dei manifest;
- **il controllo:**
  - da Android 9 è `PackageManager.hasSigningCertificate(uid o pacchetto, impronta, CERT_INPUT_SHA256)`, che regge
    anche la rotazione della chiave;
  - su Android 8 (la tastiera parte da `minSdk 26`) il modulo confronta l'impronta SHA-256 dell'unico firmatario.

  Le due viste si provano sul telefono in T15.2.

## 2. Come un campo si dichiara

Tutto passa da `EditorInfo.privateImeOptions`. È una stringa, quindi funziona:

- con le View (`EditText.setPrivateImeOptions` oppure `onCreateInputConnection`);
- con Compose (`KeyboardOptions(platformImeOptions = PlatformImeOptions(privateImeOptions = …))`). Gli `extras` di
  `EditorInfo` da Compose non si raggiungono, quindi non si usano.

Per convenzione di Android la stringa contiene **gettoni separati da virgole**, ognuno col prefisso del suo
proprietario. Il contratto ne definisce due:

| Gettone | Cosa dice |
|---|---|
| `dev.pampa.keyboard.look=1;…` | l'aspetto che l'app chiede (§ 3) |
| `dev.pampa.voice=1` | il campo ha una dettatura sua e vuole la sessione unica (§ 4) |

Si possono usare insieme, da soli, o accanto a gettoni di altre tastiere. Dentro i gettoni del contratto **non ci
sono virgole né spazi**.

**Il modulo scrive e legge la stringa.** Le app usano il costruttore (`FluidKeyboardLook` e un aiuto per
`dev.pampa.voice`), la tastiera usa il lettore. Nessuno scrive la stringa a mano.

**Con Compose fa tutto il modulo:** dichiarare il campo, ricevere i comandi della tastiera e cambiare l'aspetto.
- Per ricevere i comandi usa `InterceptPlatformTextInput`, che oggi è sperimentale. Le app non lo usano direttamente:
  se una versione di Compose lo cambia, lo assorbe il modulo, che ha la stessa versione del contratto.
- Per le View c'è l'aiuto equivalente.

## 3. L'aspetto

### 3.1 La forma della stringa (proposta)

```
dev.pampa.keyboard.look=1;id:aria;mode:light;bed:glass;bedColors:40F4F1FA;bedFallback:73F4F1FA;under:FFE9D8F5/FFC9D6F2/FF7A5CFF;key:C7FFFFFF;fn:A6FFFFFF;ink:FF1B1E25;radius:10;accent:FF7A5CFF;bar:clear;pearl:off;tools:off;glow:aurora;glowBy:app
```

- Il primo campo dopo `=` è la versione (`1`). Seguono coppie `chiave:valore` separate da `;`.
- I colori sono 8 cifre esadecimali, `AARRGGBB`. Le liste si separano con `/`.
- Le misure sono numeri interi in dp.
- **Le chiavi con `d.` davanti valgono per la variante scura** (per esempio `d.key:CC2A2E38`).
- **Tetto: 1.024 caratteri** per tutto il gettone. La scrittura esatta la fissa il modulo: qui conta il significato
  delle chiavi.

### 3.2 Le chiavi della v1

Tutte facoltative. Una chiave che manca vuol dire «come la tastiera normale».

| Chiave | Valori | Cosa fa |
|---|---|---|
| `id` | lettere minuscole, cifre e `-`, al più 32 | il nome del campo per l'app (`aria`). Serve per le richieste e per i registri di prova. Non si mostra mai |
| `mode` | `light`, `dark` | quale variante usare per abbinarsi alla pagina. Senza `mode` la tastiera segue la sua impostazione |
| `bed` | `glass`, `clear`, `solid`, `gradient` | **il fondo:**<br>• `glass` è un velo traslucido. Dove il sistema lo permette, sfoca anche la pagina dietro con la sfocatura fra finestre;<br>• `clear` non disegna fondo: si vedono solo barra e tasti sopra la pagina dell'app;<br>• `solid` è un colore pieno;<br>• `gradient` è una sfumatura |
| `bedColors` | 1–4 colori | il colore di `solid`, i colori di `gradient`, la tinta del velo di `glass` |
| `bedAngle` | 0–359 | la direzione della sfumatura |
| `bedFallback` | 1 colore, anche traslucido | il velo di `glass` dove la sfocatura fra finestre non c'è. Questo vale **sui Samsung di Alessio sempre** (§ 3.7), e altrove con risparmio energetico, calore o «meno trasparenza». Senza `bedFallback` si usa il fondo normale della tastiera, che è opaco |
| `under` | 1–4 colori | i colori della pagina che sta **sotto** la tastiera. Con `clear` e `glass` la tastiera li usa per controllare la leggibilità (§ 3.3) |
| `key` / `fn` | colore | il riempimento dei tasti delle lettere / dei tasti funzione (Maiuscole, Cancella, 123, Invio a riposo) |
| `ink` / `fnInk` | colore | il colore dei caratteri e delle icone sui tasti |
| `edge` | colore | il filo intorno ai tasti |
| `press` | colore | il riempimento del tasto premuto |
| `radius` | 4–16 | gli angoli dei tasti. Oggi sono 9 |
| `style` | `netta`, `opale` | lo stile di partenza della tastiera. Le altre chiavi lo ritoccano. Oggi lo stile normale è `netta` |
| `accent` | colore | l'Invio quando è attivo, il suggerimento scelto, la tinta della Perla |
| `bar` | `normal`, `clear` | con `clear` la barra non ha fondo suo |
| `pearl` | `on`, `off` | la Perla di Aria nella barra |
| `tools` | `on`, `off` | gli strumenti di Aria della tastiera |
| `top` | 0–32 | il raggio degli angoli in alto, per continuare il foglio dell'app |
| `seam` | `none`, `line`, `shadow` | come la tastiera si stacca dalla pagina sopra |
| `glow` | `aurora` oppure 2–4 colori | i colori del fascio di luce della dettatura (`FluidVoiceGlow`, K-12) in questo campo |
| `glowBy` | `keyboard`, `app` | chi disegna la luce. Con `app`, la luce la disegna l'app dietro la tastiera (§ 3.7) e la tastiera non disegna il suo fascio, nemmeno in dettatura. Vale solo con `bed` `glass` o `clear` |

**Le parole suggerite e la correzione** non hanno una chiave: per spegnerle c'è già il segnale di Android
(`InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS`).

**La variante che manca.** Se l'app dà solo la chiara (o solo la scura) e la tastiera deve mostrare l'altra, usa la sua
normale con il solo `accent` e il solo `glow` dell'app. I colori non si ricavano a caso.

### 3.3 Cosa la tastiera garantisce sempre

- **Posizione e misura dei tasti non cambiano mai.** Righe, spazi, altezza scelta dall'utente, disposizione, lingua e
  zone dinamiche restano uguali. Le dita ci sono abituate. Gli angoli cambiano solo entro 4–16 dp.
- **I minimi di leggibilità.** Sono gli stessi controlli della tastiera di oggi (`KeyboardContrast`):
  - i caratteri contro il loro tasto ≥ 4,5:1;
  - ogni tasto si stacca dal fondo ≥ 1,2:1, col suo riempimento o col filo;
  - il simbolo dell'Invio contro l'`accent` ≥ 3:1. Se serve, la tastiera sceglie da sé fra simbolo chiaro e scuro.

  Con `clear` e `glass` la tastiera non vede la pagina (un'IME non può leggere i pixel delle altre finestre). Per questo
  controlla i tasti contro i colori di `under`. Senza `under` li controlla contro il caso peggiore, bianco e nero.
- **Se i colori non bastano, la tastiera li corregge**, in quest'ordine:
  1. scurisce o schiarisce i caratteri;
  2. rende i tasti più coprenti;
  3. aggiunge il filo.

  L'aspetto dell'app resta riconoscibile, ma si legge sempre.
- **L'accessibilità vince** (1.1, D-112). In tutti i casi la tastiera tiene i colori dell'aspetto.
  - Con il **movimento ridotto** toglie solo le animazioni dell'aspetto. Le trasparenze restano.
  - Con il **contrasto elevato** o con **«meno trasparenza»** (dove il telefono lo offre, per esempio «Riduci
    trasparenza» di One UI) toglie anche le trasparenze. Il fondo diventa coprente, col primo colore di `under` (o di
    `bedColors`), e i tasti si compongono sopra.
  - Il contrasto si legge con `UiModeManager.getContrast()` da Android 14. «Riduci trasparenza» di One UI non è
    un'API standard: si legge solo in lettura, con un ripiego quando la chiave non c'è (la tastiera la verifica in
    T15.3).
  - Quando la tastiera diventa coprente lo dice all'app con `canvas` (§ 4.4).
- **Dove l'aspetto non si applica mai:**
  - nei campi password e nei campi speciali (PIN, numeri, telefono, data, email, URL: D-62), e a schermo bloccato
    (§ 6.1);
  - in incognito, perché l'utente deve sempre vedere che è acceso;
  - se l'utente spegne l'interruttore «Lascia che le app Pampa cambino l'aspetto della tastiera», acceso di serie;
  - se la firma dell'app non torna (§ 6).
- **Errori.** Una versione che la tastiera non conosce fa ignorare tutto il gettone, e lo stesso vale per un gettone
  troppo lungo. Una chiave sconosciuta o un valore sbagliato fanno ignorare solo quella chiave.

### 3.4 Quando l'aspetto cambia

- La tastiera legge l'aspetto all'inizio del campo (`onStartInput`). Per cambiarlo mentre il campo è aperto, l'app
  usa l'aiuto del modulo: aggiorna la stringa e fa ripartire il campo (con le View e con Compose). Va bene per un
  cambio di stato della pagina, non per animare.
- Fra un aspetto e l'altro, e fra l'aspetto e la tastiera normale, la tastiera fa una dissolvenza breve (circa
  250 ms, come le transizioni di T14). Con il movimento ridotto il passaggio è immediato.

### 3.5 Cosa deve fare l'app

- **Sotto la tastiera si vede la vostra finestra.** Con `clear` e `glass` disegnate lo sfondo fino in fondo allo
  schermo (edge-to-edge, `WindowInsets.ime`), non solo sopra la tastiera. Altrimenti sotto i tasti resta il vuoto.
- **Seguite la tastiera mentre sale e scende.** Lo strato della luce e la fascia sfocata sotto la tastiera seguono
  `WindowInsets.ime` animato (`WindowInsetsAnimation`), non il suo valore finale. Altrimenti, mentre la tastiera sale,
  resta una fascia ferma.
- Date `under` con i colori veri della pagina in quel punto.
- Date `bedFallback` se usate `glass`.

### 3.6 La luce che continua sotto la tastiera

È il caso del riferimento: la luce del campo dell'app continua sotto la tastiera senza fermarsi al bordo. La proposta
dell'engine è **una luce sola**, non due fasci da tenere in passo fra due finestre:

- **La luce la disegna l'app**, dietro la tastiera e fino al bordo basso dello schermo. È la forma «dal bordo dello
  schermo» di `FluidVoiceGlow`, in uno strato che ignora gli inset dell'IME.
- **La tastiera è traslucida** (`bed` `glass` o `clear`) e dichiara `glowBy:app`. La luce dell'app si vede attraverso
  il fondo e fra i tasti. È continua, e ha lo stesso livello per costruzione, perché è una sola.
- **In dettatura** la tastiera non disegna il suo fascio. Nella barra mostra solo lo stato, senza capsula e con `ink`
  pieno (1.1), e tiene «Fine» e «Annulla». Il livello lo usa l'app per la sua luce. La zona dei tasti diventa dell'app
  (§ 4.4).
- **Con la tastiera coprente il fascio è della tastiera** (1.1). Quando la tastiera manda `canvas` con `false` (§ 4.4),
  in dettatura disegna lei il fascio (`FluidDictationGlow`) col `level` che riceve dall'app, come con `glowBy:keyboard`.
  L'app tiene la luce del suo campo.
- **In dettatura la luce resta sotto la barra della tastiera** (1.1, D-113), perché lì la tastiera scrive lo stato
  senza capsula. Durante `listening` e `processing`:
  - il fascio dell'app è spento fino al bordo basso della barra e si riaccende sfumando nei 64 dp sotto, senza un
    taglio dritto, a qualunque livello e anche mentre scorre in elaborazione. Il bordo basso della barra è il `top` di
    `canvas`. L'aiuto dell'engine lo fa da sé (`FluidDictationGlow` con un tetto, K-14);
  - la luce del campo (il bordo che si accende con la voce, la tenda che scende dal campo) nella fascia della barra
    resta dentro i colori di `under`;
  - la tastiera fa lo stesso col suo fascio, quando lo disegna lei.
- **La leggibilità:** l'app mette in `under` anche i colori della luce al massimo. La tastiera controlla i tasti
  contro quelli (§ 3.3), quindi i tasti smerigliati restano leggibili anche sopra la luce accesa.

### 3.7 Dove la sfocatura fra finestre non c'è

**Sul Galaxy S25 e sul Tab S9 di Alessio la sfocatura fra finestre non esiste.** L'engine l'ha letto il 4/12 (One UI 9):
`ro.surface_flinger.supports_background_blur` non è impostata, quindi `setBackgroundBlurRadius` non fa niente. Non
dipende da impostazioni di Alessio. Sui Pixel e sull'emulatore invece funziona.

La luce di § 3.6 funziona lo stesso: la finestra della tastiera è già trasparente, e il fondo lo disegna la tastiera
dentro di sé. Sui Samsung quindi `glass` diventa il velo traslucido di `bedFallback`, e la luce dell'app passa
attraverso, nitida invece che sfocata.

**Il consiglio per le app:** se volete l'effetto vetro anche sui Samsung, **sfocate voi la vostra pagina** nella zona
sotto la tastiera, dentro la vostra finestra. È la sfocatura di Fluid Glass, che sui Samsung funziona. Così la tastiera
traslucida sta sopra una pagina già sfocata, con la luce, e l'effetto è lo stesso dappertutto.

### 3.8 Oltre la v1

Immagini, fondi animati, caratteri diversi, tasti speciali, altezze diverse: **non sono nella v1**. L'app li chiede
all'engine con una richiesta numerata. L'engine la gira alla tastiera, che la valuta caso per caso. Se va bene per più
app, diventa una chiave nuova della versione dopo.

## 4. La dettatura in sincronia

### 4.1 I due casi

1. **L'app non ha una dettatura sua.** Nel suo campo vale la dettatura della tastiera (K-01), come in ogni app. L'app
   può solo scegliere i colori del fascio (`glow`).
2. **L'app ha una dettatura sua** e lo dichiara con `dev.pampa.voice=1`. Allora la tastiera e l'app fanno **una
   sessione sola**:
   - **il microfono è dell'app.** La tastiera in quel campo non apre mai `AudioRecord` né un riconoscitore suo. Il suo
     tasto microfono comanda la dettatura dell'app;
   - **il testo lo scrive l'app** nel suo campo, come vuole. Alla tastiera non arriva;
   - **lo stato è uno solo.** Se la dettatura parte dal pulsante dell'app, la tastiera mostra subito lo stesso stato.
     Se parte dal tasto della tastiera, l'app fa lo stesso;
   - **l'aspetto è lo stesso.** Il fascio (`FluidVoiceGlow`, K-12), il testo dal vivo e il microfono vengono
     dall'engine. Le app li usano e non ne disegnano di loro, così se cambia uno cambiano tutti;
   - **la luce è una sola.** Con `glowBy:app` la disegna l'app e la tastiera no (§ 3.6). Con `glowBy:keyboard` la
     disegna la tastiera col `level` che riceve dall'app.

### 4.2 Il canale

È quello dell'IME, legato al campo a fuoco: esiste solo mentre quel campo è attivo, e non serve un servizio in più.

| Direzione | Chiamata | Azione (`dev.pampa.voice.` + …) | Dati nel `Bundle` |
|---|---|---|---|
| tastiera → app | `InputConnection.performPrivateCommand` | `query`: «a che punto sei?», all'inizio del campo | `incognito: true`, solo in incognito (§ 6.1) |
| | | `listen`: avvia o continua l'ascolto | `incognito: true`, solo in incognito |
| | | `stop`: chiudi e scrivi quello che è stato detto | — |
| | | `cancel`: butta via | — |
| | | `settings`: le impostazioni della voce sono cambiate (§ 5) | `revision` (long) |
| | | `canvas` (1.1): di chi è la zona dei tasti in dettatura (§ 4.4) | `value: true` con `top` e `bottom` (int, px, misurati come in § 4.4), oppure `value: false` |
| app → tastiera | `InputMethodManager.sendAppPrivateCommand` → `onAppPrivateCommand` | `state` | `value`: `idle`, `listening`, `processing`, `done`, `error`; `session` (int); `error` solo con `error` |
| | | `level` | `value`: da 0 a 1; `session` |

- **Gli stati** sono gli stessi della dettatura della tastiera, e li descrive il modulo una volta sola: tempi, suoni e
  vibrazioni compresi.
- **`level`** arriva solo durante `listening`, **al più 20 volte al secondo**. Il fascio ha già attacco e rilascio
  suoi, quindi 15–20 bastano. L'aiuto dell'engine limita da sé la frequenza.
- **`session`** cresce a ogni ascolto nuovo. La tastiera tiene l'ultima e ignora i messaggi delle sessioni vecchie.
- **I codici di errore:** `mic_denied`, `busy`, `network`, `no_speech`, `too_long`, `unavailable`. La tastiera mostra
  una frase breve sua per ognuno.
- **Da `listening` o da `processing` direttamente a `done`** (1.1) è un passaggio normale. Succede quando l'utente
  tocca le parole dette (§ 4.4): l'app scrive il testo così com'è e non aspetta Aria. La tastiera torna ai tasti.

### 4.3 I tempi e i casi limite

- **All'inizio del campo** la tastiera manda `query` e l'app risponde con `state`. Se l'app sta già ascoltando, la
  tastiera mostra subito il fascio.
- **L'app non risponde.** Se dopo un `listen` non arriva uno `state` entro 1 s, la tastiera torna a riposo e mostra
  «L'app non risponde». Non apre un microfono suo al posto dell'app.
- **Il livello non arriva più.** Se durante `listening` non arriva un `level` per 500 ms, il fascio scende a riposo da
  solo. Torna su al prossimo `level`.
- **Mentre l'app scrive**, la tastiera chiude la sua composizione (`finishComposingText`) quando arriva `listening`, e
  mette in pausa suggerimenti e correzione fino a `done`, `idle` o `error`. Poi riparte dal cursore nuovo. Così la
  tastiera e l'app non si contendono il testo.
- **Se la tastiera si chiude**, non manda niente: la dettatura dell'app va avanti o si ferma come decide l'app. Se il
  campo perde il fuoco, la tastiera dimentica la sessione.
- **TalkBack:** in una sessione unica gli stati li annuncia solo chi possiede il microfono, cioè l'app. La tastiera
  non li ripete, altrimenti ogni cambio si sentirebbe due volte. I suoi tasti e la sua barra si annunciano come sempre.
  In dettatura (1.1) la tastiera chiama «Fine» «Fine: Aria sistema il testo» e la ✕ «Annulla la dettatura».
- **Dove il canale è spento** vedi § 6.1.

### 4.4 In dettatura la zona dei tasti è dell'app (1.1)

Vale nella sessione unica (`dev.pampa.voice=1`), con `glowBy:app` e la tastiera trasparente. È la scelta di Alessio
del 13/12 (D-112 e D-113).

**Cosa fa la tastiera durante `listening` e `processing`:**
- toglie i tasti, con la transizione «Si trasforma» di T14, e non disegna fondo nella zona dei tasti;
- tiene la barra con lo stato, senza capsula, e i due tasti rotondi «Fine» e «Annulla»;
- **la sua zona toccabile** (`onComputeInsets`, `touchableRegion`) **diventa solo quei due tasti**. Il resto della
  finestra lascia passare il tocco all'app. La zona toccabile si aggiorna a ogni cambio di misura, anche mentre la
  tastiera sale e scende, così il tocco non va mai al posto sbagliato;
- alla fine (`done`, `idle`, `error`) i tasti tornano.

**Se l'app si blocca in dettatura**, la tastiera non resta senza tasti:
- **la ✕ «Annulla» rimette subito i tasti** e la zona toccabile intera, dal lato della tastiera, senza aspettare la
  risposta dell'app. Poi manda `cancel`;
- **se durante `listening` non arriva niente dall'app per 10 s** (né `state` né `level`), la tastiera torna ai tasti
  come per `error` e mostra «L'app non risponde». Durante `processing` la ✕ resta sempre disponibile;
- se il processo dell'app muore, il campo perde la connessione e la tastiera dimentica la sessione (§ 4.3).

**Cosa fa l'app:**
- disegna nella zona le parole dette **e riceve lei il tocco**. Così nel canale non passa nessun testo e nessun comando
  per il testo;
- usa il componente «testo dal vivo» dell'engine (K-14). Le parole sono grandi (24 dp), al centro e **senza fondo**.
  Le ultime quattro righe salgono e sfumano, e la parola appena detta è colorata per 0,9 s. Dietro le lettere c'è un
  alone del colore del primo `under`. Sotto il dito le parole si stringono al 97 % e nasce un alone morbido. L'area che
  si tocca è larga quanto la zona;
- **al tocco sulle parole**, anche durante `processing`:
  1. scrive nel suo campo il testo dal vivo così com'è, con lo spazio e la maiuscola iniziale e senza la punteggiatura
     di Aria;
  2. non manda niente ad Aria, oppure annulla la richiesta già partita;
  3. manda `state` con `done`;
- per TalkBack l'area delle parole è un suo pulsante: il nome sono le parole, l'azione è «inserire così com'è»;
- la vista che riceve il tocco non deve filtrare i tocchi con la finestra coperta (`filterTouchesWhenObscured`): il
  tocco arriva con `FLAG_WINDOW_IS_PARTIALLY_OBSCURED`;
- la finestra dell'app deve coprire la zona della tastiera (edge-to-edge, come già chiede § 3.5). Altrimenti il tocco
  va all'attività che sta dietro.

**Il segnale `canvas`** (tastiera → app, `dev.pampa.voice.canvas`):

| Dati nel `Bundle` | Cosa vuol dire |
|---|---|
| `value: true`, `top`, `bottom` (int, px) | «In dettatura la mia zona dei tasti è tua: è trasparente e lascia passare il tocco.» Le misure sono quelle che l'app sa misurare (sotto) |
| `value: false` | «La mia finestra resta coprente, o la zona non è tua: mostra le parole dette nella tua pagina, sopra la tastiera.» |

**Le misure.** La finestra dell'IME spesso è più alta della parte che si vede, e l'app non ne conosce il bordo alto.
L'app conosce solo il bordo alto della tastiera come lo vede in `WindowInsets.ime`. Quindi:
- **`top`** = i px dal bordo alto della tastiera, come lo vede l'app in `WindowInsets.ime`, al bordo alto della zona.
  È l'altezza della barra, ed è anche il tetto della luce (§ 3.6);
- **`bottom`** = i px dal bordo basso dello schermo al bordo basso della zona.

Così l'app ricava la zona anche mentre la tastiera sale e scende: il bordo alto della tastiera animato, più `top`.

**Quando la tastiera manda `false`:**
- con le trasparenze tolte (§ 3.3);
- in incognito;
- con l'interruttore dell'utente spento, e dove l'aspetto non si applica;
- con la tastiera fluttuante, a una mano o divisa: lì la zona non è larga quanto lo schermo.

**Quando l'app fa come con `false`, anche se riceve `true`:** se la sua finestra non copre tutta la zona. Per esempio
con più finestre, in una finestra libera, o con un pop-up non a schermo intero.

- **Quando si manda:** all'inizio del campo, subito dopo `query`; e di nuovo a ogni cambio. Cioè: incognito acceso o
  spento, «meno trasparenza» o contrasto, l'interruttore «Lascia che le app Pampa cambino l'aspetto», un'altra altezza
  della tastiera, la rotazione.
- **Senza segnale** (una tastiera che non conosce la 1.1) l'app fa come con `false`.
- **Con `false`** l'app non disegna il fascio sotto la tastiera, perché lo disegna la tastiera (§ 3.6). Le parole le
  mostra nella sua pagina, sopra la tastiera.

**Il piano B**, se la prova sul telefono (§ 9.6) dice che il tocco non passa all'app, o che TalkBack non arriva al suo
pulsante:
- un'azione tastiera → app, `dev.pampa.voice.commit`, senza dati: «inserisci il testo dal vivo così com'è, senza
  Aria». La tastiera la manda al tocco nella zona; l'app fa come al tocco sulle parole;
- `state` con `listening` porta `live: true` quando arrivano le prime parole, così la tastiera sa quando la zona si
  può toccare;
- la pressione la disegnerebbe la tastiera sopra le parole dell'app.

Il piano B non fa parte della 1.1 finché la prova non lo chiede.

## 5. Le impostazioni della voce condivise

**Decisione di Alessio (12/12):**
- lingua, stile e vocabolario della dettatura stanno nella tastiera, che è l'unica fonte sul telefono;
- le app firmate Pampa li leggono da lì;
- nessun login, e funziona senza rete;
- più avanti l'Account potrà sincronizzarli fra dispositivi, ma non ora.

### 5.1 Cosa si legge

| Chiave | Tipo | Valori |
|---|---|---|
| `revision` | long | cresce a ogni cambio |
| `language` | stringa | la lingua principale della tastiera, BCP-47 corto (`it`). È quella che la tastiera manda già ad Aria |
| `languages` | lista di stringhe | le lingue attive della tastiera, la principale per prima |
| `style` | stringa | `auto`, `clean`, `chat`, `email`, `notes`, `custom`. Sono gli stessi codici del protocollo 5 (K-01) |
| `custom_instruction` | stringa, al più 500 caratteri | l'istruzione dello stile personalizzato. C'è solo con `custom` |
| `silence_ms` | int | il silenzio che chiude la dettatura: 4.000, 8.000 o 15.000 |
| `vocabulary` | lista di stringhe | le parole dell'utente che aiutano la dettatura (nomi, parole imparate: D-10), con lo stesso tetto che la tastiera usa per K-01 |

L'interruttore «Invia testo prima del cursore» (D-24) **non** si condivide: vale solo per la dettatura della tastiera.

### 5.2 Da dove si legge

Il **provider** è uno solo, e vale sia quando la tastiera è collegata sia quando non lo è:

- autorità `dev.pampa.keyboard.voice` (nella variante di prova `dev.pampa.keyboard.debug.voice`);
- esportato, **solo lettura**;
- `readPermission` `dev.pampa.keyboard.permission.READ_VOICE_SETTINGS`, con `protectionLevel="signature"`. **La
  dichiara solo la tastiera.** Il manifest del modulo porta solo il `uses-permission`;
- `content://…/settings/1` dà una riga con le chiavi di § 5.1 tranne `vocabulary`;
- `content://…/vocabulary/1` dà una riga per parola;
- la tastiera controlla anche la firma di chi chiama (`Binder.getCallingUid`), per avere due serrature;
- a ogni cambio la tastiera manda `notifyChange` sugli URI, così le app possono osservarli.

**Se l'app è installata prima della tastiera**, va provato sul telefono che il permesso le arrivi quando arriva la
tastiera (T15.2). Se non arriva:
- l'aiuto dell'engine se ne accorge, usa i valori di serie e lo scrive nel registro di prova;
- la serratura vera resta il controllo della firma per uid, dentro il provider;
- se ne riparla con l'engine. L'alternativa è una dichiarazione facoltativa nel manifest della sola app che la vuole.

**Il modulo non dichiara mai il permesso.** Il modulo finisce in ogni app che lo usa, comprese la sample dell'engine e
le build firmate con la chiave di debug. Due app che dichiarano lo stesso permesso con firme diverse non si
installano insieme (`INSTALL_FAILED_DUPLICATE_PERMISSION`), e questo bloccherebbe le prove sui dispositivi dove ci
sono già app Pampa.

**Il canale dell'IME porta solo il segnale**, non i valori: `dev.pampa.voice.settings` con `revision`. La tastiera lo
manda all'inizio di un campo `dev.pampa.voice` e quando le impostazioni cambiano mentre il campo è a fuoco. L'app, se
la `revision` è nuova, rilegge dal provider.

**Perché così:** il vocabolario e l'istruzione sono dati dell'utente, e il vocabolario può essere lungo. Così il canale
resta fatto solo di comandi, stato e livello (§ 6), e le app hanno una strada sola per leggere.

**Prima dello sblocco** (Direct Boot) il provider non risponde, perché le impostazioni stanno nella memoria cifrata con
lo sblocco. L'app usa i suoi valori di serie.

Gli aiuti di lettura dal lato app (cursore, osservatore, valori di serie) li mette l'engine nel modulo.

## 6. Sicurezza e privacy

1. **La tastiera controlla l'app** prima di applicare un aspetto o di aprire la sessione unica. L'uid
   dell'app collegata (`getCurrentInputBinding().uid`) deve corrispondere a `EditorInfo.packageName`, e quel
   pacchetto deve avere la firma di § 1. Altrimenti i gettoni del contratto si ignorano e la tastiera resta normale.
2. **L'app controlla la tastiera** prima di aprire il microfono su un `listen`, e prima di fidarsi di un `settings`.
   L'IME attivo deve essere uno dei pacchetti tastiera di § 1, con la firma di § 1. Altrimenti qualsiasi tastiera
   potrebbe accendere il microfono dell'app. L'aiuto dell'engine fa il controllo da sé.
3. **Nel canale niente testo e niente dati dell'utente:** solo comandi, stato, livello, numero di sessione, codici di
   errore, `revision` e, con `canvas` (1.1), un sì o un no e due misure in px della finestra della tastiera. Anche la
   stringa dell'aspetto contiene solo valori visivi.
4. **Niente si salva.** La tastiera tiene l'aspetto in memoria solo finché il campo è aperto, e il livello della voce
   non si salva mai. Nei registri di prova finiscono solo l'`id` del campo e «aspetto valido o no».
5. **Il microfono** nel caso 2 di § 4.1 è dell'app, col suo permesso `RECORD_AUDIO`. La tastiera non lo usa in quel
   campo.
6. **I dati del provider si usano solo per la dettatura in corso.** Il vocabolario e l'istruzione personalizzata
   possono andare nella richiesta al servizio di trascrizione scelto dall'utente. Non si salvano, non si
   sincronizzano e non finiscono nei registri.

### 6.1 Dove il canale è spento

- **Nei campi password e speciali** (PIN, numeri, telefono, data, email, URL: D-62) e **a schermo bloccato** è spento
  tutto il contratto:
  - niente aspetto;
  - il gettone `dev.pampa.voice` si ignora, quindi niente sessione unica;
  - niente segnale `settings`;
  - niente microfono.
- **Schermo bloccato e Aria.** Il pop-up di Aria si apre anche sul blocco, e lì Aria può già stare ascoltando. A
  schermo bloccato la tastiera **non apre mai un ascolto suo, in nessun campo**: il tasto del microfono non c'è. È già
  così oggi. Quindi non c'è un secondo ascolto, e la tastiera non ha bisogno nemmeno di leggere il gettone. Il resto
  del contratto resta spento: niente aspetto, niente `settings`, niente comandi verso l'app.
- **In incognito** (acceso a mano, oppure chiesto dal campo con `IME_FLAG_NO_PERSONALIZED_LEARNING`):
  - **per un'app, il segnale «non imparare» è quello di Android**, `IME_FLAG_NO_PERSONALIZED_LEARNING` sul campo (per
    esempio nelle chat temporanee). La tastiera lo tratta come incognito, e lo fa già. Il modulo non aggiunge un modo
    suo: l'aiuto Compose del modulo imposta il segnale standard;
  - niente aspetto e niente segnale `settings`;
  - **la sessione unica invece resta**, e i comandi portano `incognito: true`. In incognito il microfono della
    tastiera è acceso: senza sessione unica, nel campo di un'app con la sua dettatura ci sarebbero due microfoni.
  - Con `incognito: true` l'app non usa il vocabolario, non salva la dettatura nella sua cronologia e non impara. Il
    modulo lo espone come proprietà della sessione, così nessuna app se lo dimentica.
  - Nel canale continuano a passare solo comandi, stato e livello.
  - In incognito la tastiera è coprente, quindi manda `canvas` con `false` (1.1): le parole dette le mostra l'app
    nella sua pagina.

## 7. Le versioni

- **v1** è questo contratto ed è la v1 del modulo.
- Una chiave nuova e facoltativa, o un'azione nuova che chi non la conosce può ignorare, resta nella v1. Il modulo
  passa a 1.1, 1.2 e così via.
- Un cambio che rompe qualcosa fa una v2. Per un periodo la tastiera legge sia la v1 sia la v2, mentre le app ne
  mandano una sola.
- Le app e la tastiera dichiarano la versione nei gettoni (`look=1`, `voice=1`) e nel percorso del provider (`/1`).
- **1.1** (13/12): l'accessibilità di § 3.3; la luce sotto la barra e il fascio della tastiera coprente (§ 3.6); la
  zona dei tasti dell'app in dettatura e il segnale `canvas` (§ 4.4); `state` direttamente a `done` (§ 4.2); i dati
  ammessi di § 6.3. Tutte aggiunte: i gettoni restano `look=1` e `voice=1`.

## 8. Il primo caso: il «modo Aria» di PampAI

PampAI rifà il pop-up di Aria nello stile «Scrivi a Siri»: i suggerimenti di Aria stanno nel pop-up, come bolle. Il
riferimento di Alessio è `design/T15/riferimento-scrivi-a-siri.png`. Sono già d'accordo con PampAI (12/12):

- pacchetti `dev.pampa.pampai` e `dev.pampa.pampai.debug`;
- la richiesta di PampAI è **P-80 (K-13.pampai.1)**, arrivata dall'engine il 12/12;
- **l'aspetto:** Alessio ha scelto il 13/12 la variante **B «Quasi trasparente»** del prototipo (D-112):
  - `bed:clear`, cioè niente fondo, solo i tasti con un filo sottile sopra il pop-up. È uguale sui Samsung e sui
    Pixel, perché non c'è niente da sfocare;
  - barra `clear`, `pearl:off`, `tools:off`, `top:0`, `seam:none`;
  - la riga completa, coi colori dei tasti nei due temi, è in `design/T15/NOTE.md`. I colori di `under` e la frase
    «Scrivi ad Aria…» li decide PampAI: se cambiano, la tastiera ricontrolla i tasti;
- **la luce:** `glowBy:app`. Il fascio del campo di Aria (P-78) continua sotto la tastiera senza fermarsi al bordo.
  È un fascio solo, con un livello solo (§ 3.6). PampAI sfoca da sé la pagina sotto la tastiera, se vuole il vetro
  anche sui Samsung (§ 3.7);
- **la dettatura:** `dev.pampa.voice=1`. Il microfono è solo di PampAI, e il tasto della tastiera comanda il suo
  ascolto. In dettatura la zona dei tasti è di PampAI, che ci disegna le parole dette e le inserisce al tocco (§ 4.4);
- **le parole suggerite e la correzione della tastiera restano accese**, perché aiutano a scrivere;
- i nomi `dev.pampa.aria.*` della prima proposta non si usano più: valgono quelli di questo contratto.

## 9. Domande aperte

1. **La scrittura esatta della stringa** (§ 3.1): la fissa il modulo. Le chiavi e i valori sono quelli di § 3.2.
2. **I tetti numerici** (1.024 caratteri, 20 livelli al secondo, 1 s per la risposta, 500 ms per il livello) sono
   numeri di partenza. Si fissano con la prima prova vera.
3. **Un elenco per app** nelle impostazioni della tastiera («questa app sì, questa no»): non nella v1. C'è solo
   l'interruttore generale.
4. **Le app che non sono Pampa:** non nella v1.
5. **La luce continua (§ 3.6) va provata sui dispositivi prima di fissarla.** Si prova con una pagina di prova che
   dichiara l'aspetto e disegna la luce dietro la tastiera:
   - sull'emulatore, dove la sfocatura fra finestre c'è;
   - sull'S25 e sul Tab S9, senza sfocatura, nei turni dati dall'engine e con l'ok di Alessio.

   Da guardare:
   - se la luce resta continua al bordo della tastiera;
   - l'apertura e la chiusura della tastiera: la luce e la fascia sfocata dell'app devono seguire `WindowInsets.ime`
     animato, senza una fascia ferma;
   - quanto costa al telefono;
   - le due viste dei pacchetti di § 1;
   - il permesso di § 5.2 con l'app installata prima della tastiera.

   Il piano B è un fascio per finestra, con parametri e orologio comuni passati nel contratto.
6. **La zona dei tasti dell'app (§ 4.4, 1.1) va provata sul telefono**, col pop-up vero di PampAI e non solo con la
   pagina di prova, sul Tab S9 e sull'S25:
   - che il tocco attraversi la zona non toccabile e arrivi alla finestra di PampAI, non all'attività dietro;
   - che la vista di PampAI non perda il tocco per `FLAG_WINDOW_IS_PARTIALLY_OBSCURED`;
   - che la zona toccabile segua la tastiera mentre sale e scende, senza un fotogramma sbagliato;
   - che TalkBack, toccando la zona, arrivi al pulsante delle parole di PampAI;
   - che le parole di PampAI seguano la tastiera mentre sale e scende (`WindowInsets.ime` animato);
   - che l'alone dietro le parole si legga anche al sole.

   Se non va, si passa al piano B di § 4.4.
