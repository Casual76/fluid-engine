<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/grafici.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Grafici: ciambella, barre, andamento, legenda, scrubber e quadrante

Quattro componenti per **mostrare quanto**: `FluidDonutChart` (di cosa è fatto un totale), `FluidBarChart` (confronto fra voci, anche impilato), `FluidLineChart` (come è andata nel tempo), `FluidChartLegend` (il testo che
spiega i colori), più due riquadri di stato (`FluidChartMessage`, `FluidChartSkeleton`). Famiglia nuova dalla 3.1.0 (Pampa Mail, F1.5, gruppo G-G1). File: `engine-ui/.../ui/fluid/FluidCharts.kt` (disegno) e `FluidChartMath.kt` (i
conti: scale, quote, assegnazione dei colori, tutto puro e provato sulla JVM). Catalogo delle firme: [`../api/grafici.md`](../api/grafici.md) (generato).

**Modello mentale in due frasi.** Un grafico dell'engine **non può mentire e non può essere solo di colore**: la scala parte da zero e finisce su un numero tondo, una barra tagliata o una ciambella che non somma sono «dati
non validi» (mai disegnati), un buco in una serie spezza la linea (mai un valore inventato), e ogni numero esiste anche come testo (legenda, descrizione per TalkBack). I colori sono quelli della palette d'identità, portati a
3:1 dalle superfici su cui poggiano.

## Scegliere in fretta

| la domanda è… | uso |
|---|---|
| «com'è fatto questo totale?» e le voci sono **disgiunte** (ogni elemento in una voce sola) | `FluidDonutChart(entries)` |
| una ripartizione di spesa **in valuta** (per fornitore, per modello) | `FluidDonutChart` con `valueText` che scrive l'importo nella valuta e `whole` col totale dichiarato: la somma deve tornare, e se non torna il grafico lo dice invece di disegnare |
| «quanto per ciascuna?» con voci che **si sovrappongono** (un messaggio ha due etichette) | `FluidBarChart` con `maxValue` e `scaleLabel`: **non** una ciambella, che mentirebbe |
| confronto fra voci, conteggi per periodo, spesa per fornitore | `FluidBarChart(groups, series)` (verticali, `horizontal = true` per etichette lunghe) |
| più serie affiancate | `FluidBarChart` con più `series`: un valore per serie in ogni `FluidBarGroup` |
| una serie che è somma di parti disgiunte (non negative) | `FluidBarChart(stacked = true)` |
| «com'è andata nelle ultime settimane?» | `FluidLineChart(series, points, xLabels)`; `fill = true` per un'area |
| il dato di un giorno manca | `null` nel punto: la linea si **interrompe**; non unire i vicini |
| una legenda in un layout tuo, o per grafici a più serie | `FluidChartLegend(series)` (in fila) o `FluidChartLegend(items, vertical = true)` (con dettagli) |
| «nessun dato», «dati non validi», un errore con «Riprova» al posto del grafico | `FluidChartMessage(text, detail, actionLabel, onAction)` |
| «sto calcolando» | `FluidChartSkeleton(height)` (stessa altezza del grafico: la pagina non salta) |
| «quanto valeva quel giorno?», col dito sull'andamento o sulle barre (Borsa, Salute) | niente da fare: **lo scrubber c'è di serie** in `FluidLineChart` e `FluidBarChart` verticale (4.0, F8.6); `onScrub` per scrivere il valore anche in testata |
| «quanto è cambiato fra due punti?» | due dita sul grafico: come Borsa, il resto sbiadisce e la differenza («+1,5 (+25%)») è verde se si sale e rossa se si scende; `rangeHighlight = Band` per una fascia neutra (dove salire non è né bene né male); `deltaText` per scriverla a modo tuo |
| un valore in un intervallo, a colpo d'occhio («18% di assenze, limite 25%», lo spazio occupato, i decibel) | `FluidGauge(valore, intervallo)` (4.0, F8.6): arco, anello da riga o barra a capacità, con le soglie; sul widget `EngineWidgetGauge` |
| una sola cifra con una variazione | **non un grafico**: `FluidMetricTile` ([contenuto-righe-liste.md](contenuto-righe-liste.md)) |
| decine di serie o un asse x continuo con migliaia di punti | **non questi**: campiona **prima** (50.000 record → 30 punti) e passa i punti; l'engine non campiona |
| una fascia sotto la linea (minimo–massimo, P10–P90, un intervallo) | `FluidLineChart(…, bands = listOf(FluidChartBand(lower, upper)))` (FW-08, R36): stessa curva della linea, buchi ai valori non finiti, intera in stampa; senza colore prende quello della prima serie |

## Firma essenziale

```kotlin
FluidDonutChart(entries: List<FluidChartEntry>, modifier, centerValue = null, centerLabel = null,
  whole: Float? = null, sumPolicy = FluidChartSumPolicy.Strict, groupBelow = 0.03f, maxSlices = 8,
  valueText: ((FluidDonutSlice) -> String)? = null, showLegend = true,
  selectedIndex: Int? = null, onSelectedChange: ((Int?) -> Unit)? = null, contentDescription: String? = null, emptyText: String? = null)
FluidChartEntry(label, value: Float, color = Color.Unspecified)

FluidBarChart(groups: List<FluidBarGroup>, series: List<FluidChartSeries>, modifier, stacked = false, horizontal = false,
  valueText: ((Float) -> String)? = null, maxValue: Float? = null, scaleLabel: String? = null, showLegend = series.size > 1,
  height = FluidChartDefaults.PlotHeight, selectedIndex, onSelectedChange, contentDescription, emptyText)
FluidBarGroup(label, values: List<Float>)               // un valore per serie, nell'ordine di series

FluidLineChart(series, points: List<List<Float?>>, xLabels: List<String>, modifier, fill = false, startAtZero = true,
  valueText, scaleLabel, showLegend = series.size > 1, height, selectedIndex, onSelectedChange, contentDescription, emptyText)
FluidChartSeries(label, color = Color.Unspecified)      // Unspecified: dalla palette d'identità, per posizione
FluidChartLegend(items: List<FluidChartLegendItem>, modifier, vertical = false, selectedIndex, onItemClick, accessible = true)
FluidChartLegendItem(label, color, detail = null)       // + overload FluidChartLegend(series, …)

// 4.0, F8.6: in coda a FluidLineChart e FluidBarChart
  scrubbing = true, onScrub: ((IntRange?) -> Unit)? = null, deltaText: ((from: Float, to: Float) -> String)? = null,
  rangeHighlight = FluidChartRangeHighlight.Signed      // 4.0, F8.6b: Signed (come Borsa) | Band (fascia neutra)

FluidGauge(value: Float, range: ClosedFloatingPointRange<Float>, modifier, style = FluidGaugeStyle.Arc,
  label: String? = null, valueText: ((Float) -> String)? = null, minLabel: String? = null, maxLabel: String? = null,
  thresholds: List<FluidGaugeThreshold> = emptyList(), color = Color.Unspecified, size = …)
FluidGauge(value: () -> Float, range, …)                 // lo stesso, col valore letto nel disegno (otto volte al secondo)
FluidGaugeThreshold(value: Float, label: String? = null, color = Color.Unspecified)
FluidGaugeStyle.Arc | Ring | Capacity
// fluidGaugeDescription(…, thresholds, thresholdTexts, …): con thresholdTexts più corta le soglie senza testo dicono il
// loro numero (R2: prima la frase cadeva, e col quadrante del widget cadeva la Home)
```
Altri nomi (4.0, F8.6): `FluidChartTouchDefaults` (le misure dello scrubber), `FluidChartDiagnostics` (contatori e tag delle prove, non per le app), `FluidGaugeDefaults`, `FluidGaugeReading`/`fluidGaugeReading(…)`, `fluidGaugeArcAngles(…)`, `fluidGaugeDescription(…)` (le usa anche il widget), `FluidDataLabels`/`LocalFluidDataLabels` (le parole, con `FluidDataLabels.English`).

Altri nomi: `FluidChartDefaults` (soglie e misure), `FluidDonutSlice`, `FluidDonutLayout`/`fluidDonutLayout(…)` (le stesse fette del grafico, con `sourceIndices`), `FluidDonutProblem`, `FluidChartSumPolicy`, `LocalFluidChartLocale`.

## La ciambella è una promessa: le parti fanno il tutto

**Usala solo per voci disgiunte.** «Arrivi per categoria» (ogni elemento in **una** categoria) è una ciambella; «messaggi per etichetta» (un messaggio ne ha due) **non somma al 100%** e in una ciambella direbbe il falso:
vuole barre separate col denominatore dichiarato.

- **Dati non validi, non disegnati.** Un valore `NaN`/infinito o **negativo** → «dati non validi» (`FluidDonutProblem.NotFinite` / `Negative`, con la posizione colpevole). Nessuna voce o tutte a zero → «nessun dato nel
  periodo» (`Empty`: non è un errore, non si divide per zero).
- **`whole`: il totale dichiarato.** Con `whole` (100 se i valori sono percentuali, 1240 se sono mail) la somma deve tornare entro lo **0,5%**: altrimenti, di serie (`FluidChartSumPolicy.Strict`), il grafico **non si disegna**
  e scrive somma e totale (`SumMismatch`). `FluidChartSumPolicy.Normalize` la sceglie **chi sa che c'è un resto** (arrotondamenti a monte): le quote si calcolano sulla somma e il disegno è pieno al 100%. La scelta è esplicita,
  nel codice di chi chiama, mai una conseguenza silenziosa di un dato sbagliato.
- **Fette minuscole.** Sotto `groupBelow` (3%) le fette confluiscono in «Altro» **se sono almeno due**; oltre `maxSlices` (8: più di otto tinte non si distinguono) restano le maggiori. Con `onSelectedChange` l'indice è quello
  delle fette **disegnate**: `fluidDonutLayout` dà le stesse fette e `sourceIndices` per risalire alle voci di partenza. Il colore di «Altro» è un neutro, portato a 3:1 come gli altri.
- **Selezione.** Un tocco su una fetta (o sulla sua riga di legenda) la evidenzia e scrive nel foro la sua percentuale; un tocco sulla stessa, o fuori, la toglie. Gestita dal grafico e salvata con lo stato della pagina, **oppure
  controllata** da `selectedIndex` + `onSelectedChange` (con `onSelectedChange` la sorgente è `selectedIndex`). Un indice fuori dai dati (la lista è diminuita) vale nessuna selezione. Ogni scelta suona un colpo `Tap`, mai due.
- **Il foro** porta `centerValue` («1.240», il totale) e `centerLabel` sotto. Il valore **si riduce** per entrare nel foro (al 200% «1.240» non ci sta a 34 sp) quanto serve, senza pavimento (R2: prima si fermava a metà e un totale di dieci cifre usciva tagliato): mai a capo (una cifra spezzata è un numero sbagliato), mai tagliato;
  l'etichetta va su due righe.
- **Testo grande.** Al 200% l'anello si assottiglia (0,22 → 0,15 del diametro) e il foro cresce; la legenda va a capo. Tutti i numeri esistono anche come testo nella legenda.
- **Le percentuali scritte sommano esattamente 100** (arrotondate col metodo del resto più grande), e una quota minuscola si scrive «meno dell'1%», **mai 0%**. Numeri e percentuali usano i separatori della lingua
  (`LocalFluidChartLocale`), poche cifre, e dal milione in su la forma compatta.
- `valueText` scrive il valore di una fetta; **stringa vuota** lo nasconde e lascia la sola percentuale (quando il valore **è** già la percentuale).

## Barre: scala, denominatore, pile

- **La scala parte sempre da zero** (è una barra, non una linea) e finisce su un **numero tondo**. Se le barre sono quote di un totale, **dichiaralo**: `maxValue` fissa la fine della scala (1.240 mail: finisce a 1.240, non a
  1.500) e `scaleLabel` lo dice in parole sotto il grafico («% sulle 1.240 mail del periodo») e nella sintesi per TalkBack. **Un valore che supera `maxValue` è un dato sbagliato**: il grafico dice «dati non validi» e non taglia una
  barra («una barra tagliata mente»).
- **Pile** (`stacked`): **solo per serie disgiunte e non negative** (la barra intera è la somma). **Non** per etichette che si sovrappongono. Valori negativi nelle barre affiancate partono da zero verso il basso (o sinistra); in
  una pila sono dati non validi.
- **Etichette e testo grande.** Le etichette delle caselle vanno a capo su due righe e **si diradano** (una ogni `stride`) finché tutte quelle scritte stanno nello spazio che hanno, a capo senza spezzare una parola: al 200% ne restano
  meno, **mai sovrapposte**, e il numero di ogni barra è nella descrizione. Il valore si scrive sulla barra quando c'è posto (in cima, o dentro il segmento di una pila). Le barre orizzontali hanno l'etichetta a sinistra (anche su tre
  righe) e il valore alla fine. **La scala orizzontale sta sulla pista** (R39 · M-176): il minimo (di serie lo `0`) cade all'inizio delle barre e il massimo alla fine della pista, **non** sotto la colonna delle etichette; con valori
  negativi lo `0` si scrive nel punto dove le barre cambiano verso (se c'è posto fra i due estremi). Righe e scala leggono le stesse misure (`HorizontalBarsInset`, `HorizontalBarsGap`, peso 36/64), così non si separano mai.
- **Selezione.** Un tocco su una casella (o sulla sua riga, in orizzontale) la evidenzia e scrive sotto il suo testo completo; il bersaglio è tutta la casella e il tocco fuori la toglie. `selectedIndex` + `onSelectedChange` la
  controllano. La riga sotto il grafico (il testo della scelta, o la `scaleLabel`) è **sempre riservata**: la scelta non sposta la pagina.
- Spessore massimo di una barra verticale: una barra non diventa una lastra con poche voci. Lo spazio fra barre, fette e segmenti è **spazio**, non un bordo: la separazione non dipende dal colore.

## Andamento

- **Dati**: `points[serie][posizione]`, una lista per serie lunga come `xLabels`; **`null` è un buco** (un giorno senza dati). Un buco **spezza la linea**; un punto isolato fra due buchi si disegna come un punto; la descrizione
  dice «nessun dato». I valori devono essere finiti (negativi ammessi: la scala include lo zero e lo mostra). Tutti buchi o nessun punto: «nessun dato nel periodo». Liste di lunghezze diverse: «dati non validi».
  **Il campionamento (50.000 record in 30 punti) lo fa chi chiama, fuori dal disegno.**
- **Asse.** La scala include lo zero (`startAtZero = true`, di serie) e finisce su un numero tondo; con `fill` (area) lo zero è **sempre** incluso, perché l'area è la distanza dallo zero. Spegnere `startAtZero` è una scelta di chi sa
  che un asse che non parte da zero non inganna (un andamento di temperature, non di conteggi). Le etichette di `xLabels` si diradano e vanno a capo senza sovrapporsi, anche al 200%.
- **La curva non inventa picchi.** Fra due punti la linea è una curva **monotona** (`fluidMonotoneTangents`, interna): non supera mai i due valori misurati. Una spline qualunque «rimbalza» e disegna un massimo che i dati non hanno. R39 · M-172 l'ha misurato con una serie «0, 1, 0, 0, 1, 1, 0» e passi diversi sull'asse x (`R39M172CurveGeometryTest`, geometria senza finestra, anche 4.000 casi casuali): la curva di una serie non esce mai dai suoi due valori
  e fra due giorni uguali resta piatta. Quello che può sembrare «sotto lo zero» è lo spessore del tratto (metà tratto attorno alla linea). **Una fascia** (`FluidChartBand`) ha invece due bordi, ciascuno monotono per conto suo, e fra due punti
  i due bordi possono **incrociarsi** (fino a circa il 3% del campo): non è un'uscita dai dati, ma la fascia fa un nodo; da guardare in una prossima passata.
- **Selezione.** Un tocco su un punto (la sua colonna) lo evidenzia e scrive sotto «etichetta – valori»; con TalkBack si esplora punto per punto con «Valore successivo» e «Valore precedente» (vedi «Accessibilità»).

## Da toccare: lo scrubber (4.0, F8.6)

Il riferimento è Swift Charts con `chartXSelection` e le annotazioni, il gesto di Borsa e di Salute («tocca e tieni premuto il grafico con un dito; con due dita la differenza»). File: `FluidChartScrub.kt`.

- **Il gesto.** Sull'andamento e sulle barre verticali il dito che scorre **di lato** (mezzo slop, come lo slider) o che resta **fermo 300 ms** (`FluidChartTouchDefaults.HoldMillis`) prende lo scrubber; il dito che scorre in **verticale**
  lascia scorrere la pagina (l'arbitraggio dello slider, `fluidSliderClaim`); un **tocco breve** sceglie ancora la colonna, come prima. Preso il gesto, il grafico consuma tutto fino al rilascio: la pagina sotto non si muove. Il dito
  che sborda dal grafico resta sull'estremo.
- **Cosa compare.** La linea verticale (1 dp, il `RuleMark` di serie), il punto sulla serie (5 dp con l'alone di 1,5 dp: il punto di Borsa) o la casella evidenziata per le barre, e una **capsula di vetro** dell'engine (`fluidGlass`)
  col valore e l'etichetta. La capsula sta in cima al grafico, centrata sulla linea e **tenuta dentro i bordi**; scende sotto il punto se il punto starebbe sotto di lei. Nasce dal punto e ci torna al rilascio (il viaggio d'oro),
  scivola da un punto all'altro con la molla dei controlli; con «Riduci movimento» compare e va via senza viaggio.
- **Due dita** (4.0, F8.6b, scelta di Alessio del 24 novembre: come Borsa). Nella capsula la differenza con la variazione («+1,5 (+25%)», il meno è quello tipografico) e l'intervallo
  («26 set – 5 dic»). Di serie (`FluidChartRangeHighlight.Signed`) **fuori dall'intervallo linea e area sbiadiscono** (ne resta il 40%, misura sulla guida di Borsa per Mac) e **la differenza, le due linee e i
  due punti sono verdi se si sale e rossi se si scende** (`systemGreen` e `systemRed` delle HIG, portati a 4,5:1 come testo); con più serie ogni differenza ha il suo colore e le linee lo prendono solo se
  vanno tutte nello stesso verso. Lo sbiadito è una maschera `DstOut` sul piano già registrato (`fluidChartRangeFade`): **il piano non si ridisegna**, si rifà solo l'involucro, e si compone fuori schermo
  solo mentre l'intervallo c'è. `FluidChartRangeHighlight.Band` è il ripiego per i grafici in cui salire non è né bene né male (lo spazio occupato): la fascia d'accento, niente verde e rosso, niente
  sbiadito. Un buco a un estremo dice «nessun dato»: la differenza non si inventa, e non ha colore. `deltaText` la scrive a modo dell'app.
- **Nitido sotto il dito** (regola di Alessio, 24 novembre): ciò che muove il dito resta nitido, si sfoca solo ciò che muove l'app da sola. Linea, punto, capsula e sbiadito seguono il dito senza alcuna
  sfocatura di movimento.
- **Aptica.** Un `Tick` per punto nuovo con la rete dei 55 ms dei gesti continui (`FluidSliderNotchGate`, la stessa dello scrubber e dello slider), uno per dito.
- **`onScrub`** dice all'app i punti sotto le dita (`i..i` con un dito, dal più piccolo al più grande con due) e `null` al rilascio: serve per scrivere il valore anche in testata, come Borsa.
- **Costo.** Lo stato dello scrubber è letto **solo** dal suo livello (un `graphicsLayer` suo: linea, fascia, punto) e dalla capsula: il piano del grafico, i tracciati e le etichette non si ricompongono e non si ridisegnano mentre il
  dito scorre; la capsula si ricompone una volta per punto, non per pixel. Il piano è sorgente di vetro della capsula solo mentre la capsula c'è (`rememberGlassBackdrop`, su richiesta). A dito fermo nessuno scrive.
- **Non c'è** sulla ciambella (il dito che gira intorno all'anello litiga con lo scorrimento) né sulle barre orizzontali (stanno in una colonna che scorre, e le righe si toccano già una per una). Niente suono alla «Audio
  Graphs»: TalkBack legge già i valori punto per punto, con le azioni «Valore successivo» e «Valore precedente» del grafico.

## Il quadrante: `FluidGauge` (4.0, F8.6)

Un valore dentro un intervallo, da leggere a colpo d'occhio: `Gauge` di SwiftUI, gli anelli di Attività, il widget Batterie. File: `FluidGauge.kt`.

- **Tre forme.** `Arc`: l'arco grande aperto in basso (242°, l'apertura di 118° misurata sulle HIG «Gauges»; spessore 0,1 del diametro), col numero al centro, l'etichetta sotto e il minimo e il massimo sotto le estremità.
  `Ring`: l'anello chiuso da riga (36 dp di serie, sta in una riga da 44), col numero dentro da 32 dp in su. `Capacity`: la barra (6 dp) con l'etichetta e il valore sopra e gli estremi sotto.
- **Soglie.** `FluidGaugeThreshold(25f, "Limite")`: da quel valore in su l'arco prende il colore della soglia (in dissolvenza; col movimento ridotto subito, come l'arco, R2) e la pista ha un segno; sotto arco e barra le soglie con nome si leggono col valore
  («Limite 25 %»), e quella superata è scritta in grassetto, «oltre: Limite 25 %». Senza colore le intermedie sono l'avviso e l'ultima l'errore del tema: il caso comune è «più alto è peggio»; una soglia buona (la media sopra
  il 6) passa il suo colore. I colori sono portati a 3:1, lo scritto resta a 4,5:1: **il colore non è l'unica informazione**.
- **Mai bugiardo.** Un valore fuori dall'intervallo si ferma all'estremo e il numero resta quello vero; un intervallo vuoto non divide per zero.
- **Movimento.** L'arco insegue il valore con la `.spring()` di serie di SwiftUI (risposta 0,55 s, smorzamento 1: niente rimbalzo, che direbbe un numero falso); la prima volta cresce con l'ingresso dei grafici. Fermo, non ridisegna.
- **Valori veloci.** `FluidGauge(value = { db })`: la lambda si legge nel disegno e nel numero, mai in chi chiama (otto valori al secondo ridisegnano l'arco, non la pagina; provato).
- **TalkBack.** Un nodo: `label` come nome, l'intervallo (`ProgressBarRangeInfo`) e la frase dai dati, «18 %, da 0 a 100 %. Limite 25 %.» (`fluidGaugeDescription`).
- **Il numero scorre** (F8.1b, `GaugeNumber` in `FluidGauge.kt`): solo le cifre cambiate, nel verso del cambio, sfocate in viaggio (`FluidNumericText`). Con la lambda dei valori fitti (i decibel, otto volte al secondo) cambia di colpo: sotto 300 ms fra due cambi `FluidNumericText` non scorre, quindi niente tremolio. Il quadrante non si tocca col dito, ma un cursore può guidarlo: **mentre il dito trascina un `FluidSlider` (o un intervallo, un righello, una ruota) il numero cambia di colpo, nitido**, anche trascinando piano, e così per tutta l'inerzia di una ruota o di un righello lanciati, posa compresa (la regola «ciò che muove il dito resta nitido»); torna a scorrere ciò che cambia l'app da sola.
- **Sul widget** c'è `EngineWidgetGauge` (`engine-widget`, [../widget.md](../widget.md)): stessa lettura, stesse forme e stessa frase.

## Legenda

Un campione di colore, il nome e (se c'è) il `detail` (di solito valore e percentuale) per voce. **Ha anche il testo perché il colore da solo non basta a chi non distingue le tinte**: è la seconda via per capire quale voce è
quale, e con `onItemClick` è un bersaglio da 48 dp per le fette sottili che il dito non prenderebbe. `vertical = true`: una voce per riga e il dettaglio a destra (le ripartizioni); altrimenti in fila con a capo (le serie
di un andamento). **`accessible = false`** la nasconde a TalkBack, da usare quando il grafico espone già le stesse voci una per una (altrimenti ogni voce si ascolterebbe due volte); resta toccabile.

## Accessibilità: il testo è generato dai dati

**Un grafico è un solo punto di sosta per TalkBack** (R39 · M-177): un nodo con **la sintesi** (nome, quante voci, minimo e massimo, ultimo valore; per la ciambella la più grande, la più piccola e il totale). I dati si esplorano **uno alla volta**
con le azioni personalizzate **«Valore successivo» e «Valore precedente»** (l'azione si offre solo dove c'è un dato da raggiungere: senza scelta si parte dal primo o dall'ultimo); ogni azione sposta la selezione, scrive la frase
della voce sotto il grafico e la annuncia come stato del nodo. Il dito non cambia: un tocco sceglie la voce, come prima. Le voci restano anche come nodi propri nell'albero **non unito** (per i test), ma TalkBack non le vede come fermate: un
grafico non costa più di una fermata (prima erano 30, una per giorno). Le voci dei dati **non** dicono più «selezionato / non selezionato» come un interruttore: lo stato «selezionato» compare solo sulla voce scelta (`stateDescription`), mai «[unchecked]».
La legenda che accende e spegne una serie (`onItemClick`) resta **un interruttore per voce** con il suo stato vero. Il testo è **generato dai dati** (non scritto dall'app) e usa i valori **scritti a schermo**, nella lingua
di `LocalFluidChartLocale` (di serie la lingua del telefono: un'app con una lingua sua diversa dal sistema la mette lì, insieme a `LocalFluidLabels`, così frasi e cifre sono della stessa lingua).

- Ciambella: «Arrivi per categoria. Ripartizione in 3 parti. La più grande: Principale, 62%. La più piccola: Social, 17%. Totale: 100.» e per fetta «Principale: 620 (62%)». Il `contentDescription` (di cosa parla il grafico) viene **prima** della sintesi.
  Il totale non si ripete se l'app lo scrive già nel foro (`centerValue`).
- Barre: tipo, numero di voci, serie, valore più alto, **più basso** (dalla seconda casella), **ultimo valore**, scala dichiarata, e una frase per casella con i valori di **tutte** le serie.
- Andamento: punti, prima e ultima etichetta, serie, minimo e massimo, **ultimo valore** (l'ultimo punto che ha un dato: un buco in fondo non lo è) e una frase per punto con i valori di tutte le serie (un buco dice «nessun dato»).
- Le parole nuove sono **`FluidChartStrings`** (non `FluidLabels`): «Valore successivo», «Valore precedente», «Il valore più basso», «Ultimo valore», «La più piccola», «Totale». `FluidChartStrings()` è l'italiano, `english()` l'inglese, `of(language)` quelle di una
  lingua; di serie seguono la lingua dei grafici (`LocalFluidChartLocale`), un'app con parole sue le dà con **`LocalFluidChartStrings`**. I segnaposto (`%1$s`) restano nelle frasi.
- Stati: `FluidChartSkeleton` dice «caricamento» **una volta sola** (`FluidLabels.chartLoading`); il vuoto è `FluidLabels.chartNoData`. Le parole sono `FluidLabels` (italiano di serie, inglese in `FluidLabels.english()`).

## Colori: portati a 3:1

I colori delle serie sono quelli dati dall'app o, dove mancano, dalla **palette d'identità** (`FluidIdentityColors`, [contenuto-testo-e-media.md](contenuto-testo-e-media.md)) **per posizione**: la prima serie parte dal blu e le altre
si distribuiscono a passo uguale lungo il cerchio cromatico (due serie: blu e arancio; tre: blu, viola e verde); da dodici serie in poi la palette gira (raggruppa in «Altro»). **Non è un contratto di stabilità**, a differenza di
`FluidIdentityColors.indexFor`: dice solo «tinte lontane fra loro». Chi vuole che «Promozioni» sia sempre dello stesso colore **passa il colore**.

Qualunque colore (della palette o dell'app) è portato **del minimo che serve** a staccarsi a **3:1** da tutte le superfici su cui può stare: pagina, card a due livelli e pellicola del vetro (un grafico può stare su una card
di vetro). Per i colori della palette non cambia niente (provato su tutta la palette nei due temi); il ritocco serve ai colori dell'app. Il **testo secondario** (assi, didascalie) è `onSurfaceVariant` portato verso `onSurface`
fino a 4,5:1 su tutte le superfici (sul vetro scuro il grigio del tema fa meno di 4:1). **Il colore non è mai l'unica informazione**: legenda con testo, valori scritti, fette separate da spazio.

## Movimento

L'ingresso (le fette, le barre e la linea crescono da zero) accade **una volta sola per grafico, ed è salvato**: un grafico in una lista che esce e rientra non ricresce. **Col movimento ridotto il grafico nasce già intero**, senza
un solo fotogramma di crescita. L'evidenza di una voce scelta cresce e torna con `FluidMotion.chartSelect` (di colpo col movimento ridotto). Tutto passa da `LocalFluidMotionPolicy`.

## Trappole

- **Etichette sovrapposte in una ciambella.** È l'errore classico: sommano oltre il 100% e le fette sono false. Barre separate con `maxValue`, o `whole` con `Strict` (che lo segnala).
- **`Normalize` per far sparire un errore.** Non è il rimedio per dati sbagliati: nasconde che la somma non tornava. Va scelto solo da chi **sa** perché c'è un resto.
- **Un asse che non parte da zero** in un grafico a barre non esiste, in un andamento è una scelta dichiarata.
- **Campionare dentro il composable.** 50.000 record in un `points` bloccano il thread: riduci prima, il grafico disegna ciò che riceve.
- **`valueText` con il formato dell'app e non della lingua**: usa il `locale` dell'app (`LocalFluidChartLocale`) se vuoi cifre e frasi coerenti.
- **`accessible = false` sulla legenda senza che il grafico dica le voci**: nessuno le legge più.
- **Il grafico non sa cosa è «una mail»**: titolo e descrizione (`contentDescription`) sono dell'app.
- Dentro un `FluidScreen` il grafico prende la larghezza che riceve; la ciambella ha un lato massimo (`FluidChartDefaults`) e resta al centro: non crescere oltre.

## Cosa è verificato dai test

- **`FluidChartMathTest`** (`engine-ui`, JVM, 54): le scale tonde che partono da zero e coprono i dati (anche a zero, negativi, enormi, e cinquecento casi casuali), la scala fissata dal denominatore, il budget di tacche che si riduce col testo,
  il diradamento minimo delle etichette; le quote che sommano uno, vuoto e tutto zero (non un errore), negativi e non finiti con la posizione, il totale dichiarato e le due politiche, «Altro» con almeno due fette minuscole e il tetto di otto,
  una fetta sola e un valore enorme fra minuscoli; le percentuali che sommano 100, «meno dell'1%», i separatori per lingua e i numeri grandi; gli angoli che chiudono il cerchio con lo spazio fra le fette, il tocco su una fetta (gli spazi sono
  di un vicino, il foro e il fuori di nessuno), l'anello che si assottiglia col testo, l'ingresso intero con movimento ridotto; le barre (centrate, mai più spesse del massimo, le pile da zero, la scala di una pila, il denominatore e il valore
  sopra, i dati sbagliati), il buco che spezza la linea e la curva monotona; i colori di serie e **tutta la palette a 3:1 su ogni superficie nei due temi**, cinquecento colori casuali portati del minimo, il testo degli assi a 4,5:1.
- **`FluidChartsTest`** (`sample`, Robolectric, 30): ciambella letta come sintesi (in italiano e inglese) con una fetta per nodo nell'albero non unito, e nessuna fermata per fetta nell'albero di TalkBack, percentuali che sommano cento, la selezione con TalkBack, col tocco e dalla legenda (riga da 48 dp), controllata o no,
  vuoto e tutto zero nelle due lingue, il valore negativo e il totale mancato (con `Normalize` si disegna), «Altro», barre orizzontali col denominatore, valore sopra il denominatore «non valido» e non tagliato, pile, negativi ed enormi,
  l'andamento con buchi e due serie, le etichette dell'asse che si diradano a 200%, ciambella e barre che **crescono in altezza** a 200% invece di tagliare, il movimento ridotto, il tema scuro, la demo.
- **`F8p6ChartTouchMathTest`** (`engine-ui`, JVM, 4.0 F8.6): la colonna sotto il dito (e l'estremo fuori dall'area), l'intervallo di due dita, cosa scrive la capsula (valore, buco, differenza con la percentuale, più serie), il meno
  tipografico, una tacca per punto nuovo con la rete dei 55 ms; il quadrante (frazione, estremi, soglia superata, intervallo vuoto, non finito), gli angoli dell'arco, la frase per TalkBack, i colori delle soglie.
- **`F8p6bRangeSignTest`** (`engine-ui`, JVM, 4.0 F8.6b): il segno di ogni differenza e di tutto l'intervallo (anche con più serie e coi buchi), la capsula a pezzi col segno, il verde e il rosso a 4,5:1 su ogni superficie nei due temi.
- **`F8p6bDueDitaUiTest`** (`sample`, Robolectric, dito vero e pixel veri con PixelCopy): fuori dall'intervallo l'inchiostro scende sotto il 70%, dentro resta; la differenza verde se si sale e rossa se si scende, la linea
  verticale verde nei pixel; **il piano non si ricompone e non si ridisegna** mentre le due dita si allargano (`plotDraws` = 0), si ridisegna solo il livello dello scrubber; con `Band` la fascia senza sbiadito e
  senza colore; i fermi in chiaro e in scuro per la tavola contro Borsa.
- **`F8p6ChartsUiTest`** (`sample`, Robolectric, dito vero e vetro vero): lo scrubber preso di lato e col dito fermo, sul punto giusto, una tacca per punto, la capsula dentro il grafico sul primo e sull'ultimo punto, la linea nei
  pixel, due dita con la differenza e l'intervallo, il dito in verticale che fa scorrere la pagina e il tocco che sceglie ancora, **il piano mai ricomposto** sotto il dito e nessuna scrittura a riposo, «Riduci movimento», le barre; il
  quadrante col suo nodo (valore, intervallo, soglia, soglia superata), la lambda che non ricompone chi chiama, anello e barra.
- **R39 · R39-S** (prove nuove):
  - **`R39M172CurveGeometryTest`** (`engine-ui`, JVM, 7): le cubiche come le fa `lineArt`, serie «0, 1, 0, 0, 1, 1, 0» con passi uguali e diversi, 4.000 casi casuali, il piatto fra giorni uguali, ogni tratto monotono, i due bordi di una fascia ciascuno fra i suoi valori.
  - **`R39M175PlaceholderColorTest`** (`engine-ui`, JVM, 7): il segnaposto a 4,5:1 su ogni coppia di grigi (pozzo, pagina) con ogni testo secondario, uguale se ci arriva già, il pozzo velato letto sulla pagina, il pozzo scuro in gruppo che non è più chiaro della pellicola.
  - **`R39M175FieldOnGlassTest`** (`sample`, Robolectric, PixelCopy, 4): il campo vero in gruppo sul vetro e fuori, chiaro e scuro: colore del pozzo e contrasto del segnaposto sui pixel (scuro in gruppo 7,08:1, chiaro in gruppo 4,65:1, fuori chiaro 4,61:1, fuori scuro 4,89:1).
  - **`R39M176HorizontalScaleTest`** (`sample`, Robolectric, 2): lo `0` della scala sta dove cominciano le barre (284 px), il massimo dove finisce la pista; con valori negativi lo zero in mezzo sta dove le barre cambiano verso.
  - **`R39M177ChartA11yTest`** (`sample`, Robolectric, 11): fermate per TalkBack (1 per grafico, mai più di 12), riassunto esatto in italiano e inglese di andamento, barre verticali e orizzontali e ciambella, le azioni che spostano la selezione e ne annunciano la voce, il tocco col dito, nessun `Selected` né `ToggleableState` sui segni di dato, la legenda con una fermata per voce e lo stato vero.
  - **`R39M177ChartWordsTest`** (`engine-ui`, JVM, 21): lo spostamento della selezione e i bordi, le frasi in più dei riassunti, i segnaposto uguali in italiano e inglese.
  - **`R39SChartsFieldSignaturesTest`** (`engine-ui`, JVM, 3): ogni firma pubblica di `FluidCharts.kt`, `FluidChartMath.kt`, `FluidChartScrub.kt` e `FluidTextField.kt` di `2f13ea06d` esiste ancora identica (riflessione).
- **`EngineWidgetGaugeTest`** (`engine-widget`, Robolectric + `glance-appwidget-testing`): Glance compone anello, arco e barra col numero e la frase; le maschere si disegnano davvero (pista, valore fino alla frazione, segni).
- **Non provato da test**: l'aspetto vero (la curva, le ombre, il vetro sotto un grafico, l'incavo del campo in scuro) e TalkBack su un telefono (se la voce scelta si annuncia davvero dopo ogni azione).

## Dove guardare

| file | cosa c'è |
|---|---|
| `engine-ui/.../ui/fluid/FluidCharts.kt` | i quattro componenti, i riquadri di stato, la legenda, le descrizioni generate, i colori e il movimento, `FluidChartDefaults`, `LocalFluidChartLocale` |
| `engine-ui/.../ui/fluid/FluidChartMath.kt` | i dati (`FluidChartEntry`, `FluidDonutSlice`, `FluidDonutLayout`, `FluidChartSumPolicy`), la validazione, le scale, il diradamento, le tangenti: tutto puro |
| `engine-ui/.../ui/fluid/FluidChartScrub.kt` | lo scrubber: il gesto, il suo livello, la capsula di vetro, `FluidChartTouchDefaults`, `FluidChartDiagnostics` |
| `engine-ui/.../ui/fluid/FluidGauge.kt` | il quadrante: `FluidGauge`, le soglie, la lettura pura, `FluidGaugeDefaults` |
| `sample/.../novita/F8p6Scenes.kt` | le scene di «Elementi nuovi»: voti di ClasseViva, spazio di MyCloud, ascolto di Fluidify, assenze, spazio e decibel |
| `sample/.../catalog/ChartsDemo.kt` | il call-site vero: ciambella, barre (anche impilate e orizzontali), andamento, stati, chiaro/scuro, testo grande, movimento ridotto |
