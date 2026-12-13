# ONNX Runtime e Cohere Transcribe 2 nano

Il modulo facoltativo `engine-ai-local` (R38 · P-38b) dipende, **come libreria binaria** (non come sorgente), da ONNX
Runtime per Android, e usa un modello che **non** sta nel repo: lo scarica l'app (PampAI), col consenso della persona.

## ONNX Runtime

- Progetto: **ONNX Runtime**, di Microsoft — https://github.com/microsoft/onnxruntime
- Artefatto: `com.microsoft.onnxruntime:onnxruntime-android:1.32.0` (Maven Central), fissato in `versions.gradle`
  (`engine.onnxruntime`); la versione della prova del nano sul Tab S9 (P-38a). L'AAR non porta dipendenze nel POM.
- Licenza: **MIT**
- Cosa porta nell'APK: `libonnxruntime.so` (36 307 784 byte in arm64-v8a, segmenti allineati a 16 kB; 25,8 MB
  armeabi-v7a, 43,3 MB x86, 45,0 MB x86_64), `libonnxruntime4j_jni.so` (0,1 MB per ABI) e le classi del pacchetto
  `ai.onnxruntime` (149 KB). AAR da 59 335 382 byte, SHA-256
  `8e8dbb412ed4939675a157702f0c1e3621b436a645af7f7244536ac20bfad628` (letto il 12/12/2026).
- Tolto: il `ContentProvider` di telemetria dell'AAR (`ai.onnxruntime.TelemetryInitializer`), dal manifesto del modulo.
- **Le note di terze parti.** L'AAR non porta né `LICENSE` né `ThirdPartyNotices.txt`, ma `libonnxruntime.so` contiene altre
  librerie (fra le altre protobuf, abseil, Eigen sotto MPL-2.0, flatbuffers, cpuinfo, XNNPACK e il client di telemetria
  1DS). L'app che include `engine-ai-local` riporta nei suoi crediti `ThirdPartyNotices.txt` del tag `v1.32.0`:
  https://github.com/microsoft/onnxruntime/blob/v1.32.0/ThirdPartyNotices.txt (e la licenza MIT:
  https://github.com/microsoft/onnxruntime/blob/v1.32.0/LICENSE).

## Cohere Transcribe 2 nano

- Modello: la conversione ONNX del nano (encoder a 8 bit con calcolo in fp32, decoder a 8 bit, lo spettrogramma, il
  tokenizer e il tokenizer dei tempi), 626 012 124 byte, dai pesi ufficiali di Cohere (Apache-2.0). Gli indirizzi a
  revisione fissata e le impronte stanno nel manifesto di PampAI.
- Licenza: **Apache License 2.0**, con la `NOTICE` di Cohere che il repo della conversione porta accanto ai file.
- Non si distribuisce con l'engine: l'app che lo scarica riporta il credito e la `NOTICE` nel suo elenco delle licenze.

Tutti e due sono compatibili con la GPL-3.0 dell'engine in questo verso. Un'app che include `engine-ai-local` aggiunge ONNX
Runtime (MIT) e il nano (Apache-2.0, con la `NOTICE`) ai suoi crediti.
