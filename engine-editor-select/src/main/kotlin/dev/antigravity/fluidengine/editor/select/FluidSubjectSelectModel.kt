package dev.antigravity.fluidengine.editor.select

import java.io.File
import java.security.MessageDigest

/**
 * R38 · P-34 · Descrittore leggibile di un modello per la selezione automatica dei bordi sul dispositivo.
 *
 * `engine-editor-select` **non contiene codice di rete**: l'app/galleria legge queste voci per scaricare e verificare
 * il file `.task` tramite il proprio catalogo verificato (es. al primo uso con l'avviso del peso), e passa il file
 * già verificato a [FluidMagicTouchSelector].
 *
 * @property id identificatore stabile del modello.
 * @property fileName nome file atteso (es. `interactive_segmentation.task`).
 * @property sizeBytes dimensione esatta in byte del file del modello.
 * @property sha256 impronta SHA-256 esadecimale minuscola del file del modello.
 * @property revision commit/revisione fissata su Hugging Face.
 * @property url URL diretto su Hugging Face fissato alla [revision].
 * @property license identificatore SPDX della licenza (es. `Apache-2.0`).
 * @property licenseUrl scheda del modello / pagina di licenza.
 * @property inputSize lato di lavoro interno del modello in pixel (768 per MagicTouch v2).
 */
class FluidSubjectSelectModel(
  val id: String,
  val fileName: String,
  val sizeBytes: Long,
  val sha256: String,
  val revision: String,
  val url: String,
  val license: String,
  val licenseUrl: String,
  val inputSize: Int = 768,
) {
  init {
    require(id.isNotBlank()) { "id modello vuoto" }
    require(fileName.isNotBlank()) { "fileName vuoto" }
    require(sizeBytes > 0L) { "sizeBytes deve essere positivo: $sizeBytes" }
    require(sha256.length == 64 && sha256.all { it in '0'..'9' || it in 'a'..'f' }) {
      "sha256 deve essere esadecimale minuscolo da 64 caratteri"
    }
    require(revision.isNotBlank()) { "revision vuota" }
    require(url.startsWith("https://")) { "url deve usare https://" }
    require(license.isNotBlank()) { "license vuota" }
    require(inputSize > 0) { "inputSize deve essere positivo: $inputSize" }
  }

  override fun equals(other: Any?): Boolean =
    other is FluidSubjectSelectModel &&
      other.id == id &&
      other.fileName == fileName &&
      other.sizeBytes == sizeBytes &&
      other.sha256 == sha256 &&
      other.revision == revision &&
      other.url == url &&
      other.license == license &&
      other.licenseUrl == licenseUrl &&
      other.inputSize == inputSize

  override fun hashCode(): Int {
    var r = id.hashCode()
    r = 31 * r + fileName.hashCode()
    r = 31 * r + sizeBytes.hashCode()
    r = 31 * r + sha256.hashCode()
    r = 31 * r + revision.hashCode()
    r = 31 * r + url.hashCode()
    r = 31 * r + license.hashCode()
    r = 31 * r + licenseUrl.hashCode()
    r = 31 * r + inputSize
    return r
  }

  override fun toString(): String = "FluidSubjectSelectModel($id, $fileName, $sizeBytes B, $license)"
}

/** I modelli noti a `engine-editor-select` (solo metadati leggibili: nessuno scaricamento). */
object FluidSubjectSelectModels {
  /**
   * **MagicTouch** (`litert-community/MediaPipe-InteractiveSegmenter-MagicTouch`, licenza **Apache-2.0**):
   * bundle MediaPipe Interactive Segmenter v2 (`interactive_segmentation.task`, INT8 a due stadi encoder + decoder,
   * 768×768).
   *
   * Metadati verificati direttamente dall'API Hugging Face il 13/12/2026:
   * - revisione fissata: `61de3ef0dcf18e1ad21636bb206439dff5cf516d`
   * - dimensione esatta: `30.525.312` byte
   * - SHA-256 LFS: `38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03`
   */
  val MagicTouch: FluidSubjectSelectModel = FluidSubjectSelectModel(
    id = "mediapipe-magictouch-int8",
    fileName = "interactive_segmentation.task",
    sizeBytes = 30_525_312L,
    sha256 = "38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03",
    revision = "61de3ef0dcf18e1ad21636bb206439dff5cf516d",
    url = "https://huggingface.co/litert-community/MediaPipe-InteractiveSegmenter-MagicTouch/resolve/" +
      "61de3ef0dcf18e1ad21636bb206439dff5cf516d/interactive_segmentation.task",
    license = "Apache-2.0",
    licenseUrl = "https://huggingface.co/litert-community/MediaPipe-InteractiveSegmenter-MagicTouch",
    inputSize = 768,
  )

  /**
   * Vero se [file] esiste, è un file regolare e corrisponde esattamente a dimensione e SHA-256 di [model].
   * Lettura intera del file: chiamare fuori dal thread principale.
   */
  fun verify(file: File, model: FluidSubjectSelectModel = MagicTouch): Boolean {
    if (!file.isFile || file.length() != model.sizeBytes) return false
    return sha256Of(file) == model.sha256
  }

  /** Calcola lo SHA-256 esadecimale minuscolo di [file], o `null` se il file non è leggibile. */
  fun sha256Of(file: File): String? {
    if (!file.isFile) return null
    return runCatching { computeSha256(file) {} }.getOrNull()
  }

  internal fun computeSha256(file: File, onChunk: () -> Unit): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(1 shl 20)
    file.inputStream().buffered(1 shl 20).use { input ->
      while (true) {
        onChunk()
        val n = input.read(buffer)
        if (n < 0) break
        digest.update(buffer, 0, n)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }
}
