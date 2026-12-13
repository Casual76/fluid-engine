package dev.antigravity.fluidengine.ui.glass.quality.android

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.SharedPreferences
import android.os.Process
import android.os.UserManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import org.robolectric.util.ReflectionHelpers

/**
 * L'`Application` delle prove di K-08: segna ogni strada verso la memoria cifrata con le credenziali (CE) da quando è
 * [armed]. Ogni file della CE passa da uno di questi metodi (un `stat` vuole prima il percorso), quindi «nessuna voce» è
 * «nessun accesso alla CE, nemmeno uno `stat`». La memoria protetta dal dispositivo (DE) passa dal contesto di
 * `createDeviceProtectedStorageContext()`, che non è questo oggetto.
 */
class R38K08ProbeApplication : Application() {
  @Volatile var armed = false
  val touched = CopyOnWriteArrayList<String>()

  private fun ce(what: String) {
    if (armed) touched += what
  }

  override fun getNoBackupFilesDir(): File = super.getNoBackupFilesDir().also { ce("noBackupFilesDir") }
  override fun getFilesDir(): File = super.getFilesDir().also { ce("filesDir") }
  override fun getCacheDir(): File = super.getCacheDir().also { ce("cacheDir") }
  override fun getCodeCacheDir(): File = super.getCodeCacheDir().also { ce("codeCacheDir") }
  override fun getDataDir(): File = super.getDataDir().also { ce("dataDir") }
  override fun getDir(name: String?, mode: Int): File = super.getDir(name, mode).also { ce("getDir") }
  override fun getDatabasePath(name: String?): File = super.getDatabasePath(name).also { ce("databasePath") }
  override fun getFileStreamPath(name: String?): File = super.getFileStreamPath(name).also { ce("fileStreamPath") }
  override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
    ce("sharedPreferences")
    return super.getSharedPreferences(name, mode)
  }
  override fun openFileInput(name: String?): FileInputStream {
    ce("openFileInput")
    return super.openFileInput(name)
  }
  override fun openFileOutput(name: String?, mode: Int): FileOutputStream {
    ce("openFileOutput")
    return super.openFileOutput(name, mode)
  }
  override fun deleteFile(name: String?): Boolean {
    ce("deleteFile")
    return super.deleteFile(name)
  }
  override fun fileList(): Array<String> {
    ce("fileList")
    return super.fileList()
  }
}

/**
 * R38 · K-08 E2 · Il segno dell'OOM del vetro col telefono acceso e non ancora sbloccato: né la prima lettura (al
 * primo uso di `FluidGlassResources`, dove arriva una tastiera in Direct Boot tramite `FluidTheme`) né la scrittura
 * toccano la CE. Il segno vive nella DE; un vecchio segno in CE si ignora.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = R38K08ProbeApplication::class)
class R38K08GlassSignalsTest {
  private val app: R38K08ProbeApplication get() = RuntimeEnvironment.getApplication() as R38K08ProbeApplication
  private val am get() = app.getSystemService(ActivityManager::class.java)!!
  private var crashHandler: Thread.UncaughtExceptionHandler? = null
  private val name: String get() = Application.getProcessName()
  private val deMarker: File
    get() = File(app.createDeviceProtectedStorageContext().noBackupFilesDir, "fluid-oom-" + android.net.Uri.encode(name))

  @Before fun lockedPhone() {
    ReflectionHelpers.setStaticField(FluidGlassResources::class.java, "process", null)
    crashHandler = Thread.getDefaultUncaughtExceptionHandler()
    // Un gestore dell'app c'è sempre in un processo vero: senza, il segno non si arma.
    Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
    shadowOf(app.getSystemService(UserManager::class.java)).setUserUnlocked(false)
  }

  @After fun restore() {
    app.armed = false
    Thread.setDefaultUncaughtExceptionHandler(crashHandler)
    ReflectionHelpers.setStaticField(FluidGlassResources::class.java, "process", null)
  }

  private fun previous(reason: Int, description: String, pid: Int = 4321, timestamp: Long = System.currentTimeMillis()) {
    shadowOf(am).addApplicationExitInfo(ApplicationExitInfoBuilder.newBuilder()
      .setProcessName(name).setPackageUid(Process.myUid()).setRealUid(Process.myUid())
      .setPid(pid).setTimestamp(timestamp).setReason(reason).setDescription(description).build())
  }

  @Test fun `la prima lettura del segno al primo uso di FluidGlassResources non tocca la CE`() {
    // Un'uscita per crash: la strada che legge il segno, non solo quella che lo toglie.
    previous(ApplicationExitInfo.REASON_CRASH, "")
    app.armed = true
    val resources = FluidGlassResources.get(app)
    assertEquals(emptyList<String>(), app.touched.toList())
    assertNull(ReflectionHelpers.getField<AndroidGlassSignals>(resources, "signals").previousExit)
  }

  @Test fun `il segno scritto da bloccato va nella DE e si rilegge senza toccare la CE`() {
    app.armed = true
    var forwarded: Throwable? = null
    Thread.setDefaultUncaughtExceptionHandler { _, error -> forwarded = error }
    AndroidGlassSignals(app)
    val crash = IllegalStateException("decoder sintetico", OutOfMemoryError())
    Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), crash)
    assertSame(crash, forwarded)
    assertTrue("il segno nella DE", deMarker.isFile)
    previous(ApplicationExitInfo.REASON_CRASH, "", Process.myPid(), deMarker.lastModified())
    assertEquals("OutOfMemoryError", AndroidGlassSignals(app).previousExit)
    assertFalse("il segno letto si toglie", deMarker.exists())
    assertEquals(emptyList<String>(), app.touched.toList())
  }

  @Test fun `un vecchio segno nella CE si ignora e non si tocca`() {
    val old = File(app.noBackupFilesDir, "fluid-oom-" + android.net.Uri.encode(name))
    old.writeBytes(Process.myPid().toString().toByteArray())
    previous(ApplicationExitInfo.REASON_CRASH, "", Process.myPid(), old.lastModified())
    app.armed = true
    assertNull("si perde al più un segno di OOM", AndroidGlassSignals(app).previousExit)
    assertEquals(emptyList<String>(), app.touched.toList())
    assertTrue("il vecchio segno resta dov'era", old.isFile)
  }
}
