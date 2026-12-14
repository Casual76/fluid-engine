package dev.antigravity.fluidengine.sync

import java.util.Locale
import org.junit.rules.ExternalResource

/**
 * R38 · Le prove JUnit (senza Robolectric) che leggono le parole **di serie** di `engine-sync`: quelle seguono la
 * lingua del telefono (`FluidLanguage.current`, F8.53), cioè `Locale.getDefault()` della JVM. Scritte su un PC in
 * italiano, fallivano su una macchina in `C.UTF-8` o in inglese. La regola fissa l'italiano per la durata di ogni
 * prova e rimette poi la lingua di prima (modello `ItalianDefaultLocale` di `engine-ui`, R36).
 */
class ItalianDefaultLocale : ExternalResource() {
  private var previous: Locale? = null

  override fun before() {
    previous = Locale.getDefault()
    Locale.setDefault(Locale.ITALY)
  }

  override fun after() {
    previous?.let(Locale::setDefault)
  }
}
