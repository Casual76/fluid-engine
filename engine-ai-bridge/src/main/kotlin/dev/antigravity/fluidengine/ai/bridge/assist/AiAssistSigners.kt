package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * F10.13 · Le impronte SHA-256 dei certificati con cui e' firmato un pacchetto, dal sistema: servono alla firma di
 * sviluppo (§ 20 della bozza di F9.13), dove l'ospite di sviluppo accetta un pacchetto del suo elenco con un'altra
 * firma, e il cliente di sviluppo accetta l'ospite della galleria. Esadecimale minuscolo senza separatori, come le
 * stampa `apksigner verify --print-certs`.
 */
object AiAssistSigners {

  /** Le impronte dei certificati di [packageName]; vuoto se il pacchetto non c'e' o il sistema non risponde. */
  @Suppress("DEPRECATION")
  fun certificates(pm: PackageManager, packageName: String): Set<String> = runCatching {
    val signatures = if (Build.VERSION.SDK_INT >= 28) {
      val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo ?: return@runCatching emptySet()
      // Con la rotazione della chiave vale chi firma adesso, non la storia.
      if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory?.takeLast(1)?.toTypedArray() ?: info.apkContentsSigners
    } else {
      pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures
    }
    signatures.orEmpty().map { sha256(it.toByteArray()) }.toSet()
  }.getOrDefault(emptySet())

  /** L'impronta SHA-256 di [bytes], in esadecimale minuscolo. */
  fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
