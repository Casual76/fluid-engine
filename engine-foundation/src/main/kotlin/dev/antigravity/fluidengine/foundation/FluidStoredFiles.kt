package dev.antigravity.fluidengine.foundation

import java.io.File
import java.io.IOException
import java.nio.file.Files
// Scritto per intero di proposito: senza, Kotlin prende `kotlin.io.NoSuchFileException`, che `Files` non lancia mai, e
// nessun file risulterebbe assente.
import java.nio.file.NoSuchFileException
import java.nio.file.StandardOpenOption

/**
 * R39.5 · IA-1 · I byte di [file], o `null` **solo se il file non c'è davvero**. Ogni altro errore esce come
 * [IOException]: il disco adesso non sa rispondere, e chi chiama riprova dopo.
 *
 * Si usa al posto di `if (file.exists()) file.readBytes() else …` in ogni archivio che poi scrive. `File.exists()`
 * risponde «no» anche per un errore di un istante: l'archivio si credeva nuovo, ripartiva vuoto e alla prima scrittura
 * copriva il file buono.
 *
 * Un file di zero byte **non** è un file che manca: torna un array vuoto, e un archivio che scrive sempre qualcosa deve
 * trattarlo come rovinato (uno spegnimento a metà), non come nuovo.
 */
@Throws(IOException::class)
fun readOrAbsent(file: File): ByteArray? = try {
  Files.readAllBytes(file.toPath())
} catch (_: NoSuchFileException) {
  null
}

/**
 * R39.5 · IA-1 · Cancella [file] per davvero: ne copre il contenuto con zeri e lo toglie, **senza chiedere prima se
 * c'è** (un «no» sbagliato lo lascerebbe lì). Risponde vero se adesso di sicuro non c'è più; falso se è rimasto o se il
 * disco non lo sa dire. Non lancia, così chi pulisce più file li prova tutti.
 */
fun eraseFile(file: File): Boolean {
  val path = file.toPath()
  // Senza `CREATE`: un file che non c'è non deve nascere per essere cancellato.
  runCatching { Files.newOutputStream(path, StandardOpenOption.WRITE).use { it.write(ByteArray(file.length().toInt())) } }
  runCatching { Files.deleteIfExists(path) }
  return Files.notExists(path)
}
