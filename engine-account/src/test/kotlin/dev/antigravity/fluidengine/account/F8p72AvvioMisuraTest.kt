package dev.antigravity.fluidengine.account

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import java.io.File
import java.lang.reflect.Modifier
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.72 (K-09.3) · **La misura al PC**, la stessa sulla base e dopo: quanto costa costruire `EngineSettingsStore` con la
 * sorgente trovata da sé (con `engine-account`: `ServiceLoader`, poi il cliente di Pampa Store), e quanto lavoro fa il
 * filo che lo costruisce (il filo principale della tastiera in `onCreate`) fino al primo valore delle impostazioni.
 *
 * Prima un giro di riscaldamento **senza sorgente** (`EngineSettingsStore(context, null)`): carica le classi comuni
 * (DataStore, coroutine, `engine-storage`), uguali prima e dopo, che in Robolectric costano più di tutto il resto. Poi ogni
 * giro riparte da zero: la ricerca della sorgente dimenticata, il cliente dello Store chiuso. Il primo giro misurato è il
 * più vicino a un avvio a freddo della parte dell'Account (`ServiceLoader`, le classi di `engine-account` si caricano lì,
 * prima); gli altri danno mediana e media a classi già caricate. Senza Store
 * installato (come al primo avvio della tastiera su un telefono senza Store): il cliente lo cerca e non lo trova.
 *
 * Scrive i numeri in `build/f8-72-misura.txt` del modulo e nel registro della prova. Robolectric su un PC non è il
 * Tab S9: contano il confronto fra prima e dopo e dove sta il lavoro, non i millisecondi del telefono. Il nome comincia
 * per «Avvio» perché Gradle la faccia girare prima delle altre prove del pacchetto, a classi ancora da caricare.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p72AvvioMisuraTest {
  private val app: Application = ApplicationProvider.getApplicationContext()

  @After fun reset() {
    EngineSharedAppearance.reset()
    PampaAccount.configure(AccountClientConfig())
  }

  /** Dimentica la sorgente trovata con `ServiceLoader` (il campo `discovered`, dove Kotlin l'ha messo). */
  private fun forgetDiscovery() {
    val owners = listOf(EngineSharedAppearance::class.java, EngineSharedAppearance.Companion::class.java)
    for (owner in owners) {
      val field = owner.declaredFields.firstOrNull { it.name == "discovered" } ?: continue
      field.isAccessible = true
      field.set(if (Modifier.isStatic(field.modifiers)) null else EngineSharedAppearance.Companion, null)
      return
    }
    error("campo discovered non trovato")
  }

  /**
   * Il tempo di CPU del filo che chiama, in nanosecondi. `java.lang.management` non è nel classpath Android delle prove,
   * ma la JVM che le fa girare ce l'ha: si prende per riflessione.
   */
  private val threadCpu: () -> Long = run {
    val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    val read = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")
    val cpu: () -> Long = { read.invoke(bean) as Long }
    cpu
  }

  /** Il cliente di Pampa Store di questo processo, se è già partito (per riflessione). */
  private fun pampaClient(): Any? =
    PampaAccount::class.java.getDeclaredField("client").apply { isAccessible = true }.get(PampaAccount)

  @Test fun misuraIlCostruttoreEIlFiloDiChiCostruisce() {
    val rounds = 41
    val ctorWall = LongArray(rounds)
    val ctorCpu = LongArray(rounds)
    val callerCpu = LongArray(rounds)
    val firstWall = LongArray(rounds)
    var clientInConstructor = 0
    runBlocking { withTimeout(10_000) { EngineSettingsStore(app, null).settings.first() } }
    for (i in 0 until rounds) {
      EngineSharedAppearance.reset()
      forgetDiscovery()
      PampaAccount.configure(AccountClientConfig())
      val cpu0 = threadCpu()
      val t0 = System.nanoTime()
      val store = EngineSettingsStore(app)
      val t1 = System.nanoTime()
      val cpu1 = threadCpu()
      if (pampaClient() != null) clientInConstructor++
      runBlocking { withTimeout(10_000) { store.settings.first() } }
      val t2 = System.nanoTime()
      val cpu2 = threadCpu()
      ctorWall[i] = t1 - t0
      ctorCpu[i] = cpu1 - cpu0
      callerCpu[i] = cpu2 - cpu0
      firstWall[i] = t2 - t0
    }
    fun ms(ns: Long) = String.format(Locale.ROOT, "%.3f", ns / 1e6)
    fun median(values: LongArray) = values.drop(1).sorted().let { it[it.size / 2] }
    // Su Windows il tempo di CPU di un filo va a passi di 15,6 ms: la mediana di valori piccoli è 0, la media no.
    fun mean(values: LongArray) = values.drop(1).average().toLong()
    val report = buildString {
      appendLine("F8.72 · EngineSettingsStore(context) con engine-account, senza Store installato, Robolectric sdk 35")
      appendLine("giri: $rounds dopo un riscaldamento senza sorgente (il primo con le classi dell'Account da caricare, poi mediana e media degli altri ${rounds - 1})")
      appendLine("costruttore, tempo:                         primo ${ms(ctorWall[0])} ms, mediana ${ms(median(ctorWall))} ms, media ${ms(mean(ctorWall))} ms")
      appendLine("costruttore, CPU del filo che costruisce:   primo ${ms(ctorCpu[0])} ms, mediana ${ms(median(ctorCpu))} ms, media ${ms(mean(ctorCpu))} ms")
      appendLine("fino al primo valore, CPU di quel filo:     primo ${ms(callerCpu[0])} ms, mediana ${ms(median(callerCpu))} ms, media ${ms(mean(callerCpu))} ms")
      appendLine("cliente di Pampa Store partito dentro il costruttore: $clientInConstructor giri su $rounds")
      appendLine("fino al primo valore, tempo:                primo ${ms(firstWall[0])} ms, mediana ${ms(median(firstWall))} ms, media ${ms(mean(firstWall))} ms")
    }
    println(report)
    File("build").mkdirs()
    File("build/f8-72-misura.txt").writeText(report)
    assertTrue(ctorWall.all { it > 0 })
  }
}
