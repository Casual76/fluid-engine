# PDFium e PdfiumAndroidKt

Il modulo facoltativo `engine-viewer-pdf` (F8.31, il PDF completo nei visori) porta, **come librerie binarie**, il motore
PDF PDFium, preso dagli archivi della release `chromium/8179` di bblanchon/pdfium-binaries che stanno nel repository, e il
suo collegamento JNI, preso dall'AAR Maven di PdfiumAndroidKt; e **in sorgente**, copiate senza cambiare le dichiarazioni
native, le poche classi Kotlin che quel collegamento registra.

| cosa | dove | licenza |
|---|---|---|
| PDFium (il motore PDF di Chromium) | `libpdfium.so` per arm64-v8a, armeabi-v7a, x86 e x86_64, dagli archivi `pdfium-android-{arm64,arm,x86,x64}.tgz` della release `chromium/8179` di https://github.com/bblanchon/pdfium-binaries (PDFium 160.0.8179.0, 23/11/2026), salvati intatti in `engine-viewer-pdf/pdfium/chromium-8179/`; `engine-viewer-pdf/pdfium.gradle` controlla l'impronta di ogni archivio e della libreria che ne estrae (F8.31b). Dentro ci sono altre librerie: sotto, «Le librerie dentro `libpdfium.so`» | BSD-3-Clause («Copyright 2014 The PDFium Authors») e Apache-2.0 (le parti di Foxit) |
| il collegamento JNI di PdfiumAndroidKt | `libpdfiumandroid.so`, dentro `io.legere:pdfiumandroid-core:2.0.3` (Maven Central, 26/07/2026), con l'impronta SHA-256 `f80b8d2166f226e0ed0a50b7014cea91e297952c5e0ac158f10ff62c74d7e318` dell'AAR. Intatto sulle due architetture a 64 bit; **cambiato** di un byte sulle due a 32 bit (sotto, «Il byte cambiato nel collegamento a 32 bit») | Apache-2.0 (© 2015 Bekket McClane, 2016 Bartosz Schiller, 2023–2026 John Gray) |
| le dichiarazioni native di PdfiumAndroidKt | `engine-viewer-pdf/src/main/kotlin/io/legere/pdfiumandroid/` (`NativeCore`, `NativeDocument`, `NativePage`, `NativeTextPage`, `NativePageLink`, `NativeFindResult`, `PdfiumNativeSourceBridge`, `PdfWriteCallback`, `PdfPasswordException`, `PdfiumSource`), dai sorgenti di `pdfiumandroid-core` e `pdfiumandroid-api` 2.0.3; ogni file tiene l'intestazione originale e una riga che dice cosa è cambiato (un registro con `android.util.Log` al posto del suo) | Apache-2.0 |

Sono licenze libere, compatibili con la GPL-3.0 dell'engine, e lo sono anche quelle delle librerie qui sotto (la FreeType
License è compatibile con la GPLv3, non con la GPLv2, nell'elenco della FSF): per questo modulo **non serve** il permesso
della sezione 7 (`Permesso-librerie-Google.md`). I testi: https://opensource.org/license/bsd-3-clause e
https://www.apache.org/licenses/LICENSE-2.0. Le librerie non sono state ricompilate: chi riceve l'APK trova i sorgenti di
PDFium in https://pdfium.googlesource.com/pdfium/ (il ramo `chromium/8179`, con le librerie del suo file `DEPS`) e quelli
del collegamento in https://github.com/johngray1965/PdfiumAndroidKt (il tag `2.0.3`).

Gli avvisi viaggiano con l'app nell'elenco dei crediti: un'app che include `engine-viewer-pdf` aggiunge `FluidPdfLicenses`
a `fluidLicensesSection(licences = …)`. Dalla review R6 W1 l'elenco nomina anche le librerie dentro `libpdfium.so`, e
`GalleryLicensesTest` (modulo `sample`) lo controlla.

MuPDF (AGPL-3.0) e le altre librerie PDF con la GPL o l'AGPL non sono usate.

## Il byte cambiato nel collegamento a 32 bit

Il collegamento JNI importa da `libpdfium.so` le 68 funzioni `FPDF*` che usa (tutte nella 8179, con le stesse firme
salvo due che non contano: `FPDFBitmap_FillRect` ora restituisce un `FPDF_BOOL`, che il collegamento ignora, e
`FPDF_SaveAsCopy` ha cambiato solo il nome di un parametro) e alcune funzioni della libreria C++ (`operator new` e
`delete`, `_Unwind_*`). Sulle due architetture a 32 bit fra queste c'è `operator delete(void*, size_t)` (`_ZdlPvj`), che
le build di bblanchon non esportano più dalla `chromium/7060` (marzo 2025; la `chromium/7009` sì): il linker di Android
lo cercherebbe all'apertura di `libpdfiumandroid.so` e la libreria non si caricherebbe.

Per questo `pdfium.gradle`, sulle due a 32 bit, accorcia il nome importato in `_ZdlPv`, `operator delete(void*)`, che la
8179 esporta: un byte nella tavola dei nomi dinamici (la «j» diventa lo zero che chiude il nome; armeabi-v7a all'offset
`0x5a94`, x86 a `0x5a08`). Va bene perché la versione con la misura chiama quella senza (lo standard C++ lo prevede), e
su ARM (AAPCS) e x86 (cdecl) la misura in più arriva in un registro o nella pila di chi chiama, e chi è chiamato la
ignora; la memoria la dà lo stesso `operator new` di `libpdfium.so`, come prima. È una modifica del file, segnata qui come
chiede la sezione 4 della Apache-2.0.

| architettura | SHA-256 di `libpdfiumandroid.so` nell'AAR | SHA-256 nell'APK |
|---|---|---|
| arm64-v8a | `40a596c80a0b829a781466fb64a84dfda526f24ff1d0f498eeaa943d86629589` | uguale |
| armeabi-v7a | `d5a5c5368915e386c55309c03b548bfb82382579438ecc9c0152041d4bdb8ccf` | `0343bccfe7499d21d9421104339a015e9d9db82f68f5bdae2410061bfc63e1e9` |
| x86 | `dc81d28d0ab316c7a91acf407e598a6b65a0d3dcdd0422faa71a87f98a1e145a` | `315a50728bbef6b8e6d8bfa5dc4efd1d93728242f437121df4c581afed48124d` |
| x86_64 | `c6d68b05a1a34b2070a259cd57efbfddd68915efbf2b77cc29e250105fa93c33` | uguale |

Prima di scrivere le librerie `pdfium.gradle` controlla anche che ogni simbolo che il collegamento prendeva dalla
`libpdfium.so` dell'AAR (80 sulle 32 bit, 81 sulle 64) ci sia nella nuova: un aggiornamento che ne toglie uno ferma la
build. Quando PdfiumAndroidKt pubblicherà una versione stabile con un PDFium recente (oggi anche la 3.0.4-alpha01 porta la
6322), il collegamento si prenderà da lì, intatto.

## Le librerie dentro `libpdfium.so`

PDFium compila dentro di sé, in modo statico, le librerie del suo `third_party`: chi distribuisce `libpdfium.so`
distribuisce anche loro, e i loro avvisi. Da dove viene la nostra copia (verificato il 30/11/2026):

- I quattro archivi sono quelli della release `chromium/8179` di https://github.com/bblanchon/pdfium-binaries, con la
  SHA-256 che la release pubblica per ognuno, la stessa dell'attestazione di provenienza (`pdfium-attestation.json`,
  SLSA, costruita dal flusso `build-all.yml` del progetto):

  | archivio | SHA-256 dell'archivio | SHA-256 di `lib/libpdfium.so` | byte |
  |---|---|---|---|
  | `pdfium-android-arm64.tgz` (arm64-v8a) | `e74f8d3deb968dcf7e09a15152f19393df932ffc4e519149e61e8e0ee15c9753` | `431b02bffe3a75aa931c235f4ce75aae0417ec46ec20a31903e1f04b842312fa` | 6.775.976 |
  | `pdfium-android-arm.tgz` (armeabi-v7a) | `e4270c933ba496681cde6274389b598d97383403acb75ec10fe8b8de1aa51007` | `34b4213922f4f547061f0ea0d7464aa1042a6972a058ac413969c94cc4ca3c11` | 4.485.248 |
  | `pdfium-android-x86.tgz` (x86) | `f5d2f7d245f1eec6579df9b86f1d9b3836fe9fa74e39ec904b4aa1681b60cc91` | `d911f936393cf07ba840571e6d637986e74d7522773fdcf151b2c96ab46bfc59` | 6.501.528 |
  | `pdfium-android-x64.tgz` (x86_64) | `fd7f3afdae094549e77b44a95e88ff00cb59e84ba5eb5fc79470ccf10c85ccf9` | `b1052355b845b329f9b675d1ddb340312c2cff0a076e68bdaa0094409d84c54c` | 7.107.792 |

- Quella build ha `pdf_enable_v8 = false`, `pdf_enable_xfa = false` e `pdf_use_partition_alloc = false`, senza Skia
  (`args.gn` della release): niente JavaScript, niente XFA. Il resto viene dalle impostazioni di serie di PDFium
  (`build_overrides/pdfium.gni` del ramo 8179): FreeType dentro, Brotli acceso nella build, Rust e Fontations spenti.
- Le librerie compilate dentro vengono dai `BUILD.gn` di PDFium al ramo `chromium/8179` (`core/fxcrt`, `core/fxge`,
  `core/fxcodec`, `third_party`); le versioni dal suo `DEPS` e dai `README.pdfium`/`README.chromium` di ogni libreria a
  quella revisione.
- La prova nel binario: le stringhe delle quattro librerie, uguali in tutte e quattro salvo dove è scritto. Le librerie
  che si includono solo come intestazioni o che non hanno messaggi non lasciano stringhe: per loro la prova è la build.

| libreria | versione (6322 → 8179) | la prova | licenza |
|---|---|---|---|
| FreeType | 2.13.2 → **2.15.0** (`VER-2-15-0-10`, revisione `2b01fa2d`) | le funzioni `FT_*` esportate (`FT_Init_FreeType`, `FT_Library_Version`); i moduli `truetype`, `psaux` | FreeType License (FTL) |
| OpenJPEG | 2.5.0 → **2.5.4** | «OpenJpeg only supports up to 31», i messaggi `opj_*` (`opj_jp2_apply_pclr`, `opj_t1_decode_cblk`) | BSD-2-Clause |
| libjpeg-turbo | 2.1.5.1 → **3.1.0** | le variabili delle estensioni SIMD: `JSIMD_FORCENEON` (ARM), `JSIMD_FORCESSE2` (x86), `JSIMD_NOHUFFENC` | IJG, BSD-3-Clause e Zlib |
| Little CMS | 2.15 → **2.19.1** | «cmsWhitePointFromTemp: invalid temp», «Couldn't link the profiles», «not an ICC profile, invalid signature» | MIT |
| zlib (la copia di Chromium) | 1.3.0.1 → **1.3.2.1-motley** | «1.3.2.1-motley», «incorrect header check», «invalid distance too far back» | Zlib |
| ICU (solo le proprietà dei caratteri, `icuuc`) | 73.1 → **78.2** | la build (`core/fxcrt` dipende da `//third_party/icu:icuuc`); nessuna stringa | Unicode-3.0 (e la licenza ICU per le parti più vecchie) |
| Abseil | revisione `2812af91` → `cf015c9b` | «../third_party/abseil-cpp/absl/container/internal/raw_hash_set.h», `absl::base_internal` | Apache-2.0 |
| cpu_features | 0.8.0 → **0.11.0** | **solo arm64-v8a e armeabi-v7a** (zlib la usa per riconoscere il processore ARM): `asimddp`, `vfpv3d16`, «CPU implementer», `/proc/cpuinfo`. In x86 e x86_64 non c'è | Apache-2.0 |
| Anti-Grain Geometry | 2.3 | la build: senza Skia (nessuna stringa di Skia nel binario) PDFium disegna con AGG (`core/fxge/agg`, `third_party:fx_agg`) | licenza di AGG 2.3 (permissiva) |
| LLVM libc++, libc++abi e libunwind, con llvm-libc | quelle di Chromium (libc++ 24, `std::__Cr`); in `libpdfiumandroid.so` quelle dell'NDK (`std::__ndk1`) | `NSt4__Cr…`, «../third_party/libc++abi/src/src/private_typeinfo.cpp», «libunwind: …», le funzioni `unw_*` esportate; llvm-libc dalla build (la libc++ di Chromium dipende da `//third_party/llvm-libc:llvm-libc-shared`) | Apache-2.0 WITH LLVM-exception |
| **Brotli** (solo il decodificatore), nuova | revisione `cfa184a9` | `BrotliDecode` e il dizionario statico di Brotli («market.highwaydone…»). Il filtro `/BrotliDecode` dei PDF 2.0 è compilato ma PDFium lo tiene spento se l'app non lo accende (`m_BrotliEnabled`), e il collegamento JNI non lo accende | MIT |
| **Highway**, nuova | **1.4.0** | «../third_party/highway/src/hwy/targets.cc» in x86 e x86_64; in ARM nessuna stringa, la build (`core/fxge` dipende da `//third_party/highway:libhwy`, la composizione delle immagini) | Apache-2.0 o BSD-3-Clause |
| **libyuv**, nuova | 1974 | la build (`pdf_use_libyuv`, di serie: `core/fxge/fx_libyuv_wrappers.cpp`, le conversioni RGB, alfa e specchio dei pixel); nessuna stringa | BSD-3-Clause, con la concessione dei brevetti (`PATENTS`) |
| **Dragonbox**, nuova | **1.1.3** | la build (`core/fxcrt` dipende da `//third_party/dragonbox`, da numero a testo); solo intestazioni, nessuna stringa | Apache-2.0 WITH LLVM-exception o BSL-1.0 |
| **fast_float**, nuova | **8.3.2** | la build (`core/fxcrt` dipende da `//third_party/fast_float`, da testo a numero); solo intestazioni, nessuna stringa | Apache-2.0, BSL-1.0 o MIT |

Nei caratteri di serie di PDFium (`core/fxge/fontdata/chromefontdata`) c'è anche la riga «Copyright (c) 1990-1994 Adobe
Systems Incorporated» dei due caratteri multiple master: sono file di PDFium e ne seguono la licenza.

**Nelle note ma non nel binario, e il contrario.** Il `LICENSE` e la cartella `licenses/` della release `chromium/8179`
elencano anche **libpng**, **HarfBuzz**, **simdutf** e **catapult**. In questa build libpng serve solo a XFA (spento);
HarfBuzz e simdutf non sono fra le dipendenze dei pezzi compilati (stanno nel `DEPS` per le parti spente, come V8, o per
gli strumenti), e catapult serve agli strumenti di prova. Nel binario non c'è nessuna loro stringa («libpng», `png_`,
«Not a PNG», `IDAT`, `hb_`, «harfbuzz», «simdutf», `trace_event`): per questo non sono nei crediti. Al contrario,
**Brotli** e **libyuv** sono compilati dentro ma le note della release non li nominano: nei crediti ci sono. Il `DEPS` e
i `BUILD.gn` del ramo 6322 non avevano nessuna delle cinque librerie nuove.

## Gli avvisi che le licenze chiedono

### FreeType

La FTL chiede, a chi distribuisce il binario, una frase nei crediti che dica che il software si basa in parte sul lavoro
del FreeType Team. La forma che chiede, con l'anno della versione (la 2.15.0 è del 12/10/2026):

```
Portions of this software are copyright © 2026 The FreeType Project (www.freetype.org). All rights reserved.
```

Sta nella riga di FreeType di `FluidPdfLicenses`. FreeType si può usare anche con la GPLv2: qui si usa la FTL. Il testo:
https://gitlab.freedesktop.org/freetype/freetype/-/blob/master/docs/FTL.TXT

### libjpeg-turbo

Chi distribuisce solo il binario scrive nei crediti (clausola 2 della licenza IJG):

```
This software is based in part on the work of the Independent JPEG Group.
```

Sta nella riga di libjpeg-turbo di `FluidPdfLicenses`. PDFium usa l'interfaccia libjpeg, non la TurboJPEG: il testo della
BSD-3-Clause («Copyright (C)2009-2024 D. R. Commander. Copyright (C)2015 Viktor Szathmáry.») non è obbligatorio. I testi:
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
Copyright (c) 1998-2026 Marti Maria Saguer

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
Copyright (C) 1995-2026 Jean-loup Gailly and Mark Adler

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

Dalla 74 ICU ha la licenza Unicode v3 (`Unicode-3.0`), che chiede l'avviso con le copie o nella documentazione; le parti
più vecchie di ICU (dalla 1.8.1 alla 57.1) hanno la licenza ICU, uguale nella sostanza, «Copyright (c) 1995-2016
International Business Machines Corporation and others». Il testo intero, con le licenze dei dati di terzi che ICU porta
(qui non servono: PDFium usa solo le proprietà dei caratteri di `icuuc`): `licenses/icu.txt` degli archivi in
`engine-viewer-pdf/pdfium/chromium-8179/`, o https://github.com/unicode-org/icu/blob/main/LICENSE

```
UNICODE LICENSE V3

COPYRIGHT AND PERMISSION NOTICE

Copyright © 2016-2025 Unicode, Inc.

NOTICE TO USER: Carefully read the following legal agreement. BY DOWNLOADING, INSTALLING, COPYING OR OTHERWISE USING
DATA FILES, AND/OR SOFTWARE, YOU UNEQUIVOCALLY ACCEPT, AND AGREE TO BE BOUND BY, ALL OF THE TERMS AND CONDITIONS OF THIS
AGREEMENT. IF YOU DO NOT AGREE, DO NOT DOWNLOAD, INSTALL, COPY, DISTRIBUTE OR USE THE DATA FILES OR SOFTWARE.

Permission is hereby granted, free of charge, to any person obtaining a copy of data files and any associated
documentation (the "Data Files") or software and any associated documentation (the "Software") to deal in the Data
Files or Software without restriction, including without limitation the rights to use, copy, modify, merge, publish,
distribute, and/or sell copies of the Data Files or Software, and to permit persons to whom the Data Files or Software
are furnished to do so, provided that either (a) this copyright and permission notice appear with all copies of the
Data Files or Software, or (b) this copyright and permission notice appear in associated Documentation.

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

### LLVM libc++, libc++abi e libunwind, con llvm-libc

Apache-2.0 WITH LLVM-exception: l'eccezione toglie l'obbligo dell'avviso quando il codice arriva compilato dentro un
binario. Sono nei crediti per completezza (llvm-libc, la parte che la libc++ di Chromium usa, è nella stessa riga). Il testo: https://llvm.org/LICENSE.txt

### Brotli

```
Copyright (c) 2009, 2010, 2013-2016 by the Brotli Authors.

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

### libyuv

La BSD-3-Clause chiede l'avviso intero con la distribuzione del binario. libyuv ha anche un file `PATENTS` («Additional
IP Rights Grant»): Google concede i suoi brevetti su libyuv a chi la usa, e la concessione cade per chi fa causa per
brevetti su libyuv. Non chiede avvisi. Il testo: https://chromium.googlesource.com/libyuv/libyuv/+/refs/heads/main/PATENTS

```
Copyright 2011 The LibYuv Project Authors. All rights reserved.

Redistribution and use in source and binary forms, with or without modification, are permitted provided that the
following conditions are met:

  * Redistributions of source code must retain the above copyright notice, this list of conditions and the following
    disclaimer.

  * Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the
    following disclaimer in the documentation and/or other materials provided with the distribution.

  * Neither the name of Google nor the names of its contributors may be used to endorse or promote products derived
    from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES,
INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

### Highway

Doppia licenza, Apache-2.0 o BSD-3-Clause («Copyright Google LLC»): qui si usa la Apache-2.0, il cui testo è
https://www.apache.org/licenses/LICENSE-2.0. Highway non ha un file `NOTICE`.

### Dragonbox e fast_float

Si includono solo come intestazioni. Dragonbox («Copyright 2020-2025 Junekey Jeon») ha la Apache-2.0 WITH
LLVM-exception o la BSL-1.0; fast_float («Copyright (c) 2021 The fast_float authors») la Apache-2.0, la BSL-1.0 o la
MIT. Qui si usano tutte e due con la BSL-1.0, che non chiede l'avviso quando il codice arriva compilato dentro un binario
(«unless such copies or derivative works are solely in the form of machine-executable object code generated by a source
language processor»): sono nei crediti per completezza. I testi: https://www.boost.org/LICENSE_1_0.txt,
https://github.com/jk-jeon/dragonbox e https://github.com/fastfloat/fast_float.
