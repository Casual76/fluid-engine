/*
 * engine-map (4.0, R37 · FW-15; R38 · FW-18): che cosa non si e' caricato, gli eventi delle tessere per sorgente e il
 * recupero dopo un errore. Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.map

import androidx.compose.runtime.Immutable

/**
 * R37 · FW-15 · Che cosa non si e' caricato.
 *
 * - [Style]: lo **stile** non arriva (la rete, un indirizzo sbagliato, un testo che MapLibre non legge). La mappa resta
 *   col colore dello stile: e' il caso del ripiego «La mappa non si carica».
 * - [Tile]: una **tessera della mappa** (dello stile) non arriva. Lo stile c'e' e il resto della mappa si vede.
 * - [RasterLayer]: una tessera di uno **strato raster dell'app** ([FluidMapRasterLayer]: un radar, un WMS) non arriva;
 *   [FluidMapLoadFailure.rasterLayerId] dice quale.
 *
 * Cosa dice MapLibre 13.7.1 (letto nel suo codice nativo, `android-v13.7.1`, il 9/12/2026): `onDidFailLoadingMap` parte
 * **solo** per lo stile (`Map::Impl::onStyleError`: scaricamento o lettura dello stile); l'errore di una tessera o di
 * una sorgente non ci arriva mai. La tessera che non arriva per un errore della rete o del server la dice
 * `OnTileActionListener` con `TileOperation.Error` e il nome della sorgente; una risposta **404** per MapLibre e' una
 * tessera vuota, non un errore, e non si dice.
 */
enum class FluidMapLoadFailureKind { Style, Tile, RasterLayer }

/**
 * R37 · FW-15 · Un caricamento fallito: il tipo ([kind]), un motivo da leggere nei registri ([message], senza indirizzi
 * completi ne' chiavi: di un indirizzo resta il dominio) e, per una tessera di uno strato dell'app, il suo id
 * ([rasterLayerId], null negli altri casi).
 *
 * **[message] e' per i registri e per chi sviluppa, non da mostrare all'utente**: e' scritto in italiano, in una lingua
 * sola e senza traduzioni, e per lo stile porta il testo che MapLibre da' (in inglese, e puo' essere vuoto). Quello che
 * l'app dice alla persona («La mappa non si carica») lo sceglie lei, nella sua lingua, dal [kind].
 *
 * Lo stile si dice **una volta per tentativo** (MapLibre ritenta e ripete il fallimento); una tessera **una volta per
 * sorgente** finche' non arriva uno stile nuovo, lo strato non cambia tessere (un altro fotogramma del radar), lo strato
 * non viene rimosso/rimontato o la sorgente non recupera ([FluidMapLoadRecovery]).
 */
@Immutable
data class FluidMapLoadFailure(
  val kind: FluidMapLoadFailureKind,
  val message: String,
  val rasterLayerId: String? = null,
)

/**
 * R38 · FW-18 · Un caricamento che era fallito ([FluidMapLoadFailure]) e' tornato a funzionare: lo stile
 * ([FluidMapLoadFailureKind.Style]), una tessera della mappa ([FluidMapLoadFailureKind.Tile]) o una tessera di uno
 * strato raster dell'app ([FluidMapLoadFailureKind.RasterLayer], con il suo [rasterLayerId]).
 *
 * Arriva una volta per sorgente dopo un errore segnalato, e riarma subito la porta degli errori per quella sorgente.
 */
@Immutable
data class FluidMapLoadRecovery(
  val kind: FluidMapLoadFailureKind,
  val rasterLayerId: String? = null,
)

/**
 * R38 · FW-18 · Lo stato del ciclo di vita di una tessera segnalato dal motore (da `TileOperation` di MapLibre).
 */
enum class FluidMapTileEventKind {
  RequestedFromCache,
  RequestedFromNetwork,
  LoadedFromNetwork,
  LoadedFromCache,
  ParseStarted,
  ParseFinished,
  Cancelled,
  Error,
}

/**
 * R38 · FW-18 · Un evento di tessera per sorgente: il tipo ([kind]), il nome della sorgente del motore ([sourceId]),
 * l'eventuale id dello strato raster dell'app ([rasterLayerId], null per le sorgenti dello stile della mappa) e le
 * coordinate della tessera ([zoom], [x], [y]) per i conteggi di avanzamento dell'app (mai scritte nei log).
 */
@Immutable
data class FluidMapTileEvent(
  val kind: FluidMapTileEventKind,
  val sourceId: String,
  val rasterLayerId: String? = null,
  val zoom: Int = 0,
  val x: Int = 0,
  val y: Int = 0,
)

/** R37 · FW-15 · Il motivo di un fallimento per l'app: quello del motore, senza indirizzi ne' chiavi; vuoto se non c'e'. */
internal fun fluidMapLoadFailureMessage(reason: String?): String =
  if (reason.isNullOrBlank()) "" else fluidMapLogReason(reason)

/** R38 · FW-18 · Estrae l'id dello strato raster dell'app da [sourceId] se ha prefisso [FluidMapRasterPrefix]. */
internal fun fluidMapRasterIdFromSource(sourceId: String): String? =
  if (sourceId.startsWith(FluidMapRasterPrefix)) sourceId.removePrefix(FluidMapRasterPrefix) else null

/**
 * R37 · FW-15 + R38 · FW-18 · La porta delle tessere che non arrivano e del loro recupero, uguale per MapLibre e per il
 * disegno: da una sorgente che fallisce al motivo tipato, una volta sola per sorgente; quando una tessera della stessa
 * sorgente torna a caricarsi o a essere decodificata ([succeeded]), emette [FluidMapLoadRecovery] e riarma la sorgente.
 *
 * Una sorgente `fluid-raster:<id>` e' uno strato dell'app ([FluidMapLoadFailureKind.RasterLayer]) se e' ancora nella
 * lista, se no niente (un fotogramma gia' tolto); ogni altra sorgente e' della mappa ([FluidMapLoadFailureKind.Tile]).
 * [syncLayers] pulisce gli strati tolti o con tessere cambiate (cosi' un rimontaggio riparte pulito); [styleRequested] e
 * [reset] riarmano tutto. Sul thread principale.
 */
internal class FluidMapTileFailureGate {
  /** Le sorgenti gia' dette, con le tessere dello strato quando l'hanno detto (null per quelle della mappa). */
  private val told = HashMap<String, List<String>?>()

  fun styleRequested() {
    told.clear()
  }

  /** R38 · FW-18 · Azzeramento completo della porta (smontaggio / rimontaggio della superficie). */
  fun reset() {
    told.clear()
  }

  /**
   * R38 · FW-18 · Allinea la porta alla lista corrente degli strati raster: dimentica ogni strato rimosso o le cui
   * tessere sono cambiate, cosi' rimontare lo stesso strato con gli stessi URL riparte pulito.
   */
  fun syncLayers(layers: List<FluidMapRasterLayer>) {
    if (told.isEmpty()) return
    val currentBySource = HashMap<String, List<String>>(layers.size * 2)
    for (layer in layers) {
      val key = FluidMapRasterPrefix + layer.id
      if (key !in currentBySource) currentBySource[key] = layer.tiles
    }
    val iterator = told.entries.iterator()
    while (iterator.hasNext()) {
      val entry = iterator.next()
      if (!entry.key.startsWith(FluidMapRasterPrefix)) continue
      val activeTiles = currentBySource[entry.key]
      if (activeTiles == null || activeTiles != entry.value) {
        iterator.remove()
      }
    }
  }

  fun failed(sourceId: String, layers: List<FluidMapRasterLayer>): FluidMapLoadFailure? {
    val rasterId = fluidMapRasterIdFromSource(sourceId)
    val layer = rasterId?.let { id -> layers.firstOrNull { it.id == id } }
    if (rasterId != null && layer == null) return null
    val signature = layer?.tiles
    if (told.containsKey(sourceId) && told[sourceId] == signature) return null
    told[sourceId] = signature
    return if (rasterId != null) {
      FluidMapLoadFailure(FluidMapLoadFailureKind.RasterLayer, "una tessera dello strato non si carica", rasterId)
    } else {
      FluidMapLoadFailure(FluidMapLoadFailureKind.Tile, "una tessera della mappa non si carica")
    }
  }

  /**
   * R38 · FW-18 · Una tessera di [sourceId] si e' caricata o e' stata decodificata: se la sorgente era in stato di
   * errore la riarma e restituisce [FluidMapLoadRecovery], altrimenti null.
   */
  fun succeeded(sourceId: String, layers: List<FluidMapRasterLayer>): FluidMapLoadRecovery? {
    if (!told.containsKey(sourceId)) return null
    val rasterId = fluidMapRasterIdFromSource(sourceId)
    val previousSignature = told.remove(sourceId)
    if (rasterId != null) {
      val layer = layers.firstOrNull { it.id == rasterId } ?: return null
      if (previousSignature != null && layer.tiles != previousSignature) return null
      return FluidMapLoadRecovery(FluidMapLoadFailureKind.RasterLayer, rasterId)
    }
    return FluidMapLoadRecovery(FluidMapLoadFailureKind.Tile, null)
  }
}
