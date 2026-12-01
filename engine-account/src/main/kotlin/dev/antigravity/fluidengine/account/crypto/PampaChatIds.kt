package dev.antigravity.fluidengine.account.crypto

/**
 * Formule v1 degli identificativi Chat (M-46), condivise con il banco JVM. Lo Store custodisce il segreto e
 * consegna all'app solo gli identificativi. Le etichette e l'ordine dei byte sono fissati dal vettore M-46.
 */
object PampaChatIds {
  private const val DOMAIN = "pampa/v1/chat-id"
  private const val ID_BYTES = 16
  private const val ROOT_BYTES = 32
  private val SERVICE_LABEL = Regex("[a-z][a-z0-9-]*")

  /** Etichetta della chiave dei descrittori dei sigilli. */
  const val SEAL_DESCRIPTOR = "seal-descriptor"

  /** Dal seme privato Ed25519 della persona, 32 byte in HKDF-SHA256. */
  fun deriveSecret(privateRoot: ByteArray): ByteArray =
    PampaCrypto.hkdf(root(privateRoot), info = DOMAIN)

  /** Identificativo di una persona, dalla sua radice pubblica verificata. */
  fun pid(secret: ByteArray, publicRoot: ByteArray): String =
    id(secret, "pid", root(publicRoot))

  /** Identificativo della chat a due, dalla radice pubblica verificata dell'altra persona. */
  fun directCid(secret: ByteArray, publicRoot: ByteArray): String =
    id(secret, "cid/direct", root(publicRoot))

  /** Identificativo della chat di gruppo, dall'id del gruppo (16 byte in base64url canonica). */
  fun groupCid(secret: ByteArray, groupId: String): String {
    val bytes = PampaBase64.decode(groupId)
    require(bytes.size == ID_BYTES && PampaBase64.encode(bytes) == groupId) { "id di gruppo non valido" }
    return id(secret, "cid/group", bytes)
  }

  /** Identificativo del profilo locale, che cambia con «Ricomincia». */
  fun persona(secret: ByteArray): String = id(secret, "persona", PampaCrypto.EMPTY)

  /** Chiave di servizio di 32 byte. Assegnare un'etichetta fissa distinta a ogni servizio dello Store. */
  fun serviceKey(secret: ByteArray, label: String): ByteArray {
    require(SERVICE_LABEL.matches(label)) { "etichetta del servizio non valida" }
    return PampaCrypto.hkdf(root(secret), info = "$DOMAIN/service/$label")
  }

  private fun id(secret: ByteArray, label: String, data: ByteArray): String =
    PampaBase64.encode(PampaCrypto.hmacSha256(root(secret), "$DOMAIN/$label|".encodeToByteArray() + data).copyOf(ID_BYTES))

  private fun root(bytes: ByteArray): ByteArray {
    require(bytes.size == ROOT_BYTES) { "seme, radice o segreto Chat di lunghezza non valida" }
    return bytes
  }
}
