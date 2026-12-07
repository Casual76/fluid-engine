package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.people.crypto.PeopleLabels

/**
 * F8.132 · M-26 · Le etichette dei gruppi veri (progetto della Chat § 3.8, punti 1, 2, 5, 6, 8, 13, 17, 17 bis e 22).
 * I segnaposto si riempiono con [PeopleLabels.fill]: id del gruppo, fila, casella, appartenenza e `mid` in base64url,
 * i numeri in decimale. Tutte senza sale (HKDF col sale vuoto, come il resto del contratto).
 *
 * Le etichette del contratto sono quelle del § 3.8; quelle segnate «scelta di F8.132» il contratto non le scrive e sono
 * la via più stretta, nel rapporto del passo 1.
 */
object GroupLabels {
  /** La firma dello stato: l'involucro di § 2.4 con l'etichetta `pampa/v1/gruppo-stato` al posto di `gruppo-firma`. */
  const val STATE_SIG = "pampa/v1/gruppo-stato|<group>|<w>|<e>|"

  /** La chiave di `c` (lo stato e `fp`): `sk = HKDF(K, …)`. Anche i dati associati di `c`. */
  const val STATE_KEY = "pampa/v1/gruppo-stato|<group>|<f>|<r>"

  /** La chiave di `tk`, ricavata allo stesso modo. Anche i dati associati di `tk`. */
  const val TOKENS_KEY = "pampa/v1/gruppo-gettoni|<group>|<f>|<r>"

  /** La chiave usa-e-getta del pacchetto per il membro [a], e l'`info` del suo HPKE. */
  const val PACKET = "pampa/v1/gruppo-pacchetto|<group>|<f>|<r>|<a>"

  /** La chiave usa-e-getta del `fuori` per la persona tolta [a], e l'`info` del suo HPKE. */
  const val OUT = "pampa/v1/gruppo-fuori|<group>|<f>|<r>|<a>"

  /** `fp` firma questa etichetta seguita da `H(S)` e da `ph`. */
  const val PACKETS_SIG = "pampa/v1/gruppo-pacchetti|"

  /** `kc = HMAC(chiave, …)`. */
  const val KEY_CHECK = "pampa/v1/gruppo-chiave|<group>|<epoch>"

  /** Una voce di `ku`: i primi 16 byte di `HMAC(chiave, …)`. */
  const val KEY_ID = "pampa/v1/gruppo-chiave-id|<group>"

  /** L'id di una fila nuova: i primi 16 byte di `SHA-256(etichetta ‖ n)`. */
  const val NEW_QUEUE = "pampa/v1/gruppo-fila-nuova|"

  /** Il segreto dello spostamento `x_i = HKDF(K, …)`. */
  const val MOVE_SECRET = "pampa/v1/gruppo-sposta|<group>|<f>|<r>|<i>"

  /** L'inizio dei byte dello spostamento. */
  const val MOVE_QUEUE = "pampa/v1/gruppo-fila|"

  /** Il seme dei gettoni `g = HKDF(chiave di lavoro privata w, …)`. */
  const val TOKEN_SEED = "pampa/v1/gruppo-gettoni-seme|<group>|<m>"
  const val TOKEN = "gettone|<n>"
  const val RESERVE = "riserva|<a>|<i>"
  const val REPLY = "risposta|<n>"

  /** L'`inoltro`: la firma di chi fa entrare [a] con l'appartenenza [m], fino a [exp] (millisecondi). */
  const val FORWARD = "pampa/v1/gruppo-inoltro|<group>|<f>|<m>|<a>|<exp>"

  /** Il `riscontro`: la firma di chi ha controllato da sé l'atto [r] con l'impronta [h], per l'appartenenza [m]. */
  const val ACK = "pampa/v1/gruppo-riscontro|<group>|<f>|<r>|<h>|<m>"

  /**
   * Scelta di F8.132: la firma delle richieste che entrano in `ops` (`ingresso`, `esco`, `chiavi-membro`, `rinnova`).
   * Un'etichetta sua, così una richiesta firmata non vale come messaggio né come stato.
   */
  const val REQUEST_SIG = "pampa/v1/gruppo-richiesta|<group>|<w>|<e>|"

  /** Il seme dei sigilli nei gruppi, con `seal.n` e senza: le formule di F8.115 (M-41), mai dalla chiave dell'epoca. */
  const val SEAL_SEED_N = "pampa/v1/sigillo-seme-n|<n>|<mid>"
  const val SEAL_SEED_GROUP = "pampa/v1/sigillo-seme-gruppo|<group>|<w>|<mid>"

  internal fun utf8(template: String, vararg values: Pair<String, Any>): ByteArray =
    PeopleLabels.fill(template, *values).toByteArray(Charsets.UTF_8)
}
