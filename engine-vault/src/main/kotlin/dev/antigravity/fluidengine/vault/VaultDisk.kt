package dev.antigravity.fluidengine.vault

import dev.antigravity.fluidengine.foundation.readOrAbsent
import java.io.File
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path

/**
 * R39.5 · E-318 · Le domande della cassaforte al disco. `File.exists()` risponde «no» anche per un errore di un istante, e
 * su quel «no» una sezione rinasceva sopra la chiave buona. Qui «non c'è» si dice solo quando il sistema l'ha detto; nel
 * dubbio è un errore ([unsure]), e non si crea, non si toglie e non si riscrive niente.
 */
internal object VaultDisk {
  /** Vero solo se [file] **di sicuro** non c'è. */
  fun isMissing(file: File): Boolean = Files.notExists(file.toPath())

  /** C'è o non c'è; [VaultException.Unavailable] se il disco non lo sa dire. */
  fun isThere(file: File): Boolean = when {
    Files.exists(file.toPath()) -> true
    isMissing(file) -> false
    else -> throw unsure("il disco non sa dire se «${file.name}» c'è")
  }

  /**
   * I byte di [file], o `null` se di sicuro non c'è. Un file che si vede ma non si legge dà [IOException], com'è sempre
   * stato; uno che il disco non sa nemmeno dire se c'è dà [VaultException.Unavailable].
   */
  fun read(file: File): ByteArray? = try {
    readOrAbsent(file)
  } catch (e: IOException) {
    if (file.exists()) throw e
    throw unsure("il disco non sa dire se «${file.name}» c'è", e)
  }

  /**
   * Vero se in [folder] (o in una sua cartella) c'è un file che non sia un avanzo di scrittura (`.tmp`): sono i dati di
   * una sezione. Le cartelle vuote non contano. Nel dubbio, [VaultException.Unavailable].
   */
  fun hasData(folder: File): Boolean = try {
    hasData(folder.toPath())
  } catch (_: NoSuchFileException) {
    false
  } catch (e: IOException) {
    throw unsure("il disco non sa dire che cosa c'è in «${folder.name}»", e)
  } catch (e: DirectoryIteratorException) {
    throw unsure("il disco non sa dire che cosa c'è in «${folder.name}»", e.cause)
  }

  private fun hasData(folder: Path): Boolean = Files.newDirectoryStream(folder).use { entries ->
    entries.any { entry ->
      if (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) hasData(entry) else !entry.fileName.toString().endsWith(".tmp")
    }
  }

  /**
   * «Adesso non si sa»: si riprova, e niente è cambiato. È un [VaultException.Unavailable] con
   * [VaultUnavailability.KeystoreError], come un Keystore che non risponde: chi già gestisce quello non deve fare altro.
   */
  fun unsure(message: String, cause: Throwable? = null): VaultException.Unavailable =
    VaultException.Unavailable(VaultUnavailability.KeystoreError, IOException(message, cause))
}
