# Attribuzione di ispirazione concettuale — F8.146 / F8.146b (`FluidSweep` e `FluidFullScreenConfirmation`)

L'implementazione di `FluidSweep`, `FluidSweepShader` e `FluidFullScreenConfirmation` in **Fluid Engine 4.0**
è **100% originale e nativa** in Kotlin / Jetpack Compose / AGSL (`RuntimeShader`) / `GlassBody8` (`fluidPhysicsSurfaceInked`) /
`FluidHaptics` (licenza **GPL-3.0**, Antigravity). **Nessuna riga di codice web, TypeScript, CSS o GLSL è stata copiata.**

Questa nota attribuisce per correttezza e trasparenza le fonti concettuali open source studiate per la direzione
estetica dell'onda luminosa/rifrattiva diffusa nata dal tasto premuto e delle conferme a tutto schermo:

- **Liquid Glass (web docs / design studies)** — `bilalgursen/liquid-glass` (licenza **MIT**, `glass-sweep.ts`,
  `glass-wave-model.ts`, `glass-wave-renderer.ts`): ispirazione concettuale per l'onda cromatica organica con
  rifrazione ampia sulla pagina accompagnata da un leggero lean elastico calibrato dal punto di partenza.
- **glimm** (licenza **MIT**): ispirazione concettuale per la diffusione atmosferica morbida, le frange prismatiche
  vellutate senza linee rigide e il ritmo compatto delle conferme.
- **Distortion Waves** (licenza **MIT**): ispirazione concettuale per la lente ottica ampia che piega dolcemente
  card, testi e controlli al passaggio dell'onda e per l'aura vitrea diffusa.

## File dell'engine coinvolti

| File | Contenuto originale nativo |
| --- | --- |
| `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/glass/field/FluidSweepShader.kt` | Shader AGSL nativo `FluidSweepWaveShaderString` (Android 13+, API 33+): banda gaussiana asimmetrica ampia (28–40% della diagonale), SDF della capsula del tasto premuto (`FromButton`), rifrazione ottica multi-campione a 5 tap incondizionati con dispersione prismatica morbida e lavaggio atmosferico |
| `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidSweep.kt` | API `FluidSweepOrigin` (incluso `FromButton`), `Modifier.fluidSweepOrigin`, `FluidSweepPalette`, `FluidSweepController` (`trigger`, `triggerFromButton`, `sweep`, `sweepFromButton`), `FluidSweepHost` (lean radiale organico dal tasto) e ripiego Canvas atmosferico diffuso |
| `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidFullScreenConfirmation.kt` | `FluidFullScreenConfirmation`, `FluidConfirmationPreset`, `FluidConfirmationState`, onda nata dal tasto premuto con messa a fuoco progressiva dello sfondo, medaglione in vero vetro liquido `GlassBody8` (`fluidPhysicsSurfaceInked`), glifi progressivi, aptica sincronizzata e accessibilità |

## Compatibilità di licenza

Le fonti studiate sono rilasciate sotto licenza **MIT**, pienamente compatibile con la **GNU General Public License
v3.0** del Fluid Engine. Poiché il codice è stato scritto integralmente da zero per Android/Compose/AGSL, nessuna
dipendenza binaria o sorgente esterna viene introdotta.
