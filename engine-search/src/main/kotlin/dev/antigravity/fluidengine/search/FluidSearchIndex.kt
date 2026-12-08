package dev.antigravity.fluidengine.search

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.SystemClock
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.PriorityQueue
import java.util.TreeMap
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * L'indice di ricerca sul telefono (F8.22, `indice-ricerca`), come Core Spotlight per i dati di un'app: documenti con
 * campi e pesi ([FluidSearchSchema]), la ricerca che tollera gli errori di battitura e trova gli inizi di parola,
 * l'italiano (accenti, apostrofi, plurali), l'ordine per pertinenza e i pezzi di testo con le parole evidenziate.
 *
 * **Dove sta.** Un file SQLite privato dell'app, in `noBackupFilesDir/fluid-search/<nome>.db` (fuori dai backup: e' una
 * copia dei dati, si rifa'). Le parole stanno in una tabella **FTS4**, che c'e' nel SQLite di ogni Android (FTS5 no: non
 * e' garantito); l'analisi della lingua, l'ordine (BM25F) e i pezzi evidenziati sono dell'engine. La scelta contro
 * AppSearch, con le misure, sta nella scheda del modulo (`moduli/search.md`).
 *
 * **I dati sensibili.** Con un [FluidSearchCipher] (la cassaforte di `engine-vault`) il testo conservato, le domande
 * recenti e i vettori si chiudono sul disco, e i campi [FluidSearchField.sensitive] entrano come impronte con chiave.
 *
 * **I fili.** Ogni chiamata e' `suspend` e lavora su `Dispatchers.IO`, una alla volta. I risultati sono valori immutabili:
 * si mettono interi in uno stato di Compose dal filo principale (regola F7.21).
 *
 * **Il significato.** [search] con [FluidSearchQuery.meaning] cerca anche fra i vettori che l'indice conserva
 * ([pendingMeaning] e [putMeaning], che `FluidSemanticIndexer` riempie a pezzi, in carica).
 */
class FluidSearchIndex private constructor(
  val schema: FluidSearchSchema,
  private val db: SQLiteDatabase,
  private val file: File?,
  private val cipher: FluidSearchCipher?,
  /** Il nome dell'indice (quello del file). */
  val name: String,
) : Closeable {

  private val mutex = Mutex()
  // Un filo solo per l'indice: le transazioni di SQLite su Android sono del filo che le apre, e una scrittura che
  // sospende (la cassaforte che cifra) deve riprendere sullo stesso filo, o la transazione resta a meta' e si blocca.
  private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "fluid-search-$name").apply { isDaemon = true } }
  private val dispatcher = thread.asCoroutineDispatcher()
  private val weights = FloatArray(schema.fields.size) { schema.fields[it].weight }
  private var blind: BlindTerms? = null
  private var vocabularyCache: MemoryVocabulary? = null
  private var vectorCache: VectorMatrix? = null
  // Le lunghezze delle colonne per BM25F: le parole e i documenti con quella colonna piena.
  private val colTokens = LongArray(schema.fields.size)
  private val colDocs = LongArray(schema.fields.size)
  private val _generation = MutableStateFlow(0L)
  @Volatile private var closed = false

  /**
   * Cambia a ogni scrittura: chi mostra dei risultati la osserva e rifa' la domanda (una nota cambiata mentre si cerca
   * cambia la lista).
   */
  val generation: StateFlow<Long> = _generation.asStateFlow()

  /**
   * Vero se all'apertura l'indice di prima e' stato buttato: lo schema era cambiato ([FluidSearchSchema.version] o i
   * campi), il formato era vecchio, o la chiave della cassaforte non c'era piu'. L'app allora rimanda tutto (i segni delle
   * sorgenti sono ripartiti da capo da soli).
   */
  var rebuilt: Boolean = false
    private set

  /** Le misure dell'indice adesso. */
  class Stats(val documents: Int, val words: Int, val vectors: Int, val bytes: Long)

  private fun check() = check(!closed) { "FluidSearchIndex($name) e' chiuso" }

  private suspend fun <T> locked(block: suspend () -> T): T {
    // R3: un indice chiuso lo dice subito («e' chiuso»). Dopo close() il filo dell'indice non c'e' piu': senza questo
    // controllo la chiamata finiva con un annullo («The task was rejected»), che chi chiama scambia per un'attesa
    // interrotta, e la pagina della ricerca taceva lasciando i risultati di prima.
    check()
    return withContext(dispatcher) { mutex.withLock { check(); block() } }
  }

  private suspend fun prepare() {
    db.execSQL("CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, value BLOB)")
    val fingerprint = "$Format|${schema.fingerprint}"
    val current = metaText("schema")
    if (current != fingerprint) {
      if (current != null) rebuilt = true
      dropAll()
      createTables()
      setMetaText("schema", fingerprint)
    }
    upgradeTables()
    loadColumnStats()
    if (cipher != null) {
      blind = try {
        val sealed = meta("blind")
        val key = if (sealed == null) {
          ByteArray(32).also { SecureRandom().nextBytes(it) }.also { setMeta("blind", cipher.seal(it, associated("blind"))) }
        } else {
          cipher.open(sealed, associated("blind"))
        }
        BlindTerms(key)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // La chiave della cassaforte non apre piu' l'indice (telefono nuovo, Keystore azzerato): si riparte vuoti. Una
        // sezione solo chiusa (all'impronta) invece non si svuota: l'errore arriva all'app, che la apre e riprova.
        if (!cipher.isLost(e)) {
          close()
          throw e
        }
        rebuilt = true
        dropAll()
        createTables()
        setMetaText("schema", fingerprint)
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        setMeta("blind", cipher.seal(key, associated("blind")))
        BlindTerms(key)
      }
    }
  }

  private fun createTables() {
    db.execSQL(
      "CREATE TABLE IF NOT EXISTS docs(rid INTEGER PRIMARY KEY, id TEXT NOT NULL UNIQUE, kind TEXT NOT NULL, ts INTEGER, " +
        "boost REAL NOT NULL, link TEXT, stored BLOB, forms TEXT, lens TEXT, semkey TEXT, veckey TEXT, size INTEGER)",
    )
    db.execSQL("CREATE INDEX IF NOT EXISTS docs_kind ON docs(kind)")
    val columns = schema.fields.indices.joinToString(", ") { "f$it" }
    // Gli inizi di 2, 3 e 4 lettere hanno un indice loro: «ri», «riu», «riun» non scorrono tutto il vocabolario.
    db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS fts USING fts4($columns, prefix=\"2,3,4\")")
    db.execSQL("CREATE TABLE IF NOT EXISTS forms(form TEXT PRIMARY KEY, stem TEXT NOT NULL, display TEXT NOT NULL, n INTEGER NOT NULL)")
    db.execSQL("CREATE TABLE IF NOT EXISTS vectors(rid INTEGER NOT NULL, chunk INTEGER NOT NULL, dims INTEGER NOT NULL, data BLOB NOT NULL, PRIMARY KEY(rid, chunk))")
    upgradeTables()
  }

  /**
   * F8.30 · Le parti dei filtri (la dimensione, i metadati esatti, gli indici di data e dimensione) in un indice di prima:
   * si aggiungono senza rifarlo. I documenti di prima restano, senza dimensione e senza metadati (l'app li rimanda quando
   * cambiano, o tutti se vuole i filtri anche su di loro).
   */
  private fun upgradeTables() {
    val columns = db.rawQuery("PRAGMA table_info(docs)", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(1)) } }
    if ("size" !in columns) db.execSQL("ALTER TABLE docs ADD COLUMN size INTEGER")
    db.execSQL("CREATE TABLE IF NOT EXISTS attrs(rid INTEGER NOT NULL, key TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(rid, key, value))")
    db.execSQL("CREATE INDEX IF NOT EXISTS attrs_key_value_rid ON attrs(key, value, rid)")
    db.execSQL("DROP INDEX IF EXISTS attrs_value")
    db.execSQL("CREATE INDEX IF NOT EXISTS docs_ts ON docs(ts)")
    db.execSQL("CREATE INDEX IF NOT EXISTS docs_size ON docs(size)")
  }

  private fun dropAll() {
    db.execSQL("DROP TABLE IF EXISTS docs")
    db.execSQL("DROP TABLE IF EXISTS fts")
    db.execSQL("DROP TABLE IF EXISTS forms")
    db.execSQL("DROP TABLE IF EXISTS vectors")
    db.execSQL("DROP TABLE IF EXISTS attrs")
    db.execSQL("DELETE FROM meta")
    vocabularyCache = null
    vectorCache = null
    colTokens.fill(0)
    colDocs.fill(0)
  }

  private fun loadColumnStats() {
    colTokens.fill(0)
    colDocs.fill(0)
    metaText("colstats")?.split(';')?.forEachIndexed { i, pair ->
      if (i >= colTokens.size) return@forEachIndexed
      val (t, d) = pair.split(',').let { (it.getOrNull(0)?.toLongOrNull() ?: 0L) to (it.getOrNull(1)?.toLongOrNull() ?: 0L) }
      colTokens[i] = t
      colDocs[i] = d
    }
  }

  private fun saveColumnStats() =
    setMetaText("colstats", colTokens.indices.joinToString(";") { "${colTokens[it]},${colDocs[it]}" })

  private fun addLengths(lens: String?, sign: Int) {
    if (lens.isNullOrEmpty()) return
    lens.split(',').forEachIndexed { i, v ->
      val n = v.toLongOrNull() ?: return@forEachIndexed
      if (i >= colTokens.size || n == 0L) return@forEachIndexed
      colTokens[i] += sign * n
      colDocs[i] += sign.toLong()
    }
  }

  /** La lunghezza media di ogni colonna fra i documenti che la hanno piena (almeno 1). */
  private fun averages(): FloatArray = FloatArray(colTokens.size) { i ->
    if (colDocs[i] <= 0) 1f else (colTokens[i].toFloat() / colDocs[i]).coerceAtLeast(1f)
  }

  private fun associated(what: String): ByteArray = "fs1|$name|$what".toByteArray(Charsets.UTF_8)

  private fun meta(key: String): ByteArray? =
    db.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { if (it.moveToFirst()) it.getBlob(0) else null }

  private fun setMeta(key: String, value: ByteArray?) {
    if (value == null) {
      db.delete("meta", "key = ?", arrayOf(key))
    } else {
      db.insertWithOnConflict("meta", null, ContentValues().apply { put("key", key); put("value", value) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
  }

  private fun metaText(key: String): String? = meta(key)?.toString(Charsets.UTF_8)
  private fun setMetaText(key: String, value: String?) = setMeta(key, value?.toByteArray(Charsets.UTF_8))

  // --- Le scritture ---------------------------------------------------------------------------------------------

  /** Mette (o sostituisce) i documenti, tutti insieme. */
  suspend fun put(documents: List<FluidSearchDocument>) {
    if (documents.isEmpty()) return
    locked { write { documents.forEach { putOne(it, this) } } }
  }

  /** Mette (o sostituisce) un documento. */
  suspend fun put(document: FluidSearchDocument): Unit = put(listOf(document))

  /** Toglie i documenti con questi id (quelli che non ci sono si ignorano). */
  suspend fun delete(ids: Collection<String>) {
    if (ids.isEmpty()) return
    locked { write { ids.forEach { deleteOne(it, this) } } }
  }

  /**
   * Toglie i documenti che passano [kinds] e [attributes] in una transazione, senza leggere il testo conservato.
   * I filtri hanno la stessa semantica di [FluidSearchQuery]: un tipo fra [kinds] (se non e' vuoto) e, per ogni nome di
   * [attributes] con dei valori, almeno uno di quei valori; un nome con l'insieme vuoto non filtra.
   * Restituisce quanti documenti ha tolto. I segni delle sorgenti restano validi.
   *
   * R36-B · **Serve almeno un filtro**: con [kinds] vuoto e nessun nome di [attributes] con dei valori lancia
   * `IllegalArgumentException` e non tocca niente. Svuotare l'indice cosi' lascerebbe i segni delle sorgenti avanti, e le
   * sorgenti non rimanderebbero piu' i documenti tolti: per svuotare tutto c'e' [deleteAll], che fa ripartire anche i
   * segni. Liste lunghe di valori o di tipi vanno bene: si leggono a blocchi di 500, sotto il tetto di 999 argomenti di
   * SQLite dei telefoni da Android 8 ad Android 11 (API 26–30).
   */
  suspend fun deleteMatching(
    kinds: Set<String> = emptySet(),
    attributes: Map<String, Set<String>> = emptyMap(),
  ): Int {
    require(kinds.isNotEmpty() || attributes.values.any { it.isNotEmpty() }) {
      "FluidSearchIndex($name): deleteMatching senza filtri; per svuotare l'indice c'e' deleteAll"
    }
    return locked { deleteMatchingLocked(kinds, attributes) }
  }

  private suspend fun deleteMatchingLocked(kinds: Set<String>, attributes: Map<String, Set<String>>): Int {
    var deleted = 0
    write {
      val rids = ArrayList<Long>()
      val formCounts = HashMap<String, Int>()
      forEachDeletable(kinds, attributes) { rid, forms, lens ->
        rids += rid
        addLengths(lens, -1)
        for (form in forms.orEmpty().splitToSequence(' ')) {
          if (form.isNotEmpty()) formCounts[form] = (formCounts[form] ?: 0) + 1
        }
      }
      db.compileStatement("UPDATE forms SET n = n - ? WHERE form = ?").use { st ->
        for ((form, count) in formCounts) {
          st.bindLong(1, count.toLong())
          st.bindString(2, form)
          st.executeUpdateDelete()
          decremented(form)
        }
      }
      for (chunk in rids.chunked(SqlChunk)) {
        val args = chunk.map(Long::toString).toTypedArray()
        val placeholders = placeholders(args.size)
        db.delete("fts", "docid IN ($placeholders)", args)
        db.delete("vectors", "rid IN ($placeholders)", args)
        db.delete("attrs", "rid IN ($placeholders)", args)
        deleted += db.delete("docs", "rid IN ($placeholders)", args)
      }
    }
    return deleted
  }

  /**
   * R36-B · I documenti che [deleteMatching] toglie (rid, forme, lunghezze), letti a blocchi di [SqlChunk] argomenti:
   * prima i rid di ogni nome di [attributes] (un blocco di valori per domanda, l'unione dei blocchi, l'intersezione fra i
   * nomi), poi le righe dei documenti per blocchi di rid col filtro dei tipi in memoria; senza metadati, le righe per
   * blocchi di tipi. Nessuna domanda supera [SqliteMaxArgs].
   */
  private inline fun forEachDeletable(
    kinds: Set<String>,
    attributes: Map<String, Set<String>>,
    visit: (rid: Long, forms: String?, lens: String?) -> Unit,
  ) {
    var candidates: Set<Long>? = null
    for ((key, values) in attributes) {
      if (values.isEmpty()) continue
      val previous = candidates
      val found = HashSet<Long>()
      for (chunk in values.chunked(SqlChunk)) {
        boundedQuery("SELECT rid FROM attrs WHERE key = ? AND value IN (${placeholders(chunk.size)})", listOf(key) + chunk) { c ->
          while (c.moveToNext()) {
            val rid = c.getLong(0)
            if (previous == null || rid in previous) found += rid
          }
        }
      }
      if (found.isEmpty()) return
      candidates = found
    }
    val rids = candidates
    if (rids == null) {
      for (chunk in kinds.chunked(SqlChunk)) {
        boundedQuery("SELECT rid, forms, lens FROM docs WHERE kind IN (${placeholders(chunk.size)})", chunk) { c ->
          while (c.moveToNext()) visit(c.getLong(0), c.getString(1), c.getString(2))
        }
      }
      return
    }
    for (chunk in rids.chunked(SqlChunk)) {
      boundedQuery("SELECT rid, kind, forms, lens FROM docs WHERE rid IN (${placeholders(chunk.size)})", chunk.map(Long::toString)) { c ->
        while (c.moveToNext()) {
          if (kinds.isEmpty() || c.getString(1) in kinds) visit(c.getLong(0), c.getString(2), c.getString(3))
        }
      }
    }
  }

  /**
   * R36-B · Una domanda con al piu' [SqliteMaxArgs] argomenti: oltre, lancia prima di arrivare a SQLite, anche dove il
   * SQLite del telefono (o delle prove) ne accetterebbe di piu'. Cosi' una lista non spezzata si vede subito, non solo
   * sui telefoni da Android 8 ad Android 11.
   */
  private inline fun boundedQuery(sql: String, args: List<String>, read: (Cursor) -> Unit) {
    check(args.size <= SqliteMaxArgs) { "FluidSearchIndex($name): ${args.size} argomenti in una domanda, oltre $SqliteMaxArgs" }
    db.rawQuery(sql, args.toTypedArray()).use(read)
  }

  /** Svuota l'indice (lo schema e la chiave restano). I segni delle sorgenti ripartono da capo. */
  suspend fun deleteAll(): Unit = locked {
    write(clearVocabulary = true) {
      db.execSQL("DELETE FROM docs")
      db.execSQL("DELETE FROM fts")
      db.execSQL("DELETE FROM forms")
      db.execSQL("DELETE FROM vectors")
      db.execSQL("DELETE FROM attrs")
      db.execSQL("DELETE FROM meta WHERE key LIKE 'cursor:%'")
      colTokens.fill(0)
      colDocs.fill(0)
    }
  }

  /**
   * Applica un pezzo di modifiche di una sorgente e ne salva il segno, **nella stessa transazione** (F8.22,
   * «l'aggiornamento a pezzi»): o tutto o niente. [sourceId] distingue le sorgenti dello stesso indice.
   */
  suspend fun apply(sourceId: String, changes: FluidSearchChanges): Unit = locked {
    write {
      changes.deletes.forEach { deleteOne(it, this) }
      changes.upserts.forEach { putOne(it, this) }
      setMetaText("cursor:$sourceId", changes.cursor)
    }
  }

  /** Il segno da cui riprende la sorgente [sourceId] (null: da capo). */
  suspend fun cursor(sourceId: String): String? = locked { metaText("cursor:$sourceId") }

  private class FormChanges(trackVocabulary: Boolean) {
    val touched = if (trackVocabulary) HashSet<String>() else null
    val reduced = HashSet<String>()

    fun decremented(form: String) {
      reduced.add(form)
      touched?.add(form)
    }
  }

  private suspend fun write(clearVocabulary: Boolean = false, block: suspend FormChanges.() -> Unit) {
    val vocabulary = vocabularyCache
    val changes = FormChanges(vocabulary != null && !clearVocabulary)
    db.beginTransaction()
    val updated = try {
      try {
        changes.block()
        for (chunk in changes.reduced.chunked(SqlChunk)) {
          db.delete("forms", "n <= 0 AND form IN (${placeholders(chunk.size)})", chunk.toTypedArray())
        }
        // Legge solo le forme cambiate. Applica la riconciliazione in memoria dopo il commit.
        val entries = changes.touched?.chunked(SqlChunk)?.flatMap { chunk ->
          readVocabulary("WHERE form IN (${placeholders(chunk.size)})", chunk.toTypedArray())
        }.orEmpty()
        saveColumnStats()
        db.setTransactionSuccessful()
        entries
      } finally {
        db.endTransaction()
      }
    } catch (e: Throwable) {
      loadColumnStats()
      throw e
    }
    if (vocabulary != null) {
      if (clearVocabulary) vocabulary.clear()
      changes.touched?.forEach { vocabulary.remove(it) }
      updated.forEach { vocabulary.put(it) }
    }
    vectorCache = null
    _generation.value = _generation.value + 1
  }

  private suspend fun putOne(doc: FluidSearchDocument, changes: FormChanges) {
    val unknown = doc.fields.keys.filter { schema.field(it) == null }
    require(unknown.isEmpty()) { "FluidSearchIndex($name): campi che lo schema non ha: $unknown" }
    val existing = db.rawQuery("SELECT rid, forms, semkey, lens FROM docs WHERE id = ?", arrayOf(doc.id)).use {
      if (it.moveToFirst()) Triple(it.getLong(0), it.getString(1), it.getString(2)) to it.getString(3) else null
    }
    val columns = arrayOfNulls<String>(schema.fields.size)
    val forms = LinkedHashMap<String, SearchToken>()
    schema.fields.forEachIndexed { i, field ->
      val text = doc[field.name]
      if (text.isEmpty()) {
        columns[i] = ""
        return@forEachIndexed
      }
      val tokens = SearchAnalyzer.tokens(text).filter { !it.stop }
      columns[i] = if (field.sensitive) {
        val keys = blind ?: error("FluidSearchIndex($name): il campo riservato '${field.name}' vuole un FluidSearchCipher")
        buildString {
          for (t in tokens) {
            if (isNotEmpty()) append(' ')
            append(keys.term(t.stem))
            val top = minOf(t.form.length - 1, BlindTerms.MaxPrefix)
            for (k in BlindTerms.MinPrefix..top) append(' ').append(keys.prefix(t.form.substring(0, k)))
          }
        }
      } else {
        for (t in tokens) forms.putIfAbsent(t.form, t)
        tokens.joinToString(" ") { it.stem }
      }
    }
    val lens = columns.joinToString(",") { c -> if (c.isNullOrEmpty()) "0" else (c.count { it == ' ' } + 1).toString() }
    val stored = serialize(schema.fields.filter { it.stored }.associate { it.name to doc[it.name] }.filterValues { it.isNotEmpty() })
    val semanticText = semanticText(doc.fields)
    val semkey = semanticText?.let { digest(it) }
    val sealed = cipher?.seal(stored, associated("doc|${doc.id}")) ?: stored
    val values = ContentValues().apply {
      put("id", doc.id)
      put("kind", doc.kind)
      if (doc.timestamp != null) put("ts", doc.timestamp) else putNull("ts")
      put("boost", doc.boost.toDouble())
      put("link", doc.link)
      put("stored", sealed)
      put("forms", forms.keys.joinToString(" "))
      put("lens", lens)
      put("semkey", semkey)
      if (doc.size != null) put("size", doc.size) else putNull("size")
    }
    val rid: Long
    if (existing != null) {
      val (old, oldLens) = existing
      rid = old.first
      decrementForms(old.second, changes)
      addLengths(oldLens, -1)
      db.delete("fts", "docid = ?", arrayOf(rid.toString()))
      if (old.third != semkey) {
        db.delete("vectors", "rid = ?", arrayOf(rid.toString()))
        values.putNull("veckey")
      }
      db.update("docs", values, "rid = ?", arrayOf(rid.toString()))
    } else {
      rid = db.insertOrThrow("docs", null, values)
    }
    val fts = ContentValues().apply {
      put("docid", rid)
      columns.forEachIndexed { i, c -> put("f$i", c) }
    }
    db.insertOrThrow("fts", null, fts)
    addLengths(lens, +1)
    for (t in forms.values) {
      incrementForm(t)
      changes.touched?.add(t.form)
    }
    db.delete("attrs", "rid = ?", arrayOf(rid.toString()))
    for ((key, values) in doc.attributes) {
      for (value in values) {
        db.insertWithOnConflict("attrs", null, ContentValues().apply {
          put("rid", rid)
          put("key", key)
          put("value", value)
        }, SQLiteDatabase.CONFLICT_IGNORE)
      }
    }
  }

  private fun deleteOne(id: String, changes: FormChanges) {
    val row = db.rawQuery("SELECT rid, forms, lens FROM docs WHERE id = ?", arrayOf(id)).use {
      if (it.moveToFirst()) Triple(it.getLong(0), it.getString(1), it.getString(2)) else null
    } ?: return
    decrementForms(row.second, changes)
    addLengths(row.third, -1)
    db.delete("fts", "docid = ?", arrayOf(row.first.toString()))
    db.delete("vectors", "rid = ?", arrayOf(row.first.toString()))
    db.delete("attrs", "rid = ?", arrayOf(row.first.toString()))
    db.delete("docs", "rid = ?", arrayOf(row.first.toString()))
  }

  private fun incrementForm(t: SearchToken) {
    val updated = db.compileStatement("UPDATE forms SET n = n + 1 WHERE form = ?").use {
      it.bindString(1, t.form)
      it.executeUpdateDelete()
    }
    if (updated == 0) {
      db.insertOrThrow("forms", null, ContentValues().apply {
        put("form", t.form)
        put("stem", t.stem)
        put("display", t.display)
        put("n", 1)
      })
    }
  }

  private fun decrementForms(forms: String?, changes: FormChanges) {
    if (forms.isNullOrEmpty()) return
    db.compileStatement("UPDATE forms SET n = n - 1 WHERE form = ?").use { st ->
      for (form in forms.splitToSequence(' ')) {
        if (form.isEmpty()) continue
        st.bindString(1, form)
        st.executeUpdateDelete()
        changes.decremented(form)
      }
    }
  }

  // --- La ricerca -----------------------------------------------------------------------------------------------

  /** Cerca [text] (scorciatoia di [search] con una [FluidSearchQuery]). */
  suspend fun search(text: String, limit: Int = 50): FluidSearchResults = search(FluidSearchQuery(text, limit = limit))

  /**
   * Cerca: per parole e, con [FluidSearchQuery.meaning], per significato. I filtri della domanda (tipi, data,
   * dimensione, metadati) li applica la query sull'indice, **prima** dell'ordine, di [FluidSearchQuery.offset] e del
   * limite (F8.30): [FluidSearchResults.total] conta i risultati filtrati, tutti.
   */
  suspend fun search(query: FluidSearchQuery): FluidSearchResults = search(query, includeTotal = true)

  /**
   * Con [includeTotal] falso, sfoglia senza contare tutte le righe. [FluidSearchResults.total] indica quante righe
   * sono state raggiunte, compresa la riga successiva se c'e' (zero se la pagina e' vuota). [FluidSearchResults.hasMore]
   * resta esatto. Le ricerche per parole o per significato restituiscono sempre il totale esatto.
   *
   * R36-B · Senza valore di serie per [includeTotal]: `search(query)` e' sempre l'altra funzione (Kotlin sceglie quella
   * senza argomenti di serie da riempire), e il valore di serie qui non si usava mai.
   */
  suspend fun search(query: FluidSearchQuery, includeTotal: Boolean): FluidSearchResults = locked {
    val started = SystemClock.elapsedRealtime()
    val filter = SearchFilter.of(query)
    // F8.30b: senza parole ma con un filtro («tutti i PDF di ottobre») si sfoglia: i filtrati, dal piu' recente.
    if (query.text.isBlank() && filter.docsWhere.isNotEmpty()) return@locked browse(query, filter, started, includeTotal)
    val plan = SearchPlanner.plan(query.text, if (query.typos) vocabulary() else SearchVocabulary.Empty,
      blind.takeIf { query.includeSensitive }, query.typos)
    val semantic = query.meaning?.let { meaning(it, query.kinds, if (query.hasFilters) allowed(filter) else null) }.orEmpty()
    val pageEnd = (query.offset.toLong() + query.limit).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val lexical = if (plan.empty) LexicalMatches(emptyList(), 0, emptyMap()) else
      lexical(plan, filter, pageEnd, semantic)
    val merged = merge(lexical, semantic)
    val hits = hitsOf(merged.drop(query.offset).take(query.limit), plan, query.includeSensitive)
    FluidSearchResults(
      query = query.text,
      hits = hits,
      total = lexical.total + if (semantic.isEmpty()) 0 else merged.count { !it.lexical },
      corrected = plan.corrected?.takeIf { lexical.total > 0 },
      tookMillis = SystemClock.elapsedRealtime() - started,
      meaning = query.meaning != null,
      offset = query.offset,
    )
  }

  private class Candidate(
    val rid: Long,
    val id: String,
    val kind: String,
    val ts: Long?,
    val link: String?,
    var score: Float,
    val lexical: Boolean,
    var semantic: Boolean = false,
    var similarity: Float? = null,
    val size: Long? = null,
  )

  /**
   * F8.30 · I filtri di una domanda come condizioni SQL sui documenti (`d`): i tipi, l'intervallo di data e di dimensione
   * (numeri, scritti nella query), un insieme di rid per ogni nome di metadato (i valori come argomenti).
   */
  internal class SearchFilter private constructor(conditions: String, val args: List<String>) {
    val docsWhere = if (conditions.isEmpty()) "" else " WHERE $conditions"
    // CROSS JOIN vincola il piano: prima FTS4, poi il lookup per rid, anche con un filtro sul tipo.
    val lexicalSql = "SELECT d.rid, d.id, d.kind, d.ts, d.boost, d.link, matchinfo(fts, 'pcnlx'), d.size " +
      "FROM fts CROSS JOIN docs d ON d.rid = fts.docid WHERE fts MATCH ?" +
      (if (conditions.isEmpty()) "" else " AND $conditions")

    val countSql = "SELECT COUNT(*) FROM docs d$docsWhere"

    fun browseSql(limit: Int, offset: Int) =
      "SELECT d.rid, d.id, d.kind, d.ts, d.link, d.size FROM docs d$docsWhere " +
        "ORDER BY d.ts DESC, d.rid LIMIT $limit OFFSET $offset"

    companion object {
      fun of(query: FluidSearchQuery): SearchFilter {
        val parts = ArrayList<String>()
        val args = ArrayList<String>()
        if (query.kinds.isNotEmpty()) {
          parts += "d.kind IN (${query.kinds.joinToString(",") { "?" }})"
          args += query.kinds
        }
        query.time?.let { parts += "d.ts IS NOT NULL AND d.ts BETWEEN ${it.first} AND ${it.last}" }
        query.size?.let { parts += "d.size IS NOT NULL AND d.size BETWEEN ${it.first} AND ${it.last}" }
        for ((key, values) in query.attributes) {
          if (values.isEmpty()) continue
          parts += "d.rid IN (SELECT a.rid FROM attrs a WHERE a.key = ? AND a.value IN (${placeholders(values.size)}))"
          args += key
          args += values
        }
        return SearchFilter(parts.joinToString(" AND "), args)
      }
    }
  }

  private class RankedCandidate(val row: Candidate, val groups: Int, var rank: Int = 0)

  private class LexicalMatches(
    val rows: List<Candidate>,
    val total: Int,
    val rankedSemantic: Map<Long, RankedCandidate>,
  )

  private fun lexical(plan: QueryPlan, filter: SearchFilter, top: Int, semantic: List<SemanticHit>): LexicalMatches {
    // Conserva il rango lessicale anche per i candidati semantici oltre la pagina.
    val rankedSemantic = HashMap<Long, RankedCandidate>()
    if (semantic.isNotEmpty()) {
      val args = semantic.map { it.rid.toString() }
      scanLexical(plan, filter, " AND fts.docid IN (${placeholders(args.size)})", args) { c, score, groups ->
        val row = lexicalCandidate(c, score, timestamp(c), c.getLong(0))
        rankedSemantic[row.rid] = RankedCandidate(row, groups)
      }
    }

    val heap = PriorityQueue(LexicalOrder.reversed())
    var total = 0
    var requiredGroups = maxOf(1, plan.groups - 1)
    scanLexical(plan, filter) { c, score, groups ->
      if (groups < requiredGroups) return@scanLexical
      if (groups > requiredGroups) {
        // Il primo risultato con tutte le parole scarta il ripiego.
        requiredGroups = groups
        total = 0
        heap.clear()
      }
      total++
      val ts = timestamp(c)
      val rid = c.getLong(0)
      if (rankedSemantic.isNotEmpty()) {
        for (ranked in rankedSemantic.values) {
          if (ranked.groups == groups && compareLexical(score, ts, rid, ranked.row) < 0) ranked.rank++
        }
      }
      if (heap.size == top) {
        if (compareLexical(score, ts, rid, heap.element()) >= 0) return@scanLexical
        heap.remove()
      }
      heap.add(lexicalCandidate(c, score, ts, rid))
    }
    return LexicalMatches(heap.sortedWith(LexicalOrder), total, rankedSemantic.filterValues { it.groups == requiredGroups })
  }

  private inline fun scanLexical(
    plan: QueryPlan,
    filter: SearchFilter,
    suffix: String = "",
    extraArgs: List<String> = emptyList(),
    visit: (Cursor, Float, Int) -> Unit,
  ) {
    val scorer = SearchScoring.Scorer(plan, weights, averages())
    val minGroups = maxOf(1, plan.groups - 1)
    db.rawQuery(filter.lexicalSql + suffix, (listOf(plan.expression) + filter.args + extraArgs).toTypedArray()).use { c ->
      while (c.moveToNext()) {
        val raw = scorer.score(MatchInfo(c.getBlob(6)))
        val groups = scorer.matchedGroups
        if (groups < minGroups) continue
        val score = raw * c.getFloat(4)
        visit(c, if (groups == plan.groups) score else score * RelaxedFactor, groups)
      }
    }
  }

  private fun timestamp(c: Cursor): Long? = if (c.isNull(3)) null else c.getLong(3)

  private fun lexicalCandidate(c: Cursor, score: Float, ts: Long?, rid: Long): Candidate = Candidate(
    rid = rid,
    id = c.getString(1),
    kind = c.getString(2),
    ts = ts,
    link = c.getString(5),
    score = score,
    lexical = true,
    size = if (c.isNull(7)) null else c.getLong(7),
  )

  /**
   * F8.30b · Una domanda **senza parole ma con un filtro** (tipi, data, dimensione, metadati): i documenti che lo passano,
   * **dal piu' recente** ([FluidSearchDocument.timestamp] decrescente; quelli senza data in fondo), a parita' nell'ordine
   * d'ingresso. Il totale li conta tutti e la pagina la fa SQLite (`LIMIT` e `OFFSET`), quindi le pagine seguono lo stesso
   * ordine. Ne' parole ne' significato: punteggio 0, `byWords` e `byMeaning` falsi, titolo e pezzo senza evidenze.
   */
  private suspend fun browse(query: FluidSearchQuery, filter: SearchFilter, started: Long, includeTotal: Boolean): FluidSearchResults {
    val args = filter.args.toTypedArray()
    val exactTotal = if (includeTotal) {
      db.rawQuery(filter.countSql, args).use { c ->
        c.moveToFirst()
        c.getInt(0)
      }
    } else null
    val page = ArrayList<Candidate>()
    val limit = if (includeTotal) query.limit else query.limit + 1
    db.rawQuery(filter.browseSql(limit, query.offset), args).use { c ->
      while (c.moveToNext()) {
        page += Candidate(
          rid = c.getLong(0),
          id = c.getString(1),
          kind = c.getString(2),
          ts = if (c.isNull(3)) null else c.getLong(3),
          link = c.getString(4),
          score = 0f,
          lexical = false,
          size = if (c.isNull(5)) null else c.getLong(5),
        )
      }
    }
    val total = exactTotal ?: if (page.isEmpty()) 0 else query.offset + page.size
    val hits = hitsOf(page.take(query.limit), QueryPlan.Empty, query.includeSensitive)
    return FluidSearchResults(
      query = query.text,
      hits = hits,
      total = total,
      tookMillis = SystemClock.elapsedRealtime() - started,
      offset = query.offset,
    )
  }

  /** F8.30 · I documenti che passano i filtri, per la ricerca per significato (che cerca fra i vettori in memoria). */
  private fun allowed(filter: SearchFilter): Set<Long> {
    return db.rawQuery("SELECT d.rid FROM docs d${filter.docsWhere}", filter.args.toTypedArray())
      .use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
  }

  /** F8.30 · I metadati esatti dei documenti [rids] (una pagina di risultati), in una domanda sola. */
  private fun attributesOf(rids: List<Long>): Map<Long, Map<String, Set<String>>> {
    if (rids.isEmpty()) return emptyMap()
    val out = HashMap<Long, MutableMap<String, MutableSet<String>>>()
    for (chunk in rids.chunked(SqlChunk)) {
      db.rawQuery(
        "SELECT rid, key, value FROM attrs WHERE rid IN (${placeholders(chunk.size)}) ORDER BY rid, key, value",
        chunk.map { it.toString() }.toTypedArray(),
      ).use { c ->
        while (c.moveToNext()) {
          out.getOrPut(c.getLong(0)) { LinkedHashMap() }.getOrPut(c.getString(1)) { LinkedHashSet() }.add(c.getString(2))
        }
      }
    }
    return out
  }

  private fun merge(lexical: LexicalMatches, semantic: List<SemanticHit>): List<Candidate> {
    if (semantic.isEmpty()) return lexical.rows
    // L'unione per rango (reciprocal rank fusion, Cormack e altri, SIGIR 2009) con k = 10: un'altra scala di punteggi
    // non si somma, i ranghi si'. Le parole pesano 1, il significato 0,8 (a occhio, 25/11/2026: chi scrive una parola
    // esatta la vuole in cima).
    val byRid = LinkedHashMap<Long, Candidate>()
    lexical.rows.forEachIndexed { rank, c ->
      c.score = 1f / (RrfK + rank + 1)
      byRid[c.rid] = c
    }
    semantic.forEachIndexed { rank, s ->
      val add = MeaningWeight / (RrfK + rank + 1)
      val c = byRid[s.rid] ?: run {
        val ranked = lexical.rankedSemantic[s.rid]
        val extra = ranked?.row?.also { it.score = 1f / (RrfK + ranked.rank + 1) }
          ?: docCandidate(s.rid) ?: return@forEachIndexed
        byRid[s.rid] = extra
        extra
      }
      c.score += add
      c.semantic = true
      c.similarity = s.cosine
    }
    return byRid.values.sortedWith(
      compareByDescending<Candidate> { it.score }.thenByDescending { it.lexical }.thenByDescending { it.ts ?: Long.MIN_VALUE }.thenBy { it.rid },
    )
  }

  private fun docCandidate(rid: Long): Candidate? =
    db.rawQuery("SELECT id, kind, ts, link, size FROM docs WHERE rid = ?", arrayOf(rid.toString())).use { c ->
      if (!c.moveToFirst()) null else Candidate(
        rid = rid,
        id = c.getString(0),
        kind = c.getString(1),
        ts = if (c.isNull(2)) null else c.getLong(2),
        link = c.getString(3),
        score = 0f,
        lexical = false,
        size = if (c.isNull(4)) null else c.getLong(4),
      )
    }

  private suspend fun storedOf(rid: Long, id: String): Map<String, String> {
    val blob = db.rawQuery("SELECT stored FROM docs WHERE rid = ?", arrayOf(rid.toString())).use {
      if (it.moveToFirst()) it.getBlob(0) else null
    } ?: return emptyMap()
    return decodeStored(id, blob)
  }

  private suspend fun decodeStored(id: String, blob: ByteArray?): Map<String, String> {
    if (blob == null) return emptyMap()
    return deserialize(cipher?.open(blob, associated("doc|$id")) ?: blob)
  }

  private fun visibleFields(fields: Map<String, String>, includeSensitive: Boolean): Map<String, String> =
    if (includeSensitive) fields else fields.filterKeys { schema.field(it)?.sensitive != true }

  /**
   * I campi conservati dei documenti richiesti, indicizzati per id. Gli id assenti vengono omessi e i duplicati
   * vengono letti una volta. Con [includeSensitive] falso esclude i campi riservati.
   */
  suspend fun get(ids: Collection<String>, includeSensitive: Boolean = true): Map<String, Map<String, String>> = locked {
    val stored = HashMap<String, Map<String, String>>()
    for (chunk in ids.toSet().chunked(SqlChunk)) {
      db.rawQuery("SELECT id, stored FROM docs WHERE id IN (${placeholders(chunk.size)})", chunk.toTypedArray()).use { c ->
        while (c.moveToNext()) {
          val id = c.getString(0)
          stored[id] = visibleFields(decodeStored(id, c.getBlob(1)), includeSensitive)
        }
      }
    }
    stored
  }

  private suspend fun hitsOf(page: List<Candidate>, plan: QueryPlan, sensitive: Boolean): List<FluidSearchHit> {
    if (page.isEmpty()) return emptyList()
    val rids = page.map { it.rid }
    val attributes = attributesOf(rids)
    val byRid = page.associateBy { it.rid }
    val stored = HashMap<Long, Map<String, String>>()
    // Una sola query: una pagina ha al piu' MaxLimit righe, sotto il limite di argomenti di SQLite.
    db.rawQuery("SELECT rid, stored FROM docs WHERE rid IN (${placeholders(rids.size)})", rids.map(Long::toString).toTypedArray()).use { c ->
      while (c.moveToNext()) {
        val rid = c.getLong(0)
        stored[rid] = decodeStored(byRid.getValue(rid).id, c.getBlob(1))
      }
    }
    return page.map { hit(it, plan, visibleFields(stored[it.rid].orEmpty(), sensitive), attributes[it.rid].orEmpty()) }
  }

  private fun hit(c: Candidate, plan: QueryPlan, fields: Map<String, String>, attributes: Map<String, Set<String>>): FluidSearchHit {
    val titleText = schema.title?.let { fields[it] }
    val title = titleText?.let { SearchSnippets.whole(it, plan) }
    // Il pezzo dal campo con piu' parole trovate; se le parole stanno solo nel titolo, l'inizio del primo campo.
    var snippet: FluidSearchSnippet? = null
    for (field in schema.snippets) {
      val text = fields[field] ?: continue
      val s = SearchSnippets.best(text, plan) ?: continue
      if (snippet == null || s.highlights.size > snippet.highlights.size) snippet = s
    }
    return FluidSearchHit(
      id = c.id,
      kind = c.kind,
      score = c.score,
      title = title,
      snippet = snippet,
      fields = fields,
      timestamp = c.ts,
      link = c.link,
      byWords = c.lexical,
      byMeaning = c.semantic,
      similarity = c.similarity,
      size = c.size,
      attributes = attributes,
    )
  }

  /** Le parole dell'indice che cominciano con [prefix], dalla piu' frequente: per i suggerimenti mentre si scrive. */
  suspend fun completions(prefix: String, limit: Int = 5): List<String> = locked {
    val form = SearchAnalyzer.fold(prefix.trim())
    if (form.length < 2) return@locked emptyList()
    db.rawQuery(
      "SELECT display FROM forms WHERE form >= ? AND form < ? ORDER BY n DESC, form LIMIT ?",
      arrayOf(form, form + '￿', limit.toString()),
    ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
  }

  /** Quanti documenti ci sono. */
  suspend fun count(): Int = locked { countDocs() }

  private fun countDocs(): Int = db.rawQuery("SELECT COUNT(*) FROM docs", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

  /** Le misure dell'indice: documenti, parole del vocabolario, vettori e byte sul disco. */
  suspend fun stats(): Stats = locked {
    val words = db.rawQuery("SELECT COUNT(*) FROM forms", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
    val vectors = db.rawQuery("SELECT COUNT(*) FROM vectors", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
    val bytes = file?.let { f -> listOf(f, File(f.path + "-wal"), File(f.path + "-journal")).sumOf { if (it.exists()) it.length() else 0L } } ?: 0L
    Stats(countDocs(), words, vectors, bytes)
  }

  // --- Le domande recenti ---------------------------------------------------------------------------------------

  /** Le domande recenti, dalla piu' nuova (al piu' [MaxRecents]). Stanno nell'indice: si cancellano con lui. */
  suspend fun recents(): List<String> = locked { readRecents() }

  /** Ricorda [text] fra le recenti (in cima; una gia' presente sale). */
  suspend fun addRecent(text: String) {
    val clean = text.trim().replace(Regex("\\s+"), " ")
    if (clean.isEmpty()) return
    locked { writeRecents(listOf(clean) + readRecents().filter { !it.equals(clean, ignoreCase = true) }) }
  }

  /** Toglie [text] dalle recenti. */
  suspend fun removeRecent(text: String): Unit = locked { writeRecents(readRecents().filter { it != text }) }

  /** Dimentica tutte le recenti. */
  suspend fun clearRecents(): Unit = locked { writeRecents(emptyList()) }

  private suspend fun readRecents(): List<String> {
    val blob = meta("recents") ?: return emptyList()
    val plain = try {
      cipher?.open(blob, associated("recents")) ?: blob
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      return emptyList()
    }
    return plain.toString(Charsets.UTF_8).split('\n').filter { it.isNotEmpty() }
  }

  private suspend fun writeRecents(list: List<String>) {
    val plain = list.take(MaxRecents).joinToString("\n").toByteArray(Charsets.UTF_8)
    setMeta("recents", if (list.isEmpty()) null else cipher?.seal(plain, associated("recents")) ?: plain)
    _generation.value = _generation.value + 1
  }

  // --- Il significato -------------------------------------------------------------------------------------------

  /**
   * Un documento che aspetta i suoi vettori: i pezzi del testo da dare al modello ([passages]) e la chiave del testo
   * ([key]), da ripassare a [putMeaning] (se nel frattempo il documento cambia, i vettori vecchi non entrano).
   */
  class PendingMeaning(val id: String, val key: String, val passages: List<String>)

  /** Fino a [limit] documenti senza vettori, o coi vettori di un testo vecchio. */
  suspend fun pendingMeaning(limit: Int, passageChars: Int = PassageChars, maxPassages: Int = MaxPassages): List<PendingMeaning> = locked {
    val rows = db.rawQuery(
      "SELECT rid, id, semkey FROM docs WHERE semkey IS NOT NULL AND (veckey IS NULL OR veckey != semkey) LIMIT ?",
      arrayOf(limit.toString()),
    ).use { c -> buildList { while (c.moveToNext()) add(Triple(c.getLong(0), c.getString(1), c.getString(2))) } }
    rows.mapNotNull { (rid, id, key) ->
      val text = semanticParts(storedOf(rid, id)) ?: return@mapNotNull null
      PendingMeaning(id, key, passages(text.first, text.second, passageChars, maxPassages))
    }
  }

  /** Lo spazio dei vettori che l'indice conserva («id/dimensioni» di [FluidEmbeddingSpace]), o null se non ne ha. */
  suspend fun meaningSpace(): String? = locked { metaText("space") }

  /** Vero se l'indice conserva vettori dello spazio [space]: solo allora una domanda per significato ha senso. */
  suspend fun usesMeaningSpace(space: FluidEmbeddingSpace): Boolean = meaningSpace() == "${space.id}/${space.dimensions}"

  /**
   * Usa lo spazio [space] per i vettori: se l'indice ne conservava di un altro modello, li butta e li rifara' (vettori di
   * spazi diversi non si confrontano).
   */
  suspend fun useMeaningSpace(space: FluidEmbeddingSpace): Unit = locked {
    val id = "${space.id}/${space.dimensions}"
    if (metaText("space") != id) {
      db.beginTransaction()
      try {
        db.execSQL("DELETE FROM vectors")
        db.execSQL("UPDATE docs SET veckey = NULL")
        setMetaText("space", id)
        db.setTransactionSuccessful()
      } finally {
        db.endTransaction()
      }
      vectorCache = null
    }
  }

  /** Quanti documenti aspettano i vettori. */
  suspend fun pendingMeaningCount(): Int = locked {
    db.rawQuery("SELECT COUNT(*) FROM docs WHERE semkey IS NOT NULL AND (veckey IS NULL OR veckey != semkey)", null)
      .use { if (it.moveToFirst()) it.getInt(0) else 0 }
  }

  /**
   * I vettori di un documento, uno per pezzo di [PendingMeaning.passages], gia' normalizzati (norma 1). Si salvano a 8 bit
   * con la scala (un errore sul coseno sotto 0,002 col modello di serie, misurato il 25/11/2026). Vero se sono entrati;
   * falso se il documento nel frattempo e' cambiato o sparito.
   */
  suspend fun putMeaning(pending: PendingMeaning, vectors: List<FloatArray>): Boolean = locked {
    val rid = db.rawQuery("SELECT rid FROM docs WHERE id = ? AND semkey = ?", arrayOf(pending.id, pending.key))
      .use { if (it.moveToFirst()) it.getLong(0) else null } ?: return@locked false
    db.beginTransaction()
    try {
      db.delete("vectors", "rid = ?", arrayOf(rid.toString()))
      for ((chunk, v) in vectors.withIndex()) {
        val data = VectorMatrix.quantize(v)
        val stored = cipher?.seal(data, associated("vec|${pending.id}|$chunk")) ?: data
        db.insertOrThrow("vectors", null, ContentValues().apply {
          put("rid", rid)
          put("chunk", chunk)
          put("dims", v.size)
          put("data", stored)
        })
      }
      db.update("docs", ContentValues().apply { put("veckey", pending.key) }, "rid = ?", arrayOf(rid.toString()))
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
    vectorCache = null
    _generation.value = _generation.value + 1
    true
  }

  private class SemanticHit(val rid: Long, val cosine: Float)

  private suspend fun meaning(query: FloatArray, kinds: Set<String>, allowed: Set<Long>?): List<SemanticHit> {
    val matrix = vectorCache ?: loadVectors().also { vectorCache = it }
    return matrix.search(query, kinds, MeaningMinZ, MaxMeaningHits, allowed).map { SemanticHit(it.first, it.second) }
  }

  private suspend fun loadVectors(): VectorMatrix {
    val rows = ArrayList<VectorMatrix.Row>()
    db.rawQuery("SELECT v.rid, v.chunk, v.data, d.kind, d.id FROM vectors v JOIN docs d ON d.rid = v.rid", null).use { c ->
      while (c.moveToNext()) {
        val rid = c.getLong(0)
        val chunk = c.getInt(1)
        val blob = c.getBlob(2)
        val id = c.getString(4)
        val data = try {
          cipher?.open(blob, associated("vec|$id|$chunk")) ?: blob
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          continue
        }
        rows += VectorMatrix.Row(rid, c.getString(3), data)
      }
    }
    return VectorMatrix(rows)
  }

  private fun semanticParts(fields: Map<String, String>): Pair<String?, String>? {
    val semantic = schema.fields.filter { it.semantic && it.stored && !it.sensitive }
    if (semantic.isEmpty()) return null
    val title = schema.title?.takeIf { t -> semantic.any { it.name == t } }?.let { fields[it] }?.takeIf { it.isNotBlank() }
    val body = semantic.filter { it.name != schema.title }.mapNotNull { fields[it.name]?.takeIf { s -> s.isNotBlank() } }.joinToString("\n")
    if (title == null && body.isBlank()) return null
    return title to body
  }

  private fun semanticText(fields: Map<String, String>): String? = semanticParts(fields)?.let { (t, b) -> listOfNotNull(t, b).joinToString("\n") }

  /**
   * Chiude l'indice. Le operazioni che arrivano dopo lanciano `IllegalStateException` («e' chiuso»). Senza operazioni in
   * corso il database si chiude subito; con una in corso, appena finisce, sul filo dell'indice (R3).
   */
  override fun close() {
    if (closed) return
    closed = true
    if (mutex.tryLock()) {
      try {
        db.close()
      } finally {
        mutex.unlock()
      }
      thread.shutdown()
    } else {
      // R3 (sospetto 7 di R1): un'operazione e' in corso. Una scrittura che aspetta la cassaforte (che cifra su un altro
      // filo e torna, `VaultSection.withKey`) deve riprendere sul filo dell'indice e finire: chiudere qui spegneva il
      // filo a meta' transazione, la transazione restava aperta e chi riapriva l'indice trovava il file bloccato.
      CoroutineScope(dispatcher).launch {
        mutex.withLock { if (db.isOpen) db.close() }
        thread.shutdown()
      }
    }
  }

  /** Chiude l'indice e cancella il suo file: «l'indice si cancella insieme ai dati». */
  suspend fun destroy(): Unit = withContext(Dispatchers.IO) {
    mutex.withLock {
      // Dopo l'operazione in corso (il lucchetto), e prima di cancellare il file: il database si chiude qui.
      closed = true
      if (db.isOpen) db.close()
      thread.shutdown()
      file?.let { f -> listOf(f, File(f.path + "-wal"), File(f.path + "-shm"), File(f.path + "-journal")).forEach { it.delete() } }
    }
    Unit
  }

  private suspend fun prepareOnThread() = withContext(dispatcher) { prepare() }

  companion object {
    /** Il formato dei file: cambia se cambiano le tabelle o l'analisi (allora l'indice si rifa'). */
    private const val Format = "fluid-search-1"

    /** Quanto pesa un documento a cui manca una parola della domanda (quando nessuno le ha tutte). */
    private const val RelaxedFactor = 0.5f

    private const val RrfK = 10f
    private const val MeaningWeight = 0.8f

    /**
     * Da quanto sopra la media un pezzo e' «simile per significato»: 1,75 deviazioni (a occhio, 25/11/2026, dalle dieci
     * domande del corpus con EmbeddingGemma 2 270M: i documenti giusti stanno fra 1,8 e 3,8, gli altri sotto 1,7).
     */
    const val MeaningMinZ: Float = 1.75f

    /** Quanti risultati al piu' arrivano dal significato. */
    const val MaxMeaningHits: Int = 20

    /** Argomenti per le query a blocchi, sotto il tetto di 999 di SQLite. */
    private const val SqlChunk = 500

    /**
     * R36-B · Il tetto degli argomenti di una domanda (`SQLITE_MAX_VARIABLE_NUMBER`) nel SQLite di Android 8–11 (API
     * 26–30, SQLite prima della 3.32): 999. Dalla 3.32 (Android 12) e' 32 766.
     */
    private const val SqliteMaxArgs = 999

    private fun placeholders(size: Int): String = List(size) { "?" }.joinToString(",")

    // A parita' di punteggio e data, usa l'ordine d'ingresso.
    private val LexicalOrder = Comparator<Candidate> { a, b -> compareLexical(a.score, a.ts, a.rid, b) }

    private fun compareLexical(score: Float, ts: Long?, rid: Long, other: Candidate): Int {
      val byScore = other.score.compareTo(score)
      if (byScore != 0) return byScore
      val byDate = (other.ts ?: Long.MIN_VALUE).compareTo(ts ?: Long.MIN_VALUE)
      return if (byDate != 0) byDate else rid.compareTo(other.rid)
    }

    /** Le domande recenti che si tengono (come la ricerca di Mail e Note di iOS, che ne mostra poche). */
    const val MaxRecents: Int = 10

    /** Quanto e' lungo un pezzo di testo per il modello: 700 caratteri, circa 200 parti di parola (il modello ne legge 256). */
    const val PassageChars: Int = 700

    /** Quanti pezzi al piu' per documento (oltre, il resto del testo si cerca solo per parole). */
    const val MaxPassages: Int = 6

    /**
     * Apre (o crea) l'indice [name] dell'app, con lo [schema] dato. Se lo schema e' cambiato l'indice si rifa' vuoto e
     * [rebuilt] e' vero. Con [cipher] il testo conservato si chiude con la cassaforte.
     */
    suspend fun open(
      context: Context,
      schema: FluidSearchSchema,
      cipher: FluidSearchCipher? = null,
      name: String = schema.name,
    ): FluidSearchIndex = withContext(Dispatchers.IO) {
      require(cipher != null || !schema.hasSensitive) { "FluidSearchIndex($name): i campi riservati vogliono un FluidSearchCipher" }
      val dir = File(context.noBackupFilesDir, "fluid-search").apply { mkdirs() }
      val file = File(dir, "$name.db")
      val db = SQLiteDatabase.openOrCreateDatabase(file, null)
      FluidSearchIndex(schema, db, file, cipher, name).also { it.prepareOnThread() }
    }

    /** Un indice in memoria, che sparisce chiudendolo: per le prove e le pagine di prova. */
    suspend fun inMemory(schema: FluidSearchSchema, cipher: FluidSearchCipher? = null): FluidSearchIndex = withContext(Dispatchers.IO) {
      require(cipher != null || !schema.hasSensitive) { "FluidSearchIndex(${schema.name}): i campi riservati vogliono un FluidSearchCipher" }
      FluidSearchIndex(schema, SQLiteDatabase.create(null), null, cipher, schema.name).also { it.prepareOnThread() }
    }

    /** Il file dell'indice [name] dell'app (anche se non e' aperto): per misurarlo o cancellarlo. */
    fun fileOf(context: Context, name: String): File = File(File(context.noBackupFilesDir, "fluid-search"), "$name.db")

    internal fun digest(text: String): String {
      val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
      return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    /** I pezzi per il modello: il titolo davanti a ogni pezzo del corpo, tagliato alle frasi. */
    internal fun passages(title: String?, body: String, chars: Int, max: Int): List<String> {
      val head = title?.let { "$it. " }.orEmpty()
      if (body.isBlank()) return listOfNotNull(title)
      val room = (chars - head.length).coerceAtLeast(chars / 2)
      val out = ArrayList<String>()
      var rest = body.trim()
      while (rest.isNotEmpty() && out.size < max) {
        if (rest.length <= room) {
          out += head + rest
          break
        }
        var cut = rest.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), room)
        if (cut < room / 2) cut = rest.lastIndexOf(' ', room).takeIf { it > room / 2 } ?: room
        out += head + rest.substring(0, cut + 1).trim()
        rest = rest.substring(cut + 1).trim()
      }
      return out
    }

    internal fun serialize(fields: Map<String, String>): ByteArray {
      val bytes = ByteArrayOutputStream()
      DataOutputStream(bytes).use { out ->
        out.writeInt(fields.size)
        for ((k, v) in fields) {
          writeText(out, k)
          writeText(out, v)
        }
      }
      return bytes.toByteArray()
    }

    private fun writeText(out: DataOutputStream, text: String) {
      val b = text.toByteArray(Charsets.UTF_8)
      out.writeInt(b.size)
      out.write(b)
    }

    internal fun deserialize(bytes: ByteArray): Map<String, String> {
      if (bytes.isEmpty()) return emptyMap()
      val input = DataInputStream(ByteArrayInputStream(bytes))
      val n = input.readInt()
      val out = LinkedHashMap<String, String>(n)
      repeat(n) {
        val k = readText(input)
        out[k] = readText(input)
      }
      return out
    }

    private fun readText(input: DataInputStream): String {
      val size = input.readInt()
      val b = ByteArray(size)
      input.readFully(b)
      return b.toString(Charsets.UTF_8)
    }
  }

  // --- Il vocabolario in memoria ----------------------------------------------------------------------------------

  private fun vocabulary(): SearchVocabulary =
    vocabularyCache ?: MemoryVocabulary(readVocabulary()).also { vocabularyCache = it }

  private fun readVocabulary(where: String = "", args: Array<String>? = null): List<VocabularyEntry> =
    db.rawQuery("SELECT form, stem, display, n FROM forms $where", args).use { c ->
      buildList { while (c.moveToNext()) add(VocabularyEntry(c.getString(0), c.getString(1), c.getString(2), c.getInt(3))) }
    }
}

/** Il vocabolario in memoria mantiene gli indici per forma, radice e lunghezza attraverso le scritture. */
internal class MemoryVocabulary(entries: List<VocabularyEntry>) : SearchVocabulary {
  private val byForm = TreeMap<String, VocabularyEntry>()
  private val stems = HashMap<String, Int>()
  private val byLength = HashMap<Int, MutableSet<VocabularyEntry>>()

  init {
    entries.forEach(::put)
  }

  fun put(entry: VocabularyEntry) {
    remove(entry.form)
    byForm[entry.form] = entry
    stems[entry.stem] = (stems[entry.stem] ?: 0) + 1
    byLength.getOrPut(entry.form.length) { HashSet() }.add(entry)
  }

  fun remove(form: String) {
    val entry = byForm.remove(form) ?: return
    val count = stems.getValue(entry.stem)
    if (count == 1) stems.remove(entry.stem) else stems[entry.stem] = count - 1
    val bucket = byLength.getValue(form.length)
    bucket.remove(entry)
    if (bucket.isEmpty()) byLength.remove(form.length)
  }

  fun clear() {
    byForm.clear()
    stems.clear()
    byLength.clear()
  }

  override fun hasStem(stem: String): Boolean = stem in stems

  override fun hasPrefix(prefix: String): Boolean = byForm.ceilingKey(prefix)?.startsWith(prefix) == true

  override fun near(form: String, maxDistance: Int, limit: Int): List<Pair<VocabularyEntry, Int>> {
    val found = ArrayList<Pair<VocabularyEntry, Int>>()
    for (len in (form.length - maxDistance)..(form.length + maxDistance)) {
      val bucket = byLength[len] ?: continue
      for (e in bucket) {
        val d = SearchAnalyzer.distance(form, e.form, maxDistance)
        if (d in 1..maxDistance) found += e to d
      }
    }
    // A parita' di distanza e frequenza, mantieni l'ordine per lunghezza e forma.
    return found.sortedWith(compareBy<Pair<VocabularyEntry, Int>> { it.second }.thenByDescending { it.first.docs }
      .thenBy { it.first.form.length }.thenBy { it.first.form }).distinctBy { it.first.stem }.take(limit)
  }
}

/**
 * I vettori dell'indice in memoria, a 8 bit con la scala: una matrice piatta, la somiglianza col coseno, e i pezzi
 * «sopra la media» per scarti tipo ([search]).
 */
internal class VectorMatrix(rows: List<Row>) {
  class Row(val rid: Long, val kind: String, val data: ByteArray)

  private val rids = LongArray(rows.size) { rows[it].rid }
  private val kinds = Array(rows.size) { rows[it].kind }
  private val scales = FloatArray(rows.size)
  private val dims = IntArray(rows.size)
  private val values: Array<ByteArray> = Array(rows.size) { i ->
    val buffer = java.nio.ByteBuffer.wrap(rows[i].data)
    scales[i] = buffer.float
    dims[i] = rows[i].data.size - 4
    rows[i].data.copyOfRange(4, rows[i].data.size)
  }

  val size: Int get() = rids.size

  /**
   * I documenti piu' simili a [query]: (rid, coseno), solo quelli a [minZ] scarti tipo sopra la media, al piu' [limit].
   * Con [allowed] (F8.30, i filtri della domanda) solo quei documenti, scelti prima del limite.
   */
  fun search(query: FloatArray, kinds: Set<String>, minZ: Float, limit: Int, allowed: Set<Long>? = null): List<Pair<Long, Float>> {
    if (size == 0) return emptyList()
    val cos = FloatArray(size)
    var sum = 0.0
    var sumSq = 0.0
    val normalized = HashMap<Int, FloatArray>()
    for (i in 0 until size) {
      val d = dims[i]
      val q = normalized.getOrPut(d) { normalize(query, d) }
      val row = values[i]
      var dot = 0f
      for (j in 0 until minOf(d, q.size)) dot += row[j] * q[j]
      val c = dot * scales[i]
      cos[i] = c
      sum += c
      sumSq += c * c
    }
    val mean = sum / size
    val std = kotlin.math.sqrt((sumSq / size - mean * mean).coerceAtLeast(1e-9))
    // Il migliore di ogni documento (i suoi pezzi), fra i tipi chiesti.
    val best = HashMap<Long, Float>()
    for (i in 0 until size) {
      if (kinds.isNotEmpty() && this.kinds[i] !in kinds) continue
      if (allowed != null && rids[i] !in allowed) continue
      val prev = best[rids[i]]
      if (prev == null || cos[i] > prev) best[rids[i]] = cos[i]
    }
    val strong = best.filterValues { (it - mean) / std >= minZ }
    val top = strong.values.maxOrNull() ?: return emptyList()
    // Accanto a un documento molto simile restano quelli quasi uguali a lui (le due mail dello stesso studio in un
    // indice piccolo, dove gli scarti tipo ballano), anche se sono appena sotto la soglia.
    return best.entries.filter { it.key in strong || it.value >= top - NearTop }
      .sortedByDescending { it.value }.take(limit).map { it.key to it.value }
  }

  companion object {
    /**
     * Quanto sotto il piu' simile un documento resta lo stesso: 0,03 di coseno (a occhio, 25/11/2026: le due mail dello
     * studio dentistico stanno a 0,025 l'una dall'altra, il primo documento diverso a 0,05).
     */
    const val NearTop: Float = 0.03f

    /** [v] (norma 1) a 8 bit: la scala in float, poi un byte per componente. */
    fun quantize(v: FloatArray): ByteArray {
      var max = 0f
      for (x in v) max = maxOf(max, kotlin.math.abs(x))
      val scale = if (max == 0f) 1f else max / 127f
      val buffer = java.nio.ByteBuffer.allocate(4 + v.size)
      buffer.putFloat(scale)
      for (x in v) buffer.put(Math.round(x / scale).coerceIn(-127, 127).toByte())
      return buffer.array()
    }

    /** I primi [dims] valori di [v], di nuovo a norma 1 (i vettori Matrjoska si tagliano cosi'). */
    fun normalize(v: FloatArray, dims: Int): FloatArray {
      val n = minOf(dims, v.size)
      var s = 0.0
      for (i in 0 until n) s += v[i] * v[i]
      val inv = if (s == 0.0) 0f else (1.0 / kotlin.math.sqrt(s)).toFloat()
      return FloatArray(n) { v[it] * inv }
    }
  }
}
