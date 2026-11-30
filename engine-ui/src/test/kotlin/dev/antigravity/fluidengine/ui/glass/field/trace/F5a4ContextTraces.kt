package dev.antigravity.fluidengine.ui.glass.field.trace

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidContextBirth
import dev.antigravity.fluidengine.ui.fluid.FluidContextBirthProfile
import dev.antigravity.fluidengine.ui.fluid.FluidContextFocusEasing
import dev.antigravity.fluidengine.ui.fluid.FluidContextFocusMillis
import dev.antigravity.fluidengine.ui.fluid.FluidContextScrimLevel
import dev.antigravity.fluidengine.ui.fluid.FluidMenuAnchorGap
import dev.antigravity.fluidengine.ui.fluid.FluidMenuDropSeedDiameter
import dev.antigravity.fluidengine.ui.fluid.FluidMenuDropSeedOverlap
import dev.antigravity.fluidengine.ui.fluid.FluidMenuEdgeMargin
import dev.antigravity.fluidengine.ui.fluid.FluidMenuInflationEdgeMin
import dev.antigravity.fluidengine.ui.fluid.FluidMenuInflationReferenceHeight
import dev.antigravity.fluidengine.ui.fluid.FluidMenuJourney
import dev.antigravity.fluidengine.ui.fluid.FluidMenuLayerFadeInMillis
import dev.antigravity.fluidengine.ui.fluid.FluidMenuPanelMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidMenuPanelPadding
import dev.antigravity.fluidengine.ui.fluid.FluidMenuPanelWidth
import dev.antigravity.fluidengine.ui.fluid.FluidMenuPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidMenuRowGlyph
import dev.antigravity.fluidengine.ui.fluid.FluidMenuRowSidePadding
import dev.antigravity.fluidengine.ui.fluid.FluidMenuSectionGap
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPopoverRadius
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScrimLook
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import dev.antigravity.fluidengine.ui.fluid.fluidContextAnchorScale
import dev.antigravity.fluidengine.ui.fluid.fluidContextBirthInk
import dev.antigravity.fluidengine.ui.fluid.fluidContextBirthPresence
import dev.antigravity.fluidengine.ui.fluid.fluidContextExitInkSpec
import dev.antigravity.fluidengine.ui.fluid.fluidContextBirthProgress
import dev.antigravity.fluidengine.ui.fluid.fluidContextLiftTarget
import dev.antigravity.fluidengine.ui.fluid.fluidDropInflation
import dev.antigravity.fluidengine.ui.fluid.fluidLiftContentMap
import dev.antigravity.fluidengine.ui.fluid.fluidLiftMaterialPresence
import dev.antigravity.fluidengine.ui.fluid.fluidLiftProgress
import dev.antigravity.fluidengine.ui.fluid.fluidLiftStartFraction
import dev.antigravity.fluidengine.ui.fluid.fluidMenuContentAlpha
import dev.antigravity.fluidengine.ui.fluid.fluidMenuDropPresence
import dev.antigravity.fluidengine.ui.fluid.fluidMenuDropSeed
import dev.antigravity.fluidengine.ui.fluid.fluidMenuLensAlpha
import dev.antigravity.fluidengine.ui.fluid.fluidMenuLensBlurDp
import dev.antigravity.fluidengine.ui.fluid.fluidMenuLensMap
import dev.antigravity.fluidengine.ui.fluid.fluidMenuLiquidContentMap
import dev.antigravity.fluidengine.ui.fluid.fluidMenuPanelLayout
import dev.antigravity.fluidengine.ui.fluid.fluidMenuPanelWidth
import dev.antigravity.fluidengine.ui.fluid.fluidMenuRowHeight
import dev.antigravity.fluidengine.ui.fluid.fluidMenuReturnFocusSpec
import dev.antigravity.fluidengine.ui.fluid.fluidMenuReturnInkSpec
import dev.antigravity.fluidengine.ui.fluid.fluidMenuReturnSpec
import dev.antigravity.fluidengine.ui.fluid.sanitized
import dev.antigravity.fluidengine.ui.fluid.solveFluidMenuPanel
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsState
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsLargeVeil
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsLiquidRecipes
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsMaterialSource
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsRenderPlan
import dev.antigravity.fluidengine.ui.fluidphysics.PlanModePoly
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFormShortPx
import dev.antigravity.fluidengine.ui.fluidphysics.sdPolygon
import dev.antigravity.fluidengine.ui.fluidphysics.physicsDropLensRecipe
import dev.antigravity.fluidengine.ui.fluidphysics.physicsLiquidRecipe
import dev.antigravity.fluidengine.ui.fluidphysics.physicsRecipeShortPx
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.glassLiquidLargeVeilGain
import dev.antigravity.fluidengine.ui.glass.field.glassTravelPaddingDp
import kotlinx.coroutines.runBlocking
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * Le tracce del menu contestuale di F5A.4 (`GLASS_TRACE_DIR`, fase `f5a-4`): una riga di una lista tenuta premuta, il
 * click lungo, la pagina che va dietro lo scrim, la riga che si solleva, il menu che nasce da una goccia appesa alla
 * riga; poi, a menu fermo, il congedo e il ritorno.
 *
 * **Dall'engine**, chiamate come le chiama il codice: la scala della riga sotto il dito (`fluidContextAnchorScale` con la
 * molla `FluidMotion.DropPress` del bagliore), dove si posa la card (`fluidContextLiftTarget`), da dove parte e come la
 * segue l'immagine (`fluidLiftStartFraction`, `fluidLiftProgress`, `fluidLiftContentMap`), le misure e il posto del
 * pannello (`fluidMenuPanelLayout`, `fluidMenuPanelWidth`, `solveFluidMenuPanel` accanto alla card), la goccia
 * (`fluidMenuDropSeed`, `fluidMenuDropPresence`), il viaggio (`FluidMenuJourney.prepare`/`install`), le finestre del
 * contenuto (`fluidMenuContentAlpha`, `fluidMenuLiquidContentMap`, `travelClipIn`), lo scrim (`FluidScrimLook`), il
 * materiale (`physicsLiquidRecipe`, `PhysicsLargeVeil`).
 *
 * **Ricostruito.** L'orologio (le molle in forma chiusa, `TodaySpring`; la goccia con `TodayLiquidDriver`); la pagina
 * (una lista di quattro righe su un fondo raggruppato, una striscia di foto sopra: si vede cosa fa la sfocatura); il
 * testo della riga (titolo 16 sp, sottotitolo 14 sp, a occhio sulla tipografia di `ListItem`); lo scrim come uno shader
 * di servizio (`velo-scrim.agsl`: la pagina sfocata per il nero del livello, posata con la sua dissolvenza, che e' cio'
 * che fa il vetro di prima per un velo piatto).
 *
 * **Fuori dalla traccia.** La luce del dito sulla riga (il bagliore di oggi non e' rendibile, TRACE.md), la banda grigia
 * fra le sezioni del pannello, la goccia che segue il dito sulle voci.
 */

/** Una riga della lista della scena: titolo e sottotitolo. */
private class ContextRow(val title: String, val subtitle: String)

/** La traccia e i fatti che il test controlla. */
internal class ContextBuilt(
  val opens: GlassTrace,
  val closes: GlassTrace,
  /** La riga tenuta premuta, la card a riposo, il pannello: pixel dello schermo. */
  val row: Rect,
  val lifted: Rect,
  val panel: Rect,
  /** La sagoma della card al primo fotogramma dopo il click lungo (pixel dello schermo). */
  val cardAtLongPress: Rect,
  /** La sagoma della card all'ultimo fotogramma del ritorno. */
  val cardAtEnd: Rect,
  /** La scala della riga sotto il dito al click lungo. */
  val anchorScaleAtLongPress: Float,
  /**
   * Di quanto l'inchiostro visibile del menu esce dal vetro, in pixel, nel fotogramma peggiore dell'apertura e del
   * ritorno (≤ 0: sempre dentro). Vedi [menuInkOutsidePx].
   */
  val inkOutsideOpen: Float,
  val inkOutsideClose: Float,
  /** Lo stesso con la regola di prima del ritaglio (spento dall'1 in su, anche a goccia non posata): il difetto di S9. */
  val inkOutsideBefore: Float,
  /** Il fotogramma peggiore dell'apertura, in ms dal click lungo. */
  val inkWorstOpenMs: Double,
  /** Dove sta il punto peggiore dell'apertura (diagnosi): che inchiostro, dove sul pannello, la sagoma e il ritaglio. */
  val inkWorstOpenWhere: String = "",
  /**
   * La sagoma vera del menu (con la goccia) in ogni fotogramma in cui si vede, apertura e ritorno: (ms, riquadro in pixel
   * dello schermo). E' cio' che si confronta coi contorni letti sui fotogrammi di Apple (sessione «contestuale»).
   */
  val menuOpenBounds: List<Pair<Double, Rect>> = emptyList(),
  val menuCloseBounds: List<Pair<Double, Rect>> = emptyList(),
  /** La card a ogni fotogramma dell'apertura: (ms, riquadro in pixel dello schermo). */
  val cardOpenBounds: List<Pair<Double, Rect>> = emptyList(),
  /** In apertura, quanto si vede lontana la voce piu' spostata dal suo riquadro di scelta, (ms, dp): sessione contestuale, fase tasto. */
  val rowShift: List<Pair<Double, Float>> = emptyList(),
  /** M6b: in apertura, a ogni fotogramma del menu, se la sua goccia si e' dichiarata posata, (ms, posata). */
  val menuOpenQuiet: List<Pair<Double, Boolean>> = emptyList(),
)

internal object F5a4ContextTraces {
  const val Phase = "f5a-4"

  private const val D = 3f

  /** La diagnosi dell'ultima misura di [menuInkOutsidePx]: dove sta il punto peggiore. */
  private var inkProbe = ""
  private const val Fps = 60

  /** Il telefono di Apple delle scene dei menu (OggiMenuApertura): 411 x 891 dp. */
  private val HostDp = Size(411f, 891f)

  /** La tela: la parte dello schermo con la lista e il menu. */
  private val CanvasOriginDp = Offset(0f, 260f)
  private const val CanvasWidthDp = 411f
  private const val CanvasHeightDp = 520f

  /** La striscia di foto in cima alla tela e il gruppo della lista, in dp dello schermo. */
  private const val PhotoTopDp = 276f
  private const val PhotoHeightDp = 120f
  private const val GroupLeftDp = 16f
  private const val GroupRightDp = 395f
  private const val GroupTopDp = 412f
  private const val RowHeightDp = 64f

  private val Rows = listOf(
    ContextRow("Nota della riunione", "Tieni premuto, trascina, rilascia"),
    ContextRow("Lista della spesa", "Rilascia fermo, poi tocca"),
    ContextRow("Idee per il viaggio", "Tre giorni a Lisbona"),
    ContextRow("Bollette", "Scadono il 30"),
  )

  /** La riga tenuta premuta. */
  private const val Pressed = 1

  /** Dal contatto al click lungo: il `longPressTimeoutMillis` di serie di Android. */
  private const val LongPressMs = 400.0

  /** Il preambolo mostrato: la riga che si gonfia sotto il dito. */
  private const val PreambleMs = 200.0

  /** Il congedo, a menu fermo: un tocco sullo scrim. */
  private const val DismissAtMs = 900.0

  /** Le voci di `demoActions` della galleria: quattro, l'ultima apre una sezione. */
  private val Items = listOf(
    MenuItemSpec("Condividi", "fluid:share|share"),
    MenuItemSpec("Aggiungi ai preferiti", "fluid:star.fill|circle"),
    MenuItemSpec("Modifica (spenta)", "fluid:edit|circle", enabled = false),
    MenuItemSpec("Elimina", "fluid:delete|close", destructive = true, startsSection = true),
  )

  /** Dalla cima della riga del menu alla linea di base del testo (17 sp su una riga da 48 dp), come `OggiMenuApertura`. */
  private const val MenuBaselineDp = 30f

  private fun suffix(level: FluidContextScrimLevel, dark: Boolean) =
    "-" + level.name.lowercase() + if (dark) "-scuro" else ""

  fun openName(level: FluidContextScrimLevel, dark: Boolean) = "contestuale-apre" + suffix(level, dark)

  fun closeName(level: FluidContextScrimLevel, dark: Boolean) = "contestuale-chiude" + suffix(level, dark)

  private fun rowRectDp(i: Int) = Rect(GroupLeftDp, GroupTopDp + i * RowHeightDp, GroupRightDp, GroupTopDp + (i + 1) * RowHeightDp)

  private fun Rect.px() = Rect(left * D, top * D, right * D, bottom * D)

  /**
   * @param dropReachDp fin dove l'ancora irrigidisce la goccia del menu, se diversa da quella di serie (M6: le varianti della
   *   goccia al passo nuovo, `TempiDeiMenuTracceTest`). Null: quella dell'engine, come prima.
   */
  fun build(level: FluidContextScrimLevel, dark: Boolean, corrected: Boolean = false, dropReachDp: Float? = null): ContextBuilt {
    val look: FluidScrimLook = level.look
    val palette = TodayPalette(dark)
    val host = Size(HostDp.width * D, HostDp.height * D)
    val origin = Offset(CanvasOriginDp.x * D, CanvasOriginDp.y * D)
    val row = rowRectDp(Pressed).px()

    // Le misure come le costruisce `rememberFluidMenuPanelMetrics`, con la riga di `bodyLarge` (17/23 sp).
    val metrics = FluidMenuPanelMetrics(
      widthPx = FluidMenuPanelWidth.value * D,
      rowHeightPx = fluidMenuRowHeight(23.dp).value * D,
      paddingPx = FluidMenuPanelPadding.value * D,
      sectionGapPx = FluidMenuSectionGap.value * D,
      radiusPx = FluidRadius.Group.value * D,
      gapPx = FluidMenuAnchorGap.value * D,
      marginPx = FluidMenuEdgeMargin.value * D,
      edgeMinPx = FluidMenuInflationEdgeMin.value * D,
      refHeightPx = FluidMenuInflationReferenceHeight.value * D,
    )
    val layout = fluidMenuPanelLayout(Items.map { it.startsSection }, metrics)
    val width = fluidMenuPanelWidth(
      metrics = metrics,
      labelWidthsPx = Items.map { it.label.length * 8.5f * D },
      hasIcon = true,
      hasCheck = false,
      density = D,
      hostWidthPx = host.width,
    )
    // Come `FluidMenuLayer` (F5A.4): la card si posa sollevata e il pannello le sta accanto.
    val lifted = fluidContextLiftTarget(row, null, host, metrics.marginPx)
    val panel = solveFluidMenuPanel(
      anchor = lifted,
      host = host,
      width = width,
      height = layout.height,
      gapPx = metrics.gapPx,
      marginPx = metrics.marginPx,
      placement = FluidMenuPlacement.BesideAnchor,
    )
    val panelBox = Rect(panel.left.roundToInt().toFloat(), panel.top.roundToInt().toFloat(), panel.right, panel.bottom)

    // Il dito: giu' a -LongPressMs, fermo al centro della riga; la luce del dito gonfia la riga con la molla del bagliore.
    val touchX = row.center.x
    val press = TodaySpring(FluidMotion.DropPress, 0f, 1f)
    fun anchorScaleAt(tMs: Double): Float =
      if (tMs < -LongPressMs) 1f else fluidContextAnchorScale(press.value(((tMs + LongPressMs) * 1_000_000.0).toLong()))
    val s0 = anchorScaleAt(0.0)

    // La card: da dove la riga e' arrivata sotto il dito, alla riga sollevata, con la molla del menu.
    val cardPhysics = physics()
    val radius = FluidPopoverRadius.value * D
    var cardStart = fluidLiftStartFraction(row, lifted, s0)
    var p = 0f
    // La card: col progresso del menu fino a F5A-corr; dalla nascita del contestuale (`corrected`) ha la sua molla, la
    // stessa (`FluidContextBirth.card`), e il menu corre sul profilo di Apple.
    var cardP = 0f
    cardPhysics.driveExternally(
      from = FluidForm.Slab(row, FluidCornerRadii.all(radius.coerceAtMost(row.minDimension / 2f))),
      to = FluidForm.Slab(lifted, FluidCornerRadii.all(radius.coerceAtMost(lifted.minDimension / 2f))),
      progress = { fluidLiftProgress((if (corrected) cardP else p).coerceAtLeast(0f), cardStart) },
      overshootInflationX = FluidMotion.LiftedSwellX,
      overshootInflationY = FluidMotion.LiftedSwellY,
    )

    // Il menu: dalla goccia appesa alla card, sotto il dito.
    val menuPhysics = physics()
    // Come `FluidMenuLayer.installMenuTravel`: con la nascita del contestuale la goccia della graffetta (M6, 160 dp).
    if (corrected) menuPhysics.dropAnchorReachDp = dropReachDp ?: FluidContextBirthProfile.DropReachDp
    val journey = FluidMenuJourney()
    journey.prepare(
      anchor = null,
      hostOrigin = Offset.Zero,
      panel = panel,
      radius = metrics.radiusPx,
      inflation = fluidDropInflation(panel.width, host.width, metrics.edgeMinPx),
      seed = fluidMenuDropSeed(
        row = lifted,
        panel = panel,
        touchX = touchX,
        diameterPx = FluidMenuDropSeedDiameter.value * D,
        overlapPx = FluidMenuDropSeedOverlap.value * D,
      ),
      freshStart = true,
      liquidMenu = corrected,
    )
    if (corrected) journey.retarget(1f)
    // La nascita del contestuale (`FluidMenuLayer.installMenuTravel`): la sagoma di B1 (b) fra la goccia e il pannello.
    val birth = FluidContextBirth().apply {
      this.radius = metrics.radiusPx
      prepare(fresh = true)
    }
    if (corrected) {
      val seed = requireNotNull(journey.seed)
      menuPhysics.driveExternally(
        from = FluidForm.Slab(seed, FluidCornerRadii.all(seed.minDimension / 2f)),
        to = FluidForm.Slab(journey.to, FluidCornerRadii.all(journey.toRadius)),
        progress = { journey.progress.value },
        startFrame = null,
        travelSlab = { birth.travel(journey) },
        travelWarp = { birth.warp(journey) },
      )
    } else {
      journey.install(menuPhysics)
    }

    val cardDriver = TodayLiquidDriver(cardPhysics, D)
    val menuDriver = TodayLiquidDriver(menuPhysics, D)
    val panelOptics = GlassDefaults.panelOptics().sanitized()
    val compactOptics = GlassDefaults.panelOptics(compact = true).sanitized()
    val cardDress = ContextDress(GlassRole.Modal, PhysicsMaterialSource(panelOptics, panelOptics), D, dark)
    val menuDress = ContextDress(GlassRole.Modal, PhysicsMaterialSource(compactOptics, compactOptics), D, dark)
    // La pellicola dei pannelli (`panelTint()`, neutra) e quella della finestra del menu, che ci compone sotto il nero
    // dello scrim del contestuale perche' campiona la pagina cruda (`FluidMenuLayer`, `windowTint`).
    val panelTint = GlassTint(overlay = palette.modalOverlay, fallback = Color.Transparent, hairline = Color.Transparent, mode = GlassTintMode.Neutral)
    val windowTint = panelTint.copy(overlay = panelTint.overlay.compositeOver(look.color(dark)))

    val openSpring = TodaySpring(FluidMotion.dropOpen(), 0f, 1f)
    val exitFocus = TodaySpring(fluidMenuReturnFocusSpec(1f), 1f, 0f)
    // L'inchiostro al congedo: col contestuale nuovo quello di B1 (a), `FluidContextBirth.close`; prima i ~90 ms dei menu.
    val exitInk = TodaySpring(if (corrected) fluidContextExitInkSpec(1f) else fluidMenuReturnInkSpec(1f), 1f, 0f)
    val fadeIn = TodaySpring(FluidMotion.fadeIn(FluidMenuLayerFadeInMillis), 0f, 1f)
    val dismissNanos = (DismissAtMs * 1_000_000.0).toLong()
    var closeSpring: TodaySpring? = null
    var fadeOut: TodaySpring? = null

    val opens = ArrayList<GlassTraceFrame>()
    val closes = ArrayList<GlassTraceFrame>()
    var cardAtLongPress: Rect? = null
    var cardAtEnd = row
    var inkOpen = -Float.MAX_VALUE
    var inkClose = -Float.MAX_VALUE
    var inkBefore = -Float.MAX_VALUE
    var inkWorstOpenMs = 0.0
    var inkWorstOpenWhere = ""
    val menuOpenBounds = ArrayList<Pair<Double, Rect>>()
    val menuOpenQuiet = ArrayList<Pair<Double, Boolean>>()
    val rowShift = ArrayList<Pair<Double, Float>>()
    val menuCloseBounds = ArrayList<Pair<Double, Rect>>()
    val cardOpenBounds = ArrayList<Pair<Double, Rect>>()

    // Il preambolo: la pagina con la riga che si gonfia sotto il dito, niente host.
    val preambleFrames = ceil(PreambleMs * Fps / 1000.0 - 1e-9).toInt()
    for (k in -preambleFrames until 0) {
      val t = glassTraceTimeMs(k, Fps)
      opens += GlassTraceFrame(t, listOf(pressedRow(palette, anchorScaleAt(t))))
    }

    val dismissFrame = (DismissAtMs * Fps / 1000.0).roundToInt()
    var k = 0
    var tail = 0
    while (k < dismissFrame + 120) {
      val nanos = glassTraceTimeNanos(k, Fps)
      val tMs = glassTraceTimeMs(k, Fps)
      val closing = nanos >= dismissNanos
      if (closing && closeSpring == null) {
        // Il congedo: la molla del ritorno da dove il menu e' fermo, la dissolvenza d'uscita; a dito alzato la partenza
        // della card torna viva (scala 1, frazione zero).
        val spec = if (corrected) fluidMenuReturnSpec() else FluidMotion.dropClose<Float>()
        closeSpring = TodaySpring(spec, p, 0f)
        if (corrected) journey.retarget(0f)
        fadeOut = TodaySpring(FluidMotion.fadeOut(FluidMotion.MenuFadeOutMillis), 1f, 0f)
        cardStart = fluidLiftStartFraction(row, lifted, 1f)
      }
      val since = nanos - dismissNanos
      p = when {
        closing -> closeSpring!!.value(since)
        corrected -> fluidContextBirthProgress(tMs.toFloat())
        else -> openSpring.value(nanos)
      }
      cardP = if (closing) closeSpring!!.value(since) else openSpring.value(nanos)
      val fade = if (closing) fadeOut!!.value(since) else fadeIn.value(nanos)
      runBlocking {
        journey.progress.snapTo(p)
        if (corrected) {
          journey.openingAge.snapTo((tMs / FluidMotion.MenuOvershootEndMillis).toFloat().coerceIn(0f, 1f))
          if (!closing) birth.clock.snapTo(tMs.toFloat())
        }
      }
      cardDriver.frame(nanos)
      if (corrected) menuPhysics.liquidAllowed = !journey.controlledReturn
      menuDriver.frame(nanos)
      val cardPlan = cardPhysics.ensurePlan()
      val menuPlan = menuPhysics.ensurePlan()
      val cardBounds = cardPhysics.contentBoundsNow()
      if (k == 0) cardAtLongPress = cardBounds
      cardAtEnd = cardBounds

      // Le voci dentro il vetro in ogni fotogramma in cui si vedono (S9, f218): con il ritaglio di oggi e con quello di
      // prima, che si spegneva all'1 anche a goccia non posata.
      // Con la lente (`corrected`) le voci si disegnano con la mappa della lente, dentro il ritaglio visibile
      // (`fluidMenuLensMap`, come `FluidMenuLens.contentMap`), e si vedono finche' l'inchiostro della lente c'e': la misura
      // usa la stessa mappa e la stessa opacita' di cio' che si disegna. Prima misurava la mappa senza lente anche qui.
      val lensFocus = if (closing) exitFocus.value(nanos - dismissNanos)
        else FluidContextFocusEasing.transform((tMs / FluidContextFocusMillis).toFloat().coerceIn(0f, 1f))
      val presenceNow = (if (closing) fadeOut!!.value(nanos - dismissNanos) else fadeIn.value(nanos)) *
        if (corrected && !closing) fluidContextBirthPresence(tMs.toFloat()) else fluidMenuDropPresence(p)
      // Le voci entrano nella goccia fra 67 e 117 ms, come in B1 (b) (`FluidContextBirth.inkPresence`).
      val birthInk = if (corrected && !closing) fluidContextBirthInk(tMs.toFloat()) else 1f
      val inkAlpha = if (corrected) {
        if (presenceNow > 0.004f) fluidMenuLensAlpha(lensFocus) * birthInk * (if (closing) exitInk.value(nanos - dismissNanos) else 1f) else 0f
      } else {
        fluidMenuContentAlpha(p, closing = closing)
      }
      if (inkAlpha > 0.01f) {
        val clipNow = menuPhysics.travelClipIn(panelBox, p)
        val inkMap = if (corrected) {
          // M6b: lo scarto dalla posa della goccia (il pannello vero), come la lente dell'engine.
          fluidMenuLensMap(panelBox, clipNow?.let { Rect(it.left, it.top, it.right, it.bottom).translate(panelBox.topLeft) } ?: panelBox, rest = panel)
        } else {
          fluidMenuLiquidContentMap(target = panel, current = menuPhysics.contentBoundsNow(), alpha = inkAlpha)
        }
        if (!closing) {
          // Il centro di ogni riga, dove si vede contro il suo riquadro di scelta (`FluidMenuSelection.pointerMap`).
          val cy = panelBox.height / 2f
          var worst = 0f
          for (i in layout.tops.indices) {
            val dy = (layout.tops[i] + layout.rowHeightPx / 2f - cy) * (inkMap.scale - 1f) + inkMap.translation.y
            worst = maxOf(worst, kotlin.math.hypot(inkMap.translation.x, dy) / D)
          }
          rowShift += tMs to worst
        }
        val now = menuInkOutsidePx(layout, panelBox, menuPlan, inkMap, clipNow)
        if (closing) {
          inkClose = maxOf(inkClose, now)
        } else if (now > inkOpen) {
          inkOpen = now
          inkWorstOpenMs = tMs
          val ring = menuPlan.bounds
          inkWorstOpenWhere = "$inkProbe; pannello ${panelBox}; sagoma ${ring}; ritaglio ${clipNow?.let { "${it.left},${it.top},${it.right},${it.bottom} r=${it.topLeftCornerRadius.x}/${it.bottomLeftCornerRadius.x}" }}; modo ${menuPlan.mode}"
        }
        inkBefore = maxOf(inkBefore, menuInkOutsidePx(layout, panelBox, menuPlan, inkMap, if (p >= 1f) null else clipNow))
      }

      val elements = ArrayList<Map<String, Any?>>()
      if (fade > 0.004f) elements += scrim(look, dark, fade)
      val cardPresence = if (corrected) fluidLiftMaterialPresence(fade, fluidLiftProgress(cardP.coerceAtLeast(0f), cardStart), closing) else fade
      if (cardPresence > 0.004f) {
        elements += cardDress.element("card", cardPhysics, cardPlan, origin, CanvasWidthDp, CanvasHeightDp, rowContent(palette, cardBounds, origin), panelTint, cardPresence, tMs)
      } else {
        // Il materiale e' spento: resta l'immagine della riga, mai sfumata, sulla sagoma.
        elements += textOnly("card", rowContent(palette, cardBounds, origin))
      }
      val windowAmount = fade * if (corrected && !closing) fluidContextBirthPresence(tMs.toFloat()) else fluidMenuDropPresence(p)
      if (!closing) cardOpenBounds += tMs to cardBounds
      if (windowAmount > 0.004f) {
        val body = menuPlan.bounds
        if (closing) menuCloseBounds += (tMs - DismissAtMs) to body else menuOpenBounds += tMs to body
        if (!closing) menuOpenQuiet += tMs to menuPhysics.liquid.quiet
        val focus = if (!corrected) null else if (closing) exitFocus.value(since)
          else FluidContextFocusEasing.transform((tMs / FluidContextFocusMillis).toFloat().coerceIn(0f, 1f))
        val visibility = windowAmount * birthInk * if (closing) exitInk.value(since) else 1f
        val raw = menuContent(palette, layout, panel, panelBox, menuPhysics, p, closing, origin, focus, visibility)
        val clip = raw.singleOrNull()?.takeIf { it["effect"] != null }?.get("clip")
        val element = menuDress.element(
          "menu", menuPhysics, menuPlan, origin, CanvasWidthDp, CanvasHeightDp,
          if (clip == null) raw else raw.map { it - "clip" },
          windowTint, windowAmount, tMs,
        )
        elements += if (clip == null) element else element + ("contentClip" to listOf(clip))
      }
      val frame = GlassTraceFrame(tMs, elements)
      if (!closing) opens += frame
      // Il ritorno: da qualche fotogramma prima del congedo, con t = 0 al congedo.
      if (nanos >= dismissNanos - 3 * 1_000_000_000L / Fps) {
        closes += GlassTraceFrame(glassTraceTimeMs(k - dismissFrame, Fps), elements)
      }
      if (closing) {
        val settled = closeSpring!!.finished(since) && fadeOut!!.finished(since) && menuPhysics.liquid.quiet && cardPhysics.liquid.quiet
        if (settled) tail++ else tail = 0
        if (tail > 3) break
      }
      k++
    }
    // A uscita finita la riga torna nella pagina (`entry.lifted = false`): l'ultimo fotogramma del ritorno.
    val endT = glassTraceTimeMs(k + 1 - dismissFrame, Fps)
    closes += GlassTraceFrame(endT, listOf(pressedRow(palette, 1f)))

    val head = head(palette, dark, panel, lifted, level)
    val theme = if (dark) "dark" else "light"
    return ContextBuilt(
      opens = GlassTrace(openName(level, dark), Phase, D, theme, CanvasWidthDp, CanvasHeightDp, opens, Fps, head + ("apple" to appleOpen())),
      closes = GlassTrace(closeName(level, dark), Phase, D, theme, CanvasWidthDp, CanvasHeightDp, closes, Fps, head + ("apple" to appleClose())),
      row = row,
      lifted = lifted,
      panel = panel,
      cardAtLongPress = cardAtLongPress!!,
      cardAtEnd = cardAtEnd,
      anchorScaleAtLongPress = s0,
      inkOutsideOpen = inkOpen,
      inkOutsideClose = inkClose,
      inkOutsideBefore = inkBefore,
      inkWorstOpenMs = inkWorstOpenMs,
      inkWorstOpenWhere = inkWorstOpenWhere,
      menuOpenBounds = menuOpenBounds,
      menuOpenQuiet = menuOpenQuiet,
      rowShift = rowShift,
      menuCloseBounds = menuCloseBounds,
      cardOpenBounds = cardOpenBounds,
    )
  }

  // --- Le voci dentro il vetro ----------------------------------------------------------------------

  /** Mezza riga di testo delle voci (17/23 sp) e del glifo da 22 dp: la fascia d'inchiostro attorno al centro della riga. */
  private const val InkHalfBandDp = 11.5f

  /**
   * Di quanto l'inchiostro **visibile** del menu esce dal vetro in questo fotogramma, in pixel (≤ 0: dentro; mezzo pixel
   * e' l'antialias). L'inchiostro e' quello che `FluidGlassMenuPanel` disegna: per ogni voce la fascia del testo e del
   * glifo (fra i due margini di riga), e su ogni confine fra voci un separatore o la banda di sezione, larghi quanto il
   * pannello. Portato dalla mappa del contenuto ([map], attorno al centro del pannello come il `graphicsLayer`), tenuto
   * solo dove il ritaglio [clip] lo lascia vedere (coordinate del pannello), misurato sulla sagoma che la superficie
   * disegna: l'anello della goccia, o il rettangolo arrotondato della lastra. E' il difetto di S9 (f218): «Elimina», il
   * cestino e i capi dei separatori fuori dalla goccia che si stava posando.
   */
  private fun menuInkOutsidePx(
    layout: dev.antigravity.fluidengine.ui.fluid.FluidMenuPanelLayout,
    panelBox: Rect,
    plan: PhysicsRenderPlan,
    map: dev.antigravity.fluidengine.ui.fluid.FluidMenuContentMap,
    clip: androidx.compose.ui.geometry.RoundRect?,
  ): Float {
    val ring = if (plan.mode == PlanModePoly) List(plan.vertCount) { Offset(plan.verts[it * 2], plan.verts[it * 2 + 1]) } else null
    val slab = if (ring == null) plan.silhouetteRoundRect ?: return -Float.MAX_VALUE else null
    fun outside(local: Offset): Float {
      val x = panelBox.left + local.x
      val y = panelBox.top + local.y
      return if (ring != null) sdPolygon(x, y, ring) else sdRoundRect(x, y, slab!!)
    }
    val w = panelBox.width
    val cx = w / 2f
    val cy = panelBox.height / 2f
    fun mapped(x: Float, y: Float) = Offset(cx + (x - cx) * map.scale + map.translation.x, cy + (y - cy) * map.scale + map.translation.y)
    // L'inchiostro in rettangoli (coordinate del pannello prima della mappa): le fasce delle voci, le bande, i separatori.
    val side = FluidMenuRowSidePadding.value * D
    val half = InkHalfBandDp * D
    val inks = ArrayList<Rect>()
    for (i in layout.tops.indices) {
      val mid = layout.tops[i] + layout.rowHeightPx / 2f
      inks += Rect(side, mid - half, w - side, mid + half)
    }
    for (i in 1 until layout.tops.size) inks += Rect(0f, layout.tops[i], w, layout.tops[i])
    for (y in layout.sectionBands) inks += Rect(0f, y, w, y + layout.sectionGapPx)
    var worst = -Float.MAX_VALUE
    var where = ""
    fun visit(p: Offset, what: String = "voce") {
      if (clip == null || clip.contains(p)) {
        val d = outside(p)
        if (d > worst) {
          worst = d
          where = "$what a (${p.x - panelBox.left}, ${p.y - panelBox.top}) dal pannello"
        }
      }
    }
    for (r in inks) {
      val a = mapped(r.left, r.top)
      val b = mapped(r.right, r.bottom)
      val steps = maxOf(2, (maxOf(b.x - a.x, b.y - a.y)).toInt())
      for (s in 0..steps) {
        val f = s / steps.toFloat()
        visit(Offset(a.x + (b.x - a.x) * f, a.y))
        visit(Offset(a.x + (b.x - a.x) * f, b.y))
        visit(Offset(a.x, a.y + (b.y - a.y) * f))
        visit(Offset(b.x, a.y + (b.y - a.y) * f))
      }
    }
    // Dove il ritaglio taglia l'inchiostro, il bordo visibile e' il ritaglio stesso: i suoi punti dentro un rettangolo.
    if (clip != null) {
      val rects = inks.map { r -> Rect(mapped(r.left, r.top), mapped(r.right, r.bottom)) }
      for (p in roundRectOutline(clip)) {
        if (rects.any { it.left <= p.x && p.x <= it.right && it.top <= p.y && p.y <= it.bottom }) {
          val d = outside(p)
          if (d > worst) {
            worst = d
            where = "bordo del ritaglio a (${p.x - panelBox.left}, ${p.y - panelBox.top}) dal pannello"
          }
        }
      }
    }
    inkProbe = "$where, mappa ${map.translation} x${map.scale}"
    return worst
  }

  /** La distanza con segno dal rettangolo arrotondato [r] (negativa dentro), coi raggi dell'angolo del quadrante. */
  private fun sdRoundRect(x: Float, y: Float, r: androidx.compose.ui.geometry.RoundRect): Float {
    val cx = (r.left + r.right) / 2f
    val cy = (r.top + r.bottom) / 2f
    val radius = when {
      x >= cx && y >= cy -> r.bottomRightCornerRadius.x
      x >= cx -> r.topRightCornerRadius.x
      y >= cy -> r.bottomLeftCornerRadius.x
      else -> r.topLeftCornerRadius.x
    }
    val qx = kotlin.math.abs(x - cx) - r.width / 2f + radius
    val qy = kotlin.math.abs(y - cy) - r.height / 2f + radius
    return minOf(maxOf(qx, qy), 0f) + kotlin.math.hypot(maxOf(qx, 0f), maxOf(qy, 0f)) - radius
  }

  /** Il contorno di [r], archi e lati, a passi di circa un pixel. */
  private fun roundRectOutline(r: androidx.compose.ui.geometry.RoundRect): List<Offset> {
    val out = ArrayList<Offset>()
    fun arc(cx: Float, cy: Float, radius: Float, from: Double) {
      val steps = maxOf(4, (radius * Math.PI / 2).toInt())
      for (s in 0..steps) {
        val a = from + Math.PI / 2 * s / steps
        out += Offset(cx + radius * kotlin.math.cos(a).toFloat(), cy + radius * kotlin.math.sin(a).toFloat())
      }
    }
    fun side(x0: Float, y0: Float, x1: Float, y1: Float) {
      val steps = maxOf(2, maxOf(kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0)).toInt())
      for (s in 0..steps) out += Offset(x0 + (x1 - x0) * s / steps, y0 + (y1 - y0) * s / steps)
    }
    val tl = r.topLeftCornerRadius.x
    val tr = r.topRightCornerRadius.x
    val br = r.bottomRightCornerRadius.x
    val bl = r.bottomLeftCornerRadius.x
    arc(r.left + tl, r.top + tl, tl, Math.PI)
    arc(r.right - tr, r.top + tr, tr, -Math.PI / 2)
    arc(r.right - br, r.bottom - br, br, 0.0)
    arc(r.left + bl, r.bottom - bl, bl, Math.PI / 2)
    side(r.left + tl, r.top, r.right - tr, r.top)
    side(r.right, r.top + tr, r.right, r.bottom - br)
    side(r.left + bl, r.bottom, r.right - br, r.bottom)
    side(r.left, r.top + tl, r.left, r.bottom - bl)
    return out
  }

  private fun physics() = FluidPhysicsState(FluidForm.circle(Offset(1f, 1f), 1f)).apply {
    density = D
    liquidAllowed = true
    maskInShader = true
    liquidBody = true
  }

  // --- La pagina --------------------------------------------------------------------------------

  private fun canvasDp(x: Float, y: Float) = Offset(x - CanvasOriginDp.x, y - CanvasOriginDp.y)

  /**
   * La pagina, cioe' cio' che lo scrim e il vetro campionano: la striscia di foto, il gruppo della lista e le sue righe,
   * **tranne il testo della riga premuta**. Sollevata, quella riga non si disegna nella pagina (lo spazio resta, il
   * contenuto lo disegna l'host); prima del click lungo la disegna [pressedRow], un elemento sopra la pagina che
   * nessun vetro campiona ancora.
   */
  private fun page(palette: TodayPalette, dark: Boolean): List<Map<String, Any?>> {
    val out = ArrayList<Map<String, Any?>>()
    val photo = canvasDp(GroupLeftDp, PhotoTopDp)
    out += linkedMapOf(
      "kind" to "background",
      "x" to round3(photo.x), "y" to round3(photo.y),
      "w" to round3(GroupRightDp - GroupLeftDp), "h" to PhotoHeightDp,
      "radius" to 12,
      "background" to linkedMapOf(
        "kind" to "synthetic", "scaleDp" to 46, "detail" to 0.5,
        "palette" to listOf("#E9A23B", "#3A7BD5", "#2F5D34", "#F2994A", "#8E54E9", "#D2D2D2"),
      ),
    )
    val group = canvasDp(GroupLeftDp, GroupTopDp)
    out += linkedMapOf(
      "kind" to "rect",
      "x" to round3(group.x), "y" to round3(group.y),
      "w" to round3(GroupRightDp - GroupLeftDp), "h" to round3(RowHeightDp * Rows.size),
      "color" to if (dark) "#1C1C1E" else "#FFFFFF",
      "radius" to 12,
    )
    Rows.forEachIndexed { i, r ->
      val rect = rowRectDp(i)
      if (i > 0) {
        val line = canvasDp(GroupLeftDp + 16f, rect.top)
        out += linkedMapOf("kind" to "rect", "x" to round3(line.x), "y" to round3(line.y), "w" to round3(GroupRightDp - GroupLeftDp - 16f), "h" to 0.34, "color" to if (dark) "#38383A" else "#E0E0E3")
      }
      if (i == Pressed) return@forEachIndexed
      for (item in rowTexts(palette, r, rect, 1f)) {
        val at = canvasDp((item["x"] as Double).toFloat(), (item["y"] as Double).toFloat())
        out += LinkedHashMap(item).apply {
          this["x"] = round3(at.x)
          this["y"] = round3(at.y)
        }
      }
    }
    return out
  }

  /** Il titolo e il sottotitolo di una riga in dp dello schermo, scalati di [scale] attorno al centro della riga. */
  private fun rowTexts(palette: TodayPalette, r: ContextRow, rectDp: Rect, scale: Float): List<Map<String, Any?>> {
    val c = rectDp.center
    fun sx(x: Float) = c.x + (x - c.x) * scale
    fun sy(y: Float) = c.y + (y - c.y) * scale
    return listOf(
      linkedMapOf("kind" to "text", "text" to r.title, "x" to round3(sx(rectDp.left + 16f)), "y" to round3(sy(rectDp.top + 28f)), "sizeDp" to round3(16f * scale), "color" to glassColor(palette.onSurface)),
      linkedMapOf("kind" to "text", "text" to r.subtitle, "x" to round3(sx(rectDp.left + 16f)), "y" to round3(sy(rectDp.top + 49f)), "sizeDp" to round3(14f * scale), "color" to glassColor(palette.onSurface.copy(alpha = 0.62f))),
    )
  }

  /** L'immagine della riga sulla card: gli stessi testi, portati sulla sagoma di adesso da `fluidLiftContentMap`. */
  private fun rowContent(palette: TodayPalette, cardBounds: Rect, origin: Offset): List<Map<String, Any?>> {
    val rowPx = rowRectDp(Pressed).px()
    val map = fluidLiftContentMap(target = rowPx, current = cardBounds)
    val cDp = Offset(rowPx.center.x / D + map.translation.x / D, rowPx.center.y / D + map.translation.y / D)
    val rowDp = rowRectDp(Pressed)
    val items = rowTexts(palette, Rows[Pressed], rowDp.translate(cDp.x - rowDp.center.x, cDp.y - rowDp.center.y), map.scale).map { item ->
      LinkedHashMap(item).apply {
        this["x"] = round3((item["x"] as Double).toFloat() - origin.x / D)
        this["y"] = round3((item["y"] as Double).toFloat() - origin.y / D)
      }
    }
    return listOf(
      linkedMapOf("name" to "riga", "x" to 0, "y" to 0, "w" to CanvasWidthDp, "h" to CanvasHeightDp, "items" to items),
    )
  }

  /** La riga premuta nella pagina, scalata di [swell] sotto il dito attorno al centro (il `graphicsLayer` dell'ancora). */
  private fun pressedRow(palette: TodayPalette, swell: Float): Map<String, Any?> {
    val rowDp = rowRectDp(Pressed)
    val items = rowTexts(palette, Rows[Pressed], rowDp, swell).map { item ->
      LinkedHashMap(item).apply {
        val at = canvasDp((item["x"] as Double).toFloat(), (item["y"] as Double).toFloat())
        this["x"] = round3(at.x)
        this["y"] = round3(at.y)
      }
    }
    return textOnly("riga", listOf(linkedMapOf("name" to "riga", "x" to 0, "y" to 0, "w" to CanvasWidthDp, "h" to CanvasHeightDp, "items" to items)))
  }

  /** La riga senza vetro (a materiale spento): un elemento `shape` trasparente che porta solo il contenuto. */
  private fun textOnly(name: String, content: List<Map<String, Any?>>): Map<String, Any?> = linkedMapOf(
    "kind" to "shape",
    "name" to name,
    "x" to 0, "y" to 0, "w" to CanvasWidthDp, "h" to CanvasHeightDp,
    "radius" to 0,
    "color" to "#00000000",
    "content" to content,
    "contentClip" to "none",
  )

  // --- Lo scrim -------------------------------------------------------------------------------------

  private fun scrim(look: FluidScrimLook, dark: Boolean, fade: Float): Map<String, Any?> = linkedMapOf(
    "kind" to "shader",
    "name" to "scrim",
    "source" to "file:tools/glassbench/traces/f5a-4/velo-scrim.agsl",
    "x" to 0, "y" to 0, "w" to CanvasWidthDp, "h" to CanvasHeightDp,
    "radius" to 0,
    "inputs" to linkedMapOf("content" to linkedMapOf("saturation" to 1, "blurDp" to round3(look.blurDp), "edge" to "clamp")),
    "uniforms" to linkedMapOf("dim" to look.alpha(dark)),
    "alpha" to round3(fade.coerceIn(0f, 1f)),
  )

  // --- Il menu --------------------------------------------------------------------------------------

  private fun menuContent(
    palette: TodayPalette,
    layout: dev.antigravity.fluidengine.ui.fluid.FluidMenuPanelLayout,
    panel: Rect,
    panelBox: Rect,
    physics: FluidPhysicsState,
    p: Float,
    closing: Boolean,
    origin: Offset,
    focus: Float? = null,
    visibility: Float = 1f,
  ): List<Map<String, Any?>> {
    val alpha = if (focus == null) fluidMenuContentAlpha(p, closing = closing) else fluidMenuLensAlpha(focus) * visibility
    if (alpha <= 0f) return emptyList()
    val clip = physics.travelClipIn(panelBox, p)
    val map = if (focus == null) {
      fluidMenuLiquidContentMap(target = panel, current = physics.contentBoundsNow(), alpha = alpha)
    } else {
      val visible = clip?.let { Rect(it.left, it.top, it.right, it.bottom).translate(panelBox.topLeft) } ?: panelBox
      fluidMenuLensMap(panelBox, visible, rest = panel)
    }
    val cx = panelBox.width / 2f
    val cy = panelBox.height / 2f
    fun mapX(x: Float) = panelBox.left + cx + (x - cx) * map.scale + map.translation.x - origin.x
    fun mapY(y: Float) = panelBox.top + cy + (y - cy) * map.scale + map.translation.y - origin.y
    val items = ArrayList<Map<String, Any?>>()
    Items.forEachIndexed { i, item ->
      val top = layout.tops[i]
      val base = if (item.destructive) palette.error else palette.onSurface
      val tone = if (item.enabled) base else base.copy(alpha = base.alpha * 0.38f)
      items += linkedMapOf(
        "kind" to "text", "text" to item.label,
        "x" to round3(mapX(FluidMenuRowSidePadding.value * D) / D),
        "y" to round3(mapY(top + MenuBaselineDp * D) / D),
        "sizeDp" to round3(17f * map.scale),
        "color" to glassColor(tone),
      )
      items += linkedMapOf(
        "kind" to "icon", "icon" to item.icon,
        "x" to round3(mapX(panelBox.width - (FluidMenuRowSidePadding.value + FluidMenuRowGlyph.value / 2f) * D) / D),
        "y" to round3(mapY(top + layout.rowHeightPx / 2f) / D),
        "sizeDp" to round3(FluidMenuRowGlyph.value * map.scale),
        "color" to glassColor(tone),
      )
    }
    val layer = linkedMapOf<String, Any?>(
      "name" to "voci", "x" to 0, "y" to 0, "w" to CanvasWidthDp, "h" to CanvasHeightDp,
      "items" to items, "alpha" to alpha,
    )
    if (focus != null && focus < 1f) {
      layer["blurDp"] = fluidMenuLensBlurDp(focus) * map.scale
      menuTraceContentLens(physics.ensurePlan(), origin, D, focus)?.let { layer["effect"] = it }
    }
    if (clip != null) {
      val onCanvas = clip.translate(Offset(panelBox.left - origin.x, panelBox.top - origin.y))
      layer["clip"] = linkedMapOf(
        "x" to round3(onCanvas.left / D), "y" to round3(onCanvas.top / D),
        "w" to round3(onCanvas.width / D), "h" to round3(onCanvas.height / D),
        "radius" to listOf(
          onCanvas.topLeftCornerRadius.x, onCanvas.topRightCornerRadius.x,
          onCanvas.bottomRightCornerRadius.x, onCanvas.bottomLeftCornerRadius.x,
        ).map { round3(it / D) },
      )
    }
    return listOf(layer)
  }

  // --- La testa ---------------------------------------------------------------------------------

  private fun head(palette: TodayPalette, dark: Boolean, panel: Rect, lifted: Rect, level: FluidContextScrimLevel): Map<String, Any?> {
    val liftedDp = lifted.translate(-CanvasOriginDp.x * D, -CanvasOriginDp.y * D)
    val midX = round3(liftedDp.center.x / D)
    return linkedMapOf(
      "_" to "F5A.4: il menu contestuale di una riga, livello di sfondo ${level.name} " +
        "(nero ${level.look.lightAlpha}/${level.look.darkAlpha}, sfocatura ${level.look.blurDp} dp). Numeri dalle funzioni " +
        "dell'engine, orologio e pagina ricostruiti (F5a4ContextTraces.kt). Senza luce del dito ne' banda fra le sezioni.",
      "palette" to "engine",
      "corner" to "engine",
      "background" to linkedMapOf("kind" to "color", "color" to if (dark) "#000000" else "#F2F2F7"),
      "page" to page(palette, dark),
      "events" to listOf(linkedMapOf("t" to 0, "kind" to "mark", "label" to "click lungo")),
      "probes" to listOf(
        linkedMapOf(
          "name" to "larghezza-card",
          "kind" to "width",
          "line" to "h:${round3(liftedDp.center.y / D)}:0:$CanvasWidthDp",
          "label" to "la larghezza della card sollevata, dai pixel",
        ),
        linkedMapOf(
          "name" to "luce-pagina",
          "kind" to "luma",
          "rect" to listOf(40, round3((PhotoTopDp - CanvasOriginDp.y) + 20f), 120, 60),
          "label" to "la foto in cima alla pagina: quanto scurisce lo sfondo",
        ),
        linkedMapOf(
          "name" to "bordo-alto-menu",
          "kind" to "edge",
          "line" to "v:$midX:${round3((panel.top / D) - CanvasOriginDp.y - 30f)}:$CanvasHeightDp",
          "which" to "first",
          "label" to "il bordo alto del vetro del menu sotto la card",
        ),
      ),
    )
  }

  /**
   * Apple: nel materiale non c'e' un menu contestuale da pressione lunga (R1 X1: tempi e scala non documentati; R4 non
   * li misura). Il confronto e' col menu che nasce da un tasto del telefono, R4 B1 (a), con l'orologio corretto: `t = 0`
   * e' l'ultimo fotogramma fermo prima del cambio (f9147 all'apertura, f9186 alla chiusura, dalle differenze fra
   * fotogrammi sul ritaglio). Vale per le fasi del menu (nascita, superamento, contenuto), non per il sollevamento ne'
   * per lo sfondo. Il ritaglio ha le proporzioni della tela, a ~1,9 px del video per punto.
   */
  private fun appleOpen(): List<Map<String, Any?>> = listOf(
    linkedMapOf(
      "name" to "telefono",
      "video" to "wwdc2025-219_hd",
      "t0Frame" to 9147,
      "crop" to listOf(590, 0, 600, 760),
      "collage" to "artifacts/liquid-glass/riferimenti/collage/B1_menu_telefono_apertura_f9143-9166.jpg",
      "note" to "R4 B1 (a), classe A: il menu dal tasto in basso a sinistra. Solo per il menu: il contestuale di Apple non c'e'.",
    ),
  )

  private fun appleClose(): List<Map<String, Any?>> = listOf(
    linkedMapOf(
      "name" to "telefono",
      "video" to "wwdc2025-219_hd",
      "t0Frame" to 9186,
      "crop" to listOf(590, 0, 600, 760),
      "collage" to "artifacts/liquid-glass/riferimenti/collage/B1_menu_telefono_chiusura_f9185-9200.jpg",
      "note" to "R4 B1 (a): la chiusura del menu dal tasto (~200 ms di sagoma). L'engine chiude in ~0,5 s per scelta di Alessio.",
    ),
  )
}

/**
 * Il vestito `Liquid` di una superficie fisica del contestuale: come [LiquidPhysicsDress], con in piu' l'intensita' (il
 * materiale che entra ed esce con lo scrim) e la tinta della superficie (la finestra del menu ha la quota di scrim
 * nella pellicola). L'ombra in corpo dell'engine, il velo dei grandi nel tempo (F1B.2).
 */
private class ContextDress(
  private val role: GlassRole,
  private val material: PhysicsMaterialSource,
  private val density: Float,
  private val darkSide: Boolean,
) {
  private val profile = GlassLiquidProfile.Default
  private val paddingDp: Float = glassTravelPaddingDp(role, material.target, material.origin, profile)
  private val recipes = PhysicsLiquidRecipes()
  private val follower = PhysicsLargeVeil()

  private fun largeVeil(state: FluidPhysicsState, plan: PhysicsRenderPlan, timeMs: Double): Float {
    val now = glassLiquidLargeVeilGain(physicsRecipeShortPx(plan) / density)
    val origin = state.journeyOriginNow()?.let { glassLiquidLargeVeilGain(physicsFormShortPx(it) / density) }
    val target = state.journeyTargetNow()?.let { glassLiquidLargeVeilGain(physicsFormShortPx(it) / density) }
    return follower.next(origin ?: now, target ?: now, (timeMs * 1_000_000.0).toLong())
  }

  fun element(
    name: String,
    state: FluidPhysicsState,
    plan: PhysicsRenderPlan,
    origin: Offset,
    canvasWidthDp: Float,
    canvasHeightDp: Float,
    content: List<Map<String, Any?>>,
    tint: GlassTint,
    amount: Float,
    timeMs: Double,
  ): Map<String, Any?> {
    val recipe = physicsLiquidRecipe(
      role = role,
      material = material.at(1f),
      shortDp = physicsRecipeShortPx(plan) / density,
      darkSide = darkSide,
      amount = amount.coerceIn(0f, 1f),
      quality = 1f,
      press = 0f,
      tint = tint,
      tintFrom = null,
      tintBlend = 1f,
      nested = false,
      motion = state.liquid.lens,
      profile = profile,
      scratch = recipes,
      largeVeil = largeVeil(state, plan, timeMs),
    )
    // La lente della goccia deformata, come `PhysicsLiquidSurface` (solo con la deformazione della nascita).
    physicsDropLensRecipe(recipe, plan.dropWarp)
    val rest = state.restFormNow() != null
    val inputs = liquidPhysicsInputs(plan, recipe, density, paddingDp, rest, shadow = true)
    return liquidPhysicsElement(
      name = name,
      inputs = inputs,
      origin = origin,
      density = density,
      canvasWidthDp = canvasWidthDp,
      canvasHeightDp = canvasHeightDp,
      content = content,
      note = if (rest) "fisica ferma" else "fisica in viaggio, luce in corpo",
    )
  }
}
