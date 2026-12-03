package dev.antigravity.fluidengine.ai.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R4 · Le frasi fisse delle righe di stato ([AiStatusPhrases]): quante sono, quali strumenti coprono, come si sceglie
 * quella del ragionamento e come esce il riassunto.
 */
class AiStatusPhrasesTest {

  /**
   * I nomi veri degli strumenti: quelli di PampAI (`ToolRegistry` dell'app, 26/11/2026), dell'engine (i built-in), di
   * Universal Converter, i gruppi di Fluid Transit e di ClasseViva col dominio davanti come li chiama il ponte
   * (`<dominio>_<tool>`), e nomi tipici dei connettori MCP (GitHub, Notion, Slack, Linear, Google).
   */
  private val realTools = listOf(
    // PampAI
    "aiuto", "app_collegate", "app_in_primo_piano", "app_installate", "apri_app", "apri_impostazioni", "apri_url", "batteria",
    "calcola", "cerca_web", "chiama", "condividi", "consumo", "contatto_cerca", "contatto_dettaglio", "conversazioni_cerca",
    "converti_unita", "data_calcola", "definizione", "dimentica", "dispositivo_info", "email_prepara", "eventi_calendario",
    "evento_crea", "evento_elimina", "evento_modifica", "fuso_orario", "impostazioni_pampai", "leggi_pagina", "luminosita",
    "media_sistema", "memoria_dispositivo", "memoria_elenco", "messaggio_prepara", "modalita_suoneria", "musica_adesso",
    "musica_apri", "musica_cerca", "musica_coda", "musica_controllo", "musica_download", "musica_playlist",
    "musica_radio", "musica_recenti", "musica_riproduci", "musica_salva", "musica_shuffle_ripeti", "musica_volume",
    "non_disturbare", "notifica_chiudi", "notifiche_recenti", "playlist_brani", "posizione", "promemoria_crea",
    "promemoria_elenco", "promemoria_elimina", "ricorda", "rotazione", "schermo_guarda", "schermo_leggi", "screenshot",
    "sveglia_crea", "sveglia_disattiva", "sveglia_posticipa", "sveglia_prossima", "timer_crea", "timer_elimina", "torcia",
    "traduci_schermo", "valuta", "volume", "wikipedia",
    // engine
    "cerca_strumenti", "altri_tool", "apri_categoria", "apri_sottocategoria", "modello_avanzato",
    // Universal Converter
    "annulla_conversione", "apri_convertitore", "conversioni_possibili", "converti_file", "formato_cerca",
    "stato_conversione", "scarica_pacchetto",
    // Fluid Transit e ClasseViva, col dominio davanti
    "trasporti_cerca_fermata", "trasporti_prossimi_passaggi", "trasporti_itinerario", "trasporti_live_ritardi",
    "scuola_voti_materia", "scuola_compiti", "scuola_assenze", "scuola_lezioni_oggi", "scuola_agenda",
    "meteo_previsioni", "meteo_oggi", "note_cerca", "note_crea", "mail_cerca", "mail_invia", "galleria_cerca_foto",
    // connettori
    "github_create_issue", "github_list_pull_requests", "notion_search", "slack_post_message", "linear_list_issues",
    "google_calendar_list_events", "getWeatherForecast", "drive_search_files",
  )

  @Test fun `quasi tutti gli strumenti veri hanno la loro frase, e la frase non e' mai vuota`() {
    val unknown = realTools.filterNot { AiStatusPhrases.tool(it).known }
    // Restano generici solo quelli che non dicono cosa fanno.
    assertEquals("sconosciuti: $unknown", emptyList<String>(), unknown)
    for (name in realTools) {
      val p = AiStatusPhrases.tool(name)
      assertTrue(name, p.line.isNotBlank())
      assertEquals(name, AiStatusPhrases.KindTool, p.kind)
    }
  }

  @Test fun `le frasi giuste per gli strumenti tipici, in italiano e in inglese`() {
    fun it(name: String) = AiStatusPhrases.tool(name, "it").line
    fun en(name: String) = AiStatusPhrases.tool(name, "en").line
    assertEquals("Leggo il meteo", it("meteo_previsioni"))
    assertEquals("Reading the weather", en("meteo_previsioni"))
    assertEquals("Leggo il meteo", it("getWeatherForecast"))
    assertEquals("weather", AiStatusPhrases.tool("meteo_oggi").icon)
    assertEquals("Controllo i voti", it("scuola_voti_materia"))
    assertEquals("Guardo il calendario", it("eventi_calendario"))
    assertEquals("Aggiungo un evento", it("evento_crea"))
    assertEquals("Modifico un evento", it("evento_modifica"))
    assertEquals("Tolgo un evento", it("evento_elimina"))
    assertEquals("Preparo una mail", it("email_prepara"))
    assertEquals("Invio la mail", it("mail_invia"))
    assertEquals("Controllo il volume", it("musica_volume"))
    assertEquals("Metto la musica", it("musica_riproduci"))
    assertEquals("Imposto una sveglia", it("sveglia_crea"))
    assertEquals("Spengo una sveglia", it("sveglia_disattiva"))
    assertEquals("Fermo un timer", it("timer_ferma"))
    assertEquals("Mi segno un ricordo", it("ricorda"))
    assertEquals("Dimentico un ricordo", it("dimentica"))
    assertEquals("Controllo il telefono", it("memoria_dispositivo"))
    assertEquals("Traduco", it("traduci_schermo"))
    assertEquals("Faccio la conversione", it("converti_file"))
    assertEquals("Cerco nelle conversazioni", it("conversazioni_cerca"))
    assertEquals("Guardo gli orari dei mezzi", it("trasporti_prossimi_passaggi"))
    assertEquals("Cerco il percorso", it("trasporti_itinerario"))
    assertEquals("Cerco lo strumento giusto", it("cerca_strumenti"))
    assertEquals("Leggo la pagina", it(AiStatusPhrases.StepPage))
    assertEquals("Leggo la pagina", it("leggi_pagina"))
    assertEquals("Cerco sul web", it("cerca_web"))
    assertEquals("Apro la pagina web", it("apri_url"))
    assertEquals("Guardo il codice", it("github_list_pull_requests"))
    assertEquals("Cerco nei documenti", it("notion_search"))
    assertEquals("Invio un messaggio", it("slack_post_message"))
  }

  @Test fun `uno strumento fuori catalogo dice Uso col nome dell'app`() {
    val named = AiStatusPhrases.tool("motore_stato", "it", hasApp = true, appName = "Universal Converter")
    assertEquals("Uso Universal Converter", named.line)
    assertFalse(named.known)
    assertEquals(AiStatusPhrases.IconTool, named.icon)
    assertEquals("Using Fluid Weather", AiStatusPhrases.tool("zzz", "en", hasApp = true, appName = "Fluid Weather").line)
    assertEquals("Uso un'app", AiStatusPhrases.tool("crea_qualcosa", "it", hasApp = true).line)
    assertEquals("Uso uno strumento", AiStatusPhrases.tool("motore_stato", "it").line)
    assertEquals("Using a tool", AiStatusPhrases.tool("zzz", "en").line)
    // Uno strumento del catalogo resta la sua frase anche col nome dell'app.
    assertEquals("Leggo il meteo", AiStatusPhrases.tool("meteo_previsioni", "it", hasApp = true, appName = "Fluid Weather").line)
  }

  @Test fun `una riga scritta a mano diventa una frase fissa, e il suo testo non esce`() {
    assertEquals("Controllo i voti", AiStatusPhrases.fromLine("Controllo i voti", "it").line)
    assertEquals("Leggo il meteo", AiStatusPhrases.fromLine("Controllo il meteo", "it").line)
    assertEquals("Leggo la posta", AiStatusPhrases.fromLine("Leggo la mail di Claude Martin", "it", hasApp = true).line)
    assertEquals("Guardo il calendario", AiStatusPhrases.fromLine("Apro il calendario di Kimi", "it").line)
    assertEquals("Uso un'app", AiStatusPhrases.fromLine("Scrivo a Gemma Rossi", "it", hasApp = true).line)
    assertEquals("Uso Pampa Mail", AiStatusPhrases.fromLine("Scrivo a Gemma Rossi", "it", hasApp = true, appName = "Pampa Mail").line)
    val model = AiStatusPhrases.fromLine("Chiedo a llama-3.1-8b-instant su Groq", "it", seed = 5)
    assertEquals(AiStatusPhrases.KindThinking, model.kind)
    assertEquals(AiStatusPhrases.thinking(AiStatusPhrases.firstThinking(5), "it"), model.line)
    assertTrue(AiStatusPhrases.isPhrase("Leggo il meteo"))
    assertTrue(AiStatusPhrases.isPhrase("Reading the weather"))
    assertFalse(AiStatusPhrases.isPhrase("Scrivo a Gemma Rossi"))
  }

  @Test fun `tante frasi del ragionamento, una per ragionamento, mai la stessa due volte di fila`() {
    val n = AiStatusPhrases.ThinkingCount
    assertTrue("almeno 40 frasi: $n", n >= 40)
    // Giocose ma mai un errore o una presa in giro: niente parole che lo farebbero pensare.
    val bad = Regex("(?i)errore|sbagli|ops|oops|non so|non capisco|difficile|stupid|error|wrong|confus|lost|perso")
    val off = (0 until n).flatMap { listOf(AiStatusPhrases.thinking(it), AiStatusPhrases.thinking(it, "en")) }.filter { bad.containsMatchIn(it) }
    assertEquals("frasi che sembrano un errore: $off", emptyList<String>(), off)
    assertEquals(n, (0 until n).map { AiStatusPhrases.thinking(it) }.toSet().size)
    assertEquals(n, (0 until n).map { AiStatusPhrases.thinking(it, "en") }.toSet().size)
    var i = AiStatusPhrases.firstThinking("una domanda".hashCode())
    val seen = LinkedHashSet<Int>()
    repeat(n) {
      seen += i
      val next = AiStatusPhrases.nextThinking(i)
      assertNotEquals(i, next)
      i = next
    }
    assertEquals("il giro le tocca tutte prima di ripeterne una", n, seen.size)
    for (k in 0 until n) assertEquals(k, AiStatusPhrases.thinkingIndexOf(AiStatusPhrases.thinking(k, "en")))
  }

  @Test fun `le frasi stanno su una riga di telefono`() {
    val all = (0 until AiStatusPhrases.ThinkingCount).flatMap { listOf(AiStatusPhrases.thinking(it), AiStatusPhrases.thinking(it, "en")) } +
      AiStatusPhrases.toolLines() + AiStatusPhrases.toolLines("en")
    assertTrue("frasi in tutto: ${all.size}", all.size >= 200)
    val long = all.filter { it.length > 34 }
    assertEquals("troppo lunghe per una riga: $long", emptyList<String>(), long)
  }

  @Test fun `il riassunto del ragionamento - le prime parole, una riga, senza markdown`() {
    assertEquals("Analizzo il peso del voto", AiStatusPhrases.thoughtPreview("**Analizzo il peso del voto**\n\nIl 5½ ha peso pieno e…"))
    assertEquals("Il voto pesa molto sulla media", AiStatusPhrases.thoughtPreview("Il voto  pesa\nmolto sulla *media*"))
    val long = "Sto confrontando i voti del quadrimestre con il peso di ciascuno per capire quanto il cinque e mezzo sposti la media e cosa serva alla verifica di recupero"
    val cut = AiStatusPhrases.thoughtPreview(long)!!
    assertTrue(cut, cut.length <= AiStatusPhrases.ThoughtMaxChars)
    assertTrue(cut, cut.endsWith("…"))
    assertTrue(cut, long.startsWith(cut.removeSuffix("…")))
    assertFalse(cut, cut.contains('\n'))
    assertNull(AiStatusPhrases.thoughtPreview("  \n ** ** "))
    // Il trattino basso resta dentro le parole (un nome di tool, una chiave che il ponte deve ancora riconoscere).
    assertEquals("Uso meteo_previsioni per domani", AiStatusPhrases.thoughtPreview("Uso `meteo_previsioni` per _domani_"))
    // Il segreto finto e' spezzato con un pezzo vuoto: nel sorgente non ha la forma di una chiave vera.
    val fake = "gsk_${""}R7tY2uI9oP4aS1dF6gH3"
    assertEquals("La chiave $fake", AiStatusPhrases.thoughtPreview("La chiave $fake"))
  }

  @Test fun `il riassunto intero - il titolo come passo, i paragrafi, il tetto`() {
    val t = AiStatusPhrases.thought("**Capisco cosa pesa**\n\nIl voto ha *peso pieno*:\ndevo vedere gli altri.\n\nPoi calcolo il recupero.")!!
    assertEquals("Capisco cosa pesa", t.title)
    assertEquals("Il voto ha peso pieno: devo vedere gli altri.\n\nPoi calcolo il recupero.", t.text)
    val plain = AiStatusPhrases.thought("Solo un paragrafo, senza titolo")!!
    assertNull(plain.title)
    assertEquals("Solo un paragrafo, senza titolo", plain.text)
    assertEquals(AiStatusThought("Solo il titolo", null), AiStatusPhrases.thought("**Solo il titolo**"))
    assertNull(AiStatusPhrases.thought(" \n ** ** \n "))
    val long = AiStatusPhrases.thought("parola ".repeat(400))!!.text!!
    assertTrue(long.length <= AiStatusPhrases.ThoughtTextMaxChars)
    assertTrue(long.endsWith("…"))
  }

  @Test fun `la sequenza - il ragionamento che continua prende il posto, uno nuovo si aggiunge`() {
    val think = AiStatusStep(AiStatusPhrases.KindThinking, "Rimugino…")
    val withSummary = think.copy(title = "Capisco", text = "Il voto pesa")
    val grown = think.copy(title = "Capisco", text = "Il voto pesa molto")
    val tool = AiStatusStep(AiStatusPhrases.KindTool, "Controllo i voti", app = "dev.pampa.app", icon = "grades")
    var steps = AiStatusStep.append(emptyList(), think)
    steps = AiStatusStep.append(steps, withSummary)
    steps = AiStatusStep.append(steps, grown)
    assertEquals("il riassunto che cresce resta un passo solo", listOf(grown), steps)
    steps = AiStatusStep.append(steps, think)
    assertEquals("un ragionamento senza riassunto tiene quello di prima", listOf(grown), steps)
    steps = AiStatusStep.append(steps, tool)
    steps = AiStatusStep.append(steps, tool)
    // R5 C3 (W3 Sol 5): due azioni sono due passi anche con la stessa frase; i reinvii si scartano dal numero dell'evento.
    assertEquals("lo stesso strumento due volte di fila sono due azioni", listOf(grown, tool, tool), steps)
    val next = AiStatusStep(AiStatusPhrases.KindThinking, "Frullo le idee…", text = "Confronto")
    val other = next.copy(title = "Un altro punto", text = "Nuovo paragrafo")
    steps = AiStatusStep.append(AiStatusStep.append(steps, next), other)
    assertEquals("un riassunto nuovo nello stesso ragionamento e' un paragrafo nuovo", listOf(grown, tool, tool, next, other), steps)
    var many = emptyList<AiStatusStep>()
    repeat(AiStatusStep.MaxSteps + 20) { many = AiStatusStep.append(many, tool.copy(line = "passo $it")) }
    assertEquals(AiStatusStep.MaxSteps, many.size)
    assertEquals("passo ${AiStatusStep.MaxSteps + 19}", many.last().line)
  }
}
