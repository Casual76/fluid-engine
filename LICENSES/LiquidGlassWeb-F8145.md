# Liquid Glass Web (studio principi Select liquido SDF e Badge vetro — F8.145 / F8.145b)

- **Progetto di riferimento (solo studio concettuale di dinamica e proporzioni):** `bilalgursen/liquid-glass` (`https://liquidglass.onemorethink.dev/docs`, `https://github.com/bilalgursen/liquid-glass`)
- **Licenza del riferimento:** MIT License
- **Cosa è stato studiato:** esclusivamente principi concettuali per il selettore a tendina in vetro liquido (`glass-select.tsx` / `glass-popup.tsx`, qui realizzato nativamente sul campo SDF AGSL `GlassBody8` di Fluid Engine con fusione/distacco smooth-minimum organici, micro-rimbalzo elastico e riaggancio in chiusura) e per il badge in stile goccia di vetro con bordo rifrangente pulito (`glass-badge.tsx`).
- **Nessun codice copiato:** l'implementazione in `FluidSelect.kt` e `FluidBadge.kt` è al 100% codice originale nativo Kotlin / Jetpack Compose / Fluid-physics (`GlassBody8`), rilasciato sotto licenza del Fluid Engine (GPL-3.0).

```text
MIT License (reference design & motion-curve study attribution)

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
