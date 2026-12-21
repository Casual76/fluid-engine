# Fluid Glass 4.0 · Piano di costruzione

Come costruire in parallelo l'app descritta in [design.md](design.md), con file che non si toccano fra loro.

- **Stato:** la struttura a dieci passi è decisa. Si parte quando Alessio ha scelto la direzione artistica e chi coordina ha deciso
  sulle due richieste all'engine (E1 ed E2, design 8.2).
- **Base:** `r40/base`, oggi `0738b4a2b`.
- **Regola di fondo:** chi costruisce l'app **non modifica l'engine**. E1 ed E2, se approvate, sono due pacchetti dell'engine, fatti
  prima e altrove. Chi trova un difetto lo scrive nel rapporto e va avanti col ripiego.

## 1. La squadra

| chi | provider sul PC | provider sulla VM | modello | pacchetti |
|---|---|---|---|---|
| **Opus 5.6** | `claudeAgent_claude_secondary` | `claude-2` | `claude-opus-5-6` | OP1 base e vetro-guida, OP2 passi 1, 4 e 5, OP3 Regia, OP4 passi 8, 9 e 10 |
| **Sonnet 5.6** | `claudeAgent_claude_secondary` | `claude-2` | `claude-sonnet-5-6` | SO1 passi 2 e 3, SO2 passi 6 e 7, SO3 la fine, SO4 prove |
| **GPT-6.3 Astra** | `codex` | `codex` | `gpt-6.3-astra` | critico; pezzi piccoli |
| **Gemini 4 Neon** | `antigravity` | `antigravity` | `gemini-4-neon` | critico; pezzi piccoli |

**Chi fa che cosa** (scelta di Alessio del 21/12/2026). Opus e Sonnet fanno il 99% del lavoro. Astra e Neon sono lavoratori
secondari: ricevono solo pezzi piccoli e circoscritti, con un file solo, un esito controllabile e nessuna scelta di design.
Esempi: controllare che le chiavi di `values/` e `values-it/` siano le stesse, preparare le icone, rifare una serie di foto.
Quello che consegnano lo rilegge e lo unisce chi possiede il pacchetto.

**Account Claude.** Opus e Sonnet usano **sempre il secondario**, finché Alessio non dice altro. Il primario
(`claudeAgent`) non si usa, neanche come ripiego. I due account secondari, quello del PC e quello della VM, sono tutti e due
disponibili.

## 2. L'ordine

```
E1, E2 (engine) ── OP1 base e vetro-guida ──┬── OP2 passi 1, 4, 5 ───┐
                                            ├── SO1 passi 2, 3 ──────┤
                                            ├── SO2 passi 6, 7 ──────┼── integrazione ── i dieci passaggi ── dispositivi
                                            ├── OP4 passi 8, 9, 10 ──┤                                           │
                                            ├── SO3 la fine ─────────┤                       tre critici ciechi ─┘
                                            └── SO4 prove ───────────┘                               │
                                                                                   correzioni ── OP3 Regia ── riprese ── uscita
```

1. **OP1 da solo.** Finché il modulo non compila e i contratti non sono fermi, nessun altro parte.
2. **Sei pacchetti in parallelo**, ognuno nel suo worktree e nel suo ramo, partendo dal commit di OP1.
3. **Integrazione**, nell'ordine dei passi: SO1, OP2, SO2, OP4, SO3, SO4. Non ci devono essere conflitti: se ce n'è uno, qualcuno è
   uscito dai suoi file. Poi **OP2 guarda i passaggi tutti insieme**, avanti e indietro, e li accorda: è l'unico momento in cui un
   pacchetto può chiedere modifiche ai passi degli altri.
4. **Giro sui dispositivi:** Galaxy S25 e Galaxy Tab S9.
5. **Revisione cieca** di Opus, Astra e Neon (sezione 8), correzioni, secondo giro.
6. **OP3 Regia e uscita** quando la R40 è completa. La Regia si può scrivere prima, le riprese no.

**Prima di tutto questo** c'è un giro cieco sulle tre direzioni artistiche, che serve ad Alessio per scegliere. Lo lancia chi
coordina.

**Se i posti sono pochi:** OP2 e OP4 prima. Hanno l'apertura, le gocce e il luogo: i momenti più forti e i più incerti.

| ramo | pacchetto |
|---|---|
| `fg4/base` | integrazione: ci scrive solo chi coordina |
| `fg4/op1-base`, `fg4/op2-gocce`, `fg4/op3-regia`, `fg4/op4-mondo` | Opus |
| `fg4/so1-luce`, `fg4/so2-ritmo`, `fg4/so3-fine`, `fg4/so4-prove` | Sonnet |

I pezzi piccoli di Astra e Neon entrano nel ramo del pacchetto a cui servono, non in un ramo loro.

## 3. Chi possiede che cosa

Radice del modulo: `fluid-glass/`. Pacchetto: `dev.antigravity.fluidglass`. Sotto, `K/` sta per
`fluid-glass/src/main/kotlin/dev/antigravity/fluidglass/`.

**Chi possiede quali passi.** Chi possiede un passo possiede anche il **passaggio che ci arriva**.

| passo | pacchetto | passaggio che ci arriva |
|---|---|---|
| 1 Toccalo | OP2 (Opus) | dalla fine, con «Ricomincia» |
| 2 Fai passare un giorno | SO1 (Sonnet) | la goccia diventa il cursore |
| 3 Portalo nel buio | SO1 (Sonnet) | il cursore diventa la targa |
| 4 Staccane una | OP2 (Opus) | la targa si divide in cinque |
| 5 Disegna col vetro | OP2 (Opus) | le gocce tornano una |
| 6 Batti il tempo | SO2 (Sonnet) | il tratto diventa quattro tamburi |
| 7 Lanciala | SO2 (Sonnet) | i tamburi tornano una goccia |
| 8 Scegli dove andare | OP4 (Opus) | una goccia ne fa tre, e dentro si accendono i luoghi |
| 9 Resta fino a sera | OP4 (Opus) | la goccia diventa il luogo |
| 10 Portalo con te | OP4 (Opus) | il cursore si ritira |
| la fine | SO3 (Sonnet) | le otto gocce diventano i pannelli |

| file | pacchetto |
|---|---|
| `settings.gradle` (una riga), `sample/build.gradle`, `fluid-glass/build.gradle`, `proguard-rules.pro`, `lint.xml` | OP1 |
| `fluid-glass/src/main/AndroidManifest.xml`, `res/xml/`, `res/values/strings.xml`, `res/values-it/strings.xml` | OP1 |
| `K/MainActivity.kt`, `K/JourneyApp.kt`, `K/contract/*`, `K/prefs/*` | OP1 |
| `K/guide/*` (il vetro-guida, avanti, indietro, il segno, la ripresa) | OP1 |
| `K/world/*` (il mondo della direzione scelta: il disegno, le sue immagini, la preparazione) | OP1 |
| `K/steps/s01/*`, `K/steps/s04/*`, `K/steps/s05/*` | OP2 |
| `K/steps/s02/*`, `K/steps/s03/*` | SO1 |
| `K/steps/s06/*`, `K/steps/s07/*` | SO2 |
| `K/steps/s08/*`, `K/steps/s09/*`, `K/steps/s10/*`, `K/places/*` | OP4 |
| `K/engine/*`, `K/aspetto/*`, `res/values*/strings_fine.xml`, `res/mipmap*`, `res/drawable*`, `store/` | SO3 |
| `fluid-glass/src/regia/*`, `fluid-glass/src/senzaRegia/*`, `fluid-glass/tools/*` | OP3 (OP1 crea i segnaposto) |
| `fluid-glass/src/testDebug/*` tranne `…/snippets/` | SO4 |
| `fluid-glass/src/testDebug/…/snippets/` | SO3 |

**Regole.**
- Ogni pacchetto tocca **solo** i suoi file. Le undici frasi del percorso stanno tutte in `strings.xml`, scritte da OP1 il primo giorno.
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
| `film` | `initWith release`, firma di debug, suffisso `.film`, `matchingFallbacks = ['release']`. Mai pubblicata |
| `sourceSets` | `src/regia/kotlin` in `debug` e `film`; `src/senzaRegia/kotlin` in `release` |

La firma v1 va accesa a mano: con `minSdk` 26 Gradle la toglie, e il publisher la cerca. Nessuna password nei file del repo.

**Il manifest** è corto: una sola Activity, `Theme.Fluid`, `enableOnBackInvokedCallback="true"`, gli stessi `configChanges` della
galleria, `localeConfig` con italiano e inglese. Permessi: solo quelli che servono a `engine-update`. Niente fotocamera,
microfono, notifiche, widget.

### 4.3 I contratti

Sono le uniche cose che i pacchetti condividono. OP1 li consegna con undici passi segnaposto: il percorso si fa già tutto, con forme
semplici su un mondo finto, dal primo giorno.

```kotlin
package dev.antigravity.fluidglass.contract

enum class Chapter { Light, Matter, Rhythm, World, Engine }

/** I passi. [key] serve a prove, Regia e ripresa: non cambia mai. */
enum class Step(val key: String, val chapter: Chapter) {
  Touch("touch", Chapter.Light), Day("day", Chapter.Light), Dark("dark", Chapter.Light),
  Split("split", Chapter.Matter), Draw("draw", Chapter.Matter),
  Beat("beat", Chapter.Rhythm), Throw("throw", Chapter.Rhythm),
  Choose("choose", Chapter.World), Stay("stay", Chapter.World), Carry("carry", Chapter.World),
  Engine("engine", Chapter.Engine),
}

/** Com'e' fatto il vetro-guida quando un passo e' fermo. Le misure sono pixel della finestra. */
@Immutable
data class GuidePose(val pieces: List<FluidForm.Slab>, val glass: FluidGlass, val blendRadius: Dp = 22.dp)

/** L'unico vetro del percorso. Vive sopra le scene: una scena lo guida, non lo disegna. */
@Stable
interface GuideGlass {
  val pieces: List<FluidForm.Slab>          // adesso, per lo sfondo che lo segue
  fun hold(piece: Int, center: Offset)      // sotto il dito: subito
  suspend fun settle(pose: GuidePose, velocity: Offset = Offset.Zero)   // al rilascio: con la molla
}

/** Quello che il mondo deve sapere a ogni fotogramma. Si legge solo in fase di disegno. */
@Stable
interface WorldInput {
  val hour: Float                           // 0..24
  val ripples: List<Ripple>                 // al massimo cinque
  val place: PlaceFrame?                    // il luogo dentro una goccia, o a tutto schermo
}

/** Lo sfondo della direzione scelta. [progress] va da 0 ([from]) a 1 ([to]). */
interface World {
  suspend fun prepare(step: Step, size: IntSize)
  fun DrawScope.draw(from: Step, to: Step, progress: Float, input: WorldInput)
}

/** Un passo. Esiste solo mentre si vede e durante il passaggio. */
interface StepScene {
  val step: Step
  fun pose(size: IntSize, density: Density): GuidePose
  @Composable fun Content(scope: StepScope)  // gesti, scritte sul vetro, azioni di TalkBack
}

@Stable
interface StepScope {
  val guide: GuideGlass
  val input: MutableWorldInput
  fun done()                                 // il gesto e' riuscito: il segno avanti si accende
  fun next()                                 // solo per i passi 1 e 8, che vanno avanti da soli
}
```

**Le regole del contratto.**
- Una scena **non crea** superfici di vetro sue. Se ne serve un'altra, la chiede a OP1.
- `pose` è una funzione pura: stessa misura, stessa posa. È quella che le prove confrontano.
- Quando un passaggio comincia, OP1 chiama `settle(pose)` del passo che arriva. Una scena può accompagnarlo, non sostituirlo.
- `done()` si può chiamare più volte e non torna indietro.

### 4.4 Il guscio

1. `enableEdgeToEdge()`, poi spegnere `window.isNavigationBarContrastEnforced` da Android 10, e di nuovo a ogni cambio di
   configurazione; `fluidFirstFrame()`;
2. `FluidTheme(settings = prefs.engine)`;
3. il mondo, registrato una volta sola con `glassBackdropSource`;
4. la scena di adesso e, durante il passaggio, quella che arriva;
5. il vetro-guida, avanti, indietro, il segno;
6. `FluidGlassModalHost` per il solo foglio Aspetto.

Non servono barra delle schede, `FluidNavHost` né barra in alto: Indietro è un `BackHandler` che torna al passo prima, e al primo passo
lascia l'app.

**La preparazione.** Appena un passo è fermo, OP1 chiama `World.prepare` per il successivo e compone la sua scena senza mostrarla.
**La ripresa.** Si salva il passo a ogni arrivo; chi ha finito riparte dal primo.

**Fatto quando:** il percorso segnaposto si fa tutto, avanti e indietro, su telefono e tablet; un passaggio interrotto a metà non fa
salti; mai più di due scene composte; da fermo fa zero fotogrammi in ogni passo; `lintDebug` è pulito; il mondo vero è pronto almeno
per i passi 1, 4 e 9.

## 5. I pacchetti in parallelo

### OP2 · Il tocco e le gocce (passi 1, 4, 5)

- **Prima il 4**, perché tutto il percorso si regge su come si divide e si unisce il vetro.
- Il passo 1 è il primo fotogramma di tutta l'app: dev'essere completo subito, senza attese né dissolvenze.
- Nel passo 5 i pezzi si distribuiscono sul tratto a distanza uguale; quando finiscono, la coda segue la punta.
- Alla fine accorda i dieci passaggi: stessa durata percepita, stesso peso, nessun cambio di materiale a metà.

**Fatto quando:** si tira, si stacca e si riattacca senza salti; un tratto qualsiasi diventa vetro; l'apertura parte entro un fotogramma
dal tocco; sotto Android 13 tutto funziona senza ponti.

### SO1 · Il giorno e il buio (passi 2, 3)

- Il cursore è uno solo ed è di SO1: lo usa anche il passo 9.
- L'ora cambia il mondo solo in fase di disegno: niente ricomposizioni mentre si trascina.
- Nel passo 3 la scritta cambia **insieme** all'inchiostro, non prima: si ascolta il lato deciso dall'engine.

**Fatto quando:** da 00 a 24 senza un fotogramma lungo; la targa gira una volta sola per attraversamento, a tre velocità diverse, e resta
sopra 4,5:1 anche a cavallo del confine.

### SO2 · Il battito e il lancio (passi 6, 7)

- La fisica del lancio è una classe senza Compose, provabile da sola: posizione, velocità, urti.
- Le onde sono dati (`Ripple`): le disegna il mondo.
- Ogni tamburo ha il suo colpo di tatto; quattro colpi a tempo devono sembrare un ritmo, non una raffica.

**Fatto quando:** dieci colpi in due secondi non perdono fotogrammi né vibrazioni; la goccia non esce mai dallo schermo, neanche girando
il tablet a metà volo.

### OP4 · I luoghi (passi 8, 9, 10)

- **Prima il passaggio dal 8 al 9**, il più importante dell'app: la goccia cresce e il luogo dentro cresce con lei, senza cambiare
  immagine a metà.
- I luoghi si disegnano nella registrazione dello sfondo, sotto il vetro: mai un vetro che contiene un altro vetro.
- Nel passo 10 la misura della goccia segue il dito; lasciata a metà torna su con la sua velocità.

**Fatto quando:** entrare e uscire funziona anche interrotto; l'ora scorre fluida; con otto luoghi in vista la memoria resta sotto 150 MB
di immagini.

### SO3 · La fine, Aspetto, icona, testi

- La schermata dell'engine (design 4): dieci passi, Codice, Fotogrammi, Componenti, GitHub, Ricomincia.
- Codice: ogni frammento è una funzione vera nelle prove; una prova confronta il testo mostrato con quello compilato.
- Fotogrammi: misura con `Window.addOnFrameMetricsAvailableListener`, al massimo due aggiornamenti al secondo, e lo zero scritto una
  volta sola: non deve essere lui a tenere sveglio lo schermo.
- Componenti: sei esempi vivi, uno alla volta.
- Aspetto dietro un tasto solo; licenze e aggiornamento. Due o tre varianti dell'icona per Alessio.

**Fatto quando:** da qui si torna a ogni passo e ritorno; da fermo il contatore dice zero; le licenze ci sono; i testi inglesi di tutto
il percorso sono riletti.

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
- contrasto della frase e delle scritte sul vetro in ogni passo;
- nessun testo tagliato al 200%; ogni passo ha un nome, uno stato e un'azione per TalkBack;
- movimento ridotto: il percorso si fa tutto;
- le chiavi di `values/` e `values-it/` sono le stesse; `Step.key` non cambia.

Vetro nuovo in Robolectric: SDK 35, `@GraphicsMode(NATIVE)` e
`FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)`. I ripieghi con `@Config(sdk = [32])` e simili.

**Una prova vale se sa diventare rossa:** per ogni famiglia SO4 rompe la cosa apposta una volta e lo scrive nel rapporto.

## 6. OP3 · La Regia

Solo per `debug` e `film`. Il guscio la chiama da un punto solo:

```kotlin
package dev.antigravity.fluidglass.contract

interface Regia {
  fun start(intent: Intent?): RegiaStart?              // null: avvio normale
  @Composable fun Overlay()                            // cerchio del dito
}
@Immutable data class RegiaStart(val step: Step, val hour: Float?, val place: String?, val phrases: Boolean, val script: String?)
```

`src/regia/` e `src/senzaRegia/` definiscono tutte e due `val regia: Regia`; la seconda non fa niente.

| extra di lancio | valori |
|---|---|
| `film.step` | le chiavi di `Step`: `touch`, `day`, … |
| `film.place` | `aurea`, `kessar`, … |
| `film.phrases` | `0` nasconde le frasi |
| `film.hour` | da 0 a 24 |
| `film.touch` | `1` mostra il cerchio |
| `film.play` | da `v1` a `v7`, oppure `all`: rifà i gesti da sola dopo 1 secondo |

**I gesti automatici** partono da dentro l'app: a ogni fotogramma dello schermo un punto di una curva diventa un tocco
consegnato alla finestra. Guidare il telefono dal PC non va bene: fra un comando e l'altro passano da 0,3 a 9 secondi.

**Fatto quando:** V1–V7 partono con un comando, e `all` fa il percorso intero senza fermarsi; due riprese di fila hanno gli stessi
gesti; nell'APK `release` non c'è nessuna stringa `film.` né classe della Regia (controllo automatico sul dex).

## 7. Integrazione e dispositivi

Chi coordina unisce i rami, senza riscrivere. Dopo ogni unione: compilazione e prove di `:fluid-glass`.

**Build e coda.** Ogni build passa da `gradle-slots` (`gradle_prepare`, poi il comando restituito), con `--no-watch-fs`. Ogni
costruttore lancia solo le prove del suo pacchetto; la suite intera e quella di `:sample` si lanciano una volta sola, dopo
l'integrazione.

**Giro sui dispositivi**, con la build `film`:

| | S25 | Tab S9 |
|---|---|---|
| i dieci passi e la fine, uno per uno | ✓ | ✓ in piedi e sdraiato |
| i dieci passaggi, avanti e indietro, anche interrotti | ✓ | ✓ |
| luminosità bassa e alta, e il sole vero sullo schermo | ✓ | ✓ |
| Perfetto sui passaggi 1→2, 3→4, 8→9 e sul trascinamento dell'ora | ✓ | ✓ |
| contatore a zero da fermo, in ogni passo | ✓ | ✓ |
| memoria dopo tre giri interi | ✓ | ✓ |
| rotazione e finestra divisa a metà gesto | — | ✓ |
| il percorso con una mano sola | ✓ | — |

**Numeri scelti guardando, non calcolando:** raggio del ponte (passi 4 e 5), durata dei passaggi, velocità del cerchio che si apre
(passo 1), quanto si deve trascinare per rientrare (passo 10). Si provano due o tre valori e sceglie Alessio.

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
| 1. Direzioni, prima di costruire | la pagina con le tre direzioni, immagini e video | quale regge davvero, e che cosa la indebolisce |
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
| E1 o E2 non si fanno, o arrivano tardi | OP1 non riesce ad avere il vetro limpido, o le gocce ferme si separano | i ripieghi del design 8.2; si perde un po' di trasparenza, non il percorso |
| `morphTo` fra gruppi con pezzi in numero diverso non convince | nei passaggi il vetro scatta o si accartoccia | sempre otto pezzi: quelli che non servono stanno dentro agli altri |
| Il mondo scelto costa troppo durante i passaggi | fotogrammi sopra 8,3 ms su Perfetto | metà risoluzione finché si muove, piena da fermo; poi campi calcolati prima |
| Un passo non si capisce | alla prova dei tre secondi si sbaglia gesto | si cambia la posa iniziale, non si aggiunge testo |
| Dieci passi stancano | chi prova salta gli ultimi | si tolgono il 3 e il 6; i contratti non cambiano |
| La R40 cambia un pezzo usato qui | la compilazione cade allineando | si aggiorna chi possiede il file; nessuna copia dell'engine nell'app |
| Limite dell'account secondario | Opus e Sonnet fermi | si usa l'altro secondario (PC o VM), poi si aspetta o si chiede ad Alessio; mai il primario da soli. Astra e Neon non prendono i pacchetti grandi al loro posto |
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

- Nessuna build è stata lanciata: la rinomina di `:sample`, il modulo nuovo e i contratti sono scritti a tavolino.
- Il vetro-guida unico (un `FluidPhysicsState` che attraversa undici scene) è provato nella pagina, non con l'engine.
- Che l'id impostato per variante passi anche all'APK delle prove su dispositivo va controllato in OP1.
- Che gli account rispondano viene da chi coordina, non da un controllo fatto qui.
