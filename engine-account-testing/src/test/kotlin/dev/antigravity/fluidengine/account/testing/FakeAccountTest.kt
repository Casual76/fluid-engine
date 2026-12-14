package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeAccountTest {
  private val store = FakeChatStore()
  private val client = PampaAccountClient({ store.host }, store, elapsed = { store.clock.now })

  private fun state(store: FakeChatStore): JsonObject =
    (store.call(FakeChatStore.AUTHORITY, AccountProtocol.METHOD_STATE, JsonObject(emptyMap())) as CallResult.Ok).json

  @Test
  fun readsAndWritesAppearanceWhileSignedOut() = runBlocking {
    assertEquals(AccountState.SignedOut, client.refresh())
    val reply = (store.call(FakeChatStore.AUTHORITY, AccountProtocol.METHOD_APPEARANCE, JsonObject(emptyMap())) as CallResult.Ok).json
    assertEquals(JsonObject(emptyMap()), reply["global"])
    assertNull(reply["override"])
    assertEquals(JsonPrimitive(true), reply["followGlobal"])

    val exception = mapOf("appearance.mode" to "dark", "appearance.accent" to "#345678", "appearance.glass" to "0.3", "icon.set" to "dark")
    client.setAppearanceException(false, exception)
    assertFalse(client.appearance.value.followGlobal)
    assertEquals(exception, client.appearance.value.override)
    val written = client.appearance.value
    client.refresh()
    assertEquals(written, client.appearance.value)

    client.setAppearanceException(true, null)
    assertTrue(client.appearance.value.version > written.version)
    assertTrue(client.appearance.value.followGlobal)
    assertNull(client.appearance.value.override)
  }

  @Test
  fun aSceneChangesGlobalAppearanceAndAnAppCanChooseWhetherToFollow() = runBlocking {
    val global = mapOf("appearance.mode" to "dark", "appearance.accent" to "#345678", "appearance.glass" to "0.3", "icon.set" to "clear")
    val personal = mapOf("appearance.mode" to "light", "icon.set" to "dark")
    val notices = mutableListOf<List<String>>()
    store.onNotice = { notices += it; runBlocking { client.onChanged(it) } }
    val scene: ChatScene = store
    scene.appearance(global, personal, follow = false)
    val first = client.appearance.value
    assertEquals(global, first.global)
    assertEquals("light", first.effective("appearance.mode"))
    assertEquals("#345678", first.effective("appearance.accent"))
    assertEquals("0.3", first.effective("appearance.glass"))
    assertEquals("dark", first.effective("icon.set"))

    client.setAppearanceException(true, personal)
    val second = client.appearance.value
    assertTrue(second.version > first.version)
    assertEquals(personal, second.override)
    assertEquals("dark", second.effective("appearance.mode"))
    assertEquals("clear", second.effective("icon.set"))
    assertEquals(List(2) { listOf(AccountProtocol.What.APPEARANCE) }, notices)

    val restarted = FakeChatStore(store.clock, store.disk)
    val reopened = PampaAccountClient({ restarted.host }, restarted)
    reopened.refresh()
    assertEquals(second, reopened.appearance.value)
  }

  @Test
  fun remoteExitSurvivesRestartAndReachesTheRealClient() = runBlocking {
    store.signIn()
    store.remoteWipe()
    assertEquals(store.clock.now, (state(store)["remoteExitAt"] as? JsonPrimitive)?.longOrNull)
    val restarted = FakeChatStore(store.clock, store.disk)
    assertEquals(state(store), state(restarted))
    val reopened = PampaAccountClient({ restarted.host }, restarted)
    var wipes = 0
    reopened.onWiped { wipes++ }
    reopened.refresh()
    reopened.refresh()
    assertEquals(1, wipes)
  }

  @Test
  fun remoteExitFailureBackoffWorksOnPureJvmWithoutRobolectric() = runBlocking {
    store.signIn()
    store.remoteWipe()
    val restarted = FakeChatStore(store.clock, store.disk)
    val reopened = PampaAccountClient({ restarted.host }, restarted)
    var attempts = 0
    reopened.onWiped {
      attempts++
      throw IllegalStateException("pulizia fallita in prova JVM")
    }
    try {
      reopened.refresh()
      reopened.refresh()
      assertEquals(1, attempts)
    } finally {
      reopened.close()
    }
  }

  @Test
  fun signInEmitsStateAndOrdinarySignOutDoesNotMarkRemoteExit() {
    val notices = mutableListOf<List<String>>()
    store.onNotice = { notices += it; runBlocking { client.onChanged(it) } }
    store.signIn()
    assertEquals(listOf(listOf(AccountProtocol.What.STATE)), notices)
    assertTrue(client.state.value is AccountState.SignedIn)

    store.signOut()
    assertEquals(AccountState.SignedOut, client.state.value)
    assertNull(state(store)["remoteExitAt"])
  }
}
