package dev.antigravity.fluidengine.ui.fluidphysics

import dev.antigravity.fluidengine.ui.fluid.rememberGelGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassUnclippedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import dev.antigravity.fluidengine.ui.glass.backdrop.deniedFill
import dev.antigravity.fluidengine.ui.glass.backdrop.Backdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.WindowedBackdropEffects
import dev.antigravity.fluidengine.ui.glass.field.glassTravelShadowReachDp
import dev.antigravity.fluidengine.ui.glass.field.GlassCostLevers
import dev.antigravity.fluidengine.ui.glass.field.GlassTravelCapture
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassOptics
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.clampGlassUnit
import dev.antigravity.fluidengine.ui.fluid.glassResolutionScale
import dev.antigravity.fluidengine.ui.fluid.glassRimRecipe
import dev.antigravity.fluidengine.ui.fluid.glassShadowColor
import dev.antigravity.fluidengine.ui.fluid.sanitized
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScope
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.LayerBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.drawBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.effects.blur
import dev.antigravity.fluidengine.ui.glass.backdrop.effects.colorControls
import dev.antigravity.fluidengine.ui.glass.backdrop.glassApiLevel
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import dev.antigravity.fluidengine.ui.glass.backdrop.isRuntimeShaderSupported
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.glass.backdrop.captureRegion
import dev.antigravity.fluidengine.ui.glass.backdrop.directWindowTrim
import dev.antigravity.fluidengine.ui.fluid.GlassInk
import dev.antigravity.fluidengine.ui.fluid.GlassAdaptiveState
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import dev.antigravity.fluidengine.ui.fluid.LocalGlassAdaptiveHost
import dev.antigravity.fluidengine.ui.fluid.fluidGlassTint
import dev.antigravity.fluidengine.ui.fluid.fluidLayerFromRest
import dev.antigravity.fluidengine.ui.fluid.glassTintLiquidMode
import dev.antigravity.fluidengine.ui.fluid.liquidVariant
import dev.antigravity.fluidengine.ui.fluid.rememberGlassAdaptiveState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassMaterialAccessibility
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.glassProbe
import dev.antigravity.fluidengine.ui.glass.field.glassProbeAvailable
import dev.antigravity.fluidengine.ui.glass.field.rememberGlassProbeState
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldHealth
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidOnDrawBackdrop
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidPanels
import dev.antigravity.fluidengine.ui.glass.field.GlassMenuProbeRegion
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidVariant
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmFamily
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmUp
import dev.antigravity.fluidengine.ui.glass.field.glassSamplesLiquidPanel
import dev.antigravity.fluidengine.ui.glass.interaction.GlowRecipe
import dev.antigravity.fluidengine.ui.glass.interaction.glassButtonGlowRecipe
import dev.antigravity.fluidengine.ui.fluid.LocalGlassSharedHost

/**
 * Un pannello di vetro la cui silhouette è quella di [state]: ferma quando lo stato riposa, viva
 * mentre viaggia — con la rifrazione che segue la forma, non un'istantanea di dov'era.
 *
 * **Dalla 4.0 il vetro è uno solo.** Al livello [FluidPhysicsTier.Full], dove il materiale nuovo può esistere
 * (Android 13, le sue sorgenti accettate, `LocalFluidGlassModel` non a `Classic`: vedi `resolvePhysicsGlass`), la
 * superficie si disegna con **lo stesso corpo e la stessa ricetta di `glassSurface`** (`ui/glass/field`): la
 * sagoma in viaggio, i pezzi di un gruppo, la goccia e le sagome libere sono lo stesso campo di una lastra ferma,
 * con il velo, il filo e il riflesso del profilo. In viaggio filo e riflesso li compone il corpo e seguono la
 * sagoma pixel per pixel, ponti compresi; a riposo una lastra ha i due disegni della luce di ogni altra lastra.
 * Il collo liquido fra due pezzi esiste **solo in viaggio**: a riposo due pezzi distinti sono separati del tutto.
 * Dove il materiale nuovo non può esistere vale, immutato, ciò che segue.
 *
 * Costruita su `drawBackdrop`, accanto a `glassSurface` e con la sua stessa grammatica (ruoli,
 * ottiche, tinte, qualità). **A riposo è una lastra** (3.0): una forma ferma si disegna con i numeri
 * di `glassSurface` per lo stesso ruolo, la stessa ottica e la stessa tinta — la stessa funzione per
 * sfocatura, lente, frangia e pressione ([physicsLensUniforms]), il bordo e l'ombra registrati con
 * la ricetta del renderer ([PhysicsRimRenderer], [PhysicsShadowLayers]). In viaggio gli stessi numeri
 * seguono la sagoma, quindi alla partenza e all'arrivo non c'è nessuno scalino. Quello che resta
 * diverso, e perché, è nel passaggio "Il pannello in movimento" di `docs/10-coerenza.md`.
 *
 * Tre cose la separano da `glassSurface`, e sono il motivo per cui esiste:
 *
 *  1. **Il clip del layer non insegue la sagoma.** Al tier [FluidPhysicsTier.Full] il layer resta
 *     ritagliato sul proprio rettangolo per tutta la vita della superficie, e la silhouette la
 *     scolpisce l'alpha dello shader — è ciò che rende un fotogramma di morph un aggiornamento di
 *     uniform invece di un re-clip. Lo shader della lente è quello di Kyant (lo stesso campo, la
 *     stessa banda, la stessa cupola, la stessa frangia) con in più la maschera.
 *  2. **Bordo e ombra li disegna lei, non il renderer.** Gli anelli del renderer vendored si
 *     ri-registrano solo alla ricomposizione e solo sulla taglia del nodo, quindi terrebbero in mano
 *     la fotografia della sagoma di partenza per tutto il viaggio. Qui a riposo si registrano una
 *     volta come li registra il renderer, e in viaggio seguono la sagoma senza mai rifare una
 *     maschera sfocata.
 *  3. **Il nodo può essere più grande della sagoma** (il palco del Playground, lo schermo intero
 *     del modale): tutta la geometria è nella forma, mai nella taglia del nodo.
 *
 * Il contenuto appoggiato sopra non viene MAI stirato dalla sagoma: passa da
 * [fluidPhysicsContent], che gli dà il contratto 1.8.x — layout alla taglia d'arrivo, dissolvenza,
 * zoom uniforme. La lezione del design rigettato, incorporata nell'API.
 */
@Composable
fun Modifier.fluidPhysicsSurface(
  state: FluidPhysicsState,
  backdrop: GlassBackdropState,
  tint: GlassTint,
  role: GlassRole = GlassRole.Floating,
  optics: GlassOptics = GlassDefaults.optics(role),
  /** null = il tetto del dispositivo. Una richiesta può solo scendere di livello, mai salire. */
  tier: FluidPhysicsTier? = null,
  intensity: () -> Float = { 1f },
  /**
   * Tinta di partenza opzionale: la pellicola scivola da questa a [tint] secondo [tintBlend]
   * (0 = tintFrom, 1 = tint), letto in fase di disegno. Esiste per le superfici che *diventano*
   * un'altra cosa — un tasto che si espande in un pannello non può cambiare pellicola in un
   * fotogramma solo: il colore è parte del viaggio.
   */
  tintFrom: GlassTint? = null,
  tintBlend: () -> Float = { 1f },
  /**
   * Ottica di partenza opzionale (3.0): il materiale scivola da questa a [optics] secondo
   * [opticsBlend] (0 = opticsFrom, 1 = optics), letto in fase di disegno — sfocatura, lente, cupola,
   * frangia, vividezza, bordo e ombra, tutti insieme ([lerpGlassOptics]). È il gemello di
   * [tintFrom]: un tasto che diventa un menu cambia vetro lungo il viaggio, non a metà strada.
   *
   * Il patto del padding regge per costruzione: la sfocatura non supera mai l'altezza della lente
   * che la copre, a nessun punto della miscela fra due ottiche di serie, quindi il margine della
   * cattura resta zero e fermo per tutto il viaggio. Chi passa ottiche scritte a mano deve tenerle
   * così ai due capi: in mezzo, la miscela lineare non lo rompe.
   */
  opticsFrom: GlassOptics? = null,
  opticsBlend: () -> Float = { 1f },
  sampleOnce: Boolean = false,
  /**
   * Come in `glassSurface` (2.8.0): se c'e', la superficie registra anche *se stessa* — materiale,
   * tinta, bordo — in quello stato, cosi' un'altra superficie la puo' rifrangere. Serve ai tasti
   * tondi dentro una capsula che si trasforma: senza, rifrangevano la pagina sotto la capsula, cioe'
   * un vetro che attraversa un altro vetro senza vederlo. Si abbina a `rememberCombinedGlassBackdrop`.
   * Al tier [FluidPhysicsTier.Lite] non si registra niente, come il ripiego di `glassSurface`. La
   * registrazione segue [intensity]; un alpha messo da fuori sul nodo no — e' la terza trappola del
   * vetro in movimento: chi campiona vedrebbe il materiale a forza piena.
   */
  exports: GlassBackdropState? = null,
  /**
   * La pressione di chi tocca questa superficie (3.0), guidata da un `fluidPressable(pressState = )`
   * posato sulla sagoma: la lente si approfondisce come quella di un tasto di vetro
   * (`1 + pressione * pressedDepthBoost` sullo spostamento) e sotto il dito si accende il bagliore
   * dei tasti di vetro (`glassButtonGlowRecipe`: velo 0,10, punto 0,15 largo il lato lungo),
   * ritagliato sulla sagoma. Il dito si legge nelle coordinate dell'elemento premuto, che si assume
   * posato sul riquadro della sagoma. Niente crescita: scalare il layer di un vetro è la prima
   * trappola, e una superficie che si trasforma cede, non si gonfia sotto il dito. Null: nessuna
   * risposta, come prima della 3.0.
   */
  pressState: FluidPressState? = null,
  /**
   * R40 · E1 · Quale vetro: [FluidGlass.Regular] di serie, il limpido ([FluidGlass.Clear], o [FluidGlass.clear] con lo
   * scurimento e la lente scelti dall'app), o nessuno ([FluidGlass.Identity]). È lo stesso materiale di
   * `Modifier.fluidGlass`, in viaggio come da fermo. Una tinta in [glass] prende il posto di [tint]; [tintFrom] resta la
   * partenza. La risposta al dito qui la dà [pressState]: `interactive()` da solo non basta. Dove il materiale nuovo non
   * può esistere (Android 12 e precedenti, il vetro di prima) il limpido è il vetro di serie, col ripiego di [tint].
   */
  glass: FluidGlass = FluidGlass.Regular,
  /**
   * R40 · E1 · L'inchiostro automatico: con [rememberFluidPhysicsInk] la superficie legge lo sfondo sotto la sagoma e le
   * scritte dentro [FluidPhysicsInkContent] passano da scure a chiare quando serve. Null (di serie): nessuna sonda.
   */
  ink: FluidPhysicsInk? = null,
): Modifier = fluidPhysicsSurfaceInked(
  state = state,
  backdrop = backdrop,
  tint = fluidGlassTint(glass, tint),
  role = role,
  optics = optics,
  tier = tier,
  intensity = if (glass.isIdentity) NoGlassIntensity else intensity,
  tintFrom = tintFrom,
  tintBlend = tintBlend,
  opticsFrom = opticsFrom,
  opticsBlend = opticsBlend,
  sampleOnce = sampleOnce,
  exports = exports,
  pressState = pressState,
  ink = ink?.glass,
  variant = glass.liquidVariant,
)

/** La firma di prima della R40 (E1), senza `glass` e `ink`: mantenuta per la compatibilita' binaria. */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun Modifier.fluidPhysicsSurface(
  state: FluidPhysicsState,
  backdrop: GlassBackdropState,
  tint: GlassTint,
  role: GlassRole = GlassRole.Floating,
  optics: GlassOptics = GlassDefaults.optics(role),
  tier: FluidPhysicsTier? = null,
  intensity: () -> Float = { 1f },
  tintFrom: GlassTint? = null,
  tintBlend: () -> Float = { 1f },
  opticsFrom: GlassOptics? = null,
  opticsBlend: () -> Float = { 1f },
  sampleOnce: Boolean = false,
  exports: GlassBackdropState? = null,
  pressState: FluidPressState? = null,
): Modifier = fluidPhysicsSurface(
  state = state,
  backdrop = backdrop,
  tint = tint,
  role = role,
  optics = optics,
  tier = tier,
  intensity = intensity,
  tintFrom = tintFrom,
  tintBlend = tintBlend,
  opticsFrom = opticsFrom,
  opticsBlend = opticsBlend,
  sampleOnce = sampleOnce,
  exports = exports,
  pressState = pressState,
  glass = FluidGlass.Regular,
  ink = null,
)

/** [FluidGlass.Identity]: il vetro non c'è. */
private val NoGlassIntensity: () -> Float = { 0f }

/**
 * [fluidPhysicsSurface] per i componenti dell'engine che possiedono il loro contenuto (4.0, F2.3b): i menu, il
 * pannello che nasce dal tasto, i fogli in viaggio. Col materiale nuovo e un [ink] la superficie porta la sonda
 * dello sfondo (sotto la **sagoma**, non sotto il palco: il nodo può essere grande quanto la finestra) e il suo
 * stato adattivo, e scurisce in continuo (un grande) o gira (un piccolo); il componente avvolge il contenuto in
 * `GlassInkContent` e ne moltiplica la dissolvenza per `ink.state?.inkAlpha()`. Senza [ink], è [fluidPhysicsSurface].
 */
@Composable
internal fun Modifier.fluidPhysicsSurfaceInked(
  state: FluidPhysicsState,
  backdrop: GlassBackdropState,
  tint: GlassTint,
  role: GlassRole = GlassRole.Floating,
  optics: GlassOptics = GlassDefaults.optics(role),
  tier: FluidPhysicsTier? = null,
  intensity: () -> Float = { 1f },
  tintFrom: GlassTint? = null,
  tintBlend: () -> Float = { 1f },
  opticsFrom: GlassOptics? = null,
  opticsBlend: () -> Float = { 1f },
  sampleOnce: Boolean = false,
  exports: GlassBackdropState? = null,
  pressState: FluidPressState? = null,
  /** Il patto dell'inchiostro (4.0, F2.3b): vedi [fluidPhysicsSurface] e `GlassInkContent`. */
  ink: GlassInk?,
  /**
   * [tintFrom] è la pellicola fissa del lato del tema di un grande a riposo, che cede alla ricetta adattiva quando il
   * grande scurisce (F2.3b, la finestra del pop-up): vedi `physicsLiquidRecipe(restingFilmYields)`.
   */
  restingFilmYields: Boolean = false,
  /** G1 (C-R2): lo stato adattivo da cui nasce (il tasto da cui parte un menu): vedi `GlassAdaptiveState.adopt`. */
  adoptFrom: GlassAdaptiveState? = null,
  /**
   * La variante del materiale nuovo (F3.2c): [GlassLiquidVariant.Clear] è il limpido della ricetta, lo stesso di una
   * lastra ferma; il vetro di prima non lo legge. Di serie [GlassLiquidVariant.Regular], al bit come prima.
   */
  variant: GlassLiquidVariant = GlassLiquidVariant.Regular,
  /**
   * Vero per un campo del palco del piano flottante (F3.10): la superficie porta il carattere del viaggio e la luce del
   * dito che il palco mette nella sua forma (`PhysicsPlaneShape`), e la cattura ha il margine del carattere al colmo. Lo
   * passa solo `FluidGlassContainer`; falso (di serie) per tutti gli altri, al bit come prima.
   */
  planeJourney: Boolean = false,
  fieldPressed: (() -> Boolean)? = null,
  menuSource: Rect? = null,
  limitMissingJourney: Boolean = menuSource != null,
  travelBounds: Rect? = null,
): Modifier {
  val resolved = remember(optics) { optics.sanitized() }
  val resolvedFrom = remember(opticsFrom) { opticsFrom?.sanitized() }
  val material = remember(resolved, resolvedFrom) { PhysicsMaterialSource(resolvedFrom, resolved) }
  // Il livello e, a `Full`, quale dei due materiali (4.0): il materiale nuovo dove può esistere, altrimenti il
  // vetro di prima com'era. Una tabella di verità pura: `resolvePhysicsGlass`.
  val requestedModel = LocalFluidGlassModel.current
  val glass = remember(tier, requestedModel) {
    resolvePhysicsGlass(
      sdk = glassApiLevel(),
      renderEffectSupported = isRenderEffectSupported(),
      runtimeShaderSupported = isRuntimeShaderSupported(),
      classicHealthy = FluidPhysicsShaderHealth::healthy,
      liquidHealthy = ::physicsLiquidShadersHealthy,
      requestedTier = tier,
      requestedModel = requestedModel,
    )
  }
  val resolvedTier = glass.tier
  state.maskInShader = resolvedTier == FluidPhysicsTier.Full
  state.drawnLiquid = glass.liquid
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  state.density = LocalDensity.current.density

  // Il vetro liquido (3.0): il corpo elastico si alimenta da qui, fotogramma per fotogramma finche' la
  // sagoma si muove o la gelatina dell'arrivo non si e' posata, e a riposo non chiede niente. Con le
  // animazioni ridotte (o [LocalFluidPhysicsLiquid] spento) non parte: niente oscillazioni, niente
  // collo, niente lente in moto.
  val liquidOn = !reducedMotion && LocalFluidPhysicsLiquid.current
  state.liquidAllowed = liquidOn
  state.dropEdgeTension = LocalFluidPhysicsDropTuning.current.edgeTension
  LaunchedEffect(state, liquidOn) {
    if (liquidOn) state.runLiquid()
  }

  if (resolvedTier == FluidPhysicsTier.Lite) {
    ink?.unbind()
    return this.physicsFallback(state, tint, intensity)
  }

  val currentIntensity by rememberUpdatedState(intensity)
  val currentTintBlend by rememberUpdatedState(tintBlend)
  val currentOpticsBlend by rememberUpdatedState(opticsBlend)
  val quality = LocalFluidGlassQuality.current
  val qualityFactor: () -> Float = remember(quality) { { quality?.level ?: 1f } }
  // Il cursore dell'utente (giro di correzione di F2): lo stesso che legge `glassSurface`, perché un menu che nasce da
  // un tasto parta dal vetro del tasto e si posi su quello della lastra ferma. Solo il materiale nuovo lo usa.
  val preference = LocalFluidGlassPreference.current
  val blurRadius = backdrop.blurRadius
  // Lo scope degli effetti può lavorare a risoluzione ridotta: ogni pixel di geometria va
  // riportato nel suo spazio, e il fattore è (larghezza dello scope / larghezza di layout).
  val layoutWidth = remember { mutableFloatStateOf(0f) }
  val shapeBlock: () -> Shape = remember(state) { { state.ensurePlan().shape } }
  val darkSide = GlassDefaults.isDarkSurface()

  state.liquidBody = glass.liquid
  if (glass.liquid) {
    val accessibility = rememberGlassMaterialAccessibility()
    // Il materiale nuovo (4.0, F1B.1): lo stesso corpo e la stessa ricetta di `glassSurface`, sulla sagoma del
    // motore. Niente pellicola dipinta, niente bordo, niente bagliore e (F1B.2) niente ombra a parte: sono nel
    // corpo e nella luce. L'ombra in corpo ha gli stessi due profili di caduta delle maschere a riposo, e si vede
    // fin dove arriva il nodo (il layer è ritagliato su di lui): i palchi grandi quanto la finestra la contengono, un
    // nodo stretto va allargato di `glassTravelShadowReachDp` (lo fa la barra fra le pagine).
    val gel = pressState?.let { rememberGelGeometry(it, reducedMotion, true) }
    val clip = remember(gel, shapeBlock, fieldPressed) {
      { if (gel?.active == true || fieldPressed?.invoke() == true) GlassUnclippedShape else shapeBlock() }
    }
    val screenDensity = LocalDensity.current.density
    val view = LocalView.current
    // La famiglia dei gruppi e della goccia si scalda quando una superficie che viaggia entra in scena.
    DisposableEffect(view) {
      GlassWarmUp.request(GlassWarmFamily.Group, view)
      onDispose {}
    }
    // R40 · E2: il programma a coppie, appena si vede un gruppo `restFused`. Il verdetto si chiede qui e non nel disegno:
    // la prima domanda compila la sorgente, e deve cadere prima del gesto che porta un terzo pezzo.
    val restFused = state.wantsPairs
    DisposableEffect(view, restFused) {
      if (restFused && GlassFieldHealth.usable(GlassShaderSources.BodyPairs8)) GlassWarmUp.request(GlassWarmFamily.RestFused, view)
      onDispose {}
    }
    val published = exports?.layerBackdrop
    if (published != null) {
      // Come una lastra `Liquid`: chi campiona questo materiale da un nodo fratello sta su questo pannello.
      DisposableEffect(published) {
        GlassLiquidPanels.publish(published)
        onDispose { GlassLiquidPanels.withdraw(published) }
      }
    }
    val currentBackdrop by rememberUpdatedState(backdrop.backdrop)
    // La sonda e il lato (F2.3b): solo per chi ha un contenuto che segue l'inchiostro ([ink]), e solo radice (non
    // dentro un vetro adattivo). Niente lettura della risposta «annidata» in composizione: la sagoma di un menu sta
    // sulla pagina, e la risposta resta agli effetti (vedi l'anello di F2.3 in `GlassLiquidSurface.nestedState`).
    val host = LocalGlassAdaptiveHost.current
    val currentHost by rememberUpdatedState(host)
    // F2.3c: un ospite sullo stesso fondale (la barra di una schermata) dà anche la misura.
    val currentShared by rememberUpdatedState(LocalGlassSharedHost.current)
    val probes = ink != null && host == null && glassProbeAvailable()
    val probe = rememberGlassProbeState(initialDark = darkSide)
    val adaptiveState = rememberGlassAdaptiveState(
      probe = probe,
      role = role,
      darkSide = darkSide,
      inkFollows = probes,
      flipAllowed = glassTintLiquidMode(tint) != GlassTintMode.Fixed,
      large = ink?.large ?: GlassLiquidProfile.Default.adaptive.darkensContinuously(role),
      adoptFrom = if (probes) adoptFrom else null,
      film = if (glassTintLiquidMode(tint) == GlassTintMode.Fixed) tint.overlay else Color.Unspecified,
    )
    if (ink != null) {
      if (probes) ink.bind(adaptiveState, darkSide) else ink.unbind()
    }
    val adaptive: ((GlassAdaptiveMaterial, Boolean) -> GlassAdaptiveMaterial?)? = if (ink == null) {
      null
    } else {
      remember(adaptiveState) {
        { out, nested ->
          val within = currentHost
          when {
            within != null && currentShared != null -> within.fill(out)
            within != null -> out.unmeasured().also { it.darkness = within.hostSide }
            nested -> null
            else -> adaptiveState.fill(out)
          }
        }
      }
    }
    // AD-6 · La geometria resta quella del piano. Cambia solo come la sonda distribuisce i punti nel menu.
    val menuProbe = probes && ink?.samplesMenu(role, darkSide, tint) == true &&
      backdrop.backdrop.layerSources.let { layers -> layers.isNotEmpty() && layers.all { it is LayerBackdrop } }
    adaptiveState.menuProbe = menuProbe
    val probedArea: () -> Rect? = remember(state, menuProbe) {
      if (menuProbe) GlassMenuProbeRegion { state.ensurePlan().bounds } else { { state.ensurePlan().bounds } }
    }
    val surface = remember(
      state, role, material, darkSide, screenDensity, quality, tint, tintFrom, pressState, reducedMotion, adaptive,
      restingFilmYields, preference, variant, planeJourney,
    ) {
      PhysicsLiquidSurface(
        state = state,
        role = role,
        material = material,
        darkSide = darkSide,
        screenDensity = screenDensity,
        tint = tint,
        tintFrom = tintFrom,
        pressState = pressState,
        glowWeight = if (reducedMotion) ReducedMotionGlow else 1f,
        profile = GlassLiquidProfile.Default,
        intensity = { currentIntensity() },
        tintBlend = { currentTintBlend() },
        opticsBlend = { currentOpticsBlend() },
        quality = { quality?.level ?: 1f },
        layoutWidth = { layoutWidth.floatValue },
        onPanel = { glassSamplesLiquidPanel(currentBackdrop, GlassLiquidPanels::isPublished) },
        adaptive = adaptive,
        restingFilmYields = restingFilmYields,
        preference = preference,
        variant = variant,
        planeJourney = planeJourney,
        accessibility = { accessibility.value },
        reducedMotion = reducedMotion,
      )
    }
    val travelling by remember(state, planeJourney) {
      derivedStateOf {
        planeJourney || state.isMorphing || state.progress.let { it != 0f && it != 1f }
      }
    }
    val capture = if (travelling && !reducedMotion && GlassCostLevers.travel) {
      val layer = rememberGraphicsLayer()
      remember(layer, surface) { GlassTravelCapture(layer, screenDensity, surface.effects) }
    } else null
    // La sorgente conserva i suoi lettori e la sua scomposizione. L'identità del modo forza una
    // prima registrazione anche se sampleOnce è acceso e i due rettangoli hanno la stessa taglia.
    val original = backdrop.backdrop
    val sampled = remember(original, capture) {
      if (capture == null) original else object : Backdrop by original {}
    }
    val finish = capture?.effects ?: surface.effects
    val useRoute = menuSource != null || state.useSampledDropFrame
    val windowed = if (limitMissingJourney || useRoute) {
      remember(state, menuSource, finish, surface, resolved, resolvedFrom, screenDensity, useRoute, limitMissingJourney) {
        val shadow = maxOf(glassTravelShadowReachDp(resolved), resolvedFrom?.let { glassTravelShadowReachDp(it) } ?: 0f)
        // Tre sigma per il Gaussian, spazio di lettura per lente/frangia e supporto esterno dell'ombra.
        val lens = maxOf(resolved.refractionAmount.value, resolvedFrom?.refractionAmount?.value ?: 0f)
        val opticsMargin = (shadow + 3f * surface.paddingDp + lens * 2f) * screenDensity + 2f
        WindowedBackdropEffects(screenDensity, unmeasuredRegion = if (limitMissingJourney) IntRect.Zero else null, resolveRegion = { size, scale ->
          journeyCaptureRegion(state.journeyOriginNow()?.frame, state.journeyTargetNow()?.frame, menuSource,
            opticsMargin, size, scale, useRoute, limitMissingJourney) { state.ensurePlan().bounds }
        }, build = finish)
      }
    } else if (role == GlassRole.Interactive) {
      // R39-AH · Il fondo serve solo entro la sagoma. Il margine di sfocatura si aggiunge
      // alla finestra come per il menu. Fuori resta solo l'ombra, disegnata senza texture.
      remember(surface, finish, state, screenDensity, travelBounds, travelling, pressState) {
        // Il piano ha già l'inviluppo della corsa. Il margine fisso si somma alla finestra
        // su entrambi i lati. Come nella lastra, la banda che rifrange verso l'interno
        // può occupare parte di quel margine senza spostare la sagoma né cambiare il blur.
        val inset = if (travelBounds == null) 0f else minOf(
          surface.paddingDp * screenDensity,
          resolved.refractionHeight.value * screenDensity,
          GlassLiquidProfile.Default.lens.band * travelBounds.minDimension,
        ).coerceAtLeast(0f)
        WindowedBackdropEffects(screenDensity, unmeasuredRegion = null, controlBounds = probedArea, resolveRegion = { extent, scale ->
          val bounds = state.ensurePlan().bounds
          // Il grappolo incorpora già crescita e deriva di ogni pezzo in fluidGlassPressedSlab.
          // Anche trascinando, includi i limiti reali senza estendere il filtro a tutto il nodo.
          // La pressione applicata invece al campo intero ha il gel fuori dai limiti del piano.
          if ((travelling && travelBounds == null) || pressState != null) null else {
            val window = travelBounds?.let {
              Rect(minOf(it.left, bounds.left), minOf(it.top, bounds.top),
                maxOf(it.right, bounds.right), maxOf(it.bottom, bounds.bottom))
            } ?: bounds
            val optical = window.inflate(2f - inset)
            val aligned = captureRegion(optical, extent, scale)
            // Una piccola deformazione può oltrepassare il piano senza cambiare la sua
            // griglia. Verifica tutto l'inviluppo vivo, anche per frazioni di pixel.
            if (capture == null || aligned == null || travelBounds == null) aligned else {
              // Una frazione di pixel può liberare e rioccupare l'ultima riga a ogni passo.
              // Se il taglio a destra resta valido, non ricreare la cattura per cambiare lato.
              val direct = capture.direct
              val trim = if (scale == 1f) directWindowTrim(
                aligned, optical, capture.padding.toInt(), preferColumns = direct && capture.columnGrid == aligned,
              ) else IntSize.Zero
              capture.canTrimWindow = trim != IntSize.Zero && (window == travelBounds ||
                captureRegion(travelBounds.inflate(2f - inset), extent, scale) == aligned)
              if (direct && capture.canTrimWindow) {
                capture.columnGrid = if (trim.width > 0) aligned else null
                aligned.copy(right = aligned.right - trim.width, bottom = aligned.bottom - trim.height)
              } else {
                capture.columnGrid = null
                aligned
              }
            }
          }
        }, build = finish)
      }
    } else finish
    return this
      .onSizeChanged { layoutWidth.floatValue = it.width.toFloat() }
      .glassProbe(backdrop.backdrop, probe, enabled = probes, region = probedArea)
      .drawBackdrop(
        backdrop = sampled,
        shape = clip,
        effects = windowed,
        highlight = null,
        shadow = null,
        innerShadow = null,
        exportedBackdrop = published,
        // La cattura apre sempre con un'operazione, perche' il corpo esista anche su un fondo che non ha niente
        // da dare: vedi `GlassLiquidOnDrawBackdrop`.
        onDrawBackdrop = capture?.capture ?: GlassLiquidOnDrawBackdrop,
        // Il nodo di finitura conserva la griglia del display. In viaggio solo il campione si riduce.
        backdropScale = PhysicsLiquidCaptureScale,
        sampleOnce = sampleOnce,
        backdropScaleFactor = if (capture == null) qualityFactor else FullPhysicsScale,
        onDrawLight = surface.onDrawLight,
      )
      .then(if (gel == null) Modifier else Modifier.graphicsLayer {
        val extent = size
        val bounds = state.ensurePlan().bounds
        val pose = gel.pose(bounds.width, bounds.height, density)
        fluidLayerFromRest() // M-216: dopo la sagoma, che passa dagli stati derivati del campo.
        if (extent.width > 0f && extent.height > 0f) transformOrigin = androidx.compose.ui.graphics.TransformOrigin(
          bounds.center.x / extent.width, bounds.center.y / extent.height)
        scaleX = pose.scaleX
        scaleY = pose.scaleY
        translationX = pose.drift.x
        translationY = pose.drift.y
      })
  }

  // Il vetro di prima non misura niente: il contenuto resta col suo inchiostro (F2.3b).
  ink?.unbind()

  // Giro di correzione unico di F1B (rilievo R13 del critico C): i due layer dell'ombra si creano qui, nel solo ramo
  // del vetro di prima che li usa; col materiale nuovo l'ombra e' nel corpo, e una superficie fisica Liquid (i palchi
  // dei menu compresi) non li crea piu'.
  // L'ombra del ruolo, disegnata da qui (3.0) e FUORI dal layer del vetro: sta prima di
  // `drawBackdrop` nella catena, quindi non la ritaglia il rettangolo del nodo e la sagoma la copre
  // con il proprio fondale. Colore del lato del tema, raggio dell'ottica dichiarata, peso del
  // materiale di adesso: a riposo e' quella di `glassSurface` di prima. Se il chiamante ne disegna gia' una
  // (`fluidPhysicsShadow`, il modale), questa tace. Solo per il vetro di prima: col materiale nuovo l'ombra e'
  // nel corpo (F1B.2), e questa non si monta.
  val shadowColor = glassShadowColor(darkSide)
  val shadowRadius = if (resolved.shadowRadius.value > 0f) resolved.shadowRadius else resolvedFrom?.shadowRadius ?: 0.dp
  val shadowFirst = rememberGraphicsLayer()
  val shadowSecond = rememberGraphicsLayer()
  val shadowLayers = remember(shadowFirst, shadowSecond) { PhysicsShadowLayers(shadowFirst, shadowSecond) }
  // M4 (scelta B di Alessio del 28/11 sera): l'ombra non segue la qualità, come quella di `glassSurface`.
  val shadow = remember(state, material, shadowLayers, shadowColor, shadowRadius) {
    Modifier.drawBehind {
      if (state.externalShadows > 0) return@drawBehind
      val amount = clampGlassUnit(currentIntensity())
      if (amount <= 0.001f) return@drawBehind
      val m = material.at(currentOpticsBlend())
      shadowLayers.draw(
        scope = this,
        state = state,
        radiusPx = shadowRadius.toPx(),
        color = shadowColor,
        alpha = m.optics.shadowAlpha * amount,
      )
    }
  }

  val scratch = remember(state) { PhysicsUniformScratch() }

  val effects: BackdropEffectScope.() -> Unit =
    remember(material, blurRadius, quality, state, resolvedTier, tint, tintFrom, pressState) {
      {
        val amount = clampGlassUnit(currentIntensity())
        if (amount > 0.001f) {
          // F7.18: il ripiego pieno della tinta e' anche il materiale di una cattura negata dal tetto del vetro.
          deniedFill(tint.fallback.copy(alpha = tint.fallback.alpha * amount))
          val q = qualityFactor()
          val full = resolvedTier == FluidPhysicsTier.Full
          // La lente in moto (3.0): mentre la sagoma viaggia il vetro si fa goccia — piu' rifrazione
          // al bordo, meno latte, un filo d'ingrandimento — e a riposo il peso e' zero esatto, quindi
          // il materiale e' quello dichiarato, la stessa istanza. Solo dove la lente c'e'.
          val motionLens = if (full) state.liquid.lens else 0f
          val m = liquidMaterial(material.at(currentOpticsBlend()), motionLens)
          if (m.optics.vibrancy != 1f) {
            colorControls(saturation = 1f + (m.optics.vibrancy - 1f) * amount)
          }
          val plan = if (full) state.ensurePlan() else null
          val factor = scopeFactor(size.width, layoutWidth.floatValue)
          // La taglia che conta e' quella della SAGOMA, non quella di `size`: lo scope di un morph e'
          // il layer che lo ospita, grande quanto lo schermo, e il tasto che diventa pannello ha
          // sempre la stessa "taglia" di schermo intero. `bounds` e' in pixel di layout; col fattore
          // dello scope diventa pixel di scope, gli stessi di `density`, quindi il rapporto e' dp veri.
          // Senza la lente (Balanced) la regola e' spenta: senza niente che copra il margine, un
          // raggio che cresce con la sagoma lo sposterebbe a ogni fotogramma del viaggio.
          //
          // I numeri sono quelli di `glassSurface`, dalla stessa funzione: sfocatura, altezza,
          // spostamento (con la pressione), cupola e frangia. A riposo la lastra e' quella; in
          // viaggio gli stessi numeri seguono la sagoma, e all'arrivo non c'e' scalino.
          val lens = physicsLensUniforms(
            material = m,
            baseBlurPx = blurRadius.toPx(),
            amount = amount,
            quality = q,
            minDimPx = plan?.let { it.bounds.minDimension * factor } ?: 0f,
            density = density,
            lensAvailable = full,
            press = pressState?.progress ?: 0f,
          )
          blur(lens.blurPx)

          if (plan != null) {
            val shaderTint = if (plan.tintInShader) {
              val overlay = blendedTint(tint, tintFrom, currentTintBlend())
              overlay.copy(alpha = overlay.alpha * amount)
            } else {
              Color.Transparent
            }
            if (plan.mode == PlanModePoly) {
              polyMorphLens(
                plan = plan,
                scopeFactor = factor,
                scratch = scratch,
                refractionHeightPx = lens.refractionHeightPx,
                refractionAmountPx = lens.refractionAmountPx,
                depthEffect = lens.depthEffect,
                tintInShader = shaderTint,
                chromaticAberration = lens.dispersion,
                magnify = liquidMagnify(motionLens),
              )
            } else {
              slabGroupMorphLens(
                plan = plan,
                scopeFactor = factor,
                scratch = scratch,
                refractionHeightPx = lens.refractionHeightPx,
                refractionAmountPx = lens.refractionAmountPx,
                depthEffect = lens.depthEffect,
                tintInShader = shaderTint,
                chromaticAberration = lens.dispersion,
                magnify = liquidMagnify(motionLens),
              )
            }
          }
        }
      }
    }

  val onDrawSurface: DrawScope.() -> Unit = remember(tint, tintFrom, state, resolvedTier) {
    {
      val amount = clampGlassUnit(currentIntensity())
      if (amount > 0.001f) {
        val plan = state.ensurePlan()
        val tintCarriedByShader = resolvedTier == FluidPhysicsTier.Full && plan.tintInShader
        if (!tintCarriedByShader) {
          val overlay = blendedTint(tint, tintFrom, currentTintBlend())
          drawPath(plan.silhouette, overlay.copy(alpha = overlay.alpha * amount))
        }
      }
    }
  }

  // Il bordo e' quello di `glassSurface`, non uno proprio: stessa ricetta per lato (chiaro e in `Plus`
  // sul lato scuro, scuro e in `SrcOver` sul chiaro: `glassRimRecipe`), stessa banda dentro la sagoma,
  // stesso profilo. A riposo e' registrato come lo registra il renderer; in viaggio e' la stessa banda
  // senza la sfocatura di mezza larghezza (vedi [PhysicsRimRenderer]).
  val rim = remember(darkSide) { glassRimRecipe(darkSide) }
  val rimLayer = rememberGraphicsLayer()
  val rimRenderer = remember(rimLayer) { PhysicsRimRenderer(rimLayer) }
  val onDrawFront: DrawScope.() -> Unit = remember(material, quality, state, rim, rimRenderer) {
    {
      // Il peso del bordo e' quello di `glassSurface`: l'alfa dell'ottica per intensita' e qualita',
      // e il renderer ci moltiplica sopra l'alfa del colore della ricetta (0,5 sul lato scuro, 0,28
      // sul chiaro).
      val amount = clampGlassUnit(currentIntensity()) * qualityFactor()
      val m = material.at(currentOpticsBlend())
      if (m.optics.highlightAlpha > 0f && amount > 0.001f) {
        rimRenderer.draw(
          scope = this,
          plan = state.ensurePlan(),
          restSlab = state.restSlabNow(),
          optics = m.optics,
          strength = m.optics.highlightAlpha * amount,
          rim = rim,
        )
      }
    }
  }

  // Il bagliore del dito, dentro il layer del vetro e sotto il contenuto, come quello di
  // `glassControlSurface`; fuori dal materiale pubblicato (`exports`), come il suo.
  val glowRecipe = remember { glassButtonGlowRecipe() }
  val glow = remember(state, pressState, reducedMotion, glowRecipe) {
    if (pressState == null) {
      Modifier
    } else {
      Modifier.drawWithContent {
        val amount = clampGlassUnit(currentIntensity())
        if (amount > 0.001f) {
          drawPhysicsGlow(
            plan = state.ensurePlan(),
            press = pressState,
            weight = amount * (if (reducedMotion) ReducedMotionGlow else 1f),
            recipe = glowRecipe,
          )
        }
        drawContent()
      }
    }
  }

  // La cattura si tara sul piu' nitido dei due capi: un tasto quasi trasparente letto alla
  // risoluzione di un pannello smerigliato mostrerebbe i pixel che la sfocatura del pannello copre.
  val backdropScale = maxOf(
    glassResolutionScale(blurRadius.value * resolved.blurScale) * resolved.backdropResolution,
    resolvedFrom?.let { glassResolutionScale(blurRadius.value * it.blurScale) * it.backdropResolution } ?: 0f,
  )

  return this
    .onSizeChanged { layoutWidth.floatValue = it.width.toFloat() }
    .then(shadow)
    .drawBackdrop(
      backdrop = backdrop.backdrop,
      shape = shapeBlock,
      effects = effects,
      highlight = null,
      shadow = null,
      innerShadow = null,
      exportedBackdrop = exports?.layerBackdrop,
      onDrawSurface = onDrawSurface,
      onDrawFront = onDrawFront,
      backdropScale = backdropScale,
      sampleOnce = sampleOnce,
      backdropScaleFactor = qualityFactor,
    )
    .then(glow)
}

/** Se manca un estremo, card e pannello leggono solo il supporto ottico della posa corrente. */
internal inline fun journeyCaptureRegion(
  from: Rect?, to: Rect?, source: Rect?, opticsMargin: Float, size: Size, scale: Float,
  useRoute: Boolean, limitMissingJourney: Boolean, liveBounds: () -> Rect,
): IntRect? {
  if (from == null || to == null || (limitMissingJourney && (from.isEmpty || to.isEmpty))) {
    if (!limitMissingJourney) return null
    val live = liveBounds()
    return if (live.isEmpty) IntRect.Zero else captureRegion(live.inflate(opticsMargin), size, scale, explicit = true)
  }
  if (!useRoute) return null
  val ends = from.enclosing(to).let { if (source == null) it else it.enclosing(source) }
  // La riserva comprende l'oltrepasso e la sagoma viva nei ritorni interrotti.
  val route = ends.inflate(ends.maxDimension * 0.20f).enclosing(liveBounds()).inflate(opticsMargin)
  return captureRegion(route, size, scale)
}

private fun Rect.enclosing(other: Rect) = Rect(
  minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom),
)

/** La pellicola di adesso: [tint], o la miscela da [tintFrom] secondo [blend]. */
private fun blendedTint(tint: GlassTint, tintFrom: GlassTint?, blend: Float): Color =
  if (tintFrom == null) {
    tint.overlay
  } else {
    androidx.compose.ui.graphics.lerp(tintFrom.overlay, tint.overlay, clampGlassUnit(blend))
  }

/** Il peso del bagliore con le animazioni ridotte: quello di `glassControlSurface`. */
private const val ReducedMotionGlow = 0.4f

private val FullPhysicsScale: () -> Float = { 1f }

/** Risoluzione della finitura ottica (filo, riflessi e contorno). Il campione di viaggio ha scala propria. */
internal const val PhysicsLiquidCaptureScale: Float = 1f

/**
 * Le fermate del punto luce del bagliore: la campana dello shader di `GlassTouchHighlight`
 * (`smoothstep(raggio, raggio * core, distanza)`), campionata in [GlowStops] tratti di un gradiente
 * radiale. Piena fino a `core` del raggio, poi scende col profilo della smoothstep a zero sul bordo.
 * Un gradiente e non lo shader: funziona anche sotto API 33, dove il bagliore di un tasto ripiega
 * su una lavata piatta.
 */
internal fun physicsGlowStops(recipe: GlowRecipe, glow: Float): Array<Pair<Float, Color>> {
  val core = recipe.core.coerceIn(0f, 0.999f)
  return Array(GlowStops + 1) { i ->
    val f = i / GlowStops.toFloat()
    val intensity = if (f <= core) {
      1f
    } else {
      val t = ((1f - f) / (1f - core)).coerceIn(0f, 1f)
      t * t * (3f - 2f * t)
    }
    f to recipe.tone.copy(alpha = (recipe.spot * glow * intensity).coerceIn(0f, 1f))
  }
}

private const val GlowStops = 8

/**
 * Il bagliore sotto il dito, sulla sagoma di adesso: il velo su tutta la faccia e il punto che segue
 * il dito, entrambi ritagliati dal path della silhouette (un `drawPath` con un pennello non esce dal
 * proprio path), nel modo di comporre della ricetta.
 */
private fun DrawScope.drawPhysicsGlow(
  plan: PhysicsRenderPlan,
  press: FluidPressState,
  weight: Float,
  recipe: GlowRecipe,
) {
  val glow = press.progress.coerceIn(0f, 1f) * weight.coerceIn(0f, 1f)
  if (glow <= 0f) return
  val bounds = plan.bounds
  if (bounds.minDimension <= 0f) return
  drawPath(
    path = plan.silhouette,
    color = recipe.tone.copy(alpha = (recipe.veil * glow).coerceIn(0f, 1f)),
    blendMode = recipe.blend,
  )
  val finger = press.glow
  val center = Offset(
    (bounds.left + finger.x).coerceIn(bounds.left, bounds.right),
    (bounds.top + finger.y).coerceIn(bounds.top, bounds.bottom),
  )
  val radius = if (recipe.radiusFromLongSide) bounds.maxDimension else bounds.minDimension * recipe.radiusScale
  if (radius <= 0f) return
  drawPath(
    path = plan.silhouette,
    brush = Brush.radialGradient(
      colorStops = physicsGlowStops(recipe, glow),
      center = center,
      radius = radius,
    ),
    blendMode = recipe.blend,
  )
}

/** Il ripiego sotto API 31: la tinta piena, ritagliata sul path che si trasforma. */
private fun Modifier.physicsFallback(
  state: FluidPhysicsState,
  tint: GlassTint,
  intensity: () -> Float,
): Modifier = this.drawWithContent {
  val amount = clampGlassUnit(intensity())
  if (amount > 0.001f) {
    val plan = state.ensurePlan()
    drawPath(plan.silhouette, tint.fallback.copy(alpha = tint.fallback.alpha * amount))
  }
  drawContent()
}

/** Da che lato del viaggio sta un contenuto. */
enum class FluidPhysicsContentRole { Outgoing, Incoming }

/**
 * Il contratto del contenuto durante un morph, impacchettato: il contenuto è misurato alla taglia
 * del proprio estremo e non viene mai stirato — solo dissolvenza e uno zoom uniforme di qualche
 * punto percentuale. È la lezione pagata dal design rigettato del 1.8.x ("una tendina tirata su un
 * cartello già scritto"): la sagoma si trasforma, la scritta mai.
 *
 * [FluidPhysicsContentRole.Outgoing] se ne va nella prima parte del viaggio;
 * [FluidPhysicsContentRole.Incoming] arriva nella seconda, così i due testi non sono mai leggibili
 * insieme.
 */
fun Modifier.fluidPhysicsContent(
  state: FluidPhysicsState,
  contentRole: FluidPhysicsContentRole = FluidPhysicsContentRole.Incoming,
): Modifier = graphicsLayer {
  val progress = state.progress.coerceIn(0f, 1f)
  when (contentRole) {
    FluidPhysicsContentRole.Outgoing -> {
      alpha = 1f - (progress / 0.35f).coerceIn(0f, 1f)
      val scale = 1f - 0.06f * progress
      scaleX = scale
      scaleY = scale
    }

    FluidPhysicsContentRole.Incoming -> {
      alpha = ((progress - 0.25f) / 0.5f).coerceIn(0f, 1f)
      // Il contenuto VIAGGIA con la superficie, non l'aspetta: e' posato sul frame d'arrivo, e
      // finche' il pannello e' altrove lo raggiunge — traslato sul centro corrente della
      // silhouette e scalato sulla taglia vera, non sull'orologio. Senza questo, il testo sta
      // fermo mentre il pannello gli cresce sotto: la "tendina tirata su un cartello gia'
      // scritto" del design rigettato, di nuovo. Con un gruppo in arrivo la traslazione si
      // spegne: due etichette trascinate verso il centro dell'unione andrebbero nel posto
      // sbagliato, e una fusione la raccontano gia' i pezzi.
      val targetFrame = state.form.frame
      // La sagoma del viaggio, non quella del corpo che oscilla: il testo non trema con la gelatina.
      val bounds = state.contentBoundsNow()
      if (state.form !is FluidForm.Group && targetFrame.minDimension > 0f && bounds.minDimension > 0f) {
        translationX = bounds.center.x - targetFrame.center.x
        translationY = bounds.center.y - targetFrame.center.y
        val scale = (bounds.minDimension / targetFrame.minDimension).coerceIn(0.72f, 1.12f)
        scaleX = scale
        scaleY = scale
      } else {
        val scale = 0.92f + 0.08f * progress
        scaleX = scale
        scaleY = scale
      }
    }
  }
}
