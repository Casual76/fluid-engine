package dev.antigravity.fluidengine.viewer.archive

import android.app.Activity
import android.net.Uri
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.open
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * R38 · E-131 di Pampa Archive: la richiesta d'estrazione dice di quale file è ([FluidArchiveExtraction.file]). La
 * famiglia è una sola per tutta l'app (installata una volta, con una sola `onExtract`): con due finestre in primo piano,
 * ognuna col suo archivio aperto, l'app sa a quale finestra va ogni richiesta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E131ExtractionFileTest {
  private val kit = R38ArchiveKit("r38e131")
  private lateinit var dir: File
  private val requests = mutableListOf<FluidArchiveExtraction>()
  private val windows = mutableListOf<org.robolectric.android.controller.ActivityController<Activity>>()

  @Before fun setUp() {
    dir = Files.createTempDirectory(RuntimeEnvironment.getApplication().cacheDir.toPath(), "r38e131-").toFile()
    kit.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = { requests += it }))
  }

  @After fun tearDown() {
    kit.uninstall()
    for (window in windows) window.pause().stop().destroy()
    dir.deleteRecursively()
  }

  private fun window(): Activity = Robolectric.buildActivity(Activity::class.java).also { windows += it }.setup().get()

  @Test fun `due finestre con due archivi, ogni richiesta dice il suo file`() {
    val left = r38Zip(File(dir, "sinistra.zip"), "a.txt" to "a".toByteArray())
    val right = r38Zip(File(dir, "destra.zip"), "b.txt" to "b".toByteArray())
    // I file come li conosce l'app: il suo indirizzo, il nome, la revisione.
    val leftFile = FluidViewerFile(Uri.fromFile(left), kit.nameOf(left), null, left.length(), revision = "rev-1")
    val rightFile = FluidViewerFile(Uri.fromFile(right), kit.nameOf(right), null, right.length(), revision = "rev-2")
    val first = runBlocking { leftFile.open(window()) }
    val second = runBlocking { rightFile.open(window()) }
    val leftPage = kit.session(first)
    val rightPage = kit.session(second)
    // Prima la finestra di destra, poi quella di sinistra.
    rightPage.requestExport()
    rightPage.r38Settle()
    leftPage.requestExport()
    leftPage.r38Settle()
    assertEquals(2, requests.size)
    assertSame(rightFile, requests[0].file)
    assertSame(leftFile, requests[1].file)
    assertEquals(listOf("b.txt"), requests[0].files.map { it.path })
    assertEquals(listOf("a.txt"), requests[1].files.map { it.path })
    first.close()
    second.close()
  }

  @Test fun `aperto dal registro con una sorgente, la richiesta porta l'indirizzo del file`() {
    val zip = r38Zip(File(dir, "registro.zip"), "c.txt" to "c".toByteArray())
    val document = kit.open(RuntimeEnvironment.getApplication(), zip)
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    val file = requests.single().file
    assertEquals(Uri.fromFile(zip), file?.uri)
    assertEquals(kit.nameOf(zip), file?.name)
    assertTrue("toString dice il file: ${requests.single()}", kit.nameOf(zip) in requests.single().toString())
    document.close()
  }
}
