package dev.antigravity.fluidengine.map

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R4 (W4 opus, difetto 2, trovato al tablet il 27/11) · La cartolina si rifà quando cambia la lingua delle scritte.
 * `FluidMapSnapshots` tiene le cartoline in memoria e su disco con una chiave fatta di stile, tema, punto, zoom e misura:
 * senza la lingua, chi aggiorna l'app si teneva le cartoline già fatte in inglese («Florence»), e un telefono che passa
 * all'inglese si teneva quelle in italiano. La lingua è quella delle scritte della mappa (la prima del telefono).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FluidMapR4PostcardLanguageTest {
  private lateinit var before: Locale

  @Before fun start() {
    before = Locale.getDefault()
    FluidMapSnapshots.clearMemory()
  }

  @After fun stop() {
    Locale.setDefault(before)
    FluidMapSnapshots.clearMemory()
  }

  /**
   * Il motore finto: conta le cartoline che fa, ognuna un'immagine nuova. L'immagine da `Bitmap.createBitmap`: in
   * Robolectric `ImageBitmap(w, h)` lancia, `FluidMapSnapshots.get` lo prende per «niente cartolina» e restituisce null.
   */
  private class CountingEngine : FluidMapEngine {
    var made = 0
    override val glassSamplesMap: Boolean get() = false

    @Composable
    override fun Surface(state: FluidMapState, style: FluidMapStyle, dark: Boolean, modifier: Modifier) = Unit

    override suspend fun snapshot(request: FluidMapSnapshotRequest): ImageBitmap {
      made++
      return Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
  }

  private val florence = FluidMapSnapshotRequest(
    camera = FluidMapCamera(FluidGeoPoint(43.77310, 11.25560), 14.0),
    widthPx = 400, heightPx = 200, density = 2f, style = FluidMapStyles.Explore, dark = false,
  )

  @Test fun `la cartolina fatta in italiano non torna su un telefono in inglese`() = runBlocking {
    val engine = CountingEngine()
    Locale.setDefault(Locale.ITALY)
    val italian = FluidMapSnapshots.get(engine, florence)
    assertNotNull("il motore finto fa la cartolina", italian)
    assertSame("la stessa cartolina, la stessa lingua: dalla memoria", italian, FluidMapSnapshots.get(engine, florence))
    assertEquals(1, engine.made)
    val italianKey = FluidMapSnapshots.keyOf(florence)
    Locale.setDefault(Locale.UK)
    assertNotEquals("la lingua delle scritte è nella chiave (memoria e disco)", italianKey, FluidMapSnapshots.keyOf(florence))
    val english = FluidMapSnapshots.get(engine, florence)
    assertNotNull(english)
    assertEquals("in inglese la cartolina si rifà", 2, engine.made)
    assertNotEquals(italian, english)
    // E torna quella italiana col telefono in italiano.
    Locale.setDefault(Locale.ITALY)
    assertSame(italian, FluidMapSnapshots.get(engine, florence))
    assertEquals(2, engine.made)
  }
}
