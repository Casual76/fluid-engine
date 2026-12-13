package dev.antigravity.fluidengine.account.sync

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.antigravity.fluidengine.account.AppKeyResult
import dev.antigravity.fluidengine.account.KeyPurpose
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.account.TokenResult
import dev.antigravity.fluidengine.account.BackupInfo
import dev.antigravity.fluidengine.account.backup.BackupPackage
import dev.antigravity.fluidengine.account.backup.PampaBackupFormat
import dev.antigravity.fluidengine.account.backup.PampaBackupSource
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** F10.9 · E-146 · Com'e' andato [PampaBackupJob.backUp]: gli esiti di `StoreBackupJob.Outcome`, piu' l'attesa e lo Store. */
sealed interface PampaBackupOutcome {
  /** Caricato come backup numero [n], di [bytes] byte cifrati. */
  data class Uploaded(val n: Long, val bytes: Int) : PampaBackupOutcome
  /** Uguale all'ultimo caricato per questo account e questa epoca: non parte. */
  data object Unchanged : PampaBackupOutcome
  /** La cifratura dell'account non e' partita: niente backup (R1). */
  data object NoE2e : PampaBackupOutcome
  /** Le chiavi sono chiuse (telefono non sbloccato dall'accensione, o serve una porta): si riprova dopo. */
  data object Locked : PampaBackupOutcome
  data object SignedOut : PampaBackupOutcome
  data object NoStore : PampaBackupOutcome
  data object Offline : PampaBackupOutcome
  /** Il server ha detto di aspettare (`429`): [afterMillis]. */
  data class RetryLater(val afterMillis: Long) : PampaBackupOutcome
  /** Il server o lo Store hanno detto no: [code] (`backup_order`, `quota_exceeded`, `too_large`, `not_allowed`…). */
  data class Failed(val code: String) : PampaBackupOutcome
}

/** F10.9 · E-146 · Com'e' andato [PampaBackupJob.restore]. */
sealed interface PampaRestoreOutcome {
  /** Rimesso il backup [n] (lo [schema] dell'app, scritto a [createdAt]): l'app l'ha avuto con `PampaBackupSource.restore`. */
  data class Restored(val n: Long, val schema: Int, val createdAt: Long) : PampaRestoreOutcome
  data object NotFound : PampaRestoreOutcome
  data object NoE2e : PampaRestoreOutcome
  data object Locked : PampaRestoreOutcome
  data object SignedOut : PampaRestoreOutcome
  data object NoStore : PampaRestoreOutcome
  data object Offline : PampaRestoreOutcome
  data class RetryLater(val afterMillis: Long) : PampaRestoreOutcome
  /** Non si apre (un altro account, un'altra app, un numero scambiato) o il server ha detto no: [code]. */
  data class Failed(val code: String) : PampaRestoreOutcome
}

/**
 * F10.9 · E-146 · Il backup di un'app (`b\chiavi.md` § 7): la lista dell'app ([PampaBackupSource]) chiusa con
 * [dev.antigravity.fluidengine.account.backup.PampaBackupFormat] sotto `K_bak(app, epoca)` dello Store, caricata sul
 * server col token `sync.backup`.
 *
 * - **Solo se e' cambiato qualcosa**: l'impronta del contenuto vale per un account e un'epoca (come lo Store, R2); un
 *   altro account o una rotazione delle chiavi caricano di nuovo.
 * - Il numero e' il successivo dell'ultimo backup di quest'app (`GET /v1/backups`), `PUT /v1/backups/{n}` con l'epoca
 *   nell'intestazione `pampa-backup-epoch`. Un `409 backup_order` (un altro dispositivo e' passato prima) rilegge
 *   l'elenco e riprova una volta.
 * - `429` e' [PampaBackupOutcome.RetryLater]; senza rete e coi `5xx` [PampaBackupOutcome.Offline].
 *
 * [restore] rimette il backup `n` scelto dalla persona («Ripristinare i dati di ieri?»), mai da solo sopra dati esistenti.
 */
class PampaBackupJob(
  private val packageName: String,
  private val appVersion: String,
  private val tokenSource: suspend () -> TokenResult,
  private val keySource: suspend () -> AppKeyResult,
  private val server: PampaServerCalls,
  private val stateDir: File,
  private val now: () -> Long = System::currentTimeMillis,
) {
  private val fingerprintFile get() = File(stateDir, "backup-impronta")

  /** Fa il backup di [source] se e' cambiato. */
  suspend fun backUp(source: PampaBackupSource): PampaBackupOutcome {
    val keys = when (val k = keySource()) {
      is AppKeyResult.Ok -> k
      AppKeyResult.NoE2e -> return PampaBackupOutcome.NoE2e
      AppKeyResult.Locked, AppKeyResult.NeedsDoor -> return PampaBackupOutcome.Locked
      AppKeyResult.SignedOut -> return PampaBackupOutcome.SignedOut
      AppKeyResult.NoStore -> return PampaBackupOutcome.NoStore
      AppKeyResult.NotAllowed -> return PampaBackupOutcome.Failed("not_allowed")
    }
    // R36 · FW-12 · R-06 · L'account e' quello delle chiavi: senza, non si sa per chi e' il backup.
    val account = keys.accountId ?: return PampaBackupOutcome.Failed(ACCOUNT_UNKNOWN)
    val pkg = BackupPackage(packageName, appVersion, source.schema, now(), source.collect())
    // R2 · L'impronta vale per un account e un'epoca: un altro account, o una chiave nuova, rifanno il backup. R-11 ·
    // Prima dell'impronta niente token: un giorno senza cambiamenti non chiede allo Store altro che le chiavi.
    val fingerprint = "$account|${keys.current}|" + PampaBase64.encode(PampaBackupFormat.fingerprint(pkg))
    if (fingerprintFile.exists() && runCatching { fingerprintFile.readText() }.getOrNull() == fingerprint) return PampaBackupOutcome.Unchanged
    val token = when (val t = tokenFor(account)) {
      is TokenLookup.Ok -> t.token
      is TokenLookup.Mismatch -> return PampaBackupOutcome.Failed(t.code)
      is TokenLookup.StoreFailure -> return tokenFailure(t.result).backup
    }
    return try {
      var attempt = 0
      while (true) {
        val n = (list(token.token).maxOfOrNull { it.n } ?: 0L) + 1
        val blob = try {
          PampaBackupFormat.seal(pkg, keys.currentKey, keys.current, account, n)
        } catch (_: IllegalArgumentException) {
          return PampaBackupOutcome.Failed("too_large")
        }
        try {
          server.upload("PUT", "/v1/backups/$n", blob, token.token, mapOf(PampaHeaders.BACKUP_EPOCH to keys.current.toString()))
        } catch (e: Exception) {
          // Un altro dispositivo ha caricato prima: si rilegge l'elenco e si riprova una volta.
          if (isBackupOrder(e) && attempt++ == 0) continue
          throw e
        }
        stateDir.mkdirs()
        fingerprintFile.writeText(fingerprint)
        return PampaBackupOutcome.Uploaded(n, blob.size)
      }
      @Suppress("UNREACHABLE_CODE")
      PampaBackupOutcome.Unchanged
    } catch (e: IOException) {
      PampaBackupOutcome.Offline
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      val error = e as? PampaServerError ?: throw e
      serverFailure(error).backup
    }
  }

  /** Rimette il backup [n] con [source]. */
  suspend fun restore(n: Long, source: PampaBackupSource): PampaRestoreOutcome {
    var keys = when (val k = keySource()) {
      is AppKeyResult.Ok -> k
      AppKeyResult.NoE2e -> return PampaRestoreOutcome.NoE2e
      AppKeyResult.Locked, AppKeyResult.NeedsDoor -> return PampaRestoreOutcome.Locked
      AppKeyResult.SignedOut -> return PampaRestoreOutcome.SignedOut
      AppKeyResult.NoStore -> return PampaRestoreOutcome.NoStore
      AppKeyResult.NotAllowed -> return PampaRestoreOutcome.Failed("not_allowed")
    }
    val account = keys.accountId ?: return PampaRestoreOutcome.Failed(ACCOUNT_UNKNOWN)
    val token = when (val t = tokenFor(account)) {
      is TokenLookup.Ok -> t.token
      is TokenLookup.Mismatch -> return PampaRestoreOutcome.Failed(t.code)
      is TokenLookup.StoreFailure -> return tokenFailure(t.result).restore
    }
    val blob = try {
      server.download("/v1/backups/$n", token.token)
    } catch (e: IOException) {
      return PampaRestoreOutcome.Offline
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      val error = e as? PampaServerError ?: throw e
      return if (error.code == "not_found" || error.status == 404) PampaRestoreOutcome.NotFound else serverFailure(error).restore
    }
    val pkg = try {
      // Un backup di un'epoca che non ho ancora (un altro dispositivo ha ruotato): le chiavi si richiedono una volta.
      if (runCatching { PampaBackupFormat.epochOf(blob) }.getOrNull()?.let { it !in keys.keys } == true) {
        (keySource() as? AppKeyResult.Ok)?.takeIf { it.accountId == account }?.let { keys = it }
      }
      PampaBackupFormat.open(blob, { keys.keys[it] }, account, packageName, n)
    } catch (_: PampaCryptoException) {
      return PampaRestoreOutcome.Failed("unreadable")
    }
    source.restore(pkg)
    return PampaRestoreOutcome.Restored(n, pkg.schema, pkg.createdAt)
  }

  private sealed interface TokenLookup {
    data class Ok(val token: TokenResult.Ok) : TokenLookup
    data class StoreFailure(val result: TokenResult) : TokenLookup
    data class Mismatch(val code: String) : TokenLookup
  }

  /**
   * Il token `sync.backup` per [account] (FW-12, R-06): un token senza account si richiede una volta; uno di un altro
   * account e' `account_changed`, uno ancora senza e' `account_unknown`. Gli errori dello Store tornano come sono.
   */
  private suspend fun tokenFor(account: String): TokenLookup {
    repeat(2) {
      val t = tokenSource()
      if (t !is TokenResult.Ok) return TokenLookup.StoreFailure(t)
      if (t.accountId == account) return TokenLookup.Ok(t)
      if (t.accountId != null) return TokenLookup.Mismatch(ACCOUNT_CHANGED)
    }
    return TokenLookup.Mismatch(ACCOUNT_UNKNOWN)
  }

  /**
   * R-09 · Un altro dispositivo ha caricato prima col numero che volevo: il server risponde `409 conflict` con
   * `reason: "backup_order"` (`src/routes/backups.ts`). Si accetta anche il codice a se', come lo diceva la R4.
   */
  private fun isBackupOrder(e: Exception): Boolean {
    val error = e as? PampaServerError ?: return false
    return (error.code == "conflict" && error.reason == BACKUP_ORDER) || error.code == BACKUP_ORDER
  }

  /** `GET /v1/backups`: i backup di quest'app. Una voce di forma strana si salta. */
  private suspend fun list(token: String): List<BackupInfo> {
    val r = server.call("GET", "/v1/backups", null, token, emptyMap())
    return (r["backups"] as? JsonArray)?.mapNotNull {
      val o = it as? JsonObject ?: return@mapNotNull null
      val pkg = (o["package"] as? JsonPrimitive)?.takeIf { p -> p.isString }?.content
      if (pkg != null && pkg != packageName) return@mapNotNull null
      BackupInfo(
        n = (o["n"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null,
        createdAt = (o["createdAt"] as? JsonPrimitive)?.longOrNull ?: 0,
        size = (o["size"] as? JsonPrimitive)?.longOrNull ?: 0,
        epoch = (o["epoch"] as? JsonPrimitive)?.intOrNull ?: 0,
      )
    }.orEmpty()
  }

  private companion object {
    const val BACKUP_ORDER = "backup_order"
    const val ACCOUNT_UNKNOWN = "account_unknown"
    const val ACCOUNT_CHANGED = "account_changed"
  }

  /** Un esito che vale per il backup e per il ripristino. */
  private class Both(val backup: PampaBackupOutcome, val restore: PampaRestoreOutcome)

  private fun tokenFailure(t: TokenResult): Both = when (t) {
    TokenResult.SignedOut -> Both(PampaBackupOutcome.SignedOut, PampaRestoreOutcome.SignedOut)
    TokenResult.Offline -> Both(PampaBackupOutcome.Offline, PampaRestoreOutcome.Offline)
    is TokenResult.Unavailable ->
      if (t.reason == "no_store") Both(PampaBackupOutcome.NoStore, PampaRestoreOutcome.NoStore)
      else Both(PampaBackupOutcome.RetryLater(60_000), PampaRestoreOutcome.RetryLater(60_000))
    TokenResult.NotAllowed -> Both(PampaBackupOutcome.Failed("not_allowed"), PampaRestoreOutcome.Failed("not_allowed"))
    TokenResult.Disconnected -> Both(PampaBackupOutcome.Failed("app_disconnected"), PampaRestoreOutcome.Failed("app_disconnected"))
    is TokenResult.Ok -> error("non e' un errore")
  }

  private fun serverFailure(e: PampaServerError): Both = when {
    e.status == 429 -> ((e.retryAfterSeconds ?: 60) * 1000).let { Both(PampaBackupOutcome.RetryLater(it), PampaRestoreOutcome.RetryLater(it)) }
    e.code == "quota_exceeded" -> Both(PampaBackupOutcome.Failed(e.code), PampaRestoreOutcome.Failed(e.code))
    e.code == "conflict" && e.reason == BACKUP_ORDER -> Both(PampaBackupOutcome.Failed(BACKUP_ORDER), PampaRestoreOutcome.Failed(BACKUP_ORDER))
    e.code == "unavailable" || e.status >= 500 -> Both(PampaBackupOutcome.Offline, PampaRestoreOutcome.Offline)
    else -> Both(PampaBackupOutcome.Failed(e.code), PampaRestoreOutcome.Failed(e.code))
  }
}

/**
 * F10.9 · E-146 · Il backup dell'app con l'account dello Store: [backUp] e [restore] col cliente di [PampaAccount], e il
 * lavoro di ogni giorno ([schedule]) per l'`Application` che implementa [PampaBackupHost].
 */
object PampaBackups {
  /** Il nome del lavoro di ogni giorno. */
  const val WORK_NAME = "pampa-app-backup"

  /** Il lavoro dell'app, col cliente di [PampaAccount] e il server di serie. Lo stato sta in `noBackupFilesDir`. */
  fun job(context: Context, server: PampaServerCalls = PampaServerClient()): PampaBackupJob {
    val app = context.applicationContext
    val client = PampaAccount.client(app)
    return PampaBackupJob(
      packageName = app.packageName,
      appVersion = versionOf(app),
      tokenSource = { client.token(PampaAppSync.AUDIENCE, setOf(PampaAppSync.SCOPE_BACKUP)) },
      keySource = { client.appKey(KeyPurpose.BACKUP) },
      server = server,
      stateDir = File(app.noBackupFilesDir, "pampa-backup"),
    )
  }

  suspend fun backUp(context: Context, source: PampaBackupSource): PampaBackupOutcome = job(context).backUp(source)

  suspend fun restore(context: Context, n: Long, source: PampaBackupSource): PampaRestoreOutcome = job(context).restore(n, source)

  /** Il backup una volta al giorno, con la rete, un lavoro solo. Si chiama dopo l'ingresso (Q-36: acceso di serie). */
  fun schedule(context: Context) {
    val request = PeriodicWorkRequestBuilder<PampaBackupWorker>(1, TimeUnit.DAYS)
      .setConstraints(constraints)
      .build()
    WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
  }

  /** All'uscita dall'account, o se la persona spegne il backup. */
  fun cancel(context: Context) {
    WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
    WorkManager.getInstance(context.applicationContext).cancelUniqueWork(RETRY_NAME)
  }

  /** Il nome del lavoro unico che riprova dopo l'attesa chiesta dal server (R-11). */
  const val RETRY_NAME = "pampa-app-backup-retry"

  /** R-11 · Un giro solo, dopo [afterMillis] (il `retryAfter` di un `429`), con la rete. */
  fun retryAfter(context: Context, afterMillis: Long) {
    val request = OneTimeWorkRequestBuilder<PampaBackupWorker>()
      .setInitialDelay(afterMillis.coerceAtLeast(0), TimeUnit.MILLISECONDS)
      .setConstraints(constraints)
      .build()
    WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(RETRY_NAME, ExistingWorkPolicy.REPLACE, request)
  }

  /** La rete, e la batteria non scarica: un backup fino a 5 MB al giorno puo' aspettare. */
  private val constraints: Constraints
    get() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()

  @Suppress("DEPRECATION")
  private fun versionOf(context: Context): String = runCatching {
    val info = if (Build.VERSION.SDK_INT >= 33) {
      context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
    } else {
      context.packageManager.getPackageInfo(context.packageName, 0)
    }
    info.versionName
  }.getOrNull() ?: ""
}

/** F10.9 · E-146 · L'`Application` che vuole il backup di ogni giorno da la sua lista qui. */
interface PampaBackupHost {
  /** La lista dell'app, o `null` se il backup e' spento. */
  fun pampaBackupSource(): PampaBackupSource?
}

/**
 * F10.9 · E-146 · Il lavoro di WorkManager: [PampaBackups.backUp] una volta al giorno (R-11):
 * - `Offline` riprova col backoff di WorkManager (la rete e' gia' un vincolo);
 * - `RetryLater` (il `429` col suo `retryAfter`) non ribussa prima: un lavoro unico parte dopo l'attesa chiesta dal server;
 * - `Locked` (telefono non sbloccato, o chiavi non ancora ricavate dallo Store, R-07) non riprova a vuoto tutto il giorno:
 *   aspetta il giro dopo, o l'app chiama [PampaBackups.backUp] all'avviso `keys` dello Store;
 * - `Failed` si ferma; il resto e' a posto.
 */
class PampaBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val source = (applicationContext as? PampaBackupHost)?.pampaBackupSource() ?: return Result.success()
    return when (val next = nextOf(PampaBackups.backUp(applicationContext, source))) {
      Next.Done -> Result.success()
      Next.Retry -> Result.retry()
      Next.Stop -> Result.failure()
      is Next.After -> {
        PampaBackups.retryAfter(applicationContext, next.millis)
        Result.success()
      }
    }
  }

  /** Cosa fa il lavoro dopo un esito. */
  internal sealed interface Next {
    data object Done : Next
    data object Retry : Next
    data object Stop : Next
    data class After(val millis: Long) : Next
  }

  internal companion object {
    fun nextOf(outcome: PampaBackupOutcome): Next = when (outcome) {
      is PampaBackupOutcome.Uploaded, PampaBackupOutcome.Unchanged, PampaBackupOutcome.NoE2e,
      PampaBackupOutcome.SignedOut, PampaBackupOutcome.NoStore, PampaBackupOutcome.Locked -> Next.Done
      PampaBackupOutcome.Offline -> Next.Retry
      is PampaBackupOutcome.RetryLater -> Next.After(outcome.afterMillis)
      is PampaBackupOutcome.Failed -> Next.Stop
    }
  }
}
