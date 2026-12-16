package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.*
import java.net.URLClassLoader
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** Solo dati sintetici. Il figlio si arresta senza finally, il padre conosce solo il checkpoint sincronizzato. */
class R38P36aProcessTest {
  private fun child(folder: File, mode: String, expected: Int, vararg args: String) {
    val urls = generateSequence(javaClass.classLoader) { it.parent }.filterIsInstance<URLClassLoader>()
      .flatMap { it.urLs.asSequence() }.filter { it.protocol == "file" }.map { File(it.toURI()).absolutePath }
    val cp = (urls + System.getProperty("java.class.path").orEmpty().split(File.pathSeparator).asSequence())
      .distinct().joinToString(File.pathSeparator)
    val localRepo = File(System.getProperty("user.home"), ".m2/repository").toURI()
    val p = ProcessBuilder(File(System.getProperty("java.home"), "bin/java").path, "-Xmx512m",
      "--add-opens=java.base/java.io=ALL-UNNAMED", "--add-opens=java.base/java.lang=ALL-UNNAMED",
      "--add-opens=java.base/java.util=ALL-UNNAMED", "-Duser.language=it", "-Duser.country=IT",
      "-Djava.io.tmpdir=" + folder.absolutePath, "-Dp7.mode=$mode", "-Dp7.dir=" + folder.absolutePath,
      "-Drobolectric.dependency.repo.url=$localRepo", "-cp", cp, *args)
      .directory(folder).redirectErrorStream(true).redirectOutput(File(folder, "child.log")).start()
    try {
      assertTrue("tempo JVM", p.waitFor(50, TimeUnit.SECONDS))
      assertEquals("arresto $mode", expected, p.exitValue())
    } finally { if (p.isAlive) p.destroyForcibly() }
  }

  private fun folder() = Files.createTempDirectory(File("build").toPath(), "p7-jvm").toFile()

  @Test fun saldoAllaScadenzaPrimaRispostaFraProcessi() = saldoAllaScadenza("answer")

  @Test fun saldoAllaScadenzaPrimaPuliziaFraProcessi() = saldoAllaScadenza("sweep")

  // Un limite di tempo per ordine, con gli stessi 19 casi e una JVM distinta per ciascuno.
  private fun saldoAllaScadenza(first: String) = runTest(timeout = 120.seconds) {
    for (mode in listOf("paid", "zero", "uncertain", "veto", "crash", "revoked", "failedDenial",
      "need0", "need7", "app0", "app7", "cancel0", "cancel7", "retry", "retry7", "lostProof",
      "beforeProposal", "beforeSave", "lostRead")) {
      val root = folder()
      try {
        child(root, "$mode-$first", 54, LateAnswerChild::class.java.name)
        val r = RecoveryRig(root, this)
        DataInputStream(File(root, "late").inputStream()).use { input ->
          r.now = input.readLong()
          val expected = input.readLong()
          val attemptId = input.readUTF()
          val settlement = input.readUTF()
          if (settlement.isNotEmpty()) r.settled.add(settlement)
          val receipt = AiAssistTranscriptionReceipt("EUR", input.readLong(), input.readLong(), input.readLong(),
            input.readInt(), chunks = 2, spent = input.readBoolean(), cost = input.readUTF())
          val limits = buildMap {
            repeat(input.readInt()) {
              put(input.readUTF(), AiAssistServiceQuota(input.readLong(), input.readLong(), input.readInt()))
            }
          }
          val request = r.request.copy(onWordsQuota = "wait")
          val pending = if (attemptId.isBlank()) null else
            AiAssistTranscribeAttempt(attemptId, NotesP7, First, 0, r.parts.first(), r.paid, 11, request, true)
          val released = input.readBoolean()
          r.jobs.put(AiAssistTranscribeJob(NotesP7, First, r.now - AiAssistTranscribe.Lifetime,
            request.takeUnless { released }, r.audio.takeUnless { released }, receipt, state = input.readUTF(),
            reason = input.readUTF().ifEmpty { null }, released = released,
            parts = if (released) emptyList() else r.parts, audioReleased = true, expiresAt = expected,
            finishedAt = input.readLong().takeIf { it > 0 }, attempt = pending,
            control = AiAssistTranscribeControl(quotas = limits)))
        }
        repeat(2) { r.restart(true); r.worker.runWorker() }
        val revoked = mode == "revoked" || mode == "failedDenial"
        val returned = mode.last().isDigit()
        val reason = when {
          mode.startsWith("cancel") -> "by_app"
          returned || revoked -> "consent_revoked"
          else -> "expired"
        }
        assertEquals(reason, r.row().reason)
        if (returned) assertTrue(r.row().released && r.row().chunks.isEmpty() && r.row().attempt == null)
        if (mode == "failedDenial") {
          assertEquals(AiAssistConsentState.Denied, r.host.needConsent(NotesP7, "transcribe"))
          assertTrue(r.row().released)
          r.host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
          r.restart()
          assertNull(r.state().result)
        }
        val uncertain = mode == "uncertain" || mode == "crash" || mode == "lostProof" || mode == "lostRead" || revoked
        assertEquals(if (uncertain) 11L else 0L, r.row().receipt.uncertainMicros)
        assertEquals(if (uncertain) 11L else if (mode in setOf("paid", "retry", "beforeProposal", "beforeSave") || mode.endsWith("7")) 7L else 0L, r.row().receipt.spentMicros)
        assertEquals(0L, r.row().receipt.reservedMicros)
        assertEquals(when {
          uncertain -> "MAY_HAVE_DISPATCHED"
          mode == "veto" -> "NOT_DISPATCHED"
          else -> "RESPONSE_RECEIVED"
        }, r.settled.single())
        assertTrue(r.calls.isEmpty())
        if (!returned && !revoked && mode !in setOf("crash", "lostProof", "lostRead", "veto")) {
          val end = r.now + 900_000
          r.start(r.request.copy(jobId = Second, onWordsQuota = "wait"))
          r.steps(2)
          assertEquals(end, r.client.transcriptionStatus(Second).eligibleAt)
          r.now = end - 1
          r.restart()
          r.worker.runWorker()
          assertTrue(r.calls.isEmpty())
          r.now++
          r.worker.runWorker()
          assertEquals("done", r.client.transcriptionStatus(Second).state)
        }
      } finally { root.deleteRecursively() }
    }
  }

  @Test fun offertaFraDueJVM() {
    val root = folder()
    try {
      for (mode in listOf("offer", "read")) child(root, mode, if (mode == "offer") 43 else 0,
        "org.junit.runner.JUnitCore", R38P31bTransportTest::class.java.name)
      assertTrue(File(root, "verified").isFile)
    } finally { root.deleteRecursively() }
  }

  @Test fun rilascioRevocaEIndiceInterrottiFraScritture() = runTest {
    for (mode in listOf("release", "revoke", "cancel", "publish")) {
      val root = folder()
      try {
        child(root, mode, 44, RecoveryChild::class.java.name)
        val r = RecoveryRig(root, this)
        r.limits = AiAssistResultLimits(maxPerApp = 1)
        val record = DataInputStream(File(root, "checkpoint").inputStream()).use { input ->
          val id = input.readUTF()
          val file = input.readUTF()
          val bytes = input.readLong()
          val sha = input.readUTF()
          val created = input.readLong()
          val expires = input.readLong()
          val grant = input.readLong()
          val released = input.readBoolean()
          val state = input.readUTF()
          val resultId = input.readUTF().ifEmpty { null }
          val spent = input.readLong()
          val revoked = input.readBoolean()
          if (revoked) r.consent.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
          val chunks = if (released) emptyList() else r.parts.mapIndexed { i, part ->
            AiAssistTranscriptionChunk(i, part.startMillis, part.endMillis, "done", r.paid.service,
              r.paid.model, "none", input.readUTF())
          }
          r.jobs.put(AiAssistTranscribeJob(NotesP7, First, created, r.request.takeUnless { released },
            r.audio.takeUnless { released }, AiAssistTranscriptionReceipt("EUR", spent, chunks = 2, spent = true, cost = "paid"),
            state = state, reason = "by_app".takeIf { state == "cancelled" }, parts = if (released) emptyList() else r.parts,
            chunks = chunks, durationMillis = 120002, audioReleased = true, finishedAt = created,
            resultId = resultId, released = released))
          AiAssistResultRecord(id, NotesP7, 71, AiAssistResult.KindTranscript, "application/json", file, bytes, sha,
            AiAssistResult.ModeTtl, created, expires, grant, First, need = "transcribe")
        }
        assertTrue(File(root, record.file).exists())
        r.index.put(record)
        r.restart(preloaded = true)
        r.denied(record.id)
        assertFalse(File(root, record.file).exists())
        if (mode == "publish") {
          assertTrue(r.read(r.state()).complete)
          assertEquals(1, r.results.live())
        } else {
          assertTrue(r.row().released && r.row().chunks.isEmpty())
          assertEquals(0, r.results.live())
        }
        assertEquals(22L, r.row().receipt.spentMicros)
        assertTrue(r.calls.isEmpty())
      } finally { root.deleteRecursively() }
    }
  }

  @Test fun attesaPerPrecisioneDopoVetoFraDueJVM() = runTest {
    val root = folder()
    try {
      child(root, "precision", 55, RecoveryChild::class.java.name)
      val r = RecoveryRig(root, this)
      val old = DataInputStream(File(root, "precision").inputStream()).use { input ->
        val id = input.readUTF()
        r.now = input.readLong()
        val state = input.readUTF()
        val reason = input.readUTF()
        val preferred = input.readUTF()
        val route = input.readUTF().ifEmpty { null }
        val timing = input.readUTF()
        val control = AiAssistTranscribeControl(waitRoute = route, waitTiming = timing)
        val chunk = AiAssistTranscriptionChunk(0, 0, 60001, "done", r.paid.service, r.paid.model, "word", "uno")
        val segment = AiAssistTimedSegment(0, 1000, "uno", listOf(AiAssistTimedWord("uno", 100, 900)))
        r.jobs.put(AiAssistTranscribeJob(NotesP7, First, r.now - 60_000, r.request, r.audio,
          AiAssistTranscriptionReceipt("EUR", spentMicros = input.readLong(), chunks = 2, spent = true, cost = "paid"),
          state = state, reason = reason, parts = r.parts, chunks = listOf(chunk), segments = listOf(segment),
          audioReleased = true, preferred = preferred, control = control))
        id
      }
      r.services = listOf(r.paid.copy(model = "C"))
      repeat(2) { r.restart(true); r.steps() }
      assertTrue(r.calls.isEmpty())
      val offer = r.state()
      assertEquals("OpenRouter/C", offer.fallback)
      assertNotEquals(old, offer.decisionId)
      r.client.resumeTranscription(First, words = "other_service", decisionId = old)
      r.steps()
      assertTrue(r.calls.isEmpty())
      r.client.resumeTranscription(First, words = "other_service", decisionId = offer.decisionId)
      r.restart()
      r.worker.runWorker()
      assertEquals("C", r.calls.single().service.model)
      assertTrue(r.read(r.state()).complete)
    } finally { root.deleteRecursively() }
  }

  @Test fun quotaSenzaDataArrestoDopoIlCommitPrimaDelRisveglio() = runTest {
    val root = folder()
    try {
      child(root, "quota", 45, RecoveryChild::class.java.name)
      val r = RecoveryRig(root, this)
      val due = DataInputStream(File(root, "quota").inputStream()).use { input ->
        val route = input.readUTF()
        val check = input.readLong()
        val failures = input.readInt()
        val control = AiAssistTranscribeControl(quotas = mapOf(route to AiAssistServiceQuota(null, check, failures)),
          waitRoute = route, checkAt = input.readLong(), waitTiming = input.readUTF())
        val job = AiAssistTranscribeJob(NotesP7, First, r.now, r.request.copy(onWordsQuota = "wait"), r.audio,
          AiAssistTranscriptionReceipt("EUR", chunks = 2), state = "paused", reason = "waiting_quota", parts = r.parts,
          audioReleased = true, preferred = r.paid.key, control = control)
        r.jobs.put(job)
        check
      }
      val alarms = mutableListOf<Long>()
      val hooks = object : AiAssistTranscribeEvents by r.events {
        override fun enqueue(packageName: String, jobId: String, atMillis: Long) { alarms += atMillis }
      }
      r.results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, r.index, { 71 }, clock = { r.now })
      r.attach(hooks = hooks)
      assertTrue(due in alarms)
      assertNull(r.state().eligibleAt)
      r.worker.runWorker()
      assertTrue(r.calls.isEmpty())
      r.now = due
      r.worker.runWorker()
      assertEquals("done", r.row().state)
    } finally { root.deleteRecursively() }
  }

  @Test fun frontiereFraPrenotazioneInvioERecupero() = runTest {
    for (mode in listOf("reserved", "sent", "expired")) {
      val root = folder()
      try {
        child(root, mode, if (mode == "reserved") 41 else 42, RecoveryChild::class.java.name)
        val r = RecoveryRig(root, this)
        val job = DataInputStream(File(root, "job").inputStream()).use {
          val created = it.readLong()
          val expires = it.readLong()
          val spent = it.readLong()
          val request = r.request.copy(budget = AiAssistTranscribeBudget(onUnknownCharge = it.readUTF()))
          val a = AiAssistTranscribeAttempt(it.readUTF(), NotesP7, First, 1, r.parts[1], r.paid, it.readLong(), request, it.readBoolean())
          val c = AiAssistTranscriptionChunk(0, 0, 60001, "done", r.paid.service, r.paid.model, "none", it.readUTF())
          AiAssistTranscribeJob(NotesP7, First, created, request, r.audio,
            AiAssistTranscriptionReceipt("EUR", spent, a.reservedMicros, chunks = 2, spent = true, cost = "paid"),
            state = "transcribing", parts = r.parts, chunks = listOf(c), audioReleased = true, expiresAt = expires, attempt = a)
        }
        r.jobs.put(job)
        if (mode == "expired") r.now = job.expiresAt
        r.restart()
        r.steps(4)
        val sent = File(root, "calls").readText() + r.calls.joinToString("") { it.index.toString() }
        assertEquals("01", sent)
        assertEquals("uno", r.row().chunks.first().text)
        when (mode) {
          "reserved" -> assertEquals(listOf("NOT_DISPATCHED", "RESPONSE_RECEIVED"), r.settled)
          else -> {
            assertEquals(listOf("MAY_HAVE_DISPATCHED"), r.settled)
            assertEquals(11L, r.row().receipt.uncertainMicros)
            assertEquals(if (mode == "expired") "expired" else "uncertain_spend", r.state().reason)
          }
        }
      } finally { root.deleteRecursively() }
    }
  }
}

internal object RecoveryChild {
  @JvmStatic fun main(args: Array<String>) = runTest {
    val root = File(System.getProperty("p7.dir")!!)
    val mode = requireNotNull(System.getProperty("p7.mode"))
    val r = RecoveryRig(root, this)
    r.restart()
    if (mode == "precision") {
      r.start()
      r.answer = { AiAssistPiece("uno", listOf(AiAssistTimedSegment(0, 1000, "uno",
        listOf(AiAssistTimedWord("uno", 100, 900)))), chargedMicros = 7, timing = "word") }
      r.steps(2)
      r.services = listOf(r.paid.copy(model = "B", timing = "segment"))
      r.steps()
      val old = requireNotNull(r.state().decisionId)
      r.client.resumeTranscription(First, words = "wait", decisionId = old)
      r.now = r.row().control.checkAt!!
      r.services = listOf(r.paid)
      r.beforeDispatch = { r.services = listOf(r.paid.copy(model = "C")) }
      r.steps()
      val j = r.row()
      check(j.chunks.single().timing == "word" && j.attempt == null && j.control.checkAt == null)
      check(r.settled == listOf("RESPONSE_RECEIVED", "NOT_DISPATCHED") && r.calls.size == 1)
      FileOutputStream(File(root, "precision")).use { stream ->
        val out = DataOutputStream(stream)
        out.writeUTF(old)
        out.writeLong(r.now)
        out.writeUTF(j.state)
        out.writeUTF(j.reason!!)
        out.writeUTF(j.preferred!!)
        out.writeUTF(j.control.waitRoute.orEmpty())
        out.writeUTF(j.control.waitTiming!!)
        out.writeLong(j.receipt.spentMicros)
        out.flush()
        stream.fd.sync()
      }
      Runtime.getRuntime().halt(55)
    }
    if (mode == "quota") {
      r.after = { j ->
        if (j.reason == "waiting_quota") {
          val c = j.control
          val q = c.quotas.getValue(c.waitRoute!!)
          FileOutputStream(File(root, "quota")).use { stream ->
            val out = DataOutputStream(stream)
            out.writeUTF(requireNotNull(c.waitRoute))
            out.writeLong(q.checkAt)
            out.writeInt(q.failures)
            out.writeLong(c.checkAt!!)
            out.writeUTF(c.waitTiming!!)
            out.flush()
            stream.fd.sync()
          }
          Runtime.getRuntime().halt(45)
        }
      }
      r.start(r.request.copy(onWordsQuota = "wait"))
      r.answer = { throw AiAssistCloudFailure.refused(429) }
      r.steps(2)
      error("frontiera non raggiunta")
    }
    if (mode in setOf("release", "revoke", "cancel", "publish")) {
      fun stop(j: AiAssistTranscribeJob): Nothing {
        val record = r.index.all().single()
        FileOutputStream(File(root, "checkpoint")).use { stream ->
          val out = DataOutputStream(stream)
          out.writeUTF(record.id)
          out.writeUTF(record.file)
          out.writeLong(record.bytes)
          out.writeUTF(record.sha256)
          out.writeLong(record.createdAtMillis)
          out.writeLong(record.expiresAtMillis)
          out.writeLong(record.grantUntilMillis!!)
          out.writeBoolean(j.released)
          out.writeUTF(j.state)
          out.writeUTF(j.resultId.orEmpty())
          out.writeLong(j.receipt.spentMicros)
          out.writeBoolean(r.consent.needConsent(NotesP7, "transcribe") == AiAssistConsentState.Denied)
          j.chunks.forEach { out.writeUTF(it.text!!) }
          out.flush()
          stream.fd.sync()
        }
        Runtime.getRuntime().halt(44)
        error("arresto mancato")
      }
      r.start()
      r.steps(3)
      if (mode == "publish") r.before = { if (it.resultId != null) stop(r.row()) }
      r.state()
      r.after = { j -> if (j.released || j.state == "cancelled") stop(j) }
      when (mode) {
        "release" -> r.client.releaseTranscription(First)
        "cancel" -> r.client.cancelTranscription(First)
        "revoke" -> {
          r.consent.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
          stop(r.row())
        }
      }
      error("frontiera non raggiunta")
    }
    r.after = { j ->
      val a = j.attempt
      if (a != null && a.index == 1) {
        FileOutputStream(File(root, "job")).use { stream ->
          val out = DataOutputStream(stream)
          out.writeLong(j.createdAt)
          out.writeLong(j.expiresAt)
          out.writeLong(j.receipt.spentMicros)
          out.writeUTF(j.request!!.budget.onUnknownCharge)
          out.writeUTF(a.attemptId)
          out.writeLong(a.reservedMicros)
          out.writeBoolean(a.dispatched)
          out.writeUTF(j.chunks.first().text!!)
          out.flush()
          stream.fd.sync()
        }
        if (mode == "reserved" && !a.dispatched) Runtime.getRuntime().halt(41)
      }
    }
    r.answer = {
      FileOutputStream(File(root, "calls"), true).use { out -> out.write('0'.code + it.index); out.fd.sync() }
      if (it.index == 1) Runtime.getRuntime().halt(42)
      AiAssistPiece("uno")
    }
    r.start(r.request.copy(budget = AiAssistTranscribeBudget(onUnknownCharge = if (mode == "expired") "continue" else "stop")))
    r.steps(3)
  }
}

/** Arresto dopo il marcatore o il saldo. I soli dati variabili dello scenario vengono sincronizzati. */
internal object LateAnswerChild {
  @JvmStatic fun main(args: Array<String>) = runTest {
    val root = File(System.getProperty("p7.dir")!!)
    val (mode, first) = System.getProperty("p7.mode")!!.split("-")
    val r = RecoveryRig(root, this)
    var failRead = 0
    val readFault = mode in setOf("beforeProposal", "beforeSave", "lostRead")
    if (readFault) {
      val db = object : AiAssistTranscribeJobs by r.jobs {
        override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
          if (failRead > 0 && --failRead == 0) throw IOException("lettura prima del saldo")
          return r.jobs.get(packageName, jobId)
        }
      }
      r.results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, r.index, { 71 }, clock = { r.now })
      r.worker = AiAssistTranscriptionHost(db, r.cloud, r.temps, r.events) { r.now }
      r.host = p7Host(r.worker, r.consent, r.results)
      r.client = p7Client(r.host)
    } else if (mode == "failedDenial") {
      val old = object : AiAssistConsentStore by r.consent {
        override fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) {
          throw IOException()
        }
      }
      r.reopen(old)
    } else r.restart()
    r.start(r.request.copy(onWordsQuota = "wait"))
    r.steps()
    val deadline = r.row().expiresAt
    r.now = deadline - 100
    fun halt(): Nothing {
      val j = r.row()
      FileOutputStream(File(root, "late")).use { stream ->
        val out = DataOutputStream(stream)
        out.writeLong(r.now)
        out.writeLong(j.expiresAt)
        out.writeUTF(j.attempt?.attemptId.orEmpty())
        out.writeUTF(r.settled.singleOrNull().orEmpty())
        with(j.receipt) {
          out.writeLong(spentMicros)
          out.writeLong(reservedMicros)
          out.writeLong(uncertainMicros)
          out.writeInt(uncertainChunks)
          out.writeBoolean(spent)
          out.writeUTF(cost)
        }
        out.writeInt(j.control.quotas.size)
        for ((key, quota) in j.control.quotas) {
          out.writeUTF(key)
          out.writeLong(quota.eligibleAt!!)
          out.writeLong(quota.checkAt)
          out.writeInt(quota.failures)
        }
        out.writeBoolean(j.released)
        out.writeUTF(j.state)
        out.writeUTF(j.reason.orEmpty())
        out.writeLong(j.finishedAt ?: 0)
        out.flush()
        stream.fd.sync()
      }
      Runtime.getRuntime().halt(54)
      error("arresto non eseguito")
    }
    var rollbacks = 0
    fun rejectSettlement() {
      r.before = { if (it.attempt == null && (mode == "lostProof" || rollbacks == 0)) {
        rollbacks++
        throw IOException("rollback")
      } }
    }
    r.answer = response@{
      r.now = deadline
      if (first == "sweep") r.sweepOnAnotherThread(false)
      if (mode == "failedDenial") {
        r.before = { if (it.reason == "consent_revoked") throw IOException() }
        check(runCatching { r.host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied) }.isFailure)
        halt()
      }
      if (mode == "revoked") {
        r.host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
        check(r.row().released && r.row().attempt != null)
        halt()
      }
      if (mode.last().isDigit()) {
        val piece = AiAssistPiece("sintetico", chargedMicros = mode.takeLast(1).toLong())
        when (mode.dropLast(1)) {
          "need", "retry" -> r.host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
          "app" -> r.host.setAppConsent(NotesP7, AiAssistConsentState.Denied)
          else -> r.worker.cancelAll()
        }
        check(r.row().released && r.row().attempt != null)
        if (mode == "retry7") rejectSettlement()
        return@response piece
      }
      if (mode == "crash") halt()
      if (mode == "retry" || mode == "lostProof") rejectSettlement()
      if (readFault) failRead = if (mode == "beforeSave") 2 else 1
      if (mode == "veto") throw AiAssistNotDispatched()
      throw AiAssistCloudFailure.response(200, 429, when (mode) {
        "paid", "retry", "lostProof", "beforeProposal", "beforeSave", "lostRead" -> 7L
        "zero" -> 0L
        else -> null
      }, deadline + 900_000)
    }
    val error = runCatching { r.steps() }.exceptionOrNull()
    if (mode == "lostProof") {
      check(error is IOException && rollbacks in 1..2 && r.row().attempt != null && r.settled.isEmpty())
      halt()
    }
    when {
      readFault -> {
        check(error is IOException && failRead == 0 && r.row().attempt != null && r.settled.isEmpty())
        if (mode == "lostRead") halt()
      }
      mode.startsWith("retry") -> check(rollbacks == 1)
      else -> check(error == null)
    }
    r.worker.sweep()
    halt()
  }
}
