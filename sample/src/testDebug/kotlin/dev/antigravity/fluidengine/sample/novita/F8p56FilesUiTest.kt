package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.files.FluidFileBrowserTags
import dev.antigravity.fluidengine.files.FluidFileItem
import dev.antigravity.fluidengine.files.FluidFileRow
import dev.antigravity.fluidengine.files.FluidFileTile
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidPinchColumnsState
import dev.antigravity.fluidengine.ui.fluid.FluidPinchRow
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidPinchColumns
import dev.antigravity.fluidengine.ui.fluid.fluidPinchRowOf
import dev.antigravity.fluidengine.ui.fluid.fluidPinchRows
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPinchColumnsState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.56 · Le richieste E-37, E-38 e E-39 di Pampa Archive sui pezzi dello sfoglia-file, col dito vero: la riga con la
 * pressione lunga, le azioni di TalkBack e le cartelle che si scelgono; la tessera con le cartelle che si scelgono, il
 * posto del tasto del menu e l'icona del tipo quando la miniatura non c'è; le file del pizzico riconosciute dalla chiave.
 */
// F8.70: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class F8p56FilesUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private val log = mutableListOf<String>()
  private var accent = Color.Unspecified
  private var thumbSurface = Color.Unspecified

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(500) {
      if (condition()) return
      advance(32)
      Thread.sleep(4)
    }
    throw AssertionError("non è successo: $what")
  }

  /** Una pagina col tema chiaro (colori fissi), l'host dei modali e il dito vero. */
  private fun page(content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        accent = MaterialTheme.colorScheme.primary
        thumbSurface = MaterialTheme.colorScheme.surfaceContainerHigh
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            content()
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
    finger = MaterialFinger(view)
  }

  private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  /** Il nodo che TalkBack legge. */
  private fun merged(tag: String): SemanticsNode = compose.onNodeWithTag(tag).fetchSemanticsNode()

  private fun bounds(tag: String): Rect =
    compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun selectedOf(tag: String): Boolean? = merged(tag).config.getOrNull(SemanticsProperties.Selected)

  private fun tap(at: Offset) {
    finger.down(at)
    advance(48)
    finger.up(at)
    advance(400)
  }

  private fun hold(at: Offset) {
    finger.down(at)
    advance(900)
    finger.up(at)
    advance(400)
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  /** Quanti pixel di [area] (coordinate della finestra) soddisfano [match]. */
  private fun Bitmap.count(area: Rect, match: (Int) -> Boolean): Int {
    var found = 0
    for (y in area.top.toInt().coerceAtLeast(0) until area.bottom.toInt().coerceAtMost(height)) {
      for (x in area.left.toInt().coerceAtLeast(0) until area.right.toInt().coerceAtMost(width)) {
        if (match(getPixel(x, y))) found++
      }
    }
    return found
  }

  private fun distance(a: Int, b: Int): Int = abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) +
    abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) +
    abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b))

  // --- E-37 · La riga --------------------------------------------------------------------------------------------

  @Test fun `E-37 - la riga segue la pressione lunga e TalkBack ha le azioni col loro nome`() {
    val file = FluidFileItem("a", "Alfa.txt", mimeType = "text/plain", sizeBytes = 10)
    page {
      FluidListGroup {
        FluidFileRow(file, Modifier.fillMaxWidth(), onLongClick = { log += "lunga" },
          customActions = listOf(CustomAccessibilityAction("Seleziona") { log += "seleziona"; true })) { log += "tocco" }
        FluidListDivider()
        FluidFileRow(file.copy(id = "come-prima"), Modifier.fillMaxWidth()) { log += "altra" }
      }
    }
    val tag = FluidFileBrowserTags.item("a")
    hold(bounds(tag).center)
    assertEquals(listOf("lunga"), log)
    tap(bounds(tag).center)
    assertEquals(listOf("lunga", "tocco"), log)

    // Un nodo solo, con il nome, il tocco, la pressione lunga e l'azione.
    val row = merged(tag)
    assertTrue(row.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString().startsWith("Alfa.txt"))
    assertTrue(SemanticsActions.OnClick in row.config)
    assertTrue("TalkBack ha la pressione lunga sulla riga", SemanticsActions.OnLongClick in row.config)
    val actions = row.config[SemanticsActions.CustomActions]
    assertEquals(listOf("Seleziona"), actions.map { it.label })
    compose.runOnUiThread {
      actions.single().action()
      row.config[SemanticsActions.OnLongClick].action?.invoke()
    }
    advance(100)
    assertEquals(listOf("lunga", "tocco", "seleziona", "lunga"), log)

    // Senza i parametri nuovi la riga è quella di prima: niente pressione lunga e niente azioni.
    val before = merged(FluidFileBrowserTags.item("come-prima"))
    assertFalse(SemanticsActions.OnLongClick in before.config)
    assertNull(before.config.getOrNull(SemanticsActions.CustomActions))
    hold(bounds(FluidFileBrowserTags.item("come-prima")).center)
    assertEquals("la pressione tenuta resta un tocco", "altra", log.last())
  }

  @Test fun `E-37 - in selezione anche una cartella si sceglie quando la riga lo dice`() {
    val folder = FluidFileItem("c", "Bozze", isFolder = true, childCount = 2)
    var chosen by mutableStateOf(false)
    page {
      FluidListGroup {
        FluidFileRow(folder, Modifier.fillMaxWidth(), selecting = true, selected = chosen, selectable = true) { chosen = !chosen }
        FluidListDivider()
        FluidFileRow(folder.copy(id = "come-prima"), Modifier.fillMaxWidth(), selecting = true, selected = true) {}
      }
    }
    val tag = FluidFileBrowserTags.item("c")
    val before = FluidFileBrowserTags.item("come-prima")
    assertEquals(false, selectedOf(tag))
    assertNull("di serie una cartella non si sceglie", selectedOf(before))
    tap(bounds(tag).center)
    assertEquals(true, selectedOf(tag))
    advance(600)

    // Il segno si vede: il disco dell'accento al posto del segno (da 16 a 40 dp dal bordo della riga).
    val image = capture()
    fun markInk(item: String): Int {
      val row = merged(item).boundsInWindow
      val dp = compose.activity.resources.displayMetrics.density
      return image.count(Rect(row.left + 16 * dp, row.top, row.left + 40 * dp, row.bottom)) { distance(it, accent.toArgb()) < 24 }
    }
    val marked = markInk(tag)
    val plain = markInk(before)
    println("F8p56 segno della cartella: $marked pixel dell'accento con selectable, $plain senza")
    assertTrue("il disco del segno: $marked", marked > 400)
    assertEquals("senza selectable resta lo spazio vuoto", 0, plain)
  }

  // --- E-38 · La tessera -----------------------------------------------------------------------------------------

  @Test fun `F8p144 - i puntini hanno un bersaglio separato sopra il nome del file`() {
    val item = FluidFileItem("modello", "cubo.mtl")
    page {
      FluidFileTile(item, Modifier.width(40.dp), menuButton = {
        Box(
          Modifier.testTag("puntini")
            .fluidPressable(onClick = { log += "menu" }, role = Role.Button)
            .semantics { contentDescription = "…" },
          contentAlignment = Alignment.Center,
        ) { FluidIcon(FluidIcons.MoreHoriz, null) }
      }) { log += "file" }
    }
    val menu = merged("puntini")
    val tile = bounds(FluidFileBrowserTags.item(item.id))
    assertEquals(listOf("…"), menu.config.getOrNull(SemanticsProperties.ContentDescription))
    assertTrue(SemanticsActions.OnClick in menu.config)
    assertTrue("il menu ? sopra la didascalia", menu.boundsInRoot.bottom < tile.bottom)
    val minimum = 48 * compose.activity.resources.displayMetrics.density
    assertTrue("la miniatura stretta riserva al menu tutta l'altezza del bersaglio: " + menu.boundsInRoot,
      menu.boundsInRoot.height >= minimum - 0.5f)
    val description = merged(FluidFileBrowserTags.item(item.id))
      .config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
    assertTrue(description, description.startsWith("cubo.mtl") && !description.contains("…"))
    tap(menu.boundsInRoot.center)
    tap(Offset(tile.center.x, tile.bottom - 12f))
    assertEquals(listOf("menu", "file"), log)
  }

  @Test fun `E-38 - la tessera sceglie le cartelle e ha il posto del tasto del menu da 48 dp`() {
    val folder = FluidFileItem("c", "Bozze", isFolder = true, childCount = 2)
    var selecting by mutableStateOf(false)
    var chosen by mutableStateOf(false)
    page {
      Row(Modifier.padding(top = 80.dp)) {
        FluidFileTile(folder, Modifier.width(120.dp), selecting = selecting, selected = chosen,
          onLongClick = { log += "lunga" }, selectable = true,
          menuButton = {
            Box(Modifier.testTag("menu").fluidPressable(onClick = { log += "menu" }, role = Role.Button)
              .semantics { contentDescription = "Azioni per Bozze" }, contentAlignment = Alignment.Center) {
              FluidIcon(FluidIcons.MoreHoriz, null)
            }
          }) {
          if (selecting) chosen = !chosen else log += "apri"
          Unit
        }
        FluidFileTile(folder.copy(id = "come-prima"), Modifier.width(120.dp), selecting = selecting, selected = true) {}
      }
    }
    val tag = FluidFileBrowserTags.item("c")
    val tile = bounds(tag)
    val menu = bounds("menu")
    val min = 48 * compose.activity.resources.displayMetrics.density
    assertTrue("il bersaglio è almeno di 48 dp: $menu", menu.width >= min - 0.5f && menu.height >= min - 0.5f)
    assertEquals("nell'angolo in alto a destra", tile.right, menu.right, 1f)
    assertEquals(tile.top, menu.top, 1f)

    // TalkBack: il tasto è un elemento a parte col suo nome, la tessera non lo fonde nel proprio.
    val button = merged("menu")
    assertEquals(listOf("Azioni per Bozze"), button.config.getOrNull(SemanticsProperties.ContentDescription))
    assertTrue(SemanticsActions.OnClick in button.config)
    val name = merged(tag).config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
    assertTrue(name, name.startsWith("Bozze, Cartella"))
    assertFalse(name, name.contains("Azioni"))

    // Il tocco sul tasto è suo: non apre, e tenuto non fa la pressione lunga della tessera.
    tap(menu.center)
    assertEquals(listOf("menu"), log)
    hold(menu.center)
    assertFalse("apri" in log)
    assertFalse("lunga" in log)
    // Il resto della tessera fa le sue cose.
    log.clear()
    val body = Offset(tile.center.x, tile.bottom - 20f)
    tap(body)
    assertEquals(listOf("apri"), log)
    hold(body)
    assertEquals(listOf("apri", "lunga"), log)

    // In selezione: il tasto non c'è, la cartella si sceglie; senza `selectable` resta come prima.
    assertNull(selectedOf(tag))
    selecting = true
    advance(600)
    assertFalse("in selezione il tasto del menu non c'è", has("menu"))
    assertEquals(false, selectedOf(tag))
    assertNull("di serie una cartella non si sceglie", selectedOf(FluidFileBrowserTags.item("come-prima")))
    tap(bounds(tag).center)
    assertEquals(true, selectedOf(tag))
  }

  @Test fun `E-38 - senza miniatura c'e' l'icona del tipo, con la miniatura no`() {
    val dir = File(compose.activity.cacheDir, "f8p56-${System.nanoTime()}").apply { mkdirs() }
    val real = File(dir, "appunti.txt").apply { writeText("Il moto rettilineo uniforme\n".repeat(20)) }
    // Un file senza indirizzo non avrà mai una miniatura: prima restava il quadrato vuoto.
    val missing = FluidFileItem("senza", "Preventivo.pdf", mimeType = "application/pdf", sizeBytes = 1200)
    val present = FluidFileItem("con", "appunti.txt", mimeType = "text/plain", sizeBytes = real.length(),
      uri = Uri.fromFile(real))
    page {
      Column {
        Row {
          FluidFileTile(missing, Modifier.width(120.dp)) {}
          FluidFileTile(present, Modifier.width(120.dp)) {}
        }
        FluidListGroup { FluidFileRow(missing.copy(id = "riga"), Modifier.fillMaxWidth()) {} }
      }
    }
    waitFor("la miniatura vera al posto dell'icona") { !has(FluidFileBrowserTags.typeIcon("con")) }
    assertTrue(has(FluidFileBrowserTags.typeIcon("senza")))
    assertTrue("anche nella riga", has(FluidFileBrowserTags.typeIcon("riga")))
    // L'icona cresce con la tessera e resta di 24 dp nella riga.
    val density = compose.activity.resources.displayMetrics.density
    val inTile = bounds(FluidFileBrowserTags.typeIcon("senza"))
    val inRow = bounds(FluidFileBrowserTags.typeIcon("riga"))
    assertEquals(120f * 0.92f * 0.42f * density, inTile.width, 2f)
    assertEquals(24f * density, inRow.width, 1f)

    // E si vede: al centro del quadrato c'è dell'inchiostro, non solo il fondo.
    advance(400)
    val image = capture()
    val tile = merged(FluidFileBrowserTags.item("senza")).boundsInWindow
    val half = 20 * density
    val middle = Offset(tile.center.x, tile.top + tile.width / 2f)
    val ink = image.count(Rect(middle.x - half, middle.y - half, middle.x + half, middle.y + half)) {
      distance(it, thumbSurface.toArgb()) > 48
    }
    println("F8p56 icona del tipo: $ink pixel d'inchiostro al centro del quadrato")
    assertTrue("il quadrato non è vuoto: $ink", ink > 100)
  }

  // --- E-39 · Le file del pizzico ----------------------------------------------------------------------------------

  @Test fun `E-39 - le file del pizzico si riconoscono dalla chiave, a ogni densita'`() {
    lateinit var pinch: FluidPinchColumnsState
    lateinit var list: LazyListState
    page {
      pinch = rememberFluidPinchColumnsState()
      list = rememberLazyListState()
      FluidScreen(title = "Foto", listState = list, itemSpacing = 2.dp, modifier = Modifier.fluidPinchColumns(pinch, list)) {
        item(key = "i:riga-dell-app") { Text("Una riga dell'app") }
        fluidPinchRows(pinch, (0 until 300).toList(), spacing = 2.dp) { i ->
          Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("cella:$i")
            .background(if (i % 2 == 0) Color(0xFF6B8FB4) else Color(0xFFB48F6B)))
        }
      }
    }
    fun rows(): List<Pair<LazyListItemInfo, FluidPinchRow>> =
      list.layoutInfo.visibleItemsInfo.mapNotNull { item -> fluidPinchRowOf(item.key)?.let { item to it } }
    fun at(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot

    for ((density, columns) in listOf(1 to 5, 0 to 3, 2 to 9)) {
      compose.runOnUiThread { pinch.density = density }
      advance(600)
      val shown = rows()
      assertTrue("ci sono file in vista", shown.size >= 2)
      assertTrue("il titolo e la riga dell'app non sono file",
        list.layoutInfo.visibleItemsInfo.any { fluidPinchRowOf(it.key) == null })
      assertEquals(setOf(columns), shown.map { it.second.columns }.toSet())
      val first = shown.first().second.row
      assertEquals((first until first + shown.size).toList(), shown.map { it.second.row })
      // `firstIndex` è la cella più a sinistra della sua fila.
      for ((_, row) in shown.take(2)) {
        assertEquals(at("cella:${row.firstIndex}").y, at("cella:${row.firstIndex + 1}").y, 1f)
        assertTrue(at("cella:${row.firstIndex}").x < at("cella:${row.firstIndex + 1}").x)
        if (row.row > 0) assertTrue(at("cella:${row.firstIndex - 1}").y < at("cella:${row.firstIndex}").y)
      }
    }
  }
}
