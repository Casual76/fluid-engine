package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowContentResolver

/**
 * F8.72 · Uno Store finto per le prove di K-09.3 e K-09.4: risponde a `negotiate`, `state` e `appearance` (il tema
 * comune [mode]) e conta le domande, per sapere quante volte l'app è tornata dallo Store.
 */
internal class F8p72CountingStore(
  @Volatile var mode: String = "dark",
  @Volatile var accent: String? = null,
) : ContentProvider() {
  private val calls = ConcurrentHashMap<String, AtomicInteger>()

  fun count(method: String): Int = calls[method]?.get() ?: 0

  override fun onCreate() = true

  override fun call(method: String, arg: String?, extras: Bundle?) = Bundle().apply {
    calls.getOrPut(method) { AtomicInteger() }.incrementAndGet()
    val reply = when (method) {
      AccountProtocol.METHOD_NEGOTIATE -> """{"capabilities":["state","appearance"]}"""
      AccountProtocol.METHOD_STATE -> """{"signedIn":true,"accountId":"prova"}"""
      AccountProtocol.METHOD_APPEARANCE -> {
        val withAccent = accent?.let { ""","appearance.accent":"$it"""" } ?: ""
        """{"version":1,"global":{"appearance.mode":"$mode"$withAccent},"followGlobal":true}"""
      }
      else -> """{"ok":false,"reason":"unsupported"}"""
    }
    putString(AccountProtocol.KEY_JSON, reply)
  }

  override fun getType(uri: Uri): String? = null
  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = 0
  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null

  companion object {
    private val signature = Signature("cafe")

    /** Installa l'app e lo Store [storePackage] con la stessa firma, e mette lo Store finto dietro la sua autorità. */
    fun install(app: Application, storePackage: String, mode: String = "dark", accent: String? = null): F8p72CountingStore {
      val pm = shadowOf(app.packageManager)
      fun installPackage(pkg: String): ApplicationInfo = ApplicationInfo().apply {
        packageName = pkg
        pm.installPackage(PackageInfo().also {
          it.packageName = pkg
          it.applicationInfo = this
          @Suppress("DEPRECATION")
          it.signatures = arrayOf(signature)
        })
      }
      installPackage(app.packageName)
      val info = installPackage(storePackage)
      val authority = storePackage + AccountProtocol.AUTHORITY_SUFFIX
      pm.addOrUpdateProvider(ProviderInfo().apply {
        name = F8p72CountingStore::class.java.name
        packageName = storePackage
        this.authority = authority
        applicationInfo = info
        metaData = Bundle().apply { putInt(AccountProtocol.META_HOST, 1) }
      })
      return F8p72CountingStore(mode, accent).also { ShadowContentResolver.registerProviderInternal(authority, it) }
    }
  }
}
