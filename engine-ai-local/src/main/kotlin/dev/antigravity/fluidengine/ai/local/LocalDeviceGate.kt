package dev.antigravity.fluidengine.ai.local

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** La strada che usa il modello: la dettatura dal vivo (P-39) o un lavoro lungo (P-36b). Non e' un `enum` (regola 3.11). */
class LocalSpeechRoute private constructor(val name: String) {
  override fun equals(other: Any?): Boolean = other is LocalSpeechRoute && other.name == name
  override fun hashCode(): Int = name.hashCode()
  override fun toString(): String = "LocalSpeechRoute($name)"

  companion object {
    val Dictation: LocalSpeechRoute = LocalSpeechRoute("dictation")
    val LongJob: LocalSpeechRoute = LocalSpeechRoute("long_job")
  }
}

/**
 * Il telefono adesso, per il cancello: batteria, risparmio energetico, stato termico (le costanti di `PowerManager`,
 * `THERMAL_STATUS_*`), memoria totale e ABI. [read] lo legge dal telefono; le prove lo scrivono a mano.
 */
class LocalDeviceSnapshot(
  val batteryPercent: Int,
  val charging: Boolean,
  val powerSave: Boolean,
  val thermalStatus: Int,
  val totalMemoryBytes: Long,
  val abis: List<String>,
) {
  override fun toString(): String =
    "LocalDeviceSnapshot($batteryPercent%, charging=$charging, powerSave=$powerSave, thermal=$thermalStatus, mem=$totalMemoryBytes, $abis)"

  companion object {
    /** Il telefono adesso. Lo stato termico c'e' da Android 10; prima vale «normale». */
    fun read(context: Context): LocalDeviceSnapshot {
      val app = context.applicationContext
      val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
      val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
      val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
      val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
      val power = app.getSystemService(PowerManager::class.java)
      val memory = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it) }
      return LocalDeviceSnapshot(
        batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else 100,
        charging = plugged,
        powerSave = power?.isPowerSaveMode == true,
        thermalStatus = if (Build.VERSION.SDK_INT >= 29) power?.currentThermalStatus ?: 0 else 0,
        totalMemoryBytes = memory.totalMem,
        abis = Build.SUPPORTED_ABIS.toList(),
      )
    }
  }
}

/**
 * La risposta del cancello: [reasons] vuoto se si puo' partire, se no i motivi (il primo e' il piu' importante), con i
 * nomi di P-36 § 3 e P-39 ([LocalDeviceGate.DeviceUnsupported], [LocalDeviceGate.Thermal], [LocalDeviceGate.Battery]).
 * [slow] vero con lo stato termico `MODERATE`: si va avanti, ma piano (P-36 § 3).
 */
class LocalDeviceVerdict internal constructor(val reasons: List<String>, val slow: Boolean) {
  val ready: Boolean get() = reasons.isEmpty()
  val reason: String? get() = reasons.firstOrNull()
  override fun toString(): String = "LocalDeviceVerdict($reasons, slow=$slow)"
}

/**
 * **I controlli prima di partire** (P-38 § 4): batteria, calore, memoria, ABI e la velocita' misurata. I motivi sono quelli
 * del contratto di PampAI (P-36 § 3, P-39), cosi' PampAI li passa alle app cosi' come sono:
 *
 * - [DeviceUnsupported]: niente [requiredAbi] (`arm64-v8a`), meno di [minMemoryBytes] di memoria (un telefono da 6 GB ne
 *   dichiara ad Android circa 5,5–5,8 miliardi: la soglia sta sotto, a 5,4), o una velocita' misurata oltre il cancello
 *   della strada ([LocalSpeechSpeed.allows]). Non passa da solo;
 * - [Thermal]: stato termico `SEVERE` o peggio; con `MODERATE` si va avanti piano ([LocalDeviceVerdict.slow]);
 * - [Battery]: sotto il [batteryLowPercent] (20%) e non in carica, o il risparmio energetico acceso. Chi era fermo per la
 *   batteria ([check] con `pausedForBattery`) riparte in carica o sopra il [batteryResumePercent] (30%).
 *
 * `device_busy` (la dettatura ha la precedenza) lo dice [LocalSpeechPool.dictating]; `model_not_installed` lo dice
 * [LocalModelStore].
 */
class LocalDeviceGate(
  val minMemoryBytes: Long = 5_400_000_000L,
  val requiredAbi: String = "arm64-v8a",
  val batteryLowPercent: Int = 20,
  val batteryResumePercent: Int = 30,
) {
  /** Il verdetto per [route] su [snapshot], con la velocita' [speed] misurata (null: non ancora misurata, non ferma). */
  fun check(
    snapshot: LocalDeviceSnapshot,
    route: LocalSpeechRoute,
    speed: LocalSpeechSpeed? = null,
    pausedForBattery: Boolean = false,
  ): LocalDeviceVerdict {
    val reasons = ArrayList<String>()
    val unsupported = requiredAbi !in snapshot.abis || snapshot.totalMemoryBytes < minMemoryBytes ||
      (speed != null && !speed.allows(route))
    if (unsupported) reasons += DeviceUnsupported
    if (snapshot.thermalStatus >= ThermalSevere) reasons += Thermal
    val lowBattery = if (pausedForBattery) {
      !snapshot.charging && snapshot.batteryPercent <= batteryResumePercent
    } else {
      !snapshot.charging && snapshot.batteryPercent < batteryLowPercent
    }
    if (snapshot.powerSave || lowBattery) reasons += Battery
    return LocalDeviceVerdict(reasons, slow = snapshot.thermalStatus == ThermalModerate)
  }

  companion object {
    const val DeviceUnsupported: String = "device_unsupported"
    const val Thermal: String = "thermal"
    const val Battery: String = "battery"
    const val DeviceBusy: String = "device_busy"
    const val ModelNotInstalled: String = "model_not_installed"

    /** `PowerManager.THERMAL_STATUS_MODERATE` e `THERMAL_STATUS_SEVERE`. */
    const val ThermalModerate: Int = 2
    const val ThermalSevere: Int = 3
  }
}
