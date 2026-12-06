package dev.antigravity.fluidengine.sample

import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner

/**
 * F8.53 · Ogni lista di parole dell'engine ha il suo inglese **completo, campo per campo** (M-64 di Pampa Mail), e il suo
 * `of(lingua)` per le due lingue: `of(Italian)` è il costruttore di serie, `of(English)` è `english()`.
 *
 * Le classi si cercano per nome e i metodi per riflessione, così la prova gira anche sulla base (c4a27e6 + F8.49): lì cade
 * per le classi senza `english()` (per esempio `PampaAccountLabels` e `PeopleLabels`), per quelle con campi rimasti in
 * italiano, e per tutte sul `of`, che non c'era.
 *
 * Un campo può restare uguale solo se la parola è la stessa nelle due lingue: è in [Same], col motivo. Le lambda si
 * chiamano con valori di prova (3, «3», la Locale della loro lingua) e si confronta la frase.
 *
 * Comprese le liste di F8.52 (la ricerca e le liste nuove dei visori). Fuori da qui `FluidAuthLabels` (engine-auth non è
 * nella galleria: ha la sua prova).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class F8p53WordsEnglishTest(private val name: String) {

  companion object {
    private const val Root = "dev.antigravity.fluidengine."

    /** Le liste di parole dell'engine fuori da F8.52 ed engine-auth. */
    val Classes: List<String> = listOf(
      "account.ui.PampaAccountLabels",
      "account.ui.PeopleLabels",
      "ai.mcp.FluidConnectorsLabels",
      "aiui.aria.FluidAriaStrings",
      "aiui.aria.FluidAskAriaStrings",
      "aiui.chat.FluidAssistFileStrings",
      "aiui.chat.FluidAssistantReasoningStrings",
      "aiui.chat.FluidPageContextStrings",
      "aiui.memory.FluidMemoryStrings",
      "aiui.strings.FluidAiSettingsStrings",
      "aiui.strings.FluidAssistantStrings",
      "aiui.strings.FluidChatStrings",
      "diagnostics.FluidDiagnosticsLabels",
      "editor.FluidImageEditorStrings",
      "feedback.FluidFeedbackLabels",
      "files.FluidFileBrowserStrings",
      "foundation.FluidConditionPhrases",
      // F8.70: F8.46 l'ha spostata in engine-foundation; in engine-transfer resta un typealias, che non ha una classe.
      "foundation.transfer.live.TransferNotificationPhrases",
      "health.FluidHealthLabels",
      "ink.FluidInkLabels",
      "map.FluidMapLabels",
      "media.FluidMediaLabels",
      "notify.FluidNotifyLabels",
      "revisions.FluidVersionLabels",
      "richtext.FluidRichTextLabels",
      "scan.FluidScanStrings",
      "security.FluidSecurityLabels",
      "sharein.FluidShareInLabels",
      "sync.SyncPhrases",
      "transcript.FluidTranscriptStrings",
      "ui.fluid.FluidAppearanceStrings",
      "ui.fluid.FluidBeforeAfterLabels",
      "ui.fluid.FluidCalendarLabels",
      "ui.fluid.FluidColorPickerStrings",
      "ui.fluid.FluidConnectionLabels",
      "ui.fluid.FluidContentStateStrings",
      "ui.fluid.FluidDataLabels",
      "ui.fluid.FluidDateTimeLabels",
      "ui.fluid.FluidDisclosureLabels",
      "ui.fluid.FluidDurationUnits",
      "ui.fluid.FluidFirstUseLabels",
      "ui.fluid.FluidImageViewerStrings",
      "ui.fluid.FluidLabels",
      "ui.fluid.FluidLiveTextStrings",
      "ui.fluid.FluidMarkdownStrings",
      "ui.fluid.FluidNotifyPageLabels",
      "ui.fluid.FluidPreviewGridLabels",
      "ui.fluid.FluidRecorderStrings",
      "ui.fluid.FluidRecordingQualityStrings",
      "ui.fluid.FluidRecurrenceLabels",
      "ui.fluid.FluidReorderStrings",
      "ui.fluid.FluidSpecialFieldLabels",
      "ui.fluid.FluidSyncStrings",
      "ui.fluid.FluidUpdateStrings",
      "ui.fluid.action.FluidActionLabels",
      "ui.fluid.activity.FluidActivityLabels",
      "ui.fluid.lab.FluidLabLabels",
      // F8.99 · Le parole del visore di storie.
      "ui.fluid.FluidStoriesLabels",
      "ui.fluid.share.FluidPrepareCopyLabels",
      "ui.fluid.share.FluidShareLabels",
      "ui.fluid.toolbar.FluidSelectionActionLabels",
      "ui.fluid.toolbar.FluidSelectionLabels",
      "ui.fluid.transfer.FluidTransferLabels",
      "ui.fluid.viewer.FluidGridPresetStrings",
      "ui.fluid.viewer.FluidImagePresetStrings",
      "ui.fluid.viewer.FluidMediaPresetStrings",
      "ui.fluid.viewer.FluidPagesPresetStrings",
      "ui.fluid.viewer.FluidTextPresetStrings",
      "ui.fluid.viewer.FluidUnknownPresetStrings",
      "ui.fluid.viewer.FluidViewerResumeStrings",
      "ui.fluid.viewer.FluidViewerStrings",
      "ui.fluid.viewer.FluidViewerWords",
      "vault.VaultLabels",
      "viewer.archive.FluidArchiveStrings",
      "viewer.data.FluidDataStrings",
      "viewer.ocr.FluidLiveTextStrings",
      "viewer.pdf.FluidPdfStrings",
      "widget.FluidQuickTileStrings",
      "widget.FluidWidgetShowcaseStrings",
      // F8.52, unito sotto F8.53: le parole della ricerca e le liste nuove dei visori.
      "ui.fluid.FluidSearchLabels",
      "ui.fluid.FluidFilterLabels",
      "search.FluidSearchLabels",
      "search.FluidPampaSearchLabels",
      "viewer.FluidViewerErrorStrings",
      "viewer.office.FluidOfficeStrings",
      "viewer.graphics.FluidGraphicsStrings",
      "viewer.scene.FluidSceneStrings",
      // R7-C1: le frasi della copia privata dei file lenti (F8.89), con le tre nuove degli errori della copia.
      "viewer.FluidViewerCopyStrings",
    )

    /** Le liste annidate che si raggiungono dalla lista che le contiene: hanno `english()`, il loro `of` non serve. */
    private val NoOwnOf = setOf(
      "ui.fluid.viewer.FluidGridPresetStrings", "ui.fluid.viewer.FluidImagePresetStrings",
      "ui.fluid.viewer.FluidMediaPresetStrings", "ui.fluid.viewer.FluidPagesPresetStrings",
      "ui.fluid.viewer.FluidTextPresetStrings", "ui.fluid.viewer.FluidUnknownPresetStrings",
      "ui.fluid.viewer.FluidViewerResumeStrings", "ui.fluid.viewer.FluidViewerStrings", "ui.fluid.FluidImageViewerStrings",
      "ui.fluid.share.FluidShareLabels",
    )

    /**
     * I campi uguali nelle due lingue, con il motivo: `Classe.campo` della lista che li contiene (anche quando è annidata in
     * un'altra, come `FluidShareLabels` dentro `FluidLabels.viewer`).
     */
    val Same: Map<String, String> = mapOf(
      "FluidPdfStrings.versionValue" to "«PDF 1.7» è uguale in inglese",
      "FluidPdfStrings.notEncrypted" to "«No» è uguale in inglese",
      "FluidPdfStrings.date" to "la data nella Locale del telefono: in Robolectric en-US è la stessa (F8p49PdfEnglishTest la prova con il telefono italiano)",
      "FluidActionLabels.percent" to "«42%» non ha parole",
      "FluidAriaStrings.idle" to "«Aria» è un nome",
      "FluidMemoryStrings.decline" to "«No» è uguale in inglese",
      "FluidAiSettingsStrings.orderChat" to "«Chat» è uguale in inglese",
      "FluidAiSettingsStrings.tierChat" to "«Chat» è uguale in inglese",
      "FluidAiSettingsStrings.tierRouter" to "«Router» è uguale in inglese",
      "FluidAiSettingsStrings.thinkingAuto" to "«Auto» è uguale in inglese",
      "FluidConnectorsLabels.addressPlaceholder" to "«https://…» è un indirizzo",
      "FluidNotifyLabels.percent" to "«42%» non ha parole",
      "FluidConnectionLabels.offline" to "«Offline» è uguale in inglese",
      "FluidDurationUnits.minutes" to "«min» è uguale in inglese",
      "FluidImageViewerStrings.zoomState" to "«Zoom 150%» è uguale in inglese",
      "FluidUpdateStrings.channelBeta" to "«Beta» è uguale in inglese",
      "FluidRecordingQualityStrings.standard" to "«Standard» è uguale in inglese",
      "FluidActivityLabels.timer" to "il tempo, senza parole",
      "FluidActivityLabels.offline" to "«Offline» è uguale in inglese",
      "FluidActivityLabels.percent" to "«42%» non ha parole",
      "FluidShareLabels.video" to "«Video» è uguale in inglese",
      "FluidShareLabels.audio" to "«Audio» è uguale in inglese",
      "FluidShareLabels.file" to "«File» è uguale in inglese",
      "FluidTransferLabels.perSecond" to "«/s» è un'unità",
      "FluidImageEditorStrings.auto" to "«Auto» è uguale in inglese",
      "FluidFeedbackLabels.screenshot" to "«Screenshot» è uguale in inglese",
      "FluidFeedbackLabels.rowApp" to "«App» è uguale in inglese",
      "FluidFeedbackLabels.rowEngine" to "«Fluid Engine» è un nome",
      "FluidFeedbackLabels.rowAndroid" to "«Android» è un nome",
      "FluidFeedbackLabels.whatsapp" to "«WhatsApp» è un nome",
      "FluidFileBrowserStrings.infoFile" to "«File» è uguale in inglese",
      "FluidHealthLabels.beatsPerMinute" to "«bpm» è un'unità",
      "FluidHealthLabels.kilograms" to "«kg» è un'unità",
      "FluidHealthLabels.minutes" to "«min» è un'unità",
      "FluidMediaLabels.video" to "«Video» è uguale in inglese",
      "FluidMediaLabels.ok" to "«OK» è uguale in inglese",
      "FluidMediaLabels.audio" to "«Audio» è uguale in inglese",
      "FluidRichTextLabels.link" to "«Link» è uguale in inglese",
      "FluidRichTextLabels.linkTitle" to "«Link» è uguale in inglese",
      "FluidScanStrings.auto" to "«Auto» è uguale in inglese",
      "FluidScanStrings.torch" to "«Flash» è uguale in inglese",
      "FluidScanStrings.ok" to "«OK» è uguale in inglese",
      "FluidViewerStrings.file" to "«File» è uguale in inglese (F8.49)",
      "FluidPagesPresetStrings.password" to "«Password» è uguale in inglese (F8.49)",
      "FluidPagesPresetStrings.zoom" to "«Zoom 50%» (F8.49)",
      "FluidGridPresetStrings.zoom" to "«Zoom 50%» (F8.49)",
      "FluidArchiveStrings.password" to "«Password» (F8.49)",
      "FluidArchiveStrings.audio" to "«Audio» (F8.49)",
      "FluidArchiveStrings.video" to "«Video» (F8.49)",
      "FluidArchiveStrings.file" to "«File» (F8.49)",
      "FluidArchiveStrings.decoder" to "il nome del decodificatore (F8.49)",
      "FluidDataStrings.cc" to "«Cc» (F8.49)",
      "FluidDataStrings.textSizeStep" to "«115%» (F8.49)",
      "FluidDataInfoStrings.no" to "«No» (F8.52)",
      "FluidDataInfoStrings.relativeResources" to "dichiarato uguale da F8.52",
      "FluidDataInfoStrings.remoteResources" to "dichiarato uguale da F8.52",
      "FluidDataContactStrings.fax" to "«Fax» (F8.52)",
      "FluidDataContactStrings.iphone" to "«iPhone» (F8.52)",
      "FluidDataContactStrings.video" to "«Video» (F8.52)",
      "FluidGraphicsStrings.colorBitmap" to "dichiarato uguale da F8.52",
      "FluidGraphicsStrings.iso" to "«ISO» (F8.52)",
      "FluidGraphicsFontStrings.no" to "«No» (F8.52)",
      "FluidGraphicsFontStrings.copyright" to "«Copyright» (F8.52)",
      "FluidGraphicsFontStrings.devanagari" to "nome di una scrittura (F8.52)",
      "FluidGraphicsFontStrings.kana" to "nome di una scrittura (F8.52)",
      "FluidGraphicsFontStrings.han" to "nome di una scrittura (F8.52)",
      "FluidGraphicsFontStrings.hangul" to "nome di una scrittura (F8.52)",
      "FluidOfficeStrings.slide" to "dichiarato uguale da F8.52",
      "FluidSelectionActionLabels.addToAlbumShort" to "«Album» è uguale nelle due lingue",
    )

    @JvmStatic
    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    fun parameters(): List<Array<Any>> = Classes.map { arrayOf<Any>(it) }
  }

  private val problems = mutableListOf<String>()
  private val untested = mutableListOf<String>()

  @Test
  fun `english completo campo per campo e of per le due lingue`() {
    val type = Class.forName(Root + name)
    val italian = type.getDeclaredConstructor().newInstance()
    val english = englishOf(type)
    compare("", italian, english, null)
    assertTrue("$name, rimasti uguali all'italiano o vuoti: $problems", problems.isEmpty())

    if (name !in NoOwnOf) {
      val language = Class.forName(Root + "foundation.FluidLanguage")
      val it = language.getField("Italian").get(null)
      val en = language.getField("English").get(null)
      assertTrue("$name: of(Italian) deve essere l'italiano di serie", of(type, it) == italian)
      assertTrue("$name: of(English) deve essere english()", of(type, en) == english)
    }
    if (untested.isNotEmpty()) println("F8p53WordsEnglishTest $name, lambda non provate: $untested")
  }

  private fun companion(type: Class<*>): Any? = runCatching { type.getField("Companion").get(null) }.getOrNull()

  private fun englishOf(type: Class<*>): Any {
    runCatching { type.getMethod("english") }.getOrNull()?.takeIf { Modifier.isStatic(it.modifiers) }?.let { return it.invoke(null) }
    val companion = companion(type) ?: error("$name non ha english(): niente companion")
    val method = runCatching { companion.javaClass.getMethod("english") }.getOrNull() ?: error("$name non ha english()")
    return method.invoke(companion)
  }

  /** `of(lingua)`: statico, nel companion, o un'estensione del companion nel file della classe (`FluidDataStrings`). */
  private fun of(type: Class<*>, language: Any): Any {
    val languageType = language.javaClass
    runCatching { type.getMethod("of", languageType) }.getOrNull()?.takeIf { Modifier.isStatic(it.modifiers) }
      ?.let { return it.invoke(null, language) }
    val companion = companion(type)
    if (companion != null) {
      runCatching { companion.javaClass.getMethod("of", languageType) }.getOrNull()?.let { return it.invoke(companion, language) }
      val extension = runCatching {
        Class.forName(type.`package`!!.name + ".FluidDataLanguageKt").getMethod("of", companion.javaClass, languageType)
      }.getOrNull()
      if (extension != null) return extension.invoke(null, companion, language)
    }
    error("$name non ha of(lingua)")
  }

  private fun fields(type: Class<*>): List<Field> = type.declaredFields
    .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic && '$' !in it.name }
    .onEach { it.isAccessible = true }

  private fun compare(path: String, it: Any?, en: Any?, field: Field?) {
    when {
      it is String && en is String -> {
        if (en.isBlank() && it.isNotBlank()) problems += "$path vuoto"
        else if (it == en && words(it) && key(path) !in Same) problems += "$path = «$it»"
      }
      it is List<*> && en is List<*> -> {
        if (it.size != en.size) problems += "$path: ${it.size} voci contro ${en.size}"
        it.zip(en).forEachIndexed { i, (a, b) -> compare("$path[$i]", a, b, null) }
      }
      it is Function<*> && en is Function<*> -> compareFunctions(path, it, en, field)
      it != null && en != null && it.javaClass == en.javaClass && it.javaClass.name.startsWith(Root) && !it.javaClass.isEnum -> {
        val type = it.javaClass
        if (type.isAnnotationPresent(Metadata::class.java)) {
          val at = if (path.isEmpty()) type.simpleName else "$path>${type.simpleName}"
          fields(type).forEach { f -> compare("$at.${f.name}", f.get(it), f.get(en), f) }
        }
      }
      else -> Unit
    }
  }

  /** Vero se [text] ha parole: lettere fuori dai segnaposto (`%1$s`, `%d`, `%,d`). */
  private fun words(text: String): Boolean = text.replace(Placeholder, "").any(Char::isLetter)

  private val Placeholder = Regex("""%(\d+\$)?[-#+ 0,(]*\d*(\.\d+)?[a-zA-Z%]""")

  /** La chiave di [Same]: `Classe.campo` dell'ultima lista attraversata, senza gli indici delle liste. */
  private fun key(path: String): String = path.substringAfterLast('>').substringBefore('[')

  private fun lower(type: Type): Type = if (type is WildcardType) (type.lowerBounds.firstOrNull() ?: type.upperBounds.first()) else type

  private fun sample(type: Type, italian: Boolean): Any? = when ((lower(type) as? Class<*>)?.name) {
    "java.lang.Integer" -> 3
    "java.lang.Long" -> 3L
    "java.lang.String" -> "3"
    "java.lang.Double" -> 2.5
    "java.lang.Float" -> 2.5f
    "java.lang.Boolean" -> true
    "java.util.Locale" -> if (italian) Locale.ITALIAN else Locale.ENGLISH
    else -> Unsupported
  }

  private object Unsupported

  private fun compareFunctions(path: String, it: Function<*>, en: Function<*>, field: Field?) {
    val generic = field?.genericType as? ParameterizedType
    if (generic == null) { untested += path; return }
    val argumentTypes = generic.actualTypeArguments.dropLast(1)
    val itArgs = argumentTypes.map { sample(it, italian = true) }
    val enArgs = argumentTypes.map { sample(it, italian = false) }
    if (itArgs.any { it === Unsupported }) { untested += path; return }
    val italianText = runCatching { call(it, itArgs) }
    val englishText = runCatching { call(en, enArgs) }
    if (italianText.isFailure || englishText.isFailure) {
      problems += "$path non si chiama: ${(italianText.exceptionOrNull() ?: englishText.exceptionOrNull())}"
      return
    }
    compare(path, italianText.getOrNull(), englishText.getOrNull(), null)
  }

  /** Chiama una lambda attraverso la sua interfaccia (le lambda compilate sono classi nascoste: niente riflessione). */
  @Suppress("UNCHECKED_CAST")
  private fun call(f: Function<*>, args: List<Any?>): Any? = when (args.size) {
    0 -> (f as () -> Any?)()
    1 -> (f as (Any?) -> Any?)(args[0])
    2 -> (f as (Any?, Any?) -> Any?)(args[0], args[1])
    3 -> (f as (Any?, Any?, Any?) -> Any?)(args[0], args[1], args[2])
    4 -> (f as (Any?, Any?, Any?, Any?) -> Any?)(args[0], args[1], args[2], args[3])
    else -> error("lambda con ${args.size} argomenti")
  }
}
