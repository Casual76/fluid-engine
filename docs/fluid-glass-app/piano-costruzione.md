# Fluid Glass 4.0 · Piano di costruzione

Come costruire in parallelo l'app descritta in [design.md](design.md), con file che non si toccano fra loro.

- **Stato:** proposta. Si parte solo dopo l'ok di Alessio sul design.
- **Base:** `r40/base`, oggi `0738b4a2b`.
- **Regola di fondo:** in questo lavoro **non si modifica l'engine**. Chi trova un difetto dell'engine lo scrive nel
  rapporto e va avanti col ripiego.

## 1. La squadra

| chi | provider sul PC | provider sulla VM | modello | pacchetti |
|---|---|---|---|---|
| **Opus 5.6** | `claudeAgent_claude_secondary` | `claude-2` | `claude-opus-5-6` | OP1 base, OP2 Materia, OP3 Regia, OP4 Mondo |
| **Sonnet 5.6** | `claudeAgent_claude_secondary` | `claude-2` | `claude-sonnet-5-6` | SO1 Luce, SO2 Ritmo, SO3 Aspetto, SO4 prove |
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
OP1 base ──┬── OP2 Materia ──┐
           ├── SO1 Luce ─────┤
           ├── SO2 Ritmo ────┤
           ├── SO3 Aspetto ──┼── integrazione ── dispositivi ── tre critici ciechi ── correzioni
           ├── OP4 Mondo ────┤                                                       │
           └── SO4 prove ────┘                                          R40: B1, B4b, ondata 2
                                                                                     │
                                                                     OP3 Regia ── riprese ── uscita
```

1. **OP1 da solo.** Finché il modulo non compila e i contratti non sono fermi, nessun altro parte.
2. **Sei pacchetti in parallelo**, ognuno nel suo worktree e nel suo ramo, partendo dal commit di OP1.
3. **Integrazione**, nell'ordine SO3, SO1, OP2, SO2, OP4, SO4. Non ci devono essere conflitti: se ce n'è uno, qualcuno è
   uscito dai suoi file.
4. **Giro sui dispositivi:** Galaxy S25 e Galaxy Tab S9.
5. **Revisione cieca** di Opus, Astra e Neon (sezione 8), correzioni, secondo giro.
6. **OP3 Regia e uscita** quando la R40 è completa. La Regia si può scrivere prima, le riprese no.

**Prima di tutto questo** c'è un giro cieco sulle tre direzioni artistiche, che serve ad Alessio per scegliere. Lo lancia chi
coordina.

**Se i posti sono pochi:** OP2, SO1 e OP4 prima. Sono i momenti più forti e i più incerti.

| ramo | pacchetto |
|---|---|
| `fg4/base` | integrazione: ci scrive solo chi coordina |
| `fg4/op1-base`, `fg4/op2-materia`, `fg4/op3-regia`, `fg4/op4-mondo` | Opus |
| `fg4/so1-luce`, `fg4/so2-ritmo`, `fg4/so3-aspetto`, `fg4/so4-prove` | Sonnet |

I pezzi piccoli di Astra e Neon entrano nel ramo del pacchetto a cui servono, non in un ramo loro.

## 3. Chi possiede che cosa

Radice del modulo: `fluid-glass/`. Pacchetto: `dev.antigravity.fluidglass`. Sotto, `K/` sta per
`fluid-glass/src/main/kotlin/dev/antigravity/fluidglass/`.

| file | pacchetto |
|---|---|
| `settings.gradle` (una riga), `sample/build.gradle`, `fluid-glass/build.gradle`, `proguard-rules.pro`, `lint.xml` | OP1 |
| `fluid-glass/src/main/AndroidManifest.xml`, `res/xml/`, `res/values/strings.xml`, `res/values-it/strings.xml` | OP1 |
| `K/MainActivity.kt`, `K/ShowcaseApp.kt`, `K/contract/*`, `K/prefs/*` | OP1 |
| `K/art/ArtSurface.kt`, `K/art/Hours.kt`, `K/art/Meridiana.kt`, `K/art/Telaio.kt`, `K/art/Calma.kt` | OP1 |
| `K/materia/*`, `res/values*/strings_materia.xml` | OP2 |
| `fluid-glass/src/regia/*`, `fluid-glass/src/senzaRegia/*`, `fluid-glass/tools/*` | OP3 (OP1 crea i segnaposto) |
| `K/luce/*`, `res/values*/strings_luce.xml` | SO1 |
| `K/ritmo/*`, `res/values*/strings_ritmo.xml` | SO2 |
| `K/aspetto/*`, `K/dev/*`, `res/values*/strings_aspetto.xml`, `res/mipmap*`, `res/drawable*`, `store/` | SO3 |
| `K/mondo/*`, `K/art/places/*`, `res/values*/strings_mondo.xml` | OP4 |
| `fluid-glass/src/testDebug/*` tranne `…/snippets/` | SO4 |
| `fluid-glass/src/testDebug/…/snippets/` | SO3 |

**Regole.**
- Ogni pacchetto tocca **solo** i suoi file. Le stringhe sono divise in un file per pacchetto apposta.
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

Sono le uniche cose che i pacchetti condividono. OP1 li consegna con quattro schermate segnaposto, così tutto compila dal
primo giorno.

```kotlin
package dev.antigravity.fluidglass.contract

/** Le quattro schede. [key] e' la rotta della barra, delle prove e della Regia: non cambia mai. */
enum class Route(val key: String) { Luce("luce"), Materia("materia"), Ritmo("ritmo"), Mondo("mondo") }

/** Le destinazioni dell'host. */
object Destinations {
  const val Home = "home"
  const val Place = "place/{id}"
  fun place(id: String): String = "place/$id"
}

/** Cio' che l'app ricorda dell'aspetto. L'engine salva [engine]; il resto lo salva l'app. */
@Immutable
data class ShowcasePrefs(
  val engine: EngineSettings = EngineSettings(),
  val motionLight: Boolean = true,
  val developer: Boolean = false,
)

/** L'unico posto da cui si legge e si cambia l'aspetto. Vive sopra `FluidTheme`. */
@Stable
interface ShowcaseThemeState {
  val prefs: ShowcasePrefs
  fun update(transform: (ShowcasePrefs) -> ShowcasePrefs)
}
val LocalShowcaseTheme = staticCompositionLocalOf<ShowcaseThemeState> { error("Manca ShowcaseApp") }

/** Il lato del tema per i manifesti. */
enum class ArtTone { Light, Dark, Black }

/** Un manifesto. Due [BackdropArt] con la stessa [key] sono lo stesso disegno. */
interface BackdropArt {
  val key: Any
  /** Costruisce i tracciati per questa misura. Si chiama quando cambia la misura, mai a ogni fotogramma. */
  fun prepare(size: Size, density: Density, tone: ArtTone): ArtPicture
}

/** Il disegno pronto. [position] va da 0 a 1 e si legge solo in fase di disegno: scorrimento, ora, dito. */
fun interface ArtPicture { fun DrawScope.draw(position: Float) }

/** Quello che una schermata riceve dal guscio. */
@Immutable
data class ShowcaseScope(
  val wide: Boolean,                 // da 1000 dp: due pannelli
  val openPlace: (String) -> Unit,
  val openStyle: () -> Unit,
  val showCode: (String) -> Unit,    // chiave dello snippet
)
```

```kotlin
package dev.antigravity.fluidglass.art

/** Il manifesto dietro a una pagina: lo dipinge, lo registra per il vetro e lo da' alla FluidScreen che contiene. */
@Composable
fun ArtSurface(art: BackdropArt, modifier: Modifier = Modifier, position: () -> Float = { 0f }, content: @Composable () -> Unit)

/** Lo stesso manifesto dentro una card o in testa a una pagina, senza registrazione. */
@Composable
fun ArtPoster(art: BackdropArt, modifier: Modifier = Modifier, position: () -> Float = { 0f })

/** Le quattro tavolozze del giorno e la loro miscela. [hour] da 0 a 24. */
object Hours { fun at(hour: Float, tone: ArtTone): HourPalette }
```

**Le firme delle schermate**, che il guscio chiama e che ogni pacchetto riempie:

```kotlin
@Composable fun LuceScreen(scope: ShowcaseScope)
@Composable fun MateriaScreen(scope: ShowcaseScope)
@Composable fun RitmoScreen(scope: ShowcaseScope)
@Composable fun MondoScreen(scope: ShowcaseScope)
@Composable fun PlaceScreen(id: String, scope: ShowcaseScope, onBack: () -> Unit)
@Composable fun StyleSheet(visible: Boolean, onDismiss: () -> Unit)
@Composable fun CodeSheet(snippet: String?, onDismiss: () -> Unit)
fun FluidToolbarScope.showcaseActions(scope: ShowcaseScope, developer: Boolean, snippet: String)
```

`showcaseActions` è di SO3 e mette Aspetto, e Codice quando serve, **sempre con gli stessi `id`**. Ogni schermata la chiama
nella sua `toolbar`: così i due tasti restano fermi fra una scheda e l'altra.

### 4.4 Il guscio

L'ordine della radice, come nella galleria:

1. `enableEdgeToEdge()`, poi spegnere `window.isNavigationBarContrastEnforced` da Android 10, e di nuovo a ogni cambio di
   configurazione; `fluidFirstFrame()`;
2. `LocalFluidGlassMotionLight` attorno a `FluidTheme(settings = prefs.engine)`;
3. `FluidSweepHost`, gli host di fogli, menu e avvisi, `ProvideFluidChrome`;
4. `FluidAdaptiveNavigation` con dentro `FluidNavHost`: `Home` contiene `FluidTabPages`, `Place` sta sopra. Sul telefono il
   luogo copre tutto con `FluidAdaptiveNavigationFullScreen`.

Preferenze: `EngineSettingsStore` per `EngineSettings`, con `lastKnown()` per partire già col tema giusto; due valori nostri
in un piccolo file dell'app.

**Fatto quando:** l'app si apre sulle quattro schede vuote coi tre manifesti veri, su telefono e tablet, nei tre temi; da ferma
fa zero fotogrammi; `lintDebug` è pulito; esiste la foto di ogni manifesto a 00, 06, 12 e 18 da confrontare col design.

## 5. I pacchetti in parallelo

### OP2 · Materia

Momenti M1–M5 (design 5.2). Ordine consigliato: **M2 Gocce per prima**, perché è la più incerta e la più importante.

- Il palco è **una** superficie `fluidPhysicsSurface`; le gocce sono pezzi di `FluidForm.Group`, non nodi separati.
- Sotto il dito `snapTo`; al rilascio `morphTo`. Mai `driveExternally` sullo stesso stato: dopo, `morphTo` non si vede più.
- Il dito lo ascolta un nodo che non si muove.
- `progress` si legge solo in fase di disegno; in composizione c'è `isMorphing`.
- Le coordinate delle forme sono pixel: si convertono una volta con la densità.

**Fatto quando:** da una a otto gocce si trascinano e si fondono senza salti; un disegno qualsiasi diventa vetro; ogni gesto ha
un tasto o un'azione di TalkBack; sotto Android 13 tutto funziona senza ponti.

### SO1 · Luce

Momenti L1–L5 e l'apertura (design 5.1 e 6).

- La lista è vuota e alta cinque schermi; il manifesto sta in `ArtSurface` e legge lo scorrimento in fase di disegno.
- Orologio, sole e luna in un `FluidGlassContainer` nell'`overlay`: serve il contenitore perché l'inchiostro giri. La lente
  sta fuori.
- Un `BackHandler` non serve: Luce è la partenza.

**Fatto quando:** scorrendo da 00 a 24 il vetro gira **esattamente due volte**, mai di più, a tre velocità diverse; il testo
dell'orologio resta sopra 4,5:1 alle quattro ore; la lente piega gli anelli in modo visibile in una foto ferma.

### SO2 · Ritmo

Momenti R1–R8 (design 5.3).

- Prima `DayModel`: una classe senza Compose, provabile da sola, con dati fissi e tutte le regole di collegamento.
- Le card sono piene. Vetro solo in barra, fogli e comandi.
- Il timer pubblica una `FluidActivity` con `FluidActivityTime.until(…)`: nessun orologio nostro.

**Fatto quando:** ogni comando cambia almeno un'altra cosa in pagina; il timer si vede cambiando scheda; due fogli sovrapposti
si chiudono uno alla volta con Indietro; le colonne del tablet non lasciano buchi.

### SO3 · Aspetto, codice, icona, testi

Design 5.5, 5.6 e 2.7. **Parte per primo fra i sei**, perché tutti chiamano `showcaseActions`.

- Onda di colore (A1): misurare per prima cosa il fotogramma a metà onda. Se supera due fotogrammi, l'accento si applica prima.
- Ogni snippet è una funzione vera nelle prove; una prova confronta il testo mostrato con quello compilato.
- Due o tre varianti dell'icona, come immagini, da far scegliere ad Alessio.
- Rilegge i testi inglesi di **tutti** i pacchetti e segnala le correzioni a chi li possiede.

**Fatto quando:** ogni voce del foglio cambia l'app senza chiuderlo; le scelte restano dopo un riavvio; licenze e aggiornamento
ci sono; con «Per chi sviluppa» spento non si vede nessuna differenza.

### OP4 · Mondo

Momenti W1–W9 e i quattro pittori dei luoghi (design 5.4 e 2.3).

- **Prima i pittori**, con la foto dei dodici luoghi a quattro ore. Regola: media sotto 0,43 o sopra 0,70.
- Le card usano `fluidGridItems` dentro `FluidScreen`: una griglia pigra dentro la lista non scorre.
- `fluidZoomSource` va in testa alla catena dei modificatori della card.
- Le miniature sono immagini pronte grandi quanto la card; nella pagina il luogo si ridisegna con i tracciati già pronti.
- La cartolina da condividere si disegna fuori dal thread principale e si consegna con `FluidShareItem.file`.

**Fatto quando:** apri, trascina giù e Indietro funzionano anche interrotti a metà; il cursore dell'ora è fluido; la selezione
trasforma la tab bar e torna; «Annulla» rimette le card dov'erano; sul tablet sdraiato i due pannelli non si coprono.

### SO4 · Le prove

La suite si scrive contro i **contratti**, quindi parte insieme agli altri. Matrice minima, per ogni schermata:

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
- ogni schermata si apre, si scorre, si ricrea e si richiude senza cadere;
- **zero fotogrammi** nei due secondi dopo l'assestamento, con l'orologio di prova fermo;
- al massimo otto superfici di vetro;
- in Luce il lato del vetro gira due volte;
- contrasto del testo sul vetro alle quattro ore;
- nessun testo tagliato al 200%;
- ogni comando ha un nome per TalkBack, e ogni gesto un'alternativa;
- le chiavi di `values/` e `values-it/` sono le stesse;
- `Route.key` e `id` dei tasti non sono cambiati.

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
@Immutable data class RegiaStart(val route: Route, val prefs: ShowcasePrefs, val hour: Float?, val hints: Boolean, val script: String?)
```

`src/regia/` e `src/senzaRegia/` definiscono tutte e due `val regia: Regia`; la seconda non fa niente.

| extra di lancio | valori |
|---|---|
| `film.scene` | `luce`, `materia.gocce`, `ritmo`, `mondo.aurea`, … |
| `film.theme` | `light`, `dark`, `amoled` |
| `film.accent` | `iris`, `fluid`, `ember`, `jade` |
| `film.hour` | da 0 a 24 |
| `film.touch` | `1` mostra il cerchio |
| `film.play` | da `v1` a `v8`: rifà i gesti da sola dopo 1 secondo |

**I gesti automatici** partono da dentro l'app: a ogni fotogramma dello schermo un punto di una curva diventa un tocco
consegnato alla finestra. Guidare il telefono dal PC non va bene: fra un comando e l'altro passano da 0,3 a 9 secondi.

**Fatto quando:** V1–V8 partono con un comando; due riprese di fila hanno gli stessi gesti; nell'APK `release` non c'è nessuna
stringa `film.` né classe della Regia (controllo automatico sul dex).

## 7. Integrazione e dispositivi

Chi coordina unisce i rami, senza riscrivere. Dopo ogni unione: compilazione e prove di `:fluid-glass`.

**Build e coda.** Ogni build passa da `gradle-slots` (`gradle_prepare`, poi il comando restituito), con `--no-watch-fs`. Ogni
costruttore lancia solo le prove del suo pacchetto; la suite intera e quella di `:sample` si lanciano una volta sola, dopo
l'integrazione.

**Giro sui dispositivi**, con la build `film`:

| | S25 | Tab S9 |
|---|---|---|
| i momenti L, M, R, W uno per uno | ✓ | ✓ in piedi e sdraiato |
| tre temi, luminosità bassa e alta | ✓ | ✓ |
| Perfetto su Luce, Gocce, apertura di un luogo | ✓ | ✓ |
| contatore a zero da fermo, in ogni scheda | ✓ | ✓ |
| rotazione e finestra divisa a metà gesto | — | ✓ |
| L5 con il telefono in mano | ✓ | ✓ |

**Numeri scelti guardando, non calcolando:** raggio del ponte (M2), grandezza della lente (L3), forza della Calma (2.3), fascia di
passaggio fra le ore (2.2). Si provano due o tre valori e sceglie Alessio.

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

1. **A prima vista:** ogni schermata regge come immagine di copertina; si capisce che cosa toccare senza leggere.
2. **Architettura:** contratti rispettati, file al loro posto, zero dipendenze di troppo, nessun `INVISIBLE_MEMBER` fuori dalle
   prove.
3. **Vetro:** nessuna scala o ombra su un nodo di vetro, un solo fondale di pagina, nessun vetro dentro la registrazione che
   lo contiene, conteggio delle superfici.
4. **Resa e contrasto** dalle catture, nei tre temi.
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
| Il raggio del ponte delle gocce non convince | in M2 le gocce scattano o non si tirano | gocce più grandi, più vicine; si sceglie sul telefono |
| L'onda di colore perde un fotogramma | fotogramma lungo a metà onda | accento applicato prima dell'onda |
| Un manifesto stanca | troppo contrasto sullo schermo vero | si abbassa la forza degli anelli lontani, non si tornano a usare le sfumature |
| L'ora del luogo costa troppo | cursore a scatti | colori aggiornati ogni due fotogrammi, tracciati fermi |
| La R40 cambia un pezzo usato qui | la compilazione cade allineando | si aggiorna chi possiede il file; nessuna copia dell'engine nell'app |
| Limite dell'account secondario | Opus e Sonnet fermi | si usa l'altro secondario (PC o VM), poi si aspetta o si chiede ad Alessio; mai il primario da soli. Astra e Neon non prendono i pacchetti grandi al loro posto |
| I critici non sono davvero ciechi | un rapporto cita un pacchetto, un ramo o un altro critico | quel rapporto si butta e si rifà con un critico nuovo |

## 11. Il compito da dare a ciascuno

Da copiare, riempiendo le parti fra parentesi quadre.

> Costruisci il pacchetto **[sigla]** di Fluid Glass 4.0. Leggi per intero `docs/fluid-glass-app/design.md` e
> `docs/fluid-glass-app/piano-costruzione.md`, poi la skill `fluid-engine` per i componenti che usi. Parti dal commit **[sha di OP1]** sul
> ramo **[ramo]**. Tocca **solo** i file del tuo pacchetto (sezione 3 del piano). Non modificare l'engine né `:sample`: se trovi
> un difetto, scrivilo. Usa solo API che esistono, controllate nei sorgenti. Le build passano dalla coda `gradle-slots`. Niente
> push e niente tag. Alla fine: commit, elenco dei momenti fatti, foto in chiaro, scuro e AMOLED su telefono e tablet, prove
> lanciate con il loro esito, e che cosa **non** hai potuto verificare.

## 12. Che cosa non è verificato in questo piano

- Nessuna build è stata lanciata: la rinomina di `:sample` e il modulo nuovo sono scritti a tavolino.
- Che l'id impostato per variante passi anche all'APK delle prove su dispositivo va controllato in OP1.
- Che gli account rispondano viene da chi coordina, non da un controllo fatto qui.
