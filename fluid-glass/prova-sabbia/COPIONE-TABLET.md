# La sessione sul Tab S9

Serve a rispondere a una domanda: quanto pesa la sabbia. Circa 35 minuti da sola, più 6 per il calore: nessuno tocca il tablet mentre misura.

`S=<seriale>`, `P=dev.antigravity.fluidglass.sabbia`, `OUT=<cartella dei risultati>`.

## Prima

1. Tablet in carica da almeno mezz'ora fermo, non caldo; luminosità a metà; «Non disturbare» acceso a tempo; risparmio energetico spento;
   fluidità dello schermo «Adattiva». Le ultime tre le controlla o le mette Alessio a mano.
2. Spazio desktop spento: `adb -s $S shell dumpsys activity service SystemUIService WMShell | grep inDesktopWindowing` deve dire `false`.
3. `adb -s $S install <apk bench>`

## Misure

**Un avvio solo** fa i giri 0, 1, 1 bis, 2, 3 e 4, con due minuti di schermo acceso e nero prima di ogni giro:

`adb -s $S shell am start -S -W -n $P/.SabbiaActivity --es misura sessione`

| giro | nome nel file | durata | che cosa risponde |
|---|---|---|---|
| 0 | `prova` | 20 s | il banco misura davvero: due righe senza «NON MISURATO» |
| 1 | `base` | 3 min | il numero del piano: 4 ms col vetro, 5 ms col fronte |
| 1 bis | `base bis` | 3 min | se le due mediane distano più di 0,3 ms il tablet non era in quiete |
| 2 | `telefono` | 3 min | la stima dell'S25: 1080×2340 pixel, il tablet gira in piedi da solo |
| 3 | `vetro` | 3 min | quanto resta con una goccia vera dell'engine sopra |
| 4 | otto rese | 11 min | quanto fa risparmiare ogni interruttore. `proposta` è cinque ombre, solo il riquadro e tre quarti di risoluzione insieme |

**Il giro 5 a parte**, dopo aver letto i primi risultati, con la scena più pesante (il nome è quello della colonna `caso`):

`adb -s $S shell am start -S -W -n $P/.SabbiaActivity --ei calore 5 --es scena '2\ sole'`

**È finito** quando esiste il file, che dice il nome dei risultati (all'avvio quello vecchio sparisce); nel log c'è la stessa riga:

`adb -s $S shell cat /sdcard/Android/data/$P/files/misure/FINE.txt` · `adb -s $S logcat -d -s SabbiaMisura | tail -1`

**Se il tablet non può uscire dallo spazio desktop:** si allarga la finestra a tutto schermo e si aggiunge `--ez finestraPiena true`. Misura solo se
la finestra è grande esattamente quanto lo schermo, e nella colonna `nota` scrive «FINESTRA PIENA». Lì il tablet non gira da solo: il giro
`telefono` può uscire «NON MISURATO». Se serve, un giro si lancia anche da solo: `--es misura telefono`.

La velocità della scheda grafica, che Android abbassa quando il lavoro è poco, si legge con `campiona_gpu.sh`
(`devfreq/cur_freq`; `gpuclk` non si legge). Il banco prova a leggerla anche da solo, e nel file scrive se ci riesce.

Per finire, dieci minuti con Alessio: si apre dall'icona, cursore «Pagina a sinistra, nostra a destra» a metà, i nove passi uno per uno; poi
«Fronte dal passo prima» avanti e indietro.

## Che cosa si raccoglie

`adb -s $S pull /sdcard/Android/data/$P/files/misure $OUT`

- `sabbia-<ora>.csv`: una riga per scena, con finestra, pixel e frequenza vera dello schermo. **Prima di leggere i tempi** si guardano
  `hz_veri` (deve stare vicino a 120), `nota` (vuota, o «FINESTRA PIENA» se si è chiesto) e `fermi` (zero).
- `sabbia-<ora>-fotogrammi.csv`: ogni fotogramma, per rifare i conti.

## Come si legge

- **`gpu_*` non e' il lavoro della scheda grafica.** E' `GPU_DURATION`, che comprende l'attesa di un fotogramma fermo in coda: puo' valere un
  periodo intero (8,3 ms) e restare per secondi. Il 22/12 la stessa scena ha dato 9,6 e 15,4 ms in due giri. Non si confronta con i 4 ms.
- **Il lavoro vero** si legge con `python strumenti/leggi_misure.py carico <...-carico.csv> <...-velocita.txt> 719`, che da' un fondo e un tetto. La colonna
  `lavoro_ms` non si usa: da' per scontata la velocita' massima, che sotto carico la scheda non tiene.
- **Prima di ogni giro:** trasmissione dello schermo spenta e ricontrollata a meta' e alla fine, `stato_prima` a 0 e `margine_prima` sotto 0,45. La prova di
  carico scalda: il 23/12 in quattro minuti e mezzo ha portato lo stato termico a 2.
- **La fluidita'** e' la colonna `saltati`: fotogrammi persi davvero.
- `python strumenti/leggi_misure.py <csv> <velocita> 719` da' un tetto del lavoro anche alle corse normali.
- `avvio_massimo` e' il fotogramma piu' lungo del primo mezzo secondo: se supera 16 ms qualcosa si e' compilato in vista.
- «NON MISURATO» dice perche': finestra, schermo in piedi, qualcosa davanti.

## Un lancio per dispositivo: nove minuti, uguale su Tab S9 e S25

Dice il lavoro vero di ogni scena, piena e a tre quarti, quello delle tre scorciatoie rimaste, e se le correzioni di entrata e raccolta hanno
tolto i fotogrammi persi. Il tablet si misura sdraiato e il telefono in piedi: l'app gira lo schermo da sola. Deve restare in vista: chiudere la sessione di agent-device la chiuderebbe.

1. Prima si avvia il campionatore: `./campiona_gpu.sh $S velocita-<dispositivo>.txt 700`
2. Poi l'app: `adb -s $S shell am start -S -W -n $P/.SabbiaActivity --es misura dispositivo`
3. Finito quando c'e' `FINE.txt`. Con `--ei calore 3` in coda si aggiungono tre minuti di una scena sola: in tutto dodici.

| che cosa | casi | durata |
|---|---|---|
| `carico piena`, `carico tre quarti` | dodici scene. Quante volte ripeterle lo trova da solo | 2 min e mezzo |
| `carico cinque ombre`, `un terzo`, `un rumore` | quattro scene | 1 min e mezzo |
| `piena`: titolo, 5>6, entrata e raccolta tre volte | otto | 1 min |
| `tre quarti`: tutte le scene | venti | 2 min e 40 |
| `tre quarti e goccia`: come `piena`, col vetro vero sopra | otto | 1 min |

**Va bene se**, a tre quarti sul tablet e a risoluzione piena sul telefono: il tetto sta sotto 4 in ogni scena e sotto 5 nei fronti, zero `saltati` in entrata e raccolta anche con la goccia.

## Alla fine

`adb -s $S uninstall $P` toglie app e risultati dal tablet. «Non disturbare», luminosità e tempo di spegnimento tornano com'erano. L'app
non cambia impostazioni del tablet e non chiede permessi a nessuno: nel manifest c'è solo `VIBRATE`, che porta l'engine.
