package dev.antigravity.fluidengine.vault

import android.content.Context

/**
 * Una chiave AES-256-GCM del Keystore usata **direttamente**: ogni cifratura entra nel Keystore e la chiave non è mai
 * nella memoria dell'app. È la forma più semplice della cassaforte, per pochi segreti piccoli (una chiave di un
 * servizio, un token): ogni operazione costa un viaggio al Keystore, millisecondi nel TEE e decine con StrongBox.
 * Per molti valori, file o un DataStore serve una sezione di [FluidVault].
 *
 * Il formato è quello di `KeystoreCipher` di `engine-ai` dalla 2.x: **nonce(12) ‖ testo cifrato ‖ tag(16)**, col nonce
 * scelto dal Keystore. Le chiavi già scritte con quel formato e con lo stesso [alias] si riaprono senza toccare niente.
 *
 * La chiave nasce alla prima [seal], con [spec] (StrongBox quando c'è). Se c'è già (scritta da una versione di prima),
 * si usa com'è: i suoi parametri non si cambiano.
 *
 * **Fuori dal thread principale**: [seal] e [open] parlano col Keystore e sono bloccanti.
 *
 * **Prima del primo sblocco** dopo l'accensione (Direct Boot, R38 · K-08) [seal] e [open] lanciano
 * [VaultException.UserLocked] senza chiedere niente al Keystore: come risponda il Keystore a quell'ora non si sa per
 * ogni telefono, e un «la chiave non c'è» sbagliato farebbe nascere una chiave nuova al posto di quella buona. Lo sa solo
 * un Keystore di Android con un `Context` ([android] con `context`); senza, nessun controllo, come prima.
 */
class FluidKeystoreKey(
  /** Il nome della chiave nel Keystore. Cambiarlo vuol dire perdere l'accesso a quello che ha cifrato. */
  val alias: String,
  private val keystore: VaultKeystore,
  private val spec: VaultKeySpec = VaultKeySpec(),
) {
  init {
    require(alias.isNotBlank()) { "alias vuoto" }
  }

  /** Vero se la chiave c'è già nel Keystore. R39.5 · E-315 · Se il Keystore non risponde, nel dubbio è vero. */
  val exists: Boolean
    get() = try {
      keystore.contains(alias)
    } catch (_: VaultException.Unavailable) {
      true
    }

  /**
   * Cifra [plain]: nonce(12) ‖ testo cifrato ‖ tag(16). Crea la chiave se manca.
   *
   * R39.5 · E-315 · Se la chiave c'è ancora ma è **persa di sicuro** la toglie e ne fa una nuova: quello che chiudeva non si
   * apre più comunque, e prima chi reinseriva un segreto si sentiva dire di no ogni volta. Una chiave con un'autenticazione
   * ([VaultKeySpec.auth]) no: esce [VaultException.Invalidated], e decide l'app con [delete].
   *
   * @param associated i dati associati (AES-GCM): non cifrati ma legati al risultato, da ripassare uguali a [open].
   * @throws VaultException.UserLocked prima del primo sblocco dopo l'accensione: nessuna chiave creata (R38 · K-08).
   * @throws VaultException se il Keystore non può (vedi [VaultKeystore.aesEncrypt]). Se adesso non sa dire se la chiave
   *   c'è, o se c'era e un attimo dopo no, [VaultException.Unavailable]: nessuna chiave nuova al posto di quella (R39.5 · E-315).
   */
  fun seal(plain: ByteArray, associated: ByteArray = ByteArray(0)): ByteArray {
    requireUserUnlocked()
    synchronized(this) {
      if (!keystore.contains(alias)) keystore.createSecretKey(alias, spec)
    }
    return try {
      sealNow(plain, associated)
    } catch (lost: VaultException.Invalidated) {
      if (spec.auth != VaultKeyAuth.None) throw lost
      synchronized(this) { sealAgain(plain, associated) }
    }
  }

  private fun sealAgain(plain: ByteArray, associated: ByteArray): ByteArray {
    requireStillThere()
    try {
      return sealNow(plain, associated) // un altro filo può averla già rifatta
    } catch (_: VaultException.Invalidated) {
      requireStillThere()
    }
    keystore.delete(alias)
    keystore.createSecretKey(alias, spec)
    return sealNow(plain, associated)
  }

  /**
   * Si rifà solo una chiave che è lì e non vale più. Una che un attimo fa c'era e adesso «manca» è una contraddizione, non una
   * perdita: fino ad Android 11 il servizio delle chiavi risponde così anche per un errore del suo disco.
   */
  private fun requireStillThere() {
    if (!keystore.contains(alias)) throw VaultException.Unavailable(VaultUnavailability.KeystoreError)
  }

  private fun sealNow(plain: ByteArray, associated: ByteArray): ByteArray {
    val op = keystore.aesEncrypt(alias)
    op.associate(associated)
    val body = op.finish(plain)
    return op.iv + body
  }

  /**
   * Decifra quello che [seal] ha cifrato.
   *
   * @throws VaultException.Corrupt se il dato non torna (toccato, troncato, altra chiave).
   * @throws VaultException.Invalidated se la chiave non c'è più o non vale più, di sicuro.
   * @throws VaultException.Unavailable se il Keystore adesso non risponde: il dato e la chiave possono essere buoni, si
   *   riprova e non si butta niente (R39.5 · E-315). Sul filo principale esce anche la prima volta che una chiave sembra
   *   rovinata: per esserne certi serve un secondo, e lì non si aspetta ([AndroidVaultKeystore]).
   * @throws VaultException.UserLocked prima del primo sblocco dopo l'accensione (R38 · K-08): una chiave che a quell'ora
   *   non risponde non diventa «persa».
   */
  fun open(sealed: ByteArray, associated: ByteArray = ByteArray(0)): ByteArray {
    if (sealed.size < VaultCrypto.NonceBytes + VaultCrypto.TagBytes) throw VaultException.Corrupt("dato troppo corto")
    requireUserUnlocked()
    val op = keystore.aesDecrypt(alias, sealed.copyOfRange(0, VaultCrypto.NonceBytes))
    op.associate(associated)
    return op.finish(sealed.copyOfRange(VaultCrypto.NonceBytes, sealed.size))
  }

  private fun requireUserUnlocked() {
    if (!keystore.isUserUnlocked()) throw VaultException.UserLocked()
  }

  /**
   * Toglie la chiave dal Keystore: quello che ha cifrato non si riapre più.
   *
   * @throws VaultException.UserLocked prima del primo sblocco dopo l'accensione (R38 · K-08), come `reset` della
   *   cassaforte: niente si toglie prima che i dati che apre si possano vedere.
   * @throws VaultException.Unavailable se dopo la chiave c'è ancora, o non si sa (R39.5 · E-315): si riprova.
   */
  fun delete() {
    requireUserUnlocked()
    keystore.delete(alias)
  }

  companion object {
    /**
     * La chiave [alias] nel Keystore di Android. [context] serve a leggere il blocco schermo e, dalla R38 (K-08), a non
     * usare la chiave prima del primo sblocco dopo l'accensione; può mancare, e allora nessuno dei due.
     */
    fun android(alias: String, context: Context? = null, spec: VaultKeySpec = VaultKeySpec()): FluidKeystoreKey =
      FluidKeystoreKey(alias, AndroidVaultKeystore(context), spec)
  }
}
