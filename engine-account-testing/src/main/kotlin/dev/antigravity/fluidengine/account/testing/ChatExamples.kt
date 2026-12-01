package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatWire
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * **Gli esempi condivisi** (M-47, punto 7): per ogni metodo e ogni voce della coda il JSON già scritto come file, **già
 * ripulito** secondo § 1.6, in `esempi/` accanto a questa classe. Li leggono la facciata (che deve capirli), il motore
 * finto e, al passo 2, il gestore vero (che deve capirne le richieste e rispondere con la stessa forma): così i due
 * lati leggono gli stessi byte. Ogni esempio passa il suo schema chiuso ([ChatSchemas]) e la prova dei campi vietati.
 */
object ChatExamples {
  /** Un esempio di metodo: la richiesta di Mail e una risposta dello Store. */
  class MethodExample(val method: String, val capability: String, val provisional: Boolean, val request: JsonObject, val reply: JsonObject)

  /** Gli esempi di una voce della coda, uno per forma (per `message`: un corpo per riga della tabella di § 1.6). */
  class ItemExample(val kind: String, val capability: String, val provisional: Boolean, val items: List<JsonObject>)

  /** I metodi con un esempio: tutti quelli di § 1.5 (`chat.wipe.done` è lo stesso metodo di `wipe.done`). */
  val METHODS: List<String> = (ChatWire.METHODS - ChatWire.CHAT_WIPE_DONE + ChatWire.WIPE_DONE).sorted()

  fun method(name: String): MethodExample {
    val o = read("$name.json")
    return MethodExample(
      (o["method"] as JsonPrimitive).content,
      (o["capability"] as JsonPrimitive).content,
      (o["provisional"] as? JsonPrimitive)?.booleanOrNull == true,
      o["request"]!!.jsonObject,
      o["reply"]!!.jsonObject,
    )
  }

  fun items(kind: String): ItemExample {
    val o = read("voce.$kind.json")
    return ItemExample(
      (o["kind"] as JsonPrimitive).content,
      (o["capability"] as JsonPrimitive).content,
      (o["provisional"] as? JsonPrimitive)?.booleanOrNull == true,
      o["items"]!!.jsonArray.map { it.jsonObject },
    )
  }

  /** Il testo di un esempio, così com'è nel file. */
  fun text(file: String): String =
    ChatExamples::class.java.getResourceAsStream("esempi/$file")?.use { it.readBytes().toString(Charsets.UTF_8) }
      ?: throw IllegalArgumentException("nessun esempio $file")

  private fun read(file: String): JsonObject = Json.parseToJsonElement(text(file)).jsonObject
}
