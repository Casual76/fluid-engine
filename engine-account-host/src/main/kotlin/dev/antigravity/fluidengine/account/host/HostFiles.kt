package dev.antigravity.fluidengine.account.host

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// R1 e R2 · I file dello Store che non sono della custodia (i luoghi e l'aspetto): si scrivono come `CustodyKeyring`,
// `SessionStore` e `PeopleStateStore`, e un file che non si apre più si mette da parte invece di far cadere ogni
// chiamata.

/**
 * Scrive [bytes] in [target] passando da un file accanto e poi scambiandoli in un colpo solo: un processo che muore a metà
 * lascia il file di prima, intero. R39.5 · IA-1 · Anche uno scambio che non riesce ([java.io.IOException]): prima si toglieva
 * il vecchio e si riprovava, e poteva non restare nessuno dei due.
 *
 * R39.5 · IA-1 · Con [durable] (di serie) i byte arrivano sul disco **prima** dello scambio: senza, uno spegnimento
 * poteva lasciare al posto del file di prima un file nuovo di zero byte.
 */
internal fun writeReplacing(target: File, bytes: ByteArray, durable: Boolean = true) {
  target.parentFile?.mkdirs()
  val tmp = File(target.parentFile, target.name + ".nuovo")
  FileOutputStream(tmp).use { out ->
    out.write(bytes)
    if (durable) out.fd.sync()
  }
  Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

/**
 * Mette da parte [file], che non si apre più (una chiave persa, un file a metà): accanto, come `<nome>.rotto-<ora>`.
 * Non si butta, si può guardare dopo; lo cancella solo un'uscita da remoto ([removeSetAside]).
 */
internal fun setAsideBroken(file: File, now: Long = System.currentTimeMillis()): File {
  val aside = File(file.parentFile, "${file.name}.rotto-$now")
  if (!file.renameTo(aside)) {
    file.copyTo(aside, overwrite = true)
    file.delete()
  }
  return aside
}

/** Via i file messi da parte di [file] ([setAsideBroken]): per l'uscita da remoto, che cancella tutto. */
internal fun removeSetAside(file: File) {
  file.parentFile?.listFiles { f -> f.name.startsWith(file.name + ".rotto-") }?.forEach { f ->
    runCatching { f.writeBytes(ByteArray(f.length().toInt())) }
    f.delete()
  }
}
