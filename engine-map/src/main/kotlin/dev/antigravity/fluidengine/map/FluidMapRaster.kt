/*
 * engine-map (4.0, R36 · FW-02): gli strati raster dell'app sopra la mappa (il radar della pioggia a fotogrammi, una
 * mappa di calore, un'immagine georeferenziata a tessere XYZ). Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.map

import androidx.compose.runtime.Immutable

/**
 * FW-02 · Dove sta uno strato raster ([FluidMapRasterLayer]) fra gli strati dello stile.
 *
 * - [BelowLabels]: sotto le scritte della mappa (subito sotto il primo strato di simboli dello stile), sopra terra, acqua
 *   e strade: i nomi dei luoghi restano leggibili sopra il radar. Se lo stile non ha scritte, in cima agli strati dello
 *   stile, comunque sotto gli strati [Top].
 * - [Top]: in cima allo stile, scritte comprese. I segnaposto, il punto della posizione, i crediti e i comandi restano
 *   sopra comunque: li disegna [FluidMap] sopra la superficie del motore.
 *
 * Dentro la stessa collocazione l'ordine e' quello della lista: lo strato che viene dopo sta sopra.
 */
enum class FluidMapRasterPlacement { BelowLabels, Top }

/**
 * FW-02 · Come contano le righe le tessere di uno strato raster: [Xyz] (di serie, quello di OpenStreetMap e di quasi tutti
 * i servizi: la riga 0 e' in alto, a nord) o [Tms] (la riga 0 e' in basso, a sud: i server TMS e molte cartelle
 * MBTiles). Uno schema sbagliato mette le tessere al posto della loro immagine allo specchio fra nord e sud.
 */
enum class FluidMapRasterScheme { Xyz, Tms }

/**
 * FW-02 · Uno strato raster dell'app sopra la mappa: tessere XYZ (o TMS, [scheme]) da [tiles] (per esempio
 * `https://example.org/radar/{z}/{x}/{y}.png`), con la sua opacita' e la sua collocazione. Generico: un fotogramma del
 * radar della pioggia, una mappa di calore, una carta storica.
 *
 * **Un'animazione a fotogrammi senza lampi.** Ogni fotogramma e' uno strato con il suo [id], tutti nella lista; quello
 * che si vede ha [opacity] 1, gli altri 0. Uno strato a opacita' 0 **resta montato** e le sue tessere continuano ad
 * arrivare: cambiare fotogramma cambia solo due opacita', senza togliere e rimettere sorgenti. Con [fadeDurationMillis]
 * il cambio dissolve (l'opacita' viaggia in quel tempo, e le tessere nuove entrano con la stessa dissolvenza).
 * Uno strato montato costa: con MapLibre ogni strato a opacita' 0 si disegna a un'opacita' invisibile (0,001), perche'
 * a zero esatto MapLibre non lo disegna e non ne scarica le tessere. Per spegnere uno strato davvero lo si toglie dalla
 * lista; per un'animazione lunga si tengono montati solo i fotogrammi vicini.
 *
 * Cambiare solo [opacity] o [fadeDurationMillis] aggiorna lo strato dov'e'; cambiare [tiles], [tileSize], [minZoom],
 * [maxZoom], [attribution] o [scheme] rifa' la sua sorgente; cambiare [placement] o l'ordine lo sposta, tenendo la
 * sorgente.
 *
 * **I controlli** stanno qui, prima che i valori arrivino al codice nativo di MapLibre (che li tiene in interi piccoli e
 * non dice di no): un indirizzo con uno schema che MapLibre sa aprire ([TileSchemes]), un lato in [TileSizes], livelli in
 * [ZoomLevels]. Un valore fuori lancia `IllegalArgumentException` alla costruzione; il messaggio non riporta gli
 * indirizzi (possono portare una chiave).
 *
 * @param id unico nella lista, non vuoto: di due strati con lo stesso id la mappa tiene il primo, come per i segnaposto.
 * @param tiles gli indirizzi delle tessere (`{z}`, `{x}`, `{y}`), almeno uno, ognuno con uno schema di [TileSchemes]
 *   (`https://`, `http://`, `asset://`, `file://`, `mbtiles://`, `pmtiles://`); piu' d'uno sono server alternativi.
 * @param tileSize il lato delle tessere in pixel, in [TileSizes]: 256 (di serie) o 512.
 * @param minZoom il livello piu' lontano a cui il server ha tessere, in [ZoomLevels].
 * @param maxZoom il livello piu' vicino a cui il server ha tessere, in [ZoomLevels] e non sotto [minZoom]: oltre, la mappa
 *   ingrandisce quelle di [maxZoom].
 * @param opacity fra 0 e 1; fuori si ferma ai bordi ([appliedOpacity]).
 * @param fadeDurationMillis la dissolvenza dei cambi di opacita' e delle tessere nuove; 0 (di serie) subito.
 * @param attribution chi va citato (per esempio il servizio del radar): si aggiunge alla scritta dei crediti della mappa.
 * @param scheme come contano le righe le tessere: [FluidMapRasterScheme.Xyz] (di serie) o [FluidMapRasterScheme.Tms].
 */
@Immutable
data class FluidMapRasterLayer(
  val id: String,
  val tiles: List<String>,
  val tileSize: Int = 256,
  val minZoom: Int = 0,
  val maxZoom: Int = 22,
  val opacity: Float = 1f,
  val fadeDurationMillis: Long = 0L,
  val placement: FluidMapRasterPlacement = FluidMapRasterPlacement.BelowLabels,
  val attribution: String? = null,
  val scheme: FluidMapRasterScheme = FluidMapRasterScheme.Xyz,
) {
  init {
    require(id.isNotBlank()) { "Uno strato raster senza id" }
    require(tiles.isNotEmpty()) { "Lo strato raster «$id» non ha gli indirizzi delle tessere" }
    // Il messaggio non dice l'indirizzo: puo' portare la chiave del servizio.
    require(tiles.all(::fluidMapRasterTileUrlValid)) {
      "Lo strato raster «$id» ha un indirizzo delle tessere non valido: serve uno schema fra ${TileSchemes.joinToString()} " +
        "seguito dal percorso, senza spazi"
    }
    require(tileSize in TileSizes) { "Lato delle tessere non valido per «$id»: $tileSize (fra ${TileSizes.first} e ${TileSizes.last})" }
    require(minZoom in ZoomLevels && maxZoom in ZoomLevels && minZoom <= maxZoom) {
      "Livelli non validi per «$id»: $minZoom..$maxZoom (dentro ${ZoomLevels.first}..${ZoomLevels.last})"
    }
    require(!opacity.isNaN()) { "Opacita' non valida per «$id»" }
    require(fadeDurationMillis >= 0L) { "Dissolvenza negativa per «$id»: $fadeDurationMillis" }
  }

  /** L'opacita' che la mappa usa: [opacity] fermata fra 0 e 1. */
  val appliedOpacity: Float get() = opacity.coerceIn(0f, 1f)

  /** Vero se [other] usa la stessa sorgente: stesse tessere, stesso lato, stessi livelli, crediti e schema. */
  internal fun sameSource(other: FluidMapRasterLayer): Boolean =
    tiles == other.tiles && tileSize == other.tileSize && minZoom == other.minZoom && maxZoom == other.maxZoom &&
      attribution == other.attribution && scheme == other.scheme

  /** Vero se [other] si disegna uguale: stessa opacita' (dopo i bordi) e stessa dissolvenza. */
  internal fun samePaint(other: FluidMapRasterLayer): Boolean =
    appliedOpacity == other.appliedOpacity && fadeDurationMillis == other.fadeDurationMillis

  companion object {
    /**
     * I livelli che uno strato puo' dire: da 0 (il mondo in una tessera) a 24. MapLibre non va oltre 25,5 con la camera e
     * tiene i livelli delle sorgenti in un byte; oltre il 24 nessun servizio di tessere raster ne ha.
     */
    val ZoomLevels: IntRange = 0..24

    /** I lati delle tessere: MapLibre li tiene in 16 bit senza segno. Nella pratica 256 o 512. */
    val TileSizes: IntRange = 1..65_535

    /** Gli schemi degli indirizzi delle tessere che MapLibre sa aprire (rete, risorse dell'app, file, MBTiles, PMTiles). */
    val TileSchemes: List<String> = listOf("https", "http", "asset", "file", "mbtiles", "pmtiles")
  }
}

/**
 * FW-02 · Vero se [url] e' l'indirizzo di una tessera che MapLibre sa aprire: uno schema di
 * [FluidMapRasterLayer.TileSchemes], `://` e un percorso senza spazi. R36-C v2 · per `http` e `https` anche un host non
 * vuoto e, se c'e', una porta in cifre da 1 a 65 535: `https://?q={z}`, `http://example.org:abc/{z}/{x}/{y}` e le porte
 * 0 e 65 536 non passano. Puro.
 */
internal fun fluidMapRasterTileUrlValid(url: String): Boolean {
  val separator = url.indexOf("://")
  if (separator <= 0) return false
  val scheme = url.substring(0, separator).lowercase(java.util.Locale.ROOT)
  if (scheme !in FluidMapRasterLayer.TileSchemes) return false
  val rest = url.substring(separator + 3)
  if (rest.isEmpty() || rest.any { it.isWhitespace() || it.isISOControl() }) return false
  return (scheme != "http" && scheme != "https") || fluidMapRasterAuthorityValid(rest)
}

/**
 * R36-C v2 · L'autorita' di un indirizzo http o https ([rest]: quello che segue `://`, fino al primo `/`, `?` o `#`),
 * senza le credenziali prima di `@`: un host non vuoto (un IPv6 fra parentesi quadre, chiuse e non vuote) e una porta
 * assente o fatta di sole cifre, da 1 a 65 535. Puro.
 */
private fun fluidMapRasterAuthorityValid(rest: String): Boolean {
  val end = rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it }
  val authority = rest.substring(0, end).substringAfterLast('@')
  val port: String?
  if (authority.startsWith('[')) {
    val close = authority.indexOf(']')
    if (close <= 1) return false
    val after = authority.substring(close + 1)
    port = when {
      after.isEmpty() -> null
      after.startsWith(':') -> after.substring(1)
      else -> return false
    }
  } else {
    val colon = authority.lastIndexOf(':')
    val host = if (colon < 0) authority else authority.substring(0, colon)
    // R37 · Un host senza parentesi non ha «:» (gli IPv6 stanno fra parentesi quadre): «host::80» e «a:b:80» non passano.
    if (host.isEmpty() || ':' in host) return false
    port = if (colon < 0) null else authority.substring(colon + 1)
  }
  if (port == null) return true
  if (port.isEmpty() || port.any { it !in '0'..'9' }) return false
  // Gli zeri davanti non contano («00443» e' 443); piu' di cinque cifre significative e' comunque fuori.
  val digits = port.trimStart('0')
  if (digits.length > 5) return false
  return (digits.toIntOrNull() ?: 0) in 1..65_535
}

/**
 * FW-02 · Che cosa ha fatto un motore con gli strati raster, per le prove: lo dice [FluidSketchMapEngine.rasters] dopo
 * ogni composizione della mappa.
 *
 * @param layers gli strati montati, dal basso in alto: prima quelli [FluidMapRasterPlacement.BelowLabels] nell'ordine
 *   della lista, poi quelli [FluidMapRasterPlacement.Top].
 * @param stack tutti gli strati dello stile dal basso in alto, quelli dello stile compresi: nel disegno
 *   [FluidSketchMapEngine.BaseLayer], gli strati sotto le scritte, [FluidSketchMapEngine.LabelsLayer], quelli in cima.
 * @param styleLoads quante volte lo stile e' arrivato (il primo, poi ogni cambio di stile o di tema).
 * @param reapplied quante volte uno stile appena arrivato ha ricevuto tutti gli strati (la prima volta compresa).
 * @param added gli strati montati con la loro sorgente (nuovi nella lista, o di nuovo dopo uno stile nuovo).
 * @param updatedInPlace i cambi di sola opacita' o dissolvenza, fatti sullo strato montato.
 * @param recreated gli strati rifatti con la sorgente perche' sono cambiate le tessere, il lato, i livelli o i crediti.
 * @param moved gli strati rimessi a un altro posto (collocazione o ordine cambiati) tenendo la sorgente.
 * @param removed gli strati tolti perche' non sono piu' nella lista.
 */
@Immutable
data class FluidMapRasterStats(
  val layers: List<FluidMapRasterLayer> = emptyList(),
  val stack: List<String> = emptyList(),
  val styleLoads: Int = 0,
  val reapplied: Int = 0,
  val added: Int = 0,
  val updatedInPlace: Int = 0,
  val recreated: Int = 0,
  val moved: Int = 0,
  val removed: Int = 0,
)

/**
 * FW-02 · Gli strati nell'ordine in cui stanno nello stile, dal basso in alto: uno per id (il primo), prima quelli
 * sotto le scritte e poi quelli in cima, ognuno nell'ordine della lista. Puro.
 */
internal fun fluidMapRasterStack(layers: List<FluidMapRasterLayer>): List<FluidMapRasterLayer> {
  if (layers.isEmpty()) return emptyList()
  val seen = HashSet<String>()
  val unique = layers.filter { seen.add(it.id) }
  return unique.filter { it.placement == FluidMapRasterPlacement.BelowLabels } +
    unique.filter { it.placement == FluidMapRasterPlacement.Top }
}

/** FW-02 · I crediti della mappa con quelli degli strati raster in coda alla scritta corta e a quella compatta. Puro. */
internal fun FluidMapAttribution.withRasters(layers: List<FluidMapRasterLayer>): FluidMapAttribution {
  if (layers.isEmpty()) return this
  val extra = layers.mapNotNull { it.attribution?.trim()?.takeIf(String::isNotEmpty) }.distinct()
  if (extra.isEmpty()) return this
  val tail = extra.joinToString(" · ")
  return copy(short = "$short · $tail", compact = "$compact · $tail")
}

/** FW-02 · Dove si mette uno strato raster nello stile. */
internal sealed interface FluidMapRasterAnchor {
  /** Subito sotto lo strato raster [id], gia' montato. */
  data class BelowRaster(val id: String) : FluidMapRasterAnchor

  /** Subito sotto il primo strato di scritte dello stile. */
  data object BelowStyleLabels : FluidMapRasterAnchor

  /** In cima a tutto lo stile. */
  data object Top : FluidMapRasterAnchor
}

/**
 * FW-02 · Il posto dello strato [index] di [stack] ([fluidMapRasterStack]), sapendo che tutti quelli sopra di lui sono
 * gia' montati: sotto quello che gli sta sopra con la stessa collocazione; se no, sotto le scritte (o, in uno stile senza
 * scritte, sotto il primo strato in cima) per [FluidMapRasterPlacement.BelowLabels], in cima per
 * [FluidMapRasterPlacement.Top]. Puro.
 */
internal fun fluidMapRasterAnchor(stack: List<FluidMapRasterLayer>, index: Int, styleHasLabels: Boolean): FluidMapRasterAnchor {
  val layer = stack[index]
  val above = stack.getOrNull(index + 1)
  if (above != null && above.placement == layer.placement) return FluidMapRasterAnchor.BelowRaster(above.id)
  if (layer.placement == FluidMapRasterPlacement.Top) return FluidMapRasterAnchor.Top
  if (styleHasLabels) return FluidMapRasterAnchor.BelowStyleLabels
  return if (above != null) FluidMapRasterAnchor.BelowRaster(above.id) else FluidMapRasterAnchor.Top
}

/**
 * FW-02 · Lo stile su cui si montano gli strati raster: quello di MapLibre (`FluidMapLibreEngine`) o quello finto del
 * disegno ([FluidSketchRasterStyle]). Gli id sono quelli degli strati dell'app: il motore li traduce nei suoi. Tutto sul
 * thread principale.
 */
internal interface FluidMapRasterTarget {
  /** Vero se lo stile ha almeno uno strato di scritte (un `SymbolLayer`) suo. */
  val hasLabels: Boolean

  /** Aggiunge la sorgente delle tessere di [layer]. */
  fun addSource(layer: FluidMapRasterLayer)

  /** Toglie la sorgente dello strato [id] (il suo strato e' gia' stato tolto). */
  fun removeSource(id: String)

  /** Aggiunge lo strato di [layer] (la sorgente c'e' gia'), con opacita' e dissolvenza, al posto [anchor]. */
  fun addLayer(layer: FluidMapRasterLayer, anchor: FluidMapRasterAnchor)

  /** Toglie lo strato [id], lasciando la sorgente. */
  fun removeLayer(id: String)

  /** Cambia opacita' e dissolvenza dello strato montato di [layer], senza toglierlo. */
  fun updatePaint(layer: FluidMapRasterLayer)

  /**
   * Toglie ogni strato e ogni sorgente raster dell'app (dopo un errore, per ripartire puliti). R36-C v2: prova tutto
   * anche se una rimozione lancia; se qualcosa resta nello stile, lancia alla fine e lo tiene per la pulizia dopo.
   */
  fun clear()
}

/**
 * FW-02 · Chi tiene gli strati raster di una mappa allineati alla lista dell'app, con il minimo di lavoro: toglie quelli
 * usciti (prima lo strato, poi la sorgente), aggiorna sul posto opacita' e dissolvenza, rifa' la sorgente solo se cambiano
 * le tessere, sposta (tenendo la sorgente) quelli fuori ordine e mette ogni strato subito sotto quello che gli sta sopra.
 * Gli spostamenti sono i meno possibili: resta fermo il piu' lungo gruppo di strati gia' nell'ordine giusto.
 *
 * Uno stile nuovo (il tema, un altro stile) arriva senza gli strati dell'app: [styleGone] quando parte, [styleLoaded]
 * quando c'e', e la lista corrente si rimonta tutta. Tutto sul thread principale.
 */
internal class FluidMapRasterMounter {
  /** Gli strati montati adesso, dal basso in alto. */
  var mounted: List<FluidMapRasterLayer> = emptyList()
    private set

  /** I conti di quello che e' stato fatto (senza [FluidMapRasterStats.layers] ne' [FluidMapRasterStats.stack]). */
  var stats: FluidMapRasterStats = FluidMapRasterStats()
    private set

  /** Lo stile se ne va (ne arriva un altro): i suoi strati se ne vanno con lui, senza toccarlo. */
  fun styleGone() {
    mounted = emptyList()
  }

  /** E' arrivato uno stile nuovo, senza strati dell'app: si monta tutta la lista [layers]. */
  fun styleLoaded(target: FluidMapRasterTarget, layers: List<FluidMapRasterLayer>, onError: (RuntimeException) -> Unit) {
    mounted = emptyList()
    stats = stats.copy(styleLoads = stats.styleLoads + 1)
    applySafely(target, layers, onError)
    if (mounted.isNotEmpty()) stats = stats.copy(reapplied = stats.reapplied + 1)
  }

  /**
   * Come [apply], ma un errore dello stile (MapLibre lancia se una sorgente c'e' gia' o se manca lo strato di riferimento)
   * non esce: lo dice [onError], si tolgono tutti gli strati dell'app e si rimontano da capo, una volta.
   */
  fun applySafely(target: FluidMapRasterTarget, layers: List<FluidMapRasterLayer>, onError: (RuntimeException) -> Unit) {
    try {
      apply(target, layers)
    } catch (e: RuntimeException) {
      onError(e)
      mounted = emptyList()
      try {
        target.clear()
        apply(target, layers)
      } catch (again: RuntimeException) {
        onError(again)
        mounted = emptyList()
        try {
          target.clear()
        } catch (ignored: RuntimeException) {
          // Lo stile e' gia' andato: al prossimo stile si riparte da vuoti.
        }
      }
    }
  }

  /** Porta gli strati montati a [layers]. Un errore dello stile esce (lo prende [applySafely]). */
  fun apply(target: FluidMapRasterTarget, layers: List<FluidMapRasterLayer>) {
    val next = fluidMapRasterStack(layers)
    val old = mounted
    if (old.isEmpty() && next.isEmpty()) return
    val wanted = HashMap<String, FluidMapRasterLayer>(next.size * 2)
    for (layer in next) wanted[layer.id] = layer
    val before = HashMap<String, FluidMapRasterLayer>(old.size * 2)
    for (layer in old) before[layer.id] = layer
    var added = 0
    var inPlace = 0
    var recreated = 0
    var moved = 0
    var removed = 0
    // 1. Gli strati usciti dalla lista: prima lo strato, poi la sorgente (MapLibre non toglie una sorgente in uso).
    for (layer in old.asReversed()) {
      if (layer.id in wanted) continue
      target.removeLayer(layer.id)
      target.removeSource(layer.id)
      removed++
    }
    // 2. Le tessere cambiate: strato e sorgente via, tornano al loro posto qui sotto.
    val survivors = old.filter { it.id in wanted }
    val renewed = HashSet<String>()
    for (layer in survivors) {
      if (layer.sameSource(wanted.getValue(layer.id))) continue
      target.removeLayer(layer.id)
      target.removeSource(layer.id)
      renewed += layer.id
    }
    // 3. Fra quelli rimasti, sta fermo il gruppo piu' lungo gia' nell'ordine giusto con la stessa collocazione; gli
    // altri si tolgono (solo lo strato: la sorgente e le sue tessere restano) e si rimettono al loro posto.
    val position = HashMap<String, Int>(next.size * 2)
    next.forEachIndexed { i, layer -> position[layer.id] = i }
    val kept = survivors.filter { it.id !in renewed }
    val steady = kept.filter { it.placement == wanted.getValue(it.id).placement }
    val staying = HashSet<String>()
    for (i in longestIncreasingRun(steady.map { position.getValue(it.id) })) staying += steady[i].id
    for (layer in kept) if (layer.id !in staying) target.removeLayer(layer.id)
    // 4. Dall'alto in basso: ogni strato va subito sotto quello che gli sta sopra, che c'e' gia'.
    for (index in next.indices.reversed()) {
      val layer = next[index]
      if (layer.id in staying) {
        if (!before.getValue(layer.id).samePaint(layer)) {
          target.updatePaint(layer)
          inPlace++
        }
        continue
      }
      val known = layer.id in before
      if (!known || layer.id in renewed) target.addSource(layer)
      target.addLayer(layer, fluidMapRasterAnchor(next, index, target.hasLabels))
      when {
        !known -> added++
        layer.id in renewed -> recreated++
        else -> moved++
      }
    }
    mounted = next
    stats = stats.copy(
      added = stats.added + added,
      updatedInPlace = stats.updatedInPlace + inPlace,
      recreated = stats.recreated + recreated,
      moved = stats.moved + moved,
      removed = stats.removed + removed,
    )
  }
}

/**
 * Gli indici di [values] che fanno la piu' lunga sequenza crescente (a parita', la prima trovata): gli strati che possono
 * restare fermi. Quadratico: le liste degli strati sono corte. Puro.
 */
internal fun longestIncreasingRun(values: List<Int>): List<Int> {
  if (values.isEmpty()) return emptyList()
  val length = IntArray(values.size) { 1 }
  val previous = IntArray(values.size) { -1 }
  var best = 0
  for (i in values.indices) {
    for (j in 0 until i) {
      if (values[j] < values[i] && length[j] + 1 > length[i]) {
        length[i] = length[j] + 1
        previous[i] = j
      }
    }
    if (length[i] > length[best]) best = i
  }
  val out = ArrayList<Int>(length[best])
  var i = best
  while (i >= 0) {
    out += i
    i = previous[i]
  }
  out.reverse()
  return out
}

/**
 * FW-02 · La vita dello stile di una mappa con gli strati raster dell'app, uguale per MapLibre ([S] e' il suo `Style`) e
 * per il disegno. Tutto sul thread principale.
 *
 * - [styleRequested] quando parte uno stile nuovo (`setStyle`): il vecchio se ne va con i suoi strati, senza toccarlo.
 * - [styleLoaded] quando lo stile c'e': gli si monta tutta la lista corrente.
 * - [bound] quando la mappa si ricollega a uno stile **gia' caricato** (un [FluidMapState] nuovo sulla stessa vista):
 *   lo stile tiene i suoi strati e si riallinea solo la lista; uno stile caricato mai visto si monta da capo.
 * - [setLayers] la lista dell'app: subito se lo stile c'e', se no quando arriva.
 * - [styleFailed] lo stile che non arriva: vero solo la prima volta per tentativo (MapLibre ritenta le richieste e lo
 *   ripete), di nuovo vero **solo** dopo [styleRequested] (R36-C v2): lo stile che arriva ([styleLoaded], anche lo
 *   stesso riletto o uno caricato mai visto da [bound]) non riarma l'avviso, perche' un fallimento ripetuto dopo e'
 *   ancora quello del tentativo gia' detto all'app.
 */
internal class FluidMapStyleSession<S : Any>(
  private val targetFor: (S) -> FluidMapRasterTarget,
  private val isLoaded: (S) -> Boolean,
  private val onError: (RuntimeException) -> Unit,
) {
  private val mounter = FluidMapRasterMounter()
  private var style: S? = null
  private var target: FluidMapRasterTarget? = null
  private var failureTold = false

  /** La lista dell'app, l'ultima ricevuta. */
  var layers: List<FluidMapRasterLayer> = emptyList()
    private set

  /** Gli strati montati adesso, dal basso in alto. */
  val mounted: List<FluidMapRasterLayer> get() = mounter.mounted

  /** I conti del lavoro fatto. */
  val stats: FluidMapRasterStats get() = mounter.stats

  /** Lo stile caricato su cui stanno gli strati, o null mentre ne arriva uno. */
  val loadedStyle: S? get() = style

  fun styleRequested() {
    style = null
    target = null
    mounter.styleGone()
    failureTold = false
  }

  fun styleLoaded(loaded: S) {
    if (!isLoaded(loaded)) return
    // R36-C v2: qui l'avviso del fallimento non si riarma; lo riarma solo [styleRequested].
    if (loaded === style) {
      realign()
      return
    }
    val next = targetFor(loaded)
    style = loaded
    target = next
    mounter.styleLoaded(next, layers, onError)
  }

  fun bound(current: S?) {
    if (current == null || !isLoaded(current)) return
    if (current === style) realign() else styleLoaded(current)
  }

  fun setLayers(next: List<FluidMapRasterLayer>) {
    if (next == layers) return
    layers = next
    realign()
  }

  fun styleFailed(): Boolean {
    if (failureTold) return false
    failureTold = true
    return true
  }

  private fun realign() {
    val s = style ?: return
    val t = target ?: return
    if (!isLoaded(s)) return
    mounter.applySafely(t, layers, onError)
  }
}

/** FW-02 · Il prefisso degli strati e delle sorgenti raster dell'app in uno stile di MapLibre: `fluid-raster:<id>`. */
internal const val FluidMapRasterPrefix = "fluid-raster:"

/** FW-02 · Uno strato dello stile visto da [FluidMapOwnedRasterTarget]: il nome e se e' di scritte (un `SymbolLayer`). */
internal class FluidMapStyleLayerInfo(val id: String, val labels: Boolean)

/**
 * FW-02 · Le operazioni di uno stile vero che servono agli strati raster, coi nomi dello stile: il minimo che
 * `FluidMapLibreEngine` traduce in MapLibre (`RasterSource` con `TileSet`, `RasterLayer`), cosi' che il resto si provi
 * sul computer.
 */
internal interface FluidMapRasterStyleOps {
  /** Gli strati dello stile, dal basso in alto. */
  fun layers(): List<FluidMapStyleLayerInfo>

  fun addSource(sourceId: String, layer: FluidMapRasterLayer)

  fun removeSource(sourceId: String)

  /** Aggiunge lo strato [layerId] sulla sorgente [sourceId], gia' con opacita' e dissolvenza: sotto [belowId], o in cima se null. */
  fun addLayer(layerId: String, sourceId: String, layer: FluidMapRasterLayer, belowId: String?)

  fun removeLayer(layerId: String)

  /** Opacita' e dissolvenza dello strato [layerId] montato. */
  fun paint(layerId: String, layer: FluidMapRasterLayer)
}

/**
 * FW-02 · Gli strati raster dell'app su uno stile vero, coi nomi `fluid-raster:<id>` (strati e sorgenti hanno nomi
 * separati), **tenendo il conto di cio' che ha creato**: toglie, ritocca e pulisce ([clear]) solo i suoi strati e le sue
 * sorgenti, mai quelli dello stile, anche se uno stile dell'app avesse un nome che comincia allo stesso modo. Le scritte
 * sono il primo strato di simboli dello stile che non e' suo. Una per stile caricato.
 */
internal class FluidMapOwnedRasterTarget(private val ops: FluidMapRasterStyleOps) : FluidMapRasterTarget {
  private val ownedLayers = LinkedHashSet<String>()
  private val ownedSources = LinkedHashSet<String>()

  /** Il primo strato di scritte dello stile (non dell'app): si cerca una volta, gli strati dello stile non cambiano. */
  private val labels: String? by lazy(LazyThreadSafetyMode.NONE) {
    ops.layers().firstOrNull { it.labels && it.id !in ownedLayers }?.id
  }

  /** Gli strati e le sorgenti che ha creato lui, per le prove. */
  val owned: Pair<Set<String>, Set<String>> get() = ownedLayers.toSet() to ownedSources.toSet()

  override val hasLabels: Boolean get() = labels != null

  override fun addSource(layer: FluidMapRasterLayer) {
    val id = FluidMapRasterPrefix + layer.id
    ops.addSource(id, layer)
    ownedSources += id
  }

  override fun removeSource(id: String) {
    val sourceId = FluidMapRasterPrefix + id
    if (sourceId !in ownedSources) return
    ops.removeSource(sourceId)
    ownedSources -= sourceId
  }

  override fun addLayer(layer: FluidMapRasterLayer, anchor: FluidMapRasterAnchor) {
    val id = FluidMapRasterPrefix + layer.id
    val below = when (anchor) {
      is FluidMapRasterAnchor.BelowRaster -> (FluidMapRasterPrefix + anchor.id).also {
        check(it in ownedLayers) { "Il riferimento «${anchor.id}» non e' uno strato dell'app" }
      }
      FluidMapRasterAnchor.BelowStyleLabels -> checkNotNull(labels) { "Lo stile non ha scritte" }
      FluidMapRasterAnchor.Top -> null
    }
    ops.addLayer(id, id, layer, below)
    ownedLayers += id
  }

  override fun removeLayer(id: String) {
    val layerId = FluidMapRasterPrefix + id
    if (layerId !in ownedLayers) return
    ops.removeLayer(layerId)
    ownedLayers -= layerId
  }

  override fun updatePaint(layer: FluidMapRasterLayer) {
    val id = FluidMapRasterPrefix + layer.id
    check(id in ownedLayers) { "Lo strato «${layer.id}» non e' montato" }
    ops.paint(id, layer)
  }

  /**
   * Toglie solo i suoi strati e poi le sue sorgenti; quelli dello stile restano. R36-C v2: prova **ogni** strato e poi
   * **ogni** sorgente anche se una rimozione lancia (MapLibre non toglie, per esempio, la sorgente di uno strato rimasto),
   * e dimentica un nome solo quando la sua rimozione e' riuscita: quello che resta nello stile resta nel conto, e la
   * pulizia dopo ci riprova. Se qualcosa non si e' tolto, alla fine lancia il primo errore (gli altri soppressi dentro),
   * cosi' chi chiama ([FluidMapRasterMounter.applySafely]) sa che lo stile non e' pulito.
   */
  override fun clear() {
    var failure: RuntimeException? = null
    fun removeAll(owned: MutableSet<String>, remove: (String) -> Unit) {
      for (id in owned.toList()) {
        try {
          remove(id)
          owned -= id
        } catch (e: RuntimeException) {
          val first = failure
          if (first == null) failure = e else first.addSuppressed(e)
        }
      }
    }
    removeAll(ownedLayers, ops::removeLayer)
    removeAll(ownedSources, ops::removeSource)
    failure?.let { throw it }
  }
}

/**
 * FW-02 · Lo stile finto del disegno ([FluidSketchMapEngine]) per gli strati raster: la base
 * ([FluidSketchMapEngine.BaseLayer]) e le scritte ([FluidSketchMapEngine.LabelsLayer]), e in mezzo e sopra gli strati
 * dell'app. Uno per stile caricato. Severo come MapLibre: una sorgente doppia, uno strato senza sorgente o un
 * riferimento che manca lanciano.
 */
internal class FluidSketchRasterStyle : FluidMapRasterTarget {
  private val layers = arrayListOf(FluidSketchMapEngine.BaseLayer, FluidSketchMapEngine.LabelsLayer)
  private val sources = HashSet<String>()

  /** Gli strati, dal basso in alto. */
  fun stack(): List<String> = layers.toList()

  override val hasLabels: Boolean get() = FluidSketchMapEngine.LabelsLayer in layers

  override fun addSource(layer: FluidMapRasterLayer) {
    check(sources.add(layer.id)) { "La sorgente «${layer.id}» c'e' gia'" }
  }

  override fun removeSource(id: String) {
    check(id !in layers) { "La sorgente «$id» e' ancora in uso" }
    check(sources.remove(id)) { "La sorgente «$id» non c'e'" }
  }

  override fun addLayer(layer: FluidMapRasterLayer, anchor: FluidMapRasterAnchor) {
    check(layer.id in sources) { "Lo strato «${layer.id}» senza sorgente" }
    check(layer.id !in layers) { "Lo strato «${layer.id}» c'e' gia'" }
    val at = when (anchor) {
      is FluidMapRasterAnchor.BelowRaster -> layers.indexOf(anchor.id)
      FluidMapRasterAnchor.BelowStyleLabels -> layers.indexOf(FluidSketchMapEngine.LabelsLayer)
      FluidMapRasterAnchor.Top -> layers.size
    }
    check(at >= 0) { "Il riferimento di «${layer.id}» non c'e': $anchor" }
    layers.add(at, layer.id)
  }

  override fun removeLayer(id: String) {
    check(layers.remove(id)) { "Lo strato «$id» non c'e'" }
  }

  override fun updatePaint(layer: FluidMapRasterLayer) {
    check(layer.id in layers) { "Lo strato «${layer.id}» non c'e'" }
  }

  override fun clear() {
    layers.retainAll(setOf(FluidSketchMapEngine.BaseLayer, FluidSketchMapEngine.LabelsLayer))
    sources.clear()
  }
}
