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

Se si può leggere, durante i giri 1 e 5 si annota anche la velocità della scheda grafica, che Android abbassa quando il lavoro è poco:
`adb -s $S shell cat /sys/class/kgsl/kgsl-3d0/gpuclk`, una volta al secondo. Se risponde «Permission denied» si salta e si scrive.

Per finire, dieci minuti con Alessio: si apre dall'icona, cursore «Pagina a sinistra, nostra a destra» a metà, i nove passi uno per uno; poi
«Fronte dal passo prima» avanti e indietro.

## Che cosa si raccoglie

`adb -s $S pull /sdcard/Android/data/$P/files/misure $OUT`

- `sabbia-<ora>.csv`: una riga per scena, con finestra, pixel e frequenza vera dello schermo. **Prima di leggere i tempi** si guardano
  `hz_veri` (deve stare vicino a 120), `nota` (vuota, o «FINESTRA PIENA» se si è chiesto) e `fermi` (zero).
- `sabbia-<ora>-fotogrammi.csv`: ogni fotogramma, per rifare i conti.

## Come si legge

- `gpu_*` è `GPU_DURATION` di Android. Comprende il riporto sullo schermo: la riga `vuoto` dice quanto costa un fotogramma quasi senza lavoro.
- Il tempo dipende anche dalla velocità della scheda grafica. Con poco lavoro Android la rallenta, e una scena leggera può sembrare più
  lenta del vero: per confrontare due rese conta la differenza dalla stessa scena, non il valore da solo.
- `avvio_massimo` è il fotogramma più lungo del primo mezzo secondo: se supera 16 ms qualcosa si è compilato in vista.
- «NON MISURATO» dice perché: finestra, schermo in piedi, qualcosa davanti.

## Alla fine

`adb -s $S uninstall $P` toglie app e risultati dal tablet. «Non disturbare», luminosità e tempo di spegnimento tornano com'erano. L'app
non cambia impostazioni del tablet e non chiede permessi a nessuno: nel manifest c'è solo `VIBRATE`, che porta l'engine.
