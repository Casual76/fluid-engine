package dev.antigravity.fluidengine.media

import android.content.Context
import android.content.pm.ProviderInfo
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · `withoutLocation` (PampAI, G6 della proposta IA). `FluidMediaRequest.withoutLocation` e' un campo nuovo del contratto
 * delle sorgenti: **una chiave in piu'** nella consegna (`fluid.media.deliver`), e il contratto resta alla versione 1 perche'
 * chi legge ignora le chiavi che non conosce. Chi serve (MyCloud Gallery, con F12.gallery.7) lo rispetta sempre, anche con
 * «Rimuovi la posizione» spento; un fornitore vecchio lo ignora, e PampAI ricodifica la foto lo stesso (cintura a).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class R38WithoutLocationTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val authority = "dev.antigravity.fluidengine.media.test.r38"

  @Before
  fun register() {
    TestGalleryProvider.shared = FluidFakeMediaSource.sample(count = 12)
    TestGalleryProvider.allowCaller = true
    TestGalleryProvider.failing = false
    TestGalleryProvider.thumbnailWriter = null
    val info = ProviderInfo().apply {
      this.authority = this@R38WithoutLocationTest.authority
      packageName = context.packageName
      exported = true
    }
    Robolectric.buildContentProvider(TestGalleryProvider::class.java).create(info)
  }

  @After
  fun clean() {
    TestGalleryProvider.allowCaller = true
    TestGalleryProvider.failing = false
  }

  private fun connect(): FluidRemoteMediaSource = runBlocking { FluidMediaSources.connect(context, authority) }
    ?: error("Il provider non ha risposto")

  private val item = FluidMediaItem("s", "a")

  // --- Il campo e la sua chiave ----------------------------------------------------------------------------------------

  @Test
  fun `la richiesta di serie non toglie la posizione`() {
    assertFalse(FluidMediaRequest().withoutLocation)
    assertFalse(FluidMediaRequest.SinglePhoto.withoutLocation)
    assertFalse(FluidMediaRequest.attachments(5).withoutLocation)
    assertTrue(FluidMediaRequest(withoutLocation = true).withoutLocation)
  }

  @Test
  fun `la chiave withoutLocation passa nella consegna e si rilegge`() {
    val request = FluidMediaRequest(kinds = setOf(FluidMediaKind.Photo), limit = 3, mimeTypes = listOf("image/jpeg"), localOnly = true, withoutLocation = true)
    val bundle = FluidMediaSourceContract.encodeDeliverRequest(listOf(item), request)
    assertTrue(bundle.getBoolean("withoutLocation", false))
    assertEquals("withoutLocation", FluidMediaSourceContract.KEY_WITHOUT_LOCATION)
    val (_, read) = FluidMediaSourceContract.readDeliverRequest(bundle, "s")
    assertEquals(request, read)
    assertTrue(read.withoutLocation)
  }

  @Test
  fun `senza la chiave, come da un chiamante vecchio, la posizione non si toglie e il resto resta`() {
    val request = FluidMediaRequest(limit = 4, mimeTypes = listOf("image/*"), localOnly = true, withoutLocation = true)
    val bundle = FluidMediaSourceContract.encodeDeliverRequest(listOf(item), request).also { it.remove("withoutLocation") }
    val (_, read) = FluidMediaSourceContract.readDeliverRequest(bundle, "s")
    assertFalse(read.withoutLocation)
    assertEquals(request.copy(withoutLocation = false), read)
    // E un `Bundle` vuoto resta la richiesta di serie, come prima.
    assertEquals(FluidMediaRequest(limit = FluidMediaSourceContract.MAX_DELIVERY), FluidMediaSourceContract.readDeliverRequest(Bundle(), "s").second)
  }

  @Test
  fun `il contratto resta alla versione 1 e le ricerche non cambiano`() {
    assertEquals(1, FluidMediaSourceContract.VERSION)
    val query = FluidMediaQuery(album = "x", text = "neve", kinds = setOf(FluidMediaKind.Photo), localOnly = true)
    val bundle = FluidMediaSourceContract.encodeQuery(query, "7", 30)
    assertFalse("la ricerca non porta la posizione: si toglie alla consegna", bundle.containsKey("withoutLocation"))
    // La richiesta con la posizione tolta fa le stesse domande e accetta gli stessi elementi di quella senza.
    val plain = FluidMediaRequest()
    val strict = FluidMediaRequest(withoutLocation = true)
    assertEquals(plain.query(album = "a", text = "mare"), strict.query(album = "a", text = "mare"))
    assertEquals(plain.accepts(item), strict.accepts(item))
  }

  // --- Le firme di R37 restano ------------------------------------------------------------------------------------------

  @Test
  fun `le firme di R37 di FluidMediaRequest restano nel bytecode`() {
    val cls = FluidMediaRequest::class.java
    val int = Int::class.javaPrimitiveType!!
    val bool = Boolean::class.javaPrimitiveType!!
    val r37 = listOf(Set::class.java, int, bool, List::class.java, bool)
    // Il costruttore di R37, con e senza i valori di serie (la maschera `int` e il segno del compilatore).
    assertTrue(cls.declaredConstructors.any { it.parameterTypes.toList() == r37 })
    assertTrue(
      cls.declaredConstructors.any {
        val p = it.parameterTypes.toList()
        p.size == r37.size + 2 && p.take(r37.size) == r37 && p[r37.size] == int && p.last().simpleName == "DefaultConstructorMarker"
      },
    )
    // Quello nuovo porta `withoutLocation` in coda.
    assertTrue(cls.declaredConstructors.any { it.parameterTypes.toList() == r37 + bool })
    // `copy`, `copy$default` e i `componentN` di prima.
    val copy = cls.declaredMethods.single { it.name == "copy" && it.parameterTypes.toList() == r37 }
    assertEquals(cls, copy.returnType)
    assertTrue(cls.declaredMethods.any { it.name == "copy\$default" && it.parameterTypes.toList() == listOf(cls) + r37 + listOf(int, Any::class.java) })
    for (n in 1..5) assertTrue("component$n", cls.declaredMethods.any { it.name == "component$n" && it.parameterCount == 0 })
    // La `copy` di R37, chiamata dal bytecode, non conosce il campo nuovo: la richiesta di partenza tiene il suo.
    val strict = FluidMediaRequest(limit = 2, withoutLocation = true)
    val copied = copy.invoke(strict, setOf(FluidMediaKind.Photo), 3, true, null, false) as FluidMediaRequest
    assertEquals(3, copied.limit)
    assertEquals(setOf(FluidMediaKind.Photo), copied.kinds)
    assertTrue(copied.withoutLocation)
    // E il costruttore di R37 chiamato dal bytecode lascia la posizione com'e': non si toglie.
    val old = cls.declaredConstructors.single { it.parameterTypes.toList() == r37 }
    assertFalse((old.newInstance(setOf(FluidMediaKind.Photo), 1, false, null, false) as FluidMediaRequest).withoutLocation)
  }

  @Test
  fun `copy col campo nuovo tiene il resto`() {
    val base = FluidMediaRequest(kinds = setOf(FluidMediaKind.Photo), limit = 5, mimeTypes = listOf("image/*"), localOnly = true)
    val strict = base.copy(withoutLocation = true)
    assertTrue(strict.withoutLocation)
    assertEquals(base, strict.copy(withoutLocation = false))
    assertEquals(setOf(FluidMediaKind.Photo), strict.kinds)
    assertEquals(5, strict.limit)
    assertEquals(listOf("image/*"), strict.mimeTypes)
    assertTrue(strict.localOnly)
  }

  // --- La capacita': il fornitore dice se la conosce -------------------------------------------------------------------------

  @Test
  fun `la capacita withoutLocation e di serie falsa e passa in METHOD_INFO, con il contratto alla versione 1`() {
    assertFalse(FluidMediaSourceCapabilities().withoutLocation)
    val source = FluidFakeMediaSource.sample(count = 3)
    assertTrue("la sorgente finta e' come MyCloud Gallery con F12.gallery.7", source.capabilities.withoutLocation)
    val info = FluidMediaSourceContract.encodeInfo(source)
    assertTrue(info.getBoolean("withoutLocation", false))
    assertEquals(1, info.getInt("version"))
    assertTrue(FluidMediaSourceContract.readCapabilities(info).withoutLocation)
    // Un fornitore vecchio non annuncia niente: chi legge lo prende per uno che non la conosce.
    info.remove("withoutLocation")
    assertFalse(FluidMediaSourceContract.readCapabilities(info).withoutLocation)
    // Il resto dell'annuncio non cambia.
    val read = FluidMediaSourceContract.readCapabilities(FluidMediaSourceContract.encodeInfo(source))
    assertEquals(source.capabilities, read)
  }

  @Test
  fun `il client sa dal fornitore se conosce il campo`() {
    assertTrue(connect().capabilities.withoutLocation)
    // Un fornitore che non lo annuncia: la sorgente dietro il provider e' una che non lo conosce.
    val old = FluidFakeMediaSource(
      id = "vecchia", label = "Vecchia", entries = TestGalleryProvider.shared.entries,
      capabilities = FluidMediaSourceCapabilities(search = true, semanticSearch = true),
    )
    TestGalleryProvider.shared = old
    assertFalse(connect().capabilities.withoutLocation)
  }

  @Test
  fun `il provider rifiuta una richiesta con withoutLocation se la sorgente non annuncia la capacita`() {
    val old = FluidFakeMediaSource(
      id = "vecchia", label = "Vecchia", entries = TestGalleryProvider.shared.entries,
      capabilities = FluidMediaSourceCapabilities(search = true, semanticSearch = true),
    )
    TestGalleryProvider.shared = old
    val remote = connect()
    val item = old.entries.first().item
    val refused = runBlocking { remote.deliver(listOf(item), FluidMediaRequest(withoutLocation = true)) } as FluidMediaDelivery.Refused
    assertEquals(FluidMediaRefusal.LocationNotRemoved, refused.reason)
    assertTrue("la sorgente non ha visto la richiesta, e non ha consegnato niente", old.requests.isEmpty() && old.deliveries.isEmpty())
    // Senza withoutLocation la consegna e' quella di sempre.
    assertTrue(runBlocking { remote.deliver(listOf(item), FluidMediaRequest()) } is FluidMediaDelivery.Ready)
    assertEquals(listOf(false), old.requests.map { it.withoutLocation })
    // E una sorgente che la annuncia la riceve.
    TestGalleryProvider.shared = FluidFakeMediaSource.sample(count = 5)
    val capable = connect()
    val chosen = TestGalleryProvider.shared.entries.first().item
    assertTrue(runBlocking { capable.deliver(listOf(chosen), FluidMediaRequest(withoutLocation = true)) } is FluidMediaDelivery.Ready)
    assertEquals(listOf(true), TestGalleryProvider.shared.requests.map { it.withoutLocation })
  }

  @Test
  fun `le firme di R37 di FluidMediaSourceCapabilities restano nel bytecode`() {
    val cls = FluidMediaSourceCapabilities::class.java
    val int = Int::class.javaPrimitiveType!!
    val bool = Boolean::class.javaPrimitiveType!!
    val r37 = listOf(bool, bool, bool, bool, java.lang.Integer::class.java)
    assertTrue(cls.declaredConstructors.any { it.parameterTypes.toList() == r37 })
    assertTrue(
      cls.declaredConstructors.any {
        val p = it.parameterTypes.toList()
        p.size == r37.size + 2 && p.take(r37.size) == r37 && p[r37.size] == int && p.last().simpleName == "DefaultConstructorMarker"
      },
    )
    assertTrue(cls.declaredConstructors.any { it.parameterTypes.toList() == r37 + bool })
    val copy = cls.declaredMethods.single { it.name == "copy" && it.parameterTypes.toList() == r37 }
    assertTrue(cls.declaredMethods.any { it.name == "copy\$default" && it.parameterTypes.toList() == listOf(cls) + r37 + listOf(int, Any::class.java) })
    for (n in 1..5) assertTrue("component$n", cls.declaredMethods.any { it.name == "component$n" && it.parameterCount == 0 })
    val known = FluidMediaSourceCapabilities(search = true, withoutLocation = true)
    val copied = copy.invoke(known, false, true, true, false, 7) as FluidMediaSourceCapabilities
    assertEquals(7, copied.maxDelivery)
    assertTrue("la copy di R37 tiene la capacita' della sorgente di partenza", copied.withoutLocation)
    val old = cls.declaredConstructors.single { it.parameterTypes.toList() == r37 }
    assertFalse((old.newInstance(true, false, true, false, null) as FluidMediaSourceCapabilities).withoutLocation)
  }

  // --- La sorgente finta lo riceve --------------------------------------------------------------------------------------

  @Test
  fun `la galleria finta riceve il campo dalla consegna fra app`() {
    val remote = connect()
    val chosen = TestGalleryProvider.shared.entries.first().item
    val delivery = runBlocking { remote.deliver(listOf(chosen), FluidMediaRequest(withoutLocation = true)) }
    assertTrue(delivery is FluidMediaDelivery.Ready)
    assertEquals(listOf(true), TestGalleryProvider.shared.requests.map { it.withoutLocation })
    runBlocking { remote.deliver(listOf(chosen), FluidMediaRequest()) }
    assertEquals(listOf(true, false), TestGalleryProvider.shared.requests.map { it.withoutLocation })
  }

  @Test
  fun `il selettore passa la richiesta intera alla sorgente`() = runTest {
    val cloud = FluidFakeMediaSource.sample(count = 5)
    val request = FluidMediaRequest(withoutLocation = true)
    val state = pickerFor(cloud, request)
    val feed = state.feed(cloud, state.request.query())
    feed.loadMore()
    advanceUntilIdle()
    val delivered = state.deliver(listOf(feed.items.first()))
    advanceUntilIdle()
    assertNotNull(delivered)
    assertEquals(listOf(request), cloud.requests)
  }

  private fun TestScope.pickerFor(source: FluidMediaSource, request: FluidMediaRequest): FluidMediaPickerState =
    FluidMediaPickerState(listOf(source), request, FluidSelectionState(limit = request.limit), this, pageSize = 20)
}
