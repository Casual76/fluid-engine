package dev.antigravity.fluidengine.ui.fluid

import java.util.Locale
import org.junit.rules.ExternalResource

/**
 * R36 · Le prove JUnit (senza Robolectric) che leggono le parole **di serie** dell'engine: quelle seguono la lingua del
 * telefono (`FluidLanguage.current`, F8.53), cioè `Locale.getDefault()` della JVM. Scritte su un PC in italiano,
 * fallivano su una macchina in `C.UTF-8` o in inglese («7 days» al posto di «7 giorni»). La regola fissa l'italiano per
 * la durata di ogni prova e rimette poi la lingua di prima.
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
