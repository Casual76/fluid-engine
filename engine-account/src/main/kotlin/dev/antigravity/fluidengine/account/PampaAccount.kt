package dev.antigravity.fluidengine.account

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PatternMatcher
import android.os.Process
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.antigravity.fluidengine.diagnostics.FluidLogFailure
import dev.antigravity.fluidengine.foundation.damagedCopiesOf
import dev.antigravity.fluidengine.foundation.eraseFile
import dev.antigravity.fluidengine.foundation.requireKnown
import dev.antigravity.fluidengine.foundation.requireNothingIn
import dev.antigravity.fluidengine.foundation.setAsideDamaged
import java.io.File
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * L'Account Pampa visto da un'app (`b\architettura.md` § 9.4). Tutto passa da Pampa Store sul telefono: **mai la
 * rete** (R9). Senza Store, o con uno Store firmato da altri, lo stato è [AccountState.NoStore] e l'app va avanti come
 * oggi (R1); la riga «Account Pampa» di `engine-account-ui` lo dice da sé.
 *
 * ```kotlin
 * val state by PampaAccount.state(context).collectAsState()
 * when (val t = PampaAccount.token(context, "notes", setOf("notes.sync"))) { is TokenResult.Ok -> … }
 * val keys = PampaAccount.appKey(context, KeyPurpose.APP)   // per engine-sync
 * ```
 *
 * Dietro le quinte: trova lo Store e ne controlla la firma (M1), sceglie fra quello vero e quello di sviluppo (M9),
 * negozia, tiene una copia di stato e aspetto per partire offline, ascolta `CHANGED` e rilegge, e a `wiped` (uscita
 * da remoto) chiama i lavori registrati con [onWiped] dopo averlo confermato con lo Store.
 */
object PampaAccount {
  @Volatile private var config = AccountClientConfig()
  @Volatile private var client: PampaAccountClient? = null
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + AccountFailures)
  private var stopWatchingStore: (() -> Unit)? = null
  /** R39.4 · [accountVisible] di questo processo, e il suo contrario una volta che il cliente c'è ([accountHidden]). Li scrive solo [showAccount]. */
  private val _accountVisible = MutableStateFlow(false)
  private val _accountHidden = MutableStateFlow(false)

  /** La configurazione, prima del primo uso: i pacchetti dello Store (R8: chi ricompila mette i suoi). */
  fun configure(config: AccountClientConfig) = synchronized(this) {
    stopWatchingStore?.invoke()
    stopWatchingStore = null
    client?.onAccountVisible = null
    client?.onAccountKnown = null
    client?.close()
    this.config = config
    client = null
    _accountVisible.value = false
    _accountHidden.value = false
  }

  /** Il cliente di questo processo; alla prima chiamata rimette la copia locale e rilegge dallo Store. */
  fun client(context: Context): PampaAccountClient = client(context, ::isIsolatedProcess)

  private fun isIsolatedProcess(): Boolean =
    if (Build.VERSION.SDK_INT >= 28) Process.isIsolated()
    // On API 26–27 the isolated UID range is 99000–99999 within each Android user.
    else Process.myUid() % 100_000 in 99_000..99_999

  internal fun client(context: Context, isIsolated: () -> Boolean): PampaAccountClient {
    client?.let { return it }
    synchronized(this) {
      client?.let { return it }
      if (isIsolated()) {
        return PampaAccountClient({ null }, { _, _, _ -> CallResult.Missing }).also { created ->
          client = created
          scope.launch { created.refresh() }
        }
      }
      val app = context.applicationContext
      val cfg = config
      val dev = cfg.devBuild ?: StoreLocator.isDebuggable(app)
      val locator = StoreLocator(cfg, dev, StoreLocator.systemProbe(app))
      val created = PampaAccountClient(locator::locate, AccountTransport.system(app), DataStoreAccountCache.of(app))
      created.onAccountVisible = ::showAccount
      // R39.4 · Prima del primo fotogramma: chi era dentro resta dentro, col suo nome; chi era fuori aspetta una risposta viva.
      // Al sistema si chiede solo se dell'ultima volta non si sa niente, o se lo Store non c'era.
      when (val last = AccountHint.read(app)) {
        is AccountState.SignedIn -> created.startInside(last)
        null -> if (locator.absent()) created.startWithoutStore()
        else -> Unit
      }
      showAccount(created.accountVisible.value)
      created.onAccountKnown = { AccountHint.write(app, it) }
      val clientScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + AccountFailures)
      val receiver = watchStore(app, locator.candidates(), clientScope, created)
      stopWatchingStore = {
        app.unregisterReceiver(receiver)
        clientScope.cancel()
      }
      client = created
      clientScope.launch {
        created.restoreCache()
        created.refresh()
      }
      // F10.8 · L'icona segue la famiglia d'icone comune, se l'app ha gli alias (critica C6). Senza Store resta com'è.
      clientScope.launch {
        val icons = PampaAppIcons.of(app)
        if (!icons.hasAliases) return@launch
        created.sharedLayer.collect { layer -> if (layer != null) icons.request(layer.iconSet) }
      }
      return created
    }
  }

  private fun watchStore(
    app: Context,
    candidates: List<String>,
    clientScope: CoroutineScope,
    client: PampaAccountClient,
  ): BroadcastReceiver {
    val filter = IntentFilter().apply {
      addAction(Intent.ACTION_PACKAGE_ADDED)
      addAction(Intent.ACTION_PACKAGE_REMOVED)
      addAction(Intent.ACTION_PACKAGE_REPLACED)
      addDataScheme("package")
      for (pkg in candidates) addDataSchemeSpecificPart(pkg, PatternMatcher.PATTERN_LITERAL)
    }
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        // Durante un aggiornamento arrivano anche REMOVED e ADDED. Si aspetta REPLACED.
        if (intent.action != Intent.ACTION_PACKAGE_REPLACED && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        val delivery = goAsync()
        clientScope.launch { client.refresh() }.invokeOnCompletion { delivery?.finish() }
      }
    }
    if (Build.VERSION.SDK_INT >= 33) {
      app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    } else {
      // Prima di Android 13 queste tre azioni sono comunque riservate al sistema.
      app.registerReceiver(receiver, filter)
    }
    return receiver
  }

  /**
   * Lo stato dell'account segue gli avvisi e i cambi d'installazione dello Store.
   * Chiama [refresh] quando l'app torna in primo piano.
   */
  fun state(context: Context): StateFlow<AccountState> = client(context).state

  /**
   * R39.4 · **Ha senso mostrare l'Account Pampa in quest'app?** Vero se la persona è già dentro, se lo Store non c'è, se
   * l'account è aperto o se lo Store è vecchio e non dice niente: tutto come prima. Falso se Pampa Store dice che l'account
   * è chiuso e nessuno è entrato, e, per chi è fuori, finché lo Store non ha risposto in questo processo. La riga e la voce di menu di `engine-account-ui` lo seguono da sé; un'app lo legge per
   * togliere quello che ci sta intorno: il titolo e il riquadro nelle Impostazioni, il tasto con l'avatar.
   *
   * ```kotlin
   * val showAccount by PampaAccount.accountVisible(context).collectAsState()
   * if (showAccount) FluidListGroup { PampaAccountRow() }
   * ```
   *
   * È giusto dal primo fotogramma: chi era dentro lo è da subito, col suo nome, e senza Store si sa già. Chi è fuori non
   * vede l'invito finché lo Store non risponde: quello che diceva l'ultima volta non basta, perché può aver chiuso. Meglio
   * una riga che arriva un attimo dopo che una promessa ritirata. Cambia dal vivo, senza riavviare l'app. Non è una difesa:
   * dice solo che cosa mostrare.
   */
  fun accountVisible(context: Context): StateFlow<Boolean> {
    client(context)
    return _accountVisible.asStateFlow()
  }

  /**
   * R39.4 · Per `engine-account-ui`, non per le app: vero se il cliente di questo processo c'è e [accountVisible] è falso.
   * Non crea il cliente, così una riga con uno stato passato dall'app (un'anteprima, una prova) non va a cercare lo Store.
   */
  @PampaAccountInternalApi
  val accountHidden: StateFlow<Boolean> = _accountHidden.asStateFlow()

  private fun showAccount(visible: Boolean) {
    _accountHidden.value = !visible
    _accountVisible.value = visible
  }

  /** Rilegge dallo Store (una chiamata locale, meno di un millisecondo di lavoro nello Store). */
  suspend fun refresh(context: Context): AccountState = client(context).refresh()

  /** Conferma l'uscita da remoto con lo Store e attende la pulizia locale. */
  suspend fun syncRemoteWipe(context: Context): RemoteWipeSyncResult = client(context).syncRemoteWipe()

  suspend fun token(context: Context, audience: String, scopes: Set<String>): TokenResult = client(context).token(audience, scopes)

  suspend fun google(context: Context, service: String): GoogleTokenResult = client(context).google(service)

  fun grants(context: Context): Flow<Set<String>> = client(context).grants

  /** L'aspetto comune (funziona anche senza account, `b\architettura.md` § 2.5). Lo collega al tema F10.8. */
  fun appearance(context: Context): Flow<SharedAppearance> = client(context).appearance

  suspend fun setAppearanceException(context: Context, followGlobal: Boolean, override: Map<String, String>?) =
    client(context).setAppearanceException(followGlobal, override)

  suspend fun appKey(context: Context, purpose: KeyPurpose): AppKeyResult = client(context).appKey(purpose)

  /** I luoghi comuni, col permesso dell'utente (scelta B8). Si rilegge a ogni avviso `places` (e `state`, `wiped`). */
  fun places(context: Context): Flow<PlacesResult> = client(context).placesFlow

  /** F10.8 · Il permesso dei luoghi di quest'app: mai chiesto, negato, dato, mai (Gallery), o niente Store. */
  suspend fun placesAccess(context: Context): PlacesAccess = client(context).placesAccess()

  /**
   * F10.8 · L'intent della richiesta dei luoghi dello Store, la prima volta (scelta B8). Va lanciato **con
   * `startActivityForResult`** (`registerForActivityResult(StartActivityForResult())`): lo Store chiede «… vuole usare i
   * tuoi luoghi. Consenti?» solo se il sistema gli dice chi chiede. Al ritorno, [placesAccess] dice la risposta.
   */
  fun placesRequestIntent(context: Context, write: Boolean = false): Intent? = client(context).placesRequestIntent(write)

  /** Apre la richiesta del permesso della Chat con startActivityForResult. */
  fun chatRequestIntent(context: Context): Intent? = client(context).chatRequestIntent()

  /** F10.8 · Le icone dell'app (gli `activity-alias` con `dev.pampa.account.ICON_SET`), per chi vuole sapere lo stato. */
  fun icons(context: Context): PampaAppIcons = PampaAppIcons.of(context.applicationContext)

  suspend fun putPlace(context: Context, place: Place): PlacesResult = client(context).putPlace(place)

  suspend fun availableBackups(context: Context): List<BackupInfo> = client(context).availableBackups()

  /** L'intent che apre lo Store sulla pagina [section] (`AccountSections`), o `null` senza Store. */
  fun storeIntent(context: Context, section: String): Intent? = client(context).storeIntent(section)

  /**
   * Un lavoro da fare quando lo Store conferma un'uscita da remoto, come cancellare le copie sincronizzate e le
   * chiavi. Durante il lavoro, chiama l'account dallo stesso contesto di coroutine. Vedi [PampaAccountClient.onWiped].
   */
  fun onWiped(context: Context, handler: suspend () -> Unit) = client(context).onWiped(handler)

  /** F8.72 (K-09.4) · Gli avvisi del ricevitore verso lo Store: al più uno al secondo, nessuno perso. */
  internal val notices = AccountNoticeGate()

  /**
   * Un avviso `CHANGED` arrivato al ricevitore. [senderPackage] è chi l'ha mandato, quando Android lo dice (14 e oltre, se
   * il mittente lo condivide); `null` quando non si sa.
   */
  internal fun onChanged(context: Context, what: List<String>, senderPackage: String? = null, done: () -> Unit) {
    if (isIsolatedProcess()) {
      done()
      return
    }
    val app = context.applicationContext
    scope.launch {
      try {
        // F8.72 · Il controllo del mittente dove Android lo permette: chi dice di essere un altro, non lo Store, non conta.
        if (senderPackage != null && !isStorePackage(app, senderPackage)) return@launch
        // F8.72 · Il cliente si crea qui, fuori dal filo principale, e non più nel `onReceive`.
        val c = client(app)
        notices.deliver(what) { batch ->
          c.onChanged(batch)
          // F10.8 · L'icona subito, prima di chiudere l'avviso: un processo svegliato dall'avviso può morire appena dopo.
          if (c.state.value !is AccountState.NoStore) {
            val icons = PampaAppIcons.of(app)
            if (icons.hasAliases) icons.request(PampaAppearance.layerOf(c.appearance.value).iconSet)
          }
        }
      } finally {
        done()
      }
    }
  }

  /**
   * F8.72 · Un mittente di cui fidarsi: uno dei pacchetti dello Store da provare (M9) con la firma di quest'app (M1), o
   * quest'app stessa (Android dice il mittente anche a chi si manda un avviso da sé).
   */
  internal fun isStorePackage(context: Context, packageName: String): Boolean {
    if (packageName == context.packageName) return true
    val cfg = config
    val probe = StoreLocator.systemProbe(context)
    val locator = StoreLocator(cfg, cfg.devBuild ?: StoreLocator.isDebuggable(context), probe)
    return packageName in locator.candidates() && probe.sameSignature(packageName)
  }
}

/**
 * L'avviso `dev.pampa.account.CHANGED` dello Store (`b\api.md` § 5.4). Esportato senza permesso di proposito: chiunque
 * può mandarlo, ma l'app non si fida del contenuto e rilegge dal provider.
 *
 * **F8.72 (K-09.4).** Un permesso sul ricevitore zittirebbe lo Store installato, che manda l'avviso senza permessi.
 * Quindi l'avviso resta un suggerimento, e costa poco:
 * - al più **una rilettura al secondo** dallo Store, qualunque sia il numero di avvisi ([AccountNoticeGate]); una raffica
 *   diventa una rilettura subito e una alla fine del secondo, coi `what` di tutti;
 * - da Android 14, se il mittente dice chi è (`BroadcastOptions.setShareIdentityEnabled`), un mittente che non è lo
 *   Store (pacchetto e firma) è ignorato prima di toccare lo Store;
 * - il cliente si crea fuori dal filo principale.
 */
class PampaAccountChangedReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != AccountProtocol.ACTION_CHANGED) return
    val what = intent.getStringArrayListExtra(AccountProtocol.EXTRA_WHAT)?.toList()
      ?: intent.getStringExtra(AccountProtocol.EXTRA_WHAT)?.split(',')
      ?: emptyList()
    val sender = if (Build.VERSION.SDK_INT >= 34) runCatching { sentFromPackage }.getOrNull() else null
    // Null fuori da una consegna del sistema (una prova che chiama `onReceive` a mano).
    val pending: PendingResult? = goAsync()
    PampaAccount.onChanged(context, what, sender) { pending?.finish() }
  }
}

/** R39.4 · Un pezzo di `engine-account` che serve solo agli altri moduli dell'engine: può cambiare senza avviso. */
@RequiresOptIn(message = "Serve solo ai moduli dell'engine: un'app usa PampaAccount.accountVisible", level = RequiresOptIn.Level.ERROR)
@Retention(AnnotationRetention.BINARY)
annotation class PampaAccountInternalApi

/**
 * R39.4 · Chi c'era l'ultima volta, in un file di preferenze minuscolo letto in modo sincrono (come il suggerimento del
 * tema, F8.72): la copia su DataStore arriva dopo il primo fotogramma. Dice chi era dentro ([AccountState.SignedIn]), o che
 * lo Store c'era e dentro non c'era nessuno ([AccountState.SignedOut]). **Non dice mai che l'account è aperto**: quello lo
 * sa solo una risposta viva. `null` se non si sa, se lo Store non c'era o se il file non si legge.
 */
internal object AccountHint {
  private const val FILE = "pampa_account_hint"
  private const val INSIDE = "inside"

  fun read(context: Context): AccountState? = runCatching {
    val p = prefs(context)
    when {
      !p.contains(INSIDE) -> null
      !p.getBoolean(INSIDE, false) -> AccountState.SignedOut
      else -> AccountState.SignedIn(
        AccountProfile(
          id = p.getString("id", null).orEmpty(),
          displayName = p.getString("displayName", null).orEmpty(),
          initials = p.getString("initials", null).orEmpty(),
          recovery = p.getBoolean("recovery", false),
          recoverySession = p.getBoolean("recoverySession", false),
        ),
      )
    }
  }.getOrNull()

  fun write(context: Context, state: AccountState) {
    val next = state.takeIf { it is AccountState.SignedIn || it is AccountState.SignedOut }
    if (read(context) == next) return
    runCatching {
      // Si riparte da vuoto: di chi è uscito non resta niente.
      val editor = prefs(context).edit().clear()
      if (next != null) editor.putBoolean(INSIDE, next is AccountState.SignedIn)
      if (next is AccountState.SignedIn) {
        editor.putString("id", next.profile.id)
          .putString("displayName", next.profile.displayName)
          .putString("initials", next.profile.initials)
          .putBoolean("recovery", next.profile.recovery)
          .putBoolean("recoverySession", next.profile.recoverySession)
      }
      editor.apply()
    }
  }

  private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

/**
 * R39.5 · E-321 · Chi raccoglie gli errori dei lavori che l'account fa da sé (all'avvio, agli avvisi, ai cambi dello Store).
 * Sono riletture: una che cade si rifà dopo, e non deve mai chiudere l'app.
 */
internal val AccountFailures = CoroutineExceptionHandler { _, error ->
  runCatching { Log.w("PampaAccount", "Un lavoro dell'account non è riuscito: ${FluidLogFailure.describe(error)}") }
}

/**
 * La copia locale su DataStore, un file per processo (`pampa_account.preferences_pb`).
 *
 * R39.5 · E-321 · **Un file rovinato** va accanto (`….rovinato-<ora>`) e la copia riparte: lo stato e l'aspetto li ridice lo
 * Store. Non li ridice nessuno, invece, i due segni dell'uscita da remoto ([AccountExits]): quale è già finita e quale è
 * rimasta a metà. Senza il primo lo Store, che ripete la sua ultima uscita finché qualcuno non rientra, farebbe rifare la
 * pulizia sui dati nuovi; senza il secondo un'uscita chiesta non si finirebbe mai. Per questo stanno anche in un secondo file.
 *
 * **Una copia vuota non dice «nessuna uscita».** Può esserlo senza che il gestore della corruzione lo sappia: zero byte per
 * DataStore sono un file buono, e un file che manca è uno mai nato. Quindi si legge sempre il segno più avanti fra i due
 * file, e leggere non ne toglie mai uno.
 */
internal class DataStoreAccountCache private constructor(
  private val store: DataStore<Preferences>,
  private val exits: AccountExits,
  private val file: File,
) : AccountCache {
  override suspend fun read(key: String): String? {
    val all = store.data.first()
    exits.learn(wiped = all[Wiped].asTime(), pending = all[Pending].asTime())
    return when (key) {
      Wiped.name -> maxOf(exits.wiped, all[Wiped].asTime()).takeIf { it > 0L }?.toString()
      Pending.name -> maxOf(exits.pending, all[Pending].asTime()).takeIf { it > 0L }?.toString()
      else -> all[stringPreferencesKey(key)]
    }
  }

  override suspend fun write(key: String, value: String?) {
    // Prima nel secondo file: se poi il disco non prende questo, un'uscita finita resta finita.
    when (key) {
      Wiped.name -> exits.learn(wiped = value.asTime())
      Pending.name -> exits.learn(pending = value.asTime())
    }
    store.edit {
      // E-318 · DataStore rilegge il file qui: «vuoto» può essere un errore del disco, e scriverci sopra lo perderebbe.
      if (it.asMap().isEmpty()) withContext(Dispatchers.IO) { requireNothingIn(file) }
      if (value == null) it.remove(stringPreferencesKey(key)) else it[stringPreferencesKey(key)] = value
    }
    if (key == Pending.name && value == null) exits.forgetPending()
    // Un'uscita da remoto finita toglie anche le copie rovinate: dentro c'era il nome di chi era entrato.
    if (key == Wiped.name && value != null) damagedCopiesOf(file).forEach { eraseFile(it) }
  }

  companion object {
    private val Wiped = stringPreferencesKey(PampaAccountClient.CACHE_WIPED)
    private val Pending = stringPreferencesKey(PampaAccountClient.CACHE_EXIT)

    @Volatile private var instance: DataStoreAccountCache? = null

    fun of(context: Context): DataStoreAccountCache = instance ?: synchronized(this) {
      instance ?: create(context.preferencesDataStoreFile("pampa_account"), AccountExits(context)).also { instance = it }
    }

    private fun create(file: File, exits: AccountExits): DataStoreAccountCache {
      val handler = ReplaceFileCorruptionHandler<Preferences> {
        setAsideDamaged(file)
        exits.restart()
        mutablePreferencesOf().apply {
          if (exits.wiped > 0L) this[Wiped] = exits.wiped.toString()
          if (exits.pending > 0L) this[Pending] = exits.pending.toString()
        }
      }
      val store = PreferenceDataStoreFactory.create(corruptionHandler = handler) {
        requireKnown(file)
        // Una copia che c'è ha sempre qualcosa dentro: zero byte sono una scrittura interrotta, e il gestore non lo sa.
        if (file.exists() && file.length() == 0L) exits.restart()
        file
      }
      return DataStoreAccountCache(store, exits, file)
    }

    private fun String?.asTime(): Long = this?.toLongOrNull() ?: 0L

    /**
     * La copia riparte. Se è di prima della R39.5 il secondo file non c'è, e di che cosa era finito non resta traccia. Conta la
     * regola: non si cancella niente senza una richiesta nuova. Le uscite fino a adesso valgono come finite, una dopo si fa.
     */
    private fun AccountExits.restart() {
      if (!known) learn(wiped = System.currentTimeMillis())
    }
  }
}

/**
 * R39.5 · E-321 · I due segni dell'uscita da remoto, in un file di preferenze minuscolo che resta quando la copia locale si
 * rovina o riparte da vuota ([DataStoreAccountCache]). Dentro ci sono due orari, niente di chi era entrato; 0 vuol dire mai.
 *
 * **Vanno solo avanti** ([learn]): un segno in meno farebbe cancellare dati nuovi, o dimenticare un'uscita chiesta. L'unico
 * che si toglie è quello dell'uscita rimasta a metà, e solo quando è finita ([forgetPending]).
 */
internal class AccountExits(context: Context) {
  private val prefs by lazy { context.getSharedPreferences("pampa_account_exits", Context.MODE_PRIVATE) }

  /** Falso finché la copia locale non si è letta almeno una volta con questa versione. */
  val known: Boolean get() = runCatching { prefs.getBoolean("known", false) }.getOrDefault(false)

  /** L'ultima uscita finita. */
  val wiped: Long get() = runCatching { prefs.getLong("wiped", 0L) }.getOrDefault(0L)

  /** L'ultima uscita vista. Conta solo se è dopo [wiped]. */
  val pending: Long get() = runCatching { prefs.getLong("pending", 0L) }.getOrDefault(0L)

  @Synchronized
  fun learn(wiped: Long = 0L, pending: Long = 0L) {
    if (known && wiped <= this.wiped && pending <= this.pending) return
    // `commit`: cambia poche volte in tutto per ogni uscita, e deve esserci anche se il processo muore subito dopo.
    runCatching {
      prefs.edit().putBoolean("known", true)
        .putLong("wiped", maxOf(wiped, this.wiped))
        .putLong("pending", maxOf(pending, this.pending))
        .commit()
    }
  }

  /** L'uscita rimasta a metà è finita. */
  @Synchronized
  fun forgetPending() {
    runCatching { prefs.edit().remove("pending").commit() }
  }
}
