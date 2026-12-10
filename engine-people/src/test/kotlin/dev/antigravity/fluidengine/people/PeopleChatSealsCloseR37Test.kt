package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import dev.antigravity.fluidengine.account.crypto.SealDerivations
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
import dev.antigravity.fluidengine.people.store.PeopleChatSeals.SendCheck
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.put
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · ST-12 · `PeopleChatSeals.close()`: lo Store che ri-adotta lo stesso account azzera subito le chiavi dei sigilli
 * che l'istanza tiene in memoria, senza aspettare il GC, e **non tocca il file**: l'istanza nuova, sullo stesso file,
 * ritrova i sigilli e le loro chiavi (a differenza di [PeopleChatSeals.wipe], che è l'uscita e cancella il file).
 */
class PeopleChatSealsCloseR37Test {
  private val word = SEAL_WORD

  /** Gli array delle chiavi che l'istanza tiene in memoria **adesso** (non copie): per vedere se si azzerano. */
  private fun held(seals: PeopleChatSeals): List<ByteArray> {
    val loaded = PeopleChatSeals::class.java.getDeclaredField("loaded").apply { isAccessible = true }.get(seals) ?: return emptyList()
    val keys = loaded.javaClass.getDeclaredField("keys").apply { isAccessible = true }.get(loaded)
    @Suppress("UNCHECKED_CAST")
    return (keys as Map<String, Map<String, ByteArray>>).values.flatMap { it.values }
  }

  private fun ByteArray.isZero() = all { it == 0.toByte() }

  @Test
  fun `close azzera le chiavi in memoria e il file resta com'e'`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val (s, _) = t.rite()
    val file = File(t.a.dev.dir, PeopleChatSeals.FILE_NAME)
    val keys = held(t.a.seals)
    assertTrue("prima ci sono chiavi vere in memoria", keys.isNotEmpty() && keys.none { it.isZero() })
    assertEquals(SendCheck.Sealed(s), t.a.seals.sendCheck(t.cidA))
    val before = file.readBytes()

    t.a.seals.close()

    assertTrue("le chiavi in memoria sono azzerate subito", keys.all { it.isZero() })
    assertTrue("il file non si cancella", file.exists())
    assertArrayEquals("e non si riscrive", before, file.readBytes())
    // Lo Store ri-adotta lo stesso account: l'istanza nuova, sullo stesso file, ritrova il sigillo e la sua chiave.
    val adopted = SealSide(t.alessio.first)
    assertTrue(adopted.seals.isOpenHere(t.cidA, s))
    assertEquals(SendCheck.Sealed(s), adopted.seals.sendCheck(t.cidA))
    assertEquals(PeopleChatSeals.ACTIVE, adopted.seals.stateOf(t.cidA))
    assertTrue(held(adopted.seals).let { it.isNotEmpty() && it.none { k -> k.isZero() } })
  }

  @Test
  fun `chiamata due volte, o su uno Store che non ha niente, non fa danni e non crea il file`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val file = File(t.a.dev.dir, PeopleChatSeals.FILE_NAME)
    assertFalse(file.exists())
    t.a.seals.close()
    t.a.seals.close()
    assertFalse("close non scrive niente", file.exists())
    val (s, _) = t.rite()
    t.a.seals.close()
    t.a.seals.close()
    assertTrue(file.exists())
    assertTrue(SealSide(t.alessio.first).seals.isOpenHere(t.cidA, s))
  }

  @Test
  fun `un'istanza chiusa resta usabile - rilegge il file, e il file e' quello di sempre`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val (s, _) = t.rite()
    t.a.seals.close()
    assertEquals(PeopleChatSeals.ACTIVE, t.a.seals.stateOf(t.cidA))
    assertTrue(t.a.seals.isOpenHere(t.cidA, s))
  }

  /** Alessio con un Argon2id che si ferma finché la prova lo lascia andare. */
  private class Slow(t: SealPair) {
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val side = SealSide(
      t.alessio.first,
      SealDerivations(stretch = { w, salt, kdf ->
        started.countDown()
        release.await()
        PampaSeals.stretch(w, salt, kdf)
      }),
    )
  }

  @Test
  fun `una derivazione partita prima di close non rimette la chiave ne la proposta`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val slow = Slow(t)
    val beginning = async(Dispatchers.IO) { slow.side.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", word) } }
    assertTrue(slow.started.await(30, TimeUnit.SECONDS))
    slow.side.seals.close()
    slow.release.countDown()
    val r = beginning.await()
    assertEquals(r.toString(), "not_ready", r.reason())
    assertNull(slow.side.seals.stateOf(t.cidA))
    assertTrue("nessuna chiave in memoria", held(slow.side.seals).isEmpty())
    assertTrue(t.m.pickupRaw().none { it.rite() != null })
  }
}
