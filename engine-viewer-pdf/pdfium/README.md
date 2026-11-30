# PDFium per engine-viewer-pdf

`chromium-8179/` contiene, così come sono stati scaricati il 30/11/2026, i quattro archivi Android della release
[`chromium/8179`](https://github.com/bblanchon/pdfium-binaries/releases/tag/chromium/8179) di bblanchon/pdfium-binaries
(PDFium 160.0.8179.0, 23/11/2026; senza V8, XFA e Skia). La build (`../pdfium.gradle`) ne prende solo
`lib/libpdfium.so`, dopo aver controllato l'impronta dell'archivio e quella della libreria.

| archivio | architettura | SHA-256 dell'archivio (quella della release e dell'attestazione) |
|---|---|---|
| `pdfium-android-arm64.tgz` | arm64-v8a | `e74f8d3deb968dcf7e09a15152f19393df932ffc4e519149e61e8e0ee15c9753` |
| `pdfium-android-arm.tgz` | armeabi-v7a | `e4270c933ba496681cde6274389b598d97383403acb75ec10fe8b8de1aa51007` |
| `pdfium-android-x86.tgz` | x86 | `f5d2f7d245f1eec6579df9b86f1d9b3836fe9fa74e39ec904b4aa1681b60cc91` |
| `pdfium-android-x64.tgz` | x86_64 | `fd7f3afdae094549e77b44a95e88ff00cb59e84ba5eb5fc79470ccf10c85ccf9` |

Dentro ogni archivio ci sono anche le intestazioni (`include/`), il `LICENSE` e la cartella `licenses/` della release.
Le librerie compilate dentro `libpdfium.so`, con versioni, prove e avvisi, sono in `LICENSES/PDFium.md`; come si
aggiorna, in testa a `../pdfium.gradle`.
