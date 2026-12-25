package dev.antigravity.fluidglass.engine

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassAnimation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Palette
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSafeUriOpener
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.PlaceVeil
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.control.clockText
import dev.antigravity.fluidglass.guide.ChromePlaces
import dev.antigravity.fluidglass.guide.StepIcons
import dev.antigravity.fluidglass.guide.nameOf
import dev.antigravity.fluidglass.places.placeIn
import dev.antigravity.fluidglass.world.SandPalette
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * La fine (design 4). Prima per tutti (la foto col comando appena costruito, la frase, le app, Pampa Store), poi per chi crea app (Codice,
 * Installa, Elenco, Misura, gli indirizzi, «Rivedi un passo»). Sul telefono si scorre; sul tablet sdraiato sta in uno schermo, su due
 * colonne. Il vetro-guida e' la scheda del luogo; i pannelli stanno tutti in un contenitore solo.
 *
 * @param frames per le prove: da dove arrivano i fotogrammi della misura. Di serie la finestra.
 */
internal class EngineScene(private val frames: (() -> FrameSource)? = null) : StepScene {
  override val step = Step.Engine

  /** La scheda com'e' davvero sulla pagina (con le scritte grandi scende): serve a `poseNow`, la posa resta una funzione della finestra. */
  private var measured by mutableStateOf<Pair<Stage, Rect>?>(null)
  private val makers = MakersState()
  private val photos = mutableStateListOf<Photo>()
  private var shots = 0
  private var taken by mutableStateOf<Pair<Int, Float>?>(null)
  private val flash = Animatable(0f)

  override fun pose(stage: Stage): GuidePose = FineGeometry.pose(stage, FineGeometry(stage).card)

  override fun poseNow(stage: Stage): GuidePose = measured?.takeIf { it.first == stage }?.let { FineGeometry.pose(stage, it.second) } ?: pose(stage)

  /** La goccia col luogo diventa la scheda: la sabbia continua a disegnare il luogo dentro il primo pezzo, col suo velo che arriva. */
  override fun arrive(scope: StepScope) = with(scope) { input.showPlaces { place() } }

  private fun StepScope.place(): PlaceFrame? {
    val card = guide.pieces.firstOrNull() ?: return null
    val s = stage; val two = s.landscape && s.height >= 600f
    val here = if (isActive) rise(0f, .5f, sinceArrival) else presence
    val veil = PlaceVeil(s.px(FineGeometry.NameVeil), FineGeometry.NameShade * here, s.px(if (two) 130f else 120f), .60f * here)
    // Andando via, il luogo svanisce col passo: non resta dentro il vetro che vola altrove.
    val alpha = if (isActive) 1f else presence
    return PlaceFrame(listOf(placeIn(card, story.place, story.hour, alpha).copy(veil = veil)))
  }

  @Composable
  override fun Content(scope: StepScope): Unit = with(scope) {
    val context = LocalContext.current
    val data = remember { FineData.load(context) }
    val maker = remember { PhotoMaker(context.assets) }
    val s = stage
    val geometry = remember(s) { FineGeometry(s) }
    val scroll = remember { EndScroll(input) }
    val open = rememberFluidSafeUriOpener(noAppText = stringResource(R.string.fine_no_app), useNotificationHost = false)
    val run = rememberCoroutineScope()
    val still = LocalFluidMotionPolicy.current.reducedMotion

    // Chi ci ripensa due volte nello stesso passaggio (avanti, indietro, avanti) torna qui senza un arrivo nuovo: il luogo se lo riprende la fine, se no
    // resta quello del passo 8 e la luce non segue piu' l'ora.
    LaunchedEffect(isActive) { if (isActive) input.showPlaces { place() } }

    fun shoot() {
      val hour = story.hour; val place = story.place
      run.launch {
        val image = maker.shoot(stage, place, hour)
        shots++
        photos.add(Photo(shots, hour, image.asImageBitmap()))
        while (photos.size > maxPhotos(geometry, stage.largeText)) photos.removeAt(0)
        taken = shots to hour
        if (!still) { flash.snapTo(1f); flash.animateTo(0f, tween(310, easing = LinearEasing)) }
      }
    }

    // La scheda non e' dove la posa la mette (testo grande, finestra stretta): il vetro la raggiunge.
    val now = measured
    LaunchedEffect(now, isActive) {
      if (isActive && now != null && now.first == s && !now.second.closeTo(geometry.card)) guide.steer(poseNow(s))
    }

    // La sabbia non si specchia, e il manifest non dichiara il verso da destra a sinistra: la pagina resta allineata a lei comunque.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().endScrolling(scroll, s.px(ChromePlaces(s).backY + ChromePlaces.Radius))) {
          Page(geometry, data, photos, ::shoot, { link -> if (data != null) open(link) }, Modifier.layout { measurable, constraints ->
            val page = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            val height = constraints.maxHeight
            Snapshot.withoutReadObservation { scroll.measured((page.height - height).coerceAtLeast(0).toFloat()) }
            layout(constraints.maxWidth, height) { page.place(0, -scroll.value.roundToInt()) }
          })
        }
        // Fuori dall'area che scorre: dare il fuoco al tasto Aspetto non deve spostare la pagina.
        TopFade(scroll)
        // Su due colonne la pagina sta in uno schermo, sopra i tasti: la sfumatura mangerebbe il bordo dell'ultimo pannello.
        if (!geometry.twoColumns || s.largeText) BottomFade()
        AppearanceButton()
      }
    }
    taken?.let { (shot, hour) ->
      val said = stringResource(R.string.fine_photo_taken, clockText(hour))
      androidx.compose.runtime.key(shot) { Box(Modifier.size(s.dp(1f)).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = said }) }
    }
  }

  /**
   * La pagina: il titolo, la scheda del luogo e, nel contenitore di vetro, tutto il resto. La scheda si misura qui e il contenitore le lascia
   * il posto: cosi' il vetro-guida, la scheda e il suo comando coincidono nello stesso fotogramma.
   */
  @Composable
  private fun StepScope.Page(
    geometry: FineGeometry, data: FineData?, photos: List<Photo>, onShoot: () -> Unit, open: (String) -> Unit, modifier: Modifier,
  ) {
    val s = stage
    SubcomposeLayout(modifier) { constraints ->
      val width = constraints.maxWidth
      val headerWidth = s.px(geometry.column - geometry.titleInset).roundToInt().coerceAtLeast(0)
      val header = subcompose("titolo") { Header(geometry) }.first().measure(Constraints.fixedWidth(headerWidth))
      // La frase del titolo arriva in fondo alla sua ultima riga: se le righe sono quelle previste, la scheda cade al posto della posa.
      val expected = geometry.card.top - s.px(geometry.cardGap)
      val extra = (header.height - expected).let { if (abs(it) <= 2.5f) 0f else it }
      val card = geometry.card.translate(0f, extra.roundToInt().toFloat())
      Snapshot.withoutReadObservation { if (measured?.first != s || measured?.second != card) measured = s to card }
      val glass = subcompose("vetro") { Glass(geometry, data, open, card.bottom) }.first().measure(Constraints.fixedWidth(width))
      val photo = subcompose("scheda") { PhotoCard(geometry, card, photos, flash, onShoot) }.first()
        .measure(Constraints.fixed(card.width.roundToInt(), card.height.roundToInt()))
      layout(width, max(glass.height, card.bottom.roundToInt())) {
        glass.place(0, 0)
        header.place(s.px(geometry.left + geometry.titleInset).roundToInt(), 0)
        photo.place(card.left.roundToInt(), card.top.roundToInt())
      }
    }
  }

  /** Il titolo e la frase, con le linee di base della pagina di riferimento. */
  @Composable
  private fun StepScope.Header(geometry: FineGeometry) {
    val s = stage
    val title = stringResource(R.string.fine_title); val subtitle = stringResource(R.string.fine_subtitle)
    val family = MaterialTheme.typography.bodyLarge.fontFamily
    Layout(
      content = {
        BasicText(title, Modifier.semantics { heading() }.apart(), s.headingStyle(geometry.titleSize).copy(lineHeight = s.type(geometry.titleSize)))
        BasicText(subtitle, Modifier.apart(), s.sandStyle(geometry.subtitleSize, FontWeight.SemiBold, 1.35f).copy(fontFamily = family))
      },
      modifier = Modifier.arriving(),
    ) { measurables, constraints ->
      val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
      val t = measurables[0].measure(loose); val u = measurables[1].measure(loose)
      // Col testo grande le lettere salirebbero fin sotto Indietro: il titolo scende, e con lui la scheda.
      val titleY = max(s.px(geometry.titleBaseline).roundToInt() - t[FirstBaseline], s.px(geometry.titleTop).roundToInt())
      val subtitleY = titleY + t[LastBaseline] + s.px(geometry.subtitleGap).roundToInt() - u[FirstBaseline]
      layout(constraints.maxWidth, subtitleY + u[LastBaseline]) { t.place(0, titleY); u.place(0, subtitleY) }
    }
  }

  /** Tutto quello che sta sotto e accanto alla scheda, in un contenitore di vetro solo. */
  @Composable
  private fun StepScope.Glass(geometry: FineGeometry, data: FineData?, open: (String) -> Unit, cardBottom: Float) {
    val s = stage
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
      FluidGlassContainer(Modifier.arriving(), spacing = s.dp(0f), animation = FluidGlassAnimation.None) {
        if (geometry.twoColumns) Columns(geometry, data, open, cardBottom) else Column1(geometry, data, open, cardBottom)
      }
    }
  }

  @Composable
  private fun StepScope.Column1(geometry: FineGeometry, data: FineData?, open: (String) -> Unit, cardBottom: Float) {
    val s = stage
    Column(Modifier.padding(start = s.dp(geometry.left), top = with(s.density) { cardBottom.toDp() }).width(s.dp(geometry.column))) {
      Gain(Modifier.padding(top = s.dp(18f)))
      Store(data, open, wide = false, Modifier.fillMaxWidth().padding(top = s.dp(18f)))
      Heading(s, stringResource(R.string.fine_makers), geometry.headingSize, Modifier.padding(top = s.dp(34f)).apart())
      MakersTabs(s, makers, Modifier.fillMaxWidth().padding(top = s.dp(16f)))
      MakersPanel(s, data, makers, bounded = false, frames, Modifier.fillMaxWidth().padding(top = s.dp(12f)))
      Links(data, open, 56f, Modifier.fillMaxWidth().padding(top = s.dp(12f)))
      Heading(s, stringResource(R.string.fine_replay), geometry.headingSize, Modifier.padding(top = s.dp(34f)).apart())
      Replay(columns = if (s.largeText) 2 else 4, Modifier.fillMaxWidth().padding(top = s.dp(16f)))
      Box(Modifier.size(s.dp(1f), s.dp(44f) + with(s.density) { s.insets.bottom.toDp() }))
    }
  }

  /** Il tablet sdraiato: a sinistra la foto e le frasi, a destra chi crea app, sotto «Rivedi un passo», tutto in uno schermo. */
  @Composable
  private fun StepScope.Columns(geometry: FineGeometry, data: FineData?, open: (String) -> Unit, cardBottom: Float) {
    val s = stage
    val replay = stringResource(R.string.fine_replay)
    Layout(
      content = {
        Gain(Modifier)
        Store(data, open, wide = true, Modifier)
        Heading(s, stringResource(R.string.fine_makers), geometry.headingSize, Modifier.apart())
        MakersTabs(s, makers, Modifier.fillMaxWidth())
        MakersPanel(s, data, makers, bounded = !s.largeText, frames, Modifier.fillMaxWidth())
        Links(data, open, 64f, Modifier.fillMaxWidth())
        Column(Modifier.fillMaxWidth()) {
          Box(Modifier.size(s.dp(1f)).semantics { heading(); contentDescription = replay })
          Replay(columns = if (s.largeText) 4 else 8, Modifier.fillMaxWidth())
        }
      },
    ) { measurables, constraints ->
      val x = s.px(geometry.left).roundToInt(); val rx = s.px(geometry.rightColumnX).roundToInt()
      val left = s.px(geometry.column).roundToInt(); val right = s.px(geometry.rightColumn).roundToInt()
      fun gap(dp: Float) = s.px(dp).roundToInt()
      fun Int.fixed() = Constraints.fixedWidth(this)
      val gain = measurables[0].measure(left.fixed())
      val store = measurables[1].measure(left.fixed())
      val makersTitle = measurables[2].measure(Constraints(maxWidth = (right - gap(64f)).coerceAtLeast(0)))
      val tabs = measurables[3].measure(right.fixed())
      val titleY = gap(geometry.makersBaseline) - makersTitle[FirstBaseline]
      // Col testo grande il titolo di destra va a capo: le schede scendono sotto di lui.
      val tabsY = max(gap(geometry.tabsTop), titleY + makersTitle.height + gap(6f))
      val panelTop = tabsY + tabs.height + gap(14f)
      val panelRoom = (gap(geometry.linksTop - 14f) - panelTop).coerceAtLeast(gap(200f))
      val panel = measurables[4].measure(if (s.largeText) right.fixed() else Constraints.fixed(right, panelRoom))
      val links = measurables[5].measure(right.fixed())
      val steps = measurables[6].measure(s.px(geometry.full).roundToInt().fixed())

      val gainY = cardBottom.roundToInt() + gap(14f)
      val storeY = max(gap(geometry.linksTop), gainY + gain.height + gap(16f))
      val linksY = max(gap(geometry.linksTop), panelTop + panel.height + gap(14f))
      // Fra la riga dello Store e «Rivedi un passo» la pagina lascia 8 dp: con di piu' non sta in uno schermo.
      val stepsY = max(gap(geometry.stepsTop), max(storeY + store.height, linksY + links.height) + gap(8f))
      layout(constraints.maxWidth, stepsY + steps.height + gap(20f) + s.insets.bottom) {
        gain.place(x, gainY); store.place(x, storeY)
        makersTitle.place(rx, titleY); tabs.place(rx, tabsY); panel.place(rx, panelTop); links.place(rx, linksY)
        steps.place(x, stepsY)
      }
    }
  }

  @Composable
  private fun StepScope.Gain(modifier: Modifier) {
    val apps = stringResource(
      R.string.fine_apps, stringResource(R.string.fine_app_1), stringResource(R.string.fine_app_2),
      stringResource(R.string.fine_app_3), stringResource(R.string.fine_app_4),
    )
    GainWords(stage, stringResource(R.string.fine_gain), apps, Modifier.apart(), modifier)
  }

  @Composable
  private fun StepScope.Store(data: FineData?, open: (String) -> Unit, wide: Boolean, modifier: Modifier) =
    StoreButton(stage, stringResource(R.string.fine_store), stringResource(R.string.fine_store_line), wide, { data?.let { open(it.store) } }, Modifier.apart(), modifier)

  @Composable
  private fun StepScope.Links(data: FineData?, open: (String) -> Unit, height: Float, modifier: Modifier) = LinkButtons(
    stage, stringResource(R.string.fine_github), stringResource(R.string.fine_docs), height,
    { data?.let { open(it.repository) } }, { data?.let { open(it.documentation) } }, modifier,
  )

  /** «Rivedi un passo»: otto simboli col nome. */
  @Composable
  private fun StepScope.Replay(columns: Int, modifier: Modifier) {
    val s = stage
    Column(modifier.panel(s.round(28f)).padding(horizontal = s.dp(8f), vertical = s.dp(8f))) {
      Step.entries.dropLast(1).chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
          row.forEach { to ->
            val name = stringResource(nameOf(to))
            Column(
              Modifier.weight(1f).heightIn(min = s.dp(if (columns == 8) 82f else 96f))
                .fluidPressable(onClick = { goTo(to) }, role = androidx.compose.ui.semantics.Role.Button)
                .padding(horizontal = s.dp(2f), vertical = s.dp(14f)),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              FluidIcon(StepIcons.of(to), null, size = s.dp(28f))
              BasicText(
                name, Modifier.padding(top = s.dp(8f)),
                TextStyle(LocalContentColor.current, s.type(14f), FontWeight.SemiBold, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily, textAlign = TextAlign.Center),
              )
            }
          }
          repeat(columns - row.size) { Box(Modifier.weight(1f)) }
        }
      }
    }
  }

  /**
   * Scorrendo, la sabbia copre i testi sotto la barra di stato con una sfumatura. Indietro e Aspetto restano fermi, quindi la sfumatura copre
   * anche la loro riga: nessuna scritta si vede toccarli.
   */
  @Composable
  private fun StepScope.TopFade(scroll: EndScroll) {
    val s = stage
    val places = remember(s) { ChromePlaces(s) }
    val sand = remember { sandColor(SandPalette.look(Step.Engine, 12f).colors) }
    Box(
      Modifier.fillMaxSize().drawBehind {
        val a = (scroll.value / s.px(24f)).coerceIn(0f, 1f) * presence
        if (a <= 0f) return@drawBehind
        val solid = s.px(places.backY + ChromePlaces.Radius); val end = solid + s.px(22f)
        drawRect(Brush.verticalGradient(0f to sand, solid / end to sand.copy(alpha = .97f), 1f to sand.copy(alpha = 0f), endY = end), Offset.Zero, Size(size.width, end), a)
      },
    )
  }

  /**
   * Coi tre tasti di Android la sabbia copre la pagina anche in basso. Li' sotto scorrono insieme pannelli scuri e sabbia chiara, e nessun colore dei
   * tasti andrebbe bene per tutti e due. La maniglia dei gesti e' sottile, e il suo colore lo sceglie Android guardando la pagina: li' non serve.
   */
  @Composable
  private fun StepScope.BottomFade() {
    val s = stage
    if (s.lift <= 0f) return
    val sand = remember { sandColor(SandPalette.look(Step.Engine, 12f).colors) }
    Box(
      Modifier.fillMaxSize().drawBehind {
        val a = presence
        if (a <= 0f) return@drawBehind
        val top = size.height - s.insets.bottom - s.px(22f)
        drawRect(Brush.verticalGradient(0f to sand.copy(alpha = 0f), s.px(22f) / (size.height - top) to sand.copy(alpha = .97f), 1f to sand, startY = top, endY = size.height), Offset(0f, top), Size(size.width, size.height - top), a)
      },
    )
  }

  /** Aspetto, licenze e aggiornamento: un tasto solo, in alto a destra, di fronte a Indietro. */
  @Composable
  private fun StepScope.AppearanceButton() {
    val s = stage
    val places = remember(s) { ChromePlaces(s) }
    val name = stringResource(R.string.aspetto_open)
    FluidGlassIconButton(
      onClick = { openAppearance() }, size = s.dp(56f),
      modifier = Modifier.layout { m, _ ->
        val p = m.measure(Constraints())
        layout(0, 0) { p.place((s.px(places.right - ChromePlaces.Radius) - p.width / 2f).roundToInt(), (s.px(places.backY) - p.height / 2f).roundToInt()) }
      }.arriving().semantics { contentDescription = name }.apart(),
      content = {
        Box(Modifier.matchParentSize(), Alignment.Center) { FluidIcon(FluidIcons.Palette, null, size = s.dp(24f)) }
      },
    )
  }
}

/** Il colore della sabbia della fine, dai numeri lineari della tavolozza. */
private fun sandColor(c: FloatArray) =
  Color(c[0].coerceIn(0f, 1f).pow(1f / 2.2f), c[1].coerceIn(0f, 1f).pow(1f / 2.2f), c[2].coerceIn(0f, 1f).pow(1f / 2.2f))

private fun Rect.closeTo(other: Rect) = abs(left - other.left) < 1.5f && abs(top - other.top) < 1.5f && abs(width - other.width) < 1.5f && abs(height - other.height) < 1.5f
