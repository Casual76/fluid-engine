package dev.antigravity.fluidengine.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * R36 · FW-02 · Gli strati raster dell'app sopra la mappa, nel codice puro: il modello e i suoi controlli, l'ordine nello
 * stile (sotto le scritte e in cima), l'allineamento con il minimo di lavoro (l'opacita' sul posto, zero sorgenti rifatte
 * in un radar a fotogrammi, gli strati a opacita' 0 sempre montati, la sorgente rifatta solo se cambiano le tessere, gli
 * spostamenti minimi), lo stile nuovo che li riceve tutti, l'errore dello stile da cui si riparte, i crediti e l'opacita'
 * invisibile per MapLibre. Lo stile qui e' finto e severo come MapLibre.
 */
class R36MapRasterLayersTest {
  private fun raster(
    id: String,
    opacity: Float = 1f,
    placement: FluidMapRasterPlacement = FluidMapRasterPlacement.BelowLabels,
    tiles: String = "https://tiles.example.org/$id/{z}/{x}/{y}.png",
    fade: Long = 0L,
    attribution: String? = null,
  ) = FluidMapRasterLayer(id, listOf(tiles), opacity = opacity, fadeDurationMillis = fade, placement = placement, attribution = attribution)

  private val top = FluidMapRasterPlacement.Top

  /**
   * Uno stile finto con gli strati dello stile ([base], le scritte se [labels]) e quelli dell'app; registra ogni
   * operazione e lancia come MapLibre: sorgente doppia, strato senza sorgente, sorgente tolta mentre e' in uso, riferimento
   * che manca.
   */
  private class RecordingStyle(labels: Boolean = true, private val failOnAddLayer: Int = -1) : FluidMapRasterTarget {
    val layers = ArrayList<String>().apply {
      add("base")
      if (labels) add("labels")
    }
    val sources = LinkedHashSet<String>()
    val operations = ArrayList<String>()
    private var addLayerCalls = 0

    override val hasLabels: Boolean get() = "labels" in layers

    override fun addSource(layer: FluidMapRasterLayer) {
      operations += "addSource ${layer.id}"
      check(sources.add(layer.id)) { "sorgente doppia ${layer.id}" }
    }

    override fun removeSource(id: String) {
      operations += "removeSource $id"
      check(id !in layers) { "sorgente $id in uso" }
      check(sources.remove(id)) { "sorgente $id assente" }
    }

    override fun addLayer(layer: FluidMapRasterLayer, anchor: FluidMapRasterAnchor) {
      operations += "addLayer ${layer.id}"
      if (addLayerCalls++ == failOnAddLayer) throw IllegalStateException("MapLibre lancia (finto)")
      check(layer.id in sources) { "strato ${layer.id} senza sorgente" }
      check(layer.id !in layers) { "strato ${layer.id} doppio" }
      val at = when (anchor) {
        is FluidMapRasterAnchor.BelowRaster -> layers.indexOf(anchor.id)
        FluidMapRasterAnchor.BelowStyleLabels -> layers.indexOf("labels")
        FluidMapRasterAnchor.Top -> layers.size
      }
      check(at >= 0) { "riferimento $anchor assente" }
      layers.add(at, layer.id)
    }

    override fun removeLayer(id: String) {
      operations += "removeLayer $id"
      check(layers.remove(id)) { "strato $id assente" }
    }

    override fun updatePaint(layer: FluidMapRasterLayer) {
      operations += "updatePaint ${layer.id}"
      check(layer.id in layers) { "strato ${layer.id} assente" }
    }

    override fun clear() {
      operations += "clear"
      layers.retainAll(setOf("base", "labels"))
      sources.clear()
    }
  }

  private fun FluidMapRasterMounter.applyAll(style: FluidMapRasterTarget, layers: List<FluidMapRasterLayer>) =
    applySafely(style, layers) { throw AssertionError("errore inatteso", it) }

  // --- Il modello -------------------------------------------------------------------------------------------------

  @Test
  fun `il modello ha i valori di serie del contratto e rifiuta gli strati senza senso`() {
    val layer = FluidMapRasterLayer("radar", listOf("https://r.example.org/{z}/{x}/{y}.png"))
    assertEquals(256, layer.tileSize)
    assertEquals(0, layer.minZoom)
    assertEquals(22, layer.maxZoom)
    assertEquals(1f, layer.opacity)
    assertEquals(0L, layer.fadeDurationMillis)
    assertEquals(FluidMapRasterPlacement.BelowLabels, layer.placement)
    assertEquals(null, layer.attribution)
    fun rejects(what: String, make: () -> Unit) {
      try {
        make()
        fail("doveva rifiutare: $what")
      } catch (expected: IllegalArgumentException) {
        assertTrue(what, expected.message!!.isNotBlank())
      }
    }
    val ok = listOf("https://tiles.example.org/{z}/{x}/{y}.png")
    rejects("id vuoto") { FluidMapRasterLayer(" ", ok) }
    rejects("senza tessere") { FluidMapRasterLayer("a", emptyList()) }
    rejects("lato zero") { FluidMapRasterLayer("a", ok, tileSize = 0) }
    rejects("livelli rovesciati") { FluidMapRasterLayer("a", ok, minZoom = 9, maxZoom = 3) }
    rejects("livello negativo") { FluidMapRasterLayer("a", ok, minZoom = -1) }
    rejects("opacita' NaN") { FluidMapRasterLayer("a", ok, opacity = Float.NaN) }
    rejects("dissolvenza negativa") { FluidMapRasterLayer("a", ok, fadeDurationMillis = -1) }
    assertEquals(FluidMapRasterScheme.Xyz, layer.scheme)
  }

  /**
   * Review R36 (6) · I valori arrivano al codice nativo di MapLibre, che li tiene in interi piccoli e non dice di no: il
   * lato in 16 bit senza segno, i livelli in un byte (e la camera non passa 25,5), l'indirizzo aperto per schema. Il
   * modello li ferma prima, alla costruzione, senza dire l'indirizzo nel messaggio (puo' portare una chiave).
   */
  @Test
  fun `lato, livelli e indirizzi si controllano prima di arrivare a MapLibre`() {
    val ok = listOf("https://tiles.example.org/{z}/{x}/{y}.png")
    fun rejects(what: String, make: () -> Unit) {
      try {
        make()
        fail("doveva rifiutare: $what")
      } catch (expected: IllegalArgumentException) {
        assertFalse("il messaggio non dice l'indirizzo: ${expected.message}", expected.message!!.contains("secret-key"))
      }
    }
    // Il lato: da 1 a 65 535.
    rejects("lato 65 536") { FluidMapRasterLayer("a", ok, tileSize = 65_536) }
    rejects("lato negativo") { FluidMapRasterLayer("a", ok, tileSize = -256) }
    assertEquals(65_535, FluidMapRasterLayer("a", ok, tileSize = 65_535).tileSize)
    assertEquals(512, FluidMapRasterLayer("a", ok, tileSize = 512).tileSize)
    // I livelli: da 0 a 24, il minimo non sopra il massimo.
    rejects("massimo 25") { FluidMapRasterLayer("a", ok, maxZoom = 25) }
    rejects("minimo 25") { FluidMapRasterLayer("a", ok, minZoom = 25, maxZoom = 25) }
    rejects("massimo 255") { FluidMapRasterLayer("a", ok, maxZoom = 255) }
    assertEquals(24, FluidMapRasterLayer("a", ok, minZoom = 24, maxZoom = 24).maxZoom)
    assertEquals(0..24, FluidMapRasterLayer.ZoomLevels)
    assertEquals(1..65_535, FluidMapRasterLayer.TileSizes)
    // Gli indirizzi: uno schema che MapLibre sa aprire, `://` e un percorso senza spazi.
    for (bad in listOf("", " ", "t", "tiles/{z}/{x}/{y}.png", "://x/{z}", "https://", "ftp://example.org/{z}/{x}/{y}.png",
      "javascript://x", "https://example.org/a b/{z}.png", "https://example.org/\u0000{z}", "https:/example.org/{z}")) {
      rejects("indirizzo «$bad»") { FluidMapRasterLayer("a", listOf(bad)) }
      assertFalse(bad, fluidMapRasterTileUrlValid(bad))
    }
    // R36-C v2 (3) · http e https vogliono un host e, se c'e', una porta da 1 a 65 535 scritta in cifre.
    for (bad in listOf("https://?q={z}", "https:///{z}/{x}/{y}.png", "http://#{z}", "https://user@/{z}",
      "http://example.org:abc/{z}/{x}/{y}", "http://example.org:0/{z}/{x}/{y}", "http://example.org:65536/{z}/{x}/{y}",
      "http://example.org:/{z}", "http://example.org:+80/{z}", "http://example.org:-1/{z}",
      "http://example.org:99999999999999999999/{z}", "https://[::1/{z}", "https://[]/{z}", "https://:8080/{z}")) {
      rejects("indirizzo «$bad»") { FluidMapRasterLayer("a", listOf(bad)) }
      assertFalse(bad, fluidMapRasterTileUrlValid(bad))
    }
    for (good in listOf("http://example.org:1/{z}/{x}/{y}.png", "https://example.org:65535/{z}/{x}/{y}.png",
      "https://example.org:00443/{z}", "https://example.org?layer={z}", "https://example.org", "https://[::1]:8443/{z}/{x}/{y}.png",
      "http://[fe80::1]/{z}", "https://user:pa55@tiles.example.org:8080/{z}/{x}/{y}.png", "https://{s}.example.org/{z}")) {
      assertTrue(good, fluidMapRasterTileUrlValid(good))
    }
    rejects("uno valido e uno no") { FluidMapRasterLayer("a", ok + "t") }
    rejects("con la chiave") { FluidMapRasterLayer("a", listOf("https://x.example.org/{z}?key=secret-key bad")) }
    for (good in listOf("https://a.example.org/{z}/{x}/{y}.png", "http://10.0.2.2:8080/{z}/{x}/{y}.png",
      "HTTPS://Example.org/{z}/{x}/{y}.webp", "asset://radar/{z}/{x}/{y}.png", "file:///sdcard/tiles/{z}/{x}/{y}.png",
      "mbtiles:///data/user/0/app/radar.mbtiles", "pmtiles://https://example.org/radar.pmtiles")) {
      assertTrue(good, fluidMapRasterTileUrlValid(good))
      assertEquals(listOf(good), FluidMapRasterLayer("a", listOf(good)).tiles)
    }
  }

  /** Review R36 (2) · XYZ e TMS: lo schema e' della sorgente, e passare dall'uno all'altro la rifa' allo stesso posto. */
  @Test
  fun `lo schema XYZ o TMS sta nella sorgente e cambiarlo la rifa'`() {
    val xyz = raster("a")
    val tms = xyz.copy(scheme = FluidMapRasterScheme.Tms)
    assertFalse(xyz.sameSource(tms))
    assertTrue(xyz.samePaint(tms))
    assertEquals("xyz", mapLibreTileScheme(FluidMapRasterScheme.Xyz))
    assertEquals("tms", mapLibreTileScheme(FluidMapRasterScheme.Tms))
    val style = RecordingStyle()
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(style, listOf(raster("z"), xyz, raster("t", placement = top)))
    style.operations.clear()
    mounter.applyAll(style, listOf(raster("z"), tms, raster("t", placement = top)))
    assertEquals(listOf("removeLayer a", "removeSource a", "addSource a", "addLayer a"), style.operations)
    assertEquals(listOf("base", "z", "a", "labels", "t"), style.layers)
    assertEquals(1, mounter.stats.recreated)
    assertEquals(FluidMapRasterScheme.Tms, mounter.mounted.first { it.id == "a" }.scheme)
    // E indietro.
    mounter.applyAll(style, listOf(raster("z"), xyz, raster("t", placement = top)))
    assertEquals(2, mounter.stats.recreated)
    assertEquals(listOf("base", "z", "a", "labels", "t"), style.layers)
  }

  @Test
  fun `l'opacita' fuori da 0 e 1 si ferma ai bordi, e per MapLibre lo 0 e' invisibile ma disegnato`() {
    assertEquals(1f, raster("a", opacity = 1.7f).appliedOpacity)
    assertEquals(0f, raster("a", opacity = -0.3f).appliedOpacity)
    assertEquals(0.4f, raster("a", opacity = 0.4f).appliedOpacity)
    // A 0 esatto MapLibre non disegna lo strato e non ne scarica le tessere: il fotogramma nascosto non si preparerebbe.
    assertEquals(MapLibreHiddenRasterOpacity, mapLibreRasterOpacity(raster("a", opacity = 0f)))
    assertEquals(MapLibreHiddenRasterOpacity, mapLibreRasterOpacity(raster("a", opacity = -2f)))
    assertTrue("invisibile in un colore a 8 bit", MapLibreHiddenRasterOpacity > 0f && MapLibreHiddenRasterOpacity * 255f < 0.5f)
    assertEquals(0.4f, mapLibreRasterOpacity(raster("a", opacity = 0.4f)))
    assertEquals(1f, mapLibreRasterOpacity(raster("a", opacity = 3f)))
  }

  @Test
  fun `l'ordine nello stile mette prima quelli sotto le scritte e tiene il primo di due id uguali`() {
    val stack = fluidMapRasterStack(
      listOf(raster("t1", placement = top), raster("a"), raster("t2", placement = top), raster("b"), raster("a", opacity = 0.2f)),
    )
    assertEquals(listOf("a", "b", "t1", "t2"), stack.map { it.id })
    assertEquals("il primo dei due «a»", 1f, stack.first().opacity)
    // Il posto: sotto il vicino di sopra con la stessa collocazione, se no sotto le scritte o in cima.
    assertEquals(FluidMapRasterAnchor.BelowRaster("b"), fluidMapRasterAnchor(stack, 0, styleHasLabels = true))
    assertEquals(FluidMapRasterAnchor.BelowStyleLabels, fluidMapRasterAnchor(stack, 1, styleHasLabels = true))
    assertEquals(FluidMapRasterAnchor.BelowRaster("t1"), fluidMapRasterAnchor(stack, 1, styleHasLabels = false))
    assertEquals(FluidMapRasterAnchor.BelowRaster("t2"), fluidMapRasterAnchor(stack, 2, styleHasLabels = true))
    assertEquals(FluidMapRasterAnchor.Top, fluidMapRasterAnchor(stack, 3, styleHasLabels = true))
    assertEquals(FluidMapRasterAnchor.Top, fluidMapRasterAnchor(listOf(raster("x")), 0, styleHasLabels = false))
  }

  // --- L'allineamento ----------------------------------------------------------------------------------------------

  @Test
  fun `gli strati sotto le scritte vanno sotto il primo strato di scritte, quelli in cima sopra tutto`() {
    val style = RecordingStyle()
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(style, listOf(raster("t1", placement = top), raster("a"), raster("b"), raster("t2", placement = top)))
    assertEquals(listOf("base", "a", "b", "labels", "t1", "t2"), style.layers)
    assertEquals(setOf("a", "b", "t1", "t2"), style.sources)
    assertEquals(4, mounter.stats.added)
    assertEquals(listOf("a", "b", "t1", "t2"), mounter.mounted.map { it.id })
  }

  @Test
  fun `in uno stile senza scritte quelli sotto le scritte stanno comunque sotto quelli in cima`() {
    val style = RecordingStyle(labels = false)
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(style, listOf(raster("t1", placement = top), raster("a")))
    assertEquals(listOf("base", "a", "t1"), style.layers)
    mounter.applyAll(style, listOf(raster("t1", placement = top), raster("a"), raster("b")))
    assertEquals(listOf("base", "a", "b", "t1"), style.layers)
    mounter.applyAll(style, listOf(raster("a"), raster("b")))
    assertEquals(listOf("base", "a", "b"), style.layers)
  }

  @Test
  fun `cambiare solo opacita' o dissolvenza aggiorna lo strato dov'e', senza rifare niente`() {
    val style = RecordingStyle()
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(style, listOf(raster("a"), raster("b"), raster("t", placement = top)))
    style.operations.clear()
    mounter.applyAll(style, listOf(raster("a", opacity = 0.3f), raster("b", fade = 250L), raster("t", placement = top)))
    assertEquals(listOf("updatePaint b", "updatePaint a"), style.operations)
    assertEquals(2, mounter.stats.updatedInPlace)
    assertEquals(0, mounter.stats.recreated)
    assertEquals(0, mounter.stats.moved)
    assertEquals(0, mounter.stats.removed)
    assertEquals(3, mounter.stats.added)
    assertEquals(listOf("base", "a", "b", "labels", "t"), style.layers)
    // Un'opacita' che dopo i bordi e' la stessa non tocca niente; la stessa lista nemmeno.
    style.operations.clear()
    mounter.applyAll(style, listOf(raster("a", opacity = -1f), raster("b", fade = 250L), raster("t", placement = top)))
    assertEquals(listOf("updatePaint a"), style.operations)
    style.operations.clear()
    mounter.applyAll(style, listOf(raster("a", opacity = -5f), raster("b", fade = 250L), raster("t", placement = top)))
    assertTrue(style.operations.toString(), style.operations.isEmpty())
  }

  @Test
  fun `un radar a sei fotogrammi gira cento volte senza togliere ne' rifare una sorgente`() {
    val style = RecordingStyle()
    val mounter = FluidMapRasterMounter()
    val frames = (0 until 6).map { "radar-$it" }
    fun frame(visible: Int) = frames.mapIndexed { i, id -> raster(id, opacity = if (i == visible) 0.8f else 0f, fade = 180L, attribution = "Radar") }
    mounter.applyAll(style, frame(0))
    assertEquals("tutti montati, anche quelli a opacita' 0", listOf("base") + frames + "labels", style.layers)
    style.operations.clear()
    for (step in 1..100) mounter.applyAll(style, frame(step % frames.size))
    assertTrue("solo opacita'", style.operations.all { it.startsWith("updatePaint ") })
    assertEquals("due strati per passo", 200, style.operations.size)
    assertEquals(200, mounter.stats.updatedInPlace)
    assertEquals(6, mounter.stats.added)
    assertEquals(0, mounter.stats.recreated)
    assertEquals(0, mounter.stats.moved)
    assertEquals(0, mounter.stats.removed)
    assertEquals(listOf("base") + frames + "labels", style.layers)
    assertEquals(frames.toSet(), style.sources)
  }

  @Test
  fun `tessere nuove rifanno solo quello strato e la sua sorgente, allo stesso posto`() {
    val style = RecordingStyle()
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(style, listOf(raster("a"), raster("b"), raster("c")))
    style.operations.clear()
    mounter.applyAll(style, listOf(raster("a"), raster("b", tiles = "https://other.example.org/{z}/{x}/{y}.png"), raster("c")))
    assertEquals(listOf("removeLayer b", "removeSource b", "addSource b", "addLayer b"), style.operations)
    assertEquals(listOf("base", "a", "b", "c", "labels"), style.layers)
    assertEquals(1, mounter.stats.recreated)
    // Anche lato, livelli e crediti stanno nella sorgente.
    style.operations.clear()
    mounter.applyAll(style, listOf(raster("a").copy(tileSize = 512), raster("b", tiles = "https://other.example.org/{z}/{x}/{y}.png"), raster("c")))
    mounter.applyAll(style, listOf(raster("a").copy(tileSize = 512, maxZoom = 12), raster("b", tiles = "https://other.example.org/{z}/{x}/{y}.png"), raster("c")))
    mounter.applyAll(style, listOf(raster("a").copy(tileSize = 512, maxZoom = 12, attribution = "X"), raster("b", tiles = "https://other.example.org/{z}/{x}/{y}.png"), raster("c")))
    assertEquals(4, mounter.stats.recreated)
    assertEquals(listOf("base", "a", "b", "c", "labels"), style.layers)
  }

  @Test
  fun `cambiare collocazione o ordine sposta lo strato e tiene la sorgente con le sue tessere`() {
    val style = RecordingStyle()
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(style, listOf(raster("a"), raster("b"), raster("c"), raster("d")))
    style.operations.clear()
    // «b» sale in cima: solo il suo strato si toglie e si rimette.
    mounter.applyAll(style, listOf(raster("a"), raster("b", placement = top), raster("c"), raster("d")))
    assertEquals(listOf("removeLayer b", "addLayer b"), style.operations)
    assertEquals(listOf("base", "a", "c", "d", "labels", "b"), style.layers)
    // L'ultimo sotto le scritte passa primo: si sposta lui solo (gli altri sono gia' in ordine).
    style.operations.clear()
    mounter.applyAll(style, listOf(raster("d"), raster("a"), raster("b", placement = top), raster("c")))
    assertEquals(listOf("removeLayer d", "addLayer d"), style.operations)
    assertEquals(listOf("base", "d", "a", "c", "labels", "b"), style.layers)
    assertEquals(2, mounter.stats.moved)
    assertEquals(0, mounter.stats.recreated)
    assertTrue("nessuna sorgente toccata", style.operations.none { "Source" in it })
  }

  @Test
  fun `uno strato che esce si toglie, prima lo strato e poi la sorgente`() {
    val style = RecordingStyle()
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(style, listOf(raster("a"), raster("b"), raster("t", placement = top)))
    style.operations.clear()
    mounter.applyAll(style, listOf(raster("a")))
    assertEquals(listOf("removeLayer t", "removeSource t", "removeLayer b", "removeSource b"), style.operations)
    assertEquals(listOf("base", "a", "labels"), style.layers)
    assertEquals(setOf("a"), style.sources)
    assertEquals(2, mounter.stats.removed)
    mounter.applyAll(style, emptyList())
    assertEquals(listOf("base", "labels"), style.layers)
    assertTrue(style.sources.isEmpty())
    assertEquals(3, mounter.stats.removed)
  }

  @Test
  fun `uno stile nuovo riceve tutti gli strati nello stesso ordine, e il vecchio non si tocca`() {
    val first = RecordingStyle()
    val mounter = FluidMapRasterMounter()
    val layers = listOf(raster("t", placement = top), raster("a", opacity = 0f), raster("b"))
    mounter.styleLoaded(first, layers) { throw AssertionError(it) }
    assertEquals(1, mounter.stats.styleLoads)
    assertEquals(1, mounter.stats.reapplied)
    // Il tema cambia: MapLibre svuota il vecchio stile da se', il motore non lo tocca piu'.
    mounter.styleGone()
    first.operations.clear()
    val second = RecordingStyle()
    mounter.styleLoaded(second, layers) { throw AssertionError(it) }
    assertTrue(first.operations.isEmpty())
    assertEquals(listOf("base", "a", "b", "labels", "t"), second.layers)
    assertEquals(2, mounter.stats.styleLoads)
    assertEquals(2, mounter.stats.reapplied)
    assertEquals(6, mounter.stats.added)
    assertEquals(0, mounter.stats.recreated)
    // Uno stile che arriva senza strati dell'app da mettere conta come arrivato, non come riapplicato.
    mounter.styleGone()
    mounter.styleLoaded(RecordingStyle(), emptyList()) { throw AssertionError(it) }
    assertEquals(3, mounter.stats.styleLoads)
    assertEquals(2, mounter.stats.reapplied)
  }

  @Test
  fun `un errore dello stile non esce, si tolgono gli strati dell'app e si rimontano da capo`() {
    val style = RecordingStyle(failOnAddLayer = 1)
    val mounter = FluidMapRasterMounter()
    val errors = ArrayList<RuntimeException>()
    mounter.applySafely(style, listOf(raster("a"), raster("b"), raster("t", placement = top))) { errors += it }
    assertEquals(1, errors.size)
    assertTrue(style.operations.contains("clear"))
    assertEquals(listOf("base", "a", "b", "labels", "t"), style.layers)
    assertEquals(setOf("a", "b", "t"), style.sources)
    assertEquals(listOf("a", "b", "t"), mounter.mounted.map { it.id })
  }

  @Test
  fun `il piu' lungo gruppo gia' in ordine resta fermo`() {
    assertEquals(emptyList<Int>(), longestIncreasingRun(emptyList()))
    assertEquals(listOf(0, 1, 2), longestIncreasingRun(listOf(0, 1, 2)))
    assertEquals(listOf(1, 2, 3), longestIncreasingRun(listOf(3, 0, 1, 2)))
    assertEquals(listOf(0), longestIncreasingRun(listOf(5, 4, 3)))
    assertEquals(listOf(0, 2, 3), longestIncreasingRun(listOf(1, 0, 2, 3)))
  }

  /**
   * Mille liste a caso una dopo l'altra (strati che entrano, escono, cambiano opacita', tessere, collocazione, ordine):
   * dopo ognuna lo stile ha esattamente gli strati attesi nell'ordine atteso, una sorgente per strato, e MapLibre (lo
   * stile severo) non ha mai detto di no.
   */
  @Test
  fun `mille liste a caso finiscono sempre nell'ordine giusto`() {
    for (labels in listOf(true, false)) {
      val random = Random(36 + if (labels) 1 else 0)
      val style = RecordingStyle(labels)
      val mounter = FluidMapRasterMounter()
      val ids = (0 until 8).map { "s$it" }
      repeat(1_000) {
        val count = random.nextInt(0, ids.size + 1)
        val list = ids.shuffled(random).take(count).map { id ->
          raster(
            id,
            opacity = listOf(0f, 0.5f, 1f).random(random),
            placement = if (random.nextInt(4) == 0) top else FluidMapRasterPlacement.BelowLabels,
            tiles = "https://t${random.nextInt(2)}.example.org/$id/{z}/{x}/{y}.png",
            fade = listOf(0L, 300L).random(random),
          )
        }
        mounter.applyAll(style, list)
        val below = list.filter { it.placement == FluidMapRasterPlacement.BelowLabels }.map { it.id }
        val above = list.filter { it.placement == top }.map { it.id }
        val expected = if (labels) listOf("base") + below + "labels" + above else listOf("base") + below + above
        assertEquals(expected, style.layers)
        assertEquals(list.map { it.id }.toSet(), style.sources)
        assertEquals(below + above, mounter.mounted.map { it.id })
      }
    }
  }

  // --- Gli strati e le sorgenti del motore (review R36, 5) ------------------------------------------------------------

  /**
   * Uno stile vero visto dalle operazioni di MapLibre, con strati e sorgenti suoi che cominciano anche loro con
   * `fluid-raster:` (un'app puo' chiamarli cosi'), e un primo strato di scritte col nome che comincia allo stesso modo.
   */
  private class FakeStyleOps : FluidMapRasterStyleOps {
    val layers = arrayListOf(
      FluidMapStyleLayerInfo("background", labels = false),
      FluidMapStyleLayerInfo("fluid-raster:hillshade", labels = false),
      FluidMapStyleLayerInfo("fluid-raster:place-names", labels = true),
      FluidMapStyleLayerInfo("poi", labels = true),
    )
    val sources = linkedSetOf("openmaptiles", "fluid-raster:hillshade")
    val painted = ArrayList<String>()

    /** La sorgente di ogni strato che ne ha una: MapLibre non toglie una sorgente in uso. */
    private val sourceOf = hashMapOf("fluid-raster:hillshade" to "fluid-raster:hillshade")

    /** Quante volte ancora lancia la rimozione di uno strato («layer <id>») o di una sorgente («source <id>»): MapLibre che dice di no. */
    val failRemovals = HashMap<String, Int>()

    /** Ogni rimozione provata, riuscita o no. */
    val removalAttempts = ArrayList<String>()

    private fun maybeFail(id: String) {
      val left = failRemovals[id] ?: return
      if (left <= 0) return
      failRemovals[id] = left - 1
      throw IllegalStateException("MapLibre non toglie $id (finto)")
    }

    override fun layers(): List<FluidMapStyleLayerInfo> = layers.toList()

    override fun addSource(sourceId: String, layer: FluidMapRasterLayer) {
      check(sources.add(sourceId)) { "sorgente doppia $sourceId" }
    }

    override fun removeSource(sourceId: String) {
      removalAttempts += "source $sourceId"
      maybeFail("source $sourceId")
      check(sourceOf.none { (layer, source) -> source == sourceId && layers.any { it.id == layer } }) { "sorgente $sourceId in uso" }
      check(sources.remove(sourceId)) { "sorgente $sourceId assente" }
    }

    override fun addLayer(layerId: String, sourceId: String, layer: FluidMapRasterLayer, belowId: String?) {
      check(sourceId in sources) { "senza sorgente $sourceId" }
      check(layers.none { it.id == layerId }) { "strato doppio $layerId" }
      val at = if (belowId == null) layers.size else layers.indexOfFirst { it.id == belowId }
      check(at >= 0) { "riferimento $belowId assente" }
      layers.add(at, FluidMapStyleLayerInfo(layerId, labels = false))
      sourceOf[layerId] = sourceId
    }

    override fun removeLayer(layerId: String) {
      removalAttempts += "layer $layerId"
      maybeFail("layer $layerId")
      check(layers.removeAll { it.id == layerId }) { "strato $layerId assente" }
    }

    override fun paint(layerId: String, layer: FluidMapRasterLayer) {
      check(layers.any { it.id == layerId }) { "strato $layerId assente" }
      painted += layerId
    }

    fun ids() = layers.map { it.id }
  }

  @Test
  fun `il motore va sotto il primo strato di scritte dello stile anche se il nome comincia come i suoi`() {
    val ops = FakeStyleOps()
    val target = FluidMapOwnedRasterTarget(ops)
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(target, listOf(raster("radar"), raster("heat", placement = top)))
    assertEquals(
      listOf("background", "fluid-raster:hillshade", "fluid-raster:radar", "fluid-raster:place-names", "poi", "fluid-raster:heat"),
      ops.ids(),
    )
    assertEquals(setOf("fluid-raster:radar", "fluid-raster:heat") to setOf("fluid-raster:radar", "fluid-raster:heat"), target.owned)
    mounter.applyAll(target, listOf(raster("radar", opacity = 0.2f), raster("heat", placement = top)))
    assertEquals(listOf("fluid-raster:radar"), ops.painted)
  }

  @Test
  fun `la pulizia dopo un errore toglie solo gli strati e le sorgenti del motore, mai quelli dello stile`() {
    val ops = FakeStyleOps()
    val target = FluidMapOwnedRasterTarget(ops)
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(target, listOf(raster("radar"), raster("heat", placement = top)))
    target.clear()
    assertEquals(listOf("background", "fluid-raster:hillshade", "fluid-raster:place-names", "poi"), ops.ids())
    assertEquals(setOf("openmaptiles", "fluid-raster:hillshade"), ops.sources)
    assertEquals(emptySet<String>() to emptySet<String>(), target.owned)
    // Uno strato dell'app con lo stesso nome di uno dello stile: MapLibre dice di no, il motore pulisce solo il suo e lo
    // stile resta com'era.
    val errors = ArrayList<RuntimeException>()
    FluidMapRasterMounter().applySafely(target, listOf(raster("hillshade"), raster("radar"))) { errors += it }
    assertEquals(2, errors.size)
    assertEquals(listOf("background", "fluid-raster:hillshade", "fluid-raster:place-names", "poi"), ops.ids())
    assertEquals(setOf("openmaptiles", "fluid-raster:hillshade"), ops.sources)
    // Togliere o ritoccare cio' che non e' suo non tocca lo stile.
    target.removeLayer("hillshade")
    target.removeSource("hillshade")
    assertTrue(ops.ids().contains("fluid-raster:hillshade"))
    assertTrue(ops.sources.contains("fluid-raster:hillshade"))
  }

  /**
   * R36-C v2 (2) · La pulizia prova a togliere **ogni** strato e poi **ogni** sorgente del motore, anche se una
   * rimozione lancia, e dimentica un id solo quando la sua rimozione e' riuscita: quello che resta nello stile resta nel
   * conto, e la pulizia dopo (la riprova di [FluidMapRasterMounter.applySafely]) lo toglie.
   */
  @Test
  fun `la pulizia prova tutto anche se una rimozione lancia, e dimentica solo cio' che ha tolto`() {
    val ops = FakeStyleOps()
    val target = FluidMapOwnedRasterTarget(ops)
    val mounter = FluidMapRasterMounter()
    mounter.applyAll(target, listOf(raster("radar"), raster("rain"), raster("heat", placement = top)))
    val style = listOf("background", "fluid-raster:hillshade", "fluid-raster:place-names", "poi")
    // Il primo strato montato (il piu' in alto) non si toglie, una volta: la sua sorgente resta in uso.
    ops.failRemovals["layer fluid-raster:heat"] = 1
    ops.removalAttempts.clear()
    val failure = runCatching { target.clear() }.exceptionOrNull()
    assertTrue("la pulizia dice che non e' riuscita del tutto: $failure", failure is IllegalStateException)
    assertEquals(
      "prima tutti gli strati, poi tutte le sorgenti, anche dopo l'errore",
      listOf("layer fluid-raster:heat", "layer fluid-raster:rain", "layer fluid-raster:radar",
        "source fluid-raster:heat", "source fluid-raster:rain", "source fluid-raster:radar"),
      ops.removalAttempts,
    )
    // Gli altri sono andati; «heat» e la sua sorgente (in uso) restano nello stile e nel conto.
    assertEquals(style + "fluid-raster:heat", ops.ids())
    assertEquals(setOf("openmaptiles", "fluid-raster:hillshade", "fluid-raster:heat"), ops.sources)
    assertEquals(setOf("fluid-raster:heat") to setOf("fluid-raster:heat"), target.owned)
    // La pulizia dopo toglie il resto, e lo stile torna com'era.
    target.clear()
    assertEquals(style, ops.ids())
    assertEquals(setOf("openmaptiles", "fluid-raster:hillshade"), ops.sources)
    assertEquals(emptySet<String>() to emptySet<String>(), target.owned)

    // Una sorgente che non si toglie, mentre gli strati si': resta nel conto, le altre vanno.
    mounter.styleGone()
    mounter.applyAll(target, listOf(raster("radar"), raster("rain")))
    ops.failRemovals["source fluid-raster:rain"] = 1
    assertTrue(runCatching { target.clear() }.exceptionOrNull() is IllegalStateException)
    assertEquals(style, ops.ids())
    assertEquals(setOf("openmaptiles", "fluid-raster:hillshade", "fluid-raster:rain"), ops.sources)
    assertEquals(emptySet<String>() to setOf("fluid-raster:rain"), target.owned)
    target.clear()
    assertEquals(setOf("openmaptiles", "fluid-raster:hillshade"), ops.sources)
    assertEquals(emptySet<String>() to emptySet<String>(), target.owned)
  }

  /**
   * R36-C v2 (2) · Lo stile dice di no a meta' montaggio e poi anche alla prima pulizia: [FluidMapRasterMounter.applySafely]
   * lo dice all'app, la seconda pulizia toglie quello che era rimasto nel conto, e alla lista dopo gli strati tornano
   * tutti senza sorgenti doppie.
   */
  @Test
  fun `una pulizia a meta' non lascia strati orfani, e la lista dopo li rimonta tutti`() {
    val ops = FakeStyleOps()
    val target = FluidMapOwnedRasterTarget(ops)
    val mounter = FluidMapRasterMounter()
    val layers = listOf(raster("radar"), raster("rain"), raster("heat", placement = top))
    mounter.applyAll(target, layers)
    // La lista cambia: il cambio di tessere di «rain» lancia (una volta) la rimozione del suo strato, e la prima pulizia
    // non toglie «heat» (una volta).
    ops.failRemovals["layer fluid-raster:rain"] = 1
    ops.failRemovals["layer fluid-raster:heat"] = 1
    val changed = listOf(raster("radar"), raster("rain", tiles = "https://other.example.org/{z}/{x}/{y}.png"), raster("heat", placement = top))
    val errors = ArrayList<RuntimeException>()
    mounter.applySafely(target, changed) { errors += it }
    assertTrue("l'errore arriva all'app: $errors", errors.isNotEmpty())
    // Nessuno strato orfano: o montati tutti, o nessuno; e il conto dice esattamente cio' che sta nello stile.
    val mine = ops.ids().filter { it.startsWith(FluidMapRasterPrefix) && it != "fluid-raster:hillshade" && it != "fluid-raster:place-names" }
    assertEquals(mine.toSet(), target.owned.first)
    assertEquals(ops.sources.filter { it.startsWith(FluidMapRasterPrefix) && it != "fluid-raster:hillshade" }.toSet(), target.owned.second)
    // La lista dopo li rimonta tutti, nell'ordine giusto, senza errori.
    mounter.applyAll(target, changed)
    assertEquals(
      listOf("background", "fluid-raster:hillshade", "fluid-raster:radar", "fluid-raster:rain", "fluid-raster:place-names", "poi", "fluid-raster:heat"),
      ops.ids(),
    )
    assertEquals(setOf("fluid-raster:radar", "fluid-raster:rain", "fluid-raster:heat"), target.owned.first)
  }

  // --- La vita dello stile (review R36, 3 e 4) -------------------------------------------------------------------------

  /** Uno stile finto con lo stato di caricamento, come lo `Style` di MapLibre. */
  private class LoadingStyle(var loaded: Boolean = true) {
    val target = RecordingStyle()
  }

  private fun session() = FluidMapStyleSession<LoadingStyle>(
    targetFor = { it.target },
    isLoaded = { it.loaded },
    onError = { throw AssertionError("errore inatteso", it) },
  )

  @Test
  fun `uno stato nuovo sulla stessa mappa riaggancia lo stile gia' caricato e gli aggiornamenti continuano`() {
    val session = session()
    val style = LoadingStyle()
    session.setLayers(listOf(raster("a"), raster("b")))
    session.styleRequested()
    session.styleLoaded(style)
    assertEquals(listOf("base", "a", "b", "labels"), style.target.layers)
    // La mappa si stacca (lo stato cambia) e si riattacca allo stesso stile, senza ricaricarlo: niente si rifa' e niente
    // si perde, e i cambi di dopo arrivano.
    session.setLayers(listOf(raster("a", opacity = 0f), raster("b")))
    session.bound(style)
    session.setLayers(listOf(raster("a", opacity = 0f), raster("b"), raster("c", placement = top)))
    assertEquals(listOf("base", "a", "b", "labels", "c"), style.target.layers)
    assertEquals(1, session.stats.styleLoads)
    assertEquals(3, session.stats.added)
    assertEquals(1, session.stats.updatedInPlace)
    assertEquals(0, session.stats.recreated)
    // Lo stesso stile riletto (il suo richiamo dopo un riaggancio) non rimonta niente.
    style.target.operations.clear()
    session.styleLoaded(style)
    session.bound(style)
    assertTrue(style.target.operations.toString(), style.target.operations.isEmpty())
  }

  @Test
  fun `uno stile caricato mai visto si monta da capo, uno che carica ancora aspetta`() {
    val session = session()
    session.setLayers(listOf(raster("a")))
    session.bound(null)
    val loading = LoadingStyle(loaded = false)
    session.bound(loading)
    session.styleLoaded(loading)
    assertTrue("non ancora caricato", loading.target.operations.isEmpty())
    assertEquals(0, session.stats.styleLoads)
    loading.loaded = true
    session.bound(loading)
    assertEquals(listOf("base", "a", "labels"), loading.target.layers)
    assertEquals(1, session.stats.styleLoads)
    assertEquals(1, session.stats.reapplied)
    // Uno stile nuovo mentre la lista cambia: arriva gia' con la lista nuova, e il vecchio non si tocca piu'.
    session.styleRequested()
    loading.target.operations.clear()
    session.setLayers(listOf(raster("a"), raster("b")))
    assertTrue(loading.target.operations.isEmpty())
    val next = LoadingStyle()
    session.styleLoaded(next)
    assertEquals(listOf("base", "a", "b", "labels"), next.target.layers)
    assertTrue(loading.target.operations.isEmpty())
    assertEquals(2, session.stats.styleLoads)
  }

  @Test
  fun `il fallimento dello stile si dice una volta per tentativo, anche se MapLibre lo ripete`() {
    val session = session()
    session.styleRequested()
    assertTrue(session.styleFailed())
    assertFalse("MapLibre ritenta e lo ripete", session.styleFailed())
    assertFalse(session.styleFailed())
    // Un tentativo nuovo (un altro stile, il tema) lo dice di nuovo.
    session.styleRequested()
    assertTrue(session.styleFailed())
    assertFalse(session.styleFailed())
  }

  /**
   * R36-C v2 (1) · Solo una richiesta nuova ([FluidMapStyleSession.styleRequested]) riarma `onStyleLoadFailed`. Lo stile
   * che arriva ([FluidMapStyleSession.styleLoaded], anche lo stesso riletto dopo un riaggancio) non lo riarma: MapLibre
   * ripete il fallimento dello stesso tentativo anche dopo, e l'app lo sentirebbe due volte.
   */
  @Test
  fun `lo stile che arriva non riarma il fallimento, solo una richiesta nuova lo riarma`() {
    val session = session()
    val style = LoadingStyle()
    session.styleRequested()
    assertTrue(session.styleFailed())
    // MapLibre ritenta, lo stile arriva, e poi ripete il fallimento di quel tentativo: non e' nuovo.
    session.styleLoaded(style)
    assertFalse("lo stile arrivato non riarma", session.styleFailed())
    // Lo stesso stile riletto (il richiamo dopo un riaggancio) e il riaggancio non riarmano.
    session.styleLoaded(style)
    session.bound(style)
    assertFalse(session.styleFailed())
    // Uno stile caricato mai visto, senza una richiesta, nemmeno.
    session.bound(LoadingStyle())
    assertFalse(session.styleFailed())
    // Una richiesta nuova si': il fallimento si dice una volta, anche se lo stile arriva prima.
    session.styleRequested()
    session.styleLoaded(LoadingStyle())
    assertTrue(session.styleFailed())
    assertFalse(session.styleFailed())
  }

  // --- I crediti ---------------------------------------------------------------------------------------------------

  @Test
  fun `i crediti degli strati si aggiungono alla scritta corta e alla compatta, una volta sola`() {
    val base = FluidMapStyles.OpenFreeMapAttribution
    assertSame(base, base.withRasters(emptyList()))
    assertSame(base, base.withRasters(listOf(raster("a"), raster("b", attribution = "  "))))
    val merged = base.withRasters(
      listOf(raster("f1", attribution = "Radar Tiles"), raster("f2", attribution = "Radar Tiles"), raster("h", attribution = "Heat Tiles")),
    )
    assertEquals(base.short + " · Radar Tiles · Heat Tiles", merged.short)
    assertEquals(base.compact + " · Radar Tiles · Heat Tiles", merged.compact)
    assertEquals(base.credits, merged.credits)
    assertFalse(merged == base)
  }
}
