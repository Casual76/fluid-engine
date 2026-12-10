package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · PN-06 (Pampa Notes) · In una build di sviluppo, «PampAI e' installata ma ha una firma diversa» non si confonde piu'
 * con «PampAI non e' installata».
 *
 * Prima i due casi davano la stessa risposta (`not_installed`, «PampAI non c'e'», con il tasto «Installa PampAI»): chi
 * sviluppa un'app, con una PampAI sul telefono firmata con un'altra chiave, cercava una PampAI mancante che c'era. Ora, **solo
 * se l'app e' una build di sviluppo**, `AiAssistLocator.locate()` aggiunge al `not_installed` il motivo
 * [AiAssistError.ReasonSignatureMismatch] e le parole dicono che c'e' ma e' firmata diversamente. In una build vera niente
 * cambia: lo stesso `not_installed` senza motivo, uguale a quello di una PampAI mancante (chi sta in produzione non scopre
 * quali app altrui sono installate).
 */
class R37SignatureMismatchTest {

  private val real = AiAssistClientConfig.PampaiPackage
  private val debug = AiAssistClientConfig.PampaiDevPackage

  /** Un telefono a mano: quali pacchetti ci sono, quali hanno la firma dell'app, il provider che dicono di avere. */
  private class Phone(
    val installed: Set<String>,
    val same: Set<String> = emptySet(),
    val version: Int = AiAssistProtocol.PROTOCOL,
  ) : AiAssistLocator.Probe {
    override fun installed(packageName: String): Boolean = packageName in installed
    override fun provider(packageName: String, authority: String): Pair<Int, Int> = version to 10_500
    override fun sameSignature(packageName: String): Boolean = packageName in same
  }

  private fun locate(phone: Phone, devBuild: Boolean): AiAssistClient.Located =
    AiAssistLocator(AiAssistClientConfig(), devBuild, phone).locate()

  private fun missing(located: AiAssistClient.Located): AiAssistError = (located as AiAssistClient.Located.Missing).error

  @Test fun `in sviluppo una PampAI con un'altra firma lo dice, una mancante no`() {
    val different = missing(locate(Phone(installed = setOf(real)), devBuild = true))
    assertEquals(AiAssistError.NotInstalled, different.code)
    assertEquals(AiAssistError.ReasonSignatureMismatch, different.reason)

    val absent = missing(locate(Phone(installed = emptySet()), devBuild = true))
    assertEquals(AiAssistError.NotInstalled, absent.code)
    assertNull("mancante: nessun motivo", absent.reason)
  }

  @Test fun `anche la PampAI di sviluppo con un'altra firma si riconosce in sviluppo`() {
    val error = missing(locate(Phone(installed = setOf(debug)), devBuild = true))
    assertEquals(AiAssistError.NotInstalled, error.code)
    assertEquals(AiAssistError.ReasonSignatureMismatch, error.reason)
  }

  @Test fun `in una build vera i due casi restano identici`() {
    val different = missing(locate(Phone(installed = setOf(real)), devBuild = false))
    val absent = missing(locate(Phone(installed = emptySet()), devBuild = false))
    assertEquals(AiAssistError(AiAssistError.NotInstalled), different)
    assertEquals(absent, different)
    // Nemmeno se la PampAI con un'altra firma e' quella di sviluppo (che una build vera ignora).
    assertEquals(absent, missing(locate(Phone(installed = setOf(debug)), devBuild = false)))
  }

  @Test fun `la firma giusta, la PampAI da aggiornare e la firma di sviluppo si comportano come prima`() {
    val found = locate(Phone(installed = setOf(real), same = setOf(real)), devBuild = true)
    assertEquals(real, (found as AiAssistClient.Located.Found).host.packageName)
    // Firma giusta ma ospite vecchio: «va aggiornata», anche se un altro candidato ha una firma diversa.
    val old = Phone(installed = setOf(real, debug), same = setOf(real), version = 0)
    assertEquals(AiAssistError.NeedsUpdate, missing(locate(old, devBuild = true)).code)
    assertNull(missing(locate(old, devBuild = true)).reason)
    // L'altro candidato con la firma diversa non vince sul «va aggiornata».
    assertEquals(AiAssistError.NeedsUpdate, missing(locate(Phone(installed = setOf(real, debug), same = setOf(debug), version = 0), devBuild = true)).code)
  }

  @Test fun `le parole in sviluppo dicono firma diversa, e quelle di sempre restano`() {
    val mismatch = AiAssistError(AiAssistError.NotInstalled, reason = AiAssistError.ReasonSignatureMismatch)
    val it = mismatch.message("it")
    val en = mismatch.message("en")
    assertTrue(it, it.contains("firma") && it.contains("installata"))
    assertTrue(en, en.contains("signature") && en.contains("installed"))
    assertFalse("non e' piu' «non c'e'»", it == "PampAI non c'è")
    // Il caso di sempre.
    assertEquals("PampAI non c'è", AiAssistError(AiAssistError.NotInstalled).message("it"))
    assertEquals("PampAI isn't installed", AiAssistError(AiAssistError.NotInstalled).message("en"))
    // Un motivo che non conosciamo non cambia le parole.
    assertEquals("PampAI non c'è", AiAssistError(AiAssistError.NotInstalled, reason = "altro").message("it"))
  }

  @Test fun `il tasto resta quello di sempre, con le parole nuove nella nota`() {
    val status = AiAssistStatus(false, error = AiAssistError(AiAssistError.NotInstalled, reason = AiAssistError.ReasonSignatureMismatch))
    val entry = AiAssistEntry.of(status, "it")
    assertFalse(entry.enabled)
    assertEquals(AiAssistEntry.ActionInstall, entry.action)
    assertEquals(AiAssistError(AiAssistError.NotInstalled, reason = AiAssistError.ReasonSignatureMismatch).message("it"), entry.note)
    assertEquals(AiAssistEntry.of(AiAssistStatus(false, error = AiAssistError(AiAssistError.NotInstalled)), "it").action, entry.action)
  }

  @Test fun `check() del cliente porta il motivo fino allo stato`() = runBlocking {
    val client = AiAssistClient(
      config = AiAssistClientConfig(),
      locate = { AiAssistLocator(AiAssistClientConfig(), true, Phone(installed = setOf(real))).locate() },
      connector = { null },
      io = Dispatchers.Unconfined,
    )
    val status = client.check()
    assertFalse(status.ready)
    assertEquals(AiAssistError.NotInstalled, status.error?.code)
    assertEquals(AiAssistError.ReasonSignatureMismatch, status.error?.reason)
    // E senza la build di sviluppo e' il solito «non c'e'».
    val release = AiAssistClient(
      config = AiAssistClientConfig(),
      locate = { AiAssistLocator(AiAssistClientConfig(), false, Phone(installed = setOf(real))).locate() },
      connector = { null },
      io = Dispatchers.Unconfined,
    )
    assertEquals(AiAssistError(AiAssistError.NotInstalled), release.check().error)
  }
}
