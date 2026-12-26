package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.people.chat.ChatPrefs
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.chat.ChatSignIn
import dev.antigravity.fluidengine.people.chat.PeopleChatArchive
import dev.antigravity.fluidengine.people.chat.PeopleChatGrants
import dev.antigravity.fluidengine.people.chat.PeopleChatHost
import dev.antigravity.fluidengine.people.chat.PeopleChatMethods
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.groups.GroupArchive
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39.5 · IA-1 · **«Il file non c'è» detto per errore**, negli archivi delle persone. `File.exists()` risponde «no» anche
 * quando il disco dà un errore di un istante: la persona, la rubrica, i gruppi, la coda di Mail, i permessi e i sigilli lo
 * leggevano come «è nuovo», ripartivano vuoti e alla prima scrittura coprivano il file buono. Qui il file c'è e il disco
 * non sa dirlo: al suo posto, per la durata di un blocco, c'è un collegamento che gira su sé stesso (`ELOOP`).
 */
class R395IA1PeopleTest {
  private val dir: File = Files.createTempDirectory("ia1-persone").toFile()
  private val vault = MemoryPersonVault()

  /** [file] c'è, ma per la durata di [block] il disco risponde con un errore a chi lo cerca. */
  private inline fun <T> inDoubt(file: File, block: () -> T): T {
    val kept = File(file.parentFile, "tenuto-${file.name}")
    Files.move(file.toPath(), kept.toPath())
    Files.createSymbolicLink(file.toPath(), file.toPath().fileName)
    try {
      return block()
    } finally {
      Files.deleteIfExists(file.toPath())
      Files.move(kept.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
  }

  private fun stillInDoubt(file: File) = Files.isSymbolicLink(file.toPath())

  private inline fun failure(block: () -> Unit): Throwable? = runCatching { block() }.exceptionOrNull()

  // --- La persona -------------------------------------------------------------------------------------------------

  private fun persona() = PersonaStore(dir, vault)
  private val rootFile get() = File(dir, "persona-radice.bin")
  private val workFile get() = File(dir, "persona-lavoro.bin")

  @Test
  fun `nel dubbio la persona c'è e la radice non si riscrive`() {
    val me = persona().create("Ada").code
    val root = rootFile.readBytes()
    inDoubt(workFile) {
      assertTrue("«c'è» finché non si sa il contrario", persona().exists)
      assertNotNull("una persona nuova coprirebbe la radice", failure { persona().create("Un'altra") })
      assertTrue(failure { persona().identity() } is IOException)
      assertArrayEquals(root, rootFile.readBytes())
    }
    assertArrayEquals(root, rootFile.readBytes())
    assertEquals(me, persona().identity()!!.code)
  }

  @Test
  fun `una radice rimasta sola non si copre, si mette accanto`() {
    persona().create("Ada")
    val root = rootFile.readBytes()
    assertTrue(workFile.delete())
    inDoubt(rootFile) { assertTrue(failure { persona().create("Ada") } is IOException) }
    // La nascita interrotta fra le due scritture deve poter ripartire.
    persona().create("Ada")
    val aside = dir.listFiles { f -> f.name.startsWith("persona-radice.bin.rotto-") }!!.single()
    assertArrayEquals("la radice di prima resta", root, aside.readBytes())
    persona().wipe()
    assertTrue("l'uscita toglie anche lei: ${dir.list()?.toList()}", dir.list()!!.isEmpty())
  }

  @Test
  fun `l'uscita toglie tutta la persona, e se non ci riesce lo dice`() {
    persona().create("Ada")
    assertTrue(rootFile.delete())
    Files.createSymbolicLink(rootFile.toPath(), rootFile.toPath().fileName)
    persona().wipe()
    assertFalse("il file che non risponde se ne va come gli altri", stillInDoubt(rootFile))
    assertFalse(workFile.exists())

    persona().create("Ada")
    assertTrue(rootFile.delete())
    assertTrue(File(rootFile, "dentro").mkdirs()) // una radice che non si riesce a togliere
    assertTrue("metà persona rimasta va detta", failure { persona().wipe() } is IOException)
    assertFalse("e intanto il resto se n'è andato", workFile.exists())
  }

  // --- La rubrica, i gruppi, la coda di Mail, i permessi, i sigilli ------------------------------------------------

  @Test
  fun `lo stato delle persone nel dubbio non riparte vuoto`() {
    val file = File(dir, "persone.bin")
    PeopleStateStore(file, vault).save(PeopleState().apply { cursor = 42; blocked += "casella-di-qualcuno" })
    val store = PeopleStateStore(file, vault)
    inDoubt(file) { assertTrue(failure { store.reload() } is IOException) }
    assertNull(store.setAside)
    // Il cambio dopo si appoggia su quello che c'era.
    store.save(store.load().apply { cursor = 43 })
    val again = PeopleStateStore(file, vault).load()
    assertEquals(43, again.cursor)
    assertEquals(setOf("casella-di-qualcuno"), again.blocked)
  }

  /**
   * **Pampa Store legge [PeopleState.deviceTag] per sapere se i contatti sono ripartiti da vuoto**: lo tiene accanto alla copia
   * della rubrica, e se è cambiato non carica quella vuota al posto della buona. Quindi: casuale in ogni stato nuovo, lo stesso
   * finché lo stato vive.
   */
  @Test
  fun `il nome del dispositivo cambia solo quando lo stato rinasce`() {
    val file = File(dir, "persone.bin")
    val store = PeopleStateStore(file, vault)
    val born = store.load().deviceTag
    assertTrue(born.isNotBlank())
    assertNotEquals("ogni stato nuovo ne ha uno suo", born, PeopleState().deviceTag)
    store.save(store.load().apply { cursor = 7 })
    assertEquals(born, store.load().deviceTag)
    assertEquals("dopo una rilettura", born, store.reload().deviceTag)
    assertEquals("dopo un riavvio", born, PeopleStateStore(file, vault).load().deviceTag)

    file.writeBytes(byteArrayOf(1, 2, 3)) // non si apre più
    val again = PeopleStateStore(file, vault)
    val reborn = again.load().deviceTag
    assertNotNull(again.setAside)
    assertNotEquals("è ripartito da vuoto", born, reborn)
    again.save(again.load())
    assertEquals(reborn, PeopleStateStore(file, vault).load().deviceTag)

    assertTrue(file.delete())
    assertNotEquals(reborn, PeopleStateStore(file, vault).load().deviceTag)
  }

  @Test
  fun `se lo scambio non riesce lo stato di prima resta`() {
    val file = File(dir, "persone.bin")
    assertTrue(file.mkdirs()) // una cartella: un file non può prendere il suo posto
    assertTrue(failure { PeopleStateStore(file, vault).save(PeopleState()) } is IOException)
    assertTrue("prima si toglieva, e poi si riprovava", file.isDirectory)
  }

  @Test
  fun `i gruppi nel dubbio non ripartono vuoti`() {
    val file = File(dir, "gruppi.bin")
    GroupArchive(file, vault).edit { it.add("gita") }
    val archive = GroupArchive(file, vault)
    inDoubt(file) {
      assertTrue(failure { archive.edit { it.add("altro") } } is IOException)
      assertTrue(stillInDoubt(file))
    }
    archive.edit { it.add("altro") }
    val again = GroupArchive(file, vault)
    assertTrue(again.peek { it.get("gita") != null && it.get("altro") != null })
  }

  @Test
  fun `una copia di prima dei gruppi nel dubbio non si dà per persa`() {
    val file = File(dir, "gruppi.bin")
    GroupArchive(file, vault).edit { it.add("gita") }
    val old = File(dir, "gruppi.bin.prima")
    assertTrue(file.renameTo(old)) // lo scambio caduto a metà: c'è solo la copia di prima
    inDoubt(old) {
      assertTrue(failure { GroupArchive(file, vault).edit { it.add("altro") } } is IOException)
      assertFalse(file.exists())
    }
    assertTrue(GroupArchive(file, vault).peek { it.get("gita") != null })
  }

  @Test
  fun `la coda di Mail nel dubbio non riparte con un nome nuovo`() {
    val who = ChatSignIn("acc-1", "ingresso-1")
    val queue = PeopleChatArchive(dir, vault).open(who, "persona-1").queueId
    val file = dir.listFiles { f -> f.name.startsWith("chat-") }!!.single()
    inDoubt(file) {
      assertTrue(failure { PeopleChatArchive(dir, vault).open(who, "persona-1") } is IOException)
      assertTrue("leggere non scrive", stillInDoubt(file))
    }
    assertEquals(queue, PeopleChatArchive(dir, vault).open(who, "persona-1").queueId)
  }

  @Test
  fun `i permessi della Chat nel dubbio non si azzerano`() {
    val file = File(dir, "permessi.json")
    val who = ChatSignIn("acc-1", "ingresso-1")
    PeopleChatGrants(file).apply {
      give(who, "dev.pampa.mail", 1_000L)
      setPrefs("acc-1", ChatPrefs(receipts = false))
    }
    inDoubt(file) {
      val now = PeopleChatGrants(file)
      assertTrue(failure { now.prefs("acc-1") } is IOException)
      failure { now.setPrefs("acc-2", ChatPrefs(typing = false)) }
      assertTrue(stillInDoubt(file))
    }
    val later = PeopleChatGrants(file)
    assertEquals(ChatPrefs(receipts = false), later.prefs("acc-1"))
    assertEquals(mapOf("dev.pampa.mail" to 1_000L), later.granted("acc-1"))
  }

  /** `PeopleChatHost.session()` che lancia vuol dire «per ora non lo so»: Mail riprova, e tiene il suo permesso. */
  @Test
  fun `una sessione che non si legge non è un'uscita nemmeno per la Chat`() = runBlocking {
    val host = object : PeopleChatHost {
      override fun signedIn(): ChatSignIn? = throw IOException("la sessione adesso non si legge")
      override fun people(): PeopleClient? = null
      override fun installedAt(packageName: String): Long? = 1_000L
    }
    val chat = PeopleChatMethods(host, PeopleChatGrants(File(dir, "permessi.json")), PeopleChatArchive(dir, vault))
    for (method in listOf(ChatWire.HELLO, ChatWire.PULL)) {
      val answer = chat.handle("dev.pampa.mail", method, JsonObject(emptyMap()))
      assertEquals("$method: $answer", JsonPrimitive("unavailable"), answer["reason"])
    }
  }

  @Test
  fun `i sigilli nel dubbio non sono conversazioni senza sigillo`() {
    val pair = SealPair(alessioDevices = 1)
    val (s, _) = pair.rite()
    val file = File(pair.a.dev.dir, PeopleChatSeals.FILE_NAME)
    inDoubt(file) {
      val now = SealSide(pair.a.dev)
      assertTrue(failure { now.seals.stateOf(pair.cidA) } is IOException)
      assertTrue(stillInDoubt(file))
    }
    val later = SealSide(pair.a.dev)
    assertEquals(PeopleChatSeals.ACTIVE, later.seals.stateOf(pair.cidA))
    assertTrue(later.seals.isOpenHere(pair.cidA, s))
  }

  // --- La rubrica vuota non copre quella del server ----------------------------------------------------------------

  @Test
  fun `una rubrica ripartita da vuoto non va sul server finché non riprende la copia`() = runBlocking {
    val server = FakePeopleServer()
    val ada = BenchPerson(server, "Ada", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    befriendForSeals(ada, bruno)
    val key = PampaCrypto.random(32)
    val good = ada.client.exportRubrica(ada.account.id, 1, key, 1)
    val file = File(ada.first.dir, "persone.bin")
    file.writeBytes(ByteArray(file.length().toInt()) { 7 }) // il file guasto

    fun client() = PeopleClient(
      ada.first.persona, PeopleStateStore(file, ada.first.vault), PeopleApi(ada.first.device.http, ada.first.device.auth), PeopleConfig(),
      clock = { server.now },
    )
    assertNull(client().contact(bruno.code))
    assertTrue("la copia vuota coprirebbe quella buona", failure { client().exportRubrica(ada.account.id, 1, key, 2) } is IOException)
    client().apply {
      // Un cambio qualunque salva lo stato nuovo: dopo un riavvio la regola vale ancora.
      runCatching { block(bruno.code) }
    }
    assertTrue(failure { client().exportRubrica(ada.account.id, 1, key, 2) } is IOException)

    val back = client()
    back.importRubrica(ada.account.id, good, 1) { key }
    assertNotNull(back.contact(bruno.code))
    assertNull("ripresa la copia, si riparte", failure { client().exportRubrica(ada.account.id, 1, key, 2) })
  }

  @Test
  fun `una rubrica ripartita si dice, e ripartire da qui lo sceglie la persona`() = runBlocking {
    val server = FakePeopleServer()
    val ada = BenchPerson(server, "Ada", deviceCount = 1)
    val key = PampaCrypto.random(32)
    assertFalse(ada.client.rubricaRestarted)
    assertNull("una rubrica nuova parte da sola", failure { ada.client.exportRubrica(ada.account.id, 1, key, 2) })
    val file = File(ada.first.dir, "persone.bin")
    file.writeBytes(ByteArray(0)) // rimasto vuoto dopo uno spegnimento: non è un file che manca

    fun client() = PeopleClient(
      ada.first.persona, PeopleStateStore(file, ada.first.vault), PeopleApi(ada.first.device.http, ada.first.device.auth), PeopleConfig(),
      clock = { server.now },
    )
    assertTrue(client().rubricaRestarted)
    assertTrue("anche in un altro processo", client().rubricaRestarted)
    assertNull("la prima versione non copre niente", failure { client().exportRubrica(ada.account.id, 1, key, 1) })
    client().acceptRestartedRubrica()
    assertFalse(client().rubricaRestarted)
    assertNull(failure { client().exportRubrica(ada.account.id, 1, key, 2) })
  }
}
