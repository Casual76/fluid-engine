package dev.antigravity.fluidengine.sharein

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicLong

/**
 * F8.97 · Le firme nuove del secondo giro di Pampa Archive:
 * - E-69 · lo spazio vero (il minimo fra `getAllocatableBytes` e `usableSpace`), il margine in `FluidShareInPolicy`,
 *   `ENOSPC` alla creazione e alla chiusura del file;
 * - E-70 · `onSessionClosed`, che arriva solo quando la copia è ferma, anche con la cartella dell'app;
 * - E-71 · il nome finale in `FluidShareInContent.names`.
 */
// La prova legge le frasi italiane di serie dell'engine.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p97ShareInTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context get() = compose.activity
  private val destinations = listOf(FluidShareInDestination("appunti", "Appunti"))

  @Before fun start() {
    // Gli intent costruiti dalla prova non arrivano da un lancio Android.
    val activity = compose.activity
    ReflectionHelpers.setField(activity, "mInitialCaller", null)
    activity.setIntent(activity.intent)
    Robolectric.setupContentProvider(F8p88OtherApp::class.java, F8p88OtherApp.Authority)
    F8p88OtherApp.broken.clear()
    F8p88OtherApp.denied.clear()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun share(name: String): Intent {
    val uri = F8p88OtherApp.uri(name)
    return Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, uri)
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also { it.clipData = ClipData.newRawUri("", uri) }
  }

  private fun settle(until: () -> Boolean) {
    compose.waitUntil(8_000) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      until()
    }
  }

  // --- E-69 · Lo spazio vero ---------------------------------------------------------------------------------------

  private val mb = 1024L * 1024

  private fun file(name: String, size: Long?) = FluidIncomingFile(Uri.parse("content://com.altra.app.finta/$name"), "application/octet-stream", name, size)

  private fun stream(bytes: Int) = FluidIncomingStream(ByteArrayInputStream(ByteArray(bytes) { 1 }), null) {}

  private fun copyOne(into: File, io: FluidCopyIo, policy: FluidShareInPolicy = FluidShareInPolicy(), size: Long? = 1024L) =
    runBlocking { fluidCopyIncoming(io, listOf(file("foto.jpg", size)), policy, into, {}) }.single()

  @Test fun theRealSpaceIsTheSmallerOfTheTwo() {
    // Molta cache delle altre app (che Android libera solo se qualcuno la chiede) e poco spazio vero: conta il vero.
    assertEquals(100 * mb, fluidRealFreeBytes(allocatable = 10_000 * mb, usable = 100 * mb))
    assertEquals(80 * mb, fluidRealFreeBytes(allocatable = 80 * mb, usable = 100 * mb))
    assertEquals("lo StorageManager che non risponde non conta", 100 * mb, fluidRealFreeBytes(allocatable = null, usable = 100 * mb))
    // F8.100 (E-75) · Zero è una misura vera: il disco pieno.
    assertEquals(0L, fluidRealFreeBytes(allocatable = 0, usable = 100 * mb))
    // Quello vero del disco dove girano le prove: mai più dello spazio usabile della cartella.
    val dir = FluidShareInFiles.newSession(context)
    // F8.100 · Lo spazio del disco cambia fra una lettura e l'altra (altre build scrivono): si confronta col più alto fra
    // quello letto prima e quello letto dopo.
    val before = dir.usableSpace
    val free = fluidFreeBytes(context, dir)
    assertTrue(free <= maxOf(before, dir.usableSpace))
  }

  @Test fun theMarginIsThePolicys() {
    assertEquals("di serie 64 MiB, come prima", 64 * mb, FluidShareInPolicy().minFreeBytes)
    val into = FluidShareInFiles.newSession(context)
    var opened = 0
    val io = FluidCopyIo({ opened++; stream(1024) }, { 300 * mb })
    assertTrue("300 MB liberi bastano col margine di serie", copyOne(into, io).ok)
    val archive = FluidShareInPolicy(minFreeBytes = 512 * mb)
    // F8.100 (E-74) · In una cartella nuova: nella stessa, la copia completa di prima si riprenderebbe com'è.
    assertEquals("col margine di Archive no", FluidShareInProblem.NoSpace, copyOne(FluidShareInFiles.newSession(context), io, archive).problem)
    assertEquals("e il file non si apre nemmeno", 1, opened)
    assertTrue(runCatching { FluidShareInPolicy(minFreeBytes = -1) }.isFailure)
  }

  @Test fun noSpaceWhenTheFileIsCreated() {
    val into = FluidShareInFiles.newSession(context)
    val io = FluidCopyIo({ stream(1024) }, { Long.MAX_VALUE }, create = { target ->
      // Android crea il file vuoto e poi non riesce ad aprirlo: «open failed: ENOSPC».
      target.createNewFile()
      throw FileNotFoundException("${target.path}: open failed: ENOSPC (No space left on device)")
    })
    val copy = copyOne(into, io)
    assertEquals(FluidShareInProblem.NoSpace, copy.problem)
    assertTrue("il pezzo si toglie", into.listFiles()!!.isEmpty())
  }

  @Test fun noSpaceWhenTheFileIsClosed() {
    val into = FluidShareInFiles.newSession(context)
    val io = FluidCopyIo({ stream(4096) }, { Long.MAX_VALUE }, create = { target ->
      object : OutputStream() {
        val real = FileOutputStream(target)
        override fun write(b: Int) = real.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = real.write(b, off, len)
        override fun close() {
          real.close()
          throw IOException("close failed", IOException("write failed: EDQUOT (Disk quota exceeded)"))
        }
      }
    })
    assertEquals(FluidShareInProblem.NoSpace, copyOne(into, io, size = 4096L).problem)
    assertTrue("il pezzo si toglie", into.listFiles()!!.isEmpty())
    // La frase di Windows, dove girano le prove.
    assertTrue(fluidIsNoSpace(IOException("There is not enough space on the disk")))
  }

  // --- E-70 · La chiusura definitiva ---------------------------------------------------------------------------------

  private fun session(folder: File, cleanOnClose: Boolean, phase: FluidShareInPhase, onClosed: (File, Boolean) -> Unit): Pair<ViewModelStore, FluidShareInSession> {
    val store = ViewModelStore()
    val vm = ViewModelProvider(store, object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T = FluidShareInSession() as T
    })[FluidShareInSession::class.java]
    vm.folder = folder
    vm.cleanOnClose = cleanOnClose
    vm.onSessionClosed = onClosed
    vm.state = FluidShareInState(FluidShareInPolicy()).also {
      it.phase = phase
      it.work = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
    return store to vm
  }

  @Test fun theAppHearsOfTheEndOnlyWhenTheCopyHasStopped() {
    val folder = FluidShareInFiles.newSession(File(context.filesDir, "arrivi-app")).apply { File(this, "a.jpg").writeText("a") }
    val copyStopped = AtomicLong(0)
    val told = AtomicLong(0)
    var told2: Pair<File, Boolean>? = null
    var folderThereWhenTold = false
    val (store, vm) = session(folder, cleanOnClose = false, phase = FluidShareInPhase.Copying) { f, saved ->
      told.set(System.nanoTime())
      told2 = f to saved
      folderThereWhenTold = f.exists()
    }
    // Una copia che, fermata, scrive ancora per un attimo il suo ultimo pezzo (e lo toglie), come la copia vera.
    // F8.100 · La copia finta entra nel suo `try` prima della chiusura (`UNDISPATCHED`): sul PC carico la chiusura poteva
    // arrivare prima che partisse, e allora il suo `finally` non girava mai.
    vm.state!!.work!!.launch(start = CoroutineStart.UNDISPATCHED) {
      try {
        awaitCancellation()
      } finally {
        withContext(NonCancellable) {
          val piece = File(folder, "ultimo.bin").apply { writeBytes(ByteArray(1024)) }
          Thread.sleep(300)
          piece.delete()
          copyStopped.set(System.nanoTime())
        }
      }
    }
    store.clear()
    runBlocking { vm.closing!!.join() }
    assertTrue("prima la copia si ferma, poi lo si dice all'app", copyStopped.get() in 1 until told.get())
    assertEquals(folder to false, told2)
    assertTrue("con la cartella dell'app l'engine non la tocca", folderThereWhenTold)
    assertFalse("nessun pezzo resta", File(folder, "ultimo.bin").exists())
  }

  @Test fun inTheCacheAnUnsavedSessionIsGoneWhenTheAppHears() {
    val unsaved = FluidShareInFiles.newSession(context).apply { File(this, "a.jpg").writeText("a") }
    var thereWhenTold = true
    val (store, vm) = session(unsaved, cleanOnClose = true, phase = FluidShareInPhase.Ready) { f, _ -> thereWhenTold = f.exists() }
    store.clear()
    runBlocking { vm.closing!!.join() }
    assertFalse(thereWhenTold)

    val saved = FluidShareInFiles.newSession(context).apply { File(this, "a.jpg").writeText("a") }
    var savedFlag = false
    val (store2, vm2) = session(saved, cleanOnClose = true, phase = FluidShareInPhase.Saved) { _, s -> savedFlag = s }
    store2.clear()
    runBlocking { vm2.closing!!.join() }
    assertTrue(savedFlag)
    assertTrue("salvata: le copie sono dell'app", saved.exists())
  }

  @Test fun finishingTheActivityTellsTheApp() {
    val copies = File(context.filesDir, "arrivi-f8p97-chiusura")
    var told: Pair<File, Boolean>? = null
    var folder: File? = null
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = rememberFluidShareInState(share("a.jpg"), FluidShareInPolicy(), copiesIn = copies,
          onSessionClosed = { f, saved -> told = f to saved })
        folder = state.folder
        FluidShareInSheet(state, destinations, onSave = { _, _ -> }, onClose = {}, title = "Pampa Archive")
      }
    }
    settle { runCatching { compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled() }.isSuccess }
    // L'attività si chiude davvero (non una rotazione): la sessione finisce.
    compose.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
    val end = System.currentTimeMillis() + 5_000
    while (told == null && System.currentTimeMillis() < end) Thread.sleep(10)
    assertNotNull("l'app lo sa", told)
    assertEquals(folder to false, told)
    assertTrue("la cartella dell'app resta, con la copia ferma dentro", folder!!.listFiles()!!.map { it.name }.contains("a.jpg"))
  }

  // --- E-71 · Il nome finale -------------------------------------------------------------------------------------------

  @Test fun theFinalNameArrivesInNames() {
    var saved: FluidShareInContent? = null
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = rememberFluidShareInState(share("Pagella.pdf"), FluidShareInPolicy())
        FluidShareInSheet(state, destinations, onSave = { _, c -> saved = c }, onClose = {}, title = "Pampa Archive", editableName = true)
      }
    }
    settle { runCatching { compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled() }.isSuccess }
    compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(FluidShareInTags.Name))).performTextReplacement("Pagella: primo")
    compose.waitForIdle()
    compose.onNodeWithTag(FluidShareInTags.Save).performTouchInput { click() }
    settle { saved != null }
    val file = saved!!.files.single()
    assertEquals("Pagella.pdf", file.name)
    assertEquals("il nome scritto, ripulito, con l'estensione di prima", "Pagella_ primo.pdf", saved!!.names[file])
    assertEquals("Pagella_ primo.pdf", saved!!.nameOf(file))
  }

  @Test fun withoutARenameTheNamesAreTheCopies() {
    val a = File("a.jpg")
    val b = File("cartella/b.pdf")
    val content = FluidShareInContent(null, null, null, listOf(a, b), false)
    assertEquals(mapOf(a to "a.jpg", b to "b.pdf"), content.names)
    assertEquals("b.pdf", content.nameOf(b))
    assertEquals("un file fuori dalla lista ha il suo nome", "c.txt", content.nameOf(File("c.txt")))
  }
}
