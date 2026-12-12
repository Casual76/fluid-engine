<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/distortion-wave.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Onde di distorsione

Usa `FluidDistortionWave` per scoprire la seconda faccia di una scheda, confermare una scelta o dare un impulso
a un singolo contenuto. Il testo si tende verso il controllo, il fronte piega e separa i colori, la vista
sottostante riappare nitida. Il colore resta per un po’ sul perimetro. La navigazione fra pagine resta
quella di [FluidPageHost](pagine.md).

Il componente è in `engine-ui`, pacchetto `dev.antigravity.fluidengine.ui.fluid`. Non occorrono dipendenze in più.
[Firme e opzioni](../api/movimento.md). Nella galleria apri **Controlli → Onde di distorsione**.

## Dal pulsante

Dai alle due facce lo stesso spazio e un fondo opaco. Metti il controllo in `overlay` perché resti nitido e
toccabile anche quando la lente gli passa sopra. Il modificatore sulla sorgente rileva la posizione del
controllo e il punto di pressione. Prova a premere il tasto vicino alle due estremità.

```kotlin
val onda = rememberFluidDistortionWaveState()
val colori = MaterialTheme.colorScheme

FluidDistortionWave(
  state = onda,
  modifier = Modifier.fillMaxWidth().height(300.dp),
  cornerRadius = FluidRadius.Group,
  revealedContent = {
    Box(Modifier.fillMaxSize().background(colori.secondaryContainer).padding(24.dp)) {
      Text("Posto 12", color = colori.onSecondaryContainer)
    }
  },
  overlay = {
    FluidButton(
      text = when {
        onda.targetRevealed -> "Torna"
        !onda.isRunning && onda.progress > 0f -> "Riprendi"
        else -> "Mostra il posto"
      },
      onClick = onda::toggle,
      modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp).fluidDistortionWaveSource(onda),
      fillWidth = true,
    )
  },
  onSettled = { aperta -> /* Aggiorna lo stato dell'app se serve. */ },
) {
  Box(Modifier.fillMaxSize().background(colori.surface).padding(24.dp)) {
    Text("Invito", color = colori.onSurface)
  }
}
```

Per partire da sinistra crea `FluidDistortionWaveStyle(FluidDistortionWaveType.Horizontal)` e passa un controllo
alto sulla sinistra. Per una sorgente disegnata su un canvas puoi dare direttamente `source` (un rettangolo)
e `focus` (il punto del tocco), in **pixel locali al riquadro**. L’inclinazione segue l’asse lungo del
controllo e si attenua con `orientation`. Senza sorgente l’onda parte in basso, da sinistra o dal centro
secondo il tipo. Usa un solo controllo sorgente per stato.

## Un impulso attorno a un avatar

```kotlin
val onda = rememberFluidDistortionWaveState()
val stile = remember {
  FluidDistortionWaveStyle(
    type = FluidDistortionWaveType.Radial,
    palette = FluidDistortionWavePalette.Ocean,
    particleCount = 36,
  )
}
FluidDistortionWave(
  state = onda,
  modifier = Modifier.fillMaxWidth().height(260.dp),
  style = stile,
  cornerRadius = FluidRadius.Card,
  overlay = {
    FluidAvatar(
      name = "Lina Riva",
      modifier = Modifier.align(Alignment.Center).fluidDistortionWaveSource(onda),
      size = 72.dp,
      onClick = onda::play,
      contentDescription = "Ripeti l’onda",
    )
  },
) {
  Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer))
}
```

La radiale protegge il centro della sorgente anche se l’immagine è nel contenuto. Omettendo
`revealedContent` la stessa vista resta composta dall’inizio alla fine. In dissolvenza rimane immobile.

## Orologio e ritorno

- `reveal()` e `reverse()` partono dal fotogramma corrente. `toggle()` inverte la destinazione anche durante
  il viaggio. `play()` riparte da zero. La prima composizione rispetta `initiallyRevealed` senza animare.
- `seekTo()` ferma il tempo a una frazione dell’intera durata, compresa la coda. I numeri finiti sono
  limitati a 0…1. `reset()` torna subito alla prima faccia, `reset(true)` alla seconda. Nessuno di questi
  comandi invia `onSettled`.
- `onSettled` arriva una volta per corsa portata a termine, dopo la composizione della destinazione.
  Vale `true` all’andata, anche per un impulso, e `false` al ritorno. Sostituire la corsa o togliere il
  componente annulla la notifica precedente. La consegna aspetta il fotogramma dopo la rimozione della
  vecchia faccia. Conserva fuori dalle facce lo stato che deve sopravvivere alla loro uscita dalla composizione.
- Il cursore può pilotare lo stesso stato. Con `FluidSlider(value = onda.progress, onValueChange = onda::seekTo)`
  fermati al 10% per l’anticipo della verticale, al 20–30% per la lente e al 50% per la scia.
  Leggi il progresso nella sola parte che lo mostra, per evitare di ricomporre la schermata a ogni passo.
  Durante la pausa `targetRevealed` indica la destinazione convenzionale, dalla metà in poi la seconda.
  La vista già scoperta dipende invece dalla geometria. Nella cartolina al 40% il pass è già leggibile.
  «Riprendi» porta a termine l’andata, «Torna» la inverte.

| Profilo | Anticipo | Viaggio della cresta | Totale con scia |
|---|---:|---:|---:|
| Verticale e orizzontale | 500 ms | 2.280 ms | 3.620 ms |
| Radiale | 250 ms | 3.430 ms | 4.180 ms |

Il ritorno segue la curva di collasso del riferimento con durata totale divisa per `returnSpeed` (1,45 di serie),
anche se parte da metà strada. Il tempo manuale segue `FluidMotionPolicy.durationScale` una sola volta.

## Taratura e limiti

- Scegli il tipo alla costruzione dello stile per ottenere i suoi valori iniziali. Le lunghezze sono punti su
  393 × 852 adattati all’area in dp (fattore 0,6…2,2). Il raggio del contenitore è in dp e usa gli angoli
  continui dell’engine. Con un tasto o un avatar all’esterno della lente il vetro resta fermo. Non scalare un
  antenato del vetro.
- `FluidDistortionWavePalette` offre Colorful, Green, Ocean, Sunset e Mono, un accento con `single(color)`
  o da uno a nove colori con `custom(colors, ahead, behind)`. Le frange si interpolano in Oklab.
  Auto legge la superficie del tema. Su una foto o uno sfondo locale scegli Light o Dark. Sul chiaro la tinta
  ha il 60% della forza, la sfocatura il 35% e la coda sfocata è dimezzata.
- Su Android 13+ con accelerazione e programmi accettati, due layer Compose alimentano la lente.
  Si applicano fino a due copie gaussiane pesate prima della rifrazione. I contenuti Compose rimangono vivi.
  Video su superfici separate e finestre esterne non appartengono al layer. Durante l’incrocio solo l’overlay
  è interattivo. Scomparso il fronte, la prima vista non si disegna più e la seconda è già utilizzabile.
  La faccia che perde la scena cede il focus e annulla il tocco in corso, anche se il dito è fermo e
  la faccia ricompare prima del rilascio. Il contenuto ancora in scena conserva il proprio stato.
  Un gesto o un campo di testo nell’overlay rimane indipendente.
- Con movimento ridotto, senza accelerazione, sotto Android 13 o se uno dei due programmi è rifiutato, la
  dissolvenza lineare dura 300 ms per l’intero intervallo e si accorcia in proporzione al tratto rimasto.
  Fino a poco prima del 50% risponde la prima faccia, dal 50% compreso la seconda. La stessa dissolvenza
  vale sotto due pixel o oltre 4.096 pixel per lato. L’alfa si applica alla faccia composta, con superfici
  temporanee limitate. Oltre 8.192 pixel per lato o 9 milioni di pixel complessivi si passa direttamente
  alla seconda faccia al 50%, per contenere il lavoro e la memoria anche nei pannelli molto lunghi.
  Usa una superficie delimitata, in particolare negli elenchi. Con larghezza e altezza assegnate
  basta una misura per passata di layout.
- Se una dimensione dipende dal contenuto, l’onda segue la misura naturale della faccia di riferimento
  (`content` sotto il 50%, `revealedContent` dal 50% se presente). Per esempio, con `Modifier.fillMaxWidth()` puoi
  aggiungere o togliere righe senza cambiare la larghezza del genitore. L’altezza dell’onda e la
  posizione dell’elemento successivo si aggiornano insieme già al primo disegno, anche a riposo e
  durante una pausa impostata con `seekTo()`. Dai alle due facce lo stesso ingombro per evitare un salto al cambio.
  Come per gli altri `SubcomposeLayout`, evita genitori che chiedono la misura intrinseca dell’onda.
- Il layout sceglie il percorso sulla misura effettiva del fotogramma, anche al primo passaggio oltre
  un limite e al rientro. Un cambio di dimensioni durante il viaggio non riavvia l’orologio. Fra gli
  estremi del progresso, anche in pausa, le due facce restano composte per poter riprendere la miscela
  nella stessa misura senza perdere lo stato locale. Si posano solo quelle necessarie. A 0 e 1 resta
  composta la sola faccia corrente con l’eventuale overlay, senza orologio né filtro.
- In `LookaheadScope`, anche durante `animateBounds`, l’onda segue la dimensione corrente del
  riquadro. La previsione prepara anche le parti che potrebbero servire durante il passaggio.
  Per esempio, se la scheda si sta restringendo, la lente e i comandi seguono lo spazio ancora
  visibile a ogni fotogramma. Cambiare solo la misura prevista lascia invariati disegno e interazione.
  Se aggiungi righe mentre la scheda si restringe, Compose può riposizionarla più volte prima di
  disegnarla. Conta la posa che viene disegnata.
- Se la finestra annulla il disegno e la stessa faccia torna attiva prima che l’onda la copra,
  il controllo conserva la pressione in corso e il focus. Vale anche con il progresso guidato a mano.
  Basta un solo disegno con il controllo coperto per annullare il gesto e il timer della pressione
  lunga. Il controllo cede il focus solo se lo possiede ancora. Al ritorno serve un nuovo tocco.
- Se il riquadro cambia misura mentre l’onda attraversa il 50%, il primo fotogramma usa già il
  progresso e le dimensioni correnti per decidere quale faccia mostrare sopra e quale può ricevere
  il tocco, il focus e le azioni di accessibilità. Durante l’incrocio della lente risponde il solo
  overlay.
- Nella dissolvenza su superfici larghe la faccia superiore si disegna per porzioni disgiunte di massimo
  2.048 px per lato, fino a quattro per asse. Un disegno personalizzato deve poter ripetere lo stesso
  fotogramma in ciascuna porzione. Aggiorna i dati prima del disegno, evitando di mutarli a ogni chiamata.

## Prima di distribuire

Per la distribuzione di Waves e Voice Glow verificare nella build congiunta la voce comune Libraries.dev
di Jakub Antalik in `FluidEngineLicenses` e nella galleria, e il testo MIT completo nel pacchetto.
Questo ramo Waves da solo non è destinato alla pubblicazione.

## Dove guardare

`FluidDistortionWave.kt`, `FluidDistortionWaveState.kt`, `FluidDistortionWaveStyle.kt`, `FluidDistortionWaveModel.kt`
e `FluidDistortionWaveParticles.kt` in `ui/fluid`. Shader e composizione dei filtri in
`ui/glass/field/FluidDistortionWaveShaders.kt` e `FluidDistortionWaveRenderer.kt`. Esempio in `DistortionWaveDemo.kt`.
Prove del modello, della grafica e del controllo in `FluidDistortionWaveTest`, `DistortionWaveRenderTest` e
`DistortionWaveUiTest`. Per gesti, focus, composizione della dissolvenza e galleria vedere anche
`DistortionWaveInteractionTest` e `DistortionWaveDisplayTest`. Per il primo disegno dopo un cambio di misura
vedere `DistortionWaveResizeTest`. Per l’incrocio in corsa, il rilascio del dito e le azioni sul primo
fotogramma vedere `DistortionWaveTickTest`. Per i cambiamenti del solo contenuto e le onde annidate
vedere `DistortionWaveContentSizeTest`. Per misure previste e correnti diverse e per `animateBounds`
vedere `DistortionWaveLookaheadTest`. Per pressione, pressione lunga e focus durante i riposizionamenti
vedere `DistortionWavePresentedTest`. Per una finestra che rifiuta il disegno e per il ritorno immediato
dopo un singolo fotogramma di copertura vedere `DistortionWaveAcceptedTest`. Modello pubblico [Distortion Waves](https://libraries.dev/waves) di Jakub Antalik,
MIT, riferimenti e testo in `LICENSES/LibrariesDev-DistortionWaves.md`.
