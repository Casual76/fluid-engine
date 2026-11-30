package dev.antigravity.fluidengine.vault

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.IOException
import java.nio.channels.ClosedChannelException

/**
 * F8.32 · Il descrittore di un file della cassaforte: `StorageManager.openProxyFileDescriptor` (Android 8, AppFuse), con
 * un callback che legge dal [VaultFileChannel]. Chi lo riceve vede un file normale, ricercabile, di sola lettura; i byte
 * si decifrano in memoria pezzo per pezzo quando li chiede, e niente in chiaro va sul disco.
 *
 * Le letture arrivano su un filo della cassaforte, **uno per descrittore** (un `HandlerThread` che finisce col
 * descrittore): chi legge può stare su qualunque filo, anche il principale, senza bloccarsi da solo, e un video lento non
 * ferma un PDF aperto accanto.
 */
internal object VaultProxyDescriptor {
  fun open(context: Context, channel: VaultFileChannel): ParcelFileDescriptor {
    val storage = context.getSystemService(StorageManager::class.java) ?: throw IOException("StorageManager non disponibile")
    val thread = HandlerThread("fluid-vault-fd").apply { start() }
    return try {
      val callback = VaultProxyCallback(channel, thread)
      storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper))
        .also { callback.attach(it) }
    } catch (t: Throwable) {
      thread.quitSafely()
      throw t
    }
  }
}

/**
 * Il callback del descrittore. Gli errori diventano `errno`, che chi legge vede come un errore di lettura:
 * - la sezione chiusa ([VaultLockedStreamException]): `EACCES`, l'accesso non c'è più;
 * - un pezzo che non torna ([VaultCorruptStreamException]) o il disco: `EIO`;
 * - il canale già chiuso: `EBADF`.
 *
 * **La copia del kernel.** Un file di AppFuse passa dalla cache delle pagine del kernel: le pagine già lette (e quelle
 * lette in anticipo) restano in memoria e si rileggono senza chiedere al callback, anche dopo la revoca (visto
 * sull'emulatore, Android 17). Per buttarle, alla revoca il callback fa una `fstat` sul descrittore che ha dato e risponde
 * con una grandezza diversa: per FUSE un file che cambia grandezza ha la cache da rifare (`fuse_change_attributes`), e da lì
 * ogni lettura torna al callback, che risponde `EACCES`. Serve un descrittore ancora aperto da questo processo: se chi
 * lo riceve lo stacca (`detachFd`) o ne chiude l'originale tenendo un duplicato, le pagine già lette restano leggibili da
 * quel duplicato finché non si chiude.
 */
private class VaultProxyCallback(
  private val channel: VaultFileChannel,
  private val thread: HandlerThread,
) : ProxyFileDescriptorCallback() {
  /** La grandezza vera, letta all'apertura: dopo la revoca se ne dice un'altra, perché il kernel butti le sue pagine. */
  private val size: Long = channel.size()
  @Volatile private var descriptor: ParcelFileDescriptor? = null

  fun attach(pfd: ParcelFileDescriptor) {
    descriptor = pfd
    channel.afterRevoke = { dropKernelPages() }
  }

  override fun onGetSize(): Long = if (channel.isRevoked) size + 1 else errno("onGetSize") { channel.size() }

  override fun onRead(offset: Long, size: Int, data: ByteArray): Int = errno("onRead") {
    // Meno di `size` byte, o zero, è la fine del file.
    channel.readAt(offset, data, 0, size).coerceAtLeast(0)
  }

  override fun onRelease() {
    descriptor = null
    channel.afterRevoke = null
    channel.close()
    thread.quitSafely()
  }

  /**
   * Fa chiedere al kernel la grandezza (che dopo la revoca è cambiata): la risposta arriva su [thread], quindi da lì la
   * `fstat` va su un altro filo, o aspetterebbe sé stessa.
   */
  private fun dropKernelPages() {
    val fd = descriptor?.fileDescriptor?.takeIf { it.valid() } ?: return
    val ask = Runnable {
      try {
        Os.fstat(fd)
      } catch (_: ErrnoException) {
        // Già chiuso da chi l'ha ricevuto: allora anche le pagine non si leggono più da qui.
      }
    }
    if (Looper.myLooper() == thread.looper) Thread(ask, "fluid-vault-fd-revoke").start() else ask.run()
  }

  private inline fun <T> errno(function: String, block: () -> T): T = try {
    block()
  } catch (e: VaultLockedStreamException) {
    throw ErrnoException(function, OsConstants.EACCES, e)
  } catch (e: ClosedChannelException) {
    throw ErrnoException(function, OsConstants.EBADF, e)
  } catch (e: IOException) {
    throw ErrnoException(function, OsConstants.EIO, e)
  }
}
