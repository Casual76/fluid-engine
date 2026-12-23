package dev.antigravity.fluidglass.engine

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONObject

/**
 * Quello che `fine.gradle` ha letto dal repository (design 4): famiglie dei componenti, versione, Android minimo, licenza, indirizzi e il
 * frammento. Niente di questo e' scritto a mano nell'app.
 */
@Immutable
internal data class FineData(
  val version: String,
  val minAndroid: String,
  val licence: String,
  val repository: String,
  val cloneCommand: String,
  val wireCommand: String,
  val documentation: String,
  val updates: String,
  val store: String,
  val families: List<Family>,
  val imports: String,
  val code: String,
) {
  data class Family(val key: String, val title: String, val components: List<String>)

  val total: Int get() = families.sumOf { it.components.size }
  /** Quello che il tasto Copia mette negli appunti: il file intero, che compila da solo. */
  val snippet: String get() = "$imports\n\n$code\n"

  companion object {
    const val Asset = "fine/dati.json"

    /** Nullo se la build non porta i dati (manca `apply from: fine.gradle`): i pannelli lo dicono invece di restare vuoti. */
    fun load(context: Context): FineData? = try {
      parse(context.assets.open(Asset).bufferedReader(Charsets.UTF_8).use { it.readText() })
    } catch (_: java.io.IOException) {
      null
    }

    fun parse(text: String): FineData {
      val o = JSONObject(text)
      val families = o.getJSONArray("famiglie")
      val snippet = o.getJSONObject("frammento")
      return FineData(
        version = o.getString("versione"), minAndroid = o.getString("android"), licence = o.getString("licenza"),
        repository = o.getString("deposito"), cloneCommand = o.getString("clona"), wireCommand = o.getString("collega"),
        documentation = o.getString("documentazione"), updates = o.getString("aggiornamenti"), store = o.getString("store"),
        families = List(families.length()) { i ->
          val f = families.getJSONObject(i); val names = f.getJSONArray("componenti")
          Family(f.getString("chiave"), f.getString("titolo"), List(names.length()) { names.getString(it) })
        },
        imports = snippet.getString("import"), code = snippet.getString("codice"),
      )
    }
  }
}
