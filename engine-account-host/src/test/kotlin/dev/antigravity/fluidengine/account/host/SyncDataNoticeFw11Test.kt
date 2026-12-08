package dev.antigravity.fluidengine.account.host

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.content.pm.Signature
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.account.AccountProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R36 · FW-11 (richiesta di Fluid Weather) · Il campanello FCM dice allo Store che il relay ha scritto in una
 * collezione `sync.data` di un'app: lo Store avvisa **solo quell'app**, con `what = ["sync.data"]` e nient'altro (nessun
 * dato personale, nessun nome di collezione), e solo se ha il ricevitore di `engine-account` e la firma dello Store.
 */
@RunWith(RobolectricTestRunner::class)
class SyncDataNoticeFw11Test {
  private val app = ApplicationProvider.getApplicationContext<Application>()

  /** Lo Store, Fluid Weather e un'altra app con la sua firma, e un'app firmata da altri: tutte col ricevitore. */
  private fun phone(): AccountChangedBroadcaster {
    val pm = shadowOf(app.packageManager)
    val mine = Signature("cafe")
    fun install(pkg: String, sig: Signature) = pm.installPackage(PackageInfo().apply {
      packageName = pkg
      signatures = arrayOf(sig)
      applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg }
    })
    install(app.packageName, mine)
    install(WEATHER, mine)
    install(NOTES, mine)
    install(STRANGER, Signature("beef"))
    for (pkg in listOf(WEATHER, NOTES, STRANGER, app.packageName)) {
      pm.addResolveInfoForIntent(Intent(AccountProtocol.ACTION_CHANGED), ResolveInfo().apply {
        activityInfo = ActivityInfo().apply { packageName = pkg; name = "$pkg.R" }
      })
    }
    // Come in `PlacesConsentTest`: l'avviso con le opzioni (Android 14 e oltre) passa da qui, e dice se il mittente si fa riconoscere.
    val recording = object : android.content.ContextWrapper(app) {
      override fun sendBroadcast(intent: Intent) {
        identityShared += false
        super.sendBroadcast(intent)
      }

      override fun sendBroadcast(intent: Intent, receiverPermission: String?, options: android.os.Bundle?) {
        identityShared += options?.let { android.app.BroadcastOptions.fromBundle(it).isShareIdentityEnabled } == true
        super.sendBroadcast(intent, receiverPermission)
      }
    }
    return AccountChangedBroadcaster(recording)
  }

  private val identityShared = mutableListOf<Boolean>()

  private fun sent() = shadowOf(app).broadcastIntents.filter { it.action == AccountProtocol.ACTION_CHANGED }

  @Test
  fun `il segnale sync_data ha il nome del pubblico`() {
    assertEquals("sync.data", AccountProtocol.What.SYNC_DATA)
  }

  @Test
  @Config(sdk = [33, 35])
  fun `sync_data va solo all'app della collezione, senza altro dentro`() {
    val broadcaster = phone()
    assertTrue(broadcaster.notifySyncData(WEATHER))
    val one = sent().single()
    assertEquals(WEATHER, one.`package`)
    assertEquals(arrayListOf(AccountProtocol.What.SYNC_DATA), one.getStringArrayListExtra(AccountProtocol.EXTRA_WHAT))
    // Nessun dato personale: dentro c'è solo `what`.
    assertEquals(setOf(AccountProtocol.EXTRA_WHAT), one.extras!!.keySet())
    // Un'app ferma non si sveglia per una sincronizzazione: la rilettura all'avvio recupera l'avviso.
    assertEquals(0, one.flags and Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
    // Da Android 14 lo Store si fa riconoscere, come negli altri avvisi.
    assertEquals(listOf(android.os.Build.VERSION.SDK_INT >= 34), identityShared)
  }

  @Test
  fun `nessun avviso a un'app senza ricevitore, con un'altra firma, o allo Store`() {
    val broadcaster = phone()
    assertFalse(broadcaster.notifySyncData(STRANGER))
    assertFalse(broadcaster.notifySyncData("app.non.installata"))
    assertFalse(broadcaster.notifySyncData(app.packageName))
    assertTrue(sent().isEmpty())
  }

  @Test
  fun `sendTo manda i what dati a una sola app, e wiped anche alle app ferme`() {
    val broadcaster = phone()
    assertTrue(broadcaster.sendTo(NOTES, listOf(AccountProtocol.What.STATE, AccountProtocol.What.WIPED)))
    val one = sent().single()
    assertEquals(NOTES, one.`package`)
    assertEquals(arrayListOf("state", "wiped"), one.getStringArrayListExtra(AccountProtocol.EXTRA_WHAT))
    assertTrue(one.flags and Intent.FLAG_INCLUDE_STOPPED_PACKAGES != 0)
  }

  private companion object {
    const val WEATHER = "dev.pampa.fluidweather"
    const val NOTES = "dev.pampa.pampanotes"
    const val STRANGER = "altra.firma"
  }
}
