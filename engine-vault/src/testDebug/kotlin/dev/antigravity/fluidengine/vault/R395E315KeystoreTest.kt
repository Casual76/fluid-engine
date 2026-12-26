package dev.antigravity.fluidengine.vault

import android.os.SystemClock
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.InvalidKeyException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.BadPaddingException
import javax.crypto.IllegalBlockSizeException
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.5 · E-315 e IA-2 · **Un inciampo del Keystore non è una chiave persa.** Il servizio delle chiavi che non risponde per
 * un istante diventava `Invalidated(KeyLost)` o `Corrupt`, e chi le riceve butta: le chiavi API, i file dello Store, un
 * DataStore intero. Oppure diventava «la chiave non c'è», e l'engine ne faceva una nuova sopra quella buona.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class R395E315KeystoreTest {
  private val dir: File = Files.createTempDirectory("e315").toFile()

  @Before fun install() = StumblingKeyStore.install()
  @After fun uninstall() = StumblingKeyStore.uninstall()

  /** Il servizio delle chiavi non risponde: come lo dice `getKey`, con la causa. */
  private fun busy() = UnrecoverableKeyException("Failed to obtain information about key").apply { initCause(Exception("SYSTEM_ERROR")) }

  private inline fun failure(block: () -> Unit): Throwable? = runCatching { block() }.exceptionOrNull()

  private fun assertUnavailable(e: Throwable?) {
    assertTrue("atteso Unavailable, è $e", e is VaultException.Unavailable)
    assertEquals(VaultUnavailability.KeystoreError, (e as VaultException.Unavailable).reason)
  }

  /** Fuori dal filo principale, dove lavorano la cassaforte e l'assistente. */
  private fun <T> offMain(block: () -> T): T {
    var result: Result<T>? = null
    thread { result = runCatching(block) }.join()
    return checkNotNull(result).getOrThrow()
  }

  // --- La chiave diretta --------------------------------------------------------------------------------------------

  private fun key() = FluidKeystoreKey("prova.e315", AndroidVaultKeystore())

  @Test fun `il servizio che non risponde è non disponibile, non una chiave persa`() {
    val sealed = key().seal("segreto".toByteArray())
    StumblingKeyStore.onGetKey = { throw busy() }
    assertUnavailable(failure { key().open(sealed) })
    StumblingKeyStore.calm()
    assertArrayEquals("segreto".toByteArray(), key().open(sealed))
  }

  @Test fun `una chiave invalidata per sempre è persa, con la causa o senza`() {
    val sealed = key().seal("segreto".toByteArray())
    val forever = listOf(
      // Android 8–16: `getKey` rifà l'eccezione col solo messaggio, senza causa.
      UnrecoverableKeyException("User changed or deleted their auth credentials"),
      UnrecoverableKeyException("Key permanently invalidated"),
      UnrecoverableKeyException("Failed to obtain information about key").apply { initCause(KeyPermanentlyInvalidatedException()) },
    )
    for (error in forever) {
      StumblingKeyStore.onGetKey = { throw error }
      assertTrue("${error.message}", failure { key().open(sealed) } is VaultException.Invalidated)
    }
    StumblingKeyStore.calm()
    StumblingKeyStore.keys.clear()
    assertTrue("una chiave che non c'è più", failure { key().open(sealed) } is VaultException.Invalidated)
  }

  /** L'eccezione vera di Android, come la fa il servizio delle chiavi. */
  private fun fromAndroid(code: Int, text: String): Exception = android.security.KeyStoreException::class.java
    .getConstructor(Int::class.javaPrimitiveType, String::class.java).newInstance(code, text)

  /** `getKey` fino ad Android 11, `Cipher.init` da Android 12 (e a volte su 10–11). */
  private fun bothWays(error: Exception): List<() -> Unit> = listOf(
    { StumblingKeyStore.onGetKey = { throw UnrecoverableKeyException("Failed to obtain information about key").apply { initCause(error) } } },
    { StumblingKeyStore.onInit = { throw InvalidKeyException("Keystore operation failed", error) } },
  )

  /**
   * Una chiave che il chip non riconosce più, di solito dopo un aggiornamento del sistema: «Invalid key blob» (−33), il caso
   * più comune. Da Android 13 il codice pubblico non la distingue (`ERROR_KEYMINT_FAILURE`), e dopo il testo c'è dell'altro.
   */
  @Test @Config(sdk = [28, 31, 34]) fun `una chiave che il chip non riconosce più è persa`() {
    val forever = listOf(
      fromAndroid(-33, "Invalid key blob"),
      fromAndroid(-33, "Invalid key blob (internal Keystore code: -33 message: In begin_operation.)"),
      fromAndroid(8, "Key blob corrupted"),
    )
    for (error in forever) {
      assertTrue("${error.message}", AndroidVaultKeystore.isKeyLost(InvalidKeyException("Keystore operation failed", error)))
      for (say in bothWays(error)) {
        StumblingKeyStore.calm()
        val sealed = key().seal("segreto".toByteArray())
        say()
        val e = failure { offMain { key().open(sealed) } }
        assertTrue("${error.message}: $e", e is VaultException.Invalidated)
      }
    }
    // Gli altri errori del servizio passano, anche se nel testo c'è la parola «key».
    for (error in listOf(fromAndroid(4, "System error"), fromAndroid(-1000, "Unknown error"), fromAndroid(-28, "Invalid operation handle"))) {
      for (say in bothWays(error)) {
        StumblingKeyStore.calm()
        val sealed = key().seal("segreto".toByteArray())
        say()
        assertUnavailable(failure { key().open(sealed) })
      }
    }
  }

  @Test @Config(sdk = [28, 34]) fun `una sezione con la chiave non più riconosciuta è persa, e si ricomincia`() = runBlocking {
    for (say in bothWays(fromAndroid(-33, "Invalid key blob"))) {
      StumblingKeyStore.calm()
      vault().section("note").values.putString("parola", "Gardenia")
      // Solo la chiave di adesso: una volta tolta il Keystore dice «non c'è», e quella nuova è buona.
      val dead = StumblingKeyStore.created
      val stillDead = { StumblingKeyStore.created == dead && StumblingKeyStore.keys.isNotEmpty() }
      say()
      val atGet = StumblingKeyStore.onGetKey
      val atInit = StumblingKeyStore.onInit
      StumblingKeyStore.onGetKey = { if (stillDead()) atGet?.invoke() }
      StumblingKeyStore.onInit = { if (stillDead()) atInit?.invoke() }
      val section = vault().section("note")
      assertTrue(failure { section.values.getString("parola") } is VaultException.Invalidated)
      // Leggere lo dice con l'eccezione; lo stato della sezione lo cambia `unlock`, la strada delle pagine dell'engine.
      val lost = VaultInvalidation.KeyLost
      assertEquals("la persona vede che è persa, non «riprova»", VaultUnlock.Lost(lost), section.unlock(VaultAuthenticator { VaultAuthResult.Success }))
      assertEquals(VaultSectionState.Lost(lost), section.state.value)
      section.reset()
      section.values.putString("parola", "Ortensia")
      assertEquals("Ortensia", section.values.getString("parola"))
      section.reset()
    }
  }

  @Test fun `persa si dice solo se il Keystore lo ripete`() {
    val sealed = key().seal("segreto".toByteArray())
    val error = fromAndroid(-33, "Invalid key blob")
    StumblingKeyStore.onInit = { StumblingKeyStore.calm(); throw InvalidKeyException("Keystore operation failed", error) }
    assertArrayEquals("segreto".toByteArray(), key().open(sealed))
    StumblingKeyStore.onGetKey = { StumblingKeyStore.calm(); throw UnrecoverableKeyException("chiave").apply { initCause(error) } }
    assertArrayEquals("segreto".toByteArray(), key().open(sealed))
  }

  /**
   * «Key blob corrupted» (Android 8–11) è anche un errore del disco, e «Invalid key blob» un archivio sicuro che non risponde: due
   * domande attaccate sentono la stessa risposta. Qui il guasto dura [millis] di orologio (`sleep` in Robolectric lo sposta senza
   * aspettare davvero), e il segreto e la chiave sono buoni.
   */
  private fun brokenFor(millis: Long): List<() -> Unit> = listOf(fromAndroid(8, "Key blob corrupted"), fromAndroid(-33, "Invalid key blob"))
    .flatMap { error -> bothWays(error) }
    .map { say ->
      {
        say()
        val atGet = StumblingKeyStore.onGetKey
        val atInit = StumblingKeyStore.onInit
        val end = SystemClock.elapsedRealtime() + millis
        StumblingKeyStore.onGetKey = { if (SystemClock.elapsedRealtime() < end) atGet?.invoke() }
        StumblingKeyStore.onInit = { if (SystemClock.elapsedRealtime() < end) atInit?.invoke() }
      }
    }

  @Test @Config(sdk = [28, 34]) fun `un guasto di mezzo secondo non è una chiave persa`() {
    val sealed = key().seal("segreto".toByteArray())
    for (stumble in brokenFor(500)) {
      stumble()
      assertArrayEquals("si legge", "segreto".toByteArray(), offMain { key().open(sealed) })
      stumble()
      offMain { key().seal("altro".toByteArray()) }
      assertEquals("salvando non nasce una chiave sopra quella buona", 1, StumblingKeyStore.created)
      StumblingKeyStore.calm()
      assertArrayEquals("segreto".toByteArray(), key().open(sealed))
    }
  }

  @Test fun `una chiave persa davvero fa aspettare un secondo una volta sola`() {
    val sealed = key().seal("segreto".toByteArray())
    val other = FluidKeystoreKey("prova.altra", AndroidVaultKeystore())
    val otherSealed = other.seal("altro".toByteArray())
    for (say in bothWays(fromAndroid(-33, "Invalid key blob"))) {
      StumblingKeyStore.calm()
      key().open(sealed) // risponde: quello che si sapeva di prima non vale più
      other.open(otherSealed)
      say()
      val times = List(3) {
        val asked = SystemClock.elapsedRealtime()
        assertTrue(failure { offMain { key().open(sealed) } } is VaultException.Invalidated)
        SystemClock.elapsedRealtime() - asked
      }
      assertTrue("la prima volta si aspetta: $times", times[0] >= 1_000)
      assertTrue("dopo no, neanche con un altro oggetto: $times", times[1] < 100 && times[2] < 100)
      val asked = SystemClock.elapsedRealtime()
      assertTrue(failure { offMain { other.open(otherSealed) } } is VaultException.Invalidated)
      assertTrue("un'altra chiave si conferma per conto suo", SystemClock.elapsedRealtime() - asked >= 1_000)
    }
  }

  /** «Persa» sentito leggendo, un minuto prima, non basta per buttare una chiave: chi salva la richiede da capo. */
  @Test @Config(sdk = [28, 34]) fun `un guasto lungo leggendo e poi uno breve salvando non rifanno la chiave`() {
    val sealed = key().seal("segreto".toByteArray())
    for ((long, short) in brokenFor(5_000).zip(brokenFor(5))) {
      long()
      assertTrue(failure { offMain { key().open(sealed) } } is VaultException.Invalidated)
      SystemClock.sleep(60_000) // passa, ma nessuno prova più ad aprirla
      short()
      offMain { key().seal("altro".toByteArray()) }
      assertEquals("la chiave è quella di prima", 1, StumblingKeyStore.created)
      StumblingKeyStore.calm()
      assertArrayEquals("segreto".toByteArray(), key().open(sealed))
    }
  }

  @Test fun `salvando sopra una chiave persa davvero il secondo si paga una volta`() {
    val before = key().seal("prima".toByteArray())
    StumblingKeyStore.onInit = { if (StumblingKeyStore.created == 1) throw InvalidKeyException("Keystore operation failed", fromAndroid(-33, "Invalid key blob")) }
    assertTrue(failure { offMain { key().open(before) } } is VaultException.Invalidated)
    val asked = SystemClock.elapsedRealtime()
    val after = offMain { key().seal("dopo".toByteArray()) }
    val waited = SystemClock.elapsedRealtime() - asked
    assertTrue("chi salva richiede, una volta: $waited", waited in 1_000L until 1_500L)
    assertEquals("e la chiave si rifà", 2, StumblingKeyStore.created)
    assertArrayEquals("dopo".toByteArray(), key().open(after))
  }

  @Test fun `sul filo principale non si aspetta, e persa si dice solo alla domanda dopo`() {
    val sealed = key().seal("segreto".toByteArray())
    val made = StumblingKeyStore.created
    for (say in bothWays(fromAndroid(-33, "Invalid key blob"))) {
      StumblingKeyStore.calm()
      key().open(sealed)
      say()
      val asked = SystemClock.elapsedRealtime()
      assertUnavailable(failure { key().open(sealed) })
      assertUnavailable(failure { key().seal("altro".toByteArray()) })
      assertTrue("nessuna attesa", SystemClock.elapsedRealtime() - asked < 100)
      SystemClock.sleep(1_000)
      assertTrue(failure { key().open(sealed) } is VaultException.Invalidated)
    }
    assertEquals(made, StumblingKeyStore.created)
  }

  /** La chiave ha appena aperto l'operazione: a metà strada «rovinata» può essere solo un inciampo. */
  @Test fun `persa detta a metà di una decifratura è solo non disponibile`() {
    val sealed = key().seal("segreto".toByteArray())
    StumblingKeyStore.onFinish = { throw IllegalBlockSizeException().apply { initCause(fromAndroid(-33, "Invalid key blob")) } }
    assertUnavailable(failure { offMain { key().open(sealed) } })
  }

  /** Android 8–11: il servizio che cade o non è ancora ripartito lancia tipi che nessuno raccoglieva. */
  @Test @Config(sdk = [30]) fun `il servizio caduto è non disponibile, e dopo lo stesso Keystore risponde`() {
    val sealed = key().seal("segreto".toByteArray())
    val same = FluidKeystoreKey("prova.e315", AndroidVaultKeystore())
    StumblingKeyStore.openBroken = true
    assertUnavailable(failure { same.open(sealed) })
    assertUnavailable(failure { same.seal("altro".toByteArray()) })
    StumblingKeyStore.calm()
    assertArrayEquals("segreto".toByteArray(), same.open(sealed))

    val fallen = ProviderException("Failed to communicate with keystore service")
    StumblingKeyStore.onInit = { throw fallen }
    assertUnavailable(failure { same.open(sealed) })
    StumblingKeyStore.calm()
    StumblingKeyStore.onFinish = { throw fallen }
    assertUnavailable(failure { same.open(sealed) })
    StumblingKeyStore.calm()
    assertArrayEquals("segreto".toByteArray(), same.open(sealed))
    assertEquals(1, StumblingKeyStore.created)
  }

  @Test fun `una chiave che per un istante sembra mancare non si rifà`() {
    val first = key().seal("prima".toByteArray())
    StumblingKeyStore.lies = 1 // containsAlias dice «no» per errore, getKey risponde
    val second = key().seal("seconda".toByteArray())
    assertEquals("una chiave sola", 1, StumblingKeyStore.created)

    StumblingKeyStore.lies = 1
    StumblingKeyStore.onGetKey = { throw busy() }
    assertUnavailable(failure { key().seal("terza".toByteArray()) })
    StumblingKeyStore.lies = 1
    assertTrue("nel dubbio la chiave c'è", key().exists)
    StumblingKeyStore.calm()
    assertEquals(1, StumblingKeyStore.created)
    assertArrayEquals("prima".toByteArray(), key().open(first))
    assertArrayEquals("seconda".toByteArray(), key().open(second))
  }

  /** La chiave c'è ancora col suo nome, ma non vale più: quello che chiudeva è perso, e senza una nuova non si salva più niente. */
  @Test fun `una chiave persa di sicuro ma ancora lì si rifà quando si chiude qualcosa`() {
    val before = key().seal("prima".toByteArray())
    // Solo finché c'è: una volta tolta il Keystore risponde «non c'è».
    StumblingKeyStore.onGetKey = {
      if (StumblingKeyStore.created == 1 && StumblingKeyStore.keys.isNotEmpty()) throw UnrecoverableKeyException("Key permanently invalidated")
    }
    assertTrue("aprire non rifà niente", failure { key().open(before) } is VaultException.Invalidated)
    assertEquals(1, StumblingKeyStore.created)
    val after = key().seal("dopo".toByteArray())
    assertEquals(2, StumblingKeyStore.created)
    assertArrayEquals("dopo".toByteArray(), key().open(after))
    key().seal("ancora".toByteArray())
    assertEquals("una volta sola", 2, StumblingKeyStore.created)
  }

  /** Fino ad Android 11 il servizio dice «non trovata» anche per un errore del suo disco: una contraddizione, non una perdita. */
  @Test @Config(sdk = [30]) fun `una chiave che c'era e un attimo dopo no non si rifà`() {
    val before = key().seal("prima".toByteArray())
    StumblingKeyStore.onGetKey = { StumblingKeyStore.nulls = 99; StumblingKeyStore.lies = 99 }
    assertUnavailable(failure { key().seal("dopo".toByteArray()) })
    StumblingKeyStore.calm()
    assertEquals(1, StumblingKeyStore.created)
    assertArrayEquals("prima".toByteArray(), key().open(before))
  }

  /** Quella protetta dall'impronta o dal codice la persona l'ha scelta: che non valga più lo decide lei, come prima. */
  @Test fun `una chiave con un'autenticazione che non vale più si dice e non si rifà`() {
    val mine = FluidKeystoreKey("prova.auth", AndroidVaultKeystore(), VaultKeySpec(auth = VaultKeyAuth.Recent(30)))
    mine.seal("prima".toByteArray())
    val made = StumblingKeyStore.created
    StumblingKeyStore.onInit = { throw KeyPermanentlyInvalidatedException() }
    assertTrue(failure { mine.seal("dopo".toByteArray()) } is VaultException.Invalidated)
    assertEquals(made, StumblingKeyStore.created)
  }

  @Test @Config(sdk = [30]) fun `fino ad Android 11 un solo non c'è non basta`() {
    val sealed = key().seal("segreto".toByteArray())
    // Il servizio cade fra le due domande: «no» anche da getKey, una volta.
    StumblingKeyStore.nulls = 1
    assertArrayEquals("segreto".toByteArray(), key().open(sealed))
    StumblingKeyStore.nulls = 1
    StumblingKeyStore.lies = 1
    key().seal("altro".toByteArray())
    assertEquals(1, StumblingKeyStore.created)
    assertArrayEquals("segreto".toByteArray(), key().open(sealed))
  }

  @Test fun `una cifratura interrotta dal servizio non è un dato rovinato`() {
    val sealed = key().seal("segreto".toByteArray())
    val system = Exception("android.security.KeyStoreException: SYSTEM_ERROR")
    for (error in listOf(IllegalBlockSizeException().apply { initCause(system) }, BadPaddingException().apply { initCause(system) })) {
      StumblingKeyStore.onFinish = { throw error }
      assertUnavailable(failure { key().open(sealed) })
    }
    StumblingKeyStore.onFinish = { throw IllegalBlockSizeException().apply { initCause(KeyPermanentlyInvalidatedException()) } }
    assertTrue(failure { key().open(sealed) } is VaultException.Invalidated)
    StumblingKeyStore.calm()
    // Rovinato davvero: un byte cambiato, o un pezzo che manca.
    val touched = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
    assertTrue(failure { key().open(touched) } is VaultException.Corrupt)
    assertTrue(failure { key().open(sealed.copyOf(20)) } is VaultException.Corrupt)
    assertArrayEquals("segreto".toByteArray(), key().open(sealed))
  }

  @Test fun `cancellare la chiave la cancella anche se sembra mancare`() {
    key().seal("segreto".toByteArray())
    StumblingKeyStore.lies = 1
    key().delete()
    assertTrue("un «no» falso la dava per distrutta, ed era ancora lì", StumblingKeyStore.keys.isEmpty())
    key().delete()
  }

  // --- Una sezione -------------------------------------------------------------------------------------------------

  private fun vault() = FluidVault.create(dir = dir, keystore = AndroidVaultKeystore(), labels = VaultLabels(), clock = { 1_000L })

  @Test fun `una sezione che non si apre per un istante non è persa`() = runBlocking {
    vault().section("note").values.putString("parola", "Gardenia")
    StumblingKeyStore.onGetKey = { throw busy() }
    val section = vault().section("note")
    assertUnavailable(failure { section.values.getString("parola") })
    assertEquals(VaultUnlock.Unavailable(VaultUnavailability.KeystoreError), section.unlock(VaultAuthenticator { VaultAuthResult.Success }))
    assertFalse("${section.state.value}", section.state.value is VaultSectionState.Lost)
    StumblingKeyStore.calm()
    assertEquals("Gardenia", section.values.getString("parola"))
  }

  /** Le chiavi API di Fluid Weather stanno così: un DataStore cifrato che, se rovinato, riparte vuoto. */
  @Test fun `un DataStore cifrato non riparte vuoto per un inciampo`() = runBlocking {
    val name = stringPreferencesKey("key_meteo")
    fun store(job: Job) = vault().section("provider_keys").preferencesDataStore(
      "keys", corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }, scope = CoroutineScope(Dispatchers.IO + job),
    )
    val first = SupervisorJob()
    store(first).edit { it[name] = "chiave finta" }
    first.cancelAndJoin()

    // Un inciampo solo: subito dopo il servizio risponde, e scrivere il vuoto riuscirebbe.
    val stumbles = listOf<() -> Unit>(
      { StumblingKeyStore.onGetKey = { StumblingKeyStore.calm(); throw busy() } },
      { StumblingKeyStore.onFinish = { StumblingKeyStore.calm(); throw IllegalBlockSizeException().apply { initCause(Exception("SYSTEM_ERROR")) } } },
    )
    for (stumble in stumbles) {
      stumble()
      val job = SupervisorJob()
      val broken = store(job)
      val e = failure { broken.data.first() }
      assertTrue("un errore che un'app con un DataStore si aspetta, è $e", e is IOException)
      assertEquals("la chiave è ancora lì", "chiave finta", broken.data.first()[name])
      job.cancelAndJoin()
    }
  }

  // --- Ripristinare ------------------------------------------------------------------------------------------------

  @Test fun `il ripristino riprova la chiave, e se risponde non butta niente`() = runBlocking {
    vault().section("note").values.putString("parola", "Gardenia")
    val section = vault().section("note")
    StumblingKeyStore.onGetKey = { throw busy() }
    assertTrue(failure { section.values.getString("parola") } != null)
    // L'app propone «Ricomincia», la persona tocca, e intanto il servizio è tornato.
    StumblingKeyStore.calm()
    assertUnavailable(failure { section.reset() })
    assertEquals("Gardenia", section.values.getString("parola"))
    // Una sezione sana si ripristina quando lo si chiede, com'è sempre stato.
    section.reset()
    assertNull(section.values.getString("parola"))
  }

  /** La persona tocca «Ricomincia» dopo un guasto lungo ormai passato, e proprio lì la chiave inciampa. */
  @Test @Config(sdk = [28, 34]) fun `un guasto lungo leggendo e poi uno breve ripristinando non buttano la sezione`() = runBlocking {
    for ((long, short) in brokenFor(5_000).zip(brokenFor(5))) {
      StumblingKeyStore.calm()
      vault().section("note").values.putString("parola", "Gardenia")
      val section = vault().section("note")
      long()
      assertTrue(failure { section.values.getString("parola") } is VaultException.Invalidated)
      SystemClock.sleep(60_000)
      short()
      assertUnavailable(failure { section.reset() })
      assertEquals("Gardenia", section.values.getString("parola"))
      section.reset()
    }
  }

  @Test fun `il ripristino di una sezione persa davvero va avanti`() = runBlocking {
    vault().section("note").values.putString("parola", "Gardenia")
    StumblingKeyStore.keys.clear()
    val section = vault().section("note")
    assertTrue(failure { section.values.getString("parola") } is VaultException.Invalidated)
    section.reset()
    section.values.putString("parola", "Ortensia")
    assertEquals("Ortensia", vault().section("note").values.getString("parola"))
  }
}
