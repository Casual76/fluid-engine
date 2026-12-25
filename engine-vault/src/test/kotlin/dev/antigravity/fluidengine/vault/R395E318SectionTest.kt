package dev.antigravity.fluidengine.vault

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.5 · E-318 · Una lettura non fa nascere una sezione, e una sezione nasce solo se la sua scheda manca **di sicuro** e
 * nella sua cartella non c'è niente. Trovata da Fluid Keyboard (`:words/Irr1Test`): bastava che la scheda non si vedesse per
 * un tentativo, e la lettura rifaceva la chiave sopra quella buona.
 *
 * Due modi di non vedere un file: **sparito** (spostato per un attimo) e **in dubbio** (un collegamento che rimanda a se
 * stesso: `File.exists()` dice «no», ma il sistema non ha detto «non c'è»). Solo dati finti.
 */
class R395E318SectionTest {
  @get:Rule val tmp = TemporaryFolder()

  private val keys = MemoryVaultKeystore(clock = { 1_000L })
  private val dir: File by lazy { tmp.newFolder("cassaforte") }

  /** Una cassaforte nuova sulla stessa cartella e sullo stesso Keystore, come dopo un riavvio dell'app. */
  private fun cold(): FluidVault = FluidVault.create(dir = dir, keystore = keys, labels = VaultLabels(), clock = { 1_000L })

  private fun section(name: String = "note") = cold().section(name)

  private suspend fun hidden(file: File, block: suspend () -> Unit) {
    val away = File(tmp.root, "${file.name}.tenuto-fuori")
    Files.move(file.toPath(), away.toPath())
    try {
      block()
    } finally {
      Files.move(away.toPath(), file.toPath(), REPLACE_EXISTING)
    }
  }

  private suspend fun inDoubt(file: File, block: suspend () -> Unit) = hidden(file) {
    Files.createSymbolicLink(file.toPath(), File(file.name).toPath())
    assertFalse("la prova conta sul «no» di File.exists()", file.exists())
    block()
  }

  private suspend fun failure(block: suspend () -> Unit): Throwable? = try {
    block()
    null
  } catch (e: Exception) {
    e
  }

  private suspend fun refused(what: String, block: suspend () -> Unit) {
    val e = failure(block)
    assertTrue("$what: atteso Unavailable, è $e", generateSequence(e) { it.cause }.any { it is VaultException.Unavailable })
  }

  // --- 1 · una lettura non crea -------------------------------------------------------------------------------------

  @Test fun `leggere una sezione che non c'è rende vuoto e non fa nascere niente`() = runBlocking {
    val fresh = section("mai-nata")
    assertNull(fresh.values.getString("k"))
    assertNull(fresh.values.getBytes("k"))
    assertEquals(emptySet<String>(), fresh.values.keys())
    assertFalse(fresh.values.contains("k"))
    assertTrue(failure { fresh.file("foto").read() } is FileNotFoundException)
    assertTrue(failure { fresh.file("foto").openChannel() } is FileNotFoundException)
    val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    assertTrue(fresh.preferencesDataStore("conti", scope = scope).data.first().asMap().isEmpty())
    assertEquals("nessuna chiave", emptySet<String>(), keys.aliases)
    assertFalse("nessuna scheda", File(dir, "mai-nata.key").exists())

    fresh.values.putString("k", "prima scrittura")
    assertEquals(1, keys.aliases.size)
    assertEquals("prima scrittura", section("mai-nata").values.getString("k"))
    scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin()
  }

  // --- la prova di Fluid Keyboard: la scheda non si vede per un tentativo --------------------------------------------

  @Test fun `una lettura mentre la scheda non si vede non toglie l'accesso ai valori`() = runBlocking {
    section().values.putString("parola", "Gardenia")
    val before = keys.aliases
    hidden(File(dir, "note.key")) { refused("lettura") { section().values.getString("parola") } }
    assertEquals("nessuna chiave fatta o tolta", before, keys.aliases)
    assertEquals("Gardenia", section().values.getString("parola"))
  }

  @Test fun `una lettura mentre la scheda non si vede non toglie l'accesso ai file`() = runBlocking {
    section().file("appunti").write("Giardino".toByteArray())
    val before = keys.aliases
    hidden(File(dir, "note.key")) { refused("lettura") { section().file("appunti").read() } }
    assertEquals(before, keys.aliases)
    assertArrayEquals("Giardino".toByteArray(), section().file("appunti").read())
  }

  // --- 2 · nasce solo se manca di sicuro e non ci sono dati ----------------------------------------------------------

  @Test fun `con dei dati senza scheda anche una scrittura si ferma, e non cambia niente`() = runBlocking {
    section().values.putString("parola", "Gardenia")
    val before = keys.aliases
    hidden(File(dir, "note.key")) {
      refused("scrittura") { section().values.putString("altra", "x") }
      refused("file") { section().file("nuovo").write(byteArrayOf(1)) }
      refused("sigillo") { section().seal(byteArrayOf(1)) }
      assertFalse("nessuna scheda nuova", File(dir, "note.key").exists())
    }
    assertEquals(before, keys.aliases)
    assertEquals(setOf("parola"), section().values.keys())
  }

  @Test fun `una scheda in dubbio non fa rinascere una sezione che ha solo scatole fuori`() = runBlocking {
    val box = section("chiavi").seal("radice finta".toByteArray(), "io".toByteArray())
    val before = keys.aliases
    inDoubt(File(dir, "chiavi.key")) {
      refused("apertura") { section("chiavi").open(box, "io".toByteArray()) }
      refused("sigillo") { section("chiavi").seal(byteArrayOf(1)) }
    }
    assertEquals(before, keys.aliases)
    assertArrayEquals("radice finta".toByteArray(), section("chiavi").open(box, "io".toByteArray()))
  }

  @Test fun `una scheda che non si legge non viene rifatta`() = runBlocking {
    section().values.putString("parola", "Gardenia")
    val card = File(dir, "note.key")
    val good = card.readBytes()
    val before = keys.aliases
    card.writeBytes(ByteArray(40) { 7 })
    assertTrue(failure { section().values.putString("altra", "x") } is VaultException.Corrupt)
    assertEquals(before, keys.aliases)
    card.writeBytes(good)
    assertEquals("Gardenia", section().values.getString("parola"))
  }

  // --- 3 · mai togliere una chiave trovata lì ------------------------------------------------------------------------

  @Test fun `una chiave orfana resta, e la sezione nasce con un nome nuovo`() = runBlocking {
    // L'app chiusa fra la chiave e la scheda: la chiave c'è, la scheda e i dati no.
    val orphan = "fluidvault.default.note.k1"
    keys.createSecretKey(orphan, VaultKeySpec())
    val sealed = keys.aesEncrypt(orphan).let { op -> op.iv to op.finish("chiuso prima".toByteArray()) }
    section().values.putString("parola", "Gardenia")
    assertEquals("Gardenia", section().values.getString("parola"))
    assertTrue("la chiave trovata lì resta", orphan in keys.aliases)
    assertArrayEquals("chiuso prima".toByteArray(), keys.aesDecrypt(orphan, sealed.first).finish(sealed.second))
  }

  @Test fun `una scheda che non si scrive non lascia chiavi in giro`() = runBlocking {
    val obstacle = File(dir, ".note.key.tmp").apply { assertTrue(mkdirs()) }
    repeat(3) { assertTrue(failure { section().values.putString("parola", "x") } != null) }
    assertEquals(emptySet<String>(), keys.aliases)
    assertTrue(obstacle.delete())
    section().values.putString("parola", "Gardenia")
    assertEquals("Gardenia", section().values.getString("parola"))
  }

  // --- 4 · l'impronta e reset ------------------------------------------------------------------------------------------

  @Test fun `una sezione all'impronta non rinasce sopra i suoi dati`() = runBlocking {
    val access = VaultAccess.Biometric()
    cold().section("segrete", access).apply {
      assertEquals(VaultUnlock.Opened(), unlock(FakeAuthenticator(keys)))
      values.putString("nota", "4821")
      lock()
    }
    val before = keys.aliases
    hidden(File(dir, "segrete.key")) {
      val result = cold().section("segrete", access).unlock(FakeAuthenticator(keys))
      assertTrue("$result", result is VaultUnlock.Unavailable)
    }
    assertEquals(before, keys.aliases)
    cold().section("segrete", access).apply {
      assertEquals(VaultUnlock.Opened(), unlock(FakeAuthenticator(keys)))
      assertEquals("4821", values.getString("nota"))
    }
    Unit
  }

  @Test fun `le chiavi dell'impronta e della riserva trovate lì restano`() = runBlocking {
    val orphans = setOf("fluidvault.default.segrete.b1", "fluidvault.default.segrete.r1")
    keys.createKeyPair("fluidvault.default.segrete.b1", VaultKeySpec(auth = VaultKeyAuth.BiometricEachUse))
    keys.createKeyPair("fluidvault.default.segrete.r1", VaultKeySpec(auth = VaultKeyAuth.Recent(30)))
    val before = orphans.associateWith { keys.publicKey(it) }
    val access = VaultAccess.Biometric()
    cold().section("segrete", access).apply {
      assertEquals(VaultUnlock.Opened(), unlock(FakeAuthenticator(keys)))
      values.putString("nota", "4821")
    }
    assertEquals("le chiavi trovate lì sono ancora le stesse", before, orphans.associateWith { keys.publicKey(it) })
    cold().section("segrete", access).apply {
      assertEquals(VaultUnlock.Opened(), unlock(FakeAuthenticator(keys)))
      assertEquals("4821", values.getString("nota"))
    }
    Unit
  }

  @Test fun `reset svuota anche una sezione rimasta senza scheda, e dopo si riparte`() = runBlocking {
    section().values.putString("parola", "Gardenia")
    assertTrue(File(dir, "note.key").delete())
    val stuck = section()
    refused("lettura") { stuck.values.getString("parola") }
    stuck.reset()
    assertNull(stuck.values.getString("parola"))
    stuck.values.putString("parola", "Ortensia")
    assertEquals("Ortensia", section().values.getString("parola"))
  }

  // --- 5 · i valori, i file e i DataStore ------------------------------------------------------------------------------

  @Test fun `dei valori che non si vedono non si riscrivono con una voce sola`() = runBlocking {
    section().values.apply { putString("a", "1"); putString("b", "2") }
    val file = File(dir, "note/values.fv")
    inDoubt(file) {
      refused("lettura") { section().values.getString("a") }
      refused("scrittura") { section().values.putString("c", "3") }
    }
    assertEquals(setOf("a", "b"), section().values.keys())
  }

  @Test fun `un file in dubbio non è «non c'è»`() = runBlocking {
    section().file("memoria").write("ricordi".toByteArray())
    inDoubt(File(dir, "note/files/memoria.fvs")) {
      val file = section().file("memoria")
      assertTrue("nel dubbio c'è: chi legge riceve l'errore, non un vuoto", file.exists)
      refused("lettura") { file.read() }
      refused("canale") { file.openChannel() }
    }
    assertArrayEquals("ricordi".toByteArray(), section().file("memoria").read())
  }

  @Test fun `un DataStore in dubbio non dà il valore di serie`() = runBlocking {
    val key = stringPreferencesKey("tema")
    val first = SupervisorJob()
    section().preferencesDataStore("conti", scope = CoroutineScope(Dispatchers.IO + first)).edit { it[key] = "scuro" }
    first.cancelAndJoin()
    val second = SupervisorJob()
    inDoubt(File(dir, "note/datastore/conti.preferences_pb.fv")) {
      refused("lettura") { section().preferencesDataStore("conti", scope = CoroutineScope(Dispatchers.IO + second)).data.first() }
    }
    second.cancelAndJoin()
    assertEquals("scuro", section().preferencesDataStore("conti").data.first()[key])
  }

  // --- una sezione nata con la R39.4 -----------------------------------------------------------------------------------

  @Test fun `una sezione nata con la R39_4 si apre identica, senza riscrivere niente`() = runBlocking {
    // La scheda e i valori scritti a mano, campo per campo, come li scrive la R39.4: niente codice di questa versione.
    val dataKey = ByteArray(32) { (it * 7).toByte() }
    val alias = "fluidvault.default.vecchia.k1"
    keys.createSecretKey(alias, VaultKeySpec())
    val op = keys.aesEncrypt(alias)
    op.associate("fluid-vault/v1/default/vecchia/key".toByteArray())
    val wrapped = op.iv + op.finish(dataKey)
    val card = record {
      writeInt(0x46564B31); writeInt(1); writeInt(0); writeInt(1)
      field(alias.toByteArray()); field(wrapped)
      writeInt(-1); writeInt(-1)
      writeInt(VaultReserve.None.ordinal); writeInt(-1); writeInt(-1)
      writeInt(0)
    }
    val plain = record { writeInt(0x46565631); writeInt(1); field("iban".toByteArray()); field("IT60X05".toByteArray()) }
    val valuesKey = VaultCrypto.hkdf(dataKey, ByteArray(0), "fluid-vault/v1/values".toByteArray())
    val values = VaultCrypto.seal(valuesKey, plain, "fluid-vault/v1/default/vecchia/values".toByteArray())
    val cardFile = File(dir, "vecchia.key").apply { writeBytes(card) }
    val valuesFile = File(dir, "vecchia/values.fv").apply { parentFile!!.mkdirs(); writeBytes(values) }

    val old = section("vecchia")
    assertEquals("IT60X05", old.values.getString("iban"))
    assertArrayEquals("la scheda resta quella", card, cardFile.readBytes())
    assertArrayEquals(values, valuesFile.readBytes())
    assertEquals(setOf(alias), keys.aliases)
    old.values.putString("bic", "ABCD")
    assertArrayEquals("anche dopo una scrittura", card, cardFile.readBytes())
    assertEquals(setOf(alias), keys.aliases)
    assertEquals(setOf("iban", "bic"), section("vecchia").values.keys())
  }

  private fun record(block: DataOutputStream.() -> Unit): ByteArray =
    ByteArrayOutputStream().also { DataOutputStream(it).block() }.toByteArray()

  private fun DataOutputStream.field(bytes: ByteArray) {
    writeInt(bytes.size)
    write(bytes)
  }
}
