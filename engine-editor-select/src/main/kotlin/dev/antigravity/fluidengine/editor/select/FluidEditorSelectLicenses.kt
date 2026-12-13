package dev.antigravity.fluidengine.editor.select

import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidLicense

/**
 * R38 · P-34 · Crediti e licenze open source di `engine-editor-select` in italiano, da aggiungere a
 * `FluidEngineLicenses` in `fluidLicensesSection(licences = FluidEngineLicenses + FluidEditorSelectLicenses)`.
 */
val FluidEditorSelectLicensesItalian: List<FluidLicense> = listOf(
  FluidLicense(
    name = "MediaPipe Tasks Vision",
    author = "Google LLC",
    licence = "Apache License 2.0",
    url = "https://github.com/google-ai-edge/mediapipe",
    role = "Il motore nativo che esegue sul dispositivo la selezione interattiva dei soggetti nell'editor.",
  ),
  FluidLicense(
    name = "MagicTouch (Interactive Segmenter)",
    author = "Google LLC / LiteRT Community",
    licence = "Apache License 2.0",
    url = "https://huggingface.co/litert-community/MediaPipe-InteractiveSegmenter-MagicTouch",
    role = "Il modello INT8 di segmentazione interattiva a tocchi positivi e negativi, interamente sul dispositivo.",
  ),
  FluidLicense(
    name = "Protocol Buffers (JavaLite)",
    author = "Google LLC",
    licence = "BSD-3-Clause",
    url = "https://github.com/protocolbuffers/protobuf",
    role = "Serializzazione delle opzioni e dei tratti passati al motore nativo MediaPipe.",
  ),
  FluidLicense(
    name = "Guava",
    author = "Google LLC",
    licence = "Apache License 2.0",
    url = "https://github.com/google/guava",
    role = "Collezioni immutabili usate dalle API Java di MediaPipe Tasks.",
  ),
  FluidLicense(
    name = "Flogger",
    author = "Google LLC",
    licence = "Apache License 2.0",
    url = "https://github.com/google/flogger",
    role = "Logging interno di MediaPipe Tasks.",
  ),
)

/** Le stesse voci di [FluidEditorSelectLicensesItalian] in inglese. */
val FluidEditorSelectLicensesEnglish: List<FluidLicense> = listOf(
  FluidLicense(
    name = "MediaPipe Tasks Vision",
    author = "Google LLC",
    licence = "Apache License 2.0",
    url = "https://github.com/google-ai-edge/mediapipe",
    role = "Native on-device runtime for interactive subject selection in the photo editor.",
  ),
  FluidLicense(
    name = "MagicTouch (Interactive Segmenter)",
    author = "Google LLC / LiteRT Community",
    licence = "Apache License 2.0",
    url = "https://huggingface.co/litert-community/MediaPipe-InteractiveSegmenter-MagicTouch",
    role = "On-device INT8 interactive segmentation model driven by positive and negative taps.",
  ),
  FluidLicense(
    name = "Protocol Buffers (JavaLite)",
    author = "Google LLC",
    licence = "BSD-3-Clause",
    url = "https://github.com/protocolbuffers/protobuf",
    role = "Serialization of options and stroke prompts for the MediaPipe native runtime.",
  ),
  FluidLicense(
    name = "Guava",
    author = "Google LLC",
    licence = "Apache License 2.0",
    url = "https://github.com/google/guava",
    role = "Immutable collections used by the MediaPipe Tasks Java API.",
  ),
  FluidLicense(
    name = "Flogger",
    author = "Google LLC",
    licence = "Apache License 2.0",
    url = "https://github.com/google/flogger",
    role = "Internal logging backend for MediaPipe Tasks.",
  ),
)

/**
 * Crediti e licenze di `engine-editor-select` nella lingua corrente del processo (`FluidLanguage.current`),
 * pronti per `fluidLicensesSection(licences = FluidEngineLicenses + FluidEditorSelectLicenses)`.
 */
val FluidEditorSelectLicenses: List<FluidLicense>
  get() = if (FluidLanguage.current == FluidLanguage.Italian) {
    FluidEditorSelectLicensesItalian
  } else {
    FluidEditorSelectLicensesEnglish
  }
