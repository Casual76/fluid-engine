<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/account.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-account

L'Account Pampa visto da ogni app (F10.4, `artifacts/ecosistema/account/b/architettura.md` § 9.4): chi sei, un token
per il servizio dell'app, l'aspetto comune, i luoghi comuni, le chiavi dell'app per la sincronizzazione e per il backup,
e i backup da ripristinare. Pacchetto `dev.antigravity.fluidengine.account`. **Opt-in**, senza interfaccia (la riga
«Account Pampa» e' [account-ui](account-ui.md); il motore dentro Pampa Store e' [account-host](account-host.md)).

**Non usa mai la rete** (regola R9 dell'account): parla solo con Pampa Store sul telefono, con il provider firmato. La
rete la fanno lo Store (verso `account.pampa-apps.com`) e l'app verso il suo servizio, col token che lo Store le da'.

Catalogo completo delle firme: [`../api/account.md`](../api/account.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| sapere se c'e' l'account e chi e' | `PampaAccount.state(context)` (`StateFlow<AccountState>`: `NoStore`, `StoreTooOld`, `SignedOut`, `SignedIn`) |
| sapere se ha senso mostrare l'account in quest'app (chiuso o aperto, R39.4) | `PampaAccount.accountVisible(context)` (`StateFlow<Boolean>`), sotto |
| la riga «Account Pampa» nelle impostazioni | [account-ui](account-ui.md), `PampaAccountRow()` |
| la stessa riga come voce del menu dell'avatar | [account-ui](account-ui.md), `rememberPampaAccountMenuAction()` |
| un token per il mio servizio (Notes, `sync`) | `PampaAccount.token(context, "notes", setOf("notes.sync"))` → `TokenResult` (15 minuti, solo in memoria) |
| le chiavi per `engine-sync` o per il backup | `PampaAccount.appKey(context, KeyPurpose.APP)` / `KeyPurpose.BACKUP` → `AppKeyResult.Ok(current, keys)` |
| sincronizzare i dati della mia app con l'account, gia' collegato a `engine-sync` (F10.9) | [account-sync](account-sync.md): `PampaAppSync.of(context).syncRelay()` / `syncSealer()`, `PampaSyncAccount.align` |
| un token nuovo dopo che il server ha rifiutato quello dello Store (`401`, F10.9 R-08) | `client.token(audience, scopes, rifiutato)`: va allo Store solo l'impronta (`AccountProtocol.tokenFingerprint`) |
| il backup della mia app pronto, col ripristino (F10.9) | [account-sync](account-sync.md): `PampaBackups.backUp(context, source)`, `PampaBackups.restore(context, n, source)` |
| uno Store finto per le prove di un'app senza Chat (F10.9, E-149) | [account-testing](account-testing.md): `FakeAccountStore` e `FakePampaServer` |
| di quale account sono il token e le chiavi (R36, FW-12) | `TokenResult.Ok.accountId` e `AppKeyResult.Ok.accountId` (lo stesso di `AccountProfile.id`; `null` da uno Store di prima) |
| risincronizzare quando il relay scrive nei miei dati (R36, FW-11) | `PampaAccount.client(context).addChangeListener { if (AccountProtocol.What.SYNC_DATA in it) sync() }` |
| cifrare una riga sincronizzata | `PampaRecordCipher(accountId, pacchetto).seal(key, epoca, raccolta, id, versione, byte)` e `open(…)` |
| il backup dei dati piccoli dell'app | un `PampaBackupSource` (la lista dell'app) e `PampaBackupFormat.seal/open` |
| proporre il ripristino al primo avvio | `PampaAccount.availableBackups(context)` |
| il tema comune dello Store nel mio `FluidTheme` | niente: con `engine-account` fra le dipendenze `EngineSettingsStore.settings` lo mette da sé (F10.8) |
| la sezione Aspetto dell'app con lo Store: un tocco cambia solo quest'app, «Torna a seguire Pampa Store» (F8.78, D-81) | `fluidAppearanceSection(shared = store.appearanceOrigin, onFollowShared = { store.followShared() })` con `store.updateFromApp(shown, next)` ([impostazioni](../componenti/impostazioni.md), «Con Pampa Store») |
| scrivere apposta l'eccezione dell'app **nello Store** | `EngineSettingsStore.setSharedException(followShared, EngineAppearanceLayer(…))` |
| l'aspetto comune grezzo (anche senza account) | `PampaAccount.appearance(context)`; tradotto per il tema `PampaAppearance.layerOf` |
| i luoghi comuni (Casa, Scuola) | `PampaAccount.places(context)` (si rilegge da sé agli avvisi), `putPlace` — solo col permesso dell'utente |
| chiedere i luoghi la prima volta | `PampaAccount.placesAccess(context)` (`NOT_ASKED`?) e `placesRequestIntent(context)` con `startActivityForResult` |
| l'icona che segue la famiglia d'icone comune | un `<activity-alias>` per famiglia col meta-data `dev.pampa.account.ICON_SET` (sotto) |
| aprire lo Store sulla pagina giusta | `PampaAccount.storeIntent(context, AccountSections.SIGN_IN)` |
| dove si scarica lo Store quando non c'e' (F8.71) | `PampaStoreLinks.DOWNLOAD_PAGE`, `PampaStoreLinks.downloadPageIntent()`; la fila coi ripieghi `PampaStoreLinks.intents(context, storeIntent)` e `PampaStoreLinks.open(context, intents)` |
| cancellare le copie dopo un'uscita da remoto | `PampaAccount.onWiped(context) { … }` |
| aprire il cancello d'avvio solo con uno stato confermato (R37, FW-13) | `PampaAccount.syncRemoteWipe(context)`: `Confirmed(stato)` apre, anche con `NoStore` e `StoreTooOld` (se non c'è un'uscita da remoto vista e non finita: quella si finisce prima, anche senza Store); `PendingWipe` aspetta; `Inconclusive` riprova |
| le primitive (HKDF, HMAC, AES-256-GCM) | `PampaCrypto`, con le etichette del contratto in `PampaLabels` |
| la fila delle persone (F10.6) | `PampaPeople.row(context)` → `List<PeopleRowEntry>`: «I tuoi dispositivi», poi persone e gruppi; vuota senza Store o senza contatti (P1) |
| mandare a una persona, a un gruppo o ai miei dispositivi | `PampaPeople.send(context, id, ShareKind.COPY, titolo, json)` → `ShareResult.Queued`; `PampaPeople.sendToMyDevices(context, indirizzo)` |
| «Condivisi con te» e la notifica dell'app | `PampaPeople.received(context)`; `PampaPeople.onReceived(context) { items -> … }` in `Application.onCreate` |
| «Rispondi», «Togli dai condivisi», «Non mostrare più da X» | `PampaPeople.reply(context, item, testo)`, `PampaPeople.hide(context, item, muteSender)` |
| sapere se lo Store ha la Chat (solo Pampa Mail, F10.17) | `client.storeCapabilities` contiene `AccountChatCapabilities.CHAT` (e le figlie) |
| la Chat in Pampa Mail (M-47): saluto, ritiro, conferma, invio, file | `PampaChats.of(context)`: `hello()`, `pull()`, `ack(queue, upTo)`, `send(cid, mid, ChatBody(testo))`; i file con `prepareFile` e `write(ticket) { … }` |
| provare la Chat senza lo Store | [account-testing](account-testing.md): il motore finto, la scena, il corredo del contratto |

## Come funziona

**Trovare lo Store e fidarsi** (`StoreLocator`). Tre controlli, nell'ordine:
1. **La precedenza** (critica M9). Una build vera dell'app cerca solo `com.pampa.store`; una build di sviluppo (il flag
   `debuggable`, o `AccountClientConfig.devBuild`) cerca prima `com.pampa.store.debug`, poi quello vero. Un'app non
   finisce mai con due account.
2. **Il riconoscimento**: il provider `<pacchetto>.account` col meta-data `dev.pampa.account.HOST = 1`.
3. **Il controllo inverso della firma** (minacce M1): lo Store deve essere firmato come l'app (`pampa.jks`). Un
   `com.pampa.store` firmato da altri, per l'app, non c'e': `NoStore`, e non riceve nemmeno una domanda.

Il manifest del modulo porta i `<queries>` dei due Store (da Android 11 un'app non vede le altre se non lo dice) e il
ricevitore dell'avviso.

**Lo Store cambia con l'app aperta (M-67).** `PampaAccount.client()` ascolta installazione, aggiornamento e
rimozione dei soli pacchetti che cerca `StoreLocator.candidates()` e rilegge dal provider. L'aggiornamento si
rilegge a sostituzione finita. Il ricevitore è registrato a runtime, non esportato, e si toglie quando
`PampaAccount.configure()` sostituisce il cliente. La rilettura al ritorno in primo piano recupera anche cambi
avvenuti mentre l'app era chiusa.

**Il protocollo** (`AccountProtocol`, `b/api.md` § 5). `ContentResolver.call(metodo, null, extras)` con un JSON in
`extras["json"]`, come il ponte dei tool. `negotiate` dice le capacita': uno Store senza `state` e' `StoreTooOld`. Lo
Store tiene il protocollo `1` per sempre; le novita' arrivano come capacita' (`people.*` e `share.*` con F10.6).

**Gli avvisi.** Lo Store manda a ogni app Pampa un broadcast esplicito `dev.pampa.account.CHANGED` con solo `what`
(`state`, `appearance`, `grants`, `places`, `keys`, `wiped`). L'app **non si fida del contenuto**: rilegge dal provider.
R36 · FW-11: `sync.data` (`AccountProtocol.What.SYNC_DATA`) arriva **solo** all'app di cui il relay ha appena scritto
una collezione `sync.data` (lo Store lo sa dal campanello FCM), senza nient'altro dentro: né l'account, né la
collezione, né il contenuto. L'app risincronizza col suo token; un'app ferma non si sveglia, e la sincronizzazione al
prossimo avvio recupera l'avviso perso.
`wiped` (uscita da remoto) chiama i lavori di `onWiped` solo se lo Store conferma: nessuno dentro e un'uscita da remoto
piu' nuova dell'ultima gestita. Un broadcast falso costa al piu' una lettura (sotto, «Il ricevitore aperto»). L'uscita si segna «gestita» solo **dopo**
che tutti i lavori sono finiti senza errori (R2): se l'app muore a metà o un lavoro lancia, la prima lettura dallo Store
(`refresh`, all'avvio e a ogni avviso) li rifà tutti; sono cancellazioni, rifarle non fa danni. Una risposta dello
Store di forma inattesa dà l'esito «non disponibile» (`AppKeyResult.NoStore`, `TokenResult.Unavailable`,
`PlacesResult.NoStore`), mai un crash.
R37 · FW-13: `syncRemoteWipe()` (di `PampaAccount` e di `PampaAccountClient`) distingue gli esiti **definitivi** dai
guasti **temporanei**. `Confirmed(NoStore)`: lo Store non c'e' (non installato, tolto, o con un'altra firma) e **nessuna
uscita da remoto e' rimasta a meta'**. `Confirmed(StoreTooOld("state"))`: lo Store c'e' ma senza la capacita' `state`, e
non sa dire di nessuna uscita (stessa condizione). `Confirmed(SignedIn | SignedOut)`: lo stato letto dal vivo, con l'uscita
da remoto gia' pulita e registrata. `PendingWipe`: un'uscita da remoto ancora da verificare o pulire. `Inconclusive`: solo
un guasto che passa, con lo Store presente (`unavailable` del provider, una chiamata fallita, `state` illeggibile): si
riprova al prossimo avviso o in primo piano. Dalla R39.5 un'uscita vista e non finita si finisce anche qui, e fino ad allora la
risposta e' `PendingWipe`. Un'app che apre il cancello d'avvio solo con uno stato confermato apre con
ogni `Confirmed`, e mostra «Installa» o «Aggiorna Pampa Store» per `NoStore` e `StoreTooOld`: prima della R37 restava a
riprovare per sempre se l'utente disinstallava lo Store. `refresh()` e gli stati pubblicati non cambiano.

**L'uscita vista e non finita non si dimentica** (revisione R37). «Senza Store un'uscita da remoto non puo' essere in
sospeso» non e' sempre vero, e «uno stato nuovo dello Store non dice nessuna uscita» non vuol dire che i dati di prima siano
stati cancellati: lo Store puo' aver detto «uscita» **prima** di sparire (o di essere reinstallato, o sostituito da un altro
account), e la pulizia puo' non essere finita (un gestore di `onWiped` che lancia, l'app che muore a meta', nessun gestore
ancora registrato). Allora i dati da cancellare sono ancora sul telefono, e aprire il cancello li mostrerebbe.
- **Dove sta.** Quando una lettura dallo Store porta un'uscita da remoto, il cliente la scrive in una chiave a parte,
  `exitPendingAt` (il tempo dell'uscita piu' nuova vista), **prima** di sovrascrivere la copia dello stato. La chiave si
  toglie **solo** quando la pulizia e' finita e registrata (`wipedHandledAt`, e `wipedHandled` in memoria): uno stato nuovo
  dello Store, anche senza uscita, non la tocca. Un'uscita piu' nuova di quella salvata la sostituisce; una pulizia che
  copre quella salvata la toglie. Una copia dello stato scritta prima della chiave (`state` con `remoteExitAt`) vale come la
  chiave. Se la chiave non si riesce a scrivere la lettura non cade: l'uscita resta in memoria e nella copia dello stato.
- **Cosa fa `syncRemoteWipe()`.** Dopo la lettura (e dopo la pulizia dell'uscita che lo Store dice adesso, se c'e'), se c'e'
  un'uscita in sospeso **fa la pulizia comunque**, con i gestori di `onWiped`, qualunque sia lo Store di adesso: nessuno,
  troppo vecchio, uno nuovo senza uscita o un altro account dentro. Non chiede una nuova conferma: l'uscita l'ha confermata lo
  Store vero quando l'ha detta (la chiave si scrive solo da una sua lettura; un avviso falso non la scrive). A pulizia riuscita
  e registrata risponde `Confirmed` con lo stato di adesso (`NoStore`, `StoreTooOld`, `SignedOut`, `SignedIn`); se un gestore
  lancia risponde `PendingWipe` e si riprova alla lettura dopo. **Senza nessun gestore registrato resta `PendingWipe`**, come
  con un'uscita viva; la prima registrazione di `onWiped` fa partire da sola una rilettura che la finisce. Un'app che non
  registra mai un gestore non esce da `PendingWipe` finche' c'e' un'uscita in sospeso: ne registri uno, anche vuoto, se non ha
  niente da cancellare.
- **Ritmo dopo un `onWiped` fallito (R38 · FW-13).** Se un gestore lancia durante `wipeLocked` / `finishPendingExit`, il
  cliente salva un backoff esponenziale con tetto (`1 s`, `2 s`, `4 s`, …, fino a `60 s`) in memoria e nella chiave
  durevole `exitPendingBackoff` accanto a `exitPendingAt` (usando l'orologio iniettabile `elapsed`). Dentro la finestra
  di attesa le chiamate ravvicinate a `token()`, `places()`, `appKey()`, `callPeople()` e `refresh()` non rilanciano la
  pulizia; dopo la finestra il tentativo riparte, dopo un riavvio dell'orologio monotono non resta bloccato e a pulizia
  riuscita il backoff si azzera insieme a `exitPendingAt`. `PendingWipe` senza gestori registrati resta invariato e non
  attiva alcun backoff.
- **Perche' fare la pulizia e non aspettare lo Store.** Aspettarlo (restare in `PendingWipe` finche' non torna) riporterebbe
  l'app sulla schermata vuota che FW-13 voleva togliere: se l'utente non reinstalla lo Store, non esce mai. La pulizia sono
  cancellazioni: rifarle non fa danni (il lavoro lo deve poter fare, come per le uscite vive). **Con un altro account già
  dentro** i dati sincronizzati si cancellano lo stesso e poi si rifanno per il nuovo: i dati di prima non restano per chi
  entra dopo. Questo cambia una regola della R2 («un'uscita in ritardo non cancella il nuovo account»): con la copia locale
  vera, un'uscita gia' vista e rimasta a meta' si finisce anche se nel frattempo un altro account e' entrato. La prova R2
  `aDelayedRemoteExitCannotWipeTheNewAccount` passa ancora, ma solo perche' ha una copia locale finta che non ricorda niente.
- **Senza copia locale** (`cache = null`, le prove) non c'e' niente di durevole: conta solo l'uscita vista all'ultima lettura con
  lo Store vivo, e solo per lo Store che non c'e' o e' troppo vecchio (li' `PendingWipe` invece di `Confirmed(NoStore)` o
  `Confirmed(StoreTooOld)`); una lettura nuova senza uscita e' `Confirmed` come prima, e la pulizia non si rifa'.
  Una copia illeggibile vale «nessuna uscita vista».

**Il ricevitore aperto** (4.0, F8.72, K-09.4 della Fluid Keyboard). `PampaAccountChangedReceiver` è esportato senza
permesso: lo Store installato (`com.pampa.store`) manda l'avviso così, senza permessi e senza dire chi è, e un permesso
sul ricevitore lo zittirebbe. Quindi chiunque può mandarlo (e svegliare il processo dell'app), e l'engine limita quanto
costa:
- **al più una rilettura al secondo** dallo Store per gli avvisi (`AccountNoticeGate`): una raffica, vera o falsa, fa una
  rilettura subito e una alla fine del secondo, coi `what` di tutti insieme. Nessun avviso si perde: ognuno è servito al
  più un secondo dopo. Le chiamate dirette a `client.onChanged` (le prove, il corredo di `account-testing`) non passano
  dal limite;
- **il mittente, dove Android lo dice**: da Android 14, se chi manda condivide chi è
  (`BroadcastOptions.setShareIdentityEnabled(true)`), un mittente che non è lo Store (uno dei pacchetti di
  `StoreLocator.candidates()`, con la firma dell'app) è ignorato prima di toccare lo Store. Chi non lo dice passa dal
  limite;
- il cliente si crea fuori dal filo principale, non più nel `onReceive`.

**Per la prossima versione dello Store** (non fatto: lo Store installato non cambia). (1) Mandare l'avviso con
`setShareIdentityEnabled(true)` da Android 14: subito, senza toccare le app, l'engine lo riconosce. (2) Per non far
svegliare l'app da nessun altro: un permesso di firma, per esempio `dev.pampa.account.permission.NOTIFY`, dichiarato
nel manifest di `engine-account` (`protectionLevel="signature"`: le app Pampa hanno tutte la firma di `pampa.jks`) e
chiesto dallo Store con `<uses-permission>`; lo Store nuovo lo tiene e lo annuncia fra le capacità di `negotiate`.
Solo quando nessun telefono ha più lo Store di prima, l'engine mette `android:permission` sul ricevitore (o un secondo
ricevitore col permesso, e il primo spento con `setComponentEnabledSetting` quando lo Store annuncia la capacità).
Prima, quel permesso zittirebbe lo Store vecchio: per questo oggi non c'è.

**Uscita letta all'avvio (M-68).** Se lo Store ha già segnalato un'uscita e i lavori di pulizia devono ancora
essere registrati, il primo `onWiped` fa partire la conferma in sottofondo. I lavori registrati durante la pulizia
si aggiungono a quelli già in corso. Una pulizia riuscita si segna una volta sola. L'app può registrare i lavori
all'avvio senza chiamare di nuovo `refresh` dopo la registrazione.

**Pacchetti fermi (M-28).** Lo Store chiede ad Android di includere anche le app ferme solo nell'avviso di
sicurezza che contiene `wiped` (`FLAG_INCLUDE_STOPPED_PACKAGES`). La rilettura all'avvio recupera un avviso
perso, anche dopo il primo sblocco del telefono. Il ricevitore opera dopo lo sblocco.

**Uscita da remoto e nuovo accesso (R4).** Dopo aver letto il segno locale, il client riconferma lo stesso Store e
la stessa uscita. Se il nuovo accesso è già visibile la pulizia viene scartata. Una pulizia già ammessa finisce prima
di pubblicare il nuovo accesso o consegnarne gettoni e chiavi. Un lavoro `onWiped` che rilegge lo stato nello stesso
contesto vede l'uscita confermata. Durante la pulizia, le chiamate al client da scope indipendenti aspettano la fine
del lavoro. Il callback deve quindi usare il suo contesto quando chiama il client.

All'avvio, la prima risposta valida dello Store vale per il dato che contiene. La copia locale colma separatamente
lo stato o l'aspetto quando la rispettiva lettura è ancora indisponibile.

**Provare con lo Store finto (M-65 e M-66).** In `engine-account-testing`, `scene.appearance(global, override, follow)`
imposta tema, accento, chiarezza del vetro, famiglia d'icone ed eccezione dell'app, con le stesse chiavi e la stessa
risposta a `appearance` e `setAppearance` dello Store. Una scena può fare entrare e uscire un account e consegnare
gli avvisi `state`. L'uscita da remoto manda anche `wiped` e lo stato conserva `remoteExitAt` dopo un riavvio del finto.

**Il tema comune (F10.8).** `engine-storage` cerca con `ServiceLoader` una `EngineSharedAppearance`, e questo modulo
la dichiara (`PampaSharedAppearance`, in `META-INF/services`): un'app con `engine-account` che usa `EngineSettingsStore`
ha il tema di Pampa Store **senza scrivere niente**. La regola di chi vince, campo per campo: **l'eccezione dell'app**
(se l'utente gliel'ha data e l'app non segue il comune), **poi il tema comune**, **poi i valori dell'app**. I primi due
gradini sono `PampaAppearance.layerOf`, il terzo `EngineAppearanceLayer.applyTo`. Le chiavi sono quelle del contratto
(`prefs.json`): `appearance.mode` (chiaro, scuro, automatico; il nero vero resta dell'app), `appearance.accent` (un
colore `#rrggbb`, che il tema cerca fra i preset e il marchio dell'app. Vale il colore esatto in chiaro o in scuro,
poi il più vicino fra i colori in chiaro. `app` sceglie direttamente il marchio di ogni app e `system` i colori del sistema), `appearance.glass` (F10.8b: **la chiarezza del vetro**, un numero da 0
«perfettamente trasparente» a 1 «più sfocato, come ora», di serie 1; sul cursore `LocalFluidGlassPreference` è la metà
trasparente, `PampaAppearance.glassPreferenceOf` = chiarezza × 0,5, e a 1 il vetro è quello di serie al bit),
`appearance.textScale`
(moltiplica la grandezza del sistema), `appearance.contrast` (`high` vale come il contrasto alto di Android),
`motion.reduced`, `icon.set`. Un valore che non si capisce vale «nessuna scelta» su quel campo. Senza Store
(`NoStore`) lo strato è `null` e l'app ha il suo tema (R1). Il primo valore arriva dalla copia locale, così il tema non
lampeggia.

**L'eccezione locale (F8.78, M-92 di Pampa Mail, D-81).** Sopra a tutto questo c'è un gradino che tiene l'engine, non lo
Store: quando l'utente cambia tema, accento o vetro **nelle Impostazioni di un'app**, la scelta vale solo per quell'app e
vince sullo Store (`EngineSettingsStore.updateFromApp`, `EngineLocalAppearance`); le voci non toccate seguono lo Store, e
«Torna a seguire Pampa Store» (`followShared`) le riporta. Si scrive solo nel file dell'engine dell'app: niente rete, niente
login, lo Store non si apre e non riceve niente. La regola completa diventa **eccezione locale, poi eccezione dell'app nello
Store, poi tema comune, poi valori dell'app**. Senza Store non cambia niente. La sezione Aspetto dell'engine
(`fluidAppearanceSection(shared, onFollowShared)`, in `engine-ui`, che non porta questo modulo) scrive «Da Pampa Store» o
«Solo in quest'app» sotto ogni voce.

**Le icone (F10.8, critica C6).** L'app dichiara un `<activity-alias>` per famiglia, col meta-data
`dev.pampa.account.ICON_SET` (`default`, `tinted`, `dark`, `clear`) e uno solo acceso nel manifest (l'icona di serie).
`PampaAppIcons` fa il resto: quando arriva l'avviso, un'app **non** in primo piano cambia subito l'alias acceso (prima
accende il nuovo, poi spegne il vecchio, con `DONT_KILL_APP`); un'app **aperta** lo cambia appena passa in sottofondo
(`TRIM_MEMORY_UI_HIDDEN`). Una famiglia che l'app non ha vale l'icona di serie; senza Store l'icona resta com'è.

```xml
<activity-alias android:name=".IconaDiSerie" android:targetActivity=".MainActivity" android:icon="@mipmap/ic_launcher" android:exported="true">
  <intent-filter><action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" /></intent-filter>
  <meta-data android:name="dev.pampa.account.ICON_SET" android:value="default" />
</activity-alias>
<activity-alias android:name=".IconaTinta" android:enabled="false" android:targetActivity=".MainActivity" android:icon="@mipmap/ic_launcher_tinta" android:exported="true">
  <!-- lo stesso intent-filter -->
  <meta-data android:name="dev.pampa.account.ICON_SET" android:value="tinted" />
</activity-alias>
```

**I luoghi col permesso (F10.8, scelta B8).** `placesAccess` dice `NOT_ASKED`, `DENIED`, `READ`, `READ_WRITE`,
`NEVER` (MyCloud Gallery, o un'app fuori dalla tabella) o `NO_STORE`. La prima volta l'app apre la richiesta dello
Store con `placesRequestIntent` **e `startActivityForResult`** (`registerForActivityResult(StartActivityForResult())`):
la domanda «Fluid Weather vuole usare i tuoi luoghi (Casa, Scuola). Consenti?» è dello Store, che sa dal sistema chi
chiede. Dopo un «no» l'app non richiede da sola: l'utente cambia idea dalla pagina dell'account. `places(context)` si
rilegge da sé agli avvisi `places`, `state` e `wiped`: un permesso tolto si vede subito.

**Offline.** Stato e aspetto stanno in una copia locale (DataStore `pampa_account`), cosi' l'app parte senza aspettare.
**La copia che non si legge** (R39.5, E-321) non ferma l'avvio e non diventa «uscito»: resta lo stato che si sapeva e si aspetta
lo Store. Un file rovinato va accanto (`pampa_account.preferences_pb.rovinato-<ora>`, tolto con la prossima uscita da remoto) e la
copia riparte. I due segni dell'uscita da remoto (`wipedHandledAt`, `exitPendingAt`) stanno anche nelle preferenze
`pampa_account_exits`, dove vanno solo avanti, e si legge sempre il piu' avanti dei due file: un'uscita gia' finita non si rifa' sui
dati nuovi, una rimasta a meta' si finisce, anche se la copia e' ripartita da vuota senza sembrare rovinata (zero byte, sparita). Senza quel secondo file (la copia rovinata prima del primo avvio con la R39.5) le uscite fino a quel momento valgono come
finite: non si cancella niente senza una richiesta nuova. Se il segno per un istante non si legge, `syncRemoteWipe()` e'
`Inconclusive` e non si pulisce niente. La posta delle persone gia' consegnata puo' tornare una volta (`peopleDelivered`).
Le scadenze dei token si contano con l'orologio monotono (`expiresAtElapsed`).

**Le chiavi dell'app** (K3). `appKey` da' le chiavi **di quest'app** per tutte le epoche, mai quelle di un'altra.
R36 · FW-12: `AppKeyResult.Ok.accountId` e `TokenResult.Ok.accountId` dicono di quale account sono (lo stesso
`accountId` di `state`), cosi' l'app non mescola i dati di due account. Sono `null` con uno Store di prima della R36, o
se l'account e' cambiato mentre lo Store rispondeva: l'app si regola sullo stato. `TokenResult.Ok` non e' piu' una
`data class` ma ne tiene tutte le firme JVM (costruttore e `copy` a due argomenti nascosti al sorgente, `component1`,
`component2`, `equals`, `hashCode`, `toString` che non mostra token ne' account): le app gia' compilate non si rompono.
`Locked` chiede di riprovare più tardi. Succede prima del primo sblocco, quando serve la madre o se il Keystore è
temporaneamente indisponibile. Con `NoE2e` la cifratura deve ancora partire e l'app lavora in locale. Per i luoghi,
`PlacesResult.NoStore` e `PlacesAccess.NO_STORE` coprono anche lo Store temporaneamente indisponibile. In quel caso si
rilegge più tardi. Le risposte `DENIED` e `NEVER` riguardano la scelta salvata o la tabella delle app.

**La busta** (`PampaEnvelope`, contratto `e2e.json`). `{ v: 1, e: <epoca>, alg: "A256GCM", n, c }`, in base64url
nel campo `ciphertext`; i dati associati `accountId|pacchetto|raccolta|idRiga|versione` li ricostruisce chi apre (K4).
`PampaRecordCipher` ricorda l'ultima versione vista di ogni riga: un server che ne rimette una vecchia e' scoperto (M12).

**Il backup** (`PampaBackupFormat`, `b/chiavi.md` § 7). Il pacchetto `{ v, app, appVersion, schema, createdAt, files }`
in CBOR deterministico, chiuso con `K_bak(app, epoca)`, legato a `accountId|app|backup|n|epoca`, con la testa
`"PBK1" || epoca || nonce`. Al massimo 5 MB. `fingerprint` ignora la data: un backup uguale non riparte.

## L'account chiuso o aperto (R39.4)

Pampa Store può tenere l'Account Pampa **chiuso**: nessuno entra e nessuno ne crea uno. Lo dice alle app nella risposta di
`state`, solo a chi non è entrato, col campo `accountOpen` (`AccountProtocol.KEY_ACCOUNT_OPEN`). `AccountState` non cambia: da
chiuso resta `SignedOut`. Un'app guarda un valore solo, `PampaAccount.accountVisible(context)`: **ha senso mostrare
l'account qui?**

| che cosa si sa dallo Store | nessuno è entrato | qualcuno è dentro |
|---|---|---|
| risponde `accountOpen: false` | **falso** | vero |
| risponde `accountOpen: true` | vero | vero |
| risponde senza il campo (fino alla 1.9.1), o con un valore che non è un booleano | vero | vero |
| in questo processo non ha ancora risposto, o risponde `unavailable` | **falso** | vero |
| non c'è | vero | |

- **La copia locale non invita nessuno.** Dice com'era l'ultima volta, e nel frattempo lo Store può aver chiuso: può averla
  scritta un'app che non conosceva `accountOpen`, o uno Store che allora era aperto. Un campo che manca vuol dire «come
  prima» solo in una risposta viva.
- **Chi è fuori aspetta a ogni avvio dell'app**, non solo al primo: ogni processo nuovo parte da falso e la riga torna quando
  lo Store risponde, anche se è aperto e anche con la 1.9.1. Di solito è un attimo; se lo Store risponde `unavailable` dura
  fino alla prossima rilettura riuscita. Meglio così che una promessa ritirata.
- **Dal primo fotogramma.** Senza Store si sa già. Chi era dentro lo è da subito, col suo nome, **da quando il file piccolo
  `pampa_account_hint` è stato scritto una volta**: lo scrive la prima lettura riuscita con la R39.4, e all'uscita il nome si
  toglie. Al primo avvio dopo l'aggiornamento il file non c'è ancora e il nome arriva con la copia locale, un attimo dopo;
  fino ad allora la riga non c'è e la voce di menu dice «Pampa Store», mai un invito.
- **Dal vivo.** Lo Store manda l'avviso `state`, l'app rilegge e il valore cambia senza riavviare niente. Una chiamata
  fallita non lo cambia. Se l'avviso si perde vale quello di prima fino alla prossima rilettura (`refresh`, al ritorno in
  primo piano).
- **Un'app che parte da un suo `NoStore`** prima che il cliente esista (uno stato tenuto da lei, creato fuori dal filo
  principale) mette la riga sotto `if (showAccount)`: l'engine non può sapere che quel `NoStore` è provvisorio.
- **Non è una difesa.** Dice solo che cosa mostrare. Chi può entrare lo decidono lo Store e il server: `token`, `appKey` e
  gli altri metodi non guardano questo campo.

`PampaAccountRow` e `rememberPampaAccountMenuAction` ([account-ui](account-ui.md)) lo seguono da soli. All'app resta quello
che ci mette intorno: il titolo, il riquadro, il tasto, e le frasi scritte da lei («Accedi per usare il backup»).

Le Impostazioni, col gruppo intero sotto la condizione:

```kotlin
val showAccount by PampaAccount.accountVisible(context).collectAsState()
FluidScreen(title = "Impostazioni") {
  if (showAccount) {
    item(key = "account-title") { FluidSectionHeader(title = "Account Pampa") }
    item(key = "account") { FluidListGroup { PampaAccountRow() } }
  }
  // … le altre sezioni
}
```

Un tasto con l'avatar che serve solo ad aprire il menu dell'account si toglie del tutto:

```kotlin
val showAccount by PampaAccount.accountVisible(context).collectAsState()
val state by PampaAccount.state(context).collectAsState()
val account = rememberPampaAccountMenuAction()
FluidScreen(title = "Posta", toolbar = {
  if (showAccount) {
    item("account", label = "Account", opensOn = FluidMenuOpensOn.Tap, menu = { FluidMenuActions { listOf(account()) } }) {
      PampaAccountAvatar(state)
    }
  }
}) { /* … */ }
```

Se lo stesso tasto apre anche altro (Impostazioni, Informazioni) resta: la voce dell'account diventa «Pampa Store».

**Le altre superfici dell'account**, con l'account chiuso (o aperto) e nessuno dentro:

| superficie | che cosa succede |
|---|---|
| la fila delle persone in `FluidShareSheet` (`PampaPeople.row`, «I tuoi dispositivi») | si nasconde da sola: lo Store risponde `signed_out` e la fila è vuota. Del foglio restano solo 12 dp di spazio, che spariscono con `people = null` |
| «Condivisi con te» (`PampaPeople.received`, `FluidSharedWithYou`) e la notifica di `onReceived` | si nasconde da sola. Se l'app tiene una sua copia di ciò che ha ricevuto, la nasconde l'app |
| il ripristino al primo avvio (`PampaAccount.availableBackups`) | si nasconde da solo: l'elenco è vuoto |
| la richiesta dei luoghi (`placesAccess`, `placesRequestIntent`) | **la nasconde l'app**, sotto `if (showAccount)`: i luoghi stanno sul telefono, quindi `placesAccess` dice `NOT_ASKED` anche senza account. Un permesso già dato continua a valere |

`PampaAccountClient.accountVisible` è lo stesso valore per un cliente proprio (le prove sopra uno Store finto): parte da
falso, `restoreCache()` lo fa vero solo per chi è dentro, `refresh()` per tutti gli altri. `PampaAccount.accountHidden` è per i moduli dell'engine
(`@PampaAccountInternalApi`), non per le app. Che cosa deve fare lo Store: [account-host](account-host.md). Prove:
`R394AccountVisibleTest`, `R394AccountOpenContractTest` (le quattro combinazioni di app e Store, vecchi e nuovi).

## Le persone (F10.6)

`PampaPeople` passa dai metodi `people.row`, `share.send`, `share.received`, `share.reply`, `share.hide` e
`devices.send` del provider (`bpi.md` § 5.3), che lo Store annuncia con le capacità `people`, `share`, `devices`
(`AccountProtocol.PEOPLE_CAPABILITIES`). L'app non vede codici, caselle o chiavi: gli id della fila valgono solo per
lei. Quando arriva qualcosa lo Store manda l'avviso esplicito `CHANGED` con `what = share`; `PampaPeople` rilegge
`share.received` dal provider (non si fida del broadcast) e chiama i lavori registrati con `onReceived`, che mostrano
la notifica **dell'app** («Alessio ti ha condiviso una lista»). Uno Store senza le persone risponde `NoPeople` e la fila
non c'è. Il gestore nello Store è `AccountPeopleMethods`, dato da `engine-people`.

**Gli identificativi della Chat (M-46).** `pid`, `cid` e `persona` sono stringhe opache di 16 byte in base64url,
senza riempimento. Valgono nell'archivio della Chat di quel profilo, su tutti i suoi dispositivi e dopo un ripristino.
`persona` cambia con «Ricomincia» e permette di riconoscere l'archivio del profilo precedente. Gli id della fila
`people.row` e dei metodi di condivisione continuano a usare il sale per app. `PampaChatIds` fissa le formule comuni
al banco JVM. L'app riceve dallo Store le stringhe degli id.

**Le formule dei sigilli (F8.115, M-41).** `PampaSeals` (in `crypto`) tiene le formule comuni del § 3.9 del progetto
del canale della Chat, coi vettori di Node in `chat-seal/vectors.json`: la parola ripulita (`cleanWord`, almeno 3
caratteri), Argon2id coi **due soli profili** (`SealKdf.STRONG` 64 MiB e `LIGHT` 32 MiB, 3 passate, parallelismo 2;
`SealKdf.parse` rifiuta ogni altro oggetto `kdf` prima di partire), la chiave del sigillo dalle due caselle
(`sealKey`), la prova `chk` (`proof`, `matches`), la gemma, il contenuto sigillato legato a sigillo, autore e `mid`
(`closeContent`, `openContent`), il descrittore chiuso `sd` (`SealDescriptor`, `closeDescriptor`, `openDescriptor`, con
la chiave `descriptorKey` dal segreto degli id) e i semi (`directSeed`, `groupSeed`, `groupSeedWithoutN`).
Dalla F8.115b `SealDescriptor` porta anche, facoltativi, lo stato del rito (`st`: `proposed`, `active`, `ended`; dalla
F8.115c anche `removed`, un sigillo tolto), chi ha
proposto (`by`, una delle due caselle), la nascita della proposta (`at`) e il `pid` dell'altra persona (`pid`): un
descrittore senza questi campi è quello di prima, coi vettori di prima; uno con un campo storto non si apre.
`SealDerivations` fa partire Argon2id **una volta alla volta** e solo se la memoria libera basta (profilo + 16 MiB);
`SealDerivations.shared` è quella di tutto lo Store.
Sul PC (JVM 17, Bouncy Castle) costa ~0,1 s col leggero e ~0,2 s col forte. Le app non lo usano: sta nello Store.

**La macchina del rito (F8.115c).** `SealRite` (in `chat`) è il rito della parola senza buste, chiavi né file: i
fatti di ogni sigillo (`Facts`: la proposta, chi dice che è accettato, il via), lo stato calcolato dai fatti
(`state`: `Active`, `Proposed`, `Incomplete`, `Held`, `None`), le voci per Mail dal confronto prima/dopo (`notices`) e
gli atti che ne seguono (mandare la proposta, il «sì», il via) con i loro tempi (`Timing`: 7 giorni, un giorno, un'ora,
3 echi). La usano lo Store (`PeopleChatSeals`) e il finto della Chat: la parità fra i due è per costruzione. Le app non
la usano. La macchina e le sue garanzie sono in `artifacts/liquid-glass/sessioni/mail/f8-115/stati.md`. Dalla F8.115d
un fatto dell'altra persona su una mia proposta conta solo **controllato** con la chiave (`Facts.checked`; `ok` e
`sealed` hanno il parametro facoltativo `checked`, `vouch` controlla le prove tenute dopo `enter`), e chi lo controlla
manda la conferma (dopo «Richiudi» il dispositivo che ha proposto controlla il «sì» con la prova attesa, nello Store);
una mia proposta detta accettata da un «sì» non controllato si rimanda una volta al giorno (`pump`); un sigillo accettato
superato da uno più nuovo accettato riceve il via; la voce `waiting`. Dalla F8.115e la conferma non parte per una mia
proposta già tolta, e `proposal` ha il parametro facoltativo `stray`: la copia della mia proposta che trova un mio «sì»
arrivato prima con un'altra prova (chi chiama lo controlla) lo toglie.

**Ogni cosa arriva una volta (R2).** Il punto fin dove l'app ha già ricevuto (l'ora più alta e gli id già consegnati a
quell'ora) sta nella copia locale del cliente (`pampa_account`, voce `peopleDelivered`) e si scrive solo **dopo** che i
lavori di `onReceived` hanno finito. Un'app uccisa e fatta ripartire dall'avviso non rinotifica la posta di sempre; due
cose dello stesso millisecondo arrivano tutte e due; un lavoro che cade fa riconsegnare la cosa all'avviso dopo (meglio
due volte che mai). La prima volta in assoluto arriva tutta la posta già presente.

**Raccolte e id delle righe senza «|» (R2).** `PampaLabels.recordAad` (e quindi `PampaRecordCipher`) rifiuta con
`PampaCryptoException` una raccolta o un id che contengono «|»: il separatore non ha lunghezze, e `a|b` + `c` darebbe gli
stessi dati associati di `a` + `b|c`.

Con R4 il blocco locale silenzia anche i messaggi di gruppo già in casella e quelli in attesa di una chiave,
anche quando il telefono blocca la persona offline. La rubrica cifrata resta al suo posto se la custodia non
risponde. La rilettura fallisce per quel giro e può riuscire al successivo.

## La Chat (F10.17)

Le capacità della Chat di Pampa Mail (progetto della Chat, § 1.3; M-18) stanno in `AccountChatCapabilities`: `chat`
(la base), `chat.files`, `chat.groups`, `chat.live`, `chat.seal` e `chat.backup`. Il protocollo resta `1`: sono capacità
nuove. Lo Store le annuncia **solo a Pampa Mail** e solo se le sa fare; le altre app ricevono l'elenco di sempre. Quale
capacità serve a un metodo lo dice `AccountChatCapabilities.forMethod(metodo)` (un `chat.*` sconosciuto vuole la base).
L'`unavailable` che il provider scrive da sé, per un guasto o per il tempo scaduto, **non** porta `capabilities`: chi
legge le risposte non le deve pretendere. Il gestore nello Store è un `AccountChatMethods`: quello vero è
`PeopleChatMethods` di [persone](persone.md) (F8.126, M-20; dal passo 3 anche `chat.send` e `chat.read`), la
facciata di Mail è `PampaChats` (M-47). Un metodo che lo Store non conosce risponde `reason: "unknown_method"` al
primo livello, accanto al vecchio `error`. Con la Chat **Mail non riceve chiavi** e non va in rete: parla solo con lo Store.

## La Chat di Pampa Mail: la facciata `PampaChats` (M-47)

`PampaChats` (pacchetto `dev.antigravity.fluidengine.account.chat`) è l'unica porta fra Pampa Mail e la Chat dello
Store (contratto della Chat, `Pampa mail\docs\fase-7\progetto-canale-chat.md` al commit `fb39f3d`, § 1.5 e § 7.2).
**Mail non riceve mai una chiave e non va mai in rete per la Chat**: chiede con i metodi `chat.*`, e lo Store cifra,
firma, manda, ritira e apre. Sta sopra `AccountTransport`, quindi il codice di Mail che gira sul motore finto
([account-testing](account-testing.md)) è lo stesso che girerà sul gestore vero (M-20, passo 2).

- **Ogni metodo del § 1.5**, per le sei capacità (`AccountChatCapabilities`, di M-18): la base (`hello`, `settings`,
  `contacts`, `pull`, `ack`, `alert`, `send`, `read`, `attach`, `detach`, `wipeDone`), i file, i gruppi (§ 3.8
  corretto, F8.125: sotto), «sta scrivendo» e «in linea», i sigilli, la
  copia della Chat. Le risposte e le voci della coda sono tipi (`ChatHello`, `ChatPage`, `ChatItem.Message`, …); la
  codifica JSON è `ChatJson`, le parole del contratto e i tetti `ChatWire`.
- **Il risultato è sempre un valore** (`ChatResult`): `Ok`; `Refused` col motivo dello Store (`ChatRefusal`);
  `FeatureAbsent` (capacità non annunciata, o «metodo sconosciuto» nelle due forme: mai un guasto, mai un «no»);
  `Uncertain` (`unavailable`, o la chiamata fallita senza risposta, **anche una risposta troppo grande**: si ripete la
  stessa chiamata); `StoreAbsent` (nessuno Store, o uno con un'altra firma); `StaleReply` (una risposta col numero del
  permesso di prima: si butta, § 1.2 regola 5).
- **Il numero del permesso `g`**: lo prende `hello()`, lo mette in ogni chiamata, controlla che ogni risposta lo
  ripeta. Dopo `stale_grant`, `not_granted`, `signed_out`, `no_people` lo dimentica: senza saluto non chiama.
- **Le ripetizioni** dopo un esito incerto, con pause crescenti (`ChatOptions.retryDelaysMillis`, di serie 0,5, 1, 2 e
  4 secondi), poi `Uncertain`. Ogni metodo che scrive si ripete senza danni (lo stesso `mid`, lo stesso `op`).
- **Una chiamata grande alla volta** (`chat.pull`, `chat.contacts`, `chat.seal.open`, `chat.group.pending`): due
  risposte grandi non si sommano nel buffer delle chiamate fra app.
- **I flussi** (C1): i biglietti di `chat.file.prepare`, `chat.file.open`, `chat.backup.put` e `chat.backup.get` sono
  `ChatTicket` opachi, e si aprono con `write(ticket) { out -> … }` e `read(ticket) { input -> … }`. **Mail non tocca
  mai un `content://`**: la facciata apre il flusso con la porta dei flussi, `AccountStreams`, accanto ad
  `AccountTransport` (la vera usa `openFileDescriptor` e i tubi che dicono se l'altro capo è caduto). Un biglietto che
  non è un `content://` dello Store si rifiuta (`MALFORMED`). Un flusso rotto è `STREAM_BROKEN`.
- **Gli avvisi** `chat`, `people`, `chat.live`, `state`, `wiped` arrivano in `signals`: sono suggerimenti, si rilegge
  sempre.
- **I sigilli nelle voci (F8.115d, domande 33 e 34 di Mail).** `ChatItem.Message.unsealed` (falso di serie; sul filo
  `unsealed: true` solo quando è vero) è un messaggio in chiaro arrivato dove la chat è sigillata o a metà: Mail lo
  mostra come «arrivato senza sigillo». `ChatItem.Seal` ha l'evento `waiting` (le parole sono in `ChatWire.SealEvent`):
  la chat aspetta la conferma di un sigillo, Mail mostra «In attesa di conferma del sigillo · Togli»; `s` può mancare
  (la facciata lo legge come `""`) e `sd` c'è solo se lo Store ha la proposta.

**Citazioni ricevute (F8.114, M-121).** Testi e file ricevuti espongono `re: ChatReceivedQuote?`. Se c'è la
citazione ma lo Store omette `from`, Mail riceve `ChatReceivedQuote.WithoutAuthor` col `mid` e `from == null`.
La risposta si mostra e la citazione è grigia, senza nome, con «Messaggio non disponibile». Quando arriva anche
l'autore, la citazione è un `ChatQuote` e Mail può risolverla col riferimento completo nel suo archivio. Per mandare una
citazione in un testo o in un file si costruisce ancora `ChatQuote(mid, from)` con l'autore obbligatorio.

**I gruppi (F8.125, M-121; § 3.8 corretto fino a F7.1i).** Niente titolare: **ogni amministratore** fa i gesti da sé.
- **La rubrica** (`contacts()`): ogni `ChatGroup` ha `admins`, `members` in ordine d'ingresso, `rev`, `iAdmin`,
  `managing` (`ChatManaging`: `state` `OK`, `WAITING` o `STOPPED`, `since`, `why` `ADMINS`, `SERVER`, `ROTATION`,
  `INTEGRITY` o `CONFIRM`; un motivo nuovo è `OTHER` e la pagina resta buona), `protectedPid` (`null` = protezione
  spenta) e `removedUntil`: sono stato tolto e l'uscita è da confermare fino a quell'ora. Mail tiene quel gruppo fuori
  dalla lista attiva e lo rimette alla voce `restored`; dopo, il gruppo non è più in rubrica.
- **I gesti** (`groupApprove`, `groupRemove`, `groupAdmin`, `groupProtect`, `groupRename`) rispondono
  `ChatGroupChange.PENDING` (l'esito arriva con le voci `done` o `refused` dello stesso `op`) o `DONE`. I «no» subito:
  `ChatRefusal.NOT_ADMIN`, `PROTECTED`, `TOO_MANY`, `LAST_ADMIN` («Nomina prima un amministratore»).
  `groupProtect(cid, op, pid)` passa la protezione a un amministratore, o la spegne con `null`; solo il protetto.
  `groupLeave(cid, successor)`: col successore, il protetto unico amministratore fa «Nomina e passa» in un atto solo.
- **Le voci** `ChatItem.Group` hanno in più `op`, `why` (di `refused`), `what` (di `integrity`) e `until` (di
  `removed`). Le parole sono in `ChatWire.GroupEvent`, `ChatWire.GroupRefused` e `ChatWire.GroupIntegrity`.
- **Via** (rotture di API provvisorie): `ChatGroup.holder`, `chat.group.holder` (`groupHolder`), gli eventi `proposed`
  e `holder`, `managing` vero/falso, `ChatGroupChange.PROPOSED`.

**Il tetto di una risposta** è 256 kB contati come li conta Android (`ChatWire.replyBytes`: due byte per carattere
UTF-16, il terminatore, il `Bundle`), una voce della coda al più 136 kB. È **la** funzione che conta: la usano il finto
e il gestore vero. Si legge in kB da mille byte, la lettura più stretta.

**La porta della Chat del cliente.** `PampaAccountClient` dà alla facciata il `CallResult` **intero** (`callChat`,
correzione C2 del contratto): `callPeople`, che rende `null` sia per lo Store assente sia per un guasto, resta com'è per
`PampaPeople`. E un `negotiate` che risponde `unavailable` non fa più dire «Aggiorna Pampa Store» né perdere le
capacità: è un esito incerto, e si tiene quello che si sapeva (difetto trovato da M-18).

## Usarlo in un'app

```kotlin
// Le impostazioni: senza Store il tocco apre PampaStoreLinks.DOWNLOAD_PAGE (F8.71)
PampaAccountRow()

// Un token per Notes
when (val t = PampaAccount.token(context, "notes", setOf("notes.sync"))) {
  is TokenResult.Ok -> api.call(bearer = t.token)
  TokenResult.Offline -> showOfflineCapsule()
  else -> Unit // senza account l'app funziona come oggi (R1)
}

// Le chiavi per la sincronizzazione: F10.9 le collega a engine-sync in engine-account-sync (PampaAppSync)
val keys = PampaAccount.appKey(context, KeyPurpose.APP) as? AppKeyResult.Ok
```

**I dati dell'app con l'account (F10.9).** Le ricette complete (login con la sincronizzazione accesa, backup, ripristino,
uscita da remoto, cambio d'account) stanno in [account-sync](account-sync.md): quel modulo fa la rete verso il server col
token che lo Store da' qui, e questo modulo resta senza rete (R9).

## I limiti, scritti

- **Le concessioni Google** (`google`, `grants`) rispondono «non concesso» finche' non si accendono al primo uso vero
  (scelta N6). L'API c'e' gia', lo Store la riempira'.
- **Gli adattatori delle app** che tengono il tema nelle loro preferenze (ClasseViva, Fluidify, Gallery, Converter, lo
  Store) sono di F10.9: chi non usa `EngineSettingsStore` mappa `PampaAccount.appearance` con `PampaAppearance.layerOf`
  e `EngineAppearanceLayer.applyTo`.
- **L'accento comune** è un colore del contratto o una delle sue due parole (F10.8b): `app` («il colore di ogni app»,
  cioè il marchio) e `system` («i colori del sistema»). Server, contratto v1 e Store le accettano; lo Store le scrive come
  qualunque altro valore.
- **Il cursore del vetro è uno solo** (F10.8b e F10.8c): nello Store e nelle app va da «perfettamente trasparente» al
  vetro di serie. La metà colorata di prima (fra 0,5 e 1 sul cursore dell'engine) non c'è più: un valore salvato lassù
  da un'app si legge di serie, e un'eccezione che lo porta ancora si scrive al server come chiarezza 1
  (`PampaAppearance.exceptionValues`).
- **Le persone** (`people.row`, `share.*`, «Da X») sono di F10.6, in `engine-people` e nei componenti di
  [account-ui](account-ui.md).
- **Bouncy Castle** (F8.55, M-69 di Pampa Mail): `consumer-rules.pro` non la tiene piu'. L'engine usa solo l'API
  leggera (`org.bouncycastle.crypto.*`) con chiamate dirette, che R8 segue da solo; le classi che si caricano per nome
  stanno nel provider JCA, che l'engine non registra mai. In release un'app che non usa la crittografia dell'account
  (busta, backup, chiavi della Chat) non porta niente di Bouncy Castle, e una che la usa porta solo le classi che chiama.
  Fino alla F8.55 la regola teneva tutto `org.bouncycastle` (circa 5.800 classi): 3,6 MB in piu' nella release di
  Mail, e R8 che non stava piu' in 2 GiB. **Un'app che registra per conto suo il provider JCA di Bouncy Castle**
  (`Security.addProvider(BouncyCastleProvider())`) scrive lei le regole per il provider.
- **La facciata `AccountManager`** (l'account in Impostazioni → Account) non c'e': arriva dopo l'uscita (critica V2).

## Le prove

- `PampaCryptoTest`: HKDF coi casi 1–3 di RFC 5869, AES-256-GCM col caso 16 della specifica GCM, la busta, le versioni
  vecchie (M12), le etichette confrontate col contratto `e2e.json`.
- `BouncyCastleR8Test` (F8.55): le chiamate a Bouncy Castle di `PampaCrypto`, `PampaHpke` e `PeopleKeys`
  (`BouncyCastleR8Probe`, coi vettori degli RFC) passano da R8 col jar intero e con le regole del modulo, in modalita'
  piena e offuscate, e girano in un class loader che vede solo l'uscita. Cade se una regola torna a tenere tutta la
  libreria (piu' di 500 classi) o se R8 toglie qualcosa che serve.
- `PampaBackupFormatTest`: CBOR deterministico, il backup legato al suo posto, il tetto di 5 MB.
- `StoreLocatorTest` (Robolectric): la precedenza M9, la firma M1, lo Store vecchio, nessuno Store.
- `PampaAccountClientFw13R37Test` (R37 · FW-13, Robolectric, 30 prove sul trasporto finto): nessuno Store, lo Store che
  sparisce o ci rifiuta alla negoziazione e fra la negoziazione e lo stato, lo Store senza `state`, lo Store
  disinstallato dopo un accesso (e tornato) sono `Confirmed`; `unavailable`, la `call` fallita e lo stato illeggibile
  con lo Store presente restano `Inconclusive`; l'uscita da remoto da pulire resta `PendingWipe`; `refresh()` ridice lo
  stato pubblicato. **Le undici della prima revisione**: un'uscita vista e non finita (nessun gestore, un gestore che lancia,
  l'app che muore a meta' e riparte con la sola copia locale) con lo Store poi disinstallato, o diventato senza `state`,
  o sparito fra la negoziazione e lo stato, e' `PendingWipe`; con l'uscita gia' registrata resta `Confirmed(NoStore)`,
  anche in un processo nuovo; un'uscita piu' nuova di quella registrata e' `PendingWipe`; senza copia locale conta la
  memoria; una copia illeggibile non blocca; con lo Store che torna e la pulizia che riesce e' `Confirmed`.
  **Le sette del secondo giro** (la chiave `exitPendingAt`): un'uscita non finita e poi uno Store nuovo che non dice nessuna
  uscita (o un altro account dentro) non apre il cancello finche' la pulizia non e' fatta, e poi e' `Confirmed`; un
  riavvio nel mezzo lascia la chiave e il processo nuovo la finisce; con lo Store sparito per sempre la pulizia si fa
  lo stesso e poi e' `Confirmed(NoStore)`; un'uscita piu' nuova di quella in sospeso le copre tutte e due; la chiave che
  non si scrive non fa cadere la lettura; senza copia locale niente di piu' di prima.
- `R38FW13WipeBackoffTest` (R38 · FW-13, Robolectric): gestore `onWiped` che lancia sempre con 10 `token()` di fila
  (`places()`, `appKey()`, `callPeople()`) che eseguono una sola pulizia nella finestra, crescita esponenziale fino al
  tetto `60 s`, persistenza durevole e sblocco dopo riavvio dell'orologio, azzeramento del backoff a pulizia riuscita e
  stato `PendingWipe` senza gestori invariato.
- `PampaAppearanceTest` (F10.8): le chiavi del contratto, la regola di chi vince, i valori che non si capiscono.
- `PampaAppIconsTest` (F10.8, Robolectric): l'app chiusa cambia subito, quella aperta al sottofondo; il `PackageManager`
  vero con gli alias trovati dal meta-data.
- Due app finte che cambiano tema insieme col `FluidTheme` vero: `sample`, `F10p8SharedThemeTest`.
- F8.78 (M-92, D-81): `F8p78LocalAppearanceStoreTest` (Robolectric, `EngineSettingsStore` col file vero e lo Store
  finto: segue, eccezione locale che resta quando lo Store cambia, torna a seguire tutte o una, `update` che non fa
  eccezioni, senza Store, `lastKnown` con le eccezioni senza avviare la sorgente); la sezione col fondale in `sample`,
  `F8p78SharedAppearanceUiTest`.
- Il provider da capo a fondo col cliente vero sta nelle prove di [account-host](account-host.md).
- F8.72 (K-09.3 e K-09.4): `AccountNoticeGateTest` (il limite col tempo finto: una raffica, avvisi distanti, il `what`
  vuoto), `F8p72ChangedReceiverTest` (Robolectric: venti avvisi veri, due riletture dello Store; sulla base erano venti),
  `F8p72ChangedSenderTest` (un mittente che non è lo Store non tocca lo Store), `F8p72SettingsStartupTest`,
  `F8p72SettingsHintTest` e `F8p72AvvioMisuraTest` (vedi [storage](storage.md)).
- `PampaChatsTest` (M-47): la porta della Chat che distingue l'esito incerto dallo Store assente, il permesso `g`, le
  due forme di «metodo sconosciuto», le ripetizioni, i biglietti solo dello Store, il conto dei byte di `Parcel`,
  `negotiate` con `unavailable`. Il corredo del contratto intero sta in [account-testing](account-testing.md).

## File

`engine-account/src/main/kotlin/dev/antigravity/fluidengine/account/`: `PampaAccount.kt` (la facciata, il ricevitore,
la copia locale), `AccountNotices.kt` (il limite degli avvisi, F8.72), `PampaAccountClient.kt`, `StoreLocator.kt`, `AccountProtocol.kt` (protocollo e tipi), `AccountChat.kt` (le capacità
della Chat e il suo gestore),
`PampaAppearance.kt` (il tema comune e la sorgente di `EngineSettingsStore`), `PampaAppIcons.kt` (le icone), `crypto/`
(`PampaCrypto`, `PampaLabels`, `PampaEnvelope`), `backup/` (`PampaBackup`, `PampaCbor`), `AccountStreams.kt` (la porta
dei flussi), `chat/` (`PampaChats`, `ChatModel`, `ChatJson`, `ChatWire`: la facciata della Chat, M-47);
`src/main/resources/META-INF/services/` (la sorgente per `ServiceLoader`).
