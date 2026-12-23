# La sabbia, per OP1

Tutto quello che serve a OP1 per usare la sabbia, senza leggere altro. Misure del 23/12/2026 sul Galaxy Tab S9 (2560×1600, 120 Hz, scheda
grafica fino a 719 MHz), giro pulito. Scritto da OP5.

## 1. Il verdetto

- **Tre quarti di risoluzione è la resa di serie sul tablet: sì.** Tutte le scene stanno sotto i 4 ms. La resa piena no: «8 comando» ne vuole almeno 5.
- **Una goccia di vetro sopra: sì.** Costa circa 0,6–0,8 ms. In 4.804 fotogrammi se n'è perso uno, per un intoppo del filo principale (8,3 ms), non
  della scheda grafica.
- **Non è ancora provato il tuo vetro-guida.** Il banco aveva **una** goccia `FluidGlass.Clear`, grande al massimo mezzo schermo: non otto pezzi, non i
  ponti, non un secondo vetro. La prova della sezione 5 tocca a te, appena il guscio gira.
- **La scena da tenere d'occhio è «8 comando»:** con la goccia la stima arriva a 4,0 ms, giusto sulla soglia, e con la goccia non è stata misurata.

## 2. Quanto costa ogni scena

Millisecondi di scheda grafica per fotogramma, a tre quarti, alla velocità massima. Le soglie: **4** mentre il vetro si muove, **5** durante un fronte.
«Al peggio» è la lettura più sfavorevole. «Con la goccia» è la sabbia più 0,8, tranne dove è scritto *misurato*.

| scena | sabbia | al peggio | con la goccia, fino a | soglia |
|---|---|---|---|---|
| 1 titolo | 1,9–2,0 | 2,5 | 3,4 *misurato* | 4 |
| 2 sole | 2,0–2,1 | 2,7 | 2,9 | 4 |
| 3 ombra | 1,6–2,2 | 2,3 | 3,0 | 4 |
| 4 gocce | 1,8–2,4 | 2,5 | 3,2 | 4 |
| 6 lancio | 1,8–2,4 | 2,5 | 3,2 | 4 |
| 7 luoghi | 2,9–3,0 | 3,3 | 3,8 | 4 |
| 7 luogo aperto | 2,2–2,7 | 2,8 | 3,5 | 4 |
| **8 comando** | 2,8–3,2 | 3,3 | **4,0** | 4 |
| 8 si raccoglie | circa 3 (*) | 3,6 | 3,8–3,9 *misurato* | 4 |
| 7 si entra | circa 3 (*) | 3,6 | 4,1–4,2 *misurato* | 5 |
| fronte 1>2 | 2,5–2,7 | 3,2 | 3,5 | 5 |
| fronte 5>6 | 2,4–2,5 | 3,1 | 4,0 *misurato* | 5 |

- *Misurato* vuol dire un tetto: il lavoro vero sta sotto. A velocità bassa il riporto può restare corto di un 15%.
- (*) I due passi di misura non combaciano, per 0,2 ms. Il numero serve per decidere, non come misura precisa: anche al peggio sta sotto la soglia.
- «5 disegno», «9 fine» e gli altri fronti non hanno avuto la prova di carico. Dalle corse normali sono fra 2,1 e 2,7: indicativo.
- **Calore:** «7 si entra» per 5 minuti, senza goccia: 120 fotogrammi al secondo, stato termico sempre 0, velocità ferma a circa 300 MHz.
- **Non serve alleggerire niente.** Se un giorno servisse, la prima leva sono cinque ombre invece di nove (circa mezzo millisecondo a resa piena, meno
  a tre quarti). Cambia un aspetto già approvato: prima si chiede.

## 3. Come si usa

```kotlin
val world = remember(density, largeText) {
  SandWorld(density, largeText, context.assets, pace = SandPace({ display.refreshRate }, known = sceltaSalvata, onDecision = ::salva))
}
```

1. **La risoluzione non la scegli tu.** Non passare `options`: la sabbia usa piena fino a 3,2 milioni di pixel e tre quarti oltre. Con `options` anche
   `SandPace` smette di valere.
2. `SandPace` serve ai dispositivi lenti: guarda un secondo di movimento, sceglie una volta sola fra piena, tre quarti e metà, e la sabbia cambia al
   fronte dopo. Salva la scelta (`onDecision`) e ridagliela (`known`); dimenticala quando cambia la versione dell'app o di Android.
3. **Prepara prima.** `world.prepare(step, size)` per il primo passo **prima del primo fotogramma**, poi per il successivo appena un passo è fermo. Dopo un
   `prepare` la sabbia chiede da sola qualche fotogramma, uno per programma: è voluto. Aspetta che finiscano prima di contare i fotogrammi da ferma.
4. **Disegna nella fase di disegno:** `with(world) { draw(from, to, front, input) }` dentro `drawBehind`, su **un solo** nodo grande quanto la finestra, con
   `glassBackdropSource` prima. `input` si legge lì dentro, mai in composizione.
5. **Vetro e sabbia leggono la stessa posizione nello stesso fotogramma:** il vetro si sposta con `offset { }`, la sabbia riceve la stessa `Stone`.
   Tutto in pixel della finestra.
6. Pista, cifre, duna e titolo si chiedono a `world.layout(size)`, che risponde in dp della sabbia: moltiplica per `pxPerDp` (sul tablet in piedi vale 1,3
   volte la densità). Non ricalcolarli.
7. A fronte finito passa `front = null`. Un luogo aperto a tutto schermo deve coprire davvero la finestra: sotto, la sabbia non si disegna.
8. Il tuo `contract/` deve avere i tipi della sezione 4.3 del piano, compresi `PlaceFrame`, `PlaceView`, `PlaceVeil` e `scroll`: la sabbia compila contro quelli.

## 4. I fotogrammi da ferma

La sabbia da sola ne fa **zero**, in tutte le scene. Con la goccia ne resta una coda, che finisce da sé: l'ultimo è arrivato **433 ms** dopo lo stop, poi zero
fino alla fine della finestra (2,3 s). Sono uno dietro l'altro, non sparsi: è il vetro che si assesta, non un ridisegno che continua. I tempi tornano con
quelli dell'engine (la lettura dello sfondo dopo il movimento, poi 300 ms per raggiungerla), ma la causa non è dimostrata.

- **Non correggere niente** e non toccare l'engine.
- Nelle tue prove comincia a contare **1 secondo dopo lo stop** e chiedi zero nei 2 secondi dopo. Non subito e non a 300 ms.
- Se c'è un vetro **grande** che si scurisce, l'engine ci mette 1,5 s: lì comincia a contare dopo 2 secondi.
- Se dopo quel tempo arriva ancora un fotogramma, è un difetto vero: di solito uno stato riscritto a ogni fotogramma, o un'animazione che non si ferma.

## 5. La prova che tocca a te

Col vetro-guida vero, APK `bench`, Tab S9 sdraiato a schermo intero, trasmissione dello schermo spenta, tablet fresco. Scene: **8 comando**, 7 si entra,
8 si raccoglie, un fronte. Mentre il vetro si muove, dieci secondi per scena:

1. fotogrammi persi: zero, a 120 al secondo;
2. la velocità, dieci volte al secondo: `adb shell cat /sys/class/kgsl/kgsl-3d0/devfreq/cur_freq`.

Se non si perdono fotogrammi, `MHz medi / 719 × 8,33` è un tetto del lavoro di tutto lo schermo, vetro compreso. **Sotto 345 MHz di media stai entro 4 ms, sotto
430 entro 5.** Sopra non vuol dire che sfori: vuol dire che serve la prova di carico, e la chiedi.

**Non guardare `GPU_DURATION`** (né «GPU» in `gfxinfo`): conta anche l'attesa in coda. Nella prova del calore segnava 15,5 ms con zero problemi.
Con la goccia un fotogramma impiega circa 13 ms dal via allo schermo, e in un giro su tre dell'entrata 21: non è un fotogramma perso, ma se la goccia
sembra in ritardo sul dito si guarda lì.

## 6. Che cosa resta da misurare su un telefono medio

Nessuno l'ha ancora fatto. Serve un telefono di fascia media, a 90 o 120 Hz, Android 13 o più.

| che cosa | perché | come |
|---|---|---|
| fotogrammi persi a piena e a tre quarti | dice se il telefono regge | banco, `--es misura dispositivo` |
| **la scelta di `SandPace`** | provata solo con numeri finti; **il banco non la usa** | nell'app vera, primo avvio e secondo |
| **la metà risoluzione** | mai misurata, e mai guardata accanto alla piena | nell'app vera, con `known = .5f`; la guarda Alessio |
| cinque minuti con la goccia | il calore è stato provato solo sul tablet e senza goccia | nell'app vera |
| il primo avvio | gli shader si compilano lì; sul Tab il fotogramma più lungo è stato 55 ms, nel mezzo secondo di avvio | app appena installata |

- Se la scheda grafica non è Adreno, la velocità non si legge da quel percorso: valgono solo i fotogrammi persi.
- **Android 12 o meno** usa immagini pronte, viste solo sul PC: basta un telefono vecchio, per guardarle.
- **S25:** misurato il 22/12 col banco vecchio, con tetti fra 1,1 e 2,9 ms a resa piena. Va rifatto con quello nuovo prima dell'uscita.

## 7. Per chi integra: il banco è usa e getta

`:fluid-glass-sabbia` (cartella `fluid-glass/prova-sabbia/`) è ancora nel ramo `fg4/op5-sabbia`. **Non deve entrare nell'app.**

- **Da buttare, cinque commit:** `d0bbf02fe`, `adaa7c022`, `22a5004fb`, `306d8b438`, `15e5ce9de`. Toccano solo il banco e quattro righe di `settings.gradle`.
- **Da tenere:** tutti gli altri del ramo. La sabbia sta in `fluid-glass/src/main/`, e nessun commit la mescola col banco.
- **Prima di cancellare la cartella** salva due cose che stanno lì dentro:
  - `strumenti/` (il lettore delle misure e lo script che rifà le immagini di Android 12): va fuori dal banco, per esempio in `fluid-glass/tools/sabbia/` (cartella di OP3: avvisarlo);
  - le prove della sabbia in `SabbiaTest.kt`: **14 su 16** provano la sabbia vera e vanno nelle prove di `:fluid-glass`. Le ultime due
    (`ilGiroDelDispositivoStaNeiDodiciMinuti`, `ilRiassuntoContaFotogrammiVeri`) sono del banco.
- Il `contract/Contracts.kt` del banco è una copia di comodo: vale quello di OP1.
- L'APK di misura, per rifare i giri senza compilare: `D:\fluid-engine-archivio\fluid-glass-4\op5-sabbia\fluid-glass-sabbia-bench-2.apk`.
- **Tenere il banco finché** non sono fatte la prova della sezione 5 e quella sul telefono medio. Poi via.
