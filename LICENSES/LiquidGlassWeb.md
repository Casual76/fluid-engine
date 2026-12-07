# Liquid Glass (ispirazione curve e parametri fisici)

Nessun codice sorgente è stato copiato da questo progetto: tutte le implementazioni nel Fluid Engine (`FluidGlassTabs`,
`FluidSelectionMark`, `FluidCheckbox` e i relativi token di movimento in `FluidMotion`) sono scritte da zero in Kotlin,
Jetpack Compose e sul motore grafico dell'engine.

Questa nota riconosce l'ispirazione di design e i parametri fisici di riferimento (molle di corsa/trascinamento della lente
adattiva, rigonfiamento in viaggio e curva di disegno progressivo della spunta):

- Progetto: **liquid-glass**, di **Bilal Gursen** ([@bilalgursen](https://github.com/bilalgursen))
- Repository: https://github.com/bilalgursen/liquid-glass
- Licenza: **MIT**

## Parametri di riferimento usati come punto di partenza

| Dove sta da noi | Cosa è | Ispirazione |
|---|---|---|
| `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidGlassTabs.kt` | Selettore a Tab adattivo non a tutta larghezza con pillola/lente che anima posizione e larghezza | Comportamento e taratura elastica di `GlassTabs` / `GlassLens` (`ω = 14, ζ = 0.75` su tocco; `ω = 40, ζ = 0.999` su trascinamento; rigonfiamento in viaggio) |
| `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidSelectionMark.kt` | Segno di selezione e `FluidCheckbox` con pozzetto incassato, cappuccio di vetro calibrato e spunta a tratto progressivo | Curva critica di disegno della spunta (`ω = 18, ζ = 1.0`) e risposta di pressione (`ω = 16, ζ = 0.6`), ricalibrati in chiave sobria per Android / Fluid Engine |
| `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidMotion.kt` | Token `GlassTabsSlide`, `GlassTabsDrag`, `GlassTabsPress`, `CheckboxFill`, `CheckboxPress` | Conversione `k = ω²` dei parametri elastici nel vocabolario di movimento dell'engine |

## Il testo della licenza MIT del progetto di riferimento

```
MIT License

Copyright (c) Bilal Gursen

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
