package dev.antigravity.fluidengine.viewer.archive

import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotMutableState
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * R6-C1 (`review/R6/w1/sol.md` 1, `opus.md` 3) · «Seleziona tutto» in un archivio grande, al tetto dell'engine (10.000
 * voci con nomi di ~100 caratteri): si fa in un passo solo (prima una voce alla volta, e ogni scelta copiava l'insieme:
 * 1,6 s a 10.000 voci sul PC), e lo stato che la pagina salva resta piccolo con tutto scelto e con metà scelto (prima
 * tutti i percorsi nel `Bundle`: ~2 MB, oltre il mega che Android ammette per una transazione, cioè
 * `TransactionTooLargeException` quando l'app va dietro). La selezione salvata torna uguale nella pagina ricreata. E
 * (scelta di Alessio del 30/11) «Seleziona tutto» prende le voci che si vedono nella cartella aperta, come File di iOS.
 *
 * Lo stato salvato si misura come lo scrive Android: il registro dello stato salvato della composizione (`rememberSaveable`),
 * con le regole di ciò che entra in un `Bundle`, scritto in un `Parcel`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-420dpi")
class R6c1ArchiveSelectionTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var dir: File
  private val sessions = mutableListOf<ArchiveSession>()
  private val type = FluidViewerFamilyType("r6c1", "Archivio ZIP", setOf("r6c1"), kind = FluidFileKind.Archive)
  private val family = object : FluidViewerFamily {
    override val id = "archive-r6c1-test"
    override val types = listOf(type)

    override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
      val zip = File(dir, "archivio.zip")
      val decoder = NaiveZipDecoder(zip)
      val index = ArchiveGuard.sanitize(decoder.index(ArchiveEncoding.Cp437), FluidArchiveLimits())
      val session = ArchiveSession(request, ArchiveFormat.Zip, decoder, index,
        readRowFile = { _, _ -> throw java.io.IOException("nessuna miniatura in questa prova") }, onExtractAll = null,
        onExtract = { },
        fingerprint = archiveFingerprint(FluidViewerSource.of(zip), index, revision = null))
      sessions += session
      return FluidViewerOpened(archivePageContent(session), onClose = session::close)
    }
  }

  @Before fun setUp() {
    dir = Files.createTempDirectory(compose.activity.cacheDir.toPath(), "r6c1-selezione-").toFile()
    FluidViewerRegistry.install(family)
    writeBigZip(Entries)
  }

  @After fun tearDown() {
    FluidViewerRegistry.uninstall(family.id)
    dir.deleteRecursively()
  }

  @Test fun `Seleziona tutto a 10000 voci e' un passo solo`() {
    val document = openDocument()
    compose.setContent {
      FluidTheme(EngineSettings(dynamicColorEnabled = false)) { FluidFileViewer(1, content = { document.content }) }
    }
    compose.waitUntil(10_000) { sessions.isNotEmpty() }
    compose.waitForIdle()
    val session = sessions.last()
    assertEquals(Entries, session.index.tree.extractable.size)
    compose.runOnIdle { session.startSelection() }
    val millis = compose.runOnIdle {
      val start = System.nanoTime()
      session.selectAll()
      (System.nanoTime() - start) / 1_000_000
    }
    compose.waitForIdle()
    println("R6-C1 · «Seleziona tutto» a $Entries voci: $millis ms")
    assertTrue("«Seleziona tutto» a $Entries voci: $millis ms", millis < 250)
    assertEquals(Entries, compose.runOnIdle { session.selectedItems.size })
    document.close()
  }

  @Test fun `Seleziona tutto prende le voci che si vedono nella cartella aperta, non tutto l'archivio`() {
    // Scelta di Alessio del 30/11: come File di iOS. Le voci scelte in un'altra cartella restano scelte.
    writeZip("uno/a.txt", "uno/b.txt", "due/c.txt", "radice.txt")
    val document = openDocument()
    compose.setContent {
      FluidTheme(EngineSettings(dynamicColorEnabled = false)) { FluidFileViewer(1, content = { document.content }) }
    }
    compose.waitUntil(10_000) { sessions.isNotEmpty() }
    compose.waitForIdle()
    val session = sessions.last()
    compose.runOnIdle { session.startSelection() }
    compose.runOnIdle { session.selectAll() }
    compose.waitForIdle()
    assertEquals("alla radice si vede solo radice.txt", setOf("radice.txt"), chosen(session))

    // Si apre la cartella «uno»: «Seleziona tutto» prende le sue due voci, e radice.txt resta scelta.
    compose.onAllNodesWithText("uno", useUnmergedTree = false)[0].performClick()
    compose.waitForIdle()
    assertTrue("la cartella aperta mostra a.txt",
      compose.onAllNodesWithText("a.txt", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    compose.runOnIdle { session.selectAll() }
    compose.waitForIdle()
    assertEquals(setOf("uno/a.txt", "uno/b.txt", "radice.txt"), chosen(session))
    assertTrue("la riga in cima dice quante: 3",
      compose.onAllNodesWithText("3 voci selezionate", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    // «Deseleziona tutto» toglie solo quelle che si vedono.
    compose.runOnIdle { session.clearSelection() }
    compose.waitForIdle()
    assertEquals(setOf("radice.txt"), chosen(session))
    document.close()
  }

  private fun chosen(session: ArchiveSession): Set<String> = compose.runOnIdle { session.selectedItems.map { it.path }.toSet() }

  @Test fun `lo stato salvato resta piccolo con tutto o meta' scelto, e la pagina ricreata ritrova la selezione`() {
    var current by mutableStateOf(openDocument())
    // Come `StateRestorationTester`: il contenuto si toglie e si rimette nello stesso posto (le stesse chiavi dello stato
    // salvato), con un registro nuovo che riparte da ciò che il primo ha salvato.
    var registry by mutableStateOf(SaveableStateRegistry(null) { bundleable(it) })
    var shown by mutableStateOf(true)
    compose.setContent {
      CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
        if (shown) {
          FluidTheme(EngineSettings(dynamicColorEnabled = false)) {
            val document = current
            FluidFileViewer(1, content = { document.content })
          }
        }
      }
    }
    compose.waitUntil(10_000) { sessions.isNotEmpty() }
    compose.waitForIdle()
    val first = sessions.last()

    compose.runOnIdle { first.startSelection() }
    compose.runOnIdle { first.selectAll() }
    compose.waitForIdle()
    val all = savedBytes(registry)
    assertTrue("stato salvato con tutte le $Entries voci scelte: $all byte", all < SavedLimit)

    // Metà: una voce sì e una no (la forma più sfavorevole per chi salva intervalli).
    compose.runOnIdle {
      for ((i, item) in first.index.tree.extractable.withIndex()) if (i % 2 == 1) first.toggle(item)
    }
    compose.waitForIdle()
    val half = savedBytes(registry)
    assertTrue("stato salvato con metà delle voci scelte: $half byte", half < SavedLimit)
    println("R6-C1 · stato salvato a $Entries voci: $all byte con tutto scelto, $half con metà")
    val chosen = compose.runOnIdle { first.selectedItems.map { it.path } }
    assertEquals(Entries / 2, chosen.size)

    // La pagina ricreata: una sessione nuova sullo stesso file, lo stato salvato rimesso.
    val restored = compose.runOnIdle { registry.performSave() }
    compose.runOnIdle { shown = false }
    compose.waitForIdle()
    val before = current
    current = openDocument()
    compose.runOnIdle {
      registry = SaveableStateRegistry(restored) { bundleable(it) }
      shown = true
    }
    val end = System.currentTimeMillis() + 10_000
    while (!(sessions.size >= 2 && sessions.last().selecting) && System.currentTimeMillis() < end) {
      compose.waitForIdle()
      Thread.sleep(20)
    }
    compose.waitForIdle()
    val shown2 = compose.onAllNodesWithText("progetto-di-prova-con-un-nome-lungo", substring = true, useUnmergedTree = true)
      .fetchSemanticsNodes().size
    val last = sessions.last()
    assertTrue("la pagina ricreata non è in selezione: sessioni=${sessions.size} selecting=${last.selecting} " +
      "canSelect=${last.canSelect} notice=${last.notice} nodi=$shown2 salvati=${restored.size}", last.selecting)
    before.close()
    val again = sessions.last()
    assertEquals(chosen, compose.runOnIdle { again.selectedItems.map { it.path } })
    current.close()
  }

  private fun openDocument(): FluidViewerDocument = runBlocking {
    FluidViewerRegistry.open(compose.activity, FluidViewerSource.of(File(dir, "archivio.zip"), "Archivio.r6c1"))
  }

  /**
   * Un archivio grande: [count] file tutti nella cartella che la pagina apre (la radice), coi nomi di ~100 caratteri
   * (R6-C1: «Seleziona tutto» prende le voci che si vedono, quindi le 10.000 devono vedersi insieme).
   */
  private fun writeBigZip(count: Int) {
    ZipOutputStream(File(dir, "archivio.zip").outputStream().buffered()).use { zip ->
      for (i in 0 until count) {
        val path = "File%05d-di-un-progetto-di-prova-con-un-nome-lungo-come-quelli-di-una-copia-di-lavoro-vera.kt".format(i)
        zip.putNextEntry(ZipEntry(path).apply { time = 1_764_000_000_000L })
        zip.write('x'.code)
        zip.closeEntry()
      }
    }
  }

  private fun writeZip(vararg paths: String) {
    ZipOutputStream(File(dir, "archivio.zip").outputStream()).use { zip ->
      for (path in paths) {
        zip.putNextEntry(ZipEntry(path).apply { time = 1_764_000_000_000L })
        zip.write('x'.code)
        zip.closeEntry()
      }
    }
  }

  /** Le regole di `DisposableSaveableStateRegistry` di Android: ciò che un `Bundle` sa tenere. */
  private fun bundleable(value: Any?): Boolean = when (value) {
    null -> true
    is SnapshotMutableState<*> -> bundleable(value.value)
    is Function<*> -> value is java.io.Serializable
    is java.io.Serializable, is Parcelable, is String, is android.util.SparseArray<*>, is android.os.IBinder,
    is android.util.Size, is android.util.SizeF -> true
    else -> false
  }

  /** I byte dello stato salvato della composizione, scritto in un `Parcel` come fa Android. */
  private fun savedBytes(registry: SaveableStateRegistry): Int {
    val saved = compose.runOnIdle { registry.performSave() }
    val bundle = Bundle()
    for ((key, values) in saved) {
      @Suppress("UNCHECKED_CAST")
      bundle.putParcelableArrayList(key, ArrayList(values) as ArrayList<Parcelable?>)
    }
    val parcel = Parcel.obtain()
    return try {
      parcel.writeBundle(bundle)
      parcel.dataSize()
    } finally {
      parcel.recycle()
    }
  }

  private companion object {
    const val Entries = 10_000
    /** Ben sotto il mega di una transazione, che lo stato della pagina divide con tutto il resto dell'app. */
    const val SavedLimit = 64 * 1024
  }
}
