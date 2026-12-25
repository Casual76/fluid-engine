package dev.antigravity.fluidglass.contract

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Un passo. L'oggetto e' nuovo a ogni visita: quello che ci si tiene dentro ricomincia da capo da solo.
 *
 * Il guscio lo compone **prima** che si veda, mentre si guarda il passo precedente, e lo butta a passaggio finito. In quel tempo
 * [StepScope.isActive] e' falso: niente effetti finche' non diventa vero.
 *
 * Una scena non crea superfici di vetro sue: c'e' il vetro-guida. Fanno eccezione il comando (`control/`), nel passo 8 e nella fine, e il
 * contenitore dei pannelli della fine. In vista al massimo quattro durante il percorso, nove nella fine.
 */
@Stable
interface StepScene {
  val step: Step

  /** Dove sta il vetro quando il passo comincia. Funzione pura: stessa finestra, stessa posa. Le prove confrontano questa. */
  fun pose(stage: Stage): GuidePose

  /**
   * Dove sta il vetro **adesso**, se il gesto l'ha gia' spostato (il sole a un'altra ora, la goccia staccata, il luogo raccolto). Il guscio la
   * chiede quando la finestra cambia misura e quando ci si ripensa a meta' passaggio: allora il passo **continua**, non ricomincia.
   */
  fun poseNow(stage: Stage): GuidePose = pose(stage)

  /**
   * Il passaggio che porta qui comincia adesso. Si chiama una volta, **nello stesso fotogramma**: qui si scrive quello che la sabbia nuova legge
   * subito (`input.showPlaces`). Il vetro parte da solo verso [pose].
   *
   * Aprendo l'app non c'e' nessun passaggio: si chiama col vetro gia' alla posa, e da qui lo si puo' far partire da un altro punto (la goccia
   * che rotola lungo il nome).
   */
  fun arrive(scope: StepScope) {}

  /** L'ora con cui comincia la sabbia di questo passo, se ne segue una (2 e 8). Il guscio la scrive in `input.hour` prima che si veda. */
  fun startHour(story: Story): Float? = null

  /** Gesti, scritte sul vetro, azioni del lettore di schermo. Riempie la finestra; il gesto si ascolta qui, in pixel della finestra. */
  @Composable fun Content(scope: StepScope)

  /** Il gesto che l'invito mostra. Nullo: niente invito (la fine). */
  fun invite(scope: StepScope): InviteGesture? = null
}

/**
 * Il gesto mostrato dal dito leggero: dove sta il dito, da 0 a 1. Si rilegge ogni volta che l'invito comincia.
 * @param accompanies vero se il dito rallenta a due terzi della strada (un trascinamento), falso se segue [path] fino in fondo.
 * @param onTouch chiamato quando il dito mostrato si posa, una volta per ogni invito: e' il momento di far tremare la goccia (`guide.bump`). Nullo:
 *   il vetro non si accorge di niente. Nella pagina lo fa solo il passo 1, 0,35 secondi dopo che il dito compare: 260 dp al secondo, piu' largo e piu' basso.
 */
@Immutable
class InviteGesture(val accompanies: Boolean = true, val onTouch: (() -> Unit)? = null, val path: (Float) -> Offset) {
  /** Dove si vede davvero il dito, da 0 a 1. E' questo che la gente copia: le prove guardano questo, non [path]. */
  fun shown(u: Float): Offset = path(if (accompanies) u * Accompany else u)

  private companion object { const val Accompany = .62f }
}

/** Quello che passa da un passo all'altro e sopravvive alla morte dell'app: il luogo scelto e la sua ora. */
@Stable
class Story(place: String = "cratere", hour: Float = 17.4f) {
  /** Uno dei [PlaceKeys]. */
  var place: String by mutableStateOf(place)
  /** L'ora nel luogo, 0..24: la scrive il comando. */
  var hour: Float by mutableFloatStateOf(hour)
}

/** Quanto e' grande la frase in basso a sinistra: quella del passo, o il nome del luogo in cui si e' entrati. */
enum class PhraseSize { Step, Place }

/** Una scritta o un comando che un passo mette sulla sabbia. Serve solo alle prove: vedi [StepScope.apart]. */
val Apart = SemanticsPropertyKey<Unit>("Apart")

/** Quello che un passo puo' chiedere al guscio. */
@Stable
interface StepScope {
  val step: Step
  /** La finestra. Cambia quando si gira il tablet o si divide lo schermo: il guscio riporta il vetro a [StepScene.poseNow]. */
  val stage: Stage
  val guide: GuideGlass
  val input: MutableWorldInput
  val story: Story

  /** Vero dall'istante in cui il passaggio verso questo passo comincia fino a quello in cui si va altrove. Si puo' leggere componendo. */
  val isActive: Boolean
  /** Quanto si vede il passo, da 0 a 1: sale quando il colore nuovo e' arrivato, scende subito quando si va via. Solo disegnando: vedi [arriving]. */
  val presence: Float
  /** Secondi da quando il passaggio e' cominciato; fermo a [Settled] quando e' finito. Solo disegnando, per chi vuole tempi suoi. */
  val sinceArrival: Float
  val isDone: Boolean

  /** Il gesto e' riuscito: il segno avanti si accende. Si puo' chiamare piu' volte; non torna indietro. */
  fun done()
  /**
   * Al passo dopo, per chi ci va col gesto (1 e 7). [from] e' da dove parte il colore; di serie dal vetro.
   * @param seamless lo schermo e' gia' quello del passo dopo (dal luogo aperto al passo 8): nessun colore che si allarga.
   */
  fun next(from: Offset? = null, seamless: Boolean = false)
  /** A un passo qualunque: «Rivedi un passo», nella fine. */
  fun goTo(step: Step)
  /** Il tasto avanti chiede prima a [handler]: vero se ci ha pensato lui (il passo 8, che prima raccoglie). Nullo lo toglie. */
  fun onNext(handler: (() -> Boolean)?)
  /**
   * Si sta per andare altrove: avanti, Indietro, o il gesto Indietro che comincia a sbirciare. [handler] si chiama **prima** che il vetro parta, ed e'
   * l'ultimo momento in cui questo passo lo muove: qui si ferma quello che vola. Si iscrive una volta, in [StepScene.arrive]; vale anche per chi ci
   * ripensa e poi se ne va di nuovo.
   */
  fun onLeave(handler: (() -> Unit)?)
  /** Il foglio Aspetto. */
  fun openAppearance()

  /** Cambia la frase; nullo rimette quella del passo. Il guscio dissolve una nell'altra e la fa leggere. */
  fun phrase(text: String?, size: PhraseSize = PhraseSize.Step)
  /** Scritte chiare (vero) o scure sulla sabbia. Di serie lo decide il guscio dal passo e dall'ora; serve quando un luogo copre la sabbia. */
  fun lightInk(light: Boolean?)

  /** Da mettere su tutto cio' che si vede e **non e' vetro**: compare e scompare col passo, senza strati a parte. */
  fun Modifier.arriving(): Modifier
  /**
   * Da mettere su ogni scritta del passo che sta **sulla sabbia** (i nomi dei luoghi, la riga del passo 1), subito dopo chi la posa. Non cambia niente:
   * dice alle prove che quel riquadro non deve toccare vetro, comandi e altre scritte, in nessuna finestra.
   */
  fun Modifier.apart(): Modifier = semantics { this[Apart] = Unit }
  /** Posa un riquadro su un pezzo di vetro, almeno [minimum] per lato, e lo segue. Per bersagli e nomi del lettore di schermo: il gesto no. */
  fun Modifier.onPiece(piece: Int, minimum: Dp = 48.dp): Modifier
  /**
   * Un'azione al posto del gesto, per il lettore di schermo e per la tastiera: un pulsante che si chiama [label]. Il dito non lo sente: il
   * gesto resta di chi sta sotto. Col fuoco della tastiera mostra un anello, e scatta con Invio e Spazio.
   */
  fun Modifier.action(label: String, perform: () -> Unit): Modifier
  /** Una scritta o un simbolo **sul vetro**: centrato sul pezzo, del colore che l'engine sceglie per quel vetro. Compare col passo. */
  @Composable fun OnGlass(piece: Int, modifier: Modifier, content: @Composable BoxScope.() -> Unit)

  companion object {
    /** Il valore di [sinceArrival] a passaggio finito. */
    const val Settled = 9f
  }
}
