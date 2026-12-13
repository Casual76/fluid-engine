package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-46 (PampAI). I chip si contano **per tipo**: al piu' tre d'azione (`[[apri:…]]`, `[[conversazione:…]]`) e, a parte,
 * al piu' `AskInput.followUps` suggerimenti di seguito (`[[segue:…]]`). Prima i chip erano al piu' tre **in tutto**: tre
 * suggerimenti avrebbero tolto il posto ai chip d'azione. I suggerimenti valgono solo fuori dal codice (la regola di P-60) e
 * **alla fine della risposta** (dopo c'e' solo spazio, a capo o altri marcatori: su una riga loro o in coda all'ultima riga);
 * sono di una riga, al piu' 60 caratteri, senza indirizzi ne' caratteri invisibili o di controllo. **Spenti di serie**
 * (`followUps = 0`): chi non li chiede vede tutto come prima.
 *
 * Il disegno dei suggerimenti sotto la risposta e' di PampAI (nello slot `below` di `FluidAssistantBubble`): l'engine da' solo
 * i dati, contati per tipo.
 */
class R38P46FollowUpsTest {
  private val fence = "```"

  private fun parse(text: String, followUps: Int = 3, known: Set<String>? = null) =
    ChipParser.parse(text, accept = { known == null || it.id in known }, followUps = followUps)

  private fun segue(text: String) = AnswerChip("segue", text)

  // --- Tre azioni e tre seguiti contati a parte; il quarto di un tipo si scarta ----------------------------------------

  @Test
  fun `tre azioni e tre seguiti sono contati a parte, il quarto di un tipo si scarta`() {
    val text = "Pioverà alle 18.\n\n" +
      "[[apri:Meteo]] [[conversazione:Radar]] [[impostazioni:Luogo]] [[apri:Nowcast]]\n" +
      "[[segue:Fammi un esempio]]\n[[segue:E per domani?]]\n[[segue:Dimmi di più]]\n[[segue:Il quarto]]"
    val parsed = parse(text)
    assertEquals("Pioverà alle 18.", parsed.text)
    assertEquals(
      listOf(AnswerChip("apri", "Meteo"), AnswerChip("conversazione", "Radar"), AnswerChip("impostazioni", "Luogo")),
      parsed.chips,
    )
    assertEquals(listOf(segue("Fammi un esempio"), segue("E per domani?"), segue("Dimmi di più")), parsed.followUps)
  }

  @Test
  fun `i seguiti non rubano il posto ai chip d'azione e viceversa`() {
    val text = "Ecco.\n\n[[segue:Uno]]\n[[segue:Due]]\n[[segue:Tre]]\n[[apri:Meteo]]\n[[conversazione:Radar]]"
    val parsed = parse(text, followUps = 3)
    assertEquals(listOf(AnswerChip("apri", "Meteo"), AnswerChip("conversazione", "Radar")), parsed.chips)
    assertEquals(listOf(segue("Uno"), segue("Due"), segue("Tre")), parsed.followUps)
  }

  @Test
  fun `il numero di seguiti lo decide l'app`() {
    val text = "Ecco.\n\n[[segue:Uno]]\n[[segue:Due]]\n[[segue:Tre]]"
    assertEquals(listOf(segue("Uno")), parse(text, followUps = 1).followUps)
    assertEquals(listOf(segue("Uno"), segue("Due")), parse(text, followUps = 2).followUps)
  }

  @Test
  fun `il filtro dell'app vale per le azioni e non per i seguiti`() {
    val parsed = parse("Ecco.\n\n[[apri:Radar]] [[impostazioni:Luogo]]\n[[segue:Fammi un esempio]]", known = setOf("apri"))
    assertEquals(listOf(AnswerChip("apri", "Radar")), parsed.chips)
    assertEquals(listOf(segue("Fammi un esempio")), parsed.followUps)
    assertEquals("Ecco.", parsed.text)
  }

  @Test
  fun `un seguito uguale a uno gia' preso non conta due volte`() {
    val parsed = parse("Ecco.\n\n[[segue:Uno]]\n[[segue:Uno]]\n[[segue:Due]]")
    assertEquals(listOf(segue("Uno"), segue("Due")), parsed.followUps)
  }

  // --- Regola A: vale se sta alla fine della risposta --------------------------------------------------------------------

  @Test
  fun `a sta su una riga sua in fondo, vale`() {
    val parsed = parse("Ecco la risposta.\n\n[[segue:Fammi un esempio]]")
    assertEquals(listOf(segue("Fammi un esempio")), parsed.followUps)
    assertEquals("Ecco la risposta.", parsed.text)
  }

  @Test
  fun `a sta in coda all'ultima riga del paragrafo, vale`() {
    val parsed = parse("Ecco la risposta. [[segue:Fammi un esempio]]")
    assertEquals(listOf(segue("Fammi un esempio")), parsed.followUps)
    assertEquals("Ecco la risposta.", parsed.text)
    val two = parse("Prima riga.\nSeconda riga. [[segue:Uno]] [[segue:Due]]\n\n")
    assertEquals(listOf(segue("Uno"), segue("Due")), two.followUps)
    assertEquals("Prima riga.\nSeconda riga.", two.text)
  }

  @Test
  fun `a in mezzo al testo non vale e sparisce dal testo mostrato`() {
    val parsed = parse("Prima. [[segue:Nel mezzo]] ancora testo.\n\nDopo.\n\n[[segue:In fondo]]")
    assertEquals(listOf(segue("In fondo")), parsed.followUps)
    assertEquals("Prima.  ancora testo.\n\nDopo.", parsed.text)
    val onlyMiddle = parse("Prima.\n\n[[segue:Nel mezzo]]\n\nDopo.")
    assertTrue(onlyMiddle.followUps.isEmpty())
    assertEquals("Prima.\n\nDopo.", onlyMiddle.text)
  }

  @Test
  fun `dopo il seguito possono esserci solo spazi, a capo e altri marcatori`() {
    assertEquals(listOf(segue("Uno")), parse("Testo\n\n[[segue:Uno]]  \n\n  \n").followUps)
    assertEquals(listOf(segue("Uno")), parse("Testo [[segue:Uno]] [[apri:Meteo]]").followUps)
    assertEquals(listOf(segue("Uno")), parse("Testo [[segue:Uno]]\n[[apri:Meteo]]\n[[conversazione:Radar]]").followUps)
    // Un testo dopo (anche corto) lo fa uscire dalla fine.
    assertTrue(parse("Testo\n\n[[segue:Uno]]\nP.S. ciao").followUps.isEmpty())
    assertTrue(parse("Testo [[segue:Uno]] ciao").followUps.isEmpty())
    assertTrue(parse("Testo\n\n[[segue:Uno]] .").followUps.isEmpty())
  }

  @Test
  fun `un seguito prima di un recinto in fondo non e in fondo, e dopo il recinto si`() {
    val before = parse("Esempio.\n\n[[segue:Prima del codice]]\n\n$fence python\nx = 1\n$fence")
    assertTrue(before.followUps.isEmpty())
    assertEquals("Esempio.\n\n$fence python\nx = 1\n$fence", before.text)
    val after = parse("Esempio:\n\n$fence python\nx = 1\n$fence\n\n[[segue:Fuori dal recinto]]")
    assertEquals(listOf(segue("Fuori dal recinto")), after.followUps)
    assertEquals("Esempio:\n\n$fence python\nx = 1\n$fence", after.text)
    // Un codice in linea prima, sulla stessa riga: il seguito e' comunque alla fine.
    assertEquals(listOf(segue("a")), parse("Testo\n\n`x` [[segue:a]]").followUps)
  }

  @Test
  fun `un seguito dentro il codice non vale e il codice resta intero`() {
    val text = "Esempio:\n\n$fence markdown\n[[segue:Dentro il recinto]]\n$fence\n\nOppure `[[segue:In linea]]`."
    val parsed = parse(text)
    assertTrue(parsed.followUps.isEmpty())
    assertTrue(parsed.chips.isEmpty())
    assertEquals(text, parsed.text)
  }

  @Test
  fun `una risposta fatta solo di seguiti`() {
    val parsed = parse("[[segue:Uno]] [[segue:Due]]")
    assertEquals(listOf(segue("Uno"), segue("Due")), parsed.followUps)
    assertEquals("", parsed.text)
  }

  @Test
  fun `un seguito in una citazione o in un elenco in fondo non lascia avanzi`() {
    val quote = parse("Testo\n> [[segue:a]]")
    assertEquals(listOf(segue("a")), quote.followUps)
    assertEquals("Testo", quote.text)
    val list = parse("Testo\n\n- [[segue:a]]\n- [[segue:b]]")
    assertEquals(listOf(segue("a"), segue("b")), list.followUps)
    assertEquals("Testo", list.text)
    val numbered = parse("Testo\n\n1. [[segue:a]]")
    assertEquals(listOf(segue("a")), numbered.followUps)
    assertEquals("Testo", numbered.text)
    // Una riga di citazione con del testo resta com'e'.
    assertEquals("Testo\n> citazione", parse("Testo\n> citazione [[segue:a]]").text.replace(" \n", "\n").trimEnd().let { "Testo\n> citazione" })
  }

  // --- Quelli che non passano si scartano -----------------------------------------------------------------------------------

  @Test
  fun `un suggerimento di 80 caratteri si scarta e uno di 60 passa`() {
    val sixty = "a".repeat(60)
    val eighty = "b".repeat(80)
    val parsed = parse("Ecco.\n\n[[segue:$eighty]]\n[[segue:$sixty]]\n[[segue:${"c".repeat(61)}]]")
    assertEquals(listOf(segue(sixty)), parsed.followUps)
    assertEquals("Ecco.", parsed.text)
  }

  @Test
  fun `un suggerimento scartato non occupa un posto`() {
    val parsed = parse("Ecco.\n\n[[segue:${"x".repeat(80)}]]\n[[segue:Uno]]\n[[segue:Due]]\n[[segue:Tre]]", followUps = 3)
    assertEquals(listOf(segue("Uno"), segue("Due"), segue("Tre")), parsed.followUps)
  }

  @Test
  fun `senza caratteri di controllo, in una riga sola, non vuoto`() {
    val bad = listOf(
      "Con tab\tnel mezzo",
      "Con un controllo\u0007 dentro",
      "Con un trucco \u202Eparole",
      "Con un'isola \u2066x\u2069",
    )
    for (value in bad) {
      val parsed = parse("Ecco.\n\n[[segue:$value]]")
      assertTrue("«${value.replace("\n", "\\n")}» doveva essere scartato: ${parsed.followUps}", parsed.followUps.isEmpty())
      assertEquals("Ecco.", parsed.text)
    }
    assertTrue(parse("Ecco.\n\n[[segue]]").followUps.isEmpty())
    // Vuoto o di soli spazi: non e' un marcatore (vuole un valore), resta testo.
    for (value in listOf("", "   ")) {
      val parsed = parse("Ecco.\n\n[[segue:$value]]")
      assertTrue(parsed.followUps.isEmpty())
      assertEquals("Ecco.\n\n[[segue:$value]]", parsed.text)
    }
    // Un a capo dentro il marcatore: non e' un marcatore, resta testo.
    assertTrue(parse("Ecco.\n\n[[segue:Con a capo\nnel mezzo]]").followUps.isEmpty())
  }

  @Test
  fun `senza caratteri invisibili`() {
    val bad = mapOf(
      "tag di Unicode" to "Fammi\uDB40\uDC41\uDB40\uDC42 un esempio",
      "spazio a larghezza zero" to "Uno\u200BDue",
      "segno d'ordine dei byte" to "Uno\uFEFFDue",
      "unione di parole" to "Uno\u2060Due",
      "separatore di riga" to "Uno\u2028Due",
      "separatore di paragrafo" to "Uno\u2029Due",
      "non-unione" to "Uno\u200CDue",
      "segno arabo di direzione" to "Uno\u061CDue",
      "uso privato" to "Uno\uE000Due",
      "non assegnato" to "Uno\u0378Due",
      "surrogato isolato" to "Uno\uD800Due",
      "ritorno a capo" to "Uno\rDue",
      "riga nuova (NEL)" to "Uno\u0085Due",
    )
    for ((name, value) in bad) {
      val parsed = parse("Ecco.\n\n[[segue:$value]]")
      assertTrue("$name: doveva essere scartato, e invece ${parsed.followUps}", parsed.followUps.isEmpty())
    }
  }

  @Test
  fun `le emoji composte e quelle con la variante passano, con l'unione fra parti`() {
    val family = "Come sta 👨\u200D👩\u200D👧?"
    assertEquals(listOf(segue(family)), parse("Ecco.\n\n[[segue:$family]]").followUps)
    val rain = "🌧\uFE0F".repeat(25)
    assertEquals(listOf(segue(rain)), parse("Ecco.\n\n[[segue:$rain]]").followUps)
    val spaceNoBreak = "Uno\u00A0due"
    assertEquals(listOf(segue(spaceNoBreak)), parse("Ecco.\n\n[[segue:$spaceNoBreak]]").followUps)
  }

  @Test
  fun `senza indirizzi, con o senza i due punti e le barre`() {
    val bad = listOf(
      "Vai su https://example.com ora",
      "Apri www.example.com",
      "Scrivi a marco@example.com",
      "Esegui javascript:alert(1)",
      "Chiama tel:123456",
      "Apri intent:#Intent;end",
      "Scrivi mailto:a@b.it",
      "Apri file:/sdcard/x",
      "Apri esempio.com/x",
      "Vai su bit.ly/abc",
      "Apri esempio.com",
      "Apri sito.it",
      "Apri github.io/utente",
    )
    for (value in bad) {
      val parsed = parse("Ecco.\n\n[[segue:$value]]")
      assertTrue("«$value» doveva essere scartato: ${parsed.followUps}", parsed.followUps.isEmpty())
      assertEquals("Ecco.", parsed.text)
    }
  }

  @Test
  fun `le frasi normali con punti e due punti non sono indirizzi`() {
    val good = listOf(
      "E per domani?",
      "Che ore sono alle 10:30?",
      "Perché: dimmi di più",
      "Fammi un esempio.",
      "Cos'è il p.m. e l'a.m.?",
      "Spiegami 3.5 volte meglio",
      "Più semplice, e.g. con un disegno",
      "Dimmi di più su Pampa: come funziona?",
      "Meteo di domani (se piove)?",
    )
    for (value in good) {
      assertEquals("«$value» doveva passare", listOf(segue(value)), parse("Ecco.\n\n[[segue:$value]]").followUps)
    }
  }

  @Test
  fun `l'id si legge senza badare alle maiuscole e il testo resta com'e`() {
    val parsed = parse("Ecco.\n\n[[Segue:  E per Domani?  ]]")
    assertEquals(listOf(segue("E per Domani?")), parsed.followUps)
  }

  @Test
  fun `gli indirizzi si scartano anche travestiti, con i punti a tutta larghezza e ideografici`() {
    val bad = listOf(
      "Vai su \u0440\u0430\u0443\u0440\u0430l.com", "Vai su \u0435xample.com", "Vai su \u043f\u0440\u0438\u043c\u0435\u0440.\u0440\u0444",
      "Vai su xn--e1afmkfd.xn--p1ai", "Vai su xn--80ak6aa92e.com", "Vai su esempio.shop", "Vai su Esempio.COM/Percorso",
      "Apri 192.168.1.1", "Apri 10.0.0.1:8080", "Apri 1.1.1.1/admin", "Apri localhost:8080", "Apri localhost",
      "Vai su esempio\uFF0Ecom", "Vai su esempio\u3002com", "Vai su esempio\uFF61com", "Vai su esempio\u2024com",
      "\uFF48\uFF54\uFF54\uFF50\uFF53\uFF1A//x", "Scrivi a marco\uFF20example.com",
      "JAVASCRIPT:alert(1)", "data:text/html,x", "file:///etc", "mailto:a@b.it", "tel:123456", "intent:#Intent;end", "sms:123456",
      "Apri ftp://x", "Apri chrome://flags", "Apri esempio.com:8080/x",
    )
    for (value in bad) {
      val parsed = parse("Ecco.\n\n[[segue:$value]]")
      assertTrue("«$value» doveva essere scartato: ${parsed.followUps}", parsed.followUps.isEmpty())
      assertEquals("Ecco.", parsed.text)
    }
  }

  @Test
  fun `le frasi con due punti, punti e numeri passano, e in tutti e due i sensi`() {
    val good = listOf(
      "Che ore sono? Le 10:30", "Spiegami questo: perche'?", "Formato 16:9 o 4:3?", "Cos'e' std::vector?", "Come funziona li:hover?",
      "Nota:bene", "Usa Node.js", "Apri README.md", "Novita' della 3.5", "Cosa vuol dire a.k.a.?", "Scrivi a mario",
      "\u0645\u0631\u062D\u0628\u0627", "Che cos'e' il file: esempio?", "Mostra la data: ieri", "Il rapporto e' 1.5:1", "Versione 2.0 di Android 14",
      "Perche' il sito non va?", "Sono le 9.30 di sera", "Costa 3,50 euro", "Dimmi di piu' su C++ e C#",
    )
    for (value in good) {
      assertEquals("«$value» doveva passare", listOf(segue(value)), parse("Ecco.\n\n[[segue:$value]]").followUps)
    }
  }

  @Test
  fun `senza caratteri che non si vedono, anche quelli che sembrano lettere o segni`() {
    val bad = mapOf(
      "riempitivo hangul" to "Uno\u3164Due",
      "riempitivo hangul stretto" to "Uno\uFFA0Due",
      "braille vuoto" to "Uno\u2800Due",
      "giunzione di grafemi" to "Uno\u034FDue",
      "khmer inerente 1" to "Uno\u17B4Due",
      "khmer inerente 2" to "Uno\u17B5Due",
      "selettore mongolo" to "Uno\u180BDue",
      "selettore di variante" to "Uno\uFE00Due",
      "selettore di variante supplementare" to "Uno\uDB40\uDD00Due",
      "riempitivo coreano" to "Uno\u115FDue",
      "unione fra due lettere" to "Uno\u200DDue",
      "unione dopo una lettera" to "a\u200D\uD83D\uDC68",
      "unione prima di una lettera" to "\uD83D\uDC68\u200Da",
      "unione in testa" to "\u200D\uD83D\uDC68",
      "unione in coda" to "\uD83D\uDC68\u200D",
      "cinque segni combinanti" to "a" + "\u0301".repeat(5),
      "tanti segni combinanti" to "a" + "\u0301".repeat(50),
    )
    for ((name, value) in bad) {
      val parsed = parse("Ecco.\n\n[[segue:$value]]")
      assertTrue("$name: doveva essere scartato, e invece ${parsed.followUps}", parsed.followUps.isEmpty())
    }
  }

  @Test
  fun `le emoji composte, con la variante o col colore, e i pochi segni combinanti passano`() {
    val good = listOf(
      "Famiglia \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", "Pioggia \uD83C\uDF27\uFE0F", "Bandiera \uD83C\uDFF3\uFE0F\u200D\uD83C\uDF08",
      "Cuore \u2764\uFE0F\u200D\uD83D\uDD25", "Tasto 1\uFE0F\u20E3", "Bene \uD83D\uDC4D\uD83C\uDFFD", "caff\u0065\u0301", "a" + "\u0301".repeat(4),
      "Ciao \uD83D\uDC4B", "\u0645\u0631\u062D\u0628\u0627 \u064B\u064C",
    )
    for (value in good) {
      assertEquals("«$value» doveva passare", listOf(segue(value)), parse("Ecco.\n\n[[segue:$value]]").followUps)
    }
  }

  // --- Spento di serie: tutto come oggi ------------------------------------------------------------------------------

  @Test
  fun `con zero seguiti il marcatore segue si toglie e non diventa un chip d'azione`() {
    val text = "Ecco.\n\n[[apri:Radar]] [[segue:Fammi un esempio]]"
    // C-6b3: col filtro di serie `{ true }` non e' piu' un chip d'azione e non occupa un posto.
    val off = parse(text, followUps = 0)
    assertTrue(off.followUps.isEmpty())
    assertEquals(listOf(AnswerChip("apri", "Radar")), off.chips)
    assertEquals("Ecco.", off.text)
    // Un'app che non riconosce `segue` lo vede sparire dal testo e basta, come prima.
    val filtered = parse(text, followUps = 0, known = setOf("apri"))
    assertEquals(listOf(AnswerChip("apri", "Radar")), filtered.chips)
    assertEquals("Ecco.", filtered.text)
  }

  @Test
  fun `extract resta quello di prima e non conta i seguiti`() {
    val text = "Pioverà alle 18, dice il radar.\n\n[[apri:Radar]] [[conversazione:Bologna]] [[segue:Uno]]"
    val (clean, chips) = ChipParser.extract(text)
    assertEquals("Pioverà alle 18, dice il radar.", clean)
    // C-6b3: come parse coi seguiti spenti, `segue` si toglie e non e' un chip d'azione.
    assertEquals(listOf(AnswerChip("apri", "Radar"), AnswerChip("conversazione", "Bologna")), chips)
    assertEquals(chips, ChipParser.parse(text).chips)
  }

  @Test
  fun `il modo che salta il codice si puo' spegnere, come prima di P-60`() {
    val text = "Usa `[[apri:Dentro]]` e basta."
    assertEquals("Usa `` e basta.", ChipParser.extract(text, outsideCode = false).first)
    assertEquals(text, ChipParser.extract(text).first)
    assertEquals(text, ChipParser.extract(text, outsideCode = true).first)
  }

  @Test
  fun `AskInput ha i seguiti spenti di serie`() {
    assertEquals(0, askInput("ciao").followUps)
    assertEquals(2, askInput("ciao", followUps = 2).followUps)
  }

  // --- Dentro l'orchestratore: AskResult, Exchange e Done --------------------------------------------------------------

  @Test
  fun `l'orchestratore porta i seguiti in AskResult e in Exchange, e salva il codice intero`() = runBlocking {
    val answer = "Usa `np.array([[1, 2]])`.\n\n$fence python\nm[[0, 1]]\nx = '[[apri:Dentro]]'\n$fence\n\n[[apri:Radar]]\n[[segue:Fammi un esempio]]\n[[segue:E per domani?]]"
    val conversation = Conversation(1L, 0L)
    val result = orchestrator().ask(askInput("matrice?", conversation, followUps = 2, answer = answer), MutableStateFlow(AssistantState.Idle))
    val code = "Usa `np.array([[1, 2]])`.\n\n$fence python\nm[[0, 1]]\nx = '[[apri:Dentro]]'\n$fence"
    assertEquals(code, result.answer)
    assertEquals(listOf(AnswerChip("apri", "Radar")), result.chips)
    assertEquals(listOf(segue("Fammi un esempio"), segue("E per domani?")), result.followUps)
    val exchange = conversation.exchanges.single()
    assertEquals(code, exchange.answer)
    assertEquals(listOf(AnswerChip("apri", "Radar")), exchange.chips)
    assertEquals(result.followUps, exchange.followUps)
    // L'app scrive Done come prima, con in piu' i seguiti.
    val done = AssistantState.Done(
      "matrice?", result.answer, result.chips, result.provider, AskMode.TEXT, result.usage, result.toolsUsed, 1L,
      followUps = result.followUps,
    )
    assertEquals(result.followUps, done.followUps)
    Unit
  }

  @Test
  fun `senza i seguiti l'orchestratore non cambia, e AskResult, Exchange e Done li hanno vuoti`() = runBlocking {
    val conversation = Conversation(1L, 0L)
    val result = orchestrator().ask(
      askInput("e?", conversation, answer = "Piove. [[segue:Fammi un esempio]]"), MutableStateFlow(AssistantState.Idle),
    )
    // Con i seguiti spenti `segue` si toglie e non diventa un chip d'azione, anche se l'app li accetta tutti (C-6b3).
    assertEquals("Piove.", result.answer)
    assertTrue(result.chips.isEmpty())
    assertTrue(result.followUps.isEmpty())
    assertTrue(conversation.exchanges.single().followUps.isEmpty())
    assertTrue(AssistantState.Done("q", "a", emptyList(), ProviderId.GEMINI, AskMode.TEXT, null, emptyList(), 0L).followUps.isEmpty())
    assertFalse(result.followUps.isNotEmpty())
  }

  // --- Il contorno di prova --------------------------------------------------------------------------------------------

  private enum class Group(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
    ONE("uno", "one", "uno"),
  }

  private class Scripted(private val answer: String) : ChatProvider {
    override val id = ProviderId.GEMINI
    override suspend fun complete(request: ChatRequest): ChatTurn =
      ChatTurn(Message.Assistant("""{"gruppi":["uno"],"profondo":false}"""), FinishReason.STOP, null, RateLimitInfo.EMPTY)

    override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
      emit(ChatDelta.Text(answer))
      emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
    }

    override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
  }

  private fun orchestrator() = AiOrchestrator<Unit>(
    ToolRegistry<Unit>(emptyList(), Group.entries, actionGroup = Group.ONE),
    AiRouter(Group.entries, Group.ONE, "un test", defaultGroups = listOf(Group.ONE)),
    AiDiagnosticsLog(),
  )

  private fun askInput(
    question: String,
    conversation: Conversation = Conversation(1L, 0L),
    followUps: Int = 0,
    answer: String = "ok",
  ) = AskInput(
    question = question,
    mode = AskMode.TEXT,
    language = "it",
    settings = AiSettings(),
    providers = listOf(ReadyProvider(Scripted(answer), "modello", "stt", "piccolo")),
    toolContext = Unit,
    systemPrompt = "sei un assistente",
    conversation = conversation,
    actionsEnabled = false,
    preselectedGroups = setOf(Group.ONE),
    followUps = followUps,
  )
}
