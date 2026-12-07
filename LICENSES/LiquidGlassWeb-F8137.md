# Liquid Glass Web — design reference attribution (F8.137)

- **Reference studied (design & curve inspiration only)**: `liquid-glass` (MIT license) — `glass-button.tsx`, `glass-button-group.tsx`, `layout.md`
- **Code copied**: **NONE (0 lines)**. All Kotlin / Jetpack Compose code in F8.137 (`FluidGlassButtonGroup.kt`, `FluidGlassControls.kt`, `FluidFloatingCapsule.kt`, `FluidPress.kt`, `FluidInteractions.kt`, `GlassInteraction.kt`, `FluidGlassContentTransition.kt`) is 100% original implementation under Fluid Engine's license (GPL-3.0).
- **Design ideas studied**:
  - Concentric outer corner radius for vertical stacked button groups (`itemHeight / 2 + bodyPadding`), rendered natively via Fluid Engine's `ContinuousCornerShape`.
  - Single shared glass body for horizontal and vertical groups with half-height inner separators, nested group spacing without glass-on-glass, and crisp icon→word reveal and 250 ms quick content swaps.
  - Zero-lag touch feedback while preserving Fluid Engine's native elastic press physics (`FluidPressState` / `FluidGel`).
