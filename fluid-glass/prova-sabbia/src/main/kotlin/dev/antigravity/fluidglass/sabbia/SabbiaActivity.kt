package dev.antigravity.fluidglass.sabbia

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Ripple
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.Stone
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.world.SandOptions
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Il banco della sabbia. Aperta dall'icona mostra i cursori; aperta con l'extra `misura` misura da sola e scrive il risultato.
 *
 * | extra | valori |
 * |---|---|
 * | `misura` | `sessione` (tutto, con le pause), `dispositivo` (il lavoro vero, nove minuti, uguale su telefono e tablet), oppure `base`, `telefono`, `vetro`, `vetrotelefono`, `scorciatoie`, `prova`, anche piu' d'uno con la virgola |
 * | `calore` | minuti di fila di una scena sola, dopo i giri |
 * | `finestraPiena` | `true`: misura anche dentro una finestra, se e' grande quanto lo schermo; lo scrive nella nota |
 * | `scena` | quale, per `calore`: il nome di un caso, di serie `2 sole` |
 */
class SabbiaActivity : ComponentActivity() {
  private var avvio by mutableStateOf<Intent?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    veloce()
    avvio = intent
    setContent { FluidTheme(EngineSettings()) { avvio?.let { Contenuto(it) } } }
  }

  override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); avvio = intent }

  /** Nessuno tocca lo schermo: senza chiederlo, Android potrebbe scendere sotto i 120. */
  private fun veloce() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val d = display ?: return; val ora = d.mode
    val migliore = d.supportedModes.filter { it.physicalWidth == ora.physicalWidth && it.physicalHeight == ora.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
    window.attributes = window.attributes.apply { preferredDisplayModeId = migliore.modeId }
    if (Build.VERSION.SDK_INT >= 35) window.decorView.requestedFrameRate = migliore.refreshRate
  }

  @Composable
  private fun Contenuto(intent: Intent) {
    val banco = remember { Banco() }; val mondo = remember { arrayOfNulls<Pair<SandWorld, IntSize>>(1) }
    val giri = remember(intent) { Casi.giri(intent.getStringExtra("misura").orEmpty()) }; val minuti = remember(intent) { intent.getIntExtra("calore", 0) }
    if (giri.isEmpty() && minuti <= 0) { Prova(); return }
    var finito by remember(intent) { mutableStateOf(false) }
    LaunchedEffect(intent) {
      barre(false)
      Misura(this@SabbiaActivity, banco, intent.getBooleanExtra("finestraPiena", false)) { mondo[0] }.corri(giri, minuti, intent.getStringExtra("scena").orEmpty())
      finito = true; barre(true)
    }
    Palco(banco) { w, s -> mondo[0] = w to s }
    if (finito) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Finito. I numeri sono nel file.", Modifier.background(Color.Black).padding(24.dp), Color.White) }
  }

  private fun barre(si: Boolean) {
    val c = WindowCompat.getInsetsController(window, window.decorView)
    c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if (si) c.show(WindowInsetsCompat.Type.systemBars()) else c.hide(WindowInsetsCompat.Type.systemBars())
  }

  companion object {
    /** Un tablet si misura sdraiato, un telefono in piedi: e' il verso in cui si guarda l'app. */
    fun largo(a: Activity) = a.resources.configuration.smallestScreenWidthDp >= 600

    fun orienta(a: Activity, f: Formato) {
      a.requestedOrientation = if (f == Formato.Intero && largo(a)) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
  }
}

/** La sabbia di un caso, a tutto schermo o nella finestra da telefono, con sopra (se serve) una goccia vera dell'engine. */
@Composable
private fun Palco(banco: Banco, pronto: (SandWorld, IntSize) -> Unit) {
  val vera = LocalDensity.current
  val telefono = banco.formato == Formato.Telefono; val density = if (telefono) Density(3f) else vera
  Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
    CompositionLocalProvider(LocalDensity provides density) {
      key(telefono) {
        val assets = LocalContext.current.assets
        val world = remember(density.density) { SandWorld(density.density, assets = assets) { banco.opzioni } }
        var size by remember { mutableStateOf(IntSize.Zero) }
        Box((if (telefono) Modifier.requiredSize(360.dp, 780.dp) else Modifier.fillMaxSize()).onSizeChanged { size = it; pronto(world, it) }) {
          if (size != IntSize.Zero) Scena(banco, world, size)
        }
      }
    }
  }
}

@Composable
private fun Scena(banco: Banco, world: SandWorld, size: IntSize) {
  val copione = remember(world, size) { Copione(banco, world, size) }; val fondale = rememberGlassBackdrop()
  Spacer((if (banco.vetro) Modifier.fillMaxSize().glassBackdropSource(fondale) else Modifier.fillMaxSize()).drawBehind {
    val c = banco.caso
    if (c.moto == Moto.Nero) drawRect(Color.Black) else if (c.moto == Moto.Vuoto) {
      // Il metro: quanto costa un fotogramma che non disegna quasi niente.
      drawRect(Color(0xFFFFEDC6)); val g = copione.goccia(); drawCircle(Color(0xFFB3201C), g.width / 2f, g.center)
    } else with(world) { draw(c.da, c.a, copione.front, copione) }
  })
  if (banco.vetro && banco.caso.moto != Moto.Nero) {
    val m = remember(banco.caso, size) { copione.misuraGoccia() }; val d = LocalDensity.current
    Box(Modifier.offset { copione.goccia().let { IntOffset((it.center.x - m.width / 2f).roundToInt(), (it.center.y - m.height / 2f).roundToInt()) } }
      .size(with(d) { m.width.toDp() }, with(d) { m.height.toDp() }).fluidGlass(FluidGlass.Clear, FluidCapsuleShape, fondale))
  }
}

// --- la schermata con i cursori

/** Gli ingressi della sabbia, uno per cursore. */
private class Cursori : WorldInput {
  var passo by mutableIntStateOf(0)
  var ora by mutableFloatStateOf(7.5f)
  var luceX by mutableFloatStateOf(-1f)
  var luceY by mutableFloatStateOf(.3f)
  var onde by mutableFloatStateOf(0f)
  var vetroX by mutableFloatStateOf(0f)
  var vetroY by mutableFloatStateOf(0f)
  var quanti by mutableFloatStateOf(1f)
  var fronte by mutableFloatStateOf(1f)
  var luogo by mutableIntStateOf(-1)
  var quantoLuogo by mutableFloatStateOf(1f)
  var opzioni by mutableStateOf(SandOptions())
  var scorre by mutableFloatStateOf(0f)
  var confronto by mutableFloatStateOf(0f)

  var size by mutableStateOf(IntSize.Zero); var world: SandWorld? = null
  val a get() = Step.entries[passo]
  private val layout get() = world!!.layout(size)
  private val d get() = layout.pxPerDp

  override val stones: List<Stone> get() = (if (layout.landscape) Pose.tablet else Pose.telefono).getValue(a).let { it.take((it.size * quanti).roundToInt()) }.mapIndexed { i, p ->
    val kx = layout.width / (if (layout.landscape) 1205f else 360f); val ky = layout.height / (if (layout.landscape) 753f else 780f); val k = minOf(kx, ky)
    val mosso = if (i == (if (a == Step.Split) 1 else 0)) Offset(vetroX * size.width, vetroY * size.height) else Offset.Zero
    Stone(Offset(p.x * kx, p.y * ky) * d + mosso, androidx.compose.ui.geometry.Size(p.w * k, p.h * k) * d, p.r * k * d, List(i) { p.b * k * d })
  }
  override val hour get() = ora
  override val scroll get() = scorre * size.height
  override val light: Offset? get() = if (luceX >= 0f) Offset(luceX * size.width, luceY * size.height) else stones.firstOrNull()?.center
  override val ripples: List<Ripple> get() = if (onde <= 0f) emptyList() else listOf(Ripple(Offset(size.width * .25f, size.height * .3f), onde * 2.6f, 1f), Ripple(Offset(size.width * .8f, size.height * .65f), onde * 1.3f, .7f))
  override val trace: ImageBitmap? = null
  override val place: PlaceFrame? get() = if (luogo < 0) null else {
    val w = size.width * quantoLuogo; val h = size.height * quantoLuogo
    PlaceFrame(listOf(PlaceView(listOf("duna", "cratere", "costa")[luogo], ora, Rect(Offset((size.width - w) / 2, (size.height - h) / 2), androidx.compose.ui.geometry.Size(w, h)), if (quantoLuogo > .98f) 0f else minOf(w, h) / 2f)))
  }
}

@Composable
private fun Prova() {
  val c = remember { Cursori() }; val context = LocalContext.current; val density = LocalDensity.current.density
  val world = remember(density) { SandWorld(density, assets = context.assets) { c.opzioni } }; c.world = world
  var aperto by remember { mutableStateOf(true) }
  LaunchedEffect(c.size, c.passo, c.opzioni, c.luogo) { if (c.size != IntSize.Zero) { world.prepare(c.a, c.size); if (c.luogo >= 0) world.prepare(Step.Place, c.size) } }
  val nome = c.a.key + if (c.size.width > c.size.height) "1" else "0"
  val riferimento by produceState<ImageBitmap?>(null, nome) { value = withContext(Dispatchers.IO) { runCatching { context.assets.open("riferimento/$nome.webp").use { BitmapFactory.decodeStream(it).asImageBitmap() } }.getOrNull() } }
  Box(Modifier.fillMaxSize().onSizeChanged { c.size = it }) {
    if (c.size != IntSize.Zero) Spacer(Modifier.fillMaxSize().drawBehind {
      val da = Step.entries[(c.passo - 1).coerceAtLeast(0)]
      val f = if (c.fronte < 1f && da != c.a) Front(Offset(size.width * .7f, size.height * .45f), c.fronte) else null
      with(world) { draw(da, c.a, f, c) }
    })
    riferimento?.let { r -> if (c.confronto > 0f) Image(r, null, Modifier.fillMaxSize().drawWithContent { clipRect(right = size.width * c.confronto) { this@drawWithContent.drawContent() } }, contentScale = ContentScale.FillBounds) }
    Column(Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(12.dp).width(330.dp).background(Color(0xCC000000), RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 8.dp)) {
      Tasto(if (aperto) "Nascondi i cursori" else "Cursori", false) { aperto = !aperto }
      if (aperto) Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        Cursore("Passo ${c.passo + 1}, ${c.a.key}", c.passo.toFloat(), 0f..8f, 7) { c.passo = it.roundToInt() }
        Cursore("Pagina a sinistra, nostra a destra", c.confronto, 0f..1f) { c.confronto = it }
        Cursore("Ora ${c.ora.testo(1)}", c.ora, 0f..24f) { c.ora = it }
        Cursore("Fronte dal passo prima", c.fronte, 0f..1f) { c.fronte = it }
        Cursore("Vetro, di lato", c.vetroX, -.5f..(.5f)) { c.vetroX = it }; Cursore("Vetro, in alto e in basso", c.vetroY, -.5f..(.5f)) { c.vetroY = it }
        Cursore("Quanti vetri", c.quanti, 0f..1f) { c.quanti = it }
        if (c.a == Step.Engine) Cursore("Scorri la fine", c.scorre, 0f..1f) { c.scorre = it }
        Cursore("Onde", c.onde, 0f..1f) { c.onde = it }
        Cursore("Luce di lato (tutta a sinistra: dal vetro)", c.luceX, -.05f..1f) { c.luceX = it }; Cursore("Luce in alto e in basso", c.luceY, 0f..1f) { c.luceY = it }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { listOf("Nessun luogo", "Duna", "Cratere", "Costa").forEachIndexed { i, t -> Tasto(t, c.luogo == i - 1) { c.luogo = i - 1 } } }
        if (c.luogo >= 0) Cursore("Luogo, dalla goccia allo schermo", c.quantoLuogo, .15f..1f) { c.quantoLuogo = it }
        val o = c.opzioni
        Text("Scorciatoie", Modifier.padding(top = 12.dp), Color.White, fontSize = 14.sp)
        Tasto("Altezza a un terzo", o.heightDivisor == 3) { c.opzioni = o.copy(heightDivisor = if (o.heightDivisor == 3) 2 else 3) }
        Tasto("Cinque passi d'ombra", o.shadowSteps == 5) { c.opzioni = o.copy(shadowSteps = if (o.shadowSteps == 5) 9 else 5) }
        Tasto("Un livello di rumore", o.noiseLevels == 1) { c.opzioni = o.copy(noiseLevels = if (o.noiseLevels == 1) 2 else 1) }
        Tasto("Solo il riquadro attorno al vetro", o.patchOnly) { c.opzioni = o.copy(patchOnly = !o.patchOnly) }
        Tasto("Risoluzione a tre quarti", o.scale < 1f) { c.opzioni = o.copy(scale = if (o.scale < 1f) 1f else .75f) }
        Tasto("Un programma solo per tutto", o.singleProgram) { c.opzioni = o.copy(singleProgram = !o.singleProgram) }
      }
    }
  }
}

@Composable
private fun Cursore(nome: String, valore: Float, fra: ClosedFloatingPointRange<Float>, passi: Int = 0, cambia: (Float) -> Unit) {
  Text(nome, Modifier.padding(top = 8.dp), Color.White, fontSize = 13.sp); Slider(valore, cambia, valueRange = fra, steps = passi)
}

@Composable
private fun Tasto(nome: String, acceso: Boolean, tocca: () -> Unit) {
  Text((if (acceso) "● " else "") + nome, Modifier.clickable(onClick = tocca).padding(vertical = 12.dp), if (acceso) Color(0xFFFFC85A) else Color.White, fontSize = 14.sp)
}
