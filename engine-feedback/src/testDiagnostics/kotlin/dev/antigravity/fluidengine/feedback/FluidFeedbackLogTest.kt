package dev.antigravity.fluidengine.feedback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidLog
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Le prove del registro richiedono engine-diagnostics. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it")
class FluidFeedbackLogTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val config = FluidFeedbackConfig("Pampa Notes")

  @After fun tearDown() {
    FluidLog.clear()
    FluidFeedbackFile.workDir(context).deleteRecursively()
  }

  private fun unzip(file: File): List<Pair<String, ByteArray>> = ZipInputStream(file.inputStream()).use { zip ->
    generateSequence { zip.nextEntry }.map { it.name to zip.readBytes() }.toList()
  }

  /** [text] scritto per intero, non dentro un'altra parola, un numero o un indirizzo. */
  private fun isolated(text: String) = Regex("(?i)(?<![0-9a-z:.])" + Regex.escape(text) + "(?![0-9a-z]|\\.[0-9a-z])")

  @Test
  fun collectTakesTheAppThePhoneTheLabAndTheScrubbedLog() {
    FluidLog.clear()
    FluidLog.event("sync", "Sincronizzate 3 note")
    FluidLog.warn("posta", "Invio a marta.rossi@example.com non riuscito")
    val editor = FluidExperiment("nuovo-editor", "Nuovo editor", "L'editor nuovo.")
    val lab = FluidLab(listOf(editor), FluidLabStore.inMemory()).apply { setEnabled(editor, true) }
    val collected = FluidFeedbackInfo.collect(context, config, lab = lab, diagnostics = null, locale = Locale.ITALY)
    assertEquals("Pampa Notes", collected.appName)
    assertEquals(context.packageName, collected.appId)
    assertEquals(listOf("Nuovo editor"), collected.experiments)
    assertEquals(2, collected.log.size)
    assertTrue(collected.log.last(), collected.log.last().contains("«[email]»"))
    assertFalse(collected.log.joinToString().contains("marta"))
    assertTrue(collected.android.contains("API"))
    assertEquals("it-IT", collected.language)
  }

  @Test
  fun personalDataIsRemovedInsideTheZipToo() = runBlocking<Unit> {
    FluidLog.clear()
    FluidLog.warn("posta", "Invio a marta.rossi@example.com non riuscito")
    FluidLog.event("rete", "GET https://api.classeviva.it/rest/v1/students/1234567/grades token=abc123segretissimo")
    val collected = FluidFeedbackInfo.collect(context, config, diagnostics = null, locale = Locale.ITALY)
    val draft = FluidFeedbackDraft(
      description = "Scrivetemi a luca@example.com o al +39 333 123 4567",
      credit = "luca@example.com",
    )
    val file = FluidFeedbackFile.writeToFile(context, draft, collected, locale = Locale.ITALY)
    val all = unzip(file).joinToString("\n") { String(it.second, Charsets.UTF_8) }
    for (secret in listOf("marta", "luca@example.com", "333 123 4567", "1234567", "abc123segretissimo")) {
      assertFalse("$secret è uscito", all.contains(secret))
    }
    assertTrue(all.contains("«[email]»"))
    assertTrue(all.contains("«[telefono]»"))
    assertTrue(all.contains("https://api.classeviva.it/«…»"))
  }

  @Test
  fun compressedIpv6IsNotInTheZip() = runBlocking<Unit> {
    FluidLog.clear()
    FluidLog.warn("rete", "Timeout verso 2001:db8::1 dopo 15 s")
    FluidLog.event("rete", "GET http://[2001:db8::42]:8080/v1/students/1234567?x=1")
    val collected = FluidFeedbackInfo.collect(context, config, diagnostics = null, locale = Locale.ITALY)
    val draft = FluidFeedbackDraft(description = "Il router fe80::1%wlan0 non risponde, né ::ffff:192.0.2.10")
    val file = FluidFeedbackFile.writeToFile(context, draft, collected, locale = Locale.ITALY)
    val all = unzip(file).joinToString("\n") { String(it.second, Charsets.UTF_8) }
    for (address in listOf("2001:db8::1", "2001:db8::42", "fe80::1", "::ffff:192.0.2.10", "192.0.2.10")) {
      assertFalse("$address è nello ZIP", isolated(address).containsMatchIn(all))
    }
    assertFalse("il percorso è nello ZIP", Regex("(?<!\\d)1234567(?!\\d)").containsMatchIn(all))
    assertTrue(all.contains("«[ip]»"))
    file.delete()
  }
}
