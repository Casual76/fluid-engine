package dev.antigravity.fluidengine.net

import java.io.File
import java.net.InetAddress
import java.net.MalformedURLException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R37 · punto 3 della review R36 · `EngineHttp` controlla lo schema dell'indirizzo **all'inizio**: solo `http` e `https`.
 *
 * Prima lo schema si guardava solo sui rinvii (`Location`), dopo aver aperto la connessione: un primo indirizzo `file:`,
 * `ftp:` o `jar:` arrivava al `openConnection() as HttpURLConnection` e finiva in una `ClassCastException` senza
 * spiegazione, e `download` prima creava la cartella di destinazione e un file temporaneo. Ora ognuna delle tre chiamate
 * ([EngineHttp.readText], [EngineHttp.get], [EngineHttp.download]) rifiuta lo schema sbagliato con una
 * `IllegalArgumentException` prima di toccare la rete o il disco; un indirizzo senza schema resta una
 * `MalformedURLException` come prima.
 */
class R37EngineHttpSchemeTest {
  private lateinit var folder: File
  private lateinit var server: MockWebServer

  @Before fun setUp() {
    folder = Files.createTempDirectory("r37http").toFile()
    server = MockWebServer().apply { start(InetAddress.getByName("localhost"), 0) }
  }

  @After fun tearDown() {
    server.shutdown()
    folder.deleteRecursively()
  }

  // `mailto:` e' qui solo perche' la JVM delle prove ha un gestore per quello schema e lo rifiuta con l'`IllegalArgumentException`.
  // Su Android `URL("mailto:…")` lancia gia' una `MalformedURLException` («Unknown protocol»): lo dice la scheda `moduli/net.md`.
  private val wrong = listOf("file:///etc/hostname", "ftp://example.org/manifest.json", "jar:file:///tmp/x.jar!/y", "mailto:a@b.it")

  private fun failure(block: suspend () -> Unit): Throwable? = runBlocking { runCatching { block() }.exceptionOrNull() }

  @Test fun `readText rifiuta uno schema che non e' http o https, prima di aprire`() {
    for (url in wrong) {
      val error = failure { EngineHttp().readText(url) }
      assertTrue("$url: ${error?.javaClass?.simpleName}", error is IllegalArgumentException)
    }
  }

  @Test fun `get rifiuta uno schema che non e' http o https, prima di aprire`() {
    for (url in wrong) {
      val error = failure { EngineHttp().get(url) }
      assertTrue("$url: ${error?.javaClass?.simpleName}", error is IllegalArgumentException)
    }
  }

  @Test fun `download rifiuta lo schema prima di creare la cartella e il file temporaneo`() {
    val target = File(folder, "nuova/sotto/notes.apk")
    for (url in wrong) {
      val error = failure { EngineHttp().download(url, target) }
      assertTrue("$url: ${error?.javaClass?.simpleName}", error is IllegalArgumentException)
      assertFalse("$url: la cartella di destinazione non si crea", File(folder, "nuova").exists())
    }
    assertEquals("nessun file temporaneo rimasto", emptyList<String>(), folder.list()!!.toList())
  }

  @Test fun `il messaggio dice lo schema e non l'indirizzo, che puo' portare un token`() {
    val error = failure { EngineHttp().readText("ftp://utente:segreto@example.org/manifest.json?token=abc") }
    assertTrue(error is IllegalArgumentException)
    assertFalse(error!!.message.orEmpty().contains("segreto"))
    assertFalse(error.message.orEmpty().contains("abc"))
    assertTrue(error.message.orEmpty().contains("ftp"))
  }

  @Test fun `un indirizzo senza schema resta una MalformedURLException, come prima`() {
    assertTrue(failure { EngineHttp().readText("manifest.json") } is MalformedURLException)
    assertTrue(failure { EngineHttp().get("senza schema") } is MalformedURLException)
  }

  @Test fun `http e https passano, anche scritti in maiuscolo`() = runBlocking {
    server.enqueue(MockResponse().setBody("{\"ok\":true}"))
    val upper = "HTTP://localhost:${server.port}/manifest.json"
    assertEquals("{\"ok\":true}", EngineHttp().readText(upper))
    server.enqueue(MockResponse().setBody("{\"ok\":2}"))
    assertEquals("{\"ok\":2}", EngineHttp().get(server.url("/manifest.json").toString()).body)
    server.enqueue(MockResponse().setBody("apk"))
    val saved = EngineHttp().download(server.url("/notes.apk").toString(), File(folder, "ok/notes.apk"))
    assertEquals("apk", saved.readText())
  }
}
