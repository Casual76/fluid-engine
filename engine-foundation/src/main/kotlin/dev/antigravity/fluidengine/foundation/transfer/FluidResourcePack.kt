package dev.antigravity.fluidengine.foundation.transfer

// R38 · E-117 (Pampa Archive, insieme ai modelli di PampAI, P-38b): i **pacchetti di risorse** scaricabili. Qui i tipi
// puri (il catalogo, le voci, il consenso, lo stato), senza rete e senza Android; il deposito e lo scaricamento stanno in
// `engine-transfer` (`FluidResourcePacks`). Il precedente e' `FluidEmbeddingModel` di engine-search-semantic: un file,
// il peso, l'impronta, l'indirizzo e la licenza; qui per piu' file e per piu' pacchetti.

/**
 * Un file di un pacchetto di risorse: dove va dentro il pacchetto ([path]), la sua impronta SHA-256, il peso esatto e
 * l'indirizzo **a revisione fissata** da cui si scarica.
 *
 * - [path] e' relativo, con `/` come separatore, senza `..` e senza `/` iniziale (`alignment_tokenizer/tokenizer.json`);
 * - [sha256] sono 64 cifre esadecimali (si tengono minuscole): e' l'identita' del file nel deposito, che lo salva col
 *   nome della sua impronta;
 * - [url] e' `https://`; `http://` solo verso il telefono stesso (`127.0.0.1`, `localhost`, `[::1]`), per le prove; mai
 *   con credenziali dentro (`utente@host`).
 *   L'indirizzo deve puntare a una revisione che non cambia (il commit nel percorso, come [huggingFace]): un file
 *   cambiato sul server non passerebbe comunque la verifica dell'impronta, ma non si scaricherebbe mai.
 */
class FluidResourceFile(
  val path: String,
  sha256: String,
  val sizeBytes: Long,
  val url: String,
) {
  val sha256: String = sha256.trim().lowercase()

  init {
    require(validPath(path)) { "Percorso del file non valido (relativo, senza '..'): «$path»" }
    require(this.sha256.length == 64 && this.sha256.all { it in '0'..'9' || it in 'a'..'f' }) { "SHA-256 non valido per $path" }
    require(sizeBytes > 0L) { "Il peso di $path deve essere positivo: $sizeBytes" }
    require(validUrl(url)) { "L'indirizzo di $path deve essere https:// (http:// solo verso il telefono stesso): «$url»" }
  }

  override fun equals(other: Any?): Boolean =
    other is FluidResourceFile && other.path == path && other.sha256 == sha256 && other.sizeBytes == sizeBytes && other.url == url
  override fun hashCode(): Int = ((path.hashCode() * 31 + sha256.hashCode()) * 31 + sizeBytes.hashCode()) * 31 + url.hashCode()
  override fun toString(): String = "FluidResourceFile($path, $sizeBytes byte, ${sha256.take(12)}…)"

  companion object {
    /**
     * Un file di un repo di Hugging Face **al commit [revision]** (40 cifre esadecimali, mai un ramo come `main`):
     * `https://huggingface.co/<repo>/resolve/<revision>/<path>`.
     */
    fun huggingFace(repo: String, revision: String, path: String, sha256: String, sizeBytes: Long): FluidResourceFile {
      require(revision.length == 40 && revision.all { it in '0'..'9' || it in 'a'..'f' }) {
        "La revisione deve essere un commit intero (40 cifre esadecimali), non un ramo: «$revision»"
      }
      require(repo.count { it == '/' } == 1 && repo.none { it.isWhitespace() }) { "Repo non valido: «$repo»" }
      return FluidResourceFile(path, sha256, sizeBytes, "https://huggingface.co/$repo/resolve/$revision/$path")
    }

    internal fun validPath(path: String): Boolean =
      path.isNotEmpty() && !path.startsWith("/") && '\\' !in path && !path.endsWith("/") &&
        path.split('/').none { it.isEmpty() || it == "." || it == ".." }

    /**
     * `https://` verso un host qualsiasi, `http://` solo verso il telefono stesso; mai credenziali nell'indirizzo
     * (`http://localhost:80@example.com/` andrebbe a `example.com`, e `https://utente:parola@…` porterebbe una parola).
     */
    internal fun validUrl(url: String): Boolean {
      if (url.any { it.isWhitespace() }) return false
      val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
      if (uri.rawUserInfo != null || uri.rawAuthority?.contains('@') == true) return false
      val host = uri.host?.lowercase() ?: return false
      return when (uri.scheme?.lowercase()) {
        "https" -> host.isNotEmpty()
        "http" -> host == "127.0.0.1" || host == "localhost" || host == "[::1]" || host == "::1"
        else -> false
      }
    }

    /**
     * R38 · Un id che puo' stare in un percorso senza uscirne (R5 della revisione): minuscole, cifre, `-` e `_`, con
     * punti solo fra due pezzi (mai in testa, in coda o due di fila: niente `.` ne' `..`), da [min] a [max] caratteri.
     */
    fun isSafeId(id: String, min: Int = 2, max: Int = 64): Boolean =
      id.length in min..max && SafeId.matches(id)

    private val SafeId = Regex("[a-z0-9][a-z0-9_-]*(\\.[a-z0-9_-]+)*")
  }
}

/**
 * Un pacchetto di risorse: uno o piu' file che servono insieme (i motori di un convertitore, i file di un modello), con
 * un nome, una versione e la **licenza** (il nome SPDX, «Apache-2.0»; [licenseUrl] il testo intero, se c'e').
 *
 * [id]: minuscole, cifre, `-`, `_` e punti solo fra due pezzi (mai `.` o `..`), da 2 a 64 caratteri
 * ([FluidResourceFile.isSafeId]); e' l'identita' del pacchetto nel catalogo.
 */
class FluidResourcePack(
  val id: String,
  val title: String,
  val version: String,
  val license: String,
  val files: List<FluidResourceFile>,
  val licenseUrl: String? = null,
) {
  init {
    require(FluidResourceFile.isSafeId(id)) {
      "Id del pacchetto non valido (minuscole, cifre, '-', '_', punti solo fra due pezzi): «$id»"
    }
    require(files.isNotEmpty()) { "Il pacchetto $id non ha file" }
    require(files.map { it.path }.toSet().size == files.size) { "Il pacchetto $id ha due file con lo stesso percorso" }
    require(license.isNotBlank()) { "Il pacchetto $id non dice la licenza" }
  }

  /** Il peso di tutti i file. */
  val sizeBytes: Long get() = files.sumOf { it.sizeBytes }

  /** Il file a [path], o null. */
  fun file(path: String): FluidResourceFile? = files.firstOrNull { it.path == path }

  override fun equals(other: Any?): Boolean =
    other is FluidResourcePack && other.id == id && other.title == title && other.version == version &&
      other.license == license && other.files == files && other.licenseUrl == licenseUrl
  override fun hashCode(): Int = (id.hashCode() * 31 + version.hashCode()) * 31 + files.hashCode()
  override fun toString(): String = "FluidResourcePack($id $version, ${files.size} file, $sizeBytes byte, $license)"
}

/**
 * Il catalogo dei pacchetti che l'app conosce **in questa versione** (arriva con l'app, non dalla rete): quello che non
 * c'e' piu' nel catalogo si puo' togliere dal deposito (`FluidResourcePacks.prune`).
 */
class FluidResourceCatalog(val packs: List<FluidResourcePack>) {
  init {
    require(packs.map { it.id }.toSet().size == packs.size) { "Due pacchetti con lo stesso id nel catalogo" }
    // Lo stesso file (la stessa impronta) puo' stare in due pacchetti, ma con lo stesso peso.
    val sizes = HashMap<String, Long>()
    for (file in packs.flatMap { it.files }) {
      val known = sizes.putIfAbsent(file.sha256, file.sizeBytes)
      require(known == null || known == file.sizeBytes) { "La stessa impronta con due pesi diversi: ${file.sha256}" }
    }
  }

  /** Il pacchetto [id], o null. */
  fun pack(id: String): FluidResourcePack? = packs.firstOrNull { it.id == id }

  /** Le impronte di tutti i file del catalogo: quelle che il deposito tiene. */
  val fingerprints: Set<String> get() = packs.flatMap { it.files }.map { it.sha256 }.toSet()

  /** Il peso di tutti i pacchetti, contando una volta sola un file che sta in due. */
  val sizeBytes: Long get() = packs.flatMap { it.files }.distinctBy { it.sha256 }.sumOf { it.sizeBytes }
}

/**
 * **Il consenso esplicito** a scaricare (D-76: nessuno scaricamento senza): la persona ha visto il peso e ha detto si'.
 * Il deposito non scarica niente senza uno di questi, passato come parametro, e non comincia se il peso da scaricare
 * supera [acceptedBytes].
 *
 * - [acceptedBytes]: il peso che la persona ha visto e accettato («Scarica 142,7 MB»). Uno scaricamento che ne
 *   chiederebbe di piu' si rifiuta, e si richiede il consenso col peso vero. **E' il peso da scaricare, non il traffico**:
 *   una ripresa dopo una rete caduta o un nuovo tentativo dopo un file sbagliato (al piu' uno, E-122) possono far passare
 *   piu' byte di quelli accettati;
 * - [mobileData]: vero se la persona ha accettato anche i dati mobili (B4 di PampAI: prima un avviso col peso). Falso:
 *   si aspetta il Wi-Fi (o una rete che non costa).
 *
 * Si crea solo con [givenByUser]: il nome dice chi deve averlo dato.
 */
class FluidResourceConsent private constructor(val acceptedBytes: Long, val mobileData: Boolean) {
  /** Vero se il consenso copre [bytes]. */
  fun covers(bytes: Long): Boolean = bytes <= acceptedBytes

  override fun equals(other: Any?): Boolean =
    other is FluidResourceConsent && other.acceptedBytes == acceptedBytes && other.mobileData == mobileData
  override fun hashCode(): Int = acceptedBytes.hashCode() * 31 + mobileData.hashCode()
  override fun toString(): String = "FluidResourceConsent($acceptedBytes byte, mobileData=$mobileData)"

  companion object {
    /** La persona ha visto [acceptedBytes] e ha toccato «Scarica» (con [mobileData] anche fuori dal Wi-Fi). */
    fun givenByUser(acceptedBytes: Long, mobileData: Boolean = false): FluidResourceConsent {
      require(acceptedBytes > 0L) { "Un consenso a scaricare 0 byte non e' un consenso" }
      return FluidResourceConsent(acceptedBytes, mobileData)
    }
  }
}

/**
 * Dove sta un pacchetto nel deposito. Non e' un `enum` (regola 3.11): uno stato nuovo non rompe i `when` delle app.
 *
 * - [Missing]: manca almeno un file (mai scaricato, tolto, o tolto perche' rovinato);
 * - [Downloading]: almeno un file e' in coda o in scaricamento;
 * - [Ready]: tutti i file ci sono col loro peso (l'impronta si verifica all'uso);
 * - [Damaged]: un file c'era ma la verifica all'uso non e' tornata: e' stato tolto, va scaricato di nuovo;
 * - [Failed]: lo scaricamento di un file non e' riuscito (il motivo e' nel trasferimento).
 */
class FluidResourcePackState private constructor(val name: String) {
  override fun equals(other: Any?): Boolean = other is FluidResourcePackState && other.name == name
  override fun hashCode(): Int = name.hashCode()
  override fun toString(): String = "FluidResourcePackState($name)"

  companion object {
    val Missing: FluidResourcePackState = FluidResourcePackState("missing")
    val Downloading: FluidResourcePackState = FluidResourcePackState("downloading")
    val Ready: FluidResourcePackState = FluidResourcePackState("ready")
    val Damaged: FluidResourcePackState = FluidResourcePackState("damaged")
    val Failed: FluidResourcePackState = FluidResourcePackState("failed")

    val all: List<FluidResourcePackState> by lazy { listOf(Missing, Downloading, Ready, Damaged, Failed) }

    /** Lo stato col nome [name], di serie [Missing]. */
    fun named(name: String): FluidResourcePackState = all.firstOrNull { it.name == name } ?: Missing
  }
}

/**
 * Un pacchetto come si mostra: lo stato, quanti byte ci sono gia' e quanti in tutto, e i file che mancano.
 */
class FluidResourcePackStatus(
  val packId: String,
  val state: FluidResourcePackState,
  val bytesPresent: Long,
  val bytesTotal: Long,
  val missing: List<String> = emptyList(),
) {
  /** I byte che restano da scaricare. */
  val bytesMissing: Long get() = (bytesTotal - bytesPresent).coerceAtLeast(0L)

  override fun equals(other: Any?): Boolean =
    other is FluidResourcePackStatus && other.packId == packId && other.state == state && other.bytesPresent == bytesPresent &&
      other.bytesTotal == bytesTotal && other.missing == missing
  override fun hashCode(): Int = (packId.hashCode() * 31 + state.hashCode()) * 31 + bytesPresent.hashCode()
  override fun toString(): String = "FluidResourcePackStatus($packId, ${state.name}, $bytesPresent/$bytesTotal)"
}
