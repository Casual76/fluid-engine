<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/sync.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-sync

La sincronizzazione (F8.21, idea `sincronizzazione-offline`): **prima il registro, poi la rete**. Ogni modifica va subito
nel registro locale del dispositivo e l'app funziona tutta senza rete; quando la rete c'e', le modifiche partono **una volta
sola** verso il relay, sigillate da chi chiama; quello che arriva dagli altri dispositivi si **fonde** con le modifiche in
attesa. Pacchetto `dev.antigravity.fluidengine.sync`. **Opt-in**, senza interfaccia (il foglio della scelta e'
[revisions](revisions.md)). Riferimento Apple: CloudKit con `NSPersistentCloudKitContainer` e SwiftData sincronizzato.

**Pensato per l'Account Pampa** (`artifacts/ecosistema/account/`, F10.3, F10.4, F10.6): la destinazione principale e' il
relay cifrato dell'account (rotte `/v1/sync/{collection}` di `b/api.md` § 4.10). Ogni **spazio** (i dati di un'app di
una persona, oppure uno spazio condiviso fra piu' persone: una lista, un gruppo) ha il suo registro. **Il relay vede solo
byte sigillati**: la cifratura la mette l'account con il suo `SyncSealer`, l'engine non ha chiavi.

**Le pagine dell'Account Pampa (R4).** `SyncConfig.pageSize` chiede una dimensione al relay. Le righe accettate
insieme condividono lo stesso `seq`. Se il primo gruppo è più grande della pagina, il relay lo restituisce intero
e dà il cursore `next` quando ci sono altre righe. Il client può elaborare tutta la risposta con il cursore di sempre.

Catalogo completo delle firme: [`../api/sync.md`](../api/sync.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| il motore in un'app (registro su disco, WorkManager) | `FluidSync.open(context, relay, sealer)` e l'`Application` che implementa `FluidSyncHost` |
| aprire i dati di un'app o uno spazio condiviso | `sync.space(SyncSpaceId("…"))` |
| scrivere (subito nel registro, senza rete) | `space.edit(id) { text("titolo", …); longText("corpo", …); bool("fatto", true) }`, `space.create { … }`, `space.delete(id)` |
| leggere per l'interfaccia | `space.state` (`StateFlow<SyncSpaceState>`: elementi vivi, conflitti, modifiche in attesa) |
| lo stato nei componenti che ci sono gia' | `sync.status` (`SyncStatus`) per `FluidSyncIndicator`, `FluidSyncNotice`, `FluidSyncAction`; `sync.overview` per i numeri |
| sincronizzare adesso | `space.sync()` o `sync.syncAll()` (lo fa da solo `FluidSyncWorker` dopo ogni modifica, con la rete) |
| far scegliere fra due versioni | `space.state.value.conflicts` → il foglio di [revisions](revisions.md) → `space.resolve(id, campo, keep, shown)` |
| cifrare (la mette l'account) | un `SyncSealer` con i dati associati di `SyncSealContext` |
| provare la sincronizzazione senza rete | `MemorySyncRelay` (il relay in memoria) e `testing.FakeSyncRelay` (la rete che cade) |
| il registro in memoria (prove, scene) | `InMemorySyncStore` |
| un registro piccolo chiuso da me (la cassaforte) | `BlobSyncStore(load, save)`: tutto in un blob a ogni transazione che cambia qualcosa (F10.8, i luoghi dello Store). Leggere non salva (R39.5); `load` rende `null` solo se il blob non c'è mai stato (`readOrAbsent`), e se non si legge lancia |
| il relay e il sigillo dell'Account Pampa per i dati della mia app (F10.9) | [account-sync](account-sync.md): `PampaAppSync.of(context).syncRelay()` e `syncSealer()` |
| svuotare uno spazio solo, sul telefono (F10.9, E-147) | `sync.clearSpace(SyncSpaceId("server"))` |
| staccare il registro dall'account lasciando i dati (uscita, cambio d'account) | `sync.detach()`; con l'uscita da remoto di Archive (Q-38) `sync.detach(clearing = setOf(SyncSpaceId("server")))` |
| ricollegarlo, unendo i dati del telefono o no (Q-39) | `sync.attach(account, merge = true / false)`; dove sta adesso: `sync.accountLink()` (o `accountLinkNow`, dalla memoria) |
| quanti dati esistono solo su questo telefono (la domanda di «Non unire») | `sync.localOnlyCounts()` → `Map<SyncSpaceId, Int>` |
| rimettere un elemento del backup che ora manca (Q-37) | `space.restore(id) { … }` → `SyncRestored(recordId, reborn, changed, needsSync)` |

## Come funziona

Il relay dell'Account Pampa supporta le righe grandi per raccolte abilitate da chi le integra.
Invia l'impronta dei byte già sigillati, così il Worker distingue un rinvio da una modifica
diversa di pari lunghezza. Vedi [engine-account-host](account-host.md).

**Il documento.** Un elemento e' un `SyncDocument`: campi con un valore e lo **stamp** della scrittura che l'ha messo
(`SyncHlc`, orologio logico ibrido). I valori dicono come si fondono:

| valore | quando due dispositivi lo cambiano senza vedersi |
|---|---|
| `SyncValue.Text`, `Integer`, `Real`, `Bool`, `Bytes` | vince lo stamp piu' grande (l'ultimo), uguale su tutti i dispositivi |
| `SyncValue.LongText` | si fonde a tre vie, prima per righe e poi per parole dentro un passaggio conteso; due aggiunte nello stesso punto restano tutte e due. Se lo stesso passaggio e' cambiato in due modi, il campo tiene le due versioni (`SyncField.alternatives`) e chiede la scelta |
| la cancellazione | vince su tutto ed e' definitiva: il cestino da cui si recupera e' un campo dell'app |

**Gli orologi logici.** Lo stamp e' (millisecondi, contatore, dispositivo). Una modifica fatta dopo averne vista un'altra
ha sempre lo stamp piu' grande, anche con l'orologio del telefono indietro di ore. Il relay dice la sua ora a ogni
risposta, e l'orologio del dispositivo si corregge: due modifiche che non si sono viste le ordina l'ora vera.

**Il registro.** Per ogni elemento: lo stato locale, la base (l'ultima versione confermata dal relay) e la sua versione,
e le voci delle modifiche in attesa (`SyncJournalEntry`). Una modifica e la sua voce si scrivono in una transazione sola.
Le voci sono una per campo, ma le «modifiche in attesa» che vede chi usa l'app (`pending`, «3 modifiche in attesa») si
contano **per elemento**: una voce nuova con tre campi e' una modifica; «tieni tutte e due» ne fa due, l'elemento e la copia.
`SqliteSyncStore` lo tiene in SQLite della piattaforma (niente Room: nessun processore di annotazioni), in
`noBackupFilesDir`, fuori dal backup automatico.

**L'invio, una volta sola.** Le modifiche partono a pacchetti con una **chiave d'idempotenza**; il pacchetto e' salvato
nel registro **prima** di partire e si rimanda identico finche' non arriva la risposta. Se la rete cade a meta' (il relay
ha applicato, la risposta si e' persa) il rinvio ha la stessa risposta e non scrive due volte; se il relay ha gia'
dimenticato la chiave (24 ore), la propria scrittura che torna come «conflitto» e' riconosciuta come una conferma.

**L'unione.** Una scrittura passa solo se il relay ha ancora la versione su cui si e' lavorato (`baseVersion`); altrimenti
torna la riga attuale e il dispositivo fonde a tre vie (`SyncMerge`) e rimanda. Fondere e' idempotente: una versione gia'
vista non cambia niente.

**Pietre tombali e compattazione.** Le voci confermate se ne vanno dal registro; le pietre tombali restano 90 giorni
(come le lapidi del relay e di Notes), poi se ne vanno; un elemento nato e cancellato senza mai partire non lascia niente.

**Fermo per mesi (R4).** Il server dell'account ricorda l'ultima cancellazione rimossa per account, app e raccolta.
Quando il dispositivo ha un cursore più vecchio, `AccountSyncRelay` restituisce `CursorExpired` e il dispositivo
rilegge da zero. Le pagine successive della rilettura passano da `SyncSnapshotRelay` e il cursore finale avanza
anche se la raccolta è vuota. I dati confermati che il server non ha più si considerano cancellati. La cancellazione
prevale sulle loro modifiche in attesa (`SyncSpaceReport.supersededByDelete`). Le modifiche agli altri dati partono.
Se un invio parte prima della rilettura, una riga ormai assente con `baseVersion > 0` torna come conflitto
cancellato. Una pagina che promette altre righe deve far avanzare il cursore, altrimenti il giro si ferma con
`relay_senza_progressi`.

**Il sigillo.** Verso il relay passano solo i byte di `SyncSealer.seal`, legati con i dati associati a spazio, elemento e
versione (`SyncSealContext.associatedData()`): un relay che sposta o ripresenta un contenuto fa fallire l'apertura, e
l'elemento resta com'era (stato `ERROR`, codice `unreadable`). Se il sigillo non si fa (la chiave dell'account non
c'e' ancora) le modifiche aspettano sul telefono e lo stato lo dice (codice `seal`). Il registro sul telefono e' la verita' locale dell'app,
come il suo database; chi lo vuole cifrato anche lì passa un `SyncStore` che cifra (`engine-vault`, F8.23).
Dalla R4 la coda di un invio interrotto salva il documento sigillato e i metadati necessari a rimandarlo identico.
Al primo rinvio aggiorna anche le code salvate nel vecchio formato. Dopo un riavvio, la conferma viene registrata
aprendo il documento con la chiave dell'epoca dell'invio. Se quella chiave manca, il lotto e le modifiche più
recenti restano nel registro fino a un nuovo giro con la chiave disponibile.

**Una riga che non si apre non ferma lo spazio per sempre (R2).** Una riga che questo dispositivo non sa aprire (la
chiave di un'epoca che non ha ancora, un engine piu' nuovo, un contenuto rovinato) ferma il ritiro per qualche giro
(`SyncConfig.unreadableRetries`, tre di serie: il tempo perche' una chiave in ritardo arrivi da sola, con lo stato
`unreadable`). Poi resta da parte, col suo contenuto sigillato, e il cursore la passa: le altre righe arrivano e le
modifiche degli altri elementi partono. WorkManager riprova anche prima della soglia. Se più righe hanno lo stesso
cursore, la lettura interrotta riparte prima del gruppo. L'elemento messo da parte sta in
`SyncSpaceState.unreadable` (e in `SyncSpaceReport.unreadable`). Le sue modifiche locali restano in coda.
A ogni giro si riprova l'apertura. Una versione leggibile sblocca l'elemento anche se è più recente. Una riga
assente quando il relay viene riletto per intero esce dall'elenco. L'attesa sopravvive al riavvio.

**Il registro e l'account (F10.9, E-147).** Il registro sa a quale account e' legato (`SyncAccountLink`: quello di
adesso, l'ultimo, e se e' staccato). Tre operazioni, ognuna **in una transazione**, ripetibili e valide **con gli spazi
aperti** (aspettano la sincronizzazione in corso, poi rileggono gli spazi):
- `clearSpace(id)` svuota uno spazio **sul telefono**: elementi, coda, invio in volo, cursore, righe da parte. Il relay
  non cambia; col registro ancora collegato la prossima sincronizzazione rilegge le righe del relay.
- `detach(clearing)` stacca il registro: **i dati locali restano, con quello che si sa di loro** (cosa era gia' sul
  relay, cosa no); restano anche le modifiche e le **cancellazioni in coda**, che partono al rientro con lo stesso
  account (R-04); se ne vanno le lapidi confermate, gli invii in volo, i cursori e le righe da parte di **tutti** gli
  spazi, anche di quelli con il solo cursore; gli spazi in `clearing` si svuotano del tutto. Annulla l'invio unico di
  WorkManager (`SyncScheduler.cancelSync`, `FluidSyncWork.cancel`). **Non aspetta le sincronizzazioni in corso** (R-01):
  segna subito il registro come staccato e le annulla (finiscono con `SyncFailure.Detached`), cosi' si puo' chiamare da
  un gestore di `onWiped` anche mentre una sincronizzazione aspetta un token dallo Store. Finche' non si ricollega la
  sincronizzazione **non chiama il relay** e dice `SyncFailure.Detached` («La sincronizzazione è spenta: i dati restano
  su questo telefono»); si scrive ancora, in locale.
- `localOnlyCounts()` conta, per spazio, gli elementi che esistono **solo su questo telefono**: vivi e mai arrivati a un
  relay (nati qui, anche da staccato, o rimasti in coda) o cambiati senza che il cambio sia partito. Legge e basta.
- `attach(account, merge)` ricollega: con `merge` ogni elemento vivo e ogni cancellazione in coda tornano da mandare e la
  prima sincronizzazione rilegge tutto da capo e fonde (gli stessi identificativi: niente doppioni; una cancellazione in
  coda trova la riga viva e parte con la sua versione); senza `merge` («Non unire») **tutti** i dati del telefono se ne
  vanno, anche quelli solo locali (decisione di Alessio del 13/12/2026: «Si tolgono, con l'avviso»: la domanda li conta
  prima con `localOnlyCounts`), e si riparte dal relay. Collegato a un altro account, prima stacca. Il primo collegamento
  di un registro **mai collegato** (un'app che sincronizzava prima della F10.9) con `merge` lo prende com'e'.

Chi decide quando: l'app con [account-sync](account-sync.md) (`PampaSyncAccount.align` per ingresso, uscita e cambio
d'account; `onWiped` per l'uscita da remoto).

**Le rinascite (F10.9, Q-37).** La cancellazione resta definitiva, anche sul relay: una scrittura su una lapide torna come
conflitto e la lapide vince. Per rimettere un elemento del backup che ora manca (il ripristino con la sincronizzazione
accesa) `space.restore(id) { … }`: se `id` ha la lapide o il registro non lo conosce, l'elemento **rinasce con un
identificativo nuovo** (`SyncRestored.reborn`), e gli altri dispositivi lo vedono come un elemento nuovo. Se `id` e' vivo,
di serie non lo tocca (`onlyIfMissing = true`, R-13: le modifiche fatte dopo il backup restano); con `onlyIfMissing =
false` lo riscrive con stamp nuovi. Uno spazio che **non ha mai finito una lettura** dal relay (un telefono nuovo, dopo
`attach` o `clearSpace`) non fa rinascere niente e risponde `needsSync` (R-05): l'elemento potrebbe essere vivo sul relay,
e la rinascita sarebbe un doppione; l'app sincronizza e riprova. Controllo e scrittura stanno nella stessa transazione.
L'app che tiene l'identificativo nei suoi dati, o in altri spazi, lo aggiorna con `SyncRestored.recordId`.

**Lo spazio pieno (F10.9, E-145).** `SyncFailure.Rejected(SyncFailure.QuotaExceeded)` (il `507 quota_exceeded`
dell'account) dice «Lo spazio dell'account per quest'app è pieno: le modifiche restano qui.» (`SyncPhrases.quotaFull`),
non «offline», e WorkManager non riprova da solo.

## Usarlo in un'app

```kotlin
class App : Application(), FluidSyncHost {
  // F10.9 · L'Account Pampa per i dati dell'app: account-sync.md
  val account by lazy { PampaAppSync.of(this) }
  override val fluidSync by lazy {
    FluidSync.open(this, relay = account.syncRelay(), sealer = account.syncSealer(), config = SyncConfig(pushBatchSize = 40))
      .also(account::bind)
  }
}

val notes = app.fluidSync.space(SyncSpaceId("notes"))
val id = notes.create { text("titolo", "Spesa"); longText("corpo", "latte\npane\n") }
val state by notes.state.collectAsState()          // elementi, conflitti, modifiche in attesa
FluidSyncAction(status = app.fluidSync.status.collectAsState().value)
```

`FluidSync.open` mette il registro su disco, il nodo dell'installazione (`EngineInstallId` di
[storage](storage.md)) e l'invio con WorkManager: ogni modifica chiede un lavoro unico (`FluidSyncWork.request`, due
secondi d'attesa per raccogliere una raffica, vincolo di rete, pause crescenti dopo un errore); `FluidSyncWork.schedulePeriodic`
aggiunge un giro ogni sei ore. Un'esecuzione del worker fa al più tre giri. Se resta lavoro inviabile, WorkManager
continua con il suo backoff. Gli elementi messi da parte attendono il prossimo giro richiesto o periodico.
WorkManager si avvia con l'app tramite AndroidX Startup. L'app può inizializzarlo a mano.

## I limiti, scritti

- La destinazione e' il relay dell'account; gli adattatori per Drive, WebDAV e NAS non ci sono (c'e' l'interfaccia,
  `SyncRelay`).
- Prima del primo contatto col relay, due modifiche indipendenti le ordina l'ora del telefono. Uno stamp ricevuto molto
  nel futuro può spostare avanti l'orologio logico e ritardare la compattazione locale.
- Un elemento cancellato e gia' tolto dal registro, riscritto con lo **stesso** identificativo, rinasce solo se anche il
  relay ha gia' tolto la lapide (90 giorni); prima, la lapide del relay vince. Per gli elementi nuovi si usa `create`, che
  da' un identificativo casuale; per rimettere un elemento `restore` (F10.9), che rinasce con un identificativo nuovo.
- `detach` annulla una sincronizzazione in corso: quello che aveva gia' scritto resta, il resto riparte al rientro.
- Il sigillo lega contenuto, spazio, elemento e versione. Il relay può servire a un dispositivo nuovo una versione
  vecchia come ultima. Il segno «cancellato» è un metadato del relay. Un relay compromesso può anche far apparire
  cancellato un elemento omettendolo dalla rilettura completa.
- Lo stato di uno spazio si ricalcola intero a ogni modifica: va bene per centinaia di elementi, non per centomila.

## Le prove

Il banco (`engine-sync/src/test`): dispositivi finti (due, tre, uno fermo per quattro mesi), orologi sfasati di ore, la
rete che cade a meta' dell'invio, il doppio invio, la chiave d'idempotenza scaduta, le cancellazioni incrociate, la
compattazione, i conflitti sullo stesso campo e sui testi lunghi, «tieni tutte e due», il sigillo (nessun testo in chiaro
verso il relay, un contenuto spostato non si apre), il processo che muore con un invio in volo, una transazione interrotta.
La prova generativa (`SyncPropertyTest`, 160 corse) controlla che **tutti convergano, nessuna modifica si perda e
nessuna si applichi due volte**. In Robolectric: il registro su SQLite e il lavoro di WorkManager.
- `BlobSyncStoreTest` (F10.8): il blob che torna uguale a un avvio dopo, la transazione annullata se il salvataggio cade.
- `SyncUnreadableR2Test` (R2): la riga che non si apre ferma lo spazio per tre giri, poi resta da parte e le altre passano;
  si apre quando arriva la chiave, resta da parte dopo un riavvio, e una versione nuova la supera.
- `SyncR4Test` (R4): tentativi automatici, cursore condiviso, modifica locale di una riga messa da parte,
  fine della coda, annullamento durante una scrittura e ripresa di un invio dopo riavvio e rotazione del sigillo.
  R4 C-1: una pagina che promette altre righe senza far avanzare il cursore ferma il giro.
- `SyncAccountF109Test` (F10.9, E-147, Q-37): svuotare uno spazio (coda, cursore, ripetibile, spazio aperto); staccare
  lasciando i dati, senza rete dopo, annullando l'invio in attesa, e il legame dopo un riavvio; l'uscita di Q-38 (server
  svuotati, preferiti tenuti) in una chiamata; ricollegare lo stesso account senza doppioni; un altro account senza
  unione (in memoria e su SQLite, col cursore del primo account ben avanti) e con l'unione; il primo collegamento di un
  registro gia' in uso; le rinascite che arrivano all'altro dispositivo, la scrittura sul posto di un elemento vivo, un
  identificativo sconosciuto; la quota piena che non e' «offline».
- `SyncAccountRevisioneF109Test` (dopo la revisione): la cancellazione fatta da staccato e quella in coda al `detach` che
  partono al rientro (R-03, R-04); il ripristino prima della prima lettura senza doppioni (R-05); il conto dei dati solo
  locali e «Non unire» che li toglie, «Unisci» che li tiene (R-02); `detach` che non aspetta una sincronizzazione ferma
  nel relay (R-01).

## File

- `engine-sync/src/main/kotlin/dev/antigravity/fluidengine/sync/` — `FluidSync.kt` (motore, stato, configurazione),
  `SyncSpace.kt` (lo spazio: scrivere, sincronizzare, scegliere), `SyncDocument.kt`, `SyncClock.kt`, `SyncMerge.kt`,
  `SyncCodec.kt`, `SyncRelay.kt` (l'adattatore e il sigillo), `SyncStore.kt`, `SqliteSyncStore.kt` e `BlobSyncStore.kt` (il registro),
  `MemorySyncRelay.kt`, `FluidSyncWork.kt` (WorkManager), `testing/FakeSyncRelay.kt`.
- Le scene: `sample/.../novita/F8p21Scenes.kt` (`sync-due-dispositivi`, `sync-conflitto`, `sync-fermo`).

**Dipendenze del modulo.** `api` su `engine-storage` (e quindi `engine-foundation`) e su coroutines-android;
`implementation` WorkManager 2.11 (Apache-2.0), che chiede all'app `compileSdk` 35 o piu'. Nessuna dipendenza da Compose.
