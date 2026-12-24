package dev.antigravity.fluidglass.contract

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm

/**
 * Di che vetro e' fatta la guida. Non e' un `FluidGlass` qualsiasi perche' fra due passi il materiale **cambia a poco a poco**, e per
 * farlo il guscio deve poterne leggere i numeri.
 *
 * Tutti i limpidi hanno `dimming = 0`: le gocce non portano testo piccolo, e lo scurimento su una sabbia chiara diventa marrone.
 */
@Immutable
data class GuideMaterial(val clear: Boolean, val magnification: Float = 0f, val refraction: Float = 1f) {
  val glass: FluidGlass get() = if (clear) FluidGlass.clear(dimming = 0f, magnification = magnification, refraction = refraction) else FluidGlass.Regular

  companion object {
    /** Una goccia d'acqua: ingrandisce i solchi. Passi 2, 4, 5 e 6. */
    val Drop = GuideMaterial(clear = true, magnification = .22f)
    /** Sopra le lettere del titolo: con la rifrazione intera si romperebbero. Passo 1. */
    val Letters = GuideMaterial(clear = true, magnification = .19f, refraction = .62f)
    /** Con dentro un luogo. Passi 7, 8 e la scheda della fine. */
    val Place = GuideMaterial(clear = true, magnification = .06f)
    /** Il vetro smerigliato che porta una scritta e passa da chiaro a scuro. Passo 3. */
    val Plate = GuideMaterial(clear = false)
  }
}

/**
 * Com'e' fatto il vetro-guida quando un passo e' fermo. Al massimo otto pezzi, in pixel della finestra: [Stage.circle] e [Stage.slab] li
 * costruiscono.
 *
 * Il posto nella lista e' l'identita': fra due pose il pezzo 0 resta il pezzo 0. Chi manca nasce dal pezzo piu' vicino, chi e' di troppo ci
 * rientra.
 *
 * @param blend fin dove due pezzi vicini si tengono per mano, in dp della sabbia. Il ponte e' pieno entro un raggio e si rompe a uno e mezzo.
 *   Zero: i pezzi non si uniscono mai.
 */
@Immutable
data class GuidePose(val pieces: List<FluidForm.Slab>, val material: GuideMaterial = GuideMaterial.Drop, val blend: Dp = 22.dp) {
  init { require(pieces.size in 1..FluidForm.Group.MaxPieces) { "Una posa ha da uno a otto pezzi, non ${pieces.size}." } }
}

/** Una molla: in quanti secondi risponde, e quanto e' smorzata (1 non rimbalza). */
@Immutable
data class GuideSpring(val response: Float, val damping: Float) {
  companion object {
    /** Fra un passo e l'altro. */
    val Passage = GuideSpring(.52f, .80f)
    /** Al rilascio del dito. */
    val Release = GuideSpring(.50f, .80f)
    /** Un pezzo che insegue il dito (la testa del passo 5). */
    val Chase = GuideSpring(.10f, .80f)
  }
}

/**
 * L'unico vetro del percorso. Vive sopra le scene: una scena lo guida, non lo disegna.
 *
 * I pezzi si muovono con molle proprie, che ripartono sempre da dove sono e con la velocita' che hanno: si puo' cambiare idea in qualunque
 * momento. Chi non e' il passo di adesso non lo muove: le sue chiamate non fanno niente, quindi un dito rimasto giu' durante un passaggio
 * non da' fastidio. Col movimento ridotto tutto arriva subito.
 */
@Stable
interface GuideGlass {
  /** I pezzi di questo fotogramma, dove si vedono. Cambia a ogni fotogramma: si legge disegnando o posizionando, mai componendo. */
  val pieces: List<FluidForm.Slab>
  /** Falso finche' qualcosa si muove, da solo o sotto il dito. Un pezzo in mano a dito fermo conta come fermo. Si puo' leggere componendo. */
  val isResting: Boolean
  /** Da che parte sta il vetro adesso: vero se quello che ci si scrive sopra e' chiaro. Lo decide l'engine, una volta per giro; prima di Android 13, e col contrasto alto, lo dice la duna del passo 3. */
  val isOnDark: Boolean

  /** Sotto il dito: il pezzo e' li' subito. Resta in mano finche' non si chiama [steer] o [settle]. */
  fun hold(piece: Int, center: Offset)
  /** Tutta la posa sotto il dito, misure comprese (passo 8). */
  fun hold(pose: GuidePose)
  /**
   * Cambia la meta e torna subito: si puo' chiamare a ogni movimento del dito. [velocity], in pixel al secondo, e' di chi era in mano; se non
   * si passa vale quella che il pezzo aveva. Gli altri tengono la loro.
   * @param release quale pezzo lascia il dito, se ce n'e' piu' d'uno in mano: gli altri restano sotto il loro. Di serie si lasciano tutti.
   */
  fun steer(pose: GuidePose, velocity: Offset = Offset.Unspecified, spring: GuideSpring = GuideSpring.Release, release: Int = AllPieces)
  /** Come [steer], e aspetta che sia tutto fermo. Se intanto la meta cambia, ritorna. */
  suspend fun settle(pose: GuidePose, velocity: Offset = Offset.Unspecified, spring: GuideSpring = GuideSpring.Release)
  /** Il pezzo cede sotto il dito: si allarga dell'8% e resta trasparente. */
  fun press(piece: Int, pressed: Boolean)
  /** Un colpo alle misure, in pixel al secondo: x positivo allarga, y negativo schiaccia. Gli urti del lancio, il tocco del passo 1. */
  fun bump(piece: Int, size: Offset)
  /** Il pezzo [piece] diventa il primo e il primo prende il suo posto (il luogo scelto nel passo 7). Sullo schermo non si muove niente. */
  fun lead(piece: Int)
  /** Quale pezzo c'e' sotto [point], con [slop] pixel di tolleranza; -1 se nessuno. */
  fun pieceAt(point: Offset, slop: Float): Int

  companion object {
    /** Per [steer]: il dito lascia tutti i pezzi che ha in mano. */
    const val AllPieces = -1
  }
}
