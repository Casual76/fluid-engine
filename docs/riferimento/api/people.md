<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/people.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-people

_Generato sull'engine 4.0.1 da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-people/people/PeopleClient.kt`

- `object PeoplePolicy` — Le regole delle persone che non sono numeri del server. Ognuna è una costante sola, facile da cambiare.
  - `const val RENEWAL_DROPS_WORDS_VERIFICATION` — Dopo un rinnovo delle chiavi di un contatto, la verifica **a distanza** (quattro parole) è da rifare, come il numero di sicurezza di Signal (brief di F10.6). La verifica di persona (QR, vicinanza) resta: ha visto la radice. Con `false` resterebbe anche quella a distanza, perché le chiavi nuove sono firmate dalla radice già verificata.
  - `const val AUTO_ACCEPT_QR` — Un QR personale con la prova giusta fa entrare subito, come il `pairing_auto` dell'alpha: l'altro era lì.
  - `const val GREETING_MAX` — Il saluto di una richiesta: 280 caratteri al massimo (`progetto.md` § 3.6).
  - `const val PER_CALL` — Buste per chiamata verso una casella, e caselle per chiamata di gruppo (contratto `limits.people`).
  - `const val GROUP_PER_CALL`
  - `const val QR_TTL_MS` — Il QR personale vale 24 ore e una volta (contratto `people.inviteQr`).
- `class PeopleConfig(val storeVersion: String = OutEnvelope.MIN_STORE, val minStore: String = OutEnvelope.MIN_STORE, val renewalDropsWordsVerification: Boolean = PeoplePolicy.RENEWAL_DROPS_WORDS_VERIFICATION, val autoAcceptQr: Boolean = PeoplePolicy.AUTO_ACCEPT_QR, val chatSeals: Boolean = false)`
- `fun interface OutboxScheduler` — Quando riprovare la coda in uscita: lo Store la collega a WorkManager (`PeopleWork`), le prove a niente.
  - `fun requestFlush(delayMillis: Long)`
  - `companion object`
    - `val None`
- `sealed interface PeopleEvent` — Quello che il ritiro ha trovato, busta per busta. [n] è il numero della busta nella casella.
  - `val n: Long`
  - `data class Request(override val n: Long, val request: IncomingRequest) : PeopleEvent`
  - `data class Accepted(override val n: Long, val code: String) : PeopleEvent`
  - `data class Message(override val n: Long, val code: String, val thread: String, val payload: JsonObject, val messageId: String, val group: String? = null, val from: String = "") : PeopleEvent` — Un messaggio aperto. Da M-44 porta l'**autore verificato** ([from]: la casella da cui la busta è arrivata e con cui si è aperta, e nei gruppi anche la firma), il filo ([thread]) e l'id della busta ([messageId]): insieme sono l'identità della busta ([envelope]), su cui M-21 costruisce il riferimento. Il `mid` è dentro [payload] (`id`). Nei gruppi [payload] è il contenuto vero, già tolto dall'involucro firmato;
    - `val envelope: String get()`
  - `data class ChatKey(override val n: Long, val code: String, val epoch: Int) : PeopleEvent`
  - `data class WordsReady(override val n: Long, val code: String) : PeopleEvent`
  - `data class WordsChanged(override val n: Long, val code: String, val byThem: Boolean) : PeopleEvent` — Le parole con [code] sono cambiate: [byThem] se ha rinnovato lui, altrimenti ho rinnovato io.
  - `data class SpaceKeys(override val n: Long, val space: String, val owner: String) : PeopleEvent`
  - `data class FromMyDevices(override val n: Long, val payload: JsonObject) : PeopleEvent`
  - `data class RubricaSynced(override val n: Long, val code: String) : PeopleEvent`
  - `data class Detected(override val n: Long, val what: String) : PeopleEvent`
  - `data class TooNew(override val n: Long, val minStore: String) : PeopleEvent` — La busta chiede uno Store più nuovo (critica M2): la card «Aggiorna Pampa Store per vederlo».
  - `data class Unknown(override val n: Long, val from: String, val thread: String, val group: String?, val type: String?) : PeopleEvent` — F10.16 · M-44 · Un contenuto di un tipo che questo Store non conosce (anche riservato, arrivato prima del tempo), senza `q`: per Mail una voce `unknown` visibile («Aggiorna per vedere questo messaggio»). Mai una notifica dello Store per ogni busta. [from] è la casella verificata; [thread] il filo, vuoto per una CDXB.
  - `data class MyCopy(override val n: Long, val to: String, val payload: JsonObject, val group: String?) : PeopleEvent` — F10.16 · M-44 · La `copia` di un messaggio che ho mandato da un altro mio dispositivo: [to] è la casella o il gruppo.
  - `data class MyRead(override val n: Long, val to: String, val refs: List<ChatTypes.ReadRef>) : PeopleEvent` — F10.16 · M-44 · `letta-mia`: ho letto questi messaggi su un altro mio dispositivo.
  - `data class GroupIntegrity(override val n: Long, val group: String) : PeopleEvent` — F10.16 · M-44 · In questo gruppo 3 buste o stati scartati in un giorno: qualcuno prova a scrivere a nome di altri.
- `data class FlushReport(val sent: Int, val kept: Int, val undeliverable: List<String>, val offline: Boolean)` — Com'è andata la coda: quante buste sono partite, quante restano, e quelle che non arriveranno mai.
- `data class ChatDeliveryOutcome(val mid: String, val to: String, val state: State, val reason: String? = null, val until: Long? = null)` — F8.126 (M-20) · L'esito di una consegna di una busta della Chat ([OutboxItem.mid]). Il gestore della Chat lo scrive nel suo archivio **prima** che la busta lasci la coda in uscita (§ 3.1). [to] è la casella di chi riceve; [reason] e [until] come nella voce `status` di Mail (§ 1.6): `daily_limit` (con [until]), `recipient_full`, `offline` per chi aspetta;
  - `enum class State`
- `fun interface ChatDeliveryListener` — F8.126 · Chi ascolta gli esiti delle consegne della Chat. Si chiama dentro la coda in uscita, prima del salvataggio.
  - `fun onDeliveries(outcomes: List<ChatDeliveryOutcome>)`
- `fun interface ChatOutboxGuard` — F8.126b · **Il guardiano della coda in uscita della Chat**: lo Store lo mette in [PeopleClient.chatGuard] (il gestore della Chat, con `attach`). Il cliente lo chiama da sé **prima del primo svuotamento** di ogni avvio, anche quando lo sveglia WorkManager prima che Mail chiami qualcosa: rimette d'accordo l'archivio della Chat e la coda in uscita (§ 3.1) e toglie le buste che non devono partire (provvisorie, o con l'es…
  - `suspend fun beforeFlush(people: PeopleClient): Boolean`
- `class PeopleSnapshot internal constructor(val contacts: Map<String, Contact>, val requests: Map<Long, IncomingRequest>, val blocked: Set<String>)` — F8.126b · **Una fotografia ferma della rubrica**: i contatti, le richieste e i bloccati come erano all'ultimo salvataggio. Si legge senza serrature, anche mentre un ritiro o lo svuotamento aspettano la rete: il gestore della Chat la usa per la rubrica di Mail e per le conversazioni, senza mai vedere una mappa cambiata a metà.
  - `fun reachable(mailbox: String): Contact?` — Il contatto accettato e non bloccato con la casella [mailbox].
- `data class WordsView(val words: List<String>, val gem: ByteArray, val verified: Boolean, val notice: ContactNotice?)` — Le parole di una coppia, come le mostra la conversazione.
- `data class GroupInvite(val group: String, val token: String, val admin: PersonCard)` — Il QR di un gruppo, da proiettare in classe: 24 ore, 100 ingressi, un amministratore approva (F8.132: anche l'invito di un contatto, con l'`invito-gruppo`, porta questi tre campi). [admin] è la scheda di chi invita: la sua radice controlla il primo stato di chi entra (§ 3.8 punto 8).
- `class PeopleClient(val persona: PersonaStore, private val stateStore: PeopleStateStore, private val api: PeopleApi, val config: PeopleConfig = PeopleConfig(), private val clock: () -> Long = System::currentTimeMillis, private val scheduler: OutboxScheduler = OutboxScheduler.None)` — Le persone sul telefono (`d\server-e-chiavi.md` § 4–5 e § 10; `progetto.md` § 3.6–3.10). È lo Store che lo usa: tiene la persona, la rubrica e la casella, e parla col server con [api].
  - `val state: PeopleState get()` — Lo stato di adesso (rubrica, richieste, posta). Per leggere; si cambia solo dai metodi del client.
  - `fun identity(): PersonIdentity`
  - `fun contact(code: String): Contact?` — F8.126b · Dalla fotografia ([snapshot]): si legge anche mentre il cliente aspetta la rete.
  - `fun snapshot(): PeopleSnapshot` — F8.126b · La fotografia ferma della rubrica ([PeopleSnapshot]): contatti, richieste e bloccati dell'ultimo salvataggio. Non aspetta mai la rete; si rifà solo dopo un cambio.
  - `fun isVerified(code: String): Boolean` — Il contatto è verificato **adesso**? Di persona sì sempre; a distanza solo con le parole delle chiavi di oggi.
  - `suspend fun publish(findable: Boolean? = null)` — Pubblica (o aggiorna) la scheda. La prima volta apre la casella.
  - `suspend fun lookup(code: String, invite: String? = null): PersonCard` — La scheda di [code], controllata sul telefono: resta «da verificare» (critica S5).
  - `suspend fun request(card: PersonCard, greeting: String, via: ContactVia = ContactVia.CODE, invite: String? = null, qrProof: String? = null): Contact` — Manda una richiesta a [card]: la mia scheda, un saluto, il gettone per scrivermi, la chiave della conversazione e l'**impegno** delle parole. Il contatto resta in attesa finché non accetta.
  - `suspend fun newQr(): PersonQr` — Il mio QR personale: la scheda intera, un invito da 24 ore e un uso, e un segreto che resta qui.
  - `suspend fun requestFromQr(qr: PersonQr, greeting: String = ""): Contact` — Ho inquadrato il QR di qualcuno: la scheda è arrivata senza intermediari, quindi **verificata subito**. La richiesta porta il suo invito e la prova di aver visto il QR, così anche lui sa che sono io (critica S5).
  - `suspend fun accept(req: IncomingRequest): Contact` — Accetta una richiesta: il mio gettone per lui, e il mio nonce delle parole.
  - `suspend fun ignore(req: IncomingRequest)` — Ignora una richiesta: sparisce e basta, chi l'ha mandata non lo sa.
  - `suspend fun block(mailbox: String)` — Blocca: come togliere, più l'impronta della sua casella fra i bloccati. Lo scarto è silenzioso. Vale **subito** sul telefono, anche senza rete (R2, regola R6): le sue buste si scartano qui, e le impronte partono con la coda.
  - `suspend fun unblock(mailbox: String)`
  - `suspend fun remove(code: String)` — Togli: la mia casella dimentica il gettone che gli avevo dato. Lui tiene quello che ha già. Vale subito (R2).
  - `fun words(code: String): WordsView?` — Le parole con [code], se lo scambio con l'impegno è finito; altrimenti `null` («le parole arrivano fra poco»).
  - `suspend fun markWordsVerified(code: String)` — Le parole tornavano al telefono: [code] è verificato a distanza, per le chiavi di oggi.
  - `suspend fun dismissNotice(code: String)` — L'utente ha visto l'avviso delle parole cambiate.
  - `suspend fun sendMessage(code: String, payload: JsonObject, priority: EnvelopePriority = EnvelopePriority.HIGH, copyToMyDevices: Boolean = false): String` — Un messaggio (o una cosa condivisa) nella conversazione con [code]: una PMX1, chiusa adesso, in coda. Rende l'id della busta; il `mid` è dentro il contenuto ([ChatTypes]).
  - `suspend fun sendToMyDevices(payload: JsonObject)` — «I tuoi dispositivi» (scelta Q1): una CDXB a me stesso, che apre ogni mio dispositivo. Il server non tiene cronologie.
  - `fun stageChat(code: String, payload: JsonObject, mid: String?, priority: EnvelopePriority = EnvelopePriority.HIGH, read: Boolean = false): String` — F8.126 (M-20), F8.126b · Una busta della Chat per [code], **provvisoria** (§ 3.1, § 1.2): si chiude adesso, entra nella coda in uscita col suo [mid] scritto accanto e si salva, ma **lo svuotamento non la vede** finché il gestore della Chat non passa il punto d'uscita e non la conferma ([commitStaged]); se il lavoro si butta se ne va ([dropStaged]). Non aspetta mai la rete: tiene solo la serratura breve.
  - `fun stageGroupChat(groupId: String, payload: JsonObject, mid: String, to: Set<String>? = null): List<String>` — F8.132 · Passo 5 · Un messaggio della Chat al gruppo [groupId], **provvisorio** come [stageChat]: l'involucro firmato una volta sola, poi una PMX1 per ogni membro (io escluso) con la chiave dell'epoca di adesso e il suo gettone, ognuna col [mid] accanto (gli esiti arrivano per destinatario). [to]: solo queste caselle (Riprova, per chi non l'ha avuto). Una busta oltre il tetto non fa entrare niente.
  - `fun dropChatTo(mid: String, to: String): Int` — F8.132 · Passo 5 · Toglie dalla coda in uscita la busta di [mid] per [to] (un membro tolto: la consegna si annulla).
  - `fun stageToMyDevices(payload: JsonObject, read: Boolean = false): String` — F8.126b · Un contenuto della Chat per i miei altri dispositivi (`copia`, `letta-mia`: § 3.3), **provvisorio** come [stageChat]: una CDXB a me stesso, a priorità normale. Ridà l'id della busta nella coda in uscita. [read]: è una `letta-mia` (conta nel tetto di [trimReadEnvelopes]).
  - `fun commitStaged(ids: Collection<String>)` — F8.126b · Le buste provvisorie [ids] diventano spedibili (il gestore ha passato il punto d'uscita e ha scritto il suo archivio): da qui lo svuotamento le vede, e il primo tentativo parte fuori dalla chiamata ([OutboxScheduler.requestFlush]).
  - `fun dropStaged(ids: Collection<String>): Int` — F8.126b · Toglie le buste **provvisorie** [ids] (un lavoro buttato prima del punto d'uscita). Quelle già confermate restano.
  - `fun stagedChat(): Set<String>` — F8.126b · Gli id di tutte le buste provvisorie (la riconciliazione all'avvio le toglie: nessuna ha passato il punto d'uscita).
  - `suspend fun queueToMyDevices(payload: JsonObject): String` — Un contenuto della Chat per i miei altri dispositivi, **subito spedibile** (mai provvisorio: la riconciliazione non lo tocca). Per gli altri miei dispositivi delle prove; il gestore della Chat passa dal punto d'uscita.
  - `fun chatOutbox(): Set<String>` — F8.126 · I `mid` della Chat che hanno buste **spedibili** nella coda in uscita (la riconciliazione all'avvio, § 3.1).
  - `fun chatOutboxTo(): Map<String, Set<String>>` — F8.132b · Per ogni `mid` della Chat, le caselle che hanno ancora una busta **spedibile** in coda (gli invii di gruppo).
  - `fun chatOutboxAndLost(): Pair<Map<String, Set<String>>, Set<String>>` — F8.132e · Sol C3, Neon § 3 · [chatOutboxTo] e gli id delle buste di gruppo date per perse ([lostGroup]) nella stessa fotografia: la riconciliazione chiude queste ultime e poi le toglie ([dropLostGroup]).
  - `fun dropLostGroup(ids: Set<String>)` — F8.132e · Toglie da [lostGroup] solo le voci [ids] (già chiuse dalla riconciliazione); quelle entrate dopo restano.
  - `fun hasQueuedChat(mid: String, to: String): Boolean` — F8.132e · Una busta della Chat di [mid] per [to] è nella coda in uscita (anche provvisoria).
  - `fun dropChat(mid: String): Int` — F8.126 · Toglie dalla coda in uscita le buste di [mid] non ancora partite (spedibili o provvisorie).
  - `fun trimReadEnvelopes(keep: Int): Int` — F8.126b · Le buste delle letture (`letta` all'altro, `letta-mia` ai miei dispositivi) ancora in coda: oltre [keep] si tolgono le più vecchie (senza rete si accumulerebbero; una `letta` più nuova dice comunque l'ultima).
  - `suspend fun flush(): FlushReport` — Riprova le buste in coda. Senza rete o con l'accesso da rinnovare, le buste aspettano. Un rifiuto definitivo le toglie.
  - `suspend fun onBell(): List<PeopleEvent>` — Il campanello (o il canale aperto) ha suonato: ritira, apre, e riprova la coda.
  - `suspend fun pickup(): List<PeopleEvent>` — Il ritiro di questo dispositivo: prende tutto dopo il suo punto, lo apre e lo controlla, poi conferma fin dove è arrivato, così la casella può cancellare ciò che tutti i dispositivi hanno preso. Ogni cosa che non torna è un [PeopleEvent.Detected]: il telefono non la usa.
  - `suspend fun rotateWork(): PersonIdentity` — «Perso o rubato», o i sei mesi (`d\server-e-chiavi.md` § 3): chiavi di lavoro nuove firmate dalla stessa radice, scheda nuova, e per ogni contatto una chiave nuova della conversazione con un impegno nuovo delle parole. Il telefono rubato, già fatto uscire, non apre niente di ciò che arriva dopo. Serve la radice: a telefono sbloccato.
  - `suspend fun groupMessage(groupId: String, payload: JsonObject, copyToMyDevices: Boolean = false, flush: Boolean = true, to: Set<String>? = null): String` — Un messaggio al gruppo: una PMX1 per ogni membro, ognuna con le due caselle nei dati associati.
  - `fun exportRubrica(accountId: String, epoch: Int, kRubrica: ByteArray, version: Long): String` — La rubrica chiusa per il server sotto `K_com(rubrica)` all'epoca [epoch] (`b\chiavi.md` § 12): i contatti coi gettoni e le conversazioni, i bloccati, i gruppi e gli spazi. Un telefono nuovo, o un altro dispositivo dopo un «perso o rubato», la riprende con [importRubrica] insieme alla persona. Dati associati `accountId|com.pampa.store|rubrica|contatti|<versione>`.
  - `val rubricaRestarted: Boolean get()` — R39.5 · IA-1 · Lo stato delle persone su questo telefono non si apriva più ed è ripartito da vuoto ([PeopleStateStore.setAside]), e la copia del server non è ancora stata ripresa. Vale anche dopo un riavvio. Lo Store chiama [importRubrica]; finché è vero [exportRubrica] non copre la copia buona.
  - `suspend fun acceptRestartedRubrica()` — R39.5 · IA-1 · La persona ha scelto di ripartire dalla rubrica di questo telefono, perché la copia del server non si può più aprire (per esempio dopo «Ricomincia»): da qui [exportRubrica] la può coprire. **Mai da soli**: solo dopo una risposta della persona.
  - `suspend fun importRubrica(accountId: String, field: String, version: Long, keyFor: (Int) -> ByteArray?)` — Riprende la rubrica dalla copia del server. Quello che c'è già sul telefono e non è nella copia resta.
  - `companion object`
    - `fun newer(a: String, b: String): Boolean` — [a] è una versione più nuova di [b]? `1.2.0` contro `1.10.0`, numero per numero.

## `engine-people/people/PeopleState.kt`

- `enum class ContactVia(val wire: String)` — Come una persona è entrata in rubrica (`progetto.md` § 3.6): di persona è verificata subito, a distanza no.
- `enum class VerifyMethod(val wire: String)` — Come è stata verificata: di persona (QR, vicinanza: la chiave intera) o con le quattro parole al telefono.
- `data class Verification(val method: VerifyMethod, val myEpoch: Int, val theirEpoch: Int, val at: Long)` — La verifica, con le epoche di lavoro dei due quando è stata fatta.
- `data class WordsExchange(val committer: Boolean, val myEpoch: Int, val theirEpoch: Int, val myNonce: ByteArray, val theirCommit: ByteArray? = null, val theirNonce: ByteArray? = null, val revealed: Boolean = false)` — Lo scambio delle quattro parole con l'impegno (rapporto F10.6, il «compleanno»). Chi comincia ([committer]) tiene il suo nonce e manda solo l'impegno; chi risponde manda il suo nonce; poi chi ha cominciato rivela il suo. Le parole si possono mostrare solo quando ci sono i due nonce ([ready]). Vale per la coppia di epoche [myEpoch] e [theirEpoch]: a un rinnovo ne comincia uno nuovo.
  - `val ready: Boolean get()`
- `enum class ContactNotice(val wire: String)` — Quello che la conversazione deve dire, una volta, finché l'utente non l'ha visto.
- `data class Contact(val card: PersonCard, val theirToken: String?, val myToken: String, val chatId: String, val chatKeys: Map<Int, ByteArray>, val chatEpoch: Int, val via: ContactVia, val verification: Verification? = null, val words: WordsExchange? = null, val notice: ContactNotice? = null, val nickname: String? = null, val addedAt: Long = 0, val lastActivity: Long = 0)` — Un contatto della rubrica (`d\persone-e-sintonia.md` § 4.1): la sua scheda, i due gettoni di consegna, la conversazione a epoche, come è entrato, se e come è verificato. La rubrica sta in classe consegna; la copia per gli altri tuoi dispositivi viaggia in una CDXB a te stesso.
  - `val code: String get()`
  - `val name: String get()`
  - `val accepted: Boolean get()`
- `data class IncomingRequest(val n: Long, val card: PersonCard, val greeting: String, val token: String, val chatId: String, val chatKey: ByteArray, val via: String?, val invite: String?, val wordsCommit: ByteArray?, val qrProof: String?, val at: Long)` — Una richiesta arrivata, da accettare, ignorare o bloccare. Porta solo la scheda e un saluto.
- `data class GroupMember(val name: String, val code: String, val mailbox: String, val root: String, val enc: String, val sign: String, val workEpoch: Int, val token: String, val sig: String? = null, val keysAt: Int = 0, val older: Map<Int, String> = emptyMap())` — Un membro di un gruppo come lo conosce l'amministratore: niente codice da mostrare agli altri (P3).
- `data class PeopleGroup(val id: String, val name: String, val admin: String, val epoch: Int, val keys: Map<Int, ByteArray>, val members: Map<String, GroupMember>, val myToken: String)`
- `data class GivenInvite(val token: String, val kind: String, val group: String? = null, val qrSecret: ByteArray? = null, val expiresAt: Long = 0)` — Un invito che ho dato io (QR, link, gruppo): solo io so che è mio. Il segreto del QR non va mai al server.
- `data class OutboxItem(val id: String, val envelope: OutEnvelope, val group: Boolean, val attempts: Int, val notBefore: Long, val createdAt: Long, val label: String, val mid: String? = null, val staged: Boolean = false, val chat: Boolean = false)` — Una busta già chiusa e firmata nella coda in uscita (critica M3): si riprova da sola, senza chiavi.
  - `val forChat: Boolean get()` — F8.126c · Una busta della Chat: col `mid` (anche quelle di prima di F8.126c) o segnata [chat].
- `data class InboxItem(val id: String, val app: String, val from: String, val kind: String, val title: String, val payload: JsonObject, val at: Long, val thread: String, val notified: Boolean = false, val hidden: Boolean = false, val replies: List<JsonObject> = emptyList(), val inReplyTo: String? = null)` — Una cosa arrivata per un'app (`share.received`): già aperta dallo Store, con chi la manda e quando. [app] è il pacchetto che la deve mostrare; [payload] è quello che l'app ha preparato (link, copia, oggetto vivo).
- `class PeopleState` — Tutto quello che lo Store sa delle persone, tranne la persona (che sta in [PersonaStore]): la rubrica, le richieste, i bloccati, i gruppi, gli inviti, la coda in uscita, il punto di ritiro di questo dispositivo, le cose arrivate per le app. Un file solo, chiuso in classe consegna.
  - `val contacts`
  - `val requests`
  - `val blocked`
  - `val groups` — I gruppi come li usano i messaggi (chiavi delle epoche, membri coi gettoni). F8.132: li scrive `PeopleGroups` dall'ultimo atto valido della fila; lo stato del gruppo non viaggia più in una busta.
  - `val invites`
  - `val outbox`
  - `val inbox`
  - `val seenMessages` — Gli id dei messaggi già presi (PMX1): lo stesso messaggio non entra due volte.
  - `val mutedInApps` — I dispositivi che non mostrano più «Da X» in un'app: `app|codice`.
  - `val undispatched` — Le consegne del ritiro ancora da smistare alle app (R1): le cose condivise, «I tuoi dispositivi», le richieste e le buste per uno Store più nuovo ([forApps]). Il ritiro le scrive nello stesso salvataggio del cursore e degli id visti, e `PeopleDispatcher` le toglie nello stesso salvataggio della posta: un errore alla pagina dopo, la scadenza del campanello o un riavvio a metà non le perdono.
  - `val spaces` — Gli spazi condivisi di cui ho la chiave (`SharedSpaces`), così come arrivano: id → stato.
  - `var cursor: Long`
  - `var rubricaVersion: Long`
  - `var deviceTag: String` — Un nome casuale di questo dispositivo: le buste a me stesso che ho mandato io non le riapplico.
  - `var appSalt: String` — Il sale degli id della fila delle persone: ogni app vede id suoi, che non valgono in un'altra app.
  - `fun toJson(): JsonObject`
  - `companion object`
    - `fun fromJson(o: JsonObject): PeopleState`
    - `fun contactJson(c: Contact): JsonObject`
    - `fun contact(o: JsonObject): Contact`
    - `fun memberJson(m: GroupMember): JsonObject` — Un membro come viaggia nello stato `gruppo`: da M-44 con [GroupMember.sig] (contratto `people.chat`).
    - `fun member(o: JsonObject)`
    - `fun groupStateJson(g: PeopleGroup): JsonObject` — Lo stato `gruppo` di M-44 (`group`, `name`, `epoch`, `keys`, `members` con `sig`). F8.132: non viaggia più in una busta (lo stato vero è l'atto della fila); resta per i vettori di M-44, che non cambiano.
- `class PeopleStateStore(private val file: File, private val vault: PersonVault)` — Il file dello stato delle persone, chiuso in classe consegna ([PersonKeyRole.WORK]).
  - `fun load(): PeopleState`
  - `fun save(state: PeopleState)` — Scrive [state] in un colpo solo (file nuovo, poi rinomina). F8.126c: se non riesce, la memoria torna a quella del disco (alla lettura dopo): un cambio non scritto non vale, come nell'archivio della Chat. Chi aveva cambiato lo stato in memoria riceve l'errore.
  - `fun reload(): PeopleState` — Rilegge dal disco: un altro processo (il campanello in sottofondo) può averlo cambiato.
  - `fun wipe()`

## `engine-people/people/PeopleWork.kt`

- `interface PeopleWorkHost` — Lo Store che tiene le persone: di solito la sua `Application`. Il lavoro di WorkManager parte anche a Store chiuso, in un processo nuovo, e chiede qui il client (`null` se la persona non c'è ancora o nessuno è entrato).
  - `fun peopleClient(): PeopleClient?`
  - `fun peopleGroups(): PeopleGroups?` — F8.132b · Il motore dei gruppi della persona di [peopleClient] (`null` se lo Store non ha i gruppi accesi). Con il motore, la coda in sottofondo passa da `PeopleGroups.flush`: le PMX1 di un gruppo partono solo dopo aver riletto la sua fila (§ 3.8 punto 7). Senza, i messaggi dei gruppi aspettano il giro del motore nello Store.
- `class PeopleOutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params)` — La coda in uscita in sottofondo (critica M3): manda le buste già chiuse e firmate. Senza rete chiede di riprovare (WorkManager riparte quando la rete torna, con pause crescenti); quello che resta per un tetto o una casella piena lo riprende il lavoro successivo, che la coda stessa chiede all'ora giusta. Non apre mai la radice: col telefono in tasca va come a telefono sbloccato (Q7 A).
- `object PeopleWork` — L'[OutboxScheduler] con WorkManager: un lavoro unico ([UNIQUE]) con la rete come vincolo.
  - `const val UNIQUE`
  - `val constraints: Constraints`
  - `fun request(context: Context, delayMillis: Long)` — Chiede di riprovare la coda fra [delayMillis]; l'ultima richiesta sostituisce quella in attesa.
  - `fun scheduler(context: Context): OutboxScheduler` — Lo scheduler da passare a [PeopleClient].

## `engine-people/people/Persona.kt`

- `enum class PersonKeyRole` — Le due classi della custodia per la persona (`b\chiavi.md` § 3.3 e § 12; Q7, risposta A di Alessio): - [ROOT], la radice Ed25519: classe **madre**, aperta solo a telefono sbloccato. Serve solo per le cose rare: firmare la scheda e le chiavi di lavoro nuove; - [WORK], le chiavi di lavoro, la rubrica e la posta: classe **consegna**, aperta dal primo sblocco.
- `interface PersonVault` — La cassaforte della persona. Lo Store la collega alla sua custodia (`CustodyVault` di `engine-account-host`), con [PersonKeyRole.ROOT] nella classe di `CustodyKeyKind.PERSON_ROOT` e [PersonKeyRole.WORK] in quella di `CustodyKeyKind.WORK_KEYS`: la classe di ogni chiave resta una costante sola, `KeyClassPolicy`. Pampa Mail non la usa: non ha la persona.
  - `fun seal(role: PersonKeyRole, plaintext: ByteArray, aad: ByteArray): ByteArray`
  - `fun open(role: PersonKeyRole, sealed: ByteArray, aad: ByteArray): ByteArray` — Apre ciò che ha chiuso [seal]. [PersonLockedException] se la classe è chiusa, [java.io.IOException] per errori temporanei, [java.security.UnrecoverableKeyException] se la chiave è persa, [dev.antigravity.fluidengine.account.crypto.PampaCryptoException] se il cifrato è corrotto.
- `class PersonLockedException(message: String = "la custodia della persona è chiusa") : Exception(message)` — La classe che serve è chiusa: la radice a telefono bloccato, o tutto prima del primo sblocco. Si riprova dopo.
- `class PersonIdentity(val card: PersonCard, val works: Map<Int, WorkKeys>)` — Chi sono, per le persone: la scheda e le chiavi di lavoro di ogni epoca. Niente radice: si legge anche in tasca.
  - `val work: WorkKeys get()`
  - `val code: String get()`
  - `val mailbox: String get()`
- `class PersonaStore(private val dir: File, private val vault: PersonVault, private val clock: () -> Long = System::currentTimeMillis)` — La persona sul telefono (`d\server-e-chiavi.md` § 3; `b\chiavi.md` § 12). Nasce la prima volta che apri «Persone» o condividi con qualcuno ([create], `progetto.md` § 3.5): prima di allora non esiste e non si pubblica niente (R3).
  - `val exists: Boolean get()` — C'è una persona su questo telefono? Non apre niente. R39.5 · IA-1 · «No» solo se il file di sicuro non c'è: se il disco non sa rispondere è «sì», e [identity] darà l'errore invece di lasciar nascere un'altra persona.
  - `fun create(name: String, mineral: ByteArray = PampaCrypto.random(16)): PersonIdentity` — La persona nuova: radice, chiavi di lavoro dell'epoca 1, scheda firmata. Serve la classe madre.
  - `fun identity(): PersonIdentity?` — La persona di questo telefono; [PersonLockedException] prima del primo sblocco, `null` se di sicuro non c'è, [IOException] se il disco non risponde (R39.5 · IA-1).
  - `fun root(): Ed25519Key` — La radice; [PersonLockedException] a telefono bloccato. Solo per firmare.
  - `fun rename(name: String): PersonIdentity` — Il nome nuovo (scelto nello Store): scheda nuova, stessa radice.
  - `fun rotateWork(): PersonIdentity` — «Perso o rubato», o i sei mesi: chiavi di lavoro nuove firmate dalla radice, all'epoca dopo. Le vecchie si tengono per aprire le buste già arrivate; quelle che arrivano dopo sono per le nuove, che il telefono rubato non ha.
  - `fun wipe()` — Uscita, uscita da remoto o eliminazione: via la persona da questo telefono. Il server la tiene sotto `K_com`.
  - `fun exportSealed(accountId: String, epoch: Int, kPersona: ByteArray, version: Long): String` — La persona chiusa per il server sotto `K_com(persona)` all'epoca [epoch] della chiave dei dati: così un telefono nuovo, che apre la chiave dei dati con una porta, ritrova anche la persona (`b\chiavi.md` § 12: le private sono protette dalle stesse porte). È la busta del contratto `{ v, e, alg, n, c }`, coi dati associati `accountId|com.pampa.store|persona|chiavi|<versione>`.
  - `fun importSealed(accountId: String, field: String, version: Long, keyFor: (Int) -> ByteArray?): PersonIdentity` — Ritrova la persona dalla copia del server (telefono nuovo, o un altro dispositivo dopo un «perso o rubato»).
  - `companion object`
    - `const val STORE_PACKAGE` — Il pacchetto dello Store nei dati associati delle copie della persona e della rubrica.

## `engine-people/people/chat/PeopleChatArchive.kt`

- `data class PeopleChatLimits(val queueItems: Int = 10_000, val queueBytes: Long = 20_000_000, val queueDays: Int = 30, val maxGaps: Int = 100)` — I tetti della coda di Mail nello Store (§ 3.2). Si cambiano solo nelle prove.
- `class PeopleChatArchive(private val dir: File, private val vault: PersonVault, private val newId: () -> String = { PampaBase64.encode(PampaCrypto.random(16)) })` — F8.126 (M-20) · **L'archivio della Chat nello Store** (§ 3.2): un file per account, fuori dallo stato delle persone (che si riscrive tutto a ogni salvataggio), chiuso con la cassaforte della persona come quello ([PersonKeyRole.WORK]): dentro ci sono i messaggi che aspettano Mail.
  - `fun forgetMemory()` — Lo Store riparte: la memoria si perde, il disco resta.
  - `fun wipe(accountId: String)` — Uscita dall'account (o dati cancellati): la coda e le impostazioni di quell'account se ne vanno. F8.126b: anche la copia di passaggio (`.vecchio`) e i file messi da parte (`.rotto-*`).

## `engine-people/people/chat/PeopleChatGrants.kt`

- `enum class ChatGrantWire(val wire: String)` — Lo stato del sì dell'utente alla Chat, come lo vede Mail in `chat.hello` (§ 1.2).
- `interface ChatGrantsSeal` — F8.126b · **Come si chiude il file dei permessi sul disco** (`chat-permessi.json`). Lo Store vero lo chiude con la **sua** cassaforte (una chiave del Keystore dello Store), **non** con quella della persona: il sì deve restare anche a «Ricomincia» e a un'uscita dall'account, quando la persona cambia o si chiude. Di serie, per le prove, il file è in chiaro ([Plain]).
  - `fun seal(plain: ByteArray): ByteArray`
  - `fun open(sealed: ByteArray): ByteArray`
  - `companion object`
    - `val Plain: ChatGrantsSeal` — In chiaro: solo per le prove.
- `data class ChatPrefs(val receipts: Boolean = true, val typing: Boolean = true, val presence: Boolean = true, val mailAlerts: Boolean? = null)` — F8.126b · **Le scelte della Chat che valgono per l'account** (§ 1.4): le conferme di lettura, «sta scrivendo», la presenza e la riserva delle notifiche di Mail. Stanno accanto al sì, fuori dalla coda: restano a «Ricomincia» e a un'uscita e un rientro con lo stesso account. Le conversazioni in silenzio (`quiet`) invece sono della coda, e ripartono con lei.
- `class PeopleChatGrants(private val file: File, private val newG: () -> String = { PampaBase64.encode(PampaCrypto.random(16)) }, private val seal: ChatGrantsSeal = ChatGrantsSeal.Plain)` — F8.126 (M-20, parte dell'engine di M-45) · **Il sì dell'utente alla Chat e il numero del permesso `g`** (§ 1.2).
  - `val lock` — La serratura unica del permesso (§ 1.2, punto 1). Rientrante: un punto d'uscita può chiamare un cambio.
  - `data class Grant(val state: ChatGrantWire, val g: String?)` — Il permesso di adesso per Mail: lo stato e, solo se il sì vale, `g`.
    - `val granted: Boolean get()`
  - `fun current(who: ChatSignIn, pkg: String, installedAt: Long?, persona: String?): Grant` — Il permesso di [pkg] per l'account [who], alla sua installazione [installedAt]. Se dall'ultima volta l'ingresso o la persona sono cambiati, `g` cambia qui (dentro la serratura) e il cambio si scrive.
  - `fun granted(accountId: String): Map<String, Long>` — F8.126 · I pacchetti che hanno il sì per [accountId], con l'installazione in cui l'hanno avuto: l'avviso `chat` di una voce nuova va solo a loro (§ 1.7).
  - `fun give(who: ChatSignIn, pkg: String, installedAt: Long, persona: String? = null): Unit` — L'utente ha detto sì (pagina `chat.request`, M-45): `g` nuovo.
  - `fun deny(who: ChatSignIn, pkg: String, installedAt: Long): Unit` — L'utente ha detto no: nessun `g`. Mail non richiede da sola.
  - `fun revoke(accountId: String, pkg: String): Unit` — Il sì tolto dalla pagina dell'account nello Store: da qui `not_granted`, e Mail vede `denied`.
  - `fun forgetG(accountId: String): Unit` — F8.126b · Uscita dall'account [accountId]: ogni `g` di quell'account non vale più, subito (il sì resta, e al rientro il `g` è nuovo).
  - `fun prefs(accountId: String): ChatPrefs` — F8.126b · Le scelte della Chat di [accountId] (di serie, se Mail non ne ha mai dette).
  - `fun setPrefs(accountId: String, value: ChatPrefs): Unit` — F8.126b · Le scelte nuove di [accountId], scritte subito.
  - `fun wipe(): Unit` — Dati dello Store cancellati: ogni sì se ne va, con le scelte.

## `engine-people/people/chat/PeopleChatHost.kt`

- `data class ChatSignIn(val accountId: String, val signIn: String)` — F8.126 (M-20) · Chi è dentro lo Store adesso, per il gestore della Chat.
- `class ChatSession(val who: ChatSignIn, val people: PeopleClient?)` — F8.126b · **Chi è dentro adesso, letto in una volta sola** (§ 1.2): l'account col segno dell'ingresso ([who]) e il cliente della sua persona ([people], `null` se la persona non c'è ancora). Il gestore non legge mai l'account e la persona in due momenti diversi: un'uscita o un cambio di account fra le due letture darebbe una coppia che non c'è mai stata.
- `data class ChatPush(val state: ChatPushState, val why: String? = null)` — Il campanello dello Store per `chat.hello` (§ 1.8): `fcm`, `polling`, `degraded` col motivo, o `off`.
- `interface PeopleChatHost` — F8.126 (M-20) · **La porta del gestore della Chat verso lo Store**: quello che il gestore non sa da solo. Lo Store vero la scrive sopra la sua sessione (`AccountSession`), il suo `PeopleClient` e Android; le prove sopra il banco.
  - `fun signedIn(): ChatSignIn?` — L'account dentro adesso, o `null` (controllo 4 del § 1.2: `signed_out`).
  - `fun people(): PeopleClient?` — Il cliente delle persone dell'account di adesso, o `null` se la persona non è ancora stata creata (`no_people`).
  - `fun session(): ChatSession?` — F8.126b · L'account, l'ingresso e la persona di adesso **in una lettura sola** ([ChatSession]). Lo Store vero la scrive sopra un'unica lettura della sua sessione (lo stato dell'account e il cliente delle persone presi insieme). Di serie legge [signedIn] e poi [people]: va bene solo dove i due non cambiano fra una lettura e l'altra (le prove).
  - `fun installedAt(packageName: String): Long?` — L'ora d'installazione di [packageName] che dà Android (`PackageInfo.firstInstallTime`), o `null` se non c'è. Il sì dell'utente vale solo per l'installazione in cui è stato dato (§ 1.2).
  - `fun locked(): Boolean` — Il telefono non è ancora stato sbloccato dall'accensione: le chiavi di consegna sono chiuse (`locked`).
  - `fun push(): ChatPush` — Il campanello dello Store (M-49). Senza il suo stato vero, `fcm`.
  - `fun storeAlerts(): Boolean` — Lo Store ha il permesso di notifica di Android (la riserva del § 5.2).
  - `fun otherDevices(): Int` — Quanti altri miei dispositivi ha l'account.
  - `fun live(): Boolean` — C'è adesso il canale aperto col server (`chat.attach` → `live`).
  - `fun appName(packageName: String): String?` — F8.126 · Il nome di [packageName] da mostrare nella card di una cosa condivisa («Una cosa condivisa da Pampa Notes», § 1.6): quello della tabella delle app dello Store. Senza nome la card non entra nella Chat (la cosa arriva all'app come sempre).
  - `fun notify(packageName: String, what: String)` — L'avviso `CHANGED` col solo [what] (`chat`), **solo** a [packageName] (§ 1.7): mai col giro della sessione. Lo Store vero usa `AppNotifier.notifyApp`. Si chiama fuori dalla serratura del permesso.
  - `fun now(): Long` — L'ora di adesso.
  - `fun groupsDue()` — F8.132 · Passo 5 · Un gesto dei gruppi di Mail è entrato nel motore dei gruppi, o chiede la rete (un invito, il QR, un ingresso): lo Store fa girare il motore appena può (`PeopleGroups.sync`), fuori dalla chiamata, e poi chiama `PeopleChatMethods.groupsChanged`.

## `engine-people/people/chat/PeopleChatMethods.kt`

- `enum class PeopleChatPoint` — I punti di una chiamata dove le prove del contratto mettono un guasto (M-47, punto 4). Lo Store vero non li usa.
- `fun interface PeopleChatProbe` — F8.126 · Una sonda nei punti di una chiamata, solo per le prove del contratto (i guasti di M-47).
  - `fun at(method: String, point: PeopleChatPoint)`
  - `companion object`
    - `val None`
- `data class PeopleChatOptions(val contract: IntRange = 1..1, val types: IntRange = 1..1, val limits: PeopleChatLimits = PeopleChatLimits(), val groups: Boolean = false, val seals: Boolean = false)` — Quello che lo Store dice di sé in `chat.hello` e che le prove possono cambiare (uno Store più nuovo o più vecchio).
  - `fun copy(contract: IntRange = this.contract, types: IntRange = this.types, limits: PeopleChatLimits = this.limits, groups: Boolean = this.groups): PeopleChatOptions` — **DEPRECATO: La firma della R35, per i binari già compilati: usa copy con seals**
- `class PeopleChatMethods(private val host: PeopleChatHost, private val grants: PeopleChatGrants, private val archive: PeopleChatArchive, private val options: PeopleChatOptions = PeopleChatOptions(), private val probe: PeopleChatProbe = PeopleChatProbe.None) : AccountChatMethods` — F8.126 (M-20) · **Il gestore vero della Chat nello Store**: risponde ai metodi `chat.*` che il provider gli passa, con le stesse forme del motore finto di `engine-account-testing` (M-47) e le regole del contratto (`progetto-canale-chat.md` di Pampa Mail, § 1).
  - `fun attach(people: PeopleClient)` — F8.126b · **Collega il gestore al cliente delle persone** [people], quando lo Store lo crea (anche in un processo svegliato da WorkManager, prima di ogni svuotamento): - gli esiti delle consegne ([deliveries]) in `PeopleClient.chatDeliveries`;
  - `fun detach(people: PeopleClient)` — Stacca i motori e i callback installati su questo cliente.
  - `suspend fun reconcile()` — **La riconciliazione dei due archivi** (§ 3.1) per l'account e la persona di adesso. La fa il guardiano della coda prima del primo svuotamento ([attach]), e il gestore alla prima chiamata con un archivio nuovo; lo Store può chiamarla anche da sé. - F8.126b: ogni busta **provvisoria** se ne va (nessuna ha passato il punto d'uscita);
  - `fun deliveries(people: PeopleClient): ChatDeliveryListener` — F8.126 · **Gli esiti delle consegne** di [people] (in `PeopleClient.chatDeliveries`, da [attach]). Ogni esito si scrive nell'archivio della Chat **prima** che la busta esca dalla coda in uscita (§ 3.1), con la voce `status` per Mail. Da un esito finale non si torna indietro. Se l'archivio non si salva, l'errore sale e la busta resta in coda.
  - `fun sink(people: PeopleClient): PeopleChatSink` — F8.126 · **Ciò che il ritiro porta per la Chat**, per il `PeopleDispatcher` dello Store. Ogni cosa entra nella coda di Mail **ripulita** (§ 1.6), una volta sola (la sua identità, 30 giorni), prima che lo stato del ritiro si salvi (§ 3.2); l'avviso `chat` va a chi ha il sì: - un `messaggio` di un contatto → `message`; senza nessun sì la voce aspetta nella coda e lo Store fa la sua notifica, **generica** (F8.126b);
  - `fun grant(packageName: String): Boolean` — L'utente ha detto sì alla Chat per [packageName] (la pagina `chat.request`, M-45), con l'account di adesso: `g` nuovo, e l'avviso `chat` solo a lui. `false` se non c'è un account o il pacchetto non è installato.
  - `fun deny(packageName: String): Boolean` — L'utente ha detto no: Mail non richiede da sola.
  - `fun revoke(packageName: String)` — Il sì tolto dalla pagina dell'account nello Store (§ 1.2): nello stesso passo della serratura si chiudono l'aggancio e ciò che stava in memoria. Le voci restano nella coda (30 giorni).
  - `fun signedOut(accountId: String)` — Uscita dall'account (anche da remoto) o cambio di account: dentro la serratura si chiude ciò che stava in memoria e se ne va la coda di Mail di quell'account. Il sì resta (si ritrova al rientro); F8.126b: il suo `g` no, da subito ([PeopleChatGrants.forgetG]), e le scelte della Chat dell'account restano.
  - `fun personaChanged()` — F8.126 · **«Ricomincia»** (§ 1.4): lo Store ha fatto una persona nuova sullo stesso account e [PeopleChatHost.people] dà già il suo cliente (collegato con [attach]). Dentro la serratura si chiude la zona agganciata; poi l'avviso `chat` a chi ha il sì.
  - `fun recordGap(causes: List<String>, cids: List<String> = emptyList(), from: Long? = null, to: Long? = null, lost: Int? = null): Boolean` — Un `gap` scritto dallo Store per una causa sua (§ 1.6: `no_key`, `too_new`, `device_stale`), nella coda dell'account di adesso, con l'avviso `chat` a chi ha il sì (F8.126b: solo a loro). Non fa niente col telefono bloccato, senza account, persona o archivio: ridà `false`.
  - `fun queued(): Int` — Quante voci aspettano Mail nella coda dell'account di adesso (per la pagina dello Store e per le prove).
  - `fun attachGroups(people: PeopleClient, groups: PeopleGroups)` — Collega il motore dei gruppi usato con [PeopleChatOptions.groups].
  - `fun attachSeals(people: PeopleClient, seals: PeopleChatSeals)` — Collega i sigilli della persona. Il cliente deve ricevere queste buste mediante PeopleConfig.chatSeals.
  - `suspend fun leaveAllGroups(people: PeopleClient, timeoutMs: Long = PeopleGroups.LEAVE_ALL_MS): Int` — F8.132 · Passo 6 · **Prima dell'eliminazione dell'account e di «Ricomincia»** (§ 3.8 punto 10): lo Store esce da tutti i gruppi (gli atti dove amministra, `esco` dove è membro) e riprova fino a un minuto. Ridà quanti gruppi restano da chiudere: 0 vuol dire fatto; altrimenti la conferma dice «Non riesco a uscire adesso dai tuoi N gruppi», con **Aspetta** ed **Elimina lo stesso**.
  - `fun groupsChanged(people: PeopleClient)` — F8.132 · Passo 5 · **I gruppi verso Mail**, dopo ogni giro del motore dei gruppi (le note ritirate, i gesti, una lettura della fila): lo Store lo chiama, e non aspetta la rete. Dentro la serratura del permesso: - i fatti nuovi di ogni gruppo diventano voci `group`, con `rev` (un contatore per gruppo che cresce sempre), chi e su chi (`pid`), e `op` per i gesti di Mail;
  - `fun skipGroupFacts(people: PeopleClient)` — F8.132 · Passo 5 · I fatti dei gruppi fin qui non diventano voci: per la prima accensione dei gruppi (lo Store che passa alla versione coi gruppi non riversa su Mail la loro storia) e per le scene delle prove.
  - `companion object`
    - `const val FILE_LIMIT` — Il tetto di un file per Mail: 25 MB del server meno ciò che aggiunge la cifratura a blocchi (§ 3.7, come il finto).
    - `const val GROUP_MEMBERS` — I membri di un gruppo (§ 3.8).
    - `const val READ_ENVELOPES_MAX` — F8.126b · Al più quante buste di letture (`letta`, `letta-mia`) aspettano la rete nella coda in uscita: oltre, le più vecchie se ne vanno (una lettura più nuova le copre).

## `engine-people/people/client/PeopleApi.kt`

- `class PeopleRequest(val method: String, val path: String, val body: JsonObject? = null, val token: String? = null)` — Una richiesta verso le rotte delle persone (`b\api.md` § 4.11 ter). Niente segreti nell'indirizzo (critica S14).
- `class PeopleResponse(val status: Int, val json: JsonObject?)` — La risposta: lo stato HTTP e il JSON, se c'è.
- `fun interface PeopleHttp` — Il trasporto verso `account.pampa-apps.com`, sostituibile nelle prove (il server finto, MockWebServer). Un errore di rete è [IOException]: per la coda in uscita vuol dire «offline, riprova», non «errore».
  - `suspend fun execute(request: PeopleRequest): PeopleResponse`
- `fun interface PeopleAuth` — Il token con cui si chiama: la sessione dello Store, o il token del pubblico `persone` (Store e Pampa Mail).
  - `suspend fun token(): String`
- `class UrlPeopleHttp(private val baseUrl: String, private val storeVersion: String) : PeopleHttp` — Il trasporto di serie, con `HttpURLConnection` come il resto dell'account: niente librerie in più nello Store.
- `class PeopleServerException(val status: Int, val code: String, override val message: String, val reason: String? = null, val retryAfterSeconds: Long? = null, val accepted: Int? = null, val last: Long? = null) : Exception(message)` — Un rifiuto del server, col codice del contratto (`errors.json`): `rate_limited` (429, con [retryAfterSeconds]), `mailbox_full` (507), `gone` (410, la persona ha lasciato Pampa), `not_found`, `conflict`, `forbidden`… [accepted] è quante buste della chiamata sono passate prima del primo rifiuto: sono sempre le prime.
  - `val retryable: Boolean get()` — Riprovare più tardi ha senso (troppe richieste, casella piena, servizio giù).
- `enum class EnvelopePriority(val wire: String)` — Alta solo per ciò che diventa una notifica, normale per ciò che aggiorna in silenzio (`d\server-e-chiavi.md` § 6).
- `class OutEnvelope(val to: String, val data: String, val token: String? = null, val invite: String? = null, val minStore: String = MIN_STORE, val priority: EnvelopePriority = EnvelopePriority.HIGH)` — Una busta già chiusa e firmata, pronta per la casella [to]. Il gettone o l'invito viaggiano accanto, in chiaro.
  - `fun toJson(withTo: Boolean = false): JsonObject`
  - `companion object`
    - `const val MIN_STORE` — La versione minima dello Store per aprire le buste di F10.6 (critica M2).
    - `fun fromJson(o: JsonObject): OutEnvelope`
- `class PickedEnvelope(val n: Long, val kind: String, val from: String, val data: String, val via: String?, val minStore: String, val priority: String, val at: Long)` — Una busta ritirata dalla casella: il numero, se è una richiesta, chi la manda (lo dice il server), i byte.
- `class PickupPage(val envelopes: List<PickedEnvelope>, val more: Boolean, val last: Long)`
- `class SpaceRow(val recordId: String, val version: Long, val epoch: Int, val ciphertext: String, val deleted: Boolean, val seq: Long)` — Un record di uno spazio come lo rende il server: chi l'ha scritto non c'è, sta dentro, firmato.
- `class SpacePage(val records: List<SpaceRow>, val last: Long, val more: Boolean)`
- `class QueueCreated(val f: String, val r: Long)` — F8.132 · La risposta di `POST /v1/people/fila`: l'id [f] calcolato dal server e il numero [r] del primo atto.
- `class QueueRow(val r: Long, val c: String, val tk: String, val pk: List<String>?, val out: List<String>?, val pkHashes: List<String>?, val outHashes: List<String>?)` — F8.132 · Un atto letto dalla fila (S16), in base64url come lo rende il server: senza `a`, `pa` e chi l'ha scritto. Dei pacchetti e dei `fuori` ci sono i byte ([pk], [out]) oppure, se il server li ha già buttati, le sole impronte ([pkHashes], [outHashes]). Si controlla nel pacchetto dei gruppi (`QueueRow.toQueuedAct`).
- `class QueuePage(val acts: List<QueueRow>, val last: Long, val more: Boolean, val closed: Boolean, val admin: Boolean, val protectedHere: Boolean)` — F8.132 · Una pagina della fila: gli atti dopo `since`, l'ultimo numero [last] della fila, se ce ne sono altri ([more]: si riprende con `since` = l'ultimo `r` della pagina), se è chiusa, e `me` (solo di chi legge): se il server mi conta fra gli amministratori ([admin]) e come protetto ([protectedHere]).
- `class PeopleApi(private val http: PeopleHttp, private val auth: PeopleAuth)` — Le rotte delle persone (`b\api.md` § 4.11 ter; `Pampa-account\src\routes\people.ts`, `casella.ts`, `spazi.ts`), con le forme del contratto. Il codice cercato viaggia nel corpo (`personCode`), mai nell'indirizzo.
  - `suspend fun call(method: String, path: String, body: JsonObject? = null): JsonObject`
  - `suspend fun putCard(card: PersonCard, findable: Boolean? = null): JsonObject`
  - `suspend fun setFindable(findable: Boolean): JsonObject`
  - `suspend fun lookup(code: String, invite: String? = null): PersonCard` — La scheda di [code], **controllata sul telefono**: codice e casella dalla radice, firme, e che sia proprio quel codice. Un server che rende la scheda di un altro è [PeopleDetected]. Ogni codice nuovo conta nei 20 del giorno.
  - `suspend fun send(to: String, envelopes: List<OutEnvelope>): Int` — Buste per una casella (al massimo 45; una richiesta viaggia da sola). Restituisce quante ne ha accettate.
  - `suspend fun sendMany(envelopes: List<OutEnvelope>): List<String>` — Un gruppo: fino a 100 caselle, che il server consegna a pezzi da 45. [List] dei risultati, uno per busta.
  - `suspend fun pickup(after: Long, limit: Int? = null): PickupPage` — Il ritiro, per questo dispositivo: [after] conferma fin dove ha già preso.
  - `suspend fun addPrint(kind: String, print: String): JsonObject` — L'impronta di un gettone di consegna, di un bloccato o di un invito (`delivery`, `blocked`, `invite.qr|link|group`).
  - `suspend fun removePrint(print: String)`
  - `suspend fun createSpace(spaceId: String, kind: String, writePrint: String): JsonObject`
  - `suspend fun writeRecord(spaceId: String, writeToken: String, recordId: String, baseVersion: Long, epoch: Int, ciphertext: String, deleted: Boolean = false): Pair<Long, Long>` — Scrive un record sulla versione [baseVersion] (0 per uno nuovo); `conflict` se nel frattempo è cambiato.
  - `suspend fun readSpace(spaceId: String, since: Long): SpacePage`
  - `suspend fun rotateSpace(spaceId: String, writeToken: String, epoch: Int, writePrint: String): JsonObject`
  - `suspend fun deleteSpace(spaceId: String): JsonObject`
  - `suspend fun createQueue(body: JsonObject): QueueCreated` — Crea una fila, o la sposta (§ 3.8 punto 17): il corpo è `GroupQueueBodies.create` o `move`. `f` lo calcola il server.
  - `suspend fun writeAct(body: JsonObject): Long` — Scrive un atto (corpo `GroupQueueBodies.act`) e ne restituisce il numero `r`.
  - `suspend fun readQueue(f: String, since: Long): QueuePage` — Gli atti della fila [f] dopo [since], una pagina alla volta.

## `engine-people/people/client/PeopleSocket.kt`

- `data class ChannelClosed(val code: Int, val reason: String)` — Perché il canale si è chiuso: dal server (col codice, per esempio 4003 «dispositivo uscito»), o per la rete.
- `class PeopleSocket(private val url: String, private val auth: PeopleAuth, private val storeVersion: String, private val pingEveryMillis: Long = 30_000, private val connect: (host: String, port: Int, tls: Boolean) -> Socket = ::defaultSocket)` — Il canale aperto con la casella (`GET /v1/casella/ws`, `d\server-e-chiavi.md` § 5): un WebSocket con ibernazione, **solo mentre lo Store o Pampa Mail sono aperti**. Porta solo «c'è posta» (`{"t":"posta","n":…}`); il telefono manda al massimo «ping», a cui il server risponde da sé senza svegliare la casella. Si chiude con il token (15 minuti).
  - `suspend fun run(onMail: suspend (Long) -> Unit): ChannelClosed` — Apre il canale ([connect], poi la richiesta col token) e resta in ascolto finché si chiude; [onMail] riceve il numero dell'ultima busta. Una rete che cade, una lettura che scade o un server che non apre il canale chiudono con 1006; se il socket non si apre (anche un certificato che non è dell'host) passa l'eccezione di [connect].
  - `fun close()` — Chiude il canale (l'app va in sottofondo): da lì in poi suona il campanello.
  - `companion object`
    - `fun defaultSocket(host: String, port: Int, tls: Boolean): Socket` — Il socket di serie. In chiaro (`ws://`, solo le prove) è un `Socket` semplice. R36 · Con [tls] fa subito la stretta di mano, con al più 30 secondi di attesa, chiede l'identificazione dell'host come HTTPS (`endpointIdentificationAlgorithm`) e la ricontrolla col verificatore di sistema: un certificato che non è di [host] è [SSLPeerUnverifiedException], e il socket si chiude prima che parta il token.

## `engine-people/people/crypto/Cdxm.kt`

- `object Cdxm` — Foto, voci e file cifrati **a blocchi**: il formato `CDXM` di Codex (`MediaCipher`), tenuto **così com'è**, al byte (`d\server-e-chiavi.md` § 2). La memoria occupata è quella di un blocco da 64 KiB anche con una foto da 20 MB.
  - `const val CHUNK`
  - `class Malformed(message: String) : Exception(message)`
  - `fun newKey(): ByteArray` — Una chiave nuova per un file.
  - `fun keyFor(chatKey: ByteArray, mediaId: String): ByteArray` — La chiave di un media dell'alpha: `HKDF(chiave della chat, "codex-media-v1:<id>")`.
  - `fun encryptedSize(plainLength: Long): Long` — Quanto occuperà un file cifrato: serve a dire «non ci sta» prima di cominciare (25 MB a volta).
  - `fun encrypt(key: ByteArray, input: InputStream, output: OutputStream, plainLength: Long)`
  - `fun decrypt(key: ByteArray, input: InputStream, output: OutputStream)`
- `class EpochKeyring private constructor(private val keys: java.util.TreeMap<Int, ByteArray>)` — Le chiavi a epoche di un gruppo o di uno spazio condiviso (`GroupSecret` di Codex; `d\server-e-chiavi.md` § 11): 32 byte casuali per epoca, consegnati a ogni membro con una CDXB. Quando qualcuno esce si apre un'epoca nuova, data solo a chi resta: **chi esce tiene il passato e perde il futuro** (P6). Per questo si tengono tutte le epoche.
  - `val current: Int get()`
  - `val currentKey: ByteArray get()`
  - `val epochs: Set<Int> get()`
  - `fun key(epoch: Int): ByteArray?`
  - `fun rotate(): Int` — Un'epoca nuova, con una chiave nuova.
  - `fun merge(other: Map<Int, ByteArray>)` — Le chiavi arrivate in una busta: si aggiungono, non si sostituiscono quelle che si hanno già.
  - `fun snapshot(): Map<Int, ByteArray>`
  - `companion object`
    - `fun create(): EpochKeyring`
    - `fun of(keys: Map<Int, ByteArray>): EpochKeyring`

## `engine-people/people/crypto/ChatTypes.kt`

- `object ChatTypes` — F10.16 · M-44 · I tipi dentro le buste della Chat (progetto del canale della Chat § 2.2–§ 2.3; contratto `people.chat` in `Pampa-account\contract\v1\e2e.json`, S4). Il server non li vede: stanno nel contenuto cifrato.
  - `const val VERSION`
  - `const val MESSAGGIO`
  - `const val FILE`
  - `const val LETTA`
  - `const val CONDIVISIONE`
  - `const val RISPOSTA`
  - `const val COPIA`
  - `const val LETTA_MIA`
  - `val PMX1_FIXED: Set<String>` — I tipi fissati al passo 1 che viaggiano in una PMX1 (in una conversazione o in un gruppo).
  - `val SELF_FIXED: Set<String>` — I tipi fissati al passo 1 delle CDXB a me stesso (per gli altri miei dispositivi).
  - `val RESERVED: Set<String>` — Nomi presi nel contratto del server (`reserved.pmx1` di `e2e.json`): finché lo Store non li apre, chi li riceve li tratta come sconosciuti. I quattro del sigillo hanno la forma fissata da M-41 ([SEAL_TYPES], F8.115): la ricezione arriva col rito nello Store, e il contratto del server li toglie da qui quando prende i vettori del sigillo.
  - `const val SIGILLO_PROPOSTA`
  - `const val SIGILLO_OK`
  - `const val SIGILLO_VIA`
  - `const val SIGILLATO`
  - `val SEAL_TYPES: Set<String>` — F8.115 · M-41 · I tipi del rito della parola e dei messaggi sigillati (§ 2.3, § 3.9), con la forma fissata dai vettori (`chat-seal/vectors.json`). **Mai la parola**: la proposta porta nome, sale, profilo e la prova.
  - `const val SEALED_TEXT` — `k` di un `sigillato`: `testo` (dentro un `messaggio`) o `file` (dentro un `file`). Serve al backup (§ 4.3).
  - `const val SEALED_FILE`
  - `val SEALED_KINDS: Set<String>`
  - `val SEALS: Set<String>` — I sigilli che Mail sa disegnare oggi (`seal.k`). In ricezione un nome nuovo non fa scartare il messaggio.
  - `val FILE_KINDS: Set<String>`
  - `const val ENVELOPE_MAX_BYTES` — Il tetto di **ogni** busta chiusa di un invio, compresa la copia ai miei dispositivi: oltre, `too_large`.
  - `const val TEXT_MAX_CHARS`
  - `const val TEXT_MAX_BYTES`
  - `const val READ_MAX`
  - `const val THUMB_MAX_BYTES`
  - `const val WAVE_MAX_VALUES`
  - `const val WAVE_MAX`
  - `const val MID_BYTES`
  - `const val ME` — In `letta-mia`, l'autore che sono io.
  - `fun newMid(): String` — Un `mid` nuovo: 16 byte da un generatore crittografico, in base64url.
  - `data class Ref(val id: String, val a: String)` — Il messaggio citato (`re`): il suo `mid` e la casella di chi l'ha scritto. Niente pezzi di testo.
  - `data class ReadRef(val a: String, val id: String)` — Un messaggio letto (`letta-mia`): la casella dell'autore, o [ME], e il suo `mid`.
  - `class FileFields(val k: String, val name: String, val mime: String, val size: Long, val f: String, val key: ByteArray, val sha: ByteArray, val exp: Long, val w: Int? = null, val h: Int? = null, val thumb: ByteArray? = null, val dur: Long? = null, val wave: List<Int>? = null, val text: String? = null, val re: Ref? = null, val seal: String? = null)` — I campi di un `file` oltre ai comuni (§ 2.3). [key] e [sha] sono di 32 byte; [thumb] fino a [THUMB_MAX_BYTES].
  - `fun messaggio(id: String, at: Long, text: String, re: Ref? = null, seal: String? = null): JsonObject`
  - `fun file(id: String, at: Long, x: FileFields): JsonObject`
  - `fun letta(id: String, at: Long, ids: List<String>): JsonObject` — Ho letto questi tuoi messaggi: silenziosa (`q: 1`), da 1 a [READ_MAX] `mid`.
  - `fun condivisione(id: String, app: String, kind: String, title: String, payload: String): JsonObject` — Una cosa condivisa da un'app: come prima di F7, con `v`. [id] è quello dell'app (12 byte), non un `mid`.
  - `fun risposta(item: String, app: String, text: String): JsonObject`
  - `fun copia(id: String, at: Long, to: String, m: JsonObject): JsonObject` — La copia di un messaggio che ho mandato, per gli altri miei dispositivi: [to] è la casella dell'altra persona o l'id del gruppo (mai il filo), [m] lo stesso contenuto (nei gruppi l'involucro firmato), [id] e [at] i suoi.
  - `fun lettaMia(id: String, at: Long, to: String, refs: List<ReadRef>): JsonObject` — Ho letto questi messaggi, per gli altri miei dispositivi: da 1 a [READ_MAX] coppie casella (o [ME]) e `mid`.
  - `fun sigilloProposta(id: String, at: Long, s: String, salt: ByteArray, kdf: PampaSeals.SealKdf, chk: ByteArray): JsonObject` — «Voglio sigillare questa conversazione»: nome [s], [salt], il profilo [kdf] e la prova [chk] di chi propone.
  - `fun sigilloOk(id: String, at: Long, s: String, chk: ByteArray): JsonObject` — «Ho scritto la stessa parola»: silenziosa (`q: 1`), con la **mia** prova per lo stesso sigillo.
  - `fun sigilloVia(id: String, at: Long, s: String): JsonObject` — «Annullo la proposta o tolgo il sigillo».
  - `fun sigillato(id: String, at: Long, s: String, k: String, c: String): JsonObject` — Un messaggio dentro una conversazione sigillata: [c] è il contenuto vero (un `messaggio` o un `file` con lo stesso `id`) chiuso con la chiave del sigillo ([PampaSeals.closeContent]), legato a sigillo, autore e `mid`.
  - `fun sealedKindOf(inner: JsonObject): String?` — Il `k` che spetta al contenuto vero di un `sigillato`, o `null` se quel tipo non si sigilla.
  - `fun typeOf(content: JsonObject): String?` — Il tipo di un contenuto (`t`), se c'è.
  - `fun isQuiet(content: JsonObject): Boolean` — È una cosa silenziosa (`q: 1`)? Chi non conosce il tipo la butta senza dire niente.
  - `fun midOf(content: JsonObject): String?` — Il `mid` di un contenuto, se è uno di 16 byte.
  - `fun isMid(s: String): Boolean`
  - `fun isBoxOrGroup(s: String): Boolean` — Una casella o l'id di un gruppo: 16 byte in base64url.
  - `fun problem(content: JsonObject): String?` — Cosa non va in un contenuto di un tipo fissato al passo 1, o `null` se va bene. Un tipo che non è fissato (anche riservato) non si controlla qui: è sconosciuto, e lo decide chi riceve (§ 2.2, regola 1). I campi in più si ignorano (regola 2). `condivisione` e `risposta` restano quelle di prima: niente campi comuni obbligatori.
  - `fun problem(content: JsonObject, seals: Boolean): String?` — F8.115b · Come [problem]; con [seals] controlla anche la forma dei quattro tipi del sigillo ([SEAL_TYPES]). Lo fa solo chi ha il rito acceso (`PeopleConfig.chatSeals`), e solo nelle chat a due, anche per le copie dei miei dispositivi: per tutti gli altri quei nomi sono riservati e la busta resta sconosciuta, come prima di M-41.
  - `fun textProblem(text: String): String?` — Il testo sta nei due tetti (§ 2.3): [TEXT_MAX_CHARS] caratteri **e** [TEXT_MAX_BYTES] in UTF-8.
  - `fun checkWeight(sizes: Collection<Int>)` — Ogni busta chiusa di un invio, compresa la copia, sta sotto [ENVELOPE_MAX_BYTES]? Se no, [ChatTooLarge].
- `class ChatTooLarge(val bytes: Int) : IllegalArgumentException("busta da $bytes byte, oltre ${ChatTypes.ENVELOPE_MAX_BYTES}")` — Una busta dello stesso invio, copia compresa, supera [ChatTypes.ENVELOPE_MAX_BYTES]: non parte niente (`too_large`).

## `engine-people/people/crypto/ItalianWords.kt`

- `object ItalianWords` — L'elenco italiano di 2.048 parole delle quattro parole della verifica a distanza (`d\server-e-chiavi.md` § 4; contratto `e2e.json` → `people.formulas.words`): ogni parola porta 11 bit, quattro parole 44 bit.
  - `val all: List<String> by lazy` — Le 2.048 parole, in ordine: l'indice è il valore degli 11 bit.
  - `fun word(index: Int): String` — La parola dell'indice [index] (0–2047).
  - `fun indexOf(word: String): Int` — L'indice di [word], o −1 se non è nell'elenco. Bastano le prime quattro lettere, che nell'elenco sono uniche.

## `engine-people/people/crypto/Nearby.kt`

- `class SeededRandom(seed: Long)` — Il generatore pseudocasuale dei sigilli di Codex (`SeededRandom`, SplitMix64): quaranta righe di aritmetica definita fino all'ultimo bit, così due telefoni disegnano **la stessa** runa e la stessa gemma senza dipendere da una libreria che cambia fra versioni.
  - `fun nextLong(): Long`
  - `fun nextInt(bound: Int): Int` — In `[0, bound)`.
  - `fun nextFloat(): Float` — In `[0, 1)`, con 24 bit.
- `object PampaRune` — La runa della vicinanza: i glifi del blocco Runic di Unicode (`RuneAlphabet` di Codex, i 75 segni da U+16A0 a U+16EA, disegnati dal font incluso nell'app). Quattro rune sono circa 25 bit, come il confronto numerico del Bluetooth: chi si mette in mezzo nella stanza ha un tentativo solo, e una volta su 2²⁵ indovina.
  - `val POOL: List<Char>`
  - `const val LENGTH`
  - `fun of(seed: ByteArray, length: Int = LENGTH): String` — [length] rune dal seme [seed] (almeno 8 byte).
- `object NearbyHandshake` — Come due telefoni vicini si scambiano le schede **senza passare dal server** e si riconoscono (`NearbyHandshake` di Codex; `progetto.md` § 3.6, «Vicino»; critica S5): il NameDrop di Pampa.
  - `const val CHALLENGE_BYTES`
  - `class Refused(message: String) : Exception(message)`
  - `class Hello(val card: PersonCard, val challenge: ByteArray, val ephemeral: ByteArray)`
  - `fun advertisedName(): String` — Il nome con cui ci si annuncia in questa sessione: 8 byte casuali in Crockford minuscolo, mai la persona.
  - `fun newChallenge(): ByteArray`
  - `fun hello(card: PersonCard, challenge: ByteArray, ephemeral: ByteArray): ByteArray`
  - `fun readHello(bytes: ByteArray): Hello` — Legge un saluto e ne controlla la scheda; [Refused] se non è un saluto di Pampa o la scheda non torna.
  - `fun answer(peerChallenge: ByteArray, myCard: PersonCard, myEphemeral: ByteArray, peerEphemeral: ByteArray, work: WorkKeys): ByteArray` — La risposta alla sfida [peerChallenge]: firmo chi sono e le due effimere, con la mia chiave di lavoro.
  - `fun verify(myChallenge: ByteArray, peer: PersonCard, peerEphemeral: ByteArray, myEphemeral: ByteArray, signature: ByteArray): Boolean` — Controlla la risposta di [peer] alla mia sfida [myChallenge].
  - `fun rune(myEphemeral: X25519Key, peerEphemeral: ByteArray, myCard: PersonCard, peerCard: PersonCard): String` — La runa che i due telefoni mostrano, uguale da tutte e due le parti.
- `class PersonQr(val card: PersonCard, val invite: String, val secret: ByteArray)` — Il QR personale (critica S5): la **scheda intera**, quindi la chiave intera e niente da indovinare, più un gettone d'invito monouso (24 ore, registrato nella casella) e un **segreto** che non va mai al server. Chi inquadra manda una richiesta col gettone e, dentro la CDXB, la prova di aver visto il QR ([proof]): così è verificato **per tutti e due**, anche se il server conosce il gettone (che viaggia in chiaro accant…
  - `fun encode(): String`
  - `fun proof(requesterCardRaw: String): String` — La prova di chi ha inquadrato: `HMAC(HKDF(segreto, "pampa/v1/qr-prova"), scheda di chi chiede)`.
  - `fun checkProof(requesterCardRaw: String, proof: String): Boolean`
  - `companion object`
    - `const val PREFIX`
    - `const val SECRET_BYTES`
    - `const val QR_PROOF`
    - `fun create(card: PersonCard, invite: String): PersonQr`
    - `fun decode(text: String): PersonQr?` — Legge un QR; `null` se non è un QR personale di Pampa o la scheda non torna.
    - `fun looksLikePersonQr(text: String): Boolean`

## `engine-people/people/crypto/PairCode.kt`

- `object PairCode` — La chiave di coppia fra due persone, e da lei la gemma e le quattro parole della verifica a distanza (`d\server-e-chiavi.md` § 4; scelta D5; critica S5; contratto `people.formulas.pairKey`, `gem`, `words`).
  - `val EMPTY_SALT: ByteArray`
  - `const val NONCE_BYTES`
  - `fun pairKey(myEnc: X25519Key, theirEnc: ByteArray, myRoot: ByteArray, theirRoot: ByteArray): ByteArray`
  - `fun commit(nonce: ByteArray, committerRoot: ByteArray, committerEnc: ByteArray, peerEnc: ByteArray): ByteArray` — L'impegno di chi comincia: `SHA-256("pampa/v1/parole-impegno|" ‖ nonce ‖ sua radice ‖ sua enc ‖ enc dell'altro)`.
  - `fun opens(commitment: ByteArray, nonce: ByteArray, committerRoot: ByteArray, committerEnc: ByteArray, peerEnc: ByteArray): Boolean` — Il nonce rivelato torna con l'impegno ricevuto prima?
  - `fun salt(committerNonce: ByteArray, responderNonce: ByteArray): ByteArray` — Il sale delle parole e della gemma, dai due nonce: prima quello di chi ha cominciato.
  - `fun gem(pairKey: ByteArray, salt: ByteArray = EMPTY_SALT): ByteArray` — Il seme della gemma, 16 byte, uguale sui due telefoni.
  - `fun words(pairKey: ByteArray, salt: ByteArray = EMPTY_SALT): List<Int>` — I quattro indici da 11 bit (44 bit) nell'elenco di 2.048 parole ([ItalianWords]).
  - `fun wordsText(pairKey: ByteArray, salt: ByteArray = EMPTY_SALT): List<String>` — Le quattro parole da dirsi al telefono.

## `engine-people/people/crypto/PeopleBytes.kt`

- `object Crockford32` — Base32 di Crockford, l'alfabeto del codice Pampa e delle schede da ricopiare: il `Base32.kt` di Codex. Niente I, L, O, U: chi legge non si chiede mai «uno o elle?», e da byte casuali non nasce nessuna parola sgradevole. In lettura le lettere che si confondono tornano cifre.
  - `const val ALPHABET`
  - `fun encode(data: ByteArray): String` — Da byte a testo, senza riempimento: l'ultimo carattere è completato con zeri.
  - `fun decode(text: String): ByteArray?` — Da testo a byte, o `null` se non è base32: spazi, trattini e a capo non contano; I e L valgono 1, O vale 0, U vale V.
  - `fun grouped(text: String, group: Int = 5, perLine: Int = 8): String` — Lo stesso testo a gruppi, per chi lo deve ricopiare da uno schermo.

## `engine-people/people/crypto/PeopleEnvelopes.kt`

- `class CdxbRecipient(val mailbox: String, val enc: ByteArray, val workEpoch: Int)` — Chi riceve una CDXB: la sua casella, la sua chiave di cifratura e l'epoca, come stanno nella sua scheda.
  - `companion object`
    - `fun of(card: PersonCard)`
- `object Cdxb` — La busta per **una persona sola**: il formato `CDXB` di Codex (`InboxParcel`), rifatto con HPKE come dice il contratto (`people.formulas.cdxb`, F10.5). Porta richieste, accettazioni, chiavi delle conversazioni, dei gruppi e degli spazi.
  - `class Opened(val payload: JsonObject, val card: PersonCard, val senderEpoch: Int, val recipientEpoch: Int)`
  - `fun seal(work: WorkKeys, myMailbox: String, myCard: PersonCard, to: CdxbRecipient, payload: JsonObject): ByteArray` — Chiude [payload] per [to]. [work] sono le chiavi di lavoro di chi manda, [myMailbox] la sua casella e [myCard] la sua scheda (che viaggia dentro). Il risultato è già firmato: la coda in uscita lo può riprovare senza chiavi.
  - `fun isCdxb(data: ByteArray): Boolean` — È una CDXB? Lo dicono i primi quattro byte.
  - `fun open(myMailbox: String, mine: Map<Int, WorkKeys>, from: String, data: ByteArray, knownRoot: ByteArray? = null): Opened` — Apre una CDXB arrivata da [from] (quello che dice il server) nella casella [myMailbox], con le mie chiavi di lavoro di ogni epoca ([mine]). [knownRoot] è la radice che conosco già per quella casella (un contatto, un membro di un gruppo): deve restare quella. Ogni cosa che non torna è [PeopleDetected].
- `object Pmx1` — Il messaggio di una conversazione: il formato `CDX3` di Codex (`MessageEnvelope`), nella versione nuova `PMX1` del contratto (`people.formulas.pmx1`), con le due caselle e il filo nei dati associati.
  - `const val HEAD`
  - `fun isPmx1(data: ByteArray): Boolean`
  - `fun seal(chatKey: ByteArray, epoch: Int, from: String, to: String, thread: String, plaintext: ByteArray): ByteArray` — Chiude [plaintext] con [chatKey] all'[epoch], da [from] a [to] nel filo [thread].
  - `fun epochOf(data: ByteArray): Int` — L'epoca della conversazione con cui è chiusa, senza aprirla.
  - `fun messageIdOf(data: ByteArray): String` — L'id del messaggio, in base64url: serve a non prendere due volte lo stesso messaggio.
  - `fun open(chatKeys: Map<Int, ByteArray>, from: String, to: String, thread: String, data: ByteArray): ByteArray?` — Apre una PMX1 con la chiave dell'epoca giusta fra [chatKeys], o `null` se non è per questa conversazione.
- `object SpaceRecordCipher` — Un record di uno spazio condiviso (contratto `people.formulas.spaceRecord`): `nonce(12) ‖ AES-256-GCM`, con la chiave dello spazio all'epoca e i dati associati `"pampa/v1/spazio|<spazio>|<epoca>|<record>|<versione>"`.
  - `class Opened(val data: String, val writer: String, val writerEpoch: Int, val signature: ByteArray, val writerKeys: WorkPublic? = null)` — Un record aperto. [writerKeys] sono le chiavi di lavoro pubbliche di chi scrive, firmate dalla sua radice, se il record le porta (R2, il campo facoltativo `k`): servono a controllare la firma di chi ha rinnovato le chiavi dopo che il proprietario ha mandato lo spazio. Un record di un engine più vecchio non le ha.
  - `fun seal(key: ByteArray, spaceId: String, epoch: Int, recordId: String, version: Long, data: String, writerCode: String, writer: WorkKeys): ByteArray` — Chiude un record; dentro, accanto alla firma, ci sono anche le chiavi di lavoro pubbliche di chi scrive (`k`, R2).
  - `fun open(key: ByteArray, spaceId: String, epoch: Int, recordId: String, version: Long, ciphertext: ByteArray): Opened` — Apre un record; [PeopleDetected] se è stato spostato, rinominato, rinumerato o cambiato, o se dentro un campo è storto (R2: mai un'altra eccezione). Non controlla la firma.
  - `fun signedBy(opened: Opened, signPub: ByteArray, spaceId: String, epoch: Int, recordId: String, version: Long): Boolean` — La firma di [opened] è della chiave di lavoro [signPub]?
  - `fun aad(spaceId: String, epoch: Int, recordId: String, version: Long): ByteArray`
- `object GroupSigned` — F10.16 · M-44 · L'**involucro firmato** dei contenuti di gruppo (progetto della Chat § 2.4, decisione 1 di Alessio: «firma dei gruppi dal primo giorno»). Ogni contenuto che viaggia con la chiave di un gruppo è firmato da chi lo scrive, con la sua chiave di lavoro per le firme, come i record degli spazi ([SpaceRecordCipher]):
  - `class Opened(val d: String, val writer: String, val writerEpoch: Int, val signature: ByteArray, val writerKeys: WorkPublic?)`
  - `fun seal(groupId: String, writerMailbox: String, writer: WorkKeys, d: String, carryKeys: Boolean): JsonObject` — Firma [d] per il gruppo [groupId]; con [carryKeys] mette anche `k` (chi ha rinnovato le chiavi, o una rifirma).
  - `fun looksLike(o: JsonObject): Boolean` — È un involucro? Ha `d`, `w`, `e` e `s`, e nessun tipo: un contenuto vero ha sempre `t`.
  - `fun parse(o: JsonObject): Opened` — Legge un involucro; [PeopleDetected] se manca un campo o un campo è storto. Non controlla la firma.
  - `fun signedBy(opened: Opened, groupId: String, signPub: ByteArray): Boolean` — La firma di [opened] è della chiave di lavoro [signPub], per il gruppo [groupId]?
  - `fun signatureInput(groupId: String, writer: String, epoch: Int, d: String): ByteArray`
  - `fun workJson(w: WorkPublic): JsonObject` — `{ epoch, enc, sign, sig }`: le chiavi di lavoro pubbliche con la firma della radice, come `k` dei record.
- `class MyKeys(val mailbox: String, val code: String, val root: ByteArray, val works: Map<Int, WorkPublic>)` — Le mie chiavi, per controllare la mia voce in uno stato di gruppo: casella, codice, radice e ogni mia epoca di lavoro.
- `object GroupMemberKeys` — F10.16 · M-44 · «Questo membro è valido?» (progetto della Chat § 2.4, O-B1 della v2): **una funzione sola** per ogni membro di uno stato `gruppo`. Senza, un amministratore d'accordo col server potrebbe scrivere che la chiave per firmare di Ada è la sua, e poi far arrivare a Bruno una busta «da Ada» scritta da lui.
  - `fun verify(code: String, mailbox: String, root: String, enc: String, sign: String, workEpoch: Int, sig: String?, knownRoots: Collection<ByteArray>, me: MyKeys): WorkPublic` — Le chiavi di lavoro verificate del membro, oppure [PeopleDetected] col motivo: - c'è `sig`, la firma della radice sulle chiavi (un membro senza `sig` non passa: non c'è un modo vecchio); - codice e casella vengono dalla radice scritta accanto; - la radice ha firmato quelle chiavi, e la chiave di cifratura non è debole;

## `engine-people/people/crypto/PeopleKeys.kt`

- `class Ed25519Key private constructor(private val private: Ed25519PrivateKeyParameters)` — Una chiave Ed25519: la radice della persona o la chiave di lavoro che firma (`b\chiavi.md` § 12). È `IdentityKeys` di Codex, con Bouncy Castle e la sola API leggera. La privata non esce dal modulo: chi la custodisce la chiude subito nella sua classe ([dev.antigravity.fluidengine.people.PersonKeys]).
  - `val publicKey: ByteArray` — La pubblica, 32 byte.
  - `fun sign(message: ByteArray): ByteArray` — La firma di [message], 64 byte (RFC 8032, deterministica).
  - `companion object`
    - `const val KEY_BYTES`
    - `const val SIGNATURE_BYTES`
    - `fun fromPrivate(bytes: ByteArray): Ed25519Key` — La chiave dei 32 byte [bytes] (il seme RFC 8032).
    - `fun random(): Ed25519Key`
    - `fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean` — `false` invece di un'eccezione: una firma sbagliata è un caso normale, non un errore.
- `class X25519Key private constructor(private val private: X25519PrivateKeyParameters)` — Una chiave X25519: la chiave di lavoro che cifra (CDXB, HPKE) e da cui nasce la chiave di coppia.
  - `val publicKey: ByteArray`
  - `fun agree(peerPublic: ByteArray): ByteArray` — Il segreto in comune con [peerPublic] (RFC 7748). Non si usa mai così: passa sempre da HKDF, perché un accordo Diffie-Hellman non ha la distribuzione di una chiave.
  - `companion object`
    - `fun fromPrivate(bytes: ByteArray): X25519Key`
    - `fun random(): X25519Key`
- `class PeopleDetected(val what: String) : Exception(what)` — Il telefono ha scoperto qualcosa che non torna: una scheda col codice di un altro, una busta spostata, un record vecchio rimandato, una chiave non firmata dalla radice. È il `Detected` del banco del server: il telefono non usa la cosa e lo dice ([what] è la frase, senza segreti).

## `engine-people/people/crypto/PersonCard.kt`

- `class WorkPublic(val epoch: Int, val enc: ByteArray, val sign: ByteArray, val sig: ByteArray)` — Le chiavi di lavoro pubbliche di una persona a un'epoca (`b\chiavi.md` § 12): X25519 per cifrare ([enc]) ed Ed25519 per firmare ([sign]), con la firma della radice ([sig]) su `"pampa/v1/chiavi-di-lavoro|<epoch>|" ‖ enc ‖ sign`.
  - `fun signedBy(root: ByteArray): Boolean` — La radice [root] ha firmato queste chiavi?
  - `companion object`
    - `fun signatureInput(epoch: Int, enc: ByteArray, sign: ByteArray): ByteArray`
- `class WorkKeys(val epoch: Int, val enc: X25519Key, val sign: Ed25519Key, val sig: ByteArray)` — Le chiavi di lavoro con le private: stanno nella classe «consegna» della custodia (Q7 A), così le buste si aprono e si firmano anche col telefono in tasca. Cambiano solo con un «perso o rubato» o la rotazione dei sei mesi.
  - `val public: WorkPublic get()`
  - `companion object`
    - `fun create(root: Ed25519Key, epoch: Int): WorkKeys` — Chiavi nuove per l'epoca [epoch], firmate da [root]. Serve la radice: si fa a telefono sbloccato.
- `class PersonCard private constructor(val code: String, val name: String, val mineral: ByteArray, val root: ByteArray, val mailbox: String, val work: WorkPublic, val at: Long, val raw: String, val sig: String)` — La scheda pubblica di una persona (`d\server-e-chiavi.md` § 4; contratto `people.formulas.cardSig`), firmata dalla radice: codice, nome, seme del minerale, radice, casella, chiavi di lavoro, ora. Niente email, telefono, età o app.
  - `val rootB64: String get()` — La radice in base64url, come sta nella scheda.
  - `fun toJson(): JsonObject` — `{ "card": raw, "sig": sig }`, come la vuole `PUT /v1/people/card` e come viaggia nelle buste.
  - `companion object`
    - `const val MAX_NAME`
    - `const val MAX_BYTES`
    - `fun sign(root: Ed25519Key, name: String, mineral: ByteArray, work: WorkPublic, at: Long): PersonCard` — Scrive e firma la scheda di chi ha [root].
    - `fun verify(raw: String, sig: String, expectCode: String? = null, expectMailbox: String? = null, expectRoot: ByteArray? = null): PersonCard` — Legge e controlla una scheda: forma, codice e casella ricavati dalla radice, firma della scheda e delle chiavi di lavoro. Con [expectCode], [expectMailbox] o [expectRoot] controlla anche che sia **quella** persona: un server che rende la scheda di un altro, o che cambia la radice di un contatto, viene scoperto. Ogni problema è [PeopleDetected].
    - `fun fromJson(o: JsonObject, expectMailbox: String? = null, expectRoot: ByteArray? = null): PersonCard` — La scheda di un JSON `{ card, sig }`.
    - `fun validName(name: String): Boolean` — Le regole del nome del server: da 1 a 40 caratteri, niente caratteri di controllo.

## `engine-people/people/crypto/PersonCode.kt`

- `object PeopleLabels` — Le etichette delle persone, dal contratto del server (`Pampa-account\contract\v1\e2e.json` → `people.labels`, F10.5). Una prova le confronta con la copia del contratto, così un cambio da una parte sola non passa. `<…>` si sostituisce col valore ([fill]).
  - `const val CODE`
  - `const val MAILBOX`
  - `const val CARD`
  - `const val WORK_KEYS`
  - `const val DELIVERY_PRINT`
  - `const val INVITE_PRINT`
  - `const val WRITE_PRINT`
  - `const val BLOCKED_PRINT`
  - `const val CDXB_INFO`
  - `const val CDXB_SIG`
  - `const val PMX1_KEY`
  - `const val PMX1_AAD`
  - `const val PAIR`
  - `const val GEM`
  - `const val WORDS`
  - `const val SPACE_AAD`
  - `const val SPACE_SIG`
  - `const val GROUP_SIG` — F10.16 · M-44 · La firma dei contenuti di gruppo (`GroupSigned`): senza l'epoca del gruppo.
  - `const val WORDS_COMMIT` — F10.6 · L'impegno di chi comincia lo scambio delle parole: `SHA-256(etichetta ‖ nonce ‖ radice ‖ enc ‖ enc dell'altro)`.
  - `const val WORDS_SALT` — F10.6 · Il sale delle parole e della gemma: `SHA-256(etichetta ‖ nonce di chi comincia ‖ nonce di chi risponde)`.
  - `const val NEARBY_NAME` — F10.6 · Il saluto della vicinanza e la runa (`NearbyHandshake` di Codex, con l'etichetta di Pampa).
  - `const val NEARBY_AUTH`
  - `const val NEARBY_RUNE`
  - `fun fill(template: String, vararg values: Pair<String, Any>): String` — Sostituisce i segnaposto di [template]; un segnaposto senza valore è un errore.
- `object PersonCode` — Il codice Pampa e la casella, che nascono dalla radice Ed25519 (contratto `people.formulas.code` e `mailbox`): il telefono li sa prima di firmare la scheda, e il server non li sceglie. È il `CodexId` dell'alpha col prefisso `PMP-` (scelta D10, Q10: niente `CDX-`).
  - `const val PREFIX`
  - `fun of(rootPub: ByteArray): String` — `PMP-XXXX-XXXX` della radice [rootPub]: i primi 40 bit di `SHA-256("pampa/v1/codice|" ‖ radice)`.
  - `fun mailboxOf(rootPub: ByteArray): String` — L'id della casella: i primi 16 byte di `SHA-256("pampa/v1/casella|" ‖ radice)`, in base64url (22 caratteri).
  - `fun normalize(input: String): String?` — Un codice scritto a mano, come lo legge il server (`normalizeCode`): maiuscole, O→0, I e L→1. Accetta anche gli spazi al posto dei trattini e il codice senza `PMP-`; `null` se non è un codice.
  - `fun isValid(input: String): Boolean`
- `object PeoplePrints` — Le impronte dei gettoni, come le tiene la casella (contratto `people.formulas.print`).
  - `fun delivery(token: ByteArray): String`
  - `fun invite(token: ByteArray): String`
  - `fun write(token: ByteArray): String`
  - `fun blocked(mailbox: String): String` — L'impronta di una casella bloccata: `SHA-256(utf8("pampa/v1/bloccato|" + casella))`. Il server la sa ricalcolare.
  - `fun newToken(): String` — Un gettone nuovo: 32 byte casuali in base64url (43 caratteri).

## `engine-people/people/groups/GroupActs.kt`

- `class TokenRow private constructor(val a: String, val token: ByteArray, val w: Int, val n: Long?, val adm: String?, val i: Long?)` — Una riga di `tk` (§ 3.8 punto 6): il gettone del membro [a] e da dove viene. Per un gettone [w] e [n]; per una riserva [w], la casella dell'amministratore a cui l'ha data ([adm]) e il suo numero [i]. Senza il seme del membro questi numeri non dicono niente.
  - `val isReserve: Boolean get()`
  - `fun toJson(): JsonObject`
  - `companion object`
    - `fun token(a: String, token: ByteArray, w: Int, n: Long)`
    - `fun reserve(a: String, token: ByteArray, w: Int, adm: String, i: Long)`
    - `fun parse(o: JsonObject): TokenRow`
- `object GroupTokenTable` — `tk`: la tabella dei gettoni di tutti i membri, nell'ordine dei membri dello stato, cifrata con la chiave dell'atto ([GroupKeys.tokensKey]): `nonce (12) ‖ AES-256-GCM`, coi dati associati `"pampa/v1/gruppo-gettoni|<gruppo>|<f>|<r>"`. Dentro: `{"rows": […]}`. Il nonce è casuale: due amministratori che preparano lo stesso numero con la stessa chiave d'epoca (un atto che non la cambia) non riusano mai la coppia.
  - `fun plain(rows: List<TokenRow>): ByteArray`
  - `fun seal(key: ByteArray, group: String, f: String, r: Long, rows: List<TokenRow>, nonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES)): ByteArray`
  - `fun open(key: ByteArray, group: String, f: String, r: Long, tk: ByteArray): List<TokenRow>`
  - `fun hash(tk: ByteArray): ByteArray` — `th`: lo SHA-256 dei byte di `tk` **così come stanno nella fila, cifrati**.
- `class KeyPacket(val group: String, val r: Long, val epoch: Int, val key: ByteArray)` — Il contenuto del pacchetto della chiave (`chiave-gruppo`): gruppo, `r`, epoca e la sola chiave nuova.
- `object GroupPackets` — I pacchetti dell'atto (`pk[]`) e i `fuori` (`out[]`), fatti da conti fissi (§ 3.8 punto 5), e le loro impronte.
  - `const val KEY_PACKET`
  - `fun keyContent(group: String, r: Long, epoch: Int, key: ByteArray): ByteArray`
  - `fun packetInfo(group: String, f: String, r: Long, mailbox: String): ByteArray`
  - `fun outInfo(group: String, f: String, r: Long, mailbox: String): ByteArray`
  - `fun packet(key: ByteArray, group: String, f: String, r: Long, epoch: Int, mailbox: String, enc: ByteArray): ByteArray` — Il pacchetto della chiave [key] (epoca [epoch]) per il membro con la casella [mailbox] e la chiave di cifratura [enc].
  - `fun out(key: ByteArray, group: String, f: String, r: Long, mailbox: String, enc: ByteArray, state: SignedState): ByteArray` — Il `fuori` per la persona tolta con la casella [mailbox], verso la sua chiave [enc] dello stato di prima.
  - `fun openPacket(mine: X25519Key, group: String, f: String, r: Long, myMailbox: String, packet: ByteArray): KeyPacket?` — Apre un pacchetto con una mia chiave di lavoro; `null` se non è mio (un pacchetto si riconosce provando ad aprirlo).
  - `fun openOut(mine: X25519Key, group: String, f: String, r: Long, myMailbox: String, out: ByteArray): SignedState?` — Apre un `fuori` con una mia chiave di lavoro; `null` se non è mio. Dentro c'è lo stato firmato che mi toglie.
  - `fun hash(bytes: ByteArray): ByteArray` — L'impronta di un pacchetto o di un `fuori`: SHA-256 dei suoi byte. È quella che il server tiene dopo averlo buttato.
  - `fun listHash(hashes: List<ByteArray>): ByteArray` — L'impronta di un elenco: SHA-256 di `u32(quanti)` seguito dalle impronte, in ordine.
  - `fun ph(pkHashes: List<ByteArray>, outHashes: List<ByteArray>): ByteArray` — `ph` (§ 3.8 punto 1) dalle impronte dei pacchetti e dei `fuori`: SHA-256 di `u32(quanti pacchetti)`, l'impronta di ciascuno, `u32(quanti fuori)`, l'impronta di ciascuno. Si rifà anche coi pacchetti già buttati dal server.
- `object GroupStateCipher` — `fp` e `c` (§ 3.8 punto 1). `fp` è la firma di chi fa l'atto, con la stessa chiave dello stato, su `"pampa/v1/gruppo-pacchetti|" ‖ H(S) ‖ ph`. `c` cifra `S` e `fp` insieme con `sk` ([GroupKeys.stateKey]): `nonce (12) ‖ AES-256-GCM(u32(byte di S) ‖ S ‖ fp (64))`, coi dati associati `"pampa/v1/gruppo-stato|<gruppo>|<f>|<r>"`. Il nonce è casuale, per la stessa ragione di `tk`.
  - `class Opened(val state: SignedState, val fp: ByteArray)`
  - `fun fpInput(stateHash: ByteArray, ph: ByteArray): ByteArray`
  - `fun fp(writer: WorkKeys, stateHash: ByteArray, ph: ByteArray): ByteArray`
  - `fun seal(key: ByteArray, group: String, f: String, r: Long, state: SignedState, fp: ByteArray, nonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES)): ByteArray`
  - `fun open(key: ByteArray, group: String, f: String, r: Long, c: ByteArray): Opened`
- `class GroupAct(val r: Long, val tk: ByteArray, val th: ByteArray, val state: SignedState, val pk: List<ByteArray>, val out: List<ByteArray>, val ph: ByteArray, val fp: ByteArray, val c: ByteArray)` — Le parti di un atto, nell'ordine del § 3.8 punto 1, e la sua impronta.
  - `val print: ByteArray` — L'impronta dell'atto, 32 byte: la usano `p` (intera) e `st` (i primi 16 byte).
  - `val size: Int get()` — I byte dell'atto che il server conta per il tetto ([GroupLimits.ACT_MAX_BYTES]).
- `class Removed(val mailbox: String, val enc: ByteArray)` — Chi è tolto in un atto e riceve il suo `fuori`: la casella e la chiave di cifratura dello stato di prima.
- `object GroupActs`
  - `fun print(r: Long, cHash: ByteArray, tkHash: ByteArray, pkHashes: List<ByteArray>, outHashes: List<ByteArray>): ByteArray` — L'impronta di un atto: SHA-256 di `u32(r)`, dell'impronta di `c`, di quella di `tk`, e delle impronte degli elenchi `pk[]` e `out[]` ([GroupPackets.listHash]). Si calcola anche coi pacchetti già buttati, dalle impronte che il server tiene.
  - `fun shortPrint(print: ByteArray): String` — I primi 16 byte dell'impronta, in base64url: `h` di `st`.
  - `fun assemble(key: ByteArray, group: String, f: String, r: Long, rows: List<TokenRow>, stateOf: (th: ByteArray) -> GroupStateBody, newEpoch: Boolean, removed: List<Removed>, writerMailbox: String, writer: WorkKeys, carryKeys: Boolean = false, tkNonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES), cNonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES)): GroupAct` — Prepara un atto nell'ordine del § 3.8 punto 1: 1. `tk`, cifrato con la chiave dell'atto; 2. `th`; 3. lo stato firmato `S`, che contiene `th` ([stateOf] riceve `th` e dà il contenuto); 4. `pk[]` (solo se l'atto cambia epoca: [newEpoch]), uno per membro nell'ordine dello stato, e `out[]`, uno per ogni persona di [removed] nell'ordine di `ops`; 5. `ph`; 6. `fp`; 7. `c`. L'impronta dell'atto (8) è [GroupAct.print].
- `object GroupQueueBodies` — I corpi delle tre rotte della fila (§ 3.8 punto 21, S16): **forma proposta da M-26**, che S16 fissa sul server. Solo ciò che il server usa: niente chiavi, gettoni, nomi, membri, appartenenze. `a` e `pa` sono gli amministratori e il protetto **dopo** l'atto.
  - `fun create(op: String, n: ByteArray, creator: String, act: GroupAct): JsonObject` — `POST /v1/people/fila` per creare: `op`, `n`, `a` (la sola casella di chi crea), `pa` (la stessa) e il primo atto.
  - `fun move(op: String, x: ByteArray, admins: List<String>, pa: String?, act: GroupAct): JsonObject` — `POST /v1/people/fila` per spostare: `op`, `x`, `a` e `pa` della base, `r` del primo atto, e il primo atto.
  - `fun act(f: String, expect: Long, op: String, admins: List<String>, pa: String?, act: GroupAct): JsonObject` — `POST /v1/people/fila/atto`: `f`, `expect`, `op`, `a`, `pa`, `c`, `tk`, `pk[]`, `out[]`.
  - `fun read(f: String, since: Long): JsonObject` — `POST /v1/people/fila/leggi`: `f` e `since`.

## `engine-people/people/groups/GroupArchive.kt`

- `class GroupOut(val envelope: OutEnvelope, val label: String, val group: Boolean)` — Una busta dei gruppi da mettere nella coda in uscita: [group] = consegna a pezzi (`sendMany`, solo con gettone).
- `data class GestureOutcome(val state: String, val why: String? = null)` — Com'è finito un gesto: `pending`, `done`, `refused` (con [why]: `conflict`, `expired`, …) o `stale`.
  - `companion object`
    - `const val PENDING`
    - `const val DONE`
    - `const val REFUSED`
    - `const val STALE`
- `data class GroupFact(val seq: Long, val rev: Long, val event: String, val who: String?, val whoRoot: String?, val target: String?, val targetRoot: String?, val name: String?, val gesture: String?, val what: String?, val why: String?, val at: Long, val until: Long? = null)` — F8.132 · Passo 5 · **Un fatto del gruppo** per la Chat (la voce `group` di Mail): [event] è una parola di `ChatWire.GroupEvent` (più `stale`: le buste di un tratto lungo sono scadute nella casella). [who] e [target] sono caselle, con la loro radice ([whoRoot], [targetRoot]) per farne un `pid`; [gesture] è l'id del mio gesto che l'ha fatto;
- `class GroupArchive(private val file: File?, private val vault: PersonVault?)` — F8.132 · M-26 · **L'archivio dei gruppi**: un file suo, chiuso con la cassaforte della persona in classe consegna ([PersonKeyRole.WORK]), come lo stato delle persone e l'archivio della Chat. **Fuori da `PeopleState`**: non ingrandisce il file unico e la sua serratura, e non si scontra con M-21.
  - `fun wipe()` — Toglie tutto (uscita dall'account). F8.132b · Anche la copia nuova a metà, quella di prima e quelle messe da parte.

## `engine-people/people/groups/GroupBuilder.kt`

- `sealed class GroupGesture` — Un gesto da mettere in un atto (§ 3.8 punto 4), con ciò che serve a scriverlo: chi è toccato (casella e appartenenza `m`), la richiesta firmata quando il gesto viene da una richiesta (punto 2), e la riga di `tk` che la richiesta fissa.
  - `class Join(val member: StateMember, val req: JsonObject, val token: TokenRow, val inoltro: JsonObject? = null) : GroupGesture()` — `entra`: la voce di chi entra (con `n` = il più alto più uno), la sua richiesta `ingresso`, il suo primo gettone, e l'`inoltro` se c'è.
  - `class Remove(val mailbox: String, val m: String) : GroupGesture()` — `togli`.
  - `class Leave(val mailbox: String, val m: String, val req: JsonObject? = null) : GroupGesture()` — `esce`: per un membro con il suo `esco` ([req]); per l'amministratore che scrive, senza.
  - `class Appoint(val mailbox: String, val m: String) : GroupGesture()` — `nomina`.
  - `class Demote(val mailbox: String, val m: String) : GroupGesture()` — `ruolo-via`.
  - `class Protect(val mailbox: String?, val m: String?) : GroupGesture()` — `protezione`: a un altro amministratore, o spenta ([mailbox] `null`).
  - `class Rename(val name: String) : GroupGesture()` — `nome`.
  - `object Rotate : GroupGesture()` — `chiavi`: solo un'epoca nuova (anche la rotazione dopo l'uscita di un amministratore).
  - `class MemberKeys(val mailbox: String, val m: String, val req: JsonObject, val token: TokenRow) : GroupGesture()` — `chiavi-membro`: la richiesta firmata con le chiavi nuove (in `k`) e il gettone nuovo.
  - `class Token(val mailbox: String, val m: String, val token: TokenRow, val req: JsonObject? = null) : GroupGesture()` — `gettone`: la riga nuova; per un membro con il suo `rinnova` ([req]), per l'amministratore che scrive, senza.
  - `object Realign : GroupGesture()` — `riallinea`: lo stato non cambia (punto 3 bis), e fa da continuazione (punto 9).
  - `class Move(val move: GroupMove) : GroupGesture()` — `sposta`: la fila di prima è sparita, e la candidata è quella che ho calcolato io (punto 17).
- `class GroupBuilt(val act: GroupAct, val body: GroupStateBody, val change: GroupChange?, val key: ByteArray, val rows: List<TokenRow>, rotationDue: Boolean)` — Un atto pronto da mandare: [act] (i pezzi e l'impronta), lo stato [body], la chiave [key] della sua epoca e le righe di `tk`. [next] è l'ultimo atto valido **dopo** che il server l'ha preso. Nella parte in chiaro vanno gli amministratori e il protetto dello stato ([admins], [pa]): uno Store onesto li manda sempre (punto 3 bis).
  - `val next: ValidState`
  - `val admins: List<String> get()`
  - `val pa: String? get()`
  - `fun queued(): QueuedAct`
- `object GroupBuilder` — F8.132 · M-26 · Il costruttore degli atti (§ 3.8 punto 1), **puro**: da un gesto e dall'ultimo atto valido fa l'atto intero, nell'ordine del punto 1, con le stesse regole del controllore ([GroupRules]): un gesto che gli altri scarterebbero non parte ([GroupRuleBroken]).
  - `fun newOp(): String` — Un `op` nuovo: 16 byte a caso, lo stesso per tutti i gesti dell'atto.
  - `fun create(group: String, f: String, name: String, me: StateMember, writer: WorkKeys, token: TokenRow): GroupBuilt` — Il primo atto di una fila nuova [f] (punto 4, «Creare il gruppo»): chi crea è l'unico membro, amministratore e protetto.
  - `fun build(prev: ValidState, r: Long, writerMailbox: String, writer: WorkKeys, gestures: List<GroupGesture>, reserves: Map<String, TokenRow> = emptyMap(), op: String = newOp()): GroupBuilt` — L'atto con i [gestures] di [writer] sopra [prev], col numero [r] che il server darà (l'ultimo numero più uno, anche dopo atti scartati). [reserves]: per ogni membro, la riserva che ha dato a [writer] e non è ancora usata (la più vecchia), da mettere in `tk` quando i gettoni cambiano (punto 6); chi non ne ha tiene la riga di adesso.

## `engine-people/people/groups/GroupChecker.kt`

- `class ValidState(val body: GroupStateBody, val print: ByteArray, val key: ByteArray, val rows: List<TokenRow>, val rotationDue: Boolean = false)` — L'ultimo atto valido, come lo tiene un telefono che ha la chiave: lo stato, l'impronta dell'atto (per `p` del seguente), la chiave della sua epoca, le righe di `tk` aperte e se ora tocca alla rotazione (l'atto era l'uscita da sé di un amministratore, o un'altra uscita sopra quella, punto 5).
  - `val r: Long get()`
  - `fun row(mailbox: String): TokenRow?`
- `class GroupReader(val mailbox: String, val code: String, val root: ByteArray, val works: Map<Int, WorkKeys>, val knownRoots: Map<String, ByteArray> = emptyMap())` — Chi legge la fila: la mia casella, il codice, la radice, **tutte** le mie chiavi di lavoro con le private (lo Store le tiene tutte, punto 3), e le radici delle persone che conosco (casella → radice: una radice non cambia mai, § 2.4).
  - `val myKeys: MyKeys get()`
- `class QueuedPiece(val bytes: ByteArray?, val hash: ByteArray)` — Un pacchetto o un `fuori` della fila: i byte, o solo l'impronta se il server li ha già buttati (punto 17).
  - `companion object`
    - `fun of(bytes: ByteArray)`
    - `fun gone(hash: ByteArray)`
- `class QueuedAct(val r: Long, val c: ByteArray, val tk: ByteArray, val pk: List<QueuedPiece>, val out: List<QueuedPiece>)` — Un atto come lo dà la lettura della fila: il numero del server [r], `c`, `tk`, `pk[]` e `out[]`.
  - `val print: ByteArray get()` — L'impronta dell'atto (punto 1): la calcola chiunque legga la fila.
  - `companion object`
    - `fun of(act: GroupAct)`
- `sealed class GroupVerdict` — Il verdetto su un atto: lo stesso su ogni telefono che ha gli stessi dati.
  - `class Valid(val state: ValidState, val writer: String, val change: GroupChange?, val myRow: TokenRow?, val mine: Boolean, val toConfirm: Boolean = false) : GroupVerdict()` — L'atto vale. [state] è il nuovo ultimo atto valido; [writer] chi l'ha firmato; [myRow] la mia riga di `tk` (`null` se non sono nello stato); [mine] l'atto è un mio gesto (`entra`, `gettone`, `chiavi-membro` per me), quindi la mia riga deve essere il mio prossimo gettone ([GroupMyToken]). [toConfirm]: solo per il primo stato di chi entra, quando l'atto non l'ha firmato chi lo ha invitato (punto 8).
    - `val tokensChange: Boolean get()`
  - `class RemovedMe(val body: GroupStateBody, val print: ByteArray, val writer: String) : GroupVerdict()` — Un atto mi toglie e l'ho letto nel mio `fuori` (punto 9): passa i controlli 1–4 e `th`, che sono quelli che posso fare. L'uscita è **da confermare** per 7 giorni: lo decide chi chiama.
  - `class Rejected(val fault: GroupFault, val who: String?, val why: String) : GroupVerdict()` — L'atto non conta. [who] è chi l'ha firmato, solo quando la colpa si vede sui byte firmati ([GroupFault.signed]).
  - `object Unopened : GroupVerdict()` — Cambia epoca e né un pacchetto né un `fuori` si aprono con le mie chiavi (punto 3, «Un atto che non so aprire»): è **in sospeso**. Chi chiama riprende la persona dall'account e riprova; se ancora non si apre, e la mia scheda non annuncia una chiave più nuova, l'atto non conta ([GroupChecker.giveUp]).
- `object GroupChecker` — F8.132 · M-26 · Il controllore degli atti della fila (§ 3.8 punto 3), **puro**: niente rete, disco né orologio (solo [first] guarda l'ora, per la scadenza dell'`inoltro` di chi entra). Gli stessi dati danno lo stesso verdetto su ogni telefono: l'ordine dei controlli è fisso, e decide anche il motivo.
  - `fun check(prev: ValidState, act: QueuedAct, reader: GroupReader, move: GroupMove? = null): GroupVerdict` — L'atto [act] sopra l'ultimo atto valido [prev], letto da [reader]. [move]: lo spostamento che ho calcolato io.
  - `fun giveUp(): GroupVerdict.Rejected` — Il verdetto finale di un atto rimasto [GroupVerdict.Unopened] dopo aver ripreso le mie chiavi (punto 3).
  - `fun first(act: QueuedAct, group: String, f: String, reader: GroupReader, pendingM: String, inviter: String, inviterRoot: ByteArray, now: Long): GroupVerdict` — Il primo stato di chi entra (punto 8): l'ho chiesto io ([pendingM]); mi contiene con il mio `m` e la mia riga è il mio primo gettone; chi mi ha invitato ([inviter], con la radice [inviterRoot] che so dall'invito) l'ha approvato, firmando l'atto o con un `inoltro` non scaduto a [now]; è amministratore, e la firma è di un amministratore; il mio pacchetto si apre e tutti i pacchetti tornano.
  - `fun created(act: QueuedAct, group: String, f: String, reader: GroupReader): GroupVerdict` — Il primo atto della fila (punto 4, «Creare il gruppo»), per un altro dispositivo di chi ha creato: `r` 1, nessun `p` né gesto, un membro solo che è amministratore e protetto (`pr`), epoca 1, `ku` con la sola chiave.
  - `fun base(prev: ValidState, act: QueuedAct, reader: GroupReader, between: List<ByteArray>, m: String): GroupVerdict` — F8.132 · Passo 7 · **La base della via (B)** (§ 3.8 punto 17 bis): [act], l'atto più nuovo che cambia epoca e il cui pacchetto si apre con le mie chiavi, sopra il mio ultimo stato valido [prev], senza la catena di mezzo. Vale solo se: (1) mi contiene con la mia appartenenza [m]; (2) è firmato da un amministratore di [prev];
  - `fun peek(act: QueuedAct, group: String, f: String, reader: GroupReader): Pair<GroupStateBody, List<TokenRow>>?` — F8.132 · Passo 7 · Lo stato dentro [act] e le sue righe di `tk`, se il mio pacchetto si apre: per sapere a chi mandare `ripresa` (punto 17 bis: l'atto più nuovo che so aprire, «serve solo a consegnare»). Nessun controllo.
- `object GroupMyToken` — F8.132 · M-26 · «Il mio gettone» (§ 3.8 punti 3 e 6): la mia riga di `tk` la posso controllare solo io, quindi non è un controllo dell'atto. Se non torna, l'atto vale lo stesso e io la rifaccio (punto 15).
  - `enum class Row`
  - `class Used(val tokens: Set<Pair<Int, Long>> = emptySet(), val reserves: Set<Triple<Int, String, Long>> = emptySet())` — I miei gettoni e le mie riserve già comparsi in `tk` di un atto valido: consumati (punto 6).
    - `fun plus(row: TokenRow): Used`
  - `fun check(row: TokenRow, before: TokenRow?, writer: String, tokensChange: Boolean, mine: Boolean, seed: (Int) -> ByteArray?, used: Used): Row` — La mia riga [row] in un atto valido di [writer], con la mia riga di prima [before]. [seed] dà il mio seme dei gettoni per l'epoca di lavoro `w` (`null` se questo dispositivo non ce l'ha). [tokensChange] e [mine] vengono dal verdetto ([GroupVerdict.Valid]).

## `engine-people/people/groups/GroupCrypto.kt`

- `object GroupKeys` — F8.132 · M-26 · Le chiavi che nascono dalla chiave dell'epoca `K` (§ 3.8 punti 1 e 5). Tutte con HKDF-SHA256 col sale vuoto o con HMAC-SHA256, e le etichette di [GroupLabels].
  - `fun stateKey(key: ByteArray, group: String, f: String, r: Long): ByteArray` — `sk`: la chiave di `c` (lo stato firmato e `fp`) per l'atto [r] della fila [f]. Una per atto, mai nei pacchetti.
  - `fun tokensKey(key: ByteArray, group: String, f: String, r: Long): ByteArray` — La chiave di `tk` per l'atto [r]: nasce da `K`, mai dalla chiave di prima, quindi chi è tolto non la sa.
  - `fun check(key: ByteArray, group: String, epoch: Int): ByteArray` — `kc`: l'impronta della chiave [key] dell'epoca [epoch], 32 byte. Chi non ha la chiave non impara niente.
  - `fun used(key: ByteArray, group: String): ByteArray` — Una voce di `ku`: i primi 16 byte di `HMAC(chiave, "pampa/v1/gruppo-chiave-id|<gruppo>")`.
  - `fun newEpochKey(): ByteArray` — Una chiave d'epoca nuova: 32 byte casuali. **Una per ogni atto preparato**: dopo un `conflict` se ne fa un'altra.
- `object GroupQueueIds` — F8.132 · M-26 · L'id della fila (§ 3.8 punti 1 e 17): lo calcola sempre il server; il telefono lo rifà per controllarlo.
  - `fun newN(): ByteArray` — `n`: 16 byte casuali per creare una fila. Il telefono lo butta dopo la creazione.
  - `fun created(n: ByteArray): String` — `f` di una fila nuova: i primi 16 byte di `SHA-256("pampa/v1/gruppo-fila-nuova|" ‖ n)`, in base64url.
  - `fun moveSecret(key: ByteArray, group: String, f: String, r: Long, i: Int): ByteArray` — `x_i`: il segreto dello spostamento numero [i] dalla base (chiave [key], fila [f], numero [r] dell'ultimo atto valido).
  - `fun moveBytes(x: ByteArray, admins: List<String>, pa: String?): ByteArray` — I byte dello spostamento, scritti in un modo solo (§ 3.8 punto 17): l'etichetta `pampa/v1/gruppo-fila|`, [x] (32 byte), un byte col numero delle caselle di [admins] (1–10), ogni casella con un byte di lunghezza davanti, poi `1` e la casella [pa] con la sua lunghezza, oppure `0`. Le caselle sono il loro testo base64url in UTF-8 (22 byte), come il server le riceve.
  - `fun moved(x: ByteArray, admins: List<String>, pa: String?): String` — `f'_i`: i primi 16 byte dello SHA-256 dei byte dello spostamento, in base64url.
- `object GroupTokens` — F8.132 · M-26 · Gettoni, riserve e gettoni di risposta da conti fissi (§ 3.8 punto 6): ogni mio dispositivo li rifà uguali, senza mandarli.
  - `fun seed(work: WorkKeys, group: String, m: String): ByteArray`
  - `fun token(seed: ByteArray, n: Long): ByteArray` — Il mio gettone numero [n]: `HMAC(g, "gettone|<n>")`, 32 byte.
  - `fun reserve(seed: ByteArray, admin: String, i: Long): ByteArray` — La mia riserva numero [i] per l'amministratore con la casella [admin]: `HMAC(g, "riserva|<casella di A>|<i>")`.
  - `fun reply(seed: ByteArray, n: Long): ByteArray` — Il mio gettone di risposta numero [n], per le risposte a una mia `ripresa`: `HMAC(g, "risposta|<n>")`.
- `object GroupSealSeed` — F8.132 · M-26 · Il seme dei sigilli nei gruppi (§ 3.8 punto 14, § 3.9): **mai dalla chiave dell'epoca**, così una busta richiusa a un cambio d'epoca dà lo stesso seme. Sono le formule di F8.115 (M-41, `PampaSeals.groupSeed` e `groupSeedWithoutN`), coi suoi stessi vettori: i primi 8 byte dell'impronta, big-endian con segno. - con `seal.n`: `SHA-256("pampa/v1/sigillo-seme-n|<n>|<mid>")`;
  - `fun newN(): ByteArray`
  - `fun withN(n: ByteArray, mid: String): Long`
  - `fun withoutN(group: String, writer: String, mid: String): Long`

## `engine-people/people/groups/GroupLabels.kt`

- `object GroupLabels` — F8.132 · M-26 · Le etichette dei gruppi veri (progetto della Chat § 3.8, punti 1, 2, 5, 6, 8, 13, 17, 17 bis e 22). I segnaposto si riempiono con [PeopleLabels.fill]: id del gruppo, fila, casella, appartenenza e `mid` in base64url, i numeri in decimale. Tutte senza sale (HKDF col sale vuoto, come il resto del contratto).
  - `const val STATE_SIG` — La firma dello stato: l'involucro di § 2.4 con l'etichetta `pampa/v1/gruppo-stato` al posto di `gruppo-firma`.
  - `const val STATE_KEY` — La chiave di `c` (lo stato e `fp`): `sk = HKDF(K, …)`. Anche i dati associati di `c`.
  - `const val TOKENS_KEY` — La chiave di `tk`, ricavata allo stesso modo. Anche i dati associati di `tk`.
  - `const val PACKET` — La chiave usa-e-getta del pacchetto per il membro [a], e l'`info` del suo HPKE.
  - `const val OUT` — La chiave usa-e-getta del `fuori` per la persona tolta [a], e l'`info` del suo HPKE.
  - `const val PACKETS_SIG` — `fp` firma questa etichetta seguita da `H(S)` e da `ph`.
  - `const val KEY_CHECK` — `kc = HMAC(chiave, …)`.
  - `const val KEY_ID` — Una voce di `ku`: i primi 16 byte di `HMAC(chiave, …)`.
  - `const val NEW_QUEUE` — L'id di una fila nuova: i primi 16 byte di `SHA-256(etichetta ‖ n)`.
  - `const val MOVE_SECRET` — Il segreto dello spostamento `x_i = HKDF(K, …)`.
  - `const val MOVE_QUEUE` — L'inizio dei byte dello spostamento.
  - `const val TOKEN_SEED` — Il seme dei gettoni `g = HKDF(chiave di lavoro privata w, …)`.
  - `const val TOKEN`
  - `const val RESERVE`
  - `const val REPLY`
  - `const val FORWARD` — L'`inoltro`: la firma di chi fa entrare [a] con l'appartenenza [m], fino a [exp] (millisecondi).
  - `const val ACK` — Il `riscontro`: la firma di chi ha controllato da sé l'atto [r] con l'impronta [h], per l'appartenenza [m].
  - `const val REQUEST_SIG` — Scelta di F8.132: la firma delle richieste che entrano in `ops` (`ingresso`, `esco`, `chiavi-membro`, `rinnova`). Un'etichetta sua, così una richiesta firmata non vale come messaggio né come stato.
  - `const val SEAL_SEED_N` — Il seme dei sigilli nei gruppi, con `seal.n` e senza: le formule di F8.115 (M-41), mai dalla chiave dell'epoca.
  - `const val SEAL_SEED_GROUP`

## `engine-people/people/groups/GroupMessages.kt`

- `object GroupRequests` — F8.132 · M-26 · Le richieste firmate che entrano in `ops` (§ 3.8 punto 2): `ingresso`, `esco`, `chiavi-membro`, `rinnova`. Sono l'involucro di § 2.4 con l'etichetta [GroupLabels.REQUEST_SIG], firmato da chi chiede con la sua chiave di lavoro; ogni telefono le ricontrolla dentro lo stato.
  - `const val INGRESSO`
  - `const val ESCO`
  - `const val CHIAVI_MEMBRO`
  - `const val RINNOVA`
  - `val TYPES: Set<String>`
  - `fun ingresso(group: String, at: Long, m: String, token: ByteArray, w: Int, n: Long, me: String, work: WorkKeys): JsonObject`
  - `fun esco(group: String, at: Long, f: String, m: String, me: String, work: WorkKeys): JsonObject`
  - `fun chiaviMembro(group: String, at: Long, f: String, m: String, token: ByteArray, n: Long, me: String, newWork: WorkKeys): JsonObject` — Firmata con le chiavi di lavoro **nuove** [newWork], che viaggiano in `k` con la firma della radice (§ 3.8 punto 18).
  - `fun rinnova(group: String, at: Long, f: String, m: String, token: ByteArray, w: Int, n: Long, me: String, work: WorkKeys): JsonObject`
  - `fun open(req: JsonObject, group: String, type: String, signPub: ByteArray): JsonObject` — Il contenuto di una richiesta firmata, se la firma è della chiave [signPub] per il gruppo [group] e il tipo è [type]; [PeopleDetected] altrimenti. [signPub] è la chiave di lavoro verificata di chi chiede (per `chiavi-membro`, quella di `k`, dopo averla controllata con la sua radice).
- `object GroupForward` — L'`inoltro` (§ 3.8 punto 8): «questa persona la faccio entrare io, la può scrivere chiunque di voi». La firma di chi inoltra, con la sua chiave di lavoro, su `"pampa/v1/gruppo-inoltro|<gruppo>|<f>|<m>|<casella di chi entra>|<scadenza>"`, con la scadenza a 7 giorni. Forma: `{"w": casella di chi firma, "e": la sua epoca di lavoro, "exp", "s"}`.
  - `const val VALID_MS`
  - `fun input(group: String, f: String, m: String, joiner: String, exp: Long): ByteArray`
  - `fun sign(group: String, f: String, m: String, joiner: String, exp: Long, me: String, work: WorkKeys): JsonObject`
  - `fun valid(inoltro: JsonObject, group: String, f: String, m: String, joiner: String, signPub: ByteArray, now: Long): Boolean` — L'inoltro vale per questo ingresso, con la chiave [signPub] di chi l'ha firmato, e non è scaduto a [now]?
- `object GroupContent` — Il segno `st` e `seal.n` dei contenuti di gruppo (§ 3.8 punti 13 e 14). Stanno **dentro il contenuto firmato** e sono facoltativi: un contenuto senza resta valido, e i vettori di M-44 non cambiano.
  - `fun st(r: Long, actPrint: ByteArray, f: String? = null): JsonObject` — `st: {r, h}`, con `h` i primi 16 byte dell'impronta dell'atto, e `f` solo dopo uno spostamento.
  - `fun withGroupFields(content: JsonObject, st: JsonObject?, sealN: ByteArray?): JsonObject` — [content] con `st` in coda e, se il contenuto ha un sigillo, `seal.n` ([sealN], 8 byte) dopo `seal.k`. Gli altri campi restano dove sono.
  - `fun sealSeed(content: JsonObject, group: String, writer: String): Long` — Il seme dei sigilli di un contenuto di gruppo arrivato da [writer]: da `seal.n` se c'è, altrimenti da gruppo, autore e `mid`.
- `object GroupMessages` — F8.132 · M-26 · Le forme dei gruppi nelle `CDXB` (§ 2.3 e § 3.8), e `invito-gruppo` nelle `PMX1`. Ogni forma ha i campi comuni di § 2.2 (`t`, `v`, `id`, `at`) e `q: 1`: sono fatti tecnici, e chi non li conosce li butta in silenzio. Solo `invito-gruppo` non è silenzioso (è una voce della conversazione, priorità alta).
  - `const val FILA`
  - `const val RISERVA`
  - `const val INGRESSO_MIO`
  - `const val INGRESSO_ESITO`
  - `const val RIALLINEA`
  - `const val SCARTATO`
  - `const val RIPRESA`
  - `const val PACCHETTI_RIPRESA`
  - `const val RISCONTRO`
  - `const val INVITO_GRUPPO`
  - `val CDXB_TYPES: Set<String>` — I tipi dei gruppi che viaggiano in una `CDXB`.
  - `class Redo(val r: Long, val i: Int, val bytes: ByteArray)` — Un pacchetto rifatto per `pacchetti-ripresa`: l'atto [r], la posizione [i] in `pk[]` o `out[]`, e i suoi byte.
  - `fun fila(id: String, at: Long, group: String, f: String, r: Long): JsonObject` — L'avviso dopo un atto: leggi la fila [f] fino a [r].
  - `fun riserva(id: String, at: Long, group: String, m: String, w: Int, i: Long, token: ByteArray): JsonObject` — La mia riserva numero [i] per l'amministratore che la riceve, dal seme dell'epoca [w] e della mia appartenenza [m].
  - `fun esco(id: String, at: Long, group: String, req: JsonObject): JsonObject`
  - `fun chiaviMembro(id: String, at: Long, group: String, req: JsonObject, token: ByteArray): JsonObject` — Le mie chiavi nuove: la richiesta firmata ([GroupRequests.chiaviMembro]) e, accanto, il gettone nuovo.
  - `fun rinnova(id: String, at: Long, group: String, req: JsonObject, token: ByteArray): JsonObject`
  - `fun ingresso(id: String, at: Long, group: String, req: JsonObject, token: ByteArray, invite: String? = null, joiner: PersonCard? = null, inoltro: JsonObject? = null): JsonObject` — La richiesta d'ingresso. Da chi entra all'amministratore che l'ha invitato: la richiesta firmata, il gettone e il gettone dell'invito ([invite]). Inoltrata da un amministratore agli altri: senza [invite], con la scheda di chi entra ([joiner], che nella `CDXB` inoltrata non è la scheda di chi manda) e l'[inoltro].
  - `fun ingressoMio(id: String, at: Long, group: String, m: String, admin: String, adminRoot: String): JsonObject` — A me stesso: ho chiesto di entrare con l'appartenenza [m], invitato dall'amministratore [admin] con la radice [adminRoot].
  - `fun ingressoEsito(id: String, at: Long, group: String, f: String, r: Long, print: ByteArray, m: String, ok: Boolean): JsonObject` — La conferma di chi ha firmato l'`inoltro`: l'atto [r] con l'impronta [print] è giusto ([ok]) per l'appartenenza [m].
  - `fun riallinea(id: String, at: Long, group: String, f: String, r: Long): JsonObject` — Agli amministratori: il server non mi vede amministratore; il mio ultimo atto valido è [r].
  - `fun scartato(id: String, at: Long, group: String, f: String, r: Long, print: ByteArray): JsonObject` — A chi scrive su un atto che io non conto: l'atto [r] con l'impronta [print].
  - `fun ripresa(id: String, at: Long, group: String, f: String, m: String, since: Long, replyToken: ByteArray, baseR: Long? = null, basePrint: ByteArray? = null): JsonObject` — Torno dopo molto: rifatemi i pacchetti dall'atto [since]. Con la via (B) porta anche la base ([baseR], [basePrint]). [replyToken] è il mio gettone di risposta ([GroupTokens.reply]), già registrato nella mia casella.
  - `fun pacchettiRipresa(id: String, at: Long, group: String, f: String, m: String, pk: List<Redo>, out: List<Redo>): JsonObject` — I miei pacchetti rifatti (solo degli atti in cui ero membro con [m]) e il mio `fuori` rifatto, se un atto mi ha tolto.
  - `fun riscontro(id: String, at: Long, group: String, f: String, r: Long, print: ByteArray, m: String, work: WorkKeys): JsonObject` — La conferma leggera (§ 3.8 punto 17 bis): ho controllato da me l'atto [r] con l'impronta [print], e lo conto. Firmata con la mia chiave di lavoro su `"pampa/v1/gruppo-riscontro|<gruppo>|<f>|<r>|<impronta>|<m>"`: `e` dice quale.
  - `fun riscontroInput(group: String, f: String, r: Long, print: ByteArray, m: String): ByteArray`
  - `fun riscontroValid(o: JsonObject, signPub: ByteArray): Boolean` — Il `riscontro` è firmato dalla chiave [signPub] per quell'atto e quell'appartenenza?
  - `fun invitoGruppo(id: String, at: Long, group: String, name: String, invite: String, admin: PersonCard): JsonObject` — L'invito in una conversazione a due (`PMX1`, § 2.3): il gruppo, il nome, il gettone dell'invito e la scheda firmata di chi invita. Non è silenzioso. Non porta `f`: chi ha visto solo un invito non trova la fila.

## `engine-people/people/groups/GroupQueueRows.kt`

- `fun QueueRow.toQueuedAct(): QueuedAct` — F8.132 · Un atto letto dalla fila (`PeopleApi.readQueue`) diventa un [QueuedAct] per [GroupChecker]: i byte di `c`, `tk`, dei pacchetti e dei `fuori`, oppure le sole impronte (32 byte) dei pacchetti che il server ha già buttato (punto 17). Una riga storta (base64 rotto, campi vuoti, byte e impronte mescolati) è [PeopleDetected]: la fila non si fida.

## `engine-people/people/groups/GroupRules.kt`

- `enum class GroupFault(val signed: Boolean)` — F8.132 · M-26 · Perché un atto della fila non conta (§ 3.8 punto 3), o perché il costruttore non fa un gesto.
- `class GroupRuleBroken(val fault: GroupFault, why: String) : Exception(why)` — Un controllo che non passa: il motivo [fault] e una frase per il registro (mai dati dei messaggi).
- `class GroupMove(val i: Int, val f: String)` — Lo spostamento che **io** ho calcolato (§ 3.8 punto 17): la fila di prima è sparita, e la candidata [i] è [f].
- `class TokenOrigin(val print: String, val w: Int, val n: Long)` — L'impronta del gettone che una richiesta firmata fissa per una riga di `tk`, con la sua origine (`w`, `n`).
- `class GroupChange(val f: String, val name: String, val admins: List<String>, val pr: String?, val members: List<StateMember>, val epochChange: Boolean, val tokensChange: Boolean, val removed: List<StateMember>, val requested: Map<String, TokenOrigin>, val redone: Set<String>, val adminSelfExit: Boolean)` — Ciò che i gesti di un atto fanno allo stato di prima: **lo stato atteso**, che il controllore confronta campo per campo con quello firmato e che il costruttore scrive.
- `object GroupRules` — F8.132 · M-26 · Le regole dei gesti (§ 3.8 punti 2, 3, 4, 4 bis, 5, 6, 9, 10, 17, 18), **pure**: niente rete, disco od orologio. Le usano il controllore ([GroupChecker]) e il costruttore ([GroupBuilder]), così uno Store onesto non scrive mai un atto che gli altri scartano.
  - `fun apply(prev: GroupStateBody, rotationDue: Boolean, writer: String, ops: List<GroupOp>, joiner: (String) -> StateMember?, move: GroupMove?): GroupChange` — Lo stato atteso dopo [ops], scritti da [writer] sopra lo stato valido [prev]. [rotationDue]: l'ultimo atto valido era l'uscita da sé di un amministratore, quindi ora tocca alla rotazione. [joiner] dà la voce di chi entra (per il controllore, quella dello stato firmato; per il costruttore, quella del gesto). [move]: lo spostamento che calcolo io, o `null` se la fila di prima c'è.
  - `fun checkRows(change: GroupChange, before: Map<String, TokenRow>, rows: List<TokenRow>)` — Le righe di `tk` dopo l'atto [change], con le righe [before] dell'ultimo atto valido (casella → riga). Una riga per membro, nell'ordine dello stato. Le righe chieste hanno l'impronta della richiesta; se i gettoni non cambiano, le altre restano uguali (comprese quelle di chi è appena entrato prima), salvo quelle rifatte col gesto `gettone`.

## `engine-people/people/groups/GroupState.kt`

- `object GroupLimits` — F8.132 · M-26 · I tetti dei gruppi veri (§ 3.8 punti 5 e 17).
  - `const val MEMBERS`
  - `const val ADMINS` — Il protetto compreso.
  - `const val KEYS_USED` — Le impronte delle chiavi d'epoca già usate che lo stato tiene (`ku`).
  - `const val STATE_MAX_BYTES`
  - `const val ACT_MAX_BYTES`
  - `const val ID_BYTES` — Id del gruppo, fila, appartenenza `m`, `op`, `n` della creazione: 16 byte.
  - `const val SEAL_N_BYTES` — `seal.n`: 8 byte.
  - `const val MOVES` — Le file candidate di uno spostamento: `i` da 1 a 10.
- `object GroupGestures` — I gesti di `ops` (§ 3.8 punto 2): un elenco chiuso.
  - `const val ENTRA`
  - `const val TOGLI`
  - `const val ESCE`
  - `const val NOMINA`
  - `const val RUOLO_VIA`
  - `const val PROTEZIONE`
  - `const val NOME`
  - `const val CHIAVI`
  - `const val CHIAVI_MEMBRO`
  - `const val GETTONE`
  - `const val RIALLINEA`
  - `const val SPOSTA`
  - `val ALL: Set<String>`
- `class StateMember(val name: String, val code: String, val mailbox: String, val root: String, val work: WorkPublic, val mineral: ByteArray, val n: Int, val m: String)` — Un membro dello stato (§ 3.8 punto 2): come il membro di M-44 (casella, codice, radice, chiavi di lavoro con `sig`, nome) **senza il gettone**, più il seme del minerale, l'ordine d'ingresso [n] e l'appartenenza [m] (16 byte a caso, nuovi a ogni ingresso). Le chiavi si controllano con `GroupMemberKeys.verify`, come in M-44.
  - `fun toJson(): JsonObject`
  - `companion object`
    - `fun parse(o: JsonObject): StateMember`
- `class GroupOp(val op: String, val by: String, val gesture: String, val a: String? = null, val m: String? = null, val name: String? = null, val i: Int? = null, val req: JsonObject? = null, val inoltro: JsonObject? = null)` — Un gesto di `ops` (§ 3.8 punti 2 e 4): l'[op] dell'atto (16 byte, lo stesso per tutti i gesti dell'atto), chi l'ha fatto ([by], la casella di chi scrive l'atto) e cosa ([gesture] e i suoi campi). Chi è toccato si nomina con casella [a] e appartenenza [m];
  - `fun toJson(): JsonObject`
  - `companion object`
    - `fun parse(o: JsonObject): GroupOp`
- `class GroupStateBody(val group: String, val f: String, val r: Long, val p: ByteArray?, val ops: List<GroupOp>, val name: String, val epoch: Int, val kc: ByteArray, val ku: List<ByteArray>, val th: ByteArray, val admins: List<String>, val pr: String?, val members: List<StateMember>)` — Il contenuto dello stato firmato (§ 3.8 punto 2), il `d` dell'involucro: id del gruppo, fila [f], numero [r], [p] (l'impronta intera, 32 byte, dell'ultimo atto valido; manca solo nel primo atto della fila che crea il gruppo), [ops], nome, epoca, [kc], [ku], [th], amministratori, protetto [pr] (manca se la protezione è spenta) e membri. **Niente chiavi né gettoni**, e niente `ph` (si firma a parte, in `fp`).
  - `fun toJson(): JsonObject`
  - `fun text(): String` — Il `d` dell'involucro: il testo JSON, così come si firma.
  - `fun member(mailbox: String): StateMember?`
  - `companion object`
    - `const val VERSION`
    - `fun parse(d: String): GroupStateBody`
- `class SignedState(val envelope: JsonObject, val bytes: ByteArray)` — Lo stato firmato `S` (§ 3.8 punto 2): l'involucro di § 2.4 (`d`, `w`, `e`, `s`, `k` facoltativo) firmato da chi fa l'atto con la sua chiave di lavoro, con l'etichetta [GroupLabels.STATE_SIG]. [bytes] sono i byte UTF-8 dell'involucro intero, quelli che viaggiano dentro `c` e dentro i `fuori`; `H(S)` è il loro SHA-256.
  - `val text: String get()`
  - `fun hash(): ByteArray` — `H(S)`: lo SHA-256 dei byte dell'involucro intero.
  - `val opened: GroupSigned.Opened get()`
  - `companion object`
    - `fun seal(body: GroupStateBody, writerMailbox: String, writer: WorkKeys, carryKeys: Boolean = false): SignedState`
    - `fun parse(bytes: ByteArray): SignedState` — Legge `S` dai suoi byte; [PeopleDetected] se non è un involucro. Non controlla la firma.
- `object GroupEnvelopes` — L'involucro firmato di § 2.4 con un'etichetta diversa da quella dei messaggi: lo stato ([GroupLabels.STATE_SIG]) e le richieste che entrano in `ops` ([GroupLabels.REQUEST_SIG]). La forma è quella di `GroupSigned` (M-44, che resta com'è): cambia solo la prima parte di ciò che si firma, così un involucro non vale in un altro posto.
  - `fun seal(label: String, groupId: String, writerMailbox: String, writer: WorkKeys, d: String, carryKeys: Boolean): JsonObject`
  - `fun signedBy(label: String, opened: GroupSigned.Opened, groupId: String, signPub: ByteArray): Boolean` — La firma di [opened] è della chiave [signPub], con l'etichetta [label] e per il gruppo [groupId]?
  - `fun signatureInput(label: String, groupId: String, writer: String, epoch: Int, d: String): ByteArray`

## `engine-people/people/groups/PeopleGroups.kt`

- `data class GroupMemberView(val name: String, val code: String, val mailbox: String, val n: Int, val admin: Boolean, val protectedAdmin: Boolean, val root: String = "", val mineral: String = "", val since: Long = 0)` — Un membro come lo vede Mail: nome, codice, casella, ordine d'ingresso, e se amministra o è il protetto.
- `data class GroupView(val group: String, val name: String, val f: String?, val r: Long, val epoch: Int, val members: List<GroupMemberView>, val admins: List<String>, val pr: String?, val managing: String, val why: String?, val toConfirm: Boolean, val removed: Boolean, val joining: Boolean, val pending: Int, val rev: Long = 0, val managingSince: Long? = null, val confirmBy: String? = null, val closed: Boolean = false, val removedUntil: Long? = null, val paused: Boolean = false, val writingPaused: Boolean = false, val readOnly: Boolean = false, val syncing: Boolean = false, val confirmSince: Long? = null)` — Un gruppo come lo vede Mail: l'ultimo atto valido ([r], [epoch]), i membri, gli amministratori e il protetto ([pr]), e lo stato della gestione (`managing` di § 1.5: `ok`, `waiting`, `stopped`, `removed`, con [why]). [toConfirm]: il primo stato aspetta la conferma di chi ha inoltrato (punto 8); [joining]: ho chiesto di entrare; [pending]: i gesti che aspettano di diventare un atto.
- `data class GroupRequestView(val m: String, val name: String, val code: String, val mailbox: String, val auto: Boolean, val mineral: String = "")` — Una richiesta d'ingresso arrivata a me amministratore: da approvare a mano, o già approvata da sola ([auto]).
- `data class GroupInvitationView(val group: String, val name: String, val adminCode: String, val adminName: String)` — Un `invito-gruppo` arrivato da un contatto: il gruppo, il nome e chi invita.
- `class PeopleGroups(private val people: PeopleClient, private val archive: GroupArchive, private val clock: () -> Long = System::currentTimeMillis, private val refreshPersona: (suspend () -> Boolean)? = null)` — F8.132 · M-26 · **I gruppi veri** (§ 3.8): la fila del server, gli atti, i gettoni e le riserve, gli avvisi.
  - `fun isFor(client: PeopleClient): Boolean` — F8.132b · Questo motore è quello del cliente [client] (la coda in sottofondo, `PeopleWorkHost`).
  - `fun groups(): List<String>` — I gruppi in cui sono, con un atto valido. F8.132 · Passo 6 · Senza segno d'uscita né un'uscita da amministratore in corso.
  - `fun listed(): List<String>` — F8.132 · Passo 6 · I gruppi della rubrica di Mail: quelli attivi e quelli da cui sono tolto da confermare (l'uscita provvisoria, 7 giorni: `removed` con `until` in `chat.contacts`, § 3.8 punto 9).
  - `fun isGone(mailbox: String): Boolean` — F8.132 · Passo 6 · La casella [mailbox] è `gone`: il server l'ha detta chiusa in due giorni diversi (punti 4 bis e 10).
  - `fun now(): Long` — F8.132 · Passo 6 · L'ora del motore: le scadenze dei gruppi ([GroupView.removedUntil]) si contano da qui.
  - `fun view(group: String): GroupView?`
  - `fun outcome(group: String, id: String): GestureOutcome?` — Com'è finito il gesto [id] (gli ultimi 100 per gruppo).
  - `fun requests(group: String): List<GroupRequestView>`
  - `fun invitations(): List<GroupInvitationView>`
  - `fun known(): List<String>` — F8.132 · Passo 5 · Tutti i gruppi dell'archivio, anche quelli da cui sono fuori (i loro ultimi fatti contano).
  - `fun facts(group: String, after: Long = 0): List<GroupFact>` — F8.132 · Passo 5 · I fatti di [group] dopo [after] (il `seq` dell'ultimo già visto), per la Chat.
  - `fun former(group: String): Map<String, String>` — F8.132 · Passo 5 · Gli ex membri di [group] (casella → radice in base64): si possono citare.
  - `fun asks(group: String): List<Pair<GroupRequestView, Long>>` — F8.132 · Passo 5 · Le richieste d'ingresso da approvare a mano, con l'ora d'arrivo (per `chat.group.pending`).
  - `fun st(group: String): JsonObject?` — F8.132 · Passo 5 · Il segno `st` di adesso per i contenuti di [group] (§ 3.8 punto 13), se c'è uno stato valido.
  - `suspend fun create(name: String, id: String? = null): String` — Un gruppo nuovo, di cui sono l'unico membro, amministratore e protetto (punto 4). Rende l'id del gruppo subito: la fila nasce appena c'è rete (il primo atto aspetta nell'archivio, col suo `op`, e riparte uguale).
  - `suspend fun inviteContact(group: String, code: String, flush: Boolean = true)` — Invito il contatto [code] (punto 8): un `invito-gruppo` nella nostra conversazione a due. Quando chiede di entrare con questo invito, lo approvo da solo, una volta.
  - `suspend fun qr(group: String, flush: Boolean = true): GroupInvite` — Il QR del gruppo (punto 8): 24 ore, 100 ingressi; le richieste le approva a mano un amministratore.
  - `suspend fun join(invite: GroupInvite, flush: Boolean = true)` — Ho inquadrato il QR di un gruppo: chiedo di entrare (punto 8), e lo dico ai miei altri dispositivi.
  - `suspend fun acceptInvite(group: String, flush: Boolean = true)` — «Entra» su un `invito-gruppo` arrivato da un contatto.
  - `suspend fun approve(group: String, ms: List<String>): List<String>` — Approvo a mano le richieste [ms] (le appartenenze): un atto ogni [JOIN_BATCH] ingressi. Rende gli id dei gesti.
  - `suspend fun leave(group: String, successor: String? = null, drive: Boolean = true)` — F8.132 · Passo 6 · Esco da [group] (§ 3.8 punti 9 e 10). Il fatto `left` per la Chat c'è subito, e da lì il gruppo tace. **Da membro**: `esco` firmato a tutti gli amministratori, e subito il segno d'uscita definitivo con la pulizia (gettone e riserve via dalla casella). **Da amministratore**: l'atto che mi toglie (senza epoca nuova) entra fra i gesti, davanti a tutti, e per Mail sono già fuori;
  - `suspend fun leaveAll(timeoutMs: Long = LEAVE_ALL_MS): Int` — F8.132 · Passo 6 · Le uscite prima dell'eliminazione dell'account e di «Ricomincia» (punto 10): esco da ogni gruppo (gli atti dove amministro, `esco` dove sono membro) e riprovo fino a [timeoutMs] perché tutto parta. Ridà quanti gruppi restano da chiudere: 0 vuol dire fatto; altrimenti Mail dice «Non riesco a uscire adesso dai tuoi N gruppi».
  - `suspend fun reconcile()` — F8.132 · Passo 6 · **Prima di ogni altra cosa dei gruppi**, all'avvio (punto 9): finisce le pulizie dei segni definitivi rimaste a metà, fa definitivi i segni provvisori scaduti, e prende i segni della copia della rubrica (dopo un ripristino): un gruppo con un segno definitivo per la mia appartenenza non torna.
  - `suspend fun rename(group: String, name: String): String`
  - `suspend fun remove(group: String, mailbox: String): String`
  - `suspend fun appoint(group: String, mailbox: String): String`
  - `suspend fun demote(group: String, mailbox: String): String`
  - `suspend fun passProtection(group: String, mailbox: String?): String` — Passo la protezione a un altro amministratore, o la spengo ([mailbox] `null`). Solo il protetto.
  - `suspend fun rotate(group: String): String` — Solo un'epoca nuova (`chiavi`).
  - `suspend fun renewToken(group: String): String` — Rifaccio la mia riga di `tk` col mio prossimo gettone (`gettone`, da amministratore per sé).
  - `suspend fun receive()` — Smista le note dei gruppi lasciate dal ritiro, poi legge e fa i gesti che le note hanno chiesto.
  - `suspend fun run()` — I gesti in attesa, le letture dovute, l'ingresso ripetuto, il `rinnova`, le impronte scadute, le riserve.
  - `suspend fun start()` — All'avvio: prima [reconcile] (le pulizie a metà e i segni della copia della rubrica), poi come [run] (le letture di chi è rimasto spento più di un giorno sono già dovute).
  - `suspend fun flush()` — Prima di mandare le buste di gruppo rimaste in coda rileggo la loro fila (punto 7), poi svuoto la coda. F8.132b · Sol B1, Neon B1: le PMX1 dei gruppi le tiene il cliente ([PeopleClient.flush]) da qualsiasi strada parta lo svuotamento;
  - `fun markAlive(mailbox: String)` — F8.132b · Neon B4: è arrivato un messaggio del gruppo da [mailbox]: la sua casella non è chiusa.
  - `suspend fun sync()` — Tutto: le note, il giro, la coda.
  - `suspend fun read(group: String)` — Rilegge la fila di [group] adesso.
  - `companion object`
    - `const val JOIN_BATCH` — Gli ingressi in un atto solo, quando ne approvo tanti: lo stato resta lontano dal tetto di 128 KB.
    - `const val CONFLICTS` — Punto 19: dopo 5 `conflict` il gesto è `refused` con `conflict`.
    - `const val DAY_MS`
    - `const val HOUR_MS`
    - `const val EXPIRE_MS` — Punto 19: un gesto che aspetta da 7 giorni è `refused` con `expired`.
    - `const val PROTECTED_READ_MS` — Punto 7: il protetto legge la fila ogni 4 ore.
    - `const val TOKEN_KEEP_MS` — Punto 6: il gettone di prima vale ancora 7 giorni.
    - `const val QR_MS`
    - `const val INVITE_CONTACT_MS`
    - `const val MAILBOX_MS` — F8.132 · Passo 5 · Quanto tiene una busta la casella: oltre, le buste di un tratto senza letture sono perse.
    - `const val STALE` — F8.132 · Passo 5 · Il fatto delle buste scadute nella casella (la voce `gap` con `device_stale`).
    - `const val EXIT_WAIT_MS` — F8.132 · Passo 6 · L'uscita provvisoria (punto 9): 7 giorni per una continuazione.
    - `const val PAUSE_MS` — F8.132 · Passo 6 · Una richiesta che aspetta un amministratore da un giorno: `paused` (punto 11).
    - `const val ROTATION_LATE_MS` — F8.132 · Passo 6 · La rotazione che aspetta da un giorno: `managing.why: "rotation"` (punto 5).
    - `const val LEAVE_ALL_MS` — F8.132 · Passo 6 · Le uscite prima dell'eliminazione dell'account e di «Ricomincia»: fino a un minuto (punto 10).
    - `const val MOVE_READ_MS` — F8.132 · Passo 7 · La base comune (b): una lettura completa di meno di 30 giorni, per l'ora del server (punto 17).
    - `const val MOVE_BASE_MS` — F8.132 · Passo 7 · Oltre 13 mesi dalla base lo Store non sposta da solo: il segno può essere scaduto (punto 17).
    - `const val KEEP_ALIVE_MS` — F8.132 · Passo 7 · Dopo 11 mesi senza un atto valido un amministratore tiene viva la fila (punto 17).
    - `const val STUCK_MS` — F8.132 · Passo 7 · Uno `st` più avanti (o un'epoca) che la fila non spiega dopo un minuto: `stuck` (punto 13).
    - `const val DROPPED_MS` — F8.132 · Passo 7 · Gli atti scartati tenuti per `scartato` (punto 13).

## `engine-people/people/nearby/NearbyPairing.kt`

- `interface NearbyLink` — Il canale diretto fra due telefoni vicini, già aperto: Nearby Connections nello Store (F10.7, con Play services), o il filo finto delle prove ([FakeNearbyLink]). Porta byte e basta: chi è l'altro lo dice il saluto firmato.
  - `suspend fun send(bytes: ByteArray)`
  - `suspend fun receive(): ByteArray`
- `class FakeNearbyLink private constructor(private val out: Channel<ByteArray>, private val inbox: Channel<ByteArray>, private val tap: ((ByteArray) -> ByteArray)?) : NearbyLink` — Il filo finto delle prove: due capi collegati da due code. [tap] vede (e può cambiare) quello che passa.
  - `companion object`
    - `fun pair(tap: ((ByteArray) -> ByteArray)? = null): Pair<FakeNearbyLink, FakeNearbyLink>`
- `class NearbyRefused(message: String) : Exception(message)` — La vicinanza è stata rifiutata: un saluto non valido, una firma che non torna, o la runa non confermata.
- `class NearbyPairing(private val people: PeopleClient)` — Aggiungersi **di persona** avvicinando i telefoni (`progetto.md` § 3.6, «Vicino»; `NearbyHandshake` di Codex): le schede passano dirette, senza il server, e i due vedono la stessa runa. Dopo la conferma tutti e due sono **verificati subito**, perché la chiave intera è arrivata senza intermediari (critica S5).
  - `suspend fun handshake(link: NearbyLink): NearbySession` — Saluto, sfida e risposta. Torna la sessione con la runa da mostrare; [NearbyRefused] se l'altro non è chi dice.
- `class NearbySession internal constructor(private val people: PeopleClient, private val link: NearbyLink, private val eph: X25519Key, val peer: PersonCard, private val peerEphemeral: ByteArray, val rune: String)` — La vicinanza dopo il saluto: [peer] è la scheda dell'altro, [rune] la runa da confrontare. [confirm] quando l'utente ha visto la stessa runa sui due schermi; [cancel] se non tornava.
  - `suspend fun confirm(): Contact` — Confermo: lo dico all'altro e aspetto il suo sì; poi ci scambiamo, cifrati sul canale, i gettoni di consegna. La conversazione nasce dall'accordo delle effimere, uguale dai due lati e mai trasmessa.
  - `suspend fun cancel()` — La runa non era la stessa: si chiude senza aggiungere niente.

## `engine-people/people/spaces/SharedSpace.kt`

- `class SpaceMembership(val id: String, val kind: String, val epoch: Int, val keys: Map<Int, ByteArray>, val writeToken: String?, val owner: String, val writers: Map<String, PersonCard>, val seen: Map<String, Long>)` — Chi sono io in uno spazio condiviso (`d\server-e-chiavi.md` § 11): la chiave di ogni epoca, il gettone di scrittura (assente se posso solo vedere), il proprietario, le schede di chi può scrivere (per controllare le firme dei record) e la versione più alta vista di ogni record (un record vecchio rimandato dal server viene scoperto).
  - `val canWrite: Boolean get()`
  - `fun toJson(): JsonObject`
  - `companion object`
    - `fun fromJson(o: JsonObject): SpaceMembership`
    - `fun mergeIncoming(prev: JsonObject?, payload: JsonObject, owner: String): JsonObject` — Le chiavi arrivate dal proprietario in una CDXB (`t = "spazio"`), unite a quello che avevo: le epoche si aggiungono e non si tolgono (chi è rimasto legge il passato), la versione vista resta la più alta.
- `interface SharedSpaceCodec<T>` — Come un oggetto vivo diventa i campi di `engine-sync` (F8.21): per un campo vince l'ultimo, ogni voce di una lista ha il suo id, e una voce tolta vince su una modifica arrivata insieme («spunta e tolta insieme: vince la tolta», `progetto.md` § 3.10). L'app dice solo come scrivere e leggere il suo oggetto.
  - `fun write(value: T, editor: SyncEditor)`
  - `fun read(document: SyncDocument): T?`
- `class SharedSpaces(private val people: PeopleClient)` — Gli spazi condivisi della persona (`d\server-e-chiavi.md` § 11; `progetto.md` § 3.10): una lista, un invito, un viaggio da seguire. Ogni spazio ha una chiave casuale a epoche, sigillata per ogni membro con una CDXB, e un gettone di scrittura dato solo a chi modifica; il server ne tiene l'impronta, non l'elenco dei membri.
  - `fun membership(id: String): SpaceMembership?`
  - `suspend fun create(kind: String): SpaceMembership` — Uno spazio nuovo di cui sono il proprietario: id e chiave nati qui, l'impronta del gettone al server.
  - `suspend fun share(id: String, codes: List<String>, readOnly: Set<String> = emptySet())` — Do lo spazio a dei contatti: la chiave di ogni epoca e, a chi modifica, il gettone di scrittura; a chi in [readOnly] niente gettone. Viaggia in una CDXB per ognuno, a priorità normale.
  - `suspend fun removeMembers(id: String, codes: Collection<String>, keep: List<String>)` — Tolgo qualcuno (P6): epoca nuova, chiave nuova, gettone nuovo, consegnati solo a chi resta. Chi esce tiene ciò che ha già, e non legge né scrive più niente di nuovo.
  - `suspend fun delete(id: String)` — Cancella lo spazio: solo il proprietario.
  - `fun <T> open(id: String, sync: FluidSync, codec: SharedSpaceCodec<T>): SharedSpace<T>` — Lo spazio [id] come oggetto vivo di tipo [T], dentro il motore [sync] costruito con [relay] e [sealer].
  - `val relay: SyncRelay` — L'adattatore di `engine-sync` verso `/v1/spazi/…`.
  - `val sealer: SyncSealer` — Il sigillo dei record: chiave dell'epoca, firma di chi scrive dentro, versione mai più vecchia di quella vista.
- `class SharedSpace<T> internal constructor(val id: String, private val spaces: SharedSpaces, val sync: SyncSpace, private val codec: SharedSpaceCodec<T>)` — Uno spazio condiviso come oggetto vivo ([T] per ogni record), sopra uno `SyncSpace` di `engine-sync`: [items] cambia da sé, [put], [add] e [remove] scrivono subito sul telefono e partono con la sincronizzazione.
  - `val items: Flow<Map<String, T>>` — Gli elementi vivi, per id.
  - `val canWrite: Boolean get()` — Posso modificare? Senza gettone di scrittura lo spazio si vede soltanto.
  - `suspend fun put(recordId: String, value: T): Boolean` — Scrive [value] in [recordId]. Senza gettone di scrittura ([canWrite] falso) è [IllegalStateException]: una modifica locale che il relay rifiuterebbe per sempre resterebbe in coda e fermerebbe anche la lettura dello spazio.
  - `suspend fun add(value: T): String`
  - `suspend fun remove(recordId: String): Boolean`
  - `suspend fun sync()`
  - `suspend fun snapshot(): Map<String, T>`
- `data class SharedListItem(val text: String, val done: Boolean = false, val assignee: String? = null)` — Una voce di una lista condivisa (spesa, materiale per la gita): il testo, la spunta, a chi è assegnata («@mamma»).
  - `object Codec : SharedSpaceCodec<SharedListItem>`

## `engine-people/people/store/PeopleChatIds.kt`

- `class PeopleChatIds(private val people: PeopleClient)` — Identificativi Chat per il gestore nello Store. [PersonLockedException] va tradotta in `locked` dal gestore. Alle chiamate fra app si passano solo le stringhe degli id. Fra Store si usano caselle e id di gruppo.
  - `fun persona(): String` — Profilo corrente, per ricollegare l'archivio della Chat dopo un ripristino.
  - `fun pid(publicRoot: ByteArray): String` — Id della persona, dalla radice pubblica già verificata dal chiamante.
  - `fun directCid(publicRoot: ByteArray): String` — Id della chat a due, dalla radice pubblica già verificata dell'altra persona.
  - `fun groupCid(groupId: String): String` — Id della chat di gruppo, dallo stesso id del gruppo usato fra Store.
  - `fun personForPid(pid: String): Contact?` — Risoluzione interna nella rubrica, fra i contatti accettati e raggiungibili.
  - `fun directCidForChatId(chatId: String): String?` — Converte il filo di trasporto attivo di un contatto esistente nel suo cid stabile.
  - `fun serviceKey(label: String): ByteArray` — Deriva una chiave per un servizio interno allo Store. Non usarla in una risposta del provider.

## `engine-people/people/store/PeopleChatSeals.kt`

- `class PeopleChatSeals(private val people: PeopleClient, private val file: File, private val vault: PersonVault, private val derivations: SealDerivations = SealDerivations.shared, private val profile: () -> SealKdf = { SealKdf.STRONG }, private val clock: () -> Long = System::currentTimeMillis, private val timing: SealRite.Timing = SealRite.Timing.REAL, private val notices: (SealNotice) -> Unit = {})` — F8.115 · M-41 · **Il rito della parola e i sigilli, nello Store** (progetto del canale della Chat, § 3.9, § 1.5, § 1.6).
  - `data class SealNotice(val cid: String, val event: String, val s: String, val sd: String?, val notify: Boolean)` — Una voce `seal` per Mail: [event] (`proposed`, `active`, `waiting`, `cancelled`, `removed`), il nome, il descrittore chiuso. F8.115d · [sd] manca solo per un sigillo di cui qui non c'è ancora la proposta (una voce `waiting`).
  - `class Refused(val reason: String) : Exception(reason)` — Un «no» per Mail, col motivo del contratto (§ 1.5).
  - `sealed interface SendCheck` — Com'è la conversazione per `chat.send`.
    - `data object Open : SendCheck` — Non è sigillata: il messaggio parte come sempre.
    - `data class Sealed(val s: String) : SendCheck` — È sigillata e su questo telefono c'è la chiave: il contenuto parte chiuso ([sealOutgoing]).
    - `data object NeedsWord : SendCheck` — È sigillata e qui la chiave non c'è: `needs_word`, e **non parte niente in chiaro**.
    - `data object Waiting : SendCheck` — Un sigillo è proposto (D-99), o lo stato è a metà (un «sì» o un messaggio sigillato arrivati senza la proposta, una proposta sostituita che aspetta il suo via): **non parte niente in chiaro**, `chat.send` risponde `not_ready`.
  - `suspend fun handle(method: String, request: JsonObject?): JsonObject` — `chat.seal.*`: `{ok: true, …}` oppure `{ok: false, reason}`. [request] è quella di Mail; `g` lo controlla M-20.
  - `suspend fun begin(cid: String, word: String): JsonObject` — «Sigilla questa conversazione» (solo nelle chat a due, D-70). Con la stessa parola della mia proposta in corso ridà lo stesso sigillo; con un'altra ricomincia il rito e la proposta nuova sostituisce la vecchia (che riceve il suo via). Con un sigillo attivo, o accettato a metà, `bad_request`: prima si toglie. La decisione si prende dopo Argon2id, sullo stato di quel momento;
  - `suspend fun enter(cid: String, s: String, word: String, sd: String?): JsonObject` — La parola per il sigillo [s]. Senza i dati del sigillo su questo telefono serve il descrittore [sd] (dopo un ripristino, o per un sigillo nato prima di questo dispositivo); senza, o con uno che non si apre, `not_ready` **senza scrivere niente**. Al più una prova ogni 2 secondi e 10 l'ora per conversazione (anche dopo «Richiudi» e un riavvio), contata solo quando parte la derivazione, e una derivazione alla volta.
  - `fun open(cid: String, s: String, items: List<JsonObject>): JsonObject` — Apre forme chiuse di **quel** sigillo, solo se è aperto su questo telefono (altrimenti `needs_word`), al più 20. Ognuna torna col suo riferimento (`cid`, `from`, `mid`, ricostruito) e si apre solo per quello: spostata su un altro messaggio, un altro autore o un altro sigillo resta chiusa e non torna. Ciò che torna è ripulito come § 1.6.
  - `fun forget(cid: String): JsonObject` — «Richiudi su questo telefono»: questo Store dimentica le chiavi dei sigilli di [cid]. Restano i fatti, il descrittore, il limite sulla parola e i rinvii (le buste sono già pronte). Una derivazione in corso non la riapre. F8.115d · Resta anche la prova attesa delle mie proposte ([Rec.expect]): il «sì» che arriva dopo si controlla ancora e parte la conferma, ma per aprire o scrivere serve di nuovo la parola.
  - `suspend fun remove(cid: String): JsonObject` — «Togli il sigillo», «Annulla la proposta» o «Rifiuta», per tutti e due: parte `sigillo-via` per il sigillo vivo e per le proposte in attesa, scritto nella coda insieme ai fatti e rimandato per tre giorni. I messaggi vecchi restano sigillati. Una proposta dell'altro che aspettava (il suo via si era perso) si vede.
  - `fun sendCheck(cid: String): SendCheck` — La conversazione è sigillata? Con la chiave qui il contenuto si chiude; senza, `needs_word`; con un sigillo proposto o lo stato a metà, [SendCheck.Waiting]. In nessuno dei tre casi parte qualcosa in chiaro.
  - `fun sealOutgoing(cid: String, inner: JsonObject): JsonObject` — Il contenuto vero [inner] (un `messaggio` o un `file`, col suo `id` e la sua ora) chiuso come `sigillato` col sigillo attivo di [cid], legato al sigillo, alla mia casella e al `mid`. [Refused] `needs_word` senza la chiave qui, `not_ready` con un sigillo proposto o lo stato a metà. Un messaggio sigillato fa partire il richiamo (al più una volta al giorno): la mia prova torna a chi l'avesse persa.
  - `fun stateOf(cid: String): String?` — Lo stato del sigillo mostrato di [cid] su questo dispositivo (`proposed`, `active`, `waiting`, `cancelled`, `removed`), o `null`.
  - `fun sealOf(cid: String): String?` — Il nome del sigillo mostrato di [cid] su questo dispositivo, in qualunque stato.
  - `fun isOpenHere(cid: String, s: String): Boolean` — C'è la chiave del sigillo [s] di [cid] su questo telefono?
  - `fun descriptorOf(cid: String): String?` — Il descrittore chiuso del sigillo mostrato di [cid], come lo porta la voce `seal` (con lo stato di adesso).
  - `suspend fun flush()` — Manda subito le buste del rito in coda (senza il giro): per M-20 dopo [sealOutgoing] (F8.115d, prima solo per i banchi). Senza rete restano in coda per il prossimo [pump].
  - `suspend fun receive(event: PeopleEvent): Boolean` — Una busta del rito, un messaggio sigillato o un messaggio in chiaro di una chat a due: dall'altra persona ([PeopleEvent.Message]) o la `copia` di una mia, fatta da un altro mio dispositivo ([PeopleEvent.MyCopy]). Gli altri eventi non la riguardano. Ripetere una busta non cambia l'esito; l'ordine d'arrivo nemmeno.
  - `suspend fun pump()` — Il giro, da chiamare a ogni giro dello Store: la mia proposta mostrata una volta al giorno fino alla scadenza; l'eco dopo l'attivazione (tre volte, una al giorno); il via dei miei gesti (tre volte, uno al giorno); le voci per lo scadere del tempo; la coda delle buste del rito si svuota.
  - `fun wipe()` — Uscita o «Ricomincia»: via le chiavi e i fatti dei sigilli da questo dispositivo.
  - `fun close()` — R37 · ST-12 · Lo Store ri-adotta lo stesso account e lascia questa istanza: azzera subito le chiavi dei sigilli che tiene in memoria, senza aspettare il GC, e **non tocca il file** (a differenza di [wipe], che è l'uscita e lo cancella): l'istanza nuova, sullo stesso file, ritrova i sigilli e le loro chiavi. Una derivazione partita prima non rimette la chiave né la proposta (`not_ready`), come con [wipe].
  - `companion object`
    - `const val PROPOSED`
    - `const val ACTIVE`
    - `const val CANCELLED`
    - `const val REMOVED`
    - `const val WAITING`
    - `const val FILE_NAME` — Il nome del file dei sigilli, accanto agli altri file della persona.

## `engine-people/people/store/PeopleStore.kt`

- `data class StoreNotice(val title: String, val text: String, val address: String? = null, val app: String? = null)` — Una notifica semplice dello Store, quando l'app giusta non c'è o non è un'app (`progetto.md` § 3.7 e § 3.9, T21).
- `interface AppNotifier` — Come lo Store avvisa le app (`b\api.md` § 5.4): un broadcast **esplicito** a quel pacchetto, con dentro solo `what`; l'app non si fida del contenuto e rilegge dal provider firmato. Se l'app non c'è, lo Store mostra lui la notifica.
  - `fun notifyApp(packageName: String, what: String): Boolean` — Avvisa [packageName]; `false` se l'app non è installata (allora c'è [show]).
  - `fun show(notice: StoreNotice)`
- `class AndroidAppNotifier(private val context: Context) : AppNotifier` — L'avviso vero: `sendBroadcast` con `setPackage`, e il canale «Persone» dello Store per le notifiche sue.
  - `companion object`
    - `const val CHANNEL`
- `enum class ChatSinkResult` — F8.126b · **Com'è andata una cosa passata al gestore della Chat** ([PeopleChatSink]): lo smistamento decide da qui la notifica dello Store e se la cosa resta da smistare.
- `fun interface PeopleChatSink` — F8.126 (M-20) · Dove lo smistamento passa i messaggi della Chat: il gestore della Chat li scrive, ripuliti, nella coda di Mail **prima** che lo stato del ritiro si salvi (§ 3.2). F8.126b: ogni cosa ridà com'è andata ([ChatSinkResult]); si chiama fuori dalle serrature delle persone.
  - `fun message(event: PeopleEvent.Message): ChatSinkResult` — Un contenuto di un contatto: `messaggio`, `letta`, e la card di una `condivisione` o di una `risposta` (che vanno anche all'app, come sempre).
  - `fun mine(event: PeopleEvent): ChatSinkResult` — F8.126 · Le copie ([PeopleEvent.MyCopy]) e le letture ([PeopleEvent.MyRead]) dei miei altri dispositivi, le buste che lo Store non sa aprire ([PeopleEvent.Unknown]) e, da F8.126b, quelle per uno Store più nuovo ([PeopleEvent.TooNew]).
- `class PeopleDispatcher(private val people: PeopleClient, private val notifier: AppNotifier, private val clock: () -> Long = System::currentTimeMillis, private val chat: PeopleChatSink? = null, private val genericNotice: () -> StoreNotice = { GENERIC })` — Quello che il ritiro ha portato, passato alle app (`d\server-e-chiavi.md` § 6, punto 3): una cosa condivisa va nella posta in arrivo dell'app giusta, e l'app riceve l'avviso esplicito `CHANGED` con `share`; una risposta torna all'app che aveva mandato; «I tuoi dispositivi» e le richieste diventano notifiche dello Store. Rispetta blocchi (già fatti dal ritiro) e gli interruttori «Non mostrare più da X in questa app».
  - `suspend fun dispatch(events: List<PeopleEvent>): Set<String>` — Smista le consegne che il ritiro ha lasciato da smistare ([PeopleState.undispatched]), comprese quelle di un giro caduto a metà (un errore alla pagina dopo, la scadenza del campanello, un riavvio dello Store): la posta delle app e la coda si scrivono nello stesso salvataggio (R1).
  - `suspend fun dispatchPending(): Set<String>` — F8.126b · Smista solo ciò che è rimasto da smistare, senza un ritiro: allo sblocco, a un avvio, quando la persona o l'account tornano pronti. Serve anche col server vuoto.
  - `companion object`
    - `val GENERIC: StoreNotice` — F8.126b · La notifica di riserva dello Store per un messaggio della Chat: generica, senza nome e senza testo.
- `class PeopleBell(private val people: PeopleClient, private val dispatcher: PeopleDispatcher)` — Il campanello (`d\server-e-chiavi.md` § 6): una notifica FCM **vuota**, data-only con il solo `k`, sveglia lo Store. Con `k = posta` lo Store ritira, apre e passa le cose alle app. Niente nome, niente tipo, niente anteprima: tutto quello che si vede lo scrive il telefono dopo aver aperto le buste.
  - `suspend fun ring(data: Map<String, String>): Set<String>` — [data] è il contenuto del messaggio FCM (o del campanello finto). Torna le app avvisate.
- `class PeopleProviderMethods(private val people: PeopleClient, private val hasOtherDevices: () -> Boolean = { true }, private val deviceName: () -> String = { "Telefono" }, private val groups: PeopleGroups? = null) : AccountPeopleMethods` — I metodi delle persone del provider dello Store (`b\api.md` § 5.3), per `AccountProtocolHandler`: la fila, mandare, ricevere, rispondere, nascondere e «I tuoi dispositivi». Ogni app vede **id suoi** (un HMAC col sale dello Store e il suo pacchetto): un id di Notes non vale in Transit, e nessuna app vede codici, caselle o chiavi.
  - `companion object`
    - `const val ROW_MAX` — La fila: fino a otto persone e gruppi recenti, più «Altri…» (`progetto.md` § 3.7).
    - `const val REPLY_MAX`

## `engine-people/people/testing/FakeGroupQueues.kt`

- `class FakeGroupQueues(private val clock: () -> Long)` — F8.132 · La fila dei gruppi del server finto (S16, § 3.8 punto 21): `POST /v1/people/fila` (crea o sposta), `/v1/people/fila/atto` e `/v1/people/fila/leggi`, con l'ordine dei controlli del contratto, i tetti, le durate e le manopole del server ostile ([hostile]).
  - `class Piece(var bytes: ByteArray?, val hash: ByteArray)` — Un pacchetto o un `fuori`: i byte finché il server li tiene, poi solo l'impronta (SHA-256).
  - `class Act(val r: Long, val c: ByteArray, val tk: ByteArray, val pk: List<Piece>, val out: List<Piece>, val at: Long)` — Un atto nella fila: senza `a`, `pa` e chi l'ha scritto (punto 12). [at] è l'ora del server, che non si legge.
    - `val packetsGone: Boolean get()`
    - `val size: Long get()` — I byte che contano per le pagine: `c`, `tk`, i pacchetti che ci sono e 32 byte per ogni impronta.
  - `class Queue(val f: String, var admins: List<String>, var pa: String?)` — Una fila: gli amministratori e il protetto di adesso, gli atti, l'ultimo numero, se è chiusa.
    - `val acts`
    - `var last`
    - `var lastActAt`
    - `var closedAt: Long?`
  - `class Hostile` — Le manopole del server ostile: ognuna, se c'è, cambia quello che il server fa o rende.
    - `var redirect: ((account: String, f: String) -> String?)?` — File diverse a persone diverse: per l'account e la fila chiesta, l'id della fila da usare (vedi [fork]).
    - `var tamperRead: ((account: String, f: String, acts: List<Act>) -> List<Act>)?` — Atti nascosti o cambiati alla lettura: riceve gli atti dopo `since` e rende quelli da dare.
    - `var loseWrites` — Le prossime [loseWrites] scritture riescono, ma la risposta si perde ([IOException]).
    - `var afterLost: (() -> Unit)?` — F8.132c · Chiamata quando una risposta si perde ([loseWrites]): una prova fa cadere la rete subito dopo.
    - `var beforeWrite: ((account: String, f: String) -> Unit)?` — F8.132 · Chiamata all'inizio di ogni scrittura di un atto, con l'account e la fila: qui una prova fa passare qualcun altro prima (un atto in più nella fila, [append]), per i `conflict`.
  - `val hostile`
  - `val queues`
  - `val marks` — I segni delle file cancellate: l'id e la scadenza, nient'altro (punto 17).
  - `fun alarm()` — Il tempo passa: l'allarme del server, che fa tutte le pulizie delle durate di S16.2.
  - `fun erase(f: String, mark: Boolean = true)` — Cancellazione anticipata del server ostile: via la fila, col segno ([mark]) o senza.
  - `fun append(f: String, c: ByteArray, tk: ByteArray, pk: List<ByteArray> = emptyList(), out: List<ByteArray> = emptyList()): Long` — F8.132 · Un atto messo in coda alla fila [f] senza i controlli: quello di un amministratore che scrive prima di me, o di un server che mente. Rende il numero dato all'atto.
  - `fun fork(f: String): String` — Una copia della fila [f] con un id suo, da dare ad alcune persone con [Hostile.redirect].
  - `fun dropPackets(f: String, r: Long)` — F8.132 · Passo 7 · Il server butta prima del tempo i pacchetti e i `fuori` dell'atto [r] di [f]: ne resta l'impronta.
  - `fun replace(f: String, r: Long, c: ByteArray)` — F8.132 · Passo 7 · L'atto [r] di [f] con un altro `c` (su una copia della fila data a qualcuno con [Hostile.redirect]).
  - `fun dump(): String` — Tutto quello che il server tiene, in un testo solo: per provare che leggere non scrive niente.
  - `companion object`
    - `const val DAY`
    - `const val MINUTE`
    - `const val ADMINS`
    - `const val ACT_MAX`
    - `const val MAX_ACTS`
    - `const val PAGE_ACTS`
    - `const val PAGE_BYTES`
    - `const val GROUP_DAY`
    - `const val ACCOUNT_GROUP_DAY`
    - `const val ACCOUNT_MINUTE`
    - `const val KEEP_EPOCHS`
    - `const val OP_KEEP`
    - `const val PACKET_KEEP`
    - `const val CLOSED_KEEP`
    - `const val IDLE_KEEP` — 12 mesi dopo l'ultimo atto: 365 giorni.
    - `const val MARK_KEEP` — Il segno, 13 mesi: 396 giorni (365 + 31).
    - `const val U32_MAX`
    - `const val NEW_LABEL`
    - `const val MOVE_LABEL`
    - `fun bodyPrint(b: JsonObject): String` — L'impronta del corpo, per riconoscere `op_reused`: SHA-256 del JSON con le chiavi in ordine, senza spazi.

## `engine-people/people/testing/FakePeopleServer.kt`

- `class FakePeopleServer(var now: Long = 1_764_000_000_000)` — Il server delle persone finto del banco (`d\server-e-chiavi.md` § 13): le stesse regole del Worker vero di `Pampa-account` (F10.5, `src\routes\people.ts`, `casella.ts`, `spazi.ts`, `src\persone\casella.ts`), in memoria e dietro la stessa interfaccia del trasporto ([PeopleHttp]), così il client che lo usa è quello vero. Le prove HTTP lo mettono anche dietro MockWebServer.
  - `class Envelope(val n: Long, val kind: String, val from: String, val data: String, val size: Int, val via: String?, val minStore: String, val priority: String, val at: Long)`
  - `class Invite(val kind: String, var usesLeft: Int, val expiresAt: Long)`
  - `class Card(val account: Account, var raw: String, var sig: String, val code: String, val mailbox: String, var at: Long, var findable: Boolean)`
  - `class Space(val id: String, val kind: String, var epoch: Int, var writePrint: String, val owner: Account)`
    - `var seq`
    - `val records`
  - `class SpaceRecord(val recordId: String, var version: Long, var epoch: Int, var ciphertext: String, var deleted: Boolean, var seq: Long)`
  - `data class Bell(val device: String, val priority: String, val at: Long)` — Una sveglia del campanello finto: data-only e vuota, solo la priorità (`k = posta`).
  - `class Hostile` — Le manopole del server ostile: ognuna, se c'è, cambia quello che il server rende.
    - `var swapLookup: ((code: String) -> Pair<String, String>?)?` — Rende un'altra scheda (raw, sig) al posto di quella cercata.
    - `var tamperPickup: ((Envelope) -> Envelope)?` — Cambia una busta al ritiro: la sposta, ne cambia il mittente o i byte.
    - `var tamperSpace: ((spaceId: String, rows: List<SpaceRecord>) -> List<SpaceRecord>)?` — Cambia le righe di uno spazio alla lettura (rimanda un record vecchio, lo rinomina, lo sposta).
  - `val hostile`
  - `val queues` — F8.132 · La fila dei gruppi (S16), con le sue manopole ostili e il suo allarme.
  - `val accounts`
  - `val cards`
  - `val mailboxes`
  - `val spaces`
  - `val bells`
  - `val requestLog` — Tutte le richieste arrivate, per controllare che nessuna porti un segreto (critica S1, voce 9 del banco).
  - `fun newAccount(devices: Int = 1): Account` — Senza rete: ogni chiamata è [IOException], come un telefono in galleria.
  - `fun closeMailbox(mailbox: String)` — F8.126 · La persona di [mailbox] ha lasciato Pampa: da qui ogni busta per lei è `gone` (le prove della Chat).
  - `fun revoke(device: Device)` — «Fai uscire» un dispositivo: il suo token non vale più, e non trattiene più le buste.
  - `fun ringsFor(device: Device): List<Bell>`
  - `val http: PeopleHttp`
  - `val sendLimits: MutableMap<String, Long>` — F8.126 · Il tetto del giorno di chi manda, a comando (le prove della Chat): per l'account ([Account.id]) fino a quest'ora ogni busta verso un altro è `rate_limited`, con `retryAfter` fino a quell'ora.
  - `val fullMailboxes: MutableSet<String>` — F8.126 · Le caselle piene a comando: ogni busta per loro risponde `mailbox_full`.

## `engine-people/people/testing/GroupMara.kt`

- `object GroupMara` — F8.132 · Passo 5 · **Mara sui telefoni veri**: i gesti di uno Store modificato che il corredo del contratto chiede alla scena (G18, G19), fatti dal motore vero di un altro telefono. Solo per le prove: lo Store non li usa.
  - `suspend fun spoilRow(mara: PeopleGroups, group: String, victim: String)` — [mara], amministratrice di [group], cambia la chiave e nello stesso atto rifà la riga di `tk` di [victim] con un gettone a caso. Per gli altri l'atto vale (la riga la controlla solo chi la possiede); [victim] la trova guasta.
  - `suspend fun refuseJoin(inviter: PeopleGroups, group: String, mailbox: String)` — [inviter], che ha inoltrato l'ingresso di [mailbox] in [group], gli dice di no (`ingresso-esito` negativo).
  - `suspend fun removeBadly(mara: PeopleGroups, group: String, victim: String)` — F8.132 · Passo 6 · [mara], amministratrice di [group], toglie [victim] con un atto guasto per gli altri (un pacchetto in più, `fp` che non torna): per [victim] l'uscita è da confermare per 7 giorni (G03, G04, G17).
  - `suspend fun restore(mara: PeopleGroups, group: String)` — F8.132 · Passo 6 · [mara] scrive adesso un `riallinea`: la continuazione che rimette dentro chi era tolto (G03).
  - `suspend fun askRenew(groups: PeopleGroups, group: String)` — F8.132 · Passo 6 · Chiedo adesso il mio prossimo gettone a un amministratore (`rinnova`, G23).
  - `suspend fun probeAdmins(groups: PeopleGroups)` — F8.132 · Passo 6 · Rimando adesso la mia riserva agli altri amministratori: chi ha chiuso la casella risponde `gone`.
  - `fun acts(groups: PeopleGroups, group: String): List<String>` — F8.132 · Passo 6 · I miei atti passati in breve (`nomina:casella,protezione:casella,esce:casella`).
  - `suspend fun forgeRename(mara: PeopleGroups, group: String, name: String, forged: String)` — F8.132 · Passo 7 · [mara] scrive una rinomina firmata con un altro nome nello stato ([forged]): l'atto non torna, e chi lo legge lo scarta sapendo chi l'ha firmato (`integrity` con `act` e `who`).
  - `suspend fun forgeRotation(mara: PeopleGroups, group: String, forged: String)` — F8.132 · Passo 7 · [mara] cambia la chiave con un nome falso nello stato: a chi torna dopo molto, senza risposte, fa da base della via (B), che la ripresa completa poi butta (§ 3.8 punto 17 bis, rischio 15).
  - `suspend fun forgeChain(mara: PeopleGroups, group: String, forged: String)` — F8.132c · Sol B4, Neon R4 · [mara] cambia la chiave con un nome falso nello stato, e subito dopo cambia ancora la chiave con un atto normale agganciato a quello falsato: chi controlla solo l'ultimo passo prima della base non vede il guasto.
  - `suspend fun driveNow(groups: PeopleGroups, group: String)` — F8.132 · Passo 7 · I gesti in attesa di [groups] adesso (con la rete che c'è).
  - `fun secrets(groups: PeopleGroups): List<Pair<String, ByteArray>>` — F8.132b · I segreti dell'archivio dei gruppi di [groups], col loro nome: per il guardiano di M-18.
  - `fun noWait(groups: PeopleGroups)` — F8.132 · Passo 6 · La rotazione e la continuazione partono senza l'attesa a caso (le prove a orologio fermo).

## `engine-people/people/testing/MemoryPersonVault.kt`

- `class MemoryPersonVault : PersonVault` — La cassaforte della persona in memoria, per le prove e per i dispositivi finti del banco: due chiavi AES casuali, una per classe, e due interruttori per fingere il telefono bloccato ([motherLocked]: la radice non si apre) o non ancora sbloccato dall'accensione ([allLocked]). Non va mai in un'app vera: lì c'è la custodia del Keystore.
