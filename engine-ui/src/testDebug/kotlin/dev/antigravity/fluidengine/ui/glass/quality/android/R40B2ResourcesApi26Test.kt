package dev.antigravity.fluidengine.ui.glass.quality.android

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.view.View
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * R40-B2 · M-195 · Android 8 (API 26): [FluidGlassResources] non deve contenere nel proprio bytecode (né in una sua
 * lambda) riferimenti diretti ad API 29 (`PowerManager.OnThermalStatusChangedListener` / `addThermalStatusListener`) o
 * API 33 (`registerReceiver(..., flags)`), ma isolarli in helper `@RequiresApi` dedicati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class R40B2ResourcesApi26Test {
  private val app: Application get() = RuntimeEnvironment.getApplication()
  private val am get() = app.getSystemService(ActivityManager::class.java)!!
  private val pm get() = app.getSystemService(PowerManager::class.java)!!

  @Before fun resetProcess() {
    RuntimeEnvironment.getApplication()
    ReflectionHelpers.setStaticField(FluidGlassResources::class.java, "process", null)
  }

  private fun prepare() {
    System.gc()
    shadowOf(am).setIsLowRamDevice(false)
    shadowOf(am).setMemoryClass(512)
    shadowOf(am).setMemoryInfo(ActivityManager.MemoryInfo().apply {
      totalMem = 8L shl 30
      availMem = 4L shl 30
      threshold = 256L shl 20
    })
    if (Build.VERSION.SDK_INT >= 29) {
      shadowOf(pm).setCurrentThermalStatus(PowerManager.THERMAL_STATUS_NONE)
    }
  }

  private fun visibleActivity() = Robolectric.buildActivity(Activity::class.java).setup().also {
    val decor = it.get().window.decorView
    val info = ReflectionHelpers.getField<Any>(decor, "mAttachInfo")
    ReflectionHelpers.setField(info, "mWindowVisibility", View.VISIBLE)
    decor.dispatchWindowVisibilityChanged(View.VISIBLE)
  }

  private fun exerciseLifecycle() {
    prepare()
    val resources = GlassStartup().create(app)
    val activity = visibleActivity()
    val window = activity.get().window
    val received = mutableListOf<Int>()
    val sub = resources.observeTrim { received += it }
    shadowOf(pm).setIsPowerSaveMode(true)
    app.sendBroadcast(Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
    shadowOf(Looper.getMainLooper()).idle()
    val reading = ReflectionHelpers.getField<GlassReading>(resources, "reading")
    assertEquals("powerSave letto sul broadcast", true, reading.conditions.powerSave)
    app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
    assertEquals(listOf(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW), received)
    assertEquals(GlassOptics.Protected, resources.decision(window).optics)
    sub.close()
    activity.pause().stop().destroy()
    assertFalse(resources.prefetchAllowed.value)
  }

  /**
   * Ispeziona il bytecode di [FluidGlassResources]: nessun metodo o lambda compilata nella classe principale deve
   * referenziare API 29 (`addThermalStatusListener` / `OnThermalStatusChangedListener`), evitando `VerifyError` /
   * `NoClassDefFoundError` / soft verification failure su ART API 26–28.
   */
  private fun assertNoDirectApi29InMainClass() {
    val refs = mutableListOf<String>()
    val stream = FluidGlassResources::class.java.getResourceAsStream("FluidGlassResources.class")!!
    stream.use {
      ClassReader(it).accept(object : ClassVisitor(Opcodes.ASM9) {
        override fun visitMethod(
          access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?,
        ): MethodVisitor {
          if ("OnThermalStatusChangedListener" in descriptor) refs += "method $name$descriptor"
          return object : MethodVisitor(Opcodes.ASM9) {
            override fun visitMethodInsn(
              opcode: Int, owner: String, mName: String, desc: String, isInterface: Boolean,
            ) {
              if ((owner == "android/os/PowerManager" && mName == "addThermalStatusListener") ||
                "OnThermalStatusChangedListener" in owner ||
                "OnThermalStatusChangedListener" in desc
              ) {
                refs += "$name -> $owner.$mName$desc"
              }
            }

            override fun visitTypeInsn(opcode: Int, type: String) {
              if ("OnThermalStatusChangedListener" in type) refs += "$name type $type"
            }

            override fun visitInvokeDynamicInsn(
              mName: String, desc: String, bsm: Handle, vararg bsmArgs: Any?,
            ) {
              if ("OnThermalStatusChangedListener" in desc ||
                bsmArgs.any { it.toString().contains("OnThermalStatusChangedListener") }
              ) {
                refs += "$name indy $mName$desc"
              }
            }
          }
        }
      }, 0)
    }
    assertTrue(
      "FluidGlassResources referenzia direttamente API 29 fuori da Api29: $refs",
      refs.isEmpty(),
    )
  }

  @Config(sdk = [26])
  @Test fun api26AvvioCallbackEChiusuraSenzaApi29() {
    assertNoDirectApi29InMainClass()
    // Anche la reflection sui metodi dichiarati non deve caricare classi assenti su API 26.
    assertTrue(FluidGlassResources::class.java.declaredMethods.isNotEmpty())
    exerciseLifecycle()
  }

  @Config(sdk = [28])
  @Test fun api28AvvioCallbackEChiusura() {
    exerciseLifecycle()
  }

  @Config(sdk = [29])
  @Test fun api29RegistraThermalListenerEReagisce() {
    prepare()
    val resources = FluidGlassResources.get(app)
    val activity = visibleActivity()
    shadowOf(pm).setCurrentThermalStatus(PowerManager.THERMAL_STATUS_SEVERE)
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(GlassOptics.Protected, resources.decision(activity.get().window).optics)
    assertFalse(resources.prefetchAllowed.value)
    activity.pause().stop().destroy()
  }

  @Config(sdk = [35])
  @Test fun api35RegistraThermalListenerEReagisce() {
    prepare()
    val resources = FluidGlassResources.get(app)
    val activity = visibleActivity()
    assertTrue(resources.decision(activity.get().window).optics > GlassOptics.Protected)
    shadowOf(pm).setCurrentThermalStatus(PowerManager.THERMAL_STATUS_SEVERE)
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(GlassOptics.Protected, resources.decision(activity.get().window).optics)
    assertFalse(resources.prefetchAllowed.value)
    activity.pause().stop().destroy()
  }
}
