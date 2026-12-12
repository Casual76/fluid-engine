package dev.antigravity.fluidengine.ai.net

import java.io.ByteArrayOutputStream

/**
 * Il corpo `multipart/form-data` a mano, come gia' fa Fluid transit col microfono: i campi di
 * testo e l'intestazione del file in un preludio, la chiusura in un epilogo, il file nel mezzo
 * copiato a flusso. Cosi' `Content-Length` e' esatto senza tenere l'audio in memoria due volte.
 */
object MultipartBody {

  class Parts(val prelude: ByteArray, val epilogue: ByteArray, val contentType: String) {
    fun contentLength(fileBytes: Long): Long = prelude.size + fileBytes + epilogue.size
  }

  fun build(
    fields: Map<String, String>,
    fileFieldName: String,
    fileName: String,
    fileMime: String,
    boundary: String = "----FluidEngine${System.nanoTime()}",
  ): Parts = build(fields.toList(), fileFieldName, fileName, fileMime, boundary)

  /** Le granularità dei tempi di Whisper ripetono lo stesso nome sul filo. */
  internal fun build(
    fields: List<Pair<String, String>>,
    fileFieldName: String,
    fileName: String,
    fileMime: String,
    boundary: String = "----FluidEngine${System.nanoTime()}",
  ): Parts {
    require(fields.none { boundary in it.first || boundary in it.second }) { "boundary presente nei campi" }
    val prelude = ByteArrayOutputStream()
    fields.forEach { (name, value) ->
      prelude.write(
        "--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray(Charsets.UTF_8),
      )
    }
    prelude.write(
      (
        "--$boundary\r\nContent-Disposition: form-data; name=\"$fileFieldName\"; filename=\"$fileName\"\r\n" +
          "Content-Type: $fileMime\r\n\r\n"
        ).toByteArray(Charsets.UTF_8),
    )
    val epilogue = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
    return Parts(prelude.toByteArray(), epilogue, "multipart/form-data; boundary=$boundary")
  }
}
