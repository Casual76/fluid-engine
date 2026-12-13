package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * P-65a · **Il prezzo di un modello dal vivo**, in micro-unita' intere della valuta (5_000 = 0,005 $), come `TariffProof` di
 * PampAI: mai virgola mobile. Il servizio non dice il prezzo dalle API: lo dice il listino, con la data in cui e' stato letto
 * ([verifiedOn], `yyyy-MM-dd`) e la pagina da cui viene ([source]).
 */
data class LiveTariff(
  val model: String,
  /** ISO 4217, «USD». */
  val currency: String,
  /** L'audio in entrata, al minuto (la pagina dei prezzi lo dice anche cosi'). */
  val audioInPerMinute: Long,
  /** L'audio in uscita, al minuto. */
  val audioOutPerMinute: Long,
  /** Per milione di token: per i consumi che il servizio dice in token. */
  val audioInPerMillion: Long,
  val audioOutPerMillion: Long,
  val textInPerMillion: Long,
  /** Il testo in uscita, ragionamento compreso. */
  val textOutPerMillion: Long,
  val verifiedOn: String,
  val source: String,
  /** Il servizio ha un livello gratuito per questo modello (DC-26). */
  val freeTier: Boolean = true,
  /** Nel livello gratuito i dati servono a migliorare i prodotti del servizio: l'avviso sulla privacy del foglio. */
  val freeTierImprovesProducts: Boolean = true,
  /** Per quanti giorni vale questa riga; null = quelli del listino che la contiene ([LiveTariffBook.maxAgeDays]). */
  val maxAgeDays: Int? = null,
)

/** Il listino viene dalla copia di serie del modulo ([LiveTariffBook.BUILT_IN]) o dalla configurazione remota dell'app. */
enum class LiveTariffOrigin { BuiltIn, Remote }

/**
 * P-65a · **Il listino dal vivo**: un prezzo per modello. Un prezzo vale [maxAgeDays] giorni (o quelli della sua riga,
 * [LiveTariff.maxAgeDays]) a contare da [LiveTariff.verifiedOn]: il giorno della lettura e' il primo, quindi con 120 giorni
 * l'ultimo valido e' il 120°, e il giorno dopo no. I giorni sono quelli del fuso del telefono. Dopo, o se manca, **la
 * sessione non si apre** ([LiveRefusal.NoPrice], «Non so quanto costa adesso»): mai un numero inventato.
 *
 * Chi lo aggiorna: l'app, dalla sua configurazione remota ([resolve]), quando il servizio cambia i prezzi. La copia di
 * serie si aggiorna con una versione dell'engine.
 */
class LiveTariffBook(
  val tariffs: List<LiveTariff>,
  val maxAgeDays: Int = DEFAULT_MAX_AGE_DAYS,
  val origin: LiveTariffOrigin = LiveTariffOrigin.BuiltIn,
) {
  init {
    require(maxAgeDays in 1..MAX_AGE_DAYS_CAP)
  }

  /**
   * Il prezzo di [model], solo se c'e' e non e' scaduto a [nowMillis] nel fuso [zone]. Una data di lettura nel futuro di
   * piu' di un giorno (un orologio indietro) non vale: nel dubbio si chiude.
   */
  fun valid(model: String, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): LiveTariff? {
    val tariff = tariffs.firstOrNull { it.model == model } ?: return null
    val verified = parseDate(tariff.verifiedOn) ?: return null
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val days = (tariff.maxAgeDays ?: maxAgeDays).toLong()
    return tariff.takeIf { today.isBefore(verified.plusDays(days)) && !verified.isAfter(today.plusDays(1)) }
  }

  override fun toString(): String = "LiveTariffBook(${tariffs.map { it.model }}, maxAgeDays=$maxAgeDays, $origin)"

  companion object {
    const val DEFAULT_MAX_AGE_DAYS = 120
    private const val MAX_AGE_DAYS_CAP = 366

    /** La pagina dei prezzi di Gemini (ai.google.dev/gemini-api/docs/pricing rimanda qui). */
    const val GEMINI_PRICING = "https://aistudio.google.com/docs/pricing"

    /**
     * La copia di serie, letta il 12/12/2026 su [GEMINI_PRICING] (livello a pagamento, per milione di token in USD): audio in
     * entrata 3,00 o 0,005 $/min, in uscita 12,00 o 0,018 $/min, testo 0,75 e 4,50. `gemini-3.8-live` ha la stessa riga
     * (con 3.8 Extended Thinking e 3.1 Flash Live Preview). Il livello gratuito c'e' («Free of charge») e i suoi dati
     * «migliorano i prodotti» di Google.
     */
    val BUILT_IN: LiveTariffBook = LiveTariffBook(
      listOf("gemini-4-live", "gemini-3.8-live").map { model ->
        LiveTariff(
          model = model,
          currency = "USD",
          audioInPerMinute = 5_000,
          audioOutPerMinute = 18_000,
          audioInPerMillion = 3_000_000,
          audioOutPerMillion = 12_000_000,
          textInPerMillion = 750_000,
          textOutPerMillion = 4_500_000,
          verifiedOn = "2026-12-12",
          source = GEMINI_PRICING,
        )
      },
    )

    /**
     * Il listino dalla configurazione remota, **validato**: null se qualcosa non torna (JSON rotto, una valuta che non e' di
     * tre lettere, un prezzo negativo o enorme, una data illeggibile, una fonte che non e' `https://`, un modello doppio).
     * Un listino a meta' non si usa: o tutto, o niente.
     *
     * ```json
     * {"maxAgeDays": 120, "tariffs": [{"model": "gemini-4-live", "currency": "USD", "audioInPerMinute": 5000,
     *   "audioOutPerMinute": 18000, "audioInPerMillion": 3000000, "audioOutPerMillion": 12000000,
     *   "textInPerMillion": 750000, "textOutPerMillion": 4500000, "verifiedOn": "2026-12-12",
     *   "source": "https://aistudio.google.com/docs/pricing", "freeTier": true, "freeTierImprovesProducts": true}]}
     * ```
     */
    fun parse(json: String): LiveTariffBook? {
      val root = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return null
      val maxAge = root["maxAgeDays"]?.let { (it as? JsonPrimitive)?.longOrNull ?: return null } ?: DEFAULT_MAX_AGE_DAYS.toLong()
      if (maxAge !in 1..MAX_AGE_DAYS_CAP) return null
      val items = root["tariffs"].asArray()
      if (items.isEmpty()) return null
      val tariffs = items.map { parseTariff(it as? JsonObject ?: return null)?.copy(maxAgeDays = maxAge.toInt()) ?: return null }
      if (tariffs.map { it.model }.toSet().size != tariffs.size) return null
      return LiveTariffBook(tariffs, maxAge.toInt(), LiveTariffOrigin.Remote)
    }

    /**
     * Il listino da usare. Se il remoto c'e' ed e' valido ([parse]), per ogni modello vale **la riga letta piu' di
     * recente** fra il remoto e [builtIn] (a pari data, il remoto); ogni riga tiene i suoi giorni di validita', cosi' il
     * `maxAgeDays` del remoto vale solo per le righe remote. Un remoto rotto, o piu' vecchio, non toglie la copia di serie.
     */
    fun resolve(remoteJson: String?, builtIn: LiveTariffBook = BUILT_IN): LiveTariffBook {
      val remote = remoteJson?.let(::parse) ?: return builtIn
      val serie = builtIn.tariffs.map { it.copy(maxAgeDays = it.maxAgeDays ?: builtIn.maxAgeDays) }
      val models = (remote.tariffs.map { it.model } + serie.map { it.model }).distinct()
      val merged = models.map { model ->
        val r = remote.tariffs.firstOrNull { it.model == model }
        val b = serie.firstOrNull { it.model == model }
        when {
          r == null -> b!!
          b == null -> r
          parseDate(b.verifiedOn)!!.isAfter(parseDate(r.verifiedOn)!!) -> b
          else -> r
        }
      }
      return LiveTariffBook(merged, builtIn.maxAgeDays, LiveTariffOrigin.Remote)
    }

    private fun parseTariff(o: JsonObject): LiveTariff? {
      fun price(key: String): Long? = (o[key] as? JsonPrimitive)?.longOrNull?.takeIf { it in 0..MAX_PRICE }
      fun flag(key: String): Boolean? = o[key]?.let { (it as? JsonPrimitive)?.booleanOrNull }
      val model = o["model"].string()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 120 } ?: return null
      val currency = o["currency"].string()?.takeIf { CURRENCY.matches(it) } ?: return null
      val verifiedOn = o["verifiedOn"].string()?.takeIf { parseDate(it) != null } ?: return null
      val source = o["source"].string()?.takeIf { it.startsWith("https://") && it.length <= 300 && ' ' !in it } ?: return null
      return LiveTariff(
        model = model,
        currency = currency,
        audioInPerMinute = price("audioInPerMinute") ?: return null,
        audioOutPerMinute = price("audioOutPerMinute") ?: return null,
        audioInPerMillion = price("audioInPerMillion") ?: return null,
        audioOutPerMillion = price("audioOutPerMillion") ?: return null,
        textInPerMillion = price("textInPerMillion") ?: return null,
        textOutPerMillion = price("textOutPerMillion") ?: return null,
        verifiedOn = verifiedOn,
        source = source,
        freeTier = if (o.containsKey("freeTier")) flag("freeTier") ?: return null else true,
        freeTierImprovesProducts = if (o.containsKey("freeTierImprovesProducts")) flag("freeTierImprovesProducts") ?: return null else true,
      )
    }

    private fun parseDate(text: String): LocalDate? =
      try {
        LocalDate.parse(text)
      } catch (_: DateTimeParseException) {
        null
      }

    private val CURRENCY = Regex("[A-Z]{3}")

    /** 1000 unita' (dollari) per milione di token o al minuto: nessun prezzo vero ci arriva vicino. */
    private const val MAX_PRICE = 1_000_000_000L
  }
}

/**
 * Quanto costa a stima, per il foglio della prima volta: [listenPerMinute] mentre si ascolta, [speakPerMinute] mentre Aria
 * parla (l'audio in uscita, piu' quello in entrata che il microfono continua a mandare), [forMinutes] minuti contando che
 * Aria parli il [speakingPercent] % del tempo. Micro-unita' di [currency]. [atLeast] vero: il contesto che il servizio
 * rilegge a ogni turno non e' nella stima (da verificare quanto pesa), quindi e' un «almeno».
 */
data class LiveEstimate(
  val currency: String,
  val listenPerMinute: Long,
  val speakPerMinute: Long,
  val minutes: Int,
  val speakingPercent: Int,
  val forMinutes: Long,
  val atLeast: Boolean = true,
)

/**
 * Cosa dice il foglio della prima volta (DC-26). [estimate] null = il costo non c'e' (la chiave e' gratuita); [costIfBilling]
 * vero = il costo vale solo «se la tua chiave ha la fatturazione attiva» (non lo sappiamo: le API non lo dicono);
 * [privacyFreeTier] vero = l'avviso «col livello gratuito Google puo' usare la voce per migliorare i suoi prodotti».
 */
data class LiveNotice(val estimate: LiveEstimate?, val costIfBilling: Boolean, val privacyFreeTier: Boolean)

object LiveCosts {
  /** La stima di [tariff] per [minutes] minuti, con Aria che parla il [speakingPercent] % del tempo (il 40 % della proposta). */
  fun estimate(tariff: LiveTariff, minutes: Int = 10, speakingPercent: Int = 40): LiveEstimate {
    require(minutes > 0 && speakingPercent in 0..100)
    val total = tariff.audioInPerMinute * minutes + tariff.audioOutPerMinute * minutes * speakingPercent / 100
    return LiveEstimate(
      currency = tariff.currency,
      listenPerMinute = tariff.audioInPerMinute,
      speakPerMinute = tariff.audioInPerMinute + tariff.audioOutPerMinute,
      minutes = minutes,
      speakingPercent = speakingPercent,
      forMinutes = total,
    )
  }

  /**
   * Il foglio della prima volta con DC-26. Lo stato della chiave e' quello che l'utente ha detto in «Chiavi»
   * ([AiKeyBilling]): le API di Gemini non dicono se una chiave ha la fatturazione.
   *
   * - [AiKeyBilling.Free]: niente costo, l'avviso sulla privacy;
   * - [AiKeyBilling.Billing]: il costo; l'avviso solo se [freeOnly] (chi l'ha acceso vuole saperlo comunque);
   * - [AiKeyBilling.BillingAssumed] e [AiKeyBilling.Unknown]: il costo «se la chiave ha la fatturazione» e l'avviso
   *   ([AiKeyBilling.BillingAssumed] conta a pagamento per i tetti, ma la privacy non si puo' dare per buona).
   */
  fun notice(tariff: LiveTariff, billing: AiKeyBilling, freeOnly: Boolean): LiveNotice {
    val estimate = estimate(tariff)
    val privacy = tariff.freeTier && tariff.freeTierImprovesProducts && (freeOnly || billing != AiKeyBilling.Billing)
    return when (billing) {
      AiKeyBilling.Free -> LiveNotice(null, costIfBilling = false, privacyFreeTier = tariff.freeTier && tariff.freeTierImprovesProducts)
      AiKeyBilling.Billing -> LiveNotice(estimate, costIfBilling = false, privacyFreeTier = privacy)
      AiKeyBilling.BillingAssumed, AiKeyBilling.Unknown -> LiveNotice(estimate, costIfBilling = tariff.freeTier, privacyFreeTier = privacy)
    }
  }

  /**
   * Il costo dei consumi in micro-unita': coi token per tipo se il servizio li ha detti ([LiveCertainty.REPORTED]), se no
   * dai ms di audio mandati e ricevuti.
   */
  internal fun cost(tariff: LiveTariff, usage: LiveUsage): Long =
    if (usage.certainty == LiveCertainty.REPORTED) {
      listOf(
        perMillion(usage.audioInTokens, tariff.audioInPerMillion), perMillion(usage.audioOutTokens, tariff.audioOutPerMillion),
        perMillion(usage.textInTokens, tariff.textInPerMillion), perMillion(usage.textOutTokens, tariff.textOutPerMillion),
      ).fold(0L, ::plus)
    } else {
      plus(mulDivCeil(usage.audioInMillis, tariff.audioInPerMinute, 60_000), mulDivCeil(usage.audioOutMillis, tariff.audioOutPerMinute, 60_000))
    }

  private fun perMillion(tokens: Long?, price: Long): Long = if (tokens == null || tokens <= 0) 0 else mulDivCeil(tokens, price, 1_000_000)

  /** a × b / d arrotondato verso l'alto (un conto onesto non sta sotto), senza traboccare: oltre `Long.MAX_VALUE` resta li'. */
  private fun mulDivCeil(a: Long, b: Long, d: Long): Long {
    if (a <= 0 || b <= 0) return 0
    val product = java.math.BigInteger.valueOf(a).multiply(java.math.BigInteger.valueOf(b))
    val (q, r) = product.divideAndRemainder(java.math.BigInteger.valueOf(d)).let { it[0] to it[1] }
    val result = if (r.signum() > 0) q.add(java.math.BigInteger.ONE) else q
    return if (result.bitLength() >= 63) Long.MAX_VALUE else result.toLong()
  }

  /** La somma che resta a `Long.MAX_VALUE` invece di traboccare. */
  internal fun plus(a: Long, b: Long): Long = if (a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b
}
