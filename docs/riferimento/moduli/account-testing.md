<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/account-testing.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-account-testing

Il corredo della Chat per le prove (M-47, contratto della Chat di Pampa Mail `docs/fase-7/progetto-canale-chat.md` al
commit `fb39f3d`, § 7.2 e § 8): **il motore finto** della Chat, che si attacca alla facciata `PampaChats` di
[account](account.md) come uno Store vero; **i comandi di scena** per provocare ogni caso; **la piccola Mail di prova**;
**gli esempi JSON** già ripuliti con gli **schemi chiusi** e la prova dei campi vietati; **il corredo del contratto**,
una classe per capacità, che gira uguale sul finto e sul gestore vero (F8.126). Pacchetto
`dev.antigravity.fluidengine.account.testing`. **Solo per le prove**: non entra mai in un APK.

Gira sulla JVM, senza Android e senza Robolectric: il codice del modulo non tocca Android.

Catalogo delle firme: [`../api/account.md`](../api/account.md) (le classi di questo modulo stanno sotto `account/testing`).

## Perché un modulo a parte

Il finto deve essere una dipendenza dell'engine per Pampa Mail. Le app ospiti includono i moduli dell'engine per
cartella (`tools/engine-install.ps1`), non da un archivio Maven: un modulo è il modo che c'è già, e Mail lo prende con

```gradle
testImplementation project(':engine-account-testing')
```

(`-Modules …,engine-account-testing` in `engine-install.ps1`). Tenerlo **fuori da `engine-account`** vuol dire che
nessuna app che usa l'account (Notes, Weather, …) si porta dietro il finto, e che dentro `engine-account` non entra
JUnit. I `testFixtures` di Gradle per una libreria Android chiederebbero a Mail due opzioni sperimentali in
`gradle.properties`: niente.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| uno Store finto per le prove di Mail | `FakeChatStore()`, con `PampaAccountClient({ store.host }, store)` e `PampaChats(client, store.streams)` |
| uno Store finto per un'app **senza Chat** (F10.9, E-149): stato, token, chiavi, backup, uscita da remoto, avvisi | `FakeAccountStore()`, con `PampaAccountClient({ store.host }, store, elapsed = { store.elapsed })` (sotto) |
| il server finto di `/v1/sync` e `/v1/backups` | `FakePampaServer(store)`, coi token di `FakeAccountStore.claims` (per il relay e il backup di [account-sync](account-sync.md)) |
| tutto già collegato (facciata, controlli di forma, avvisi) | `FakeChatHarness()`: `chats`, `scene`, `clock`, `mail()` |
| far passare il tempo (8 secondi, 24 ore, 30 giorni) | `FakeChatClock.advance…`, o `scene.advance(ms)` |
| un guasto in un punto preciso di una chiamata | `scene.fault(ChatWire.SEND, FaultPoint.AFTER_EXIT, FaultAction.LoseReply)` |
| uno Store che sparisce, ha un'altra firma, non risponde | `scene.storeInstalled(false)`, `scene.storeForeign(true)`, `scene.storeSilent(true)` |
| lo Store ucciso e ripartito | `scene.restartStore()`; un `FakeChatStore` nuovo sullo **stesso** `FakeChatDisk` è lo Store riacceso |
| controllare la forma di una risposta | `ChatSchemas.checkReply(metodo, json)`, `ChatForbidden.scan(json)` |
| un esempio condiviso | `ChatExamples.method("chat.pull")`, `ChatExamples.items("message")` |
| far girare il corredo su un altro Store | estendere `ChatBaseContract` (e le altre) e dare un `ChatContractHarness` |
| vedere come si usa la facciata in Mail | `ProvaMail`: ordini prima di tutto, archivio aperto solo dopo un saluto vivo, ritiro in una transazione |

## Lo Store finto per le app senza Chat (F10.9, E-149)

`FakeAccountStore` parla il contratto di base del provider (`negotiate`, `state`, `appearance`, `token`, `appKey`,
`backup.available`) senza rete e senza Android; i metodi della Chat rispondono `unknown_method` (per quelli c'e'
`FakeChatStore`).

```kotlin
val store = FakeAccountStore(device = "telefono")              // appPackage di serie dev.pampa.archive
val client = PampaAccountClient({ store.host }, store, elapsed = { store.elapsed })
store.onNotice = { what -> runBlocking { client.onChanged(what) } }
val server = FakePampaServer(store)
store.signIn("acc-A")
```

- **stato**: `signIn(account, nome)`, `signOut()` (le copie restano), `remoteExit()` (`remoteExitAt` e l'avviso `wiped`:
  il cliente chiama i lavori di `onWiped`), `installed` falso per lo Store tolto; `accountOpen` (R39.4) è quello che lo
  Store dice dell'account a chi non è entrato: `false` chiuso, `true` aperto, `null` (di serie) niente, come la 1.9.1. Dopo
  un cambio `notify(AccountProtocol.What.STATE)`. Le risposte sono quelle di `esempi/state.json`
  (`ChatExamples.text("state.json")`): `chiuso`, `aperto`, `storeDiPrima`, `dentro`;
- **token**: per il pubblico `sync` con gli ambiti di `allowed` (di serie `sync.data` e `sync.backup`), che scadono dopo
  `expiresInSeconds` sull'orologio `elapsed`. **Come lo Store vero li tiene in cache** e ridà lo stesso finche' manca piu'
  di un minuto alla scadenza; ne conia uno nuovo solo se la richiesta porta l'impronta del token in cache
  (`AccountProtocol.KEY_REJECTED_TOKEN`, R-08). `claims(token)` dice di chi e' un token ancora buono (e da quale
  telefono), `revoke(token)` lo fa rifiutare dal server ma lo lascia nella cache dello Store, `signOut()` li revoca tutti;
  `lastToken` e `tokenRequests` per le prove; i guasti `offline`, `disconnected`, `unavailable` e `omitAccountId` (le
  prossime risposte senza `accountId`, come lo Store quando l'account cambia mentre risponde, R-06);
- **chiavi**: `app` e `backup`, una per epoca, **uguali su tutti i finti con lo stesso seme** (due telefoni dello stesso
  account si capiscono, i token no: portano il nome del telefono); `rotate(account)` apre un'epoca nuova; `e2e` falso e'
  `no_e2e`, `locked` le chiavi chiuse;
- **backup**: `backups` e' l'elenco di `backup.available`;
- **avvisi**: `notify(what)` e `notifySyncData()` (FW-11) chiamano `onNotice`.

Il server finto (`FakePampaServer`, qui da F10.9 R-15: non entra nell'AAR delle app) segue le rotte `sync` e `backups`
del contratto v1: righe per account, app e raccolta, `baseVersion`, la lapide definitiva, l'idempotenza (lo stesso corpo
ha la stessa risposta, un altro `409 op_reused`), 40 modifiche per invio, il tetto dello spazio in **byte sigillati**
(`507 quota_exceeded`), le lapidi che scadono dopo 90 giorni (`purge`) e il cursore troppo vecchio (`cursorExpired`, con
la rilettura `rescan=1`), il numero successivo dei backup (`409 conflict` con `reason: "backup_order"`, come
`src/routes/backups.ts`), i limiti al giorno dei backup e al minuto per telefono (`429` con `retryAfter`), gli ultimi tre.
Gli errori hanno stato e frase di `errors.json`: `FakePampaServer.ERRORS`, confrontato col file da una prova. I guasti:
`offline`, `failNext(codice)`, `onBackupUpload`.

## Come si usa

```kotlin
class ZonaChatTest {
  private val h = FakeChatHarness()

  @Test fun `un messaggio arriva una volta sola anche se Mail muore`() = runBlocking {
    h.scene.signIn(); h.scene.grant()
    val pid = h.scene.addContact("Marco")
    h.scene.incoming(h.scene.cidOf(pid), pid, "ciao")
    val mail = h.mail()
    mail.start()
    mail.killAfterArchive = true
    runCatching { mail.sync() }
    val again = h.mail(h.restartMail(), mail.disk)   // Mail ripartita, stesso disco
    again.start(); again.sync()
    assertEquals(1, again.archive!!.messages.size)
  }
}
```

Mail scrive le sue prove contro **la facciata vera** (`PampaChats`) sopra il finto: è lo stesso codice che girerà sul
gestore vero. Le pause fra le ripetizioni, nel `FakeChatHarness`, sono istantanee.

## Il motore finto

`FakeChatStore` è un `AccountTransport`: risponde a tutti i metodi di § 1.5 per le sei capacità e mette nella coda le
voci di § 1.6. Per la base (`chat`) fa tutto: il permesso `g` controllato all'ingresso e **al punto d'uscita**, la coda
con nome e `seq` mai riusati, il ritiro uguale finché non confermi, la conferma solo del consegnato, i `gap` col posto
riservato e fusi, chi suona voce per voce con la riserva dopo 8 secondi, l'invio in tre passi con la riconciliazione
all'avvio, gli esiti `sent`/`waiting`/`partial`/`failed` con la scadenza a 7 giorni, Riprova sullo stesso `mid`, gli
ordini di cancellazione durevoli. Per file, gruppi, presenza, sigilli e copia della Chat fa **le macchine a stati che
Mail vede**, senza crittografia e senza rete. Le risposte portano in cima `protocol` e `capabilities`, come quelle del
provider vero; l'`unavailable` del provider (tempo scaduto, eccezione) no.

- **Lo stato che dura** (`FakeChatDisk`): la sessione dell'account, il sì per account, gli ordini di cancellazione, i
  due archivi dello Store (la coda di Mail e lo stato delle persone) e il server. `restartStore()` perde la memoria
  (aggancio, presenza, biglietti, flussi) e tiene il disco; `resetQueue()` perde solo la coda (`queue` nuovo);
  `losePeopleState()` solo lo stato; `wipeStoreData()` tutto lo Store.
- **L'orologio** (`FakeChatClock`) non passa da solo. Parte dal 30 novembre 2026 a mezzogiorno, e gli id nascono da un
  seme: ogni corsa dà gli stessi byte.
- **I guasti** (`fault`): in `FaultPoint.ENTRY`, `BEFORE_EXIT`, `AFTER_EXIT` di ogni metodo, più `SEND_PREPARED` e
  `SEND_OUTBOX` dentro `chat.send`. Le azioni: `Crash` (lo Store cade e riparte), `Unavailable`, `LoseReply`,
  `TooLarge` (una risposta sopra il tetto, rifiutata come da Android), `Revoke`, `SwitchAccount`, `Hold` (un
  `ChatGate` tiene ferma la chiamata: due chiamate insieme), `Delay` (l'orologio va avanti dentro la chiamata), `Run`.
- **I flussi** (`FakeChatStreams`, la porta dei flussi finta): gli stessi controlli della porta vera, il biglietto
  consumato in un colpo, 10 minuti, i tubi chiusi dallo Store alla revoca. `streamFault`: `INTERRUPT_WRITE`,
  `CLOSE_READ_WITH_ERROR`.
- **Il cattivo trasporto**: `Denied`, `Missing`, `Failed`; **ogni risposta sopra il tetto** (contata con
  `ChatWire.replyBytes`, la stessa funzione del gestore vero) diventa `Failed` e si segna come violazione.
- **Gli avvisi** `chat`, `people`, `chat.live`, `state`, `wiped` vanno a `onNotice` (nel `FakeChatHarness`, a
  `PampaAccountClient.onChanged`), mai dentro una chiamata; `notices(NoticeMode.DOUBLE | HELD | DROP)` li fa doppi,
  in ritardo (`flushNotices`) o persi.

**Cosa non fa**: crittografia, rete, descrittori di file veri, firma e UID del chiamante, congelamento dei processi,
tempi del campanello. Per quelli servono i gradini B, C e D del piano di prova (§ 8.1).

## I comandi di scena

`ChatScene` è il vocabolario comune: il finto lo fa tutto, il gestore vero lo farà sopra lo Store di prova (M-19),
capacità per capacità.

| comando | cosa provoca | capacità |
|---|---|---|
| `appearance(global, override, follow)` | aspetto comune ed eccezione dell'app, con le chiavi del contratto dell'account | `appearance` |
| `signIn(account, name)`, `signOut()`, `switchAccount(account, name)` | un account dentro, l'uscita volontaria, un altro account | `chat` |
| `grant()`, `deny()`, `revoke()` | il sì, il no, il sì tolto dalla pagina dell'account (ogni cambio: `g` nuovo) | `chat` |
| `remoteWipe()` | l'uscita da remoto: un ordine di cancellazione durevole per la Chat e l'ora di uscita nello stato dell'account | `chat` |
| `newPersona()`, `reinstallMail()` | «Ricomincia» (id nuovi), Mail reinstallata (il sì va ridato) | `chat` |
| `locked(on)`, `notAllowed(on)` | telefono mai sbloccato (`locked`), pacchetto senza capacità (`not_allowed`) | `chat` |
| `addContact(name)`, `cidOf(pid)`, `addGroup(name, members, iAmAdmin, otherAdmins, protectedPid)` | la rubrica; un gruppo (§ 3.8: io amministratore e protetto di serie) | `chat` |
| `incoming(…)`, `incomingFromMe(…)`, `incomingShare(…)` | un messaggio, un mio messaggio da un altro dispositivo, una card condivisa | `chat` |
| `receipt(…)`, `readElsewhere(…)`, `notice(cid, what)` | una spunta, una lettura sull'altro dispositivo, una riga di servizio | `chat` |
| `unknownEnvelope(cid)`, `inventedItem(kind)`, `gap(cause, …)` | una voce `unknown`, un `kind` che nessuna Mail conosce, un `gap` dello Store | `chat` |
| `restartStore()`, `resetQueue()`, `losePeopleState()`, `wipeStoreData()` | lo Store ucciso; solo la coda persa; solo lo stato perso; i dati cancellati | `chat` |
| `storeInstalled(installed)`, `storeForeign(on)`, `storeSilent(on)` | lo Store assente, con un'altra firma, che non risponde | `chat` |
| `capabilities(caps)`, `contract(min, max)`, `unknownMethodForm(old)` | meno capacità, un contratto più alto o più basso, le due forme di «metodo sconosciuto» | `chat` |
| `storeAlerts(on)`, `push(state, why)`, `otherDevices(n)`, `queueCap(items)` | lo Store senza permesso di notifica, il campanello, i dispositivi, la coda che trabocca | `chat` |
| `advance(millis)` | il tempo che passa (riserva, scadenze, aggancio, sessioni) | `chat` |
| `serverDown(on)`, `dailyLimit(until)`, `mailboxFull(pid, on)`, `gone(pid)`, `loseOutbox()` | server spento, tetto del giorno, casella piena, persona che ha lasciato Pampa, buste perse | `chat` |
| `incomingFile(…)` | un file in arrivo, da scaricare | `chat.files` |
| `incomingGroupInvite(…)`, `groupEvent(…)`, `removeMember(…)`, `joinRequest(…)`, `setAdmin(cid, pid, on)`, `passProtection(cid, to)` | i fatti dei gruppi fatti dagli altri (`ChatRef.ME` = io) | `chat.groups` |
| `removedFromGroup(cid)`, `restoredToGroup(cid)` | tolto con l'uscita da confermare (7 giorni, voci tenute da parte), poi rimesso; la scadenza la fa l'orologio | `chat.groups` |
| `groupPaused(cid, paused)`, `serverSeesMeAdmin(cid, on)`, `rotationPending(cid, on)`, `groupSplit(cid, proven)` | la gestione che aspetta o si ferma (`managing.why`: `admins`, `server`, `rotation`, `integrity`) | `chat.groups` |
| `groupChanged(cid)`, `groupConfirmed(cid)`, `groupBaseDiscarded(cid)` | la ripresa via (B): `changed`, stato da confermare (`confirm`), conferma o base buttata | `chat.groups` |
| `joinedGroup(name, members, admins, confirm)`, `joinRefused(cid)` | sono entrato (anche da confermare); il mio ingresso non vale (`integrity` `join`) | `chat.groups` |
| `groupConflicts(cid, times)`, `filaLost(cid)`, `actRejected(cid, by)`, `tokenSpoiled(cid, by, row)` | conflitti nella fila, la fila che non si legge più, un atto che non torna, la riga di gettone rifatta | `chat.groups` |
| `peerOpens(…)`, `peerTyping(…)`, `peerCloses(…)` | l'altra persona che apre, scrive, chiude | `chat.live` |
| `peerProposesSeal(…)`, `peerAcceptsSeal(…)`, `bothProposeSeal(…)`, `sealActiveElsewhere(…)`, `incomingSealed(…)` | il rito della parola, dalle due parti | `chat.seal` |
| `fault(method, point, action, times)`, `streamFault(fault)`, `notices(mode)`, `flushNotices()` | i guasti e gli avvisi | tutte |

Per provare una citazione ricevuta il cui autore è sconosciuto allo Store (F8.114), usa
`h.store.incoming(…, re = ChatReceivedQuote.WithoutAuthor(mid))` o lo stesso argomento in `h.store.incomingFile(…)`.
Il finto manda `re` con il solo `mid` e la facciata legge il messaggio intero.

Cosa si guarda: `fallbackLog` e `fallbackVisible` (la riserva dello Store), `dailyNotices` (l'avviso al giorno),
`deliveries(mid)` (quante buste ha avuto ogni destinatario: mai più di una), `channelLog` (`ci-sei`, `ci-sono`,
`scrive`, `fine`), `receiptsSent`, `calls` (per contare le chiamate di Mail), `wipeOrders`, `pending`, `sealLog`,
`groupActs` (gli atti di gruppo scritti nella fila: `<cid>|nomina:<pid>,protezione:<pid>,esce` per «Nomina e passa»,
`gettone:<pid>` per la riga rifatta).

**I gruppi del finto** (F8.125, M-121, § 3.8 corretto fino a F7.1i). Ogni amministratore fa i gesti da sé: un gesto
risponde `pending` con la voce `pending`, poi parte nel giro di fondo quando il server c'è, il server mi vede
amministratore e lo stato è confermato (`managing.state: "ok"`), si ricontrolla e dà il fatto con `op` e `done`, oppure
`refused` col motivo. I «no» che lo Store sa già arrivano subito (`not_admin`, `protected`, `too_many`, `last_admin`).
Il protetto non lo toglie nessuno; la protezione si passa con `chat.group.protect` o si spegne, e non si riaccende.
L'uscita da confermare (`removedFromGroup`) tiene il gruppo in rubrica con `removed: {until}` e le voci da parte;
`restoredToGroup` le rimette, la scadenza dà il `removed` senza `until`. Il segno dura nel disco del finto, quindi
anche dopo `restartStore()` e `losePeopleState()`. Tre scelte del finto, che il contratto lascia aperte: ogni ritorno di
`managing` a `ok` manda `resumed` (non solo dopo `paused`); `gone(pid)` conta per i gruppi dopo un giorno («due giorni
diversi»); dopo `groupBaseDiscarded` lo stato riletto dalla fila è confermato.

## Gli scenari del corredo

Ogni scenario è una prova col suo codice in testa al nome, e si fa girare da solo:

```
gradlew :engine-account-testing:testDebugUnitTest --tests "*FintoBaseTest*B14*"
```

In fondo a ogni scenario nessuna risposta deve essere uscita fuori schema, con un campo vietato o sopra il tetto.

**Base** (`ChatBaseContract`, capacità `chat`)

| codice | scenario | regola |
|---|---|---|
| `B01` | una risposta col `g` di prima si butta | P1 |
| `B02` | revoca prima del punto d'uscita: nessuna voce esce | P1 |
| `B03` | revoca dopo il punto d'uscita: la risposta vale, il saluto dopo chiude | P1 |
| `B04` | cambio di account con un invio in volo: `stale_grant`, niente sotto il nuovo account | P1 |
| `B05` | senza saluto la facciata non chiama lo Store | P1 |
| `B06` | pagine sotto il tetto con caratteri non latini, nessuna voce saltata | P2 |
| `B07` | una voce fuori misura diventa un `gap` con `oversize` | P2, P9 |
| `B08` | una rubrica grande (500 persone, 10 gruppi da 100) va a pagine | P2 |
| `B09` | una chiamata grande alla volta, e due chiamate insieme | P2 |
| `B10` | una risposta troppo grande è un esito incerto, non uno Store assente | P2 |
| `B11` | `chat.pull` ridà le stesse voci finché non confermi; `chat.ack` si ferma al consegnato | P3 |
| `B12` | una conferma con la coda di prima: `stale_queue`, nessuna voce tolta | P3 |
| `B13` | Store ucciso fra ritiro e conferma: le stesse voci, nessun doppione | P3 |
| `B14` | la coda cambia nome: da capo, una riga, rinvio col `mid` solo sotto i 7 giorni | P4 |
| `B15` | si perde solo l'archivio della coda: coda nuova, nessun `gap` inventato | P4, P9 |
| `B16` | si perde solo lo stato: stessa coda, nessun doppione | P4 |
| `B17` | stesso `mid` e contenuto, contenuto diverso (`mid_reused`), campo sconosciuto (`unsupported`) | P5 |
| `B18` | i limiti e la forma in invio: `too_large`, `bad_request` se manca l’autore della citazione, `from: "me"`, conversazione sconosciuta | P5 |
| `B19` | Store ucciso durante un invio (in tre punti): arriva una volta sola | P5 |
| `B20` | risposta persa dopo l'azione: `chat.send` e `chat.ack` si ripetono senza doppioni | P5, P3 |
| `B21` | buste perse dopo «in coda»: `failed` con `lost`, poi Riprova | P5, P6 |
| `B22` | `chat.send` non aspetta la rete: `queued` subito, `waiting` con `offline`, poi `sent` | P5, P6 |
| `B23` | tetto del giorno: `waiting` con `until`, poi parte una volta | P6 |
| `B24` | casella piena: `waiting`, dopo 7 giorni `failed` con `expired`, Riprova | P6 |
| `B25` | mai indietro da un esito finale | P6 |
| `B26` | gruppo con consegne fallite: `partial` 28 di 30, Riprova non tocca le prese | P6 |
| `B27` | un destinatario tolto mentre aspetta esce dai numeri | P6 |
| `B28` | Mail in tempo: `ring: true`, nessuna riserva | P7 |
| `B29` | Mail in ritardo: la riserva suona, poi `ring: false` e la riserva sparisce | P7 |
| `B30` | la riserva segue Mail: mai detto in silenzio, spento niente, silenziata niente, Store senza permesso niente | P7 |
| `B31` | Mail cade fra conferma e notifica: riserva in silenzio, al riavvio Mail mostra | P7 |
| `B32` | pagina mista: due esiti diversi, nessuna riserva | P7 |
| `B33` | la riserva resta finché tutto ciò che copre è sistemato | P7 |
| `B34` | chi ha detto no: un avviso al giorno, senza riserva | P7 |
| `B35` | uscita da remoto: ordini sempre nel saluto, Mail cancella e conferma, rifatto non fa danni | P8 |
| `B36` | uscita da remoto con l'avviso perso e subito un altro account: si cancella prima di aprire | P8 |
| `B37` | due ordini di fila per due account | P8 |
| `B38` | pulizia interrotta: l'ordine resta e si rifà, conferma solo alla fine | P8 |
| `B39` | avvio nuovo con lo Store che non risponde: archivio chiuso, sola lettura solo nello stesso avvio | P8 |
| `B40` | Mail chiusa più di 30 giorni: `gap` con `expired`, il resto arriva | P9 |
| `B41` | coda che trabocca: `gap` con `overflow`, `seq` mai riusati | P9 |
| `B42` | due `gap` sovrapposti con cause diverse: una riga sola | P9 |
| `B43` | un `gap` su una pagina già letta: Mail segna solo ciò che non ha | P9 |
| `B44` | voci sconosciute: messe da parte e confermate, la coda non si ferma | P10 |
| `B45` | Store assente: zona chiusa, nessuna chiamata | stati |
| `B46` | Store con un'altra firma: Store assente, mai incerto | stati |
| `B47` | Store vecchio: senza `chat` la funzione manca, senza `chat.files` solo quella | stati |
| `B48` | metodo sconosciuto nelle due forme: funzione assente | stati |
| `B49` | chiamata fallita senza risposta: ripetuta con pause crescenti, poi incerta | stati |
| `B50` | il sì tolto nello Store: `not_granted`, zona chiusa, la coda aspetta | stati |
| `B51` | uscita volontaria e rientro: l'archivio resta e riappare | stati |
| `B52` | cambio di account: due archivi mai mischiati | stati |
| `B53` | persona nuova: l'archivio di prima diventa il profilo precedente | stati |
| `B54` | Mail reinstallata: il sì va ridato | stati |
| `B55` | telefono mai sbloccato: `locked`, poi tutto | stati |
| `B56` | Mail vecchia e Store nuovo: `client_too_old`, e il livello comune | stati |
| `B57` | il saluto col sì e senza: limiti, coda, campanello, permesso dello Store | stati |
| `B58` | stesso `mid` da due autori nello stesso gruppo: due messaggi | messaggi |
| `B59` | stesso riferimento con un contenuto diverso: resta il primo | messaggi |
| `B60` | Mail uccisa fra scrittura e conferma: nessun doppione, una notifica | messaggi |
| `B61` | avvisi doppi, in ritardo o persi: sono suggerimenti | messaggi |
| `B62` | copia ripulita: i miei dagli altri dispositivi e le cose condivise in silenzio | P11 |
| `B63` | letture: al più 100, spunte solo con le conferme accese | messaggi |
| `B64` | aggancio e impostazioni: stato voluto, ripetibile | messaggi |

**File** (`ChatFilesContract`, capacità `chat.files`, P12)

| codice | scenario |
|---|---|
| `F01` | un file mandato coi soli flussi della facciata |
| `F02` | la risposta di `prepare` persa: stesso tentativo, stesso biglietto |
| `F03` | flusso interrotto o Store caduto a metà: tentativo fallito, poi uno nuovo |
| `F04` | byte in più del dichiarato: `failed`, `commit` risponde `not_ready` |
| `F05` | `commit` ripetuto dopo una risposta persa: stesso esito, un file solo |
| `F06` | annullare prima della partenza (`cancelled`) e dopo (`too_late`) |
| `F07` | ricevere: `fetch` fuori dalla chiamata, `open`, lettura col flusso, `done` con l'impronta |
| `F08` | un flusso chiuso per errore: file incompleto, un biglietto nuovo |
| `F09` | il file di una conversazione sigillata: `needs_word` senza il sigillo aperto |
| `F10` | il sì tolto durante una scrittura: flusso chiuso, i messaggi già presi partono |
| `F11` | un biglietto già usato o scaduto non apre niente |
| `F12` | un file scaduto sul server: non è più disponibile |
| `F13` | lo stato dei file: al più 100 riferimenti |

**Gruppi** (`ChatGroupsContract`, capacità `chat.groups`, P13; § 3.8 corretto fino a F7.1i, M-121, F8.125). Il gestore
vero dei gruppi non c'è ancora (M-20 con M-26): oggi girano sul finto (`FintoGroupsTest`).

| codice | scenario |
|---|---|
| `G01` | eventi in ordine di `rev`, uno stato vecchio si ignora |
| `G02` | ogni gesto ha il suo esito: `pending`, il fatto con `op`, `done`; lo stesso `op` con un altro corpo è `bad_request` |
| `G03` | tolto: `removed` con `until`, fuori dall'elenco attivo, poi `restored` coi messaggi tenuti da parte |
| `G04` | alla scadenza `removed` senza `until`, poi più niente e mai `restored` |
| `G05` | un gesto ripetuto sul suo `op` non si fa due volte |
| `G06` | chi chiede di entrare, a pagine, e l'ammissione |
| `G07` | inviti, QR e uscita, poi più niente da quel gruppo |
| `G08` | la rubrica dei gruppi (M-22): `iAdmin`, `managing`, il protetto, i membri in ordine d'ingresso, il minerale di chi non è un contatto |
| `G09` | il protetto non si toglie (`protected`), e la protezione la passa solo lui |
| `G10` | io protetto passo la protezione (`chat.group.protect`), e spenta non si riaccende |
| `G11` | l'undicesimo amministratore: `too_many` |
| `G12` | la rinuncia con soli amministratori `gone`: `last_admin` |
| `G13` | il passaggio della protezione mentre un altro agisce: `stale` e `protected` |
| `G14` | il ruolo tolto mentre il gesto aspetta: `refused` con `not_admin` |
| `G15` | `conflict`: fino a 5 volte si rifà, poi `refused` |
| `G16` | l'esito che non si sa (`unknown`), e senza rete per 7 giorni `expired` |
| `G17` | l'uscita provvisoria resta provvisoria dopo un riavvio e un ripristino della rubrica |
| `G18` | chi entra e riceve il no: `integrity` con `join` toglie il gruppo |
| `G19` | il protetto rifà la sua riga e sa chi l'ha guastata (`who` in `token` solo a chi ha la riga) |
| `G20` | il server non mi vede amministratore: `why: "server"`, i gesti aspettano |
| `G21` | la ripresa dopo una lunga assenza: `changed` e `confirm`, la conferma, o la base buttata |
| `G22` | «Nomina e passa»: il protetto unico amministratore esce con un atto solo |
| `G23` | `paused` e `resumed`, `managing` coerente con l'ultimo evento |
| `G24` | `integrity`: `act` con `who`, `stuck` non ferma, `forked` sì |
| `G25` | la chiave da cambiare: `why: "rotation"` |

**«Sta scrivendo» e «in linea»** (`ChatLiveContract`, capacità `chat.live`, P15)

| codice | scenario |
|---|---|
| `L01` | «in linea» spento: né domande né risposte, e non vedo gli altri |
| `L02` | `fine` toglie subito |
| `L03` | scadenza a 60 secondi senza `fine` |
| `L04` | «sta scrivendo» solo verso una sessione viva con «scrive» acceso, al più ogni 3 secondi |
| `L05` | l'aggancio scade da solo se Mail muore |

**Sigilli** (`ChatSealContract`, capacità `chat.seal`, P14)

| codice | scenario |
|---|---|
| `S01` | `needs_word` su `chat.send` e `chat.seal.open` senza il sigillo aperto qui |
| `S02` | il rito: parola sbagliata no, giusta sì con la gemma, e il sigillo si apre |
| `S03` | su un telefono nuovo col descrittore: si apre con la parola giusta, anche senza il contatto, e il messaggio dell'altro tenuto nel backup si apre (F8.115b) |
| `S04` | una derivazione alla volta, una prova ogni 2 secondi e 10 l'ora |
| `S05` | due proposte insieme: resta quella col nome più piccolo |
| `S06` | il `sigillo-ok` perso: la proposta si rimanda e il sigillo diventa attivo |
| `S07` | «Richiudi su questo telefono»: serve di nuovo la parola |
| `S08` | un contenuto spostato su un altro messaggio non si apre; i sigilli solo a due |
| `S09` | il descrittore è chiuso: Mail non lo legge e non lo falsifica, e vale solo per la sua conversazione (F8.115) |
| `S10` | con un sigillo attivo `chat.seal.begin` è `bad_request`: prima si toglie (F8.115) |
| `S11` | una proposta che nessuno completa scade dopo 7 giorni, la mia e quella dell'altro (F8.115) |
| `S12` | il contenuto chiuso non si legge e non si cambia: un byte diverso no, e il mio da un altro dispositivo si apre come mio (F8.115b) |
| `S13` | un sigillo vecchio riaperto per i suoi messaggi non prende il posto di quello attivo (F8.115b) |
| `S14` | un sigillo tolto, ripristinato col descrittore della sua ultima voce, non torna attivo (F8.115b) |
| `S15` | una proposta in corso: niente parte in chiaro, per chi propone e per chi riceve, nemmeno un file (D-99, F8.115c) |
| `S16` | un messaggio in chiaro dove la chat è sigillata: la prova si rimanda, al più una volta l'ora (F8.115c) |
| `S17` | dopo l'attivazione la mia proposta si rimanda uguale (l'eco), fino a 3 volte, una al giorno (F8.115c) |
| `S18` | il via di «Togli» si rimanda fino a 3 volte, uno al giorno (F8.115c) |
| `S19` | un file preparato prima di una proposta non parte in chiaro, e un `commit` già fatto risponde uguale (D-99, F8.115d) |
| `S20` | un messaggio in chiaro dove la chat è sigillata porta `unsealed: true`, gli altri no (F8.115d) |
| `S21` | un messaggio sigillato senza la proposta: voce `waiting` senza `sd`, e «Togli» la chiude (F8.115d) |
| `S22` | il descrittore tolto di un sigillo già noto qui porta il via (F8.115d) |
| `S23` | il descrittore attivo di un sigillo già noto qui come proposto lo attiva (F8.115d) |

Dalla F8.115 il finto chiude il descrittore `sd` (AES-GCM con una chiave della persona che torna dopo un ripristino,
come il segreto degli id nello Store vero; uno che non si apre è `not_ready`) e dà a ogni messaggio un `seed` che dipende solo da conversazione, autore e
`mid`, uguale a ogni consegna. La parola resta senza Argon2id: la prova è un'impronta della parola ripulita.

Dalla F8.115b il finto segue le regole dello Store anche qui: il contenuto `c` è chiuso davvero (AES-GCM legato a
sigillo, autore e `mid`: Mail vede solo byte, e un byte cambiato non si apre); il descrittore porta lo stato del rito
e ogni voce `seal` ha quello di adesso, anche dopo «Togli»; `enter` con `sd` dà la chiave per i messaggi ma lo stato lo
prende solo una conversazione senza un sigillo di adesso; «Richiudi» toglie le chiavi di tutti i sigilli della
conversazione; il riferimento che torna da `chat.seal.open` è ricostruito coi tre id.

Dalla F8.115c il finto e lo Store vero usano **la stessa macchina**, `SealRite` (in `engine-account`, pacchetto
`account.chat`): i fatti di ogni sigillo, lo stato calcolato dai fatti, le voci `seal` dal confronto prima/dopo e i
rinvii (la proposta, l'eco, il richiamo, il via rimandato). Il finto aggiunge solo la sua finta crittografia. Mentre un
sigillo è proposto, a metà o in attesa, `chat.send` e `chat.file.prepare` rispondono `not_ready` (D-99). La macchina è
descritta in `artifacts/liquid-glass/sessioni/mail/f8-115/stati.md`.

Dalla F8.115d il finto segue lo Store anche nelle correzioni finali: `chat.file.commit` chiede al rito prima del primo
invio (`not_ready` con una proposta in corso; un `commit` già fatto risponde uguale) e, nella chat sigillata, fa
partire il richiamo; il «sì» dell'altra persona su una mia proposta vale controllato, e il dispositivo che lo
controlla manda la conferma; la copia della mia proposta prende il posto di una dell'altra con lo stesso nome; un
descrittore su un sigillo noto porta i suoi fatti; una parola troppo corta è `bad_request`; le voci `unsealed: true` e
`waiting` (le forme le controllano). Dalla F8.115e, come lo Store, la copia del mio «sì» su una mia proposta si
controlla anche senza la chiave; e nelle forme `unsealed: null` è fuori forma, e nella voce `seal` `s` è facoltativo
solo con `event: "waiting"`.

**Il banco del rito (F8.115c).** `RiteBench.explore(backend, scenario)` prova un caso del rito su **quattro
dispositivi** (Ada e Bruno, due ciascuno) in **tutti gli ordini**: ogni busta in viaggio può arrivare subito, più tardi,
due volte o mai (fino ai doppioni e alle perdite del caso), mescolata coi gesti del copione e con gli scatti del tempo.
A ogni passo controlla le garanzie del rito sulle risposte vere (`chat.send`, lo stato, le voci per Mail): G1 mai in
chiaro sopra un sigillo vivo (contando a parte i due limiti ammessi), G3 solo un via spegne un sigillo, G4 il
descrittore non riporta indietro lo stato, G5 attivo solo se tutte e due hanno scritto la parola, e la parità fra la
risposta vera e la macchina. Quando non resta niente in viaggio fa passare il tempo, con e senza messaggi, e controlla
che nessuno aspetti per sempre (G2) e che tutti siano d'accordo. Ogni ramo riparte dallo stato salvato del dispositivo
(`RiteDevice.save` e `load`), che è anche la prova del riavvio.
- `RiteBackend` è il mondo da provare: `MachineRite` (la macchina sola, con `RiteFault` per rimettere un difetto e
  vedere che il banco lo trova), il finto della Chat (`FintoRite`, nelle prove di questo modulo) e lo Store vero
  (`StoreRite`, nelle prove di `engine-people`: quattro `PeopleChatSeals` sopra il server finto delle persone, con le
  buste vere).
- `RiteScenarios.ALL` sono i casi delle riletture (`stati.md` § 7); `RiteScenarios.REVERSE` le prove al contrario.
  Dalla F8.115d anche `R3B` (chi accetta manda un «sì» falso, `RiteDevice.lieOk`), `N1_PAROLA` (la parola scritta
  anche sul tablet), `DUE_ENTER` (due proposte accettate in parallelo) e `DUE_ENTER_STRETTO` (lo stesso con la sola
  perdita che serve, `RiteScenario.lossy`), con le prove al contrario `RiteFault.CONSENSO_SENZA_PROVA`,
  `SENZA_VIA_VECCHIO`, `RICHIUDI_SENZA_PROVA` (la prova attesa) e `SENZA_RINVIO_DETTA` (il rinvio della proposta detta
  accettata). Una busta di chi mente ha `RiteEnvelope.genuine` falso. I copioni brevi (`RITO_BREVE`, `RICHIUDI_BREVE`,
  `R3_BREVE`, `R3B_BREVE`, `N1_BREVE`, `B5_BREVE`) si fermano dopo i gesti nuovi di N1: sono quelli dello Store vero.
  `SENZA_ECO` resta fra i difetti ma non fra le prove al contrario: con la conferma il banco non trova più il suo caso.
  `RiteScenario.with(…)` ne cambia i limiti: scatti, doppioni, perdite e **scavalcamenti** (`skips`). Con gli
  scavalcamenti limitati ogni dispositivo riceve le sue buste nell'ordine di partenza, salvo al più `skips` sorpassi in
  tutto il ramo; fra dispositivi diversi gli ordini restano tutti. Di serie (`RiteScenario.ALL_ORDERS`) ogni ordine.
- Due stati uguali si visitano una volta: l'impronta tiene i fatti di ogni dispositivo con le ore di arrivo contate a
  giorni (la macchina le confronta solo così), le chiavi, la voce mostrata e le buste in viaggio. Il rito intero (un
  doppione, una perdita) fa 733 115 stati, come il modello Python.
- `RiteBench.clean(backend, full, quick, limit)` è un caso che non deve trovare niente: di serie gira `quick`, col
  **banco lungo** (`gradlew … -PriteLungo`, la proprietà di sistema `rite.lungo`) gira `full` fino a 12 milioni di stati.
  Le prove di serie scelgono per ogni caso limiti che finiscono in meno di due milioni di stati sulla macchina (dalla
  F8.115d una perdita senza scavalcamenti, o nessuna perdita per i casi più grandi) e in meno di 350 000 sul finto
  (`M1-B5` e `R1` sul finto solo col banco lungo); il finto e lo Store rifanno ogni caso sulla macchina e devono
  visitare gli stessi stati.
- `FintoRite(giro = false)`: nel banco il finto fa il giro del rito solo agli scatti, come la macchina; fuori dal
  banco lo fa anche all'inizio di ogni chiamata (`FakeChatStore.riteGiroOnCall`), e una prova lo esplora così.
- `RiteReport` dice gli stati visitati, le quieti, i limiti contati e la prima violazione con la sua sequenza intera.

**Copia della Chat** (`ChatBackupContract`, capacità `chat.backup`, P16)

| codice | scenario |
|---|---|
| `K01` | un giro intero coi flussi, senza chiavi |
| `K02` | due dispositivi: `stale_base`, poi si fonde e si riprova |
| `K03` | una fotografia eredita la base: si toglie solo con una lapide |
| `K04` | un telefono che non ha deciso il ripristino non pubblica sopra |
| `K05` | un indice con un pezzo mai arrivato: la fotografia non si vede |
| `K06` | revoca durante il ripristino: il tubo si chiude, niente esce dopo |
| `K07` | un `commit` ripetuto dopo una risposta persa: una fotografia sola |

**Forme** (`ChatShapesContract`, tutte le capacità, P2 e P11)

| codice | scenario |
|---|---|
| `E01` | ogni esempio passa il suo schema chiuso e la prova dei campi vietati |
| `E02` | la facciata legge ogni esempio senza buttare niente |
| `E03` | ogni metodo, ogni voce e ogni corpo di messaggio ha il suo esempio |
| `E04` | lo Store capisce ogni richiesta d'esempio |
| `E05` | la prova dei campi vietati trova quello che deve |

## Gli scenari «A» di § 8.2, uno per uno

Tutti si provocano coi comandi di scena. Quelli dove il risultato è tutto dentro Mail (Keystore, interfaccia, notifiche
di Android) li chiude Mail in F7.3 con le sue prove sopra il finto; qui c'è il comando che li provoca.

| caso di § 8.2 | dove |
|---|---|
| Store assente; Store vecchio; metodo sconosciuto nelle due forme | `B45`, `B47`, `B48` |
| Store ucciso durante un invio; risposta persa; chiamata fallita senza risposta | `B19`; `B20`, `F05`; `B10`, `B49` |
| Store ucciso fra ritiro e conferma; la coda che cambia nome; conferma vecchia; conferma oltre il consegnato | `B13`; `B14`; `B12`; `B11` |
| Mail uccisa fra scrittura e conferma; Mail chiusa più di 30 giorni; `gap` su una pagina già letta; `chat.pull` tagliato dal tetto | `B60`; `B40`; `B43`; `B06` |
| Server spento; tetto del giorno; casella piena | `B22`; `B23`; `B24` |
| Cambio di account; con un'operazione in volo; il sì tolto durante una chiamata; il sì tolto nello Store | `B52`; `B04`; `F10`, `K06`; `B50` |
| Uscita volontaria; uscita da remoto; con subito un nuovo accesso; due ordini; pulizia interrotta | `B51`; `B35`; `B36`; `B37`; `B38` |
| Chiave persa; database che non si apre adesso | solo Mail (Keystore): il finto non c'entra |
| Telefono mai sbloccato; voce sconosciuta; Mail vecchia e Store nuovo | `B55`; `B44`; `B56` |
| Stesso `mid` da due autori; stesso riferimento con un altro contenuto; `mid` riusato da Mail | `B58`; `B59`; `B17` |
| Citazione falsa; citazione di un messaggio non ancora arrivato; spunta prima del messaggio; lettura parziale su un altro dispositivo | solo Mail: `incoming(…, re = …)`, `receipt(…)`, `readElsewhere(…)` |
| Stato del gruppo vecchio rimandato | `G01` |
| Tolto e rimesso; uscita che scade; riavvio e ripristino con l'uscita da confermare | `G03`; `G04`; `G17` |
| Rito: parola sbagliata; due proposte insieme; sigillo dopo un ripristino; «Richiudi su questo telefono» | `S02`; `S05`; `S03`; `S07` |
| Ripristino mentre arrivano messaggi | solo Mail (la fusione): `incoming(…)` durante `backupGet` |
| Mail in tempo; Mail in ritardo; Mail cade fra conferma e notifica (e dopo aver mostrato); riserva con altro in arrivo | `B28`; `B29`; `B31`; `B33` |
| Blocco acceso con notifiche a schermo o in fila; Mail caduta durante la riscrittura | solo Mail (Robolectric): il finto dà le voci |
| Revoca prima e dopo il punto d'uscita; risposta con un `g` vecchio | `B02`; `B03`; `B01` |
| Pagina troppo grande; `chat.contacts` grande; avvio nuovo con lo Store che non risponde | `B06`; `B08`; `B39` |
| Ordine ricevuto con l'avviso perso; cancellazione insieme a backup e notifiche | `B36`; solo Mail (l'ordine dei lavori) |
| Persona nuova; Mail reinstallata | `B53`; `B54` |
| Store ucciso fra il registro dei `mid` e la coda in uscita; dopo «in coda» con le buste perse | `B19`; `B21` |
| Si perde solo l'archivio della coda; si perde solo lo stato; due `gap` sovrapposti | `B15`; `B16`; `B42` |
| Gruppo con alcune consegne fallite; destinatario tolto mentre aspetta | `B26`; `B27` |
| Messaggio con un'ora vecchia | solo Mail: `incoming(…, at = …)` |
| Pagina mista | `B32` |
| Risposta di `prepare` persa; processo caduto dopo aver usato il biglietto; byte in più; `cancel` dopo la partenza; file sigillato | `F02`; `F03`; `F04`; `F06`; `F09` |
| Sigillo su un telefono nuovo; `sigillo-ok` perso; dispositivo senza la chiave che scrive | `S03`; `S06`; `S01` |
| Primo backup senza ripristino; caduta a metà dell'indice; ripristino dopo revoca; nessuna chiave a Mail | `K04`; `K05`; `K06`; `K01` ed `E01` |

## Gli esempi, gli schemi, i campi vietati

- **Gli esempi** stanno in `src/main/resources/dev/antigravity/fluidengine/account/testing/esempi/`: un file per
  metodo (`chat.send.json`: richiesta di Mail e risposta dello Store) e uno per voce (`voce.message.json`, con un corpo
  per riga della tabella «Mail riceve» di § 1.6). Sono già ripuliti: nessuna chiave, nessuna casella, nessun codice
  `PMP-`. Gli id sono di 16 byte in base64url, come quelli di M-46; quando M-44 e M-46 fissano i loro vettori, i valori
  si allineano (la forma resta).
- **Gli schemi chiusi** (`ChatSchemas`): una forma per risposta e per voce, **un campo non previsto è un errore**.
  Controllano ogni esempio e, nel `FakeChatHarness`, ogni risposta vera (`CheckingTransport`): lo stesso trasporto,
  sopra il gestore vero, è la prova F7.C di § 1.6.
- **I campi vietati** (`ChatForbidden`): `key`, `card`, `chk`, `salt`, `kdf`, `mailbox`, `chatId`, `token`, `admin`,
  `root`, `word` e gli altri, ovunque; un `invite` che non è un nome opaco; ogni testo con `PMP-`.

## Sul gestore vero (F8.126, M-20)

Il corredo è fatto di classi astratte JUnit 4 (`ChatBaseContract`, `ChatFilesContract`, …). Le prove dello Store le
estendono e danno un `ChatContractHarness`: una `PampaChats` sopra il provider vero, una `ChatScene` sopra lo Store di
prova, e le capacità che il gestore sa già fare (gli scenari delle altre si saltano). Il controllo delle risposte si
mette con `CheckingTransport`. Il conto dei byte è `ChatWire.replyBytes`, in `engine-account`: la stessa funzione.

Uno Store che non fa ancora uno scenario lo dice con `ChatContractHarness.skip(codice)`: il motivo scritto, e lo
scenario risulta saltato (non verde). F8.126b: con `skipExample(metodo)` salta solo l'esempio di quel metodo in `E04`
(che prova tutti gli altri). Un harness che è `AutoCloseable` si chiude a fine scenario. Il primo Store vero è
`VeroChatHarness` in `engine-account-host` (`VeroBaseTest`, `VeroShapesTest`), sopra il gestore `PeopleChatMethods`
di [persone](persone.md); `FakeChatClock.onTick` lascia che la scena muova anche l'orologio dello Store.

`CorredoSmascheraTest` prova che il corredo prende un finto che sbaglia (non ripete `g`, fa uscire una chiave, ridà
voci confermate): le classi «Bugiardo» le fa girare solo lei.

## I limiti, scritti

- **I gruppi girano solo sul finto**: il gestore vero (M-20 con M-26) non c'è ancora. Il finto non ha una fila vera
  né firme: i conflitti, le file diverse, le righe di gettone e la ripresa sono comandi di scena che danno le voci e
  lo stato giusti.
- **Il motore finto non è crittografia**: il descrittore `sd` e le forme chiuse dei sigilli sono solo nascosti in
  base64; il rito confronta un'impronta della parola ripulita, senza Argon2id.
- **I numeri** (8 secondi della riserva, 7 giorni, 30 giorni, 10 minuti dei biglietti, 60 secondi delle sessioni) sono
  quelli del contratto, che alcuni segna come da misurare: si cambiano in un punto solo del finto.
- **Lo stato che dura vive nell'oggetto `FakeChatDisk`**, non su un file: per lo Store «riacceso» si ricostruisce il
  finto sullo stesso disco.

## Le prove

`FintoContrattoTest` (il corredo intero sul finto: `FintoBaseTest`, `FintoFilesTest`, `FintoGroupsTest`,
`FintoLiveTest`, `FintoSealTest`, `FintoBackupTest`, `FintoShapesTest`), `CorredoSmascheraTest`, `CatalogoScenariTest`
(questa pagina elenca tutti gli scenari e tutti i comandi di scena), `F8p125GruppiFintoTest` (le forme dei gruppi lette
sul filo come le vede Mail), `RiteMacchinaTest` e `RiteFintoTest` (il banco del rito sulla macchina sola, con le prove
al contrario, e sul finto; in `engine-people`: `RiteStoreTest`), `F8p115dFormeTest` (le voci `unsealed` e `waiting`
lette sul filo come le vede Mail), `F8p115eFormeTest` (`unsealed: null`, e `s` che manca fuori da `waiting`). In `engine-account`: `PampaChatsTest`,
`F8p125GruppiJsonTest`.

## File

`engine-account-testing/src/main/kotlin/dev/antigravity/fluidengine/account/testing/`: `ChatScene.kt` (scena, orologio,
guasti), `FakeChatStore.kt` (il motore e la base), `FakeChatFeatures.kt` (file, gruppi, presenza, sigilli, copia),
`FakeChatState.kt` (il disco), `FakeChatStreams.kt` (la porta dei flussi), `ChatContractHarness.kt`, `ProvaMail.kt`,
`ChatShapes.kt` (schemi e campi vietati), `ChatExamples.kt`, `ChatContractTest.kt`, le classi del corredo
(`ChatBaseContract.kt`, `ChatFilesContract.kt`, `ChatMoreContracts.kt`, `ChatShapesContract.kt`) e `RiteBench.kt` (il
banco del rito, la macchina sola e i casi).
