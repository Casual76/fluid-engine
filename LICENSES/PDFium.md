# PDFium e PdfiumAndroidKt

Il modulo facoltativo `engine-viewer-pdf` (F8.31, il PDF completo nei visori) porta, **come librerie binarie**, il motore
PDF PDFium e il suo collegamento JNI, presi dall'AAR Maven di PdfiumAndroidKt; e **in sorgente**, copiate senza cambiare le
dichiarazioni native, le poche classi Kotlin che quel collegamento registra.

| cosa | dove | licenza |
|---|---|---|
| PDFium (il motore PDF di Chromium) | `libpdfium.so` per arm64-v8a, armeabi-v7a, x86 e x86_64, dentro `io.legere:pdfiumandroid-core:2.0.3` (Maven Central, 26/07/2026); presa intatta da `engine-viewer-pdf/pdfium.gradle`, con l'impronta SHA-256 `f80b8d2166f226e0ed0a50b7014cea91e297952c5e0ac158f10ff62c74d7e318` dell'AAR | BSD-3-Clause («Copyright 2014 The PDFium Authors») e Apache-2.0 (le parti di Foxit) |
| il collegamento JNI di PdfiumAndroidKt | `libpdfiumandroid.so`, dallo stesso AAR | Apache-2.0 (© 2015 Bekket McClane, 2016 Bartosz Schiller, 2023–2026 John Gray) |
| le dichiarazioni native di PdfiumAndroidKt | `engine-viewer-pdf/src/main/kotlin/io/legere/pdfiumandroid/` (`NativeCore`, `NativeDocument`, `NativePage`, `NativeTextPage`, `NativePageLink`, `NativeFindResult`, `PdfiumNativeSourceBridge`, `PdfWriteCallback`, `PdfPasswordException`, `PdfiumSource`), dai sorgenti di `pdfiumandroid-core` e `pdfiumandroid-api` 2.0.3; ogni file tiene l'intestazione originale e una riga che dice cosa è cambiato (un registro con `android.util.Log` al posto del suo) | Apache-2.0 |

Sono licenze libere, compatibili con la GPL-3.0 dell'engine: per questo modulo **non serve** il permesso della sezione 7
(`Permesso-librerie-Google.md`). I testi: https://opensource.org/license/bsd-3-clause e
https://www.apache.org/licenses/LICENSE-2.0. Le librerie non sono state ricompilate: chi riceve l'APK trova i sorgenti di
PDFium in https://pdfium.googlesource.com/pdfium/ e quelli del collegamento in https://github.com/johngray1965/PdfiumAndroidKt.

Gli avvisi viaggiano con l'app nell'elenco dei crediti: un'app che include `engine-viewer-pdf` aggiunge `FluidPdfLicenses`
a `fluidLicensesSection(licences = …)`.

MuPDF (AGPL-3.0) e le altre librerie PDF con la GPL o l'AGPL non sono usate.
