<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/voice-glow.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# La luce della voce

`FluidVoiceGlow` disegna una luce sul bordo inferiore del contenuto. Basta `engine-ui`, con gli import di
`dev.antigravity.fluidengine.ui.fluid`. La sorgente del livello, il significato degli stati e il testo da
far leggere a TalkBack restano dell'app. Il componente non apre il microfono, non chiede permessi e non avvia
servizi. Il bagliore è decorativo e lascia passare i tocchi.

## Fondo opaco, luce e testo

`FluidVoiceGlow` sovrappone la luce al suo contenuto. Puoi quindi passargli una superficie opaca.
Per scritte e icone conviene separare i piani. Nel Box esterno disegna il fondo, poi la luce con
`matchParentSize()`, infine il testo. Anche dietro ai glifi una cella luminosa può ridurre il contrasto.
La galleria sfuma il colore della superficie nella zona di lettura e libera l'ultimo tratto del bordo.

Nel campo la zona di lettura segue la misura effettiva del contenuto. Sotto il testo ci sono
40 dp riservati alla luce. La sfumatura occupa solo quello spazio, anche se il testo va a capo
o cresce con il carattere di sistema. Nella pillola il contenuto è centrato e il velo si apre
nell'ultimo quarto.

```kotlin
@Composable
fun SuperficieConLuce(
  livello: () -> Float,
  ascolto: Boolean,
  inAttesa: Boolean,
  modifier: Modifier,
  stile: FluidVoiceGlowStyle = FluidVoiceGlowStyle(),
  contenuto: @Composable BoxScope.() -> Unit,
) {
  val fondo = MaterialTheme.colorScheme.surfaceContainerLowest
  val scuro = fondo.luminance() < .5f
  val pillola = stile.preset == FluidVoiceGlowPreset.Pill
  val forma = if (pillola) FluidCapsuleShape else ContinuousCornerShape(FluidRadius.Group)
  val pieno = fondo.copy(alpha = if (scuro) .68f else .58f)
  val velo = remember(fondo, pillola) {
    Brush.verticalGradient(
      0f to pieno, (if (pillola) .74f else .05f) to pieno, .97f to fondo.copy(alpha = 0f),
    )
  }
  Box(modifier.clip(forma).background(fondo)) {
    FluidVoiceGlow(
      level = livello, modifier = Modifier.matchParentSize(),
      active = ascolto || inAttesa, processing = inAttesa, style = stile, darkTheme = scuro,
    ) {}
    if (pillola) {
      Box(Modifier.matchParentSize().background(velo))
      contenuto()
    } else {
      Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().background(pieno), content = contenuto)
        Spacer(Modifier.fillMaxWidth().height(40.dp).background(velo))
      }
    }
  }
}
```

Per esempio `livello = { ampiezza.floatValue }` legge un `MutableFloatState` al passo di disegno. La funzione
deve essere veloce e senza attese. Se il valore è già disponibile in composizione, puoi anche usare direttamente
`FluidVoiceGlow(level = 0.6f, modifier = Modifier.matchParentSize()) {}` nello stesso Box.

## Un campo su più righe

```kotlin
@Composable
fun CampoConLuce(
  testo: String,
  cambiaTesto: (String) -> Unit,
  livello: () -> Float,
  ascolto: Boolean,
  inAttesa: Boolean,
) {
  SuperficieConLuce(livello, ascolto, inAttesa, Modifier.fillMaxWidth().heightIn(min = 108.dp)) {
    BasicTextField(
      value = testo, onValueChange = cambiaTesto,
      textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
      modifier = Modifier.fillMaxWidth().padding(18.dp),
    )
  }
}
```

Se il campo deve stare su una riga, imposta `singleLine = true` sul `BasicTextField`.
Lascia crescere il contenitore in altezza anche in questo caso per rispettare la dimensione del carattere.
La fascia di 40 dp è una scelta dell'esempio. `FluidVoiceGlow` non impone misure o limiti di righe.

## Una pillola con i colori dell'app

```kotlin
val colori = MaterialTheme.colorScheme
SuperficieConLuce(
  livello = { .65f }, ascolto = true, inAttesa = false,
  modifier = Modifier.size(150.dp, 44.dp),
  stile = FluidVoiceGlowStyle(
    preset = FluidVoiceGlowPreset.Pill,
    palette = FluidVoiceGlowPalette.Ocean,
    colors = FluidVoiceGlowColors(center = colori.primary, right = colori.tertiary),
    staticColors = true,
  ),
) {
  Text("In ascolto", Modifier.align(Alignment.Center), color = colori.onSurface)
}
```

Il tema segue la luminosità di `MaterialTheme.colorScheme.surface`. Per una superficie locale di luminosità
diversa passa `darkTheme` esplicitamente. La palette fornisce i colori lasciati a `Color.Unspecified`.
I sette lobi sono il centro e tre coppie, dalla più vicina alla più lontana. I colori della cresta sono
`core`, `above`, `mid` e `below`. Anche le tinte scelte dall'app passano per i filtri di luminosità e
saturazione. `staticColors` arresta la rotazione della tinta. L'alfa pesa colore e copertura. Nel retino
undici tinte trasparenti spengono tutte le celle. La luce continua conserva i riflessi neutri e il velo
bianco del tema chiaro. Usa `active = false` per spegnere anche questi.

## Il fondo dello schermo

```kotlin
Box(Modifier.fillMaxSize()) {
  FluidVoiceGlow(
    level = { livelloCorrente() },
    modifier = Modifier.matchParentSize(),
    style = FluidVoiceGlowStyle(
      preset = FluidVoiceGlowPreset.Mobile,
      look = FluidVoiceGlowLook.Dither,
    ),
    paused = inPausa,
  ) {}
  // Appoggia qui testo e icone su una superficie locale leggibile, come sopra.
}
```

| Preset | Riferimento | Geometria |
|---|---|---|
| `Field` | campo largo circa 350 dp | Cresta asimmetrica con risalita ai lati, più alta sul chiaro |
| `Pill` | 150 × 44 dp | Lobi ravvicinati, senza deriva orizzontale in ascolto, raggio di mezza altezza |
| `Mobile` | schermo largo circa 400 dp | Apertura ampia e luce profonda ancorata al fondo, angoli retti di serie |

Il raggio di `cornerRadius` limita solo la luce. Per una sagoma propria, ritaglia il contenitore e passa
lo stesso raggio allo stile. `scale` moltiplica le misure del preset. `reach`, `spread`, `flow` e `bend`
sostituiscono rispettivamente crescita verticale, apertura, velocità laterale e sollevamento della cresta.
Le otto palette sono `Colorful`, `Mono`, `Ocean`, `Sunset`, `Forest`, `Candy`, `Ice` e `Gold`.

## Il pennello, per chi disegna da sé

`rememberFluidVoiceGlowBrush` dà la stessa luce come `FluidVoiceGlowBrush`, per un disegno che non può avvolgere il
contenuto: `brush.draw(scope, bounds)` la disegna dentro un `RoundRect` dal suo bordo basso e ne segue il raggio. Il
disegno legge il contatore dell'orologio, quindi chi lo chiama si ridisegna da solo. Parametri e valori di serie sono
quelli di `FluidVoiceGlow`. L'orologio conta i disegni: dopo tre passi chiesti e non disegnati si ferma, e il primo
disegno lo riaccende; in silenzio chiede un disegno ogni mezzo secondo. Lo
usa l'alone del campo dell'assistente in `engine-ai-ui` ([il fascio della voce](../moduli/ai-ui-fascio-della-voce.md)).

## Dal livello alla luce

- Il livello deve essere fra 0 e 1. I campioni non finiti valgono zero. `sensitivity` vale 1 di serie
  per un livello già normalizzato. Dopo il guadagno, sotto `threshold` (0,015) la voce tace. La risposta
  si arrotonda verso il massimo. `attackMillis` e `releaseMillis` sono costanti di tempo, 325 e 860 ms.
  Dopo una costante di tempo il filtro ha percorso circa il 63% della distanza.
- Il silenzio in ascolto conserva il respiro di `idle` (0,18, ciclo di 5,2 s) dove la politica del vetro
  consente il moto d'ambiente. Per spegnere la luce usa `active = false`. L'ingresso dura 600 ms, l'uscita
  500 ms. L'inversione riparte dalla posa corrente. Dopo l'uscita spariscono pennello, lettore e orologio.
- `processing = true` sospende la lettura, raccoglie la luce e la sposta tra i lati. `sweep` nello stile
  (`FluidVoiceGlowSweep`) sceglie un'altra regia: quella del prototipo della Fluid Keyboard (D-109), 0,45 s di raccolta
  con una curva che rallenta alla fine, un giro in 1,8 s, ampiezza 0,78 e livello tenuto 0,62. Senza, 600 ms, un giro in
  2 s e livello 0,78. Con `sweep` anche il ritorno rallenta alla fine, e il movimento ridotto è una posa fissa al
  livello tenuto. Per interrompere il
  passaggio rimetti `processing = false`. Durante l'attesa occorre mantenere `active = true`.
- `paused` trattiene il fotogramma. Con `reducedMotion` o con la [policy del tema](movimento.md) a zero la
  luce prende una posa ferma, centrata. Non c'è campionamento continuo. Per dichiarare un nuovo valore in
  questa modalità si può usare la firma con `Float`. Fuori dalla finestra visibile o sotto `STARTED` il
  componente sospende l'orologio. Un elemento coperto ma ancora in scena può essere sospeso dall'app.

## Resa e verifica

Il riferimento è [Voice Glow 0.5.0](https://github.com/Jakubantalik/Libraries.dev/tree/5dce62116d141d4d30b5ba52b9b2c98a565c8319/packages/voice-glow).
La curva laterale di attesa è specifica di Android. Su API 33 e successive il Canvas accelerato usa un unico
shader AGSL. La famiglia `VoiceGlow` chiede il riscaldamento solo quando la luce è attiva e visibile.
La sonda registra il verdetto una volta per processo. Prima di ogni disegno la singola istanza imposta
tutti i parametri del programma condiviso. La diffusione e la distorsione sono approssimazioni analitiche. Il retino usa una matrice
ordinata 4 × 4 e sei livelli per canale, senza particelle persistenti o interazione magnetica. Da API 26,
su Canvas software o se lo shader non è disponibile, gradienti e tracciati seguono gli stessi lobi e la
stessa cresta. Il retino in questo percorso è una griglia semplificata. Nessuna lettura di bitmap nel componente.

L'avviso di Jakub Antalik figura una volta come Libraries.dev in `FluidEngineLicenses`. Il testo MIT
completo è distribuito da `engine-ui` nell'asset `fluid-engine/licenses/libraries-dev-MIT.txt`.
Vedi [licenze nelle impostazioni](impostazioni.md).

Nel retino la distanza dai lobi è limitata prima del calcolo dei pesi, così un lobo che
cambia lato con raggio quasi nullo non annerisce le altre celle. Nella galleria il contorno è
disegnato sotto la luce, per lasciare visibile il filo anche quando occupa un solo pixel.

La scena «Elementi nuovi» → «Voice Glow» (`novita.scene = voice-glow`) ripete sei secondi di segnale
sintetico. Le prove `FluidVoiceGlowTest`, `FluidVoiceGlowRenderTest` e `VoiceGlowSceneTest` coprono il
modello, i fotogrammi e il ciclo di vita. Con la variabile d'ambiente `VOICE_GLOW_PROOFS` impostata a
una cartella scrivibile, le prove esportano anche PNG e campioni. [Firme pubbliche](../api/voice-glow.md).

## Il testo dal vivo della dettatura

`FluidLiveDictationText` (K-14) disegna le parole che il riconoscitore sta sentendo, **senza fondo**, sopra la luce.
Toccarle vuol dire «inserisci così com'è»: l'app riceve `onCommit()` e scrive il testo com'è, senza dettatura
avanzata. Lo usano la Fluid Keyboard (dettatura normale, e tastiera coprente) e PampAI nel pop-up di Aria, con lo
stesso aspetto (D-112, D-113 della tastiera; § 4.1 del contratto «Tastiera su misura»).

```kotlin
Box(Modifier.fillMaxWidth().height(zona)) {
  FluidVoiceGlow(level = { livello() }, modifier = Modifier.matchParentSize(),
    style = FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Mobile)) {}
  FluidLiveDictationText(
    text = FluidLiveDictation.join(finale, parziale),
    haloColor = foglio,                 // il primo colore di `under`
    onCommit = { inserisciCosiComE() },
    colors = FluidLiveDictationDefaults.colors(ink = inchiostro, accent = violaDiAria),
    modifier = Modifier.fillMaxSize(),
  )
}
```

- **Le parole:** 24 sp al centro, le ultime quattro righe; quelle di prima salgono (320 ms, senza rimbalzo) e sfumano
  in alto. La parola nuova (`latestWord`, di serie l'ultima, `FluidLiveDictation.latestWord`) è di `accent` per
  0,9 s: piena per 700 ms, poi torna in 200 ms. Si colora di nuovo quando cambia lei, non quando il riconoscitore
  riscrive una parola prima.
- **L'alone** (`haloColor`): un contorno di 5 dp del colore del foglio sotto le lettere, e tre ombre dello stesso
  colore da 6, 12 e 20 dp (i raggi CSS del prototipo, convertiti con `FluidLiveDictationDefaults.shadowRadius` in quelli
  di Android con la stessa deviazione standard). Sul foglio non si vede; sopra la luce più forte tiene le parole a ≥ 3:1.
- **La pressione:** le parole al 97 % verso il dito in 100 ms, e un alone dell'inchiostro al 14 % (18 % nel tema scuro)
  largo 180 dp che cresce in 280 ms. Al rilascio sulle parole parte `onCommit`, subito; un dito che esce non inserisce.
  L'area è larga quanto il componente e alta quanto le righe più 16 dp. Con un'altezza minima (`fillMaxSize()` nella
  zona) le righe stanno al centro e l'area resta quella delle righe.
- **TalkBack:** un pulsante; il nome sono le parole, l'azione «inserire così com'è». Niente `liveRegion`: ogni parziale
  ripeterebbe la frase più volte al secondo, sopra lo stato che l'app dice già (§ 4.3). Le parole si sentono quando il
  pulsante prende il fuoco.
- **Movimento ridotto** (`reducedMotion`, o la policy del tema): cambio immediato alle ultime quattro righe senza salita
  né sfumatura animata, pressione senza scala con l'alone subito pieno, e **nessuna parola colorata**: ferma,
  salterebbe di parola in parola e sarebbe la parte meno leggibile. Lo stesso col contrasto alto del sistema
  (`LocalFluidSystemContrast`). Al 200 % del testo le righe e l'area crescono.
- **La lucentezza** (R39, K-16, `processing = true`): mentre l'app ripulisce o invia le parole (nella Fluid Keyboard
  gli stati `CLEANING` e `SENDING`; nel ponte la fase `AiAssistDictation.PhaseCleaning`) una fascia del colore `accent` scorre sulle lettere nel verso della lettura in 1,2 s
  (`FluidLiveDictationDefaults.ShineMillis`), poi 0,6 s di pausa (`ShinePauseMillis`) senza fotogrammi, e di nuovo.
  È disegnata **dentro** il componente, sulle sole lettere e sopra alone e inchiostro già composti: l'alone non si
  accende, e non serve (né funziona bene) uno `SrcAtop` da fuori. Col movimento ridotto una tinta ferma (un terzo
  di `accent`) e nessun fotogramma; col contrasto alto né luce né tinta. TalkBack la dice come stato del pulsante,
  «in elaborazione» («processing»; `processingLabel` per un'altra lingua). Di serie è spenta e non costa niente.
  Con `animator_duration_scale = 0` resta la tinta ferma anche durante l’elaborazione. Le immagini di riferimento
  in chiaro e in scuro sono in `sample/src/testDebug/resources/r39-k16/` (prova `R39K16ProcessingGoldenTest`).

  ```kotlin
  FluidLiveDictationText(
    text = parole, haloColor = foglio, onCommit = { inserisciCosiComE() },
    processing = ripulisce || invia,   // R39 · K-16
  )
  ```

**Dentro la zona della tastiera** (PampAI, `canvas` del contratto) il tocco passa attraverso la parte non toccabile
della finestra della tastiera e arriva con `MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED`. Non mettere
`filterTouchesWhenObscured` sulla vista che ospita il componente né sulla sua finestra: Android butterebbe proprio quei
tocchi.

**Il costo.** Il testo si misura solo quando cambia; alone e inchiostro delle sole righe in vista stanno insieme in un
livello fuori schermo stabile (`rememberGraphicsLayer`), registrato una volta per testo e grande al più quanto le
quattro righe (mai tutta la dettatura e mai lo schermo intero). Salita, pressione e ritorno del colore cambiano solo
proprietà dei livelli (`alpha`, traslazione, scala), senza ricomporre maschere a ogni fotogramma; l'eventuale riga che
esce in alto viene registrata una volta sola e sfuma cambiando `alpha`. Con le parole ferme il componente non misura,
non registra e non ridisegna, anche se la luce sotto si muove a ogni fotogramma (`LiveDictationTextTest`, coi contatori
di `FluidLiveDictationDiagnostics`). La lucentezza accesa aggiunge un livello con la sagoma delle lettere, registrato
una volta per testo, e a ogni fotogramma del passaggio due operazioni registrate (la sagoma e la fascia): niente
misure, l'alone non si registra di nuovo (`R39K16LiveDictationShineTest`).

La scena «Elementi nuovi» → «Dettatura dal vivo» → «Testo dal vivo» (`novita.scene = testo-dal-vivo`) detta una frase
simulata sopra la luce. Le prove sono `FluidLiveDictationTextTest` (engine-ui) e `LiveDictationTextTest` (sample:
righe, colore, pressione, TalkBack, movimento ridotto, contrasto alto, RTL, 200 %, leggibilità a pixel, scena e costo).
Per la lucentezza (R39): `R39K16LiveDictationShineTest` (sample: spenta identica a prima e senza fotogrammi, la fascia
che scorre e la pausa, RTL, movimento ridotto, contrasto alto, TalkBack) e `R39K16LiveDictationSignatureTest`
(engine-ui: firme JVM, la vecchia nascosta, e la parola nuova in italiano e in inglese).
