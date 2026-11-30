package dev.antigravity.fluidengine.sample.novita

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.aria.FluidAriaMark
import dev.antigravity.fluidengine.aiui.aria.FluidAriaMarkDefaults
import dev.antigravity.fluidengine.aiui.aria.FluidAriaShadow
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAriaStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.GalleryPage
import dev.antigravity.fluidengine.sample.R
import dev.antigravity.fluidengine.sample.TryArea
import dev.antigravity.fluidengine.sample.TryItem
import dev.antigravity.fluidengine.sample.TryTarget
import dev.antigravity.fluidengine.sample.material.diagnosticHost
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSliderRow
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.delay

// F9.15 · Aria, la Perla: il logo vivo di Aria (`FluidAriaMark`, in `engine-ai-ui`). Una goccia di vetro liquido che
// cambia forma con quello che Aria sta facendo; le scelte sono quelle di Alessio del 29 novembre 2026 sul prototipo
// (riposo «Compagna», ascolta «Colonne», pensa «Orbita», strumenti «Squadra», risponde «Righe», colore Aurora) e, dal
// secondo giro, finito «Ritorno», errore «Scossone» e l'ombra «Di luce».
//
// Tre scene, e in ognuna **una sola Perla animata** (la regola di Alessio: al massimo un'Aria animata per pagina). La
// seconda è una tavola di Perle ferme (`animated = false`), che non contano. Ogni scena ha il suo fondo: chiaro, scuro
// e foto, col tema forzato dentro il riquadro, perché la Perla si giudica sui tre senza cambiare il tema del telefono.

/** Le scene di F9.15. */
internal val F9p15Section = NewElementSection(
  pack = "F9.15",
  title = "Aria, la Perla",
  detail = "Il logo vivo di Aria: una goccia di vetro liquido con una sagoma per stato, e i passaggi senza un taglio",
  scenes = listOf(
    NewElementScene(
      "aria-perla", "La Perla, stato per stato",
      "PampAI e «Chiedi ad Aria» · A riposo, ascolta, pensa, usa strumenti, risponde, finito, errore: i tasti cambiano " +
        "lo stato e la goccia ci arriva fusa; misura, ombra e voce si regolano qui",
    ) { F9p15PearlScene(it) },
    NewElementScene(
      "aria-perla-misure", "Tutti gli stati in tre misure",
      "La tavola: ogni stato a 96, 36 e 24 dp, fermo; da piccola la Perla ha meno pezzi e non legge lo sfondo",
    ) { F9p15SizesScene(it) },
    NewElementScene(
      "aria-perla-posto", "La Perla al suo posto",
      "In chat sta nella pillola di stato sopra il campo, con la frase accanto; tornando a navigare resta rimpicciolita " +
        "nel posto che la pagina sceglie, col solo logo",
    ) { F9p15PlaceScene(it) },
  ),
)

/** Le voci da provare a mano (in coda a `ToTry.kt`). Una frase sola per voce, come vuole la galleria. */
internal val F9p15TryItems: List<TryItem> = listOf(
  TryItem(
    "f9-15-stati", TryArea.AppParts, "La Perla, stato per stato",
    "Tocca i sette stati uno dopo l'altro, anche in fretta e a metà di un passaggio, e guarda che la goccia cambia forma " +
      "senza mai un taglio, su chiaro, su scuro e sulla foto; poi prova le tre misure, le tre ombre e la voce in «Ascolta».",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › La Perla, stato per stato"),
  ),
  TryItem(
    "f9-15-misure", TryArea.AppParts, "Tutti gli stati in tre misure",
    "Guarda se ogni stato si riconosce anche a 24 dp senza leggere il nome, in chiaro e in scuro, e se «Finito» (la " +
      "piccola accesa) ed «Errore» (rossa, con la piccola scesa) si distinguono dal riposo.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Tutti gli stati in tre misure"),
  ),
  TryItem(
    "f9-15-posto", TryArea.AppParts, "La Perla al suo posto",
    "Passa da «In chat» a «Rimpicciolita» mentre Aria lavora: nella pillola c'è la frase accanto al logo, da " +
      "rimpicciolita c'è solo il logo che continua a mostrare lo stato, e in pagina si muove sempre una Perla sola.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › La Perla al suo posto"),
  ),
  TryItem(
    "f9-15c-respiro", TryArea.AppParts, "Il respiro da piccola e «Finito» da ferma",
    "Nella scena della Perla scegli «Piccola» e poi «Media» e guarda che a riposo respira piano e che con «Gradino basso " +
      "(prova)» si ferma; poi, da piccola, tocca «Finito» con «Movimento ridotto (prova)» acceso e guarda se la goccia " +
      "bianca con l'anello si legge da sola, su chiaro e su scuro.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › La Perla, stato per stato"),
  ),
)

/** I tag delle prove e delle riprese. */
internal object F9p15Tags {
  const val Ground = "f9p15:fondo"
  const val Stage = "f9p15:scena"
  const val Mark = "f9p15:perla"
  const val Status = "f9p15:stato"
  const val Size = "f9p15:misura"
  const val Shadow = "f9p15:ombra"
  const val Voice = "f9p15:voce"
  const val Tour = "f9p15:giro"
  const val Reduced = "f9p15:ridotto"
  const val LowTier = "f9p15:gradino-basso"
  const val Place = "f9p15:posto"
  const val Pill = "f9p15:pillola"
  const val Spot = "f9p15:angolo"
  const val Phrase = "f9p15:frase"

  fun state(state: FluidAriaState): String = "f9p15:stato:${state.name}"

  fun cell(state: FluidAriaState, side: Int): String = "f9p15:tavola:${state.name}:$side"
}

/** Il fondo di una scena: una pagina chiara, una scura, una foto. */
internal enum class F9p15Ground(val label: String) { Light("Chiaro"), Dark("Scuro"), Photo("Foto") }

/** Le tre misure della scena grande. */
internal enum class F9p15Size(val label: String, val side: Dp) {
  Large("Grande", 160.dp),
  Medium("Media", 36.dp),
  Small("Piccola", 24.dp),
}

/** Le tre ombre del secondo giro del prototipo: «Di luce» è quella scelta da Alessio, e quella di serie. */
internal enum class F9p15Shadow(val label: String, val value: FluidAriaShadow) {
  OfLight("Di luce", FluidAriaShadow.OfLight),
  Soft("Leggera", FluidAriaShadow.Soft),
  None("Nessuna", FluidAriaShadow.None),
}

/** Dove sta Aria nella terza scena. */
internal enum class F9p15Place(val label: String) { Chat("In chat"), Shrunk("Rimpicciolita") }

/** Il nome di uno stato sui tasti. */
internal fun FluidAriaState.f9p15Label(): String = when (this) {
  FluidAriaState.Idle -> "Riposo"
  FluidAriaState.Listening -> "Ascolta"
  FluidAriaState.Thinking -> "Pensa"
  FluidAriaState.UsingTools -> "Strumenti"
  FluidAriaState.Answering -> "Risponde"
  FluidAriaState.Done -> "Finito"
  FluidAriaState.Error -> "Errore"
}

/** La frase che in chat sta accanto alla Perla (la scrive la superficie, non il logo). A riposo non c'è. */
internal fun FluidAriaState.f9p15Phrase(): String = when (this) {
  FluidAriaState.Idle -> ""
  FluidAriaState.Listening -> "Ti ascolto"
  FluidAriaState.Thinking -> "Sto pensando…"
  FluidAriaState.UsingTools -> "Guardo nel registro…"
  FluidAriaState.Answering -> "Scrivo la risposta…"
  FluidAriaState.Done -> "Risposta pronta"
  FluidAriaState.Error -> "Non ci sono riuscita"
}

private val StageShape = ContinuousCornerShape(FluidRadius.Group)

private val Homework = listOf(
  "Per lunedì 30 novembre",
  "Matematica · esercizi 12–18 a pagina 214, le equazioni di secondo grado",
  "Italiano · leggere il capitolo 7 e segnare le parole nuove",
  "Scienze · ripassare la cellula: membrana, nucleo, mitocondri",
  "Inglese · unit 4, workbook pagine 36 e 37",
  "Storia · verifica giovedì sulla rivoluzione francese",
  "Arte · portare i colori a tempera e il foglio ruvido",
  "Musica · ascoltare il primo movimento e scrivere tre righe",
  "Geografia · la cartina dei fiumi, da finire a matita",
  "Tecnologia · il progetto del ponte, scala uno a cinquanta",
  "Motoria · scarpe da ginnastica e la borraccia piena",
  "Latino · tradurre le prime sei righe della versione",
  "Fisica · il moto uniforme, problemi 3 e 5",
  "Religione · portare il quaderno",
)

/**
 * Il riquadro della scena: il fondo scelto, col tema forzato (chiaro, o scuro per lo scuro e per la foto), registrato come
 * sorgente del vetro perché la Perla lo pieghi. Sul fondo ci sono righe di testo: è lì che la lente si vede.
 */
@Composable
private fun F9p15Stage(
  ground: F9p15Ground,
  height: Dp,
  modifier: Modifier = Modifier,
  content: @Composable (backdrop: GlassBackdropState) -> Unit,
) {
  val settings = remember(ground) { EngineSettings(themeMode = if (ground == F9p15Ground.Light) ThemeMode.LIGHT else ThemeMode.DARK) }
  FluidTheme(settings = settings, systemBars = false) {
    val backdrop = rememberGlassBackdrop()
    Box(modifier.padding(top = 12.dp).fillMaxWidth().height(height).clip(StageShape).testTag(F9p15Tags.Stage)) {
      Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.background)) {
        if (ground == F9p15Ground.Photo) {
          Image(
            painter = painterResource(R.drawable.viewer_astronaut),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Homework.forEachIndexed { index, line ->
              Text(
                text = line,
                style = if (index == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                fontWeight = if (index == 0) FontWeight.SemiBold else null,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (index == 0) 0.72f else 0.5f),
                maxLines = 1,
                overflow = TextOverflow.Clip,
              )
            }
          }
        }
      }
      content(backdrop)
    }
  }
}

/** I sette tasti degli stati, su due righe: quello acceso è pieno. */
@Composable
private fun F9p15StateButtons(state: FluidAriaState, onState: (FluidAriaState) -> Unit) {
  Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    for (row in FluidAriaState.entries.chunked(4)) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in row) {
          FluidButton(
            text = option.f9p15Label(),
            onClick = { onState(option) },
            modifier = Modifier.weight(1f).testTag(F9p15Tags.state(option)),
            style = if (option == state) FluidButtonStyle.Filled else FluidButtonStyle.Tinted,
            size = FluidButtonSize.Small,
            fillWidth = true,
          )
        }
        // L'ultima riga ha tre tasti: un vuoto tiene le colonne allineate.
        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
      }
    }
  }
}

@Composable
private fun F9p15GroundPicker(ground: F9p15Ground, onGround: (F9p15Ground) -> Unit) {
  FluidSegmentedControl(
    options = F9p15Ground.entries,
    selected = ground,
    onSelect = onGround,
    modifier = Modifier.fillMaxWidth().testTag(F9p15Tags.Ground),
    label = { it.label },
  )
}

// --- La Perla, stato per stato -------------------------------------------------------------------------------------

@Composable
private fun F9p15PearlScene(onBack: () -> Unit) {
  var ground by rememberSaveable { mutableStateOf(F9p15Ground.Dark) }
  var state by rememberSaveable { mutableStateOf(FluidAriaState.Idle) }
  var size by rememberSaveable { mutableStateOf(F9p15Size.Large) }
  var shadow by rememberSaveable { mutableStateOf(F9p15Shadow.OfLight) }
  var voice by rememberSaveable { mutableFloatStateOf(0.6f) }
  var tour by rememberSaveable { mutableStateOf(false) }
  var reduced by rememberSaveable { mutableStateOf(false) }
  var lowTier by rememberSaveable { mutableStateOf(false) }
  val policy = if (reduced) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current
  // F9.15c · «Gradino basso (prova)»: toglie la vita d'ambiente del vetro, come su un dispositivo dove la scala
  // automatica è scesa o col risparmio energetico; da media e da piccola la Perla a riposo smette di respirare. Spento
  // (e uscendo dalla scena) vale il gradino vero: non si tocca niente se l'interruttore non è stato acceso.
  val context = LocalContext.current
  DisposableEffect(lowTier) {
    if (!lowTier) return@DisposableEffect onDispose { }
    val host = context.diagnosticHost()
    FluidGlassDiagnostics.simulateAmbient(host, false)
    onDispose { FluidGlassDiagnostics.simulateAmbient(host, null) }
  }
  // «Fai un giro»: tutti gli stati in fila, per guardare i passaggi senza toccare.
  LaunchedEffect(tour) {
    if (!tour) return@LaunchedEffect
    while (true) {
      for (next in FluidAriaState.entries) {
        state = next
        delay(TourStepMillis)
      }
    }
  }
  CompositionLocalProvider(LocalFluidMotionPolicy provides policy) {
    FluidScreen(title = "Aria, la Perla", subtitle = "F9.15 · aria-perla", onBack = onBack) {
      item(key = "fondo") { F9p15GroundPicker(ground) { ground = it } }
      item(key = "scena") {
        F9p15Stage(ground, height = 320.dp) { backdrop ->
          // La misura cambia con una molla: fra grande, media e piccola i pezzi in più si fondono nella goccia.
          val side by animateDpAsState(size.side, if (reduced) snap() else FluidMotion.smooth(), label = "f9p15-lato")
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            FluidAriaMark(
              state = state,
              modifier = Modifier.testTag(F9p15Tags.Mark),
              size = side,
              level = { voice },
              backdrop = backdrop,
              shadow = shadow.value,
            )
          }
        }
      }
      item(key = "stato") {
        Text(
          text = "${state.f9p15Label()} · TalkBack dice «${FluidAriaStrings().describe(state)}»",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp).testTag(F9p15Tags.Status),
        )
      }
      item(key = "stati") { F9p15StateButtons(state) { state = it; tour = false } }
      item(key = "misura") {
        Column {
          FluidSectionHeader(title = "Misura", detail = "Da piccola la Perla ha meno pezzi e non legge lo sfondo")
          FluidSegmentedControl(
            options = F9p15Size.entries,
            selected = size,
            onSelect = { size = it },
            modifier = Modifier.fillMaxWidth().testTag(F9p15Tags.Size),
            label = { it.label },
          )
        }
      }
      item(key = "ombra") {
        Column {
          FluidSectionHeader(title = "Ombra", detail = "Di serie niente ombra scura: il colore della goccia si posa dal lato opposto alla luce")
          FluidSegmentedControl(
            options = F9p15Shadow.entries,
            selected = shadow,
            onSelect = { shadow = it },
            modifier = Modifier.fillMaxWidth().testTag(F9p15Tags.Shadow),
            label = { it.label },
          )
        }
      }
      item(key = "opzioni") {
        FluidListGroup(Modifier.padding(top = 12.dp)) {
          FluidSliderRow(
            title = "Voce",
            value = voice,
            onValueChange = { voice = it },
            modifier = Modifier.testTag(F9p15Tags.Voice),
            valueLabel = "${(voice * 100).toInt()}%",
            subtitle = "Quanto forte parli: conta in «Ascolta»",
          )
          FluidListDivider()
          FluidToggleRow(
            title = "Fai un giro",
            subtitle = "Tutti gli stati in fila, uno ogni due secondi e mezzo",
            checked = tour,
            onCheckedChange = { tour = it },
            modifier = Modifier.testTag(F9p15Tags.Tour),
          )
          FluidListDivider()
          FluidToggleRow(
            title = "Movimento ridotto (prova)",
            subtitle = "Come «Riduci movimento» del sistema, solo in questa scena: una posa ferma per stato",
            checked = reduced,
            onCheckedChange = { reduced = it },
            modifier = Modifier.testTag(F9p15Tags.Reduced),
          )
          FluidListDivider()
          FluidToggleRow(
            title = "Gradino basso (prova)",
            subtitle = "Come dove il vetro è sceso di livello o col risparmio energetico: da media e da piccola a riposo non respira",
            checked = lowTier,
            onCheckedChange = { lowTier = it },
            modifier = Modifier.testTag(F9p15Tags.LowTier),
          )
        }
      }
      item(key = "nota") {
        FluidSectionFootnote(
          text = "In «Finito» le gocce tornano a casa una alla volta e la piccola resta accesa (da piccola diventa bianca, " +
            "con un anello attorno); in «Errore» la Perla fa di no e resta rossa, a testa bassa. A riposo da grande respira " +
            "sempre, da media e da piccola solo dove il vetro è al livello più alto. Sotto Android 13 è fatta di sagome " +
            "colorate, senza vetro.",
        )
      }
    }
  }
}

// --- Tutti gli stati in tre misure ---------------------------------------------------------------------------------

private val TableSides = listOf(96, 36, 24)

@Composable
private fun F9p15SizesScene(onBack: () -> Unit) {
  var ground by rememberSaveable { mutableStateOf(F9p15Ground.Dark) }
  FluidScreen(title = "Tutti gli stati in tre misure", subtitle = "F9.15 · aria-perla-misure", onBack = onBack) {
    item(key = "fondo") { F9p15GroundPicker(ground) { ground = it } }
    item(key = "tavola") {
      F9p15Stage(ground, height = (FluidAriaState.entries.size * TableRowHeight + 24).dp) { backdrop ->
        Column(Modifier.fillMaxSize().padding(vertical = 12.dp)) {
          for (state in FluidAriaState.entries) {
            Row(Modifier.fillMaxWidth().height(TableRowHeight.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = state.f9p15Label(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.width(78.dp),
              )
              for (side in TableSides) {
                Box(Modifier.weight(if (side == 96) 1.6f else 1f), contentAlignment = Alignment.Center) {
                  // Ferme: una tavola non si anima, e le Perle ferme non contano per la regola «una per pagina».
                  FluidAriaMark(
                    state = state,
                    modifier = Modifier.testTag(F9p15Tags.cell(state, side)),
                    size = side.dp,
                    backdrop = backdrop,
                    animated = false,
                    announce = side == 96,
                  )
                }
              }
            }
          }
        }
      }
    }
    item(key = "nota") {
      FluidSectionFootnote(
        text = "96, 36 e 24 dp. Sono Perle ferme, nella posa in cui ogni stato si legge meglio: è la stessa posa di " +
          "«Riduci movimento».",
      )
    }
  }
}

// --- La Perla al suo posto -----------------------------------------------------------------------------------------

@Composable
private fun F9p15PlaceScene(onBack: () -> Unit) {
  var ground by rememberSaveable { mutableStateOf(F9p15Ground.Dark) }
  var state by rememberSaveable { mutableStateOf(FluidAriaState.UsingTools) }
  var place by rememberSaveable { mutableStateOf(F9p15Place.Chat) }
  FluidScreen(title = "La Perla al suo posto", subtitle = "F9.15 · aria-perla-posto", onBack = onBack) {
    item(key = "fondo") { F9p15GroundPicker(ground) { ground = it } }
    item(key = "posto") {
      FluidSegmentedControl(
        options = F9p15Place.entries,
        selected = place,
        onSelect = { place = it },
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag(F9p15Tags.Place),
        label = { it.label },
      )
    }
    item(key = "scena") {
      F9p15Stage(ground, height = 340.dp) { backdrop ->
        Box(Modifier.fillMaxSize().padding(12.dp)) {
          if (place == F9p15Place.Chat) {
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              // La pillola di stato, subito sopra il campo: il logo piccolo e la frase. La frase dice già lo stato,
              // quindi la Perla qui tace per TalkBack.
              Row(
                Modifier
                  .fluidGlass(FluidGlass.Regular, FluidCapsuleShape, backdrop)
                  .padding(horizontal = 12.dp, vertical = 8.dp)
                  .testTag(F9p15Tags.Pill),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                FluidAriaMark(state = state, modifier = Modifier.testTag(F9p15Tags.Mark), size = 22.dp, announce = false)
                val phrase = state.f9p15Phrase()
                if (phrase.isNotEmpty()) {
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = phrase,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag(F9p15Tags.Phrase),
                  )
                }
              }
              // Il campo resta per scrivere: dentro non c'è il logo (lì sta il «+» degli allegati).
              Box(
                Modifier
                  .fillMaxWidth()
                  .height(52.dp)
                  .fluidGlass(FluidGlass.Regular, FluidCapsuleShape, backdrop)
                  .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart,
              ) {
                Text("Chiedi ad Aria…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          } else {
            // Rimpicciolita: il posto lo sceglie la pagina (qui l'angolo in basso a destra), e c'è solo il logo, che
            // continua a mostrare lo stato. Sta su un tondo di vetro, e ne piega il materiale.
            Box(
              Modifier
                .align(Alignment.BottomEnd)
                .size(56.dp)
                .fluidGlass(FluidGlass.Regular, FluidCapsuleShape, backdrop)
                .testTag(F9p15Tags.Spot),
              contentAlignment = Alignment.Center,
            ) {
              FluidAriaMark(state = state, modifier = Modifier.testTag(F9p15Tags.Mark), size = FluidAriaMarkDefaults.Medium, backdrop = backdrop)
            }
          }
        }
      }
    }
    item(key = "stati") { F9p15StateButtons(state) { state = it } }
    item(key = "nota") {
      FluidSectionFootnote(
        text = "La scritta c'è solo in chat. In ogni momento in pagina c'è una Perla sola: passando da un posto all'altro " +
          "la prima esce e l'altra entra.",
      )
    }
  }
}

private const val TourStepMillis = 2_500L
private const val TableRowHeight = 112
