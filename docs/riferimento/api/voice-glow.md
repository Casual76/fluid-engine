<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/voice-glow.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · Luce della voce e testo dal vivo (FluidVoiceGlow, FluidLiveDictationText)

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ui/ui/fluid/FluidLiveDictationText.kt`

- `@Composable fun FluidLiveDictationText(text: String, haloColor: Color, onCommit: () -> Unit, modifier: Modifier = Modifier, latestWord: TextRange? = FluidLiveDictation.latestWord(text), colors: FluidLiveDictationColors = FluidLiveDictationDefaults.colors(), style: TextStyle = FluidLiveDictationDefaults.textStyle(), enabled: Boolean = true, reducedMotion: Boolean = false, commitLabel: String = stringResource(R.string.fluid_live_dictation_co…, processing: Boolean = false, processingLabel: String = stringResource(R.string.fluid_live_dictation_pr…)` — K-14 · Il testo dal vivo della dettatura: le parole che il riconoscitore sta sentendo, grandi, **senza fondo**, sopra la luce della voce. Toccarle vuol dire «inserisci così com'è» ([onCommit]): niente dettatura avanzata, niente attesa.
- `@Composable fun FluidLiveDictationText(text: String, haloColor: Color, onCommit: () -> Unit, modifier: Modifier = Modifier, latestWord: TextRange? = FluidLiveDictation.latestWord(text), colors: FluidLiveDictationColors = FluidLiveDictationDefaults.colors(), style: TextStyle = FluidLiveDictationDefaults.textStyle(), enabled: Boolean = true, reducedMotion: Boolean = false, commitLabel: String = stringResource(R.string.fluid_live_dictation_co…)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.** — La firma della R38, senza `processing` e `processingLabel` (R39, K-16): mantenuta per la compatibilità binaria.
- `data class FluidLiveDictationColors(val ink: Color, val accent: Color, val press: Color)` — I colori del testo dal vivo. L'alone ha il suo parametro, `haloColor`, perché viene dal foglio dell'app.
- `object FluidLiveDictationDefaults` — Le misure del testo dal vivo, tutte da `design/T15/NOTE.md` della tastiera tranne dove è scritto.
  - `val TextSize` — Le parole sono grandi: 24 sp (D-113), quindi vale la soglia del testo grande, 3:1.
  - `val LineHeight` — L'interlinea: scelta dell'engine, 1,25 volte la misura, come i titoli di [fluidTypography].
  - `const val MaxLines: Int` — Le righe in vista: le ultime quattro.
  - `val TouchMargin` — Il margine dell'area che si tocca attorno alle righe.
  - `val HaloStroke` — Il contorno del colore del foglio sotto le lettere (centrato sul bordo delle lettere, come `-webkit-text-stroke`).
  - `val HaloShadows: List<Dp>` — Le tre ombre del colore del foglio, con il raggio di sfocatura **del prototipo** (CSS `text-shadow`, dove il raggio è il doppio della deviazione standard). Sul disegno diventano raggi di Android con [shadowRadius].
  - `const val LatestWordMillis: Int` — Quanto resta colorata la parola appena detta, ritorno compreso.
  - `const val LatestWordFadeMillis: Int` — Gli ultimi millisecondi di [LatestWordMillis], in cui il colore torna quello delle altre (scelta dell'engine).
  - `const val RiseMillis: Int` — La salita delle righe quando ne arriva una nuova (scelta dell'engine: la curva che rallenta, senza rimbalzo).
  - `const val PressScale: Float` — Le parole sotto il dito: al 97 %, verso il dito.
  - `const val PressScaleMillis: Int` — Quanto ci mettono le parole a stringersi sotto il dito: 100 ms.
  - `val PressDiameter` — L'alone sotto il dito: largo 180 dp.
  - `const val PressGrowMillis: Int` — Quanto ci mette a crescere l'alone sotto il dito: 280 ms.
  - `const val PressReleaseMillis: Int` — L'uscita dell'alone sotto il dito al rilascio (scelta dell'engine).
  - `const val PressAlphaLight: Float` — L'opacità dell'alone sotto il dito nel tema chiaro (inchiostro scuro): 14 %.
  - `const val PressAlphaDark: Float` — L'opacità dell'alone sotto il dito nel tema scuro (inchiostro chiaro): 18 %.
  - `const val ShineMillis: Int` — R39 (K-16) · Quanto ci mette la lucentezza di `processing` ad attraversare le parole, da un bordo all'altro (scelta dell'engine: un passaggio calmo, più lento della parola nuova). Segue la scala delle animazioni del sistema.
  - `const val ShinePauseMillis: Int` — R39 (K-16) · La pausa fra un passaggio della lucentezza e il successivo: in pausa nessun fotogramma.
  - `@Composable fun textStyle(): TextStyle` — Lo stile di serie: la famiglia dei titoli del tema a 24 sp, seminero (scelta dell'engine: il prototipo non dice il peso; il seminero tiene le lettere piene sopra la luce senza diventare un titolo).
  - `@Composable fun colors(ink: Color = MaterialTheme.colorScheme.onSurface, accent: Color = MaterialTheme.colorScheme.primary, press: Color = pressColor(ink)): FluidLiveDictationColors` — I colori di serie dal tema: le parole in `onSurface`, la parola nuova in `primary`, la pressione nell'inchiostro al 14 % (o al 18 % se l'inchiostro è chiaro, cioè nel tema scuro). PampAI passa i colori del suo aspetto.
  - `fun pressColor(ink: Color): Color` — L'inchiostro al 14 % se è scuro (tema chiaro), al 18 % se è chiaro (tema scuro).
  - `fun shadowRadius(cssBlurPx: Float): Float` — Il raggio di `Paint.setShadowLayer` (px) che dà la stessa sfocatura di un `text-shadow` CSS di [cssBlurPx]. Il CSS usa una gaussiana con deviazione standard metà del raggio; Android (Skia, HWUI) la ricava dal raggio come `0,57735 × r + 0,5`. Senza questa conversione le ombre sarebbero più larghe di circa un sesto, e più deboli vicino alle lettere, dove servono.
  - `fun accentWeight(progress: Float): Float` — Quanto è colorata la parola nuova, da 1 a 0, a una frazione [progress] di [LatestWordMillis]: piena fino a 700 ms, poi torna lineare negli ultimi [LatestWordFadeMillis].
- `object FluidLiveDictation` — Gli aiuti puri del testo dal vivo: senza Compose attorno, e provati in `FluidLiveDictationTextTest`.
  - `fun latestWord(text: String): TextRange?` — L'ultima parola di [text], senza la punteggiatura attorno: lettere e cifre Unicode (compresi segni combinanti attaccati e code point fuori dal BMP), con l'apostrofo e il trattino quando stanno fra due lettere («dell'acqua», «Emilia-Romagna»). `null` se non ce n'è.
  - `fun wordsBefore(text: String, index: Int): Int` — Quante parole stanno prima di [index]: l'identità della parola nuova insieme al suo testo.
  - `fun join(final: String, partial: String): String` — Il testo finale e il parziale del riconoscitore, uniti con uno spazio solo.
- `object FluidLiveDictationDiagnostics` — I contatori delle prove del testo dal vivo: **non sono API per le app**, come [FluidSettledSemanticsDiagnostics]. [layouts] conta le misure del testo, [recordings] le registrazioni dei livelli delle parole (alone, inchiostro e parola nuova), [haloRecordings] quelle del solo alone, [draws] i disegni del componente e [drawNanos] il loro tempo sul filo principale.
  - `var layouts: Long`
  - `var recordings: Long`
  - `var haloRecordings: Long`
  - `var draws: Long`
  - `var drawNanos: Long`
  - `fun reset()`

## `engine-ui/ui/fluid/FluidVoiceGlow.kt`

- `@Composable fun FluidVoiceGlow(level: () -> Float, modifier: Modifier = Modifier, active: Boolean = true, processing: Boolean = false, paused: Boolean = false, style: FluidVoiceGlowStyle = FluidVoiceGlowStyle(), darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() <…, reducedMotion: Boolean = false, content: @Composable BoxScope.() -> Unit)` — Luce sul bordo inferiore del contenuto. [level] è un'ampiezza normalizzata fra 0 e 1, letta sul thread principale a ogni fotogramma di ascolto. Non acquisisce audio.
- `@Composable fun FluidVoiceGlow(level: Float, modifier: Modifier = Modifier, active: Boolean = true, processing: Boolean = false, paused: Boolean = false, style: FluidVoiceGlowStyle = FluidVoiceGlowStyle(), darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() <…, reducedMotion: Boolean = false, content: @Composable BoxScope.() -> Unit)` — Livello già disponibile in composizione. Per un misuratore continuo preferire la lambda.
- `class FluidVoiceGlowBrush internal constructor()` — K-12 e P-78 · La stessa luce come pennello, per chi disegna in un `DrawScope` suo e non può avvolgere il contenuto: l'alone del campo di un composer (`FluidComposerHalo`), che la barra chiama con la sagoma del vetro dov'è adesso. Moto, misure, AGSL e ripiego sono quelli di [FluidVoiceGlow]; cambia solo chi decide dove disegnare.
  - `fun draw(scope: DrawScope, bounds: RoundRect)` — Disegna la luce dentro [bounds], in px dello `scope`, dal bordo basso. La maschera segue il raggio dell'angolo in alto a sinistra: una capsula, un campo su più righe che cresce. Va chiamata dal disegno, mai in composizione.
- `@Composable fun rememberFluidVoiceGlowBrush(level: () -> Float, active: Boolean = true, processing: Boolean = false, paused: Boolean = false, style: FluidVoiceGlowStyle = FluidVoiceGlowStyle(), darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() <…, reducedMotion: Boolean = false): FluidVoiceGlowBrush` — Il pennello di [FluidVoiceGlowBrush], con gli stessi parametri e gli stessi valori di serie di [FluidVoiceGlow]. [level] si legge solo nell'orologio, mai in composizione. Spento e finita l'uscita, pennello, lettore e orologio spariscono come nella luce composta.

## `engine-ui/ui/fluid/FluidVoiceGlowStyle.kt`

- `enum class FluidVoiceGlowPreset` — Proporzioni per un campo largo circa 350 dp, una capsula da 150 × 44 dp o il fondo di uno schermo.
- `enum class FluidVoiceGlowLook` — Luce continua oppure celle a retino ordinato.
- `enum class FluidVoiceGlowPalette` — Ciascuna palette ha sette tinte per tema. Mono esclude anche la rotazione della tinta.
- `data class FluidVoiceGlowColors(val center: Color = Color.Unspecified, val left: Color = Color.Unspecified, val right: Color = Color.Unspecified, val outerLeft: Color = Color.Unspecified, val outerRight: Color = Color.Unspecified, val farLeft: Color = Color.Unspecified, val farRight: Color = Color.Unspecified, val core: Color = Color.Unspecified, val above: Color = Color.Unspecified, val mid: Color = Color.Unspecified, val below: Color = Color.Unspecified)` — I colori non specificati vengono dalla palette. Le coppie partono dal centro e si allargano verso i lati. [core] e le tre frange definiscono la cresta sopra i lobi. L'alfa di ogni tinta regola il suo contributo. I riflessi neutri della luce continua restano autonomi.
- `data class FluidVoiceGlowStyle(val preset: FluidVoiceGlowPreset = FluidVoiceGlowPreset.Field, val palette: FluidVoiceGlowPalette = FluidVoiceGlowPalette.Colorful, val colors: FluidVoiceGlowColors = FluidVoiceGlowColors(), val look: FluidVoiceGlowLook = FluidVoiceGlowLook.Glow, val cornerRadius: Dp = Dp.Unspecified, val sensitivity: Float = 1f, val threshold: Float = .015f, val attackMillis: Int = 325, val releaseMillis: Int = 860, val idle: Float = .18f, val strength: Float? = null, val scale: Float = 1f, val reach: Float? = null, val spread: Float? = null, val flow: Float? = null, val bend: Float? = null, val staticColors: Boolean = false, val sweep: FluidVoiceGlowSweep? = null)` — [sensitivity] moltiplica l'ingresso normalizzato prima di [threshold]. Attacco e rilascio sono costanti di tempo in ms. [idle] regola il respiro nel silenzio, [strength] l'opacità. [scale] moltiplica le misure del preset. [reach] e [spread] regolano crescita e apertura, [flow] la deriva in dp/s (anche negativa) e [bend] il sollevamento in dp prima della scala. I parametri nulli seguono taglia e tema.
  - `fun copy(preset: FluidVoiceGlowPreset = this.preset, palette: FluidVoiceGlowPalette = this.palette, colors: FluidVoiceGlowColors = this.colors, look: FluidVoiceGlowLook = this.look, cornerRadius: Dp = this.cornerRadius, sensitivity: Float = this.sensitivity, threshold: Float = this.threshold, attackMillis: Int = this.attackMillis, releaseMillis: Int = this.releaseMillis, idle: Float = this.idle, strength: Float? = this.strength, scale: Float = this.scale, reach: Float? = this.reach, spread: Float? = this.spread, flow: Float? = this.flow, bend: Float? = this.bend, staticColors: Boolean = this.staticColors): FluidVoiceGlowStyle` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.** — Il `copy` senza [sweep], quello della 3.1.3: tiene il fascio di adesso. Mantenuto per la compatibilità binaria.
- `data class FluidVoiceGlowSweep(val gatherMillis: Int = 450, val cycleMillis: Int = 1800, val travel: Float = .78f, val heldLevel: Float = .62f)` — K-12 · Il fascio dell'elaborazione sul contratto `motion` dell'originale, come l'ha scritto il prototipo della Fluid Keyboard (D-109, T14.2). I colori si raccolgono in un fascio stretto in [gatherMillis], con una curva che rallenta alla fine; poi il fascio va da un lato all'altro, un giro completo in [cycleMillis], con lo scostamento `travel × sin(tempo)` e l'allungamento che vale 1 al centro e 0 ai lati.
