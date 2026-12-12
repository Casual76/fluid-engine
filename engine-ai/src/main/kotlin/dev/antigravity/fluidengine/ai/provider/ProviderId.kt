package dev.antigravity.fluidengine.ai.provider

/**
 * I servizi che l'assistente sa usare, ognuno con la chiave dell'utente. L'ordine di
 * dichiarazione e' anche l'ordine di default con cui rispondono (Groq -> Gemini -> OpenRouter):
 * Groq perche' e' il piu' veloce e gratuito, Gemini perche' e' gratuito e largo, OpenRouter per
 * ultimo perche' i suoi modelli migliori costano. Mistral entra solo nella trascrizione.
 */
enum class ProviderId(val id: String, val label: String) {
  GROQ("groq", "Groq"),
  GEMINI("gemini", "Gemini"),
  OPENROUTER("openrouter", "OpenRouter"),
  MISTRAL("mistral", "Mistral");

  companion object {
    fun fromId(id: String?): ProviderId? = entries.firstOrNull { it.id == id }

    /** L'ordine con cui l'app parte, prima che l'utente lo tocchi. */
    val defaultOrder: List<ProviderId> = entries.filterNot { it == MISTRAL }

    val transcriptionOrder: List<ProviderId> = entries.toList()
  }
}
