package dev.antigravity.fluidengine.viewer.archive

import androidx.compose.runtime.Immutable
import java.util.BitSet

/**
 * R6-C1 (`review/R6/w1/sol.md` 1, `opus.md` 3) · Le voci scelte per l'estrazione: un bit per voce, al suo numero
 * nell'archivio ([ArchiveItem.ordinal]), mai i percorsi. Il numero è quello della voce nel file, uguale con ogni codifica
 * dei nomi e a ogni riapertura dello stesso file (l'impronta lo garantisce): non si sposta su un'altra voce se l'elenco
 * cambia codifica. Gli ordinali stanno sotto [FluidArchiveLimits.maxEntries] (il decodificatore si ferma lì), quindi
 * a 10.000 voci l'insieme è al più 157 numeri: 1,25 KB nello stato salvato della pagina ([words]).
 *
 * Non cambia: ogni scelta ne fa una nuova (una copia di quei 157 numeri), e «Seleziona tutto» la costruisce in un passo
 * solo ([of]). Prima la selezione era un insieme di percorsi copiato a ogni voce scelta: «Seleziona tutto» costava il
 * quadrato delle voci (1,6 s a 10.000 sul PC) e tutti i percorsi finivano nel `Bundle` (~2 MB, oltre il limite di Android).
 */
@Immutable
internal class ArchiveChoice private constructor(private val bits: BitSet) {
  /** Quante voci sono scelte. */
  val count: Int = bits.cardinality()

  operator fun contains(item: ArchiveItem): Boolean = item.ordinal >= 0 && bits[item.ordinal]

  /** La stessa scelta con [item] scelta o no. */
  fun with(item: ArchiveItem, chosen: Boolean): ArchiveChoice {
    if (item.ordinal < 0 || contains(item) == chosen) return this
    return ArchiveChoice((bits.clone() as BitSet).apply { set(item.ordinal, chosen) })
  }

  /** La stessa scelta più tutte [items]. */
  fun plus(items: Iterable<ArchiveItem>): ArchiveChoice =
    ArchiveChoice((bits.clone() as BitSet).apply { for (item in items) if (item.ordinal >= 0) set(item.ordinal) })

  /** La stessa scelta senza [items]. */
  fun minus(items: Iterable<ArchiveItem>): ArchiveChoice =
    ArchiveChoice((bits.clone() as BitSet).apply { for (item in items) if (item.ordinal >= 0) clear(item.ordinal) })

  /** Solo le voci che [tree] offre ([ArchiveTree.isExtractable]): dopo un elenco nuovo (un'altra codifica, la pagina rifatta). */
  fun within(tree: ArchiveTree): ArchiveChoice {
    val kept = BitSet()
    for (item in tree.extractable) if (contains(item)) kept.set(item.ordinal)
    return if (kept == bits) this else ArchiveChoice(kept)
  }

  /** La forma da salvare: i numeri dell'insieme di bit (vuota se niente è scelto). */
  fun words(): LongArray = bits.toLongArray()

  override fun equals(other: Any?): Boolean = other is ArchiveChoice && other.bits == bits

  override fun hashCode(): Int = bits.hashCode()

  companion object {
    val None: ArchiveChoice = ArchiveChoice(BitSet())

    /** [items] scelte, in un passo solo. */
    fun of(items: Iterable<ArchiveItem>): ArchiveChoice = None.plus(items)

    /** La scelta salvata con [words] (da rimettere [within] l'elenco di adesso). */
    fun restore(words: LongArray): ArchiveChoice = ArchiveChoice(BitSet.valueOf(words))
  }
}
