<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/voice-glow.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · Luce della voce (FluidVoiceGlow)

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ui/ui/fluid/FluidVoiceGlow.kt`

- `@Composable fun FluidVoiceGlow(level: () -> Float, modifier: Modifier = Modifier, active: Boolean = true, processing: Boolean = false, paused: Boolean = false, style: FluidVoiceGlowStyle = FluidVoiceGlowStyle(), darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() <…, reducedMotion: Boolean = false, content: @Composable BoxScope.() -> Unit)` — Luce sul bordo inferiore del contenuto. [level] è un'ampiezza normalizzata fra 0 e 1, letta sul thread principale a ogni fotogramma di ascolto. Non acquisisce audio.
- `@Composable fun FluidVoiceGlow(level: Float, modifier: Modifier = Modifier, active: Boolean = true, processing: Boolean = false, paused: Boolean = false, style: FluidVoiceGlowStyle = FluidVoiceGlowStyle(), darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() <…, reducedMotion: Boolean = false, content: @Composable BoxScope.() -> Unit)` — Livello già disponibile in composizione. Per un misuratore continuo preferire la lambda.

## `engine-ui/ui/fluid/FluidVoiceGlowStyle.kt`

- `enum class FluidVoiceGlowPreset` — Proporzioni per un campo largo circa 350 dp, una capsula da 150 × 44 dp o il fondo di uno schermo.
- `enum class FluidVoiceGlowLook` — Luce continua oppure celle a retino ordinato.
- `enum class FluidVoiceGlowPalette` — Ciascuna palette ha sette tinte per tema. Mono esclude anche la rotazione della tinta.
- `data class FluidVoiceGlowColors(val center: Color = Color.Unspecified, val left: Color = Color.Unspecified, val right: Color = Color.Unspecified, val outerLeft: Color = Color.Unspecified, val outerRight: Color = Color.Unspecified, val farLeft: Color = Color.Unspecified, val farRight: Color = Color.Unspecified, val core: Color = Color.Unspecified, val above: Color = Color.Unspecified, val mid: Color = Color.Unspecified, val below: Color = Color.Unspecified)` — I colori non specificati vengono dalla palette. Le coppie partono dal centro e si allargano verso i lati. [core] e le tre frange definiscono la cresta sopra i lobi. L'alfa di ogni tinta regola il suo contributo. I riflessi neutri della luce continua restano autonomi.
- `data class FluidVoiceGlowStyle(val preset: FluidVoiceGlowPreset = FluidVoiceGlowPreset.Field, val palette: FluidVoiceGlowPalette = FluidVoiceGlowPalette.Colorful, val colors: FluidVoiceGlowColors = FluidVoiceGlowColors(), val look: FluidVoiceGlowLook = FluidVoiceGlowLook.Glow, val cornerRadius: Dp = Dp.Unspecified, val sensitivity: Float = 1f, val threshold: Float = .015f, val attackMillis: Int = 325, val releaseMillis: Int = 860, val idle: Float = .18f, val strength: Float? = null, val scale: Float = 1f, val reach: Float? = null, val spread: Float? = null, val flow: Float? = null, val bend: Float? = null, val staticColors: Boolean = false)` — [sensitivity] moltiplica l'ingresso normalizzato prima di [threshold]. Attacco e rilascio sono costanti di tempo in ms. [idle] regola il respiro nel silenzio, [strength] l'opacità. [scale] moltiplica le misure del preset. [reach] e [spread] regolano crescita e apertura, [flow] la deriva in dp/s (anche negativa) e [bend] il sollevamento in dp prima della scala. I parametri nulli seguono taglia e tema.
