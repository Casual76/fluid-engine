package dev.antigravity.fluidengine.account.host.server

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import androidx.annotation.RequiresApi
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyKind
import dev.antigravity.fluidengine.account.host.custody.KeyClass
import dev.antigravity.fluidengine.account.host.custody.KeyClassPolicy
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * La chiave del dispositivo (`b\architettura.md` § 3.2; `b\api.md` § 3.3): EC P-256, solo per firmare la prova del
 * rinnovo, non esportabile. Senza di lei il token di rinnovo, anche rubato da una copia, non rinnova niente.
 * Con la raccomandazione A di Q7 è in classe «consegna»: il rinnovo funziona anche col telefono in tasca.
 */
interface DeviceKey {
  /** La pubblica come JWK (`{ kty: "EC", crv: "P-256", x, y }`), da mandare all'accesso nel campo `device.deviceKey`. */
  val publicJwk: JsonObject

  /** Firma [data] con ES256; la firma è `r || s`, 64 byte, come vuole JWS (RFC 7518 § 3.4). */
  fun sign(data: ByteArray): ByteArray

  /** Cancella la chiave (uscita). */
  fun destroy()

  companion object {
    /** La JWK di una pubblica P-256. */
    fun jwkOf(key: ECPublicKey): JsonObject = buildJsonObject {
      put("kty", "EC")
      put("crv", "P-256")
      put("x", PampaBase64.encode(unsigned(key.w.affineX, 32)))
      put("y", PampaBase64.encode(unsigned(key.w.affineY, 32)))
    }

    /** Da una firma DER di `SHA256withECDSA` a `r || s` di 64 byte. */
    fun derToJose(der: ByteArray): ByteArray {
      require(der.size >= 8 && der[0] == 0x30.toByte()) { "firma DER non valida" }
      var i = if (der[1].toInt() and 0x80 != 0) 2 + (der[1].toInt() and 0x7f) else 2
      fun readInt(): BigInteger {
        require(der[i] == 0x02.toByte()) { "firma DER non valida" }
        val len = der[i + 1].toInt() and 0xff
        val v = BigInteger(1, der.copyOfRange(i + 2, i + 2 + len))
        i += 2 + len
        return v
      }
      val r = readInt()
      val s = readInt()
      return unsigned(r, 32) + unsigned(s, 32)
    }

    private fun unsigned(v: BigInteger, size: Int): ByteArray {
      val raw = v.toByteArray()
      return when {
        raw.size == size -> raw
        raw.size > size -> raw.copyOfRange(raw.size - size, raw.size)
        else -> ByteArray(size - raw.size) + raw
      }
    }
  }
}

/**
 * La chiave del dispositivo nel Keystore di Android: P-256, `SHA256withECDSA`, StrongBox se c'è e se chiesto, e il
 * vincolo «solo a telefono sbloccato» se la classe di [CustodyKeyKind.DEVICE_KEY] è madre (Q7 C) e da Android 15.
 * Nessuna richiesta d'impronta: il rinnovo gira anche in sottofondo (architettura § 3.2).
 */
class AndroidKeystoreDeviceKey(
  private val context: Context,
  private val alias: String = "dev.pampa.account.device",
  private val strongBox: Boolean = false,
  private val choice: KeyClassPolicy.Choice = KeyClassPolicy.CHOICE,
  private val attestationChallenge: ByteArray? = null,
) : DeviceKey {
  private val keyStore: KeyStore by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

  /** La chiave è finita davvero in StrongBox? Per la prova sul tablet. */
  var strongBoxBacked: Boolean = false
    private set

  /**
   * Cerca la chiave, o la crea. R2 · Sotto un lucchetto, come `KeystoreCustodyVault.seal`: due fili insieme (la
   * pagina d'accesso che chiede [publicJwk] e un rinnovo che chiede [sign]) farebbero nascere due chiavi con lo stesso
   * alias, e il Keystore terrebbe la seconda mentre il server registra la prima. E dopo averla creata la si **rilegge**
   * dal Keystore: si usa sempre quella che c'è davvero, mai quella appena tenuta in mano.
   *
   * R40 · E-215 · Rigenera la coppia di chiavi **solo** quando la chiave è davvero assente (`entry == null`) oppure
   * invalidata in modo irreversibile ([isIrreversiblyLost]: `KeyPermanentlyInvalidatedException`, o su Android 13+
   * `android.security.KeyStoreException` non transitoria con `ERROR_KEY_CORRUPTED` / `ERROR_KEY_DOES_NOT_EXIST`).
   * Tutti gli errori transitori del Keystore (`KeyStoreException` / `ProviderException` generiche,
   * `UnrecoverableKeyException` senza causa irreversibile, dispositivo bloccato) si propagano senza rigenerare né
   * sovrascrivere la chiave esistente, così `pampa-device-proof` resta valida anche sulle ripetizioni entro 24h di
   * `/v1/recovery/redeem`.
   */
  private fun keyPairWithGeneration(): Pair<Pair<PrivateKey, ECPublicKey>, Long> = synchronized(lock) {
    val pair = stored(regenerateIfInvalidated = true) ?: generateAndReload()
    pair to destroyGeneration
  }

  private fun generateAndReload(): Pair<PrivateKey, ECPublicKey> {
    generate(strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE))
    return stored(regenerateIfInvalidated = false)
      ?: throw IllegalStateException("la chiave del dispositivo non si rilegge dal Keystore")
  }

  private fun stored(regenerateIfInvalidated: Boolean): Pair<PrivateKey, ECPublicKey>? {
    val entry = try {
      keyStore.getEntry(alias, null)
    } catch (e: Exception) {
      if (regenerateIfInvalidated && isIrreversiblyLost(e, allowMissing = true)) {
        // R40 · E-215 · Chiave invalidata in modo irreversibile dal Keystore: la rimuoviamo e restituiamo null per
        // rigenerarla. Gli errori transitori non arrivano qui e vengono propagati intatti al chiamante.
        runCatching { keyStore.deleteEntry(alias) }
        return null
      }
      throw e
    } ?: return null
    val privateEntry = entry as? KeyStore.PrivateKeyEntry
      ?: throw KeyStoreException("voce del Keystore non compatibile per $alias: ${entry.javaClass.simpleName}")
    val publicKey = privateEntry.certificate?.publicKey as? ECPublicKey
      ?: throw KeyStoreException("chiave pubblica non EC P-256 nel Keystore per $alias")
    return privateEntry.privateKey to publicKey
  }

  /**
   * R40 · E-215 · Riconosce le sole condizioni chiaramente irreversibili che autorizzano la rigenerazione:
   * - [KeyPermanentlyInvalidatedException] (diretta o nella catena delle cause, es. dentro `UnrecoverableKeyException`);
   * - da Android 13 (API 33, isolata in [Api33] per evitare soft verification failure di ART su API 26–32),
   *   `android.security.KeyStoreException` non transitoria con codice `ERROR_KEY_CORRUPTED`, oppure
   *   `ERROR_KEY_DOES_NOT_EXIST` solo in lettura ([allowMissing] vero; escluso in [sign] per non rigenerare in corsa
   *   contro un [destroy] concorrente).
   * Qualunque altro errore del Keystore è trattato come transitorio e propagato senza toccare la chiave esistente.
   */
  private fun isIrreversiblyLost(e: Throwable, allowMissing: Boolean): Boolean =
    generateSequence(e) { it.cause.takeIf { c -> c !== it } }.any { cause ->
      cause is KeyPermanentlyInvalidatedException ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          (Api33.isKeyCorrupted(cause) || (allowMissing && Api33.isKeyMissing(cause))))
    }

  private val lock = Any()
  private var destroyGeneration: Long = 0L

  private fun generate(useStrongBox: Boolean): KeyPair {
    strongBoxBacked = false
    val builder = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
      .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
      .setDigests(KeyProperties.DIGEST_SHA256)
    if (KeyClassPolicy.classOf(CustodyKeyKind.DEVICE_KEY, choice) == KeyClass.MOTHER && Build.VERSION.SDK_INT >= 35) builder.setUnlockedDeviceRequired(true)
    attestationChallenge?.let(builder::setAttestationChallenge)
    if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      try {
        builder.setIsStrongBoxBacked(true)
        return KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
          initialize(builder.build())
          generateKeyPair()
        }.also { strongBoxBacked = true }
      } catch (_: StrongBoxUnavailableException) {
        builder.setIsStrongBoxBacked(false)
      }
    }
    return KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
      initialize(builder.build())
      generateKeyPair()
    }
  }

  override val publicJwk: JsonObject get() = DeviceKey.jwkOf(keyPairWithGeneration().first.second)

  override fun sign(data: ByteArray): ByteArray {
    val (pair, gen) = keyPairWithGeneration()
    return try {
      signWith(pair.first, data)
    } catch (e: Exception) {
      if (!isIrreversiblyLost(e, allowMissing = false)) throw e
      // R40 · E-215 · Su Android Keystore2 (API 33+) `KeyPermanentlyInvalidatedException` o `ERROR_KEY_CORRUPTED`
      // (in `InvalidKeyException` / `SignatureException`) possono emergere solo a `Signature.initSign()` o
      // `Signature.sign()` dopo una `getEntry()` riuscita: eliminiamo e rigeneriamo una sola volta sotto lucchetto.
      // Escludiamo `ERROR_KEY_DOES_NOT_EXIST` e controlliamo `destroyGeneration` per non ricreare la chiave in corsa
      // contro un `destroy()` concorrente; se un altro filo l'ha già rigenerata riusiamo la nuova coppia.
      val fresh = synchronized(lock) {
        if (destroyGeneration != gen) throw e
        val current = stored(regenerateIfInvalidated = true)
        if (current == null || DeviceKey.jwkOf(current.second) == DeviceKey.jwkOf(pair.second)) {
          runCatching { keyStore.deleteEntry(alias) }
          generateAndReload()
        } else {
          current
        }
      }
      signWith(fresh.first, data)
    }
  }

  private fun signWith(privateKey: PrivateKey, data: ByteArray): ByteArray {
    val signer = Signature.getInstance("SHA256withECDSA")
    signer.initSign(privateKey)
    signer.update(data)
    return DeviceKey.derToJose(signer.sign())
  }

  override fun destroy() {
    synchronized(lock) {
      destroyGeneration++
      runCatching { keyStore.deleteEntry(alias) }
    }
  }

  @RequiresApi(Build.VERSION_CODES.TIRAMISU)
  private object Api33 {
    fun isKeyCorrupted(cause: Throwable): Boolean =
      cause is android.security.KeyStoreException &&
        !cause.isTransientFailure &&
        cause.numericErrorCode == android.security.KeyStoreException.ERROR_KEY_CORRUPTED

    fun isKeyMissing(cause: Throwable): Boolean =
      cause is android.security.KeyStoreException &&
        !cause.isTransientFailure &&
        cause.numericErrorCode == android.security.KeyStoreException.ERROR_KEY_DOES_NOT_EXIST
  }
}

/**
 * La prova del dispositivo per il rinnovo (`b\api.md` § 3.3), un JWS compatto ES256:
 * `{ typ: "pampa-proof+jwt", alg: "ES256" }` · `{ htm, htu, iat, jti, rth }`, con `rth = base64url(SHA-256(token di
 * rinnovo))`. Il token di rinnovo non entra mai nella prova: solo il suo hash. `iat` è l'ora del server (± 5 minuti).
 */
object DeviceProof {
  fun create(key: DeviceKey, method: String, url: String, refreshToken: String, serverNowMillis: Long): String {
    val header = """{"typ":"pampa-proof+jwt","alg":"ES256"}"""
    val payload = buildJsonObject {
      put("htm", method)
      put("htu", url)
      put("iat", serverNowMillis / 1000)
      put("jti", PampaBase64.encode(PampaCrypto.random(16)))
      put("rth", PampaBase64.encode(PampaCrypto.sha256(refreshToken.toByteArray())))
    }.toString()
    val input = PampaBase64.encode(header.toByteArray()) + "." + PampaBase64.encode(payload.toByteArray())
    return input + "." + PampaBase64.encode(key.sign(input.toByteArray()))
  }
}
