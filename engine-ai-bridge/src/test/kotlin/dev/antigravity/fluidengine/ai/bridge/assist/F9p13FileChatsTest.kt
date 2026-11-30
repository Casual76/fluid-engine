package dev.antigravity.fluidengine.ai.bridge.assist

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * F9.13 · Il registro dell'app (§ 8.5): la revisione e' una stringa opaca confrontata cosi' com'e', un file cambiato va in
 * una chat nuova, solo impronte col sale sul disco, al piu' 200 file, la voce tolta quando la chat non c'e' piu'.
 */
class F9p13FileChatsTest {

  @Test fun `la revisione e' opaca - si confronta cosi' com'e', anche senza essere un'impronta`() {
    val chats = AiAssistFileChats.inMemory()
    // Quella dell'archivio: identita', peso, data, id sul server (non un'impronta del contenuto).
    val revision = "nas:share/id=4711|size=1834221|mtime=1764000000000"
    chats.remember("archivio:4711", revision, "chatSegretaDiProva0001")
    assertEquals("chatSegretaDiProva0001", chats.chatFor("archivio:4711", revision))
    // Un carattere diverso e' un'altra revisione: un file cambiato va in una chat nuova.
    assertNull(chats.chatFor("archivio:4711", "nas:share/id=4711|size=1834222|mtime=1764000000000"))
    assertNull(chats.chatFor("archivio:4711", revision.uppercase()))
    assertNull(chats.chatFor("archivio:4712", revision))
    // Identita' e revisione non si confondono spostando il confine.
    chats.remember("ab", "c", "chatUnoUnoUnoUnoUno01")
    assertNull(chats.chatFor("a", "bc"))
  }

  @Test fun `sul disco solo impronte col sale, e si ritrova riaprendo`() {
    val dir = Files.createTempDirectory("f9p13-chats").toFile()
    val chats = AiAssistFileChats.inDirectory(dir)
    chats.remember("Contratti/Contratto affitto.pdf", "rev-segreta-123", "chatSegretaDiProva0001")
    val written = dir.listFiles()!!.filter { it.name.endsWith(".json") }.joinToString { it.readText() }
    assertFalse(written.contains("Contratto"))
    assertFalse(written.contains("rev-segreta"))
    // Lo stesso registro riaperto (l'app rinata) ritrova la chat, col sale salvato accanto.
    assertEquals("chatSegretaDiProva0001", AiAssistFileChats.inDirectory(dir).chatFor("Contratti/Contratto affitto.pdf", "rev-segreta-123"))
    // Un altro sale (un'altra installazione) non la ritrova.
    val other = Files.createTempDirectory("f9p13-chats-altra").toFile()
    assertNull(AiAssistFileChats.inDirectory(other).chatFor("Contratti/Contratto affitto.pdf", "rev-segreta-123"))
    assertFalse(chats.toString().contains("chatSegreta"))
    // Il sale c'e' davvero: lo stesso file nelle due installazioni, alla stessa ora, da' due impronte diverse (senza sale
    // chi legge il disco potrebbe provare i nomi dei file uno per uno).
    val a = Files.createTempDirectory("f9p13-chats-a").toFile()
    val b = Files.createTempDirectory("f9p13-chats-b").toFile()
    AiAssistFileChats.inDirectory(a, clock = { 7L }).remember("Contratti/Contratto affitto.pdf", "rev-segreta-123", "chatSegretaDiProva0001")
    AiAssistFileChats.inDirectory(b, clock = { 7L }).remember("Contratti/Contratto affitto.pdf", "rev-segreta-123", "chatSegretaDiProva0001")
    fun json(dir: java.io.File) = dir.listFiles()!!.filter { it.name.endsWith(".json") }.joinToString { it.readText() }
    assertFalse("due installazioni, la stessa impronta", json(a) == json(b))
  }

  @Test fun `al piu' 200 file - esce il meno usato, e la voce si toglie quando la chat non c'e' piu'`() {
    var now = 0L
    val chats = AiAssistFileChats.inDirectory(Files.createTempDirectory("f9p13-chats").toFile(), clock = { now++ })
    (1..200).forEach { chats.remember("file$it", "r", "chat${it.toString().padStart(18, '0')}") }
    // Il primo si usa adesso: resta.
    chats.chatFor("file1", "r")
    chats.remember("file201", "r", "chat201000000000000000")
    assertEquals(200, chats.size)
    assertEquals("chat000000000000000001", chats.chatFor("file1", "r"))
    assertNull("il meno usato e' uscito", chats.chatFor("file2", "r"))
    chats.forgetChat("chat000000000000000001")
    assertNull(chats.chatFor("file1", "r"))
    assertEquals(199, chats.size)
  }
}
