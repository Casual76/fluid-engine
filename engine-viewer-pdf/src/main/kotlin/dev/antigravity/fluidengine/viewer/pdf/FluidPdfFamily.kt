package dev.antigravity.fluidengine.viewer.pdf

import dev.antigravity.fluidengine.foundation.FluidLanguage
import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidLicense
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidThumbnailPainter
import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerFailure
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerLiveDetails
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerPreset
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSignature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * F8.31 · La famiglia «pdf»: i PDF dei visori con il motore isolato ([FluidPdfDocument]). Si registra da sola
 * (`META-INF/services`) e passa **davanti** al `PdfRenderer` di serie di engine-viewer (priorità 10, come il CSV dei dati).
 *
 * - Un PDF cifrato si apre chiuso: il preset delle pagine chiede la password, e il pannello info si riempie dopo.
 * - Un PDF rotto, o che fa cadere il motore, **ferma il giro** del registro con «Non riesco ad aprirlo»
 *   (`FluidViewerException.notice`): non passa al `PdfRenderer` dentro il processo dell'app.
 * - Se il motore isolato non c'è (la JVM delle prove, un dispositivo che rifiuta il servizio) la famiglia dà `null` e i PDF
 *   si aprono come prima, col `PdfRenderer` di serie.
 * - F8.31c · Se il telefono non lascia leggere il descrittore al processo isolato (un descrittore proxy), il PDF si apre da
 *   una copia privata entro il più piccolo fra `FluidViewerOptions.sourceMaxCopyBytes` e `pdfMaxCopyBytes`; con 0 (la
 *   cassaforte) mai una copia, ma la frase `FluidPdfStrings.needsCopy`. Mai il `PdfRenderer` dentro il processo dell'app.
 */
class FluidPdfFamily : FluidViewerFamily {
  override val id: String = "pdf"

  /**
   * F8.53 · Il nome del tipo segue le parole in uso ([FluidPdfStrings.current]) ogni volta che il registro lo chiede: dopo un
   * cambio di lingua il pannello info dice «PDF Document» o «Documento PDF» senza riavviare l'app.
   */
  override val types: List<FluidViewerFamilyType>
    get() {
      val label = FluidPdfStrings.current.documentType
      typesCache?.let { (cached, list) -> if (cached == label) return list }
      return pdfTypes(label).also { typesCache = label to it }
    }

  @Volatile
  private var typesCache: Pair<String, List<FluidViewerFamilyType>>? = null

  private fun pdfTypes(label: String): List<FluidViewerFamilyType> = listOf(
    FluidViewerFamilyType(
      id = "pdf",
      label = label,
      extensions = setOf("pdf"),
      mimeTypes = setOf("application/pdf", "application/x-pdf"),
      signature = FluidViewerSignature.ascii("%PDF-"),
      kind = FluidFileKind.Pdf,
      priority = 10,
      preset = FluidViewerPreset.Pages,
    ),
  )

  override suspend fun open(request: FluidViewerRequest): FluidViewerOpened? {
    if (!FluidPdfIsolation.engineAvailable) return null
    val descriptor = request.source.seekable()
    val document = try {
      FluidPdfDocument.open(request.context, descriptor, null, owned = null, maxCopyBytes = copyBudget(request))
    } catch (e: FluidViewerException) {
      // Il motore non c'è su questo dispositivo: i PDF tornano al PdfRenderer di serie. Un file rotto invece si ferma qui.
      if (e.failure == FluidViewerFailure.Unsupported && e.notice == null) return null
      throw e
    }
    val details = FluidViewerLiveDetails(document.details())
    document.onUnlocked = { details.replace(document.details()) }
    return FluidViewerOpened(FluidViewerContent.Pages(document), details) { document.close() }
  }

  /**
   * La prima pagina, dal processo isolato delle miniature (uno solo, legato finché si usa). Un PDF con la password o rotto
   * ha l'icona del documento: non passa al `PdfRenderer` dentro il processo dell'app.
   */
  override suspend fun thumbnail(request: FluidViewerRequest, sizePx: Int): ImageBitmap? {
    if (!FluidPdfIsolation.engineAvailable) return null
    return FluidPdfThumbnails.render(request.context, request, sizePx)
  }

  internal companion object {
    /** F8.31c · La copia privata permessa per un descrittore che il processo isolato non legge: 0 se le copie sono spente. */
    fun copyBudget(request: FluidViewerRequest): Long =
      minOf(request.options.sourceMaxCopyBytes, request.options.pdfMaxCopyBytes).coerceAtLeast(0L)
  }
}

/**
 * Le licenze del modulo: da aggiungere a `fluidLicensesSection(licences = …)` in un'app che include engine-viewer-pdf.
 *
 * R6 W1: dopo PDFium e il collegamento JNI, le librerie compilate **dentro** `libpdfium.so`. F8.31b: la build è la
 * `chromium/8179` di bblanchon/pdfium-binaries (PDFium 160.0.8179.0, 23/11/2026), che rispetto alla 6322 porta
 * anche Brotli, Highway, libyuv, Dragonbox e fast_float (l'elenco, le versioni e le prove, dai file della build e dal
 * binario, sono in LICENSES/PDFium.md). FreeType e libjpeg-turbo chiedono una frase precisa nei crediti: sta
 * nell'autore, che la riga mostra sempre.
 */
val FluidPdfLicensesItalian: List<FluidLicense> = listOf(
  FluidLicense("PDFium", "The PDFium Authors (Google e Foxit)", "BSD-3-Clause e Apache-2.0",
    "https://pdfium.googlesource.com/pdfium/", "Legge e disegna i PDF, in un processo isolato."),
  FluidLicense("PdfiumAndroidKt", "John Gray, Bartosz Schiller, Bekket McClane", "Apache-2.0",
    "https://github.com/johngray1965/PdfiumAndroidKt", "Il collegamento JNI di PDFium."),
  FluidLicense("FreeType", "Portions of this software are copyright © 2026 The FreeType Project (www.freetype.org). " +
    "All rights reserved.", "FreeType License (FTL)", "https://freetype.org/", "I caratteri dei PDF, dentro PDFium."),
  FluidLicense("OpenJPEG", "Université catholique de Louvain (UCL), CNES, CS Systèmes d'Information e altri",
    "BSD-2-Clause", "https://www.openjpeg.org/", "Le immagini JPEG 2000 dei PDF, dentro PDFium."),
  FluidLicense("libjpeg-turbo", "The libjpeg-turbo Project — This software is based in part on the work of the " +
    "Independent JPEG Group.", "IJG, BSD-3-Clause e Zlib", "https://libjpeg-turbo.org/",
    "Le immagini JPEG dei PDF, dentro PDFium."),
  FluidLicense("Little CMS", "Marti Maria Saguer", "MIT", "https://www.littlecms.com/",
    "I profili di colore ICC dei PDF, dentro PDFium."),
  // Uguale, campo per campo, a quella di engine-viewer-archive: un'app con tutti e due i moduli la mostra una volta sola
  // (i crediti tolgono i doppioni per nome e licenza). Se le due divergono, GalleryLicensesTest se ne accorge.
  FluidLicense("zlib", "Jean-loup Gailly e Mark Adler", "Zlib", "https://zlib.net/", "Decodifica DEFLATE e gzip."),
  FluidLicense("ICU", "Unicode, Inc. e IBM", "Unicode-3.0 e ICU", "https://icu.unicode.org/",
    "Le proprietà dei caratteri Unicode (come maiuscole e minuscole), dentro PDFium."),
  FluidLicense("Abseil", "The Abseil Authors", "Apache-2.0", "https://abseil.io/", "Le basi C++ di PDFium."),
  FluidLicense("cpu_features", "Google LLC", "Apache-2.0", "https://github.com/google/cpu_features",
    "Riconosce il processore ARM per zlib, dentro PDFium."),
  FluidLicense("Anti-Grain Geometry", "Maxim Shemanarev — Copyright 2002–2005", "AGG 2.3, permissiva",
    "https://sourceforge.net/projects/agg/", "Il disegno dei tracciati delle pagine, dentro PDFium."),
  FluidLicense("LLVM libc++, libc++abi e libunwind", "LLVM Project", "Apache-2.0 WITH LLVM-exception",
    "https://llvm.org/", "La libreria C++ di PDFium (con le parti di llvm-libc che usa) e del collegamento JNI."),
  // F8.31b: nuove con la build chromium/8179.
  FluidLicense("Brotli", "The Brotli Authors", "MIT", "https://github.com/google/brotli",
    "Il filtro BrotliDecode dei PDF 2.0 (compilato, spento di serie), dentro PDFium."),
  FluidLicense("Highway", "Google LLC", "Apache-2.0 o BSD-3-Clause", "https://github.com/google/highway",
    "Le istruzioni SIMD della composizione delle immagini, dentro PDFium."),
  FluidLicense("libyuv", "The LibYuv Project Authors", "BSD-3-Clause",
    "https://chromium.googlesource.com/libyuv/libyuv/", "Converte e ruota i pixel delle immagini, dentro PDFium."),
  FluidLicense("Dragonbox", "Junekey Jeon", "Apache-2.0 WITH LLVM-exception o BSL-1.0",
    "https://github.com/jk-jeon/dragonbox", "Scrive i numeri decimali, dentro PDFium."),
  FluidLicense("fast_float", "The fast_float authors", "Apache-2.0, BSL-1.0 o MIT",
    "https://github.com/fastfloat/fast_float", "Legge i numeri decimali dei PDF, dentro PDFium."),
)

/** F8.52 · Le stesse licenze di [FluidPdfLicensesItalian] in inglese, per i crediti di un'app in inglese. */
val FluidPdfLicensesEnglish: List<FluidLicense> = FluidPdfLicensesItalian.map { licence ->
  when (licence.name) {
    "PDFium" -> licence.copy(author = "The PDFium Authors (Google and Foxit)", licence = "BSD-3-Clause and Apache-2.0",
      role = "Reads and draws PDFs, in an isolated process.")
    "PdfiumAndroidKt" -> licence.copy(role = "The JNI bindings for PDFium.")
    "FreeType" -> licence.copy(role = "PDF fonts, inside PDFium.")
    "OpenJPEG" -> licence.copy(author = "Université catholique de Louvain (UCL), CNES, CS Systèmes d'Information and others",
      role = "JPEG 2000 images in PDFs, inside PDFium.")
    "libjpeg-turbo" -> licence.copy(licence = "IJG, BSD-3-Clause and Zlib", role = "JPEG images in PDFs, inside PDFium.")
    "Little CMS" -> licence.copy(role = "ICC color profiles in PDFs, inside PDFium.")
    // Uguale, campo per campo, alla riga di engine-viewer-archive: nei crediti resta una.
    "zlib" -> licence.copy(author = "Jean-loup Gailly and Mark Adler", role = "DEFLATE and gzip decoding.")
    "ICU" -> licence.copy(author = "Unicode, Inc. and IBM", licence = "Unicode-3.0 and ICU",
      role = "Unicode character properties (such as upper and lower case), inside PDFium.")
    "Abseil" -> licence.copy(role = "PDFium’s C++ foundations.")
    "cpu_features" -> licence.copy(role = "Detects the ARM processor for zlib, inside PDFium.")
    "Anti-Grain Geometry" -> licence.copy(licence = "AGG 2.3, permissive", role = "Drawing page paths, inside PDFium.")
    "LLVM libc++, libc++abi e libunwind" -> licence.copy(name = "LLVM libc++, libc++abi and libunwind",
      role = "The C++ library of PDFium (with the parts of llvm-libc it uses) and of the JNI bindings.")
    "Brotli" -> licence.copy(role = "The BrotliDecode filter of PDF 2.0 (built in, off by default), inside PDFium.")
    "Highway" -> licence.copy(licence = "Apache-2.0 or BSD-3-Clause", role = "SIMD instructions for image compositing, inside PDFium.")
    "libyuv" -> licence.copy(role = "Converts and rotates image pixels, inside PDFium.")
    "Dragonbox" -> licence.copy(licence = "Apache-2.0 WITH LLVM-exception or BSL-1.0", role = "Writes decimal numbers, inside PDFium.")
    "fast_float" -> licence.copy(licence = "Apache-2.0, BSL-1.0 or MIT", role = "Reads decimal numbers in PDFs, inside PDFium.")
    else -> licence
  }
}

/** Il processo isolato delle miniature: uno, legato finché servono miniature e sciolto dopo [IdleMillis] di riposo. */
internal object FluidPdfThumbnails {
  private val lock = Mutex()
  private var connection: FluidPdfConnection? = null
  private var idle: Job? = null
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  /** Quanto resta legato il processo delle miniature dopo l'ultima: 15 s, a occhio (29/11/2026). */
  private const val IdleMillis = 15_000L

  /** F8.31c · La copia privata di una miniatura (il processo isolato non legge il descrittore): al più 32 MB. */
  private const val ThumbnailCopyBytes = 32L * 1024 * 1024

  suspend fun render(context: Context, request: FluidViewerRequest, sizePx: Int): ImageBitmap? = lock.withLock {
    idle?.cancel()
    try {
      val link = connection?.takeIf { it.alive } ?: FluidPdfConnection.bind(context, shared = "thumbnails")?.also { connection = it }
        ?: return@withLock null
      val descriptor = request.source.seekable()
      val session = PdfSession(context.applicationContext ?: context, descriptor, shared = link,
        maxCopyBytes = minOf(FluidPdfFamily.copyBudget(request), ThumbnailCopyBytes))
      try {
        withContext(Dispatchers.IO) {
          when (session.open(null)) {
            is PdfSession.Opened.Ok -> {
              val page = session.pageSize(0)
              val scale = sizePx.toFloat() / max(page.width, page.height).coerceAtLeast(1)
              val target = IntSize(max(1, (page.width * scale).roundToInt()), max(1, (page.height * scale).roundToInt()))
              session.render(0, target).asImageBitmap()
            }
            else -> FluidThumbnailPainter.documentIcon("pdf", sizePx)
          }
        }
      } catch (e: FluidViewerException) {
        if (e.failure == FluidViewerFailure.Unsupported && e.notice == null) null
        else FluidThumbnailPainter.documentIcon("pdf", sizePx)
      } finally {
        session.close()
      }
    } finally {
      idle = scope.launch {
        delay(IdleMillis)
        lock.withLock {
          connection?.close()
          connection = null
        }
      }
    }
  }
}

/**
 * F8.53 · Le licenze nella lingua del processo ([FluidLanguage.current]): [FluidPdfLicensesItalian] su un telefono italiano,
 * [FluidPdfLicensesEnglish] su tutti gli altri. Un'app che vuole una lingua fissa usa direttamente una delle due.
 */
val FluidPdfLicenses: List<FluidLicense>
  get() = FluidLanguage.current.pick(FluidPdfLicensesItalian, FluidPdfLicensesEnglish)
