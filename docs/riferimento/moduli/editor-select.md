<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/editor-select.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-editor-select: selezione automatica dei bordi sul dispositivo

**MagicTouch sul dispositivo** (4.0, R38 · P-34): la selezione interattiva dei soggetti nell'editor delle foto
**senza rete**, sopra **MediaPipe Tasks Vision** (`InteractiveSegmenter` v2, Apache-2.0) e il modello **MagicTouch**
INT8 (768×768, 30,5 MB, Apache-2.0). Pacchetto `dev.antigravity.fluidengine.editor.select`.

È un **modulo opt-in** separato da [`engine-editor`](editor.md) perché porta la libreria nativa
`libmediapipe_tasks_jni.so` (~16,0 MB in `arm64-v8a`, ~19,8 MB in `x86_64`, allineata a 16 kB): le app che non
includono `engine-editor-select` hanno comunque lo strumento «Seleziona» in `engine-editor` con il solo pennello.

**Zero codice di rete e nessun permesso.** Il modulo non dichiara `INTERNET` né `ACCESS_NETWORK_STATE`, esclude
esplicitamente `com.google.android.datatransport` (telemetria CCT di `tasks-core`) e non scarica mai nulla: espone
solo il descrittore leggibile `FluidSubjectSelectModels.MagicTouch` (URL Hugging Face a revisione fissata, dimensione
esatta, SHA-256, licenza). Il file `.task` lo scarica l'app/galleria al primo uso con l'avviso del peso attraverso il
proprio catalogo verificato, e passa il percorso su disco a `FluidMagicTouchSelector`.

Catalogo delle firme: [`../api/editor-select.md`](../api/editor-select.md) (generato). Editor e contratto base
`FluidSubjectSelector`: [`editor.md`](editor.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| leggere URL, revisione fissata, SHA-256, peso e licenza del modello | `FluidSubjectSelectModels.MagicTouch` |
| verificare l'integrità del file `.task` già scaricato dall'app | `FluidSubjectSelectModels.verify(file)` (fuori dal thread principale) |
| creare il selettore MagicTouch da passare all'editor | `val selector = FluidMagicTouchSelector(context, modelFile, inferenceMutex = sharedMutex)` |
| collegarlo a `FluidImageEditor` | `FluidImageEditor(state, onCancel = …, onDone = …, subjectSelector = selector)` |
| liberare le risorse native all'uscita dalla schermata | `selector.release()` |
| aggiungere i crediti Apache-2.0 / BSD nella pagina Licenze | `fluidLicensesSection(licences = FluidEngineLicenses + FluidEditorSelectLicenses)` |

## Il modello: `FluidSubjectSelectModels.MagicTouch`

Metadati verificati direttamente sull'API Hugging Face il 13/12/2026:

| Campo | Valore |
|---|---|
| Repository | `litert-community/MediaPipe-InteractiveSegmenter-MagicTouch` |
| Revisione fissata | `61de3ef0dcf18e1ad21636bb206439dff5cf516d` |
| File | `interactive_segmentation.task` (INT8 v2 encoder + decoder, 768×768) |
| Dimensione esatta | `30.525.312` byte (30,53 MB) |
| SHA-256 | `38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03` |
| Licenza | `Apache-2.0` |

## Il motore: `FluidMagicTouchSelector`

- Implementa `FluidSubjectSelector` (`engine-editor`): `prepare(image)` esegue l'encoder una volta sola sulla foto
  dritta (ridotta al lato lungo `768` se più grande, così una foto da 50 MP non gonfia la RAM nativa) e `select(points)`
  esegue il decoder veloce per i tocchi positivi e negativi (al più `FluidSubjectSelector.MaxPoints` = 20).
- **Turno unico accodabile e annullabile:** `prepare` e `select` passano dal `Mutex` passato nel costruttore
  (`inferenceMutex`, condivisibile sui telefoni da 3–4 GB con le altre inferenze pesanti come `engine-search-semantic`)
  su un filo dedicato daemon creato pigramente; se la coroutine viene annullata in coda o durante verifica/esecuzione,
  rilancia `CancellationException` senza bloccare le chiamate successive. `release()` esegue il rilascio sotto
  `NonCancellable` (anche se chiamato nel `finally` di una coroutine annullata con `inferenceMutex` conteso), chiude
  backend nativo e thread `fluid-editor-select` senza thread leak ed è idempotente e riutilizzabile.
- **Input e integrità:** `prepare(image)` rifiuta bitmap riciclate o nulle con `InferenceFailed`, converte le bitmap
  `Bitmap.Config.HARDWARE` in `ARGB_8888` prima del ridimensionamento e, se fallisce dopo una `prepare` precedente,
  invalida subito lo stato e chiude il vecchio backend.
- **Rifinitura dei bordi:** l'uscita float del modello (768×768) viene riportata alle misure della foto preparata con
  interpolazione bilineare separabile riga per riga (`FluidSelectionMask.buildByRow`, senza doppia copia su foto da
  50 MP) e soglia sfumata centrata su 0,5 (`>= 128` selezionato).
- **Errori tipati (`FluidSubjectSelectorException`):**
  - `ModelMissing`: file assente su disco;
  - `ModelCorrupted`: dimensione diversa o SHA-256 non corrispondente o file `.task` non apribile;
  - `LowMemory`: RAM disponibile sotto la soglia (`DefaultMinAvailableMemoryBytes`, 256 MiB di serie);
  - `UnsupportedDevice`: libreria nativa non caricabile;
  - `NotPrepared`: `select()` chiamata prima di `prepare()`;
  - `TooManyPoints`: più di 20 tocchi in una chiamata `select()`.
  In tutti i casi di indisponibilità l'editor ripiega automaticamente sul pennello manuale mostrando il motivo.

## Peso nativo, compatibilità e allineamento 16 kB

Dipendenza: `com.google.mediapipe:tasks-vision:1.2.3` (Apache-2.0; scelta la `1.2.3` invece della `1.3.0` perché
mantiene `minSdk = 24`, compatibile con `engine.minSdk = 26`, mentre `1.3.0` richiede `minSdk = 28`). Bytecode Java
puro, pienamente compatibile con Kotlin 2.2.20 senza flag `-Xskip-metadata-version-check`.

Libreria nativa `libmediapipe_tasks_jni.so` (da `tasks-core-1.2.3.aar`, verificata con `tools/allineamento-16kb.py`):

| ABI | Non compressa | Compressa (zip) | Allineamento ELF PT_LOAD |
|---|---:|---:|---|
| `arm64-v8a` | 15.971.160 B (15,23 MiB) | 7.307.058 B (6,97 MiB) | `16384` (16 kB **ok**) |
| `x86_64` | 19.803.544 B (18,89 MiB) | 8.304.945 B (7,92 MiB) | `16384` (16 kB **ok**) |
| `armeabi-v7a` | 11.436.276 B (10,91 MiB) | 6.204.434 B (5,92 MiB) | 32 bit |
| `x86` | 22.750.140 B (21,70 MiB) | 9.033.550 B (8,62 MiB) | 32 bit |

## Licenze

Aggiungere `FluidEditorSelectLicenses` (o le varianti `FluidEditorSelectLicensesItalian` /
`FluidEditorSelectLicensesEnglish`) a `fluidLicensesSection(licences = FluidEngineLicenses + FluidEditorSelectLicenses)`:
elenca MediaPipe Tasks Vision (Apache-2.0), MagicTouch (Apache-2.0), Protocol Buffers JavaLite (BSD-3-Clause), Guava
(Apache-2.0) e Flogger (Apache-2.0).

## Come si prova

- `engine-editor-select`: `R38P34SubjectSelectorTest` (immagine sintetica con oggetto noto e sovrapposizione IoU ≥ 0,9,
  tocco negativo che esclude una zona, assenza permesso `INTERNET`/`ACCESS_NETWORK_STATE` e di `datatransport` e zero
  chiamate di rete tramite `ProxySelector`, file mancante/tronco/SHA errata/poca memoria e flag `ActivityManager.MemoryInfo.lowMemory`,
  `prepare` accodabile e annullabile, `release()` senza thread leak e protetto da cancellazione con mutex conteso,
  bitmap riciclate/`HARDWARE` e invalidazione stato dopo `prepare` fallito, refiner 50 MP, `NotPrepared` e limite 20 tocchi,
  manifesto MagicTouch e licenze).

## Dove guardare

| file | cosa |
|---|---|
| `FluidMagicTouchSelector.kt` | `FluidMagicTouchSelector`, adattatore MediaPipe `InteractiveSegmenter` v2, rifinitura dei bordi |
| `FluidSubjectSelectModel.kt` | `FluidSubjectSelectModel`, `FluidSubjectSelectModels.MagicTouch`, verifica SHA-256 locale |
| `FluidEditorSelectLicenses.kt` | crediti e licenze per `fluidLicensesSection` |
| `consumer-rules.pro` | regole R8/ProGuard per le classi JNI MediaPipe |
