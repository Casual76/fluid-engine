package dev.antigravity.fluidengine.imelink

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.provider.Settings
import java.security.MessageDigest

/**
 * R38 · K-13 · La fiducia del contratto «Tastiera su misura» (§ 1 e § 6), **in un posto solo**: l'impronta del
 * certificato Pampa e l'elenco dei pacchetti tastiera. Ci si fida solo fra app firmate Pampa, nei due versi:
 *
 * - **la tastiera controlla l'app collegata** ([isTrustedClient]): basta la firma, senza elenco. L'uid della binding deve
 *   essere quello di `EditorInfo.packageName`, e quel pacchetto deve avere la firma Pampa;
 * - **l'app controlla l'IME attivo** ([isActiveImeTrusted]): deve essere uno dei [KeyboardPackages] e avere la firma
 *   Pampa. Altrimenti qualsiasi tastiera potrebbe accendere il microfono dell'app.
 *
 * Non ci si fida mai di un nome di pacchetto da solo: una `.debug` firmata con la chiave di debug di Android (quella
 * che ha chiunque, sulla VM per esempio) non vale, e `.misure` non vale mai.
 *
 * **Come si controlla la firma.** Da Android 9 con `PackageManager.hasSigningCertificate(…, CERT_INPUT_SHA256)`, che
 * regge anche la rotazione della chiave; su Android 8 (la tastiera parte da `minSdk 26`) confrontando l'impronta
 * SHA-256 dell'**unico** firmatario: un APK con più firmatari non vale. Le due viste dei pacchetti (Android 11+) si
 * provano sul telefono (T15.2): il manifest del modulo porta le `<queries>` di [KeyboardPackages].
 */
object FluidImeLinkTrust {

  /** L'impronta SHA-256 del certificato di `pampa.jks` (CN=Pampa, O=PampaStore, C=IT), esadecimale minuscolo. Pubblica. */
  const val PampaCertSha256: String = "825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43"

  /** La Fluid Keyboard. */
  const val KeyboardPackage: String = "dev.pampa.keyboard"

  /** La variante di prova della tastiera: vale solo se è firmata con `pampa.jks` (sul PC con la chiave). */
  const val KeyboardDebugPackage: String = "dev.pampa.keyboard.debug"

  /**
   * I pacchetti tastiera di cui un'app si fida (§ 1), con la firma Pampa. `dev.pampa.keyboard.misure` no: è firmata
   * sempre con la chiave di debug. Le `<queries>` del manifest del modulo sono gli stessi.
   */
  val KeyboardPackages: List<String> = listOf(KeyboardPackage, KeyboardDebugPackage)

  /** L'impronta in byte, per `hasSigningCertificate`. Copiata a ogni uso: nessuno la cambia da fuori. */
  private val PampaCertBytes: ByteArray = PampaCertSha256.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

  /** [packageName] è firmato col certificato Pampa? Falso se il pacchetto non c'è, non si vede o il sistema non risponde. */
  @Suppress("DEPRECATION")
  fun isPampaSigned(pm: PackageManager, packageName: String): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
      pm.hasSigningCertificate(packageName, PampaCertBytes.copyOf(), PackageManager.CERT_INPUT_SHA256)
    } else {
      singleSignerIsPampa(pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures)
    }
  }.getOrDefault(false)

  /**
   * L'app con [uid] è firmata col certificato Pampa? Da Android 9 la chiamata per uid; su Android 8 ogni pacchetto
   * dell'uid deve avere l'unico firmatario Pampa.
   */
  @Suppress("DEPRECATION")
  fun isPampaSigned(pm: PackageManager, uid: Int): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
      pm.hasSigningCertificate(uid, PampaCertBytes.copyOf(), PackageManager.CERT_INPUT_SHA256)
    } else {
      val packages = pm.getPackagesForUid(uid).orEmpty()
      packages.isNotEmpty() && packages.all { singleSignerIsPampa(pm.getPackageInfo(it, PackageManager.GET_SIGNATURES).signatures) }
    }
  }.getOrDefault(false)

  /** [packageName] è una tastiera dell'elenco con la firma Pampa? */
  fun isTrustedKeyboard(pm: PackageManager, packageName: String?): Boolean =
    packageName != null && packageName in KeyboardPackages && isPampaSigned(pm, packageName)

  /** Il pacchetto dell'IME attivo (`Settings.Secure.DEFAULT_INPUT_METHOD`), o null se non si legge. */
  fun activeKeyboardPackage(context: Context): String? = runCatching {
    Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
      ?.let { ComponentName.unflattenFromString(it)?.packageName }
  }.getOrNull()

  /** L'IME attivo è una tastiera Pampa di cui fidarsi (§ 6.2)? L'app lo chiede prima di un `listen` e di un `settings`. */
  fun isActiveImeTrusted(context: Context): Boolean = isTrustedKeyboard(context.packageManager, activeKeyboardPackage(context))

  /**
   * Lato tastiera (§ 6.1): l'app collegata è affidabile? [bindingUid] è `getCurrentInputBinding().uid`, [packageName]
   * è `EditorInfo.packageName`. L'uid deve possedere quel pacchetto, e il pacchetto deve avere la firma Pampa. Basta
   * la firma: nessun elenco di app.
   */
  fun isTrustedClient(pm: PackageManager, bindingUid: Int?, packageName: String?): Boolean {
    if (bindingUid == null || packageName.isNullOrEmpty()) return false
    val owned = runCatching { pm.getPackagesForUid(bindingUid).orEmpty() }.getOrDefault(emptyArray())
    return packageName in owned && isPampaSigned(pm, packageName)
  }

  /** L'impronta SHA-256 di [bytes], esadecimale minuscolo. */
  fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  private fun singleSignerIsPampa(signatures: Array<Signature>?): Boolean =
    signatures != null && signatures.size == 1 && sha256(signatures[0].toByteArray()) == PampaCertSha256
}
