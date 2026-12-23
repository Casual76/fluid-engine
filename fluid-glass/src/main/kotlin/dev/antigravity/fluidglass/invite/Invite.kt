package dev.antigravity.fluidglass.invite

import androidx.compose.runtime.Composable
import dev.antigravity.fluidglass.contract.InviteGesture

/**
 * L'invito: dopo 2,2 secondi di quiete un dito leggero mostra il gesto, e torna ogni 4,4. SEGNAPOSTO di OP1, lo riscrive SO2.
 *
 * Il guscio lo compone solo quando ha senso: passo fermo, gesto non ancora riuscito, movimento non ridotto. Sta sopra le scene e sotto il
 * foglio Aspetto, e non prende tocchi. Fra un invito e l'altro si aspetta con un ritardo, non contando fotogrammi: da fermo devono essere zero.
 *
 * @param touches cambia a ogni dito posato: l'invito sparisce e ricomincia ad aspettare.
 */
@Composable
internal fun Invite(gesture: InviteGesture, touches: Int) {}
