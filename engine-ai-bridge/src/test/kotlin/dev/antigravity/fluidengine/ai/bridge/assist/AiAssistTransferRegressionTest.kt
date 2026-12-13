package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.io.IOException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class AiAssistTransferRegressionTest {
  @get:Rule val folder = TemporaryFolder()

  @Test fun failedPdfReplacementIsRefusedAndTheCutIsRemoved() {
    val temp = folder.newFile("incoming.part")
    val bytes = fakePdf(3)
    val archive = FakeArchive()
    val pdf = object : AiAssistPdfPages {
      override fun count(file: File) = 3
      override fun keep(file: File, from: Int, to: Int, out: File) {
        FakePdfPages().keep(file, from, to, out)
        // A nonempty directory at the destination makes replacement fail on both Windows and Unix.
        check(file.delete())
        check(file.mkdir())
        File(file, "occupied").writeText("occupied")
      }
    }
    val wanted = AiAssistFileGate.Wanted(
      AiAssistFileForm.Original, AiAssistFileTypes.Pdf, AiAssistFileTypes.Pdf,
      bytes.size.toLong(), 1024, AiAssistPageRange(2, 2, 3), 10,
    )

    val result = AiAssistFileGate.receive(archive.open(archive.serve(bytes)), temp, wanted, pdf) { false }

    assertEquals(AiAssistError.FileUnreadable, (result as AiAssistGateResult.Refused).error.code)
    assertFalse(File(temp.path + ".cut").exists())
  }

  @Test fun forgettingDuringKeepDoesNotRestoreTheChatOrLeaveTheFile() = runTest {
    val archive = FakeArchive()
    val chats = InMemoryAiAssistChatStore()
    val dir = folder.newFolder()
    val disk = DirectoryAiAssistFileStorage(dir)
    lateinit var assist: AiAssistHost
    val storage = object : AiAssistFileStorage by disk {
      override fun keep(temp: File): File {
        val kept = disk.keep(temp)
        val forget = FutureTask { assist.forget(Archive.Pkg) }
        thread(isDaemon = true) { forget.run() }
        forget.get(5, TimeUnit.SECONDS)
        return kept
      }
    }
    val executor = ScriptedExecutor { _, _ -> error("A forgotten upload must not reach the model") }
    assist = host(executor, Archive.consents(), policy = Archive.policy,
      files = AiAssistFileHost(chats, storage, FakePdfPages(), archive, FakeModels(Caps.readsPdf)))
    val bytes = fakePdf(3)
    val listener = RecordingListener({ testScheduler.currentTime })
    val accepted = assist.ask(Archive.caller, askFile("Leggi", AiAssistChat.New, bytes = bytes, uri = archive.serve(bytes)), listener)
    assertTrue(accepted.requestId != null)

    advanceUntilIdle()

    assertEquals(AiAssistError.ConsentRequired, listener.progress().error?.code)
    assertTrue(chats.all().isEmpty())
    assertTrue(File(dir, "kept").listFiles()?.isEmpty() == true)
    assertTrue(executor.calls.isEmpty())
  }

  @Test fun audioTempCreationFailureClosesTheInput() = runTest {
    val kit = DictKit()
    var closeCount = 0
    val reader = object : AiAssistFileReader by kit.files {
      override fun open(uri: String): AiAssistIncoming {
        val incoming = kit.files.open(uri)
        return object : AiAssistIncoming by incoming {
          override fun close() {
            closeCount++
            incoming.close()
          }
        }
      }
    }
    val temps = object : AiAssistAudioTemps {
      override fun newTemp(): File = throw IOException("Failed to create temporary audio file")
      override fun cleanTemps() = Unit
    }
    val assist = AiAssistHost(cleaner(), Dict.consents(), Dict.policy, scope = this,
      clock = { testScheduler.currentTime },
      io = StandardTestDispatcher(testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      dictation = AiAssistDictationHost(kit.transcriber, reader, temps, kit.receipts))
    val (request, json) = kit.audioJson(wav())
    val listener = RecordingListener({ testScheduler.currentTime })
    val accepted = assist.dictate(Kbd.caller, json, listener)
    val session = checkNotNull(accepted.session) { "Dictation refused: ${accepted.response.errorCode()}" }

    advanceUntilIdle()

    assertEquals(1, closeCount)
    assertNull(session.incoming)
    assertEquals(AiAssistError.AudioUnreadable, listener.dictation(request.opId).error?.code)
    assertTrue(kit.transcriber.calls.isEmpty())
  }

  @Test fun myCloudGalleryMayAnswerWithFiles() {
    assertEquals(
      // R38 · P-32 (A8): anche la modifica delle foto.
      setOf(AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopeTools, AiAssistPolicy.ScopePage, AiAssistPolicy.ScopeFile, AiAssistPolicy.ScopeImageEdit),
      AiAssistPolicy().entryFor("dev.pampa.mycloudgallery")?.scopes,
    )
  }
}
