package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidFollowBottom
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.aiui.chat.fluidChatTurn
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScroll
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * C-6b3, E-1, E-2 ed E-3. La scena della verifica: una lista alta 600 dp con 120 dp di margine per il
 * composer, xhdpi, e dopo il turno ancorato gli item dell'app (la tastiera come item, le domande in coda,
 * una riga da 48 dp). Ogni riga rossa della tabella di E-2 si prova con LazyColumn e con FluidScreen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w360dp-h800dp-xhdpi")
class R38C6b3AnchorTest {
  @get:Rule val compose = createComposeRule()
  // Come sul telefono: una classe qualsiasi non entra nel salvataggio.
  private val saveable: (Any) -> Boolean = { it !is Unsaveable }
  private var registry by mutableStateOf(SaveableStateRegistry(null, saveable))
  private var mounted by mutableStateOf(true)
  private var keyboard by mutableIntStateOf(-1) // -1: nessun item tastiera
  private var queued by mutableIntStateOf(0)
  private var queuedDp by mutableIntStateOf(QueuedDp)
  private var trailingRow by mutableStateOf(false)
  private var extraItems by mutableIntStateOf(0)
  private var bottomPaddingDp by mutableIntStateOf(120)
  private var motionScale by mutableStateOf(1f)
  private var answer by mutableIntStateOf(40)
  private var previousAnswer by mutableIntStateOf(48)
  private var turns by mutableIntStateOf(1)
  private var turnKey: (Int) -> Any = { "q$it" }
  private lateinit var scroll: FluidChatScroll
  private val list get() = scroll.list
  private val density = 2 // xhdpi

  private fun advance(frames: Int) {
    repeat(frames) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun start(lazy: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(motionScale), LocalSaveableStateRegistry provides registry) {
          if (mounted) {
            val chat = rememberFluidChatScroll("pagina")
            SideEffect { scroll = chat }
            val messages: LazyListScope.() -> Unit = {
              items(40, key = { it }) { i -> Spacer(Modifier.height(if (i == 39) previousAnswer.dp else 48.dp).testTag("m$i")) }
              for (t in 1..turns) fluidChatTurn(chat, key = turnKey(t)) {
                Spacer(Modifier.height(48.dp).testTag("question$t"))
                Spacer(Modifier.height(answer.dp).testTag("answer$t"))
              }
              repeat(queued) { item(key = "coda$it") { Spacer(Modifier.height(queuedDp.dp).testTag("coda$it")) } }
              if (trailingRow) item(key = "riga") { Spacer(Modifier.height(48.dp).testTag("riga")) }
              repeat(extraItems) { item(key = "extra$it") { Spacer(Modifier.height(100.dp).testTag("extra$it")) } }
              if (keyboard >= 0) item(key = "tastiera") { Spacer(Modifier.height(keyboard.dp).testTag("tastiera")) }
            }
            if (lazy) {
              LazyColumn(Modifier.height(600.dp).testTag("chat"), state = chat.list, contentPadding = PaddingValues(bottom = bottomPaddingDp.dp), content = messages)
            } else {
              FluidScreen(
                title = "Aria", listState = chat.list, toolbar = { title(FluidToolbarTitleMode.Inline) },
                modifier = Modifier.height(600.dp), extraBottomPadding = 120.dp,
                overlay = { Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp).testTag("overlay")) },
                content = messages,
              )
            }
            FluidFollowBottom(chat)
          }
        }
      }
    }
    advance(12)
    assertTrue(scroll.positioned)
    assertEquals(0, list.distanceToEnd())
  }

  private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  /** Il bordo sopra il composer, in coordinate della radice. */
  private fun composerTop(): Float {
    val info = list.layoutInfo
    val chat = compose.onNodeWithTag(if (hasOverlay()) "overlay" else "chat", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    return if (hasOverlay()) chat.top else chat.top + info.viewportEndOffset - info.afterContentPadding
  }

  private fun hasOverlay() = runCatching { compose.onNodeWithTag("overlay", useUnmergedTree = true).fetchSemanticsNode() }.isSuccess

  /** La domanda [t] in cima all'area utile (sotto la barra in FluidScreen), e tutto il resto sopra il composer. */
  private fun checkQuestionOnTop(t: Int = turns) {
    val turn = list.layoutInfo.visibleItemsInfo.single { it.key == turnKey(t) }
    assertEquals("Domanda fuori dalla cima", 0, turn.offset)
    assertEquals(0, list.distanceToEnd())
    assertTrue("following deve essere vero", scroll.following.value)
    assertFalse(list.isScrollInProgress)
    val limit = composerTop() + 0.5f
    assertTrue("Risposta sotto il composer", bounds("answer$t").bottom <= limit)
    if (keyboard > 0) assertTrue("Tastiera sotto il composer", bounds("tastiera").bottom <= limit)
    repeat(queued) { assertTrue("Coda sotto il composer", bounds("coda$it").bottom <= limit) }
  }

  private fun reveal(t: Int = turns) {
    scroll.revealTurn(turnKey(t))
    advance(90)
  }

  // --- E-2, le righe verdi restano verdi -------------------------------------------------------------------------------

  @Test fun lazyTurnLast() {
    start(lazy = true)
    reveal()
    checkQuestionOnTop()
  }

  @Test fun screenTurnLast() {
    start(lazy = false)
    reveal()
    checkQuestionOnTop()
  }

  // --- E-2, le righe rosse --------------------------------------------------------------------------------------------

  private fun keyboardAndQueue(lazy: Boolean) {
    keyboard = 200
    queued = 2
    start(lazy)
    reveal()
    checkQuestionOnTop()
    // Lo spazio libero è l'area utile meno la coda e la tastiera, spaziature comprese.
    val info = list.layoutInfo
    val turn = info.visibleItemsInfo.single { it.key == "q1" }
    val room = info.viewportEndOffset - info.afterContentPadding
    val gaps = info.visibleItemsInfo.zipWithNext { a, b -> b.offset - a.offset - a.size }.last()
    assertEquals(room - (200 + 2 * QueuedDp) * density - 3 * gaps, turn.size)
  }

  @Test fun lazyKeyboardAndTwoQueued() = keyboardAndQueue(lazy = true)

  @Test fun screenKeyboardAndTwoQueued() = keyboardAndQueue(lazy = false)

  // Le misure esatte delle righe rosse di E-2 (tastiera 300 dp + 2 domande in coda da 60 dp, che in 600 dp
  // superano l'area utile): prima la domanda finiva a -840 px (LazyColumn) e -924 px (FluidScreen); ora
  // resta in cima e la crescita della risposta si segue comunque.
  private fun keyboard300AndTwoQueued60(lazy: Boolean) {
    keyboard = 300
    queued = 2
    queuedDp = 60
    start(lazy)
    reveal()
    val turn = list.layoutInfo.visibleItemsInfo.single { it.key == "q1" }
    assertEquals("Domanda fuori dalla cima", 0, turn.offset)
    assertTrue("following deve essere vero", scroll.following.value)
    assertFalse(list.isScrollInProgress)
    // Crescita della risposta: lascia la cima e segue fino in fondo.
    answer = 260
    advance(30)
    assertEquals(0, list.distanceToEnd())
    assertTrue(scroll.following.value)
  }

  @Test fun lazyKeyboard300AndTwoQueued60() = keyboard300AndTwoQueued60(lazy = true)

  @Test fun screenKeyboard300AndTwoQueued60() = keyboard300AndTwoQueued60(lazy = false)

  @Test fun lazyKeyboardOnly() {
    keyboard = 300
    start(lazy = true)
    reveal()
    checkQuestionOnTop()
  }

  @Test fun screenKeyboardOnly() {
    keyboard = 300
    start(lazy = false)
    reveal()
    checkQuestionOnTop()
  }

  private fun keyboardOpensThenAnswerGrows(lazy: Boolean) {
    keyboard = 0
    start(lazy)
    reveal()
    checkQuestionOnTop()
    // In FluidScreen l'area utile è più bassa: la barra in alto e 14 dp fra gli item.
    keyboard = if (lazy) 300 else 240
    advance(6)
    checkQuestionOnTop()
    // Crescita entro lo spazio rimasto: la domanda resta in cima.
    val free = list.layoutInfo.visibleItemsInfo.single { it.key == "q1" }.size / density - 48 - answer
    assertTrue("Spazio libero $free dp", free > 20)
    answer += free - 10
    advance(6)
    checkQuestionOnTop()
    // Oltre lo spazio: si segue la fine, sopra la tastiera.
    answer = 700
    advance(30)
    assertEquals(0, list.distanceToEnd())
    assertTrue(scroll.following.value)
    assertTrue(bounds("answer1").bottom <= bounds("tastiera").top + 0.5f)
    assertTrue(bounds("tastiera").bottom <= composerTop() + 0.5f)
    answer = 780
    advance(30)
    assertEquals(0, list.distanceToEnd())
    assertTrue(bounds("answer1").bottom <= bounds("tastiera").top + 0.5f)
    // La tastiera si chiude: il fondo resta sopra il composer.
    keyboard = 0
    advance(10)
    assertEquals(0, list.distanceToEnd())
    assertTrue(scroll.following.value)
    assertTrue(bounds("answer1").bottom <= composerTop() + 0.5f)
  }

  @Test fun lazyKeyboardOpensThenAnswerGrows() = keyboardOpensThenAnswerGrows(lazy = true)

  @Test fun screenKeyboardOpensThenAnswerGrows() = keyboardOpensThenAnswerGrows(lazy = false)

  private fun keyboardOpensAndClosesWithShortAnswer(lazy: Boolean) {
    keyboard = 0
    queued = 1
    start(lazy)
    reveal()
    checkQuestionOnTop()
    for (height in listOf(240, 0, 120, 220, 0)) {
      keyboard = height
      advance(4)
      checkQuestionOnTop()
    }
  }

  @Test fun lazyKeyboardOpensAndClosesWithShortAnswer() = keyboardOpensAndClosesWithShortAnswer(lazy = true)

  @Test fun screenKeyboardOpensAndClosesWithShortAnswer() = keyboardOpensAndClosesWithShortAnswer(lazy = false)

  // --- E-3, un item da 48 dp dopo il turno ---------------------------------------------------------------------------

  @Test fun lazyRowAfterTurn() {
    trailingRow = true
    start(lazy = true)
    reveal()
    checkQuestionOnTop()
    assertTrue(bounds("riga").bottom <= composerTop() + 0.5f)
  }

  @Test fun screenRowAfterTurn() {
    trailingRow = true
    start(lazy = false)
    reveal()
    checkQuestionOnTop()
    assertTrue(bounds("riga").bottom <= composerTop() + 0.5f)
  }

  // --- E-1, l'attesa della chiave ------------------------------------------------------------------------------------

  @Test fun waitingFollowsThePreviousAnswerThenRevealsTheKey() {
    keyboard = 120
    turns = 1
    start(lazy = false)
    scroll.revealTurn("q2")
    advance(10)
    assertTrue(scroll.awaitingTurn.value)
    assertTrue(scroll.following.value)
    // La risposta precedente cresce durante l'attesa: il fondo si segue.
    answer = 900
    advance(20)
    assertEquals(0, list.distanceToEnd())
    assertTrue(scroll.awaitingTurn.value)
    // La chiave arriva dopo 200 fotogrammi, entro il tetto di serie.
    advance(170)
    answer = 40
    turns = 2
    advance(90)
    assertFalse(scroll.awaitingTurn.value)
    checkQuestionOnTop(2)
  }

  @Test fun timeoutFallsBackToRevealLatest() {
    start(lazy = true)
    assertEquals(5_000L, FluidChatScroll.RevealTurnTimeoutMillis)
    scroll.revealTurn("mai")
    advance(30)
    assertTrue(scroll.awaitingTurn.value)
    advance((FluidChatScroll.RevealTurnTimeoutMillis / 16).toInt() + 10)
    assertFalse(scroll.awaitingTurn.value)
    assertTrue(scroll.following.value)
    assertEquals(0, list.distanceToEnd())
    // Senza ancora un turno nuovo è un item normale: niente spazio libero.
    turns = 2
    turnKey = { if (it == 2) "mai" else "q$it" }
    advance(60)
    val turn = list.layoutInfo.visibleItemsInfo.single { it.key == "mai" }
    assertEquals((48 + answer) * density, turn.size)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun ownTimeout() {
    start(lazy = true)
    scroll.revealTurn("mai", timeoutMillis = 400)
    advance(10)
    assertTrue(scroll.awaitingTurn.value)
    advance(40)
    assertFalse(scroll.awaitingTurn.value)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun cancelRevealStopsWaitingWithoutMoving() {
    start(lazy = true)
    val place = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
    scroll.revealTurn("q2")
    advance(10)
    assertTrue(scroll.awaitingTurn.value)
    scroll.cancelReveal()
    advance(10)
    assertFalse(scroll.awaitingTurn.value)
    assertTrue(scroll.following.value)
    assertEquals(place, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
    // Il turno arrivato dopo è un item normale e si segue il fondo.
    turns = 2
    advance(60)
    val turn = list.layoutInfo.visibleItemsInfo.single { it.key == "q2" }
    assertEquals((48 + answer) * density, turn.size)
    assertEquals(0, list.distanceToEnd())
    assertTrue(scroll.following.value)
  }

  @Test fun cancelRevealKeepsAQuestionAlreadyOnTop() {
    start(lazy = true)
    reveal()
    checkQuestionOnTop()
    scroll.cancelReveal()
    advance(10)
    checkQuestionOnTop()
  }

  @Test fun readingPositionEndsTheWait() {
    start(lazy = true)
    scroll.revealTurn("q2")
    advance(10)
    scroll.requestReadingPosition(10)
    advance(10)
    assertFalse(scroll.awaitingTurn.value)
    assertFalse(scroll.following.value)
  }

  // --- La chiave salvata -----------------------------------------------------------------------------------------------

  private companion object {
    const val QueuedDp = 32
  }

  private class Unsaveable(val id: Int) {
    override fun equals(other: Any?) = other is Unsaveable && other.id == id
    override fun hashCode() = id
  }

  // LazyColumn rifiuta già da sé le chiavi degli item che non si salvano. La chiave di revealTurn
  // invece è dell'app e può essere qualsiasi cosa: qui non arriva mai fra gli item.
  @Test fun unsaveableKeyIsNotSaved() {
    start(lazy = true)
    scroll.revealTurn(Unsaveable(2))
    advance(5)
    val saved = registry.performSave()
    assertNotNull(saved)
    mounted = false
    advance(3)
    registry = SaveableStateRegistry(saved, saveable)
    mounted = true
    advance(30)
    assertFalse(scroll.awaitingTurn.value)
    assertTrue(scroll.following.value)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun saveableKeySurvivesTheWait() {
    start(lazy = true)
    scroll.revealTurn("q2")
    advance(5)
    val saved = registry.performSave()
    mounted = false
    advance(3)
    registry = SaveableStateRegistry(saved, saveable)
    mounted = true
    advance(10)
    assertTrue(scroll.awaitingTurn.value)
    turns = 2
    advance(90)
    assertFalse(scroll.awaitingTurn.value)
    checkQuestionOnTop(2)
  }

  // --- Regressioni dalla revisione indipendente -----------------------------------------------------------------------

  @Test fun tallTurnRevealedFromAfarWithReducedMotionClearsAwaiting() {
    motionScale = 0f
    answer = 700
    start(lazy = true)
    scroll.requestReadingPosition(0)
    advance(6)
    scroll.revealTurn("q1", timeoutMillis = 500)
    advance(6)
    val turn = list.layoutInfo.visibleItemsInfo.single { it.key == "q1" }
    assertEquals("Il turno lungo deve arrivare in cima", 0, turn.offset)
    assertFalse("awaitingTurn deve essere falso subito dopo l'arrivo", scroll.awaitingTurn.value)
    // cancelReveal su un turno già in cima non deve togliere l'ancora né spostare la domanda.
    scroll.cancelReveal()
    advance(6)
    assertEquals(0, list.layoutInfo.visibleItemsInfo.single { it.key == "q1" }.offset)
  }

  @Test fun tallTurnRevealedFromAfarDoesNotTimeoutAndJumpToBottom() {
    answer = 700
    start(lazy = true)
    scroll.requestReadingPosition(0)
    advance(6)
    scroll.revealTurn("q1", timeoutMillis = 500)
    advance(90) // 1440 ms > 500 ms
    val turn = list.layoutInfo.visibleItemsInfo.single { it.key == "q1" }
    assertFalse("awaitingTurn deve essere falso dopo l'arrivo", scroll.awaitingTurn.value)
    assertEquals("Il turno lungo deve restare ancorato in cima (offset 0), non saltare in fondo per timeout", 0, turn.offset)
    assertTrue(scroll.following.value)
  }

  @Test fun rapidRevealTurnReplacementDoesNotExpireEarly() {
    start(lazy = true)
    scroll.revealTurn("mai-a", timeoutMillis = 160)
    advance(9) // 144 ms trascorsi
    assertTrue(scroll.awaitingTurn.value)
    // Un fotogramma porta il vecchio delay(160) alla scadenza; prima che il looper lo smaltisca e la
    // ricomposizione smonti il vecchio effetto arriva un nuovo revealTurn con tetto lungo.
    compose.mainClock.advanceTimeByFrame()
    scroll.revealTurn("mai-b", timeoutMillis = 5_000)
    Snapshot.sendApplyNotifications()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    advance(5)
    assertTrue("Il nuovo revealTurn('mai-b', 5000) non deve essere annullato dal timer di 'mai-a'", scroll.awaitingTurn.value)
  }

  @Test fun zeroBottomPaddingAppendsItemAfterAnchoredTurn() {
    bottomPaddingDp = 0
    start(lazy = true)
    reveal()
    checkQuestionOnTop()
    trailingRow = true
    advance(60)
    assertEquals("La nuova riga aggiunta dopo il turno ancorato deve arrivare in fondo", 0, list.distanceToEnd())
    assertTrue(scroll.following.value)
  }

  @Test fun scrollDownFarAboveBottomDoesNotFalseReattach() {
    bottomPaddingDp = 16
    start(lazy = true)
    reveal()
    extraItems = 20
    advance(30)
    // Il lettore torna vicino al vecchio turno ancorato (>3000 px sopra il fondo) e scorre appena verso il basso.
    scroll.requestReadingPosition(40, 0)
    advance(6)
    assertFalse(scroll.following.value)
    assertEquals(null, list.distanceToEnd())
    // Segno positivo in LazyListState.dispatchRawDelta = scorrimento verso il basso (direction > 0).
    // +120 px lascia q1 ancora parzialmente visibile (56 px) e porta estimatedRemaining sotto FollowSlack (96 px) pur essendo >3000 px sopra il fondo.
    compose.runOnUiThread { list.dispatchRawDelta(120f) }
    advance(6)
    assertTrue(
      "La lista deve essersi spostata verso il basso (${list.firstVisibleItemIndex}:${list.firstVisibleItemScrollOffset})",
      list.firstVisibleItemIndex > 40 || (list.firstVisibleItemIndex == 40 && list.firstVisibleItemScrollOffset > 0),
    )
    assertFalse("follow non deve riagganciarsi a >3000 px dal fondo", scroll.following.value)
  }
}
