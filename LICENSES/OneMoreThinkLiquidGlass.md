# liquid-glass (onemorethink / bilalgursen) — riferimento di proporzioni e curve

Nessuna riga di codice web è stata copiata nel Fluid Engine: l'implementazione dei dialoghi in
`engine-ui` (`FluidAlertContent.kt`, `FluidSheet.kt`, `FluidMenuLayer.kt`, `FluidMotion.kt`) è
codice originale nativo in Kotlin / Jetpack Compose e Fluid-physics sotto licenza **GPL-3.0**.

Alcune proporzioni di layout e curve di riferimento del dialogo moderno (angoli concentrici
`14 + 24 = 38 dp`, respiro della testata `22–23 dp`, tasti a capsula `48 dp` separati di `10 dp`,
entrata `0.92 → 1.0` su molla `omega = 16, zeta = 0.6` e uscita `1.0 → 0.97` in `150 ms`) sono
ispirate allo studio di riferimento di `GlassDialog` in **bilalgursen/liquid-glass**:

- Progetto: **liquid-glass** (`https://liquidglass.onemorethink.dev/docs`)
- Repository: https://github.com/bilalgursen/liquid-glass
- Licenza: **MIT License**
- Nota: attribuzione di riferimento di design e parametri di moto; nessun sorgente copiato.
