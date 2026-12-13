package dev.antigravity.fluidengine.ai.local

import dev.antigravity.fluidengine.foundation.transfer.FluidResourceFile
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePack
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Come il motore deve trattare un audio: [Verbatim] (di serie: tiene «ehm» e le ripetizioni) o [Clean] (le toglie: e' lo
 * stesso modello, che non le scrive). Non e' un `enum` (regola 3.11).
 */
class LocalSpeechMode private constructor(val name: String) {
  override fun equals(other: Any?): Boolean = other is LocalSpeechMode && other.name == name
  override fun hashCode(): Int = name.hashCode()
  override fun toString(): String = "LocalSpeechMode($name)"

  companion object {
    val Verbatim: LocalSpeechMode = LocalSpeechMode("verbatim")
    val Clean: LocalSpeechMode = LocalSpeechMode("clean")
    val all: List<LocalSpeechMode> by lazy { listOf(Verbatim, Clean) }

    /** La modalita' col nome [name] (`verbatim`, `clean`), o null. */
    fun named(name: String): LocalSpeechMode? = all.firstOrNull { it.name == name }
  }
}

/**
 * Un file di un modello: dove sta nella cartella del modello ([path], anche in una sottocartella come
 * `alignment_tokenizer/tokenizer.json`), l'impronta SHA-256, il peso, l'indirizzo a revisione fissata e a cosa serve
 * ([role]: [Preprocessor], [Encoder], [Decoder], [Tokenizer], [AlignmentTokenizer], [Data]).
 */
class LocalModelFile(
  val path: String,
  val sha256: String,
  val sizeBytes: Long,
  val url: String,
  val role: String = Data,
) {
  /** La stessa voce per il deposito dei pacchetti di risorse (controlla percorso, impronta, peso e indirizzo). */
  val resource: FluidResourceFile = FluidResourceFile(path, sha256, sizeBytes, url)

  override fun equals(other: Any?): Boolean = other is LocalModelFile && other.resource == resource && other.role == role
  override fun hashCode(): Int = resource.hashCode() * 31 + role.hashCode()
  override fun toString(): String = "LocalModelFile($path, $role)"

  companion object {
    /** Lo spettrogramma (in ONNX): dall'audio a 16 kHz alle bande log-Mel. */
    const val Preprocessor: String = "preprocessor"

    /** L'encoder (con le teste dei tempi). */
    const val Encoder: String = "encoder"

    /** Il decoder. */
    const val Decoder: String = "decoder"

    /** Il tokenizer del testo (`tokenizer.json`). */
    const val Tokenizer: String = "tokenizer"

    /**
     * **Il tokenizer dei tempi** (`alignment_tokenizer/tokenizer.json`): senza, niente tempi per parola
     * ([LocalTiming.Segment]), mai tempi spostati (avvertenza di Notes, P-38 § 3).
     */
    const val AlignmentTokenizer: String = "alignment-tokenizer"

    /** Un altro file (i pesi esterni `*.onnx.data`, la configurazione, la licenza). */
    const val Data: String = "data"
  }
}

/**
 * **La descrizione di un modello** (P-38 § 4): id, versione, licenza, lingue, modalita', la finestra massima e **lo SHA-256
 * di ogni file** (anche quelli di `alignment_tokenizer/`). I valori del nano (gli indirizzi di Hugging Face al commit
 * fissato e le impronte) stanno nel manifesto di PampAI, non nell'engine: arrivano con un aggiornamento di PampAI.
 *
 * @param version la versione del manifesto: un numero che cresce. Una versione nuova si scarica accanto alla vecchia e la
 *   sostituisce solo verificata ([LocalModelStore.commit]).
 * @param windowMillis la finestra piu' lunga che il modello accetta: 35 s per il nano (oltre, [LocalSpeechModel] rifiuta).
 * @param maxTokensPerSecond il tetto ai gettoni per finestra, in proporzione alla durata (avvertenza n046 del rapporto
 *   P-38a: il nano puo' ripetere «no» per 448 gettoni su un rumore). 6 al secondo di serie.
 */
class LocalModelManifest(
  val id: String,
  val version: Int,
  val title: String,
  val license: String,
  val files: List<LocalModelFile>,
  val languages: List<String> = emptyList(),
  val modes: List<LocalSpeechMode> = listOf(LocalSpeechMode.Verbatim),
  val windowMillis: Long = 35_000L,
  val maxTokensPerSecond: Double = 6.0,
  val licenseUrl: String? = null,
  /**
   * Le parole di prova del tokenizer dei tempi con i loro id attesi (il `tokenizer_tempi.prova` del manifesto del nano:
   * «buongiorno» → [994, 566, 1788, 936]…). Se una non torna, il motore non da' tempi per parola: niente ripiego
   * silenzioso su un altro tokenizer (P-38 § 3). Vuoto: nessuna prova.
   */
  val alignmentProbes: Map<String, List<Int>> = emptyMap(),
) {
  init {
    require(isValidId(id)) { "Id del modello non valido (minuscole, cifre, '-', '_', punti solo fra due pezzi): «$id»" }
    require(version >= 1) { "La versione parte da 1: $version" }
    require(files.isNotEmpty()) { "Il modello $id non ha file" }
    require(files.map { it.path }.toSet().size == files.size) { "Il modello $id ha due file con lo stesso percorso" }
    require(windowMillis in 1_000L..120_000L) { "Finestra non valida: $windowMillis" }
    require(maxTokensPerSecond > 0.0) { "Il tetto ai gettoni deve essere positivo" }
    require(files.none { it.path in ReservedFiles || it.path.endsWith(LocalTokenizer.CacheSuffix) }) {
      "I nomi $ReservedFiles e *${LocalTokenizer.CacheSuffix} sono del gestore"
    }
  }

  /** Il peso di tutti i file. */
  val sizeBytes: Long get() = files.sumOf { it.sizeBytes }

  /** Il primo file con il ruolo [role], o null. */
  fun file(role: String): LocalModelFile? = files.firstOrNull { it.role == role }

  /** Vero se il manifesto ha il tokenizer dei tempi. */
  val hasAlignment: Boolean get() = file(LocalModelFile.AlignmentTokenizer) != null

  /** Il pacchetto di risorse da scaricare col deposito di engine-transfer (`FluidResourcePacks`): id `<id>-v<versione>`. */
  fun toResourcePack(): FluidResourcePack =
    FluidResourcePack(packId, title, version.toString(), license, files.map { it.resource }, licenseUrl)

  /** L'id del pacchetto di risorse di questa versione. */
  val packId: String get() = "$id-v$version"

  /** Lo stesso manifesto in JSON: il gestore lo salva accanto ai file, cosi' una versione installata si rilegge da sola. */
  fun toJson(): String = JsonObject(
    mapOf(
      "format" to JsonPrimitive(1),
      "id" to JsonPrimitive(id),
      "version" to JsonPrimitive(version),
      "title" to JsonPrimitive(title),
      "license" to JsonPrimitive(license),
      "licenseUrl" to JsonPrimitive(licenseUrl),
      "languages" to JsonArray(languages.map(::JsonPrimitive)),
      "modes" to JsonArray(modes.map { JsonPrimitive(it.name) }),
      "windowMillis" to JsonPrimitive(windowMillis),
      "maxTokensPerSecond" to JsonPrimitive(maxTokensPerSecond),
      "alignmentProbes" to JsonObject(alignmentProbes.mapValues { (_, ids) -> JsonArray(ids.map(::JsonPrimitive)) }),
      "files" to JsonArray(
        files.map {
          JsonObject(
            mapOf(
              "path" to JsonPrimitive(it.path), "sha256" to JsonPrimitive(it.resource.sha256),
              "size" to JsonPrimitive(it.sizeBytes), "url" to JsonPrimitive(it.url), "role" to JsonPrimitive(it.role),
            ),
          )
        },
      ),
    ),
  ).toString()

  override fun equals(other: Any?): Boolean = other is LocalModelManifest && other.toJson() == toJson()
  override fun hashCode(): Int = toJson().hashCode()
  override fun toString(): String = "LocalModelManifest($id v$version, ${files.size} file, $sizeBytes byte)"

  companion object {
    /** Il nome del manifesto salvato nella cartella di una versione installata. */
    const val ManifestFile: String = "fluid-model.json"

    /** I nomi dei file del gestore nella cartella di una versione: un file del modello non li puo' avere. */
    private val ReservedFiles = setOf(ManifestFile, LocalModelStore.DerivedFile, LocalModelStore.VerifiedFile)

    /**
     * Vero se [id] puo' essere l'id di un modello: minuscole, cifre, `-`, `_` e punti solo fra due pezzi (mai `.` o `..`,
     * mai un separatore), da 2 a 48 caratteri. E' il nome della sua cartella: non deve poterne uscire (R5 della revisione).
     */
    fun isValidId(id: String): Boolean = FluidResourceFile.isSafeId(id, min = 2, max = 48)

    /** Rilegge [toJson]. */
    fun fromJson(text: String): LocalModelManifest {
      val root = kotlinx.serialization.json.Json.parseToJsonElement(text).jsonObject
      fun str(name: String) = root[name]?.jsonPrimitive?.contentOrNull
      return LocalModelManifest(
        id = str("id")!!,
        version = root.getValue("version").jsonPrimitive.int,
        title = str("title")!!,
        license = str("license")!!,
        licenseUrl = str("licenseUrl"),
        languages = root["languages"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
        modes = root["modes"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull?.let(LocalSpeechMode::named) }.orEmpty(),
        windowMillis = root.getValue("windowMillis").jsonPrimitive.long,
        maxTokensPerSecond = root["maxTokensPerSecond"]?.jsonPrimitive?.doubleOrNull ?: 6.0,
        alignmentProbes = root["alignmentProbes"]?.jsonObject?.mapValues { (_, ids) -> ids.jsonArray.map { it.jsonPrimitive.int } }.orEmpty(),
        files = root.getValue("files").jsonArray.map { element ->
          val file = element.jsonObject
          LocalModelFile(
            path = file.getValue("path").jsonPrimitive.content,
            sha256 = file.getValue("sha256").jsonPrimitive.content,
            sizeBytes = file.getValue("size").jsonPrimitive.long,
            url = file.getValue("url").jsonPrimitive.content,
            role = file["role"]?.jsonPrimitive?.contentOrNull ?: LocalModelFile.Data,
          )
        },
      )
    }
  }
}
