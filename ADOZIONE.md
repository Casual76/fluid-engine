# Portare l'engine su tutte le app

Ordine deciso da Alessio il 2026-08-23: **ClasseViva Expressive → Pampa Store → KeyVoice →
universal_converter**, con Pampa widgets in coda (vedi in fondo).

## La distinzione che conta

Un'app può stare sull'engine a tre profondità diverse, e confonderle è il modo più rapido per
promettere qualcosa che non arriva:

| profondità | cosa cambia | si vede? |
|---|---|---|
| **tema** — `FluidTheme` | colori, tipografia, angoli, curve di animazione | poco: l'app resta strutturata com'era |
| **componenti** — `FluidScreen`, `FluidListGroup`, `GlassMaterial`, la fisica dello scroll | com'è fatta ogni schermata | **sì**: è qui che arrivano il vetro e l'overscroll |
| **moduli senza UI** — `engine-update`, `engine-config` | aggiornamento in-app, feature flag | no, per definizione |

Questo documento è il piano per arrivare ai **componenti**, e lo stato di ogni app.

| app | tema | componenti | note |
|---|---|---|---|
| ClasseViva Expressive | ✅ | ✅ | li aveva gia': la migrazione ha tolto la copia locale |
| universal_converter | ✅ | ✅ | `FluidScreen` su principale, impostazioni e log |
| Pampa widgets | ✅ | ✅ | `FluidScreen` + la barra flottante in vetro (`FluidTabBar`, deprecata dalla 2.12.0: delega a `FluidFloatingTabBar`) |
| Pampa Store | ✅ | ✅ | Android Compose nativo: `FluidScreen`, tab bar/rail, componenti e vetro condivisi |
| KeyVoice | — | — | **in pensione** (1/12/2026, D-17 della Fluid Keyboard): non si sviluppa più e non entra nella grande uscita; la sostituisce Fluid Keyboard |
| Fluid Keyboard | in corso | in corso | la tastiera nuova con la voce di KeyVoice che passa da PampAI; piano in `Fluid-keyboard/PIANO.md`, richieste all'engine K-xx |

---

## Fase 1 — ClasseViva Expressive ✅ fatta (2026-08-23, engine 1.2.0)

**8499 righe cancellate, 269 rimaste.** La copia locale del design system non esiste piu':
`core-designsystem` dipende da `:engine-ui` e tiene solo quello che e' di ClasseViva.

Cosa e' rimasto nell'app, e perche':

| file | righe | perche' non e' dell'engine |
|---|---|---|
| `AppTheme.kt` | 109 | il verde del marchio, il guscio su `FluidTheme`, e la mappa da `AppSettings` a `EngineSettings` |
| `FeatureHero.kt` | 71 | `FeatureIdentity`: sa cosa sono voti, agenda e assenze |
| `GradePill.kt` | 35 | sa cos'e' la sufficienza |
| `SyncStatusBridge.kt` | 54 | "anno non iniziato" e' un booleano nel dominio e una frase nell'engine |

**Deviazione dal piano, deliberata:** il piano diceva di cancellare `core-designsystem`. Il modulo
resta, ma come **strato dell'app** invece che come copia del design system: dichiara
`api project(':engine-ui')`, quindi i sette moduli feature continuano a dipendere da lui e nessun
loro `build.gradle` e' stato toccato. La copia e' sparita, il modulo no.

**Cosa e' andato nell'engine:** `FluidHero`. Era rimasta fuori dall'estrazione perche' sembrava
specifica, e invece il dominio stava solo nei nomi dell'enum. Ora l'engine ha `FluidHeroTone` (una
posizione sull'anello delle tre famiglie di accento) e `FluidHeroMotif` (la forma sul fondo), e
l'app mappa le sue sette sezioni su quella coppia.

**Cosa e' stato cancellato senza portarlo:** `Animations.kt`, cioe' `bouncyClickable`. Era un guscio
di compatibilita' su `fluidPressable` con **zero chiamanti**.

**Verificato:** build debug e release firmata, test verdi, installata sul dispositivo, home / voti /
altro guardate una per una. Si vede identica a prima — che era il risultato atteso e va detto cosi'.

### Le tre cose che hanno richiesto attenzione

1. **I nomi dei preset dell'accento.** Le impostazioni salvano la scelta per nome e la confrontano
   con `preset.name`. L'engine chiama "fluid" quello che ClasseViva chiamava "expressive": prendere
   la lista dall'engine avrebbe fatto apparire *nessun* preset come selezionato a chiunque avesse
   gia' scelto il blu. La lista resta nell'app, con i nomi storici e gli stessi colori.
2. **Il tipo dello stato di sincronizzazione.** L'app ne ha uno nel dominio, l'engine uno suo. Non
   vanno unificati: nel dominio `schoolYearNotStarted` e' un booleano perche' decide un
   comportamento, nell'engine e' una frase perche' li' serve solo da dire. Si converte al confine.
3. **Un nome pienamente qualificato** nel codice (`dev.antigravity...theme.QuickAction(`) che la
   riscrittura degli import non vede. Cercarli prima: `grep -rn "core.designsystem\." --include=*.kt`.

---

## Fase 2 — Pampa Store ✅ fatta (2026-08-24, Android + engine 1.2.x)

Il vecchio client Compose Multiplatform e' stato rimosso. Pampa Store e' ora un'app Android Compose
nativa che include direttamente `engine-ui`: Home, Catalogo, Dettaglio e Altro usano `FluidScreen`,
la navigazione adattiva usa la barra in basso (allora `FluidTabBar`, oggi `FluidFloatingTabBar`) e
`FluidTabRail`, e liste, controlli, motion e backdrop sono gli stessi di ClasseViva. Non esiste piu'
un porto del look da riallineare a mano.

Con Fluid Engine 1.3.0 il chrome passa al nuovo Fluid Glass ottico. Le azioni refresh della barra
usano `FluidBarAction`; ricerca, filtri, hero, righe e pulsanti dentro le pagine restano solidi per
scelta, non per migrazione incompleta.

---

## Fase 3 — KeyVoice ⏹ in pensione

**Decisione di Alessio del 1/12/2026 (D-17 del piano della Fluid Keyboard):** KeyVoice non si sviluppa più e non entra
nella grande uscita dell'engine 4.0. Il suo concetto (la voce con l'AI) vive nella **Fluid Keyboard**, una tastiera vera
sull'engine 4.0 la cui trascrizione passa da PampAI. Quanto segue resta come storia della fase.

**Non e' una migrazione, e' una riscrittura**, e per questo si e' fermata qui invece di procedere.
KeyVoice e' tutta View e XML: prendere i componenti dell'engine significa riscrivere l'interfaccia
in Compose, non aggiungere una dipendenza.

Lo stato oggi: KeyVoice usa `engine-update`, che era il pezzo che le serviva davvero — l'updater
in-app non e' piu' 450 righe sue. Se la risposta e' "no", l'app resta cosi' e non le manca niente.

Se la risposta e' "si'", lo scopo e' uno solo: **`MainSetupActivity`**. E' gia' una lista di
sezioni con interruttori, quindi mappa quasi uno a uno su `FluidScreen` + `FluidListGroup` +
`FluidListRow`. Restano fuori il servizio di accessibilita' e la tastiera, che sono View per buone
ragioni: disegnano dentro finestre che non sono un'Activity.

Il costo vero non e' scrivere le schermate: e' che l'app usa `viewBinding` e non ha Compose, quindi
arriva anche il compilatore Compose, il BOM e un aumento dell'APK per un'app che oggi pesa 3,4 MB.

---

## Fase 4 — universal_converter ✅ fatta (2026-08-24, engine 1.2.0)

`FluidScreen` al posto di `Scaffold` su principale, impostazioni e log: titolo grande che si ritira
nella barra, barra in vetro, bordo elastico. Impostazioni su liste raggruppate, con il controllo
segmentato dell'engine al posto dei chip per il tema. Anche l'anteprima passa al segmentato.

`PreviewScreen` resta su `Scaffold` apposta: e' un visualizzatore a tutto schermo, non una pagina
che scorre, e `FluidScreen` e' una lista.

---

## Fase 5 — Pampa widgets ✅ fatta (2026-08-24, engine 1.2.0)

`FluidTabBar` (oggi `FluidFloatingTabBar`; il vecchio nome è deprecato e delega) al posto di
`NavigationBar`: la barra fluttua sopra il contenuto invece di occupare una fascia in fondo, ed e'
per questo che il contenuto le scorre sotto e si vede sfocato attraverso. Lo `Scaffold` sparisce
perche' la sua `bottomBar` toglie spazio; lo spazio torna al contenuto come `bottomInset`, cosi' le
liste finiscono sopra la barra e non dietro.

`FluidScreen` su store e impostazioni. Il conteggio dei widget passa da pastiglia accanto al titolo
a **faccetta della barra**, dove scorre quando il titolo si e' ritirato.

**La griglia diventa righe di due dentro la lista della pagina.** Una lista dentro un'altra lista
non scorre: quella interna prende il gesto e la pagina resta ferma, quindi il titolo non si
ritirerebbe mai e il bordo elastico non si sentirebbe. E' la trappola in cui si cade convertendo una
schermata a `FluidScreen`, e va cercata prima.

I widget Glance non usano ancora `engine-widget`: e' incluso e pronto.

---

## Fase 6 — il vetro, rifatto (2026-08-24, engine 1.4.0)

Non è una migrazione di un'app: è la sostituzione del materiale che tutte usano.

**Cosa c'era.** Un'ottica scritta a mano che fingeva la rifrazione dipingendo gradienti in un bordo
di due dp, e che per compensare alzava la tinta fino a 0.86 di opacità. Il risultato reggeva in uno
screenshot e crollava in mano: nessuna piega dello sfondo, nessuna risposta al dito, controlli che
erano pastiglie grigie con sopra un'icona.

**Cosa c'è.** La libreria `backdrop` di Kyant ([AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass),
Apache-2.0), copiata come sorgente in `engine-ui/.../ui/glass/`. Lente vera con campo di distanza
della forma del pannello, dispersione cromatica, bordo speculare orientato, ombra interna. `GlassMaterial`
non disegna più niente: sceglie quanta ottica riceve ogni ruolo. La tinta è scesa a un terzo e la
sfocatura è raddoppiata — la leggibilità si compra con il raggio, non con l'opacità.

**Cosa cambia per chi usa l'engine.** Le firme pubbliche (`rememberGlassBackdrop`,
`glassBackdropSource`, `glassSurface`, la barra (`FluidTabBar`, oggi `FluidFloatingTabBar`),
`FluidBarAction`) sono le stesse. Cambia `GlassOptics`, che ora parla di altezza e quantità di rifrazione invece di larghezze di rim, e
`glassControlSurface`, che vuole il backdrop da rifrangere. Nessuna app le usava direttamente.

**Il pezzo che si sbaglia.** Un controllo appoggiato a una barra deve rifrangere la barra. Passargli
la pagina ci apre dentro un buco — ci siamo passati, si vede benissimo. Chrome espone
`LocalGlassBackdrop` già composto; usarlo.

**Come si guarda.** `sample/` è la galleria: si compila da `./gradlew.bat :sample:assembleDebug`
dentro il repo dell'engine e mostra ogni superficie sopra riquadri saturi a righe. Esiste perché il
vetro precedente è stato messo a punto interamente su screenshot, ed è precisamente il modo di
sbagliare che un materiale visibile solo mentre lo tocchi produrrà sempre.

**Crediti.** Vetro di Kyant, Apache-2.0 — `LICENSES/AndroidLiquidGlass.md`. La strada l'abbiamo
imparata da [Square](https://github.com/Lelonio/Square) di @Lelonio. `fluidLicensesSection()` mette
l'elenco nella pagina "informazioni" di ogni app: l'avviso Apache deve viaggiare con l'APK, non
restare in un Markdown nel repo. **Ogni app che aggiorna all'engine 1.4.0 deve aggiungere quella
sezione.**

---

## Fase 7 — il vetro entra nella pagina (2026-08-25, engine 1.5.0)

Di nuovo non è una migrazione: è quello che mancava perché la Fase 6 si vedesse. Il materiale 1.4.0
funzionava nella galleria e in un'app vera era **invisibile**, per un motivo che non è un bug: le
pagine sono superfici grigie piatte, e una lente che rifrange una pagina piatta produce una pagina
piatta. Non c'era niente da guardare attraverso.

**Il canvas ambientale.** `FluidScreen(ambient = FluidAmbient(tone, motif))` dipinge sotto la pagina
tre lavate radiali sull'accento e il motivo dell'hero ingrandito. È opaco: la pagina nel suo insieme
resta opaca, e l'invariante delle transizioni di rotta — con i suoi test — non si muove.

**Due registrazioni, non una.** È il vincolo che decide tutto il resto. `FluidScreen` registra il
corpo che scorre; una card *dentro* quella lista che campionasse quella registrazione conterrebbe se
stessa, ed è un feedback ottico che nel vetro si vede subito. Quindi il canvas si disegna e si chiude
*prima* che la lista esista: il vetro nel contenuto rifrange solo la lavata, la chrome rifrange
canvas + corpo impilati (`rememberCombinedGlassBackdrop`).

**Il vetro nel contenuto.** `FluidCard`, `FluidListGroup` e `FluidMetricTile` prendono `glass = true`.
È una **richiesta**: senza canvas in scope, o sotto API 31, il modificatore torna intatto e il
componente disegna la superficie opaca di sempre. E il vetro va sul contenitore: un gruppo di dodici
righe è un nodo, non dodici.

**Il modale dentro la radice.** `ModalBottomSheet` e `Dialog` vivono in una finestra di piattaforma
separata e non possono leggere il `GraphicsLayer` dell'app — non è un difetto, è un confine di
sistema, e `FluidSheet` resta deprecato con quella nota. `FluidGlassModalPortal` scrive il proprio
contenuto in un host alla radice, quindi il pixel esce sopra la tab bar e il vetro campiona davvero
la pagina. Quattro presentazioni: `Popover`, `Sheet` (trascinabile in basso per chiudere, con
nested-scroll che negozia con la lista dentro), `ContextMenu` in stile iOS e `Expand`, che cresce dal
rettangolo della riga che l'ha aperto.

**La taratura, dopo averla guardata in mano.** La sfocatura è scesa ovunque: barra 10 dp, modale 7,
pop-up 5, capsula 3.6, controlli 2.8, contenuto 1.6. Il pop-up stava a 12 dp **sopra** uno scrim che
aveva già sfocato gli stessi pixel, e il risultato non era vetro: era una card grigio chiaro con
attorno un bordo bianco. Il materiale è la *piega*, la brina serve solo a tenere leggibile il testo
sopra.

*Aggiornamento, engine 2.12.0.* Quei numeri sono quelli del riferimento di allora, 2 dp. Dalla 2.12.0
il riferimento è **2,5 dp** e ognuno sale di un quarto: barra 12,5 dp, modale 8,75, pop-up 6,25,
capsula (`Floating`) 4,5, controlli (`Interactive`) 3,5, contenuto 2, contenuto impilato
(`StackedContent`) 4,5. In più c'è la regola della taglia: sotto i 64 dp di lato corto un pannello
non cambia, e fino ai 320 dp sfoca fino al doppio e rifrange di più (altezza ×1,6, spostamento al
bordo ×1,8), quindi un modale grande arriva a 17,5 dp. Il perché, e il vincolo del padding della
cattura, sono in `skill/fluid-engine/references/regole.md`.

**Il difetto che si vedeva di più.** Il menù contestuale mostrava ogni riga due volte: la riga
sollevata è un pannello di vetro, e la riga vera era ancora nella pagina sotto di lei, quindi
arrivava una seconda volta rifratta e spostata di qualche pixel. Ora l'ancora smette di disegnarsi
mentre la sua copia è nell'overlay (`FluidGlassModalEntry.lifted`), e torna solo quando l'overlay ha
finito di uscire — non un fotogramma prima, o l'uscita mostrerebbe di nuovo le due.

**Misurato sul dispositivo** (SM-S931B, build di release, scheda Chrome, dieci scroll):
1.72% di fotogrammi in ritardo, 90° percentile 18 ms, un vsync perso. La scheda con più vetro della
galleria dà gli stessi numeri delle altre. Il costo è tenuto giù registrando la catena di
`RenderEffect` a risoluzione ridotta (`backdropScale`, da 1.0 a 0.4 al crescere del raggio).

**Guardato**: chiaro e scuro, `fontScale` 1.3, pop-up, menù contestuale, foglio, fold della barra,
trascinamento della pastiglia fra le schede. 78 test verdi.

---

## Fase 8 — ClasseViva col vetro addosso, e il conto pagato (2026-08-25, engine 1.5.1 → 1.5.4)

Il piano "Fluid glass redesign": fondale per sezione + contenuto in vetro (fase 1a), liste in
gruppi di vetro (1b delle liste), e la circolare che si apre in un pop-up di vetro dalla riga che
l'ha aperta (1b del piano). Le rotte `communication-detail` e `note-detail` non esistono più: il
dettaglio, che esisteva **tre volte**, è un `FluidGlassModalPortal` solo, e i deep link aprono la
tab e poi il modale.

Tre difetti trovati portandolo sul **tablet** (SM-X710), che è il motivo per cui si prova su più di
un formato:

1. **La pagina Voti arrivava nera.** Un gruppo lista è alto quanto le righe che uno ha — 84 voti,
   sedicimila pixel — e oltre il tetto delle texture GPU la registrazione torna vuota: nero. Difesa
   in due metà: la cattura si stringe da sola (`fitToTexture`, 1.5.1) e il compositing offscreen del
   nodo non esiste più (1.5.3). L'app spezza comunque a dodici righe, perché un pannello di cui non
   vedi mai i bordi non si legge come un pannello.
2. **La pagina Voti scorreva a 10 fps** (p90 101 ms). Non era la catena ottica: era il layer
   offscreen del nodo vetro, che ri-rasterizzava l'intero pannello — testo compreso — a ogni
   fotogramma, per un isolamento che su una pila tutta `SrcOver` non cambia un pixel. Tolto quello
   (e dimezzata la cattura del solo ruolo Content, `GlassOptics.backdropResolution`): **27 ms**,
   in linea con le pagine senza vetro. Misurato con `dumpsys gfxinfo framestats`, che è quello che
   ha puntato al RenderThread invece che alla GPU.
3. **Il titolo grande stava sotto il rail.** Le ancore del morph mescolavano coordinate della
   finestra e coordinate dello schermo; sul telefono coincidono, sul tablet il rail rientra la
   pagina di 100 dp e la differenza diventava una traslazione (1.5.4).

**Guardato sul tablet**: nativo e in formato telefono (`wm size 1080x2340`), chiaro e scuro, Voti
con tutti gli 84 voti, pop-up della circolare aperto dalla riga, chiuso da scrim e da back.

---

## Fase 9 — la fase 1 chiusa: interazioni, non superfici (2026-08-25, engine 1.6.0 → 1.8.0, app 7.4.0)

Il giro di QA di Alessio su telefono e tablet ha spostato il lavoro dal *come appare* al *come
risponde*, ed è lì che stavano i difetti veri — quasi tutti dell'engine, quasi tutti della stessa
famiglia: **qualcosa si muove e qualcos'altro tiene una fotografia di dove stava prima.**

- **La qualità che scende scorrendo** (1.6.0–1.7.0, `FluidGlassQuality`): durante un lancio la
  sfocatura cala verso un pavimento, la dispersione si spegne, la cattura si dimezza; a pagina ferma
  tutto risale. Approvata a occhio: "non si vede nemmeno".
- **La banda senza vetro sulla capsula**: `layerCoordinates` con `neverEqualPolicy` + cattura
  sporcata al cambio di backdrop. Una sorgente che si muove ora ridisegna chi la campiona.
- **La pillola che rompeva i tasti**: la traslazione stava nel layer del vetro, DOPO i gesti — la
  zona di tocco restava sul primo segmento. Ora sta prima, come in `FluidTabBar`.
- **La chiusura dei pop-up**: la lambda del contenuto è UN contenitore mutabile per call site — non
  esiste "l'ultima lambda buona" da rigiocare, alla chiusura le catture sono già null. La variante
  `FluidGlassModalPortal(item = ...)` congela il dato, e il pannello esce intero: morpha nel
  rettangolo esatto della riga che l'ha aperto (richiesto esplicitamente: "il pulsante diventa il
  pannello"), col vetro `sampleOnce` che viaggia con lui e l'alpha che si dissolve prima di toccare
  la riga.
- **La riga che perdeva il testo** scegliendo un'azione dal menù: la preview sollevata sfumava sul
  suo orologio mentre la riga vera restava nascosta fino a fine uscita. La preview ora non sfuma
  mai: ai due estremi coincide con la riga al pixel, e lo scambio è invisibile.
- **L'indice sezioni rifatto**: a riposo tacche e basta, toccato si dispiega in una rotaia di vetro
  a tutta altezza con una lente che segue il dito. La striscia consuma i propri gesti, o la lista
  glielo ruba.
- **I menù sui tasti barra** (`FluidBarAction(actions = ...)`): tenuto premuto, il tasto diventa il
  menù (presentazione Expand). E il clip degli angoli ora prende la stessa decisione per-misura
  della tinta: niente più mezzelune chiare sui pannelli.

Nell'app: **tutti i 17 `FluidSheet` sono diventati portali** (1.5 del piano ✅), i menù contestuali
fanno cose vere (firma dalla lista, allegati aperti direttamente, una voce per file), l'Orario
mostra un giorno alla volta coi tasti che scelgono invece di scrollare, il rail del tablet non
esiste più (capsula ripiegabile in basso a sinistra, su ogni formato), e i pannelli di vetro sono
a 8 righe perché il fotogramma d'ingresso di un pannello nuovo era il singhiozzo residuo delle
liste lunghe.

**Pubblicata** come 7.4.0 stabile sul Pampa Store, engine agganciato pulito a `engine-1.8.0`,
doctor verde, test engine e app verdi, guardata su entrambi i dispositivi.

**Noto e rimandato**: dopo "Firma per confermare" la lista si svuota per ~1 s durante il sync
forzato (repository, non engine); l'uscita del pop-up sfiora ancora la riga per un fotogramma —
lo scambio perfetto richiederebbe il lift della riga anche per i portali, come per i menù.

---

## Fase 10 — Fluid-physics, e la galleria diventa un'app (2026-08-25, engine 1.9.0, Fluid Glass 1.0.0)

La capacità che mancava: **qualsiasi forma di vetro diventa qualsiasi altra**, con la rifrazione
che segue la sagoma mentre viaggia. Un sottosistema nuovo in `engine-ui` (`ui/fluidphysics`):
`FluidForm` (Slab / Poly / Group fino a sei pezzi con ponte liquido smin), `FluidPhysicsState`
(morphTo con ritargeting e scalo automatico per i viaggi gruppo↔sagoma), `fluidPhysicsSurface`
(vetro vero sui tre tier Full/Balanced/Lite), `fluidPhysicsContent` (il contenuto non si stira:
dissolvenza e zoom uniforme). Il clip del layer resta fermo per contratto — la silhouette la
scolpisce l'alpha dello shader — e a riposo la superficie tiene un'istanza stabile: il morphing è
transiente, e la vecchia proibizione resta valida per le schermate.

Le lezioni pagate sul dispositivo, coi collage dei fotogrammi (nostri e di iOS 18 al
rallentatore): AGSL vuole indici costanti negli array uniform (il vertice precedente si trasporta,
non si indicizza); una fusione non estrapola oltre il coincidere (il doppio bordo si vede); la
molla dei contenitori è `standard`, mai `fluid` — i pannelli Apple non rimbalzano, il rimbalzo è
degli elementi piccoli (**corretto nella Fase 11**: la card ancorata rimbalza, per richiesta
esplicita, e il rimbalzo è geometrico); e il termine a cupola (depthEffect) è quello che fa
leggere un pezzo da dimostrazione come palla di vetro invece che adesivo lucido.

La `sample/` è diventata **Fluid Glass** (`dev.antigravity.fluidglass`, slug store `fluid-glass`):
cinque schede — la nuova è il Playground, il banco di prova del motore con preset, disegno a mano
libera, molle e tier dal vivo, loop A↔B per gfxinfo, forme salvate, e il lato pratico (due tasti →
menù → pop-up). Identità da store completa: firma pampa V1+V2+V3, minify, icona adattiva,
aggiornamento in-app dal manifest.json del repo, versionamento suo (1.0.x, separato dall'engine).
**Dalla 4.0 non è più così**: l'app Fluid Glass è il modulo `fluid-glass/`, nuovo, e la `sample/` torna il laboratorio
(release `dev.antigravity.fluidglass.lab`; debug e bench con gli id di sempre).

**Misure su S25** (release, framestats): loop cerchio↔quadrato ~120 fps con jank 2,1%; il caso
peggiore stella↔blob (anello a 60+ vertici) ~90 fps con jank 2,3%. Tab S9 da guardare al prossimo
aggancio.

**Rimandato, deliberatamente**: la migrazione dei componenti reali (FluidGlassModal, menù
contestuale) sopra Fluid-physics — il ramo 1.8.x è appena stato stabilizzato in sei release, e il
motore doveva prima dimostrarsi nel Playground. È la prossima fase naturale.

---

## Fase 11 — i preset passano a Fluid-physics (2026-08-26, engine 1.9.7, Fluid Glass 1.0.4)

La fase che la 10 aveva rimandato: **il tasto diventa davvero il pop-up**, e lo diventa in ogni app
che aggiorna l'engine, senza toccare i call-site. `FluidGlassModalPortal` con `origin` e la
presentazione `Expand` aprono una finestra Fluid-physics che viaggia dal rettangolo dell'ancora al
pannello con la rifrazione addosso; `fluidExpandOrigin` registra l'immagine della riga e la
nasconde mentre la finestra è in scena, così quello che l'occhio segue è **una** cosa che si
trasforma. Il gancio per i componenti che un orologio ce l'hanno già è
`FluidPhysicsState.driveExternally`: la fisica fa la finestra, il progresso resta delle molle del
chiamante. Nuovo anche `FluidMorphMenu` (il tasto che si espande nel proprio menù; dalla 2.12.0
`FluidGlassMenuButton`, che mostrava il pannello *sopra* il tasto, è deprecato in suo favore, e la
migrazione vuole uno stato e un host alla radice). Menù contestuale delle righe e `Sheet` restano
com'erano, per scelta.

**La molla, rivista.** Due tempi, e la differenza è chi sta aspettando: i morph avviati da un tocco
secco tengono il viaggio della casa (rincorsa lunga, molla, posata); tutto ciò che l'utente sta già
aspettando — un long-press di 400 ms, un modale — con la rincorsa lunga si legge come lentezza, e
vuole una rincorsa breve e ripida o una molla sola. E la card ancorata **rimbalza**, richiesta
esplicita di Alessio ("eccessivamente in fuori su tutti i lati, poi torna"): il rimbalzo è
geometrico (`overshootInflation`, gonfiore uniforme della silhouette), scala con la taglia del
pannello e ha un tetto sull'asse X perché al picco non finisca a ridosso dei bordi.

**Tre trappole, pagate una per una sui fotogrammi** — ora in `references/regole.md`, perché nessuna
si vede ragionando: (1) scalare il layer di una superficie di vetro scala anche il fondale
campionato, e il testo *dietro* il vetro si muove; (2) il primo e l'ultimo fotogramma di vita di un
nodo possono disegnare con le proprietà di default, che su uno scrim è un lampo a piena forza —
misurato, 190 di luminanza in una serie a 214; (3) gli `exports` di uno scrim registrano il
materiale a forza piena, quindi chi campiona quel composito resta scuro mentre lo scrim vero sfuma.

**Metodo di verifica, aggiornato**: estrarre i fotogrammi con `-fps_mode passthrough` (`fps=30` su
un video a frame rate variabile riordina e duplica, e una cronologia sbagliata porta a diagnosi
sbagliate), e per i difetti di un fotogramma solo usare `signalstats,metadata=print` — la luminanza
per frame, dove un lampo è un picco isolato in una serie che dovrebbe essere monotona.

**Aperto**: Tab S9 mai guardato (scollegato per tutta la sessione); dentro la finestra morph il
`paneGlass` non esporta, quindi il vetro-su-vetro interno non rifrange.

## Fase 12 — il tablet usa lo spazio (2026-09-23, engine 2.5.0 → 2.5.2, app 7.12.0 beta)

Richiesta di Alessio: «migliorare l'app per tablet facendo uso migliore dello spazio», con una nota
presa da altre app: **attento al fondale, che non diventi strano o doppio**. Due decisioni sue:
la navigazione resta **una sola, la pillola** (il rail era gia' stato tolto), e lo spazio si
guadagna dentro le pagine; e sulle pagine larghe **il motivo del fondale si spegne**, perche'
accanto alla fascia in cima si leggeva come un secondo motivo.

Nell'engine: `FluidListDetailScaffold` (elenco+dettaglio su un fondale solo, la pillola che
rifrange l'elenco), `FluidDetailContent`/`FluidDetailPlaceholder`, `FluidListRow(selected,
disclosure)`, le pagine a colonne (`FluidScreen(metrics)`, `fluidColumns`, `fluidGridItems`,
`FluidMasonry`), il foglio che si ferma a 620 dp, il tono Danger rosso davvero, le colonne che
calano col testo grande, e `FluidTextField` che con `minLines > 1` e' finalmente su piu' righe.

Nell'app, sul tablet in orizzontale: Bacheca, Agenda (calendario largo, giorno accanto),
Impostazioni, Compiti, Didattica, Documenti e Professori a due pannelli; Home, Voti, Assenze e
Altro a colonne; Orario e lezioni svolte come settimana intera; il widget su due colonne nelle
celle larghe. In verticale (800 dp) resta una pagina sola, piu' larga; sul telefono niente cambia —
verificato sullo stesso emulatore con `wm size 1080x2340`.

**Guardato sull'emulatore tablet** (2560x1600, 320 dpi): chiaro e scuro, testo a 1.3, finestra
divisa (1280x1600), rotazione, Esc da tastiera, deep link di un compito nel pannello. Il Tab S9 non
era collegato.

## Fase 13 — i duplicati deprecati, e chi dovrà migrare (engine 2.12.0)

L'engine aveva più nomi per la stessa cosa. Con la 2.12.0 i vecchi restano — compilano, funzionano, la
rimozione è prevista per la 3.0 — ma sono deprecati, e dove la sostituzione è fedele *delegano* al
nuovo: un'app che aggiorna prende il look giusto senza toccare una riga. Nessuna app deve fare
niente adesso; si migra quando c'è un motivo per toccare quella schermata. L'elenco di chi chiama
cosa, per non doverlo ricercare:

| deprecato | usa | lo chiamano oggi |
|---|---|---|
| `FluidTabBar` | `FluidFloatingTabBar` | Fluid-transit, Pampa widgets |
| `FluidQuickAction` | `FluidChip(selected = false)` | classeviva, Pampa notes |
| `FluidHeroCard` | `FluidHero`, o `FluidCard(highlighted = true)` | classeviva, PampAI, KeyVoice |

`FluidTabBar` è l'unico che si **vede** cambiare: la barra diventa una capsula grande quanto le
schede, al centro e alta 60 dp (non da lato a lato, 64 dp), e non si ripiega senza una
`rememberFluidFloatingTabBarScrollConnection()` attaccata alla pagina. Le schede perdono il ruolo
`Tab` e il tag di test `top_level_<rotta>`: un test che li cercava cerca l'etichetta. `FluidQuickAction`
diventa la pillola di `FluidChip`, alta almeno 48 dp (erano 32). Il dettaglio di tutti i deprecati,
con la sostituzione, è in `docs/03-design-system.md`.

---

## Migrare alla 3.0 (engine 3.0.0, 2 novembre 2026)

La 3.0 non è un aggiornamento da prendere a occhi chiusi: cambia la licenza, le pagine e il gesto dei
pulsanti. Le app Pampa la prendono una alla volta; per ognuna l'ordine è questo, e le voci
**Cambia a vista** del `CHANGELOG.md` (`## 3.0.0`) sono l'elenco di cosa guardare sul telefono.

1. **La licenza, prima del resto.** (La GPL-3.0 pronta è in `templates/LICENSE-GPL-3.0.txt`: si copia com'è come `LICENSE` alla radice.) L'engine contiene codice di LibrePods, **GPL-3.0** (pulsanti e pagine:
   `LICENSES/LibrePods.md`). Un'app che lo aggiorna è un'opera derivata: va distribuita sotto GPL-3.0, con i
   sorgenti a chi riceve l'APK. È una scelta di Alessio (31 ottobre 2026), e vale per tutte le app Pampa che
   usano l'engine. La pagina «informazioni» lo dice già con `fluidLicensesSection()` (la voce di LibrePods e
   la nota stanno in `FluidEngineLicenses`); un'app che passa una `footnote` sua deve aggiungere la frase
   nella sua lingua. Un'app che non può essere GPL-3.0 resta sulla 2.13. Deciso da Alessio il 2 novembre 2026:
   **universal_converter passa alla 3.0 come due programmi**: l'app Kotlin diventa GPL-3.0, il motore di
   conversione (TypeScript in una WebView, GPL-2.0 senza «o successive») resta un programma a parte nello stesso APK,
   con i suoi sorgenti, e README e pagina licenze lo spiegano; **FluidWeather
   passa a una mappa libera** (MapLibre/OSM al posto di Google Maps, che è proprietaria) e poi alla 3.0 come le altre.
2. **Le pagine: `FluidNavHost` al posto di `NavHost`.** `NavHost(` diventa `FluidNavHost(`, con gli stessi
   `navController`, `startDestination` e grafo; l'import di `composable` passa a
   `dev.antigravity.fluidengine.ui.navigation.composable`; via le quattro transizioni (`enterTransition`,
   `exitTransition`, `popEnterTransition`, `popExitTransition`) e i loro helper. **I `FluidRouteMotionHost`
   attorno alle destinazioni vanno tolti**: dentro una pagina Fluid non c'è un `AnimatedVisibilityScope`, e
   la forma deprecata che compila ancora (`RouteMotion.kt`) non fa niente. Dove l'app teneva la crescita dal tocco, `transition =
   FluidPageTransition.Expand`. `navigation-compose` 2.9.8 (Fluidify ha la 2.8.5 e passa a 2.9.8); in debug
   un `composable` di `androidx.navigation.compose` rimasto nel grafo ferma l'app con un errore che dice
   quali rotte. La ricetta completa è in `docs/03-design-system.md` («Le pagine e `FluidNavHost`»).
3. **Il pulsante tiene il dito** (scelta di Alessio dopo la beta 2). Un dito che scende su un pulsante è del
   pulsante fino al sollevamento: la lista, il pager e il back a scorrimento sotto non partono, e per
   scorrere si parte fuori dai pulsanti. Un dito che ha trascinato clicca se si solleva sul pulsante più
   16 dp. Chip e pallini di colore cedono il dito alla fila che scorre. **Da guardare in ogni app**: una
   lista fatta di pulsanti (un pulsante per riga, un pager di tasti a tutta larghezza) si scorre solo dai
   margini; lì il pulsante passa `grip = FluidPressGrip.YieldsToScroll`. `LocalFluidPressImmediate` non fa
   più niente, e un'app che lo dava alla sua chrome può toglierlo. Il back a dito di una
   pagina, dalla 3.0.3, parte di serie **dal bordo** (`FluidBackSwipe.EdgeOnly`, come il gesto di sistema; nella
   3.0.0-3.0.2 era `Anywhere`): le pagine piene di gesti propri (mappe, griglie in selezione, pager) non devono
   più chiedere niente, e chi aveva messo `EdgeOnly` a mano lo toglie; chi vuole il gesto da qualunque punto
   passa `backSwipe = FluidBackSwipe.Anywhere`. Quelle con un `BackHandler` (un editor che chiede conferma)
   vanno guardate col dito. Un tocco fa tre colpi (`PressDown`,
   `PressRelease`, `PressClick`): è voluto, ed è l'unica eccezione a «una vibrazione per momento».
4. **I menu non chiedono niente**, ma si sentono: si scelgono col dito che li ha aperti, e un `FluidAlert`
   sta nell'host dei modali se l'app ne ha uno (`inHost = false` per un avviso che deve stare sopra una
   finestra di piattaforma). `FluidMorphMenuButton` vuole il suo `FluidMorphMenuHost` composto. Le firme
   di `FluidContextAction` e `FluidAlert` hanno un parametro in più con default: il sorgente compila, un
   modulo già compilato va ricompilato.
5. **Il piano per ogni app** (stato del repo, componenti propri che l'engine ora offre, transizioni, aptica e
   molle grezze, deprecati, rischi) è nella ricognizione del 2 novembre, `artifacts/design/migrazione-3.0.md`
   (locale, non nel repo): l'ordine lì proposto parte dalle app piccole e pulite.
6. **I pezzi nuovi della 3.0 da usare nelle app** (dopo la ricognizione): Pampa notes toglie
   `FluidBackSwipe.Off` da `EditorScreen.kt:71` e `ImportScreen.kt:123` (il back a dito ora passa dal suo
   `BackHandler`: guardare in mano che la conferma esca anche dal dito); PampAI e ClasseViva cancellano la
   copia di `ModelPicker` per `FluidModelPickerPortal`, che ora cede la lista; i pulsanti ripetuti per riga
   (`StopSheet.kt:366` di Fluid-transit, `WidgetCard`, i tasti ±dB di Pampa sounds) passano
   `grip = YieldsToScroll` (e `haptic = null` dove l'azione ha già il suo colpo); Fluidify prende
   `FluidNavHost(pageColor = Color.Transparent)` e `FluidGlassIconButton(size = 62.dp / 76.dp)`; FluidWeather e
   Fluid-transit passano i loro 54 dp con `size = 54.dp`.
7. **Gli adattatori dell'assistente si cancellano** (engine-ai 3.0.0). **Ospiti del ponte: togliere
   `android:permission="...AI_TOOLS"` dal `<provider>`**, e dal manifest dell'app l'eventuale
   `<uses-permission>` (PampAI lo tiene finche' c'e' un ospite 2.x). Fluid-transit: `TransitAiPreferences` ->
   `AiSettingsStore(context, AiSettingsDefaults(actionsEnabled = true, openRouterDataPolicy = DENY))` +
   `enableIfNeverChosen()`; `ToolLimits.timed` -> `toolTimeoutMillis`/`awaitsConfirmation` sui gruppi +
   `AiConfirmationGate(config)` + `gate = gate` all'orchestratore; il lucchetto delle conferme e il watcher ->
   `gate.bindState(stateFlow)`; `FailureKinds` -> `AssistantFailure.of`; `deepModel = null` ->
   `deepTierEnabled = false`. FluidWeather: i due delegati DataStore e `AiPreferences` ->
   `AiKeyStore(ctx, KeystoreCipher("fluidweather.ai"))`, `AiSettingsStore(ctx)` (per `migrateLegacy`:
   `AiDataStores.open(...)`; il contatore dei gratuiti e' codice morto); `APP` con `awaitsConfirmation = true`;
   `withoutDeepTier` -> `deepTierEnabled = false`; il collettore del cancello -> `bindState`. ClasseViva:
   `toolTimeoutMillis = 90_000` -> 30_000 + `awaitsConfirmation` su `APP` + `AiConfirmationGate(config)`; il
   collettore in `AssistantRuntime.init` -> `gate.bindState(stateFlow)`; i `catch` della voce ->
   `AssistantFailure.of`. Da guardare in mano: il ponte fra due app con firme diverse (ora si installano
   insieme), e due conferme nello stesso giro (una dopo l'altra, ognuna col suo minuto).
8. **Con la 3.0.1 si tolgono le toppe**: i `LocalContentColor` a mano attorno a pop-up e `FluidPageChrome`, il
   canvas passato a mano a `FluidSearchField`/`FluidGlassButton`, l'`imePadding` dentro i pop-up,
   `settle()`/`expand()` a ogni cambio di rotta, l'`UpdateController` dell'app (→ `rememberFluidUpdateController`),
   il `CompositionLocal` proprio per il menu che si trasforma (→ `LocalFluidMorphMenuState`), l'`EdgeOnly` messo
   per il segmentato. Il tocco su una scheda è `navigateToPeer(route)` (via le ricette `popUpTo(startDestination)`
   e `popUpTo(graph.id){saveState}`); la barra che esce con la pagina legge `fractionToward`. Un'app tradotta
   fornisce `LocalFluidLabels`.
9. **Guardarla in mano**, perché è lì che si decide: il vetro dei menu e degli avvisi, il bordo sul tema
   chiaro, la luce del dito sui tasti, il back sotto il dito. La galleria Fluid Glass («Da provare») è la
   lista di cosa giudicare, e il registro aptico (`FluidHapticTrace`) dice se un tocco ha parlato una volta
   sola.

---

## Agganciarsi al ramo 4.0 per commit (F8.40, dal 30 novembre 2026)

Finché la 4.0.0 non ha il suo tag, il ramo `t3/liquid-glass-engine` dice **`4.0.0-dev`** (`ENGINE_VERSION` ed
`EngineBuild.VERSION`). Un'app che lo prova prima dell'uscita (Pampa Mail, Pampa Archive) ci si aggancia per commit:

1. `git -C engine fetch`, poi `git -C engine checkout <commit>`: un commit preciso, mai la punta del ramo.
2. In `engine.properties` `engine.version=4.0.0-dev` e una riga in più, `engine.commit=<commit>` (7 cifre bastano).
3. `engine-doctor.ps1 -AppRoot .` è verde: confronta il numero con quello dell'engine e, al posto del tag, controlla
   che l'engine sia proprio su quel commit («agganciato per commit a …»).
4. Si committano insieme `engine` ed `engine.properties`, come per un tag. Un commit nuovo si prende solo quando serve
   (l'inizio di una fase, una correzione chiesta), e si leggono le voci del `CHANGELOG.md` sotto «4.0.0 - in
   lavorazione» che non c'erano: le **BREAKING** chiedono una modifica nell'app.

Quando esce la 4.0.0, `engine-update.ps1 -AppRoot . -Version 4.0.0` aggancia l'app al tag e riscrive
`engine.properties` senza `engine.commit`. Un manifest remoto che chiede la 3.x non manda ad aggiornare chi è sul
ramo (`4.0.0-dev` viene dopo ogni 3.x); uno che chiede la 4.0.0 sì, ed è giusto: un'anteprima viene prima della
versione che prepara.

**Un'app che non ha schermate sue o non vuole tutto (una tastiera, un servizio) — F8.69.** Cosa si chiede all'installazione e
cosa si toglie, con le tre richieste della Fluid Keyboard (K-07.9, K-07.10, K-07.11):

- `engine-install.ps1 -AppRoot . -Modules engine-foundation,engine-ui,engine-storage,engine-feedback`: l'elenco con le virgole
  vale anche con `-File` (prima solo con `-Command`). `engine-feedback` **non porta più** `engine-diagnostics` (può mandare dati
  in rete) né `engine-ink` (libreria nativa): si chiedono per nome se servono, e se non ci sono la segnalazione funziona lo
  stesso (scheda `moduli/feedback.md`). Un'app che li ha già nel suo `settings.gradle` li ha ancora.
- Nel manifest dell'app: due righe tolgono le `<queries>` di condivisione e di apertura file e il provider delle uscite di
  `engine-ui`, che una tastiera non usa (scheda `componenti/condivisione.md`, «Un'app che non condivide»). Le app di oggi non
  scrivono niente e restano com'erano.
- Il motore dell'aptica è uno solo: `FluidTheme(settings, haptics = haptics)` prende il `fluidHapticsFor` dei tasti
  (scheda `componenti/aptica.md`).

---

## Pampa Store sul ramo 4.0: l'Hub dell'ecosistema (R35 → R36, dicembre 2026)

Pampa Store è l'app che fa da **Hub** per le altre: l'Account Pampa, le Persone, la Chat, il campanello FCM e il QR
passano da lui. Il suo ramo d'adozione è `t3/pampa-store-engine-r35-hub`: si aggancia al ramo 4.0 per commit come
Pampa Mail e Pampa Archive (sopra: `engine.version=4.0.0-dev` più `engine.commit`), e porta **21 moduli dell'engine più
un modulo di prova**.

- **Account**: lo Store è il motore dell'Account Pampa con `engine-account-host` (scheda `moduli/account-host.md`); le
  altre app usano `engine-account`, che chiede a lui (scheda `moduli/account.md`).
- **Account chiuso o aperto (R39.4)**: lo Store passa `accountOpen = { … }` ad `AccountProtocolHandler` e manda l'avviso
  `state` quando cambia. Nelle altre app la riga sparisce da sola; titolo, riquadro e tasto dell'account vanno sotto
  `if (showAccount)`, con `val showAccount by PampaAccount.accountVisible(context).collectAsState()` (scheda
  `moduli/account.md`, «L'account chiuso o aperto»).
- **Persone e Chat**: `engine-people` (scheda `moduli/persone.md`), con l'interfaccia di `engine-account-ui`.
- **Il campanello FCM**: `engine-push-fcm` (scheda `moduli/push-fcm.md`); da R36 lo Store può anche avvisare un'app
  quando il relay scrive in una sua raccolta `sync.data` (FW-11, scheda `moduli/account.md`).
- **Il QR**: `engine-qr` (scheda `moduli/qr.md`).

La build di prova (QA) si fa con la proprietà Gradle **dell'app** `-Ppampa.qaReleaseAsDebugId=true`: non è una
proprietà dell'engine, e le regole sotto sulla firma e sull'installare la release restano quelle di ogni app. Le voci
del `CHANGELOG.md` sotto «4.0.0 - in lavorazione» marcate R36 dicono cosa è cambiato per l'Hub fra R35 e R36.

---

## Regole che valgono per ogni fase

- **La firma di release è `C:\VibeCoded Projects\pampa.jks`, alias `pampa`**, per tutte le app —
  verificato confrontando l'impronta SHA-256 con quella degli APK installati. Ogni app la legge da
  un file ignorato da git (`local.properties`, o `keystore.properties` in universal_converter).
- **Installare sempre la build di release**, mai la debug: le app hanno
  `applicationIdSuffix = ".debug"`, quindi una debug si installa *accanto* a quella vera e non
  sostituisce niente. È il modo più facile di credere di aver consegnato qualcosa che nessuno vede.
  **ClasseViva Expressive fa eccezione**: la sua debug ha lo stesso id e un'altra firma, quindi non
  si installa affatto sopra la vera (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`) — e disinstallare la vera
  per farci stare la debug fa perdere il login.
- **Una fase è finita quando la si è guardata sul telefono**, non quando compila.
- **Un tasto nuovo in una barra: prima il morph.** Si mette dove nasce dal tasto accanto, non dove arriva dal niente; nella
  barra dichiarata, con lo stesso `id` in tutte le pagine e un host solo per le schede. La regola intera, col perché:
  [`docs/riferimento/regole.md`](docs/riferimento/regole.md), «Un tasto nasce da quello accanto, mai dal niente».
- Le cinque regole del design system sono in `skill/fluid-engine/references/regole.md`.
