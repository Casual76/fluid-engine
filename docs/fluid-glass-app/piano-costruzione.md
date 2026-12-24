# Fluid Glass 4.0 · Piano di costruzione

Come costruire in parallelo l'app descritta in [design.md](design.md), con file che non si toccano fra loro.

- **Stato (23/12/2026):** schermate e icona **approvate da Alessio**, si costruisce. **OP5 è chiuso** (la sabbia sta nei tempi sul Tab S9:
  [sabbia-per-op1.md](sabbia-per-op1.md)), **E1 ed E2 sono unite** nella base. **OP1 è partito**; gli altri dopo OP1. Dall'engine non serve altro.
- **Il riferimento** è la pagina `D:\fluid-engine-archivio\fluid-glass-4\sabbia\index.html`: colori, tempi, misure e frasi si
  prendono da lì. I sorgenti leggibili sono accanto, nella cartella `sorgenti`.
- **Base:** `fg4/base`: la R40 con dentro la R39.2, B4b, E1 ed E2 (`r40/unione-e1`, `3f1c5e502`), la sabbia di OP5 e questi documenti. Manca
  la clean room di pulsanti e pagine, in giudizio: la unisce chi coordina, e non cambia le API. I rami dei pacchetti partono da lì.
- **Dispositivo di misura:** il **Galaxy Tab S9**. L'S25 non si usa finché non lo dice Alessio; intanto si stima dal tablet (OP5, sezione 5).
- **Regola di fondo:** chi costruisce l'app **non modifica l'engine**. E1 ed E2 sono due pacchetti della R40, fatti prima e
  altrove. Chi trova un difetto lo scrive nel rapporto e va avanti col ripiego.

## 1. La squadra

| chi | provider sul PC | provider sulla VM | modello | pacchetti |
|---|---|---|---|---|
| **Opus 5.6** | `claudeAgent` | `claudeAgent` | `claude-opus-5-6` | OP1 base e vetro-guida, OP5 la sabbia, OP2 passi 1, 4 e 5, OP3 Regia, OP4 passi 7 e 8 |
| **Sonnet 5.6** | `claudeAgent` | `claudeAgent` | `claude-sonnet-5-6` | SO1 passi 2 e 3, SO2 passo 6, SO3 la fine, SO4 prove |
| **GPT-6.3 Astra** | `codex` | `codex` | `gpt-6.3-astra` | critico; pezzi piccoli |
| **Gemini 4 Neon** | `antigravity` | `antigravity` | `gemini-4-neon` | critico; pezzi piccoli |

**Chi fa che cosa** (scelta di Alessio del 21/12/2026). Opus e Sonnet fanno il 99% del lavoro. Astra e Neon sono lavoratori
secondari: ricevono solo pezzi piccoli e circoscritti, con un file solo, un esito controllabile e nessuna scelta di design.
Esempi: controllare che le chiavi di `values/` e `values-it/` siano le stesse, preparare le icone, rifare una serie di foto.
Quello che consegnano lo rilegge e lo unisce chi possiede il pacchetto.

**Account Claude.** Dal 22/12 sera, per scelta di Alessio, gli agenti **nuovi** Opus e Sonnet vanno sul **primario** (`claudeAgent`, sul PC e
sulla VM). Chi è già partito resta dov'è. Se un account arriva al limite si usa l'altro fra primario e secondario, mai il terzo.

## 2. L'ordine

```
E1, E2 (R40) ─┬─ OP1 base e vetro-guida ─┬── OP2 passi 1, 4, 5 ───┐
              │                          ├── SO1 passi 2, 3 ──────┤
              └─ OP5 la sabbia ──────────┼── SO2 passo 6 ─────────┼── integrazione ── gli otto passaggi ── dispositivi
                 (misura sul Tab S9)     ├── OP4 passi 7, 8 ──────┤                                            │
                                         ├── SO3 la fine ─────────┤                        tre critici ciechi ─┘
                                         └── SO4 prove ───────────┘                                │
                                                                                 correzioni ── OP3 Regia ── riprese ── uscita
```

0. **OP5 è già partito**, senza aspettare OP1, E1 ed E2: la sabbia è uno shader con la sua schermata di prova. È il rischio più grande
   del progetto e si toglie per primo: **se sul Tab S9 non sta nei tempi, si cambia la sabbia, non si scopre alla fine.**
1. **OP1 da solo, quando E1 ed E2 sono unite.** Finché il modulo non compila e i contratti non sono fermi, nessun altro parte, OP5 a parte.
2. **Sei pacchetti in parallelo**, ognuno nel suo worktree e nel suo ramo, partendo dal commit di OP1.
3. **Integrazione**, nell'ordine dei passi: OP5, SO1, OP2, SO2, OP4, SO3, SO4. Non ci devono essere conflitti: se ce n'è uno, qualcuno è
   uscito dai suoi file. Poi **OP2 guarda i passaggi tutti insieme**, avanti e indietro, e li accorda: è l'unico momento in cui un
   pacchetto può chiedere modifiche ai passi degli altri.
4. **Giro sui dispositivi:** Galaxy Tab S9; Galaxy S25 appena Alessio lo rende disponibile.
5. **Revisione cieca** di Opus, Astra e Neon (sezione 8), correzioni, secondo giro.
6. **OP3 Regia e uscita** quando la R40 è completa. La Regia si può scrivere prima, le riprese no.

**Se i posti sono pochi:** OP5, poi OP2 e OP4. Hanno la sabbia, l'apertura, le gocce e il luogo: i momenti più forti e i più
incerti.

| ramo | pacchetto |
|---|---|
| `fg4/base` | integrazione: ci scrive solo chi coordina |
| `fg4/op1-base`, `fg4/op2-gocce`, `fg4/op3-regia`, `fg4/op4-luoghi`, `fg4/op5-sabbia` | Opus |
| `fg4/so1-luce`, `fg4/so2-lancio`, `fg4/so3-fine`, `fg4/so4-prove` | Sonnet |

I pezzi piccoli di Astra e Neon entrano nel ramo del pacchetto a cui servono, non in un ramo loro.

## 3. Chi possiede che cosa

Radice del modulo: `fluid-glass/`. Pacchetto: `dev.antigravity.fluidglass`. Sotto, `K/` sta per
`fluid-glass/src/main/kotlin/dev/antigravity/fluidglass/`.

**Chi possiede quali passi.** Chi possiede un passo possiede anche il **passaggio che ci arriva**.

| passo | pacchetto | passaggio che ci arriva |
|---|---|---|
| 1 Tocca la goccia | OP2 (Opus) | dalla fine, con «Goccia» |
| 2 Trascina il sole | SO1 (Sonnet) | il fronte parte dal dito; la goccia sale sulla pista |
| 3 Trascinalo all'ombra | SO1 (Sonnet) | il sole diventa la targa |
| 4 Stacca una goccia | OP2 (Opus) | la targa si divide in cinque |
| 5 Disegna con il dito | OP2 (Opus) | le gocce tornano una |
| 6 Lancia la goccia | SO2 (Sonnet) | la goccia resta, cambia la sabbia |
| 7 Scegli un luogo | OP4 (Opus) | una goccia ne fa tre, e dentro si accendono i luoghi |
| 8 Trascina giù e raccoglilo | OP4 (Opus) | nessuno stacco: si è già nel luogo |
| la fine | SO3 (Sonnet) | la goccia diventa la scheda, il comando ci si posa sopra |

| file | pacchetto |
|---|---|
| `settings.gradle` (una riga), `sample/build.gradle`, `fluid-glass/build.gradle`, `proguard-rules.pro`, `lint.xml` | OP1 |
| `fluid-glass/src/main/AndroidManifest.xml`, `res/xml/`, `res/values/strings.xml`, `res/values-it/strings.xml` | OP1 |
| `K/MainActivity.kt`, `K/JourneyApp.kt`, `K/contract/*`, `K/prefs/*` | OP1 |
| `K/guide/*` (il vetro-guida, avanti, indietro, il segno, la ripresa) | OP1 |
| `K/world/*` (la sabbia: shader, colori, scavo, solchi, fronte, immagini per Android 12 e precedenti, preparazione) | OP5 |
| `K/steps/s01/*`, `K/steps/s04/*`, `K/steps/s05/*` | OP2 |
| `K/steps/s02/*`, `K/steps/s03/*` | SO1 |
| `K/steps/s06/*`, `K/invite/*` (il dito che mostra il gesto) | SO2 |
| `K/steps/s07/*`, `K/steps/s08/*`, `K/places/*` | OP4 |
| `K/control/*` (il comando: tacche, sole, ora; lo usano il passo 8 e la fine) | OP4 |
| `K/engine/*`, `K/aspetto/*`, `res/values*/strings_fine.xml`, `res/mipmap*`, `res/drawable*`, `store/` | SO3 |
| `fluid-glass/src/regia/*`, `fluid-glass/src/senzaRegia/*`, `fluid-glass/tools/*` | OP3 (OP1 crea i segnaposto) |
| `fluid-glass/src/testDebug/*` tranne `…/snippets/` | SO4 |
| `fluid-glass/src/testDebug/…/snippets/` | SO3 |

**Regole.**
- Ogni pacchetto tocca **solo** i suoi file. Le frasi del percorso stanno tutte in `strings.xml`, scritte da OP1 il primo giorno.
- I contratti (`K/contract/`) li cambia solo Opus, con un commit su `fg4/base`. Chi ha bisogno di altro lo chiede.
- Ogni costruttore scrive le prove **logiche** del suo pacchetto nel rapporto; la suite è di SO4.
- `manifest.json` non si tocca fino alla pubblicazione.

**Lingue.** Il brief chiedeva `values/` in italiano e `values-en/` in inglese. Propongo il contrario: **`values/` in inglese e
`values-it/` in italiano**. L'engine, fuori dall'italiano, parla inglese: con l'altro ordine un telefono in francese
mostrerebbe metà app in italiano e metà in inglese. I testi esatti sono nel design.

## 4. OP1 · La base

### 4.1 Il laboratorio cambia nome

`:sample` lascia l'id pubblico alla nuova app. È il punto più delicato: gli id `…fluidglass.debug` e `…fluidglass.bench` sono
scritti in `AiAssistClient.kt` (righe 90–91), nella prova `F10p13DevSignatureTest`, negli script `tools/qa/*.sh`, in
`sample/src/debug/AndroidManifest.xml` e in molti commenti e guide. **Quelli non devono cambiare.**

| build di `:sample` | id di oggi | id nuovo |
|---|---|---|
| release | `dev.antigravity.fluidglass` | `dev.antigravity.fluidglass.lab` |
| debug | `dev.antigravity.fluidglass.debug` | **uguale** |
| bench | `dev.antigravity.fluidglass.bench` | **uguale** |

In `sample/build.gradle`:

```groovy
defaultConfig {
  applicationId 'dev.antigravity.fluidglass.lab'   // letterale: il publisher legge questa riga come testo
}
// via applicationIdSuffix da debug e bench; accanto all'androidComponents che c'e' gia':
androidComponents {
  onVariants(selector().withBuildType('debug')) { it.applicationId.set('dev.antigravity.fluidglass.debug') }
  onVariants(selector().withBuildType('bench')) { it.applicationId.set('dev.antigravity.fluidglass.bench') }
}
```

**Perché non basta aggiungere il suffisso `.lab` alla release**, che sarebbe una riga sola: il publisher del Pampa Store legge
l'`applicationId` dal testo del file. Vedrebbe due moduli con lo stesso id e potrebbe pubblicare il laboratorio al posto
dell'app. Il suffisso resta il piano B, se la prima strada non compila.

Il namespace Kotlin di `:sample` (`dev.antigravity.fluidengine.sample`) non cambia, quindi nessun import cambia.

**Fatto quando:**
- `aapt2 dump badging` dà i tre id giusti, e l'APK delle prove su dispositivo è ancora `…fluidglass.debug.test`;
- `F10p13DevSignatureTest` è verde;
- l'intera suite di `:sample` (circa 5.400 prove) dà lo **stesso** risultato di prima, confrontato con una corsa sulla base;
- le frasi che dicono «`sample/` è Fluid Glass» sono aggiornate: `README.md`, `ADOZIONE.md` e la scheda `mappa.md` della skill,
  poi `sync_docs.py` e `check_docs.py`.

### 4.2 Il modulo

`fluid-glass/build.gradle` parte da `sample/build.gradle`, molto ridotto.

| voce | valore |
|---|---|
| `namespace` | `dev.antigravity.fluidglass` |
| `applicationId` | `'dev.antigravity.fluidglass'`, letterale |
| `versionName` / `versionCode` | `'4.0.0'` / `40000` (oggi lo store ha 2.0.0; il `versionCode` attuale è 12) |
| `minSdk` / `targetSdk` | `engine.minSdk` (26) / `engine.compileSdk` (36) |
| dipendenze | `:engine-ui`, `:engine-foundation`, `:engine-storage`, `:engine-update`, `activity-compose`. **Nient'altro** |
| `debug` | suffisso `.preview`: mai `.debug`, che è del laboratorio |
| `release` | R8, `shrinkResources`, chiave da `local.properties` con firme v1, v2 e v3, come `:sample` |
| `film` | `initWith release`, firma di debug, suffisso `.film`, `matchingFallbacks = ['release']`, leggibile da Perfetto. Mai pubblicata: è anche la build delle misure |
| `sourceSets` | `src/regia/kotlin` in `debug` e `film`; `src/senzaRegia/kotlin` in `release` |

La firma v1 va accesa a mano: con `minSdk` 26 Gradle la toglie, e il publisher la cerca. Nessuna password nei file del repo.

**Il manifest** è corto: una sola Activity, `Theme.Fluid`, `enableOnBackInvokedCallback="true"`, gli stessi `configChanges` della
galleria, `localeConfig` con italiano e inglese. Permessi: solo quelli che servono a `engine-update`. Niente fotocamera,
microfono, notifiche, widget.

### 4.3 I contratti

Sono le uniche cose che i pacchetti condividono. **Vale il codice** in `K/contract/`, commentato riga per riga: qui c'è solo la mappa. OP1 li
consegna con nove passi segnaposto: il percorso si fa già tutto, avanti e indietro.

| file | che cosa c'è |
|---|---|
| `Contracts.kt` | `Step`, `Chapter`; quello che la sabbia legge (`WorldInput`, `Stone`, `Ripple`, `PlaceFrame`, `PlaceView`, `PlaceVeil`, `Front`, `World`) e la parte che un passo scrive (`MutableWorldInput`) |
| `Stage.kt` | la finestra coi dp della pagina: `circle`, `slab`, `type`, `inside`, e `sand` (`SandLayout`: pista, cifre, duna, titolo) |
| `Guide.kt` | il vetro-guida: `GuidePose`, `GuideMaterial`, `GuideSpring`, `GuideGlass` |
| `Scene.kt` | un passo (`StepScene`), quello che può chiedere al guscio (`StepScope`), l'invito (`InviteGesture`), il luogo e la sua ora (`Story`) |
| `Regia.kt` | la Regia e come comincia una ripresa |

**Che cosa è cambiato rispetto alla prima stesura, e perché.**

| cambio | motivo |
|---|---|
| `pose(stage)` al posto di `pose(size, density)` | le misure della pagina sono in dp della sabbia, e sul tablet in piedi un dp vale 1,3 volte |
| `GuideMaterial` al posto di `FluidGlass` | fra due passi il vetro cambia a poco a poco: servono i numeri, e `FluidGlass` non li dice |
| `steer` accanto a `settle` | chi insegue il dito non può aspettare la fine del moto a ogni evento |
| `steer(…, release)` | con due dita se ne lascia una sola: l'altra goccia resta in mano (OP2) |
| `InviteGesture.onTouch` | la goccia che trema quando il dito dell'invito si posa. Lo chiama `Invite` (SO2), il colpo lo dà la scena con `guide.bump`: nella pagina solo il passo 1, 260 dp al secondo, più larga e più bassa |
| `press`, `bump`, `lead`, `hold(pose)`, `pieceAt` | il vetro che cede, gli urti del lancio, il luogo scelto che diventa il primo pezzo, il passo 8 sotto il dito, chi c'è sotto il dito |
| `Stage.taken`, `free`, `fit`, `Modifier.apart` | finestre divise e testo grande: lo spazio si misura in un posto solo |
| `poseNow`, `startHour`, `arrive` | chi ci ripensa a metà passaggio continua da dov'era; la sabbia nuova ha l'ora giusta dal primo fotogramma |
| `isActive`, `presence`, `arriving()` | il passo dopo è già composto mentre si guarda quello di prima |
| `phrase`, `lightInk`, `onNext` | il nome del luogo, «Ecco il tuo comando», «avanti» che nel passo 8 prima raccoglie |
| `OnGlass`, `onPiece`, `action` | scritte sul vetro del colore che sceglie l'engine, bersagli e azioni che seguono il pezzo, per il lettore di schermo e per la tastiera |

**Le regole del contratto.**
- Una scena **non crea** superfici di vetro sue. Fanno eccezione il comando (`K/control/`) e il contenitore dei pannelli della fine.
- `pose` è una funzione pura: stessa finestra, stessa posa. È quella che le prove confrontano.
- **Niente si sovrappone, in nessuna finestra:** nessuna scritta e nessun comando tocca un altro, una goccia o un luogo; sul vetro sta solo chi ci sta
  tutto dentro. `Stage` lo sa già, con la frase misurata nella lingua e nella grandezza vere: `taken(step)` è quello che mette il guscio, `free(step)` lo
  spazio fra i comandi in alto e la frase, `sunny` e `shady` le due zone del passo 3. `stage.fit(step, posa)` lascia la posa com'è se ci sta, se no la
  sposta e la stringe quanto basta. Pista, cifre, duna e titolo si stringono da soli in `SandLayout`. Se non basta cede la frase, che si accorcia.
  Ogni scritta sulla sabbia porta `Modifier.apart()`. La prova è «niente si sovrappone» in `PercorsoTest`: gira sui passi veri, cinque finestre, testo
  normale e al 200%, nelle due lingue. Nelle finestre disegnate non cambia un numero.
- Quando un passaggio comincia il guscio porta il vetro alla posa del passo che arriva. Una scena può accompagnarlo, non sostituirlo.
- Chi non è il passo di adesso non muove il vetro: le sue chiamate non fanno niente. Gli effetti partono quando `isActive` diventa vero.
- `done()` si può chiamare più volte e non torna indietro.
- Vetro e sabbia ricevono la geometria in un posto solo (`GuideState.publish`), quindi non possono sfasarsi. Il luogo dentro un pezzo si
  calcola in `input.showPlaces { … }`, che gira in fase di disegno; il sole prende la luce dal primo pezzo da solo.
- `Stone.bridges` è il raccordo che l'engine dà a **ogni coppia** (quel vetro con ognuno di quelli prima di lui), non il raggio del ponte: mentre il ponte si allunga cresce, e con un numero fisso il
  vetro coprirebbe sabbia che si crede fuori (strisce spezzate). La legge è in `K/guide/Bridges.kt`, confrontata con l'engine numero per numero; la usa
  anche il passo 4 per sapere quando il ponte si rompe.
- Tutte le misure di `WorldInput` sono **pixel della finestra**. Nella fine si scrive `input.scroll` e basta: sabbia e vetro si spostano insieme.
  Si scrive da `rememberScrollableState`, non da un effetto che osserva uno stato. Torna a zero da solo a passaggio finito.
- `trace` va da nero (sabbia intatta) a bianco (fondo), a **un pixel per dp**. Chi la disegna aggiunge **solo l'ultimo tratto** alla stessa
  immagine e la riassegna: rifarla intera, o farla più fitta, costa a ogni fotogramma senza che si veda. Lo legge solo la sabbia del passo 5
  (`SandLook.drawable`): nei passaggi verso il 4 e il 6 resta sotto il fronte, e non si cancella prima.
- **Un vetro non lascia vedere il vetro che ha sotto.** Ridisegna da sé la sabbia, e `intensity` a zero è sabbia nuda, non trasparenza. Il comando
  sta quindi tutto dentro il luogo, lontano dal bordo del vetro-guida. Per questo, fra goccia e targa (2>3 e 3>4), la targa svanisce con una
  trasparenza vera (`Modifier.fading`): per circa un terzo di secondo i vetri sono due.
- **Prima di Android 13** l'engine non ha la lente e non legge lo sfondo, e sotto Android 12 al posto del vetro mette una tinta quasi piena. La goccia
  limpida la disegna quindi il guscio (velo leggero e un filo, senza ponti), e da che parte sta la targa del passo 3 lo dice la duna:
  `guide.isOnDark` e `LocalContentColor` in `OnGlass` valgono lo stesso. Con «Riduci trasparenza» e col contrasto alto l'engine fa il vetro quasi pieno
  su ogni Android, e vale la stessa cosa. Chi mette un vetro suo (il comando, la fine) guardi com'è su Android 9 e 12 e con queste due impostazioni.
- Il tasto Indietro in alto e il gesto di Android fanno la stessa strada. Una scena con qualcosa di aperto (il luogo del passo 7) mette un
  `FluidBackHandler` nel suo `Content`, e viene prima del guscio.

**Perché il vetro-guida non usa `morphTo`.** È un solo `FluidPhysicsState`, come da design, ma mosso con `snapTo` a ogni fotogramma da molle
dell'app (una per pezzo e per misura, quelle della pagina). Con `morphTo` la geometria in viaggio resta dentro l'engine: la sabbia non saprebbe
dove sta il vetro, e i solchi lo inseguirebbero. In più muoverebbe tutti i pezzi con una molla sola. La forma è sempre un `Group` con
`restFused`, anche con un pezzo: una lastra sola avrebbe la goccia elastica dell'engine, che lontano resta indietro.

**Nomi già pronti per chi lavora in parallelo** (firme ferme, corpo segnaposto): `HourControl` e `clockText` in `K/control/`, `placeName` e
`placeIn` in `K/places/`, `Invite` in `K/invite/`, `AspettoSheet` in `K/aspetto/`, `StepIcons` in `K/guide/` (i simboli dei passi, sole e
luna). `K/steps/Segnaposto.kt` si cancella quando nessun passo lo usa più.

### 4.4 Il guscio

1. `enableEdgeToEdge()`, poi spegnere `window.isNavigationBarContrastEnforced` da Android 10, e di nuovo a ogni cambio di
   configurazione; `fluidFirstFrame()`;
2. `FluidTheme(settings = prefs.engine)`;
3. il mondo, registrato una volta sola con `glassBackdropSource`;
4. la scena di adesso e, durante il passaggio, quella che arriva;
5. il vetro-guida, avanti, indietro, il numero del passo, l'invito (design 2.1);
6. `FluidGlassModalHost` per il solo foglio Aspetto.

Non servono barra delle schede, `FluidNavHost` né barra in alto: Indietro è quello predittivo di Android (il passo prima si intravede sotto il
dito, e ci si può ripensare), e al primo passo lascia l'app.

**La preparazione.** Appena un passo è fermo, OP1 chiama `World.prepare` per il successivo e compone la sua scena senza mostrarla. Il primo
passo si prepara **prima del primo fotogramma**: senza, il titolo si calcola sul filo principale. Le posizioni di pista, cifre, duna e titolo si
prendono da `SandWorld.layout`, non si ricalcolano: così il vetro cade dove la sabbia lo aspetta.
**La risoluzione della sabbia** la decide la sabbia: piena fino a 3,2 milioni di pixel, tre quarti oltre. Per i dispositivi lenti OP1 passa a
`SandWorld` un `SandPace({ display.refreshRate }, known = <la scelta salvata>, onDecision = <la salva>)`: guarda il primo secondo di movimento, sceglie
una volta sola fra piena, tre quarti e metà, e la sabbia cambia al passaggio dopo, sotto il fronte. La scelta salvata si dimentica quando cambia
la versione dell'app o quella di Android.
**La sabbia in un foglio solo:** costi, uso, prove e che cosa si butta stanno in `sabbia-per-op1.md`, accanto a questo piano.
**La goccia da ferma.** Con un vetro dell'engine sopra la sabbia resta una coda di fotogrammi, finita 433 ms dopo lo stop (23/12); la sabbia da sola ne
fa zero. È il vetro che si assesta: OP1 non corregge niente, conta gli zero da un secondo dopo lo stop. Si riproduce così: `glassBackdropSource` sulla sabbia, sopra un `Box` spostato con `offset { }` e
`fluidGlass(FluidGlass.Clear, FluidCapsuleShape, fondale)`, cinque secondi di movimento e poi niente. Il banco: `--es misura vetro`.
**La ripresa.** Si salva il passo a ogni arrivo; chi ha finito riparte dal primo.

**Fatto quando:** il percorso segnaposto si fa tutto, avanti e indietro, su telefono e tablet; un passaggio interrotto a metà non fa
salti; mai più di due scene composte; da fermo fa zero fotogrammi in ogni passo; `lintDebug` è pulito; il mondo vero è pronto almeno
per i passi 1, 3 e 4.

## 5. I pacchetti in parallelo

### OP2 · Il tocco e le gocce (passi 1, 4, 5)

- **Prima il 4**, perché tutto il percorso si regge su come si divide e si unisce il vetro.
- Il passo 1 è il primo fotogramma di tutta l'app: dev'essere completo subito, senza attese né dissolvenze. La goccia è una **lente sulle
  lettere**: ingrandimento 0,19 e rifrazione al 62% (E1). Si trascina; solo il tocco fa avanzare.
- Nel passo 5 il vetro è una testa e quattro pezzi che la inseguono; il solco è un'immagine che cresce, non una lista ridisegnata: un pixel
  per dp, e a ogni movimento si aggiunge solo l'ultimo tratto, tenendo il tono più chiaro dove passa sopra al vecchio (`LIGHTEN`). Larghezze e
  toni dei tre strati: 46 dp a un terzo, 32 a due terzi, 17 pieno; sul tablet sdraiato per 1,2.
- Alla fine accorda gli otto passaggi: stessa durata percepita, stesso peso, nessun cambio di materiale a metà.

**Fatto quando:** si tira, si stacca e si riattacca senza salti, e le gocce ferme restano fuse; un tratto qualsiasi scava; l'apertura parte entro un fotogramma
dal tocco; «Fluid Glass» si legge con la goccia in qualunque punto della corsa iniziale; sotto Android 13 tutto funziona senza ponti.

### OP5 · La sabbia

- Uno shader AGSL solo, con le scene di `sabbia.js` e i colori di `mondi.js`. Prima l'altezza in un'immagine a metà risoluzione, poi
  l'illuminazione che la legge.
- **Lo strato d'oro nei solchi** (passi 4, 6 e poco nell'1) nasce dalla distanza dal vetro: vicino affiora, lontano no. Vale anche sotto il vetro.
- Sotto le scritte e in alto solchi, grana e luci si abbassano insieme: è quello che tiene il contrasto nel punto peggiore.
- I colori delle ore saltano la fascia di luminanza 0,15–0,28 (design 5.3).
- Il fronte sceglie **per pixel** la scena di prima o quella nuova: mai tutte e due.
- Cifre e titolo sono distanze dal bordo calcolate una volta, all'avvio, fuori dal filo principale (nella pagina circa 0,3 s).
- Una schermata di prova con un cursore per ogni ingresso, e le immagini della consegna accanto per il confronto.
- Le immagini per Android 12 e precedenti le produce lui, dalla stessa resa: **una per passo**, in piedi e sdraiata. Titolo, cifre e pista si
  disegnano sopra; i passi col colore dell'ora usano una sabbia grigia, colorata quando si disegna. Solo i **luoghi** ne hanno tre (mattino,
  sera, notte), che si mescolano con l'ora. In tutto 34 immagini, 1,9 MB, in `src/main/assets/sabbia`.

**Fatto quando:** sul **Tab S9**, a schermo intero, ogni scena sta sotto **4 ms** di GPU mentre il vetro si muove e sotto **5 ms** durante un
fronte (metà del fotogramma resta al vetro), anche dopo cinque minuti di uso continuo; da fermo zero fotogrammi; accanto alle immagini della
pagina la differenza non si vede a braccio teso. Se i tempi non ci stanno, si ferma e lo dice **prima** che partano gli altri.

**L'S25 si stima, non si dà per misurato.** La sabbia costa quasi solo pixel, e il telefono ne ha meno:

| | schermo | pixel | rispetto al Tab S9 |
|---|---|---|---|
| Tab S9 | 2560×1600 | 4,10 milioni | 1 |
| S25 | 2340×1080 | 2,53 milioni | **0,62** |

- **La misura che conta:** la schermata di prova disegna sul Tab S9 anche la scena **da telefono, a 1080×2340 px veri** (360×780 dp, densità 3).
  Quel tempo è la stima dell'S25. Serve più del solo rapporto: se esce sopra 0,62 volte lo schermo intero, c'è una parte di costo fissa.
- **È una stima prudente:** la GPU dell'S25 (Adreno 830) è più nuova di quella del tablet (Adreno 740), e questo non si conta.
- **Che cosa non dice:** il processore, il driver, il calore di un telefono piccolo dopo qualche minuto. Per quello serve l'S25 vero, e
  **prima dell'uscita va misurato**.

| Tab S9, schermo intero | scena da telefono sul tablet | che cosa si fa |
|---|---|---|
| fino a 4 ms | — | si va avanti |
| fra 4 e 6,5 ms | fino a 4 ms | si abbassa la risoluzione della sabbia **solo sul tablet** |
| oltre | oltre 4 ms | si cambia la sabbia, nell'ordine della sezione 10 |

### SO1 · Il sole e l'ombra (passi 2, 3)

- Nel passo 2 la luce arriva dalla goccia: le ombre della cifra girano con lei.
- L'ora cambia la sabbia solo in fase di disegno: niente ricomposizioni mentre si trascina.
- Risponde solo chi tocca la goccia o la pista, non tutto lo schermo.
- La cifra si scosta di 14 dp quando il sole le passa di lato.
- Nel passo 3 la scritta cambia **insieme** all'inchiostro, non prima: si ascolta il lato deciso dall'engine.

**Fatto quando:** un giro intero senza un fotogramma lungo, senza salti a mezzanotte; la targa gira una volta sola per attraversamento, a
tre velocità diverse, e resta sopra 4,5:1 anche a cavallo del confine.

### SO2 · Il lancio (passo 6)

- La fisica del lancio è una classe senza Compose, provabile da sola: posizione, velocità, urti.
- Le onde sono dati (`Ripple`), una per urto, più forti se la goccia è veloce: le disegna la sabbia.
- È un pacchetto piccolo: SO2 fa anche l'**invito** (il dito leggero) per tutti i passi, su un punto d'aggancio di OP1.

**Fatto quando:** dieci lanci di fila non perdono fotogrammi né vibrazioni; la goccia non esce mai dallo schermo, neanche girando il
tablet a metà volo; l'invito sparisce al primo tocco e fra un invito e l'altro si disegna zero.

### OP4 · I luoghi e il comando (passi 7, 8)

- **Prima l'entrata nel luogo**, il momento più importante dell'app: la goccia cresce e il luogo dentro cresce con lei, senza
  cambiare immagine a metà.
- I luoghi si disegnano nella registrazione dello sfondo, sotto il vetro: mai un vetro che contiene un altro vetro.
- Nel passo 8 la misura della goccia segue il dito; lasciata a metà torna su con la sua velocità. Dopo la raccolta il gesto non si
  ripete: si muove solo il comando.
- Il comando è un componente dell'app: `fluidGlass(FluidGlass.Clear)` attorno a un `FluidSlider` e all'ora. È lo stesso nel passo 8 e nella fine,
  e sta **tutto sopra il paesaggio**: a cavallo con la sabbia diventa marrone.
- Nel passo 7 goccia e nome sono un bersaglio solo. Sul tablet le tre gocce non devono mai toccarsi: niente ponte fra loro.

**Fatto quando:** entrare e uscire funziona anche interrotto; dieci trascinamenti a caso dopo la raccolta non rompono niente; l'ora cambia
la luce senza un fotogramma lungo; il luogo scelto è quello che si ritrova nella fine.

### SO3 · La fine, Aspetto, icona, testi

- La schermata dell'engine (design 4), in quest'ordine: la foto (scheda del luogo, comando, tasto per scattare), la frase per tutti e le app,
  Pampa Store, poi «Per chi crea app» con Codice, Installa, Elenco e Misura, i due indirizzi, gli otto passi.
- **Niente numeri scritti a mano.** Un task Gradle legge `docs/riferimento/api/*.md` e scrive famiglie e nomi dei componenti in una risorsa, a
  ogni build; versione, Android minimo e licenza vengono da `ENGINE_VERSION`, `engine.minSdk` e `LICENSE`. Nella pagina lo fa già
  `sorgenti/componenti.py`: è il modello. Una prova cade se il catalogo cambia e la risorsa no.
- **Codice:** il frammento mostrato e copiato è la funzione vera del comando; una prova confronta il testo con quello compilato. È testo
  selezionabile, non un'immagine.
- **Misura:** `Window.addOnFrameMetricsAvailableListener` per due secondi, solo a richiesta, col nome del dispositivo. Prima di misurare non
  mostra numeri. Al massimo due aggiornamenti al secondo: non deve essere lei a tenere sveglio lo schermo.
- **Le app citate** si leggono dal catalogo del Pampa Store il giorno dell'uscita: solo quelle che montano `engine-ui`.
- **Le foto** sono immagini piccole (150 px) prese dalla resa del luogo; al massimo tre, quattro sul tablet.
- GitHub, documentazione e Pampa Store aprono davvero; per lo store si usa `PampaStoreLinks.DOWNLOAD_PAGE`, senza ricopiare l'indirizzo.
- I pannelli nascono insieme al loro contenuto: mai una sagoma vuota.
- Aspetto dietro un tasto solo; licenze e aggiornamento.
- **Icona:** quella scelta, in `sabbia/icona/vetro-A/` (design 11.3): `davanti` è già completo, `sfondo` sono i soli strati, `una-tinta` è il
  livello per i temi. Si ricavano le densità da `intera-2048.png`; provarla nelle forme di Android. Non si ridisegna.

**Fatto quando:** da qui si torna a ogni passo e ritorno; da fermo zero fotogrammi; il codice incollato in un progetto vuoto, seguendo «Installa»,
compila e mostra la barra; le licenze ci sono; i testi inglesi di tutto il percorso sono riletti.

### SO4 · Le prove

La suite si scrive contro i **contratti**, quindi parte insieme agli altri. Matrice minima, per ogni passo:

| asse | valori |
|---|---|
| finestra | `w360dp-h780dp-port-xxhdpi`, `w753dp-h1205dp-port-hdpi`, `w1205dp-h753dp-land-hdpi` |
| tema | chiaro, scuro, AMOLED |
| Android | 35 con vetro nuovo; 32, 31 e 26 per i ripieghi |
| testo | 100%, 200% |
| lingua e verso | italiano, inglese, da destra a sinistra |
| movimento | normale, ridotto |

Non serve ogni combinazione: si parte da un caso di base e si cambia un asse alla volta.

**Che cosa si prova:**
- il percorso intero, avanti e indietro, senza cadere; ricreazione dell'attività in ogni passo;
- **zero fotogrammi** nei due secondi dopo l'assestamento, in ogni passo, con l'orologio di prova fermo;
- **mai più di due scene** composte; al massimo quattro superfici di vetro in vista;
- ogni passaggio interrotto al 20, 50 e 80%: la forma del vetro non salta;
- `pose` di ogni passo nelle tre finestre: tutto dentro lo schermo, comandi compresi;
- `done()` arriva col gesto giusto e non con uno a caso;
- la ripresa: chiusa e riaperta, l'app è allo stesso passo;
- **contrasto nel punto peggiore**, non in media: per ogni scritta si prende lo sfondo senza scritte e si cerca, attorno a ogni pixel delle
  lettere, il rapporto più basso (riquadri 3×3). Piccole 4,5:1, grandi 3:1. Dodici ore nel passo 2, i tre luoghi, la targa del passo 3 a
  cavallo del confine, la fine scorsa a metà. Il metodo è in `sorgenti/prove/peggio.mjs`;
- nessuna scritta appare con l'inchiostro del passo prima: catture ogni 80 ms durante gli otto passaggi;
- nessuna superficie di vetro vuota in vista in nessun fotogramma dell'ultimo passaggio;
- bersagli da 48 dp ovunque, freccia e schede comprese; un tocco sul nome del luogo lo apre;
- una griglia sola: bordo sinistro di titoli, frasi, schede e pannelli uguale entro 1 dp;
- nessun testo tagliato al 200%; ogni passo ha un nome, uno stato e un'azione per TalkBack;
- movimento ridotto: il percorso si fa tutto, e da fermo zero fotogrammi;
- **gli errori delle prime due versioni**, uno per uno: sole e luna non toccano mai le cifre, neanche alle 6 e alle 23:58; le tre gocce del tablet
  non si saldano; aprendo un luogo non restano pezzi del nome sul bordo; le scritte scorse sotto la barra di stato sfumano; «avanti» non salta la scelta del luogo; tornare indietro non conta come gesto
  riuscito; un secondo trascinamento nel passo 8 non rompe la composizione; l'ora scelta resta quella nella goccia e nella fine;
  tornando a un passo dalla fine lo scorrimento si azzera;
- le chiavi di `values/` e `values-it/` sono le stesse; `Step.key` non cambia.

Vetro nuovo in Robolectric: SDK 35, `@GraphicsMode(NATIVE)` e
`FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)`. I ripieghi con `@Config(sdk = [32])` e simili. Il banco c'è già,
`src/testDebug/…/op1/Banco.kt`, e risolve quattro trappole: il programma a otto pezzi non entra in Skia sul PC (se ne vedono due); la sonda che decide fra
vetro chiaro e scuro vuole un lettore di prova; una fotografia si prende al **secondo** disegno, il primo ha ancora gli strati di prima; chi lancia un'Activity vera
senza banco di Compose lo fa una volta sola per classe. Una fotografia del telefono costa circa 4 secondi, una del tablet 13.

**Una prova vale se sa diventare rossa:** per ogni famiglia SO4 rompe la cosa apposta una volta e lo scrive nel rapporto.

## 6. OP3 · La Regia

Solo per `debug` e `film`. Il guscio la chiama da un punto solo:

```kotlin
package dev.antigravity.fluidglass.contract

interface Regia {
  fun start(intent: Intent?): RegiaStart?              // null: avvio normale
  @Composable fun Overlay(start: RegiaStart)           // cerchio del dito e gesti, sopra tutto
}
// RegiaStart: step, hour, place, phrases, script, bare (nudo), touch, store. Una voce per extra: vale il codice.
```

`src/regia/` e `src/senzaRegia/` definiscono tutte e due `val regia: Regia`; la seconda non fa niente.

| extra di lancio | valori |
|---|---|
| `film.step` | le chiavi di `Step`: `drop`, `sun`, … |
| `film.place` | `duna`, `cratere`, `costa` |
| `film.phrases` | `0` nasconde le frasi |
| `film.hour` | da 0 a 24 |
| `film.touch` | `1` mostra il cerchio |
| `film.play` | da `v1` a `v9`, oppure `all`: rifà i gesti da sola dopo 1 secondo, nell'ordine del video (design 11.1) |
| `film.nudo` | `1` toglie barra di stato, freccia, contatore: per video e immagini dello store |
| `film.store` | da `1` a `6`: le composizioni dello store (design 11.2) |

**I gesti automatici** partono da dentro l'app: a ogni fotogramma dello schermo un punto di una curva diventa un tocco
consegnato alla finestra. Guidare il telefono dal PC non va bene: fra un comando e l'altro passano da 0,3 a 9 secondi.

**Fatto quando:** V1–V9 partono con un comando, e `all` fa il percorso intero in 38–42 secondi senza fermarsi; due riprese di fila hanno gli stessi
gesti; nell'APK `release` non c'è nessuna stringa `film.` né classe della Regia (controllo automatico sul dex).

## 7. Integrazione e dispositivi

Chi coordina unisce i rami, senza riscrivere. Dopo ogni unione: compilazione e prove di `:fluid-glass`.

**Build e coda.** Ogni build passa da `gradle-slots` (`gradle_prepare`, poi il comando restituito), con `--no-watch-fs`. Ogni
costruttore lancia solo le prove del suo pacchetto; la suite intera e quella di `:sample` si lanciano una volta sola, dopo
l'integrazione.

**Giro sui dispositivi**, con la build `film`. Prima il Tab S9; la colonna dell'S25 resta aperta finché Alessio non lo rende disponibile, e
va chiusa prima dell'uscita:

| | S25 | Tab S9 |
|---|---|---|
| gli otto passi e la fine, uno per uno | ✓ | ✓ in piedi e sdraiato |
| gli otto passaggi, avanti e indietro, anche interrotti | ✓ | ✓ |
| luminosità bassa e alta, e il sole vero sullo schermo | ✓ | ✓ |
| Perfetto sui passaggi 1→2, 3→4, dentro il luogo (7) e sul trascinamento del sole | ✓ | ✓ |
| contatore a zero da fermo, in ogni passo | ✓ | ✓ |
| memoria dopo tre giri interi | ✓ | ✓ |
| rotazione e finestra divisa a metà gesto | — | ✓ |
| il percorso con una mano sola | ✓ | — |

**Numeri scelti guardando, non calcolando:** raggio del ponte (passi 4 e 5), velocità del fronte, riflesso e
ingrandimento del vetro limpido (E1), quanto si deve trascinare per raccogliere (passo 8). Si provano due o tre valori e sceglie Alessio.

## 8. La revisione cieca dei tre critici

Tre critici guardano **lo stesso materiale, ognuno per conto suo**: Opus 5.6, GPT-6.3 Astra e Gemini 4 Neon.

**Le regole della cecità.**
- Nessuno sa che ci sono gli altri due, né che cosa hanno scritto.
- Nessuno sa chi ha costruito che cosa. Dal materiale si tolgono sigle dei pacchetti, nomi dei rami, autori dei commit e righe
  `Co-Authored-By`: si consegna una copia dell'albero, non la storia di git.
- Il critico Opus **non** è uno di quelli che hanno costruito: è un thread nuovo, senza il contesto del lavoro.
- Il testo del compito è identico, parola per parola. Non contiene dubbi o difetti già noti a chi coordina.
- I rapporti si aprono e si confrontano **solo quando ci sono tutti e tre**.

**Quando.**

| giro | materiale | domanda |
|---|---|---|
| 1. Direzioni (**fatto**, 22/12) | la pagina con le tre direzioni | tutti e tre hanno scelto Sabbia; le correzioni sono nel design |
| 1 bis. Sabbia in otto passi (**fatto**, 22/12) | la pagina, le immagini, il video | 7,6 · 7,6 · 6,8: sì dopo le correzioni, che ora sono nel design |
| 2. App integrata, dopo i dispositivi | design, albero dei sorgenti, APK `film`, catture, misure | l'elenco qui sotto |
| 3. Dopo le correzioni | lo stesso, aggiornato | i difetti gravi sono chiusi, e ce ne sono di nuovi |

**Che cosa si controlla nel giro 2.**

1. **A prima vista:** ogni passo regge come immagine di copertina; in tre secondi si capisce che cosa fare; nessun passaggio sembra un
   taglio o una dissolvenza.
2. **Architettura:** contratti rispettati, file al loro posto, zero dipendenze di troppo, nessun `INVISIBLE_MEMBER` fuori dalle
   prove.
3. **Vetro:** un vetro-guida solo per tutto il percorso, nessuna scala o ombra sul suo nodo, un solo fondale, nessun vetro dentro la
   registrazione che lo contiene, conteggio delle superfici.
4. **Resa e contrasto** dalle catture di ogni passo.
5. **120 Hz:** ricomposizioni durante lo scorrimento, letture di stato fuori dalla fase di disegno, oggetti creati a ogni
   fotogramma.
6. **Rilascio:** `lintDebug`, `lintVitalRelease`, `assembleRelease` con R8, `tools/allineamento-16kb.py`, firma `pampa.jks` con v1,
   v2 e v3 (`apksigner verify`), id e versione, Regia assente.
7. **`:sample` intatto:** stesse prove verdi, stessi id di debug e bench.

Le build e le prove dei punti 6 e 7 le lancia **una volta sola** chi coordina, e dà ai tre gli stessi esiti.

**Come si confrontano.** Ogni critico consegna un elenco con gravità, file e riga (o immagine e punto), e una prova per ogni
difetto grave. Chi coordina mette i tre elenchi in una tabella:

- trovato da due o tre: si corregge;
- trovato da uno solo: si riproduce prima di decidere. Non si scarta perché è solo;
- pareri opposti sul gusto: decide Alessio, con le due immagini accanto.

Le correzioni le fa chi possiede il file. Il giro 3 usa critici **nuovi**, con i rilievi del giro 2 riuniti e senza firma.

## 9. L'uscita

Solo con l'ok esplicito di Alessio, dopo R40 e riprese.

1. Allineare `fg4/base` alla R40 completa e rifare la suite.
2. Provare l'aggiornamento **sopra** Fluid Glass 2.0.0 dello store: stesso id, stessa firma, `versionCode` più alto.
3. Aggiornare descrizione, icona e schermate dello store; oggi la scheda parla ancora di galleria e Playground, e non ha
   schermate.
4. Al publisher va detto **esplicitamente** di usare `:fluid-glass`. Controllato il 21/12: da solo oggi sceglie un modulo di prova
   (`engine-viewer/prova/app`).
5. Solo allora si aggiorna `manifest.json`.

## 10. Rischi

| rischio | segnale | che cosa si fa |
|---|---|---|
| La rinomina rompe qualcosa in `:sample` | una prova che prima passava cade | piano B di 4.1; nessun altro parte finché non è verde |
| E1 o E2 arrivano tardi | OP1 non riesce ad avere il vetro limpido, o le gocce ferme si separano | i ripieghi del design 8.2; si perde un po' di trasparenza, non il percorso |
| `morphTo` fra gruppi con pezzi in numero diverso non convince | nei passaggi il vetro scatta o si accartoccia | sempre otto pezzi: quelli che non servono stanno dentro agli altri |
| **La sabbia costa troppo** | OP5 misura sopra 4 ms sul Tab S9, o la scena da telefono supera i 4 ms | nell'ordine: altezza a un terzo di risoluzione, meno passi d'ombra (da nove a cinque), un solo livello di rumore; per ultima cosa solchi pre-disegnati |
| Vetro e sabbia sfasati di un fotogramma | i solchi inseguono la goccia lanciata | tutti e due leggono la posizione nella stessa fase di disegno; lo si prova con un lancio ripreso a 120 Hz |
| Un passo non si capisce | alla prova dei tre secondi si sbaglia gesto | si cambia la posa iniziale, non si aggiunge testo |
| Il vetro non si nota | in una foto da 124 px non si vede il bordo della goccia | si aumenta la differenza fra i due colori sotto, non il riflesso |
| Un colore dà fastidio al sole o a luminosità minima | sul dispositivo si perde un solco o una scritta | si cambia la tavolozza in `K/world/`, non le scene |
| La R40 cambia un pezzo usato qui | la compilazione cade allineando | si aggiorna chi possiede il file; nessuna copia dell'engine nell'app |
| Limite di un account Claude | Opus e Sonnet fermi | si usa l'altro fra primario e secondario, poi si aspetta o si chiede ad Alessio. Astra e Neon non prendono i pacchetti grandi al loro posto |
| **L'S25 non rispetta la stima** | il primo giro sul telefono vero dà più di 4 ms, o i tempi salgono col calore | stessi rimedi della sabbia, solo sul telefono; per questo l'S25 va provato appena c'è, non il giorno dell'uscita |
| I critici non sono davvero ciechi | un rapporto cita un pacchetto, un ramo o un altro critico | quel rapporto si butta e si rifà con un critico nuovo |

## 11. Il compito da dare a ciascuno

Da copiare, riempiendo le parti fra parentesi quadre.

> Costruisci il pacchetto **[sigla]** di Fluid Glass 4.0. Leggi per intero `docs/fluid-glass-app/design.md` e
> `docs/fluid-glass-app/piano-costruzione.md`, poi la skill `fluid-engine` per i componenti che usi. Parti dal commit **[sha di OP1]** sul
> ramo **[ramo]**. Tocca **solo** i file del tuo pacchetto (sezione 3 del piano). Non modificare l'engine né `:sample`: se trovi
> un difetto, scrivilo. Usa solo API che esistono, controllate nei sorgenti. Le build passano dalla coda `gradle-slots`. Niente
> push e niente tag. Alla fine: commit, foto di ogni passo su telefono e tablet, la striscia di ogni passaggio, prove
> lanciate con il loro esito, e che cosa **non** hai potuto verificare.

## 12. Che cosa non è verificato in questo piano

- La base (OP1) compila e ha le sue prove, ma **niente è stato provato su un dispositivo**: 120 Hz, tatto, TalkBack vero, i due vetri del
  passaggio fra goccia e targa. Il copione per il Tab S9 è in `D:/fluid-engine-archivio/fluid-glass-4/op1/copione-tab-s9.md`.
- Sul PC di un vetro a più pezzi se ne disegnano solo due: le cinque gocce del passo 4 e i tre luoghi interi si giudicano sul dispositivo.
- Che gli account rispondano viene da chi coordina, non da un controllo fatto qui.
