package dev.antigravity.fluidengine.imelink

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import androidx.test.core.app.ApplicationProvider
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSigningInfo
import org.w3c.dom.Element

/**
 * R38 · K-13 · La fiducia (§ 1 e § 6): firma giusta, firma sbagliata, chiave di debug, pacchetto fuori elenco, nei due
 * versi, su Android 8 (l'unico firmatario) e su Android 9+ (`hasSigningCertificate`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [K13ShadowSigningPackageManager::class], sdk = [26, 27, 28, 35])
class K13TrustTest {

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val pm get() = context.packageManager

  @Test
  fun `il certificato delle prove e' quello del contratto`() {
    assertEquals(FluidImeLinkTrust.PampaCertSha256, K13Certs.sha256(K13Certs.pampa))
    assertEquals("f95bf6c3858e4730f4fe9d46a0958a4c3083d568ab67bc5c649d5336277ed1fe", K13Certs.sha256(K13Certs.debug))
  }

  @Test
  fun `firma giusta, sbagliata, di debug`() {
    K13Packages.install("dev.pampa.keyboard", K13Certs.pampa)
    K13Packages.install("dev.pampa.keyboard.debug", K13Certs.debug) // la .debug costruita sulla VM, senza pampa.jks
    K13Packages.install("dev.pampa.pampai", K13Certs.other)
    assertTrue(FluidImeLinkTrust.isPampaSigned(pm, "dev.pampa.keyboard"))
    assertFalse(FluidImeLinkTrust.isPampaSigned(pm, "dev.pampa.keyboard.debug"))
    assertFalse(FluidImeLinkTrust.isPampaSigned(pm, "dev.pampa.pampai"))
    assertFalse(FluidImeLinkTrust.isPampaSigned(pm, "non.installato"))
    assertTrue(FluidImeLinkTrust.isTrustedKeyboard(pm, "dev.pampa.keyboard"))
    assertFalse(FluidImeLinkTrust.isTrustedKeyboard(pm, "dev.pampa.keyboard.debug"))
  }

  @Test
  fun `la debug firmata Pampa vale, misure mai`() {
    K13Packages.install("dev.pampa.keyboard.debug", K13Certs.pampa)
    K13Packages.install("dev.pampa.keyboard.misure", K13Certs.pampa) // anche se fosse firmata Pampa: non e' in elenco
    K13Packages.install("com.altra.tastiera", K13Certs.pampa)
    assertTrue(FluidImeLinkTrust.isTrustedKeyboard(pm, "dev.pampa.keyboard.debug"))
    assertFalse(FluidImeLinkTrust.isTrustedKeyboard(pm, "dev.pampa.keyboard.misure"))
    assertFalse(FluidImeLinkTrust.isTrustedKeyboard(pm, "com.altra.tastiera"))
    assertFalse(FluidImeLinkTrust.isTrustedKeyboard(pm, null))
    assertEquals(listOf("dev.pampa.keyboard", "dev.pampa.keyboard.debug"), FluidImeLinkTrust.KeyboardPackages)
  }

  @Test
  fun `piu' firmatari non valgono`() {
    K13Packages.install("dev.pampa.keyboard", K13Certs.pampa, K13Certs.other)
    assertFalse(FluidImeLinkTrust.isPampaSigned(pm, "dev.pampa.keyboard"))
  }

  @Test
  fun `l'IME attivo, dal sistema`() {
    K13Packages.install("dev.pampa.keyboard", K13Certs.pampa)
    K13Packages.install("com.altra.tastiera", K13Certs.other)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
    assertEquals("dev.pampa.keyboard", FluidImeLinkTrust.activeKeyboardPackage(context))
    assertTrue(FluidImeLinkTrust.isActiveImeTrusted(context))
    K13Packages.setActiveIme(context, "com.altra.tastiera")
    assertFalse(FluidImeLinkTrust.isActiveImeTrusted(context))
    K13Packages.setActiveIme(context, null)
    assertFalse(FluidImeLinkTrust.isActiveImeTrusted(context))
  }

  @Test
  fun `la tastiera controlla l'app - uid e firma, senza elenco`() {
    val pampai = K13Packages.install("dev.pampa.pampai", K13Certs.pampa)
    val nuova = K13Packages.install("dev.pampa.unanuovaapp", K13Certs.pampa) // nessun modulo nuovo per un'app nuova
    val debug = K13Packages.install("dev.pampa.pampai.debug", K13Certs.debug)
    assertTrue(FluidImeLinkTrust.isTrustedClient(pm, pampai, "dev.pampa.pampai"))
    assertTrue(FluidImeLinkTrust.isTrustedClient(pm, nuova, "dev.pampa.unanuovaapp"))
    assertFalse(FluidImeLinkTrust.isTrustedClient(pm, debug, "dev.pampa.pampai.debug"))
    // Un'app che dice nell'EditorInfo di essere un'altra: l'uid non torna.
    assertFalse(FluidImeLinkTrust.isTrustedClient(pm, debug, "dev.pampa.pampai"))
    assertFalse(FluidImeLinkTrust.isTrustedClient(pm, null, "dev.pampa.pampai"))
    assertFalse(FluidImeLinkTrust.isTrustedClient(pm, pampai, null))
    // Per uid.
    assertTrue(FluidImeLinkTrust.isPampaSigned(pm, pampai))
    assertFalse(FluidImeLinkTrust.isPampaSigned(pm, debug))
    assertFalse(FluidImeLinkTrust.isPampaSigned(pm, 99_999))
  }

  /**
   * R6 della revisione: la cronologia delle firme (rotazione della chiave). L'ombra di `hasSigningCertificate` contro il
   * `SigningDetails` vero di Android 15 (preso per riflessione dall'android-all di Robolectric), sugli stessi
   * certificati, per pacchetto e per uid.
   */
  @Test
  @Config(sdk = [35])
  fun `R6 cronologia delle firme - l'ombra contro SigningDetails vero`() {
    val details = Class.forName("android.content.pm.SigningDetails")
    val ctor = details.getConstructor(Array<Signature>::class.java, Int::class.javaPrimitiveType, Array<Signature>::class.java)
    val has = details.getMethod("hasSha256Certificate", ByteArray::class.java)
    val pampaBytes = FluidImeLinkTrust.PampaCertSha256.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    val cases = listOf(
      Triple("solo Pampa", arrayOf(K13Certs.pampa), null),
      Triple("Pampa e un altro", arrayOf(K13Certs.pampa, K13Certs.debug), null),
      Triple("ruotata da Pampa a un'altra", arrayOf(K13Certs.debug), arrayOf(K13Certs.pampa, K13Certs.debug)),
      Triple("ruotata verso Pampa", arrayOf(K13Certs.pampa), arrayOf(K13Certs.debug, K13Certs.pampa)),
      Triple("solo debug", arrayOf(K13Certs.debug), null),
    )
    val expected = listOf(true, false, true, true, false)
    cases.forEachIndexed { n, (name, signers, past) ->
      val real = has.invoke(ctor.newInstance(signers, 3, past), pampaBytes) as Boolean
      assertEquals("$name: il sistema", expected[n], real)
      val pkg = "rev.caso$n"
      val uid = 20_000 + n
      val info = PackageInfo().apply {
        packageName = pkg
        applicationInfo = ApplicationInfo().apply { packageName = pkg; this.uid = uid }
        @Suppress("DEPRECATION")
        signatures = signers
        signingInfo = Shadow.newInstanceOf(SigningInfo::class.java).also { si ->
          Shadow.extract<ShadowSigningInfo>(si).setSignatures(signers)
          if (past != null) Shadow.extract<ShadowSigningInfo>(si).setPastSigningCertificates(past)
        }
      }
      shadowOf(pm).installPackage(info)
      shadowOf(pm).setPackagesForUid(uid, pkg)
      assertEquals("$name: per pacchetto", real, FluidImeLinkTrust.isPampaSigned(pm, pkg))
      assertEquals("$name: per uid", real, FluidImeLinkTrust.isPampaSigned(pm, uid))
    }
  }

  /**
   * Il manifest **unito** di un'app che include il modulo (quello delle prove, fatto dal manifest merger di AGP): arrivano
   * le `<queries>` dei pacchetti tastiera e lo `uses-permission`, e nessuno dichiara il permesso (§ 1, § 5.2).
   */
  @Test
  @Config(sdk = [35])
  fun `il manifest unito - queries delle tastiere, uses-permission, nessuna dichiarazione`() {
    val path = "build/intermediates/packaged_manifests/debugUnitTest/processDebugUnitTestManifest/AndroidManifest.xml"
    val file = listOf(File(path), File("engine-ime-link/$path")).first { it.exists() }
    val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)
    val android = "http://schemas.android.com/apk/res/android"
    fun names(tag: String) = (0 until doc.getElementsByTagName(tag).length).map { (doc.getElementsByTagName(tag).item(it) as Element).getAttributeNS(android, "name") }
    assertTrue(names("package").containsAll(FluidImeLinkTrust.KeyboardPackages))
    assertFalse("dev.pampa.keyboard.misure" in names("package"))
    assertTrue(FluidVoiceSettingsContract.ReadPermission in names("uses-permission"))
    assertFalse(FluidVoiceSettingsContract.ReadPermission in names("permission"))
    // Lo stesso visto dal PackageManager dell'app.
    val self = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    assertTrue(self.requestedPermissions.orEmpty().contains(FluidVoiceSettingsContract.ReadPermission))
    assertFalse(self.permissions.orEmpty().any { it.name == FluidVoiceSettingsContract.ReadPermission })
  }
}
