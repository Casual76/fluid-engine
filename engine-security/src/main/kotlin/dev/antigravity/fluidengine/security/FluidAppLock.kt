package dev.antigravity.fluidengine.security

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultException
import dev.antigravity.fluidengine.vault.VaultUnavailability
import dev.antigravity.fluidengine.vault.VaultSection
import dev.antigravity.fluidengine.vault.VaultValues
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo stato del blocco dell'app. */
sealed interface FluidAppLockState {
  /**
   * Le impostazioni non sono ancora lette: l'app non si mostra (un attimo, all'avvio; o finché un errore passeggero della
   * cassaforte non passa, e intanto si riprova).
   */
  data object Loading : FluidAppLockState

  /** Aperta. */
  data object Unlocked : FluidAppLockState

  /** Bloccata: si vede la schermata di blocco, il contenuto non si disegna e TalkBack non lo legge. */
  data object Locked : FluidAppLockState
}

/**
 * Le impostazioni del blocco, quelle della riga pronta ([FluidAppLockSettingsGroup]).
 *
 * @param timeout dopo quanto fuori dall'app, al rientro, si blocca (zero: subito, come «Richiedi Face ID»).
 * @param hasPin vero se c'è un PIN dell'app, la riserva quando l'impronta e il codice del telefono non ci sono.
 */
data class FluidAppLockSettings(
  val enabled: Boolean = false,
  val timeout: Duration = Duration.ZERO,
  val hasPin: Boolean = false,
  val pinLength: Int = FluidAppLockDefaults.PinLength,
)

/** Com'è andato un PIN dell'app. */
sealed interface FluidPinCheck {
  /** Giusto: l'app si apre. */
  data object Correct : FluidPinCheck

  /** Sbagliato, per la [failures]-esima volta di fila; [waitUntil] non nullo: prima di riprovare si aspetta. */
  data class Wrong(val failures: Int, val waitUntil: Long?) : FluidPinCheck

  /** Troppi tentativi: si riprova da [until] (in `SystemClock.elapsedRealtime`). */
  data class Wait(val until: Long) : FluidPinCheck

  /** Non c'è un PIN dell'app. */
  data object NoPin : FluidPinCheck
}

/**
 * **Il blocco dell'app** (F8.23, `blocco-biometrico`): l'app si blocca quando ci torni dopo il tempo scelto, e si
 * sblocca con l'impronta, il volto o il codice del telefono, o con il PIN dell'app come riserva. È «Richiedi Face ID»
 * di iOS 18: l'interfaccia è [FluidAppLockHost] (la schermata di vetro, il dialogo di sistema, l'anteprima oscurata
 * nelle recenti), le impostazioni sono la riga pronta [FluidAppLockSettingsGroup].
 *
 * **Quando non blocca.** Mai durante una condivisione o una scelta di file: prima di aprirle si chiama
 * [allowLeaving] (o si usa [rememberFluidLockSafeLauncher]), e il rientro da lì non blocca. Mai per una rotazione o un
 * cambio di configurazione. Mai per un pannello di sistema che non copre l'app (le notifiche, il dialogo
 * dell'impronta).
 *
 * **Dove sta.** Le impostazioni e il PIN (PBKDF2, mai in chiaro) stanno in una sezione «solo telefono» della cassaforte,
 * fuori dal backup: su un telefono nuovo il blocco riparte spento.
 *
 * **Prima del primo sblocco dopo l'accensione** (R38 · K-08) la cassaforte non si legge: il blocco resta in
 * [FluidAppLockState.Loading] (l'app coperta) quanto serve, senza contarlo fra i guasti del Keystore e senza mai ripiegare
 * su «spento»; dopo lo sblocco legge le impostazioni e, se è acceso, chiede l'impronta o il PIN.
 *
 * **Il blocco è una porta, non una cassaforte**: chi ha i file dell'app li legge comunque. I dati che contano vanno in
 * una sezione all'impronta di `engine-vault` ([lockVaultOnLock] la richiude insieme all'app).
 *
 * Uno per app, creato all'avvio (nell'`Application` o in un singleton): tiene il conto delle attività aperte da solo.
 *
 * @param lockVaultOnLock quando l'app si blocca si richiudono anche le sezioni della cassaforte.
 */
class FluidAppLock internal constructor(
  private val section: VaultSection,
  private val vault: FluidVault?,
  private val clock: () -> Long,
  private val scope: CoroutineScope,
  private val pinIterations: Int,
  private val lockVaultOnLock: Boolean,
  private val wallClock: () -> Long = System::currentTimeMillis,
  private val hasDeviceCredential: () -> Boolean = { true },
) {
  /**
   * Il blocco dell'app [context], con le impostazioni nella cassaforte [vault] (sezione `fluid-lock-<name>`). [name]
   * distingue due blocchi nella stessa app (la galleria ne fa uno per scena).
   */
  constructor(
    context: Context,
    vault: FluidVault = FluidVault.get(context),
    name: String = "app",
    lockVaultOnLock: Boolean = true,
  ) : this(
    section = vault.section("fluid-lock-$name", VaultAccess.Device()),
    vault = vault,
    clock = SystemClock::elapsedRealtime,
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    pinIterations = FluidAppLockDefaults.PinIterations,
    lockVaultOnLock = lockVaultOnLock,
    hasDeviceCredential = context.applicationContext.let { app ->
      { FluidBiometrics.capability(app).deviceCredential }
    },
  ) {
    FluidAppForeground.attach(context, this)
  }

  private val _state = MutableStateFlow<FluidAppLockState>(FluidAppLockState.Loading)
  private val _settings = MutableStateFlow(FluidAppLockSettings())
  private val stateLock = Any()
  private var hiddenAt: Long? = null
  private var leaveUntil: Long = Long.MIN_VALUE
  private var leftSinceAllowance = false
  private var backgroundLockJob: Job? = null

  /** Bloccata, aperta, o ancora da leggere. */
  val state: StateFlow<FluidAppLockState> = _state.asStateFlow()

  /** Le impostazioni di adesso. */
  val settings: StateFlow<FluidAppLockSettings> = _settings.asStateFlow()

  /** Quante volte l'app si è bloccata (per i test e per far ripartire il dialogo automatico). */
  var lockCount: Int = 0
    private set

  init {
    scope.launch { load() }
  }

  private suspend fun load() {
    var wait = FirstRetryMillis
    var keystoreFailures = 0
    while (true) {
      val loaded = try {
        val v = section.values
        FluidAppLockSettings(
          enabled = v.getString(KeyEnabled) == "1",
          timeout = (v.getString(KeyTimeout)?.toLongOrNull() ?: 0L).milliseconds,
          hasPin = v.contains(KeyPin),
          pinLength = v.getString(KeyPinLength)?.toIntOrNull() ?: FluidAppLockDefaults.PinLength,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: VaultException.UserLocked) {
        // R38 · K-08 · Il telefono acceso e non ancora sbloccato: non è un guasto del Keystore e non si conta. L'app
        // resta coperta (Loading) per tutto il tempo, mai «spento» per questo; si riprova ogni secondo, così dopo lo
        // sblocco le impostazioni arrivano subito. La cassaforte non ha toccato niente.
        delay(UserLockedRetryMillis)
        continue
      } catch (e: Exception) {
        keystoreFailures = if (e is VaultException.Unavailable && e.reason == VaultUnavailability.KeystoreError) {
          keystoreFailures + 1
        } else {
          0
        }
        // Con una chiave persa o una scheda corrotta si riparte spenti. Dopo otto guasti consecutivi del Keystore
        // si usa lo stesso ripiego per questo avvio. Gli altri errori di lettura tengono l'app coperta e si riprovano.
        if (e is VaultException.Invalidated || e is VaultException.Corrupt || keystoreFailures >= MaxKeystoreAttempts) {
          FluidAppLockSettings()
        } else {
          null
        }
      }
      if (loaded != null) {
        _settings.value = loaded
        var lockVault = false
        synchronized(stateLock) {
          if (_state.value == FluidAppLockState.Loading) {
            if (loaded.enabled) {
              backgroundLockJob?.cancel()
              backgroundLockJob = null
              lockCount++
              _state.value = FluidAppLockState.Locked
              lockVault = lockVaultOnLock
            } else {
              _state.value = FluidAppLockState.Unlocked
            }
          }
        }
        if (lockVault) vault?.lockAll()
        return
      }
      delay(wait)
      wait = (wait * 2).coerceAtMost(MaxRetryMillis)
    }
  }

  /** Vero se il blocco si può accendere: c'è un blocco schermo sicuro o un PIN dell'app. */
  fun canEnable(context: Context): Boolean = FluidBiometrics.capability(context).deviceCredential || settings.value.hasPin

  /** Accende o spegne il blocco. Acceso, l'app resta aperta adesso: si blocca al prossimo rientro. */
  suspend fun setEnabled(enabled: Boolean) {
    section.values.putString(KeyEnabled, if (enabled) "1" else "0")
    _settings.value = _settings.value.copy(enabled = enabled)
    if (!enabled) {
      synchronized(stateLock) {
        backgroundLockJob?.cancel()
        backgroundLockJob = null
        hiddenAt = null
        if (leftSinceAllowance) {
          leaveUntil = Long.MIN_VALUE
          leftSinceAllowance = false
        }
        _state.value = FluidAppLockState.Unlocked
      }
    }
  }

  /** Dopo quanto fuori, al rientro o in background, l'app si blocca. */
  suspend fun setTimeout(timeout: Duration) {
    require(!timeout.isNegative()) { "tempo negativo" }
    section.values.putString(KeyTimeout, timeout.inWholeMilliseconds.toString())
    var lockVault = false
    synchronized(stateLock) {
      val updated = _settings.value.copy(timeout = timeout)
      _settings.value = updated
      val at = hiddenAt
      if (at != null && updated.enabled && _state.value == FluidAppLockState.Unlocked) {
        val now = clock()
        val allowed = leftSinceAllowance && now <= leaveUntil
        if (FluidAppLockRules.shouldLockOnReturn(updated.enabled, now - at, timeout, allowed)) {
          backgroundLockJob?.cancel()
          backgroundLockJob = null
          lockCount++
          _state.value = FluidAppLockState.Locked
          lockVault = lockVaultOnLock
        } else {
          val lockAt = computeLockAtLocked(at, now, timeout)
          if (lockAt <= now) {
            backgroundLockJob?.cancel()
            backgroundLockJob = null
            lockCount++
            _state.value = FluidAppLockState.Locked
            lockVault = lockVaultOnLock
          } else {
            scheduleBackgroundLockLocked(lockAt, now)
          }
        }
      }
    }
    if (lockVault) vault?.lockAll()
  }

  /**
   * Imposta il PIN dell'app ([pin], solo cifre, 4–8), o lo toglie (null). Si tiene solo la sua impronta (PBKDF2 con un
   * sale, calcolato su `Dispatchers.Default`), mai il PIN. Chi lo passa lo azzera dopo. Se il telefono non offre un
   * blocco schermo, togliere il PIN spegne prima il blocco dell'app.
   */
  suspend fun setPin(pin: CharArray?) {
    val values = section.values
    if (pin == null) {
      if (!hasDeviceCredential() && values.getString(KeyEnabled) == "1") setEnabled(false)
      values.remove(KeyPin)
      values.remove(KeyPinLength)
      _settings.value = _settings.value.copy(hasPin = false)
      return
    }
    require(pin.size in 4..8 && pin.all { it in '0'..'9' }) { "il PIN dell'app sono da 4 a 8 cifre" }
    val salt = FluidPinHash.salt()
    // R2 · 210 000 giri di PBKDF2 (0,2–0,5 s): mai sul thread di chi chiama, che di solito è il principale.
    val hash = withContext(Dispatchers.Default) { FluidPinHash.hash(pin, salt, pinIterations) }
    values.putBytes(KeyPin, FluidPinHash.encode(salt, pinIterations, hash))
    values.putString(KeyPinLength, pin.size.toString())
    values.remove(KeyFailures)
    values.remove(KeyLastFailure)
    _settings.value = _settings.value.copy(hasPin = true, pinLength = pin.size)
  }

  /**
   * Controlla il PIN dell'app. Giusto: l'app si apre. Sbagliato: conta, e dal quinto errore di fila fa aspettare come
   * iPhone ([FluidAppLockDefaults.pinDelay]), anche dopo un riavvio. Il PBKDF2 gira su `Dispatchers.Default`. Chi passa
   * [pin] lo azzera dopo.
   */
  suspend fun checkPin(pin: CharArray): FluidPinCheck {
    val values = section.values
    val stored = values.getBytes(KeyPin) ?: return FluidPinCheck.NoPin
    val failures = values.getString(KeyFailures)?.toIntOrNull() ?: 0
    val lastFailure = values.getString(KeyLastFailure)?.let { decodeFailureTime(values, it) }
    FluidAppLockRules.pinWaitUntil(failures, lastFailure, clock())?.let { return FluidPinCheck.Wait(it) }
    val correct = withContext(Dispatchers.Default) { FluidPinHash.verify(pin, stored) }
    stored.fill(0)
    if (correct) {
      values.remove(KeyFailures)
      values.remove(KeyLastFailure)
      unlock()
      return FluidPinCheck.Correct
    }
    val now = clock()
    val next = failures + 1
    values.putString(KeyFailures, next.toString())
    values.putString(KeyLastFailure, encodeFailureTime(now))
    return FluidPinCheck.Wrong(next, FluidAppLockRules.pinWaitUntil(next, now, now))
  }

  /**
   * R38 · M-159 · Vero se l'app è bloccata adesso, rivalutando in modo deterministico anche il tempo trascorso in
   * background quando i timer sono congelati (Doze). Se il blocco è acceso, l'app è in background e il timeout è
   * scaduto senza un permesso [allowLeaving] ancora valido, blocca subito ([engage]) e torna `true`, senza consumare
   * prematuramente un permesso [allowLeaving] ancora in corso.
   *
   * Durante [FluidAppLockState.Loading] (avvio a freddo prima del caricamento iniziale o Direct Boot prima dello
   * sblocco del dispositivo) torna `false`: chi in background desidera un controllo fail-closed anche in caricamento
   * verifichi `isLockedNow() || state.value != FluidAppLockState.Unlocked`.
   */
  fun isLockedNow(): Boolean {
    var lockVault = false
    val locked = synchronized(stateLock) {
      if (_state.value == FluidAppLockState.Locked) return@synchronized true
      if (_state.value != FluidAppLockState.Unlocked) return@synchronized false
      val at = hiddenAt ?: return@synchronized false
      val now = clock()
      val allowed = leftSinceAllowance && now <= leaveUntil
      val s = _settings.value
      if (FluidAppLockRules.shouldLockOnReturn(s.enabled, now - at, s.timeout, allowed)) {
        backgroundLockJob?.cancel()
        backgroundLockJob = null
        lockCount++
        _state.value = FluidAppLockState.Locked
        lockVault = lockVaultOnLock
        true
      } else {
        false
      }
    }
    if (lockVault) vault?.lockAll()
    return locked
  }

  /** Blocca subito (un tasto «Blocca ora», o lo schermo che si spegne con il tempo «Subito»). */
  fun lock() {
    if (!_settings.value.enabled) return
    engage()
  }

  /** Apre l'app: dopo un'autenticazione riuscita (il dialogo di sistema, il PIN). */
  fun unlock() {
    synchronized(stateLock) {
      backgroundLockJob?.cancel()
      backgroundLockJob = null
      hiddenAt = null
      if (leftSinceAllowance) {
        leaveUntil = Long.MIN_VALUE
        leftSinceAllowance = false
      }
      _state.value = FluidAppLockState.Unlocked
    }
  }

  /**
   * La prossima uscita dall'app non la blocca: si chiama prima di aprire una condivisione, una scelta di file, la
   * fotocamera di sistema. Il permesso vale per un rientro solo e al più per [within].
   */
  fun allowLeaving(within: Duration = FluidAppLockDefaults.LeaveAllowance) {
    synchronized(stateLock) {
      val now = clock()
      val withinMs = within.inWholeMilliseconds
      leaveUntil = if (withinMs > 0L && Long.MAX_VALUE - now < withinMs) Long.MAX_VALUE else now + withinMs
      leftSinceAllowance = false
    }
  }

  /** Toglie il permesso di [allowLeaving] prima del tempo (l'uscita non c'è stata). */
  fun cancelLeaving() {
    synchronized(stateLock) {
      leaveUntil = Long.MIN_VALUE
      leftSinceAllowance = false
    }
  }

  /** Stacca il blocco dal conto delle attività: per un blocco che vive meno dell'app (una scena della galleria). */
  fun close() {
    synchronized(stateLock) {
      backgroundLockJob?.cancel()
      backgroundLockJob = null
    }
    FluidAppForeground.detach(this)
    scope.cancel()
  }

  // --- il ciclo di vita -------------------------------------------------------------------------------------------

  internal fun onAppHidden() {
    var lockVault = false
    synchronized(stateLock) {
      backgroundLockJob?.cancel()
      backgroundLockJob = null
      val now = clock()
      hiddenAt = now
      if (leaveUntil != Long.MIN_VALUE) leftSinceAllowance = true
      val s = _settings.value
      if (s.enabled && _state.value == FluidAppLockState.Unlocked) {
        val allowed = leftSinceAllowance && now <= leaveUntil
        if (!allowed && s.timeout == Duration.ZERO) {
          lockCount++
          _state.value = FluidAppLockState.Locked
          lockVault = lockVaultOnLock
        } else {
          val lockAt = computeLockAtLocked(now, now, s.timeout)
          if (lockAt <= now) {
            lockCount++
            _state.value = FluidAppLockState.Locked
            lockVault = lockVaultOnLock
          } else {
            scheduleBackgroundLockLocked(lockAt, now)
          }
        }
      }
    }
    if (lockVault) vault?.lockAll()
  }

  internal fun onAppShown() {
    var lockVault = false
    synchronized(stateLock) {
      backgroundLockJob?.cancel()
      backgroundLockJob = null
      val at = hiddenAt ?: return
      hiddenAt = null
      val now = clock()
      val allowed = leftSinceAllowance && now <= leaveUntil
      if (leftSinceAllowance) leaveUntil = Long.MIN_VALUE
      leftSinceAllowance = false
      val s = _settings.value
      if (_state.value == FluidAppLockState.Unlocked &&
        FluidAppLockRules.shouldLockOnReturn(s.enabled, now - at, s.timeout, allowed)
      ) {
        lockCount++
        _state.value = FluidAppLockState.Locked
        lockVault = lockVaultOnLock
      }
    }
    if (lockVault) vault?.lockAll()
  }

  /** L'attività è tornata in primo piano senza essere uscita: un permesso di uscire non usato si toglie. */
  internal fun onAppResumed() {
    synchronized(stateLock) {
      // Il permesso c'era ma l'app non è uscita (un pannello che la copre solo in parte, un dialogo): non deve valere
      // per un'uscita vera più tardi.
      if (leaveUntil != Long.MIN_VALUE && !leftSinceAllowance) leaveUntil = Long.MIN_VALUE
    }
  }

  private fun computeLockAtLocked(at: Long, now: Long, timeout: Duration): Long {
    val timeoutMs = timeout.inWholeMilliseconds
    val timeoutAt = if (timeoutMs > 0L && Long.MAX_VALUE - at < timeoutMs) Long.MAX_VALUE else at + timeoutMs
    val allowed = leftSinceAllowance && now <= leaveUntil
    val allowanceExpiresAt = when {
      !allowed -> now
      leaveUntil == Long.MAX_VALUE -> Long.MAX_VALUE
      else -> leaveUntil + 1L
    }
    return maxOf(timeoutAt, allowanceExpiresAt)
  }

  private fun scheduleBackgroundLockLocked(lockAt: Long, now: Long) {
    backgroundLockJob?.cancel()
    val initialWaitMs = lockAt - now
    if (initialWaitMs <= 0L) {
      backgroundLockJob = null
      return
    }
    backgroundLockJob = scope.launch {
      var waitMs = initialWaitMs
      var lastNow = now
      while (waitMs > 0L) {
        delay(waitMs)
        if (isLockedNow()) return@launch
        val next = synchronized(stateLock) {
          if (_state.value != FluidAppLockState.Unlocked || !_settings.value.enabled) return@synchronized 0L
          val at = hiddenAt ?: return@synchronized 0L
          val currentNow = clock()
          if (currentNow <= lastNow) return@synchronized 0L
          lastNow = currentNow
          val nextLockAt = computeLockAtLocked(at, currentNow, _settings.value.timeout)
          (nextLockAt - currentNow).coerceAtLeast(0L)
        }
        waitMs = next
      }
    }
  }

  private fun engage() {
    val lockVault = synchronized(stateLock) {
      backgroundLockJob?.cancel()
      backgroundLockJob = null
      lockCount++
      _state.value = FluidAppLockState.Locked
      lockVaultOnLock
    }
    if (lockVault) vault?.lockAll()
  }

  private fun encodeFailureTime(now: Long): String = "$now:${bootMarker()}"

  /**
   * Il tempo dell'ultimo errore, o «adesso» se il telefono si è riavviato da allora (si aspetta da capo). «Adesso» si
   * riscrive col segno dell'accensione nuova, così l'attesa riparte una volta sola (R2: prima ripartiva a ogni tentativo,
   * e dopo un riavvio con cinque errori il PIN non si poteva più usare).
   */
  private suspend fun decodeFailureTime(values: VaultValues, text: String): Long? {
    val parts = text.split(':')
    val at = parts.getOrNull(0)?.toLongOrNull() ?: return null
    val boot = parts.getOrNull(1)?.toLongOrNull()
    if (boot != null && kotlin.math.abs(boot - bootMarker()) <= 60_000) return at
    val now = clock()
    values.putString(KeyLastFailure, encodeFailureTime(now))
    return now
  }

  // L'ora dell'accensione: stabile finché il telefono non si riavvia (o qualcuno sposta l'orologio, e allora si aspetta
  // da capo: mai di meno).
  private fun bootMarker(): Long = wallClock() - clock()

  internal companion object {
    const val KeyEnabled = "enabled"
    const val KeyTimeout = "timeout-ms"
    const val KeyPin = "pin"
    const val KeyPinLength = "pin-length"
    const val KeyFailures = "pin-failures"
    const val KeyLastFailure = "pin-last-failure"

    /** La prima e l'ultima attesa prima di rileggere le impostazioni dopo un errore passeggero (R2). */
    const val FirstRetryMillis = 500L
    const val MaxRetryMillis = 30_000L
    private const val MaxKeystoreAttempts = 8

    /**
     * R38 · K-08 · Ogni quanto si rileggono le impostazioni prima del primo sblocco dopo l'accensione: un secondo, senza
     * crescere. Una domanda a `UserManager` e nient'altro (la cassaforte risponde senza disco né Keystore), e dopo lo
     * sblocco l'app non resta coperta più di un secondo. **A occhio**, 12/12/2026.
     */
    const val UserLockedRetryMillis = 1_000L

    /** Per i test: un blocco con la sezione, l'orologio e lo scope scelti a mano, fuori dal conto delle attività. */
    fun forTests(
      section: VaultSection,
      clock: () -> Long,
      scope: CoroutineScope,
      pinIterations: Int = 1_000,
      vault: FluidVault? = null,
    ): FluidAppLock = FluidAppLock(section, vault, clock, scope, pinIterations, lockVaultOnLock = vault != null, wallClock = clock)

    /** Tutti i blocchi vivi: un dialogo di sistema che copre l'app non deve bloccarla al ritorno. */
    internal fun allowLeavingForSystemUi(within: Duration) {
      FluidAppForeground.locks().forEach { it.allowLeaving(within) }
    }

    internal fun cancelLeavingForSystemUi() {
      FluidAppForeground.locks().forEach { it.cancelLeaving() }
    }
  }
}

/**
 * Il conto delle attività aperte dell'app, per sapere quando esce e quando torna, come `ProcessLifecycleOwner` ma
 * senza la libreria: un cambio di configurazione (la rotazione) non conta come uscita.
 */
internal object FluidAppForeground : Application.ActivityLifecycleCallbacks {
  private var installedOn: Application? = null
  private var started = 0
  private var changingConfiguration = false
  private val locks = CopyOnWriteArrayList<WeakReference<FluidAppLock>>()

  fun attach(context: Context, lock: FluidAppLock) {
    val app = context.applicationContext as? Application ?: (context as? Activity)?.application
    if (app != null && installedOn !== app) {
      installedOn?.unregisterActivityLifecycleCallbacks(this)
      app.registerActivityLifecycleCallbacks(this)
      installedOn = app
      // Un'attività già aperta (il blocco nasce dopo onStart): conta come in primo piano.
      started = if (context is Activity) 1 else started
    }
    locks += WeakReference(lock)
  }

  fun detach(lock: FluidAppLock) {
    locks.removeAll { it.get() == null || it.get() === lock }
  }

  fun locks(): List<FluidAppLock> = locks.mapNotNull { it.get() }

  /** Per i test: il conto da capo. */
  internal fun resetForTests() {
    installedOn?.unregisterActivityLifecycleCallbacks(this)
    installedOn = null
    started = 0
    changingConfiguration = false
    locks.clear()
  }

  override fun onActivityStarted(activity: Activity) {
    started++
    if (started == 1) {
      if (changingConfiguration) changingConfiguration = false else locks().forEach { it.onAppShown() }
    }
  }

  override fun onActivityStopped(activity: Activity) {
    started = (started - 1).coerceAtLeast(0)
    if (started == 0) {
      if (activity.isChangingConfigurations) changingConfiguration = true else locks().forEach { it.onAppHidden() }
    }
  }

  override fun onActivityResumed(activity: Activity) {
    locks().forEach { it.onAppResumed() }
  }

  override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
  override fun onActivityPaused(activity: Activity) = Unit
  override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
  override fun onActivityDestroyed(activity: Activity) = Unit
}
