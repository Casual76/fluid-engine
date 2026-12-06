package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatDeliveryState
import dev.antigravity.fluidengine.account.chat.ChatFileState
import dev.antigravity.fluidengine.account.chat.ChatReceivedQuote
import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatWire
import java.io.IOException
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
  val seal = p.seals[cid]
  if (seal != null && seal.state == "active" && seal.s !in p.sealKeys) throw Refusal("needs_word")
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
    put("seed", ids.long())
  })
  return mid
}

// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
// I gruppi (capacità chat.groups) · PROVVISORI, D-75: seguono il § 3.8 della v3, che si riscrive
// ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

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
  return after(ctx, buildJsonObject { put("qr", "pampa-gruppo:${ids.id16()}") })
}

internal fun FakeChatStore.groupJoin(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  if (r.s("qr") == null && r.s("invite") == null) throw BadRequest("qr")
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

/** Ogni gesto è una proposta col nome [op] (provvisorio): il titolare la fa subito, un altro amministratore la propone. */
internal fun FakeChatStore.groupChange(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val g = group(r.sReq("cid"))
  val op = r.sReq("op")
  g.ops[op]?.let {
    exit(ctx)
    return after(ctx, buildJsonObject { put("state", it) })
  }
  if ("me" !in g.admins) throw BadRequest("non sono amministratore")
  val holderOnly = ctx.method == ChatWire.GROUP_ADMIN || ctx.method == ChatWire.GROUP_HOLDER
  if (holderOnly && g.holder != "me") throw BadRequest("solo il titolare")
  val change = when (ctx.method) {
    ChatWire.GROUP_APPROVE -> GroupChange("joined", r.a("joinIds")?.map { it.str() } ?: throw BadRequest("joinIds"), null)
    ChatWire.GROUP_REMOVE -> GroupChange("removed", r.a("pids")?.map { it.str() } ?: throw BadRequest("pids"), null)
    ChatWire.GROUP_ADMIN -> GroupChange("admin", listOf(r.sReq("pid")), if (r.b("on") ?: throw BadRequest("on")) "on" else "off")
    ChatWire.GROUP_HOLDER -> GroupChange("holder", listOf(r.sReq("pid")), null)
    else -> GroupChange("renamed", emptyList(), r.sReq("name"))
  }
  exit(ctx)
  val state = if (g.holder == "me" && g.managing) {
    applyGroupChange(g, change)
    "done"
  } else {
    g.proposals[op] = encodeChange(change)
    groupItem(g, "proposed", who = meId(), target = change.targets.firstOrNull(), name = change.extra)
    "proposed"
  }
  g.ops[op] = state
  return after(ctx, buildJsonObject { put("state", state) })
}

internal class GroupChange(val event: String, val targets: List<String>, val extra: String?)

private fun encodeChange(c: GroupChange) = "${c.event}|${c.targets.joinToString(",")}|${c.extra ?: ""}"

private fun decodeChange(s: String): GroupChange {
  val (e, t, x) = s.split("|")
  return GroupChange(e, t.split(",").filter { it.isNotEmpty() }, x.ifEmpty { null })
}

private fun FakeChatStore.applyGroupChange(g: FakeGroup, c: GroupChange) {
  g.rev++
  when (c.event) {
    "joined" -> for (j in c.targets) g.joins.remove(j)?.let { g.members[idFrom("pid", j)] = clock.now }
    "removed" -> for (pid in c.targets) dropMember(g, pid)
    "admin" -> for (pid in c.targets) if (c.extra == "on") g.admins += pid else g.admins -= pid
    "holder" -> c.targets.firstOrNull()?.let { g.holder = it; g.admins += it }
    "renamed" -> c.extra?.let { g.name = it }
  }
  people().version++
  groupItem(g, c.event, who = meId(), target = c.targets.firstOrNull(), name = c.extra)
}

/** Un membro tolto: le sue consegne in attesa si annullano e non contano più nei numeri (§ 1.6). */
internal fun FakeChatStore.dropMember(g: FakeGroup, pid: String) {
  val p = people()
  g.members.remove(pid)
  g.admins.remove(pid)
  for (send in p.sends.values) {
    if (send.cid != g.cid) continue
    val d = send.deliveries[pid] ?: continue
    if (d.phase == DeliveryPhase.PENDING || d.phase == DeliveryPhase.WAITING) {
      d.phase = DeliveryPhase.CANCELLED
      p.outbox.removeAll { it.mid == send.mid && it.to == pid }
    }
  }
}

internal fun FakeChatStore.groupLeave(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val g = group(r.sReq("cid"))
  exit(ctx)
  g.rev++
  groupItem(g, "left", who = meId(), target = meId(), name = null)
  g.meInside = false
  people().version++
  return after(ctx, JsonObject(emptyMap()))
}

internal fun FakeChatStore.groupItem(g: FakeGroup, event: String, who: String?, target: String?, name: String?) =
  enqueue(ChatWire.Kind.GROUP, g.cid, notify = false, fields = buildJsonObject {
    put("event", event)
    who?.let { put("who", it) }
    target?.let { put("target", it) }
    name?.let { put("name", it) }
    put("rev", g.rev)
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

internal fun FakeChatStore.sceneHolderDecides(cid: String, op: String, accept: Boolean) {
  val g = people().groups[cid] ?: return
  val change = g.proposals.remove(op)?.let(::decodeChange) ?: return
  if (accept) {
    applyGroupChange(g, change)
    g.ops[op] = "done"
  } else {
    g.rev++
    groupItem(g, "refused", who = null, target = change.targets.firstOrNull(), name = change.extra)
  }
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

/** La parola ripulita come nell'alpha: minuscole, niente accenti né punteggiatura, spazi singoli. */
internal fun cleanWord(word: String): String =
  Normalizer.normalize(word.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    .replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim().replace(Regex("\\s+"), " ")

internal fun sealProof(word: String, s: String) = sha256("prova|${cleanWord(word)}|$s")

private fun sealGem(word: String, s: String) = sha256("gemma|${cleanWord(word)}|$s").take(11)

/** Il descrittore opaco (§ 3.9): nel finto è solo nascosto in base64; nello Store vero è chiuso col segreto degli id. */
internal fun sealDescriptor(s: String, cid: String, proof: String) = b64("sd1|$s|$cid|$proof".toByteArray())

private fun openDescriptor(sd: String): Triple<String, String, String>? {
  val parts = unb64(sd)?.toString(Charsets.UTF_8)?.split("|") ?: return null
  if (parts.size != 4 || parts[0] != "sd1") return null
  return Triple(parts[1], parts[2], parts[3])
}

/** La forma chiusa di un contenuto sigillato, legata a sigillo, autore e `mid`. */
internal fun sealBlob(s: String, mid: String, from: String, body: JsonObject): String =
  b64(buildJsonObject { put("s", s); put("mid", mid); put("from", from); put("body", body) }.toString().toByteArray())

internal fun FakeChatStore.sealBegin(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val cid = r.sReq("cid")
  val word = r.sReq("word")
  if (conversation(cid).group) throw BadRequest("il primo giorno solo nelle chat a due")
  if (cleanWord(word).length < 3) throw BadRequest("word")
  val existing = p.seals[cid]
  val same = existing != null && existing.byMe && existing.state == "proposed" && sealProof(word, existing.s) == existing.proof
  exit(ctx)
  val seal = if (same) existing!! else {
    val s = ids.id16()
    FakeSeal(s, cid, sealProof(word, s), "proposed", byMe = true).also {
      it.gem = sealGem(word, s)
      it.sd = sealDescriptor(s, cid, it.proof)
      it.lastResend = clock.now
      p.seals[cid] = it
      p.sealKeys += s
      logSeal("proposta:$s")
    }
  }
  return after(ctx, buildJsonObject { put("s", seal.s); put("gem", seal.gem); put("sd", seal.sd) })
}

internal fun FakeChatStore.sealEnter(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val cid = r.sReq("cid")
  val s = r.sReq("s")
  val word = r.sReq("word")
  val times = mem.enterTimes.getOrPut(cid) { ArrayList() }
  times.removeAll { clock.now - it >= 3_600_000 }
  if (times.isNotEmpty() && clock.now - times.last() < 2_000) throw Refusal("rate_limited")
  if (times.size >= 10) throw Refusal("rate_limited")
  times += clock.now
  val known = p.seals[cid]?.takeIf { it.s == s }
  val proof = known?.proof ?: r.s("sd")?.let(::openDescriptor)?.takeIf { it.first == s && it.second == cid }?.third
    ?: throw Refusal("not_ready")
  val match = sealProof(word, s) == proof
  exit(ctx)
  if (match) {
    p.sealKeys += s
    val seal = known ?: FakeSeal(s, cid, proof, "active", byMe = false).also {
      it.sd = sealDescriptor(s, cid, proof)
      p.seals[cid] = it
    }
    seal.gem = sealGem(word, s)
    if (seal.state == "proposed" && !seal.byMe) {
      seal.state = "active"
      logSeal("ok:$s")
    }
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
  if (s !in p.sealKeys) throw Refusal("needs_word")
  val out = ArrayList<JsonObject>()
  var used = 2_000
  var more = false
  for (item in items) {
    val ref = item.o("ref") ?: throw BadRequest("ref")
    val inner = unb64(item.sReq("blob"))?.let { runCatching { Json.parseToJsonElement(it.toString(Charsets.UTF_8)) as JsonObject }.getOrNull() } ?: continue
    // Spostato su un altro messaggio, un altro autore o un altro sigillo, il contenuto non si apre.
    if (inner.s("s") != s || inner.s("mid") != ref.s("mid") || inner.s("from") != ref.s("from") || ref.s("cid") != cid) continue
    val opened = buildJsonObject { put("ref", ref); put("body", inner.o("body")!!) }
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
  p.seals[cid]?.let { p.sealKeys -= it.s }
  closeFilesOf(cid)
  return after(ctx, JsonObject(emptyMap()))
}

internal fun FakeChatStore.sealRemove(ctx: FakeChatStore.Ctx, r: JsonObject): JsonObject {
  val p = people()
  val cid = r.sReq("cid")
  exit(ctx)
  p.seals[cid]?.let {
    it.state = if (it.state == "proposed") "cancelled" else "removed"
    logSeal("via:${it.s}")
  }
  return after(ctx, JsonObject(emptyMap()))
}

/** Il rito non si blocca se una busta si perde: la proposta si rimanda una volta al giorno per 7 giorni. */
internal fun FakeChatStore.pumpSeals() {
  val p = disk.people ?: return
  for (seal in p.seals.values) {
    if (!seal.byMe || seal.state != "proposed") continue
    if (clock.now - seal.lastResend >= FakeChatClock.DAY) {
      seal.lastResend = clock.now
      logSeal("proposta:${seal.s}")
      if (seal.peerMatched) {
        // L'altro Store, già attivo, a ogni proposta uguale rimanda lo stesso `sigillo-ok`.
        seal.state = "active"
        sealItem(seal, "active")
      }
    }
  }
}

internal fun FakeChatStore.sealItem(seal: FakeSeal, event: String) =
  enqueue(ChatWire.Kind.SEAL, seal.cid, notify = event == "proposed", fields = buildJsonObject {
    put("event", event)
    put("s", seal.s)
    put("sd", seal.sd)
  })

internal fun FakeChatStore.scenePeerProposes(cid: String, word: String): String {
  val p = people()
  val s = ids.id16()
  val seal = FakeSeal(s, cid, sealProof(word, s), "proposed", byMe = false)
  seal.sd = sealDescriptor(s, cid, seal.proof)
  p.seals[cid] = seal
  sealItem(seal, "proposed")
  return s
}

internal fun FakeChatStore.scenePeerAccepts(cid: String, word: String, lost: Boolean) {
  val seal = people().seals[cid] ?: return
  if (!seal.byMe || sealProof(word, seal.s) != seal.proof) return
  seal.peerMatched = true
  if (!lost) {
    seal.state = "active"
    sealItem(seal, "active")
  }
}

internal fun FakeChatStore.sceneBothPropose(cid: String, myWord: String, peerWord: String): String {
  val p = people()
  val mine = ids.id16()
  val theirs = ids.id16()
  val winner = minOf(mine, theirs)
  val word = if (winner == mine) myWord else peerWord
  val seal = FakeSeal(winner, cid, sealProof(word, winner), "proposed", byMe = winner == mine)
  seal.sd = sealDescriptor(winner, cid, seal.proof)
  seal.gem = sealGem(word, winner)
  seal.lastResend = clock.now
  p.seals[cid] = seal
  if (winner == mine) p.sealKeys += mine else p.sealKeys -= mine
  val loser = FakeSeal(if (winner == mine) theirs else mine, cid, "", "cancelled", byMe = winner != mine)
  loser.sd = sealDescriptor(loser.s, cid, "")
  sealItem(loser, "cancelled")
  if (winner != mine) sealItem(seal, "proposed")
  return winner
}

internal fun FakeChatStore.sceneSealActiveElsewhere(cid: String, word: String): String {
  val p = people()
  val s = ids.id16()
  val seal = FakeSeal(s, cid, sealProof(word, s), "active", byMe = false)
  seal.sd = sealDescriptor(s, cid, seal.proof)
  p.seals[cid] = seal
  p.sealKeys -= s
  sealItem(seal, "active")
  return s
}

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
