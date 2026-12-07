package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.client.QueueRow
import dev.antigravity.fluidengine.people.crypto.PeopleDetected

/**
 * F8.132 · Un atto letto dalla fila (`PeopleApi.readQueue`) diventa un [QueuedAct] per [GroupChecker]: i byte di `c`, `tk`,
 * dei pacchetti e dei `fuori`, oppure le sole impronte (32 byte) dei pacchetti che il server ha già buttato (punto 17).
 * Una riga storta (base64 rotto, campi vuoti, byte e impronte mescolati) è [PeopleDetected]: la fila non si fida.
 */
fun QueueRow.toQueuedAct(): QueuedAct {
  if (r < 1) throw PeopleDetected("atto della fila senza numero")
  val bytesPk = pk
  val bytesOut = out
  val hashesPk = pkHashes
  val hashesOut = outHashes
  val pieces: Pair<List<QueuedPiece>, List<QueuedPiece>> = when {
    bytesPk != null && bytesOut != null && hashesPk == null && hashesOut == null ->
      bytesPk.map { QueuedPiece.of(rowBytes(it, "pk")) } to bytesOut.map { QueuedPiece.of(rowBytes(it, "out")) }
    bytesPk == null && bytesOut == null && hashesPk != null && hashesOut != null ->
      hashesPk.map { QueuedPiece.gone(rowHash(it)) } to hashesOut.map { QueuedPiece.gone(rowHash(it)) }
    else -> throw PeopleDetected("atto della fila con pacchetti e impronte mescolati")
  }
  return QueuedAct(r, rowBytes(c, "c"), rowBytes(tk, "tk"), pieces.first, pieces.second)
}

private fun rowBytes(s: String, what: String): ByteArray =
  runCatching { PampaBase64.decode(s) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: throw PeopleDetected("atto della fila illeggibile: $what")

private fun rowHash(s: String): ByteArray = rowBytes(s, "impronta").also { if (it.size != 32) throw PeopleDetected("impronta di un pacchetto storta") }
