package dev.antigravity.fluidengine.notify

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Prova che i dati dell'azione arrivano da un PendingIntent creato dall'app, anche dopo un nuovo processo. */
internal class FluidNotifyOpenActions(private val context: Context) {
  private val secret by lazy {
    val file = AtomicFile(File(context.noBackupFilesDir, "fluid_notify_open_key"))
    val saved = try {
      file.readFully().takeIf { it.size == KeySize }
    } catch (_: IOException) {
      null
    }
    saved ?: ByteArray(KeySize).also { key ->
      SecureRandom().nextBytes(key)
      // Con un disco non scrivibile la chiave vale solo nel processo attuale.
      var output: FileOutputStream? = null
      try {
        output = file.startWrite()
        output.write(key)
        file.finishWrite(output)
      } catch (_: IOException) {
        file.failWrite(output)
      }
    }
  }

  fun sign(id: String, key: String): String {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(secret, mac.algorithm))
    val payload = ByteBuffer.allocate(Int.SIZE_BYTES + (id.length + key.length) * Char.SIZE_BYTES)
    payload.putInt(id.length)
    payload.asCharBuffer().put(id).put(key)
    val digest = mac.doFinal(payload.array())
    return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
  }

  fun accepts(id: String, key: String, proof: String): Boolean =
    proof.length == ProofLength && MessageDigest.isEqual(sign(id, key).toByteArray(), proof.toByteArray())

  companion object {
    private const val KeySize = 32
    private const val ProofLength = 43
    const val ExtraProof = "fluid.notify.auth"
  }
}
