package dev.antigravity.fluidglass.sabbia

import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/**
 * La velocita' della scheda grafica, letta venti volte al secondo finche' dura la misura, se Android lo permette a un'app. Scrive le stesse righe del
 * campionatore da adb: secondi dal 1970, spazio, hertz.
 */
class Velocita(private val file: File) {
  @Volatile private var attiva = false

  /** Vero se il telefono la fa leggere. */
  fun parti(): Boolean {
    if (leggi() == null) return false
    attiva = true
    thread(name = "velocita", isDaemon = true) {
      file.bufferedWriter().use { w ->
        while (attiva) {
          leggi()?.let { w.write(String.format(Locale.ROOT, "%.3f %d\n", System.currentTimeMillis() / 1e3, it)) }
          Thread.sleep(50)
        }
      }
    }
    return true
  }

  fun chiudi() { attiva = false }

  private fun leggi(): Long? = try { File(Sorgente).readText().trim().toLongOrNull() } catch (_: java.io.IOException) { null } catch (_: SecurityException) { null }

  private companion object { const val Sorgente = "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq" }
}
