# Libraries.dev · Voice Glow

Il riferimento di FluidVoiceGlow è [voice-glow 0.5.0 su npm](https://www.npmjs.com/package/voice-glow/v/0.5.0),
[commit 5dce62116d141d4d30b5ba52b9b2c98a565c8319](https://github.com/Jakubantalik/Libraries.dev/tree/5dce62116d141d4d30b5ba52b9b2c98a565c8319/packages/voice-glow)
di Jakub Antalik. [Dimostrazione pubblica](https://libraries.dev/voice).

L'implementazione Android in engine-ui è originale in Kotlin, Compose e AGSL. Riprende i parametri delle
palette, le proporzioni, i tempi e il modello di composizione pubblici di VoiceBeam, voiceDriver, presets,
styles, pixel e del port iOS VoiceGlowKit. Il moto laterale in elaborazione è implementato qui sul contratto
pubblico di VoiceMotion. Nessun pacchetto web, risorsa Pro, Studio o modello è incluso.

**R38 · K-12, P-78 e P-80.** Il fascio della dettatura di Aria (`FluidDictationGlow`, `FluidDictationGlowHalo` e
`FluidVoiceMeter` in engine-ai-ui, `FluidVoiceGlowBrush` in engine-ui) è stato confrontato con il
[commit 9194b0e215390773abbc753da506b35a081ad501](https://github.com/Jakubantalik/Libraries.dev/tree/9194b0e215390773abbc753da506b35a081ad501/packages/voice-glow):
la cartella `packages/voice-glow` ha lo stesso albero git del commit qui sopra (`8f0b18ec09f4d9937e0c270d4deb92c2c58dc84d`),
quindi stessa versione 0.5.0 e stessa licenza. `FluidVoiceMeter` riprende la finestra, il guadagno, la soglia e
l'inviluppo di `audio.ts`, `voiceDriver.ts` e `VoiceMeter.swift`. Anche qui nessun file è copiato: il codice è originale
in Kotlin e i file portati portano la nota MIT in testa.

L'avviso generico Libraries.dev in `FluidEngineLicenses` accompagna il
[testo MIT distribuito con engine-ui](../engine-ui/src/main/assets/fluid-engine/licenses/libraries-dev-MIT.txt).

[Licenza originale](https://github.com/Jakubantalik/Libraries.dev/blob/5dce62116d141d4d30b5ba52b9b2c98a565c8319/packages/voice-glow/LICENSE)

MIT License

Copyright (c) 2026 Jakub Antalik

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
