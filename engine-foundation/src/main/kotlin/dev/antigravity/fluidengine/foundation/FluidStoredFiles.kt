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
 * R39.5 · E-318 · [file] stesso, o [IOException] se il disco adesso non sa dire se c'è. Per chi lo dà da leggere a una
 * libreria che in quel caso lo crede mai nato, come DataStore: `PreferenceDataStoreFactory.create { requireKnown(file) }`.
 */
@Throws(IOException::class)
fun requireKnown(file: File): File {
  sizeOf(file)
  return file
}

/**
 * R39.5 · E-318 · Passa se di sicuro in [file] non c'è niente: manca, o è di zero byte. Se no [IOException]: chi lo ha letto
 * «vuoto» non lo ha letto davvero, e **non deve scriverci sopra**. DataStore rilegge il suo file a ogni scrittura, e un errore
 * del disco in quel momento gli sembra un file vuoto: dentro `updateData`, se il valore è vuoto, si chiede qui prima di andare
 * avanti.
 */
@Throws(IOException::class)
fun requireNothingIn(file: File) {
  if (sizeOf(file) > 0L) throw IOException("${file.name} non è vuoto: il disco non lo ha letto")
}

/** I byte di [file], 0 se di sicuro non c'è. */
private fun sizeOf(file: File): Long = try {
  Files.size(file.toPath())
} catch (_: NoSuchFileException) {
  0L
}

/**
 * R39.5 · E-321 · Mette da parte una copia di [file], che c'è ma non si legge più: `<nome>.rovinato-<ora>`, accanto.
 * **[file] resta dov'è**, e chi chiama ci riparte sopra. Risponde dov'è la copia, o `null` se non ci è riuscito. Ne tiene
 * le ultime [keep]: un disco che rovina lo stesso file ogni giorno non deve riempire il telefono. Se l'ultima è già uguale
 * non ne fa un'altra (chi non riesce a ripartire ci riprova).
 *
 * È fatta per il gestore della corruzione di un DataStore, che dopo averlo chiamato **rilegge il file**: se non lo trova
 * riparte da vuoto, e butta il valore che il gestore gli ha dato. Per questo non lo sposta.
 *
 * È per un file **rovinato**, mai per uno che il disco adesso non legge: quello si rilegge dopo.
 */
fun setAsideDamaged(file: File, keep: Int = 2, now: Long = System.currentTimeMillis()): File? {
  val aside = File(file.parentFile, "${file.name}$DamagedMark$now")
  return try {
    val last = damagedCopiesOf(file).lastOrNull()
    if (last != null && last.length() == file.length() && last.readBytes().contentEquals(file.readBytes())) return last
    Files.copy(file.toPath(), aside.toPath())
    damagedCopiesOf(file).dropLast(keep).forEach { eraseFile(it) }
    aside
  } catch (_: IOException) {
    null
  }
}

/** R39.5 · E-321 · Le copie messe da parte da [setAsideDamaged] per [file], dalla più vecchia. */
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
