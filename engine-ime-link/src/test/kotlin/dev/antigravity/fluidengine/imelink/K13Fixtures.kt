package dev.antigravity.fluidengine.imelink

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Build
import android.provider.Settings
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowSigningInfo
import org.robolectric.Shadows.shadowOf

/**
 * R38 · K-13 · Il corredo delle prove: i certificati veri (pubblici) e l'ombra di `hasSigningCertificate`.
 *
 * - `certs/pampa.pem` è il certificato `CN=Pampa, O=PampaStore, C=IT` letto da un APK firmato Pampa
 *   (universal-converter 3.0.1, `apksigner verify --print-certs-pem`): la sua impronta SHA-256 è
 *   [FluidImeLinkTrust.PampaCertSha256], e la prova lo ricontrolla;
 * - `certs/debug.pem` è la chiave di debug di Android (`CN=Android Debug`), quella che ha chiunque.
 */
object K13Certs {
  val pampa: Signature by lazy { load("pampa.pem") }
  val debug: Signature by lazy { load("debug.pem") }

  /** Una firma qualsiasi, né Pampa né debug. */
  val other: Signature = Signature(ByteArray(64) { (it * 7 + 3).toByte() })

  private fun load(name: String): Signature {
    val file = listOf(File("src/test/resources/certs/$name"), File("engine-ime-link/src/test/resources/certs/$name")).firstOrNull { it.exists() }
    val stream = file?.inputStream() ?: K13Certs::class.java.classLoader!!.getResourceAsStream("certs/$name")
    val cert = stream.use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
    return Signature(cert.encoded)
  }

  fun sha256(signature: Signature): String = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
}

/**
 * `ApplicationPackageManager.hasSigningCertificate` (Android 9+) passa da `IPackageManager`, che Robolectric non
 * simula. Quest'ombra fa quello che fa il sistema (`SigningDetails.hasSha256Certificate`): vale un certificato della
 * storia della rotazione, altrimenti l'unico firmatario; con più firmatari e senza storia, falso. I pacchetti li
 * installa `ShadowPackageManager` come sempre.
 */
@Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
class K13ShadowSigningPackageManager : ShadowApplicationPackageManager() {

  @Implementation(minSdk = Build.VERSION_CODES.P)
  protected fun hasSigningCertificate(packageName: String, certificate: ByteArray, type: Int): Boolean {
    if (type != PackageManager.CERT_INPUT_SHA256) return false
    val info = try {
      RuntimeEnvironment.getApplication().packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
    } catch (_: PackageManager.NameNotFoundException) {
      return false
    } ?: return false
    val wanted = certificate.joinToString("") { "%02x".format(it) }
    if (info.hasPastSigningCertificates()) return info.signingCertificateHistory.any { K13Certs.sha256(it) == wanted }
    val current = info.apkContentsSigners
    return current.size == 1 && K13Certs.sha256(current[0]) == wanted
  }

  @Implementation(minSdk = Build.VERSION_CODES.P)
  protected fun hasSigningCertificate(uid: Int, certificate: ByteArray, type: Int): Boolean {
    val packages = RuntimeEnvironment.getApplication().packageManager.getPackagesForUid(uid) ?: return false
    return packages.isNotEmpty() && packages.all { hasSigningCertificate(it, certificate, type) }
  }
}

/** I pacchetti finti delle prove. */
object K13Packages {
  private var nextUid = 10_100

  /** Installa [packageName] firmato con [signatures] (in quest'ordine), con un uid suo. Restituisce l'uid. */
  fun install(packageName: String, vararg signatures: Signature, providerAuthority: String? = null): Int {
    val context = RuntimeEnvironment.getApplication()
    val uid = nextUid++
    val app = ApplicationInfo().apply {
      this.packageName = packageName
      this.uid = uid
    }
    val info = PackageInfo().apply {
      this.packageName = packageName
      applicationInfo = app
      @Suppress("DEPRECATION")
      this.signatures = arrayOf(*signatures)
      if (Build.VERSION.SDK_INT >= 28) {
        signingInfo = Shadow.newInstanceOf(SigningInfo::class.java).also { s ->
          Shadow.extract<ShadowSigningInfo>(s).setSignatures(arrayOf(*signatures))
        }
      }
      if (providerAuthority != null) {
        providers = arrayOf(
          ProviderInfo().apply {
            authority = providerAuthority
            name = "$packageName.VoiceSettingsProvider"
            this.packageName = packageName
            exported = true
            readPermission = FluidVoiceSettingsContract.ReadPermission
            applicationInfo = app
          },
        )
      }
    }
    shadowOf(context.packageManager).installPackage(info)
    shadowOf(context.packageManager).setPackagesForUid(uid, packageName)
    return uid
  }

  /** L'IME attivo, come lo scrive il sistema. */
  fun setActiveIme(context: Context, packageName: String?) {
    Settings.Secure.putString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD, packageName?.let { "$it/.FluidKeyboardService" })
  }
}
