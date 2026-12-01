package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.chat.ChatWire
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.JUnitCore

/**
 * Il corredo serve a non far raccontare al finto un'altra storia (§ 8.1): qui si prova che **un finto che sbaglia viene
 * preso**. Tre Store bugiardi, ognuno con un difetto che il contratto vieta, fanno girare la base del corredo; ognuno
 * deve far cadere almeno uno scenario. Sono le «prove rosse» del corredo stesso: se un giorno passassero tutte, il
 * corredo non guarderebbe più quello che dice di guardare.
 *
 * Le classi bugiarde hanno «Bugiardo» nel nome e Gradle non le fa girare da sole (`build.gradle` del modulo).
 */
class CorredoSmascheraTest {

  @Test
  fun `un finto che non ripete g viene preso`() = expectCaught(Lie.NO_GRANT)

  @Test
  fun `un finto che fa uscire una chiave viene preso`() = expectCaught(Lie.LEAKS_KEY)

  @Test
  fun `un finto che ridà le voci gia' confermate viene preso`() = expectCaught(Lie.REPEATS_ACKED)

  private fun expectCaught(lie: Lie) {
    Lie.current = lie
    val result = JUnitCore.runClasses(FintoBugiardoBaseTest::class.java)
    assertTrue("$lie: nessuno scenario è caduto su ${result.runCount}", result.failureCount > 0)
  }
}

/** I difetti degli Store bugiardi. */
enum class Lie {
  /** Le risposte non ripetono il numero del permesso. */
  NO_GRANT,
  /** Le pagine di `chat.pull` portano un campo `key`. */
  LEAKS_KEY,
  /** `chat.pull` ridà sempre anche la prima voce mai vista, confermata o no. */
  REPEATS_ACKED,
  ;

  companion object {
    @Volatile var current = NO_GRANT
  }
}

/** Uno Store finto con un difetto: il trasporto cambia le risposte del finto. */
class LyingTransport(private val inner: AccountTransport, private val lie: Lie) : AccountTransport {
  private var first: JsonObject? = null

  override fun call(authority: String, method: String, request: JsonObject): CallResult {
    val r = inner.call(authority, method, request)
    if (r !is CallResult.Ok || method !in ChatWire.METHODS) return r
    val o = r.json
    return CallResult.Ok(
      when (lie) {
        Lie.NO_GRANT -> JsonObject(o - "g")
        Lie.LEAKS_KEY -> if (method == ChatWire.PULL) JsonObject(o + ("key" to JsonPrimitive("chiave di prova"))) else o
        Lie.REPEATS_ACKED -> if (method == ChatWire.PULL) {
          val items = (o["items"] as? JsonArray).orEmpty()
          if (first == null) first = items.firstOrNull() as? JsonObject
          val again = first
          if (again != null && items.none { (it as JsonObject)["seq"] == again["seq"] }) JsonObject(o + ("items" to JsonArray(listOf(again) + items))) else o
        } else o
      },
    )
  }
}

class FintoBugiardoBaseTest : ChatBaseContract() {
  override fun harness() = FakeChatHarness(wrap = { LyingTransport(it, Lie.current) })
}
