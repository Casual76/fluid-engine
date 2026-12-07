package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatWire
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * **Gli schemi chiusi** del contratto `chat.*` (M-47, punto 7; § 1.6): ogni risposta e ogni voce della coda ha la sua
 * forma, e **un campo non previsto è un errore**. Li passano gli esempi condivisi, ogni risposta del motore finto nel
 * corredo e, dal passo 2, ogni risposta del gestore vero. Così una chiave, un gettone o una casella non possono uscire
 * dallo Store per sbaglio: per uscire dovrebbero prima entrare qui, e questo file si cambia solo insieme al § 1.6.
 */
object ChatSchemas {

  /** Una forma. */
  sealed interface Shape

  private data object Str : Shape
  private data object Num : Shape
  private data object Bool : Shape

  /** F8.115d · Un campo che c'è solo quando è vero (`unsealed: true`). */
  private data object True : Shape
  private data object Anything : Shape
  private class OneOf(val values: Set<String>) : Shape
  private class Arr(val of: Shape) : Shape
  /**
   * F8.115e · [requiredUnless]: un campo che sta fra i facoltativi ma serve, tranne quando un altro campo ha un valore dato
   * (`s` nella voce `seal`, facoltativo solo con `event: "waiting"`).
   */
  private class Obj(
    val required: Map<String, Shape>,
    val optional: Map<String, Shape> = emptyMap(),
    val allowOptionalNulls: Boolean = true,
    val requiredUnless: Map<String, Pair<String, String>> = emptyMap(),
  ) : Shape
  private class ByField(val field: String, val shapes: Map<String, Shape>, val common: Map<String, Shape>, val commonOptional: Map<String, Shape>) : Shape

  private fun obj(vararg req: Pair<String, Shape>, opt: Map<String, Shape> = emptyMap()) = Obj(req.toMap(), opt)
  private fun opt(vararg o: Pair<String, Shape>) = o.toMap()
  private fun oneOf(vararg v: String) = OneOf(v.toSet())

  private val ref = obj("cid" to Str, "from" to Str, "mid" to Str)
  private val quote = Obj(mapOf("mid" to Str), opt("from" to Str), allowOptionalNulls = false)
  private val sealChoice = obj("k" to oneOf("rune", "roccia", "quadro", "sorpresa"))
  private val range = obj("min" to Num, "max" to Num)
  private val deliveryStates = oneOf("queued", "sent", "waiting", "partial", "failed")
  private val fileStates = oneOf("writing", "received", "uploading", "queued", "sent", "waiting", "downloading", "ready", "failed", "cancelled", "expired", "unknown")

  /** Il corpo di un messaggio per Mail: una forma per riga della tabella «Mail riceve» (§ 1.6), scelta da `t`. */
  val body: Shape = ByField(
    "t",
    mapOf(
      ChatWire.Body.TEXT to obj("text" to Str, opt = opt("re" to quote, "seal" to sealChoice)),
      ChatWire.Body.FILE to obj(
        "k" to oneOf("foto", "voce", "file"), "name" to Str, "mime" to Str, "size" to Num, "sha" to Str,
        opt = opt("exp" to Num, "w" to Num, "h" to Num, "thumb" to Str, "dur" to Num, "wave" to Arr(Num), "text" to Str, "re" to quote, "seal" to sealChoice),
      ),
      ChatWire.Body.SEALED to obj("s" to Str, "k" to oneOf("testo", "file"), "c" to Str),
      ChatWire.Body.SHARE to obj("app" to Str, "label" to Str, "link" to Str),
      ChatWire.Body.SHARE_REPLY to obj("app" to Str, "label" to Str, "link" to Str),
      ChatWire.Body.GROUP_INVITE to obj("name" to Str, "by" to Str, "invite" to Str),
    ),
    common = emptyMap(),
    commonOptional = emptyMap(),
  )

  private val itemCommon = mapOf("seq" to Num, "kind" to Str, "at" to Num, "notify" to Bool)

  /** Le voci della coda (§ 1.6), scelte da `kind`. */
  val item: Shape = ByField(
    "kind",
    mapOf(
      // F8.115d · `unsealed` (domanda 33): solo `true`, solo per un messaggio in chiaro arrivato in una chat sigillata.
      ChatWire.Kind.MESSAGE to obj("cid" to Str, "mid" to Str, "from" to Str, "body" to body, opt = opt("seed" to Num, "unsealed" to True)),
      ChatWire.Kind.STATUS to obj(
        "cid" to Str, "mid" to Str, "state" to deliveryStates,
        opt = opt("reason" to Str, "until" to Num, "to" to obj("total" to Num, "accepted" to Num, "waiting" to Num, "failed" to Num)),
      ),
      ChatWire.Kind.RECEIPT to obj("cid" to Str, "by" to Str, "mids" to Arr(Str)),
      ChatWire.Kind.READ to obj("cid" to Str, "refs" to Arr(ref)),
      // I gruppi del § 3.8 corretto (F7.1e–F7.1i, M-121): niente `holder` né `proposed`.
      ChatWire.Kind.GROUP to obj(
        "cid" to Str,
        "event" to OneOf(ChatWire.GroupEvent.ALL.toSet()),
        opt = opt(
          "who" to Str, "target" to Str, "name" to Str, "rev" to Num, "op" to Str,
          "why" to OneOf(ChatWire.GroupRefused.ALL.toSet()), "what" to OneOf(ChatWire.GroupIntegrity.ALL.toSet()), "until" to Num,
        ),
      ),
      // F8.115d · `waiting` (domanda 34): `s` e `sd` facoltativi se lo Store non li conosce ancora. F8.115e · Solo lì: negli
      // altri eventi `s` serve.
      ChatWire.Kind.SEAL to Obj(
        mapOf("cid" to Str, "event" to OneOf(ChatWire.SealEvent.ALL.toSet())),
        opt("s" to Str, "sd" to Str),
        requiredUnless = mapOf("s" to ("event" to ChatWire.SealEvent.WAITING)),
      ),
      ChatWire.Kind.NOTICE to obj("cid" to Str, "what" to Str),
      ChatWire.Kind.GAP to obj(
        "causes" to Arr(oneOf("expired", "overflow", "no_key", "too_new", "device_stale", "oversize")),
        opt = opt("cid" to Str, "fromSeq" to Num, "toSeq" to Num, "from" to Num, "to" to Num, "cids" to Arr(Str), "lost" to Num),
      ),
      ChatWire.Kind.UNKNOWN to obj("visible" to Bool, opt = opt("cid" to Str, "minStore" to Str, "minMail" to Str)),
    ),
    common = itemCommon,
    commonOptional = emptyMap(),
  )

  private val person = obj(
    "pid" to Str, "name" to Str, "initials" to Str, "verified" to Bool, "blockedByMe" to Bool, "sealed" to Bool,
    opt = opt("mineral" to Str, "how" to Str, "notice" to Str),
  )
  private val managing = Obj(
    mapOf("state" to oneOf("ok", "waiting", "stopped")),
    opt("since" to Num, "why" to oneOf("admins", "server", "rotation", "integrity", "confirm", "sync")),
    allowOptionalNulls = false,
  )
  private val group = Obj(
    mapOf(
      "cid" to Str, "name" to Str, "admins" to Arr(Str), "rev" to Num, "iAdmin" to Bool, "managing" to managing,
      "members" to Arr(obj("pid" to Str, "name" to Str, "since" to Num, opt = opt("mineral" to Str, "gone" to Bool))),
    ),
    // `protected` manca quando la protezione è spenta; `removed` solo con l'uscita da confermare. F8.132: `writing` solo
    // quando lo Store ha smesso di scrivere (Domanda 1).
    opt(
      "protected" to Str, "removed" to obj("until" to Num),
      "writing" to obj("state" to oneOf("paused", "stopped"), "why" to oneOf("join", "confirm", "read_only"), opt = opt("who" to Str, "since" to Num)),
    ),
    allowOptionalNulls = false,
  )
  private val liveEntry = obj("cid" to Str, "pid" to Str, "until" to Num)
  private val empty = obj()

  /** Il corpo di una risposta riuscita di ogni metodo, oltre a `ok`, `g`, `protocol` e `capabilities`. */
  private val replies: Map<String, Obj> = mapOf(
    ChatWire.HELLO to obj(
      "signedIn" to Bool,
      "wipes" to Arr(obj("id" to Str, "account" to Str, "at" to Num)),
      "grant" to obj("state" to oneOf("granted", "not_asked", "denied"), opt = opt("g" to Str)),
      opt = opt(
        "account" to obj("id" to Str),
        "persona" to Str,
        "me" to obj("pid" to Str, "name" to Str, opt = opt("mineral" to Str)),
        "contract" to range,
        "types" to range,
        "limits" to obj(
          "textChars" to Num, "textBytes" to Num, "fileBytes" to Num, "thumbBytes" to Num, "groupMembers" to Num, "replyBytes" to Num, "pageItems" to Num,
        ),
        "push" to obj("state" to oneOf("fcm", "polling", "degraded", "off"), opt = opt("why" to Str)),
        "storeAlerts" to oneOf("on", "off"),
        "queue" to obj("id" to Str, "pending" to Num, opt = opt("oldestAt" to Num)),
        "otherDevices" to Num,
      ),
    ),
    ChatWire.SETTINGS to obj("receipts" to Bool, "typing" to Bool, "presence" to Bool, "quiet" to Arr(Str), opt = opt("mailAlerts" to oneOf("on", "off"))),
    ChatWire.CONTACTS to obj(
      "version" to Num,
      opt = opt("notModified" to Bool, "people" to Arr(person), "groups" to Arr(group), "requests" to obj("count" to Num), "more" to Bool, "after" to Str),
    ),
    ChatWire.PULL to obj("queue" to Str, "items" to Arr(item), "more" to Bool),
    ChatWire.ACK to obj("left" to Num, "alerts" to Arr(obj("seq" to Num, "ring" to Bool))),
    ChatWire.ALERT to empty,
    ChatWire.SEND to obj("state" to deliveryStates, "at" to Num),
    ChatWire.READ to empty,
    ChatWire.ATTACH to obj("live" to Bool, "lease" to Num),
    ChatWire.DETACH to empty,
    ChatWire.WIPE_DONE to empty,
    ChatWire.CHAT_WIPE_DONE to empty,
    ChatWire.FILE_PREPARE to obj("ref" to ref, "attempt" to Str, "uri" to Str),
    ChatWire.FILE_COMMIT to obj("state" to oneOf("queued")),
    ChatWire.FILE_CANCEL to obj("state" to oneOf("cancelled", "too_late")),
    ChatWire.FILE_FETCH to obj("state" to fileStates),
    ChatWire.FILE_OPEN to obj("uri" to Str, "size" to Num, "mime" to Str, "sha" to Str),
    ChatWire.FILE_DONE to empty,
    ChatWire.FILE_STATUS to obj("files" to Arr(obj("ref" to ref, "state" to fileStates, "done" to Num, "total" to Num))),
    ChatWire.GROUP_CREATE to obj("cid" to Str),
    ChatWire.GROUP_INVITE to empty,
    ChatWire.GROUP_QR to obj("qr" to Str),
    ChatWire.GROUP_JOIN to obj("state" to oneOf("asked")),
    ChatWire.GROUP_PENDING to obj("joins" to Arr(obj("joinId" to Str, "name" to Str, "at" to Num, opt = opt("mineral" to Str))), "more" to Bool, opt = opt("after" to Str)),
    ChatWire.GROUP_APPROVE to obj("state" to oneOf("pending", "done")),
    ChatWire.GROUP_REMOVE to obj("state" to oneOf("pending", "done")),
    ChatWire.GROUP_ADMIN to obj("state" to oneOf("pending", "done")),
    ChatWire.GROUP_PROTECT to obj("state" to oneOf("pending", "done")),
    ChatWire.GROUP_RENAME to obj("state" to oneOf("pending", "done")),
    ChatWire.GROUP_LEAVE to empty,
    ChatWire.TYPING to empty,
    ChatWire.LIVE to obj("typing" to Arr(liveEntry), "online" to Arr(liveEntry)),
    ChatWire.SEAL_BEGIN to obj("s" to Str, "gem" to Str, "sd" to Str),
    ChatWire.SEAL_ENTER to obj("match" to Bool, opt = opt("gem" to Str)),
    ChatWire.SEAL_OPEN to obj("items" to Arr(obj("ref" to ref, "body" to body)), "more" to Bool),
    ChatWire.SEAL_FORGET to empty,
    ChatWire.SEAL_REMOVE to empty,
    ChatWire.BACKUP_PUT to obj("attempt" to Str, "uri" to Str),
    ChatWire.BACKUP_COMMIT to obj("snapshot" to Str),
    ChatWire.BACKUP_LIST to obj("snapshots" to Arr(obj("name" to Str, "at" to Num, opt = opt("base" to Str)))),
    ChatWire.BACKUP_GET to obj("uri" to Str),
  )

  private val REASONS = setOf(
    "not_allowed", "not_granted", "stale_grant", "stale_queue", "signed_out", "no_people", "locked", "unavailable", "client_too_old",
    "mid_reused", "unsupported", "needs_word", "bad_request", "too_large", "rate_limited", "unknown_conversation", "not_ready",
    "unknown_method", "stale_base", "expired",
    // I «no» subito dei gesti dei gruppi (§ 1.5, M-121).
    "not_admin", "last_admin", "too_many", "protected",
  )

  /** I metodi che hanno uno schema. */
  val methods: Set<String> get() = replies.keys

  /**
   * Controlla una risposta di [method]: ridà gli errori, vuoti se la forma è giusta. [futureKinds]: `kind` inventati che
   * una prova ha messo apposta nella coda (una voce che nessuna Mail di oggi conosce).
   */
  fun checkReply(method: String, reply: JsonObject, futureKinds: Set<String> = emptySet()): List<String> {
    val errors = ArrayList<String>()
    val top = setOf("ok", "g", "protocol", "capabilities")
    // La forma di «metodo sconosciuto» di uno Store di oggi: solo `error`, più `protocol` e `capabilities`.
    if (reply.containsKey("error") && !reply.containsKey("ok")) {
      for (k in reply.keys) if (k !in setOf("error", "protocol", "capabilities")) errors += "$method.$k: campo non previsto"
      return errors
    }
    val ok = (reply["ok"] as? JsonPrimitive)?.booleanOrNull
    if (ok == null) return listOf("$method: manca ok")
    if (!ok) {
      val reason = (reply["reason"] as? JsonPrimitive)?.content
      if (reason !in REASONS) errors += "$method: motivo sconosciuto $reason"
      for (k in reply.keys) if (k !in setOf("ok", "reason", "g", "protocol", "capabilities", "error")) errors += "$method.$k: campo non previsto"
      return errors
    }
    val shape = replies[method] ?: return listOf("$method: metodo senza schema")
    val body = JsonObject(reply.filterKeys { it !in top })
    check(body, shape, method, errors, futureKinds)
    if (method !in ChatWire.WITHOUT_GRANT && reply["g"] !is JsonPrimitive) errors += "$method: manca g"
    if (method in ChatWire.WITHOUT_GRANT && reply.containsKey("g")) errors += "$method: g non previsto"
    return errors
  }

  /** Controlla una voce della coda da sola (per gli esempi delle voci). */
  fun checkItem(item: JsonObject, futureKinds: Set<String> = emptySet()): List<String> =
    ArrayList<String>().also { check(item, this.item, "voce", it, futureKinds) }

  private fun check(e: JsonElement?, shape: Shape, path: String, errors: MutableList<String>, futureKinds: Set<String>) {
    when (shape) {
      Anything -> Unit
      Str -> if (!(e is JsonPrimitive && e.isString)) errors += "$path: atteso un testo"
      Num -> if (!(e is JsonPrimitive && !e.isString && e.longOrNull != null)) errors += "$path: atteso un numero intero"
      Bool -> if (!(e is JsonPrimitive && !e.isString && e.booleanOrNull != null)) errors += "$path: atteso vero o falso"
      True -> if (!(e is JsonPrimitive && !e.isString && e.booleanOrNull == true)) errors += "$path: atteso vero (se è falso il campo non c'è)"
      is OneOf -> if (!(e is JsonPrimitive && e.isString && e.content in shape.values)) errors += "$path: valore non previsto ${e}"
      is Arr -> if (e !is JsonArray) errors += "$path: attesa una lista" else e.forEachIndexed { i, x -> check(x, shape.of, "$path[$i]", errors, futureKinds) }
      is Obj -> {
        if (e !is JsonObject) {
          errors += "$path: atteso un oggetto"
          return
        }
        for ((k, s) in shape.required) if (e[k] == null || e[k] is JsonNull) errors += "$path.$k: manca" else check(e[k], s, "$path.$k", errors, futureKinds)
        for ((k, s) in shape.optional) {
          val value = e[k] ?: continue
          // F8.115e · Un campo che c'è solo quando è vero (`True`) non è mai `null`.
          if (value !is JsonNull || !shape.allowOptionalNulls || s == True) check(value, s, "$path.$k", errors, futureKinds)
        }
        for ((k, cond) in shape.requiredUnless) {
          val (field, value) = cond
          val exempt = (e[field] as? JsonPrimitive)?.takeIf { it.isString }?.content == value
          if (!exempt && (e[k] == null || e[k] is JsonNull)) errors += "$path.$k: manca"
        }
        for (k in e.keys) if (k !in shape.required && k !in shape.optional) errors += "$path.$k: campo non previsto"
      }
      is ByField -> {
        if (e !is JsonObject) {
          errors += "$path: atteso un oggetto"
          return
        }
        val tag = (e[shape.field] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val inner = shape.shapes[tag]
        if (inner == null) {
          if (tag !in futureKinds) errors += "$path.${shape.field}: valore non previsto $tag"
          return
        }
        inner as Obj
        val merged = Obj(
          inner.required + shape.common + (shape.field to Str), inner.optional + shape.commonOptional,
          requiredUnless = inner.requiredUnless,
        )
        check(e, merged, path, errors, futureKinds)
      }
    }
  }
}

/**
 * **La prova dei campi vietati** (§ 1.6, F7.C): in nessuna risposta, voce o esempio ci devono essere una chiave, un
 * gettone, una scheda, una prova di sigillo, un sale, una casella, un filo, un id esterno di busta o un codice `PMP-`;
 * un `invite` deve essere un nome opaco dello Store, non un gettone.
 */
object ChatForbidden {
  /** I nomi di campo che non escono mai dallo Store verso Mail. */
  val KEYS: Set<String> = setOf(
    "key", "keys", "card", "chk", "salt", "kdf", "mailbox", "casella", "chatId", "filo", "thread", "token", "gettone",
    "admin", "root", "radice", "sign", "enc", "secret", "envelope", "envelopeId", "f", "word", "parola", "code", "codice",
  )

  private val OPAQUE = Regex("^[A-Za-z0-9_-]{8,32}$")

  /** Ridà i campi vietati trovati in [json] (vuoto se è pulito), coi percorsi. */
  fun scan(json: JsonElement, path: String = "$"): List<String> {
    val found = ArrayList<String>()
    walk(json, path, found)
    return found
  }

  private fun walk(e: JsonElement, path: String, found: MutableList<String>) {
    when (e) {
      is JsonObject -> for ((k, v) in e) {
        if (k in KEYS) found += "$path.$k: campo vietato"
        if (k == "invite" && !(v is JsonPrimitive && v.isString && OPAQUE.matches(v.content))) found += "$path.$k: invito non opaco"
        walk(v, "$path.$k", found)
      }
      is JsonArray -> e.forEachIndexed { i, v -> walk(v, "$path[$i]", found) }
      is JsonPrimitive -> if (e.isString && e.content.contains("PMP-")) found += "$path: un codice PMP-"
    }
  }
}
