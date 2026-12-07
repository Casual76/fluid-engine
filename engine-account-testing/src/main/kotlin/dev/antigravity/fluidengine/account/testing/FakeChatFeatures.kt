package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatDeliveryState
import dev.antigravity.fluidengine.account.chat.ChatFileState
import dev.antigravity.fluidengine.account.chat.ChatReceivedQuote
import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.SealRite
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import java.io.IOException
import java.nio.ByteBuffer
import java.text.Normalizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

// Le macchine a stati delle capacità oltre la base (M-47, punto 1): file, gruppi (provvisori), presenza, sigilli, copia
// della Chat. Senza crittografia e senza rete: solo gli stati che Mail vede, con le regole del contratto.

private const val TICKET_LIFE = 10 * 60_000L

// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
// I biglietti e i flussi (§ 3.7)
// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

internal fun FakeChatStore.newTicket(kind: TicketKind, key: String, attempt: String?, ctx: FakeChatStore.Ctx, bytes: ByteArray? = null): FakeTicket =
  FakeTicket(ids.id16(), kind, key, attempt, ctx.g, ctx.account, clock.now + TICKET_LIFE, bytes)

internal fun FakeChatStore.uriOf(t: FakeTicket) = "content://$authority/chat/${t.token}"

/** La porta dei flussi dello Store: gli stessi controlli dei metodi, e il biglietto consumato in un colpo. */
internal fun FakeChatStore.openTicket(uri: String, write: Boolean): Any = synchronized(this) {
  if (!installed || foreign) throw IOException("biglietto rifiutato")
  val token = uri.substringAfterLast('/')
  if (!uri.startsWith("content://$authority/chat/")) throw IOException("biglietto rifiutato")
  val t = mem.tickets[token] ?: throw IOException("biglietto sconosciuto")
  val wantsWrite = t.kind == TicketKind.FILE_WRITE || t.kind == TicketKind.BACKUP_WRITE
  if (t.used || t.cancelled || clock.now >= t.expires || wantsWrite != write) throw IOException("biglietto rifiutato")
  if (t.g != disk.g || t.account != disk.session?.account || !grantedNow()) throw IOException("biglietto rifiutato")
  t.used = true
  val fault = nextStreamFault
  val stream: FakeStream = if (write) {
    val interrupt = if (fault == StreamFault.INTERRUPT_WRITE) {
      nextStreamFault = null
      8
    } else null
    if (t.kind == TicketKind.FILE_WRITE) people().files[t.key]?.attempts?.get(t.attempt)?.used = true
    FakeWriteStream(this, t, interrupt)
  } else {
    val error = fault == StreamFault.CLOSE_READ_WITH_ERROR
    if (error) nextStreamFault = null
    FakeReadStream(t.bytes ?: ByteArray(0), error)
  }
  mem.openStreams += stream
  stream
}

/** La fine di un flusso in scrittura: [bytes] nullo vuol dire interrotto o chiuso dallo Store. */
internal fun FakeChatStore.finishWrite(t: FakeTicket, bytes: ByteArray?): Unit = synchronized(this) {
  val p = disk.people ?: return@synchronized
  when (t.kind) {
    TicketKind.FILE_WRITE -> {
      val f = p.files[t.key] ?: return@synchronized
      val a = f.attempts[t.attempt] ?: return@synchronized
      if (a.state != ChatFileState.WRITING) return@synchronized
      // Lo Store aspetta la fine del flusso e controlla che dopo i `size` byte non ne arrivino altri.
      if (bytes == null || bytes.size.toLong() != f.size) {
        a.state = ChatFileState.FAILED
      } else {
        a.bytes = bytes
        a.state = ChatFileState.RECEIVED
      }
    }
    TicketKind.BACKUP_WRITE -> {
      val staged = p.backupStaged[t.key] ?: return@synchronized
      if (staged.ticket != t.token) return@synchronized
      if (bytes != null && bytes.size.toLong() == staged.size && sha256(bytes) == staged.sha) staged.bytes = bytes
    }
    else -> Unit
  }
  Unit
}

/** Chiude i biglietti e i flussi dei file di una conversazione (sigillo richiuso, annullamento). */
internal fun FakeChatStore.closeFilesOf(cid: String) {
  for (t in mem.tickets.values) if (t.key.startsWith("$cid|")) t.cancelled = true
  for (s in mem.openStreams.toList()) s.closeByStore()
}

// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
// I file (capacità chat.files)
// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

private val FILE_FIELDS = setOf("cid", "mid", "kind", "name", "mime", "size", "w", "h", "dur", "wave", "thumb", "text", "re", "seal", "g")

internal fun FakeChatStore.filePrepare(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  for (k in r.keys) if (k !in FILE_FIELDS) throw Refusal("unsupported")
  val cid = r.sReq("cid")
  val mid = r.sReq("mid")
  checkMid(mid)
  if (r.sReq("kind") !in setOf("foto", "voce", "file")) throw BadRequest("kind")
  r.sReq("name")
  val mime = r.sReq("mime")
  val size = r.lReq("size")
  if (size <= 0) throw BadRequest("size")
  if (size > FakeChatStore.FILE_LIMIT) throw Refusal("too_large")
  r.s("thumb")?.let { if ((unb64(it) ?: throw BadRequest("thumb")).size > ChatWire.THUMB_MAX_BYTES) throw Refusal("too_large") }
  conversation(cid)
  r.o("re")?.sReq("from")
  sealSendCheck(cid)
  if (p.sends[mid] != null && p.files["$cid|me|$mid"] == null) throw Refusal("mid_reused")
  val hash = sha256(canonical(JsonObject(r - "g")))
  val refKey = "$cid|me|$mid"
  val existing = p.files[refKey]
  if (existing != null && existing.draftHash != hash) throw Refusal("mid_reused")
  val current = existing?.current?.let { existing.attempts[it] }
  val reuse = current != null && current.state != ChatFileState.FAILED && current.state != ChatFileState.CANCELLED &&
    (current.used || mem.tickets[current.ticket]?.let { !it.cancelled && clock.now < it.expires } == true)
  val ticket: FakeTicket
  val attempt: FakeAttempt
  if (reuse) {
    attempt = current!!
    ticket = mem.tickets[attempt.ticket] ?: FakeTicket(attempt.ticket, TicketKind.FILE_WRITE, refKey, attempt.id, ctx.g, ctx.account, 0).also { it.used = true }
  } else {
    val id = ids.id16()
    ticket = newTicket(TicketKind.FILE_WRITE, refKey, id, ctx)
    attempt = FakeAttempt(id, ticket.token)
  }
  exit(ctx)
  val file = existing ?: FakeFile(refKey, cid, ChatRef.ME, mid, outgoing = true).also {
    it.draftHash = hash
    it.size = size
    it.mime = mime
    p.files[refKey] = it
  }
  if (!reuse) {
    file.attempts[attempt.id] = attempt
    file.current = attempt.id
    file.state = ChatFileState.WRITING
    mem.tickets[ticket.token] = ticket
  }
  return after(ctx, buildJsonObject {
    putRef(cid, ChatRef.ME, mid)
    put("attempt", attempt.id)
    put("uri", uriOf(ticket))
  })
}

internal fun FakeChatStore.fileCommit(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val ref = r.o("ref") ?: throw BadRequest("ref")
  val key = "${ref.sReq("cid")}|${ref.sReq("from")}|${ref.sReq("mid")}"
  val attemptId = r.sReq("attempt")
  val size = r.lReq("size")
  val sha = r.sReq("sha256")
  val file = p.files[key]?.takeIf { it.outgoing } ?: throw Refusal("not_ready")
  val a = file.attempts[attemptId] ?: throw Refusal("not_ready")
  a.commit?.let {
    exit(ctx)
    return after(ctx, it)
  }
  val bytes = a.bytes
  if (attemptId != file.current || a.state != ChatFileState.RECEIVED || bytes == null) throw Refusal("not_ready")
  if (size != bytes.size.toLong() || sha != sha256(bytes)) throw Refusal("not_ready")
  val conv = conversation(file.cid)
  // F8.115d (punto 6) · D-99 anche qui: con un sigillo proposto o lo stato a metà `not_ready`, senza la chiave
  // `needs_word`; il file non parte in chiaro. Un `commit` già fatto risponde uguale (sopra).
  sealSendCheck(file.cid)
  exit(ctx)
  val result = buildJsonObject { put("state", ChatDeliveryState.QUEUED.wire) }
  a.commit = result
  file.sha = sha
  file.state = ChatFileState.UPLOADING
  val send = FakeSend(file.mid, file.cid, file.draftHash, clock.now, conv.group)
  send.fileRef = key
  send.stage = SendStage.QUEUED
  for (pid in conv.recipients) {
    send.deliveries[pid] = FakeDelivery(pid)
    p.outbox += FakeEnvelope(file.mid, pid)
  }
  p.sends[file.mid] = send
  // Un file sigillato fa partire il richiamo (al più una volta al giorno), come un messaggio.
  if (sealState(file.cid) is SealRite.State.Active) riteSentSealed(file.cid)
  return after(ctx, result)
}

internal fun FakeChatStore.fileCancel(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val key = refKey(r)
  val file = p.files[key]?.takeIf { it.outgoing } ?: throw Refusal("not_ready")
  val send = p.sends[file.mid]
  val departed = file.state == ChatFileState.SENT || send?.deliveries?.values?.any { it.phase == DeliveryPhase.ACCEPTED } == true
  exit(ctx)
  if (departed) return after(ctx, buildJsonObject { put("state", "too_late") })
  file.state = ChatFileState.CANCELLED
  file.attempts.values.forEach { if (it.commit == null) it.state = ChatFileState.CANCELLED }
  if (send != null) {
    send.cancelled = true
    send.emitted = ChatDeliveryState.FAILED
    p.outbox.removeAll { it.mid == file.mid }
  }
  for (t in mem.tickets.values) if (t.key == key) t.cancelled = true
  return after(ctx, buildJsonObject { put("state", "cancelled") })
}

private fun refKey(r: JsonObject): String {
  val ref = r.o("ref") ?: throw BadRequest("ref")
  return "${ref.sReq("cid")}|${ref.sReq("from")}|${ref.sReq("mid")}"
}

private fun FakeChatStore.sealedClosed(file: FakeFile): Boolean {
  val p = people()
  val s = file.sealed ?: return false
  return s !in p.sealKeys
}

internal fun FakeChatStore.fileFetch(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val file = p.files[refKey(r)] ?: run {
    exit(ctx)
    return after(ctx, buildJsonObject { put("state", ChatFileState.UNKNOWN.wire) })
  }
  if (sealedClosed(file)) throw Refusal("needs_word")
  exit(ctx)
  if (!file.outgoing) {
    when {
      clock.now >= file.exp -> file.state = ChatFileState.EXPIRED
      file.state == ChatFileState.UNKNOWN || file.state == ChatFileState.FAILED -> file.state = ChatFileState.DOWNLOADING
    }
  }
  return after(ctx, buildJsonObject { put("state", file.state.wire) })
}

internal fun FakeChatStore.fileOpen(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val key = refKey(r)
  val file = p.files[key] ?: throw Refusal("not_ready")
  if (sealedClosed(file)) throw Refusal("needs_word")
  if (!file.outgoing && clock.now >= file.exp) throw Refusal("expired")
  if (file.state != ChatFileState.READY) throw Refusal("not_ready")
  val bytes = disk.server.files[key] ?: throw Refusal("not_ready")
  val ticket = newTicket(TicketKind.FILE_READ, key, null, ctx, bytes)
  exit(ctx)
  mem.tickets[ticket.token] = ticket
  return after(ctx, buildJsonObject {
    put("uri", uriOf(ticket))
    put("size", bytes.size.toLong())
    put("mime", file.mime)
    put("sha", file.sha)
  })
}

internal fun FakeChatStore.fileDone(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val file = p.files[refKey(r)] ?: throw Refusal("not_ready")
  if (r.sReq("sha") != file.sha) throw Refusal("not_ready")
  exit(ctx)
  file.doneByMail = true
  return after(ctx, JsonObject(emptyMap()))
}

internal fun FakeChatStore.fileStatus(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val refs = r.a("refs")?.map { it.obj() } ?: throw BadRequest("refs")
  if (refs.size > ChatWire.MAX_REFS) throw BadRequest("refs")
  val out = refs.map { ref ->
    val key = "${ref.sReq("cid")}|${ref.sReq("from")}|${ref.sReq("mid")}"
    val f = p.files[key]
    val state = when {
      f == null -> ChatFileState.UNKNOWN
      f.outgoing && f.current != null && f.state == ChatFileState.WRITING -> f.attempts[f.current]!!.state
      else -> f.state
    }
    val done = when {
      f == null -> 0L
      state == ChatFileState.READY || state == ChatFileState.SENT || state == ChatFileState.RECEIVED || state == ChatFileState.QUEUED -> f.size
      else -> 0L
    }
    buildJsonObject {
      put("ref", ref)
      put("state", state.wire)
      put("done", done)
      put("total", f?.size ?: 0L)
    }
  }
  exit(ctx)
  return after(ctx, buildJsonObject { put("files", JsonArray(out)) })
}

/** I lavori dei file fuori dalla chiamata: il caricamento e lo scaricamento (con WorkManager, nello Store vero). */
internal fun FakeChatStore.pumpFiles() {
  val p = disk.people ?: return
  for (f in p.files.values) {
    if (f.outgoing && f.state == ChatFileState.UPLOADING && !disk.server.down) {
      val bytes = f.current?.let { f.attempts[it]?.bytes } ?: continue
      disk.server.files[f.refKey] = bytes
      f.state = ChatFileState.QUEUED
    }
    if (!f.outgoing && f.state == ChatFileState.DOWNLOADING) {
      f.state = when {
        clock.now >= f.exp -> ChatFileState.EXPIRED
        disk.server.down -> ChatFileState.DOWNLOADING
        disk.server.files.containsKey(f.refKey) -> ChatFileState.READY
        else -> ChatFileState.FAILED
      }
    }
  }
}

internal fun FakeChatStore.fileUploaded(refKey: String): Boolean {
  val f = disk.people?.files?.get(refKey) ?: return false
  return f.state == ChatFileState.QUEUED || f.state == ChatFileState.SENT
}

internal fun FakeChatStore.markFileSent(refKey: String) {
  disk.people?.files?.get(refKey)?.let { if (it.state == ChatFileState.QUEUED) it.state = ChatFileState.SENT }
}

/** Un file in arrivo (comando di scena): la voce `message` con l'anteprima, e il file sul server da scaricare. */
internal fun FakeChatStore.arriveFile(
  cid: String,
  from: String,
  name: String,
  mime: String,
  bytes: ByteArray,
  sealedWith: String?,
  re: ChatReceivedQuote? = null,
): String {
  val p = people()
  val mid = ids.id16()
  val key = "$cid|$from|$mid"
  disk.server.files[key] = bytes
  val file = FakeFile(key, cid, from, mid, outgoing = false)
  file.size = bytes.size.toLong()
  file.mime = mime
  file.sha = sha256(bytes)
  file.exp = clock.now + 30 * FakeChatClock.DAY
  file.sealed = sealedWith
  p.files[key] = file
  val kind = when {
    mime.startsWith("image/") -> "foto"
    mime.startsWith("audio/") -> "voce"
    else -> "file"
  }
  val fileBody = buildJsonObject {
    put("t", ChatWire.Body.FILE)
    put("k", kind)
    put("name", name)
    put("mime", mime)
    put("size", bytes.size.toLong())
    put("sha", file.sha)
    put("exp", file.exp)
    putReceivedQuote(re)
    if (kind == "foto") {
      put("w", 640)
      put("h", 480)
      put("thumb", b64(ByteArray(64) { it.toByte() }))
    }
    if (kind == "voce") {
      put("dur", 12_000)
      putJsonArray("wave") { repeat(8) { add(JsonPrimitive(it * 10)) } }
    }
  }
  val body = if (sealedWith == null) fileBody else buildJsonObject {
    put("t", ChatWire.Body.SEALED)
    put("s", sealedWith)
    put("k", "file")
    put("c", sealBlob(sealedWith, mid, from, fileBody))
  }
  queueArrive(ChatWire.Kind.MESSAGE, cid, notify = true, fields = buildJsonObject {
    put("mid", mid)
    put("from", from)
    put("body", body)
    put("seed", sealSeed(cid, from, mid))
  })
  return mid
}

// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
// I gruppi (capacità chat.groups) · § 3.8 corretto (forme fissate da F7.1g a F7.1i), M-121
// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

/** Il tetto degli amministratori, il protetto compreso (§ 1.5). */
internal const val GROUP_MAX_ADMINS = 10

/** Un gesto aspetta al più 7 giorni (`expired`, o `unknown` se la fila non si legge più). */
internal const val GROUP_ACT_DAYS = 7L

/** Un'uscita da confermare dura 7 giorni (§ 3.8 punto 9). */
internal const val GROUP_EXIT_DAYS = 7L

/** Cinque conflitti di fila: il gesto finisce `refused` con `conflict`. */
internal const val GROUP_MAX_CONFLICTS = 5

internal fun FakeChatStore.groupCreate(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val op = r.sReq("op")
  val name = r.sReq("name")
  p.groups.values.firstOrNull { it.ops[op] == "create" }?.let {
    exit(ctx)
    return after(ctx, buildJsonObject { put("cid", it.cid) })
  }
  exit(ctx)
  val cid = idFrom("gruppo", disk.session!!.persona, op)
  val g = FakeGroup(cid, name)
  g.admins += "me"
  g.ops[op] = "create"
  p.groups[cid] = g
  p.version++
  groupItem(g, "created", who = meId(), target = null, name = name)
  return after(ctx, buildJsonObject { put("cid", cid) })
}

private fun FakeChatStore.group(cid: String): FakeGroup = people().groups[cid]?.takeIf { it.meInside } ?: throw Refusal("unknown_conversation")

/** Un `pid` del filo come lo tiene il finto: il mio diventa «me». */
internal fun FakeChatStore.localPid(pid: String): String = if (pid == meId() || pid == ChatRef.ME) "me" else pid

/** Un `pid` del finto come va sul filo: «me» diventa il mio `pid`. */
internal fun FakeChatStore.wirePid(pid: String): String = if (pid == "me") meId() else pid

/** `gone` per i gruppi: visto da almeno un giorno («due giorni diversi», § 3.8 punto 10). */
internal fun FakeChatStore.goneForGroups(pid: String): Boolean =
  pid != "me" && disk.server.goneSince[pid]?.let { clock.now - it >= FakeChatClock.DAY } == true

/** Gli amministratori che contano (non `gone`). */
private fun FakeChatStore.activeAdmins(g: FakeGroup) = g.admins.filter { !goneForGroups(it) }

internal fun FakeChatStore.groupInvite(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val g = group(r.sReq("cid"))
  val pids = r.a("pids")?.map { it.str() } ?: throw BadRequest("pids")
  for (pid in pids) if (people().contacts[pid] == null) throw BadRequest("pids")
  exit(ctx)
  g.invited += pids.filter { it !in g.members }
  return after(ctx, JsonObject(emptyMap()))
}

internal fun FakeChatStore.groupQr(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  group(r.sReq("cid"))
  exit(ctx)
  val qr = "pampa-gruppo:${ids.id16()}"
  people().groupQrs += qr
  return after(ctx, buildJsonObject { put("qr", qr) })
}

internal fun FakeChatStore.groupJoin(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val qr = r.s("qr")
  val invite = r.s("invite")
  if (qr == null && invite == null) throw BadRequest("qr")
  // F8.132 · Passo 6 · Come il vero (domande 8.1 e 8.2): un QR che non si legge è `bad_request`, un invito che non c'è
  // `unknown_conversation`.
  if (qr != null && qr !in people().groupQrs) throw BadRequest("qr")
  if (qr == null && invite !in people().groupInvites) throw Refusal("unknown_conversation")
  exit(ctx)
  return after(ctx, buildJsonObject { put("state", "asked") })
}

internal fun FakeChatStore.groupPending(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val g = group(r.sReq("cid"))
  val offset = r.s("after")?.let { unb64(it)?.toString(Charsets.UTF_8)?.removePrefix("attesa|")?.toIntOrNull() ?: throw BadRequest("after") } ?: 0
  val all = g.joins.entries.toList()
  val page = all.drop(offset).take(50)
  exit(ctx)
  val next = offset + page.size
  return after(ctx, buildJsonObject {
    putJsonArray("joins") {
      for ((id, v) in page) add(buildJsonObject { put("joinId", id); put("name", v.first); put("mineral", idFrom("minerale", id)); put("at", v.second) })
    }
    put("more", next < all.size)
    if (next < all.size) put("after", b64("attesa|$next".toByteArray()))
  })
}

/** Un cambio dello stato del gruppo: l'evento della voce, i bersagli (`pid` del finto), il resto (nome, «on»/«off»). */
internal class GroupChange(val event: String, val targets: List<String?>, val extra: String?)

/**
 * I gesti di gestione (§ 1.5): **ogni amministratore** li fa da sé. Il finto controlla subito quello che sa già
 * (`not_admin`, `protected`, `too_many`, `last_admin`), poi mette il gesto nella coda della fila e risponde `pending`
 * con la voce `pending`; il gesto parte in [pumpGroups]. Lo stesso `op` col corpo uguale ridà l'esito, con un corpo
 * diverso è `bad_request`; un gesto che non cambia niente risponde subito `done`.
 */
internal fun FakeChatStore.groupChange(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val g = group(r.sReq("cid"))
  val op = r.sReq("op")
  val body = JsonObject(r - "g" - "op").toString()
  g.acts[op]?.let {
    if (it.method != ctx.method || it.body != body) throw BadRequest("op")
    exit(ctx)
    return after(ctx, buildJsonObject { put("state", if (it.state == "done") "done" else "pending") })
  }
  val change = when (ctx.method) {
    ChatWire.GROUP_APPROVE -> GroupChange("joined", r.a("joinIds")?.map { it.str() } ?: throw BadRequest("joinIds"), null)
    ChatWire.GROUP_REMOVE -> GroupChange("removed", (r.a("pids")?.map { it.str() } ?: throw BadRequest("pids")).map { localPid(it) }, null)
    ChatWire.GROUP_ADMIN -> GroupChange("admin", listOf(localPid(r.sReq("pid"))), if (r.b("on") ?: throw BadRequest("on")) "on" else "off")
    ChatWire.GROUP_PROTECT -> {
      if ("pid" !in r) throw BadRequest("pid")
      GroupChange("protected", listOf(r.s("pid")?.let { localPid(it) }), null)
    }
    else -> GroupChange("renamed", emptyList(), r.sReq("name").also { if (it.isBlank()) throw BadRequest("name") })
  }
  if ("me" !in g.admins) throw Refusal("not_admin")
  checkNow(g, change)
  exit(ctx)
  val act = FakeGroupAct(op, ctx.method, body, change, clock.now)
  g.acts[op] = act
  if (nothingToDo(g, change)) {
    act.state = "done"
    return after(ctx, buildJsonObject { put("state", "done") })
  }
  groupItem(g, "pending", who = null, target = null, name = null, op = op)
  return after(ctx, buildJsonObject { put("state", "pending") })
}

/** I «no» subito (§ 1.5): lo Store sa già chi è il protetto e quanti sono gli amministratori. */
private fun FakeChatStore.checkNow(g: FakeGroup, c: GroupChange) {
  when (c.event) {
    "removed" -> if (g.protectedPid != null && g.protectedPid in c.targets) throw Refusal("protected")
    "admin" -> {
      val pid = c.targets.single()!!
      if (pid != "me" && pid !in g.members) throw BadRequest("pid")
      if (c.extra == "on") {
        if (pid !in g.admins && g.admins.size >= GROUP_MAX_ADMINS) throw Refusal("too_many")
      } else if (pid in g.admins) {
        if (pid == g.protectedPid && pid != "me") throw Refusal("protected")
        if (activeAdmins(g).none { it != pid }) throw Refusal("last_admin")
      }
    }
    "protected" -> {
      if (g.protectedPid != "me") throw Refusal("protected")
      val to = c.targets.single()
      if (to != null && to !in g.admins) throw BadRequest("pid")
    }
  }
}

private fun FakeChatStore.nothingToDo(g: FakeGroup, c: GroupChange): Boolean = when (c.event) {
  "joined" -> c.targets.none { it in g.joins }
  "removed" -> c.targets.none { it in g.members }
  "admin" -> (c.targets.single() in g.admins) == (c.extra == "on")
  "protected" -> c.targets.single() == g.protectedPid
  else -> c.extra == g.name
}

/** Lo stato della gestione, come lo vede Mail (`managing`, § 1.5). */
internal fun FakeGroup.managingJson(): JsonObject = buildJsonObject {
  when {
    forked -> { put("state", "stopped"); put("why", "integrity") }
    !serverSeesMe && "me" in admins -> { put("state", "stopped"); put("why", "server") }
    confirm -> { put("state", "waiting"); put("why", "confirm") }
    syncSince != null -> { put("state", "waiting"); put("since", syncSince!!); put("why", "sync") }
    pausedSince != null -> { put("state", "waiting"); put("since", pausedSince!!); put("why", "admins") }
    rotation -> { put("state", "waiting"); put("why", "rotation") }
    else -> put("state", "ok")
  }
}

internal fun FakeGroup.managingOk(): Boolean = managingJson().s("state") == "ok"

/**
 * F8.132 · `writing` (Domanda 1): lo Store ha smesso di scrivere nel gruppo. `null` quando scrive. Il mio ingresso da
 * confermare prima (`join`, con chi conferma), poi lo stato da confermare (`confirm`), poi il gruppo solo da leggere.
 */
internal fun FakeChatStore.writingJson(g: FakeGroup): JsonObject? = when {
  g.readOnly -> buildJsonObject { put("state", "stopped"); put("why", "read_only") }
  g.joinConfirmBy != null -> buildJsonObject { put("state", "paused"); put("why", "join"); put("who", wirePid(g.joinConfirmBy!!)) }
  g.confirm -> buildJsonObject { put("state", "paused"); put("why", "confirm") }
  else -> null
}

/**
 * Un cambio della gestione fatto da una scena: se torna `ok`, la voce `resumed` (la gestione riparte). È una scelta
 * del finto: il contratto lega `resumed` a `paused`; qui la manda a ogni ritorno a `ok`, così Mail ha sempre un fatto.
 */
internal fun FakeChatStore.managingChange(g: FakeGroup, block: () -> Unit) {
  val wasOk = g.managingOk()
  block()
  if (!wasOk && g.managingOk()) groupItem(g, "resumed", who = null, target = null, name = null)
  people().version++
  notice(dev.antigravity.fluidengine.account.AccountProtocol.What.PEOPLE)
}

/**
 * La coda della fila (in [FakeChatStore.pump]): i gesti che aspettano partono quando il server c'è, mi vede
 * amministratore e lo stato è confermato; si ricontrollano quando partono. Poi le scadenze: 7 giorni per un gesto, 7
 * giorni per un'uscita da confermare.
 */
internal fun FakeChatStore.pumpGroups() {
  val p = disk.people ?: return
  val now = clock.now
  for (g in p.groups.values.toList()) {
    g.removedUntil?.let { until ->
      if (now >= until) {
        g.removedUntil = null
        g.definitive = true
        g.held.clear()
        g.rev++
        groupItem(g, "removed", who = null, target = meId(), name = null)
        p.version++
        notice(dev.antigravity.fluidengine.account.AccountProtocol.What.PEOPLE)
      }
    }
    if (!g.meInside) continue
    for (act in g.acts.values.toList()) {
      if (act.state != "pending") continue
      if (now - act.at >= GROUP_ACT_DAYS * FakeChatClock.DAY) {
        refuseAct(g, act, if (g.filaLost) "unknown" else "expired")
        continue
      }
      if (disk.server.down || g.filaLost || !g.managingOk()) continue
      if (g.conflicts > 0) {
        val used = minOf(g.conflicts, GROUP_MAX_CONFLICTS)
        g.conflicts -= used
        if (used >= GROUP_MAX_CONFLICTS) {
          refuseAct(g, act, "conflict")
          continue
        }
      }
      val why = recheck(g, act.change)
      if (why != null) refuseAct(g, act, why) else runAct(g, act)
    }
  }
}

/** Il ricontrollo quando il gesto parte: il gruppo, intanto, può essere cambiato. */
private fun FakeChatStore.recheck(g: FakeGroup, c: GroupChange): String? {
  if ("me" !in g.admins) return "not_admin"
  return when (c.event) {
    "removed" -> if (g.protectedPid != null && g.protectedPid in c.targets) "protected" else null
    "admin" -> {
      val pid = c.targets.single()!!
      when {
        pid != "me" && pid !in g.members -> "stale"
        c.extra == "on" && pid !in g.admins && g.admins.size >= GROUP_MAX_ADMINS -> "stale"
        c.extra == "off" && pid in g.admins && pid == g.protectedPid && pid != "me" -> "protected"
        c.extra == "off" && pid in g.admins && activeAdmins(g).none { it != pid } -> "last_admin"
        else -> null
      }
    }
    "protected" -> when {
      g.protectedPid != "me" -> "protected"
      c.targets.single()?.let { it !in g.admins } == true -> "stale"
      else -> null
    }
    else -> null
  }
}

private fun FakeChatStore.refuseAct(g: FakeGroup, act: FakeGroupAct, why: String) {
  act.state = "refused"
  act.why = why
  groupItem(g, "refused", who = null, target = null, name = null, op = act.op, why = why)
}

/** Il gesto scritto nella fila: il fatto (con `op`), poi `done`. */
private fun FakeChatStore.runAct(g: FakeGroup, act: FakeGroupAct) {
  val c = act.change
  val me = meId()
  g.rev++
  when (c.event) {
    "joined" -> for (j in c.targets.filterNotNull()) g.joins.remove(j)?.let {
      val pid = idFrom("pid", j)
      g.members[pid] = clock.now
      groupItem(g, "joined", who = me, target = pid, name = null, op = act.op)
    }
    "removed" -> for (pid in c.targets) if (pid != null && pid in g.members) {
      dropMember(g, pid)
      groupItem(g, "removed", who = me, target = pid, name = null, op = act.op)
    }
    "admin" -> {
      val pid = c.targets.single()!!
      if (c.extra == "on") g.admins += pid else g.admins -= pid
      groupItem(g, "admin", who = me, target = wirePid(pid), name = null, op = act.op)
      // Il protetto che si toglie il ruolo da sé: la protezione si spegne.
      if (c.extra == "off" && pid == g.protectedPid) {
        g.protectedPid = null
        groupItem(g, "protected", who = me, target = null, name = null, op = act.op)
      }
    }
    "protected" -> {
      g.protectedPid = c.targets.single()
      groupItem(g, "protected", who = me, target = g.protectedPid?.let { wirePid(it) }, name = null, op = act.op)
    }
    else -> {
      g.name = c.extra!!
      groupItem(g, "renamed", who = me, target = null, name = g.name, op = act.op)
    }
  }
  act.state = "done"
  groupItem(g, "done", who = null, target = null, name = null, op = act.op)
  logGroupAct(g, "${c.event}:${c.targets.joinToString("+") { it ?: "spenta" }}")
  people().version++
  notice(dev.antigravity.fluidengine.account.AccountProtocol.What.PEOPLE)
}

/** Un membro tolto: le sue consegne in attesa si annullano e non contano più nei numeri (§ 1.6). */
internal fun FakeChatStore.dropMember(g: FakeGroup, pid: String) {
  val p = people()
  g.members.remove(pid)
  g.admins.remove(pid)
  if (g.protectedPid == pid) g.protectedPid = null
  for (send in p.sends.values) {
    if (send.cid != g.cid) continue
    val d = send.deliveries[pid] ?: continue
    if (d.phase == DeliveryPhase.PENDING || d.phase == DeliveryPhase.WAITING) {
      d.phase = DeliveryPhase.CANCELLED
      p.outbox.removeAll { it.mid == send.mid && it.to == pid }
    }
  }
}

/**
 * L'uscita (§ 3.8 punti 9 e 10): da subito fuori. Se ero l'ultimo amministratore che non è `gone`, l'atto nomina il
 * successore (scelto, o il membro più vecchio che non è `gone`); se ero il protetto, la protezione passa al
 * successore scelto quando è amministratore («Nomina e passa»: un atto solo), altrimenti si spegne.
 */
internal fun FakeChatStore.groupLeave(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val g = group(r.sReq("cid"))
  val successor = r.s("successor")?.let { localPid(it) }
  if (successor != null && successor !in g.members) throw BadRequest("successor")
  exit(ctx)
  val parts = ArrayList<String>()
  if ("me" in g.admins && activeAdmins(g).none { it != "me" }) {
    val chosen = successor ?: g.members.keys.firstOrNull { !goneForGroups(it) }
    if (chosen != null) {
      g.admins += chosen
      parts += "nomina:$chosen"
    }
  }
  if (g.protectedPid == "me") {
    g.protectedPid = successor?.takeIf { it in g.admins }
    parts += "protezione:${g.protectedPid ?: "spenta"}"
  }
  parts += "esce"
  g.admins -= "me"
  g.rev++
  groupItem(g, "left", who = meId(), target = meId(), name = null)
  g.definitive = true
  logGroupAct(g, parts.joinToString(","))
  people().version++
  return after(ctx, JsonObject(emptyMap()))
}

internal fun FakeChatStore.groupItem(
  g: FakeGroup,
  event: String,
  who: String?,
  target: String?,
  name: String?,
  op: String? = null,
  why: String? = null,
  what: String? = null,
  until: Long? = null,
) = enqueue(ChatWire.Kind.GROUP, g.cid, notify = false, fields = buildJsonObject {
  put("event", event)
  who?.let { put("who", it) }
  target?.let { put("target", it) }
  name?.let { put("name", it) }
  put("rev", g.rev)
  op?.let { put("op", it) }
  why?.let { put("why", it) }
  what?.let { put("what", it) }
  until?.let { put("until", it) }
})

internal fun FakeChatStore.sceneGroupEvent(cid: String, event: String, rev: Long, who: String?, target: String?, name: String?) {
  val g = people().groups[cid] ?: return
  // Uno stato più vecchio di quello che c'è si ignora: il nome vecchio non torna, chi è uscito non rientra.
  if (rev <= g.rev || !g.meInside) return
  g.rev = rev
  if (event == "renamed" && name != null) g.name = name
  enqueue(ChatWire.Kind.GROUP, cid, notify = false, fields = buildJsonObject {
    put("event", event)
    who?.let { put("who", it) }
    target?.let { put("target", it) }
    name?.let { put("name", it) }
    put("rev", rev)
  })
}

// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
// «Sta scrivendo» e «in linea» (capacità chat.live)
// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

internal fun FakeChatStore.typing(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val cid = r.sReq("cid")
  val on = r.b("on") ?: throw BadRequest("on")
  exit(ctx)
  val attached = mem.attachedUntil > clock.now && mem.focus == cid
  // «Sta scrivendo» parte solo verso una sessione viva dell'altro che ha «scrive» acceso, al più ogni 3 secondi.
  val peerListens = mem.peers.any { (k, v) -> k.first == cid && v.first > clock.now && v.second }
  if (on && attached && p.typing && peerListens && clock.now - mem.lastScrive >= 3_000) {
    logChannel("scrive:$cid")
    mem.lastScrive = clock.now
  }
  return after(ctx, JsonObject(emptyMap()))
}

internal fun FakeChatStore.live(ctx: FakeChatStore.Ctx): JsonObject {
  val p = people()
  exit(ctx)
  val now = clock.now
  return after(ctx, buildJsonObject {
    putJsonArray("typing") {
      if (p.presence) for ((k, until) in mem.typing) if (until > now) add(buildJsonObject { put("cid", k.first); put("pid", k.second); put("until", until) })
    }
    putJsonArray("online") {
      if (p.presence) for ((k, v) in mem.peers) if (v.first > now) add(buildJsonObject { put("cid", k.first); put("pid", k.second); put("until", v.first) })
    }
  })
}

internal fun FakeChatStore.pumpLive() {
  val now = clock.now
  val before = mem.peers.size + mem.typing.size
  mem.peers.entries.removeAll { it.value.first <= now }
  mem.typing.entries.removeAll { it.value <= now }
  if (mem.peers.size + mem.typing.size != before) notice(ChatWire.What.LIVE)
}

/** Alla chiusura, alla funzione spenta, alla revoca: `fine` per la mia sessione, e niente più presenza in memoria. */
internal fun FakeChatStore.endPresence(leaseExpired: Boolean = false) {
  val p = disk.people
  val focus = mem.focus
  if (focus != null && (leaseExpired || mem.attachedUntil > clock.now) && p?.presence == true) logChannel("fine:$focus")
  mem.peers.clear()
  mem.typing.clear()
}

internal fun FakeChatStore.scenePeerOpens(cid: String, pid: String, typing: Boolean) {
  val p = people()
  // Con «in linea» spento il mio telefono non chiede e non risponde: da fuori è come se non ci fossi.
  if (!p.presence) return
  if (mem.attachedUntil > clock.now && mem.focus == cid) {
    logChannel("ci-sono:$cid")
    mem.peers[cid to pid] = (clock.now + 60_000) to typing
    notice(ChatWire.What.LIVE)
  }
}

internal fun FakeChatStore.scenePeerTyping(cid: String, pid: String) {
  if (disk.people?.presence != true) return
  val peer = mem.peers[cid to pid] ?: return
  if (peer.first <= clock.now) return
  mem.typing[cid to pid] = clock.now + 6_000
  notice(ChatWire.What.LIVE)
}

internal fun FakeChatStore.scenePeerCloses(cid: String, pid: String) {
  mem.peers.remove(cid to pid)
  mem.typing.remove(cid to pid)
  notice(ChatWire.What.LIVE)
}

// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
// Le conversazioni sigillate (capacità chat.seal) · senza Argon2id: la prova è un'impronta della parola ripulita
// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
//
// F8.115c · Gli stati del rito vengono dalla stessa macchina dello Store vero ([SealRite], `stati.md`): ogni
// conversazione tiene i fatti di ogni sigillo visto, lo stato si ricalcola da lì, le voci `seal` nascono dal confronto
// con l'ultima detta. L'altra persona e i miei altri dispositivi sono le scene; le buste che lo Store manderebbe
// finiscono in [FakeChatStore.sealLog] (`proposta:<s>`, `ok:<s>`, `via:<s>`) e, per i banchi, in [FakeChatStore.riteSent].

/** La parola ripulita come nell'alpha: minuscole, niente accenti né punteggiatura, spazi singoli. */
internal fun cleanWord(word: String): String =
  Normalizer.normalize(word.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    .replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim().replace(Regex("\\s+"), " ")

internal fun sealProof(word: String, s: String) = sha256("prova|${cleanWord(word)}|$s")

private fun sealGem(word: String, s: String) = sha256("gemma|${cleanWord(word)}|$s").take(11)

/** I tempi del rito nel finto: quelli veri sull'orologio del finto, o quelli corti di un banco. */
internal val FakeChatStore.sealTiming: SealRite.Timing get() = riteTiming

/** L'ora del rito: quella dell'orologio del finto, o quella fissata da un banco (che torna indietro fra un ramo e l'altro). */
internal val FakeChatStore.riteNow: Long get() = riteClock?.invoke() ?: clock.now

/**
 * Il descrittore opaco (§ 3.9). F8.115 · Chiuso con AES-GCM con una chiave della persona che sta sul server finto e
 * torna dopo un ripristino (nello Store vero: dal segreto degli id), legato al sigillo e alla conversazione. Mail non lo
 * legge e non lo falsifica: uno storto, fatto a mano o di un'altra conversazione non apre niente (`not_ready`). Il nonce
 * viene dal contenuto, così lo stesso scenario dà gli stessi byte a ogni corsa. F8.115c · Come quello dello Store porta
 * lo stato come un fatto (`active`, `removed`, o solo i dati: `proposed`, `ended`), la nascita della proposta e chi l'ha
 * fatta: ogni voce `seal` ha quello di adesso.
 */
internal fun FakeChatStore.sealDescriptor(rite: FakeRite, seal: FakeSeal): String {
  val f = seal.facts
  val state = SealRite.descriptorState(rite.facts(), seal.s, riteNow, sealTiming)
  val plain = listOf(seal.s, seal.cid, seal.proof, state, (f.born ?: 0L).toString(), if (f.author == SealRite.Who.ME) "me" else "peer").joinToString("|")
  val nonce = PampaCrypto.sha256("sd-nonce|$plain".toByteArray()).copyOf(12)
  val c = PampaCrypto.aesGcmSeal(sealDescriptorKey(), nonce, plain.toByteArray(), "fake-sd|${seal.s}|${seal.cid}".toByteArray())
  return b64(byteArrayOf(1) + nonce + c)
}

/** Ciò che porta un descrittore del finto: la prova, lo stato del rito, la nascita, se la proposta era mia. */
private class FakeSd(val proof: String, val state: String, val born: Long, val byMe: Boolean)

/** Il descrittore [sd] del sigillo [s] di [cid], o `null` se non è un descrittore suo. */
private fun FakeChatStore.openDescriptor(sd: String, s: String, cid: String): FakeSd? {
  val raw = unb64(sd)?.takeIf { it.size > 13 && it[0] == 1.toByte() } ?: return null
  val plain = runCatching {
    PampaCrypto.aesGcmOpen(sealDescriptorKey(), raw.copyOfRange(1, 13), raw.copyOfRange(13, raw.size), "fake-sd|$s|$cid".toByteArray())
  }.getOrNull() ?: return null
  val parts = plain.toString(Charsets.UTF_8).split("|")
  if (parts.size != 6 || parts[0] != s || parts[1] != cid) return null
  return FakeSd(parts[2], parts[3], parts[4].toLongOrNull() ?: return null, parts[5] == "me")
}

private fun FakeChatStore.sealDescriptorKey(): ByteArray =
  disk.server.sealDescriptorKeys.getOrPut(disk.session!!.persona) { PampaCrypto.sha256("sd-key|${ids.id16()}".toByteArray()) }

/**
 * Il seme dei sigilli (§ 3.9). F8.115 · Lo stesso per lo stesso messaggio a ogni consegna, come quello dello Store (che
 * lo ricava dalla chiave della conversazione, o da `seal.n` nei gruppi). Il numero casuale di prima si consuma lo stesso,
 * perché gli id che seguono restino quelli di sempre nelle prove.
 */
internal fun FakeChatStore.sealSeed(cid: String, from: String, mid: String): Long {
  ids.long()
  return ByteBuffer.wrap(PampaCrypto.sha256("seme|$cid|$from|$mid".toByteArray())).long
}

/**
 * La forma chiusa di un contenuto sigillato, legata a sigillo, autore e `mid`. F8.115b · Chiusa davvero, come nello
 * Store: AES-GCM coi tre id nei dati associati, e una chiave che nel finto viene dal nome del sigillo (Mail non la
 * conosce e non la cerca). Mail vede solo byte; un byte cambiato, un altro autore, un altro `mid` o un altro sigillo e
 * il contenuto non si apre.
 */
internal fun sealBlob(s: String, mid: String, from: String, body: JsonObject): String {
  val nonce = PampaCrypto.sha256("fake-sealed-nonce|$s|$from|$mid".toByteArray()).copyOf(12)
  val c = PampaCrypto.aesGcmSeal(sealBlobKey(s), nonce, body.toString().toByteArray(), "fake-sealed|$s|$from|$mid".toByteArray())
  return b64(byteArrayOf(1) + nonce + c)
}

/** Il corpo dentro [blob], solo per il sigillo [s], l'autore [from] e il messaggio [mid]; altrimenti `null`. */
private fun openBlob(s: String, mid: String, from: String, blob: String): JsonObject? {
  val raw = unb64(blob)?.takeIf { it.size > 13 && it[0] == 1.toByte() } ?: return null
  val plain = runCatching {
    PampaCrypto.aesGcmOpen(sealBlobKey(s), raw.copyOfRange(1, 13), raw.copyOfRange(13, raw.size), "fake-sealed|$s|$from|$mid".toByteArray())
  }.getOrNull() ?: return null
  return runCatching { Json.parseToJsonElement(plain.toString(Charsets.UTF_8)) as? JsonObject }.getOrNull()
}

private fun sealBlobKey(s: String) = PampaCrypto.sha256("fake-sealed-key|$s".toByteArray())

/** Il rito di [cid] (lo crea vuoto). */
internal fun FakePeople.rite(cid: String): FakeRite = rites.getOrPut(cid) { FakeRite(cid) }

/** Il sigillo [s] di [cid], visto qui (di adesso o di prima). */
private fun FakePeople.sealNamed(cid: String, s: String): FakeSeal? = rites[cid]?.seals?.get(s)

private fun FakePeople.cidOfSeal(s: String): String? = rites.values.firstOrNull { s in it.seals }?.cid

/** Lo stato del rito di [cid] su questo telefono, dai fatti. */
internal fun FakeChatStore.sealState(cid: String): SealRite.State {
  val rite = people().rites[cid] ?: return SealRite.State.None
  return SealRite.state(rite.facts(), riteNow, sealTiming)
}

/**
 * `chat.send` e `chat.file.send` in una conversazione col rito: con un sigillo attivo e la chiave qui il contenuto parte
 * (chiuso, nello Store vero); senza la chiave `needs_word`; con un sigillo proposto o lo stato a metà `not_ready`
 * (D-99). Mai in chiaro.
 */
internal fun FakeChatStore.sealSendCheck(cid: String) {
  when (val st = sealState(cid)) {
    is SealRite.State.Active -> if (st.s !in people().sealKeys) throw Refusal("needs_word")
    SealRite.State.None -> Unit
    else -> throw Refusal("not_ready")
  }
}

/**
 * I fatti dopo un evento ([step]) e le buste che lo Store manderebbe: nel registro, e quelle che l'altra persona
 * aspetta hanno la loro risposta (una mia proposta uguale, se l'altra ha già scritto la parola, le fa rimandare il «sì»).
 * Poi le voci per Mail dal confronto con l'ultima detta; [quiet] è una voce che non va detta (la risposta a `begin`).
 */
internal fun FakeChatStore.applySeal(rite: FakeRite, step: SealRite.Step, quiet: SealRite.Shown? = null) {
  for ((s, f) in step.seals) rite.seals[s]?.facts = f
  for (act in step.acts) {
    when (act) {
      is SealRite.Act.SendProposal -> {
        val seal = rite.seals[act.s] ?: continue
        logSeal("proposta:${act.s}")
        riteSent += RiteSent('P', act.s, seal.facts.born ?: riteNow)
        if (seal.peerMatched) {
          // L'altra persona ha già scritto la parola: a ogni proposta uguale i suoi dispositivi rimandano lo stesso «sì».
          peerOk(rite, seal, seal.peerOkAt, genuine = true)?.let { applySeal(rite, it) }
        }
      }
      is SealRite.Act.SendOk -> {
        val seal = rite.seals[act.s]
        // F8.115d · La conferma (il «sì» della mia persona sulla mia proposta) nasce adesso, con la sua ora.
        if (seal != null && seal.okAt == 0L) {
          seal.okAt = riteNow
          seal.okGenuine = true
        }
        logSeal("ok:${act.s}")
        riteSent += RiteSent('K', act.s, seal?.okAt ?: riteNow, seal?.okGenuine ?: true)
      }
      is SealRite.Act.SendVia -> {
        logSeal("via:${act.s}")
        riteSent += RiteSent('V', act.s, 0)
      }
    }
  }
  refreshSeal(rite, quiet)
}

/** Le voci `seal` per Mail: dal confronto fra la voce mostrata e lo stato di adesso. */
internal fun FakeChatStore.refreshSeal(rite: FakeRite, quiet: SealRite.Shown? = null) {
  val (shown, out) = SealRite.notices(rite.shown, rite.facts(), riteNow, sealTiming)
  rite.shown = shown
  for (n in out) {
    if (n == quiet) continue
    val seal = rite.seals[n.s] ?: continue
    sealItem(rite, seal, n.event)
  }
}

/** Un sigillo nuovo nel rito di [cid], con la prova della parola [proof]. */
private fun FakeRite.add(s: String, proof: String): FakeSeal = seals.getOrPut(s) { FakeSeal(s, cid, proof) }.also { if (it.proof.isEmpty()) it.proof = proof }

/**
 * F8.115d (N1) · Un «sì» dell'altra persona: con la chiave qui, o la prova attesa della mia proposta ([FakeSeal.verifier],
 * che resta dopo «Richiudi»), la prova si controlla ([genuine]: era vera; una falsa si butta, `null`); senza resta da
 * parte fino alla chiave. Su una mia proposta solo il «sì» controllato la fa accettata.
 */
private fun FakeChatStore.peerOk(rite: FakeRite, seal: FakeSeal, at: Long, genuine: Boolean): SealRite.Step? {
  val checkable = seal.s in people().sealKeys || seal.verifier
  if (checkable && !genuine) return null
  if (!checkable && seal.facts.author != SealRite.Who.PEER && seal.claims.size < 4) seal.claims += genuine
  return SealRite.ok(rite.facts(), seal.s, SealRite.Who.PEER, at, riteNow, sealTiming, checked = checkable)
}

/**
 * F8.115d (N3) · Una proposta dell'altra persona con lo stesso nome di una mia, quando arriva la copia vera della mia (o
 * il descrittore della mia persona): la prova diventa quella della mia, e il resto dell'altra se ne va (la chiave, il «sì»
 * tenuto, le prove da controllare). Mail riceve di nuovo la voce, col descrittore giusto.
 */
private fun FakeChatStore.takeOver(rite: FakeRite, seal: FakeSeal, proof: String) {
  seal.proof = proof
  seal.gem = ""
  seal.claims.clear()
  seal.verifier = false
  seal.okAt = 0L
  seal.okGenuine = true
  seal.peerMatched = false
  seal.peerOkAt = 0L
  people().sealKeys -= seal.s
  if (rite.shown?.s == seal.s) rite.shown = null
}

/**
 * N1 · La chiave di [seal] è appena arrivata qui: i «sì» dell'altra persona tenuti da parte si controllano; se uno era
 * vero parte la conferma ([SealRite.vouch]).
 */
private fun FakeChatStore.vouch(rite: FakeRite, seal: FakeSeal) {
  if (seal.claims.isEmpty()) return
  val ok = true in seal.claims
  seal.claims.clear()
  applySeal(rite, SealRite.vouch(rite.facts(), seal.s, ok, riteNow, sealTiming))
}

internal fun FakeChatStore.sealBegin(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val cid = r.sReq("cid")
  val word = r.sReq("word")
  if (conversation(cid).group) throw BadRequest("il primo giorno solo nelle chat a due")
  if (cleanWord(word).length < 3) throw BadRequest("word")
  val rite = p.rite(cid)
  val st = SealRite.state(rite.facts(), riteNow, sealTiming)
  // F8.115 · Sopra un sigillo attivo (o accettato a metà) il rito non ricomincia: prima si toglie.
  if (st is SealRite.State.Active || st == SealRite.State.Incomplete) throw BadRequest("un sigillo attivo")
  val existing = (st as? SealRite.State.Proposed)?.s?.let { rite.seals[it] }
  val same = existing != null && existing.facts.author == SealRite.Who.ME && sealProof(word, existing.s) == existing.proof &&
    existing.s in p.sealKeys
  exit(ctx)
  val seal = if (same) existing!! else {
    val s = riteNames?.invoke() ?: ids.id16()
    val seal = rite.add(s, sealProof(word, s))
    seal.gem = sealGem(word, s)
    seal.verifier = true
    val step = SealRite.begin(rite.facts(), s, riteNow, sealTiming)!!
    p.sealKeys += s
    // F8.115c · La risposta a `begin` fa da voce `proposed` per la mia proposta; quella di prima riceve `cancelled`.
    applySeal(rite, step, quiet = SealRite.Shown(s, SealRite.PROPOSED))
    if (step.acts.none { it is SealRite.Act.SendProposal && it.s == s }) sealItem(rite, seal, SealRite.CANCELLED)
    seal
  }
  seal.sd = sealDescriptor(rite, seal)
  return after(ctx, buildJsonObject { put("s", seal.s); put("gem", seal.gem); put("sd", seal.sd) })
}

internal fun FakeChatStore.sealEnter(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val cid = r.sReq("cid")
  val s = r.sReq("s")
  val word = r.sReq("word")
  // F8.115d (punto 8) · Una parola troppo corta è `bad_request`, come nello Store, e non consuma un tentativo.
  if (cleanWord(word).length < 3) throw BadRequest("word")
  // F8.115b · Un sigillo già visto qui (di adesso o di prima) si riapre coi suoi dati; il descrittore serve solo dove non
  // c'è. Un descrittore che non è di questo sigillo (fatto a mano, di un'altra conversazione o di un'altra persona) non
  // porta i dati del sigillo: come senza descrittore, `not_ready`. F8.115c · In quel caso il tentativo non si conta.
  // F8.115d · Il descrittore della mia persona con una mia proposta vince su una proposta dell'altra persona con lo
  // stesso nome (N3); con gli stessi dati di un sigillo noto porta i suoi fatti dopo la parola (punto 5).
  val known = p.sealNamed(cid, s)?.takeIf { it.proof.isNotEmpty() }
  val fromSd = r.s("sd")?.let { openDescriptor(it, s, cid) }
  val taken = known != null && fromSd != null && fromSd.byMe && known.facts.author == SealRite.Who.PEER
  val proof = (if (taken) fromSd?.proof else known?.proof) ?: fromSd?.proof ?: throw Refusal("not_ready")
  val times = p.sealTries.getOrPut(cid) { ArrayList() }
  times.removeAll { riteNow - it >= SealRite.HOUR_MS }
  if (times.isNotEmpty() && riteNow - times.last() < 2_000) throw Refusal("rate_limited")
  if (times.size >= 10) throw Refusal("rate_limited")
  times += riteNow
  val match = sealProof(word, s) == proof
  exit(ctx)
  if (match) {
    val rite = p.rite(cid)
    if (taken) takeOver(rite, known!!, proof)
    p.sealKeys += s
    val seal = rite.add(s, proof)
    seal.gem = sealGem(word, s)
    var restored = false
    if ((known == null || taken) && fromSd != null) {
      val author = if (fromSd.byMe) SealRite.Who.ME else SealRite.Who.PEER
      applySeal(rite, SealRite.restore(rite.facts(), s, author, fromSd.born, fromSd.state, riteNow, sealTiming))
      restored = true
    } else if (known != null && fromSd != null && fromSd.proof == known.proof && known.facts.author != null &&
      fromSd.byMe == (known.facts.author == SealRite.Who.ME)
    ) {
      // Punto 5 · I fatti veri e senza tempo del descrittore (`active`, `removed`) entrano anche su un sigillo noto.
      applySeal(rite, SealRite.restore(rite.facts(), s, known.facts.author!!, fromSd.born, fromSd.state, riteNow, sealTiming))
    }
    vouch(rite, seal)
    val step = SealRite.enter(rite.facts(), s, riteNow, sealTiming)
    if (step.acts.any { it is SealRite.Act.SendOk }) {
      seal.okAt = riteNow
      seal.okGenuine = true
    }
    applySeal(rite, step)
    if (restored) applySeal(rite, SealRite.restarted(rite.facts(), s, riteNow, sealTiming))
  }
  return after(ctx, buildJsonObject {
    put("match", match)
    if (match) put("gem", sealGem(word, s))
  })
}

internal fun FakeChatStore.sealOpen(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val cid = r.sReq("cid")
  val s = r.sReq("s")
  val items = r.a("items")?.map { it.obj() } ?: throw BadRequest("items")
  if (items.size > ChatWire.MAX_SEAL_ITEMS) throw BadRequest("items")
  if (s !in p.sealKeys || p.cidOfSeal(s) != cid) throw Refusal("needs_word")
  val out = ArrayList<JsonObject>()
  var used = 2_000
  var more = false
  for (item in items) {
    val ref = item.o("ref") ?: throw BadRequest("ref")
    val blob = item.sReq("blob")
    if (ref.s("cid") != cid) continue
    val mid = ref.s("mid") ?: continue
    val from = ref.s("from") ?: continue
    // Spostato su un altro messaggio, un altro autore o un altro sigillo, o con un byte cambiato, il contenuto non si apre.
    val body = openBlob(s, mid, from, blob) ?: continue
    // F8.115b · Il riferimento si ricostruisce coi tre id controllati, come nello Store.
    val opened = buildJsonObject {
      put("ref", buildJsonObject { put("cid", cid); put("from", from); put("mid", mid) })
      put("body", body)
    }
    val size = ChatWire.itemBytes(opened)
    if (out.isNotEmpty() && used + size > ChatWire.REPLY_LIMIT_BYTES) {
      more = true
      break
    }
    used += size
    out += opened
  }
  exit(ctx)
  return after(ctx, buildJsonObject { put("items", JsonArray(out)); put("more", more) })
}

internal fun FakeChatStore.sealForget(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val cid = r.sReq("cid")
  exit(ctx)
  // F8.115b · Tutte le chiavi dei sigilli della conversazione, anche quelli di prima riaperti per i messaggi vecchi.
  p.sealKeys.removeAll { p.cidOfSeal(it) == cid }
  closeFilesOf(cid)
  return after(ctx, JsonObject(emptyMap()))
}

internal fun FakeChatStore.sealRemove(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val cid = r.sReq("cid")
  exit(ctx)
  val rite = p.rite(cid)
  applySeal(rite, SealRite.remove(rite.facts(), riteNow, sealTiming))
  return after(ctx, JsonObject(emptyMap()))
}

/**
 * Il giro: la mia proposta una volta al giorno fino alla scadenza, l'eco dopo l'attivazione, il via dei miei gesti, e
 * le voci per lo scadere del tempo (una proposta che nessuno ha accettato scade dopo 7 giorni, mia o dell'altro).
 */
internal fun FakeChatStore.pumpSeals() {
  val p = disk.people ?: return
  for (rite in p.rites.values.toList()) applySeal(rite, SealRite.pump(rite.facts(), riteNow, sealTiming))
}

/**
 * Un messaggio dell'altra persona, o una copia di un mio, arrivato in [cid]: sigillato con [sealedWith] porta il fatto
 * «accettato» di chi l'ha scritto (e il richiamo, una volta al giorno); in chiaro, dove il rito è attivo, il richiamo
 * (una volta l'ora).
 */
internal fun FakeChatStore.riteMessage(cid: String, fromMe: Boolean, sealedWith: String?) {
  val rite = disk.people?.rites?.get(cid) ?: if (sealedWith != null) people().rite(cid) else return
  if (sealedWith == null) {
    applySeal(rite, SealRite.plain(rite.facts(), riteNow, sealTiming))
    return
  }
  rite.add(sealedWith, "")
  val who = if (fromMe) SealRite.Who.ME else SealRite.Who.PEER
  // F8.115d (N1) · Con la chiave qui il contenuto dell'altra persona si apre: è un fatto controllato.
  val checked = !fromMe && sealedWith in people().sealKeys
  applySeal(rite, SealRite.sealed(rite.facts(), sealedWith, who, riteNow, riteNow, sealTiming, checked = checked))
}

/**
 * F8.115d · Domanda 33: un messaggio in chiaro (un testo o un file) arrivato in [cid] dove qui la chat è sigillata, o
 * accettata a metà: la sua voce porta `unsealed: true`, come la segna lo Store vero ([fields] è quella della voce).
 */
internal fun FakeChatStore.arrivedUnsealed(cid: String, fields: JsonObject): Boolean {
  val p = disk.people ?: return false
  if (p.contacts.values.any { it.cid == cid && it.blocked }) return false
  val t = fields.o("body")?.s("t")
  if (t != ChatWire.Body.TEXT && t != ChatWire.Body.FILE) return false
  val st = sealState(cid)
  return st is SealRite.State.Active || st == SealRite.State.Incomplete
}

/** Un messaggio ritirato dalla casella ([FakeChatStore.pump]): il rito lo vede come lo Store vero. */
internal fun FakeChatStore.riteOnArrival(cid: String, fields: JsonObject) {
  val p = disk.people ?: return
  if (p.contacts.values.any { it.cid == cid && it.blocked }) return
  val body = fields.o("body") ?: return
  val fromMe = fields.s("from") == ChatRef.ME
  when (body.s("t")) {
    ChatWire.Body.SEALED -> body.s("s")?.let { riteMessage(cid, fromMe, it) }
    ChatWire.Body.TEXT, ChatWire.Body.FILE -> riteMessage(cid, fromMe, null)
  }
}

/**
 * Una voce `seal` per Mail. F8.115c · Col descrittore di adesso, che porta lo stato del rito come un fatto. F8.115d · Un
 * sigillo di cui qui manca la proposta (visto solo da un «sì» o da un messaggio) non ha descrittore: la sua voce
 * (`waiting`, o la fine di `waiting`) arriva senza `sd`.
 */
internal fun FakeChatStore.sealItem(rite: FakeRite, seal: FakeSeal, event: String) {
  val known = seal.proof.isNotEmpty() && seal.facts.author != null
  if (known) seal.sd = sealDescriptor(rite, seal)
  riteNotices?.invoke(seal.s, event)
  enqueue(ChatWire.Kind.SEAL, seal.cid, notify = event == SealRite.PROPOSED && seal.facts.author == SealRite.Who.PEER, fields = buildJsonObject {
    put("event", event)
    put("s", seal.s)
    if (known) put("sd", seal.sd)
  })
}

internal fun FakeChatStore.scenePeerProposes(cid: String, word: String): String {
  val rite = people().rite(cid)
  val s = ids.id16()
  // Una proposta nuova dell'altra persona nasce dopo tutto ciò che questo telefono ha già visto (a parità d'ora
  // deciderebbe il nome, e un sigillo tolto nello stesso istante la farebbe aspettare).
  val born = maxOf(riteNow, (rite.seals.values.mapNotNull { it.facts.born }.maxOrNull() ?: 0L) + 1)
  rite.add(s, sealProof(word, s))
  applySeal(rite, SealRite.proposal(rite.facts(), s, SealRite.Who.PEER, born, riteNow, sealTiming))
  return s
}

/** L'altra persona scrive la parola giusta per la mia proposta: il suo «sì» arriva, o con [lost] si perde. */
internal fun FakeChatStore.scenePeerAccepts(cid: String, word: String, lost: Boolean) {
  val rite = people().rites[cid] ?: return
  val st = SealRite.state(rite.facts(), riteNow, sealTiming) as? SealRite.State.Proposed ?: return
  val seal = rite.seals.getValue(st.s)
  if (seal.facts.author != SealRite.Who.ME || sealProof(word, seal.s) != seal.proof) return
  seal.peerMatched = true
  seal.peerOkAt = riteNow
  if (!lost) peerOk(rite, seal, riteNow, genuine = true)?.let { applySeal(rite, it) }
}

/**
 * Le due persone propongono insieme: la mia parte da qui, la sua arriva subito dopo. Resta quella col nome più piccolo
 * (§ 3.9): se è la sua, la mia riceve `cancelled` e lei `proposed`; se è la mia, la sua qui non si vede.
 */
internal fun FakeChatStore.sceneBothPropose(cid: String, myWord: String, peerWord: String): String {
  val p = people()
  val rite = p.rite(cid)
  val mine = ids.id16()
  val theirs = ids.id16()
  val seal = rite.add(mine, sealProof(myWord, mine))
  seal.gem = sealGem(myWord, mine)
  seal.verifier = true
  p.sealKeys += mine
  // Come `chat.seal.begin`: la risposta fa da voce `proposed` della mia, Mail non ne riceve un'altra.
  applySeal(rite, SealRite.begin(rite.facts(), mine, riteNow, sealTiming)!!, quiet = SealRite.Shown(mine, SealRite.PROPOSED))
  rite.add(theirs, sealProof(peerWord, theirs))
  applySeal(rite, SealRite.proposal(rite.facts(), theirs, SealRite.Who.PEER, riteNow, riteNow, sealTiming))
  val winner = minOf(mine, theirs)
  if (winner != mine) p.sealKeys -= mine
  return winner
}

/** Il sigillo è attivo su questa conversazione, ma la chiave **non** è su questo telefono: l'ho accettato da un altro mio dispositivo. */
internal fun FakeChatStore.sceneSealActiveElsewhere(cid: String, word: String): String {
  val p = people()
  val rite = p.rite(cid)
  val s = ids.id16()
  rite.add(s, sealProof(word, s))
  val f1 = SealRite.proposal(rite.facts(), s, SealRite.Who.PEER, riteNow, riteNow, sealTiming).seals
  for ((k, f) in f1) rite.seals[k]?.facts = f
  val f2 = SealRite.ok(rite.facts(), s, SealRite.Who.ME, riteNow, riteNow, sealTiming)
  rite.seals.getValue(s).okAt = riteNow
  p.sealKeys -= s
  applySeal(rite, f2)
  return s
}

// ── Per i banchi (F8.115c): il finto come uno dei quattro dispositivi ────────────────────────────────────────────────

/** Una busta del rito che il finto manderebbe: `P` proposta (con la nascita), `K` il «sì» (con la sua ora), `V` via. */
internal data class RiteSent(val kind: Char, val s: String, val at: Long, val genuine: Boolean = true)

/**
 * Una busta del rito arrivata dal banco: [kind] `P` proposta (con [word] per la prova), `K` un «sì», `M` un messaggio
 * sigillato, `V` un via, `C` un messaggio in chiaro. [fromMe]: la copia di una busta della mia persona. F8.115d ·
 * [genuine]: la prova (o il contenuto) è vera; con la chiave qui una falsa si butta, senza resta come l'altra (N1).
 */
internal fun FakeChatStore.riteArrive(cid: String, kind: Char, s: String, fromMe: Boolean, at: Long, word: String, genuine: Boolean = true) {
  val rite = people().rite(cid)
  val who = if (fromMe) SealRite.Who.ME else SealRite.Who.PEER
  if (kind == 'C') {
    applySeal(rite, SealRite.plain(rite.facts(), riteNow, sealTiming))
    return
  }
  val seal = rite.add(s, if (kind == 'P') sealProof(word, s) else "")
  val keyed = s in people().sealKeys
  // F8.115d · La prova attesa controlla solo il «sì» dell'altra persona: non un messaggio, non la copia del mio.
  // F8.115e · La copia del mio «sì» su una mia proposta si controlla anche senza la chiave, con la mia prova della proposta.
  val checkable = keyed || (kind == 'K' && (if (fromMe) seal.facts.author == SealRite.Who.ME else seal.verifier))
  if (checkable && !genuine && kind in "KM") {
    // Chi ha la chiave butta la busta falsa; le voci per lo scadere del tempo si ricalcolano come nello Store.
    refreshSeal(rite)
    return
  }
  val step = when (kind) {
    'P' -> {
      if (fromMe && seal.facts.author == SealRite.Who.PEER) takeOver(rite, seal, sealProof(word, s))
      // F8.115e · Un mio «sì» arrivato prima, con una prova che non è la mia di questa proposta: se ne va.
      val stray = fromMe && seal.facts.author == null && seal.okAt != 0L && !seal.okGenuine
      if (stray) {
        seal.okAt = 0L
        seal.okGenuine = true
      }
      SealRite.proposal(rite.facts(), s, who, at, riteNow, sealTiming, stray = stray)
    }
    'K' -> if (fromMe) {
      if (seal.okAt == 0L) {
        seal.okAt = at
        seal.okGenuine = genuine
      }
      SealRite.ok(rite.facts(), s, who, at, riteNow, sealTiming)
    } else {
      peerOk(rite, seal, at, genuine) ?: return
    }
    'M' -> SealRite.sealed(rite.facts(), s, who, at, riteNow, sealTiming, checked = keyed && !fromMe)
    'V' -> SealRite.via(rite.facts(), s, riteNow, sealTiming)
    else -> error("busta sconosciuta: $kind")
  }
  applySeal(rite, step)
}

/** Ho mandato un messaggio sigillato in [cid] (il banco lo fa partire): il richiamo, una volta al giorno. */
internal fun FakeChatStore.riteSentSealed(cid: String) {
  val rite = people().rites[cid] ?: return
  applySeal(rite, SealRite.sent(rite.facts(), riteNow, sealTiming))
}

/** I fatti del rito di [cid] su questo finto (per i banchi). */
internal fun FakeChatStore.riteFacts(cid: String): Map<String, SealRite.Facts> = people().rites[cid]?.facts().orEmpty()

/** Lo stato del rito di questo finto (fatti, voci mostrate, chiavi, tentativi), per ripartire da lì ramo per ramo. */
internal fun FakeChatStore.riteSave(): Any = synchronized(this) {
  val p = people()
  RiteSaved(
    p.rites.mapValues { (_, r) -> r.shown to r.seals.values.map { SealSaved(it.s, it.cid, it.proof, it.facts, it.gem, it.sd, it.peerMatched, it.peerOkAt, it.okAt, it.claims.toSet(), it.okGenuine, it.verifier) } },
    p.sealKeys.toSet(),
    p.sealTries.mapValues { it.value.toList() },
  )
}

/** Rimette lo stato del rito salvato con [riteSave]; `null`: un telefono nuovo, senza niente del rito. */
internal fun FakeChatStore.riteLoad(saved: Any?) {
  synchronized(this) { riteLoadLocked(saved) }
}

private fun FakeChatStore.riteLoadLocked(saved: Any?) {
  val p = people()
  p.rites.clear()
  p.sealKeys.clear()
  p.sealTries.clear()
  val s = saved as? RiteSaved ?: return
  for ((cid, v) in s.rites) {
    val r = FakeRite(cid)
    r.shown = v.first
    for (x in v.second) {
      r.seals[x.s] = FakeSeal(x.s, x.cid, x.proof).also {
        it.facts = x.facts
        it.gem = x.gem
        it.sd = x.sd
        it.peerMatched = x.peerMatched
        it.peerOkAt = x.peerOkAt
        it.okAt = x.okAt
        it.okGenuine = x.okGenuine
        it.claims += x.claims
        it.verifier = x.verifier
      }
    }
    p.rites[cid] = r
  }
  p.sealKeys += s.keys
  for ((k, v) in s.tries) p.sealTries[k] = ArrayList(v)
}

private class RiteSaved(val rites: Map<String, Pair<SealRite.Shown?, List<SealSaved>>>, val keys: Set<String>, val tries: Map<String, List<Long>>)

private class SealSaved(
  val s: String, val cid: String, val proof: String, val facts: SealRite.Facts, val gem: String, val sd: String,
  val peerMatched: Boolean, val peerOkAt: Long, val okAt: Long, val claims: Set<Boolean>, val okGenuine: Boolean,
  val verifier: Boolean,
)

// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
// La copia della Chat (capacità chat.backup): la chiude lo Store, a fotografie (§ 4.3)
// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

internal fun FakeChatStore.backupPut(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val piece = r.sReq("piece")
  val size = r.lReq("size")
  val sha = r.sReq("sha256")
  if (size < 0 || size > 5_000_000) throw Refusal("too_large")
  val existing = p.backupStaged[piece]
  val reuse = existing != null && existing.sha == sha && existing.size == size &&
    mem.tickets[existing.ticket]?.let { !it.used && !it.cancelled && clock.now < it.expires } == true
  val ticket = if (reuse) mem.tickets[existing!!.ticket]!! else newTicket(TicketKind.BACKUP_WRITE, piece, null, ctx)
  val attempt = if (reuse) existing!!.attempt else ids.id16()
  exit(ctx)
  if (!reuse) {
    p.backupStaged[piece] = FakeStagedPiece(attempt, ticket.token, size, sha)
    mem.tickets[ticket.token] = ticket
  }
  return after(ctx, buildJsonObject { put("attempt", attempt); put("uri", uriOf(ticket)) })
}

internal fun FakeChatStore.backupCommit(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val server = disk.server
  val index = r.o("index") ?: throw BadRequest("index")
  val base = r.s("base")
  val memo = sha256("${canonical(index)}|$base")
  server.commits[memo]?.let {
    exit(ctx)
    return after(ctx, buildJsonObject { put("snapshot", it) })
  }
  val latest = server.snapshots.lastOrNull()
  // Due dispositivi non si pestano i piedi, e un telefono che non ha ancora deciso il ripristino non pubblica.
  if (base != latest?.name) throw Refusal("stale_base")
  val pieces = index.a("pieces")?.map { it.obj() } ?: throw BadRequest("pieces")
  val tombstones = index.a("tombstones")?.map { it.str() }.orEmpty()
  val bytes = LinkedHashMap<String, ByteArray>()
  val shas = LinkedHashMap<String, String>()
  for (piece in pieces) {
    val name = piece.sReq("name")
    val sha = piece.sReq("sha256")
    val staged = p.backupStaged[name]?.takeIf { it.sha == sha }?.bytes
    val inherited = latest?.takeIf { it.shas[name] == sha }?.pieces?.get(name)
    bytes[name] = staged ?: inherited ?: throw Refusal("not_ready")
    shas[name] = sha
  }
  // Una fotografia nuova eredita tutti i pezzi vivi della base: si toglie solo con una lapide.
  if (latest != null) for (name in latest.shas.keys) if (name !in shas && name !in tombstones) throw BadRequest("manca il pezzo $name della base")
  exit(ctx)
  val name = "foto-${server.snapshots.size + 1}-${ids.id16().take(6)}"
  server.snapshots += FakeSnapshot(name, clock.now, base, index, bytes, shas)
  while (server.snapshots.size > 3) server.snapshots.removeAt(0)
  server.commits[memo] = name
  for (n in shas.keys) p.backupStaged.remove(n)
  return after(ctx, buildJsonObject { put("snapshot", name) })
}

internal fun FakeChatStore.backupList(ctx: FakeChatStore.Ctx): JsonObject {
  exit(ctx)
  return after(ctx, buildJsonObject {
    putJsonArray("snapshots") {
      for (s in disk.server.snapshots) add(buildJsonObject { put("name", s.name); put("at", s.at); s.base?.let { put("base", it) } })
    }
  })
}

internal fun FakeChatStore.backupGet(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val snapshot = disk.server.snapshots.firstOrNull { it.name == r.sReq("snapshot") } ?: throw Refusal("not_ready")
  val piece = r.s("piece")
  val bytes = if (piece == null) snapshot.index.toString().toByteArray() else snapshot.pieces[piece] ?: throw Refusal("not_ready")
  val ticket = newTicket(TicketKind.BACKUP_READ, "${snapshot.name}|${piece ?: "indice"}", null, ctx, bytes)
  exit(ctx)
  mem.tickets[ticket.token] = ticket
  return after(ctx, buildJsonObject { put("uri", uriOf(ticket)) })
}

/** Il testo dell'esempio `ref` in una risposta, scritto come oggetto. */
internal fun refObject(ref: ChatRef) = buildJsonObject { put("cid", ref.cid); put("from", ref.from); put("mid", ref.mid) }
