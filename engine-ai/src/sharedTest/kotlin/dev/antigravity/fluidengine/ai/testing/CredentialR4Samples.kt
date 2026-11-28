package dev.antigravity.fluidengine.ai.testing

/** Un solo corpus per i due consumatori. Le credenziali sintetiche sono spezzate nel sorgente. */
internal object CredentialR4Samples {
  data class Secret(val label: String, val text: String, val value: String, val tail: String? = null) {
    fun leaksIn(text: String): Boolean = listOfNotNull(value, tail).any {
      Regex("(?<![A-Za-z0-9_-])" + Regex.escape(it) + "(?![A-Za-z0-9_+=/-])").containsMatchIn(text)
    }
  }

  private val oauth = "ya29.${""}Zt6GA_9dLd3Js4K"
  private val github = "ghp_${""}Oa78YxR5LzNM92DemoOnly"
  private val stripe = "sk_live_${""}7uB9rXpV47jQQs"
  private val client = "Az8Xd2Pt${""}7Qw4Hm9V"
  private val opaque = "Nf7Za3Kq${""}p4Rd2VjLm9"
  private val refresh = "Qr5Fs9Ux${""}3Pd7Lc2V"
  private val bearerTail = "+XYZ/${""}esempio="
  private val bearer = "abcdef1234567890$bearerTail"
  private val jwt = "eyJ${""}hbGciOiJIUzI1NiJ9.eyJzdWIiOiJ6cTh4In0.Qm9Xp2Lk7Rt4Vz1N"
  private val gsk = "gsk_${""}R7tY2uI9"
  private val google = "AIza${""}Zt6GA_9dLd"
  private val openRouter = "sk-or-${""}Q8F2V4K7"
  private val openAi = "sk-${""}D3Pc8Mz46T5Kq92N"
  private val githubOauth = "gho_${""}Fu52CbY9TpHG63"
  private val stripeRestricted = "rk_live_${""}K9d6Wf2eYt3A9c"

  private val openAiProject = "sk-proj-${""}D3Pc8Mz46_T5Kq92-N"
  private val anthropic = "sk-${""}ant-${""}Vk7Fm8xR9_T4Lc2-Z"

  val secrets = listOf(
    Secret("access_token assegnato", "ricevuto access_token=$oauth", oauth),
    Secret("access_token JSON", """ricevuto {"access_token":"$oauth"}""", oauth),
    Secret("OAuth senza etichetta", "ricevuto $oauth", oauth),
    Secret("GitHub", "ricevuto $github", github),
    Secret("Stripe", "ricevuto $stripe", stripe),
    Secret("client_secret", "ricevuto client_secret = $client", client),
    Secret("token in italiano", "ricevuto: il token è $opaque", opaque),
    Secret("token in inglese", "ricevuto: my token is $opaque", opaque),
    Secret("token etichettato", "ricevuto token: $opaque", opaque),
    Secret("refresh_token", """ricevuto {'refresh_token': '$refresh'}""", refresh),
    Secret("Bearer", "ricevuto Bearer $bearer", bearer, bearerTail),
    Secret("Authorization", "ricevuto Authorization: Bearer $bearer", bearer, bearerTail),
    Secret("JWT", "ricevuto $jwt", jwt),
    Secret("Groq corto", "ricevuto $gsk", gsk),
    Secret("Google corto", "ricevuto $google", google),
    Secret("OpenRouter corto", "ricevuto $openRouter", openRouter),
    Secret("OpenAI", "ricevuto $openAi", openAi),
    Secret("OpenAI progetto", "ricevuto $openAiProject", openAiProject),
    Secret("Anthropic", "ricevuto $anthropic", anthropic),
    Secret("GitHub OAuth", "ricevuto $githubOauth", githubOauth),
    Secret("Stripe limitata", "ricevuto $stripeRestricted", stripeRestricted),
  )

  val ordinary = listOf(
    "Il token è una parola comune.",
    "Il token scade domani.",
    "Un token",
    "Il token è 123456.",
    "Codice breve token: 1234.",
    "Nel manuale access_token=42 è un esempio.",
    """Il modello usa {"client_secret":"AB12"} come esempio.""",
    "Bearer 123456 è un codice breve.",
    "Il contatore dei token distingue ogni token.",
    "Il mio progetto è github.com/alessio/task-manager-android-app",
    "Sto studiando risk-management-framework per la tesi",
    "Uso flask-restful-api-tutorial e kiosk-mode-for-android-tablets",
    "Leggo https://example.org/how-to-ask-questions-effectively",
    "Uso desk-organizer-premium-2025",
    "Il token è crittograficamente firmato",
    "The token is cryptographically signed",
    "Uso sketch-renderer-compose e sk-lint-report-generator",
    "La libreria si chiama sk-internationalization-tools",
    "Il progetto estrattore-task-manager-kotlin-android è in sviluppo",
  )
}
