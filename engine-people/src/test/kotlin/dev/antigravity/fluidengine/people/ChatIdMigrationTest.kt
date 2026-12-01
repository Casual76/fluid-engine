package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaChatIds
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChatIdMigrationTest {
  @get:Rule val folder = TemporaryFolder()

  @Test
  fun `la prima lettura sbloccata aggiorna il vecchio file delle chiavi di lavoro`() {
    val vault = MemoryPersonVault()
    val dir = folder.newFolder()
    val original = PersonaStore(dir, vault).create("Ada")
    val file = File(dir, "persona-lavoro.bin")
    val aad = "pampa/v1/persona|lavoro".encodeToByteArray()
    fun readWork() = Json.parseToJsonElement(
      vault.open(PersonKeyRole.WORK, file.readBytes(), aad).decodeToString(),
    ).jsonObject

    val beforeM46 = JsonObject(readWork() - "chatIdSecret")
    file.writeBytes(vault.seal(PersonKeyRole.WORK, beforeM46.toString().encodeToByteArray(), aad))
    val updated = PersonaStore(dir, vault)
    vault.motherLocked = true
    assertEquals(original.card, updated.identity()?.card)
    assertFalse(readWork().containsKey("chatIdSecret"))
    assertThrows(PersonLockedException::class.java) { updated.withChatIdSecret(PampaChatIds::persona) }

    vault.motherLocked = false
    assertEquals(original.card, updated.identity()?.card)
    val migrated = readWork()
    val secret = migrated["chatIdSecret"]
    assertNotNull("il segreto deve essere nel file della persona in classe consegna", secret)
    assertEquals(32, PampaBase64.decode(secret!!.jsonPrimitive.content).size)
    assertEquals(beforeM46, JsonObject(migrated - "chatIdSecret"))
  }
}
