package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidLicense

/** Add to `FluidEngineLicenses` in `fluidLicensesSection(licences = …)` when the app includes the archive family. */
val FluidArchiveLicensesItalian: List<FluidLicense> = buildList {
  add(FluidLicense("libarchive-android", "Google LLC e Zhang Hai", "Apache-2.0",
    "https://github.com/zhanghai/libarchive-android", "Collegamento Android per libarchive."))
  add(FluidLicense("libarchive", "Tim Kientzle e contributori", "BSD-2-Clause",
    "https://www.libarchive.org/", "Lettura di ZIP, 7z, RAR e TAR."))
  add(FluidLicense("zlib", "Jean-loup Gailly e Mark Adler", "Zlib",
    "https://zlib.net/", "Decodifica DEFLATE e gzip."))
  add(FluidLicense("bzip2", "Julian Seward e contributori", "bzip2-1.0.6",
    "https://sourceware.org/bzip2/", "Decodifica bzip2."))
  add(FluidLicense("XZ Utils (liblzma)", "Lasse Collin e contributori", "0BSD e pubblico dominio",
    "https://tukaani.org/xz/", "Decodifica XZ e LZMA."))
  add(FluidLicense("LZ4", "Yann Collet e contributori", "BSD-2-Clause",
    "https://github.com/lz4/lz4", "Codec incluso in libarchive."))
  add(FluidLicense("Zstandard", "Meta Platforms e contributori", "BSD-3-Clause",
    "https://github.com/facebook/zstd", "Decodifica Zstandard."))
  add(FluidLicense("Mbed TLS", "Arm e contributori", "Apache-2.0",
    "https://github.com/Mbed-TLS/mbedtls", "Supporto crittografico di libarchive."))
  if (SevenZipAes.available) {
    add(FluidLicense("Apache Commons Compress, IO, Codec e Lang", "Apache Software Foundation", "Apache-2.0",
      "https://commons.apache.org/", "Ripiego per i 7z cifrati e relative dipendenze.",
      maven = "org.apache.commons:commons-compress, commons-io:commons-io, commons-codec:commons-codec, org.apache.commons:commons-lang3"))
    add(FluidLicense("XZ for Java", "Tukaani Project", "0BSD",
      "https://tukaani.org/xz/java.html", "Decodifica LZMA nei 7z cifrati.",
      maven = "org.tukaani:xz"))
  }
}

/** F8.52 · Le stesse licenze di [FluidArchiveLicensesItalian] in inglese, per i crediti di un'app in inglese. */
val FluidArchiveLicensesEnglish: List<FluidLicense> = FluidArchiveLicensesItalian.map { licence ->
  when (licence.name) {
    "libarchive-android" -> licence.copy(author = "Google LLC and Zhang Hai", role = "Android bindings for libarchive.")
    "libarchive" -> licence.copy(author = "Tim Kientzle and contributors", role = "Reading ZIP, 7z, RAR and TAR.")
    // Uguale, campo per campo, alla riga di engine-viewer-pdf: nei crediti resta una.
    "zlib" -> licence.copy(author = "Jean-loup Gailly and Mark Adler", role = "DEFLATE and gzip decoding.")
    "bzip2" -> licence.copy(author = "Julian Seward and contributors", role = "bzip2 decoding.")
    "XZ Utils (liblzma)" -> licence.copy(author = "Lasse Collin and contributors", licence = "0BSD and public domain",
      role = "XZ and LZMA decoding.")
    "LZ4" -> licence.copy(author = "Yann Collet and contributors", role = "Codec included in libarchive.")
    "Zstandard" -> licence.copy(author = "Meta Platforms and contributors", role = "Zstandard decoding.")
    "Mbed TLS" -> licence.copy(author = "Arm and contributors", role = "Cryptography support for libarchive.")
    "Apache Commons Compress, IO, Codec e Lang" -> licence.copy(name = "Apache Commons Compress, IO, Codec and Lang",
      role = "Fallback for encrypted 7z, with its dependencies.")
    "XZ for Java" -> licence.copy(role = "LZMA decoding in encrypted 7z.")
    else -> licence
  }
}

/**
 * F8.53 · Le licenze nella lingua del processo ([FluidLanguage.current]): [FluidArchiveLicensesItalian] su un telefono italiano,
 * [FluidArchiveLicensesEnglish] su tutti gli altri. Un'app che vuole una lingua fissa usa direttamente una delle due.
 */
val FluidArchiveLicenses: List<FluidLicense>
  get() = FluidLanguage.current.pick(FluidArchiveLicensesItalian, FluidArchiveLicensesEnglish)
