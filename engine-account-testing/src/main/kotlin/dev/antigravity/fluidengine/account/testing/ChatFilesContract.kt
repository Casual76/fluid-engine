package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatBody
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatDeliveryState
import dev.antigravity.fluidengine.account.chat.ChatFileCancel
import dev.antigravity.fluidengine.account.chat.ChatFileDraft
import dev.antigravity.fluidengine.account.chat.ChatFileKind
import dev.antigravity.fluidengine.account.chat.ChatFileState
import dev.antigravity.fluidengine.account.chat.ChatFileUpload
import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatMessageBody
import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatRefusal
import dev.antigravity.fluidengine.account.chat.ChatResult
import dev.antigravity.fluidengine.account.chat.ChatWire
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * **Il corredo del contratto, i file** (capacità `chat.files`, P12 di § 8.1, § 3.7): si scrive e si legge **solo coi
 * flussi della facciata**, senza toccare un `content://`. Tentativo, fine del flusso, byte in più, `commit` ripetuto,
 * `cancel` dopo la partenza, `done` con l'impronta, `needs_word` per un file sigillato.
 */
abstract class ChatFilesContract : ChatContractTest() {
  override val capability = AccountChatCapabilities.FILES

  private val bytes = ByteArray(1_000) { (it * 7).toByte() }

  private fun draft(cid: String, mid: String, size: Long = bytes.size.toLong()) =
    ChatFileDraft(cid, mid, ChatFileKind.FILE, "compiti.pdf", "application/pdf", size)

  private suspend fun upload(cid: String, mid: String): ChatFileUpload {
    val up = chats.prepareFile(draft(cid, mid)).ok()
    chats.write(up.ticket) { it.write(bytes) }.ok()
    return up
  }

  private fun state(ref: ChatRef): ChatFileState = scenarioValue { chats.fileStatus(listOf(ref)).ok().single().state }

  private fun <T> scenarioValue(block: suspend () -> T): T = kotlinx.coroutines.runBlocking { block() }

  @Test
  fun `F01 un file mandato coi soli flussi della facciata`() = scenario {
    ready()
    val (pid, cid) = contact()
    val m = mid()
    val up = upload(cid, m)
    assertEquals(ChatRef(cid, ChatRef.ME, m), up.ref)
    assertEquals(ChatDeliveryState.QUEUED, chats.commitFile(up.ref, up.attempt, bytes.size.toLong(), sha256(bytes)).ok())
    val status = drain().filterIsInstance<ChatItem.Status>().single()
    assertEquals(ChatDeliveryState.SENT, status.state)
    assertEquals(ChatFileState.SENT, state(up.ref))
    assertEquals(mapOf(pid to 1), scene.deliveries(m))
  }

  @Test
  fun `F02 la risposta di prepare persa - stesso tentativo, stesso biglietto`() = scenario {
    ready()
    val (_, cid) = contact()
    val m = mid()
    scene.fault(ChatWire.FILE_PREPARE, FaultPoint.AFTER_EXIT, FaultAction.LoseReply)
    val first = chats.prepareFile(draft(cid, m)).ok()
    val again = chats.prepareFile(draft(cid, m)).ok()
    assertEquals(first.attempt, again.attempt)
    assertEquals(first.ticket, again.ticket)
    assertEquals(ChatRefusal.MID_REUSED, chats.prepareFile(draft(cid, m, size = 999)).refusal())
  }

  @Test
  fun `F03 flusso interrotto o Store caduto a metà - tentativo fallito, poi uno nuovo`() = scenario {
    ready()
    val (pid, cid) = contact()
    val m = mid()
    scene.streamFault(StreamFault.INTERRUPT_WRITE)
    val first = chats.prepareFile(draft(cid, m)).ok()
    assertEquals(ChatRefusal.STREAM_BROKEN, chats.write(first.ticket) { it.write(bytes) }.refusal())
    assertEquals(ChatFileState.FAILED, state(first.ref))
    assertEquals(ChatRefusal.NOT_READY, chats.commitFile(first.ref, first.attempt, bytes.size.toLong(), sha256(bytes)).refusal())
    val second = chats.prepareFile(draft(cid, m)).ok()
    assertNotEquals(first.attempt, second.attempt)
    val broken = chats.write(second.ticket) { out ->
      out.write(bytes, 0, 100)
      scene.restartStore()
      out.write(bytes, 100, bytes.size - 100)
    }
    assertEquals(ChatRefusal.STREAM_BROKEN, broken.refusal())
    val third = upload(cid, m)
    assertEquals(ChatDeliveryState.QUEUED, chats.commitFile(third.ref, third.attempt, bytes.size.toLong(), sha256(bytes)).ok())
    drain()
    assertEquals(mapOf(pid to 1), scene.deliveries(m))
  }

  @Test
  fun `F04 byte in più del dichiarato - failed, commit not_ready`() = scenario {
    ready()
    val (_, cid) = contact()
    val up = chats.prepareFile(draft(cid, mid())).ok()
    chats.write(up.ticket) { it.write(bytes + byteArrayOf(1)) }.ok()
    assertEquals(ChatFileState.FAILED, state(up.ref))
    assertEquals(ChatRefusal.NOT_READY, chats.commitFile(up.ref, up.attempt, bytes.size.toLong(), sha256(bytes)).refusal())
  }

  @Test
  fun `F05 commit ripetuto dopo una risposta persa - stesso esito, un file solo`() = scenario {
    ready()
    val (pid, cid) = contact()
    val m = mid()
    val up = upload(cid, m)
    scene.fault(ChatWire.FILE_COMMIT, FaultPoint.AFTER_EXIT, FaultAction.Unavailable)
    assertEquals(ChatDeliveryState.QUEUED, chats.commitFile(up.ref, up.attempt, bytes.size.toLong(), sha256(bytes)).ok())
    assertEquals(ChatDeliveryState.QUEUED, chats.commitFile(up.ref, up.attempt, bytes.size.toLong(), sha256(bytes)).ok())
    drain()
    assertEquals(mapOf(pid to 1), scene.deliveries(m))
  }

  @Test
  fun `F06 annullare prima della partenza e dopo`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.serverDown(true)
    val m = mid()
    val up = upload(cid, m)
    chats.commitFile(up.ref, up.attempt, bytes.size.toLong(), sha256(bytes)).ok()
    assertEquals(ChatFileCancel.CANCELLED, chats.cancelFile(up.ref).ok())
    scene.serverDown(false)
    drain()
    assertTrue(scene.deliveries(m).isEmpty())
    val m2 = mid()
    val up2 = upload(cid, m2)
    chats.commitFile(up2.ref, up2.attempt, bytes.size.toLong(), sha256(bytes)).ok()
    drain()
    assertEquals(ChatFileCancel.TOO_LATE, chats.cancelFile(up2.ref).ok())
    assertEquals(mapOf(pid to 1), scene.deliveries(m2))
  }

  @Test
  fun `F07 ricevere - fetch fuori dalla chiamata, open, lettura col flusso, done con l'impronta`() = scenario {
    ready()
    val (pid, cid) = contact()
    val photo = ByteArray(5_000) { it.toByte() }
    scene.incomingFile(cid, pid, "gita.jpg", "image/jpeg", photo)
    val message = drain().filterIsInstance<ChatItem.Message>().single()
    val body = message.body as ChatMessageBody.File
    assertEquals(ChatFileKind.PHOTO, body.kind)
    assertEquals(photo.size.toLong(), body.size)
    assertEquals(ChatFileState.DOWNLOADING, chats.fetchFile(message.ref).ok())
    assertEquals(ChatFileState.READY, state(message.ref))
    val down = chats.openFile(message.ref).ok()
    val read = chats.read(down.ticket) { it.readBytes() }.ok()
    assertArrayEquals(photo, read)
    assertEquals(down.sha, sha256(read))
    assertEquals(ChatRefusal.NOT_READY, chats.fileDone(message.ref, sha256(byteArrayOf(1))).refusal())
    chats.fileDone(message.ref, down.sha).ok()
  }

  @Test
  fun `F08 un flusso chiuso per errore - file incompleto, un biglietto nuovo`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incomingFile(cid, pid, "nota.txt", "text/plain", "ciao".toByteArray())
    val ref = drain().filterIsInstance<ChatItem.Message>().single().ref
    chats.fetchFile(ref).ok()
    state(ref)
    scene.streamFault(StreamFault.CLOSE_READ_WITH_ERROR)
    val first = chats.openFile(ref).ok()
    assertEquals(ChatRefusal.STREAM_BROKEN, chats.read(first.ticket) { it.readBytes() }.refusal())
    assertEquals(ChatRefusal.STREAM_BROKEN, chats.read(first.ticket) { it.readBytes() }.refusal())
    val second = chats.openFile(ref).ok()
    assertEquals("ciao", chats.read(second.ticket) { String(it.readBytes()) }.ok())
  }

  @Test
  fun `F09 il file di una conversazione sigillata - needs_word senza il sigillo aperto`() = scenario {
    assumeTrue(AccountChatCapabilities.SEAL in h.capabilities)
    ready()
    val (pid, cid) = contact()
    val s = scene.sealActiveElsewhere(cid, "parola segreta")
    scene.incomingFile(cid, pid, "foto.jpg", "image/jpeg", bytes, sealedWith = s)
    val message = drain().filterIsInstance<ChatItem.Message>().single()
    assertTrue(message.body is ChatMessageBody.Sealed)
    assertEquals(ChatRefusal.NEEDS_WORD, chats.fetchFile(message.ref).refusal())
    assertEquals(ChatRefusal.NEEDS_WORD, chats.openFile(message.ref).refusal())
  }

  @Test
  fun `F10 il sì tolto durante una scrittura - flusso chiuso, i messaggi già presi partono`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.serverDown(true)
    val text = mid()
    chats.send(cid, text, ChatBody("già preso")).ok()
    val up = chats.prepareFile(draft(cid, mid())).ok()
    val r = chats.write(up.ticket) { out ->
      out.write(bytes, 0, 10)
      scene.revoke()
      out.write(bytes, 10, bytes.size - 10)
    }
    assertEquals(ChatRefusal.STREAM_BROKEN, r.refusal())
    assertEquals(ChatRefusal.NOT_GRANTED, chats.commitFile(up.ref, up.attempt, bytes.size.toLong(), sha256(bytes)).refusal())
    scene.serverDown(false)
    scene.grant()
    chats.hello().ok()
    drain()
    assertEquals(mapOf(pid to 1), scene.deliveries(text))
  }

  @Test
  fun `F11 un biglietto già usato o scaduto non apre niente`() = scenario {
    ready()
    val (_, cid) = contact()
    val up = upload(cid, mid())
    assertEquals(ChatRefusal.STREAM_BROKEN, chats.write(up.ticket) { it.write(bytes) }.refusal())
    val late = chats.prepareFile(draft(cid, mid())).ok()
    h.clock.advance(11 * 60_000L)
    assertEquals(ChatRefusal.STREAM_BROKEN, chats.write(late.ticket) { it.write(bytes) }.refusal())
  }

  @Test
  fun `F12 un file scaduto sul server - non è più disponibile`() = scenario {
    ready()
    val (pid, cid) = contact()
    scene.incomingFile(cid, pid, "vecchio.pdf", "application/pdf", bytes)
    val ref = drain().filterIsInstance<ChatItem.Message>().single().ref
    h.clock.advanceDays(31)
    assertEquals(ChatFileState.EXPIRED, chats.fetchFile(ref).ok())
    assertEquals(ChatRefusal.EXPIRED, chats.openFile(ref).refusal())
  }

  @Test
  fun `F13 lo stato dei file - al più 100 riferimenti, sconosciuto per chi non c'è`() = scenario {
    ready()
    val (pid, cid) = contact()
    assertEquals(ChatFileState.UNKNOWN, chats.fileStatus(listOf(ChatRef(cid, pid, mid()))).ok().single().state)
    assertEquals(ChatRefusal.BAD_REQUEST, chats.fileStatus((1..101).map { ChatRef(cid, pid, mid()) }).refusal())
    assertTrue(chats.fileStatus(emptyList()) is ChatResult.Ok)
  }
}
