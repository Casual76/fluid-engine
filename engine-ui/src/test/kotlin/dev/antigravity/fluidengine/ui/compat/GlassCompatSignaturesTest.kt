package dev.antigravity.fluidengine.ui.compat

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.action.*
import dev.antigravity.fluidengine.ui.fluidphysics.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * Le firme pubbliche del vetro come le scrivono oggi le app e l'orologio, per esteso (piano «iOS in Android»,
 * 3.11 e 4.4; F1A.8).
 *
 * Perche' esiste. La 4.0.0 mette un materiale nuovo **sotto** `glassSurface` e `glassControlSurface` senza
 * cambiare una firma: e' la condizione perche' un'app aggiorni l'engine senza toccare una riga. Le app compilano
 * l'engine dai sorgenti, quindi la prova e' la compilazione: se una di queste chiamate smette di compilare,
 * questo file non compila, e il test fallisce prima ancora di girare.
 *
 * Cosa c'e':
 *  - `glassSurface` (17 parametri) e `glassControlSurface` (10), per nome, per posizione e nelle forme che le
 *    app usano davvero (lette nei repository delle app di Alessio a novembre 2026);
 *  - `fluidPhysicsSurface` (14, e 16 dalla R40), le funzioni del fondale, i `CompositionLocal` del vetro;
 *  - `GlassOptics` a 14 argomenti nominati (com'e' scritto in `engine-wear`), a 17 nominati e a 17 posizionali;
 *  - `GlassTint` a tre argomenti, nominati e posizionali, la sua destrutturazione, e i costruttori della 4.0;
 *  - ogni funzione di `GlassDefaults`, con i suoi argomenti;
 *  - le chiamate di `engine-wear` ricopiate com'erano (questo modulo non vede l'orologio: le sue forme sono qui);
 *  - la `FluidContextAction` posizionale a **sette** argomenti, che dalla 4.0 (F5A.3) tiene viva un costruttore
 *    secondario con quella firma, ora che `subtitle`, `children` e `keepsMenuOpen` stanno prima di `onClick` (piano
 *    3.11); accanto, le forme nuove e cosa cambia della data class (`copy`, `componentN`, `equals`).
 *
 * Regole per chi lo tocca, come in `Compat307SourceTest`: gli import sono quelli di un'app (a stella sui pacchetti
 * pubblici); le funzioni @Composable non si eseguono, contano perche' compilano; i test qui sotto provano a quale
 * parametro arriva cio' che conta. Quando la 4.x aggiunge un parametro, la sua forma va **accanto** a queste,
 * non al posto.
 */

// --- glassSurface ------------------------------------------------------------------------------------

@Composable
internal fun GlassSurfaceCallsAsInThe3x(
  state: GlassBackdropState,
  exported: GlassBackdropState,
  tint: GlassTint,
  optics: GlassOptics,
  layer: (GraphicsLayerScope.() -> Unit)?,
): List<Modifier> = listOf(
  // Tutti e diciassette, per nome.
  Modifier.glassSurface(
    state = state,
    tint = tint,
    shape = RectangleShape,
    edge = GlassEdge.Bottom,
    falloff = GlassFalloff.Uniform,
    intensity = { 1f },
    role = GlassRole.Floating,
    optics = optics,
    opticalDepth = { 1f },
    pressed = { 0f },
    exports = exported,
    layerBlock = layer,
    sampleOnce = false,
    resampleIntervalMillis = 0L,
    frozen = { false },
    heldWhileMoving = { false },
    nestInContainer = true,
  ),
  // Tutti e diciassette, per posizione.
  Modifier.glassSurface(
    state, tint, RectangleShape, GlassEdge.None, GlassFalloff.Uniform, { 1f }, GlassRole.Modal, optics, { 1f }, { 0f },
    null, null, false, 33L, { false }, { false }, false,
  ),
  // Le forme minime.
  Modifier.glassSurface(state, tint),
  Modifier.glassSurface(state, tint, FluidCapsuleShape),
  Modifier.glassSurface(state = state, tint = tint),
  // Come le scrivono le app: ruolo e forma (Fluid-transit, PampAI), la fascia in alto con l'intensita'
  // (Fluidify, PampAI), il contenuto con il ricampionamento (FluidWeather), un'ottica di serie ritoccata
  // (Fluidify), il pannello che esporta il proprio materiale.
  Modifier.glassSurface(state = state, tint = GlassDefaults.floatingTint(), shape = FluidCapsuleShape),
  Modifier.glassSurface(
    state = state,
    tint = GlassDefaults.floatingTint(),
    shape = ContinuousCornerShape(FluidRadius.Card),
    role = GlassRole.Modal,
    sampleOnce = true,
  ),
  Modifier.glassSurface(
    state = state,
    tint = GlassDefaults.barTint(),
    shape = RectangleShape,
    falloff = GlassFalloff.FadeDown,
    role = GlassRole.Bar,
    intensity = { 0.5f },
    resampleIntervalMillis = 100L,
  ),
  Modifier.glassSurface(
    state = state,
    tint = GlassDefaults.contentTint(),
    shape = ContinuousCornerShape(FluidRadius.Group),
    role = GlassRole.Content,
    sampleOnce = false,
    resampleIntervalMillis = 33L,
  ),
  Modifier.glassSurface(
    state = state,
    resampleIntervalMillis = 100L,
    tint = GlassDefaults.lightFloatingTint(),
    shape = ContinuousCornerShape(FluidRadius.Sheet),
    role = GlassRole.Modal,
    optics = GlassDefaults.optics(GlassRole.Modal).copy(blurScale = 7f),
    exports = exported,
  ),
  Modifier.glassSurface(
    state = state,
    tint = GlassDefaults.panelTint(),
    shape = FluidCapsuleShape,
    role = GlassRole.Floating,
    optics = GlassDefaults.panelOptics(overSharpPage = true),
  ),
)

// --- glassControlSurface -----------------------------------------------------------------------------

@Composable
internal fun GlassControlSurfaceCallsAsInThe3x(
  backdrop: GlassBackdropState,
  tint: GlassTint,
  optics: GlassOptics,
  press: FluidPressState,
): List<Modifier> = listOf(
  // Tutti e dieci, per nome.
  Modifier.glassControlSurface(
    backdrop = backdrop,
    shape = FluidCapsuleShape,
    tint = tint,
    optics = optics,
    selected = true,
    interactive = true,
    depth = { 1f },
    frozen = { false },
    heldWhileMoving = { false },
    pressState = press,
  ),
  // Tutti e dieci, per posizione.
  Modifier.glassControlSurface(backdrop, FluidCapsuleShape, tint, optics, false, true, { 1f }, { false }, { false }, null),
  // Le forme minime e quelle delle app (FluidWeather, MyCloud Gallery, Fluidify).
  Modifier.glassControlSurface(backdrop),
  Modifier.glassControlSurface(backdrop = backdrop, shape = FluidCapsuleShape),
  Modifier.glassControlSurface(backdrop = backdrop, shape = FluidCapsuleShape, interactive = false),
  Modifier.glassControlSurface(
    tint = GlassDefaults.controlTint(),
    backdrop = backdrop,
    shape = FluidCapsuleShape,
    optics = GlassDefaults.optics(GlassRole.Interactive).copy(blurScale = 0f, backdropResolution = 0.4f),
    selected = false,
    interactive = true,
  ),
)

// --- fluidPhysicsSurface, il fondale, i CompositionLocal ----------------------------------------------

@Composable
internal fun FluidPhysicsSurfaceCallsAsInThe3x(
  state: FluidPhysicsState,
  backdrop: GlassBackdropState,
  exported: GlassBackdropState,
  press: FluidPressState,
): List<Modifier> = listOf(
  Modifier.fluidPhysicsSurface(
    state = state,
    backdrop = backdrop,
    tint = GlassDefaults.floatingTint(),
    role = GlassRole.Floating,
    optics = GlassDefaults.optics(GlassRole.Floating),
    tier = FluidPhysicsTier.Full,
    intensity = { 1f },
    tintFrom = GlassDefaults.controlTint(),
    tintBlend = { 1f },
    opticsFrom = GlassDefaults.buttonOptics(),
    opticsBlend = { 1f },
    sampleOnce = false,
    exports = exported,
    pressState = press,
  ),
  Modifier.fluidPhysicsSurface(state, backdrop, GlassDefaults.floatingTint()),
  // Il palco del Playground: un'ottica di serie con la lente piu' forte.
  Modifier.fluidPhysicsSurface(
    state = state,
    backdrop = backdrop,
    tint = GlassDefaults.floatingTint(),
    role = GlassRole.Floating,
    optics = GlassDefaults.optics(GlassRole.Floating).copy(
      refractionHeight = 24.dp,
      refractionAmount = 40.dp,
      depthEffect = true,
      highlightWidth = 1.2.dp,
      highlightAlpha = 0.75f,
    ),
    tier = null,
    pressState = null,
  ),
  // R40 (E1): quale vetro e l'inchiostro automatico, in coda.
  Modifier.fluidPhysicsSurface(
    state = state,
    backdrop = backdrop,
    tint = GlassDefaults.controlTint(),
    glass = FluidGlass.clear(dimming = 0f, magnification = 0.22f),
    ink = rememberFluidPhysicsInk(),
  ),
)

@Composable
internal fun BackdropCallsAsInThe3x(material: GlassBackdropState): List<Any> {
  val page = rememberGlassBackdrop()
  val wide = rememberGlassBackdrop(blurRadius = 4.dp)
  val empty = rememberEmptyGlassBackdrop()
  val current = currentGlassBackdrop()
  val canvas: GlassBackdropState? = currentCanvasBackdrop() ?: LocalFluidCanvasBackdrop.current
  val combined = rememberCombinedGlassBackdrop(behind = page, inFront = material)
  val combinedPositional = rememberCombinedGlassBackdrop(page, material, 2.dp)
  val side: Boolean? = LocalFluidSurfaceSide.current
  val contrast: Float = LocalFluidSystemContrast.current
  val supported: Boolean = page.supported && page.refractionSupported
  return listOfNotNull(
    page, wide, empty, current, canvas, combined, combinedPositional, side, contrast, supported,
    Modifier.glassBackdropSource(page),
    Modifier.glassBackdropSource(page) { false },
    Modifier.glassBackdropSource(state = page, frozen = { true }),
    Modifier.glassContainer(material),
  )
}

// --- GlassOptics, GlassTint ----------------------------------------------------------------------------

/** L'ottica dell'orologio com'e' scritta in `FluidWearGlass`: quattordici argomenti nominati, gli altri di serie. */
internal val WearOpticsAsWritten: GlassOptics = GlassOptics(
  blurScale = 1.6f,
  refractionHeight = 12.dp,
  refractionAmount = 16.dp,
  depthEffect = true,
  dispersion = false,
  vibrancy = 1.5f,
  highlightWidth = 0.8.dp,
  highlightAlpha = 0.6f,
  highlightAngle = 90f,
  innerShadowRadius = 0.dp,
  innerShadowAlpha = 0f,
  shadowRadius = 14.dp,
  shadowAlpha = 0.55f,
  pressedDepthBoost = 0.5f,
)

/** Tutti e diciassette, per posizione: l'ordine dei campi e' parte dell'API. */
internal val OpticsPositional: GlassOptics =
  GlassOptics(1.6f, 12.dp, 16.dp, true, false, 1.5f, 0.8.dp, 0.6f, 90f, 0.dp, 0f, 14.dp, 0.55f, 0.5f, 0f, 1f, 1f)

/** Tutti e diciassette, per nome. */
internal val OpticsNamed: GlassOptics = GlassOptics(
  blurScale = 1.6f,
  refractionHeight = 12.dp,
  refractionAmount = 16.dp,
  depthEffect = true,
  dispersion = false,
  vibrancy = 1.5f,
  highlightWidth = 0.8.dp,
  highlightAlpha = 0.6f,
  highlightAngle = 90f,
  innerShadowRadius = 0.dp,
  innerShadowAlpha = 0f,
  shadowRadius = 14.dp,
  shadowAlpha = 0.55f,
  pressedDepthBoost = 0.5f,
  edgeFloor = 0f,
  backdropResolution = 1f,
  sizeResponse = 1f,
)

/** Le tre tinte dell'orologio, com'e' scritto in `FluidWearGlass`: tre argomenti nominati. */
internal fun wearTintsAsWritten(accent: Color): List<GlassTint> = listOf(
  GlassTint(
    overlay = androidx.compose.ui.graphics.lerp(Color.Black, accent, 0.16f).copy(alpha = 0.42f),
    fallback = androidx.compose.ui.graphics.lerp(Color(0xFF141416), accent, 0.16f).copy(alpha = 0.95f),
    hairline = Color.White.copy(alpha = 0.18f),
  ),
  GlassTint(
    overlay = androidx.compose.ui.graphics.lerp(Color(0xFF4A4A4E), accent, 0.16f).copy(alpha = 0.36f),
    fallback = androidx.compose.ui.graphics.lerp(Color(0xFF141416), accent, 0.16f).copy(alpha = 0.95f),
    hairline = Color.White.copy(alpha = 0.18f),
  ),
  GlassTint(
    overlay = androidx.compose.ui.graphics.lerp(Color(0xFF141416), accent, 0.16f).copy(alpha = 0.88f),
    fallback = androidx.compose.ui.graphics.lerp(Color(0xFF141416), accent, 0.16f).copy(alpha = 0.95f),
    hairline = Color.White.copy(alpha = 0.18f),
  ),
)

/** Le forme di `GlassTint` che compilano dalla 3.x, e quelle che la 4.0 aggiunge accanto. */
internal fun tintFormsAsInThe3x(): List<GlassTint> {
  val positional = GlassTint(Color.White.copy(alpha = 0.4f), Color.White, Color.Black.copy(alpha = 0.2f))
  val named = GlassTint(overlay = Color.Black.copy(alpha = 0.3f), fallback = Color.Black, hairline = Color.Transparent)
  val (overlay, fallback, hairline) = positional
  val copied = named.copy(overlay = overlay, fallback = fallback, hairline = hairline)
  // 4.0: il modo, per posizione e per nome.
  val withMode = GlassTint(overlay, fallback, hairline, GlassTintMode.Neutral)
  val namedMode = GlassTint(overlay = overlay, fallback = fallback, hairline = hairline, mode = GlassTintMode.Colored)
  return listOf(positional, named, copied, withMode, namedMode, named.copy(mode = GlassTintMode.Fixed))
}

// --- GlassDefaults --------------------------------------------------------------------------------------

internal val opticsReference: (GlassRole) -> GlassOptics = GlassDefaults::optics

@Composable
internal fun GlassDefaultsCallsAsInThe3x(colour: Color): List<Any> = listOf(
  GlassDefaults.optics(GlassRole.Bar),
  GlassDefaults.optics(role = GlassRole.Content),
  GlassDefaults.buttonOptics(),
  GlassDefaults.stackedContentOptics(),
  GlassDefaults.panelOptics(),
  GlassDefaults.panelOptics(compact = true),
  GlassDefaults.panelOptics(overSharpPage = true),
  GlassDefaults.panelOptics(true, true),
  GlassDefaults.barTint(),
  GlassDefaults.floatingTint(),
  GlassDefaults.controlTint(),
  GlassDefaults.selectionTint(),
  GlassDefaults.contentTint(),
  GlassDefaults.stackedContentTint(),
  GlassDefaults.modalTint(),
  GlassDefaults.tintedModalTint(colour),
  GlassDefaults.panelTint(),
  GlassDefaults.panelTint(colour),
  GlassDefaults.panelTint(colour = null),
  GlassDefaults.darkBarTint(),
  GlassDefaults.darkFloatingTint(),
  GlassDefaults.lightBarTint(),
  GlassDefaults.lightFloatingTint(),
  GlassDefaults.barTintOnPhoto(),
  GlassDefaults.floatingTintOnPhoto(),
  GlassDefaults.isDarkSurface(),
  // Il contrasto di sistema: una volta, sulla tinta che l'app si costruisce da se'.
  GlassTint(Color.White.copy(alpha = 0.5f), Color.White, Color.Transparent).forSystemContrast(),
  GlassDefaults.barTint().forContrast(FluidSystemContrast.High),
  // Una tinta di serie col tono dell'app: la forma che la regola dei modi deve reggere senza toccarla.
  GlassDefaults.barTint().copy(overlay = colour.copy(alpha = 0.3f)),
  GlassDefaults.controlTint().copy(overlay = colour.copy(alpha = 0.5f), fallback = colour, hairline = Color.Transparent),
)

// --- engine-wear ------------------------------------------------------------------------------------------

/**
 * Le chiamate al vetro di `engine-wear`, com'erano: il modulo dell'orologio non e' visibile da qui, quindi le sue
 * forme sono ricopiate. Il tema dell'orologio chiede il vetro di prima (`FluidWearTheme`, F1A.8), e la forma di
 * quella richiesta e' l'ultima.
 */
@Composable
internal fun WearCallsAsWritten(backdrop: GlassBackdropState, press: FluidPressState, accent: Color): List<Modifier> {
  val (smoke, page, notice) = wearTintsAsWritten(accent)
  val wide = WearOpticsAsWritten.copy(depthEffect = false)
  val modifiers = mutableListOf(
    // FluidWearRows: la pillola di una riga.
    Modifier.glassControlSurface(backdrop = backdrop, shape = FluidCapsuleShape, tint = page, optics = wide, pressState = press),
    // FluidWearToast: un avviso senza fondale.
    Modifier.glassSurface(
      state = rememberEmptyGlassBackdrop(),
      tint = notice,
      shape = FluidCapsuleShape,
      role = GlassRole.Floating,
      optics = wide,
    ),
    // FluidGlassBadge, FluidGlassCapsule, FluidGlassTimePill.
    Modifier.glassSurface(state = backdrop, tint = smoke, shape = FluidCapsuleShape, role = GlassRole.Interactive, optics = WearOpticsAsWritten),
    Modifier.glassSurface(state = backdrop, tint = smoke, shape = FluidCapsuleShape, role = GlassRole.Floating, optics = wide),
    // FluidGlassDisc: il disco del trasporto.
    Modifier.glassControlSurface(
      backdrop = backdrop,
      shape = FluidCapsuleShape,
      tint = smoke,
      optics = WearOpticsAsWritten,
      selected = false,
      interactive = true,
      pressState = press,
    ),
  )
  CompositionLocalProvider(LocalFluidGlassModel provides FluidGlassModel.Classic) {
    modifiers += Modifier.glassSurface(state = backdrop, tint = smoke)
  }
  return modifiers
}

// --- FluidContextAction ------------------------------------------------------------------------------------

/** Le forme della 3.x: per nome, per posizione a sette, con la lambda in coda. */
internal fun contextActionsAsInThe3x(log: MutableList<String>): List<FluidContextAction> = listOf(
  // Sette, per posizione: label, icon, destructive, enabled, startsSection, selected, onClick.
  FluidContextAction("Sette", null, false, true, false, false, { log += "sette" }),
  FluidContextAction("Sette e icona", Icons.Rounded.Delete, true, false, true, true, { log += "icona" }),
  // Sette, per nome.
  FluidContextAction(
    label = "Nomi",
    icon = null,
    destructive = false,
    enabled = true,
    startsSection = false,
    selected = false,
    onClick = { log += "nomi" },
  ),
  // La lambda in coda.
  FluidContextAction("Coda") { log += "coda" },
  FluidContextAction("Coda", Icons.Rounded.Delete) { log += "coda e icona" },
  FluidContextAction("Coda", destructive = true) { log += "coda distruttiva" },
  FluidContextAction("Sei e coda", null, false, true, true, false) { log += "sei e coda" },
)

/**
 * Le forme della 4.0 (F5A.3), **accanto** a quelle di sopra: i tre campi nuovi stanno prima di `onClick`, quindi la
 * lambda in coda resta l'azione anche quando li si passa.
 */
internal fun contextActionsOfThe40(log: MutableList<String>): List<FluidContextAction> = listOf(
  FluidContextAction("Ordina", subtitle = "Per data") { log += "sottotitolo" },
  FluidContextAction(
    label = "Vista",
    children = listOf(FluidContextAction("Griglia") { log += "figlio" }),
  ) { log += "madre" },
  FluidContextAction("Griglia", selected = true, keepsMenuOpen = true) { log += "resta" },
  // Tutti e dieci, per nome.
  FluidContextAction(
    label = "Dieci",
    icon = null,
    destructive = false,
    enabled = true,
    startsSection = true,
    selected = false,
    subtitle = "Sotto",
    children = emptyList(),
    keepsMenuOpen = false,
    onClick = { log += "dieci" },
  ),
  // F8.40 (M-06): il segno a inizio riga, per nome, con la lambda in coda.
  FluidContextAction("Account", leading = FluidContextLeading.Dot(Color(0xFF34C759))) { log += "segno" },
  FluidContextAction("Cartella", leading = FluidContextLeading.Icon(Icons.Rounded.Delete, tint = Color.Red)) { log += "icona a inizio" },
)

// --- FluidCapsuleAction (F6B.3a) ---------------------------------------------------------------------------

/**
 * `FluidCapsuleAction` come lo scrivono le app prima di F6B.3a: per posizione con tutti e undici i parametri, le forme
 * minime, l'interruttore e la distruttiva per nome. F6B.3a aggiunge `action` e `state` **in coda**, con un valore di serie:
 * queste chiamate compilano e restano l'azione di sempre.
 */
@Composable
internal fun CapsuleActionCallsAsBefore(onClick: () -> Unit) {
  // Undici, per posizione: icon, contentDescription, onClick, modifier, enabled, destructive, tint, onLongClick, size,
  // grip, selected.
  FluidCapsuleAction(Icons.Rounded.Delete, "Elimina", onClick, Modifier, true, false, Color.Unspecified, null, 48.dp,
    FluidPressGrip.HoldsFinger, null)
  FluidCapsuleAction(Icons.Rounded.Delete, "Elimina", onClick)
  FluidCapsuleAction(Icons.Rounded.Delete, "Elimina", onClick, modifier = Modifier, size = 40.dp)
  FluidCapsuleAction(icon = Icons.Rounded.Delete, contentDescription = "Grassetto", onClick = onClick, selected = true)
  FluidCapsuleAction(Icons.Rounded.Delete, "Elimina", onClick = onClick, destructive = true, enabled = false)
  FluidCapsuleAction(Icons.Rounded.Delete, "Elimina", onClick, onLongClick = onClick, grip = FluidPressGrip.YieldsToScroll)
}

/** Le forme di F6B.3a, **accanto** a quelle di sopra: il tasto con esito per nome, e tutti e tredici per posizione. */
@Composable
internal fun CapsuleActionCallsOfF6b3a(onClick: () -> Unit, state: FluidActionState) {
  FluidCapsuleAction(Icons.Rounded.Delete, "Salva", onClick, action = FluidActionPreset.Save, state = state)
  FluidCapsuleAction(Icons.Rounded.Delete, "Copia", onClick, action = FluidActionPreset.Copy)
  FluidCapsuleAction(Icons.Rounded.Delete, "Salva", onClick, Modifier, true, false, Color.Unspecified, null, 48.dp,
    FluidPressGrip.HoldsFinger, null, FluidActionPreset.Save, FluidActionState.Working())
}

// --- FluidSearchSpec (F6B.6) ---------------------------------------------------------------------------------

/**
 * `FluidSearchSpec` come lo scrivono le app prima di F6B.6: per posizione con tutti e dodici i parametri, la forma minima
 * e per nome. F6B.6 aggiunge `navigation`, `onSubmit`, `maxLines`, `icon`, `trailing` e `showsAtRest` **in coda**, con un
 * valore di serie, e i preset nel companion: queste chiamate compilano e restano il campo di sempre.
 */
internal fun searchSpecsAsBefore(log: MutableList<String>): List<FluidSearchSpec> = listOf(
  FluidSearchSpec("lago", { log += it }, FluidSearchPlacement.TopBar, FluidSearchBehavior.CollapseToButton, "Cerca",
    { log += "cerca" }, null, null, FluidSearchPurpose.Search, FluidSearchExpansion.StayAtTop, true, { log += "aperta $it" }),
  FluidSearchSpec("lago", { log += it }),
  FluidSearchSpec(query = "", onQueryChange = { log += it }, placement = FluidSearchPlacement.BottomBar, prompt = "Messaggio",
    purpose = FluidSearchPurpose.Input, onSearch = { log += "invia" }),
)

/** Le forme di F6B.6, **accanto** a quelle di sopra: i cinque preset, i campi nuovi per nome e tutti e diciotto per posizione. */
internal fun searchSpecsOfF6b6(log: MutableList<String>): List<FluidSearchSpec> {
  val navigation = FluidSearchNavigation(0, 3, { log += "su" }, { log += "giu" })
  return listOf(
    FluidSearchSpec.search("lago", { log += it }, onSearch = { log += "cerca" }),
    FluidSearchSpec.message("", { log += it }, onSend = { log += "invia" }),
    FluidSearchSpec.note("", { log += it }),
    FluidSearchSpec.assistant("", { log += it }, onAsk = { log += "chiedi" }),
    FluidSearchSpec.findInPage("lago", { log += it }, navigation, active = true, onActiveChange = { log += "trova $it" }),
    FluidSearchSpec("lago", { log += it }, navigation = navigation, onSubmit = FluidSearchSubmit.StayOpen, maxLines = 3,
      icon = Icons.Rounded.Delete, trailing = FluidSearchTrailing.Send, showsAtRest = false),
    FluidSearchSpec("lago", { log += it }, FluidSearchPlacement.BottomBar, FluidSearchBehavior.AlwaysVisible, null, null,
      null, null, FluidSearchPurpose.Search, FluidSearchExpansion.AboveKeyboard, false, null, navigation,
      FluidSearchSubmit.Close, 1, null, FluidSearchTrailing.Clear, true),
  )
}

/**
 * Le forme di F6B.7, **accanto** a quelle di prima: il composer dentro il campo. `composer` è un campo in coda di
 * `FluidSearchSpec` (diciannove per posizione) e un parametro in coda di `message` e `assistant`; `FluidSearchTrailing`
 * è diventato un tipo con i valori nel companion (`Clear`, `Send` come prima; `send`, `voice`, `stop` nuovi), così le
 * chiamate di F6B.6 qui sopra compilano uguali.
 */
internal fun searchSpecsOfF6b7(log: MutableList<String>): List<FluidSearchSpec> = listOf(
  FluidSearchSpec.message("", { log += it }, onSend = { log += "invia" }, composer = FluidComposerSlots(
    leading = { }, attachments = { }, trailing = FluidSearchTrailing.voice({ log += "voce" }), voiceLine = null)),
  FluidSearchSpec.assistant("", { log += it }, onAsk = { log += "chiedi" },
    composer = FluidComposerSlots(trailing = FluidSearchTrailing.stop({ log += "ferma" }, "Ferma"))),
  FluidSearchSpec("lago", { log += it }, FluidSearchPlacement.BottomBar, FluidSearchBehavior.AlwaysVisible, null, null,
    null, null, FluidSearchPurpose.Input, FluidSearchExpansion.AboveKeyboard, false, null, null,
    FluidSearchSubmit.StayOpen, 5, null, FluidSearchTrailing.send(FluidActionState.Working()), true, FluidComposerSlots()),
  FluidSearchSpec("lago", { log += it }, trailing = FluidSearchTrailing.Send),
)

class GlassCompatSignaturesTest {

  @Test fun workingAcceptsPreviousCallsAndAnAppControlledPause() {
    val progress = { 0.48f }
    for (state in listOf(FluidActionState.Working(), FluidActionState.Working(progress),
      FluidActionState.Working(progress = progress), FluidActionState.Working { 0.48f })) {
      org.junit.Assert.assertFalse(state.paused)
    }
    org.junit.Assert.assertTrue(FluidActionState.Working(progress, paused = true).paused)
  }

  @Test
  fun notificationSourceIsOptionalAndComesAfterTheExistingPayload() {
    val click = {}
    val action = FluidNotificationAction("Annulla", click)
    val trailing = FluidNotificationAction("Apri") { }
    val historic = FluidNotification("a", "Titolo", "Testo", FluidNotificationTone.Info, 2_000L,
      listOf(trailing), listOf(action), "gruppo")
    assertNull(historic.source)
    assertNull(action.countdown)
    assertTrue(action.onClick === click)
    assertEquals(historic, historic.copy())
    val source = FluidTransitionSource("send", FluidGlassNamespace())
    val updated = historic.copy(source = source)
    val (_, _, _, _, _, actions, inline, group, capturedSource) = updated
    assertEquals(listOf(trailing), actions)
    assertEquals(listOf(action), inline)
    assertEquals("gruppo", group)
    assertTrue(capturedSource === source)
    assertEquals(FluidNotificationTone.Success, FluidNotification.result(true, "Inviata").tone)
    assertEquals(listOf(action), FluidNotification.reminder(action, "Promemoria").inlineActions)
  }

  @Test
  fun theNewContextActionFieldsDefaultToTheOldBehaviour() {
    val log = mutableListOf<String>()
    // Le forme della 3.x prendono i valori di serie dei campi nuovi, dal costruttore secondario o dal primario.
    for (action in contextActionsAsInThe3x(log)) {
      assertNull(action.subtitle)
      assertTrue(action.children.isEmpty())
      assertFalse(action.keepsMenuOpen)
    }
    // La chiamata posizionale e quella per nome danno la stessa voce, a parte la lambda (che e' un'altra istanza).
    val onClick = {}
    assertEquals(
      FluidContextAction(label = "X", icon = null, destructive = true, enabled = false, startsSection = true, selected = true, onClick = onClick),
      FluidContextAction("X", null, true, false, true, true, onClick),
    )
    assertEquals(
      FluidContextAction("X", null, true, false, true, true, onClick),
      FluidContextAction(label = "X", destructive = true, enabled = false, startsSection = true, selected = true, onClick = onClick),
    )
  }

  @Test
  fun theNewFieldsSitBeforeTheTrailingLambda() {
    val log = mutableListOf<String>()
    val actions = contextActionsOfThe40(log)
    actions.forEach { it.onClick() }
    assertEquals(listOf("sottotitolo", "madre", "resta", "dieci", "segno", "icona a inizio"), log)
    assertEquals("Per data", actions[0].subtitle)
    assertEquals("Griglia", actions[1].children.single().label)
    assertTrue(actions[2].keepsMenuOpen)
    assertEquals("Sotto", actions[3].subtitle)
    assertEquals(FluidContextLeading.Dot(Color(0xFF34C759)), actions[4].leading)
    assertEquals(Color.Red, (actions[5].leading as FluidContextLeading.Icon).tint)
  }

  @Test
  fun whatChangesOfTheDataClass() {
    val onClick = {}
    val action = FluidContextAction("X", null, false, true, false, false, onClick)
    // `copy` per nome compila come prima, e tiene i campi nuovi.
    val copied = action.copy(label = "Y", subtitle = "Sotto")
    assertEquals("Y", copied.label)
    assertEquals("Sotto", copied.subtitle)
    assertTrue(copied.onClick === onClick)
    // La destrutturazione: il settimo componente e' il sottotitolo, il decimo il segno a inizio riga (F8.40, M-06),
    // l'azione l'undicesimo.
    val (_, _, _, _, _, _, seventh, children, keeps, tenth, eleventh) = action
    assertNull(seventh)
    assertTrue(children.isEmpty())
    assertFalse(keeps)
    assertNull(tenth)
    assertTrue(eleventh === onClick)
    // `equals` conta i campi nuovi: con figli diversi e' un'altra voce.
    assertFalse(action == action.copy(children = listOf(action)))
    assertFalse(action == action.copy(keepsMenuOpen = true))
    assertFalse(action == action.copy(leading = FluidContextLeading.Dot(Color.Red)))
    assertEquals(action, action.copy())
  }

  @Test
  fun theWatchOpticsKeepTheirDefaultsForTheThreeFieldsTheyDoNotWrite() {
    // Quattordici nominati: i tre dopo restano ai default di sempre, quindi coincide con i diciassette scritti.
    assertEquals(OpticsNamed, WearOpticsAsWritten)
    assertEquals(OpticsNamed, OpticsPositional)
    assertEquals(0f, WearOpticsAsWritten.edgeFloor, 0f)
    assertEquals(1f, WearOpticsAsWritten.backdropResolution, 0f)
    assertEquals(1f, WearOpticsAsWritten.sizeResponse, 0f)
  }

  @Test
  fun aThreeArgumentTintIsStillThePaintedFilm() {
    // Il default del quarto campo e' il comportamento di sempre: la pellicola dipinta com'e', anche nel
    // materiale nuovo. Le tinte dell'orologio e quelle scritte a mano dalle app sono di questa forma.
    val accent = Color(0xFF2ED8A0)
    for (tint in wearTintsAsWritten(accent) + tintFormsAsInThe3x().take(3)) {
      assertEquals(GlassTintMode.Fixed, tint.mode)
    }
    val (positional, named, copied) = tintFormsAsInThe3x()
    assertEquals(positional.overlay, copied.overlay)
    assertEquals(positional.fallback, copied.fallback)
    assertEquals(positional.hairline, copied.hairline)
    assertFalse(named == positional)
  }

  @Test
  fun theSevenArgumentContextActionStillPutsTheLambdaInOnClick() {
    val log = mutableListOf<String>()
    val actions = contextActionsAsInThe3x(log)
    actions.forEach { it.onClick() }
    assertEquals(
      listOf("sette", "icona", "nomi", "coda", "coda e icona", "coda distruttiva", "sei e coda"),
      log,
    )
    val seven = actions[1]
    assertEquals("Sette e icona", seven.label)
    assertTrue(seven.destructive)
    assertFalse(seven.enabled)
    assertTrue(seven.startsSection)
    assertTrue(seven.selected)
    assertNull(actions[0].icon)
    // `copy` per nome, la forma garantita dal piano.
    assertEquals("Altro", actions[0].copy(label = "Altro").label)
  }

  @Test
  fun theRolesFalloffsAndEdgesAreTheOnesOfThe3x() {
    assertEquals(listOf("Bar", "Floating", "Interactive", "Modal", "Content"), GlassRole.entries.map { it.name })
    assertEquals(listOf("Uniform", "FadeDown"), GlassFalloff.entries.map { it.name })
    assertEquals(listOf("None", "Bottom", "Top"), GlassEdge.entries.map { it.name })
    assertEquals(GlassDefaults.optics(GlassRole.Floating), opticsReference(GlassRole.Floating))
  }

  @Test
  fun theSearchSpecsOfBeforeKeepTheirMeaningAndTheNewFieldsTheirDefaults() {
    val log = mutableListOf<String>()
    for (spec in searchSpecsAsBefore(log)) {
      assertNull(spec.navigation)
      assertNull(spec.onSubmit)
      assertEquals(1, spec.maxLines)
      assertNull(spec.icon)
      assertEquals(FluidSearchTrailing.Clear, spec.trailing)
      assertTrue(spec.showsAtRest)
    }
    // Per posizione ogni argomento arriva dove arrivava: la dodicesima lambda è ancora l'apertura.
    val positional = searchSpecsAsBefore(log).first()
    assertEquals(FluidSearchPlacement.TopBar, positional.placement)
    assertEquals(FluidSearchBehavior.CollapseToButton, positional.behavior)
    assertEquals("Cerca", positional.prompt)
    assertEquals(FluidSearchExpansion.StayAtTop, positional.expansion)
    assertTrue(positional.active)
    positional.onSearch!!.invoke()
    positional.onActiveChange!!.invoke(false)
    assertEquals(listOf("cerca", "aperta false"), log)
    // La data class: `copy` per nome, la destrutturazione dei primi dodici, `equals` che conta i campi nuovi.
    assertEquals("mare", positional.copy(query = "mare").query)
    val (query, _, placement, _, _, _, _, _, _, _, active, _) = positional
    assertEquals("lago", query)
    assertEquals(FluidSearchPlacement.TopBar, placement)
    assertTrue(active)
    assertEquals(positional, positional.copy())
    assertFalse(positional == positional.copy(maxLines = 2))
  }

  @Test
  fun theSearchSpecsOfF6b6CarryTheirNewFields() {
    val log = mutableListOf<String>()
    val specs = searchSpecsOfF6b6(log)
    assertEquals(FluidSearchSubmit.Close, specs[0].onSubmit)
    assertEquals(FluidSearchTrailing.Send, specs[1].trailing)
    assertEquals(FluidSearchSubmit.StayOpen, specs[1].onSubmit)
    assertEquals(FluidSearchPurpose.Input, specs[2].purpose)
    assertEquals(FluidSearchSubmit.StayOpen, specs[3].onSubmit)
    assertFalse(specs[4].showsAtRest)
    // L'invio di «trova» è la freccia in giù.
    specs[4].onSearch!!.invoke()
    assertEquals(listOf("giu"), log)
    assertEquals(3, specs[5].maxLines)
    assertFalse(specs[5].showsAtRest)
    assertEquals(3, specs[6].navigation!!.total)
    assertEquals(FluidSearchSubmit.Close, specs[6].onSubmit)
  }

  @Test
  fun theSearchSpecsOfF6b7CarryTheComposerAndTheTrailingKeepsItsValues() {
    val log = mutableListOf<String>()
    // Le forme di prima hanno il composer al valore di serie.
    for (spec in searchSpecsAsBefore(log) + searchSpecsOfF6b6(log)) assertNull(spec.composer)
    val specs = searchSpecsOfF6b7(log)
    // Il tasto a destra del composer è quello che l'app ha dato, nel campo `trailing` di sempre.
    specs[0].trailing.onVoice!!.invoke()
    specs[1].trailing.onStop!!.invoke()
    assertEquals(listOf("voce", "ferma"), log)
    assertEquals("Ferma", specs[1].trailing.stopLabel)
    assertEquals(5, specs[2].maxLines)
    assertTrue(specs[2].composer != null)
    assertFalse(specs[2].trailing.sending.acceptsTap)
    // I valori di F6B.6 sono gli stessi oggetti, e `send` a riposo è `Send`.
    assertEquals(FluidSearchTrailing.Send, specs[3].trailing)
    assertEquals(FluidSearchTrailing.Send, FluidSearchTrailing.send(FluidActionState.Idle))
    assertEquals(FluidSearchTrailing.Clear, FluidSearchSpec("lago", { }).trailing)
    // La data class: `copy` e `equals` contano il campo nuovo.
    val spec = specs[3]
    assertEquals(spec, spec.copy())
    assertFalse(spec == spec.copy(composer = FluidComposerSlots()))
    // Le parole nuove del campo hanno il loro valore di serie.
    assertEquals("Dettatura", FluidSearchLabels().dictate)
    assertEquals("Interrompi", FluidSearchLabels().stop)
  }
}
