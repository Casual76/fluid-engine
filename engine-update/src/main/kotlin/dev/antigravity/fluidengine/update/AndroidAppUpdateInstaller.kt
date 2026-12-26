package dev.antigravity.fluidengine.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import dev.antigravity.fluidengine.foundation.AppUpdateErrorKind
import dev.antigravity.fluidengine.foundation.AppUpdateInstallState
import dev.antigravity.fluidengine.foundation.AvailableAppUpdate
import dev.antigravity.fluidengine.net.EngineHttp
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withContext

/**
 * Installs an update through `PackageInstaller`.
 *
 * The three checks before the commit are not ceremony. An APK that is not this app, or not the
 * version the manifest advertised, is either a mistake in the release or someone else's file — and
 * the failure mode without them is an install prompt for an unrelated package, which is the worst
 * thing a self-updater can do.
 */
class AndroidAppUpdateInstaller(
  private val context: Context,
  private val http: EngineHttp = EngineHttp(),
) : AppUpdateInstaller {

  override fun install(update: AvailableAppUpdate): Flow<AppUpdateInstallState> = channelFlow {
    send(AppUpdateInstallState.Verifying("Preparazione aggiornamento..."))

    // Asked before the download as well as before the commit: finding out after a 30 MB download
    // that the APK cannot be installed is the same outcome with a wasted download in front of it.
    if (!ensureInstallPermission { send(it) }) return@channelFlow

    val apk = runCatching {
      download(update) { state -> trySend(state) }
    }.getOrElse { error ->
      send(AppUpdateInstallState.Error(error.message ?: "Download aggiornamento non riuscito."))
      return@channelFlow
    }

    installFile(
      file = apk,
      expectedVersionName = update.version,
      sha256 = update.sha256,
    ).collect { send(it) }
  }

  /**
   * Downloads [update]'s APK into this app's cache and returns the file, without installing it.
   *
   * The half of [install] an app needs when the APK is not for this device: a phone fetching the
   * build of its watch companion, to hand it over itself. Since 2.10.0.
   */
  suspend fun download(
    update: AvailableAppUpdate,
    onProgress: (AppUpdateInstallState.Downloading) -> Unit = {},
  ): File {
    val target = withContext(Dispatchers.IO) { downloadTarget(update) }
    return http.download(
      url = update.downloadUrl,
      target = target,
      expectedBytes = update.sizeBytes,
    ) { progress, downloaded, total ->
      onProgress(AppUpdateInstallState.Downloading(progress, downloaded, total))
    }
  }

  /** Anche il nome costruito dalla versione proviene dal catalogo. Non seguire collegamenti nella cache. */
  private fun downloadTarget(update: AvailableAppUpdate): File {
    val name = update.apkAsset.ifBlank { "update-${update.version}.apk" }
    val message = context.getString(R.string.fluid_update_bad_file_name)
    require(update.apkAsset.isNotBlank() || update.version.isNotBlank()) { message }
    require(name != "." && ".." !in name && name.none { it in "/\\:" || it.isISOControl() }) { message }
    // Il limite di Android per un nome: oltre, cadrebbe a scaricamento finito.
    require(name.toByteArray().size <= 255) { message }
    val cache = context.cacheDir.canonicalFile
    val directory = File(cache, "engine_updates")
    require(!Files.isSymbolicLink(directory.toPath()) && directory.canonicalFile == directory) { message }
    require(directory.isDirectory || directory.mkdirs() || directory.isDirectory) { message }
    val target = File(directory, name)
    require(!Files.isSymbolicLink(target.toPath()) && target.canonicalFile.parentFile == directory && !target.isDirectory) { message }
    return target
  }

  /**
   * Verifies an APK already on disk and installs it.
   *
   * The other half of [install]: the same three checks (package, version and, when [sha256] is
   * given, checksum), then the same `PackageInstaller` session. For an APK that arrived some other
   * way than a download — handed over by a companion device, picked by the user in a debug build.
   * [expectedPackageName] defaults to this app, which is the only package a self-updater should
   * ever install. Since 2.10.0.
   */
  fun installFile(
    file: File,
    expectedVersionName: String,
    expectedPackageName: String = context.packageName,
    sha256: String = "",
  ): Flow<AppUpdateInstallState> = channelFlow {
    if (!ensureInstallPermission { send(it) }) return@channelFlow

    send(AppUpdateInstallState.Verifying("Verifica APK..."))
    if (sha256.isNotBlank()) {
      val actual = withContext(Dispatchers.IO) { sha256Of(file) }
      rejectChecksum(sha256, actual)?.let { rejection ->
        send(AppUpdateInstallState.Error(rejection))
        return@channelFlow
      }
    }
    val packageInfo = context.packageManager.readArchiveInfo(file.absolutePath)
    if (packageInfo == null) {
      send(AppUpdateInstallState.Error("Android non riesce a leggere l'APK scaricato."))
      return@channelFlow
    }
    val rejection = rejectApk(
      expectedPackageName = expectedPackageName,
      expectedVersionName = expectedVersionName,
      actualPackageName = packageInfo.packageName,
      actualVersionName = packageInfo.versionName,
    )
    if (rejection != null) {
      send(AppUpdateInstallState.Error(rejection))
      return@channelFlow
    }

    runCatching {
      commitSession(file, packageInfo) { state -> send(state) }
    }.onFailure { error ->
      send(AppUpdateInstallState.Error(error.message ?: "Installazione non riuscita."))
    }
  }

  /** False, after reporting why, when this app may not install packages yet. */
  private suspend fun ensureInstallPermission(report: suspend (AppUpdateInstallState) -> Unit): Boolean {
    if (context.packageManager.canRequestPackageInstalls()) return true
    // Sending the user to the setting is the only way forward, and the screen does not report
    // back: the flow ends here and the next attempt finds the permission granted. Some devices
    // (Wear OS among them) hide the screen entirely; there the grant has to come from adb.
    runCatching {
      context.startActivity(
        Intent(
          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
          Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
      )
    }
    report(
      AppUpdateInstallState.Error(
        "Abilita l'installazione da questa app nelle impostazioni di Android e riprova.",
        // Il motivo (3.0.1): la schermata dice «serve il permesso» e offre le impostazioni, invece di un
        // «aggiornamento non riuscito». Prima era un errore come gli altri, e NeedsPermission non arrivava mai.
        kind = AppUpdateErrorKind.InstallPermission,
      ),
    )
    return false
  }

  private suspend fun commitSession(
    file: File,
    packageInfo: PackageInfo,
    emit: suspend (AppUpdateInstallState) -> Unit,
  ) {
    val packageInstaller = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
      setAppPackageName(packageInfo.packageName)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
      }
    }
    val sessionId = runCatching { packageInstaller.createSession(params) }.getOrElse { error ->
      throw IllegalStateException(
        error.message ?: "Impossibile avviare la sessione di installazione.",
        error,
      )
    }

    val events = AppUpdateInstallSessionRegistry.register(sessionId)
    try {
      emit(AppUpdateInstallState.Installing("Installazione aggiornamento..."))
      withContext(Dispatchers.IO) {
        packageInstaller.openSession(sessionId).use { session ->
          file.inputStream().use { input ->
            session.openWrite(file.name, 0, file.length()).use { output ->
              input.copyTo(output)
              session.fsync(output)
            }
          }
          val callback = Intent(context, AppUpdateInstallResultReceiver::class.java).apply {
            action = AppUpdateInstallResultReceiver.ACTION_INSTALL_STATUS
            putExtra(AppUpdateInstallResultReceiver.EXTRA_SESSION_ID, sessionId)
          }
          val pendingIntent = PendingIntent.getBroadcast(
            context,
            sessionId,
            callback,
            PendingIntent.FLAG_UPDATE_CURRENT or
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
          )
          session.commit(pendingIntent.intentSender)
        }
      }
    } catch (error: Exception) {
      runCatching { packageInstaller.abandonSession(sessionId) }
      AppUpdateInstallSessionRegistry.unregister(sessionId)
      throw error
    }

    var terminal: AppUpdateInstallState? = null
    events
      .takeWhile { event ->
        val keepGoing =
          event !is AppUpdateInstallState.Installed && event !is AppUpdateInstallState.Error
        if (!keepGoing) terminal = event
        keepGoing
      }
      .collect { emit(it) }
    terminal?.let { event ->
      emit(
        if (event is AppUpdateInstallState.Installed && event.filePath.isBlank()) {
          event.copy(filePath = file.absolutePath)
        } else {
          event
        },
      )
    }
  }
}

/**
 * Receives what `PackageInstaller` has to say about a session.
 *
 * Declared in the engine's own manifest, so a host app gets it by depending on the module rather
 * than by remembering to copy a `<receiver>` element.
 */
class AppUpdateInstallResultReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val sessionId = intent.getIntExtra(
      EXTRA_SESSION_ID,
      intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1),
    )
    if (sessionId == -1) return

    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
    when (status) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        intent.parcelableIntent(Intent.EXTRA_INTENT)?.let { confirmation ->
          confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          runCatching { context.startActivity(confirmation) }
        }
        AppUpdateInstallSessionRegistry.tryEmit(
          sessionId,
          AppUpdateInstallState.AwaitingUserAction("Conferma l'installazione sul dispositivo."),
        )
      }
      PackageInstaller.STATUS_SUCCESS -> AppUpdateInstallSessionRegistry.tryEmit(
        sessionId,
        AppUpdateInstallState.Installed(""),
      )
      else -> AppUpdateInstallSessionRegistry.tryEmit(
        sessionId,
        AppUpdateInstallState.Error(status.toInstallFailureMessage(statusMessage)),
      )
    }
  }

  companion object {
    const val ACTION_INSTALL_STATUS = "dev.antigravity.fluidengine.action.UPDATE_INSTALL_STATUS"
    const val EXTRA_SESSION_ID = "dev.antigravity.fluidengine.extra.UPDATE_SESSION_ID"
  }
}

/**
 * Carries session events from the broadcast receiver back to the flow that is waiting for them.
 *
 * A receiver is a separate object with no reference to the collector, and the system may deliver
 * the first event before the flow has started collecting — hence the replay buffer.
 */
object AppUpdateInstallSessionRegistry {
  private val sessions = ConcurrentHashMap<Int, MutableSharedFlow<AppUpdateInstallState>>()

  fun register(sessionId: Int): SharedFlow<AppUpdateInstallState> {
    val flow = MutableSharedFlow<AppUpdateInstallState>(replay = 8, extraBufferCapacity = 8)
    sessions[sessionId] = flow
    return flow.asSharedFlow()
  }

  fun unregister(sessionId: Int) {
    sessions.remove(sessionId)
  }

  fun tryEmit(sessionId: Int, event: AppUpdateInstallState) {
    sessions[sessionId]?.tryEmit(event)
    if (event is AppUpdateInstallState.Installed || event is AppUpdateInstallState.Error) {
      unregister(sessionId)
    }
  }
}

/**
 * Perche' questo APK non va installato, o `null` se va bene.
 *
 * Fuori dal flow e senza toccare Android apposta: e' il controllo che impedisce di aprire una
 * richiesta di installazione per un pacchetto che non e' questa app, ed e' l'unica parte
 * dell'installer che si puo' — e quindi si deve — verificare senza un dispositivo.
 *
 * Una versione vuota nell'APK non e' un motivo di rifiuto: alcuni strumenti di firma la lasciano
 * fuori, e rifiutare l'aggiornamento per un campo assente sarebbe peggio del problema.
 */
internal fun rejectApk(
  expectedPackageName: String,
  expectedVersionName: String,
  actualPackageName: String?,
  actualVersionName: String?,
): String? {
  if (actualPackageName != expectedPackageName) {
    return "L'APK scaricato non appartiene a questa app."
  }
  val actualVersion = actualVersionName.orEmpty()
  if (actualVersion.isNotBlank() && actualVersion != expectedVersionName) {
    return "Versione APK inattesa: $actualVersion."
  }
  return null
}

/**
 * Perche' questo APK non va installato secondo il checksum, o `null` se combacia.
 *
 * Il confronto ignora maiuscole e spazi: un manifest scritto a mano o da un altro strumento
 * non deve far rifiutare un file giusto.
 */
internal fun rejectChecksum(expectedSha256: String, actualSha256: String): String? {
  val expected = expectedSha256.trim().lowercase()
  if (expected.isEmpty()) return null
  return if (expected == actualSha256.trim().lowercase()) {
    null
  } else {
    "Il file ricevuto non corrisponde a quello pubblicato."
  }
}

/** Hex SHA-256 of [file]. */
internal fun sha256Of(file: File): String {
  val digest = MessageDigest.getInstance("SHA-256")
  file.inputStream().use { input ->
    val buffer = ByteArray(64 * 1024)
    while (true) {
      val read = input.read(buffer)
      if (read < 0) break
      digest.update(buffer, 0, read)
    }
  }
  return digest.digest().joinToString("") { "%02x".format(it) }
}

@Suppress("DEPRECATION")
private fun PackageManager.readArchiveInfo(path: String): PackageInfo? =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0))
  } else {
    getPackageArchiveInfo(path, 0)
  }

@Suppress("DEPRECATION")
private fun Intent.parcelableIntent(key: String): Intent? =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    getParcelableExtra(key, Intent::class.java)
  } else {
    getParcelableExtra(key) as? Intent
  }

private fun Int.toInstallFailureMessage(systemMessage: String): String = when (this) {
  // Android riporta ABORTED sia quando l'utente tocca Annulla sia quando Play Protect blocca
  // l'installazione da solo, e non c'e' modo di distinguerle. Verificato su un dispositivo reale:
  // dire soltanto "annullata" a chi non ha annullato niente lo lascia senza la parola da cercare.
  PackageInstaller.STATUS_FAILURE_ABORTED ->
    "Installazione interrotta: annullata, oppure bloccata da Play Protect."
  PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android ha bloccato l'installazione dell'APK."
  PackageInstaller.STATUS_FAILURE_CONFLICT -> "Conflitto di firma o versione con l'app installata."
  PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "L'APK non è compatibile con questo dispositivo."
  PackageInstaller.STATUS_FAILURE_INVALID -> "Android considera l'APK non valido o non installabile."
  PackageInstaller.STATUS_FAILURE_STORAGE -> "Spazio insufficiente per completare l'installazione."
  else -> systemMessage.ifBlank { "Installazione non riuscita." }
}
