# PDFium e PdfiumAndroidKt

Il modulo facoltativo `engine-viewer-pdf` (F8.31, il PDF completo nei visori) porta, **come librerie binarie**, il motore
PDF PDFium e il suo collegamento JNI, presi dall'AAR Maven di PdfiumAndroidKt; e **in sorgente**, copiate senza cambiare le
dichiarazioni native, le poche classi Kotlin che quel collegamento registra.

| cosa | dove | licenza |
|---|---|---|
| PDFium (il motore PDF di Chromium) | `libpdfium.so` per arm64-v8a, armeabi-v7a, x86 e x86_64, dentro `io.legere:pdfiumandroid-core:2.0.3` (Maven Central, 26/07/2026); presa intatta da `engine-viewer-pdf/pdfium.gradle`, con l'impronta SHA-256 `f80b8d2166f226e0ed0a50b7014cea91e297952c5e0ac158f10ff62c74d7e318` dell'AAR. È la build `chromium/6322` di bblanchon/pdfium-binaries (PDFium 124.0.6322.0, 26/02/2024), con dentro altre librerie: sotto, «Le librerie dentro `libpdfium.so`» | BSD-3-Clause («Copyright 2014 The PDFium Authors») e Apache-2.0 (le parti di Foxit) |
| il collegamento JNI di PdfiumAndroidKt | `libpdfiumandroid.so`, dallo stesso AAR | Apache-2.0 (© 2015 Bekket McClane, 2016 Bartosz Schiller, 2023–2026 John Gray) |
| le dichiarazioni native di PdfiumAndroidKt | `engine-viewer-pdf/src/main/kotlin/io/legere/pdfiumandroid/` (`NativeCore`, `NativeDocument`, `NativePage`, `NativeTextPage`, `NativePageLink`, `NativeFindResult`, `PdfiumNativeSourceBridge`, `PdfWriteCallback`, `PdfPasswordException`, `PdfiumSource`), dai sorgenti di `pdfiumandroid-core` e `pdfiumandroid-api` 2.0.3; ogni file tiene l'intestazione originale e una riga che dice cosa è cambiato (un registro con `android.util.Log` al posto del suo) | Apache-2.0 |

Sono licenze libere, compatibili con la GPL-3.0 dell'engine, e lo sono anche quelle delle librerie qui sotto (la FreeType
License è compatibile con la GPLv3, non con la GPLv2, nell'elenco della FSF): per questo modulo **non serve** il permesso
della sezione 7 (`Permesso-librerie-Google.md`). I testi: https://opensource.org/license/bsd-3-clause e
https://www.apache.org/licenses/LICENSE-2.0. Le librerie non sono state ricompilate: chi riceve l'APK trova i sorgenti di
PDFium in https://pdfium.googlesource.com/pdfium/ (il ramo `chromium/6322`, con le librerie del suo file `DEPS`) e quelli
del collegamento in https://github.com/johngray1965/PdfiumAndroidKt.

Gli avvisi viaggiano con l'app nell'elenco dei crediti: un'app che include `engine-viewer-pdf` aggiunge `FluidPdfLicenses`
a `fluidLicensesSection(licences = …)`. Dalla review R6 W1 l'elenco nomina anche le librerie dentro `libpdfium.so`, e
`GalleryLicensesTest` (modulo `sample`) lo controlla.

MuPDF (AGPL-3.0) e le altre librerie PDF con la GPL o l'AGPL non sono usate.

## Le librerie dentro `libpdfium.so`

PDFium compila dentro di sé, in modo statico, le librerie del suo `third_party`: chi distribuisce `libpdfium.so`
distribuisce anche loro, e i loro avvisi. Da dove viene la nostra copia (verificato il 30/11/2026):

- Le quattro `libpdfium.so` dell'AAR sono **uguali byte per byte** a quelle della release `chromium/6322` di
  https://github.com/bblanchon/pdfium-binaries (`pdfium-android-arm64.tgz`, `-arm`, `-x86`, `-x64`). SHA-256:
  arm64-v8a `ebbc6aaa2c37c3d54041bf2e14c2bb21946d212ed38bf2c860bb09fcf79d91b9`, armeabi-v7a
  `dbe87889b12b861585edd505c45eb91c67a70aa941a8b2d98eef0c46ece3b024`, x86
  `828960dda5e6e9a118d19e7e0861ea23e08f7861870e122ef2bf47cfe4492f1a`, x86_64
  `5f98a1b298d0c1d6558aa656cf92ee11f4f0f8df0371f871948af1c003ce1784`. PdfiumAndroidKt le ha messe nel suo repository il
  27/02/2024, e il suo autore scrive di prenderle da lì (issue #39 e #55 di PdfiumAndroidKt).
- Quella build ha `pdf_enable_v8 = false`, `pdf_enable_xfa = false` e `pdf_use_partition_alloc = false`, senza Skia
  (`args.gn` della release): niente JavaScript, niente XFA.
- Le versioni sono quelle del file `DEPS` e dei `README.pdfium` di PDFium al ramo `chromium/6322`.
- La prova di ogni libreria viene dal binario: le stringhe delle quattro librerie, uguali in tutte e quattro salvo dove è
  scritto.

| libreria | versione | la prova nel binario | licenza |
|---|---|---|---|
| FreeType | 2.13.2 | 154 funzioni `FT_*` esportate (`FT_Init_FreeType`, `FT_Library_Version`); i moduli `truetype`, `type1`, `t1cid`, `type42`, `sfnt`, `smooth` | FreeType License (FTL) |
| OpenJPEG | 2.5.0 | «OpenJpeg only supports up to 31», «max value is set in openjpeg.h», 17 messaggi `opj_*` | BSD-2-Clause |
| libjpeg-turbo | 2.1.5.1 | le variabili delle sue estensioni SIMD: `JSIMD_FORCENEON` (ARM), `JSIMD_FORCESSE2` e `JSIMD_FORCEAVX2` (x86), `JSIMD_NOHUFFENC` | IJG, BSD-3-Clause e Zlib |
| Little CMS | 2.15 | «cmsWhitePointFromTemp: invalid temp», «Couldn't link the profiles», «not an ICC profile, invalid signature» | MIT |
| zlib (la copia di Chromium) | 1.3.0.1-motley | «1.3.0.1-motley», «incorrect header check», «invalid distance too far back» | Zlib |
| ICU (solo le proprietà dei caratteri) | 73.1 | nessuna stringa: ci sono le tavole di `ucase_props_data.h` di ICU 73.1 (quattro pezzi di 48 byte) | Unicode-DFS-2016 e licenza ICU |
| Abseil | revisione `2812af91` | «../third_party/abseil-cpp/absl/types/bad_variant_access.cc» | Apache-2.0 |
| cpu_features | 0.8.0 | **solo arm64-v8a e armeabi-v7a** (zlib la usa per riconoscere il processore ARM): i nomi delle capacità (`asimddp`, `sha512`, `vfpv3d16`), «CPU implementer», `/proc/cpuinfo`. In x86 e x86_64 non c'è | Apache-2.0 |
| Anti-Grain Geometry | 2.3 | nessuna stringa sua: PDFium senza Skia (nessuna stringa di Skia nel binario) disegna solo con AGG (`core/fxge/agg/fx_agg_driver.cpp`, `third_party/agg23`) | licenza di AGG 2.3 (permissiva) |
| LLVM libc++, libc++abi e libunwind | quelle di Chromium (`std::__Cr`); in `libpdfiumandroid.so` quelle dell'NDK (`std::__ndk1`) | `NSt4__Cr…`, «libc++abi», «libunwind: …», 15 funzioni `unw_*` esportate | Apache-2.0 WITH LLVM-exception |

Nei caratteri di serie di PDFium (`core/fxge/fontdata/chromefontdata`) c'è anche la riga «Copyright (c) 1990-1994 Adobe
Systems Incorporated» dei due caratteri multiple master: sono file di PDFium e ne seguono la licenza.

**Nelle note ma non nel binario.** Il `LICENSE` della release `chromium/6322` elenca anche **libpng** e **LibTIFF**: in
PDFium servono solo a XFA, che qui è spento, e nelle quattro librerie non c'è nessuna loro stringa («libpng», `png_`,
«Not a PNG», `IDAT`, «TIFF»). I quattro «IHDR» che si trovano sono la scatola «IHDR» del formato JP2, cioè messaggi di
OpenJPEG. Per questo non sono nei crediti. Le note delle release più recenti di bblanchon elencano anche simdutf,
fast_float, catapult e llvm-libc: non sono di questa build, e nel binario non ci sono.

## Gli avvisi che le licenze chiedono

### FreeType

La FTL chiede, a chi distribuisce il binario, una frase nei crediti che dica che il software si basa in parte sul lavoro
del FreeType Team. La forma che chiede, con l'anno della versione (la 2.13.2 è del 2023):

```
Portions of this software are copyright © 2023 The FreeType Project (www.freetype.org). All rights reserved.
```

Sta nella riga di FreeType di `FluidPdfLicenses`. FreeType si può usare anche con la GPLv2: qui si usa la FTL. Il testo:
https://gitlab.freedesktop.org/freetype/freetype/-/blob/master/docs/FTL.TXT

### libjpeg-turbo

Chi distribuisce solo il binario scrive nei crediti (clausola 2 della licenza IJG):

```
This software is based in part on the work of the Independent JPEG Group.
```

Sta nella riga di libjpeg-turbo di `FluidPdfLicenses`. PDFium usa l'interfaccia libjpeg, non la TurboJPEG: il testo della
BSD-3-Clause («Copyright (C)2009-2023 D. R. Commander. Copyright (C)2015 Viktor Szathmáry.») non è obbligatorio. I testi:
https://github.com/libjpeg-turbo/libjpeg-turbo/blob/main/LICENSE.md e `README.ijg`.

### OpenJPEG

```
The copyright in this software is being made available under the 2-clauses BSD License, included below. This software
may be subject to other third party and contributor rights, including patent rights, and no such rights are granted
under this license.

Copyright (c) 2002-2014, Universite catholique de Louvain (UCL), Belgium
Copyright (c) 2002-2014, Professor Benoit Macq
Copyright (c) 2003-2014, Antonin Descampe
Copyright (c) 2003-2009, Francois-Olivier Devaux
Copyright (c) 2005, Herve Drolon, FreeImage Team
Copyright (c) 2002-2003, Yannick Verschueren
Copyright (c) 2001-2003, David Janssens
Copyright (c) 2011-2012, Centre National d'Etudes Spatiales (CNES), France
Copyright (c) 2012, CS Systemes d'Information, France

All rights reserved.

Redistribution and use in source and binary forms, with or without modification, are permitted provided that the
following conditions are met:
1. Redistributions of source code must retain the above copyright notice, this list of conditions and the following
   disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following
   disclaimer in the documentation and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS `AS IS' AND ANY EXPRESS OR IMPLIED WARRANTIES,
INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

### Little CMS

```
Little Color Management System
Copyright (c) 1998-2023 Marti Maria Saguer

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit
persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the
Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
```

### zlib

```
Copyright (C) 1995-2023 Jean-loup Gailly and Mark Adler

This software is provided 'as-is', without any express or implied warranty. In no event will the authors be held
liable for any damages arising from the use of this software.

Permission is granted to anyone to use this software for any purpose, including commercial applications, and to alter
it and redistribute it freely, subject to the following restrictions:

1. The origin of this software must not be misrepresented; you must not claim that you wrote the original software. If
   you use this software in a product, an acknowledgment in the product documentation would be appreciated but is not
   required.
2. Altered source versions must be plainly marked as such, and must not be misrepresented as being the original
   software.
3. This notice may not be removed or altered from any source distribution.
```

### Anti-Grain Geometry

```
Anti-Grain Geometry - Version 2.3
Copyright (C) 2002-2005 Maxim Shemanarev (http://www.antigrain.com)

Permission to copy, use, modify, sell and distribute this software is granted provided this copyright notice appears in
all copies. This software is provided "as is" without express or implied warranty, and with no claim as to its
suitability for any purpose.
```

### ICU

La licenza di Unicode chiede che l'avviso stia con le copie o nella documentazione; le parti più vecchie di ICU (dalla
1.8.1 alla 57.1) hanno la licenza ICU, uguale nella sostanza, «Copyright (c) 1995-2016 International Business Machines
Corporation and others». Il testo intero: https://github.com/unicode-org/icu/blob/release-73-1/icu4c/LICENSE

```
COPYRIGHT AND PERMISSION NOTICE

Copyright © 1991-2023 Unicode, Inc. All rights reserved.
Distributed under the Terms of Use in https://www.unicode.org/copyright.html.

Permission is hereby granted, free of charge, to any person obtaining a copy of the Unicode data files and any
associated documentation (the "Data Files") or Unicode software and any associated documentation (the "Software") to
deal in the Data Files or Software without restriction, including without limitation the rights to use, copy, modify,
merge, publish, distribute, and/or sell copies of the Data Files or Software, and to permit persons to whom the Data
Files or Software are furnished to do so, provided that either (a) this copyright and permission notice appear with all
copies of the Data Files or Software, or (b) this copyright and permission notice appear in associated Documentation.

THE DATA FILES AND SOFTWARE ARE PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT OF THIRD PARTY RIGHTS.
IN NO EVENT SHALL THE COPYRIGHT HOLDER OR HOLDERS INCLUDED IN THIS NOTICE BE LIABLE FOR ANY CLAIM, OR ANY SPECIAL
INDIRECT OR CONSEQUENTIAL DAMAGES, OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF
THE DATA FILES OR SOFTWARE.

Except as contained in this notice, the name of a copyright holder shall not be used in advertising or otherwise to
promote the sale, use or other dealings in these Data Files or Software without prior written authorization of the
copyright holder.
```

### Abseil e cpu_features

Apache-2.0 («Copyright The Abseil Authors»; «Copyright 2017 Google LLC»): il testo è
https://www.apache.org/licenses/LICENSE-2.0, e nessuna delle due ha un file `NOTICE`.

### LLVM libc++, libc++abi e libunwind

Apache-2.0 WITH LLVM-exception: l'eccezione toglie l'obbligo dell'avviso quando il codice arriva compilato dentro un
binario. Sono nei crediti per completezza. Il testo: https://llvm.org/LICENSE.txt
