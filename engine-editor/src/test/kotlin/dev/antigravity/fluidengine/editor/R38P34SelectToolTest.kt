package dev.antigravity.fluidengine.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.runtime.Composer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · P-34 (`engine-editor`) · Strumento «Seleziona» e maschera PNG:
 * - `FluidEditorMode.Select` ("select") senza trasformare `FluidEditorMode` in enum;
 * - pennello aggiungi e togli, inverti, cancella, annulla/ripristina selezione;
 * - esportazione maschera PNG 8-bit in scala di grigi (bianco ≥ 128 = selezionato) nelle coordinate e
 *   nell'orientamento della foto mostrata, incluso EXIF a 90° e 270°;
 * - fallback solo pennello senza `FluidSubjectSelector` (senza `engine-editor-select`) e su selettore non disponibile;
 * - presenza di «Tocca un oggetto» quando viene passato un `FluidSubjectSelector`, con limite 20 tocchi;
 * - firma JVM precedente di `FluidImageEditor` (7 parametri) preservata.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-xhdpi")
class R38P34SelectToolTest {
  @get:Rule val compose = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val dir = File(context.cacheDir, "r38-p34-select-tool").apply { mkdirs() }
  private val strings = FluidImageEditorStrings()

  @After fun clean() {
    dir.deleteRecursively()
  }

  private fun quadrantsBitmap(w: Int = 400, h: Int = 300): Bitmap {
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    val p = Paint()
    p.color = Color.RED; c.drawRect(0f, 0f, w / 2f, h / 2f, p)
    p.color = Color.GREEN; c.drawRect(w / 2f, 0f, w.toFloat(), h / 2f, p)
    p.color = Color.BLUE; c.drawRect(0f, h / 2f, w / 2f, h.toFloat(), p)
    p.color = Color.WHITE; c.drawRect(w / 2f, h / 2f, w.toFloat(), h.toFloat(), p)
    return b
  }

  private fun jpegWithExif(orientation: Int, name: String): File {
    val file = File(dir, name)
    file.outputStream().use { quadrantsBitmap(400, 300).compress(Bitmap.CompressFormat.JPEG, 95, it) }
    ExifInterface(file.absolutePath).apply {
      setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
      saveAttributes()
    }
    return file
  }

  private fun pngColorType(bytes: ByteArray): Int {
    assertTrue("Intestazione PNG non valida", bytes.size > 26 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte())
    return bytes[25].toInt() and 0xFF
  }

  private fun pngBitDepth(bytes: ByteArray): Int = bytes[24].toInt() and 0xFF

  @Test
  fun modalitaSelectEsisteENonEUnEnum() {
    assertEquals("select", FluidEditorMode.Select.id)
    assertFalse("FluidEditorMode non deve essere un enum (regola 3.11)", FluidEditorMode::class.java.isEnum)
  }

  @Test
  fun pennelloAggiungiTogliInvertiCancellaEStoriaFunzionano() {
    lateinit var state: FluidImageEditorState
    val src = FluidEditorSource.bitmap(quadrantsBitmap(200, 100))
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 200)
      }
    }
    compose.waitUntil(5_000) { state.isReady }

    // 1. Pennello aggiungi al centro (0.5, 0.5).
    compose.runOnIdle {
      state.paintSelectionStroke(listOf(0.45f to 0.5f, 0.55f to 0.5f), add = true, radiusFraction = 0.12f)
    }
    val afterAdd = state.selectionMask
    assertNotNull("La maschera deve esistere dopo un tratto", afterAdd)
    assertTrue(state.hasSelection)
    assertEquals(FluidSelectionOrigin.Brush, state.selectionOrigin)
    assertTrue("Il centro deve essere selezionato", afterAdd!!.isSelected(afterAdd.width / 2, afterAdd.height / 2))
    assertFalse("L'angolo in alto a sinistra non deve essere selezionato", afterAdd.isSelected(2, 2))
    val countAfterAdd = afterAdd.selectedPixelCount
    assertTrue("Conteggio selezionato > 0", countAfterAdd > 0)

    // 2. Pennello togli sul centro: riduce i pixel selezionati.
    compose.runOnIdle {
      state.paintSelectionStroke(listOf(0.5f to 0.5f), add = false, radiusFraction = 0.08f)
    }
    val afterSubtract = state.selectionMask!!
    assertFalse("Il centro cancellato non deve più essere selezionato", afterSubtract.isSelected(afterSubtract.width / 2, afterSubtract.height / 2))
    assertTrue("Togliere deve ridurre i pixel selezionati", afterSubtract.selectedPixelCount < countAfterAdd)

    // 3. Inverti: ciò che era non selezionato diventa selezionato e viceversa.
    compose.runOnIdle { state.invertSelection() }
    val afterInvert = state.selectionMask!!
    assertTrue("Dopo inverti, l'angolo (2,2) diventa selezionato", afterInvert.isSelected(2, 2))
    assertTrue("Dopo inverti, il centro cancellato diventa selezionato", afterInvert.isSelected(afterInvert.width / 2, afterInvert.height / 2))

    // 4. Annulla e ripristina sulla selezione.
    assertTrue(state.canUndoSelection)
    compose.runOnIdle { state.undoSelection() }
    assertFalse("Annullando inverti l'angolo torna non selezionato", state.selectionMask!!.isSelected(2, 2))
    assertTrue(state.canRedoSelection)
    compose.runOnIdle { state.redoSelection() }
    assertTrue("Ripristinando inverti l'angolo torna selezionato", state.selectionMask!!.isSelected(2, 2))

    // 5. Cancella: la selezione si svuota completamente.
    compose.runOnIdle { state.clearSelection() }
    assertFalse("Dopo cancella non c'è selezione", state.hasSelection)
    assertTrue(state.selectionMask == null || state.selectionMask!!.isEmpty)
  }

  private fun verifyExifMask(orientation: Int, label: String, tapX: Float, tapY: Float) = runBlocking {
    val jpg = jpegWithExif(orientation, "$label.jpg")
    val source = FluidEditorSource.uri(Uri.fromFile(jpg))
    lateinit var state: FluidImageEditorState
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, previewMaxSide = 400)
      }
    }
    compose.waitUntil(5_000) { state.isReady }

    // Sorgente grezza 400x300 con EXIF 90°/270° -> foto mostrata dritta 300x400.
    assertEquals("[$label] misure mostrate", 300 to 400, state.sourceSize)

    compose.runOnIdle {
      state.paintSelectionStroke(listOf(tapX to tapY), add = true, radiusFraction = 0.10f)
    }

    val outMask = File(dir, "$label-mask.png")
    val res = state.exportMask(outMask)
    assertEquals("[$label] width maschera esportata", 300, res.width)
    assertEquals("[$label] height maschera esportata", 400, res.height)
    assertEquals("image/png", res.mimeType)
    assertTrue("[$label] file PNG scritto", outMask.length() > 0)

    val bytes = outMask.readBytes()
    assertEquals("[$label] PNG 8-bit", 8, pngBitDepth(bytes))
    assertEquals("[$label] PNG scala di grigi (tipo 0, compatibile P-32/Gemini)", 0, pngColorType(bytes))

    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!
    assertEquals("[$label] bitmap width", 300, decoded.width)
    assertEquals("[$label] bitmap height", 400, decoded.height)

    val pxHit = decoded.getPixel((tapX * 300).toInt(), (tapY * 400).toInt())
    val pxMiss = decoded.getPixel(((1f - tapX) * 300).toInt(), ((1f - tapY) * 400).toInt())
    assertTrue("[$label] punto dipinto deve essere bianco ≥ 128: ${Color.red(pxHit)}", Color.red(pxHit) >= 128)
    assertTrue("[$label] punto opposto deve essere nero < 128: ${Color.red(pxMiss)}", Color.red(pxMiss) < 128)
  }

  @Test
  fun mascheraPngConExif90HaMisuraECoordinateDellaFotoMostrata() =
    verifyExifMask(ExifInterface.ORIENTATION_ROTATE_90, "exif90", 0.25f, 0.25f)

  @Test
  fun mascheraPngConExif270HaMisuraECoordinateDellaFotoMostrata() =
    verifyExifMask(ExifInterface.ORIENTATION_ROTATE_270, "exif270", 0.75f, 0.75f)

  @Test
  fun senzaModuloSelectLoStrumentoSelezionaFunzionaColSoloPennello() {
    lateinit var state: FluidImageEditorState
    val src = FluidEditorSource.bitmap(quadrantsBitmap(200, 120))
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 200)
        FluidImageEditor(state = state, onCancel = {}, onDone = {}, strings = strings)
      }
    }
    compose.waitUntil(5_000) { state.isReady }

    // Apri la scheda «Seleziona».
    compose.onNodeWithTag(FluidImageEditorTags.ModeSelect, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertEquals(FluidEditorMode.Select, state.mode)
    assertEquals(true, compose.onNodeWithTag(FluidImageEditorTags.ModeSelect, useUnmergedTree = true)
      .fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))

    // Senza subjectSelector: ci sono Aggiungi e Togli col pennello, ma NON «Tocca un oggetto».
    compose.onNodeWithTag(FluidImageEditorTags.SelectBrushAdd, useUnmergedTree = true).assertExists()
    compose.onNodeWithTag(FluidImageEditorTags.SelectBrushSubtract, useUnmergedTree = true).assertExists()
    compose.onAllNodesWithTag(FluidImageEditorTags.SelectTapAdd, useUnmergedTree = true).assertCountEquals(0)
    compose.onAllNodesWithTag(FluidImageEditorTags.SelectTapSubtract, useUnmergedTree = true).assertCountEquals(0)

    // MG-18: Inverti e Cancella sono comandi d'azione (Role.Button, niente Selected / ToggleableState).
    val invertCfg = compose.onNodeWithTag(FluidImageEditorTags.SelectInvert, useUnmergedTree = true).fetchSemanticsNode().config
    assertEquals(Role.Button, invertCfg.getOrNull(SemanticsProperties.Role))
    assertFalse(invertCfg.contains(SemanticsProperties.Selected))
    assertFalse(invertCfg.contains(SemanticsProperties.ToggleableState))

    val clearCfg = compose.onNodeWithTag(FluidImageEditorTags.SelectClear, useUnmergedTree = true).fetchSemanticsNode().config
    assertEquals(Role.Button, clearCfg.getOrNull(SemanticsProperties.Role))
    assertFalse(clearCfg.contains(SemanticsProperties.Selected))
    assertFalse(clearCfg.contains(SemanticsProperties.ToggleableState))

    // Inverti dalla UI seleziona tutto, Cancella dalla UI svuota tutto.
    compose.onNodeWithTag(FluidImageEditorTags.SelectInvert, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertTrue("Inverti su maschera vuota seleziona tutta la foto", state.hasSelection)

    compose.onNodeWithTag(FluidImageEditorTags.SelectClear, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertFalse("Cancella svuota la maschera", state.hasSelection)
  }

  @Test
  fun conSubjectSelectorMostraToccaOggettoERipiegaSulPennelloSeFallisce() = runBlocking {
    val prepared = mutableListOf<Pair<Int, Int>>()
    val selector = object : FluidSubjectSelector {
      override suspend fun prepare(image: Bitmap) {
        prepared += image.width to image.height
      }

      override suspend fun select(points: List<FluidSubjectPoint>): FluidSelectionMask {
        val w = 200; val h = 120
        val out = ByteArray(w * h)
        for (y in 20 until 100) for (x in 40 until 160) out[y * w + x] = 255.toByte()
        if (points.any { !it.positive }) {
          for (y in 40 until 80) for (x in 80 until 120) out[y * w + x] = 0
        }
        return FluidSelectionMask.fromAlpha(w, h, out)
      }
    }

    lateinit var state: FluidImageEditorState
    val src = FluidEditorSource.bitmap(quadrantsBitmap(200, 120))
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 200)
        FluidImageEditor(state = state, onCancel = {}, onDone = {}, strings = strings, subjectSelector = selector)
      }
    }
    compose.waitUntil(5_000) { state.isReady }
    compose.onNodeWithTag(FluidImageEditorTags.ModeSelect, useUnmergedTree = true).performClick()
    compose.waitForIdle()

    // Con selettore presente: mostra anche «Tocca un oggetto» e «Escludi zona».
    compose.onNodeWithTag(FluidImageEditorTags.SelectTapAdd, useUnmergedTree = true).assertExists()
    compose.onNodeWithTag(FluidImageEditorTags.SelectTapSubtract, useUnmergedTree = true).assertExists()

    // Tocco positivo -> origine "auto".
    state.tapSubject(FluidSubjectPoint(0.5f, 0.5f, positive = true), selector)
    assertEquals(1, prepared.size)
    assertTrue(state.hasSelection)
    assertEquals(FluidSelectionOrigin.Auto, state.selectionOrigin)
    assertTrue(state.selectionMask!!.isSelected(100, 60))

    // Tocco negativo -> toglie la zona centrale, prepare non si ripete sulla stessa immagine.
    state.tapSubject(FluidSubjectPoint(0.5f, 0.5f, positive = false), selector)
    assertEquals(1, prepared.size)
    assertFalse(state.selectionMask!!.isSelected(100, 60))

    // Ritocco col pennello -> origine diventa "mixed".
    compose.runOnIdle {
      state.paintSelectionStroke(listOf(0.1f to 0.1f), add = true, radiusFraction = 0.06f)
    }
    assertEquals(FluidSelectionOrigin.Mixed, state.selectionOrigin)

    // Se un selettore fallisce (modello mancante), ripiega sul pennello senza crash e salva il motivo.
    val broken = object : FluidSubjectSelector {
      override suspend fun prepare(image: Bitmap) {
        throw FluidSubjectSelectorException(FluidSubjectSelectorException.Reason.ModelMissing, "modello assente")
      }

      override suspend fun select(points: List<FluidSubjectPoint>): FluidSelectionMask = error("non chiamata")
    }
    state.tapSubject(FluidSubjectPoint(0.3f, 0.3f, positive = true), broken)
    assertEquals(FluidSubjectSelectorException.Reason.ModelMissing, state.selectorUnavailableReason)
    assertTrue("Dopo errore del selettore torna a uno strumento pennello", state.selectionTool.isBrush)
  }

  @Test
  fun m2m3_toccoNegativoSuSoloPennelloNonAzzeraLaSelezioneEOverlayVieneRiciclato() = runBlocking {
    var selectCalls = 0
    val selector = object : FluidSubjectSelector {
      override suspend fun prepare(image: Bitmap) {}
      override suspend fun select(points: List<FluidSubjectPoint>): FluidSelectionMask {
        selectCalls++
        return FluidSelectionMask.empty(200, 120)
      }
    }
    lateinit var state: FluidImageEditorState
    val src = FluidEditorSource.bitmap(quadrantsBitmap(200, 120))
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 200)
      }
    }
    compose.waitUntil(5_000) { state.isReady }

    compose.runOnIdle {
      state.paintSelectionStroke(listOf(0.5f to 0.5f), add = true, radiusFraction = 0.12f)
    }
    val beforeCount = state.selectionMask!!.selectedPixelCount
    assertTrue(beforeCount > 0)
    val overlay1 = state.selectionLayer.overlayBitmap(Color.CYAN)
    assertNotNull(overlay1)
    assertFalse(overlay1!!.isRecycled)

    // M-3: un tocco negativo senza alcun tocco automatico precedente non azzera il lavoro col pennello.
    state.tapSubject(FluidSubjectPoint(0.5f, 0.5f, positive = false), selector)
    assertEquals("select() non deve essere chiamato su tocco negativo senza soggetto", 0, selectCalls)
    assertEquals(beforeCount, state.selectionMask!!.selectedPixelCount)
    assertTrue(state.subjectPoints.isEmpty())

    // M-2: clearSelection() ricicla la bitmap dell'overlay invece di trattenerla in memoria.
    compose.runOnIdle { state.clearSelection() }
    assertTrue("clearSelection deve riciclare cachedOverlay", overlay1.isRecycled)
  }

  @Test
  fun n1_rotazioneASelezioneVuotaPoiPrimoInvertiAggiornaUiEVersione() {
    lateinit var state: FluidImageEditorState
    val src = FluidEditorSource.bitmap(quadrantsBitmap(200, 120))
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 200)
        FluidImageEditor(state = state, onCancel = {}, onDone = {}, strings = strings)
      }
    }
    compose.waitUntil(5_000) { state.isReady }

    // 1 rotazione con selezione ancora vuota, poi ingresso in «Seleziona».
    compose.runOnIdle { state.rotateLeft() }
    compose.onNodeWithTag(FluidImageEditorTags.ModeSelect, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertEquals(
      "selectionVersion non deve divergere da selectionLayer.version dopo cambio geometria a vuoto",
      state.selectionLayer.version,
      state.selectionVersion,
    )

    // Primo «Inverti»: deve aggiornare immediatamente versione, Cancella e Annulla nella UI Compose.
    val versionBefore = state.selectionVersion
    compose.onNodeWithTag(FluidImageEditorTags.SelectInvert, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertTrue(state.hasSelection)
    assertTrue("selectionVersion deve avanzare al primo Inverti", state.selectionVersion > versionBefore)
    val clearCfg = compose.onNodeWithTag(FluidImageEditorTags.SelectClear, useUnmergedTree = true)
      .fetchSemanticsNode().config
    assertFalse("SelectClear deve risultare abilitato subito dopo il primo Inverti", clearCfg.contains(SemanticsProperties.Disabled))
    val undoCfg = compose.onNodeWithTag(FluidImageEditorTags.Undo, useUnmergedTree = true)
      .fetchSemanticsNode().config
    assertFalse("Annulla deve risultare abilitato subito dopo il primo Inverti", undoCfg.contains(SemanticsProperties.Disabled))
  }

  @Test
  fun n2_endStrokeSuTrattoMultiFrameIncrementaVersionEAbilitaAnnullaSubito() {
    lateinit var state: FluidImageEditorState
    val src = FluidEditorSource.bitmap(quadrantsBitmap(200, 120))
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 200)
        FluidImageEditor(state = state, onCancel = {}, onDone = {}, strings = strings)
      }
    }
    compose.waitUntil(5_000) { state.isReady }
    compose.onNodeWithTag(FluidImageEditorTags.ModeSelect, useUnmergedTree = true).performClick()
    compose.waitForIdle()

    // Tratto multi-frame: durante il drag Annulla è ancora disabilitato.
    compose.runOnIdle { state.beginSelectionStroke(0.3f, 0.5f, add = true) }
    compose.waitForIdle()
    compose.runOnIdle { state.continueSelectionStroke(0.6f, 0.5f, add = true) }
    compose.waitForIdle()
    assertFalse("Durante il trascinamento canUndoSelection è falso", state.canUndoSelection)
    val versionDuringDrag = state.selectionVersion

    // Al rilascio del dito (endSelectionStroke), version deve avanzare e Annulla abilitarsi subito.
    compose.runOnIdle { state.endSelectionStroke() }
    compose.waitForIdle()
    assertTrue("Dopo endSelectionStroke canUndoSelection deve essere vero", state.canUndoSelection)
    assertTrue(
      "endSelectionStroke deve avanzare selectionVersion (prima=$versionDuringDrag, dopo=${state.selectionVersion})",
      state.selectionVersion > versionDuringDrag,
    )
    val undoCfg = compose.onNodeWithTag(FluidImageEditorTags.Undo, useUnmergedTree = true)
      .fetchSemanticsNode().config
    assertFalse("Il tasto Annulla deve abilitarsi subito al rilascio del tratto", undoCfg.contains(SemanticsProperties.Disabled))
  }

  @Test
  fun laFirmaPrecedenteDiFluidImageEditorRestaNelBytecode() {
    val owner = Class.forName("dev.antigravity.fluidengine.editor.FluidImageEditorKt")
    fun realParams(m: Method): List<Class<*>> {
      val all = m.parameterTypes.toList()
      val idx = all.indexOf(Composer::class.java)
      return if (idx < 0) all else all.subList(0, idx)
    }
    val old7 = owner.declaredMethods.filter { m ->
      m.name == "FluidImageEditor" && realParams(m).size == 7
    }
    assertTrue("La firma a 7 parametri deve restare nel bytecode", old7.isNotEmpty())
    assertTrue(Modifier.isPublic(old7.first().modifiers))
  }

  private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
