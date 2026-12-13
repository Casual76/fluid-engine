package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProtocol.bool
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProtocol.long
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProtocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * R38 · P-35 · Il formato sul filo di `assist_images` e `assist_web`:
 * - i campi `images` e `web` di `assist_ask` v5;
 * - i blocchi `images` e `web` di `assist_scope`;
 * - gli eventi `images` (senza byte, con le miniature P-31a) ed `edit_started`;
 * - la richiesta e gli eventi di `images_fetch`.
 */
internal object AiAssistImagesWire {

  // ── assist_ask v5: images e web ───────────────────────────────────────────────────────────────────────────

  fun askImagesJson(options: AiAssistImageOptions): JsonObject = buildJsonObject {
    put("accept", options.accept)
    put("max", options.max.coerceIn(1, 6))
    val sources = options.sources.filter { it in AiAssistImages.Sources }.distinct()
    if (sources.isNotEmpty()) {
      put("sources", buildJsonArray { sources.forEach { add(JsonPrimitive(it)) } })
    }
    val ctx = options.context.take(AiAssistImages.MaxContext)
    if (ctx.isNotEmpty()) {
      put("context", buildJsonArray {
        ctx.forEach { c ->
          add(buildJsonObject {
            put("resultId", c.resultId.take(AiAssistProtocol.MaxIdChars))
            put("itemId", c.itemId.take(AiAssistProtocol.MaxIdChars))
          })
        }
      })
    }
  }

  fun askImagesOf(json: JsonObject?): AiAssistImageOptions? {
    json ?: return null
    val accept = json["accept"].bool() ?: false
    val max = json["max"].long()?.toInt()?.coerceIn(1, 6) ?: 6
    val sources = (json["sources"] as? JsonArray)
      ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.takeIf { s -> s in AiAssistImages.Sources } }
      ?.distinct()
      ?: listOf(AiAssistImages.SourceWeb, AiAssistImages.SourceGallery)
    val context = (json["context"] as? JsonArray).orEmpty().take(AiAssistImages.MaxContext).mapNotNull { e ->
      val o = e as? JsonObject ?: return@mapNotNull null
      val resultId = o["resultId"].str()?.take(AiAssistProtocol.MaxIdChars)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
      val itemId = o["itemId"].str()?.take(AiAssistProtocol.MaxIdChars)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
      AiAssistImageContext(resultId, itemId)
    }
    return AiAssistImageOptions(accept = accept, max = max, sources = sources, context = context)
  }

  fun askWebJson(options: AiAssistWebOptions): JsonObject = buildJsonObject {
    put("accept", options.accept)
  }

  fun askWebOf(json: JsonObject?): Boolean = json?.get("accept").bool() == true

  // ── assist_scope: images e web ────────────────────────────────────────────────────────────────────────────

  fun imagesScopeJson(scope: AiAssistImagesScope): JsonObject = buildJsonObject {
    put("version", scope.version)
    put("ready", scope.ready)
    if (scope.reason != null) put("reason", scope.reason) else put("reason", JsonNull)
    put("max", scope.max)
    put("sources", buildJsonObject {
      put("web", buildJsonObject {
        put("ready", scope.web.ready)
        scope.web.service?.let { put("service", it) }
        scope.web.reason?.let { put("reason", it) }
      })
      put("gallery", buildJsonObject {
        put("ready", scope.gallery.ready)
        scope.gallery.reason?.let { put("reason", it) }
      })
    })
    put("edit", buildJsonObject {
      put("ready", scope.edit.ready)
      if (scope.edit.reason != null) put("reason", scope.edit.reason) else put("reason", JsonNull)
    })
  }

  fun imagesScopeOf(o: JsonObject): AiAssistImagesScope? {
    val version = o["version"].long()?.toInt() ?: return null
    if (version !in AiAssistFeatures.Images.knownVersions) return null
    val sources = o["sources"] as? JsonObject
    val web = sources?.get("web") as? JsonObject
    val gallery = sources?.get("gallery") as? JsonObject
    val edit = o["edit"] as? JsonObject
    return AiAssistImagesScope(
      version = version,
      ready = o["ready"].bool() == true,
      reason = o["reason"].str()?.take(AiAssistProtocol.MaxReasonChars),
      max = o["max"].long()?.toInt()?.coerceIn(1, 6) ?: 6,
      web = AiAssistImageSourceScope(
        ready = web?.get("ready").bool() == true,
        service = web?.get("service").str()?.take(80),
        reason = web?.get("reason").str()?.take(AiAssistProtocol.MaxReasonChars),
      ),
      gallery = AiAssistImageSourceScope(
        ready = gallery?.get("ready").bool() == true,
        reason = gallery?.get("reason").str()?.take(AiAssistProtocol.MaxReasonChars),
      ),
      edit = AiAssistImageEditSummary(
        ready = edit?.get("ready").bool() == true,
        reason = edit?.get("reason").str()?.take(AiAssistProtocol.MaxReasonChars),
      ),
    )
  }

  fun webScopeJson(scope: AiAssistWebScope): JsonObject = buildJsonObject {
    put("version", scope.version)
    put("ready", scope.ready)
    if (scope.reason != null) put("reason", scope.reason) else put("reason", JsonNull)
  }

  fun webScopeOf(o: JsonObject): AiAssistWebScope? {
    val version = o["version"].long()?.toInt() ?: return null
    if (version !in AiAssistFeatures.Web.knownVersions) return null
    return AiAssistWebScope(
      version = version,
      ready = o["ready"].bool() == true,
      reason = o["reason"].str()?.take(AiAssistProtocol.MaxReasonChars),
    )
  }

  // ── eventi `images` e `edit_started` ──────────────────────────────────────────────────────────────────────

  fun batchToJson(batch: AiAssistImageBatch): JsonObject = buildJsonObject {
    put("resultId", batch.resultId)
    put("items", buildJsonArray {
      batch.items.forEach { item ->
        add(buildJsonObject {
          put("id", item.id)
          put("source", item.source)
          put("thumb", buildJsonObject {
            put("id", item.thumb.ref.id)
            put("uri", item.thumb.ref.uri)
            put("kind", item.thumb.ref.kind)
            put("mime", item.thumb.ref.mime)
            put("bytes", item.thumb.ref.bytes)
            put("width", item.thumb.width)
            put("height", item.thumb.height)
            put("sha256", item.thumb.ref.sha256)
            put("expiresInMillis", item.thumb.ref.expiresInMillis)
          })
          put("full", buildJsonObject {
            put("mime", item.full.mime)
            put("width", item.full.width)
            put("height", item.full.height)
          })
          item.title?.let { put("title", it) }
          put("site", buildJsonObject {
            put("name", item.site.name)
            item.site.page?.let { put("page", it) }
          })
          item.credit?.let { credit ->
            put("credit", buildJsonObject {
              credit.creator?.let { put("creator", it) }
              credit.license?.let { put("license", it) }
              credit.licenseUrl?.let { put("licenseUrl", it) }
            })
          }
          item.takenAtMillis?.let { put("takenAtMillis", it) }
          put("expiresInMillis", item.expiresInMillis)
        })
      }
    })
  }

  fun batchOf(o: JsonObject?): AiAssistImageBatch? {
    o ?: return null
    val resultId = o["resultId"].str()?.take(AiAssistProtocol.MaxIdChars)?.takeIf { it.isNotEmpty() } ?: return null
    val items = (o["items"] as? JsonArray).orEmpty().mapNotNull { el ->
      val obj = el as? JsonObject ?: return@mapNotNull null
      val id = obj["id"].str()?.take(AiAssistProtocol.MaxIdChars)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
      val source = obj["source"].str()?.takeIf { it in AiAssistImages.AllSources } ?: return@mapNotNull null
      val thumbObj = obj["thumb"] as? JsonObject ?: return@mapNotNull null
      val ref = AiAssistResultRef.of(thumbObj)?.takeIf { it.kind == AiAssistResult.KindThumb } ?: return@mapNotNull null
      val thumb = AiAssistImageThumb(
        ref = ref,
        width = thumbObj["width"].long()?.toInt()?.coerceAtLeast(0) ?: 0,
        height = thumbObj["height"].long()?.toInt()?.coerceAtLeast(0) ?: 0,
      )
      val fullObj = obj["full"] as? JsonObject ?: return@mapNotNull null
      val full = AiAssistImageFullInfo(
        mime = fullObj["mime"].str()?.take(120) ?: return@mapNotNull null,
        width = fullObj["width"].long()?.toInt()?.coerceAtLeast(0) ?: 0,
        height = fullObj["height"].long()?.toInt()?.coerceAtLeast(0) ?: 0,
      )
      val siteObj = obj["site"] as? JsonObject ?: return@mapNotNull null
      val site = AiAssistImageSite(
        name = siteObj["name"].str()?.take(120) ?: return@mapNotNull null,
        page = siteObj["page"].str()?.take(2_048),
      )
      val credit = (obj["credit"] as? JsonObject)?.let { c ->
        AiAssistImageCredit(
          creator = c["creator"].str()?.take(160),
          license = c["license"].str()?.take(120),
          licenseUrl = c["licenseUrl"].str()?.take(512),
        )
      }
      AiAssistImageItem(
        id = id,
        source = source,
        thumb = thumb,
        full = full,
        title = obj["title"].str()?.take(300),
        site = site,
        credit = credit,
        takenAtMillis = obj["takenAtMillis"].long(),
        expiresInMillis = obj["expiresInMillis"].long()?.coerceAtLeast(0L) ?: 0L,
      )
    }
    return AiAssistImageBatch(resultId = resultId, items = items)
  }

  fun editStartedOf(o: JsonObject?): AiAssistImageEditStarted? {
    o ?: return null
    val resultId = o["resultId"].str()?.take(AiAssistProtocol.MaxIdChars)?.takeIf { it.isNotEmpty() } ?: return null
    val itemId = o["itemId"].str()?.take(AiAssistProtocol.MaxIdChars)?.takeIf { it.isNotEmpty() } ?: return null
    val opId = o["opId"].str()?.takeIf { AiAssistDictation.validOpId(it) } ?: return null
    val instruction = o["instruction"].str()?.take(AiAssistImageEdit.MaxInstructionChars).orEmpty()
    return AiAssistImageEditStarted(resultId, itemId, opId, instruction)
  }

  // ── images_fetch ──────────────────────────────────────────────────────────────────────────────────────────

  fun fetchRequest(resultId: String, itemId: String): JsonObject = buildJsonObject {
    put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
    put("resultId", resultId)
    put("itemId", itemId)
  }

  fun fetchDoneBatch(requestId: String, result: AiAssistResult, nowMillis: Long, width: Int, height: Int): String = buildJsonObject {
    put("requestId", requestId)
    put("events", buildJsonArray {
      add(buildJsonObject {
        put("seq", 1L)
        put("type", AiAssistProtocol.TYPE_DONE)
        put("full", JsonObject(result.json(nowMillis) + mapOf("width" to JsonPrimitive(width), "height" to JsonPrimitive(height))))
      })
    })
  }.toString()

  fun fetchFailedBatch(requestId: String, error: AiAssistError): String = buildJsonObject {
    put("requestId", requestId)
    put("events", buildJsonArray {
      add(JsonObject(AiAssistProtocol.errorResponse(error) + buildJsonObject {
        put("seq", 1L)
        put("type", AiAssistProtocol.TYPE_FAILED)
        put("code", error.code)
      }))
    })
  }.toString()

  fun fetchResultOf(batch: String): AiAssistImageFetchResult? {
    val json = AiAssistProtocol.parse(batch) ?: return null
    val events = (json["events"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    for (e in events) {
      when (e["type"].str()) {
        AiAssistProtocol.TYPE_DONE -> {
          val fullObj = e["full"] as? JsonObject ?: return AiAssistImageFetchResult.Failed(AiAssistError(AiAssistError.Failed))
          val ref = AiAssistResultRef.of(fullObj)?.takeIf { it.kind == AiAssistResult.KindImage }
            ?: return AiAssistImageFetchResult.Failed(AiAssistError(AiAssistError.Failed))
          val width = fullObj["width"].long()?.toInt()?.coerceAtLeast(0) ?: 0
          val height = fullObj["height"].long()?.toInt()?.coerceAtLeast(0) ?: 0
          return AiAssistImageFetchResult.Ready(AiAssistImageFull(ref, width, height))
        }
        AiAssistProtocol.TYPE_FAILED -> {
          val errObj = if (e["error"] != null) e else JsonObject(e + ("error" to (e["code"] ?: JsonPrimitive(AiAssistError.Failed))))
          val error = AiAssistProtocol.errorOf(errObj) ?: AiAssistError(AiAssistError.Failed)
          return AiAssistImageFetchResult.Failed(error)
        }
      }
    }
    return null
  }
}
