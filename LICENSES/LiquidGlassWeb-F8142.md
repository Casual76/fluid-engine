# Riferimento di studio · bilalgursen/liquid-glass (Ondata B · P6 · F8.142)

Questa nota documenta l'ispirazione di design e i parametri di curva/tempistica studiati nel pacchetto **F8.142** (`FluidTextField`, `FluidInputErrorPill`, `FluidExpandableSearch`, `FluidSearchField`).

- **Riferimento studiato:** `bilalgursen/liquid-glass` (`https://liquidglass.onemorethink.dev/docs`, componenti `glass-input` e `glass-search`), distribuito con licenza **MIT**.
- **Nessuna copia di codice:** l'implementazione nel Fluid Engine è **100% originale** e nativa in Kotlin / Jetpack Compose + campo SDF AGSL reale `GlassBody8` (`fluidPhysicsSurfaceInked` + `PhysicsPlaneShape`, GPL-3.0). Nessuna riga di TypeScript, React, WebGL o CSS è stata copiata o tradotta meccanicamente.
- **Parametri e principi di riferimento adattati:**
  - Scossa di errore del campo di testo: spostamento orizzontale `[0, -2, 2, -2, 2, 0] dp` in `200 ms` con `easeIn` per passo;
  - Dinamica della pillola d'errore: entrata dal basso (`+20 dp`, scala `0.90 → 1.0`, sfocatura in apertura) e uscita verso l'alto in sfocatura (`300 ms`);
  - Separazione/rifusione della goccia `×` sul campo di testo (`gap = 0.25 × diametro`, tetto `48 dp` al 200%);
  - Espansione verso il basso della barra di ricerca in un unico corpo di vetro continuo a tempo `quick` criticamente smorzato (apertura ~`250 ms`, `stiffness = 545, dampingRatio = 1.0`; chiusura ~`200 ms`, `stiffness = 841, dampingRatio = 1.0`).

---

Testo licenza MIT del riferimento di studio (solo per completezza di attribuzione sui parametri di design/curva):

```text
MIT License

Copyright (c) Bilal Gursen (bilalgursen/liquid-glass)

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
