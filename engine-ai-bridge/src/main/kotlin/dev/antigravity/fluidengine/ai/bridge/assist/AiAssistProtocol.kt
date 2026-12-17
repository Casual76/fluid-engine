package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.util.IllformedLocaleException
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Il formato dell'assistenza (protocollo 3 del ponte), Kotlin puro: tutto cio' che passa fra l'app e PampAI. Come il
 * ponte dei tool: `ContentProvider.call(metodo, null, Bundle("json" → testo))`, risposta `Bundle("json" → testo)`; in
 * piu' due `IBinder` nei `Bundle` ([KeyCallback], il canale di ritorno dell'app, e [KeyToken], il gettone dell'ospite).
 * Chi legge e' tollerante (campi sconosciuti ignorati, un campo mancante prende il suo valore di serie).
 *
 * **F9.13 · il protocollo 4** = il 3 + la capacita' [CAP_FILES] (file, chat tenuta, apertura in PampAI), col blocco
 * `files` di versione [AiAssistFileCapabilities.Version]. Il cliente chiede `[4, 3]`; l'ospite risponde col numero piu'
 * alto in comune, e a chi chiede solo la 3 risponde 3. **Il ponte non manda mai file a un ospite che non parla la 4**.
 *
 * **F8.63 · il protocollo 5** (K-05) = la capacita' [CAP_HISTORY]: il campo `history` per domanda (`none`: niente resta;
 * `full`: una chat di testo dell'app), le chat di testo senza file, il testo del campo col sì di quella domanda e gli
 * strumenti di scrittura della tastiera (K-02: `clarify`, `custom` con l'istruzione, `translate`). Il cliente chiede
 * `[5, 4, 3]`; un ospite di prima risponde 4 o 3 e **non riceve niente** che porti `history`. Seconda cintura: nel 5 il
 * testo della domanda sta in `task.input`, non in `task.text`, cosi' un ospite di prima (che ignora i campi che non
 * conosce) non trova il testo e rifiuta la domanda senza farla e senza salvarla. Il 5 non chiede i file: un ospite puo'
 * parlarlo anche senza [CAP_FILES].
 *
 * **F8.64 · la dettatura** (K-01) = la capacita' [CAP_DICTATE] dentro il 5, col blocco `dictate` di versione
 * [AiAssistDictationCapabilities.Version]: i metodi [METHOD_DICTATE], [METHOD_DICTATE_STATUS], [METHOD_DICTATE_CANCEL]
 * (il formato: `AiAssistDictationProtocol`). Un ospite la offre solo col 5; senza, il cliente non crea l'indirizzo
 * dell'audio e non manda niente.
 *
 * **R38 · P-31a · la tabella delle capacita'** ([AiAssistFeature], [AiAssistFeatures]): **il protocollo resta il 5**, e
 * ogni aggiunta e' una capacita' negoziata col suo blocco `{"version": n}`, come `assist_dictate`. L'ospite la offre solo
 * col 5 e `assist_history` (i pezzi dell'ospite, `AiAssistHostPart`); il cliente la usa solo se ne conosce la versione.
 * Un ospite di prima non la offre (il cliente non manda niente di nuovo), un cliente di prima non la chiede (l'ospite non
 * aggiunge niente alla risposta). [METHOD_RESULT_RELEASE] non ha una capacita' sua: esiste quando ne e' concordata
 * almeno una che porta risultati ([AiAssistFeature.results], rilievo R-13).
 */
internal object AiAssistProtocol {
  /** Il protocollo delle domande di testo (F9.1). */
  const val PROTOCOL = 3

  /** F9.13: il protocollo dei file e delle chat. */
  const val PROTOCOL_FILES = 4

  /** F8.63 (K-05): il protocollo di `history`, delle chat di testo e degli strumenti della tastiera. */
  const val PROTOCOL_HISTORY = 5
  const val CAP_ASSIST = "assist"
  const val CAP_STREAM = "assist_stream"
  const val CAP_IMPORT = "assist_import"

  /** F9.13: file, chat tenuta, apertura in PampAI. Solo con la 4 (o piu'). */
  const val CAP_FILES = "assist_files"

  /** F8.63 (K-05): `history`, chat di testo, testo del campo, strumenti della tastiera. Solo col 5. */
  const val CAP_HISTORY = "assist_history"

  /** F8.64 (K-01): la dettatura (`dictate`, `dictate_status`, `dictate_cancel`). Solo col 5. */
  const val CAP_DICTATE = "assist_dictate"

  /** R38 · P-39: la dettatura a pezzi col nano (`dictate_session_*`, separata da `dictate` v1). Solo col 5. */
  const val CAP_DICTATE_CHUNKS = "assist_dictate_chunks"
  const val CAP_TRANSCRIBE = "assist_transcribe"
  const val CAP_CORRECT = "assist_correct"

  /** R38 · P-32: la modifica delle foto (`image_edit`, `image_edit_status`, `image_edit_cancel`, `image_edit_release`). */
  const val CAP_IMAGE_EDIT = "assist_image_edit"

  /** R38 · P-35: le immagini nelle risposte per la tastiera (`images` event, `images_fetch`, `edit_started`). */
  const val CAP_IMAGES = "assist_images"

  /** R38 · P-35 (H3): la ricerca web di testo per la tastiera (`tools = keyboard`). */
  const val CAP_WEB = "assist_web"

  /**
   * F8.123 (M-15): l'ospite capisce il campo `untrusted` (le domande non fidate) e l'evento `confirm`. In ogni protocollo
   * (3, 4, 5): l'ospite lo offre a chi lo chiede. Senza, il cliente non manda una domanda non fidata.
   */
  const val CAP_UNTRUSTED = "assist_untrusted"

  /**
   * F8.123b · La versione del contratto delle domande non fidate (`AiAssistExecutor.untrustedContract`): l'ospite offre
   * [CAP_UNTRUSTED] solo con un esecutore che dichiara almeno questa.
   */
  const val UNTRUSTED_CONTRACT = AiAssistExecutor.UNTRUSTED_CONTRACT
  val CAPABILITIES: Set<String> = setOf(CAP_ASSIST, CAP_STREAM)

  /** Le capacita' della 4 (col blocco dei file). */
  val CAPABILITIES_FILES: Set<String> = CAPABILITIES + CAP_FILES

  /** F8.63: tutte le capacita' che questo engine sa chiedere. F8.64: anche la dettatura. F8.123: le domande non fidate. */
  val CAPABILITIES_ALL: Set<String> = CAPABILITIES_FILES + CAP_HISTORY + CAP_DICTATE + CAP_UNTRUSTED + CAP_IMPORT

  /** Il meta-data sul `<provider>` dell'ospite, col protocollo come valore. */
  const val META_ASSIST_HOST = "dev.antigravity.fluidengine.ai.ASSIST_HOST"

  /** Il suffisso dell'autorita': `<pacchetto>.ai.assist`. */
  const val AUTHORITY_SUFFIX = ".ai.assist"

  /** F9.13: il suffisso dell'autorita' del provider dei file nell'app: `<pacchetto>.ai.attach`. */
  const val ATTACH_AUTHORITY_SUFFIX = ".ai.attach"

  const val METHOD_NEGOTIATE = "negotiate"
  const val METHOD_SCOPE = "assist_scope"
  const val METHOD_ASK = "assist_ask"
  const val METHOD_POLL = "assist_poll"
  const val METHOD_CANCEL = "assist_cancel"

  /** F9.13: una chat dei file, vista dall'app proprietaria. */
  const val METHOD_CHAT = "assist_chat"

  /** F8.148: importa i turni di un filo gia' esistente. */
  const val METHOD_IMPORT = "assist_import"

  /** F8.64 (K-01): una dettatura, a registrazione finita (col canale di ritorno, come `assist_ask`). */
  const val METHOD_DICTATE = "dictate"

  /** F8.64: lo stato di una dettatura dal suo identificativo, per riagganciarsi. */
  const val METHOD_DICTATE_STATUS = "dictate_status"

  /** F8.64: l'annullamento di una dettatura, anche prima che PampAI l'abbia presa. */
  const val METHOD_DICTATE_CANCEL = "dictate_cancel"

  /**
   * R38 · P-31a: `{"ids": [...]}` toglie il permesso e cancella i risultati dell'app (`<pampai>.ai.result`). Si puo'
   * ripetere. Solo con una capacita' concordata che porta risultati ([Agreement.results]).
   */
  const val METHOD_RESULT_RELEASE = "result_release"

  const val KEY_JSON = "json"
  const val KEY_CALLBACK = "callback"
  const val KEY_TOKEN = "token"

  /** La transazione a senso unico del canale di ritorno, e il segno che la apre. */
  const val CODE_EVENTS = 1
  const val CALLBACK_MAGIC = 0x46_39_31_00 // "F91"

  const val TYPE_STATUS = "status"
  const val TYPE_TEXT = "text"
  const val TYPE_RECEIPT = "receipt"
  const val TYPE_DONE = "done"
  const val TYPE_FAILED = "failed"

  /** F9.13: il file ricevuto e salvato (`received`), o dato al modello in questa domanda (`used`). */
  const val TYPE_ATTACHMENT = "attachment"
  const val ATTACHMENT_RECEIVED = "received"
  const val ATTACHMENT_USED = "used"

  /** F8.64: un passo della dettatura (`state`: `accepted`, `receiving`, `transcribing`, `cleaning`). */
  const val TYPE_PHASE = "phase"

  /** F8.64: il testo grezzo della dettatura, prima della pulizia (`text`). */
  const val TYPE_RAW = "raw"

  /** F8.64: l'audio ricevuto e controllato (`received`, coi `bytes`), poi cancellato da PampAI (`deleted`). */
  const val TYPE_AUDIO = "audio"
  const val AUDIO_RECEIVED = "received"
  const val AUDIO_DELETED = "deleted"

  /**
   * F8.123 (P-02 d): PampAI aspetta il sì dell'utente per uno strumento (`state`: `waiting`), o ha smesso di aspettarlo
   * (`done`). Nell'attesa il tempo massimo della domanda e' fermo.
   */
  const val TYPE_CONFIRM = "confirm"
  const val CONFIRM_WAITING = "waiting"
  const val CONFIRM_DONE = "done"

  /** R38 · P-35 § 2: l'evento `images` con le miniature P-31a (senza byte). */
  const val TYPE_IMAGES = "images"

  /** R38 · P-35 § 6: l'evento `edit_started` che annuncia l'avvio asincrono di una modifica. */
  const val TYPE_EDIT_STARTED = "edit_started"

  val json: Json = Json { ignoreUnknownKeys = true; isLenient = false }

  fun parse(text: String?): JsonObject? = text?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }

  // ── negoziazione ──────────────────────────────────────────────────────────────────────────────────────────

  /**
   * F8.63: il cliente chiede `[5, 4, 3]` e le quattro capacita'. R38 · P-31a: e quelle della tabella che conosce
   * ([features], di serie [AiAssistFeatures.Known]).
   */
  fun negotiationRequest(features: Collection<AiAssistFeature> = AiAssistFeatures.Known): JsonObject = buildJsonObject {
    put("versions", buildJsonArray { add(JsonPrimitive(PROTOCOL_HISTORY)); add(JsonPrimitive(PROTOCOL_FILES)); add(JsonPrimitive(PROTOCOL)) })
    put("capabilities", buildJsonArray { (CAPABILITIES_ALL + features.map { it.capability }).forEach { add(JsonPrimitive(it)) } })
  }

  /** Un cliente di F9.13: chiede `[4, 3]` e le tre capacita'. Per le prove della compatibilita'. */
  fun negotiationRequestV4(): JsonObject = buildJsonObject {
    put("versions", buildJsonArray { add(JsonPrimitive(PROTOCOL_FILES)); add(JsonPrimitive(PROTOCOL)) })
    put("capabilities", buildJsonArray { CAPABILITIES_FILES.forEach { add(JsonPrimitive(it)) } })
  }

  /** Un cliente di F9.1: chiede solo la 3. Per le prove della compatibilita'. */
  fun negotiationRequestV3(): JsonObject = buildJsonObject {
    put("versions", buildJsonArray { add(JsonPrimitive(PROTOCOL)) })
    put("capabilities", buildJsonArray { CAPABILITIES.forEach { add(JsonPrimitive(it)) } })
  }

  /**
   * La risposta dell'ospite: il numero piu' alto in comune fra quelli che sa ([files]: parla la 4) e quelli che il
   * cliente chiede, altrimenti l'errore di sempre. Con la 4 e `assist_files` c'e' anche `files.version`, cosi' il
   * cliente sa prima di creare un indirizzo se il blocco dei file e' di una versione che conosce.
   *
   * F8.63: con [history] l'ospite parla anche il 5 e offre [CAP_HISTORY]; con il 5 offre [CAP_FILES] solo se ha i file.
   * F8.64: con [dictation] (e il 5) offre anche [CAP_DICTATE], col blocco `dictate.version`.
   */
  fun negotiate(
    request: JsonObject?,
    files: Boolean = false,
    history: Boolean = false,
    dictation: Boolean = false,
    /** F8.123b: l'esecutore applica il contratto delle domande non fidate ([UNTRUSTED_CONTRACT]). */
    untrusted: Boolean = false,
  ): JsonObject = negotiate(request, files, history, dictation, untrusted, imports = false)

  fun negotiate(
    request: JsonObject?,
    files: Boolean,
    history: Boolean,
    dictation: Boolean,
    untrusted: Boolean,
    imports: Boolean,
  ): JsonObject = negotiate(request, files, history, dictation, untrusted, imports, features = emptyList())

  /**
   * R38 · P-31a: come la forma di prima, e in piu' le capacita' della tabella che l'ospite sa ([features]): offerte solo
   * col 5 e [history], ognuna col suo blocco `{"version": n}` se il cliente l'ha chiesta. Senza capacita' nuove, la
   * risposta e' quella di prima byte per byte.
   */
  fun negotiate(
    request: JsonObject?,
    files: Boolean,
    history: Boolean,
    dictation: Boolean,
    untrusted: Boolean,
    imports: Boolean,
    features: Collection<AiAssistFeature>,
  ): JsonObject = buildJsonObject {
    val versions = (request?.get("versions") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }
    val mine = buildList {
      if (history) add(PROTOCOL_HISTORY)
      if (files) add(PROTOCOL_FILES)
      add(PROTOCOL)
    }
    val version = mine.firstOrNull { it in versions }
    if (version == null) {
      put("error", "no common protocol")
    } else {
      put("protocol", version)
      val requested = (request?.get("capabilities") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }.toSet()
      val offered = buildSet {
        addAll(CAPABILITIES)
        // F8.123: le domande non fidate valgono in ogni protocollo. F8.123b: solo se l'esecutore applica il contratto.
        if (untrusted) add(CAP_UNTRUSTED)
        if (imports) add(CAP_IMPORT)
        if (files && version >= PROTOCOL_FILES) add(CAP_FILES)
        if (history && version >= PROTOCOL_HISTORY) add(CAP_HISTORY)
        if (history && dictation && version >= PROTOCOL_HISTORY) add(CAP_DICTATE)
        // R38 · P-31a: la tabella delle capacita' nuove, solo col 5 e `assist_history`.
        if (history && version >= PROTOCOL_HISTORY && CAP_HISTORY in requested) features.forEach { add(it.capability) }
      }
      val agreed = offered.intersect(requested)
      put("capabilities", buildJsonArray { agreed.forEach { add(JsonPrimitive(it)) } })
      if (CAP_FILES in agreed) put("files", buildJsonObject { put("version", AiAssistFileCapabilities.Version) })
      if (CAP_DICTATE in agreed) put("dictate", buildJsonObject { put("version", AiAssistDictationCapabilities.Version) })
      if (CAP_IMPORT in agreed) put("import", buildJsonObject { put("version", AiAssistImportProtocol.Version) })
      features.filter { it.capability in agreed }.forEach { f -> put(f.block, buildJsonObject { put("version", f.version) }) }
    }
  }

  /**
   * Cosa si e' concordato: il protocollo, le capacita' e la versione del blocco dei file (null se non c'e'). F8.64: e
   * quella del blocco della dettatura ([dictateVersion]).
   */
  data class Agreement(
    val protocol: Int,
    val capabilities: Set<String>,
    val filesVersion: Int?,
    val dictateVersion: Int? = null,
    /** R38 · P-31a: le capacita' della tabella concordate **con una versione che il cliente conosce** (nome → versione). */
    val features: Map<String, Int> = emptyMap(),
    /** R38 · P-31a: di quelle, le capacita' che portano risultati ([AiAssistFeature.results]). */
    val resultFeatures: Set<String> = emptySet(),
  ) {
    /** R38 · P-31a: [feature] si puo' usare: il 5 con `assist_history`, la capacita' concordata, il blocco conosciuto. */
    fun has(feature: AiAssistFeature): Boolean = history && feature.capability in features

    /** R38 · P-31a: c'e' almeno una capacita' concordata che porta risultati: si puo' mandare `result_release` (R-13). */
    val results: Boolean
      get() = history && features.keys.any { it in resultFeatures }

    /** Si possono mandare file e chat: la 4, `assist_files` e una `files.version` conosciuta (§ 3). */
    val files: Boolean
      get() = protocol >= PROTOCOL_FILES && CAP_FILES in capabilities && filesVersion != null && filesVersion in AiAssistFileCapabilities.KnownVersions

    /** La 4 con `assist_files`, ma un blocco di una versione che questo engine non conosce. */
    val filesVersionUnknown: Boolean
      get() = protocol >= PROTOCOL_FILES && CAP_FILES in capabilities && (filesVersion == null || filesVersion !in AiAssistFileCapabilities.KnownVersions)

    /** F8.63 (K-05): si puo' mandare una domanda con `history`: il 5 e `assist_history`. */
    val history: Boolean
      get() = protocol >= PROTOCOL_HISTORY && CAP_HISTORY in capabilities

    /**
     * F8.64 (K-01): si puo' mandare una dettatura: il 5 con `assist_history`, `assist_dictate` e una `dictate.version`
     * conosciuta. Senza, l'app non crea l'indirizzo dell'audio.
     */
    val dictate: Boolean
      get() = history && CAP_DICTATE in capabilities && dictateVersion != null && dictateVersion in AiAssistDictationCapabilities.KnownVersions

    /** F8.123 (M-15): si puo' mandare una domanda non fidata (`assist_untrusted`). */
    val untrusted: Boolean
      get() = CAP_UNTRUSTED in capabilities

    /** Il numero da mettere nelle richieste che seguono (`assist_scope`): il piu' alto che si puo' usare. */
    val usable: Int
      get() = when {
        history -> PROTOCOL_HISTORY
        files -> PROTOCOL_FILES
        else -> PROTOCOL
      }
  }

  /**
   * Il cliente legge la negoziazione: null se l'ospite non parla l'assistenza (la 3, la 4 o il 5 con `assist`). R38 ·
   * P-31a: delle capacita' della tabella ([features]) tiene solo quelle concordate col blocco di una versione conosciuta;
   * una versione sconosciuta vale come capacita' assente.
   */
  fun agreement(response: JsonObject?, features: Collection<AiAssistFeature> = AiAssistFeatures.Known): Agreement? {
    if (response == null || response["error"] != null) return null
    val protocol = response["protocol"].long()?.toInt() ?: return null
    if (protocol != PROTOCOL && protocol != PROTOCOL_FILES && protocol != PROTOCOL_HISTORY) return null
    val caps = (response["capabilities"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }.toSet()
    if (CAP_ASSIST !in caps) return null
    val filesVersion = (response["files"] as? JsonObject)?.get("version").long()?.toInt()
    val dictateVersion = (response["dictate"] as? JsonObject)?.get("version").long()?.toInt()
    val agreed = features.filter { f -> f.capability in caps }.mapNotNull { f ->
      val v = (response[f.block] as? JsonObject)?.get("version").long()?.toInt()
      if (v != null && v in f.knownVersions) f to v else null
    }
    return Agreement(
      protocol, caps, filesVersion, dictateVersion,
      features = agreed.associate { (f, v) -> f.capability to v },
      resultFeatures = agreed.filter { it.first.results }.mapTo(HashSet()) { it.first.capability },
    )
  }

  /** Il cliente legge la negoziazione: l'ospite parla l'assistenza? */
  fun agreed(response: JsonObject?): Boolean = agreement(response) != null

  // ── assist_scope ──────────────────────────────────────────────────────────────────────────────────────────

  fun scopeRequest(protocol: Int = PROTOCOL): JsonObject = buildJsonObject { put("protocol", protocol) }

  fun scopeResponse(
    tasks: Set<String>,
    tools: Boolean,
    page: Boolean,
    consent: AiAssistConsentState,
    ready: Boolean,
    reason: String?,
    app: AiAssistConsentState = AiAssistConsentState.Allowed,
    protocol: Int = PROTOCOL,
    files: AiAssistFileCapabilities? = null,
    history: Boolean = false,
    chats: Boolean = false,
    dictation: AiAssistDictationCapabilities? = null,
  ): JsonObject = buildJsonObject {
    put("protocol", protocol)
    put("tasks", buildJsonArray { tasks.sorted().forEach { add(JsonPrimitive(it)) } })
    put("tools", tools)
    put("page", page)
    put("consent", consentId(consent))
    put("ready", ready)
    reason?.let { put("reason", it) }
    // F9.1b: il sì per usare PampAI da quest'app. Un ospite di F9.1 non lo manda: vale «gia' detto sì».
    put("app", consentId(app))
    // F9.13: il blocco dei file, solo con la 4 e l'ambito `file`.
    files?.let { put("files", filesJson(it)) }
    // F8.63: il 5 (history) e, con l'ambito `chat`, le chat di testo.
    if (history) put("history", true)
    if (chats) put("chats", true)
    // F8.64: la dettatura, col 5 e l'ambito `dictate`.
    dictation?.let { put("dictate", AiAssistDictationProtocol.capabilitiesJson(it)) }
  }

  /** Il blocco `files` (§ 4.2). */
  fun filesJson(caps: AiAssistFileCapabilities): JsonObject = buildJsonObject {
    put("version", caps.version)
    put("consent", consentId(caps.consent))
    put("open", caps.open)
    put("keepDays", caps.keepDays)
    put("routed", caps.routed)
    caps.cost?.let { put("cost", it) }
    put("original", buildJsonObject {
      put("maxBytes", caps.original.maxBytes)
      put("types", buildJsonArray {
        caps.original.types.forEach { t -> add(buildJsonObject { put("mime", t.mime); t.pages?.let { put("pages", it) } }) }
      })
    })
    put("text", buildJsonObject {
      put("maxBytes", caps.text.maxBytes)
      put("chars", caps.text.chars)
      put("pages", caps.text.pages)
    })
  }

  /** Il blocco `files` letto dall'app; null se non c'e' o non si capisce. I numeri si tengono nei loro limiti. */
  fun filesOf(json: JsonObject?): AiAssistFileCapabilities? {
    json ?: return null
    val version = json["version"].long()?.toInt() ?: return null
    val original = json["original"] as? JsonObject
    val text = json["text"] as? JsonObject
    return AiAssistFileCapabilities(
      version = version,
      consent = consentOf(json["consent"].str()),
      open = json["open"].bool() ?: false,
      keepDays = json["keepDays"].long()?.toInt()?.coerceIn(0, 3_650) ?: AiAssistFileCapabilities.DefaultKeepDays,
      routed = json["routed"].bool() ?: false,
      cost = json["cost"].str()?.takeIf { it in AiAssistFileCapabilities.Costs },
      original = AiAssistFileCapabilities.Original(
        maxBytes = original?.get("maxBytes").long()?.coerceAtLeast(0L) ?: 0L,
        types = (original?.get("types") as? JsonArray).orEmpty().mapNotNull { e ->
          val o = e as? JsonObject ?: return@mapNotNull null
          val mime = o["mime"].str()?.take(120) ?: return@mapNotNull null
          AiAssistFileCapabilities.OriginalType(mime, o["pages"].long()?.toInt()?.coerceAtLeast(1))
        },
      ),
      text = AiAssistFileCapabilities.Text(
        maxBytes = text?.get("maxBytes").long()?.coerceAtLeast(0L) ?: 0L,
        chars = text?.get("chars").long()?.toInt()?.coerceAtLeast(0) ?: 0,
        pages = text?.get("pages").long()?.toInt()?.coerceAtLeast(1) ?: 1,
      ),
    )
  }

  fun statusOf(response: JsonObject?, hostPackage: String?, agreement: Agreement? = null, features: Collection<AiAssistFeature> = AiAssistFeatures.Known): AiAssistStatus {
    response ?: return AiAssistStatus(false, error = AiAssistError(AiAssistError.Failed), hostPackage = hostPackage, protocol = agreement?.protocol)
    errorOf(response)?.let { return AiAssistStatus(false, error = it, hostPackage = hostPackage, protocol = agreement?.protocol) }
    val ready = response["ready"].bool() ?: false
    val reason = response["reason"].str()
    val filesBlock = response["files"] as? JsonObject
    val files = filesOf(filesBlock)?.takeIf { agreement?.files == true && it.version in AiAssistFileCapabilities.KnownVersions }
    return AiAssistStatus(
      ready = ready,
      tasks = (response["tasks"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }.toSet(),
      tools = response["tools"].bool() ?: false,
      page = response["page"].bool() ?: false,
      pageConsent = consentOf(response["consent"].str()),
      error = if (ready) null else AiAssistError(AiAssistError.NotReady, reason = reason),
      hostPackage = hostPackage,
      appConsent = response["app"].str()?.let { consentOf(it) } ?: AiAssistConsentState.Allowed,
      protocol = agreement?.protocol,
      files = files,
      filesVersionUnknown = agreement?.filesVersionUnknown == true ||
        (filesBlock != null && agreement?.files == true && files == null),
      history = agreement?.history == true && response["history"].bool() == true,
      chats = agreement?.history == true && response["chats"].bool() == true,
      dictation = if (agreement?.dictate == true) AiAssistDictationProtocol.capabilitiesOf(response["dictate"] as? JsonObject) else null,
      blocks = blocksOf(response, agreement, features),
    )
  }

  /**
   * R38 · P-31a · I blocchi delle capacita' della tabella in `assist_scope`: solo quelle concordate ([Agreement.has]), col
   * blocco di una versione conosciuta. Un blocco storto si scarta.
   */
  fun blocksOf(response: JsonObject, agreement: Agreement?, features: Collection<AiAssistFeature>): Map<String, AiAssistCapabilityBlock> {
    agreement ?: return emptyMap()
    return features.filter { agreement.has(it) }.mapNotNull { f ->
      val block = response[f.block] as? JsonObject ?: return@mapNotNull null
      val version = block["version"].long()?.toInt()?.takeIf { it in f.knownVersions } ?: return@mapNotNull null
      f.block to AiAssistCapabilityBlock(f.block, version, block["ready"].bool() ?: false, block["reason"].str()?.take(MaxReasonChars), block)
    }.toMap()
  }

  // ── assist_ask ────────────────────────────────────────────────────────────────────────────────────────────

  /**
   * La domanda sul filo. Una domanda di testo resta com'era nella 3 (gli stessi cinque campi); una con una chat o un
   * file (F9.13) e' della 4, con [sendId] (l'id dell'invio), `chat` e `files` (una forma, col suo [uri]). Una con
   * `history` (F8.63) e' del 5 ([askRequestV5]).
   */
  fun askRequest(request: AiAssistRequest, sendId: String? = null, uri: String? = null): JsonObject {
    if (request.v5) return askRequestV5(request, sendId)
    return askRequestV34(request, sendId, uri)
  }

  /**
   * F8.63 · La domanda del 5: `protocol`, `sendId` (se c'e'), `task` col testo in **`input`** (non `text`: un ospite di
   * prima non la legge), lo stile, l'istruzione, le lingue del testo, `tools: none`, la lingua dell'interfaccia (`lang`),
   * il tempo, `history`, la chat (solo con `full`) e il campo col suo sì (`field.yes = "question"`). Niente pagina e
   * niente file: nel 5 le chat sono di testo.
   */
  fun askRequestV5(request: AiAssistRequest, sendId: String?): JsonObject = buildJsonObject {
    put("protocol", PROTOCOL_HISTORY)
    sendId?.let { put("sendId", it) }
    put("task", buildJsonObject {
      put("kind", request.task.kind)
      put("input", request.task.text)
      request.task.style?.let { put("style", it) }
      request.task.instruction?.let { put("instruction", it) }
      request.task.textLanguage?.let { put("textLang", it) }
      request.task.targetLanguage?.let { put("targetLang", it) }
    })
    put("tools", if (request.tools !in AiAssistRequest.ClientTools) request.tools else AiAssistRequest.ToolsNone)
    put("lang", request.language)
    put("timeoutMillis", request.timeoutMillis)
    // V2-10: quando la domanda porta `images` (P-35) scriviamo `origin` esplicitamente sul filo, cosi' una richiesta
    // nata da un tocco passa come `foreground` e una senza il campo conta `background`.
    if (request.origin == AiAssistOrigin.Background || request.images != null) put("origin", request.origin)
    request.history?.let { put("history", it) }
    when (val chat = request.chat) {
      AiAssistChat.New -> put("chat", buildJsonObject { put("new", true) })
      is AiAssistChat.Existing -> put("chat", buildJsonObject { put("id", chat.chatId) })
      null -> Unit
    }
    request.field?.let { field -> put("field", buildJsonObject { put("text", field.text); put("yes", FIELD_YES) }) }
    request.images?.let { put("images", AiAssistImagesWire.askImagesJson(it)) }
    request.web?.let { put("web", AiAssistImagesWire.askWebJson(it)) }
    if (request.untrusted) put("untrusted", true)
  }

  /** F8.63: il sì del campo, per questa domanda e basta. */
  const val FIELD_YES = "question"

  private fun askRequestV34(request: AiAssistRequest, sendId: String?, uri: String?): JsonObject = buildJsonObject {
    val v4 = request.chat != null || request.file != null
    put("protocol", if (v4) PROTOCOL_FILES else PROTOCOL)
    if (v4 && sendId != null) put("sendId", sendId)
    put("task", buildJsonObject {
      put("kind", request.task.kind)
      put("text", request.task.text)
      request.task.style?.let { put("style", it) }
    })
    request.page?.let { put("page", pageJson(it)) }
    put("tools", if (v4) AiAssistRequest.ToolsNone else request.tools)
    put("lang", request.language)
    put("timeoutMillis", request.timeoutMillis)
    if (request.origin == AiAssistOrigin.Background) put("origin", request.origin)
    when (val chat = request.chat) {
      AiAssistChat.New -> put("chat", buildJsonObject { put("new", true) })
      is AiAssistChat.Existing -> put("chat", buildJsonObject { put("id", chat.chatId) })
      null -> Unit
    }
    request.file?.let { file ->
      put("files", buildJsonArray {
        add(buildJsonObject {
          put("name", file.name)
          put("type", file.type)
          file.pages?.let { put("pages", rangeJson(it)) }
          put("forms", buildJsonArray {
            add(buildJsonObject {
              put("as", file.form)
              uri?.let { put("uri", it) }
              put("mime", file.mime)
              val size = file.source.size
              if (size != null) put("size", size) else put("size", JsonNull)
            })
          })
        })
      })
    }
    // F8.123: solo se vero, cosi' la domanda di sempre resta identica sul filo.
    if (request.untrusted) put("untrusted", true)
  }

  fun rangeJson(range: AiAssistPageRange): JsonObject = buildJsonObject {
    put("from", range.from)
    put("to", range.to)
    range.of?.let { put("of", it) }
  }

  fun rangeOf(json: JsonElement?): AiAssistPageRange? {
    val o = json as? JsonObject ?: return null
    val from = o["from"].long()?.toInt() ?: return null
    val to = o["to"].long()?.toInt() ?: return null
    return AiAssistPageRange(from, to, o["of"].long()?.toInt())
  }

  /** La pagina nel formato del filo: solo i quattro campi. */
  fun pageJson(page: AiAssistPage): JsonObject = buildJsonObject {
    put("title", page.title)
    page.kind?.let { put("kind", it) }
    put("lines", buildJsonArray { page.lines.forEach { add(JsonPrimitive(it)) } })
    page.selection?.let { put("selection", it) }
    page.address?.let { put("address", it) }
  }

  /** Rilegge la pagina e la rifa' passare dai tetti: un'app che manda di piu' non ottiene di piu'. */
  fun pageOf(json: JsonObject?): AiAssistPage? {
    json ?: return null
    val title = json["title"].str() ?: return null
    return AiAssistPage(
      title = title,
      lines = (json["lines"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
      selection = json["selection"].str(),
      kind = json["kind"].str(),
      address = json["address"].str(),
    )
  }

  /**
   * La domanda letta dall'ospite; null se non si capisce. F9.13: [protocol], [sendId], la chat ([chatNew] o [chatId],
   * [chatSent] se il campo c'era) e i file ([files], [filesSent]) della 4. Una domanda della 3 si legge com'era.
   */
  class AskIn(
    val task: AiAssistTask,
    val page: AiAssistPage?,
    val pageSent: Boolean,
    val tools: String,
    val language: String,
    val timeoutMillis: Long,
    val protocol: Int = PROTOCOL,
    val sendId: String? = null,
    val chatSent: Boolean = false,
    val chatNew: Boolean = false,
    val chatId: String? = null,
    val filesSent: Boolean = false,
    val files: List<FileIn> = emptyList(),
    /** F8.63: `history` c'era, e il suo valore (anche uno sconosciuto). */
    val historySent: Boolean = false,
    val history: String? = null,
    /** F8.63: il campo c'era, il suo testo e il suo sì. */
    val fieldSent: Boolean = false,
    val field: String? = null,
    val fieldYes: String? = null,
    val origin: String = AiAssistOrigin.Foreground,
    /**
     * F8.123 (M-15): la domanda e' non fidata. Basta che il campo `untrusted` ci sia e non sia il booleano `false`
     * (anche `"true"`, `1`, `null`): nel dubbio, non fidata.
     */
    val untrusted: Boolean = false,
    /** R38 · P-35: opzioni `images` della domanda del 5, se mandate. */
    val images: AiAssistImageOptions? = null,
    /** R38 · P-35 (H3): `web.accept` della domanda del 5. */
    val webAccept: Boolean = false,
    /** R38 · P-35 (V2-10): l'origine per il seguito di modifica (senza campo esplicito vale `background`). */
    val editOrigin: String = AiAssistOrigin.Background,
  ) {
    /** Una domanda della 4 con una chat o un file. */
    val v4: Boolean get() = chatSent || filesSent

    /** F8.63: una domanda del 5 (o una che porta `history`). */
    val v5: Boolean get() = protocol >= PROTOCOL_HISTORY || historySent
  }

  /** Un file di `files[]` come l'ha scritto l'app: niente e' ancora creduto. */
  class FileIn(val name: String?, val type: String?, val pages: AiAssistPageRange?, val pagesSent: Boolean, val forms: List<FormIn>)

  /** Una forma di un file: `as`, l'indirizzo, il MIME, il peso (null: non si sa; [sizeSent] falso: il campo mancava). */
  class FormIn(val form: String?, val uri: String?, val mime: String?, val size: Long?, val sizeSent: Boolean)

  private val LanguageTag = Regex("[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8})*")

  private fun languageTagOf(value: String?): String? {
    val tag = value?.trim(' ') ?: return null
    // Il trim toglie solo gli spazi ai bordi: i caratteri di controllo devono far fallire la validazione.
    if (tag.length > 16 || !LanguageTag.matches(tag)) return null
    return try {
      Locale.Builder().setLanguageTag(tag)
      tag
    } catch (_: IllformedLocaleException) {
      null
    }
  }

  fun askOf(json: JsonObject?): AskIn? {
    json ?: return null
    val task = json["task"] as? JsonObject ?: return null
    val kind = task["kind"].str() ?: return null
    val protocol = json["protocol"].long()?.toInt() ?: PROTOCOL
    val v5 = protocol >= PROTOCOL_HISTORY || json["history"] != null
    // F8.63: nel 5 il testo sta in `input`; un `text` del 5 non vale (e un `input` della 3 nemmeno).
    val text = (if (v5) task["input"] else task["text"]).str() ?: return null
    val pageJson = json["page"] as? JsonObject
    val chat = json["chat"] as? JsonObject
    val files = json["files"] as? JsonArray
    val field = json["field"] as? JsonObject
    return AskIn(
      task = if (v5) {
        AiAssistTask(
          kind, text, task["style"].str(),
          instruction = task["instruction"].str(),
          textLanguage = task["textLang"].str()?.take(64),
          targetLanguage = task["targetLang"].str()?.take(64),
        )
      } else {
        AiAssistTask(kind, text, task["style"].str())
      },
      historySent = json["history"] != null,
      history = json["history"].str()?.take(32),
      fieldSent = json["field"] != null,
      field = field?.get("text").str(),
      fieldYes = field?.get("yes").str(),
      origin = AiAssistOrigin.of(json["origin"].str()),
      untrusted = untrustedOf(json),
      images = AiAssistImagesWire.askImagesOf(json["images"] as? JsonObject),
      webAccept = AiAssistImagesWire.askWebOf(json["web"] as? JsonObject),
      editOrigin = AiAssistImageEditWire.originOf(json, keyboard = true),
      page = pageOf(pageJson),
      pageSent = pageJson != null,
      tools = if (json["tools"] == null) AiAssistRequest.ToolsCaller else json["tools"].str() ?: "invalid",
      // F8.86: senza un tag valido, usa la lingua del telefono (quella di PampAI).
      language = languageTagOf(json["lang"].str()) ?: FluidLanguage.current.tag,
      timeoutMillis = json["timeoutMillis"].long() ?: AiAssistRequest.DefaultTimeoutMillis,
      protocol = protocol,
      sendId = json["sendId"].str()?.take(MaxIdChars),
      chatSent = json["chat"] != null,
      chatNew = chat?.get("new").bool() == true,
      chatId = chat?.get("id").str()?.take(MaxIdChars),
      filesSent = json["files"] != null,
      files = files.orEmpty().map { e ->
        val o = e as? JsonObject
        FileIn(
          name = o?.get("name").str(),
          type = o?.get("type").str()?.take(200),
          pages = rangeOf(o?.get("pages")),
          pagesSent = o?.get("pages") != null,
          forms = (o?.get("forms") as? JsonArray).orEmpty().map { f ->
            val fo = f as? JsonObject
            val sizeElement = fo?.get("size")
            FormIn(
              form = fo?.get("as").str(),
              uri = fo?.get("uri").str()?.take(MaxUriChars),
              mime = fo?.get("mime").str()?.take(200),
              size = sizeElement.long(),
              sizeSent = sizeElement != null,
            )
          },
        )
      },
    )
  }

  /**
   * F8.123: il campo `untrusted` della domanda, al primo livello del JSON (mai dentro `task`, `page` o il testo, che sono
   * stringhe). Assente: fidata, come prima. Presente: non fidata, tranne il solo booleano `false`.
   */
  fun untrustedOf(json: JsonObject): Boolean {
    val value = json["untrusted"] ?: return false
    return !(value is JsonPrimitive && !value.isString && value.booleanOrNull == false)
  }

  fun askResponse(requestId: String, chatId: String? = null): JsonObject = buildJsonObject {
    put("requestId", requestId)
    chatId?.let { put("chatId", it) }
  }

  fun requestIdOf(json: JsonObject?): String? = json?.get("requestId").str()

  fun chatIdOf(json: JsonObject?): String? = json?.get("chatId").str()?.take(MaxIdChars)

  // ── assist_chat (F9.13) ───────────────────────────────────────────────────────────────────────────────────

  fun chatRequest(chatId: String): JsonObject = buildJsonObject { put("chatId", chatId) }

  fun chatResponse(info: AiAssistChatInfo): JsonObject = buildJsonObject {
    put("exists", info.exists)
    if (!info.exists) return@buildJsonObject
    // F8.63: una chat di testo non ha un file (ne' presente ne' scaduto).
    if (info.text) put("text", true) else put("file", if (info.filePresent) "present" else "expired")
    info.fileUntilMillis?.let { put("fileUntilMillis", it) }
    put("questions", info.questions)
    info.lastAtMillis?.let { put("lastAtMillis", it) }
    info.last?.let { last ->
      put("last", buildJsonObject {
        put("question", last.question)
        put("answer", last.answer)
        put("outcome", last.outcome)
        // R6-C2: di quale domanda e' il risultato, perche' la ripresa non scambi una domanda per un'altra.
        last.requestId?.let { put("requestId", it) }
      })
    }
  }

  fun chatInfoOf(json: JsonObject?): AiAssistChatInfo {
    json ?: return AiAssistChatInfo(false, error = AiAssistError(AiAssistError.Failed))
    errorOf(json)?.let { return AiAssistChatInfo(false, error = it) }
    if (json["exists"].bool() != true) return AiAssistChatInfo(false)
    val last = json["last"] as? JsonObject
    return AiAssistChatInfo(
      exists = true,
      text = json["text"].bool() == true,
      filePresent = json["file"].str() == "present",
      fileUntilMillis = json["fileUntilMillis"].long(),
      questions = json["questions"].long()?.toInt()?.coerceAtLeast(0) ?: 0,
      lastAtMillis = json["lastAtMillis"].long(),
      last = last?.let {
        AiAssistChatLast(
          question = it["question"].str().orEmpty().take(MaxLastChars),
          answer = it["answer"].str().orEmpty().take(MaxLastChars),
          outcome = it["outcome"].str()?.take(40) ?: AiAssistError.Failed,
          requestId = it["requestId"].str()?.take(MaxIdChars),
        )
      },
    )
  }

  /** Il tetto di un id sul filo (`sendId`, `chatId`): 128 bit in base64url sono 22 caratteri. */
  const val MaxIdChars = 64

  /** Il tetto di un indirizzo `content://`. */
  const val MaxUriChars = 512

  /** Il tetto della domanda e della risposta di `last` che l'app accetta. */
  const val MaxLastChars = 40_000

  // ── assist_poll / assist_cancel ───────────────────────────────────────────────────────────────────────────

  fun pollRequest(requestId: String, after: Long): JsonObject = buildJsonObject { put("requestId", requestId); put("after", after) }

  fun afterOf(json: JsonObject?): Long = json?.get("after").long() ?: 0L

  fun pollResponse(events: List<AiAssistWireEvent>, finished: Boolean): JsonObject = buildJsonObject {
    put("events", eventsJson(events))
    put("finished", finished)
  }

  fun cancelRequest(requestId: String): JsonObject = buildJsonObject { put("requestId", requestId) }

  fun cancelResponse(cancelled: Boolean): JsonObject = buildJsonObject { put("cancelled", cancelled) }

  // ── errori ────────────────────────────────────────────────────────────────────────────────────────────────

  fun errorResponse(error: AiAssistError): JsonObject = buildJsonObject {
    put("error", error.code)
    error.retryAfterMillis?.let { put("retryAfterMillis", it) }
    if (error.code == AiAssistError.NotReady && error.reason == AiAssistTranscribe.ReasonStopKept) {
      // R39-AB: il segno a parte. Un'app della R38 mostra `reason` com'e', e un codice non si fa leggere a nessuno.
      put(KEY_STOP_KEPT, true)
      put("reason", AiAssistTexts.stopKeptLine())
    } else error.reason?.let { put("reason", it) }
    if (error.needs.isNotEmpty()) put("needs", buildJsonArray { error.needs.sorted().forEach { add(JsonPrimitive(it)) } })
    error.maxBytes?.let { put("maxBytes", it) }
    error.pages?.let { put("pages", it) }
  }

  /**
   * Un errore dell'ospite; un codice sconosciuto (o un testo libero di un ospite dei tool) diventa [AiAssistError.Failed].
   * Il codice solo dell'app ([AiAssistError.FileSensitive]) non si crede da un ospite.
   */
  fun errorOf(json: JsonObject?): AiAssistError? {
    val obj = json ?: return null
    val code = obj["error"].str() ?: return null
    return AiAssistError(
      code = code.takeIf { it in AiAssistError.Codes && it != AiAssistError.FileSensitive } ?: AiAssistError.Failed,
      retryAfterMillis = obj["retryAfterMillis"].long(),
      reason = if (code == AiAssistError.NotReady && obj[KEY_STOP_KEPT].bool() == true) AiAssistTranscribe.ReasonStopKept
        else obj["reason"].str()?.take(MaxReasonChars),
      needs = needsOf(obj["needs"] as? JsonArray),
      maxBytes = obj["maxBytes"].long()?.takeIf { it >= 0 },
      pages = (obj["pages"] as? JsonPrimitive)?.let { it.longOrNull?.toInt() }?.takeIf { it >= 1 },
    )
  }

  /** R39-AB · In un `not_ready`: lo stop della trascrizione è preso ([AiAssistTranscribe.ReasonStopKept]). */
  private const val KEY_STOP_KEPT = "stopKept"

  /** I sì che mancano: solo quelli conosciuti. R38 · P-31c: anche i bisogni nuovi ([AiAssistConsentNeeds.Extended]). */
  fun needsOf(array: JsonArray?): Set<String> =
    array.orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
      .filterTo(LinkedHashSet()) {
        AiAssistConsentNeeds.known(it) || it == AiAssistError.NeedsHistory || it == AiAssistError.NeedsDictate ||
          it == AiAssistError.NeedsDictateChunks || it == AiAssistError.NeedsUntrusted
      }

  // ── gli eventi ────────────────────────────────────────────────────────────────────────────────────────────

  fun eventsJson(events: List<AiAssistWireEvent>): JsonArray = buildJsonArray { events.forEach { add(it.toJson()) } }

  /** Un invio sul canale di ritorno. */
  fun batch(requestId: String, events: List<AiAssistWireEvent>): String = buildJsonObject {
    put("requestId", requestId)
    put("events", eventsJson(events))
  }.toString()

  class Batch(val requestId: String, val events: List<AiAssistWireEvent>)

  fun batchOf(text: String?): Batch? {
    val json = parse(text) ?: return null
    val id = json["requestId"].str() ?: return null
    return Batch(id, eventsOf(json["events"] as? JsonArray))
  }

  fun eventsOf(array: JsonArray?): List<AiAssistWireEvent> = array.orEmpty().mapNotNull { AiAssistWireEvent.of(it as? JsonObject) }

  const val MaxReasonChars = 160

  fun consentId(consent: AiAssistConsentState): String = when (consent) {
    AiAssistConsentState.NotAsked -> "not_asked"
    AiAssistConsentState.Allowed -> "allowed"
    AiAssistConsentState.Denied -> "denied"
  }

  fun consentOf(id: String?): AiAssistConsentState = when (id) {
    "allowed" -> AiAssistConsentState.Allowed
    "denied" -> AiAssistConsentState.Denied
    else -> AiAssistConsentState.NotAsked
  }

  internal fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

  internal fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.let { it.longOrNull ?: it.content.toDoubleOrNull()?.toLong() }

  internal fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull
}

/**
 * R38 · P-31a · **Una riga della tabella delle capacita'** del protocollo 5 (il punto d'aggancio dei pacchetti dopo):
 *
 * - [capability] il nome negoziato (`assist_image_edit`, `assist_transcribe`, `assist_images`, `assist_web`,
 *   `assist_correct`, `assist_dictate_chunks`, …);
 * - [block] la chiave del blocco nella risposta di `negotiate` (`imageEdit`, `transcribe`, …) con `{"version": [version]}`;
 * - [knownVersions] le versioni del blocco che il cliente sa usare: con un'altra, la capacita' vale assente;
 * - [needs] il bisogno di `needs_update` quando manca (`image_edit`, `transcribe`, …): «Aggiorna PampAI»;
 * - [results] la capacita' consegna file col provider dei risultati: con lei esiste `result_release` (R-13).
 *
 * Il cliente la conosce se sta in [AiAssistFeatures.Known]; l'ospite la offre se ha il suo pezzo (`AiAssistHostPart`).
 */
internal data class AiAssistFeature(
  val capability: String,
  val block: String,
  val version: Int,
  val knownVersions: Set<Int>,
  val needs: String,
  val results: Boolean = false,
)

/**
 * R38 · P-31a · Le capacita' della tabella che questo engine conosce dalla parte del cliente. Vuota in P-31a: la riempiono
 * i pacchetti dopo, una riga ciascuno (P-32 `assist_image_edit`, P-36a `assist_transcribe`, P-40 `assist_correct`, P-35
 * `assist_images` e `assist_web`, P-39 `assist_dictate_chunks`), senza toccare `negotiate` ne' [AiAssistProtocol.Agreement].
 */
internal object AiAssistFeatures {
  val Transcribe = AiAssistFeature(AiAssistProtocol.CAP_TRANSCRIBE, "transcribe", 1, setOf(1), AiAssistError.NeedsTranscribe, results = true)
  val Correct = AiAssistFeature(AiAssistProtocol.CAP_CORRECT, "correct", 1, setOf(1), AiAssistError.NeedsCorrect)

  /** R38 · P-32: la modifica delle foto, col blocco `imageEdit` e i risultati di tipo `edit`. */
  val ImageEdit = AiAssistFeature(AiAssistProtocol.CAP_IMAGE_EDIT, "imageEdit", AiAssistImageEdit.Version, setOf(1), AiAssistError.NeedsImageEdit, results = true)

  /** R38 · P-35: le immagini nelle risposte per la tastiera (`images`, risultati `thumb` e `image`). */
  val Images = AiAssistFeature(AiAssistProtocol.CAP_IMAGES, "images", AiAssistImages.Version, setOf(1), AiAssistError.NeedsImages, results = true)

  /** R38 · P-35 (H3): la ricerca web di testo per la tastiera (`web`). */
  val Web = AiAssistFeature(AiAssistProtocol.CAP_WEB, "web", AiAssistWeb.Version, setOf(1), AiAssistError.NeedsWeb, results = false)

  /** R38 · P-39: la dettatura a pezzi col nano (`dictateChunks`, separata da `dictate` v1). */
  val DictateChunks = AiAssistFeature(
    AiAssistProtocol.CAP_DICTATE_CHUNKS, "dictateChunks", 1, setOf(1), AiAssistError.NeedsDictateChunks, results = false,
  )

  val Known: List<AiAssistFeature> = listOf(Transcribe, Correct, ImageEdit, Images, Web, DictateChunks)
}

/**
 * Un evento sul filo, con il suo numero ([seq], da 1, senza buchi): `status`, `text`, `receipt`, `done`, `failed`.
 * L'app scarta i doppioni e, se ne manca uno, lo chiede con `assist_poll`.
 */
internal data class AiAssistWireEvent(
  val seq: Long,
  val type: String,
  val line: String? = null,
  val app: String? = null,
  val delta: String? = null,
  val outcome: String? = null,
  val text: String? = null,
  val code: String? = null,
  val retryAfterMillis: Long? = null,
  val reason: String? = null,
  val needs: Set<String> = emptySet(),
  /** R4: per `status`, `thinking` o `tool` ([dev.antigravity.fluidengine.ai.tools.AiStatusPhrases]). */
  val kind: String? = null,
  /** R4: per `status`, la chiave del glifo quando l'icona dell'app non c'e'. */
  val icon: String? = null,
  /** R4: per `status`, il riassunto del ragionamento (i paragrafi, senza il titolo). */
  val thought: String? = null,
  /** R4: per `status`, il titolo del riassunto del ragionamento. */
  val title: String? = null,
  /** F9.13: per `attachment`, `received` o `used`. */
  val state: String? = null,
  /** F9.13: per `attachment`, la forma (`original`, `text`). */
  val form: String? = null,
  /** F9.13: per `attachment received`, i byte ricevuti. */
  val bytes: Long? = null,
  /** F9.13: per `attachment used`, le pagine date al modello. */
  val pageRange: AiAssistPageRange? = null,
  /** F9.13: per `attachment used` con il testo, i caratteri dati al modello e quelli del testo intero. */
  val chars: Int? = null,
  val ofChars: Int? = null,
  /** F9.13: per `failed`, i numeri dell'errore ([AiAssistError.maxBytes], [AiAssistError.pages]). */
  val maxBytes: Long? = null,
  val pageLimit: Int? = null,
  /** F8.63: per `done`, la lingua del testo (BCP-47), data o rilevata. */
  val textLanguage: String? = null,
  /** F8.63: per `done` di uno strumento di scrittura, cosa non e' arrivato intatto (`AiAssistWriting.Lost*`). */
  val lost: Set<String> = emptySet(),
  /** F8.64: per `failed` di una dettatura, il passo in cui si e' fermata. */
  val phase: String? = null,
  /** F8.64: per `failed` di una dettatura, se PampAI l'aveva presa. */
  val accepted: Boolean? = null,
  /** F8.64: per `phase` e `failed` di una dettatura, il servizio e' stato (o sta per essere) chiamato: puo' essere costato. */
  val spent: Boolean? = null,
  /** F8.123b: per `confirm`, il tempo di lavoro che resta alla domanda (fuori dalle attese del sì). */
  val remainingMillis: Long? = null,
  /** F8.123b: per `confirm`, l'attesa del sì che resta alla domanda (il tetto e' di tutte le attese insieme). */
  val pauseMillis: Long? = null,
  /** R38 · P-35 § 2: per `images`, il gruppo di immagini senza byte. */
  val imageBatch: AiAssistImageBatch? = null,
  /** R38 · P-35 § 6: per `edit_started`, la modifica avviata asincronamente. */
  val editStarted: AiAssistImageEditStarted? = null,
) {
  /** Una riga di stato come passo della sequenza (R4). */
  fun step(): AiStatusStep = AiStatusStep(
    kind = kind ?: if (app != null) AiStatusPhrases.KindTool else AiStatusPhrases.KindThinking,
    line = line.orEmpty(),
    app = app,
    icon = icon,
    title = title,
    text = thought,
  )

  fun toJson(): JsonObject = buildJsonObject {
    put("seq", seq)
    put("type", type)
    line?.let { put("line", it) }
    app?.let { put("app", it) }
    delta?.let { put("delta", it) }
    outcome?.let { put("outcome", it) }
    text?.let { put("text", it) }
    code?.let { put("code", it) }
    retryAfterMillis?.let { put("retryAfterMillis", it) }
    reason?.let { put("reason", it) }
    if (needs.isNotEmpty()) put("needs", buildJsonArray { needs.sorted().forEach { add(JsonPrimitive(it)) } })
    kind?.let { put("kind", it) }
    icon?.let { put("icon", it) }
    thought?.let { put("thought", it) }
    title?.let { put("title", it) }
    state?.let { put("state", it) }
    form?.let { put("form", it) }
    bytes?.let { put("bytes", it) }
    pageRange?.let { put("pages", AiAssistProtocol.rangeJson(it)) }
    chars?.let { put("chars", it) }
    ofChars?.let { put("ofChars", it) }
    maxBytes?.let { put("maxBytes", it) }
    // Per `failed` le pagine sono un numero (il tetto), per `attachment` un intervallo: mai tutte e due.
    if (pageRange == null) pageLimit?.let { put("pages", it) }
    textLanguage?.let { put("textLang", it) }
    if (lost.isNotEmpty()) put("lost", buildJsonArray { lost.forEach { add(JsonPrimitive(it)) } })
    phase?.let { put("phase", it) }
    accepted?.let { put("accepted", it) }
    spent?.let { put("spent", it) }
    remainingMillis?.let { put("remainingMillis", it) }
    pauseMillis?.let { put("pauseMillis", it) }
    imageBatch?.let { b ->
      AiAssistImagesWire.batchToJson(b).forEach { (k, v) -> put(k, v) }
    }
    editStarted?.let { es ->
      put("resultId", es.resultId)
      put("itemId", es.itemId)
      put("opId", es.opId)
      put("instruction", es.instruction)
    }
  }

  val terminal: Boolean get() = type == AiAssistProtocol.TYPE_DONE || type == AiAssistProtocol.TYPE_FAILED

  companion object {
    fun of(json: JsonObject?): AiAssistWireEvent? = with(AiAssistProtocol) {
      json ?: return null
      val seq = json["seq"].long() ?: return null
      val type = json["type"].str() ?: return null
      val pages = json["pages"]
      AiAssistWireEvent(
        seq = seq,
        type = type,
        line = json["line"].str(),
        app = json["app"].str(),
        delta = json["delta"].str(),
        outcome = json["outcome"].str(),
        text = json["text"].str(),
        code = json["code"].str(),
        retryAfterMillis = json["retryAfterMillis"].long(),
        reason = json["reason"].str(),
        needs = needsOf(json["needs"] as? JsonArray),
        kind = json["kind"].str(),
        icon = json["icon"].str(),
        thought = json["thought"].str(),
        title = json["title"].str(),
        state = json["state"].str(),
        form = json["form"].str()?.takeIf { it in AiAssistFileForm.All },
        bytes = json["bytes"].long()?.takeIf { it >= 0 },
        pageRange = rangeOf(pages),
        chars = json["chars"].long()?.toInt()?.takeIf { it >= 0 },
        ofChars = json["ofChars"].long()?.toInt()?.takeIf { it >= 0 },
        maxBytes = json["maxBytes"].long()?.takeIf { it >= 0 },
        pageLimit = (pages as? JsonPrimitive)?.longOrNull?.toInt()?.takeIf { it >= 1 },
        textLanguage = json["textLang"].str()?.takeIf { AiAssistWriting.validLanguage(it) },
        lost = (json["lost"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
          .filterTo(LinkedHashSet()) { it in AiAssistWriting.LostKinds },
        phase = json["phase"].str()?.take(40),
        accepted = json["accepted"].bool(),
        spent = json["spent"].bool(),
        remainingMillis = json["remainingMillis"].long()?.takeIf { it >= 0 },
        pauseMillis = json["pauseMillis"].long()?.takeIf { it >= 0 },
        imageBatch = if (type == TYPE_IMAGES) AiAssistImagesWire.batchOf(json) else null,
        editStarted = if (type == TYPE_EDIT_STARTED) AiAssistImagesWire.editStartedOf(json) else null,
      )
    }
  }
}

/**
 * Chi mette insieme gli eventi di una richiesta nel suo stato [P] (una domanda, F8.64 una dettatura): il cliente li segue
 * tutti allo stesso modo (il canale di ritorno, `assist_poll` sui buchi, la morte di PampAI, il tempo).
 */
internal interface AiAssistEventAssembler<P> {
  val progress: P
  val last: Long
  val missingAfter: Long?
  val finished: Boolean
  fun add(events: List<AiAssistWireEvent>): Boolean
  fun fail(error: AiAssistError): Boolean

  /** F8.123: PampAI aspetta una conferma: il tempo dell'app e' fermo. */
  val awaitingConfirmation: Boolean get() = false

  /** F8.123b: quanti eventi `confirm` sono stati messi insieme (cresce a ogni attesa che comincia o finisce). */
  val confirmations: Int get() = 0

  /** F8.123b: dall'ultimo `confirm`, il tempo di lavoro che restava alla domanda; null se l'ospite non l'ha detto. */
  val confirmRemainingMillis: Long? get() = null

  /** F8.123b: dall'ultimo `confirm`, l'attesa del sì che restava alla domanda; null se l'ospite non l'ha detto. */
  val confirmPauseMillis: Long? get() = null
}

/**
 * Mette insieme gli eventi in un [AiAssistProgress], nell'ordine di [AiAssistWireEvent.seq]: un doppione si scarta, un
 * evento che arriva dopo un buco aspetta ([missingAfter] dice da dove chiedere).
 *
 * R4: ogni riga di stato e' anche un passo di [AiAssistProgress.steps] (`AiStatusStep.append`), e [clock] misura
 * [AiAssistProgress.workMillis], dalla nascita dell'assemblatore (la domanda) al primo pezzo di risposta o alla fine.
 */
internal class AiAssistAssembler(private val clock: () -> Long = { System.nanoTime() / 1_000_000L }, chatId: String? = null) : AiAssistEventAssembler<AiAssistProgress> {
  override var progress: AiAssistProgress = AiAssistProgress(chatId = chatId)
    private set

  /** L'ultimo `seq` messo insieme. */
  override var last: Long = 0L
    private set

  override val finished: Boolean get() = progress.finished

  override val awaitingConfirmation: Boolean get() = progress.awaitingConfirmation && !progress.finished

  override var confirmations: Int = 0
    private set

  override var confirmRemainingMillis: Long? = null
    private set

  override var confirmPauseMillis: Long? = null
    private set

  private val waiting = java.util.TreeMap<Long, AiAssistWireEvent>()
  private val startedAt = clock()

  private companion object {
    /** Il tetto del riassunto che l'app accetta: quello dell'ospite con un po' di margine. */
    const val MaxThoughtChars = AiStatusPhrases.ThoughtTextMaxChars + 100
    const val MaxTitleChars = 200
    const val MaxKeyChars = 32
  }

  /**
   * Il lavoro fin qui, se non e' gia' fissato e se PampAI ha fatto qualcosa (un passo o un pezzo di risposta): una
   * domanda rifiutata prima di partire non ha un «Ci ho lavorato».
   */
  private fun AiAssistProgress.timed(): AiAssistProgress =
    if (workMillis != null || (steps.isEmpty() && text.isEmpty())) this else copy(workMillis = (clock() - startedAt).coerceAtLeast(0L))

  /** Aggiunge [events]; vero se [progress] e' cambiato. */
  override fun add(events: List<AiAssistWireEvent>): Boolean {
    var changed = false
    for (e in events) if (e.seq > last) waiting[e.seq] = e
    while (true) {
      val next = waiting.remove(last + 1) ?: break
      last = next.seq
      if (!progress.finished) {
        // F8.123b: ogni `confirm`, in ordine, anche se ne arrivano piu' d'uno insieme: il cliente rifa' la sua guardia
        // sui tempi dell'ultimo.
        if (next.type == AiAssistProtocol.TYPE_CONFIRM) {
          confirmations++
          confirmRemainingMillis = next.remainingMillis
          confirmPauseMillis = next.pauseMillis
        }
        progress = apply(progress, next)
        changed = true
      }
    }
    return changed
  }

  /** C'e' un buco: gli eventi dopo [last] sono arrivati ma non quello subito dopo. */
  override val missingAfter: Long? get() = if (waiting.isNotEmpty()) last else null

  /** Chiude con un errore del cliente (tempo scaduto, ospite morto), se non e' gia' finito. */
  override fun fail(error: AiAssistError): Boolean {
    if (progress.finished) return false
    progress = progress.copy(error = error, awaitingConfirmation = false).timed()
    return true
  }

  private fun apply(p: AiAssistProgress, e: AiAssistWireEvent): AiAssistProgress = when (e.type) {
    AiAssistProtocol.TYPE_STATUS -> e.line?.let {
      val line = AiAssistStatusLine(
        it,
        e.app,
        e.kind,
        e.icon?.take(MaxKeyChars),
        e.thought?.take(MaxThoughtChars),
        e.title?.replace('\n', ' ')?.take(MaxTitleChars),
      )
      p.copy(status = line, steps = AiStatusStep.append(p.steps, line.step()))
    } ?: p
    AiAssistProtocol.TYPE_TEXT -> p.copy(text = p.text + (e.delta ?: "")).let { if (e.delta.isNullOrEmpty()) it else it.timed() }
    AiAssistProtocol.TYPE_RECEIPT -> e.line?.let { p.copy(receipts = p.receipts + AiAssistReceipt(it, e.app, e.outcome ?: AiAssistReceipt.OutcomeDone)) } ?: p
    AiAssistProtocol.TYPE_DONE -> p.copy(text = e.text ?: p.text, status = null, done = true, textLanguage = e.textLanguage, lost = e.lost, awaitingConfirmation = false).timed()
    // F8.123: l'attesa del sì comincia (`waiting`) o finisce (`done`, o uno stato sconosciuto).
    AiAssistProtocol.TYPE_CONFIRM -> p.copy(awaitingConfirmation = e.state == AiAssistProtocol.CONFIRM_WAITING)
    AiAssistProtocol.TYPE_FAILED -> p.copy(status = null, awaitingConfirmation = false, error = AiAssistError(
      code = e.code?.takeIf { it in AiAssistError.Codes && it != AiAssistError.FileSensitive } ?: AiAssistError.Failed,
      retryAfterMillis = e.retryAfterMillis,
      reason = e.reason?.take(AiAssistProtocol.MaxReasonChars),
      needs = e.needs,
      maxBytes = e.maxBytes,
      pages = e.pageLimit,
    )).timed()
    // F9.13: il file ricevuto (la ricevuta: l'app chiude l'indirizzo) e cosa Aria ne ha avuto in questa domanda.
    AiAssistProtocol.TYPE_ATTACHMENT -> when (e.state) {
      AiAssistProtocol.ATTACHMENT_RECEIVED -> p.copy(fileReceivedBytes = e.bytes ?: 0L)
      AiAssistProtocol.ATTACHMENT_USED -> e.form?.let { form ->
        p.copy(fileUse = AiAssistFileUse(form = form, pages = e.pageRange?.takeIf { it.valid }, chars = e.chars, ofChars = e.ofChars))
      } ?: p
      else -> p
    }
    // R38 · P-35: evento `images` (senza byte, miniature P-31a) ed evento `edit_started`.
    AiAssistProtocol.TYPE_IMAGES -> e.imageBatch?.let { p.copy(images = p.images + it) } ?: p
    AiAssistProtocol.TYPE_EDIT_STARTED -> e.editStarted?.let { p.copy(editStarted = p.editStarted + it) } ?: p
    else -> p // un tipo futuro: si ignora
  }
}
