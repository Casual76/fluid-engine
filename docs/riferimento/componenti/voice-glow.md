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
