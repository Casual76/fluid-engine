package dev.antigravity.fluidengine.ai.keys

import dev.antigravity.fluidengine.ai.provider.ProviderId

/**
 * R38 · P-31c · **La fatturazione di una chiave** Gemini o Groq, come l'ha detta l'utente in «Chiavi» di PampAI (decisioni
 * G3 e H5 del 9/12/2026). Si chiede **una volta per chiave**, non a ogni lavoro; una chiave nuova riparte da [Unknown]
 * (V3-10): lo stato sta in [AiKeyStore] accanto alla chiave, e [AiKeyStore.set] lo azzera quando la chiave cambia.
 *
 * - [Unknown]: l'utente non ha mai risposto (di serie);
 * - [Free]: «no», la chiave e' gratuita (fino al tetto del giorno del servizio);
 * - [Billing]: «sì», la chiave ha la fatturazione attiva;
 * - [BillingAssumed]: «Non lo so» (H5): **conta come [Billing]** finche' l'utente non lo dice. «Chiavi» mostra «Non lo so
 *   (conta a pagamento)» e si puo' cambiare. Non c'e' la regola «un secondo "non so" vale "sì"».
 *
 * Su OpenRouter il prezzo e' del modello (`:free`, il catalogo), non della chiave: lo stato non vale ([applies]).
 * Cosa vuol dire per ogni uso lo dice una regola sola, [AiFreeOnly.cost].
 *
 * @property id la forma sul filo e nel deposito: `unknown`, `free`, `billing`, `billing_assumed`.
 */
enum class AiKeyBilling(val id: String) {
  Unknown("unknown"),
  Free("free"),
  Billing("billing"),
  BillingAssumed("billing_assumed"),
  ;

  companion object {
    /** Lo stato da [id]; un valore sconosciuto (o null) vale [Unknown]: nel dubbio, si richiede. */
    fun of(id: String?): AiKeyBilling = entries.firstOrNull { it.id == id } ?: Unknown

    /** Le chiavi che hanno uno stato: Gemini e Groq. Su OpenRouter il prezzo e' del modello. */
    fun applies(provider: ProviderId): Boolean = provider == ProviderId.GEMINI || provider == ProviderId.GROQ
  }
}

/**
 * R38 · P-31c · Per cosa si usa una chiave, nella regola di [AiFreeOnly.cost] (le colonne della tabella di P-31c):
 * [Chat] le domande di Aria, [LongJob] i lavori lunghi (la trascrizione di P-36 e P-37), [Image] le immagini (P-33, P-32).
 */
enum class AiKeyUse { Chat, LongJob, Image }

/**
 * R38 · P-31c · Cosa costa un uso con una chiave ([AiFreeOnly.cost]): [Free] gratuito (fino al tetto del giorno),
 * [Paid] a pagamento (stima, tetto, conferma), [Ask] la domanda della prima volta in «Chiavi» prima di spendere (un lavoro
 * lungo si ferma in `key_billing`, P-36 § 6), [Unavailable] non si puo' fare con questa chiave (una modifica di foto con
 * una chiave Gemini gratuita: `image_no_model`).
 */
enum class AiKeyCost { Free, Paid, Ask, Unavailable }
