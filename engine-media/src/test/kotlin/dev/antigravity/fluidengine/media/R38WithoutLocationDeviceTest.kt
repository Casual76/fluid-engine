package dev.antigravity.fluidengine.media

import android.Manifest
import android.app.Application
import android.content.pm.ProviderInfo
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R38 · `withoutLocation` e la sorgente del telefono. Da Android 10 (API 29) il MediaStore nasconde da solo la posizione a
 * chi non ha `ACCESS_MEDIA_LOCATION` (e l'engine non la chiede), quindi la consegna di `FluidDeviceMediaSource` la tiene
 * fuori. **Sulle API 26-28 no**: li' la posizione e' dentro il file, e la sorgente non lo tocca; con `withoutLocation` allora
 * **rifiuta** con `FluidMediaRefusal.LocationNotRemoved` (niente esce), e non annuncia la capacita'. Lo stesso se l'app stessa ha
 * `ACCESS_MEDIA_LOCATION`: con quel permesso Android non nasconde la posizione a chi apre il file. Il contratto («la posizione non
 * esce, o niente esce») vale per le sorgenti che lo conoscono; da un fornitore vecchio chi chiede controlla `capabilities` e ripulisce da se'.
 */
class R38WithoutLocationRulesTest {
  @Test
  fun `la regola dice dall'API 29`() {
    assertFalse(fluidDeviceCanWithholdLocation(26))
    assertFalse(fluidDeviceCanWithholdLocation(28))
    assertTrue(fluidDeviceCanWithholdLocation(29))
    assertTrue(fluidDeviceCanWithholdLocation(34))
    // Se chi riceve (l'app stessa) puo' leggere la posizione dei file (`ACCESS_MEDIA_LOCATION`), Android non la nasconde.
    assertFalse(fluidDeviceCanWithholdLocation(34, hasMediaLocation = true))
    assertFalse(fluidDeviceCanWithholdLocation(29, hasMediaLocation = true))
    assertTrue(fluidDeviceCanWithholdLocation(34, hasMediaLocation = false))
  }
}

private fun registerStore(app: Application, vararg permissions: String) {
  FakeMediaStore.rows.clear()
  FakeMediaStore.asked.clear()
  FakeMediaStore.failure = null
  FakeMediaStore.answersNull = false
  FakeMediaStore.slowThumbnails = false
  val newest = 1_764_000_000_000L
  FakeMediaStore.rows += FakeMediaStore.row(1, false, newest, "Camera")
  FakeMediaStore.rows += FakeMediaStore.row(2, true, newest - 86_400_000L, "Camera")
  Robolectric.buildContentProvider(FakeMediaStore::class.java).create(ProviderInfo().apply { authority = MediaStore.AUTHORITY })
  shadowOf(app).grantPermissions(*permissions)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it")
class R38WithoutLocationDeviceTest {
  private val app: Application = ApplicationProvider.getApplicationContext()

  @Before
  fun store() = registerStore(app, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)

  @Test
  fun `da Android 10 la sorgente del telefono annuncia la capacita e consegna anche con withoutLocation`() = runBlocking {
    val source = FluidDeviceMediaSource(app)
    assertTrue(source.capabilities.withoutLocation)
    val first = source.page(FluidMediaQuery(), null, 5).items.first()
    val delivery = source.deliver(listOf(first), FluidMediaRequest(withoutLocation = true)) as FluidMediaDelivery.Ready
    assertEquals(1, delivery.media.size)
    assertEquals(listOf(first.id), delivery.media.map { it.item!!.id })
  }

  @Test
  fun `se l'app puo leggere la posizione dei file la sorgente del telefono non la tiene fuori, non lo annuncia e rifiuta`() = runBlocking {
    val source = FluidDeviceMediaSource(app)
    assertTrue(source.capabilities.withoutLocation)
    // Il permesso arriva dopo: la capacita' si rilegge, non resta quella di quando la sorgente e' nata.
    shadowOf(app).grantPermissions(Manifest.permission.ACCESS_MEDIA_LOCATION)
    assertFalse(source.capabilities.withoutLocation)
    val first = source.page(FluidMediaQuery(), null, 5).items.first()
    val refused = source.deliver(listOf(first), FluidMediaRequest(withoutLocation = true)) as FluidMediaDelivery.Refused
    assertEquals(FluidMediaRefusal.LocationNotRemoved, refused.reason)
    // Senza withoutLocation la consegna e' quella di sempre.
    assertTrue(source.deliver(listOf(first), FluidMediaRequest()) is FluidMediaDelivery.Ready)
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], qualifiers = "it")
class R38WithoutLocationOldAndroidTest {
  private val app: Application = ApplicationProvider.getApplicationContext()

  @Before
  fun store() = registerStore(app, Manifest.permission.READ_EXTERNAL_STORAGE)

  @Test
  fun `sulle API 26-28 la sorgente del telefono non annuncia la capacita e rifiuta con withoutLocation`() = runBlocking {
    val source = FluidDeviceMediaSource(app)
    assertEquals(FluidMediaAccess.Full, source.access)
    assertFalse(source.capabilities.withoutLocation)
    val item = FluidMediaItem(source = source.id, id = "1", kind = FluidMediaKind.Photo)
    val refused = source.deliver(listOf(item), FluidMediaRequest(withoutLocation = true)) as FluidMediaDelivery.Refused
    assertEquals(FluidMediaRefusal.LocationNotRemoved, refused.reason)
  }

  @Test
  fun `senza withoutLocation la consegna non e il rifiuto della posizione`() = runBlocking {
    val source = FluidDeviceMediaSource(app)
    val item = FluidMediaItem(source = source.id, id = "1", kind = FluidMediaKind.Photo)
    val plain = source.deliver(listOf(item), FluidMediaRequest())
    assertFalse(plain is FluidMediaDelivery.Refused && plain.reason == FluidMediaRefusal.LocationNotRemoved)
  }
}
