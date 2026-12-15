package dev.antigravity.fluidengine.ai.bridge

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Bundle
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, shadows = [R39P96ToolHostTest.Providers::class])
class R39P96ToolHostTest {
  // Robolectric 4.17 restituisce sempre null qui. Usiamo i provider dei pacchetti installati nella prova.
  @Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
  class Providers : ShadowApplicationPackageManager() {
    @Implementation
    override fun queryContentProviders(processName: String?, uid: Int, flags: Int): List<ProviderInfo> =
      getInstalledPackages(flags or PackageManager.GET_PROVIDERS).flatMap { it.providers.orEmpty().toList() }
  }

  private class Host : AiAssistHostProvider() {
    override fun host(): AiAssistHost = error("non serve avviare Aria")
    fun authority(pkg: String) = toolsAuthorityOf(pkg)
  }

  private val app = RuntimeEnvironment.getApplication()
  private val key = BridgeProtocol.META_TOOL_HOST
  private val metadata = listOf(
    Bundle().apply { putInt(key, 1) },
    Bundle().apply { putBoolean(key, true) },
    Bundle().apply { putInt(key, 0) },
    Bundle().apply { putBoolean(key, false) },
    Bundle().apply { putString(key, "1") },
    Bundle().apply { putLong(key, 1L) },
    Bundle().apply { putInt(key, 2) },
    Bundle(),
    null,
  )
  private fun pkg(i: Int) = "dev.prova.ospite$i"
  private val expected = setOf("${pkg(0)}.tools", "${pkg(1)}.tools")

  @Before fun install() {
    metadata.forEachIndexed { i, data ->
      val pkg = pkg(i)
      shadowOf(app.packageManager).installPackage(PackageInfo().apply {
        packageName = pkg
        applicationInfo = ApplicationInfo().apply { packageName = pkg }
        providers = arrayOf(ProviderInfo().apply {
          packageName = pkg
          name = "$pkg.Tools"
          authority = "$pkg.tools"
          nonLocalizedLabel = "Strumenti"
          metaData = data
        })
      })
    }
  }

  @Test fun discoverAccettaSoloUnoInteroETrue() {
    val authorities = AiToolClient(app).discover().map { it.authority }.toSet()
    assertEquals(expected, authorities)
    assertFalse(ShadowLog.getLogs().any { key in it.msg })
  }

  @Test fun ancheAriaTrovaSoloUnoInteroETrue() {
    val host = Host().apply { attachInfo(app, ProviderInfo().apply { authority = "dev.prova.aria" }) }
    assertEquals(expected, metadata.indices.mapNotNull { host.authority(pkg(it)) }.toSet())
    assertFalse(ShadowLog.getLogs().any { key in it.msg })
  }
}
