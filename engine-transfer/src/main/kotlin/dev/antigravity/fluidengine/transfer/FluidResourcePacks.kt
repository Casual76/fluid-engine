package dev.antigravity.fluidengine.transfer

import android.content.Context
import dev.antigravity.fluidengine.foundation.FluidWork
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceCatalog
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceConsent
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceFile
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePack
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePackState
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePackStatus
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * L'esito di [FluidResourcePacks.install]: partito, gia' pronto o rifiutato (e perche').
 *
 * @property refusal null se non e' stato rifiutato; se no [Consent] (il consenso copre meno byte di quelli da scaricare:
 *   va richiesto col peso vero, [bytesToDownload]), [Space] (non c'e' posto: servono [bytesToDownload] piu' il margine,
 *   liberi ce ne sono [bytesFree]) o [UnknownPack].
 * @property transferIds i trasferimenti messi in coda (uno per file mancante).
 */
class FluidResourceInstall internal constructor(
  val refusal: String?,
  val bytesToDownload: Long,
  val bytesFree: Long,
  val transferIds: List<String>,
) {
  /** Vero se tutto c'era gia': niente da scaricare. */
  val alreadyReady: Boolean get() = refusal == null && transferIds.isEmpty()

  /** Vero se almeno un file e' stato messo in coda. */
  val started: Boolean get() = refusal == null && transferIds.isNotEmpty()

  override fun toString(): String =
    "FluidResourceInstall(refusal=$refusal, bytes=$bytesToDownload, free=$bytesFree, transfers=${transferIds.size})"

  companion object {
    const val Consent: String = "consent"
    const val Space: String = "space"
    const val UnknownPack: String = "unknown_pack"
  }
}

/** I file di un pacchetto **verificati adesso** ([FluidResourcePacks.files]): il percorso nel pacchetto e il file sul disco. */
class FluidResourcePackFiles internal constructor(val pack: FluidResourcePack, val files: Map<String, File>) {
  /** Il file a [path] del pacchetto (non null per un percorso del pacchetto). */
  fun file(path: String): File = files[path] ?: throw NoSuchElementException("Il pacchetto ${pack.id} non ha «$path»")
}

/**
 * **I pacchetti di risorse** (R38 · E-117, Pampa Archive; sotto i modelli di PampAI, P-38b): un catalogo di pacchetti
 * ([FluidResourceCatalog]), un **deposito per impronta** e lo scaricamento con la coda dei trasferimenti.
 *
 * - **Il deposito**: ogni file sta in [root] col nome della sua impronta (`noBackupFilesDir/fluid-resources/<sha256>`),
 *   fuori dal backup (un file di 600 MB non va nel cloud, e si riscarica). Due pacchetti con lo stesso file lo tengono
 *   una volta sola.
 * - **Lo scaricamento** passa da [FluidTransfers] (pausa, ripresa, condizioni, la pagina «Trasferimenti»): l'id del
 *   trasferimento e' `fluid-resource:<sha256>`, il peso e l'impronta attesi sono quelli del catalogo, e dopo un file
 *   sbagliato si riprova **una volta sola** da zero (E-122). Un file sbagliato non arriva mai al suo nome nel deposito.
 * - **Nessuno scaricamento senza consenso** (D-76): [install] e [installAll] («scarica tutto») vogliono un
 *   [FluidResourceConsent] come parametro, e rifiutano se il peso da scaricare supera quello accettato. Nient'altro
 *   scarica: [status] e [files] non mettono mai in coda niente.
 * - **Lo spazio** si guarda prima: il peso che manca piu' [marginBytes] (di serie 200 MB, come il gestore dei modelli di
 *   PampAI), se no [FluidResourceInstall.Space] prima di cominciare.
 * - **Togli** ([remove]) un pacchetto; **la pulizia** ([prune]) toglie quello che il catalogo di questa versione
 *   dell'app non usa piu'.
 * - **La verifica all'uso** ([files]): l'impronta si ricontrolla prima di dare i file; un file che non torna si toglie e
 *   il pacchetto diventa [FluidResourcePackState.Damaged] (va riscaricato, col consenso).
 *
 * ```
 * val packs = FluidResourcePacks.open(context, catalog)
 * when (val s = packs.status("convertitore").state) { … }               // la riga «Motori del convertitore»
 * packs.install("convertitore", FluidResourceConsent.givenByUser(142_700_000)) // dopo il tocco su «Scarica (142,7 MB)»
 * val files = packs.files("convertitore") ?: return                    // verificati adesso
 * ```
 *
 * @param freeSpace lo spazio libero sul disco di [root] (le prove ci mettono un disco piccolo).
 */
class FluidResourcePacks(
  val catalog: FluidResourceCatalog,
  val root: File,
  private val transfers: FluidTransfers,
  private val freeSpace: (File) -> Long = { it.usableSpace },
  val marginBytes: Long = DefaultMarginBytes,
  private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  /** Le impronte tolte perche' rovinate (dalla verifica all'uso), finche' non si riscaricano. */
  private val damaged: MutableSet<String> = ConcurrentHashMap.newKeySet()

  /** Dove sta [file] nel deposito (c'e' solo se e' stato scaricato). */
  fun fileFor(file: FluidResourceFile): File = File(root, file.sha256)

  /** L'id del trasferimento che scarica [file]. */
  fun transferId(file: FluidResourceFile): String = TransferPrefix + file.sha256

  /** Lo stato del pacchetto [packId] adesso, senza leggere i file (solo il peso) e senza scaricare niente. */
  fun status(packId: String): FluidResourcePackStatus {
    val pack = catalog.pack(packId) ?: return FluidResourcePackStatus(packId, FluidResourcePackState.Missing, 0L, 0L)
    var present = 0L
    val missing = ArrayList<String>()
    var downloading = false
    var failed = false
    var broken = false
    for (file in pack.files) {
      if (isPresent(file)) {
        present += file.sizeBytes
        continue
      }
      missing += file.path
      val state = transfers.item(transferId(file))?.state
      when {
        state != null && (state.active || state == FluidTransferState.Paused) -> downloading = true
        state == FluidTransferState.Failed -> failed = true
        file.sha256 in damaged -> broken = true
      }
    }
    val state = when {
      missing.isEmpty() -> FluidResourcePackState.Ready
      downloading -> FluidResourcePackState.Downloading
      failed -> FluidResourcePackState.Failed
      broken -> FluidResourcePackState.Damaged
      else -> FluidResourcePackState.Missing
    }
    return FluidResourcePackStatus(pack.id, state, present, pack.sizeBytes, missing)
  }

  /** Lo stato di tutti i pacchetti del catalogo. */
  fun statuses(): List<FluidResourcePackStatus> = catalog.packs.map { status(it.id) }

  /**
   * Scarica i file che mancano del pacchetto [packId], **col consenso** [consent]: rifiuta se il peso da scaricare
   * supera [FluidResourceConsent.acceptedBytes] o se non c'e' spazio. Senza i dati mobili nel consenso, aspetta il Wi-Fi.
   * Un file gia' in scaricamento non si duplica; uno non riuscito riparte da capo (`replaceFailed`).
   */
  fun install(packId: String, consent: FluidResourceConsent): FluidResourceInstall {
    val pack = catalog.pack(packId) ?: return FluidResourceInstall(FluidResourceInstall.UnknownPack, 0L, 0L, emptyList())
    return installFiles(listOf(pack), consent)
  }

  /** **«Scarica tutto»**: i file che mancano di tutti i pacchetti del catalogo, col consenso [consent] per il peso totale. */
  fun installAll(consent: FluidResourceConsent): FluidResourceInstall = installFiles(catalog.packs, consent)

  private fun installFiles(packs: List<FluidResourcePack>, consent: FluidResourceConsent): FluidResourceInstall {
    val owners = LinkedHashMap<String, Pair<FluidResourcePack, FluidResourceFile>>()
    for (pack in packs) for (file in pack.files) if (!isPresent(file)) owners.putIfAbsent(file.sha256, pack to file)
    val needed = owners.values.sumOf { it.second.sizeBytes }
    if (owners.isEmpty()) {
      if (packs.isNotEmpty()) remember(packs.map { it.id })
      return FluidResourceInstall(null, 0L, -1L, emptyList())
    }
    if (!consent.covers(needed)) return FluidResourceInstall(FluidResourceInstall.Consent, needed, -1L, emptyList())
    root.mkdirs()
    val free = freeSpace(root)
    if (free < needed + marginBytes) return FluidResourceInstall(FluidResourceInstall.Space, needed, free, emptyList())
    remember(packs.map { it.id })
    val ids = owners.values.map { (pack, file) ->
      damaged.remove(file.sha256)
      // Un consenso nuovo coi dati mobili sblocca uno scaricamento che aspettava il Wi-Fi (o era in pausa): cambiano solo
      // le condizioni, e riprende da dove era, col file a meta' che resta (R2 della revisione).
      val current = transfers.item(transferId(file))
      if (consent.mobileData && current != null && current.wifiOnly && (current.state.active || current.state == FluidTransferState.Paused)) {
        transfers.updateConditions(transferId(file)) { it.copy(wifiOnly = false, work = MobileDataWork) }
        if (current.state == FluidTransferState.Paused) transfers.resume(transferId(file))
      }
      transfers.enqueue(
        FluidTransferRequest.download(
          url = file.url,
          target = fileFor(file),
          title = pack.title,
          id = transferId(file),
          subtitle = file.path,
          expectedBytes = file.sizeBytes,
          sha256 = file.sha256,
          wifiOnly = !consent.mobileData,
          // Coi dati mobili accettati (B4) la rete a consumo non fa aspettare; il risparmio dati e il telefono caldo si'.
          work = if (consent.mobileData) MobileDataWork else FluidWork.LargeDownload,
          tag = TransferTag,
          maxIntegrityRetries = 1,
        ),
        replaceFailed = true,
      )
    }
    return FluidResourceInstall(null, needed, free, ids)
  }

  /**
   * **I file del pacchetto, verificati adesso** (la verifica all'uso): null se ne manca uno o se uno non torna. Un file
   * che non torna si toglie dal deposito, e il pacchetto diventa [FluidResourcePackState.Damaged]. Non scarica niente.
   *
   * Con [fullCheck] (di serie) si rilegge l'impronta di ogni file: una lettura intera, fuori dal thread principale. Falso: basta il peso e il segno lasciato dall'ultima verifica intera
   * (peso e data di modifica uguali a quelli di allora); un file riscritto dopo non passa.
   */
  suspend fun files(packId: String, fullCheck: Boolean = true): FluidResourcePackFiles? = withContext(dispatcher) {
    val pack = catalog.pack(packId) ?: return@withContext null
    val out = LinkedHashMap<String, File>()
    for (file in pack.files) {
      val blob = fileFor(file)
      if (!isPresent(file)) return@withContext null
      val ok = if (fullCheck || !stampMatches(file)) verify(file) else true
      if (!ok) {
        blob.delete()
        stampFor(file).delete()
        damaged += file.sha256
        return@withContext null
      }
      out[file.path] = blob
    }
    FluidResourcePackFiles(pack, out)
  }

  /**
   * Toglie il pacchetto [packId]: i suoi file e i suoi scaricamenti, tranne i file che servono a un altro pacchetto
   * **chiesto** (con [install] o [installAll] e non tolto, anche se e' ancora in arrivo o fermo) o gia' pronto.
   * Restituisce i byte liberati.
   */
  suspend fun remove(packId: String): Long = withContext(dispatcher) {
    val pack = catalog.pack(packId) ?: return@withContext 0L
    forget(packId)
    val requested = requested()
    val keep = catalog.packs.filter { it.id != packId }
      .filter { other -> other.id in requested || status(other.id).state == FluidResourcePackState.Ready }
      .flatMap { it.files }.map { it.sha256 }.toSet()
    var freed = 0L
    for (file in pack.files) {
      if (file.sha256 in keep) continue
      transfers.remove(transferId(file))
      val blob = fileFor(file)
      if (blob.isFile) freed += blob.length()
      blob.delete()
      stampFor(file).delete()
      damaged.remove(file.sha256)
    }
    freed
  }

  /**
   * **La pulizia**: toglie dal deposito quello che il catalogo non usa piu' (i file di pacchetti tolti dall'app o di
   * versioni vecchie, i pezzi a meta' rimasti, i segni delle verifiche) e i loro trasferimenti. Restituisce i byte liberati.
   */
  suspend fun prune(): Long = withContext(dispatcher) {
    val used = catalog.fingerprints
    var freed = 0L
    root.listFiles().orEmpty().forEach { entry ->
      val sha = entry.name.substringBefore('.')
      if (!isFingerprint(sha) || sha in used) return@forEach
      freed += if (entry.isFile) entry.length() else 0L
      entry.deleteRecursively()
    }
    transfers.items.value.map { it.id }.filter { it.startsWith(TransferPrefix) && it.removePrefix(TransferPrefix) !in used }
      .forEach(transfers::remove)
    freed
  }

  /**
   * I pacchetti chiesti (R6 della revisione): scritti in `root/.requested`, uno per riga, cosi' «togli» sa quali file in
   * comune servono ancora a un altro pacchetto anche con un deposito riaperto o in un processo nuovo.
   */
  fun requested(): Set<String> = synchronized(requestLock) {
    runCatching { requestedFile().readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet() }.getOrDefault(emptySet())
  }

  private val requestLock = Any()

  private fun requestedFile(): File = File(root, RequestedFile)

  private fun remember(ids: List<String>) = synchronized(requestLock) { writeRequested(requested() + ids) }

  private fun forget(id: String) = synchronized(requestLock) { writeRequested(requested() - id) }

  private fun writeRequested(ids: Set<String>) {
    root.mkdirs()
    val temp = File(root, "$RequestedFile.tmp")
    temp.writeText(ids.sorted().joinToString("\n"))
    if (!temp.renameTo(requestedFile())) {
      requestedFile().delete()
      temp.renameTo(requestedFile())
    }
  }

  private fun isPresent(file: FluidResourceFile): Boolean = fileFor(file).let { it.isFile && it.length() == file.sizeBytes }

  private fun verify(file: FluidResourceFile): Boolean {
    val blob = fileFor(file)
    if (!blob.isFile || blob.length() != file.sizeBytes) return false
    val ok = sha256(blob) == file.sha256
    if (ok) runCatching { stampFor(file).writeText("${blob.length()} ${blob.lastModified()}") }
    return ok
  }

  private fun stampFor(file: FluidResourceFile): File = File(root, "${file.sha256}.ok")

  private fun stampMatches(file: FluidResourceFile): Boolean {
    val blob = fileFor(file)
    val stamp = runCatching { stampFor(file).readText().trim() }.getOrNull() ?: return false
    return stamp == "${blob.length()} ${blob.lastModified()}"
  }

  companion object {
    /** Lo spazio che resta libero oltre al peso da scaricare: 200 MB. */
    const val DefaultMarginBytes: Long = 200L * 1000L * 1000L

    /** La cartella del deposito, dentro `noBackupFilesDir`. */
    const val Folder: String = "fluid-resources"

    /** Il file dei pacchetti chiesti, nel deposito (non ha il nome di un'impronta: la pulizia non lo tocca). */
    private const val RequestedFile = ".requested"

    /** L'etichetta dei trasferimenti del deposito ([FluidTransferRequest.tag]). */
    const val TransferTag: String = "fluid-resource"

    private const val TransferPrefix = "fluid-resource:"

    /** Uno scaricamento grande coi dati mobili gia' accettati: come [FluidWork.LargeDownload], ma la rete a consumo va bene. */
    private val MobileDataWork: FluidWork = FluidWork.custom(
      "fluid-resource-mobile", needsNetwork = true, avoidsExpensive = false, avoidsConstrained = true, avoidsLowPower = true,
      avoidsHeat = true,
    )

    /** Il deposito dell'app: `noBackupFilesDir/fluid-resources`, sopra la coda dell'app ([FluidTransfers.open]). */
    fun open(
      context: Context,
      catalog: FluidResourceCatalog,
      transfers: FluidTransfers = FluidTransfers.open(context),
    ): FluidResourcePacks = FluidResourcePacks(catalog, File(context.applicationContext.noBackupFilesDir, Folder), transfers)

    /** L'impronta SHA-256 di [file], in minuscolo (lettura intera: fuori dal thread principale). */
    fun sha256(file: File): String {
      val digest = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 20)
        while (true) {
          val read = input.read(buffer)
          if (read < 0) break
          digest.update(buffer, 0, read)
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun isFingerprint(name: String): Boolean = name.length == 64 && name.all { it in '0'..'9' || it in 'a'..'f' }
  }
}
