package dev.antigravity.fluidengine.sample

import android.app.ActivityManager
import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChat
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClient
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClientConfig
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationAudio
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationProgress
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictationStart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistField
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProgress
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * F8.65 · K-06 · Il PampAI finto della galleria **fra due processi**, su un telefono (o un emulatore): la prova gira nel
 * processo della galleria e fa la tastiera (`as-keyboard`: la galleria prende la voce della tastiera nella tabella del
 * finto); il PampAI finto sta nel suo processo (`:pampai`), dietro un vero Binder. Le simulazioni si accendono coi
 * comandi di scena, dalla shell (`am broadcast`, protetto da DUMP), come farebbe chi prova la tastiera. La morte e il
 * riavvio sono veri: il processo `:pampai` muore e riparte.
 *
 * ```
 * adb shell am instrument -w -e class dev.antigravity.fluidengine.sample.F8p65PampaiTwoProcessTest \
 *   dev.antigravity.fluidglass.debug.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 */
@RunWith(AndroidJUnit4::class)
class F8p65PampaiTwoProcessTest {

  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val context: Context = instrumentation.targetContext
  private val pkg: String = context.packageName

  /** La «tastiera»: il cliente vero, solo col 5. Uno nuovo e' la tastiera ricreata. */
  private fun keyboard() = AiAssistClient(context, AiAssistClientConfig(hostPackage = pkg, devHostPackage = null, requireHistory = true))

  private val client = keyboard()

  private fun shell(command: String): String {
    val pfd = instrumentation.uiAutomation.executeShellCommand(command)
    return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
  }

  /** Un comando di scena del PampAI finto; la riga che risponde. */
  private fun lab(command: String, extras: String = ""): String {
    val out = shell("am broadcast -a dev.antigravity.fluidengine.sample.PAMPAI_FINTO -n $pkg/dev.antigravity.fluidengine.sample.novita.F8p65PampaiControl --es cmd $command $extras")
    assertTrue("$command: $out", out.contains("result=1"))
    return Regex("data=\"(.*)\"").find(out)?.groupValues?.get(1) ?: ""
  }

  private fun pampaiPid(): Int? = context.getSystemService(ActivityManager::class.java)
    .runningAppProcesses?.firstOrNull { it.processName == "$pkg:pampai" }?.pid

  private fun waitUntil(what: String, condition: () -> Boolean) {
    repeat(500) {
      if (condition()) return
      Thread.sleep(20)
    }
    throw AssertionError("non e' successo in tempo: $what")
  }

  private fun wav(seconds: Int): File {
    val samples = seconds * AiAssistDictation.SampleRate
    val out = ByteArrayOutputStream()
    out.write(AiAssistDictation.wavHeader(samples * 2L))
    for (i in 0 until samples) {
      val v = (4_000 * kotlin.math.sin(2 * Math.PI * 440 * i / AiAssistDictation.SampleRate)).toInt()
      out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
    }
    return File(context.noBackupFilesDir, "f8p65-${System.nanoTime()}.wav").apply { writeBytes(out.toByteArray()) }
  }

  private fun run(task: AiAssistTask, with: AiAssistClient = client): AiAssistProgress =
    runBlocking { withTimeout(30_000) { with.run(AiAssistRequest(task, history = AiAssistRequest.HistoryNone)) } }

  private fun dictate(request: AiAssistDictationRequest, with: AiAssistClient = client): AiAssistDictationStart =
    runBlocking { withTimeout(30_000) { with.dictate(request) } }

  private fun finish(opId: String, with: AiAssistClient = client): AiAssistDictationProgress =
    runBlocking { withTimeout(60_000) { with.observeDictation(opId).last() } }

  @Before fun prepare() {
    lab("reset")
    lab("as-keyboard", "--ez on true")
    lab("consent", "--es app $pkg --es state yes")
    lab("clear")
  }

  @After fun restore() {
    lab("reset")
    lab("clear")
    lab("consent", "--es app $pkg --es state ask")
  }

  @Test fun il_5_la_scrittura_e_la_dettatura_fra_due_processi_senza_salvare_niente() {
    val status = runBlocking { client.check() }
    assertTrue("${status.error}", status.ready)
    assertEquals(5, status.protocol)
    assertNotNull(status.dictation)
    val pid = pampaiPid()
    assertNotNull("il PampAI finto ha il suo processo", pid)
    assertNotEquals(Process.myPid(), pid)

    assertEquals("perché no", run(AiAssistTask.proofread("perche no")).text)
    val translated = run(AiAssistTask.translate("ciao, come stai?", to = "en-GB"))
    assertEquals("[en-GB] ciao, come stai?", translated.text)
    assertEquals("it", translated.textLanguage)

    val file = wav(2)
    val r = AiAssistDictationRequest(audio = AiAssistDictationAudio.wav(file), vocabulary = listOf("Pampaloni"))
    assertTrue(dictate(r) is AiAssistDictationStart.Started)
    val last = finish(r.opId)
    assertTrue("$last", last.done)
    assertEquals("ehm allora questa è una dettatura di prova di 2 secondi con Pampaloni", last.raw)
    assertEquals("Questa è una dettatura di prova di 2 secondi con Pampaloni.", last.text)
    assertEquals(file.length(), last.audioReceivedBytes)
    assertTrue(last.audioDeleted)

    val state = lab("state")
    assertTrue(state, state.contains("dalle-app=0 chat=0 turni=0 audio=0 ricevute=1"))
    assertTrue(state, state.contains("none=2") && state.contains("trascrizioni=1") && state.contains("pulizie=1"))
  }

  @Test fun una_chat_full_resta_fra_due_processi_senza_il_testo_del_campo() {
    val field = AiAssistField.ofThisQuestion("Campo segreto da non salvare", yesForThisQuestion = true)
    val (chatId, first) = runBlocking {
      withTimeout(30_000) {
        val t = (client.start(AiAssistRequest(AiAssistTask.answer("Come si dice gatto?"), chat = AiAssistChat.New, history = AiAssistRequest.HistoryFull, field = field)) as AiAssistStart.Started).ticket
        t.chatId!! to client.observe(t).last()
      }
    }
    assertTrue("${first.error}", first.done)
    val second = runBlocking {
      withTimeout(30_000) {
        val t = (client.start(AiAssistRequest(AiAssistTask.answer("E cane?"), chat = AiAssistChat.Existing(chatId), history = AiAssistRequest.HistoryFull)) as AiAssistStart.Started).ticket
        client.observe(t).last()
      }
    }
    assertEquals("Aria finta, risposta 2 in questa chat: hai chiesto «E cane?». Prima mi avevi chiesto «Come si dice gatto?».", second.text)
    val state = lab("state")
    assertTrue(state, state.contains("dalle-app=0 chat=1 turni=2"))
    // Lo stato scritto dal processo :pampai, nella cartella dell'app (lo stesso uid).
    val json = File(context.filesDir, "f8p65/stato.json").readText()
    assertTrue(json.contains("Come si dice gatto?"))
    assertFalse("il testo del campo non e' salvato", json.contains("Campo segreto"))
  }

  @Test fun PampAI_vecchio_e_il_si_negato() {
    lab("old", "--ez on true")
    val old = runBlocking { client.check() }
    assertEquals(AiAssistError.NeedsUpdate, old.error?.code)
    assertEquals("Aggiorna PampAI", AiAssistEntry.of(old, "it").actionLabel)
    assertEquals(AiAssistError.NeedsUpdate, run(AiAssistTask.proofread("perche")).error?.code)
    lab("old", "--ez on false")
    assertTrue(runBlocking { client.check() }.ready)

    lab("consent", "--es app $pkg --es state no")
    assertEquals(AiAssistError.NotAuthorized, runBlocking { client.check() }.error?.code)
    assertEquals(AiAssistError.NotAuthorized, run(AiAssistTask.proofread("perche")).error?.code)
  }

  @Test fun le_risposte_lente_e_l_annullamento_durante_la_trascrizione() {
    lab("slow", "--ei ms 1500")
    val start = System.nanoTime()
    assertEquals("perché", run(AiAssistTask.proofread("perche")).text)
    assertTrue((System.nanoTime() - start) / 1_000_000 >= 1_500)
    lab("slow", "--ei ms 0")

    lab("hold", "--ez on true")
    val r = AiAssistDictationRequest(audio = AiAssistDictationAudio.wav(wav(1)))
    assertTrue(dictate(r) is AiAssistDictationStart.Started)
    waitUntil("trascrive") { runBlocking { client.dictationStatus(r.opId) }.phase == AiAssistDictation.PhaseTranscribing }
    assertTrue(runBlocking { client.cancelDictation(r.opId) })
    val last = finish(r.opId)
    assertEquals(AiAssistDictation.OutcomeCancelledAfter, last.outcome)
    assertFalse(last.retryable)
    val state = lab("state")
    assertTrue(state, state.contains("audio=0") && state.contains("fermate=1"))
  }

  @Test fun la_morte_vera_durante_la_trascrizione_e_il_riavvio() {
    runBlocking { client.check() }
    val before = pampaiPid()
    assertNotNull(before)
    lab("die", "--es at transcribe")
    val r = AiAssistDictationRequest(audio = AiAssistDictationAudio.wav(wav(1)))
    assertTrue(dictate(r) is AiAssistDictationStart.Started)
    val last = finish(r.opId)
    assertEquals("$last", AiAssistDictation.OutcomeInterrupted, last.outcome)
    assertTrue(last.spent)
    assertFalse(last.retryable)
    waitUntil("il processo morto") { pampaiPid() != before }

    // La tastiera ricreata chiede com'e' andata: il PampAI finto riparte, la ricevuta dice interrotta e spesa.
    val again = keyboard()
    val status = runBlocking { withTimeout(20_000) { again.dictationStatus(r.opId) } }
    assertEquals(AiAssistDictation.OutcomeInterrupted, status.outcome)
    assertTrue(status.spent && status.textGone)
    assertNotEquals(before, pampaiPid())
    // Lo stesso invio: un doppione, niente si trascrive di nuovo.
    val duplicate = dictate(r, again)
    assertTrue("$duplicate", duplicate is AiAssistDictationStart.Started && duplicate.requestId == null)
    val state = lab("state")
    assertTrue(state, state.contains("trascrizioni=0") && state.contains("audio=0"))

    // Il riavvio a riposo: il processo si chiude e riparte, le ricevute restano.
    val pid = pampaiPid()
    assertEquals("restarting", lab("restart"))
    waitUntil("il riavvio") { pampaiPid() != pid }
    assertEquals(AiAssistDictation.OutcomeInterrupted, runBlocking { keyboard().dictationStatus(r.opId) }.outcome)
  }
}
