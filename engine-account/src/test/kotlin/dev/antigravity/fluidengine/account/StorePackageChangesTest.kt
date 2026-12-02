package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.ContentProvider
import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StorePackageChangesTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val pm = shadowOf(app.packageManager)
  private val config = AccountClientConfig(storePackage = "store.production", devStorePackage = "store.development", devBuild = true)
  private val signature = Signature("cafe")

  @After fun reset() = PampaAccount.configure(AccountClientConfig())

  @Test
  fun aRunningClientRereadsOnInstallReplaceAndRemoval() = runBlocking {
    install(app.packageName)
    val production = installStore(config.storePackage, "production")
    PampaAccount.configure(config)
    val client = PampaAccount.client(app)
    assertEquals("production", awaitAccount(client, "production").profile.id)

    val development = installStore(config.devStorePackage, "development")
    send(Intent.ACTION_PACKAGE_ADDED, config.devStorePackage)
    assertEquals("development", awaitAccount(client, "development").profile.id)

    development.account = "updated"
    send(Intent.ACTION_PACKAGE_REPLACED, config.devStorePackage)
    assertEquals("updated", awaitAccount(client, "updated").profile.id)

    pm.removePackage(config.devStorePackage)
    send(Intent.ACTION_PACKAGE_REMOVED, config.devStorePackage)
    assertEquals("production", awaitAccount(client, "production").profile.id)

    production.account = "unexpected"
    send(Intent.ACTION_PACKAGE_REMOVED, config.storePackage, replacing = true)
    send(Intent.ACTION_PACKAGE_ADDED, config.storePackage, replacing = true)
    send(Intent.ACTION_PACKAGE_ADDED, "unrelated.package")
    assertEquals("production", (client.state.value as AccountState.SignedIn).profile.id)
    Unit
  }

  @Test
  fun configuringAReplacementUnregistersTheOldClientReceiver() {
    fun watchers() = shadowOf(app).registeredReceivers.filter {
      it.intentFilter.hasAction(Intent.ACTION_PACKAGE_REPLACED)
    }
    PampaAccount.configure(config)
    val first = PampaAccount.client(app)
    assertTrue(first === PampaAccount.client(app))
    val original = watchers().single().broadcastReceiver
    PampaAccount.configure(config.copy(devBuild = false))
    assertTrue(watchers().isEmpty())
    PampaAccount.client(app)
    val current = watchers().single()
    assertTrue(current.broadcastReceiver !== original)
    assertEquals(Context.RECEIVER_NOT_EXPORTED, current.flags)
    assertEquals(1, current.intentFilter.countDataSchemeSpecificParts())
    assertEquals(config.storePackage, current.intentFilter.getDataSchemeSpecificPart(0).path)
  }

  private suspend fun awaitAccount(client: PampaAccountClient, id: String): AccountState.SignedIn =
    withTimeout(5_000) { client.state.first { it is AccountState.SignedIn && it.profile.id == id } as AccountState.SignedIn }

  private fun send(action: String, pkg: String, replacing: Boolean = false) {
    app.sendBroadcast(Intent(action, Uri.fromParts("package", pkg, null)).putExtra(Intent.EXTRA_REPLACING, replacing))
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun install(pkg: String): ApplicationInfo = ApplicationInfo().apply {
    packageName = pkg
    pm.installPackage(PackageInfo().also {
      it.packageName = pkg
      it.applicationInfo = this
      @Suppress("DEPRECATION")
      it.signatures = arrayOf(signature)
    })
  }

  private fun installStore(pkg: String, account: String): StoreProvider {
    val info = install(pkg)
    val authority = pkg + AccountProtocol.AUTHORITY_SUFFIX
    pm.addOrUpdateProvider(ProviderInfo().apply {
      name = StoreProvider::class.java.name
      packageName = pkg
      this.authority = authority
      applicationInfo = info
      metaData = Bundle().apply { putInt(AccountProtocol.META_HOST, 1) }
    })
    return StoreProvider(account).also { ShadowContentResolver.registerProviderInternal(authority, it) }
  }

  private class StoreProvider(@Volatile var account: String) : ContentProvider() {
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?) = Bundle().apply {
      val reply = when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> """{"capabilities":["state"]}"""
        AccountProtocol.METHOD_STATE -> """{"signedIn":true,"accountId":"$account"}"""
        else -> error("Unexpected method $method")
      }
      putString(AccountProtocol.KEY_JSON, reply)
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = 0
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null
  }
}
