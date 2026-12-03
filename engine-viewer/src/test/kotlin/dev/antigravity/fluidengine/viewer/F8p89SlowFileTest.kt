package dev.antigravity.fluidengine.viewer

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidTextSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerCustomScope
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * F8.89 (E-61 di Pampa Archive) · Il visore per i file lenti: le opzioni **per singolo file** (con quelle di tutto il
 * visore come valore di serie), e prima di una copia privata da una sorgente lenta (il NAS) il peso, l'avanzamento e la
 * possibilità di annullare. Il NAS è finto: un flusso che dà 16 KB ogni 20 ms, o che si blocca finché non lo si chiude.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class F8p89SlowFileTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context get() = compose.activity.applicationContext
  private val copies get() = File(context.cacheDir, "fluid-viewer")
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  /** Il documento del NAS: circa 560 KB di testo. */
  private val text = "Relazione del sopralluogo, riga di prova.\n".repeat(13_400).toByteArray()
  private val nas = FluidViewerFile(Uri.parse("content://f8p89.nas/share/Relazione.txt"), "Relazione.txt", "text/plain",
    sizeBytes = text.size.toLong())
  private val opened = AtomicInteger()

  /** Il NAS finto: [chunk] byte ogni [pauseMillis]; dopo [blockAfter] letture resta fermo finché non lo si chiude. */
  private inner class SlowStream(private val chunk: Int = 16 * 1024, private val pauseMillis: Long = 20,
    private val blockAfter: Int = Int.MAX_VALUE) : InputStream() {
    private var position = 0
    @Volatile var closed = false
    val reads = AtomicInteger()
    override fun read(): Int = throw UnsupportedOperationException()
    override fun read(b: ByteArray, off: Int, len: Int): Int {
      if (closed) throw IOException("Flusso chiuso")
      if (reads.get() >= blockAfter) {
        while (!closed) Thread.sleep(5)
        throw IOException("Flusso chiuso mentre aspettava la rete")
      }
      if (position >= text.size) return -1
      Thread.sleep(pauseMillis)
      val n = minOf(len, chunk, text.size - position)
      System.arraycopy(text, position, b, off, n)
      position += n
      reads.incrementAndGet()
      return n
    }
    override fun close() { closed = true }
  }

  @Before fun start() {
    copies.listFiles()?.forEach { it.delete() }
    opened.set(0)
    FluidViewerCopy.openForTest = { file -> if (file.uri == nas.uri) { opened.incrementAndGet(); SlowStream() } else null }
  }

  @After fun stop() {
    FluidViewerCopy.openForTest = null
    scope.cancel()
  }

  private fun waitFor(what: String, millis: Long = 10_000, condition: () -> Boolean) {
    val until = System.nanoTime() + millis * 1_000_000
    while (!condition()) {
      assertTrue("Non arriva: $what", System.nanoTime() < until)
      Thread.sleep(5)
    }
  }

  private fun privateCopies(): List<File> = copies.listFiles()?.filter { it.name.startsWith("copy-") }.orEmpty()

  private fun viewer(files: List<FluidViewerFile>, optionsFor: (FluidViewerFile) -> FluidViewerOptions?) =
    FluidViewerFiles(context, scope).apply {
      this.files = files
      this.optionsFor = optionsFor
    }

  private val slow = FluidViewerOptions(sourceMaxCopyBytes = 200_000_000L, copyBeforeOpen = true)

  // --- Le opzioni per file --------------------------------------------------------------------------------------------------

  @Test fun `le opzioni di un file valgono per lui, le altre restano quelle del visore`() {
    val local = File(context.cacheDir, "Note.txt").apply { writeText("Una nota del telefono") }
    val phone = FluidViewerFile(Uri.fromFile(local), "Note.txt", "text/plain", local.length())
    val files = viewer(listOf(nas, phone)) { if (it.uri == nas.uri) slow else null }
    files.options = FluidViewerOptions(textLimitBytes = 4096)
    assertTrue(files.optionsOf(nas).copyBeforeOpen)
    assertEquals(200_000_000L, files.optionsOf(nas).sourceMaxCopyBytes)
    assertEquals("Il file del telefono ha quelle del visore", FluidViewerOptions(textLimitBytes = 4096), files.optionsOf(phone))
    // Il file del telefono si apre com'è, senza copia; il file del NAS aspetta la sua pagina.
    files.content(1)
    waitFor("il file del telefono") { files.document(1) != null }
    assertNull(files.copy(1))
    assertTrue(files.document(1)!!.content is FluidViewerContent.Text)
    // Senza optionsFor (di serie) vale tutto come prima.
    val plain = FluidViewerFiles(context, scope).apply { this.files = listOf(nas) }
    assertEquals(FluidViewerOptions(), plain.optionsOf(nas))
    assertFalse(FluidViewerOptions().copyBeforeOpen)
    assertFalse(FluidViewerOptions().readOnly)
    files.closeAll()
  }

  // --- La copia lenta ----------------------------------------------------------------------------------------------------

  @Test fun `prima il peso, poi l'avanzamento, poi il file si apre dalla copia`() {
    val files = viewer(listOf(nas)) { slow }
    val waiting = files.content(0)
    assertTrue("La pagina della copia", waiting is FluidViewerContent.Custom)
    val copy = files.copy(0)!!
    assertEquals(FluidViewerCopyPhase.Waiting, copy.phase)
    assertEquals("Il peso si sa prima di scaricare", text.size.toLong(), copy.totalBytes)
    Thread.sleep(150)
    assertEquals("Una pagina che non è ferma non scarica", 0, opened.get())

    copy.start()
    waitFor("l'avanzamento a metà") { copy.copiedBytes in 1 until text.size }
    assertEquals(FluidViewerCopyPhase.Copying, copy.phase)
    val fraction = copy.fraction!!
    assertTrue("$fraction", fraction > 0f && fraction < 1f)
    waitFor("la stima del tempo") { copy.remainingMillis != null || copy.phase == FluidViewerCopyPhase.Done }

    waitFor("il documento") { files.document(0) != null }
    val document = files.document(0)!!
    assertNull(document.failure)
    val source: FluidTextSource = (document.content as FluidViewerContent.Text).source
    assertEquals("Relazione del sopralluogo, riga di prova.", runBlocking { source.readLines(0, 1) }.single())
    assertEquals(FluidViewerCopyPhase.Done, copy.phase)
    assertEquals(text.size.toLong(), copy.copiedBytes)
    assertEquals(1f, copy.fraction)
    assertEquals("Una sola lettura dal NAS", 1, opened.get())
    assertEquals("La copia privata, una", 1, privateCopies().size)

    // Un trim (l'app in secondo piano) chiude il documento ma non la copia: tornando non si riscarica.
    files.trim()
    files.content(0)
    waitFor("il documento dopo il trim") { files.document(0) != null }
    assertEquals(1, opened.get())
    // Il visore che esce cancella la copia.
    files.closeAll()
    assertTrue("La copia è cancellata: ${privateCopies()}", privateCopies().isEmpty())
  }

  @Test fun `annullare ferma la copia, cancella il pezzo, e scarica di nuovo riparte`() {
    val stuck = SlowStream(blockAfter = 2)
    FluidViewerCopy.openForTest = { file -> if (file.uri == nas.uri) { opened.incrementAndGet(); if (opened.get() == 1) stuck else SlowStream(pauseMillis = 1) } else null }
    val files = viewer(listOf(nas)) { slow }
    files.content(0)
    val copy = files.copy(0)!!
    copy.start()
    waitFor("la rete che si ferma") { stuck.reads.get() == 2 }
    assertEquals(1, privateCopies().size)
    copy.cancel()
    assertEquals(FluidViewerCopyPhase.Canceled, copy.phase)
    waitFor("il pezzo cancellato") { privateCopies().isEmpty() }
    assertTrue("Chiudere il flusso sblocca la lettura ferma", stuck.closed)
    assertEquals(0L, copy.copiedBytes)
    Thread.sleep(100)
    assertNull("Annullato: niente documento", files.document(0))
    assertEquals(FluidViewerCopyPhase.Canceled, copy.phase)

    copy.start()
    waitFor("il documento dopo «Scarica di nuovo»") { files.document(0) != null }
    assertEquals(2, opened.get())
    assertNull(files.document(0)!!.failure)
    files.closeAll()
  }

  @Test fun `un file oltre il tetto non si scarica e la pagina dice perche'`() {
    val big = nas.copy(sizeBytes = 300_000_000L)
    val files = viewer(listOf(big)) { slow }
    files.content(0)
    files.copy(0)!!.start()
    waitFor("il motivo") { files.document(0) != null }
    val document = files.document(0)!!
    assertEquals(FluidViewerFailure.TooLarge, document.failure?.failure)
    val notice = (document.content as FluidViewerContent.Unknown).notice!!
    assertTrue(notice, "300" in notice && "200" in notice)
    assertEquals("Il NAS non si legge nemmeno", 0, opened.get())
    files.closeAll()
  }

  @Test fun `aprire un file con copyBeforeOpen fuori dal visore copia in silenzio e il documento tiene la copia`() {
    val document = runBlocking { nas.open(context, slow) }
    assertNull(document.failure)
    assertTrue(document.content is FluidViewerContent.Text)
    assertEquals(1, privateCopies().size)
    document.close()
    assertTrue(privateCopies().isEmpty())
    // Un file dell'app non si copia mai: è già qui.
    val local = File(context.cacheDir, "Qui.txt").apply { writeText("già sul telefono") }
    val here = FluidViewerFile(Uri.fromFile(local), "Qui.txt", "text/plain", local.length())
    assertFalse(fluidCopiesBeforeOpen(here, slow))
    assertTrue(fluidCopiesBeforeOpen(nas, slow))
    assertFalse(fluidCopiesBeforeOpen(nas, FluidViewerOptions()))
  }

  // --- Le parole e la pagina -----------------------------------------------------------------------------------------------

  @Test fun `le frasi in italiano e in inglese, con i numeri dei trasferimenti`() {
    val it = FluidViewerCopyStrings.of(FluidLanguage.Italian)
    val en = FluidViewerCopyStrings.of(FluidLanguage.English)
    assertEquals("Scarico 84 MB per aprirlo", it.downloading("84 MB"))
    assertEquals("Downloading 84 MB to open it", en.downloading("84 MB"))
    assertEquals("Annulla", it.cancel)
    assertEquals("Cancel", en.cancel)
    assertEquals("Scarica di nuovo", it.downloadAgain)
    assertTrue(it.progress(12_400_000L, 84_000_000L, null), " di " in it.progress(12_400_000L, 84_000_000L, null))
    assertTrue(" of " in en.progress(12_400_000L, 84_000_000L, null))
    assertTrue(en.progress(12_400_000L, 84_000_000L, 17_000L).contains("17"))
  }

  @Test fun `la pagina dice il peso, ha la barra per TalkBack, e Annulla porta a Scarica di nuovo`() {
    // Il NAS si ferma dopo il primo pezzo: la pagina resta a metà finché non si tocca «Annulla».
    FluidViewerCopy.openForTest = { file -> if (file.uri == nas.uri) SlowStream(blockAfter = 1) else null }
    val copy = FluidViewerCopy(nas, 200_000_000L)
    val page = fluidCopyContent(copy) as FluidViewerContent.Custom
    val still = object : FluidViewerCustomScope {
      override val chromeVisible = true
      override val finding = false
      override val active = true
      override val contentPadding = PaddingValues(0.dp)
    }
    // Chi scarica è il lavoro del visore (FluidViewerFiles); la pagina ferma gli dice di partire.
    // Il contesto si prende qui: l'attività della regola di Compose non si chiede da un altro filo.
    val app = context
    scope.launch { runCatching { copy.download(app) } }
    var language: FluidLanguage? = null
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        language = dev.antigravity.fluidengine.ui.fluid.fluidLanguage()
        page.draw(still)
      }
    }
    compose.waitUntil(5_000) { copy.phase == FluidViewerCopyPhase.Copying || copy.phase == FluidViewerCopyPhase.Done }
    val strings = FluidViewerCopyStrings.of(language!!)
    fun textOf(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes()
      .firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
    val headline = textOf(FluidViewerCopyTags.Headline)!!
    assertTrue(headline, headline.startsWith(strings.downloading("").substringBefore(' ')))
    val bar = compose.onAllNodes(hasTestTag(FluidViewerCopyTags.Progress), useUnmergedTree = true).fetchSemanticsNodes().single()
    val range = bar.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
    assertNotNull("La barra si legge come avanzamento", range)
    assertTrue(range != ProgressBarRangeInfo.Indeterminate)
    compose.onNode(hasTestTag(FluidViewerCopyTags.Cancel), useUnmergedTree = true).performClick()
    compose.waitUntil(5_000) { textOf(FluidViewerCopyTags.Headline) == strings.canceled }
    assertNotNull(compose.onAllNodes(hasTestTag(FluidViewerCopyTags.DownloadAgain), useUnmergedTree = true)
      .fetchSemanticsNodes().firstOrNull())
  }

  @Test fun `un file solo lettura non ha Rinomina, Sposta ed Elimina nel menu`() {
    val other = nas.copy(uri = Uri.parse("content://f8p89.nas/share/Altro.txt"), name = "Altro.txt")
    val commands = FluidViewerFileCommands(rename = {}, move = {}, duplicate = {}, delete = {})
    var pages: List<FluidViewerFileActions?> = emptyList()
    compose.setContent {
      val opened = rememberFluidViewerFiles(listOf(nas, other),
        optionsFor = { file -> if (file.uri == nas.uri) FluidViewerOptions(readOnly = true) else null })
      val actions = (0..1).map { key(it) { opened.fileActions(it, commands) } }
      SideEffect { pages = actions }
    }
    compose.waitForIdle()
    val (locked, free) = pages.map { it!! }
    assertNull(locked.rename)
    assertNull(locked.move)
    assertNull(locked.delete)
    assertNotNull("Duplica resta", locked.duplicate)
    assertNotNull(free.rename)
    assertNotNull(free.move)
    assertNotNull(free.delete)
  }
}
