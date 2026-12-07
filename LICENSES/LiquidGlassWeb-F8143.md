# Attribution Note · F8.143 (`FluidDropletActionButton`)

## Origin & License

All code introduced by F8.143 (`FluidDropletActionButton.kt`, the droplet overload in `FluidActionButton.kt`,
tests, and sample scenes) is an **original native Kotlin / Jetpack Compose + AGSL implementation** licensed under
**GPL-3.0**, built exclusively on Fluid Engine's own smooth-minimum glass field (`GlassBody8` / `FluidPhysicsState`
/ `PhysicsPlaneShape`), adaptive ink (`GlassInk`), and haptic/motion systems.

**Zero web/TypeScript/CSS/SVG code was copied.**

## Design & Motion Inspiration

The visual choreography (a detached side droplet at rest that merges fluidly into the pill during an async action,
holds a subtle single glass swell while a progressive checkmark draws on success, and separates cleanly on failure
or reset) and reference timing ratios (quick 250 ms label swap, ~480 ms progressive checkmark draw, soft elastic
droplet split spring) were studied for visual inspiration from:

- **Project:** `bilalgursen/liquid-glass` (`glass-action-button.tsx`, inspired in turn by `glimm.dev`)
- **License:** MIT License
- **Usage:** Visual study and motion/timing reference only; zero source code reproduced.
