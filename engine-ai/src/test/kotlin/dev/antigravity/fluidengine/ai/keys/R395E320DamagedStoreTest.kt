package dev.antigravity.fluidengine.ai.keys

import dev.antigravity.fluidengine.foundation.damagedCopiesOf
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.5 · E-320 · Un file dell'assistente rovinato si cancellava per ripartire. Ora va accanto: si riparte lo stesso, e quello
 * che c'era dentro si può ancora recuperare.
 */
class R395E320DamagedStoreTest {
  @get:Rule val tmp = TemporaryFolder()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @After fun stop() = scope.cancel()

  @Test fun `un file rovinato va accanto con dentro quello che aveva`() = runBlocking {
    val file = File(tmp.root, "ai.preferences_pb")
    val ruined = ByteArray(64) { 0xFF.toByte() }
    file.writeBytes(ruined)
    val store = AiSettingsStore.open(file, scope = scope)
    store.setSpeakReplies(true)
    assertTrue("si riparte", store.current().speakReplies)
    val aside = damagedCopiesOf(file)
    assertEquals(1, aside.size)
    assertArrayEquals(ruined, aside.single().readBytes())
  }

  @Test fun `un file sano non lascia niente accanto`() = runBlocking {
    val file = File(tmp.root, "ai.preferences_pb")
    AiSettingsStore.open(file, scope = scope).setSpeakReplies(true)
    assertEquals(emptyList<File>(), damagedCopiesOf(file))
  }
}
