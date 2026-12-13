package dev.antigravity.fluidengine.imelink

import java.util.Locale

/**
 * R38 · K-13 · L'aspetto che un campo chiede alla Fluid Keyboard mentre è a fuoco (§ 3 del contratto v1). Tutte le
 * chiavi sono facoltative: una chiave che manca vuol dire «come la tastiera normale».
 *
 * **Nessuno scrive la stringa a mano** (§ 2): l'app costruisce un [FluidKeyboardLook] e il modulo scrive il gettone
 * ([token], [privateImeOptions]); la tastiera usa il lettore ([read]). La scrittura esatta la fissa il modulo:
 *
 * ```
 * dev.pampa.keyboard.look=1;id:aria;mode:light;bed:glass;bedColors:40F4F1FA;bedFallback:73F4F1FA;…;d.key:CC2A2E38
 * ```
 *
 * - dopo `=` la versione (`1`), poi coppie `chiave:valore` separate da `;`, **nell'ordine della tabella di § 3.2**, e
 *   dopo tutte le chiavi chiare le chiavi `d.` della variante scura, nello stesso ordine;
 * - i colori sono 8 cifre esadecimali `AARRGGBB`, maiuscole in scrittura (il lettore accetta anche le minuscole); le
 *   liste si separano con `/`; le misure sono interi in dp, solo cifre;
 * - **`d.` vale per le chiavi di colore** ([Palette]: `bedColors`, `bedFallback`, `under`, `key`, `fn`, `ink`,
 *   `fnInk`, `edge`, `press`, `accent`, `glow`). Le altre chiavi hanno un valore solo: un `d.bed` è una chiave
 *   sconosciuta e si ignora;
 * - una chiave ripetuta vale la prima volta; le ripetizioni si ignorano;
 * - **tetto: [FluidImeLinkContract.MaxLookTokenLength] caratteri** per tutto il gettone. Il costruttore lancia se lo
 *   supera, il lettore ignora tutto il gettone.
 *
 * **Errori, nel lettore** (§ 3.3): una versione sconosciuta o un gettone troppo lungo fanno ignorare tutto il gettone;
 * una chiave sconosciuta o un valore sbagliato fanno ignorare solo quella chiave.
 *
 * Il costruttore invece è severo: un valore fuori dalle regole di § 3.2 (un `id` con le maiuscole, un `radius` di 20,
 * `glowBy:app` con un fondo pieno) lancia `IllegalArgumentException`, così l'app se ne accorge nelle sue prove invece
 * di mandare una chiave che la tastiera butterebbe.
 *
 * Lo stesso campo può dichiarare anche la dettatura in sincronia (`dev.pampa.voice=1`, § 4): [privateImeOptions] mette
 * insieme i due gettoni e quelli delle altre tastiere. Con Compose e con le View lo fa [FluidImeLink].
 *
 * @property id il nome del campo per l'app: lettere minuscole, cifre e `-`, al più 32. Non si mostra mai; finisce nei
 *   registri di prova della tastiera.
 * @property mode quale variante usare per abbinarsi alla pagina; senza, la tastiera segue la sua impostazione.
 * @property bed il fondo.
 * @property bedAngle la direzione della sfumatura, 0–359.
 * @property radius gli angoli dei tasti, 4–16 dp (oggi 9).
 * @property style lo stile di partenza, che le altre chiavi ritoccano.
 * @property bar con [Bar.Clear] la barra non ha fondo suo.
 * @property pearl la Perla di Aria nella barra.
 * @property tools gli strumenti di Aria della tastiera.
 * @property top il raggio degli angoli in alto, 0–32 dp, per continuare il foglio dell'app.
 * @property seam come la tastiera si stacca dalla pagina sopra.
 * @property glowBy chi disegna la luce della dettatura. [GlowBy.App] vale solo con [bed] [Bed.Glass] o [Bed.Clear].
 * @property colors i colori della variante chiara (o dell'unica variante data).
 * @property darkColors i colori della variante scura, le chiavi `d.`.
 */
data class FluidKeyboardLook(
  val id: String? = null,
  val mode: Mode? = null,
  val bed: Bed? = null,
  val bedAngle: Int? = null,
  val radius: Int? = null,
  val style: Style? = null,
  val bar: Bar? = null,
  val pearl: Boolean? = null,
  val tools: Boolean? = null,
  val top: Int? = null,
  val seam: Seam? = null,
  val glowBy: GlowBy? = null,
  val colors: Palette = Palette(),
  val darkColors: Palette = Palette(),
) {

  init {
    require(id == null || IdRegex.matches(id)) { "id: lettere minuscole, cifre e '-', da 1 a 32" }
    require(bedAngle == null || bedAngle in BedAngleRange) { "bedAngle: da 0 a 359" }
    require(radius == null || radius in RadiusRange) { "radius: da 4 a 16 dp" }
    require(top == null || top in TopRange) { "top: da 0 a 32 dp" }
    require(glowBy != GlowBy.App || bed == Bed.Glass || bed == Bed.Clear) { "glowBy:app vale solo con bed glass o clear" }
  }

  /** Quale variante abbinare alla pagina. */
  enum class Mode(val wire: String) { Light("light"), Dark("dark") }

  /**
   * Il fondo: [Glass] un velo traslucido (con la sfocatura fra finestre dove c'è, altrimenti il velo di
   * `bedFallback`), [Clear] nessun fondo, [Solid] un colore pieno, [Gradient] una sfumatura.
   */
  enum class Bed(val wire: String) { Glass("glass"), Clear("clear"), Solid("solid"), Gradient("gradient") }

  /** Lo stile di partenza della tastiera. Oggi lo stile normale è [Netta]. */
  enum class Style(val wire: String) { Netta("netta"), Opale("opale") }

  /** La barra: [Normal] col suo fondo, [Clear] senza. */
  enum class Bar(val wire: String) { Normal("normal"), Clear("clear") }

  /** Come la tastiera si stacca dalla pagina sopra. */
  enum class Seam(val wire: String) { None("none"), Line("line"), Shadow("shadow") }

  /** Chi disegna la luce della dettatura in questo campo (§ 3.6). */
  enum class GlowBy(val wire: String) { Keyboard("keyboard"), App("app") }

  /** I colori del fascio della dettatura (`FluidVoiceGlow`, K-12) in questo campo. */
  sealed class Glow {
    /** I colori di serie del fascio. */
    object Aurora : Glow() {
      override fun toString(): String = "Aurora"
    }

    /** Da 2 a 4 colori `AARRGGBB`. */
    data class Tint(val colors: List<Int>) : Glow() {
      init {
        require(colors.size in 2..4) { "glow: da 2 a 4 colori" }
      }
    }
  }

  /**
   * I colori di una variante (le chiavi che accettano `d.`). Tutti `AARRGGBB` come `Int`.
   *
   * @property bedColors 1–4: il colore di `solid`, i colori di `gradient`, la tinta del velo di `glass`. Vuota: assente.
   * @property bedFallback il velo di `glass` dove la sfocatura fra finestre non c'è (sui Samsung sempre, § 3.7).
   * @property under 1–4: i colori della pagina **sotto** la tastiera, per la leggibilità con `clear` e `glass`.
   * @property key il riempimento dei tasti delle lettere.
   * @property fn il riempimento dei tasti funzione.
   * @property ink i caratteri e le icone sui tasti.
   * @property fnInk i caratteri e le icone sui tasti funzione.
   * @property edge il filo intorno ai tasti.
   * @property press il riempimento del tasto premuto.
   * @property accent l'Invio attivo, il suggerimento scelto, la tinta della Perla.
   * @property glow i colori del fascio della dettatura.
   */
  data class Palette(
    val bedColors: List<Int> = emptyList(),
    val bedFallback: Int? = null,
    val under: List<Int> = emptyList(),
    val key: Int? = null,
    val fn: Int? = null,
    val ink: Int? = null,
    val fnInk: Int? = null,
    val edge: Int? = null,
    val press: Int? = null,
    val accent: Int? = null,
    val glow: Glow? = null,
  ) {
    init {
      require(bedColors.size <= 4) { "bedColors: al più 4 colori" }
      require(under.size <= 4) { "under: al più 4 colori" }
    }

    /** Nessun colore dato. */
    val isEmpty: Boolean get() = this == Palette()
  }

  /**
   * Il gettone dell'aspetto, nella scrittura del modulo. Lancia `IllegalStateException` se supera
   * [FluidImeLinkContract.MaxLookTokenLength]: la tastiera lo ignorerebbe tutto.
   */
  fun token(): String {
    val pairs = ArrayList<String>()
    fun put(key: String, value: String?) {
      if (value != null) pairs += "$key:$value"
    }
    fun colorsOf(prefix: String, p: Palette, key: String): String? = when (key) {
      K_BED_COLORS -> p.bedColors.takeIf { it.isNotEmpty() }?.let(::writeColors)
      K_BED_FALLBACK -> p.bedFallback?.let(::writeColor)
      K_UNDER -> p.under.takeIf { it.isNotEmpty() }?.let(::writeColors)
      K_KEY -> p.key?.let(::writeColor)
      K_FN -> p.fn?.let(::writeColor)
      K_INK -> p.ink?.let(::writeColor)
      K_FN_INK -> p.fnInk?.let(::writeColor)
      K_EDGE -> p.edge?.let(::writeColor)
      K_PRESS -> p.press?.let(::writeColor)
      K_ACCENT -> p.accent?.let(::writeColor)
      K_GLOW -> when (val g = p.glow) {
        null -> null
        Glow.Aurora -> "aurora"
        is Glow.Tint -> writeColors(g.colors)
      }
      else -> error("$prefix$key non è una chiave di colore")
    }
    for (key in KeyOrder) {
      when (key) {
        K_ID -> put(key, id)
        K_MODE -> put(key, mode?.wire)
        K_BED -> put(key, bed?.wire)
        K_BED_ANGLE -> put(key, bedAngle?.toString())
        K_RADIUS -> put(key, radius?.toString())
        K_STYLE -> put(key, style?.wire)
        K_BAR -> put(key, bar?.wire)
        K_PEARL -> put(key, pearl?.let(::writeSwitch))
        K_TOOLS -> put(key, tools?.let(::writeSwitch))
        K_TOP -> put(key, top?.toString())
        K_SEAM -> put(key, seam?.wire)
        K_GLOW_BY -> put(key, glowBy?.wire)
        else -> put(key, colorsOf("", colors, key))
      }
    }
    for (key in KeyOrder) if (key in PaletteKeys) put(DarkPrefix + key, colorsOf(DarkPrefix, darkColors, key))
    val token = buildString {
      append(LookTokenPrefix).append(FluidImeLinkContract.ContractVersion)
      for (pair in pairs) append(';').append(pair)
    }
    check(token.length <= FluidImeLinkContract.MaxLookTokenLength) {
      "Il gettone dell'aspetto è di ${token.length} caratteri: il tetto è ${FluidImeLinkContract.MaxLookTokenLength}"
    }
    return token
  }

  /** Cosa la tastiera ha letto da `EditorInfo.privateImeOptions`. */
  enum class Status {
    /** Nessun gettone dell'aspetto: la tastiera normale. */
    Absent,

    /** Il gettone si legge (anche se qualche chiave è stata ignorata: [Reading.ignoredKeys]). */
    Valid,

    /** Una versione che il modulo non conosce: si ignora tutto il gettone. */
    UnknownVersion,

    /** Più lungo di [FluidImeLinkContract.MaxLookTokenLength]: si ignora tutto il gettone. */
    TooLong,
  }

  /**
   * Il risultato del lettore.
   *
   * @property look l'aspetto letto; null se non c'è o se si ignora tutto ([status]).
   * @property ignoredKeys i nomi delle chiavi **della v1** ignorate (ripetute o con un valore sbagliato; con o senza
   *   `d.`): solo nomi che il modulo conosce, mai i valori e mai testo scelto dall'app. Il lettore gira prima del
   *   controllo della firma, quindi la stringa può venire da qualunque app.
   * @property voice il campo dichiara la dettatura in sincronia (`dev.pampa.voice=1`).
   * @property unknownKeys quante coppie ignorate avevano un nome che la v1 non conosce: si contano e basta.
   *
   * **Nei registri di prova** va solo [logLine] (§ 6.4: l'`id` del campo e «aspetto valido o no»).
   */
  data class Reading(
    val look: FluidKeyboardLook?,
    val status: Status,
    val ignoredKeys: List<String>,
    val voice: Boolean,
    val unknownKeys: Int = 0,
  ) {
    /** La riga per i registri di prova della tastiera (§ 6.4): solo l'`id` del campo e «aspetto valido o no». */
    fun logLine(): String = when (status) {
      Status.Absent -> "nessun aspetto"
      Status.Valid -> "campo ${look?.id ?: "-"}: aspetto valido" +
        if (ignoredKeys.isEmpty() && unknownKeys == 0) "" else " (chiavi ignorate: ${ignoredKeys.size + unknownKeys})"
      Status.UnknownVersion, Status.TooLong -> "aspetto non valido"
    }
  }

  companion object {
    /** Il nome del gettone dell'aspetto, con l'uguale. */
    const val LookTokenPrefix: String = "dev.pampa.keyboard.look="

    /** Il prefisso delle chiavi della variante scura. */
    const val DarkPrefix: String = "d."

    private const val K_ID = "id"
    private const val K_MODE = "mode"
    private const val K_BED = "bed"
    private const val K_BED_COLORS = "bedColors"
    private const val K_BED_ANGLE = "bedAngle"
    private const val K_BED_FALLBACK = "bedFallback"
    private const val K_UNDER = "under"
    private const val K_KEY = "key"
    private const val K_FN = "fn"
    private const val K_INK = "ink"
    private const val K_FN_INK = "fnInk"
    private const val K_EDGE = "edge"
    private const val K_PRESS = "press"
    private const val K_RADIUS = "radius"
    private const val K_STYLE = "style"
    private const val K_ACCENT = "accent"
    private const val K_BAR = "bar"
    private const val K_PEARL = "pearl"
    private const val K_TOOLS = "tools"
    private const val K_TOP = "top"
    private const val K_SEAM = "seam"
    private const val K_GLOW = "glow"
    private const val K_GLOW_BY = "glowBy"

    /** Le chiavi della v1, nell'ordine della tabella di § 3.2: è anche l'ordine di scrittura. */
    val KeyOrder: List<String> = listOf(
      K_ID, K_MODE, K_BED, K_BED_COLORS, K_BED_ANGLE, K_BED_FALLBACK, K_UNDER, K_KEY, K_FN, K_INK, K_FN_INK, K_EDGE, K_PRESS,
      K_RADIUS, K_STYLE, K_ACCENT, K_BAR, K_PEARL, K_TOOLS, K_TOP, K_SEAM, K_GLOW, K_GLOW_BY,
    )

    /** Le chiavi che accettano `d.` (i colori). */
    val PaletteKeys: Set<String> = setOf(K_BED_COLORS, K_BED_FALLBACK, K_UNDER, K_KEY, K_FN, K_INK, K_FN_INK, K_EDGE, K_PRESS, K_ACCENT, K_GLOW)

    private val IdRegex = Regex("[a-z0-9-]{1,32}")
    private val BedAngleRange = 0..359
    private val RadiusRange = 4..16
    private val TopRange = 0..32

    /**
     * La stringa intera per `EditorInfo.privateImeOptions`: i gettoni delle altre tastiere che c'erano in [others]
     * (separati da virgole, nell'ordine), poi l'aspetto ([look], se c'è) e la dettatura in sincronia ([voice]). Toglie
     * prima i gettoni del contratto già presenti, così si può richiamare sulla stringa di prima per cambiarla.
     */
    fun privateImeOptions(look: FluidKeyboardLook?, voice: Boolean, others: String? = null): String {
      val tokens = otherTokens(others).toMutableList()
      if (look != null) tokens += look.token()
      if (voice) tokens += FluidVoiceLinkContract.Token
      return tokens.joinToString(",")
    }

    /** I gettoni di [privateImeOptions] che non sono del contratto. */
    fun otherTokens(privateImeOptions: String?): List<String> = splitTokens(privateImeOptions)
      .filterNot { it.startsWith(LookTokenPrefix) || it.startsWith(FluidVoiceLinkContract.TokenPrefix) }

    /** Il lettore lato tastiera: legge i gettoni del contratto da `EditorInfo.privateImeOptions`. */
    fun read(privateImeOptions: String?): Reading {
      val tokens = splitTokens(privateImeOptions)
      val voice = tokens.any { it == FluidVoiceLinkContract.Token }
      val token = tokens.firstOrNull { it.startsWith(LookTokenPrefix) } ?: return Reading(null, Status.Absent, emptyList(), voice)
      if (token.length > FluidImeLinkContract.MaxLookTokenLength) return Reading(null, Status.TooLong, emptyList(), voice)
      val body = token.substring(LookTokenPrefix.length)
      val version = body.substringBefore(';')
      if (version != FluidImeLinkContract.ContractVersion.toString()) return Reading(null, Status.UnknownVersion, emptyList(), voice)
      val pairs = if (';' in body) body.substringAfter(';').split(';') else emptyList()
      return parse(pairs, voice)
    }

    private fun splitTokens(s: String?): List<String> = s.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun parse(pairs: List<String>, voice: Boolean): Reading {
      val ignored = ArrayList<String>()
      var unknown = 0
      val seen = HashSet<String>()
      val values = HashMap<String, Any>()
      // Solo i nomi della v1 finiscono in `ignored`; il resto (testo qualsiasi dell'app) si conta.
      fun ignore(name: String) {
        if (name.removePrefix(DarkPrefix) in KeyOrder) ignored += name else unknown += 1
      }
      for (pair in pairs) {
        if (pair.isEmpty()) continue
        val colon = pair.indexOf(':')
        val name = if (colon < 0) pair else pair.substring(0, colon)
        if (colon <= 0 || !seen.add(name)) {
          ignore(name)
          continue
        }
        val raw = pair.substring(colon + 1)
        val dark = name.startsWith(DarkPrefix)
        val key = if (dark) name.substring(DarkPrefix.length) else name
        val value: Any? = when {
          dark && key !in PaletteKeys -> null
          key in PaletteKeys -> readPaletteValue(key, raw)
          else -> readPlainValue(key, raw)
        }
        if (value == null) ignore(name) else values[name] = value
      }
      fun palette(prefix: String) = Palette(
        bedColors = values.colors(prefix + K_BED_COLORS),
        bedFallback = values[prefix + K_BED_FALLBACK] as Int?,
        under = values.colors(prefix + K_UNDER),
        key = values[prefix + K_KEY] as Int?,
        fn = values[prefix + K_FN] as Int?,
        ink = values[prefix + K_INK] as Int?,
        fnInk = values[prefix + K_FN_INK] as Int?,
        edge = values[prefix + K_EDGE] as Int?,
        press = values[prefix + K_PRESS] as Int?,
        accent = values[prefix + K_ACCENT] as Int?,
        glow = values[prefix + K_GLOW] as Glow?,
      )
      val bed = values[K_BED] as Bed?
      var glowBy = values[K_GLOW_BY] as GlowBy?
      if (glowBy == GlowBy.App && bed != Bed.Glass && bed != Bed.Clear) {
        // § 3.2: `glowBy` vale solo con `bed` `glass` o `clear`. Con un altro fondo è un valore sbagliato: solo lei via.
        glowBy = null
        ignored += K_GLOW_BY
      }
      val look = FluidKeyboardLook(
        id = values[K_ID] as String?,
        mode = values[K_MODE] as Mode?,
        bed = bed,
        bedAngle = values[K_BED_ANGLE] as Int?,
        radius = values[K_RADIUS] as Int?,
        style = values[K_STYLE] as Style?,
        bar = values[K_BAR] as Bar?,
        pearl = values[K_PEARL] as Boolean?,
        tools = values[K_TOOLS] as Boolean?,
        top = values[K_TOP] as Int?,
        seam = values[K_SEAM] as Seam?,
        glowBy = glowBy,
        colors = palette(""),
        darkColors = palette(DarkPrefix),
      )
      return Reading(look, Status.Valid, ignored, voice, unknown)
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any>.colors(name: String): List<Int> = (this[name] as List<Int>?).orEmpty()

    private fun readPlainValue(key: String, raw: String): Any? = when (key) {
      K_ID -> raw.takeIf { IdRegex.matches(it) }
      K_MODE -> Mode.entries.firstOrNull { it.wire == raw }
      K_BED -> Bed.entries.firstOrNull { it.wire == raw }
      K_BED_ANGLE -> readInt(raw, BedAngleRange)
      K_RADIUS -> readInt(raw, RadiusRange)
      K_STYLE -> Style.entries.firstOrNull { it.wire == raw }
      K_BAR -> Bar.entries.firstOrNull { it.wire == raw }
      K_PEARL, K_TOOLS -> when (raw) {
        "on" -> true
        "off" -> false
        else -> null
      }
      K_TOP -> readInt(raw, TopRange)
      K_SEAM -> Seam.entries.firstOrNull { it.wire == raw }
      K_GLOW_BY -> GlowBy.entries.firstOrNull { it.wire == raw }
      else -> null // una chiave sconosciuta
    }

    private fun readPaletteValue(key: String, raw: String): Any? = when (key) {
      K_BED_COLORS, K_UNDER -> readColors(raw, 1..4)
      K_GLOW -> if (raw == "aurora") Glow.Aurora else readColors(raw, 2..4)?.let { Glow.Tint(it) }
      else -> readColor(raw)
    }

    private fun readInt(raw: String, range: IntRange): Int? =
      raw.takeIf { it.length in 1..3 && it.all { c -> c in '0'..'9' } }?.toInt()?.takeIf { it in range }

    private fun readColor(raw: String): Int? =
      raw.takeIf { it.length == 8 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }?.toLong(16)?.toInt()

    private fun readColors(raw: String, count: IntRange): List<Int>? {
      val parts = raw.split('/')
      if (parts.size !in count) return null
      val out = parts.map { readColor(it) ?: return null }
      return out
    }

    private fun writeColor(color: Int): String = String.format(Locale.ROOT, "%08X", color)

    private fun writeColors(colors: List<Int>): String = colors.joinToString("/") { writeColor(it) }

    private fun writeSwitch(on: Boolean): String = if (on) "on" else "off"
  }
}
