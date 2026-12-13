package dev.antigravity.fluidengine.ai.local

import android.content.Context
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceConsent
import dev.antigravity.fluidengine.transfer.FluidResourceInstall
import dev.antigravity.fluidengine.transfer.FluidResourcePacks
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Una versione installata di un modello: il suo manifesto e la cartella coi file. [derived] sono le impronte dei file che
 * il gestore ha preparato al commit (il tokenizer veloce, `*.fluidtok`): chi li legge le ricontrolla prima (R4 della
 * revisione).
 */
class LocalInstalledModel internal constructor(
  val manifest: LocalModelManifest,
  val folder: File,
  val derived: Map<String, String> = emptyMap(),
) {
  /** Il file a [path] della cartella del modello. */
  fun file(path: String): File = File(folder, path)

  /** Il file col ruolo [role] ([LocalModelFile.Encoder]…), o null se il manifesto non l'ha. */
  fun fileFor(role: String): File? = manifest.file(role)?.let { file(it.path) }

  /** La versione. */
  val version: Int get() = manifest.version

  /**
   * Il tokenizer col ruolo [role] ([LocalModelFile.Tokenizer], [LocalModelFile.AlignmentTokenizer]), o null se il manifesto
   * non l'ha: dal formato veloce se la sua impronta e' quella scritta al commit, se no dal JSON (gia' verificato).
   */
  fun tokenizer(role: String): LocalTokenizer? {
    val entry = manifest.file(role) ?: return null
    val json = file(entry.path)
    if (!json.isFile) return null
    return LocalTokenizer.load(json, entry.resource.sha256, derived[entry.path + LocalTokenizer.CacheSuffix] ?: "")
  }

  override fun toString(): String = "LocalInstalledModel(${manifest.id} v${manifest.version})"
}

/**
 * Quanto spazio serve e quanto ce n'e' per scaricare un modello: il peso che manca piu' il margine (200 MB), prima di
 * cominciare (P-38 § 5).
 */
class LocalModelSpace internal constructor(val neededBytes: Long, val freeBytes: Long) {
  val enough: Boolean get() = freeBytes >= neededBytes
  override fun toString(): String = "LocalModelSpace(needed=$neededBytes, free=$freeBytes)"
}

/**
 * L'esito di [LocalModelStore.commit]. [state] e' [Committed] (la versione nuova e' quella in uso), [Incomplete] (mancano
 * file: [paths]) o [Damaged] (file con l'impronta sbagliata, gia' tolti: [paths]). Negli ultimi due la versione di prima
 * resta quella in uso, intatta.
 */
class LocalModelCommit internal constructor(val state: String, val installed: LocalInstalledModel?, val paths: List<String>) {
  val committed: Boolean get() = state == Committed
  override fun toString(): String = "LocalModelCommit($state, $paths)"

  companion object {
    const val Committed: String = "committed"
    const val Incomplete: String = "incomplete"
    const val Damaged: String = "damaged"
  }
}

/** L'esito di [LocalModelStore.download]: rifiutato prima di cominciare ([refusal]) o affidato ai trasferimenti. */
class LocalModelDownload internal constructor(val refusal: String?, val space: LocalModelSpace, val install: FluidResourceInstall?) {
  val started: Boolean get() = refusal == null && install?.started == true
  override fun toString(): String = "LocalModelDownload(refusal=$refusal, $space, $install)"

  companion object {
    /** Non c'e' spazio: il peso del modello piu' 200 MB (P-38 § 5). */
    const val Space: String = "space"

    /** Il consenso copre meno del peso da scaricare (D-76, B4). */
    const val Consent: String = FluidResourceInstall.Consent
  }
}

/**
 * **Il gestore dei modelli sul telefono** (P-38b, P-38 §§ 4–5): i modelli in una cartella dell'app
 * (`noBackupFilesDir/models/`), **creata dall'app** (le cartelle create da `adb push` non si leggono: avvertenza del
 * rapporto P-38a § 7), una cartella per versione:
 *
 * ```
 * models/<id>/<versione>/…file del modello…, fluid-model.json, tokenizer.json.fluidtok
 * models/<id>/<versione>.staging/…   (una versione nuova mentre arriva)
 * models/<id>/current               (la versione in uso, scritta per ultima e in un colpo solo)
 * ```
 *
 * - **Non scarica**: riceve i file gia' scaricati ([receive], o [receiveFrom] dal deposito dei pacchetti di risorse di
 *   engine-transfer, che li ha scaricati e verificati: E-117). [download] e' solo il passo che controlla lo spazio e
 *   chiede ai pacchetti di risorse di scaricare, **col consenso** come parametro.
 * - **L'aggiornamento accanto**: una versione nuova arriva nella sua cartella `.staging`, accanto alla vecchia; [commit]
 *   la verifica tutta (impronta di ogni file) e **solo allora** la scambia con quella in uso. Un aggiornamento interrotto
 *   o rovinato lascia la versione di prima funzionante. La cartella vecchia si toglie solo se nessuno la sta usando.
 * - **La verifica all'uso**: [open] ricontrolla le impronte prima di dare un modello da caricare; un file che non torna
 *   non si carica mai.
 * - **Lo spazio** si dice prima ([space]): il peso che manca piu' [marginBytes].
 * - **Il tokenizer veloce**: al [commit] il gestore prepara accanto a ogni `tokenizer.json` la sua forma binaria
 *   (`.fluidtok`, [LocalTokenizer]), che si carica molto prima del JSON (avvertenza P-38a § 2.4: 0,6–0,7 s per il JSON).
 *
 * Tutto gira fuori dal thread principale ([dispatcher]).
 */
class LocalModelStore(
  val root: File,
  private val freeSpace: (File) -> Long = { it.usableSpace },
  val marginBytes: Long = DefaultMarginBytes,
  private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  /**
   * La cartella del modello [id]. Un id che uscirebbe dalla cartella dei modelli (`..`, un separatore, un punto in testa o
   * in coda) si rifiuta qui, per tutti i metodi (R5 della revisione).
   */
  private fun modelFolder(id: String): File {
    require(LocalModelManifest.isValidId(id)) { "Id del modello non valido: «$id»" }
    val folder = File(root, id)
    require(folder.canonicalFile.parentFile == root.canonicalFile) { "L'id «$id» esce dalla cartella dei modelli" }
    return folder
  }
  private fun versionFolder(id: String, version: Int) = File(modelFolder(id), version.toString())
  private fun stagingFolder(manifest: LocalModelManifest) = File(modelFolder(manifest.id), "${manifest.version}.staging")
  private fun pointer(id: String) = File(modelFolder(id), "current")

  /** La versione in uso del modello [id] (dal puntatore), o null. Non legge i file. Un id non valido lancia. */
  fun currentVersion(id: String): Int? {
    val pointer = pointer(id)
    return runCatching { pointer.readText().trim().toInt() }.getOrNull()
  }

  /** La versione in uso, col suo manifesto salvato, senza verificare le impronte (per lo stato della pagina); o null. */
  fun installed(id: String): LocalInstalledModel? {
    val version = currentVersion(id) ?: return null
    val folder = versionFolder(id, version)
    val manifest = runCatching { LocalModelManifest.fromJson(File(folder, LocalModelManifest.ManifestFile).readText()) }.getOrNull()
      ?: return null
    if (manifest.id != id || manifest.version != version) return null
    if (manifest.files.any { File(folder, it.path).length() != it.sizeBytes }) return null
    return LocalInstalledModel(manifest, folder, readDerived(folder))
  }

  /**
   * **Il modello da caricare, verificato adesso** (la verifica all'uso): null se non c'e' o se un file non torna. Un file
   * rovinato si toglie, cosi' lo stato diventa «da scaricare di nuovo». Un tokenizer veloce che non ha piu' l'impronta
   * scritta al commit si toglie anche lui (si ricarica dal JSON e si riscrive uguale).
   *
   * Con [fullCheck] (di serie) si rilegge l'impronta di ogni file (626 MB per il nano). Falso: basta il segno lasciato
   * dall'ultima verifica intera (peso e data di modifica di ogni file, scritto al commit e a ogni verifica intera); un file
   * riscritto dopo non passa. La verifica intera conviene almeno al primo caricamento del processo e dopo un aggiornamento
   * dell'app.
   */
  suspend fun open(id: String, fullCheck: Boolean = true): LocalInstalledModel? = withContext(dispatcher) {
    val model = installed(id) ?: return@withContext null
    if (fullCheck || !stampMatches(model)) {
      for (file in model.manifest.files) {
        val on = model.file(file.path)
        if (FluidResourcePacks.sha256(on) != file.resource.sha256) {
          on.delete()
          File(model.folder, VerifiedFile).delete()
          return@withContext null
        }
      }
      writeStamp(model.folder, model.manifest)
    }
    val cachePaths = buildSet {
      addAll(model.derived.keys)
      model.manifest.files
        .filter { it.role == LocalModelFile.Tokenizer || it.role == LocalModelFile.AlignmentTokenizer }
        .forEach { add(it.path + LocalTokenizer.CacheSuffix) }
    }
    for (path in cachePaths) {
      val cache = File(model.folder, path)
      val expected = model.derived[path]
      if (cache.isFile && (expected == null || FluidResourcePacks.sha256(cache) != expected)) cache.delete()
    }
    model
  }

  /** Lo spazio per scaricare [manifest]: i file che non sono gia' arrivati piu' il margine. */
  fun space(manifest: LocalModelManifest, packs: FluidResourcePacks? = null): LocalModelSpace {
    val staging = stagingFolder(manifest)
    val missing = manifest.files.filter { file ->
      File(staging, file.path).length() != file.sizeBytes && packs?.fileFor(file.resource)?.length() != file.sizeBytes
    }.sumOf { it.sizeBytes }
    val probe = generateSequence(root) { it.parentFile }.firstOrNull { it.exists() } ?: root
    return LocalModelSpace(missing + marginBytes, freeSpace(probe))
  }

  /**
   * Fa scaricare [manifest] ai pacchetti di risorse ([packs], il cui catalogo contiene [LocalModelManifest.toResourcePack]),
   * **col consenso** [consent]. Prima lo spazio: se non basta, [LocalModelDownload.Space] e nessuno scaricamento.
   */
  fun download(manifest: LocalModelManifest, packs: FluidResourcePacks, consent: FluidResourceConsent): LocalModelDownload {
    val space = space(manifest, packs)
    if (!space.enough) return LocalModelDownload(LocalModelDownload.Space, space, null)
    val install = packs.install(manifest.packId, consent)
    return LocalModelDownload(install.refusal, space, install)
  }

  /**
   * **Riceve** il file [path] di [manifest] da [source] (appena scaricato): lo sposta nella cartella `.staging` della
   * versione, che crea se serve. Falso se il percorso non e' del manifesto o se il peso non torna (allora [source] resta
   * dov'e'). L'impronta si verifica tutta al [commit].
   */
  suspend fun receive(manifest: LocalModelManifest, path: String, source: File): Boolean = withContext(dispatcher) {
    val entry = manifest.files.firstOrNull { it.path == path } ?: return@withContext false
    if (!source.isFile || source.length() != entry.sizeBytes) return@withContext false
    val target = File(stagingFolder(manifest), path)
    target.parentFile?.let { if (!it.isDirectory && !it.mkdirs()) return@withContext false }
    if (target.exists()) target.delete()
    if (source.renameTo(target)) return@withContext true
    // Un altro disco: copia e togli.
    runCatching { source.copyTo(target, overwrite = true); source.delete() }.isSuccess
  }

  /**
   * Riceve tutti i file di [manifest] dal deposito dei pacchetti di risorse ([packs]), dove i trasferimenti li hanno
   * scaricati e verificati: li sposta (stesso disco, niente copie da 600 MB) nella cartella `.staging`. Falso se il
   * pacchetto non e' ancora tutto arrivato.
   */
  suspend fun receiveFrom(packs: FluidResourcePacks, manifest: LocalModelManifest): Boolean = withContext(dispatcher) {
    val staging = stagingFolder(manifest)
    fun arrived(file: LocalModelFile) = File(staging, file.path).length() == file.sizeBytes
    val ready = manifest.files.all { arrived(it) || packs.fileFor(it.resource).length() == it.sizeBytes }
    if (!ready) return@withContext false
    // Due percorsi con la stessa impronta (lo stesso file in due posti) stanno una volta sola nel deposito: si copia per
    // tutti meno l'ultimo, che lo prende.
    for (group in manifest.files.filter { !arrived(it) }.groupBy { it.resource.sha256 }.values) {
      val blob = packs.fileFor(group.first().resource)
      for (file in group.dropLast(1)) {
        val target = File(staging, file.path)
        target.parentFile?.mkdirs()
        if (runCatching { blob.copyTo(target, overwrite = true) }.isFailure) return@withContext false
      }
      if (!receive(manifest, group.last().path, blob)) return@withContext false
    }
    true
  }

  /**
   * **Lo scambio a verifica fatta.** Controlla ogni file della versione in arrivo (peso e impronta); se tutto torna, la
   * rende la versione in uso (la cartella prende il suo nome, poi il puntatore cambia in un colpo solo) e toglie le
   * versioni vecchie che [inUse] non dice in uso. Se no la versione di prima resta quella in uso e i file sbagliati si
   * tolgono.
   *
   * @param inUse vero per una versione che qualcuno sta usando ([LocalSpeechPool.isUsing]): la sua cartella resta fino a
   *   [pruneOld].
   */
  suspend fun commit(manifest: LocalModelManifest, inUse: (Int) -> Boolean = { false }): LocalModelCommit = withContext(dispatcher) {
    val staging = stagingFolder(manifest)
    val missing = manifest.files.filter { File(staging, it.path).length() != it.sizeBytes }.map { it.path }
    if (missing.isNotEmpty()) return@withContext LocalModelCommit(LocalModelCommit.Incomplete, null, missing)
    val wrong = manifest.files.filter { FluidResourcePacks.sha256(File(staging, it.path)) != it.resource.sha256 }.map { it.path }
    if (wrong.isNotEmpty()) {
      wrong.forEach { File(staging, it).delete() }
      return@withContext LocalModelCommit(LocalModelCommit.Damaged, null, wrong)
    }
    // Il tokenizer veloce, accanto a ogni tokenizer.json, con la sua impronta: se non si prepara si carica il JSON.
    val derived = LinkedHashMap<String, String>()
    manifest.files.filter { it.role == LocalModelFile.Tokenizer || it.role == LocalModelFile.AlignmentTokenizer }.forEach { file ->
      runCatching { LocalTokenizer.writeCache(File(staging, file.path), file.resource.sha256) }.getOrNull()?.let { cache ->
        derived[file.path + LocalTokenizer.CacheSuffix] = FluidResourcePacks.sha256(cache)
      }
    }
    writeDerived(staging, derived)
    File(staging, LocalModelManifest.ManifestFile).writeText(manifest.toJson())
    writeStamp(staging, manifest)
    val target = versionFolder(manifest.id, manifest.version)
    // La stessa versione reinstallata (era rovinata): la vecchia prende il nome `.old`, la nuova il suo, poi la vecchia via.
    val old = File(modelFolder(manifest.id), "${manifest.version}.old")
    if (old.exists()) old.deleteRecursively()
    if (target.exists()) check(target.renameTo(old)) { "La cartella della versione ${manifest.version} non si sposta" }
    check(staging.renameTo(target)) { "La cartella della versione ${manifest.version} non si rinomina" }
    if (!inUse(manifest.version)) old.deleteRecursively()
    writePointer(manifest.id, manifest.version)
    pruneOld(manifest.id, inUse)
    LocalModelCommit(LocalModelCommit.Committed, LocalInstalledModel(manifest, target, derived), emptyList())
  }

  /**
   * Toglie le versioni che non sono quella in uso ne' in uso per [inUse], le cartelle `.old` lasciate da una
   * reinstallazione, e le `.staging` di versioni **piu' vecchie** di quella in uso. La `.staging` della versione in uso
   * resta: e' la sua reinstallazione (dopo un file rovinato) in arrivo, coi file gia' presi dal deposito.
   */
  suspend fun pruneOld(id: String, inUse: (Int) -> Boolean = { false }): Unit = withContext(dispatcher) {
    val folder = modelFolder(id)
    val current = currentVersion(id)
    folder.listFiles().orEmpty().forEach { entry ->
      val name = entry.name
      val version = name.removeSuffix(".staging").removeSuffix(".old").toIntOrNull() ?: return@forEach
      when {
        name.endsWith(".staging") -> if (current != null && version < current) entry.deleteRecursively()
        name.endsWith(".old") -> if (!inUse(version)) entry.deleteRecursively()
        version != current && !inUse(version) -> entry.deleteRecursively()
      }
    }
  }

  /** Toglie la cartella `.staging` di [manifest] (un aggiornamento lasciato a meta' e annullato). */
  suspend fun discardStaging(manifest: LocalModelManifest): Unit = withContext(dispatcher) {
    stagingFolder(manifest).deleteRecursively()
  }

  /**
   * **Disinstalla** il modello [id]: libera lo spazio. Falso (e niente tolto) se [inUse] dice che la versione in uso sta
   * lavorando: prima si ferma chi la usa.
   */
  suspend fun remove(id: String, inUse: (Int) -> Boolean = { false }): Boolean = withContext(dispatcher) {
    val current = currentVersion(id)
    if (current != null && inUse(current)) return@withContext false
    modelFolder(id).deleteRecursively()
  }

  private fun readDerived(folder: File): Map<String, String> = runCatching {
    File(folder, DerivedFile).readLines().mapNotNull { line ->
      val (path, sha) = line.split('\t').takeIf { it.size == 2 } ?: return@mapNotNull null
      path to sha
    }.toMap()
  }.getOrDefault(emptyMap())

  private fun writeDerived(folder: File, derived: Map<String, String>) {
    File(folder, DerivedFile).writeText(derived.entries.joinToString("\n") { "${it.key}\t${it.value}" })
  }

  /** Il segno della verifica intera: per ogni file il peso e la data di modifica. */
  private fun stampOf(folder: File, manifest: LocalModelManifest): String =
    manifest.files.joinToString("\n") { File(folder, it.path).let { f -> "${it.path}\t${f.length()}\t${f.lastModified()}" } }

  private fun writeStamp(folder: File, manifest: LocalModelManifest) {
    runCatching { File(folder, VerifiedFile).writeText(stampOf(folder, manifest)) }
  }

  private fun stampMatches(model: LocalInstalledModel): Boolean =
    runCatching { File(model.folder, VerifiedFile).readText() }.getOrNull() == stampOf(model.folder, model.manifest)

  private fun writePointer(id: String, version: Int) {
    val folder = modelFolder(id).apply { mkdirs() }
    val temp = File(folder, "current.tmp")
    temp.writeText(version.toString())
    val target = pointer(id)
    if (!temp.renameTo(target)) {
      target.delete()
      check(temp.renameTo(target)) { "Il puntatore della versione non si scrive" }
    }
  }

  companion object {
    /** Il margine di spazio oltre al peso del modello: 200 MB (P-38 § 5). */
    const val DefaultMarginBytes: Long = 200L * 1000L * 1000L

    /** Le impronte dei file preparati dal gestore (il tokenizer veloce), nella cartella di una versione. */
    const val DerivedFile: String = "fluid-derived.tsv"

    /** Il segno dell'ultima verifica intera, nella cartella di una versione. */
    const val VerifiedFile: String = "fluid-verified.tsv"

    /** La cartella dei modelli dentro `noBackupFilesDir`. */
    const val Folder: String = "models"

    /** Il gestore dell'app: `noBackupFilesDir/models`, una cartella che crea l'app (fuori dal backup). */
    fun open(context: Context): LocalModelStore =
      LocalModelStore(File(context.applicationContext.noBackupFilesDir, Folder))
  }
}
