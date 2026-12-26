<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/account-host.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-account-host

Il motore dell'Account Pampa dentro **Pampa Store** (F10.4, `artifacts/ecosistema/account/b/architettura.md` § 9.5 e
`b/chiavi.md`). Lo usa solo lo Store: le altre app hanno [account](account.md), che chiede a lui. Pacchetto
`dev.antigravity.fluidengine.account.host`. **Opt-in**.

Dentro: il provider firmato, la sessione con la chiave del dispositivo, i token in memoria, la **custodia** della
chiave dei dati (epoche, porte, passaggio col QR, verifiche K8 e K9, due classi di chiavi), il codice di recupero, i
luoghi, l'aspetto comune e il backup dello Store. Tutta la crittografia e' Bouncy Castle (progetto, T9): HPKE «base»
con X25519, HKDF-SHA256 e AES-256-GCM, provata coi vettori dell'RFC 9180 e coi valori usciti dal codice del server.

Catalogo completo delle firme: [`../api/account-host.md`](../api/account-host.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| esporre l'account alle app | una sottoclasse di `AccountHostProvider` che da' un `AccountProtocolHandler` |
| esporre le persone alle app (F10.6) | `AccountProtocolHandler(…, people = PeopleProviderMethods(peopleClient))` di [persone](persone.md): solo alle app della tabella, solo con qualcuno dentro |
| esporre la Chat a Pampa Mail (F10.17) | `AccountProtocolHandler(…, chat = PeopleChatMethods(…))`, il gestore vero di [persone](persone.md) (F8.126, M-20): il provider controlla la capacità e annuncia la Chat solo a lei |
| un'app ha questa capacità? (ogni metodo `chat.*` e la porta dei file) | `AppPolicy.allowsCapability(pacchetto, capacità)`: l'unico controllo, a ogni chiamata |
| entrare, rinnovare, uscire | `AccountSession`: `adopt(risposta d'ingresso)`, `storeToken()`, `appToken(…)`, `signOut()`, `onRevoked(motivo)` |
| la sessione di recupero diventata normale (passkey aggiunta, Google collegato) | `AccountSession.promote()`, poi `CustodyService.ensureDeviceDoor()` |
| la prima cifratura, il codice di recupero, una porta | `CustodyService.startEncryption(codice)`, `createRecoveryCode()`, `addPrfDoor(…)` |
| il codice nuovo da rimostrare dopo un riavvio, una rete caduta o un'attesa di sicurezza (R2) | `pendingRecoveryCode()`; quando l'utente l'ha scritto, `recoveryCodeSeen()` |
| il «Ricomincia» delle chiavi (radice e porte nuove), col codice di recupero (R36 · ST-03, R37 · ST-10 e ST-11) | `CustodyService.reset(porte, codice)`; senza codice `reset(porte)`; il codice dopo un'attesa o un riavvio sta in `pendingRecoveryCode()` |
| ruotare la chiave dopo un «perso o rubato» | `CustodyService.rotate(EpochKind.LOST)` |
| ricevere in silenzio l'epoca creata da un altro dispositivo | `CustodyService.catchUp()`, con la porta del dispositivo (`ensureDeviceDoor`) |
| il telefono nuovo | `openWithDoor(DoorSecret.recovery(codice))` o `DoorSecret.fromPasskey(risultato)`; col QR `beginTransfer()` → `pollTransfer(offer)` ogni pochi secondi (`null` finché non c'è il sigillo) |
| le opzioni e la risposta della passkey | `StorePrf.assertionRequest(opzioni)` / `creationRequest(…)`, poi `FluidWebAuthnJson.readAssertion` (`engine-auth`) → `DoorSecret.fromPasskey` |
| il telefono vecchio nel passaggio | `TransferQr.parse(testo)` → `transferInfo(qr)` (la conferma) → `confirmTransfer(qr)` |
| le chiavi di un'app (`appKey`) | `CustodyService.appKey(pacchetto, scopo)` → `AppKeyOutcome` |
| la logica pura delle chiavi | `KeyCustody` (verifica, porte, epoche, passaggio) e `CustodyMath` (le formule, riga per riga) |
| dove si chiudono le chiavi sul telefono | `CustodyKeyring` sopra un `CustodyVault`: `AndroidKeystoreVault`, cioe' `KeystoreCustodyVault` sopra il `VaultKeystore` di `engine-vault` |
| la classe di ogni chiave (Q7) | `KeyClassPolicy.CHOICE` |
| il backup dello Store | `StoreBackupJob`, `BackupScheduler.schedule(context)`, l'`Application` che implementa `AccountHostOwner` |
| il tema comune (Store → Aspetto) | `AppearanceStore.setGlobal(mapOf("appearance.mode" to "dark", …))`; fra i dispositivi `AppearanceSync.sync()` |
| dire alle app che l'Account Pampa è chiuso o aperto (R39.4) | `AccountProtocolHandler(…, accountOpen = { … })` e l'avviso `state` quando cambia, sotto |
| avvisare le app di un cambio | `AccountChangedBroadcaster(context).send(listOf("appearance"))` (dal callback dei depositi) |
| avvisare **una** app che il relay ha scritto nei suoi `sync.data` (R36, FW-11, dal campanello FCM) | `AccountChangedBroadcaster(context).notifySyncData(pacchetto)`; in generale `sendTo(pacchetto, what)`. F10.9 · E-148: nell'engine non ha chiamanti, lo chiama lo Store dal campanello ([account-sync](account-sync.md), punto aperto) |
| far partire la sincronizzazione di un'app senza consenso (F10.9, Q-36) | cifratura partita e `CustodyService.refreshWorkKeys()` anche quando si installa un'app della tabella ([account-sync](account-sync.md), «Q-36») |
| la richiesta dei luoghi di un'app | `PlacesConsent.begin(PlacesConsent.callerOf(activity), wantsWrite(intent))` → `Ask.question` → `answer(ask, allow)` |
| «Chi usa i tuoi luoghi» nella pagina dell'account | `PlacesStore.decisions()`, `setAccess(pacchetto, PlaceAccess.NONE)` (revoca), `forget` (chiedi di nuovo) |
| i luoghi fra i dispositivi | `PlacesSync.sync()` (spazio `places` di `engine-sync`, cifrato con `K_com(places)`) |
| provare senza Keystore | `testing.MemoryCustodyVault` (bloccato, prima dello sblocco, chiave persa), o `KeystoreCustodyVault` sopra `MemoryVaultKeystore` di `engine-vault`; `testing.SoftwareDeviceKey` |

## Come funziona

**R5 C4 · Righe grandi.** Una raccolta che sincronizza file può costruire `AccountSyncRelay` con
`allowBlobs = true`. Sopra i 64 KB il relay invia misura e SHA-256 dei byte sigillati, in base64url senza
padding, poi carica gli stessi byte. Conferma l'invio dopo il caricamento. In lettura aspetta che il file sia
pronto prima di avanzare. I luoghi continuano a usare il relay per righe piccole.

Il Worker registra i file da togliere dal bucket nella stessa operazione che aggiorna le righe.
Il cron può riprovare se la cancellazione del backup più vecchio fallisce dopo il salvataggio del quarto.
Per il QR, lo Store registra l'attesa delle copie prima di mostrare il codice e la riprende all'avvio
appena trova anche la custodia salvata.

**Il provider** (`AccountHostProvider`). `exported="true"` **senza** `android:permission`, autorita'
`<applicationId>.account`, meta-data `dev.pampa.account.HOST = 1`. A ogni chiamata: la firma di chi chiama
(`checkSignatures(callingUid, myUid)`, altrimenti `SecurityException`, che l'app legge come «Store assente»), il
pacchetto da `getPackagesForUid` (dal sistema; un UID condiviso e' rifiutato), poi la tabella delle app (`AppPolicy`,
uguale a `contract/v1/apps.json`). `negotiate`, `state` e `appearance` rispondono a ogni app con la firma dello Store;
token, chiavi e luoghi solo a chi e' nella tabella, e solo per cio' che e' suo (K3). R36 · FW-12: un `token` o un
`appKey` riuscito porta anche `accountId`, lo stesso di `state`, letto prima e dopo il lavoro; se nel frattempo l'account
e' cambiato manca (come da uno Store di prima), e un no non lo porta mai. Lo Store ha `sync.places`,
`sync.backup` e, da F10.7, `sync.data`, per le copie della persona e della rubrica (raccolte `persona` e `rubrica`).
Da F10.14 nella tabella c'e' anche **Pampa Archive** (`AppPolicy.ARCHIVE`, `dev.pampa.archive`): pubblico `sync` con
`sync.data` (preferiti, etichette, elenco dei server) e `sync.backup`, niente luoghi ne' persone; e' la stessa riga di
`apps.json` del server dalla F10.14. La parte di Aria dell'archivio e' un'altra tabella (`AiAssistPolicy`, F10.13).

**R39.4 · L'account chiuso o aperto.** `AccountProtocolHandler` prende in coda `accountOpen: () -> Boolean? = { null }`, letto a
ogni risposta. Il valore va nel campo `accountOpen` di `state`, **solo quando nessuno è entrato**: chi è dentro riceve la
risposta di prima, intera. `null` (di serie) non scrive il campo.

```kotlin
AccountProtocolHandler(…, accountOpen = { catalog.engine.flags["accountOpen"] == true })
```

```json
{
  "signedIn": false,
  "accountOpen": false,
  "protocol": 1,
  "capabilities": ["state", "token", "google", "appearance", "appKey", "places", "backup", "open"]
}
```

- **Due regole diverse per «manca».** Nel catalogo dello Store un valore che manca vuol dire **chiuso**; nella risposta alle
  app un campo che manca vuol dire **come prima**, cioè aperto. Quindi lo Store lo scrive sempre, `true` o `false`, e non
  restituisce mai `null` quando il catalogo non lo dice.
- Dev'essere un booleano JSON: `"false"` tra virgolette, `0` o `null` valgono come se mancasse.
- **Quando il valore cambia** lo Store manda `AccountChangedBroadcaster(context).send(listOf(AccountProtocol.What.STATE))`: le
  app aperte rileggono subito, le altre al prossimo avvio.
- Se lo Store parte prima di aver letto il catalogo usa l'ultimo valore salvato, o chiuso.
- **Non è una difesa**: dice alle app che cosa mostrare. Il cancello vero è l'ingresso dello Store e il server.

Un'app con l'engine di prima ignora il campo e mostra la riga di sempre. Una con la R39.4 non si fida della sua copia
locale: finché `state` non risponde, o risponde `unavailable`, chi è fuori non vede l'invito. Gli esempi condivisi sono in `esempi/state.json` di
[account-testing](account-testing.md). Il costruttore della R39.3 resta per i binari già compilati; **da Java**, dove i valori di serie non ci sono,
`new AccountProtocolHandler(…)` vuole l'undicesimo argomento (`() -> null` per non dirlo).

**F10.9 · Il relay e' comune.** `AccountSyncRelay` (i luoghi) tiene le sue firme e passa dal relay di
[account-sync](account-sync.md) (`PampaSyncRelay`, col cliente dello Store adattato da `asPampaServer`): lo stesso che le
app usano per i loro `sync.data`. Una sola differenza per lo Store: `507 quota_exceeded` dice
`SyncFailure.QuotaExceeded` («spazio pieno») e non piu' `Offline`, e `507 storage_full` aspetta (`RetryLater`).
F10.9 · R-08 · `token` accetta `AccountProtocol.KEY_REJECTED_TOKEN`: l'impronta di un token che il server ha rifiutato
all'app. Se e' quello in cache, `AccountSession.appToken` lo dimentica (`TokenCache.forgetIf`) e ne chiede uno nuovo;
un'impronta diversa non cambia niente. Senza, lo Store ridava lo stesso token fino alla scadenza.

**Q-36: cosa deve fare lo Store** (F10.9; il codice dello Store e' un pacchetto a parte). Il token non ha passi di
consenso (tabella, firma, nessun «Scollega»). Le chiavi si': `CustodyService.appKey` risponde `NoE2e` senza la cifratura
partita e `Locked` sia col telefono non ancora sbloccato **sia quando le chiavi di lavoro dell'app non sono mai state
ricavate** (R-07): sul filo e' lo stesso `locked`. Nell'engine `CustodyService.refreshWorkKeys()` non ha chiamanti. Perche'
la sincronizzazione e il backup di un'app partano al login (Q-36) lo Store deve:
1. **far partire la cifratura all'ingresso**, se non c'e' (il codice di recupero): senza, `NoE2e`, niente sincronizzazione
   e niente backup;
2. **chiamare `CustodyService.refreshWorkKeys()`**: quando un'app della tabella viene installata o aggiornata
   (`PACKAGE_ADDED`, `PACKAGE_REPLACED`, e subito dopo un'installazione fatta dallo Store); al primo sblocco dopo
   l'accensione (`ACTION_USER_PRESENT` o `USER_UNLOCKED`) se l'ultima chiamata ha risposto `false` (madre chiusa);
   quando cambia la tabella delle app (un aggiornamento dello Store); a ogni epoca nuova. Con `false`, ricordarsi di
   riprovare allo sblocco. (`refreshWorkKeys` oggi prende solo `CustodyLockedException`: una `CustodyKeyLostException`
   sale, e lo Store la tratta come la porta da riaprire.)
3. **mandare poi l'avviso `keys`** alle app (`AccountChangedBroadcaster.send(listOf(AccountProtocol.What.KEYS))`), cosi'
   il sigillo e il backup riprovano subito invece di aspettare il giro dopo;
4. **mandare `notifySyncData(pacchetto)` dal campanello FCM** quando il relay scrive in una raccolta `sync.data` di
   un'app (E-148: nell'engine non ha chiamanti).

Lo Store include anche `engine-account-sync` (lo vuole `engine-account-host` dalla F10.9): va rilanciato
`engine-install.ps1`. I dettagli lato app in [account-sync](account-sync.md).

**Fluid Keyboard (F8.63, K-03 della tastiera).** `AppPolicy.KEYBOARD` (`dev.pampa.keyboard`): pubblico `sync` con
`sync.data` per i suoi due spazi di `engine-sync` (le raccolte `keyboard.words`, il dizionario personale con le parole
promosse e bloccate, e `keyboard.shortcuts`, le scorciatoie) e `sync.backup` per le impostazioni; niente luoghi,
persone, Notes, Google o Chat; la `.debug` solo con lo Store di sviluppo. **Gli spazi non si dichiarano uno per uno**: il
server da' a `sync.data` ogni raccolta (minuscole, cifre, `_ . -`, al piu' 64 caratteri) tranne `places`, che e' dello
Store, e le righe sono separate per account, pacchetto e raccolta. **Quanto possono essere grandi** (i tetti del server,
`src/config.ts`): 20 MB sigillati per app **in tutto** (tutte le sue raccolte insieme), 50 MB per account sommando le app;
una riga fino a 64 KB (oltre, solo una raccolta che usa le righe grandi, fino a 10 MB); il backup a parte, 5 MB per app e
gli ultimi 3. **Le modifiche a gruppi si**: `POST /v1/sync/{raccolta}` prende da 1 a **40 righe** per invio (1 MB al
piu', 60 invii al minuto per dispositivo) con la chiave d'idempotenza, in un'operazione sola sul database; una riga in
conflitto torna da sola e le altre passano; se il gruppo sfora il tetto dei 20 MB non passa nessuna. `engine-sync` manda
di serie 100 righe: chi parla col server mette `SyncConfig(pushBatchSize = 40)`, come i luoghi dello Store. L'aspetto
comune le arriva come a ogni app firmata dallo Store (`appearance`, anche fuori dalla tabella). La riga va aggiunta anche
nell'`apps.json` del server (lavoro per Pampa-account). La parte di Aria della tastiera e' in `AiAssistPolicy` ([ai-bridge](ai-bridge.md)).

**Le capacita' della Chat (F10.17, M-18 e S7).** In `AppPolicy.AppEntry` c'e' `capabilities`: le sei `chat*` di
[account](account.md) le ha **solo Pampa Mail** (`dev.pampa.mail`; le `.debug` e `.dev` solo nello Store di sviluppo).
Il campo sta **solo nella tabella del telefono**, come i luoghi: riguarda il canale fra due app, e in `apps.json` non
c'e'. A ogni `chat.*` il gestore controlla, dopo firma e pacchetto, `allowsCapability` con la capacita' del metodo (una
figlia vale solo insieme alla base): chi non l'ha riceve `not_allowed`, anche senza account e anche se lo Store la Chat
non l'ha ancora. Le capacita' `chat*` si annunciano solo a chi le ha e solo se c'e' un gestore; per le altre app le
risposte restano identiche. Pampa Mail **non ha piu' il pubblico `persone`** (S7: sul server dal ramo `f7-chat-s7`, e un
token emesso prima viene rifiutato) e le resta il suo backup (`sync.backup`). Le chiavi comuni (`places`, `rubrica`,
`persona`) sono solo dello Store: nessuna porta del provider le da' a un'app, e `appKey` da' a ognuno solo le chiavi sue.

**Il gestore vero della Chat (F8.126, M-20).** È `PeopleChatMethods` di [persone](persone.md): lo Store lo crea con un
`PeopleChatHost` scritto sopra la sessione (chi è dentro e il segno dell'ingresso, la persona, l'ora d'installazione di
Mail, il campanello, l'avviso `chat`) e lo passa come `chat`. Il provider fa i controlli 1–3 del § 1.2 (firma, pacchetto
dall'UID, capacità), il gestore il resto. **Un metodo che non c'è** risponde `{ok: false, reason: "unknown_method",
error: …}`: il `reason` al primo livello è nuovo (il contratto della Chat lo vuole per ogni metodo), il vecchio `error`
resta. Vale anche per un `chat.*` di Mail a uno Store senza gestore.

F8.126b · Il gestore misura le sue risposte contando anche `protocol` e `capabilities`, che il provider aggiunge a ogni
risposta. Lo Store lo collega al cliente delle persone con `chat.attach(client)` appena lo crea, anche nel lavoro di
WorkManager. Così prima del primo svuotamento la riconciliazione gira da sola. `PeopleChatHost.session()` legge
account, ingresso e persona insieme; il segno dell'ingresso sono 16 byte a caso salvati con la sessione.

**Backup e allegati delle raccolte (R4).** Il Worker conserva i byte del primo salvataggio accettato. Un backup
ripetuto con lo stesso numero riceve ancora `409 backup_order` e si può scaricare la copia accettata. Per un allegato,
il tentativo che rende pronta la versione pubblica la sua chiave R2 insieme a `ready`. Un tentativo concorrente
respinto può rimuovere soltanto il proprio oggetto.

**La sessione.** Il token di rinnovo sta solo nel file della sessione (`SessionStore`), chiuso con la cassaforte e
dentro `noBackupFilesDir`: escluso dal backup di Android. Ogni rinnovo porta la **prova del dispositivo**
(`DeviceProof`, JWS ES256 con la chiave P-256 del Keystore, `rth` = hash del token di rinnovo, `iat` dall'ora del
server). I token stanno in memoria (`TokenCache`), con l'orologio monotono. `session_revoked` con motivo `remote`,
`lost` o `all` cancella chiavi **e** copie e avvisa le app con `wiped`; l'uscita volontaria cancella solo le chiavi.
Ogni entrata (`adopt`) e ogni uscita cambiano una **generazione** (R2): un rinnovo o un token d'app partiti prima del
cambio non entrano in cache e non puliscono la sessione nuova; chi li aspettava riprova una volta con quella nuova. Un
`unauthorized` sul token di un'app toglie dalla cache il token dello Store e rinnova una volta. La chiave del
dispositivo nasce una volta sola (cerca-o-genera sotto un lucchetto) e la pubblica si rilegge sempre dal Keystore.
Si rifà solo se quella di prima di sicuro non c'è o è persa (R39.5, IA-2): un Keystore che non risponde dà `IOException`,
come senza rete, e si riprova. Prima ne nasceva una nuova, e il server rifiutava ogni rinnovo dopo.
Lo stato che vedono lo Store e le app (`state`) si pubblica sotto lo stesso lucchetto che scrive la sessione (R3):
`adopt`, `promote` e `restore` nello stesso giro, l'uscita dopo le chiavi. Un'uscita lenta usa il token della sessione
che l'ha avviata e cancella sessione e chiavi solo se la generazione è ancora quella (R4). Il controllo e la pulizia
si svolgono sotto lo stesso lucchetto di `adopt`.
Così `promote` non rimette in vista il conto di prima quando un'entrata con un altro account gli passa in mezzo.

**La custodia** (`KeyCustody`, logica pura). La chiave dei dati `CD` a epoche, nata sul telefono. Le porte (il codice
di recupero, ogni passkey col PRF) sono coppie X25519 ricavate dal segreto; sul server vanno solo pubblica, sale,
sigilli HPKE, il tag (K8) e il `check` della radice (K9). Prima di usare qualunque cosa del server, la custodia
verifica: la catena dei `link` col tipo dentro, i tag all'epoca di riferimento giusta (dopo un «perso o rubato» solo
quelli nuovi, S11), le porte che conosceva, l'epoca che non torna indietro. Dal server ostile si accorge sempre.
Aprendo una porta (o il passaggio) prende **solo** le epoche della catena dichiarata, una per epoca e di 32 byte (R2):
per sigillare verso la pubblica di una porta non serve nessun segreto, e un sigillo in più fuori dalla catena sarebbe una
chiave dei dati scelta dal server.

**Il lavoro a metà** (R2, `in-sospeso.bin` in classe madre). Il codice di recupero nuovo e la prima custodia, con le
richieste già pronte e le loro chiavi d'idempotenza, si chiudono **prima** di partire. Se la rete cade dopo che il
server ha detto sì, o lo Store muore, la chiamata dopo (`createRecoveryCode`, `startEncryption` con lo stesso codice)
rimanda **le stesse** richieste invece di far nascere un altro codice o un'altra chiave; se il server è già partito con
quella chiave, la si tiene. Il codice resta in `pendingRecoveryCode()` finché l'utente non l'ha visto
(`recoveryCodeSeen()`), anche dopo un'attesa di sicurezza (`waiting`): è il codice che varrà. Lo Store prende il codice
da mostrare da lì (`pendingRecoveryCode() ?: RecoveryCode.generate()`): una prima cifratura rimasta a metà con un codice
diverso, che il server ha già in parte, è `IllegalStateException`. Fino alla fine `hasCustody` è falso, e niente di
cifrato parte (K2).

**Il «Ricomincia» delle chiavi** (R36 · ST-03, R37 · ST-10 e ST-11). `CustodyService.reset(doors, code)` fa una radice e
delle porte nuove (epoca nuova di tipo `reset`) e tiene il lavoro nello stesso `in-sospeso.bin`, con la richiesta e la
sua `Idempotency-Key`. Finché c'è, `createRecoveryCode` e `startEncryption` si rifiutano (`IllegalStateException`).
`code` è il codice di recupero che lo Store ha messo fra le porte: dopo un `202 waiting` o un riavvio lo ridà
`pendingRecoveryCode()`, senza un secondo `createRecoveryCode()`; a ripristino riuscito non resta in sospeso, e alla
ripresa vale quello salvato. Un codice che non è di nessuna porta è `IllegalArgumentException`. La firma
`reset(doors)` resta, senza codice. Se il server dice no **per sempre**, il sospeso si toglie e l'errore esce: un 4xx
che non sia `401`, `408`, `426`, `429`, `reauth_required` o `suspended`, e un `409` solo con un motivo diverso da
`pending_action` (`epoch_changed`, quando un altro dispositivo ruota la chiave nello stesso momento, o
`no_recovery_code`). Con `reauth_required`, `202 waiting`, `401`, `429`, i 5xx o la rete, il sospeso resta, e la
ripresa rimanda lo stesso corpo.

**Le porte dei dispositivi** (`device:<deviceId>`, contratto `e2e.json`, `deviceDoor`). Ogni dispositivo dentro crea la
sua porta appena ha la chiave (dopo il PRF, il codice o il QR): 32 byte casuali che restano nella sua custodia, in classe
madre. Chi ruota sigilla l'epoca nuova per tutte le porte, quindi anche per gli altri dispositivi, che la aprono in
silenzio (`catchUp`) con gli stessi controlli di una porta; il dispositivo fatto uscire perde la sua porta sul server
nello stesso istante. Non contano per K2. Le porte degli altri dispositivi possono sparire (escono): non e' un segnale;
il codice, le passkey e la porta di questo dispositivo, se spariscono, si'. R36: a cifratura partita uno stato del server
con le sole porte dei dispositivi e' scoperto (`verifyTags`, «nessuna porta fuori dai dispositivi (K2)»): il server vero
non toglie mai l'ultima porta vera (`last_door`), e ruotare su quello stato sigillerebbe l'epoca nuova solo per i
telefoni. Senza porta del dispositivo resta
`CustodyBehindException`, e ci si rimette in pari con una porta vera o col passaggio.

**Il codice di recupero** (`RecoveryCode`). Lo genera il telefono: 128 bit, base32 in gruppi da cinque. Ne nascono due
valori indipendenti: `auth` (l'unico che va al server) e il seme della porta, che resta qui (critica S1). `toString`
lo copre; `parse` perdona minuscole, spazi e `0/1/8` al posto di `O/I/B`.

**Il passaggio col QR** (critica S2). Il nuovo mostra `{ transferId, N, s }`; il vecchio lo inquadra, conferma, sigilla
tutte le epoche verso `N` (HPKE base) e aggiunge `mac` col segreto `s`. Il server non vede ne' `N` ne' `s`. Il nuovo
chiede il sigillo con `pollTransfer(offer)`: `null` finche' il server risponde `waiting` (l'offerta resta buona),
`TransferEndedException` se il passaggio e' stato rifiutato o il sigillo gia' ritirato e confermato.
`completeTransfer` e' la stessa cosa, ma senza sigillo lancia `TransferPendingException` (F10.7; prima cadeva con un
`NullPointerException`). Dopo il ritiro il sigillo lo tiene anche l'offerta, finche' la chiave non e' chiusa nel
Keystore (R3): se la rete cade nella lettura delle chiavi, o il Keystore non scrive, l'eccezione esce ma l'offerta resta
buona, e lo Store richiama `pollTransfer` con la stessa offerta, senza un QR nuovo. Una verifica che non torna la
chiude. Dal F10.7b (R3-S2, difetto 11) anche il server tiene il sigillo finche' il telefono nuovo non conferma di
averlo chiuso nel Keystore, o fino ai 10 minuti: la conferma (`POST /v1/keys/transfers/{id}/received`) la manda
`CustodyService` da se', dopo il salvataggio. Cosi' anche la risposta persa proprio nel ritiro si chiude con lo stesso
QR. Resta il processo ucciso prima della custodia: `n` e `s` stanno solo in memoria, e serve un QR nuovo. Con un server
di prima di F10.7b la conferma risponde 404, e il passaggio riesce lo stesso.

**R4 · Il passaggio è concluso quando la custodia è salvata.** L'engine prova a scrivere la porta del dispositivo
dopo il salvataggio. Se la richiesta di scrittura fallisce, `pollTransfer` restituisce la custodia già aperta.
Una custodia senza `deviceDoorId` conserva su disco la condizione per il prossimo tentativo. Lo Store chiama
`ensureDeviceDoor` alla successiva prova forte dello stesso account, anche dopo un riavvio.

**R4 · «Non sono io».** Il telefono vecchio chiama `CustodyService.refuseTransfer(qr)`. Al server va il numero del
passaggio. La rotta registra l'evento e restituisce l'id del telefono nuovo. Il telefono nuovo riceve `refused` al
prossimo controllo e chiude il QR. Sul vecchio lo Store offre di far uscire il dispositivo con una nuova prova forte.

**La sessione di recupero** (`SessionKind.RECOVERY`, entrata col codice). Il server la tiene ridotta (`b\api.md` § 2)
finche' non si aggiunge una passkey o si collega Google, e non le lascia scrivere la porta del dispositivo
(`not_this_device`): `openWithDoor` allora apre e chiude la chiave dei dati ma salta quella porta. Quando la sessione
diventa normale, lo Store chiama `AccountSession.promote()` (le app vedono `sessionKind = full`) e poi
`ensureDeviceDoor()` (F10.7).

**Le due classi** (K10, **Q7 in attesa**: `KeyClassPolicy`). Con la raccomandazione A: «consegna» (dopo il primo
sblocco, anche a telefono bloccato) per la chiave del dispositivo, la sessione e le chiavi di lavoro gia' ricavate;
«madre» (solo sbloccato) per la chiave dei dati e la radice della persona. `CustodyKeyring` ricava le chiavi di lavoro a
telefono sbloccato e le legge in sottofondo senza mai aprire la madre.

**L'aspetto comune (F10.8)** (`AppearanceStore`). Risponde anche senza account. Scrive solo lo Store: il tema comune
(`setGlobal`, dalla pagina Aspetto) e le eccezioni delle app (`setException`, dal metodo `setAppearance`). Le chiavi e i
valori sono quelli del contratto (`PrefsContract`, confrontato con `prefs.json`): una scelta che il server
rifiuterebbe non nasce. Dal F10.8b `appearance.glass` è la chiarezza del vetro, un numero da 0 a 1 a passi di 0,01, e
`appearance.accent` accetta, oltre a `#rrggbb`, le parole `app` e `system` (le `keywords` del tipo `color`). Ogni campo porta l'**orologio logico ibrido** di chi l'ha scritto (`SyncClock` di
`engine-sync`, nel formato del server `ms-contatore-nodo`): fra i dispositivi vince, campo per campo, il più recente,
anche con gli orologi sfasati; un'eccezione tolta è una lapide col suo orologio. `AppearanceSync` legge `GET
/v1/prefs?since=`, fonde, poi manda solo le chiavi che il server annuncia (critica M1); una riga rifiutata per
l'orologio (`bad_hlc`, telefono avanti di oltre un giorno) rinasce all'ora del server e riparte.

**I luoghi (F10.8)** (`PlacesStore`, `PlacesConsent`, `PlacesSync`). I luoghi sono uno spazio di `engine-sync`, uno per
riga con id casuale, e il registro è un blob chiuso con la cassaforte (`BlobSyncStore`). **La cassaforte dei luoghi è
sua**, con un prefisso d'alias diverso dalla custodia: l'uscita volontaria cancella le chiavi della custodia, non i
luoghi (R1); solo un'uscita da remoto li cancella (`PlacesStore.wipe()`). Il permesso: mancante = mai chiesto, `NONE`
scritto = negato; la domanda è dello Store (`PlacesConsent`), dopo un «no» non si ripete. Fra i dispositivi viaggiano
sopra `/v1/sync/places` (ambito `sync.places`, solo dello Store) con `K_com(places)` e i dati associati del contratto
(`AccountSyncRelay`, `PlacesSealer`). Due creazioni dello stesso luogo senza vedersi lasciano la più recente.
Da R4 C-1, dopo la potatura delle cancellazioni il Worker segnala i cursori vecchi e il relay rilegge i luoghi
in tutte le pagine. La cancellazione prevale anche sulle modifiche fatte mentre il dispositivo era offline.

**I file dei luoghi e dell'aspetto** (R1 e R2). Si scrivono accanto e poi si scambiano, come la custodia e la sessione:
un processo che muore a metà lascia il file di prima. Un file che non si apre più (una chiave persa, un file a metà)
si mette da parte accanto (`<nome>.rotto-<ora>`) e si riparte: i permessi «mai chiesti», il registro dei luoghi vuoto
(con l'account tornano dal server), l'aspetto di serie. `PlacesStore.setAside` e `AppearanceStore.setAside` lo dicono
allo Store; con la classe chiusa (prima del primo sblocco) non si tocca niente. L'uscita da remoto cancella anche i file
messi da parte. Le scelte dei luoghi si leggono e si riscrivono sotto lo stesso lucchetto: due scelte insieme restano
tutte e due.

**«Non c'è» solo se è certo** (R39.5, IA-1). Luoghi, aspetto, custodia, codice in sospeso e sessione leggono con
`readOrAbsent` ([foundation](foundation.md)): `null` solo se il file manca davvero, `IOException` se il disco non risponde.
Prima ogni errore valeva «è nuovo», e la scrittura dopo copriva il file buono. `CustodyKeyring.hasCustody` è falso solo se la
custodia di sicuro non c'è.

**La sessione che non si legge** (R39.5, IA-1). `HostSession.SignedOut` vuol dire una cosa sola: **è certo** che nessuno è
dentro. Quando il file della sessione c'è ma non si legge, `restore()` dà `HostSession.Unreadable(why)`:

| `why` | che cosa è successo | che cosa fa lo Store |
|---|---|---|
| `LOCKED` | il telefono non è ancora stato sbloccato dall'accensione | richiama `restore()` dopo lo sblocco |
| `RETRY` | il disco o il Keystore non rispondono adesso | richiama `restore()` fra poco, o al ritorno in primo piano; se dura, offre anche «rientra» |
| `LOST` | la chiave è persa, o il file è rovinato o rimasto vuoto | dice «rientra nell'account»: `adopt` funziona da qui |

**In nessuno dei tre si cancella qualcosa**: persona, rubrica, gruppi e sigilli si tolgono solo quando la persona è uscita, o
quando l'ha fatta uscire il server. Un'eliminazione rimasta a metà si finisce solo se c'è un segno scritto che era stata
chiesta, mai deducendola da un file o da una chiave che non si vede. Un `when` completo su `HostSession` va completato con
questo caso. **Attenzione a `state as? HostSession.SignedIn`**: compila lo stesso, e su `Unreadable` dà `null` come su «uscito».
Chi da lì cancella si ferma prima, con `if (state is HostSession.Unreadable) return`.
Alle app il provider risponde `unavailable`: tengono lo stato che sapevano e non staccano la sincronizzazione. Anche per ogni
`chat.*`, senza chiedere al gestore della Chat: Mail tiene il suo permesso e riprova.

- **Dal filo principale** una chiave che sembra persa dà prima `RETRY`: per esserne certi serve un secondo, e lì non si aspetta.
  Una `restore()` fuori da quel filo, o un secondo dopo, dice `LOST`. La chiave del dispositivo (`AndroidKeystoreDeviceKey`)
  fa lo stesso con `IOException`.
- **Rileggere.** Lo stato lo cambia solo `restore()`, e non avvisa nessuno: niente nell'engine rilegge da sé. Se si torna dentro
  lo Store ricollega le persone e la Chat **come all'avvio** (è la stessa entrata, non una nuova), e per ultimo avvisa le app con
  `state`. Nel mezzo `PeopleChatHost.session()` lancia `IOException`, non `null`: `null` vuol dire «nessuno è entrato».
- **Rientrare.** `adopt` funziona da ognuno dei tre e non toglie nessun file: custodia, persone e luoghi restano. Quello che
  era chiuso con una chiave persa non si apre più comunque: va accanto, e si riprende dal server. Se quella chiave c'è ancora
  col suo nome, `KeystoreCustodyVault.seal` la sostituisce: prima il rientro falliva ogni volta. Se invece il Keystore
  continua a non rispondere anche a chi scrive, `adopt` dà `IOException`: si riprova. L'ultima strada è `signOut()`, che toglie la
  custodia da questo telefono: solo se la persona lo sceglie, sapendo che per riaprire i dati servirà una porta (il codice di
  recupero, una passkey, un altro telefono).
- **Il backup.** `StoreBackupJob.run()` risponde `Locked`, e WorkManager riprova. `AccountHostOwner.storeBackupJob()` deve dare il
  lavoro anche in `Unreadable`: un `null` lo chiude come riuscito.
- **A metà.** Se la sessione smette di leggersi mentre lo Store è dentro, lo stato resta `SignedIn` fino al prossimo `restore()`, e
  i lavori lo dicono da sé: `PlacesSync` e `AppearanceSync` rispondono `Locked`, `appToken` `Offline` (chiusa) o `Unavailable`
  (persa).

**Gli avvisi alle app (F10.8)** (`AccountChangedBroadcaster`). Un broadcast esplicito per app, solo a quelle col
ricevitore di `engine-account` **e la firma dello Store**. Il manifest del modulo porta la `<queries>` per vederle.
R36 · FW-11: `sendTo(pacchetto, what)` manda l'avviso a una sola app, con le stesse regole (ricevitore, firma, mai allo
Store, solo `wiped` sveglia le app ferme); `notifySyncData(pacchetto)` e' l'avviso `sync.data` quando il relay scrive
in una collezione di quell'app, senza dati personali dentro (solo `what`).

**Il Keystore** (`KeystoreCustodyVault`, e `AndroidKeystoreVault` per lo Store). Passa dalla cassaforte dell'engine
(`engine-vault`, F8.23): una chiave AES-256-GCM per classe, creata con `VaultKeySpec` (`VaultKeyAuth.None`) e usata con
`aesEncrypt`/`aesDecrypt`; il file e' `nonce(12) ‖ testo cifrato ‖ tag`. La madre ha `unlockedDeviceRequired` solo da
Android 15: la pagina di `KeyGenParameterSpec.Builder` dice che su Android 9–14 queste chiavi si cancellavano togliendo
il blocco schermo e non si creavano senza. Sotto, il controllo «bloccato» lo fa il codice
(`KeyguardManager.isDeviceLocked`). StrongBox di serie solo per la madre (il ripiego sul TEE lo fa `engine-vault`). Gli
errori della cassaforte diventano quelli della custodia: `Invalidated` → `CustodyKeyLostException` (lo Store riapre da
una porta), `NeedsAuthentication` → `CustodyLockedException`, `Corrupt` → `PampaCryptoException`.
Sul Tab S9 (Android 16, 25/11): TEE ~8 ms a chiusura o apertura, StrongBox ~120 ms; la madre si usa di rado.

**Letture temporaneamente indisponibili (R4).** La custodia espone un errore del Keystore come `IOException`.
I luoghi tengono i file originali per la prossima lettura. Il file in chiaro dell'aspetto segue la stessa regola
per un errore di I/O. Il client tiene l'ultimo aspetto ricevuto anche quando il provider risponde che è indisponibile. I dati corrotti e le chiavi perse continuano a passare dal recupero con `setAside`.
Durante un guasto passeggero, `appKey` risponde `locked`. Il provider risponde `unavailable` per le operazioni
dei luoghi che al momento non riesce a completare.

**Identificativi della Chat (M-46).** Lo Store legge il segreto dal file della persona in classe consegna. Per un
profilo creato prima di M-46 c'è una migrazione al primo uso a telefono sbloccato, perché serve la radice in classe
madre. Prima del primo sblocco e durante l'attesa della migrazione il gestore traduce `PersonLockedException` in
`locked`. Le risposte identificano persone e conversazioni con gli id di Mail. Le chiavi di servizio restano nello Store.

## I limiti, scritti

- **La rimessa in pari vuole la madre**: si fa a telefono sbloccato, al primo sblocco dopo una rotazione.
- **Il PRF** lo fa `engine-auth` (`FluidWebAuthnJson` con `FluidPrfInput.PampaV1`, uguale a `PampaLabels.prfInput()`):
  `StorePrf` e' la porta dello Store, e `AccountServerClient.call` rifiuta un corpo che porta ancora un'uscita del PRF.
- **Le persone** (radice e chiavi di lavoro, `K_com(persona)`) hanno le chiavi pronte nel portachiavi; il resto e' F10.6.
- **Le schermate** sono dello Store (F10.7, F10.11): anche la pagina della richiesta dei luoghi, che qui ha la logica.
- **Quando sincronizzare** tema e luoghi lo decide lo Store (F10.7): dopo un cambio, all'apertura, al rinnovo.

## Le prove

- `HpkeVectorsTest`: RFC 9180 A.1.1 e la suite di Pampa (AES-256-GCM) coi vettori CFRG, 257 cifrature e gli export.
- `ServerInteropTest`: auth, semi, pubbliche, tag, check, link, chiavi delle app, sigilli, buste e passaggio fatti dal
  codice del server Pampa-account.
- `KeyCustodyBenchTest`: il banco di `b/chiavi.md` § 11 voce per voce (telefono perso in ogni riga, server ostile, tre
  rotazioni, due porte, PRF diverso, niente segreti, passaggio ostile e il promemoria delle tre parole, PRF dello Store,
  tag dopo un furto).
- `DeviceDoorBenchTest`: la voce 14, le porte dei dispositivi (il furto, il tablet che si rimette in pari, K2, il server
  che inventa, cambia o toglie una porta, il segreto che non parte). `KeyCustodyR36Test`: K2 anche in lettura (lo stato
  con le sole porte dei dispositivi rifiutato prima di ruotare e nel rimettersi in pari).
- `ContractFormatsTest`: i tipi di porta, la testa `PBK1` e il QR del passaggio contro `e2e.json`.
- `CustodyKeyringTest`: le due classi nelle tre risposte a Q7, il Keystore perso, prima del primo sblocco, l'uscita.
- `CustodyResetPendingR37Test` (R37 · ST-10: i 4xx definitivi come `409 epoch_changed` liberano il sospeso, `reauth_required`, `202 waiting`, `401`, `429`, `426` e i 5xx lo lasciano e la ripresa rimanda lo stesso corpo) e `CustodyResetCodeR37Test` (R37 · ST-11: il codice del «Ricomincia» dopo l'attesa e il riavvio, la firma di prima e quella nuova al bytecode).
- `KeystoreCustodyVaultTest`: l'adattatore sopra `MemoryVaultKeystore` (le ricette delle classi, bloccato, chiave
  persa, file toccato, `NeedsAuthentication`, la custodia intera).
- `AccountSessionTest` (su HTTP con MockWebServer): la prova del dispositivo verificata, i token, le uscite, il
  passaggio fra due telefoni, il server ostile, niente segreti in intestazioni e corpi.
- `AccountHostProviderTest` (Robolectric): firme diverse a ogni metodo, UID condiviso, K3, luoghi, `wiped`; da F10.14
  Pampa Archive dallo Store (i token `sync` coi suoi due ambiti, le sue chiavi dell'app e del backup, niente luoghi);
  R36 · FW-12 `accountId` in `token` e `appKey`, andata e ritorno. `SyncDataNoticeFw11Test` (Robolectric): `sync.data`
  solo all'app della collezione, solo `what` dentro. `AppPolicyTest`: le tre copie di `apps.json` uguali.
- F10.17 (M-18): `M18ChatPolicyTest` (le capacita' solo a Mail e alle sue varianti di sviluppo, la capacita' di ogni
  metodo, Mail senza `persone`, le altre app come prima); `M18ChatProviderTest` (Robolectric: `not_allowed` a ogni
  altra app su ogni `chat.*`, le capacita' annunciate solo a Mail, il controllo a ogni chiamata, `unavailable` senza
  `capabilities`, le altre app con le stesse risposte con e senza la Chat); `M18ChatKeysTest`, la prova **delle porte
  generiche**: ogni app bussa a ogni metodo del provider (e alle porte di Android) con una persona vera dentro, e in
  nessuna risposta compare una chiave della rubrica, delle conversazioni, dei gruppi o di un'altra app. **Chi aggiunge
  una chiave della Chat la mette li' e la riesegue** (M-25, M-27, M-41, M-46); un metodo nuovo la fa cadere finche'
  non dice come si bussa. F8.115 (M-41) l'ha rifatta coi sigilli: un sigillo attivo fra la persona e un contatto, con un
  messaggio sigillato; lo Store passa `chat.seal.*` al rito vero di `engine-people` (`PeopleChatSeals`), sopra il
  gestore vero per il resto finché M-20 non collega il rito, e Mail bussa anche con la parola giusta e col descrittore. Fra i segreti ci sono le chiavi dei sigilli, la chiave dei descrittori,
  la parola e la sua `K`, il sale e le prove (Mail li riceve solo chiusi in `sd`).
- F8.126 (M-20): `VeroBaseTest` e `VeroShapesTest` (Robolectric), il corredo del contratto di
  [account-testing](account-testing.md) sul **gestore vero**: `VeroChatHarness` mette insieme provider, sessione e
  persone vere (su `FakePeopleServer`) e la Mail di prova (`PampaChats` con `CheckingTransport`); gli scenari che il
  gestore non fa ancora si saltano per nome, col motivo (`VeroChatHarness.SKIPS`, che si accorcia a ogni passo). Dal
  passo 2 l'imbracatura fa girare anche le buste: dopo ogni azione della scena, prima di ogni chiamata e a ogni scatto
  dell'orologio i telefoni degli altri mandano e ritirano, e lo Store riconcilia, manda e ritira con lo smistamento
  vero (come il pump del finto). Dal passo 3 ogni telefono dello Store ha anche un tablet, un secondo dispositivo
  dello stesso account, per le copie e le letture fatte altrove; il nome delle app nelle card viene dalla tabella
  delle app. «Ricomincia» chiude la casella di prima e fa una persona nuova sullo stesso account. `M18ChatKeysTest`
  gira col gestore vero acceso, il sì dato a Mail, un messaggio vero ricevuto, un `chat.send` e un `chat.read` veri;
  il `g` di Mail è un segreto per le altre app.
- F8.126b: `VeroF8126bTest` (Robolectric), B06 con testi che una busta vera può portare: 60 messaggi da 16 380 byte in
  UTF-8, a pagine tutte sotto i 256 KB col provider vero. Lo Store dell'imbracatura si collega con `attach`, smista
  ciò che era rimasto anche col server vuoto, e in `E04` salta solo l'esempio di `wipe.done` (M-48).
- R39 · FY-84. `R39FY84AppPolicyTest` verifica che lo Store rifiuti `.e4` anche in sviluppo. Il contratto
  del server ammette solo `.debug` e `.dev`. Il ponte di Aria ha un elenco distinto.
- `AppPolicyTest`: la tabella e' quella di `contract/v1/apps.json`. `F10p14ArchivePolicyTest` (F10.14): la riga di Pampa
  Archive, i due ambiti accettati, gli altri ambiti e pubblici rifiutati, `.debug`/`.dev` solo nello Store di sviluppo,
  le due chiavi di lavoro solo se l'archivio e' installato. `K03KeyboardAccountTest` (F8.63): la riga di Fluid Keyboard,
  i token per gli spazi e il backup e nient'altro, i nomi degli spazi validi per il server, le due chiavi di lavoro, la
  `.debug` solo nello Store di sviluppo, l'aspetto comune e la sua eccezione.
- `StoreBackupTest`: il backup una volta, solo se cambiato, in tasca con la A, chiuso con la C, WorkManager.
  L'impronta vale per un conto e un'epoca (R2, `StoreBackupR2Test`): un altro account sullo stesso telefono e una
  rotazione rifanno il backup.
- R2 (review `muse-account`): `KeyCustodyR2Test` (il sigillo in più fuori dalla catena, anche dalla porta del
  dispositivo, una chiave di un byte, due sigilli per un'epoca, una porta senza sigilli, il passaggio con un'epoca in
  più, HPKE verso una pubblica debole), `AccountSessionR2Test` (la risposta persa dopo che il server ha preso il codice o
  l'epoca, l'impronta da rifare, due account in corsa sul rinnovo e sul token d'app, `unauthorized`, file e risposte
  storti), `CustodyPendingR2Test` (il codice da rimostrare, l'attesa di sicurezza, il codice diverso), `DeviceKeyR2Test`
  (due fili al primo uso, con un Keystore finto).
- R3 (review `sol-ai`): `AccountSessionR3Test` (la promozione fermata proprio prima di pubblicare mentre entra un altro
  account: lo stato dice il conto salvato; il sigillo ritirato con la rete che cade prima del Keystore, chiuso al ritiro
  dopo con lo stesso QR).
- `AppearanceSyncTest` (F10.8): due dispositivi e il server finto con le regole di `choices.ts`; il conflitto sullo
  stesso campo, gli orologi sfasati di tre ore, l'orologio avanti di due giorni, le lapidi delle eccezioni, il contratto.
- `PlacesSyncTest` (F10.8): i luoghi cifrati fra due dispositivi, il conflitto per campo, la cancellazione che vince, il
  doppione, il server che scambia due righe, l'uscita che non li toglie. R4 C-1: il cursore scaduto dopo 100 giorni (tutte
  le pagine rilette, la cancellazione resta), l'invio su una riga già tolta che torna come cancellazione, le risposte
  illeggibili del server.
- `PlacesConsentTest` (F10.8, Robolectric): negato, concesso, revocato, «chiedi di nuovo», la scrittura in più, Gallery
  mai; l'avviso solo alle app con la firma dello Store.
- `PlacesAccessRaceTest` (R1): quattro scelte dei luoghi insieme, da quattro fili, restano tutte. `LocalStoresRecoveryTest`
  (R2): i permessi e l'aspetto rimasti a metà, la classe chiusa che non tocca niente, l'uscita da remoto.

## File

`engine-account-host/src/main/kotlin/dev/antigravity/fluidengine/account/host/`: `AccountHostProvider.kt` (provider e
gestore del protocollo), `AccountSession.kt`, `CustodyService.kt`, `AppPolicy.kt`, `LocalStores.kt` (luoghi),
`AppearanceStore.kt` (aspetto, `PrefsContract`, `PrefsHlc`), `HostFiles.kt` (scrivere accanto, mettere da parte),
`PlacesConsent.kt`, `AccountChangedBroadcaster.kt`,
`sync/` (`AccountSyncRelay`, `PlacesSealer`, `PlacesSync`, `AppearanceSync`), `custody/` (la custodia), `server/`
(client, chiave del dispositivo, sessione, token), `backup/`, `testing/`.
