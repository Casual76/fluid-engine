package dev.antigravity.fluidengine.ai.keys

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.5 · E-318, nei DataStore in chiaro · Se il disco per un istante non risponde DataStore legge «vuoto», e lo rilegge **a
 * ogni scrittura**: la chiave API salvata in quel momento restava l'unica, e le altre erano perse. Lo stesso per gli accessi
 * ai connettori.
 *
 * L'inciampo è un file al posto della cartella (`ENOTDIR`): il file delle chiavi c'è, e chi lo cerca non lo sa dire.
 */
class R395E318PlainStoreTest {
  @get:Rule val tmp = TemporaryFolder()
  private val folder get() = File(tmp.root, "datastore")
  private val kept get() = File(tmp.root, "tenuta")
  private val file get() = File(folder, "ai_keys.preferences_pb")
  private val first = stringPreferencesKey("key_prima")
  private val second = stringPreferencesKey("key_seconda")

  private fun stumble() {
    Files.move(folder.toPath(), kept.toPath())
    assertTrue(folder.createNewFile())
  }

  private fun recover() {
    if (!kept.exists()) return
    assertTrue(folder.delete())
    Files.move(kept.toPath(), folder.toPath())
  }

  /** Un processo nuovo sullo stesso file. */
  private suspend fun <T> process(block: suspend (DataStore<Preferences>) -> T): T {
    val job: Job = SupervisorJob()
    try {
      return block(AiDataStores.open(file, CoroutineScope(Dispatchers.IO + job)))
    } finally {
      job.cancelAndJoin()
    }
  }

  private suspend fun saved(): Map<String, String> =
    process { store -> store.data.first().asMap().entries.associate { it.key.name to it.value.toString() } }

  @Test fun `salvare una chiave mentre il disco inciampa non cancella le altre`() = runBlocking {
    process { store -> store.edit { it[first] = "finta-1" } }
    for (alreadyOpen in listOf(false, true)) {
      process { store ->
        if (alreadyOpen) assertEquals("finta-1", store.data.first()[first])
        stumble()
        // Il disco torna subito dopo la lettura: la scrittura riuscirebbe.
        val e = runCatching { store.edit { recover(); it[second] = "finta-2" } }.exceptionOrNull()
        recover()
        assertTrue("chi salva sa che non è riuscito: $e", e is IOException)
        assertEquals("e nello stesso processo le altre si leggono", "finta-1", store.data.first()[first])
      }
      assertEquals(mapOf("key_prima" to "finta-1"), saved())
    }
    // E il tentativo dopo va.
    process { store -> store.edit { it[second] = "finta-2" } }
    assertEquals(mapOf("key_prima" to "finta-1", "key_seconda" to "finta-2"), saved())
  }

  @Test fun `se il disco torna mentre si salva, si salva tutto e nessuno se ne accorge`() = runBlocking {
    process { store -> store.edit { it[first] = "finta-1" } }
    process { store ->
      stumble()
      val back = launch(Dispatchers.IO) { delay(200); recover() }
      store.edit { it[second] = "finta-2" }
      back.join()
    }
    assertEquals(mapOf("key_prima" to "finta-1", "key_seconda" to "finta-2"), saved())
  }

  @Test fun `le chiavi che per un istante sembrano mancare tornano da sole`() = runBlocking {
    process { store -> store.edit { it[first] = "finta-1" } }
    process { store ->
      stumble()
      assertNull("intanto non cade, come prima", store.data.first()[first])
      recover()
      assertEquals("finta-1", withTimeout(10_000) { store.data.first { it[first] != null } }[first])
    }
  }

  @Test fun `un file mai nato, o svuotato, si scrive come sempre`() = runBlocking {
    process { store -> assertTrue(store.data.first().asMap().isEmpty()); store.edit { it[first] = "finta-1" } }
    process { store -> store.edit { it.clear() } }
    process { store -> store.edit { it[second] = "finta-2" } }
    assertEquals(mapOf("key_seconda" to "finta-2"), saved())
  }
}
