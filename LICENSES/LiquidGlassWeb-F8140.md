# Liquid Glass Web (studio curve e tempi Popover `MORPH` — F8.140)

- **Progetto di riferimento (studio parametri/principi):** `bilalgursen/liquid-glass` (`https://liquidglass.onemorethink.dev/docs`, `https://github.com/bilalgursen/liquid-glass`)
- **Licenza del riferimento:** MIT License
- **Cosa è stato studiato:** esclusivamente principi di dinamica e tempistiche di riferimento per i popover ancorati in modalità `MORPH` / tempo `quick` (disaccoppiamento fra asse principale criticamente smorzato e asse trasversale sottosmorzato in ~250 ms in apertura; chiusura calma senza rimbalzo in ~200 ms con dissolvenza anticipata del contenuto in ~120 ms).
- **Nessun codice copiato:** l'implementazione in `FluidGlassModalPopover.kt` e `FluidGlassModalHost.kt` è al 100% codice originale nativo Kotlin / Jetpack Compose / Fluid-physics, rilasciato sotto licenza del Fluid Engine (GPL-3.0).

```text
MIT License (reference motion-curve study attribution)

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
