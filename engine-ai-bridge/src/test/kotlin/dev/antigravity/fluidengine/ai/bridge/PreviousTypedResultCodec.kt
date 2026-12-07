package dev.antigravity.fluidengine.ai.bridge

import dev.antigravity.fluidengine.ai.tools.*
import kotlinx.serialization.json.*

/** Lettore F9 ripreso da base-r31i, per la prova di compatibilità sul filo. */
internal object PreviousTypedResultCodec {
  fun decode(j: JsonObject?): ToolResultDetails? {
    j ?: return null
    val outcome = ToolOutcome.entries.firstOrNull { it.name.equals(j.s("outcome"), true) } ?: ToolOutcome.UNCERTAIN
    return ToolResultDetails(outcome, j["data"] as? JsonObject,
      (j["entities"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let { e -> ToolEntityRef(e.s("source") ?: return@mapNotNull null, e.s("type") ?: return@mapNotNull null, e.s("id") ?: return@mapNotNull null, e.s("uri")) } },
      (j["operation"] as? JsonObject)?.let { ToolOperationRef(it.s("id") ?: return@let null, it.s("source")) },
      (j["sources"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let { s -> ToolSourceRef(s.s("id") ?: return@mapNotNull null, s.s("uri"), s.s("account")) } },
      (j["coverage"] as? JsonObject)?.let { ToolCoverage(it.b("complete"), it.s("from"), it.s("to")) },
      (j["freshness"] as? JsonObject)?.let { ToolFreshness(it.l("observedAtMillis"), it.l("syncedAtMillis"), it.b("stale")) },
      (j["pagination"] as? JsonObject)?.let { ToolPagination(it.s("nextCursor"), it.b("hasMore"), it.l("total")) },
      (j["error"] as? JsonObject)?.let { ToolError(it.s("code") ?: "unknown", it.s("message") ?: "", it.b("retryable") ?: false) })
  }
  private fun JsonObject.s(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull
  private fun JsonObject.b(k: String) = (get(k) as? JsonPrimitive)?.booleanOrNull
  private fun JsonObject.l(k: String) = (get(k) as? JsonPrimitive)?.longOrNull
}
