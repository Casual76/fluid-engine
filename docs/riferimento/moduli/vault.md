<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/vault.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-vault

**La cassaforte** dell'engine (4.0, F8.23, idea `cassaforte-cifrata`): valori, file e DataStore cifrati con chiavi del
Keystore di Android (nel chip separato, StrongBox, quando il telefono lo ha), divisi in **sezioni** che si aprono col
solo telefono o con l'impronta e si richiudono da sole. Pacchetto `dev.antigravity.fluidengine.vault`. **Opt-in**, senza
interfaccia e senza librerie nuove: il Keystore e `javax.crypto` del telefono, e DataStore che l'engine ha già.

È il mattone della custodia delle chiavi dell'Account Pampa (F10.4): lo Store vi chiude la chiave dei dati, le app le
loro `K_app` e `K_bak` (`artifacts/ecosistema/account/b/chiavi.md` § 3.3).

Catalogo completo delle firme: [`../api/vault.md`](../api/vault.md). L'interfaccia del blocco con l'impronta è in
[`security.md`](security.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| una password, un token, poche chiavi di un'app | `FluidVault.get(context).section().values.putString(…)` |
| un documento, una foto, un referto cifrato | `section.file("referto.pdf").write { out -> … }` / `read { input -> … }` |
| leggere un pezzo qualunque di un file grande, senza decifrare quello prima (F8.32) | `file.openChannel()` (`VaultFileChannel`, un `SeekableByteChannel`: `position`, `read`, `readAt`) |
| un flusso che vive oltre un blocco, che salta senza decifrare (`FluidViewerSource.open()`) | `file.openInputStream()` |
| un descrittore per `PdfRenderer`, `MediaPlayer`, `MediaExtractor`, senza copie in chiaro | `file.openFileDescriptor(context)` (`StorageManager.openProxyFileDescriptor`) |
| aprire la cartella sicura nei visori dell'engine (foto, video, PDF) senza copie in chiaro | un fornitore non esportato dell'app: [«La cartella sicura nei visori»](#la-cartella-sicura-nei-visori) |
| che le letture aperte si fermino quando la sezione si chiude | succede da sé (F8.32): `VaultLockedStreamException`, il descrittore `EACCES` |
| un DataStore intero cifrato (Preferences o tipizzato) | `section.preferencesDataStore("conti")`, `section.dataStore("nome", serializer)` |
| sigillare byte miei (una chiave derivata, una radice privata) legandoli al telefono | `section.seal(bytes, associated)` / `open(box, associated)` |
| …e anche all'impronta | la stessa cosa in una sezione `VaultAccess.Biometric()`, aperta con `unlock(authenticator)` |
| una cartella che si apre con l'impronta e si richiude da sola | `vault.section("note", VaultAccess.Biometric(relockAfter = 5.minutes))` |
| la chiave diretta del Keystore (pochi byte, il formato di `engine-ai`) | `FluidKeystoreKey.android(alias)` |
| la frase per «chiave non più valida» e per gli altri casi | `vault.labels.message(unlock, reserve)` (`VaultLabels`, anche `VaultLabels.English`) |
| provare il mio codice sul computer | `FluidVault.create(dir, MemoryVaultKeystore(), …)` |
| sapere che cosa succede prima del primo sblocco (Direct Boot, una tastiera) | `VaultException.UserLocked`, niente perso: [«Direct Boot: cosa sì e cosa no»](#direct-boot-cosa-sì-e-cosa-no) |
| il dialogo dell'impronta | non qui: `FluidSystemAuthenticator` in `engine-security`, o un `VaultAuthenticator` mio |
| `androidx.security-crypto` (`EncryptedSharedPreferences`) | **no**: deprecata da Google nel 2025; questa ne è il posto |

## Le sezioni

Ogni sezione ha **la sua chiave dei dati** (256 bit casuali), chiusa da una chiave del Keystore: è la «busta» del
portachiavi di Tink e delle chiavi di Signal. Aperta, la chiave dei dati sta in memoria; ogni dato ha una chiave derivata
sua (HKDF-SHA256) e porta i suoi dati associati, così una scatola non si apre in un'altra sezione, un file non si apre
con un altro nome e un DataStore non si scambia con un altro.

| accesso | come si apre | quando si chiude | Apple |
|---|---|---|---|
| `VaultAccess.Device()` | da sola, al primo uso | mai (finché l'app vive) | Data Protection «fino al primo sblocco», la classe di serie |
| `VaultAccess.Device(whileUnlocked = true)` | da sola, solo a telefono sbloccato (`setUnlockedDeviceRequired`) | allo schermo spento | `NSFileProtectionComplete` |
| `VaultAccess.Biometric()` | `unlock(authenticator)`: l'impronta o il volto forte, poi la riserva | dopo `relockAfter` senza usarla (5 minuti di serie), allo schermo spento, con `lock()`, al blocco dell'app | Portachiavi con `kSecAccessControlBiometryCurrentSet` |

Una sezione all'impronta è chiusa da una **coppia RSA-2048** del Keystore: la privata chiede l'impronta forte a ogni uso
(`setUserAuthenticationParameters(0, BIOMETRIC_STRONG)`, invalidata da un'impronta nuova), la pubblica chiude senza
chiedere niente. Così la sezione **nasce senza dialogo** (la prima `unlock` la crea vuota e aperta) e dopo un'impronta
aggiunta **la chiave si rifà con un solo dialogo**, quello della riserva.

### Quando una sezione nasce (R39.5, E-318)

- **Una lettura non crea niente.** Di una sezione mai nata `values` rende vuoto, `file(…).read()` e `openChannel()` danno
  `FileNotFoundException`, un DataStore il suo valore di serie, `open` è `VaultException.Corrupt`. Nel Keystore e sul disco
  non compare niente.
- **Nasce alla prima scrittura** (`values.put…`, `file(…).write`, `seal`, un `edit` del DataStore) o con `unlock`, e solo se
  la sua scheda (`<sezione>.key`) manca **di sicuro** e nella sua cartella non c'è nessun dato.
- **Nel dubbio, `VaultException.Unavailable(KeystoreError)`** e niente è cambiato. Due casi: il disco non sa dire se la
  scheda c'è (un errore di un istante, che `File.exists()` racconta come «no»), oppure ci sono dei dati senza scheda. Si
  riprova più tardi. Se la scheda è persa davvero quei dati non li apre più nessuno: l'app lo dice e propone `reset()`,
  **mai da sola**.
- **Una chiave trovata nel Keystore non si toglie mai**, neanche se è di nessuno: la sezione nasce con la prima generazione
  libera (`…k2`, `…b2`) e la scheda se la ricorda.
- **Una scrittura di `values` che non riesce non cambia niente** (E-312): lancia, e i valori di prima si leggono ancora. Prima
  la modifica restava in memoria, e la scrittura dopo poteva salvare un file senza le altre voci.
- `VaultFile.exists` è falso solo se il file di sicuro non c'è. Se non si apre per un errore che passa, `read` dà una
  `IOException` che non è `FileNotFoundException`: «non c'è» e «adesso non si legge» restano due cose diverse.
- Una sezione nata prima della R39.5 si apre identica: la scheda non si riscrive.

### La riserva e la chiave che non vale più

La riserva (`VaultReserve`) è la seconda porta, quella che resta quando l'impronta non va:

| riserva | cosa la apre | resta se si aggiunge un'impronta | resta se si toglie il blocco schermo |
|---|---|---|---|
| `DeviceCredential` (di serie) | il codice del telefono: una coppia RSA che lavora 30 s dopo un'autenticazione | sì | **no** |
| `AppSecret` | il PIN dell'app (o una frase), dato con `setReserveSecret` a sezione aperta: PBKDF2, poi chiuso anche da una chiave del Keystore | sì | sì |
| `None` | niente: i dati si rifanno (una password da reinserire) | **no** | no |

Cosa succede, e cosa vede la persona:

- **Un'impronta aggiunta.** `unlock` non mostra il dialogo dell'impronta (la chiave non vale più) e passa subito alla
  riserva, con la frase pronta (`VaultLabels.biometricsChanged`: «Hai cambiato le impronte o il volto del telefono: per
  sicurezza questa sezione si è chiusa. Aprila con il codice del telefono…») nel sottotitolo del dialogo. Aperta, la
  chiave dell'impronta si rifà da sola: `VaultUnlock.Opened(recovered = BiometricsChanged)`, e la volta dopo basta
  l'impronta.
- **Il blocco schermo tolto.** Android butta tutte le chiavi con autenticazione: con `DeviceCredential` la sezione è
  persa (`VaultUnlock.Lost(ScreenLockRemoved)`, `VaultLabels.screenLockRemoved`), con `AppSecret` si apre col PIN.
- **Il Keystore azzerato, o i file di un altro telefono.** `VaultException.Invalidated(KeyLost)`.
- **Il Keystore che inciampa** (R39.5, E-315). `VaultException.Unavailable(KeystoreError)`: la chiave e i dati possono essere
  buoni. Si riprova, e non si butta e non si rifà niente (vedi [Persa o solo occupata](#persa-o-solo-occupata-r395-e-315)).
- **Persa.** L'app mostra la frase e chiama `reset()`: si riparte da una sezione vuota. Dal giro R4 il ripristino chiude
  i DataStore della sezione e aspetta la fine delle loro operazioni prima di cancellare chiavi e file. I riferimenti
  precedenti smettono di leggere e scrivere. Attendere la fine di `reset()`, poi chiedere di nuovo lo store con
  lo stesso nome. Dalla R39.5 se ne vanno prima i dati, poi la scheda, poi le chiavi: interrotto a metà lascia una sezione
  che si apre ancora. Se il disco non toglie qualcosa lancia `VaultException.Unavailable`, e le chiavi restano.
  Se l'ultima volta la sezione non si apriva, `reset()` prima riprova la chiave: se risponde non toglie niente e lancia
  `VaultException.Unavailable`. I dati sono buoni: l'app li rilegge. Un altro `reset()` da lì li butta come sempre.

Il motivo si legge dal blocco schermo (`KeyguardManager.isDeviceSecure`): Android non dice perché una chiave è stata
invalidata.

## I byte di F10.4: `seal` e `open`

```kotlin
val custody = FluidVault.get(context).section("custodia", VaultAccess.Device(whileUnlocked = true))
val box = custody.seal(dataKey, associated = "pampa/v1/$accountId/cd/e=$epoch".toByteArray())
// …
val dataKey = custody.open(box, associated = "pampa/v1/$accountId/cd/e=$epoch".toByteArray())
try { … } finally { dataKey.fill(0) }
```

- La scatola è `"FV" 1 1 ‖ nonce(12) ‖ testo cifrato ‖ tag(16)`, AES-256-GCM: si apre **solo su questo telefono**, con la
  sezione aperta, e solo con gli stessi dati associati (regola K4 dell'account: di chi è e dove sta).
- Una sezione `Biometric` lega i byte anche all'impronta.
- La copia di recupero separata (la passkey col PRF, il codice di recupero) **resta all'account**: la cassaforte non
  esce dal telefono.

## La chiave diretta: `FluidKeystoreKey`

Una chiave AES-256-GCM del Keystore usata a ogni operazione, senza busta: la chiave non è mai nella memoria dell'app, ma
ogni cifratura costa un viaggio al Keystore (millisecondi nel TEE, decine con StrongBox). Il formato è quello di
`KeystoreCipher` di `engine-ai`: **nonce(12) ‖ testo cifrato ‖ tag(16)**.

**`engine-ai` passa da qui dalla 4.0, con lo stesso alias** (`fluidengine.ai`, o quello dell'app come `fluidweather.ai`):
le chiavi dei provider già salvate si riaprono, e una versione di prima rilegge quelle nuove (provato con il
`KeystoreCipher` della 3.x copiato nei test). Una chiave che manca nasce ora in StrongBox quando c'è.

## Le regole che non si vedono

- **I nomi.** Cassaforti e sezioni: lettere minuscole, cifre, `.`, `-` e `_`, fino a 64 caratteri, mai di soli punti
  (R2): `..` sarebbe la cartella di sopra, e `reset()` la cancellerebbe.
- **Niente va in backup.** Tutto sta in `noBackupFilesDir/fluid-vault/<nome>`, che Android non copia né nel cloud né nel
  passaggio fra telefoni. Le chiavi del Keystore non si copiano comunque: un backup che porta via dei dati li decifra e
  li ricifra con la sua chiave (quella dell'account, `K_bak`).
- **Fuori dal thread principale.** Ogni lettura e scrittura è `suspend` e lavora su `Dispatchers.IO` (`FluidVault.create`
  ne accetta un altro); `FluidKeystoreKey` è bloccante e va chiamata fuori dal thread principale.
- **Tutto o niente.** La scheda della sezione, i valori, i file si scrivono accanto, si mettono sul disco (`sync`) e poi
  si scambiano (`ATOMIC_MOVE`, col ripiego dove non c'è): anche dopo uno spegnimento brusco resta il file di prima o quello
  nuovo intero (R2: i file non avevano il `sync`). Due scritture dello stesso file vanno in fila, una dopo l'altra.
- **I file a pezzi.** `VaultFile` cifra a pezzi da 64 KiB (lo «streaming AEAD» di Tink, schema STREAM): un pezzo
  toccato, tolto, spostato o un file rinominato a mano danno `VaultCorruptStreamException` alla lettura. Dalla F8.32 si
  leggono anche a intervalli (sotto, «Leggere a pezzi»), sullo stesso formato.
- **Un DataStore solo nelle sezioni «solo telefono» (`VaultAccess.Device()`, senza `whileUnlocked`).** Un DataStore
  tiene i dati letti in chiaro in memoria finché vive: in una sezione all'impronta, o «solo a telefono sbloccato» (dove
  allo schermo spento esce la chiave ma la sua copia resterebbe), usa `values` o i file, che dimenticano tutto quando la
  sezione si richiude. Chiederlo lì è un `IllegalArgumentException` (R2: prima `whileUnlocked = true` passava).
- **StrongBox quando c'è.** Si chiede sempre (`VaultKeySpec.strongBox`); senza chip la chiave nasce nel TEE.

Con R4, un errore generico di inizializzazione del cifrario restituisce `VaultException.Unavailable`.
L'invalidazione richiede un errore esplicito di chiave persa o invalidata. La chiave resta disponibile per
il prossimo tentativo quando il Keystore torna a rispondere.

## Persa o solo occupata (R39.5, E-315)

Il servizio delle chiavi di Android a volte non risponde per un istante. Le sue risposte in quel momento somigliano a una
chiave che non c'è più, e chi ci crede butta dati buoni. Le regole, lette nei sorgenti di Android 8–16 il 25/12/2026:

| che cosa succede | che cosa dice la cassaforte | che cosa fa l'app |
| --- | --- | --- |
| la chiave manca, è rovinata o invalidata per sempre | `Invalidated` | la frase, poi `reset()` se la persona lo chiede |
| la firma del dato non torna, o ne manca un pezzo | `Corrupt` | come sopra |
| ogni altro errore, anche a metà di una decifratura | `Unavailable(KeystoreError)` | riprova; tiene tutto |

- **«Non c'è» si chiede due volte.** `KeyStore.containsAlias` risponde «no» per qualunque errore, quindi un «no» si controlla
  con `getKey`. Fino ad Android 11 anche `getKey` può sbagliare: si richiede dopo 50 ms con un Keystore appena aperto.
- **Nessuna chiave nuova nel dubbio**: `seal` dà `Unavailable` invece di farne una sopra quella buona, anche se la chiave un attimo
  prima c'era e adesso sembra mancare. Se invece è lì e persa di sicuro, `seal` la toglie e ne fa una nuova, così un segreto si può
  reinserire. Non lo fa con una chiave che chiede l'impronta o il codice: esce `Invalidated`, e decide l'app con `delete()`.
- **«Persa» si chiede due volte**, la seconda con un Keystore appena aperto: chi riceve quella parola butta. Se la chiave sembra
  **rovinata**, fra le due passa **un secondo**, perché un disco o un chip che per un attimo non risponde dice le stesse parole.
  Chi legge aspetta una volta per chiave e per avvio dell'app; con una chiave buona mai. `seal` e `reset()` richiedono sempre,
  perché lì «persa» fa buttare la chiave o i dati. Sul filo principale non si aspetta: la prima volta esce `Unavailable`, e
  «persa» lo dice una domanda fatta almeno un secondo dopo. Comprende
  «Invalid key blob», la chiave che il chip non riconosce più dopo un aggiornamento del sistema: il codice pubblico di Android 13
  non la distingue da un errore qualunque, quindi si guarda il testo di `android.security.KeyStoreException`.
- **`FluidKeystoreKey.delete` controlla dopo**, con la stessa domanda. Se la chiave è ancora lì lancia `Unavailable`.
- **`Corrupt` di un dato o di tutta la sezione** (Irr19). `VaultException.CorruptSection(section)`, che è un `Corrupt`, dice che
  è rovinata la scheda: lì non si apre più niente, e si propone `reset()`. Un `Corrupt` semplice riguarda un valore, un file, o
  una scheda scritta da una versione più nuova dell'app: non si butta la sezione.
- **Un DataStore della cassaforte** dà una `IOException` con `Unavailable` come causa: il `corruptionHandler` non scatta.
- **Una chiave tua nel Keystore**, fuori dalla cassaforte: prima di rifarla chiedi `AndroidVaultKeystore.isKeyLost(errore)`, due
  volte a un secondo di distanza e fuori dal filo principale, e
  `AndroidVaultKeystore().contains(alias)` se sembra mancare.
- Un errore che dura (raro, un telefono guasto) resta `Unavailable`: la via d'uscita è `reset()`, che è una scelta della persona.

## Leggere a pezzi: canale, flusso, descrittore (F8.32)

Chiesto da Pampa Archive (E-10) per aprire i file della cartella sicura nei visori **senza copie in chiaro**. Prima
`VaultFile.read { }` leggeva solo dall'inizio alla fine; ora ci sono tre letture **aperte**, che durano finché chi le
apre le chiude:

```kotlin
val file = section.file("referto.pdf")
file.openChannel().use { channel ->                       // VaultFileChannel: un SeekableByteChannel di sola lettura
  val tail = ByteArray(1024)
  channel.readAt(channel.size() - tail.size, tail)       // senza decifrare i pezzi prima
}
val stream = file.openInputStream()                      // skip senza decifrare, mark e reset; chi lo apre lo chiude
val descriptor = file.openFileDescriptor(context)        // per PdfRenderer, MediaPlayer, MediaExtractor
PdfRenderer(descriptor).use { … }
```

- **Il formato è quello di sempre.** Ogni pezzo da 64 KiB è AES-256-GCM col suo numero e il segno «ultimo» nel nonce, e
  dalla lunghezza del file si sa dove sta: si decifra solo il pezzo che serve. Nessuna versione nuova del formato, i file
  già scritti si leggono così (provato anche con un file fatto a mano da un programma a parte, dallo schema del KDoc).
- **All'apertura si decifra l'ultimo pezzo**: la grandezza è autenticata prima di dare un byte (un file accorciato, con un
  pezzo in più o col pezzo finale tolto non si apre), e la coda resta pronta (il `PdfRenderer` comincia da lì). Un pezzo
  toccato in mezzo si scopre quando lo si legge: quell'intervallo dà `VaultCorruptStreamException`, gli altri si leggono.
- **In memoria c'è un pezzo solo in chiaro** (64 KiB per lettura aperta), quello letto per ultimo. Sul disco niente.
- **Leggere conta come usare la sezione**: in una sezione all'impronta sposta in avanti la richiusura, al più una volta al
  secondo. Un video che scorre tiene aperta la sezione; un visore fermo per più di `relockAfter` no.
- **Il file letto è quello dell'apertura**: una `write` intanto mette il nuovo al suo posto e la lettura aperta continua a
  vedere il vecchio finché non si chiude. `delete` lo stesso.
- **Un'apertura annullata non lascia niente aperto** (R6-C1): se chi chiede `openChannel()`, `openInputStream()` o
  `openFileDescriptor()` viene annullato mentre il canale (o il descrittore) torna dal filo della cassaforte (si esce dal
  visore, si cambia file), il canale si chiude ed esce dal registro della sezione, con la chiave del file e il pezzo in
  chiaro. Prima restava aperto fino alla chiusura della sezione.
- **Il descrittore** è `StorageManager.openProxyFileDescriptor` (Android 8, AppFuse): chi lo riceve vede un file normale,
  ricercabile e di sola lettura, e i byte si decifrano quando li chiede. Le letture arrivano su un filo della cassaforte,
  **uno per descrittore**: chi legge può stare anche sul thread principale. Riaprirlo per percorso (`/proc/self/fd/N`)
  non va (`EACCES` sugli emulatori Android 11 e 15, 30/11): si passa quello, o un suo `dup`; i visori dell'engine non lo riaprono più
  (F8.38). Ogni lettura passa dal kernel, quindi per chi
  sa leggere un `SeekableByteChannel` o un `InputStream` il canale costa meno. Se il telefono non lo dà (`IOException`),
  si ripiega sul canale, **mai** su una copia in chiaro.

### La chiusura della sezione ferma le letture aperte

Quando la sezione si chiude — `lock()`, `FluidVault.lockAll()` (anche dal blocco dell'app di `engine-security`), la
richiusura a tempo, lo schermo spento (per le sezioni all'impronta e «solo a telefono sbloccato»), `reset()` — **tutte**
le letture aperte si fermano:

- la chiave del file e il pezzo in chiaro che tenevano **si azzerano**, il file sul disco si chiude;
- da quando `lock()` torna, ogni lettura dà `VaultLockedStreamException` (un `IOException`, con causa
  `VaultException.Locked`: la frase è `VaultLabels.locked`); il descrittore risponde `EACCES` (un `FileInputStream` dà un
  `IOException`, il `PdfRenderer` una pagina che non si apre, `MediaPlayer` un errore);
- una lettura a metà finisce al più il pezzo che stava decifrando, poi si ferma;
- anche un punto già letto prima non torna. AppFuse passa dalla cache delle pagine del kernel, che ridarebbe da sé le
  pagine già lette (sull'emulatore, senza rimedio, 7 letture iniziate dopo la chiusura riuscivano): alla revoca il
  descrittore dichiara una grandezza diversa e fa una `fstat`, e per FUSE un file che cambia grandezza ha la cache da
  buttare. Serve che il descrittore dato dalla cassaforte sia ancora aperto in questo processo: chi lo stacca
  (`detachFd`) o ne chiude l'originale tenendo un duplicato si porta dietro le pagine già lette finché non lo chiude;
- se il tempo è scaduto e il timer non è ancora passato, la prima lettura chiude la sezione da sé.

Cosa resta all'app: **chiudere il visore** quando la sezione si chiude (osservare `section.state`). Quello che il visore
ha già decodificato in memoria (una pagina disegnata, i fotogrammi nel suo buffer, le miniature in memoria) è suo finché
non lo chiude. Riaperta la sezione, si apre una lettura nuova: quella fermata non riparte.

**`read { }` resta com'era**: tiene la sua chiave fino alla fine del blocco anche se la sezione si chiude a metà. È per
leggere tutto subito; non è cambiata perché chi la usa oggi (`FluidVaultHealthStore` di `engine-health`) tratta un
`IOException` come una copia rovinata da rifare.

«In sottofondo» valgono le regole di prima: la richiusura a tempo, lo schermo spento, il blocco dell'app al rientro.
Un'app che vuole chiudere la cartella appena la persona esce chiama `section.lock()` in `onStop`.

## La cartella sicura nei visori

**La strada consigliata: un fornitore dell'app, non esportato**, che dà i file di una sezione come `content://` col
descrittore della cassaforte. I visori lo aprono come un `Uri` qualunque (`rememberFluidViewerFiles`, `FluidViewerFile`,
`FluidViewerSource.of(context, uri)`): il descrittore è ricercabile, quindi il PDF non si copia, e le foto si decodificano
con `ImageDecoder.createSource(resolver, uri)` senza la copia in cache che il visore fa per una sorgente scritta a mano.

```kotlin
// AndroidManifest dell'app: exported="false", e niente grantUriPermissions (nessun'altra app ci arriva).
class SecureFolderProvider : ContentProvider() {
  private fun file(uri: Uri) = FluidVault.get(context!!).section("sicura", VaultAccess.Biometric()).file(uri.lastPathSegment!!)
  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    if (mode != "r") throw SecurityException("solo lettura")
    return try {
      runBlocking { file(uri).openFileDescriptor(context!!) }
    } catch (e: VaultException) {
      throw FileNotFoundException(e.message)             // sezione chiusa: il visore mostra il suo errore
    }
  }
  // query (OpenableColumns: nome e grandezza), getType; insert/update/delete vuoti
}
```

Nell'`Uri` va un identificativo opaco (`content://<app>.cassaforte/f/3f9a…`), **non il nome del file**: l'elenco dei
recenti di `engine-files` e la ripresa del visore (`rememberFluidViewerResume`) salvano l'`Uri` in chiaro in
`noBackupFilesDir`. Nella cartella sicura: `FluidFileBrowser(recents = null)` e niente ripresa, o una chiave opaca.
La ricetta è provata sull'emulatore (`VaultTestProvider`): foto con `ImageDecoder` e a riquadri con
`BitmapRegionDecoder`, video con `MediaPlayer.setDataSource(context, uri)`.

Una sorgente scritta a mano (`FluidViewerSource` con `open()` = `openInputStream()` e `seekable()` =
`openFileDescriptor(context)`) va bene per tutto **tranne le foto**: il visore copia le immagini di una sorgente così in
`cacheDir/fluid-viewer` per decodificarle (la cancella subito dopo, ma il chiaro tocca il disco).

Famiglia per famiglia, con il fornitore (letto dal codice del 29/11/2026; «copia» vuol dire chiaro sul disco; *provato* è
provato sull'emulatore, il resto viene dal codice):

| famiglia, formato | dalla cassaforte | perché |
|---|---|---|
| PDF (`engine-viewer`) | **nessuna copia** (*provato*) | `PdfRenderer` sul descrittore ricercabile |
| PDF con `engine-viewer-pdf` (PDFium isolato) | **nessuna copia** (*provato* sull'emulatore, F8.31c; sul telefono da provare) | il processo isolato legge un duplicato del proxy a pezzi; se un telefono non glielo lasciasse leggere, con `sourceMaxCopyBytes = 0` la frase «Su questo telefono il PDF si apre solo da una copia…», mai una copia |
| foto JPEG, PNG, GIF, WebP, riquadri delle foto grandi | **nessuna copia** col fornitore (*provato*, JPEG); **copia temporanea** con una sorgente scritta a mano | `ImageDecoder` dall'`Uri`; la sorgente a mano passa da `FluidSeekableCopy` |
| HEIF, AVIF, DNG con `engine-viewer-graphics` | **nessuna copia** (*provato* sull'emulatore coi proxy, F8.38) | `ImageDecoder` dall'`Uri` (o dal descrittore della sorgente), mai da `/proc/self/fd/N`: anche il DNG a piena risoluzione |
| l'icona di un APK | con `sourceMaxCopyBytes = 0` **niente icona** | `PackageManager` vuole un percorso: senza copia non c'è (F8.38) |
| testo e codice, miniature di serie (anche video e PDF) | **nessuna copia** | flusso o descrittore; le miniature restano in memoria |
| video e audio | **nessuna copia** (*provato* con `MediaPlayer`, `MediaExtractor`, `MediaMetadataRetriever`) | il `Player` è dell'app: Media3 legge il `content://` con `ContentDataSource`, o un `DataSource` dell'app sopra `openChannel()`; niente `SimpleCache` |
| dati: Markdown, HTML, JSON, XML, ICS, VCF, CSV in UTF-8, EPUB | **nessuna copia** | in memoria, o sul descrittore |
| dati: CSV in UTF-16/32; allegati di una mail (EML) | **copia temporanea** (cancellata alla chiusura); «Apri con…» di un allegato ne lascia una | ricodifica in un file; l'allegato si apre da un file |
| archivi: l'elenco, 7z cifrati | **nessuna copia** | libarchive sul descrittore |
| archivi: aprire una voce, le anteprime delle righe | **copia temporanea** | la voce si estrae in un file; «Apri originale» copia l'archivio intero |
| grafica: TIFF, PSD, raw, SVG | **nessuna copia** | in memoria |
| grafica: font (TTF, OTF, WOFF) | **copia temporanea** (cancellata alla chiusura) | `Typeface.Builder` vuole un file |
| 3D, AR, «Leggi testo» (OCR) | **nessuna copia** | in memoria; l'OCR tiene i risultati in memoria |
| **Office** (DOCX, XLSX, PPTX, ODF, RTF) | **copia temporanea sempre** | `ZipFile` vuole un file: nella cartella sicura **spenti**, come ha deciso l'archivio |

`FluidViewerOptions(sourceMaxCopyBytes = 0)` fa fallire con «troppo grande» le copie del visore (foto da sorgente a mano,
CSV UTF-16, Office) invece di farle, ma non copre le voci degli archivi, gli allegati e i font: nella cartella sicura
quelle famiglie si tengono spente, o si accetta la copia temporanea. `engine-playback` salva la coda (titolo, `Uri`) in
chiaro: per i video della cartella sicura un `Player` dell'app senza servizio.

## Il dialogo: `VaultAuthenticator`

La cassaforte non mostra niente: chiede a un `VaultAuthenticator` con un `VaultAuthRequest` (l'impronta col `Cipher` da
dare a `BiometricPrompt.CryptoObject`, o il codice del telefono) e riceve un `VaultAuthResult`. `engine-security` ne ha uno
pronto, `FluidSystemAuthenticator`, col `BiometricPrompt` di sistema. Un'app può scriverne uno suo.

Il dialogo si chiede **sempre sul thread principale**, anche quando `unlock` arriva da un lavoro in sottofondo (R2: prima
girava sul filo di chi chiamava). Una scheda della sezione che non si legge (un errore del disco) dà
`VaultUnlock.Unavailable(KeystoreError)`, «Riprova fra poco», invece di un'eccezione che faceva cadere `FluidVaultContent`.

## Direct Boot: cosa sì e cosa no

Un componente che parte **prima del primo sblocco dopo l'accensione** (una tastiera marcata `directBootAware`, R38 ·
K-08, la domanda di Fluid Keyboard) vede solo la **memoria protetta dal dispositivo** (DE,
`createDeviceProtectedStorageContext()`). La memoria normale dell'app (CE: `filesDir`, `noBackupFilesDir`, `cacheDir`,
le `SharedPreferences`, i DataStore e i database di un `Context` normale) non c'è ancora: `getSharedPreferences` lancia
`IllegalStateException`, un file che c'è sembra mancare (`exists()` falso), le scritture falliscono. Lo si sa con
`UserManager.isUserUnlocked()`.

**Una trappola per tutti:** quasi ogni API dell'engine prende un `Context` e usa il suo `applicationContext`, che è
l'`Application`, cioè la memoria normale anche se si è passato un contesto DE. Passare un contesto DE non sposta niente:
servono le API che lo dicono (`FluidLab.create(…, deviceProtected = true)`, `FluidVault.create(…, context = …)`).

Per la tastiera **minima** (lettere e numeri, senza apprendimento, senza Aria, senza appunti):

**La cassaforte prima del primo sblocco (R38 · K-08 E1).** Prima della R38 una sola lettura da bloccato poteva perdere
una sezione: la scheda sembrava mancare, la sezione «nasceva» di nuovo e **toglieva e rifaceva la chiave del Keystore**,
e dopo lo sblocco la scheda vera non si apriva più. Ora, prima di guardare la scheda:

- ogni lettura, scrittura, `seal`/`open`, file, `VaultFile.delete`, `reset` e `FluidKeystoreKey.delete` lancia `VaultException.UserLocked`; `unlock`
  risponde `VaultUnlock.Failed` con `VaultLabels.userLocked` («Sblocca il telefono per aprire questi dati…», anche in
  inglese). Nessuna scheda letta, nessuna chiave creata o tolta, nessun file scritto: dopo lo sblocco la stessa
  `FluidVault` legge tutto;
- un DataStore della cassaforte alla prima lettura dà lo stesso errore invece del valore di serie (che la prima
  scrittura dopo lo sblocco avrebbe messo al posto dei dati veri), e dopo lo sblocco legge;
- `VaultFile.exists` da bloccato è falso, come ogni file della memoria normale: non deciderci niente;
- `UserLocked` è un `VaultException.Unavailable` con `KeystoreError`: un `when` completo scritto prima compila, e un
  `catch` che risponde «riprova fra poco» non butta niente (`AiKeyStore`). **Chi conta i `KeystoreError` con un tetto**
  («dopo N tentativi rinuncio o riparto da vuoto») deve escludere `UserLocked` e trattarlo come «aspetta lo sblocco»: il
  telefono acceso e non sbloccato può durare ore. Il blocco dell'app di `engine-security` lo fa: resta coperto e non
  ripiega mai su «spento» ([security.md](security.md)). Chi vuole la frase giusta controlla `UserLocked` prima di
  `Unavailable`;
- lo sa `FluidVault.get(context)`; `FluidVault.create(dir, keystore, …)` con `context` (da passare quando la cartella
  sta nella memoria normale), e senza lo chiede al `keystore` se è un `AndroidVaultKeystore(context)`;
  `FluidKeystoreKey` solo con un `Context` (`FluidKeystoreKey.android(alias, context)`). Senza nessun `Context`
  (`FluidKeystoreKey(alias, keystore)`, `KeystoreCipher` di `engine-ai`, una cassaforte con `MemoryVaultKeystore`)
  nessun controllo dello sblocco;
- resta comunque una difesa che non chiede niente a `UserManager`: una sezione nasce, e una chiave si crea o si toglie,
  solo se la cartella della scheda c'è o si può creare, e un DataStore si legge solo se la sua cartella c'è o si può
  creare. Prima del primo sblocco la memoria normale non si crea mai: la scheda che non si vede non fa rinascere la
  sezione, e il DataStore non dà il valore di serie (un `IOException` invece di `UserLocked`);
- `FluidVault.get` e `vault.section()` non toccano il disco: la cartella si chiede al primo uso, dopo il controllo.

Una cassaforte **in** memoria protetta (`FluidVault.create` con una cartella DE e senza `context`) si può fare, ma non
la consigliamo: quella memoria è meno protetta, e il Keystore prima del primo sblocco non è verificato su ogni telefono.

| modulo / API | verdetto | perché, in una riga |
|---|---|---|
| **`engine-foundation`** | | |
| `EngineSettings`, `ThemeMode`, `AccentMode`, `EngineHapticsStrength` | **sicuro** | classi pure, niente memoria |
| `FluidLanguage.of(context)`, `FluidFormat`, `FluidDates`, `FluidUnits` | **sicuro** | risorse e ICU di sistema |
| `FluidFirstUseMemory.inMemory()` | **sicuro** | in memoria |
| `FluidLab.create(context, esperimenti, deviceProtected = true)` (R38) | **sicuro** | le scelte nelle preferenze della memoria protetta dell'app |
| `FluidLab.create(context, esperimenti)` (di serie) | **non sicuro** | `getSharedPreferences` della memoria normale: `IllegalStateException` |
| **`engine-ui`** | | |
| `FluidTheme` (con `EngineSettings` passate dall'app) | **sicuro con accorgimenti** | non legge niente; le impostazioni le legge l'app dalla memoria protetta (non `EngineSettingsStore`, che sta nella memoria normale) |
| `FluidGlassResources`, `GlassStartup`, `ObserveGlassWindow` | **sicuro** (R38) | il segno dell'OOM sta nella memoria protetta: né la prima lettura né la scrittura toccano la memoria normale |
| `InitializationProvider` (App Startup) | **sicuro con accorgimenti** | non marcarlo `directBootAware`: `FluidGlassResources` nasce al primo uso; gli altri inizializzatori AndroidX vanno visti nel manifest unito dell'app |
| vibrazioni (`fluidHapticsFor`), `FluidArrivingText`, `FluidTextMotion`, font Inter, shader del vetro | **sicuro** | servizi di sistema, Compose, costanti, risorse dell'APK, stringhe AGSL |
| `FluidShareFileProvider`, `FluidShareFiles`, `FluidPdf`, stampa | **non sicuro** | la cache della memoria normale |
| `FluidShareTargets` (foglio di condivisione), `FluidFirstFrameHints` | **non sicuro** | `getSharedPreferences` della memoria normale |
| **`engine-ai-ui`** | | |
| la Perla (`AriaPearl`), `FluidAssistantHalo`, `FluidHaloField`, `FluidAssistantFieldGlow` | **sicuro** | solo disegno; il modulo però porta nell'APK anche `engine-ai` e `engine-vault` |
| pagine delle impostazioni e della memoria dell'IA, `FluidAiKeySetup` | **non sicuro** | DataStore e Keystore dell'app |
| **`engine-ai-bridge`** | | |
| `AiAssistClient`, `AiToolClient` (crearli) | **sicuro** | niente memoria al costruttore |
| `AiAssistClient.check()`, `ask()`, `start()` | **sicuro con accorgimenti** | da bloccato PampAI non si vede: un esito «non c'è» o un errore, non un crash; va gestito |
| allegati e dettatura (`AiAssistAttachments`, `AiAssistDictationAudio`) | **non sicuro** | file nella memoria normale |
| **`engine-vault`** | | |
| `FluidVault.get(context)`, `vault.section()` | **sicuro** (solo crearli) | nessun accesso al disco: la cartella si chiede al primo uso (R38) |
| valori, file, DataStore, `seal`/`open`, `unlock`, `reset` | **non disponibile, senza danni** (R38) | `VaultException.UserLocked` prima di guardare la scheda: nessuna chiave creata o tolta, dopo lo sblocco i dati ci sono |
| `VaultAccess.Biometric` | **non disponibile** (per scelta) | serve un dialogo |
| `FluidKeystoreKey.android(alias, context)` | **non disponibile, senza danni** (R38) | `seal` e `open` danno `UserLocked` senza chiedere niente al Keystore |
| `FluidKeystoreKey(alias, keystore)` senza `Context` (anche `KeystoreCipher` di `engine-ai`) | **da non usare** | non sa se il telefono è bloccato: come risponda il Keystore a quell'ora non è verificato |

Quello che fa l'app (l'engine non lo può fare per lei):

1. `directBootAware="true"` **solo sul servizio** (e su una sua pagina leggera, se serve), mai sull'`<application>` né
   sull'`InitializationProvider`.
2. Le impostazioni che servono a disegnare i tasti (tema, lingua, aptica) in una copia nelle preferenze della memoria
   protetta; `EngineSettings` si costruisce da lì.
3. Un controllo solo all'ingresso, `UserManager.isUserUnlocked()`: da falso, «modo minimo» (niente cassaforte, niente
   Laboratorio della memoria normale, niente foglio di condivisione, niente file).
4. Dopo lo sblocco (`ACTION_USER_UNLOCKED`) riaccendere quello che si era spento.
5. Provarlo sul telefono vero: riavviato e **mai sbloccato**. Il Keystore a quell'ora, gli inizializzatori AndroidX del
   manifest unito e PampAI che non si vede non si provano sul computer.

## Trappole

- **Il DataStore della cassaforte parla di `IOException`** (R39.5): un guasto che passa, del disco o del Keystore, esce da
  `data` e da `updateData` come `IOException` con la `VaultException.Unavailable` come causa. Chi già scrive
  `.catch { if (it is IOException) emit(emptyPreferences()) else throw it }` non deve cambiare niente, ma quel vuoto vuol dire
  «adesso non lo so»: non lo si salva. Non scatta il `corruptionHandler`, che resta per un file davvero rovinato. Prima del
  primo sblocco esce ancora `VaultException.UserLocked`.
- **Con la chiave persa davvero anche scrivere il vuoto fallisce**: il `corruptionHandler` non basta, serve `reset()`.
- **Un `VaultAuthenticator` che dice «sì» senza il dialogo vero non apre niente**: il Keystore vuole il `CryptoObject`
  passato a `BiometricPrompt` e sbloccato da lui. Il risultato è `VaultUnlock.Failed`.
- **Una sezione nasce con un accesso e non lo cambia**: chiederla con un altro nello stesso processo è un
  `IllegalStateException`. La scheda sul disco ricorda l'accesso, la riserva e `whileUnlocked` (R2): in un processo dopo
  (un'app aggiornata che chiede un'altra riserva, o `whileUnlocked` diverso) la sezione non si apre, con
  `VaultException.Corrupt` («è nata con un altro accesso») e `VaultUnlock.Failed`; prima si accettava in silenzio con la
  chiave di prima, più debole. Per cambiare: `reset()` e una sezione nuova. Una scheda scritta prima di R2, senza
  `whileUnlocked`, prende quello chiesto alla prima lettura e da lì lo ricorda.
- **Una sezione `Biometric` vuole un blocco schermo**: senza, `VaultUnlock.Unavailable(NoScreenLock)` con la sua frase.
- **Il segreto dell'app (`AppSecret`) non ha un limite di tentativi suo**: lo mette chi lo chiede (il PIN di
  `engine-security` fa aspettare come iPhone).
- **`MemoryVaultKeystore` è per i test**: tiene le chiavi in chiaro nella memoria.

## Prove

- `engine-vault/src/test` (JVM): `VaultCryptoTest` (i vettori di HKDF della RFC 5869, AES-GCM, PBKDF2, i record),
  `FluidVaultTest` (valori che restano, scatole e dati associati, la richiusura a tempo che si sposta con l'uso, lo
  schermo spento, il dialogo finto che non basta, l'impronta aggiunta con la riserva e la chiave rifatta, nessuna
  riserva, il blocco schermo tolto, il PIN dell'app, nessuna impronta registrata, la chiave diretta),
  `VaultFilesAndStoresTest` (file a pezzi fuori dal thread di chi chiama, pezzi toccati, tolti, scambiati, rinominati,
  Preferences e DataStore tipizzato cifrati), `VaultR2Test` (la riserva e `whileUnlocked` ricordati dalla scheda, la
  scheda di prima, niente DataStore «solo a telefono sbloccato», due scritture dello stesso file insieme, la scrittura
  interrotta, la scheda illeggibile).
- `VaultDataStoreResetR4Test` (JVM): riapertura vuota nello stesso processo, lettura e scrittura dai riferimenti
  precedenti e attesa di una scrittura in corso prima di cancellare il file.
- `VaultFileChannelTest` (JVM, F8.32): migliaia di intervalli a caso confrontati col chiaro (file da 0 byte a 50 pezzi,
  pezzi da 16 byte a 64 KiB), solo i pezzi che servono decifrati, un file `FVS1` fatto da un programma a parte, pezzi
  toccati e scambiati che danno errore solo dove si leggono, file accorciati, allungati, rinominati o di un'altra sezione
  che non si aprono; la chiusura che ferma canali e flussi e li azzera, a metà di una lettura (finisce al più il pezzo in
  corso) e con un altro filo che legge, la richiusura a tempo (e la lettura che la sposta), il tempo scaduto prima del
  timer, lo schermo spento, `lockAll`, `reset`, e `read { }` che resta com'era.
- `R38K08VaultLockedTest` (Robolectric, R38 · K-08 E1): la memoria normale nascosta come fa Android prima del primo
  sblocco (la cartella sparisce e al suo posto c'è un file) e `ShadowUserManager` «bloccato»: lettura, scrittura, file,
  `seal`, `reset` danno `UserLocked`, `unlock` la sua frase, nessuna chiave creata o tolta nel Keystore finto, una sezione
  mai nata non nasce, una all'impronta non chiede il dialogo, un DataStore non dà il vuoto; dopo lo «sblocco» i dati ci
  sono, anche dalla stessa cassaforte. `FluidKeystoreKey.android` da bloccato non chiede niente al Keystore.
  `R38K08VaultCompatTest` (JVM): le firme di prima di `VaultLabels` e `FluidVault.create`, e un `when` completo di prima.
  `R38K08VaultBaseTest` (Robolectric, scritta con le sole firme di prima: rossa sulla base per comportamento): la
  cassaforte di `create` senza `context` che da bloccato non tocca le chiavi e dopo lo sblocco ha i dati, quella col
  Keystore di Android che chiede a lui, il controllo dentro `FluidVault.get`, `get` e `section` che non toccano la
  memoria normale, e un DataStore tipizzato (`dataStore`, non le Preferences) che da bloccato non dà il valore di serie.
- `R6c1VaultCancelTest` (JVM, R6-C1): chi apre è annullato mentre il canale torna dal filo della cassaforte (i due fili
  fermati a mano): nessuna lettura aperta resta nel registro della sezione. Il passaggio fra il canale e il descrittore
  (`openFileDescriptor`) ha la stessa guardia ma vuole AppFuse: si guarda sul dispositivo.
- `engine-vault/src/androidTest` (emulatore, F8.32, `:engine-vault:connectedDebugAndroidTest`, col Keystore vero):
  `VaultFileDescriptorDeviceTest` apre il descrittore col `PdfRenderer` (sei pagine all'indietro, uguali a quelle dal
  file in chiaro), con `MediaExtractor` (ogni campione uguale), `MediaMetadataRetriever` (un fotogramma uguale) e
  `MediaPlayer` (fotogrammi disegnati), lo ferma chiudendo la sezione mentre un altro filo legge (anche i punti già letti:
  senza buttare le pagine del kernel 7 letture dopo la chiusura riuscivano), lo ferma col tempo scaduto dal suo stesso
  filo, legge il file di prima dopo una `write`, e cerca il chiaro in tutti i file dell'app senza trovarlo; col fornitore
  `VaultTestProvider`, foto con `ImageDecoder` e a riquadri e video da `content://`. Senza Gradle, con l'emulatore acceso e
  la coda piena: `adb install -r -t` dell'APK di `assembleDebugAndroidTest` e
  `adb shell am instrument -w dev.antigravity.fluidengine.vault.test/androidx.test.runner.AndroidJUnitRunner`.
- `sample/src/testDebug/.../novita/F8p23VaultAndroidTest.kt` (Robolectric, con un fornitore «AndroidKeyStore» finto che
  legge il `KeyGenParameterSpec` vero): le chiavi della 3.x riaperte con lo stesso alias, `AiKeyStore` che le rilegge dal
  suo DataStore, StrongBox, i parametri delle chiavi, la sezione all'impronta col Keystore di Android.

## Dove guardare

`engine-vault/src/main/kotlin/dev/antigravity/fluidengine/vault/`: `FluidVault.kt` (la cassaforte, gli accessi, il
dialogo), `VaultSection.kt` (la busta, l'apertura, la riserva, la richiusura, le letture aperte che si fermano),
`VaultValues.kt`, `VaultFile.kt`, `VaultFileChannel.kt` (la lettura a intervalli), `VaultFileDescriptor.kt` (il
descrittore con AppFuse), `VaultDataStore.kt`, `FluidKeystoreKey.kt`, `VaultKeystore.kt` (il contratto col Keystore), `AndroidVaultKeystore.kt`,
`MemoryVaultKeystore.kt`, `VaultCrypto.kt`, `VaultLabels.kt`.

Installazione: `engine-install.ps1 -AppRoot . -Modules engine-vault` (opt-in; porta `engine-foundation`; entra comunque
con `engine-ai`). Nel `build.gradle` dell'app: `implementation project(':engine-vault')`. Nessun permesso.
