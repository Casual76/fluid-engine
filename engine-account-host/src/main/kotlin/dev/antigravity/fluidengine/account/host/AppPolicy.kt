package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.host.custody.AppKeyPurpose
import dev.antigravity.fluidengine.account.host.custody.WorkKeyGrant

/**
 * La tabella delle app sul telefono (`b\architettura.md` § 2.3; contratto `Pampa-account\contract\v1\apps.json`): chi
 * può chiedere quale pubblico e quali ambiti, chi può avere i luoghi. Sta due volte, qui per rispondere offline
 * «non ammesso» e nel Worker (`src/apps.ts`), che è quella che conta. Tutte e due sono codice rivisto in git. Le
 * `capabilities` (F10.17) invece stanno solo qui, come i luoghi: riguardano il canale fra due app dello stesso telefono,
 * e il server non le usa.
 *
 * Il pacchetto di chi chiama lo dice il sistema (UID del Binder), mai l'app. Le varianti di sviluppo (`.debug`,
 * `.dev`) contano solo nelle build di sviluppo dello Store ([devBuild]).
 */
class AppPolicy(val apps: Map<String, AppEntry> = DEFAULT, val devBuild: Boolean = false) {

  /** Se l'app può avere i luoghi comuni: mai (MyCloud Gallery: la sua «casa» resta sua), o chiedendo all'utente. */
  enum class Places { NEVER, ASK }

  data class AppEntry(
    val packageName: String,
    val name: String,
    /** Pubblico → ambiti ammessi. Un'app senza pubblici ha solo identità e tema. */
    val audiences: Map<String, Set<String>>,
    val places: Places = Places.NEVER,
    val googleServices: Set<String> = emptySet(),
    /** F10.17 · Le capacità del canale dello Store che solo quest'app ha ([AccountChatCapabilities]); di solito nessuna. */
    val capabilities: Set<String> = emptySet(),
  )

  /** La voce di [packageName], tenendo conto delle varianti di sviluppo solo se [devBuild]. */
  fun entryFor(packageName: String): AppEntry? {
    apps[packageName]?.let { return it }
    if (!devBuild) return null
    val base = DEV_SUFFIXES.firstNotNullOfOrNull { s -> packageName.takeIf { it.endsWith(s) }?.removeSuffix(s) } ?: return null
    return apps[base]?.copy(packageName = packageName)
  }

  /** L'app può chiedere [audience] con [scopes]? Ambiti vuoti valgono «tutti quelli ammessi». */
  fun allows(packageName: String, audience: String, scopes: Set<String>): Boolean {
    val allowed = entryFor(packageName)?.audiences?.get(audience) ?: return false
    return allowed.containsAll(scopes)
  }

  /**
   * F10.17 · [packageName] ha [capability]? È **l'unico** controllo per ogni metodo `chat.*` e per la porta dei file
   * (M-18), da rifare a ogni chiamata col pacchetto che dice il sistema. Una figlia (`chat.files`, …) vale solo insieme
   * alla base `chat`. Le varianti di sviluppo, come sempre, solo se [devBuild].
   */
  fun allowsCapability(packageName: String, capability: String): Boolean {
    val mine = entryFor(packageName)?.capabilities ?: return false
    if (capability.startsWith(AccountChatCapabilities.METHOD_PREFIX) && AccountChatCapabilities.CHAT !in mine) return false
    return capability in mine
  }

  /** Le chiavi di lavoro da tenere pronte (`CustodyKeyring`): `sync.data` dà la chiave dell'app, `sync.backup` quella del backup. */
  fun workKeyGrants(installed: Collection<String>? = null): List<WorkKeyGrant> = apps.values
    .filter { installed == null || it.packageName in installed }
    .mapNotNull { e ->
      val sync = e.audiences["sync"].orEmpty()
      val purposes = buildSet {
        if ("sync.data" in sync) add(AppKeyPurpose.APP)
        if ("sync.backup" in sync) add(AppKeyPurpose.BACKUP)
      }
      purposes.takeIf { it.isNotEmpty() }?.let { WorkKeyGrant(e.packageName, it) }
    }

  companion object {
    val DEV_SUFFIXES = listOf(".debug", ".dev", ".e4")

    /** I pacchetti dello Store: il vero e quello di sviluppo (critica M9). */
    const val STORE = "com.pampa.store"
    const val STORE_DEBUG = "com.pampa.store.debug"

    /** Pampa Archive (F10.14): lo stesso pacchetto di `AiAssistPolicy` (F10.13), firmato con la chiave dello Store. */
    const val ARCHIVE = "dev.pampa.archive"

    /**
     * F8.63 (K-03 della tastiera) · Fluid Keyboard: lo stesso pacchetto di `AiAssistPolicy.KeyboardPackage`, firmato con la
     * chiave dello Store (anche la `.debug`, che vale solo con lo Store di sviluppo).
     */
    const val KEYBOARD = "dev.pampa.keyboard"

    private fun sync(vararg scopes: String) = mapOf("sync" to scopes.toSet())

    /** La tabella di partenza, uguale a `apps.json` del contratto v1 (una prova le confronta). */
    val DEFAULT: Map<String, AppEntry> = listOf(
      // F10.7 · `sync.data` per le copie della persona e della rubrica (raccolte `persona` e `rubrica`, cifrate con
      // K_com), così un telefono nuovo le ritrova: `apps.json` del server dalla F10.7.
      AppEntry(STORE, "Pampa Store", mapOf("sync" to setOf("sync.places", "sync.backup", "sync.data"), "persone" to setOf("persone"))),
      AppEntry("dev.pampa.pampanotes", "Pampa Notes", mapOf("notes" to setOf("notes.sync", "notes.share", "notes.relay", "notes.computer"))),
      AppEntry("dev.pampa.pampai", "PampAI", sync("sync.data", "sync.backup"), Places.ASK, setOf("calendar.events", "calendar.readonly")),
      AppEntry("dev.antigravity.classevivaexpressive", "ClasseViva Expressive", sync("sync.data", "sync.backup"), Places.ASK),
      AppEntry("dev.antigravity.fluidtransit", "Fluid Transit", sync("sync.data", "sync.backup"), Places.ASK),
      AppEntry("dev.pampa.fluidweather", "Fluid Weather", sync("sync.data", "sync.backup"), Places.ASK),
      AppEntry("dev.pampa.pampasounds", "Pampa Sounds", sync("sync.data", "sync.backup")),
      AppEntry("com.p2r3.convert", "Universal Converter", emptyMap()),
      AppEntry("dev.pampa.mycloudgallery", "MyCloud Gallery", emptyMap(), Places.NEVER),
      AppEntry("dev.pampa.fluidify", "Fluidify", sync("sync.backup")),
      // F10.17 (M-18, S7) · La Chat passa dal canale dello Store: le capacità `chat*` sono solo sue. Niente pubblico
      // `persone`: Mail non parla da sola col server delle persone e non ha chiavi (D-55; T10 del progetto
      // dell'account). Resta il suo backup (`sync.backup`).
      AppEntry("dev.pampa.mail", "Pampa Mail", sync("sync.backup"), capabilities = AccountChatCapabilities.ALL.toSet()),
      // F10.14 (E-01b di Pampa Archive, ACC-01) · le sue raccolte (`sync.data`: preferiti, etichette, elenco dei
      // server, mai le password) e i suoi backup (`sync.backup`). Niente luoghi né persone; la `.debug` solo con lo
      // Store di sviluppo, come le altre. `apps.json` del server dalla F10.14.
      AppEntry(ARCHIVE, "Pampa Archive", sync("sync.data", "sync.backup")),
      // F8.63 (K-03 della tastiera) · le sue parole e le sue scorciatoie (`sync.data`: le raccolte `keyboard.words` e
      // `keyboard.shortcuts`, gli spazi di `engine-sync`) e il backup delle impostazioni (`sync.backup`). Il server non
      // dichiara le raccolte una per una: con `sync.data` un'app ha le sue (tranne `places`, dello Store), ognuna solo
      // sua, dentro i 20 MB dell'app. L'aspetto comune lo legge come ogni app firmata dallo Store, anche fuori dalla
      // tabella. Niente luoghi, persone, Notes, Google. `apps.json` del server va aggiornato con la stessa riga.
      AppEntry(KEYBOARD, "Fluid Keyboard", sync("sync.data", "sync.backup")),
    ).associateBy { it.packageName }
  }
}
