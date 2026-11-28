package dev.antigravity.fluidengine.vault

import androidx.datastore.core.Serializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VaultDataStoreResetR4Test {
  @get:Rule val tmp = TemporaryFolder()

  private val name = stringPreferencesKey("profile_name")
  private val deletedProfile = "Profilo A (finto)"

  @Test fun resetForgetsAlreadyReadPreferencesWithinTheSameProcess() = withSection { section, dir, scope ->
    val before = section.preferencesDataStore("profile", scope = scope)
    before.edit { it[name] = deletedProfile }
    assertEquals(deletedProfile, before.data.first()[name])

    section.reset()

    assertFalse(File(dir, "profile/datastore/profile.preferences_pb.fv").exists())
    val reopened = section.preferencesDataStore("profile", scope = scope)
    assertNull(reopened.data.first()[name])
    assertNotSame(before, reopened)
    reopened.edit { it[name] = "Profilo B (finto)" }
    assertEquals("Profilo B (finto)", reopened.data.first()[name])
  }

  @Test fun theOldHandleCannotReadAfterReset() = withSection { section, _, scope ->
    val before = section.preferencesDataStore("profile", scope = scope)
    before.edit { it[name] = deletedProfile }
    assertEquals(deletedProfile, before.data.first()[name])

    section.reset()

    val read = runCatching { before.data.first()[name] }
    assertTrue("il vecchio store ha risposto: $read", read.exceptionOrNull() is CancellationException)
  }

  @Test fun theOldHandleCannotWriteAfterReset() = withSection { section, dir, scope ->
    val before = section.dataStore("profile", TextSerializer, scope = scope)
    before.updateData { deletedProfile }
    assertEquals(deletedProfile, before.data.first())

    section.reset()

    var transformed = false
    val write = runCatching {
      before.updateData {
        transformed = true
        "Profilo A (finto) modificato"
      }
    }
    assertFalse("il vecchio store ha riscritto il file", File(dir, "profile/datastore/profile.fv").exists())
    assertFalse("la trasformazione del vecchio store è stata eseguita", transformed)
    assertTrue(write.exceptionOrNull() is CancellationException)
    assertEquals(TextSerializer.defaultValue, section.dataStore("profile", TextSerializer, scope = scope).data.first())
  }

  @Test fun resetWaitsForAnInFlightWriteBeforeErasingTheSection() = withSection { section, dir, scope ->
    val writing = CompletableDeferred<Unit>()
    val closing = CompletableDeferred<Unit>()
    val letWriterClose = CompletableDeferred<Unit>()
    val serializer = object : Serializer<String> by TextSerializer {
      override suspend fun writeTo(t: String, output: OutputStream) {
        if (t == "scrittura in corso") {
          writing.complete(Unit)
          try {
            awaitCancellation()
          } finally {
            withContext(NonCancellable) {
              closing.complete(Unit)
              letWriterClose.await()
            }
          }
        }
        TextSerializer.writeTo(t, output)
      }
    }
    val before = section.dataStore("profile", serializer, scope = scope)
    before.updateData { deletedProfile }
    val onDisk = File(dir, "profile/datastore/profile.fv")

    coroutineScope {
      val write = async { runCatching { before.updateData { "scrittura in corso" } } }
      writing.await()
      val reset = async { section.reset() }
      try {
        val writerClosesFirst = select<Boolean> {
          closing.onAwait { true }
          reset.onAwait { false }
        }
        assertTrue("il ripristino ha finito mentre il vecchio scrittore era ancora attivo", writerClosesFirst)
        assertFalse(reset.isCompleted)
        assertTrue("il file è stato cancellato prima che lo scrittore finisse", onDisk.isFile)
        val reopen = runCatching { section.dataStore("profile", serializer, scope = scope) }
        assertTrue(reopen.exceptionOrNull() is IllegalStateException)
      } finally {
        letWriterClose.complete(Unit)
      }
      reset.await()
      assertTrue(write.await().exceptionOrNull() is CancellationException)
    }
    assertFalse(onDisk.exists())
    assertEquals(TextSerializer.defaultValue, section.dataStore("profile", serializer, scope = scope).data.first())
  }

  private fun withSection(
    block: suspend (VaultSection, File, CoroutineScope) -> Unit,
  ) = runBlocking {
    val dir = tmp.newFolder()
    val scope = CoroutineScope(coroutineContext + SupervisorJob())
    try {
      val section = FluidVault.create(dir, MemoryVaultKeystore(), clock = { 0L }, scope = scope).section("profile")
      withTimeout(10_000) { block(section, dir, scope) }
    } finally {
      scope.coroutineContext[Job]!!.cancelAndJoin()
    }
  }

  private object TextSerializer : Serializer<String> {
    override val defaultValue = ""
    override suspend fun readFrom(input: InputStream): String = input.readBytes().toString(Charsets.UTF_8)
    override suspend fun writeTo(t: String, output: OutputStream) = output.write(t.toByteArray(Charsets.UTF_8))
  }
}
