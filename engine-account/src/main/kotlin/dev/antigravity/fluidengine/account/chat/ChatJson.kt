package dev.antigravity.fluidengine.account.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * M-47 · La codifica JSON del contratto `chat.*` dal lato di Mail (§ 1.5, § 1.6): le richieste che la facciata scrive e
 * le risposte e le voci che legge. Si legge con le regole di § 1.3: **un campo sconosciuto si ignora**, un campo che
 * manca o ha la forma sbagliata fa della risposta una [ChatRefusal.MALFORMED] (della voce, una
 * [ChatItem.Unrecognized]). Lo Store ha la sua codifica (il finto e, al passo 2, il gestore vero): le due si provano
 * contro gli stessi esempi e gli stessi schemi chiusi di `engine-account-testing`.
 */
object ChatJson {

  /** Una forma che la facciata non capisce: diventa [ChatRefusal.MALFORMED], mai un crash. */
  class Malformed(message: String) : Exception(message)

  // ── Le voci della coda ─────────────────────────────────────────────────────────────────────────────────────────

  /** Una voce di `chat.pull`. Mai un'eccezione: una forma storta o un `kind` nuovo è [ChatItem.Unrecognized]. */
  fun item(o: JsonObject): ChatItem {
    val seq = o.longOrNull("seq") ?: -1L
    val cid = o.strOrNull("cid")
    val at = o.longOrNull("at") ?: 0L
    val notify = o.boolOrNull("notify") ?: false
    val kind = o.strOrNull("kind") ?: ""
    return try {
      when (kind) {
        ChatWire.Kind.MESSAGE -> ChatItem.Message(
          seq, o.str("cid"), o.long("at"), notify, o.str("mid"), o.str("from"), body(o.obj("body")), o.longOrNull("seed"),
          unsealed = o.boolOrNull("unsealed") == true,
        )
        ChatWire.Kind.STATUS -> ChatItem.Status(
          seq, o.str("cid"), at, notify, o.str("mid"),
          ChatDeliveryState.of(o.strOrNull("state")) ?: throw Malformed("state"),
          o.strOrNull("reason"), o.longOrNull("until"),
          o.objOrNull("to")?.let { ChatDeliveryCount(it.int("total"), it.int("accepted"), it.int("waiting"), it.int("failed")) },
        )
        ChatWire.Kind.RECEIPT -> ChatItem.Receipt(seq, o.str("cid"), at, notify, o.str("by"), o.arr("mids").map { it.asStr() })
        ChatWire.Kind.READ -> ChatItem.Read(seq, o.str("cid"), at, notify, o.arr("refs").map { ref(it.asObj()) })
        ChatWire.Kind.GROUP -> ChatItem.Group(
          seq, o.str("cid"), at, notify, o.str("event"), o.strOrNull("who"), o.strOrNull("target"), o.strOrNull("name"), o.longOrNull("rev"),
          o.strOrNull("op"), o.strOrNull("why"), o.strOrNull("what"), o.longOrNull("until"),
        )
        ChatWire.Kind.SEAL -> o.str("event").let { event ->
          // F8.115d · Solo la voce `waiting` può arrivare senza `s` (lo Store non lo conosce ancora).
          val s = o.strOrNull("s") ?: if (event == ChatWire.SealEvent.WAITING) "" else throw Malformed("s")
          ChatItem.Seal(seq, o.str("cid"), at, notify, event, s, o.strOrNull("sd"))
        }
        ChatWire.Kind.NOTICE -> ChatItem.Notice(seq, o.str("cid"), at, notify, o.str("what"))
        ChatWire.Kind.GAP -> ChatItem.Gap(
          seq, cid, at, notify, o.arr("causes").map { it.asStr() },
          o.longOrNull("fromSeq"), o.longOrNull("toSeq"), o.longOrNull("from"), o.longOrNull("to"),
          o.arrOrNull("cids")?.map { it.asStr() }.orEmpty(), o.intOrNull("lost"),
        )
        ChatWire.Kind.UNKNOWN -> ChatItem.Unknown(seq, cid, at, notify, o.boolOrNull("visible") ?: true, o.strOrNull("minStore"), o.strOrNull("minMail"))
        else -> ChatItem.Unrecognized(seq, cid, at, notify, kind, o)
      }.also { if (seq < 0) throw Malformed("seq") }
    } catch (_: Malformed) {
      ChatItem.Unrecognized(seq, cid, at, notify, kind, o)
    } catch (_: IllegalArgumentException) {
      ChatItem.Unrecognized(seq, cid, at, notify, kind, o)
    }
  }

  /** Il corpo di un messaggio per Mail (la colonna «Mail riceve» di § 1.6), dal campo `t`. */
  fun body(o: JsonObject): ChatMessageBody = when (o.str("t")) {
    ChatWire.Body.TEXT -> ChatMessageBody.Text(o.str("text"), o.objOrNull("re")?.let(::quote), o.objOrNull("seal")?.str("k"))
    ChatWire.Body.FILE -> ChatMessageBody.File(
      kind = ChatFileKind.of(o.strOrNull("k")) ?: throw Malformed("k"),
      name = o.str("name"),
      mime = o.str("mime"),
      size = o.long("size"),
      sha = o.str("sha"),
      exp = o.longOrNull("exp"),
      width = o.intOrNull("w"),
      height = o.intOrNull("h"),
      thumb = o.strOrNull("thumb"),
      durationMs = o.longOrNull("dur"),
      wave = o.arrOrNull("wave")?.map { (it as? JsonPrimitive)?.intOrNull ?: throw Malformed("wave") },
      text = o.strOrNull("text"),
      re = o.objOrNull("re")?.let(::quote),
      seal = o.objOrNull("seal")?.str("k"),
    )
    ChatWire.Body.SEALED -> ChatMessageBody.Sealed(o.str("s"), o.str("k"), o.str("c"))
    ChatWire.Body.SHARE, ChatWire.Body.SHARE_REPLY ->
      ChatMessageBody.Share(o.str("t") == ChatWire.Body.SHARE_REPLY, o.str("app"), o.str("label"), o.str("link"))
    ChatWire.Body.GROUP_INVITE -> ChatMessageBody.GroupInvite(o.str("name"), o.str("by"), o.str("invite"))
    else -> throw Malformed("t")
  }

  fun ref(o: JsonObject): ChatRef = ChatRef(o.str("cid"), o.str("from"), o.str("mid"))

  fun refJson(r: ChatRef): JsonObject = buildJsonObject {
    put("cid", r.cid)
    put("from", r.from)
    put("mid", r.mid)
  }

  private fun quote(o: JsonObject): ChatReceivedQuote {
    val mid = o.str("mid")
    return if ("from" in o) ChatQuote(mid, o.str("from")) else ChatReceivedQuote.WithoutAuthor(mid)
  }

  private fun quoteJson(q: ChatQuote): JsonObject = buildJsonObject {
    put("mid", q.mid)
    put("from", q.from)
  }

  // ── Le risposte ────────────────────────────────────────────────────────────────────────────────────────────────

  fun hello(o: JsonObject): ChatHello {
    val grant = o.obj("grant")
    return ChatHello(
      signedIn = o.bool("signedIn"),
      wipes = o.arr("wipes").map { w -> w.asObj().let { ChatWipe(it.str("id"), it.str("account"), it.long("at")) } },
      grant = ChatGrant(ChatGrantState.of(grant.strOrNull("state")) ?: throw Malformed("grant.state"), grant.strOrNull("g")),
      account = o.objOrNull("account")?.str("id"),
      persona = o.strOrNull("persona"),
      me = o.objOrNull("me")?.let { ChatMe(it.str("pid"), it.str("name"), it.strOrNull("mineral")) },
      contract = o.objOrNull("contract")?.let(::range),
      types = o.objOrNull("types")?.let(::range),
      limits = o.objOrNull("limits")?.let {
        ChatLimits(it.int("textChars"), it.int("textBytes"), it.long("fileBytes"), it.int("thumbBytes"), it.int("groupMembers"), it.int("replyBytes"), it.int("pageItems"))
      },
      push = o.objOrNull("push")?.let { ChatPush(ChatPushState.of(it.strOrNull("state")) ?: throw Malformed("push.state"), it.strOrNull("why")) },
      storeAlerts = o.strOrNull("storeAlerts")?.let(::onOff),
      queue = o.objOrNull("queue")?.let { ChatQueueInfo(it.str("id"), it.int("pending"), it.longOrNull("oldestAt")) },
      otherDevices = o.intOrNull("otherDevices"),
      capabilities = capabilities(o),
    )
  }

  fun settings(o: JsonObject): ChatSettings = ChatSettings(
    receipts = o.bool("receipts"),
    typing = o.bool("typing"),
    presence = o.bool("presence"),
    quiet = o.arr("quiet").map { it.asStr() }.toSet(),
    mailAlerts = o.strOrNull("mailAlerts")?.let(::onOff),
  )

  fun contacts(o: JsonObject): ChatContactsPage {
    val notModified = o.boolOrNull("notModified") == true
    return ChatContactsPage(
      version = o.long("version"),
      notModified = notModified,
      people = if (notModified) emptyList() else o.arr("people").map { p ->
        p.asObj().let {
          ChatPerson(it.str("pid"), it.str("name"), it.str("initials"), it.strOrNull("mineral"), it.bool("verified"), it.strOrNull("how"), it.strOrNull("notice"), it.bool("blockedByMe"), it.bool("sealed"))
        }
      },
      groups = if (notModified) emptyList() else o.arr("groups").map { g ->
        g.asObj().let {
          ChatGroup(
            it.str("cid"), it.str("name"), it.arr("admins").map { a -> a.asStr() },
            it.arr("members").map { m -> m.asObj().let { x -> ChatMember(x.str("pid"), x.str("name"), x.strOrNull("mineral"), x.long("since"), x.boolOrNull("gone") == true) } },
            it.long("rev"), it.bool("iAdmin"), managing(it.obj("managing")), it.strOrNull("protected"),
            it.objOrNull("removed")?.long("until"),
            it.objOrNull("writing")?.let(::writing),
          )
        }
      },
      requests = if (notModified) 0 else o.obj("requests").int("count"),
      after = if (o.boolOrNull("more") == true) o.str("after") else null,
    )
  }

  /** `managing` di un gruppo: lo stato è chiuso; un `why` che la facciata non conosce è [ChatManagingWhy.OTHER]. */
  fun managing(o: JsonObject): ChatManaging = ChatManaging(
    ChatManagingState.of(o.strOrNull("state")) ?: throw Malformed("managing.state"),
    o.longOrNull("since"),
    o.strOrNull("why")?.let(ChatManagingWhy::of),
  )

  /** F8.132 · `writing` di un gruppo (Domanda 1): uno stato che la facciata non conosce è [ChatWritingState.OTHER]. */
  fun writing(o: JsonObject): ChatWriting = ChatWriting(
    ChatWritingState.of(o.strOrNull("state")),
    o.strOrNull("why") ?: throw Malformed("writing.why"),
    o.strOrNull("who"),
    o.longOrNull("since"),
  )

  fun page(o: JsonObject): ChatPage = ChatPage(o.str("queue"), o.arr("items").map { item(it.asObj()) }, o.boolOrNull("more") == true)

  fun ack(o: JsonObject): ChatAck = ChatAck(o.int("left"), o.arr("alerts").map { a -> a.asObj().let { ChatRing(it.long("seq"), it.bool("ring")) } })

  fun sendResult(o: JsonObject): ChatSendResult =
    ChatSendResult(ChatDeliveryState.of(o.strOrNull("state")) ?: throw Malformed("state"), o.long("at"))

  fun attach(o: JsonObject): ChatAttach = ChatAttach(o.bool("live"), o.int("lease"))

  fun fileUpload(o: JsonObject): ChatFileUpload = ChatFileUpload(ref(o.obj("ref")), o.str("attempt"), ChatTicket(o.str("uri")))

  fun fileDownload(o: JsonObject): ChatFileDownload = ChatFileDownload(ChatTicket(o.str("uri")), o.long("size"), o.str("mime"), o.str("sha"))

  fun backupUpload(o: JsonObject): ChatBackupUpload = ChatBackupUpload(o.str("attempt"), ChatTicket(o.str("uri")))

  fun fileStatus(o: JsonObject): List<ChatFileProgress> = o.arr("files").map { f ->
    f.asObj().let { ChatFileProgress(ref(it.obj("ref")), ChatFileState.of(it.strOrNull("state")), it.longOrNull("done") ?: 0, it.longOrNull("total") ?: 0) }
  }

  fun joins(o: JsonObject): ChatJoinPage = ChatJoinPage(
    o.arr("joins").map { j -> j.asObj().let { ChatJoinRequest(it.str("joinId"), it.str("name"), it.strOrNull("mineral"), it.long("at")) } },
    if (o.boolOrNull("more") == true) o.str("after") else null,
  )

  fun live(o: JsonObject): ChatLive {
    fun entries(k: String) = o.arr(k).map { e -> e.asObj().let { ChatLiveEntry(it.str("cid"), it.str("pid"), it.long("until")) } }
    return ChatLive(entries("typing"), entries("online"))
  }

  fun sealOpened(o: JsonObject): ChatSealOpened = ChatSealOpened(
    o.arr("items").map { i -> i.asObj().let { ChatOpenedItem(ref(it.obj("ref")), body(it.obj("body"))) } },
    o.boolOrNull("more") == true,
  )

  fun snapshots(o: JsonObject): List<ChatSnapshot> = o.arr("snapshots").map { s -> s.asObj().let { ChatSnapshot(it.str("name"), it.long("at"), it.strOrNull("base")) } }

  /** Le capacità in cima a una risposta (`capabilities`), o nessuna se la risposta non le porta. */
  fun capabilities(o: JsonObject): Set<String> = o.arrOrNull("capabilities")?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet().orEmpty()

  // ── Le richieste ───────────────────────────────────────────────────────────────────────────────────────────────

  fun helloRequest(contract: IntRange, types: IntRange): JsonObject = buildJsonObject {
    putJsonObject("contract") { put("min", contract.first); put("max", contract.last) }
    putJsonObject("types") { put("min", types.first); put("max", types.last) }
  }

  fun settingsRequest(c: ChatSettingsChange?): JsonObject = buildJsonObject {
    if (c == null) return@buildJsonObject
    c.receipts?.let { put("receipts", it) }
    c.typing?.let { put("typing", it) }
    c.presence?.let { put("presence", it) }
    c.quiet?.let { q -> putJsonArray("quiet") { q.sorted().forEach { add(JsonPrimitive(it)) } } }
    c.mailAlerts?.let { put("mailAlerts", if (it) "on" else "off") }
  }

  fun sendRequest(cid: String, mid: String, body: ChatBody): JsonObject = buildJsonObject {
    put("cid", cid)
    put("mid", mid)
    putJsonObject("body") { putBody(body.text, body.re, body.seal) }
  }

  fun fileDraftRequest(d: ChatFileDraft): JsonObject = buildJsonObject {
    put("cid", d.cid)
    put("mid", d.mid)
    put("kind", d.kind.wire)
    put("name", d.name)
    put("mime", d.mime)
    put("size", d.size)
    d.width?.let { put("w", it) }
    d.height?.let { put("h", it) }
    d.durationMs?.let { put("dur", it) }
    d.wave?.let { w -> putJsonArray("wave") { w.forEach { add(JsonPrimitive(it)) } } }
    d.thumb?.let { put("thumb", it) }
    d.text?.let { put("text", it) }
    d.re?.let { put("re", quoteJson(it)) }
    d.seal?.let { s -> putJsonObject("seal") { put("k", s) } }
  }

  fun backupIndexJson(index: ChatBackupIndex): JsonObject = buildJsonObject {
    putJsonArray("pieces") {
      for (p in index.pieces) add(buildJsonObject { put("name", p.name); put("sha256", p.sha256); put("size", p.size) })
    }
    putJsonArray("tombstones") { index.tombstones.forEach { add(JsonPrimitive(it)) } }
  }

  private fun JsonObjectBuilder.putBody(text: String, re: ChatQuote?, seal: String?) {
    put("text", text)
    re?.let { put("re", quoteJson(it)) }
    seal?.let { s -> putJsonObject("seal") { put("k", s) } }
  }

  private fun range(o: JsonObject): IntRange = o.int("min")..o.int("max")

  private fun onOff(v: String): Boolean = when (v) {
    "on" -> true
    "off" -> false
    else -> throw Malformed("on/off")
  }

  // ── Letture con la forma controllata ───────────────────────────────────────────────────────────────────────────

  internal fun JsonObject.strOrNull(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content
  internal fun JsonObject.str(k: String): String = strOrNull(k) ?: throw Malformed(k)
  internal fun JsonObject.longOrNull(k: String): Long? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
  internal fun JsonObject.long(k: String): Long = longOrNull(k) ?: throw Malformed(k)
  internal fun JsonObject.intOrNull(k: String): Int? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
  internal fun JsonObject.int(k: String): Int = intOrNull(k) ?: throw Malformed(k)
  internal fun JsonObject.boolOrNull(k: String): Boolean? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
  internal fun JsonObject.bool(k: String): Boolean = boolOrNull(k) ?: throw Malformed(k)
  internal fun JsonObject.objOrNull(k: String): JsonObject? = this[k] as? JsonObject
  internal fun JsonObject.obj(k: String): JsonObject = objOrNull(k) ?: throw Malformed(k)
  internal fun JsonObject.arrOrNull(k: String): JsonArray? = this[k] as? JsonArray
  internal fun JsonObject.arr(k: String): JsonArray = arrOrNull(k) ?: throw Malformed(k)
  private fun JsonElement.asObj(): JsonObject = this as? JsonObject ?: throw Malformed("oggetto")
  private fun JsonElement.asStr(): String = (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw Malformed("testo")
}
