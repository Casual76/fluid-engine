package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * F8.132 · Passo 6 · **Il segno d'uscita e gli ex membri nella copia della rubrica** (§ 3.8 punto 9, «Il segno d'uscita
 * viaggia nella copia della rubrica e vale nel ripristino»). Per ogni gruppo un oggetto: `at` (quando è cambiato), `exit`
 * (il segno: `kind`, `m`, `r`, `print`, `until`, `at`; manca se sono dentro) e `former` (casella → radice degli ex
 * membri, senza chiavi né gettoni). Lo scrive `PeopleGroups` nello stato delle persone; nella copia della rubrica, fra
 * due copie, vince il segno più nuovo e gli ex membri si sommano.
 */
internal object GroupMarks {
  fun of(exit: GroupExit?, former: Map<String, String>, at: Long): JsonObject = buildJsonObject {
    put("at", at)
    exit?.let { x ->
      putJsonObject("exit") {
        put("kind", x.kind)
        x.m?.let { put("m", it) }
        put("r", x.r)
        x.print?.let { put("print", PampaBase64.encode(it)) }
        x.until?.let { put("until", it) }
        put("at", x.at)
      }
    }
    putJsonObject("former") { former.entries.toList().takeLast(GroupRecord.FORMER).forEach { (k, v) -> put(k, v) } }
  }

  /** Il segno d'uscita di [mark]; uno definitivo che viene da una copia ha sempre la pulizia da fare. */
  fun exit(mark: JsonObject?): GroupExit? {
    val e = mark?.get("exit") as? JsonObject ?: return null
    return runCatching {
      val kind = e.text("kind")!!.takeIf { it == GroupExit.PROVISIONAL || it == GroupExit.DEFINITIVE }!!
      GroupExit(kind, e.text("m"), e.num("r") ?: 0, e.text("print")?.let(PampaBase64::decode), e.num("until"), kind == GroupExit.DEFINITIVE, e.num("at") ?: 0)
    }.getOrNull()
  }

  fun former(mark: JsonObject?): Map<String, String> =
    (mark?.get("former") as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { k to it } }?.toMap().orEmpty()

  fun definitive(mark: JsonObject?): Boolean = exit(mark)?.kind == GroupExit.DEFINITIVE

  /** Due segni dello stesso gruppo (il telefono e la copia): il segno del più nuovo, gli ex membri di tutti e due. */
  fun merge(mine: JsonObject?, copy: JsonObject): JsonObject {
    if (mine == null) return copy
    val newer = if ((copy.num("at") ?: 0) > (mine.num("at") ?: 0)) copy else mine
    return of(exit(newer), former(mine) + former(copy), newer.num("at") ?: 0)
  }

  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content

  private fun JsonObject.num(k: String): Long? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
}
