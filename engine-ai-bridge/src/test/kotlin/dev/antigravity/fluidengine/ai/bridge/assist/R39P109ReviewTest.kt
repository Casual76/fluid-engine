@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P109ReviewTest {
  @get:Rule val dir = TemporaryFolder()

  private fun stopAtPublish(test: kotlinx.coroutines.test.TestScope): Triple<P32Kit, AiAssistImageEditRequest, AiAssistResultIndex> {
    val mem = InMemoryAiAssistResultIndex()
    var job: Job? = null
    val index = object : AiAssistResultIndex by mem {
      override fun put(record: AiAssistResultRecord) { mem.put(record); job?.cancel() }
    }
    val work = FakeWork().apply { start = false }
    val k = P32Kit(test, dir.root, work = work, index = index)
    val r = imageRequest(P32.png(16, 12), 16, 12)
    test.launch { k.client().editImage(r) }
    test.runCurrent()
    job = k.process.launch { k.part!!.runWork(P32.Gallery, r.opId) }
    test.runCurrent()
    job = null
    return Triple(k, r, mem)
  }

  @Test fun b1_lavoratoreFermatoDopoLaPubblicazione_fotoPagataSubitoVisibile() = runTest {
    val (k, r, mem) = stopAtPublish(this)
    val now = k.client().imageEditStatus(r.opId)
    advanceTimeBy(61_000); runCurrent()
    val later = k.client().imageEditStatus(r.opId)
    assertNotNull(now.result)
    assertTrue(k.wire.none { "\"type\":\"failed\"" in it })
    assertEquals(1, k.editor.calls.size)
    assertTrue(now.result!!.ref.id == mem.all().single().id && now.result!!.ref.id == later.result?.ref?.id)
  }

  @Test fun b2_annullataDopoLoStop_nonRicompare() = runTest {
    val (k, r, mem) = stopAtPublish(this)
    k.client().cancelImageEdit(r.opId)
    advanceTimeBy(61_000); runCurrent()
    val later = k.client().imageEditStatus(r.opId)
    assertNull(later.result)
    assertTrue(mem.all().isEmpty())
  }

  @Test fun e_annulloInsiemeADoneECaduta() = runTest {
    val mem = InMemoryAiAssistResultIndex()
    val stored = InMemoryAiAssistImageEditReceipts()
    val snapR = InMemoryAiAssistImageEditReceipts()
    val snapI = InMemoryAiAssistResultIndex()
    val copy = dir.newFolder()
    lateinit var k: P32Kit
    val a = dir.newFolder()
    val receipts = object : AiAssistImageEditReceipts by stored {
      override fun put(receipt: AiAssistImageEditReceipt) {
        if (receipt.state == AiAssistImageEdit.StateDone) {
          k.part!!.cancelAll()
          stored.put(receipt)
          stored.all().forEach(snapR::put); mem.all().forEach(snapI::put); a.copyRecursively(copy, overwrite = true)
        } else stored.put(receipt)
      }
    }
    k = P32Kit(this, a, receipts = receipts, index = mem)
    val r = imageRequest(P32.png(16, 12), 16, 12)
    k.client().editImage(r); runCurrent()
    assertEquals(AiAssistError.Cancelled, stored.all().single().outcome)
    k.process.cancel()
    val k2 = P32Kit(this, copy, receipts = snapR, index = snapI)
    val s = k2.client().imageEditStatus(r.opId)
    assertNull(s.result)
  }

  @Test fun f_indiceRottoUnaVolta() = runTest {
    val mem = InMemoryAiAssistResultIndex()
    var first = true
    val index = object : AiAssistResultIndex by mem {
      override fun put(record: AiAssistResultRecord) { if (first) { first = false; throw java.io.IOException() }; mem.put(record) }
    }
    val k = P32Kit(this, dir.root, index = index)
    val c = k.client()
    val r = imageRequest(P32.png(16, 12), 16, 12)
    c.editImage(r)
    val seen = ArrayList<AiAssistImageEditProgress>()
    val j = launch { c.observeImageEdit(r.opId).collect { seen += it } }
    runCurrent(); advanceTimeBy(30_000); runCurrent(); j.cancel()
    val last = seen.last()
    assertNotNull(last.result)
    assertTrue(k.wire.none { "\"type\":\"failed\"" in it })
    assertEquals(1, k.editor.calls.size)
    assertTrue(last.result!!.ref.id == mem.all().single().id)
  }

  private fun interrupted(k: P32Kit) {
    // La foto è già pubblicata, ma l'ultimo stato del lavoro vivo dice ancora interruzione.
    k.editor.script = { call ->
      val file = k.results.newFile(AiAssistResult.KindEdit).apply { writeBytes(call.image) }
      k.host.publishResult(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, call.mime, file, opId = call.opId)
      throw AiAssistException(AiAssistError(AiAssistError.Interrupted))
    }
  }

  @Test fun recuperoAncheSeIlLavoroVivoDiceInterrotto() = runTest {
    val k = P32Kit(this, dir.root)
    interrupted(k)
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    val seen = c.observeImageEdit(id).toList()
    assertEquals(1, k.methods.count { it == AiAssistImageEdit.MethodStatus })
    assertTrue(seen.last().done && seen.none { it.error != null })
    assertEquals(1, k.editor.calls.size)
  }

  @Test fun annulloUnInterrottoInMemoriaSenzaIdDelRisultato() = runTest {
    val k = P32Kit(this, dir.root)
    interrupted(k)
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    assertNotNull(k.index.all().single().opId)
    assertNull(k.receipts.all().single().resultId)
    c.cancelImageEdit(id)
    advanceTimeBy(61_000)
    assertEquals(AiAssistError.ResultGone, c.imageEditStatus(id).error?.code)
    assertTrue(k.index.all().isEmpty())
    assertTrue(k.receipts.all().single().released)
  }

  @Test fun dopoDueErroriDiIndiceUnSoloRicontrolloPrimaDiMostrareEsito() = runTest {
    val mem = InMemoryAiAssistResultIndex()
    var puts = 0
    val index = object : AiAssistResultIndex by mem {
      override fun put(record: AiAssistResultRecord) {
        if (++puts <= 2) throw java.io.IOException()
        mem.put(record)
      }
    }
    val k = P32Kit(this, dir.root, index = index)
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    val seen = c.observeImageEdit(id).toList()
    assertEquals(1, k.methods.count { it == AiAssistImageEdit.MethodStatus })
    assertTrue(seen.last().done && seen.none { it.error != null })
    assertEquals(1, k.editor.calls.size)
  }

  @Test fun annulloDurantePubblicazioneTogliePermessoIndiceEFile() = runTest {
    val mem = InMemoryAiAssistResultIndex()
    lateinit var k: P32Kit
    var file: java.io.File? = null
    val index = object : AiAssistResultIndex by mem {
      override fun put(record: AiAssistResultRecord) {
        mem.put(record)
        file = java.io.File(dir.root, "results/" + record.file)
        k.part!!.cancelAll()
      }
    }
    k = P32Kit(this, dir.root, index = index)
    k.client().editImage(imageRequest(P32.png(16, 12), 16, 12))
    runCurrent()
    assertFalse(file!!.exists())
    assertTrue(mem.all().isEmpty())
    assertEquals(0, k.results.live())
    assertEquals(k.grants, k.revokes)
    assertEquals(AiAssistError.Cancelled, k.receipts.all().single().outcome)
  }

  @Test fun lavoratoreRilanciatoRecuperaPrimaDiScrivereInterrotto() = runTest {
    val k = P32Kit(this, dir.root)
    val id = AiAssistImageEdit.newOpId()
    val key = AiAssistImageEdit.receiptKey(P32.Gallery, id)
    val file = k.results.newFile(AiAssistResult.KindEdit).apply { writeBytes(P32.png(16, 12)) }
    val result = k.host.publishResult(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit,
      AiAssistFileTypes.Png, file, opId = id)
    k.receipts.put(AiAssistImageEditReceipt(key, P32.Gallery, id, k.now(), AiAssistImageEdit.StateEditing, spent = true))
    assertEquals(AiAssistImageEditWorkResult.Failure, k.part!!.runWork(P32.Gallery, id))
    val receipt = k.receipts.get(key)!!
    assertEquals(AiAssistImageEdit.StateDone, receipt.state)
    assertTrue(receipt.resultId == result.id)
    assertTrue(k.editor.calls.isEmpty())
  }

  @Test fun statoNonDeveRinnovareUnaRicevutaAbbinataAdAltroLavoro() = runTest {
    val k = P32Kit(this, dir.root)
    val id = AiAssistImageEdit.newOpId()
    val key = AiAssistImageEdit.receiptKey(P32.Gallery, id)
    val file = k.results.newFile(AiAssistResult.KindEdit).apply { writeBytes(P32.png(16, 12)) }
    val other = k.host.publishResult(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit,
      AiAssistFileTypes.Png, file, opId = AiAssistImageEdit.newOpId())
    k.receipts.put(AiAssistImageEditReceipt(key, P32.Gallery, id, k.now(), AiAssistImageEdit.StateDone,
      spent = true, resultId = other.id))
    val grants = k.grants.size
    val status = k.client().imageEditStatus(id)
    assertEquals(AiAssistError.ResultGone, status.error?.code)
    assertNull(status.result)
    assertEquals(grants, k.grants.size)
  }

  @Test fun fallimentoPersistenteDellIndiceSiControllaUnaVoltaSola() = runTest {
    val index = object : AiAssistResultIndex by InMemoryAiAssistResultIndex() {
      override fun put(record: AiAssistResultRecord) = throw java.io.IOException()
    }
    val k = P32Kit(this, dir.root, index = index)
    val c = k.client()
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    val seen = c.observeImageEdit(id).toList()
    assertEquals(1, k.methods.count { it == AiAssistImageEdit.MethodStatus })
    assertEquals(AiAssistError.NoSpace, seen.last().error?.code)
    assertTrue(seen.last().spent)
    assertEquals(1, k.editor.calls.size)
  }
}
