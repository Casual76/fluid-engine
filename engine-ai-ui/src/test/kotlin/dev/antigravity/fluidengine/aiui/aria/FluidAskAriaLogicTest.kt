package dev.antigravity.fluidengine.aiui.aria

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F9.16 · Le regole di «Chiedi ad Aria», pure: dove va la superficie quando si tocca la goccia, quando la domanda cambia
 * e quando si tocca la pagina; dove sta la Perla e che cosa mostra; quando si vedono i suggerimenti; le misure della riga
 * di scrittura. F9.16b (la review dedicata): un invio alla volta col suo identificatore, la domanda nuova che riparte, gli
 * aggiornamenti tardivi che non contano, la ricreazione che non riparte, il cenno di un errore.
 */
class FluidAskAriaLogicTest {
  private val closed = AskAriaPose(FluidAskAriaStage.Closed)
  private val question = "Perché questo voto abbassa la media?"
  private fun turn(state: FluidAriaState, answer: String = "", error: String? = null, id: String = "a") =
    FluidAskAriaTurn(id, question, state, status = "Sto pensando…", answer = answer, error = error)

  // ---- la goccia spenta (F9.17) -----------------------------------------------------------------------------------

  private fun state(stage: FluidAskAriaStage = FluidAskAriaStage.Closed) = FluidAskAriaState(AskAriaPose(stage), "")

  @Test fun `spenta il tocco sulla goccia non apre il campo - mostra il perché e poi lo toglie`() {
    val aria = state()
    aria.unavailableIs(FluidAskAriaUnavailable("PampAI non c'è", "Installa PampAI"))
    aria.onHome()
    assertFalse("il campo non si apre", aria.isOpen)
    assertTrue("si vede la riga del perché", aria.showsWhy)
    aria.onHome()
    assertFalse("un altro tocco la toglie", aria.showsWhy)
    assertFalse(aria.isOpen)
  }

  @Test fun `spenta non parte niente - né il campo da codice né un invio`() {
    val aria = state()
    aria.unavailableIs(FluidAskAriaUnavailable("Aria non legge i file della cartella sicura"))
    aria.openField()
    assertFalse("il campo non si apre nemmeno da codice (la pressione lunga, l'ascolto)", aria.isOpen)
    aria.expand()
    assertFalse(aria.isOpen)
    assertNull("e nessun invio arriva all'app", aria.send("Riassumi il file"))
    assertNull(aria.pending)
  }

  @Test fun `diventata non disponibile mentre era aperta rientra nella goccia`() {
    // Si sfoglia da un file che Aria legge a uno della cartella sicura.
    for (stage in listOf(FluidAskAriaStage.Field, FluidAskAriaStage.Working, FluidAskAriaStage.Open)) {
      val aria = state(stage)
      aria.unavailableIs(FluidAskAriaUnavailable("Aria non legge i file della cartella sicura"))
      assertEquals("$stage", FluidAskAriaStage.Closed, aria.stage)
      assertFalse("$stage: la riga non compare da sola", aria.showsWhy)
    }
  }

  @Test fun `tornata disponibile la riga se ne va e il tocco apre di nuovo il campo`() {
    val aria = state()
    aria.unavailableIs(FluidAskAriaUnavailable("Non sei a casa"))
    aria.onHome()
    assertTrue(aria.showsWhy)
    aria.unavailableIs(null)
    assertFalse(aria.showsWhy)
    assertNull(aria.unavailable)
    aria.onHome()
    assertEquals(FluidAskAriaStage.Field, aria.stage)
  }

  @Test fun `toccare la pagina o chiudere toglie la riga del perché`() {
    val aria = state()
    aria.unavailableIs(FluidAskAriaUnavailable("PampAI non c'è", "Installa PampAI"))
    aria.onHome()
    aria.onPageInteraction()
    assertFalse(aria.showsWhy)
    aria.onHome()
    aria.close()
    assertFalse(aria.showsWhy)
  }

  @Test fun `le stesse parole non cambiano lo stato - l'azione nuova sì`() {
    // Un'app scrive `FluidAskAriaUnavailable(...)` dentro la sua composizione: a ogni giro è un oggetto nuovo.
    val aria = state()
    var first = 0
    var second = 0
    val a = FluidAskAriaUnavailable("PampAI non c'è", "Installa PampAI") { first++ }
    aria.unavailableIs(a)
    aria.unavailableIs(FluidAskAriaUnavailable("PampAI non c'è", "Installa PampAI") { second++ })
    assertSame("lo stato non cambia: nessuno si ricompone", a, aria.unavailable)
    aria.unavailableAction?.invoke()
    assertEquals("ma il tasto fa l'ultima azione data", 0 to 1, first to second)
    aria.unavailableIs(FluidAskAriaUnavailable("PampAI va aggiornata", "Aggiorna PampAI"))
    assertEquals("parole nuove: lo stato cambia", "PampAI va aggiornata", aria.unavailable?.note)
  }

  @Test fun `il primo tocco apre il campo e la tastiera sale subito`() {
    val pose = fluidAskAriaOnHome(closed, null)
    assertEquals(FluidAskAriaStage.Field, pose.stage)
    assertTrue("senza niente da leggere la tastiera sale da sola", pose.keyboard)
  }

  @Test fun `tornando su una risposta la tastiera non sale da sola`() {
    for (t in listOf(turn(FluidAriaState.Done, "Perché vale per intero."), turn(FluidAriaState.Answering, "Perché"), turn(FluidAriaState.Error, error = "Limite raggiunto"))) {
      val pose = fluidAskAriaOnHome(closed.copy(unread = true), t)
      assertEquals("${t.state}", FluidAskAriaStage.Open, pose.stage)
      assertFalse("${t.state}: la tastiera coprirebbe quello che si è aspettato", pose.keyboard)
      assertFalse("${t.state}: aperta, la risposta è vista", pose.unread)
    }
  }

  @Test fun `tornando mentre pensa ci sono il campo e la pillola`() {
    val pose = fluidAskAriaOnHome(closed, turn(FluidAriaState.Thinking))
    assertEquals(FluidAskAriaStage.Working, pose.stage)
    assertFalse(pose.keyboard)
  }

  @Test fun `toccare il posto vuoto rimanda la goccia su`() {
    for (stage in FluidAskAriaStage.entries.filter { it != FluidAskAriaStage.Closed }) {
      assertEquals("$stage", FluidAskAriaStage.Closed, fluidAskAriaOnHome(AskAriaPose(stage, keyboard = true), turn(FluidAriaState.Done, "x")).stage)
    }
  }

  @Test fun `toccare la pagina rimpicciolisce e toglie la tastiera`() {
    for (stage in FluidAskAriaStage.entries) {
      val pose = fluidAskAriaOnPage(AskAriaPose(stage, keyboard = stage != FluidAskAriaStage.Closed))
      assertEquals("$stage", FluidAskAriaStage.Closed, pose.stage)
      assertFalse("$stage", pose.keyboard)
    }
  }

  @Test fun `mandata la domanda la tastiera scende e resta la pillola`() {
    val pose = fluidAskAriaOnTurn(AskAriaPose(FluidAskAriaStage.Field, keyboard = true), null, turn(FluidAriaState.Thinking), fresh = true)
    assertEquals(FluidAskAriaStage.Working, pose.stage)
    assertFalse("la tastiera scende da sola", pose.keyboard)
  }

  @Test fun `appena scrive la risposta si vede`() {
    val working = AskAriaPose(FluidAskAriaStage.Working)
    val pose = fluidAskAriaOnTurn(working, turn(FluidAriaState.UsingTools), turn(FluidAriaState.Answering, "Perché"), fresh = false)
    assertEquals("scelta 6: mentre scrive la risposta compare subito", FluidAskAriaStage.Open, pose.stage)
    // E resta aperta quando finisce: nessun salto mentre si legge.
    assertEquals(FluidAskAriaStage.Open, fluidAskAriaOnTurn(pose, turn(FluidAriaState.Answering, "Perché"), turn(FluidAriaState.Done, "Perché vale."), fresh = false).stage)
  }

  @Test fun `un errore senza testo resta nella pillola`() {
    val pose = fluidAskAriaOnTurn(AskAriaPose(FluidAskAriaStage.Working), turn(FluidAriaState.Thinking), turn(FluidAriaState.Error, error = "Limite raggiunto"), fresh = false)
    assertEquals(FluidAskAriaStage.Working, pose.stage)
  }

  @Test fun `rimpicciolita cambia solo il logo e la risposta resta da vedere`() {
    var pose = fluidAskAriaOnTurn(closed, turn(FluidAriaState.Thinking), turn(FluidAriaState.Answering, "Perché"), fresh = false)
    assertEquals("mentre scrive, da rimpicciolita non ricompare", FluidAskAriaStage.Closed, pose.stage)
    assertFalse(pose.unread)
    pose = fluidAskAriaOnTurn(pose, turn(FluidAriaState.Answering, "Perché"), turn(FluidAriaState.Done, "Perché vale."), fresh = false)
    assertEquals(FluidAskAriaStage.Closed, pose.stage)
    assertTrue("finita mentre si usava l'app: da vedere", pose.unread)
    // Lo stesso stato riemesso non rifà il cenno: resta non vista, non lo ridiventa.
    assertEquals(pose, fluidAskAriaOnTurn(pose, turn(FluidAriaState.Done, "Perché vale."), turn(FluidAriaState.Done, "Perché vale."), fresh = false))
    // Una domanda nuova partita da rimpicciolita toglie il segno di quella di prima.
    assertFalse(fluidAskAriaOnTurn(pose, turn(FluidAriaState.Done, "Perché vale."), turn(FluidAriaState.Thinking, id = "b"), fresh = true).unread)
  }

  @Test fun `la domanda dimenticata lascia il campo`() {
    for (stage in listOf(FluidAskAriaStage.Working, FluidAskAriaStage.Brief, FluidAskAriaStage.Open)) {
      assertEquals("$stage", FluidAskAriaStage.Field, fluidAskAriaOnTurn(AskAriaPose(stage), turn(FluidAriaState.Done, "x"), null, fresh = false).stage)
    }
    assertEquals(FluidAskAriaStage.Closed, fluidAskAriaOnTurn(closed.copy(unread = true), turn(FluidAriaState.Done, "x"), null, fresh = false).stage)
    assertFalse(fluidAskAriaOnTurn(closed.copy(unread = true), turn(FluidAriaState.Done, "x"), null, fresh = false).unread)
  }

  @Test fun `una domanda nuova riparte dalla pillola anche se quella di prima stava scrivendo`() {
    // Dopo una risposta finita, e (review di Aria) mentre la risposta di prima arriva ancora: il pannello aperto non si eredita.
    for (before in listOf(turn(FluidAriaState.Done, "x"), turn(FluidAriaState.Answering, "Perché"))) {
      val pose = fluidAskAriaOnTurn(AskAriaPose(FluidAskAriaStage.Open), before, turn(FluidAriaState.Thinking, id = "b"), fresh = true)
      assertEquals("dopo ${before.state}", FluidAskAriaStage.Working, pose.stage)
    }
  }

  @Test fun `che cosa fare di una domanda che arriva`() {
    val a = turn(FluidAriaState.Answering, "Perché")
    // Niente e nessuno che aspetta: niente da fare; con una domanda in vista, l'app l'ha dimenticata.
    assertEquals(AskAriaIntake.Wait, fluidAskAriaIntake(null, null, emptyList(), null, recovering = false))
    assertEquals(AskAriaIntake.Forget, fluidAskAriaIntake(a, null, emptyList(), null, recovering = false))
    // Un invio che aspetta l'app, o una domanda che l'app sta ricollegando: null non vuol dire «nessuna».
    assertEquals(AskAriaIntake.Wait, fluidAskAriaIntake(a, "b", emptyList(), null, recovering = false))
    assertEquals(AskAriaIntake.Wait, fluidAskAriaIntake(null, null, emptyList(), null, recovering = true))
    // La stessa domanda si aggiorna; un altro identificatore è un'altra domanda.
    assertEquals(AskAriaIntake.Same, fluidAskAriaIntake(a, null, emptyList(), a.copy(answer = "Perché vale"), recovering = false))
    assertEquals(AskAriaIntake.Fresh, fluidAskAriaIntake(a, null, emptyList(), turn(FluidAriaState.Thinking, id = "b"), recovering = false))
    assertEquals(AskAriaIntake.Fresh, fluidAskAriaIntake(null, null, emptyList(), a, recovering = false))
    // Mentre un invio aspetta conta solo la sua domanda: gli aggiornamenti di quella di prima sono tardivi.
    assertEquals(AskAriaIntake.Wait, fluidAskAriaIntake(a, "b", emptyList(), a.copy(answer = "Perché vale"), recovering = false))
    assertEquals(AskAriaIntake.Fresh, fluidAskAriaIntake(a, "b", emptyList(), turn(FluidAriaState.Thinking, id = "b"), recovering = false))
    // Una domanda già sostituita o fermata non torna.
    assertEquals(AskAriaIntake.Wait, fluidAskAriaIntake(turn(FluidAriaState.Thinking, id = "b"), null, listOf("a"), a, recovering = false))
  }

  @Test fun `la Perla ha un posto solo per stadio`() {
    assertEquals(AskAriaMarkPlace.Home, fluidAskAriaMarkPlace(FluidAskAriaStage.Closed, false))
    assertEquals(AskAriaMarkPlace.Pill, fluidAskAriaMarkPlace(FluidAskAriaStage.Field, false))
    assertEquals(AskAriaMarkPlace.Pill, fluidAskAriaMarkPlace(FluidAskAriaStage.Working, false))
    assertEquals(AskAriaMarkPlace.Header, fluidAskAriaMarkPlace(FluidAskAriaStage.Brief, false))
    assertEquals(AskAriaMarkPlace.Header, fluidAskAriaMarkPlace(FluidAskAriaStage.Open, false))
    // Senza posto per la risposta (orizzontale con la tastiera) resta nella pillola.
    assertEquals(AskAriaMarkPlace.Pill, fluidAskAriaMarkPlace(FluidAskAriaStage.Open, true))
    assertEquals(AskAriaTray.None, fluidAskAriaTray(FluidAskAriaStage.Open, hasChips = false, squeezed = true))
    // E finché l'app sta ricollegando la domanda (non c'è ancora): la goccia aspetta sopra il campo.
    assertEquals(AskAriaMarkPlace.Pill, fluidAskAriaMarkPlace(FluidAskAriaStage.Brief, false, hasTurn = false))
    assertEquals(AskAriaTray.None, fluidAskAriaTray(FluidAskAriaStage.Brief, hasChips = false, squeezed = false, hasTurn = false))
    assertTrue(fluidAskAriaShowsPill(FluidAskAriaStage.Open, squeezed = false, hasTurn = false))
    assertFalse(fluidAskAriaShowsPill(FluidAskAriaStage.Open, squeezed = false, hasTurn = true))
    assertFalse("chiusa non c'è nessuna goccia sopra il campo", fluidAskAriaShowsPill(FluidAskAriaStage.Closed, squeezed = false, hasTurn = false))
  }

  @Test fun `rimpicciolita mostra lo stato e dopo la lettura torna a riposo`() {
    assertEquals(FluidAriaState.Idle, fluidAskAriaMarkState(closed, null))
    assertEquals(FluidAriaState.UsingTools, fluidAskAriaMarkState(closed, turn(FluidAriaState.UsingTools)))
    assertEquals("non vista: resta il segno di Finito", FluidAriaState.Done, fluidAskAriaMarkState(closed.copy(unread = true), turn(FluidAriaState.Done, "x")))
    assertEquals("già vista: a riposo", FluidAriaState.Idle, fluidAskAriaMarkState(closed, turn(FluidAriaState.Done, "x")))
    assertEquals(FluidAriaState.Done, fluidAskAriaMarkState(AskAriaPose(FluidAskAriaStage.Open), turn(FluidAriaState.Done, "x")))
  }

  @Test fun `i suggerimenti ci sono solo a campo vuoto e prima della prima domanda`() {
    assertTrue(fluidAskAriaShowsSuggestions(FluidAskAriaStage.Field, "", null, 3))
    assertFalse("alla prima lettera spariscono", fluidAskAriaShowsSuggestions(FluidAskAriaStage.Field, "P", null, 3))
    assertFalse("dopo la prima domanda non tornano", fluidAskAriaShowsSuggestions(FluidAskAriaStage.Field, "", turn(FluidAriaState.Done, "x"), 3))
    assertFalse(fluidAskAriaShowsSuggestions(FluidAskAriaStage.Working, "", null, 3))
    assertFalse(fluidAskAriaShowsSuggestions(FluidAskAriaStage.Field, "", null, 0))
    assertFalse("un invio è partito: non se ne offre un altro", fluidAskAriaShowsSuggestions(FluidAskAriaStage.Field, "", null, 3, sending = true))
  }

  @Test fun `lo stato della Perla dai fatti della domanda`() {
    assertEquals(FluidAriaState.Thinking, fluidAskAriaState(finished = false, failed = false, hasText = false, thinking = true))
    assertEquals(FluidAriaState.UsingTools, fluidAskAriaState(finished = false, failed = false, hasText = false, thinking = false))
    assertEquals(FluidAriaState.Answering, fluidAskAriaState(finished = false, failed = false, hasText = true, thinking = true))
    assertEquals(FluidAriaState.Done, fluidAskAriaState(finished = true, failed = false, hasText = true, thinking = false))
    assertEquals(FluidAriaState.Error, fluidAskAriaState(finished = true, failed = true, hasText = true, thinking = false))
  }

  @Test fun `la riga del testo sta al centro dei tasti in pixel interi`() {
    for (scale in listOf(1f, 1.5f, 2f, 2.625f, 3f)) {
      val density = Density(scale)
      val line = fluidAskAriaTextLine(52.dp, 24.dp, density)
      with(density) {
        val row = line.row.roundToPx()
        val pad = line.padding.roundToPx()
        val text = kotlin.math.ceil(24.dp.toPx()).toInt()
        assertEquals("a $scale la riga è il campo a una riga", 52.dp.roundToPx(), row)
        assertTrue("a $scale i due margini e il testo non superano la riga: ${2 * pad + text} > $row", 2 * pad + text <= row)
        assertTrue("a $scale il testo sta al centro entro un pixel", row - (2 * pad + text) <= 1)
      }
    }
    // Una riga di testo grande non ci sta: la riga cresce con lei, e il testo resta al centro.
    val big = fluidAskAriaTextLine(52.dp, 46.dp, Density(2f))
    assertEquals(62.dp, big.row)
  }

  // ---- lo stato ------------------------------------------------------------------------------------------------------

  /** Un invio dal campo, come lo fa la riga di scrittura. */
  private fun FluidAskAriaState.ask(text: String = question): FluidAskAriaRequest {
    draft = text
    return checkNotNull(send(draft)) { "l'invio non è partito" }
  }

  @Test fun `lo stato segue la domanda e fa il cenno una volta`() {
    val state = FluidAskAriaState(closed, "")
    state.sync(null)
    state.onHome()
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertTrue(state.keyboard)
    val request = state.ask()
    assertEquals("", state.draft)
    assertFalse(state.keyboard)
    assertEquals("mandata, Aria pensa subito: non si aspetta l'app per vederlo", FluidAskAriaStage.Working, state.stage)
    assertEquals(FluidAriaState.Thinking, state.markState)
    state.sync(turn(FluidAriaState.Thinking, id = request.id))
    assertNull("l'app l'ha accettato", state.pending)
    assertEquals(FluidAskAriaStage.Working, state.stage)
    state.onPageInteraction()
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertEquals(FluidAriaState.Thinking, state.markState)
    state.sync(turn(FluidAriaState.Done, "Perché vale per intero.", id = request.id))
    assertTrue(state.unread)
    assertEquals(1, state.nudges)
    assertFalse("una risposta pronta, non un errore", state.nudgeFailed)
    state.sync(turn(FluidAriaState.Done, "Perché vale per intero.", id = request.id).copy(workMillis = 6000))
    assertEquals("un cenno solo", 1, state.nudges)
    state.onHome()
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertFalse(state.unread)
    state.brief()
    assertEquals(FluidAskAriaStage.Brief, state.stage)
    state.expand()
    assertEquals(FluidAskAriaStage.Open, state.stage)
  }

  @Test fun `un invio alla volta finché l'app non lo accetta`() {
    val state = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Field), "")
    state.sync(null)
    val first = state.ask("Riassumi la pagina")
    assertNull("il secondo tocco, prima che l'app risponda, non parte", state.send("Riassumi la pagina"))
    assertEquals(first, state.pending)
    // Intanto la superficie mostra la domanda appena mandata, e l'app non l'ha ancora: non è «nessuna domanda».
    state.sync(null)
    assertEquals(FluidAskAriaStage.Working, state.stage)
    assertEquals("Riassumi la pagina", state.turn?.question)
    // Accettato: da qui se ne può mandare un altro.
    state.sync(FluidAskAriaTurn(first.id, first.text, FluidAriaState.Thinking))
    assertNull(state.pending)
    assertNotEquals(first.id, state.ask("E in breve?").id)
  }

  @Test fun `l'app rifiuta l'invio e il testo torna nel campo`() {
    val state = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Field), "")
    state.sync(null)
    val request = state.ask()
    state.release("un altro", restoreDraft = true)
    assertEquals("un invio che non è quello in attesa non cambia niente", request, state.pending)
    state.release(request.id)
    assertNull(state.pending)
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertEquals("la persona non lo riscrive", question, state.draft)
    // E se poi l'app passa lo stesso quell'invio (non l'aveva fermato davvero), non conta più.
    state.sync(turn(FluidAriaState.Thinking, id = request.id))
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertNull(state.turn)
  }

  @Test fun `Ferma su un invio che aspetta lo chiude lì`() {
    val state = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Field), "")
    state.sync(null)
    val request = state.ask()
    assertTrue(state.stopPending())
    assertNull(state.pending)
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertEquals("fermata apposta: il testo non torna", "", state.draft)
    state.sync(turn(FluidAriaState.Answering, "Perché", id = request.id))
    assertNull("la sua risposta tardiva non conta", state.turn)
    assertFalse("non c'è niente da fermare due volte", state.stopPending())
  }

  @Test fun `una domanda nuova mentre Aria scrive riparte e la vecchia non torna`() {
    val state = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Field), "")
    state.sync(null)
    val first = state.ask()
    state.sync(turn(FluidAriaState.Answering, "Perché", id = first.id))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    val second = state.ask("Spiegami il passaggio finale")
    assertEquals("riparte dalla pillola, non resta nel pannello della risposta di prima", FluidAskAriaStage.Working, state.stage)
    assertEquals("Spiegami il passaggio finale", state.turn?.question)
    // La prima scrive ancora per un attimo: non deve tornare sullo schermo.
    state.sync(turn(FluidAriaState.Answering, "Perché il 5½", id = first.id))
    assertEquals("Spiegami il passaggio finale", state.turn?.question)
    assertEquals(FluidAskAriaStage.Working, state.stage)
    state.sync(FluidAskAriaTurn(second.id, second.text, FluidAriaState.Thinking, status = "Sto pensando…"))
    assertEquals(FluidAskAriaStage.Working, state.stage)
    // E nemmeno dopo, a domanda nuova accettata.
    state.sync(turn(FluidAriaState.Done, "Perché il 5½ vale per intero.", id = first.id))
    assertEquals(second.id, state.turn?.id)
    assertEquals(FluidAskAriaStage.Working, state.stage)
    // La stessa domanda rimandata con le stesse parole è un altro invio: riparte anche lei.
    state.sync(FluidAskAriaTurn(second.id, second.text, FluidAriaState.Answering, answer = "Nel passaggio finale"))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    val again = state.ask("Spiegami il passaggio finale")
    assertNotEquals(second.id, again.id)
    assertEquals(FluidAskAriaStage.Working, state.stage)
  }

  @Test fun `la pagina ricreata con una risposta non fa il cenno`() {
    val state = FluidAskAriaState(closed, "")
    state.sync(turn(FluidAriaState.Done, "Perché vale per intero."))
    assertEquals(0, state.nudges)
    assertFalse(state.unread)
    // Uno stadio salvato che vuole una domanda che non c'è più torna al campo.
    val lost = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Open), "bozza")
    lost.sync(null)
    assertEquals(FluidAskAriaStage.Field, lost.stage)
    assertEquals("bozza", lost.draft)
  }

  @Test fun `alla ricreazione lo stadio salvato resta mentre l'app ricollega la risposta`() {
    val answer = turn(FluidAriaState.Done, "Perché vale per intero.")
    for (stage in listOf(FluidAskAriaStage.Brief, FluidAskAriaStage.Open)) {
      val state = FluidAskAriaState(AskAriaPose(stage), "")
      // L'app la sta rileggendo: non c'è ancora, ma non è «nessuna domanda».
      state.sync(null, recovering = true)
      assertEquals("$stage: lo stadio resta, non torna un campo vuoto", stage, state.stage)
      assertEquals("$stage: intanto la goccia aspetta sopra il campo", AskAriaMarkPlace.Pill, state.targetPlace)
      state.sync(answer, recovering = false)
      assertEquals("$stage: ricollegata, è dove la si era lasciata", stage, state.stage)
      assertEquals("$stage: e non è una domanda nuova: niente cenno", 0, state.nudges)
      assertEquals(AskAriaMarkPlace.Header, state.targetPlace)
    }
    // Lavorava, e intanto ha finito: si apre la risposta.
    val worked = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Working), "")
    worked.sync(null, recovering = true)
    worked.sync(answer)
    assertEquals(FluidAskAriaStage.Open, worked.stage)
    // Niente da ricollegare (la risposta non c'è più): solo allora si torna al campo.
    val lost = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Brief), "")
    lost.sync(null, recovering = true)
    lost.sync(null, recovering = false)
    assertEquals(FluidAskAriaStage.Field, lost.stage)
  }

  @Test fun `si salvano lo stadio la bozza e l'invio che aspetta`() {
    val state = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Field), "")
    state.sync(null)
    val request = state.ask()
    state.draft = "e poi"
    val saved = with(FluidAskAriaState.Saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(state) }
    val back = FluidAskAriaState.Saver.restore(checkNotNull(saved))!!
    assertEquals(FluidAskAriaStage.Working, back.stage)
    assertEquals("e poi", back.draft)
    assertEquals(request, back.pending)
    // Una bozza enorme non si salva intera: lo stato di un'attività ha un tetto.
    state.draft = "x".repeat(50_000)
    val long = with(FluidAskAriaState.Saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(state) }
    assertEquals(FluidAskAriaState.SavedChars, checkNotNull(long)[1].length)
    // L'app, ricreata, consegna la domanda di quell'invio: è la stessa.
    back.sync(null, recovering = true)
    back.sync(turn(FluidAriaState.Answering, "Perché", id = request.id))
    assertNull(back.pending)
    assertEquals(FluidAskAriaStage.Open, back.stage)
  }

  @Test fun `un errore mentre si naviga fa il suo cenno`() {
    val state = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Field), "")
    state.sync(null)
    val request = state.ask()
    state.sync(turn(FluidAriaState.UsingTools, id = request.id))
    state.onPageInteraction()
    state.sync(turn(FluidAriaState.Error, error = "Non riesco a raggiungere PampAI", id = request.id))
    assertEquals(1, state.nudges)
    assertTrue("il cenno è quello dell'errore: un'altra vibrazione, un altro colore", state.nudgeFailed)
    assertEquals(FluidAriaState.Error, state.markState)
  }

  @Test fun `il vetro viaggia solo quando la goccia entra nel campo o ne esce`() {
    val state = FluidAskAriaState(closed, "")
    state.sync(null)
    state.onHome()
    assertFalse("aprire non è una fusione: campo e goccia compaiono insieme", state.fusing)
    val request = state.ask()
    assertFalse("la goccia c'era e resta", state.fusing)
    state.sync(turn(FluidAriaState.Thinking, id = request.id))
    assertFalse(state.fusing)
    state.sync(turn(FluidAriaState.Answering, "Perché", id = request.id))
    assertTrue("appena scrive la goccia confluisce nel campo", state.fusing)
    assertEquals(1, state.fusions)
    state.fusing = false
    state.brief()
    assertFalse("fra due righe e risposta aperta la goccia non c'entra", state.fusing)
    state.ask("E con un 8?")
    assertTrue("una domanda nuova: la goccia rinasce dal campo", state.fusing)
    state.fusing = false
    state.onPageInteraction()
    assertFalse("rimpicciolirsi non è una fusione: tutto sfuma insieme", state.fusing)
    // Lo spazio che manca (orizzontale con la tastiera) fa uscire la goccia dal campo, e tornare.
    val open = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Open), "")
    open.sync(turn(FluidAriaState.Done, "Perché vale."))
    open.squeeze(true)
    assertTrue(open.fusing)
    assertEquals(AskAriaMarkPlace.Pill, open.targetPlace)
  }

  @Test fun `toccare la pillola mentre lavora apre i passaggi`() {
    val state = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Field), "")
    state.sync(null)
    state.sync(turn(FluidAriaState.UsingTools))
    state.onPill()
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue("i passaggi svolti si aprono", state.pose.steps)
    // A riposo, col campo aperto, il tocco sulla goccia la rimanda al suo posto.
    val idle = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Field), "")
    idle.sync(null)
    idle.onPill()
    assertEquals(FluidAskAriaStage.Closed, idle.stage)
    // Mentre l'invio aspetta ancora l'app non ci sono passaggi da aprire.
    val waiting = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Field), "")
    waiting.sync(null)
    waiting.ask()
    waiting.onPill()
    assertEquals(FluidAskAriaStage.Working, waiting.stage)
  }

  @Test fun `trascinata in giù si rimpicciolisce oltre la soglia o con un colpo veloce`() {
    // F9.16c, la scelta 3 di Alessio del 30 novembre. A densità 2: 64 dp di strada, 900 dp al secondo.
    val travel = 128f
    val fling = 1800f
    // Sotto le due soglie torna su.
    assertEquals(AskAriaPullEnd.Back, fluidAskAriaPullEnd(60f, 0f, travel, fling))
    assertEquals(AskAriaPullEnd.Back, fluidAskAriaPullEnd(127f, 1000f, travel, fling))
    // Oltre la strada, anche da ferma.
    assertEquals(AskAriaPullEnd.Shrink, fluidAskAriaPullEnd(128f, 0f, travel, fling))
    assertEquals(AskAriaPullEnd.Shrink, fluidAskAriaPullEnd(300f, 400f, travel, fling))
    // Un colpo veloce in giù, anche con poca strada.
    assertEquals(AskAriaPullEnd.Shrink, fluidAskAriaPullEnd(20f, 1800f, travel, fling))
    // Un colpo verso l'alto la riporta su, anche da lontano: ci si è ripensato.
    assertEquals(AskAriaPullEnd.Back, fluidAskAriaPullEnd(300f, -1800f, travel, fling))
    assertEquals(AskAriaPullEnd.Shrink, fluidAskAriaPullEnd(300f, -400f, travel, fling))
    // Non scesa non fa niente, nemmeno con un colpo.
    assertEquals(AskAriaPullEnd.Back, fluidAskAriaPullEnd(0f, 5000f, travel, fling))
    // Le misure: più del campo a una riga (un trascinamento voluto), e la velocità con cui si chiudono i fogli.
    assertEquals(64f, FluidAskAriaDefaults.PullTravel.value)
    assertEquals(900f, FluidAskAriaDefaults.PullVelocity.value)
    assertTrue(FluidAskAriaDefaults.PullTravel > FluidAskAriaDefaults.FieldHeight)
  }

  @Test fun `le parole hanno tutte la loro versione inglese`() {
    val italian = FluidAskAriaStrings()
    val english = FluidAskAriaStrings.english()
    val words = FluidAskAriaStrings::class.java.declaredFields.filter { it.type == String::class.java }
    assertEquals("ventidue parole (F9.16d: «Nuova chat»)", 22, words.size)
    for (word in words) {
      word.isAccessible = true
      val it = word.get(italian) as String
      val en = word.get(english) as String
      assertTrue("${word.name} è vuota", it.isNotBlank() && en.isNotBlank())
      assertTrue("${word.name} non è tradotta: «$en»", it != en)
    }
    // Le frasi di stato della Perla seguono la lingua della superficie.
    assertNotEquals(italian.mark.describe(FluidAriaState.Thinking), english.mark.describe(FluidAriaState.Thinking))
  }

  // ---- F9.16d · il logo, la risposta che si espande -------------------------------------------------------------------

  @Test fun `F9p16d - il logo comincia una chat nuova e la domanda di prima non torna`() {
    val aria = state(FluidAskAriaStage.Field)
    aria.sync(null)
    val done = turn(FluidAriaState.Done, "Perché vale.")
    aria.sync(done)
    assertEquals(FluidAskAriaStage.Open, aria.stage)
    assertEquals("dà la domanda di prima, che l'app dimentica", done, aria.newChat())
    assertEquals(FluidAskAriaStage.Field, aria.stage)
    assertTrue("il campo è pronto, con la tastiera", aria.keyboard)
    assertEquals(null, aria.turn)
    assertEquals("la Perla fa il suo tuffo", 1, aria.cues)
    assertEquals("e sta sopra il campo", AskAriaMarkPlace.Pill, aria.targetPlace)
    // L'app è lenta a dimenticarla: un suo aggiornamento tardivo non la rimette.
    aria.sync(done)
    assertEquals(FluidAskAriaStage.Field, aria.stage)
    assertEquals(null, aria.turn)
    aria.sync(null)
    assertEquals(FluidAskAriaStage.Field, aria.stage)
    // Un invio che aspetta l'app si chiude: una sua risposta tardiva non conta.
    val request = aria.ask("Ciao")
    assertEquals(FluidAskAriaStage.Working, aria.stage)
    aria.newChat()
    assertEquals(null, aria.pending)
    aria.sync(FluidAskAriaTurn(request.id, "Ciao", FluidAriaState.Thinking))
    assertEquals(FluidAskAriaStage.Field, aria.stage)
    assertEquals(null, aria.turn)
    // A campo vuoto non c'è niente da azzerare: il tuffo sì, e il campo resta.
    assertEquals(null, aria.newChat())
    assertEquals(FluidAskAriaStage.Field, aria.stage)
    assertEquals(3, aria.cues)
    // Chiusa, o spenta, non fa niente.
    val closed = state()
    assertEquals(null, closed.newChat())
    assertEquals(0, closed.cues)
  }

  @Test fun `F9p16d - la risposta che si espande entra e quella che torna dopo una rotazione no`() {
    val aria = state(FluidAskAriaStage.Field)
    aria.sync(null)
    aria.sync(turn(FluidAriaState.Done, "Perché vale."))
    assertFalse("arrivata dal vivo è già entrata", aria.arrive)
    aria.brief()
    aria.expand()
    assertTrue("dalle due righe entra carattere per carattere", aria.arrive)
    aria.arrive = false
    aria.onPageInteraction()
    aria.onHome()
    assertEquals(FluidAskAriaStage.Open, aria.stage)
    assertTrue("riaperta dalla goccia, anche", aria.arrive)
    // Ricreata: lo stadio salvato torna e la risposta ricollegata non riparte.
    val restored = state(FluidAskAriaStage.Open)
    restored.sync(turn(FluidAriaState.Done, "Perché vale."))
    assertEquals(FluidAskAriaStage.Open, restored.stage)
    assertFalse(restored.arrive)
    // Mentre scrive non serve: il testo arriva da sé, carattere per carattere.
    val writing = state()
    writing.sync(null)
    writing.sync(turn(FluidAriaState.Answering, "Perché"))
    writing.onHome()
    assertEquals(FluidAskAriaStage.Open, writing.stage)
    assertFalse(writing.arrive)
  }
}
