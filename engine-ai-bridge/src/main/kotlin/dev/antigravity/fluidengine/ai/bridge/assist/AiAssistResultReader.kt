package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.Context
import android.net.Uri
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProtocol.long
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProtocol.str
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * R38 · P-31a · Un risultato di PampAI visto dall'app: il riferimento che arriva sul filo ([of]) dentro l'evento della
 * capacita' (la modifica, le immagini, la trascrizione). Si legge con [AiAssistResultReader]. Niente indirizzo ne' gettone
 * nei registri ([toString]).
 *
 * @param expiresInMillis quanto resta, dal momento in cui PampAI l'ha mandato.
 */
data class AiAssistResultRef(
  val id: String,
  val uri: String,
  val kind: String,
  val mime: String,
  val bytes: Long,
  val sha256: String,
  val expiresInMillis: Long,
) {
  override fun toString(): String = "AiAssistResultRef(kind=$kind, mime=$mime, bytes=$bytes)"

  companion object {
    private val Sha256 = Regex("[0-9a-f]{64}")

    /**
     * Il riferimento letto dal filo, tollerante e prudente: null se manca un campo, se il gettone non ha la sua forma, se
     * l'indirizzo non e' `content://<qualcosa>.ai.result/r/<gettone>` col gettone di [id], se l'impronta non e' uno SHA-256.
     * Chi legge controlla poi che l'autorita' sia quella della PampAI trovata ([AiAssistResultReader]).
     */
    fun of(json: JsonObject?): AiAssistResultRef? {
      json ?: return null
      val id = json["id"].str()?.takeIf { it.matches(AiAssistResult.TokenShape) } ?: return null
      val uri = json["uri"].str()?.takeIf { it.length <= AiAssistProtocol.MaxUriChars } ?: return null
      if (!uri.startsWith("content://") || !uri.endsWith("${AiAssistResults.AUTHORITY_SUFFIX}${AiAssistResult.PathPrefix}$id")) return null
      val sha = json["sha256"].str()?.lowercase()?.takeIf { it.matches(Sha256) } ?: return null
      return AiAssistResultRef(
        id = id,
        uri = uri,
        kind = json["kind"].str()?.takeIf { it in AiAssistResult.Kinds } ?: return null,
        mime = json["mime"].str()?.take(120) ?: return null,
        bytes = json["bytes"].long()?.takeIf { it >= 0 } ?: return null,
        sha256 = sha,
        expiresInMillis = json["expiresInMillis"].long()?.coerceAtLeast(0L) ?: 0L,
      )
    }
  }
}

/**
 * R38 · P-31a · La copia di un risultato, senza Android: legge con un tetto di byte **deciso dall'app** (di serie quello
 * fisso del tipo, [AiAssistResultReader.maxBytesOf], mai il peso che dice PampAI), **ricalcola lo SHA-256** e scrive nel
 * file dell'app **solo se tutto torna** (un temporaneo accanto, poi lo scambio). Peso o impronta diversi: `file_changed`
 * col motivo [AiAssistError.ReasonResult] («Il risultato di Aria è arrivato rovinato»), e niente scritto. Un peso detto
 * oltre il tetto: `too_large`, senza leggere niente.
 */
internal object AiAssistResultCopy {
  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun copyTo(ref: AiAssistResultRef, input: InputStream, target: File, maxBytes: Long = AiAssistResultReader.maxBytesOf(ref.kind)): AiAssistError? =
    copyTo(ref, input, target, maxBytes, beforeOpen = null)

  fun copyTo(
    ref: AiAssistResultRef,
    input: InputStream,
    target: File,
    maxBytes: Long = AiAssistResultReader.maxBytesOf(ref.kind),
    beforeOpen: (() -> Boolean)? = null,
  ): AiAssistError? {
    // Oltre il tetto dell'app: non si legge nemmeno.
    if (ref.bytes > maxBytes) {
      runCatching { input.close() }
      return AiAssistError(AiAssistError.TooLarge, maxBytes = maxBytes)
    }
    val dir = target.absoluteFile.parentFile ?: return AiAssistError(AiAssistError.Failed)
    dir.mkdirs()
    val temp = File(dir, ".${target.name}.${System.nanoTime()}.part")
    val digest = MessageDigest.getInstance("SHA-256")
    var total = 0L
    try {
      val error = input.use { inp ->
        FileOutputStream(temp).use { out ->
          val buffer = ByteArray(64 * 1024)
          var over = false
          while (true) {
            val n = inp.read(buffer)
            if (n < 0) break
            // Un byte oltre il peso detto da PampAI: il file e' cambiato. Si smette subito.
            if (total + n > ref.bytes) { over = true; break }
            out.write(buffer, 0, n)
            digest.update(buffer, 0, n)
            total += n
          }
          out.fd.sync()
          when {
            over -> AiAssistError(AiAssistError.FileChanged, reason = AiAssistError.ReasonResult)
            total != ref.bytes -> AiAssistError(AiAssistError.FileChanged, reason = AiAssistError.ReasonResult)
            digest.digest().joinToString("") { "%02x".format(it) } != ref.sha256 -> AiAssistError(AiAssistError.FileChanged, reason = AiAssistError.ReasonResult)
            else -> null
          }
        }
      }
      if (error != null) return error
      // Durante la lettura l'app può essersi bloccata. La copia precedente resta al suo posto.
      if (!beforeOpen.allowsCopy()) return AiAssistError(AiAssistError.Withdrawn)
      if (!temp.renameTo(target)) {
        target.delete()
        if (!temp.renameTo(target)) return AiAssistError(AiAssistError.Failed)
      }
      return null
    } catch (e: FileNotFoundException) {
      return AiAssistError(AiAssistError.ResultGone)
    } catch (e: IOException) {
      return AiAssistError(AiAssistError.Interrupted)
    } finally {
      temp.delete()
    }
  }
}

private fun (() -> Boolean)?.allowsCopy(): Boolean =
  if (this == null) true else try { invoke() } catch (_: Exception) { false }

/**
 * R38 · P-31a · **Il lettore dei risultati**, nell'app: apre l'indirizzo del provider di PampAI, legge con un tetto di byte,
 * ricalcola l'impronta e copia nel file dell'app ([copyTo]). E' l'accordo del 9/12 con Fluid Keyboard e MyCloud Gallery:
 * leggere una volta, controllare l'impronta, copiare nella propria cache, poi `result_release` ([AiAssistClient.releaseResults],
 * o il rilascio della capacita': `image_edit_release`, `transcribe_release`).
 *
 * Prima di aprire controlla che l'indirizzo sia del provider della PampAI trovata ([hostPackage]: la stessa del cliente,
 * `AiAssistClient.host()`), sia col nome dell'autorita' sia col proprietario dal sistema: un indirizzo d'altri non si apre
 * (`not_authorized`). Gli errori: `result_gone` (scaduto, rilasciato, gia' letto), `not_authorized` (non e' per quest'app),
 * `file_changed` (impronta o peso), `too_large` (oltre il tetto dell'app).
 *
 * ```kotlin
 * val host = pampai.host() ?: return
 * val error = AiAssistResultReader(context, host.packageName).copyTo(ref, File(cacheDir, "aria/modificata.png"))
 * if (error == null) pampai.releaseResults(listOf(ref.id))
 * ```
 */
class AiAssistResultReader(context: Context, private val hostPackage: String) {
  private val app = context.applicationContext ?: context

  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  suspend fun copyTo(ref: AiAssistResultRef, target: File, maxBytes: Long = maxBytesOf(ref.kind)): AiAssistError? =
    copyTo(ref, target, maxBytes, beforeOpen = null)

  /**
   * Copia il risultato [ref] in [target] solo se tutto torna. Restituisce null se la copia riesce, altrimenti l'errore.
   * Il tetto [maxBytes] lo decide l'app. Di serie vale quello fisso del tipo ([maxBytesOf]).
   *
   * R39 · MG-26. Dopo la verifica dell'indirizzo e del proprietario, esegue [beforeOpen] su [Dispatchers.IO] subito
   * prima dell'apertura e di nuovo prima di sostituire [target]. Con `false` o un'eccezione restituisce
   * [AiAssistError.Withdrawn]. Al primo controllo non apre il risultato, al secondo elimina il temporaneo.
   * Di serie [beforeOpen] è null e la copia procede senza questi controlli.
   */
  suspend fun copyTo(
    ref: AiAssistResultRef,
    target: File,
    maxBytes: Long = maxBytesOf(ref.kind),
    beforeOpen: (() -> Boolean)? = null,
  ): AiAssistError? = withContext(Dispatchers.IO) {
    checkUri(hostPackage, ref.uri, ref.id)?.let { return@withContext it }
    val uri = Uri.parse(ref.uri)
    @Suppress("DEPRECATION")
    val owner = runCatching { app.packageManager.resolveContentProvider(uri.authority ?: "", 0)?.packageName }.getOrNull()
    if (owner != hostPackage) return@withContext AiAssistError(AiAssistError.NotAuthorized)
    val input = try {
      val resolver = app.contentResolver
      if (!beforeOpen.allowsCopy()) return@withContext AiAssistError(AiAssistError.Withdrawn)
      resolver.openInputStream(uri) ?: return@withContext AiAssistError(AiAssistError.ResultGone)
    } catch (e: FileNotFoundException) {
      return@withContext AiAssistError(AiAssistError.ResultGone)
    } catch (e: SecurityException) {
      return@withContext AiAssistError(AiAssistError.NotAuthorized)
    }
    AiAssistResultCopy.copyTo(ref, input, target, maxBytes, beforeOpen)
  }

  companion object {
    /** Il tetto di serie di una foto modificata e di un'immagine intera: 20 MiB (l'uscita delle modifiche, Allegato A § 3.3). */
    const val MaxImageBytes: Long = 20L * 1024 * 1024

    /** Il tetto di serie di una miniatura: 2 MiB. */
    const val MaxThumbBytes: Long = 2L * 1024 * 1024

    /** Il tetto di serie del JSON di una trascrizione: 64 MiB (24 ore coi tempi per parola stanno sotto i 20). */
    const val MaxTranscriptBytes: Long = 64L * 1024 * 1024

    /**
     * R38 · P-31a · Il tetto fisso di serie per [kind], deciso dall'app e non dal riferimento che arriva da PampAI: una
     * PampAI rotta (o un riferimento falso) non fa leggere all'app piu' di cosi'. Un tipo sconosciuto: il piu' piccolo.
     */
    fun maxBytesOf(kind: String): Long = when (kind) {
      AiAssistResult.KindEdit, AiAssistResult.KindImage -> MaxImageBytes
      AiAssistResult.KindTranscript -> MaxTranscriptBytes
      else -> MaxThumbBytes
    }

    /**
     * L'indirizzo [uri] e' del provider dei risultati di [hostPackage] (`content://<hostPackage>.ai.result/r/<id>`) e
     * porta il gettone [id]? Null se sì, altrimenti `not_authorized`.
     */
    internal fun checkUri(hostPackage: String, uri: String, id: String): AiAssistError? {
      val expected = "content://$hostPackage${AiAssistResults.AUTHORITY_SUFFIX}${AiAssistResult.PathPrefix}$id"
      return if (uri == expected && id.matches(AiAssistResult.TokenShape)) null else AiAssistError(AiAssistError.NotAuthorized)
    }
  }
}
