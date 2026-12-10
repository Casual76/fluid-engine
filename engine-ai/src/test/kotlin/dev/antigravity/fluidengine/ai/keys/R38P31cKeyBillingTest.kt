package dev.antigravity.fluidengine.ai.keys

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il Keystore non c'e' sul computer: la cifratura e' un involucro trasparente. Con [down] il Keystore non risponde. */
private class R38Cipher : SecretCipher {
  var down = false
  var decrypts = 0
  override fun encrypt(plain: String): String = "plain:$plain"
  override fun decrypt(blob: String): String? {
    decrypts++
    if (down) throw dev.antigravity.fluidengine.vault.VaultException.Unavailable(dev.antigravity.fluidengine.vault.VaultUnavailability.KeystoreError)
    return blob.removePrefix("plain:").takeIf { blob.startsWith("plain:") }
  }
}

/**
 * R38 · P-31c · Lo stato delle chiavi (`AiKeyBilling`, decisioni G3, H5 e V3-10): quattro stati per ogni chiave Gemini e
 * Groq, salvati in «Chiavi» insieme alla chiave e azzerati con una chiave nuova. [AiFreeOnly] li legge con **una regola
 * sola** ([AiFreeOnly.countsAsPaid]), che la trascrizione (P-37, P-36) e le immagini (P-33, P-32) usano tutte e due.
 */
class R38P31cKeyBillingTest {

  private class Fixture(val keys: AiKeyStore, val factory: ProviderFactory, val settings: AiSettingsStore, val cipher: R38Cipher)

  private fun fixture(): Fixture {
    val dir = Files.createTempDirectory("ai-r38p31c").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
    val cipher = R38Cipher()
    val keys = AiKeyStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "keys.preferences_pb") }), cipher)
    val factory = ProviderFactory(AiHttp("test"), keys, settings, "https://test.invalid", "test", ModelCatalogStore(File(dir, "models")))
    return Fixture(keys, factory, settings, cipher)
  }

  /** La risposta dell'utente in «Chiavi» per la chiave che sta guardando adesso (la sua impronta). */
  private suspend fun AiKeyStore.answer(provider: ProviderId, billing: AiKeyBilling): Boolean {
    val print = fingerprint(provider) ?: return false
    return setBilling(provider, billing, print)
  }

  @Test fun `i quattro stati hanno il loro id sul filo e un id sconosciuto vale unknown`() {
    assertEquals(listOf("unknown", "free", "billing", "billing_assumed"), AiKeyBilling.entries.map { it.id })
    AiKeyBilling.entries.forEach { assertEquals(it, AiKeyBilling.of(it.id)) }
    assertEquals(AiKeyBilling.Unknown, AiKeyBilling.of(null))
    assertEquals(AiKeyBilling.Unknown, AiKeyBilling.of("si"))
    // Solo Gemini e Groq: su OpenRouter il prezzo e' del modello (`:free`), non della chiave.
    assertTrue(AiKeyBilling.applies(ProviderId.GEMINI))
    assertTrue(AiKeyBilling.applies(ProviderId.GROQ))
    assertFalse(AiKeyBilling.applies(ProviderId.OPENROUTER))
  }

  @Test fun `una chiave nuova riparte da unknown, la stessa chiave risalvata no`() = runBlocking {
    val f = fixture()
    // Senza chiave non c'e' niente da dire.
    assertNull(f.keys.fingerprint(ProviderId.GEMINI))
    assertFalse(f.keys.answer(ProviderId.GEMINI, AiKeyBilling.Billing))
    assertEquals(AiKeyBilling.Unknown, f.keys.billing(ProviderId.GEMINI))

    f.keys.set(ProviderId.GEMINI, "AIza-prima")
    assertEquals(AiKeyBilling.Unknown, f.keys.billing(ProviderId.GEMINI))
    assertTrue(f.keys.answer(ProviderId.GEMINI, AiKeyBilling.BillingAssumed))
    assertEquals(AiKeyBilling.BillingAssumed, f.keys.billing(ProviderId.GEMINI))
    assertEquals(AiKeyBilling.BillingAssumed, f.keys.billings.first()[ProviderId.GEMINI])

    // La stessa chiave salvata di nuovo (anche con spazi) non cambia la risposta dell'utente.
    f.keys.set(ProviderId.GEMINI, "  AIza-prima ")
    assertEquals(AiKeyBilling.BillingAssumed, f.keys.billing(ProviderId.GEMINI))

    // Una chiave diversa riparte da unknown: la domanda si rifa' la prima volta.
    f.keys.set(ProviderId.GEMINI, "AIza-seconda")
    assertEquals(AiKeyBilling.Unknown, f.keys.billing(ProviderId.GEMINI))

    // Togliere la chiave toglie anche lo stato; le altre chiavi non si toccano.
    f.keys.set(ProviderId.GROQ, "gsk_prova")
    f.keys.answer(ProviderId.GROQ, AiKeyBilling.Free)
    f.keys.answer(ProviderId.GEMINI, AiKeyBilling.Billing)
    f.keys.set(ProviderId.GEMINI, null)
    assertEquals(AiKeyBilling.Unknown, f.keys.billing(ProviderId.GEMINI))
    assertEquals(AiKeyBilling.Free, f.keys.billing(ProviderId.GROQ))
    // OpenRouter non ha uno stato della chiave.
    f.keys.set(ProviderId.OPENROUTER, "sk-or-prova")
    assertFalse(f.keys.answer(ProviderId.OPENROUTER, AiKeyBilling.Billing))
    assertEquals(AiKeyBilling.Unknown, f.keys.billing(ProviderId.OPENROUTER))
  }

  @Test fun `la risposta vale solo per la chiave a cui si riferisce (l'impronta)`() = runBlocking {
    val f = fixture()
    f.keys.set(ProviderId.GEMINI, "AIza-prima")
    val first = f.keys.fingerprint(ProviderId.GEMINI)!!
    // L'impronta non e' la chiave, e non la contiene.
    assertFalse(first.contains("AIza"))
    assertEquals(first, f.keys.fingerprint(ProviderId.GEMINI))
    // Mentre «Chiavi» chiede, la chiave cambia: la risposta per la chiave di prima non si scrive sulla nuova.
    f.keys.set(ProviderId.GEMINI, "AIza-seconda")
    assertFalse(first == f.keys.fingerprint(ProviderId.GEMINI))
    assertFalse(f.keys.setBilling(ProviderId.GEMINI, AiKeyBilling.Billing, first))
    assertEquals(AiKeyBilling.Unknown, f.keys.billing(ProviderId.GEMINI))
    // Con l'impronta giusta, sì.
    assertTrue(f.keys.setBilling(ProviderId.GEMINI, AiKeyBilling.Free, f.keys.fingerprint(ProviderId.GEMINI)!!))
    assertEquals(AiKeyBilling.Free, f.keys.billing(ProviderId.GEMINI))
  }

  @Test fun `col Keystore che non risponde salvare la stessa chiave non lancia e tiene la risposta`() = runBlocking {
    val f = fixture()
    f.keys.set(ProviderId.GROQ, "gsk_prova")
    f.keys.answer(ProviderId.GROQ, AiKeyBilling.Billing)
    f.cipher.down = true
    val before = f.cipher.decrypts
    f.keys.set(ProviderId.GROQ, "gsk_prova")
    assertEquals(AiKeyBilling.Billing, f.keys.billing(ProviderId.GROQ))
    // Una chiave diversa riparte da unknown anche senza Keystore: il confronto e' sull'impronta, non sulla chiave decifrata.
    f.keys.set(ProviderId.GROQ, "gsk_altra")
    assertEquals(AiKeyBilling.Unknown, f.keys.billing(ProviderId.GROQ))
    assertEquals("nessuna decifratura per salvare o per leggere lo stato", before, f.cipher.decrypts)
    assertNotNull(f.keys.fingerprint(ProviderId.GROQ))
  }

  @Test fun `ProviderFactory da' lo stato della chiave a chi sceglie il servizio`() = runBlocking {
    val f = fixture()
    f.keys.set(ProviderId.GROQ, "gsk_prova")
    assertEquals(AiKeyBilling.Unknown, f.factory.build(ProviderId.GROQ, f.settings.current())!!.billing)
    f.keys.answer(ProviderId.GROQ, AiKeyBilling.Billing)
    val ready = f.factory.build(ProviderId.GROQ, f.settings.current())!!
    assertEquals(AiKeyBilling.Billing, ready.billing)
    // Il resto di ReadyProvider non cambia: la copia di prima tiene lo stato.
    assertEquals(AiKeyBilling.Billing, ready.copy(chatModel = "altro").billing)
  }

  @Test fun `la tabella di P-31c, stato per stato e uso per uso`() {
    for (provider in listOf(ProviderId.GEMINI, ProviderId.GROQ)) {
      // Lavori lunghi (trascrizione): la domanda la prima volta, poi la risposta dell'utente.
      assertEquals(AiKeyCost.Ask, AiFreeOnly.cost(provider, AiKeyBilling.Unknown, AiKeyUse.LongJob))
      assertEquals(AiKeyCost.Free, AiFreeOnly.cost(provider, AiKeyBilling.Free, AiKeyUse.LongJob))
      assertEquals(AiKeyCost.Paid, AiFreeOnly.cost(provider, AiKeyBilling.Billing, AiKeyUse.LongJob))
      // H5: «Non lo so» conta come a pagamento, senza un secondo «non so» che vale sì.
      assertEquals(AiKeyCost.Paid, AiFreeOnly.cost(provider, AiKeyBilling.BillingAssumed, AiKeyUse.LongJob))
      // Domande di Aria: la regola di oggi, in ogni stato.
      AiKeyBilling.entries.forEach { assertEquals("$provider $it", AiKeyCost.Free, AiFreeOnly.cost(provider, it, AiKeyUse.Chat)) }
    }
    // Immagini (Gemini): a pagamento di serie, nessuna modifica con una chiave gratuita (non c'e' un livello gratuito).
    assertEquals(AiKeyCost.Paid, AiFreeOnly.cost(ProviderId.GEMINI, AiKeyBilling.Unknown, AiKeyUse.Image))
    assertEquals(AiKeyCost.Unavailable, AiFreeOnly.cost(ProviderId.GEMINI, AiKeyBilling.Free, AiKeyUse.Image))
    assertEquals(AiKeyCost.Paid, AiFreeOnly.cost(ProviderId.GEMINI, AiKeyBilling.Billing, AiKeyUse.Image))
    assertEquals(AiKeyCost.Paid, AiFreeOnly.cost(ProviderId.GEMINI, AiKeyBilling.BillingAssumed, AiKeyUse.Image))
    // Un modello d'immagine nell'elenco gratuito (oggi vuoto) con una chiave gratuita costerebbe zero.
    assertEquals(AiKeyCost.Free, AiFreeOnly.cost(ProviderId.GEMINI, AiKeyBilling.Free, AiKeyUse.Image, modelFree = true))
    // OpenRouter: il prezzo e' del modello, lo stato della chiave non conta; un modello non detto gratuito si paga.
    AiKeyUse.entries.forEach { use ->
      AiKeyBilling.entries.forEach { b ->
        assertEquals(AiKeyCost.Free, AiFreeOnly.cost(ProviderId.OPENROUTER, b, use, modelFree = true))
        assertEquals(AiKeyCost.Paid, AiFreeOnly.cost(ProviderId.OPENROUTER, b, use, modelFree = false))
        assertEquals(AiKeyCost.Paid, AiFreeOnly.cost(ProviderId.OPENROUTER, b, use, modelFree = null))
      }
    }
  }

  @Test fun `AiFreeOnly risponde uguale per immagini e trascrizione con la stessa chiave`() {
    for (provider in listOf(ProviderId.GEMINI, ProviderId.GROQ)) {
      for (billing in AiKeyBilling.entries) {
        val rule = AiFreeOnly.countsAsPaid(provider, billing)
        // La regola sola: la chiave conta a pagamento per tutti e due gli usi, o per nessuno.
        val longJob = AiFreeOnly.cost(provider, billing, AiKeyUse.LongJob)
        val image = AiFreeOnly.cost(provider, billing, AiKeyUse.Image)
        if (rule == true) {
          assertEquals("$provider $billing", AiKeyCost.Paid, longJob)
          assertEquals("$provider $billing", AiKeyCost.Paid, image)
        }
        if (rule == false) {
          assertEquals(AiKeyCost.Free, longJob)
          assertTrue(image != AiKeyCost.Paid)
        }
        if (rule == null) assertEquals(AiKeyBilling.Unknown, billing)
        // Con «Solo gratuiti» acceso: una chiave che conta a pagamento non passa ne' per l'uno ne' per l'altro.
        val freeOnly = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = true))
        if (rule == true) {
          assertFalse(AiFreeOnly.admits(freeOnly, provider, billing, AiKeyUse.LongJob))
          assertFalse(AiFreeOnly.admits(freeOnly, provider, billing, AiKeyUse.Image))
        }
      }
    }
    assertEquals(true, AiFreeOnly.countsAsPaid(ProviderId.GROQ, AiKeyBilling.BillingAssumed))
    assertEquals(false, AiFreeOnly.countsAsPaid(ProviderId.GEMINI, AiKeyBilling.Free))
    assertNull(AiFreeOnly.countsAsPaid(ProviderId.GEMINI, AiKeyBilling.Unknown))
    assertNull(AiFreeOnly.countsAsPaid(ProviderId.OPENROUTER, AiKeyBilling.Billing))
  }

  @Test fun `Solo gratuiti acceso o spento, cosa passa`() {
    val on = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = true))
    val off = AiSettings(modelStyle = AiModelStyleChoice(freeOnly = false))
    // Acceso: passa il gratuito e la domanda della prima volta (Unknown: si chiede prima di spendere).
    assertTrue(AiFreeOnly.admits(on, ProviderId.GROQ, AiKeyBilling.Free, AiKeyUse.LongJob))
    assertTrue(AiFreeOnly.admits(on, ProviderId.GROQ, AiKeyBilling.Unknown, AiKeyUse.LongJob))
    assertFalse(AiFreeOnly.admits(on, ProviderId.GEMINI, AiKeyBilling.Unknown, AiKeyUse.Image))
    assertFalse(AiFreeOnly.admits(on, ProviderId.GEMINI, AiKeyBilling.Free, AiKeyUse.Image))
    // Le domande di Aria su Groq e Gemini non cambiano con l'interruttore (la regola di oggi).
    AiKeyBilling.entries.forEach { assertTrue(AiFreeOnly.admits(on, ProviderId.GEMINI, it, AiKeyUse.Chat)) }
    // Spento: passa tutto quello che esiste; non passa solo l'immagine con una chiave gratuita.
    AiKeyBilling.entries.forEach { assertTrue(AiFreeOnly.admits(off, ProviderId.GROQ, it, AiKeyUse.LongJob)) }
    assertTrue(AiFreeOnly.admits(off, ProviderId.GEMINI, AiKeyBilling.Billing, AiKeyUse.Image))
    assertFalse(AiFreeOnly.admits(off, ProviderId.GEMINI, AiKeyBilling.Free, AiKeyUse.Image))
    // OpenRouter con l'interruttore: solo i modelli gratuiti, come la regola di oggi (R6-C2).
    assertTrue(AiFreeOnly.admits(on, ProviderId.OPENROUTER, AiKeyBilling.Unknown, AiKeyUse.LongJob, modelFree = true))
    assertFalse(AiFreeOnly.admits(on, ProviderId.OPENROUTER, AiKeyBilling.Unknown, AiKeyUse.LongJob, modelFree = null))
    assertTrue(AiFreeOnly.admits(off, ProviderId.OPENROUTER, AiKeyBilling.Unknown, AiKeyUse.Image, modelFree = false))
  }

  @Test fun `le firme di prima di ReadyProvider restano nel bytecode`() {
    val cls = ReadyProvider::class.java
    val r37 = listOf(ChatProvider::class.java, String::class.java, String::class.java, String::class.java, String::class.java, ModelCatalogue::class.java)
    assertNotNull("il costruttore della R37", runCatching { cls.getConstructor(*r37.toTypedArray()) }.getOrNull())
    assertNotNull("la copy della R37", cls.declaredMethods.firstOrNull { it.name == "copy" && it.parameterTypes.toList() == r37 })
    assertNotNull("il costruttore coi valori di serie della R37", cls.declaredConstructors.firstOrNull {
      it.parameterTypes.toList().take(6) == r37 && it.parameterCount == 8 && it.parameterTypes[6] == Int::class.javaPrimitiveType
    })
    assertNotNull("copy\$default della R37", cls.declaredMethods.firstOrNull { it.name == "copy\$default" && it.parameterCount == 9 })
    // I campi di prima mantengono il loro componentN.
    (1..6).forEach { n -> assertNotNull("component$n", cls.declaredMethods.firstOrNull { it.name == "component$n" }) }
    assertEquals(AiKeyBilling::class.java, cls.getMethod("component7").returnType)
  }
}
