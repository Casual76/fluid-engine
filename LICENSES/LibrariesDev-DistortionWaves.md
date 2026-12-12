# Libraries.dev · Distortion Waves

[Distortion Waves](https://libraries.dev/waves), pacchetto [distortion-waves 0.1.0](https://www.npmjs.com/package/distortion-waves/v/0.1.0)
di Jakub Antalik, licenza MIT. Riferimento per il modello, il controllo e il disegno di FluidDistortionWave in engine-ui.

- [Sorgenti alla revisione 580ac1f0c9858edd579812fdea40d876217b27cb](https://github.com/Jakubantalik/Libraries.dev/tree/580ac1f0c9858edd579812fdea40d876217b27cb/packages/distortion-waves)
  in src/model.ts, src/controller.ts, src/renderer.ts e ports/ios/DistortionWavesKit (DistortionWaveShaders.metal).
- La taratura delle superfici chiare segue anche il modello pubblico successivo
  [model.ts](https://github.com/Jakubantalik/Libraries.dev/blob/9194b0e215390773abbc753da506b35a081ad501/packages/distortion-waves/src/model.ts)
  e la demo pubblica.

Implementazione autonoma in Kotlin, Jetpack Compose e AGSL. L'app non carica codice web o kit esterni.

Prima di distribuire Waves e Voice Glow verificare, nella build congiunta, la voce comune Libraries.dev
con autore e copyright di Jakub Antalik nell’elenco dei crediti e il testo MIT integrale negli asset del
pacchetto. Il ramo Waves non si pubblica autonomamente.

```text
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
```
