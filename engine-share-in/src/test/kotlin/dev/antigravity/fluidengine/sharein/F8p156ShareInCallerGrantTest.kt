package dev.antigravity.fluidengine.sharein

import android.app.Activity
import android.app.ComponentCaller
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class F8p156ShareInCallerGrantTest {
  private val application: Context = ApplicationProvider.getApplicationContext()
  private val uri = F8p88PrivateApp.uri("documento.jpg")
  private val ownerUid = 10123
  private val otherUid = 10234
  private val denied = PackageManager.PERMISSION_DENIED
  private val granted = PackageManager.PERMISSION_GRANTED
  private val context = object : ContextWrapper(application) {
    override fun checkUriPermission(uri: Uri, pid: Int, uid: Int, modeFlags: Int): Int = denied
  }

  @Before fun registerProvider() {
    Robolectric.setupContentProvider(F8p88PrivateApp::class.java, F8p88PrivateApp.Authority)
    F8p88PrivateApp.queries = 0
    F8p88PrivateApp.opens = 0
    val provider = ProviderInfo().apply {
      name = F8p88PrivateApp::class.java.name
      packageName = "com.altra.app"
      authority = F8p88PrivateApp.Authority
      applicationInfo = ApplicationInfo().apply {
        packageName = "com.altra.app"
        uid = ownerUid
      }
      exported = false
      grantUriPermissions = true
    }
    shadowOf(application.packageManager).addOrUpdateProvider(provider)
    assertEquals(ownerUid, application.packageManager.resolveContentProvider(provider.authority, 0)?.applicationInfo?.uid)
  }

  private fun share(uri: Uri = this.uri, explicit: Boolean = true) = Intent(Intent.ACTION_SEND).apply {
    type = "image/jpeg"
    putExtra(Intent.EXTRA_STREAM, uri)
    if (explicit) {
      clipData = ClipData.newRawUri("", uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  private fun read(intent: Intent, uid: Int = FluidShareIn.UnknownCaller, from: Context = context) =
    runBlocking { FluidShareIn.read(from, intent, callerUid = uid) }

  private fun assertRefused(incoming: FluidIncoming) {
    assertTrue("Atteso UnsafeUri, ricevuto ${incoming::class.simpleName}", incoming is FluidIncoming.Unsupported)
    assertEquals(FluidShareInProblem.UnsafeUri, (incoming as FluidIncoming.Unsupported).problem)
  }

  @Test fun knownNonOwnerWithDeniedPermissionCannotUseAnExplicitGrant() {
    assertRefused(read(share(), otherUid))
    assertEquals(0, F8p88PrivateApp.queries)
    assertEquals(0, F8p88PrivateApp.opens)
  }

  @Test fun knownOwnerOfPrivateProviderNeedsAnExplicitGrantWhenPermissionCheckDenies() {
    assertTrue(read(share(), ownerUid) is FluidIncoming.Files)
    assertRefused(read(share(explicit = false), ownerUid))
  }

  @Test fun foreignOrMalformedUserCannotBorrowLocalProviderOwnership() {
    for (prefix in listOf("10", "x", "0@0")) {
      assertRefused(read(share(uri.buildUpon().authority("$prefix@${uri.authority}").build()), ownerUid))
    }
    assertEquals(0, F8p88PrivateApp.queries)
    assertEquals(0, F8p88PrivateApp.opens)
    assertTrue(read(share(uri.buildUpon().authority("0@${uri.authority}").build()), ownerUid) is FluidIncoming.Files)
  }

  @Test fun knownCallerWithReadPermissionDoesNotNeedAnExplicitGrant() {
    val permitted = object : ContextWrapper(context) {
      override fun checkUriPermission(uri: Uri, pid: Int, uid: Int, modeFlags: Int): Int {
        assertEquals(this@F8p156ShareInCallerGrantTest.uri, uri)
        assertEquals(otherUid, uid)
        return granted
      }
    }
    assertTrue(read(share(explicit = false), otherUid, permitted) is FluidIncoming.Files)
  }

  @Test
  @Config(sdk = [33, 34, 35])
  fun withoutCallerIdentityOnlyTheExplicitGrantIsAccepted() {
    assertTrue(read(share()) is FluidIncoming.Files)
    assertRefused(read(share(explicit = false)))
    val view = Intent(Intent.ACTION_VIEW, uri)
    assertRefused(read(view))
    assertTrue(read(view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) is FluidIncoming.Files)
  }

  @Test
  @Config(sdk = [35])
  fun knownUidWithoutActivityStillNeedsPermissionOrOwnership() {
    assertRefused(read(share(), otherUid))
    assertTrue(read(share(), ownerUid) is FluidIncoming.Files)
  }

  @Test
  @Config(sdk = [35], shadows = [CallerPermissionShadow::class])
  fun initialCallerCanConfirmPermissionWithoutSharedUidOrExplicitGrant() {
    val intent = share(explicit = false)
    Robolectric.buildActivity(Activity::class.java, intent).use { controller ->
      val activity = controller.get()
      setInitialCaller(activity, intent, caller { granted })
      val wrapped = ContextWrapper(ContextWrapper(activity))
      assertTrue(read(intent, from = wrapped) is FluidIncoming.Files)
    }
  }

  @Test
  @Config(sdk = [35], shadows = [CallerPermissionShadow::class])
  fun initialCallerDenialAndExceptionsAreAuthoritative() {
    val intent = share()
    Robolectric.buildActivity(Activity::class.java, intent).use { controller ->
      val activity = controller.get()
      setInitialCaller(activity, intent, caller { denied })
      assertRefused(read(intent, ownerUid, activity))
      setInitialCaller(activity, intent, caller { throw SecurityException() })
      assertRefused(read(intent, ownerUid, activity))
    }
    assertEquals(0, F8p88PrivateApp.queries)
  }

  @Test
  @Config(sdk = [35], shadows = [CallerPermissionShadow::class])
  fun currentAndRetainedCallersOverrideTheInitialCallerForNewIntents() {
    val initial = share()
    val next = share()
    Robolectric.buildActivity(Activity::class.java, initial).use { controller ->
      val activity = controller.get()
      setInitialCaller(activity, initial, caller { granted })
      val newCaller = caller { denied }
      ReflectionHelpers.setField(activity, "mCurrentCaller", newCaller)
      try {
        assertRefused(read(next, from = activity))
        assertTrue(read(initial, from = activity) is FluidIncoming.Files)
      } finally {
        ReflectionHelpers.setField(activity, "mCurrentCaller", null)
      }
      activity.setIntent(next, newCaller)
      assertRefused(read(next, from = activity))
      assertRefused(read(initial, from = activity))
      activity.setIntent(next)
      assertRefused(read(next, from = activity))
    }
  }

  private fun setInitialCaller(activity: Activity, intent: Intent, caller: ComponentCaller) {
    ReflectionHelpers.setField(activity, "mInitialCaller", caller)
    activity.setIntent(intent, caller)
  }

  private fun caller(check: () -> Int): ComponentCaller {
    return testCaller { checkedUri, mode ->
      assertEquals(uri, checkedUri)
      assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, mode)
      check()
    }
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [CallerPermissionShadow::class])
class F8p156ShareInSheetCallerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun rememberedShareUsesTheActivityCallerBeforeReadingOrCopying() {
    val uri = F8p88PrivateApp.uri("documento.jpg")
    val intent = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).apply {
      clipData = ClipData.newRawUri("", uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    Robolectric.setupContentProvider(F8p88PrivateApp::class.java, F8p88PrivateApp.Authority)
    F8p88PrivateApp.queries = 0
    F8p88PrivateApp.opens = 0
    val activity = compose.activity
    val launchIntent = activity.intent
    val launchCaller = activity.caller
    try {
      compose.runOnUiThread {
        activity.setIntent(intent, testCaller { _, _ -> PackageManager.PERMISSION_DENIED })
      }
      var state: FluidShareInState? = null
      compose.setContent { state = rememberFluidShareInState(intent) }
      compose.waitUntil(8_000) {
        shadowOf(Looper.getMainLooper()).idle()
        Snapshot.sendApplyNotifications()
        state?.phase in setOf(FluidShareInPhase.Nothing, FluidShareInPhase.Ready)
      }
      compose.runOnIdle {
        assertEquals(FluidShareInProblem.UnsafeUri, (state?.incoming as? FluidIncoming.Unsupported)?.problem)
        assertEquals(0, F8p88PrivateApp.queries)
        assertEquals(0, F8p88PrivateApp.opens)
      }
    } finally {
      // ActivityScenario identifica l'attività al teardown tramite il suo intent di lancio.
      compose.runOnUiThread { activity.setIntent(launchIntent, launchCaller) }
    }
  }
}

private fun testCaller(check: (Uri, Int) -> Int): ComponentCaller {
  val caller = ReflectionHelpers.callConstructor(
    ComponentCaller::class.java,
    ClassParameter.from(IBinder::class.java, Binder()),
    ClassParameter.from(IBinder::class.java, Binder()),
  )
  Shadow.extract<CallerPermissionShadow>(caller).check = check
  return caller
}

@Implements(ComponentCaller::class, minSdk = 35)
class CallerPermissionShadow {
  lateinit var check: (Uri, Int) -> Int

  @Implementation fun checkContentUriPermission(uri: Uri, modeFlags: Int): Int = check(uri, modeFlags)
}
