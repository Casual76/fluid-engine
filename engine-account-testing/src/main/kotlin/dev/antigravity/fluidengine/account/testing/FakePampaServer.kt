package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.sync.PampaAppSync
import dev.antigravity.fluidengine.account.sync.PampaHeaders
import dev.antigravity.fluidengine.account.sync.PampaServerCalls
import dev.antigravity.fluidengine.account.sync.PampaServerException
import java.io.IOException
import java.util.TreeMap
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** F10.9 · E-149 · Di chi e' un token per il server finto: l'account, l'app, gli ambiti e il telefono (per i limiti). */
data class FakeServerToken(val accountId: String, val packageName: String, val scopes: Set<String>, val device: String = "")

/**
 * F10.9 · E-149 · **Il server finto dell'account per le app**: `/v1/sync/{raccolta}` e `/v1/backups` come li dice il
 * contratto v1 (`routes.json`, `errors.json`, `examples.json`), in memoria e senza rete. E' un [PampaServerCalls]: si passa
 * a `PampaAppSync` e a `PampaBackupJob` di `engine-account-sync` al posto del cliente vero.
 *
 * ```kotlin
 * val store = FakeAccountStore()
 * val server = FakePampaServer(store)                  // i token li controlla lo Store finto
 * ```
 *
 * Il contratto che segue:
 * - ogni token si controlla con [tokens] (`401 unauthorized`) e per ambito (`403 forbidden`): `sync.data` per le raccolte
 *   dell'app, `sync.backup` per i backup; `places` e' dello Store;
 * - le righe stanno per account, app e raccolta: versione che cresce di uno, `baseVersion` atteso o conflitto, **la
 *   cancellazione e' definitiva** (una scrittura viva su una lapide torna come conflitto), una riga che non c'e' piu' torna
 *   come conflitto con versione 0, al piu' 40 modifiche per invio;
 * - la chiave d'idempotenza ripete la risposta per lo stesso corpo; con un corpo diverso e' `409 op_reused`;
 * - le lapidi restano [tombstoneMillis] (90 giorni): [purge] le toglie, e un cursore piu' vecchio dell'ultima tolta riceve
 *   `cursorExpired` (la rilettura `rescan=1` passa);
 * - lo spazio di un'app ha un tetto in **byte sigillati** ([perAppBytes], 20 MB): oltre, `507 quota_exceeded`;
 * - i backup: il numero dev'essere il successivo dell'ultimo, altrimenti `409 conflict` con `reason: "backup_order"`
 *   (`src/routes/backups.ts`); l'epoca nell'intestazione; al piu' [backupsPerDay] caricati e 20 letti al giorno
 *   (`429 rate_limited` con `retryAfter`); 5 MB a pacchetto (`413 too_large`); gli ultimi tre;
 * - i limiti al minuto per telefono di `routes.json` ([perMinuteLimits]): `429 rate_limited` con `retryAfter: 60`.
 *
 * Gli errori hanno lo stato e la frase di `errors.json` ([ERRORS]; una prova li confronta). I guasti: [offline]
 * (`IOException`), [failNext] (un errore alla prossima chiamata), [onBackupUpload] (un altro dispositivo che carica in
 * mezzo). [requests] dice cosa e' arrivato; [now] e' l'orologio.
 */
class FakePampaServer(
  private val tokens: (String) -> FakeServerToken?,
  @Volatile var now: Long = 1_795_000_000_000L,
  @Volatile var perAppBytes: Long = 20L * 1024 * 1024,
  @Volatile var backupsPerDay: Int = 10,
  @Volatile var tombstoneMillis: Long = 90L * 24 * 60 * 60 * 1000,
) : PampaServerCalls {
  /** I token di uno o piu' Store finti (i telefoni dello stesso account). */
  constructor(vararg stores: FakeAccountStore) : this({ token ->
    stores.firstNotNullOfOrNull { it.claims(token) }?.let { FakeServerToken(it.accountId, it.packageName, it.scopes, it.device) }
  })

  /** Una riga com'e' sul server. [ciphertext] e' il campo del contratto: base64url della busta, che il server non apre. */
  class Row(val recordId: String, val version: Long, val deleted: Boolean, val keyVersion: Int, val ciphertext: String?, val seq: Long, val deletedAt: Long = 0) {
    /** I byte sigillati (la busta), quelli che contano per il tetto. */
    val bytes: Long get() = ciphertext?.let { runCatching { PampaBase64.decode(it).size.toLong() }.getOrDefault(it.length.toLong()) } ?: 0L
  }

  /** Un backup com'e' sul server: un blob che non sa aprire. */
  class Backup(val n: Long, val epoch: Int, val bytes: ByteArray, val createdAt: Long)

  private class Collection {
    val rows = LinkedHashMap<String, Row>()
    var seq = 0L
    var purgedThrough = 0L
    val replies = HashMap<String, Pair<String, JsonObject>>()
  }

  private val collections = HashMap<Triple<String, String, String>, Collection>()
  private val backups = HashMap<Pair<String, String>, TreeMap<Long, Backup>>()
  private val perDay = HashMap<String, Int>()
  private val perMinute = HashMap<String, Int>()
  private val pending = ArrayDeque<PampaServerException>()
  private val _requests = ArrayList<String>()

  @Volatile var offline = false

  /** I limiti al minuto per telefono (`routes.json`, `perMinute`). Vuoto: nessun limite. */
  @Volatile var perMinuteLimits: Map<String, Int> = mapOf(
    "GET /v1/sync" to 60,
    "POST /v1/sync" to 60,
    "GET /v1/backups" to 20,
  )

  /** Chiamato all'inizio di ogni `PUT /v1/backups/{n}`, col numero: per far passare prima un altro dispositivo. */
  @Volatile var onBackupUpload: ((Long) -> Unit)? = null

  /** Le richieste arrivate, come `METODO /percorso` (senza la query). */
  val requests: List<String> get() = synchronized(this) { _requests.toList() }

  /** La prossima chiamata risponde con l'errore [code] di `errors.json` (con [reason] se c'e'). */
  fun failNext(code: String, reason: String? = null, retryAfterSeconds: Long? = null) = synchronized(this) {
    pending += fault(code, reason, retryAfterSeconds)
  }

  /** Le righe di una raccolta, in ordine di scrittura. */
  fun rows(accountId: String, packageName: String, collection: String): List<Row> = synchronized(this) {
    collections[Triple(accountId, packageName, collection)]?.rows?.values?.sortedBy { it.seq }.orEmpty()
  }

  /** I backup di un'app, dal piu' vecchio. */
  fun backups(accountId: String, packageName: String): List<Backup> = synchronized(this) {
    backups[accountId to packageName]?.values?.toList().orEmpty()
  }

  /** Mette un backup come se l'avesse caricato un altro dispositivo. */
  fun putBackup(accountId: String, packageName: String, n: Long, epoch: Int, bytes: ByteArray) = synchronized(this) {
    backups.getOrPut(accountId to packageName) { TreeMap() }[n] = Backup(n, epoch, bytes, now)
  }

  /** Copia una riga da una raccolta a un'altra, come farebbe un server che imbroglia (K4). */
  fun moveRow(from: Triple<String, String, String>, to: Triple<String, String, String>, recordId: String) = synchronized(this) {
    val row = collections[from]?.rows?.get(recordId) ?: error("nessuna riga $recordId")
    val target = collections.getOrPut(to) { Collection() }
    target.rows[recordId] = Row(recordId, row.version, row.deleted, row.keyVersion, row.ciphertext, ++target.seq, row.deletedAt)
  }

  /** Il lavoro di ogni notte: toglie le lapidi piu' vecchie di [tombstoneMillis]. Risponde quante. */
  fun purge(): Int = synchronized(this) {
    var removed = 0
    for (c in collections.values) {
      val old = c.rows.values.filter { it.deleted && now - it.deletedAt >= tombstoneMillis }
      for (r in old) {
        c.rows.remove(r.recordId)
        c.purgedThrough = maxOf(c.purgedThrough, r.seq)
        removed++
      }
    }
    removed
  }

  /** Un nuovo giorno: i limiti del giorno ripartono da zero. */
  fun newDay() = synchronized(this) { perDay.clear() }

  override fun serverNow(): Long = now

  override suspend fun call(method: String, path: String, json: JsonObject?, token: String?, headers: Map<String, String>): JsonObject =
    synchronized(this) {
      val (route, query) = enter(method, path)
      val claims = authorize(token)
      when {
        method == "GET" && route == "/v1/backups" -> {
          limitMinute(claims, "GET /v1/backups")
          listBackups(claims)
        }
        method == "GET" && route.startsWith("/v1/sync/") -> {
          limitMinute(claims, "GET /v1/sync")
          pull(collectionOf(claims, route), query)
        }
        method == "POST" && route.startsWith("/v1/sync/") -> {
          limitMinute(claims, "POST /v1/sync")
          push(claims, collectionOf(claims, route), json, headers[PampaHeaders.IDEMPOTENCY_KEY])
        }
        else -> throw fault("not_found")
      }
    }

  override suspend fun upload(method: String, path: String, bytes: ByteArray, token: String, headers: Map<String, String>): JsonObject {
    val n = Regex("/v1/backups/(\\d+)").matchEntire(path)?.groupValues?.get(1)?.toLong()
    if (method == "PUT" && n != null) onBackupUpload?.invoke(n)
    return synchronized(this) {
      val (route, _) = enter(method, path)
      val claims = authorize(token)
      if (method != "PUT" || n == null || route != "/v1/backups/$n") throw fault("not_found")
      if ("sync.backup" !in claims.scopes) throw fault("forbidden")
      val epoch = headers[PampaHeaders.BACKUP_EPOCH]?.toIntOrNull() ?: throw fault("bad_request")
      if (bytes.size > 5 * 1024 * 1024) throw fault("too_large")
      limitDay(claims, "PUT /v1/backups", backupsPerDay)
      val list = backups.getOrPut(claims.accountId to claims.packageName) { TreeMap() }
      val expected = (if (list.isEmpty()) 0L else list.lastKey()) + 1
      if (n != expected) throw fault("conflict", BACKUP_ORDER)
      list[n] = Backup(n, epoch, bytes.copyOf(), now)
      while (list.size > 3) list.pollFirstEntry()
      buildJsonObject { put("n", n); put("size", bytes.size) }
    }
  }

  override suspend fun download(path: String, token: String): ByteArray = synchronized(this) {
    val (route, _) = enter("GET", path)
    val claims = authorize(token)
    val n = Regex("/v1/backups/(\\d+)").matchEntire(route)?.groupValues?.get(1)?.toLong() ?: throw fault("not_found")
    if ("sync.backup" !in claims.scopes) throw fault("forbidden")
    limitDay(claims, "GET /v1/backups/{n}", 20)
    backups[claims.accountId to claims.packageName]?.get(n)?.bytes?.copyOf() ?: throw fault("not_found")
  }

  // ── Le rotte ─────────────────────────────────────────────────────────────────────────────────────────────────────

  private fun enter(method: String, path: String): Pair<String, Map<String, String>> {
    val route = path.substringBefore('?')
    _requests += "$method $route"
    if (offline) throw IOException("rete finta spenta")
    pending.removeFirstOrNull()?.let { throw it }
    val query = path.substringAfter('?', "").split('&').filter { it.contains('=') }.associate { it.substringBefore('=') to it.substringAfter('=') }
    return route to query
  }

  private fun authorize(token: String?): FakeServerToken = token?.let(tokens) ?: throw fault("unauthorized")

  private fun limitMinute(claims: FakeServerToken, route: String) {
    val max = perMinuteLimits[route] ?: return
    val key = "${claims.device}|$route|${now / 60_000}"
    val used = perMinute[key] ?: 0
    if (used >= max) throw fault("rate_limited", retryAfterSeconds = 60)
    perMinute[key] = used + 1
  }

  private fun limitDay(claims: FakeServerToken, route: String, max: Int) {
    val key = "${claims.accountId}|${claims.packageName}|$route|${now / 86_400_000}"
    val used = perDay[key] ?: 0
    if (used >= max) throw fault("rate_limited", retryAfterSeconds = 3600)
    perDay[key] = used + 1
  }

  private fun collectionOf(claims: FakeServerToken, route: String): Collection {
    val name = route.removePrefix("/v1/sync/")
    if (!PampaAppSync.COLLECTION.matches(name)) throw fault("bad_request")
    val scope = if (name == PampaAppSync.STORE_COLLECTION) "sync.places" else "sync.data"
    if (scope !in claims.scopes) throw fault("forbidden")
    return collections.getOrPut(Triple(claims.accountId, claims.packageName, name)) { Collection() }
  }

  private fun pull(c: Collection, query: Map<String, String>): JsonObject {
    val since = query["since"]?.toLongOrNull() ?: 0L
    val rescan = query["rescan"] == "1"
    if (!rescan && since in 1 until c.purgedThrough) return buildJsonObject { put("cursorExpired", true) }
    val limit = (query["limit"]?.toIntOrNull() ?: 500).coerceIn(1, 500)
    val after = c.rows.values.filter { it.seq > since }.sortedBy { it.seq }
    val page = after.take(limit)
    val more = after.size > page.size
    return buildJsonObject {
      putJsonArray("records") { for (r in page) addJsonObject { row(r) } }
      if (more) put("next", page.last().seq) else put("next", null as String?)
      put("checkpoint", maxOf(c.seq, c.purgedThrough))
    }
  }

  private fun JsonObjectBuilder.row(r: Row) {
    put("recordId", r.recordId)
    put("version", r.version)
    put("deleted", r.deleted)
    put("keyVersion", r.keyVersion)
    put("seq", r.seq)
    if (r.ciphertext != null) put("ciphertext", r.ciphertext)
  }

  private fun push(claims: FakeServerToken, c: Collection, json: JsonObject?, key: String?): JsonObject {
    if (key == null) throw fault("bad_request")
    val body = json?.toString() ?: ""
    c.replies[key]?.let { (sameBody, reply) -> if (sameBody == body) return reply else throw fault("op_reused") }
    val changes = (json?.get("changes") as? JsonArray) ?: throw fault("bad_request")
    if (changes.size !in 1..40) throw fault("bad_request")
    val parsed = changes.map { e ->
      val o = e as? JsonObject ?: throw fault("bad_request")
      Change(
        (o["recordId"] as? JsonPrimitive)?.content ?: throw fault("bad_request"),
        (o["baseVersion"] as? JsonPrimitive)?.longOrNull ?: throw fault("bad_request"),
        (o["deleted"] as? JsonPrimitive)?.booleanOrNull ?: false,
        ((o["keyVersion"] as? JsonPrimitive)?.longOrNull ?: throw fault("bad_request")).toInt(),
        (o["ciphertext"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
      )
    }
    // Il tetto dello spazio dell'app, in byte sigillati: tutte le sue raccolte, con le righe nuove al posto di quelle
    // che sostituiscono. Se il gruppo sfora non passa nessuna.
    val used = collections.filterKeys { it.first == claims.accountId && it.second == claims.packageName }.values
      .sumOf { col -> col.rows.values.sumOf { it.bytes } }
    val adding = parsed.sumOf { ch ->
      val fresh = Row(ch.recordId, 0, ch.deleted, ch.keyVersion, if (ch.deleted) null else ch.ciphertext, 0)
      fresh.bytes - (c.rows[ch.recordId]?.bytes ?: 0L)
    }
    if (adding > 0 && used + adding > perAppBytes) throw fault("quota_exceeded")
    val accepted = ArrayList<Pair<String, Long>>()
    val conflicts = ArrayList<Row>()
    for (ch in parsed) {
      val row = c.rows[ch.recordId]
      val current = row?.version ?: 0L
      when {
        row == null && ch.baseVersion > 0 -> conflicts += Row(ch.recordId, 0, true, ch.keyVersion, null, c.seq)
        row != null && row.deleted && !ch.deleted -> conflicts += row
        ch.baseVersion != current -> conflicts += row!!
        else -> {
          val r = Row(ch.recordId, current + 1, ch.deleted, ch.keyVersion, if (ch.deleted) null else ch.ciphertext, ++c.seq, if (ch.deleted) now else 0)
          c.rows[ch.recordId] = r
          accepted += r.recordId to r.version
        }
      }
    }
    val reply = buildJsonObject {
      put("seq", c.seq)
      putJsonArray("accepted") { for ((id, v) in accepted) addJsonObject { put("recordId", id); put("version", v) } }
      putJsonArray("applied") {}
      putJsonArray("conflicts") { for (r in conflicts) addJsonObject { row(r) } }
    }
    c.replies[key] = body to reply
    return reply
  }

  private class Change(val recordId: String, val baseVersion: Long, val deleted: Boolean, val keyVersion: Int, val ciphertext: String?)

  private fun listBackups(claims: FakeServerToken): JsonObject {
    if ("sync.backup" !in claims.scopes) throw fault("forbidden")
    return buildJsonObject {
      putJsonArray("backups") {
        for (b in backups[claims.accountId to claims.packageName]?.values.orEmpty()) addJsonObject {
          put("package", claims.packageName)
          put("n", b.n)
          put("epoch", b.epoch)
          put("size", b.bytes.size)
          put("createdAt", b.createdAt)
        }
      }
    }
  }

  private fun fault(code: String, reason: String? = null, retryAfterSeconds: Long? = null): PampaServerException {
    val (status, message) = ERRORS[code] ?: error("codice fuori dal contratto: $code")
    return PampaServerException(status, code, message, reason, retryAfterSeconds)
  }

  companion object {
    /** Il motivo di `409 conflict` per un numero di backup che non e' il successivo (`src/routes/backups.ts`). */
    const val BACKUP_ORDER = "backup_order"

    /**
     * I codici d'errore che il finto usa, con lo stato e la frase di `contract/v1/errors.json` (una prova li confronta col
     * file). I motivi (`reason`) il contratto non li elenca: `backup_order` e' un motivo di `conflict`.
     */
    val ERRORS: Map<String, Pair<Int, String>> = mapOf(
      "bad_request" to (400 to "La richiesta non è valida."),
      "unauthorized" to (401 to "Accesso scaduto. Riprova."),
      "forbidden" to (403 to "Questa azione non è permessa."),
      "app_disconnected" to (403 to "Quest'app è scollegata dall'Account Pampa."),
      "not_found" to (404 to "Non trovato."),
      "op_reused" to (409 to "Questo identificativo di operazione è già stato usato con un contenuto diverso."),
      "conflict" to (409 to "C'è un conflitto con lo stato attuale. Riprova."),
      "too_large" to (413 to "La richiesta è troppo grande."),
      "rate_limited" to (429 to "Troppi tentativi. Riprova fra poco."),
      "internal" to (500 to "Qualcosa è andato storto. Riprova più tardi."),
      "unavailable" to (503 to "Il servizio non è raggiungibile. Riprova più tardi."),
      "quota_exceeded" to (507 to "Lo spazio di quest'app è finito."),
      "storage_full" to (507 to "Lo spazio di Pampa è pieno, riprova più tardi."),
    )
  }
}
