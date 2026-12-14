package dev.antigravity.fluidengine.notify

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.os.Looper
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyFix
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R38 · M-161 (Pampa Mail F6.6): `FluidNotifyConfig.onBeforeOpenSettings` viene invocato da
 * `FluidNotifyCenterImpl.open(fix)` subito prima di `context.startActivity(...)` così l'app può chiamare
 * `appLock.allowLeaving()`, non viene chiamato se nessun intent si apre e gestisce pulitamente `null`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it")
class R38M161NotifyBeforeOpenSettingsTest {
  private lateinit var app: Application

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private class RecordingContext(
    base: Context,
    private val log: MutableList<String>,
    private val failActions: Set<String> = emptySet(),
    private val failStartActivity: Boolean = false,
  ) : ContextWrapper(base) {
    override fun getApplicationContext(): Context = this

    override fun startActivity(intent: Intent) {
      val action = intent.action
      if (failStartActivity || (action != null && action in failActions)) {
        log += "throw:$action"
        throw ActivityNotFoundException("nessuna attività per $action")
      }
      log += "startActivity:$action"
    }
  }

  @Suppress("DEPRECATION")
  private fun registerSettingsHandler(action: String) {
    val resolveInfo = ResolveInfo().apply {
      activityInfo = ActivityInfo().apply {
        packageName = "com.android.settings"
        name = "com.android.settings.SettingsActivity"
      }
    }
    shadowOf(app.packageManager).addResolveInfoForIntent(Intent(action), resolveInfo)
  }

  @Test
  fun onBeforeOpenSettings_senzaResolveActivityVieneChiamatoPrimaDiStartActivity() {
    // Nessun handler registrato su ShadowPackageManager (come Android 11+ senza <queries> o Robolectric di serie).
    val order = ArrayList<String>()
    val ctx = RecordingContext(app, order)
    val notify = FluidNotify.install(
      ctx,
      FluidNotifyConfig(onBeforeOpenSettings = { order += "before" }),
    )

    assertTrue(notify.center.open(FluidNotifyFix.AppNotifications))
    assertEquals(
      "M-161 / F-1: onBeforeOpenSettings deve essere chiamato PRIMA di startActivity anche senza resolveActivity",
      listOf("before", "startActivity:${Settings.ACTION_APP_NOTIFICATION_SETTINGS}"),
      order,
    )
  }

  @Test
  fun onBeforeOpenSettings_vieneChiamatoSubitoPrimaDiStartActivity() {
    registerSettingsHandler(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    val order = ArrayList<String>()
    val ctx = RecordingContext(app, order)
    val notify = FluidNotify.install(
      ctx,
      FluidNotifyConfig(onBeforeOpenSettings = { order += "before" }),
    )

    assertTrue(notify.center.open(FluidNotifyFix.AppNotifications))
    assertEquals(
      listOf("before", "startActivity:${Settings.ACTION_APP_NOTIFICATION_SETTINGS}"),
      order,
    )
  }

  @Test
  fun onBeforeOpenSettings_fallbackAlSecondoIntentQuandoIlPrimoFallisceChiamaHookUnaSolaVoltaPrimaDelPrimoStartActivity() {
    // Caso 1: primo intent risolto dal PM ma fallisce in startActivity -> deve tentare comunque il fallback
    // ACTION_APPLICATION_DETAILS_SETTINGS e chiamare onBeforeOpenSettings una sola volta prima del primo tentativo.
    registerSettingsHandler(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    val orderResolved = ArrayList<String>()
    val ctxResolved = RecordingContext(
      app,
      orderResolved,
      failActions = setOf(Settings.ACTION_APP_NOTIFICATION_SETTINGS),
    )
    val notifyResolved = FluidNotify.install(
      ctxResolved,
      FluidNotifyConfig(onBeforeOpenSettings = { orderResolved += "before" }),
    )
    assertTrue(
      "F-1: se il primo intent fallisce in startActivity deve riuscire col fallback ACTION_APPLICATION_DETAILS_SETTINGS",
      notifyResolved.center.open(FluidNotifyFix.AppNotifications),
    )
    assertEquals(
      listOf(
        "before",
        "throw:${Settings.ACTION_APP_NOTIFICATION_SETTINGS}",
        "startActivity:${Settings.ACTION_APPLICATION_DETAILS_SETTINGS}",
      ),
      orderResolved,
    )

    // Caso 2: nessun intent registrato sul PM, il primo fallisce -> fallback al secondo, hook una volta prima.
    FluidNotifyTesting.reset()
    val orderUnresolved = ArrayList<String>()
    val ctxUnresolved = RecordingContext(
      app,
      orderUnresolved,
      failActions = setOf(Settings.ACTION_APP_NOTIFICATION_SETTINGS),
    )
    val notifyUnresolved = FluidNotify.install(
      ctxUnresolved,
      FluidNotifyConfig(onBeforeOpenSettings = { orderUnresolved += "before" }),
    )
    assertTrue(notifyUnresolved.center.open(FluidNotifyFix.AppNotifications))
    assertEquals(
      listOf(
        "before",
        "throw:${Settings.ACTION_APP_NOTIFICATION_SETTINGS}",
        "startActivity:${Settings.ACTION_APPLICATION_DETAILS_SETTINGS}",
      ),
      orderUnresolved,
    )

    // Caso 3: solo il fallback è visibile a PackageManager (Android 11+ senza <queries>) -> NON deve saltare il
    // primo intent più specifico che startActivity riesce comunque ad aprire.
    FluidNotifyTesting.reset()
    registerSettingsHandler(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    val orderSpecificFirst = ArrayList<String>()
    val ctxSpecificFirst = RecordingContext(app, orderSpecificFirst)
    val notifySpecificFirst = FluidNotify.install(
      ctxSpecificFirst,
      FluidNotifyConfig(onBeforeOpenSettings = { orderSpecificFirst += "before" }),
    )
    assertTrue(notifySpecificFirst.center.open(FluidNotifyFix.AppNotifications))
    assertEquals(
      listOf("before", "startActivity:${Settings.ACTION_APP_NOTIFICATION_SETTINGS}"),
      orderSpecificFirst,
    )
  }

  @Test
  fun onBeforeOpenSettings_seTuttiGliIntentFallisconoTornaFalseEChiamaHookAlPiuUnaVoltaPrimaDelCiclo() {
    val order = ArrayList<String>()
    val ctx = RecordingContext(app, order, failStartActivity = true)
    val notify = FluidNotify.install(
      ctx,
      FluidNotifyConfig(onBeforeOpenSettings = { order += "before" }),
    )

    assertFalse("se nessun intent si apre open() deve tornare false", notify.center.open(FluidNotifyFix.AppNotifications))
    assertEquals(
      listOf(
        "before",
        "throw:${Settings.ACTION_APP_NOTIFICATION_SETTINGS}",
        "throw:${Settings.ACTION_APPLICATION_DETAILS_SETTINGS}",
      ),
      order,
    )

    // Anche con ShadowApplication.checkActivities(true) e nessuna Activity registrata: open() torna false e
    // l'hook è chiamato una sola volta (non una volta per intent).
    FluidNotifyTesting.reset()
    shadowOf(app).checkActivities(true)
    var calls = 0
    val strictNotify = FluidNotify.install(app, FluidNotifyConfig(onBeforeOpenSettings = { calls++ }))
    assertFalse(strictNotify.center.open(FluidNotifyFix.Battery))
    assertEquals(1, calls)
  }

  @Test
  fun onBeforeOpenSettings_nullApreLeImpostazioniNormalmente() {
    val notify = FluidNotify.install(app, FluidNotifyConfig(onBeforeOpenSettings = null))
    assertTrue(notify.center.open(FluidNotifyFix.AppNotifications))
    val started = shadowOf(app).nextStartedActivity
    assertNotNull(started)
    assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, started.action)
  }

  @Test
  fun onBeforeOpenSettings_eccezioneNellHookNonImpedisceAperturaImpostazioniEPreservatoDopoRemoveChannelGroup() {
    registerSettingsHandler(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    val order = ArrayList<String>()
    val ctx = RecordingContext(app, order)
    val group = FluidNotifyChannelGroup("g-mail", "Posta")
    val channel = FluidNotifyChannel("mail", "Posta", "Messaggi", group = group)
    var shouldThrow = true
    val notify = FluidNotify.install(
      ctx,
      FluidNotifyConfig(
        channels = listOf(channel),
        onBeforeOpenSettings = {
          order += "before"
          if (shouldThrow) throw IllegalStateException("errore nell'hook")
        },
      ),
    )

    assertTrue(notify.center.open(FluidNotifyFix.AppNotifications))
    assertEquals(
      listOf("before", "startActivity:${Settings.ACTION_APP_NOTIFICATION_SETTINGS}"),
      order,
    )

    // removeChannelGroup deve preservare onBeforeOpenSettings nella nuova FluidNotifyConfig.
    shouldThrow = false
    order.clear()
    notify.removeChannelGroup("g-mail")
    shadowOf(Looper.getMainLooper()).idle()
    assertTrue(notify.center.open(FluidNotifyFix.AppNotifications))
    assertEquals(
      listOf("before", "startActivity:${Settings.ACTION_APP_NOTIFICATION_SETTINGS}"),
      order,
    )
  }
}
