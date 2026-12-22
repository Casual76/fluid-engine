# pampa-apps.com · La pagina

L'indirizzo che chiude il video di [Fluid Glass 4.0](design.md). Una pagina sola, che si capisce in tre secondi anche da un telefono.

- **Stato:** proposta. **Adesso non si costruisce.** La direzione è scelta (22/12/2026): Sabbia, con la luce e i colori di Carta.
- **La direzione è la stessa dell'app:** stessa sabbia a strati, stessa goccia, stesso carattere (Gabarito).

**Che cosa si vede.** Sabbia chiara a tutto schermo e il nome *Fluid Glass* scavato, con sotto *Il vetro di Fluid Engine, per le app
Android.* La goccia sta sulla fine del nome e ne piega le lettere.
È un'immagine ferma, già bella da sola: la stessa preparata per lo store (`13-store-grande.png`). Se il dispositivo può, la goccia si trascina sulle
lettere; toccata, parte l'onda di colore, come nel primo passo dell'app. Sotto, tre azioni e nient'altro:

| azione | dove porta |
|---|---|
| **Guarda** | il video, nella pagina, solo quando si tocca |
| **GitHub** | `github.com/Casual76/fluid-engine` |
| **Scarica Pampa Store** | la pagina di scaricamento, con scritto sotto a che cosa serve: *Da lì installi le app Pampa.* Oggi è `PampaStoreLinks.DOWNLOAD_PAGE`: le app Pampa usano già quella costante, e l'indirizzo dev'essere uno solo |

Più giù gli otto passi, ognuno sul suo colore come nella pagina di prova, poi «Per chi crea app»: il codice della
barra da copiare, i due comandi per aggiungere l'engine, Android minimo e licenza, letti dal repository come nell'app. In fondo licenze e fonti. Da un
computer «Scarica» spiega in una riga che serve un telefono Android, senza codice QR finché Alessio non lo decide.

**Leggera.** La pagina di prova intera, con tutti i passi che si toccano, pesa 400 KB, un terzo per l'icona. Qui: sotto 200 KB per il primo schermo e
sotto 1 secondo e mezzo su 4G; il vetro in WebGL si carica dopo, solo se serve, e non parte con il movimento ridotto o il
risparmio dati. Le tre azioni funzionano senza JavaScript. Italiano e inglese. Nessun cookie, nessun tracciamento, nessun
carattere o script da altri siti.

**Che cosa non si può rompere.** Oggi il dominio è servito dal server dell'account. Questi indirizzi devono continuare a rispondere
**loro**, con la stessa risposta di oggi e **senza redirect**:

| indirizzo | perché |
|---|---|
| `/.well-known/assetlinks.json` | Android lo legge per aprire i link nelle app e per le passkey: con un redirect smette di fidarsi |
| `/privacy` e `/condizioni` | sono citati dalle app e dagli accessi con altri servizi |
| `/i/…` | gli inviti già mandati alle persone |

Quindi la pagina prende **solo** `/` e i suoi file (per esempio sotto `/s/`), nello stesso server o davanti a lui con regole che lasciano
passare tutto il resto. Prima di pubblicare si salva la risposta di quei quattro indirizzi, codice e intestazioni comprese; dopo, si
confronta. Vale anche per `www`, se esiste: non deve rimandare quei quattro altrove.
