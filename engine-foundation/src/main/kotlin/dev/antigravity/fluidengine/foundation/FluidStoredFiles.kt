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
 * R39.5 · E-321 · Mette da parte [file], che c'è ma non si legge più: gli dà un nome accanto, `<nome>.rovinato-<ora>`, e chi
 * chiama può ripartire. Risponde dove l'ha messo, o `null` se non ci è riuscito (il file resta com'è). Dei file messi da
 * parte tiene gli ultimi [keep]: un disco che rovina lo stesso file ogni giorno non deve riempire il telefono.
 *
 * È per un file **rovinato**, mai per uno che il disco adesso non legge: quello si rilegge dopo.
 */
fun setAsideDamaged(file: File, keep: Int = 2, now: Long = System.currentTimeMillis()): File? {
  val aside = File(file.parentFile, "${file.name}$DamagedMark$now")
  return try {
    Files.move(file.toPath(), aside.toPath())
    damagedCopiesOf(file).dropLast(keep).forEach { eraseFile(it) }
    aside
  } catch (_: IOException) {
    null
  }
}

/** R39.5 · E-321 · I file messi da parte da [setAsideDamaged] per [file], dal più vecchio. */
fun damagedCopiesOf(file: File): List<File> =
  file.parentFile?.listFiles { f -> f.name.startsWith(file.name + DamagedMark) }.orEmpty()
    .sortedBy { it.name.substringAfterLast(DamagedMark).toLongOrNull() ?: 0L }

private const val DamagedMark = ".rovinato-"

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
