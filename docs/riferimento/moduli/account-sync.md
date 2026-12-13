<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/account-sync.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-account-sync

L'Account Pampa per i **dati di un'app** (F10.9, richieste E-145, E-146, E-147, E-149 di Pampa Archive): il relay e il
sigillo di `sync.data` per [sync](sync.md), il backup dell'app, e il legame fra il registro di `engine-sync` e l'account
dello Store. Pacchetto `dev.antigravity.fluidengine.account.sync`. **Opt-in**, senza interfaccia.

I token e le chiavi li da' Pampa Store sul telefono, attraverso [account](account.md), che resta **senza rete** (R9). La
rete verso `account.pampa-apps.com` la fa questo modulo, per l'app, col token dello Store (`PampaServerClient`, sopra
`HttpURLConnection`; il manifest del modulo porta `INTERNET`). E' lo stesso relay che lo Store usa per i luoghi
([account-host](account-host.md), `AccountSyncRelay`, che dalla F10.9 passa da qui).

```groovy
implementation project(':engine-account-sync')      // porta engine-account ed engine-sync
testImplementation project(':engine-account-testing') // lo Store finto (E-149)
```

Catalogo completo delle firme: [`../api/account-sync.md`](../api/account-sync.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| il relay e il sigillo per `FluidSync.open` | `PampaAppSync.of(context)`: `syncRelay()`, `syncSealer()`, poi `bind(fluidSync)` |
| il registro che segue l'account dello Store (ingresso, uscita, cambio d'account) | `PampaSyncAccount.align(fluidSync, stato) { domanda -> … }` → `SyncAlignment`; la domanda (`SyncMergeQuestion`) porta il conto di cio' che «Non unire» toglie |
| quanti dati esistono solo su questo telefono | `fluidSync.localOnlyCounts()` (per spazio, non cambia niente) |
| l'uscita da remoto (Q-38 di Archive) | `PampaAccount.onWiped(context) { fluidSync.detach(clearing = setOf(SyncSpaceId("server"))) }` |
| il backup dell'app | `PampaBackups.backUp(context, source)` → `PampaBackupOutcome` |
| il backup di ogni giorno | `PampaBackups.schedule(context)` e l'`Application` che implementa `PampaBackupHost` |
| il ripristino scelto dalla persona | `PampaBackups.restore(context, n, source)` → `PampaRestoreOutcome`; l'elenco da `PampaAccount.availableBackups(context)` |
| rimettere dal backup cio' che e' stato cancellato, su tutti i dispositivi (Q-37) | dentro `PampaBackupSource.restore`, `space.restore(id) { … }` di [sync](sync.md); `needsSync` vuol dire «sincronizza prima» |
| risincronizzare quando il relay scrive nei miei dati (FW-11) | `PampaAccount.client(context).addChangeListener { if (AccountProtocol.What.SYNC_DATA in it) fluidSync.syncAll() }` |
| provare tutto senza Store e senza server | `FakeAccountStore` e `FakePampaServer` di [account-testing](account-testing.md) |

## Come funziona

**Il relay** (`PampaSyncRelay`, E-145). `GET` e `POST /v1/sync/{raccolta}` col token `sync` / `sync.data`. Ogni spazio
di `engine-sync` e' una raccolta del server: **l'identificativo dello spazio e' il nome della raccolta** (minuscole, cifre,
`_ . -`, al piu' 64 caratteri; `places` e' dello Store). Uno spazio con un altro nome si ferma prima della rete
(`bad_collection`). Il server accetta al piu' 40 modifiche per invio: `SyncConfig(pushBatchSize = 40)`. Gli errori:

| dal server | per `engine-sync` | cosa dice lo stato |
|---|---|---|
| nessuna rete, `5xx`, `unavailable` | `SyncFailure.Offline` | «Sei offline: le modifiche restano qui.» |
| `429` | `SyncFailure.RetryLater(retryAfter)` | «Il servizio chiede di aspettare…» |
| `507 quota_exceeded` | `SyncFailure.Rejected(SyncFailure.QuotaExceeded)` | «Lo spazio dell'account per quest'app è pieno…» (`SyncPhrases.quotaFull`), **non** «offline» (prima della F10.9 diceva offline per sempre) |
| `507 storage_full` | `SyncFailure.RetryLater` (un quarto d'ora se il server non dice quanto) | «Il servizio chiede di aspettare…» |
| `401 unauthorized` | il token si butta e si riprova **una volta**: la richiesta allo Store porta l'impronta del token rifiutato (`AccountProtocol.KEY_REJECTED_TOKEN`) e lo Store ne da' uno nuovo invece di quello in cache; stessa chiave d'idempotenza. Uno Store di prima ignora il campo: dopo un tentativo, `unauthorized` | |
| il resto | `SyncFailure.Rejected(codice)` | «La sincronizzazione si è fermata.» |

**Il token** (`PampaAppTokens`). Si chiede allo Store (`PampaAccountClient.token("sync", setOf("sync.data"))`) **al
primo accesso**, si tiene in memoria e si usa finche' mancano piu' di 60 secondi alla scadenza (15 minuti); poi se ne
chiede un altro da solo. Gli esiti dello Store: `Offline` → offline; `Unavailable` (lo Store non ha risposto) → riprova
fra un minuto; `SignedOut`, `NotAllowed`, `Disconnected`, nessuno Store → `Rejected` con `signed_out`, `not_allowed`,
`app_disconnected`, `no_store`.

**Il sigillo** (`PampaSyncSealer`). `PampaRecordCipher` di [account](account.md) con le chiavi `appKey(KeyPurpose.APP)`:
la busta `{v,e,alg,n,c}` di `e2e.json` e i dati associati `accountId|pacchetto|raccolta|idRiga|versione` (K4), piu' il
controllo delle versioni tornate indietro (M12). Le chiavi stanno in memoria; una riga di un'epoca che manca le fa
richiedere una volta (una rotazione su un altro dispositivo). Senza chiavi (`NoE2e`, `Locked`, `NeedsDoor`, …) il sigillo
non si fa: le modifiche aspettano sul telefono e lo stato dice «Le modifiche aspettano la chiave dell'account».
**`Locked` vuol dire due cose** (R-07) che lo Store non distingue sul filo: il telefono non ancora sbloccato
dall'accensione, oppure le chiavi di lavoro di quest'app **mai ricavate** dallo Store (Archive installato dopo
l'ingresso, finche' lo Store non chiama `refreshWorkKeys`). L'app riprova al giro dopo e, se ascolta l'avviso `keys`,
subito; il messaggio del sigillo le dice tutte e due. Lo Store deve fare la sua parte ([account-host](account-host.md),
«Q-36: cosa deve fare lo Store»).

**Un account solo per registro (FW-12).** `bind(fluidSync)` lega relay e sigillo all'account a cui e' collegato il
registro (`FluidSync.accountLinkNow`, dalla memoria: niente transazione a ogni riga). Un token o delle chiavi di un altro
account (lo Store ha cambiato account e l'app non ha ancora allineato) non scrivono niente: `Rejected("account_changed")`.
Un token o delle chiavi **senza** `accountId` (lo Store lo toglie quando l'account cambia mentre risponde, R-06) si
richiedono una volta; se manca ancora, `Rejected("account_unknown")` o il sigillo che aspetta. Un token ancora buono
dell'account di prima, quando il registro passa al nuovo, si butta e se ne chiede uno nuovo. Archive esce con uno Store
R36 o piu' nuovo, che dice sempre l'account quando non cambia.

**Il registro che segue l'account** (`PampaSyncAccount.align`, Q-36, Q-38, Q-39). Si chiama all'avvio e a ogni cambio
di `PampaAccount.state`:
- **entrato**: si collega subito (`FluidSync.attach`). Il primo account, o lo stesso di prima: unione, **senza
  domande**. Un account diverso dall'ultimo: chiede `askMerge(SyncMergeQuestion(prima, adesso, localOnly))` (Q-39,
  «Unisci» o «Non unire»). `localOnly` e' il conto, per spazio, dei dati che esistono **solo su questo telefono** (nati
  qui, anche da staccato, mai partiti, o cambiati senza che il cambio sia partito): **«Non unire» li toglie**, decisione
  di Alessio del 13/12/2026 («Si tolgono, con l'avviso»), e la domanda li dice col numero;
- **uscito da se'**: si stacca (`FluidSync.detach`), i dati restano sul telefono;
- senza Store o con uno Store vecchio: non tocca niente.

**Il backup** (`PampaBackupJob`, E-146). Il pacchetto di `PampaBackupFormat` chiuso sotto `K_bak(app, epoca)`
(`appKey(KeyPurpose.BACKUP)`), col token `sync.backup`:
- **solo se e' cambiato qualcosa**: l'impronta del contenuto vale per un account e un'epoca (come lo Store, R2): un altro
  account o una chiave nuova caricano di nuovo. L'impronta sta in `noBackupFilesDir/pampa-backup`;
- il numero e' il successivo dell'ultimo backup dell'app (`GET /v1/backups`), `PUT /v1/backups/{n}` con l'epoca in
  `pampa-backup-epoch`; un `409 backup_order` (un altro dispositivo e' passato prima) rilegge l'elenco e riprova una volta;
- gli esiti sono quelli di `StoreBackupJob.Outcome` dello Store (`Uploaded`, `Unchanged`, `NoE2e`, `Locked`, `SignedOut`,
  `Offline`, `Failed`), piu' `NoStore` e `RetryLater` (il `429`, col `retryAfter` del server);
- `409 backup_order`: sul server e' `409 conflict` con `reason: "backup_order"` (`src/routes/backups.ts`); il contratto
  copiato (`errors.json`) non elenca i motivi;
- prima l'impronta, poi il token: un giorno senza cambiamenti chiede allo Store solo le chiavi (R-11);
- `PampaBackups.schedule` fa un lavoro solo, una volta al giorno, con la rete e la batteria non scarica
  (`PampaBackupWorker`): `Offline` riprova col backoff; il `429` aspetta il `retryAfter` del server con un lavoro unico
  (`PampaBackups.retryAfter`); `Locked` non riprova a vuoto (giro dopo, o all'avviso `keys`); si ferma su `Failed`.

**Il ripristino** (`restore(n, source)`). Scarica il backup `n`, lo apre con la chiave dell'epoca scritta nella sua testa
(richiedendo le chiavi una volta se manca) e lo passa a `PampaBackupSource.restore`. Un backup di un altro account, di
un'altra app o con un altro numero non si apre (`Failed("unreadable")`); uno che non c'e' e' `NotFound`. L'engine non lo
chiama mai da solo.

## Q-36 · Che cosa serve perche' la sincronizzazione parta senza consenso

Verificato nel codice dello Store (`engine-account-host`) e dell'account (`engine-account`), base `cf4862a0`:
- **Il token non ha nessun passo di consenso.** `AccountHostProvider.token` → `AccountSession.appToken`: (1) qualcuno e'
  entrato; (2) la tabella sul telefono (`AppPolicy.allows`, uguale ad `apps.json`) da' all'app il pubblico `sync` con
  `sync.data` (Pampa Archive c'e', con `sync.data` e `sync.backup`) e il chiamante e' riconosciuto dal sistema, con la
  firma dello Store; (3) la cache dei token; (4) `POST /v1/apps/{pacchetto}/token` col token dello Store. Nessuna
  schermata. Il token si chiede al primo accesso del relay, non al login.
- **L'unico «no» del server che somiglia a un consenso e' `app_disconnected`**: solo dopo «Scollega» nello Store
  (`DELETE /v1/apps/{pacchetto}`); si torna con `POST /v1/apps/{pacchetto}/connect`, dallo Store. L'app lo vede come
  `TokenResult.Disconnected` e il relay come `app_disconnected`.
- **Le chiavi non hanno consenso, ma due condizioni dello Store.** `CustodyService.appKey` risponde solo se (a) **la
  cifratura e' partita** (`keyring.hasCustody`; altrimenti `NoE2e`: «nessuna cosa cifrata ancora», Q11) e (b) **le chiavi
  di lavoro dell'app sono state ricavate** (`CustodyKeyring.refreshWorkKeys`, che vuole la chiave madre a telefono
  sbloccato; altrimenti `Locked`). Le ricava `CustodyService.refreshWorkKeys()` per le app della tabella **installate**
  (`AppPolicy.workKeyGrants(installed)`), ma nell'engine nessuno la chiama: lo fa lo Store, «al primo sblocco, o quando
  cambia la tabella delle app».
- **Quindi, per Q-36, lo Store deve** fare le quattro cose scritte in [account-host](account-host.md) («Q-36: cosa deve
  fare lo Store»): la cifratura all'ingresso, `refreshWorkKeys()` nei momenti giusti, l'avviso `keys` dopo, e
  `notifySyncData` dal campanello. Fino ad allora l'app ha `Locked` (o `NoE2e`) e riprova da sola. Lato app non serve
  niente: `align` collega il registro all'ingresso e la prima sincronizzazione chiede token e chiavi.

## E-148 · L'avviso `sync.data` dal campanello (punto aperto)

`AccountChangedBroadcaster.notifySyncData(pacchetto)` (R36, FW-11) non ha chiamanti nell'engine: le sue prove lo chiamano
a mano (`SyncDataNoticeFw11Test`). Chi lo deve chiamare e' lo Store, dal messaggio del campanello FCM che dice quale
raccolta `sync.data` di quale app e' cambiata. **Il codice dello Store non e' su questa macchina**: non si puo'
verificare qui, e resta un punto aperto per lo Store. Intanto un'app risincronizza all'avvio, dopo ogni modifica
(`FluidSyncWork`), al ritorno in primo piano e ogni sei ore (`FluidSyncWork.schedulePeriodic`); quando l'avviso arriva,
la ricetta sopra lo fa subito.

## Ricette per un'app

**Il motore** (una volta, nell'`Application`):

```kotlin
class App : Application(), FluidSyncHost, PampaBackupHost {
  val account by lazy { PampaAppSync.of(this) }
  override val fluidSync by lazy {
    FluidSync.open(this, relay = account.syncRelay(), sealer = account.syncSealer(), config = SyncConfig(pushBatchSize = 40))
      .also(account::bind)
  }
  override fun pampaBackupSource(): PampaBackupSource? = if (backupOn) ArchiveBackup(this) else null
}
```

**Login e sincronizzazione accesa (Q-36).** Nessun interruttore e nessun consenso: all'ingresso si collega e parte.

```kotlin
PampaAccount.state(context).collect { state ->
  when (PampaSyncAccount.align(app.fluidSync, state) { q -> askMergeDialog(q) }) {
    is SyncAlignment.Attached -> { app.fluidSync.syncAll(); PampaBackups.schedule(context) }
    SyncAlignment.Detached -> PampaBackups.cancel(context)
    SyncAlignment.Unchanged -> Unit
  }
}
PampaAccount.client(context).addChangeListener { if (AccountProtocol.What.SYNC_DATA in it) app.fluidSync.syncAll() }
```

**Backup.** `PampaBackups.backUp(context, source)` quando l'app vuole (o il lavoro di ogni giorno):
`Uploaded` e `Unchanged` sono a posto; `NoE2e` dice che la cifratura non e' partita; `Locked` riprova all'avviso `keys` o
al giro dopo; `Offline` e `RetryLater(attesa)` riprovano (dopo l'attesa del server); `Failed("quota_exceeded")` e' lo
spazio pieno; `Failed("account_unknown")` e `Failed("account_changed")` sono FW-12.

**Ripristino** (scelto dalla persona; con la sincronizzazione accesa rimette anche cio' che e' stato tolto dopo, Q-37):

```kotlin
val backups = PampaAccount.availableBackups(context)            // «Ripristinare i dati di ieri?»
val favorites = app.fluidSync.space(SyncSpaceId("preferiti"))
favorites.sync()                                                 // R-05: prima una lettura dal relay (telefono nuovo)
PampaBackups.restore(context, backups.first().n, object : PampaBackupSource {
  override val schema = 2
  override suspend fun collect() = …
  override suspend fun restore(backup: BackupPackage) {
    val moved = HashMap<String, String>()                        // vecchio id → nuovo, per le etichette
    for (fav in readFavorites(backup)) {
      val r = favorites.restore(fav.syncId) { text("k", fav.key); text("nome", fav.name) }
      if (r.needsSync) return                                    // offline: si riprova dopo una sincronizzazione
      if (r.reborn) { moved[fav.syncId] = r.recordId; dao.setSyncId(fav.key, r.recordId) }
    }
    for (label in readLabels(backup)) …                          // le etichette puntano a moved[id] ?: id
  }
})
```

Non toglie cio' che e' stato aggiunto dopo e non riporta indietro cio' che e' cambiato dopo il backup: `restore` di serie
(`onlyIfMissing = true`) lascia com'e' un elemento vivo e fa rinascere solo cio' che manca (R-13). Un elemento rinato ha
un identificativo nuovo: i riferimenti dentro altri spazi (un'etichetta che punta a un preferito) si rimappano nello
stesso giro, prima di scriverli.

**Uscita da remoto (Q-38 di Archive).** Si tolgono l'elenco dei server e le password (che sono dell'app); preferiti ed
etichette restano. Il registro si stacca dall'account in una transazione. `detach` si puo' chiamare dal gestore di
`onWiped` anche mentre una sincronizzazione aspetta un token dallo Store (R-01): non la aspetta, la annulla (finisce con
«staccato») e i server se ne vanno subito.

```kotlin
PampaAccount.onWiped(context) {
  app.fluidSync.detach(clearing = setOf(SyncSpaceId("server")))
  PampaBackups.cancel(context)
  passwords.clear()
}
```

Rientrando con lo stesso account `align` unisce senza chiedere, e i server tornano dal relay.

**Cambio d'account (Q-39).** `align` chiede con una `SyncMergeQuestion`: «Unisci» porta i dati del telefono nel nuovo
account; «Non unire» li toglie dal telefono, **anche quelli che non sono in nessun account**, e riparte da quelli del
nuovo account. La domanda lo dice col numero:

```kotlin
PampaSyncAccount.align(app.fluidSync, state) { q ->
  val lost = q.localOnly[SyncSpaceId("preferiti")] ?: 0
  val warning = if (lost > 0) "$lost preferiti non sono salvati in nessun account e andranno persi." else null
  askMergeDialog(next = q.next, warning = warning)               // true «Unisci», false «Non unire»
}
```

Un token o delle chiavi del nuovo account non scrivono mai nel registro del vecchio (FW-12).

## I limiti, scritti

- Le rinascite (Q-37) hanno un identificativo nuovo: la lapide sul relay resta e vince sempre sullo stesso
  identificativo. L'app che tiene l'identificativo nei suoi dati lo aggiorna.
- «Non unire» toglie tutti i dati di questo telefono dagli spazi del registro, compresi quelli solo locali; la domanda li
  conta prima (`localOnlyCounts`).
- `Locked` non dice se il telefono e' solo chiuso o se lo Store non ha mai ricavato le chiavi (R-07): il filo del
  protocollo non lo distingue, e un motivo nuovo un'app di prima lo leggerebbe come «non ammesso».
- Il server finto segue il contratto v1 delle rotte `sync` e `backups` (`routes.json`, `errors.json`, `examples.json`);
  `backup_order` e' il motivo di `409 conflict` che il server dice in `src/routes/backups.ts`, ma il contratto non elenca i
  motivi: e' un debito del server.
- Le righe grandi (`blob`) non si usano per le app: `syncRelay()` le rifiuta come il relay dei luoghi.
- E-150 (lo stato di uno spazio grande) ed E-151 (il registro cifrato) restano fuori.

## Le prove

`engine-account-sync/src/test`, in Robolectric, tutto coi finti (nessuna rete):
- `PampaAppSyncF109Test` (E-145, Q-36, Q-38, Q-39, FW-11, FW-12): ingresso senza consenso e righe cifrate sul server;
  il token tenuto fino alla scadenza e rinnovato da solo; `401` rinnovato una volta; la quota piena che non e'
  «offline» e il server pieno che aspetta; un token di un altro account che non scrive; una riga spostata che non si apre;
  le raccolte rifiutate prima della rete; senza cifratura le modifiche aspettano; il cambio d'account con e senza
  unione; l'uscita e il rientro senza domande; l'uscita da remoto di Q-38; l'avviso `sync.data`.
- `PampaBackupsF109Test` (E-146, Q-37): sigillato, uguale non parte, cambiato prende il numero dopo; impronta per
  account ed epoca; `409 conflict`/`backup_order` una volta e per sempre; `429`; gli esiti dello Store; il ripristino e il
  backup di un altro account che non si apre; il ripristino con la sincronizzazione accesa che fa rinascere l'elemento
  sull'altro telefono; il lavoro di ogni giorno unico.
- `PampaAccountRevisioneF109Test` (dopo la revisione): l'uscita da remoto durante una richiesta di token non si blocca
  (R-01, coi latch), su avvio a freddo (`host == null`, via `token` e `appKey`) `onWiped` non si auto-annulla e svuota
  `server`, le chiamate concorrenti a freddo si coalescono senza `NoStore` spuri, `close()` non annulla il chiamante
  vivo, e `PampaHttp.Default` si disconnette subito su cancellazione; la domanda di Q-39 col conto dei dati solo locali
  (R-02); token e chiavi senza account (R-06, anche nel backup); il `401` con lo Store che tiene il token in cache, e
  con uno Store di prima (R-08); l'account del registro letto in memoria (R-14); il backup uguale senza token e le
  scelte del lavoro di ogni giorno (R-11).
- In `engine-account-host`: `AccountSyncRelayF109Test` (lo Store dice «quota piena» anche per i luoghi; il resto come
  prima) e `TokenRejectedF109Test` (il token rifiutato si dimentica, R-08).
- In `engine-account-testing`: `FakeAccountStoreF109Test` (lo Store finto, con la cache dei token) e
  `FakePampaServerF109Test` (il server finto contro `errors.json`, `backup_order`, `op_reused`, `cursorExpired`, la quota
  in byte, i limiti al minuto).

## File

- `engine-account-sync/src/main/kotlin/dev/antigravity/fluidengine/account/sync/` — `PampaServer.kt` (il cliente del
  server, gli errori, il trasporto), `PampaSyncRelay.kt` (il relay comune), `PampaAppSync.kt` (token, sigillo,
  l'ingresso per l'app, `PampaSyncAccount`), `PampaBackups.kt` (il backup e il lavoro di ogni giorno),
  e, in `engine-account-testing`, `FakePampaServer.kt` (il server finto, fuori dall'AAR di ogni app: R-15).

**Dipendenze del modulo.** `api` su `engine-account`, `engine-sync` e kotlinx.serialization; `implementation`
WorkManager (Apache-2.0). Niente client HTTP in piu'.
