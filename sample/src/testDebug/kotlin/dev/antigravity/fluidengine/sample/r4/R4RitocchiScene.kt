package dev.antigravity.fluidengine.sample.r4

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.account.PeopleRowEntry
import dev.antigravity.fluidengine.account.PeopleRowKind
import dev.antigravity.fluidengine.account.ShareKind
import dev.antigravity.fluidengine.account.SharedItem
import dev.antigravity.fluidengine.account.ui.FluidAttribution
import dev.antigravity.fluidengine.account.ui.FluidSharedWithYou
import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsConfig
import dev.antigravity.fluidengine.diagnostics.testing.FluidDiagnosticsTesting
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCenter
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyChannelInfo
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyDigestInfo
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyFix
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyHealth
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyLiveState
import dev.antigravity.fluidengine.foundation.notify.FluidNotifySettings
import dev.antigravity.fluidengine.foundation.notify.FluidReminderDelivery
import dev.antigravity.fluidengine.foundation.notify.FluidReminderInfo
import dev.antigravity.fluidengine.sample.novita.F8p18Files
import dev.antigravity.fluidengine.sample.novita.F8p18Section
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidTextSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import org.robolectric.Shadows.shadowOf

// R4 · ritocchi: le scene comuni alle prove e alle catture. Usano solo API che c'erano gia', cosi' le stesse scene
// girano sul codice di prima (le catture «prima», le prove rosse) e su quello corretto.

internal typealias R4Rule = AndroidComposeTestRule<*, ComponentActivity>

/** Orologio fermo: un fotogramma alla volta, con il looper e le scritture dello stato. */
internal fun R4Rule.advance(ms: Long) {
  var left = ms
  while (left > 0) {
    Snapshot.sendApplyNotifications()
    mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    left -= 16
  }
}

/** Aspetta [condition] per al più un minuto di tempo vero: i file di prova si scrivono in sottofondo. */
internal fun R4Rule.waitFor(what: String, condition: () -> Boolean) {
  val deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos()
  while (System.nanoTime() < deadline) {
    if (condition()) return
    advance(32)
    Thread.sleep(5)
  }
  throw AssertionError("non è successo: $what")
}

/** La pagina nel tema dell'engine, con il posto dei fogli. */
internal fun R4Rule.scene(dark: Boolean = false, fontScale: Float? = null, content: @Composable () -> Unit) {
  setContent {
    FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
      dynamicColorEnabled = false) }) {
      val host = rememberFluidGlassModalHostState()
      val density = LocalDensity.current
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalDensity provides if (fontScale == null) density else Density(density.density, fontScale),
      ) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }
}

// --- le notifiche ---------------------------------------------------------------------------------------------------

internal class R4Center(focus: Boolean = true, private val opens: Boolean = false) : FluidNotifyCenter {
  override val settings = MutableStateFlow(
    FluidNotifySettings(
      notificationsAllowed = true,
      channels = listOf(FluidNotifyChannelInfo("circolari", "Circolari", "Le comunicazioni della scuola")),
      digest = FluidNotifyDigestInfo(enabled = false, times = listOf(8 * 60, 18 * 60)),
      live = FluidNotifyLiveState.Allowed,
      focusActive = focus,
    ),
  )
  override val reminders = MutableStateFlow(emptyList<FluidReminderInfo>())
  override val deliveries = MutableStateFlow(emptyList<FluidReminderDelivery>())
  override val health = MutableStateFlow(FluidNotifyHealth())
  override fun refresh() = Unit
  override fun setChannelInDigest(channelId: String, inDigest: Boolean) = Unit
  override fun setDigest(enabled: Boolean, times: List<Int>) = Unit
  override fun cancelReminder(id: String) = Unit
  override fun open(fix: FluidNotifyFix): Boolean = opens
}

// --- la diagnostica -------------------------------------------------------------------------------------------------

internal fun diagnosticsWith(crashes: Int): FluidDiagnostics {
  val app = ApplicationProvider.getApplicationContext<android.app.Application>()
  val diagnostics = FluidDiagnosticsTesting.create(app, FluidDiagnosticsConfig("Fluid Glass"))
  repeat(crashes) { FluidDiagnosticsTesting.recordCrash(diagnostics, IllegalStateException("prova $it")) }
  return diagnostics
}

// --- lo sfoglia-file della galleria ---------------------------------------------------------------------------------

/** La scena «Sfoglia i file» vera. Il PDF gigante (PdfDocument, che al PC non gira) si dichiara gia' fatto. */
@Composable
internal fun R4BrowserScene() {
  F8p18Section.scenes.first { it.id == "sfoglia-file" }.content {}
}

internal fun prepareBrowserLibrary(activity: ComponentActivity) {
  val documents = F8p18Files.documents(activity).apply { mkdirs() }
  File(documents, F8p18Files.GiantName).takeIf { !it.exists() }?.writeText("%PDF-1.4 finto")
  File(documents, ".manuale-${F8p18Files.GiantPages}").takeIf { !it.exists() }?.writeText("")
}

// --- il visore ------------------------------------------------------------------------------------------------------

/** Un foglio finto: bianco con delle righe, perche' il vetro abbia qualcosa sotto. */
private fun paper(page: Int): Bitmap {
  val bitmap = Bitmap.createBitmap(330, 467, Bitmap.Config.ARGB_8888)
  val canvas = android.graphics.Canvas(bitmap)
  canvas.drawColor(AndroidColor.WHITE)
  val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
  paint.color = AndroidColor.rgb(54, 110, 162)
  canvas.drawRect(0f, 0f, 330f, 54f, paint)
  paint.color = AndroidColor.rgb(90, 90, 96)
  for (line in 0 until 22) canvas.drawRect(28f, 82f + line * 17f, 300f - (line * 37 + page * 11) % 90, 88f + line * 17f, paint)
  return bitmap
}

@Composable
internal fun R4Pdf(files: Int, initial: Int = 0, pages: Int = 6) {
  val source = remember {
    object : FluidPageSource {
      override val count = pages
      override suspend fun size(index: Int) = IntSize(330, 467)
      override suspend fun render(index: Int, target: IntSize) = paper(index).asImageBitmap()
    }
  }
  val content = remember { FluidViewerContent.Pages(source) }
  val info = remember { FluidViewerInfo(FluidFileInfo("Quaderno di campo.pdf", "application/pdf", 2_400_000, FluidFileKind.Pdf)) }
  FluidViewerInfoProvider({ info }) {
    FluidFileViewer(files, initial = initial, content = { content }, modifier = Modifier.fillMaxSize())
  }
}

/** I file senza pagine: ognuno passa da un ramo diverso del sottotitolo del visore. */
internal enum class R4Kind(val fileName: String, val mime: String?, val kind: FluidFileKind) {
  Photo("Faro al tramonto.jpg", "image/jpeg", FluidFileKind.Image),
  Archive("Progetto.zip", "application/zip", FluidFileKind.Archive),
  Text("Appunti.txt", "text/plain", FluidFileKind.Text),
  Unknown("Scena.blend", null, FluidFileKind.Other),
}

/** Una foto finta: il cielo del tramonto, il mare e il faro, perche' il vetro abbia qualcosa sotto. */
private fun lighthouse(): Bitmap {
  val bitmap = Bitmap.createBitmap(360, 540, Bitmap.Config.ARGB_8888)
  val canvas = android.graphics.Canvas(bitmap)
  val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
  paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, 360f, AndroidColor.rgb(54, 74, 128),
    AndroidColor.rgb(244, 158, 92), android.graphics.Shader.TileMode.CLAMP)
  canvas.drawRect(0f, 0f, 360f, 360f, paint)
  paint.shader = null
  paint.color = AndroidColor.rgb(34, 62, 88)
  canvas.drawRect(0f, 360f, 360f, 540f, paint)
  paint.color = AndroidColor.rgb(238, 232, 220)
  canvas.drawRect(210f, 190f, 252f, 372f, paint)
  paint.color = AndroidColor.rgb(176, 62, 50)
  canvas.drawRect(210f, 238f, 252f, 272f, paint)
  canvas.drawRect(202f, 166f, 260f, 192f, paint)
  return bitmap
}

/** Il visore vero su file tutti di [kind]. Senza [named] l'app non dice il nome del file. */
@Composable
internal fun R4File(kind: R4Kind, files: Int, initial: Int = 0, named: Boolean = true) {
  val content = remember(kind) {
    when (kind) {
      R4Kind.Photo -> {
        val picture = lighthouse().asImageBitmap()
        FluidViewerContent.Image(360f / 540f) { Image(picture, null, Modifier.fillMaxSize()) }
      }
      R4Kind.Archive -> FluidViewerContent.Custom { Box(Modifier.fillMaxSize()) }
      R4Kind.Text -> FluidViewerContent.Text(object : FluidTextSource {
        override suspend fun readLines(start: Int, count: Int) =
          List(40) { "riga ${it + 1} degli appunti" }.drop(start).take(count)
      })
      R4Kind.Unknown -> FluidViewerContent.Unknown(FluidFileInfo(kind.fileName, kind.mime, 48_000, kind.kind))
    }
  }
  val info = remember(kind) { FluidViewerInfo(FluidFileInfo(kind.fileName, kind.mime, 48_000, kind.kind)) }
  val viewer: @Composable () -> Unit = {
    FluidFileViewer(files, initial = initial, content = { content }, modifier = Modifier.fillMaxSize())
  }
  if (named) FluidViewerInfoProvider({ info }, viewer) else viewer()
}

// --- le persone -----------------------------------------------------------------------------------------------------

private val Alessio = PeopleRowEntry("p-1", PeopleRowKind.PERSON, "Alessio", "A", "AAAA", true)
private val Marta = PeopleRowEntry("p-2", PeopleRowKind.PERSON, "Marta", "M", "BBBB", false)

internal val R4Shared = listOf(
  SharedItem("s1", Alessio, ShareKind.LINK, "Itinerario del weekend", "https://example.com/a", 1_000_000_000L),
  SharedItem("s2", Marta, ShareKind.COPY, "Appunti di fisica", "x", 1_000_000_000L - 86_400_000L),
  SharedItem("s3", Alessio, ShareKind.LIVE, "Lista della spesa", "y", 1_000_000_000L - 3 * 86_400_000L),
)

@Composable
internal fun R4SharedPage() {
  FluidScreen(title = "Note") {
    item { FluidSharedWithYou(R4Shared, onOpen = {}, now = 1_000_000_000L, onAttribution = { _, _ -> }) }
    item { FluidAttribution(Alessio, onAction = {}) }
  }
}
