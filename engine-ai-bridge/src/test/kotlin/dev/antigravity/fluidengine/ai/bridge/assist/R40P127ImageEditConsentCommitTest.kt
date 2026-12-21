package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * R40 · P-127 · Il consenso per la modifica delle foto (`image_edit`) si salva in modo sincrono (`commit()`), non con
 * `apply()`, così un «no» non si perde se il processo viene ucciso subito dopo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class R40P127ImageEditConsentCommitTest {

  private class SpyPrefs(private val delegate: SharedPreferences, var commitResult: Boolean = true) : SharedPreferences by delegate {
    var commits = 0
    var applies = 0

    override fun edit(): SharedPreferences.Editor {
      val inner = delegate.edit()
      return object : SharedPreferences.Editor by inner {
        override fun putString(key: String?, value: String?): SharedPreferences.Editor { inner.putString(key, value); return this }
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor { inner.putLong(key, value); return this }
        override fun remove(key: String?): SharedPreferences.Editor { inner.remove(key); return this }
        override fun clear(): SharedPreferences.Editor { inner.clear(); return this }
        override fun commit(): Boolean {
          commits++
          return if (commitResult) inner.commit() else false
        }
        override fun apply() {
          applies++
          inner.apply()
        }
      }
    }
  }

  private fun spyStore(name: String): Pair<SharedPreferencesAiAssistConsentStore, SpyPrefs> {
    val app = RuntimeEnvironment.getApplication()
    val spy = SpyPrefs(app.getSharedPreferences(name, Context.MODE_PRIVATE))
    val ctx = object : ContextWrapper(app) {
      override fun getApplicationContext(): Context = this
      override fun getSharedPreferences(n: String?, mode: Int): SharedPreferences = spy
    }
    return SharedPreferencesAiAssistConsentStore(ctx, name) to spy
  }

  @Test fun `P-127 il no e il si per image_edit usano commit sincrono e non toccano la revisione trascrizione`() {
    val (store, spy) = spyStore("r40-p127-commit")
    val pkg = "dev.pampa.mycloudgallery"

    store.setNeedConsent(pkg, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertEquals("image_edit Denied deve chiamare commit()", 1, spy.commits)
    assertEquals("image_edit Denied non deve usare apply()", 0, spy.applies)
    assertEquals(AiAssistConsentState.Denied, store.needConsent(pkg, AiAssistError.NeedsImageEdit))
    assertEquals("non deve alterare transcriptionRevision", 0L, store.transcriptionRevision(pkg))

    store.setNeedConsent(pkg, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
    assertEquals("image_edit Allowed deve chiamare commit()", 2, spy.commits)
    assertEquals("image_edit Allowed non deve usare apply()", 0, spy.applies)
    assertEquals(AiAssistConsentState.Allowed, store.needConsent(pkg, AiAssistError.NeedsImageEdit))

    spy.commitResult = false
    assertThrows(IllegalStateException::class.java) {
      store.setNeedConsent(pkg, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    }
    assertEquals(3, spy.commits)
  }
}
