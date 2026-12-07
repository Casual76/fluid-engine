package dev.antigravity.fluidengine.people.testing

import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.groups.GroupGesture
import dev.antigravity.fluidengine.people.groups.PeopleGroups
import dev.antigravity.fluidengine.people.groups.TokenRow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * F8.132 · Passo 5 · **Mara sui telefoni veri**: i gesti di uno Store modificato che il corredo del contratto chiede
 * alla scena (G18, G19), fatti dal motore vero di un altro telefono. Solo per le prove: lo Store non li usa.
 */
object GroupMara {
  /**
   * [mara], amministratrice di [group], cambia la chiave e nello stesso atto rifà la riga di `tk` di [victim] con un
   * gettone a caso. Per gli altri l'atto vale (la riga la controlla solo chi la possiede); [victim] la trova guasta.
   */
  suspend fun spoilRow(mara: PeopleGroups, group: String, victim: String) {
    mara.tamperRows = { g, rows ->
      if (g != group) rows else rows.map { if (it.a == victim && !it.isReserve) TokenRow.token(victim, PampaCrypto.random(32), it.w, (it.n ?: 0) + 7) else it }
    }
    try {
      mara.rotate(group)
    } finally {
      mara.tamperRows = null
    }
  }

  /** [inviter], che ha inoltrato l'ingresso di [mailbox] in [group], gli dice di no (`ingresso-esito` negativo). */
  suspend fun refuseJoin(inviter: PeopleGroups, group: String, mailbox: String) = inviter.refuseJoin(group, mailbox)

  /**
   * F8.132 · Passo 6 · [mara], amministratrice di [group], toglie [victim] con un atto guasto per gli altri (un pacchetto
   * in più, `fp` che non torna): per [victim] l'uscita è da confermare per 7 giorni (G03, G04, G17).
   */
  suspend fun removeBadly(mara: PeopleGroups, group: String, victim: String) = mara.forgeBadRemoval(group, victim)

  /** F8.132 · Passo 6 · [mara] scrive adesso un `riallinea`: la continuazione che rimette dentro chi era tolto (G03). */
  suspend fun restore(mara: PeopleGroups, group: String) {
    mara.rotateWaitMs = 0
    mara.enqueueGesture(group, buildJsonObject { put("t", PeopleGroups.RIALLINEA) }, repair = true)
    mara.run()
  }

  /** F8.132 · Passo 6 · Chiedo adesso il mio prossimo gettone a un amministratore (`rinnova`, G23). */
  suspend fun askRenew(groups: PeopleGroups, group: String) = groups.requestRenew(group)

  /** F8.132 · Passo 6 · Rimando adesso la mia riserva agli altri amministratori: chi ha chiuso la casella risponde `gone`. */
  suspend fun probeAdmins(groups: PeopleGroups) = groups.probeAdmins()

  /** F8.132 · Passo 6 · I miei atti passati in breve (`nomina:casella,protezione:casella,esce:casella`). */
  fun acts(groups: PeopleGroups, group: String): List<String> = groups.myActs(group)

  /**
   * F8.132 · Passo 7 · [mara] scrive una rinomina firmata con un altro nome nello stato ([forged]): l'atto non torna, e
   * chi lo legge lo scarta sapendo chi l'ha firmato (`integrity` con `act` e `who`).
   */
  suspend fun forgeRename(mara: PeopleGroups, group: String, name: String, forged: String) =
    mara.forgeAct(group, listOf(GroupGesture.Rename(name)), forged)

  /**
   * F8.132 · Passo 7 · [mara] cambia la chiave con un nome falso nello stato: a chi torna dopo molto, senza risposte, fa
   * da base della via (B), che la ripresa completa poi butta (§ 3.8 punto 17 bis, rischio 15).
   */
  suspend fun forgeRotation(mara: PeopleGroups, group: String, forged: String) =
    mara.forgeAct(group, listOf(GroupGesture.Rotate), forged)

  /**
   * F8.132c · Sol B4, Neon R4 · [mara] cambia la chiave con un nome falso nello stato, e subito dopo cambia ancora la
   * chiave con un atto normale agganciato a quello falsato: chi controlla solo l'ultimo passo prima della base non vede il
   * guasto.
   */
  suspend fun forgeChain(mara: PeopleGroups, group: String, forged: String) =
    mara.forgeAct(group, listOf(GroupGesture.Rotate), forged, then = listOf(GroupGesture.Rotate))

  /** F8.132 · Passo 7 · I gesti in attesa di [groups] adesso (con la rete che c'è). */
  suspend fun driveNow(groups: PeopleGroups, group: String) = groups.driveNow(group)

  /** F8.132b · I segreti dell'archivio dei gruppi di [groups], col loro nome: per il guardiano di M-18. */
  fun secrets(groups: PeopleGroups): List<Pair<String, ByteArray>> = groups.secretsForTests()

  /** F8.132 · Passo 6 · La rotazione e la continuazione partono senza l'attesa a caso (le prove a orologio fermo). */
  fun noWait(groups: PeopleGroups) {
    groups.rotateWaitMs = 0
  }
}
