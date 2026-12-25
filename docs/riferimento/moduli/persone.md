<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/persone.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-people

Le persone dell'Account Pampa sul telefono (F10.6, `artifacts/ecosistema/account/d/server-e-chiavi.md` § 10;
`progetto.md` § 3.5–3.12): la crittografia di Codex portata nell'engine, la persona divisa in radice e chiavi di lavoro,
la casella con la coda in uscita, gli spazi condivisi e la vicinanza con la runa. Pacchetto
`dev.antigravity.fluidengine.people`. **Opt-in**, lo usa **Pampa Store**. **Pampa Mail non lo porta** (F10.17, M-18): la
Chat passa dal canale `chat.*` dello Store ([account](account.md)), e le chiavi della rubrica, delle conversazioni e dei
sigilli restano nello Store. Le altre app vedono solo la fila delle persone, «Condivisi con te», «Da X» e «Rispondi»,
attraverso lo Store (`PampaPeople`) e i componenti di [account-ui](account-ui.md).

Catalogo completo delle firme: [`../api/people.md`](../api/people.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| la persona nello Store (radice in classe madre, chiavi di lavoro in classe consegna) | `PersonaStore(dir, vault)`, `create(nome)`, `rotateWork()`, `exportSealed`/`importSealed` sotto `K_com(persona)` |
| parlare col server delle persone | `PeopleClient(persona, PeopleStateStore(file, vault), PeopleApi(UrlPeopleHttp(base, versione), auth))` |
| aggiungere col codice | `client.lookup("PMP-7K3P-2M9Q")` (la scheda si controlla sul telefono) e `client.request(card, saluto)` |
| aggiungere col QR (verificato per tutti e due) | `client.newQr()` → `qr.encode()` nel QR; chi inquadra: `client.requestFromQr(PersonQr.decode(testo)!!)` |
| aggiungere di persona, con la runa | `NearbyPairing(client).handshake(link)` → `session.rune` sui due schermi → `session.confirm()` |
| ritirare (campanello, canale aperto) | `client.onBell()` → `List<PeopleEvent>`; nello Store `PeopleBell(client, PeopleDispatcher(client, AndroidAppNotifier(ctx))).ring(data)` |
| le quattro parole al telefono | `client.words(codice)` (pronte quando lo scambio con l'impegno è finito), poi `markWordsVerified` |
| mandare un messaggio o una cosa condivisa | `client.sendMessage(codice, json)`; «I tuoi dispositivi»: `client.sendToMyDevices(json)` |
| scrivere un contenuto della Chat (F10.16) | `ChatTypes.messaggio(ChatTypes.newMid(), ora, testo, re, seal)`, `file`, `letta`; la copia ai miei dispositivi con `copyToMyDevices = true` |
| un gruppo | `createGroup`, `groupInvite` (il QR da 24 ore), `joinGroup`, `approve`, `groupMessage` (firmato, rende il `mid`), `removeFromGroup` |
| una lista condivisa | `SharedSpaces(client)`: `create`, `share`, `removeMembers`; `open(id, FluidSync(store, spaces.relay, spaces.sealer, nodo), SharedListItem.Codec)` |
| i metodi `people.*`, `share.*`, `devices.send` del provider | `AccountProtocolHandler(…, people = PeopleProviderMethods(client))` di [account-host](account-host.md) |
| i metodi `chat.*` per Pampa Mail (F8.126, M-20) | `PeopleChatMethods(host, PeopleChatGrants(file, seal = …), PeopleChatArchive(dir, vault))` passato come `chat` ad `AccountProtocolHandler`; lo Store scrive il suo `PeopleChatHost` (con `session()` da una lettura sola) e tiene `file` in `noBackupFilesDir` |
| il sì dell'utente alla Chat di Mail (la pagina è di M-45) | `chat.grant(pacchetto)`, `deny`, `revoke`; all'uscita dall'account `signedOut(account)`; dopo «Ricomincia» `personaChanged()` |
| i messaggi della Chat di Mail (F8.126) | `chat.attach(client)` appena lo Store crea il cliente delle persone, anche nel lavoro di WorkManager; `PeopleDispatcher(client, notifier, chat = chat.sink(client))`, e `dispatchPending()` allo sblocco e all'avvio; il nome delle app nelle card con `PeopleChatHost.appName` |
| la coda in uscita in sottofondo | `PeopleClient(…, scheduler = PeopleWork.scheduler(context))`, e la `Application` dello Store come `PeopleWorkHost` |
| le prove senza rete | `testing.FakePeopleServer` (le regole del Worker vero; il tetto del giorno `sendLimits`, le caselle piene `fullMailboxes`, `closeMailbox`), `testing.MemoryPersonVault`, `nearby.FakeNearbyLink` |

## Come funziona

**La pulizia dei file condivisi (R4).** Il server toglie i file scaduti e quelli degli account eliminati in pagine da
100. Prima rimuove gli oggetti R2 di ogni pagina, poi le relative righe D1. Dopo un errore il cron riparte dalle righe
rimaste.

**La crittografia** (`people.crypto`), con Bouncy Castle come tutto l'account. Le formule e le etichette sono quelle del
contratto del server (`Pampa-account/contract/v1/e2e.json` → `people`); le prove rifanno al byte i vettori usciti dal
codice del server e quelli di Codex.

| pezzo | formato | da Codex |
|---|---|---|
| `PersonCode` | `PMP-XXXX-XXXX`: 40 bit di `SHA-256("pampa/v1/codice|" ‖ radice)` in Crockford; la casella dalla stessa radice | `CodexId` col prefisso `PMP-` (Q10: niente `CDX-`) |
| `PersonCard` | JSON firmato dalla radice, coi byte così come sono (`raw`, `sig`); `verify` controlla codice, casella, firme, e rifiuta una chiave di cifratura di ordine piccolo (R2) | `ContactCard`, senza uid Firebase |
| `Cdxb` | `"CDXB" ‖ u32 ‖ u32 ‖ HPKE ‖ firma`, con la scheda di chi manda dentro | `InboxParcel`, rifatta con HPKE (F10.5) |
| `Pmx1` | `"PMX1" ‖ epoca ‖ id ‖ nonce ‖ AES-GCM`, una chiave per messaggio, le due caselle nei dati associati | `MessageEnvelope` (CDX3) |
| `Cdxm` | i file a blocchi da 64 KiB | `MediaCipher`, **identico al byte** |
| `SpaceRecordCipher` | `nonce ‖ AES-GCM` con la firma di chi scrive dentro | nuovo |
| `PairCode` | chiave di coppia, gemma, quattro parole (elenco BIP-39 italiano, `ItalianWords`) con l'**impegno** | gemma dell'alpha |
| `NearbyHandshake`, `PampaRune` | saluto, sfida firmata, runa di 4 glifi dalle due effimere | `NearbyHandshake`, `RuneAlphabet`, `SeededRandom` |
| `PersonQr` | `PMQ1:` + scheda, invito da 24 ore e un segreto che il server non vede | il QR dell'alpha |
| `EpochKeyring` | le chiavi a epoche di gruppi e spazi: chi esce tiene il passato | `GroupSecret` |
| `ChatTypes` | i tipi della Chat dentro le buste (F10.16): campi comuni, costruttori, controllo della forma, tetti | nuovo |
| `GroupSigned` | l'involucro firmato dei contenuti di gruppo `{ d, w, e, s, k }` | nuovo, come i record degli spazi |
| `GroupMemberKeys` | «questo membro è valido?»: codice e casella dalla radice, chiavi firmate dalla radice | nuovo |

**Le quattro parole e il «compleanno».** Le parole nascono dalla chiave di coppia e da due nonce scambiati con un
impegno, come lo SAS di ZRTP: chi comincia (chi chiede, o chi rinnova le chiavi) manda solo l'impegno, l'altro risponde
col suo nonce, poi il primo rivela. Un server che volesse due parole uguali per due schede false dovrebbe scegliere le
sue chiavi prima di vedere il nonce dell'altro: niente ricerca del compleanno, una possibilità su 2⁴⁴ a tentativo. Il
nonce di chi risponde nasce dalla sua chiave di lavoro e dall'impegno, così tutti i suoi dispositivi mostrano le stesse
parole. Dopo un rinnovo le parole cambiano: `ContactNotice.WORDS_CHANGED_THEIRS` («Le parole con X sono cambiate perché X
ha rinnovato le chiavi») e la verifica a distanza è da rifare (`PeoplePolicy.RENEWAL_DROPS_WORDS_VERIFICATION`).

**Le classi delle chiavi (Q7 A).** `PersonVault` ha due ruoli: `ROOT` (la radice, classe madre: solo a telefono
sbloccato, per firmare la scheda e le chiavi nuove) e `WORK` (chiavi di lavoro, rubrica, posta: classe consegna, dal
primo sblocco). Lo Store lo collega alla sua `CustodyVault` con `KeyClassPolicy`.

**Gli identificativi della Chat (M-46).** `PeopleChatIds` calcola `pid` dalla radice pubblica verificata del contatto,
`directCid` da quella dell'altra persona e `groupCid` dai 16 byte dell'id del gruppo. Per una conversazione esistente
`directCidForChatId` traduce il filo attivo con la rubrica. `personForPid` ritrova nello Store un contatto accettato
e raggiungibile. Fra Store le persone si chiamano con la casella e i gruppi col loro id.

Il segreto degli id nasce dalla radice privata e sta nel file cifrato `persona-lavoro.bin`, in classe consegna.
Si calcola alla creazione, all'importazione della persona e alla prima lettura sbloccata di una persona già presente.
La copia della persona porta la radice e il dispositivo ricalcola il segreto. Nome nuovo, rotazione delle chiavi di
lavoro e ripristino della rubrica conservano gli id. `serviceKey` deriva una chiave diversa per ogni etichetta di
servizio. La prima, `PampaChatIds.SEAL_DESCRIPTOR`, è riservata ai descrittori dei sigilli.

**Il gestore della Chat per Pampa Mail (F8.126, M-20).** Il pacchetto `dev.antigravity.fluidengine.people.chat` risponde
ai metodi `chat.*` con le stesse forme del motore finto di [account-testing](account-testing.md) (contratto della Chat
di Pampa Mail, § 1). `PeopleChatMethods` è il gestore; `PeopleChatHost` è la porta verso lo Store (chi è dentro, la
persona, l'installazione di Mail, il campanello, l'avviso `chat`).

- **I controlli 4–6 del § 1.2**, nell'ordine: `locked` (telefono mai sbloccato), `signed_out`, `no_people`,
  `not_granted`, `stale_grant`. `chat.hello` risponde anche senza account; `chat.wipe.done` non chiede `g`.
- **Il sì e `g`** (`PeopleChatGrants`): il sì vale per account e installazione di Mail (`firstInstallTime`), e sta
  fuori dallo stato delle persone. Chi esce e rientra lo ritrova con un `g` nuovo; con Mail reinstallata, un altro
  account o i dati dello Store cancellati va ridato. `g` sono 16 byte a caso, nuovi a ogni sì, ingresso o persona.
  Ogni risposta riuscita ripete `g`; un no lo ripete solo se il `g` della richiesta era giusto.
- **Il punto d'uscita**: prima di scrivere o consegnare, il gestore riprende la serratura del permesso
  (`PeopleChatGrants.lock`) e ricontrolla account, ingresso, persona e `g`; se sono cambiati risponde `stale_grant` e
  butta il lavoro. La revoca, l'uscita e il cambio di account passano dalla stessa serratura.
- **L'archivio** (`PeopleChatArchive`): la coda di Mail (`queue`, `seq` mai riusati, le voci uguali finché Mail non
  conferma, i `gap` col posto riservato), le conversazioni in silenzio (`quiet`) e la versione della rubrica, chiusi
  con la cassaforte della persona (ruolo `WORK`) e legati ad account, persona e ingresso. Tetti in `PeopleChatLimits`:
  10 000 voci, 20 MB, 30 giorni. F8.126b: se un salvataggio non riesce, l'archivio in memoria si butta e sul disco
  resta l'ultima copia buona; la chiamata dopo lo rilegge.
- **Le scelte dell'account** (F8.126b, `ChatPrefs` in `PeopleChatGrants`): conferme di lettura, «sta scrivendo»,
  presenza e notifiche di Mail stanno coi permessi e restano a «Ricomincia» e a un nuovo ingresso. Il file si chiude
  col sigillo che passa lo Store (`ChatGrantsSeal`, di serie in chiaro) e va tenuto fuori dal backup di Android; un errore
  del disco o del telefono bloccato non lo azzera mai (F8.126c).
- **Il tetto delle risposte** è `ChatWire.replyBytes` (256 kB, contati come Android): rubrica e coda vanno a pagine, di al più 100 voci.
- **Dal passo 3** annuncia la capacità `chat` e risponde a `hello`, `settings`, `contacts`, `pull`, `ack`, `alert`,
  `send`, `read`, `attach`, `detach` e `chat.wipe.done`. In `chat.contacts` niente `how` e `notice` (i valori non
  sono fissati) e la lista dei gruppi è vuota.
- **L'invio** (`chat.send`, § 3.1) **non aspetta la rete**: la riga del `mid` *in preparazione* nell'archivio, la
  busta **provvisoria** nella coda in uscita col `mid` accanto (`PeopleClient.stageChat`, `OutboxItem.mid` e
  `staged`), al punto d'uscita la riga *in coda*, salvata, e solo allora la busta spedibile (`commitStaged`) e la
  risposta `queued`. Una revoca, un salvataggio che non riesce o una chiamata interrotta prima tolgono la busta
  provvisoria, anche con uno svuotamento che corre insieme. Gli invii passano uno alla volta e non aspettano mai un
  ritiro: la rubrica si legge dalla fotografia (`PeopleClient.snapshot()`). Lo stesso `mid` con lo stesso contenuto
  (l'impronta di `cid` e `body`, coi campi in qualsiasi ordine) ridà lo stato registrato, anche se il contatto è stato
  tolto; dopo `failed` è Riprova (la busta si richiude); un contenuto diverso è `mid_reused`. Un `mid` si ricorda 30
  giorni dopo il suo esito finale.
  `re` e `seal` passano nella forma della busta: `re.from` (`"me"` o il `pid`) diventa la casella dell'autore.
- **La riconciliazione** la fa il guardiano della coda (`PeopleClient.chatGuard`, collegato da `attach`) prima del
  primo svuotamento di ogni avvio, anche in un processo svegliato da WorkManager; il gestore la fa anche alla prima
  chiamata. Senza guardiano non parte niente della Chat, nemmeno le spunte (`OutboxItem.chat`); `attach` non sveglia
  WorkManager, tranne se c'erano buste trattenute; dopo una scrittura dello stato non riuscita la riconciliazione si
  rifà (F8.126c). Le buste provvisorie se ne vanno; un `mid` in preparazione senza buste spedibili si cancella, con le buste
  va in coda; un `mid` con l'esito finale già scritto e la busta ancora in coda: la busta se ne va, non riparte; in
  coda senza buste e senza esito finale è `failed` `lost`; una busta con un `mid` sconosciuto esce dalla coda.
- **Gli esiti** arrivano da `PeopleClient.chatDeliveries` (`ChatDeliveryListener`): ogni esito di una busta col `mid`
  si scrive nell'archivio **prima** che la busta esca o venga rimandata, e diventa una voce `status` per Mail (una per
  ogni cambio di stato, motivo o `until`). Se l'archivio non si salva, lo svuotamento si ferma come senza rete e la
  busta resta in coda. 429 → `waiting` `daily_limit` con `until`; casella piena → `recipient_full`; senza rete o un altro
  errore da riprovare → `offline`; `gone`/`not_found` → `failed` `gone`; `suspended`; il resto `refused`; 7 giorni in
  coda → `failed` `expired`. Da un esito finale non si torna indietro.
- **La ricezione** (`sink(client)`, `PeopleChatSink`): `PeopleDispatcher` passa al gestore ogni `messaggio` a due,
  fuori dalle serrature delle persone; entra nella coda di Mail come voce `message` **ripulita** (`mid`, `from` = il
  `pid`, `body` con `text`, `re` con `from` = `"me"` o il `pid`, o col solo `mid` per un autore estraneo, `seal` col
  solo `k`), una volta sola per busta, prima che il ritiro si salvi. L'avviso `chat` va solo ai pacchetti col sì;
  senza nessun sì la voce aspetta e lo Store mostra una notifica **generica** (`PeopleDispatcher.GENERIC`,
  personalizzabile con `PeopleDispatcher.genericNotice`: niente nome, niente testo), come per i gruppi. Ogni cosa ridà `ChatSinkResult`: con `NOT_READY` (telefono bloccato, account o
  persona non pronti, archivio che non si salva) resta da smistare e arriva al giro dopo, anche col server vuoto
  (`PeopleDispatcher.dispatchPending`).
- **Le letture** (`chat.read`, § 3.4): al più 100 riferimenti `{cid, from, mid}` della conversazione (il `cid` è
  obbligatorio in ognuno), con `from` = `"me"` o il `pid`. Una busta `letta` all'altra persona coi `mid` suoi, solo
  con le conferme di lettura accese (`receipts` di `chat.settings`), e una `letta-mia` ai miei altri dispositivi con
  tutti, sempre (`PeopleClient.stageToMyDevices`). Le buste sono provvisorie fino al punto d'uscita, come
  nell'invio; le letture prese si ricordano con lo stato delle conferme, e una chiamata ripetuta non manda niente di
  nuovo (dopo un cambio delle conferme la `letta-mia` riparte). Al più 200 buste di letture aspettano la rete. Una busta di ogni tipo per chiamata: il raggruppamento e le copie trattenute sono di M-23
  e M-24.
- **Dal ritiro, oltre ai messaggi**, ognuno una volta sola (30 giorni): una `letta` → voce `receipt` (`by`, `mids`),
  solo con le conferme accese; una `condivisione` o una `risposta` non nascoste → voce `message` in silenzio con la card minima
  (`body.t` = `condivisione` o `risposta`, `app`, `label` «Una cosa condivisa da …» o «Una risposta da …» col nome di
  `PeopleChatHost.appName`, `link` opaco), e senza il nome nessuna card (la cosa va all'app come sempre); dai miei
  altri dispositivi (`PeopleChatSink.mine`) una `copia` → `message` con `from: "me"`, in silenzio, e una `letta-mia` →
  `read`; una busta che lo Store non sa aprire, da un contatto o da me → `unknown` con `visible: true`; una busta per
  uno Store più nuovo (`PeopleEvent.TooNew`) → `unknown` con `cid` nullo, `minStore` e `notify: false` (la notifica
  «Aggiorna» resta dello Store).
- **«Ricomincia»** (`personaChanged()`, § 1.4): lo Store la chiama quando la persona nuova è già quella di
  `PeopleChatHost.people`. Si chiude la zona agganciata e va l'avviso `chat` a chi ha il sì; alla chiamata dopo `g` è
  nuovo e la coda è quella della persona nuova, vuota: l'archivio è uno per account, e le voci di prima non ritirate
  se ne vanno. Mail vede la `persona` nuova in `chat.hello`. Le scelte dell'account restano; `quiet` riparte.
- **L'avviso `people`** (F8.126b): con `attach`, ogni cambio della rubrica (un contatto aggiunto, tolto o bloccato,
  anche da un'altra app) avvisa chi ha il sì, e Mail rilegge `chat.contacts`.
- `PeopleChatProbe` mette un guasto prima o dopo il punto d'uscita, e in `chat.send` fra i due archivi
  (`SEND_PREPARED`, `SEND_OUTBOX`): **solo per le prove** del contratto.

**Il rito della parola e i sigilli (F8.115, M-41).** `PeopleChatSeals` (in `store`) è il rito dello Store per le
conversazioni sigillate (progetto del canale della Chat, § 3.9). `handle(metodo, richiesta)` risponde a
`chat.seal.begin`, `enter`, `open`, `forget` e `remove` come vuole il § 1.5 (`{ok: true, …}` o `{ok: false, reason}`;
`g` lo controlla il gestore della Chat, M-20). La parola serve solo ad Argon2id (`PampaSeals`, profilo forte o leggero)
e non si scrive da nessuna parte. Le chiavi dei sigilli stanno in `persona-sigilli.bin`, chiuso con la cassaforte
nella classe consegna (`PersonKeyRole.WORK`): non viaggiano fra i dispositivi e Mail non le riceve mai.
`wipe()` è l'uscita o il «Ricomincia»: azzera le chiavi in memoria **e cancella il file**. R37 · ST-12: `close()` azzera subito
le chiavi in memoria, senza aspettare il GC, e **non tocca il file**: serve quando lo Store ri-adotta lo stesso account, e
l'istanza nuova sullo stesso file ritrova sigilli e chiavi. Si può chiamare più volte, anche senza niente nel file (non lo
crea), e una derivazione partita prima non rimette la chiave (`not_ready`).
- **Le buste del rito** (`sigillo-proposta`, `sigillo-ok`, `sigillo-via`) vanno all'altra persona con la `copia` ai
  miei dispositivi: ogni dispositivo sa lo stato (`proposed`, `active`, `cancelled`, `removed`, dalla F8.115d anche
  `waiting`) e ha il descrittore, senza la chiave. `receive(evento)` le legge, insieme ai messaggi `sigillato`; `notices` dà le voci `seal` per Mail
  (col descrittore chiuso `sd`), **a ogni cambio di stato** (anche dopo `enter` e `remove`).
- **I fatti e una macchina sola (F8.115c).** Ogni conversazione tiene i **fatti** di ogni sigillo visto (la proposta,
  chi dice che è accettato, il via) e lo stato si **calcola dai fatti** con `SealRite` (in `engine-account`, pacchetto
  `account.chat`), la stessa macchina del finto della Chat: gli stessi fatti danno lo stesso stato in qualunque ordine
  siano arrivati, anche in ritardo, in disordine, due volte. Gli stati sono `ACTIVE`, `PROPOSED`, `INCOMPLETE` (un «sì»
  o un messaggio sigillato senza la sua proposta), `HELD` (proposte sostituite che aspettano il loro via) e nessuno. Un
  sigillo attivo finisce **solo** col suo `sigillo-via` o con un sigillo più nuovo accettato qui: mai per una scadenza,
  una busta vecchia o un descrittore. La macchina e le sue garanzie sono in
  `artifacts/liquid-glass/sessioni/mail/f8-115/stati.md`.
- **Accettato vuol dire che tutte e due hanno scritto la parola.** Su un dispositivo di Bruno una proposta di Ada è
  accettata solo per un fatto di Bruno (il suo `enter`, la copia del suo «sì» o di un suo messaggio sigillato, il suo
  descrittore `active`). Un messaggio sigillato di Ada la rende solo «detta accettata»: resta proposta, non scade, ed
  `enter` la accetta anche dopo i 7 giorni.
- **Dalla parte di chi propone, il «sì» vale controllato (F8.115d).** Su un dispositivo di Ada il «sì» o un messaggio
  sigillato di Bruno rendono attiva la proposta di Ada solo se lì c'è la chiave e la prova torna (il contenuto si
  apre); una prova che non torna si butta. Il dispositivo che l'ha controllata manda **la conferma**, un `sigillo-ok`
  di Ada con la prova di Ada, che gli altri dispositivi di Ada credono. Un dispositivo senza la chiave (il tablet)
  tiene da parte le prove di Bruno (al più quattro per sigillo, nel file) e resta proposto, detto accettato, finché
  arriva la conferma o finché lì si scrive la parola: allora `enter` le controlla. Il dispositivo che ha proposto tiene
  anche **la prova attesa** del «sì» di Bruno: resta dopo «Richiudi» e un riavvio (non apre e non fa scrivere:
  `needs_word`), così il «sì» che arriva dopo si controlla ancora e la conferma parte. `enter` controlla la parola solo con
  la prova di chi ha proposto; un «sì» falso buttato così lascia la proposta detta accettata, e si esce con «Annulla»
  (F8.115e). Dove la chiave non c'è, la copia di un mio «sì» su una mia proposta vale solo con la mia prova di quella
  proposta (la conferma): il mio «sì» a una proposta di Bruno con lo stesso nome non la fa accettata, in nessun ordine
  d'arrivo (F8.115e). La copia vera di una mia proposta (o il mio descrittore) prende il posto di una
  proposta dell'altra persona con lo stesso nome; il contrario no.
- **Proposto vuol dire niente in chiaro (D-99).** Mentre un sigillo è proposto, a metà (`INCOMPLETE`) o in attesa
  (`HELD`), `sendCheck` dice `SendCheck.Waiting` e `chat.send` risponde `not_ready`, per chi propone e per chi riceve.
- **Il rito non si blocca** (`pump()` e le buste in arrivo; «una volta al giorno» vuol dire almeno 23 ore): la mia
  proposta si rimanda uguale una volta al giorno finché è proposta, anche dopo «Richiudi»; una mia proposta detta
  accettata da un «sì» che qui non si controlla, una volta al giorno anche se non è quella mostrata (F8.115d: il «sì»
  torna così dove c'è la chiave); **l'eco**: dopo
  l'attivazione la proposta uguale ancora fino a 3 volte, una al giorno, all'altra persona con la copia ai miei; chi ha
  il «sì» lo rimanda a ogni proposta uguale. **Il richiamo**: dove la chat è attiva, un messaggio in chiaro in arrivo fa
  rimandare la mia prova (la proposta o il «sì») al più una volta l'ora, un messaggio sigillato in arrivo o mandato al
  più una volta al giorno. Un `sigillo-via` nasce **solo da un gesto** (Togli, Annulla, Rifiuta, una proposta nuova
  che sostituisce la mia, il mio «sì» a una proposta che vince sulla mia, una mia proposta superata, dalla F8.115d
  anche un sigillo accettato superato da uno più nuovo accettato) e si rimanda fino a 3 volte, uno al giorno; a chi
  parla di un sigillo che qui è tolto torna il via (al più una volta l'ora).
- **Le ore.** Una proposta scade 7 giorni dopo `min(nascita, prima volta vista qui)`, con l'orologio di qui, se nessuno
  qui la dice accettata. Gli ordinamenti fra sigilli usano la nascita (l'`at` della busta), uguale su tutti i
  dispositivi. Due proposte insieme: vale il nome `s` più piccolo. I sigilli visti senza la proposta sono al più otto
  per conversazione: oltre, esce prima uno già tolto, poi il più vecchio **ad arrivare qui** (mai per l'ora scritta
  dall'altra persona), e uno uscito così, se torna con la proposta, vale ancora (F8.115d).
- **Le voci `seal`** nascono dal confronto prima/dopo di ogni cambio (anche dopo `enter` con `sd` e al riavvio). La
  risposta a `begin` fa da voce `proposed` della mia proposta. Negli stati a metà o in attesa, quando la voce di prima
  non fa più aspettare, la voce è `waiting` (F8.115d, domanda 34), col sigillo per cui si aspetta e `sd` solo se c'è la
  proposta (`SealNotice.sd` può essere `null`); quando l'attesa finisce, `removed` o `cancelled`. `receive` restituisce
  `true` per un messaggio in chiaro arrivato dove la chat è sigillata o a metà: il segno «arrivato senza sigillo», che
  la Chat scrive nella voce del messaggio (`unsealed: true`, F8.115d, domanda 33).
- **Per `chat.send`** (M-20): `sendCheck(cid)` dice se la conversazione è sigillata e se qui c'è la chiave (senza:
  `needs_word`, e non parte niente in chiaro); con un sigillo proposto, a metà o in attesa dice `SendCheck.Waiting`, e
  `chat.send` risponde `not_ready`. `sealOutgoing(cid, contenuto)` chiude il `messaggio` o il `file` come `sigillato`,
  legato al sigillo, alla mia casella e al `mid`; le buste del richiamo che ne seguono vanno nella coda, e M-20, dopo
  aver mandato il messaggio, le fa partire con `flush()` (F8.115d; senza, partono al prossimo `pump()`). R36: dopo un
  `chat.send` già in coda, le voci `seal` per Mail sono un di più: se il file del rito non si scrive (la persona chiusa,
  un disco che non risponde) la voce resta da dire al prossimo `chat.pull`, e l'invio risponde lo stesso il suo stato
  (`queued`), non un falso `locked`.
- **Un telefono nuovo** apre il sigillo con `enter` e il descrittore che Mail tiene (voce `seal` o backup): il
  descrittore è chiuso con la chiave dei descrittori (dal segreto degli id); uno fatto a mano o di un'altra
  conversazione non apre niente (`not_ready`, come senza descrittore). Il descrittore porta anche lo stato del rito,
  chi ha proposto, la nascita e il `pid` dell'altro (F8.115b): `enter` dà la chiave per i messaggi vecchi, e dalla
  F8.115c il descrittore aggiunge solo **fatti veri e senza tempo** (i dati della proposta; «la mia persona l'ha
  accettato» se dice `active`; il via se dice `removed`, valore nuovo), poi lo stato si ricalcola dai fatti; dalla
  F8.115d anche su un sigillo già noto con gli stessi dati della proposta. Una mia proposta ripresa così e ancora
  proposta si rimanda una volta. L'autore dei messaggi si riconosce dal `pid` tenuto col
  sigillo, anche se il contatto non è più in rubrica.
- **Stato e buste insieme (F8.115b)**: `begin` ed `enter` decidono sotto il blocco **dopo** Argon2id, sullo stato di quel
  momento e con la generazione ricontrollata («Richiudi» o l'uscita durante una derivazione vincono: niente chiave,
  niente busta, `not_ready`); con la stessa parola della mia proposta in corso, se dopo Argon2id la proposta non c'è
  più, `begin` esce subito senza un secondo Argon2id (F8.115d), e dalla F8.115e anche con una parola nuova (se intanto
  «Annulla» ha tolto la proposta: `not_ready`, o `bad_request` se intanto è attivo, senza una proposta nuova); il limite sulla parola (una prova ogni 2 secondi, 10
  l'ora per conversazione) sta nel file e resta dopo «Richiudi» e un riavvio, si conta solo per un sigillo di cui ci
  sono i dati (mai per un `cid` sconosciuto), dalla F8.115d solo quando Argon2id parte davvero (non per una parola
  troppo corta, `bad_request`, né per `Busy` o `NoMemory`), e i tentativi più vecchi di un'ora si tolgono a ogni
  scrittura; il file è alla versione 3 e legge anche la 2; le buste del rito passano da una coda nel file,
  scritta insieme allo stato, così un arresto fra le due non le perde. Una derivazione alla volta per tutto lo Store
  (`SealDerivations.shared`, di serie).
- **L'interruttore**: le buste del sigillo arrivano come `PeopleEvent.Message` solo con `PeopleConfig(chatSeals = true)`.
  Di serie è spento, finché M-20 non collega il rito al gestore della Chat: restano sconosciute come prima.

**La coda in uscita (critica M3).** Ogni busta si chiude e si firma quando la prepari e aspetta in
`PeopleState.outbox`. Senza rete resta, con un 429 o la casella piena aspetta. Quando l'accesso va rinnovato
(R4), la coda salva le buste dirette e di gruppo ancora da mandare e chiede un nuovo giro. Un rifiuto definitivo
(`gone`, `not_found`, `suspended` o `app_disconnected`) ricevuto durante l'invio compare fra le buste non
consegnabili in `FlushReport`. Riprovarla non chiede chiavi, quindi va anche col telefono in tasca. Oltre a ogni invio,
ritiro e campanello, la riprova `PeopleOutboxWorker` con WorkManager (`PeopleWork.scheduler`).

**I dispositivi della stessa persona.** Le azioni fatte su un dispositivo (richiesta, accettazione, verifica, rimozione)
vanno agli altri con una CDXB a sé stessi; un telefono nuovo riprende persona e rubrica dalle copie sotto
`K_com(persona)` e `K_com(rubrica)`.

**Lo Store e le app.** `PeopleDispatcher` mette ciò che arriva nella posta dell'app giusta e la avvisa col broadcast
esplicito `CHANGED` (`what = share`); l'app rilegge dal provider firmato (`share.received`) e mostra la sua notifica. Se
l'app non c'è, lo Store mostra lui una notifica semplice (T21). **Niente si perde a metà ritiro** (R1): il ritiro scrive
le consegne da smistare (`PeopleState.undispatched`: le cose condivise, «I tuoi dispositivi», le richieste) nello stesso
salvataggio del cursore e degli id visti, e `PeopleDispatcher.dispatch` le toglie nello stesso salvataggio della posta.
Se la seconda pagina cade, il campanello scade o lo Store riparte, la condivisione arriva al giro dopo, una volta sola.
Una richiesta già accettata o ignorata nel frattempo non si annuncia più.

**Contro le buste storte e i ritorni indietro (R2).** Il server può rimandare buste vecchie e genuine, e chiunque può
mandare una richiesta col contenuto storto. Le regole:
- **una busta storta è di quella busta sola**: un campo che non è base64, un numero che non è un numero, un tipo
  sbagliato diventano `PeopleEvent.Detected("busta malformata")`, e il cursore la passa. Solo la rete, i tetti
  (`retryable`) e l'accesso da rinnovare (401–403) fermano il ritiro, che riprende la pagina al giro dopo;
- **la scheda di un contatto non scende mai**: fra quella che ho e quella di una busta resta la più nuova (epoca di
  lavoro più alta, a pari epoca l'ora più recente). Lo stesso per la rubrica degli altri miei dispositivi, per la copia
  sotto `K_com(rubrica)` e per gli scriventi di uno spazio;
- **gli spazi e i gruppi tengono l'epoca più alta**: uno stato vecchio di uno spazio porta solo chiavi, non il gettone di
  prima né chi era stato tolto (`SpaceMembership.mergeIncoming`); uno stato di un gruppo più vecchio di quello che ho
  è `Detected`;
- **la persona ripresa dal server non torna indietro**: `importSealed` unisce le chiavi di lavoro e tiene la scheda più
  nuova; `importRubrica` rifiuta una copia con una versione più vecchia dell'ultima ripresa (`PampaCryptoException`);
- **un contatto tolto resta tolto**: togliere lascia una lapide per 90 giorni (`rubrica-via` porta l'ora), e una rubrica
  vecchia di un altro dispositivo, o una copia, non rimette un contatto aggiunto prima di quell'ora. Aggiungerlo di
  nuovo dopo vale;
- **un codice che ho già non si sostituisce**: `request` con un contatto della stessa radice lo rende com'è, con
  un'altra radice è `PeopleDetected` (la scheda falsa di S5); così anche l'accettazione e la vicinanza.

**Prima offline anche per le impronte (R2, R6).** Bloccare, togliere, sbloccare e ogni gettone nuovo (richieste,
accettazioni, gruppi, vicinanza) valgono subito sul telefono: l'impronta da aggiungere o togliere nella casella va in coda
con le buste, e la coda la manda **prima** di loro. La coda si salva dopo ogni chiamata, e il lavoro in sottofondo la
finisce anche se WorkManager lo sostituisce: niente doppioni.

**Un messaggio prima della sua chiave (R2).** Una PMX1 di un contatto (o di un membro di un gruppo) con un'epoca della
conversazione che non ho ancora resta da parte, cifrata, fino a 100 buste, 1 MiB e 30 giorni; si apre quando arriva la
«chiave-chat» (o lo stato del gruppo) e torna come `PeopleEvent.Message` col suo numero di busta.

**I tipi della Chat dentro le buste (F10.16, M-44 + S4).** Il contratto è `people.chat` di `e2e.json` (progetto del canale
della Chat di Pampa Mail, § 2.2–§ 2.4). Il server non vede i tipi: stanno nel contenuto cifrato.
- **I campi comuni**: ogni contenuto nuovo porta `t`, `v` (oggi 1), `id` (il `mid`: 16 byte a caso, uguale in tutte le
  copie dello stesso messaggio) e `at`; `q: 1` se è silenzioso. `condivisione` e `risposta` aggiungono solo `v`.
- **Fissati coi vettori**: `messaggio` (`text` fino a 8.000 caratteri e 16 KB; `re = { id, a }`, il `mid` citato e la
  casella del suo autore, senza pezzi di testo; `seal = { k }`), `file` (la forma; la chiave è di M-25), `letta`
  (silenziosa, fino a 100 `mid`), `copia` e `letta-mia` (CDXB a me stesso, con `to`: la casella dell'altro o l'id del
  gruppo, mai il filo). **Riservati** (`ChatTypes.RESERVED`): `invito-gruppo` e i quattro tipi del sigillo, trattati
  come sconosciuti finché M-26 non fissa il primo e lo Store non accende il rito (`PeopleConfig.chatSeals`). Dalla
  F8.115 i quattro tipi del sigillo hanno la forma fissata (`ChatTypes.sigilloProposta`, `sigilloOk`, `sigilloVia`,
  `sigillato`; `problem` li controlla): una proposta con un profilo diverso dai due si scarta prima di Argon2id. Nelle buste una persona è la sua **casella**, mai `pid`, `cid` o il
  codice `PMP-`.
- **Gli sconosciuti**: con `q` spariscono in silenzio, senza `q` diventano `PeopleEvent.Unknown` (per Mail una voce
  `unknown`). **Mai più una notifica dello Store per ogni busta.** Un `messaggio`, `file` o `letta` con la forma
  sbagliata (anche senza `v`, `id` o `at`) è `Detected`.
- **`minStore` non consuma**: una busta per uno Store più nuovo resta chiusa fra quelle in attesa (100 buste, 1 MiB, 30
  giorni) e si riapre al primo ritiro dopo l'aggiornamento; intanto `PeopleEvent.TooNew`.
- **Il peso**: ogni busta chiusa dello stesso invio, compresa la copia (che porta anche la mia scheda), sta sotto 60 KB;
  se no `ChatTooLarge` e non parte niente (il provider risponde `too_large`).
- **Il filtro delle buste è per mittente e filo**: la chiave è casella + filo + id della busta (in 16 byte di SHA-256).
  Due mittenti con lo stesso id passano tutti e due; le voci di prima (l'id da solo) valgono ancora. Una busta si segna
  solo quando è presa davvero: una falsa con l'id di una vera non la fa sparire.
- **L'evento di un messaggio** porta l'autore verificato (`from`, la casella), il filo e l'id della busta
  (`PeopleEvent.Message.envelope`): è ciò su cui si costruisce il riferimento della Chat.

**La firma dei gruppi (F10.16, decisione di Alessio «dal primo giorno»).** Ogni contenuto che viaggia con la chiave di
un gruppo sta nell'**involucro firmato** di `GroupSigned`: `d` (il contenuto come testo), `w` (la casella di chi scrive),
`e` (la sua epoca di lavoro), `s` (Ed25519 della sua chiave di lavoro su `"pampa/v1/gruppo-firma|<gruppo>|<w>|<e>|" ‖ d`)
e, facoltativo, `k` (le sue chiavi di lavoro firmate dalla radice). La firma **non** copre l'epoca del gruppo né il
destinatario: è una per tutti i membri. Chi riceve, prima di dare qualunque cosa:
- senza involucro o senza firma, con `w` diverso dalla casella da cui arriva o una firma che non torna: scarta;
- `e` più nuova con `k` firmato dalla radice (o con la scheda di contatto già arrivata): aggiorna le chiavi del membro
  e passa; senza, la busta aspetta le chiavi;
- `e` più vecchia: passa solo se la busta è chiusa con un'epoca del gruppo precedente a quella in cui ho saputo delle
  chiavi nuove (`GroupMember.keysAt`, con le chiavi di prima in `older`); altrimenti scarta;
- 3 scarti (o stati scartati) in un giorno nello stesso gruppo: `PeopleEvent.GroupIntegrity`, al più una al giorno.

Chi ha rinnovato le chiavi mette `k` finché lo stato del gruppo non riporta la sua epoca nuova; e `rotateWork` **rifirma**
i messaggi di gruppo ancora in coda (stesso `d`, stesso `mid`), richiusi con l'epoca del gruppo di prima. **Nello stato
`gruppo` ogni membro porta `sig`**, la firma della sua radice sulle sue chiavi: `GroupMemberKeys.verify` controlla codice
e casella dalla radice, la firma, la radice uguale a quella che conosco per quella casella o quel codice, e nella mia voce
una mia chiave (anche vecchia, o più nuova firmata dalla mia radice). Un membro che non passa, o senza `sig`, fa
scartare lo stato intero. Le chiavi di un membro non tornano indietro: tengo le più nuove e applico il resto. Lo stato e
`fuori` li manda l'amministratore riconosciuto **per casella e radice**, non per codice. Il resto dei gruppi (registro,
più amministratori, chiavi a parte) è di M-26.

**I record degli spazi portano le chiavi di chi scrive (R2).** Dentro il record, accanto alla firma, c'è il campo
facoltativo `k`: le chiavi di lavoro pubbliche di chi scrive, firmate dalla sua radice. Chi legge controlla la firma con
la scheda fra gli scriventi se è della stessa epoca, altrimenti con `k`, se la radice è quella che il proprietario ha
messo fra gli scriventi: chi rinnova le chiavi resta leggibile per tutti. Un record senza `k` (engine di prima) si legge
come prima. Ogni guasto di un record è `SyncSealException`, mai un'altra eccezione.

## Trappole

- `PeopleClient` vuole la persona (`PersonaStore.create`) prima di tutto: senza, `identity()` fallisce.
- **Un `messaggio` di prima di F10.16** (solo `t` e `text`) non è più valido: chi riceve lo scarta. Si scrive coi
  costruttori di `ChatTypes`.
- **Un gruppo nato prima di F10.16** ha membri senza `sig`: i suoi stati si scartano interi. Si rifà il gruppo (sono
  solo telefoni di prova: il server delle persone non è ancora acceso).
- Un dispositivo che ritira **non** rimanda la rubrica per ciò che riceve (lo riceve anche l'altro): solo per ciò che fa.
- `SharedSpace.put/add/remove` senza gettone di scrittura sono `IllegalStateException`: una scrittura che il server
  rifiuterebbe resterebbe in coda e fermerebbe anche la lettura dello spazio.
- Il canale aperto (`PeopleSocket`) va solo ad app aperta; in sottofondo suona il campanello ([push-fcm](push-fcm.md)).
  Se per due ping e mezzo non arriva niente (nemmeno il «pong»), la lettura scade e il canale si chiude con 1006 (R2).
- Chi ritira con `pickup()` senza `PeopleDispatcher` lascia le consegne nella coda (fino a 500): il primo `dispatch` le
  smista. Di `dispatch(events)` contano solo la coda e le consegne fatte a mano, oltre il cursore.
- **Lo stato che non si apre più** (R1): con la chiave del Keystore persa o invalidata, o il file troncato,
  `PeopleStateStore` mette da parte il file accanto (`persone.bin.rotto-<ora>`, mai buttato), riparte vuoto e lo dice in
  `setAside`. Lo Store lo mostra e riprende la rubrica dal server (`importRubrica`). Con la classe consegna chiusa
  (`PersonLockedException`, prima del primo sblocco) non tocca niente: si riprova dopo.
- **La rubrica ripartita non copre quella del server** (R39.5, IA-1): finché `importRubrica` non ha ripreso la copia,
  `exportRubrica` con una versione dopo la prima lancia `IOException`, anche dopo un riavvio. `rubricaRestarted` lo dice. Se la
  copia non si può più aprire (per esempio dopo «Ricomincia»), `acceptRestartedRubrica()` riparte da questo telefono, **solo
  dopo una risposta della persona**.
- **«Non c'è» solo se è certo** (R39.5, IA-1): persona, stato, gruppi, coda di Mail, permessi e sigilli danno `IOException` se
  il disco non risponde, invece di ripartire vuoti e coprire il file buono. `PersonaStore.exists` è falso solo se la persona di
  sicuro non c'è, e `create` nel dubbio non riscrive la radice: una rimasta sola va accanto (`persona-radice.bin.rotto-<ora>`).
- **`PersonaStore.wipe()` può lanciare `IOException`** (R39.5): ha provato tutti i file e qualcuno è rimasto. Chi pulisce più
  archivi li provi tutti, poi richiami quelli che hanno fallito.

## Le prove

`CodexVectorsTest` (i vettori degli standard di Codex e gli stessi byte della copia di riferimento di Codex),
`ServerVectorsTest` (i vettori del server), `PeopleCryptoTest`, `PersonaTest`, `PeopleBenchTest` (tre persone con due
dispositivi, gruppi da 30 e 100, server ostile, telefono rubato, campanello finto, coda in uscita, tetti),
`PeopleHttpTest` (MockWebServer e il WebSocket di OkHttp), `SharedSpaceTest`, `NearbyPairingTest`, `PeopleStoreTest`
(anche il ritiro che cade alla seconda pagina o scade, con lo Store che riparte), `PeopleStateStoreTest` (il file che non
si apre),
`PeopleWorkTest` (la coda con WorkManager, senza rete e col telefono in tasca).
`PeopleR2Test` e `PeopleSocketR2Test` (R2: busta malformata, schede, spazi e gruppi rimandati, persona e rubrica vecchie,
contatto tolto che torna, blocco senza rete, messaggio prima della chiave, coda fermata a metà, contatto ri-aggiunto, il
canale che tace).
`ChatVectorsTest` (F10.16: i vettori di `people.chat` scritti dal server con WebCrypto, rifatti al byte; i casi da
rifiutare) e `PeopleChatM44Test` (l'involucro firmato, le chiavi dei membri, chi manda lo stato, la rifirma in coda, gli
sconosciuti, `minStore`, il filtro per mittente, il peso con la copia, `copia` e `letta-mia`).
`ChatSealTypesTest` (F8.115: i tipi del sigillo contro i vettori di `chat-seal/vectors.json`, le forme storte, il seme
uguale prima e dopo una richiusura del gruppo) e `PeopleChatSealsTest` (il rito con due persone vere sul server finto e
Argon2id vero: proposta, parola sbagliata e giusta, stati sul tablet, `needs_word`, il telefono nuovo col descrittore,
rimandi, scadenza, due proposte insieme, il sigillo tolto, le porte di `chat.seal.*`, l'interruttore spento).
`PeopleChatSealsSeguitoTest` (F8.115b, 20 prove sul banco `SealBench`, con le buste ritirate e passate dopo, in un altro
ordine o mai, su telefono e tablet: proposte vecchie, sì prima della proposta, copie perse, ripristini, rubrica senza
il contatto, scadenza, limite sulla parola, «Richiudi» durante Argon2id, il finto allo specchio, l'interruttore
spento, la risposta di `open`), `PeopleChatSealsCodaTest` (la coda nel file dopo un arresto, `SendCheck.Waiting`),
`RiteStoreTest` (F8.115c–d, 8 prove: il banco del rito `RiteBench` sullo Store vero, quattro `PeopleChatSeals` con le
buste vere, coi copioni brevi di F8.115d e le buste di ogni dispositivo in ordine, ogni caso rifatto sulla macchina con
gli stessi stati) e
`F8p115dSigilliTest` (F8.115d, 19 prove: il «sì» sul tablet che aspetta la conferma e il «sì» falso, la prova attesa
dopo «Richiudi» e il rinvio della proposta detta accettata, la proposta
presa, le buste senza proposta con l'ora nel futuro, il descrittore su un sigillo noto, «Richiudi» e l'uscita durante
`begin`, i tentativi, `unsealed` e `waiting`) e
`PeopleChatSealsCloseR37Test` (R37 · ST-12, 4 prove: `close()` azzera le chiavi in memoria e il file resta com'è, due chiamate e nessun file creato, l'istanza chiusa si rilegge, la derivazione in corso non rimette la chiave) e
`F8p115eSigilliTest` (F8.115e, 4 prove: la copia del mio «sì» a una proposta di Marco con lo stesso nome, dopo
«Richiudi» e arrivata prima della proposta; «Annulla» durante `begin` con una parola nuova, e la stessa senza «Annulla»).
Il passaggio Store → app col provider vero è `PeopleBridgeTest` in `engine-account-host`.
`PeopleChatGrantRulesTest` (F8.126): le regole del § 1.2 sul gestore della Chat, una per prova (i controlli in ordine,
le due eccezioni, `g` in ogni risposta e nuovo a ogni cambio, il sì per account e installazione, la revoca prima e dopo
il punto d'uscita, lo Store che riparte, «Ricomincia»). `PeopleChatSendRulesTest`: le regole del § 3.1 e della ricezione a due, una
per prova, con le persone vere sul server finto. `PeopleChatReceiveRulesTest`: le letture (§ 3.4) e la ricezione
dai miei dispositivi, delle `letta`, delle cose condivise e delle buste sconosciute, con Ada su due dispositivi. Il
corredo del contratto sul gestore vero è `VeroBaseTest` in `engine-account-host`.
