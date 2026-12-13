<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/editor-select.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-editor-select

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-editor-select/editor/select/FluidEditorSelectLicenses.kt`

- `val FluidEditorSelectLicensesItalian: List<FluidLicense>` — R38 · P-34 · Crediti e licenze open source di `engine-editor-select` in italiano, da aggiungere a `FluidEngineLicenses` in `fluidLicensesSection(licences = FluidEngineLicenses + FluidEditorSelectLicenses)`.
- `val FluidEditorSelectLicensesEnglish: List<FluidLicense>` — Le stesse voci di [FluidEditorSelectLicensesItalian] in inglese.
- `val FluidEditorSelectLicenses: List<FluidLicense>` — Crediti e licenze di `engine-editor-select` nella lingua corrente del processo (`FluidLanguage.current`), pronti per `fluidLicensesSection(licences = FluidEngineLicenses + FluidEditorSelectLicenses)`.

## `engine-editor-select/editor/select/FluidMagicTouchSelector.kt`

- `class FluidMagicTouchSelector internal constructor(private val modelFile: File, private val expectedModel: FluidSubjectSelectModel?, private val backendFactory: MagicTouchBackendFactory, private val minAvailableMemoryBytes: Long, private val availableMemoryProvider: () -> Long, private val inferenceMutex: Mutex) : FluidSubjectSelector` — R38 · P-34 · Selettore automatico dei bordi sul dispositivo sopra **MagicTouch** (`com.google.mediapipe:tasks-vision`, `InteractiveSegmenter` v2, Apache-2.0).
  - `var lastPrepareMillis: Long` — Durata in ms dell'ultima [prepare] completata (`-1` se mai eseguita).
  - `var lastSelectMillis: Long` — Durata in ms dell'ultima [select] completata (`-1` se mai eseguita).
  - `companion object`
    - `const val DefaultMinAvailableMemoryBytes: Long` — Memoria disponibile minima di serie (256 MiB) per avviare MagicTouch senza rischi OOM.

## `engine-editor-select/editor/select/FluidSubjectSelectModel.kt`

- `class FluidSubjectSelectModel(val id: String, val fileName: String, val sizeBytes: Long, val sha256: String, val revision: String, val url: String, val license: String, val licenseUrl: String, val inputSize: Int = 768)` — R38 · P-34 · Descrittore leggibile di un modello per la selezione automatica dei bordi sul dispositivo.
- `object FluidSubjectSelectModels` — I modelli noti a `engine-editor-select` (solo metadati leggibili: nessuno scaricamento).
  - `val MagicTouch: FluidSubjectSelectModel` — **MagicTouch** (`litert-community/MediaPipe-InteractiveSegmenter-MagicTouch`, licenza **Apache-2.0**): bundle MediaPipe Interactive Segmenter v2 (`interactive_segmentation.task`, INT8 a due stadi encoder + decoder, 768×768).
  - `fun verify(file: File, model: FluidSubjectSelectModel = MagicTouch): Boolean` — Vero se [file] esiste, è un file regolare e corrisponde esattamente a dimensione e SHA-256 di [model]. Lettura intera del file: chiamare fuori dal thread principale.
  - `fun sha256Of(file: File): String?` — Calcola lo SHA-256 esadecimale minuscolo di [file], o `null` se il file non è leggibile.
