package dev.antigravity.fluidengine.vault

import android.app.Application
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** R38 · K-08 · Il Keystore finto che conta le chiavi create e tolte. Compila anche sulla base (`cf4862a0`). */
internal class CountingKeystore(private val inner: MemoryVaultKeystore) : VaultKeystore by inner {
  var created = 0
    private set
  var deleted = 0
    private set
  val aliases: Set<String> get() = inner.aliases

  override fun delete(alias: String) {
    if (inner.contains(alias)) deleted++
    inner.delete(alias)
  }

  override fun createSecretKey(alias: String, spec: VaultKeySpec): VaultKeyInfo {
    created++
    return inner.createSecretKey(alias, spec)
  }

  override fun createKeyPair(alias: String, spec: VaultKeySpec): VaultKeyInfo {
    created++
    return inner.createKeyPair(alias, spec)
  }
}

/**
 * R38 · K-08 · L'`Application` che segna ogni strada verso la memoria normale (CE) da quando è [armed], come quella di
 * `R38K08GlassSignalsTest` in `engine-ui` (dalla revisione: `RevisioneProbeApplication`).
 */
class R38K08VaultProbeApplication : Application() {
  @Volatile var armed = false
  val touched = CopyOnWriteArrayList<String>()

  private fun ce(what: String) {
    if (armed) touched += what
  }

  override fun getNoBackupFilesDir(): File = super.getNoBackupFilesDir().also { ce("noBackupFilesDir") }
  override fun getFilesDir(): File = super.getFilesDir().also { ce("filesDir") }
  override fun getCacheDir(): File = super.getCacheDir().also { ce("cacheDir") }
  override fun getDataDir(): File = super.getDataDir().also { ce("dataDir") }
}
