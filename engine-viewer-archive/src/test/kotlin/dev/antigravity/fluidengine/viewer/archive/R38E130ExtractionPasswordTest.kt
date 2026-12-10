package dev.antigravity.fluidengine.viewer.archive

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * R38 · E-130 di Pampa Archive: per un archivio cifrato la pagina chiede la password prima di chiamare l'app, e ora la
 * passa nella richiesta ([FluidArchiveExtraction.password]): una copia nuova a ogni chiamata, che l'app azzera; la copia
 * della richiesta l'engine la azzera quando la richiesta finisce. La password non compare mai in `toString`.
 *
 * Con [NaiveZipDecoder] le voci `.enc` sono cifrate e la password giusta è «giusta».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E130ExtractionPasswordTest {
  private val context = RuntimeEnvironment.getApplication()
  private val kit = R38ArchiveKit("r38e130")
  private lateinit var dir: File
  private val requests = mutableListOf<FluidArchiveExtraction>()
  /** Le password che l'app ha letto dentro la callback (come testo, per confrontarle dopo). */
  private val seen = mutableListOf<String?>()
  private var onRequest: suspend (FluidArchiveExtraction) -> Unit = {}

  @Before fun setUp() {
    dir = Files.createTempDirectory(context.cacheDir.toPath(), "r38e130-").toFile()
    kit.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = { request ->
      requests += request
      val password = request.password()
      seen += password?.let(::String)
      password?.fill('\u0000')
      onRequest(request)
    }))
  }

  @After fun tearDown() {
    kit.uninstall()
    dir.deleteRecursively()
  }

  @Test fun `la password scritta nella pagina arriva nella richiesta, e l'app non la richiede`() {
    val document = kit.open(context, r38Zip(File(dir, "cifrato.zip"), "segreto.enc" to "s".toByteArray(), "nota.txt" to "n".toByteArray()))
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    assertEquals("la pagina chiede la password prima dell'app", ArchiveAction.Export(), session.pending)
    assertTrue(requests.isEmpty())
    val typed = "giusta".toCharArray()
    session.submitPassword(typed)
    session.r38Settle()
    assertNull("nessun problema: ${session.problem}", session.problem)
    assertEquals(listOf<String?>("giusta"), seen)
    assertTrue("il campo della pagina è azzerato", typed.all { it == '\u0000' })
    document.close()
  }

  @Test fun `ogni chiamata da una copia nuova, e dopo la fine della richiesta niente`() {
    var first: CharArray? = null
    var second: CharArray? = null
    var request: FluidArchiveExtraction? = null
    onRequest = {
      request = it
      first = it.password()
      second = it.password()
    }
    val document = kit.open(context, r38Zip(File(dir, "cifrato.zip"), "segreto.enc" to "s".toByteArray()))
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    session.submitPassword("giusta".toCharArray())
    session.r38Settle()
    assertNotNull(first)
    assertNotSame("due copie diverse", first, second)
    assertArrayEquals("giusta".toCharArray(), first)
    assertArrayEquals("l'app ha azzerato la sua copia, la seconda è intera", "giusta".toCharArray(), second)
    // Finita la richiesta: niente password, e la copia della richiesta è azzerata.
    val done = checkNotNull(request)
    assertNull(done.password())
    val kept = FluidArchiveExtraction::class.java.getDeclaredField("secret").apply { isAccessible = true }.get(done) as CharArray
    assertTrue("la copia dell'engine è azzerata: ${kept.size} caratteri", kept.isNotEmpty() && kept.all { it == '\u0000' })
    document.close()
  }

  @Test fun `l'app che azzera la sua copia non rompe la scrittura dell'engine ne' la richiesta dopo`() {
    val out = File(dir, "fuori").apply { mkdirs() }
    onRequest = { it.writeTo(FluidArchiveTarget.directory(out)) }
    val document = kit.open(context, r38Zip(File(dir, "cifrato.zip"), "segreto.enc" to "s".toByteArray()))
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    session.submitPassword("giusta".toCharArray())
    session.r38Settle()
    assertNull("prima estrazione: ${session.problem}", session.problem)
    assertEquals("s", File(out, "segreto.enc").readText())
    // La pagina ricorda la password (sbloccata): la seconda richiesta non la chiede e la porta lo stesso.
    File(out, "segreto.enc").delete()
    assertTrue(session.unlocked)
    session.requestExport()
    session.r38Settle()
    assertNull(session.pending)
    assertNull("seconda estrazione: ${session.problem}", session.problem)
    assertEquals(listOf<String?>("giusta", "giusta"), seen)
    assertEquals("s", File(out, "segreto.enc").readText())
    document.close()
  }

  @Test fun `una password sbagliata non chiama l'app`() {
    val document = kit.open(context, r38Zip(File(dir, "cifrato.zip"), "segreto.enc" to "s".toByteArray()))
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    session.submitPassword("sbagliata".toCharArray())
    session.r38Settle()
    assertEquals(ArchiveProblem.WrongPassword, session.problem)
    assertTrue(requests.isEmpty())
    assertEquals("la pagina la chiede di nuovo", ArchiveAction.Export(), session.pending)
    document.close()
  }

  @Test fun `un archivio senza password da null`() {
    val document = kit.open(context, r38Zip(File(dir, "aperto.zip"), "nota.txt" to "n".toByteArray()))
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    assertNull(session.pending)
    assertEquals(listOf<String?>(null), seen)
    document.close()
  }

  @Test fun `la password non compare in toString`() {
    var text = ""
    onRequest = { text = it.toString() }
    val document = kit.open(context, r38Zip(File(dir, "cifrato.zip"), "segreto.enc" to "s".toByteArray()))
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    session.submitPassword("giusta".toCharArray())
    session.r38Settle()
    assertTrue(text.isNotEmpty())
    assertFalse("toString: $text", "giusta" in text)
    assertTrue("toString dice che c'è una password: $text", "password" in text)
    document.close()
  }
}
