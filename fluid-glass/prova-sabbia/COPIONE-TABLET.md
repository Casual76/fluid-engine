# La sessione sul Tab S9

Serve a rispondere a una domanda: quanto pesa la sabbia. Circa 25 minuti, da soli: nessuno tocca il tablet mentre misura.

`S=<seriale>`, `P=dev.antigravity.fluidglass.sabbia`, `OUT=<cartella dei risultati>`.

## Prima

1. Tablet in carica da almeno mezz'ora fermo, non caldo; luminosità a metà; «Non disturbare» acceso a tempo; risparmio energetico spento;
   fluidità dello schermo «Adattiva». Le ultime tre le controlla o le mette Alessio a mano.
2. Spazio desktop spento: `adb -s $S shell dumpsys activity service SystemUIService WMShell | grep inDesktopWindowing` deve dire `false`.
3. `adb -s $S install <apk bench>`

## Misure

| | comando | durata | che cosa risponde |
|---|---|---|---|
| 0 | `adb -s $S shell am start -S -W -n $P/.SabbiaActivity --es misura prova` | 30 s | il banco misura davvero: due righe senza «NON MISURATO» |
| 1 | `… --es misura base` | 3 min | il numero del piano: 4 ms col vetro, 5 ms col fronte |
| 2 | `… --es misura telefono` | 3 min | la stima dell'S25 (1080×2340 pixel, tablet in piedi: gira da solo) |
| 3 | `… --es misura vetro` | 3 min | quanto resta con una goccia vera dell'engine sopra |
| 4 | `… --es misura scorciatoie` | 8 min | quanto fa risparmiare ogni interruttore |
| 5 | `… --ei calore 5 --es scena '2\ sole'` | 5 min e mezzo | se il calore cambia i tempi. Al posto di `2 sole`, la scena più pesante del giro 1 |

Fra un giro e l'altro due minuti di pausa a schermo spento. Un giro è finito quando nel log compare `# FINE`:
`adb -s $S logcat -d -s SabbiaMisura | tail -1`.

**Il giro 1 si ripete due volte.** Se le due mediane distano più di 0,3 ms il tablet non era in quiete.

Se si può leggere, durante i giri 1 e 5 si annota anche la velocità della scheda grafica, che Android abbassa quando il lavoro è poco:
`adb -s $S shell cat /sys/class/kgsl/kgsl-3d0/gpuclk`, una volta al secondo. Se risponde «Permission denied» si salta e si scrive.

Per finire, dieci minuti con Alessio: si apre dall'icona, cursore «Pagina a sinistra, nostra a destra» a metà, i nove passi uno per uno; poi
«Fronte dal passo prima» avanti e indietro.

## Che cosa si raccoglie

`adb -s $S pull /sdcard/Android/data/$P/files/misure $OUT`

- `sabbia-<ora>.csv`: una riga per scena, con finestra, pixel e frequenza vera dello schermo. **Prima di leggere i tempi** si guardano
  `hz_veri` (deve stare vicino a 120), `nota` (vuota) e `fermi` (zero).
- `sabbia-<ora>-fotogrammi.csv`: ogni fotogramma, per rifare i conti.

## Come si legge

- `gpu_*` è `GPU_DURATION` di Android. Comprende il riporto sullo schermo: la riga `vuoto` dice quanto costa un fotogramma quasi senza lavoro.
- Il tempo dipende anche dalla velocità della scheda grafica. Con poco lavoro Android la rallenta, e una scena leggera può sembrare più
  lenta del vero: per confrontare due rese conta la differenza dalla stessa scena, non il valore da solo.
- `avvio_massimo` è il fotogramma più lungo del primo mezzo secondo: se supera 16 ms qualcosa si è compilato in vista.
- «NON MISURATO» dice perché: finestra, schermo in piedi, qualcosa davanti.

## Alla fine

`adb -s $S uninstall $P` toglie app e risultati dal tablet. «Non disturbare», luminosità e tempo di spegnimento tornano com'erano. L'app
non cambia impostazioni del tablet e non chiede permessi.
