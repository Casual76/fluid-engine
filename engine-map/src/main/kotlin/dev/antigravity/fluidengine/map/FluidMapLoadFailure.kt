/*
 * engine-map (4.0, R37 · FW-15): che cosa non si e' caricato, con un motivo tipato. Codice del Fluid Engine.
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
 * sorgente** finche' non arriva uno stile nuovo o lo strato non cambia tessere (un altro fotogramma del radar).
 */
@Immutable
data class FluidMapLoadFailure(
  val kind: FluidMapLoadFailureKind,
  val message: String,
  val rasterLayerId: String? = null,
)

/** R37 · FW-15 · Il motivo di un fallimento per l'app: quello del motore, senza indirizzi ne' chiavi; vuoto se non c'e'. */
internal fun fluidMapLoadFailureMessage(reason: String?): String =
  if (reason.isNullOrBlank()) "" else fluidMapLogReason(reason)

/**
 * R37 · FW-15 · La porta delle tessere che non arrivano, uguale per MapLibre e per il disegno: da una sorgente che fallisce
 * al motivo tipato, una volta sola per sorgente. Una sorgente `fluid-raster:<id>` e' uno strato dell'app
 * ([FluidMapLoadFailureKind.RasterLayer]) se e' ancora nella lista, se no niente (un fotogramma gia' tolto); ogni altra
 * sorgente e' della mappa ([FluidMapLoadFailureKind.Tile]). Lo stesso strato con altre tessere si dice di nuovo;
 * [styleRequested] riarma tutto. Sul thread principale.
 */
internal class FluidMapTileFailureGate {
  /** Le sorgenti gia' dette, con le tessere dello strato quando l'hanno detto (null per quelle della mappa). */
  private val told = HashMap<String, List<String>?>()

  fun styleRequested() {
    told.clear()
  }

  fun failed(sourceId: String, layers: List<FluidMapRasterLayer>): FluidMapLoadFailure? {
    val rasterId = if (sourceId.startsWith(FluidMapRasterPrefix)) sourceId.removePrefix(FluidMapRasterPrefix) else null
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
}
